package org.biblioframe.discovery;

import static org.biblioframe.core.Db.p;

import java.util.*;
import org.biblioframe.core.Db;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reference")
public class ReferenceController {
  private final Db db;

  public ReferenceController(Db db) {
    this.db = db;
  }

  @GetMapping("/libraries")
  public List<Map<String, Object>> libraries() {
    return db.list("SELECT * FROM library ORDER BY name", p());
  }

  @GetMapping("/instances")
  public Map<String, Object> instances(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "50") int size) {
    String from = " FROM bf_instance WHERE title ILIKE :q OR isbn ILIKE :q";
    return db.page(
        "SELECT id,work_id,title,isbn,edition,publication_year" + from + " ORDER BY title,id",
        "SELECT count(*)" + from,
        p("q", "%" + q + "%"),
        page,
        size);
  }
}
