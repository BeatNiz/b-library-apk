package com.beatniz.blibrary;

import java.io.*;
import java.util.*;

/** Bounded private snapshots. The imported original is never overwritten. */
final class PdfHistory {
  final File folder;
  final Map<String, Deque<File>> undo = new HashMap<>(), redo = new HashMap<>();

  PdfHistory(File cache) {
    folder = new File(cache, "pdf-history");
    folder.mkdirs();
    File[] old = folder.listFiles();
    if (old != null) for (File f : old) f.delete();
  }

  File snapshot(File source) throws IOException {
    File f = File.createTempFile("edit-", ".pdf", folder);
    try (InputStream in = new FileInputStream(source);
        OutputStream out = new FileOutputStream(f)) {
      Transfers.copy(in, out);
    } catch (Exception e) {
      f.delete();
      throw e;
    }
    return f;
  }

  Deque<File> stack(Map<String, Deque<File>> map, String id) {
    Deque<File> s = map.get(id);
    if (s == null) {
      s = new ArrayDeque<>();
      map.put(id, s);
    }
    return s;
  }

  void commit(String id, File before) {
    clear(redo, id);
    stack(undo, id).push(before);
    trim();
  }

  void clear(Map<String, Deque<File>> map, String id) {
    Deque<File> s = map.remove(id);
    if (s != null) for (File f : s) f.delete();
  }

  void clear(String id) {
    clear(undo, id);
    clear(redo, id);
  }

  void trim() {
    for (Map<String, Deque<File>> m : Arrays.asList(undo, redo))
      for (Deque<File> s : m.values()) while (s.size() > 12) s.removeLast().delete();
    long total = 0;
    List<File> files = new ArrayList<>();
    for (Map<String, Deque<File>> m : Arrays.asList(undo, redo))
      for (Deque<File> s : m.values())
        for (File f : s) {
          total += f.length();
          files.add(f);
        }
    Collections.sort(files, (x, y) -> Long.compare(x.lastModified(), y.lastModified()));
    for (File f : files) {
      if (total <= 256L * 1024 * 1024) break;
      total -= f.length();
      for (Map<String, Deque<File>> m : Arrays.asList(undo, redo))
        for (Deque<File> s : m.values()) s.remove(f);
      f.delete();
    }
  }

  boolean restore(String id, File current, File draft, boolean forward) throws IOException {
    Deque<File> from = stack(forward ? redo : undo, id);
    if (from.isEmpty()) return false;
    File previous = snapshot(current), selected = from.peek();
    if (!selected.renameTo(draft)) {
      previous.delete();
      throw new UiException("No se pudo guardar el borrador.");
    }
    from.pop();
    stack(forward ? undo : redo, id).push(previous);
    trim();
    return true;
  }
}
