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
    private final List<ZipEntry> images = new ArrayList<>();

    Pages(File file, boolean isPdf) throws IOException {
        try {
            if (isPdf) {
                ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                try { pdf = new PdfRenderer(fd); }
                catch (Exception e) { fd.close(); throw e; }
            } else {
                zip = new ZipFile(file);
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    String path = "/" + entry.getName().toLowerCase(Locale.ROOT);
                    if (!path.contains("/__macosx/") && !path.contains("/._")
                            && path.matches(".*\\.(jpg|jpeg|png|webp|gif|bmp)$")) images.add(entry);
                }
                Collections.sort(images,(a,b) -> naturalCompare(a.getName(), b.getName()));
            }
            if (size() == 0) throw new IOException("El documento no contiene páginas compatibles.");
        } catch (Exception e) { close(); throw e; }
    }

    private static int naturalCompare(String left, String right) {
        String a = left.toLowerCase(Locale.ROOT), b = right.toLowerCase(Locale.ROOT);
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i), y = b.charAt(j);
            if (x >= '0' && x <= '9' && y >= '0' && y <= '9') {
                int startA = i, startB = j;
                while (i < a.length() && a.charAt(i) >= '0' && a.charAt(i) <= '9') i++;
                while (j < b.length() && b.charAt(j) >= '0' && b.charAt(j) <= '9') j++;
                while (startA < i-1 && a.charAt(startA)=='0') startA++;
                while (startB < j-1 && b.charAt(startB)=='0') startB++;
                int cmp = Integer.compare(i-startA, j-startB);
                if (cmp == 0) cmp = a.substring(startA,i).compareTo(b.substring(startB,j));
                if (cmp != 0) return cmp;
            } else {
                if (x != y) return x-y;
                i++; j++;
            }
        }
        return Integer.compare(a.length()-i,b.length()-j);
    }

    int size() { return pdf == null ? images.size() : pdf.getPageCount(); }

    Bitmap read(int index) throws IOException {
        if (pdf != null) {
            try (PdfRenderer.Page page = pdf.openPage(index)) {
                double scale = 2400.0 / Math.max(page.getWidth(),page.getHeight());
                Bitmap result = Bitmap.createBitmap(Math.max(1,(int)(page.getWidth()*scale)),
                        Math.max(1,(int)(page.getHeight()*scale)), Bitmap.Config.ARGB_8888);
                result.eraseColor(Color.WHITE);
                page.render(result,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return result;
            }
        }
        ZipEntry entry = images.get(index);
        if (entry.getSize() > 128L*1024*1024) throw new IOException("Imagen demasiado grande.");
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inJustDecodeBounds = true;
        try (InputStream in = zip.getInputStream(entry)) { BitmapFactory.decodeStream(in,null,opt); }
        opt.inSampleSize = 1;
        while (Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize > 3000) opt.inSampleSize *= 2;
        opt.inJustDecodeBounds = false;
        try (InputStream in = zip.getInputStream(entry)) {
            Bitmap bitmap = BitmapFactory.decodeStream(in,null,opt);
            if (bitmap == null) throw new IOException("La imagen de esta página está dañada.");
            return bitmap;
        }
    }

    public void close() throws IOException {
        if (pdf != null) pdf.close();
        if (zip != null) zip.close();
    }
}
