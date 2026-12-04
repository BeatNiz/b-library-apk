package com.beatniz.blibrary;

import android.app.*;
import android.graphics.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

final class WorkshopText {
  static final String[] KEYS = {"dialogue", "narrator", "shout"},
      NAMES = {"Diálogo", "Narrador", "Grito"},
      FIELDS = {"font", "size", "color", "align", "spacing", "outline", "outline_color"};
  final Workshop w;
  final MainActivity a;

  WorkshopText(Workshop work) {
    w = work;
    a = w.a;
  }

  static JSONObject defaults() throws JSONException {
    JSONObject styles = new JSONObject();
    for (int i = 0; i < 3; i++)
      styles.put(
          KEYS[i],
          new JSONObject()
              .put("font", i == 1 ? "Georgia" : i == 2 ? "Bangers" : "Comic Neue")
              .put("size", i == 1 ? 30 : i == 2 ? 48 : 36)
              .put("color", "#16151b")
              .put("align", i == 1 ? "left" : "center")
              .put("spacing", 100)
              .put("outline", i == 2 ? 1 : 0)
              .put("outline_color", "#ffffff"));
    return styles;
  }

  static void copy(JSONObject source, JSONObject target) throws JSONException {
    for (String key : FIELDS) target.put(key, source.get(key));
  }

  static void validate(JSONObject style) throws Exception {
    if (style.optString("font").trim().isEmpty()
        || style.getInt("size") < 1
        || style.getInt("size") > 512
        || style.getInt("spacing") < 60
        || style.getInt("spacing") > 200
        || style.getInt("outline") < 0
        || style.getInt("outline") > 12
        || !Arrays.asList("left", "center", "right").contains(style.getString("align"))
        || !style.getString("color").matches("#[0-9a-fA-F]{6}")
        || !style.getString("outline_color").matches("#[0-9a-fA-F]{6}"))
      throw new UiException("Formato de texto inválido.");
  }

  static void validateProject(JSONObject data) throws Exception {
    JSONObject styles = data.optInt("version") >= 2 ? data.getJSONObject("styles") : defaults();
    if (styles.length() != 3) throw new UiException("Formato de texto inválido.");
    for (String key : KEYS) {
      JSONObject definition = styles.getJSONObject(key);
      if (definition.length() != FIELDS.length) throw new UiException("Formato de texto inválido.");
      validate(definition);
    }
    if (data.optInt("version") >= 3
        && !Arrays.asList("ltr", "rtl").contains(data.getString("direction")))
      throw new UiException("Formato de texto inválido.");
    JSONObject all = data.getJSONObject("layers");
    for (Iterator<String> pages = all.keys(); pages.hasNext(); ) {
      JSONArray list = all.getJSONArray(pages.next());
      for (int i = 0; i < list.length(); i++) {
        JSONObject layer = list.getJSONObject(i);
        if (layer.has("style")) {
          if (!layer.getString("kind").equals("text"))
            throw new UiException("Formato de texto inválido.");
          copy(styles.getJSONObject(layer.getString("style")), layer);
        } else if (layer.has("align")) validate(layer);
        if (layer.has("auto_fit") && !(layer.get("auto_fit") instanceof Boolean)
            || layer.has("reviewed") && !(layer.get("reviewed") instanceof Boolean)
            || layer.has("script_rank")
                && (!(layer.get("script_rank") instanceof Integer)
                    || layer.getInt("script_rank") < 0))
          throw new UiException("Formato de texto inválido.");
      }
    }
  }

  void actions(JSONObject all, JSONArray list, int index) {
    a.menu(
        a.t("Rotular"),
        a.ts(new String[] {"Editar texto", "Redimensionar globo", "Quitar"}),
        n -> {
          if (n == 0) edit(all, list, index);
          if (n == 1) resize(all, list.optJSONObject(index));
          if (n == 2) {
            list.remove(index);
            w.store(all);
            w.preview();
          }
        });
  }

