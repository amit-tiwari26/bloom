package app.bloom.walls;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The four pictures behind one photo. "p" is the photo, "b" the scene with the subject painted out, "m" two greys side by
 * side (the subject's mask | the area where "b" is needed), "d" two depth maps side by side (subject | scene behind).
 */
final class Pack {
    static final String[] PARTS = {"p", "b", "m", "d"};
    final Bitmap[] part = new Bitmap[4];
    boolean small;
    /** The photo is untouched right up to the outline, so the painted scene is only needed once something moves. */
    boolean exact;
    /** Previews this narrow get by with half the pixels. */
    static boolean small(int screenW) { return screenW < 560; }

    static boolean mine(String id) { return id.startsWith("u_"); }
    static File dir(Context c, String id) { return new File(c.getFilesDir(), "walls/" + id); }

    static InputStream open(Context c, String id, String name) throws IOException {
        return mine(id) ? new FileInputStream(new File(dir(c, id), file(name))) : c.getAssets().open("walls/" + id + "/" + file(name));
    }

    private static String file(String n) { return n.equals("x") ? n : n + ".webp"; }

    static Pack load(Context c, String id, int screenW) {
        Pack p = new Pack();
        p.small = small(screenW);
        try {
            for (int i = 0; i < 4; i++) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.ARGB_8888;
                o.inScaled = false;
                if (i == 0 && p.small) o.inSampleSize = 2;
                try (InputStream s = open(c, id, PARTS[i])) { p.part[i] = BitmapFactory.decodeStream(s, null, o); }
                if (p.part[i] == null) return null;
            }
            try (InputStream s = open(c, id, "x")) { p.exact = s != null; } catch (IOException e) { p.exact = false; }
            // Side-by-side greys become the red and green channels of one texture.
            p.part[2] = fold(p.part[2]);
            p.part[3] = fold(p.part[3]);
            return p;
        } catch (IOException | OutOfMemoryError | RuntimeException e) { android.util.Log.w("Bloom", "cannot load " + id, e); return null; }
    }

    private static Bitmap fold(Bitmap b) {
        int w = b.getWidth() / 2, h = b.getHeight();
        int[] row = new int[w * 2], out = new int[w * h];
        for (int y = 0; y < h; y++) {
            b.getPixels(row, 0, w * 2, 0, y, w * 2, 1);
            for (int x = 0; x < w; x++) out[y * w + x] = 0xFF000000 | (row[x] & 0xFF) << 16 | (row[x + w] & 0xFF) << 8;
        }
        b.recycle();
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
    }

    void recycle() { for (Bitmap b : part) if (b != null) b.recycle(); }
}
