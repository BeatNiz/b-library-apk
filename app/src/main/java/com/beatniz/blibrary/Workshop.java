package com.beatniz.blibrary;

import android.app.*;
import android.graphics.*;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.json.*;

final class Workshop {
  final Reader r;
  final MainActivity a;
  int ink = Color.WHITE, maxFont = 48, brushWidth = 18;
  String font = "Comic Neue";
  final Map<String, ArrayDeque<String>> undo = new HashMap<>(), redo = new HashMap<>();

  Workshop(Reader reader) {
    r = reader;
    a = r.a;
    brushWidth = a.shelf.getInt("workshopBrush", 18);
    font = a.shelf.getString("workshopFont", "Comic Neue");
    maxFont = a.shelf.getInt("workshopSize", 48);
    ink = a.shelf.getInt("workshopInk", Color.WHITE);
  }

  String key() {
    return "layers." + r.id;
  }

  JSONObject layers() throws JSONException {
    return new JSONObject(a.shelf.getString(key(), "{}"));
  }

  JSONObject meta() {
    try {
      return new JSONObject(a.shelf.getString("workshopMeta." + r.id, "{}"));
    } catch (Exception e) {
      return new JSONObject();
    }
  }

  JSONObject styles() throws JSONException {
    JSONObject value = meta().optJSONObject("styles");
    return value == null ? WorkshopText.defaults() : value;
  }

  String direction() {
    return meta().optString("direction", "ltr");
  }

