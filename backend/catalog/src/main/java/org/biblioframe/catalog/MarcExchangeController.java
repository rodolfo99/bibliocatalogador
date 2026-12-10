package org.biblioframe.catalog;

import static org.biblioframe.core.Db.p;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.biblioframe.core.*;
import org.marc4j.*;
import org.marc4j.marc.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/catalog/exchange")
@PreAuthorize("hasAnyRole('ADMIN','ANALYSIS')")
public class MarcExchangeController {
  private final Db db;
  private final CatalogService catalog;
  private final MarcEditorService editor;

  public MarcExchangeController(Db db, CatalogService catalog, MarcEditorService editor) {
    this.db = db;
    this.editor = editor;
    this.catalog = catalog;
  }

  private String field(org.marc4j.marc.Record r, String tag, char code) {
    var f = r.getVariableField(tag);
    return f instanceof DataField d && d.getSubfield(code) != null
        ? d.getSubfield(code).getData().strip()
        : "";
  }

  @PostMapping("/import")
  @Transactional
  public Object importFile(
      @RequestParam MultipartFile file,
      @RequestParam(defaultValue = "true") boolean skipDuplicateIsbn)
      throws IOException {
    if (file.isEmpty() || file.getSize() > 5 * 1024 * 1024)
      throw new Problem(400, "El lote debe tener entre 1 byte y 5 MiB");
    List<org.marc4j.marc.Record> records = new ArrayList<>();
    byte[] bytes = file.getBytes();
    try {
      if (new String(bytes, StandardCharsets.UTF_8)
          .replaceFirst("^\uFEFF", "")
          .stripLeading()
          .startsWith("<")) {
        var sf = javax.xml.parsers.SAXParserFactory.newInstance();
        sf.setNamespaceAware(true);
        sf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        sf.setFeature("http://xml.org/sax/features/external-general-entities", false);
        sf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        // Prevalidar sin acceso externo; rechazar DOCTYPE antes de invocar MARC4J.
        sf.newSAXParser()
            .parse(new ByteArrayInputStream(bytes), new org.xml.sax.helpers.DefaultHandler());
        MarcReader reader = new MarcXmlReader(new ByteArrayInputStream(bytes));
        while (reader.hasNext()) {
          if (records.size() >= 500) throw new Problem(400, "Máximo 500 registros por lote");
          records.add(reader.next());
        }
      } else {
        MarcReader reader = new MarcStreamReader(new ByteArrayInputStream(bytes));
        while (reader.hasNext()) {
          if (records.size() >= 500) throw new Problem(400, "Máximo 500 registros por lote");
          records.add(reader.next());
        }
      }
    } catch (Problem e) {
      throw e;
    } catch (Exception e) {
      throw new Problem(400, "Archivo MARC21/ISO-2709 o MARCXML inválido");
    }
    List<Object> imported = new ArrayList<>();
    int skipped = 0;
    for (var r : records) {
      String title = field(r, "245", 'a'), isbn = field(r, "020", 'a');
      if (title.isBlank()) throw new Problem(400, "Cada registro debe tener 245$a");
      if (title.length() > 1000) throw new Problem(400, "Título demasiado extenso");
      if (skipDuplicateIsbn
          && !isbn.isBlank()
          && db.count("SELECT count(*) FROM bf_instance WHERE isbn=:i", p("i", isbn)) > 0) {
        skipped++;
        continue;
      }
      List<CatalogService.Contribution> authors = new ArrayList<>();
      List<UUID> subjects = new ArrayList<>();
      MarcEditorService.limits(r);
      for (var h : MarcProfile.headings(r).keySet()) {
        UUID authority = editor.authority(h.label(), h.kind());
        if (h.kind().equals("TOPIC")) {
          if (!subjects.contains(authority)) subjects.add(authority);
        } else {
          var c = new CatalogService.Contribution(authority, h.role());
          if (!authors.contains(c)) authors.add(c);
        }
      }
      String lang = MarcProfile.Slot.LANGUAGE.get(r);
      String classification = MarcProfile.Slot.CLASSIFICATION.get(r);
      String scheme = MarcEditorService.scheme(r);
      var w =
          catalog.save(
              null,
              new CatalogService.Work(
                  MarcEditorService.workTitle(r),
                  field(r, "245", 'b'),
                  lang,
                  field(r, "520", 'a'),
                  classification,
                  scheme,
                  "DRAFT",
                  0,
                  authors,
                  subjects));
      UUID id = Db.uuid(w.get("id"));
      var edition =
          catalog.instance(
              null,
              new CatalogService.Instance(
                  id,
                  title,
                  isbn,
                  MarcProfile.Slot.PUBLISHER.get(r),
                  MarcProfile.Slot.PLACE.get(r),
                  MarcEditorService.year(r),
                  field(r, "250", 'a'),
                  field(r, "300", 'a'),
                  "volume",
                  0,
                  MarcProfile.Slot.RESPONSIBILITY.get(r)));
      db.update(
          "INSERT INTO catalog_extension(work_id,material,series,issn) VALUES (:w,:m,:s,:i)",
          p(
              "w",
              id,
              "m",
              r.getLeader().getImplDefined1()[0] == 's' ? "SERIAL" : "BOOK",
              "s",
              field(r, "490", 'a'),
              "i",
              field(r, "022", 'a')));
      byte[] original = MarcDocument.binary(r);
      db.update(
          "INSERT INTO marc_source(id,work_id,format,original) VALUES (:id,:w,'MARC21_UTF8',:b)",
          p("id", UUID.randomUUID(), "w", id, "b", original));
      editor.snapshot(id, edition, r, 0);
      imported.add(p("id", id, "title", title));
    }
    db.audit("MARC_IMPORTED", imported.size());
    return p("imported", imported, "skipped", skipped);
  }

  @GetMapping("/{id}/record")
  public MarcEditorService.View record(@PathVariable UUID id) {
    return editor.open(id);
  }

  @PutMapping("/{id}/record")
  public MarcEditorService.View saveRecord(
      @PathVariable UUID id, @RequestBody MarcEditorService.Update update) {
    return editor.save(id, update);
  }

  @GetMapping("/{id}")
  public ResponseEntity<byte[]> export(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "marc") String format,
      @RequestParam(required = false) UUID instanceId) {
    if (!Set.of("marc", "xml").contains(format)) throw new Problem(400, "Formato: marc o xml");
    var r = editor.export(id, instanceId);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    MarcWriter writer =
        format.equals("xml")
            ? new MarcXmlWriter(out, true)
            : new MarcStreamWriter(out, "UTF-8", false);
    writer.write(r);
    writer.close();
    return ResponseEntity.ok()
        .contentType(
            MediaType.parseMediaType(format.equals("xml") ? "application/xml" : "application/marc"))
        .header(
            "Content-Disposition",
            "attachment; filename=\"" + id + (format.equals("xml") ? ".xml" : ".mrc") + "\"")
        .body(out.toByteArray());
  }
}
