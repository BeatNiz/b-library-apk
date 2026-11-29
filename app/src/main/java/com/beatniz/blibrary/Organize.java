package com.beatniz.blibrary;

import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

final class Organize {
  final MainActivity a;

  Organize(MainActivity a) {
    this.a = a;
  }

  static String clean(String path) {
    List<String> parts = new ArrayList<>();
    for (String s : path.replace('\\', '/').split("/")) {
      s = s.trim();
      if (!s.isEmpty() && !s.equals(".") && !s.equals("..")) parts.add(s);
    }
    return android.text.TextUtils.join("/", parts);
  }

  Set<String> folders() {
    Set<String> all = new TreeSet<>();
    for (String k : a.shelf.getAll().keySet()) if (k.startsWith("dir.")) all.add(k.substring(4));
    for (String id : a.collection.ids()) all.add(a.get("folder", id));
    all.remove("");
    for (String dir : new ArrayList<>(all)) {
      while (dir.contains("/")) {
        dir = dir.substring(0, dir.lastIndexOf('/'));
        all.add(dir);
      }
    }
    return all;
  }

  void chooseFolder() {
    List<String> names = new ArrayList<>();
    names.add(a.t("Crear carpeta…"));
    names.addAll(folders());
    a.menu(
        a.t("Gestionar carpetas"),
        names.toArray(new String[0]),
        n -> {
          if (n == 0) {
            a.ask(
                a.t("Ruta de la carpeta virtual"),
                "",
                s -> {
                  String dir = clean(s);
                  if (!dir.isEmpty()) {
                    a.shelf.edit().putBoolean("dir." + dir, true).apply();
                    folder(dir);
                  }
                });
            return;
          }
          folder(names.get(n));
        });
  }

  void folder(String dir) {
    String[] options = {
      a.t("Ver títulos"),
      a.t("Renombrar o mover carpeta"),
      a.t("Marcar o quitar favorito"),
      a.t("Estado de lectura"),
      a.t("Tratar como serie ") + (a.shelf.getBoolean("seriesDir." + dir, false) ? "✓" : ""),
      a.t("Ordenar tomos"),
      a.t("Exportar archivos de esta carpeta"),
      a.t("Eliminar carpeta vacía")
    };
    a.menu(
        dir,
        options,
        i -> {
          if (i == 0) {
            a.collection.scope = "Todos";
            a.collection.folder = dir;
            a.collection.show();
          }
          if (i == 1)
            a.ask(
                a.t("Nueva ruta completa"),
                dir,
                s -> {
                  String dest = clean(s);
                  if (dest.isEmpty() || dest.equals(dir) || dest.startsWith(dir + "/")) return;
                  Set<String> all = folders();
                  if (all.contains(dest)) {
                    a.notice(a.t("Ya existe esa carpeta."));
                    return;
                  }
                  SharedPreferences.Editor e = a.shelf.edit();
                  for (String sub : all)
                    if (below(sub, dir)) {
                      String renamed = dest + sub.substring(dir.length());
                      for (String key :
                          new String[] {"dir.", "dirFav.", "dirRead.", "seriesDir."}) {
                        if (key.equals("dir.") || a.shelf.contains(key + sub))
                          e.putBoolean(
                              key + renamed, a.shelf.getBoolean(key + sub, key.equals("dir.")));
                        e.remove(key + sub);
                      }
                    }
                  for (String id : a.collection.ids()) {
                    String path = a.get("folder", id);
                    if (below(path, dir))
                      e.putString("folder." + id, dest + path.substring(dir.length()));
                  }
                  for (String sub : all)
                    if (below(sub, dir)) {
                      String renamed = dest + sub.substring(dir.length());
                      if (a.shelf.contains("dirCompleted." + sub))
                        e.putLong(
                            "dirCompleted." + renamed, a.shelf.getLong("dirCompleted." + sub, 0));
                      e.remove("dirCompleted." + sub);
                    }
                  e.apply();
                  a.collection.folder = dest;
                  a.collection.show();
                });
          if (i == 2 || i == 3) {
            boolean fav = i == 2;
            String key = fav ? "dirFav." : "dirRead.";
            boolean set = !a.shelf.getBoolean(key + dir, false);
            a.menu(
                set ? a.t("Marcar") : a.t("Desmarcar"),
                new String[] {
                  a.t("Solo esta carpeta")
                      + (!a.shelf.getBoolean(fav ? "recursiveFavorites" : "recursiveRead", !fav)
                          ? " ✓"
                          : ""),
                  a.t("Incluir subcarpetas y libros")
                      + (a.shelf.getBoolean(fav ? "recursiveFavorites" : "recursiveRead", !fav)
                          ? " ✓"
                          : "")
                },
                m -> {
                  markFolder(dir, fav, set, m == 1);
                  a.collection.populate();
                });
          }
          if (i == 4) {
            a.shelf
                .edit()
                .putBoolean("seriesDir." + dir, !a.shelf.getBoolean("seriesDir." + dir, false))
                .apply();
            folder(dir);
          }
          if (i == 5) {
            ArrayList<String> ids = new ArrayList<>();
            for (String id : a.collection.ids()) if (dir.equals(a.get("folder", id))) ids.add(id);
            Collections.sort(ids, this::compare);
            order(dir, ids);
          }
          if (i == 6) {
            a.files.exportFolder = dir;
            a.files.destination();
          }
          if (i == 7) {
            for (String id : a.collection.ids())
              if (below(a.get("folder", id), dir)) {
                a.notice(a.t("La carpeta contiene títulos."));
                return;
              }
            for (String sub : folders())
              if (!sub.equals(dir) && below(sub, dir)) {
                a.notice(a.t("La carpeta contiene subcarpetas."));
                return;
              }
            a.confirm(
                a.t("¿Eliminar la carpeta virtual vacía %1$s?", dir),
                () -> {
                  SharedPreferences.Editor e = a.shelf.edit();
                  for (String prefix :
                      new String[] {"dir.", "dirFav.", "dirRead.", "dirCompleted.", "seriesDir."})
                    e.remove(prefix + dir);
                  e.apply();
                  a.collection.folder = "";
                  a.collection.show();
                });
          }
        });
  }

