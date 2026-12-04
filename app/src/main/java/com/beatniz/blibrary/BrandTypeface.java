package com.beatniz.blibrary;

import android.graphics.Typeface;
import java.util.*;

final class BrandTypeface {
  private static final Map<String, Typeface> fonts = new HashMap<>();

  static Typeface title(MainActivity a) {
    String path =
        a.flcl()
            ? "bangers/Bangers-Regular.ttf"
            : a.puebla()
                ? "barlowcondensed/BarlowCondensed-BoldItalic.ttf"
                : a.prism() ? "righteous/Righteous-Regular.ttf" : "cinzel/Cinzel[wght].ttf";
    Typeface font = fonts.get(path);
    if (font == null) {
      try {
        font = Typeface.createFromAsset(a.getAssets(), "fonts/" + path);
      } catch (RuntimeException error) {
        font = Typeface.DEFAULT_BOLD;
      }
      fonts.put(path, font);
    }
    return font;
  }
}
