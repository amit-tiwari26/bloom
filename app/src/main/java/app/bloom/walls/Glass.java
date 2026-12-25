package app.bloom.walls;

import android.animation.ValueAnimator;
import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import java.util.ArrayList;

/**
 * Liquid glass. Every pane bends a small, soft copy of the wallpaper on show, so the whole app takes its colours from it
 * and nothing has to be blurred live. Android 13 and later bend the light with a shader, older phones with layered rings.
 */
final class Glass {
    private static final String LENS =
            "uniform shader bg; uniform float2 size; uniform float2 org; uniform float k; uniform float rad; uniform float band;"
          + "uniform float bend; uniform float tint;"
          + "float sd(float2 p){ float2 q=abs(p-size*.5)-(size*.5-rad); return length(max(q,0.))+min(max(q.x,q.y),0.)-rad; }"
          + "half4 main(float2 p){"
          + " float d=sd(p); float cover=clamp(.5-d,0.,1.); if(cover<=0.) return half4(0.);"
          + " float2 g=float2(sd(p+float2(1.,0.))-sd(p-float2(1.,0.)), sd(p+float2(0.,1.))-sd(p-float2(0.,1.)));"
          + " float2 n=g/max(length(g),.001);"
          + " float t=clamp(1.+d/band,0.,1.); float w=t*t*t; float2 o=-n*w*bend;"
          + " float3 c=float3(bg.eval((p+o*1.12+org)*k).r, bg.eval((p+o+org)*k).g, bg.eval((p+o*.88+org)*k).b);"
          + " c=c+tint*(1.-c);"
          + " float l=dot(n,normalize(float2(-.55,-.83))); float rim=smoothstep(-2.6,-.4,d);"
          + " c+=rim*(.09+.50*pow(max(l,0.),2.)+.28*pow(max(-l,0.),3.)) + w*.08*max(l,0.) + .03*(1.-p.y/size.y);"
          + " return half4(half3(clamp(c,0.,1.)),1.)*half(cover); }";

    // ---------------------------------------------------------------- the soft picture everything looks through

    private static final int BW = 90;
    private static Bitmap now, from, to;
    private static BitmapShader shader;
    private static float scale = 1;
    private static ValueAnimator fade;
    private static final Bitmap[] buf = new Bitmap[3];
    private static int cur;
    private static final ArrayList<View> panes = new ArrayList<>();

    static void add(View v) { panes.add(v); }
    static void remove(View v) { panes.remove(v); }
    static void touch() { for (View v : panes) if (v.isShown()) v.invalidate(); }

    /** The strongest colour of a picture, for the parts of the app that light up. */
    static int accent(Bitmap b) {
        int[] c = Poster.colours(b);
        if (c.length == 0) return 0xFFFFFFFF;
        float[] h = new float[3];
        Color.colorToHSV(c[0], h);
        h[1] = Math.min(h[1] * .62f, .46f); h[2] = 1;
        return Color.HSVToColor(h);
    }

