package com.beatniz.blibrary;

import android.graphics.*;
import android.widget.*;
import java.io.*;

/** Render only when a visible row is drawn, keeping startup independent of catalogue size. */
final class PageThumbnail extends ImageView {
  final MainActivity a;
  final String id;
  final int page;
  boolean started;

  PageThumbnail(MainActivity activity, String book, int index) {
    super(activity);
    a = activity;
    id = book;
    page = index;
    setScaleType(ScaleType.FIT_CENTER);
    setImageResource(a.brandIcon());
  }

  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    if (started) return;
    started = true;
    int ticket = a.generation;
    MainActivity.worker.execute(
        () -> {
          if (!isAttachedToWindow() || a.isDestroyed() || ticket != a.generation) {
            a.runOnUiThread(
                () -> {
                  started = false;
                  invalidate();
                });
            return;
          }
          try {
            File source = a.file(id),
                cache =
                    new File(
                        a.getCacheDir(),
                        "thumb-" + id + "-" + source.lastModified() + "-" + page + ".jpg");
            Bitmap small = cache.exists() ? BitmapFactory.decodeFile(cache.getPath()) : null;
            if (small == null) {
              try (Pages pages = new Pages(source, BookFormats.pdfPages(id))) {
                if (page >= pages.size()) return;
                Bitmap full = pages.read(page);
                int h = 220, w = Math.max(1, Math.min(400, full.getWidth() * h / full.getHeight()));
                small = Bitmap.createScaledBitmap(full, w, h, true);
                if (small != full) full.recycle();
                try (OutputStream out = new FileOutputStream(cache)) {
                  small.compress(Bitmap.CompressFormat.JPEG, 84, out);
                }
              }
            }
            Bitmap done = small;
            a.runOnUiThread(
                () -> {
                  if (isAttachedToWindow() && !a.isDestroyed()) setImageBitmap(done);
                  else done.recycle();
                });
          } catch (Exception ignored) {
          }
        });
  }
}
