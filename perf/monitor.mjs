#!/usr/bin/env node
// Monitor de la prueba de performance: cada INTERVALO segundos guarda en
// perf/out/monitor-<fecha>.csv lo que exponen los mecanismos de
// observabilidad del componente central (seccion 4.4 de la letra), para
// apoyar el informe en evidencia (requisito 10) y ubicar cuellos de botella:
//
//   - GET /admin/metricas: pedidos a la API por segundo, su p95 y errores;
//     eventos de tracking procesados por segundo, lag del consumidor de Kafka,
//     latencia de los lotes y demora de punta a punta, por instancia de ingesta
//   - GET /health/ready: si Postgres, Mongo y Kafka responden
//   - docker stats: CPU y memoria de cada contenedor del compose
//   - pg_stat_activity: conexiones activas y esperando locks en Postgres
//   - API de administracion de WildFly (logica :9990, ingesta :9991): heap y
//     tiempo de GC de la JVM, hilos, hilos del worker de Undertow ocupados y
//     su cola, y el pool de conexiones a Postgres (en uso, maximo, pedidos que
//     tuvieron que esperar una conexion y cuanto)
//
// Ademas guarda cada respuesta completa de /admin/metricas en
// monitor-<fecha>.jsonl, por si hace falta un dato que el CSV no tiene.
//
//   node perf/monitor.mjs                 # hasta Ctrl+C
//   INTERVALO=10 node perf/monitor.mjs
//   BASE_URL=https://cargauy.example/api node perf/monitor.mjs --sin-docker --sin-wildfly   # contra Elastic Cloud
//
// Las estadisticas del pool de conexiones estan apagadas por defecto en
// WildFly: al arrancar, el monitor las prende en el datasource
// (statistics-enabled=true; queda en el standalone.xml del contenedor hasta
// que se recree). Con --sin-activar no toca la configuracion.
//
// Variables: WILDFLY_GESTION_LOGICA (http://localhost:9990),
// WILDFLY_GESTION_INGESTA (http://localhost:9991), WILDFLY_USUARIO y
// WILDFLY_CLAVE (admin/admin, los del target dev del Dockerfile; con
// WILDFLY_USUARIO_LOGICA, WILDFLY_CLAVE_LOGICA, WILDFLY_USUARIO_INGESTA y
// WILDFLY_CLAVE_INGESTA cada nodo puede tener los suyos),
// WILDFLY_DATASOURCE (CargaUyDS).
//
// Necesita perf/out/usuarios.json (perf/preparar.sh) para el id del administrador.

import { readFileSync, writeFileSync, appendFileSync, existsSync } from 'node:fs';
import { execFile } from 'node:child_process';
import { promisify } from 'node:util';
import { join } from 'node:path';
import { entorno, firmarJwt, OUT, BACKEND, marca } from './lib/entorno.mjs';
import { GestionWildFly, direccion } from './lib/wildfly.mjs';

const ejecutar = promisify(execFile);
const env = entorno();
const BASE_URL = (env.BASE_URL || 'http://localhost:8080/api').replace(/\/$/, '');
const INTERVALO = Number(env.INTERVALO || 5);
const CON_DOCKER = !process.argv.includes('--sin-docker');
const CON_WILDFLY = !process.argv.includes('--sin-wildfly');
const ACTIVAR = !process.argv.includes('--sin-activar');
const DATASOURCE = env.WILDFLY_DATASOURCE || 'CargaUyDS';
const clienteGestion = (nodo, urlPorDefecto) =>
    new GestionWildFly(
        env[`WILDFLY_GESTION_${nodo}`] || urlPorDefecto,
        env[`WILDFLY_USUARIO_${nodo}`] || env.WILDFLY_USUARIO || 'admin',
        env[`WILDFLY_CLAVE_${nodo}`] || env.WILDFLY_CLAVE || 'admin',
    );
const gestion = {
    logica: clienteGestion('LOGICA', 'http://localhost:9990'),
    ingesta: clienteGestion('INGESTA', 'http://localhost:9991'),
};
let poolMaximo = '';

const rutaUsuarios = join(OUT, 'usuarios.json');
if (!existsSync(rutaUsuarios)) {
    console.error('Falta perf/out/usuarios.json: correr antes perf/preparar.sh');
    process.exit(1);
}
const administradores = JSON.parse(readFileSync(rutaUsuarios, 'utf-8')).administradores;
if (!administradores?.length) {
    console.error('No hay ningun administrador en la base (el seed crea 12345678)');
    process.exit(1);
}
const jwt = firmarJwt(env.JWT_SECRET, administradores[0], 'ADMINISTRADOR', 24);

