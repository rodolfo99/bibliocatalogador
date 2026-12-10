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
@RequestMapping("/api/catalog/serials")
@PreAuthorize("hasAnyRole('ADMIN','ANALYSIS','ACQUISITIONS')")
public class SerialController {
  private final Db db;
  private final Contracts.Inventory inventory;

  public SerialController(Db db, Contracts.Inventory inventory) {
    this.db = db;
    this.inventory = inventory;
  }

  @GetMapping("/subscriptions")
  public Object list() {
    return db.list(
        "SELECT s.*,i.title FROM serial_subscription s JOIN bf_instance i ON i.id=s.instance_id"
            + " ORDER BY ends_on DESC",
        p());
  }

  public record Subscription(
      @NotNull UUID instanceId,
      UUID supplierId,
      @NotNull LocalDate startsOn,
      @NotNull LocalDate endsOn,
      @NotBlank @Size(max = 80) String frequency,
      @Size(max = 200) String reference) {}

  @PostMapping("/subscriptions")
  @Transactional
  public Object subscription(@Valid @RequestBody Subscription b) {
    Problem.require(!b.endsOn().isBefore(b.startsOn()), "Vigencia inválida");
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO"
            + " serial_subscription(id,instance_id,supplier_id,starts_on,ends_on,frequency,reference)"
            + " VALUES (:id,:i,:s,:a,:b,:f,:r)",
        p(
            "id",
            id,
            "i",
            b.instanceId(),
            "s",
            b.supplierId(),
            "a",
            b.startsOn(),
            "b",
            b.endsOn(),
            "f",
            b.frequency(),
            "r",
            b.reference() == null ? "" : b.reference()));
    db.audit("SERIAL_SUBSCRIBED", id);
    return p("id", id);
  }

  @GetMapping("/issues")
  public Object issues() {
    return db.list(
        "SELECT n.*,i.title,(n.received_on IS NULL AND n.expected_on<CURRENT_DATE) AS delayed FROM"
            + " serial_issue n JOIN serial_subscription s ON s.id=n.subscription_id JOIN"
            + " bf_instance i ON i.id=s.instance_id ORDER BY expected_on DESC LIMIT 1000",
        p());
  }

  public record Issue(
      @NotNull UUID subscriptionId,
      @NotBlank @Size(max = 200) String label,
      @NotNull LocalDate expectedOn) {}

  @PostMapping("/issues")
  @Transactional
  public Object issue(@Valid @RequestBody Issue b) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO serial_issue(id,subscription_id,label,expected_on) VALUES (:id,:s,:l,:e)",
        p("id", id, "s", b.subscriptionId(), "l", b.label(), "e", b.expectedOn()));
    db.audit("SERIAL_ISSUE_EXPECTED", id);
    return p("id", id);
  }

  public record Receive(
      @NotNull UUID libraryId,
      @NotBlank @Size(max = 100) String barcode,
      @Size(max = 150) String shelfmark) {}

  @PostMapping("/issues/{id}/receive")
  @Transactional
  public Object receive(@PathVariable UUID id, @Valid @RequestBody Receive b) {
    var n =
        db.one(
            "SELECT n.*,s.instance_id FROM serial_issue n JOIN serial_subscription s ON"
                + " s.id=n.subscription_id WHERE n.id=:id FOR UPDATE OF n",
            p("id", id));
    Problem.require(n.get("receivedOn") == null, "Fascículo ya recibido");
    UUID item =
        inventory.add(Db.uuid(n.get("instanceId")), b.libraryId(), b.barcode(), b.shelfmark());
    db.update(
        "UPDATE serial_issue SET item_id=:i,received_on=CURRENT_DATE WHERE id=:id",
        p("id", id, "i", item));
    db.audit("SERIAL_ISSUE_RECEIVED", id);
    return p("id", id, "itemId", item);
  }
}
