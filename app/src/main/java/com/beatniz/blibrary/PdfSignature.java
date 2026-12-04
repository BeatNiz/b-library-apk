package com.beatniz.blibrary;

import android.app.AlertDialog;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import com.tom_roush.pdfbox.cos.*;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.common.PDStream;
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** A visual, editable ink stamp, never a cryptographic PDF signature. */
final class PdfSignature {
  static final String KEY = "BLibraryInk";
  final PdfTools pdf;
  final MainActivity a;
  final Reader r;
  final int page;
  int replacing = -1;
  final List<List<float[]>> strokes = new ArrayList<>();
  int color = Color.BLACK;
  float thickness = 5;
  Pad pad;

  PdfSignature(PdfTools pdf) {
    this.pdf = pdf;
    a = pdf.a;
    r = pdf.r;
    page = r.index;
  }

  void open() {
    LinearLayout body = new LinearLayout(a);
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(a.dp(16), 0, a.dp(16), 0);
    body.addView(
        a.label(
            a.t("Dibuja tu firma. Puedes deshacer trazos y ajustar la tinta."),
            15,
            MainActivity.PAPER));
    pad = new Pad();
    pad.setContentDescription(a.t("Lienzo de firma"));
    body.addView(pad, new LinearLayout.LayoutParams(-1, -2));
    LinearLayout actions = new LinearLayout(a);
    actions.addView(
        a.button(
            a.t("Deshacer"),
            () -> {
              if (!strokes.isEmpty()) strokes.remove(strokes.size() - 1);
              pad.invalidate();
            }),
        new LinearLayout.LayoutParams(0, -2, 1));
    actions.addView(
        a.button(
            a.t("Borrar firma"),
            () -> {
              strokes.clear();
              pad.invalidate();
            }),
        new LinearLayout.LayoutParams(0, -2, 1));
    body.addView(actions);
    RadioGroup ink = new RadioGroup(a);
    ink.setOrientation(LinearLayout.HORIZONTAL);
    for (int value : new int[] {Color.BLACK, 0xff164bba}) {
      RadioButton choice = new RadioButton(a);
      choice.setText(value == Color.BLACK ? a.t("Negro") : a.t("Azul"));
      choice.setId(View.generateViewId());
      ink.addView(choice);
      choice.setChecked(color == value);
      choice.setOnClickListener(
          v -> {
            color = value;
            pad.invalidate();
          });
    }
    body.addView(ink);
    body.addView(a.label(a.t("Grosor del pincel"), 14, MainActivity.PAPER));
    SeekBar width = new SeekBar(a);
    width.setContentDescription(a.t("Grosor del pincel"));
    width.setMax(11);
    width.setProgress((int) thickness - 1);
    width.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar s, int value, boolean user) {
            thickness = value + 1;
            pad.invalidate();
          }

          public void onStartTrackingTouch(SeekBar s) {}

