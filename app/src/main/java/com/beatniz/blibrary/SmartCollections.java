package com.beatniz.blibrary;

import android.app.AlertDialog;
import android.widget.*;
import java.util.*;
import org.json.*;

final class SmartCollections {
  final MainActivity a;
  JSONObject criteria = new JSONObject();

  SmartCollections(MainActivity a) {
    this.a = a;
  }

  JSONObject saved() {
    try {
      return new JSONObject(a.shelf.getString("smartCollections", "{}"));
    } catch (JSONException e) {
      return new JSONObject();
    }
  }

  boolean matches(String id) {
    for (String field : new String[] {"type", "series", "authors", "publisher"}) {
      String wanted = criteria.optString(field);
      if (!wanted.isEmpty() && !CollectionScreen.matches(a.get(field, id), wanted)) return false;
    }
    return !criteria.optBoolean("favorite") || a.shelf.getBoolean("fav." + id, false);
  }

  JSONObject current() throws JSONException {
    return new JSONObject(criteria.toString())
        .put("query", a.collection.query)
        .put("format", a.collection.format)
        .put("state", a.collection.scope);
  }

  void apply(JSONObject rules) {
    criteria = rules;
    a.collection.query = rules.optString("query");
    a.collection.format = rules.optString("format");
    a.collection.scope = rules.optString("state", "Todos");
    a.collection.folder = "";
    a.collection.show();
  }

  void menu() {
    JSONObject saved = saved();
    List<String> names = new ArrayList<>();
    for (Iterator<String> it = saved.keys(); it.hasNext(); ) names.add(it.next());
    Collections.sort(names, Pages::naturalCompare);
    names.add(0, a.t("Nueva colección inteligente"));
    a.menu(
        a.t("Colecciones inteligentes"),
        names.toArray(new String[0]),
        n -> {
          if (n == 0) {
            try {
              edit("", current(), true);
            } catch (Exception e) {
              a.fail(e);
            }
            return;
          }
          String name = names.get(n);
          JSONObject rules = saved.optJSONObject(name);
          a.menu(
              name,
              new String[] {a.t("Aplicar"), a.t("Editar o quitar"), a.t("Quitar")},
              action -> {
                if (action == 0) apply(rules);
                if (action == 1) edit(name, rules, true);
                if (action == 2)
                  a.confirm(
                      a.t("Quitar") + ": " + name,
                      () -> {
                        saved.remove(name);
                        a.shelf.edit().putString("smartCollections", saved.toString()).apply();
                        menu();
                      });
              });
        });
  }

  void edit(String name, JSONObject rules, boolean save) {
    LinearLayout form = new LinearLayout(a);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setPadding(a.dp(16), 0, a.dp(16), 0);
    String[] keys =
        save
            ? new String[] {"name", "query", "type", "series", "authors", "publisher"}
            : new String[] {"type", "series", "authors", "publisher"};
    Map<String, EditText> inputs = new LinkedHashMap<>();
    Map<String, String> labels = new HashMap<>();
    labels.put("name", a.t("Nombre"));
    labels.put("query", a.t("Buscar"));
    labels.put("type", a.t("Tipo de obra"));
    labels.put("series", a.t("Serie"));
    labels.put("authors", a.t("Autoría / guion"));
    labels.put("publisher", a.t("Editorial"));
    String[] types = {"", "Cómic", "Manga", "Libro", "Otro"};
    String[] typeLabels = a.ts(types);
    typeLabels[0] = a.t("Todos");
    Spinner type = new Spinner(a);
    type.setAdapter(
        new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, typeLabels));
    type.setSelection(Math.max(0, Arrays.asList(types).indexOf(rules.optString("type"))));
    for (String key : keys) {
      form.addView(a.label(labels.get(key), 14, MainActivity.PAPER));
      if (key.equals("type")) {
        form.addView(type);
        continue;
      }
      EditText input = new EditText(a);
      input.setSingleLine();
      input.setText(key.equals("name") ? name : rules.optString(key));
      form.addView(input);
      inputs.put(key, input);
    }
    String[] formats = new String[BookFormats.ALL.length + 1];
    formats[0] = a.t("Todos");
    System.arraycopy(BookFormats.ALL, 0, formats, 1, BookFormats.ALL.length);
    Spinner format =
        spinner(
            form,
            a.t("Formato"),
            formats,
            Math.max(0, Arrays.asList(formats).indexOf(rules.optString("format"))));
    String[] states = {"Todos", "Sin empezar", "En lectura", "Terminado"};
    Spinner state =
        spinner(
            form,
            a.t("Estado de lectura"),
            a.ts(states),
            Math.max(0, Arrays.asList(states).indexOf(rules.optString("state", "Todos"))));
    CheckBox favorite = new CheckBox(a);
    favorite.setText(a.t("Favoritos"));
    favorite.setChecked(rules.optBoolean("favorite"));
    form.addView(favorite);
    ScrollView scroll = new ScrollView(a);
    scroll.addView(form);
    AlertDialog dialog =
        new AppDialogs(a)
            .setTitle(save ? a.t("Colecciones inteligentes") : a.t("Filtrar colección"))
            .setView(scroll)
            .setPositiveButton(a.t("Guardar"), null)
            .setNegativeButton(a.t("Cancelar"), null)
            .create();
    dialog.setOnShowListener(
        d ->
            dialog
                .getButton(-1)
                .setOnClickListener(
                    v -> {
                      try {
                        JSONObject result = new JSONObject(rules.toString());
                        for (String key : keys)
                          if (!key.equals("name"))
                            result.put(
                                key,
                                key.equals("type")
                                    ? types[type.getSelectedItemPosition()]
                                    : inputs.get(key).getText().toString().trim());
                        result
                            .put(
                                "format",
                                format.getSelectedItemPosition() == 0
                                    ? ""
                                    : formats[format.getSelectedItemPosition()])
                            .put("state", states[state.getSelectedItemPosition()])
                            .put("favorite", favorite.isChecked());
                        if (!a.collection.validField(result.optString("type"), "")) return;
                        if (save) {
                          String title = inputs.get("name").getText().toString().trim();
                          if (title.isEmpty() || title.length() > 120) {
                            inputs.get("name").setError(a.t("Nombre"));
                            return;
                          }
                          JSONObject values = saved();
                          for (Iterator<String> it = values.keys(); it.hasNext(); ) {
                            String other = it.next();
                            if (!other.equals(name) && other.equalsIgnoreCase(title)) {
                              inputs
                                  .get("name")
                                  .setError(a.t("Ya existe una colección con ese nombre."));
                              return;
                            }
                          }
                          values.remove(name);
                          values.put(title, result);
                          a.shelf.edit().putString("smartCollections", values.toString()).apply();
                        }
                        dialog.dismiss();
                        apply(result);
                      } catch (Exception error) {
                        a.fail(error);
                      }
                    }));
    dialog.show();
  }

  Spinner spinner(LinearLayout form, String label, String[] values, int current) {
    form.addView(a.label(label, 14, MainActivity.PAPER));
    Spinner spinner = new Spinner(a);
    spinner.setAdapter(
        new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, values));
    spinner.setSelection(current);
    form.addView(spinner);
    return spinner;
  }
}
