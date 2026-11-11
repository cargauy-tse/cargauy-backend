#!/usr/bin/env node
// Generador de carga de tracking (DA013): publica eventos de posicion en el
// topic tracking-eventos a una tasa controlada, con el mismo formato y por el
// mismo listener (EXTERNAL, TLS + SCRAM) que sistema-tracking.
//
// No reemplaza a sistema-tracking: ese simula el nodo periferico; este
// controla la tasa exacta (eventos/s por etapas, para el pico y el quiebre) y
// cuenta cada evento confirmado por Kafka, para verificar despues que no se
// perdio ninguno (AC08) con tracking/verificar.mjs.
//
//   node perf/tracking/generador.mjs perf/tracking/escenarios/nominal.json
//
// Ademas de la tasa, reproduce lo que la letra pide tolerar:
//   - duplicados: una fraccion de los eventos se vuelve a mandar mas tarde
//     (entrega at-least-once): no tienen que aparecer dos veces en Mongo
//   - desordenados: una fraccion sale con demora, despues de eventos mas
//     nuevos del mismo vehiculo (fuera de orden)
//   - parones: una fraccion de la flota pierde cobertura un rato y al
//     recuperarla manda todo lo acumulado de golpe (el pico de la letra)
//
// Las matriculas son ZP00001, ZP00002, ...: las mismas que crea
// datos/volumen.sql, asi los eventos son de vehiculos registrados. Los
// eventos llevan proveedor = perf-generador (TRACKING_PROVEEDOR para cambiarlo).
//
// Al terminar (o con Ctrl+C) deja en perf/out/tracking-<escenario>-<fecha>.json
// lo que se mando: lo lee verificar.mjs.

import { readFileSync, writeFileSync, existsSync } from 'node:fs';
import { basename, join, relative, sep } from 'node:path';
import { Kafka, logLevel, CompressionTypes } from 'kafkajs';
import { entorno, compose, OUT, marca } from '../lib/entorno.mjs';

const rutaEscenario = process.argv[2];
if (!rutaEscenario) {
    console.error('Uso: node perf/tracking/generador.mjs <escenario.json>');
    process.exit(1);
}
const escenario = JSON.parse(readFileSync(rutaEscenario, 'utf-8'));
const nombre = basename(rutaEscenario, '.json');
const env = entorno();

const VEHICULOS = escenario.vehiculos ?? 3000;
const PREFIJO = escenario.prefijo ?? 'ZP';
const DUPLICADOS = escenario.duplicados ?? 0;
const DESORDENADOS = escenario.desordenados ?? 0;
const PARONES = escenario.parones ?? [];
const ETAPAS = escenario.etapas;
const TICK_MS = 100;
const MAX_EN_VUELO = escenario.maxEnVuelo ?? 50;
// Nombre del nodo que publica (campo proveedor, como sistema-tracking): asi
// la pagina de nodos perifericos y Mongo distinguen la carga de la prueba de
// la de los nodos reales. Para verla como un nodo mas, darlo de alta en el
// backoffice (tipo Tracking) con este nombre
const PROVEEDOR = env.TRACKING_PROVEEDOR ?? escenario.proveedor ?? 'perf-generador';

// --- Conexion a Kafka (mismas variables que sistema-tracking, en perf/.env;
// por defecto, el Kafka local y el certificado de su contenedor)
if (!env.KAFKA_PASSWORD) {
    console.error('Falta KAFKA_PASSWORD en perf/.env (ver perf/.env.example)');
    process.exit(1);
}
const brokers = (env.KAFKA_BROKERS ?? 'localhost:29092').split(',');
let ca = env.KAFKA_CA_CERT_PATH ?? join(OUT, 'kafka-ca.pem');
if (!existsSync(ca)) {
    console.log(`Copiando el certificado de Kafka a ${ca}`);
    compose(['cp', 'kafka:/etc/kafka/secrets/kafka-ca.pem', ca]);
}
const kafka = new Kafka({
    clientId: 'perf-tracking',
    brokers,
    logLevel: logLevel.ERROR,
    ssl: { ca: [readFileSync(ca, 'utf-8')] },
    sasl: {
        mechanism: 'scram-sha-512',
        username: env.KAFKA_USERNAME ?? 'tracking',
        password: env.KAFKA_PASSWORD,
    },
});
const topic = env.KAFKA_TOPIC ?? 'tracking-eventos';
const productor = kafka.producer({ allowAutoTopicCreation: false });

