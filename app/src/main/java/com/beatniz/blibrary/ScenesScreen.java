package com.beatniz.blibrary;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

final class ScenesScreen {
  final MainActivity a;
  final String book;
  String query = "", tag = "";

  ScenesScreen(MainActivity a, String book) {
    this.a = a;
    this.book = book;
  }

  List<String> keys() {
    List<String> found = new ArrayList<>();
    for (String id : book == null ? a.collection.ids() : Collections.singletonList(book)) {
      for (String key : a.shelf.getAll().keySet())
        if (key.startsWith("mark." + id + "."))
          try {
            JSONObject m = new JSONObject(a.shelf.getString(key, "{}"));
            if (!CollectionScreen.matches(m.optString("name"), query)) continue;
            if (!tag.isEmpty() && !tags(m.optString("tags")).contains(CollectionScreen.fold(tag)))
              continue;
            found.add(key);
          } catch (JSONException ignored) {
          }
    }
    Collections.sort(found, Pages::naturalCompare);
    return found;
  }

  static Set<String> tags(String value) {
    Set<String> result = new TreeSet<>();
    for (String t : value.split(","))
      if (!t.trim().isEmpty()) result.add(CollectionScreen.fold(t.trim()));
    return result;
  }

  String name(String key) {
    String id = key.substring(5, key.lastIndexOf('.'));
    int page = Integer.parseInt(key.substring(key.lastIndexOf('.') + 1));
    try {
      JSONObject m = new JSONObject(a.shelf.getString(key, "{}"));
      return a.title(id)
          + a.t(" · Pág. ")
          + (page + 1)
          + "  "
          + m.optString("name")
          + "  "
          + m.optString("tags");
    } catch (JSONException ex) {
      return key;
    }
  }

  void show() {
    List<String> keys = keys();
    String[] names = new String[keys.size()];
    for (int i = 0; i < names.length; i++) names[i] = name(keys.get(i));
    BaseAdapter adapter =
        new BaseAdapter() {
          public int getCount() {
            return keys.size();
          }

          public Object getItem(int i) {
            return keys.get(i);
          }

          public long getItemId(int i) {
            return i;
          }

          public View getView(int n, View old, ViewGroup parent) {
            String key = keys.get(n), id = key.substring(5, key.lastIndexOf('.'));
            int page = Integer.parseInt(key.substring(key.lastIndexOf('.') + 1));
            LinearLayout row = new LinearLayout(a);
            row.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8));
            row.addView(
                new PageThumbnail(a, id, page), new LinearLayout.LayoutParams(a.dp(70), a.dp(90)));
            row.addView(
                a.label(names[n], 16, MainActivity.PAPER), new LinearLayout.LayoutParams(0, -2, 1));
            return row;
          }
        };
    new AppDialogs(a)
        .setTitle(a.t("Escenas") + (tag.isEmpty() ? "" : " · " + tag))
        .setAdapter(
            adapter,
            (d, n) -> {
              String key = keys.get(n), id = key.substring(5, key.lastIndexOf('.'));
              int page = Integer.parseInt(key.substring(key.lastIndexOf('.') + 1));
              a.menu(
                  names[n],
                  new String[] {a.t("Leer"), a.t("Editar o quitar")},
                  i -> {
                    if (i == 0) a.read(id, page);
                    else a.reader.mark(id, page);
                  });
            })
        .setNeutralButton(a.t("Filtrar y gestionar"), (d, w) -> options())
        .setNegativeButton(a.t("Cerrar"), null)
        .show();
  }

  void options() {
    a.menu(
        a.t("Escenas y etiquetas"),
        new String[] {
          a.t("Buscar por nombre"),
          a.t("Elegir etiqueta"),
          a.t("Quitar filtros"),
          a.t("Gestionar selección")
        },
        n -> {
          if (n == 0)
            a.ask(
                a.t("Nombre de escena"),
                query,
                s -> {
                  query = s;
                  show();
                });
          if (n == 1) {
            Set<String> tags = new TreeSet<>();
            for (String id : book == null ? a.collection.ids() : Collections.singletonList(book))
              for (String k : a.shelf.getAll().keySet())
                if (k.startsWith("mark." + id + "."))
                  try {
                    tags.addAll(tags(new JSONObject(a.shelf.getString(k, "{}")).optString("tags")));
                  } catch (JSONException ignored) {
                  }
            List<String> choices = new ArrayList<>();
            choices.add(a.t("Todas las etiquetas"));
            choices.addAll(tags);
            a.menu(
                a.t("Etiquetas"),
                choices.toArray(new String[0]),
                i -> {
                  tag = i == 0 ? "" : choices.get(i);
                  show();
                });
          }
          if (n == 2) {
            query = "";
            tag = "";
            show();
          }
          if (n == 3) manage();
        });
  }

  void manage() {
    List<String> keys = keys();
    String[] names = new String[keys.size()];
    boolean[] checked = new boolean[keys.size()];
    for (int i = 0; i < names.length; i++) names[i] = name(keys.get(i));
    AlertDialog dialog =
        new AppDialogs(a)
            .setTitle(a.t("Seleccionar escenas"))
            .setMultiChoiceItems(names, checked, (d, n, b) -> checked[n] = b)
            .setNeutralButton(a.t("Todas"), null)
            .setPositiveButton(
                a.t("Quitar"),
                (d, w) -> {
                  List<String> selected = new ArrayList<>();
                  for (int i = 0; i < keys.size(); i++) if (checked[i]) selected.add(keys.get(i));
                  if (selected.isEmpty()) return;
                  a.confirm(
                      a.t("¿Quitar %1$d escenas?", selected.size()),
                      () -> {
                        SharedPreferences.Editor e = a.shelf.edit();
                        for (String k : selected) e.remove(k);
                        e.apply();
                        show();
                      });
                })
            .setNegativeButton(a.t("Cancelar"), null)
            .show();
    dialog
        .getButton(AlertDialog.BUTTON_NEUTRAL)
        .setOnClickListener(
            v -> {
              Arrays.fill(checked, true);
              for (int i = 0; i < checked.length; i++) dialog.getListView().setItemChecked(i, true);
            });
  }
}
