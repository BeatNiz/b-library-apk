package com.beatniz.blibrary;

import java.io.*;
import java.util.Locale;

final class BookFormats {
  static final String[] ALL = {"PDF", "CBZ", "CBR", "CBT", "CB7", "EPUB", "FB2", "TXT"};

  static String extension(String name) {
    String lower = name.toLowerCase(Locale.ROOT);
    for (String ext : ALL)
      if (lower.endsWith("." + ext.toLowerCase(Locale.ROOT)))
        return "." + ext.toLowerCase(Locale.ROOT);
    return "";
  }

  static String mimeExtension(String mime) {
    if (mime == null) return "";
    switch (mime.toLowerCase(Locale.ROOT)) {
      case "application/pdf":
        return ".pdf";
      case "application/epub+zip":
        return ".epub";
      case "application/x-fictionbook+xml":
      case "application/x-fictionbook":
        return ".fb2";
      case "text/plain":
        return ".txt";
      case "application/vnd.comicbook+zip":
      case "application/x-cbz":
        return ".cbz";
      case "application/vnd.comicbook-rar":
      case "application/x-cbr":
        return ".cbr";
      case "application/x-cbt":
        return ".cbt";
      case "application/x-cb7":
        return ".cb7";
      default:
        return "";
    }
  }

  static boolean ebook(String name) {
    return name.toLowerCase(Locale.ROOT).matches(".*\\.(epub|fb2|txt)");
  }

  static boolean pdfPages(String name) {
    return name.endsWith(".pdf") || ebook(name);
  }

  static synchronized File readable(File source) throws IOException {
    boolean ebook = ebook(source.getName());
    if (!ebook && !source.getName().matches(".*\\.(cbt|cb7)")) return source;
    File cache =
        new File(
            LibraryApplication.cache,
            "read-"
                + source.getName()
                + "-"
                + source.length()
                + "-"
                + source.lastModified()
                + (ebook ? ".pdf" : ".zip"));
    if (cache.isFile()) return cache;
    File temp = File.createTempFile("reading-", ".tmp", LibraryApplication.cache);
    try {
      if (ebook) Ebooks.convert(source, source.getName(), temp);
      else ComicArchive.unpack(source, temp);
      if (!temp.renameTo(cache)) throw new IOException("Cannot cache document");
      return cache;
    } finally {
      temp.delete();
    }
  }
}
