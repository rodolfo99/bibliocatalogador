package org.biblioframe.inventory;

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
@RequestMapping("/api/inventory/workflow")
@PreAuthorize("hasAnyRole('ADMIN','INVENTORY')")
public class InventoryWorkflowController {
  private final Db db;
  private final Contracts.Catalog catalog;

  public InventoryWorkflowController(Db db, Contracts.Catalog catalog) {
    this.db = db;
    this.catalog = catalog;
  }

  public record Batch(
      @NotEmpty @Size(max = 1000) List<@NotBlank @Size(max = 100) String> barcodes,
      @NotNull UUID libraryId,
      @NotNull @Pattern(regexp = "AVAILABLE|REPAIR|LOST|WITHDRAWN") String status,
      UUID collectionId,
      UUID schoolId,
      @NotBlank @Size(max = 500) String reason) {}

  @PostMapping("/batch")
  @Transactional
  public Object batch(@Valid @RequestBody Batch b) {
    var rows =
        db.list(
            "SELECT c.*,i.work_id FROM bf_item c JOIN bf_instance i ON i.id=c.instance_id WHERE"
                + " barcode IN (:codes) ORDER BY i.work_id,c.id",
            p("codes", b.barcodes()));
    Problem.require(rows.size() == new HashSet<>(b.barcodes()).size(), "Hay códigos inexistentes");
    for (var r : rows) catalog.lockWork(Db.uuid(r.get("workId")));
    for (var r : rows) {
      var old = db.one("SELECT * FROM bf_item WHERE id=:id FOR UPDATE", p("id", r.get("id")));
      Problem.require(
          !old.get("status").equals("ON_LOAN"),
          "No se puede mover o dar de baja un ejemplar prestado");
      db.update(
          "UPDATE bf_item SET"
              + " library_id=:l,status=:s,collection_id=:c,school_id=:e,version=version+1 WHERE"
              + " id=:id",
          p(
              "id",
              r.get("id"),
              "l",
              b.libraryId(),
              "s",
              b.status(),
              "c",
              b.collectionId(),
              "e",
              b.schoolId()));
      db.update(
          "INSERT INTO"
              + " item_movement(id,item_id,from_library,to_library,from_status,to_status,reason,actor)"
              + " VALUES (:id,:i,:a,:b,:s,:t,:r,:u)",
          p(
              "id",
              UUID.randomUUID(),
              "i",
              r.get("id"),
              "a",
              old.get("libraryId"),
              "b",
              b.libraryId(),
              "s",
              old.get("status"),
              "t",
              b.status(),
              "r",
              b.reason(),
              "u",
              Actor.name()));
      db.dirty(Db.uuid(r.get("workId")));
    }
    db.audit("ITEMS_BATCH", rows.size());
    return p("updated", rows.size());
  }

  @GetMapping("/movements")
  public Object movements() {
    return db.list(
        "SELECT m.*,c.barcode,a.name AS origin,b.name AS destination FROM item_movement m JOIN"
            + " bf_item c ON c.id=m.item_id JOIN library a ON a.id=m.from_library JOIN library b ON"
            + " b.id=m.to_library ORDER BY m.created_at DESC LIMIT 1000",
        p());
  }

  public record Start(
      @NotNull UUID libraryId,
      @NotBlank @Size(max = 200) String name,
      UUID collectionId,
      UUID schoolId,
      @Size(max = 30) String material,
      @Size(max = 150) String shelfPrefix) {}

