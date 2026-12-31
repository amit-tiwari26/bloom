package app.bloom.walls;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;

/** Cuts a phone-shaped picture out of any photo, with room for the clock above the subject's head. */
final class Framing {
    private static final int A = 360, B = 240;
    private static java.lang.ref.WeakReference<Bitmap> of;
    private static int ofRows;
    private static Bitmap veil;

    /** The soft colours above a photo. Kept while the same photo is dragged about, so the finger never waits for them. */
    private static synchronized Bitmap veil(Bitmap src, int rows) {
        if (veil != null && of != null && of.get() == src && ofRows == rows) return veil;
        Bitmap e = Bitmap.createScaledBitmap(Bitmap.createBitmap(src, 0, 0, src.getWidth(), rows), 60, 12, true);
        // Blended by hand: the graphics chip would draw so wide a blend in visible steps.
        // Whole colours are compared, never single channels, so the sky keeps its own hue; a streak or a head at the top does not count.
        final int Z = 4;
        float[][] in = new float[Z][3];
        int[] part = new int[15 * 12];
        long[] one = new long[part.length];
        for (int t = 0; t < Z; t++) {
            e.getPixels(part, 0, 15, t * 15, 0, 15, 12);
            for (int i = 0; i < part.length; i++) { int v = part[i], u = (v >> 16 & 255) * 3 + (v >> 8 & 255) * 6 + (v & 255); one[i] = (long) u << 24 | v & 0xFFFFFF; }
            java.util.Arrays.sort(one);
            int lo = one.length * 3 / 10, hi = one.length * 55 / 100;
            for (int i = lo; i < hi; i++) for (int q = 0; q < 3; q++) in[t][q] += (float) (one[i] >> 16 - 8 * q & 255) / (hi - lo);
        }
        int[] wide = new int[A * B];
        java.util.Random rn = new java.util.Random(4);
        for (int i = 0; i < A; i++) {
            float x = Math.max(0, Math.min(Z - 1.0001f, (i + .5f) / A * Z - .5f)), t = x - (int) x;
            t = t * t * (3 - 2 * t);
            for (int j = 0; j < B; j++) {
                float up = .84f + .16f * Math.min(1, j / (B * .8f));
                int v = 0;
                for (int q = 0; q < 3; q++) v |= Math.min(255, (int) ((in[(int) x][q] * (1 - t) + in[(int) x + 1][q] * t) * up + rn.nextFloat())) << 16 - 8 * q;
                wide[j * A + i] = 0xFF000000 | v;
            }
        }
        of = new java.lang.ref.WeakReference<>(src); ofRows = rows;
        return veil = Bitmap.createBitmap(wide, A, B, Bitmap.Config.ARGB_8888);
    }

