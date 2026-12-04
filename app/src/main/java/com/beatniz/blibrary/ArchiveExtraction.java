package com.beatniz.blibrary;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.OperationCanceledException;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.zip.*;
import me.zhanghai.android.libarchive.Archive;
import me.zhanghai.android.libarchive.ArchiveEntry;

/** Decode with no app permissions, validate completely, then copy into a new SAF directory. */
final class ArchiveExtraction {
  static final int INVALID = 1, UNSAFE = 2, ENCRYPTED = 3, LIMIT = 4;
  static final long MAX_FILE = 1L << 30, MAX_TOTAL = 4L << 30;
  static final int MAX_ENTRIES = 20000, MAX_PATH = 1024, MAX_DEPTH = 32;

  static final class Rejected extends IOException {
    final int reason;

    Rejected(int reason) {
      this.reason = reason;
    }
  }

  static UiException error(int reason) {
    switch (reason) {
      case UNSAFE:
        return new UiException(
            "El comprimido contiene rutas, enlaces o entradas repetidas no permitidas.");
      case ENCRYPTED:
        return new UiException("La extracción de archivos con contraseña no está disponible.");
      case LIMIT:
        return new UiException("El comprimido supera los límites de extracción.");
      default:
        return new UiException(
            "No se pudo leer el comprimido. Comprueba que sea ZIP, RAR o 7Z, que esté completo y"
                + " que no tenga contraseña.");
    }
  }

  static String path(String name) throws Rejected {
    if (name == null || name.isEmpty() || name.length() > MAX_PATH) throw new Rejected(UNSAFE);
    String value =
        java.text.Normalizer.normalize(name.replace('\\', '/'), java.text.Normalizer.Form.NFC);
    if (value.endsWith("/")) value = value.substring(0, value.length() - 1);
    String[] parts = value.split("/", -1);
    if (parts.length > MAX_DEPTH) throw new Rejected(LIMIT);
    for (String part : parts) {
      if (part.isEmpty()
          || part.equals(".")
          || part.equals("..")
          || part.length() > 240
          || part.endsWith(".")
          || part.endsWith(" ")
          || part.indexOf(':') >= 0) throw new Rejected(UNSAFE);
      for (int i = 0; i < part.length(); i++)
        if (Character.isISOControl(part.charAt(i))) throw new Rejected(UNSAFE);
    }
    return value;
  }

  // Include implicit parent directories, detect case-insensitive collisions and file/dir conflicts.
  static final class Inventory {
    final Map<String, Boolean> paths = new HashMap<>();
    final Map<String, String> spelling = new HashMap<>();
    final Set<String> explicit = new HashSet<>();
    int entries;
    long total;

    String add(String name, boolean directory, long size) throws Rejected {
      String value = path(name);
      if (++entries > MAX_ENTRIES || size < 0 || size > MAX_FILE || total + size > MAX_TOTAL)
        throw new Rejected(LIMIT);
      total += size;
      String[] parts = value.split("/");
      String current = "";
      for (int i = 0; i < parts.length; i++) {
        current += (current.isEmpty() ? "" : "/") + parts[i];
        String key = current.toLowerCase(Locale.ROOT);
        boolean dir = i < parts.length - 1 || directory;
        Boolean old = paths.put(key, dir);
        String original = spelling.put(key, current);
        if ((old != null && old != dir) || (original != null && !original.equals(current)))
          throw new Rejected(UNSAFE);
        if (i == parts.length - 1 && !explicit.add(key)) throw new Rejected(UNSAFE);
        if (paths.size() > MAX_ENTRIES) throw new Rejected(LIMIT);
      }
      return value;
    }
  }

