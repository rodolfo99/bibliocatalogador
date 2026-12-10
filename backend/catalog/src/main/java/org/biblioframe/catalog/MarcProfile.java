package org.biblioframe.catalog;

import java.util.*;
import java.util.regex.Pattern;
import org.marc4j.marc.*;
import org.marc4j.marc.Record;

/** Reconcile only the mapped values that changed in the simplified catalog. */
final class MarcProfile {
  private MarcProfile() {}

  enum Slot {
    TITLE("245", 'a'),
    UNIFORM("130", 'a'),
    RESPONSIBILITY("245", 'c'),
    ISSN("022", 'a'),
    SERIES("490", 'a'),
    SUBTITLE("245", 'b'),
    LANGUAGE("041", 'a'),
    SUMMARY("520", 'a'),
    CLASSIFICATION("082", 'a'),
    ISBN("020", 'a'),
    EDITION("250", 'a'),
    EXTENT("300", 'a'),
    PLACE("264", 'a'),
    PUBLISHER("264", 'b'),
    YEAR("264", 'c');
    final String tag;
    final char code;

    Slot(String tag, char code) {
      this.tag = tag;
      this.code = code;
    }

    String tag(Record r) {
      if (this == UNIFORM) {
        for (String tag : List.of("130", "240")) if (r.getVariableField(tag) != null) return tag;
        return r.getVariableField("100") != null
                || r.getVariableField("110") != null
                || r.getVariableField("111") != null
            ? "240"
            : "130";
      }
      if (this == CLASSIFICATION) {
        for (String t : List.of("082", "050", "084")) if (!value(r, t, 'a').isEmpty()) return t;
      }
      if (tag.equals("264")
          && r.getVariableField("264") == null
          && r.getVariableField("260") != null) return "260";
      return tag;
    }

    DataField field(Record r) {
      String t = tag(r);
      if (t.equals("264"))
        for (var f : r.getVariableFields(t))
          if (((DataField) f).getIndicator2() == '1') return (DataField) f;
      return (DataField) r.getVariableField(t);
    }

    String get(Record r) {
      DataField d = field(r);
      String raw =
          d == null || d.getSubfield(code) == null ? "" : d.getSubfield(code).getData().strip();
      if (this == YEAR) {
        var match = Pattern.compile("[12][0-9]{3}").matcher(raw);
        return match.find() ? match.group() : "";
      }
      if (this == LANGUAGE && !raw.matches("[a-z]{3}")) return "und";
      return raw;
    }

    void copy(Record raw, Record next) {
      String value = get(next);
      DataField d = field(raw);
      if (this == CLASSIFICATION && !value.isEmpty() && !tag(raw).equals(tag(next))) {
        set(raw, d, code, "");
        d = (DataField) raw.getVariableField(tag(next));
      }
      if (d == null && !value.isEmpty()) {
        String target = this == CLASSIFICATION ? tag(next) : tag(raw);
        d = MarcDocument.F.newDataField(target, ' ', target.equals("264") ? '1' : ' ');
        if (target.equals("130")) d.setIndicator1('0');
        if (target.equals("240")) {
          d.setIndicator1('1');
          d.setIndicator2('0');
        }
        raw.addVariableField(d);
      }
      set(raw, d, code, value);
    }
  }

  static String value(Record r, String tag, char code) {
    var f = r.getVariableField(tag);
    return f instanceof DataField d && d.getSubfield(code) != null
        ? d.getSubfield(code).getData().strip()
        : "";
  }

  static void set(Record r, DataField d, char code, String v) {
    if (d == null) return;
    var s = d.getSubfield(code);
    if (v.isEmpty()) {
      if (s != null) d.removeSubfield(s);
    } else if (s == null) d.addSubfield(MarcDocument.F.newSubfield(code, v));
    else s.setData(v);
    if (d.getSubfields().isEmpty()) r.removeVariableField(d);
  }

  record Heading(String kind, String label, String role) {}

  static Map<Heading, List<DataField>> headings(Record r) {
    return headings(r, false);
  }

  private static Map<Heading, List<DataField>> headings(Record r, boolean legacy) {
    Map<Heading, List<DataField>> result = new LinkedHashMap<>();
    for (var field : r.getDataFields()) {
      DataField d = (DataField) field;
      String kind =
          switch (d.getTag()) {
            case "100", "700" -> "PERSON";
            case "110", "710" -> "ORGANIZATION";
            case "650" -> "TOPIC";
            default -> "";
          };
      if (kind.isEmpty() || d.getSubfield('a') == null) continue;
      String label = d.getSubfield('a').getData().strip();
      if (label.isEmpty()) continue;
      String role = legacy || d.getSubfield('4') == null ? "" : d.getSubfield('4').getData();
      var h =
          new Heading(
              kind, label, kind.equals("TOPIC") ? "" : role.matches("[a-z]{3}") ? role : "aut");
      result.computeIfAbsent(h, k -> new ArrayList<>()).add(d);
    }
    return result;
  }

  static void overlay(Record raw, Record previous, Record current, boolean legacy) {
    for (Slot s : Slot.values()) {
      // 2.0 never projected these source values into native fields.
      if (legacy && (s == Slot.RESPONSIBILITY || s == Slot.UNIFORM) && s.get(current).isEmpty())
        continue;
      boolean scheme = s == Slot.CLASSIFICATION && !s.tag(previous).equals(s.tag(current));
      if (scheme || !s.get(previous).equals(s.get(current))) s.copy(raw, current);
    }
    var before = headings(previous, legacy);
    var after = headings(current);
    var source = headings(raw, legacy);
    var additions = new LinkedHashSet<>(after.keySet());
    additions.removeAll(before.keySet());
    for (var h : before.keySet()) {
      if (after.containsKey(h)) continue;
      List<DataField> originals = source.getOrDefault(h, List.of());
      // Changing the relator alone must preserve dates, identifiers, indicators and subdivisions.
      var replacement =
          additions.stream()
              .filter(n -> n.kind().equals(h.kind()) && n.label().equals(h.label()))
              .findFirst();
      if (replacement.isPresent() && !originals.isEmpty()) {
        var next = replacement.get();
        for (var d : originals) set(raw, d, '4', next.role());
        additions.remove(next);
      } else originals.forEach(raw::removeVariableField);
    }
    for (var h : additions) raw.addVariableField(after.get(h).getFirst());
  }
}
