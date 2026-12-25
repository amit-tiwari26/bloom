package app.bloom.walls;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/** The app's own look (never the wallpaper's): a colour mood and a few slow props behind the glass. */
final class Theme {
    static final int WALL = 0, SAKURA = 1, OCEAN = 2, COSMOS = 3, DIWALI = 4, JUNGLE = 5, RETRO = 6, PEARL = 7;

    final String name;
    final int base, accent;
    final int[] pools;

    private Theme(String name, int base, int accent, int... pools) { this.name = name; this.base = base; this.accent = accent; this.pools = pools; }

    static final Theme[] ALL = {
            new Theme("Wallpaper", 0xFF08070B, 0xFFE6DEFF),
            new Theme("Sakura", 0xFF2E0F24, 0xFFFFB3CF, 0xFFB8336F, 0xFF6E2A6B, 0xFFD96C8F, 0xFF3B1640, 0xFF8E2C5C),
            new Theme("Ocean", 0xFF04202F, 0xFF8FEBFF, 0xFF0E7C9A, 0xFF0A4C86, 0xFF13A09A, 0xFF062F52, 0xFF0B6A8E),
            new Theme("Cosmos", 0xFF0B0A24, 0xFFC9B6FF, 0xFF4A2FB0, 0xFF1D2A80, 0xFF7A2F9E, 0xFF120F40, 0xFF2B3FA8),
            new Theme("Diwali", 0xFF260C10, 0xFFFFC46B, 0xFFC4541A, 0xFF8E1F3A, 0xFFDB8A24, 0xFF4A1140, 0xFF9C3A1C),
            new Theme("Jungle", 0xFF06221C, 0xFFC4F08A, 0xFF157A55, 0xFF0B4F4E, 0xFF5B8F2E, 0xFF07352F, 0xFF1C8F6B),
            new Theme("Retro", 0xFF170A33, 0xFFFF9BE8, 0xFF7A1FA8, 0xFF1F3FB8, 0xFFD0307F, 0xFF240F5C, 0xFF3A6BE0),
            new Theme("Pearl", 0xFF16181D, 0xFFE9EDF5, 0xFF4B5361, 0xFF343A46, 0xFF66707F, 0xFF20242C, 0xFF565F6E),
    };

    static int id() { return Math.max(0, Math.min(ALL.length - 1, P.i(P.THEME, 0))); }

    /** The soft colours, small enough to paint at once; glass bends this same picture. */
    static Bitmap soft(int k, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        ground(c, k, w, h);
        return b;
    }

    private static final float[][] AT = {{.12f, .08f, .95f}, {.95f, .30f, .85f}, {.25f, .56f, .85f}, {.90f, .76f, .80f}, {.10f, .97f, .75f}};

    private static void ground(Canvas c, int k, float w, float h) {
        Theme t = ALL[k];
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        c.drawColor(t.base);
        for (int i = 0; i < t.pools.length; i++) {
            float x = AT[i][0] * w, y = AT[i][1] * h, r = AT[i][2] * w;
            p.setShader(new RadialGradient(x, y, r, new int[]{Ui.Pen.alpha(t.pools[i], .88f), Ui.Pen.alpha(t.pools[i], .42f), Ui.Pen.alpha(t.pools[i], 0)}, new float[]{0, .48f, 1}, Shader.TileMode.CLAMP));
            c.drawRect(x - r, y - r, x + r, y + r, p);
        }
    }

    // ---------------------------------------------------------------- props

    /** Draws one theme's props. Heavy shapes are kept between frames; only positions change. */
    static final class Props {
        final int k;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path petal = new Path(), leaf = new Path(), q = new Path();
        private final RectF r = new RectF();
        private float w, h, u;
        private Shader a, b, d, e;

        Props(int k) {
            this.k = k;
            s.setStyle(Paint.Style.STROKE); s.setStrokeCap(Paint.Cap.ROUND); s.setStrokeJoin(Paint.Join.ROUND);
            // One unit long, stem at 0,0, tip up.
            petal.moveTo(0, 0); petal.cubicTo(-.62f, -.28f, -.52f, -.92f, -.13f, -1); petal.lineTo(0, -.86f); petal.lineTo(.13f, -1); petal.cubicTo(.52f, -.92f, .62f, -.28f, 0, 0); petal.close();
            leaf.moveTo(0, 0); leaf.cubicTo(-.34f, -.22f, -.34f, -.68f, 0, -1); leaf.cubicTo(.34f, -.68f, .34f, -.22f, 0, 0); leaf.close();
        }

