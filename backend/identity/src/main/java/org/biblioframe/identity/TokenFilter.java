package org.biblioframe.identity;

import static org.biblioframe.core.Db.p;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.biblioframe.core.Db;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class TokenFilter extends OncePerRequestFilter {
  private final Db db;

  public TokenFilter(Db db) {
    this.db = db;
  }

  public static String digest(String raw) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String header = request.getHeader("Authorization");
    if (header != null && header.startsWith("Bearer ") && header.length() < 300) {
      var users =
          db.list(
              "SELECT u.id,u.username FROM auth_token t JOIN staff_user u ON u.id=t.user_id WHERE"
                  + " t.token_hash=:h AND t.expires_at>now() AND u.active",
              p("h", digest(header.substring(7))));
      if (!users.isEmpty()) {
        var user = users.getFirst();
        var roles =
            db
                .list("SELECT role FROM staff_role WHERE user_id=:id", p("id", user.get("id")))
                .stream()
                .map(r -> new SimpleGrantedAuthority("ROLE_" + r.get("role")))
                .toList();
        SecurityContextHolder.getContext()
            .setAuthentication(
                new UsernamePasswordAuthenticationToken(user.get("username"), null, roles));
      }
    }
    chain.doFilter(request, response);
  }
}
