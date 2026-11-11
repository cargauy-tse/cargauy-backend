# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Module layout, `logica` package shape and naming conventions: @CONVENCIONES.md

Stack: Java 25, Jakarta EE 11 on WildFly 41, Hibernate 7 + Jakarta Data repositories, Lombok. Multi-module Maven (`datatypes`, `entidades`, `logica` ejb, `servicios` war, `ingesta-tracking` war, `ear`).

## Build and run

- Dev: `cp .env.example .env`, fill it in, `docker compose up`, then `mvn package` on the host. `./ear/target` is bind-mounted as WildFly's `standalone/deployments`, so `mvn package` hot-deploys. API at http://localhost:8080/api, debug port 8787 (ingesta: 8081 / 8788).
- **Docker Desktop on Windows**: the bind-mounted `ear/target` has flaky `mtime`s there, which makes the deployment-scanner redeploy `cargauy.ear` in a loop every ~15s and breaks any `@Schedule` timer. Build with the override instead of plain `docker compose up`: `docker compose -f docker-compose.yml -f docker-compose.windows.yml up -d --build` (or set `COMPOSE_FILE=docker-compose.yml;docker-compose.windows.yml` in `.env`). It builds `wildfly-logica` and `wildfly-ingesta` with `ENTORNO=windows`, which applies their `infra/wildfly/*/configuracion-windows.cli` on top of the normal config and sets `scan-interval=0` (deploy only at container start). On Windows, after `mvn package` you must `docker compose restart wildfly-logica` (and `wildfly-ingesta` if it changed) instead of relying on hot-deploy. Without it the ingesta redeploys `ingesta-tracking.war` in the same loop, leaking classes until the heap is full and the GC eats several cores (seen 04/11 in the performance test).
- `mvn clean` wipes the bind-mounted deployments dir and undeploys the app. Don't run it in the normal loop, but DO run it after changing dependencies: jar names in the EAR carry no version and the ear plugin only copies newer files, so stale jars survive in `ear/ear-work` (this broke Tika once).
- `JWT_SECRET` (>= 32 chars), `ARCHIVOS_URL_SECRETO` (base64, >= 32 bytes) and `ARCHIVOS_URL_BASE` are required or the EAR deployment fails. `FRONTOFFICE_URL` / `BACKOFFICE_URL` feed the CORS allow-list; if missing, no origin is allowed.
- New annotation processors must be added to `annotationProcessorPaths` in the root `pom.xml` (JDK 23+ ignores processors on the classpath).

## Tests

- JUnit 5 + Mockito, no container. Single test: `mvn -pl logica -am test -Dtest=EmpresaServicioTest#creaUnPermisoAunqueYaTengaOtros -Dsurefire.failIfNoSpecifiedTests=false`
- EJBs are tested by `new`-ing them and assigning mocks to their `@Inject` / `@Resource` fields directly, so keep injected fields package-private (not `private`).
- Singletons that read env vars expose `iniciar(Function<String,String> entorno)` (called with `System::getenv` from `@PostConstruct`) so tests can inject values. Follow this for new env-dependent beans.
- Use real mappers in tests (`servicio.xMapper = new XMapperImpl()`), never mocks.
- Test method names are Spanish camelCase sentences (`creaUnPermisoAunqueYaTengaOtros`).

## Conventions

- Code, comments and javadoc in Spanish, comments without accents. Format with prettier-java (4-space indent, width 80): `mvn spotless:apply` (needs Node/npm; not bound to any build phase).
- Schema is owned by Flyway (`hbm2ddl.auto=validate`): any entity change needs a new `infra/postgis/migrations/V<n>__<desc>.sql`.
- `CodigoError` (`datatypes/.../error/CodigoError.java`) is a client contract: only add values, never rename or remove.
- From `logica`, throw only subclasses of the `comun.excepciones` categories (`ExcepcionNegocio`, rollback=true); the category decides the HTTP status in `ExcepcionNegocioMapper`. Never throw raw exceptions or `WebApplicationException` from `logica`.
- Pagination is 1-based; use `Persistencia.orden()` / `Persistencia.mapear()`.
- Mappers are MapStruct with `@Mapper(config = ConfiguracionMappers.class)`, injected as CDI beans; see CONVENCIONES › Mappers. Jakarta Data repos run on a `StatelessSession` (no lazy loading), so whatever a mapper reads beyond an association's id must be loaded up front. `findById` joins EAGER to-one associations; queries don't (N+1) unless they `join fetch`. Archivos go to mappers as `@Context Adjuntos` (`servicioArchivos.adjuntos(...)`, one query).
- Archivos are attached polymorphically without FKs: when deleting an owner, call `servicioArchivos.eliminarTodos(...)` explicitly (see `VehiculoServicio.eliminarVehiculo`).
- `servicios` depends on `logica` with `provided` scope; keep runtime-only libs (e.g. jjwt-impl) in `logica`'s pom so they don't land in the WAR.

