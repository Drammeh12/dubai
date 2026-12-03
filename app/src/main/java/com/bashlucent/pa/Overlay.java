package com.bashlucent.pa;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * The small P.A. bubble shown over other apps during a conversation, so you can see P.A. is listening
 * while WhatsApp is open. Tap it to stop. Android also needs it visible before P.A. may open apps for you.
 */
final class Overlay {
    private final Context ctx;
    private final Runnable onTap;
    private TextView view;

    Overlay(Context ctx, Runnable onTap) {
        this.ctx = ctx;
        this.onTap = onTap;
    }

    static boolean allowed(Context c) {
        return Settings.canDrawOverlays(c);
    }

    void show() {
        if (view != null || !allowed(ctx)) return;
        float dp = ctx.getResources().getDisplayMetrics().density;
        TextView t = new TextView(ctx);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setMaxLines(3);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setMaxWidth((int) (300 * dp));
        int pad = (int) (14 * dp);
        t.setPadding(pad, (int) (10 * dp), pad, (int) (10 * dp));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#F0122A5C"));
        bg.setStroke((int) (2 * dp), Color.parseColor("#5B8CFF"));
        bg.setCornerRadius(24 * dp);
        t.setBackground(bg);
        t.setOnClickListener(v -> onTap.run());
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = (int) (48 * dp);
        try {
            ctx.getSystemService(WindowManager.class).addView(t, lp);
            view = t;
            set("Listening...");
        } catch (RuntimeException e) {
            view = null;
        }
    }

    void set(String text) {
        if (view != null) view.setText("P.A.  " + text);
    }

    boolean showing() {
        return view != null;
    }

    void hide() {
        if (view == null) return;
        try {
            ctx.getSystemService(WindowManager.class).removeView(view);
        } catch (RuntimeException ignored) {
            // already gone
        }
        view = null;
    }
}