  void markSettings() {
    boolean[] chosen = {
      a.shelf.getBoolean("recursiveFavorites", false), a.shelf.getBoolean("recursiveRead", true)
    };
    new AppDialogs(a)
        .setTitle(a.t("Marcas de carpetas"))
        .setMultiChoiceItems(
            new String[] {a.t("Favoritos incluye toda la rama"), a.t("Leído incluye toda la rama")},
            chosen,
            (d, n, on) -> chosen[n] = on)
        .setPositiveButton(
            a.t("Guardar"),
            (d, w) ->
                a.shelf
                    .edit()
                    .putBoolean("recursiveFavorites", chosen[0])
                    .putBoolean("recursiveRead", chosen[1])
                    .apply())
        .setNegativeButton(a.t("Cancelar"), null)
        .show();
  }

  void markFolder(String dir, boolean favorite, boolean enabled, boolean recursive) {
    String prefix = favorite ? "dirFav." : "dirRead.";
    SharedPreferences.Editor e = a.shelf.edit().putBoolean("dir." + dir, true);
    Set<String> dirs = new TreeSet<>(folders());
    dirs.add(dir);
    for (String sub : dirs) {
      if (!sub.equals(dir) && !(recursive && below(sub, dir))) continue;
      e.putBoolean(prefix + sub, enabled);
      if (!favorite) {
        if (enabled) e.putLong("dirCompleted." + sub, System.currentTimeMillis() / 1000);
        else e.remove("dirCompleted." + sub);
      }
    }
    if (recursive)
      for (String id : a.collection.ids())
        if (below(a.get("folder", id), dir)) {
          if (favorite) e.putBoolean("fav." + id, enabled);
          else state(e, id, enabled ? "Terminado" : "Sin empezar");
        }
    e.putBoolean(favorite ? "recursiveFavorites" : "recursiveRead", recursive).apply();
  }

  void deleteOriginals(List<String> ids) {
    a.confirm(
        a.t(
                "¿Borrar los originales de estos %1$d títulos? El proveedor puede eliminarlos"
                    + " definitivamente. Las copias privadas se conservan.\n\n",
                ids.size())
            + describe(ids),
        () ->
            a.job(
                () -> {
                  int count = 0;
                  List<String> errors = new ArrayList<>();
                  for (String id : ids)
                    try {
                      String uri = a.get("uri", id);
                      if (uri.isEmpty()) throw new UiException("Sin original vinculado");
                      if (!DocumentsContract.deleteDocument(a.getContentResolver(), Uri.parse(uri)))
                        throw new UiException("No se pudo borrar");
                      a.shelf.edit().remove("uri." + id).remove("move." + id).commit();
                      count++;
                    } catch (Exception ex) {
                      errors.add(a.title(id) + ": " + a.error(ex));
                    }
                  return Transfers.summary(a, count, errors);
                },
                a::notice));
  }

