package org.biblioframe.administration;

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
@RequestMapping("/api/admin/content")
@PreAuthorize("hasRole('ADMIN')")
public class PublicContentController {
  private final Db db;

  public PublicContentController(Db db) {
    this.db = db;
  }

  @GetMapping("/pages")
  public Object pages() {
    return db.list("SELECT * FROM library_page ORDER BY section", p());
  }

  public record Page(
      @NotNull @Pattern(regexp = "ABOUT|SERVICES|STAFF|NEWS") String section,
      @NotBlank @Size(max = 200) String title,
      @NotBlank @Size(max = 20000) String body) {}

  @PostMapping("/pages")
  @Transactional
  public void save(@Valid @RequestBody Page b) {
    db.update(
        "INSERT INTO library_page(section,title,body) VALUES (:s,:t,:b) ON CONFLICT(section) DO"
            + " UPDATE SET title=excluded.title,body=excluded.body,updated_at=now()",
        p("s", b.section(), "t", b.title(), "b", b.body()));
    db.audit("PUBLIC_PAGE_SAVED", b.section());
  }

  @GetMapping("/suggestions")
  public Object suggestions() {
    return db.list("SELECT * FROM suggestion ORDER BY created_at DESC LIMIT 1000", p());
  }

  public record Status(@NotNull @Pattern(regexp = "REVIEWED|CLOSED") String status) {}

  @PostMapping("/suggestions/{id}/status")
  @Transactional
  public void status(@PathVariable UUID id, @Valid @RequestBody Status b) {
    Problem.require(
        db.update("UPDATE suggestion SET status=:s WHERE id=:id", p("id", id, "s", b.status()))
            == 1,
        "Sugerencia inexistente");
    db.audit("SUGGESTION_" + b.status(), id);
  }
}
