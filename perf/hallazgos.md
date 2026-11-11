# Hallazgos de la prueba de performance

Cambios que surgieron de correr las pruebas. Se resuelven después de mergear `perf/` a main; cada uno
indica la evidencia, para el informe (sección 4.3, cuellos de botella con evidencia de 4.4).

Estado: **pendiente**, **a confirmar** (hipótesis sin evidencia suficiente todavía) o **resuelto**.

## 1. `GET /publico/estadisticas` no escala y tira abajo el componente central — confirmado, pendiente de arreglo

- **Evidencia** (04/11, `frontoffice-nominal-20261104-1944`, volumen completo, 10 vistas/s): p95 de 60 s
  en todas las consultas desde el primer minuto, 64 % de errores (timeouts), 1,8 consultas/s atendidas
  de ~25. El monitor: `wildfly-logica` con 600–1000 % de CPU, Postgres casi sin carga, `/admin/metricas`
  y `/health/ready` sin respuesta. En la prueba de humo (escala chica, 1 vista/s) ya era la consulta más
  lenta: p95 de 399 ms contra < 100 ms del resto.
- **Causa**: `EstadisticaRepositorio.viajes` agrupa por empresa, día y tipo de carga: con 1000 empresas y
  250.000 guías devuelve ~217.000 filas por llamada (medido con el mismo volumen), que WildFly arma como
  objetos y suma en `TablaAgregada`. Es el 35 % de las vistas (~3,5 llamadas/s) con un heap de 512 MB.
- **Confirmado**: el log de `wildfly-logica` muestra `java.lang.OutOfMemoryError: Java heap space` a las
  22:45:17, un minuto después de empezar la prueba, con un `GET /publico/estadisticas` entre los primeros
  pedidos que fallan.
- **Contraprueba** (04/11, `frontoffice-nominal-20261104-2138`): la misma carga nominal (10 vistas/s,
  mismo volumen) pero sin tráfico público (`PESOS=0,80,20`) dio 4.066 consultas, 0 errores, p95 55 ms y
  no se degrada. Lo único que cambia entre las dos corridas son las vistas públicas, así que el colapso
  lo causa `/publico/*` (y por lo visto en el log, `/publico/estadisticas`).
- **Opciones**:
  - Recalcular cada N minutos y servir desde memoria (recomendado: son agregados mensuales y públicos;
    el costo deja de depender de las visitas).
  - Agrupar por mes en SQL en vez de por día (~48.000 filas, 4,5 veces menos; sigue creciendo con los
    datos).
  - Más heap: posterga el problema.

## 2. Un endpoint público caro afecta a todo el componente central — pendiente

- **Evidencia**: la misma corrida que el 1: cayeron también `/auth/me`, `/perfil` y las consultas del
  encargado, que son baratas.
- **Detalle**: `/publico/*` no pide sesión ni tiene rate limiting (ya anotado como pendiente al hacer la
  validación de permisos), así que cualquiera puede provocar esto. Opciones: resolver el 1 (lo más
  efectivo), rate limiting por IP en `/publico`, o limitar la concurrencia de ese recurso.

## 8. Después del `OutOfMemoryError` la lógica queda dañada y no se recupera sola — pendiente

- **Evidencia** (04/11, log de `wildfly-logica` y `jcmd`): el `OutOfMemoryError` del hallazgo 1 mató hilos
  internos que el servidor no reemplaza:
  - un hilo de I/O de Undertow (`default I/O-6`): desde ahí, `XNIO001007 ... ClosedSelectorException`
    cada 5–10 s y las conexiones que le tocan se cierran sin respuesta (`EOF` en k6; `/health/ready` sin
    respuesta una de cada tres o cuatro veces);
  - el hilo de red del productor de Kafka (`kafka-producer-network-thread | producer-1`): la outbox
    (`PublicadorMensajes`) no puede publicar, así que la auditoría de viajes y las infracciones
    recurrentes dejan de recibir mensajes;
  - el consumidor de auditoría de viajes quedó girando (611 s de CPU en 36 min) y, sin carga, la lógica
    siguió en ~150 % de CPU con el heap subiendo y bajando 250 MB cada 5–10 s.
  Siguió así más de 15 minutos después de la prueba, hasta reiniciar el contenedor.
