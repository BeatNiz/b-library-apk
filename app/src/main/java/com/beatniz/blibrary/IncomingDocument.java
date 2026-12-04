package com.beatniz.blibrary;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.*;
import java.io.*;

/** User-selected document intents. Imported copies outlive temporary provider grants. */
final class IncomingDocument {
  static boolean accepted(Uri uri) {
    if (uri == null) return false;
    if ("content".equals(uri.getScheme())) return uri.getAuthority() != null;
    if (!"file".equals(uri.getScheme())) return false;
    try {
      String root =
          android.os.Environment.getExternalStorageDirectory().getCanonicalPath() + File.separator;
      return new File(uri.getPath()).getCanonicalPath().startsWith(root);
    } catch (Exception e) {
      return false;
    }
  }

  static boolean receive(MainActivity a, Intent intent) {
    if (intent == null
        || !Intent.ACTION_VIEW.equals(intent.getAction())
        || !accepted(intent.getData())) return false;
    Uri uri = intent.getData();
    if ((intent.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0)
      try {
        a.getContentResolver()
            .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
      } catch (SecurityException ignored) {
      }
    a.setIntent(new Intent(a, MainActivity.class));
    a.library();
    open(a, uri, "");
    return true;
  }

  static void open(MainActivity a, Uri uri, String password) {
    a.cancellable(
        () -> {
          try {
            a.files.importOne(uri, a.name(uri), "", password);
          } catch (com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException locked) {
            return null;
          }
          for (String id : a.collection.ids()) {
            String linked = a.get("uri", id);
            if (linked.equals(uri.toString())
                || !linked.isEmpty() && DocumentMoves.same(Uri.parse(linked), uri)) return id;
          }
          throw new UiException("Documento inaccesible.");
        },
        id -> {
          if (id != null) {
            a.read(id, a.page(id));
            return;
          }
          EditText value = new EditText(a);
          value.setInputType(129);
          new AppDialogs(a)
              .setTitle(a.t("Contraseña de %1$s", a.name(uri)))
              .setView(value)
              .setPositiveButton(a.t("Abrir"), (d, w) -> open(a, uri, value.getText().toString()))
              .setNegativeButton(a.t("Cancelar"), null)
              .show();
        });
  }
}
