package org.biblioframe.discovery;

import static org.biblioframe.core.Db.p;

import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reference/v2")
public class ReferenceV2Controller {
  private final Db db;

  public ReferenceV2Controller(Db db) {
    this.db = db;
  }

  @GetMapping
  public Object entries(@RequestParam(defaultValue = "") String kind) {
    return db.list(
        "SELECT * FROM reference_entry WHERE active AND (:k='' OR kind=:k) ORDER BY kind,name LIMIT"
            + " 1000",
        p("k", kind));
  }

  @GetMapping("/works")
  public Object works(@RequestParam(defaultValue = "") String q) {
    return db.page(
        "SELECT id,title FROM bf_work WHERE title ILIKE :q ORDER BY title",
        "SELECT count(*) FROM bf_work WHERE title ILIKE :q",
        p("q", "%" + q + "%"),
        0,
        100);
  }

  @GetMapping("/items")
  public Object items(@RequestParam(defaultValue = "") String q) {
    String f =
        " FROM bf_item c JOIN bf_instance i ON i.id=c.instance_id WHERE c.barcode ILIKE :q OR"
            + " i.title ILIKE :q";
    return db.page(
        "SELECT c.id,c.barcode||' · '||i.title AS title" + f + " ORDER BY c.barcode",
        "SELECT count(*)" + f,
        p("q", "%" + q + "%"),
        0,
        100);
  }

  @GetMapping("/patrons")
  @PreAuthorize("hasAnyRole('ADMIN','LOANS','SERVICES')")
  public Object patrons(@RequestParam(defaultValue = "") String q) {
    return db.page(
        "SELECT id,card_number,full_name AS title FROM patron WHERE full_name ILIKE :q OR"
            + " card_number ILIKE :q ORDER BY full_name",
        "SELECT count(*) FROM patron WHERE full_name ILIKE :q OR card_number ILIKE :q",
        p("q", "%" + q + "%"),
        0,
        100);
  }

  @GetMapping("/analysts")
  @PreAuthorize("hasAnyRole('ADMIN','ANALYSIS','ACQUISITIONS')")
  public Object analysts() {
    return db.list(
        "SELECT u.id,u.username,u.display_name AS name FROM staff_user u WHERE active AND"
            + " EXISTS(SELECT 1 FROM staff_role r WHERE r.user_id=u.id AND r.role IN"
            + " ('ADMIN','ANALYSIS')) ORDER BY username",
        p());
  }
}
