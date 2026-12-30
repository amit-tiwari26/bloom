package app.bloom.walls;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;

/** Ready compositions: a huge clock that belongs to the picture, with the subject stepping out of it. */
final class Poster {
    static final String[] NAMES = {"Tall glass", "Side stack", "Rising fade", "Sideways", "Swing", "Colour pop", "Halo", "Neon wall"};

    /** Arranges the design; pal holds the strongest colours of the photo. Returns how much of the clock the subject covers, or -1 when it only fits in front. */
    static float apply(Context c, Look l, int kind, int[] pal) {
        int a = pal.length > 0 ? pal[0] : 0xFFFFFFFF, b = pal.length > 1 ? pal[1] : a;
        l.weight = 800; l.stretch = 1; l.spacing = 0; l.x = .5f; l.rot = 0; l.fade = 0; l.split = false; l.back = 0; l.alpha = 1; l.angle = 90;
        l.depth = 0; l.above = 1; l.below = 0; l.place = 0; l.line = 0; l.c1 = 0xFFFFFFFF; l.c2 = 0xFFFFFFFF; l.shadow = true; l.tone = 0; l.blur = 0;
        switch (kind) {
            case 0: l.font = "sixcaps"; l.layout = 2; l.size = .84f; l.material = 1; l.c2 = pale(a, .22f); l.above = 7; l.below = 8; l.place = 1; l.spacing = .05f; break;
            case 1: l.font = "sixcaps"; l.layout = 1; l.size = .38f; l.x = .23f; l.split = true; l.material = 0; l.c2 = pale(a, .18f); l.above = 7; l.below = 8; l.place = 2; l.fade = .30f; l.back = 1; break;
            case 2: l.font = "shoulders"; l.weight = 900; l.layout = 0; l.size = .9f; l.stretch = 1.35f; l.material = 0; l.fade = .95f; l.above = 8; l.below = 9; l.place = 3; l.line = 1; break;
            case 3: l.font = "anton"; l.layout = 2; l.size = 1.2f; l.stretch = .8f; l.rot = -90; l.x = .225f; l.split = true; l.material = 0; l.c1 = 0xFFF3F0EC; l.c2 = 0xFF0B0B0E; l.back = 2; l.b1 = deep(a, .88f); l.b2 = 0xFF0D1213; l.above = 10; l.place = 2; l.line = 2; break;
            case 4: l.font = "oxanium"; l.layout = 1; l.size = 1.05f; l.stretch = 1.1f; l.rot = -30; l.split = true; l.material = 0; l.c1 = deep(a, .80f); l.c2 = 0xFFFFFFFF; l.back = 3; l.b1 = deep(a, .92f); l.b2 = 0xFF071015; l.above = 0; break;
            case 5: l.font = "anton"; l.layout = 0; l.size = .9f; l.stretch = 1.5f; l.material = 0; l.c1 = pale(a, .55f); l.c2 = a; l.back = 1; break;
            case 6: l.font = "bebas"; l.layout = 2; l.size = .88f; l.stretch = 1.5f; l.material = 1; l.glass = .8f; l.c1 = 0xFFFFFFFF; l.c2 = pale(b, .3f); l.back = 5; l.b1 = a; l.b2 = 0xFF08060E; break;
            default: l.font = "righteous"; l.layout = 1; l.size = .80f; l.material = 3; l.c1 = a; l.c2 = b; l.split = true;
        }
        return fit(c, l);
    }

    private static final int MW = 135, MH = 270;
    private static String had = "";
    private static byte[] mask;

