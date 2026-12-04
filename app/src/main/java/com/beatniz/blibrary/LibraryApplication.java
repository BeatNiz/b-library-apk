package com.beatniz.blibrary;

public final class LibraryApplication extends android.app.Application {
  static java.io.File cache;

  @Override
  public void onCreate() {
    super.onCreate();
    cache = getCacheDir();
    NativeDocuments.init(this);
  }
}