  @PostMapping("/stocktakes")
  @Transactional
  public Object start(@Valid @RequestBody Start b) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO stocktake(id,library_id,name,created_by,filters) VALUES"
            + " (:id,:l,:n,:u,jsonb_build_object('collection',CAST(:c AS text),'school',CAST(:s AS"
            + " text),'material',CAST(:m AS text),'shelfPrefix',CAST(:p AS text)))",
        p(
            "id",
            id,
            "l",
            b.libraryId(),
            "n",
            b.name(),
            "u",
            Actor.name(),
            "c",
            b.collectionId(),
            "s",
            b.schoolId(),
            "m",
            b.material(),
            "p",
            b.shelfPrefix()));
    db.update(
        "INSERT INTO stocktake_entry(stocktake_id,item_id,expected_status) SELECT :id,c.id,c.status"
            + " FROM bf_item c JOIN bf_instance i ON i.id=c.instance_id LEFT JOIN catalog_extension"
            + " e ON e.work_id=i.work_id WHERE c.library_id=:l AND c.status<>'WITHDRAWN' AND (:ac"
            + " OR c.collection_id=:c) AND (:aschool OR c.school_id=:s) AND (:am OR"
            + " coalesce(e.material,'BOOK')=:m) AND c.shelfmark LIKE :p",
        p(
            "id",
            id,
            "l",
            b.libraryId(),
            "ac",
            b.collectionId() == null,
            "c",
            b.collectionId() == null ? new UUID(0, 0) : b.collectionId(),
            "aschool",
            b.schoolId() == null,
            "s",
            b.schoolId() == null ? new UUID(0, 0) : b.schoolId(),
            "am",
            b.material() == null || b.material().isBlank(),
            "m",
            b.material() == null ? "" : b.material(),
            "p",
            (b.shelfPrefix() == null ? "" : b.shelfPrefix()) + "%"));
    db.audit("STOCKTAKE_STARTED", id);
    return db.one("SELECT * FROM stocktake WHERE id=:id", p("id", id));
  }

  private void open(UUID id) {
    Problem.require(
        db.one("SELECT status FROM stocktake WHERE id=:id FOR UPDATE", p("id", id))
            .get("status")
            .equals("OPEN"),
        "Inventario cerrado");
  }

  public record Codes(
      @NotEmpty @Size(max = 1000) List<@NotBlank @Size(max = 100) String> barcodes) {}

  @GetMapping("/stocktakes/{id}/stage")
  public Object stage(@PathVariable UUID id) {
    return db.list(
        "SELECT * FROM stocktake_stage WHERE stocktake_id=:id AND actor=:u ORDER BY created_at",
        p("id", id, "u", Actor.name()));
  }

  @PostMapping("/stocktakes/{id}/stage")
  @Transactional
  public Object stage(@PathVariable UUID id, @Valid @RequestBody Codes b) {
    open(id);
    for (String code : b.barcodes()) {
      Problem.require(
          db.count(
                  "SELECT count(*) FROM stocktake_entry e JOIN bf_item c ON c.id=e.item_id WHERE"
                      + " e.stocktake_id=:id AND c.barcode=:b",
                  p("id", id, "b", code))
              == 1,
          "Código fuera del inventario: " + code);
      db.update(
          "INSERT INTO stocktake_stage(stocktake_id,actor,barcode) VALUES (:id,:u,:b) ON CONFLICT"
              + " DO NOTHING",
          p("id", id, "u", Actor.name(), "b", code));
    }
    return stage(id);
  }

  @PostMapping("/stocktakes/{id}/commit")
  @Transactional
  public Object commit(@PathVariable UUID id) {
    open(id);
    int n =
        db.update(
            "UPDATE stocktake_entry SET seen_at=coalesce(seen_at,now()) WHERE stocktake_id=:id AND"
                + " item_id IN(SELECT c.id FROM stocktake_stage s JOIN bf_item c ON"
                + " c.barcode=s.barcode WHERE s.stocktake_id=:id AND s.actor=:u)",
            p("id", id, "u", Actor.name()));
    db.update(
        "DELETE FROM stocktake_stage WHERE stocktake_id=:id AND actor=:u",
        p("id", id, "u", Actor.name()));
    db.audit("STOCKTAKE_BATCH_COMMITTED", id);
    return p("count", n);
  }

  @GetMapping("/stocktakes/{id}/missing")
  public Object missing(@PathVariable UUID id) {
    return db.list(
        "SELECT c.id,c.barcode,c.shelfmark,i.title,c.status FROM stocktake_entry e JOIN bf_item c"
            + " ON c.id=e.item_id JOIN bf_instance i ON i.id=c.instance_id WHERE e.stocktake_id=:id"
            + " AND e.seen_at IS NULL AND e.expected_status<>'ON_LOAN' ORDER BY c.barcode",
        p("id", id));
  }

  @PostMapping("/stocktakes/{id}/cancel")
  @Transactional
  public void cancel(@PathVariable UUID id) {
    open(id);
    var s = db.one("SELECT created_by FROM stocktake WHERE id=:id", p("id", id));
    Actor.allowed(Actor.role("ADMIN") || Objects.equals(s.get("createdBy"), Actor.name()));
    db.update("UPDATE stocktake SET status='CANCELLED',closed_at=now() WHERE id=:id", p("id", id));
    db.audit("STOCKTAKE_CANCELLED", id);
  }
}