    /** The finished cutouts, small. With a photo for each scene they lie on top of each other, so one clock suits them all. */
    private static synchronized byte[] mask(Context c, String... packs) {
        java.util.LinkedHashSet<String> each = new java.util.LinkedHashSet<>(java.util.Arrays.asList(packs));
        each.remove("");
        String key = each.toString();
        if (key.equals(had)) return mask;
        byte[] m = new byte[MW * MH];
        for (String pack : each) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = 2; o.inScaled = false;
        try (java.io.InputStream s = Pack.open(c, pack, "m")) {
            Bitmap b = android.graphics.BitmapFactory.decodeStream(s, null, o);
            if (b != null) for (int y = 0; y < MH; y++) for (int x = 0; x < MW; x++) if (Color.green(b.getPixel(x * b.getWidth() / 2 / MW, y * b.getHeight() / MH)) > 110) m[y * MW + x] = 1;
        } catch (java.io.IOException | RuntimeException ignored) { }
        }
        had = key; mask = m;
        return m;
    }

    /**
     * Tries every height and a few sizes and keeps the best: as large as possible, the subject clearly stepping over the
     * digits, yet every digit still easy to read, nothing over the edge, and room for the small lines.
     */
    static float fit(Context c, Look l) {
        byte[] m = mask(c, l.pack);
        float room = l.rot != 0 ? .07f : l.place == 0 || l.place == 2 ? .115f : l.place == 1 ? .125f : .175f, size = l.size, x0 = l.x;
        float best = -9, bs = 0, by = 0, bx = x0, bc = 0;
        boolean side = l.layout == 1 && l.rot == 0 && Math.abs(x0 - .5f) > .1f;
        ClockArt.widest.set(true);
        try {
            for (float s = 1; s > .5f; s -= .08f) for (int flip = 0; flip < (side ? 2 : 1); flip++) {
                l.size = size * s; l.y = .5f; l.x = flip == 0 ? x0 : 1 - x0;
                ClockArt k = ClockArt.draw(c, l, 270, 600);
                // What the edge of the screen forced, not what was asked for.
                float px = k.cx, sin = (float) Math.sin(Math.toRadians(l.rot)), cos = (float) Math.cos(Math.toRadians(l.rot));
                int n = 0;
                float[] ux = new float[k.w * k.h / 4 + 1], uy = new float[ux.length];
                byte[] bin = new byte[ux.length];
                float[] ink = new float[4];
                for (int j = 0; j < k.h; j += 2) for (int i = 0; i < k.w; i += 2) {
                    int q = (j * k.w + i) * 4;
                    if ((k.px.get(q) & 255) + (k.px.get(q + 1) & 255) < 128 || n >= ux.length) continue;
                    float dx = k.left + i / 270f - px, dy = (k.top + j / 600f - k.cy) * 600 / 270f, u = (dx * cos + dy * sin) / k.lw, v = (dy * cos - dx * sin) / k.lh;
                    bin[n] = (byte) (k.tall ? (v > k.cut ? 2 : 0) + (u > 0 ? 1 : 0) : Math.max(0, Math.min(3, (int) ((u + 1) * 2))));
                    ux[n] = k.left + i / 270f; uy[n] = k.top + j / 600f - k.cy; ink[bin[n]]++; n++;
                }
                if (n == 0) continue;
                for (float y = room + k.hh; y + k.hh < .86f; y += .0125f) {
                    float[] cov = new float[4];
                    float all = 0;
                    for (int i = 0; i < n; i++) {
                        int a = (int) ((.5f + (ux[i] - .5f) * .9f / 1.03f) * MW), b = (int) ((.5f + (uy[i] + y - .5f) / 1.03f) * MH);
                        if (a >= 0 && a < MW && b >= 0 && b < MH && m[b * MW + a] != 0) { cov[bin[i]]++; all++; }
                    }
                    float worst = 0;
                    for (int i = 0; i < 4; i++) worst = Math.max(worst, cov[i] / Math.max(1, ink[i]));
                    all /= n;
                    if (worst > .31f) continue;
                    float score = s * 1.1f + Math.min(all, .17f) * 3.2f - Math.max(0, worst - .22f) * 2.4f - Math.max(0, y - .45f) * 5 - Math.max(0, y - .33f) * (l.rot != 0 || side ? .3f : .9f) - flip * .03f;
                    if (score > best) { best = score; bs = s; by = y; bx = l.x; bc = all; }
                }
            }
        } finally { ClockArt.widest.remove(); }
        if (best > -9) { l.size = size * bs; l.x = bx; l.y = by; if (bx != x0) l.place = 3; return bc; }
        // The subject fills the picture: a smaller clock low in front of it, never across the face.
        l.size = Math.min(size, .7f) * (l.layout == 1 ? .8f : 1); l.x = .5f; l.y = .80f; l.rot = 0; l.depth = 1; l.fade = 0; l.place = 0; l.above = 1; l.below = 0;
        if (l.stretch > 1) l.stretch = 1;
        return -1;
    }

    static int pale(int c, float s) { float[] h = new float[3]; Color.colorToHSV(c, h); h[1] = Math.min(h[1], s); h[2] = 1; return Color.HSVToColor(h); }
    static int deep(int c, float v) { float[] h = new float[3]; Color.colorToHSV(c, h); h[1] = h[1] < .12f ? h[1] : Math.max(.80f, h[1]); h[2] = v; return Color.HSVToColor(h); }

    /** The strongest different hues in the photo, brightened so they read as a clock. */
    static int[] colours(Bitmap b) {
        if (b == null) return new int[0];
        Bitmap t = Bitmap.createScaledBitmap(b, 40, 80, true);
        float[] score = new float[12], hsv = new float[3];
        float[][] sum = new float[12][3];
        for (int y = 0; y < 80; y++) for (int x = 0; x < 40; x++) {
            Color.colorToHSV(t.getPixel(x, y), hsv);
            float w = hsv[1] * hsv[1] * hsv[2];
            int i = (int) (hsv[0] / 30) % 12;
            score[i] += w; sum[i][0] += hsv[0] * w; sum[i][1] += hsv[1] * w; sum[i][2] += hsv[2] * w;
        }
        int[] out = new int[4];
        for (int n = 0; n < 4; n++) {
            int best = 0;
            for (int i = 1; i < 12; i++) if (score[i] > score[best]) best = i;
            float w = Math.max(.001f, score[best]);
            out[n] = Color.HSVToColor(new float[]{sum[best][0] / w, Math.min(.85f, sum[best][1] / w), Math.max(.92f, sum[best][2] / w)});
            score[best] = -1;
        }
        return out;
    }
}
