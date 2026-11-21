package com.beatniz.blibrary;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.util.*;
import java.util.zip.*;

final class Pages implements Closeable {
  private PdfRenderer pdf;
  private ZipFile zip;
  private File directory;
  private final List<ZipEntry> images = new ArrayList<>();

  Pages(File file, boolean isPdf) throws IOException {
    try {
      if (isPdf) {
        ParcelFileDescriptor fd =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        try {
          pdf = new PdfRenderer(fd);
        } catch (Exception e) {
          fd.close();
          throw e;
        }
      } else {
        directory = file.getParentFile();
        zip = new ZipFile(file);
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
          ZipEntry entry = entries.nextElement();
          if (ComicArchive.image(entry.getName())) images.add(entry);
        }
        Collections.sort(images, (a, b) -> naturalCompare(a.getName(), b.getName()));
      }
      if (size() == 0) throw new IOException("El documento no contiene páginas compatibles.");
    } catch (Exception e) {
      close();
      throw e;
    }
  }

  static int naturalCompare(String left, String right) {
    String a = left.toLowerCase(Locale.ROOT), b = right.toLowerCase(Locale.ROOT);
    int i = 0, j = 0;
    while (i < a.length() && j < b.length()) {
      char x = a.charAt(i), y = b.charAt(j);
      if (x >= '0' && x <= '9' && y >= '0' && y <= '9') {
        int startA = i, startB = j;
        while (i < a.length() && a.charAt(i) >= '0' && a.charAt(i) <= '9') i++;
        while (j < b.length() && b.charAt(j) >= '0' && b.charAt(j) <= '9') j++;
        while (startA < i - 1 && a.charAt(startA) == '0') startA++;
        while (startB < j - 1 && b.charAt(startB) == '0') startB++;
        int cmp = Integer.compare(i - startA, j - startB);
        if (cmp == 0) cmp = a.substring(startA, i).compareTo(b.substring(startB, j));
        if (cmp != 0) return cmp;
      } else {
        if (x != y) return x - y;
        i++;
        j++;
      }
    }
    return Integer.compare(a.length() - i, b.length() - j);
  }

  int size() {
    return pdf == null ? images.size() : pdf.getPageCount();
  }

  int[] editingSize(int n) throws IOException {
    int w, h;
    if (pdf != null) {
      try (PdfRenderer.Page p = pdf.openPage(n)) {
        w = p.getWidth();
        h = p.getHeight();
      }
    } else if (ImagePages.tiff(extension(n))) {
      int[] dims = new int[2];
      readTiff(n, dims).recycle();
      w = dims[0];
      h = dims[1];
    } else {
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      try (InputStream in = zip.getInputStream(images.get(n))) {
        BitmapFactory.decodeStream(in, null, o);
      }
      w = o.outWidth;
      h = o.outHeight;
    }
    if (w < 1 || h < 1) throw new IOException("Imagen incompatible.");
    double scale =
        Math.min(
            pdf != null ? 2 : 1, Math.min(Math.sqrt(12000000d / w / h), 16000d / Math.max(w, h)));
    return new int[] {
      Math.max(1, (int) Math.round(w * scale)), Math.max(1, (int) Math.round(h * scale))
    };
  }

  ZipEntry imageEntry(int n) {
    return images.get(n);
  }

  String extension(int n) {
    String name = images.get(n).getName();
    return name.substring(name.lastIndexOf('.'));
  }

  void original(int n, OutputStream out) throws IOException {
    if (images.get(n).getSize() > 128L * 1024 * 1024)
      throw new IOException("Imagen demasiado grande.");
    try (InputStream in = zip.getInputStream(images.get(n))) {
      Transfers.copy(in, out);
    }
  }

  private Bitmap readTiff(int n, int[] size) throws IOException {
    File f = File.createTempFile("tiff-", ".tif", directory);
    try {
      try (OutputStream out = new FileOutputStream(f)) {
        original(n, out);
      }
      return ImagePages.decode(f, "page.tif", size);
    } finally {
      f.delete();
    }
  }

  Bitmap read(int index) throws IOException {
    return render(index, false);
  }

  Bitmap render(int index, boolean editing) throws IOException {
    if (pdf != null) {
      try (PdfRenderer.Page page = pdf.openPage(index)) {
        double scale = 2400.0 / Math.max(page.getWidth(), page.getHeight());
        if (editing)
          scale =
              Math.min(
                  2,
                  Math.min(
                      16000d / Math.max(page.getWidth(), page.getHeight()),
                      Math.sqrt(12000000d / page.getWidth() / page.getHeight())));
        Bitmap result =
            Bitmap.createBitmap(
                Math.max(1, (int) (page.getWidth() * scale)),
                Math.max(1, (int) (page.getHeight() * scale)),
                Bitmap.Config.ARGB_8888);
        result.eraseColor(Color.WHITE);
        page.render(result, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        return result;
      }
    }
    if (ImagePages.tiff(extension(index))) return readTiff(index, new int[2]);
    ZipEntry entry = images.get(index);
    if (entry.getSize() > 128L * 1024 * 1024) throw new IOException("Imagen demasiado grande.");
    BitmapFactory.Options opt = new BitmapFactory.Options();
    opt.inJustDecodeBounds = true;
    try (InputStream in = zip.getInputStream(entry)) {
      BitmapFactory.decodeStream(in, null, opt);
    }
    opt.inSampleSize = 1;
    while (Math.max(opt.outWidth, opt.outHeight) / opt.inSampleSize > 3000) opt.inSampleSize *= 2;
    opt.inJustDecodeBounds = false;
    try (InputStream in = zip.getInputStream(entry)) {
      Bitmap bitmap = BitmapFactory.decodeStream(in, null, opt);
      if (bitmap == null) throw new IOException("La imagen de esta página está dañada.");
      return bitmap;
    }
  }

  public void close() throws IOException {
    if (pdf != null) pdf.close();
    if (zip != null) zip.close();
  }
}
