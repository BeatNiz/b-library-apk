package com.beatniz.blibrary;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

final class Reader {
  final MainActivity a;
  final Workshop ht;
  final PdfTools pe;
  boolean full;
  String id;
  int index, count, step;
  PageView view;
  int[] editingDimensions;
  View toolHint;

  Reader(MainActivity a) {
    this.a = a;
    ht = new Workshop(this);
    pe = new PdfTools(this);
  }

  boolean flag(String key) {
    return a.shelf.getBoolean(key + "." + id, false);
  }

  void toggle(String key) {
    a.shelf.edit().putBoolean(key + "." + id, !flag(key)).apply();
    show(id, index);
  }

  void show(String key, int requested) {
    show(key, requested, null);
  }

  void show(String key, int requested, Runnable onReady) {
    a.dismissNotice();
    float previousZoom = key.equals(id) && view != null ? view.zoom : 1;
    editingDimensions = null;
    id = key;
    a.current = key;
    int ticket = ++a.generation;
    boolean spread = flag("spread"), rtl = flag("rtl");
    a.root.removeAllViews();
    a.getWindow().getDecorView().setSystemUiVisibility(full ? 5894 : 0);
    if (!full) {
      LinearLayout top = new LinearLayout(a);
      a.root.addView(top);
      a.equal(top, a.button(a.t("‹ Biblioteca"), a::library));
      a.equal(top, a.button(a.t("Opciones"), this::options));
    }
    PageView image = new PageView(a);
    view = image;
    image.widthFit = flag("width");
    image.zoom = previousZoom;
    image.setOnLongClickListener(
        v -> {
          options();
          return true;
        });
    a.root.addView(image, new LinearLayout.LayoutParams(-1, 0, 1));
    TextView status = a.label(a.t("Abriendo…"), 15, MainActivity.AMBER);
    status.setMaxLines(2);
    status.setEllipsize(android.text.TextUtils.TruncateAt.END);
    status.setMinHeight(a.dp(48));
    status.setGravity(Gravity.CENTER_VERTICAL);
    status.setContentDescription(a.t("Página actual. Toca para ir a otra página."));
    a.root.addView(status);
    if (full)
      status.setOnClickListener(
          v -> {
            full = false;
            show(id, index);
          });
    MainActivity.worker.execute(
        () -> {
          if (ticket != a.generation || a.isDestroyed()) return;
          try (Pages pages = new Pages(pe.source(key), key.endsWith(".pdf"))) {
            int total = pages.size(), first = Math.max(0, Math.min(total - 1, requested));
            if (spread && first > 0 && first % 2 == 0) first--;
            int start = first;
            boolean pair = spread && first > 0 && first + 1 < total;
            Bitmap b = pages.read(first);
            if (pair) {
              Bitmap other = pages.read(first + 1);
              int h = Math.min(1500, Math.max(b.getHeight(), other.getHeight()));
              int w1 =
                  Math.max(1, Math.min(2400, (int) ((double) b.getWidth() * h / b.getHeight())));
              int w2 =
                  Math.max(
                      1, Math.min(2400, (int) ((double) other.getWidth() * h / other.getHeight())));
              Bitmap both = Bitmap.createBitmap(w1 + w2, h, Bitmap.Config.ARGB_8888);
              Canvas c = new Canvas(both);
              Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
              int x = rtl ? w2 : 0, xx = rtl ? 0 : w1;
              c.drawBitmap(b, null, new Rect(x, 0, x + w1, h), p);
              c.drawBitmap(other, null, new Rect(xx, 0, xx + w2, h), p);
              b.recycle();
              other.recycle();
              b = both;
            }
            int[] dimensions = pages.editingSize(first);
            Bitmap ready = b;
            a.runOnUiThread(
                () -> {
                  if (ticket != a.generation || a.isDestroyed()) {
                    ready.recycle();
                    return;
                  }
                  editingDimensions = dimensions;
                  index = start;
                  count = total;
                  step = pair ? 2 : 1;
                  image.page = ready;
                  if (!spread && pe.active == null && a.shelf.contains("layers." + key))
                    ht.preview();
                  image.invalidate();
                  image.setContentDescription(a.t("Página %1$d", start + 1));
                  status.setText(
                      a.title(key)
                          + "  ·  "
                          + (start + 1)
                          + (pair ? "–" + (start + 2) : "")
                          + " / "
                          + total
                          + (full ? a.t("  ·  Salir") : ""));
                  if (full) status.setVisibility(View.GONE);
                  if (!full) status.setOnClickListener(v -> jump());
                  SharedPreferences.Editor e =
                      a.shelf
                          .edit()
                          .putString("last", key)
                          .putLong("used." + key, System.currentTimeMillis())
                          .putInt("page." + key, start);
                  if (start + step >= total && !a.collection.state(key).equals("Terminado"))
                    a.organize.state(e, key, "Terminado");
                  else if (!a.collection.state(key).equals("Terminado"))
                    e.putString("state." + key, "En lectura");
                  e.apply();
                  pe.matches(image, key, start);
                  if (!full && a.getResources().getConfiguration().screenHeightDp >= 500) {
                    HorizontalScrollView shortcuts = new HorizontalScrollView(a);
                    shortcuts.setHorizontalScrollBarEnabled(false);
                    LinearLayout quick = new LinearLayout(a);
                    quick.addView(a.button(a.t("Miniaturas"), this::thumbs));
                    quick.addView(a.button(a.t("Zoom"), this::zoomMenu));
                    quick.addView(
                        a.button(
                            a.t("Marcar"),
                            () -> {
                              if (step == 2)
                                a.menu(
                                    a.t("Marcar página"),
                                    new String[] {"" + (index + 1), "" + (index + 2)},
                                    n -> mark(id, index + n));
                              else mark(id, index);
                            }));
                    quick.addView(a.button(a.t("Herramientas"), this::tools));
                    shortcuts.addView(quick);
                    a.root.addView(shortcuts);
                  }
                  image.forward = () -> move(!rtl);
                  image.back = () -> move(rtl);
                  LinearLayout nav = new LinearLayout(a);
                  a.root.addView(nav);
                  if (full) nav.setVisibility(View.GONE);
                  image.tap =
                      () -> {
                        if (full) {
                          full = false;
                          show(key, index);
                        }
                      };
                  Button prev = a.button(a.t("Anterior"), () -> move(false)),
                      next =
                          a.button(
                              start + step == total && a.collection.next(key) != null
                                  ? a.t("Siguiente tomo")
                                  : a.t("Siguiente"),
                              () -> move(true));
                  prev.setEnabled(start > 0);
                  next.setEnabled(start + step < total || a.collection.next(key) != null);
                  a.equal(nav, rtl ? next : prev);
                  a.equal(nav, a.button(a.t("Escenas"), () -> scenes(key)));
                  a.equal(nav, rtl ? prev : next);
                  if (onReady != null) onReady.run();
                });
          } catch (Exception ex) {
            a.runOnUiThread(
                () -> {
                  if (ticket == a.generation && !a.isDestroyed())
                    status.setText(a.t("No se pudo abrir: %1$s", a.error(ex)));
                });
          }
        });
  }

