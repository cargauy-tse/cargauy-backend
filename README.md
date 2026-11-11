# cargauy-backend

Componente central de **carga.uy** (Java, Maven, WildFly) — Taller de Sistemas Empresariales, Grupo 06, 2026.

## Requisitos

Docker con Docker Compose, JDK y Maven.

## Configuración (`.env`)

```sh
cp .env.example .env
```

Los valores de `.env.example` sirven para desarrollo. Conviene revisar:

- Las claves `changeme`: cualquier valor sirve en local (`KAFKA_SSL_PASSWORD` y `ACTAS_FIRMA_CLAVE`, mínimo 6 caracteres).
- `GUBUY_CLIENT_ID` / `GUBUY_CLIENT_SECRET`: credenciales de ID Uruguay (testing). Solo hacen falta para el login con gub.uy.
- `PDI_URL`: nodo de `sistema-pdi` (por defecto uno local en el puerto 3100). Si se deja vacío se usa una PDI simulada con las personas de `PDI_PERSONAS` (`cedula;nombre;apellido;AAAA-MM-DD`, separadas por `|`).
- Docker Desktop en Windows: descomentar `COMPOSE_FILE` al final del archivo.

Cada variable está explicada en un comentario en `.env.example`.

## Levantar todo

```sh
./levantar.sh
```

Borra los contenedores y volúmenes (`docker compose down -v`), compila (`mvn clean package`), levanta los servicios (`docker compose up -d`) y carga los datos de prueba (`infra/seed/seed.sh`).

API en http://localhost:8080/api.

Las convenciones del código están en [CONVENCIONES.md](CONVENCIONES.md).
