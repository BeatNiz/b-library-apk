package com.beatniz.blibrary;

import static org.junit.Assert.*;

import android.app.Instrumentation;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import org.junit.Test;

public class ArchiveTest extends AuditTest {
  Uri doc(String id) {
    return DocumentsContract.buildDocumentUri(MoveTestProvider.AUTHORITY, id);
  }

  Uri destination() {
    return doc("extract-" + UUID.randomUUID());
  }

  byte[] bytes(Uri uri) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (InputStream in = a.getContentResolver().openInputStream(uri)) {
      Transfers.copy(in, out);
    }
    return out.toByteArray();
  }

  Uri child(Uri parent, String name) throws Exception {
    String id = DocumentsContract.getDocumentId(parent);
    Uri children = DocumentsContract.buildChildDocumentsUri(parent.getAuthority(), id);
    try (Cursor c =
        a.getContentResolver()
            .query(children, new String[] {"document_id", "_display_name"}, null, null, null)) {
      while (c.moveToNext()) if (name.equals(c.getString(1))) return doc(c.getString(0));
    }
    return null;
  }

  File zip(String... names) throws Exception {
    File f = File.createTempFile("extract-test-", ".zip", a.getCacheDir());
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(f))) {
      for (String name : names) {
        out.putNextEntry(new ZipEntry(name));
        if (!name.endsWith("/")) out.write(("Contents: " + name).getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
      }
    }
    return f;
  }

  @Test
  public void zipRar7zExtractToSafAndNeverOverwrite() throws Exception {
    Uri destination = destination();
    byte[] sourceBytes = "Contenido de BeatNiz 日本語".getBytes(StandardCharsets.UTF_8);
    for (String format : new String[] {"zip", "7z", "rar"}) {
      File source;
      if (format.equals("rar")) {
        source = new File(a.getCacheDir(), "general.rar");
        try (OutputStream out = new FileOutputStream(source)) {
          ComicArchive.start(out);
          ComicArchive.entry(out, "nested/lectura.txt", sourceBytes);
          ComicArchive.entry(out, "datos.bin", new byte[] {0, 1, -1, 42});
          ComicArchive.finish(out);
        }
      } else source = fixture("archives/general." + format, "general." + format);
      byte[] original = bytes(Uri.fromFile(source));
      ArchiveExtraction.Result result =
          ArchiveExtraction.run(a, Uri.fromFile(source), destination, "Paquete." + format);
      assertNull(String.valueOf(result.failure), result.failure);
      assertEquals(2, result.files);
      assertEquals(1, result.books.size());
      assertArrayEquals(
          sourceBytes, bytes(child(child(result.directory, "nested"), "lectura.txt")));
      assertArrayEquals(new byte[] {0, 1, -1, 42}, bytes(child(result.directory, "datos.bin")));
      assertArrayEquals(original, bytes(Uri.fromFile(source)));
      if (!format.equals("rar")) assertNotNull(child(result.directory, "empty"));
      assertEquals(
          format.equals("zip") ? "Paquete" : format.equals("7z") ? "Paquete (2)" : "Paquete (3)",
          result.name);
    }
    assertEquals(3, count(destination));
    for (String sample : new String[] {"rar4.cbr", "rar5.cbr"}) {
      File raw = fixture(sample, "extract-" + sample);
      File normal = File.createTempFile("normal-", ".zip", a.getCacheDir());
      Bundle response = NativeDocuments.request(NativeDocuments.ARCHIVE, raw, normal);
      assertNotEquals(android.os.Process.myUid(), response.getInt("decoderUid"));
      ArchiveExtraction.Result result = ArchiveExtraction.extract(a, normal, destination, sample);
      assertNull(result.failure);
      assertTrue(result.files > 0);
      normal.delete();
    }
  }

  int count(Uri parent) throws Exception {
    Uri children =
        DocumentsContract.buildChildDocumentsUri(
            parent.getAuthority(), DocumentsContract.getDocumentId(parent));
    try (Cursor c = a.getContentResolver().query(children, null, null, null, null)) {
      return c.getCount();
    }
  }

  @Test
  public void unsafeCorruptEncryptedArchivesRejectedBeforeWriting() throws Exception {
    Uri destination = destination();
    List<File> bad = new ArrayList<>();
    for (String path :
        new String[] {
          "../escape.txt",
          "/absolute.txt",
          "C:/absolute.txt",
          "nested/../../escape",
          "nested\\..\\escape",
          "nested/./file"
        }) bad.add(zip(path));
    bad.add(zip("same", "same/child"));
    bad.add(zip("Name.txt", "name.txt"));
    bad.add(zip("caf\u00e9.txt", "cafe\u0301.txt"));
    for (String sample :
        new String[] {"symlink.zip", "duplicate.zip", "corrupt.zip", "encrypted.7z"})
      bad.add(fixture("archives/" + sample, sample));
    for (File file : bad) {
      try {
        ArchiveExtraction.run(a, Uri.fromFile(file), destination, "Bad.zip");
        fail("Accepted " + file.getName());
      } catch (IOException expected) {
      }
      assertEquals("No output before validation: " + file.getName(), 0, count(destination));
    }
    ArchiveExtraction.Inventory limits = new ArchiveExtraction.Inventory();
    try {
      limits.add("huge.bin", false, ArchiveExtraction.MAX_FILE + 1);
      fail();
    } catch (ArchiveExtraction.Rejected expected) {
      assertEquals(ArchiveExtraction.LIMIT, expected.reason);
    }
    limits = new ArchiveExtraction.Inventory();
    for (int i = 0; i < 4; i++) limits.add("file" + i, false, ArchiveExtraction.MAX_FILE);
    try {
      limits.add("overflow.bin", false, 1);
      fail();
    } catch (ArchiveExtraction.Rejected expected) {
      assertEquals(ArchiveExtraction.LIMIT, expected.reason);
    }
    limits = new ArchiveExtraction.Inventory();
    for (int i = 0; i < ArchiveExtraction.MAX_ENTRIES; i++) limits.add("file" + i, false, 0);
    try {
      limits.add("too-many", false, 0);
      fail();
    } catch (ArchiveExtraction.Rejected expected) {
      assertEquals(ArchiveExtraction.LIMIT, expected.reason);
    }
    assertEquals(
        0,
        a.getCacheDir()
            .list(
                (dir, name) ->
                    name.startsWith("extract-input-") || name.startsWith("extract-output-"))
            .length);
  }

  @Test
  public void interruptedExtractionRetainsCompleteFilesAndRemovesIncomplete() throws Exception {
    File normal = zip("keep.txt", "truncate-extract.bin");
    ArchiveExtraction.Result failed =
        ArchiveExtraction.extract(a, normal, destination(), "Failed.zip");
    assertNotNull(failed.failure);
    assertEquals(1, failed.files);
    assertFalse(failed.cleanupFailed);
    assertNotNull(child(failed.directory, "keep.txt"));
    assertNull(child(failed.directory, "truncate-extract.bin"));
    normal.delete();

    normal = File.createTempFile("cancel-", ".zip", a.getCacheDir());
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(normal))) {
      out.putNextEntry(new ZipEntry("keep.txt"));
      out.write(42);
      out.closeEntry();
      out.putNextEntry(new ZipEntry("cancel.bin"));
      byte[] block = new byte[65536];
      for (int i = 0; i < 2048; i++) out.write(block);
      out.closeEntry();
    }
    Uri destination = destination();
    CancellationSignal signal = new CancellationSignal();
    ExecutorService executor = Executors.newSingleThreadExecutor();
    Future<?> cancel =
        executor.submit(
            () -> {
              try {
                waitFor(
                    () -> {
                      Uri folder = child(destination, "Cancel");
                      return folder != null && child(folder, "cancel.bin") != null;
                    });
                signal.cancel();
              } catch (Exception e) {
                throw new RuntimeException(e);
              }
            });
    try {
      Operation.current.set(signal);
      ArchiveExtraction.Result result =
          ArchiveExtraction.extract(a, normal, destination, "Cancel.zip");
      cancel.get(25, TimeUnit.SECONDS);
      assertTrue(
          String.valueOf(result.failure), result.failure instanceof OperationCanceledException);
      assertEquals(1, result.files);
      assertFalse(result.cleanupFailed);
      assertNotNull(child(result.directory, "keep.txt"));
      assertNull(child(result.directory, "cancel.bin"));
      assertEquals(1, count(result.directory));
    } finally {
      Operation.current.remove();
      executor.shutdownNow();
      normal.delete();
    }
  }

  @Test
  public void nativeExtractionPickerFlowAndOptionalLibraryImport() throws Exception {
    File source = fixture("archives/general.zip", "UI.zip");
    Uri destination = destination();
    IntentFilter openFilter = new IntentFilter(Intent.ACTION_OPEN_DOCUMENT);
    openFilter.addCategory(Intent.CATEGORY_OPENABLE);
    openFilter.addDataType("*/*");
    Instrumentation.ActivityMonitor open =
        instr.addMonitor(
            openFilter,
            new Instrumentation.ActivityResult(
                android.app.Activity.RESULT_OK, new Intent().setData(Uri.fromFile(source))),
            true);
    Instrumentation.ActivityMonitor tree =
        instr.addMonitor(
            new IntentFilter(Intent.ACTION_OPEN_DOCUMENT_TREE),
            new Instrumentation.ActivityResult(
                android.app.Activity.RESULT_OK, new Intent().setData(destination)),
            true);
    try {
      click("Talleres");
      click("Extraer ZIP, RAR o 7Z");
      screenshot("archive-dialog");
      click("Elegir archivo");
      click("Continuar");
      waitFor(
          () ->
              find(instr.getUiAutomation().getRootInActiveWindow(), "Extracción terminada", false)
                  != null);
      assertEquals(1, open.getHits());
      assertEquals(1, tree.getHits());
      screenshot("archive-complete");
      click("Añadir documentos a la biblioteca");
      waitFor(() -> a.collection.ids().size() == 1);
      String id = a.collection.ids().get(0);
      assertEquals("lectura.txt", a.title(id));
      assertTrue(a.get("uri", id).startsWith("content://"));
      read(id, 0);
      assertEquals(id, a.current);
      try (Pages pages = new Pages(a.file(id), false)) {
        assertTrue(pages.size() > 0);
      }
      assertTrue(source.isFile());
    } finally {
      instr.removeMonitor(open);
      instr.removeMonitor(tree);
    }
  }
}
