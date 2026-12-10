package org.biblioframe.administration;

import static org.biblioframe.core.Db.p;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/reports")
@PreAuthorize("hasRole('ADMIN')")
public class ReportsController {
  private final Db db;

  public ReportsController(Db db) {
    this.db = db;
  }

  @GetMapping("/{name}")
  public ResponseEntity<byte[]> report(@PathVariable String name) {
    String sql =
        switch (name) {
          case "catalog" ->
              "SELECT w.id AS work_id,w.title,w.language,w.status,i.id AS"
                  + " instance_id,i.isbn,i.publisher,i.publication_year FROM bf_work w LEFT JOIN"
                  + " bf_instance i ON i.work_id=w.id ORDER BY w.title,w.id";
          case "items" ->
              "SELECT c.barcode,i.title,l.name AS library,c.shelfmark,c.status FROM bf_item c JOIN"
                  + " bf_instance i ON i.id=c.instance_id JOIN library l ON l.id=c.library_id ORDER"
                  + " BY c.barcode";
          case "loans" ->
              "SELECT"
                  + " c.barcode,p.card_number,p.full_name,l.checked_out_at,l.due_on,l.returned_at,l.renewals,l.fine,l.fine_settled,l.fine_resolution"
                  + " FROM loan l JOIN bf_item c ON c.id=l.item_id JOIN patron p ON"
                  + " p.id=l.patron_id ORDER BY l.checked_out_at,l.id";
          case "services" ->
              "SELECT l.name AS library,s.kind,s.quantity,s.service_on,s.staff_username FROM"
                  + " library_service s JOIN library l ON l.id=s.library_id ORDER BY"
                  + " s.service_on,s.id";
          case "acquisitions" ->
              "SELECT reference,supplier,quantity,received,unit_price,currency,status FROM"
                  + " purchase_order ORDER BY created_at,id";
          default -> throw new Problem(404, "Reporte desconocido");
        };
    var rows = db.list(sql + " LIMIT 100001", p());
    if (rows.size() > 100000)
      throw new Problem(
          409,
          "El reporte supera 100 000 filas. Use una exportación administrativa de PostgreSQL.");
    StringBuilder csv = new StringBuilder("\ufeff");
    if (!rows.isEmpty()) {
      csv.append(line(rows.getFirst().keySet())).append("\r\n");
      for (var row : rows) csv.append(line(row.values())).append("\r\n");
    }
    db.audit("REPORT_EXPORTED", name);
    return ResponseEntity.ok()
        .header(
            HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=biblioframe-" + name + ".csv")
        .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
        .body(csv.toString().getBytes(StandardCharsets.UTF_8));
  }

  private String line(Collection<?> values) {
    return values.stream().map(this::cell).collect(java.util.stream.Collectors.joining(","));
  }

  private String cell(Object value) {
    String s = value == null ? "" : value.toString();
    // Evita que Excel interprete datos del catálogo como fórmulas ejecutables.
    if (!s.isEmpty() && "=+-@\t\r\n".indexOf(s.charAt(0)) >= 0) s = "'" + s;
    return "\"" + s.replace("\"", "\"\"") + "\"";
  }
}
