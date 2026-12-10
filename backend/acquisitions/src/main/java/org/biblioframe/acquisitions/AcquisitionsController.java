package org.biblioframe.acquisitions;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/acquisitions")
@PreAuthorize("hasAnyRole('ADMIN','ACQUISITIONS')")
public class AcquisitionsController {
  private final Db db;
  private final Contracts.Inventory inventory;

  public AcquisitionsController(Db db, Contracts.Inventory inventory) {
    this.db = db;
    this.inventory = inventory;
  }

  public record Order(
      @NotBlank @Size(max = 300) String supplier,
      @NotBlank @Size(max = 100) String reference,
      @NotNull UUID libraryId,
      @NotNull UUID instanceId,
      @Min(1) @Max(1000) int quantity,
      @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal unitPrice,
      @NotNull @Pattern(regexp = "[A-Z]{3}") String currency) {}

  @GetMapping("/orders")
  public Map<String, Object> orders(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return db.page(
        "SELECT o.*,i.title,l.name AS library_name,quantity*unit_price AS total FROM purchase_order"
            + " o JOIN bf_instance i ON i.id=o.instance_id JOIN library l ON l.id=o.library_id"
            + " ORDER BY o.created_at DESC,o.id",
        "SELECT count(*) FROM purchase_order",
        p(),
        page,
        size);
  }

  @PostMapping("/orders")
  @Transactional
  public Map<String, Object> order(@Valid @RequestBody Order b) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO"
            + " purchase_order(id,supplier,reference,library_id,instance_id,quantity,unit_price,currency)"
            + " VALUES (:id,:s,:r,:l,:i,:q,:price,:currency)",
        p(
            "id",
            id,
            "s",
            b.supplier(),
            "r",
            b.reference(),
            "l",
            b.libraryId(),
            "i",
            b.instanceId(),
            "q",
            b.quantity(),
            "price",
            b.unitPrice(),
            "currency",
            b.currency()));
    db.audit("ORDER_CREATED", id);
    return p("id", id);
  }

  public record Receipt(
      @NotEmpty @Size(max = 1000) List<@NotBlank @Size(max = 100) String> barcodes,
      @Size(max = 150) String shelfmark) {}

  @PostMapping("/orders/{id}/receive")
  @Transactional
  public Map<String, Object> receive(@PathVariable UUID id, @Valid @RequestBody Receipt b) {
    var o = db.one("SELECT * FROM purchase_order WHERE id=:id FOR UPDATE", p("id", id));
    Problem.require(
        List.of("ORDERED", "PARTIAL").contains(o.get("status")), "El pedido no admite recepción");
    int total = ((Number) o.get("received")).intValue() + b.barcodes().size();
    Problem.require(
        total <= ((Number) o.get("quantity")).intValue(),
        "La recepción supera la cantidad solicitada");
    for (String barcode : b.barcodes()) {
      UUID item =
          inventory.add(
              Db.uuid(o.get("instanceId")), Db.uuid(o.get("libraryId")), barcode, b.shelfmark());
      db.update(
          "INSERT INTO catalog_task(id,item_id,notes) VALUES (:id,:i,:n)",
          p("id", UUID.randomUUID(), "i", item, "n", "Pedido " + id));
    }
    db.update(
        "UPDATE purchase_order SET received=:n,status=CASE WHEN quantity=:n THEN 'RECEIVED' ELSE"
            + " 'PARTIAL' END WHERE id=:id",
        p("id", id, "n", total));
    db.audit("ORDER_RECEIVED", id);
    return db.one("SELECT * FROM purchase_order WHERE id=:id", p("id", id));
  }

  @PostMapping("/orders/{id}/cancel")
  @Transactional
  public void cancel(@PathVariable UUID id) {
    db.one("SELECT id FROM purchase_order WHERE id=:id FOR UPDATE", p("id", id));
    Problem.require(
        db.count("SELECT count(*) FROM acquisition_invoice WHERE order_id=:id", p("id", id)) == 0,
        "El pedido tiene facturas");
    Problem.require(
        db.update(
                "UPDATE purchase_order SET status='CANCELLED' WHERE id=:id AND status='ORDERED' AND"
                    + " received=0",
                p("id", id))
            == 1,
        "Sólo se puede cancelar un pedido sin recepciones");
    db.audit("ORDER_CANCELLED", id);
  }
}
