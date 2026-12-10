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
@RequestMapping("/api/admin/reference")
@PreAuthorize("hasRole('ADMIN')")
public class ReferenceAdminController {
  private final Db db;

  public ReferenceAdminController(Db db) {
    this.db = db;
  }

  @GetMapping
  public Object list(@RequestParam(defaultValue = "") String kind) {
    return db.list(
        "SELECT * FROM reference_entry WHERE (:k='' OR kind=:k) ORDER BY kind,name LIMIT 1000",
        p("k", kind));
  }

  public record Entry(
      @NotNull @Pattern(regexp = "SCHOOL|PROGRAM|COLLECTION|PUBLISHER|DONOR") String kind,
      @NotBlank @Size(max = 60) String code,
      @NotBlank @Size(max = 300) String name,
      UUID libraryId,
      UUID parentId,
      boolean active) {}

  @PostMapping
  @Transactional
  public Object add(@Valid @RequestBody Entry b) {
    return save(UUID.randomUUID(), b, true);
  }

  @PutMapping("/{id}")
  @Transactional
  public Object edit(@PathVariable UUID id, @Valid @RequestBody Entry b) {
    return save(id, b, false);
  }

  private Object save(UUID id, Entry b, boolean create) {
    var d =
        p(
            "id",
            id,
            "k",
            b.kind(),
            "c",
            b.code(),
            "n",
            b.name(),
            "l",
            b.libraryId(),
            "p",
            b.parentId(),
            "a",
            b.active());
    if (create)
      db.update(
          "INSERT INTO reference_entry(id,kind,code,name,library_id,parent_id,active) VALUES"
              + " (:id,:k,:c,:n,:l,:p,:a)",
          d);
    else
      Problem.require(
          db.update(
                  "UPDATE reference_entry SET code=:c,name=:n,library_id=:l,parent_id=:p,active=:a"
                      + " WHERE id=:id AND kind=:k",
                  d)
              == 1,
          "Registro no encontrado o tipo distinto");
    db.audit("REFERENCE_SAVED", id);
    return p("id", id);
  }
}
