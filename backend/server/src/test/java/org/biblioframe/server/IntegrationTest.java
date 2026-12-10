package org.biblioframe.server;

import static org.biblioframe.core.Db.p;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.biblioframe.catalog.CatalogService;
import org.biblioframe.circulation.CirculationService;
import org.biblioframe.core.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(username = "qa", roles = "ADMIN")
class IntegrationTest {
  static PostgreSQLContainer<?> postgres;

  @DynamicPropertySource
  static void configure(DynamicPropertyRegistry props) {
    String external = System.getenv("BF_TEST_DB_URL");
    if (external == null || external.isBlank()) {
      postgres = new PostgreSQLContainer<>("postgres:17.11-alpine");
      postgres.start();
      props.add("spring.datasource.url", postgres::getJdbcUrl);
      props.add("spring.datasource.username", postgres::getUsername);
      props.add("spring.datasource.password", postgres::getPassword);
    } else {
      props.add("spring.datasource.url", () -> external);
      props.add(
          "spring.datasource.username",
          () -> System.getenv().getOrDefault("BF_TEST_DB_USER", "biblioframe"));
      props.add(
          "spring.datasource.password",
          () -> System.getenv().getOrDefault("BF_TEST_DB_PASSWORD", "biblioframe"));
    }
    props.add("app.admin-user", () -> "admin");
    props.add("app.admin-password", () -> "Only-For-Tests-123456!");
    props.add("app.demo-data", () -> false);
    props.add("app.rdf-directory", () -> ":memory:");
    props.add("app.base-uri", () -> "https://library.example/api/public/resources/");
  }

  @Autowired Db db;
  @Autowired CatalogService catalog;
  @Autowired Contracts.Inventory inventory;
  @Autowired CirculationService circulation;
  @Autowired MockMvc mvc;
  @Autowired org.biblioframe.rdf.RdfProjection rdf;
  @Autowired ObjectMapper json;

  record Fixture(UUID work, UUID instance, UUID item, String barcode, UUID library) {}

  Fixture fixture() {
    var work =
        catalog.save(
            null,
            new CatalogService.Work(
                "QA " + UUID.randomUUID(),
                "",
                "spa",
                "",
                "020",
                "DDC",
                "PUBLISHED",
                0,
                List.of(),
                List.of()));
    var edition =
        catalog.instance(
            null,
            new CatalogService.Instance(
                Db.uuid(work.get("id")),
                "Edición QA",
                "",
                "",
                "",
                2026,
                "1",
                "100 páginas",
                "volume",
                0));
    UUID library = Db.uuid(db.one("SELECT id FROM library ORDER BY code LIMIT 1", p()).get("id"));
    String barcode = "QA-" + UUID.randomUUID();
    UUID item = inventory.add(Db.uuid(edition.get("id")), library, barcode, "QA");
    return new Fixture(Db.uuid(work.get("id")), Db.uuid(edition.get("id")), item, barcode, library);
  }

  UUID reader(LocalDate expiry) {
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO patron(id,card_number,full_name,expires_on) VALUES (:id,:card,'Lector de"
            + " prueba',:expires)",
        p("id", id, "card", id.toString(), "expires", expiry));
    return id;
  }

  @AfterEach
  void policy() {
    db.update(
        "UPDATE loan_policy SET loan_days=14,max_loans=5,max_renewals=2,fine_per_day=2 WHERE id=1",
        p());
  }

