package org.biblioframe.core;

import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** SQL parametrizado. La API utiliza camelCase; las tablas utilizan snake_case. */
@Component
public class Db {
  private final NamedParameterJdbcTemplate jdbc;

  public Db(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public static Map<String, Object> p(Object... args) {
    var result = new HashMap<String, Object>();
    for (int i = 0; i < args.length; i += 2) result.put(args[i].toString(), args[i + 1]);
    return result;
  }

  public List<Map<String, Object>> list(String sql, Map<String, ?> p) {
    return jdbc.queryForList(sql, p).stream()
        .map(
            row -> {
              Map<String, Object> out = new LinkedHashMap<>();
              row.forEach(
                  (key, value) -> {
                    StringBuilder b = new StringBuilder();
                    boolean upper = false;
                    for (char c : key.toCharArray()) {
                      if (c == '_') upper = true;
                      else {
                        b.append(upper ? Character.toUpperCase(c) : c);
                        upper = false;
                      }
                    }
                    out.put(b.toString(), value);
                  });
              return out;
            })
        .toList();
  }

  public Map<String, Object> one(String sql, Map<String, ?> p) {
    var rows = list(sql, p);
    if (rows.isEmpty()) throw new Problem(404, "Registro no encontrado");
    return rows.getFirst();
  }

  public long count(String sql, Map<String, ?> p) {
    Long n = jdbc.queryForObject(sql, p, Long.class);
    return n == null ? 0 : n;
  }

  public int update(String sql, Map<String, ?> p) {
    return jdbc.update(sql, p);
  }

  public void audit(String action, Object target) {
    var auth =
        org.springframework.security.core.context.SecurityContextHolder.getContext()
            .getAuthentication();
    update(
        "INSERT INTO audit_log(actor,action,target) VALUES (:a,:b,:c)",
        p("a", auth == null ? "system" : auth.getName(), "b", action, "c", String.valueOf(target)));
  }

  public void dirty(UUID workId) {
    update(
        "INSERT INTO rdf_outbox(work_id) VALUES (:id) ON CONFLICT(work_id) DO UPDATE SET"
            + " queued_at=now()",
        p("id", workId));
  }

  public Map<String, Object> page(
      String select, String count, Map<String, Object> params, int page, int size) {
    if (page < 0 || size < 1 || size > 100)
      throw new Problem(400, "Página >= 0 y tamaño entre 1 y 100");
    params = new HashMap<>(params);
    params.put("lim", size);
    params.put("off", (long) page * size);
    return p(
        "items",
        list(select + " LIMIT :lim OFFSET :off", params),
        "total",
        count(count, params),
        "page",
        page,
        "size",
        size);
  }

  public static UUID uuid(Object v) {
    return UUID.fromString(v.toString());
  }
}
