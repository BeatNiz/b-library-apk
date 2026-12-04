package com.beatniz.blibrary;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
  static final int INK = 0xff10141b, AMBER = 0xffffbc54, PAPER = 0xfff5eee3;
  static final ExecutorService worker = Executors.newSingleThreadExecutor();
  SharedPreferences shelf;
  LinearLayout root;
  CollectionScreen collection;
  Reader reader;
  Transfers files;
  Organize organize;
  String current;
  volatile int generation;
  PopupWindow noticePopup;

  @Override
  protected void attachBaseContext(Context base) {
    super.attachBaseContext(I18n.wrap(base));
  }

  String t(String source, Object... args) {
    return I18n.text(this, source, args);
  }

  String[] ts(String[] sources) {
    String[] result = new String[sources.length];
    for (int n = 0; n < result.length; n++) result[n] = t(sources[n]);
    return result;
  }

  String error(Exception error) {
    return UiException.message(this, error);
  }

  void language() {
    String selected = I18n.language(this);
    int checked = java.util.Arrays.asList(I18n.TAGS).indexOf(selected);
    new AppDialogs(this)
        .setTitle(t("Idioma de la app"))
        .setSingleChoiceItems(
            I18n.NAMES,
            checked,
            (dialog, n) -> {
              dialog.dismiss();
              if (!I18n.TAGS[n].equals(selected)) {
                getSharedPreferences("ui", MODE_PRIVATE)
                    .edit()
                    .putString("language", I18n.TAGS[n])
                    .commit();
                recreate();
              }
            })
        .setNegativeButton(t("Cancelar"), null)
        .show();
  }

  public void onCreate(Bundle state) {
    shelf = getSharedPreferences("collection", MODE_PRIVATE);
    setTheme(
        flcl()
            ? R.style.FlclTheme
            : puebla() ? R.style.PueblaTheme : prism() ? R.style.PrismTheme : R.style.AstroTheme);
    super.onCreate(state);
    if (!Authorship.valid(Authorship.LABEL, Authorship.PROFILE)) {
      new AppDialogs(this)
          .setMessage(t("La autoría de B-Library ha cambiado."))
          .setPositiveButton(t("Cerrar"), (d, w) -> finish())
          .setCancelable(false)
          .show();
      return;
    }
    WorkshopFonts.init(this);
    PDFBoxResourceLoader.init(getApplicationContext());
    shelf = getSharedPreferences("collection", MODE_PRIVATE);
    root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setBackgroundColor(
        flcl() ? 0xff142024 : puebla() ? 0xff091a2d : prism() ? android.graphics.Color.BLACK : INK);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(
              dp(8) + i.getSystemWindowInsetLeft(),
              i.getSystemWindowInsetTop(),
              dp(8) + i.getSystemWindowInsetRight(),
              i.getSystemWindowInsetBottom());
          return i;
        });
    setContentView(root);
    organize = new Organize(this);
    collection = new CollectionScreen(this);
    reader = new Reader(this);
    files = new Transfers(this, state);
    if (IncomingDocument.receive(this, getIntent())) return;
    String saved = state == null ? null : state.getString("doc");
    if (saved != null && shelf.contains("title." + saved)) read(saved, page(saved));
    else library();
    if (!shelf.getBoolean("tutorial", false)) {
      shelf.edit().putBoolean("tutorial", true).apply();
      tutorial();
    }
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    IncomingDocument.receive(this, intent);
  }

  void tutorial() {
    new GuidedTour(this).start();
  }

  @Override
  public boolean onKeyDown(int key, KeyEvent event) {
    if (event.isCtrlPressed() && key == KeyEvent.KEYCODE_O) {
      files.pick(Transfers.BOOKS, "*/*", true);
      return true;
    }
    if (current == null && event.isCtrlPressed() && key == KeyEvent.KEYCODE_F) {
      if (collection.search != null) {
        collection.search.requestFocus();
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
            .showSoftInput(
                collection.search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
      }
      return true;
    }
    if (current == null || reader.view.page == null) return super.onKeyDown(key, event);
    switch (key) {
      case KeyEvent.KEYCODE_DPAD_RIGHT:
        reader.move(!reader.flag("rtl"));
        return true;
      case KeyEvent.KEYCODE_DPAD_LEFT:
        reader.move(reader.flag("rtl"));
        return true;
      case KeyEvent.KEYCODE_PAGE_DOWN:
        reader.move(true);
        return true;
      case KeyEvent.KEYCODE_PAGE_UP:
        reader.move(false);
        return true;
      case KeyEvent.KEYCODE_MOVE_HOME:
        read(current, 0);
        return true;
      case KeyEvent.KEYCODE_MOVE_END:
        read(current, reader.count - 1);
        return true;
      case KeyEvent.KEYCODE_B:
        reader.scenes(current);
        return true;
      case KeyEvent.KEYCODE_T:
        reader.thumbs();
        return true;
      case KeyEvent.KEYCODE_M:
        reader.toggle("rtl");
        return true;
      case KeyEvent.KEYCODE_D:
        reader.toggle("spread");
        return true;
      case KeyEvent.KEYCODE_F11:
        reader.full = !reader.full;
        read(current, reader.index);
        return true;
      case KeyEvent.KEYCODE_PLUS:
      case KeyEvent.KEYCODE_EQUALS:
      case KeyEvent.KEYCODE_NUMPAD_ADD:
        reader.view.setZoom(reader.view.zoom * 1.4f);
        return true;
      case KeyEvent.KEYCODE_MINUS:
      case KeyEvent.KEYCODE_NUMPAD_SUBTRACT:
        reader.view.setZoom(reader.view.zoom / 1.4f);
        return true;
      case KeyEvent.KEYCODE_ESCAPE:
        if (reader.view.tool != null) {
          reader.view.tool = null;
          reader.toolHint(null);
          return true;
        }
        if (reader.full) {
          reader.full = false;
          read(current, reader.index);
          return true;
        }
        break;
      case KeyEvent.KEYCODE_F:
        if (event.isCtrlPressed()) {
          if (current.equals(reader.pe.active)) ask(t("Buscar en el PDF"), "", reader.pe::search);
          else reader.scenes(current);
          return true;
        }
        break;
      case KeyEvent.KEYCODE_Z:
        if (event.isCtrlPressed()) {
          if (reader.ht.history(event.isShiftPressed())) reader.ht.preview();
          return true;
        }
        break;
      case KeyEvent.KEYCODE_G:
        if (event.isCtrlPressed()) {
          reader.jump();
          return true;
        }
        break;
    }
    return super.onKeyDown(key, event);
  }

  int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  TextView label(String text, int size, int color) {
    TextView v = new TextView(this);
    v.setText(text);
    v.setTextSize(size);
    v.setTextColor(
        color == AMBER
            ? accent()
            : puebla() && color == PAPER
                ? 0xfff1f9ff
                : prism() && color == PAPER ? 0xfff3f3f3 : color);
    v.setPadding(0, dp(5), 0, dp(5));
    return v;
  }

  boolean prism() {
    return !flcl() && !puebla() && shelf.getBoolean("prism", BuildConfig.PINK_FLOYD);
  }

  boolean puebla() {
    return !flcl() && shelf.getBoolean("puebla", BuildConfig.PUEBLA);
  }

  boolean flcl() {
    return shelf.getBoolean("flcl", false);
  }

  int accent() {
    return flcl() ? 0xffffa58b : puebla() ? 0xff93d4ff : prism() ? 0xffdedede : AMBER;
  }

  int panelColor() {
    return flcl() ? 0xff1d3338 : puebla() ? 0xff10253b : prism() ? 0xff181818 : 0xff191f28;
  }

  int brandIcon() {
    return flcl()
        ? R.drawable.flcl_mark
        : puebla() ? R.drawable.puebla_crest : prism() ? R.drawable.prism_icon : R.drawable.mark;
  }

  Button button(String title, Runnable action) {
    Button b = new Button(this);
    b.setText(title);
    b.setAllCaps(false);
    b.setTextSize(14);
    b.setMinHeight(dp(48));
    b.setMinimumHeight(dp(48));
    b.setOnClickListener(v -> action.run());
    return b;
  }

  Button primary(String title, Runnable action) {
    Button b = button(title, action);
    b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent()));
    b.setTextColor(INK);
    return b;
  }

  @Override
  public void onConfigurationChanged(android.content.res.Configuration config) {
    super.onConfigurationChanged(config);
    if (collection == null || reader == null) return;
    if (current == null) collection.show();
    else reader.show(current, reader.index);
  }

  void equal(LinearLayout row, View v) {
    row.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
  }

  interface Choice {
    void accept(int index);
  }

  void menu(String title, String[] items, Choice select) {
    new AppDialogs(this)
        .setTitle(title)
        .setItems(items, (d, i) -> select.accept(i))
        .setNegativeButton(t("Cerrar"), null)
        .show();
  }

  interface Input {
    void accept(String value);
  }

  void ask(String title, String value, Input save) {
    EditText field = new EditText(this);
    field.setText(value);
    field.selectAll();
    LinearLayout form = new LinearLayout(this);
    form.setPadding(dp(24), dp(8), dp(24), dp(8));
    form.addView(field, new LinearLayout.LayoutParams(-1, -2));
    new AppDialogs(this)
        .setTitle(title)
        .setView(form)
        .setPositiveButton(t("Aceptar"), (d, i) -> save.accept(field.getText().toString().trim()))
        .setNegativeButton(t("Cancelar"), null)
        .show();
  }

  void confirm(String text, Runnable ok) {
    new AppDialogs(this)
        .setTitle(t("Confirmar"))
        .setMessage(text)
        .setPositiveButton(t("Continuar"), (d, i) -> ok.run())
        .setNegativeButton(t("Cancelar"), null)
        .show();
  }

  void dismissNotice() {
    if (noticePopup != null) noticePopup.dismiss();
    noticePopup = null;
  }

  void notice(String msg) {
    if (isFinishing() || isDestroyed()) return;
    if (noticePopup != null) noticePopup.dismiss();
    noticePopup = AppDialogs.notice(this, msg);
  }

  void fail(Exception e) {
    if (!isDestroyed())
      new AppDialogs(this)
          .setTitle(t("Operación incompleta"))
          .setMessage(error(e))
          .setPositiveButton(t("Cerrar"), null)
          .show();
  }

  interface Work<T> {
    T run() throws Exception;
  }

  interface Done<T> {
    void done(T result);
  }

  <T> void job(Work<T> work, Done<T> done) {
    runJob(work, done, false);
  }

  <T> void cancellable(Work<T> work, Done<T> done) {
    runJob(work, done, true);
  }

  <T> void runJob(Work<T> work, Done<T> done, boolean cancelable) {
    android.os.CancellationSignal signal = new android.os.CancellationSignal();
    ProgressDialog dialog = new ProgressDialog(this);
    dialog.setCustomTitle(AppDialogs.header(this, "B-Library"));
    dialog.setMessage(t("Procesando…"));
    dialog.setIndeterminate(true);
    dialog.setCancelable(false);
    if (cancelable)
      dialog.setButton(ProgressDialog.BUTTON_NEGATIVE, t("Cancelar"), (d, w) -> signal.cancel());
    dialog.show();
    if (cancelable)
      dialog
          .getButton(ProgressDialog.BUTTON_NEGATIVE)
          .setOnClickListener(
              v -> {
                signal.cancel();
                dialog.setMessage(t("Finalizando la cancelación…"));
                dialog.getButton(ProgressDialog.BUTTON_NEGATIVE).setEnabled(false);
              });
    worker.execute(
        () -> {
          Operation.current.set(signal);
          try {
            Operation.check();
            T result = work.run();
            runOnUiThread(
                () -> {
                  if (!isDestroyed()) {
                    dialog.dismiss();
                    done.done(result);
                  }
                });
          } catch (Exception e) {
            runOnUiThread(
                () -> {
                  if (!isDestroyed()) {
                    dialog.dismiss();
                    if (e instanceof android.os.OperationCanceledException)
                      notice(t("Operación cancelada. Se conservan los pasos terminados."));
                    else fail(e);
                  }
                });
          } finally {
            Operation.current.remove();
          }
        });
  }

  String title(String id) {
    return shelf.getString("display." + id, shelf.getString("title." + id, ""));
  }

  String get(String key, String id) {
    return shelf.getString(key + "." + id, "");
  }

  int page(String id) {
    return shelf.getInt("page." + id, 0);
  }

  File file(String id) {
    return new File(getFilesDir(), id);
  }

  String name(Uri uri) {
    try (Cursor c =
        getContentResolver()
            .query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
      if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
    }
    return String.valueOf(uri.getLastPathSegment());
  }

  void library() {
    current = null;
    reader.pe.active = null;
    generation++;
    reader.full = false;
    getWindow().getDecorView().setSystemUiVisibility(0);
    collection.show();
  }

  void read(String id, int page) {
    if (!file(id).isFile()) {
      confirm(
          t("¿Localizar el documento de %1$s?", title(id)),
          () -> {
            files.locate = id;
            files.pick(Transfers.LOCATE, "*/*", false);
          });
      return;
    }
    current = id;
    reader.show(id, page);
  }

  public void onBackPressed() {
    if (current != null && reader.view.tool != null) {
      reader.view.tool = null;
      reader.view.stroke = null;
      reader.view.invalidate();
      reader.toolHint(null);
    } else if (current != null && reader.full) {
      reader.full = false;
      reader.show(current, reader.index);
    } else if (current != null) library();
    else super.onBackPressed();
  }

  @Override
  protected void onPause() {
    if (noticePopup != null) noticePopup.dismiss();
    super.onPause();
  }

  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putString("doc", current);
    files.save(b);
  }

  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (result != RESULT_OK) {
      if (request == Transfers.DEST) files.selected = null;
      if (request == Transfers.SAVE && files.staged != null) {
        files.staged.delete();
        files.staged = null;
      }
    }
    if (result == RESULT_OK && data != null) files.result(request, data);
  }
}
