# Servidor de BiblioFrame 2.1.0

El JAR ejecutable requiere Java 21 y PostgreSQL. El lanzador Compose de la raíz usa este archivo junto con los nueve clientes que contiene `frontend/dist/`. La verificación de integridad desde la raíz se ejecuta con `sha256sum -c SHA256SUMS.txt`.

Para volver a generar el servidor tras modificar las fuentes, ejecute `mvn -B -ntp -f backend/pom.xml package -DskipTests` y copie `backend/server/target/server-2.1.0.jar` sobre `releases/biblioframe-server-2.1.0.jar`. Para regenerar clientes ejecute `npm ci` y `npm run build` desde `frontend/`. Vuelva a ejecutar el lanzador para construir las imágenes con los archivos actualizados.
