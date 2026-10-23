#!/usr/bin/env bash
# Carga los datos de desarrollo (ver el detalle en postgis.sql): Postgres,
# eventos de tracking en Mongo y el contenido de los archivos adjuntos en
# ./archivos (el directorio que se monta en wildfly-logica). Idempotente.
#
# Pensado para una base recien migrada: si quedan datos de otro seed con las
# mismas cedulas o matriculas, empezar de cero con
#
#   docker compose down -v && docker compose up -d
#
# y despues
#
#   infra/seed/seed.sh
set -euo pipefail

seed="$(cd "$(dirname "$0")" && pwd)"
cd "$seed/../.."

docker compose exec -T postgis sh -c \
    'psql -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' \
    < "$seed/postgis.sql"

docker compose exec -T mongodb sh -c \
    'mongosh --quiet -u "$MONGO_INITDB_ROOT_USERNAME" -p "$MONGO_INITDB_ROOT_PASSWORD" --authenticationDatabase admin "$MONGO_INITDB_DATABASE" --file /dev/stdin' \
    < "$seed/mongodb.js"

# Mismo esquema de directorios que AlmacenamientoDisco: <clave[0..2]>/<clave[2..4]>/<clave>
for pdf in "$seed"/archivos/*.pdf; do
    clave="$(basename "$pdf" .pdf)"
    destino="archivos/${clave:0:2}/${clave:2:2}"
    mkdir -p "$destino"
    cp "$pdf" "$destino/$clave"
done

echo "Seed cargado"
