package com.beatniz.blibrary;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.*;
import me.zhanghai.android.libarchive.Archive;
import me.zhanghai.android.libarchive.ArchiveEntry;

final class ComicArchive {
  static boolean image(String path) {
    String name = "/" + path.toLowerCase(Locale.ROOT).replace('\\', '/');
    return !name.contains("/__macosx/")
        && !name.contains("/._")
        && name.matches(".*\\.(jpeg|jpg|jfif|png|bmp|gif|webp|avif|tif|tiff|tif|tiff)$");
  }

  // Convert once on import so that solid archives also support fast random page access.
  static void unpack(File source, File target) throws IOException {
    NativeDocuments.rar(source, target);
  }

  static void unpackDescriptor(int source, OutputStream target) throws IOException {
    long archive = Archive.readNew();
    try (ZipOutputStream zip = new ZipOutputStream(target)) {
      Archive.readSupportFormatRar(archive);
      Archive.readSupportFormatRar5(archive);
      Archive.readSupportFormatTar(archive);
      Archive.readSupportFormat7zip(archive);
      Archive.readOpenFd(archive, source, 65536);
      ByteBuffer buffer = ByteBuffer.allocate(65536);
      long total = 0, entry;
      int scanned = 0;
      while ((entry = Archive.readNextHeader(archive)) != 0) {
        Operation.check();
        if (++scanned > InputLimits.ENTRIES)
          throw new UiException("El cómic supera el límite de importación.");
        String path = ArchiveEntry.pathnameUtf8(entry);
        if (path == null
            || (!image(path) && !path.toLowerCase(Locale.ROOT).endsWith("comicinfo.xml"))) continue;
        if (ArchiveEntry.isDataEncrypted(entry)) throw new UiException("El cómic está cifrado.");
        zip.putNextEntry(new ZipEntry(path));
        long size = 0;
        while (true) {
          Operation.check();
          buffer.clear();
          Archive.readData(archive, buffer);
          int n = buffer.position();
          if (n == 0) break;
          size += n;
          total += n;
          if (size > 128L * 1024 * 1024 || total > 4L * 1024 * 1024 * 1024)
            throw new UiException("El cómic supera el límite de importación.");
          zip.write(buffer.array(), 0, n);
        }
        zip.closeEntry();
      }
    } finally {
      Archive.readFree(archive);
    }
  }

  // RAR5 stored blocks, as used by conversion.py on desktop.
  static void number(OutputStream out, long n) throws IOException {
    while (n >= 128) {
      out.write((int) (n & 127) | 128);
      n >>>= 7;
    }
    out.write((int) n);
  }

  static void little(OutputStream out, long n) throws IOException {
    for (int i = 0; i < 4; i++) out.write((int) (n >>> (8 * i)));
  }

  static void block(OutputStream out, byte[] header) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    number(bytes, header.length);
    bytes.write(header);
    CRC32 crc = new CRC32();
    crc.update(bytes.toByteArray());
    little(out, crc.getValue());
    bytes.writeTo(out);
  }

  static void start(OutputStream out) throws IOException {
    out.write(new byte[] {82, 97, 114, 33, 26, 7, 1, 0});
    block(out, new byte[] {1, 0, 0});
  }

  static void entry(OutputStream out, String name, byte[] data) throws IOException {
    CRC32 crc = new CRC32();
    crc.update(data);
    entryHeader(out, name, data.length, crc.getValue());
    out.write(data);
  }

  static void entry(OutputStream out, String name, File data) throws IOException {
    CRC32 crc = new CRC32();
    byte[] buf = new byte[65536];
    int n;
    try (InputStream in = new FileInputStream(data)) {
      while ((n = in.read(buf)) != -1) crc.update(buf, 0, n);
    }
    entryHeader(out, name, data.length(), crc.getValue());
    try (InputStream in = new FileInputStream(data)) {
      Transfers.copy(in, out);
    }
  }

  static void entryHeader(OutputStream out, String name, long size, long crc) throws IOException {
    ByteArrayOutputStream h = new ByteArrayOutputStream();
    byte[] filename = name.getBytes(StandardCharsets.UTF_8);
    h.write(2);
    h.write(2);
    number(h, size);
    h.write(4);
    number(h, size);
    h.write(32);
    little(h, crc);
    h.write(0);
    h.write(0);
    number(h, filename.length);
    h.write(filename);
    block(out, h.toByteArray());
  }

  static void finish(OutputStream out) throws IOException {
    block(out, new byte[] {5, 0, 0});
  }
}
