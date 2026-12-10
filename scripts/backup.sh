#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
mkdir -p backups
backup_path="backups/biblioframe-$(date -u +%Y%m%dT%H%M%SZ).dump"
trap 'rm -f "$backup_path.partial"' EXIT
docker compose exec -T postgres sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc --no-owner --no-acl' > "$backup_path.partial"
mv "$backup_path.partial" "$backup_path"
printf 'Respaldo creado: %s\n' "$backup_path"
