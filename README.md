# BiblioFrame 2.1.0

Catálogo bibliotecario centrado en BIBFRAME 2.0. Análisis mantiene obras, instancias, ejemplares y autoridades con identificadores propios. El editor MARC 21 permite intercambiar fichas con otros catálogos. La distribución incluye el servidor Spring Boot, los nueve clientes Angular compilados y su código fuente.

## Iniciar con Docker Compose

Descomprima el paquete. Abra una terminal en la carpeta que contiene `compose.yaml`. En Linux use Docker Engine con el complemento Compose v2. En Windows use Docker Desktop en modo de contenedores Linux. Los lanzadores utilizan la opción `docker compose up --wait`.

| Inicio | Linux o WSL | Windows (PowerShell) |
|---|---|---|
| Sistema completo | `bash iniciar.sh` | `.\iniciar.bat` |
| Solo Análisis | `bash iniciar-analisis.sh` | `.\iniciar-analisis.bat` |
| Otro módulo, por ejemplo Préstamos | `bash iniciar.sh prestamos` | `.\iniciar.bat prestamos` |

Cada módulo tiene también sus archivos `iniciar-NOMBRE.sh` e `iniciar-NOMBRE.bat`. Al arrancar un módulo, Compose comprueba PostgreSQL con `pg_isready` y Spring con `/actuator/health`. Arranca las dependencias que falten y espera a que estén sanas antes de abrir el servicio solicitado. Un segundo módulo comparte la misma base y el mismo servidor. Un cambio de imagen o configuración puede requerir que Compose recree un contenedor.

El primer inicio crea `.env`. El usuario inicial es `admin` y la contraseña corresponde al valor de `ADMIN_PASSWORD` en ese archivo. Los siguientes arranques conservan la configuración. Las imágenes de entrega usan los archivos compilados del ZIP. La primera construcción necesita conexión para las imágenes base y los paquetes de sistema.

**Actualización desde 2.0.** Copie el `.env` de su instalación a la carpeta nueva **antes de iniciar**. Use el mismo proyecto Compose y sus volúmenes. Conserve un respaldo de PostgreSQL y de los archivos del repositorio. Flyway aplica V3 al arrancar Spring. El instalador original usa el nombre de proyecto `biblioframe`.

| Nombre del lanzador | Módulo | Dirección local |
|---|---|---|
| `analisis` | Análisis y catalogación BIBFRAME | http://localhost:4201 |
| `inventario` | Inventario | http://localhost:4202 |
| `prestamos` | Préstamos | http://localhost:4203 |
| `consultas` | Consulta | http://localhost:4204 |
| `administracion` | Administración del servidor | http://localhost:4205 |
| `adquisiciones` | Adquisiciones | http://localhost:4206 |
| `servicios` | Servicios bibliotecarios | http://localhost:4207 |
| `repositorio` | Repositorio digital | http://localhost:4208 |
| `opac` | OPAC público | http://localhost:4209 |

Los puertos del paquete se enlazan a localhost. El OPAC acepta consultas anónimas y ofrece enlaces permanentes a las obras publicadas. El administrador puede asignar los roles del personal desde Administración.

## Abrir y editar una ficha

1. Entre en **Análisis → Obras y ediciones**. Elija **Nueva obra** o **Abrir ficha BIBFRAME**.
2. Guarde la obra, capture las instancias y sus datos de publicación. Para ver los recursos enlazados, abra **Grafo BIBFRAME de la obra → Ver RDF**. Puede descargar Turtle, RDF/XML o JSON-LD y ejecutar la validación SHACL.
3. Para intercambiar una instancia concreta, elija **Exportar edición MARCXML** en su renglón.
4. Para trabajar con las etiquetas del registro asociado, pulse **Abrir editor MARC** desde la ficha guardada o **Editar MARC** desde la lista de obras. Guarde con el botón o con Ctrl+S. La vista etiquetada permite revisar el orden antes de exportar ISO 2709 o MARCXML.
5. La importación por lotes está en **Análisis → Procesos y herramientas → Importar MARC21 / ISO-2709 / MARCXML**. Las obras ingresan como borradores.

