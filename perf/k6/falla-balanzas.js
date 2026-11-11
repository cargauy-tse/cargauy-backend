// Escenario de falla: un nodo de balanzas no esta disponible (seccion 4.3,
// punto 6, AC10 y flujo alternativo de "Auditar eventos de pesaje").
//
// Los nodos de balanzas se registran en la pagina de nodos perifericos (puede
// haber varios) y la auditoria los consulta a todos: si uno no responde,
// audita con los demas, lo informa en nodosSinRespuesta y no mueve la marca de
// ese nodo; cuando vuelve, la corrida siguiente le pide los dias que faltaron.
// Si no responde ninguno, la corrida falla con 503 BALANZAS_NO_DISPONIBLE.
//
// Fases (segundos, se cambian con NORMAL, FALLA y RECUPERACION):
//   normal (120)        el nodo responde
//   falla (180)         MODO=caido (por defecto): el nucleo apaga el nodo con
//                       su API de control (POST /nodos-perifericos/{id}/apagar)
//                       y /pesajes responde 503, como un sistema caido.
//                       MODO=colgado: el nodo acepta la conexion y nunca
//                       contesta (prueba los timeouts y reintentos). Para
//                       eso el script apunta el nodo a perf/fallas/proxy-fallas.mjs
//                       (que tiene que estar corriendo) y al final le devuelve
//                       su URL
//   recuperacion (180)  vuelve; el circuit breaker del nodo se cierra
//                       despues de BALANZAS_BREAKER_SEGUNDOS (60 por defecto)
//
// Mientras tanto:
//   - el frontoffice a TASA vistas/s (10): tiene que seguir dentro del SLO
//   - cada 15 s un administrador corre la auditoria de pesajes
//     (POST /tareas/auditoria-pesaje, la misma corrida que la programada)
//
// NODO elige el nodo por nombre (por defecto, el primero de tipo BALANZAS).
// PROXY_URL es como ve el nucleo al proxy (http://host.docker.internal:3290)
// y BALANZAS_FALLA_URL su API de fallas (http://localhost:3299/falla).
//
// Uso: perf/k6.sh falla-balanzas [MODO=caido|colgado] [NODO=balanzas-local] [TASA=10]

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Counter } from 'k6/metrics';
import { BASE_URL, DATOS, token, vistaFrontoffice, thresholdsFrontoffice } from './comun.js';
import { NORMAL, FALLA, TOTAL, faseActual, escenarioFrontoffice, escenarioControl, log } from './fases.js';

const MODO = __ENV.MODO || 'caido';
if (!['caido', 'colgado'].includes(MODO)) {
    throw new Error(`MODO invalido: ${MODO} (caido o colgado)`);
}
const PROXY_URL = __ENV.PROXY_URL || 'http://host.docker.internal:3290';
const PROXY_ADMIN_URL = __ENV.BALANZAS_FALLA_URL || 'http://localhost:3299/falla';

const duracionAuditoria = new Trend('auditoria_pesaje_ms', true);
const resultados = new Counter('auditorias_por_resultado');