  void resize(JSONObject all, JSONObject layer) {
    w.r.toolHint(a.t("Arrastra el nuevo recuadro del globo"));
    w.r.view.previewMode = "Rotular";
    w.r.view.previewColor = a.accent();
    w.r.view.tool =
        (x, y, xx, yy, ink) -> {
          try {
            int[] size = w.size(w.r.index);
            if (Math.abs(xx - x) < .01 || Math.abs(yy - y) < .01) return;
            layer.put(
                "rect",
                new JSONArray()
                    .put(Math.min(x, xx) * size[0])
                    .put(Math.min(y, yy) * size[1])
                    .put(Math.abs(xx - x) * size[0])
                    .put(Math.abs(yy - y) * size[1]));
            w.store(all);
            w.r.view.tool = null;
            w.r.toolHint(null);
            w.preview();
          } catch (Exception e) {
            a.fail(e);
          }
        };
  }

  void edit(JSONObject all, JSONArray list, int index) {
    try {
      JSONObject layer = new JSONObject(list.getJSONObject(index).toString());
      form(
          layer,
          false,
          value -> {
            try {
              if (!value.optString("text").equals(list.getJSONObject(index).optString("text")))
                value.put("reviewed", false);
              list.put(index, value);
              w.store(all);
              w.preview();
            } catch (Exception e) {
              a.fail(e);
            }
          });
    } catch (Exception e) {
      a.fail(e);
    }
  }

  void styles() {
    a.menu(
        a.t("Estilos del proyecto"),
        a.ts(NAMES),
        n -> {
          try {
            JSONObject style = new JSONObject(w.styles().getJSONObject(KEYS[n]).toString());
            form(
                style,
                true,
                value -> {
                  try {
                    applyStyle(KEYS[n], value);
                    w.preview();
                  } catch (Exception e) {
                    a.fail(e);
                  }
                });
          } catch (Exception e) {
            a.fail(e);
          }
        });
  }

  void applyStyle(String name, JSONObject definition) throws Exception {
    validate(definition);
    JSONObject styles = w.styles(), all = w.layers();
    styles.put(name, definition);
    for (Iterator<String> pages = all.keys(); pages.hasNext(); ) {
      JSONArray layers = all.getJSONArray(pages.next());
      for (int i = 0; i < layers.length(); i++) {
        JSONObject layer = layers.getJSONObject(i);
        if (layer.optString("style").equals(name)) copy(definition, layer);
      }
    }
    w.store(all, w.meta().put("styles", styles));
  }

  interface Save {
    void apply(JSONObject data);
  }