const SERVICIOS = ['wildfly-logica', 'wildfly-ingesta', 'postgis', 'mongodb', 'kafka'];
const columnas = [
    'hora', 'segundo', 'ready', 'chequeos_caidos',
    'api_pedidos_s', 'api_p95_ms', 'api_p99_ms', 'api_errores_s',
    'ingesta_instancias_up', 'ingesta_eventos_s', 'ingesta_lag', 'ingesta_lote_p95_ms', 'ingesta_demora_p95_ms', 'ingesta_errores_s',
    'auditorias_procesados_s', 'auditorias_lag',
    'pg_conexiones', 'pg_activas', 'pg_esperando_lock',
    'pool_en_uso', 'pool_max', 'pool_max_usado', 'pool_esperas_s', 'pool_espera_prom_ms', 'pool_fallas_espera',
    'io_ocupados_logica', 'io_max_logica', 'io_cola_logica',
    'heap_mb_logica', 'heap_max_mb_logica', 'gc_ms_por_s_logica', 'hilos_logica',
    'heap_mb_ingesta', 'heap_max_mb_ingesta', 'gc_ms_por_s_ingesta', 'hilos_ingesta',
    ...SERVICIOS.flatMap((s) => [`cpu_${s}`, `mem_mb_${s}`]),
];
const inicio = Date.now();
const archivo = join(OUT, `monitor-${marca()}.csv`);
const archivoJson = archivo.replace(/\.csv$/, '.jsonl');
writeFileSync(archivo, columnas.join(',') + '\n');

async function get(ruta, conToken) {
    const r = await fetch(`${BASE_URL}${ruta}`, {
        headers: conToken ? { Authorization: `Bearer ${jwt}`, Accept: 'application/json' } : { Accept: 'application/json' },
        signal: AbortSignal.timeout(INTERVALO * 1000),
    });
    let cuerpo = null;
    try {
        cuerpo = await r.json();
    } catch {
        // 500 en texto plano: el EAR no termino de desplegar
    }
    return { status: r.status, cuerpo };
}

// Contenedor -> servicio del compose (los nombres llevan el prefijo del proyecto)
let contenedores = {};
async function mapearContenedores() {
    const { stdout } = await ejecutar('docker', ['compose', 'ps', '--format', 'json'], { cwd: BACKEND });
    // Segun la version, una lista JSON o un objeto por linea
    const lista = stdout.trim().startsWith('[') ? JSON.parse(stdout) : stdout.trim().split('\n').filter(Boolean).map((l) => JSON.parse(l));
    contenedores = Object.fromEntries(lista.map((c) => [c.Name, c.Service]));
}

function megabytes(texto) {
    const m = /^([\d.]+)\s*([KMG]i?B|B)/.exec(texto || '');
    if (!m) return '';
    const f = { B: 1 / 1048576, KiB: 1 / 1024, KB: 1 / 1024, MiB: 1, MB: 1, GiB: 1024, GB: 1024 }[m[2]] ?? 1;
    return (Number(m[1]) * f).toFixed(0);
}

async function dockerStats() {
    if (!CON_DOCKER) return {};
    const { stdout } = await ejecutar('docker', ['stats', '--no-stream', '--format', '{{json .}}'], { timeout: INTERVALO * 4000 });
    const r = {};
    for (const linea of stdout.trim().split('\n').filter(Boolean)) {
        const s = JSON.parse(linea);
        const servicio = contenedores[s.Name];
        if (!servicio) continue;
        // Con varias instancias del mismo servicio (escalado) se suman
        const actual = r[servicio] ?? { cpu: 0, mem: 0 };
        actual.cpu += Number(String(s.CPUPerc).replace('%', '')) || 0;
        actual.mem += Number(megabytes(String(s.MemUsage).split('/')[0].trim())) || 0;
        r[servicio] = actual;
    }
    return r;
}

async function postgres() {
    if (!CON_DOCKER) return {};
    const consulta =
        "select count(*), count(*) filter (where state = 'active'), count(*) filter (where wait_event_type = 'Lock') " +
        'from pg_stat_activity where datname = current_database() and pid <> pg_backend_pid()';
    const { stdout } = await ejecutar(
        'docker',
        ['compose', 'exec', '-T', 'postgis', 'sh', '-c', `psql -At -F, -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "${consulta}"`],
        { cwd: BACKEND, timeout: INTERVALO * 2000 },
    );
    const [total, activas, lock] = stdout.trim().split(',');
    return { total, activas, lock };
}