- **Riesgo**: `/health/live` no lo detecta (la mayoría de las conexiones entran), así que la plataforma no
  reiniciaría la instancia.
- **Opciones**: `-XX:+ExitOnOutOfMemoryError` en `JAVA_OPTS` (la JVM termina y el orquestador o
  `restart: unless-stopped` la levanta sana), además de resolver el 1. Opcional: que `/health/ready`
  verifique el productor de Kafka.

## 3. Claves foráneas sin índice del lado que referencia — a confirmar

- **Evidencia**: borrar los datos de volumen tardaba 6 minutos hasta crear índices temporales en esas
  columnas (`datos/limpiar.sql`); una consulta por empresa sobre `guias` recorre 250.000 filas (~45 ms
  cada una en la prueba de `datos/usuarios.sql`).
- **Columnas**: `guias.empresa_id`, `guias.vehiculo_id`, `guias.chofer_id`, `vehiculos.empresa_id`,
  `infracciones.vehiculo_id`, `choferes_empresas.empresa_id`,
  `encargados_empresa_empresas.encargado_empresa_id`, `descargos.autor_id`, `resoluciones.autor_id`,
  `auditorias_infraccion.usuario_id`.
- **A confirmar**: con el 1 resuelto, ver si `GET /empresas/{id}/guias` y `/vehiculos` pasan el SLO en la
  carga nominal y el pico, y `EXPLAIN ANALYZE` de sus consultas. Si se confirma: una migración con los
  índices y una corrida de antes y después.

## 4. Heap de 512 MB en los dos WildFly — alcanza (sin el hallazgo 1)

- Es el valor por defecto de la imagen. Con la ingesta a 300 ev/s o la lógica en el pico puede quedar
  corto. Mirar `heap_mb_*` y `gc_ms_por_s_*` del monitor en el pico y el quiebre; si el GC sube, probar
  con más (`JAVA_OPTS` en el compose).
- **Sin tráfico público alcanza** (04/11, quiebre hasta 50 vistas/s, `frontoffice-quiebre-20261104-2133`):
  heap de la lógica entre 175 y 295 MB en diente de sierra, GC de 1–5 ms por segundo. El único caso en que
  no alcanzó fue `/publico/estadisticas` (hallazgo 1), que es un problema de la consulta y no del heap.

## 5. Pool de 20 conexiones (`CargaUyDS`) — alcanza

- Con 6 vistas/s sin tráfico público (`frontoffice-pico-20261104-2113`) se usaron como máximo 5 de 20
  conexiones y ningún pedido esperó.
- **Alcanza** (04/11, quiebre hasta 50 vistas/s ≈ 70 pedidos/s según `/admin/metricas`): máximo 9 de 20
  conexiones usadas, 0 esperas, 6 consultas activas en Postgres como mucho. No hace falta cambiarlo.
- Un pedido de `GET /notificaciones/no-leidas` tardó exactamente 30 s (04/11,
  `falla-balanzas-20261104-1901`): es el tiempo por defecto de espera de una conexión del pool. Puede haber
  sido efecto del 6.

## 10. Postgres es lo primero que se satura; `GET /guias` es la consulta más cara — a confirmar el quiebre

- **Evidencia** (04/11, `frontoffice-quiebre-20261104-2133`, rampa de 5 a 50 vistas/s, `PESOS=0,80,20`):
  11.198 consultas, 0 errores, p95 85 ms; el SLO se cumplió en todos los minutos, así que **el quiebre
  está por encima de 50 vistas/s** (sin tráfico público). Con la carga subiendo, el CPU de `postgis`
  creció hasta 200–400 % (docker stats) mientras la lógica quedó en 15–90 % de CPU, 5 de 192 hilos de IO
  ocupados, 9 de 20 conexiones y GC despreciable: el servidor de aplicaciones está holgado y el costo está
  en la base.
