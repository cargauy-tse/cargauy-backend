# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Module layout, `logica` package shape and naming conventions: @README.md

Stack: Java 25, Jakarta EE 11 on WildFly 41, Hibernate 7 + Jakarta Data repositories, Lombok. Multi-module Maven (`datatypes`, `entidades`, `logica` ejb, `servicios` war, `ingesta-tracking` war, `ear`).

## Build and run

- Dev: `cp .env.example .env`, fill it in, `docker compose up`, then `mvn package` on the host. `./ear/target` is bind-mounted as WildFly's `standalone/deployments`, so `mvn package` hot-deploys. API at http://localhost:8080/api, debug port 8787 (ingesta: 8081 / 8788).
- `mvn clean` wipes the bind-mounted deployments dir and undeploys the app. Don't run it in the normal loop, but DO run it after changing dependencies: jar names in the EAR carry no version and the ear plugin only copies newer files, so stale jars survive in `ear/ear-work` (this broke Tika once).
- `JWT_SECRET` (>= 32 chars), `ARCHIVOS_URL_SECRETO` (base64, >= 32 bytes) and `ARCHIVOS_URL_BASE` are required or the EAR deployment fails. `FRONTOFFICE_URL` / `BACKOFFICE_URL` feed the CORS allow-list; if missing, no origin is allowed.
- New annotation processors must be added to `annotationProcessorPaths` in the root `pom.xml` (JDK 23+ ignores processors on the classpath).

## Tests

- JUnit 5 + Mockito, no container. Single test: `mvn -pl logica -am test -Dtest=EmpresaServicioTest#creaElPermisoSiNoTiene -Dsurefire.failIfNoSpecifiedTests=false`
- EJBs are tested by `new`-ing them and assigning mocks to their `@Inject` / `@Resource` fields directly, so keep injected fields package-private (not `private`).
- Singletons that read env vars expose `iniciar(Function<String,String> entorno)` (called with `System::getenv` from `@PostConstruct`) so tests can inject values. Follow this for new env-dependent beans.
- Use real mappers in tests (`servicio.xMapper = new XMapperImpl()`), never mocks.
- Test method names are Spanish camelCase sentences (`creaElPermisoSiNoTiene`).

## Conventions

- Code, comments and javadoc in Spanish, comments without accents. Format with prettier-java (4-space indent, width 80): `mvn spotless:apply` (needs Node/npm; not bound to any build phase).
- Schema is owned by Flyway (`hbm2ddl.auto=validate`): any entity change needs a new `infra/postgis/migrations/V<n>__<desc>.sql`.
- `CodigoError` (`datatypes/.../error/CodigoError.java`) is a client contract: only add values, never rename or remove.
- From `logica`, throw only subclasses of the `comun.excepciones` categories (`ExcepcionNegocio`, rollback=true); the category decides the HTTP status in `ExcepcionNegocioMapper`. Never throw raw exceptions or `WebApplicationException` from `logica`.
- Pagination is 1-based; use `Persistencia.orden()` / `Persistencia.mapear()`.
- Mappers are MapStruct with `@Mapper(config = ConfiguracionMappers.class)`, injected as CDI beans; see README › Mappers. Jakarta Data repos run on a `StatelessSession` (no lazy loading), so whatever a mapper reads beyond an association's id must be loaded up front. `findById` joins EAGER to-one associations; queries don't (N+1) unless they `join fetch`. Archivos go to mappers as `@Context Adjuntos` (`servicioArchivos.adjuntos(...)`, one query).
- Archivos are attached polymorphically without FKs: when deleting an owner, call `servicioArchivos.eliminarTodos(...)` explicitly (see `VehiculoServicio.eliminarVehiculo`).
- `servicios` depends on `logica` with `provided` scope; keep runtime-only libs (e.g. jjwt-impl) in `logica`'s pom so they don't land in the WAR.

## ingesta-tracking

