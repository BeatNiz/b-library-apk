package com.beatniz.blibrary;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;

/** Destructive catalog tests are restricted to a disposable Android emulator. */
@RunWith(AndroidJUnit4.class)
public class AuditTest {
  final Instrumentation instr = InstrumentationRegistry.getInstrumentation();
  MainActivity a;
  File output;

  interface Check {
    boolean ok() throws Exception;
  }

  void waitFor(Check check) throws Exception {
    long until = SystemClock.uptimeMillis() + 20000;
    while (SystemClock.uptimeMillis() < until) {
      if (check.ok()) return;
      SystemClock.sleep(100);
    }
    fail("La operación no terminó en 20 segundos");
  }

  void main(Runnable action) {
    instr.runOnMainSync(action);
  }

  @Before
  public void setup() throws Exception {
    Assume.assumeTrue("Solo emulador desechable", Build.FINGERPRINT.contains("sdk_gphone"));
    Context c = instr.getTargetContext();
    c.getSharedPreferences("ui", 0).edit().clear().commit();
    MainActivity.worker.submit(() -> {}).get(20, TimeUnit.SECONDS);
    File[] previous = c.getFilesDir().listFiles();
    if (previous != null) for (File file : previous) if (file.isFile()) assertTrue(file.delete());
    c.getSharedPreferences("collection", 0).edit().clear().putBoolean("tutorial", true).commit();
    a =
        (MainActivity)
            instr.startActivitySync(
                new Intent(c, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    output = new File(a.getExternalFilesDir(null), "audit");
    output.mkdirs();
    instr.waitForIdleSync();
  }

  @After
  public void finish() {
    if (a != null) main(a::finish);
  }

  File fixture(String asset, String name) throws Exception {
    File f = new File(a.getCacheDir(), name);
    try (InputStream in = instr.getContext().getAssets().open(asset);
        OutputStream out = new FileOutputStream(f)) {
      Transfers.copy(in, out);
    }
    return f;
  }

  String pdf(String name) throws Exception {
    File f = fixture("print-inherited.pdf", name);
    Uri uri = Uri.fromFile(f);
    a.files.importOne(uri, name, "", "");
    return UUID.nameUUIDFromBytes(uri.toString().getBytes("UTF-8")) + ".pdf";
  }

  void read(String id, int page) throws Exception {
    CountDownLatch ready = new CountDownLatch(1);
    main(() -> a.reader.show(id, page, ready::countDown));
    assertTrue(ready.await(20, TimeUnit.SECONDS));
    waitFor(() -> a.reader.view.getWidth() > 0 && a.reader.view.getHeight() > 0);
  }

  AccessibilityNodeInfo find(AccessibilityNodeInfo node, String text, boolean edit) {
    if (node == null) return null;
    if (edit
        ? "android.widget.EditText".contentEquals(node.getClassName())
        : text.equalsIgnoreCase(node.getText() == null ? "" : node.getText().toString()))
      return node;
    for (int i = 0; i < node.getChildCount(); i++) {
      AccessibilityNodeInfo found = find(node.getChild(i), text, edit);
      if (found != null) return found;
    }
    return null;
  }

  void click(String text) throws Exception {
    final AccessibilityNodeInfo[] hit = {null};
    waitFor(
        () -> {
          AccessibilityNodeInfo root = instr.getUiAutomation().getRootInActiveWindow();
          hit[0] = find(root, text, false);
          if (hit[0] == null) scroll(root);
          return hit[0] != null;
        });
    AccessibilityNodeInfo node = hit[0];
    while (node != null && !node.isClickable()) node = node.getParent();
    if (node != null) assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK));
    else {
      Rect bounds = new Rect();
      hit[0].getBoundsInScreen(bounds);
      assertFalse("Control sin área: " + text, bounds.isEmpty());
      long now = SystemClock.uptimeMillis();
      android.view.MotionEvent down =
          android.view.MotionEvent.obtain(now, now, 0, bounds.centerX(), bounds.centerY(), 0);
      android.view.MotionEvent up =
          android.view.MotionEvent.obtain(now, now + 60, 1, bounds.centerX(), bounds.centerY(), 0);
      assertTrue(instr.getUiAutomation().injectInputEvent(down, true));
      assertTrue(instr.getUiAutomation().injectInputEvent(up, true));
      down.recycle();
      up.recycle();
    }
    SystemClock.sleep(180);
  }

