package com.beatniz.blibrary;

import android.util.JsonReader;
import android.util.JsonToken;
import java.io.*;

/** Budgets apply to bytes actually read, never just provider or ZIP metadata. */
final class InputLimits {
  static final long DOCUMENT = 4L << 30, IMAGE = 128L << 20, FONT = 32L << 20;
  static final int ENTRIES = 20000, JSON_BYTES = 32 << 20;

  static void copy(InputStream in, OutputStream out, long maximum) throws IOException {
    if (in == null) throw new UiException("Documento inaccesible.");
    byte[] buffer = new byte[65536];
    long total = 0;
    while (true) {
      Operation.check();
      int n = in.read(buffer, 0, (int) Math.min(buffer.length, maximum - total + 1));
      if (n == -1) return;
      if (n == 0) {
        int value = in.read();
        if (value == -1) return;
        buffer[0] = (byte) value;
        n = 1;
      }
      total += n;
      if (total > maximum) throw new UiException("El archivo supera el límite de seguridad.");
      out.write(buffer, 0, n);
    }
  }

  // Android's JSONObject parser is recursive. Reject excessive nesting before entering it.
  static void json(String text) throws IOException {
    try (JsonReader reader = new JsonReader(new StringReader(text))) {
      reader.setLenient(false);
      int depth = 0, tokens = 0;
      while (true) {
        JsonToken token = reader.peek();
        if (token == JsonToken.END_DOCUMENT) return;
        if (++tokens > 250000) throw new UiException("Archivo de metadatos demasiado grande.");
        switch (token) {
          case BEGIN_ARRAY:
            reader.beginArray();
            depth++;
            break;
          case BEGIN_OBJECT:
            reader.beginObject();
            depth++;
            break;
          case END_ARRAY:
            reader.endArray();
            depth--;
            break;
          case END_OBJECT:
            reader.endObject();
            depth--;
            break;
          case NAME:
            reader.nextName();
            break;
          default:
            reader.skipValue();
            break;
        }
        if (depth > 48) throw new UiException("Archivo de metadatos demasiado grande.");
      }
    }
  }
}