// --- Flota: posicion y reloj propio por vehiculo. El reloj es estrictamente
// creciente, asi dos eventos del mismo vehiculo nunca comparten timestamp
// (el id en Mongo es matricula_timestamp) y cada evento generado es unico.
const ancho = Math.max(5, String(VEHICULOS).length);
const flota = Array.from({ length: VEHICULOS }, (_, i) => ({
    matricula: PREFIJO + String(i + 1).padStart(ancho, '0'),
    lat: -34.9011 + (Math.random() - 0.5) * 3,
    lon: -56.1645 + (Math.random() - 0.5) * 3,
    ultimo: 0,
}));
let siguiente = 0;

function evento() {
    const indice = siguiente;
    const v = flota[indice];
    siguiente = (siguiente + 1) % flota.length;
    const ahora = Date.now();
    v.ultimo = Math.max(ahora, v.ultimo + 1);
    v.lat += (Math.random() - 0.5) * 0.003;
    v.lon += (Math.random() - 0.5) * 0.003;
    return {
        indice,
        key: v.matricula,
        value: JSON.stringify({
            matricula: v.matricula,
            timestamp: new Date(v.ultimo).toISOString(),
            // Nunca enteros: el validator de Mongo exige double
            geom: { type: 'Point', coordinates: [v.lon + 1e-7, v.lat + 1e-7] },
            proveedor: PROVEEDOR,
        }),
    };
}

// --- Contadores
const c = {
    generados: 0, // eventos unicos creados
    confirmados: 0, // eventos unicos que Kafka confirmo
    reenviosConfirmados: 0, // duplicados confirmados
    fallidos: 0, // eventos unicos que no se pudieron publicar
    desordenados: 0,
    retenidosPorParon: 0,
};
const retenidos = []; // { liberarEn, mensaje, duplicado }
let enVuelo = 0;
let atrasados = []; // mensajes que no entraron por MAX_EN_VUELO

function tasaEn(segundo) {
    let t = 0;
    let anterior = ETAPAS[0].desde ?? ETAPAS[0].eventosPorSegundo;
    for (const etapa of ETAPAS) {
        // Cada etapa va de 'desde' (o la tasa en que termino la anterior) a
        // 'eventosPorSegundo', lineal
        const desde = etapa.desde ?? anterior;
        if (segundo < t + etapa.segundos) {
            return desde + ((etapa.eventosPorSegundo - desde) * (segundo - t)) / etapa.segundos;
        }
        t += etapa.segundos;
        anterior = etapa.eventosPorSegundo;
    }
    return null; // termino
}
const duracionTotal = ETAPAS.reduce((a, e) => a + e.segundos, 0);

function enParon(indice, segundo) {
    return PARONES.find(
        (p) => segundo >= p.desdeSegundo && segundo < p.desdeSegundo + p.duracionSegundos && indice < flota.length * (p.fraccionVehiculos ?? 1),
    );
}

function enviar(mensajes) {
    if (mensajes.length === 0) return;
    enVuelo++;
    productor
        .send({ topic, messages: mensajes.map(({ key, value }) => ({ key, value })), compression: CompressionTypes.None })
        .then(() => {
            for (const m of mensajes) {
                if (m.duplicado) c.reenviosConfirmados++;
                else c.confirmados++;
            }
        })
        .catch((err) => {
            for (const m of mensajes) if (!m.duplicado) c.fallidos++;
            console.error(`Fallo un envio de ${mensajes.length} eventos: ${err.message}`);
        })
        .finally(() => enVuelo--);
}

await productor.connect();
console.log(`Conectado a ${brokers.join(',')}; escenario ${nombre}: ${VEHICULOS} vehiculos, ${duracionTotal} s, proveedor ${PROVEEDOR}`);

const inicio = Date.now();
const lineasLog = ['segundo,objetivo_ev_s,confirmados_ev_s,en_vuelo,atrasados,fallidos'];
let acumulado = 0;
let ultimoTick = Date.now();
let ultimoReporte = { t: inicio, confirmados: 0 };
let terminado = false;

function resumen() {
    return {
        escenario: nombre,
        configuracion: escenario,
        prefijo: PREFIJO,
        proveedor: PROVEEDOR,
        vehiculos: VEHICULOS,
        inicio: new Date(inicio).toISOString(),
        fin: new Date().toISOString(),
        ...c,
        eventosUnicosEsperadosEnMongo: c.confirmados,
    };
}

