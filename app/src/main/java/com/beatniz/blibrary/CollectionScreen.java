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
  EditText search;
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

  static boolean matches(String text, String query) {
    String folded = fold(text);
    for (String part : fold(query).trim().split("\\s+")) if (!folded.contains(part)) return false;
    return true;
  }

  String state(String id) {
    return a.shelf.getString("state." + id, a.page(id) > 0 ? "En lectura" : "Sin empezar");
  }

  void show() {
    a.dismissNotice();
    boolean compact = a.getResources().getConfiguration().screenHeightDp < 500;
    a.root.removeAllViews();
    LinearLayout head = new LinearLayout(a);
    head.setGravity(Gravity.CENTER_VERTICAL);
    ImageView mark = new ImageView(a);
    mark.setImageResource(a.prism() ? R.drawable.prism_icon : R.drawable.mark);
    head.addView(mark, a.dp(36), a.dp(36));
    TextView heading = a.label("B-Library", 23, MainActivity.PAPER);
    if (a.prism())
      heading.setTypeface(
          android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD_ITALIC));
    head.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
    head.addView(
        a.button(
            Authorship.LABEL,
            () -> {
              try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Authorship.PROFILE)));
              } catch (ActivityNotFoundException e) {
                a.fail(e);
              }
            }));
    a.root.addView(head);
    ImageView art = new ImageView(a);
    art.setImageResource(a.prism() ? R.drawable.prism : R.drawable.astro_skull);
    art.setContentDescription(a.prism() ? "Prisma · Pink Floyd" : "Astro Skull");
    art.setScaleType(a.prism() ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
    if (a.getResources().getConfiguration().screenHeightDp >= 500)
      a.root.addView(art, -1, a.dp(a.prism() ? 72 : 56));
    LinearLayout tools = new LinearLayout(a);
    a.root.addView(tools);
    a.equal(tools, a.primary("Añadir", () -> a.files.pick(Transfers.BOOKS, "*/*", true)));
    a.equal(tools, a.button("Filtros", this::filters));
    search = new EditText(a);
    search.setSingleLine();
    search.setHint("Buscar en mi colección");
    search.setText(query);
    search.setTextSize(16);
    search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
    search.setOnEditorActionListener(
        (v, action, event) -> {
          ((android.view.inputmethod.InputMethodManager) a.getSystemService(a.INPUT_METHOD_SERVICE))
              .hideSoftInputFromWindow(search.getWindowToken(), 0);
          search.clearFocus();
          return true;
        });
    LinearLayout searchRow = new LinearLayout(a);
    searchRow.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
    Button clear = a.button("×", () -> search.setText(""));
    clear.setContentDescription("Borrar búsqueda");
    searchRow.addView(clear, new LinearLayout.LayoutParams(a.dp(48), a.dp(48)));
    if (compact) tools.addView(searchRow, new LinearLayout.LayoutParams(0, -2, 2));
    else a.root.addView(searchRow);
    HorizontalScrollView chips = new HorizontalScrollView(a);
    chips.setHorizontalScrollBarEnabled(false);
    LinearLayout quick = new LinearLayout(a);
    for (String name : new String[] {"Todos", "Favoritos", "En lectura", "Historial"}) {
      Button chip =
          a.button(
              scope.equals(name) ? name + " ✓" : name,
              () -> {
                scope = name;
                show();
              });
      chip.setSelected(scope.equals(name));
      if (scope.equals(name)) chip.setTextColor(a.prism() ? 0xffdedede : MainActivity.AMBER);
      chip.setContentDescription(name + (scope.equals(name) ? ", seleccionado" : ""));
      quick.addView(chip);
    }
    chips.addView(quick);
    if (!compact) a.root.addView(chips);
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
    a.root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    rows = new LinearLayout(a);
    rows.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(rows);
    populate();
    LinearLayout nav = new LinearLayout(a);
    a.equal(
        nav,
        a.button(
            "Biblioteca",
            () -> {
              scope = "Todos";
              folder = "";
              format = "";
              query = "";
              show();
            }));
    a.equal(nav, a.button("Talleres", this::workshops));
    a.equal(nav, a.button("Más", this::more));
    a.root.addView(nav);
    a.root.setFocusableInTouchMode(true);
    a.root.requestFocus();
  }

  void populate() {
    rows.removeAllViews();
    visible.clear();
    TextView summary =
        a.label(
            scope
                + (folder.isEmpty() ? "" : " · " + folder)
                + (format.isEmpty() ? "" : " · " + format),
            18,
            MainActivity.AMBER);
    rows.addView(summary);
    List<String> books = ids();
    String last = a.shelf.getString("last", "");
    if (query.isEmpty()
        && folder.isEmpty()
        && format.isEmpty()
        && scope.equals("Todos")
        && books.contains(last)
        && a.file(last).isFile()) {
      Button resume =
          a.primary(
              "Continuar leyendo\n" + a.title(last) + " · Pág. " + (a.page(last) + 1),
              () -> a.read(last, a.page(last)));
      resume.setMaxLines(3);
      resume.setEllipsize(android.text.TextUtils.TruncateAt.END);
      rows.addView(resume);
    }
    if (scope.equals("Historial"))
      Collections.sort(
          books,
          (x, y) -> Long.compare(a.shelf.getLong("used." + y, 0), a.shelf.getLong("used." + x, 0)));
    if (!folder.isEmpty() && a.shelf.getBoolean("seriesDir." + folder, false))
      Collections.sort(books, a.organize::compare);
    if (!folder.isEmpty() && a.shelf.getBoolean("dirRead." + folder, false))
      rows.addView(
          a.label(
              "Carpeta terminada · "
                  + DetailsView.completion(a.shelf.getLong("dirCompleted." + folder, 0)),
              14,
              MainActivity.PAPER));
    DetailsView details = a.shelf.getBoolean("details", false) ? new DetailsView(a, rows) : null;
    LinearLayout tiles = null;
    int columns = a.shelf.getInt("columns", 2), column = 0;
    for (String id : books) {
      boolean fav = a.shelf.getBoolean("fav." + id, false);
      String dir = a.get("folder", id);
      if (!folder.isEmpty() && !dir.equals(folder) && !dir.startsWith(folder + "/")) continue;
      if (!format.isEmpty() && !id.endsWith("." + format.toLowerCase(Locale.ROOT))) continue;
      if (scope.equals("Favoritos") && !fav && !favoriteFolder(dir)
          || scope.equals("Historial") && !a.shelf.contains("used." + id)) continue;
      if (!scope.equals("Todos")
          && !scope.equals("Favoritos")
          && !scope.equals("Historial")
          && !scope.equals(state(id))) continue;
      if (!matches(a.title(id) + " " + a.get("title", id) + " " + a.get("series", id), query))
        continue;
      visible.add(id);
      if (details != null) {
        details.add(id);
        continue;
      }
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
      row.setMaxLines(columns == 0 ? 3 : 4);
      row.setEllipsize(android.text.TextUtils.TruncateAt.END);
      Button manage = a.button("⋮", () -> manage(id));
      manage.setContentDescription("Gestionar " + a.title(id));
      if (columns == 0) {
        LinearLayout entry = new LinearLayout(a);
        entry.setGravity(Gravity.CENTER_VERTICAL);
        entry.addView(row, new LinearLayout.LayoutParams(0, -2, 1));
        entry.addView(manage, new LinearLayout.LayoutParams(a.dp(48), a.dp(48)));
        rows.addView(entry);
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
        cover.setImageResource(a.prism() ? R.drawable.prism_icon : R.drawable.mark);
        cover.setOnClickListener(v -> a.read(id, a.page(id)));
        cover.setOnLongClickListener(
            v -> {
              manage(id);
              return true;
            });
        tile.addView(row);
        tile.addView(manage, new LinearLayout.LayoutParams(-1, a.dp(48)));
        column++;
        loadCover(id, cover);
      }
    }
    if (columns > 0 && tiles != null && column % columns != 0) {
      for (int n = column % columns; n < columns; n++)
        tiles.addView(new Space(a), new LinearLayout.LayoutParams(0, 1, 1));
    }
    summary.append(" · " + visible.size() + (visible.size() == 1 ? " título" : " títulos"));
    if (visible.isEmpty()) {
      rows.addView(
          a.label(
              books.isEmpty() ? "Tu próxima lectura empieza aquí" : "No encontramos títulos",
              22,
              MainActivity.PAPER));
      rows.addView(
          a.label(
              books.isEmpty()
                  ? "Añade un PDF, CBZ o CBR. Tu página se guardará para continuar cuando quieras."
                  : "Prueba otra búsqueda o quita los filtros para ver tu colección.",
              16,
              MainActivity.PAPER));
      rows.addView(
          a.primary(
              books.isEmpty() ? "Elegir mi primer documento" : "Mostrar toda la colección",
              () -> {
                if (books.isEmpty()) a.files.pick(Transfers.BOOKS, "*/*", true);
                else {
                  query = "";
                  folder = "";
                  format = "";
                  scope = "Todos";
                  show();
                }
              }));
    } else if (!query.isEmpty()
        || !folder.isEmpty()
        || !format.isEmpty()
        || !scope.equals("Todos")) {
      rows.addView(
          a.button(
              "Quitar filtros",
              () -> {
                query = "";
                folder = "";
                format = "";
                scope = "Todos";
                show();
              }));
    }
  }

  boolean favoriteFolder(String dir) {
    while (!dir.isEmpty()) {
      if (a.shelf.getBoolean("dirFav." + dir, false)) return true;
      int slash = dir.lastIndexOf('/');
      dir = slash < 0 ? "" : dir.substring(0, slash);
    }
    return false;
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

  void more() {
    a.menu(
        "Biblioteca",
        new String[] {
          "Organizar libros",
          "Importar y respaldar",
          "Vista y apariencia",
          "Ayuda",
          "Escenas y etiquetas"
        },
        n -> {
          if (n == 0) actions(new int[] {8, 9, 10, 12});
          if (n == 1) actions(new int[] {2, 4, 5, 6});
          if (n == 2) actions(new int[] {11, 13, 14});
          if (n == 3) a.tutorial();
          if (n == 4) a.reader.scenes(null);
        });
  }

  void workshops() {
    a.menu(
        "Herramientas",
        new String[] {"Rotular un documento", "Editar un PDF", "Conversor de imágenes"},
        n -> {
          if (n == 2) {
            a.files.converter();
            return;
          }
          List<String> books = new ArrayList<>();
          for (String id : ids())
            if (a.file(id).isFile() && (n == 0 || id.endsWith(".pdf"))) books.add(id);
          if (books.isEmpty()) {
            a.notice(
                n == 1
                    ? "Añade un PDF a tu biblioteca para editarlo."
                    : "Añade un documento a tu biblioteca para rotularlo.");
            return;
          }
          String[] titles = new String[books.size()];
          for (int i = 0; i < titles.length; i++) titles[i] = a.title(books.get(i));
          a.menu(
              "Elige un documento",
              titles,
              i -> {
                String id = books.get(i);
                a.reader.show(
                    id,
                    a.page(id),
                    () -> {
                      if (n == 0) a.reader.ht.open();
                      else a.reader.pe.menu();
                    });
              });
        });
  }

  void actions() {
    actions(new int[] {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14});
  }

  void actions(int[] selection) {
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
      "Apariencia",
      "Marcas de carpetas"
    };
    String[] choices = new String[selection.length];
    for (int n = 0; n < selection.length; n++) choices[n] = items[selection[n]];
    a.menu(
        "Mi colección",
        choices,
        selected -> {
          int i = selection[selected];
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
                    "Lista",
                    "Portadas grandes",
                    "Portadas medianas",
                    "Portadas pequeñas",
                    "Detalles"
                  },
                  n -> {
                    a.shelf
                        .edit()
                        .putInt("columns", n == 4 ? 0 : n)
                        .putBoolean("details", n == 4)
                        .apply();
                    populate();
                  });
              break;
            case 14:
              a.organize.markSettings();
              break;
            case 13:
              a.menu(
                  "Apariencia",
                  new String[] {"Astro Skull", "Prisma · Pink Floyd"},
                  n -> {
                    a.shelf.edit().putBoolean("prism", n == 1).apply();
                    a.recreate();
                  });
              break;
            case 12:
              history();
              break;
          }
        });
  }

  void history() {
    List<String> recent = new ArrayList<>();
    for (String id : ids()) if (a.shelf.contains("used." + id)) recent.add(id);
    Collections.sort(
        recent,
        (x, y) -> Long.compare(a.shelf.getLong("used." + y, 0), a.shelf.getLong("used." + x, 0)));
    String[] names = new String[recent.size()];
    boolean[] checked = new boolean[names.length];
    for (int n = 0; n < names.length; n++) names[n] = a.title(recent.get(n));
    AlertDialog dialog =
        new AppDialogs(a)
            .setTitle("Gestionar historial")
            .setMultiChoiceItems(names, checked, (d, n, b) -> checked[n] = b)
            .setNeutralButton("Seleccionar todo", null)
            .setPositiveButton(
                "Quitar",
                (d, w) -> {
                  List<String> selected = new ArrayList<>();
                  for (int n = 0; n < names.length; n++)
                    if (checked[n]) selected.add(recent.get(n));
                  if (selected.isEmpty()) return;
                  a.confirm(
                      "¿Quitar "
                          + selected.size()
                          + " lecturas del historial? Se conservan sus páginas.",
                      () -> {
                        SharedPreferences.Editor e = a.shelf.edit();
                        for (String id : selected) e.remove("used." + id);
                        e.apply();
                        populate();
                      });
                })
            .setNegativeButton("Cerrar", null)
            .show();
    dialog
        .getButton(AlertDialog.BUTTON_NEUTRAL)
        .setOnClickListener(
            v -> {
              Arrays.fill(checked, true);
              for (int n = 0; n < names.length; n++) dialog.getListView().setItemChecked(n, true);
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
            a.organize.deleteOriginals(Collections.singletonList(id));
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
    form.addView(a.label("Página de reanudación", 14, MainActivity.AMBER));
    EditText resume = new EditText(a);
    resume.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    resume.setText(Integer.toString(a.page(id) + 1));
    form.addView(resume);
    form.addView(a.label("Estado de lectura", 14, MainActivity.AMBER));
    Spinner status = new Spinner(a);
    status.setAdapter(
        new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, LibraryData.states));
    status.setSelection(Arrays.asList(LibraryData.states).indexOf(state(id)));
    form.addView(status);
    AlertDialog dialog =
        new AppDialogs(a)
            .setTitle("Ficha bibliográfica")
            .setView(scroll)
            .setPositiveButton("Guardar", null)
            .setNegativeButton("Cancelar", null)
            .create();
    dialog.setOnShowListener(
        shown ->
            dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                    v -> {
                      int page;
                      try {
                        page = Integer.parseInt(resume.getText().toString()) - 1;
                        if (page < 0) throw new NumberFormatException();
                      } catch (NumberFormatException ex) {
                        resume.setError("Página inválida");
                        return;
                      }
                      if (!validField(
                          inputs[1].getText().toString().trim(),
                          inputs[7].getText().toString().trim())) return;
                      SharedPreferences.Editor e = a.shelf.edit().putInt("page." + id, page);
                      String selectedState = LibraryData.states[status.getSelectedItemPosition()];
                      if (!selectedState.equals(state(id))) a.organize.state(e, id, selectedState);
                      for (int n = 0; n < fields.length; n++) {
                        String value = inputs[n].getText().toString().trim();
                        if (fields[n].equals("folder")) value = Organize.clean(value);
                        if (value.isEmpty()) e.remove(fields[n] + "." + id);
                        else e.putString(fields[n] + "." + id, value);
                      }
                      e.apply();
                      if (a.current == null) populate();
                      dialog.dismiss();
                    }));
    dialog.show();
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
