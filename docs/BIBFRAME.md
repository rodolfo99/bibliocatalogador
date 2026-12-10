# Perfil BIBFRAME 2.0 de BiblioFrame

El modelo separa la descripción intelectual, la manifestación editorial y el ejemplar concreto, siguiendo el [modelo BIBFRAME 2.0 de la Biblioteca del Congreso](https://www.loc.gov/bibframe/docs/bibframe2-model.html).

| Elemento del sistema | Recurso / propiedad RDF |
|---|---|
| Obra | `bf:Work` |
| Título / subtítulo | `bf:title` → `bf:Title` → `bf:mainTitle`, `bf:subtitle` |
| Colaboradores | `bf:contribution` → `bf:Contribution` → `bf:agent`, `bf:role` |
| Persona / organización | `bf:Person`, `bf:Organization`, `rdfs:label` |
| Materia | `bf:subject` → autoridad; temas con `bf:Topic` |
| Idioma | `bf:language` → URI de `id.loc.gov/vocabulary/languages/` |
| Resumen | `bf:summary` → `bf:Summary` → `rdfs:label` |
| Clasificación | `bf:ClassificationDdc`, `bf:ClassificationLcc` o `bf:Classification`; `bf:classificationPortion` |
| Edición | `bf:Instance`, `bf:instanceOf`, inversa `bf:hasInstance` |
| ISBN | `bf:identifiedBy` → `bf:Isbn` → `rdf:value` |
| Mención de edición | `bf:editionStatement` |
| Publicación | `bf:provisionActivity` → `bf:Publication`; agente, lugar y fecha |
| Extensión | `bf:extent` → `bf:Extent` → etiqueta |
| Soporte | `bf:carrier` → URI del vocabulario de soportes |
| Ejemplar | `bf:Item`, `bf:itemOf`, inversa `bf:hasItem` |
| Código de barras | `bf:identifiedBy` → `bf:Barcode` → `rdf:value` |
| Signatura | `bf:shelfMark` → `bf:ShelfMark` → `rdfs:label` |
| Biblioteca poseedora | `bf:heldBy` → `bf:Organization` |
| Disponibilidad | Extensión local `vocab/availability`, separada del vocabulario oficial |

## Identificadores y grafo

`BASE_URI` define un espacio HTTP público. Por defecto:

```text
http://localhost:8080/api/public/resources/
```

Las URI se forman como `works/{uuid}`, `instances/{uuid}`, `items/{uuid}`, `authorities/{uuid}` y `libraries/{uuid}`. Configure un dominio estable antes de catalogar datos reales: cambiar la base cambia la identidad RDF de los recursos y exige una migración, no solamente reconstruir el índice.

Una autoridad puede conservar una URI externa. Es un enlace aportado por el catalogador; el sistema no descarga ni valida su contenido y no presupone que sea una identidad equivalente exacta.

La proyección usa un grafo nombrado por obra. El endpoint SELECT permite consultar la unión de los grafos para el personal de Análisis y Administración. La exportación pública sólo permite obras publicadas y no incluye usuarios, lectores, reservas ni préstamos.

## Exportación

En Análisis abra una ficha y elija Turtle, RDF/XML o JSON-LD. Una obra puede tener varias ediciones, y cada edición varios ejemplares. Las bajas no se incluyen como existencias públicas. El RDF se genera con Jena; no se construye mediante concatenación de XML.

```bash
curl 'http://localhost:8080/api/public/resources/works/UUID?format=turtle'
curl 'http://localhost:8080/api/public/resources/works/UUID?format=rdfxml'
curl 'http://localhost:8080/api/public/resources/works/UUID?format=jsonld'
```

Los endpoints de recursos devuelven el grafo de contexto de la obra. `authorities` y `libraries` devuelven el contexto de una obra publicada que utiliza ese recurso; no se trata de un catálogo externo completo de autoridades.

## SELECT local

```sparql
PREFIX bf: <http://id.loc.gov/ontologies/bibframe/>
SELECT ?obra ?titulo
WHERE {
  ?obra a bf:Work ; bf:title/bf:mainTitle ?titulo .
}
ORDER BY ?titulo
LIMIT 20
```

Se permiten exclusivamente consultas SELECT locales, con hasta 200 filas y un tiempo máximo de tres segundos. Se rechazan actualizaciones, `SERVICE` y `FROM`. Los límites reducen el coste, pero no equivalen a un servicio SPARQL público diseñado para consultas hostiles ilimitadas.

## Validación

`backend/rdf/src/main/resources/bibframe-shapes.ttl` verifica el perfil mínimo: títulos, idioma, relación Instance–Work, relación Item–Instance, biblioteca y código. Es una comprobación de la estructura usada por esta aplicación, **no una certificación completa de RDA ni de todo BIBFRAME**. No valida dígitos de control ISBN ni todos los códigos de vocabularios externos.

El intercambio MARC21 y MARCXML se describe en [el perfil 2.1](INTERCAMBIO-2.1.md). La carga de grafos RDF arbitrarios y la migración nativa de archivos propietarios de SIABUC quedan pendientes.
