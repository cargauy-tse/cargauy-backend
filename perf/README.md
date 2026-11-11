# Prueba de performance (sección 4.3 de la letra)

Scripts para verificar los objetivos de nivel de servicio, encontrar el punto de quiebre e identificar
cuellos de botella con evidencia de la observabilidad (4.4), más los dos escenarios de falla que pide la
letra (Balanzas indisponible y PDI que no responde).

| Requisito | Atributo | Cómo se prueba | Evidencia |
|---|---|---|---|
| p95 de las consultas del frontoffice < 500 ms | AC07 | `k6.sh frontoffice` (nominal, pico, sostenida) | thresholds de k6 + `*-informe.md` (p95 total y por consulta) |
| Ingesta del volumen estimado sin pérdida | AC08, AC12 | `tracking/generador.mjs` + `tracking/verificar.mjs` | confirmados por Kafka = documentos en Mongo; duplicados sin documentos de más |
| Los tiempos no se degradan | AC09 | `frontoffice ESCENARIO=sostenida` (60 min) junto con tracking `sostenida` | `*-informe.md`: p95 del primer tercio contra el último, tendencia por minuto, gráfico |
| Punto de quiebre | — | `frontoffice ESCENARIO=quiebre` y tracking `quiebre` | minuto en que se deja de cumplir el SLO / el lag crece sin parar |
| Cuellos de botella | 4.4 | `monitor.mjs` durante cada prueba | CSV con CPU por contenedor, pool de conexiones, heap y GC de la JVM, hilos de Undertow, conexiones a Postgres, lag, p95 de la API |
| Balanzas indisponible | AC10 | `k6.sh falla-balanzas` (apaga el nodo con su API de control; `MODO=colgado` usa `fallas/proxy-fallas.mjs`) | la auditoría sigue con los otros nodos (o 503 controlado si es el único), frontoffice dentro del SLO, recuperación |
| PDI no responde | AC10 | `k6.sh falla-pdi` | idem, con la API de fallas de `sistema-pdi` |

## Contenido

```
datos/volumen.sql       datos de volumen (1000 empresas, 25.000 vehículos, 250.000 guías): sin esto la prueba no mide nada
datos/cargar.sh         carga (o --limpiar) los datos de volumen
datos/usuarios.sql      ids y muestras que usan los scripts (lo corre preparar.sh)
preparar.sh             genera out/usuarios.json
k6.sh                   corre un script de k6 y guarda la salida en out/
k6/frontoffice.js       carga del frontoffice: humo, nominal, pico, sostenida, quiebre
k6/falla-pdi.js         PDI colgada: normal -> falla -> recuperación
k6/falla-balanzas.js    Balanzas caída o colgada: normal -> falla -> recuperación
k6/comun.js             sesiones (JWT), mezcla de consultas y thresholds
tracking/generador.mjs  eventos de tracking a tasa controlada, con duplicados, desorden y parones
tracking/verificar.mjs  pérdida, idempotencia y latencia en Mongo
tracking/escenarios/    humo, nominal, pico, sostenida, quiebre (y humo-pico, humo-quiebre: versiones de 2 min para verificar)
monitor.mjs             muestrea /admin/metricas, /health/ready, la administración de WildFly, docker stats y Postgres
analizar.mjs            analiza la salida de k6: por minuto, degradación, quiebre, gráfico
fallas/proxy-fallas.mjs proxy que deja colgado a un nodo de balanzas (para MODO=colgado)
.env.example            plantilla de perf/.env, la configuración de estos scripts
lib/entorno.sh          carga perf/.env en los .sh
lib/entorno.mjs         lee perf/.env, corre docker compose, firma JWT
lib/wildfly.mjs         cliente de la API de administración de WildFly (Digest)
hallazgos.md            cuellos de botella y cambios pendientes que salieron de correr las pruebas
out/                    resultados (ignorado por git)
```

## Requisitos

- El compose del backend levantado, con el EAR desplegado (`/api/health/ready` en 200), `sistema-pdi`
  (puerto 3100) y `sistema-balanzas` (3200) corriendo. El nodo de balanzas tiene que estar registrado en
  la página de nodos periféricos (el seed registra `balanzas-local` en `http://host.docker.internal:3200`)
  y, si el `.env` del backend tiene `NODOS_PERIFERICOS_TOKEN`, el nodo tiene que correr con el mismo
  valor en `NODO_TOKEN`.
- Que no haya otro productor de tracking contra el Kafka local (un `sistema-tracking` corriendo en tu
  máquina): la carga de tracking tiene que ser solo la del generador. Se apaga desde la página de nodos
  periféricos o con Ctrl+C.
- Node 18 o más (ya está por el frontend). Los `.sh` corren con Git Bash en Windows y con el bash del
  sistema en macOS.
