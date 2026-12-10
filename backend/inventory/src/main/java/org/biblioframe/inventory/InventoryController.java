package org.biblioframe.inventory;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/inventory")
@PreAuthorize("hasAnyRole('ADMIN','INVENTORY')")
public class InventoryController {
  private final Db db;
  private final Contracts.Inventory inventory;
  private final Contracts.Catalog catalog;

  public InventoryController(Db db, Contracts.Inventory inventory, Contracts.Catalog catalog) {
    this.db = db;
    this.inventory = inventory;
    this.catalog = catalog;
  }

  @GetMapping("/items")
  public Map<String, Object> items(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    String from =
        " FROM bf_item c JOIN bf_instance i ON i.id=c.instance_id JOIN library l ON"
            + " l.id=c.library_id WHERE (c.barcode ILIKE :q OR i.title ILIKE :q)";
    return db.page(
        "SELECT c.*,i.title,l.name AS library_name" + from + " ORDER BY c.created_at DESC,c.id",
        "SELECT count(*)" + from,
        p("q", "%" + q + "%"),
        page,
        size);
  }

  public record Item(
      @NotNull UUID instanceId,
      @NotNull UUID libraryId,
      @NotBlank @Size(max = 100) String barcode,
      @Size(max = 150) String shelfmark) {}

  @PostMapping("/items")
  public Map<String, Object> add(@Valid @RequestBody Item b) {
    return p("id", inventory.add(b.instanceId(), b.libraryId(), b.barcode(), b.shelfmark()));
  }

  public record Status(
      @NotNull @Pattern(regexp = "AVAILABLE|REPAIR|LOST|WITHDRAWN") String status,
      @NotNull UUID libraryId,
      @Size(max = 150) String shelfmark,
      @Min(0) int version) {}

  @PutMapping("/items/{id}")
  @Transactional
  public void update(@PathVariable UUID id, @Valid @RequestBody Status b) {
    var old =
        db.one(
            "SELECT i.work_id FROM bf_item c JOIN bf_instance i ON i.id=c.instance_id WHERE"
                + " c.id=:id",
            p("id", id));
    UUID work = Db.uuid(old.get("workId"));
    catalog.lockWork(work);
    var item = db.one("SELECT * FROM bf_item WHERE id=:id FOR UPDATE", p("id", id));
    Problem.require(!item.get("status").equals("ON_LOAN"), "Primero debe devolver el ejemplar");
    Problem.require(
        db.update(
                "UPDATE bf_item SET status=:s,library_id=:l,shelfmark=:m,version=version+1 WHERE"
                    + " id=:id AND version=:v",
                p(
                    "id",
                    id,
                    "s",
                    b.status(),
                    "l",
                    b.libraryId(),
                    "m",
                    b.shelfmark() == null ? "" : b.shelfmark(),
                    "v",
                    b.version()))
            == 1,
        "El ejemplar cambió. Recargue.");
    db.dirty(work);
    db.audit("ITEM_UPDATED", id);
  }

  public record Stocktake(@NotNull UUID libraryId, @NotBlank @Size(max = 200) String name) {}

  @PostMapping("/stocktakes")
  @Transactional
  public Map<String, Object> start(@Valid @RequestBody Stocktake b) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO stocktake(id,library_id,name,created_by) VALUES (:id,:l,:n,:u)",
        p("id", id, "l", b.libraryId(), "n", b.name(), "u", Actor.name()));
    db.update(
        "INSERT INTO stocktake_entry(stocktake_id,item_id,expected_status) SELECT :id,id,status"
            + " FROM bf_item WHERE library_id=:l AND status<>'WITHDRAWN'",
        p("id", id, "l", b.libraryId()));
    db.audit("STOCKTAKE_STARTED", id);
    return report(id);
  }

  @GetMapping("/stocktakes")
  public Map<String, Object> stocktakes(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return db.page(
        "SELECT s.*,l.name AS library_name FROM stocktake s JOIN library l ON l.id=s.library_id"
            + " ORDER BY created_at DESC,s.id",
        "SELECT count(*) FROM stocktake",
        p(),
        page,
        size);
  }

  @GetMapping("/stocktakes/{id}")
  public Map<String, Object> report(@PathVariable UUID id) {
    var r = db.one("SELECT * FROM stocktake WHERE id=:id", p("id", id));
    r.put(
        "summary",
        db.one(
            "SELECT count(*) AS expected,count(*) FILTER(WHERE seen_at IS NOT NULL) AS"
                + " seen,count(*) FILTER(WHERE seen_at IS NULL AND expected_status='ON_LOAN') AS"
                + " justified_loan,count(*) FILTER(WHERE seen_at IS NULL AND"
                + " expected_status<>'ON_LOAN') AS missing FROM stocktake_entry WHERE"
                + " stocktake_id=:id",
            p("id", id)));
    return r;
  }

  @GetMapping("/stocktakes/{id}/entries")
  public Map<String, Object> entries(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "100") int size) {
    String from =
        " FROM stocktake_entry e JOIN bf_item c ON c.id=e.item_id JOIN bf_instance i ON"
            + " i.id=c.instance_id WHERE e.stocktake_id=:id";
    return db.page(
        "SELECT c.barcode,c.shelfmark,i.title,e.expected_status,e.seen_at,CASE WHEN e.seen_at IS"
            + " NOT NULL THEN 'SEEN' WHEN e.expected_status='ON_LOAN' THEN 'JUSTIFIED_LOAN' ELSE"
            + " 'MISSING' END AS result"
            + from
            + " ORDER BY c.barcode",
        "SELECT count(*)" + from,
        p("id", id),
        page,
        size);
  }

  public record Scan(@NotBlank @Size(max = 100) String barcode) {}

  @PostMapping("/stocktakes/{id}/scan")
  @Transactional
  public Map<String, Object> scan(@PathVariable UUID id, @Valid @RequestBody Scan b) {
    var session = db.one("SELECT * FROM stocktake WHERE id=:id FOR UPDATE", p("id", id));
    Problem.require(session.get("status").equals("OPEN"), "Inventario cerrado");
    int n =
        db.update(
            "UPDATE stocktake_entry SET seen_at=coalesce(seen_at,now()) WHERE stocktake_id=:id AND"
                + " item_id=(SELECT id FROM bf_item WHERE barcode=:b)",
            p("id", id, "b", b.barcode()));
    Problem.require(
        n == 1, "Código inexistente o ajeno al acervo seleccionado al abrir este inventario");
    db.audit("STOCKTAKE_SCAN", id + ":" + b.barcode());
    return report(id);
  }

  @PostMapping("/stocktakes/{id}/close")
  @Transactional
  public Map<String, Object> close(@PathVariable UUID id) {
    var session = db.one("SELECT * FROM stocktake WHERE id=:id FOR UPDATE", p("id", id));
    Problem.require(session.get("status").equals("OPEN"), "Inventario ya cerrado");
    Actor.allowed(Actor.role("ADMIN") || Objects.equals(session.get("createdBy"), Actor.name()));
    db.update("UPDATE stocktake SET status='CLOSED',closed_at=now() WHERE id=:id", p("id", id));
    db.audit("STOCKTAKE_CLOSED", id);
    return report(id);
  }
}
