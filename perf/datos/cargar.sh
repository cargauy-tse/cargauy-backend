#!/usr/bin/env bash
# Carga los datos de volumen de la prueba de performance (ver volumen.sql).
# Borra antes los de una corrida anterior. Se corre desde cualquier lugar,
# con el compose de cargauy-backend levantado y el seed ya cargado.
#
#   perf/datos/cargar.sh                          # valores por defecto
#   perf/datos/cargar.sh -v empresas=200          # escala chica, para probar
#   perf/datos/cargar.sh --limpiar                # solo borra
set -euo pipefail

datos="$(cd "$(dirname "$0")" && pwd)"
cd "$datos/../.."

psql_en_contenedor() {
    # Los -v se pasan tal cual a psql (sin espacios en los valores)
    docker compose exec -T postgis sh -c \
        "psql -q -v ON_ERROR_STOP=1 $* -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\""
}

if [ "${1:-}" = "--limpiar" ]; then
    psql_en_contenedor < "$datos/limpiar.sql"
    echo "Datos de volumen borrados"
    exit 0
fi

cat "$datos/limpiar.sql" "$datos/volumen.sql" | psql_en_contenedor "$@"
echo "Datos de volumen cargados"