- `GET /guias` (listado del funcionario) es la consulta más cara y la que más empeora: p95 de 187 ms a
  2 vistas/s y de 295 ms a 50 vistas/s (p99 519 ms). Es la candidata a romper primero el SLO.
- **Siguiente paso**: repetir con `TASA_MAXIMA=150` para encontrar el quiebre real; después, con
  `EXPLAIN ANALYZE` de la consulta de `/guias` (y su `count` de la paginación), ver si le falta un índice
  (relacionado con el hallazgo 3).
- Hubo un pico aislado en el minuto 00:34 (p99 680 ms, un pedido de `/empresas/{id}/guias` de 4,9 s) sin
  señal en el monitor; no coincide con los :x0 de `FinalizacionViajes`. Probablemente calentamiento (JIT,
  caché de Postgres) al subir la tasa.

## 11. El reenvío de puertos de Docker Desktop se corta con cientos de conexiones — entorno

- **Evidencia** (04/11, `frontoffice-quiebre-20261104-2146`, rampa hasta 150 vistas/s con k6 en la imagen
  `grafana/k6` contra `host.docker.internal:8080`): a los ~15 s, con k6 abriendo hasta 300 conexiones,
  las respuestas se cortaron (`EOF`, timeouts de 30 s) y k6 abortó. Diez minutos antes la misma prueba
  hasta 50 vistas/s (≈100 VUs, casi siempre 0–5 en uso) no tuvo errores.
- **No es la lógica**: después de la prueba, `curl localhost:8080/api/health/ready` desde Windows da
  `000` y el mismo `curl` dentro del contenedor da `200`; también deja de responder la gestión (`:9990`).
  El volcado de hilos (`perf/out/hilos-logica-2146.txt`) no muestra deadlock ni hilos ocupados, el log no
  tiene errores y en Postgres las 20 conexiones del pool están ociosas. La JVM está sana; lo que se cayó
  es el reenvío de puertos del host al contenedor, y no se recupera solo.
- **Consecuencia para las pruebas**: el quiebre medido así sería el de Docker Desktop, no el del sistema.
  `k6.sh` acepta `K6_RED=<red del compose>` para correr k6 dentro de la red y pegarle a `wildfly-logica`
  directo. No es un cambio del backend; en Elastic Cloud no aplica.

## 9. Picos de latencia cada 10 minutos (`FinalizacionViajes`) — a confirmar

- **Evidencia** (04/11, `frontoffice-pico-20261104-2113`): con la carga ya en la base (2 vistas/s), el
  minuto de las 00:20 tuvo p95 de 387 ms contra 60–130 ms del resto; el monitor muestra en ese momento
  Postgres con 44 % de CPU y 2 consultas activas. `FinalizacionViajes` corre con `minute = "*/10"` y
  recorre las guías en curso para cerrar las vencidas.
- **No se repitió** (04/11, `frontoffice-sostenida-20261104-2126`, 2 vistas/s): la prueba cruzó las
  00:30 y ese minuto tuvo p95 de 50 ms, igual que el resto (50–62 ms). Puede que el costo dependa de
  cuántas guías vencidas haya para cerrar (a las 00:20 pudo haber muchas de la carga de volumen y a las
  00:30 ya no). Confirmarlo en una sostenida larga (60 min) recién cargados los datos; ver la consulta con
  `log_min_duration_statement` o `pg_stat_statements` y si le falta un índice.

## 6. `wildfly-ingesta` se redesplegaba en loop en Windows — resuelto