        /** The same for a given number, spread evenly over 0..1. */
        private static float rnd(int i, int j) { double v = Math.sin(i * 127.1 + j * 311.7) * 43758.5453; return (float) (v - Math.floor(v)); }
        private static float wrap(float v) { return v - (float) Math.floor(v); }
        private static float sin(double v) { return (float) Math.sin(v); }

        void draw(Canvas c, float w, float h, float t) {
            if (this.w != w || this.h != h) { this.w = w; this.h = h; u = Math.min(w, h * .56f); a = b = d = e = null; }
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            switch (k) {
                case SAKURA: sakura(c, t); break;
                case OCEAN: ocean(c, t); break;
                case COSMOS: cosmos(c, t); break;
                case DIWALI: diwali(c, t); break;
                case JUNGLE: jungle(c, t); break;
                case RETRO: retro(c, t); break;
                case PEARL: pearl(c, t); break;
                default:
            }
        }

        private void shape(Canvas c, Path f, float x, float y, float size, float turn, float flat, int col) {
            c.save(); c.translate(x, y); c.rotate(turn); c.scale(size * flat, size);
            p.setColor(col); c.drawPath(f, p); c.restore();
        }

        private void glow(Canvas c, float x, float y, float rad, Shader g, float al) {
            c.save(); c.translate(x, y); c.scale(rad, rad); p.setShader(g); p.setAlpha(Math.round(255 * al)); c.drawCircle(0, 0, 1, p); p.setShader(null); p.setAlpha(255); c.restore();
        }
        private static Shader light(int col) { return new RadialGradient(0, 0, 1, new int[]{col, Ui.Pen.alpha(col, .35f * (col >>> 24) / 255f), Ui.Pen.alpha(col, 0)}, new float[]{0, .35f, 1}, Shader.TileMode.CLAMP); }

        private void flower(Canvas c, float x, float y, float size, float turn) {
            for (int i = 0; i < 5; i++) shape(c, petal, x, y, size, turn + i * 72, .92f, i % 2 == 0 ? 0xFFFFD3E2 : 0xFFFFC0D6);
            p.setColor(0xFFE0608F); c.drawCircle(x, y, size * .17f, p);
            s.setColor(0xFFF08FB2); s.setStrokeWidth(size * .035f);
            for (int i = 0; i < 5; i++) { double g = Math.toRadians(turn + 36 + i * 72); float dx = (float) Math.cos(g) * size * .36f, dy = (float) Math.sin(g) * size * .36f; c.drawLine(x, y, x + dx, y + dy, s); p.setColor(0xFFFFE9A8); c.drawCircle(x + dx, y + dy, size * .05f, p); }
        }

        private void sakura(Canvas c, float t) {
            float sway = sin(t * .5) * 1.6f;
            c.save(); c.rotate(sway, w, 0);
            s.setColor(0xFF3A1822);
            q.rewind(); q.moveTo(w + u * .04f, u * .10f); q.cubicTo(w - u * .16f, u * .13f, w - u * .26f, u * .26f, w - u * .50f, u * .25f); s.setStrokeWidth(u * .022f); c.drawPath(q, s);
            q.rewind(); q.moveTo(w - u * .19f, u * .19f); q.cubicTo(w - u * .20f, u * .28f, w - u * .13f, u * .36f, w - u * .15f, u * .45f); s.setStrokeWidth(u * .012f); c.drawPath(q, s);
            float[][] f = {{.50f, .245f, .052f}, {.38f, .235f, .066f}, {.27f, .205f, .078f}, {.13f, .135f, .070f}, {.05f, .17f, .060f}, {.17f, .30f, .060f}, {.14f, .40f, .050f}, {.42f, .285f, .040f}};
            for (int i = 0; i < f.length; i++) flower(c, w - u * f[i][0], u * f[i][1], u * f[i][2], i * 31);
            c.restore();
            for (int i = 0; i < 15; i++) {
                float z = .5f + rnd(i, 1) * .7f, y = wrap(rnd(i, 2) + t * .028f * z), x = wrap(rnd(i, 3) - t * .012f * z + sin(t * .7 + i) * .022f);
                shape(c, petal, x * w * 1.1f - w * .05f, y * h * 1.1f - h * .05f, u * .040f * z, t * 34 * z + i * 40, .35f + .6f * Math.abs(sin(t * 1.1 * z + i)), Ui.Pen.alpha(0xFFFFC6DA, .42f + .4f * (z - .5f)));
            }
        }

