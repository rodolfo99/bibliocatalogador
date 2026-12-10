package org.biblioframe.catalog;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/catalog/workflow")
@PreAuthorize("hasAnyRole('ADMIN','ANALYSIS')")
public class CatalogWorkflowController {
  private final Db db;

  public CatalogWorkflowController(Db db) {
    this.db = db;
  }

  @GetMapping("/tasks")
  public Object tasks() {
    return db.list(
        "SELECT t.*,c.barcode,i.title FROM catalog_task t JOIN bf_item c ON c.id=t.item_id JOIN"
            + " bf_instance i ON i.id=c.instance_id ORDER BY t.updated_at DESC LIMIT 1000",
        p());
  }

  public record Task(
      @NotNull UUID itemId, @Size(max = 80) String assignee, @Size(max = 10000) String notes) {}

  private void analyst(String user) {
    if (user != null && !user.isBlank())
      Problem.require(
          db.count(
                  "SELECT count(*) FROM staff_user u WHERE u.active AND u.username=:u AND"
                      + " EXISTS(SELECT 1 FROM staff_role r WHERE r.user_id=u.id AND r.role IN"
                      + " ('ADMIN','ANALYSIS'))",
                  p("u", user))
              == 1,
          "Analista inexistente o sin permiso");
  }

  @PostMapping("/tasks")
  @Transactional
  public Object task(@Valid @RequestBody Task b) {
    analyst(b.assignee());
    UUID id = UUID.randomUUID();
    boolean assigned = b.assignee() != null && !b.assignee().isBlank();
    db.update(
        "INSERT INTO catalog_task(id,item_id,assignee,status,notes) VALUES (:id,:i,:a,:s,:n)",
        p(
            "id",
            id,
            "i",
            b.itemId(),
            "a",
            assigned ? b.assignee() : null,
            "s",
            assigned ? "ASSIGNED" : "RECEIVED",
            "n",
            b.notes() == null ? "" : b.notes()));
    db.audit("CATALOG_RECEIVED", id);
    return p("id", id);
  }

  public record Change(
      @NotNull @Pattern(regexp = "ASSIGNED|CATALOGUED|LABELED|DISPATCHED|CANCELLED") String status,
      @Size(max = 80) String assignee) {}

  @PostMapping("/tasks/{id}/status")
  @Transactional
  public void change(@PathVariable UUID id, @Valid @RequestBody Change b) {
    var t = db.one("SELECT * FROM catalog_task WHERE id=:id FOR UPDATE", p("id", id));
    String old = t.get("status").toString();
    Problem.require(!Set.of("DISPATCHED", "CANCELLED").contains(old), "Proceso cerrado");
    Object assignee = t.get("assignee");
    if (b.status().equals("ASSIGNED")) {
      Actor.allowed(Actor.role("ADMIN") || assignee == null || assignee.equals(Actor.name()));
      analyst(b.assignee());
      Problem.require(b.assignee() != null && !b.assignee().isBlank(), "Seleccione analista");
      assignee = b.assignee();
    } else {
      Actor.allowed(Actor.role("ADMIN") || Objects.equals(assignee, Actor.name()));
      Problem.require(
          b.status().equals("CANCELLED")
              || old.equals("ASSIGNED") && b.status().equals("CATALOGUED")
              || old.equals("CATALOGUED") && b.status().equals("LABELED")
              || old.equals("LABELED") && b.status().equals("DISPATCHED"),
          "Complete las etapas anteriores");
    }
    db.update(
        "UPDATE catalog_task SET status=:s,assignee=:a,updated_at=now() WHERE id=:id",
        p("id", id, "s", b.status(), "a", assignee));
    db.audit("CATALOG_" + b.status(), id);
  }

  @GetMapping("/extensions")
  public Object extensions() {
    return db.list(
        "SELECT e.*,w.title FROM catalog_extension e JOIN bf_work w ON w.id=e.work_id ORDER BY"
            + " w.title LIMIT 1000",
        p());
  }

  public record Extension(
      @NotNull UUID workId,
      @NotNull @Pattern(regexp = "BOOK|SERIAL|THESIS|MAP|AUDIO|VIDEO|COMPUTER|OTHER")
          String material,
      @Size(max = 500) String series,
      @Size(max = 30) String issn,
      UUID parentWorkId,
      @Size(max = 20000) String notes) {}