## ingesta-tracking

- Delivery is at-least-once: the offset is committed only after the batch is saved in Mongo, and duplicates are dropped by `_id = matricula_timestamp` (timestamp truncated to millis, Mongo's date precision). Keep that order if you touch `ConsumidorTracking`.
- Invalid messages are logged and skipped, never retried: retrying would block the partition forever.
- Pass Kafka deserializers as instances, not class names in the properties: Kafka loads them with a classloader that can't see the WAR.
- Its pom pins Byte Buddy (test scope) because the one Mockito brings doesn't support Java 25; `logica` doesn't need it because Hibernate brings a newer one.
- `AlmacenEventos` adds `recibidoEn` (insertion time, not the event's own `timestamp`) to every document; `AuditoriaTrackingJob` (see below) windows on it. The `eventos_tracking` validator requires it. Gotcha: `infra/mongodb/init/*.js` only runs once against an empty Mongo volume — changing the validator needs `docker compose down -v`, not just `up`. If you reinit Mongo without also rebuilding this WAR (`mvn package`), the old code won't send `recibidoEn` and every insert fails validation (`Document failed validation`, logged as a warning, easy to miss).
- Connects to Kafka over its own listener, `INGESTA` (`kafka:9094` by default, `KAFKA_INGESTA_HOST`/`KAFKA_INGESTA_PORT` if the broker and this WAR end up on separate networks in a real deployment), with SASL_SSL + SCRAM-SHA-512 — a **dedicated** listener, not `EXTERNAL` (the one `sistema-tracking` uses): `KAFKA_ADVERTISED_LISTENERS` only takes one address per listener, so a same-network container hitting `EXTERNAL` would get back the address meant for host clients and fail to connect (same gotcha as `sistema-tracking`'s README, just the ingesta side of it). The Kafka user is also separate (`KAFKA_INGESTA_USER`, read+describe only on `tracking-eventos` and the `ingesta-tracking` consumer group — never write; `KAFKA_TRACKING_USER` stays write-only, used by `sistema-tracking`).
- `ConsumidorTracking.propiedades(...)` now requires `KAFKA_SASL_USER`, `KAFKA_SASL_PASSWORD` and `KAFKA_SSL_CA_LOCATION` in addition to `MONGO_URI`/`KAFKA_BOOTSTRAP_SERVERS`. No manual certificate copy needed here (unlike `sistema-tracking`'s `docker compose cp ... kafka-ca.pem .`): the compose mounts the `kafka_secrets` volume read-only into `wildfly-ingesta`, which already has the file. `kafka-clients` 4.3.1+ reads that PEM straight as the truststore (`ssl.truststore.type=PEM`) — no conversion to a Java keystore needed.

## Tracking audit job (`logica/tracking`)

- `AuditoriaTrackingJob` (CU 3.4.5, DA010, DA015 pending formal write-up in the SAD): the first code that reads Mongo from `logica` (`MongoTrackingProducer`, read-only `logica_ro` user — `ingesta-tracking` still owns all writes via `ingesta_rw`). Same shape as `LimpiezaArchivos`: `@Singleton`, `@Schedule(hour = "2", ...)`, `NOT_SUPPORTED` transaction on the scheduled method, per-item `try`/`catch` so one bad matricula doesn't block the rest.
- `EventosTrackingRepositorio` never pulls raw tracking events into the JVM (~2880/vehicle/day at the 30s cadence): it runs a Mongo aggregation (`$match` on `recibidoEn` + `$group`/`$addToSet` by calendar day) and gets back one entry per matricula with the set of days it had activity and a count.
- The job's window is `[ultimaCorridaAuditoriaTracking - margen, now)`, bounded by `recibidoEn` so late-arriving events (lost connectivity) aren't skipped. The checkpoint is a plain field on `ConfiguracionSistema` (`ultimaCorridaAuditoriaTracking`), not a separate entity/table — read/written through the existing `ConfiguracionRepositorio`.
- Gotcha: adding a plain field like that to `ConfiguracionSistema` needs an explicit `@Mapping(target = "...", ignore = true)` on `ConfiguracionMapper.actualizar`, or MapStruct's unmapped-target-property check fails the build.
- Matriculas with tracking activity but no matching `Vehiculo` land in `MatriculaNoIdentificada` instead of generating an infraction (no empresa to attach it to / notify). No REST endpoint or backoffice screen yet — just the entity and the job filling it.
- To test the job without waiting for 2 AM: temporarily widen the `@Schedule` (e.g. `minute = "*/2"`), `mvn package`, watch `wildfly-logica` logs for the job's `log.info` summary line, then revert and repackage. First run ever has no checkpoint, so it looks back a full day by default.

## Trip audit (`logica/viaje`, `logica/mensajeria`)

- CU 3.4.2 (Auditar eventos de viaje) and 3.4.4 (Auditar ruta de viaje), triggered by 3.4.3. `EventoViajeServicio` enqueues a `ViajeFinalizado {guiaId, finId}` (key = guiaId) when a fin is registered (chofer or autogenerated), when the chofer's fin replaces an autogenerated one, and when a late offline event lands after an autogenerated fin.
- Outbox: `ColaMensajes.encolar` inserts into `mensajes_salientes` in the caller's transaction; `PublicadorMensajes` (timer + `ejecuciones_tareas` lease `PUBLICACION_MENSAJES`) sends to Kafka and deletes each row after the broker acks. Never publish to Kafka directly from a transactional method: Kafka isn't part of the JTA transaction.
- Topic `viaje-finalizado` (created by `kafka-init`, auto-create is off) is consumed by two groups, `auditoria-eventos-viaje` and `auditoria-ruta-viaje` (`ConsumidoresAuditoriaViaje`), so each audit keeps its own offset. Without `KAFKA_BOOTSTRAP_SERVERS` nothing is published or consumed; messages wait in the outbox.
- `ConsumidorMensajes` copies the `ConsumidorTracking` policy: commit after the whole batch, `MensajeInvalidoException` = log and skip, any other exception = rewind the batch and retry after `KAFKA_REINTENTO_SEGUNDOS`. A message that always fails blocks its partition (no DLQ yet). `MensajeInvalidoException` is an `@ApplicationException` so it reaches the consumer unwrapped when thrown from an EJB.
- Everything is at-least-once and re-audits happen on purpose: each rule yields at most one infraction per guía and type (`claveHecho = <TIPO>:<guiaId>`), so retries don't duplicate cases. A message whose `finId` is no longer the guía's fin is obsolete and skipped (a newer one exists).
- Rules live in `ReglasAuditoriaViaje` (pure, no I/O): load is rebuilt from carga/descarga events starting empty at the inicio. If the Sistema de Balanzas is down (flow 4.a), Secuencia imposible and Exceso implícito are registered first and the exception makes the message retry. Desvío de ruta: `AuditoriaRutaViaje` copies the Mongo positions (`EventosTrackingRepositorio.posiciones`) into `posiciones_recorrido` (V32, `RecorridosGuia.reemplazar`: delete + one insert per audit, so the snapshot always matches the current fin, even for guías without a route) and PostGIS measures each one against `RutaGuia.trazado` (`ST_Distance` on geography); the rule only applies the tolerance. Guías without a stored route are not audited.
- `GET /guias/{id}/recorrido` (`ConsultaRecorrido`): the actual positions, each flagged `fueraDeRuta` when beyond the deviation tolerance (no polyline: straight lines between GPS points don't follow streets). Finished trips read the PostGIS snapshot (falling back to Mongo if not audited yet); `EN_CURSO` trips read Mongo from the inicio until now and measure them with `RecorridosGuia.medir`.

## Peripheral nodes (`logica/nodo`)

- Admin-only page in the backoffice (`/nodos-perifericos`, `NodoPerifericoResource`). Table `nodos_perifericos` (V29), `tipo` `TRACKING` or `BALANZAS`; there can be several nodes of each type, and all of them can be encendidos/apagados/verificados.
- Every node (`sistema-tracking` and `sistema-balanzas`) exposes the same control API (`GET /estado`, `POST /encender`, `POST /apagar`) behind header `x-admin-token`; the nucleo sends the shared `NODOS_PERIFERICOS_TOKEN` (`ClienteNodoPerifericoHttp`, timeouts from `NODOS_PERIFERICOS_TIMEOUT_MS`; the old `NODOS_TRACKING_*` names are still read as a fallback; no retries/breaker: a failure just leaves the node `SIN_RESPUESTA` until the next check). This is a control channel only: tracking events still flow one-way through Kafka (all tracking nodes share the same Kafka user), and pesajes are requested with `GET /pesajes`.
- Balanzas nodes replace the old `BALANZAS_URL` env var (now ignored, with a startup warning). `SistemaBalanzasHttp` reads the `BALANZAS` rows on every query (`NodoPerifericoRepositorio.todosDeTipo`, ordered by nombre), pages through each node sending the same token and tags each `Pesaje` with `balanza` (the node nombre, which also goes into the infraction evidence). One circuit breaker per node (keyed by id + URL). A node that fails (including one that is apagado: `/pesajes` answers 503) does not stop the others (AC10); a failed page discards that whole node, never partial data of one node. `Pesaje.juntar` orders by timestamp and drops identical pesajes reported by two nodes. `configurado()` = at least one balanzas node registered.
- `AuditoriaPesaje` queries each node with `pesajesDelNodo` from its own mark `nodos_perifericos.ultima_auditoria_pesaje` (V30; null = `AUDITORIA_PESAJE_DIAS_INICIALES` back; minus `DIAS_MARGEN`), audits what the responding nodes returned and only moves the marks of those nodes (and only if no infraction failed to register), so a node that was down gets its missing days on a later run. The result lists `nodosSinRespuesta`. Fails with `BALANZAS_NO_DISPONIBLE` only if no node answers. The `ejecuciones_tareas` row is now just the lease plus an informative last run.
- `AuditoriaEventosViaje` uses `pesajesDe` (`ConsultaPesajes`): with some nodes down it audits Evento no notificado with the rest and logs a warning with the guía and the missing nodes (missing pesajes can only hide an infraction, never create an unfair one); only if no node answers does it throw and the message is retried. The seed registers `balanzas-local` at `http://host.docker.internal:3200`.
- Node `nombre` (tracking) must equal the node's `TRACKING_PROVEEDOR`: it is the `proveedor` field of its events, which ingesta stores (optional field) and `EventosTrackingRepositorio.actividad` reads for "last activity / events in the last hour" (index `{proveedor, recibidoEn}`, created by ingesta at startup because the Mongo init scripts only run on an empty volume). If a tracking node reports another name, `ultimo_error` says so (not checked for balanzas nodes).
- `encender`/`apagar`/`verificar` are `NOT_SUPPORTED`: no transaction is held during the HTTP call, and `SIN_RESPUESTA` is saved even though the exception is rethrown (503).
- `MonitorNodosPerifericos`: fixed 10 s tick + `ejecuciones_tareas` lease `MONITOR_NODOS_PERIFERICOS`; each run only checks nodes whose `ultimo_chequeo` is older than `ConfiguracionSistema.intervaloChequeoNodos`, which the admin edits at `GET/PUT /nodos-perifericos/configuracion` (10-3600 s), so a change applies without redeploying or rescheduling the timer. `ConfiguracionMapper.actualizar` ignores that field.
- Local testing on Linux: `wildfly-logica` has `extra_hosts: host.docker.internal:host-gateway`, so a node on the host is registered as `http://host.docker.internal:<PORT>`. If the host runs `ufw`, it drops container-to-host traffic (connect timeout -> `SIN_RESPUESTA`) until the port range is allowed.

## Auth

- JWT via a Jakarta Security `HttpAuthenticationMechanism` (`servicios/.../seguridad/`). Missing/invalid tokens continue as anonymous and `@RolesAllowed` rejects them.
- The token comes from `Authorization: Bearer` (mobile app, scripts) or, for the web fronts, from the httpOnly cookie `cargauy_token` (`CookieSesion`); if the header is present the cookie is ignored. `POST /auth/login` sets the cookie (the body carries no token); the gub.uy callback sets it when `returnTo` is http/https and puts `#token=` in the fragment only for the mobile deep link; `POST /auth/logout` clears it; `GET /auth/me` returns the current session. A non-GET request authenticated only by the cookie must send `X-Requested-With: cargauy` (`FiltroCsrf`, 403 `CSRF_INVALIDO` otherwise). `CorsFilter` allows credentials for `FRONTOFFICE_URL` / `BACKOFFICE_URL`.
- In `@RolesAllowed` use the constants in `entidades/.../enums/Roles.java`, not the `Rol` enum.
- Do not put `@RolesAllowed` on EJBs. Role checks go on JAX-RS resources; inside EJBs read the caller from `@Resource SessionContext contexto`: `getCallerPrincipal().getName()` is the user UUID, `isCallerInRole(Roles.X)` checks the role. Ownership checks live in the EJB.

## Git

- GitLab (`gitlab.fing.edu.uy`), merged into `main` via MRs.
- Branches: `feature/`, `fix/`, `refactor/` + Spanish kebab-case (`feature/sistema-de-archivos`).
- Conventional Commits in Spanish, third-person present, lowercase, module as scope: `feat(logica): agrega ...`, `fix(ear): limpia ...`. Body as `- ` bullets explaining why.
