// Carga del frontoffice (AC07 y AC09): vistas por segundo de ciudadanos
// (publico y encargados) y funcionarios. Modelo abierto: las vistas llegan a
// una tasa fija aunque el sistema responda lento, como pasa con usuarios
// reales (un modelo cerrado esconderia la degradacion).
//
// ESCENARIO (por defecto humo):
//   humo       1 vista/s durante 1 min: comprueba que todo responde 200
//   nominal    TASA vistas/s (10) durante DURACION (10m)
//   pico       sube a 3 x TASA (30) y la sostiene DURACION (10m): el pico de
//              uso, junto con el pico de tracking (ver tracking/)
//   sostenida  TASA vistas/s durante DURACION (60m): los tiempos no se
//              degradan a lo largo de la prueba (AC09)
//   quiebre    rampa de 5 a TASA_MAXIMA (300) vistas/s en DURACION (20m); se
//              corta sola cuando el p95 pasa 2 s o los errores el 5 %: la
//              tasa a la que corta es el punto de quiebre
//
// Uso: perf/k6.sh frontoffice ESCENARIO=sostenida [TASA=10] [DURACION=60m]

import { vistaFrontoffice, thresholdsFrontoffice, segundosDesdeInicio } from './comun.js';
import { Trend } from 'k6/metrics';

const ESCENARIO = __ENV.ESCENARIO || 'humo';
const TASA = Number(__ENV.TASA || 10);
const TASA_MAXIMA = Number(__ENV.TASA_MAXIMA || 300);

// Para el analisis del quiebre: la tasa objetivo en cada momento
const tasaObjetivo = new Trend('vistas_por_segundo_objetivo');

function duracionEnSegundos(texto) {
    const m = /^(\d+)([smh])$/.exec(texto);
    if (!m) {
        throw new Error(`DURACION invalida: ${texto} (ej. 90s, 10m, 1h)`);
    }
    return Number(m[1]) * { s: 1, m: 60, h: 3600 }[m[2]];
}

function vus(tasa) {
    // Con respuestas de hasta ~2 s alcanza con tasa * 3 VUs; si faltan, k6
    // avisa con dropped_iterations
    return { preAllocatedVUs: Math.max(5, Math.ceil(tasa * 2)), maxVUs: Math.max(20, Math.ceil(tasa * 6)) };
}

function escenarios() {
    switch (ESCENARIO) {
        case 'humo':
            return {
                humo: { executor: 'constant-arrival-rate', rate: 1, timeUnit: '1s', duration: __ENV.DURACION || '1m', ...vus(1) },
            };
        case 'nominal':
            return {
                nominal: { executor: 'constant-arrival-rate', rate: TASA, timeUnit: '1s', duration: __ENV.DURACION || '10m', ...vus(TASA) },
            };
        case 'sostenida':
            return {
                sostenida: { executor: 'constant-arrival-rate', rate: TASA, timeUnit: '1s', duration: __ENV.DURACION || '60m', ...vus(TASA) },
            };
        case 'pico':
            return {
                pico: {
                    executor: 'ramping-arrival-rate',
                    startRate: TASA,
                    timeUnit: '1s',
                    stages: [
                        { target: TASA, duration: '2m' },
                        { target: 3 * TASA, duration: '1m' },
                        { target: 3 * TASA, duration: __ENV.DURACION || '10m' },
                        { target: TASA, duration: '1m' },
                        { target: TASA, duration: '2m' },
                    ],
                    ...vus(3 * TASA),
                },
            };
        case 'quiebre':
            return {
                quiebre: {
                    executor: 'ramping-arrival-rate',
                    startRate: 5,
                    timeUnit: '1s',
                    stages: [{ target: TASA_MAXIMA, duration: __ENV.DURACION || '20m' }],
                    ...vus(TASA_MAXIMA),
                },
            };
        default:
            throw new Error(`ESCENARIO desconocido: ${ESCENARIO}`);
    }
}

function thresholds() {
    const t = thresholdsFrontoffice();
    if (ESCENARIO === 'quiebre') {
        // Cortar cuando el sistema ya no responde aceptablemente. delayAbortEval
        // evita cortar por el ruido de los primeros segundos
        t['http_req_duration{tipo:consulta}'] = [
            'p(95)<500',
            { threshold: 'p(95)<2000', abortOnFail: true, delayAbortEval: '1m' },
        ];
        t['http_req_failed{tipo:consulta}'] = [
            'rate<0.01',
            { threshold: 'rate<0.05', abortOnFail: true, delayAbortEval: '1m' },
        ];
    }
    return t;
}

export const options = {
    scenarios: escenarios(),
    thresholds: thresholds(),
    summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

const inicioRampa = 5;

export default function () {
    if (ESCENARIO === 'quiebre') {
        const progreso = Math.min(1, segundosDesdeInicio() / duracionEnSegundos(__ENV.DURACION || '20m'));
        tasaObjetivo.add(inicioRampa + (TASA_MAXIMA - inicioRampa) * progreso);
    }
    vistaFrontoffice();
}
