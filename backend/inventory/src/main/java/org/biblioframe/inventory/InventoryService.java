package org.biblioframe.inventory;

import static org.biblioframe.core.Db.p;

import java.util.UUID;
import org.biblioframe.core.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService implements Contracts.Inventory {
  private final Db db;
  private final Contracts.Catalog catalog;

  public InventoryService(Db db, Contracts.Catalog catalog) {
    this.db = db;
    this.catalog = catalog;
  }

  @Override
  public Contracts.Copy lock(String barcode) {
    var row =
        db.one(
            "SELECT c.*,i.work_id FROM bf_item c JOIN bf_instance i ON i.id=c.instance_id WHERE"
                + " c.barcode=:b FOR UPDATE OF c",
            p("b", barcode));
    return new Contracts.Copy(
        Db.uuid(row.get("id")),
        Db.uuid(row.get("instanceId")),
        Db.uuid(row.get("workId")),
        Db.uuid(row.get("libraryId")),
        row.get("barcode").toString(),
        row.get("status").toString());
  }

  @Override
  @Transactional
  public UUID add(UUID instanceId, UUID libraryId, String barcode, String shelfmark) {
    UUID work = catalog.workOf(instanceId);
    catalog.lockWork(work);
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO bf_item(id,instance_id,library_id,barcode,shelfmark) VALUES (:id,:i,:l,:b,:s)",
        p(
            "id",
            id,
            "i",
            instanceId,
            "l",
            libraryId,
            "b",
            barcode.strip(),
            "s",
            shelfmark == null ? "" : shelfmark.strip()));
    db.dirty(work);
    db.audit("ITEM_CREATED", id);
    return id;
  }

  @Override
  public void loan(Contracts.Copy c) {
    Problem.require(c.status().equals("AVAILABLE"), "El ejemplar no está disponible");
    db.update(
        "UPDATE bf_item SET status='ON_LOAN',version=version+1 WHERE id=:id", p("id", c.id()));
    db.dirty(c.workId());
  }

  @Override
  public void giveBack(Contracts.Copy c) {
    Problem.require(c.status().equals("ON_LOAN"), "El ejemplar no está prestado");
    db.update(
        "UPDATE bf_item SET status='AVAILABLE',version=version+1 WHERE id=:id", p("id", c.id()));
    db.dirty(c.workId());
  }
}
