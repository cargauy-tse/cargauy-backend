# cargauy-backend

Componente central (Java, Maven, WildFly) de la plataforma **carga.uy** — Taller de Sistemas Empresariales, Grupo 06, 2026.

Contiene la lógica de negocio principal (gestión de empresas, vehículos, guías, infracciones y usuarios), el subsistema de detección automática de infracciones, el subsistema de notificaciones, y la ingesta/almacenamiento de los eventos de tracking recibidos vía Kafka desde el nodo periférico de Sistema de Tracking.

Repos relacionados: [`cargauy-mobile`](https://gitlab.fing.edu.uy/tse-06/cargauy-mobile) (app del chofer) y [`cargauy-frontend`](https://gitlab.fing.edu.uy/tse-06/cargauy-frontend) (frontoffice/backoffice web).

## Estructura

```
datatypes/         DTOs y codigos de error, por funcionalidad (empresa/, usuario/, ...)
entidades/         Entidades JPA y enums
logica/            EJBs con la logica de negocio
servicios/         API REST (JAX-RS): recursos/, errores/ (ExceptionMappers), seguridad/ (JWT)
ingesta-tracking/  WAR que consume los eventos de tracking de Kafka y los guarda en Mongo
ear/               Empaqueta logica + servicios en cargauy.ear
infra/             Migraciones de Postgres (Flyway), init de Mongo y Dockerfiles de WildFly
```

### Paquetes de `logica`

Un paquete por funcionalidad (`empresa`, `usuario`, `vehiculo`, `archivos`, `autenticacion`), y cada uno tiene todo lo suyo:

| Qué | Nombre |
|---|---|
| Interfaz `@Local` / session bean | `XServicioLocal` / `XServicio` |
| Repositorio de Jakarta Data | `XRepositorio` |
| Conversión entidad ↔ DTO | `XMapper` |
| Excepciones propias | `XException`, extendiendo una categoría de `comun.excepciones` |

`comun` tiene lo compartido; en `comun.excepciones` están las categorías de `ExcepcionNegocio` que `servicios` traduce a códigos HTTP. Una funcionalidad nueva (guías, infracciones, ...) va en un paquete nuevo con la misma forma.

### Convenciones

- Identificadores en español. Los términos técnicos (`Jwt`, `Mapper`, `Resource`, ...) y el módulo de gub.uy (`autenticacion.gubuy`) quedan en inglés.
- DTOs: `CrearXDto`, `ModificarXDto`, `DetalleXDto`, `ResumenXDto`.
- Los tests van en el mismo paquete que la clase que prueban; los helpers compartidos, en `testsupport`.