    /** Draws the photo at X, Y with scale S. Room above it is filled with its own top edge, softly continued. */
    static void paint(Canvas c, Bitmap src, float X, float Y, float S, float w, float h) {
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        float W = src.getWidth() * S;
        Matrix m = new Matrix();
        m.setScale(S, S); m.postTranslate(X, Y);
        c.drawBitmap(src, m, p);
        if (Y <= 0) return;
        // One soft veil of the photo's own top colours, laid over the empty room and melting into the picture below.
        float r = Math.min(h * .13f, src.getHeight() * S * .22f);
        int l = c.saveLayer(0, 0, w, Y + r, null);
        Bitmap e = veil(src, Math.max(1, Math.min(src.getHeight(), (int) (r / S))));
        p.setShader(new android.graphics.BitmapShader(e, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        Matrix k = new Matrix(); k.setScale(W / A, (Y + r) / B); k.postTranslate(X, 0);
        p.getShader().setLocalMatrix(k);
        c.drawRect(0, 0, w, Y + r, p);
        Paint q = new Paint();
        q.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        q.setShader(new LinearGradient(0, Y, 0, Y + r, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, Y + r, q);
        c.restoreToCount(l);
    }

    /** The subject's width decides the zoom and its head sits just under the clock. The mask covers the whole photo, 720 wide. */
    static Bitmap auto(Bitmap src, float[] mask) {
        float W = src.getWidth(), H = src.getHeight(), x0 = .3f, x1 = .7f, y0 = .3f, hx = .5f, a0 = .4f, a1 = .6f, below = 1;
        if (mask != null) {
            int w = 720, h = mask.length / 720;
            float[] col = new float[w], row = new float[h];
            float sum = 0;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (mask[y * w + x] > .5f) { col[x]++; row[y]++; sum++; }
            x0 = edge(col, sum, .015f, false) / w; x1 = edge(col, sum, .015f, true) / w; y0 = edge(row, sum, .006f, false) / h;
            float y1 = edge(row, sum, .01f, true) / h, n = 0, s = 0;
            for (int y = (int) (y0 * h); y < (y0 + (y1 - y0) * .25f) * h; y++) for (int x = 0; x < w; x++) if (mask[y * w + x] > .5f) { n++; s += x; }
            if (n > 0) hx = s / n / w;
            // The head and a little of the shoulders, from side to side.
            float[] top = new float[w];
            float all = 0;
            for (int y = (int) (y0 * h); y < (y0 + (y1 - y0) * .22f) * h; y++) for (int x = 0; x < w; x++) if (mask[y * w + x] > .5f) { top[x]++; all++; }
            if (all > 0) { a0 = edge(top, all, .01f, false) / w; a1 = edge(top, all, .01f, true) / w; }
            below = y0 + (y1 - y0) * .6f;
        }
        float cw = Math.min(W, Math.max((x1 - x0) * W * 1.02f, H * .36f));
        cw = Math.min(cw, H * .68f);
        // The whole head always fits, with air on both sides.
        if (mask != null) cw = Math.min(W, Math.max(cw, (a1 - a0) * W * 1.1f));
        float ch = cw * 2, top = y0 * H - .34f * ch;
        if (mask != null && y0 < .02f) top = Math.max(0, top);
        if (mask == null) top = Math.min(0, H - ch);
        if (top + ch > H) top = H - ch;
        float cx = (hx * .65f + (x0 + x1) / 2 * .35f) * W;
        // A face is never cut by the side of the picture.
        float[] f = face(src);
        // What looks like a face away from the subject, such as a moon or a pattern, is left out of it.
        if (f != null && mask != null && (f[0] < a0 * W || f[0] > a1 * W || f[2] < y0 * H || f[2] > below * H || f[1] * 2 > (a1 - a0) * W)) f = null;
        if (f != null) cx = Math.max(f[0] + f[1] * 1.6f - cw / 2, Math.min(f[0] - f[1] * 1.6f + cw / 2, cx));
        if (mask != null) { float air = Math.max(0, (cw - (a1 - a0) * W) / 2 * .5f); cx = Math.max(a1 * W + air - cw / 2, Math.min(a0 * W - air + cw / 2, cx)); }
        float left = Math.max(0, Math.min(W - cw, cx - cw / 2)), S = Layers.W / cw;
        Bitmap b = Bitmap.createBitmap(Layers.W, Layers.H, Bitmap.Config.ARGB_8888);
        paint(new Canvas(b), src, -left * S, -top * S, S, Layers.W, Layers.H);
        return b;
    }

    /** Middle of the main face and the distance between its eyes, in photo pixels; null when there is none. */
    private static float[] face(Bitmap src) {
        try {
            int w = 480, h = Math.max(2, 480 * src.getHeight() / src.getWidth());
            Bitmap s = Bitmap.createScaledBitmap(src, w, h, true), b = s.copy(Bitmap.Config.RGB_565, false);
            android.media.FaceDetector.Face[] f = new android.media.FaceDetector.Face[4];
            int n = new android.media.FaceDetector(w, h, 4).findFaces(b, f);
            b.recycle();
            android.media.FaceDetector.Face best = null;
            for (int i = 0; i < n; i++) if (f[i].confidence() > .5f && (best == null || f[i].eyesDistance() > best.eyesDistance())) best = f[i];
            if (best == null) return null;
            android.graphics.PointF p = new android.graphics.PointF();
            best.getMidPoint(p);
            float k = src.getWidth() / (float) w;
            return new float[]{p.x * k, best.eyesDistance() * k, p.y * k};
        } catch (RuntimeException e) { return null; }
    }

    private static float edge(float[] v, float sum, float part, boolean end) {
        float s = 0;
        for (int i = 0; i < v.length; i++) { int j = end ? v.length - 1 - i : i; s += v[j]; if (s > sum * part) return j; }
        return end ? v.length - 1 : 0;
    }
}
