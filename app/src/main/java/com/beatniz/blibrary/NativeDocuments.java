package com.beatniz.blibrary;

import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One bounded request per isolated process. Only explicitly opened descriptors cross the boundary.
 */
final class NativeDocuments {
  static final int TIFF = 1, RAR = 2, ARCHIVE = 3;

  // Application context only: no Activity or View survives a configuration change here.
  @android.annotation.SuppressLint("StaticFieldLeak")
  private static Context context;

  static void init(Context c) {
    context = c.getApplicationContext();
  }

  static Bitmap tiff(File file, int[] size) throws IOException {
    Bundle result = request(TIFF, file, null);
    size[0] = result.getInt("width");
    size[1] = result.getInt("height");
    Bitmap bitmap = result.getParcelable("bitmap");
    if (bitmap == null) throw new UiException("Imagen incompatible.");
    return bitmap;
  }

  static void rar(File source, File target) throws IOException {
    request(RAR, source, target);
  }

  static Bundle request(int kind, File source, File target) throws IOException {
    if (Looper.myLooper() == Looper.getMainLooper())
      throw new IOException("Native document decoding requires a worker thread");
    return requestSerial(kind, source, target);
  }

  private static synchronized Bundle requestSerial(int kind, File source, File target)
      throws IOException {
    CountDownLatch finished = new CountDownLatch(1), terminated = new CountDownLatch(1);
    AtomicBoolean active = new AtomicBoolean(true);
    Bundle[] result = {null};
    Handler handler =
        new Handler(
            Looper.getMainLooper(),
            message -> {
              Bundle data = message.getData();
              if (active.get() && message.what == 1) result[0] = data;
              else {
                Bitmap abandoned = data.getParcelable("bitmap");
                if (abandoned != null) abandoned.recycle();
              }
              finished.countDown();
              return true;
            });
    try (ParcelFileDescriptor input =
            ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY);
        ParcelFileDescriptor output =
            target == null
                ? null
                : ParcelFileDescriptor.open(
                    target,
                    ParcelFileDescriptor.MODE_WRITE_ONLY
                        | ParcelFileDescriptor.MODE_TRUNCATE
                        | ParcelFileDescriptor.MODE_CREATE)) {
      ServiceConnection connection =
          new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder binder) {
              if (!active.get()) return;
              try {
                binder.linkToDeath(terminated::countDown, 0);
              } catch (RemoteException error) {
                finished.countDown();
                terminated.countDown();
                return;
              }
              Message message = Message.obtain(null, kind);
              Bundle data = new Bundle();
              data.putParcelable("input", input);
              data.putParcelable("output", output);
              message.setData(data);
              message.replyTo = new Messenger(handler);
              try {
                new Messenger(binder).send(message);
              } catch (RemoteException error) {
                finished.countDown();
              }
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
              finished.countDown();
            }

            @Override
            public void onNullBinding(ComponentName name) {
              finished.countDown();
            }

            @Override
            public void onBindingDied(ComponentName name) {
              finished.countDown();
            }
          };
      boolean bound =
          context.bindService(
              new Intent(context, NativeDocumentService.class),
              connection,
              Context.BIND_AUTO_CREATE);
      if (!bound) throw new UiException("No se pudo abrir el documento.");
      try {
        long deadline = SystemClock.elapsedRealtime() + (kind == TIFF ? 35000 : 185000);
        while (!finished.await(100, TimeUnit.MILLISECONDS)) {
          Operation.check();
          if (SystemClock.elapsedRealtime() >= deadline) break;
        }
        Operation.check();
        if (kind == ARCHIVE && (result[0] == null || result[0].containsKey("archiveError")))
          throw ArchiveExtraction.error(
              result[0] == null ? ArchiveExtraction.INVALID : result[0].getInt("archiveError"));
        if (result[0] == null) throw new UiException("No se pudo abrir el documento.");
        return result[0];
      } catch (InterruptedException error) {
        Thread.currentThread().interrupt();
        throw new IOException(error);
      } finally {
        active.set(false);
        context.unbindService(connection);
        try {
          terminated.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException error) {
          Thread.currentThread().interrupt();
        }
      }
    }
  }
}
