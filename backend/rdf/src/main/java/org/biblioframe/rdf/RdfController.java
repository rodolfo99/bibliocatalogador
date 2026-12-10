package org.biblioframe.rdf;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.apache.jena.query.*;
import org.apache.jena.rdf.model.*;
import org.apache.jena.riot.*;
import org.apache.jena.shacl.*;
import org.apache.jena.sparql.syntax.*;
import org.apache.jena.system.Txn;
import org.biblioframe.core.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
public class RdfController {
  private final Db db;
  private final RdfProjection rdf;

  public RdfController(Db db, RdfProjection rdf) {
    this.db = db;
    this.rdf = rdf;
  }

  @GetMapping("/api/catalog/works/{id}/rdf")
  @PreAuthorize("hasAnyRole('ADMIN','ANALYSIS')")
  public ResponseEntity<byte[]> export(
      @PathVariable UUID id, @RequestParam(defaultValue = "turtle") String format) {
    return serialize(rdf.snapshot(id), format);
  }

  @GetMapping("/api/public/resources/{kind}/{id}")
  public ResponseEntity<byte[]> publicRdf(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "turtle") String format) {
    UUID work;
    switch (kind) {
      case "works" -> work = id;
      case "digital-instances" ->
          work =
              Db.uuid(
                  db.one(
                          "SELECT d.work_id FROM repository_deposit d JOIN bf_work w ON"
                              + " w.id=d.work_id WHERE d.id=:id AND d.status='PUBLISHED' AND"
                              + " w.status='PUBLISHED'",
                          p("id", id))
                      .get("workId"));
      case "digital-items" ->
          work =
              Db.uuid(
                  db.one(
                          "SELECT d.work_id FROM repository_deposit d JOIN bf_work w ON"
                              + " w.id=d.work_id WHERE d.published_file_id=:id AND"
                              + " d.status='PUBLISHED' AND w.status='PUBLISHED'",
                          p("id", id))
                      .get("workId"));
      case "repository-collections" ->
          work =
              Db.uuid(
                  db.one(
                          "SELECT d.work_id FROM repository_deposit d JOIN bf_work w ON"
                              + " w.id=d.work_id WHERE d.collection_id=:id AND d.status='PUBLISHED'"
                              + " AND w.status='PUBLISHED' ORDER BY d.id LIMIT 1",
                          p("id", id))
                      .get("workId"));
      case "instances" ->
          work =
              Db.uuid(
                  db.one("SELECT work_id FROM bf_instance WHERE id=:id", p("id", id))
                      .get("workId"));
      case "items" ->
          work =
              Db.uuid(
                  db.one(
                          "SELECT i.work_id FROM bf_item c JOIN bf_instance i ON i.id=c.instance_id"
                              + " WHERE c.id=:id AND c.status<>'WITHDRAWN'",
                          p("id", id))
                      .get("workId"));
      case "authorities" ->
          work =
              Db.uuid(
                  db.one(
                          "SELECT w.id FROM bf_work w WHERE w.status='PUBLISHED' AND (EXISTS(SELECT"
                              + " 1 FROM bf_contribution c WHERE c.work_id=w.id AND"
                              + " c.authority_id=:id) OR EXISTS(SELECT 1 FROM bf_subject s WHERE"
                              + " s.work_id=w.id AND s.authority_id=:id)) LIMIT 1",
                          p("id", id))
                      .get("id"));
      case "libraries" ->
          work =
              Db.uuid(
                  db.one(
                          "SELECT w.id FROM bf_work w JOIN bf_instance i ON i.work_id=w.id JOIN"
                              + " bf_item c ON c.instance_id=i.id WHERE c.library_id=:id AND"
                              + " w.status='PUBLISHED' AND c.status<>'WITHDRAWN' LIMIT 1",
                          p("id", id))
                      .get("id"));
      default -> throw new Problem(404, "Tipo de recurso desconocido");
    }
    db.one("SELECT id FROM bf_work WHERE id=:id AND status='PUBLISHED'", p("id", work));
    return serialize(rdf.snapshot(work), format);
  }

  private ResponseEntity<byte[]> serialize(Model model, String format) {
    RDFFormat syntax;
    String type;
    switch (format) {
      case "rdfxml" -> {
        syntax = RDFFormat.RDFXML_PLAIN;
        type = "application/rdf+xml";
      }
      case "jsonld" -> {
        syntax = RDFFormat.JSONLD11_PRETTY;
        type = "application/ld+json";
      }
      case "turtle" -> {
        syntax = RDFFormat.TURTLE_PRETTY;
        type = "text/turtle";
      }
      default -> throw new Problem(400, "Formato permitido: turtle, rdfxml, jsonld");
    }
    var output = new ByteArrayOutputStream();
    RDFDataMgr.write(output, model, syntax);
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(type))
        .body(output.toByteArray());
  }

  @GetMapping("/api/catalog/works/{id}/validate")
  @PreAuthorize("hasAnyRole('ADMIN','ANALYSIS')")
  public Map<String, Object> validate(@PathVariable UUID id) throws IOException {
    Model shapes = ModelFactory.createDefaultModel();
    try (InputStream in = getClass().getResourceAsStream("/bibframe-shapes.ttl")) {
      RDFDataMgr.read(shapes, in, Lang.TURTLE);
    }
    var result = ShaclValidator.get().validate(Shapes.parse(shapes), rdf.snapshot(id).getGraph());
    var output = new ByteArrayOutputStream();
    RDFDataMgr.write(output, result.getModel(), RDFFormat.TURTLE_PRETTY);
    return p(
        "conforms",
        result.conforms(),
        "report",
        output.toString(java.nio.charset.StandardCharsets.UTF_8));
  }

  public record Select(@NotBlank @Size(max = 10000) String query) {}

  @PostMapping("/api/rdf/select")
  @PreAuthorize("hasAnyRole('ADMIN','ANALYSIS')")
  public ResponseEntity<byte[]> select(@Valid @RequestBody Select body) {
    Query query;
    try {
      query = QueryFactory.create(body.query());
    } catch (QueryParseException e) {
      throw new Problem(400, "Sintaxis SPARQL inválida");
    }
    checkQuery(query);
    if (!query.hasLimit() || query.getLimit() > 200) query.setLimit(200);
    byte[] bytes =
        Txn.calculateRead(
            rdf.dataset(),
            () -> {
              try (var execution =
                  QueryExecution.model(rdf.dataset().getUnionModel())
                      .query(query)
                      .timeout(3, TimeUnit.SECONDS)
                      .build()) {
                var out = new ByteArrayOutputStream();
                ResultSetFormatter.outputAsJSON(out, execution.execSelect());
                return out.toByteArray();
              } catch (QueryCancelledException e) {
                throw new Problem(408, "La consulta superó tres segundos");
              }
            });
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType("application/sparql-results+json"))
        .body(bytes);
  }

  private void checkQuery(Query q) {
    if (!q.isSelectType() || q.hasDatasetDescription())
      throw new Problem(400, "Sólo SELECT local, sin FROM ni FROM NAMED");
    ElementWalker.walk(
        q.getQueryPattern(),
        new ElementVisitorBase() {
          @Override
          public void visit(ElementService el) {
            throw new Problem(400, "SERVICE no está permitido");
          }

          @Override
          public void visit(ElementSubQuery el) {
            checkQuery(el.getQuery());
          }
        });
    // También cubre SERVICE dentro de EXISTS/NOT EXISTS, que no recorre ElementWalker.
    String normalized = q.toString().toUpperCase(java.util.Locale.ROOT);
    if (java.util.regex.Pattern.compile("\\b(SERVICE|FROM)\\b").matcher(normalized).find())
      throw new Problem(400, "No se permiten consultas a servicios o grafos externos");
  }

  @GetMapping("/api/rdf/status")
  @PreAuthorize("hasRole('ADMIN')")
  public Map<String, Object> status() {
    return p(
        "pending", db.count("SELECT count(*) FROM rdf_outbox", p()), "lastError", rdf.lastError);
  }
}
