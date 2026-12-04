package com.beatniz.blibrary;

import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.widget.*;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.json.*;

final class Transfers {
  static final int BOOKS = 1,
      TREE = 2,
      IMAGES = 3,
      RESTORE = 4,
      SAVE = 5,
      PROJECT = 6,
      DEST = 7,
      LOCATE = 8,
      IMAGE_TREE = 9,
      FONT = 10,
      ARCHIVE = 11,
      ARCHIVE_DEST = 12;
  final MainActivity a;
  File staged;
  ArrayList<Uri> queue = new ArrayList<>();
  ArrayList<String> selected;

  String exportFolder = "", locate = "";
  boolean recursive = true;
  Uri archiveSource;

  Transfers(MainActivity a, Bundle b) {
    this.a = a;
    if (b != null) {
      ArrayList<Uri> restored = b.getParcelableArrayList("images");
      if (restored != null) queue = restored;
      exportFolder = b.getString("folder", "");
      locate = b.getString("locate", "");
      recursive = b.getBoolean("recursive", true);
      selected = b.getStringArrayList("selected");
      archiveSource = b.getParcelable("archiveSource");
    }
    if (b != null && b.containsKey("stage"))
      staged = new File(a.getCacheDir(), b.getString("stage"));
  }

  void save(Bundle b) {
    b.putParcelableArrayList("images", queue);
    b.putString("folder", exportFolder);
    b.putString("locate", locate);
    b.putBoolean("recursive", recursive);
    b.putStringArrayList("selected", selected);
    b.putParcelable("archiveSource", archiveSource);
    if (staged != null) b.putString("stage", staged.getName());
  }

  void pick(int code, String mime, boolean multiple) {
    Intent i =
        new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(mime).addCategory(Intent.CATEGORY_OPENABLE);
    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
    a.startActivityForResult(i, code);
  }