- Delivery is at-least-once: the offset is committed only after the batch is saved in Mongo, and duplicates are dropped by `_id = matricula_timestamp` (timestamp truncated to millis, Mongo's date precision). Keep that order if you touch `ConsumidorTracking`.
- Invalid messages are logged and skipped, never retried: retrying would block the partition forever.
- Pass Kafka deserializers as instances, not class names in the properties: Kafka loads them with a classloader that can't see the WAR.
- Its pom pins Byte Buddy (test scope) because the one Mockito brings doesn't support Java 25; `logica` doesn't need it because Hibernate brings a newer one.
- `AlmacenEventos` adds `recibidoEn` (insertion time, not the event's own `timestamp`) to every document; `AuditoriaTrackingJob` (see below) windows on it. The `eventos_tracking` validator requires it. Gotcha: `infra/mongodb/init/*.js` only runs once against an empty Mongo volume — changing the validator needs `docker compose down -v`, not just `up`. If you reinit Mongo without also rebuilding this WAR (`mvn package`), the old code won't send `recibidoEn` and every insert fails validation (`Document failed validation`, logged as a warning, easy to miss).

## Tracking audit job (`logica/tracking`)

- `AuditoriaTrackingJob` (CU 3.4.5, DA010, DA015 pending formal write-up in the SAD): the first code that reads Mongo from `logica` (`MongoTrackingProducer`, read-only `logica_ro` user — `ingesta-tracking` still owns all writes via `ingesta_rw`). Same shape as `LimpiezaArchivos`: `@Singleton`, `@Schedule(hour = "2", ...)`, `NOT_SUPPORTED` transaction on the scheduled method, per-item `try`/`catch` so one bad matricula doesn't block the rest.
- `EventosTrackingRepositorio` never pulls raw tracking events into the JVM (~2880/vehicle/day at the 30s cadence): it runs a Mongo aggregation (`$match` on `recibidoEn` + `$group`/`$addToSet` by calendar day) and gets back one entry per matricula with the set of days it had activity and a count.
- The job's window is `[ultimaCorridaAuditoriaTracking - margen, now)`, bounded by `recibidoEn` so late-arriving events (lost connectivity) aren't skipped. The checkpoint is a plain field on `ConfiguracionSistema` (`ultimaCorridaAuditoriaTracking`), not a separate entity/table — read/written through the existing `ConfiguracionRepositorio`.
- Gotcha: adding a plain field like that to `ConfiguracionSistema` needs an explicit `@Mapping(target = "...", ignore = true)` on `ConfiguracionMapper.actualizar`, or MapStruct's unmapped-target-property check fails the build.
- Matriculas with tracking activity but no matching `Vehiculo` land in `MatriculaNoIdentificada` instead of generating an infraction (no empresa to attach it to / notify). No REST endpoint or backoffice screen yet — just the entity and the job filling it.
- To test the job without waiting for 2 AM: temporarily widen the `@Schedule` (e.g. `minute = "*/2"`), `mvn package`, watch `wildfly-logica` logs for the job's `log.info` summary line, then revert and repackage. First run ever has no checkpoint, so it looks back a full day by default.

## Auth

- JWT via a Jakarta Security `HttpAuthenticationMechanism` (`servicios/.../seguridad/`). Missing/invalid tokens continue as anonymous and `@RolesAllowed` rejects them.
- The token comes from `Authorization: Bearer` (mobile app, scripts) or, for the web fronts, from the httpOnly cookie `cargauy_token` (`CookieSesion`); if the header is present the cookie is ignored. `POST /auth/login` sets the cookie (the body carries no token); the gub.uy callback sets it when `returnTo` is http/https and puts `#token=` in the fragment only for the mobile deep link; `POST /auth/logout` clears it; `GET /auth/me` returns the current session. A non-GET request authenticated only by the cookie must send `X-Requested-With: cargauy` (`FiltroCsrf`, 403 `CSRF_INVALIDO` otherwise). `CorsFilter` allows credentials for `FRONTOFFICE_URL` / `BACKOFFICE_URL`.
- In `@RolesAllowed` use the constants in `entidades/.../enums/Roles.java`, not the `Rol` enum.
- Do not put `@RolesAllowed` on EJBs. Role checks go on JAX-RS resources; inside EJBs read the caller from `@Resource SessionContext contexto`: `getCallerPrincipal().getName()` is the user UUID, `isCallerInRole(Roles.X)` checks the role. Ownership checks live in the EJB.

## Git

- GitLab (`gitlab.fing.edu.uy`), merged into `main` via MRs.
- Branches: `feature/`, `fix/`, `refactor/` + Spanish kebab-case (`feature/sistema-de-archivos`).
- Conventional Commits in Spanish, third-person present, lowercase, module as scope: `feat(logica): agrega ...`, `fix(ear): limpia ...`. Body as `- ` bullets explaining why.
