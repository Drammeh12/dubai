package com.bashlucent.mira;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small helpers so every Mira screen looks the same (black with the Mira cyan, violet and pink). */
final class Ui {
    private Ui() {}

    static final int BG = Color.parseColor("#000000");
    static final int CARD = Color.parseColor("#14121F");
    static final int ACCENT = Color.parseColor("#6D3BFF");
    static final int CYAN = Color.parseColor("#22D3EE");
    static final int PINK = Color.parseColor("#E83FD0");
    static final int TEXT = Color.parseColor("#F5F3FF");
    static final int MUTED = Color.parseColor("#A8A3C7");
    static final int WARN = Color.parseColor("#FFC861");

    static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.2f);
        return t;
    }

    static GradientDrawable rounded(int fill, int stroke, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) g.setStroke(dp(c, 1.5f), stroke);
        return g;
    }

    static Button button(Context c, String label, boolean primary) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(primary ? Color.WHITE : TEXT);
        b.setBackground(rounded(primary ? ACCENT : CARD, primary ? 0 : ACCENT, 14, c));
        b.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        b.setGravity(Gravity.CENTER);
        return b;
    }

    static LinearLayout.LayoutParams wide(Context c, float topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, topDp);
        return lp;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(rounded(CARD, 0, 18, c));
        int p = dp(c, 16);
        l.setPadding(p, p, p, p);
        return l;
    }
}
