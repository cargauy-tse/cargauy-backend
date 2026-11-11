#!/usr/bin/env node
// Analiza la salida CSV de k6 (perf/k6.sh la deja en out/<prueba>.csv.gz):
// tiempos por minuto, si se degradan a lo largo de la prueba (AC09) y, en el
// escenario de quiebre, a que tasa se dejo de cumplir el SLO.
//
//   node perf/analizar.mjs perf/out/frontoffice-sostenida-20261102-1030.csv.gz
//
// Escribe al lado del CSV:
//   <prueba>-por-minuto.csv   una fila por minuto (para graficar en el informe)
//   <prueba>-informe.md       resumen, degradacion, quiebre y p95 por consulta
//   <prueba>-grafico.svg      p95 y pedidos/s por minuto
// Sin dependencias: solo Node 18+.

import { createReadStream, writeFileSync } from 'node:fs';
import { createGunzip } from 'node:zlib';
import { createInterface } from 'node:readline';

const SLO_MS = 500;
// Criterio de degradacion (AC09): el p95 del ultimo tercio de la prueba no
// puede superar al del primer tercio en mas de 20 % y 50 ms
const DEGRADACION_RELATIVA = 0.2;
const DEGRADACION_ABSOLUTA_MS = 50;

const archivo = process.argv[2];
if (!archivo) {
    console.error('Uso: node perf/analizar.mjs <salida de k6 .csv o .csv.gz>');
    process.exit(1);
}
const base = archivo.replace(/\.csv(\.gz)?$/, '');

function percentil(valores, p) {
    if (valores.length === 0) return null;
    const ordenados = Float64Array.from(valores).sort();
    const i = Math.min(ordenados.length - 1, Math.ceil((p / 100) * ordenados.length) - 1);
    return ordenados[Math.max(0, i)];
}

function etiquetas(extra) {
    const r = {};
    if (!extra) return r;
    for (const par of extra.split('&')) {
        const [k, v] = par.split('=');
        r[decodeURIComponent(k)] = decodeURIComponent(v ?? '');
    }
    return r;
}

// Separa una linea CSV de k6 (las URLs pueden venir entre comillas)
function campos(linea) {
    const r = [];
    let actual = '';
    let comillas = false;
    for (let i = 0; i < linea.length; i++) {
        const c = linea[i];
        if (comillas) {
            if (c === '"' && linea[i + 1] === '"') { actual += '"'; i++; }
            else if (c === '"') comillas = false;
            else actual += c;
        } else if (c === '"') comillas = true;
        else if (c === ',') { r.push(actual); actual = ''; }
        else actual += c;
    }
    r.push(actual);
    return r;
}

const minutos = new Map(); // minuto -> { duraciones, fallas, total, objetivo }
const porConsulta = new Map(); // name -> duraciones
let inicio = null;
let fin = null;
let columnas = null;

function minuto(m) {
    if (!minutos.has(m)) minutos.set(m, { duraciones: [], fallas: 0, total: 0, objetivo: [] });
    return minutos.get(m);
}

const entrada = createReadStream(archivo);
const lineas = createInterface({ input: archivo.endsWith('.gz') ? entrada.pipe(createGunzip()) : entrada });

for await (const linea of lineas) {
    if (!columnas) {
        columnas = Object.fromEntries(campos(linea).map((c, i) => [c, i]));
        continue;
    }
    const f = campos(linea);
    const metrica = f[columnas.metric_name];
    if (metrica !== 'http_req_duration' && metrica !== 'http_req_failed' && metrica !== 'vistas_por_segundo_objetivo') {
        continue;
    }
    const t = Number(f[columnas.timestamp]);
    inicio = inicio === null ? t : Math.min(inicio, t);
    fin = fin === null ? t : Math.max(fin, t);
    const valor = Number(f[columnas.metric_value]);
    if (metrica === 'vistas_por_segundo_objetivo') {
        minuto(Math.floor(t / 60)).objetivo.push(valor);
        continue;
    }
    if (etiquetas(f[columnas.extra_tags]).tipo !== 'consulta') continue;
    const m = minuto(Math.floor(t / 60));
    if (metrica === 'http_req_failed') {
        m.total++;
        if (valor === 1) m.fallas++;
    } else {
        m.duraciones.push(valor);
        const nombre = f[columnas.name];
        if (!porConsulta.has(nombre)) porConsulta.set(nombre, []);
        porConsulta.get(nombre).push(valor);
    }
}