  void move(boolean next) {
    if (next && index + step >= count) {
      String book = a.collection.next(id);
      if (book != null) a.read(book, a.page(book));
      return;
    }
    show(id, next ? index + step : Math.max(0, index - (flag("spread") && index > 1 ? 2 : 1)));
  }

  void jump() {
    a.ask(
        a.t("Ir a página (1–%1$d)", count),
        "" + (index + 1),
        s -> {
          try {
            int n = Integer.parseInt(s);
            if (n < 1 || n > count) throw new NumberFormatException();
            show(id, n - 1);
          } catch (NumberFormatException e) {
            a.notice(a.t("Número de página fuera de rango."));
          }
        });
  }

  void toolHint(String label) {
    if (toolHint != null) a.root.removeView(toolHint);
    toolHint = null;
    if (label == null) {
      a.dismissNotice();
      return;
    }
    LinearLayout bar = new LinearLayout(a);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.addView(a.label(label, 14, MainActivity.AMBER), new LinearLayout.LayoutParams(0, -2, 1));
    bar.addView(
        a.button(
            a.t("Listo"),
            () -> {
              view.tool = null;
              view.stroke = null;
              view.invalidate();
              toolHint(null);
            }));
    a.root.addView(bar, full ? 0 : 1);
    toolHint = bar;
  }

