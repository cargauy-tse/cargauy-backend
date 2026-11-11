// Piezas compartidas por los scripts de k6: configuracion, sesiones (JWT
// firmados con el JWT_SECRET del backend), datos de prueba y la mezcla de
// consultas del frontoffice.
//
// Variables de entorno (k6 -e o las pone perf/k6.sh):
//   BASE_URL     API del componente central (por defecto http://localhost:8080/api)
//   JWT_SECRET   la del backend probado, en perf/.env: firma las sesiones de prueba
//   USUARIOS     JSON de perf/preparar.sh (por defecto ../out/usuarios.json)
//   PESOS        mezcla de roles por vista, "publico,encargado,funcionario"
//                (por defecto 50,40,10)

import http from 'k6/http';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import exec from 'k6/execution';
import { check } from 'k6';
import { SharedArray } from 'k6/data';
import { Counter } from 'k6/metrics';

export const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8080/api').replace(/\/$/, '');

// SharedArray: una sola copia en memoria para todos los VUs
const datos = new SharedArray('usuarios', () => [
    JSON.parse(open(__ENV.USUARIOS || '../out/usuarios.json')),
])[0];

export const DATOS = datos;

export const erroresPorCodigo = new Counter('errores_por_codigo');

function base64url(texto) {
    return encoding.b64encode(texto, 'rawurl');
}

const tokens = {};

/**
 * JWT de sesion para un usuario y rol, igual al que emite ServicioJwt (HS256,
 * emisor cargauy, sub = id del usuario, claim rol). Se firma una vez por VU y
 * se reusa: la prueba mide las consultas, no el login (que pasa por gub.uy).
 */
export function token(usuarioId, rol) {
    const clave = `${usuarioId}:${rol}`;
    if (tokens[clave]) {
        return tokens[clave];
    }
    if (!__ENV.JWT_SECRET) {
        throw new Error('Falta JWT_SECRET (definirla en perf/.env); usar perf/k6.sh');
    }
    const ahora = Math.floor(Date.now() / 1000);
    const cabecera = base64url(JSON.stringify({ alg: 'HS256', typ: 'JWT' }));
    const cuerpo = base64url(JSON.stringify({
        iss: 'cargauy',
        sub: usuarioId,
        rol,
        iat: ahora,
        // Mas que cualquier prueba; el backend solo mira la firma y el vencimiento
        exp: ahora + 12 * 3600,
    }));
    const firma = crypto.hmac('sha256', __ENV.JWT_SECRET, `${cabecera}.${cuerpo}`, 'base64rawurl');
    tokens[clave] = `${cabecera}.${cuerpo}.${firma}`;
    return tokens[clave];
}

export function al(lista) {
    return lista[Math.floor(Math.random() * lista.length)];
}

/** Parametros de una consulta GET: nombre agrupa las URLs con ids distintos. */
function parametros(nombre, rol, jwt, extra = {}) {
    const headers = { Accept: 'application/json' };
    if (jwt) {
        headers.Authorization = `Bearer ${jwt}`;
    }
    return {
        headers,
        tags: { name: nombre, rol, tipo: 'consulta', ...extra },
    };
}

/** Registra checks y errores por codigo de una respuesta. */
export function verificar(respuesta, nombre, esperado = 200) {
    const ok = check(respuesta, { [`${nombre} -> ${esperado}`]: (r) => r.status === esperado });
    if (!ok) {
        let codigo = '';
        try {
            codigo = respuesta.json('codigo') || '';
        } catch (e) {
            // no es JSON (timeout, 500 de WildFly en texto plano)
        }
        erroresPorCodigo.add(1, { name: nombre, status: String(respuesta.status), codigo });
    }
    return ok;
}

/** Consultas en paralelo, como hace el navegador al abrir una pagina. */
function pagina(consultas, rol, jwt, extra) {
    const pedidos = consultas.map(([nombre, ruta]) => [
        'GET',
        `${BASE_URL}${ruta}`,
        null,
        parametros(nombre, rol, jwt, extra),
    ]);
    const respuestas = http.batch(pedidos);
    respuestas.forEach((r, i) => verificar(r, consultas[i][0]));
}

// --- Vistas del frontoffice -------------------------------------------------
// Cada vista es una pagina que abre un usuario: las consultas que hace el
// front al cargarla (ver apps/frontoffice/src/features/*Api.ts).

function vistaPublico(extra) {
    if (Math.random() < 0.7 || DATOS.permisos.length === 0) {
        pagina([['GET /publico/estadisticas', '/publico/estadisticas']], 'publico', null, extra);
    } else {
        const p = al(DATOS.permisos);
        const ruta = `/publico/permisos/validacion?numero=${encodeURIComponent(p.numero)}&codigo=${encodeURIComponent(p.codigo)}`;
        pagina([['GET /publico/permisos/validacion', ruta]], 'publico', null, extra);
    }
}

