# Arquitectura

## Servidor modular

Un único proceso Spring Boot ensambla 11 módulos Maven. Se conservan las transacciones entre módulos para que, por ejemplo, prestar un ejemplar y crear su préstamo sean una sola operación atómica. Esto reduce las condiciones de inconsistencia de una primera implementación.

| Módulo | Dependencia Java de negocio | Responsabilidad |
|---|---|---|
| `core` | Ninguna | Contratos `Catalog` / `Inventory`, `Copy`, acceso SQL, errores y auditoría |
| `identity` | `core` | Tokens y seguridad |
| `catalog` | `core` | Implementa el puerto `Catalog` |
| `inventory` | `core` | Implementa `Inventory`, utiliza `Catalog` |
| `circulation` | `core` | Utiliza ambos puertos para bloquear/prestar/devolver |
| `acquisitions` | `core` | Usa el puerto `Inventory` para incorporar material |
| `services` | `core` | Registra atención y uso |
| `discovery` | `core` | Modelo de lectura del catálogo |
| `administration` | `core` | Cuentas, parámetros e informes |
| `rdf` | `core` | Proyección semántica y exportaciones |
| `server` | Todos | Composición, bootstrap y migraciones |

Los modelos de lectura de descubrimiento, administración y RDF usan consultas SQL sobre varias tablas. Por tanto, hay independencia de paquetes y compilación, pero **no aislamiento de esquemas ni despliegue independiente de servicios backend**. Una evolución a microservicios requiere sustituir los contratos por APIs/eventos, separar datos y resolver consistencia distribuida; no basta con ejecutar otro JAR.

Puede compilar una pieza con sus dependencias:

```bash
mvn -f backend/pom.xml -pl inventory -am package -DskipTests
mvn -f backend/pom.xml -pl circulation -am package -DskipTests
```

## Dos almacenes con responsabilidades distintas

**PostgreSQL es la fuente de verdad.** Conserva los agregados BIBFRAME estructurados, lectores, cuentas, permisos, ejemplares, préstamos, reservas, recepciones y auditoría. Sus restricciones únicas y transacciones protegen las operaciones concurrentes. La búsqueda usa un índice GIN de `tsvector` con ponderación de título/colaboradores, materias y resumen.

**Jena TDB2 es una proyección RDF persistente.** Tiene un grafo nombrado por obra que incluye sus ediciones, ejemplares y autoridades. Puede reconstruirse íntegramente desde PostgreSQL. No almacena cuentas, tokens ni información personal de lectores. TDB2 permite trabajar con RDF y SPARQL sin introducir un motor de grafos de propiedades que requeriría otra traducción de BIBFRAME.

No se añadió Solr: PostgreSQL cubre la búsqueda de esta versión y reduce los componentes a administrar. Para acervos grandes, facetas o relevancia avanzada puede agregarse un índice especializado como otra proyección.

## Consistencia PostgreSQL–RDF

1. Una operación modifica PostgreSQL dentro de una transacción y agrega/actualiza la obra en `rdf_outbox`.
2. Un trabajador toma una fila con `FOR UPDATE SKIP LOCKED`.
3. Construye el grafo desde los datos actuales, reemplaza el grafo de esa obra en una transacción TDB2 y elimina la fila de la cola.
4. Si ocurre un error, la transacción SQL revierte y la obra sigue pendiente.
5. Si el grafo llegó a confirmarse y falló la confirmación SQL, se repetirá el mismo reemplazo. La operación es idempotente.

No hay transacción distribuida entre ambos motores. SPARQL ve consistencia eventual. La exportación de una ficha reconstruye su RDF desde PostgreSQL para no depender del retraso de la cola. La disponibilidad del OPAC se consulta directamente en PostgreSQL.

La cola agrupa cambios por obra y el trabajador procesa hasta 50 obras cada dos segundos. Administración muestra el número de pendientes y el último tipo de error; los detalles de diagnóstico se consultan en el log del servidor.

**Una sola JVM accede al directorio TDB2.** No escale `server` a varias réplicas apuntando al mismo volumen. Para alta disponibilidad deberá separar el almacén RDF/proyector, por ejemplo mediante Fuseki, y definir un único escritor.

## Transacciones de circulación

El orden de bloqueo es lector → obra → ejemplar → préstamo. Bloquear al lector serializa el cálculo de su cupo; bloquear la obra ordena la atención de reservas; bloquear el ejemplar impide prestarlo dos veces. Además, un índice único parcial impide dos préstamos abiertos para un mismo ejemplar, aun si se intentara otro camino SQL.

Obras, ediciones, autoridades, lectores y ejemplares tienen versión para las ediciones expuestas a cambios concurrentes. Las actualizaciones condicionadas por `version` responden 409 cuando el cliente intenta guardar una versión obsoleta.

## Clientes Angular

Cada aplicación tiene `main.ts`, `index.html`, configuración de compilación y salida propia. Se comparte el diseño, la gestión de sesión y el cliente HTTP. Cada entrada carga exclusivamente su interfaz de negocio mediante una ruta Angular diferida.

El proxy en Angular CLI y Nginx permite usar `/api` en el mismo origen del cliente. No hay direcciones del servidor repetidas en los componentes. Los enlaces entre módulos usan los puertos 4201–4207 de la instalación local; si publica subdominios, ajuste el método `link` en `shared/shell.ts` a la topología real.