        private void bubble(Canvas c, float x, float y, float rad) {
            if (d == null) { d = new RadialGradient(0, 0, 1, new int[]{0x08FFFFFF, 0x14FFFFFF, 0x7AD8FAFF}, new float[]{0, .72f, 1}, Shader.TileMode.CLAMP); e = new RadialGradient(0, 0, 1, 0xE6FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP); }
            glow(c, x, y, rad, d, 1); glow(c, x - rad * .38f, y - rad * .42f, rad * .30f, e, .95f); glow(c, x + rad * .36f, y + rad * .44f, rad * .34f, e, .35f);
        }

        private void ocean(Canvas c, float t) {
            if (a == null) a = new LinearGradient(0, 0, 0, h * .62f, 0x3BBFF6FF, 0x00BFF6FF, Shader.TileMode.CLAMP);
            p.setShader(a);
            for (int i = 0; i < 4; i++) {
                float x = w * (.30f + i * .24f + .03f * sin(t * .22 + i * 1.7)), n = u * (.05f + .03f * i % .07f);
                q.rewind(); q.moveTo(x, -4); q.lineTo(x + n, -4); q.lineTo(x - u * .22f + n * 3, h * .62f); q.lineTo(x - u * .34f, h * .62f); q.close(); c.drawPath(q, p);
            }
            p.setShader(null);
            // A little shoal passing by.
            for (int i = 0; i < 6; i++) {
                float x = wrap(.35f + t * .016f + i * .055f + rnd(i, 4) * .03f) * 1.5f - .25f, y = .105f + rnd(i, 5) * .085f + .004f * sin(t * 1.3 + i), z = u * (.026f + rnd(i, 6) * .014f);
                c.save(); c.translate(x * w, y * h); c.scale(z, z); p.setColor(0x8CC8F6FF);
                q.rewind(); q.moveTo(1, 0); q.quadTo(.2f, -.62f, -.7f, -.04f); q.lineTo(-1.25f, -.40f + .12f * sin(t * 7 + i)); q.lineTo(-1.25f, .40f + .12f * sin(t * 7 + i)); q.lineTo(-.7f, .04f); q.quadTo(.2f, .62f, 1, 0); q.close(); c.drawPath(q, p); c.restore();
            }
            for (int i = 0; i < 7; i++) {
                float x = w * (i < 4 ? .02f + i * .055f : .82f + (i - 4) * .07f), H = h * (.10f + rnd(i, 7) * .10f), l = u * .05f * sin(t * .8 + i);
                s.setColor(i % 2 == 0 ? 0x8C0B5C62 : 0x8C127C74); s.setStrokeWidth(u * .022f);
                q.rewind(); q.moveTo(x, h + 4); q.cubicTo(x - l, h - H * .4f, x + l * 1.4f, h - H * .7f, x + l, h - H); c.drawPath(q, s);
            }
            for (int i = 0; i < 13; i++) {
                float z = .35f + rnd(i, 1) * rnd(i, 8) * 1.7f, y = 1.06f - wrap(rnd(i, 2) + t * .022f * (1.5f - z * .5f)) * 1.12f;
                bubble(c, w * (rnd(i, 3) + .02f * sin(t * 1.2 + i * 2)), h * y, u * .042f * z);
            }
            bubble(c, w * .84f, h * .15f + u * .012f * sin(t * .9), u * .105f);
        }