  String describe(List<String> ids) {
    StringBuilder s = new StringBuilder();
    for (String id : ids)
      s.append(a.title(id)).append("\n").append(a.get("uri", id)).append("\n\n");
    return s.toString();
  }

  void state(SharedPreferences.Editor e, String id, String state) {
    e.putString("state." + id, state);
    if ("Sin empezar".equals(state)) e.putInt("page." + id, 0);
    if ("Terminado".equals(state)) e.putLong("completed." + id, System.currentTimeMillis() / 1000);
    else e.remove("completed." + id);
  }

  static boolean below(String path, String root) {
    return root.isEmpty() || path.equals(root) || path.startsWith(root + "/");
  }

  int compare(String x, String y) {
    int o =
        Integer.compare(
            a.shelf.getInt("order." + x, Integer.MAX_VALUE),
            a.shelf.getInt("order." + y, Integer.MAX_VALUE));
    if (o == 0) o = Pages.naturalCompare(a.get("volume", x), a.get("volume", y));
    return o == 0 ? Pages.naturalCompare(a.title(x), a.title(y)) : o;
  }

  void order(String dir, List<String> ids) {
    String[] names = new String[ids.size()];
    for (int i = 0; i < names.length; i++) names[i] = (i + 1) + ". " + a.title(ids.get(i));
    new AppDialogs(a)
        .setTitle(a.t("Ordenar tomos"))
        .setItems(
            names,
            (d, i) ->
                a.menu(
                    names[i],
                    new String[] {a.t("Subir"), a.t("Bajar")},
                    m -> {
                      int other = i + (m == 0 ? -1 : 1);
                      if (other >= 0 && other < ids.size()) Collections.swap(ids, i, other);
                      order(dir, ids);
                    }))
        .setPositiveButton(
            a.t("Guardar"),
            (d, w) -> {
              SharedPreferences.Editor e = a.shelf.edit().putBoolean("seriesDir." + dir, true);
              for (int i = 0; i < ids.size(); i++) e.putInt("order." + ids.get(i), i);
              e.apply();
              a.collection.populate();
            })
        .setNegativeButton(a.t("Cancelar"), null)
        .show();
  }

  void batch() {
    List<String> ids = new ArrayList<>(a.collection.visible);
    if (ids.isEmpty()) {
      a.notice(a.t("No hay títulos en esta vista."));
      return;
    }
    String[] names = new String[ids.size()];
    boolean[] checked = new boolean[names.length];
    for (int i = 0; i < names.length; i++) names[i] = a.title(ids.get(i));
    AlertDialog d =
        new AppDialogs(a)
            .setTitle(a.t("Seleccionar títulos"))
            .setMultiChoiceItems(names, checked, (dialog, i, b) -> checked[i] = b)
            .setNeutralButton(a.t("Todos"), null)
            .setPositiveButton(
                a.t("Gestionar"),
                (dialog, w) -> {
                  ArrayList<String> chosen = new ArrayList<>();
                  for (int i = 0; i < ids.size(); i++) if (checked[i]) chosen.add(ids.get(i));
                  if (chosen.isEmpty()) return;
                  String[] ops = {
                    a.t("Agrupar en carpeta"),
                    a.t("Añadir a favoritos"),
                    a.t("Quitar de favoritos"),
                    "Sin empezar",
                    "En lectura",
                    "Terminado",
                    a.t("Retirar copias privadas"),
                    a.t("Mover originales"),
                    a.t("Borrar originales")
                  };
                  a.menu(
                      a.t("Títulos: %1$d", chosen.size()),
                      a.ts(ops),
                      n -> {
                        SharedPreferences.Editor e = a.shelf.edit();
                        if (n == 0) {
                          a.ask(
                              a.t("Carpeta de destino"),
                              "",
                              s -> {
                                for (String id : chosen) e.putString("folder." + id, clean(s));
                                e.apply();
                                a.collection.populate();
                              });
                          return;
                        }
                        if (n == 7) {
                          a.files.selected = new ArrayList<>(chosen);
                          a.files.exportFolder = "";
                          a.files.destination();
                          return;
                        }
                        if (n == 8) {
                          deleteOriginals(chosen);
                          return;
                        }
                        if (n == 6) {
                          a.confirm(
                              a.t(
                                      "¿Retirar %1$d copias privadas de esta colección?\n\n",
                                      chosen.size())
                                  + describe(chosen),
                              () -> {
                                for (String id : chosen)
                                  if (!a.file(id).exists() || a.file(id).delete())
                                    e.remove("title." + id);
                                e.apply();
                                a.collection.populate();
                              });
                          return;
                        }
                        for (String id : chosen) {
                          if (n <= 2) e.putBoolean("fav." + id, n == 1);
                          else state(e, id, ops[n]);
                        }
                        e.apply();
                        a.collection.populate();
                      });
                })
            .setNegativeButton(a.t("Cancelar"), null)
            .show();
    d.getButton(AlertDialog.BUTTON_NEUTRAL)
        .setOnClickListener(
            v -> {
              boolean flag = false;
              for (boolean b : checked)
                if (!b) {
                  flag = true;
                  break;
                }
              Arrays.fill(checked, flag);
              for (int i = 0; i < checked.length; i++) d.getListView().setItemChecked(i, flag);
            });
  }

