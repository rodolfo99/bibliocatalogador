package org.biblioframe.administration;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reports")
public class OperationalReportsController {
  private final Db db;

  public OperationalReportsController(Db db) {
    this.db = db;
  }

  private record Dataset(String name, String role, String sql) {}

  private static final Map<String, Dataset> DATA =
      Map.ofEntries(
          Map.entry(
              "catalog",
              new Dataset(
                  "Catálogo y materiales",
                  "ANALYSIS",
                  "SELECT w.id,w.title,w.language,w.status,coalesce(e.material,'BOOK') AS"
                      + " material,(SELECT count(*) FROM bf_instance i JOIN bf_item c ON"
                      + " c.instance_id=i.id WHERE i.work_id=w.id) AS copies FROM bf_work w LEFT"
                      + " JOIN catalog_extension e ON e.work_id=w.id")),
          Map.entry(
              "inventory",
              new Dataset(
                  "Acervo y existencias",
                  "INVENTORY",
                  "SELECT c.barcode,i.title,l.name AS library,c.status,c.shelfmark FROM bf_item c"
                      + " JOIN bf_instance i ON i.id=c.instance_id JOIN library l ON"
                      + " l.id=c.library_id")),
          Map.entry(
              "loans",
              new Dataset(
                  "Préstamos y sanciones",
                  "LOANS",
                  "SELECT"
                      + " p.full_name,p.card_number,i.title,c.barcode,l.kind,l.checked_out_at,l.due_on,l.returned_at,l.fine,l.fine_settled,l.staff_username"
                      + " FROM loan l JOIN patron p ON p.id=l.patron_id JOIN bf_item c ON"
                      + " c.id=l.item_id JOIN bf_instance i ON i.id=c.instance_id")),
          Map.entry(
              "acquisitions",
              new Dataset(
                  "Pedidos y presupuesto",
                  "ACQUISITIONS",
                  "SELECT"
                      + " o.reference,o.supplier,o.quantity,o.received,o.unit_price,o.currency,o.status,f.name"
                      + " AS fund FROM purchase_order o LEFT JOIN acquisition_fund f ON"
                      + " f.id=o.fund_id")),
          Map.entry(
              "productivity",
              new Dataset(
                  "Productividad de catalogación",
                  "ANALYSIS",
                  "SELECT coalesce(assignee,'Sin asignar') AS analyst,status,count(*) AS total FROM"
                      + " catalog_task GROUP BY assignee,status")),
          Map.entry(
              "services",
              new Dataset(
                  "Uso de espacios y equipos",
                  "SERVICES",
                  "SELECT r.name,r.kind,p.full_name,b.starts_at,b.ends_at,b.status FROM"
                      + " service_booking b JOIN service_resource r ON r.id=b.resource_id JOIN"
                      + " patron p ON p.id=b.patron_id")),
          Map.entry(
              "fines",
              new Dataset(
                  "Multas por bibliotecario",
                  "LOANS",
                  "SELECT staff_username,fine_resolution,count(*) AS total,sum(fine) AS amount FROM"
                      + " loan WHERE fine>0 GROUP BY staff_username,fine_resolution")),
          Map.entry(
              "serials",
              new Dataset(
                  "Fascículos y retrasos",
                  "ANALYSIS",
                  "SELECT i.title,n.label,n.expected_on,n.received_on FROM serial_issue n JOIN"
                      + " serial_subscription s ON s.id=n.subscription_id JOIN bf_instance i ON"
                      + " i.id=s.instance_id")),
          Map.entry(
              "discard",
              new Dataset(
                  "Propuesta de descarte por circulación",
                  "INVENTORY",
                  "SELECT c.barcode,i.title,c.status,c.created_at,max(l.checked_out_at) AS"
                      + " last_loan,count(l.id) AS loans FROM bf_item c JOIN bf_instance i ON"
                      + " i.id=c.instance_id LEFT JOIN loan l ON l.item_id=c.id GROUP BY"
                      + " c.id,i.title")));

