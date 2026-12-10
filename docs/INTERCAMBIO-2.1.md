# Catalogación BIBFRAME e intercambio MARC 21

La fuente del catálogo es PostgreSQL. Cada obra, instancia, ejemplar y autoridad conserva su identidad. El grafo exportado incluye todas las instancias de la obra y los ejemplares que corresponden al perfil de publicación. Una ficha MARC representa una descripción bibliográfica asociada a una instancia.

| Dato bibliográfico | Entidad BIBFRAME | MARC 21 en el perfil |
|---|---|---|
| Título de la obra | Work, title/mainTitle | 130 o 240 $a si hay título uniforme. En su ausencia, el importador toma 245 $a |
| Título transcrito de la instancia | Instance, title/mainTitle | 245 $a |
| Subtítulo | Work, title/subtitle en el perfil local | 245 $b |
| Mención de responsabilidad | Instance, responsibilityStatement | 245 $c |
| Autor o entidad y función | Work, contribution con agente y rol | 100, 110, 700 y 710 $a. El primer $4 de tres letras alimenta el rol |
| Materia temática | Work, subject | 650 $a. Las subdivisiones se conservan en MARC |
| Idioma, resumen | Work, language y summary | 041 $a y 520 $a |
| Clasificación principal | Work, classification | 082 $a, 050 $a o 084 $a, en ese orden de preferencia |
| ISSN y serie | Work, identifiedBy/Issn y hasSeries | 022 $a y 490 $a |
| ISBN, edición y extensión | Instance, identifiedBy/Isbn, editionStatement y extent | 020 $a, 250 $a y 300 $a |
| Lugar, editorial y año | Instance, provisionActivity | 264 $a/$b/$c o 260. Se conserva la fecha transcrita en MARC |
| Biblioteca, signatura y código de barras | Item, heldBy, shelfMark e identifiedBy/Barcode | Se gestionan como ejemplares de la instancia. La importación de 9XX conserva el campo local |

## Reglas de intercambio

- El importador crea una obra y una instancia en una transacción. Los datos que se pueden representar en el perfil alimentan tanto la ficha BIBFRAME como su RDF. La captura MARC conserva las demás ocurrencias, indicadores, subcampos y etiquetas locales.
- Para una ficha creada en BIBFRAME, el editor parte de los datos actuales. Al guardarla por primera vez con cambios, la descripción MARC queda vinculada a su instancia. Si hay varias instancias sin vinculación previa, se usa la primera por año de publicación descendente y UUID. La vinculación estable permite añadir nuevas ediciones sin reasignar el MARC.
- En **Instancias de la obra** puede exportar cada edición de forma explícita. La instancia vinculada usa el registro de intercambio completo. Para otra instancia se genera una ficha con los datos de la obra y de esa edición. Sus campos locales deben corresponder a esa edición.
- Los cambios en la ficha BIBFRAME se reflejan en los campos mapeados de la siguiente exportación. Los datos extra del MARC permanecen en el registro asociado, incluido el 001 importado. Los identificadores internos de obras, instancias y ejemplares siguen siendo UUID.
- El editor trabaja con copias locales hasta que se pulsa **Guardar MARC**. Una ficha modificada desde otra sesión requiere recarga. Las descargas desde el editor corresponden a la versión guardada.
- Los campos de control preceden a los de datos. El editor admite espacios en indicadores, campos repetidos, cambios de etiqueta dentro del mismo tipo y subcampos repetidos. Comprueba la cabecera, el título, las posiciones de 006 y 008 y los límites en bytes de ISO 2709. El intercambio se escribe en UTF-8. La validación bibliográfica por material y las reglas completas RDA quedan fuera de este perfil.

## API

| Operación | Ruta |
|---|---|
| Leer o guardar el registro asociado | GET o PUT `/api/catalog/exchange/{workId}/record` |
| Exportar MARC binario o XML | GET `/api/catalog/exchange/{workId}?format=marc` o `format=xml` |
| Exportar una instancia concreta | Añada `&instanceId={instanceId}` a la ruta de exportación |
| Importar registros | POST multipart `/api/catalog/exchange/import`, parte `file` |
| Exportar el grafo completo | GET `/api/catalog/works/{workId}/rdf?format=turtle`, `rdfxml` o `jsonld` |
| Validar el perfil BIBFRAME | GET `/api/catalog/works/{workId}/validate` |

El PUT recibe `version` y `record` de la lectura previa. Dentro de `record`, la cabecera está en `leader` y los campos ordenados en `fields`. Cada control contiene `tag` y `value`. Los campos de datos contienen `tag`, `ind1`, `ind2` y un arreglo ordenado `subfields` de objetos `code` y `value`. Los roles permitidos son ANALYSIS y ADMIN.

[Modelo BIBFRAME 2.0](https://www.loc.gov/bibframe/docs/bibframe2-model.html) · [Conversión de MARC a BIBFRAME](https://www.loc.gov/bibframe/mtbf/) · [Conversión de BIBFRAME a MARC](https://www.loc.gov/bibframe/bftm/) · [Estructura de MARC 21](https://www.loc.gov/marc/specifications/specrecstruc.html)
