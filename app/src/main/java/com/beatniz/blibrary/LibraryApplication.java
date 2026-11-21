package com.beatniz.blibrary;

public final class LibraryApplication extends android.app.Application {
  @Override
  public void onCreate() {
    super.onCreate();
    NativeDocuments.init(this);
  }
}
