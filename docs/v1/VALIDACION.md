# Validación de la entrega

Fecha: 15 de septiembre de 2026. El archivo `resultados-pruebas.json` enumera los casos y resultados sin incluir contraseñas, tokens ni datos de conexión de la ejecución.

| Verificación | Resultado |
|---|---|
| Maven / servidor Java 21 | Compilación correcta y JAR ejecutable generado |
| Angular / producción | Siete aplicaciones compiladas correctamente |
| Aceptación HTTP | 23 escenarios aprobados |
| JUnit / Spring y base de datos | 6 pruebas, 0 fallos, 0 errores, 0 omitidas |
| Navegador Chromium | 8 verificaciones aprobadas, sin errores de JavaScript |
| Vista móvil | Revisada a 390 px; sin desbordamiento horizontal |
| Compose / scripts | YAML, dependencias entre 9 servicios y sintaxis Bash verificados |

## Entorno y límites

La verificación local utilizó Java 21.0.8, Node 24.19.0, Angular 21.2.23 y Jena 6.2.0. El motor SQL disponible fue **PGlite 0.5.8 (PostgreSQL 18.3 en WebAssembly)**, accedido desde el JDBC del servidor por un adaptador de protocolo PostgreSQL. Se utilizó `preferQueryMode=simple` y un pool de una conexión por compatibilidad del adaptador.

El esquema SQL se ejecutó directamente en ese motor. **No se verificó de extremo a extremo el arranque Flyway sobre PostgreSQL nativo, ni se construyeron/arrancaron las imágenes Docker en este entorno**, que no tenía Docker disponible. La configuración de entrega mantiene Flyway activo y PostgreSQL 17.11 nativo; PGlite no es parte del producto ni sustituye PostgreSQL en Compose.

Las solicitudes simultáneas aceptaron un único préstamo. Con el pool local de una conexión esto verifica el resultado funcional bajo solicitudes concurrentes; no equivale a un ensayo de bloqueo con varias conexiones PostgreSQL nativas ni a una prueba de carga. El mismo caso JUnit está preparado para ejecutarse con PostgreSQL nativo y un pool normal mediante Testcontainers o el workflow incluido.

No se hizo una auditoría de seguridad externa, una prueba de volumen de gran acervo, una migración desde SIABUC ni una prueba operativa de restauración Docker.

## Aceptación HTTP

Los 23 escenarios prueban autenticación y permisos, desactivación de usuarios, borradores privados, control de versión, códigos únicos, búsqueda combinada, exportaciones RDF, SHACL, reconstrucción de grafos, SELECT con resultados, rechazo de SPARQL externo/escritura, bloqueos de lectores, préstamo exclusivo, renovaciones, reservas, devoluciones, inventario, recepción atómica/parcial, servicios, CSV, bitácora y cierre de sesión.

Ejecute `scripts/smoke.py` únicamente contra una instalación de prueba con política inicial y datos de demostración. Crea datos con identificadores propios y conserva su historial, por lo que no debe ejecutarse sobre la biblioteca real.

## Regresiones JUnit

- Multas con tarifa capturada al prestar, atraso de tres días y condonación.
- Rechazo de lectores con credencial vencida.
- Dos solicitudes simultáneas sobre el mismo ejemplar.
- Reversión completa de una recepción con un código duplicado.
- Permisos de módulos y protección del último administrador.
- Ejecución SPARQL sobre el grafo proyectado.

La última regresión detectó y permitió corregir una incompatibilidad de dependencias: Jena 6.2.0 requiere Commons Lang 3.20.0 para su temporizador de consultas, mientras el BOM de Spring Boot seleccionaba una versión anterior. El POM fija Commons Lang 3.20.0 y Commons Codec 1.22.0 conforme a las dependencias de Jena. Conserve y vuelva a comprobar estos ajustes cuando actualice versiones.

## Pruebas en navegador

Se probaron filtros y fichas OPAC, alta de personal, creación de obra/edición, validación BIBFRAME, apertura/lectura de inventario, préstamo/renovación/devolución, consulta de adquisiciones y registro/resumen de servicios. Las capturas en `capturas/` muestran datos ficticios generados durante la prueba, no un acervo real. Se revisó también la disposición móvil y se amplió el campo de búsqueda a todo el ancho disponible.

## Verificación nativa preparada

```bash
# Con Docker instalado: crea un PostgreSQL efímero para la prueba.
mvn -f backend/pom.xml test
```

Alternativa con PostgreSQL propio, nuevo y exclusivo de pruebas:

```bash
export BF_TEST_DB_URL='jdbc:postgresql://localhost:5432/biblioframe_test'
export BF_TEST_DB_USER='biblioframe_test'
export BF_TEST_DB_PASSWORD='SU_CLAVE_DE_PRUEBAS'
mvn -f backend/pom.xml test
```

La ejecución de CI configurada en `.github/workflows/verify.yml` utiliza PostgreSQL nativo. Está preparada en el código; no se afirma que se haya ejecutado remotamente.
