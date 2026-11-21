package com.beatniz.blibrary;

import static org.junit.Assert.*;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.print.PageRange;
import android.provider.DocumentsContract;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import java.io.*;
import java.util.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;

@androidx.test.filters.SdkSuppress(minSdkVersion = 29)
@RunWith(AndroidJUnit4.class)
public class DeviceFlowsTest {
  final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
  final ContentResolver resolver = context.getContentResolver();

  Uri doc(String id) {
    return DocumentsContract.buildDocumentUri(MoveTestProvider.AUTHORITY, id);
  }

  @Test
  public void printInheritedResourcesAndPageIntervals() throws Exception {
    PDFBoxResourceLoader.init(context);
    File file = File.createTempFile("print-test-", ".pdf", context.getCacheDir());
    try {
      try (InputStream in =
              InstrumentationRegistry.getInstrumentation()
                  .getContext()
                  .getAssets()
                  .open("print-inherited.pdf");
          OutputStream out = new FileOutputStream(file)) {
        Transfers.copy(in, out);
      }
      for (PageRange[] ranges :
          new PageRange[][] {
            new PageRange[] {PageRange.ALL_PAGES},
            new PageRange[] {new PageRange(1, 1)},
            new PageRange[] {new PageRange(2, 9), new PageRange(0, 0), new PageRange(2, 2)}
          }) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PageRange[] actual = PdfPrintAdapter.write(file, out, ranges, new CancellationSignal());
        try (PDDocument pdf = PDDocument.load(out.toByteArray())) {
          int expected = ranges.length == 1 ? (ranges[0] == PageRange.ALL_PAGES ? 3 : 1) : 2;
          assertEquals(expected, pdf.getNumberOfPages());
          assertNotNull(
              pdf.getPage(0)
                  .getResources()
                  .getFont(com.tom_roush.pdfbox.cos.COSName.getPDFName("F1")));
          String text = new PDFTextStripper().getText(pdf);
          assertTrue(text.contains(expected == 1 ? "test 2" : "test 1"));
          assertEquals(
              expected, Arrays.stream(actual).mapToInt(r -> r.getEnd() - r.getStart() + 1).sum());
        }
      }
      CancellationSignal cancelled = new CancellationSignal();
      cancelled.cancel();
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      try {
        PdfPrintAdapter.write(file, out, new PageRange[] {PageRange.ALL_PAGES}, cancelled);
        fail("Debe cancelarse");
      } catch (OperationCanceledException expected) {
        assertEquals(0, out.size());
      }
    } finally {
      file.delete();
    }
  }

  @Test
  public void moveRetriesDeletionWithoutDuplicatingAndRecoversAfterDeletion() throws Exception {
    SharedPreferences prefs = context.getSharedPreferences("move-test-" + UUID.randomUUID(), 0);
    String parent = UUID.randomUUID().toString();
    Uri source =
        DocumentsContract.createDocument(
            resolver,
            doc(parent + "/source"),
            "application/pdf",
            "retry-" + UUID.randomUUID() + ".pdf");
    Uri dest = doc(parent + "/dest");
    byte[] bytes = "B-Library move test".getBytes("UTF-8");
    try (OutputStream out = resolver.openOutputStream(source)) {
      out.write(bytes);
    }
    prefs.edit().putString("uri.book", source.toString()).commit();
    DocumentMoves moves = new DocumentMoves(context, prefs);
    try {
      moves.move("book", dest, "book.pdf", "application/pdf");
      fail("Debe informar el fallo de borrado");
    } catch (IllegalStateException expected) {
    }
    JSONObject record = new JSONObject(prefs.getString("move.book", ""));
    Uri target = Uri.parse(record.getString("target"));
    assertTrue(exists(source));
    assertTrue(exists(target));
    assertEquals(source.toString(), prefs.getString("uri.book", ""));
    try (OutputStream out = resolver.openOutputStream(target, "wt")) {
      out.write("changed".getBytes("UTF-8"));
    }
    try {
      moves.move("book", dest, "book.pdf", "application/pdf");
      fail("Debe conservar el original");
    } catch (IOException expected) {
    }
    assertTrue(exists(source));
    assertEquals(1, children(dest));
    try (OutputStream out = resolver.openOutputStream(target, "wt")) {
      out.write(bytes);
    }
    moves.move("book", dest, "book.pdf", "application/pdf");
    assertFalse(exists(source));
    assertEquals(target.toString(), prefs.getString("uri.book", ""));
    assertFalse(prefs.contains("move.book"));
    moves.move("book", dest, "book.pdf", "application/pdf");
    assertEquals(1, children(dest));
    // Recreate the durable state left if the process ends after deletion, before final commit.
    prefs
        .edit()
        .putString("uri.book", source.toString())
        .putString("move.book", record.toString())
        .commit();
    new DocumentMoves(context, prefs).move("book", dest, "book.pdf", "application/pdf");
    assertEquals(target.toString(), prefs.getString("uri.book", ""));
    assertFalse(prefs.contains("move.book"));
    try (InputStream in = resolver.openInputStream(target);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Transfers.copy(in, out);
      assertArrayEquals(bytes, out.toByteArray());
    }
    DocumentsContract.deleteDocument(resolver, target);
    prefs.edit().clear().commit();
  }

  @Test
  public void interruptedCopyIsRemovedBeforeRetry() throws Exception {
    SharedPreferences prefs = context.getSharedPreferences("move-test-" + UUID.randomUUID(), 0);
    String parent = UUID.randomUUID().toString();
    Uri source =
        DocumentsContract.createDocument(
            resolver, doc(parent + "/source"), "application/pdf", "source.pdf");
    Uri dest = doc(parent + "/dest");
    Uri partial =
        DocumentsContract.createDocument(resolver, dest, "application/pdf", "partial.pdf");
    try (OutputStream out = resolver.openOutputStream(source)) {
      out.write("complete".getBytes("UTF-8"));
    }
    JSONObject record =
        new JSONObject()
            .put("source", source.toString())
            .put("target", partial.toString())
            .put("parent", dest.toString());
    prefs
        .edit()
        .putString("uri.book", source.toString())
        .putString("move.book", record.toString())
        .commit();
    new DocumentMoves(context, prefs).move("book", dest, "book.pdf", "application/pdf");
    assertFalse(exists(partial));
    assertFalse(exists(source));
    assertEquals(1, children(dest));
    Uri moved = Uri.parse(prefs.getString("uri.book", ""));
    try (InputStream in = resolver.openInputStream(moved);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Transfers.copy(in, out);
      assertEquals("complete", out.toString("UTF-8"));
    }
    DocumentsContract.deleteDocument(resolver, moved);
    prefs.edit().clear().commit();
  }

  boolean exists(Uri uri) {
    try (Cursor c = resolver.query(uri, new String[] {"document_id"}, null, null, null)) {
      return c != null && c.moveToFirst();
    }
  }

  int children(Uri parent) {
    try (Cursor c =
        resolver.query(
            DocumentsContract.buildChildDocumentsUri(
                parent.getAuthority(), DocumentsContract.getDocumentId(parent)),
            new String[] {"document_id"},
            null,
            null,
            null)) {
      return c.getCount();
    }
  }
}
