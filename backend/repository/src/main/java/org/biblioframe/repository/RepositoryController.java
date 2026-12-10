package org.biblioframe.repository;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/repository")
@PreAuthorize("hasAnyRole('ADMIN','REPOSITORY','REPOSITORY_REVIEW')")
public class RepositoryController {
  private final RepositoryService s;
  private final Db db;

  public RepositoryController(RepositoryService s, Db db) {
    this.s = s;
    this.db = db;
  }

  @GetMapping("/collections")
  public Object collections() {
    return s.collections();
  }

  public record Collection(
      @NotBlank @Size(max = 200) String name, @Size(max = 20000) String description) {}

  @PostMapping("/collections")
  @PreAuthorize("hasRole('ADMIN')")
  @Transactional
  public Object collection(@Valid @RequestBody Collection b) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO repository_collection(id,name,description,created_by) VALUES (:id,:n,:d,:u)",
        p(
            "id",
            id,
            "n",
            b.name(),
            "d",
            b.description() == null ? "" : b.description(),
            "u",
            Actor.name()));
    db.audit("REPOSITORY_COLLECTION_CREATED", id);
    return p("id", id);
  }

  @GetMapping("/collections/{id}/members")
  public Object members(@PathVariable UUID id) {
    Actor.allowed(s.permission(id, "REVIEW"));
    return db.list(
        "SELECT m.*,u.username,u.display_name FROM repository_member m JOIN staff_user u ON"
            + " u.id=m.user_id WHERE m.collection_id=:id ORDER BY u.username",
        p("id", id));
  }

  public record Member(
      @NotNull UUID userId,
      @NotNull @Pattern(regexp = "READ|DEPOSIT|REVIEW|NONE") String permission) {}

  @PutMapping("/collections/{id}/members")
  @PreAuthorize("hasRole('ADMIN')")
  @Transactional
  public void member(@PathVariable UUID id, @Valid @RequestBody Member b) {
    db.one("SELECT id FROM repository_collection WHERE id=:id", p("id", id));
    if (b.permission().equals("NONE"))
      db.update(
          "DELETE FROM repository_member WHERE collection_id=:c AND user_id=:u",
          p("c", id, "u", b.userId()));
    else
      db.update(
          "INSERT INTO repository_member(collection_id,user_id,permission) VALUES (:c,:u,:p) ON"
              + " CONFLICT(collection_id,user_id) DO UPDATE SET permission=excluded.permission",
          p("c", id, "u", b.userId(), "p", b.permission()));
    db.audit("REPOSITORY_PERMISSION_CHANGED", id + ":" + b.userId());
  }

  @GetMapping("/deposits")
  public Object list(
      @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page) {
    return s.list(q, page);
  }

  @GetMapping("/deposits/{id}")
  public Object detail(@PathVariable UUID id) {
    return s.detail(id);
  }

  @PostMapping("/deposits")
  public Object add(@Valid @RequestBody RepositoryService.Deposit b) {
    return s.save(null, b);
  }

  @PutMapping("/deposits/{id}")
  public Object save(@PathVariable UUID id, @Valid @RequestBody RepositoryService.Deposit b) {
    return s.save(id, b);
  }

  @PostMapping("/deposits/{id}/files")
  public Object upload(@PathVariable UUID id, @RequestParam MultipartFile file) throws IOException {
    return s.upload(id, file);
  }

  public record Transition(@NotBlank String action, @NotNull @Size(max = 2000) String comment) {}

  @PostMapping("/deposits/{id}/transition")
  public Object transition(@PathVariable UUID id, @Valid @RequestBody Transition b) {
    return s.transition(id, b.action(), b.comment());
  }

  @GetMapping("/files/{id}")
  public ResponseEntity<Resource> download(@PathVariable UUID id) {
    return s.download(id, false);
  }
}
