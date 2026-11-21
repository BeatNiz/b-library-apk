package com.beatniz.blibrary;

import android.app.AlertDialog;
import android.view.Gravity;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;

/** The same chosen columns apply to the collection and favorites. */
final class DetailsView {
  static final String[] EXTRA = {
    "Formato", "Estado", "Página", "Fecha de finalización", "Ubicación"
  };
  final MainActivity a;
  final LinearLayout table;
  final boolean[] chosen;

  DetailsView(MainActivity a, LinearLayout parent) {
    this.a = a;
    chosen = selection(a);
    parent.addView(a.button(a.t("Columnas…"), () -> columns(a)));
    HorizontalScrollView scroll = new HorizontalScrollView(a);
    table = new LinearLayout(a);
    table.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(table);
    parent.addView(scroll);
    LinearLayout header = new LinearLayout(a);
    String[] labels = labels();
    for (int n = 0; n < labels.length; n++) if (chosen[n]) cell(header, a.t(labels[n]), true);
    table.addView(header);
  }

  static String[] labels() {
    String[] labels =
        Arrays.copyOf(CollectionScreen.labels, CollectionScreen.labels.length + EXTRA.length);
    System.arraycopy(EXTRA, 0, labels, CollectionScreen.labels.length, EXTRA.length);
    return labels;
  }

  static boolean[] selection(MainActivity a) {
    String value = a.shelf.getString("detailColumns", "");
    boolean[] chosen = new boolean[labels().length];
    for (int n = 0; n < chosen.length; n++)
      chosen[n] = value.isEmpty() || value.contains("," + n + ",");
    return chosen;
  }

  static void columns(MainActivity a) {
    boolean[] chosen = selection(a);
    AlertDialog dialog =
        new AppDialogs(a)
            .setTitle(a.t("Columnas visibles"))
            .setMultiChoiceItems(a.ts(labels()), chosen, (d, n, on) -> chosen[n] = on)
            .setNeutralButton(a.t("Mostrar todo"), null)
            .setPositiveButton(
                a.t("Aplicar"),
                (d, w) -> {
                  StringBuilder value = new StringBuilder();
                  boolean any = false;
                  for (int n = 0; n < chosen.length; n++)
                    if (chosen[n]) {
                      value.append(",").append(n).append(",");
                      any = true;
                    }
                  if (!any) value.append(",0,");
                  a.shelf.edit().putString("detailColumns", value.toString()).apply();
                  a.collection.populate();
                })
            .setNegativeButton(a.t("Cancelar"), null)
            .show();
    dialog
        .getButton(AlertDialog.BUTTON_NEUTRAL)
        .setOnClickListener(
            v -> {
              Arrays.fill(chosen, true);
              for (int n = 0; n < chosen.length; n++) dialog.getListView().setItemChecked(n, true);
            });
  }

  static String value(MainActivity a, String id, int n) {
    if (n == 0) return a.title(id);
    if (n == 1) return a.collection.workTypeLabel(a.get("type", id));
    if (n < CollectionScreen.fields.length) return a.get(CollectionScreen.fields[n], id);
    switch (n - CollectionScreen.fields.length) {
      case 0:
        return id.substring(id.lastIndexOf('.') + 1).toUpperCase(Locale.ROOT);
      case 1:
        return a.t(a.collection.state(id));
      case 2:
        return Integer.toString(a.page(id) + 1);
      case 3:
        return completion(a, a.shelf.getLong("completed." + id, 0));
      default:
        return a.get("uri", id);
    }
  }

  static String completion(MainActivity a, long epoch) {
    return epoch == 0
        ? a.t("Sin registrar")
        : DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, I18n.locale(a))
            .format(new Date(epoch * 1000));
  }

  void cell(LinearLayout row, String text, boolean header) {
    TextView view =
        a.label(text, header ? 14 : 15, header ? MainActivity.AMBER : MainActivity.PAPER);
    view.setPadding(a.dp(8), a.dp(10), a.dp(8), a.dp(10));
    row.addView(view, new LinearLayout.LayoutParams(a.dp(170), -2));
  }

  void add(String id) {
    LinearLayout row = new LinearLayout(a);
    row.setGravity(Gravity.CENTER_VERTICAL);
    for (int n = 0; n < chosen.length; n++) if (chosen[n]) cell(row, value(a, id, n), false);
    row.setBackgroundColor(a.prism() ? 0xff101010 : 0xff191f28);
    row.setContentDescription(a.t("Ficha de %1$s", a.title(id)));
    row.setOnClickListener(v -> a.read(id, a.page(id)));
    row.setOnLongClickListener(
        v -> {
          a.collection.manage(id);
          return true;
        });
    table.addView(row);
  }
}
