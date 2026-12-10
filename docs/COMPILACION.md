# Compilar BiblioFrame en Linux, Windows y Docker

Hay dos formas de compilar. `compilar.sh` y `compilar.bat` generan el servidor y los clientes en el equipo. Docker compila esos mismos componentes dentro de sus imágenes al ejecutar los iniciadores o `docker compose build`.

## Compilación local

Para el servidor instale JDK 21 y Maven 3.9. Para los clientes instale Node 24 con npm. Añada las herramientas a `PATH`; los scripts muestran el requisito que falta antes de compilar. La primera compilación necesita Internet para descargar dependencias.

Abra una terminal en la raíz del proyecto. En PowerShell los archivos BAT se ejecutan con el prefijo `.\`; en CMD puede omitirlo. También puede invocar los scripts por su ruta completa desde otra carpeta. El BAT delega a `scripts/compilar.ps1` mediante Windows PowerShell y devuelve el código de salida de la compilación.

| Destino | Linux o WSL | Windows (PowerShell) |
|---|---|---|
| Todo: servidor y nueve clientes | `bash compilar.sh` | `.\compilar.bat` |
| Todo, de forma explícita | `bash compilar.sh todo` | `.\compilar.bat todo` |
| Servidor Spring Boot | `bash compilar-servidor.sh` | `.\compilar-servidor.bat` |
| Los nueve clientes Angular | `bash compilar-clientes.sh` | `.\compilar-clientes.bat` |
| Análisis | `bash compilar-analisis.sh` | `.\compilar-analisis.bat` |
| Inventario | `bash compilar-inventario.sh` | `.\compilar-inventario.bat` |
| Préstamos | `bash compilar-prestamos.sh` | `.\compilar-prestamos.bat` |
| Consultas | `bash compilar-consultas.sh` | `.\compilar-consultas.bat` |
| Administración | `bash compilar-administracion.sh` | `.\compilar-administracion.bat` |
| Adquisiciones | `bash compilar-adquisiciones.sh` | `.\compilar-adquisiciones.bat` |
| Servicios | `bash compilar-servicios.sh` | `.\compilar-servicios.bat` |
| Repositorio | `bash compilar-repositorio.sh` | `.\compilar-repositorio.bat` |
| OPAC | `bash compilar-opac.sh` | `.\compilar-opac.bat` |
| Ayuda | `bash compilar.sh ayuda` | `.\compilar.bat ayuda` |

Los compiladores separados delegan al compilador general. También puede usar sus argumentos, por ejemplo `bash compilar.sh servidor`, `bash compilar.sh prestamos`, `.\compilar.bat servidor` o `.\compilar.bat prestamos`.

Un nombre de módulo selecciona su cliente Angular. Para generar también el servidor utilice primero el destino `servidor`, o `todo` si necesita todos los clientes. Los módulos Java se ensamblan en un único servidor Spring.

### Archivos resultantes

| Componente | Salida |
|---|---|
| Servidor | `backend/server/target/server-2.1.0.jar` |
| Copia del servidor para ejecución o distribución | `releases/biblioframe-server-2.1.0.jar` |
| Cada cliente | `frontend/dist/<módulo>/browser/` |

La compilación del servidor usa Maven y omite la ejecución de las pruebas de integración para no exigir una base de datos. Los clientes se instalan con `npm ci`, respetando `package-lock.json`, y se compilan con el Angular CLI del proyecto. Un fallo detiene el proceso y devuelve un código de salida distinto de cero.

Los scripts de compilación no inician PostgreSQL ni Spring y no necesitan `.env`. Para ejecutar el servidor generado consulte el apartado “Ejecutar sin Docker” del [README](../README.md). Para pruebas de integración consulte la [validación](VALIDACION-2.1.md).

## Compilación dentro de Docker

Esta ruta requiere Docker Engine y Compose v2 en Linux, o Docker Desktop con contenedores Linux en Windows. Java, Maven, Node y npm están en las etapas de construcción de las imágenes; no hace falta instalarlos en el equipo anfitrión.

Los iniciadores ya construyen las imágenes antes de arrancar:

| Operación | Linux o WSL | Windows (PowerShell) |
|---|---|---|
| Construir y arrancar todo | `bash iniciar.sh` | `.\iniciar.bat` |
| Construir y arrancar Análisis y sus dependencias | `bash iniciar-analisis.sh` | `.\iniciar-analisis.bat` |
| Construir y arrancar Préstamos y sus dependencias | `bash iniciar-prestamos.sh` | `.\iniciar-prestamos.bat` |

No es necesario ejecutar los scripts `compilar` previamente. Compose compila desde las fuentes incluso si faltan los JAR, `backend/**/target`, `frontend/dist` y `frontend/node_modules`. Cada cliente espera a que Spring esté sano, y Spring espera a PostgreSQL. Los módulos comparten el servidor y la base del mismo proyecto Compose.

### Crear imágenes sin arrancar servicios

Compose necesita las variables de configuración para leer todo el archivo. En Linux/WSL puede crear `.env` mediante `bash scripts/init-env.sh`. En Windows copie `.env.example` a `.env` si todavía no existe y configure `DB_PASSWORD` y `ADMIN_PASSWORD`. Los iniciadores generan esa configuración automáticamente cuando se utilizan para arrancar.

Con `.env` configurado, los siguientes comandos sirven en ambos sistemas:

```sh
# Todas las imágenes propias: servidor y nueve clientes.
docker compose build

