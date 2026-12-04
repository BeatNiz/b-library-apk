package com.beatniz.blibrary;

import android.app.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import com.tom_roush.pdfbox.cos.*;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import java.util.*;

final class PdfOrganiser {
  final PdfTools p;
  final Reader r;
  final MainActivity a;

  PdfOrganiser(PdfTools pdf) {
    p = pdf;
    r = p.r;
    a = p.a;
  }

  void select() {
    String[] labels = new String[r.count];
    boolean[] checks = new boolean[r.count];
    checks[r.index] = true;
    for (int i = 0; i < labels.length; i++) labels[i] = a.t("Pág. %1$d", i + 1);
    AlertDialog d =
        new AppDialogs(a)
            .setTitle(a.t("Organizar páginas"))
            .setMultiChoiceItems(labels, checks, (v, n, b) -> checks[n] = b)
            .setPositiveButton(
                a.t("Continuar"),
                (v, n) -> {
                  int[] pages = new int[r.count];
                  int count = 0;
                  for (int i = 0; i < checks.length; i++) if (checks[i]) pages[count++] = i;
                  if (count > 0) actions(Arrays.copyOf(pages, count));
                })
            .setNeutralButton(a.t("Todas"), null)
            .setNegativeButton(a.t("Cancelar"), null)
            .show();
    d.getButton(-3)
        .setOnClickListener(
            v -> {
              Arrays.fill(checks, true);
              for (int i = 0; i < checks.length; i++) d.getListView().setItemChecked(i, true);
            });
  }

  void actions(int[] pages) {
    a.menu(
        a.t("Organizar páginas"),
        a.ts(new String[] {"Girar 90°", "Mover página", "Eliminar página", "Exportar páginas PDF"}),
        n -> {
          if (n == 0)
            p.edit(
                doc -> {
                  for (int i : pages) {
                    PDPage page = doc.getPage(i);
                    page.setRotation((page.getRotation() + 90) % 360);
                  }
                },
                pages[0]);
          if (n == 1)
            a.ask(
                a.t("Mover a página"),
                "1",
                v -> {
                  try {
                    int dest = Integer.parseInt(v) - 1;
                    if (dest < 0 || dest > r.count - pages.length) throw new Exception();
                    p.edit(doc -> move(doc, pages, dest), dest);
                  } catch (Exception e) {
                    a.notice(a.t("Página fuera de rango."));
                  }
                });
          if (n == 2) {
            if (pages.length == r.count) {
              a.notice(a.t("El documento debe conservar una página."));
              return;
            }
            a.confirm(
                a.t("¿Retirar las páginas seleccionadas del borrador?"),
                () ->
                    p.edit(
                        doc -> {
                          for (int i = pages.length - 1; i >= 0; i--) doc.removePage(pages[i]);
                        },
                        Math.min(pages[0], r.count - pages.length - 1)));
          }
          if (n == 3) {
            String id = r.id;
            a.files.export(
                a.t("Edición.pdf"),
                "application/pdf",
                out -> PdfPages.export(p.source(id), out, pages));
          }
        });
  }

  static void move(PDDocument doc, int[] selected, int dest) {
    List<PDPage> pages = new ArrayList<>();
    for (int i : selected) {
      PDPage page = doc.getPage(i);
      page.setMediaBox(page.getMediaBox());
      page.setCropBox(page.getCropBox());
      page.setRotation(page.getRotation());
      page.setResources(page.getResources());
      pages.add(page);
    }
    for (PDPage page : pages) doc.removePage(page);
    PDPage anchor = dest < doc.getNumberOfPages() ? doc.getPage(dest) : null;
    for (PDPage page : pages)
      if (anchor == null) doc.addPage(page);
      else doc.getPages().insertBefore(page, anchor);
  }

