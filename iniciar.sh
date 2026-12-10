#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
modules=(analisis inventario prestamos consultas administracion adquisiciones servicios repositorio opac)
module=${1:-todo}
if (( $# > 1 )) || [[ "$module" != todo && " ${modules[*]} " != *" $module "* ]] || [[ ! "$module" =~ ^[a-z]+$ ]]; then
  echo "Uso: $0 [todo|${modules[*]}]" >&2; exit 2
fi
docker compose version >/dev/null
bash scripts/init-env.sh
export COMPOSE_PARALLEL_LIMIT=${COMPOSE_PARALLEL_LIMIT:-2}
# Evitar que solo las fechas de las attestations cambien la identidad de una imagen en cache.
# Las fuentes modificadas siguen recompilando la imagen mediante --build.
export BUILDX_NO_DEFAULT_ATTESTATIONS=${BUILDX_NO_DEFAULT_ATTESTATIONS:-1}
args=()
if [[ "$module" != todo ]]; then args+=("$module"); fi
echo 'Comprobando PostgreSQL y Spring. Compose espera sus controles de salud.'
docker compose up -d --build --wait --wait-timeout 300 "${args[@]}"
for i in "${!modules[@]}"; do
  if [[ "$module" == todo || "$module" == "${modules[i]}" ]]; then
    echo "${modules[i]}  http://localhost:$((4201+i))"
  fi
done