if (minutos.size === 0) {
    console.error('El CSV no tiene consultas del frontoffice (tag tipo=consulta)');
    process.exit(1);
}

const claves = [...minutos.keys()].sort((a, b) => a - b);
const primero = claves[0];
const filas = claves.map((k) => {
    const m = minutos.get(k);
    return {
        minuto: k - primero + 1,
        hora: new Date(k * 60000).toISOString().slice(11, 16),
        pedidos: m.total,
        pedidosPorSegundo: m.total / 60,
        p50: percentil(m.duraciones, 50),
        p95: percentil(m.duraciones, 95),
        p99: percentil(m.duraciones, 99),
        errores: m.total ? m.fallas / m.total : 0,
        objetivo: m.objetivo.length ? m.objetivo.reduce((a, b) => a + b, 0) / m.objetivo.length : null,
    };
});
// El ultimo minuto suele estar incompleto (la prueba corta a mitad)
const completas = filas.length > 2 ? filas.slice(0, -1) : filas;

const fmt = (v, d = 0) => (v === null || v === undefined ? '-' : Number(v).toFixed(d));

writeFileSync(
    `${base}-por-minuto.csv`,
    'minuto,hora_utc,pedidos,pedidos_por_s,p50_ms,p95_ms,p99_ms,errores_pct,vistas_objetivo_por_s\n' +
        filas
            .map((r) => [r.minuto, r.hora, r.pedidos, fmt(r.pedidosPorSegundo, 2), fmt(r.p50, 1), fmt(r.p95, 1), fmt(r.p99, 1), fmt(r.errores * 100, 2), fmt(r.objetivo, 1)].join(','))
            .join('\n') +
        '\n',
);

// --- Degradacion: primer tercio contra ultimo tercio (sin el minuto 1, de calentamiento)
const todas = [...minutos.entries()].sort((a, b) => a[0] - b[0]);
const utiles = todas.slice(1, todas.length > 3 ? -1 : undefined);
let degradacion = null;
// Solo tiene sentido con carga constante (nominal, sostenida): en el pico y
// el quiebre la carga cambia a proposito
const cargaVariable = /-(pico|quiebre)-/.test(archivo) || filas.some((r) => r.objetivo !== null);
if (utiles.length >= 3 && !cargaVariable) {
    const tercio = Math.max(1, Math.floor(utiles.length / 3));
    const durs = (tramo) => tramo.flatMap(([, m]) => m.duraciones);
    const p95Inicio = percentil(durs(utiles.slice(0, tercio)), 95);
    const p95Final = percentil(durs(utiles.slice(-tercio)), 95);
    // Pendiente de la recta de minimos cuadrados del p95 por minuto
    const puntos = utiles.map(([k, m], i) => [i, percentil(m.duraciones, 95)]).filter(([, y]) => y !== null);
    const n = puntos.length;
    const sx = puntos.reduce((a, [x]) => a + x, 0);
    const sy = puntos.reduce((a, [, y]) => a + y, 0);
    const sxy = puntos.reduce((a, [x, y]) => a + x * y, 0);
    const sxx = puntos.reduce((a, [x]) => a + x * x, 0);
    const pendiente = n > 1 ? (n * sxy - sx * sy) / (n * sxx - sx * sx) : 0;
    const aumento = p95Final - p95Inicio;
    const degrada = aumento > DEGRADACION_ABSOLUTA_MS && aumento > p95Inicio * DEGRADACION_RELATIVA;
    degradacion = { tercio, p95Inicio, p95Final, aumento, pendiente, degrada };
}

// --- Quiebre: primer minuto completo en que no se cumple el SLO
const conObjetivo = completas.some((r) => r.objetivo !== null);
const quiebre = completas.find((r) => r.p95 > SLO_MS || r.errores > 0.01);

