package org.biblioframe.administration;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {
  private final Db db;
  private final PasswordEncoder encoder;
  private static final Set<String> ROLES =
      Set.of(
          "ADMIN",
          "ANALYSIS",
          "INVENTORY",
          "LOANS",
          "ACQUISITIONS",
          "SERVICES",
          "QUERY",
          "REPOSITORY",
          "REPOSITORY_REVIEW");

  public AdminController(Db db, PasswordEncoder encoder) {
    this.db = db;
    this.encoder = encoder;
  }

  @GetMapping("/users")
  public List<Map<String, Object>> users() {
    var rows =
        db.list(
            "SELECT id,username,display_name,active,created_at FROM staff_user ORDER BY username"
                + " LIMIT 1000",
            p());
    for (var u : rows)
      u.put(
          "roles",
          db
              .list(
                  "SELECT role FROM staff_role WHERE user_id=:id ORDER BY role",
                  p("id", u.get("id")))
              .stream()
              .map(x -> x.get("role"))
              .toList());
    return rows;
  }

  public record User(
      @NotBlank @Pattern(regexp = "[a-z0-9._-]{3,80}") String username,
      @NotBlank @Size(max = 180) String displayName,
      @Size(max = 72) String password,
      boolean active,
      @NotEmpty Set<String> roles) {}

  @PostMapping("/users")
  @Transactional
  public Map<String, Object> add(@Valid @RequestBody User b) {
    return save(null, b);
  }

  @PutMapping("/users/{id}")
  @Transactional
  public Map<String, Object> update(@PathVariable UUID id, @Valid @RequestBody User b) {
    return save(id, b);
  }

  private Map<String, Object> save(UUID id, User b) {
    // Una única fila de coordinación evita eliminar a los últimos dos administradores a la vez.
    db.one("SELECT id FROM loan_policy WHERE id=1 FOR UPDATE", p());
    Problem.require(ROLES.containsAll(b.roles()), "Hay un rol desconocido");
    boolean create = id == null;
    if (create) id = UUID.randomUUID();
    else {
      var old = db.one("SELECT username FROM staff_user WHERE id=:id FOR UPDATE", p("id", id));
      Problem.require(
          old.get("username").equals(b.username()),
          "El identificador de acceso no puede modificarse");
      if (!b.active() || !b.roles().contains("ADMIN"))
        Problem.require(
            db.count(
                    "SELECT count(*) FROM staff_user u JOIN staff_role r ON r.user_id=u.id WHERE"
                        + " u.active AND r.role='ADMIN' AND u.id<>:id",
                    p("id", id))
                > 0,
            "Debe conservar al menos un administrador activo");
    }
    String password = b.password() == null ? "" : b.password();
    if (create || !password.isEmpty()) {
      if (password.length() < 12
          || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
        throw new Problem(
            400, "La contraseña debe tener al menos 12 caracteres y como máximo 72 bytes");
    }
    var data = p("id", id, "u", b.username(), "n", b.displayName(), "a", b.active());
    if (create) {
      data.put("h", encoder.encode(password));
      db.update(
          "INSERT INTO staff_user(id,username,display_name,password_hash,active) VALUES"
              + " (:id,:u,:n,:h,:a)",
          data);
    } else {
      db.update("UPDATE staff_user SET display_name=:n,active=:a WHERE id=:id", data);
      if (!password.isEmpty())
        db.update(
            "UPDATE staff_user SET password_hash=:h WHERE id=:id",
            p("id", id, "h", encoder.encode(password)));
      db.update("DELETE FROM auth_token WHERE user_id=:id", data);
    }
    db.update("DELETE FROM staff_role WHERE user_id=:id", data);
    for (String role : b.roles())
      db.update("INSERT INTO staff_role(user_id,role) VALUES (:id,:r)", p("id", id, "r", role));
    db.audit("STAFF_SAVED", id);
    return p("id", id);
  }

  public record Library(
      @NotBlank @Size(max = 30) String code, @NotBlank @Size(max = 200) String name) {}

  @PostMapping("/libraries")
  @Transactional
  public Map<String, Object> library(@Valid @RequestBody Library b) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO library(id,code,name) VALUES (:id,:c,:n)",
        p("id", id, "c", b.code(), "n", b.name()));
    db.audit("LIBRARY_CREATED", id);
    return p("id", id);
  }

  @GetMapping("/policy")
  public Map<String, Object> policy() {
    return db.one("SELECT * FROM loan_policy WHERE id=1", p());
  }

  public record Policy(
      @Min(1) @Max(365) int loanDays,
      @Min(1) @Max(100) int maxLoans,
      @Min(0) @Max(20) int maxRenewals,
      @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal finePerDay) {}

  @PutMapping("/policy")
  @Transactional
  public void policy(@Valid @RequestBody Policy b) {
    db.update(
        "UPDATE loan_policy SET loan_days=:d,max_loans=:l,max_renewals=:r,fine_per_day=:f WHERE"
            + " id=1",
        p("d", b.loanDays(), "l", b.maxLoans(), "r", b.maxRenewals(), "f", b.finePerDay()));
    db.audit("POLICY_UPDATED", 1);
  }

  @GetMapping("/dashboard")
  public Map<String, Object> dashboard() {
    var r =
        db.one(
            """
SELECT (SELECT count(*) FROM bf_work) AS works,(SELECT count(*) FROM bf_instance) AS instances,
(SELECT count(*) FROM bf_item) AS items,(SELECT count(*) FROM patron) AS patrons,
(SELECT count(*) FROM loan WHERE returned_at IS NULL) AS open_loans,
(SELECT count(*) FROM loan WHERE returned_at IS NULL AND due_on<CURRENT_DATE) AS overdue,
(SELECT count(*) FROM rdf_outbox) AS rdf_pending,
(SELECT coalesce(sum(fine),0) FROM loan WHERE NOT fine_settled) AS unpaid_fines
""",
            p());
    r.put("uptimeSeconds", ManagementFactory.getRuntimeMXBean().getUptime() / 1000);
    r.put("javaVersion", System.getProperty("java.version"));
    r.put("database", db.one("SELECT version() AS version", p()).get("version"));
    r.put(
        "itemsByStatus",
        db.list(
            "SELECT status,count(*) AS total FROM bf_item GROUP BY status ORDER BY status", p()));
    return r;
  }

  @GetMapping("/audit")
  public Map<String, Object> audit(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
    return db.page(
        "SELECT * FROM audit_log ORDER BY id DESC",
        "SELECT count(*) FROM audit_log",
        p(),
        page,
        size);
  }

  @PostMapping("/rdf/rebuild")
  @Transactional
  public Map<String, Object> rebuild() {
    int n =
        db.update(
            "INSERT INTO rdf_outbox(work_id) SELECT id FROM bf_work ON CONFLICT(work_id) DO UPDATE"
                + " SET queued_at=now()",
            p());
    db.audit("RDF_REBUILD_QUEUED", n);
    return p("queued", n);
  }
}