- k6: `winget install k6 --source winget` en Windows, `brew install k6` en macOS. Si no está instalado, `k6.sh` usa la imagen `grafana/k6` de
  Docker (más lenta para arrancar, mismos resultados).
  Para el quiebre con la imagen, correrla dentro de la red del compose con
  `K6_RED=cargauy-backend_default perf/k6.sh ...`: le habla a `wildfly-logica` directo y no pasa por el
  reenvío de puertos de Docker Desktop, que se corta con cientos de conexiones (hallazgo 11). El nombre de
  la red sale de `docker network ls`.
- Una vez: `cd perf/tracking && npm install` (kafkajs).
- Una vez: `cp perf/.env.example perf/.env` y completar `JWT_SECRET` y `KAFKA_PASSWORD` con los valores del
  backend contra el que se prueba. Los scripts leen solo `perf/.env`; lo exportado en la terminal tiene
  prioridad. El `.env` del backend sigue siendo el del compose local, y estos scripts no lo leen.

Todos los comandos son desde `cargauy-backend` (en Windows, en Git Bash).

## 1. Preparación

```bash
docker compose down -v && docker compose up -d   # base limpia (si hace falta)
infra/seed/seed.sh
perf/datos/cargar.sh                             # ~30 s; -v empresas=200 para una escala chica
perf/preparar.sh                                 # out/usuarios.json
```

`cargar.sh` borra antes los datos de volumen de una corrida anterior; `perf/datos/cargar.sh --limpiar`
los borra sin volver a cargarlos. Se identifican por marcas que el seed no usa (empresas `9…` / "Perf",
usuarios `@carga.test`, matrículas `ZP…`), así que no tocan los datos de desarrollo.

Antes de medir, una prueba de humo de cada parte:

```bash
perf/k6.sh frontoffice                                       # 1 vista/s, 1 min: todo tiene que dar 200
node perf/tracking/generador.mjs perf/tracking/escenarios/humo.json
node perf/tracking/verificar.mjs perf/out/tracking-humo-<fecha>.json
```

## 2. Modelo de carga

**Tracking** (DA013): 3000 vehículos reportando cada 30 s = 100 eventos/s; pico x3 = 300 eventos/s. El
escenario `pico` además deja a la mitad de la flota 2 minutos sin cobertura y después manda todo lo
acumulado de golpe (~12.000 eventos), que es el caso que describe la letra. Todos los escenarios mandan
1 % de duplicados (entrega at-least-once) y 1 % de eventos fuera de orden. Las matrículas `ZP…` son los
vehículos de `volumen.sql`. Los eventos llevan `proveedor: perf-generador` (el nombre del nodo que
publica, como `sistema-tracking`; se cambia con `TRACKING_PROVEEDOR`), así `verificar.mjs` cuenta solo
los suyos. Para ver su actividad en la página de nodos periféricos, darlo de alta como nodo de tracking
con ese nombre (la URL da igual: el monitor de nodos lo va a mostrar sin respuesta).

**Frontoffice** (supuestos a validar por el grupo): en la hora pico, la mitad de los 1000 encargados entra
y abre ~30 páginas (500 × 30 / 3600 ≈ 4 vistas/s), unos 50 funcionarios abren ~60 páginas cada uno
(≈ 1 vista/s) y el público consulta el inicio y valida permisos (≈ 5 vistas/s). Total: **10 vistas/s
nominal, 30 en el pico**. Mezcla por defecto 50 % público, 40 % encargados, 10 % funcionarios
(`PESOS=50,40,10`). Cada vista es una página del frontoffice con las consultas que hace al abrirse (ver
`k6/comun.js`), en paralelo como el navegador.

k6 usa un modelo abierto (llegan N vistas por segundo aunque el sistema responda lento), que es lo que
hacen los usuarios reales y lo que deja ver la degradación. Las sesiones se firman con el `JWT_SECRET` de
`perf/.env`, igual que `ServicioJwt`: la prueba mide las consultas, no el login con gub.uy.

## 3. Escenarios

Cada prueba con carga se corre con el monitor en otra terminal:

```bash
node perf/monitor.mjs      # Ctrl+C al terminar; deja out/monitor-<fecha>.csv
```

Cada 5 s guarda una fila con:

| Columnas | De dónde | Para qué |
|---|---|---|
| `api_*`, `ingesta_*`, `auditorias_*` | `/admin/metricas` | pedidos/s y p95 que ve el servidor, eventos/s, lag de Kafka |
| `ready`, `chequeos_caidos` | `/health/ready` | si se cayó Postgres, Mongo o Kafka |
| `pool_*` | administración de WildFly (:9990), datasource `CargaUyDS` | conexiones en uso contra el máximo (20), pedidos por segundo que tuvieron que esperar una conexión y cuánto |
| `io_*_logica` | administración de WildFly, worker de Undertow | hilos que atienden pedidos ocupados contra el máximo, y la cola |
| `heap_*`, `gc_ms_por_s_*`, `hilos_*` | administración de WildFly (:9990 y :9991), JVM | memoria usada, ms por segundo en pausas de GC (100 = 10 % del tiempo) |
| `cpu_*`, `mem_mb_*` | `docker stats` | qué contenedor se queda sin CPU |
| `pg_*` | `pg_stat_activity` | conexiones activas y esperando locks en Postgres |

