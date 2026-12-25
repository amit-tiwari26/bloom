package app.bloom.walls;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.View;

/**
 * The opening: a point of light, a glass flower unfolding from it, the wallpaper alive inside its petals, and then the
 * flower opens so wide that you are through it. The flower is a real hole in the dark, so nothing is copied or loaded twice.
 */
@SuppressLint("ViewConstructor")
final class Opening extends View implements Choreographer.FrameCallback {
    private static final int N = 7;
    private static final String WORD = "Bloom";

    private final Runnable burst, end;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path petal = new Path(), hole = new Path(), one = new Path();
    private final Matrix m = new Matrix();
    private Shader body, back, light;
    private int tint;
    private long t0, last;
    /** Milliseconds shown so far; never jumps, so a slow start does not eat the first half. */
    private float t, open = -1, span = 760;
    private boolean ready, ended, tapped;
    float hold = 1500;

    Opening(Context c, Runnable burst, Runnable end) {
        super(c);
        this.burst = burst; this.end = end;
        petal.moveTo(0, -.05f);
        petal.cubicTo(.30f, -.18f, .31f, -.72f, 0, -1);
        petal.cubicTo(-.31f, -.72f, -.30f, -.18f, 0, -.05f);
        petal.close();
        line.setStyle(Paint.Style.STROKE); line.setStrokeJoin(Paint.Join.ROUND);
        glow.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        ink.setTypeface(Ui.Type.brand); ink.setTextSize(Ui.dp(44)); ink.setColor(0xFFFFFFFF);
        setContentDescription("Skip the opening");
    }

