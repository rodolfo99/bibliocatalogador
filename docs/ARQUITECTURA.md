# Arquitectura v2

## Servidor y clientes

Un servidor Spring Boot 3.5.16 sobre Java 21 ensambla doce módulos Maven: `core`, `identity`, `catalog`, `inventory`, `circulation`, `acquisitions`, `services`, `discovery`, `administration`, `rdf`, `repository` y `server`. Con el proyecto padre, el reactor compila trece proyectos. Los módulos de negocio dependen de contratos del núcleo; no importan implementaciones de otros módulos de negocio.

Los ocho proyectos Angular 21 se compilan individualmente. La composición se comparte en `shared/`; cada proyecto define su entrada y carga su panel. `operations-config.ts` describe formularios de herramientas adicionales; `operations.ts` los renderiza. Es configuración de interfaz: las reglas y la autorización residen en controladores y servicios Java.

```mermaid
flowchart TD
  A["Clientes Angular independientes"] --> B["Spring Security y API"]
  B --> C["Módulos de biblioteca"]
  B --> D["Repositorio"]
  C --> E["PostgreSQL"]
  D --> E
  D --> F["Archivos inmutables"]
  E --> G["Cola RDF persistente"]
  G --> H["Jena TDB2"]
```

## Almacenamiento

| Almacén | Responsabilidad | Motivo |
|---|---|---|
| PostgreSQL 17 | Identidades, catálogo, circulación, presupuestos, procesos y metadatos digitales | Transacciones, restricciones, bloqueo de filas y búsqueda textual |
| Apache Jena TDB2 | Proyección RDF BIBFRAME y SPARQL | Modelo de grafos y consultas semánticas |
| Volumen de archivos | Contenido digital y versiones | Evita cargar archivos de hasta 50 MiB como campos de la base; los respaldos incluyen ambas partes |

PostgreSQL es la fuente de verdad. `rdf_outbox` conserva los trabajos pendientes; el proyector reemplaza el grafo de cada obra de forma idempotente. RDF se puede reconstruir. Un solo proceso JVM debe abrir el directorio TDB2. No comparta ese directorio entre réplicas.

Cada archivo tiene UUID, tamaño, huella SHA-256 y nombre de objeto generado por el servidor. El nombre proporcionado por el usuario no se usa como ruta. El volumen no se publica con Nginx. Un rollback elimina el objeto recién escrito mediante sincronización transaccional; una caída abrupta puede dejar un objeto sin referencia, pero no habilita su descarga.

## Identidad y autorización

La sesión utiliza un token aleatorio opaco. PostgreSQL conserva solamente su hash; dura ocho horas. Las contraseñas usan BCrypt y las consultas recuperan los permisos vigentes. Al cambiar una cuenta se revocan sus sesiones. No existe autenticación por cookies ni usuarios predeterminados con una contraseña compartida.

Los roles habilitan módulos. En el repositorio se exige también pertenencia a la colección. `READ` permite leer; `DEPOSIT` permite leer y crear/editar depósitos propios; `REVIEW` habilita revisión para quien además tiene el rol `REPOSITORY_REVIEW`. El administrador puede realizar todas las operaciones. Los revisores ordinarios no pueden aprobar su propio depósito.

La autorización de una descarga se evalúa con la versión publicada, estado del depósito, acceso y fecha de embargo. Las versiones históricas siempre requieren acceso interno. El retiro o la reapertura retira el depósito del portal público.

## Transacciones

- Circulación bloquea lector, obra, ejemplar y préstamo; el índice parcial refuerza un solo préstamo abierto por ejemplar.
- La adjudicación bloquea la partida y la solicitud; contabiliza compromisos previos y evita adjudicar dos veces.
- Facturas y abonos bloquean sus registros y validan importes contra el pedido o saldo.
- Las reservas de recursos se coordinan por la fila del recurso y comparan intervalos.
- Las operaciones de inventario por lote se revierten completas ante un error.

Estas reglas se verificaron funcionalmente. La carga, el aislamiento y los bloqueos bajo PostgreSQL nativo deben probarse en el despliegue objetivo; PGlite con una conexión JDBC no es una prueba de estrés concurrente.
