package com.beatniz.blibrary;

import android.os.CancellationSignal;

/** Cancellation belongs to one queued operation, never to the shared worker thread. */
final class Operation {
  static final ThreadLocal<CancellationSignal> current = new ThreadLocal<>();

  static void check() {
    CancellationSignal signal = current.get();
    if (signal != null) signal.throwIfCanceled();
  }
}
