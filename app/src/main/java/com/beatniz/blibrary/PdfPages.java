package com.beatniz.blibrary;

import com.tom_roush.pdfbox.cos.*;
import com.tom_roush.pdfbox.multipdf.PDFCloneUtility;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import java.io.*;
import java.util.*;
import java.util.regex.*;

final class PdfPages {
  static int[] range(String text, int count) throws IOException {
    if (text.length() > 10000) throw new UiException("Página fuera de rango.");
    Set<Integer> pages = new LinkedHashSet<>();
    for (String block : text.split(",", -1)) {
      Matcher m = Pattern.compile("\\s*([0-9]+)(?:\\s*-\\s*([0-9]+))?\\s*").matcher(block);
      try {
        if (!m.matches()) throw new NumberFormatException();
        int first = Integer.parseInt(m.group(1)),
            last = Integer.parseInt(m.group(2) == null ? m.group(1) : m.group(2));
        if (first < 1 || first > last || last > count || last - first > 20000)
          throw new NumberFormatException();
        for (int n = first - 1; n < last; n++) {
          pages.add(n);
          if (pages.size() > 20000) throw new NumberFormatException();
        }
      } catch (NumberFormatException e) {
        throw new UiException("Página fuera de rango.");
      }
    }
    int[] result = new int[pages.size()];
    int n = 0;
    for (int page : pages) result[n++] = page;
    return result;
  }

  static void insert(PDDocument target, PDDocument source, int[] selected, int position)
      throws IOException {
    if (position < 0 || position > target.getNumberOfPages())
      throw new UiException("Página fuera de rango.");
    for (int n : selected)
      if (n < 0 || n >= source.getNumberOfPages()) throw new UiException("Página fuera de rango.");
    PDFCloneUtility clone = new PDFCloneUtility(target);
    PDPage anchor = position < target.getNumberOfPages() ? target.getPage(position) : null;
    for (int n : selected) {
      Operation.check();
      PDPage original = source.getPage(n);
      COSDictionary data = new COSDictionary(original.getCOSObject());
      data.removeItem(COSName.PARENT);
      data.removeItem(COSName.ANNOTS);
      data.setItem(COSName.MEDIA_BOX, original.getMediaBox());
      data.setItem(COSName.CROP_BOX, original.getCropBox());
      data.setInt(COSName.ROTATE, original.getRotation());
      if (original.getResources() != null) data.setItem(COSName.RESOURCES, original.getResources());
      PDPage page = new PDPage((COSDictionary) clone.cloneForNewDocument(data));
      COSArray annotations = new COSArray();
      for (com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation annotation :
          original.getAnnotations()) {
        COSDictionary copy = new COSDictionary(annotation.getCOSObject());
        copy.removeItem(COSName.P);
        COSDictionary owned = (COSDictionary) clone.cloneForNewDocument(copy);
        owned.setItem(COSName.P, page);
        annotations.add(owned);
      }
      if (annotations.size() > 0) page.getCOSObject().setItem(COSName.ANNOTS, annotations);
      if (anchor == null) target.addPage(page);
      else target.getPages().insertBefore(page, anchor);
    }
  }

  static void blank(PDDocument document, int current) {
    PDPage model = document.getPage(current);
    PDPage page = new PDPage(new PDRectangle(model.getMediaBox().getCOSArray()));
    page.setCropBox(new PDRectangle(model.getCropBox().getCOSArray()));
    page.setRotation(model.getRotation());
    document.getPages().insertAfter(page, model);
  }

  static void export(File source, File output, int[] selected) throws IOException {
    try (PDDocument input = PdfDocuments.open(source);
        PDDocument result = new PDDocument(PdfDocuments.memory(output.getParentFile()))) {
      insert(result, input, selected, 0);
      result.save(output);
    }
  }
}
