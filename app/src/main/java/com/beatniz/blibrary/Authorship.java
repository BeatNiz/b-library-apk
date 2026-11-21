package com.beatniz.blibrary;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

final class Authorship {
  static final String LABEL = "BeatNiz ↗", PROFILE = "https://github.com/BeatNiz";

  static boolean valid(String label, String link) {
    try {
      byte[] hash =
          MessageDigest.getInstance("SHA-256")
              .digest((label + "\n" + link).getBytes(StandardCharsets.UTF_8));
      StringBuilder hex = new StringBuilder();
      for (byte b : hash) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
      return hex.toString()
          .equals("7530e38586e90daac12bd04055951d21ff601f8720e31b775d06606659b738dc");
    } catch (Exception e) {
      return false;
    }
  }
}