  boolean scroll(AccessibilityNodeInfo node) {
    if (node == null) return false;
    if (node.isScrollable() && node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))
      return true;
    for (int n = 0; n < node.getChildCount(); n++) if (scroll(node.getChild(n))) return true;
    return false;
  }

  void input(String value) throws Exception {
    final AccessibilityNodeInfo[] hit = {null};
    waitFor(
        () -> {
          hit[0] = find(instr.getUiAutomation().getRootInActiveWindow(), "", true);
          return hit[0] != null;
        });
    Bundle b = new Bundle();
    b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
    assertTrue(hit[0].performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b));
  }

  void menuPdf() throws Exception {
    main(() -> a.reader.pe.menu());
    waitFor(
        () -> find(instr.getUiAutomation().getRootInActiveWindow(), "Buscar texto", false) != null);
  }

  void screenshot(String name) throws Exception {
    instr.waitForIdleSync();
    SystemClock.sleep(3500);
    Bitmap b = instr.getUiAutomation().takeScreenshot();
    assertNotNull(b);
    try (OutputStream out = new FileOutputStream(new File(output, name + ".png"))) {
      b.compress(Bitmap.CompressFormat.PNG, 100, out);
    }
    b.recycle();
  }

  @Test
  public void libraryReadScenesSeriesAndDetails() throws Exception {
    String id = pdf("Crossed 002.pdf"), next = pdf("Crossed 010.pdf");
    a.files.importOne(
        Uri.fromFile(new File(a.getCacheDir(), "Crossed 002.pdf")), "Crossed 002.pdf", "", "");
    assertEquals(2, a.collection.ids().size());
    a.shelf
        .edit()
        .putString("folder." + id, "Serie")
        .putString("folder." + next, "Serie")
        .putBoolean("seriesDir.Serie", true)
        .commit();
    assertEquals(next, a.collection.next(id));
    assertTrue(CollectionScreen.matches("Cróssed 002 Especial", "especial crossed 2"));
    read(id, 0);
    assertEquals(3, a.reader.count);
    assertNotNull(a.reader.view.page);
    main(() -> a.reader.toggle("spread"));
    waitFor(() -> a.reader.view.page != null);
    read(id, 2);
    assertEquals(1, a.reader.index);
    assertEquals(2, a.reader.step);
    main(() -> a.reader.toggle("rtl"));
    waitFor(() -> a.reader.view.page != null);
    assertTrue(a.reader.flag("rtl"));
    main(() -> a.reader.thumbs());
    click("3");
    waitFor(() -> a.reader.view.page != null);
    main(() -> a.reader.mark(id, 1));
    input("Batalla");
    click("GUARDAR");
    assertTrue(a.shelf.contains("mark." + id + ".1"));
    a.shelf
        .edit()
        .putString(
            "mark." + id + ".2",
            new JSONObject().put("name", "").put("tags", "Final, Acción").toString())
        .commit();
    ScenesScreen scenes = new ScenesScreen(a, id);
    scenes.tag = "acción";
    assertEquals(1, scenes.keys().size());
    scenes.query = "Batalla";
    assertEquals(0, scenes.keys().size());
    main(() -> a.library());
    a.shelf.edit().putBoolean("details", true).commit();
    main(() -> a.collection.populate());
    assertEquals("PDF", DetailsView.value(a, id, CollectionScreen.fields.length));
    screenshot("library-details");
    main(() -> a.tutorial());
    click("Siguiente");
    click("Omitir");
    assertEquals(2, a.collection.ids().size());
    main(() -> a.organize.markFolder("Serie", false, false, true));
    assertEquals(0, a.page(id));
    assertEquals("Sin empezar", a.collection.state(id));
    main(() -> a.organize.markFolder("Serie", false, true, true));
    assertTrue(a.shelf.getLong("dirCompleted.Serie", 0) > 0);
    assertEquals("Terminado", a.collection.state(next));
    main(() -> a.organize.markFolder("Serie", true, true, false));
    assertTrue(a.collection.favoriteFolder("Serie/Sub"));
  }

  @Test
  public void pdfEditSearchAnnotationsAndSaveReopens() throws Exception {
    String id = pdf("Audit-editor.pdf");
    read(id, 0);
    menuPdf();
    click("Buscar texto");
    input("test");
    click("ACEPTAR");
    waitFor(() -> a.reader.pe.matches.size() == 3 && a.reader.view.page != null);
    assertEquals(3, a.reader.pe.matches.size());
    assertFalse(a.reader.pe.matches.get(0).bounds.isEmpty());
    menuPdf();
    click("Copiar texto de página");
    waitFor(
        () -> {
          android.content.ClipboardManager cm =
              (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
          return cm.hasPrimaryClip()
              && cm.getPrimaryClip().getItemAt(0).getText().toString().contains("test 1");
        });
    assertTrue(
        ((android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE))
            .getPrimaryClip()
            .getItemAt(0)
            .getText()
            .toString()
            .contains("test 1"));
    menuPdf();
    click("Resaltar área");
    main(() -> a.reader.view.tool.point(.08f, .1f, .8f, .25f, Color.WHITE));
    waitFor(() -> a.reader.pe.draft(id).exists() && a.reader.view.page != null);
    menuPdf();
    click("Añadir nota");
    main(() -> a.reader.view.tool.point(.4f, .5f, .4f, .5f, Color.WHITE));
    input("Nota de auditoría");
    click("ACEPTAR");
    waitFor(
        () -> {
          try (PDDocument d = PDDocument.load(a.reader.pe.draft(id))) {
            return d.getPage(0).getAnnotations().size() == 2;
          } catch (Exception e) {
            return false;
          }
        });
    menuPdf();
    click("Girar 90°");
    waitFor(
        () -> {
          try (PDDocument d = PDDocument.load(a.reader.pe.draft(id))) {
            return d.getPage(0).getRotation() == 90;
          } catch (Exception e) {
            return false;
          }
        });
    waitFor(() -> a.reader.view.page != null);
    menuPdf();
    click("Mover página");
    input("3");
    click("ACEPTAR");
    waitFor(() -> a.reader.index == 2 && a.reader.view.page != null);
    menuPdf();
    click("Eliminar página");
    click("CONTINUAR");
    waitFor(() -> a.reader.count == 2 && a.reader.view.page != null);
    File saved = new File(output, "edited.pdf");
    try (InputStream in = new FileInputStream(a.reader.pe.source(id));
        OutputStream out = new FileOutputStream(saved)) {
      Transfers.copy(in, out);
    }
    try (PDDocument d = PDDocument.load(saved)) {
      assertEquals(2, d.getNumberOfPages());
      assertTrue(a.reader.pe.text(d, 0).contains("test 2"));
      assertTrue(a.reader.pe.text(d, 1).contains("test 3"));
    }
    try (PDDocument d = PDDocument.load(a.file(id))) {
      assertEquals(3, d.getNumberOfPages());
      assertEquals(0, d.getPage(0).getRotation());
    }
    screenshot("pdf-editor");
    menuPdf();
    click("Descartar borrador");
    click("CONTINUAR");
    waitFor(() -> !a.reader.pe.draft(id).exists() && a.reader.count == 3);
  }

  @Test
  public void letteringUndoRedoProjectAndExport() throws Exception {
    String id = pdf("Audit-lettering.pdf");
    read(id, 0);
    main(() -> a.reader.ht.open());
    click("Cubrir área");
    main(() -> a.reader.view.tool.point(.1f, .1f, .4f, .3f, Color.WHITE));
    assertEquals(1, a.reader.ht.layers().getJSONArray("0").length());
    a.reader.ht.ink = Color.BLACK;
    main(() -> a.reader.ht.open());
    click("Rotular");
    main(() -> a.reader.view.tool.point(.1f, .1f, .4f, .3f, Color.WHITE));
    input("BeatNiz");
    click("Guardar");
    assertEquals(2, a.reader.ht.layers().getJSONArray("0").length());
    String initial = a.reader.ht.layers().toString();
    main(() -> a.reader.ht.open());
    click("Capas y cambios");
    click("Editar o quitar capa");
    click("2. Rotular BeatNiz");
    click("Editar texto");
    input("Astro Skull");
    click("Guardar");
    assertTrue(a.reader.ht.layers().toString().contains("Astro Skull"));
    main(() -> a.reader.ht.open());
    click("Capas y cambios");
    click("Deshacer");
    assertEquals(initial, a.reader.ht.layers().toString());
    main(() -> a.reader.ht.history(true));
    assertTrue(a.reader.ht.layers().toString().contains("Astro Skull"));
    a.reader.ht.ink = Color.GREEN;
    main(() -> a.reader.ht.draw("Pincel"));
    main(
        () -> {
          a.reader.view.stroke = Arrays.asList(new float[] {.6f, .6f}, new float[] {.8f, .8f});
          a.reader.view.tool.point(.6f, .6f, .8f, .8f, Color.WHITE);
        });
    assertEquals(3, a.reader.ht.layers().getJSONArray("0").length());
    File project = new File(output, "lettering.bht"), comic = new File(output, "lettering.cbz");
    a.reader.ht.saveProject(project);
    a.reader.ht.export(comic);
    JSONObject data = new JSONObject(LibraryData.json(a, Uri.fromFile(project)));
    a.reader.ht.validateProject(data);
    String expected = data.getJSONObject("layers").toString();
    main(() -> a.reader.ht.store(new JSONObject()));
    main(() -> a.reader.ht.load(Uri.fromFile(project)));
    click("CONTINUAR");
    waitFor(() -> a.reader.ht.layers().toString().equals(expected));
    try (Pages pages = new Pages(comic, false)) {
      assertEquals(3, pages.size());
      Bitmap b = pages.read(0);
      assertEquals(Color.GREEN, b.getPixel((int) (b.getWidth() * .7), (int) (b.getHeight() * .7)));
      b.recycle();
    }
    screenshot("lettering");
    data.getJSONObject("layers").getJSONArray("0").getJSONObject(0).put("kind", "invalid");
    try {
      a.reader.ht.validateProject(data);
      fail("Proyecto inválido aceptado");
    } catch (IOException expectedFailure) {
    }
  }

  @Test
  public void backupRestoresFoldersScenesModesAndMissingLinks() throws Exception {
    String id = pdf("Audit-backup.pdf");
    a.shelf
        .edit()
        .putString("folder." + id, "Serie/Sub")
        .putString("authors." + id, "BeatNiz")
        .putString("volume." + id, "2")
        .putBoolean("rtl." + id, true)
        .putBoolean("spread." + id, true)
        .putInt("page." + id, 1)
        .putLong("used." + id, 1234000)
        .putString(
            "mark." + id + ".1",
            new JSONObject().put("name", "Escena").put("tags", "acción").toString())
        .commit();
    a.organize.markFolder("Serie", true, true, true);
    a.organize.markFolder("Serie", false, true, true);
    a.shelf.edit().putBoolean("seriesDir.Serie/Sub", true).putInt("order." + id, 0).commit();
    File backup = new File(output, "catalog.blibrary");
    LibraryData.backup(a, backup);
    a.shelf.edit().clear().putBoolean("tutorial", true).commit();
    LibraryData.restore(a, Uri.fromFile(backup), true);
    String restored = a.collection.ids().get(0);
    assertTrue(a.shelf.getBoolean("rtl." + restored, false));
    assertTrue(a.shelf.getBoolean("spread." + restored, false));
    assertEquals(1, a.page(restored));
    assertEquals("BeatNiz", a.get("authors", restored));
    assertTrue(a.shelf.getLong("dirCompleted.Serie", 0) > 0);
    assertTrue(a.shelf.contains("mark." + restored + ".1"));
    a.files.importOne(
        Uri.fromFile(new File(a.getCacheDir(), "Audit-backup.pdf")),
        "Audit-backup.pdf",
        "",
        "",
        restored);
    assertTrue(a.file(restored).isFile());
    assertEquals(1, a.collection.ids().size());
    read(restored, 1);
    assertEquals(1, a.reader.index);
    JSONObject malformed = new JSONObject(LibraryData.json(a, Uri.fromFile(backup)));
    malformed.put("version", 99);
    File bad = new File(a.getCacheDir(), "bad.blibrary");
    try (Writer out = new FileWriter(bad)) {
      out.write(malformed.toString());
    }
    try {
      LibraryData.restore(a, Uri.fromFile(bad), true);
      fail("Versión desconocida aceptada");
    } catch (IOException expected) {
    }
    assertEquals(1, a.collection.ids().size());
  }

  @Test
  public void relinkDropsOldDraftAndRetainsMetadata() throws Exception {
    String id = pdf("Relink.pdf");
    a.shelf.edit().putString("authors." + id, "BeatNiz").putInt("page." + id, 1).commit();
    File draft = a.reader.pe.draft(id);
    try (OutputStream out = new FileOutputStream(draft)) {
      out.write(1);
    }
    File replacement = fixture("print-inherited.pdf", "Replacement.pdf");
    a.files.importOne(Uri.fromFile(replacement), "Replacement.pdf", "", "", id);
    assertFalse(draft.exists());
    assertEquals("BeatNiz", a.get("authors", id));
    assertEquals(1, a.page(id));
    a.files.importOne(Uri.fromFile(replacement), "Replacement.pdf", "", "");
    assertEquals(1, a.collection.ids().size());
    read(id, 1);
    assertEquals(1, a.reader.index);
  }

  @Test
  public void editionsKeepSameToolsAndUseTheirDefaultTheme() throws Exception {
    assertEquals(BuildConfig.PINK_FLOYD, a.prism());
    assertEquals(BuildConfig.PUEBLA, a.puebla());
    assertEquals(
        BuildConfig.PUEBLA
            ? "B-Library Puebla FC"
            : BuildConfig.PINK_FLOYD
                ? "B-Library Pink Floyd"
                : BuildConfig.COMPLETE ? "B-Library Completa" : "B-Library Astro Skull",
        a.getString(R.string.app_name));
    screenshot(
        BuildConfig.PUEBLA ? "puebla" : BuildConfig.PINK_FLOYD ? "pink-floyd" : "astro-skull");
    main(() -> a.collection.actions());
    click("Conversor de imágenes");
    click("Cerrar");
    assertTrue(a.getPackageName().startsWith("com.beatniz.blibrary"));
  }

  @Test
  public void mixedImageFormatsConvertAndHonorOrientation() throws Exception {
    ArrayList<Uri> inputs = new ArrayList<>();
    for (String ext : new String[] {"png", "jpg", "jfif", "bmp", "gif", "webp", "avif"}) {
      File image = fixture("images/page." + ext, "format." + ext);
      inputs.add(Uri.fromFile(image));
      Bitmap b = ImagePages.decode(image, image.getName(), new int[2]);
      assertEquals(120, b.getWidth());
      assertTrue(Color.red(b.getPixel(40, 40)) > 240);
      b.recycle();
    }
    File rotated = fixture("images/rotated.jpg", "rotated.jpg");
    inputs.add(Uri.fromFile(rotated));
    Bitmap oriented = ImagePages.decode(rotated, "rotated.jpg", new int[2]);
    assertEquals(80, oriented.getWidth());
    assertEquals(120, oriented.getHeight());
    oriented.recycle();
    for (String ext : new String[] {"pdf", "cbz", "cbr"}) {
      File converted = new File(output, "formats." + ext);
      a.files.writeImages(inputs, ext, converted);
      File readable = converted;
      if (ext.equals("cbr")) {
        readable = new File(a.getCacheDir(), "formats.zip");
        ComicArchive.unpack(converted, readable);
      }
      try (Pages pages = new Pages(readable, ext.equals("pdf"))) {
        assertEquals(8, pages.size());
        for (int n = 0; n < 8; n++) {
          Bitmap page = pages.read(n);
          assertTrue(Color.red(page.getPixel(page.getWidth() / 2, page.getHeight() / 2)) > 240);
          if (n == 7) assertTrue(page.getHeight() > page.getWidth());
          page.recycle();
        }
      }
    }
    File alpha = fixture("images/alpha.png", "alpha.png"), pdf = new File(output, "alpha.pdf");
    a.files.writeImages(Collections.singletonList(Uri.fromFile(alpha)), "pdf", pdf);
    try (Pages pages = new Pages(pdf, true)) {
      Bitmap page = pages.read(0);
      assertEquals(Color.WHITE, page.getPixel(10, 10));
      page.recycle();
    }
  }

  @Test
  public void centralizeSelectedFilesThenRelinkAndDeleteOriginal() throws Exception {
    android.content.ContentResolver resolver = a.getContentResolver();
    String prefix = "audit-" + UUID.randomUUID();
    Uri parent =
        android.provider.DocumentsContract.buildDocumentUri(
            MoveTestProvider.AUTHORITY, prefix + "/source");
    Uri original =
        android.provider.DocumentsContract.createDocument(
            resolver, parent, "application/pdf", "First.pdf");
    try (InputStream in = instr.getContext().getAssets().open("print-inherited.pdf");
        OutputStream out = resolver.openOutputStream(original)) {
      Transfers.copy(in, out);
    }
    a.files.importOne(original, "First.pdf", "Serie/Sub", "");
    String id = a.collection.ids().get(0), untouched = pdf("Leave.pdf");
    Uri tree =
        android.provider.DocumentsContract.buildTreeDocumentUri(
            MoveTestProvider.AUTHORITY, prefix + "/dest");
    assertEquals(1, a.organize.centralize(tree, "", true, Collections.singletonList(id)));
    Uri moved = Uri.parse(a.get("uri", id));
    assertNotEquals(original, moved);
    assertTrue(a.file(id).isFile());
    assertFalse(a.get("uri", untouched).isEmpty());
    a.files.importOne(moved, "First.pdf", "", "");
    assertEquals(2, a.collection.ids().size());
    assertEquals(1, a.organize.centralize(tree, "", true, Collections.singletonList(id)));
    assertEquals(moved.toString(), a.get("uri", id));
    main(() -> a.organize.deleteOriginals(Collections.singletonList(id)));
    click("CONTINUAR");
    waitFor(() -> a.get("uri", id).isEmpty());
    assertTrue(a.file(id).isFile());
    read(id, 0);
    assertEquals(3, a.reader.count);
  }

  byte[] documentBytes(Uri uri) throws Exception {
    try (InputStream in = a.getContentResolver().openInputStream(uri);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Transfers.copy(in, out);
      return out.toByteArray();
    }
  }

  List<String> documentChildren(Uri tree, String id) throws Exception {
    List<String> names = new ArrayList<>();
    try (android.database.Cursor c =
        a.getContentResolver()
            .query(
                android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, id),
                new String[] {"_display_name"},
                null,
                null,
                null)) {
      assertNotNull(c);
      while (c.moveToNext()) names.add(c.getString(0));
    }
    return names;
  }

  @Test
  public void centralizeFormatsDialogMovesOnlyChosenFormatsAndReusesDedicatedFolder()
      throws Exception {
    String prefix = "formats-" + UUID.randomUUID();
    Uri parent =
        android.provider.DocumentsContract.buildDocumentUri(
            MoveTestProvider.AUTHORITY, prefix + "/source");
    Uri tree =
        android.provider.DocumentsContract.buildTreeDocumentUri(
            MoveTestProvider.AUTHORITY, prefix + "/dest");
    String[] names = {"Book.pdf", "Comic.cbr", "Images.cbz"};
    List<String> ids = new ArrayList<>();
    Uri[] sources = new Uri[3];
    byte[][] bytes = new byte[3][];
    for (int n = 0; n < names.length; n++) {
      sources[n] =
          android.provider.DocumentsContract.createDocument(
              a.getContentResolver(), parent, "application/octet-stream", names[n]);
      try (OutputStream out = a.getContentResolver().openOutputStream(sources[n])) {
        if (n == 2) {
          try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(out);
              InputStream in = instr.getContext().getAssets().open("images/page.png")) {
            zip.putNextEntry(new java.util.zip.ZipEntry("001.png"));
            Transfers.copy(in, zip);
            zip.closeEntry();
          }
        } else
          try (InputStream in =
              instr.getContext().getAssets().open(n == 0 ? "print-inherited.pdf" : "rar5.cbr")) {
            Transfers.copy(in, out);
          }
      }
      bytes[n] = documentBytes(sources[n]);
      a.files.importOne(sources[n], names[n], "Series/Sub", "");
      for (String id : a.collection.ids())
        if (a.get("uri", id).equals(sources[n].toString())) ids.add(id);
    }
    String outside = pdf("Outside.pdf");
    a.shelf.edit().putString("folder." + outside, "Other").commit();
    assertEquals(0, a.organize.centralize(tree, "", true, Collections.emptyList()));
    assertTrue(documentChildren(tree, prefix + "/dest").isEmpty());
    main(() -> a.files.centralizeDialog(tree, "Series", a.collection.ids()));
    waitFor(
        () -> find(instr.getUiAutomation().getRootInActiveWindow(), "Centralizar", false) != null);
    assertFalse(
        find(instr.getUiAutomation().getRootInActiveWindow(), "Centralizar", false).isEnabled());
    click("Cancelar");
    assertTrue(documentChildren(tree, prefix + "/dest").isEmpty());
    main(() -> a.files.centralizeDialog(tree, "Series", a.collection.ids()));
    click("CBR · 1");
    click("Centralizar");
    waitFor(() -> !a.get("uri", ids.get(1)).equals(sources[1].toString()));
    assertEquals(sources[0].toString(), a.get("uri", ids.get(0)));
    assertEquals(sources[2].toString(), a.get("uri", ids.get(2)));
    assertArrayEquals(bytes[0], documentBytes(sources[0]));
    assertArrayEquals(bytes[2], documentBytes(sources[2]));
    main(() -> a.files.centralizeDialog(tree, "Series", a.collection.ids()));
    click("CBZ · 1");
    click("PDF · 1");
    click("Centralizar");
    waitFor(
        () ->
            !a.get("uri", ids.get(0)).equals(sources[0].toString())
                && !a.get("uri", ids.get(2)).equals(sources[2].toString()));
    List<String> targets = new ArrayList<>();
    for (int n = 0; n < 3; n++) {
      Uri target = Uri.parse(a.get("uri", ids.get(n)));
      targets.add(target.toString());
      assertTrue(
          android.provider.DocumentsContract.getDocumentId(target)
              .contains("/B-Library/Series/Sub/"));
      assertArrayEquals(bytes[n], documentBytes(target));
      try {
        documentBytes(sources[n]);
        fail("Original should have moved");
      } catch (FileNotFoundException expected) {
      }
      assertTrue(a.file(ids.get(n)).isFile());
    }
    assertEquals(Collections.singletonList("B-Library"), documentChildren(tree, prefix + "/dest"));
    assertEquals(3, a.organize.centralize(tree, "Series", true, ids));
    Uri dedicated =
        android.provider.DocumentsContract.buildTreeDocumentUri(
            MoveTestProvider.AUTHORITY, prefix + "/dest/B-Library");
    assertEquals(3, a.organize.centralize(dedicated, "Series", true, ids));
    for (int n = 0; n < 3; n++) assertEquals(targets.get(n), a.get("uri", ids.get(n)));
    assertEquals(
        Collections.singletonList("Series"), documentChildren(tree, prefix + "/dest/B-Library"));
    assertEquals(3, documentChildren(tree, prefix + "/dest/B-Library/Series/Sub").size());
    assertTrue(a.file(outside).isFile());
    read(ids.get(1), 0);
    assertTrue(a.reader.count > 0);
  }

  @Test
  public void centralizeCopyAndDestinationNameConflictPreserveOriginals() throws Exception {
    String id = pdf("Copy.pdf"), prefix = "copy-" + UUID.randomUUID();
    String original = a.get("uri", id);
    Uri tree =
        android.provider.DocumentsContract.buildTreeDocumentUri(
            MoveTestProvider.AUTHORITY, prefix + "/dest");
    main(() -> a.files.centralizeDialog(tree, "", Collections.singletonList(id)));
    waitFor(() -> find(instr.getUiAutomation().getRootInActiveWindow(), "CBR · 0", false) != null);
    assertFalse(
        find(instr.getUiAutomation().getRootInActiveWindow(), "CBR · 0", false).isEnabled());
    click("PDF · 1");
    click("Exportar copias");
    waitFor(() -> documentChildren(tree, prefix + "/dest/B-Library").contains("Copy.pdf"));
    MainActivity.worker.submit(() -> {}).get(20, TimeUnit.SECONDS);
    Uri copied =
        android.provider.DocumentsContract.buildDocumentUriUsingTree(
            tree, prefix + "/dest/B-Library/Copy.pdf");
    assertEquals(original, a.get("uri", id));
    assertArrayEquals(documentBytes(Uri.parse(original)), documentBytes(copied));
    Uri blocked =
        android.provider.DocumentsContract.buildTreeDocumentUri(
            MoveTestProvider.AUTHORITY, prefix + "/blocked");
    Uri parent =
        android.provider.DocumentsContract.buildDocumentUriUsingTree(blocked, prefix + "/blocked");
    android.provider.DocumentsContract.createDocument(
        a.getContentResolver(), parent, "application/octet-stream", "B-Library");
    try {
      a.organize.centralize(blocked, "", true, Collections.singletonList(id));
      fail("A file must not be treated as the dedicated folder");
    } catch (UiException expected) {
    }
    assertEquals(original, a.get("uri", id));
    assertEquals(
        Collections.singletonList("B-Library"), documentChildren(blocked, prefix + "/blocked"));
    assertArrayEquals(documentBytes(Uri.parse(original)), documentBytes(copied));
  }

  @Test
  public void selectionHistoryColumnsAndEmptyFolderAreUsable() throws Exception {
    String first = pdf("First.pdf"), second = pdf("Second.pdf");
    read(first, 1);
    read(second, 1);
    main(() -> a.library());
    main(() -> a.organize.batch());
    click("Todos");
    click("Gestionar");
    click("Añadir a favoritos");
    assertTrue(a.shelf.getBoolean("fav." + first, false));
    assertTrue(a.shelf.getBoolean("fav." + second, false));
    main(() -> a.collection.history());
    click("Seleccionar todo");
    click("Quitar");
    click("CONTINUAR");
    assertFalse(a.shelf.contains("used." + first));
    assertEquals(1, a.page(first));
    a.shelf.edit().putBoolean("details", true).commit();
    main(() -> a.collection.populate());
    main(() -> DetailsView.columns(a));
    click("Mostrar todo");
    click("Aplicar");
    assertTrue(a.shelf.contains("detailColumns"));
    screenshot("library-details");
    a.shelf.edit().putBoolean("dir.Empty", true).commit();
    main(() -> a.organize.folder("Empty"));
    click("Eliminar carpeta vacía");
    click("CONTINUAR");
    assertFalse(a.organize.folders().contains("Empty"));
    main(() -> a.collection.manage(first));
    click("Retirar de mi colección");
    click("CONTINUAR");
    assertFalse(a.collection.ids().contains(first));
    assertTrue(new File(a.getCacheDir(), "First.pdf").exists());
    a.files.importOne(Uri.fromFile(new File(a.getCacheDir(), "First.pdf")), "First.pdf", "", "");
    assertEquals(1, a.page(first));
  }

  @Test
  public void cancellationAndPendingMovesProtectFiles() throws Exception {
    final File[] staged = {null};
    final CountDownLatch started = new CountDownLatch(1);
    main(
        () ->
            a.files.export(
                "cancel.pdf",
                "application/pdf",
                file -> {
                  staged[0] = file;
                  started.countDown();
                  try (OutputStream out = new FileOutputStream(file)) {
                    for (int n = 0; n < 1000; n++) {
                      Transfers.copy(new ByteArrayInputStream(new byte[1024]), out);
                      SystemClock.sleep(5);
                    }
                  }
                }));
    assertTrue(started.await(5, TimeUnit.SECONDS));
    click("Cancelar");
    waitFor(() -> !staged[0].exists());
    assertNull(a.files.staged);
    a.shelf.edit().putString("move.pending", "{}").commit();
    try {
      LibraryData.backup(a, new File(output, "should-not-exist.blibrary"));
      fail("Respaldo con movimiento incompleto");
    } catch (IOException expected) {
    }
    assertFalse(new File(output, "should-not-exist.blibrary").exists());
  }

  @Test
  public void desktopVersionsListingAndCustomFonts() throws Exception {
    for (int version = 1; version <= 4; version++) {
      a.shelf.edit().clear().putBoolean("tutorial", true).commit();
      File backup = fixture("desktop-v" + version + ".blibrary", "desktop.blibrary");
      LibraryData.restore(a, Uri.fromFile(backup), true);
      String id = a.collection.ids().get(0);
      assertEquals(1, a.page(id));
      assertEquals("En lectura", a.collection.state(id));
      assertFalse(a.shelf.contains("used." + id));
      assertEquals(version == 1 ? "" : "BeatNiz", a.get("authors", id));
      assertTrue(a.organize.folders().contains("Serie"));
    }
    File roundTrip = new File(output, "manual-resume.blibrary");
    LibraryData.backup(a, roundTrip);
    LibraryData.restore(a, Uri.fromFile(roundTrip), true);
    assertFalse(a.shelf.contains("used." + a.collection.ids().get(0)));
    assertEquals(1, a.page(a.collection.ids().get(0)));
    String id = a.collection.ids().get(0);
    a.shelf
        .edit()
        .putString("folder." + id, "Serie/Sub")
        .putString("notes." + id, String.join("", Collections.nCopies(6000, "x")))
        .commit();
    boolean[] fields = new boolean[CollectionScreen.fields.length + 3];
    Arrays.fill(fields, true);
    String text = a.files.listingText(fields);
    assertTrue(text.contains("Serie/\n    Sub/\n        Desktop.pdf"));
    assertTrue(text.length() > 6000);
    assertTrue(text.contains("Fecha de finalización"));
    File listing = new File(output, "listing.txt");
    try (Writer out = new OutputStreamWriter(new FileOutputStream(listing), "UTF-8")) {
      out.write(text);
    }
    File font = new File(a.getCacheDir(), "Custom.ttf");
    try (InputStream in = a.getAssets().open("fonts/comicneue/ComicNeue-Regular.ttf");
        OutputStream out = new FileOutputStream(font)) {
      Transfers.copy(in, out);
    }
    String name = WorkshopFonts.add(a, Uri.fromFile(font));
    assertEquals("Custom.ttf", name);
    WorkshopFonts.init(a);
    assertNotNull(WorkshopFonts.faces.get(name));
    assertTrue(Authorship.valid(Authorship.LABEL, Authorship.PROFILE));
    assertFalse(Authorship.valid("Otro", Authorship.PROFILE));
    assertFalse(Authorship.valid(Authorship.LABEL, "https://example.org"));
  }

  @Test
  public void pdfOutlineSelectionAndAnnotationRemoval() throws Exception {
    String id = pdf("Outline.pdf");
    File changed = new File(a.getCacheDir(), "outline.pdf");
    try (PDDocument d = PDDocument.load(a.file(id))) {
      com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
          outline =
              new com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline
                  .PDDocumentOutline();
      com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem item =
          new com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem();
      item.setTitle("Capítulo dos");
      item.setDestination(d.getPage(1));
      outline.addLast(item);
      d.getDocumentCatalog().setDocumentOutline(outline);
      d.save(changed);
    }
    try (InputStream in = new FileInputStream(changed);
        OutputStream out = new FileOutputStream(a.file(id))) {
      Transfers.copy(in, out);
    }
    read(id, 0);
    menuPdf();
    click("Índice");
    click("1. Capítulo dos");
    waitFor(() -> a.reader.index == 1 && a.reader.view.page != null);
    menuPdf();
    click("Seleccionar texto");
    main(() -> a.reader.view.tool.point(0, 0, 1, 1, Color.WHITE));
    waitFor(
        () -> {
          android.content.ClipboardManager cm =
              (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
          return cm.hasPrimaryClip()
              && cm.getPrimaryClip().getItemAt(0).getText().toString().contains("test 2");
        });
    menuPdf();
    click("Añadir nota");
    main(() -> a.reader.view.tool.point(.5f, .5f, .5f, .5f, Color.WHITE));
    input("Eliminar esta nota");
    click("ACEPTAR");
    waitFor(() -> a.reader.pe.draft(id).exists() && a.reader.view.page != null);
    menuPdf();
    click("Anotaciones");
    click("Nota  Eliminar esta nota");
    click("CONTINUAR");
    waitFor(
        () -> {
          try (PDDocument d = PDDocument.load(a.reader.pe.draft(id))) {
            return d.getPage(1).getAnnotations().isEmpty();
          } catch (Exception ex) {
            return false;
          }
        });
    assertTrue(a.reader.pe.draft(id).exists());
  }

  @Test
  public void folderRenameOrderBibliographyAndFilters() throws Exception {
    String one = pdf("Tomo 2.pdf"), two = pdf("Tomo 10.pdf");
    a.shelf.edit().putString("folder." + one, "Serie").putString("folder." + two, "Serie").commit();
    a.organize.markFolder("Serie", false, true, true);
    long completed = a.shelf.getLong("dirCompleted.Serie", 0);
    main(() -> a.organize.folder("Serie"));
    click("Renombrar o mover carpeta");
    input("Renamed");
    click("Aceptar");
    assertEquals("Renamed", a.get("folder", one));
    assertEquals(completed, a.shelf.getLong("dirCompleted.Renamed", 0));
    assertFalse(a.shelf.contains("dirCompleted.Serie"));
    main(() -> a.collection.record(one));
    input("Nuevo título");
    click("Guardar");
    assertEquals("Nuevo título", a.title(one));
    main(() -> a.organize.order("Renamed", new ArrayList<>(Arrays.asList(one, two))));
    click("1. Nuevo título");
    click("Bajar");
    click("Guardar");
    assertEquals(one, a.collection.next(two));
    main(() -> a.collection.filters());
    click("Formato");
    click("CBZ");
    assertEquals(0, a.collection.visible.size());
    main(() -> a.collection.filters());
    click("Quitar filtros");
    assertEquals(2, a.collection.visible.size());
    for (int n = 0; n < 4; n++) {
      final int count = n;
      main(
          () -> {
            a.shelf.edit().putBoolean("details", false).putInt("columns", count).apply();
            a.collection.populate();
          });
      assertEquals(2, a.collection.visible.size());
    }
  }

  @Test
  public void sceneSelectionFullscreenAndResume() throws Exception {
    String id = pdf("Scenes.pdf");
    a.shelf
        .edit()
        .putString(
            "mark." + id + ".0",
            new JSONObject().put("name", "Inicio").put("tags", "Uno").toString())
        .putString(
            "mark." + id + ".1",
            new JSONObject().put("name", "Medio").put("tags", "Dos").toString())
        .commit();
    main(() -> a.reader.scenes(id));
    click("Filtrar y gestionar");
    click("Gestionar selección");
    click("Todas");
    click("Quitar");
    click("Continuar");
    click("Cerrar");
    assertEquals(0, new ScenesScreen(a, id).keys().size());
    main(() -> a.reader.full = true);
    read(id, 1);
    assertTrue(a.reader.full);
    final int[] xy = new int[2];
    main(
        () -> {
          a.reader.view.getLocationOnScreen(xy);
          xy[0] += a.reader.view.getWidth() / 2;
          xy[1] += a.reader.view.getHeight() / 2;
        });
    long now = SystemClock.uptimeMillis();
    android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now, 0, xy[0], xy[1], 0),
        up = android.view.MotionEvent.obtain(now, now + 80, 1, xy[0], xy[1], 0);
    instr.getUiAutomation().injectInputEvent(down, true);
    instr.getUiAutomation().injectInputEvent(up, true);
    down.recycle();
    up.recycle();
    waitFor(
        () ->
            !a.reader.full
                && a.reader.view.page != null
                && a.reader.view.getWidth() > 0
                && a.reader.view.getHeight() > 0);
    // Inject a real two-finger gesture through Android's input dispatcher.
    main(
        () -> {
          a.reader.view.getLocationOnScreen(xy);
          xy[0] += a.reader.view.getWidth() / 2;
          xy[1] += a.reader.view.getHeight() / 2;
        });
    long pinchStart = SystemClock.uptimeMillis();
    pointer(pinchStart, 0, 1, xy[0], xy[1], 25);
    pointer(pinchStart, 5 | (1 << 8), 2, xy[0], xy[1], 25);
    for (int offset = 35; offset <= 200; offset += 15) {
      SystemClock.sleep(25);
      pointer(pinchStart, 2, 2, xy[0], xy[1], offset);
    }
    pointer(pinchStart, 6 | (1 << 8), 2, xy[0], xy[1], 200);
    pointer(pinchStart, 1, 1, xy[0], xy[1], 200);
    // Android's minimum scaling span depends on density, so verify an increase,
    // rather than assuming the entire physical span contributes to the zoom.
    waitFor(() -> a.reader.view.zoom > 1.1f);
    long dragStart = SystemClock.uptimeMillis();
    pointer(dragStart, 0, 1, xy[0], xy[1], 0);
    for (int offset = 10; offset <= 80; offset += 10) {
      SystemClock.sleep(25);
      pointer(dragStart, 2, 1, xy[0], xy[1], offset);
    }
    pointer(dragStart, 1, 1, xy[0], xy[1], 80);
    waitFor(() -> Math.abs(a.reader.view.dx) > 5);
    main(() -> a.reader.toggle("width"));
    waitFor(() -> a.reader.view.page != null);
    assertTrue(a.reader.view.widthFit);
    main(() -> a.library());
    main(() -> a.collection.actions());
    click("Continuar leyendo");
    waitFor(() -> a.reader.index == 1 && a.reader.view.page != null);
    assertEquals(id, a.reader.id);
    main(() -> a.tutorial());
    click("Siguiente");
    click("Omitir");
    assertEquals(1, a.reader.index);
  }

  @Test
  public void recursiveImportAndConverterQueue() throws Exception {
    String root = "tree-" + UUID.randomUUID();
    android.content.ContentResolver resolver = a.getContentResolver();
    Uri tree =
        android.provider.DocumentsContract.buildTreeDocumentUri(MoveTestProvider.AUTHORITY, root);
    String[] assets = {"print-inherited.pdf", "rar5.cbr", "images/page.png"},
        names = {"Book.pdf", "Comic.cbr", "2.png"};
    for (int n = 0; n < assets.length; n++) {
      Uri parent =
          android.provider.DocumentsContract.buildDocumentUri(
              MoveTestProvider.AUTHORITY, root + "/Sub");
      Uri file =
          android.provider.DocumentsContract.createDocument(
              resolver, parent, "application/octet-stream", names[n]);
      try (InputStream in = instr.getContext().getAssets().open(assets[n]);
          OutputStream out = resolver.openOutputStream(file)) {
        Transfers.copy(in, out);
      }
    }
    List<String> errors = new ArrayList<>();
    assertEquals(2, a.files.walk(tree, root, "", new HashSet<>(), errors));
    assertTrue(errors.isEmpty());
    assertEquals(2, a.collection.ids().size());
    for (String id : a.collection.ids()) assertEquals("Sub", a.get("folder", id));
    a.files.walk(tree, root, "", new HashSet<>(), errors);
    assertEquals(2, a.collection.ids().size());
    ArrayList<Uri> images = new ArrayList<>();
    a.files.recursive = false;
    a.files.imageWalk(tree, root, images, new HashSet<>());
    assertTrue(images.isEmpty());
    a.files.recursive = true;
    a.files.imageWalk(tree, root, images, new HashSet<>());
    assertEquals(1, images.size());
    File other = fixture("images/page.png", "10.png");
    Uri ten = Uri.fromFile(other);
    images.add(ten);
    main(() -> a.files.append(images));
    click("1. 2.png");
    click("Bajar");
    assertEquals(ten, a.files.queue.get(0));
    click("1. 10.png");
    click("Quitar");
    assertEquals(1, a.files.queue.size());
    click("Cerrar");
  }

  void pointer(long start, int action, int count, int cx, int cy, int distance) {
    android.view.MotionEvent.PointerProperties[] props =
        new android.view.MotionEvent.PointerProperties[count];
    android.view.MotionEvent.PointerCoords[] coords =
        new android.view.MotionEvent.PointerCoords[count];
    for (int n = 0; n < count; n++) {
      props[n] = new android.view.MotionEvent.PointerProperties();
      props[n].id = n;
      props[n].toolType = android.view.MotionEvent.TOOL_TYPE_FINGER;
      coords[n] = new android.view.MotionEvent.PointerCoords();
      coords[n].x = cx + (n == 0 ? -distance : distance);
      coords[n].y = cy;
      coords[n].pressure = 1;
      coords[n].size = 1;
    }
    android.view.MotionEvent event =
        android.view.MotionEvent.obtain(
            start,
            SystemClock.uptimeMillis(),
            action,
            count,
            props,
            coords,
            0,
            0,
            1,
            1,
            0,
            0,
            android.view.InputDevice.SOURCE_TOUCHSCREEN,
            0);
    assertTrue(instr.getUiAutomation().injectInputEvent(event, true));
    event.recycle();
  }

  @Test
  public void brushWidthAndTouchTextEditingRoundTrip() throws Exception {
    String id = pdf("Tools.pdf");
    read(id, 0);
    main(() -> a.reader.ht.open());
    click("Ajustes del taller");
    click("Grosor del pincel");
    input("73");
    click("Aceptar");
    assertEquals(73, new Workshop(a.reader).brushWidth);
    main(
        () -> {
          a.reader.ht.draw("Pincel");
          a.reader.view.stroke = Arrays.asList(new float[] {.1f, .1f}, new float[] {.2f, .2f});
          a.reader.view.tool.point(.1f, .1f, .2f, .2f, Color.WHITE);
        });
    assertEquals(73, a.reader.ht.layers().getJSONArray("0").getJSONObject(0).getInt("width"));
    main(
        () -> {
          PageView v = a.reader.view;
          try {
            v.edits =
                Arrays.asList(
                    new JSONObject()
                        .put("kind", "Cubrir área")
                        .put("x", 0)
                        .put("y", 0)
                        .put("xx", 1)
                        .put("yy", 1)
                        .put("color", Color.WHITE));
          } catch (Exception ex) {
            throw new RuntimeException(ex);
          }
          v.previewColor = Color.MAGENTA;
          v.stroke = Arrays.asList(new float[] {.4f, .5f}, new float[] {.6f, .5f});
          Bitmap canvas = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
          v.draw(new Canvas(canvas));
          assertEquals(Color.MAGENTA, canvas.getPixel(v.getWidth() / 2, v.getHeight() / 2));
          canvas.recycle();
          v.stroke = null;
          a.reader.ht.preview();
        });
    int[] dim = a.reader.ht.size(0);
    JSONObject text =
        new JSONObject()
            .put("kind", "text")
            .put("color", "#000000")
            .put("rect", new JSONArray().put(0).put(0).put(dim[0]).put(dim[1]))
            .put("font", "Comic Neue")
            .put("size", 30)
            .put("text", "Original");
    JSONObject all = a.reader.ht.layers();
    all.getJSONArray("0").put(text);
    main(() -> a.reader.ht.store(all));
    main(
        () -> {
          a.reader.ht.draw("Rotular");
          a.reader.view.tool.point(.5f, .5f, .5f, .5f, Color.WHITE);
        });
    click("Editar texto");
    input("Corregido");
    click("Guardar");
    assertEquals(
        "Corregido", a.reader.ht.layers().getJSONArray("0").getJSONObject(1).getString("text"));
    main(
        () -> {
          assertTrue(a.reader.ht.history(false));
          a.reader.ht.preview();
        });
    assertEquals(
        "Original", a.reader.ht.layers().getJSONArray("0").getJSONObject(1).getString("text"));
    File project = new File(output, "precise-brush.bht");
    a.reader.ht.saveProject(project);
    a.reader.ht.validateProject(new JSONObject(LibraryData.json(a, Uri.fromFile(project))));
  }

  @Test
  public void numericZoomAndMangaKeyboardNavigation() throws Exception {
    String id = pdf("Zoom.pdf");
    read(id, 0);
    main(() -> a.reader.zoomMenu());
    click("Porcentaje…");
    input("250");
    click("Aceptar");
    assertEquals(2.5f, a.reader.view.zoom, .001f);
    a.shelf.edit().putBoolean("rtl." + id, true).commit();
    main(
        () ->
            a.onKeyDown(
                android.view.KeyEvent.KEYCODE_PAGE_DOWN,
                new android.view.KeyEvent(0, android.view.KeyEvent.KEYCODE_PAGE_DOWN)));
    waitFor(() -> a.reader.index == 1 && a.reader.view.page != null);
    assertEquals(2.5f, a.reader.view.zoom, .001f);
    main(
        () ->
            a.onKeyDown(
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
                new android.view.KeyEvent(0, android.view.KeyEvent.KEYCODE_DPAD_RIGHT)));
    waitFor(() -> a.reader.index == 0 && a.reader.view.page != null);
    main(() -> a.reader.zoomMenu());
    click("Página completa");
    assertEquals(1, a.reader.view.zoom, .001f);
    assertFalse(a.reader.view.widthFit);
    main(() -> a.reader.zoomMenu());
    click("Porcentaje…");
    input("50");
    click("Aceptar");
    assertEquals(.5f, a.reader.view.zoom, .001f);
  }

  @Test
  public void pinchWithActiveToolNeverCreatesAnEdit() throws Exception {
    String id = pdf("Pinch.pdf");
    read(id, 0);
    int[] xy = new int[2], calls = {0};
    main(
        () -> {
          a.reader.view.getLocationOnScreen(xy);
          xy[0] += a.reader.view.getWidth() / 2;
          xy[1] += a.reader.view.getHeight() / 2;
          a.reader.view.tool = (x, y, xx, yy, c) -> calls[0]++;
        });
    long start = SystemClock.uptimeMillis();
    pointer(start, 0, 1, xy[0], xy[1], 30);
    pointer(start, 5 | (1 << 8), 2, xy[0], xy[1], 30);
    for (int offset = 40; offset <= 200; offset += 10) {
      SystemClock.sleep(25);
      pointer(start, 2, 2, xy[0], xy[1], offset);
    }
    pointer(start, 6 | (1 << 8), 2, xy[0], xy[1], 200);
    pointer(start, 1, 1, xy[0], xy[1], 200);
    assertEquals(0, calls[0]);
    assertTrue(a.reader.view.zoom > 1.1f);
    long single = SystemClock.uptimeMillis();
    pointer(single, 0, 1, xy[0], xy[1], 0);
    pointer(single, 1, 1, xy[0], xy[1], 0);
    assertEquals(1, calls[0]);
  }

  @Test
  public void friendlyNavigationAndCompactLibrary() throws Exception {
    main(a::library);
    waitFor(
        () ->
            find(
                    instr.getUiAutomation().getRootInActiveWindow(),
                    "Elegir mi primer documento",
                    false)
                != null);
    String first = pdf("Una aventura entre estrellas.pdf");
    pdf("Historias para volver a leer.pdf");
    read(first, 1);
    main(a::library);
    instr.waitForIdleSync();
    SystemClock.sleep(600);
    Bitmap shot = instr.getUiAutomation().takeScreenshot();
    try (OutputStream out = new FileOutputStream(new File(output, "ui-library.png"))) {
      shot.compress(Bitmap.CompressFormat.PNG, 100, out);
    }
    shot.recycle();
    click("Más");
    click("Ajustes");
    click("Vista de biblioteca");
    click("Lista");
    assertEquals(0, a.shelf.getInt("columns", -1));
    click("Talleres");
    click("Rotular un documento");
    click("Una aventura entre estrellas.pdf");
    click("Pincel");
    screenshot("ui-reader-tool");
    click("Listo");
    assertNull(a.reader.view.tool);
    main(
        () -> {
          a.reader.ht.draw("Pincel");
          a.onBackPressed();
          assertNull(a.reader.view.tool);
          assertEquals(first, a.current);
          a.reader.full = true;
        });
    read(first, 1);
    main(a::onBackPressed);
    waitFor(() -> a.reader.view.page != null && !a.reader.full);
    assertEquals(first, a.current);
    main(a::library);
    click("Favoritos");
    assertTrue(a.collection.visible.isEmpty());
    click("Mostrar toda la colección");
    assertEquals(2, a.collection.visible.size());
    main(
        () ->
            a.setRequestedOrientation(
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
    waitFor(
        () ->
            a.getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE);
    instr.waitForIdleSync();
    SystemClock.sleep(600);
    assertNotNull(find(instr.getUiAutomation().getRootInActiveWindow(), "Más", false));
    shot = instr.getUiAutomation().takeScreenshot();
    try (OutputStream out = new FileOutputStream(new File(output, "ui-landscape.png"))) {
      shot.compress(Bitmap.CompressFormat.PNG, 100, out);
    }
    shot.recycle();
    main(
        () ->
            a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
    waitFor(
        () ->
            a.getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_PORTRAIT);
  }

  @Test
  public void languagesPreserveDataAndLocaliseReaderAndTools() throws Exception {
    String id = pdf("Todos.pdf");
    a.shelf
        .edit()
        .putString("display." + id, "Todos")
        .putString("notes." + id, "Guardar 日本語 Русский")
        .putString("type." + id, "Cómic")
        .putBoolean("fav." + id, true)
        .commit();
    String[] expected = {"Biblioteca", "Library", "Biblioteca", "ライブラリ", "书库", "Библиотека"};
    int[] order = {1, 2, 3, 4, 5, 0};
    for (int n : order) {
      Map<String, ?> before = new HashMap<>(a.shelf.getAll());
      byte[] bytes = java.nio.file.Files.readAllBytes(a.file(id).toPath());
      main(a::library);
      click(a.t("Más"));
      click(a.t("Ajustes"));
      click(a.t("Idioma"));
      Instrumentation.ActivityMonitor monitor =
          instr.addMonitor(MainActivity.class.getName(), null, false);
      try {
        click(I18n.NAMES[n]);
        Activity recreated = instr.waitForMonitorWithTimeout(monitor, 10000);
        assertTrue("Language must recreate the activity", recreated instanceof MainActivity);
        a = (MainActivity) recreated;
      } finally {
        instr.removeMonitor(monitor);
      }
      instr.waitForIdleSync();
      assertEquals(I18n.TAGS[n], I18n.language(a));
      assertEquals(I18n.TAGS[n], I18n.locale(a).toLanguageTag());
      assertEquals(expected[n], a.t("Biblioteca"));
      assertNotNull(find(instr.getUiAutomation().getRootInActiveWindow(), expected[n], false));
      assertEquals(before, a.shelf.getAll());
      assertArrayEquals(bytes, java.nio.file.Files.readAllBytes(a.file(id).toPath()));
      assertEquals("Todos", a.title(id));
      assertEquals("Guardar 日本語 Русский", a.get("notes", id));
      assertEquals("Cómic", a.get("type", id));
      if (n == 1) {
        a.shelf.edit().putString("type." + id, "Todos").commit();
        main(() -> a.collection.record(id));
        click(a.t("Guardar"));
        assertEquals("Todos", a.get("type", id));
        assertEquals("Todos", DetailsView.value(a, id, 1));
        a.shelf.edit().putString("type." + id, "Cómic").commit();
      }
      assertTrue(a.error(new UiException("No se pudo crear %1$s", "Todos")).contains("Todos"));
      screenshot("locale-" + I18n.TAGS[n]);
      if (n == 3 || n == 5) {
        main(
            () ->
                a.setRequestedOrientation(
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
        waitFor(
            () ->
                a.getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE);
        assertEquals(expected[n], a.t("Biblioteca"));
        screenshot("locale-landscape-" + I18n.TAGS[n]);
        main(
            () ->
                a.setRequestedOrientation(
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        waitFor(
            () ->
                a.getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_PORTRAIT);
      }
      read(id, 1);
      click(a.t("Herramientas"));
      click(a.t("Rotular"));
      click(a.t("Pincel"));
      assertEquals("Pincel", a.reader.view.previewMode);
      click(a.t("Listo"));
      assertNull(a.reader.view.tool);
      main(() -> a.reader.pe.menu());
      click(a.t("Añadir nota"));
      assertNotNull(a.reader.view.tool);
      click(a.t("Listo"));
      assertNull(a.reader.view.tool);
      main(a::library);
      // UI language is stored independently from the portable catalogue.
      File backup = new File(a.getCacheDir(), "locale-backup.blibrary");
      LibraryData.backup(a, backup);
      String json =
          new String(
              java.nio.file.Files.readAllBytes(backup.toPath()),
              java.nio.charset.StandardCharsets.UTF_8);
      assertTrue(json.contains("Guardar 日本語 Русский"));
      assertFalse(json.contains("\"ui\""));
    }
    // The selected locale survives another recreation (as it does on process restart).
    Instrumentation.ActivityMonitor monitor =
        instr.addMonitor(MainActivity.class.getName(), null, false);
    try {
      main(a::recreate);
      a = (MainActivity) instr.waitForMonitorWithTimeout(monitor, 10000);
      assertNotNull(a);
      assertEquals("es-MX", I18n.language(a));
      assertEquals("Biblioteca", a.t("Biblioteca"));
    } finally {
      instr.removeMonitor(monitor);
    }
  }

  @Test
  public void desktopPdfPageOperationsRetainTextAfterSourceCloses() throws Exception {
    assertArrayEquals(new int[] {2, 0, 1}, PdfPages.range("3,1-2,3", 3));
    for (String bad : new String[] {"", "0", "4", "2-1", "1,", "999999999999"}) {
      try {
        PdfPages.range(bad, 3);
        fail(bad);
      } catch (IOException expected) {
      }
    }
    File original = fixture("print-inherited.pdf", "merge-source.pdf");
    File merged = new File(output, "merged.pdf");
    String expected;
    try (PDDocument target = new PDDocument()) {
      target.addPage(new PDPage());
      try (PDDocument source = PdfDocuments.open(original)) {
        source.getPage(0).setRotation(90);
        PDAnnotationText note = new PDAnnotationText();
        note.setContents("Imported note");
        note.setRectangle(new com.tom_roush.pdfbox.pdmodel.common.PDRectangle(20, 20, 40, 40));
        note.setPage(source.getPage(0));
        source.getPage(0).getAnnotations().add(note);
        expected = a.reader.pe.text(source, 0);
        PdfPages.insert(target, source, new int[] {0, 2}, 0);
      }
      // Source has closed: imported streams/resources must belong to the target.
      target.save(merged);
    }
    try (PDDocument reopened = PdfDocuments.open(merged)) {
      assertEquals(3, reopened.getNumberOfPages());
      assertEquals(expected, a.reader.pe.text(reopened, 0));
      assertEquals(90, reopened.getPage(0).getRotation());
      assertEquals("Imported note", reopened.getPage(0).getAnnotations().get(0).getContents());
      PdfPages.blank(reopened, 0);
      assertEquals(4, reopened.getNumberOfPages());
      assertEquals(
          reopened.getPage(0).getMediaBox().getWidth(),
          reopened.getPage(1).getMediaBox().getWidth(),
          .01f);
      reopened.save(new File(output, "blanked.pdf"));
    }
    File selected = new File(output, "selected.pdf");
    PdfPages.export(new File(output, "blanked.pdf"), selected, new int[] {2, 0});
    try (PDDocument document = PdfDocuments.open(selected)) {
      assertEquals(2, document.getNumberOfPages());
      assertEquals(expected, a.reader.pe.text(document, 1));
    }
    try (Pages pages = new Pages(selected, true)) {
      pages.read(1).recycle();
    }
  }

  @Test
  public void desktopBlankPageUiAndLetteringCbrExport() throws Exception {
    String id = pdf("desktop-tools.pdf");
    read(id, 0);
    main(() -> a.reader.pe.menu());
    click("Insertar página en blanco");
    waitFor(() -> a.reader.count == 4 && a.reader.index == 1);
    assertTrue(a.reader.pe.draft(id).isFile());
    a.reader.pe.active = null;
    read(id, 0);
    File cbz = new File(output, "workshop.cbz"),
        cbr = new File(output, "workshop.cbr"),
        unpacked = new File(output, "workshop-roundtrip.cbz");
    a.reader.ht.export(cbz);
    a.reader.ht.exportComic(cbr, true);
    ComicArchive.unpack(cbr, unpacked);
    try (Pages left = new Pages(cbz, false);
        Pages right = new Pages(unpacked, false)) {
      assertEquals(left.size(), right.size());
      for (int n = 0; n < left.size(); n++) {
        ByteArrayOutputStream x = new ByteArrayOutputStream(), y = new ByteArrayOutputStream();
        left.original(n, x);
        right.original(n, y);
        assertArrayEquals(x.toByteArray(), y.toByteArray());
      }
    }
  }

  AccessibilityNodeInfo signatureCanvas(AccessibilityNodeInfo node) {
    if (node == null) return null;
    if ("Lienzo de firma"
        .contentEquals(node.getContentDescription() == null ? "" : node.getContentDescription()))
      return node;
    for (int n = 0; n < node.getChildCount(); n++) {
      AccessibilityNodeInfo found = signatureCanvas(node.getChild(n));
      if (found != null) return found;
    }
    return null;
  }

  void inkGesture() throws Exception {
    final AccessibilityNodeInfo[] canvas = {null};
    waitFor(
        () ->
            (canvas[0] = signatureCanvas(instr.getUiAutomation().getRootInActiveWindow())) != null);
    Rect bounds = new Rect();
    canvas[0].getBoundsInScreen(bounds);
    long start = SystemClock.uptimeMillis();
    for (int n = 0; n < 25; n++) {
      int action = n == 0 ? 0 : n == 24 ? 1 : 2;
      float x = bounds.left + bounds.width() * (.1f + n * .03f);
      float y = bounds.top + bounds.height() * (.5f + .2f * (float) Math.sin(n * .5));
      android.view.MotionEvent e =
          android.view.MotionEvent.obtain(start, start + n * 16, action, x, y, 0);
      assertTrue(instr.getUiAutomation().injectInputEvent(e, true));
      e.recycle();
    }
  }

  @Test
  public void signatureNativeDrawingEditingPlacementAndRemoval() throws Exception {
    String id = pdf("Signature-flow.pdf");
    read(id, 0);
    byte[] original = java.nio.file.Files.readAllBytes(a.file(id).toPath());
    menuPdf();
    click("Dibujar firma");
    click("Colocar firma");
    assertNotNull(signatureCanvas(instr.getUiAutomation().getRootInActiveWindow()));
    main(a::dismissNotice);
    inkGesture();
    click("Deshacer");
    inkGesture();
    click("Borrar firma");
    inkGesture();
    click("Azul");
    screenshot("signature-pad");
    click("Colocar firma");
    main(() -> a.reader.view.tool.point(.2f, .3f, .8f, .5f, 0));
    waitFor(() -> a.reader.view.signaturePreview != null);
    screenshot("signature-preview");
    click("Reubicar");
    main(() -> a.reader.view.tool.point(.15f, .2f, .65f, .35f, 0));
    click("Editar firma");
    inkGesture();
    click("Colocar firma");
    main(() -> a.reader.view.tool.point(.15f, .2f, .65f, .35f, 0));
    click("Aplicar");
    waitFor(() -> a.reader.pe.draft(id).exists() && a.reader.view.page != null);
    try (PDDocument d = PdfDocuments.open(a.reader.pe.draft(id))) {
      assertEquals(1, d.getPage(0).getAnnotations().size());
      assertTrue(d.getPage(0).getAnnotations().get(0).isHidden());
      assertTrue(a.reader.pe.text(d, 0).contains("test 1"));
    }
    main(() -> a.reader.pe.annotationActions(0, 0));
    click("Editar firma");
    click("Colocar firma");
    main(() -> a.reader.view.tool.point(.4f, .6f, .9f, .8f, 0));
    click("Aplicar");
    MainActivity.worker.submit(() -> {}).get(20, TimeUnit.SECONDS);
    waitFor(() -> a.reader.view.page != null);
    File copy = new File(output, "signature-export.pdf");
    try (InputStream in = new FileInputStream(a.reader.pe.draft(id));
        OutputStream out = new FileOutputStream(copy)) {
      Transfers.copy(in, out);
    }
    try (PDDocument d = PdfDocuments.open(copy)) {
      assertEquals(1, d.getPage(0).getAnnotations().size());
    }
    ByteArrayOutputStream printed = new ByteArrayOutputStream();
    PdfPrintAdapter.write(
        copy,
        printed,
        new android.print.PageRange[] {new android.print.PageRange(0, 0)},
        new CancellationSignal());
    try (PDDocument d = PDDocument.load(printed.toByteArray())) {
      assertEquals(1, d.getPage(0).getAnnotations().size());
      assertNotNull(d.getPage(0).getAnnotations().get(0).getNormalAppearanceStream());
    }
    assertArrayEquals(original, java.nio.file.Files.readAllBytes(a.file(id).toPath()));
    screenshot("signature-applied");
    main(() -> a.reader.pe.annotationActions(0, 0));
    click("Borrar firma");
    click("CONTINUAR");
    MainActivity.worker.submit(() -> {}).get(20, TimeUnit.SECONDS);
    try (PDDocument d = PdfDocuments.open(a.reader.pe.draft(id));
        PDDocument untouched = PdfDocuments.open(a.file(id))) {
      assertTrue(d.getPage(0).getAnnotations().isEmpty());
      Iterator<com.tom_roush.pdfbox.pdmodel.common.PDStream> beforeStreams =
          untouched.getPage(0).getContentStreams();
      Iterator<com.tom_roush.pdfbox.pdmodel.common.PDStream> afterStreams =
          d.getPage(0).getContentStreams();
      while (beforeStreams.hasNext()) {
        assertTrue(afterStreams.hasNext());
        ByteArrayOutputStream before = new ByteArrayOutputStream(),
            after = new ByteArrayOutputStream();
        try (InputStream originalContents = beforeStreams.next().createInputStream();
            InputStream editedContents = afterStreams.next().createInputStream()) {
          Transfers.copy(originalContents, before);
          Transfers.copy(editedContents, after);
        }
        assertArrayEquals(before.toByteArray(), after.toByteArray());
      }
      assertFalse("Removing the signature must remove its visible ink", afterStreams.hasNext());
    }
  }

  @Test
  public void signatureRotationCropAndPrintedPixels() throws Exception {
    PdfSignature signature = new PdfSignature(a.reader.pe);
    signature.color = 0xff164bba;
    signature.strokes.add(
        Arrays.asList(new float[] {100, 100}, new float[] {200, 400}, new float[] {800, 150}));
    RectF box = new RectF(.2f, .25f, .8f, .55f);
    for (int rotation : new int[] {0, 90, 180, 270}) {
      File saved = new File(output, "signature-rotation-" + rotation + ".pdf");
      try (PDDocument doc = new PDDocument()) {
        PDPage page = new PDPage(new com.tom_roush.pdfbox.pdmodel.common.PDRectangle(500, 700));
        page.setCropBox(new com.tom_roush.pdfbox.pdmodel.common.PDRectangle(30, 50, 400, 600));
        page.setRotation(rotation);
        doc.addPage(page);
        page.getAnnotations().add(signature.annotation(doc, page, box));
        doc.save(saved);
      }
      File printedCopy = new File(output, "signature-print-" + rotation + ".pdf");
      try (OutputStream out = new FileOutputStream(printedCopy)) {
        PdfPrintAdapter.write(
            saved,
            out,
            new android.print.PageRange[] {android.print.PageRange.ALL_PAGES},
            new CancellationSignal());
      }
      try (ParcelFileDescriptor fd =
              ParcelFileDescriptor.open(printedCopy, ParcelFileDescriptor.MODE_READ_ONLY);
          android.graphics.pdf.PdfRenderer renderer = new android.graphics.pdf.PdfRenderer(fd);
          android.graphics.pdf.PdfRenderer.Page page = renderer.openPage(0)) {
        for (int mode :
            new int[] {
              android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
              android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_PRINT
            }) {
          Bitmap bitmap =
              Bitmap.createBitmap(page.getWidth(), page.getHeight(), Bitmap.Config.ARGB_8888);
          bitmap.eraseColor(Color.WHITE);
          page.render(bitmap, null, null, mode);
          int count = 0;
          int[] pixels = new int[bitmap.getWidth() * bitmap.getHeight()];
          bitmap.getPixels(
              pixels, 0, bitmap.getWidth(), 0, 0, bitmap.getWidth(), bitmap.getHeight());
          for (int y = 0; y < bitmap.getHeight(); y++)
            for (int x = 0; x < bitmap.getWidth(); x++) {
              int c = pixels[y * bitmap.getWidth() + x];
              if (Color.blue(c) > Color.red(c) + 50) {
                count++;
                assertTrue(
                    "x rotation " + rotation,
                    x >= box.left * bitmap.getWidth() - 2
                        && x <= box.right * bitmap.getWidth() + 2);
                assertTrue(
                    "y rotation " + rotation,
                    y >= box.top * bitmap.getHeight() - 2
                        && y <= box.bottom * bitmap.getHeight() + 2);
              }
            }
          assertTrue("Visible ink rotation " + rotation + " mode " + mode, count > 50);
          bitmap.recycle();
        }
      }
      try (PDDocument doc = PdfDocuments.open(printedCopy)) {
        PdfSignature loaded = new PdfSignature(a.reader.pe);
        loaded.load(
            doc.getPage(0).getAnnotations().get(0).getCOSObject().getString(PdfSignature.KEY), 0);
        assertEquals(3, loaded.strokes.get(0).size());
        assertEquals(signature.color, loaded.color);
        PdfSignature.remove(doc.getPage(0), 0);
        assertFalse(
            "Signature content must be removable after reopening", doc.getPage(0).hasContents());
      }
    }
  }

  @Test
  public void completeThemesMenuRetainsLibrary() throws Exception {
    String id = pdf("Themes.pdf");
    String[] themes = {"Prisma · Pink Floyd", "Puebla FC", "FLCL", "Astro Skull"};
    for (int n = 0; n < themes.length; n++) {
      main(a::library);
      click("Más");
      click("Ajustes");
      click("Temas");
      for (String theme : themes)
        assertNotNull(find(instr.getUiAutomation().getRootInActiveWindow(), theme, false));
      Instrumentation.ActivityMonitor monitor =
          instr.addMonitor(MainActivity.class.getName(), null, false);
      try {
        click(themes[n]);
        Activity recreated = instr.waitForMonitorWithTimeout(monitor, 10000);
        assertTrue(recreated instanceof MainActivity);
        a = (MainActivity) recreated;
      } finally {
        instr.removeMonitor(monitor);
      }
      instr.waitForIdleSync();
      assertEquals(n == 0, a.prism());
      assertEquals(n == 1, a.puebla());
      assertEquals(n == 2, a.flcl());
      assertTrue(a.file(id).exists());
      screenshot("complete-theme-" + n);
    }
  }
}