  /** Called only inside NativeDocumentService; it receives FDs, never filesystem paths. */
  static void decode(int fd, OutputStream output) throws IOException {
    long archive = Archive.readNew();
    try (ZipOutputStream zip = new ZipOutputStream(output)) {
      zip.setLevel(0);
      Archive.readSupportFormatZip(archive);
      Archive.readSupportFormatRar(archive);
      Archive.readSupportFormatRar5(archive);
      Archive.readSupportFormat7zip(archive);
      Archive.readOpenFd(archive, fd, 65536);
      Inventory inventory = new Inventory();
      ByteBuffer buffer = ByteBuffer.allocate(65536);
      long entry, total = 0;
      while ((entry = Archive.readNextHeader(archive)) != 0) {
        if (ArchiveEntry.isEncrypted(entry)) throw new Rejected(ENCRYPTED);
        int type = ArchiveEntry.filetype(entry);
        boolean dir = type == ArchiveEntry.AE_IFDIR;
        if ((!dir && type != ArchiveEntry.AE_IFREG)
            || ArchiveEntry.hardlinkIsSet(entry)
            || ArchiveEntry.symlink(entry) != null) throw new Rejected(UNSAFE);
        long expected = ArchiveEntry.sizeIsSet(entry) ? ArchiveEntry.size(entry) : 0;
        String name = inventory.add(ArchiveEntry.pathnameUtf8(entry), dir, expected);
        zip.putNextEntry(new ZipEntry(name + (dir ? "/" : "")));
        long size = 0;
        while (true) {
          buffer.clear();
          Archive.readData(archive, buffer);
          int n = buffer.position();
          if (n == 0) break;
          size += n;
          total += n;
          if (dir || size > MAX_FILE || total > MAX_TOTAL) throw new Rejected(LIMIT);
          zip.write(buffer.array(), 0, n);
        }
        if (ArchiveEntry.sizeIsSet(entry) && size != expected) throw new Rejected(INVALID);
        zip.closeEntry();
      }
      if (Archive.readHasEncryptedEntries(archive) > 0) throw new Rejected(ENCRYPTED);
    } finally {
      Archive.readFree(archive);
    }
  }

  static final class Result {
    Uri directory;
    String name = "";
    int files;
    final List<Uri> books = new ArrayList<>();
    Exception failure;
    boolean cleanupFailed;
  }

  static Result run(MainActivity a, Uri source, Uri tree, String name) throws Exception {
    File raw = File.createTempFile("extract-input-", ".archive", a.getCacheDir());
    File normal = File.createTempFile("extract-output-", ".zip", a.getCacheDir());
    try {
      try (InputStream in = a.getContentResolver().openInputStream(source);
          OutputStream out = new FileOutputStream(raw)) {
        InputLimits.copy(in, out, InputLimits.DOCUMENT);
      }
      NativeDocuments.request(NativeDocuments.ARCHIVE, raw, normal);
      Operation.check();
      return extract(a, normal, tree, name);
    } finally {
      raw.delete();
      normal.delete();
    }
  }

