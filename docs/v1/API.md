# API HTTP

Base local: `http://localhost:8080/api`. JSON UTF-8, UUID como identificadores, fechas ISO `YYYY-MM-DD`. Las respuestas de lista paginada tienen `items`, `total`, `page` (desde cero) y `size` (1–100).

## Sesión

```bash
curl -s http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"SU_CONTRASEÑA_GENERADA"}'
```

La respuesta incluye `token` y `user`. En solicitudes posteriores:

```bash
curl http://localhost:8080/api/admin/dashboard \
  -H 'Authorization: Bearer SU_TOKEN'
```

| Método / ruta | Función | Rol |
|---|---|---|
| POST `/auth/login` | Autenticar | Público |
| GET `/auth/me` | Perfil de sesión | Personal |
| POST `/auth/logout` | Invalidar token | Personal |
| POST `/auth/password` | Cambiar contraseña y revocar sesiones | Personal |
| GET/POST `/catalog/works` | Listar/crear obras | ANALYSIS |
| GET/PUT `/catalog/works/{id}` | Ficha/actualización con versión | ANALYSIS |
| POST `/catalog/instances` | Crear edición | ANALYSIS |
| PUT `/catalog/instances/{id}` | Editar edición | ANALYSIS |
| GET/POST `/catalog/authorities` | Listar/crear autoridades | ANALYSIS |
| PUT `/catalog/authorities/{id}` | Actualizar autoridad | ANALYSIS |
| GET `/catalog/works/{id}/rdf` | Exportar; `format=turtle,rdfxml,jsonld` | ANALYSIS |
| GET `/catalog/works/{id}/validate` | Validar perfil SHACL | ANALYSIS |
| GET/POST `/inventory/items` | Listar/crear ejemplares | INVENTORY |
| PUT `/inventory/items/{id}` | Estado, biblioteca y signatura | INVENTORY |
| GET/POST `/inventory/stocktakes` | Listar/abrir inventarios | INVENTORY |
| GET `/inventory/stocktakes/{id}` | Resumen | INVENTORY |
| GET `/inventory/stocktakes/{id}/entries` | Resultados paginados | INVENTORY |
| POST `/inventory/stocktakes/{id}/scan` | Leer código | INVENTORY |
| POST `/inventory/stocktakes/{id}/close` | Cerrar inventario | INVENTORY |
| GET/POST `/circulation/patrons` | Listar/crear lectores | LOANS |
| PUT `/circulation/patrons/{id}` | Editar lector | LOANS |
| GET/POST `/circulation/loans` | Listar/prestar | LOANS |
| POST `/circulation/loans/{id}/return` | Devolver | LOANS |
| POST `/circulation/loans/{id}/renew` | Renovar | LOANS |
| POST `/circulation/loans/{id}/fine` | Registrar pago/condonación | LOANS |
| GET/POST `/circulation/reservations` | Lista de espera/nueva reserva | LOANS |
| POST `/circulation/reservations/{id}/cancel` | Cancelar reserva | LOANS |
| GET/POST `/acquisitions/orders` | Listar/crear pedidos | ACQUISITIONS |
| POST `/acquisitions/orders/{id}/receive` | Recibir y crear ejemplares | ACQUISITIONS |
| POST `/acquisitions/orders/{id}/cancel` | Cancelar pedido sin recepción | ACQUISITIONS |
| GET/POST `/services/entries` | Listar/registrar servicios | SERVICES |
| GET `/services/summary?from=...&to=...` | Totales por intervalo | SERVICES |
| GET `/public/catalog` | Buscar obras publicadas | Público |
| GET `/public/catalog/{id}` | Ficha pública y existencias | Público |
| GET `/public/resources/{kind}/{id}` | RDF de recurso publicado | Público |
| GET `/reference/libraries` | Bibliotecas | Personal |
| GET `/reference/instances?q=...` | Selección de edición | Personal |
| GET/POST `/admin/users` | Listar/crear personal | ADMIN |
| PUT `/admin/users/{id}` | Editar personal y revocar sesiones | ADMIN |
| POST `/admin/libraries` | Crear biblioteca | ADMIN |
| GET/PUT `/admin/policy` | Consultar/editar política global | ADMIN |
| GET `/admin/dashboard` | Indicadores y estado | ADMIN |
| GET `/admin/audit` | Bitácora paginada | ADMIN |
| GET `/admin/reports/{name}` | CSV | ADMIN |
| POST `/admin/rdf/rebuild` | Encolar todo el catálogo | ADMIN |
| GET `/rdf/status` | Cola y último tipo de error | ADMIN |
| POST `/rdf/select` | SPARQL SELECT local | ANALYSIS |

