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
    /** Draws the photo at X, Y with scale S. Room above it is filled with its own top edge, softly continued. */
    static void paint(Canvas c, Bitmap src, float X, float Y, float S, float w, float h) {
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        float W = src.getWidth() * S;
        Matrix m = new Matrix();
        m.setScale(S, S); m.postTranslate(X, Y);
        c.drawBitmap(src, m, p);
        if (Y <= 0) return;
        // One soft veil of the photo's own top colours, laid over the empty room and melting into the picture below.
        float r = Math.min(h * .10f, src.getHeight() * S * .2f);
        int l = c.saveLayer(0, 0, w, Y + r, null);
        Bitmap e = Bitmap.createScaledBitmap(Bitmap.createBitmap(src, 0, 0, src.getWidth(), Math.max(1, Math.min(src.getHeight(), (int) (r / S)))), 60, 12, true);
        // Blended by hand: the graphics chip would draw so wide a blend in visible steps.
        // The middle value of each third, so a bright streak at the top does not colour the whole sky.
        int[] in = new int[3], wide = new int[540], part = new int[20 * 12], one = new int[part.length];
        for (int t = 0; t < 3; t++) {
            e.getPixels(part, 0, 20, t * 20, 0, 20, 12);
            in[t] = 0xFF000000;
            for (int q = 16; q >= 0; q -= 8) { for (int i = 0; i < part.length; i++) one[i] = part[i] >> q & 255; java.util.Arrays.sort(one); in[t] |= one[one.length * 2 / 5] << q; }
        }
        java.util.Random rn = new java.util.Random(4);
        for (int i = 0; i < 540; i++) {
            float x = Math.max(0, Math.min(1.9999f, i / 270f)), t = x - (int) x;
            t = t * t * (3 - 2 * t);
            int a = in[(int) x], b = in[(int) x + 1], v = 0;
            float n = rn.nextFloat();
            for (int q = 16; q >= 0; q -= 8) v |= Math.min(255, (int) ((a >> q & 255) * (1 - t) + (b >> q & 255) * t + n)) << q;
            wide[i] = 0xFF000000 | v;
        }
        e = Bitmap.createBitmap(wide, 540, 1, Bitmap.Config.ARGB_8888);
        p.setShader(new android.graphics.BitmapShader(e, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        Matrix k = new Matrix(); k.setScale(W / 540, Y + r); k.postTranslate(X, 0);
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
        float W = src.getWidth(), H = src.getHeight(), x0 = .3f, x1 = .7f, y0 = .3f, hx = .5f;
        if (mask != null) {
            int w = 720, h = mask.length / 720;
            float[] col = new float[w], row = new float[h];
            float sum = 0;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (mask[y * w + x] > .5f) { col[x]++; row[y]++; sum++; }
            x0 = edge(col, sum, .015f, false) / w; x1 = edge(col, sum, .015f, true) / w; y0 = edge(row, sum, .006f, false) / h;
            float y1 = edge(row, sum, .01f, true) / h, n = 0, s = 0;
            for (int y = (int) (y0 * h); y < (y0 + (y1 - y0) * .25f) * h; y++) for (int x = 0; x < w; x++) if (mask[y * w + x] > .5f) { n++; s += x; }
            if (n > 0) hx = s / n / w;
        }
        float cw = Math.min(W, Math.max((x1 - x0) * W * 1.02f, H * .36f));
        cw = Math.min(cw, H * .68f);
        float ch = cw * 2, top = y0 * H - .34f * ch;
        if (mask != null && y0 < .02f) top = Math.max(0, top);
        if (mask == null) top = Math.min(0, H - ch);
        if (top + ch > H) top = H - ch;
        float cx = (hx * .65f + (x0 + x1) / 2 * .35f) * W;
        // A face is never cut by the side of the picture.
        float[] f = face(src);
        if (f != null) cx = Math.max(f[0] + f[1] * 1.6f - cw / 2, Math.min(f[0] - f[1] * 1.6f + cw / 2, cx));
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
            return new float[]{p.x * k, best.eyesDistance() * k};
        } catch (RuntimeException e) { return null; }
    }

    private static float edge(float[] v, float sum, float part, boolean end) {
        float s = 0;
        for (int i = 0; i < v.length; i++) { int j = end ? v.length - 1 - i : i; s += v[j]; if (s > sum * part) return j; }
        return end ? v.length - 1 : 0;
    }
}