  void cropDialog() {
    LinearLayout form = new LinearLayout(a);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setPadding(a.dp(16), 0, a.dp(16), 0);
    Spinner mode = new Spinner(a);
    mode.setAdapter(
        new ArrayAdapter<>(
            a,
            android.R.layout.simple_spinner_dropdown_item,
            a.ts(new String[] {"Recortar márgenes", "Dividir página doble"})));
    form.addView(mode);
    EditText range = new EditText(a);
    range.setHint(a.t("Páginas (ejemplo: 1,3-5)"));
    range.setText("" + (r.index + 1));
    form.addView(range);
    CheckBox rtl = new CheckBox(a);
    rtl.setText(a.t("Orden manga (derecha a izquierda)"));
    form.addView(rtl);
    float[] values = {0, 0, 0, 0, .5f};
    Preview preview = new Preview(values, mode);
    form.addView(preview, -1, a.dp(240));
    String[] names = {"Izquierda", "Arriba", "Derecha", "Abajo", "Punto de división"};
    for (int i = 0; i < 5; i++) {
      final int k = i;
      TextView label = a.label(a.t(names[i]), 14, MainActivity.PAPER);
      form.addView(label);
      SeekBar bar = new SeekBar(a);
      bar.setMax(k == 4 ? 80 : 40);
      bar.setProgress(k == 4 ? 40 : 0);
      form.addView(bar);
      bar.setOnSeekBarChangeListener(
          new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar b) {}

            public void onStopTrackingTouch(SeekBar b) {}

            public void onProgressChanged(SeekBar b, int v, boolean user) {
              values[k] = (k == 4 ? v + 10 : v) / 100f;
              label.setText(a.t(names[k]) + " · " + Math.round(values[k] * 100) + "%");
              preview.invalidate();
            }
          });
    }
    mode.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          public void onNothingSelected(AdapterView<?> v) {}

          public void onItemSelected(AdapterView<?> v, View view, int n, long id) {
            preview.invalidate();
          }
        });
    ScrollView scroll = new ScrollView(a);
    scroll.addView(form);
    AlertDialog d =
        new AppDialogs(a)
            .setTitle(a.t("Recortar o dividir páginas"))
            .setView(scroll)
            .setPositiveButton(a.t("Aplicar"), null)
            .setNegativeButton(a.t("Cancelar"), null)
            .show();
    d.getButton(-1)
        .setOnClickListener(
            v -> {
              try {
                int[] selected = PdfPages.range(range.getText().toString(), r.count);
                boolean split = mode.getSelectedItemPosition() == 1;
                float[] snapshot = values.clone();
                d.dismiss();
                p.edit(doc -> crop(doc, selected, snapshot, split, rtl.isChecked()), selected[0]);
              } catch (Exception e) {
                a.fail(e);
              }
            });
  }

  void crop(PDDocument doc, int[] selected, float[] v, boolean split, boolean rtl)
      throws Exception {
    for (int n = selected.length - 1; n >= 0; n--) {
      PDPage page = doc.getPage(selected[n]);
      if (!split) {
        page.setCropBox(box(page, v[0], v[1], 1 - v[2], 1 - v[3]));
        continue;
      }
      PDRectangle left = box(page, 0, 0, v[4], 1), right = box(page, v[4], 0, 1, 1);
      PdfPages.insert(doc, doc, new int[] {selected[n]}, selected[n] + 1);
      PDPage copy = doc.getPage(selected[n] + 1);
      page.setCropBox(rtl ? right : left);
      copy.setCropBox(rtl ? left : right);
    }
  }

  PDRectangle box(PDPage page, float x, float y, float xx, float yy) {
    float[] one = p.position(page, x, y), two = p.position(page, xx, yy);
    return new PDRectangle(
        Math.min(one[0], two[0]),
        Math.min(one[1], two[1]),
        Math.abs(one[0] - two[0]),
        Math.abs(one[1] - two[1]));
  }

  final class Preview extends View {
    final float[] v;
    final Spinner mode;
    final Paint paint = new Paint(3);

    Preview(float[] values, Spinner spinner) {
      super(a);
      v = values;
      mode = spinner;
    }

    protected void onDraw(Canvas c) {
      Bitmap bitmap = r.view.page;
      if (bitmap == null) return;
      float scale =
          Math.min(
              getWidth() / (float) bitmap.getWidth(), getHeight() / (float) bitmap.getHeight());
      float w = bitmap.getWidth() * scale,
          h = bitmap.getHeight() * scale,
          x = (getWidth() - w) / 2,
          y = (getHeight() - h) / 2;
      c.drawBitmap(bitmap, null, new RectF(x, y, x + w, y + h), paint);
      paint.setColor(0xff00bfa5);
      paint.setStyle(Paint.Style.STROKE);
      paint.setStrokeWidth(a.dp(2));
      if (mode.getSelectedItemPosition() == 1)
        c.drawLine(x + w * v[4], y, x + w * v[4], y + h, paint);
      else c.drawRect(x + w * v[0], y + h * v[1], x + w * (1 - v[2]), y + h * (1 - v[3]), paint);
      paint.setStyle(Paint.Style.FILL);
    }
  }
}