Las estadísticas del pool vienen apagadas en WildFly: al arrancar, el monitor las prende en el datasource
(`statistics-enabled=true`; queda en el `standalone.xml` del contenedor hasta que se recree, no en el
repo). Si WildFly pidiera un reload, lo avisa. `--sin-activar` no toca nada; `--sin-wildfly` no consulta la
administración (por ejemplo en Elastic Cloud, donde el puerto 9990 no debería estar expuesto). Usa el
usuario `admin`/`admin` del target dev del Dockerfile (`WILDFLY_USUARIO`, `WILDFLY_CLAVE` para cambiarlo;
`WILDFLY_USUARIO_LOGICA`, `WILDFLY_CLAVE_LOGICA`, `WILDFLY_USUARIO_INGESTA` y `WILDFLY_CLAVE_INGESTA` si
cada nodo tiene el suyo).

### Nominal y pico (AC07, AC08)

```bash
# terminal 1                                   # terminal 2
perf/k6.sh frontoffice ESCENARIO=nominal       node perf/tracking/generador.mjs perf/tracking/escenarios/nominal.json
perf/k6.sh frontoffice ESCENARIO=pico          node perf/tracking/generador.mjs perf/tracking/escenarios/pico.json
```

Después de cada generador: `node perf/tracking/verificar.mjs perf/out/tracking-<escenario>-<fecha>.json`.
Espera a que la ingesta termine de procesar (hasta 5 minutos, `--esperar` para cambiarlo) y compara.

### Sostenida (AC09)

60 minutos de carga nominal en el frontoffice y en el tracking a la vez:

```bash
perf/k6.sh frontoffice ESCENARIO=sostenida     node perf/tracking/generador.mjs perf/tracking/escenarios/sostenida.json
```

`analizar.mjs` (lo corre `k6.sh`) compara el p95 del primer tercio con el del último y calcula la
tendencia por minuto. Criterio: se degrada si el p95 final supera al inicial en más de 20 % y en más
de 50 ms.

### Punto de quiebre

Por separado, para saber qué parte se rompe primero:

```bash
perf/k6.sh frontoffice ESCENARIO=quiebre       # rampa de 5 a 300 vistas/s en 20 min
node perf/tracking/generador.mjs perf/tracking/escenarios/quiebre.json   # rampa de 100 a 3000 ev/s
```

El frontoffice corta solo cuando el p95 pasa de 2 s o los errores del 5 %; el informe da la tasa a la que
se dejó de cumplir el SLO. Si llega a 300 sin romperse, repetir con `TASA_MAXIMA=600`. En el tracking, el
quiebre es la tasa a partir de la cual `ingesta_lag` del monitor crece sin parar (o la confirmada por
Kafka queda por debajo de la objetivo en el log del generador).

### PDI no responde

```bash
perf/k6.sh falla-pdi
```

8 minutos: 2 normal, 3 con la PDI colgada, 3 de recuperación. El script cambia el modo con
`PUT localhost:3100/admin/falla` (si la PDI tiene `ADMIN_TOKEN`, pasar `PDI_ADMIN_TOKEN=...`). Mientras
tanto corre el frontoffice y cada 2 s un funcionario da de alta un encargado con una cédula nueva, que
consulta la PDI. Se espera que el frontoffice siga dentro del SLO, que el alta falle con 503
`PDI_NO_DISPONIBLE` en un tiempo acotado (primero por timeouts y reintentos, después de 5 fallas al
instante porque se abre el breaker) y que se recupere al volver la PDI. `out/falla-pdi-*-consola.log`
tiene la línea de tiempo de cada alta.

### Balanzas indisponible

```bash
perf/k6.sh falla-balanzas                   # nodo caído: /pesajes responde 503
perf/k6.sh falla-balanzas MODO=colgado      # nodo que nunca contesta: prueba los timeouts
```

Toma el primer nodo de tipo Balanzas registrado (`NODO=<nombre>` para elegir otro). En el modo `caido`
lo apaga con la página de nodos periféricos del núcleo (`POST /nodos-perifericos/{id}/apagar`, que llama
a la API de control del nodo) y al final lo vuelve a encender. El modo `colgado` necesita el proxy en otra
terminal:

```bash
node perf/fallas/proxy-fallas.mjs           # :3290 -> localhost:3200, admin en :3299
```

