#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'USAGE'
Uso: bash compilar.sh [todo|servidor|clientes|MODULO]

Sin argumento, o con todo, compila el servidor y los nueve clientes.
  servidor   Compila Spring y copia el JAR ejecutable a releases/.
  clientes   Compila los nueve clientes Angular.
  MODULO     Compila un cliente: analisis, inventario, prestamos, consultas,
             administracion, adquisiciones, servicios, repositorio u opac.

Requisitos locales: JDK 21 y Maven para el servidor; Node.js 24 y npm
para los clientes. Las pruebas de integracion requieren PostgreSQL y se
ejecutan por separado con Maven verify. Use -h, --help o ayuda para ayuda.
USAGE
}

if (( $# > 1 )); then usage >&2; exit 2; fi
target=${1-todo}
case "$target" in
  -h|--help|ayuda) usage; exit 0 ;;
  todo|servidor|clientes|analisis|inventario|prestamos|consultas|administracion|adquisiciones|servicios|repositorio|opac) ;;
  *) printf 'Destino desconocido: %s\n' "$target" >&2; usage >&2; exit 2 ;;
esac

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    printf 'No se encontro %s. %s\n' "$1" "$2" >&2
    exit 1
  fi
}

# Comprobar todos los requisitos del destino antes de iniciar la compilacion.
if [[ "$target" == todo || "$target" == servidor ]]; then
  require_command java 'Instale JDK 21 y configure JAVA_HOME/PATH.'
  require_command javac 'Instale JDK 21; un entorno JRE no basta para compilar.'
  require_command mvn 'Instale Maven y agregue su directorio bin a PATH.'
fi
if [[ "$target" != servidor ]]; then
  require_command node 'Instale Node.js 24 (incluye npm).'
  require_command npm 'Instale Node.js 24 (incluye npm).'
fi

if [[ "$target" == todo || "$target" == servidor ]]; then
  # Tomar la version propia, omitiendo la version del parent Spring Boot.
  version=$(awk -F '[<>]' '
    /<parent>/ { parent = 1 }
    /<\/parent>/ { parent = 0; next }
    !parent && /<version>/ { print $3; exit }
  ' backend/pom.xml)
  if [[ ! "$version" =~ ^[0-9A-Za-z][0-9A-Za-z._+-]*$ ]]; then
    printf 'No se pudo leer la version de backend/pom.xml.\n' >&2
    exit 1
  fi
  printf 'Compilando el servidor BiblioFrame %s...\n' "$version"
  mvn -B -ntp -f backend/pom.xml clean package -DskipTests
  jar="backend/server/target/server-${version}.jar"
  if [[ ! -s "$jar" ]]; then
    printf 'Maven no produjo el JAR esperado: %s\n' "$jar" >&2
    exit 1
  fi
  mkdir -p releases
  cp -- "$jar" "releases/biblioframe-server-${version}.jar"
  printf 'Servidor compilado: releases/biblioframe-server-%s.jar\n' "$version"
fi

if [[ "$target" != servidor ]]; then
  (
    cd frontend
    npm ci --no-audit --no-fund
    if [[ "$target" == todo || "$target" == clientes ]]; then
      npm run build
    else
      npm run build:module -- "$target"
    fi
  )
  if [[ "$target" == todo || "$target" == clientes ]]; then
    printf 'Clientes compilados: frontend/dist/<modulo>/browser/\n'
  else
    printf 'Cliente compilado: frontend/dist/%s/browser/\n' "$target"
  fi
fi

printf 'Compilacion terminada correctamente.\n'
