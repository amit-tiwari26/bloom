package app.bloom.walls;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Calendar;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Makes a wallpaper on one page: tap a phone, choose a photo, pick the clock, set it. One phone for a single photo; or
 * three side by side for always-on, lock screen and home screen. Every photo gets its depth by itself.
 */
public class Maker extends Activity {
    static final String LOOK = "look", COUNT = "count";
    private static final String[] NAMES = {"Always-on", "Lock screen", "Home screen"}, TABS = {"Font", "Size", "Place", "Colour", "Live"};
    private static final int MORE = 40, FRAME = 60;

    private Look k;
    private int count, tab;
    private boolean onlyHome;
    /** What the user has chosen by hand is not changed again when another photo comes in. */
    private boolean styled, moved;
    private Phone[] phones;
    private FrameLayout root;
    private LinearLayout body;
    private Ui.Pane set;
    private Use use;
    private Build3D maker;
    private int making = -1;
    private volatile boolean gone;
    private final Uri[] source = new Uri[3];
    private final ExecutorService io = Executors.newSingleThreadExecutor(), soft = Executors.newSingleThreadExecutor();
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String s = b != null ? b.getString(LOOK) : getIntent().getStringExtra(LOOK);
        k = s == null ? new Look() : Look.from(s);
        if (s == null) { k.name = "My Bloom"; }
        count = b != null ? b.getInt(COUNT) : k.set() ? 3 : getIntent().getIntExtra(COUNT, 1);
        styled = moved = !first().isEmpty();
        if (b != null) slot = b.getInt("slot");

        root = new FrameLayout(this);
        root.addView(new Glass.Wall(this), new FrameLayout.LayoutParams(-1, -1));
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        Ui.Page page = new Ui.Page(this);
        page.setVerticalScrollBarEnabled(false);
        page.setFillViewport(true);
        LinearLayout c = Ui.col(this);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(Ui.dp(16), Ui.dp(44), Ui.dp(16), 0);
        page.addView(c);

        LinearLayout top = Ui.row(this);
        top.addView(new Ui.Round(this, 4, "Back", this::finish));
        LinearLayout.LayoutParams q = Ui.lp(0, -2, 1);
        q.leftMargin = Ui.dp(14);
        top.addView(Ui.text(this, count == 3 ? "3 Scenes" : "1 Photo", 26, Ui.Type.bold, 0xFFFFFFFF), q);
        top.addView(new Ui.Round(this, 6, "More options", this::more));
        c.addView(top, Ui.lp(-1, -2, 0));