y el script apunta el nodo al proxy (`PUT /nodos-perifericos/{id}` con `http://host.docker.internal:3290`)
y al terminar le devuelve su URL, aunque la prueba se corte. Si se corta de golpe (se cierra la terminal),
revisar la URL del nodo en el backoffice.

Cada 15 s un administrador corre la auditoría de pesajes (`POST /tareas/auditoria-pesaje`). Lo que se
espera depende de cuántos nodos de balanzas haya:

- **Un solo nodo**: 503 `BALANZAS_NO_DISPONIBLE` durante la falla, rápido y sin colgarse.
- **Varios nodos** (lo más interesante para AC10): la auditoría sigue con los demás y responde 200 con el
  nodo en `nodosSinRespuesta`. Para tener dos, levantar otro `sistema-balanzas` (`PORT=3201
  DB_PATH=./balanzas-oeste.db NODO_NOMBRE=balanzas-oeste npm run dev`, ver su README) y darlo de alta.

En la recuperación, la primera corrida completa tiene que pedirle al nodo los días que faltaron: la
consola muestra `desde`/`hasta` de cada corrida para comprobarlo.

## 4. Qué poner en el informe

- **Entorno**: dónde corrió cada parte (equipo y recursos, o Elastic Cloud), volumen de datos, versión.
- **Modelo de carga** (sección 2) y por qué.
- **SLO**: tabla de `*-informe.md` (p95 por consulta) y el resumen de `verificar.mjs` para cada escenario.
- **Degradación**: el gráfico `*-grafico.svg` de la prueba sostenida y la tabla primer/último tercio.
- **Quiebre**: la tasa a la que se rompe cada parte, cruzada con el monitor en ese minuto. Esa es la
  evidencia del cuello de botella. Cómo leerlo:
  - `pool_en_uso` = `pool_max` y `pool_esperas_s` > 0: los pedidos hacen cola por una conexión a la base
    (el pool es de 20). Mirar si Postgres está ocupado (`cpu_postgis`, consultas lentas) o si el pool es
    chico para la carga.
  - `cpu_postgis` alta con el pool sin saturar: consultas caras (índices faltantes, N+1).
  - `io_ocupados_logica` = `io_max_logica` y `io_cola_logica` creciendo: no quedan hilos para atender.
  - `gc_ms_por_s_logica` alto (cientos) y `heap_mb_logica` cerca del máximo: la JVM pasa el tiempo
    juntando basura; falta memoria o hay una pérdida.
  - `cpu_wildfly-logica` cerca del 100 % por núcleo sin nada de lo anterior: el límite es el propio
    servidor de aplicaciones, y escalar horizontalmente es la respuesta (AC06).
- **Fallas**: la línea de tiempo de la consola y los thresholds por fase.

Un cuello de botella probable para mirar primero: varias claves foráneas no tienen índice del lado que
referencia (por ejemplo `guias.empresa_id`, `vehiculos.empresa_id`, `guias.vehiculo_id`), así que con
250.000 guías el listado de guías de una empresa recorre la tabla entera. Si el informe lo confirma con
el monitor y `EXPLAIN ANALYZE`, una migración con esos índices y una segunda corrida muestran el antes y
después.

## 5. Contra Elastic Cloud

La prueba que cuenta para la entrega es contra el componente central desplegado, con k6 y el generador en
otra máquina (el equipo de desarrollo):

En `perf/.env`, `BASE_URL`, `KAFKA_BROKERS`, `KAFKA_CA_CERT_PATH`, `KAFKA_USERNAME`, `KAFKA_PASSWORD` y
`JWT_SECRET` con los valores del despliegue, y después:

```bash
perf/k6.sh frontoffice ESCENARIO=nominal
node perf/tracking/generador.mjs ...
node perf/monitor.mjs --sin-docker --sin-wildfly
```

`preparar.sh` y
`cargar.sh` usan `docker compose exec` contra la base local: en Elastic Cloud hay que correr los SQL en el
servidor. `verificar.mjs` (también `--limpiar`) usa el Mongo del despliegue si `perf/.env` tiene
`DEPLOY_MONGO_URI`, con la base en la ruta de la URI; necesita `mongosh` instalado (`brew install mongosh`
en macOS). Sin acceso a ese Mongo, comparar los eventos confirmados con el aumento de `procesados` de la
ingesta en `/admin/metricas`.

## 6. Limpieza

```bash
perf/datos/cargar.sh --limpiar               # datos de volumen en Postgres
node perf/tracking/verificar.mjs --limpiar   # eventos ZP en Mongo (el del despliegue con DEPLOY_MONGO_URI)
```

Borrarlos antes de las 2:00 si el entorno queda prendido: la auditoría de tracking registraría las
matrículas ZP sin viaje (y `--limpiar` de Postgres borra también esas).