export const options = {
    scenarios: {
        frontoffice: escenarioFrontoffice(),
        auditorias: {
            executor: 'constant-arrival-rate',
            exec: 'auditoria',
            rate: 1,
            timeUnit: '15s',
            duration: `${TOTAL}s`,
            preAllocatedVUs: 3,
            maxVUs: 10,
        },
        control: escenarioControl(),
    },
    thresholds: {
        ...thresholdsFrontoffice(),
        'checks{fase:normal}': ['rate>0.99'],
        'checks{fase:falla}': ['rate>0.99'],
        // Acotada por timeouts x intentos; despues de abrirse el breaker, inmediata
        'auditoria_pesaje_ms{fase:falla}': [`max<${Number(__ENV.MAX_FALLA_MS || 60000)}`],
    },
    summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

function admin() {
    return {
        headers: {
            Authorization: `Bearer ${token(DATOS.administradores[0], 'ADMINISTRADOR')}`,
            'Content-Type': 'application/json',
            Accept: 'application/json',
        },
    };
}

function exigir(r, que) {
    if (r.status !== 200) {
        throw new Error(`${que}: ${r.status} ${r.body}`);
    }
    return r.json();
}

/** Prende o apaga el nodo con la API de nodos perifericos del nucleo. */
function nodoEncendido(nodo, encendido) {
    const accion = encendido ? 'encender' : 'apagar';
    const r = http.post(`${BASE_URL}/nodos-perifericos/${nodo.id}/${accion}`, null, {
        ...admin(),
        tags: { name: `POST /nodos-perifericos/{id}/${accion}` },
    });
    const detalle = exigir(r, `No se pudo ${accion} el nodo ${nodo.nombre}`);
    log('balanzas', `${accion} ${nodo.nombre}: estado ${detalle.estado}${detalle.ultimoError ? ` (${detalle.ultimoError})` : ''}`);
}

/** Cambia la URL con la que el nucleo llama al nodo. */
function urlDelNodo(nodo, url) {
    const r = http.put(`${BASE_URL}/nodos-perifericos/${nodo.id}`, JSON.stringify({ nombre: nodo.nombre, urlApi: url }), {
        ...admin(),
        tags: { name: 'PUT /nodos-perifericos/{id}' },
    });
    exigir(r, `No se pudo cambiar la URL del nodo ${nodo.nombre}`);
    log('balanzas', `URL de ${nodo.nombre} -> ${url}`);
}

function modoProxy(modo) {
    const r = http.put(PROXY_ADMIN_URL, JSON.stringify({ modo }), {
        headers: { 'Content-Type': 'application/json' },
        tags: { name: 'proxy admin' },
    });
    if (r.status !== 200) {
        throw new Error(`No se pudo poner el proxy en modo ${modo} (${PROXY_ADMIN_URL} respondio ${r.status}). Esta corriendo perf/fallas/proxy-fallas.mjs?`);
    }
    log('balanzas', `proxy -> ${modo}`);
}

export function setup() {
    if (DATOS.administradores.length === 0) {
        throw new Error('usuarios.json no tiene administradores: correr perf/preparar.sh');
    }
    const r = http.get(`${BASE_URL}/nodos-perifericos?tipo=BALANZAS&size=100`, { ...admin(), tags: { name: 'GET /nodos-perifericos' } });
    const nodos = exigir(r, 'No se pudieron listar los nodos de balanzas').contenido;
    if (nodos.length === 0) {
        throw new Error('No hay nodos de balanzas registrados (pagina de nodos perifericos del backoffice; el seed registra balanzas-local)');
    }
    const nodo = __ENV.NODO ? nodos.find((n) => n.nombre === __ENV.NODO) : nodos[0];
    if (!nodo) {
        throw new Error(`No hay un nodo de balanzas llamado ${__ENV.NODO} (hay: ${nodos.map((n) => n.nombre).join(', ')})`);
    }
    log('balanzas', `nodo ${nodo.nombre} (${nodo.urlApi}), ${nodos.length} nodo(s) de balanzas registrado(s); modo ${MODO}`);

    // Que arranque sano
    nodoEncendido(nodo, true);
    if (MODO === 'colgado') {
        modoProxy('normal');
        urlDelNodo(nodo, PROXY_URL);
    }
    return { nodo: { id: nodo.id, nombre: nodo.nombre, urlApi: nodo.urlApi }, otros: nodos.length - 1 };
}

export function teardown(datos) {
    // Dejar todo como estaba aunque la prueba se haya cortado a mitad
    if (MODO === 'colgado') {
        modoProxy('normal');
        urlDelNodo(datos.nodo, datos.nodo.urlApi);
    }
    nodoEncendido(datos.nodo, true);
}

export function control(datos) {
    sleep(NORMAL);
    if (MODO === 'colgado') modoProxy('colgado');
    else nodoEncendido(datos.nodo, false);
    sleep(FALLA);
    if (MODO === 'colgado') modoProxy('normal');
    else nodoEncendido(datos.nodo, true);
}

export function frontoffice() {
    vistaFrontoffice({ fase: faseActual() });
}

export function auditoria(datos) {
    const fase = faseActual();
    const r = http.post(`${BASE_URL}/tareas/auditoria-pesaje`, null, {
        ...admin(),
        tags: { name: 'POST /tareas/auditoria-pesaje', fase },
        timeout: '120s',
    });
    let cuerpo = {};
    try {
        cuerpo = r.json() || {};
    } catch (e) {
        // sin cuerpo JSON
    }
    const sinRespuesta = cuerpo.nodosSinRespuesta || [];
    const nombre = datos.nodo.nombre;
    // Corrio con todos los nodos
    const completa = r.status === 200 && !sinRespuesta.includes(nombre);
    // Corrio con los demas nodos y dejo a este para despues (AC10)
    const sinElNodo = r.status === 200 && sinRespuesta.includes(nombre);
    // Era el unico nodo: la corrida falla de forma controlada
    const noDisponible = r.status === 503 && cuerpo.codigo === 'BALANZAS_NO_DISPONIBLE';
    // Otra corrida todavia en curso (comparten el arriendo): no es un error
    const enCurso = r.status === 409 && cuerpo.codigo === 'TAREA_EN_EJECUCION';
    const degradada = datos.otros > 0 ? sinElNodo : noDisponible;
    const resultado = completa ? 'completa' : sinElNodo ? 'sin_el_nodo' : noDisponible ? 'balanzas_no_disponible' : enCurso ? 'en_ejecucion' : `otro_${r.status}_${cuerpo.codigo || ''}`;
    duracionAuditoria.add(r.timings.duration, { fase, resultado });
    resultados.add(1, { fase, resultado });

    if (fase === 'normal') {
        check(r, { 'normal: la auditoria corre con el nodo': () => completa || enCurso }, { fase });
    } else if (fase === 'falla') {
        check(r, { 'falla: sigue sin el nodo o 503 controlado, sin colgarse': () => degradada || enCurso }, { fase });
    } else if (fase === 'recuperacion') {
        // Hasta que el breaker vuelve a probar puede seguir sin el nodo
        check(r, { 'recuperacion: completa o todavia degradada': () => completa || degradada || enCurso }, { fase });
    }
    // desde: el primer dia auditado. En la primera corrida completa despues de
    // la falla tiene que cubrir los dias que el nodo no respondio
    const resumen = r.status === 200 ? ` desde ${cuerpo.desde} hasta ${cuerpo.hasta}, ${cuerpo.pesajes} pesajes, sin respuesta: [${sinRespuesta.join(', ')}]` : ` ${cuerpo.codigo || ''}`;
    log('auditoria', `${r.status} ${resultado} en ${Math.round(r.timings.duration)} ms${resumen}`, fase);
}
