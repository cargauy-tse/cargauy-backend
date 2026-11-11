#!/usr/bin/env bash
# Prepara perf/out/usuarios.json: ids de usuarios por rol y muestras de
# guias, infracciones y permisos que usan los scripts de k6 y el monitor (ver
# datos/usuarios.sql). Correrlo despues de cargar los datos (seed y, para la
# prueba real, datos/cargar.sh), y de nuevo si se recargan.
set -euo pipefail

perf="$(cd "$(dirname "$0")" && pwd)"
cd "$perf/.."
mkdir -p "$perf/out"

docker compose exec -T postgis sh -c \
    'psql -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' \
    < "$perf/datos/usuarios.sql" | tr -d '\r' > "$perf/out/usuarios.json"

node -e '
const u = JSON.parse(require("fs").readFileSync(process.argv[1], "utf-8"));
console.log(`usuarios.json: ${u.encargados.length} encargados, ${u.funcionarios.length} funcionarios, ${u.administradores.length} administradores, ${u.permisos.length} permisos, ${u.guias.length} guias, ${u.infracciones.length} infracciones`);
if (!u.encargados.length || !u.funcionarios.length || !u.administradores.length) {
    console.error("Faltan usuarios: cargar antes infra/seed/seed.sh (y perf/datos/cargar.sh para el volumen)");
    process.exit(1);
}
' "$perf/out/usuarios.json"
