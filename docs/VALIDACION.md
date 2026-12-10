# Validación ejecutada de BiblioFrame v2

Fecha: 15 de septiembre de 2026.

| Verificación | Resultado |
|---|---|
| Reactor Maven, Java 21, Spring Boot 3.5.16 | Compilación correcta |
| Ocho aplicaciones Angular 21 | Compilación de producción correcta |
| Regresión HTTP v1 | 23 escenarios correctos |
| HTTP v2 | 33 escenarios correctos |
| JUnit | 6 pruebas, 0 errores, 0 fallos |
| Chromium/Playwright | 16 escenarios correctos, 0 errores JavaScript |
| Vista móvil del OPAC a 390 px | Sin desbordamiento horizontal |

La evidencia detallada se conserva en `resultados-pruebas.json` y las capturas en `capturas/`. Se verificó una carga real mediante Angular y la descarga de sus mismos bytes desde el portal público.

## Qué se probó

La batería v2 comprueba sesiones, rol y colección, lectura frente a edición, versiones optimistas, borradores privados, firma del archivo, rechazo de PDF falso, aprobación por una persona distinta, cambios de acceso, revocación, versiones históricas, embargo, retiro, vínculo RDF y SHACL.

También cubre fondos y partidas, adjudicación por menor precio, saldo comprometido, facturas y abonos, tareas de catalogación generadas por recepción, secuencia de procesamiento, donaciones, fascículos, grupos, calendario, restricciones, constancias, credenciales, bajas transaccionales, reservas solapadas, inventario filtrado, captura temporal, etiquetas, MARC/ISO-2709/MARCXML, protección XXE, importación CSV transaccional, contenido público, sugerencias y permisos de los reportes.

Los seis tests JUnit ejercitan políticas de multas, concurrencia del préstamo, rollback en recepción, vencimiento de lectores, permisos administrativos y SPARQL positivo. Las pruebas de navegador abarcan los ocho módulos y las nuevas altas principales.

## Entorno y límites de la evidencia

Las pruebas locales usaron **PGlite 0.5.8 (PostgreSQL 18.3 en WASM)** expuesto mediante protocolo PostgreSQL al JDBC real. V1 y V2 se ejecutaron secuencialmente. Se utilizó `preferQueryMode=simple`, un pool de una conexión y Flyway desactivado en el arnés local porque ese adaptador no reproduce todas las capacidades de conexiones/locks de un servidor nativo. Ninguna de esas excepciones está habilitada por defecto en la configuración entregada.

No se ejecutaron Docker, PostgreSQL 17 nativo, pg_dump/pg_restore, SMTP real, pruebas de carga, recuperación ante caída o pruebas de todos los navegadores. El test de solicitudes simultáneas verifica el resultado funcional; con una conexión no acredita los bloqueos bajo concurrencia nativa. Las pruebas no certifican equivalencia total con SIABUC 9.

## Reproducir sobre una instalación de pruebas

```bash
# Terminal con las credenciales de la instalación de prueba:
export BF_URL=http://localhost:8080
export ADMIN_USER=admin
read -rs -p 'Contraseña de pruebas: ' ADMIN_PASSWORD
export ADMIN_PASSWORD
python3 scripts/smoke.py
python3 scripts/smoke_v2.py

# JUnit: inicia PostgreSQL con Testcontainers si Docker está disponible:
mvn -B -ntp -f backend/pom.xml verify

# O use un PostgreSQL de prueba externo:
export BF_TEST_DB_URL=jdbc:postgresql://localhost:5432/biblioframe_test
export BF_TEST_DB_USER=biblioframe
export BF_TEST_DB_PASSWORD=CLAVE_DE_PRUEBA
mvn -B -ntp -f backend/pom.xml verify
```

El PostgreSQL externo debe ser una base desechable: las pruebas crean datos. `tests/browser/README.md` explica los escenarios Angular. `.github/workflows/verify.yml` configura compilación y JUnit con PostgreSQL 17 nativo, pero no se ejecutó CI remoto desde esta sesión.