async function terminar(motivo) {
    if (terminado) return;
    terminado = true;
    clearInterval(reloj);
    // Liberar lo retenido (parones y desordenados) y esperar las confirmaciones
    const pendientes = retenidos.splice(0).map((r) => r.mensaje);
    for (let i = 0; i < pendientes.length; i += 500) enviar(pendientes.slice(i, i + 500));
    for (let i = 0; i < atrasados.length; i += 500) enviar(atrasados.slice(i, i + 500));
    atrasados = [];
    while (enVuelo > 0) await new Promise((r) => setTimeout(r, 100));
    await productor.disconnect();
    const archivo = join(OUT, `tracking-${nombre}-${marca(new Date(inicio))}.json`);
    writeFileSync(archivo, JSON.stringify(resumen(), null, 2));
    writeFileSync(archivo.replace(/\.json$/, '.csv'), lineasLog.join('\n') + '\n');
    console.log(`${motivo}. Confirmados ${c.confirmados} eventos unicos (+${c.reenviosConfirmados} duplicados), fallidos ${c.fallidos}.`);
    // Relativa y con /: se copia y pega igual en Git Bash y en PowerShell
    const ruta = relative(process.cwd(), archivo).split(sep).join('/');
    console.log(`Resumen: ${ruta}`);
    console.log('Para verificar, copiar y correr:');
    console.log(`  node perf/tracking/verificar.mjs ${ruta}`);
    process.exit(0);
}

process.on('SIGINT', () => terminar('Cortado con Ctrl+C'));
process.on('SIGTERM', () => terminar('Cortado'));

const reloj = setInterval(() => {
    const ahora = Date.now();
    const segundo = (ahora - inicio) / 1000;
    const tasa = tasaEn(segundo);
    if (tasa === null) {
        terminar('Escenario terminado');
        return;
    }

    // Eventos de este tick segun el tiempo que paso de verdad desde el
    // anterior (en Windows setInterval(100) dispara cada ~110 ms y con un
    // valor fijo la tasa real quedaba 7 % abajo). La parte fraccionaria se
    // acumula para el siguiente
    acumulado += (tasa * (ahora - ultimoTick)) / 1000;
    ultimoTick = ahora;
    const cantidad = Math.floor(acumulado);
    acumulado -= cantidad;

    const lote = [];
    for (let i = 0; i < cantidad; i++) {
        const e = evento();
        c.generados++;
        const paron = enParon(e.indice, segundo);
        if (paron) {
            // Sin cobertura: se manda todo junto al final del paron
            c.retenidosPorParon++;
            retenidos.push({ liberarEn: inicio + (paron.desdeSegundo + paron.duracionSegundos) * 1000, mensaje: e });
        } else if (Math.random() < DESORDENADOS) {
            // Llega tarde: despues de eventos mas nuevos del mismo vehiculo
            c.desordenados++;
            retenidos.push({ liberarEn: ahora + 5000 + Math.random() * 55000, mensaje: e });
        } else {
            lote.push(e);
        }
        if (Math.random() < DUPLICADOS) {
            retenidos.push({ liberarEn: ahora + 1000 + Math.random() * 30000, mensaje: { ...e, duplicado: true } });
        }
    }

    // Retenidos que ya corresponde mandar
    if (retenidos.length) {
        retenidos.sort((a, b) => a.liberarEn - b.liberarEn);
        while (retenidos.length && retenidos[0].liberarEn <= ahora) lote.push(retenidos.shift().mensaje);
    }

    // Si Kafka no da abasto no se acumulan envios sin limite: lo que no entra
    // queda atrasado y el log lo muestra (la tasa confirmada cae por debajo
    // de la objetivo: el productor o el broker son el cuello de botella)
    const todo = atrasados.concat(lote);
    atrasados = [];
    for (let i = 0; i < todo.length; i += 500) {
        if (enVuelo >= MAX_EN_VUELO) {
            atrasados = todo.slice(i);
            break;
        }
        enviar(todo.slice(i, i + 500));
    }

    if (ahora - ultimoReporte.t >= 10000) {
        const confirmadosPorSegundo = ((c.confirmados + c.reenviosConfirmados - ultimoReporte.confirmados) * 1000) / (ahora - ultimoReporte.t);
        ultimoReporte = { t: ahora, confirmados: c.confirmados + c.reenviosConfirmados };
        lineasLog.push([Math.round(segundo), tasa.toFixed(1), confirmadosPorSegundo.toFixed(1), enVuelo, atrasados.length, c.fallidos].join(','));
        console.log(
            `t=${Math.round(segundo)}s objetivo ${tasa.toFixed(0)} ev/s, confirmados ${confirmadosPorSegundo.toFixed(0)} ev/s, ` +
                `total ${c.confirmados}, retenidos ${retenidos.length}, atrasados ${atrasados.length}, fallidos ${c.fallidos}`,
        );
    }
}, TICK_MS);
