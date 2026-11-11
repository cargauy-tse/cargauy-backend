// Escenario de falla: la PDI no responde (seccion 4.3, punto 6, y AC10).
//
// Fases (segundos, se cambian con NORMAL, FALLA y RECUPERACION):
//   normal (120)        la PDI responde
//   falla (180)         la PDI en modo "colgado": recibe y nunca contesta (los
//                       primeros 5 s no se evaluan: ver fases.js)
//   recuperacion (180)  vuelve a "normal"; el circuit breaker se cierra
//                       despues de PDI_BREAKER_SEGUNDOS (30 por defecto)
//
// Mientras tanto:
//   - el frontoffice a TASA vistas/s (10): sus consultas no usan la PDI y
//     tienen que seguir dentro del SLO (el componente central no se cae)
//   - cada 2 s un funcionario da de alta un encargado con una cedula nueva
//     (POST /usuarios/ciudadanos), que consulta la PDI: en la falla tiene que
//     fallar rapido y de forma controlada (503 PDI_NO_DISPONIBLE), con los
//     timeouts y reintentos acotados y, despues de PDI_BREAKER_FALLAS fallas,
//     sin esperar (breaker abierto)
//
// Las cedulas son al azar (80xxxxxx): con la PDI andando la respuesta
// esperada es 400 PERSONA_NO_ENCONTRADA, que prueba que la PDI contesto sin
// crear usuarios. Si alguna existiera en la PDI, se crearia ese encargado.
//
// El modo de la PDI lo cambia el propio script con su API de pruebas
// (PDI_ADMIN_URL, por defecto http://localhost:3100/admin/falla; si la PDI
// tiene ADMIN_TOKEN, pasarlo en PDI_ADMIN_TOKEN).
//
// Uso: perf/k6.sh falla-pdi [TASA=10] [NORMAL=120 FALLA=180 RECUPERACION=180]

import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Counter } from 'k6/metrics';
import { BASE_URL, DATOS, token, al, vistaFrontoffice, thresholdsFrontoffice } from './comun.js';
import { NORMAL, FALLA, faseActual, escenarioFrontoffice, escenarioControl, log } from './fases.js';

const PDI_ADMIN_URL = __ENV.PDI_ADMIN_URL || 'http://localhost:3100/admin/falla';

const duracionAlta = new Trend('alta_ciudadano_ms', true);
const resultados = new Counter('altas_por_resultado');

export const options = {
    scenarios: {
        frontoffice: escenarioFrontoffice(),
        altas: {
            executor: 'constant-arrival-rate',
            exec: 'alta',
            rate: 1,
            timeUnit: '2s',
            duration: `${NORMAL + FALLA + Number(__ENV.RECUPERACION || 180)}s`,
            preAllocatedVUs: 10,
            maxVUs: 30,
        },
        control: escenarioControl(),
    },
    thresholds: {
        ...thresholdsFrontoffice(),
        // En la falla, el alta falla de forma controlada (503) y acotada en
        // el tiempo: timeouts x intentos, nunca colgada
        'checks{fase:falla}': ['rate>0.99'],
        'alta_ciudadano_ms{fase:falla}': ['max<15000'],
        // Con la PDI andando, el alta no da 503
        'checks{fase:normal}': ['rate>0.99'],
    },
    summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

function modoPdi(modo) {
    const headers = { 'Content-Type': 'application/json' };
    if (__ENV.PDI_ADMIN_TOKEN) headers['x-admin-token'] = __ENV.PDI_ADMIN_TOKEN;
    const r = http.put(PDI_ADMIN_URL, JSON.stringify({ modo }), { headers, tags: { name: 'PDI admin' } });
    if (r.status !== 200) {
        throw new Error(`No se pudo poner la PDI en modo ${modo} (${PDI_ADMIN_URL} respondio ${r.status}): ${r.body}`);
    }
    log('pdi', `modo de la PDI -> ${modo}`);
}

export function setup() {
    if (DATOS.funcionarios.length === 0 || DATOS.empresas.length === 0) {
        throw new Error('usuarios.json no tiene funcionarios o empresas: correr perf/preparar.sh');
    }
    modoPdi('normal');
}

export function teardown() {
    modoPdi('normal');
}

export function control() {
    sleep(NORMAL);
    modoPdi('colgado');
    sleep(FALLA);
    modoPdi('normal');
}

export function frontoffice() {
    vistaFrontoffice({ fase: faseActual() });
}

export function alta() {
    const fase = faseActual();
    const jwt = token(al(DATOS.funcionarios), 'FUNCIONARIO');
    const ci = `80${String(Math.floor(Math.random() * 1e6)).padStart(6, '0')}`;
    const r = http.post(
        `${BASE_URL}/usuarios/ciudadanos`,
        JSON.stringify({ rol: 'ENCARGADO_EMPRESA', ci, empresaId: al(DATOS.empresas) }),
        {
            headers: { Authorization: `Bearer ${jwt}`, 'Content-Type': 'application/json', Accept: 'application/json' },
            tags: { name: 'POST /usuarios/ciudadanos', fase },
            timeout: '60s',
        },
    );
    let codigo = '';
    try {
        codigo = r.json('codigo') || '';
    } catch (e) {
        // sin cuerpo JSON
    }
    // La PDI contesto: no existe la cedula (400) o la creo (201)
    const pdiRespondio = r.status === 201 || (r.status === 400 && codigo === 'PERSONA_NO_ENCONTRADA');
    const noDisponible = r.status === 503 && codigo === 'PDI_NO_DISPONIBLE';
    const resultado = pdiRespondio ? 'pdi_respondio' : noDisponible ? 'pdi_no_disponible' : `otro_${r.status}_${codigo}`;
    duracionAlta.add(r.timings.duration, { fase, resultado });
    resultados.add(1, { fase, resultado });

    if (fase === 'normal') {
        check(r, { 'normal: la PDI responde': () => pdiRespondio }, { fase });
    } else if (fase === 'falla') {
        check(r, { 'falla: 503 PDI_NO_DISPONIBLE (degradado controlado)': () => noDisponible }, { fase });
    } else if (fase === 'recuperacion') {
        // Hasta que el breaker vuelve a probar puede seguir dando 503
        check(r, { 'recuperacion: responde (la PDI o 503 del breaker)': () => pdiRespondio || noDisponible }, { fase });
    }
    log('alta', `${r.status} ${codigo || ''} en ${Math.round(r.timings.duration)} ms`, fase);
}
