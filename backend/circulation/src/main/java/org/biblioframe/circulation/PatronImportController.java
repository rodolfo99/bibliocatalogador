package org.biblioframe.circulation;

import static org.biblioframe.core.Db.p;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/circulation/import")
@PreAuthorize("hasAnyRole('ADMIN','LOANS')")
public class PatronImportController {
  private final Db db;

  public PatronImportController(Db db) {
    this.db = db;
  }

  static List<List<String>> csv(String input) {
    List<List<String>> rows = new ArrayList<>();
    List<String> row = new ArrayList<>();
    StringBuilder field = new StringBuilder();
    boolean quote = false;
    for (int i = 0; i < input.length(); i++) {
      char c = input.charAt(i);
      if (c == '"') {
        if (quote && i + 1 < input.length() && input.charAt(i + 1) == '"') {
          field.append('"');
          i++;
        } else quote = !quote;
      } else if (c == ',' && !quote) {
        row.add(field.toString());
        field.setLength(0);
      } else if ((c == '\n' || c == '\r') && !quote) {
        if (c == '\r' && i + 1 < input.length() && input.charAt(i + 1) == '\n') i++;
        row.add(field.toString());
        field.setLength(0);
        if (row.stream().anyMatch(x -> !x.isBlank())) rows.add(row);
        row = new ArrayList<>();
      } else field.append(c);
    }
    Problem.require(!quote, "Comillas CSV sin cerrar");
    if (!field.isEmpty() || !row.isEmpty()) {
      row.add(field.toString());
      rows.add(row);
    }
    return rows;
  }

  @PostMapping("/patrons")
  @Transactional
  public Object patrons(@RequestParam MultipartFile file) throws IOException {
    if (file.isEmpty() || file.getSize() > 5 * 1024 * 1024)
      throw new Problem(400, "CSV de hasta 5 MiB");
    var rows = csv(new String(file.getBytes(), StandardCharsets.UTF_8).replaceFirst("^\uFEFF", ""));
    Problem.require(rows.size() > 1 && rows.size() <= 10001, "CSV entre 1 y 10 000 lectores");
    Problem.require(
        rows.getFirst().equals(List.of("cardNumber", "fullName", "email", "active", "expiresOn")),
        "Encabezado: cardNumber,fullName,email,active,expiresOn");
    int count = 0;
    for (var row : rows.subList(1, rows.size())) {
      Problem.require(row.size() == 5, "Cada fila debe contener 5 columnas");
      String card = row.get(0).strip(), name = row.get(1).strip(), email = row.get(2).strip();
      Problem.require(
          !card.isEmpty()
              && card.length() <= 80
              && !name.isEmpty()
              && name.length() <= 250
              && email.length() <= 254,
          "Datos de lector inválidos");
      Problem.require(
          email.isEmpty() || email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"),
          "Correo inválido en lector " + card);
      Problem.require(Set.of("true", "false").contains(row.get(3)), "Activo debe ser true o false");
      LocalDate expiry;
      try {
        expiry = LocalDate.parse(row.get(4));
      } catch (Exception e) {
        throw new Problem(400, "Vigencia debe ser AAAA-MM-DD");
      }
      db.update(
          "INSERT INTO patron(id,card_number,full_name,email,active,expires_on) VALUES"
              + " (:id,:c,:n,:e,:a,:x) ON CONFLICT(card_number) DO UPDATE SET"
              + " full_name=excluded.full_name,email=excluded.email,active=excluded.active,expires_on=excluded.expires_on,version=patron.version+1",
          p(
              "id",
              UUID.randomUUID(),
              "c",
              card,
              "n",
              name,
              "e",
              email,
              "a",
              Boolean.parseBoolean(row.get(3)),
              "x",
              expiry));
      count++;
    }
    db.audit("PATRONS_IMPORTED", count);
    return p("count", count);
  }

  @PostMapping("/photos/{id}")
  @Transactional
  public Object photo(@PathVariable UUID id, @RequestParam MultipartFile file) throws IOException {
    if (file.isEmpty() || file.getSize() > 1024 * 1024)
      throw new Problem(400, "Fotografía PNG/JPEG de hasta 1 MiB");
    byte[] b = file.getBytes();
    boolean png = b.length > 8 && b[0] == (byte) 137 && b[1] == 80 && b[2] == 78 && b[3] == 71,
        jpeg = b.length > 3 && b[0] == (byte) 255 && b[1] == (byte) 216 && b[2] == (byte) 255;
    Problem.require(png || jpeg, "Solo PNG o JPEG");
    Problem.require(
        db.update("UPDATE patron SET photo=:b,version=version+1 WHERE id=:id", p("id", id, "b", b))
            == 1,
        "Lector inexistente");
    db.audit("PATRON_PHOTO", id);
    return p("id", id);
  }

  @GetMapping("/photos/{id}")
  public ResponseEntity<byte[]> photo(@PathVariable UUID id) {
    byte[] b = (byte[]) db.one("SELECT photo FROM patron WHERE id=:id", p("id", id)).get("photo");
    if (b == null) throw new Problem(404, "Sin fotografía");
    return ResponseEntity.ok()
        .contentType(b[0] == (byte) 137 ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG)
        .header("Cache-Control", "private, no-store")
        .header("X-Content-Type-Options", "nosniff")
        .body(b);
  }
}
