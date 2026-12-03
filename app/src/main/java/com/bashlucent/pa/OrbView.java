package com.bashlucent.pa;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.view.View;

/**
 * The P.A. orb: a ring of colours that keeps rolling while P.A. is on.
 * It rolls fast and swells with your voice while listening, and breathes slowly while P.A. speaks.
 */
final class OrbView extends View {
    static final int LISTENING = 0;
    static final int SPEAKING = 1;
    static final int WORKING = 2;

    private static final int[] COLORS = {
        Color.parseColor("#5B8CFF"), Color.parseColor("#A35BFF"), Color.parseColor("#FF5BA8"),
        Color.parseColor("#FFC861"), Color.parseColor("#3CE0B4"), Color.parseColor("#5B8CFF"),
    };

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix spin = new Matrix();
    private SweepGradient sweep;
    private float angle;
    private float level;
    private float targetLevel;
    private int mode = LISTENING;
    private long start = System.currentTimeMillis();

    OrbView(Context c) {
        super(c);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        glow.setStyle(Paint.Style.STROKE);
        glow.setAlpha(90);
    }

    void setMode(int m) {
        mode = m;
        if (m != LISTENING) targetLevel = 0;
    }

    /** Microphone loudness from the speech recogniser, roughly -2 to 10 dB. */
    void setLevel(float rmsDb) {
        if (mode != LISTENING) return;
        targetLevel = Math.max(0f, Math.min(1f, (rmsDb + 2f) / 12f));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float cx = w / 2f;
        float cy = h / 2f;
        sweep = new SweepGradient(cx, cy, COLORS, null);
        ring.setShader(sweep);
        glow.setShader(sweep);
        float r = Math.min(w, h) / 2f;
        core.setShader(new RadialGradient(cx, cy, r * 0.6f, Color.parseColor("#2B4FA8"), Color.parseColor("#0A1630"),
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (sweep == null) return;
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f;

        angle = (angle + (mode == LISTENING ? 7f : mode == WORKING ? 10f : 3.5f)) % 360f;
        level += (targetLevel - level) * 0.25f;
        float t = (System.currentTimeMillis() - start) / 1000f;
        float breathe = mode == SPEAKING ? 0.06f * (float) Math.sin(t * 5.5) : 0f;
        float scale = 0.72f + 0.16f * level + breathe;

        spin.setRotate(angle, cx, cy);
        sweep.setLocalMatrix(spin);

        float ringR = r * scale;
        glow.setStrokeWidth(r * 0.30f);
        c.drawCircle(cx, cy, ringR, glow);
        ring.setStrokeWidth(r * 0.16f);
        c.drawCircle(cx, cy, ringR, ring);
        c.drawCircle(cx, cy, ringR - r * 0.08f, core);

        postInvalidateOnAnimation();
    }
}