  void form(JSONObject original, boolean styleOnly, Save save) throws Exception {
    JSONObject model = new JSONObject(original.toString());
    if (!model.has("align")) {
      model
          .put("align", "center")
          .put("spacing", 100)
          .put("outline", 0)
          .put("outline_color", "#ffffff");
    }
    LinearLayout body = new LinearLayout(a);
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(a.dp(16), 0, a.dp(16), 0);
    TextView overflow = a.label("", 14, a.accent());
    View preview =
        new View(a) {
          protected void onDraw(Canvas c) {
            c.drawColor(Color.WHITE);
            try {
              JSONArray rect = model.optJSONArray("rect");
              float ratio = rect == null ? 3 : (float) (rect.getDouble(2) / rect.getDouble(3));
              float width = getWidth(), height = width / Math.max(.1f, ratio);
              if (height > getHeight()) {
                height = getHeight();
                width = height * ratio;
              }
              float x = (getWidth() - width) / 2, y = (getHeight() - height) / 2;
              JSONObject sample =
                  new JSONObject(model.toString())
                      .put("kind", "text")
                      .put(
                          "text",
                          styleOnly
                              ? a.t("Vista previa de la traducción")
                              : model.optString("text"))
                      .put("rect", new JSONArray().put(0).put(0).put(width).put(height));
              float scaled = rect == null ? 1 : width / (float) rect.getDouble(2);
              sample
                  .put("size", Math.max(1, (int) (model.optInt("size", 36) * scaled)))
                  .put("outline", model.optInt("outline", 0) * scaled);
              c.save();
              c.translate(x, y);
              PageView.drawEdits(
                  c,
                  Math.max(1, (int) width),
                  Math.max(1, (int) height),
                  Workshop.display(
                      new JSONArray().put(sample),
                      new int[] {Math.max(1, (int) width), Math.max(1, (int) height)}));
              c.restore();
              TextPaint tp = new TextPaint(3);
              tp.setTypeface(WorkshopFonts.get(model.optString("font")));
              tp.setTextSize((float) sample.optDouble("size"));
              StaticLayout lines =
                  new StaticLayout(
                      sample.optString("text"),
                      tp,
                      Math.max(1, (int) width),
                      Layout.Alignment.ALIGN_NORMAL,
                      model.optInt("spacing", 100) / 100f,
                      0,
                      false);
              boolean clipped = !model.optBoolean("auto_fit", true) && lines.getHeight() > height;
              String message =
                  clipped
                      ? a.t(
                          "El texto desborda el globo. Amplía el área o activa el ajuste"
                              + " automático.")
                      : "";
              if (!message.contentEquals(overflow.getText()))
                overflow.post(() -> overflow.setText(message));
            } catch (Exception ignored) {
            }
          }
        };
    body.addView(preview, -1, a.dp(160));
    body.addView(overflow);
    EditText text = new EditText(a);
    text.setHint(a.t("Texto de la rotulación"));
    text.setMinLines(2);
    text.setFilters(new InputFilter[] {new InputFilter.LengthFilter(10000)});
    text.setText(model.optString("text"));
    if (!styleOnly) body.addView(text);
    List<String> fonts = new ArrayList<>(WorkshopFonts.faces.keySet());
    fonts.addAll(Arrays.asList("sans-serif", "serif", "monospace", "Georgia"));
    if (!fonts.contains(model.optString("font"))) fonts.add(model.optString("font"));
    Spinner font =
        spinner(
            body,
            a.t("Fuente"),
            fonts.toArray(new String[0]),
            fonts.indexOf(model.optString("font")));
    Map<String, EditText> inputs = new HashMap<>();
    String[] fields = {"size", "color", "spacing", "outline", "outline_color"},
        labels =
            {
              "Tamaño de letra",
              "Color hexadecimal",
              "Interlineado (60–200 %)",
              "Grosor del contorno (0–12)",
              "Color del contorno"
            };
    for (int i = 0; i < fields.length; i++) {
      body.addView(a.label(a.t(labels[i]), 14, MainActivity.PAPER));
      EditText edit = new EditText(a);
      edit.setSingleLine();
      edit.setText(model.optString(fields[i]));
      if (!fields[i].contains("color")) edit.setInputType(2);
      body.addView(edit);
      inputs.put(fields[i], edit);
    }
    Spinner align =
        spinner(
            body,
            a.t("Alineación"),
            a.ts(new String[] {"Izquierda", "Centro", "Derecha"}),
            Math.max(
                0, Arrays.asList("left", "center", "right").indexOf(model.optString("align"))));
    CheckBox fit = new CheckBox(a);
    fit.setText(a.t("Ajustar texto al globo"));
    fit.setChecked(model.optBoolean("auto_fit", true));
    if (!styleOnly) body.addView(fit);
    Spinner linked =
        spinner(
            body,
            a.t("Estilo"),
            a.ts(new String[] {"Personalizado", "Diálogo", "Narrador", "Grito"}),
            Arrays.asList(KEYS).indexOf(model.optString("style")) + 1);
    if (styleOnly) linked.setVisibility(View.GONE);
    Runnable update =
        () -> {
          try {
            model
                .put("text", text.getText().toString())
                .put("font", fonts.get(font.getSelectedItemPosition()))
                .put(
                    "align",
                    new String[] {"left", "center", "right"}[align.getSelectedItemPosition()])
                .put("auto_fit", fit.isChecked());
            for (String key : fields)
              model.put(
                  key,
                  key.contains("color")
                      ? inputs.get(key).getText().toString()
                      : Integer.parseInt(inputs.get(key).getText().toString()));
            validate(model);
            preview.invalidate();
          } catch (Exception ignored) {
          }
        };
    TextWatcher watch =
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int st, int count, int after) {}