// --- Totales
const todasDuraciones = completas.length ? [...minutos.values()].flatMap((m) => m.duraciones) : [];
const totalPedidos = filas.reduce((a, r) => a + r.pedidos, 0);
const totalFallas = [...minutos.values()].reduce((a, m) => a + m.fallas, 0);
const p95Total = percentil(todasDuraciones, 95);

let md = `# Analisis de ${archivo.split(/[\\/]/).pop()}\n\n`;
md += `- Duracion: ${Math.round((fin - inicio) / 60)} min (${new Date(inicio * 1000).toISOString()} a ${new Date(fin * 1000).toISOString()})\n`;
md += `- Consultas del frontoffice: ${totalPedidos} (${fmt(totalPedidos / Math.max(1, fin - inicio), 1)}/s en promedio), errores ${fmt((100 * totalFallas) / Math.max(1, totalPedidos), 2)} %\n`;
md += `- p95 de toda la prueba: ${fmt(p95Total, 1)} ms -> SLO AC07 (p95 < ${SLO_MS} ms): **${p95Total < SLO_MS ? 'cumple' : 'no cumple'}**\n\n`;

if (cargaVariable) {
    md += `## Degradacion a lo largo de la prueba (AC09)\n\nNo aplica: la carga de este escenario no es constante. Ver el escenario sostenida.\n\n`;
} else if (degradacion) {
    md += `## Degradacion a lo largo de la prueba (AC09)\n\n`;
    md += `Se compara el p95 del primer tercio con el del ultimo (${degradacion.tercio} min cada uno, sin el primer minuto de calentamiento ni el ultimo incompleto). `;
    md += `Criterio: hay degradacion si el p95 final supera al inicial en mas de ${DEGRADACION_RELATIVA * 100} % y en mas de ${DEGRADACION_ABSOLUTA_MS} ms.\n\n`;
    md += `| p95 primer tercio | p95 ultimo tercio | diferencia | tendencia del p95 por minuto | resultado |\n|---|---|---|---|---|\n`;
    md += `| ${fmt(degradacion.p95Inicio, 1)} ms | ${fmt(degradacion.p95Final, 1)} ms | ${fmt(degradacion.aumento, 1)} ms | ${fmt(degradacion.pendiente, 2)} ms/min | **${degradacion.degrada ? 'se degrada' : 'no se degrada'}** |\n\n`;
}

if (conObjetivo) {
    md += `## Punto de quiebre\n\n`;
    if (quiebre) {
        md += `El SLO se deja de cumplir en el minuto ${quiebre.minuto}: tasa objetivo ~${fmt(quiebre.objetivo, 0)} vistas/s, ${fmt(quiebre.pedidosPorSegundo, 1)} consultas/s atendidas, p95 ${fmt(quiebre.p95, 0)} ms, errores ${fmt(quiebre.errores * 100, 2)} %.\n`;
        const ultimoBueno = completas.filter((r) => r.minuto < quiebre.minuto).pop();
        if (ultimoBueno) {
            md += `El ultimo minuto dentro del SLO fue el ${ultimoBueno.minuto} (~${fmt(ultimoBueno.objetivo, 0)} vistas/s, ${fmt(ultimoBueno.pedidosPorSegundo, 1)} consultas/s, p95 ${fmt(ultimoBueno.p95, 0)} ms).\n`;
        }
        md += `\nCruzar ese minuto con el monitor (CPU por contenedor, pool de conexiones, lag) para identificar el cuello de botella.\n\n`;
    } else {
        md += `El SLO se cumplio en todos los minutos completos: el quiebre esta por encima de la tasa maxima probada (subir TASA_MAXIMA).\n\n`;
    }
}

md += `## p95 por consulta\n\n| consulta | pedidos | p50 | p95 | p99 | max | SLO |\n|---|---|---|---|---|---|---|\n`;
for (const [nombre, d] of [...porConsulta.entries()].sort((a, b) => percentil(b[1], 95) - percentil(a[1], 95))) {
    const p95 = percentil(d, 95);
    md += `| ${nombre} | ${d.length} | ${fmt(percentil(d, 50), 1)} | ${fmt(p95, 1)} | ${fmt(percentil(d, 99), 1)} | ${fmt(Math.max(...d), 1)} | ${p95 < SLO_MS ? 'ok' : '**no**'} |\n`;
}

