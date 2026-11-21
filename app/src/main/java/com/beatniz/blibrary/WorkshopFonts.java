package com.beatniz.blibrary;

import android.content.Context;
import android.graphics.Typeface;

final class WorkshopFonts {
  static final java.util.concurrent.ConcurrentHashMap<String, Typeface> faces =
      new java.util.concurrent.ConcurrentHashMap<>();

  static void init(Context context) {
    String[][] names = {
      {"Comic Neue", "comicneue/ComicNeue-Regular.ttf"},
      {"Bangers", "bangers/Bangers-Regular.ttf"},
      {"Kalam", "kalam/Kalam-Regular.ttf"}
    };
    for (String[] f : names)
      faces.put(f[0], Typeface.createFromAsset(context.getAssets(), "fonts/" + f[1]));
    java.io.File[] custom = new java.io.File(context.getFilesDir(), "fonts").listFiles();
    if (custom != null)
      for (java.io.File f : custom)
        if (!f.getName().endsWith(".tmp"))
          try {
            faces.put(f.getName(), Typeface.createFromFile(f));
          } catch (RuntimeException ignored) {
          }
  }

  static String add(MainActivity a, android.net.Uri uri) throws Exception {
    String name = a.name(uri), suffix = name.toLowerCase(java.util.Locale.ROOT);
    if (!suffix.endsWith(".ttf") && !suffix.endsWith(".otf"))
      throw new UiException("Selecciona una fuente TTF u OTF.");
    java.io.File dir = new java.io.File(a.getFilesDir(), "fonts");
    if (!dir.isDirectory() && !dir.mkdirs()) throw new UiException("No se pudo crear la carpeta.");
    java.io.File stage = java.io.File.createTempFile("font-", ".tmp", dir);
    try {
      try (java.io.InputStream in = a.getContentResolver().openInputStream(uri);
          java.io.OutputStream out = new java.io.FileOutputStream(stage)) {
        InputLimits.copy(in, out, InputLimits.FONT);
      }
      Typeface face = Typeface.createFromFile(stage);
      String base = new java.io.File(name).getName();
      java.io.File dest = new java.io.File(dir, base);
      if (!stage.renameTo(dest)) throw new UiException("No se pudo guardar la fuente.");
      faces.put(base, face);
      return base;
    } finally {
      stage.delete();
    }
  }

  static Typeface get(String name) {
    return faces.containsKey(name) ? faces.get(name) : Typeface.create(name, Typeface.NORMAL);
  }
}