  private Dataset dataset(String key) {
    var d = DATA.get(key);
    if (d == null) throw new Problem(404, "Reporte desconocido");
    Actor.allowed(Actor.role("ADMIN") || Actor.role(d.role()));
    return d;
  }

  @GetMapping
  public Object list() {
    return DATA.entrySet().stream()
        .filter(e -> Actor.role("ADMIN") || Actor.role(e.getValue().role()))
        .map(e -> p("id", e.getKey(), "name", e.getValue().name()))
        .toList();
  }

  private List<Map<String, Object>> rows(String key, String q, String columns) {
    var d = dataset(key);
    var rows = db.list(d.sql() + " LIMIT 10001", p());
    if (rows.size() > 10000)
      throw new Problem(
          409, "El reporte supera 10 000 filas. Use la exportación administrativa completa.");
    Set<String> selected =
        columns.isBlank() ? Set.of() : new LinkedHashSet<>(Arrays.asList(columns.split(",")));
    if (!rows.isEmpty())
      Problem.require(rows.getFirst().keySet().containsAll(selected), "Columna desconocida");
    return rows.stream()
        .filter(
            r ->
                q.isBlank()
                    || r.values().stream()
                        .anyMatch(
                            v ->
                                v != null
                                    && v.toString()
                                        .toLowerCase(Locale.ROOT)
                                        .contains(q.toLowerCase(Locale.ROOT))))
        .map(
            r -> {
              if (selected.isEmpty()) return r;
              Map<String, Object> x = new LinkedHashMap<>();
              for (String c : selected) x.put(c, r.get(c));
              return x;
            })
        .toList();
  }

  @GetMapping("/{key}")
  public Object data(
      @PathVariable String key,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String columns) {
    return rows(key, q, columns);
  }

  @GetMapping("/{key}/export")
  public org.springframework.http.ResponseEntity<byte[]> export(
      @PathVariable String key,
      @RequestParam(defaultValue = "csv") String format,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String columns) {
    var rows = rows(key, q, columns);
    String result;
    String type;
    if (format.equals("html")) {
      result = Printout.page(dataset(key).name(), Printout.table(rows));
      type = "text/html;charset=UTF-8";
    } else if (format.equals("csv")) {
      StringBuilder b = new StringBuilder("\ufeff");
      if (!rows.isEmpty()) {
        b.append(line(rows.getFirst().keySet()));
        for (var r : rows) b.append(line(r.values()));
      }
      result = b.toString();
      type = "text/csv;charset=UTF-8";
    } else throw new Problem(400, "Formato CSV o HTML");
    db.audit("REPORT_EXPORTED", key);
    return org.springframework.http.ResponseEntity.ok()
        .contentType(org.springframework.http.MediaType.parseMediaType(type))
        .header("Content-Disposition", "attachment; filename=\"" + key + "." + format + "\"")
        .body(result.getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }

  private String line(Collection<?> values) {
    return values.stream()
            .map(
                v -> {
                  String s = v == null ? "" : v.toString();
                  if (!s.isEmpty() && "=+-@\t\r\n".indexOf(s.charAt(0)) >= 0) s = "'" + s;
                  return "\"" + s.replace("\"", "\"\"") + "\"";
                })
            .collect(java.util.stream.Collectors.joining(","))
        + "\r\n";
  }

  public record Saved(
      @NotBlank @Size(max = 150) String name,
      @NotBlank String dataset,
      @NotNull @Size(max = 1000) String columnsCsv) {}

  @GetMapping("/saved/views")
  public Object saved() {
    return db.list(
        "SELECT * FROM saved_report WHERE created_by=:u ORDER BY name", p("u", Actor.name()));
  }

  @PostMapping("/saved/views")
  @Transactional
  public Object save(@Valid @RequestBody Saved b) {
    rows(b.dataset(), "", b.columnsCsv());
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO saved_report(id,name,dataset,columns_csv,created_by) VALUES (:id,:n,:d,:c,:u)",
        p("id", id, "n", b.name(), "d", b.dataset(), "c", b.columnsCsv(), "u", Actor.name()));
    return p("id", id);
  }
}
