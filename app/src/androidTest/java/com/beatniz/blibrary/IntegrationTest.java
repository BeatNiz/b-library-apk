package com.beatniz.blibrary;

import static org.junit.Assert.*;

import android.graphics.*;
import android.net.Uri;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.common.*;
import com.tom_roush.pdfbox.pdmodel.font.*;
import com.tom_roush.pdfbox.pdmodel.interactive.form.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import org.junit.*;

public class IntegrationTest extends AuditTest {
  @Test
  public void newFormatsMetadataAndSecureXml() throws Exception {
    for (String ext : new String[] {"epub", "fb2", "txt", "cbt", "cb7"}) {
      File file = fixture("integration/sample." + ext, "fixture." + ext);
      Uri uri = Uri.fromFile(file);
      a.files.importOne(uri, "Sample." + ext, "", "");
      String id = UUID.nameUUIDFromBytes(uri.toString().getBytes("UTF-8")) + "." + ext;
      assertEquals(file.length(), a.file(id).length());
      try (Pages pages = new Pages(a.file(id), false)) {
        assertTrue(pages.size() > 0);
        Bitmap image = pages.read(0);
        assertTrue(image.getWidth() > 100);
        if (ext.equals("cbt") || ext.equals("cb7"))
          assertEquals(0xff0bb27b, image.getPixel(image.getWidth() / 2, image.getHeight() / 2));
        image.recycle();
        if (BookFormats.ebook(id)) assertTrue(pages.size() > 1);
      }
      if (ext.equals("epub")) {
        assertEquals("Astro Ebook", a.title(id));
        assertEquals("BeatNiz", a.get("authors", id));
        try (PDDocument doc = PdfDocuments.open(BookFormats.readable(a.file(id)))) {
          assertTrue(PdfTools.text(doc, 0).contains("ASTRO LIBRARY"));
        }
        try (Pages pages = new Pages(a.file(id), true)) {
          Bitmap image = pages.read(0);
          boolean green = false;
          for (int y = 0; y < image.getHeight(); y += 10)
            for (int x = 0; x < image.getWidth(); x += 10)
              if (image.getPixel(x, y) == 0xff0bb27b) green = true;
          assertTrue("EPUB illustration remains visible", green);
          image.recycle();
        }
      }
      if (ext.equals("fb2")) assertEquals("Beat Niz", a.get("authors", id));
      if (ext.equals("cbt") || ext.equals("cb7")) {
        assertEquals("BeatNiz", a.get("authors", id));
        assertEquals("Manga", a.get("type", id));
      }
      read(id, 0);
    }
    for (String xml :
        new String[] {
          "<!DOCTYPE root [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><root>&x;</root>",
          "<!DOCTYPE root [<!ENTITY x 'aaaa'><!ENTITY y '&x;&x;'>]><root>&y;</root>"
        })
      try {
        BookXml.parse(xml.getBytes(StandardCharsets.UTF_8));
        fail("Entities accepted");
      } catch (IOException expected) {
      }
    assertEquals("", BookXml.member("OPS/chapter.xhtml", "../../outside"));
    assertEquals("", BookXml.member("OPS/chapter.xhtml", "https://example.com/a"));
    assertEquals("OPS/image one.png", BookXml.member("OPS/chapter.xhtml", "image%20one.png"));
  }

