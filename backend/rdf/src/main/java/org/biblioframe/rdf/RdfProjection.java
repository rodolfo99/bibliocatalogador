package org.biblioframe.rdf;

import static org.biblioframe.core.Db.p;

import jakarta.annotation.PreDestroy;
import java.util.*;
import org.apache.jena.query.*;
import org.apache.jena.rdf.model.*;
import org.apache.jena.system.Txn;
import org.apache.jena.tdb2.TDB2Factory;
import org.apache.jena.vocabulary.*;
import org.biblioframe.core.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PostgreSQL conserva la fuente; cada grafo nombrado es una proyección reemplazable e idempotente.
 */
@Component
public class RdfProjection {
  public static final String BF = "http://id.loc.gov/ontologies/bibframe/";
  private final Db db;
  private final Dataset dataset;
  private final TransactionTemplate tx;
  public final String base;
  private final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(getClass());
  public volatile String lastError = "";

  public RdfProjection(
      Db db,
      PlatformTransactionManager manager,
      @Value("${app.rdf-directory}") String directory,
      @Value("${app.base-uri}") String base) {
    this.db = db;
    this.tx = new TransactionTemplate(manager);
    this.base = base.endsWith("/") ? base : base + "/";
    this.dataset =
        directory.equals(":memory:")
            ? DatasetFactory.createTxnMem()
            : TDB2Factory.connectDataset(directory);
  }

  @PreDestroy
  public void close() {
    dataset.close();
  }

  public Dataset dataset() {
    return dataset;
  }

  private Property property(String local) {
    return ResourceFactory.createProperty(BF + local);
  }

  private Resource node(Model m, String type) {
    return m.createResource().addProperty(RDF.type, m.createResource(BF + type));
  }

  private Resource resource(Model m, String path, Object id, String type) {
    return m.createResource(base + path + "/" + id)
        .addProperty(RDF.type, m.createResource(BF + type));
  }

  private String s(Map<String, Object> row, String key) {
    Object v = row.get(key);
    return v == null ? "" : v.toString();
  }

  private void title(Model m, Resource resource, Map<String, Object> row) {
    Resource t = node(m, "Title").addProperty(property("mainTitle"), s(row, "title"));
    if (!s(row, "subtitle").isBlank()) t.addProperty(property("subtitle"), s(row, "subtitle"));
    resource.addProperty(property("title"), t);
  }

  private Resource authority(Model m, Map<String, Object> row) {
    String type =
        s(row, "kind").equals("PERSON")
            ? "Person"
            : s(row, "kind").equals("ORGANIZATION") ? "Organization" : "Topic";
    Resource a =
        resource(m, "authorities", row.get("id"), type).addProperty(RDFS.label, s(row, "label"));
    if (!s(row, "externalUri").isBlank())
      a.addProperty(RDFS.seeAlso, m.createResource(s(row, "externalUri")));
    return a;
  }

