package com.beatniz.blibrary;

import java.util.*;
import org.json.*;

final class WorkshopScript {
  final Workshop w;
  final MainActivity a;

  WorkshopScript(Workshop work) {
    w = work;
    a = w.a;
  }

  static List<Integer> order(JSONArray layers, String direction) {
    List<Integer> boxes = new ArrayList<>();
    for (int i = 0; i < layers.length(); i++)
      if (layers.optJSONObject(i).optString("kind").equals("text")) boxes.add(i);
    Collections.sort(
        boxes,
        (i, j) ->
            Double.compare(
                layers.optJSONObject(i).optJSONArray("rect").optDouble(1),
                layers.optJSONObject(j).optJSONArray("rect").optDouble(1)));
    List<Integer> result = new ArrayList<>(), row = new ArrayList<>();
    double top = 0, bottom = 0;
    for (int i : boxes) {
      JSONArray rect = layers.optJSONObject(i).optJSONArray("rect");
      double y = rect.optDouble(1), h = rect.optDouble(3);
      if (!row.isEmpty() && Math.min(bottom, y + h) - y < .45 * Math.min(bottom - top, h)) {
        finishRow(layers, direction, row, result);
        row.clear();
      }
      bottom = row.isEmpty() ? y + h : Math.min(bottom, y + h);
      top = y;
      row.add(i);
    }
    finishRow(layers, direction, row, result);
    Collections.sort(
        result,
        (i, j) ->
            Integer.compare(
                layers.optJSONObject(i).optInt("script_rank", Integer.MAX_VALUE),
                layers.optJSONObject(j).optInt("script_rank", Integer.MAX_VALUE)));
    return result;
  }

  static void finishRow(JSONArray list, String direction, List<Integer> row, List<Integer> result) {
    Collections.sort(
        row,
        (i, j) -> {
          JSONArray x = list.optJSONObject(i).optJSONArray("rect"),
              y = list.optJSONObject(j).optJSONArray("rect");
          int cmp =
              Double.compare(
                  x.optDouble(0) + x.optDouble(2) / 2, y.optDouble(0) + y.optDouble(2) / 2);
          return direction.equals("rtl") ? -cmp : cmp;
        });
    result.addAll(row);
  }

  void show() {
    try {
      JSONObject all = w.layers();
      JSONArray list = all.optJSONArray("" + w.r.index);
      if (list == null) list = new JSONArray();
      final JSONArray layers = list;
      List<Integer> order = order(layers, w.direction());
      String[] names = new String[order.size() + 2];
      names[0] = a.t("Sentido de lectura");
      names[1] = a.t("Restablecer orden automático");
      for (int i = 0; i < order.size(); i++) {
        JSONObject l = layers.getJSONObject(order.get(i));
        names[i + 2] =
            (i + 1) + ". " + (l.optBoolean("reviewed") ? "✓ " : "□ ") + l.optString("text");
      }
      a.menu(
          a.t("Guion de traducción"),
          names,
          n -> {
            try {
              if (n == 0) {
                a.menu(
                    a.t("Sentido de lectura"),
                    a.ts(new String[] {"Izquierda a derecha", "Derecha a izquierda"}),
                    dir -> {
                      try {
                        w.store(all, w.meta().put("direction", dir == 0 ? "ltr" : "rtl"));
                        show();
                      } catch (Exception e) {
                        a.fail(e);
                      }
                    });
                return;
              }
              if (n == 1) {
                for (int i : order) layers.getJSONObject(i).remove("script_rank");
                w.store(all);
                show();
                return;
              }
              int index = order.get(n - 2);
              JSONObject layer = layers.getJSONObject(index);
              a.menu(
                  names[n],
                  a.ts(
                      new String[] {
                        "Editar texto",
                        "Revisado / pendiente",
                        "Subir",
                        "Bajar",
                        "Redimensionar globo"
                      }),
                  action -> {
                    try {
                      if (action == 0) {
                        new WorkshopText(w).edit(all, layers, index);
                        return;
                      }
                      if (action == 1) layer.put("reviewed", !layer.optBoolean("reviewed"));
                      if (action == 4) {
                        new WorkshopText(w).resize(all, layer);
                        return;
                      }
                      if (action == 2 || action == 3) {
                        int dest = n - 2 + (action == 2 ? -1 : 1);
                        if (dest >= 0 && dest < order.size()) Collections.swap(order, n - 2, dest);
                        for (int i = 0; i < order.size(); i++)
                          layers.getJSONObject(order.get(i)).put("script_rank", i);
                      }
                      w.store(all);
                      w.preview();
                      show();
                    } catch (Exception e) {
                      a.fail(e);
                    }
                  });
            } catch (Exception e) {
              a.fail(e);
            }
          });
    } catch (Exception e) {
      a.fail(e);
    }
  }
}