          public void onTextChanged(CharSequence s, int st, int before, int count) {
            update.run();
          }

          public void afterTextChanged(Editable e) {}
        };
    text.addTextChangedListener(watch);
    for (EditText edit : inputs.values()) edit.addTextChangedListener(watch);
    AdapterView.OnItemSelectedListener listener =
        new AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(AdapterView<?> v) {}

          public void onItemSelected(AdapterView<?> v, View view, int n, long id) {
            update.run();
          }
        };
    font.setOnItemSelectedListener(listener);
    align.setOnItemSelectedListener(listener);
    fit.setOnCheckedChangeListener((v, b) -> update.run());
    linked.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          boolean first = true;

          public void onNothingSelected(AdapterView<?> v) {}

          public void onItemSelected(AdapterView<?> v, View view, int n, long id) {
            if (first) {
              first = false;
              return;
            }
            try {
              if (n == 0) {
                model.remove("style");
                return;
              }
              JSONObject definition = w.styles().getJSONObject(KEYS[n - 1]);
              copy(definition, model);
              model.put("style", KEYS[n - 1]);
              font.setSelection(fonts.indexOf(model.getString("font")));
              align.setSelection(
                  Arrays.asList("left", "center", "right").indexOf(model.getString("align")));
              for (String key : fields) inputs.get(key).setText(definition.get(key).toString());
              update.run();
            } catch (Exception e) {
              a.fail(e);
            }
          }
        });
    ScrollView scroll = new ScrollView(a);
    scroll.addView(body);
    AlertDialog dialog =
        new AppDialogs(a)
            .setTitle(a.t(styleOnly ? "Estilos del proyecto" : "Texto de la rotulación"))
            .setView(scroll)
            .setPositiveButton(a.t("Guardar"), null)
            .setNegativeButton(a.t("Cancelar"), null)
            .show();
    dialog
        .getButton(-1)
        .setOnClickListener(
            v -> {
              try {
                update.run();
                for (String key : fields)
                  model.put(
                      key,
                      key.contains("color")
                          ? inputs.get(key).getText().toString()
                          : Integer.parseInt(inputs.get(key).getText().toString()));
                validate(model);
                JSONObject result;
                if (styleOnly) {
                  result = new JSONObject();
                  copy(model, result);
                } else {
                  result = new JSONObject(model.toString());
                  if (linked.getSelectedItemPosition() > 0) {
                    String name = KEYS[linked.getSelectedItemPosition() - 1];
                    JSONObject definition = w.styles().getJSONObject(name);
                    boolean same = true;
                    for (String key : FIELDS)
                      if (!model.get(key).toString().equals(definition.get(key).toString()))
                        same = false;
                    if (same) result.put("style", name);
                    else result.remove("style");
                  } else result.remove("style");
                }
                save.apply(result);
                dialog.dismiss();
              } catch (Exception e) {
                a.fail(e);
              }
            });
  }

  Spinner spinner(LinearLayout body, String label, String[] values, int selected) {
    body.addView(a.label(label, 14, MainActivity.PAPER));
    Spinner spinner = new Spinner(a);
    spinner.setAdapter(
        new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, values));
    spinner.setSelection(Math.max(0, selected));
    body.addView(spinner);
    return spinner;
  }
}