        private void cosmos(Canvas c, float t) {
            for (int i = 0; i < 70; i++) {
                float z = rnd(i, 1), al = .25f + .65f * (.5f + .5f * sin(t * (.6 + z * 1.6) + i * 2.4));
                p.setColor(Ui.Pen.alpha(i % 9 == 0 ? 0xFFFFE0B8 : 0xFFFFFFFF, al)); c.drawCircle(rnd(i, 2) * w, rnd(i, 3) * h, u * (.0016f + .0034f * z * z), p);
            }
            float R = u * .135f, x = w * .82f, y = h * .115f + u * .010f * sin(t * .5);
            if (a == null) { a = new RadialGradient(-.38f, -.42f, 1.75f, new int[]{0xFFFFE3C2, 0xFFE79BC6, 0xFF6A3FC0, 0xFF1A1250}, new float[]{0, .28f, .66f, 1}, Shader.TileMode.CLAMP); b = light(0x66B08CFF); d = new RadialGradient(-.35f, -.4f, 1.7f, new int[]{0xFFEAF0FF, 0xFF8E9BC8, 0xFF20264F}, new float[]{0, .45f, 1}, Shader.TileMode.CLAMP); }
            glow(c, x, y, R * 2.3f, b, 1);
            c.save(); c.translate(x, y); c.rotate(-20);
            r.set(-R * 1.95f, -R * .50f, R * 1.95f, R * .50f);
            ring(c, R, 180);
            glow(c, 0, 0, R, a, 1);
            ring(c, R, 0);
            c.restore();
            double g = t * .10; glow(c, w * .52f + u * .10f * (float) Math.cos(g), h * .075f + u * .03f * sin(g), u * .026f, d, 1);
            float n = t % 9f;
            if (n < .9f) { float v = n / .9f, X = w * (.15f + .5f * v), Y = h * (.03f + .10f * v); s.setColor(Ui.Pen.alpha(0xFFFFFFFF, .8f * (1 - v))); s.setStrokeWidth(u * .005f); c.drawLine(X, Y, X - u * .13f, Y - u * .055f, s); }
        }
        private void ring(Canvas c, float R, float from) {
            s.setStrokeCap(Paint.Cap.BUTT);
            s.setColor(0xD9F2D3E8); s.setStrokeWidth(R * .13f); c.drawArc(r, from, 180, false, s);
            r.inset(R * .22f, R * .06f); s.setColor(0x8CC9A6FF); s.setStrokeWidth(R * .10f); c.drawArc(r, from, 180, false, s); r.inset(-R * .22f, -R * .06f);
            s.setStrokeCap(Paint.Cap.ROUND);
        }

        private void lantern(Canvas c, float x, float len, float z, float t, int i) {
            float turn = 3.2f * sin(t * .8 + i * 1.9);
            c.save(); c.rotate(turn, x, 0);
            s.setColor(0x80FFD9A0); s.setStrokeWidth(u * .004f); c.drawLine(x, -4, x, len, s);
            float fl = .82f + .10f * sin(t * 5.3 + i * 3) + .08f * sin(t * 8.1 + i);
            glow(c, x, len + z * .9f, z * 3.0f, b, fl);
            c.translate(x, len); c.scale(z, z);
            q.rewind(); q.moveTo(-.34f, .12f); q.cubicTo(-1.0f, .55f, -.95f, 1.30f, -.34f, 1.72f); q.lineTo(.34f, 1.72f); q.cubicTo(.95f, 1.30f, 1.0f, .55f, .34f, .12f); q.close();
            p.setShader(a); c.drawPath(q, p); p.setShader(null);
            s.setColor(0x66B2370E); s.setStrokeWidth(.045f);
            for (float m : new float[]{-.52f, 0, .52f}) { q.rewind(); q.moveTo(m * .55f, .12f); q.cubicTo(m * 1.35f, .6f, m * 1.35f, 1.25f, m * .55f, 1.72f); c.drawPath(q, s); }
            p.setColor(0xFFE9A23A); c.drawRoundRect(-.40f, 0, .40f, .15f, .06f, .06f, p); c.drawRoundRect(-.40f, 1.69f, .40f, 1.84f, .06f, .06f, p);
            s.setColor(0xFFE9A23A); s.setStrokeWidth(.05f); for (int j = -1; j <= 1; j++) c.drawLine(j * .2f, 1.84f, j * .24f, 2.35f, s);
            c.restore();
        }

