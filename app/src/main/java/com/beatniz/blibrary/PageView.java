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
  float zoom = 1, dx, dy, startX, startY;
  boolean widthFit;
  Touch tool;
  Runnable forward, back, tap;
  List<float[]> stroke;
  List<JSONObject> edits;
  List<RectF> highlights;

  PageView(Context c) {
    super(c);
    pinch =
        new ScaleGestureDetector(
            c,
            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
              public boolean onScale(ScaleGestureDetector detector) {
                zoom = Math.max(1, Math.min(8, zoom * detector.getScaleFactor()));
                clamp();
                invalidate();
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
                if (zoom == 1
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
          p.setStrokeWidth(Math.max(2, w * (float) e.optDouble("thickness", .012)));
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
                    text, tp, box, android.text.Layout.Alignment.ALIGN_CENTER, 1, 0, false);
            if (layout.getHeight() <= Math.max(1, Math.abs(yy - y)) || tp.getTextSize() <= 1) break;
            tp.setTextSize(tp.getTextSize() * .9f);
          } while (true);
          c.save();
          c.clipRect(l, t, l + box, t + Math.abs(yy - y));
          c.translate(l, t + Math.max(0, (Math.abs(yy - y) - layout.getHeight()) / 2));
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
    if (tool != null && e.getPointerCount() == 1) {
      float x = Math.max(0, Math.min(.99999f, (e.getX() - left()) / (scale() * page.getWidth())));
      float y = Math.max(0, Math.min(.99999f, (e.getY() - top()) / (scale() * page.getHeight())));
      if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
        startX = x;
        startY = y;
        stroke = new java.util.ArrayList<>();
      }
      if (stroke != null && stroke.size() < 20000) stroke.add(new float[] {x, y});
      if (e.getActionMasked() == MotionEvent.ACTION_UP)
        tool.point(
            startX,
            startY,
            x,
            y,
            page.getPixel((int) (x * page.getWidth()), (int) (y * page.getHeight())));
    } else {
      pinch.onTouchEvent(e);
      gesture.onTouchEvent(e);
    }
    return true;
  }
}
