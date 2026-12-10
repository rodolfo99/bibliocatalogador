package org.biblioframe.core;

import org.springframework.security.core.context.SecurityContextHolder;

public final class Actor {
  private Actor() {}

  public static String name() {
    var a = SecurityContextHolder.getContext().getAuthentication();
    return a == null ? "system" : a.getName();
  }

  public static boolean role(String role) {
    var a = SecurityContextHolder.getContext().getAuthentication();
    return a != null
        && a.getAuthorities().stream().anyMatch(x -> x.getAuthority().equals("ROLE_" + role));
  }

  public static void allowed(boolean condition) {
    if (!condition) throw new Problem(403, "No tiene permiso para esta operación");
  }
}
