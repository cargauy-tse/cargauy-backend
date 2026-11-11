// Utilidades de los scripts de Node de perf/: leer perf/.env, correr comandos
// de docker compose y firmar JWT de sesion.

import { readFileSync, existsSync, mkdirSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { createHmac } from 'node:crypto';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

export const PERF = resolve(dirname(fileURLToPath(import.meta.url)), '..');
export const BACKEND = resolve(PERF, '..');
export const OUT = join(PERF, 'out');
mkdirSync(OUT, { recursive: true });

/** Variables de perf/.env, pisadas por las del entorno del proceso. */
export function entorno() {
    const archivo = join(PERF, '.env');
    const vars = {};
    if (existsSync(archivo)) {
        for (const linea of readFileSync(archivo, 'utf-8').split(/\r?\n/)) {
            const m = /^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$/.exec(linea);
            if (m) {
                vars[m[1]] = m[2].trim().replace(/^(['"])(.*)\1$/, '$2');
            }
        }
    }
    return { ...vars, ...process.env };
}

/**
 * Corre `docker compose ...` en la carpeta del backend (asi toma su .env y su
 * COMPOSE_FILE). Devuelve stdout; si falla, corta con el error.
 */
export function compose(args, { entrada, permitirFalla = false } = {}) {
    const r = spawnSync('docker', ['compose', ...args], {
        cwd: BACKEND,
        input: entrada,
        encoding: 'utf-8',
        maxBuffer: 64 * 1024 * 1024,
    });
    if (r.error) {
        throw new Error(`No se pudo correr docker compose: ${r.error.message}`);
    }
    if (r.status !== 0 && !permitirFalla) {
        throw new Error(`docker compose ${args.join(' ')} fallo:\n${r.stderr}`);
    }
    return r.stdout;
}

/** JWT HS256 como los de ServicioJwt (ver k6/comun.js). */
export function firmarJwt(secreto, usuarioId, rol, horas = 12) {
    if (!secreto) {
        throw new Error('Falta JWT_SECRET en perf/.env (ver perf/.env.example)');
    }
    const b64 = (o) => Buffer.from(JSON.stringify(o)).toString('base64url');
    const ahora = Math.floor(Date.now() / 1000);
    const datos = `${b64({ alg: 'HS256', typ: 'JWT' })}.${b64({ iss: 'cargauy', sub: usuarioId, rol, iat: ahora, exp: ahora + horas * 3600 })}`;
    return `${datos}.${createHmac('sha256', secreto).update(datos).digest('base64url')}`;
}

/** Marca de tiempo para nombres de archivo: 20261102-1030 (hora local). */
export function marca(fecha = new Date()) {
    const d = (n) => String(n).padStart(2, '0');
    return `${fecha.getFullYear()}${d(fecha.getMonth() + 1)}${d(fecha.getDate())}-${d(fecha.getHours())}${d(fecha.getMinutes())}`;
}