    private static Bitmap soften(Bitmap pic, int w, int h) {
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        int H = Math.max(2, Math.round(BW * h / (float) Math.max(1, w)));
        Bitmap b = pic;
        while (b.getWidth() > 44) { Bitmap n = Bitmap.createScaledBitmap(b, Math.max(22, b.getWidth() / 2), Math.max(44, b.getHeight() / 2), true); if (b != pic) b.recycle(); b = n; }
        Bitmap tiny = Bitmap.createBitmap(12, Math.max(12, Math.round(12f * H / BW)), Bitmap.Config.ARGB_8888);
        float k = Math.max(tiny.getWidth() / (float) b.getWidth(), tiny.getHeight() / (float) b.getHeight());
        Matrix m = new Matrix();
        m.setScale(k, k); m.postTranslate((tiny.getWidth() - b.getWidth() * k) / 2, (tiny.getHeight() - b.getHeight() * k) / 2);
        new Canvas(tiny).drawBitmap(b, m, p);
        if (b != pic) b.recycle();
        // Back up in small steps, so no squares show. Darker and richer than the picture: text on it stays white.
        ColorMatrix c = new ColorMatrix(), d = new ColorMatrix();
        c.setSaturation(1.35f); d.setScale(.50f, .50f, .52f, 1); c.postConcat(d);
        Bitmap out = tiny;
        for (int s = 23; ; s = Math.min(BW, s * 2 - 1)) {
            Bitmap n = Bitmap.createBitmap(s, s == BW ? H : Math.max(2, Math.round(s * H / (float) BW)), Bitmap.Config.ARGB_8888);
            if (s == BW) p.setColorFilter(new ColorMatrixColorFilter(c));
            new Canvas(n).drawBitmap(out, null, new Rect(0, 0, n.getWidth(), n.getHeight()), p);
            out.recycle(); out = n;
            if (s == BW) return out;
        }
    }

