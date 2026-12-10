# Operación y despliegue

## Instalación inicial

Se recomienda iniciar con la configuración Docker y datos ficticios para revisar los flujos. La primera construcción necesita Internet para obtener las imágenes y dependencias. El servidor puede operar después sin consultar servicios bibliográficos externos.

La contraseña inicial de `admin` se usa sólo si aún no existen cuentas en PostgreSQL. Cambiar `ADMIN_PASSWORD` en `.env` después del primer arranque **no restablece** una cuenta existente: utilice Administración o el formulario de cambio de contraseña.

Las imágenes persisten PostgreSQL en `postgres_data` y el grafo en `rdf_data`. `docker compose down` conserva los volúmenes. No use `down -v` sobre datos que quiera conservar.

## Diagnóstico

```bash
docker compose ps
docker compose logs --tail=100 server
docker compose logs --tail=100 postgres
curl http://localhost:8080/actuator/health
```

Si falla el acceso desde Angular, confirme que el servidor está saludable y que el proxy apunta al puerto 8080. Cada aplicación tiene su propia sesión en su origen/puerto; no se comparte automáticamente la autenticación entre los siete clientes.

Si cambió código:

```bash
docker compose up -d --build server
docker compose up -d --build analisis
```

Un `409` al guardar una ficha exige recargar su versión antes de volver a editar. Un `409` al prestar puede significar falta de disponibilidad, credencial vencida, bloqueo, reserva anterior o límite; el mensaje explica la causa de negocio.

## Configuración principal

| Variable | Uso |
|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Conexión JDBC del servidor |
| `ADMIN_USER`, `ADMIN_PASSWORD` | Cuenta inicial cuando la tabla está vacía |
| `DEMO_DATA` | Carga ficticia sólo cuando no hay obras |
| `BASE_URI` | Identidad RDF estable; configure antes de cargar datos reales |
| `RDF_DIRECTORY` | Directorio TDB2 de uso exclusivo de la JVM |
| `APP_TIMEZONE` / `TZ` | Zona horaria operativa del despliegue |
| `SERVER_PORT` | Puerto del proceso Spring, 8080 por defecto |

La política de préstamos se configura desde el administrador y se guarda en PostgreSQL. Las fechas de negocio deben usar la misma zona en Java y PostgreSQL. El Compose suministrado configura ambos a partir de `APP_TIMEZONE`.

## Respaldos

```bash
bash scripts/backup.sh
```

Se crea `backups/biblioframe-YYYYMMDDTHHMMSSZ.dump` con `pg_dump -Fc`, sin propietario ni privilegios del clúster origen. Incluye catálogo, usuarios, roles, lectores, historial y cola RDF. Use un destino protegido: los respaldos contienen información personal.

PostgreSQL es la fuente de verdad, por lo que no es necesario copiar el directorio TDB2 mientras está en uso. El grafo se reconstruye desde el respaldo SQL.

Para un respaldo diario a las 02:00 mediante cron del servidor (ajuste la ruta):

```cron
0 2 * * * cd /ruta/biblioframe && /bin/bash scripts/backup.sh >> /ruta/biblioframe/backups/backup.log 2>&1
```

Cree previamente la carpeta `backups`. Copie periódicamente los dumps fuera del equipo y pruebe restauraciones. La retención y la copia fuera del servidor son responsabilidad de la operación; no están automatizadas en este prototipo.

## Restauración sin sobrescribir datos

La restauración se realiza en una instalación nueva, base vacía y directorio RDF nuevo. Si utiliza el mismo host, use otro nombre de proyecto Compose, revise que los puertos no colisionen y detenga la instalación anterior durante el cambio.

1. Copie el código, configure `.env` y use el mismo `BASE_URI` que el respaldo.
2. Inicie únicamente PostgreSQL con `docker compose up -d --wait postgres`.
3. Ejecute `bash scripts/restore.sh /ruta/absoluta/respaldo.dump`.
4. Ejecute `docker compose up -d --build`.
5. Verifique acceso, indicadores, fichas y que `RDF pendiente` vuelva a cero.

El script se niega a restaurar si encuentra tablas en el esquema público. Invalida todos los tokens restaurados y encola todas las obras para reconstruir el grafo. Las claves de las cuentas restauradas son las del respaldo.

## Usuarios y seguridad

- Contraseñas BCrypt con coste 12. No se devuelve ni exporta el hash por la API.
- Tokens aleatorios de 256 bits, guardados en PostgreSQL sólo como SHA-256, con vigencia de ocho horas.
- Los permisos y la activación se consultan en cada solicitud. Cambiar una cuenta revoca sus tokens. El último administrador activo no puede quedar desactivado o sin su rol.
- El navegador guarda el token en `sessionStorage`, distinto por origen y pestaña. No se utilizan cookies de sesión; el servidor no ofrece autenticación HTTP Basic.
- La API controla los permisos con Spring Security. Ocultar botones no es el mecanismo de autorización.
- La limitación de login reside en memoria de una instancia. Para una instalación pública, use un proxy con límites por IP y controles de acceso adecuados.
- Bitácora de cambios operativos: actor, acción, identificador y fecha; no registra contraseñas ni tokens.

## Acceso por red

El Compose publica los puertos sólo en `127.0.0.1`, útil para evaluación local. Para una instalación de red, configure nombres estables, reverse proxy HTTPS y los enlaces entre módulos según la topología deseada. No exponga PostgreSQL ni el directorio TDB2 a navegadores. Configure `BASE_URI` antes de iniciar el catálogo definitivo.

Antes de usar datos institucionales reales, complete la revisión del perfil bibliográfico, permisos por biblioteca si son necesarios, protección de datos, restauración y pruebas de carga. No se ha realizado una auditoría externa ni un ensayo de alta disponibilidad en esta entrega.
