package com.beatniz.blibrary;

import android.content.Context;
import java.io.IOException;
import java.util.Locale;

/** Localise app errors when they reach the UI, keeping file names as opaque arguments. */
final class UiException extends IOException {
  final String source;
  final Object[] args;

  UiException(String source, Object... args) {
    super(args.length == 0 ? source : String.format(Locale.ROOT, source, args));
    this.source = source;
    this.args = args;
  }

  static String message(Context context, Exception error) {
    if (context != null && error instanceof UiException) {
      UiException ui = (UiException) error;
      return I18n.text(context, ui.source, ui.args);
    }
    return error.getLocalizedMessage() == null ? error.toString() : error.getLocalizedMessage();
  }
}
