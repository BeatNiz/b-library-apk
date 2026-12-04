package com.beatniz.blibrary;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;

/** Isolated test documents. "retry-" rejects its first delete to emulate a provider failure. */
public class MoveTestProvider extends ContentProvider {
  @Override
  public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
    try {
      String id = DocumentsContract.getDocumentId(uri);
      return "children".equals(uri.getLastPathSegment())
          ? queryChildDocuments(id, projection, sort)
          : queryDocument(id, projection);
    } catch (FileNotFoundException e) {
      throw new IllegalStateException(e);
    }
  }

  @Override
  public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    return openDocument(DocumentsContract.getDocumentId(uri), mode, null);
  }

  @Override
  public Bundle call(String method, String arg, Bundle extras) {
    try {
      Uri uri = extras.getParcelable("uri");
      String id = DocumentsContract.getDocumentId(uri);
      Bundle result = new Bundle();
      if ("android:createDocument".equals(method)) {
        String created =
            createDocument(
                id,
                extras.getString(Document.COLUMN_MIME_TYPE),
                extras.getString(Document.COLUMN_DISPLAY_NAME));
        result.putParcelable("uri", DocumentsContract.buildDocumentUri(AUTHORITY, created));
      } else if ("android:deleteDocument".equals(method)) {
        deleteDocument(id);
      } else throw new UnsupportedOperationException(method);
      return result;
    } catch (FileNotFoundException e) {
      throw new IllegalStateException(e);
    }
  }

  @Override
  public String getType(Uri uri) {
    return "application/pdf";
  }

  @Override
  public Uri insert(Uri uri, ContentValues values) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int update(Uri uri, ContentValues values, String where, String[] args) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int delete(Uri uri, String where, String[] args) {
    throw new UnsupportedOperationException();
  }

  private File root;
  static final String AUTHORITY = BuildConfig.APPLICATION_ID + ".test.documents";

  public boolean onCreate() {
    root = new File(getContext().getCacheDir(), "moves");
    root.mkdirs();
    return true;
  }

  private File file(String id) throws FileNotFoundException {
    File f = new File(root, id);
    try {
      if (!f.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator))
        throw new FileNotFoundException();
    } catch (IOException e) {
      throw new FileNotFoundException(id);
    }
    return f;
  }

  private MatrixCursor cursor(String[] projection) {
    return new MatrixCursor(
        projection == null
            ? new String[] {
              Document.COLUMN_DOCUMENT_ID,
              Document.COLUMN_DISPLAY_NAME,
              Document.COLUMN_MIME_TYPE,
              Document.COLUMN_FLAGS,
              Document.COLUMN_SIZE
            }
            : projection);
  }

  private void row(MatrixCursor c, String id) throws FileNotFoundException {
    File f = file(id);
    if (!f.exists()) return;
    MatrixCursor.RowBuilder b = c.newRow();
    for (String col : c.getColumnNames()) {
      Object value = null;
      if (col.equals(Document.COLUMN_DOCUMENT_ID)) value = id;
      if (col.equals(Document.COLUMN_DISPLAY_NAME)) value = f.getName();
      if (col.equals(Document.COLUMN_MIME_TYPE))
        value = f.isDirectory() ? Document.MIME_TYPE_DIR : "application/pdf";
      if (col.equals(Document.COLUMN_FLAGS))
        value =
            Document.FLAG_SUPPORTS_WRITE
                | Document.FLAG_SUPPORTS_DELETE
                | Document.FLAG_DIR_SUPPORTS_CREATE;
      if (col.equals(Document.COLUMN_SIZE)) value = f.length();
      b.add(value);
    }
  }

  public Cursor queryRoots(String[] projection) {
    return new MatrixCursor(new String[] {"root_id"});
  }

  public Cursor queryDocument(String id, String[] projection) throws FileNotFoundException {
    MatrixCursor c = cursor(projection);
    row(c, id);
    return c;
  }

  public Cursor queryChildDocuments(String id, String[] projection, String sort)
      throws FileNotFoundException {
    MatrixCursor c = cursor(projection);
    File dir = file(id);
    dir.mkdirs();
    File[] files = dir.listFiles();
    if (files != null) for (File f : files) row(c, id + "/" + f.getName());
    return c;
  }

  public String createDocument(String parent, String mime, String name)
      throws FileNotFoundException {
    File dir = file(parent);
    dir.mkdirs();
    File f = new File(dir, name);
    int n = 0;
    while (f.exists()) f = new File(dir, name + "-" + (++n));
    try {
      if (mime.equals(Document.MIME_TYPE_DIR)) f.mkdirs();
      else f.createNewFile();
    } catch (IOException e) {
      throw new FileNotFoundException(e.toString());
    }
    return parent + "/" + f.getName();
  }

  public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal)
      throws FileNotFoundException {
    if (mode.equals("r") && file(id).getName().equals("truncate-extract.bin")) {
      try (RandomAccessFile broken = new RandomAccessFile(file(id), "rw")) {
        broken.setLength(0);
      } catch (IOException e) {
        throw new FileNotFoundException(e.toString());
      }
    }
    return ParcelFileDescriptor.open(file(id), ParcelFileDescriptor.parseMode(mode));
  }

  public void deleteDocument(String id) throws FileNotFoundException {
    File f = file(id);
    if (f.getName().startsWith("retry-")) {
      File once = new File(root, "delete-failed-" + f.getName());
      if (!once.exists()) {
        try {
          once.createNewFile();
        } catch (IOException ignored) {
        }
        throw new FileNotFoundException("Fallo de eliminación simulado");
      }
    }
    if (!f.delete()) throw new FileNotFoundException(id);
  }
}