    /** Takes over the colours of a picture; melts from the last one. */
    static void look(Context c, Bitmap pic, boolean soft) {
        int th = Theme.id();
        if (pic == null && th == 0) return;
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        ((android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
        Bitmap next = th > 0 ? Theme.soft(th, BW, Math.max(2, Math.round(BW * m.heightPixels / (float) m.widthPixels))) : soften(pic, m.widthPixels, m.heightPixels);
        int tint = th > 0 ? Theme.ALL[th].accent : accent(pic), was = Ui.Skin.s.accent;
        scale = BW / (float) m.widthPixels;
        if (fade != null) fade.cancel();
        if (now == null || !soft || now.getHeight() != next.getHeight()) { to = next; Ui.Skin.s.accent = tint; show(next); return; }
        from = now.copy(Bitmap.Config.ARGB_8888, false); to = next;
        fade = ValueAnimator.ofFloat(0, 1).setDuration(620);
        Paint p = new Paint();
        fade.addUpdateListener(a -> {
            float k = (float) a.getAnimatedValue();
            Bitmap b = buf[cur = (cur + 1) % 3];
            if (b == null || b.getHeight() != to.getHeight()) b = buf[cur] = Bitmap.createBitmap(BW, to.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas v = new Canvas(b);
            p.setAlpha(255); v.drawBitmap(from, 0, 0, p);
            p.setAlpha(Math.round(255 * k)); v.drawBitmap(to, 0, 0, p);
            Ui.Skin.s.accent = Ui.Pen.mix(was, tint, k);
            show(b);
        });
        fade.start();
    }

    private static void show(Bitmap b) {
        now = b;
        shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        if (Build.VERSION.SDK_INT >= 33) shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        // Switches, sliders and tabs wear the same colour, so they are drawn again with the panes.
        for (int i = panes.size() - 1; i >= 0; i--) if (panes.get(i) instanceof Wall) redraw(panes.get(i).getRootView());
        touch();
    }

    private static void redraw(View v) {
        v.invalidate();
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) redraw(((android.view.ViewGroup) v).getChildAt(i));
    }

    /** The soft picture itself, for the theme picker. */
    static Bitmap picture() { return now; }

    /** A whole page of it, with the theme's props drifting behind the panes. */
    static final class Wall extends View {
        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Rect r = new Rect();
        private Theme.Props props;
        private final long t0 = android.os.SystemClock.uptimeMillis();
        Wall(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); add(this); }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); remove(this); }
        @Override protected void onDraw(Canvas c) {
            c.drawColor(0xFF08070B);
            if (now == null) return;
            r.set(0, 0, getWidth(), getHeight());
            c.drawBitmap(now, null, r, p);
            int th = Theme.id();
            if (th == 0) { c.drawColor(0x66060509); return; }
            c.drawColor(0x2E060509);
            if (props == null || props.k != th) props = new Theme.Props(th);
            boolean move = P.b(P.MOTION, true);
            props.draw(c, getWidth(), getHeight(), move ? (android.os.SystemClock.uptimeMillis() - t0) / 1000f + 20 : 20);
            if (move) postInvalidateDelayed(33);
        }
    }

    // ---------------------------------------------------------------- one pane

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF(), q = new RectF();
    private final int[] loc = new int[2];
    private final Matrix m = new Matrix();
    private Object lens;
    private Shader rim, sheen;
    private float rw, rh;

    /** Tint 0..1 is how milky the pane is. */
    void draw(Canvas c, View v, float w, float h, float rad, float tint) {
        rad = Math.min(rad, Math.min(w, h) / 2);
        r.set(0, 0, w, h);
        if (now == null) { p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(0x40FFFFFF); c.drawRoundRect(r, rad, rad, p); return; }
        v.getLocationInWindow(loc);
        float ox = loc[0], oy = loc[1];
        if (Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated()) { bend(c, w, h, ox, oy, rad, tint); return; }
        float z = 1 / scale;
        m.setScale(z, z); m.postTranslate(-ox, -oy);
        shader.setLocalMatrix(m);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF); p.setShader(shader);
        c.drawRoundRect(r, rad, rad, p);
        float band = Math.min(Ui.dp(13), Math.min(w, h) * .3f);
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 3; i++) {
            float in = band * (2 - i) / 3 + band / 6, zz = z * (1.18f + i * .2f);
            BitmapShader x = new BitmapShader(now, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR);
            Matrix mm = new Matrix();
            mm.setScale(zz, zz);
            mm.postTranslate(w / 2 - (ox + w / 2) * scale * zz, h / 2 - (oy + h / 2) * scale * zz);
            x.setLocalMatrix(mm);
            p.setShader(x);
            p.setStrokeWidth(band / 3 + 1);
            q.set(in, in, w - in, h - in);
            c.drawRoundRect(q, Math.max(1, rad - in), Math.max(1, rad - in), p);
        }
        p.setStyle(Paint.Style.FILL); p.setShader(null);
        p.setColor(Ui.Pen.alpha(0xFFFFFFFF, tint));
        c.drawRoundRect(r, rad, rad, p);
        if (rim == null || rw != w || rh != h) {
            rw = w; rh = h;
            sheen = new LinearGradient(0, 0, 0, h, new int[]{0x1CFFFFFF, 0x04FFFFFF, 0x00FFFFFF}, new float[]{0, .4f, 1}, Shader.TileMode.CLAMP);
            rim = new LinearGradient(0, 0, w * .7f, h, new int[]{0x99FFFFFF, 0x1AFFFFFF, 0x59FFFFFF}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP);
        }
        p.setColor(0xFFFFFFFF); p.setShader(sheen);
        c.drawRoundRect(r, rad, rad, p);
        float e = Math.max(1, Ui.dp(1.1f));
        p.setShader(rim); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(e);
        r.inset(e / 2, e / 2);
        c.drawRoundRect(r, rad - e / 2, rad - e / 2, p);
        p.setShader(null); p.setStyle(Paint.Style.FILL);
    }

    @TargetApi(33)
    private void bend(Canvas c, float w, float h, float ox, float oy, float rad, float tint) {
        RuntimeShader s = (RuntimeShader) lens;
        if (s == null) lens = s = new RuntimeShader(LENS);
        shader.setLocalMatrix(null);
        s.setFloatUniform("size", w, h); s.setFloatUniform("org", ox, oy); s.setFloatUniform("k", scale); s.setFloatUniform("rad", rad);
        s.setFloatUniform("band", Math.min(Ui.dp(24), Math.min(w, h) * .48f)); s.setFloatUniform("bend", Math.min(Ui.dp(70), Math.min(w, h) * .9f)); s.setFloatUniform("tint", tint);
        s.setInputShader("bg", shader);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF); p.setShader(s);
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }
}
