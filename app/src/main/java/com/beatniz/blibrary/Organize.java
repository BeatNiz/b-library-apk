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
    names.add("Crear carpeta…");
    names.addAll(folders());
    a.menu(
        "Gestionar carpetas",
        names.toArray(new String[0]),
        n -> {
          if (n == 0) {
            a.ask(
                "Ruta de la carpeta virtual",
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
      "Ver títulos",
      "Renombrar o mover carpeta",
      "Marcar o quitar favorito",
      "Estado de lectura",
      "Tratar como serie " + (a.shelf.getBoolean("seriesDir." + dir, false) ? "✓" : ""),
      "Ordenar tomos",
      "Exportar archivos de esta carpeta"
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
                "Nueva ruta completa",
                dir,
                s -> {
                  String dest = clean(s);
                  if (dest.isEmpty() || dest.equals(dir) || dest.startsWith(dir + "/")) return;
                  Set<String> all = folders();
                  if (all.contains(dest)) {
                    a.notice("Ya existe esa carpeta.");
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
                  e.apply();
                  a.collection.folder = dest;
                  a.collection.show();
                });
          if (i == 2 || i == 3) {
            boolean fav = i == 2;
            String key = fav ? "dirFav." : "dirRead.";
            boolean set = !a.shelf.getBoolean(key + dir, false);
            a.menu(
                set ? "Marcar" : "Desmarcar",
                new String[] {"Solo esta carpeta", "Incluir subcarpetas y libros"},
                m -> {
                  SharedPreferences.Editor e = a.shelf.edit().putBoolean(key + dir, set);
                  if (m == 1) {
                    for (String sub : folders()) if (below(sub, dir)) e.putBoolean(key + sub, set);
                    for (String id : a.collection.ids())
                      if (below(a.get("folder", id), dir)) {
                        if (fav) e.putBoolean("fav." + id, set);
                        else state(e, id, set ? "Terminado" : "Sin empezar");
                      }
                  }
                  e.apply();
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
        });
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
    new AlertDialog.Builder(a)
        .setTitle("Ordenar tomos")
        .setItems(
            names,
            (d, i) ->
                a.menu(
                    names[i],
                    new String[] {"Subir", "Bajar"},
                    m -> {
                      int other = i + (m == 0 ? -1 : 1);
                      if (other >= 0 && other < ids.size()) Collections.swap(ids, i, other);
                      order(dir, ids);
                    }))
        .setPositiveButton(
            "Guardar",
            (d, w) -> {
              SharedPreferences.Editor e = a.shelf.edit().putBoolean("seriesDir." + dir, true);
              for (int i = 0; i < ids.size(); i++) e.putInt("order." + ids.get(i), i);
              e.apply();
              a.collection.populate();
            })
        .setNegativeButton("Cancelar", null)
        .show();
  }

  void batch() {
    List<String> ids = new ArrayList<>(a.collection.visible);
    if (ids.isEmpty()) {
      a.notice("No hay títulos en esta vista.");
      return;
    }
    String[] names = new String[ids.size()];
    boolean[] checked = new boolean[names.length];
    for (int i = 0; i < names.length; i++) names[i] = a.title(ids.get(i));
    AlertDialog d =
        new AlertDialog.Builder(a)
            .setTitle("Seleccionar títulos")
            .setMultiChoiceItems(names, checked, (dialog, i, b) -> checked[i] = b)
            .setNeutralButton("Todos", null)
            .setPositiveButton(
                "Gestionar",
                (dialog, w) -> {
                  ArrayList<String> chosen = new ArrayList<>();
                  for (int i = 0; i < ids.size(); i++) if (checked[i]) chosen.add(ids.get(i));
                  if (chosen.isEmpty()) return;
                  String[] ops = {
                    "Agrupar en carpeta",
                    "Añadir a favoritos",
                    "Quitar de favoritos",
                    "Sin empezar",
                    "En lectura",
                    "Terminado",
                    "Retirar copias privadas"
                  };
                  a.menu(
                      chosen.size() + " títulos",
                      ops,
                      n -> {
                        SharedPreferences.Editor e = a.shelf.edit();
                        if (n == 0) {
                          a.ask(
                              "Carpeta de destino",
                              "",
                              s -> {
                                for (String id : chosen) e.putString("folder." + id, clean(s));
                                e.apply();
                                a.collection.populate();
                              });
                          return;
                        }
                        if (n == 6) {
                          a.confirm(
                              "¿Retirar " + chosen.size() + " copias privadas de esta colección?",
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
            .setNegativeButton("Cancelar", null)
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
      if (c != null)
        while (c.moveToNext())
          if (name.equals(c.getString(1))
              && DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2)))
            return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
    }
    return create(parent, DocumentsContract.Document.MIME_TYPE_DIR, name);
  }

  Uri create(Uri parent, String type, String name) throws IOException {
    Uri u = DocumentsContract.createDocument(a.getContentResolver(), parent, type, name);
    if (u == null) throw new IOException("No se pudo crear " + name);
    return u;
  }

  void moveOriginal(String id, Uri parent) throws Exception {
    String source = a.get("uri", id);
    if (source.isEmpty()) throw new IOException("Localiza primero el original de " + a.title(id));
    Uri original = Uri.parse(source);
    String name = a.get("title", id);
    Uri target =
        create(parent, id.endsWith(".pdf") ? "application/pdf" : "application/octet-stream", name);
    java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
    byte[] expected;
    try {
      try (InputStream in =
              new java.security.DigestInputStream(
                  a.getContentResolver().openInputStream(original), sha);
          OutputStream out = a.files.output(target)) {
        Transfers.copy(in, out);
      }
      expected = sha.digest();
      try (InputStream in =
          new java.security.DigestInputStream(
              a.getContentResolver().openInputStream(target), sha)) {
        byte[] buffer = new byte[65536];
        while (in.read(buffer) != -1) {}
      }
      if (!java.util.Arrays.equals(expected, sha.digest()))
        throw new IOException("La copia no coincide con el original.");
    } catch (Exception e) {
      DocumentsContract.deleteDocument(a.getContentResolver(), target);
      throw e;
    }
    if (!DocumentsContract.deleteDocument(a.getContentResolver(), original))
      throw new IOException("Copia verificada. El proveedor conservó el original.");
    a.shelf.edit().putString("uri." + id, target.toString()).apply();
  }

  int centralize(Uri tree, String dir, boolean move) throws Exception {
    Uri root =
        DocumentsContract.buildDocumentUriUsingTree(
            tree, DocumentsContract.getTreeDocumentId(tree));
    int count = 0;
    for (String id : a.collection.ids()) {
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
