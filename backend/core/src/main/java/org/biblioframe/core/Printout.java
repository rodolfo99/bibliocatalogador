package org.biblioframe.core;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.oned.Code128Writer;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;

public final class Printout {
  private Printout() {}

  public static String escape(Object value) {
    return value == null
        ? ""
        : value
            .toString()
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
  }

  public static String page(String title, String body) {
    return "<!doctype html><html lang='es'><meta charset='utf-8'><title>"
        + escape(title)
        + "</title><style>body{font:14px"
        + " system-ui;margin:24px;color:#173c38}table{border-collapse:collapse;width:100%}td,th{border:1px"
        + " solid"
        + " #ccd8d5;padding:7px;text-align:left}h1{font-size:24px}.labels{display:grid;grid-template-columns:repeat(3,1fr);gap:4mm}.label{height:22mm;overflow:hidden;text-align:center;border:1px"
        + " dashed #aaa;font-size:10px;break-inside:avoid;padding:2mm}.label"
        + " img{max-width:95%;height:10mm}@page{size:letter;margin:10mm}@media"
        + " print{button{display:none}body{margin:0}}</style><h1>"
        + escape(title)
        + "</h1>"
        + body
        + "</html>";
  }

  public static String barcode(String code) {
    try {
      var matrix = new Code128Writer().encode(code, BarcodeFormat.CODE_128, 360, 60);
      BufferedImage img =
          new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_INT_RGB);
      for (int y = 0; y < img.getHeight(); y++)
        for (int x = 0; x < img.getWidth(); x++) img.setRGB(x, y, matrix.get(x, y) ? 0 : 0xffffff);
      var out = new ByteArrayOutputStream();
      ImageIO.write(img, "png", out);
      return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    } catch (Exception e) {
      throw new Problem(400, "El código no puede representarse en Code 128");
    }
  }

  public static String table(List<Map<String, Object>> rows) {
    if (rows.isEmpty()) return "<p>Sin registros.</p>";
    StringBuilder b = new StringBuilder("<table><thead><tr>");
    rows.getFirst().keySet().forEach(k -> b.append("<th>").append(escape(k)).append("</th>"));
    b.append("</tr></thead><tbody>");
    for (var r : rows) {
      b.append("<tr>");
      r.values().forEach(v -> b.append("<td>").append(escape(v)).append("</td>"));
      b.append("</tr>");
    }
    return b.append("</tbody></table>").toString();
  }
}
