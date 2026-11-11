#!/usr/bin/env node
// Proxy HTTP con fallas a pedido, para el escenario "Sistema de Balanzas
// indisponible" en modo colgado (seccion 4.3, punto 6). sistema-balanzas
// puede apagarse por su API de control (/pesajes responde 503 enseguida),
// pero no puede quedarse sin contestar; este proxy se pone entre el nucleo y
// el nodo para probar los timeouts:
//
//   nucleo --URL del nodo--> proxy :3290 --> sistema-balanzas :3200
//
// Modos (se cambian en caliente con PUT http://localhost:3299/falla):
//   normal    reenvia todo
//   caido     deja de escuchar: el nucleo recibe "connection refused", como
//             con el nodo apagado
//   colgado   acepta la conexion y nunca contesta: prueba los timeouts
//   lento     contesta bien despues de retardoMs
//   error     contesta 503 a todo
//
//   node perf/fallas/proxy-fallas.mjs                     # 3290 -> http://localhost:3200
//   DESTINO=http://localhost:3200 PUERTO=3290 PUERTO_ADMIN=3299 node perf/fallas/proxy-fallas.mjs
//   curl -X PUT localhost:3299/falla -H 'Content-Type: application/json' -d '{"modo":"colgado"}'
//
// k6/falla-balanzas.js con MODO=colgado cambia la URL del nodo en el nucleo
// para que pase por el proxy (http://host.docker.internal:3290) y al
// terminar se la devuelve. Los headers (x-admin-token) pasan tal cual.

import http from 'node:http';

const DESTINO = new URL(process.env.DESTINO || 'http://localhost:3200');
// 3201 lo usa el README de sistema-balanzas para un segundo nodo
const PUERTO = Number(process.env.PUERTO || 3290);
const PUERTO_ADMIN = Number(process.env.PUERTO_ADMIN || 3299);
const MODOS = ['normal', 'caido', 'colgado', 'lento', 'error'];

let modo = 'normal';
let retardoMs = 8000;
const colgados = new Set();
const sockets = new Set();

function log(mensaje) {
    console.log(`${new Date().toISOString()} ${mensaje}`);
}

function reenviar(req, res) {
    const pedido = http.request(
        {
            hostname: DESTINO.hostname,
            port: DESTINO.port,
            path: req.url,
            method: req.method,
            headers: { ...req.headers, host: DESTINO.host },
        },
        (respuesta) => {
            res.writeHead(respuesta.statusCode, respuesta.headers);
            respuesta.pipe(res);
        },
    );
    pedido.on('error', (e) => {
        res.writeHead(502, { 'content-type': 'application/json' });
        res.end(JSON.stringify({ error: `proxy: ${e.message}` }));
    });
    req.pipe(pedido);
}

const proxy = http.createServer((req, res) => {
    switch (modo) {
        case 'colgado':
            // No contestar nunca: el socket queda abierto hasta que el
            // cliente corte por timeout
            colgados.add(res);
            res.on('close', () => colgados.delete(res));
            return;
        case 'lento':
            setTimeout(() => reenviar(req, res), retardoMs);
            return;
        case 'error':
            res.writeHead(503, { 'content-type': 'application/json' });
            res.end(JSON.stringify({ error: 'falla simulada' }));
            return;
        default:
            reenviar(req, res);
    }
});
proxy.on('connection', (s) => {
    sockets.add(s);
    s.on('close', () => sockets.delete(s));
});

function escuchar() {
    if (!proxy.listening) proxy.listen(PUERTO);
}

function cambiarModo(nuevo, retardo) {
    if (!MODOS.includes(nuevo)) {
        throw new Error(`modo invalido: ${nuevo} (${MODOS.join(', ')})`);
    }
    if (retardo) retardoMs = Number(retardo);
    const anterior = modo;
    modo = nuevo;
    if (nuevo === 'caido') {
        // Cerrar el puerto y cortar las conexiones abiertas (keep-alive)
        proxy.close();
        for (const s of sockets) s.destroy();
    } else {
        escuchar();
    }
    if (anterior === 'colgado' && nuevo !== 'colgado') {
        for (const r of colgados) r.destroy();
    }
    log(`modo ${anterior} -> ${modo}${modo === 'lento' ? ` (${retardoMs} ms)` : ''}`);
}

http
    .createServer((req, res) => {
        if (req.url !== '/falla') {
            res.writeHead(404).end();
            return;
        }
        if (req.method === 'GET') {
            res.writeHead(200, { 'content-type': 'application/json' });
            res.end(JSON.stringify({ modo, retardoMs }));
            return;
        }
        let cuerpo = '';
        req.on('data', (d) => (cuerpo += d));
        req.on('end', () => {
            try {
                const { modo: nuevo, retardoMs: retardo } = JSON.parse(cuerpo || '{}');
                cambiarModo(nuevo, retardo);
                res.writeHead(200, { 'content-type': 'application/json' });
                res.end(JSON.stringify({ modo, retardoMs }));
            } catch (e) {
                res.writeHead(400, { 'content-type': 'application/json' });
                res.end(JSON.stringify({ error: e.message }));
            }
        });
    })
    .listen(PUERTO_ADMIN, () => log(`admin en :${PUERTO_ADMIN} (PUT /falla {"modo": "${MODOS.join('|')}"})`));

escuchar();
log(`proxy :${PUERTO} -> ${DESTINO.origin}, modo ${modo}`);