  @PostMapping("/extensions")
  @Transactional
  public Object extension(@Valid @RequestBody Extension b) {
    Problem.require(!b.workId().equals(b.parentWorkId()), "La obra no puede ser parte de sí misma");
    db.one("SELECT id FROM bf_work WHERE id=:id FOR UPDATE", p("id", b.workId()));
    if (b.parentWorkId() != null)
      Problem.require(
          db.count(
                  "WITH RECURSIVE parents(id) AS(SELECT :parent UNION SELECT e.parent_work_id FROM"
                      + " catalog_extension e JOIN parents p ON e.work_id=p.id WHERE"
                      + " e.parent_work_id IS NOT NULL) SELECT count(*) FROM parents WHERE"
                      + " id=:work",
                  p("parent", b.parentWorkId(), "work", b.workId()))
              == 0,
          "Relación circular");
    db.update(
        "INSERT INTO catalog_extension(work_id,material,series,issn,parent_work_id,notes) VALUES"
            + " (:w,:m,:s,:i,:p,:n) ON CONFLICT(work_id) DO UPDATE SET"
            + " material=excluded.material,series=excluded.series,issn=excluded.issn,parent_work_id=excluded.parent_work_id,notes=excluded.notes",
        p(
            "w",
            b.workId(),
            "m",
            b.material(),
            "s",
            b.series() == null ? "" : b.series(),
            "i",
            b.issn() == null ? "" : b.issn(),
            "p",
            b.parentWorkId(),
            "n",
            b.notes() == null ? "" : b.notes()));
    db.dirty(b.workId());
    db.audit("CATALOG_EXTENSION", b.workId());
    return p("id", b.workId());
  }

  @GetMapping("/templates")
  public Object templates() {
    return db.list("SELECT * FROM capture_template ORDER BY name", p());
  }

  public record Template(
      @NotBlank @Size(max = 200) String name,
      @NotNull @Pattern(regexp = "BOOK|SERIAL|THESIS|MAP|AUDIO|VIDEO|COMPUTER|OTHER")
          String material,
      @NotNull @Pattern(regexp = "[a-z]{3}") String language,
      @NotNull @Pattern(regexp = "DDC|LCC|LOCAL") String classificationScheme,
      @Size(max = 10000) String notes) {}

  @PostMapping("/templates")
  @Transactional
  public Object template(@Valid @RequestBody Template b) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO capture_template(id,name,material,language,classification_scheme,notes) VALUES"
            + " (:id,:n,:m,:l,:c,:t)",
        p(
            "id",
            id,
            "n",
            b.name(),
            "m",
            b.material(),
            "l",
            b.language(),
            "c",
            b.classificationScheme(),
            "t",
            b.notes() == null ? "" : b.notes()));
    db.audit("TEMPLATE_CREATED", id);
    return p("id", id);
  }

  public record Merge(@NotNull UUID sourceId, @NotNull UUID targetId) {}

  @PostMapping("/merge-authorities")
  @Transactional
  public void merge(@Valid @RequestBody Merge b) {
    Problem.require(!b.sourceId().equals(b.targetId()), "Seleccione autoridades diferentes");
    var ids = new ArrayList<>(List.of(b.sourceId(), b.targetId()));
    ids.sort(Comparator.naturalOrder());
    for (var id : ids) db.one("SELECT id FROM bf_authority WHERE id=:id FOR UPDATE", p("id", id));
    var source = db.one("SELECT kind FROM bf_authority WHERE id=:id", p("id", b.sourceId()));
    var target = db.one("SELECT kind FROM bf_authority WHERE id=:id", p("id", b.targetId()));
    Problem.require(
        source.get("kind").equals(target.get("kind")), "Tipos de autoridad incompatibles");
    var affected =
        db.list(
            "SELECT work_id FROM bf_contribution WHERE authority_id=:s UNION SELECT work_id FROM"
                + " bf_subject WHERE authority_id=:s",
            p("s", b.sourceId()));
    for (var r : affected)
      db.one("SELECT id FROM bf_work WHERE id=:id FOR UPDATE", p("id", r.get("workId")));
    db.update(
        "INSERT INTO bf_contribution(work_id,authority_id,role) SELECT work_id,:t,role FROM"
            + " bf_contribution WHERE authority_id=:s ON CONFLICT DO NOTHING",
        p("s", b.sourceId(), "t", b.targetId()));
    db.update(
        "INSERT INTO bf_subject(work_id,authority_id) SELECT work_id,:t FROM bf_subject WHERE"
            + " authority_id=:s ON CONFLICT DO NOTHING",
        p("s", b.sourceId(), "t", b.targetId()));
    db.update("DELETE FROM bf_contribution WHERE authority_id=:s", p("s", b.sourceId()));
    db.update("DELETE FROM bf_subject WHERE authority_id=:s", p("s", b.sourceId()));
    db.update("DELETE FROM bf_authority WHERE id=:s", p("s", b.sourceId()));
    for (var r : affected) {
      db.one("SELECT refresh_work_search(:id)", p("id", r.get("workId")));
      db.dirty(Db.uuid(r.get("workId")));
    }
    db.audit("AUTHORITY_MERGED", b.sourceId() + ":" + b.targetId());
  }

  @PostMapping("/reindex")
  @Transactional
  public Object reindex() {
    var rows = db.list("SELECT id FROM bf_work ORDER BY id", p());
    for (var r : rows) {
      db.one("SELECT refresh_work_search(:id)", p("id", r.get("id")));
      db.dirty(Db.uuid(r.get("id")));
    }
    db.audit("CATALOG_REINDEXED", rows.size());
    return p("count", rows.size());
  }
}