          public void onStopTrackingTouch(SeekBar s) {}
        });
    body.addView(width);
    ScrollView scroll = new ScrollView(a);
    scroll.addView(body);
    AlertDialog dialog =
        new AppDialogs(a)
            .setTitle(a.t("Dibujar firma"))
            .setView(scroll)
            .setNegativeButton(a.t("Cancelar"), null)
            .setPositiveButton(a.t("Colocar firma"), null)
            .create();
    dialog.setOnShowListener(
        v ->
            dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                    button -> {
                      if (strokes.isEmpty()) {
                        a.notice(a.t("Dibuja una firma antes de continuar."));
                        return;
                      }
                      dialog.dismiss();
                      place();
                    }));
    dialog.show();
  }

  void place() {
    r.toolHint(
        a.t("Arrastra un recuadro para colocar la firma. Su tamaño se ajustará al recuadro."));
    r.view.previewMode = "Rotular";
    r.view.previewColor = a.accent();
    r.view.previewThickness = .002f;
    r.view.tool =
        (x, y, xx, yy, unused) -> {
          RectF box = new RectF(Math.min(x, xx), Math.min(y, yy), Math.max(x, xx), Math.max(y, yy));
          if (box.width() < .015f || box.height() < .015f) return;
          r.view.tool = null;
          r.toolHint(null);
          RectF bounds = bounds();
          RectF fitted = fit(box, r.view.page.getWidth(), r.view.page.getHeight(), bounds);
          Bitmap preview =
              Bitmap.createBitmap(
                  (int) Math.ceil(bounds.width()),
                  (int) Math.ceil(bounds.height()),
                  Bitmap.Config.ARGB_8888);
          Canvas canvas = new Canvas(preview);
          canvas.translate(-bounds.left, -bounds.top);
          draw(canvas);
          PageView view = r.view;
          view.signaturePreview = preview;
          view.signatureBox = fitted;
          view.invalidate();
          AlertDialog confirm =
              new AppDialogs(a)
                  .setTitle(a.t("Firma"))
                  .setMessage(
                      a.t("Revisa la firma sobre la página antes de aplicarla al borrador."))
                  .setPositiveButton(
                      a.t("Aplicar"),
                      (d, w) ->
                          pdf.edit(
                              doc -> {
                                PDAnnotation stamp = annotation(doc, doc.getPage(page), box);
                                List<PDAnnotation> annotations = doc.getPage(page).getAnnotations();
                                if (replacing >= 0) remove(doc.getPage(page), replacing);
                                annotations.add(stamp);
                              },
                              page))
                  .setNeutralButton(a.t("Reubicar"), (d, w) -> place())
                  .setNegativeButton(a.t("Editar firma"), (d, w) -> open())
                  .create();
          confirm.setOnDismissListener(
              d -> {
                view.signaturePreview = null;
                view.signatureBox = null;
                view.invalidate();
                preview.recycle();
              });
          confirm.show();
          confirm.getWindow().setGravity(fitted.centerY() > .5f ? Gravity.TOP : Gravity.BOTTOM);
        };
  }

  RectF bounds() {
    RectF b = new RectF(1000, 500, 0, 0);
    for (List<float[]> stroke : strokes)
      for (float[] p : stroke) {
        b.left = Math.min(b.left, p[0]);
        b.top = Math.min(b.top, p[1]);
        b.right = Math.max(b.right, p[0]);
        b.bottom = Math.max(b.bottom, p[1]);
      }
    b.inset(-thickness, -thickness);
    return b;
  }

  static RectF fit(RectF box, float width, float height, RectF ink) {
    float scale = Math.min(box.width() * width / ink.width(), box.height() * height / ink.height());
    float w = ink.width() * scale / width, h = ink.height() * scale / height;
    return new RectF(
        box.centerX() - w / 2, box.centerY() - h / 2, box.centerX() + w / 2, box.centerY() + h / 2);
  }

  PDAnnotation annotation(PDDocument doc, PDPage target, RectF box) throws Exception {
    PDRectangle crop = target.getCropBox();
    boolean rotated = Math.abs(target.getRotation() % 180) == 90;
    float w = rotated ? crop.getHeight() : crop.getWidth(),
        h = rotated ? crop.getWidth() : crop.getHeight();
    RectF ink = bounds(), fitted = fit(box, w, h, ink);
    float[] first = pdf.position(target, fitted.left, fitted.top),
        last = pdf.position(target, fitted.right, fitted.bottom);
    PDRectangle rect =
        new PDRectangle(
            Math.min(first[0], last[0]),
            Math.min(first[1], last[1]),
            Math.abs(last[0] - first[0]),
            Math.abs(last[1] - first[1]));
    PDAppearanceStream appearance = new PDAppearanceStream(doc);
    appearance.setResources(new PDResources());
    appearance.setBBox(new PDRectangle(rect.getWidth(), rect.getHeight()));
    try (PDPageContentStream stream = new PDPageContentStream(doc, appearance)) {
      stream.setStrokingColor(Color.red(color), Color.green(color), Color.blue(color));
      stream.setLineWidth(thickness * fitted.width() * w / ink.width());
      stream.setLineCapStyle(1);
      stream.setLineJoinStyle(1);
      for (List<float[]> stroke : strokes) {
        for (int n = 0; n < stroke.size(); n++) {
          float[] p = stroke.get(n);
          float[] q =
              pdf.position(
                  target,
                  fitted.left + (p[0] - ink.left) / ink.width() * fitted.width(),
                  fitted.top + (p[1] - ink.top) / ink.height() * fitted.height());
          if (n == 0) stream.moveTo(q[0] - rect.getLowerLeftX(), q[1] - rect.getLowerLeftY());
          stream.lineTo(q[0] - rect.getLowerLeftX(), q[1] - rect.getLowerLeftY());
        }
        stream.stroke();
      }
    }
    PDAnnotationRubberStamp stamp = new PDAnnotationRubberStamp();
    stamp.setRectangle(rect);
    stamp.setPage(target);
    // Android's legacy PdfRenderer omits stamp annotations. Draw an isolated vector
    // layer in page content; keep a hidden annotation only as our editing record.
    stamp.setHidden(true);
    stamp.setPrinted(false);
    stamp.setContents(a.t("Firma"));
    PDAppearanceDictionary dictionary = new PDAppearanceDictionary();
    dictionary.setNormalAppearance(appearance);
    stamp.setAppearance(dictionary);
    JSONObject data = new JSONObject().put("color", color).put("width", thickness);
    JSONArray lines = new JSONArray();
    for (List<float[]> stroke : strokes) {
      JSONArray points = new JSONArray();
      for (float[] point : stroke) points.put(new JSONArray().put(point[0]).put(point[1]));
      lines.put(points);
    }
    stamp.getCOSObject().setString(KEY, data.put("strokes", lines).toString());
    PDResources resources = target.getResources();
    // Clone inherited/shared resource dictionaries before adding a page-local form.
    resources =
        resources == null
            ? new PDResources()
            : new PDResources(new COSDictionary(resources.getCOSObject()));
    COSDictionary xobjects =
        (COSDictionary) resources.getCOSObject().getDictionaryObject(COSName.XOBJECT);
    if (xobjects != null)
      resources.getCOSObject().setItem(COSName.XOBJECT, new COSDictionary(xobjects));
    target.setResources(resources);
    COSName form = resources.add(new PDFormXObject(appearance.getCOSObject()));
    PDStream prefix =
        new PDStream(doc, new ByteArrayInputStream("q\n".getBytes(StandardCharsets.US_ASCII)));
    String commands =
        String.format(
            Locale.ROOT,
            "Q\nq\n1 0 0 1 %.5f %.5f cm\n/%s Do\nQ\n",
            rect.getLowerLeftX(),
            rect.getLowerLeftY(),
            form.getName());
    PDStream layer =
        new PDStream(
            doc,
            new ByteArrayInputStream(commands.getBytes(StandardCharsets.US_ASCII)),
            COSName.FLATE_DECODE);
    List<PDStream> contents = new ArrayList<>();
    contents.add(prefix);
    Iterator<PDStream> existing = target.getContentStreams();
    while (existing.hasNext()) contents.add(existing.next());
    contents.add(layer);
    target.setContents(contents);
    stamp.getCOSObject().setItem("BLibraryPrefix", prefix);
    stamp.getCOSObject().setItem("BLibraryContent", layer);
    return stamp;
  }

  static void remove(PDPage page, int index) throws Exception {
    PDAnnotation stamp = page.getAnnotations().get(index);
    if (stamp.getCOSObject().containsKey(KEY) || stamp.getCOSObject().containsKey(PdfText.KEY)) {
      COSBase prefix = stamp.getCOSObject().getDictionaryObject("BLibraryPrefix");
      COSBase layer = stamp.getCOSObject().getDictionaryObject("BLibraryContent");
      List<PDStream> keep = new ArrayList<>();
      Iterator<PDStream> existing = page.getContentStreams();
      while (existing.hasNext()) {
        PDStream stream = existing.next();
        if (stream.getCOSObject() != prefix && stream.getCOSObject() != layer) keep.add(stream);
      }
      page.setContents(keep);
    }
    page.getAnnotations().remove(index);
  }

  void load(String json, int index) throws Exception {
    if (json.length() > 1500000) throw new IllegalArgumentException("Signature too large");
    JSONObject data = new JSONObject(json);
    color = data.getInt("color");
    thickness = (float) data.getDouble("width");
    if ((Float.isNaN(thickness) || Float.isInfinite(thickness)) || thickness < 1 || thickness > 12)
      throw new IllegalArgumentException("Invalid ink width");
    JSONArray lines = data.getJSONArray("strokes");
    int count = 0;
    for (int n = 0; n < lines.length(); n++) {
      List<float[]> line = new ArrayList<>();
      JSONArray points = lines.getJSONArray(n);
      for (int p = 0; p < points.length(); p++) {
        if (++count > 20000) throw new IllegalArgumentException("Too many ink points");
        JSONArray point = points.getJSONArray(p);
        float x = (float) point.getDouble(0), y = (float) point.getDouble(1);
        if (Float.isNaN(x)
            || Float.isInfinite(x)
            || Float.isNaN(y)
            || Float.isInfinite(y)
            || x < 0
            || x > 1000
            || y < 0
            || y > 500) throw new IllegalArgumentException("Invalid ink point");
        line.add(new float[] {x, y});
      }
      if (!line.isEmpty()) strokes.add(line);
    }
    if (strokes.isEmpty()) throw new IllegalArgumentException("Empty ink");
    replacing = index;
  }

  void draw(Canvas canvas) {
    Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    paint.setColor(color);
    paint.setStrokeWidth(thickness);
    paint.setStrokeCap(Paint.Cap.ROUND);
    for (List<float[]> stroke : strokes)
      for (int n = 0; n < stroke.size(); n++) {
        float[] p = stroke.get(Math.max(0, n - 1)), q = stroke.get(n);
        canvas.drawLine(p[0], p[1], q[0], q[1], paint);
      }
  }

  final class Pad extends View {
    List<float[]> current;

    Pad() {
      super(a);
      setBackgroundColor(Color.WHITE);
    }

    protected void onMeasure(int widthSpec, int heightSpec) {
      int width = MeasureSpec.getSize(widthSpec);
      setMeasuredDimension(width, width / 2);
    }

    protected void onDraw(Canvas canvas) {
      canvas.save();
      canvas.scale(getWidth() / 1000f, getHeight() / 500f);
      PdfSignature.this.draw(canvas);
      canvas.restore();
    }

    public boolean onTouchEvent(MotionEvent event) {
      if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
        getParent().requestDisallowInterceptTouchEvent(true);
        current = new ArrayList<>();
        strokes.add(current);
      }
      if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
        strokes.remove(current);
        current = null;
        invalidate();
        return true;
      }
      if (current != null && event.getPointerCount() == 1) {
        int count = 0;
        for (List<float[]> stroke : strokes) count += stroke.size();
        if (count < 20000)
          current.add(
              new float[] {
                Math.max(0, Math.min(1000, event.getX() * 1000 / getWidth())),
                Math.max(0, Math.min(500, event.getY() * 500 / getHeight()))
              });
        else if (current.isEmpty()) strokes.remove(current);
      }
      if (event.getActionMasked() == MotionEvent.ACTION_UP) {
        current = null;
        performClick();
      }
      invalidate();
      return true;
    }

    public boolean performClick() {
      super.performClick();
      return true;
    }
  }
}
