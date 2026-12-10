package org.biblioframe.catalog;

import static org.biblioframe.catalog.MarcDocument.F;
import static org.biblioframe.catalog.MarcProfile.Slot.*;
import static org.biblioframe.core.Db.p;

import java.util.*;
import org.biblioframe.core.*;
import org.marc4j.marc.*;
import org.marc4j.marc.Record;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MarcEditorService {
  private final Db db;
  private final CatalogService catalog;

  public MarcEditorService(Db db, CatalogService catalog) {
    this.db = db;
    this.catalog = catalog;
  }

  public record View(String version, UUID instanceId, MarcDocument record) {}

  public record Update(String version, MarcDocument record) {}

  private record State(
      Map<String, Object> work, Map<String, Object> edition, int revision, Record record) {
    UUID editionId() {
      return edition.isEmpty() ? null : Db.uuid(edition.get("id"));
    }

    String token() {
      UUID content = UUID.nameUUIDFromBytes(MarcDocument.binary(record));
      return revision
          + "/"
          + work.get("version")
          + "/"
          + editionId()
          + "/"
          + edition.getOrDefault("version", 0)
          + "/"
          + content;
    }

    View view() {
      return new View(token(), editionId(), MarcDocument.from(record));
    }
  }

  static String str(Map<String, Object> row, String key) {
    return Objects.toString(row.get(key), "");
  }

  UUID authority(String label, String kind) {
    MarcDocument.require(label.length() <= 500, "La forma autorizada supera 500 caracteres.");
    var found =
        db.list(
            "SELECT id FROM bf_authority WHERE lower(label)=lower(:l) AND kind=:k ORDER BY id LIMIT"
                + " 1",
            p("l", label, "k", kind));
    if (!found.isEmpty()) return Db.uuid(found.getFirst().get("id"));
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO bf_authority(id,label,kind,external_uri) VALUES (:id,:l,:k,'')",
        p("id", id, "l", label, "k", kind));
    return id;
  }

  private static DataField put(Record r, String tag, char ind2, String... pairs) {
    DataField d = F.newDataField(tag, ' ', ind2);
    for (int k = 0; k < pairs.length; k += 2)
      if (!pairs[k + 1].isBlank()) d.addSubfield(F.newSubfield(pairs[k].charAt(0), pairs[k + 1]));
    if (!d.getSubfields().isEmpty()) r.addVariableField(d);
    return d;
  }

  private Record projection(UUID id, Map<String, Object> w, Map<String, Object> i) {
    Record r = F.newRecord("00000nam a2200000 a 4500");
    r.addVariableField(F.newControlField("001", id.toString()));
    put(r, "020", ' ', "a", str(i, "isbn"));
    put(r, "041", ' ', "a", str(w, "language"));
    String tag =
        switch (str(w, "classificationScheme")) {
          case "LCC" -> "050";
          case "LOCAL" -> "084";
          default -> "082";
        };
    put(r, tag, ' ', "a", str(w, "classification"));
    String instanceTitle = i.isEmpty() ? str(w, "title") : str(i, "title");
    boolean distinctTitle = !instanceTitle.equals(str(w, "title"));
    if (distinctTitle) put(r, "130", ' ', "a", str(w, "title")).setIndicator1('0');
    put(
            r,
            "245",
            '0',
            "a",
            instanceTitle,
            "b",
            str(w, "subtitle"),
            "c",
            str(i, "responsibilityStatement"))
        .setIndicator1(distinctTitle ? '1' : '0');
    for (var ext :
        db.list("SELECT series,issn FROM catalog_extension WHERE work_id=:id", p("id", id))) {
      put(r, "022", ' ', "a", str(ext, "issn"));
      put(r, "490", ' ', "a", str(ext, "series")).setIndicator1('0');
    }
    put(r, "250", ' ', "a", str(i, "edition"));
    put(
        r,
        "264",
        '1',
        "a",
        str(i, "publicationPlace"),
        "b",
        str(i, "publisher"),
        "c",
        str(i, "publicationYear"));
    put(r, "300", ' ', "a", str(i, "extent"));
    put(r, "520", ' ', "a", str(w, "summary"));
    for (var h :
        db.list(
            "SELECT a.label,a.kind,c.role FROM bf_contribution c JOIN bf_authority a ON"
                + " a.id=c.authority_id WHERE c.work_id=:id ORDER BY a.label,c.role,a.id",
            p("id", id)))
      put(
          r,
          str(h, "kind").equals("PERSON") ? "700" : "710",
          ' ',
          "a",
          str(h, "label"),
          "4",
          str(h, "role"));
    for (var h :
        db.list(
            "SELECT a.label FROM bf_subject s JOIN bf_authority a ON a.id=s.authority_id WHERE"
                + " s.work_id=:id ORDER BY a.label,a.id",
            p("id", id))) put(r, "650", '4', "a", str(h, "label"));
    return r;
  }

  @SuppressWarnings("unchecked")
  private State state(UUID id) {
    var w = catalog.detail(id);
    var edits = db.list("SELECT * FROM marc_edit WHERE work_id=:id", p("id", id));
    var editions = (List<Map<String, Object>>) w.get("instances");
    Map<String, Object> i = editions.isEmpty() ? Map.of() : editions.getFirst();
    if (!edits.isEmpty() && edits.getFirst().get("instanceId") != null) {
      Object pinned = edits.getFirst().get("instanceId");
      i = editions.stream().filter(e -> pinned.equals(e.get("id"))).findFirst().orElseThrow();
    }
    Record current = projection(id, w, i), record = current;
    int revision = 0;
    if (!edits.isEmpty()) {
      var e = edits.getFirst();
      record = MarcDocument.read((byte[]) e.get("recordData"));
      MarcProfile.overlay(record, MarcDocument.read((byte[]) e.get("catalogBase")), current, false);
      revision = (int) e.get("revision");
    } else {
      var sources =
          db.list(
              "SELECT original FROM marc_source WHERE work_id=:id ORDER BY created_at DESC,id LIMIT"
                  + " 1",
              p("id", id));
      if (!sources.isEmpty()) {
        byte[] bytes = (byte[]) sources.getFirst().get("original");
        record = MarcDocument.read(bytes);
        MarcProfile.overlay(record, MarcDocument.read(bytes), current, true);
      }
    }
    MarcDocument.binary(record);
    return new State(w, i, revision, record);
  }

  @Transactional
  public View open(UUID id) {
    catalog.lockWork(id);
    return state(id).view();
  }

  @Transactional
  public Record export(UUID id, UUID instanceId) {
    catalog.lockWork(id);
    var state = state(id);
    if (instanceId == null || instanceId.equals(state.editionId())) return state.record();
    var edition =
        db.one(
            "SELECT * FROM bf_instance WHERE work_id=:id AND id=:i", p("id", id, "i", instanceId));
    var r = projection(id, state.work(), edition);
    r.getControlNumberField().setData(instanceId.toString());
    MarcDocument.binary(r);
    return r;
  }

  static String workTitle(Record r) {
    return UNIFORM.get(r).isEmpty() ? TITLE.get(r) : UNIFORM.get(r);
  }

  /** Snapshot together with its simplified catalog projection, in the caller's transaction. */
  void snapshot(UUID id, Map<String, Object> edition, Record r, int revision) {
    var data =
        p(
            "id",
            id,
            "i",
            edition.get("id"),
            "r",
            MarcDocument.binary(r),
            "v",
            revision,
            "base",
            MarcDocument.binary(projection(id, catalog.detail(id), edition)));
    db.update(
        "INSERT INTO marc_edit(work_id,instance_id,record_data,catalog_base,revision) VALUES"
            + " (:id,:i,:r,:base,:v) ON CONFLICT(work_id) DO UPDATE SET"
            + " instance_id=excluded.instance_id,record_data=excluded.record_data,catalog_base=excluded.catalog_base,revision=excluded.revision",
        data);
  }

  static String scheme(Record r) {
    return switch (CLASSIFICATION.tag(r)) {
      case "050" -> "LCC";
      case "084" -> "LOCAL";
      default -> "DDC";
    };
  }

  static Integer year(Record r) {
    return YEAR.get(r).isEmpty() ? null : Integer.valueOf(YEAR.get(r));
  }

  static void limits(Record r) {
    MarcDocument.require(
        UNIFORM.get(r).length() <= 1000
            && RESPONSIBILITY.get(r).length() <= 4000
            && SERIES.get(r).length() <= 500
            && ISSN.get(r).length() <= 30,
        "Título uniforme, responsabilidad, serie o ISSN demasiado extenso.");
    var max =
        Map.of(
            TITLE,
            1000,
            SUBTITLE,
            1000,
            SUMMARY,
            20000,
            CLASSIFICATION,
            120,
            ISBN,
            30,
            EDITION,
            300,
            EXTENT,
            300,
            PLACE,
            300,
            PUBLISHER,
            500);
    max.forEach(
        (s, n) ->
            MarcDocument.require(
                s.get(r).length() <= n,
                s.tag(r)
                    + " $"
                    + s.code
                    + " supera el límite del catálogo ("
                    + n
                    + " caracteres)."));
  }

  @Transactional
  public View save(UUID id, Update update) {
    catalog.lockWork(id);
    var old = state(id);
    MarcDocument.require(update != null && update.record() != null, "Falta el registro MARC.");
    Problem.require(
        old.token().equals(update.version()),
        "La ficha cambió. Conserve sus cambios y recargue antes de guardar.");
    Record r = update.record().toRecord();
    limits(r);
    var before = old.record();
    var w = old.work();
    if (Arrays.equals(MarcDocument.binary(before), MarcDocument.binary(r))) return old.view();
    var authors = new ArrayList<CatalogService.Contribution>();
    var subjects = new LinkedHashSet<UUID>();
    // Keep authority IDs assigned in BIBFRAME, even if there are homonyms.
    var current =
        db.list(
            "SELECT a.id,a.label,a.kind,c.role FROM bf_contribution c JOIN bf_authority a ON"
                + " a.id=c.authority_id WHERE c.work_id=:id",
            p("id", id));
    var topics =
        db.list(
            "SELECT a.id,a.label,a.kind FROM bf_subject s JOIN bf_authority a ON"
                + " a.id=s.authority_id WHERE s.work_id=:id",
            p("id", id));
    var oldHeads = MarcProfile.headings(before).keySet();
    var newHeads = MarcProfile.headings(r).keySet();
    for (var a : current) {
      var h = new MarcProfile.Heading(str(a, "kind"), str(a, "label"), str(a, "role"));
      if (!oldHeads.contains(h) || newHeads.contains(h))
        authors.add(new CatalogService.Contribution(Db.uuid(a.get("id")), h.role()));
    }
    for (var a : topics) {
      var h = new MarcProfile.Heading("TOPIC", str(a, "label"), "");
      if (!oldHeads.contains(h) || newHeads.contains(h)) subjects.add(Db.uuid(a.get("id")));
    }
    for (var h : newHeads)
      if (!oldHeads.contains(h)) {
        var key = authority(h.label(), h.kind());
        if (h.kind().equals("TOPIC")) subjects.add(key);
        else {
          var c = new CatalogService.Contribution(key, h.role());
          if (!authors.contains(c)) authors.add(c);
        }
      }
    String classificationScheme =
        CLASSIFICATION.get(r).equals(CLASSIFICATION.get(before)) && scheme(r).equals(scheme(before))
            ? str(w, "classificationScheme")
            : scheme(r);
    catalog.save(
        id,
        new CatalogService.Work(
            workTitle(r),
            SUBTITLE.get(r),
            LANGUAGE.get(r),
            SUMMARY.get(r),
            CLASSIFICATION.get(r),
            classificationScheme,
            str(w, "status"),
            (int) w.get("version"),
            authors,
            new ArrayList<>(subjects)));
    var i = old.edition();
    boolean editionChanged =
        List.of(ISBN, EDITION, EXTENT, PLACE, PUBLISHER, YEAR).stream()
            .anyMatch(s -> !s.get(r).equals(s.get(before)));
    boolean instanceTitleChanged =
        !TITLE.get(before).equals(TITLE.get(r)) && (!i.isEmpty() || !UNIFORM.get(r).isEmpty());
    if (editionChanged
        || instanceTitleChanged
        || !RESPONSIBILITY.get(r).equals(str(i, "responsibilityStatement"))) {
      i =
          catalog.instance(
              old.editionId(),
              new CatalogService.Instance(
                  id,
                  TITLE.get(r),
                  ISBN.get(r),
                  PUBLISHER.get(r),
                  PLACE.get(r),
                  year(r),
                  EDITION.get(r),
                  EXTENT.get(r),
                  i.isEmpty() ? "volume" : str(i, "carrier"),
                  (int) i.getOrDefault("version", 0),
                  RESPONSIBILITY.get(r)));
    }
    if (!SERIES.get(before).equals(SERIES.get(r)) || !ISSN.get(before).equals(ISSN.get(r))) {
      db.update(
          "INSERT INTO catalog_extension(work_id,series,issn) VALUES (:id,:s,:n) ON"
              + " CONFLICT(work_id) DO UPDATE SET series=excluded.series,issn=excluded.issn",
          p("id", id, "s", SERIES.get(r), "n", ISSN.get(r)));
    }
    snapshot(id, i, r, old.revision() + 1);
    db.audit("MARC_EDITED", id);
    return state(id).view();
  }
}