# Solo el servidor y un cliente.
docker compose build server analisis

# Reconstrucción completa de esos dos componentes, sin usar caché de capas.
docker compose build --no-cache server analisis
```

Los iniciadores establecen `BUILDX_NO_DEFAULT_ATTESTATIONS=1` por defecto para las imágenes locales. Así una reconstrucción con caché conserva la identidad de la imagen cuando no cambió el código y Compose puede reutilizar el servidor existente. Los cambios reales en las fuentes o la configuración siguen aplicándose. Puede definir la variable como `0` antes de iniciar si necesita las attestations de procedencia, teniendo en cuenta que pueden provocar una recreación del contenedor.

Si construye imágenes mediante comandos Docker directos y quiere el mismo comportamiento, defina la variable en esa terminal antes de `docker compose build` o `docker compose up --build`:

```bash
# Bash (Linux o WSL)
export BUILDX_NO_DEFAULT_ATTESTATIONS=1
```

```powershell
# PowerShell (Windows)
$env:BUILDX_NO_DEFAULT_ATTESTATIONS = '1'
```

La variable está documentada en [Docker Build](https://docs.docker.com/build/building/variables/#buildx_no_default_attestations). Se utiliza en los iniciadores para cubrir también versiones de Compose que no aplican correctamente `build.provenance: false` al construir con Bake; véase [docker/compose #14111](https://github.com/docker/compose/issues/14111).

PostgreSQL usa una imagen oficial y no tiene código propio que compilar. Las imágenes finales del servidor y los clientes reciben los artefactos generados en las etapas Maven/Angular. El JDK, Maven, Node y los archivos de desarrollo quedan fuera de esas imágenes finales.

La primera construcción descarga imágenes y dependencias. Las posteriores aprovechan la caché; al modificar las fuentes o los archivos de dependencias se recompilan las etapas afectadas. Los iniciadores usan `--build` también en los siguientes arranques.

## Comprobaciones automáticas

El flujo [Verify](../.github/workflows/verify.yml) comprueba los scripts en Linux y Windows, ejecuta las pruebas Maven con PostgreSQL y compila los nueve clientes. La comprobación Docker parte sin artefactos precompilados, arranca Análisis y Préstamos y verifica la salud y la reutilización de PostgreSQL/Spring. Consulte la ejecución correspondiente en GitHub Actions para conocer su resultado; definir una comprobación no equivale a haberla superado.
