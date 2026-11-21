package com.beatniz.blibrary;

import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import java.io.*;

final class PdfDocuments {
  static PDDocument open(File file) throws IOException {
    return open(file, "");
  }

  static PDDocument open(File file, String password) throws IOException {
    return PDDocument.load(file, password, memory(file.getParentFile()));
  }

  static MemoryUsageSetting memory(File directory) {
    // Bound PDFBox's stream buffers. Object trees and native rendering have separate costs.
    return MemoryUsageSetting.setupMixed(16L << 20, 512L << 20).setTempDir(directory);
  }
}
