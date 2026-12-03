package com.bashlucent.mira;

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
 * The Mira orb: the orbit from the Mira logo (cyan to violet to pink) with its star,
 * turning round and round while Mira is on.
 * It rolls fast and swells with your voice while listening, and breathes slowly while Mira speaks.
 */
final class OrbView extends View {
    static final int LISTENING = 0;
    static final int SPEAKING = 1;
    static final int WORKING = 2;

    private static final int[] COLORS = {
        Color.parseColor("#22D3EE"), Color.parseColor("#3B5BFF"), Color.parseColor("#6D3BFF"),
        Color.parseColor("#E83FD0"), Color.parseColor("#22D3EE"),
    };

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix spin = new Matrix();
    private final Paint star = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path starPath = new android.graphics.Path();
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
        star.setColor(Color.parseColor("#F3E8FF"));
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
        core.setShader(new RadialGradient(cx, cy, r * 0.6f, Color.parseColor("#22124A"), Color.parseColor("#000000"),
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

        // The star rides round the orbit, like the star on the Mira logo.
        double a = Math.toRadians(angle * 1.5 - 45);
        float sx = cx + (float) Math.cos(a) * ringR;
        float sy = cy + (float) Math.sin(a) * ringR;
        float k = r * (0.20f + 0.05f * level);
        starPath.reset();
        starPath.moveTo(sx, sy - k);
        starPath.quadTo(sx + k * 0.12f, sy - k * 0.12f, sx + k, sy);
        starPath.quadTo(sx + k * 0.12f, sy + k * 0.12f, sx, sy + k);
        starPath.quadTo(sx - k * 0.12f, sy + k * 0.12f, sx - k, sy);
        starPath.quadTo(sx - k * 0.12f, sy - k * 0.12f, sx, sy - k);
        starPath.close();
        c.drawPath(starPath, star);

        postInvalidateOnAnimation();
    }
}
