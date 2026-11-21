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
  int ink = Color.WHITE, maxFont = 48;
  String font = "Comic Neue";

  Workshop(Reader reader) {
    r = reader;
    a = r.a;
  }

  String key() {
    return "layers." + r.id;
  }

  JSONObject layers() throws JSONException {
    return new JSONObject(a.shelf.getString(key(), "{}"));
  }

  void store(JSONObject data) {
    a.shelf.edit().putString(key(), data.toString()).apply();
  }

  void open() {
    if (r.flag("spread")) {
      r.toggle("spread");
      a.notice("Taller en página individual. Vuelve a abrirlo para editar.");
      return;
    }
    preview();
    String[] ops = {
      "Cubrir área",
      "Pincel",
      "Rotular",
      "Tomar color",
      "Elegir tinta",
      "Fuente y tamaño",
      "Editar o quitar capa",
      "Deshacer",
      "Guardar proyecto .bht",
      "Abrir proyecto .bht",
      "Exportar cómic CBZ"
    };
    a.menu(
        "HT · Taller de rotulación",
        ops,
        i -> {
          if (i < 4) {
            draw(ops[i]);
            return;
          }
          switch (i) {
            case 4:
              a.ask(
                  "Color hexadecimal",
                  hex(ink),
                  v -> {
                    try {
                      ink = Color.parseColor(v);
                    } catch (Exception e) {
                      a.notice("Color inválido.");
                    }
                  });
              break;
            case 5:
              List<String> families = new ArrayList<>(WorkshopFonts.faces.keySet());
              Collections.sort(families);
              families.addAll(Arrays.asList("sans-serif", "serif", "monospace", "Añadir fuente…"));
              String[] fonts = families.toArray(new String[0]);
              a.menu(
                  "Fuente",
                  fonts,
                  n -> {
                    if (n == fonts.length - 1) {
                      a.files.pick(Transfers.FONT, "*/*", false);
                      return;
                    }
                    font = fonts[n];
                    a.ask(
                        "Tamaño máximo (1–512)",
                        "" + maxFont,
                        v -> {
                          try {
                            maxFont = Math.max(1, Math.min(512, Integer.parseInt(v)));
                          } catch (Exception e) {
                            a.notice("Tamaño inválido.");
                          }
                        });
                  });
              break;
            case 6:
              editLayer();
              break;
            case 7:
              try {
                JSONObject all = layers();
                JSONArray page = all.optJSONArray("" + r.index);
                if (page != null && page.length() > 0) {
                  page.remove(page.length() - 1);
                  store(all);
                  preview();
                }
              } catch (Exception e) {
                a.fail(e);
              }
              break;
            case 8:
              a.files.export(
                  "Proyecto.bht",
                  "application/json",
                  f -> {
                    JSONObject data =
                        new JSONObject()
                            .put("version", 1)
                            .put("page", r.index)
                            .put("pages", r.count)
                            .put("source", a.get("title", r.id))
                            .put("layers", layers());
                    try (Writer out =
                        new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
                      out.write(data.toString());
                    }
                  });
              break;
            case 9:
              a.files.pick(Transfers.PROJECT, "*/*", false);
              break;
            case 10:
              a.files.export("Rotulación.cbz", "application/octet-stream", this::export);
              break;
          }
        });
  }

  static String hex(int color) {
    return String.format(Locale.ROOT, "#%06X", color & 0xffffff);
  }

  int[] size(int page) throws IOException {
    try (Pages source = new Pages(a.file(r.id), r.id.endsWith(".pdf"))) {
      return source.editingSize(page);
    }
  }

  void draw(String mode) {
    a.notice(
        mode.equals("Tomar color") ? "Toca el color de la página." : "Arrastra sobre la página.");
    r.view.tool =
        (x, y, xx, yy, color) -> {
          if (mode.equals("Tomar color")) {
            ink = color;
            r.view.tool = null;
            a.notice(hex(ink));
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
                    layer
                        .put("kind", "brush")
                        .put("width", Math.max(1, (int) (w * .012)))
                        .put("points", points);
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
                  store(all);
                  preview();
                } catch (Exception e) {
                  a.fail(e);
                }
              };
          if (mode.equals("Rotular")) a.ask("Texto de la rotulación", "", apply);
          else apply.accept("");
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

  void editLayer() {
    try {
      JSONObject all = layers();
      JSONArray list = all.optJSONArray("" + r.index);
      if (list == null || list.length() == 0) {
        a.notice("Todavía no hay capas.");
        return;
      }
      String[] names = new String[list.length()];
      for (int i = 0; i < names.length; i++) {
        JSONObject l = list.getJSONObject(i);
        names[i] = (i + 1) + ". " + l.optString("kind") + " " + l.optString("text");
      }
      a.menu(
          "Capas",
          names,
          i -> {
            JSONObject l = list.optJSONObject(i);
            String[] opts =
                "text".equals(l.optString("kind"))
                    ? new String[] {"Quitar", "Editar texto"}
                    : new String[] {"Quitar"};
            a.menu(
                names[i],
                opts,
                n -> {
                  if (n == 0) {
                    list.remove(i);
                    store(all);
                    preview();
                  } else
                    a.ask(
                        "Texto",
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
                });
          });
    } catch (Exception e) {
      a.fail(e);
    }
  }

  void load(Uri uri) {
    a.job(
        () -> {
          JSONObject data = new JSONObject(LibraryData.json(a, uri));
          if (data.getInt("version") != 1 || data.getInt("pages") != r.count)
            throw new IOException("El proyecto no coincide con el número de páginas.");
          JSONObject all = data.getJSONObject("layers");
          for (Iterator<String> it = all.keys(); it.hasNext(); ) {
            String key = it.next();
            int n = Integer.parseInt(key);
            if (n < 0 || n >= r.count) throw new IOException("Página inválida.");
            display(all.getJSONArray(key), size(n));
          }
          return data;
        },
        data ->
            a.confirm(
                "¿Aplicar el proyecto de " + data.optString("source") + " al libro abierto?",
                () -> {
                  store(data.optJSONObject("layers"));
                  r.show(r.id, data.optInt("page"));
                }));
  }

  void export(File file) throws Exception {
    JSONObject all = layers();
    boolean pdf = r.id.endsWith(".pdf");
    try (Pages pages = new Pages(a.file(r.id), pdf);
        ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
      for (int i = 0; i < pages.size(); i++) {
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
              throw new IOException("No se pudo guardar la página.");
          } finally {
            bmp.recycle();
          }
        }
        zip.closeEntry();
      }
    }
  }
}