    /** The wallpaper is drawn and may be shown. */
    void ready() { ready = true; }
    void skip() { if (open < 0) { ready = true; tapped = true; span = 520; hold = 0; } }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); Choreographer.getInstance().postFrameCallback(this); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Choreographer.getInstance().removeFrameCallback(this); }

    @Override public void doFrame(long ns) {
        if (ended) return;
        if (last == 0) t0 = ns;
        t += last == 0 ? 0 : Math.min(34, (ns - last) / 1e6f);
        last = ns;
        if (open < 0 && (t >= hold && ready || (ns - t0) / 1e6f > 3400)) { open = t; if (!tapped) Ui.tap(this); burst.run(); }
        if (open >= 0 && t - open >= span) { ended = true; end.run(); return; }
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    private static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
    private static float smooth(float v) { v = clamp(v); return v * v * (3 - 2 * v); }
    private static float out(float v) { v = 1 - clamp(v); return 1 - v * v * v * v; }
    /** Settles with one soft overshoot. */
    private static float spring(float v) { return v <= 0 ? 0 : v >= 1 ? 1 : (float) (1 - Math.pow(2, -8.5 * v) * Math.cos(v * 7.6)); }
    private static float rnd(int i, int j) { double v = Math.sin(i * 91.7 + j * 47.3) * 43758.5453; return (float) (v - Math.floor(v)); }
    private static int turn(int c, float deg, float sat, float val) { float[] h = new float[3]; Color.colorToHSV(c, h); h[0] = (h[0] + deg + 360) % 360; h[1] = Math.max(h[1], .30f) * sat; h[2] = Math.max(h[2], val); if (h[1] > 1) h[1] = 1; return Color.HSVToColor(h); }

    private void colours() {
        int a = Ui.Skin.s.accent;
        if (a == tint && body != null) return;
        tint = a;
        int b = turn(a, 38, 1.15f, .95f), c = turn(a, -34, 1.25f, .9f);
        body = new LinearGradient(0, 0, 0, -1, new int[]{0xFFFFFFFF, turn(a, 0, 1.1f, .98f), b}, new float[]{0, .42f, 1}, Shader.TileMode.CLAMP);
        back = new LinearGradient(0, 0, 0, -1, new int[]{b, c, Ui.Pen.alpha(c, .55f)}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP);
        light = new RadialGradient(0, 0, 1, new int[]{0xFFFFFFFF, Ui.Pen.alpha(turn(a, 0, 1.1f, 1), .55f), Ui.Pen.alpha(c, .16f), 0}, new float[]{0, .10f, .42f, 1}, Shader.TileMode.CLAMP);
    }

    private void lamp(Canvas c, float x, float y, float r, float a) {
        if (a <= .004f || r <= 0) return;
        c.save(); c.translate(x, y); c.scale(r, r);
        glow.setShader(light); glow.setAlpha(Math.round(255 * clamp(a))); c.drawCircle(0, 0, 1, glow); c.restore();
    }

    @SuppressWarnings("deprecation")
    private void cut(Canvas c) { c.clipPath(hole, android.graphics.Region.Op.DIFFERENCE); }

    @Override protected void onDraw(Canvas c) {
        colours();
        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h * .43f, R = Math.min(w * .30f, h * .17f);
        float z = open < 0 ? 0 : clamp((t - open) / span), in = z * z * (2.2f - 1.2f * z);
        float away = 1 - smooth((z - .42f) / .58f);
        float bloom = clamp((t - 260) / 1000), breath = .018f * (float) Math.sin(t * .0036f);
        float size = R * (1 + breath) * (1 + in * 11), wide = 1 + in * 2.4f, spin = -64 * (1 - out((t - 200) / 1350)) + in * 26;

        // The dark, with the flower cut out of it. Petals turn from glass into windows as the wallpaper wakes behind them.
        float win = ready ? smooth((t - 780) / 620) : 0;
        if (z > 0) win = Math.max(win, smooth(z / .25f));
        hole.rewind();
        for (int i = 0; i < N; i++) {
            float s = spring(bloom * 1.42f - i * .055f);
            if (s <= 0) continue;
            m.setScale(size * s * wide * (.30f + .70f * s), size * s); m.postRotate(spin + i * 360f / N); m.postTranslate(cx, cy);
            petal.transform(m, one); hole.addPath(one);
        }
        if (in > 0) hole.addCircle(cx, cy, size * .55f * in, Path.Direction.CW);
        c.save();
        if (win > 0) { if (android.os.Build.VERSION.SDK_INT >= 26) c.clipOutPath(hole); else cut(c); }
        c.drawColor(Math.round(255 * away) << 24 | 0x050408);
        c.restore();
        if (win > 0 && win < 1) { p.setShader(null); p.setColor(Ui.Pen.alpha(0xFF050408, 1 - win)); c.drawPath(hole, p); }

        // Soft light behind it all, and motes drawn in to the centre, then thrown out.
        float seed = smooth(t / 420), flash = z > 0 ? (float) Math.exp(-z * 7) : 0;
        lamp(c, cx, cy, R * (.35f + 2.5f * seed + 2.2f * in), (.42f * seed * (1 - .35f * bloom) + .55f * flash) * away);
        for (int i = 0; i < 34; i++) {
            float at = rnd(i, 1) * 420, k = clamp((t - at) / 620), ang = rnd(i, 2) * 6.283f + t * .0002f, r, a;
            if (z <= 0) { r = R * (2.9f + rnd(i, 3)) * (1 - out(k)) + R * (.9f + rnd(i, 4) * .9f) * smooth((t - 700) / 900); a = k <= 0 ? 0 : (.25f + .6f * rnd(i, 5)) * (.65f + .35f * (float) Math.sin(t * .006f + i)); }
            else { r = R * (.9f + rnd(i, 4) * .9f) + w * (.35f + rnd(i, 3) * .8f) * out(z); a = (.9f * (1 - z)) * (.4f + .6f * rnd(i, 5)); }
            float x = cx + (float) Math.cos(ang) * r, y = cy + (float) Math.sin(ang) * r;
            lamp(c, x, y, Ui.dp(3 + 7 * rnd(i, 6)), a * seed);
        }

        // Petals: a second, wider row behind, then the seven of the icon. Glass: bright root, coloured tip, lit edge.
        float glass = (1 - .86f * win) * (1 - smooth(z / .5f)), edge = (1 - smooth((z - .15f) / .6f));
        for (int row = 0; row < 2; row++) for (int i = 0; i < N; i++) {
            float s = spring(bloom * 1.42f - i * .055f - (row == 0 ? .16f : 0));
            if (s <= 0) continue;
            float turn = (row == 0 ? 180f / N - spin * .5f : spin) + i * 360f / N, len = size * s * (row == 0 ? .80f : 1);
            c.save(); c.translate(cx, cy); c.rotate(turn); c.scale(len * wide * (.30f + .70f * s) * (row == 0 ? 1.12f : 1), len);
            if (row == 0) { p.setShader(back); p.setAlpha(Math.round(150 * glass * (1 - win))); if (win < 1) c.drawPath(petal, p); c.restore(); continue; }
            p.setShader(body); p.setAlpha(Math.round(225 * glass)); if (glass > .01f) c.drawPath(petal, p);
            c.restore();
            m.setScale(len * wide * (.30f + .70f * s), len); m.postRotate(turn); m.postTranslate(cx, cy);
            petal.transform(m, one);
            line.setStrokeWidth(Ui.dp(1.3f) + in * Ui.dp(5)); line.setColor(Ui.Pen.alpha(0xFFFFFFFF, .78f * edge)); c.drawPath(one, line);
        }
        lamp(c, cx, cy, R * (.16f + .22f * seed) * (1 + in * 5), seed * edge);
        // One ring of light runs outwards as it opens.
        if (z > 0) { line.setStrokeWidth(Ui.dp(2) + Ui.dp(26) * z); line.setColor(Ui.Pen.alpha(turn(tint, 0, 1, 1), .34f * (1 - z) * (1 - z))); c.drawCircle(cx, cy, R + h * .72f * out(z), line); }

        // The name, letter by letter.
        float gap = Ui.dp(3), full = -gap;
        for (int i = 0; i < WORD.length(); i++) full += ink.measureText(WORD, i, i + 1) + gap;
        float x = cx - full / 2, y = cy + R + Ui.dp(92);
        for (int i = 0; i < WORD.length(); i++) {
            float k = out((t - 720 - i * 65) / 620), a = k * (1 - smooth(z / .34f));
            ink.setAlpha(Math.round(255 * a));
            if (a > 0) { c.save(); c.translate(x, y + Ui.dp(26) * (1 - k) - Ui.dp(10) * z); c.drawText(WORD, i, i + 1, 0, 0, ink); c.restore(); }
            x += ink.measureText(WORD, i, i + 1) + gap;
        }
    }
}
