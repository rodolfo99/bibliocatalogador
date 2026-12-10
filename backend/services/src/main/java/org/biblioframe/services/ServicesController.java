package org.biblioframe.services;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.LocalDate;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/services")
@PreAuthorize("hasAnyRole('ADMIN','SERVICES')")
public class ServicesController {
  private final Db db;

  public ServicesController(Db db) {
    this.db = db;
  }

  public record Entry(
      @NotNull UUID libraryId,
      @NotNull @Pattern(regexp = "VISIT|REFERENCE|COMPUTER|ROOM") String kind,
      @Min(1) @Max(10000) int quantity,
      @NotNull @PastOrPresent LocalDate serviceOn,
      @Size(max = 1000) String notes) {}

  @PostMapping("/entries")
  @Transactional
  public Map<String, Object> add(@Valid @RequestBody Entry b, Principal actor) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO library_service(id,library_id,kind,quantity,service_on,notes,staff_username)"
            + " VALUES (:id,:l,:k,:q,:d,:n,:s)",
        p(
            "id",
            id,
            "l",
            b.libraryId(),
            "k",
            b.kind(),
            "q",
            b.quantity(),
            "d",
            b.serviceOn(),
            "n",
            b.notes() == null ? "" : b.notes(),
            "s",
            actor.getName()));
    db.audit("SERVICE_RECORDED", id);
    return p("id", id);
  }

  @GetMapping("/entries")
  public Map<String, Object> entries(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return db.page(
        "SELECT s.*,l.name AS library_name FROM library_service s JOIN library l ON"
            + " l.id=s.library_id ORDER BY service_on DESC,s.id",
        "SELECT count(*) FROM library_service",
        p(),
        page,
        size);
  }

  @GetMapping("/summary")
  public List<Map<String, Object>> summary(
      @RequestParam LocalDate from, @RequestParam LocalDate to) {
    if (to.isBefore(from)) throw new Problem(400, "Intervalo de fechas inválido");
    return db.list(
        "SELECT l.name AS library_name,s.kind,sum(quantity) AS total FROM library_service s JOIN"
            + " library l ON l.id=s.library_id WHERE service_on BETWEEN :f AND :t GROUP BY"
            + " l.name,s.kind ORDER BY l.name,s.kind",
        p("f", from, "t", to));
  }
}