        private void diwali(Canvas c, float t) {
            if (a == null) { a = new RadialGradient(0, .95f, 1.05f, new int[]{0xFFFFF6D0, 0xFFFFC04D, 0xFFE4571F, 0xFFA32222}, new float[]{0, .32f, .78f, 1}, Shader.TileMode.CLAMP); b = light(0x8CFFA63D); d = light(0xCCFFD27A); }
            lantern(c, w * .56f, h * .022f, u * .036f, t, 1); lantern(c, w * .74f, h * .050f, u * .052f, t, 2); lantern(c, w * .91f, h * .028f, u * .066f, t, 3);
            for (int i = 0; i < 20; i++) {
                float z = .4f + rnd(i, 1), y = 1.04f - wrap(rnd(i, 2) + t * .020f * z) * 1.08f;
                glow(c, w * (rnd(i, 3) + .03f * sin(t * .6 + i)), h * y, u * .020f * z, d, .35f + .5f * Math.abs(sin(t * .9 + i * 1.3)));
            }
            for (int i = 0; i < 5; i++) {
                float x = w * (.10f + i * .20f), y = h * .972f, z = u * .055f, fl = 1 + .10f * sin(t * 7 + i * 2) + .06f * sin(t * 11 + i);
                glow(c, x, y - z * .75f, z * 2.1f, b, .9f);
                shape(c, leaf, x, y - z * .12f, z * 1.15f * fl, 3 * sin(t * 3 + i), 1, 0xFFFFC24A); shape(c, leaf, x, y - z * .14f, z * .62f * fl, 2 * sin(t * 3 + i), 1, 0xFFFFF7D8);
                q.rewind(); q.moveTo(x - z, y - z * .16f); q.quadTo(x, y + z * .02f, x + z, y - z * .16f); q.cubicTo(x + z * .72f, y + z * .66f, x - z * .72f, y + z * .66f, x - z, y - z * .16f); q.close(); p.setColor(0xFFA8431F); c.drawPath(q, p);
                s.setColor(0xFFE9A23A); s.setStrokeWidth(z * .07f); q.rewind(); q.moveTo(x - z * .82f, y + z * .08f); q.quadTo(x, y + z * .30f, x + z * .82f, y + z * .08f); c.drawPath(q, s);
            }
        }

        /** A palm-like frond: pairs of leaves along a bent stem. */
        private void frond(Canvas c, float x, float y, float len, float turn, int dark, int lit) {
            c.save(); c.translate(x, y); c.rotate(turn);
            s.setColor(dark); s.setStrokeWidth(len * .018f); q.rewind(); q.moveTo(0, 0); q.quadTo(len * .06f, -len * .5f, 0, -len); c.drawPath(q, s);
            for (int i = 1; i <= 9; i++) {
                float f = i / 9.5f, sx = len * .12f * f * (1 - f), z = len * (.42f - .24f * Math.abs(f - .35f) - .10f * f), g = 74 - 40 * f;
                shape(c, leaf, sx, -len * f, z, -g, .62f, dark); shape(c, leaf, sx, -len * f, z, g, .62f, lit);
            }
            shape(c, leaf, 0, -len * .98f, len * .20f, 0, .7f, lit);
            c.restore();
        }

        private void jungle(Canvas c, float t) {
            float m = sin(t * .55) * 2.2f, n = sin(t * .43 + 1) * 2.4f;
            frond(c, w * 1.04f, -u * .03f, u * .52f, -122 + m, 0xFF0C4A38, 0xFF12654A);
            frond(c, w * 1.05f, u * .02f, u * .46f, -92 - n, 0xFF17784F, 0xFF239A63);
            frond(c, w * 1.02f, -u * .06f, u * .40f, -152 + n, 0xFF2B8F4E, 0xFF55B85F);
            frond(c, -w * .04f, h * 1.01f, u * .50f, 38 + n, 0xFF0C4A38, 0xFF12654A);
            frond(c, -w * .05f, h * 1.0f, u * .40f, 66 - m, 0xFF17784F, 0xFF2BA068);
            frond(c, w * 1.04f, h * 1.02f, u * .46f, -44 + m, 0xFF0F5A40, 0xFF1D8457);
            if (a == null) a = light(0xE6E9FF9A);
            for (int i = 0; i < 16; i++) glow(c, w * (rnd(i, 2) + .05f * sin(t * .31 + i * 2)), h * (rnd(i, 3) + .02f * sin(t * .47 + i)), u * (.012f + .016f * rnd(i, 1)), a, Math.max(0, sin(t * (.7 + rnd(i, 4) * .8) + i * 1.7)));
        }

