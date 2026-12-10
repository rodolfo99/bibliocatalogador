# Operación y actualización v2

## Actualizar una instalación v1

1. Conserve un respaldo de PostgreSQL y detenga el servidor v1.
2. Sustituya el código por v2 conservando `.env` y los volúmenes PostgreSQL/RDF. El nombre Compose continúa siendo `biblioframe`; si cambió el nombre del proyecto, use el mismo `-p` al actualizar.
3. Revise `compose.yaml` y las nuevas variables de `.env.example`. Se agregan `repository_data` y `backup_data`.
4. Ejecute `docker compose up -d --build`. Flyway reconoce V1 y aplica V2; V1 se entrega sin modificaciones.
5. Compruebe inicio, bibliotecas, usuarios y roles. Cree colecciones y asigne permisos del repositorio desde Angular.

No ejecute `docker compose down -v` para actualizar: ese comando elimina los volúmenes. No hay migración automática reversible de V2 a V1; para retroceder debe restaurar el respaldo anterior.

## Datos y configuración

| Variable / volumen | Contenido |
|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Conexión PostgreSQL |
| `ADMIN_USER`, `ADMIN_PASSWORD` | Alta inicial del administrador; no reemplaza contraseñas existentes |
| `BASE_URI` | Base canónica RDF; configure el dominio definitivo antes de generar enlaces públicos |
| `APP_TIMEZONE`, `TZ` | Zona horaria de aplicación y PostgreSQL |
| `RDF_DIRECTORY` / `rdf_data` | Proyección reconstruible |
| `REPOSITORY_DIRECTORY` / `repository_data` | Objetos digitales originales; imprescindible respaldar |
| `BACKUP_DIRECTORY` / `backup_data` | Archivos ZIP de respaldo |
| `BACKUP_CRON` | Cron Spring de seis campos; `-` desactivado |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_FROM` | Correo saliente mediante STARTTLS |

Las contraseñas de ejemplo no sirven como credenciales. No incluya `.env` en un repositorio público. El administrador inicial se crea una sola vez.

## Respaldos

Desde Administración → Procesos y herramientas → Respaldos solicite una copia y actualice la lista. Un job Java ejecuta `pg_dump` sin shell, crea un ZIP con `database.dump` y `repository/`, y habilita la descarga al terminar. Los archivos digitales son inmutables: el respaldo de PostgreSQL se toma antes de copiar los objetos. RDF se reconstruye tras restaurar.

La imagen del servidor incluye cliente PostgreSQL 17. En ejecución directa Java, instale `pg_dump` 17 en PATH. Un fallo se muestra como FAILED; no se presenta un archivo parcial como respaldo terminado. La v2 no incorpora retención ni eliminación automática de respaldos.

Para programación diaria a las 03:00, configure en `.env`:

```dotenv
BACKUP_CRON="0 0 3 * * *"
```

Recree el servicio para cargar cambios de entorno. Un job que quede RUNNING tras una caída debe inspeccionarse antes de marcarlo FAILED desde mantenimiento; la v2 no lo reanuda automáticamente.

Los scripts heredados `backup.sh` y `restore.sh` trabajan **solo con PostgreSQL**. Una copia SQL sin `repository_data` es insuficiente para recuperar publicaciones digitales. Use el respaldo completo del administrador o copie ambos almacenes de forma coordinada.

## Restauración de un ZIP completo

La restauración se realiza fuera de la interfaz web y sobre una instalación nueva, con base vacía:

1. Detenga Spring y extraiga un respaldo propio en una carpeta temporal. Verifique que contiene `database.dump` y `repository/`.
2. Restaure `database.dump` con `scripts/restore.sh`; el script comprueba que la base esté vacía, invalida sesiones restauradas y encola la reconstrucción RDF.
3. Con Spring todavía detenido, restaure el contenido de `repository/` en el volumen `repository_data`, conservando los nombres UUID `.blob`. El usuario del servidor (UID 10001 en Docker) debe poder leerlo y escribir en el directorio.
4. Compruebe integridad exportando `storage_key,sha256,byte_size` de `repository_file` y ejecutando `scripts/check-repository.py` contra la carpeta restaurada.
5. Arranque Spring y los clientes. Verifique una descarga restringida, una pública y el estado de la cola RDF.

No se ejecutó aquí una restauración con Docker ni `pg_dump`. Debe comprobarse en el entorno objetivo antes de usar los respaldos como único mecanismo de recuperación.

## Correo

Las alertas se preparan desde Préstamos. Sin host y remitente SMTP permanecen en cola; no se realiza envío. Con configuración, el worker procesa la cola mediante STARTTLS y registra SENT o FAILED. No hay reintento automático de FAILED; el administrador debe corregir la causa antes de reencolar mediante mantenimiento. El correo tiene semántica de entrega al menos una vez: una caída después del envío y antes de confirmar puede causar un duplicado.

## Límites relevantes

- Archivos: 50 MiB por versión; PDF, TXT, PNG, JPEG, MP3, MP4 y EPUB. Se validan extensión y cabeceras de PDF/PNG/JPEG. No hay análisis antivirus ni validación completa del contenedor multimedia.
- Fotografía: 1 MiB PNG/JPEG. Lote MARC: 5 MiB y 500 registros; lectores CSV: 5 MiB y 10 000 filas.
- Las listas auxiliares tienen límites de 500/1000 filas según el endpoint; no son interfaces de carga masiva ilimitada. Los listados centrales y depósitos tienen paginación.
- Reportes operativos: 10 000 filas; exportaciones administrativas heredadas: 100 000. Se neutralizan prefijos de fórmulas CSV y se escapa contenido HTML.
- Sin alta disponibilidad, replicación de objetos, antivirus, OCR o retención automática. Para archivos grandes/escala distribuida debe sustituirse el volumen por almacenamiento de objetos y separar el servicio RDF.
- Préstamo en sala utiliza fecha de devolución del mismo día; no una política de sanción por hora. El interbibliotecario conserva una contraparte en texto, sin protocolo entre instituciones.
- Los documentos HTML pueden imprimirse o guardarse como PDF desde el navegador; no hay un diseñador Office ni un generador PDF servidor.
- Los puertos Compose están enlazados a `127.0.0.1`. Para acceso institucional publique mediante HTTPS/reverse proxy y adapte los enlaces de módulos en `shared/shell.ts` a los dominios asignados.
