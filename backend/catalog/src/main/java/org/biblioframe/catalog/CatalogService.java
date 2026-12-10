package org.biblioframe.catalog;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CatalogService implements Contracts.Catalog {
  private final Db db;

  public CatalogService(Db db) {
    this.db = db;
  }

  public record Contribution(
      @NotNull UUID authorityId, @Pattern(regexp = "[a-z]{3}") String role) {}

  public record Work(
      @NotBlank @Size(max = 1000) String title,
      @Size(max = 1000) String subtitle,
      @NotBlank @Pattern(regexp = "[a-z]{3}") String language,
      @Size(max = 20000) String summary,
      @Size(max = 120) String classification,
      @NotNull @Pattern(regexp = "DDC|LCC|LOCAL") String classificationScheme,
      @NotNull @Pattern(regexp = "DRAFT|PUBLISHED|WITHDRAWN") String status,
      @Min(0) int version,
      @NotNull @Size(max = 100) List<@Valid Contribution> contributions,
      @NotNull @Size(max = 100) List<UUID> subjects) {}

  public record Instance(
      @NotNull UUID workId,
      @NotBlank @Size(max = 1000) String title,
      @Size(max = 30) String isbn,
      @Size(max = 500) String publisher,
      @Size(max = 300) String publicationPlace,
      @Min(1) @Max(9999) Integer publicationYear,
      @Size(max = 300) String edition,
      @Size(max = 300) String extent,
      @NotNull @Pattern(regexp = "volume|online|audio|video") String carrier,
      @Min(0) int version,
      @Size(max = 4000) String responsibilityStatement) {
    public Instance(
        UUID workId,
        String title,
        String isbn,
        String publisher,
        String publicationPlace,
        Integer publicationYear,
        String edition,
        String extent,
        String carrier,
        int version) {
      this(
          workId,
          title,
          isbn,
          publisher,
          publicationPlace,
          publicationYear,
          edition,
          extent,
          carrier,
          version,
          null);
    }
  }

  private static String value(String s) {
    return s == null ? "" : s.strip();
  }

  @Override
  public UUID workOf(UUID id) {
    return Db.uuid(
        db.one("SELECT work_id FROM bf_instance WHERE id=:id", p("id", id)).get("workId"));
  }

  @Override
  public void lockWork(UUID id) {
    db.one("SELECT id FROM bf_work WHERE id=:id FOR UPDATE", p("id", id));
  }

  @Transactional
  public Map<String, Object> save(UUID id, Work b) {
    boolean create = id == null;
    if (create) id = UUID.randomUUID();
    var data =
        p(
            "id",
            id,
            "title",
            b.title().strip(),
            "subtitle",
            value(b.subtitle()),
            "lang",
            b.language(),
            "summary",
            value(b.summary()),
            "cl",
            value(b.classification()),
            "scheme",
            b.classificationScheme(),
            "status",
            b.status(),
            "version",
            b.version());
    if (create)
      db.update(
          "INSERT INTO"
              + " bf_work(id,title,subtitle,language,summary,classification,classification_scheme,status)"
              + " VALUES (:id,:title,:subtitle,:lang,:summary,:cl,:scheme,:status)",
          data);
    else {
      int n =
          db.update(
              "UPDATE bf_work SET"
                  + " title=:title,subtitle=:subtitle,language=:lang,summary=:summary,classification=:cl,classification_scheme=:scheme,status=:status,version=version+1,updated_at=now()"
                  + " WHERE id=:id AND version=:version",
              data);
      Problem.require(n == 1, "El registro cambió. Recargue antes de guardar.");
    }
    db.update("DELETE FROM bf_contribution WHERE work_id=:id", data);
    db.update("DELETE FROM bf_subject WHERE work_id=:id", data);
    for (var c : b.contributions()) {
      Problem.require(
          db.count(
                  "SELECT count(*) FROM bf_authority WHERE id=:id AND kind IN"
                      + " ('PERSON','ORGANIZATION')",
                  p("id", c.authorityId()))
              == 1,
          "El colaborador debe ser persona u organización");
      db.update(
          "INSERT INTO bf_contribution(work_id,authority_id,role) VALUES (:w,:a,:r)",
          p("w", id, "a", c.authorityId(), "r", c.role() == null ? "aut" : c.role()));
    }
    for (var a : b.subjects())
      db.update("INSERT INTO bf_subject(work_id,authority_id) VALUES (:w,:a)", p("w", id, "a", a));
    db.one("SELECT refresh_work_search(:id)", data);
    db.dirty(id);
    db.audit(create ? "WORK_CREATED" : "WORK_UPDATED", id);
    return detail(id);
  }

  public Map<String, Object> detail(UUID id) {
    var row = db.one("SELECT * FROM bf_work WHERE id=:id", p("id", id));
    row.remove("searchVector");
    row.put(
        "contributions",
        db.list(
            "SELECT a.id AS authority_id,a.label,c.role FROM bf_contribution c JOIN bf_authority a"
                + " ON a.id=c.authority_id WHERE c.work_id=:id ORDER BY a.label",
            p("id", id)));
    row.put(
        "subjects",
        db.list(
            "SELECT a.id,a.label FROM bf_subject s JOIN bf_authority a ON a.id=s.authority_id WHERE"
                + " s.work_id=:id ORDER BY a.label",
            p("id", id)));
    row.put(
        "instances",
        db.list(
            "SELECT * FROM bf_instance WHERE work_id=:id ORDER BY publication_year DESC NULLS"
                + " LAST,id",
            p("id", id)));
    return row;
  }

  @Transactional
  public Map<String, Object> instance(UUID id, Instance b) {
    lockWork(b.workId());
    boolean create = id == null;
    if (create) id = UUID.randomUUID();
    var d =
        p(
            "id",
            id,
            "w",
            b.workId(),
            "t",
            b.title().strip(),
            "isbn",
            value(b.isbn()),
            "pub",
            value(b.publisher()),
            "place",
            value(b.publicationPlace()),
            "year",
            b.publicationYear(),
            "ed",
            value(b.edition()),
            "extent",
            value(b.extent()),
            "carrier",
            b.carrier(),
            "resp",
            b.responsibilityStatement() == null ? null : value(b.responsibilityStatement()),
            "v",
            b.version());
    if (create)
      db.update(
          "INSERT INTO"
              + " bf_instance(id,work_id,title,isbn,publisher,publication_place,publication_year,edition,extent,carrier,responsibility_statement)"
              + " VALUES"
              + " (:id,:w,:t,:isbn,:pub,:place,:year,:ed,:extent,:carrier,coalesce(:resp,''))",
          d);
    else
      Problem.require(
          db.update(
                  "UPDATE bf_instance SET"
                      + " title=:t,isbn=:isbn,publisher=:pub,publication_place=:place,publication_year=:year,edition=:ed,extent=:extent,carrier=:carrier,responsibility_statement=coalesce(:resp,responsibility_statement),version=version+1"
                      + " WHERE id=:id AND work_id=:w AND version=:v",
                  d)
              == 1,
          "Edición modificada por otra persona o ajena a esta obra");
    db.dirty(b.workId());
    db.audit(create ? "INSTANCE_CREATED" : "INSTANCE_UPDATED", id);
    return db.one("SELECT * FROM bf_instance WHERE id=:id", d);
  }
}
