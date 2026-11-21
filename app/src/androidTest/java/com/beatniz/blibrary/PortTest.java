package com.beatniz.blibrary;

import static org.junit.Assert.*;

import android.app.Instrumentation;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.encryption.*;
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font;
import java.io.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class PortTest {
  final Instrumentation instr = InstrumentationRegistry.getInstrumentation();

  File tmp(String ext) throws Exception {
    return File.createTempFile("port-test-", ext, instr.getTargetContext().getCacheDir());
  }

  void fixture(String name, File file) throws Exception {
    try (InputStream in = instr.getContext().getAssets().open(name);
        OutputStream out = new FileOutputStream(file)) {
      Transfers.copy(in, out);
    }
  }

  @Test
  public void compressedRarAndStoredRarReadInNaturalOrder() throws Exception {
    for (String name : new String[] {"rar4.cbr", "rar5.cbr", "stored.cbr"}) {
      File input = tmp(".cbr"), converted = tmp(".zip");
      try {
        if (name.startsWith("stored")) {
          Bitmap b = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888);
          try (OutputStream out = new FileOutputStream(input)) {
            ComicArchive.start(out);
            for (int n : new int[] {10, 2}) {
              b.eraseColor(n == 2 ? Color.RED : Color.BLUE);
              ByteArrayOutputStream buf = new ByteArrayOutputStream();
              b.compress(Bitmap.CompressFormat.PNG, 100, buf);
              ComicArchive.entry(out, "comic/" + n + ".png", buf.toByteArray());
            }
            ComicArchive.finish(out);
          }
          b.recycle();
        } else fixture(name, input);
        ComicArchive.unpack(input, converted);
        try (Pages pages = new Pages(converted, false)) {
          assertEquals(2, pages.size());
          for (int i = 0; i < 2; i++) {
            Bitmap b = pages.read(i);
            assertEquals(
                i == 0 ? Color.RED : Color.BLUE, b.getPixel(b.getWidth() / 2, b.getHeight() / 2));
            b.recycle();
          }
        }
      } finally {
        input.delete();
        converted.delete();
      }
    }
  }

  @Test
  public void passwordPdfAndCatalogRoundTrip() throws Exception {
    Intent intent =
        new Intent(instr.getTargetContext(), MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    MainActivity a = (MainActivity) instr.startActivitySync(intent);
    File pdf = tmp(".pdf"), backup = tmp(".blibrary");
    String id = UUID.nameUUIDFromBytes(Uri.fromFile(pdf).toString().getBytes("UTF-8")) + ".pdf";
    try {
      try (PDDocument doc = new PDDocument()) {
        PDPage p = new PDPage();
        doc.addPage(p);
        try (PDPageContentStream stream = new PDPageContentStream(doc, p)) {
          stream.beginText();
          stream.setFont(PDType1Font.HELVETICA, 18);
          stream.newLineAtOffset(40, 600);
          stream.showText("Astro Skull");
          stream.endText();
        }
        doc.addPage(new PDPage());
        doc.protect(new StandardProtectionPolicy("owner", "lector", new AccessPermission()));
        doc.save(pdf);
      }
      try {
        a.files.importOne(Uri.fromFile(pdf), pdf.getName(), "", "");
        fail("password required");
      } catch (InvalidPasswordException expected) {
      }
      a.files.importOne(Uri.fromFile(pdf), pdf.getName(), "Serie/Tomo", "lector");
      try (Pages p = new Pages(a.file(id), true)) {
        assertEquals(2, p.size());
        p.read(0).recycle();
      }
      try (PDDocument doc = PDDocument.load(a.file(id))) {
        assertTrue(a.reader.pe.text(doc, 0).contains("Astro Skull"));
      }
      String mark = "mark." + id + ".1";
      a.shelf
          .edit()
          .putString(mark, new JSONObject().put("name", "Escena").put("tags", "final").toString())
          .putInt("page." + id, 1)
          .putBoolean("rtl." + id, true)
          .putBoolean("fav." + id, true)
          .commit();
      LibraryData.backup(a, backup);
      a.shelf
          .edit()
          .remove(mark)
          .remove("rtl." + id)
          .remove("fav." + id)
          .remove("page." + id)
          .commit();
      LibraryData.restore(a, Uri.fromFile(backup));
      assertEquals(1, a.page(id));
      assertTrue(a.shelf.getBoolean("rtl." + id, false));
      assertTrue(a.shelf.getBoolean("fav." + id, false));
      assertEquals("final", new JSONObject(a.shelf.getString(mark, "{}")).getString("tags"));
    } finally {
      SharedPreferences.Editor e = a.shelf.edit();
      for (String k : a.shelf.getAll().keySet()) if (k.contains(id)) e.remove(k);
      e.commit();
      a.file(id).delete();
      pdf.delete();
      backup.delete();
      instr.runOnMainSync(a::finish);
    }
  }

  @Test
  public void convertImageSequenceToAllFormats() throws Exception {
    MainActivity a =
        (MainActivity)
            instr.startActivitySync(
                new Intent(instr.getTargetContext(), MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    File image = tmp(".png"), output = tmp(".book"), zip = tmp(".zip");
    try {
      Bitmap b = Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888);
      b.eraseColor(Color.RED);
      try (OutputStream out = new FileOutputStream(image)) {
        assertTrue(b.compress(Bitmap.CompressFormat.PNG, 100, out));
      }
      b.recycle();
      List<Uri> inputs = Arrays.asList(Uri.fromFile(image), Uri.fromFile(image));
      for (String ext : new String[] {"pdf", "cbz", "cbr"}) {
        a.files.writeImages(inputs, ext, output);
        boolean rar = ext.equals("cbr");
        if (rar) ComicArchive.unpack(output, zip);
        try (Pages pages = new Pages(rar ? zip : output, ext.equals("pdf"))) {
          assertEquals(2, pages.size());
          Bitmap page = pages.read(1);
          assertEquals(Color.RED, page.getPixel(page.getWidth() / 2, page.getHeight() / 2));
          page.recycle();
        }
      }
    } finally {
      image.delete();
      output.delete();
      zip.delete();
      instr.runOnMainSync(a::finish);
    }
  }

  @Test
  public void tiffAndDesktopLetteringProjectExport() throws Exception {
    MainActivity a =
        (MainActivity)
            instr.startActivitySync(
                new Intent(instr.getTargetContext(), MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    File tiff = tmp(".tif"), source = tmp(".cbz"), output = tmp(".cbz");
    String id = UUID.randomUUID() + ".cbz";
    try {
      fixture("page.tif", tiff);
      try (java.util.zip.ZipOutputStream zip =
          new java.util.zip.ZipOutputStream(new FileOutputStream(source))) {
        zip.putNextEntry(new java.util.zip.ZipEntry("1.tif"));
        try (InputStream in = new FileInputStream(tiff)) {
          Transfers.copy(in, zip);
        }
        zip.closeEntry();
        zip.putNextEntry(new java.util.zip.ZipEntry("2.tif"));
        try (InputStream in = new FileInputStream(tiff)) {
          Transfers.copy(in, zip);
        }
        zip.closeEntry();
      }
      try (InputStream in = new FileInputStream(source);
          OutputStream out = new FileOutputStream(a.file(id))) {
        Transfers.copy(in, out);
      }
      a.reader.id = id;
      JSONObject mask =
          new JSONObject()
              .put("kind", "mask")
              .put("color", "#00ff00")
              .put("rect", new JSONArray("[10,10,50,50]"));
      a.reader.ht.store(new JSONObject().put("0", new JSONArray().put(mask)));
      a.reader.ht.export(output);
      try (Pages pages = new Pages(output, false)) {
        assertEquals(2, pages.size());
        Bitmap edited = pages.read(0);
        assertEquals(Color.GREEN, edited.getPixel(25, 25));
        edited.recycle();
        assertEquals(".tif", pages.extension(1));
        Bitmap original = pages.read(1);
        assertEquals(Color.RED, original.getPixel(25, 25));
        original.recycle();
      }
    } finally {
      a.shelf.edit().remove("layers." + id).commit();
      a.file(id).delete();
      source.delete();
      tiff.delete();
      output.delete();
      instr.runOnMainSync(a::finish);
    }
  }

  @Test
  public void letteringUsesSourceCoordinates() throws Exception {
    JSONObject mask =
        new JSONObject()
            .put("kind", "mask")
            .put("color", "#00ff00")
            .put("rect", new JSONArray("[100,50,100,50]"));
    Bitmap b = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888);
    PageView.drawEdits(
        new Canvas(b), 200, 100, Workshop.display(new JSONArray().put(mask), new int[] {400, 200}));
    assertEquals(Color.GREEN, b.getPixel(75, 40));
    assertEquals(Color.TRANSPARENT, b.getPixel(5, 5));
    b.recycle();
  }
}
