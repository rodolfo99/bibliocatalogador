# syntax=docker/dockerfile:1
FROM node:24-alpine AS build
WORKDIR /clients
COPY package*.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY . .
ARG MODULE
RUN case "$MODULE" in \
      analisis|inventario|prestamos|consultas|administracion|adquisiciones|servicios|repositorio|opac) ;; \
      *) printf '%s\n' 'MODULE debe indicar uno de los nueve clientes de BiblioFrame.' >&2; exit 2 ;; \
    esac \
    && npm run build:module -- "$MODULE"
FROM nginxinc/nginx-unprivileged:1.28-alpine
ARG MODULE
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /clients/dist/${MODULE}/browser/ /usr/share/nginx/html/
EXPOSE 8080
HEALTHCHECK --interval=5s --timeout=3s --start-period=8s --retries=6 CMD wget -q -O /dev/null http://127.0.0.1:8080/ || exit 1
