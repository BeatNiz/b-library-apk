package com.beatniz.blibrary;

import android.app.*;
import android.content.*;
import android.graphics.RectF;
import android.os.*;
import android.print.*;
import android.widget.*;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.graphics.color.*;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.*;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.*;
import com.tom_roush.pdfbox.text.*;
import java.io.*;
import java.util.*;

final class PdfTools {
  final Reader r;
  final MainActivity a;
  String active;

  PdfTools(Reader reader) {
    r = reader;
    a = r.a;
  }

  File draft(String id) {
    return new File(a.getFilesDir(), "draft-" + id);
  }

  File source(String id) {
    return id.equals(active) && draft(id).exists() ? draft(id) : a.file(id);
  }

  interface Edit {
    void edit(PDDocument doc) throws Exception;
  }

  void edit(Edit action, int next) {
    String id = r.id;
    matches.clear();
    a.job(
        () -> {
          File f = File.createTempFile("pdf-", ".tmp", a.getFilesDir());
          try {
            try (PDDocument doc = PDDocument.load(source(id))) {
              action.edit(doc);
              doc.save(f);
            }
            if (!f.renameTo(draft(id))) throw new IOException("No se pudo guardar el borrador.");
          } finally {
            f.delete();
          }
          return true;
        },
        ok -> r.show(id, next));
  }

  void menu() {
    boolean entering = !r.id.equals(active);
    active = r.id;
    if (r.flag("spread") || entering) {
      a.shelf.edit().putBoolean("spread." + r.id, false).apply();
      r.show(r.id, r.index, this::menu);
      return;
    }
    String[] items = {
      "Ver borrador",
      "Buscar texto",
      "Copiar texto de página",
      "Seleccionar texto",
      "Índice",
      "Resaltar área",
      "Añadir nota",
      "Anotaciones",
      "Girar 90°",
      "Mover página",
      "Eliminar página",
      "Guardar copia PDF",
      "Imprimir",
      "Descartar borrador",
      "Volver al original"
    };
    a.menu(
        "Editor PDF · Pág. " + (r.index + 1),
        items,
        i -> {
          int pg = r.index;
          switch (i) {
            case 0:
              r.show(r.id, pg);
              break;
            case 1:
              a.ask("Buscar en el PDF", "", this::search);
              break;
            case 2:
              a.job(
                  () -> {
                    try (PDDocument d = PDDocument.load(source(r.id))) {
                      return text(d, pg);
                    }
                  },
                  this::clipboard);
              break;
            case 3:
              area("Seleccionar", pg);
              break;
            case 4:
              outline();
              break;
            case 5:
              area("Resaltar", pg);
              break;
            case 6:
              area("Nota", pg);
              break;
            case 7:
              annotations(pg);
              break;
            case 8:
              edit(
                  d -> {
                    PDPage p = d.getPage(pg);
                    p.setRotation((p.getRotation() + 90) % 360);
                  },
                  pg);
              break;
            case 9:
              a.ask(
                  "Mover a página",
                  "" + (pg + 1),
                  s -> {
                    try {
                      int to = Integer.parseInt(s) - 1;
                      if (to < 0 || to >= r.count) throw new NumberFormatException();
                      if (to != pg)
                        edit(
                            d -> {
                              PDPage p = d.getPage(pg), anchor = d.getPage(to);
                              d.getPages().remove(pg);
                              if (to > pg) d.getPages().insertAfter(p, anchor);
                              else d.getPages().insertBefore(p, anchor);
                            },
                            to);
                    } catch (NumberFormatException e) {
                      a.notice("Página fuera de rango.");
                    }
                  });
              break;
            case 10:
              if (r.count < 2) {
                a.notice("El documento debe conservar una página.");
                break;
              }
              a.confirm(
                  "¿Retirar esta página del borrador?", () -> edit(d -> d.removePage(pg), pg));
              break;
            case 11:
              a.files.export(
                  "Edición.pdf",
                  "application/pdf",
                  f -> {
                    try (InputStream in = new FileInputStream(source(r.id));
                        OutputStream out = new FileOutputStream(f)) {
                      Transfers.copy(in, out);
                    }
                  });
              break;
            case 12:
              print();
              break;
            case 13:
              a.confirm(
                  "¿Descartar las ediciones de este PDF?",
                  () -> {
                    File file = draft(r.id);
                    if (file.exists() && !file.delete()) {
                      a.notice("No se pudo descartar.");
                      return;
                    }
                    r.show(r.id, pg);
                  });
              break;
            case 14:
              active = null;
              r.show(r.id, pg);
              break;
          }
        });
  }