  static Result extract(Context context, File normal, Uri tree, String name) throws Exception {
    ContentResolver resolver = context.getContentResolver();
    Result result = new Result();
    // Treat the isolated decoder's output as untrusted too. No destination writes before
    // validation.
    try (ZipFile zip = new ZipFile(normal)) {
      Inventory inventory = new Inventory();
      Enumeration<? extends ZipEntry> check = zip.entries();
      while (check.hasMoreElements()) {
        Operation.check();
        ZipEntry e = check.nextElement();
        inventory.add(e.getName(), e.isDirectory(), e.getSize());
      }
      if (inventory.entries == 0) throw new UiException("El comprimido está vacío.");
      Operation.check();
      Uri parent =
          isTree(tree)
              ? DocumentsContract.buildDocumentUriUsingTree(
                  tree, DocumentsContract.getTreeDocumentId(tree))
              : tree;
      Set<String> names = children(resolver, parent);
      String stem = folderName(name), candidate = stem;
      int suffix = 1;
      while (names.contains(candidate.toLowerCase(Locale.ROOT)))
        candidate = stem + " (" + (++suffix) + ")";
      result.directory = create(resolver, parent, Document.MIME_TYPE_DIR, candidate);
      result.name = candidate;
      Map<String, Uri> directories = new HashMap<>();
      directories.put("", result.directory);
      Uri unfinished = null;
      long total = 0;
      try {
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements()) {
          Operation.check();
          ZipEntry e = entries.nextElement();
          String value = path(e.getName());
          String[] parts = value.split("/");
          String folder = "";
          Uri dir = result.directory;
          for (int i = 0; i < parts.length - (e.isDirectory() ? 0 : 1); i++) {
            folder += (folder.isEmpty() ? "" : "/") + parts[i];
            Uri next = directories.get(folder);
            if (next == null) {
              next = create(resolver, dir, Document.MIME_TYPE_DIR, parts[i]);
              directories.put(folder, next);
            }
            dir = next;
          }
          if (e.isDirectory()) continue;
          String filename = parts[parts.length - 1];
          int dot = filename.lastIndexOf('.');
          String mime =
              MimeTypeMap.getSingleton()
                  .getMimeTypeFromExtension(
                      dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT));
          unfinished =
              create(resolver, dir, mime == null ? "application/octet-stream" : mime, filename);
          CRC32 crc = new CRC32();
          long size = 0;
          byte[] buffer = new byte[65536];
          try (InputStream in = zip.getInputStream(e);
              OutputStream out = resolver.openOutputStream(unfinished, "wt")) {
            if (out == null) throw new UiException("Destino inaccesible.");
            int count;
            while ((count = in.read(buffer)) != -1) {
              Operation.check();
              size += count;
              total += count;
              if (size > MAX_FILE || total > MAX_TOTAL) throw error(LIMIT);
              crc.update(buffer, 0, count);
              out.write(buffer, 0, count);
            }
          }
          if (size != e.getSize() || crc.getValue() != e.getCrc()) throw error(INVALID);
          // Some document providers report success before truncating data. Reopen before accepting
          // it.
          CRC32 written = new CRC32();
          long verified = 0;
          try (InputStream in = resolver.openInputStream(unfinished)) {
            if (in == null) throw new UiException("Destino inaccesible.");
            int count;
            while ((count = in.read(buffer)) != -1) {
              Operation.check();
              verified += count;
              if (verified > size) throw new UiException("La copia no coincide con el original.");
              written.update(buffer, 0, count);
            }
          }
          if (verified != size || written.getValue() != crc.getValue())
            throw new UiException("La copia no coincide con el original.");
          result.files++;
          if (!BookFormats.extension(filename).isEmpty()) result.books.add(unfinished);
          unfinished = null;
        }
      } catch (Exception failure) {
        result.failure = failure;
        if (unfinished != null) {
          try {
            result.cleanupFailed = !DocumentsContract.deleteDocument(resolver, unfinished);
          } catch (Exception ignored) {
            result.cleanupFailed = true;
          }
        }
      }
    }
    return result;
  }

  private static Set<String> children(ContentResolver resolver, Uri parent) throws IOException {
    Uri children =
        isTree(parent)
            ? DocumentsContract.buildChildDocumentsUriUsingTree(
                parent, DocumentsContract.getDocumentId(parent))
            : DocumentsContract.buildChildDocumentsUri(
                parent.getAuthority(), DocumentsContract.getDocumentId(parent));
    Set<String> names = new HashSet<>();
    try (Cursor cursor =
        resolver.query(children, new String[] {Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
      if (cursor == null) throw new UiException("Carpeta inaccesible.");
      while (cursor.moveToNext()) {
        Operation.check();
        names.add(cursor.getString(0).toLowerCase(Locale.ROOT));
        if (names.size() > 100000) throw error(LIMIT);
      }
    }
    return names;
  }

  private static Uri create(ContentResolver resolver, Uri parent, String mime, String name)
      throws Exception {
    // Never request an already existing name, even on providers that overwrite in createDocument.
    if (children(resolver, parent).contains(name.toLowerCase(Locale.ROOT))) throw error(UNSAFE);
    Uri created = DocumentsContract.createDocument(resolver, parent, mime, name);
    if (created == null || DocumentMoves.same(created, parent))
      throw new UiException("No se pudo crear %1$s", name);
    return created;
  }

  private static boolean isTree(Uri uri) {
    return uri.getPathSegments().size() >= 2 && "tree".equals(uri.getPathSegments().get(0));
  }

  static String folderName(String name) {
    int dot = name.lastIndexOf('.');
    String value =
        (dot > 0 ? name.substring(0, dot) : name)
            .replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_")
            .trim();
    if (value.length() > 100) value = value.substring(0, 100);
    while (value.endsWith(".")) value = value.substring(0, value.length() - 1);
    return value.isEmpty() ? "B-Library" : value;
  }

  static void showResult(MainActivity a, Result result) {
    String title =
        result.failure == null
            ? a.t("Extracción terminada")
            : result.failure instanceof OperationCanceledException
                ? a.t("Extracción cancelada")
                : a.t("Extracción incompleta");
    String message =
        a.t(
            "Archivos extraídos: %1$d\nCarpeta: %2$s\nEl comprimido original se conserva.",
            result.files, result.name);
    if (result.failure != null && !(result.failure instanceof OperationCanceledException))
      message += "\n\n" + a.error(result.failure);
    if (result.cleanupFailed)
      message +=
          "\n\n"
              + a.t(
                  "El proveedor no permitió retirar el archivo incompleto. Revísalo en la carpeta"
                      + " de destino.");
    android.app.AlertDialog.Builder dialog =
        new AppDialogs(a)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton(a.t("Cerrar"), null);
    if (!result.books.isEmpty())
      dialog.setPositiveButton(
          a.t("Añadir documentos a la biblioteca"), (d, w) -> a.files.importBooks(result.books));
    dialog.show();
  }
}
