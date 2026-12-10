# Validación de BiblioFrame 2.1.0

Fecha de las pruebas de la entrega original: 9 de diciembre de 2026.

| Área | Comprobación |
|---|---|
| Servidor y base de datos | Maven compiló los módulos y generó el JAR ejecutable con Java 21. Las seis pruebas de integración JUnit pasaron sobre PostgreSQL 17.11 nativo. |
| Flujos de gestión | Pasaron los 23 escenarios de `scripts/smoke.py` y los 33 de `scripts/smoke_v2.py` contra el servidor ejecutable. |
| Compatibilidad MARC | `scripts/smoke_marc.py` importó MARCXML con indicadores, 001 local y subcampos repetidos, actualizó el registro y comprobó una edición obsoleta. La exportación y reimportación en MARCXML e ISO 2709 conservaron campos, indicadores y orden. Seis entradas inválidas recibieron HTTP 400 sin modificar el registro. |
| Identidad BIBFRAME | Una obra con dos instancias y un ejemplar conservó los títulos diferenciados, menciones de responsabilidad y vínculos RDF. La exportación por instancia devolvió los datos elegidos. El grafo pasó el perfil SHACL. |
| Actualización | Se importó una ficha en el servidor 2.0 original, se detuvo el proceso y se abrió la misma base con el JAR 2.1. Flyway aplicó V3. Se verificaron el identificador, los indicadores, el campo local y la escritura desde un cliente anterior que omitía la nueva propiedad. |
| Interfaces | Los nueve clientes Angular compilaron en producción. Chromium abrió los nueve módulos. En Análisis se probaron el editor, los cambios de etiqueta, subcampos repetidos y reordenados, guardado, vista etiquetada, descarga MARCXML y lectura del grafo. El OPAC resolvió el enlace permanente anónimo de una obra publicada. |
| Configuración Compose | El CLI Docker Compose 2.39.4 validó el archivo y los nueve grafos individuales de dependencia. Cada cliente resolvió solamente el cliente elegido, Spring y PostgreSQL. |
| Lanzadores | Pruebas de invocación con Bash y PowerShell comprobaron el modo completo, los nueve módulos, el manejo de argumentos y fallos, y la conservación de las credenciales entre arranques. Se inspeccionaron los delegadores BAT. |

En la entrega original, la ejecución de los servicios se verificó directamente con Java, PostgreSQL y los clientes compilados. Aquel entorno carecía de motor Docker y de Windows nativo; no se ejecutó entonces el primer arranque Docker ni la reutilización de contenedores. Estas pruebas emplearon registros ficticios.

## Verificación de los compiladores y de Docker desde fuentes

El flujo [Verify](../.github/workflows/verify.yml) incorpora comprobaciones adicionales para la entrega desde Git:

- Linux: compilación del servidor con `compilar.sh`, pruebas de integración Maven con PostgreSQL y compilación de los nueve clientes desde las fuentes.
- Windows: compilación del servidor y de Análisis mediante `compilar.bat`, invocado desde otra carpeta y con espacios en la ruta del proyecto.
- Docker en Linux: construcción sin JAR ni clientes precompilados, arranque de Análisis y Préstamos, consulta HTTP directa y mediante nginx, y comprobación de que ambos clientes comparten los mismos contenedores PostgreSQL/Spring.

Los resultados de cada revisión están en [GitHub Actions](https://github.com/rodolfo99/bibliocatalogador/actions/workflows/verify.yml). La existencia de los jobs no acredita por sí sola una ejecución exitosa. La comprobación Docker se ejecuta en Linux; no sustituye una prueba de Docker Desktop en Windows. La restauración completa y el envío SMTP conservan el alcance descrito en [Operación](OPERACION.md).

## Repetir la aceptación HTTP

Use una base de pruebas. Los scripts crean registros. Defina `BF_URL` con la dirección del servidor (por defecto `http://localhost:8080`), `ADMIN_USER` y `ADMIN_PASSWORD`. Ejecute:

```bash
python3 scripts/smoke.py
python3 scripts/smoke_v2.py
python3 scripts/smoke_marc.py
```

Para comprobar la salud y la reutilización de servicios en una instalación Docker, inicie Análisis y anote los identificadores de `docker compose ps -q postgres server`. Inicie Préstamos sin modificar imágenes ni configuración y compare los identificadores. `docker compose ps` muestra el estado de los dos clientes y sus dependencias.
