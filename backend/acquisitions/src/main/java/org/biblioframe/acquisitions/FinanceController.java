package org.biblioframe.acquisitions;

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
@RequestMapping("/api/acquisitions/finance")
@PreAuthorize("hasAnyRole('ADMIN','ACQUISITIONS')")
public class FinanceController {
  private final Db db;
  private final Contracts.Inventory inventory;

  public FinanceController(Db db, Contracts.Inventory inventory) {
    this.db = db;
    this.inventory = inventory;
  }

  @GetMapping("/suppliers")
  public Object suppliers() {
    return db.list("SELECT * FROM supplier ORDER BY name", p());
  }

  public record Supplier(
      @NotBlank @Size(max = 300) String name,
      @Size(max = 50) String taxId,
      @Email @Size(max = 200) String email,
      @Size(max = 100) String phone,
      boolean active) {}

  @PostMapping("/suppliers")
  @Transactional
  public Object supplier(@Valid @RequestBody Supplier b) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO supplier(id,name,tax_id,email,phone,active) VALUES (:id,:n,:t,:e,:p,:a)",
        p(
            "id",
            id,
            "n",
            b.name(),
            "t",
            b.taxId() == null ? "" : b.taxId(),
            "e",
            b.email() == null ? "" : b.email(),
            "p",
            b.phone() == null ? "" : b.phone(),
            "a",
            b.active()));
    db.audit("SUPPLIER_CREATED", id);
    return p("id", id);
  }

  @GetMapping("/funds")
  public Object funds() {
    return db.list(
        "SELECT f.*,(SELECT coalesce(sum(amount),0) FROM acquisition_fund c WHERE c.parent_id=f.id)"
            + " AS allocated,(SELECT coalesce(sum(quantity*unit_price),0) FROM purchase_order o"
            + " WHERE o.fund_id=f.id AND o.status<>'CANCELLED') AS committed FROM acquisition_fund"
            + " f ORDER BY name",
        p());
  }

  public record Fund(
      UUID parentId,
      @NotBlank @Size(max = 200) String name,
      @Size(max = 200) String department,
      @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
      @NotNull @Pattern(regexp = "[A-Z]{3}") String currency,
      @NotNull LocalDate startsOn,
      @NotNull LocalDate endsOn) {}

  private BigDecimal decimal(Object x) {
    return new BigDecimal(x.toString());
  }

  private BigDecimal available(UUID id) {
    return decimal(
        db.one(
                "SELECT f.amount-(SELECT coalesce(sum(amount),0) FROM acquisition_fund c WHERE"
                    + " c.parent_id=f.id)-(SELECT coalesce(sum(quantity*unit_price),0) FROM"
                    + " purchase_order o WHERE o.fund_id=f.id AND o.status<>'CANCELLED') AS"
                    + " available FROM acquisition_fund f WHERE f.id=:id",
                p("id", id))
            .get("available"));
  }

  @PostMapping("/funds")
  @Transactional
  public Object fund(@Valid @RequestBody Fund b) {
    Problem.require(!b.endsOn().isBefore(b.startsOn()), "Vigencia inválida");
    if (b.parentId() != null) {
      var f =
          db.one("SELECT * FROM acquisition_fund WHERE id=:id FOR UPDATE", p("id", b.parentId()));
      Problem.require(f.get("currency").equals(b.currency()), "Moneda distinta a la fuente");
      Problem.require(
          available(b.parentId()).compareTo(b.amount()) >= 0,
          "La partida supera el saldo de la fuente");
      Problem.require(
          !b.startsOn().isBefore(LocalDate.parse(f.get("startsOn").toString()))
              && !b.endsOn().isAfter(LocalDate.parse(f.get("endsOn").toString())),
          "La partida excede la vigencia de la fuente");
    }
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO"
            + " acquisition_fund(id,parent_id,name,department,amount,currency,starts_on,ends_on)"
            + " VALUES (:id,:p,:n,:d,:a,:c,:s,:e)",
        p(
            "id",
            id,
            "p",
            b.parentId(),
            "n",
            b.name(),
            "d",
            b.department() == null ? "" : b.department(),
            "a",
            b.amount(),
            "c",
            b.currency(),
            "s",
            b.startsOn(),
            "e",
            b.endsOn()));
    db.audit("FUND_CREATED", id);
    return p("id", id);
  }

  @GetMapping("/requests")
  public Object requests() {
    return db.list(
        "SELECT r.*,i.title,f.name AS fund FROM acquisition_request r JOIN bf_instance i ON"
            + " i.id=r.instance_id JOIN acquisition_fund f ON f.id=r.fund_id ORDER BY r.created_at"
            + " DESC LIMIT 1000",
        p());
  }

  public record Request(
      @NotNull UUID fundId,
      @NotNull UUID instanceId,
      @NotNull UUID libraryId,
      @Min(1) @Max(1000) int quantity,
      @Size(max = 1000) String reason) {}

  @PostMapping("/requests")
  @Transactional
  public Object request(@Valid @RequestBody Request b) {
    Problem.require(
        db.count(
                "SELECT count(*) FROM acquisition_fund WHERE id=:id AND CURRENT_DATE BETWEEN"
                    + " starts_on AND ends_on",
                p("id", b.fundId()))
            == 1,
        "La partida no está vigente");
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO acquisition_request(id,fund_id,instance_id,library_id,quantity,reason) VALUES"
            + " (:id,:f,:i,:l,:q,:r)",
        p(
            "id",
            id,
            "f",
            b.fundId(),
            "i",
            b.instanceId(),
            "l",
            b.libraryId(),
            "q",
            b.quantity(),
            "r",
            b.reason() == null ? "" : b.reason()));
    db.audit("ACQUISITION_REQUESTED", id);
    return p("id", id);
  }

  @GetMapping("/quotes")
  public Object quotes(@RequestParam(required = false) UUID requestId) {
    return db.list(
        "SELECT q.*,s.name AS supplier,i.title,(q.unit_price*r.quantity) AS total FROM quotation q"
            + " JOIN supplier s ON s.id=q.supplier_id JOIN acquisition_request r ON"
            + " r.id=q.request_id JOIN bf_instance i ON i.id=r.instance_id WHERE (:all OR"
            + " q.request_id=:r) ORDER BY q.request_id,q.unit_price,q.lead_days,q.id",
        p("all", requestId == null, "r", requestId == null ? new UUID(0, 0) : requestId));
  }

  public record Quote(
      @NotNull UUID requestId,
      @NotNull UUID supplierId,
      @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal unitPrice,
      @Min(0) @Max(3650) int leadDays,
      @NotNull LocalDate validUntil) {}

  @PostMapping("/quotes")
  @Transactional
  public Object quote(@Valid @RequestBody Quote b) {
    var r =
        db.one(
            "SELECT status FROM acquisition_request WHERE id=:id FOR UPDATE",
            p("id", b.requestId()));
    Problem.require(r.get("status").equals("REQUESTED"), "La solicitud ya no admite cotizaciones");
    Problem.require(!b.validUntil().isBefore(LocalDate.now()), "Cotización vencida");
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO quotation(id,request_id,supplier_id,unit_price,lead_days,valid_until) VALUES"
            + " (:id,:r,:s,:p,:l,:v)",
        p(
            "id",
            id,
            "r",
            b.requestId(),
            "s",
            b.supplierId(),
            "p",
            b.unitPrice(),
            "l",
            b.leadDays(),
            "v",
            b.validUntil()));
    db.audit("QUOTE_CREATED", id);
    return p("id", id);
  }

  public record Award(UUID quotationId, @NotBlank @Size(max = 100) String reference) {}

  @PostMapping("/requests/{id}/award")
  @Transactional
  public Object award(@PathVariable UUID id, @Valid @RequestBody Award b) {
    var initial = db.one("SELECT fund_id FROM acquisition_request WHERE id=:id", p("id", id));
    UUID fundId = Db.uuid(initial.get("fundId"));
    var f = db.one("SELECT * FROM acquisition_fund WHERE id=:id FOR UPDATE", p("id", fundId));
    var r = db.one("SELECT * FROM acquisition_request WHERE id=:id FOR UPDATE", p("id", id));
    Problem.require(r.get("status").equals("REQUESTED"), "La solicitud ya fue adjudicada");
    Problem.require(
        db.count(
                "SELECT count(*) FROM acquisition_fund WHERE id=:id AND CURRENT_DATE BETWEEN"
                    + " starts_on AND ends_on",
                p("id", fundId))
            == 1,
        "Partida vencida");
    var quotes =
        db.list(
            "SELECT q.*,s.name FROM quotation q JOIN supplier s ON s.id=q.supplier_id WHERE"
                + " q.request_id=:r AND s.active AND q.valid_until>=CURRENT_DATE AND (:all OR"
                + " q.id=:q) ORDER BY q.unit_price,q.lead_days,q.id LIMIT 1",
            p(
                "r",
                id,
                "all",
                b.quotationId() == null,
                "q",
                b.quotationId() == null ? new UUID(0, 0) : b.quotationId()));
    Problem.require(!quotes.isEmpty(), "No hay cotización vigente");
    var q = quotes.getFirst();
    BigDecimal total = decimal(q.get("unitPrice")).multiply(decimal(r.get("quantity")));
    Problem.require(available(fundId).compareTo(total) >= 0, "Saldo presupuestal insuficiente");
    UUID order = UUID.randomUUID();
    db.update(
        "INSERT INTO"
            + " purchase_order(id,supplier,supplier_id,reference,library_id,instance_id,quantity,unit_price,currency,fund_id,request_id)"
            + " VALUES (:id,:s,:sid,:ref,:l,:i,:q,:p,:c,:f,:r)",
        p(
            "id",
            order,
            "s",
            q.get("name"),
            "sid",
            q.get("supplierId"),
            "ref",
            b.reference(),
            "l",
            r.get("libraryId"),
            "i",
            r.get("instanceId"),
            "q",
            r.get("quantity"),
            "p",
            q.get("unitPrice"),
            "c",
            f.get("currency"),
            "f",
            fundId,
            "r",
            id));
    db.update("UPDATE acquisition_request SET status='ORDERED' WHERE id=:id", p("id", id));
    db.audit("REQUEST_AWARDED", id);
    return p("id", order, "quotationId", q.get("id"), "total", total);
  }

  @GetMapping("/invoices")
  public Object invoices() {
    return db.list(
        "SELECT i.*,o.reference,o.supplier,o.currency,(SELECT coalesce(sum(amount),0) FROM"
            + " invoice_entry e WHERE e.invoice_id=i.id AND kind='PAYMENT') AS paid,(SELECT"
            + " coalesce(sum(amount),0) FROM invoice_entry e WHERE e.invoice_id=i.id AND"
            + " kind='CREDIT') AS credited FROM acquisition_invoice i JOIN purchase_order o ON"
            + " o.id=i.order_id ORDER BY issued_on DESC",
        p());
  }

  public record Invoice(
      @NotNull UUID orderId,
      @NotBlank @Size(max = 100) String folio,
      @NotNull LocalDate issuedOn,
      @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount) {}

  @PostMapping("/invoices")
  @Transactional
  public Object invoice(@Valid @RequestBody Invoice b) {
    var o = db.one("SELECT * FROM purchase_order WHERE id=:id FOR UPDATE", p("id", b.orderId()));
    Problem.require(!o.get("status").equals("CANCELLED"), "Pedido cancelado");
    BigDecimal prior =
        decimal(
            db.one(
                    "SELECT coalesce(sum(amount),0) AS n FROM acquisition_invoice WHERE"
                        + " order_id=:id",
                    p("id", b.orderId()))
                .get("n"));
    Problem.require(
        prior
                .add(b.amount())
                .compareTo(decimal(o.get("quantity")).multiply(decimal(o.get("unitPrice"))))
            <= 0,
        "La facturación supera el pedido");
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO acquisition_invoice(id,order_id,folio,issued_on,amount) VALUES"
            + " (:id,:o,:f,:d,:a)",
        p("id", id, "o", b.orderId(), "f", b.folio(), "d", b.issuedOn(), "a", b.amount()));
    db.audit("INVOICE_CREATED", id);
    return p("id", id);
  }

  public record Entry(
      @NotNull UUID invoiceId,
      @NotNull @Pattern(regexp = "PAYMENT|CREDIT") String kind,
      @NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
      @NotBlank @Size(max = 200) String reference) {}

  @GetMapping("/entries")
  public Object entries() {
    return db.list(
        "SELECT e.*,i.folio FROM invoice_entry e JOIN acquisition_invoice i ON i.id=e.invoice_id"
            + " ORDER BY created_at DESC LIMIT 1000",
        p());
  }

  @PostMapping("/entries")
  @Transactional
  public Object entry(@Valid @RequestBody Entry b) {
    var i =
        db.one("SELECT * FROM acquisition_invoice WHERE id=:id FOR UPDATE", p("id", b.invoiceId()));
    BigDecimal used =
        decimal(
            db.one(
                    "SELECT coalesce(sum(amount),0) AS n FROM invoice_entry WHERE invoice_id=:id",
                    p("id", b.invoiceId()))
                .get("n"));
    Problem.require(
        used.add(b.amount()).compareTo(decimal(i.get("amount"))) <= 0,
        "El abono supera el saldo de la factura");
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO invoice_entry(id,invoice_id,kind,amount,reference) VALUES (:id,:i,:k,:a,:r)",
        p("id", id, "i", b.invoiceId(), "k", b.kind(), "a", b.amount(), "r", b.reference()));
    db.audit("INVOICE_" + b.kind(), id);
    return p("id", id);
  }

  public record Donation(
      @NotBlank @Size(max = 300) String donor,
      @NotNull UUID instanceId,
      @NotNull UUID libraryId,
      @NotNull LocalDate receivedOn,
      @NotEmpty @Size(max = 1000) List<@NotBlank @Size(max = 100) String> barcodes,
      @Size(max = 10000) String notes) {}

  @GetMapping("/donations")
  public Object donations() {
    return db.list(
        "SELECT d.*,i.title FROM donation d JOIN bf_instance i ON i.id=d.instance_id ORDER BY"
            + " received_on DESC LIMIT 1000",
        p());
  }

  @PostMapping("/donations")
  @Transactional
  public Object donation(@Valid @RequestBody Donation b) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO donation(id,donor,instance_id,library_id,quantity,received_on,notes) VALUES"
            + " (:id,:d,:i,:l,:q,:date,:n)",
        p(
            "id",
            id,
            "d",
            b.donor(),
            "i",
            b.instanceId(),
            "l",
            b.libraryId(),
            "q",
            b.barcodes().size(),
            "date",
            b.receivedOn(),
            "n",
            b.notes() == null ? "" : b.notes()));
    for (String barcode : b.barcodes()) {
      UUID item = inventory.add(b.instanceId(), b.libraryId(), barcode, "");
      db.update(
          "INSERT INTO catalog_task(id,item_id,notes) VALUES (:id,:i,:n)",
          p("id", UUID.randomUUID(), "i", item, "n", "Donación " + id));
    }
    db.audit("DONATION_RECEIVED", id);
    return p("id", id);
  }
}
