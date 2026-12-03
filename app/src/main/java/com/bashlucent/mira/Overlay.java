package com.bashlucent.mira;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The rolling Mira orb at the top of the screen, shown over any app while Mira is on.
 * It also lets Android allow Mira to open apps and answer calls while you are in another app.
 * Tap it to stop Mira
 */
final class Overlay {
    private static Overlay one;

    static synchronized Overlay get(Context c) {
        if (one == null) one = new Overlay(c.getApplicationContext());
        return one;
    }

    static boolean allowed(Context c) {
        return Settings.canDrawOverlays(c);
    }

    private final Context ctx;
    private Runnable onTap;
    private LinearLayout view;
    private OrbView orb;
    private TextView words;

    private Overlay(Context ctx) {
        this.ctx = ctx;
    }

    void onTap(Runnable r) {
        onTap = r;
    }

    void show() {
        if (view != null || !allowed(ctx)) return;
        float dp = ctx.getResources().getDisplayMetrics().density;
        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        int pad = (int) (8 * dp);
        pill.setPadding(pad, pad, (int) (16 * dp), pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#E6000000"));
        bg.setStroke((int) (1.5f * dp), Color.parseColor("#556D3BFF"));
        bg.setCornerRadius(40 * dp);
        pill.setBackground(bg);

        orb = new OrbView(ctx);
        int size = (int) (52 * dp);
        pill.addView(orb, new LinearLayout.LayoutParams(size, size));

        words = new TextView(ctx);
        words.setTextColor(Color.WHITE);
        words.setTextSize(15);
        words.setMaxLines(3);
        words.setEllipsize(TextUtils.TruncateAt.END);
        words.setMaxWidth((int) (250 * dp));
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        wl.leftMargin = (int) (10 * dp);
        pill.addView(words, wl);
        pill.setOnClickListener(v -> {
            if (onTap != null) onTap.run();
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = (int) (36 * dp);
        try {
            ctx.getSystemService(WindowManager.class).addView(pill, lp);
            view = pill;
            set("Listening...");
        } catch (RuntimeException e) {
            view = null;
        }
    }

    void set(String text) {
        if (words != null) words.setText(text);
    }

    void mode(int m) {
        if (orb != null) orb.setMode(m);
    }

    void level(float rmsDb) {
        if (orb != null) orb.setLevel(rmsDb);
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
        orb = null;
        words = null;
    }
}
