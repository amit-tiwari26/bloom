package app.bloom.walls;

import android.content.Context;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * A live scene on any surface: the wallpaper, the lock screen, the editor and the gallery all use this one class, so what
 * is previewed is exactly what is applied. It owns a drawing thread and draws only when something moves: a still phone
 * costs one frame a minute.
 */
final class Stage implements Choreographer.FrameCallback {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "bloom-io"); t.setPriority(Thread.NORM_PRIORITY - 1); return t; });

    private final Context c;
    private final HandlerThread th;
    final Handler h;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Egl egl;
    private Painter painter;
    private Motion motion;
    private Choreographer cho;

    private int w, hh;
    private boolean surface, visible, posted, dirty, artStale, dead;
    private Look look, wanted, left;
    private final HashMap<String, Painter.Tex> tex = new HashMap<>();
    private final HashSet<String> loading = new HashSet<>();

    private int scene = Look.LOCK;
    private float[] cur, from;
    private String fromPack, shown;
    /** Where the next design opens from: 0 left edge, 1 right edge. */
    private float side = .5f;
    private float t = 1, dur = 1;
    private float tx, ty, vx, vy, gx, gy, fx, fy, page, dolly;
    /** How much of the depth movement is on: it eases in and out with its switch. */
    private float deep;
    private boolean spatial;
    private long last, t0 = SystemClock.uptimeMillis();
    private int slowRun;
    /** Graphics that cannot keep up draw the effect less often, and at worst not at all; the picture stays sharp. */
    private boolean lite;
    /** How strong the live effect is now: it fades in and out, and is drawn at half the usual pace to spare the battery. */
    private float fxTime = 3, fxAmt, leftAmt;
    private long lastDraw, gap = GAP;
    private static final long GAP = 28_000_000, SLOW = 60_000_000;
    /** On the home screen nothing sways by itself. */
    volatile boolean calm;

    /** Sways gently by itself: for the gallery, and on phones with no motion sensor at all. */
    volatile boolean sway;
    volatile boolean still;
    /** No clock at all, for the opening. */
    volatile boolean bare;
    /** Called on the main thread after the first real frame. */
    Runnable onReady;

    Stage(Context c) {
        this.c = c.getApplicationContext();
        th = new HandlerThread("bloom-gl", android.os.Process.THREAD_PRIORITY_DISPLAY);
        th.start();
        h = new Handler(th.getLooper());
        h.post(() -> {
            cho = Choreographer.getInstance();
            motion = new Motion(this.c, h, (x, y) -> { gx = x; gy = y; kick(); });
            try { egl = new Egl(); painter = new Painter(this.c); }
            catch (RuntimeException e) { android.util.Log.e("Bloom", "graphics failed", e); egl = null; }
        });
    }

    void attach(Object win, int w, int hh) {
        h.post(() -> {
            if (dead || egl == null) return;
            this.w = w; this.hh = hh;
            surface = egl.window(win);
            GLES20.glDisable(GLES20.GL_BLEND);
            dirty = true;
            now();
        });
    }

    void resize(int w, int hh) { h.post(() -> { if (dead) return; this.w = w; this.hh = hh; dirty = true; now(); }); }

    /** Waits until the drawing thread has let go of the surface, because Android destroys it right after. */
    void detach() { sync(() -> { surface = false; if (egl != null) egl.buffer(1, 1); }); }

    /** Draws before returning, when Android asks for a frame at once. */
    void drawNow() { sync(() -> { if (!dead) { dirty = true; now(); } }, 200); }

    /** One frame although nobody is looking: it is the first thing seen when the screen lights again. */
    void paint() { h.post(() -> { if (!dead) { dirty = true; now(); } }); }

    private void sync(Runnable r) { sync(r, 600); }
    private void sync(Runnable r, int ms) {
        CountDownLatch l = new CountDownLatch(1);
        if (!h.post(() -> { try { r.run(); } finally { l.countDown(); } })) return;
        try { l.await(ms, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    void close() {
        h.post(() -> {
            dead = true; surface = visible = false;
            if (motion != null) motion.run(false);
            h.removeCallbacksAndMessages(null);
            if (cho != null) cho.removeFrameCallback(this);
            // Gone for good: a late detach() may still be waiting in line and must not touch it.
            if (egl != null) { for (Painter.Tex x : tex.values()) x.free(); tex.clear(); if (painter != null) painter.close(); egl.close(); egl = null; }
            th.quitSafely();
        });
    }

    /** The next design comes in from the side the finger pulled it from. */
    void look(Look l, boolean right) { h.post(() -> side = right ? 1 : 0); look(l); }

    void look(Look l) { Look k = l.copy(); h.post(() -> { wanted = k; setting(); settle(); }); }

    /** Photos likely to be wanted next, ready before the finger moves. */
    private volatile java.util.Set<String> near = java.util.Collections.emptySet(), needed = java.util.Collections.emptySet();
    void near(String... ids) { h.post(() -> { near = new HashSet<>(java.util.Arrays.asList(ids)); settle(); }); }

    /** The new design takes over once its photo is ready; until then the old one stays, so there is never a black frame. */
    private void settle() {
        if (dead || egl == null || wanted == null) return;
        String need = wanted.pack[scene];
        for (String s : wanted.pack) have(s);
        for (String s : near) have(s);
        if (tex.containsKey(need)) {
            boolean same = look != null && look.pack[scene].equals(need);
            Look old = look;
            look = wanted;
            if (old == null || cur == null || !same && !visible) { // nobody is looking: it is simply there the next time
                cur = Painter.scene(look, scene); shown = need; t = 1; left = null; fromPack = null; artStale = true;
                if (old != null) now();
            }
            else if (!same) { left = old; leftAmt = fxAmt; fxAmt = 0; painter.leave(); artStale = true; move(old.pack[scene], 620); }
            else if (t >= 1) cur = Painter.scene(look, scene);
            else from = from == null ? cur.clone() : from;
            dirty = true; kick();
            if (old == null && onReady != null) ui.post(onReady);
        }
        needed = new HashSet<>(java.util.Arrays.asList(wanted.pack));
        fetch(need);
        for (String s : wanted.pack) fetch(s);
        if (tex.containsKey(need)) for (String s : near) fetch(s);
        // Photos no scene needs any more.
        HashSet<String> keep = new HashSet<>(java.util.Arrays.asList(wanted.pack));
        keep.addAll(near);
        if (look != null) keep.addAll(java.util.Arrays.asList(look.pack));
        if (t < 1 && fromPack != null) keep.add(fromPack);
        java.util.Iterator<Painter.Tex> i = tex.values().iterator();
        while (i.hasNext()) { Painter.Tex x = i.next(); if (!keep.contains(x.id)) { x.free(); i.remove(); } }
    }

    private void have(String s) { if (!s.isEmpty() && !tex.containsKey(s)) { Painter.Tex x = Painter.take(s, Pack.small(width())); if (x != null) tex.put(s, x); } }

    private int width() { return w > 0 ? w : c.getResources().getDisplayMetrics().widthPixels; }

    private void fetch(String id) {
        if (id.isEmpty() || tex.containsKey(id) || !loading.add(id)) return;
        int sw = width();
        IO.execute(() -> {
            // Swiped past already: no time lost on it.
            boolean stale = !needed.contains(id) && !near.contains(id);
            Pack p = stale ? null : Pack.load(c, id, sw);
            if (!h.post(() -> {
                loading.remove(id);
                if (p == null) { if (stale && !dead && (needed.contains(id) || near.contains(id))) fetch(id); return; }
                if (!dead && egl != null) { if (!tex.containsKey(id)) tex.put(id, Painter.share(painter.upload(id, p))); settle(); }
                p.recycle();
            }) && p != null) p.recycle();
        });
    }

    void scene(int s, boolean animate) {
        h.post(() -> {
            if (s == scene && t >= 1) return;
            if (s == scene) return;
            String was = look == null ? null : look.pack[scene];
            int old = scene;
            scene = s;
            sensors();
            if (look == null || cur == null) return;
            if (!animate) { t = 1; cur = Painter.scene(look, s); shown = look.pack[s]; dirty = true; kick(); settle(); return; }
            left = null;
            move(was, s == Look.AOD ? 300 : s == Look.HOME ? 320 : 220);
        });
    }

    private void move(String was, float ms) {
        from = cur.clone();
        fromPack = was;
        dur = ms;
        t = 0;
        dirty = true;
        kick();
    }

    int scene() { return scene; }

    void visible(boolean v) {
        h.post(() -> {
            if (dead) return;
            visible = v;
            if (v) setting();
            sensors();
            h.removeCallbacks(minute);
            if (v) { gap = GAP; lite = false; slowRun = 0; last = 0; dirty = true; artStale = true; minute.run(); }
        });
    }

    /** Reads the switch again. */
    private void setting() { boolean s = P.spatial(); if (s != spatial) { spatial = s; sensors(); dirty = true; kick(); } }

    private void sensors() {
        if (motion == null) return;
        boolean run = visible && moves();
        motion.run(run);
        if (!run) gx = gy = 0;
    }

    /** Battery saver. */
    void still(boolean s) { h.post(() -> { still = s; sensors(); kick(); }); }

    void page(float x) { h.post(() -> { if (page != x) { page = x; dirty = true; kick(); } }); }

    /** A finger on the preview tilts the scene too. */
    void push(float x, float y) { h.post(() -> { fx = -x; fy = -y; kick(); }); }

    void refresh() { h.post(() -> { artStale = true; dirty = true; kick(); }); }

    private final Runnable minute = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            dirty = true; kick();
            h.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000 + 30);
        }
    };

    private void kick() { if (!posted && surface && visible && cho != null) { posted = true; cho.postFrameCallback(this); } }

    private boolean moves() { return spatial && !still && scene != Look.AOD; }
    private boolean falling() { return look != null && look.fx > 0 && look.live && !still && !lite && scene != Look.AOD; }
    private boolean alive() { return falling() || fxAmt > .01f && scene != Look.AOD || sway && !still && scene != Look.AOD; }

    @Override public void doFrame(long ns) {
        posted = false;
        if (!surface || !visible || look == null) return;
        // The time of the screen refresh, not of this call: steps of exactly one frame are what makes movement look smooth.
        float dt = last == 0 ? .012f : Math.min(.05f, (ns - last) / 1e9f);
        if (last != 0) measure((ns - last) / 1e6f);
        fxAmt += ((falling() ? 1 : 0) - fxAmt) * Math.min(1, dt * 3);
        if (fxAmt > .01f) fxTime = (fxTime + dt) % 1800f;
        last = ns;
        if (sway && !still) { float s = (SystemClock.uptimeMillis() - t0) / 1000f; gx = (float) Math.sin(s * .9) * .75f; gy = (float) Math.cos(s * .7) * .45f; }
        // On the always-on scene the picture wanders a few pixels every minute, so nothing burns into the screen.
        double min = System.currentTimeMillis() / 60_000 % 1440;
        float wx = scene == Look.AOD ? (float) Math.sin(min * 1.7) * .4f : clip(gx + fx + page), wy = scene == Look.AOD ? (float) Math.cos(min * 1.1) * .4f : clip(gy + fy);
        // Keeps up with the hand: the further behind, the faster it follows, so a turn has no delay and a still hand no jitter.
        float off = (float) Math.hypot(wx - tx, wy - ty), k = 1 - (float) Math.exp(-dt * Math.min(140, 16 + 900 * off));
        float ox = tx, oy = ty, od = deep;
        tx += (wx - tx) * k; ty += (wy - ty) * k;
        float want = moves() ? 1 : 0;
        deep += (want - deep) * (1 - (float) Math.exp(-dt * 7));
        if (Math.abs(want - deep) < .004f) deep = want;
        boolean moving = (deep > 0 || scene == Look.AOD) && (Math.abs(tx - ox) + Math.abs(ty - oy) > .0006f || off > .012f) || deep != od;
        boolean anim = t < 1, fx = alive();
        boolean draw = dirty || anim || moving || fx && ns - lastDraw >= (calm || gap > GAP ? gap : GAP / 2);
        if (anim) t = Math.min(1, t + dt * 1000 / dur);
        if (draw) { lastDraw = ns; render(); if (anim && t >= 1) { left = null; side = .5f; shown = look.pack[scene]; sensors(); settle(); dirty = true; } }
        if (moving || anim || fx || dirty) kick(); else last = 0;
    }

    private static float clip(float v) { return Math.max(-1, Math.min(1, v)); }

    private void now() { if (surface && look != null) render(); }

    private void render() {
        dirty = false;
        look.tilt = deep;
        if (left != null) left.tilt = deep;
        painter.prepare(look, w, hh, artStale);
        artStale = false;
        float time = fxTime;
        GLES20.glViewport(0, 0, w, hh);
        float[] to = Painter.scene(look, scene);
        if (bare) to[Painter.CA] = 0;
        Painter.Tex now = tex.get(look.pack[scene]), old = t < 1 && fromPack != null ? tex.get(fromPack) : null;
        if (now == null) { now = old != null ? old : tex.get(shown == null ? "" : shown); if (now == null) { settle(); return; } }
        if (t < 1 && from != null) {
            float e = 1 - (float) Math.pow(1 - t, 3.2), z = (float) Math.sin(Math.PI * Math.min(1, t * 1.15f)) * (1 - t);
            for (int i = 0; i < to.length; i++) cur[i] = from[i] + (to[i] - from[i]) * e;
            dolly = z * .20f;
            if (old != null && old != now) {
                GLES20.glDisable(GLES20.GL_BLEND);
                float[] at = left != null ? Painter.scene(left, scene) : cur;
                if (left != null) System.arraycopy(to, 0, cur, 0, to.length);
                if (bare) at[Painter.CA] = 0;
                painter.draw(left != null ? left : look, old, at, tx, ty, dolly, 1, .5f, .5f, time, left != null ? leftAmt : fxAmt, w, hh, true, left != null);
                GLES20.glEnable(GLES20.GL_BLEND);
                GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
                painter.draw(look, now, cur, tx, ty, -dolly * .6f, e * .999f, left != null ? side : .5f, left != null ? .5f : .66f, time, fxAmt, w, hh, true, false);
                GLES20.glDisable(GLES20.GL_BLEND);
                if (!egl.swap()) surface = false;
                return;
            }
        } else { cur = to; dolly = 0; }
        painter.draw(look, now, cur, tx, ty, dolly, 1, .5f, .5f, time, fxAmt, w, hh, true, false);
        if (!egl.swap()) surface = false;
    }

    /** Time between two frames in a row. Many long ones mean the graphics cannot keep up. */
    private void measure(float ms) { if (ms > 34) { if (++slowRun > 30) { slowRun = 0; if (gap < SLOW) gap = SLOW; else lite = true; } } else if (slowRun > 0) slowRun--; }

    /** Where the digits are on the screen now, for dragging them: centre and half size, 0..1. */
    float[] digits() { ClockArt a = painter == null ? null : painter.art; return a == null ? new float[]{.5f, .2f, .3f, .06f} : new float[]{a.cx, a.cy, a.hw, a.hh}; }
}
