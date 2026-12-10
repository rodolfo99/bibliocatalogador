package org.biblioframe.circulation;

import static org.biblioframe.core.Db.p;

import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Orden de bloqueo uniforme: lector -> obra -> ejemplar -> préstamo. */
@Service
public class CirculationService {
  private final Db db;
  private final Contracts.Inventory inventory;
  private final Contracts.Catalog catalog;

  public CirculationService(Db db, Contracts.Inventory inventory, Contracts.Catalog catalog) {
    this.db = db;
    this.inventory = inventory;
    this.catalog = catalog;
  }

  private Map<String, Object> policy(UUID patronId) {
    var rows =
        db.list(
            "SELECT g.* FROM patron p JOIN patron_profile g ON g.id=p.profile_id WHERE p.id=:id",
            p("id", patronId));
    return rows.isEmpty() ? db.one("SELECT * FROM loan_policy WHERE id=1", p()) : rows.getFirst();
  }

  private LocalDate nextOpen(LocalDate day, UUID library) {
    for (int i = 0; i < 366; i++) {
      if (db.count(
              "SELECT count(*) FROM library_calendar WHERE library_id=:l AND day=:d",
              p("l", library, "d", day))
          == 0) return day;
      day = day.plusDays(1);
    }
    throw new Problem(409, "No hay día abierto en el siguiente año");
  }

  private Map<String, Object> patron(UUID id) {
    return db.one("SELECT * FROM patron WHERE id=:id FOR UPDATE", p("id", id));
  }

  private LocalDate date(Object x) {
    return LocalDate.parse(x.toString().substring(0, 10));
  }

  private void eligible(Map<String, Object> patron) {
    Problem.require(Boolean.TRUE.equals(patron.get("active")), "El lector está bloqueado");
    Problem.require(
        !date(patron.get("expiresOn")).isBefore(LocalDate.now()), "La credencial ha vencido");
    var p = p("id", patron.get("id"));
    Problem.require(
        db.count(
                "SELECT count(*) FROM loan WHERE patron_id=:id AND ((returned_at IS NULL AND"
                    + " due_on<CURRENT_DATE) OR (fine>0 AND NOT fine_settled))",
                p)
            == 0,
        "El lector tiene préstamos vencidos o multas pendientes");
  }

  private UUID workForBarcode(String barcode) {
    return Db.uuid(
        db.one(
                "SELECT i.work_id FROM bf_item c JOIN bf_instance i ON i.id=c.instance_id WHERE"
                    + " c.barcode=:b",
                p("b", barcode))
            .get("workId"));
  }

  private List<Map<String, Object>> queue(UUID work) {
    return db.list(
        "SELECT r.* FROM reservation r JOIN patron p ON p.id=r.patron_id WHERE r.work_id=:w AND"
            + " r.status='WAITING' AND p.active AND p.expires_on>=CURRENT_DATE ORDER BY"
            + " r.created_at,r.id",
        p("w", work));
  }

  @Transactional
  public Map<String, Object> checkout(UUID patronId, String barcode, String actor) {
    var reader = patron(patronId);
    eligible(reader);
    UUID work = workForBarcode(barcode);
    catalog.lockWork(work);
    var copy = inventory.lock(barcode);
    Problem.require(
        db.count("SELECT count(*) FROM bf_work WHERE id=:id AND status='PUBLISHED'", p("id", work))
            == 1,
        "La obra debe estar publicada");
    var policy = policy(patronId);
    Problem.require(
        db.count(
                "SELECT count(*) FROM loan WHERE patron_id=:id AND returned_at IS NULL",
                p("id", patronId))
            < ((Number) policy.get("maxLoans")).intValue(),
        "El lector alcanzó su límite de préstamos");
    var queue = queue(work);
    Problem.require(
        queue.isEmpty() || Db.uuid(queue.getFirst().get("patronId")).equals(patronId),
        "Existe una reserva anterior para otro lector");
    Problem.require(
        db.count(
                "SELECT count(*) FROM loan_restriction WHERE CURRENT_DATE BETWEEN starts_on AND"
                    + " ends_on AND (library_id IS NULL OR library_id=:l) AND (work_id IS NULL OR"
                    + " work_id=:w)",
                p("l", copy.libraryId(), "w", work))
            == 0,
        "El material tiene una restricción temporal de préstamo");
    inventory.loan(copy);
    UUID id = UUID.randomUUID();
    LocalDate due =
        nextOpen(
            LocalDate.now().plusDays(((Number) policy.get("loanDays")).intValue()),
            copy.libraryId());
    db.update(
        "INSERT INTO loan(id,item_id,patron_id,due_on,fine_per_day,staff_username) VALUES"
            + " (:id,:c,:p,:due,:rate,:actor)",
        p(
            "id",
            id,
            "c",
            copy.id(),
            "p",
            patronId,
            "due",
            due,
            "rate",
            policy.get("finePerDay"),
            "actor",
            actor));
    if (!queue.isEmpty())
      db.update(
          "UPDATE reservation SET status='FULFILLED' WHERE id=:id",
          p("id", queue.getFirst().get("id")));
    db.audit("LOAN_CHECKOUT", id);
    return db.one("SELECT * FROM loan WHERE id=:id", p("id", id));
  }

