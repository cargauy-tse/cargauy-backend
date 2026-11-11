#!/usr/bin/env node
// Verifica en Mongo lo que mando generador.mjs (AC08 y AC12):
//   - sin perdida: cada evento unico que Kafka confirmo esta en
//     eventos_tracking (se espera hasta que la ingesta termine de procesar)
//   - idempotencia: los duplicados no generan documentos de mas
//   - latencia de punta a punta (recibidoEn - timestamp del evento) y tasa
//     de ingesta por segundo
//
//   node perf/tracking/verificar.mjs perf/out/tracking-nominal-20261102-1030.json [--esperar 300]
//   node perf/tracking/verificar.mjs --limpiar     # borra todos los eventos ZP de Mongo
//
// Por defecto corre mongosh dentro del contenedor mongodb con el usuario root
// del compose. Con DEPLOY_MONGO_URI (perf/.env) corre el mongosh local contra
// esa base, por ejemplo la del despliegue; la URI tiene que incluir la base
// (mongodb://<usuario>:<clave>@<host>:<puerto>/<base>?authSource=admin).

import { readFileSync, writeFileSync, mkdtempSync, rmSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { compose, entorno } from '../lib/entorno.mjs';

const MONGO_URI = entorno().DEPLOY_MONGO_URI;

function mongoshLocal(script) {
    // La URI va dentro del script (connect) y no como argumento, para que la
    // clave no quede a la vista en la lista de procesos
    const dir = mkdtempSync(join(tmpdir(), 'perf-verificar-'));
    const archivo = join(dir, 'script.js');
    writeFileSync(archivo, `db = connect(${JSON.stringify(MONGO_URI)});\n${script}`, { mode: 0o600 });
    try {
        const r = spawnSync('mongosh', ['--nodb', '--quiet', '--file', archivo], {
            encoding: 'utf-8',
            maxBuffer: 64 * 1024 * 1024,
        });
        if (r.error) {
            throw new Error(`No se pudo correr mongosh (${r.error.message}); instalarlo (brew install mongosh) o sacar DEPLOY_MONGO_URI de perf/.env`);
        }
        if (r.status !== 0) {
            throw new Error(`mongosh fallo:\n${r.stderr || r.stdout}`);
        }
        return r.stdout;
    } finally {
        rmSync(dir, { recursive: true, force: true });
    }
}

function mongoshEnContenedor(script) {
    return compose(
        [
            'exec', '-T', 'mongodb', 'sh', '-c',
            'mongosh --quiet -u "$MONGO_INITDB_ROOT_USERNAME" -p "$MONGO_INITDB_ROOT_PASSWORD" --authenticationDatabase admin "$MONGO_INITDB_DATABASE" --file /dev/stdin',
        ],
        { entrada: script },
    );
}

function mongosh(script) {
    const salida = MONGO_URI ? mongoshLocal(script) : mongoshEnContenedor(script);
    const json = salida.trim().split('\n').filter((l) => l.startsWith('{')).pop();
    if (!json) {
        throw new Error(`mongosh no devolvio JSON:\n${salida}`);
    }
    return JSON.parse(json);
}

const args = process.argv.slice(2);

if (args[0] === '--limpiar') {
    const r = mongosh(`print(JSON.stringify({ borrados: db.eventos_tracking.deleteMany({ matricula: /^ZP[0-9]+$/ }).deletedCount }));`);
    console.log(`Eventos de prueba (ZP) borrados de Mongo: ${r.borrados}`);
    process.exit(0);
}

const archivo = args[0];
if (!archivo) {
    console.error('Uso: node perf/tracking/verificar.mjs <perf/out/tracking-...json> [--esperar SEGUNDOS] | --limpiar');
    process.exit(1);
}
const iEsperar = args.indexOf('--esperar');
const esperarSegundos = iEsperar >= 0 ? Number(args[iEsperar + 1]) : 300;
const enviado = JSON.parse(readFileSync(archivo, 'utf-8'));

// Ventana de timestamps de los eventos de la corrida: el generador les pone
// la hora de creacion (los retenidos tambien), asi que caen entre inicio y fin
// Con proveedor (generadores de despues del 04/11), solo los eventos de este
// generador
const filtro = `{
    matricula: { $regex: '^${enviado.prefijo}[0-9]+$' },${enviado.proveedor ? `
    proveedor: ${JSON.stringify(enviado.proveedor)},` : ''}
    timestamp: { $gte: new Date(${JSON.stringify(enviado.inicio)}), $lte: new Date(${JSON.stringify(enviado.fin)}) }
}`;

function contar() {
    return mongosh(`print(JSON.stringify({ n: db.eventos_tracking.countDocuments(${filtro}) }));`).n;
}

const esperados = enviado.eventosUnicosEsperadosEnMongo;
console.log(`Kafka confirmo ${esperados} eventos unicos (+${enviado.reenviosConfirmados} duplicados). Buscando en Mongo...`);

let encontrados = contar();
const limite = Date.now() + esperarSegundos * 1000;
let anterior = -1;
while (encontrados < esperados && Date.now() < limite) {
    if (encontrados !== anterior) {
        console.log(`  ${encontrados} de ${esperados} (la ingesta todavia esta procesando)`);
        anterior = encontrados;
    }
    await new Promise((r) => setTimeout(r, 5000));
    encontrados = contar();
}

const estadisticas = mongosh(`
const filtro = ${filtro};
const latencia = db.eventos_tracking.aggregate([
    { $match: filtro },
    // $subtract de dos fechas da un entero largo: a double para que $max
    // salga como numero en el JSON
    { $project: { ms: { $toDouble: { $subtract: ['$recibidoEn', '$timestamp'] } } } },
    { $group: {
        _id: null,
        p: { $percentile: { input: '$ms', p: [0.5, 0.95, 0.99], method: 'approximate' } },
        max: { $max: '$ms' }
    } }
], { allowDiskUse: true }).toArray()[0] || { p: [null, null, null], max: null };
const porSegundo = db.eventos_tracking.aggregate([
    { $match: filtro },
    { $group: { _id: { $dateTrunc: { date: '$recibidoEn', unit: 'second' } }, n: { $sum: 1 } } },
    { $group: { _id: null, maximo: { $max: '$n' }, promedio: { $avg: '$n' }, segundos: { $sum: 1 },
        primero: { $min: '$_id' }, ultimo: { $max: '$_id' } } }
], { allowDiskUse: true }).toArray()[0] || {};
// Por si algun valor sigue siendo Long/Decimal: todo a numero de JS
const num = (v) => (v === null || v === undefined ? null : Number(v.toString()));
latencia.p = (latencia.p || []).map(num);
latencia.max = num(latencia.max);
print(JSON.stringify({ latencia, porSegundo: { ...porSegundo, maximo: num(porSegundo.maximo), promedio: num(porSegundo.promedio) } }));
`);

const perdidos = esperados - encontrados;
const resultado = {
    archivo,
    escenario: enviado.escenario,
    confirmadosPorKafka: esperados,
    duplicadosEnviados: enviado.reenviosConfirmados,
    desordenadosEnviados: enviado.desordenados,
    retenidosPorParon: enviado.retenidosPorParon,
    fallidosAlPublicar: enviado.fallidos,
    enMongo: encontrados,
    perdidos,
    latenciaMs: {
        p50: estadisticas.latencia.p[0],
        p95: estadisticas.latencia.p[1],
        p99: estadisticas.latencia.p[2],
        max: estadisticas.latencia.max,
    },
    ingestaPorSegundo: {
        maximo: estadisticas.porSegundo.maximo,
        promedio: estadisticas.porSegundo.promedio,
        primero: estadisticas.porSegundo.primero,
        ultimo: estadisticas.porSegundo.ultimo,
    },
};
writeFileSync(archivo.replace(/\.json$/, '-verificacion.json'), JSON.stringify(resultado, null, 2));

const ms = (v) => (v === null || v === undefined ? '-' : `${Math.round(v)} ms`);
console.log(`
Resultado (${enviado.escenario})
  Confirmados por Kafka:  ${esperados} unicos, ${enviado.reenviosConfirmados} duplicados, ${enviado.desordenados} fuera de orden, ${enviado.retenidosPorParon} retenidos por paron
  En Mongo:               ${encontrados}
  Perdidos:               ${perdidos} -> AC08 ${perdidos === 0 ? 'CUMPLE (sin perdida)' : 'NO CUMPLE'}
  Duplicados en Mongo:    ${encontrados > esperados ? encontrados - esperados : 0} -> AC12 ${encontrados <= esperados ? 'CUMPLE (idempotente)' : 'NO CUMPLE'}
  Latencia punta a punta: p50 ${ms(resultado.latenciaMs.p50)}, p95 ${ms(resultado.latenciaMs.p95)}, p99 ${ms(resultado.latenciaMs.p99)}, max ${ms(resultado.latenciaMs.max)}
                          (incluye la demora a proposito de los desordenados y los parones)
  Ingesta:                max ${resultado.ingestaPorSegundo.maximo ?? '-'} ev/s, promedio ${resultado.ingestaPorSegundo.promedio?.toFixed?.(1) ?? '-'} ev/s
`);
if (perdidos > 0) {
    console.log(`Si la ingesta seguia procesando, volver a correr con --esperar mas largo. Si no, mirar los logs de wildfly-ingesta.`);
}
process.exit(perdidos === 0 ? 0 : 2);