- **Evidencia** (04/11, monitor): sin eventos, 400–900 % de CPU cada 10–15 s, heap lleno (506 de 512 MB),
  GC de hasta 1,3 s por segundo, 340–390 hilos, memoria del contenedor creciendo; `jcmd` mostró 700.000
  instancias de `java.lang.Class` y el log, el ciclo `Stopped deployment` / `Starting deployment` del WAR y
  de los `TEST-*.xml` de surefire. Distorsionó la primera corrida de `falla-balanzas MODO=colgado` (p95 de
  4 s sin relación con la falla).
- **Arreglo** (commit `0642db3`): `scan-interval=0` en Windows y `auto-deploy-xml=false`, como la lógica.
  Después: CPU 0,3–1 %, heap 100–200 MB, GC 0, 100 hilos, 695 MB.
- Solo afectaba al entorno de desarrollo en Windows (el target `prod` no usa el volumen).

## 7. Entorno de desarrollo — notas

- `docker compose up --build` falla en Docker Desktop de Sebastian (`failed to execute bake`, también con
  `COMPOSE_BAKE=false`). Mientras tanto, construir con `docker build -f infra/wildfly/<x>/Dockerfile
  --target dev --build-arg ENTORNO=windows -t cargauy-backend-wildfly-<x> .` y `docker compose up -d <x>`.
- kafkajs con Node 26 muestra `TimeoutNegativeWarning` al conectar: es de la librería y no afecta los envíos.

## Lo que funcionó como se esperaba (para el informe)

- **Estabilidad corta** (04/11, `frontoffice-sostenida-20261104-2126`, 5 min a 2 vistas/s, mezcla
  encargado/funcionario `PESOS=0,80,20`): 826 consultas, 0 errores, p95 55 ms; p95 por minuto de 74 a
  50 ms (baja con la caché caliente), **no se degrada**. La consulta más lenta es `GET /guias` del
  funcionario (p95 187 ms, mediana 166 ms, siempre por encima del resto): primer candidato a revisar
  (índice o `count` de la paginación) si el quiebre muestra que es la que cae primero.

- **Balanzas caída** (`falla-balanzas-20261104-1839`): 503 `BALANZAS_NO_DISPONIBLE` cada vez más rápido
  (1056 → 23 ms) a medida que se abre el breaker, sigue en 503 unos 60 s después de volver el nodo y se
  recupera solo. Frontoffice con p95 de 93 ms y 0 errores durante toda la prueba.
- **Balanzas colgada** (`falla-balanzas-20261104-1901`): la primera auditoría espera 16 s (timeouts y
  reintentos), la siguiente 10 s y desde ahí 19 ms (breaker abierto); se recupera a los ~45 s. Frontoffice
  con p95 de 138 ms.
- **PDI colgada** (`falla-pdi-20261104-2054`, con `TASA=2 PESOS=0,80,20` para que no interfiera el
  hallazgo 1): las primeras altas fallan con 503 `PDI_NO_DISPONIBLE` en 6,2 s (2 intentos de 3 s), después
  de abrirse el breaker en 15–30 ms (con un reintento de 3 s cada tanto); al volver la PDI, 503 unos 15 s
  más y después responde. Frontoffice con p95 de 101 ms. Los `EOF` de esa corrida son del hallazgo 8.
- **Tracking sin pérdida e idempotente** (`tracking-humo-20261104-1930`): 276 de 276 eventos en Mongo,
  13 duplicados sin documentos de más, latencia p50 de 4 ms.
- **La ingesta no se ve afectada por la caída de la lógica** (`tracking-nominal-20261104-1944`, en la
  misma corrida que el hallazgo 1): 82.580 de 82.580 eventos en Mongo, 856 duplicados sin documentos de
  más, 801 fuera de orden; latencia p50 de 4 ms; 92 ev/s de promedio con picos de 281 ev/s al ponerse al
  día. Evidencia del desacople entre la recepción de tracking y el núcleo (DA013, AC21).