El mapeo de campos, el tratamiento de varias instancias y las reglas de actualización están en [Perfil de intercambio de la versión 2.1](docs/INTERCAMBIO-2.1.md).

## Estado y operación de Compose

```sh
docker compose ps
docker compose logs --tail 100 postgres server
docker compose stop analisis
docker compose stop
```

El primer comando muestra los servicios y su salud. El segundo muestra los mensajes de la base y Spring. Los dos últimos detienen un cliente o toda la instalación, respectivamente. Los datos residen en los volúmenes del proyecto.

## Primer depósito

1. Entre en Administración y cree las cuentas del personal, asignando Repositorio y, cuando corresponda, Revisión del repositorio.
2. Abra Repositorio → Colecciones y permisos. Cree una colección y asigne a cada usuario Lectura, Depósito o Revisión.
3. El depositante crea el registro, indica título, autor, resumen, derechos y acceso; opcionalmente lo vincula a una obra BIBFRAME.
4. Carga un archivo y lo envía a revisión. Un revisor autorizado publica o solicita cambios. El depositante no aprueba su propio trabajo; el administrador puede hacerlo.
5. La publicación aparece en Consultas → Repositorio digital. Spring vuelve a validar el acceso en cada descarga. Las versiones anteriores permanecen protegidas.

## Procesos ampliados

Cada cliente conserva sus operaciones principales y agrega **Procesos y herramientas**. Allí se encuentran los presupuestos, cotizaciones, revistas, asignaciones de catalogación, movimientos por lote, grupos de préstamo, calendarios, constancias, reservas de recursos y catálogos institucionales. **Reportes** permite consultar, filtrar, seleccionar columnas, guardar vistas y exportar CSV/HTML para impresión.

## Ejecutar sin Docker

Requiere PostgreSQL 17, Java 21 y una configuración `.env`. Cree una base vacía y su usuario. Copie `.env.example` a `.env`, configure las credenciales y ejecute:

```bash
bash scripts/run-server.sh
```

Utiliza el JAR incluido en `releases/` si no hay un JAR en `backend/server/target/`. Flyway aplica las migraciones pendientes automáticamente. El servidor necesita permiso de escritura en sus directorios de datos. Para los respaldos administrados necesita también `pg_dump` 17 en PATH.

Para los clientes en desarrollo, instale Node 24 o una versión compatible con Angular 21:

```bash
cd frontend
npm ci
npm run start:administracion
# En otra terminal:
npm run start:repositorio
```

El proxy Angular comunica `/api` con `localhost:8080`. Los directorios `frontend/dist/<módulo>/browser` contienen las versiones de producción; sirva esos directorios mediante un servidor HTTP con el mismo proxy `/api`. No abra `index.html` con `file://`.

## Compilar

```bash
mvn -B -ntp -f backend/pom.xml package -DskipTests
npm ci --prefix frontend
npm run build --prefix frontend
# Un solo cliente:
cd frontend
npx ng build repositorio
```

Los módulos Java son independientes en código y dependencias; se ensamblan en un solo proceso Spring. No son microservicios con despliegue separado. Las aplicaciones Angular sí tienen compilación y despliegue independientes.

## Documentación

- [Cobertura de los módulos frente a SIABUC 9](docs/COBERTURA-SIABUC9.md)
- [Perfil BIBFRAME y correspondencias MARC](docs/INTERCAMBIO-2.1.md)
- [Operación y respaldos](docs/OPERACION-V2.md)
- [Pruebas de la versión 2.1](docs/VALIDACION-2.1.md)

El código propio usa la licencia MIT. Las dependencias tienen sus respectivas licencias en `NOTICE.md`.