  void tools() {
    List<String> choices =
        new ArrayList<>(
            Arrays.asList(
                a.t("Rotular"),
                a.t("Deshacer rotulación"),
                a.t("Rehacer rotulación"),
                a.t("Desactivar herramienta")));
    if (id.endsWith(".pdf")) choices.add(a.t("Editor PDF"));
    a.menu(
        a.t("Herramientas del documento"),
        choices.toArray(new String[0]),
        n -> {
          if (n == 0) {
            pe.active = null;
            show(id, index, ht::open);
          }
          if (n == 1 || n == 2) {
            if (ht.history(n == 2)) ht.preview();
            else a.notice(a.t("No hay cambios disponibles."));
          }
          if (n == 3) {
            view.tool = null;
            view.stroke = null;
            toolHint(null);
            view.invalidate();
            a.notice(a.t("Puedes deslizar para leer."));
          }
          if (n == 4) pe.menu();
        });
  }

  void options() {
    if (view.page == null) {
      a.notice(a.t("Espera a que se abra la página."));
      return;
    }
    List<String> options =
        new ArrayList<>(
            Arrays.asList(
                a.t("Ir a página"),
                a.t("Miniaturas"),
                a.t("Marcar escena"),
                a.t("Escenas y etiquetas"),
                a.t("Manga ") + (flag("rtl") ? "✓" : ""),
                a.t("Doble página ") + (flag("spread") ? "✓" : ""),
                a.t("Ajustar al ancho ") + (flag("width") ? "✓" : ""),
                a.t("Pantalla completa"),
                a.t("Taller de rotulación"),
                a.t("Ficha bibliográfica")));
    if (id.endsWith(".pdf")) options.add(a.t("Editor PDF"));
    options.add(a.t("Zoom y ajuste"));
    options.add(a.t("Desactivar herramienta"));
    options.add(a.t("Tutorial del lector"));
    a.menu(
        a.title(id),
        options.toArray(new String[0]),
        i -> {
          if (i == options.size() - 3) {
            zoomMenu();
            return;
          }
          if (i == options.size() - 2) {
            view.tool = null;
            view.stroke = null;
            toolHint(null);
            return;
          }
          if (i == options.size() - 1) {
            a.tutorial();
            return;
          }
          switch (i) {
            case 0:
              jump();
              break;
            case 1:
              thumbs();
              break;
            case 2:
              if (step == 2)
                a.menu(
                    a.t("Marcar página"),
                    new String[] {"" + (index + 1), "" + (index + 2)},
                    n -> mark(id, index + n));
              else mark(id, index);
              break;
            case 3:
              scenes(id);
              break;
            case 4:
              toggle("rtl");
              break;
            case 5:
              toggle("spread");
              break;
            case 6:
              toggle("width");
              break;
            case 7:
              full = true;
              show(id, index);
              break;
            case 8:
              if (pe.active != null) {
                pe.active = null;
                show(id, index);
                a.notice(a.t("Abre el taller sobre el original."));
              } else ht.open();
              break;
            case 9:
              a.collection.record(id);
              break;
            case 10:
              pe.menu();
              break;
          }
        });
  }

  void zoomMenu() {
    a.menu(
        a.t("Zoom · %1$d%%", Math.round(view.zoom * 100)),
        new String[] {
          a.t("Ampliar"),
          a.t("Reducir"),
          a.t("Porcentaje…"),
          a.t("Página completa"),
          a.t("Ajustar al ancho")
        },
        n -> {
          if (n == 0) view.setZoom(view.zoom * 1.4f);
          if (n == 1) view.setZoom(view.zoom / 1.4f);
          if (n == 2)
            a.ask(
                a.t("Zoom (25–1200 %)"),
                "" + Math.round(view.zoom * 100),
                value -> {
                  try {
                    float percent = Float.parseFloat(value.replace(',', '.'));
                    if ((Float.isNaN(percent) || Float.isInfinite(percent))
                        || percent < 25
                        || percent > 1200) throw new NumberFormatException();
                    view.setZoom(percent / 100);
                  } catch (NumberFormatException ex) {
                    a.notice(a.t("Introduce un porcentaje entre 25 y 1200."));
                  }
                });
          if (n >= 3) {
            view.widthFit = n == 4;
            a.shelf.edit().putBoolean("width." + id, n == 4).apply();
            view.setZoom(1);
          }
        });
  }

