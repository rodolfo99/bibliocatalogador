package org.biblioframe.catalog;

import java.io.*;
import java.util.*;
import org.biblioframe.core.Problem;
import org.marc4j.*;
import org.marc4j.marc.*;
import org.marc4j.marc.Record;

/** Ordered interchange model. Spaces are significant in fixed fields and indicators. */
public record MarcDocument(String leader, List<Field> fields) {
  public record Sub(String code, String value) {}

  public record Field(String tag, String value, String ind1, String ind2, List<Sub> subfields) {}

  static final MarcFactory F = MarcFactory.newInstance();

  static MarcDocument from(Record record) {
    List<Field> fields = new ArrayList<>();
    for (var field : record.getVariableFields()) {
      if (field instanceof ControlField c)
        fields.add(new Field(c.getTag(), c.getData(), null, null, null));
      else if (field instanceof DataField d)
        fields.add(
            new Field(
                d.getTag(),
                null,
                String.valueOf(d.getIndicator1()),
                String.valueOf(d.getIndicator2()),
                d.getSubfields().stream()
                    .map(s -> new Sub(String.valueOf(s.getCode()), s.getData()))
                    .toList()));
    }
    return new MarcDocument(record.getLeader().marshal(), fields);
  }

  static void require(boolean ok, String detail) {
    if (!ok) throw new Problem(400, detail);
  }

  static boolean textOk(String s) {
    return s != null
        && s.codePoints()
            .allMatch(
                c ->
                    c == 9
                        || c == 10
                        || c == 13
                        || (c >= 32 && c <= 0xd7ff)
                        || (c >= 0xe000 && c <= 0xfffd)
                        || c >= 0x10000);
  }

  Record toRecord() {
    require(
        leader != null && leader.matches("[0-9]{5}[ -~]{4}a22[0-9]{5}[ -~]{3}4500"),
        "La cabecera requiere 24 posiciones, UTF-8 (a), indicadores 22 y mapa 4500.");
    require(
        fields != null && !fields.isEmpty() && fields.size() <= 8000, "Revise la lista de campos.");
    Record record = F.newRecord(leader);
    Set<String> unique = new HashSet<>();
    boolean dataStarted = false;
    for (int i = 0; i < fields.size(); i++) {
      Field f = fields.get(i);
      String position = "Campo " + (i + 1);
      require(
          f != null && f.tag != null && f.tag.matches("[0-9]{3}") && !f.tag.equals("000"),
          position + ": use una etiqueta entre 001 y 999.");
      String tag = f.tag;
      position += " (" + tag + ")";
      if (Set.of("001", "003", "005", "008", "245").contains(tag))
        require(unique.add(tag), position + ": campo no repetible.");
      if (tag.startsWith("00")) {
        require(
            !dataStarted && (!tag.equals("001") || i == 0),
            position + ": coloque 001 primero y los controles antes de los datos.");
        require(
            textOk(f.value)
                && f.ind1 == null
                && f.ind2 == null
                && (f.subfields == null || f.subfields.isEmpty()),
            position + ": se requiere un valor de control sin indicadores ni subcampos.");
        if (tag.equals("008") || tag.equals("006"))
          require(
              f.value.matches(tag.equals("008") ? "[ -~]{40}" : "[ -~]{18}"),
              position + ": longitud fija incorrecta.");
        record.addVariableField(F.newControlField(tag, f.value));
      } else {
        dataStarted = true;
        require(
            f.value == null && indicator(f.ind1) && indicator(f.ind2),
            position + ": cada indicador debe ser un espacio, una letra minúscula o un dígito.");
        require(f.subfields != null && !f.subfields.isEmpty(), position + ": agregue un subcampo.");
        DataField d = F.newDataField(tag, f.ind1.charAt(0), f.ind2.charAt(0));
        for (var s : f.subfields) {
          require(
              s != null
                  && s.code != null
                  && s.code.matches("[a-z0-9!-/:-@\\[-`{-~]")
                  && textOk(s.value),
              position + ": código de subcampo o texto inválido.");
          d.addSubfield(F.newSubfield(s.code.charAt(0), s.value));
        }
        record.addVariableField(d);
      }
    }
    require(!MarcProfile.value(record, "245", 'a').isBlank(), "Se requiere el título en 245 $a.");
    binary(record);
    return record;
  }

  private static boolean indicator(String s) {
    return s != null && s.matches("[ a-z0-9]");
  }

  static byte[] binary(Record r) {
    r.getLeader().setCharCodingScheme('a');
    // Check UTF-8 byte counts before MARC4J formats the fixed-width directory entries.
    int recordBytes = 26;
    for (var f : r.getVariableFields()) {
      int fieldBytes = 1;
      if (f instanceof ControlField c) fieldBytes += utf8Size(c.getData());
      else if (f instanceof DataField d) {
        fieldBytes += 2;
        for (var sub : d.getSubfields()) fieldBytes += 2 + utf8Size(sub.getData());
      }
      require(fieldBytes <= 9999, "El campo " + f.getTag() + " excede 9 999 bytes UTF-8.");
      recordBytes += 12 + fieldBytes;
      require(recordBytes <= 99999, "El registro excede 99 999 bytes en ISO 2709.");
    }
    var out = new ByteArrayOutputStream();
    var writer = new MarcStreamWriter(out, "UTF-8", false);
    try {
      writer.write(r);
      writer.close();
    } catch (MarcException e) {
      throw new Problem(
          400,
          "El registro excede los límites ISO 2709 (9 999 bytes por campo y 99 999 por registro).");
    }
    return out.toByteArray();
  }

  private static int utf8Size(String value) {
    if (value.length() > 9999) return 10000;
    return value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
  }

  static Record read(byte[] bytes) {
    // Stored source and edited snapshots are written as UTF-8, including older v2 sources.
    Record r = new MarcStreamReader(new ByteArrayInputStream(bytes), "UTF-8").next();
    r.getLeader().setCharCodingScheme('a');
    return r;
  }
}
