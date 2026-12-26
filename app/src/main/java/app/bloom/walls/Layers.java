package app.bloom.walls;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.Collections;

/**
 * Turns the user's own photo into the same four layers the built-in wallpapers have: a depth model on the phone measures
 * how far everything is, and the scene behind the subject is painted in from its surroundings.
 */
final class Layers {
    static final int W = 1200, H = 2400, MW = 800, MH = 1600, PW = 500, PH = 1000, DW = 300, DH = 600;

    private static OrtSession kept;

    private static synchronized OrtSession session(Context c, OrtEnvironment env) throws Exception {
        if (kept != null) return kept;
        ByteArrayOutputStream o = new ByteArrayOutputStream(28 << 20);
        try (InputStream s = c.getAssets().open("model/depth.onnx")) { byte[] b = new byte[1 << 16]; for (int n; (n = s.read(b)) > 0; ) o.write(b, 0, n); }
        OrtSession.SessionOptions so = new OrtSession.SessionOptions();
        // Hands working memory back after each picture instead of keeping the peak.
        so.setCPUArenaAllocator(false);
        so.setMemoryPatternOptimization(false);
        so.setIntraOpNumThreads(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 2)));
        return kept = env.createSession(o.toByteArray(), so);
    }

    /** Frees the model's memory once a round of photos is finished. */
    static synchronized void close() { try { if (kept != null) kept.close(); } catch (Throwable ignored) { } kept = null; }

    /** Distance of every point, 1 = near, DW x DH; or null when the model cannot run on this phone. */
    static float[] depth(Context c, Bitmap photo) {
        if (android.os.Build.VERSION.SDK_INT < 24) return null; // the model's engine needs Android 7
        int w = 266, h = 532;
        try {
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            OrtSession ses = session(c, env);
            Bitmap b = Bitmap.createScaledBitmap(photo, w, h, true);
            int[] px = new int[w * h];
            b.getPixels(px, 0, w, 0, 0, w, h);
            if (b != photo) b.recycle();
            float[] in = new float[3 * w * h];
            float[] mean = {.485f, .456f, .406f}, std = {.229f, .224f, .225f};
            for (int i = 0; i < px.length; i++) for (int k = 0; k < 3; k++) in[k * w * h + i] = ((px[i] >> (16 - 8 * k) & 255) / 255f - mean[k]) / std[k];
            float[] out;
            try (OnnxTensor t = OnnxTensor.createTensor(env, FloatBuffer.wrap(in), new long[]{1, 3, h, w});
                 OrtSession.Result r = ses.run(Collections.singletonMap(ses.getInputNames().iterator().next(), t))) {
                FloatBuffer f = ((OnnxTensor) r.get(0)).getFloatBuffer();
                out = new float[f.remaining()];
                f.get(out);
            }
            if (out.length != w * h) return null;
            float[] d = scale(out, w, h, 1, DW, DH), s = d.clone();
            java.util.Arrays.sort(s);
            float lo = s[s.length / 100], hi = s[s.length - 1 - s.length / 100];
            if (hi - lo < 1e-4) return null;
            for (int i = 0; i < d.length; i++) d[i] = clamp((d[i] - lo) / (hi - lo));
            return d;
        } catch (Throwable e) { android.util.Log.w("Bloom", "depth model unavailable", e); return null; }
    }

    /** A guess for phones the model cannot run on: the ground comes nearer towards the bottom. */
    static float[] flat() { float[] d = new float[DW * DH]; for (int y = 0; y < DH; y++) for (int x = 0; x < DW; x++) d[y * DW + x] = .1f + .6f * y / DH; return d; }

    /** Everything nearer than a line counts as the subject, with its edge drawn along the photo's own edges. */
    static float[] byDepth(Bitmap photo, float[] depth, float line) {
        float[] d = scale(depth, DW, DH, 1, MW, MH), m = new float[MW * MH], g = grey(photo);
        if (line < 0) line = split(depth);
        for (int i = 0; i < m.length; i++) m[i] = clamp((d[i] - line) / .06f + .5f);
        clean(m);
        int r = 11;
        float[] mg = box(g, MW, MH, r), mm = box(m, MW, MH, r), gm = new float[m.length], gg = new float[m.length];
        for (int i = 0; i < m.length; i++) { gm[i] = g[i] * m[i]; gg[i] = g[i] * g[i]; }
        gm = box(gm, MW, MH, r); gg = box(gg, MW, MH, r);
        float[] a = new float[m.length], b = new float[m.length];
        for (int i = 0; i < m.length; i++) { a[i] = (gm[i] - mg[i] * mm[i]) / (gg[i] - mg[i] * mg[i] + 1e-3f); b[i] = mm[i] - a[i] * mg[i]; }
        a = box(a, MW, MH, r); b = box(b, MW, MH, r);
        for (int i = 0; i < m.length; i++) m[i] = clamp(a[i] * g[i] + b[i]);
        return m;
    }

    /** The depth that best parts near from far in this picture. */
    private static float split(float[] d) {
        int[] n = new int[64];
        for (float v : d) n[Math.max(0, Math.min(63, (int) (v * 64)))]++;
        float all = d.length, sum = 0, best = -1, at = .5f, w = 0, s = 0;
        for (int i = 0; i < 64; i++) sum += i * n[i];
        for (int i = 0; i < 63; i++) {
            w += n[i]; s += i * n[i];
            if (w == 0 || w == all || i < 14 || i > 46) continue;
            float a = s / w - (sum - s) / (all - w), v = w * (all - w) * a * a;
            if (v > best) { best = v; at = (i + 1) / 64f; }
        }
        return at;
    }

    /** Drops loose specks and closes pinholes, so only whole things step in front of the clock. */
    private static void clean(float[] m) {
        for (int pass = 0; pass < 2; pass++) {
            boolean in = pass == 0;
            int[] id = new int[m.length], q = new int[m.length];
            java.util.ArrayList<Integer> size = new java.util.ArrayList<>();
            int most = 0;
            for (int i = 0; i < m.length; i++) {
                if (id[i] != 0 || m[i] > .5f != in) continue;
                int a = 0, b = 0, k = size.size() + 1;
                q[b++] = i; id[i] = k;
                while (a < b) {
                    int p = q[a++], x = p % MW;
                    for (int e = 0; e < 4; e++) {
                        int o = e == 0 ? p - 1 : e == 1 ? p + 1 : e == 2 ? p - MW : p + MW;
                        if (o < 0 || o >= m.length || e == 0 && x == 0 || e == 1 && x == MW - 1 || id[o] != 0 || m[o] > .5f != in) continue;
                        id[o] = k; q[b++] = o;
                    }
                }
                size.add(b); most = Math.max(most, b);
            }
            for (int i = 0; i < m.length; i++) if (id[i] != 0 && size.get(id[i] - 1) < (in ? most * .06f : m.length * .002f)) m[i] = in ? 0 : 1;
        }
    }

    private static float[] grey(Bitmap photo) {
        float[] c = rgb(Bitmap.createScaledBitmap(photo, MW, MH, true)), g = new float[MW * MH];
        for (int i = 0; i < g.length; i++) g[i] = (c[i * 3] * .299f + c[i * 3 + 1] * .587f + c[i * 3 + 2] * .114f) / 255f;
        return g;
    }

    /** Writes the four pictures. The mask is MW x MH, the depth DW x DH. */
    static boolean write(Context c, String id, Bitmap photo, float[] mask, float[] depth) {
        float[] m = new float[mask.length], hard = new float[mask.length];
        for (int i = 0; i < m.length; i++) { float v = clamp((mask[i] - .06f) / .88f); m[i] = v < .03f ? 0 : v; hard[i] = m[i] > .05f ? 1 : 0; }
        int R = 4;
        float[] need = box(box(grow(hard, MW, MH, R + 4), MW, MH, 1), MW, MH, 1);
        float[] full = rgb(Bitmap.createScaledBitmap(photo, MW, MH, true));

        // The scene with the subject painted out.
        float[] hole = scale(grow(hard, MW, MH, R + 3), MW, MH, 1, PW, PH), small = rgb(Bitmap.createScaledBitmap(photo, PW, PH, true)), know = new float[PW * PH];
        for (int i = 0; i < know.length; i++) know[i] = hole[i] < .02f ? 1 : 0;
        float[] plate = fill(small, know, PW, PH, 3);
        java.util.Random rn = new java.util.Random(2);
        int[] px = new int[PW * PH];
        for (int i = 0; i < px.length; i++) { float n = know[i] > 0 ? 0 : (float) rn.nextGaussian() * 2; px[i] = Color.rgb(b(plate[i * 3] + n), b(plate[i * 3 + 1] + n), b(plate[i * 3 + 2] + n)); }
        Bitmap bp = Bitmap.createBitmap(px, PW, PH, Bitmap.Config.ARGB_8888);

        // The subject's own colours carried a little past its edge, so no old background shows around it.
        float[] core = new float[m.length], band = box(box(grow(hard, MW, MH, R), MW, MH, 1), MW, MH, 1);
        for (int i = 0; i < core.length; i++) { core[i] = m[i] > .93f ? 1 : 0; band[i] *= 1 - clamp((m[i] - .8f) / .18f); }
        float[] ext = fill(full, core, MW, MH, 3);
        int w = photo.getWidth(), h = photo.getHeight();
        int[] row = new int[w * h];
        photo.getPixels(row, 0, w, 0, 0, w, h);
        float[] s = new float[3];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float fx = (x + .5f) * MW / w - .5f, fy = (y + .5f) * MH / h - .5f, k = at(band, MW, MH, 1, 0, fx, fy);
            if (k < .01f) continue;
            for (int q = 0; q < 3; q++) s[q] = at(ext, MW, MH, 3, q, fx, fy);
            int p = row[y * w + x];
            row[y * w + x] = Color.rgb(b(Color.red(p) * (1 - k) + s[0] * k), b(Color.green(p) * (1 - k) + s[1] * k), b(Color.blue(p) * (1 - k) + s[2] * k));
        }
        Bitmap pp = Bitmap.createBitmap(row, w, h, Bitmap.Config.ARGB_8888);

        // Two depth maps: the subject's carried outwards, the scene's carried in behind it.
        float[] M = scale(m, MW, MH, 1, DW, DH), inn = new float[M.length], hd = new float[M.length], ou = new float[M.length];
        int n = 0;
        for (int i = 0; i < M.length; i++) { inn[i] = M[i] > .9f ? 1 : 0; n += (int) inn[i]; hd[i] = M[i] > .02f ? 1 : 0; }
        if (n < 20) for (int i = 0; i < M.length; i++) inn[i] = M[i] > .4f ? 1 : 0;
        float[] gr = grow(hd, DW, DH, 4);
        for (int i = 0; i < M.length; i++) ou[i] = 1 - gr[i];
        float[] df = fill(depth, inn, DW, DH, 1), db = fill(depth, ou, DW, DH, 1);
        float lo = 1, hi = 0;
        for (int i = 0; i < df.length; i++) if (inn[i] > 0) { lo = Math.min(lo, df[i]); hi = Math.max(hi, df[i]); }
        for (int i = 0; i < df.length; i++) { df[i] = .58f + .42f * clamp((df[i] - lo) / Math.max(hi - lo, .12f)); db[i] = clamp(db[i]) * .52f; }
        df = box(box(df, DW, DH, 2), DW, DH, 2); db = box(box(db, DW, DH, 2), DW, DH, 2);

        File d = Pack.dir(c, id);
        d.mkdirs();
        return Catalog.write(pp, new File(d, "p.webp"), 95) & Catalog.write(bp, new File(d, "b.webp"), 82)
                & Catalog.write(pair(m, need, MW, MH), new File(d, "m.webp"), 90) & Catalog.write(pair(df, db, DW, DH), new File(d, "d.webp"), 95);
    }

    private static Bitmap pair(float[] a, float[] b, int w, int h) {
        int[] p = new int[w * 2 * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int u = b(a[y * w + x] * 255), v = b(b[y * w + x] * 255); p[y * w * 2 + x] = Color.rgb(u, u, u); p[y * w * 2 + w + x] = Color.rgb(v, v, v); }
        return Bitmap.createBitmap(p, w * 2, h, Bitmap.Config.ARGB_8888);
    }

    /** Fills the unknown area from its surroundings, coarse to fine. */
    static float[] fill(float[] v, float[] w, int W, int H, int ch) {
        float[] a = new float[v.length];
        for (int i = 0; i < w.length; i++) for (int k = 0; k < ch; k++) a[i * ch + k] = v[i * ch + k] * w[i];
        return level(a, w, W, H, ch);
    }

    private static float[] level(float[] a, float[] w, int W, int H, int ch) {
        float[] out = new float[a.length], up = null;
        int w2 = (W + 1) / 2, h2 = (H + 1) / 2;
        if (W > 1 || H > 1) {
            float[] a2 = new float[w2 * h2 * ch], b2 = new float[w2 * h2];
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { int i = y * W + x, j = (y / 2) * w2 + x / 2; b2[j] += w[i] * .25f; for (int k = 0; k < ch; k++) a2[j * ch + k] += a[i * ch + k] * .25f; }
            up = level(a2, b2, w2, h2, ch);
        }
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int i = y * W + x;
            float q = Math.min(1, w[i]);
            for (int k = 0; k < ch; k++) {
                float u = up == null || q >= 1 ? 0 : at(up, w2, h2, ch, k, (x + .5f) / 2 - .5f, (y + .5f) / 2 - .5f), own = w[i] > 1e-4f ? a[i * ch + k] / w[i] : 0;
                out[i * ch + k] = up == null ? own : own * q + u * (1 - q);
            }
        }
        return out;
    }

    static float at(float[] v, int w, int h, int ch, int k, float x, float y) {
        x = Math.max(0, Math.min(w - 1, x)); y = Math.max(0, Math.min(h - 1, y));
        int x0 = (int) x, y0 = (int) y, x1 = Math.min(w - 1, x0 + 1), y1 = Math.min(h - 1, y0 + 1);
        float fx = x - x0, fy = y - y0;
        return (v[(y0 * w + x0) * ch + k] * (1 - fx) + v[(y0 * w + x1) * ch + k] * fx) * (1 - fy) + (v[(y1 * w + x0) * ch + k] * (1 - fx) + v[(y1 * w + x1) * ch + k] * fx) * fy;
    }

    static float[] scale(float[] v, int w, int h, int ch, int W, int H) {
        float[] o = new float[W * H * ch];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) for (int k = 0; k < ch; k++) o[(y * W + x) * ch + k] = at(v, w, h, ch, k, (x + .5f) * w / W - .5f, (y + .5f) * h / H - .5f);
        return o;
    }

    private static float[] grow(float[] v, int w, int h, int r) { float[] b = box(v, w, h, r); for (int i = 0; i < b.length; i++) b[i] = b[i] > .0015f ? 1 : 0; return b; }

    static float[] box(float[] v, int w, int h, int r) {
        float[] t = new float[v.length], o = new float[v.length];
        float n = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            double s = 0;
            for (int x = -r; x <= r; x++) s += v[y * w + Math.max(0, Math.min(w - 1, x))];
            for (int x = 0; x < w; x++) { t[y * w + x] = (float) (s / n); s += v[y * w + Math.min(w - 1, x + r + 1)] - v[y * w + Math.max(0, x - r)]; }
        }
        for (int x = 0; x < w; x++) {
            double s = 0;
            for (int y = -r; y <= r; y++) s += t[Math.max(0, Math.min(h - 1, y)) * w + x];
            for (int y = 0; y < h; y++) { o[y * w + x] = (float) (s / n); s += t[Math.min(h - 1, y + r + 1) * w + x] - t[Math.max(0, y - r) * w + x]; }
        }
        return o;
    }

    private static float[] rgb(Bitmap b) {
        int n = b.getWidth() * b.getHeight();
        int[] p = new int[n];
        b.getPixels(p, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        float[] o = new float[n * 3];
        for (int i = 0; i < n; i++) { o[i * 3] = p[i] >> 16 & 255; o[i * 3 + 1] = p[i] >> 8 & 255; o[i * 3 + 2] = p[i] & 255; }
        return o;
    }

    static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
    private static int b(float v) { return v < 0 ? 0 : v > 255 ? 255 : Math.round(v); }
}
