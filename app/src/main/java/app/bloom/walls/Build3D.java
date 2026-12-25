package app.bloom.walls;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Turns any photo into a scene with real depth: framed for a phone, subject cut out, background painted in behind it. */
final class Build3D {
    interface Say { void say(String s); }
    /** The framed photo, shown while the slower work goes on. */
    interface Framed { void shot(Bitmap b); }
    static final class Made { String id; Bitmap shot; float[] mask; boolean cut; }

    private final Context c;
    private final Say say;
    private final Handler h = new Handler(Looper.getMainLooper());
    /** The cutout tool did not come; other pictures do not wait for it again. */
    private boolean without;
    volatile boolean stop;

    Build3D(Context c, Say say) { this.c = c.getApplicationContext(); this.say = say; }

    /** Null when it did not work out. Call away from the main thread. The source is recycled. */
    Made make(Bitmap src, boolean framed, Framed f) {
        try {
            Bitmap shot = src;
            if (!framed) {
                say.say("Finding the subject");
                float[] whole = mask(src);
                if (whole == null) {
                    float[] far = Layers.depth(c, src);
                    if (far != null) whole = Layers.scale(Layers.byDepth(src, far, -1), Layers.MW, Layers.MH, 1, 720, high(src));
                }
                shot = Framing.auto(src, whole);
                src.recycle();
            }
            if (stop) return null;
            if (f != null) f.shot(shot);
            float[] m = mask(shot);
            say.say("Adding depth");
            float[] d = Layers.depth(c, shot);
            Made r = new Made();
            r.shot = shot; r.cut = m != null;
            r.mask = m != null ? Layers.scale(m, 720, 1440, 1, Layers.MW, Layers.MH) : d != null ? Layers.byDepth(shot, d, -1) : new float[Layers.MW * Layers.MH];
            r.id = "u_" + Long.toString(System.currentTimeMillis(), 36);
            if (stop) return null;
            return Layers.write(c, r.id, shot, r.mask, d != null ? d : Layers.flat()) ? r : null;
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); return null; }
        catch (Throwable e) { android.util.Log.w("Bloom", "photo", e); return null; }
    }

    private static int high(Bitmap b) { return b.getHeight() == b.getWidth() * 2 ? 1440 : Math.max(64, Math.min(1440, Math.round(720f * b.getHeight() / b.getWidth()))); }

    /** Waits for the cutout; null when there is no clear subject. */
    private float[] mask(Bitmap b) throws InterruptedException {
        if (without) return null;
        Bitmap in = Bitmap.createScaledBitmap(b, 720, high(b), true);
        CountDownLatch l = new CountDownLatch(1);
        float[][] out = new float[1][];
        Cutter[] k = new Cutter[1];
        h.post(() -> { k[0] = new Cutter(c); k[0].run(in, say::say, (m, p) -> { out[0] = m; if (m == null && k[0] != null && !k[0].worked()) without = true; l.countDown(); }); });
        boolean ended = l.await(45, TimeUnit.SECONDS);
        if (!ended) without = true;
        h.post(() -> { if (k[0] != null) k[0].close(); if (ended && in != b) in.recycle(); });
        return out[0];
    }
}