        // The phones take whatever height the controls leave.
        int high = root(m) - Ui.dp(44 + 54 + 16 + (count == 3 ? 24 : 0) + 14 + 48 + 172 + 58 + (count == 3 ? 0 : 60) + 12 + 54 + 28);
        high = Math.max(Ui.dp(190), high);
        float shape = m.widthPixels / (float) root(m);
        int wide = Math.round(high * shape), room = (m.widthPixels - Ui.dp(32) - Ui.dp(10) * (count - 1)) / count;
        if (wide > room) { wide = room; high = Math.round(wide / shape); }
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER);
        phones = new Phone[count];
        for (int i = 0; i < count; i++) {
            LinearLayout one = Ui.col(this);
            one.setGravity(Gravity.CENTER_HORIZONTAL);
            phones[i] = new Phone(count == 3 ? i : Look.HOME);
            one.addView(phones[i], Ui.lp(wide, high, 0));
            if (count == 3) { TextView t = Ui.text(this, NAMES[i], 13.5f, Ui.Type.medium, 0xFFFFFFFF); t.setGravity(Gravity.CENTER); one.addView(t, Ui.top(t, 8)); }
            q = Ui.lp(-2, -2, 0);
            if (i > 0) q.leftMargin = Ui.dp(10);
            row.addView(one, q);
        }
        FrameLayout hold = new FrameLayout(this);
        hold.addView(row, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        q = Ui.lp(-1, 0, 1); q.topMargin = Ui.dp(16);
        c.addView(hold, q);

        Ui.Seg tabs = new Ui.Seg(this, TABS, 0, i -> { tab = i; fill(); });
        tabs.dark = true;
        c.addView(tabs, Ui.top(tabs, 14));
        FrameLayout f = new FrameLayout(this);
        body = Ui.col(this);
        body.setGravity(Gravity.CENTER_VERTICAL);
        f.addView(body, new FrameLayout.LayoutParams(-1, -1));
        body.setPadding(0, Ui.dp(6), 0, 0);
        c.addView(f, Ui.lp(-1, Ui.dp(172), 0));

        if (count == 1) {
            Ui.Seg where = new Ui.Seg(this, new String[]{"Home + lock screen", "Only home screen"}, 0, v -> onlyHome = v == 1);
            where.dark = true;
            c.addView(where, Ui.top(where, 12));
        }
        set = Ui.button(this, "Set wallpaper", true, this::apply);
        set.setMinimumHeight(Ui.dp(54));
        // The button stays in reach on every screen; on a small one the options scroll above it.
        FrameLayout.LayoutParams a = new FrameLayout.LayoutParams(-1, -1), z = new FrameLayout.LayoutParams(-1, Ui.dp(54), Gravity.BOTTOM);
        a.bottomMargin = Ui.dp(12 + 54 + 28); z.setMargins(Ui.dp(16), 0, Ui.dp(16), Ui.dp(28));
        root.addView(page, a);
        root.addView(set, z);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            int low = Math.max(Ui.dp(28), i.getSystemWindowInsetBottom() + Ui.dp(10));
            if (z.bottomMargin != low) { z.bottomMargin = low; a.bottomMargin = low + Ui.dp(12 + 54); root.post(root::requestLayout); }
            return i;
        });
        setContentView(root);
        MainActivity.edge(this);
        maker = new Build3D(this, t -> h.post(() -> { if (!gone && making >= 0) phone(making).say(t); }));
        fill();
        push();
    }

    /** The whole screen, its bars included. */
    @SuppressWarnings("deprecation")
    private int root(android.util.DisplayMetrics m) { android.util.DisplayMetrics r = new android.util.DisplayMetrics(); getWindowManager().getDefaultDisplay().getRealMetrics(r); return Math.max(r.heightPixels, m.heightPixels); }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putString(LOOK, k.json()); b.putInt(COUNT, count); b.putInt("slot", slot); }
    @Override protected void onStart() { super.onStart(); for (Phone p : phones) p.live.stage.visible(true); }
    @Override protected void onStop() { super.onStop(); for (Phone p : phones) p.live.stage.visible(false); }
    @Override protected void onDestroy() {
        gone = true; maker.stop = true;
        for (Phone p : phones) p.live.stage.close();
        io.execute(Layers::close);
        io.shutdown(); soft.shutdownNow();
        super.onDestroy();
    }
    @SuppressWarnings("deprecation")
    @SuppressLint("MissingSuperCall")
    @Override public void onBackPressed() { if (use != null && use.close()) use = null; else finish(); }

    /** Any photo chosen so far, the lock screen's before the others. */
    private String first() { for (int i : new int[]{Look.LOCK, Look.AOD, Look.HOME}) if (!k.pack[i].isEmpty()) return k.pack[i]; return ""; }

    private void push() {
        for (Phone p : phones) p.show();
        set.setAlpha(first().isEmpty() || making >= 0 ? .4f : 1);
    }

    // ---------------------------------------------------------------- the phones

    /** One small phone, alive. A tap chooses its photo, a drag moves the clock. */
    private final class Phone extends FrameLayout {
        final int scene;
        final Live.Tex live;
        private final ImageView wait;
        private final LinearLayout ask;
        private final TextView note, change, clock;
        private final View busy;
        private float x0, y0, x, y;
        private boolean drag;
        private final int slop = ViewConfiguration.get(Maker.this).getScaledTouchSlop();

        Phone(int scene) {
            super(Maker.this);
            this.scene = scene;
            setBackgroundColor(0xFF0B0A10);
            Ui.round(this, 26);
            live = new Live.Tex(Maker.this);
            live.stage.scene(scene, false);
            addView(live, new LayoutParams(-1, -1));
            wait = new ImageView(Maker.this);
            wait.setScaleType(ImageView.ScaleType.CENTER_CROP);
            wait.setVisibility(GONE);
            addView(wait, new LayoutParams(-1, -1));
            busy = new Photo.Pulse(Maker.this);
            busy.setClickable(false);
            busy.setVisibility(GONE);
            addView(busy, new LayoutParams(-1, -1));
            // The phone draws this one itself; it only shows where it will be.
            clock = Ui.text(Maker.this, "", count == 3 ? 24 : 40, Fonts.face(Maker.this, "inter", 300), 0xE6FFFFFF);
            clock.setShadowLayer(10, 0, 1, 0x66000000);
            LayoutParams p = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            p.topMargin = Ui.dp(count == 3 ? 26 : 44);
            addView(clock, p);
            ask = Ui.col(Maker.this);
            ask.setGravity(Gravity.CENTER);
            Dock.Icon i = new Dock.Icon(Maker.this, 3);
            i.col = 0xFFFFFFFF;
            ask.addView(i, Ui.lp(Ui.dp(34), Ui.dp(34), 0));
            TextView t = Ui.text(Maker.this, count == 3 ? "Photo" : "Choose a photo", count == 3 ? 14 : 16, Ui.Type.medium, 0xE6FFFFFF);
            t.setGravity(Gravity.CENTER);
            ask.addView(t, Ui.top(t, 10));
            addView(ask, new LayoutParams(-1, -1));
            note = Ui.text(Maker.this, "", count == 3 ? 11.5f : 14, Ui.Type.medium, 0xFFFFFFFF);
            note.setGravity(Gravity.CENTER);
            note.setPadding(Ui.dp(8), 0, Ui.dp(8), Ui.dp(18));
            note.setShadowLayer(8, 0, 1, 0xCC000000);
            addView(note, new LayoutParams(-1, -2, Gravity.BOTTOM));
            change = Ui.text(Maker.this, "Change", 12.5f, Ui.Type.medium, 0xFFFFFFFF);
            change.setPadding(Ui.dp(12), Ui.dp(7), Ui.dp(12), Ui.dp(7));
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setCornerRadius(Ui.dp(16)); g.setColor(0x8C000000);
            change.setBackground(g);
            p = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            p.bottomMargin = Ui.dp(12);
            addView(change, p);
            View line = new View(Maker.this);
            g = new android.graphics.drawable.GradientDrawable();
            g.setCornerRadius(Ui.dp(26)); g.setStroke(Ui.dp(1.5f), 0x4DFFFFFF);
            line.setBackground(g);
            addView(line, new LayoutParams(-1, -1));
            setContentDescription(count == 3 ? "Photo for " + NAMES[scene] : "Choose a photo");
            setClickable(true);
            setOnClickListener(v -> pick(scene));
        }

        void show() {
            boolean has = !k.pack[scene].isEmpty(), mine = making == scene;
            ask.setVisibility(has || mine ? GONE : VISIBLE);
            change.setVisibility(has && !mine ? VISIBLE : GONE);
            busy.setVisibility(mine ? VISIBLE : GONE);
            note.setVisibility(mine ? VISIBLE : GONE);
            boolean phones = scene == Look.LOCK && has && !mine;
            clock.setVisibility(phones ? VISIBLE : GONE);
            if (phones) { Calendar n = Calendar.getInstance(); clock.setText(String.format(java.util.Locale.US, "%d:%02d", android.text.format.DateFormat.is24HourFormat(Maker.this) ? n.get(Calendar.HOUR_OF_DAY) : (n.get(Calendar.HOUR) + 11) % 12 + 1, n.get(Calendar.MINUTE))); }
            if (has && !mine) {
                live.stage.look(k);
                live.stage.refresh();
                if (wait.getVisibility() == VISIBLE) wait.animate().alpha(0).setStartDelay(260).setDuration(320).withEndAction(() -> { wait.setVisibility(GONE); wait.setImageBitmap(null); }).start();
            }
        }

        void say(String s) { note.setText(s); }

        void shot(Bitmap b) { wait.animate().cancel(); wait.setImageBitmap(b); wait.setAlpha(1f); wait.setVisibility(VISIBLE); }

        void clear() { wait.animate().cancel(); wait.setVisibility(GONE); wait.setImageBitmap(null); }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) { return true; }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (k.pack[scene].isEmpty() || making >= 0) return super.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = x = e.getX(); y0 = y = e.getY(); drag = false; getParent().requestDisallowInterceptTouchEvent(true); return true;
                case MotionEvent.ACTION_MOVE:
                    if (!drag && Math.hypot(e.getX() - x0, e.getY() - y0) > slop) { drag = true; getParent().requestDisallowInterceptTouchEvent(true); x = e.getX(); y = e.getY(); }
                    if (drag) {
                        k.x = Math.max(.05f, Math.min(.95f, k.x + (e.getX() - x) / getWidth()));
                        k.y = Math.max(.06f, Math.min(.92f, k.y + (e.getY() - y) / getHeight()));
                        x = e.getX(); y = e.getY(); moved = true;
                        push();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!drag) { Ui.tap(this); performClick(); }
                    else { if (Math.abs(k.x - .5f) < .03f) { k.x = .5f; push(); } if (tab == 2) fill(); }
                    return true;
                default: return true;
            }
        }
        @Override public boolean performClick() { return super.performClick(); }
    }

    // ---------------------------------------------------------------- photos

    private int slot;

    @SuppressWarnings("deprecation")
    private void pick(int scene) {
        if (making >= 0) return;
        slot = scene;
        Intent i = Build.VERSION.SDK_INT >= 33 ? new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*") : new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(i, 1 + scene); }
        catch (RuntimeException e) {
            try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 1 + scene); }
            catch (RuntimeException x) { toast("No photo app was found on this phone"); }
        }
    }

    private void toast(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show(); }

    @SuppressWarnings("deprecation")
    @Override protected void onActivityResult(int r, int res, Intent d) {
        super.onActivityResult(r, res, d);
        if (r == Use.CODE) { Use.result(this); return; }
        if (res != RESULT_OK || d == null) return;
        if (r == MORE) { k = Look.from(d.getStringExtra(Studio.LOOK)); styled = moved = true; fill(); push(); return; }
        if (r == FRAME) { java.util.ArrayList<String> p = d.getStringArrayListExtra(Photo.PACKS); if (d.getData() != null) source[slot] = d.getData(); if (p != null && !p.isEmpty()) arrived(slot, p.get(0)); return; }
        if (r >= 1 && r <= 3 && d.getData() != null) build(r - 1, d.getData());
    }

    private void build(int scene, Uri u) {
        if (making >= 0) return;
        making = scene;
        Phone p = phone(scene);
        phones(true);
        p.say("Opening");
        push();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        io.execute(() -> {
            Bitmap b = Photo.load(this, u);
            if (b != null) { Bitmap quick = small(b); h.post(() -> { if (!gone) p.shot(quick); }); }
            Build3D.Made m = b == null || gone ? null : maker.make(b, false, s -> { Bitmap q = small(s); h.post(() -> { if (!gone) p.shot(q); }); });
            if (m != null && m.shot != null) m.shot.recycle();
            h.post(() -> {
                if (gone) return;
                making = -1;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                phones(false);
                if (m == null) { p.clear(); push(); toast(b == null ? "This photo could not be opened. Try another one." : "This photo did not work. Try another one."); return; }
                source[scene] = u;
                arrived(scene, m.id);
            });
        });
    }

    private void phones(boolean busy) { for (Phone p : phones) p.setEnabled(!busy); }
    private Phone phone(int scene) { return phones[count == 3 ? scene : 0]; }

    private static Bitmap small(Bitmap b) { int w = 360; return Bitmap.createScaledBitmap(b, w, Math.max(1, Math.round(w * b.getHeight() / (float) b.getWidth())), true); }

    /** A photo is ready. The clock is arranged so that it suits every photo chosen so far. */
    private void arrived(int scene, String id) {
        if (count == 3) k.pack[scene] = id; else k.pack = new String[]{id, id, id};
        boolean style = !styled, fit = !moved;
        Look base = k.copy();
        String was = base.json();
        soft.execute(() -> {
            Look l = base;
            Bitmap t = Catalog.thumb(getApplicationContext(), any(base));
            if (style) {
                int[] pal = Poster.colours(t);
                Look good = null;
                for (int i : new int[]{0, 2, 5, 1}) {
                    Look x = base.copy();
                    float got = Poster.apply(getApplicationContext(), x, i, pal);
                    x.back = 0; x.tilt = base.tilt;
                    if (good == null || got > .05f) good = x;
                    if (got > .05f) break;
                }
                l = good;
            } else if (fit) { l.depth = 0; Poster.fit(getApplicationContext(), l); }
            Look n = l;
            h.post(() -> {
                if (gone) return;
                // A font, a colour or a place chosen while this ran is the user's own: it stays.
                Look z = k.copy(), y = Look.from(was);
                z.pack = y.pack; z.fx = y.fx; z.live = y.live;
                if (!z.json().equals(y.json())) { Glass.look(this, t, true); push(); return; }
                // Photos and choices that arrived in the meantime stay.
                n.pack = k.pack.clone(); n.fx = k.fx; n.live = k.live;
                k = n;
                fontX = -1;
                Glass.look(this, t, true);
                fill(); push();
            });
        });
    }

    private static String any(Look l) { for (int i : new int[]{Look.LOCK, Look.AOD, Look.HOME}) if (!l.pack[i].isEmpty()) return l.pack[i]; return ""; }

    // ---------------------------------------------------------------- the clock

    private void fill() {
        body.removeAllViews();
        switch (tab) { case 0: fonts(); break; case 1: size(); break; case 2: place(); break; case 3: colour(); break; default: effect(); }
    }

    private LinearLayout strip(String title, int top) {
        if (title != null) { TextView t = Ui.text(this, title, 13.5f, Ui.Type.medium, Ui.Skin.ink(.78f)); t.setPadding(Ui.dp(4), 0, 0, 0); body.addView(t, Ui.top(t, top)); }
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.setHorizontalScrollBarEnabled(false);
        s.setHorizontalFadingEdgeEnabled(true); s.setFadingEdgeLength(Ui.dp(26));
        LinearLayout r = Ui.row(this);
        s.addView(r);
        body.addView(s, Ui.top(s, title == null ? top : 4));
        return r;
    }

    /** What drifts behind the subject, or nothing at all. */
    private void effect() {
        View t = MainActivity.toggle(this, "Live effect", "Moves behind the subject", k.live, v -> { k.live = v; if (v && k.fx == 0) k.fx = 1; push(); h.postDelayed(() -> { if (tab == 4) fill(); }, 420); });
        body.addView(t, Ui.top(t, 0));
        if (Motion.possible(this)) {
            View d = MainActivity.toggle(this, "Spatial", "Moves in 3D as you tilt the phone", P.spatial(), v -> { P.set(P.SPATIAL, v); push(); BloomWallpaper.changed(); });
            body.addView(d, Ui.top(d, 2));
        }
        if (!k.live) return;
        LinearLayout r = strip(null, 6);
        for (int i = 1; i < Look.FX.length; i++) { int x = i; LinearLayout.LayoutParams p = Ui.lp(-2, -2, 0); p.rightMargin = Ui.dp(8); r.addView(Ui.chip(this, Look.FX[i], i == k.fx, () -> { k.fx = x; push(); fill(); }), p); }
    }

    private int fontX = -1;

    private void fonts() {
        LinearLayout r = strip(null, 0);
        HorizontalScrollView s = (HorizontalScrollView) r.getParent();
        String[] t = ClockArt.time(this, k, null);
        for (Fonts.F f : Fonts.ALL) {
            boolean on = f.id.equals(k.font);
            LinearLayout c = Ui.col(this);
            c.setGravity(Gravity.CENTER);
            TextView a = Ui.text(this, t[0] + ":" + t[1], 26, Fonts.face(this, f.id, 600), on ? Ui.Skin.s.onAccent : 0xFFFFFFFF), n = Ui.text(this, f.name, 12, Ui.Type.medium, on ? Ui.Skin.s.onAccent : Ui.Skin.ink(.78f));
            a.setGravity(Gravity.CENTER); a.setMaxLines(1); n.setGravity(Gravity.CENTER); n.setMaxLines(1);
            float w = a.getPaint().measureText(a.getText().toString());
            if (w > Ui.dp(88)) a.setTextSize(26f * Ui.dp(88) / w);
            c.addView(a, Ui.lp(-1, Ui.dp(50), 0)); c.addView(n);
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setCornerRadius(Ui.dp(22)); d.setColor(0x26FFFFFF);
            c.setBackground(on ? new Ui.Lit(Ui.dp(22)) : d);
            c.setContentDescription(f.name); c.setSelected(on);
            c.setOnClickListener(v -> { Ui.tap(v); k.font = f.id; styled = true; fontX = s.getScrollX(); push(); fill(); });
            Ui.squish(c);
            LinearLayout.LayoutParams p = Ui.lp(Ui.dp(100), Ui.dp(96), 0);
            p.rightMargin = Ui.dp(8);
            r.addView(c, p);
        }
        glass();
        s.post(() -> {
            // A font chosen for the user is brought into view.
            for (int i = 0; fontX < 0 && i < Fonts.ALL.length; i++) if (Fonts.ALL[i].id.equals(k.font)) { s.scrollTo(Math.max(0, i * Ui.dp(108) - Ui.dp(108)), 0); return; }
            s.scrollTo(fontX, 0);
        });
    }

    /** Any font can be liquid glass; the slider runs from perfectly clear to frosted. */
    private void glass() {
        LinearLayout r = Ui.row(this);
        boolean on = k.material == 1;
        r.addView(Ui.chip(this, "Liquid Glass", on, () -> { k.material = on ? 0 : 1; styled = true; push(); keepScroll(); }));
        if (on) {
            TextView a = Ui.text(this, "Clear", 13, Ui.Type.medium, Ui.Skin.ink(.86f)), b = Ui.text(this, "Frosted", 13, Ui.Type.medium, Ui.Skin.ink(.86f));
            LinearLayout.LayoutParams p = Ui.lp(-2, -2, 0); p.leftMargin = Ui.dp(12);
            r.addView(a, p);
            LinearLayout.LayoutParams m = Ui.lp(0, -2, 1); m.leftMargin = m.rightMargin = Ui.dp(10);
            r.addView(new Ui.Slide(this, "Clear to frosted", 0, 100, Math.round(k.glass * 100), v -> { k.glass = v / 100f; styled = true; push(); }), m);
            r.addView(b);
        }
        body.addView(r, Ui.top(r, 10));
    }

    private void size() {
        LinearLayout r = Ui.row(this);
        r.addView(Ui.text(this, "A", 15, Ui.Type.bold, Ui.Skin.ink(.86f)));
        LinearLayout.LayoutParams p = Ui.lp(0, -2, 1);
        p.leftMargin = p.rightMargin = Ui.dp(12);
        r.addView(new Ui.Slide(this, "Clock size", 25, 160, Math.round(k.size * 100), v -> { k.size = v / 100f; styled = moved = true; push(); }), p);
        r.addView(Ui.text(this, "A", 28, Ui.Type.bold, Ui.Skin.ink(.86f)));
        body.addView(r, Ui.top(r, 0));
    }

    private void place() {
        int y = k.y < .34f ? 0 : k.y < .62f ? 1 : 2, x = k.x < .4f ? 0 : k.x < .6f ? 1 : 2;
        View a = new Ui.Seg(this, new String[]{"Top", "Middle", "Bottom"}, y, v -> { k.y = new float[]{.2f, .47f, .78f}[v]; placed(); }), b = new Ui.Seg(this, new String[]{"Left", "Centre", "Right"}, x, v -> { k.x = new float[]{.26f, .5f, .74f}[v]; placed(); });
        body.addView(a, Ui.top(a, 0));
        body.addView(b, Ui.top(b, 6));
        LinearLayout r = Ui.row(this);
        r.setGravity(Gravity.CENTER);
        r.addView(Ui.chip(this, "Best place", false, () -> { if (first().isEmpty()) return; moved = false; styled = true; arrived(count == 3 ? scene() : Look.LOCK, first()); }));
        if (source[slot] != null) {
            LinearLayout.LayoutParams p = Ui.lp(-2, -2, 0); p.leftMargin = Ui.dp(8);
            r.addView(Ui.chip(this, "Move the photo", false, this::frame), p);
        }
        body.addView(r, Ui.top(r, 8));
    }

    private int scene() { for (int i : new int[]{Look.LOCK, Look.AOD, Look.HOME}) if (!k.pack[i].isEmpty()) return i; return Look.LOCK; }

    private void placed() { moved = true; push(); }

    @SuppressWarnings("deprecation")
    private void frame() { startActivityForResult(new Intent(this, Photo.class).putExtra(Photo.COUNT, 1).setData(source[slot]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), FRAME); }

    private void colour() {
        LinearLayout r = strip("Clock", 0), b = strip("Behind", 6);
        for (int[] c : Studio.PAIRS) r.addView(new Ui.Swatch(this, c[0], c[1], c[0] == k.c1 && c[1] == k.c2, "Clock colour", () -> ink(c[0], c[1])));
        b.addView(new Ui.Swatch(this, 0xFFB7E0FF, 0xFF4C7A3F, k.back == 0, "The photo as it is", () -> back(0, k.b1, k.b2)));
        b.addView(new Ui.Swatch(this, 0xFFD0D0D0, 0xFF303030, k.back == 1, "Photo in black and white", () -> back(1, k.b1, k.b2)));
        for (int[] c : Studio.BACKS) b.addView(new Ui.Swatch(this, c[0], c[1], k.back == 5 && c[0] == k.b1 && c[1] == k.b2, "Colour behind the subject", () -> back(5, c[0], c[1])));
        String id = first();
        if (!id.isEmpty()) soft.execute(() -> { int[] c = Poster.colours(Catalog.thumb(getApplicationContext(), id)); h.post(() -> { if (r.getParent() == null || !r.isAttachedToWindow()) return; for (int i = 0; i < c.length; i++) { int x = c[i], y = c[(i + 1) % c.length]; r.addView(new Ui.Swatch(this, x, y, x == k.c1 && y == k.c2, "From the photo", () -> ink(x, y)), i); } }); });
    }

    private void ink(int a, int b) { k.c1 = a; k.c2 = b; styled = true; push(); keepScroll(); }
    private void back(int kind, int a, int b) { k.back = kind; k.b1 = a; k.b2 = b; styled = true; push(); keepScroll(); }

    /** Marks the new choice without losing the place in the row. */
    private void keepScroll() {
        int[] x = {0, 0};
        int n = 0;
        for (int i = 0; i < body.getChildCount(); i++) if (body.getChildAt(i) instanceof HorizontalScrollView) x[n++] = body.getChildAt(i).getScrollX();
        fill();
        n = 0;
        for (int i = 0; i < body.getChildCount(); i++) if (body.getChildAt(i) instanceof HorizontalScrollView) { View s = body.getChildAt(i); int to = x[n++]; s.post(() -> s.scrollTo(to, 0)); }
    }

    // ---------------------------------------------------------------- done

    @SuppressWarnings("deprecation")
    private void more() {
        if (making >= 0) { toast("One moment, your photo is almost ready"); return; }
        if (first().isEmpty()) { toast("Choose a photo first"); return; }
        startActivityForResult(new Intent(this, Studio.class).putExtra(Studio.LOOK, filled().json()), MORE);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    /** A scene left empty takes one of the other photos. */
    private Look filled() { Look l = k.copy(); String f = first(); for (int i = 0; i < 3; i++) if (l.pack[i].isEmpty()) l.pack[i] = f; return l; }

    private void apply() {
        if (making >= 0) return;
        if (first().isEmpty()) { toast("Choose a photo first"); return; }
        Look l = filled();
        // One design keeps one name, so trying again never saves it twice.
        if (l.id == null || !l.id.startsWith("m_")) { l.id = "m_" + Long.toString(System.currentTimeMillis(), 36); if (l.name == null || l.name.isEmpty()) l.name = "My Bloom"; }
        k.id = l.id;
        k.name = l.name;
        use = new Use(this, root, l);
        if (count == 3) use.everywhere(); else use.wallpaper(onlyHome);
    }
}