  void destination() {
    a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), DEST);
  }

  void archive() {
    new AppDialogs(a)
        .setTitle(a.t("Extraer ZIP, RAR o 7Z"))
        .setMessage(
            a.t(
                "Elige un comprimido y después una carpeta de destino. Se creará una subcarpeta"
                    + " nueva, sin sobrescribir archivos. El original se conserva. No se admiten"
                    + " contraseñas ni archivos divididos en partes."))
        .setPositiveButton(a.t("Elegir archivo"), (d, w) -> pick(ARCHIVE, "*/*", false))
        .setNegativeButton(a.t("Cancelar"), null)
        .show();
  }

  void imageFolder() {
    a.menu(
        a.t("Imágenes de carpeta"),
        new String[] {a.t("Incluir subcarpetas"), a.t("Solo esta carpeta")},
        i -> {
          recursive = i == 0;
          a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), IMAGE_TREE);
        });
  }

  void imageWalk(Uri tree, String parent, List<Uri> images, Set<String> seen) throws IOException {
    if (!seen.add(parent)) return;
    Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent);
    try (Cursor c =
        a.getContentResolver()
            .query(
                children,
                new String[] {"document_id", "_display_name", "mime_type"},
                null,
                null,
                null)) {
      if (c == null) throw new UiException("Carpeta inaccesible.");
      while (c.moveToNext()) {
        String key = c.getString(0);
        if (DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))) {
          if (recursive) imageWalk(tree, key, images, seen);
        } else if (ComicArchive.image(c.getString(1)))
          images.add(DocumentsContract.buildDocumentUriUsingTree(tree, key));
      }
    }
  }

  void tree() {
    a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), TREE);
  }

  void result(int req, Intent data) {
    Uri uri = data.getData();
    if (req == BOOKS
        || req == TREE
        || req == LOCATE
        || req == DEST
        || req == IMAGES
        || req == ARCHIVE
        || req == ARCHIVE_DEST
        || req == IMAGE_TREE) {
      int grants =
          data.getFlags()
              & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
      List<Uri> keep = new ArrayList<>();
      if (uri != null) keep.add(uri);
      if (data.getClipData() != null)
        for (int n = 0; n < data.getClipData().getItemCount(); n++)
          keep.add(data.getClipData().getItemAt(n).getUri());
      for (Uri u : keep)
        try {
          if ((grants & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            a.getContentResolver()
                .takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
          if ((grants & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0)
            a.getContentResolver()
                .takePersistableUriPermission(u, Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException ignored) {
        }
    }
    if (req == BOOKS || req == IMAGES) {
      ArrayList<Uri> selection = new ArrayList<>();
      if (data.getClipData() != null) {
        ClipData c = data.getClipData();
        for (int i = 0; i < c.getItemCount(); i++) selection.add(c.getItemAt(i).getUri());
      } else if (uri != null) selection.add(uri);
      if (req == IMAGES) {
        a.job(
            () -> {
              Map<Uri, String> names = new HashMap<>();
              for (Uri u : selection) names.put(u, a.name(u));
              Collections.sort(
                  selection, (x, y) -> Pages.naturalCompare(names.get(x), names.get(y)));
              return selection;
            },
            this::append);
        return;
      }
      importBooks(selection);
      return;
    }
    if (uri == null) return;
    if (req == ARCHIVE) {
      archiveSource = uri;
      new AppDialogs(a)
          .setTitle(a.t("Elegir destino de extracción"))
          .setMessage(a.t("Selecciona la carpeta donde guardar el contenido extraído."))
          .setPositiveButton(
              a.t("Continuar"),
              (d, w) ->
                  a.startActivityForResult(
                      new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), ARCHIVE_DEST))
          .setNegativeButton(a.t("Cancelar"), (d, w) -> archiveSource = null)
          .show();
      return;
    }
    if (req == ARCHIVE_DEST && archiveSource != null) {
      Uri source = archiveSource;
      archiveSource = null;
      a.cancellable(
          () -> ArchiveExtraction.run(a, source, uri, a.name(source)),
          result -> ArchiveExtraction.showResult(a, result));
      return;
    }
    if (req == IMAGE_TREE) {
      a.job(
          () -> {
            ArrayList<Uri> files = new ArrayList<>();
            imageWalk(uri, DocumentsContract.getTreeDocumentId(uri), files, new HashSet<>());
            Collections.sort(
                files,
                (x, y) ->
                    Pages.naturalCompare(
                        DocumentsContract.getDocumentId(x), DocumentsContract.getDocumentId(y)));
            return files;
          },
          this::append);
      return;
    }
    if (req == LOCATE && !locate.isEmpty()) {
      String id = locate;
      a.job(
          () -> {
            importOne(uri, a.name(uri), "", "", id);
            return true;
          },
          ok -> {
            a.library();
            a.notice(a.t("Copia vinculada a la ficha."));
          });
      return;
    }
    if (req == DEST) {
      String dir = exportFolder;
      List<String> selection = selected == null ? a.collection.ids() : new ArrayList<>(selected);
      selected = null;
      for (Iterator<String> it = selection.iterator(); it.hasNext(); )
        if (!Organize.below(a.get("folder", it.next()), dir)) it.remove();
      centralizeDialog(uri, dir, selection);
      return;
    }
    if (req == TREE)
      a.job(
          () -> {
            List<String> errors = new ArrayList<>();
            int n =
                walk(uri, DocumentsContract.getTreeDocumentId(uri), "", new HashSet<>(), errors);
            return summary(a, n, errors);
          },
          msg -> {
            a.library();
            a.notice(msg);
          });
    if (req == SAVE && staged != null) {
      File file = staged;
      a.job(
          () -> {
            try (InputStream in = new FileInputStream(file);
                OutputStream out = output(uri)) {
              copy(in, out);
            }
            return true;
          },
          ok -> {
            file.delete();
            staged = null;
            a.notice(a.t("Archivo guardado."));
          });
    }
    if (req == RESTORE)
      a.menu(
          a.t("Restaurar copia"),
          new String[] {a.t("Combinar con mi colección"), a.t("Reemplazar catálogo")},
          mode ->
              a.confirm(
                  mode == 0
                      ? a.t("¿Combinar las fichas y preferencias de la copia?")
                      : a.t(
                          "¿Reemplazar las fichas visibles y las carpetas por las de la copia? Los"
                              + " documentos privados se conservan."),
                  () ->
                      a.job(
                          () -> LibraryData.restore(a, uri, mode == 1),
                          msg -> {
                            a.library();
                            a.notice(msg);
                          })));
    if (req == FONT) {
      a.job(
          () -> WorkshopFonts.add(a, uri),
          name -> {
            a.reader.ht.font = name;
            a.shelf.edit().putString("workshopFont", name).apply();
            a.notice(a.t("Fuente añadida."));
          });
      return;
    }
    if (req == PROJECT && a.current != null) a.reader.project(uri);
  }

  void centralizeDialog(Uri tree, String dir, List<String> selection) {
    String[] formats = BookFormats.ALL;
    List<String> scope = new ArrayList<>();
    for (String id : selection)
      if (Organize.below(a.get("folder", id), dir) && !scope.contains(id)) scope.add(id);
    LinearLayout form = new LinearLayout(a);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setPadding(a.dp(24), 0, a.dp(24), 0);
    form.addView(
        a.label(
            a.t(
                "Elige los formatos de tu biblioteca. Se creará o reutilizará la carpeta B-Library"
                    + " en esta ubicación. Los originales se moverán después de verificar la copia."
                    + " Tu biblioteca seguirá disponible."),
            16,
            MainActivity.PAPER));
    CheckBox[] checks = new CheckBox[formats.length];
    for (int n = 0; n < formats.length; n++) {
      int count = 0;
      for (String id : scope) if (id.endsWith("." + formats[n].toLowerCase(Locale.ROOT))) count++;
      CheckBox check = new CheckBox(a);
      check.setText(a.t("%1$s · %2$d", formats[n], count));
      check.setMinHeight(a.dp(48));
      check.setEnabled(count > 0);
      checks[n] = check;
      form.addView(check);
    }
    TextView total = a.label("", 15, MainActivity.PAPER);
    form.addView(total);
    ScrollView scroll = new ScrollView(a);
    scroll.addView(form);
    AlertDialog dialog =
        new AppDialogs(a)
            .setTitle(a.t("Centralizar aquí"))
            .setView(scroll)
            .setPositiveButton(a.t("Centralizar"), null)
            .setNeutralButton(a.t("Exportar copias"), null)
            .setNegativeButton(a.t("Cancelar"), null)
            .create();
    List<String> chosen = new ArrayList<>();
    Runnable refresh =
        () -> {
          chosen.clear();
          for (String id : scope)
            for (int n = 0; n < formats.length; n++)
              if (checks[n].isChecked() && id.endsWith("." + formats[n].toLowerCase(Locale.ROOT)))
                chosen.add(id);
          total.setText(a.t("Archivos seleccionados: %1$d", chosen.size()));
          for (int which : new int[] {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL}) {
            Button button = dialog.getButton(which);
            button.setEnabled(!chosen.isEmpty());
            button.setAlpha(chosen.isEmpty() ? 0.4f : 1f);
          }
        };
    dialog.setOnShowListener(
        shown -> {
          for (CheckBox check : checks)
            check.setOnCheckedChangeListener((button, checked) -> refresh.run());
          refresh.run();
          for (int which : new int[] {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL}) {
            boolean move = which == AlertDialog.BUTTON_POSITIVE;
            dialog
                .getButton(which)
                .setOnClickListener(
                    view -> {
                      if (chosen.isEmpty()) return;
                      List<String> files = new ArrayList<>(chosen);
                      dialog.dismiss();
                      a.cancellable(
                          () -> a.organize.centralize(tree, dir, move, files),
                          count -> {
                            a.library();
                            a.notice(a.t("Archivos procesados: %1$d", count));
                          });
                    });
          }
        });
    dialog.show();
  }

  OutputStream output(Uri uri) throws IOException {
    OutputStream out = a.getContentResolver().openOutputStream(uri, "wt");
    if (out == null) throw new UiException("Destino inaccesible.");
    return out;
  }

  static void copy(InputStream in, OutputStream out) throws IOException {
    if (in == null) throw new UiException("Documento inaccesible.");
    byte[] bytes = new byte[65536];
    int n;
    while ((n = in.read(bytes)) != -1) {
      Operation.check();
      out.write(bytes, 0, n);
    }
  }

  interface FileWriterAction {
    void write(File file) throws Exception;
  }

  void export(String name, String mime, FileWriterAction writer) {
    a.cancellable(
        () -> {
          File f = File.createTempFile("export-", ".tmp", a.getCacheDir());
          try {
            writer.write(f);
            return f;
          } catch (Exception e) {
            f.delete();
            throw e;
          }
        },
        f -> {
          if (staged != null) staged.delete();
          staged = f;
          Intent i =
              new Intent(Intent.ACTION_CREATE_DOCUMENT)
                  .setType(exportMime(name, mime))
                  .addCategory(Intent.CATEGORY_OPENABLE);
          i.putExtra(Intent.EXTRA_TITLE, name);
          a.startActivityForResult(i, SAVE);
        });
  }

  static String exportMime(String name, String fallback) {
    String lower = name.toLowerCase(Locale.ROOT);
    // DocumentsUI appends the MIME's default suffix when it doesn't recognize ours.
    if (lower.endsWith(".blibrary")) return "application/x-blibrary";
    if (lower.endsWith(".bht")) return "application/x-bht";
    if (lower.endsWith(".cbz")) return "application/x-cbz";
    if (lower.endsWith(".cbr")) return "application/x-cbr";
    return fallback;
  }

  void backup() {
    export(a.t("Colección.blibrary"), "application/json", f -> LibraryData.backup(a, f));
  }

  void listing() {
    String[] opts = {a.t("Nombres"), a.t("Ficha completa"), a.t("Elegir campos")};
    a.menu(
        a.t("Exportar listado"),
        opts,
        i -> {
          boolean[] fields = new boolean[CollectionScreen.fields.length + 3];
          if (i < 2) {
            Arrays.fill(fields, i == 1);
            previewList(fields);
            return;
          }
          String[] names = Arrays.copyOf(a.ts(CollectionScreen.labels), fields.length);
          names[names.length - 3] = a.t("Estado");
          names[names.length - 2] = a.t("Página");
          names[names.length - 1] = a.t("Fecha de finalización");
          new AppDialogs(a)
              .setTitle(a.t("Campos del listado"))
              .setMultiChoiceItems(names, fields, (dlg, n, on) -> fields[n] = on)
              .setPositiveButton(a.t("Vista previa"), (d, w) -> previewList(fields))
              .setNegativeButton(a.t("Cancelar"), null)
              .show();
        });
  }

  String listingText(boolean[] fields) {
    StringBuilder text = new StringBuilder();
    List<String> ids = a.collection.ids();
    Collections.sort(
        ids,
        (x, y) -> {
          int dir = Pages.naturalCompare(a.get("folder", x), a.get("folder", y));
          return dir != 0 ? dir : a.organize.compare(x, y);
        });
    String[] previous = new String[0];
    for (String id : ids) {
      String folder = a.get("folder", id);
      String[] parts = folder.isEmpty() ? new String[0] : folder.split("/");
      boolean changed = false;
      for (int depth = 0; depth < parts.length; depth++) {
        changed = changed || depth >= previous.length || !parts[depth].equals(previous[depth]);
        if (changed) text.append(indent(depth)).append(parts[depth]).append("/\n");
      }
      previous = parts;
      String indent = indent(parts.length);
      text.append(indent).append(a.get("title", id)).append('\n');
      for (int n = 0; n < CollectionScreen.fields.length; n++)
        if (fields[n]) {
          String value = a.get(CollectionScreen.fields[n], id);
          if (n == 1) value = a.collection.workTypeLabel(value);
          text.append(indent)
              .append("    ")
              .append(a.t(CollectionScreen.labels[n]))
              .append(": ")
              .append(
                  value.isEmpty()
                      ? a.t("Sin registrar")
                      : value.replace("\n", "\n" + indent + "        "))
              .append('\n');
        }
      int end = CollectionScreen.fields.length;
      if (fields[end])
        text.append(indent)
            .append(a.t("    Estado: "))
            .append(a.t(a.collection.state(id)))
            .append('\n');
      if (fields[end + 1])
        text.append(indent).append(a.t("    Página: ")).append(a.page(id) + 1).append('\n');
      if (fields.length > end + 2 && fields[end + 2])
        text.append(indent)
            .append(a.t("    Fecha de finalización: "))
            .append(DetailsView.completion(a, a.shelf.getLong("completed." + id, 0)))
            .append('\n');
    }
    return text.toString();
  }

  static String indent(int depth) {
    StringBuilder value = new StringBuilder();
    for (int n = 0; n < depth; n++) value.append("    ");
    return value.toString();
  }

  void previewList(boolean[] fields) {
    String text = listingText(fields);
    ScrollView scroll = new ScrollView(a);
    TextView view = new TextView(a);
    view.setText(text);
    view.setTextIsSelectable(true);
    view.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8));
    scroll.addView(view);
    new AppDialogs(a)
        .setTitle(a.t("Vista previa del listado"))
        .setView(scroll)
        .setPositiveButton(
            a.t("Exportar"),
            (dlg, w) ->
                export(
                    a.t("Colección.txt"),
                    "text/plain",
                    f -> {
                      try (Writer out =
                          new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
                        out.write(text.toString());
                      }
                    }))
        .setNegativeButton(a.t("Cancelar"), null)
        .show();
  }

  static String summary(MainActivity a, int n, List<String> errors) {
    return a.t("Documentos procesados: %1$d.", n)
        + (errors.isEmpty() ? "" : "\n" + android.text.TextUtils.join("\n", errors));
  }

  void importBooks(List<Uri> uris) {
    List<Uri> locked = new ArrayList<>();
    a.job(
        () -> {
          int n = 0;
          List<String> errors = new ArrayList<>();
          for (Uri u : uris) {
            try {
              importOne(u, a.name(u), "", "");
              n++;
            } catch (InvalidPasswordException e) {
              locked.add(u);
            } catch (Exception e) {
              errors.add(a.name(u) + ": " + a.error(e));
            }
          }
          return summary(a, n, errors);
        },
        msg -> {
          a.library();
          a.notice(msg);
          password(locked, 0);
        });
  }

  void password(List<Uri> list, int i) {
    if (i >= list.size()) return;
    Uri u = list.get(i);
    EditText input = new EditText(a);
    input.setInputType(129);
    new AppDialogs(a)
        .setTitle(a.t("Contraseña de %1$s", a.name(u)))
        .setView(input)
        .setPositiveButton(
            a.t("Abrir"),
            (d, w) ->
                a.job(
                    () -> {
                      importOne(u, a.name(u), "", input.getText().toString());
                      return true;
                    },
                    ok -> {
                      a.library();
                      password(list, i + 1);
                    }))
        .setNegativeButton(a.t("Omitir"), (d, w) -> password(list, i + 1))
        .show();
  }

  int walk(Uri tree, String parent, String folder, Set<String> seen, List<String> errors)
      throws Exception {
    if (!seen.add(parent)) return 0;
    int n = 0;
    Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent);
    String[] cols = {"document_id", "_display_name", "mime_type"};
    try (Cursor c = a.getContentResolver().query(children, cols, null, null, null)) {
      if (c == null) throw new UiException("Carpeta inaccesible.");
      while (c.moveToNext()) {
        String key = c.getString(0), name = c.getString(1);
        try {
          if (DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2)))
            n += walk(tree, key, folder.isEmpty() ? name : folder + "/" + name, seen, errors);
          else if (name.toLowerCase(Locale.ROOT)
              .matches(".*\\.(pdf|cbz|cbr|cbt|cb7|epub|fb2|txt)")) {
            importOne(DocumentsContract.buildDocumentUriUsingTree(tree, key), name, folder, "");
            n++;
          }
        } catch (Exception e) {
          errors.add(name + ": " + a.error(e));
        }
      }
    }
    return n;
  }

  void importOne(Uri uri, String name, String folder, String password) throws Exception {
    importOne(uri, name, folder, password, null);
  }

  void importOne(Uri uri, String name, String folder, String password, String existing)
      throws Exception {
    String lower = name.toLowerCase(Locale.ROOT);
    String ext = BookFormats.extension(name);
    if (ext.isEmpty()) ext = BookFormats.mimeExtension(a.getContentResolver().getType(uri));
    if (ext.isEmpty())
      throw new UiException("Selecciona PDF, CBZ, CBR, CBT, CB7, EPUB, FB2 o TXT.");
    if (BookFormats.extension(name).isEmpty()) name += ext;
    String id = UUID.nameUUIDFromBytes(uri.toString().getBytes(StandardCharsets.UTF_8)) + ext;
    if (existing != null) {
      if (!existing.endsWith(ext))
        throw new UiException("Selecciona un documento del mismo formato.");
      id = existing;
    } else {
      for (String key : a.collection.ids()) {
        String linked = a.get("uri", key);
        boolean same = linked.equals(uri.toString());
        if (!same && !linked.isEmpty())
          try {
            same = DocumentMoves.same(Uri.parse(linked), uri);
          } catch (IllegalArgumentException ignored) {
          }
        if (same && a.file(key).isFile()) {
          EmbeddedMetadata.fill(a, key);
          return;
        }
      }
    }
    if (existing == null && a.shelf.contains("title." + id) && a.file(id).isFile()) {
      EmbeddedMetadata.fill(a, id);
      return;
    }
    if (existing == null && !a.file(id).exists()) {
      String missing = null;
      for (String key : a.collection.ids())
        if (!a.file(key).exists()
            && key.endsWith(ext)
            && name.equalsIgnoreCase(a.get("title", key))) {
          if (missing != null) {
            missing = null;
            break;
          }
          missing = key;
        }
      if (missing != null) id = missing;
    }
    File raw = File.createTempFile("import-", ".tmp", a.getCacheDir()), decoded = null;
    try {
      try (InputStream in = a.getContentResolver().openInputStream(uri);
          OutputStream out = new FileOutputStream(raw)) {
        InputLimits.copy(in, out, InputLimits.DOCUMENT);
      }
      File ready = raw;
      if (ext.equals(".cbr") || ext.equals(".cbt") || ext.equals(".cb7")) {
        decoded = File.createTempFile("pages-", ".zip", a.getCacheDir());
        ComicArchive.unpack(raw, decoded);
        ready = decoded;
      }
      if (BookFormats.ebook(name)) {
        decoded = File.createTempFile("ebook-", ".pdf", a.getCacheDir());
        Ebooks.convert(raw, name, decoded);
        ready = decoded;
      }
      if (ext.equals(".pdf")) {
        try (PDDocument doc = PdfDocuments.open(raw, password)) {
          if (doc.isEncrypted()) {
            decoded = File.createTempFile("read-", ".pdf", a.getCacheDir());
            doc.setAllSecurityToBeRemoved(true);
            doc.save(decoded);
            ready = decoded;
          }
        }
      }
      try (Pages pages = new Pages(ready, ext.equals(".pdf") || BookFormats.ebook(name))) {
        pages.read(0).recycle();
      }
      File stored =
          BookFormats.ebook(name) || ext.equals(".cbt") || ext.equals(".cb7") ? raw : ready;
      if (!stored.renameTo(a.file(id))) throw new UiException("No se pudo guardar la copia.");
      new File(a.getCacheDir(), "cover-" + id + ".jpg").delete();
      SharedPreferences.Editor e =
          a.shelf.edit().putString("title." + id, name).putString("uri." + id, uri.toString());
      if (existing != null) {
        e.remove("move." + id);
        a.reader.pe.draft(id).delete();
        a.reader.pe.history.clear(id);
      }
      if (!folder.isEmpty()) e.putString("folder." + id, folder);
      e.apply();
      EmbeddedMetadata.fill(a, id);
    } finally {
      raw.delete();
      if (decoded != null) decoded.delete();
    }
  }

  void append(List<Uri> images) {
    queue.addAll(images);
    imageOrder(queue);
  }

  void converter() {
    String[] choices = {
      a.t("Añadir imágenes"), a.t("Añadir carpeta"), a.t("Revisar páginas (%1$d)", queue.size())
    };
    a.menu(
        a.t("Conversor de imágenes"),
        choices,
        i -> {
          if (i == 0) pick(IMAGES, "*/*", true);
          if (i == 1) imageFolder();
          if (i == 2) imageOrder(queue);
        });
  }

  void imageOrder(ArrayList<Uri> images) {
    if (images.isEmpty()) {
      a.notice(a.t("Selecciona al menos una imagen."));
      return;
    }
    String[] names = new String[images.size()];
    for (int i = 0; i < images.size(); i++) names[i] = (i + 1) + ". " + a.name(images.get(i));
    new AppDialogs(a)
        .setTitle(a.t("Orden de páginas"))
        .setItems(
            names,
            (d, n) ->
                a.menu(
                    names[n],
                    new String[] {a.t("Subir"), a.t("Bajar"), a.t("Quitar")},
                    i -> {
                      if (i == 0 && n > 0) Collections.swap(images, n, n - 1);
                      if (i == 1 && n + 1 < images.size()) Collections.swap(images, n, n + 1);
                      if (i == 2) images.remove(n);
                      imageOrder(images);
                    }))
        .setPositiveButton(
            a.t("Crear archivo"),
            (d, w) -> {
              String[] formats = {"CBZ", "CBR", "PDF"};
              a.menu(
                  a.t("Formato"),
                  formats,
                  i -> convert(images, formats[i].toLowerCase(Locale.ROOT)));
            })
        .setNeutralButton(a.t("Añadir más"), (d, w) -> converter())
        .setNegativeButton(a.t("Cerrar"), null)
        .show();
  }

  void convert(List<Uri> images, String ext) {
    export(
        a.t("Imágenes.") + ext,
        ext.equals("pdf") ? "application/pdf" : "application/octet-stream",
        file -> writeImages(images, ext, file));
  }

  void writeImages(List<Uri> images, String ext, File file) throws Exception {

    PdfDocument pdf = new PdfDocument();
    try (FileOutputStream out = new FileOutputStream(file)) {
      ZipOutputStream zip = ext.equals("cbz") ? new ZipOutputStream(out) : null;
      try {
        if (ext.equals("cbr")) ComicArchive.start(out);
        for (int n = 0; n < images.size(); n++) {
          Operation.check();
          Uri u = images.get(n);
          String sourceName = a.name(u);
          File original = File.createTempFile("image-", ".tmp", a.getCacheDir());
          Bitmap bmp;
          try {
            try (InputStream in = a.getContentResolver().openInputStream(u);
                OutputStream temp = new FileOutputStream(original)) {
              InputLimits.copy(in, temp, InputLimits.IMAGE);
            }
            if (original.length() > 128L * 1024 * 1024)
              throw new UiException("Imagen demasiado grande.");
            if (!ext.equals("pdf")
                && ComicArchive.image(sourceName)
                && !sourceName.toLowerCase(Locale.ROOT).endsWith(".avif")) {
              String suffix =
                  sourceName.substring(sourceName.lastIndexOf('.')).toLowerCase(Locale.ROOT);
              String name = String.format(Locale.ROOT, "%06d%s", n + 1, suffix);
              try (InputStream in = new FileInputStream(original)) {
                if (zip != null) {
                  zip.putNextEntry(new ZipEntry(name));
                  copy(in, zip);
                  zip.closeEntry();
                } else {
                  ComicArchive.entry(out, name, original);
                }
              }
              continue;
            }
            bmp = ImagePages.decode(original, sourceName, new int[2]);
          } finally {
            original.delete();
          }
          try {
            if (ext.equals("pdf")) {
              PdfDocument.Page page =
                  pdf.startPage(
                      new PdfDocument.PageInfo.Builder(bmp.getWidth(), bmp.getHeight(), n + 1)
                          .create());
              page.getCanvas().drawColor(Color.WHITE);
              page.getCanvas()
                  .drawBitmap(bmp, null, new Rect(0, 0, bmp.getWidth(), bmp.getHeight()), null);
              pdf.finishPage(page);
            } else {
              String name = String.format(Locale.ROOT, "%06d.png", n + 1);
              if (zip != null) {
                zip.putNextEntry(new ZipEntry(name));
                bmp.compress(Bitmap.CompressFormat.PNG, 100, zip);
                zip.closeEntry();
              } else {
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.PNG, 100, png);
                ComicArchive.entry(out, name, png.toByteArray());
              }
            }
          } finally {
            bmp.recycle();
          }
        }
        if (zip == null) {
          if (ext.equals("pdf")) pdf.writeTo(out);
          else ComicArchive.finish(out);
        }
      } finally {
        if (zip != null) zip.close();
        pdf.close();
      }
    }
  }
}