`ADMIN` está autorizado en todos los endpoints de módulos. El rol QUERY permite identificar las cuentas dedicadas a consultas; el OPAC de esta versión es público.

## Cuerpos de solicitudes habituales

Una obra nueva:

```json
{
  "title": "Introducción a las bibliotecas digitales",
  "subtitle": "Principios y prácticas",
  "language": "spa",
  "summary": "Descripción de la obra.",
  "classification": "025.04",
  "classificationScheme": "DDC",
  "status": "DRAFT",
  "version": 0,
  "contributions": [{"authorityId": "UUID_AUTOR", "role": "aut"}],
  "subjects": ["UUID_TEMA"]
}
```

Las autoridades se crean primero con `label`, `kind` (`PERSON`, `ORGANIZATION`, `TOPIC`), `externalUri` opcional y `version: 0`.

Una edición:

```json
{
  "workId": "UUID_OBRA", "title": "Introducción a las bibliotecas digitales",
  "isbn": "", "publisher": "Editorial local", "publicationPlace": "Colima",
  "publicationYear": 2026, "edition": "1ª edición", "extent": "240 páginas",
  "carrier": "volume", "version": 0
}
```

Un ejemplar: `{"instanceId":"UUID_EDICION","libraryId":"UUID_BIBLIOTECA","barcode":"BIB-0004","shelfmark":"025.04 INT"}`.

Un lector: `{"cardNumber":"L-001","fullName":"Nombre del lector","email":"","active":true,"expiresOn":"2027-12-31","version":0}`.

Un préstamo: `{"patronId":"UUID_LECTOR","barcode":"BIB-0004"}`. Su vencimiento y tarifa se calculan en el servidor; no se aceptan desde el cliente.

Una reserva: `{"patronId":"UUID_LECTOR","workId":"UUID_OBRA"}`.

Una multa: `{"resolution":"PAID"}` o `{"resolution":"WAIVED"}`.

Abrir inventario: `{"libraryId":"UUID_BIBLIOTECA","name":"Inventario anual"}`. Leer: `{"barcode":"BIB-0004"}`.

Un pedido: `{"supplier":"Proveedor","reference":"OC-2026-001","libraryId":"UUID_BIBLIOTECA","instanceId":"UUID_EDICION","quantity":2,"unitPrice":350.00,"currency":"MXN"}`.

Recibir: `{"barcodes":["BIB-0005","BIB-0006"],"shelfmark":"025.04 INT"}`.

Un usuario: `{"username":"catalogador","displayName":"Catalogador","password":"CLAVE_ALEATORIA_DE_12_O_MAS","active":true,"roles":["ANALYSIS","INVENTORY"]}`. Al editar, use `password:""` para conservar la clave.

Los cuerpos exactos y validaciones adicionales se encuentran en los `record` públicos de cada controlador/servicio Java. Las respuestas de edición contienen la versión que debe devolver en la siguiente actualización.

## Consultas combinadas

`/public/catalog?q=biblioteca&author=Torres&subject=datos&isbn=978&language=spa&available=true&page=0&size=20`

Los filtros se combinan con AND; el campo `q` usa búsqueda textual y coincidencia de título. Los parámetros siempre pasan a SQL como valores. No hay un endpoint para ejecutar SQL enviado por el cliente.

## Errores

- 400: campos, tipos o consulta inválidos.
- 401: no autenticado, sesión revocada o vencida.
- 403: módulo no permitido.
- 404: recurso no encontrado o ficha no publicada en endpoint público.
- 409: conflicto de estado, versión obsoleta, dato duplicado o regla de operación.
- 429: demasiados intentos de inicio de sesión.

Los errores de negocio usan `ProblemDetail`, con el mensaje en `detail`. Los errores de infraestructura se registran en el servidor, sin exponer detalles SQL al cliente.
