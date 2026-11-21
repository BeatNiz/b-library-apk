package com.beatniz.blibrary;

import android.content.Context;
import android.content.res.Configuration;
import java.util.Arrays;
import java.util.Locale;

/** Explicit UI translation. Never apply this to document titles or user-authored content. */
final class I18n {
  static final String[] TAGS = {"es-MX", "en-GB", "pt-BR", "ja-JP", "zh-CN", "ru-RU"};
  static final String[] NAMES = {
    "Español (México)", "English (UK)", "Português (Brasil)", "日本語", "简体中文", "Русский"
  };

  static String language(Context context) {
    String tag =
        context.getSharedPreferences("ui", Context.MODE_PRIVATE).getString("language", "es-MX");
    return Arrays.asList(TAGS).contains(tag) ? tag : "es-MX";
  }

  static Locale locale(Context context) {
    return context.getResources().getConfiguration().locale;
  }

  static Context wrap(Context base) {
    // Override only the locale; inherited orientation, density and font scale must remain live.
    Configuration config = new Configuration();
    config.setLocale(Locale.forLanguageTag(language(base)));
    return base.createConfigurationContext(config);
  }

  static String text(Context context, String source, Object... args) {
    int id = I18nKeys.id(source);
    String translated = id == 0 ? source : context.getString(id);
    return args.length == 0 ? translated : String.format(locale(context), translated, args);
  }
}
