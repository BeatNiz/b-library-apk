package com.beatniz.blibrary;

import android.app.*;
import android.graphics.*;
import android.text.*;
import android.widget.*;
import com.tom_roush.pdfbox.cos.*;
import com.tom_roush.pdfbox.multipdf.LayerUtility;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.*;
import com.tom_roush.pdfbox.pdmodel.graphics.form.*;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class PdfText {
  static final String KEY = "BLibraryText";
  final PdfTools p;
  final Reader r;
  final MainActivity a;
  final int page;
  JSONObject data;
  int replacing = -1;

  PdfText(PdfTools pdf) {
    p = pdf;
    r = p.r;
    a = p.a;
    page = r.index;
    data = new JSONObject();
  }

  void open() {
    LinearLayout body = new LinearLayout(a);
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(a.dp(20), 0, a.dp(20), 0);
    EditText text = new EditText(a);
    text.setHint(a.t("Texto"));
    text.setMinLines(3);
    text.setText(data.optString("text"));
    text.setFilters(new InputFilter[] {new InputFilter.LengthFilter(10000)});
    body.addView(text);
    EditText size = new EditText(a);
    size.setInputType(2);
    size.setHint(a.t("Tamaño de letra"));
    size.setText("" + data.optInt("size", 18));
    body.addView(size);
    EditText color = new EditText(a);
    color.setHint(a.t("Color hexadecimal"));
    color.setText(data.optString("color", "#000000"));
    body.addView(color);
    Spinner align = new Spinner(a);
    align.setAdapter(
        new ArrayAdapter<>(
            a,
            android.R.layout.simple_spinner_dropdown_item,
            a.ts(new String[] {"Izquierda", "Centro", "Derecha"})));
    align.setSelection(data.optInt("align", 0));
    body.addView(align);
    ScrollView scroll = new ScrollView(a);
    scroll.addView(body);
    AlertDialog d =
        new AppDialogs(a)
            .setTitle(a.t("Cuadro de texto PDF"))
            .setView(scroll)
            .setPositiveButton(a.t("Colocar texto"), null)
            .setNegativeButton(a.t("Cancelar"), null)
            .show();
    d.getButton(-1)
        .setOnClickListener(
            v -> {
              try {
                int n = Integer.parseInt(size.getText().toString());
                if (n < 1 || n > 256 || text.getText().toString().trim().isEmpty())
                  throw new IllegalArgumentException();
                Color.parseColor(color.getText().toString());
                data.put("text", text.getText().toString())
                    .put("size", n)
                    .put("color", color.getText().toString())
                    .put("align", align.getSelectedItemPosition());
                d.dismiss();
                place();
              } catch (Exception e) {
                a.notice(a.t("Revisa el texto, tamaño y color."));
              }
            });
  }

  void place() {
    r.toolHint(a.t("Arrastra sobre la página"));
    r.view.previewMode = "Rotular";
    r.view.previewColor = a.accent();
    r.view.tool =
        (x, y, xx, yy, ink) -> {
          RectF box = new RectF(Math.min(x, xx), Math.min(y, yy), Math.max(x, xx), Math.max(y, yy));
          if (box.width() < .02 || box.height() < .02) return;
          r.view.tool = null;
          r.toolHint(null);
          try {
            data.put(
                "box", new JSONArray().put(box.left).put(box.top).put(box.right).put(box.bottom));
          } catch (Exception e) {
            a.fail(e);
            return;
          }
          Bitmap preview =
              Bitmap.createBitmap(
                  Math.max(1, (int) (box.width() * r.view.page.getWidth())),
                  Math.max(1, (int) (box.height() * r.view.page.getHeight())),
                  Bitmap.Config.ARGB_8888);
          draw(
              new Canvas(preview),
              data,
              preview.getWidth(),
              preview.getHeight(),
              r.view.page.getWidth() / 640f);
          PageView view = r.view;
          view.signaturePreview = preview;
          view.signatureBox = box;
          view.invalidate();
          AlertDialog confirm =
              new AppDialogs(a)
                  .setTitle(a.t("Cuadro de texto PDF"))
                  .setMessage(a.t("Revisa la posición y el texto antes de aplicar."))
                  .setPositiveButton(
                      a.t("Aplicar"),
                      (d, w) ->
                          p.edit(
                              doc -> {
                                PDPage target = doc.getPage(page);
                                if (replacing >= 0) PdfSignature.remove(target, replacing);
                                target.getAnnotations().add(annotation(doc, target, data));
                              },
                              page))
                  .setNeutralButton(a.t("Reubicar"), (d, w) -> place())
                  .setNegativeButton(a.t("Editar texto"), (d, w) -> open())
                  .create();
          confirm.setOnDismissListener(
              d -> {
                view.signaturePreview = null;
                view.signatureBox = null;
                view.invalidate();
                preview.recycle();
              });
          confirm.show();
          confirm
              .getWindow()
              .setGravity(
                  box.centerY() > .5 ? android.view.Gravity.TOP : android.view.Gravity.BOTTOM);
        };
  }

  static void draw(Canvas c, JSONObject data, int width, int height, float scale) {
    TextPaint paint = new TextPaint(3);
    paint.setColor(Color.parseColor(data.optString("color", "#000000")));
    paint.setTextSize(Math.max(1, data.optInt("size", 18) * scale));
    int alignment = data.optInt("align");
    StaticLayout layout =
        new StaticLayout(
            data.optString("text"),
            paint,
            Math.max(1, width),
            alignment == 1
                ? Layout.Alignment.ALIGN_CENTER
                : alignment == 2 ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_NORMAL,
            1,
            0,
            false);
    c.save();
    c.clipRect(0, 0, width, height);
    layout.draw(c);
    c.restore();
  }

  PDAnnotation annotation(PDDocument target, PDPage page, JSONObject data) throws Exception {
    if (data.optString("text").length() > 10000
        || data.optInt("size") < 1
        || data.optInt("size") > 256
        || !data.optString("color").matches("#[0-9a-fA-F]{6}"))
      throw new UiException("Formato de texto inválido.");
    JSONArray b = data.getJSONArray("box");
    for (int n = 0; n < 4; n++) {
      double value = b.getDouble(n);
      if (Double.isNaN(value) || Double.isInfinite(value) || value < 0 || value > 1)
        throw new UiException("Coordenadas inválidas.");
    }
    RectF box =
        new RectF(
            (float) b.getDouble(0),
            (float) b.getDouble(1),
            (float) b.getDouble(2),
            (float) b.getDouble(3));
    if (box.width() <= 0 || box.height() <= 0) throw new UiException("Área inválida.");
    boolean rotate = Math.abs(page.getRotation() % 180) == 90;
    PDRectangle crop = page.getCropBox();
    int width = 640,
        height =
            Math.max(
                1,
                Math.min(
                    8000,
                    Math.round(
                        640
                            * (rotate
                                ? crop.getWidth() / crop.getHeight()
                                : crop.getHeight() / crop.getWidth()))));
    File temp = File.createTempFile("text-layer-", ".pdf", a.getCacheDir());
    try {
      android.graphics.pdf.PdfDocument rendered = new android.graphics.pdf.PdfDocument();
      try {
        android.graphics.pdf.PdfDocument.Page layer =
            rendered.startPage(
                new android.graphics.pdf.PdfDocument.PageInfo.Builder(width, height, 1).create());
        Canvas canvas = layer.getCanvas();
        canvas.translate(box.left * width, box.top * height);
        draw(
            canvas,
            data,
            Math.max(1, Math.round(box.width() * width)),
            Math.max(1, Math.round(box.height() * height)),
            1);
        rendered.finishPage(layer);
        try (OutputStream out = new FileOutputStream(temp)) {
          rendered.writeTo(out);
        }
      } finally {
        rendered.close();
      }
      PDFormXObject form;
      try (PDDocument layer = PdfDocuments.open(temp)) {
        form = new LayerUtility(target).importPageAsForm(layer, 0);
      }
      PDResources resources = page.getResources();
      resources =
          resources == null
              ? new PDResources()
              : new PDResources(new COSDictionary(resources.getCOSObject()));
      COSDictionary xo =
          (COSDictionary) resources.getCOSObject().getDictionaryObject(COSName.XOBJECT);
      if (xo != null) resources.getCOSObject().setItem(COSName.XOBJECT, new COSDictionary(xo));
      page.setResources(resources);
      COSName name = resources.add(form);
      float[] o = p.position(page, 0, 1),
          right = p.position(page, 1, 1),
          top = p.position(page, 0, 0);
      String commands =
          String.format(
              Locale.ROOT,
              "Q\nq\n%.7f %.7f %.7f %.7f %.7f %.7f cm\n/%s Do\nQ\n",
              (right[0] - o[0]) / width,
              (right[1] - o[1]) / width,
              (top[0] - o[0]) / height,
              (top[1] - o[1]) / height,
              o[0],
              o[1],
              name.getName());
      PDStream prefix = PdfOcr.stream(target, "q\n".getBytes(StandardCharsets.US_ASCII)),
          content = PdfOcr.stream(target, commands.getBytes(StandardCharsets.US_ASCII));
      List<PDStream> contents = new ArrayList<>();
      contents.add(prefix);
      Iterator<PDStream> it = page.getContentStreams();
      while (it.hasNext()) contents.add(it.next());
      contents.add(content);
      page.setContents(contents);
      PDAnnotationRubberStamp record = new PDAnnotationRubberStamp();
      record.setHidden(true);
      record.setPrinted(false);
      record.setPage(page);
      record.setRectangle(new PdfOrganiser(p).box(page, box.left, box.top, box.right, box.bottom));
      record.setContents(data.getString("text"));
      record.getCOSObject().setString(KEY, data.toString());
      record.getCOSObject().setItem("BLibraryPrefix", prefix);
      record.getCOSObject().setItem("BLibraryContent", content);
      return record;
    } finally {
      temp.delete();
    }
  }
}
