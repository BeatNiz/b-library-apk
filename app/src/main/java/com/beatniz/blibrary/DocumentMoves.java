package com.beatniz.blibrary;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.*;
import java.security.*;
import java.util.Arrays;
import org.json.*;

/** A verified destination is journaled before deletion so retries survive process death. */
final class DocumentMoves {
  private final ContentResolver resolver;
  private final SharedPreferences preferences;

  DocumentMoves(Context context, SharedPreferences preferences) {
    resolver = context.getContentResolver();
    this.preferences = preferences;
  }

  void move(String id, Uri parent, String name, String mime) throws Exception {
    String pending = preferences.getString("move." + id, null);
    if (pending != null) {
      JSONObject record = new JSONObject(pending);
      if (record.has("digest")) {
        finish(id, record);
        if (same(Uri.parse(record.getString("parent")), parent)) return;
      } else {
        Uri unfinished = Uri.parse(record.getString("target"));
        if (exists(unfinished) && !DocumentsContract.deleteDocument(resolver, unfinished))
          throw new UiException("No se pudo retirar la copia incompleta.");
        if (!preferences.edit().remove("move." + id).commit())
          throw new UiException("No se pudo reiniciar el movimiento.");
      }
    }
    String source = preferences.getString("uri." + id, "");
    if (source.isEmpty()) throw new UiException("Localiza primero el original de %1$s", name);
    Uri original = Uri.parse(source);
    if (contains(parent, original)) return;
    Uri target = DocumentsContract.createDocument(resolver, parent, mime, name);
    if (target == null) throw new UiException("No se pudo crear %1$s", name);
    if (same(original, target)) throw new UiException("El proveedor devolvió el archivo original.");
    JSONObject record =
        new JSONObject()
            .put("source", original.toString())
            .put("target", target.toString())
            .put("parent", parent.toString());
    if (!preferences.edit().putString("move." + id, record.toString()).commit()) {
      DocumentsContract.deleteDocument(resolver, target);
      throw new UiException("No se pudo registrar el movimiento.");
    }
    byte[] digest;
    try {
      MessageDigest sha = MessageDigest.getInstance("SHA-256");
      try (InputStream in = new DigestInputStream(input(original), sha);
          OutputStream out = output(target)) {
        Transfers.copy(in, out);
      }
      digest = sha.digest();
      if (!Arrays.equals(digest, hash(target)))
        throw new UiException("La copia no coincide con el original.");
    } catch (Exception error) {
      try {
        if (DocumentsContract.deleteDocument(resolver, target))
          preferences.edit().remove("move." + id).commit();
      } catch (Exception cleanup) {
        error.addSuppressed(cleanup);
      }
      throw error;
    }
    record.put("digest", android.util.Base64.encodeToString(digest, android.util.Base64.NO_WRAP));
    if (!preferences.edit().putString("move." + id, record.toString()).commit()) {
      throw new UiException(
          "Copia verificada. No se pudo registrar el movimiento. El original se conserva.");
    }
    finish(id, record);
  }

  private void finish(String id, JSONObject record) throws Exception {
    Uri original = Uri.parse(record.getString("source"));
    Uri target = Uri.parse(record.getString("target"));
    byte[] expected =
        android.util.Base64.decode(record.getString("digest"), android.util.Base64.NO_WRAP);
    if (!Arrays.equals(expected, hash(target)))
      throw new UiException("El destino ha cambiado. Se conserva el original.");
    if (exists(original)) {
      if (!Arrays.equals(expected, hash(original)))
        throw new UiException("El original ha cambiado. Localiza la versión que deseas conservar.");
      if (!DocumentsContract.deleteDocument(resolver, original))
        throw new UiException(
            "Copia verificada. El proveedor conservó el original. Puedes reintentar.");
    }
    if (!preferences.edit().putString("uri." + id, target.toString()).remove("move." + id).commit())
      throw new UiException("El destino está verificado. Reintenta para completar su registro.");
  }

  private boolean contains(Uri parent, Uri original) throws IOException {
    if (!parent.getAuthority().equals(original.getAuthority())) return false;
    Uri children =
        (parent.getPathSegments().size() >= 2 && "tree".equals(parent.getPathSegments().get(0)))
            ? DocumentsContract.buildChildDocumentsUriUsingTree(
                parent, DocumentsContract.getDocumentId(parent))
            : DocumentsContract.buildChildDocumentsUri(
                parent.getAuthority(), DocumentsContract.getDocumentId(parent));
    try (Cursor cursor =
        resolver.query(
            children,
            new String[] {DocumentsContract.Document.COLUMN_DOCUMENT_ID},
            null,
            null,
            null)) {
      if (cursor == null) throw new UiException("No se pudo consultar el destino.");
      while (cursor.moveToNext())
        if (DocumentsContract.getDocumentId(original).equals(cursor.getString(0))) return true;
    }
    return false;
  }

  static boolean same(Uri first, Uri second) {
    if (first.equals(second)) return true;
    if (first.getAuthority() == null || !first.getAuthority().equals(second.getAuthority()))
      return false;
    try {
      return DocumentsContract.getDocumentId(first).equals(DocumentsContract.getDocumentId(second));
    } catch (IllegalArgumentException unsupported) {
      return false;
    }
  }

  private boolean exists(Uri document) throws IOException {
    try (InputStream ignored = input(document)) {
      return true;
    } catch (FileNotFoundException missing) {
      return false;
    }
  }

  private InputStream input(Uri uri) throws IOException {
    InputStream stream = resolver.openInputStream(uri);
    if (stream == null) throw new UiException("Documento inaccesible.");
    return stream;
  }

  private OutputStream output(Uri uri) throws IOException {
    OutputStream stream = resolver.openOutputStream(uri, "wt");
    if (stream == null) throw new UiException("Destino inaccesible.");
    return stream;
  }

  private byte[] hash(Uri uri) throws Exception {
    MessageDigest sha = MessageDigest.getInstance("SHA-256");
    try (InputStream stream = new DigestInputStream(input(uri), sha)) {
      byte[] buffer = new byte[65536];
      while (stream.read(buffer) != -1) {
        Operation.check();
      }
    }
    return sha.digest();
  }
}
