package com.beatniz.blibrary;

import android.content.SharedPreferences;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class LibraryData {
  static final String[] tables = {
    "shelves", "library_files", "recent", "reading_modes", "bookmarks"
  };
  static final String[] states = {"Sin empezar", "En lectura", "Terminado"};

  static void backup(MainActivity a, File target) throws Exception {
    checkIdle(a);
    JSONObject t = new JSONObject(), android = new JSONObject();
    for (String table : tables) t.put(table, new JSONArray());
    Set<String> dirs = a.organize.folders();
    for (String id : a.collection.ids()) {
      String dir = a.get("folder", id), original = a.get("title", id);
      String path = "C:\\B-Library\\" + id.substring(0, id.lastIndexOf('.')) + "\\" + original;
      android.put(path, id);
      JSONArray row =
          new JSONArray()
              .put(path)
              .put(dir)
              .put(a.shelf.getBoolean("fav." + id, false) ? 1 : 0)
              .put(Arrays.asList(states).indexOf(a.collection.state(id)))
              .put(
                  a.shelf.contains("order." + id)
                      ? a.shelf.getInt("order." + id, 0)
                      : JSONObject.NULL);
      for (int i = 0; i < 12; i++) row.put(a.get(CollectionScreen.fields[i], id));
      row.put(
          a.collection.state(id).equals("Terminado") && a.shelf.contains("completed." + id)
              ? a.shelf.getLong("completed." + id, 0)
              : JSONObject.NULL);
      t.getJSONArray("library_files").put(row);
      while (!dir.isEmpty()) {
        dirs.add(dir);
        int slash = dir.lastIndexOf('/');
        dir = slash < 0 ? "" : dir.substring(0, slash);
      }
      if (a.shelf.contains("used." + id) || a.page(id) > 0)
        t.getJSONArray("recent")
            .put(
                new JSONArray()
                    .put(path)
                    .put(a.page(id))
                    .put(
                        a.shelf.contains("used." + id)
                            ? a.shelf.getLong("used." + id, 0) / 1000
                            : JSONObject.NULL));
      t.getJSONArray("reading_modes")
          .put(
              new JSONArray()
                  .put(path)
                  .put(a.shelf.getBoolean("rtl." + id, false) ? 1 : 0)
                  .put(a.shelf.getBoolean("spread." + id, false) ? 1 : 0));
      String prefix = "mark." + id + ".";
      for (String k : a.shelf.getAll().keySet())
        if (k.startsWith(prefix)) {
          JSONObject m = new JSONObject(a.shelf.getString(k, "{}"));
          t.getJSONArray("bookmarks")
              .put(
                  new JSONArray()
                      .put(path)
                      .put(Integer.parseInt(k.substring(prefix.length())))
                      .put(m.optString("name"))
                      .put(m.optString("tags")));
        }
    }
    for (String dir : dirs)
      t.getJSONArray("shelves")
          .put(
              new JSONArray()
                  .put(dir)
                  .put(a.shelf.getBoolean("seriesDir." + dir, false) ? 1 : 0)
                  .put(a.shelf.getBoolean("dirFav." + dir, false) ? 1 : 0)
                  .put(a.shelf.getBoolean("dirRead." + dir, false) ? 1 : 0)
                  .put(
                      a.shelf.contains("dirCompleted." + dir)
                          ? a.shelf.getLong("dirCompleted." + dir, 0)
                          : JSONObject.NULL));
    try (Writer out =
        new OutputStreamWriter(new FileOutputStream(target), StandardCharsets.UTF_8)) {
      out.write(
          new JSONObject()
              .put("format", "B-Library")
              .put("version", 4)
              .put("tables", t)
              .put("android_ids", android)
              .toString());
    }
  }

  static String json(MainActivity a, Uri uri) throws IOException {
    try (InputStream input = a.getContentResolver().openInputStream(uri);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      if (input == null) throw new UiException("Archivo inaccesible.");
      byte[] buf = new byte[8192];
      int n;
      while ((n = input.read(buf)) != -1) {
        Operation.check();
        if (out.size() + n > 32 * 1024 * 1024)
          throw new UiException("Archivo de metadatos demasiado grande.");
        out.write(buf, 0, n);
      }
      String text = out.toString("UTF-8");
      InputLimits.json(text);
      return text;
    }
  }

  static String basename(String path) {
    return path.replace('\\', '/').substring(path.replace('\\', '/').lastIndexOf('/') + 1);
  }

  static String restore(MainActivity a, Uri uri) throws Exception {
    return restore(a, uri, false);
  }

  static String restore(MainActivity a, Uri uri, boolean replace) throws Exception {
    checkIdle(a);
    JSONObject backup = new JSONObject(json(a, uri));
    int version = backup.getInt("version");
    if (!"B-Library".equals(backup.getString("format")) || version < 1 || version > 4)
      throw new UiException("Copia .blibrary incompatible.");
    JSONObject t = backup.getJSONObject("tables");
    for (String k : tables)
      if (t.getJSONArray(k).length() > InputLimits.ENTRIES)
        throw new UiException("Archivo de metadatos demasiado grande.");
    Map<String, JSONObject> metadata = new LinkedHashMap<>();
    Map<String, Integer> names = new HashMap<>();
    JSONArray books = t.getJSONArray("library_files");
    for (int i = 0; i < books.length(); i++) {
      JSONArray r = books.getJSONArray(i);
      String path = r.getString(0), name = basename(path).toLowerCase(Locale.ROOT);
      if (r.getLong(3) < 0 || r.getLong(3) >= states.length)
        throw new UiException("Copia .blibrary incompatible.");
      JSONObject m =
          new JSONObject()
              .put("folder", r.getString(1))
              .put("fav", r.getInt(2) != 0)
              .put("state", states[r.getInt(3)]);
      if (!r.isNull(4)) m.put("order", r.getInt(4));
      if (version == 4 && !r.isNull(17)) m.put("completed", r.getLong(17));
      for (int f = 0; f < 12; f++)
        m.put(CollectionScreen.fields[f], version == 1 ? "" : r.getString(5 + f));
      metadata.put(path, m);
      names.put(name, names.containsKey(name) ? names.get(name) + 1 : 1);
    }
    for (String table : new String[] {"recent", "reading_modes", "bookmarks"}) {
      JSONArray rows = t.getJSONArray(table);
      for (int i = 0; i < rows.length(); i++) {
        JSONArray row = rows.getJSONArray(i);
        JSONObject m = metadata.get(row.getString(0));
        if (m == null) continue;
        if (table.equals("recent")) {
          m.put("page", checkedPage(row));
          if (!row.isNull(2)) {
            long seconds = row.getLong(2);
            if (seconds < 0 || seconds > Long.MAX_VALUE / 1000)
              throw new UiException("Copia .blibrary incompatible.");
            m.put("used", seconds * 1000);
          }
        } else if (table.equals("reading_modes")) {
          m.put("rtl", row.getInt(1) != 0);
          m.put("spread", row.getInt(2) != 0);
        } else
          m.put(
              "mark:" + checkedPage(row),
              new JSONObject()
                  .put("name", row.getString(2))
                  .put("tags", row.getString(3))
                  .toString());
      }
    }
    JSONObject ids = backup.optJSONObject("android_ids");
    List<String> local = a.collection.ids();
    SharedPreferences.Editor editor = a.shelf.edit();
    int matched = 0;
    long latest = -1;
    String last = null;
    if (replace) {
      for (String key : a.shelf.getAll().keySet()) {
        if (key.startsWith("title.")
            || key.startsWith("dir.")
            || key.startsWith("seriesDir.")
            || key.startsWith("dirFav.")
            || key.startsWith("dirRead.")
            || key.startsWith("dirCompleted.")
            || key.startsWith("pending.")) editor.remove(key);
      }
      editor.remove("last");
    }
    JSONArray dirs = t.getJSONArray("shelves");
    for (int n = 0; n < dirs.length(); n++) {
      JSONArray row = dirs.getJSONArray(n);
      String dir = row.getString(0);
      editor
          .putBoolean("dir." + dir, true)
          .putBoolean("seriesDir." + dir, row.getInt(1) != 0)
          .putBoolean("dirFav." + dir, row.optInt(2) != 0)
          .putBoolean("dirRead." + dir, row.optInt(3) != 0);
      if (!row.isNull(4)) editor.putLong("dirCompleted." + dir, row.getLong(4));
      else editor.remove("dirCompleted." + dir);
    }
    for (String path : metadata.keySet()) {
      String id = ids == null ? "" : ids.optString(path),
          name = basename(path).toLowerCase(Locale.ROOT);
      if (!local.contains(id)) {
        id = "";
        if (names.get(name) == 1)
          for (String book : local) {
            if (a.get("title", book).equalsIgnoreCase(name)) {
              if (!id.isEmpty()) {
                id = "";
                break;
              }
              id = book;
            }
          }
      }
      if (id.isEmpty()) {
        String original = basename(path);
        int dot = original.lastIndexOf('.');
        if (dot < 0
            || !original.substring(dot).toLowerCase(Locale.ROOT).matches("[.](pdf|cbz|cbr)"))
          throw new UiException("Formato desconocido en la copia.");
        id =
            UUID.nameUUIDFromBytes(path.getBytes(StandardCharsets.UTF_8))
                + original.substring(dot).toLowerCase(Locale.ROOT);
      }
      if (a.file(id).isFile()) matched++;
      editor.putString("title." + id, basename(path));
      apply(a, editor, id, metadata.get(path));
      long used = metadata.get(path).optLong("used", 0);
      if (used > latest && used > 0) {
        latest = used;
        last = id;
      }
    }
    if (last != null) editor.putString("last", last);
    editor.apply();
    return a.t(
        "Fichas vinculadas: %1$d de %2$d. Los títulos pendientes permiten localizar el original.",
        matched, books.length());
  }

  static int checkedPage(JSONArray row) throws Exception {
    long page = row.getLong(1);
    if (page < 0 || page > 100000) throw new UiException("Página inválida.");
    return (int) page;
  }

  static void checkIdle(MainActivity a) throws IOException {
    for (String key : a.shelf.getAll().keySet())
      if (key.startsWith("move."))
        throw new UiException(
            "Reintenta el movimiento pendiente o localiza el original antes de respaldar o"
                + " restaurar la colección.");
  }

  private static void apply(MainActivity a, SharedPreferences.Editor e, String id, Object value)
      throws Exception {
    JSONObject m = (JSONObject) value;
    for (String key : a.shelf.getAll().keySet())
      if (key.startsWith("mark." + id + ".")) e.remove(key);
    e.remove("page." + id)
        .remove("used." + id)
        .remove("order." + id)
        .remove("completed." + id)
        .remove("rtl." + id)
        .remove("spread." + id);
    for (Iterator<String> it = m.keys(); it.hasNext(); ) {
      String f = it.next(), key = f + "." + id;
      if (f.startsWith("mark:")) e.putString("mark." + id + "." + f.substring(5), m.getString(f));
      else if (f.equals("used") || f.equals("completed")) e.putLong(key, m.getLong(f));
      else if (f.equals("page") || f.equals("order")) e.putInt(key, m.getInt(f));
      else if (f.equals("rtl") || f.equals("spread") || f.equals("fav"))
        e.putBoolean(key, m.getBoolean(f));
      else if (m.getString(f).isEmpty()) e.remove(key);
      else e.putString(key, m.getString(f));
    }
  }
}