  String snapshot() {
    try {
      return new JSONObject().put("layers", layers()).put("meta", meta()).toString();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  void store(JSONObject data) {
    store(data, meta());
  }

  void store(JSONObject data, JSONObject metadata) {
    try {
      String next = new JSONObject().put("layers", data).put("meta", metadata).toString(),
          previous = snapshot();
      if (previous.equals(next)) return;
      ArrayDeque<String> history = stack(undo);
      history.push(previous);
      while (history.size() > 50) history.removeLast();
      redo.remove(r.id);
      a.shelf
          .edit()
          .putString(key(), data.toString())
          .putString("workshopMeta." + r.id, metadata.toString())
          .apply();
    } catch (Exception e) {
      a.fail(e);
    }
  }

  boolean history(boolean forward) {
    Map<String, ArrayDeque<String>> from = forward ? redo : undo, to = forward ? undo : redo;
    ArrayDeque<String> history = from.get(r.id);
    if (history == null || history.isEmpty()) return false;
    try {
      JSONObject old = new JSONObject(history.peek());
      stack(to).push(snapshot());
      history.pop();
      a.shelf
          .edit()
          .putString(key(), old.getJSONObject("layers").toString())
          .putString("workshopMeta." + r.id, old.getJSONObject("meta").toString())
          .apply();
      return true;
    } catch (Exception e) {
      a.fail(e);
      return false;
    }
  }

  JSONObject projectData() throws Exception {
    return new JSONObject()
        .put("version", 3)
        .put("page", r.index)
        .put("pages", r.count)
        .put("source", a.get("title", r.id))
        .put("layers", layers())
        .put("styles", styles())
        .put("direction", direction());
  }

  ArrayDeque<String> stack(Map<String, ArrayDeque<String>> map) {
    ArrayDeque<String> values = map.get(r.id);
    if (values == null) {
      values = new ArrayDeque<>();
      map.put(r.id, values);
    }
    return values;
  }

  void saveProject(File file) throws Exception {
    try (Writer out = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
      out.write(projectData().toString());
    }
  }

  void validateProject(JSONObject data) throws Exception {
    if (data.getInt("version") < 1
        || data.getInt("version") > 3
        || data.getInt("pages") != r.count
        || data.getInt("page") < 0
        || data.getInt("page") >= r.count)
      throw new UiException("El proyecto no coincide con las páginas del libro.");
    WorkshopText.validateProject(data);
    JSONObject all = data.getJSONObject("layers");
    int layers = 0, points = 0;
    for (Iterator<String> it = all.keys(); it.hasNext(); ) {
      String key = it.next();
      int n = Integer.parseInt(key);
      if (n < 0 || n >= r.count) throw new UiException("Página inválida.");
      JSONArray list = all.getJSONArray(key);
      layers += list.length();
      if (layers > 10000) throw new UiException("Archivo de metadatos demasiado grande.");
      for (int i = 0; i < list.length(); i++) {
        JSONObject l = list.getJSONObject(i);
        String kind = l.getString("kind");
        if (!l.getString("color").matches("#[0-9a-fA-F]{6}"))
          throw new UiException("Color inválido.");
        if (kind.equals("brush")) {
          int width = l.getInt("width");
          if (width < 1 || width > 512) throw new UiException("Pincel inválido.");
          JSONArray pts = l.getJSONArray("points");
          points += pts.length();
          if (points > 100000) throw new UiException("Archivo de metadatos demasiado grande.");
          if (pts.length() == 0) throw new UiException("Trazo vacío.");
          for (int p = 0; p < pts.length(); p++) coordinates(pts.getJSONArray(p), 2);
        } else {
          if (!kind.equals("mask") && !kind.equals("text"))
            throw new UiException("Capa desconocida.");
          JSONArray rect = l.getJSONArray("rect");
          coordinates(rect, 4);
          if (rect.getDouble(2) <= 0 || rect.getDouble(3) <= 0)
            throw new UiException("Área inválida.");
          if (kind.equals("text")) {
            l.getString("text");
            if (l.getString("font").isEmpty() || l.getInt("size") < 1 || l.getInt("size") > 512)
              throw new UiException("Fuente inválida.");
          }
        }
      }
      display(list, size(n));
    }
  }

  static void coordinates(JSONArray values, int count) throws Exception {
    if (values.length() != count) throw new UiException("Coordenadas inválidas.");
    for (int n = 0; n < count; n++) {
      double x = values.getDouble(n);
      if (Double.isNaN(x) || Double.isInfinite(x) || x < 0 || x > 16000)
        throw new UiException("Coordenadas inválidas.");
    }
  }

  void open() {
    openMenu(new int[] {0, 1, 2, 3, 18, 19, 15, 16, 17, 13, 14});
  }

  void openMenu(int[] selection) {
    if (r.flag("spread")) {
      r.toggle("spread");
      a.notice(a.t("Taller en página individual. Vuelve a abrirlo para editar."));
      return;
    }
    preview();
    String[] ops = {
      "Cubrir área",
      "Pincel",
      "Rotular",
      "Tomar color",
      a.t("Elegir tinta"),
      a.t("Fuente y tamaño"),
      a.t("Editar o quitar capa"),
      a.t("Deshacer"),
      a.t("Guardar proyecto .bht"),
      a.t("Abrir proyecto .bht"),
      a.t("Exportar cómic"),
      a.t("Rehacer"),
      a.t("Grosor del pincel"),
      a.t("Zoom y ajuste"),
      a.t("Desactivar herramienta"),
      a.t("Ajustes del taller"),
      a.t("Capas y cambios"),
      a.t("Proyecto y exportación"),
      a.t("Estilos del proyecto"),
      a.t("Guion de traducción")
    };
    String[] choices = new String[selection.length];
    for (int n = 0; n < choices.length; n++) choices[n] = ops[selection[n]];
    a.menu(
        a.t("HT · Taller de rotulación"),
        a.ts(choices),
        selected -> {
          int i = selection[selected];
          if (i < 4) {
            draw(ops[i]);
            return;
          }
          switch (i) {
            case 18:
              new WorkshopText(this).styles();
              break;
            case 19:
              new WorkshopScript(this).show();
              break;
            case 15:
              openMenu(new int[] {4, 5, 12});
              break;
            case 16:
              openMenu(new int[] {6, 7, 11});
              break;
            case 17:
              openMenu(new int[] {8, 9, 10});
              break;
            case 4:
              a.ask(
                  a.t("Color hexadecimal"),
                  hex(ink),
                  v -> {
                    try {
                      ink = Color.parseColor(v);
                      a.shelf.edit().putInt("workshopInk", ink).apply();
                    } catch (Exception e) {
                      a.notice(a.t("Color inválido."));
                    }
                  });
              break;
            case 5:
              List<String> families = new ArrayList<>(WorkshopFonts.faces.keySet());
              Collections.sort(families);
              families.addAll(
                  Arrays.asList("sans-serif", "serif", "monospace", a.t("Añadir fuente…")));
              String[] fonts = families.toArray(new String[0]);
              a.menu(
                  a.t("Fuente"),
                  fonts,
                  n -> {
                    if (n == fonts.length - 1) {
                      a.files.pick(Transfers.FONT, "*/*", false);
                      return;
                    }
                    font = fonts[n];
                    a.shelf.edit().putString("workshopFont", font).apply();
                    a.ask(
                        a.t("Tamaño máximo (1–512)"),
                        "" + maxFont,
                        v -> {
                          try {
                            maxFont = Math.max(1, Math.min(512, Integer.parseInt(v)));
                            a.shelf.edit().putInt("workshopSize", maxFont).apply();
                          } catch (Exception e) {
                            a.notice(a.t("Tamaño inválido."));
                          }
                        });
                  });
              break;
            case 6:
              editLayer();
              break;
            case 7:
              if (history(false)) preview();
              else a.notice(a.t("No hay cambios para deshacer."));
              break;
            case 8:
              a.files.export(a.t("Proyecto.bht"), "application/json", this::saveProject);
              break;
            case 9:
              a.files.pick(Transfers.PROJECT, "*/*", false);
              break;
            case 10:
              a.menu(
                  a.t("Exportar cómic"),
                  new String[] {"CBZ", "CBR"},
                  format ->
                      a.files.export(
                          format == 0
                              ? a.t("Rotulación.cbz")
                              : a.t("Rotulación.cbz").replace(".cbz", ".cbr"),
                          "application/octet-stream",
                          f -> exportComic(f, format == 1)));
              break;
            case 12:
              a.ask(
                  a.t("Grosor del pincel (1–512 px)"),
                  "" + brushWidth,
                  value -> {
                    try {
                      int width = Integer.parseInt(value);
                      if (width < 1 || width > 512) throw new NumberFormatException();
                      brushWidth = width;
                      a.shelf.edit().putInt("workshopBrush", width).apply();
                    } catch (NumberFormatException ex) {
                      a.notice(a.t("Introduce un grosor entre 1 y 512."));
                    }
                  });
              break;
            case 13:
              r.zoomMenu();
              break;
            case 14:
              r.view.tool = null;
              r.view.stroke = null;
              r.toolHint(null);
              break;
            case 11:
              if (history(true)) preview();
              else a.notice(a.t("No hay cambios para rehacer."));
              break;
          }
        });
  }

  static String hex(int color) {
    return String.format(Locale.ROOT, "#%06X", color & 0xffffff);
  }

  int[] size(int page) throws IOException {
    if (page == r.index && r.editingDimensions != null) return r.editingDimensions.clone();
    try (Pages source = new Pages(a.file(r.id), r.id.endsWith(".pdf"))) {
      return source.editingSize(page);
    }
  }

  void draw(String mode) {
    r.toolHint(
        (mode.equals("Pincel") ? a.t("Pincel · %1$d px", brushWidth) : a.t(mode))
            + "\n"
            + (mode.equals("Tomar color")
                ? a.t("Toca el color de la página")
                : a.t("Arrastra sobre la página")));
    r.view.previewMode = mode;
    r.view.previewColor = ink;
    try {
      r.view.previewThickness = (float) brushWidth / size(r.index)[0];
    } catch (IOException ex) {
      a.fail(ex);
      return;
    }

    r.view.tool =
        (x, y, xx, yy, color) -> {
          if (mode.equals("Tomar color")) {
            ink = color;
            a.shelf.edit().putInt("workshopInk", ink).apply();
            r.view.tool = null;
            r.toolHint(null);
            a.notice(hex(ink));
            return;
          }
          if (mode.equals("Rotular") && Math.abs(x - xx) < .01f && Math.abs(y - yy) < .01f) {
            editTextAt(x, y);
            return;
          }
          final String book = r.id;
          final int pageIndex = r.index;
          MainActivity.Input apply =
              text -> {
                try {
                  if (!book.equals(r.id) || pageIndex != r.index) return;
                  int[] dim = size(r.index);
                  float w = dim[0], h = dim[1];
                  JSONObject all = layers();
                  JSONArray items = all.optJSONArray("" + r.index);
                  if (items == null) {
                    items = new JSONArray();
                    all.put("" + r.index, items);
                  }
                  JSONObject layer = new JSONObject().put("color", hex(ink));
                  if (mode.equals("Pincel")) {
                    JSONArray points = new JSONArray();
                    for (float[] pt : r.view.stroke)
                      points.put(new JSONArray().put(pt[0] * w).put(pt[1] * h));
                    layer.put("kind", "brush").put("width", brushWidth).put("points", points);
                  } else {
                    layer
                        .put("kind", mode.equals("Rotular") ? "text" : "mask")
                        .put(
                            "rect",
                            new JSONArray()
                                .put(Math.min(x, xx) * w)
                                .put(Math.min(y, yy) * h)
                                .put(Math.max(1, Math.abs(x - xx) * w))
                                .put(Math.max(1, Math.abs(y - yy) * h)));
                    if (mode.equals("Rotular"))
                      layer.put("font", font).put("size", maxFont).put("text", text);
                  }
                  items.put(layer);
                  if (mode.equals("Rotular")) {
                    new WorkshopText(this).edit(all, items, items.length() - 1);
                    return;
                  }
                  store(all);
                  preview();
                } catch (Exception e) {
                  a.fail(e);
                }
              };
          apply.accept("");
        };
  }

  static List<JSONObject> display(JSONArray items, int[] size) throws JSONException {
    List<JSONObject> result = new ArrayList<>();
    if (items == null) return result;
    double w = size[0], h = size[1];
    for (int i = 0; i < items.length(); i++) {
      JSONObject layer = items.getJSONObject(i);
      int color = Color.parseColor(layer.getString("color"));
      if (layer.getString("kind").equals("brush")) {
        JSONArray points = layer.getJSONArray("points");
        for (int n = 0; n < points.length(); n++) {
          JSONArray p = points.getJSONArray(Math.max(0, n - 1)), q = points.getJSONArray(n);
          result.add(
              new JSONObject()
                  .put("kind", "Pincel")
                  .put("x", p.getDouble(0) / w)
                  .put("y", p.getDouble(1) / h)
                  .put("xx", q.getDouble(0) / w)
                  .put("yy", q.getDouble(1) / h)
                  .put("color", color)
                  .put("thickness", layer.getDouble("width") / w));
        }
      } else {
        JSONArray b = layer.getJSONArray("rect");
        result.add(
            new JSONObject()
                .put("kind", layer.getString("kind").equals("text") ? "Rotular" : "Cubrir área")
                .put("x", b.getDouble(0) / w)
                .put("y", b.getDouble(1) / h)
                .put("xx", (b.getDouble(0) + b.getDouble(2)) / w)
                .put("yy", (b.getDouble(1) + b.getDouble(3)) / h)
                .put("auto_fit", layer.optBoolean("auto_fit", true))
                .put("align", layer.optString("align", "center"))
                .put("spacing", layer.optInt("spacing", 100))
                .put("outline", layer.optDouble("outline", 0) / h)
                .put("outline_color", layer.optString("outline_color", "#ffffff"))
                .put("text", layer.optString("text"))
                .put("font", layer.optString("font"))
                .put("size", layer.optDouble("size", 48) / h)
                .put("color", color));
      }
    }
    return result;
  }

  void preview() {
    try {
      JSONArray entries = layers().optJSONArray("" + r.index);
      r.view.edits = entries == null ? null : display(entries, size(r.index));
      r.view.invalidate();
    } catch (Exception e) {
      a.fail(e);
    }
  }

  boolean editTextAt(float x, float y) {
    try {
      int[] dim = size(r.index);
      JSONObject all = layers();
      JSONArray list = all.optJSONArray("" + r.index);
      if (list == null) return false;
      for (int i = list.length() - 1; i >= 0; i--) {
        JSONObject layer = list.getJSONObject(i);
        if (!"text".equals(layer.optString("kind"))) continue;
        JSONArray rect = layer.getJSONArray("rect");
        double px = x * dim[0], py = y * dim[1];
        if (px >= rect.getDouble(0)
            && py >= rect.getDouble(1)
            && px <= rect.getDouble(0) + rect.getDouble(2)
            && py <= rect.getDouble(1) + rect.getDouble(3)) {
          editLayer(all, list, i);
          return true;
        }
      }
    } catch (Exception ex) {
      a.fail(ex);
    }
    return false;
  }

  String kindName(String kind) {
    if (kind.equals("text")) return a.t("Rotular");
    if (kind.equals("brush")) return a.t("Pincel");
    if (kind.equals("mask")) return a.t("Cubrir área");
    return kind;
  }

  void editLayer() {
    try {
      JSONObject all = layers();
      JSONArray list = all.optJSONArray("" + r.index);
      if (list == null || list.length() == 0) {
        a.notice(a.t("Todavía no hay capas."));
        return;
      }
      String[] names = new String[list.length()];
      for (int i = 0; i < names.length; i++) {
        JSONObject l = list.getJSONObject(i);
        names[i] = (i + 1) + ". " + kindName(l.optString("kind")) + " " + l.optString("text");
      }
      a.menu(a.t("Capas"), names, i -> editLayer(all, list, i));
    } catch (Exception e) {
      a.fail(e);
    }
  }

  void editLayer(JSONObject all, JSONArray list, int i) {
    JSONObject l = list.optJSONObject(i);
    if ("text".equals(l.optString("kind"))) {
      new WorkshopText(this).actions(all, list, i);
      return;
    }
    String[] opts =
        "text".equals(l.optString("kind"))
            ? new String[] {
              a.t("Quitar"),
              a.t("Editar texto"),
              a.t("Aplicar fuente y tamaño actuales"),
              a.t("Aplicar tinta actual")
            }
            : new String[] {a.t("Quitar"), a.t("Aplicar tinta actual")};
    a.menu(
        (i + 1) + ". " + kindName(l.optString("kind")),
        opts,
        n -> {
          if (n == 0) {
            list.remove(i);
            store(all);
            preview();
          } else if (n == 1 && "text".equals(l.optString("kind")))
            a.ask(
                a.t("Texto"),
                l.optString("text"),
                s -> {
                  try {
                    l.put("text", s);
                    store(all);
                    preview();
                  } catch (Exception e) {
                    a.fail(e);
                  }
                });
          else
            try {
              if (n == 2) {
                l.put("font", font).put("size", maxFont);
              } else l.put("color", hex(ink));
              store(all);
              preview();
            } catch (Exception e) {
              a.fail(e);
            }
        });
  }

  void load(Uri uri) {
    a.job(
        () -> {
          JSONObject data = new JSONObject(LibraryData.json(a, uri));
          validateProject(data);
          return data;
        },
        data ->
            a.confirm(
                a.t("¿Aplicar el proyecto de %1$s al libro abierto?", data.optString("source")),
                () -> {
                  try {
                    store(
                        data.optJSONObject("layers"),
                        new JSONObject()
                            .put(
                                "styles",
                                data.optJSONObject("styles") == null
                                    ? WorkshopText.defaults()
                                    : data.getJSONObject("styles"))
                            .put("direction", data.optString("direction", "ltr")));
                  } catch (Exception e) {
                    a.fail(e);
                    return;
                  }
                  r.show(r.id, data.optInt("page"));
                }));
  }

  void exportComic(File file, boolean rar) throws Exception {
    if (!rar) {
      export(file);
      return;
    }
    File staged = File.createTempFile("lettering-", ".cbz", a.getCacheDir());
    File page = File.createTempFile("lettering-page-", ".tmp", a.getCacheDir());
    try {
      export(staged);
      try (Pages pages = new Pages(staged, false);
          OutputStream out = new FileOutputStream(file)) {
        ComicArchive.start(out);
        for (int n = 0; n < pages.size(); n++) {
          Operation.check();
          try (OutputStream image = new FileOutputStream(page)) {
            pages.original(n, image);
          }
          ComicArchive.entry(
              out, String.format(Locale.ROOT, "%06d%s", n + 1, pages.extension(n)), page);
        }
        ComicArchive.finish(out);
      }
    } finally {
      staged.delete();
      page.delete();
    }
  }

  void export(File file) throws Exception {
    JSONObject all = layers();
    boolean pdf = BookFormats.pdfPages(r.id);
    try (Pages pages = new Pages(a.file(r.id), pdf);
        ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
      for (int i = 0; i < pages.size(); i++) {
        Operation.check();
        JSONArray list = all.optJSONArray("" + i);
        boolean raw = !pdf && (list == null || list.length() == 0);
        zip.putNextEntry(
            new ZipEntry(
                String.format(Locale.ROOT, "%06d%s", i + 1, raw ? pages.extension(i) : ".png")));
        if (raw) pages.original(i, zip);
        else {
          Bitmap orig = pages.render(i, true);
          Bitmap bmp = orig.copy(Bitmap.Config.ARGB_8888, true);
          orig.recycle();
          try {
            PageView.drawEdits(
                new Canvas(bmp),
                bmp.getWidth(),
                bmp.getHeight(),
                display(list, pages.editingSize(i)));
            if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, zip))
              throw new UiException("No se pudo guardar la página.");
          } finally {
            bmp.recycle();
          }
        }
        zip.closeEntry();
      }
    }
  }
}
