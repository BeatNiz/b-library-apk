package com.beatniz.blibrary;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.List;
import org.json.JSONObject;

/** Touch coordinates and saved lettering share the unscaled page coordinate system. */
final class PageView extends View {
  interface Touch {
    void point(float x, float y, float endX, float endY, int color);
  }

  final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  final ScaleGestureDetector pinch;
  final GestureDetector gesture;
  Bitmap page;
  Bitmap signaturePreview;
  RectF signatureBox;
  float zoom = 1, dx, dy, startX, startY;
  boolean widthFit, toolGestureCancelled;
  Touch tool;
  Runnable forward, back, tap;
  List<float[]> stroke;
  List<JSONObject> edits;
  List<RectF> highlights;
  String previewMode;
  int previewColor;
  float previewThickness;
  final Paint previewPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

  PageView(Context c) {
    super(c);
    pinch =
        new ScaleGestureDetector(
            c,
            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
              public boolean onScale(ScaleGestureDetector detector) {
                setZoom(zoom * detector.getScaleFactor());
                return true;
              }
            });
    gesture =
        new GestureDetector(
            c,
            new GestureDetector.SimpleOnGestureListener() {
              public boolean onDown(MotionEvent e) {
                return true;
              }

              public void onLongPress(MotionEvent e) {
                performLongClick();
              }

              public boolean onSingleTapConfirmed(MotionEvent e) {
                if (tap != null) tap.run();
                return true;
              }

              public boolean onDoubleTap(MotionEvent e) {
                zoom = zoom > 1 ? 1 : 2;
                clamp();
                invalidate();
                return true;
              }

              public boolean onScroll(MotionEvent a, MotionEvent b, float x, float y) {
                if (!pinch.isInProgress()) {
                  dx -= x;
                  dy -= y;
                  clamp();
                  invalidate();
                }
                return true;
              }

              public boolean onFling(MotionEvent a, MotionEvent b, float x, float y) {
                if (zoom <= 1
                    && Math.abs(x) > 700
                    && Math.abs(x) > Math.abs(y)
                    && forward != null) {
                  (x < 0 ? forward : back).run();
                  return true;
                }
                return false;
              }
            });
  }

  void setZoom(float value) {
    zoom = Math.max(.25f, Math.min(12, value));
    clamp();
    invalidate();
  }

  private float scale() {
    float w = (float) getWidth() / page.getWidth(), h = (float) getHeight() / page.getHeight();
    return (widthFit ? w : Math.min(w, h)) * zoom;
  }

  private float left() {
    return (getWidth() - page.getWidth() * scale()) / 2 + dx;
  }

  private float top() {
    return (getHeight() - page.getHeight() * scale()) / 2 + dy;
  }

  private void clamp() {
    if (page == null) return;
    float x = Math.max(0, (page.getWidth() * scale() - getWidth()) / 2);
    float y = Math.max(0, (page.getHeight() * scale() - getHeight()) / 2);
    dx = Math.min(x, Math.max(-x, dx));
    dy = Math.min(y, Math.max(-y, dy));
  }

  protected void onDraw(Canvas c) {
    if (page == null) return;
    c.save();
    c.translate(left(), top());
    c.scale(scale(), scale());
    c.drawBitmap(page, null, new Rect(0, 0, page.getWidth(), page.getHeight()), paint);
    if (highlights != null) {
      Paint marker = new Paint();
      marker.setColor(0x80ffc400);
      for (RectF b : highlights)
        c.drawRect(
            b.left * page.getWidth(),
            b.top * page.getHeight(),
            b.right * page.getWidth(),
            b.bottom * page.getHeight(),
            marker);
    }
    if (edits != null) drawEdits(c, page.getWidth(), page.getHeight(), edits);
    if (signaturePreview != null && signatureBox != null) {
      c.drawBitmap(
          signaturePreview,
          null,
          new RectF(
              signatureBox.left * page.getWidth(),
              signatureBox.top * page.getHeight(),
              signatureBox.right * page.getWidth(),
              signatureBox.bottom * page.getHeight()),
          paint);
    }
    if (tool != null && stroke != null && !stroke.isEmpty() && previewMode != null) {
      previewPaint.setColor(previewColor);
      previewPaint.setStrokeWidth(Math.max(1, previewThickness * page.getWidth()));
      previewPaint.setStrokeCap(Paint.Cap.ROUND);
      float[] first = stroke.get(0), last = stroke.get(stroke.size() - 1);
      if (previewMode.equals("Pincel")) {
        for (int n = 0; n < stroke.size(); n++) {
          float[] p = stroke.get(Math.max(0, n - 1)), q = stroke.get(n);
          c.drawLine(
              p[0] * page.getWidth(),
              p[1] * page.getHeight(),
              q[0] * page.getWidth(),
              q[1] * page.getHeight(),
              previewPaint);
        }
      } else if (previewMode.equals("Cubrir área") || previewMode.equals("Rotular")) {
        previewPaint.setStyle(
            previewMode.equals("Rotular") ? Paint.Style.STROKE : Paint.Style.FILL);
        c.drawRect(
            Math.min(first[0], last[0]) * page.getWidth(),
            Math.min(first[1], last[1]) * page.getHeight(),
            Math.max(first[0], last[0]) * page.getWidth(),
            Math.max(first[1], last[1]) * page.getHeight(),
            previewPaint);
        previewPaint.setStyle(Paint.Style.FILL);
      }
    }
    c.restore();
  }

  static void drawEdits(Canvas c, int w, int h, List<JSONObject> edits) {
    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    for (JSONObject e : edits) {
      float x = (float) e.optDouble("x") * w, y = (float) e.optDouble("y") * h;
      float xx = (float) e.optDouble("xx") * w, yy = (float) e.optDouble("yy") * h;
      p.setColor(e.optInt("color", Color.WHITE));
      switch (e.optString("kind")) {
        case "Pincel":
          p.setStrokeCap(Paint.Cap.ROUND);
          p.setStrokeWidth(Math.max(.5f, w * (float) e.optDouble("thickness", .012)));
          c.drawLine(x, y, xx, yy, p);
          break;
        case "Rotular":
          float l = Math.min(x, xx), t = Math.min(y, yy);
          int box = Math.max(1, (int) Math.abs(xx - x));
          android.text.TextPaint tp = new android.text.TextPaint(p);
          tp.setTypeface(WorkshopFonts.get(e.optString("font", "sans-serif")));
          tp.setTextSize(Math.max(1, h * (float) e.optDouble("size", .035)));
          String text = e.optString("text");
          android.text.StaticLayout layout;
          do {
            layout =
                new android.text.StaticLayout(
                    text,
                    tp,
                    box,
                    e.optString("align", "center").equals("left")
                        ? android.text.Layout.Alignment.ALIGN_NORMAL
                        : e.optString("align", "center").equals("right")
                            ? android.text.Layout.Alignment.ALIGN_OPPOSITE
                            : android.text.Layout.Alignment.ALIGN_CENTER,
                    e.optInt("spacing", 100) / 100f,
                    0,
                    false);
            if (!e.optBoolean("auto_fit", true)
                || layout.getHeight() <= Math.max(1, Math.abs(yy - y))
                || tp.getTextSize() <= 1) break;
            tp.setTextSize(tp.getTextSize() * .9f);
          } while (true);
          c.save();
          c.clipRect(l, t, l + box, t + Math.abs(yy - y));
          c.translate(l, t + Math.max(0, (Math.abs(yy - y) - layout.getHeight()) / 2));
          if (e.optDouble("outline", 0) > 0) {
            tp.setStyle(Paint.Style.STROKE);
            tp.setStrokeWidth((float) e.optDouble("outline") * h * 2);
            tp.setColor(Color.parseColor(e.optString("outline_color", "#ffffff")));
            layout.draw(c);
            tp.setStyle(Paint.Style.FILL);
            tp.setColor(e.optInt("color", Color.BLACK));
          }
          layout.draw(c);
          c.restore();
          break;
        default:
          c.drawRect(Math.min(x, xx), Math.min(y, yy), Math.max(x, xx), Math.max(y, yy), p);
      }
    }
  }

  public boolean onTouchEvent(MotionEvent e) {
    if (page == null) return true;
    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) toolGestureCancelled = false;
    pinch.onTouchEvent(e);
    if (e.getPointerCount() > 1 || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
      toolGestureCancelled = true;
      stroke = null;
      invalidate();
    }
    if (tool != null && toolGestureCancelled) return true;
    if (tool != null && e.getPointerCount() == 1) {
      float x = Math.max(0, Math.min(.99999f, (e.getX() - left()) / (scale() * page.getWidth())));
      float y = Math.max(0, Math.min(.99999f, (e.getY() - top()) / (scale() * page.getHeight())));
      if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
        startX = x;
        startY = y;
        stroke = new java.util.ArrayList<>();
      }
      if (stroke != null && stroke.size() < 20000) stroke.add(new float[] {x, y});
      if (e.getActionMasked() == MotionEvent.ACTION_UP) {
        tool.point(
            startX,
            startY,
            x,
            y,
            page.getPixel((int) (x * page.getWidth()), (int) (y * page.getHeight())));
        stroke = null;
      }
      invalidate();
    } else {
      gesture.onTouchEvent(e);
    }
    return true;
  }
}
