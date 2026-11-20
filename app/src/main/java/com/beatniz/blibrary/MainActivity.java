package com.beatniz.blibrary;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final int INK = 0xff10141b, AMBER = 0xffffbc54, PAPER = 0xfff5eee3;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private SharedPreferences shelf;
    private LinearLayout root;
    private String current;
    private int generation;
    private boolean importing;

    public void onCreate(Bundle state) {
        super.onCreate(state);
        shelf = getSharedPreferences("collection", MODE_PRIVATE);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(INK);
        root.setOnApplyWindowInsetsListener((v,insets) -> {
            v.setPadding(dp(16)+insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                    dp(16)+insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(root);
        String saved = state == null ? null : state.getString("doc");
        if (saved != null) read(saved, page(saved)); else library();
    }

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private TextView label(String text, int sp, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setPadding(0,dp(8),0,dp(8));
        return v;
    }
    private Button button(String title, Runnable action) {
        Button b = new Button(this);
        b.setText(title);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        return b;
    }
    private void library() {
        current = null;
        generation++;
        root.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        root.addView(scroll, -1, -1);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        ImageView banner = new ImageView(this);
        banner.setImageResource(R.drawable.astro_skull);
        banner.setScaleType(ImageView.ScaleType.CENTER_CROP);
        list.addView(banner,-1,dp(128));
        list.addView(label("B-Library",32,PAPER));
        TextView author = label("BEATNIZ ↗",16,AMBER);
        author.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/BeatNiz"))); }
            catch (ActivityNotFoundException e) { message("No hay navegador disponible."); }
        });
        list.addView(author);
        list.addView(label("Mi colección",24,PAPER));
        Button add = button(importing ? "Importando…" : "Añadir documento", this::pick);
        add.setEnabled(!importing);
        list.addView(add);
        List<String> keys = new ArrayList<>();
        for (String key : shelf.getAll().keySet()) if (key.startsWith("title.")) keys.add(key.substring(6));
        Collections.sort(keys,(a,b) -> title(a).compareToIgnoreCase(title(b)));
        if (keys.isEmpty()) list.addView(label("Elige un PDF o CBZ para empezar a leer.",16,PAPER));
        for (String key : keys) {
            Button row = button(title(key)+"  ·  Pág. "+(page(key)+1), () -> read(key,page(key)));
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            list.addView(row);
        }
    }
    private String title(String key) { return shelf.getString("title."+key,""); }
    private int page(String key) { return shelf.getInt("page."+key,0); }
    private void pick() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("*/*");
        startActivityForResult(picker,1);
    }
    private void message(String text) {
        Toast.makeText(this,text,Toast.LENGTH_LONG).show();
    }
    protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request != 1 || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        importing = true;
        library();
        worker.execute(() -> {
            String problem = null;
            File temp = null;
            try {
                String name = uri.getLastPathSegment();
                try (Cursor c = getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
                    if (c != null && c.moveToFirst() && !c.isNull(0)) name = c.getString(0);
                }
                String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
                boolean pdf = lower.endsWith(".pdf") || "application/pdf".equals(getContentResolver().getType(uri));
                if (!pdf && !lower.endsWith(".cbz"))
                    throw new IOException(lower.endsWith(".cbr") ? "CBR aún no está disponible. Elige un PDF o CBZ." : "Elige un archivo PDF o CBZ.");
                String id = UUID.nameUUIDFromBytes(uri.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString() + (pdf ? ".pdf" : ".cbz");
                if (!shelf.contains("title."+id)) {
                    temp = File.createTempFile("import-", ".tmp", getCacheDir());
                    try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(temp)) {
                        if (in == null) throw new IOException("El proveedor no entregó el documento.");
                        byte[] buffer = new byte[65536];
                        int n;
                        while ((n=in.read(buffer)) != -1) out.write(buffer,0,n);
                    }
                    try (Pages pages = new Pages(temp,pdf)) { pages.read(0).recycle(); }
                    if (!temp.renameTo(new File(getFilesDir(),id))) throw new IOException("No se pudo guardar el documento.");
                    shelf.edit().putString("title."+id,name).apply();
                }
            } catch (Exception e) { problem = "No se pudo añadir. "+detail(e); }
            finally { if (temp != null) temp.delete(); }
            String error = problem;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                importing = false;
                if (current == null) library();
                if (error != null) message(error);
            });
        });
    }

    private String detail(Exception e) {
        return e.getLocalizedMessage() == null ? "Comprueba el archivo y el espacio disponible." : e.getLocalizedMessage();
    }

    private void read(String id,int requested) {
        current = id;
        int ticket = ++generation;
        root.removeAllViews();
        root.addView(button("‹ Biblioteca",this::library));
        TextView title = label(title(id),18,AMBER);
        title.setSingleLine();
        root.addView(title);
        ImageView image = new ImageView(this);
        root.addView(image,new LinearLayout.LayoutParams(-1,0,1));
        TextView counter = label("Abriendo…",16,PAPER);
        counter.setGravity(Gravity.CENTER);
        root.addView(counter);
        worker.execute(() -> {
            try (Pages book = new Pages(new File(getFilesDir(),id),id.endsWith(".pdf"))) {
                int count = book.size(), index = Math.min(Math.max(requested,0),count-1);
                Bitmap bitmap = book.read(index);
                runOnUiThread(() -> {
                    if (ticket != generation || isDestroyed()) { bitmap.recycle(); return; }
                    image.setImageBitmap(bitmap);
                    image.setContentDescription("Página "+(index+1));
                    counter.setText("Página "+(index+1)+" de "+count);
                    shelf.edit().putInt("page."+id,index).apply();
                    LinearLayout bar = new LinearLayout(this);
                    root.addView(bar);
                    Button prev = button("Anterior",() -> read(id,index-1));
                    Button next = button("Siguiente",() -> read(id,index+1));
                    prev.setEnabled(index>0);
                    next.setEnabled(index+1<count);
                    bar.addView(prev,new LinearLayout.LayoutParams(0,-2,1));
                    bar.addView(next,new LinearLayout.LayoutParams(0,-2,1));
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (ticket == generation && !isDestroyed()) counter.setText("No se pudo abrir la página. "+detail(e));
                });
            }
        });
    }
    public void onBackPressed() { if (current != null) library(); else super.onBackPressed(); }
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("doc",current);
    }
    protected void onDestroy() { worker.shutdown(); super.onDestroy(); }
}
