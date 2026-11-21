package com.beatniz.blibrary;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.text.Normalizer;
import java.util.*;

final class CollectionScreen {
  final MainActivity a;
  String query = "", scope = "Todos", folder = "", format = "";
  final String[] scopes = {
    "Todos", "Favoritos", "Sin empezar", "En lectura", "Terminado", "Historial"
  };
  static final String[] fields = {
    "display",
    "type",
    "authors",
    "artists",
    "series",
    "volume",
    "publisher",
    "date",
    "edition",
    "language",
    "isbn",
    "notes",
    "folder"
  };
  static final String[] labels = {
    "Título",
    "Tipo de obra",
    "Autoría / guion",
    "Ilustración",
    "Serie",
    "Tomo",
    "Editorial",
    "Fecha de publicación",
    "Edición",
    "Idioma",
    "ISBN",
    "Notas",
    "Carpeta virtual"
  };
  List<String> visible = new ArrayList<>();
  LinearLayout rows;

  CollectionScreen(MainActivity a) {
    this.a = a;
  }

  List<String> ids() {
    List<String> ids = new ArrayList<>();
    for (String key : a.shelf.getAll().keySet())
      if (key.startsWith("title.")) ids.add(key.substring(6));
    Collections.sort(ids, (x, y) -> Pages.naturalCompare(a.title(x), a.title(y)));
    return ids;
  }

  static String fold(String s) {
    return Normalizer.normalize(s, Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "")
        .toLowerCase(Locale.ROOT)
        .replaceAll("(?<![0-9])0+(?=[0-9])", "");
  }

  String state(String id) {
    return a.shelf.getString("state." + id, a.page(id) > 0 ? "En lectura" : "Sin empezar");
  }

