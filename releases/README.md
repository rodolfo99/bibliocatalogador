# Servidor de BiblioFrame 2.1.0

El JAR ejecutable requiere Java 21 y PostgreSQL. Se genera a partir de las fuentes y no necesita estar en Git para construir las imágenes Docker.

Desde la raíz ejecute `bash compilar.sh servidor` en Linux/WSL o `.\compilar.bat servidor` en Windows. El script genera `backend/server/target/server-2.1.0.jar` y lo copia aquí como `biblioframe-server-2.1.0.jar`. Para compilar además los nueve clientes, omita el argumento `servidor`.

Compose compila directamente dentro de sus imágenes mediante Maven y Angular. No toma el JAR de esta carpeta ni los archivos locales de `frontend/dist/`; los iniciadores funcionan desde el código fuente. Para reconstruir y arrancar ejecute `bash iniciar.sh` o `.\iniciar.bat`.

`SHA256SUMS.txt` comprueba los archivos versionados de esta revisión, no los artefactos generados por una compilación local. Instrucciones completas: [Compilación](../docs/COMPILACION.md).
