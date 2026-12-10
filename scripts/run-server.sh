#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# .env es configuración local creada por init-env.sh; debe ser de confianza.
set -a
source .env
set +a
export DB_URL="${DB_URL:-jdbc:postgresql://localhost:5432/biblioframe}"
export DB_USER="${DB_USER:-biblioframe}"
export TZ="${APP_TIMEZONE:-America/Mexico_City}"
export RDF_DIRECTORY="${RDF_DIRECTORY:-$PWD/data/rdf}"
jar_path=backend/server/target/server-2.1.0.jar
if [ ! -f "$jar_path" ]; then jar_path=releases/biblioframe-server-2.1.0.jar; fi
exec java -jar "$jar_path"
