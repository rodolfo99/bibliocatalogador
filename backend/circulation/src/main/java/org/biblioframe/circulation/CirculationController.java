package org.biblioframe.circulation;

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
@RequestMapping("/api/circulation")
@PreAuthorize("hasAnyRole('ADMIN','LOANS')")
public class CirculationController {
  private final Db db;
  private final CirculationService circulation;

  public CirculationController(Db db, CirculationService circulation) {
    this.db = db;
    this.circulation = circulation;
  }

  public record Reader(
      @NotBlank @Size(max = 80) String cardNumber,
      @NotBlank @Size(max = 250) String fullName,
      @Email @Size(max = 254) String email,
      boolean active,
      @NotNull LocalDate expiresOn,
      @Min(0) int version) {}

  @GetMapping("/patrons")
  public Map<String, Object> patrons(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    String where = " FROM patron WHERE (full_name ILIKE :q OR card_number ILIKE :q)";
    return db.page(
        "SELECT"
            + " id,card_number,full_name,email,active,expires_on,version,profile_id,school_id,program_id"
            + where
            + " ORDER BY full_name,id",
        "SELECT count(*)" + where,
        p("q", "%" + q + "%"),
        page,
        size);
  }

  @PostMapping("/patrons")
  @Transactional
  public Map<String, Object> addPatron(@Valid @RequestBody Reader b) {
    return save(null, b);
  }

  @PutMapping("/patrons/{id}")
  @Transactional
  public Map<String, Object> updatePatron(@PathVariable UUID id, @Valid @RequestBody Reader b) {
    return save(id, b);
  }

  private Map<String, Object> save(UUID id, Reader b) {
    boolean create = id == null;
    if (create) id = UUID.randomUUID();
    var d =
        p(
            "id",
            id,
            "card",
            b.cardNumber().strip(),
            "name",
            b.fullName().strip(),
            "email",
            b.email() == null ? "" : b.email(),
            "active",
            b.active(),
            "expires",
            b.expiresOn(),
            "v",
            b.version());
    if (create)
      db.update(
          "INSERT INTO patron(id,card_number,full_name,email,active,expires_on) VALUES"
              + " (:id,:card,:name,:email,:active,:expires)",
          d);
    else
      Problem.require(
          db.update(
                  "UPDATE patron SET"
                      + " card_number=:card,full_name=:name,email=:email,active=:active,expires_on=:expires,version=version+1"
                      + " WHERE id=:id AND version=:v",
                  d)
              == 1,
          "El lector cambió. Recargue.");
    db.audit("PATRON_SAVED", id);
    return db.one(
        "SELECT"
            + " id,card_number,full_name,email,active,expires_on,version,profile_id,school_id,program_id"
            + " FROM patron WHERE id=:id",
        d);
  }

  @GetMapping("/loans")
  public Map<String, Object> loans(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "false") boolean history,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    String from =
        " FROM loan a JOIN patron p ON p.id=a.patron_id JOIN bf_item c ON c.id=a.item_id JOIN"
            + " bf_instance i ON i.id=c.instance_id WHERE (:history OR a.returned_at IS NULL) AND"
            + " (p.full_name ILIKE :q OR p.card_number ILIKE :q OR c.barcode ILIKE :q OR i.title"
            + " ILIKE :q)";
    return db.page(
        "SELECT a.*,p.full_name,p.card_number,c.barcode,i.title,(a.returned_at IS NULL AND"
            + " a.due_on<CURRENT_DATE) AS overdue"
            + from
            + " ORDER BY a.checked_out_at DESC,a.id",
        "SELECT count(*)" + from,
        p("q", "%" + q + "%", "history", history),
        page,
        size);
  }

  public record Checkout(@NotNull UUID patronId, @NotBlank @Size(max = 100) String barcode) {}

  @PostMapping("/loans")
  public Map<String, Object> checkout(@Valid @RequestBody Checkout b, Principal user) {
    return circulation.checkout(b.patronId(), b.barcode(), user.getName());
  }

  @PostMapping("/loans/{id}/return")
  public Map<String, Object> giveBack(@PathVariable UUID id) {
    return circulation.giveBack(id);
  }

  @PostMapping("/loans/{id}/renew")
  public Map<String, Object> renew(@PathVariable UUID id) {
    return circulation.renew(id);
  }

  public record Settlement(@NotNull @Pattern(regexp = "PAID|WAIVED") String resolution) {}

  @PostMapping("/loans/{id}/fine")
  public void settle(@PathVariable UUID id, @Valid @RequestBody Settlement body) {
    circulation.settle(id, body.resolution());
  }

  public record Reservation(@NotNull UUID patronId, @NotNull UUID workId) {}

  @PostMapping("/reservations")
  public Map<String, Object> reserve(@Valid @RequestBody Reservation b) {
    return circulation.reserve(b.patronId(), b.workId());
  }

  @PostMapping("/reservations/{id}/cancel")
  public void cancel(@PathVariable UUID id) {
    circulation.cancel(id);
  }

  @GetMapping("/reservations")
  public Map<String, Object> reservations(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return db.page(
        "SELECT r.*,p.full_name,w.title FROM reservation r JOIN patron p ON p.id=r.patron_id JOIN"
            + " bf_work w ON w.id=r.work_id WHERE r.status='WAITING' ORDER BY r.created_at,r.id",
        "SELECT count(*) FROM reservation WHERE status='WAITING'",
        p(),
        page,
        size);
  }
}