  void show() {
    a.root.removeAllViews();
    LinearLayout head = new LinearLayout(a);
    head.setGravity(Gravity.CENTER_VERTICAL);
    ImageView mark = new ImageView(a);
    mark.setImageResource(a.shelf.getBoolean("prism", false) ? R.drawable.prism : R.drawable.mark);
    head.addView(mark, a.dp(48), a.dp(48));
    head.addView(a.label("B-Library", 26, MainActivity.PAPER));
    Space spacer = new Space(a);
    head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
    head.addView(
        a.button(
            "BeatNiz ↗",
            () -> {
              try {
                a.startActivity(
                    new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/BeatNiz")));
              } catch (ActivityNotFoundException e) {
                a.fail(e);
              }
            }));
    a.root.addView(head);
    ImageView art = new ImageView(a);
    art.setImageResource(
        a.shelf.getBoolean("prism", false) ? R.drawable.prism : R.drawable.astro_skull);
    art.setScaleType(ImageView.ScaleType.CENTER_CROP);
    a.root.addView(art, -1, a.dp(64));
    LinearLayout tools = new LinearLayout(a);
    a.root.addView(tools);
    a.equal(tools, a.button("Añadir", () -> a.files.pick(Transfers.BOOKS, "*/*", true)));
    a.equal(tools, a.button("Colección", this::filters));
    a.equal(tools, a.button("Más", this::actions));
    EditText search = new EditText(a);
    search.setSingleLine();
    search.setHint("Buscar en mi colección");
    search.setText(query);
    a.root.addView(search);
    search.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int st, int n, int after) {}

          public void onTextChanged(CharSequence s, int st, int before, int count) {
            query = s.toString();
            populate();
          }

          public void afterTextChanged(Editable s) {}
        });
    ScrollView scroll = new ScrollView(a);
    a.root.addView(scroll);
    rows = new LinearLayout(a);
    rows.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(rows);
    populate();
    a.root.setFocusableInTouchMode(true);
    a.root.requestFocus();
  }

  void populate() {
    rows.removeAllViews();
    visible.clear();
    rows.addView(
        a.label(
            scope
                + (folder.isEmpty() ? "" : " · " + folder)
                + (format.isEmpty() ? "" : " · " + format),
            18,
            MainActivity.AMBER));
    List<String> books = ids();
    if (scope.equals("Historial"))
      Collections.sort(
          books,
          (x, y) -> Long.compare(a.shelf.getLong("used." + y, 0), a.shelf.getLong("used." + x, 0)));
    if (!folder.isEmpty() && a.shelf.getBoolean("seriesDir." + folder, false))
      Collections.sort(books, a.organize::compare);
    LinearLayout tiles = null;
    int columns = a.shelf.getInt("columns", 0), column = 0;
    for (String id : books) {
      boolean fav = a.shelf.getBoolean("fav." + id, false);
      String dir = a.get("folder", id);
      if (!folder.isEmpty() && !dir.equals(folder) && !dir.startsWith(folder + "/")) continue;
      if (!format.isEmpty() && !id.endsWith("." + format.toLowerCase(Locale.ROOT))) continue;
      if (scope.equals("Favoritos") && !fav && !a.shelf.getBoolean("dirFav." + dir, false)
          || scope.equals("Historial") && !a.shelf.contains("used." + id)) continue;
      if (!scope.equals("Todos")
          && !scope.equals("Favoritos")
          && !scope.equals("Historial")
          && !scope.equals(state(id))) continue;
      if (!fold(a.title(id) + " " + a.get("title", id) + " " + a.get("series", id))
          .contains(fold(query))) continue;
      visible.add(id);
      Button row =
          a.button(
              (fav ? "★  " : "") + a.title(id) + "\n" + state(id) + "  ·  Pág. " + (a.page(id) + 1),
              () -> a.read(id, a.page(id)));
      row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
      row.setOnLongClickListener(
          v -> {
            manage(id);
            return true;
          });
      if (columns == 0) {
        rows.addView(row);
      } else {
        if (column % columns == 0) {
          tiles = new LinearLayout(a);
          rows.addView(tiles);
        }
        LinearLayout tile = new LinearLayout(a);
        tile.setOrientation(LinearLayout.VERTICAL);
        tiles.addView(tile, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView cover = new ImageView(a);
        tile.addView(cover, -1, a.dp(200 / columns + 46));
        cover.setContentDescription(a.title(id));
        cover.setImageResource(R.drawable.mark);
        cover.setOnClickListener(v -> a.read(id, a.page(id)));
        cover.setOnLongClickListener(
            v -> {
              manage(id);
              return true;
            });
        tile.addView(row);
        column++;
        loadCover(id, cover);
      }
    }
    if (rows.getChildCount() == 1)
      rows.addView(
          a.label(
              books.isEmpty() ? "Añade un PDF, CBZ o CBR para empezar." : "Sin coincidencias",
              16,
              MainActivity.PAPER));
  }

  void loadCover(String id, ImageView cover) {
    MainActivity.worker.execute(
        () -> {
          try {
            java.io.File f = new java.io.File(a.getCacheDir(), "cover-" + id + ".jpg");
            android.graphics.Bitmap small;
            if (f.isFile()) small = android.graphics.BitmapFactory.decodeFile(f.getPath());
            else
              try (Pages pages = new Pages(a.file(id), id.endsWith(".pdf"))) {
                android.graphics.Bitmap original = pages.read(0);
                int h = 220,
                    w =
                        Math.max(
                            1,
                            Math.min(
                                400,
                                (int) ((double) original.getWidth() * h / original.getHeight())));
                small = android.graphics.Bitmap.createScaledBitmap(original, w, h, true);
                if (original != small) original.recycle();
                try (java.io.OutputStream out = new java.io.FileOutputStream(f)) {
                  small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 84, out);
                }
              }
            a.runOnUiThread(
                () -> {
                  if (cover.isAttachedToWindow()) cover.setImageBitmap(small);
                });
          } catch (Exception ignored) {
          }
        });
  }

  void filters() {
    a.menu(
        "Filtrar colección",
        new String[] {"Vista o estado", "Carpeta", "Formato", "Quitar filtros"},
        i -> {
          if (i == 0)
            a.menu(
                "Vista",
                scopes,
                n -> {
                  scope = scopes[n];
                  populate();
                });
          if (i == 1) {
            TreeSet<String> dirs = new TreeSet<>();
            for (String id : ids()) {
              String path = a.get("folder", id);
              while (!path.isEmpty()) {
                dirs.add(path);
                int pos = path.lastIndexOf('/');
                path = pos < 0 ? "" : path.substring(0, pos);
              }
            }
            List<String> names = new ArrayList<>();
            names.add("Todas");
            names.addAll(dirs);
            a.menu(
                "Carpetas",
                names.toArray(new String[0]),
                n -> {
                  folder = n == 0 ? "" : names.get(n);
                  populate();
                });
          }
          if (i == 2) {
            String[] f = {"Todos", "PDF", "CBZ", "CBR"};
            a.menu(
                "Formato",
                f,
                n -> {
                  format = n == 0 ? "" : f[n];
                  populate();
                });
          }
          if (i == 3) {
            folder = "";
            format = "";
            query = "";
            scope = "Todos";
            show();
          }
        });
  }

  void actions() {
    String[] items = {
      "Continuar leyendo",
      "Escenas y etiquetas",
      "Importar carpeta",
      "Conversor de imágenes",
      "Exportar listado",
      "Respaldar colección",
      "Restaurar colección",
      "Tutorial",
      "Seleccionar varios",
      "Gestionar carpetas",
      "Centralizar archivos…",
      "Vista de biblioteca",
      "Gestionar historial",
      "Apariencia"
    };
    a.menu(
        "Mi colección",
        items,
        i -> {
          switch (i) {
            case 0:
              String last = a.shelf.getString("last", "");
              if (a.shelf.contains("title." + last)) a.read(last, a.page(last));
              else a.notice("Todavía no hay lecturas.");
              break;
            case 1:
              a.reader.scenes(null);
              break;
            case 2:
              a.files.tree();
              break;
            case 3:
              a.files.converter();
              break;
            case 4:
              a.files.listing();
              break;
            case 5:
              a.files.backup();
              break;
            case 6:
              a.files.pick(Transfers.RESTORE, "*/*", false);
              break;
            case 7:
              a.tutorial();
              break;
            case 8:
              a.organize.batch();
              break;
            case 9:
              a.organize.chooseFolder();
              break;
            case 10:
              a.files.exportFolder = folder;
              a.files.destination();
              break;
            case 11:
              a.menu(
                  "Vista",
                  new String[] {
                    "Lista", "Portadas grandes", "Portadas medianas", "Portadas pequeñas"
                  },
                  n -> {
                    a.shelf.edit().putInt("columns", n).apply();
                    populate();
                  });
              break;
            case 13:
              a.menu(
                  "Apariencia",
                  new String[] {"Astro Skull", "Prisma · Pink Floyd"},
                  n -> {
                    a.shelf.edit().putBoolean("prism", n == 1).apply();
                    a.root.setBackgroundColor(
                        n == 1 ? android.graphics.Color.BLACK : MainActivity.INK);
                    show();
                  });
              break;
            case 12:
              List<String> recent = new ArrayList<>();
              for (String id : ids()) if (a.shelf.contains("used." + id)) recent.add(id);
              String[] names = new String[recent.size() + 1];
              names[0] = "Vaciar historial";
              for (int n = 0; n < recent.size(); n++) names[n + 1] = a.title(recent.get(n));
              a.menu(
                  "Quitar del historial",
                  names,
                  n ->
                      a.confirm(
                          n == 0 ? "¿Vaciar el historial?" : "¿Quitar esta lectura del historial?",
                          () -> {
                            SharedPreferences.Editor e = a.shelf.edit();
                            for (String id :
                                n == 0 ? recent : Collections.singletonList(recent.get(n - 1)))
                              e.remove("used." + id);
                            e.apply();
                            populate();
                          }));
              break;
          }
        });
  }

  void manage(String id) {
    boolean fav = a.shelf.getBoolean("fav." + id, false);
    a.menu(
        a.title(id),
        new String[] {
          "Ficha bibliográfica",
          fav ? "Quitar de favoritos" : "Añadir a favoritos",
          "Estado de lectura",
          "Escenas",
          "Retirar de mi colección",
          "Localizar archivo…",
          "Borrar original del dispositivo…"
        },
        i -> {
          if (i == 0) record(id);
          if (i == 1) {
            a.shelf.edit().putBoolean("fav." + id, !fav).apply();
            populate();
          }
          if (i == 2) {
            String[] states = {"Sin empezar", "En lectura", "Terminado"};
            a.menu(
                "Estado",
                states,
                n -> {
                  SharedPreferences.Editor e = a.shelf.edit();
                  a.organize.state(e, id, states[n]);
                  if (n == 0) e.putInt("page." + id, 0);
                  e.apply();
                  populate();
                });
          }
          if (i == 3) a.reader.scenes(id);
          if (i == 6) {
            String location = a.get("uri", id);
            if (location.isEmpty()) {
              a.notice("Localiza el archivo original primero.");
              return;
            }
            a.confirm(
                "¿Borrar el archivo original "
                    + a.get("title", id)
                    + " del dispositivo? La copia privada de la colección seguirá disponible.",
                () ->
                    a.job(
                        () -> {
                          if (!android.provider.DocumentsContract.deleteDocument(
                              a.getContentResolver(), Uri.parse(location)))
                            throw new java.io.IOException(
                                "El proveedor no pudo borrar el documento.");
                          a.shelf.edit().remove("uri." + id).apply();
                          return true;
                        },
                        ok -> a.notice("Original borrado.")));
            return;
          }
          if (i == 5) {
            a.files.locate = id;
            a.files.pick(Transfers.LOCATE, "*/*", false);
          }
          if (i == 4)
            a.confirm(
                "¿Retirar la copia privada de la colección? El archivo elegido al importar se"
                    + " conserva.",
                () -> {
                  if (a.file(id).exists() && !a.file(id).delete()) {
                    a.notice("No se pudo retirar la copia.");
                    return;
                  }
                  a.shelf.edit().remove("title." + id).apply();
                  populate();
                });
        });
  }

  boolean validField(String type, String date) {
    if (!Arrays.asList("", "Cómic", "Manga", "Libro", "Otro").contains(type)) {
      a.notice("Tipo de obra: Cómic, Manga, Libro u Otro.");
      return false;
    }
    if (!date.isEmpty())
      try {
        String pattern =
            date.length() == 4 ? "yyyy" : date.length() == 7 ? "yyyy-MM" : "yyyy-MM-dd";
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat(pattern, Locale.ROOT);
        fmt.setLenient(false);
        if (!date.equals(fmt.format(fmt.parse(date))))
          throw new java.text.ParseException("Fecha", 0);
      } catch (Exception ex) {
        a.notice("Usa una fecha válida: AAAA, AAAA-MM o AAAA-MM-DD.");
        return false;
      }
    return true;
  }

  void record(String id) {
    ScrollView scroll = new ScrollView(a);
    LinearLayout form = new LinearLayout(a);
    form.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(form);
    EditText[] inputs = new EditText[fields.length];
    for (int n = 0; n < fields.length; n++) {
      form.addView(a.label(labels[n], 14, MainActivity.AMBER));
      inputs[n] = new EditText(a);
      inputs[n].setText(n == 0 ? a.title(id) : a.get(fields[n], id));
      form.addView(inputs[n]);
    }
    new AlertDialog.Builder(a)
        .setTitle("Ficha bibliográfica")
        .setView(scroll)
        .setPositiveButton(
            "Guardar",
            (d, w) -> {
              if (!validField(
                  inputs[1].getText().toString().trim(), inputs[7].getText().toString().trim()))
                return;
              SharedPreferences.Editor e = a.shelf.edit();
              for (int n = 0; n < fields.length; n++) {
                String v = inputs[n].getText().toString().trim();
                if (v.isEmpty()) e.remove(fields[n] + "." + id);
                else e.putString(fields[n] + "." + id, v);
              }
              e.apply();
              if (a.current == null) populate();
            })
        .setNegativeButton("Cancelar", null)
        .show();
  }

  String next(String id) {
    String series = a.get("series", id), dir = a.get("folder", id);
    if (series.isEmpty() && (dir.isEmpty() || !a.shelf.getBoolean("seriesDir." + dir, false)))
      return null;
    List<String> books = new ArrayList<>();
    for (String key : ids()) {
      if (series.isEmpty() ? dir.equals(a.get("folder", key)) : series.equals(a.get("series", key)))
        books.add(key);
    }
    Collections.sort(books, a.organize::compare);
    int n = books.indexOf(id) + 1;
    return n > 0 && n < books.size() ? books.get(n) : null;
  }
}
