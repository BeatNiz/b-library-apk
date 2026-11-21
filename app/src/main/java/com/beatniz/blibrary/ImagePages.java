package com.beatniz.blibrary;

import android.graphics.*;
import android.media.ExifInterface;
import java.io.*;
import java.util.Locale;
import org.beyka.tiffbitmapfactory.TiffBitmapFactory;

final class ImagePages {
  static boolean tiff(String name) {
    String n = name.toLowerCase(Locale.ROOT);
    return n.endsWith(".tif") || n.endsWith(".tiff");
  }

  static Bitmap decode(File f, String name, int[] size) throws IOException {
    Bitmap bmp;
    if (tiff(name)) {
      TiffBitmapFactory.Options opt = new TiffBitmapFactory.Options();
      opt.inJustDecodeBounds = true;
      opt.inUseOrientationTag = true;
      TiffBitmapFactory.decodeFile(f, opt);
      size[0] = opt.outWidth;
      size[1] = opt.outHeight;
      opt.inJustDecodeBounds = false;
      opt.inSampleSize = sample(size);
      opt.inAvailableMemory = 96L << 20;
      bmp = TiffBitmapFactory.decodeFile(f, opt);
    } else {
      BitmapFactory.Options opt = new BitmapFactory.Options();
      opt.inJustDecodeBounds = true;
      BitmapFactory.decodeFile(f.getPath(), opt);
      size[0] = opt.outWidth;
      size[1] = opt.outHeight;
      opt.inJustDecodeBounds = false;
      opt.inSampleSize = sample(size);
      bmp = BitmapFactory.decodeFile(f.getPath(), opt);
      if (bmp != null) {
        int orient = 1;
        try {
          orient = new ExifInterface(f.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
        } catch (IOException ignored) {
        }
        Matrix m = new Matrix();
        switch (orient) {
          case 2:
            m.setScale(-1, 1);
            break;
          case 3:
            m.setRotate(180);
            break;
          case 4:
            m.setScale(1, -1);
            break;
          case 5:
            m.setRotate(90);
            m.postScale(-1, 1);
            break;
          case 6:
            m.setRotate(90);
            break;
          case 7:
            m.setRotate(-90);
            m.postScale(-1, 1);
            break;
          case 8:
            m.setRotate(-90);
            break;
        }
        if (orient >= 5 && orient <= 8) {
          int old = size[0];
          size[0] = size[1];
          size[1] = old;
        }
        if (!m.isIdentity()) {
          Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
          if (rotated != bmp) bmp.recycle();
          bmp = rotated;
        }
      }
    }
    if (bmp == null) throw new UiException("Imagen incompatible: %1$s", name);
    return bmp;
  }

  static int sample(int[] size) throws IOException {
    if (size[0] < 1 || size[1] < 1) throw new UiException("Dimensiones inválidas.");
    int n = 1;
    while (Math.max(size[0], size[1]) / n > 3500) n *= 2;
    return n;
  }
}
