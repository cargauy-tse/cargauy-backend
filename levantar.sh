#!/usr/bin/env bash
# Levanta el entorno completo desde cero: borra contenedores y volumenes,
# compila, levanta los servicios, carga los datos de prueba y sigue los logs
# de wildfly-logica (Ctrl+C deja de mostrarlos; los contenedores siguen)
set -euo pipefail
cd "$(dirname "$0")"

docker compose down -v
mvn clean package -DskipTests
docker compose up -d
infra/seed/seed.sh
docker compose logs -f wildfly-logica