function vistaEncargado(extra) {
    const en = al(DATOS.encargados);
    const jwt = token(en.usuarioId, 'ENCARGADO_EMPRESA');
    const e = en.empresaId;
    const r = Math.random();
    let consultas;
    if (r < 0.15) {
        // Entrada: el layout pide la sesion, sus empresas y las notificaciones
        consultas = [
            ['GET /auth/me', '/auth/me'],
            ['GET /empresas/mias', '/empresas/mias'],
            ['GET /notificaciones/no-leidas', '/notificaciones/no-leidas'],
        ];
    } else if (r < 0.40) {
        consultas = [['GET /empresas/{id}/guias', `/empresas/${e}/guias?page=1&size=20`]];
    } else if (r < 0.55 && en.guias.length > 0) {
        const g = al(en.guias);
        consultas = [
            ['GET /guias/{id}', `/guias/${g}`],
            ['GET /guias/{id}/eventos', `/guias/${g}/eventos`],
        ];
    } else if (r < 0.70) {
        consultas = [['GET /empresas/{id}/infracciones', `/empresas/${e}/infracciones?page=1&size=20`]];
    } else if (r < 0.78 && en.infracciones.length > 0) {
        consultas = [['GET /infracciones/{id}', `/infracciones/${al(en.infracciones)}`]];
    } else if (r < 0.88) {
        consultas = [['GET /empresas/{id}/vehiculos', `/empresas/${e}/vehiculos?page=1&size=20`]];
    } else if (r < 0.95) {
        consultas = [['GET /empresas/{id}', `/empresas/${e}`]];
    } else {
        consultas = [['GET /perfil', '/perfil']];
    }
    pagina(consultas, 'encargado', jwt, extra);
}

function vistaFuncionario(extra) {
    const jwt = token(al(DATOS.funcionarios), 'FUNCIONARIO');
    const r = Math.random();
    let consultas;
    if (r < 0.35) {
        consultas = [['GET /infracciones', '/infracciones?estado=NOTIFICADA&page=1&size=20']];
    } else if (r < 0.55 && DATOS.infracciones.length > 0) {
        consultas = [['GET /infracciones/{id}', `/infracciones/${al(DATOS.infracciones)}`]];
    } else if (r < 0.75) {
        consultas = [['GET /guias', '/guias?page=1&size=20']];
    } else if (r < 0.85 && DATOS.guias.length > 0) {
        consultas = [['GET /guias/{id}', `/guias/${al(DATOS.guias)}`]];
    } else {
        consultas = [['GET /empresas', '/empresas?page=1&size=20']];
    }
    pagina(consultas, 'funcionario', jwt, extra);
}

const pesos = (__ENV.PESOS || '50,40,10').split(',').map(Number);
const totalPesos = pesos.reduce((a, b) => a + b, 0);

/** Una vista del frontoffice, con el rol elegido segun PESOS. */
export function vistaFrontoffice(extra = {}) {
    const r = Math.random() * totalPesos;
    if (r < pesos[0]) {
        vistaPublico(extra);
    } else if (r < pesos[0] + pesos[1] && DATOS.encargados.length > 0) {
        vistaEncargado(extra);
    } else if (DATOS.funcionarios.length > 0) {
        vistaFuncionario(extra);
    } else {
        vistaPublico(extra);
    }
}

/** Segundos desde que arranco la prueba. */
export function segundosDesdeInicio() {
    try {
        return exec.instance.currentTestRunDuration / 1000;
    } catch (e) {
        // En setup y teardown k6 no lo da
        return null;
    }
}

/** Nombres de las consultas que hace vistaFrontoffice (para los thresholds). */
export const CONSULTAS = [
    'GET /publico/estadisticas',
    'GET /publico/permisos/validacion',
    'GET /auth/me',
    'GET /empresas/mias',
    'GET /notificaciones/no-leidas',
    'GET /empresas/{id}/guias',
    'GET /guias/{id}',
    'GET /guias/{id}/eventos',
    'GET /empresas/{id}/infracciones',
    'GET /infracciones/{id}',
    'GET /empresas/{id}/vehiculos',
    'GET /empresas/{id}',
    'GET /perfil',
    'GET /infracciones',
    'GET /guias',
    'GET /empresas',
];

/**
 * Thresholds de los SLO (AC07): p95 < 500 ms en el conjunto de las consultas
 * del frontoffice y en cada una (asi el resumen muestra el p95 de cada una),
 * y menos de 1 % de errores.
 */
export function thresholdsFrontoffice() {
    const t = {
        'http_req_duration{tipo:consulta}': ['p(95)<500'],
        'http_req_failed{tipo:consulta}': ['rate<0.01'],
    };
    for (const nombre of CONSULTAS) {
        t[`http_req_duration{name:${nombre}}`] = ['p(95)<500'];
    }
    return t;
}
