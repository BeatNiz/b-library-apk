package com.beatniz.blibrary;

import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;

/** An overlay observes the actual controls; advancing never activates their actions. */
final class GuidedTour {
  final MainActivity a;
  final List<View> targets = new ArrayList<>();
  final List<String> messages = new ArrayList<>();
  Dialog dialog;
  int step;

  GuidedTour(MainActivity a) {
    this.a = a;
  }

  void add(View view, String message) {
    if (view != null) {
      targets.add(view);
      messages.add(message);
    }
  }

  View find(View view, String text) {
    if (view instanceof TextView && ((TextView) view).getText().toString().equals(text))
      return view;
    if (view instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
        View found = find(((ViewGroup) view).getChildAt(i), text);
        if (found != null) return found;
      }
    return null;
  }

  void start() {
    if (a.current == null) {
      add(
          find(a.root, a.t("Añadir")),
          a.t(
              "Añade documentos con el selector de Android: PDF, CBZ, CBR, CBT, CB7, EPUB, FB2 y"
                  + " TXT."));
      add(
          find(a.root, a.t("Filtros")),
          a.t("Combina carpeta, formato, favoritos y estado de lectura."));
      add(
          find(a.root, a.t("Más")),
          a.t(
              "Seleccionar varios permite marcar, agrupar, mover o retirar los títulos elegidos."
                  + " Los talleres están en Talleres; los respaldos y ajustes, en Más."));
      add(
          find(a.root, a.t("Más")),
          a.t(
              "Vista de biblioteca ofrece portadas y detalles con columnas. Gestionar carpetas"
                  + " permite ordenar una serie y marcar toda su rama."));
    } else {
      add(
          find(a.root, a.t("Opciones")),
          a.t(
              "Opciones reúne manga, doble página, miniaturas, escenas, rotulación y el editor"
                  + " PDF."));
      add(
          a.reader.view,
          a.t(
              "Desliza para pasar de página, pellizca para ampliar y arrastra para desplazarte. En"
                  + " pantalla completa, toca la página para salir."));
      add(
          find(a.root, a.t("Escenas")),
          a.t(
              "Guarda escenas con nombres y etiquetas. Puedes buscarlas, editarlas o gestionar"
                  + " varias a la vez."));
      add(
          find(a.root, a.t("‹ Biblioteca")),
          a.t("Regresa a tu colección. Tu página y preferencias se conservan."));
    }
    if (targets.isEmpty()) return;
    dialog = new Dialog(a);
    dialog.setOnKeyListener(
        (d, key, event) -> {
          if (event.getAction() != KeyEvent.ACTION_UP) return false;
          if (key == KeyEvent.KEYCODE_DPAD_RIGHT) {
            advance(1);
            return true;
          }
          if (key == KeyEvent.KEYCODE_DPAD_LEFT) {
            advance(-1);
            return true;
          }
          return false;
        });
    show();
  }

  void advance(int delta) {
    step = Math.max(0, step + delta);
    if (step >= targets.size()) dialog.dismiss();
    else show();
  }

  void show() {
    FrameLayout frame = new FrameLayout(a);
    View target = targets.get(step);
    View highlight =
        new View(a) {
          final RectF rect = new RectF();

          protected void onDraw(Canvas canvas) {
            int[] p = new int[2], origin = new int[2];
            target.getLocationOnScreen(p);
            getLocationOnScreen(origin);
            rect.set(
                p[0] - origin[0] - 4,
                p[1] - origin[1] - 4,
                p[0] - origin[0] + target.getWidth() + 4,
                p[1] - origin[1] + target.getHeight() + 4);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            Path shade = new Path();
            shade.setFillType(Path.FillType.EVEN_ODD);
            shade.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
            shade.addRoundRect(rect, 10, 10, Path.Direction.CW);
            paint.setColor(0xd9000000);
            canvas.drawPath(shade, paint);
            paint.setColor(a.accent());
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(a.dp(2));
            canvas.drawRoundRect(rect, 10, 10, paint);
          }

          public boolean onTouchEvent(android.view.MotionEvent e) {
            if (e.getAction() == android.view.MotionEvent.ACTION_UP
                && rect.contains(e.getX(), e.getY())) {
              performClick();
              advance(1);
            }
            return true;
          }

          public boolean performClick() {
            super.performClick();
            return true;
          }
        };
    frame.addView(highlight, new FrameLayout.LayoutParams(-1, -1));
    LinearLayout card = new LinearLayout(a);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12));
    card.setBackgroundColor(a.panelColor());
    card.addView(
        a.label(a.t("Tutorial · ") + (step + 1) + " / " + targets.size(), 18, MainActivity.AMBER));
    card.addView(a.label(messages.get(step), 16, MainActivity.PAPER));
    LinearLayout buttons = new LinearLayout(a);
    Button prev = a.button(a.t("Anterior"), () -> advance(-1));
    prev.setEnabled(step > 0);
    a.equal(buttons, prev);
    a.equal(buttons, a.button(a.t("Omitir"), () -> dialog.dismiss()));
    a.equal(
        buttons,
        a.button(
            step + 1 == targets.size() ? a.t("Entendido") : a.t("Siguiente"), () -> advance(1)));
    card.addView(buttons);
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
    lp.bottomMargin = a.dp(24);
    if (a.current != null && step >= 2) {
      lp.gravity = Gravity.TOP;
      lp.topMargin = a.dp(70);
    }
    frame.addView(card, lp);
    dialog.setContentView(frame);
    dialog.show();
    Window window = dialog.getWindow();
    window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    window.setLayout(-1, -1);
  }
}
