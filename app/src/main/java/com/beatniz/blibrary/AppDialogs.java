package com.beatniz.blibrary;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.*;

/** Shared app chrome; Android retains focus, keyboard, lists and dialog semantics. */
final class AppDialogs extends AlertDialog.Builder {
  final MainActivity a;

  AppDialogs(MainActivity a) {
    super(a);
    this.a = a;
  }

  @Override
  public AlertDialog.Builder setTitle(CharSequence title) {
    return setCustomTitle(header(a, title));
  }

  static View header(MainActivity a, CharSequence title) {
    LinearLayout row = new LinearLayout(a);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(a.dp(24), a.dp(24), a.dp(24), a.dp(12));
    ImageView icon = new ImageView(a);
    icon.setImageResource(a.prism() ? R.drawable.prism_icon : R.drawable.mark);
    icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    row.addView(icon, new LinearLayout.LayoutParams(a.dp(32), a.dp(32)));
    TextView label = a.label(title.toString(), 21, MainActivity.PAPER);
    label.setPadding(a.dp(12), 0, 0, 0);
    label.setTypeface(
        Typeface.create(
            a.prism() ? "serif" : "sans-serif-medium",
            a.prism() ? Typeface.BOLD_ITALIC : Typeface.NORMAL));
    if (Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
    row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
    return row;
  }

  static PopupWindow notice(MainActivity a, String message) {
    LinearLayout card = new LinearLayout(a);
    card.setGravity(Gravity.CENTER_VERTICAL);
    card.setPadding(a.dp(16), a.dp(8), a.dp(8), a.dp(8));
    GradientDrawable background = new GradientDrawable();
    background.setColor(a.prism() ? 0xff181818 : 0xff191f28);
    background.setCornerRadius(a.dp(16));
    background.setStroke(a.dp(1), a.prism() ? 0xff666666 : 0xffaa7838);
    card.setBackground(background);
    TextView text = a.label(message, 16, MainActivity.PAPER);
    text.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    ScrollView scroll = new ScrollView(a);
    scroll.addView(text);
    int maxHeight = a.getResources().getDisplayMetrics().heightPixels / 3;
    scroll.setFillViewport(false);
    card.addView(scroll, new LinearLayout.LayoutParams(0, -2, 1));
    PopupWindow popup =
        new PopupWindow(
            card, a.getResources().getDisplayMetrics().widthPixels - a.dp(32), -2, false);
    Button close = a.button("×", popup::dismiss);
    close.setContentDescription(a.t("Cerrar aviso"));
    card.addView(close, new LinearLayout.LayoutParams(a.dp(48), a.dp(48)));
    popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
    popup.setOutsideTouchable(true);
    popup.setElevation(a.dp(8));
    popup.showAtLocation(a.root, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, a.dp(32));
    scroll.post(
        () -> {
          if (scroll.getHeight() > maxHeight) {
            scroll.getLayoutParams().height = maxHeight;
            scroll.requestLayout();
          }
        });
    int duration = 8000;
    AccessibilityManager accessibility =
        (AccessibilityManager) a.getSystemService(a.ACCESSIBILITY_SERVICE);
    if (Build.VERSION.SDK_INT >= 29 && accessibility != null)
      duration =
          accessibility.getRecommendedTimeoutMillis(
              duration,
              AccessibilityManager.FLAG_CONTENT_TEXT | AccessibilityManager.FLAG_CONTENT_CONTROLS);
    Handler handler = new Handler(Looper.getMainLooper());
    Runnable dismiss = popup::dismiss;
    handler.postDelayed(dismiss, duration);
    popup.setOnDismissListener(() -> handler.removeCallbacks(dismiss));
    text.announceForAccessibility(message);
    return popup;
  }
}
