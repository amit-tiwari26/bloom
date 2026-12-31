package app.bloom.walls;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Puts a design on the phone. The small sheet that asks where, and everything after the answer. */
final class Use {
    static final int CODE = 22;
    private final Activity a;
    private final FrameLayout root;
    private final Look k;
    private FrameLayout sheet;
    private final Handler h = new Handler(Looper.getMainLooper());

    Use(Activity a, FrameLayout root, Look k) { this.a = a; this.root = root; this.k = k; }

    boolean open() { return sheet != null; }

    boolean close() {
        if (sheet == null) return false;
        FrameLayout f = sheet;
        sheet = null;
        f.getChildAt(0).animate().translationY(Ui.dp(360)).setDuration(240).start();
        f.animate().alpha(0).setDuration(240).withEndAction(() -> root.removeView(f)).start();
        return true;
    }

    /** Two choices. */
    Use ask() {
        LinearLayout p = open(a, root);
        sheet = (FrameLayout) p.getParent();
        sheet.setOnClickListener(v -> close());
        p.addView(Ui.text(a, "Use " + (k.name.isEmpty() ? "this" : k.name), 22, Ui.Type.bold, 0xFFFFFFFF));
        option(p, "Everywhere", "Always-on, lock and home", true, this::everywhere);
        option(p, "Wallpaper only", "Lock and home", false, () -> wallpaper(false));
        return this;
    }

    /** Puts Bloom on the phone for auto-change, with the wallpaper it already has. */
    void begin() { P.set(P.LOOK, k.json()); set(false); }

    /** One wallpaper picked by hand is meant to stay. */
    private void hold() { if (Shuffle.on()) { Shuffle.set(a, Shuffle.OFF); say("Auto-change is off, so this one stays"); } }

    void everywhere() { hold(); P.set(P.LOOK, k.json()); P.set(P.ON, true); AodService.sync(a); set(false); }

    /** With only the home screen wanted, always-on and the lock scene keep the photos they have. */
    void wallpaper(boolean home) {
        hold();
        Look l = k.copy();
        l.ob = -1;
        if (home && BloomWallpaper.active(a)) {
            Look now = P.look();
            l.pack[Look.AOD] = now.pack[Look.AOD]; l.pack[Look.LOCK] = now.pack[Look.LOCK];
            boolean kept = now.ob >= 0;
            l.ob = kept ? now.ob : now.back; l.o1 = kept ? now.o1 : now.b1; l.o2 = kept ? now.o2 : now.b2;
        }
        P.set(P.LOOK, l.json());
        set(home);
    }

    /** A glass sheet that rises from the bottom. */
    static LinearLayout open(Activity a, FrameLayout root) {
        FrameLayout f = new FrameLayout(a);
        f.setBackgroundColor(0x80000000);
        f.setClickable(true);
        Ui.Pane p = Ui.card(a);
        p.rad = 34;
        p.setPadding(Ui.dp(20), Ui.dp(22), Ui.dp(20), Ui.dp(18));
        p.setClickable(true);
        FrameLayout.LayoutParams q = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        q.setMargins(Ui.dp(12), 0, Ui.dp(12), Ui.dp(28));
        f.addView(p, q);
        root.addView(f, new FrameLayout.LayoutParams(-1, -1));
        f.setAlpha(0);
        f.animate().alpha(1).setDuration(200).start();
        p.setTranslationY(Ui.dp(300));
        p.animate().translationY(0).setDuration(460).setInterpolator(Ui.EASE).withEndAction(p::invalidate).start();
        return p;
    }

    private void option(LinearLayout p, String s, String why, boolean main, Runnable r) { choice(a, p, s, why, main, () -> { close(); r.run(); }); }

    static void choice(Activity a, LinearLayout p, String s, String why, boolean main, Runnable r) {
        Ui.Pane c = new Ui.Pane(a);
        c.rad = 22; c.main = main; c.clear = !main;
        c.setMinimumHeight(Ui.dp(56));
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(18), Ui.dp(10), Ui.dp(18), Ui.dp(10));
        c.addView(Ui.text(a, s, 16.5f, Ui.Type.bold, main ? Ui.Skin.s.onAccent : 0xFFFFFFFF));
        if (why != null) { TextView t = Ui.text(a, why, 13, Ui.Type.medium, main ? 0xCC0E0B14 : 0xB8FFFFFF); c.addView(t, Ui.top(t, 2)); }
        c.setOnClickListener(v -> { Ui.tap(v); r.run(); });
        Ui.squish(c);
        p.addView(c, Ui.top(c, p.getChildCount() == 1 ? 18 : 8));
    }

    private void say(String s) { Toast.makeText(a, s, Toast.LENGTH_SHORT).show(); }

    /** Own designs are kept under Create, so one in use can always be found again. */
    private void keep() {
        boolean own = a instanceof Maker;
        for (String p : k.pack) own |= Pack.mine(p);
        if (!own) return;
        if (!k.id.startsWith("m_")) { k.id = "m_" + Long.toString(System.currentTimeMillis(), 36); if (k.name.isEmpty()) k.name = "My Bloom"; }
        Look l = k.copy();
        new Thread(() -> Catalog.save(a.getApplicationContext(), l)).start();
    }

    /** From Android 14 a lock screen can have a wallpaper of its own, which then has to be asked for again. */
    private boolean apart() {
        if (android.os.Build.VERSION.SDK_INT < 34) return false;
        try {
            WallpaperManager m = WallpaperManager.getInstance(a);
            if (m.getWallpaperId(WallpaperManager.FLAG_LOCK) < 0) return false;
            android.app.WallpaperInfo i = m.getWallpaperInfo(WallpaperManager.FLAG_LOCK);
            return i == null || !i.getPackageName().equals(a.getPackageName());
        } catch (RuntimeException e) { return false; }
    }

    @SuppressWarnings("deprecation")
    private void set(boolean home) {
        keep();
        if (BloomWallpaper.active(a) && (home || !apart())) { BloomWallpaper.changed(); finished(a); return; }
        if (home) say("If your phone asks, choose Home screen");
        Icons.away = true;
        try { a.startActivityForResult(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(a, BloomWallpaper.class)), CODE); }
        catch (RuntimeException e) {
            try { a.startActivityForResult(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER), CODE); }
            catch (RuntimeException x) { say("No live wallpapers here, so the still photo is set"); photo(); }
        }
    }

    static void result(Activity a) { if (BloomWallpaper.active(a)) finished(a); }

    private static void finished(Activity a) {
        if (P.on() && !Setup.ready(a)) a.startActivity(new Intent(a, Home.class).putExtra(MainActivity.PAGE, 1).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        else Toast.makeText(a, "Wallpaper is set", Toast.LENGTH_SHORT).show();
        if (a instanceof Maker) a.finish();
    }

    void photo() {
        int w = a.getResources().getDisplayMetrics().widthPixels, hh = root.getHeight();
        Look l = k.copy();
        new Thread(() -> {
            Bitmap b = Painter.still(a.getApplicationContext(), l, Look.LOCK, w, hh, 0, 0, false);
            boolean ok = false;
            if (b != null) try { if (android.os.Build.VERSION.SDK_INT >= 24) WallpaperManager.getInstance(a).setBitmap(b, null, true, WallpaperManager.FLAG_LOCK); else WallpaperManager.getInstance(a).setBitmap(b); ok = true; } catch (java.io.IOException | RuntimeException e) { android.util.Log.w("Bloom", "lock photo", e); }
            boolean y = ok;
            h.post(() -> say(y ? "Lock photo set" : "This phone did not accept the photo"));
        }).start();
    }
}
