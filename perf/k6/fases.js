// Fases de los escenarios de falla: normal -> falla -> recuperacion. Las
// duraciones (en segundos) se cambian con NORMAL, FALLA y RECUPERACION.

import { segundosDesdeInicio } from './comun.js';

export const NORMAL = Number(__ENV.NORMAL || 120);
export const FALLA = Number(__ENV.FALLA || 180);
export const RECUPERACION = Number(__ENV.RECUPERACION || 180);
export const TOTAL = NORMAL + FALLA + RECUPERACION;
// Los primeros segundos despues de provocar la falla no se evaluan: los
// pedidos que ya estaban en curso pueden terminar con la dependencia todavia
// sana
const MARGEN = 5;

export function faseActual() {
    const s = segundosDesdeInicio();
    if (s === null) return 'fuera de la prueba';
    if (s < NORMAL) return 'normal';
    if (s < NORMAL + MARGEN) return 'cambio';
    if (s < NORMAL + FALLA) return 'falla';
    return 'recuperacion';
}

/** Escenario de fondo: el frontoffice a TASA vistas/s durante toda la prueba. */
export function escenarioFrontoffice() {
    const tasa = Number(__ENV.TASA || 10);
    return {
        executor: 'constant-arrival-rate',
        exec: 'frontoffice',
        rate: tasa,
        timeUnit: '1s',
        duration: `${TOTAL}s`,
        preAllocatedVUs: Math.max(5, tasa * 2),
        maxVUs: Math.max(20, tasa * 6),
    };
}

/** Un solo VU que cambia de fase en el momento justo (ver controlar). */
export function escenarioControl() {
    return {
        executor: 'per-vu-iterations',
        exec: 'control',
        vus: 1,
        iterations: 1,
        maxDuration: `${TOTAL + 60}s`,
    };
}

/** fase: la del momento en que empezo el pedido (por defecto, la actual). */
export function log(etiqueta, mensaje, fase = faseActual()) {
    const s = segundosDesdeInicio();
    console.log(`[${etiqueta}] ${s === null ? '' : `t=${Math.round(s)}s `}${fase}: ${mensaje}`);
}
