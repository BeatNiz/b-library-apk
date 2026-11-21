package com.beatniz.blibrary;

import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.os.ParcelFileDescriptor;
import android.print.*;
import com.tom_roush.pdfbox.pdmodel.*;
import java.io.*;
import java.util.*;

/** Owns an immutable snapshot until Android finishes the print session. */
final class PdfPrintAdapter extends PrintDocumentAdapter {
  private final android.content.Context context;
  private final File snapshot;
  private final int count;

  PdfPrintAdapter(File snapshot, int count) {
    this(null, snapshot, count);
  }

  PdfPrintAdapter(android.content.Context context, File snapshot, int count) {
    this.context = context;
    this.snapshot = snapshot;
    this.count = count;
  }

  @Override
  public void onLayout(
      PrintAttributes oldAttributes,
      PrintAttributes newAttributes,
      CancellationSignal cancellation,
      LayoutResultCallback callback,
      Bundle extras) {
    if (cancellation.isCanceled()) {
      callback.onLayoutCancelled();
      return;
    }
    callback.onLayoutFinished(
        new PrintDocumentInfo.Builder("B-Library.pdf")
            .setPageCount(count)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .build(),
        false);
  }

  @Override
  public void onWrite(
      PageRange[] ranges,
      ParcelFileDescriptor destination,
      CancellationSignal cancellation,
      WriteResultCallback callback) {
    MainActivity.worker.execute(
        () -> {
          try {
            PageRange[] written;
            try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(destination)) {
              written = write(snapshot, out, ranges, cancellation);
            }
            cancellation.throwIfCanceled();
            callback.onWriteFinished(written);
          } catch (OperationCanceledException cancelled) {
            callback.onWriteCancelled();
          } catch (Exception error) {
            if (cancellation.isCanceled()) callback.onWriteCancelled();
            else callback.onWriteFailed(UiException.message(context, error));
          }
        });
  }

  static PageRange[] write(
      File input, OutputStream stream, PageRange[] ranges, CancellationSignal cancellation)
      throws IOException {
    cancellation.throwIfCanceled();
    List<PageRange> written = new ArrayList<>();
    try (PDDocument source = PdfDocuments.open(input);
        PDDocument output = new PDDocument(PdfDocuments.memory(input.getParentFile()))) {
      int start = -1;
      int last = -1;
      for (int index = 0; index < source.getNumberOfPages(); index++) {
        cancellation.throwIfCanceled();
        boolean requested = false;
        for (PageRange range : ranges) {
          if (index >= range.getStart() && index <= range.getEnd()) {
            requested = true;
            break;
          }
        }
        if (!requested) continue;
        PDPage original = source.getPage(index);
        PDPage page = output.importPage(original);
        // importPage doesn't copy values inherited from the source page tree.
        page.setResources(original.getResources());
        page.setMediaBox(original.getMediaBox());
        page.setCropBox(original.getCropBox());
        page.setRotation(original.getRotation());
        if (start < 0) start = index;
        else if (index != last + 1) {
          written.add(new PageRange(start, last));
          start = index;
        }
        last = index;
      }
      if (start < 0) throw new UiException("El intervalo no contiene páginas del documento.");
      written.add(new PageRange(start, last));
      cancellation.throwIfCanceled();
      output.save(stream);
      cancellation.throwIfCanceled();
    }
    return written.toArray(new PageRange[0]);
  }

  @Override
  public void onFinish() {
    // Queued after outstanding writes so a cancellation cannot remove their input.
    MainActivity.worker.execute(() -> snapshot.delete());
  }
}