  void thumbs() {
    GridView grid = new GridView(a);
    grid.setNumColumns(3);
    final String book = id;
    final int total = count;
    android.util.LruCache<Integer, Bitmap> cache = new android.util.LruCache<Integer, Bitmap>(32);
    grid.setAdapter(
        new BaseAdapter() {
          public int getCount() {
            return total;
          }

          public Object getItem(int i) {
            return i;
          }

          public long getItemId(int i) {
            return i;
          }

          public View getView(int n, View recycled, android.view.ViewGroup group) {
            LinearLayout cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.VERTICAL);
            ImageView icon = new ImageView(a);
            cell.addView(icon, -1, a.dp(95));
            cell.addView(a.label("" + (n + 1), 14, MainActivity.PAPER));
            Bitmap hit = cache.get(n);
            if (hit != null) icon.setImageBitmap(hit);
            else
              icon.post(
                  () -> {
                    if (!icon.isAttachedToWindow()) return;
                    MainActivity.worker.execute(
                        () -> {
                          if (!icon.isAttachedToWindow()) return;
                          try (Pages pages = new Pages(pe.source(book), book.endsWith(".pdf"))) {
                            Bitmap img = pages.read(n);
                            int h = 160,
                                w =
                                    Math.max(
                                        1, Math.min(250, img.getWidth() * h / img.getHeight()));
                            Bitmap thumb = Bitmap.createScaledBitmap(img, w, h, true);
                            if (img != thumb) img.recycle();
                            cache.put(n, thumb);
                            a.runOnUiThread(() -> icon.setImageBitmap(thumb));
                          } catch (Exception ignored) {
                          }
                        });
                  });
            return cell;
          }
        });
    AlertDialog dlg =
        new AppDialogs(a)
            .setTitle(a.t("Miniaturas"))
            .setView(grid)
            .setNegativeButton(a.t("Cerrar"), null)
            .show();
    grid.setSelection(index);
    grid.setOnItemClickListener(
        (p, v, n, l) -> {
          dlg.dismiss();
          show(book, n);
        });
  }

  void mark(String book, int pg) {
    String k = "mark." + book + "." + pg;
    JSONObject old;
    try {
      old = new JSONObject(a.shelf.getString(k, "{}"));
    } catch (Exception e) {
      old = new JSONObject();
    }
    LinearLayout form = new LinearLayout(a);
    form.setOrientation(LinearLayout.VERTICAL);
    EditText name = new EditText(a), tags = new EditText(a);
    name.setHint(a.t("Nombre de escena"));
    name.setText(old.optString("name"));
    tags.setHint(a.t("Etiquetas separadas por coma"));
    tags.setText(old.optString("tags"));
    form.addView(name);
    form.addView(tags);
    new AppDialogs(a)
        .setTitle(a.t("Escena · Página %1$d", pg + 1))
        .setView(form)
        .setPositiveButton(
            a.t("Guardar"),
            (d, w) -> {
              try {
                a.shelf
                    .edit()
                    .putString(
                        k,
                        new JSONObject()
                            .put("name", name.getText().toString())
                            .put("tags", tags.getText().toString())
                            .toString())
                    .apply();
              } catch (JSONException e) {
                a.fail(e);
              }
            })
        .setNeutralButton(a.t("Quitar"), (d, w) -> a.shelf.edit().remove(k).apply())
        .setNegativeButton(a.t("Cancelar"), null)
        .show();
  }

  void scenes(String book) {
    new ScenesScreen(a, book).show();
  }

  void project(Uri uri) {
    ht.load(uri);
  }
}