const leer = (cliente, ruta, extra = {}) =>
    cliente.operacion({ operation: 'read-resource', address: direccion(ruta), 'include-runtime': true, ...extra }).then((r) => r.resultado);
const atributo = (cliente, ruta, nombre) =>
    cliente.operacion({ operation: 'read-attribute', address: direccion(ruta), name: nombre }).then((r) => r.resultado);

/** JVM (y en la logica, worker de Undertow y pool) de un WildFly. */
async function wildfly(nombre) {
    if (!CON_WILDFLY) return {};
    const c = gestion[nombre];
    const pedidos = {
        memoria: atributo(c, '/core-service=platform-mbean/type=memory', 'heap-memory-usage'),
        gc: leer(c, '/core-service=platform-mbean/type=garbage-collector', { recursive: true }),
        hilos: atributo(c, '/core-service=platform-mbean/type=threading', 'thread-count'),
    };
    if (nombre === 'logica') {
        pedidos.worker = leer(c, '/subsystem=io/worker=default');
        pedidos.pool = leer(c, `/subsystem=datasources/data-source=${DATASOURCE}/statistics=pool`);
    }
    const claves = Object.keys(pedidos);
    const resultados = await Promise.allSettled(Object.values(pedidos));
    const r = {};
    claves.forEach((k, i) => {
        if (resultados[i].status === 'fulfilled') r[k] = resultados[i].value;
        else r.error = resultados[i].reason.message;
    });
    // collection-time es acumulado (ms) por colector
    if (r.gc?.name) {
        r.gcMs = Object.values(r.gc.name).reduce((a, g) => a + (Number(g?.['collection-time']) || 0), 0);
    }
    return r;
}

/** Prende las estadisticas del pool si estan apagadas (ver encabezado). */
async function prepararWildFly() {
    const c = gestion.logica;
    const ds = `/subsystem=datasources/data-source=${DATASOURCE}`;
    poolMaximo = await atributo(c, ds, 'max-pool-size');
    const activas = await atributo(c, ds, 'statistics-enabled');
    if (activas) {
        console.log(`Pool ${DATASOURCE}: maximo ${poolMaximo} conexiones, estadisticas activas`);
        return;
    }
    if (!ACTIVAR) {
        console.log(`Las estadisticas del pool ${DATASOURCE} estan apagadas (--sin-activar): las columnas pool_* van a quedar vacias`);
        return;
    }
    const { encabezados } = await c.operacion({
        operation: 'write-attribute',
        address: direccion(ds),
        name: 'statistics-enabled',
        value: true,
    });
    console.log(`Prendi las estadisticas del pool ${DATASOURCE} (maximo ${poolMaximo} conexiones)`);
    if (encabezados['operation-requires-reload'] || encabezados['process-state'] === 'reload-required') {
        console.log('  WildFly pide un reload para aplicarlas: docker compose restart wildfly-logica y volver a arrancar el monitor');
    }
}

let anterior = null;
const avisado = {};
// La ingesta publica sus contadores cada 15 s (PublicadorMetricas) y el
// monitor muestrea cada INTERVALO: la tasa se calcula entre dos publicaciones
// de la misma instancia (tomadaEn), no entre dos muestras, y se repite hasta
// la siguiente publicacion
const ingestaPrevia = new Map(); // instancia -> { t, procesados, errores, tasa, tasaErrores }
function tasasIngesta(instancias) {
    let eventos = 0;
    let errores = 0;
    let alguna = false;
    for (const i of instancias) {
        const t = Date.parse(i.tomadaEn);
        const tr = i.mediciones?.tracking;
        if (!tr || Number.isNaN(t)) continue;
        const previa = ingestaPrevia.get(i.instancia);
        const actual = { t, procesados: tr.procesados, errores: errores_(tr), tasa: previa?.tasa, tasaErrores: previa?.tasaErrores };
        if (previa && t > previa.t && tr.procesados >= previa.procesados) {
            const seg = (t - previa.t) / 1000;
            actual.tasa = (tr.procesados - previa.procesados) / seg;
            actual.tasaErrores = Math.max(0, actual.errores - previa.errores) / seg;
        } else if (previa && t === previa.t) {
            Object.assign(actual, previa);
        }
        ingestaPrevia.set(i.instancia, actual);
        if (actual.tasa !== undefined) {
            alguna = true;
            eventos += actual.tasa;
            errores += actual.tasaErrores ?? 0;
        }
    }
    return alguna ? { eventos: eventos.toFixed(1), errores: errores.toFixed(1) } : { eventos: '', errores: '' };
}
function porSegundo(actual, previo, segundos) {
    if (previo === undefined || previo === null || actual === undefined || actual === null) return '';
    // Si la instancia se reinicio, los contadores vuelven a cero
    return actual >= previo ? ((actual - previo) / segundos).toFixed(1) : '';
}
const errores = (m) => Object.values(m?.errores ?? {}).reduce((a, b) => a + b, 0);
const errores_ = errores;
const fmt = (v, d = 0) => (v === null || v === undefined || v === '' ? '' : Number(v).toFixed(d));

