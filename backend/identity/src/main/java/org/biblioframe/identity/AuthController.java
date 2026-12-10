package org.biblioframe.identity;

import static org.biblioframe.core.Db.p;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.*;
import java.util.*;
import org.biblioframe.core.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
  private final Db db;
  private final PasswordEncoder encoder;
  private final SecureRandom random = new SecureRandom();
  private final Map<String, List<Long>> attempts = new HashMap<>();
  private final String dummy;

  public AuthController(Db db, PasswordEncoder encoder) {
    this.db = db;
    this.encoder = encoder;
    dummy = encoder.encode("no-real-account-password");
  }

  public record Login(
      @NotBlank @Size(max = 80) String username, @NotBlank @Size(max = 72) String password) {}

  private synchronized void throttle(String key) {
    long now = System.currentTimeMillis();
    attempts
        .entrySet()
        .removeIf(e -> e.getValue().isEmpty() || e.getValue().getLast() < now - 60000);
    if (attempts.size() >= 10000 && !attempts.containsKey(key))
      throw new Problem(429, "Intente de nuevo más tarde.");
    var times = attempts.computeIfAbsent(key, x -> new ArrayList<>());
    times.removeIf(t -> t < now - 60000);
    if (times.size() >= 10) throw new Problem(429, "Demasiados intentos. Espere un minuto.");
    times.add(now);
  }

  @PostMapping("/login")
  @Transactional
  public Map<String, Object> login(
      @Valid @RequestBody Login body, jakarta.servlet.http.HttpServletRequest request) {
    String name = body.username().strip().toLowerCase(Locale.ROOT);
    throttle("u:" + name);
    throttle("ip:" + request.getRemoteAddr());
    var found = db.list("SELECT * FROM staff_user WHERE username=:u", p("u", name));
    String hash = found.isEmpty() ? dummy : found.getFirst().get("passwordHash").toString();
    boolean valid = encoder.matches(body.password(), hash);
    if (!valid || found.isEmpty() || !Boolean.TRUE.equals(found.getFirst().get("active")))
      throw new Problem(401, "Usuario o contraseña incorrectos");
    var u = found.getFirst();
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    db.update("DELETE FROM auth_token WHERE expires_at<=now()", p());
    db.update(
        "INSERT INTO auth_token(token_hash,user_id,expires_at) VALUES (:h,:id,now()+interval '8"
            + " hours')",
        p("h", TokenFilter.digest(token), "id", u.get("id")));
    db.audit("AUTH_LOGIN", name);
    return p("token", token, "user", profile(name));
  }

  private Map<String, Object> profile(String username) {
    var u =
        db.one(
            "SELECT id,username,display_name FROM staff_user WHERE username=:u", p("u", username));
    u.put(
        "roles",
        db
            .list(
                "SELECT role FROM staff_role WHERE user_id=:id ORDER BY role", p("id", u.get("id")))
            .stream()
            .map(r -> r.get("role"))
            .toList());
    return u;
  }

  @GetMapping("/me")
  public Map<String, Object> me(Principal user) {
    return profile(user.getName());
  }

  @PostMapping("/logout")
  public void logout(@RequestHeader("Authorization") String header) {
    db.update(
        "DELETE FROM auth_token WHERE token_hash=:h",
        p("h", TokenFilter.digest(header.substring(7))));
  }

  public record Password(
      @NotBlank @Size(max = 72) String currentPassword,
      @NotBlank @Size(min = 12, max = 72) String newPassword) {}

  @PostMapping("/password")
  @Transactional
  public void password(@Valid @RequestBody Password body, Principal user) {
    if (body.newPassword().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
      throw new Problem(400, "La contraseña supera 72 bytes");
    var u = db.one("SELECT * FROM staff_user WHERE username=:u FOR UPDATE", p("u", user.getName()));
    if (!encoder.matches(body.currentPassword(), u.get("passwordHash").toString()))
      throw new Problem(403, "Contraseña actual incorrecta");
    db.update(
        "UPDATE staff_user SET password_hash=:h WHERE id=:id",
        p("id", u.get("id"), "h", encoder.encode(body.newPassword())));
    db.update("DELETE FROM auth_token WHERE user_id=:id", p("id", u.get("id")));
    db.audit("PASSWORD_CHANGED", u.get("id"));
  }
}
