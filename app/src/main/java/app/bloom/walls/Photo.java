package app.bloom.walls;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;

/** Picks one photo, or one for each scene, frames it and builds its depth. Hands back the new photo ids in "packs". */
public class Photo extends Activity {
    static final String COUNT = "count", PACKS = "packs";
    private static final String[] WHERE = {"Always-on", "Lock screen", "Home screen"};

    private int count;
    private final ArrayList<String> packs = new ArrayList<>();
    private Frame frame;
    private FrameLayout root;
    private TextView title, note;
    private LinearLayout bar;
    private View busy;
    private Cutter cutter;
    private volatile boolean gone;
    private boolean working;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        count = getIntent().getIntExtra(COUNT, 1);
        root = new FrameLayout(this);
        root.addView(new Glass.Wall(this), new FrameLayout.LayoutParams(-1, -1));
        frame = new Frame(this);
        root.addView(frame, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout top = Ui.col(this);
        title = Ui.text(this, "", 21, Ui.Type.bold, 0xFFFFFFFF);
        title.setShadowLayer(14, 0, 1, 0xAA000000);
        note = Ui.text(this, "Pinch and drag. Leave room above for the clock.", 14.5f, Ui.Type.medium, 0xE6FFFFFF);
        note.setShadowLayer(14, 0, 1, 0xCC000000);
        top.addView(title);
        top.addView(note, Ui.top(note, 6));
        top.setPadding(Ui.dp(24), Ui.dp(56), Ui.dp(24), 0);
        root.addView(top, new FrameLayout.LayoutParams(-1, -2));
        bar = Ui.row(this);
        bar.addView(Ui.button(this, "Another photo", false, this::pick), Ui.lp(0, -2, 1));
        View go = Ui.button(this, "Done", true, this::build);
        LinearLayout.LayoutParams p = Ui.lp(0, -2, 1);
        p.leftMargin = Ui.dp(12);
        bar.addView(go, p);
        FrameLayout.LayoutParams q = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        q.setMargins(Ui.dp(20), 0, Ui.dp(20), Ui.dp(44));
        root.addView(bar, q);
        busy = new Pulse(this);
        busy.setVisibility(View.GONE);
        root.addView(busy, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        MainActivity.edge(this);
        titles();
        if (getIntent().getData() != null) open(getIntent().getData()); else if (b == null) pick();
    }

    private void titles() { title.setText(count == 1 ? "Frame your photo" : (packs.size() + 1) + " of 3: " + WHERE[Math.min(2, packs.size())]); }

    @SuppressWarnings("deprecation")
    private void pick() {
        if (working) return;
        Intent i = Build.VERSION.SDK_INT >= 33 ? new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*") : new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i, 1); }
        catch (RuntimeException e) { try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 1); } catch (RuntimeException x) { finish(); } }
    }

    @Override protected void onActivityResult(int r, int res, Intent d) {
        super.onActivityResult(r, res, d);
        if (res != RESULT_OK || d == null || d.getData() == null) { if (frame.src == null) finish(); return; }
        open(d.getData());
    }

    /** The picture shown now, so that moving it later starts from the same one. */
    private Uri uri;

    private void open(Uri u) {
        uri = u;
        new Thread(() -> {
            Bitmap b = load(this, u);
            h.post(() -> { if (gone) return; if (b == null) note.setText("This photo could not be opened. Try another one."); else frame.set(b); });
        }).start();
    }

    /** A 4K photo is read whole; phones with little memory for each app take it a little smaller. */
    private static float edge() { return Runtime.getRuntime().maxMemory() >= 192L << 20 ? 4096f : 3000f; }

    @SuppressWarnings("deprecation")
    static Bitmap load(Context c, Uri u) {
        try {
            if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(), u), (d, i, s) -> {
                d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                float k = edge() / Math.max(i.getSize().getWidth(), i.getSize().getHeight());
                if (k < 1) d.setTargetSize(Math.max(1, Math.round(i.getSize().getWidth() * k)), Math.max(1, Math.round(i.getSize().getHeight() * k)));
            }).copy(Bitmap.Config.ARGB_8888, false);
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (java.io.InputStream s = c.getContentResolver().openInputStream(u)) { android.graphics.BitmapFactory.decodeStream(s, null, o); }
            o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.max(o.outWidth, o.outHeight) / 2400)));
            o.inJustDecodeBounds = false;
            Bitmap b;
            try (java.io.InputStream s = c.getContentResolver().openInputStream(u)) { b = android.graphics.BitmapFactory.decodeStream(s, null, o); }
            int deg = 0;
            if (Build.VERSION.SDK_INT >= 24) try (java.io.InputStream s = c.getContentResolver().openInputStream(u)) {
                int e = new android.media.ExifInterface(s).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                deg = e == 6 ? 90 : e == 3 ? 180 : e == 8 ? 270 : 0;
            }
            if (b == null || deg == 0) return b;
            Matrix m = new Matrix(); m.postRotate(deg);
            return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        } catch (Exception | OutOfMemoryError e) { android.util.Log.w("Bloom", "photo", e); return null; }
    }

    private void build() {
        if (frame.src == null || working) return;
        working = true;
        Bitmap shot;
        try { shot = frame.crop(); } catch (OutOfMemoryError e) { working = false; note.setText("Not enough free memory. Close some apps and try again."); return; }
        bar.setVisibility(View.GONE);
        busy.setVisibility(View.VISIBLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        title.setText("Building depth");
        note.setText("Finding the subject…");
        if (cutter != null) cutter.close();
        cutter = new Cutter(this);
        Bitmap in = Bitmap.createScaledBitmap(shot, 720, 1440, true);
        cutter.run(in, s -> note.setText(s), (mask, problem) -> {
            if (problem != null) App.note("cutout: " + problem);
            note.setText("Measuring how far everything is…");
            new Thread(() -> {
                String id = "u_" + Long.toString(System.currentTimeMillis(), 36);
                boolean ok = false;
                try {
                    float[] d = Layers.depth(getApplicationContext(), shot);
                    if (d == null) App.note("depth model did not run on this phone");
                    h.post(() -> { if (!gone) note.setText("Painting the scene behind…"); });
                    float[] m = mask != null ? Layers.scale(mask, 720, 1440, 1, Layers.MW, Layers.MH) : d != null ? Layers.byDepth(shot, d, -1) : new float[Layers.MW * Layers.MH];
                    ok = Layers.write(getApplicationContext(), id, shot, m, d != null ? d : Layers.flat());
                } catch (Throwable e) { android.util.Log.w("Bloom", "layers failed", e); }
                boolean good = ok;
                h.post(() -> done(good ? id : null));
            }).start();
        });
    }

    private void done(String id) {
        if (gone) return;
        working = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        busy.setVisibility(View.GONE);
        bar.setVisibility(View.VISIBLE);
        if (id == null) { titles(); note.setText("This photo could not be processed. Try a smaller one."); return; }
        packs.add(id);
        if (packs.size() < count) { titles(); note.setText("Now the next scene."); frame.set(null); pick(); return; }
        setResult(RESULT_OK, new Intent().putStringArrayListExtra(PACKS, packs).setData(uri));
        finish();
    }

    @Override protected void onDestroy() { gone = true; if (cutter != null) cutter.close(); new Thread(Layers::close).start(); super.onDestroy(); }

    /** The photo behind a phone-shaped window. It may be pulled down to leave room above; that room is filled softly. */
    @SuppressLint("ViewConstructor")
    static final class Frame extends View {
        Bitmap src;
        private float s, x, y, lx, ly;
        private final ScaleGestureDetector z;

        Frame(Context c) {
            super(c);
            z = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector d) {
                    float k = d.getScaleFactor(), n = Math.max(min(), Math.min(min() * 6, s * k));
                    k = n / s; s = n;
                    x = d.getFocusX() - (d.getFocusX() - x) * k; y = d.getFocusY() - (d.getFocusY() - y) * k;
                    fit();
                    return true;
                }
            });
        }

        private float min() { return src == null ? 1 : Math.max(getWidth() / (float) src.getWidth(), getHeight() * .55f / src.getHeight()); }

        void set(Bitmap b) {
            src = b;
            if (b != null && getWidth() > 0) { s = Math.max(getWidth() / (float) b.getWidth(), getHeight() * .8f / b.getHeight()); x = (getWidth() - b.getWidth() * s) / 2; y = getHeight() - b.getHeight() * s; fit(); }
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int a, int b) { set(src); }

        private void fit() {
            float w = src.getWidth() * s, h = src.getHeight() * s;
            x = Math.min(0, Math.max(getWidth() - w, x));
            y = Math.min(getHeight() * .4f, Math.max(getHeight() - h, y));
            if (y + h < getHeight()) y = getHeight() - h;
            invalidate();
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (src == null) return true;
            z.onTouchEvent(e);
            float fx = 0, fy = 0;
            int n = e.getPointerCount(), up = e.getActionMasked() == MotionEvent.ACTION_POINTER_UP ? e.getActionIndex() : -1;
            for (int i = 0; i < n; i++) if (i != up) { fx += e.getX(i); fy += e.getY(i); }
            n -= up >= 0 ? 1 : 0; fx /= n; fy /= n;
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) { x += fx - lx; y += fy - ly; fit(); }
            lx = fx; ly = fy;
            return true;
        }

        @Override protected void onDraw(Canvas c) { if (src != null) Framing.paint(c, src, x, y, s, getWidth(), getHeight()); }

        /** What the window shows, one to two. The centre of a taller screen's crop keeps its width. */
        Bitmap crop() {
            Bitmap b = Bitmap.createBitmap(Layers.W, Layers.H, Bitmap.Config.ARGB_8888);
            float k = Math.max(Layers.W / (float) getWidth(), Layers.H / (float) getHeight());
            Canvas c = new Canvas(b);
            c.translate((Layers.W - getWidth() * k) / 2, 0);
            Framing.paint(c, src, x * k, y * k + (Layers.H - getHeight() * k) / 2, s * k, getWidth() * k, Layers.H);
            return b;
        }
    }

    /** Rings that open slowly while the phone works. */
    static final class Pulse extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Pulse(Context c) { super(c); setClickable(true); }
        @Override protected void onDraw(Canvas c) {
            c.drawColor(0x99060409);
            float t = System.currentTimeMillis() % 2600 / 2600f, x = getWidth() / 2f, y = getHeight() * .55f;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Ui.dp(2));
            for (int i = 0; i < 3; i++) { float k = (t + i / 3f) % 1; p.setColor(Ui.Pen.alpha(Ui.Skin.s.accent, (1 - k) * .9f)); c.drawCircle(x, y, Ui.dp(14) + k * Ui.dp(84), p); }
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF); c.drawCircle(x, y, Ui.dp(7), p);
            if (getVisibility() == VISIBLE) postInvalidateOnAnimation();
        }
    }
}
