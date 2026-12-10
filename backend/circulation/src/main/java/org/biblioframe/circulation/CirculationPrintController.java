package org.biblioframe.circulation;

import static org.biblioframe.core.Db.p;

import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/circulation/print")
@PreAuthorize("hasAnyRole('ADMIN','LOANS')")
public class CirculationPrintController {
  private final Db db;

  public CirculationPrintController(Db db) {
    this.db = db;
  }

  @GetMapping(value = "/card/{id}", produces = "text/html;charset=UTF-8")
  public String card(@PathVariable UUID id) {
    var r = db.one("SELECT full_name,card_number,expires_on FROM patron WHERE id=:id", p("id", id));
    return Printout.page(
        "Credencial de biblioteca",
        "<h2>"
            + Printout.escape(r.get("fullName"))
            + "</h2><img alt='Número de lector' src='"
            + Printout.barcode(r.get("cardNumber").toString())
            + "'><p>"
            + Printout.escape(r.get("cardNumber"))
            + " · Vigente hasta "
            + Printout.escape(r.get("expiresOn"))
            + "</p>");
  }

  @GetMapping(value = "/ticket/{id}", produces = "text/html;charset=UTF-8")
  public String ticket(@PathVariable UUID id) {
    return Printout.page(
        "Comprobante de préstamo",
        Printout.table(
            db.list(
                "SELECT"
                    + " p.full_name,c.barcode,i.title,l.checked_out_at,l.due_on,l.returned_at,l.fine"
                    + " FROM loan l JOIN patron p ON p.id=l.patron_id JOIN bf_item c ON"
                    + " c.id=l.item_id JOIN bf_instance i ON i.id=c.instance_id WHERE l.id=:id",
                p("id", id))));
  }

  @GetMapping(value = "/certificate/{id}", produces = "text/html;charset=UTF-8")
  public String certificate(@PathVariable UUID id) {
    var r =
        db.one(
            "SELECT c.*,p.full_name,p.card_number FROM patron_certificate c JOIN patron p ON"
                + " p.id=c.patron_id WHERE c.id=:id",
            p("id", id));
    return Printout.page(
        "Constancia de no adeudo",
        "<p>Se hace constar que "
            + Printout.escape(r.get("fullName"))
            + ", con credencial "
            + Printout.escape(r.get("cardNumber"))
            + ", no registraba adeudos de material ni multas al expedir esta"
            + " constancia.</p><p>Fecha: "
            + Printout.escape(r.get("issuedAt"))
            + "</p><p>Folio: "
            + id
            + "</p><p>Expidió: "
            + Printout.escape(r.get("actor"))
            + "</p>");
  }
}
