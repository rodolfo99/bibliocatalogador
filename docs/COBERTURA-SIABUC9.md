# Cobertura de los módulos frente a SIABUC 9

Revisión 2.1 de diciembre de 2026. La distribución incluye los ocho módulos enumerados por el Centro SIABUC y el repositorio digital adicional. Consulta y OPAC tienen entradas independientes y comparten el catálogo publicado. El editor MARC y su perfil están documentados en [Intercambio 2.1](INTERCAMBIO-2.1.md). La siguiente matriz documenta las funciones de la base 2.0. [Lista oficial de módulos](https://siabuc.ucol.mx/).

Fecha de revisión: 15 de septiembre de 2026. La referencia funcional son la [guía rápida oficial](https://siabuc.ucol.mx/sitio/Descargas/Documentos/S9_GuiaRapidaSIABUC9.pdf), el [índice del manual](https://siabuc.ucol.mx/docs/conozcas9/TOC_conozcas9.pdf) y los [módulos y documentos publicados por Centro SIABUC](https://siabuc.ucol.mx/). No se dispuso del producto comercial instalado, de su código, de una base real ni de especificaciones completas de sus formatos internos.

Esta tabla describe el comportamiento de BiblioFrame. “Implementado” significa que existe código Spring y acceso Angular al proceso indicado; no implica reproducir cada variante o pantalla del producto comercial. La evidencia ejecutada se registra separadamente en VALIDACION.md.

| Área | Función cubierta en BiblioFrame | Implementación / acceso |
|---|---|---|
| Administración | Cuentas, roles, activación, cambio de contraseña y revocación de sesiones | Usuarios y permisos; autorización Spring |
| Administración | Bibliotecas, escuelas, carreras, colecciones, editoriales y donantes | Catálogos institucionales |
| Administración | Estado del servidor, estadísticas y bitácora | Panel, auditoría y reportes |
| Administración | Respaldos bajo demanda y programación | Job Spring + pg_dump + archivos; **ejecución externa pendiente** |
| Adquisiciones | Fuentes, partidas, vigencias y moneda | Presupuesto con validación de saldo |
| Adquisiciones | Solicitudes y cotizaciones | Comparación por precio y plazo |
| Adquisiciones | Adjudicación y pedidos | Selección automática o explícita; compromiso presupuestal |
| Adquisiciones | Facturas, pagos y notas de crédito | Registro contable; validación de importes |
| Adquisiciones | Recepción parcial y total | Alta atómica de ejemplares y tareas de análisis |
| Adquisiciones | Donaciones | Recepción, alta de ejemplares y trazabilidad |
| Análisis | Obras, ediciones, ejemplares y autoridades | Modelo BIBFRAME, edición y control de versión |
| Análisis | Recepción, asignación y seguimiento | Etapas hasta catalogación, etiquetado y envío |
| Análisis | Materiales, series y partes de obras | Extensión del registro; relación con obra superior |
| Análisis | Plantillas y unificación de autoridades | Valores iniciales e instrucciones; traslado de relaciones |
| Análisis | Revistas y suscripciones | Expectativa de fascículos, retrasos y recepción |
| Análisis | Intercambio MARC21 / MARCXML | MARC4J; importación a borrador y exportación |
| Análisis | Etiquetas y códigos de barras | Code 128, documento HTML imprimible |
| Análisis | Reindexación | Índice textual y cola RDF |
| Inventario | Existencias y conteo físico | Instantánea, capturas y resultados persistentes |
| Inventario | Selección del acervo | Biblioteca, colección, escuela, material y signatura |
| Inventario | Lista temporal y confirmación | Captura persistente por usuario |
| Inventario | Faltantes, traslados y bajas | Reporte y operación explícita por lote con historial |
| Préstamos | Préstamo, devolución, renovación y reservas | Exclusividad del ejemplar y orden de atención |
| Préstamos | Grupos, vigencias, bloqueos y restricciones | Políticas por lector y restricción temporal |
| Préstamos | Días sin servicio y multas | Vencimiento ajustado y tarifa conservada por préstamo |
| Préstamos | Sala e interbibliotecario | Modalidad y contraparte institucional |
| Préstamos | Credenciales, tickets y constancias | Documentos imprimibles; validación de no adeudo |
| Préstamos | Importación de lectores y fotografía | CSV transaccional; PNG/JPEG |
| Préstamos | Alertas de vencimiento y multa | Cola y worker SMTP; **entrega externa pendiente** |
| Consulta | Búsqueda libre y filtros | Autor, tema, ISBN, idioma, biblioteca, material, editorial y disponibilidad |
| Consulta | Exploración y títulos relacionados | Navegación temática por prefijo, autor o institución |
| Consulta | Fichas y borradores de citas | Detalle, existencias y exportación de cita |
| Consulta | Información institucional y sugerencias | Páginas administrables y buzón |
| Servicios | Atenciones y estadísticas | Visitas, referencia, computadoras y salas |
| Servicios | Recursos, reservas e inicio/fin de uso | Validación de vigencia y de solapamientos |
| Reportes | Operación y productividad | Nueve conjuntos, filtros, columnas, vistas, CSV y HTML |
| Repositorio nuevo | Colecciones y permisos por usuario | Lectura, depósito y revisión |
| Repositorio nuevo | Depósito y versiones | Objetos inmutables, tamaño y SHA-256 |
| Repositorio nuevo | Revisión y publicación | Estados, observaciones, auditoría y control de autoría |
| Repositorio nuevo | Público, restringido y embargo | Autorización en cada descarga, incluido el historial |
| Repositorio nuevo | Relación semántica con el catálogo | Obra BIBFRAME y recurso electrónico RDF |

## Diferencias que siguen pendientes

La petición de implementar **TODO** no se considera cerrada como equivalencia exacta. Los siguientes elementos no se presentan como implementados:

- **Z39.50, SBC y migración nativa desde SIABUC 8/9.** El intercambio disponible es MARC21/ISO-2709 y MARCXML. No se simulan protocolos ni se adivinan los formatos propietarios.
- **Conversión semántica exhaustiva LoC/RDA.** Se conserva el registro MARC fuente y se convierte un perfil de campos. En 2.1 puede editar los campos, indicadores y subcampos y exportar una instancia específica. El perfil implementado cubre una selección del cruce MARC/BIBFRAME.
- **Diseñador visual de formatos de captura, reportes y documentos Office.** Las plantillas de esta versión contienen valores e instrucciones; los reportes trabajan sobre conjuntos predeterminados. No reproduce los formatos Word propietarios ni un editor de consultas SQL.
- **Compras complejas.** Cada solicitud/pedido corresponde a una edición; no hay cesta multirrenglón, facturación fiscal, agrupación de múltiples facturas para pagos, tipos de cambio ni integración bancaria. Las recepciones simples heredadas de v1 pueden funcionar sin presupuesto.
- **Configuración institucional más extensa.** La interfaz incluye las altas y cambios indicados, pero no CRUD completo para cada catálogo auxiliar, horarios recurrentes por día de semana, expiración masiva por grupo ni un calendario académico completo.
- **Inventario especializado.** No se implementan RFID, recuperación de un escáner desconectado ni borrado físico de fichas automáticamente; las bajas conservan auditoría y relaciones históricas.
- **Autopréstamo y control de estaciones.** El préstamo de computadoras/equipos registra su uso, pero no bloquea sistemas operativos, controla torniquetes o sustituye agentes de escritorio.
- **Portal autenticado de lectores, SSO/MFA y protocolos de repositorios externos.** No hay OAI-PMH, Handle/DOI, OCR, antivirus ni conexión con DSpace. Los permisos del repositorio pertenecen a cuentas de personal.
- **Paridad exacta de consulta.** Hay sintaxis textual de PostgreSQL, filtros combinados y exploración; no un constructor arbitrario de expresiones por campo. Las citas son borradores y no un motor CSL completo. No se envían bibliografías por correo ni se controla el modo quiosco del equipo.

Para cerrar estas diferencias se necesita un inventario de aceptación de la instalación concreta de SIABUC 9, exportaciones de muestra, reglas institucionales y las especificaciones de integración correspondientes. No se requiere proporcionar contraseñas ni datos personales reales para diseñar los adaptadores.