let wildflyPreparado = false;
async function muestra() {
    if (CON_WILDFLY && !wildflyPreparado) {
        try {
            await prepararWildFly();
            wildflyPreparado = true;
        } catch (e) {
            if (!avisado.preparar) {
                console.log(`La administracion de WildFly todavia no responde (${e.message}); reintento en cada muestra`);
                avisado.preparar = true;
            }
        }
    }
    const ahora = Date.now();
    const [metricas, salud, stats, pg, wfLogica, wfIngesta] = await Promise.allSettled([
        get('/admin/metricas', true),
        get('/health/ready', false),
        dockerStats(),
        postgres(),
        wildfly('logica'),
        wildfly('ingesta'),
    ]);
    const wl = wfLogica.status === 'fulfilled' ? wfLogica.value : {};
    const wi = wfIngesta.status === 'fulfilled' ? wfIngesta.value : {};
    const m = metricas.status === 'fulfilled' && metricas.value.status === 200 ? metricas.value.cuerpo : null;
    const s = salud.status === 'fulfilled' ? salud.value : null;
    const st = stats.status === 'fulfilled' ? stats.value : {};
    const p = pg.status === 'fulfilled' ? pg.value : {};

    if (m) appendFileSync(archivoJson, JSON.stringify({ t: new Date(ahora).toISOString(), ...m }) + '\n');

    const api = m?.logica?.mediciones?.api;
    const ingesta = (m?.ingesta ?? []).filter((i) => i.estado === 'UP');
    const tracking = ingesta.map((i) => i.mediciones?.tracking).filter(Boolean);
    const sumar = (lista, f) => lista.reduce((a, x) => a + (f(x) ?? 0), 0);
    const auditorias = Object.entries(m?.logica?.mediciones ?? {}).filter(([k]) => k !== 'api').map(([, v]) => v);

    const actual = {
        t: ahora,
        api: api?.procesados,
        apiErrores: errores(api),
        auditorias: sumar(auditorias, (x) => x.procesados),
        gcLogica: wl.gcMs,
        gcIngesta: wi.gcMs,
        esperasPool: wl.pool ? Number(wl.pool.WaitCount) : undefined,
    };
    const seg = anterior ? (ahora - anterior.t) / 1000 : 1;
    const tasaIngesta = tasasIngesta(ingesta);

    const fila = {
        hora: new Date(ahora).toISOString(),
        segundo: Math.round((ahora - inicio) / 1000),
        ready: s ? s.status : 'sin respuesta',
        chequeos_caidos: s?.cuerpo?.chequeos ? Object.entries(s.cuerpo.chequeos).filter(([, v]) => v !== 'UP').map(([k, v]) => `${k}=${v}`).join(' ') : '',
        api_pedidos_s: porSegundo(actual.api, anterior?.api, seg),
        api_p95_ms: fmt(api?.latenciaMs?.p95, 1),
        api_p99_ms: fmt(api?.latenciaMs?.p99, 1),
        api_errores_s: porSegundo(actual.apiErrores, anterior?.apiErrores, seg),
        ingesta_instancias_up: m ? ingesta.length : '',
        ingesta_eventos_s: tasaIngesta.eventos,
        ingesta_lag: tracking.length ? sumar(tracking, (x) => x.lag) : '',
        ingesta_lote_p95_ms: tracking.length ? fmt(Math.max(...tracking.map((x) => x.latenciaMs?.p95 ?? 0)), 1) : '',
        ingesta_demora_p95_ms: tracking.length ? fmt(Math.max(...tracking.map((x) => x.demoraMs?.p95 ?? 0)), 0) : '',
        ingesta_errores_s: tasaIngesta.errores,
        auditorias_procesados_s: porSegundo(actual.auditorias, anterior?.auditorias, seg),
        auditorias_lag: auditorias.length ? sumar(auditorias, (x) => x.lag) : '',
        pg_conexiones: p.total ?? '',
        pg_activas: p.activas ?? '',
        pg_esperando_lock: p.lock ?? '',
        pool_en_uso: wl.pool?.InUseCount ?? '',
        pool_max: wl.pool ? poolMaximo : '',
        pool_max_usado: wl.pool?.MaxUsedCount ?? '',
        pool_esperas_s: porSegundo(actual.esperasPool, anterior?.esperasPool, seg),
        pool_espera_prom_ms: wl.pool?.AverageBlockingTime ?? '',
        pool_fallas_espera: wl.pool ? (Number(wl.pool.BlockingFailureCount) || 0) + (Number(wl.pool.TimedOut) || 0) : '',
        io_ocupados_logica: wl.worker?.['busy-task-thread-count'] ?? '',
        io_max_logica: wl.worker?.['max-pool-size'] ?? '',
        io_cola_logica: wl.worker?.['queue-size'] ?? '',
        heap_mb_logica: wl.memoria ? fmt(wl.memoria.used / 1048576) : '',
        heap_max_mb_logica: wl.memoria?.max > 0 ? fmt(wl.memoria.max / 1048576) : '',
        gc_ms_por_s_logica: porSegundo(actual.gcLogica, anterior?.gcLogica, seg),
        hilos_logica: wl.hilos ?? '',
        heap_mb_ingesta: wi.memoria ? fmt(wi.memoria.used / 1048576) : '',
        heap_max_mb_ingesta: wi.memoria?.max > 0 ? fmt(wi.memoria.max / 1048576) : '',
        gc_ms_por_s_ingesta: porSegundo(actual.gcIngesta, anterior?.gcIngesta, seg),
        hilos_ingesta: wi.hilos ?? '',
    };
    for (const sv of SERVICIOS) {
        fila[`cpu_${sv}`] = st[sv] ? st[sv].cpu.toFixed(1) : '';
        fila[`mem_mb_${sv}`] = st[sv] ? st[sv].mem.toFixed(0) : '';
    }
    anterior = actual;
    appendFileSync(archivo, columnas.map((c) => String(fila[c] ?? '').replace(/,/g, ';')).join(',') + '\n');

    for (const [nombre, w] of [['logica', wl], ['ingesta', wi]]) {
        if (w.error && !avisado[nombre]) {
            console.log(`WildFly ${nombre}: ${w.error} (sigo sin esos datos; --sin-wildfly para no consultarlo)`);
            avisado[nombre] = true;
        }
    }
    if (!m && metricas.status === 'fulfilled') {
        console.log(`${fila.hora} /admin/metricas respondio ${metricas.value.status}`);
    } else if (metricas.status === 'rejected') {
        console.log(`${fila.hora} /admin/metricas no responde: ${metricas.reason.message}`);
    }
    console.log(
        `${fila.hora.slice(11, 19)} ready=${fila.ready} api ${fila.api_pedidos_s || '-'} req/s p95 ${fila.api_p95_ms || '-'} ms | ` +
            `ingesta ${fila.ingesta_eventos_s || '-'} ev/s lag ${fila.ingesta_lag === '' ? '-' : fila.ingesta_lag} | ` +
            `pg ${fila.pg_activas || '-'}/${fila.pg_conexiones || '-'} pool ${fila.pool_en_uso === '' ? '-' : fila.pool_en_uso}/${fila.pool_max || '-'} esperas ${fila.pool_esperas_s || '-'}/s | ` +
            `heap ${fila.heap_mb_logica || '-'} MB gc ${fila.gc_ms_por_s_logica || '-'} ms/s | cpu logica ${fila['cpu_wildfly-logica'] || '-'} % ingesta ${fila['cpu_wildfly-ingesta'] || '-'} % pg ${fila.cpu_postgis || '-'} %`,
    );
}

if (CON_DOCKER) {
    try {
        await mapearContenedores();
    } catch (e) {
        console.error(`No se pudo leer el compose (${e.message}); sigo sin docker stats ni Postgres. Usar --sin-docker para omitirlos.`);
    }
}
console.log(`Monitoreando ${BASE_URL} cada ${INTERVALO} s -> ${archivo} (Ctrl+C para terminar)`);
let corriendo = false;
const reloj = setInterval(async () => {
    if (corriendo) return; // si una muestra tarda mas que el intervalo, se saltea
    corriendo = true;
    try {
        await muestra();
    } catch (e) {
        console.error(`Error tomando la muestra: ${e.message}`);
    } finally {
        corriendo = false;
    }
}, INTERVALO * 1000);
process.on('SIGINT', () => {
    clearInterval(reloj);
    console.log(`\nMonitor detenido: ${archivo}`);
    process.exit(0);
});