  @Test
  public void smartCollectionsBackupV6AndRecommendation() throws Exception {
    String first = pdf("Volume1.pdf"), second = pdf("Volume2.pdf"), third = pdf("Volume3.pdf");
    a.shelf
        .edit()
        .putString("series." + first, "Astro")
        .putString("series." + second, "Astro")
        .putString("series." + third, "Astro")
        .putString("authors." + third, "BeatNiz")
        .putString("publisher." + third, "Astro Press")
        .putString("volume." + first, "1")
        .putString("volume." + second, "2")
        .putString("volume." + third, "3")
        .putString("state." + first, "Terminado")
        .putString("state." + second, "Terminado")
        .putLong("completed." + second, 1500)
        .putBoolean("fav." + third, true)
        .commit();
    assertEquals(third, a.collection.recommended());
    JSONObject rule =
        new JSONObject()
            .put("series", "astro")
            .put("authors", "BeatNiz")
            .put("publisher", "Astro Press")
            .put("favorite", true)
            .put("format", "PDF")
            .put("state", "Todos");
    a.collection.smart.criteria = rule;
    assertTrue(a.collection.smart.matches(third));
    assertFalse(a.collection.smart.matches(first));
    a.shelf
        .edit()
        .putString("smartCollections", new JSONObject().put("Favoritas", rule).toString())
        .commit();
    File backup = new File(output, "native-v6.blibrary");
    LibraryData.backup(a, backup);
    JSONObject data = new JSONObject(LibraryData.json(a, Uri.fromFile(backup)));
    assertEquals(6, data.getInt("version"));
    assertEquals(
        9, data.getJSONObject("tables").getJSONArray("smart_collections").getJSONArray(0).length());
    a.shelf.edit().remove("smartCollections").commit();
    LibraryData.restore(a, Uri.fromFile(backup), true);
    assertEquals(
        "Astro Press",
        a.collection.smart.saved().getJSONObject("Favoritas").getString("publisher"));
    assertEquals(1500, a.shelf.getLong("completed." + second, 0));
    main(() -> a.collection.smart.edit("", rule, true));
    input("Native collection");
    click("Guardar");
    assertTrue(a.collection.smart.saved().has("Native collection"));
  }

  @Test
  public void pdfBulkCropHistoryAndEditableText() throws Exception {
    String id = pdf("Crop.pdf");
    read(id, 0);
    a.reader.pe.active = id;
    long original = a.file(id).length();
    File saved = new File(output, "crop-text.pdf");
    try (PDDocument doc = PdfDocuments.open(a.file(id))) {
      PdfOrganiser tool = new PdfOrganiser(a.reader.pe);
      PDPage page = doc.getPage(0);
      page.setRotation(90);
      PDRectangle before = page.getCropBox();
      tool.crop(doc, new int[] {0}, new float[] {.1f, .1f, .1f, .1f, .5f}, false, false);
      assertEquals(before.getWidth() * .8f, doc.getPage(0).getCropBox().getWidth(), .1);
      int count = doc.getNumberOfPages();
      tool.crop(doc, new int[] {0}, new float[] {0, 0, 0, 0, .5f}, true, true);
      assertEquals(count + 1, doc.getNumberOfPages());
      PdfOrganiser.move(doc, new int[] {0, 1}, doc.getNumberOfPages() - 2);
      JSONObject text =
          new JSONObject()
              .put("text", "ASTRO TEXT 日本語 Русский")
              .put("size", 26)
              .put("color", "#0000ff")
              .put("align", 0)
              .put("box", new JSONArray().put(.1).put(.2).put(.9).put(.6));
      PDPage target = doc.getPage(0);
      target.getAnnotations().add(new PdfText(a.reader.pe).annotation(doc, target, text));
      doc.save(saved);
    }
    try (PDDocument reopened = PdfDocuments.open(saved)) {
      assertTrue(PdfTools.text(reopened, 0).contains("ASTRO TEXT"));
      assertTrue(PdfTools.text(reopened, 0).contains("Русский"));
      PdfSignature.remove(reopened.getPage(0), reopened.getPage(0).getAnnotations().size() - 1);
      assertFalse(PdfTools.text(reopened, 0).contains("ASTRO TEXT"));
    }
    PdfHistory history = a.reader.pe.history;
    File before = history.snapshot(a.file(id));
    history.commit(id, before);
    File draft = a.reader.pe.draft(id);
    try (InputStream in = new FileInputStream(saved);
        OutputStream out = new FileOutputStream(draft)) {
      Transfers.copy(in, out);
    }
    assertTrue(history.restore(id, draft, draft, false));
    assertEquals(original, draft.length());
    assertTrue(history.restore(id, draft, draft, true));
    assertEquals(saved.length(), draft.length());
    assertEquals(original, a.file(id).length());
    main(() -> new PdfOrganiser(a.reader.pe).cropDialog());
    screenshot("pdf-crop-preview");
    click("Cancelar");
  }