md += `\n## Por minuto\n\n| min | hora UTC | consultas/s | p50 | p95 | p99 | errores |${conObjetivo ? ' vistas/s objetivo |' : ''}\n|---|---|---|---|---|---|---|${conObjetivo ? '---|' : ''}\n`;
for (const r of filas) {
    md += `| ${r.minuto} | ${r.hora} | ${fmt(r.pedidosPorSegundo, 1)} | ${fmt(r.p50, 0)} | ${fmt(r.p95, 0)} | ${fmt(r.p99, 0)} | ${fmt(r.errores * 100, 2)} % |${conObjetivo ? ` ${fmt(r.objetivo, 0)} |` : ''}\n`;
}
writeFileSync(`${base}-informe.md`, md);

// --- Grafico SVG: p95 (eje izquierdo) y consultas/s (eje derecho), sin el
// ultimo minuto incompleto
const W = 900, H = 380, M = { i: 60, d: 60, s: 30, a: 45 };
const ancho = W - M.i - M.d, alto = H - M.s - M.a;
const maxP95 = Math.max(SLO_MS * 1.2, ...completas.map((r) => r.p95 || 0));
const maxRps = Math.max(1, ...completas.map((r) => r.pedidosPorSegundo));
const x = (i) => M.i + (completas.length > 1 ? (i / (completas.length - 1)) * ancho : ancho / 2);
const yMs = (v) => M.s + alto - (v / maxP95) * alto;
const yRps = (v) => M.s + alto - (v / maxRps) * alto;
const linea = (sel) => completas.map((r, i) => `${i ? 'L' : 'M'}${x(i).toFixed(1)},${sel(r).toFixed(1)}`).join(' ');
let svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${W} ${H}" font-family="sans-serif" font-size="12">\n`;
svg += `<rect width="${W}" height="${H}" fill="white"/>\n`;
for (let k = 0; k <= 4; k++) {
    const v = (maxP95 * k) / 4;
    svg += `<line x1="${M.i}" x2="${M.i + ancho}" y1="${yMs(v)}" y2="${yMs(v)}" stroke="#e5e5e5"/><text x="${M.i - 6}" y="${yMs(v) + 4}" text-anchor="end" fill="#1f5fa8">${v.toFixed(0)}</text>\n`;
    const r = (maxRps * k) / 4;
    svg += `<text x="${M.i + ancho + 6}" y="${yRps(r) + 4}" fill="#b35c00">${r.toFixed(1)}</text>\n`;
}
svg += `<line x1="${M.i}" x2="${M.i + ancho}" y1="${yMs(SLO_MS)}" y2="${yMs(SLO_MS)}" stroke="#c0392b" stroke-dasharray="6 4"/><text x="${M.i + 4}" y="${yMs(SLO_MS) - 4}" fill="#c0392b">SLO ${SLO_MS} ms</text>\n`;
svg += `<path d="${linea((r) => yRps(r.pedidosPorSegundo))}" fill="none" stroke="#b35c00" stroke-width="1.5" opacity="0.7"/>\n`;
svg += `<path d="${linea((r) => yMs(r.p95 || 0))}" fill="none" stroke="#1f5fa8" stroke-width="2"/>\n`;
svg += `<text x="${M.i}" y="18" fill="#1f5fa8">p95 (ms)</text><text x="${M.i + ancho}" y="18" text-anchor="end" fill="#b35c00">consultas/s</text>\n`;
svg += `<text x="${M.i + ancho / 2}" y="${H - 10}" text-anchor="middle" fill="#555">minuto de la prueba (1 a ${completas.length})</text>\n`;
svg += `</svg>\n`;
writeFileSync(`${base}-grafico.svg`, svg);

console.log(md.split('\n## p95 por consulta')[0]);
console.log(`Escrito: ${base}-informe.md, ${base}-por-minuto.csv, ${base}-grafico.svg`);