        private void retro(Canvas c, float t) {
            float R = u * .20f, x = w * .80f, y = h * .125f;
            if (a == null) { a = new LinearGradient(0, y - R, 0, y + R, new int[]{0xFFFFE36E, 0xFFFF7A5C, 0xFFFF2E9A}, null, Shader.TileMode.CLAMP); b = light(0x80FF4FB8); d = new LinearGradient(0, h * .80f, 0, h, 0x00FF6BE0, 0xCCFF6BE0, Shader.TileMode.CLAMP); }
            for (int i = 0; i < 34; i++) { p.setColor(Ui.Pen.alpha(0xFFFFFFFF, .2f + .5f * Math.abs(sin(t * .8 + i * 1.9)))); c.drawCircle(rnd(i, 2) * w, rnd(i, 3) * h * .7f, u * (.0016f + .002f * rnd(i, 1)), p); }
            glow(c, x, y, R * 1.9f, b, .85f + .1f * sin(t * .9));
            p.setShader(a);
            c.save(); q.rewind(); q.addCircle(x, y, R, Path.Direction.CW); c.clipPath(q);
            c.drawRect(x - R, y - R, x + R, y + R * .02f, p);
            for (int i = 0; i < 6; i++) { float top = y + R * (.02f + i * .165f), gap = R * (.03f + i * .016f); c.drawRect(x - R, top + gap, x + R, top + R * .165f, p); }
            c.restore(); p.setShader(null);
            float H = h * .80f, D = h - H; s.setShader(d); s.setColor(0xFFFFFFFF); s.setStrokeWidth(Math.max(1, u * .0032f));
            for (int i = -9; i <= 9; i++) c.drawLine(w * .5f + i * w * .055f, H, w * .5f + i * w * .24f, h, s);
            for (int i = 0; i < 9; i++) { float f = (i + wrap(t * .28f)) / 9f; float Y = H + D * f * f; c.drawLine(0, Y, w, Y, s); }
            s.setShader(null);
        }

        private void pearl(Canvas c, float t) {
            if (a == null) { a = new RadialGradient(-.36f, -.44f, 1.65f, new int[]{0xFFFFFFFF, 0xFFD5DAE6, 0xFF8C94A6, 0xFF3A404D}, new float[]{0, .30f, .68f, 1}, Shader.TileMode.CLAMP); b = new RadialGradient(0, 0, 1, 0x66000000, 0, Shader.TileMode.CLAMP); d = null; }
            s.setColor(0x38FFFFFF); s.setStrokeWidth(u * .003f);
            for (int i = 0; i < 4; i++) c.drawCircle(w * .86f, h * .11f, u * (.24f + i * .085f + .006f * sin(t * .6 + i)), s);
            float[][] o = {{.84f, .105f, .110f}, {.62f, .070f, .036f}, {.69f, .165f, .022f}, {.05f, .50f, .046f}, {.96f, .60f, .060f}, {.12f, .965f, .080f}, {.90f, .955f, .040f}};
            for (int i = 0; i < o.length; i++) { float x = w * o[i][0], y = h * o[i][1] + u * .016f * sin(t * .55 + i * 1.7), z = u * o[i][2]; glow(c, x + z * .2f, y + z * .45f, z * 1.35f, b, 1); glow(c, x, y, z, a, 1); }
        }
    }

    /** A small picture of the theme for the picker. */
    @android.annotation.SuppressLint("ViewConstructor")
    static final class Chip extends android.view.View {
        private final int k;
        private final boolean on;
        private Bitmap pic;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Chip(android.content.Context c, int k, boolean on, Bitmap wall) { super(c); this.k = k; this.on = on; if (k == WALL) pic = wall; Ui.round(this, 22); }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (k != WALL && pic == null) { pic = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas v = new Canvas(pic); ground(v, k, w, h); v.save(); v.translate(-w * .5f, 0); v.scale(1.5f, 1.5f); new Props(k).draw(v, w, h * 1.6f, 3.3f); v.restore(); }
            if (pic != null) { float z = Math.max(w / (float) pic.getWidth(), h / (float) pic.getHeight()); c.save(); c.translate((w - pic.getWidth() * z) / 2, (h - pic.getHeight() * z) / 2); c.scale(z, z); c.drawBitmap(pic, 0, 0, p); c.restore(); }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Ui.dp(on ? 5 : 2)); p.setColor(on ? 0xFFFFFFFF : 0x40FFFFFF);
            c.drawRoundRect(0, 0, w, h, Ui.dp(22), Ui.dp(22), p);
        }
    }
}
