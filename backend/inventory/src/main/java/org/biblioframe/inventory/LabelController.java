package org.biblioframe.inventory;

import static org.biblioframe.core.Db.p;

import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/print/labels")
@PreAuthorize("hasAnyRole('ADMIN','ANALYSIS','INVENTORY')")
public class LabelController {
  private final Db db;

  public LabelController(Db db) {
    this.db = db;
  }

  @GetMapping(produces = "text/html;charset=UTF-8")
  public String labels(@RequestParam List<String> barcodes) {
    Problem.require(!barcodes.isEmpty() && barcodes.size() <= 300, "Entre 1 y 300 etiquetas");
    var rows =
        db.list(
            "SELECT c.barcode,c.shelfmark,i.title,l.name FROM bf_item c JOIN bf_instance i ON"
                + " i.id=c.instance_id JOIN library l ON l.id=c.library_id WHERE c.barcode IN (:b)"
                + " ORDER BY c.barcode",
            p("b", barcodes));
    StringBuilder html = new StringBuilder("<div class='labels'>");
    for (var r : rows)
      html.append("<div class='label'>")
          .append(Printout.escape(r.get("name")))
          .append("<br>")
          .append(Printout.escape(r.get("shelfmark")))
          .append("<br><img alt='Código de barras' src='")
          .append(Printout.barcode(r.get("barcode").toString()))
          .append("'><br>")
          .append(Printout.escape(r.get("barcode")))
          .append("</div>");
    return Printout.page("Etiquetas de acervo", html.append("</div>").toString());
  }
}
