package com.beatniz.blibrary;

import static org.junit.Assert.*;

import android.app.Instrumentation;
import android.content.*;
import android.content.pm.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class SecurityTest {
  final Instrumentation instr = InstrumentationRegistry.getInstrumentation();
  Context context;
  MainActivity a;

  @Before
  public void setup() throws Exception {
    Assume.assumeTrue("Only disposable emulator", Build.FINGERPRINT.contains("sdk_gphone"));
    context = instr.getTargetContext();
    MainActivity.worker.submit(() -> {}).get(20, TimeUnit.SECONDS);
    a =
        (MainActivity)
            instr.startActivitySync(
                new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    instr.waitForIdleSync();
  }

  @After
  public void close() {
    if (a != null) instr.runOnMainSync(a::finish);
  }

  interface Failing {
    void run() throws Exception;
  }

  void rejected(Failing call) throws Exception {
    try {
      call.run();
      fail("Untrusted input was accepted");
    } catch (IOException | JSONException expected) {
    }
  }

  File asset(String name) throws Exception {
    File file =
        File.createTempFile("security-", "-" + name.replace('/', '_'), context.getCacheDir());
    try (InputStream in = instr.getContext().getAssets().open(name);
        OutputStream out = new FileOutputStream(file)) {
      Transfers.copy(in, out);
    }
    return file;
  }

  @Test
  public void streamedSizeAndCancellationDoNotTrustMetadata() throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    InputLimits.copy(new ByteArrayInputStream(new byte[100]), out, 100);
    assertEquals(100, out.size());
    out.reset();
    rejected(() -> InputLimits.copy(new ByteArrayInputStream(new byte[101]), out, 100));
    assertTrue(out.size() <= 100);
    InputStream zeroRead =
        new ByteArrayInputStream(new byte[101]) {
          boolean zero = true;

          @Override
          public synchronized int read(byte[] b, int off, int len) {
            if (zero) {
              zero = false;
              return 0;
            }
            return super.read(b, off, len);
          }
        };
    rejected(() -> InputLimits.copy(zeroRead, new ByteArrayOutputStream(), 100));
    CancellationSignal signal = new CancellationSignal();
    signal.cancel();
    Operation.current.set(signal);
    try {
      try {
        InputLimits.copy(new ByteArrayInputStream(new byte[100]), out, 100);
        fail();
      } catch (OperationCanceledException expected) {
      }
    } finally {
      Operation.current.remove();
    }
  }

  @Test
  public void deeplyNestedAndNonstandardJsonAreRejectedBeforeRecursiveParsing() throws Exception {
    StringBuilder json = new StringBuilder("{\"pages\":");
    for (int i = 0; i < 10000; i++) json.append('[');
    json.append('0');
    for (int i = 0; i < 10000; i++) json.append(']');
    json.append('}');
    rejected(() -> InputLimits.json(json.toString()));
    rejected(() -> InputLimits.json("{'ignored':'\"',\"value\":[0]}"));
    InputLimits.json("{\"literal\":\"\\\"[[[\",\"valid\":[{},true,false,null,12.5]}");
  }

  @Test
  public void invalidBackupCannotPartiallyReplaceCatalogue() throws Exception {
    File file = asset("desktop-v4.blibrary");
    JSONObject backup = new JSONObject(LibraryData.json(a, Uri.fromFile(file)));
    JSONArray row = backup.getJSONObject("tables").getJSONArray("library_files").getJSONArray(0);
    row.put(3, Integer.MAX_VALUE);
    try (Writer out = new OutputStreamWriter(new FileOutputStream(file), "UTF-8")) {
      out.write(backup.toString());
    }
    Map<String, ?> before = new HashMap<>(a.shelf.getAll());
    rejected(() -> LibraryData.restore(a, Uri.fromFile(file), true));
    assertEquals(before, a.shelf.getAll());
    rejected(() -> LibraryData.checkedPage(new JSONArray().put("x").put(-1)));
    rejected(() -> LibraryData.checkedPage(new JSONArray().put("x").put(Long.MAX_VALUE)));
    file.delete();
  }

  @Test
  public void archiveEntryFloodIsRejected() throws Exception {
    File file = File.createTempFile("entries-", ".cbz", context.getCacheDir());
    try {
      try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
        for (int i = 0; i <= InputLimits.ENTRIES; i++) {
          zip.putNextEntry(new ZipEntry(i + ".png"));
          zip.closeEntry();
        }
      }
      rejected(
          () -> {
            try (Pages pages = new Pages(file, false)) {}
          });
    } finally {
      file.delete();
    }
  }

  @Test
  public void zipExpandedBytesAreLimitedEvenWithFalseDeclaredSize() throws Exception {
    File file = File.createTempFile("expanded-", ".cbz", context.getCacheDir());
    try {
      try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
        zip.putNextEntry(new ZipEntry("1.png"));
        byte[] block = new byte[65536];
        for (int i = 0; i <= InputLimits.IMAGE / block.length; i++) zip.write(block);
        zip.closeEntry();
      }
      // Forge only the central directory's uncompressed size, which Pages used to trust.
      try (RandomAccessFile raw = new RandomAccessFile(file, "rw")) {
        raw.seek(raw.length() - 6);
        int central = Integer.reverseBytes(raw.readInt());
        raw.seek(central + 24);
        raw.writeInt(Integer.reverseBytes(1));
      }
      long[] written = {0};
      try (Pages pages = new Pages(file, false)) {
        assertEquals(1, pages.imageEntry(0).getSize());
        long[] legacy = {0};
        try (ZipFile zip = new ZipFile(file);
            InputStream in = zip.getInputStream(zip.getEntry("1.png"))) {
          Transfers.copy(
              in,
              new OutputStream() {
                @Override
                public void write(int b) {
                  legacy[0]++;
                }

                @Override
                public void write(byte[] b, int o, int n) {
                  legacy[0] += n;
                }
              });
        }
        assertTrue(
            "The old metadata-only check allowed oversized expansion",
            legacy[0] > InputLimits.IMAGE);
        rejected(
            () ->
                pages.original(
                    0,
                    new OutputStream() {
                      @Override
                      public void write(int b) {
                        written[0]++;
                      }

                      @Override
                      public void write(byte[] b, int o, int n) {
                        written[0] += n;
                      }
                    }));
        assertTrue(written[0] <= InputLimits.IMAGE);
      }
    } finally {
      file.delete();
    }
  }

  @Test
  public void nativeDecodersUseIsolatedUidAndRecoverAfterBadInput() throws Exception {
    ServiceInfo service =
        context
            .getPackageManager()
            .getServiceInfo(new ComponentName(context, NativeDocumentService.class), 0);
    assertFalse(service.exported);
    assertTrue((service.flags & ServiceInfo.FLAG_ISOLATED_PROCESS) != 0);
    File good = asset("page.tif"), bad = File.createTempFile("bad-", ".tif", context.getCacheDir());
    try {
      try (OutputStream out = new FileOutputStream(bad)) {
        out.write(new byte[] {73, 73, 42, 0, 8, 0, 0, 0});
      }
      for (int i = 0; i < 3; i++) {
        rejected(() -> NativeDocuments.tiff(bad, new int[2]));
        Bundle result = NativeDocuments.request(NativeDocuments.TIFF, good, null);
        int uid = result.getInt("decoderUid");
        assertNotEquals(android.os.Process.myUid(), uid);
        assertTrue("Expected Android isolated UID: " + uid, uid % 100000 >= 90000);
        Bitmap image = result.getParcelable("bitmap");
        assertNotNull(image);
        assertTrue(image.getWidth() > 0);
        image.recycle();
      }
      File rar = File.createTempFile("bad-", ".cbr", context.getCacheDir());
      File target = File.createTempFile("bad-", ".zip", context.getCacheDir());
      try {
        rejected(() -> ComicArchive.unpack(rar, target));
      } finally {
        rar.delete();
        target.delete();
      }
    } finally {
      good.delete();
      bad.delete();
    }
  }

  @Test
  public void brokenImportsKeepExistingFilesAndCleanStaging() throws Exception {
    File source = asset("print-inherited.pdf");
    String id = UUID.nameUUIDFromBytes(Uri.fromFile(source).toString().getBytes("UTF-8")) + ".pdf";
    a.files.importOne(Uri.fromFile(source), "original.pdf", "", "");
    long length = a.file(id).length();
    Map<String, ?> before = new HashMap<>(a.shelf.getAll());
    File broken = File.createTempFile("broken-", ".pdf", context.getCacheDir());
    try {
      try (Writer out = new FileWriter(broken)) {
        out.write("%PDF-1.7\ntruncated");
      }
      rejected(() -> a.files.importOne(Uri.fromFile(broken), "broken.pdf", "", "", id));
      assertEquals(length, a.file(id).length());
      assertEquals(before, a.shelf.getAll());
      for (File file : context.getCacheDir().listFiles())
        assertFalse(file.getName().startsWith("import-"));
    } finally {
      source.delete();
      broken.delete();
    }
  }

  @Test
  public void mainThreadCannotWaitForABusyDecoder() throws Exception {
    CountDownLatch held = new CountDownLatch(1), release = new CountDownLatch(1);
    Thread busy =
        new Thread(
            () -> {
              synchronized (NativeDocuments.class) {
                held.countDown();
                try {
                  release.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
              }
            });
    busy.start();
    assertTrue(held.await(1, TimeUnit.SECONDS));
    long start = SystemClock.elapsedRealtime();
    try {
      instr.runOnMainSync(
          () -> {
            try {
              NativeDocuments.request(NativeDocuments.TIFF, new File("unused"), null);
              fail();
            } catch (IOException expected) {
            }
          });
      assertTrue(
          "The UI waited for background decoding", SystemClock.elapsedRealtime() - start < 1000);
    } finally {
      release.countDown();
      busy.join(1000);
    }
  }

  @Test
  public void obsoleteReaderRequestsDoNotOpenDeletedFiles() throws Exception {
    CountDownLatch blocked = new CountDownLatch(1), release = new CountDownLatch(1);
    MainActivity.worker.execute(
        () -> {
          blocked.countDown();
          try {
            release.await(10, TimeUnit.SECONDS);
          } catch (InterruptedException ignored) {
          }
        });
    assertTrue(blocked.await(2, TimeUnit.SECONDS));
    instr.runOnMainSync(
        () -> {
          for (int i = 0; i < 50; i++) a.reader.show("missing.pdf", 0);
          a.library();
        });
    release.countDown();
    MainActivity.worker.submit(() -> {}).get(5, TimeUnit.SECONDS);
    instr.waitForIdleSync();
    assertNull(a.current);
  }
}