  private Map<String, Object> lockLoan(UUID id) {
    var initial =
        db.one(
            "SELECT l.patron_id,c.barcode,i.work_id FROM loan l JOIN bf_item c ON c.id=l.item_id"
                + " JOIN bf_instance i ON i.id=c.instance_id WHERE l.id=:id",
            p("id", id));
    patron(Db.uuid(initial.get("patronId")));
    catalog.lockWork(Db.uuid(initial.get("workId")));
    inventory.lock(initial.get("barcode").toString());
    var loan = db.one("SELECT * FROM loan WHERE id=:id FOR UPDATE", p("id", id));
    loan.put("workId", initial.get("workId"));
    loan.put("barcode", initial.get("barcode"));
    return loan;
  }

  @Transactional
  public Map<String, Object> giveBack(UUID id) {
    var loan = lockLoan(id);
    Problem.require(loan.get("returnedAt") == null, "El préstamo ya fue devuelto");
    var copy = inventory.lock(loan.get("barcode").toString());
    inventory.giveBack(copy);
    long days = Math.max(0, ChronoUnit.DAYS.between(date(loan.get("dueOn")), LocalDate.now()));
    days =
        Math.max(
            0,
            days
                - db.count(
                    "SELECT count(*) FROM library_calendar WHERE library_id=:l AND day>:s AND"
                        + " day<=CURRENT_DATE",
                    p("l", copy.libraryId(), "s", date(loan.get("dueOn")))));
    BigDecimal fine =
        new BigDecimal(loan.get("finePerDay").toString()).multiply(BigDecimal.valueOf(days));
    db.update(
        "UPDATE loan SET returned_at=now(),fine=:fine WHERE id=:id", p("id", id, "fine", fine));
    db.audit("LOAN_RETURN", id);
    return db.one("SELECT * FROM loan WHERE id=:id", p("id", id));
  }

  @Transactional
  public Map<String, Object> renew(UUID id) {
    var loan = lockLoan(id);
    Problem.require(loan.get("returnedAt") == null, "Préstamo cerrado");
    eligible(patron(Db.uuid(loan.get("patronId"))));
    var policy = policy(Db.uuid(loan.get("patronId")));
    Problem.require(
        ((Number) loan.get("renewals")).intValue()
            < ((Number) policy.get("maxRenewals")).intValue(),
        "Se alcanzó el límite de renovaciones");
    Problem.require(
        queue(Db.uuid(loan.get("workId"))).stream()
            .noneMatch(r -> !r.get("patronId").equals(loan.get("patronId"))),
        "Hay reservas pendientes de otros lectores");
    LocalDate due =
        nextOpen(
            date(loan.get("dueOn")).plusDays(((Number) policy.get("loanDays")).intValue()),
            inventory.lock(loan.get("barcode").toString()).libraryId());
    db.update(
        "UPDATE loan SET due_on=:due,renewals=renewals+1 WHERE id=:id", p("id", id, "due", due));
    db.audit("LOAN_RENEWED", id);
    return db.one("SELECT * FROM loan WHERE id=:id", p("id", id));
  }

  @Transactional
  public Map<String, Object> reserve(UUID patronId, UUID work) {
    eligible(patron(patronId));
    catalog.lockWork(work);
    Problem.require(
        db.count("SELECT count(*) FROM bf_work WHERE id=:w AND status='PUBLISHED'", p("w", work))
            == 1,
        "Obra no publicada");
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO reservation(id,patron_id,work_id) VALUES (:id,:p,:w)",
        p("id", id, "p", patronId, "w", work));
    db.audit("RESERVATION_CREATED", id);
    return p("id", id);
  }

  @Transactional
  public void cancel(UUID id) {
    var r = db.one("SELECT * FROM reservation WHERE id=:id", p("id", id));
    patron(Db.uuid(r.get("patronId")));
    catalog.lockWork(Db.uuid(r.get("workId")));
    Problem.require(
        db.update(
                "UPDATE reservation SET status='CANCELLED' WHERE id=:id AND status='WAITING'",
                p("id", id))
            == 1,
        "La reserva ya no está pendiente");
    db.audit("RESERVATION_CANCELLED", id);
  }

  @Transactional
  public void settle(UUID id, String resolution) {
    var loan = lockLoan(id);
    Problem.require(loan.get("returnedAt") != null, "Devuelva primero el ejemplar");
    Problem.require(
        new BigDecimal(loan.get("fine").toString()).signum() > 0
            && !Boolean.TRUE.equals(loan.get("fineSettled")),
        "No hay multa pendiente");
    db.update(
        "UPDATE loan SET fine_settled=true,fine_resolution=:r WHERE id=:id",
        p("id", id, "r", resolution));
    db.audit("FINE_" + resolution, id);
  }
}