  void clipboard(String value) {
    if (value.trim().isEmpty()) {
      a.notice("La selección no contiene texto.");
      return;
    }
    android.content.ClipboardManager cm =
        (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
    cm.setPrimaryClip(ClipData.newPlainText("B-Library", value));
    a.notice("Texto copiado.");
  }

  String text(PDDocument doc, int pg) throws IOException {
    PDFTextStripper stripper = new PDFTextStripper();
    stripper.setStartPage(pg + 1);
    stripper.setEndPage(pg + 1);
    return stripper.getText(doc);
  }

  static final class Hit {
    final int page;
    final List<RectF> bounds;

    Hit(int page, List<RectF> bounds) {
      this.page = page;
      this.bounds = bounds;
    }
  }

  List<Hit> matches = new ArrayList<>();
  String matchBook;
  int selected;

  void search(String q) {
    if (q.isEmpty()) return;
    String book = r.id;
    a.job(
        () -> {
          List<Hit> hits = new ArrayList<>();
          if (Build.VERSION.SDK_INT >= 35) {
            try (android.graphics.pdf.PdfRenderer renderer =
                new android.graphics.pdf.PdfRenderer(
                    ParcelFileDescriptor.open(source(book), ParcelFileDescriptor.MODE_READ_ONLY))) {
              for (int n = 0; n < renderer.getPageCount(); n++)
                try (android.graphics.pdf.PdfRenderer.Page page = renderer.openPage(n)) {
                  for (android.graphics.pdf.models.PageMatchBounds match : page.searchText(q)) {
                    List<RectF> boxes = new ArrayList<>();
                    for (RectF b : match.getBounds())
                      boxes.add(
                          new RectF(
                              b.left / page.getWidth(),
                              b.top / page.getHeight(),
                              b.right / page.getWidth(),
                              b.bottom / page.getHeight()));
                    hits.add(new Hit(n, boxes));
                  }
                }
            }
          } else
            try (PDDocument doc = PDDocument.load(source(book))) {
              for (int n = 0; n < doc.getNumberOfPages(); n++)
                if (CollectionScreen.fold(text(doc, n)).contains(CollectionScreen.fold(q)))
                  hits.add(new Hit(n, new ArrayList<>()));
            }
          return hits;
        },
        hits -> {
          matches = hits;
          matchBook = book;
          if (hits.isEmpty()) {
            a.notice("Sin coincidencias.");
            return;
          }
          selectHit(0);
        });
  }

  void selectHit(int i) {
    selected = (i + matches.size()) % matches.size();
    r.show(matchBook, matches.get(selected).page);
  }

  void matches(PageView image, String book, int page) {
    if (!book.equals(active)
        || !book.equals(matchBook)
        || matches.isEmpty()
        || matches.get(selected).page != page) return;
    image.highlights = matches.get(selected).bounds;
    LinearLayout bar = new LinearLayout(a);
    a.root.addView(bar);
    a.equal(
        bar, a.button("‹ " + (selected + 1) + "/" + matches.size(), () -> selectHit(selected - 1)));
    a.equal(bar, a.button("Siguiente ›", () -> selectHit(selected + 1)));
    a.equal(
        bar,
        a.button(
            "Cerrar",
            () -> {
              matches.clear();
              r.show(book, page);
            }));
  }

  void outline() {
    a.job(
        () -> {
          Map<String, Integer> chapters = new LinkedHashMap<>();
          try (PDDocument d = PDDocument.load(source(r.id))) {
            PDDocumentOutline root = d.getDocumentCatalog().getDocumentOutline();
            if (root != null) chapters(d, root, chapters, 0);
          }
          return chapters;
        },
        m -> {
          if (m.isEmpty()) {
            a.notice("Este PDF no tiene índice.");
            return;
          }
          String[] names = m.keySet().toArray(new String[0]);
          a.menu("Índice", names, i -> r.show(r.id, m.get(names[i])));
        });
  }

  void chapters(PDDocument d, PDOutlineNode parent, Map<String, Integer> chapters, int depth)
      throws IOException {
    if (depth > 32) return;
    for (PDOutlineItem item : parent.children()) {
      if (chapters.size() > 5000) return;
      PDPage p = item.findDestinationPage(d);
      if (p != null)
        chapters.put((chapters.size() + 1) + ". " + item.getTitle(), d.getPages().indexOf(p));
      chapters(d, item, chapters, depth + 1);
    }
  }

  float[] position(PDPage p, float x, float y) {
    PDRectangle b = p.getCropBox();
    float u = x, v = 1 - y;
    switch ((p.getRotation() % 360 + 360) % 360) {
      case 90:
        u = y;
        v = x;
        break;
      case 180:
        u = 1 - x;
        v = y;
        break;
      case 270:
        u = 1 - y;
        v = 1 - x;
        break;
    }
    return new float[] {
      b.getLowerLeftX() + u * b.getWidth(), b.getLowerLeftY() + v * b.getHeight()
    };
  }

  void area(String mode, int pg) {
    a.notice(mode.equals("Nota") ? "Toca el lugar de la nota." : "Arrastra sobre el pasaje.");
    r.view.tool =
        (x, y, xx, yy, color) -> {
          r.view.tool = null;
          if (mode.equals("Seleccionar")) {
            a.job(
                () -> {
                  try (PDDocument d = PDDocument.load(source(r.id))) {
                    PDPage p = d.getPage(pg);
                    PDRectangle b = p.getCropBox();
                    boolean rotated = Math.abs(p.getRotation() % 180) == 90;
                    float w = rotated ? b.getHeight() : b.getWidth(),
                        h = rotated ? b.getWidth() : b.getHeight();
                    PDFTextStripperByArea strip = new PDFTextStripperByArea();
                    strip.addRegion(
                        "selección",
                        new RectF(
                            Math.min(x, xx) * w,
                            Math.min(y, yy) * h,
                            Math.max(x, xx) * w,
                            Math.max(y, yy) * h));
                    strip.extractRegions(p);
                    return strip.getTextForRegion("selección");
                  }
                },
                this::clipboard);
            return;
          }
          MainActivity.Input apply =
              note ->
                  edit(
                      d -> {
                        PDPage p = d.getPage(pg);
                        float[] f = position(p, x, y), s = position(p, xx, yy);
                        float left = Math.min(f[0], s[0]),
                            bottom = Math.min(f[1], s[1]),
                            right = Math.max(f[0], s[0]),
                            top = Math.max(f[1], s[1]);
                        PDAnnotationMarkup ann;
                        if (mode.equals("Nota")) {
                          PDAnnotationText t = new PDAnnotationText();
                          t.setName(PDAnnotationText.NAME_NOTE);
                          t.setRectangle(new PDRectangle(f[0], f[1], 20, 20));
                          t.setContents(note);
                          ann = t;
                        } else {
                          PDAnnotationTextMarkup m =
                              new PDAnnotationTextMarkup(PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT);
                          m.setRectangle(
                              new PDRectangle(
                                  left,
                                  bottom,
                                  Math.max(1, right - left),
                                  Math.max(1, top - bottom)));
                          m.setQuadPoints(
                              new float[] {left, top, right, top, left, bottom, right, bottom});
                          ann = m;
                        }
                        ann.setColor(new PDColor(new float[] {1, .8f, .1f}, PDDeviceRGB.INSTANCE));
                        ann.setPrinted(true);
                        ann.setPage(p);
                        p.getAnnotations().add(ann);
                        ann.constructAppearances(d);
                      },
                      pg);
          if (mode.equals("Nota")) a.ask("Texto de la nota", "", apply);
          else apply.accept("");
        };
  }

  void annotations(int pg) {
    a.job(
        () -> {
          List<String> list = new ArrayList<>();
          try (PDDocument d = PDDocument.load(source(r.id))) {
            for (PDAnnotation ann : d.getPage(pg).getAnnotations())
              list.add(
                  ann.getSubtype() + "  " + (ann.getContents() == null ? "" : ann.getContents()));
          }
          return list;
        },
        list -> {
          if (list.isEmpty()) {
            a.notice("Sin anotaciones en esta página.");
            return;
          }
          a.menu(
              "Anotaciones",
              list.toArray(new String[0]),
              i ->
                  a.confirm(
                      "¿Quitar esta anotación del borrador?",
                      () -> edit(d -> d.getPage(pg).getAnnotations().remove(i), pg)));
        });
  }

  void print() {
    File input = source(r.id);
    String title = a.title(r.id);
    int total = r.count;
    PrintManager pm = (PrintManager) a.getSystemService(Context.PRINT_SERVICE);
    pm.print(
        title,
        new PrintDocumentAdapter() {
          public void onLayout(
              PrintAttributes old,
              PrintAttributes attr,
              CancellationSignal cancel,
              LayoutResultCallback cb,
              Bundle extra) {
            cb.onLayoutFinished(
                new PrintDocumentInfo.Builder("B-Library.pdf")
                    .setPageCount(total)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build(),
                true);
          }

          public void onWrite(
              PageRange[] ranges,
              ParcelFileDescriptor fd,
              CancellationSignal cancel,
              WriteResultCallback cb) {
            MainActivity.worker.execute(
                () -> {
                  try (PDDocument doc = PDDocument.load(input);
                      PDDocument out = new PDDocument();
                      OutputStream stream = new ParcelFileDescriptor.AutoCloseOutputStream(fd)) {
                    for (int n = 0; n < total; n++) {
                      if (cancel.isCanceled()) {
                        cb.onWriteCancelled();
                        return;
                      }
                      for (PageRange range : ranges)
                        if (n >= range.getStart() && n <= range.getEnd()) {
                          out.importPage(doc.getPage(n));
                          break;
                        }
                    }
                    out.save(stream);
                    cb.onWriteFinished(ranges);
                  } catch (Exception e) {
                    cb.onWriteFailed(e.getMessage());
                  }
                });
          }
        },
        null);
  }
}
