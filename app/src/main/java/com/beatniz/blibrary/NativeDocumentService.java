package com.beatniz.blibrary;

import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.*;
import android.system.Os;
import android.system.OsConstants;
import org.beyka.tiffbitmapfactory.TiffBitmapFactory;

/** No app UID, permissions, catalogue paths or file-opening IPC is exposed to native decoders. */
public final class NativeDocumentService extends Service {
  private final Handler main = new Handler(Looper.getMainLooper());
  private boolean used;
  private final Messenger endpoint =
      new Messenger(
          new Handler(
              Looper.getMainLooper(),
              request -> {
                if (used || request.replyTo == null) return true;
                used = true;
                final int kind = request.what;
                final Bundle input = request.getData();
                final Messenger reply = request.replyTo;
                main.postDelayed(this::exit, kind == NativeDocuments.TIFF ? 30000 : 180000);
                new Thread(() -> decode(kind, input, reply), "native-document").start();
                return true;
              }));

  @Override
  public IBinder onBind(Intent intent) {
    return endpoint.getBinder();
  }

  private void decode(int kind, Bundle data, Messenger reply) {
    Bitmap bitmap = null;
    Message response = Message.obtain(null, 0);
    try (ParcelFileDescriptor input = data.getParcelable("input");
        ParcelFileDescriptor output = data.getParcelable("output")) {
      Bundle result = new Bundle();
      if (kind == NativeDocuments.TIFF) {
        TiffBitmapFactory.Options options = new TiffBitmapFactory.Options();
        options.inJustDecodeBounds = true;
        options.inUseOrientationTag = true;
        options.inAvailableMemory = 96L << 20;
        // libtiff owns and closes the detached duplicate, not the parcel's descriptor.
        TiffBitmapFactory.decodeFileDescriptor(input.dup().detachFd(), options);
        int[] size = {options.outWidth, options.outHeight};
        options.inSampleSize = ImagePages.sample(size);
        options.inJustDecodeBounds = false;
        Os.lseek(input.getFileDescriptor(), 0, OsConstants.SEEK_SET);
        bitmap = TiffBitmapFactory.decodeFileDescriptor(input.dup().detachFd(), options);
        if (bitmap == null) throw new java.io.IOException("Invalid TIFF");
        result.putInt("width", size[0]);
        result.putInt("height", size[1]);
        result.putParcelable("bitmap", bitmap);
      } else if (kind == NativeDocuments.RAR) {
        ComicArchive.unpackDescriptor(
            input.getFd(), new ParcelFileDescriptor.AutoCloseOutputStream(output));
      } else if (kind == NativeDocuments.ARCHIVE) {
        ArchiveExtraction.decode(
            input.getFd(), new ParcelFileDescriptor.AutoCloseOutputStream(output));
      } else throw new java.io.IOException("Unsupported operation");
      response.what = 1;
      result.putInt("decoderUid", android.os.Process.myUid());
      response.setData(result);
    } catch (Exception | OutOfMemoryError | StackOverflowError ignored) {
      // A corrupt native input must never surface an internal path or take down the UI process.
      if (kind == NativeDocuments.ARCHIVE) {
        Bundle result = new Bundle();
        result.putInt(
            "archiveError",
            ignored instanceof ArchiveExtraction.Rejected
                ? ((ArchiveExtraction.Rejected) ignored).reason
                : ArchiveExtraction.INVALID);
        response.what = 1;
        response.setData(result);
      }
    }
    try {
      reply.send(response);
    } catch (RemoteException ignored) {
    } finally {
      if (bitmap != null) bitmap.recycle();
      // Rebinding cannot reuse a potentially corrupted decoder process.
      main.postDelayed(this::exit, 1000);
    }
  }

  private void exit() {
    android.os.Process.killProcess(android.os.Process.myPid());
  }

  @Override
  public void onDestroy() {
    super.onDestroy();
    exit();
  }
}
