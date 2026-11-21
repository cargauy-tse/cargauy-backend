#!/usr/bin/env bash
# Le pide al nodo de tracking que reproduzca el recorrido de demo Montevideo -
# Colonia con desvio por Nueva Helvecia para una matricula.
#
#   demo/desvio-de-ruta.sh [matricula] [duracionSegundos]
set -euo pipefail
cd "$(dirname "$0")/.."

TRACKING_URL="${TRACKING_URL:-http://localhost:3100}"
token="${NODOS_PERIFERICOS_TOKEN:-$(grep -E '^NODOS_PERIFERICOS_TOKEN=' .env | cut -d= -f2- || true)}"

curl -sS --fail-with-body -X POST "${TRACKING_URL%/}/demo/recorrido" \
    -H "x-admin-token: $token" -H "Content-Type: application/json" \
    -d "{\"matricula\": \"${1:-SCK7354}\", \"duracionSegundos\": ${2:-30}}"
echo