  Uri child(Uri tree, Uri parent, String name) throws IOException {
    String id = DocumentsContract.getDocumentId(parent);
    Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
    try (Cursor c =
        a.getContentResolver()
            .query(
                children,
                new String[] {"document_id", "_display_name", "mime_type"},
                null,
                null,
                null)) {
      if (c == null) throw new UiException("No se pudo consultar el destino.");
      while (c.moveToNext())
        if (name.equals(c.getString(1))) {
          if (!DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2)))
            throw new UiException("No se pudo crear %1$s", name);
          return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
        }
    }
    return create(parent, DocumentsContract.Document.MIME_TYPE_DIR, name);
  }

  Uri create(Uri parent, String type, String name) throws IOException {
    Uri u = DocumentsContract.createDocument(a.getContentResolver(), parent, type, name);
    if (u == null) throw new UiException("No se pudo crear %1$s", name);
    return u;
  }

  void moveOriginal(String id, Uri parent) throws Exception {
    new DocumentMoves(a, a.shelf)
        .move(
            id,
            parent,
            a.get("title", id),
            id.endsWith(".pdf") ? "application/pdf" : "application/octet-stream");
  }

  int centralize(Uri tree, String dir, boolean move) throws Exception {
    return centralize(tree, dir, move, a.collection.ids());
  }

  int centralize(Uri tree, String dir, boolean move, List<String> selection) throws Exception {
    List<String> scoped = new ArrayList<>();
    for (String id : selection)
      if (below(a.get("folder", id), dir) && !scoped.contains(id)) scoped.add(id);
    if (scoped.isEmpty()) return 0;
    Operation.check();
    Uri root =
        DocumentsContract.buildDocumentUriUsingTree(
            tree, DocumentsContract.getTreeDocumentId(tree));
    if (!"B-Library".equals(a.name(root))) root = child(tree, root, "B-Library");
    int count = 0;
    for (String id : scoped) {
      Operation.check();
      String path = a.get("folder", id);
      if (!below(path, dir)) continue;
      Uri parent = root;
      for (String part : clean(path).split("/"))
        if (!part.isEmpty()) parent = child(tree, parent, part);
      if (move) {
        moveOriginal(id, parent);
        count++;
        continue;
      }
      Uri u =
          create(
              parent,
              id.endsWith(".pdf") ? "application/pdf" : "application/octet-stream",
              a.get("title", id));
      try (OutputStream out = a.files.output(u)) {
        if (id.endsWith(".cbr")) {
          try (Pages pages = new Pages(a.file(id), false)) {
            ComicArchive.start(out);
            for (int n = 0; n < pages.size(); n++) {
              ZipEntry item = pages.imageEntry(n);
              ComicArchive.entryHeader(
                  out,
                  String.format(Locale.ROOT, "%06d%s", n + 1, pages.extension(n)),
                  item.getSize(),
                  item.getCrc());
              pages.original(n, out);
            }
            ComicArchive.finish(out);
          }
        } else
          try (InputStream in = new FileInputStream(a.file(id))) {
            Transfers.copy(in, out);
          }
      } catch (Exception e) {
        DocumentsContract.deleteDocument(a.getContentResolver(), u);
        throw e;
      }
      count++;
    }
    return count;
  }
}
