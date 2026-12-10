# BIBFRAME y repositorio digital

Se conserva la separación Work → Instance → Item definida por el [modelo BIBFRAME 2.0 de la Library of Congress](https://www.loc.gov/bibframe/docs/bibframe2-model.html). Las autoridades se relacionan con las obras como agentes o temas. La clasificación, los identificadores, títulos y datos de publicación se proyectan como recursos RDF.

Una publicación del repositorio vinculada a una obra genera una instancia electrónica y un ítem digital. El ítem tiene identificador local, organización depositaria, política de acceso y `bf:electronicLocator`. Esa URI apunta a un controlador que comprueba los permisos, no al disco del servidor. Las URI de recursos digitales pueden resolverse a RDF. Publicar, reabrir o retirar un depósito actualiza la cola de proyección de su obra.

La colección digital puede contener depósitos sin obra vinculada; aparecen en el portal, pero no generan un grafo BIBFRAME hasta que se vinculan a una obra. Los metadatos de una publicación restringida son públicos; el archivo requiere permiso. Los borradores no son públicos.

## Perfil MARC de esta versión

MARC4J lee ISO-2709/MARC21 y MARCXML. Se interpretan título/subtítulo, idioma, ISBN, clasificación, agentes, temas, resumen, publicación, edición, extensión, serie e ISSN. Los campos no convertidos se conservan en el registro fuente normalizado a UTF-8. No se afirma conversión íntegra al vocabulario BIBFRAME ni compatibilidad con todas las convenciones RDA.

La importación crea borradores, admite hasta 500 registros/5 MiB y omite por defecto los ISBN que ya existen. El lote se revierte si una fila falla. MARCXML prohíbe DOCTYPE y entidades externas. La exportación combina los campos conservados con los metadatos actuales del perfil y selecciona una edición de la obra. No use esta exportación como copia de seguridad de todas las ediciones.

SHACL valida el perfil mínimo de títulos, relaciones, idioma, entidad depositaria e identificadores físicos/digitales. Que un registro cumpla estas formas no certifica catalogación completa ni exhaustividad semántica.

Referencias técnicas: [MARC4J](https://github.com/marc4j/marc4j), [campo MARC 245](https://www.loc.gov/marc/bibliographic/bd245.html), [Jena TDB2](https://jena.apache.org/documentation/tdb2/).