  @Test
  void sparqlQueryExecutesAgainstProjectedGraph() throws Exception {
    var f = fixture();
    rdf.synchronize();
    String uri = "https://library.example/api/public/resources/works/" + f.work();
    String query =
        "SELECT ?obra WHERE { VALUES ?obra { <"
            + uri
            + "> } ?obra a <http://id.loc.gov/ontologies/bibframe/Work> }";
    mvc.perform(
            post("/api/rdf/select")
                .contentType("application/json")
                .content(json.writeValueAsString(p("query", query))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.results.bindings[0].obra.value").value(uri));
  }

  @Test
  void fineUsesOriginalTariffAndLateDays() {
    var f = fixture();
    UUID reader = reader(LocalDate.now().plusYears(1));
    db.update("UPDATE loan_policy SET fine_per_day=7.50 WHERE id=1", p());
    var loan = circulation.checkout(reader, f.barcode(), "qa");
    UUID id = Db.uuid(loan.get("id"));
    db.update("UPDATE loan SET due_on=CURRENT_DATE-3 WHERE id=:id", p("id", id));
    db.update("UPDATE loan_policy SET fine_per_day=100 WHERE id=1", p());
    var returned = circulation.giveBack(id);
    assertEquals(
        0, new BigDecimal("22.50").compareTo(new BigDecimal(returned.get("fine").toString())));
    assertThrows(Problem.class, () -> circulation.checkout(reader, f.barcode(), "qa"));
    circulation.settle(id, "WAIVED");
    assertNotNull(circulation.checkout(reader, f.barcode(), "qa").get("id"));
  }

  @Test
  void expiredReaderIsRejected() {
    var f = fixture();
    UUID reader = reader(LocalDate.now().minusDays(1));
    Problem e = assertThrows(Problem.class, () -> circulation.checkout(reader, f.barcode(), "qa"));
    assertEquals(409, e.status);
    assertEquals(0, db.count("SELECT count(*) FROM loan WHERE item_id=:id", p("id", f.item())));
  }

  @Test
  void simultaneousCheckoutsHaveOnlyOneWinner() throws Exception {
    var f = fixture();
    UUID a = reader(LocalDate.now().plusYears(1)), b = reader(LocalDate.now().plusYears(1));
    var gate = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      List<Future<Boolean>> results = new ArrayList<>();
      for (UUID patron : List.of(a, b))
        results.add(
            pool.submit(
                () -> {
                  gate.await();
                  try {
                    circulation.checkout(patron, f.barcode(), "qa");
                    return true;
                  } catch (Problem e) {
                    assertEquals(409, e.status);
                    return false;
                  }
                }));
      gate.countDown();
      int accepted = 0;
      for (var result : results) if (result.get(30, TimeUnit.SECONDS)) accepted++;
      assertEquals(1, accepted);
      assertEquals(
          1,
          db.count(
              "SELECT count(*) FROM loan WHERE item_id=:id AND returned_at IS NULL",
              p("id", f.item())));
    }
  }

  @Test
  void duplicateInReceiptRollsBackWholeBatch() throws Exception {
    var f = fixture();
    UUID order = UUID.randomUUID();
    String barcode = "QA-new-" + UUID.randomUUID();
    db.update(
        "INSERT INTO"
            + " purchase_order(id,supplier,reference,library_id,instance_id,quantity,unit_price)"
            + " VALUES (:id,'QA',:ref,:l,:i,2,1)",
        p("id", order, "ref", order.toString(), "l", f.library(), "i", f.instance()));
    mvc.perform(
            post("/api/acquisitions/orders/" + order + "/receive")
                .contentType("application/json")
                .content(
                    json.writeValueAsString(
                        p("barcodes", List.of(barcode, f.barcode()), "shelfmark", "QA"))))
        .andExpect(status().isConflict());
    assertEquals(0, db.count("SELECT count(*) FROM bf_item WHERE barcode=:b", p("b", barcode)));
    assertEquals(0, db.count("SELECT received FROM purchase_order WHERE id=:id", p("id", order)));
  }

  @Test
  void modulePermissionsAndLastAdministratorAreProtected() throws Exception {
    mvc.perform(get("/api/admin/users").with(user("analysis").roles("ANALYSIS")))
        .andExpect(status().isForbidden());
    var admin = db.one("SELECT id FROM staff_user WHERE username='admin'", p());
    mvc.perform(
            put("/api/admin/users/" + admin.get("id"))
                .contentType("application/json")
                .content(
                    json.writeValueAsString(
                        p(
                            "username",
                            "admin",
                            "displayName",
                            "Admin",
                            "password",
                            "",
                            "active",
                            false,
                            "roles",
                            List.of("ADMIN")))))
        .andExpect(status().isConflict());
  }
}
