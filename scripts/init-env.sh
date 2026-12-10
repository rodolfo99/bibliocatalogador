#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
[[ ! -e .env ]] || exit 0
umask 077
temp_env=$(mktemp .env.XXXXXX)
trap 'rm -f "$temp_env"' EXIT
secret() { od -An -N32 -tx1 /dev/urandom | tr -d ' \n'; }
{
  echo "DB_PASSWORD=$(secret)"
  echo "ADMIN_USER=admin"
  echo "ADMIN_PASSWORD=$(secret)"
  echo 'DEMO_DATA=true'
  echo 'BASE_URI=http://localhost:8080/api/public/resources/'
  echo 'APP_TIMEZONE=America/Mexico_City'
} > "$temp_env"
# Publish the complete file with an exclusive link, even on concurrent launches.
if ln "$temp_env" .env 2>/dev/null; then
  echo 'Cuenta inicial: admin. Consulte ADMIN_PASSWORD en .env.'
elif [[ ! -f .env ]]; then
  echo 'No se pudo crear .env.' >&2; exit 1
fi
