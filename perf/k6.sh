#!/usr/bin/env bash
# Corre un script de perf/k6 con la configuracion de perf/.env y guarda la
# salida en perf/out:
#
#   perf/k6.sh frontoffice ESCENARIO=sostenida TASA=10 DURACION=60m
#   perf/k6.sh falla-pdi
#   perf/k6.sh falla-balanzas MODO=colgado
#
# Los VAR=valor se pasan a k6 como -e VAR=valor (ver el encabezado de cada
# script). Lo que va despues de -- se pasa tal cual a k6 run.
#
# Deja en perf/out/<script>[-<escenario>]-<fecha>:
#   .csv.gz          cada medicion (para analizar.mjs)
#   -resumen.json    el resumen de k6 (thresholds, percentiles)
#   -consola.log     la salida de la consola (en las fallas, la linea de tiempo)
# y para frontoffice corre analizar.mjs al terminar.
#
# Usa k6 si esta instalado (Windows: winget install k6 --source winget; macOS:
# brew install k6); si no, la imagen grafana/k6 de Docker.
#
# Toma BASE_URL y JWT_SECRET de perf/.env (ver perf/.env.example).
#
# Los ${a[@]+"${a[@]}"} son porque el bash 3.2 de macOS trata a un array vacio
# como variable sin definir bajo set -u.
set -euo pipefail

perf="$(cd "$(dirname "$0")" && pwd)"

script="${1:-}"
if [ -z "$script" ] || [ ! -f "$perf/k6/$script.js" ]; then
    echo "Uso: perf/k6.sh <frontoffice|falla-pdi|falla-balanzas> [VAR=valor ...] [-- opciones de k6]" >&2
    exit 1
fi
shift

variables=()
extra=()
escenario=""
while [ $# -gt 0 ]; do
    case "$1" in
        --) shift; extra=("$@"); break ;;
        *=*)
            variables+=(-e "$1")
            [ "${1%%=*}" = "ESCENARIO" ] && escenario="-${1#*=}"
            ;;
        *) echo "Argumento desconocido: $1 (se esperaba VAR=valor)" >&2; exit 1 ;;
    esac
    shift
done
if [ "$script" = "frontoffice" ] && [ -z "$escenario" ]; then
    escenario="-humo"
fi

if [ ! -f "$perf/out/usuarios.json" ]; then
    echo "Falta perf/out/usuarios.json: correr antes perf/preparar.sh" >&2
    exit 1
fi
. "$perf/lib/entorno.sh"
cargar_entorno "$perf/.env"
if [ -z "${JWT_SECRET:-}" ]; then
    echo "Falta JWT_SECRET: definirla en perf/.env (ver perf/.env.example)" >&2
    exit 1
fi

nombre="$script$escenario-$(date +%Y%m%d-%H%M)"
mkdir -p "$perf/out"

# k6 sale con error si no se cumple algun threshold: igual hay que analizar
set +e

if command -v k6 > /dev/null; then
    cd "$perf/k6"
    k6 run \
        -e JWT_SECRET="$JWT_SECRET" \
        -e USUARIOS="$perf/out/usuarios.json" \
        ${variables[@]+"${variables[@]}"} \
        --out "csv=$perf/out/$nombre.csv.gz" \
        --summary-export "$perf/out/$nombre-resumen.json" \
        ${extra[@]+"${extra[@]}"} \
        "$script.js" 2>&1 | tee "$perf/out/$nombre-consola.log"
else
    # K6_RED=<red de docker compose> corre k6 dentro de esa red y le habla a la
    # logica directo (http://wildfly-logica:8080/api), sin pasar por el reenvio de
    # puertos de Docker Desktop, que en Windows se corta con cientos de conexiones
    # simultaneas (ver hallazgo 11). Ej.: K6_RED=cargauy-backend_default
    red=()
    base_defecto="http://host.docker.internal:8080/api"
    if [ -n "${K6_RED:-}" ]; then
        red=(--network "$K6_RED")
        base_defecto="http://wildfly-logica:8080/api"
        echo "k6 no esta instalado: uso la imagen grafana/k6 en la red $K6_RED (el backend es wildfly-logica)"
    else
        echo "k6 no esta instalado: uso la imagen grafana/k6 (el backend se ve como host.docker.internal)"
    fi
    # En Git Bash, pwd -W da la ruta de Windows que entiende Docker Desktop
    montaje="$(cd "$perf" && (pwd -W 2> /dev/null || pwd))"
    MSYS_NO_PATHCONV=1 docker run --rm -i \
        --add-host=host.docker.internal:host-gateway \
        ${red[@]+"${red[@]}"} \
        -v "$montaje:/perf" -w /perf/k6 \
        -e JWT_SECRET="$JWT_SECRET" \
        -e USUARIOS=/perf/out/usuarios.json \
        -e BASE_URL="${BASE_URL:-$base_defecto}" \
        -e PDI_ADMIN_URL="${PDI_ADMIN_URL:-http://host.docker.internal:3100/admin/falla}" \
        -e BALANZAS_FALLA_URL="${BALANZAS_FALLA_URL:-http://host.docker.internal:3299/falla}" \
        ${variables[@]+"${variables[@]}"} \
        grafana/k6 run \
        --out "csv=/perf/out/$nombre.csv.gz" \
        --summary-export "/perf/out/$nombre-resumen.json" \
        ${extra[@]+"${extra[@]}"} \
        "$script.js" 2>&1 | tee "$perf/out/$nombre-consola.log"
fi

estado=${PIPESTATUS[0]}
set -e

if [ "$script" = "frontoffice" ] && [ -f "$perf/out/$nombre.csv.gz" ]; then
    node "$perf/analizar.mjs" "$perf/out/$nombre.csv.gz" || true
fi
echo "Salida en perf/out/$nombre.*"
if [ "$estado" -eq 99 ]; then
    echo "k6: no se cumplio algun threshold (ver el resumen)"
fi
exit "$estado"
