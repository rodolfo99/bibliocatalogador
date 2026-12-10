#!/usr/bin/env bash
set -euo pipefail
if [ "$#" -ne 1 ]; then echo "Uso: bash scripts/restore.sh /ruta/absoluta/respaldo.dump"; exit 2; fi
backup_path="$(realpath "$1")"
[ -f "$backup_path" ] || { echo "No existe el respaldo."; exit 2; }
cd "$(dirname "$0")/.."
docker compose up -d --wait postgres
# Se restaura exclusivamente en una instalación nueva y base vacía.
count="$(docker compose exec -T postgres psql -U biblioframe -d biblioframe -Atc "SELECT count(*) FROM information_schema.tables WHERE table_schema='public'")"
if [ "$count" != "0" ]; then echo "La base no está vacía. Use una instalación nueva; no se sobrescribieron datos."; exit 1; fi
docker compose stop server
docker compose exec -T postgres pg_restore -U biblioframe -d biblioframe --no-owner --no-acl --single-transaction < "$backup_path"
docker compose exec -T postgres psql -U biblioframe -d biblioframe -v ON_ERROR_STOP=1 <<'SQL'
DELETE FROM auth_token;
INSERT INTO rdf_outbox(work_id) SELECT id FROM bf_work ON CONFLICT(work_id) DO UPDATE SET queued_at=now();
SQL
echo "Restauración terminada. Ejecute docker compose up -d para reconstruir el grafo y abrir los módulos."
