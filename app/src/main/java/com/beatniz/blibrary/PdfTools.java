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
  final PdfHistory history;

  PdfTools(Reader reader) {
    r = reader;
    a = r.a;
    history = new PdfHistory(a.getCacheDir());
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
    a.cancellable(
        () -> {
          File f = File.createTempFile("pdf-", ".tmp", a.getFilesDir());
          File before = null;
          try {
            before = history.snapshot(source(id));
            try (PDDocument doc = PdfDocuments.open(source(id))) {
              action.edit(doc);
              doc.save(f);
            }
            Operation.check();
            if (!f.renameTo(draft(id))) throw new UiException("No se pudo guardar el borrador.");
            history.commit(id, before);
            before = null;
          } finally {
            if (before != null) before.delete();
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
      a.t("Ver borrador"),
      a.t("Buscar texto"),
      a.t("Copiar texto de página"),
      a.t("Seleccionar texto"),
      a.t("Índice"),
      a.t("Resaltar área"),
      a.t("Añadir nota"),
      a.t("Dibujar firma"),
      a.t("Anotaciones"),
      a.t("Girar 90°"),
      a.t("Mover página"),
      a.t("Eliminar página"),
      a.t("Guardar copia PDF"),
      a.t("Imprimir"),
      a.t("Descartar borrador"),
      a.t("Volver al original"),
      a.t("Insertar páginas de otro PDF"),
      a.t("Insertar página en blanco"),
      a.t("Exportar páginas PDF"),
      a.t("Organizar páginas"),
      a.t("Recortar o dividir páginas"),
      a.t("Deshacer"),
      a.t("Rehacer"),
      a.t("Reconocer texto (OCR)"),
      a.t("Cuadro de texto PDF"),
      a.t("Rellenar formulario")
    };
    a.menu(
        a.t("Editor PDF · Pág. %1$d", r.index + 1),
        items,
        i -> {
          int pg = r.index;
          switch (i) {
            case 24:
              new PdfText(this).open();
              break;
            case 25:
              new PdfForms(this).open();
              break;
            case 23:
              new PdfOcr(this).dialog();
              break;
            case 19:
              new PdfOrganiser(this).select();
              break;
            case 20:
              new PdfOrganiser(this).cropDialog();
              break;
            case 21:
            case 22:
              String id = r.id;
              a.job(
                  () -> history.restore(id, source(id), draft(id), i == 22),
                  ok -> {
                    if (ok) r.show(id, pg);
                    else
                      a.notice(
                          a.t(
                              i == 22
                                  ? "No hay cambios para rehacer."
                                  : "No hay cambios para deshacer."));
                  });
              break;
            case 7:
              new PdfSignature(this).open();
              break;
            case 0:
              r.show(r.id, pg);
              break;
            case 1:
              a.ask(a.t("Buscar en el PDF"), "", this::search);
              break;
            case 2:
              a.job(
                  () -> {
                    try (PDDocument d = PdfDocuments.open(source(r.id))) {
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
            case 8:
              annotations(pg);
              break;
            case 9:
              edit(
                  d -> {
                    PDPage p = d.getPage(pg);
                    p.setRotation((p.getRotation() + 90) % 360);
                  },
                  pg);
              break;
            case 10:
              a.ask(
                  a.t("Mover a página"),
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
                      a.notice(a.t("Página fuera de rango."));
                    }
                  });
              break;
            case 11:
              if (r.count < 2) {
                a.notice(a.t("El documento debe conservar una página."));
                break;
              }
              a.confirm(
                  a.t("¿Retirar esta página del borrador?"), () -> edit(d -> d.removePage(pg), pg));
              break;
            case 12:
              a.files.export(
                  a.t("Edición.pdf"),
                  "application/pdf",
                  f -> {
                    try (InputStream in = new FileInputStream(source(r.id));
                        OutputStream out = new FileOutputStream(f)) {
                      Transfers.copy(in, out);
                    }
                  });
              break;
            case 13:
              print();
              break;
            case 14:
              a.confirm(
                  a.t("¿Descartar las ediciones de este PDF?"),
                  () -> {
                    File file = draft(r.id);
                    if (file.exists() && !file.delete()) {
                      a.notice(a.t("No se pudo descartar."));
                      return;
                    }
                    history.clear(r.id);
                    r.show(r.id, pg);
                  });
              break;
            case 16:
              insertPages();
              break;
            case 17:
              edit(d -> PdfPages.blank(d, pg), pg + 1);
              break;
            case 18:
              String book = r.id;
              int count = r.count;
              a.ask(
                  a.t("Páginas (ejemplo: 1,3-5)"),
                  "" + (pg + 1),
                  value -> {
                    try {
                      int[] selected = PdfPages.range(value, count);
                      a.files.export(
                          a.t("Edición.pdf"),
                          "application/pdf",
                          f -> PdfPages.export(source(book), f, selected));
                    } catch (Exception error) {
                      a.fail(error);
                    }
                  });
              break;
            case 15:
              active = null;
              r.show(r.id, pg);
              break;
          }
        });
  }

  void insertPages() {
    List<String> books = new ArrayList<>();
    for (String id : a.collection.ids())
      if (id.endsWith(".pdf") && a.file(id).isFile() && !id.equals(r.id)) books.add(id);
    if (books.isEmpty()) {
      a.notice(a.t("Añade otro PDF a la biblioteca para insertar sus páginas."));
      return;
    }
    String[] titles = new String[books.size()];
    for (int i = 0; i < titles.length; i++) titles[i] = a.title(books.get(i));
    a.menu(
        a.t("Insertar páginas de otro PDF"),
        titles,
        chosen -> {
          File input = a.file(books.get(chosen));
          a.job(
              () -> {
                try (PDDocument doc = PdfDocuments.open(input)) {
                  return doc.getNumberOfPages();
                }
              },
              count -> {
                a.ask(
                    a.t("Páginas (ejemplo: 1,3-5)"),
                    "1-" + count,
                    value -> {
                      try {
                        int[] selected = PdfPages.range(value, count);
                        a.ask(
                            a.t("Insertar antes de la página (1–%1$d)", r.count + 1),
                            "" + (r.index + 1),
                            number -> {
                              try {
                                int position = Integer.parseInt(number) - 1;
                                if (position < 0 || position > r.count)
                                  throw new UiException("Página fuera de rango.");
                                edit(
                                    doc -> {
                                      try (PDDocument other = PdfDocuments.open(input)) {
                                        PdfPages.insert(doc, other, selected, position);
                                      }
                                    },
                                    position);
                              } catch (Exception error) {
                                a.fail(error);
                              }
                            });
                      } catch (Exception error) {
                        a.fail(error);
                      }
                    });
              });
        });
  }

  void clipboard(String value) {
    if (value.trim().isEmpty()) {
      a.notice(a.t("La selección no contiene texto."));
      return;
    }
    android.content.ClipboardManager cm =
        (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
    cm.setPrimaryClip(ClipData.newPlainText("B-Library", value));
    a.notice(a.t("Texto copiado."));
  }

  static String text(PDDocument doc, int pg) throws IOException {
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
            try (PDDocument doc = PdfDocuments.open(source(book))) {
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
            a.notice(a.t("Sin coincidencias."));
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
    a.equal(bar, a.button(a.t("Siguiente ›"), () -> selectHit(selected + 1)));
    a.equal(
        bar,
        a.button(
            a.t("Cerrar"),
            () -> {
              matches.clear();
              r.show(book, page);
            }));
  }

  void outline() {
    a.job(
        () -> {
          Map<String, Integer> chapters = new LinkedHashMap<>();
          try (PDDocument d = PdfDocuments.open(source(r.id))) {
            PDDocumentOutline root = d.getDocumentCatalog().getDocumentOutline();
            if (root != null) chapters(d, root, chapters, 0);
          }
          return chapters;
        },
        m -> {
          if (m.isEmpty()) {
            a.notice(a.t("Este PDF no tiene índice."));
            return;
          }
          String[] names = m.keySet().toArray(new String[0]);
          a.menu(a.t("Índice"), names, i -> r.show(r.id, m.get(names[i])));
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
    r.toolHint(
        a.t(mode)
            + "\n"
            + (mode.equals("Nota")
                ? a.t("Toca el lugar de la nota")
                : a.t("Arrastra sobre el pasaje")));
    r.view.previewMode = null;

    r.view.tool =
        (x, y, xx, yy, color) -> {
          r.view.tool = null;
          r.toolHint(null);
          if (mode.equals("Seleccionar")) {
            a.job(
                () -> {
                  try (PDDocument d = PdfDocuments.open(source(r.id))) {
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
          if (mode.equals("Nota")) a.ask(a.t("Texto de la nota"), "", apply);
          else apply.accept("");
        };
  }

  String annotationName(String kind) {
    if (kind.equals("Text")) return a.t("Nota");
    if (kind.equals("Highlight")) return a.t("Resaltar");
    return kind;
  }

  void annotations(int pg) {
    a.job(
        () -> {
          List<String> list = new ArrayList<>();
          try (PDDocument d = PdfDocuments.open(source(r.id))) {
            for (PDAnnotation ann : d.getPage(pg).getAnnotations())
              list.add(
                  ann.getCOSObject().containsKey(PdfSignature.KEY)
                      ? a.t("Firma")
                      : annotationName(ann.getSubtype())
                          + "  "
                          + (ann.getContents() == null ? "" : ann.getContents()));
          }
          return list;
        },
        list -> {
          if (list.isEmpty()) {
            a.notice(a.t("Sin anotaciones en esta página."));
            return;
          }
          a.menu(a.t("Anotaciones"), list.toArray(new String[0]), i -> annotationActions(pg, i));
        });
  }

  void annotationActions(int pg, int index) {
    Runnable remove =
        () ->
            a.confirm(
                a.t("¿Quitar esta anotación del borrador?"),
                () -> edit(d -> PdfSignature.remove(d.getPage(pg), index), pg));
    a.job(
        () -> {
          try (PDDocument doc = PdfDocuments.open(source(r.id))) {
            com.tom_roush.pdfbox.cos.COSDictionary record =
                doc.getPage(pg).getAnnotations().get(index).getCOSObject();
            if (record.containsKey(PdfText.KEY)) {
              String value = record.getString(PdfText.KEY);
              if (value.length() > 100000)
                throw new UiException("Archivo de metadatos demasiado grande.");
              return "TEXT:" + value;
            }
            return doc.getPage(pg)
                .getAnnotations()
                .get(index)
                .getCOSObject()
                .getString(PdfSignature.KEY, "");
          }
        },
        json -> {
          if (json.startsWith("TEXT:")) {
            a.menu(
                a.t("Cuadro de texto PDF"),
                new String[] {a.t("Editar texto"), a.t("Quitar")},
                choice -> {
                  if (choice == 1) {
                    remove.run();
                    return;
                  }
                  try {
                    PdfText text = new PdfText(this);
                    text.replacing = index;
                    text.data = new org.json.JSONObject(json.substring(5));
                    text.open();
                  } catch (Exception error) {
                    a.fail(error);
                  }
                });
            return;
          }
          if (json.isEmpty()) {
            remove.run();
            return;
          }
          a.menu(
              a.t("Firma"),
              new String[] {a.t("Editar firma"), a.t("Borrar firma")},
              choice -> {
                if (choice == 1) {
                  remove.run();
                  return;
                }
                try {
                  PdfSignature signature = new PdfSignature(this);
                  signature.load(json, index);
                  signature.open();
                } catch (Exception error) {
                  a.fail(error);
                }
              });
        });
  }

  void print() {
    File input = source(r.id);
    String title = a.title(r.id);
    a.job(
        () -> {
          File snapshot = File.createTempFile("print-", ".pdf", a.getCacheDir());
          try {
            try (InputStream in = new FileInputStream(input);
                OutputStream out = new FileOutputStream(snapshot)) {
              Transfers.copy(in, out);
            }
            try (PDDocument doc = PdfDocuments.open(snapshot)) {
              return new PdfPrintAdapter(a, snapshot, doc.getNumberOfPages());
            }
          } catch (Exception error) {
            snapshot.delete();
            throw error;
          }
        },
        adapter -> {
          try {
            PrintManager manager = (PrintManager) a.getSystemService(Context.PRINT_SERVICE);
            manager.print(title, adapter, null);
          } catch (RuntimeException error) {
            adapter.onFinish();
            a.fail(error);
          }
        });
  }
}