  public Model build(UUID id) {
    Model m = ModelFactory.createDefaultModel();
    m.setNsPrefix("bf", BF);
    m.setNsPrefix("rdf", RDF.uri);
    m.setNsPrefix("rdfs", RDFS.uri);
    m.setNsPrefix("local", base + "vocab/");
    var row = db.one("SELECT * FROM bf_work WHERE id=:id", p("id", id));
    Resource work = resource(m, "works", id, "Work");
    title(m, work, row);
    work.addProperty(
        property("language"),
        m.createResource("http://id.loc.gov/vocabulary/languages/" + s(row, "language")));
    if (!s(row, "summary").isBlank())
      work.addProperty(
          property("summary"), node(m, "Summary").addProperty(RDFS.label, s(row, "summary")));
    if (!s(row, "classification").isBlank()) {
      String type =
          s(row, "classificationScheme").equals("LCC")
              ? "ClassificationLcc"
              : s(row, "classificationScheme").equals("DDC")
                  ? "ClassificationDdc"
                  : "Classification";
      work.addProperty(
          property("classification"),
          node(m, type).addProperty(property("classificationPortion"), s(row, "classification")));
    }
    for (var a :
        db.list(
            "SELECT a.*,c.role FROM bf_contribution c JOIN bf_authority a ON a.id=c.authority_id"
                + " WHERE c.work_id=:id",
            p("id", id)))
      work.addProperty(
          property("contribution"),
          node(m, "Contribution")
              .addProperty(property("agent"), authority(m, a))
              .addProperty(
                  property("role"),
                  m.createResource("http://id.loc.gov/vocabulary/relators/" + s(a, "role"))));
    for (var a :
        db.list(
            "SELECT a.* FROM bf_subject s JOIN bf_authority a ON a.id=s.authority_id WHERE"
                + " s.work_id=:id",
            p("id", id))) work.addProperty(property("subject"), authority(m, a));
    for (var edition : db.list("SELECT * FROM bf_instance WHERE work_id=:id", p("id", id))) {
      Resource instance = resource(m, "instances", edition.get("id"), "Instance");
      title(m, instance, edition);
      instance.addProperty(property("instanceOf"), work);
      work.addProperty(property("hasInstance"), instance);
      if (!s(edition, "isbn").isBlank())
        instance.addProperty(
            property("identifiedBy"), node(m, "Isbn").addProperty(RDF.value, s(edition, "isbn")));
      if (!s(edition, "responsibilityStatement").isBlank())
        instance.addProperty(
            property("responsibilityStatement"), s(edition, "responsibilityStatement"));
      if (!s(edition, "edition").isBlank())
        instance.addProperty(property("editionStatement"), s(edition, "edition"));
      if (!s(edition, "extent").isBlank())
        instance.addProperty(
            property("extent"), node(m, "Extent").addProperty(RDFS.label, s(edition, "extent")));
      String carrier = s(edition, "carrier");
      String code =
          switch (carrier) {
            case "online" -> "cr";
            case "audio" -> "sd";
            case "video" -> "vd";
            default -> "nc";
          };
      instance.addProperty(
          property("carrier"), m.createResource("http://id.loc.gov/vocabulary/carriers/" + code));
      Resource publication = node(m, "Publication");
      if (!s(edition, "publisher").isBlank())
        publication.addProperty(
            property("agent"), node(m, "Agent").addProperty(RDFS.label, s(edition, "publisher")));
      if (!s(edition, "publicationPlace").isBlank())
        publication.addProperty(
            property("place"),
            node(m, "Place").addProperty(RDFS.label, s(edition, "publicationPlace")));
      if (edition.get("publicationYear") != null)
        publication.addProperty(property("date"), s(edition, "publicationYear"));
      instance.addProperty(property("provisionActivity"), publication);
      for (var c :
          db.list(
              "SELECT c.*,l.name AS library_name FROM bf_item c JOIN library l ON l.id=c.library_id"
                  + " WHERE c.instance_id=:id AND c.status<>'WITHDRAWN'",
              p("id", edition.get("id")))) {
        Resource item = resource(m, "items", c.get("id"), "Item");
        instance.addProperty(property("hasItem"), item);
        item.addProperty(property("itemOf"), instance);
        item.addProperty(
            property("identifiedBy"), node(m, "Barcode").addProperty(RDF.value, s(c, "barcode")));
        if (!s(c, "shelfmark").isBlank())
          item.addProperty(
              property("shelfMark"),
              node(m, "ShelfMark").addProperty(RDFS.label, s(c, "shelfmark")));
        item.addProperty(
            property("heldBy"),
            resource(m, "libraries", c.get("libraryId"), "Organization")
                .addProperty(RDFS.label, s(c, "libraryName")));
        item.addProperty(m.createProperty(base + "vocab/availability"), s(c, "status"));
      }
    }
    for (var e : db.list("SELECT * FROM catalog_extension WHERE work_id=:id", p("id", id))) {
      if (!s(e, "issn").isBlank())
        work.addProperty(
            property("identifiedBy"), node(m, "Issn").addProperty(RDF.value, s(e, "issn")));
      if (e.get("parentWorkId") != null)
        work.addProperty(
            property("partOf"), m.createResource(base + "works/" + e.get("parentWorkId")));
      if (!s(e, "series").isBlank())
        work.addProperty(
            property("hasSeries"),
            node(m, "Work")
                .addProperty(
                    property("title"),
                    node(m, "Title").addProperty(property("mainTitle"), s(e, "series")))
                .addProperty(
                    property("language"),
                    m.createResource(
                        "http://id.loc.gov/vocabulary/languages/" + s(row, "language"))));
    }
    for (var d :
        db.list(
            "SELECT d.*,f.id AS file_id FROM repository_deposit d JOIN repository_file f ON"
                + " f.id=d.published_file_id WHERE d.work_id=:id AND d.status='PUBLISHED'",
            p("id", id))) {
      Resource digital =
          resource(m, "digital-instances", d.get("id"), "Instance")
              .addProperty(RDF.type, m.createResource(BF + "Electronic"));
      title(m, digital, d);
      digital.addProperty(property("instanceOf"), work);
      work.addProperty(property("hasInstance"), digital);
      Resource item = resource(m, "digital-items", d.get("fileId"), "Item");
      item.addProperty(property("itemOf"), digital);
      digital.addProperty(property("hasItem"), item);
      item.addProperty(
          property("heldBy"),
          resource(m, "repository-collections", d.get("collectionId"), "Organization"));
      item.addProperty(
          property("identifiedBy"), node(m, "Local").addProperty(RDF.value, s(d, "fileId")));
      item.addProperty(
          property("electronicLocator"),
          m.createResource(
              base.replaceFirst("/resources/$", "/repository/files/") + d.get("fileId")));
      item.addProperty(
          property("usageAndAccessPolicy"),
          node(m, "AccessPolicy").addProperty(RDFS.label, s(d, "access")));
    }
    return m;
  }

  @Scheduled(fixedDelayString = "${app.rdf-delay-ms:2000}")
  public synchronized void synchronize() {
    try {
      for (int i = 0; i < 50; i++) {
        Boolean had =
            tx.execute(
                status -> {
                  var batch =
                      db.list(
                          "SELECT work_id FROM rdf_outbox ORDER BY queued_at,work_id LIMIT 1 FOR"
                              + " UPDATE SKIP LOCKED",
                          p());
                  if (batch.isEmpty()) return false;
                  UUID id = Db.uuid(batch.getFirst().get("workId"));
                  Model model = build(id);
                  Txn.executeWrite(
                      dataset,
                      () -> {
                        dataset.removeNamedModel(base + "works/" + id);
                        dataset.addNamedModel(base + "works/" + id, model);
                      });
                  db.update("DELETE FROM rdf_outbox WHERE work_id=:id", p("id", id));
                  return true;
                });
        if (!Boolean.TRUE.equals(had)) break;
      }
      lastError = "";
    } catch (Exception e) {
      lastError = e.getClass().getSimpleName();
      log.error("No se pudo proyectar RDF. La cola conserva el trabajo pendiente.", e);
    }
  }

  public Model snapshot(UUID id) {
    // Exportación coherente con PostgreSQL, incluso si la proyección está pendiente.
    return tx.execute(status -> build(id));
  }
}
