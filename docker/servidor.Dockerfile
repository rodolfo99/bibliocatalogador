# syntax=docker/dockerfile:1
# Ruta compatible para construir con el directorio raiz como contexto.
FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /source
COPY backend/ ./
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp package -DskipTests \
    && cp server/target/server-*.jar /tmp/server.jar
FROM eclipse-temurin:21-jre-jammy AS jre
FROM postgres:17.11-bookworm
COPY --from=jre /opt/java/openjdk /opt/java/openjdk
ENV JAVA_HOME=/opt/java/openjdk PATH=/opt/java/openjdk/bin:$PATH
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 biblio && useradd --uid 10001 --gid biblio --no-create-home biblio \
    && mkdir -p /data/rdf /data/repository /data/backups && chown -R biblio:biblio /data
WORKDIR /app
COPY --from=build /tmp/server.jar /app/server.jar
USER 10001:10001
ENV RDF_DIRECTORY=/data/rdf REPOSITORY_DIRECTORY=/data/repository BACKUP_DIRECTORY=/data/backups TZ=UTC
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=6 CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java","-XX:MaxRAMPercentage=70","-jar","/app/server.jar"]
