# API v2

Base: `/api`. Todos los endpoints internos requieren `Authorization: Bearer <token>`. La interfaz pública está bajo `/api/public`. Las respuestas utilizan camelCase. Error 400: entrada inválida; 401: falta sesión; 403: falta permiso; 404: no existe/no es público; 409: conflicto de estado, versión o restricción.

| Familia | Operaciones principales | Módulo Java |
|---|---|---|
| `/auth` | login, me, logout, password | identity |
| `/catalog/works`, `/catalog/instances`, `/catalog/authorities` | Alta, edición y consulta bibliográfica | catalog |
| `/catalog/workflow` | tasks, extensions, templates, merge-authorities, reindex | catalog |
| `/catalog/serials` | subscriptions, issues, issues/{id}/receive | catalog |
| `/catalog/exchange` | import multipart, {workId}?format=marc/xml | catalog |
| `/inventory` | items, stocktakes, scan, entries, close | inventory |
| `/inventory/workflow` | batch, movements, stocktakes, stage, commit, missing, cancel | inventory |
| `/circulation` | patrons, loans, renew, return, fine, reservations | circulation |
| `/circulation/rules` | profiles, memberships, calendar, restrictions, special-loans, certificates, notifications | circulation |
| `/circulation/import` | patrons CSV y photos/{id} multipart | circulation |
| `/circulation/print` | card/{id}, ticket/{id}, certificate/{id} | circulation |
| `/acquisitions/orders` | Pedidos simples y recepciones | acquisitions |
| `/acquisitions/finance` | suppliers, funds, requests, quotes, award, invoices, entries, donations | acquisitions |
| `/services/facilities` | resources, bookings, bookings/{id}/status | services |
| `/reports` | Catálogo de reportes, datos, exportación y saved/views | administration |
| `/admin` | users, libraries, policy, dashboard, audit, reference, content, backups | administration |
| `/repository` | collections, members, deposits, files, transition | repository |
| `/public` | catalog, browse, related, pages, suggestions, repository | discovery/repository |
| `/public/resources` | Recursos RDF físicos y digitales | rdf |

Los controladores contienen los DTO Java con validación y constituyen la referencia exacta de cada contrato. Los scripts `smoke.py` y `smoke_v2.py` incluyen ejemplos ejecutables completos de solicitudes.

## Repositorio

```text
GET    /repository/collections
POST   /repository/collections                         ADMIN
GET    /repository/collections/{id}/members
PUT    /repository/collections/{id}/members             ADMIN
GET    /repository/deposits?q=&page=0
POST   /repository/deposits
GET    /repository/deposits/{id}
PUT    /repository/deposits/{id}
POST   /repository/deposits/{id}/files                  multipart: file
POST   /repository/deposits/{id}/transition             action, comment
GET    /repository/files/{fileId}
GET    /public/repository?q=&page=0
GET    /public/repository/files/{fileId}
```

Acciones de transición: `SUBMIT`, `PUBLISH`, `REJECT`, `WITHDRAW`, `REOPEN`. Rechazo y retiro requieren observaciones. `version` se usa para la actualización optimista de metadatos. Una carga de archivo también incrementa esa versión.

No envíe tokens en la URL. Para descargar desde Angular se solicita el archivo con el encabezado de autorización y se crea un Blob local. Las descargas de archivos digitales incluyen `no-store`, `nosniff`, `attachment` y una política de aislamiento.
