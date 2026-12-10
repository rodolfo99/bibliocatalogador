package org.biblioframe.server;

import static org.biblioframe.core.Db.p;

import java.util.*;
import org.biblioframe.catalog.CatalogService;
import org.biblioframe.core.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class Bootstrap implements ApplicationRunner {
  private final Db db;
  private final PasswordEncoder encoder;
  private final CatalogService catalog;
  private final Contracts.Inventory inventory;
  private final String username, password;
  private final boolean demo;

  public Bootstrap(
      Db db,
      PasswordEncoder encoder,
      CatalogService catalog,
      Contracts.Inventory inventory,
      @Value("${app.admin-user}") String username,
      @Value("${app.admin-password}") String password,
      @Value("${app.demo-data}") boolean demo) {
    this.db = db;
    this.encoder = encoder;
    this.catalog = catalog;
    this.inventory = inventory;
    this.username = username;
    this.password = password;
    this.demo = demo;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (db.count("SELECT count(*) FROM staff_user", p()) == 0) {
      if (password.length() < 12
          || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72
          || !username.matches("[a-z0-9._-]{3,80}"))
        throw new IllegalStateException(
            "Configure ADMIN_USER válido y ADMIN_PASSWORD con 12 caracteres como mínimo y hasta 72"
                + " bytes.");
      UUID id = UUID.randomUUID();
      db.update(
          "INSERT INTO staff_user(id,username,display_name,password_hash) VALUES"
              + " (:id,:u,'Administrador',:h)",
          p("id", id, "u", username, "h", encoder.encode(password)));
      db.update("INSERT INTO staff_role(user_id,role) VALUES (:id,'ADMIN')", p("id", id));
    }
    if (db.count("SELECT count(*) FROM library", p()) == 0)
      db.update(
          "INSERT INTO library(id,code,name) VALUES (:id,'CENTRAL','Biblioteca Central')",
          p("id", UUID.randomUUID()));
    if (demo && db.count("SELECT count(*) FROM bf_work", p()) == 0) seed();
  }

  private void seed() {
    UUID library = Db.uuid(db.one("SELECT id FROM library ORDER BY code LIMIT 1", p()).get("id"));
    String[][] examples = {
      {
        "El jardín de los algoritmos",
        "Ana Torres",
        "Una introducción imaginaria a los algoritmos y al pensamiento computacional.",
        "Computación",
        "004"
      },
      {
        "Atlas de la memoria",
        "Luis Rivera",
        "Ensayos ficticios sobre bibliotecas, comunidades y patrimonio documental.",
        "Bibliotecas",
        "020"
      },
      {
        "Horizontes de astronomía",
        "María Sol",
        "Un recorrido de demostración por el cielo y sus objetos.",
        "Astronomía",
        "520"
      }
    };
    int index = 1;
    for (var e : examples) {
      UUID author = UUID.randomUUID(), subject = UUID.randomUUID();
      db.update(
          "INSERT INTO bf_authority(id,label,kind) VALUES (:id,:l,'PERSON')",
          p("id", author, "l", e[1]));
      db.update(
          "INSERT INTO bf_authority(id,label,kind) VALUES (:id,:l,'TOPIC')",
          p("id", subject, "l", e[3]));
      var work =
          catalog.save(
              null,
              new CatalogService.Work(
                  e[0],
                  "",
                  "spa",
                  e[2],
                  e[4],
                  "DDC",
                  "PUBLISHED",
                  0,
                  List.of(new CatalogService.Contribution(author, "aut")),
                  List.of(subject)));
      var instance =
          catalog.instance(
              null,
              new CatalogService.Instance(
                  Db.uuid(work.get("id")),
                  e[0],
                  "",
                  "Ediciones de demostración",
                  "Colima",
                  2026,
                  "1ª edición",
                  "240 páginas",
                  "volume",
                  0));
      inventory.add(
          Db.uuid(instance.get("id")),
          library,
          String.format("BIB-%04d", index++),
          e[4] + " " + e[1].substring(0, 1));
    }
    db.update(
        "INSERT INTO patron(id,card_number,full_name,email,expires_on) VALUES"
            + " (:id,'LECTOR-001','Lector de demostración','',CURRENT_DATE+365)",
        p("id", UUID.randomUUID()));
    db.audit("DEMO_INITIALIZED", "fictional-data");
  }
}
