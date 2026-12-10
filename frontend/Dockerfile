FROM node:24-alpine AS build
WORKDIR /clients
COPY package*.json ./
RUN npm ci --no-audit --no-fund
COPY . .
ARG MODULE
RUN npx ng build "$MODULE"
FROM nginxinc/nginx-unprivileged:1.28-alpine
ARG MODULE
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /clients/dist/${MODULE}/browser/ /usr/share/nginx/html/
EXPOSE 8080
