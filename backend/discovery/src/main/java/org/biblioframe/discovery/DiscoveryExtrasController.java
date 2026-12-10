package org.biblioframe.discovery;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public")
public class DiscoveryExtrasController {
  private final Db db;
  private final java.util.concurrent.ConcurrentHashMap<String, Long> suggestionTimes =
      new java.util.concurrent.ConcurrentHashMap<>();

  public DiscoveryExtrasController(Db db) {
    this.db = db;
  }

  @GetMapping("/pages")
  public Object pages() {
    return db.list("SELECT * FROM library_page ORDER BY section", p());
  }

  @GetMapping("/facets")
  public Object facets() {
    return p(
        "libraries",
        db.list("SELECT id,name FROM library ORDER BY name", p()),
        "materials",
        db.list(
            "SELECT coalesce(e.material,'BOOK') AS name,count(*) AS total FROM bf_work w LEFT JOIN"
                + " catalog_extension e ON e.work_id=w.id WHERE w.status='PUBLISHED' GROUP BY"
                + " coalesce(e.material,'BOOK') ORDER BY name",
            p()),
        "languages",
        db.list(
            "SELECT language AS name,count(*) AS total FROM bf_work WHERE status='PUBLISHED' GROUP"
                + " BY language ORDER BY language",
            p()));
  }

  @GetMapping("/browse")
  public Object browse(
      @RequestParam(defaultValue = "TOPIC") String kind,
      @RequestParam(defaultValue = "") String prefix) {
    if (!Set.of("TOPIC", "PERSON", "ORGANIZATION").contains(kind) || prefix.length() > 100)
      throw new Problem(400, "Tipo o prefijo inválido");
    return db.list(
        "SELECT a.id,a.label,a.kind FROM bf_authority a WHERE a.kind=:k AND a.label ILIKE :q AND"
            + " (EXISTS(SELECT 1 FROM bf_subject s JOIN bf_work w ON w.id=s.work_id WHERE"
            + " s.authority_id=a.id AND w.status='PUBLISHED') OR EXISTS(SELECT 1 FROM"
            + " bf_contribution c JOIN bf_work w ON w.id=c.work_id WHERE c.authority_id=a.id AND"
            + " w.status='PUBLISHED')) ORDER BY a.label LIMIT 100",
        p("k", kind, "q", prefix + "%"));
  }

  @GetMapping("/catalog/{id}/related")
  public Object related(@PathVariable UUID id) {
    return db.list(
        "SELECT DISTINCT w.id,w.title FROM bf_work w WHERE w.status='PUBLISHED' AND w.id<>:id AND"
            + " (EXISTS(SELECT 1 FROM bf_subject a JOIN bf_subject b ON"
            + " b.authority_id=a.authority_id WHERE a.work_id=:id AND b.work_id=w.id) OR"
            + " EXISTS(SELECT 1 FROM bf_contribution a JOIN bf_contribution b ON"
            + " b.authority_id=a.authority_id WHERE a.work_id=:id AND b.work_id=w.id)) ORDER BY"
            + " w.title LIMIT 10",
        p("id", id));
  }

  public record Suggestion(
      @NotBlank @Size(max = 2000) String body, @Email @Size(max = 200) String email) {}

  @PostMapping("/suggestions")
  @Transactional
  public Object suggestion(
      @Valid @RequestBody Suggestion b, jakarta.servlet.http.HttpServletRequest request) {
    long now = System.currentTimeMillis();
    String key = request.getRemoteAddr();
    if (suggestionTimes.size() > 10000)
      suggestionTimes.entrySet().removeIf(e -> now - e.getValue() > 60000);
    if (suggestionTimes.size() > 10000) throw new Problem(429, "Intente más tarde");
    var previous = suggestionTimes.putIfAbsent(key, now);
    if (previous != null) {
      if (now - previous < 60000)
        throw new Problem(429, "Espere un minuto antes de enviar otra sugerencia");
      suggestionTimes.replace(key, previous, now);
    }
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO suggestion(id,body,email) VALUES (:id,:b,:e)",
        p("id", id, "b", b.body(), "e", b.email() == null ? "" : b.email()));
    return p("id", id);
  }
}