  @Test
  public void ocrOfflineInvisibleUnicodeAndFormFields() throws Exception {
    File scan = new File(a.getCacheDir(), "scan.pdf");
    android.graphics.pdf.PdfDocument nativeDoc = new android.graphics.pdf.PdfDocument();
    android.graphics.pdf.PdfDocument.Page page =
        nativeDoc.startPage(
            new android.graphics.pdf.PdfDocument.PageInfo.Builder(640, 900, 1).create());
    Bitmap image = Bitmap.createBitmap(640, 900, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(image);
    canvas.drawColor(Color.WHITE);
    Paint paint = new Paint(3);
    paint.setColor(Color.BLACK);
    paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
    paint.setTextSize(45);
    canvas.drawText("HELLO ANDROID", 40, 150, paint);
    canvas.drawText("LIBRARY READING", 40, 240, paint);
    page.getCanvas().drawBitmap(image, 0, 0, null);
    nativeDoc.finishPage(page);
    try (OutputStream out = new FileOutputStream(scan)) {
      nativeDoc.writeTo(out);
    }
    nativeDoc.close();
    image.recycle();
    a.files.importOne(Uri.fromFile(scan), "scan.pdf", "", "");
    String id = UUID.nameUUIDFromBytes(Uri.fromFile(scan).toString().getBytes("UTF-8")) + ".pdf";
    read(id, 0);
    a.reader.pe.active = id;
    File result = new File(output, "ocr.pdf");
    try (PDDocument doc = PdfDocuments.open(a.file(id))) {
      assertEquals("", PdfTools.text(doc, 0).trim());
      PdfOcr ocr = new PdfOcr(a.reader.pe);
      ocr.recognize(doc, new int[] {0}, "eng");
      String text = PdfTools.text(doc, 0);
      assertTrue(text, text.contains("HELLO"));
      assertTrue(text, text.contains("ANDROID"));
      ocr.insert(
          doc,
          doc.getPage(0),
          Arrays.asList(new PdfOcr.Word("日本語 Русский", new RectF(.1f, .5f, .7f, .6f))));
      doc.save(result);
    }
    try (PDDocument doc = PdfDocuments.open(result)) {
      String text = PdfTools.text(doc, 0);
      assertTrue(text, text.contains("日本語"));
      assertTrue(text, text.contains("Русский"));
    }
    try (Pages before = new Pages(scan, true);
        Pages after = new Pages(result, true)) {
      Bitmap b = before.read(0), c = after.read(0);
      assertTrue("OCR must not alter visible page pixels", b.sameAs(c));
      b.recycle();
      c.recycle();
    }
    try (PDDocument doc = new PDDocument()) {
      PDPage pp = new PDPage();
      doc.addPage(pp);
      PDAcroForm form = new PDAcroForm(doc);
      doc.getDocumentCatalog().setAcroForm(form);
      PDResources res = new PDResources();
      res.put(com.tom_roush.pdfbox.cos.COSName.getPDFName("Helv"), PDType1Font.HELVETICA);
      form.setDefaultResources(res);
      form.setDefaultAppearance("/Helv 12 Tf 0 g");
      PDTextField field = new PDTextField(form);
      field.setPartialName("Name");
      field.getWidgets().get(0).setRectangle(new PDRectangle(20, 500, 200, 50));
      field.getWidgets().get(0).setPage(pp);
      pp.getAnnotations().add(field.getWidgets().get(0));
      form.getFields().add(field);
      field.setValue("BeatNiz");
      File filled = new File(output, "form.pdf");
      doc.save(filled);
      try (PDDocument check = PdfDocuments.open(filled)) {
        assertEquals(
            "BeatNiz",
            check.getDocumentCatalog().getAcroForm().getField("Name").getValueAsString());
      }
    }
  }

  @Test
  public void letteringStylesScriptAndV3RoundTrip() throws Exception {
    String id = pdf("Script.pdf");
    read(id, 0);
    Workshop w = a.reader.ht;
    JSONArray list = new JSONArray();
    JSONObject definition = WorkshopText.defaults().getJSONObject("dialogue");
    for (int i = 0; i < 3; i++) {
      JSONObject layer =
          new JSONObject(definition.toString())
              .put("kind", "text")
              .put("text", "Line " + i)
              .put(
                  "rect",
                  new JSONArray().put(i == 1 ? 300 : 30).put(i == 2 ? 400 : 30).put(200).put(100))
              .put("style", "dialogue")
              .put("reviewed", true)
              .put("auto_fit", true);
      list.put(layer);
    }
    JSONObject all = new JSONObject().put("0", list);
    main(() -> w.store(all));
    assertEquals(Arrays.asList(1, 0, 2), WorkshopScript.order(list, "rtl"));
    definition.put("size", 48).put("outline", 2);
    new WorkshopText(w).applyStyle("dialogue", definition);
    assertEquals(48, w.layers().getJSONArray("0").getJSONObject(1).getInt("size"));
    assertTrue(w.history(false));
    assertEquals(36, w.layers().getJSONArray("0").getJSONObject(1).getInt("size"));
    assertTrue(w.history(true));
    JSONObject project = w.projectData();
    assertEquals(3, project.getInt("version"));
    w.validateProject(project);
    File out = new File(output, "native-v3.bht");
    w.saveProject(out);
    assertEquals(
        48,
        new JSONObject(LibraryData.json(a, Uri.fromFile(out)))
            .getJSONObject("styles")
            .getJSONObject("dialogue")
            .getInt("size"));
    main(() -> new WorkshopScript(w).show());
    screenshot("translation-script");
    click("1. ✓ Line 0");
    click("Editar texto");
    input("Edited line");
    click("Guardar");
    assertFalse(w.layers().getJSONArray("0").getJSONObject(0).getBoolean("reviewed"));
    assertEquals("Edited line", w.layers().getJSONArray("0").getJSONObject(0).getString("text"));
  }

  @Test
  public void nativePdfTextFormAndUndoFlow() throws Exception {
    String id = pdf("Native-text.pdf");
    read(id, 0);
    a.reader.pe.active = id;
    main(() -> new PdfText(a.reader.pe).open());
    input("Editable Android text");
    click("Colocar texto");
    main(() -> a.reader.view.tool.point(.1f, .3f, .9f, .6f, Color.BLACK));
    waitFor(() -> a.reader.view.signaturePreview != null);
    screenshot("pdf-text-preview");
    click("Aplicar");
    waitFor(() -> a.reader.pe.draft(id).exists() && a.reader.view.page != null);
    MainActivity.worker.submit(() -> {}).get(20, java.util.concurrent.TimeUnit.SECONDS);
    try (PDDocument doc = PdfDocuments.open(a.reader.pe.source(id))) {
      assertTrue(PdfTools.text(doc, 0).contains("Editable Android text"));
    }
    main(() -> a.reader.pe.menu());
    click("Deshacer");
    MainActivity.worker.submit(() -> {}).get(20, java.util.concurrent.TimeUnit.SECONDS);
    try (PDDocument doc = PdfDocuments.open(a.reader.pe.source(id))) {
      assertFalse(PdfTools.text(doc, 0).contains("Editable Android text"));
    }
    main(() -> a.reader.pe.menu());
    click("Rehacer");
    MainActivity.worker.submit(() -> {}).get(20, java.util.concurrent.TimeUnit.SECONDS);
    try (PDDocument doc = PdfDocuments.open(a.reader.pe.source(id))) {
      assertTrue(PdfTools.text(doc, 0).contains("Editable Android text"));
    }
    File formFile = new File(a.getCacheDir(), "native-form.pdf");
    try (PDDocument doc = new PDDocument()) {
      PDPage pp = new PDPage();
      doc.addPage(pp);
      PDAcroForm form = new PDAcroForm(doc);
      doc.getDocumentCatalog().setAcroForm(form);
      PDResources res = new PDResources();
      res.put(com.tom_roush.pdfbox.cos.COSName.getPDFName("Helv"), PDType1Font.HELVETICA);
      form.setDefaultResources(res);
      form.setDefaultAppearance("/Helv 16 Tf 0 g");
      PDTextField field = new PDTextField(form);
      field.setPartialName("Author");
      field.getWidgets().get(0).setRectangle(new PDRectangle(50, 500, 300, 50));
      field.getWidgets().get(0).setPage(pp);
      pp.getAnnotations().add(field.getWidgets().get(0));
      form.getFields().add(field);
      field.setValue("Initial");
      doc.save(formFile);
    }
    a.files.importOne(Uri.fromFile(formFile), "native-form.pdf", "", "");
    String formId =
        UUID.nameUUIDFromBytes(Uri.fromFile(formFile).toString().getBytes("UTF-8")) + ".pdf";
    read(formId, 0);
    a.reader.pe.active = formId;
    main(() -> new PdfForms(a.reader.pe).open());
    click("Author · Initial");
    input("BeatNiz Android");
    click("Aceptar");
    waitFor(() -> a.reader.pe.draft(formId).exists());
    MainActivity.worker.submit(() -> {}).get(20, java.util.concurrent.TimeUnit.SECONDS);
    try (PDDocument doc = PdfDocuments.open(a.reader.pe.source(formId))) {
      assertEquals(
          "BeatNiz Android",
          doc.getDocumentCatalog().getAcroForm().getField("Author").getValueAsString());
    }
    try (Pages before = new Pages(a.file(formId), true);
        Pages after = new Pages(a.reader.pe.source(formId), true)) {
      Bitmap b = before.read(0), c = after.read(0);
      assertFalse("Filled form visible in Android renderer", b.sameAs(c));
      b.recycle();
      c.recycle();
    }
    screenshot("pdf-filled-form");
  }

  @Test
  public void cancelledOcrKeepsOriginalAndAllLanguagesInitialise() throws Exception {
    String id = pdf("Cancel.pdf");
    read(id, 0);
    a.reader.pe.active = id;
    android.os.CancellationSignal signal = new android.os.CancellationSignal();
    signal.cancel();
    Operation.current.set(signal);
    try (PDDocument doc = PdfDocuments.open(a.file(id))) {
      try {
        new PdfOcr(a.reader.pe).recognize(doc, new int[] {0}, "spa");
        fail("Cancelled OCR ran");
      } catch (android.os.OperationCanceledException expected) {
      }
    } finally {
      Operation.current.remove();
    }
    assertFalse(a.reader.pe.draft(id).exists());
    File home = new File(a.getFilesDir(), "ocr"), data = new File(home, "tessdata");
    data.mkdirs();
    for (String lang : PdfOcr.LANG) {
      File model = new File(data, lang + ".traineddata");
      try (InputStream in = a.getAssets().open("tessdata/" + model.getName());
          OutputStream out = new FileOutputStream(model)) {
        Transfers.copy(in, out);
      }
      com.googlecode.tesseract.android.TessBaseAPI tess =
          new com.googlecode.tesseract.android.TessBaseAPI();
      try {
        assertTrue(lang, tess.init(home.getPath(), lang));
      } finally {
        tess.recycle();
      }
    }
  }

  @Test
  public void openWithIntentImportsAndResumesWithoutDuplicates() throws Exception {
    android.content.ContentResolver resolver = a.getContentResolver();
    String parent = UUID.randomUUID().toString();
    Uri destination =
        android.provider.DocumentsContract.buildDocumentUri(
            MoveTestProvider.AUTHORITY, parent + "/source");
    Uri uri =
        android.provider.DocumentsContract.createDocument(
            resolver, destination, "application/pdf", "External.pdf");
    File file = fixture("print-inherited.pdf", "external-fixture.pdf");
    try (InputStream in = new FileInputStream(file);
        OutputStream out = resolver.openOutputStream(uri)) {
      Transfers.copy(in, out);
    }
    android.content.Intent view =
        new android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/pdf")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
    assertFalse(
        a.getPackageManager()
            .queryIntentActivities(view, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            .isEmpty());
    main(() -> a.onNewIntent(view));
    waitFor(() -> a.current != null && a.reader.view != null && a.reader.view.page != null);
    String id = a.current;
    assertEquals(1, a.collection.ids().size());
    read(id, 1);
    main(() -> a.onNewIntent(view));
    waitFor(() -> id.equals(a.current) && a.reader.index == 1 && a.reader.view.page != null);
    assertEquals(1, a.collection.ids().size());
    assertEquals(id, a.current);
    assertFalse(IncomingDocument.accepted(Uri.parse("https://example.com/book.pdf")));
    assertFalse(IncomingDocument.accepted(Uri.fromFile(a.file(id))));
    assertFalse(IncomingDocument.accepted(Uri.parse("file:///sdcard/../../data/private.pdf")));
    screenshot("external-open-resume");
  }
}
