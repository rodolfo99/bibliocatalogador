# Alcance funcional de la versión 1.0

Esta entrega es una base funcional para evolucionar hacia un sistema bibliotecario integral. La siguiente tabla es la referencia del alcance, por encima de cualquier descripción general de “tipo SIABUC”. No es un reemplazo completo listo para migrar una institución sin trabajo adicional.

| Área | Implementado y conectado al servidor | Pendiente para una equivalencia amplia |
|---|---|---|
| Análisis | Alta y edición de obras/ediciones; autoridades de personas, organizaciones y temas; contribuciones con roles; clasificación DDC/LCC/local; estados borrador/publicado/retirado; control de versión; exportación RDF y SHACL | Plantillas RDA completas, todo el vocabulario BIBFRAME, seriadas, todos los tipos de material, edición RDF arbitraria, fusiones de autoridades y deduplicación avanzada |
| Inventario | Altas de ejemplares, códigos únicos, biblioteca, signatura, cambios de estado, traslado manual de biblioteca; inventarios por biblioteca con fotografía inicial, lectura de códigos, faltantes, préstamos justificados y cierre | RFID, impresión especializada de etiquetas, inventarios por rangos/colecciones, historial detallado de transferencias, baja masiva y conciliación automática |
| Préstamos | Lectores, vigencia/bloqueo, préstamo, devolución, renovaciones limitadas, exclusividad del ejemplar, reservas por obra, prioridad de espera, multa al devolver, pago/condonación registrados | Autoservicio del lector, avisos por correo, días inhábiles, tarifas por perfil/biblioteca, pagos bancarios, interbibliotecario, préstamos en sala y calendarios académicos |
| Consultas | OPAC público, búsqueda textual en español, título/autor/materia/ISBN/idioma/disponibilidad, filtros combinados, paginación, ediciones y ejemplares, RDF de registros publicados | Relevancia avanzada, facetas agregadas, historial del lector, SSO, recomendaciones, búsqueda tolerante a errores y consulta distribuida |
| Administración | Usuarios de personal, múltiples roles por cuenta, activación/desactivación, cambio/restablecimiento de contraseña, revocación de sesiones, alta de bibliotecas, política global de circulación, indicadores, bitácora, reconstrucción RDF y exportación CSV | LDAP/OIDC, MFA, permisos por biblioteca o por acción, programación de respaldos desde la GUI, administración de clústeres, restablecimiento por correo y flujos de aprobación |
| Adquisiciones | Pedidos por edición y biblioteca, proveedor en texto, precio/moneda, recepción parcial, generación automática de ejemplares, cancelación de pedidos sin recepción | Presupuestos, partidas, proveedores normalizados, solicitudes y cotizaciones, facturas, compras multirenglón, suscripciones y flujo formal de donaciones |
| Servicios | Registro de visitas, referencia, equipos y salas; conteo por fecha/biblioteca; resumen por intervalo | Agenda de espacios, reservas de equipos, control de acceso, encuestas y préstamos de objetos |
| Reportes | CSV de catálogo, ejemplares, préstamos, adquisiciones y servicios; estadísticas de operación y bitácora | Diseñador visual de reportes, formatos institucionales/PDF y analítica histórica avanzada |
| Interoperabilidad | RDF/XML, Turtle, JSON-LD de salida; URIs estables por UUID; SPARQL SELECT local; enlaces externos de autoridades | Importación MARC21/ISO2709, importación RDF general, conversión LoC, Z39.50/SRU, OAI-PMH, SIP2/NCIP e integración con sistemas escolares |

## Decisiones funcionales

- Los lectores y el personal son entidades distintas. En esta versión el lector no inicia sesión ni renueva por sí mismo; lo hace el personal autorizado.
- Las reservas son por obra, se consumen al prestar cualquier ejemplar de esa obra y no tienen vencimiento automático. Lectores bloqueados o con credencial vencida no obtienen prioridad. La cancelación es manual.
- Se presta únicamente material de obras publicadas. Un ejemplar prestado no se puede poner en baja ni trasladar hasta devolverlo.
- El inventario conserva la condición del ejemplar al abrir la sesión. Un préstamo justificado al inicio sigue siendo justificado aunque se devuelva después; se muestra por separado de las lecturas físicas.
- Cerrar un inventario no da de baja ni declara perdido automáticamente ningún ejemplar. El personal decide el ajuste correspondiente.
- La multa se calcula por días naturales al registrar la devolución. Cada préstamo conserva su tarifa original. El registro “pagada” es una anotación administrativa, no una pasarela de cobro.
- Las renovaciones agregan el periodo configurado a la fecha de vencimiento anterior. Se bloquean si el lector tiene vencidos, multas pendientes o reservas de otros lectores para la obra.
- No hay borrado físico del historial de préstamos. Se usan desactivación, retiro o baja donde corresponda.
- El acceso del personal abarca todas las bibliotecas del servidor. No hay segregación por sucursal en esta versión.
- Los CSV tienen un límite de 100 000 filas. Las listas operativas están paginadas; el listado de cuentas muestra hasta 1000 cuentas.

## Evolución sugerida

1. Validar el perfil de catalogación con bibliotecarios y ajustar campos/RDA antes de migrar acervos reales.
2. Incorporar importación MARC21 con revisión de resultados, mapeo de autoridades y tabla de equivalencias de identificadores.
3. Agregar calendarios y políticas por perfil de lector/biblioteca, autoservicio y notificaciones.
4. Ampliar adquisiciones, seriadas, etiquetas y los reportes institucionales requeridos.
5. Ejecutar pruebas de capacidad sobre volúmenes representativos e incorporar SSO/MFA y permisos por biblioteca si el despliegue lo requiere.
