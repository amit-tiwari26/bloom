package app.bloom.walls;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Many pictures at once, or a whole ZIP of them: each is framed, given depth and a clock of its own, and kept under Mine. */
public class Batch extends Activity {
    private static final int MAX = 200, MAX_BYTES = 60 << 20;
    private TextView title, note, button;
    private GridLayout grid;
    private volatile boolean gone;
    private int made, failed;
    /** The cutout tool did not come; the other pictures do not wait for it again. */
    private boolean without;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.addView(new Glass.Wall(this), new FrameLayout.LayoutParams(-1, -1));
        Ui.Page pg = new Ui.Page(this);
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(16), Ui.dp(56), Ui.dp(16), Ui.dp(130));
        title = Ui.text(this, "Adding your pictures", 26, Ui.Type.bold, 0xFFFFFFFF);
        note = Ui.text(this, "Choose pictures, or a ZIP file full of them.", 15, Ui.Type.medium, Ui.Skin.ink(.78f));
        c.addView(title);
        c.addView(note, Ui.top(note, 6));
        grid = new GridLayout(this);
        grid.setColumnCount(3);
        c.addView(grid, Ui.top(grid, 16));
        pg.addView(c);
        root.addView(pg, new FrameLayout.LayoutParams(-1, -1));
        button = Ui.chip(this, "Stop", true, this::finish);
        button.setMinHeight(Ui.dp(50));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, Ui.dp(50), Gravity.BOTTOM);
        p.setMargins(Ui.dp(20), 0, Ui.dp(20), Ui.dp(44));
        root.addView(button, p);
        setContentView(root);
        MainActivity.edge(this);
        if (b == null) pick();
    }

    @SuppressWarnings("deprecation")
    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "application/zip", "application/x-zip-compressed"}).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, 1); } catch (RuntimeException e) { finish(); }
    }

    @Override protected void onActivityResult(int r, int res, Intent d) {
        super.onActivityResult(r, res, d);
        List<Uri> l = new ArrayList<>();
        if (res == RESULT_OK && d != null) {
            ClipData m = d.getClipData();
            if (m != null) for (int i = 0; i < m.getItemCount(); i++) l.add(m.getItemAt(i).getUri());
            else if (d.getData() != null) l.add(d.getData());
        }
        if (l.isEmpty()) { finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        say("Starting. This takes a few seconds for each picture.");
        new Thread(() -> { try { run(l); } finally { Layers.close(); h.post(this::done); } }, "bloom-batch").start();
    }

    private void say(String s) { h.post(() -> { if (!gone) note.setText(s); }); }

    private void run(List<Uri> l) {
        for (Uri u : l) {
            if (gone || made >= MAX) return;
            String name = name(u), type = String.valueOf(getContentResolver().getType(u));
            if (type.contains("zip") || name.toLowerCase(Locale.ROOT).endsWith(".zip")) zip(u);
            else one(Photo.load(this, u), name);
        }
    }

    /** Pictures are read straight out of the archive; nothing from it is unpacked onto the phone. */
    private void zip(Uri u) {
        try (InputStream s = getContentResolver().openInputStream(u); ZipInputStream z = new ZipInputStream(new java.io.BufferedInputStream(s, 1 << 16))) {
            byte[] b = new byte[1 << 16];
            for (ZipEntry e; (e = z.getNextEntry()) != null && !gone && made < MAX; ) {
                String n = e.getName(), k = n.toLowerCase(Locale.ROOT);
                if (e.isDirectory() || n.contains("__MACOSX") || !(k.endsWith(".jpg") || k.endsWith(".jpeg") || k.endsWith(".png") || k.endsWith(".webp"))) continue;
                ByteArrayOutputStream o = new ByteArrayOutputStream(1 << 22);
                for (int c; (c = z.read(b)) > 0 && o.size() < MAX_BYTES; ) o.write(b, 0, c);
                one(decode(o.toByteArray()), n.substring(n.lastIndexOf('/') + 1));
            }
        } catch (IOException | RuntimeException e) { android.util.Log.w("Bloom", "zip", e); failed++; }
    }

    private static Bitmap decode(byte[] b) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(b, 0, b.length, o);
        if (o.outWidth <= 0) return null;
        o.inJustDecodeBounds = false;
        while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize < 1 ? 1 : o.inSampleSize) > 3000) o.inSampleSize = Math.max(1, o.inSampleSize) * 2;
        try { return BitmapFactory.decodeByteArray(b, 0, b.length, o); } catch (OutOfMemoryError e) { return null; }
    }

    private String name(Uri u) {
        try (android.database.Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0); }
        catch (RuntimeException ignored) { }
        return "";
    }

    /** "goku-powering-up-in-a-burst-4k-ws.jpg" reads better as "Goku Powering Up". */
    static String title(String f) {
        String s = f.replaceAll("\\.[A-Za-z]+$", "").replaceAll("[-_][a-z0-9]{2}$", "").replaceAll("(?i)\\b(4k|8k|hd|wallpaper)\\b", " ");
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (String w : s.split("[-_\\s]+")) { if (w.isEmpty() || b.length() + w.length() > 17 && n > 0) { if (n > 0) break; continue; } if (n++ > 0) b.append(' '); b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)); if (n == 3) break; }
        String r = b.toString().replaceAll("(?i) (in|the|with|a|and|of|over|x|up)$", "");
        return r.isEmpty() || r.matches("(?i)(img|pxl|dsc|screenshot).*|\\d+.*") ? "My Bloom" : r;
    }

    private void one(Bitmap src, String file) {
        if (src == null) { failed++; return; }
        int n = made + failed + 1;
        say("Picture " + n + ": finding the subject");
        try {
            float[] whole = mask(src);
            if (whole == null) {
                float[] far = Layers.depth(getApplicationContext(), src);
                if (far != null) whole = Layers.scale(Layers.byDepth(src, far, -1), Layers.MW, Layers.MH, 1, 720, Math.max(64, Math.min(1440, Math.round(720f * src.getHeight() / src.getWidth()))));
            }
            Bitmap shot = Framing.auto(src, whole);
            src.recycle();
            float[] m = mask(shot);
            say("Picture " + n + ": measuring depth");
            float[] d = Layers.depth(getApplicationContext(), shot);
            float[] k = m != null ? Layers.scale(m, 720, 1440, 1, Layers.MW, Layers.MH) : d != null ? Layers.byDepth(shot, d, -1) : new float[Layers.MW * Layers.MH];
            String id = "u_" + Long.toString(System.currentTimeMillis(), 36);
            if (gone) return;
            if (!Layers.write(getApplicationContext(), id, shot, k, d != null ? d : Layers.flat())) { failed++; return; }
            Look l = style(id, shot, n, (m != null || crisp(k)) && !scenery(k));
            l.name = title(file);
            shot.recycle();
            Catalog.save(getApplicationContext(), l);
            made++;
            Bitmap big = Catalog.card(this, l), t = big == null ? null : Bitmap.createScaledBitmap(big, 270, 270 * big.getHeight() / big.getWidth(), true);
            h.post(() -> { if (!gone) { card(t, l.name); title.setText(made == 1 ? "1 added" : made + " added"); } });
        } catch (Throwable e) { android.util.Log.w("Bloom", "batch", e); failed++; }
        // Pictures live outside the normal heap, so the system does not see the need to clear them by itself.
        Runtime.getRuntime().gc();
    }

    /** Waits for the cutout; null when there is no clear subject. */
    private float[] mask(Bitmap b) throws InterruptedException {
        if (without) return null;
        int w = 720, hh = Math.max(64, Math.min(1440, Math.round(720f * b.getHeight() / b.getWidth())));
        if (b.getHeight() == b.getWidth() * 2) hh = 1440;
        Bitmap in = Bitmap.createScaledBitmap(b, w, hh, true);
        CountDownLatch l = new CountDownLatch(1);
        float[][] out = new float[1][];
        Cutter[] c = new Cutter[1];
        h.post(() -> { c[0] = new Cutter(this); c[0].run(in, this::say, (m, p) -> { out[0] = m; if (m == null && c[0] != null && !c[0].worked()) without = true; l.countDown(); }); });
        boolean ended = l.await(45, TimeUnit.SECONDS);
        if (!ended) without = true;
        h.post(() -> { if (c[0] != null) c[0].close(); if (ended && in != b) in.recycle(); });
        return out[0];
    }

    /** Ground, sea or skyline from side to side: the picture itself is the point, so its background stays. */
    private static boolean scenery(float[] k) {
        int wide = 0, rows = 0;
        for (int y = 0; y < Layers.MH; y++) { int n = 0; for (int x = 0; x < Layers.MW; x++) if (k[y * Layers.MW + x] > .5f) n++; if (n > Layers.MW / 20) rows++; if (n > Layers.MW * .96f) wide++; }
        return rows < Layers.MH / 6 || wide > rows * .6f;
    }

    /** Whether a cutout has a definite edge; a vague one is not put on a new background. */
    private static boolean crisp(float[] k) { int mid = 0, in = 0; for (float v : k) if (v > .85f) in++; else if (v > .12f) mid++; return in > k.length * .05f && mid < in * .10f; }

    /** A different poster for each picture, in its own colours: the first in turn that truly fits it. */
    private Look style(String id, Bitmap b, int n, boolean sure) {
        int[] order = sure ? new int[]{0, 2, 1, 5, 4, 0, 6, 3, 2, 7} : new int[]{0, 2, 1, 7, 2, 0, 1}, pal = Poster.colours(b);
        Look best = null;
        float most = -2;
        for (int i = 0; i < order.length; i++) {
            Look l = Look.of("m_" + id.substring(2));
            l.pack = new String[]{id, id, id};
            l.tilt = .75f; l.home = 1;
            float got = Poster.apply(this, l, order[(n + i) % order.length], pal);
            if (!sure) l.back = 0;
            if (got > most) { most = got; best = l; }
            if (got > .05f) break;
        }
        return best;
    }

    private void card(Bitmap t, String name) {
        ImageView i = new ImageView(this);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        i.setImageBitmap(t);
        i.setContentDescription(name);
        Ui.round(i, 16);
        int w = (getResources().getDisplayMetrics().widthPixels - Ui.dp(32)) / 3 - Ui.dp(8);
        GridLayout.LayoutParams p = new GridLayout.LayoutParams();
        p.width = w; p.height = w * 2; p.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        grid.addView(i, p);
        i.setAlpha(0f);
        i.animate().alpha(1).setDuration(260).start();
    }

    private void done() {
        if (gone) return;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        note.setText((made == 0 ? "No picture could be added." : "They are in Mine. Open any one to change its clock.") + (failed > 0 ? " " + failed + (failed == 1 ? " file" : " files") + " could not be read." : ""));
        button.setText("Done");
    }

    @Override protected void onDestroy() { gone = true; super.onDestroy(); }
}
