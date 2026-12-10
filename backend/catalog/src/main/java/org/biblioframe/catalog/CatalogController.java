package org.biblioframe.catalog;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/catalog")
@PreAuthorize("hasAnyRole('ADMIN','ANALYSIS')")
public class CatalogController {
  private final Db db;
  private final CatalogService catalog;

  public CatalogController(Db db, CatalogService catalog) {
    this.db = db;
    this.catalog = catalog;
  }

  @GetMapping("/works")
  public Map<String, Object> works(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    String where = " FROM bf_work WHERE (:q='' OR title ILIKE :like)";
    return db.page(
        "SELECT id,title,language,status,version,classification"
            + where
            + " ORDER BY updated_at DESC,id",
        "SELECT count(*)" + where,
        p("q", q, "like", "%" + q + "%"),
        page,
        size);
  }

  @GetMapping("/works/{id}")
  public Map<String, Object> work(@PathVariable UUID id) {
    return catalog.detail(id);
  }

  @PostMapping("/works")
  public Map<String, Object> create(@Valid @RequestBody CatalogService.Work b) {
    return catalog.save(null, b);
  }

  @PutMapping("/works/{id}")
  public Map<String, Object> update(
      @PathVariable UUID id, @Valid @RequestBody CatalogService.Work b) {
    return catalog.save(id, b);
  }

  @PostMapping("/instances")
  public Map<String, Object> instance(@Valid @RequestBody CatalogService.Instance b) {
    return catalog.instance(null, b);
  }

  @PutMapping("/instances/{id}")
  public Map<String, Object> instanceUpdate(
      @PathVariable UUID id, @Valid @RequestBody CatalogService.Instance b) {
    return catalog.instance(id, b);
  }

  @GetMapping("/authorities")
  public Map<String, Object> authorities(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "50") int size) {
    return db.page(
        "SELECT * FROM bf_authority WHERE label ILIKE :q ORDER BY label,id",
        "SELECT count(*) FROM bf_authority WHERE label ILIKE :q",
        p("q", "%" + q + "%"),
        page,
        size);
  }

  public record Authority(
      @NotBlank @Size(max = 500) String label,
      @NotNull @Pattern(regexp = "PERSON|ORGANIZATION|TOPIC") String kind,
      @Size(max = 2000) String externalUri,
      @Min(0) int version) {}

  @PostMapping("/authorities")
  @Transactional
  public Map<String, Object> authority(@Valid @RequestBody Authority b) {
    return saveAuthority(null, b);
  }

  @PutMapping("/authorities/{id}")
  @Transactional
  public Map<String, Object> updateAuthority(
      @PathVariable UUID id, @Valid @RequestBody Authority b) {
    return saveAuthority(id, b);
  }

  private Map<String, Object> saveAuthority(UUID id, Authority b) {
    String uri = b.externalUri() == null ? "" : b.externalUri().strip();
    if (!uri.isEmpty() && !(uri.startsWith("https://") || uri.startsWith("http://")))
      throw new Problem(400, "La URI debe usar HTTP o HTTPS");
    boolean create = id == null;
    if (create) id = UUID.randomUUID();
    var data =
        p("id", id, "label", b.label().strip(), "kind", b.kind(), "uri", uri, "v", b.version());
    if (create)
      db.update(
          "INSERT INTO bf_authority(id,label,kind,external_uri) VALUES (:id,:label,:kind,:uri)",
          data);
    else {
      var old = db.one("SELECT kind FROM bf_authority WHERE id=:id", data);
      Problem.require(
          old.get("kind").equals(b.kind()),
          "El tipo de una autoridad no se cambia; cree otra autoridad.");
      Problem.require(
          db.update(
                  "UPDATE bf_authority SET label=:label,external_uri=:uri,version=version+1 WHERE"
                      + " id=:id AND version=:v",
                  data)
              == 1,
          "La autoridad cambió. Recargue.");
      for (var row :
          db.list(
              "SELECT work_id FROM bf_contribution WHERE authority_id=:id UNION SELECT work_id FROM"
                  + " bf_subject WHERE authority_id=:id",
              data)) {
        UUID wid = Db.uuid(row.get("workId"));
        db.one("SELECT refresh_work_search(:id)", p("id", wid));
        db.dirty(wid);
      }
    }
    db.audit("AUTHORITY_SAVED", id);
    return db.one("SELECT * FROM bf_authority WHERE id=:id", data);
  }
}
