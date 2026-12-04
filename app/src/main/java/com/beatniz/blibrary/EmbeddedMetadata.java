package com.beatniz.blibrary;

import android.content.SharedPreferences;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.w3c.dom.*;

final class EmbeddedMetadata {
  static Map<String, String> read(File source, String name) throws IOException {
    Map<String, String> out = new LinkedHashMap<>();
    String ext = BookFormats.extension(name);
    if (ext.equals(".pdf") || ext.equals(".txt")) return out;
    if (ext.equals(".fb2")) {
      Document root = BookXml.parse(BookXml.bytes(new FileInputStream(source), 8 << 20));
      Element info = BookXml.first(root, "title-info"), pub = BookXml.first(root, "publish-info");
      if (info == null) return out;
      out.put("display", BookXml.value(info, "book-title"));
      StringBuilder authors = new StringBuilder();
      for (Element author : BookXml.elements(info, "author")) {
        StringBuilder namePart = new StringBuilder();
        for (String field : new String[] {"first-name", "middle-name", "last-name"}) {
          String part = BookXml.value(author, field);
          if (!part.isEmpty()) {
            if (namePart.length() > 0) namePart.append(" ");
            namePart.append(part);
          }
        }
        if (namePart.length() > 0) {
          if (authors.length() > 0) authors.append("; ");
          authors.append(namePart);
        }
      }
      out.put("authors", authors.toString());
      out.put("language", BookXml.value(info, "lang"));
      out.put("notes", BookXml.value(info, "annotation"));
      out.put("publisher", BookXml.value(pub, "publisher"));
      out.put("isbn", BookXml.value(pub, "isbn"));
      out.put("type", "Libro");
      Element sequence = BookXml.first(info, "sequence"), date = BookXml.first(info, "date");
      if (sequence != null) {
        out.put("series", sequence.getAttribute("name"));
        out.put("volume", sequence.getAttribute("number"));
      }
      if (date != null) out.put("date", date.getAttribute("value"));
      return clean(out);
    }
    File readable =
        ext.equals(".cbt") || ext.equals(".cb7") ? BookFormats.readable(source) : source;
    try (ZipFile zip = new ZipFile(readable)) {
      if (ext.equals(".epub")) {
        Element file = BookXml.first(xml(zip, "META-INF/container.xml"), "rootfile");
        if (file == null) return out;
        Document root = xml(zip, BookXml.member("", file.getAttribute("full-path")));
        Element meta = BookXml.first(root, "metadata");
        if (meta == null) return out;
        for (String[] mapping :
            new String[][] {
              {"display", "title"},
              {"authors", "creator"},
              {"publisher", "publisher"},
              {"date", "date"},
              {"language", "language"},
              {"notes", "description"}
            }) out.put(mapping[0], BookXml.value(meta, mapping[1]));
        out.put("type", "Libro");
        for (Element id : BookXml.elements(meta, "identifier"))
          if (id.getTextContent().toLowerCase(Locale.ROOT).startsWith("urn:isbn:")
              || id.getAttributeNS("http://www.idpf.org/2007/opf", "scheme")
                  .equalsIgnoreCase("isbn"))
            out.put("isbn", id.getTextContent().replaceFirst("(?i)^urn:isbn:", ""));
        for (Element item : BookXml.elements(meta, "meta")) {
          if (item.getAttribute("name").equals("calibre:series"))
            out.put("series", item.getAttribute("content"));
          if (item.getAttribute("name").equals("calibre:series_index"))
            out.put("volume", item.getAttribute("content"));
          if (item.getAttribute("property").equals("belongs-to-collection")) {
            out.put("series", item.getTextContent());
            for (Element attr : BookXml.elements(meta, "meta"))
              if (attr.getAttribute("refines").equals("#" + item.getAttribute("id"))
                  && attr.getAttribute("property").equals("group-position"))
                out.put("volume", attr.getTextContent());
          }
        }
      } else {
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
          ZipEntry item = entries.nextElement();
          if (!LibraryData.basename(item.getName()).equalsIgnoreCase("ComicInfo.xml")) continue;
          Document root = xml(zip, item.getName());
          for (String[] mapping :
              new String[][] {
                {"display", "Title"},
                {"series", "Series"},
                {"volume", "Number"},
                {"authors", "Writer"},
                {"artists", "Penciller"},
                {"publisher", "Publisher"},
                {"language", "LanguageISO"},
                {"notes", "Summary"}
              }) out.put(mapping[0], BookXml.value(root, mapping[1]));
          out.put(
              "type",
              BookXml.value(root, "Manga").toLowerCase(Locale.ROOT).startsWith("yes")
                  ? "Manga"
                  : "Cómic");
          String date = BookXml.value(root, "Year");
          for (String part : new String[] {"Month", "Day"}) {
            String value = BookXml.value(root, part);
            if (date.isEmpty() || !value.matches("[0-9]{1,2}")) break;
            date += "-" + String.format(Locale.ROOT, "%02d", Integer.parseInt(value));
          }
          out.put("date", date);
          break;
        }
      }
    }
    return clean(out);
  }

  static Map<String, String> clean(Map<String, String> values) {
    for (Map.Entry<String, String> entry : values.entrySet()) {
      String value = entry.getValue().trim();
      int limit = entry.getKey().equals("notes") ? 8000 : 1000;
      if (value.length() > limit) value = value.substring(0, limit);
      entry.setValue(value);
    }
    String date = values.get("date");
    if (date != null) {
      java.util.regex.Matcher match =
          java.util.regex.Pattern.compile("^[0-9]{4}(?:-[0-9]{2})?(?:-[0-9]{2})?").matcher(date);
      String normalized = match.find() ? match.group() : "";
      try {
        if (!normalized.isEmpty()) {
          String pattern =
              normalized.length() == 4
                  ? "yyyy"
                  : normalized.length() == 7 ? "yyyy-MM" : "yyyy-MM-dd";
          java.text.SimpleDateFormat format = new java.text.SimpleDateFormat(pattern, Locale.ROOT);
          format.setLenient(false);
          if (!normalized.equals(format.format(format.parse(normalized)))) normalized = "";
        }
      } catch (Exception e) {
        normalized = "";
      }
      values.put("date", normalized);
    }
    return values;
  }

  static Map<String, String> available(MainActivity a, String id) throws IOException {
    Map<String, String> values = read(a.file(id), a.get("title", id));
    if (!values.isEmpty() || !id.endsWith(".cbr") || a.get("uri", id).isEmpty()) return values;
    File raw = File.createTempFile("metadata-", ".cbr", a.getCacheDir()),
        zip = File.createTempFile("metadata-", ".zip", a.getCacheDir());
    try {
      try (InputStream in =
              a.getContentResolver().openInputStream(android.net.Uri.parse(a.get("uri", id)));
          OutputStream out = new FileOutputStream(raw)) {
        InputLimits.copy(in, out, InputLimits.DOCUMENT);
      }
      ComicArchive.unpack(raw, zip);
      return read(zip, a.get("title", id));
    } catch (IOException | SecurityException ignored) {
      return values;
    } finally {
      raw.delete();
      zip.delete();
    }
  }

  static Document xml(ZipFile zip, String name) throws IOException {
    ZipEntry entry = zip.getEntry(name);
    if (entry == null) throw new IOException("Missing book metadata");
    return BookXml.parse(BookXml.bytes(zip.getInputStream(entry), 4 << 20));
  }

  static void fill(MainActivity a, String id) {
    if (a.shelf.getBoolean("metadataRead." + id, false)) return;
    try {
      Map<String, String> values = read(a.file(id), a.get("title", id));
      SharedPreferences.Editor editor = a.shelf.edit().putBoolean("metadataRead." + id, true);
      for (Map.Entry<String, String> item : values.entrySet())
        if (a.get(item.getKey(), id).isEmpty() && !item.getValue().isEmpty())
          editor.putString(item.getKey() + "." + id, item.getValue());
      editor.apply();
    } catch (IOException | RuntimeException ignored) {
      /* Metadata must not prevent reading a valid book. */
    }
  }

  static void compare(MainActivity a, String id, EditText[] inputs, Spinner type, String[] types) {
    a.job(
        () -> available(a, id),
        values -> {
          List<Integer> fields = new ArrayList<>();
          List<String> descriptions = new ArrayList<>();
          for (int n = 0; n < CollectionScreen.fields.length; n++) {
            String key = CollectionScreen.fields[n], proposed = values.get(key);
            String current =
                n == 1 ? types[type.getSelectedItemPosition()] : inputs[n].getText().toString();
            if (proposed != null && !proposed.isEmpty() && !proposed.equals(current)) {
              fields.add(n);
              descriptions.add(a.t(CollectionScreen.labels[n]) + "\n" + current + " → " + proposed);
            }
          }
          if (fields.isEmpty()) {
            a.notice(a.t("No hay diferencias bibliográficas."));
            return;
          }
          boolean[] selected = new boolean[fields.size()];
          for (int i = 0; i < selected.length; i++)
            selected[i] = inputs[fields.get(i)].getText().toString().isEmpty();
          new AppDialogs(a)
              .setTitle(a.t("Comparar con el archivo"))
              .setMultiChoiceItems(
                  descriptions.toArray(new String[0]),
                  selected,
                  (d, n, checked) -> selected[n] = checked)
              .setPositiveButton(
                  a.t("Incorporar selección"),
                  (d, w) -> {
                    for (int i = 0; i < selected.length; i++)
                      if (selected[i]) {
                        int n = fields.get(i);
                        String value = values.get(CollectionScreen.fields[n]);
                        inputs[n].setText(value);
                        if (n == 1)
                          type.setSelection(Math.max(0, Arrays.asList(types).indexOf(value)));
                      }
                  })
              .setNegativeButton(a.t("Cancelar"), null)
              .show();
        });
  }
}
