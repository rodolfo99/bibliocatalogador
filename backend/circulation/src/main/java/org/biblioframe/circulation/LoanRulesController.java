package org.biblioframe.circulation;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/circulation/rules")
@PreAuthorize("hasAnyRole('ADMIN','LOANS')")
public class LoanRulesController {
  private final Db db;
  private final CirculationService loans;

  public LoanRulesController(Db db, CirculationService loans) {
    this.db = db;
    this.loans = loans;
  }

  @GetMapping("/profiles")
  public Object profiles() {
    return db.list("SELECT * FROM patron_profile ORDER BY name", p());
  }

  public record Profile(
      @NotBlank @Size(max = 150) String name,
      @Min(1) @Max(365) int loanDays,
      @Min(1) @Max(100) int maxLoans,
      @Min(0) @Max(20) int maxRenewals,
      @NotNull @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal finePerDay) {}

  @PostMapping("/profiles")
  @Transactional
  public Object profile(@Valid @RequestBody Profile b) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO patron_profile(id,name,loan_days,max_loans,max_renewals,fine_per_day) VALUES"
            + " (:id,:n,:d,:l,:r,:f)",
        p(
            "id",
            id,
            "n",
            b.name(),
            "d",
            b.loanDays(),
            "l",
            b.maxLoans(),
            "r",
            b.maxRenewals(),
            "f",
            b.finePerDay()));
    db.audit("PROFILE_CREATED", id);
    return p("id", id);
  }

  public record Membership(@NotNull UUID patronId, UUID profileId, UUID schoolId, UUID programId) {}

  @PostMapping("/memberships")
  @Transactional
  public void membership(@Valid @RequestBody Membership b) {
    Problem.require(
        db.update(
                "UPDATE patron SET profile_id=:p,school_id=:s,program_id=:c,version=version+1 WHERE"
                    + " id=:id",
                p("id", b.patronId(), "p", b.profileId(), "s", b.schoolId(), "c", b.programId()))
            == 1,
        "Lector inexistente");
    db.audit("PATRON_MEMBERSHIP", b.patronId());
  }

  @GetMapping("/calendar")
  public Object calendar() {
    return db.list(
        "SELECT c.*,l.name AS library FROM library_calendar c JOIN library l ON l.id=c.library_id"
            + " ORDER BY day DESC LIMIT 1000",
        p());
  }

  public record ClosedDay(
      @NotNull UUID libraryId, @NotNull LocalDate day, @NotBlank @Size(max = 200) String reason) {}

  @PostMapping("/calendar")
  @Transactional
  public void day(@Valid @RequestBody ClosedDay b) {
    db.update(
        "INSERT INTO library_calendar(library_id,day,reason) VALUES (:l,:d,:r) ON"
            + " CONFLICT(library_id,day) DO UPDATE SET reason=excluded.reason",
        p("l", b.libraryId(), "d", b.day(), "r", b.reason()));
    db.audit("CALENDAR_UPDATED", b.day());
  }

  @DeleteMapping("/calendar/{library}/{day}")
  @Transactional
  public void removeDay(@PathVariable UUID library, @PathVariable LocalDate day) {
    db.update(
        "DELETE FROM library_calendar WHERE library_id=:l AND day=:d", p("l", library, "d", day));
    db.audit("CALENDAR_REMOVED", day);
  }

  @GetMapping("/restrictions")
  public Object restrictions() {
    return db.list(
        "SELECT r.*,w.title,l.name AS library FROM loan_restriction r LEFT JOIN bf_work w ON"
            + " w.id=r.work_id LEFT JOIN library l ON l.id=r.library_id ORDER BY starts_on DESC",
        p());
  }

  public record Restriction(
      UUID libraryId,
      UUID workId,
      @NotNull LocalDate startsOn,
      @NotNull LocalDate endsOn,
      @NotBlank @Size(max = 500) String reason) {}

  @PostMapping("/restrictions")
  @Transactional
  public Object restriction(@Valid @RequestBody Restriction b) {
    Problem.require(b.libraryId() != null || b.workId() != null, "Seleccione biblioteca u obra");
    Problem.require(!b.endsOn().isBefore(b.startsOn()), "Intervalo inválido");
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO loan_restriction(id,library_id,work_id,starts_on,ends_on,reason) VALUES"
            + " (:id,:l,:w,:s,:e,:r)",
        p(
            "id",
            id,
            "l",
            b.libraryId(),
            "w",
            b.workId(),
            "s",
            b.startsOn(),
            "e",
            b.endsOn(),
            "r",
            b.reason()));
    db.audit("LOAN_RESTRICTION", id);
    return p("id", id);
  }

  public record SpecialLoan(
      @NotNull UUID patronId,
      @NotBlank @Size(max = 100) String barcode,
      @NotNull @Pattern(regexp = "ROOM|INTERLIBRARY") String kind,
      @Size(max = 300) String partner) {}

  @PostMapping("/special-loans")
  @Transactional
  public Object special(@Valid @RequestBody SpecialLoan b) {
    Problem.require(
        !b.kind().equals("INTERLIBRARY") || b.partner() != null && !b.partner().isBlank(),
        "Indique la institución receptora");
    var r = loans.checkout(b.patronId(), b.barcode(), Actor.name());
    db.update(
        "UPDATE loan SET kind=:k,partner=:p,due_on=CASE WHEN :k='ROOM' THEN CURRENT_DATE ELSE"
            + " due_on END WHERE id=:id",
        p("id", r.get("id"), "k", b.kind(), "p", b.partner() == null ? "" : b.partner()));
    return db.one("SELECT * FROM loan WHERE id=:id", p("id", r.get("id")));
  }

  @PostMapping("/certificates/{patron}")
  @Transactional
  public Object certificate(@PathVariable UUID patron) {
    var r = db.one("SELECT * FROM patron WHERE id=:id FOR UPDATE", p("id", patron));
    Problem.require(
        db.count(
                "SELECT count(*) FROM loan WHERE patron_id=:id AND (returned_at IS NULL OR (fine>0"
                    + " AND NOT fine_settled))",
                p("id", patron))
            == 0,
        "El lector tiene adeudos");
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO patron_certificate(id,patron_id,actor) VALUES (:id,:p,:a)",
        p("id", id, "p", patron, "a", Actor.name()));
    db.audit("CERTIFICATE_ISSUED", id);
    return p(
        "id",
        id,
        "name",
        r.get("fullName"),
        "cardNumber",
        r.get("cardNumber"),
        "issuedOn",
        LocalDate.now());
  }

  @GetMapping("/certificates")
  public Object certificates() {
    return db.list(
        "SELECT c.*,p.full_name,p.card_number FROM patron_certificate c JOIN patron p ON"
            + " p.id=c.patron_id ORDER BY issued_at DESC LIMIT 500",
        p());
  }

  @GetMapping("/notifications")
  public Object notifications() {
    return db.list(
        "SELECT n.*,p.full_name FROM notification n JOIN patron p ON p.id=n.patron_id ORDER BY"
            + " created_at DESC LIMIT 500",
        p());
  }

  @PostMapping("/notifications/overdue")
  @Transactional
  public Object alerts() {
    int n =
        db.update(
            "INSERT INTO notification(id,patron_id,subject,body) SELECT"
                + " gen_random_uuid(),p.id,'Recordatorio de biblioteca','Tiene préstamos vencidos o"
                + " multas pendientes. Consulte al personal de biblioteca.' FROM patron p WHERE"
                + " p.email<>'' AND EXISTS(SELECT 1 FROM loan l WHERE l.patron_id=p.id AND"
                + " ((l.returned_at IS NULL AND l.due_on<CURRENT_DATE) OR(l.fine>0 AND NOT"
                + " l.fine_settled))) AND NOT EXISTS(SELECT 1 FROM notification n WHERE"
                + " n.patron_id=p.id AND n.created_at::date=CURRENT_DATE)",
            p());
    db.audit("ALERTS_QUEUED", n);
    return p("queued", n);
  }
}
