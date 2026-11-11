// Cliente minimo de la API HTTP de administracion de WildFly (puerto 9990):
// POST /management con operaciones en JSON y autenticacion HTTP Digest
// (ManagementRealm). En desarrollo el usuario es admin/admin (lo crea el
// target dev de infra/wildfly/*/Dockerfile).

import http from 'node:http';
import https from 'node:https';
import { createHash, randomBytes } from 'node:crypto';

const md5 = (texto) => createHash('md5').update(texto).digest('hex');

/** Parametros de un desafio Digest: realm="x", nonce="y", ... */
function parametros(desafio) {
    const r = {};
    const re = /(\w+)=(?:"([^"]*)"|([^\s,]+))/g;
    let m;
    while ((m = re.exec(desafio))) r[m[1].toLowerCase()] = m[2] ?? m[3];
    return r;
}

export class GestionWildFly {
    constructor(url, usuario, clave) {
        this.url = new URL('/management', url);
        this.usuario = usuario;
        this.clave = clave;
        this.desafio = null;
        this.nc = 0;
    }

    pedir(cuerpo, autorizacion) {
        const modulo = this.url.protocol === 'https:' ? https : http;
        return new Promise((resolver, rechazar) => {
            const pedido = modulo.request(
                this.url,
                {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/json',
                        Accept: 'application/json',
                        ...(autorizacion ? { Authorization: autorizacion } : {}),
                    },
                    timeout: 4000,
                },
                (res) => {
                    let datos = '';
                    res.setEncoding('utf-8');
                    res.on('data', (d) => (datos += d));
                    res.on('end', () => {
                        // Un desafio por header: rawHeaders no los junta
                        const desafios = [];
                        for (let i = 0; i < res.rawHeaders.length; i += 2) {
                            if (res.rawHeaders[i].toLowerCase() === 'www-authenticate') desafios.push(res.rawHeaders[i + 1]);
                        }
                        resolver({ status: res.statusCode, datos, desafios });
                    });
                },
            );
            pedido.on('timeout', () => pedido.destroy(new Error('timeout')));
            pedido.on('error', rechazar);
            pedido.end(cuerpo);
        });
    }

    autorizacion() {
        const d = this.desafio;
        this.nc++;
        const nc = this.nc.toString(16).padStart(8, '0');
        const cnonce = randomBytes(8).toString('hex');
        const uri = this.url.pathname;
        const ha1 = md5(`${this.usuario}:${d.realm}:${this.clave}`);
        const ha2 = md5(`POST:${uri}`);
        const qop = d.qop ? 'auth' : null;
        const respuesta = qop ? md5(`${ha1}:${d.nonce}:${nc}:${cnonce}:${qop}:${ha2}`) : md5(`${ha1}:${d.nonce}:${ha2}`);
        let h = `Digest username="${this.usuario}", realm="${d.realm}", nonce="${d.nonce}", uri="${uri}", algorithm=MD5, response="${respuesta}"`;
        if (qop) h += `, qop=${qop}, nc=${nc}, cnonce="${cnonce}"`;
        if (d.opaque) h += `, opaque="${d.opaque}"`;
        return h;
    }

    /** Ejecuta una operacion y devuelve su result; lanza si falla. */
    async operacion(op) {
        const cuerpo = JSON.stringify(op);
        let r = await this.pedir(cuerpo, this.desafio ? this.autorizacion() : null);
        if (r.status === 401) {
            // Primer pedido o nonce vencido: tomar el desafio Digest MD5
            const digest = r.desafios
                .filter((h) => /^digest/i.test(h))
                .map((h) => parametros(h.slice(6)))
                .find((p) => !p.algorithm || p.algorithm.toUpperCase() === 'MD5');
            if (!digest) {
                throw new Error(`${this.url.origin} no ofrece Digest MD5 (${r.desafios.join(' | ') || 'sin desafio'})`);
            }
            this.desafio = digest;
            this.nc = 0;
            r = await this.pedir(cuerpo, this.autorizacion());
        }
        if (r.status === 401) throw new Error(`${this.url.origin}: usuario o clave de administracion incorrectos`);
        let json;
        try {
            json = JSON.parse(r.datos);
        } catch {
            throw new Error(`${this.url.origin} respondio ${r.status} sin JSON`);
        }
        if (json.outcome !== 'success') {
            throw new Error(`${this.url.origin}: ${JSON.stringify(json['failure-description'] ?? json)}`);
        }
        return { resultado: json.result, encabezados: json['response-headers'] ?? {} };
    }
}

/** Direccion de la API (/a=b/c=d) como lista de pares. */
export function direccion(ruta) {
    return ruta
        .split('/')
        .filter(Boolean)
        .map((par) => {
            const [k, v] = par.split('=');
            return { [k]: v };
        });
}
