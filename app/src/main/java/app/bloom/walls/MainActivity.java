package app.bloom.walls;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** One wallpaper at a time, alive and full screen. Swipe for the next. Create and Settings lie one tap away. */
public class MainActivity extends Activity {
    static final String PAGE = "page";
    private static final int BROWSE = 3;

    private FrameLayout root, holder;
    private Glass.Wall wall;
    private Live.Surf live;
    private LinearLayout home;
    private TextView name, count, hint, effect;
    private Ui.Toggle onOff, deep;
    private Ui.Round love;
    private Dock dock;
    private View fade;
    private Use use;
    private Update.Box update;
    private int page, at, scene = Look.HOME;
    private boolean started, opening;
    private final List<Look> looks = new ArrayList<>();
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> pics = new LruCache<String, Bitmap>(48 << 20) { @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); } };

    @SuppressWarnings("deprecation")
    static void edge(Activity a) {
        android.view.Window w = a.getWindow();
        w.setStatusBarColor(0); w.setNavigationBarColor(0);
        if (Build.VERSION.SDK_INT >= 29) { w.setNavigationBarContrastEnforced(false); }
        if (Build.VERSION.SDK_INT >= 28) { android.view.WindowManager.LayoutParams p = w.getAttributes(); p.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES; w.setAttributes(p); }
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        for (Catalog.Item i : Catalog.all()) looks.add(i.look);
        String used = P.look().id;
        for (int i = 0; i < looks.size(); i++) if (looks.get(i).id.equals(used)) at = i;
        if (b != null) at = Math.min(looks.size() - 1, b.getInt("at"));

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        live = new Live.Surf(this);
        root.addView(live, new FrameLayout.LayoutParams(-1, -1));
        live.setOnTouchListener(new Hands());
        live.setContentDescription("Wallpaper. Swipe for the next one.");

        home = Ui.col(this);
        home.setPadding(Ui.dp(24), Ui.dp(110), Ui.dp(20), Ui.dp(118));
        home.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xD9000000, 0x8C000000, 0x00000000}));
        LinearLayout r = Ui.row(this), t = Ui.row(this);
        name = Ui.text(this, "", 28, Ui.Type.bold, 0xFFFFFFFF);
        name.setMaxLines(1); name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        count = Ui.text(this, "", 14, Ui.Type.medium, 0xB8FFFFFF);
        t.addView(name, Ui.lp(0, -2, 1)); t.addView(count);
        love = new Ui.Round(this, 8, "Add to favourites", () -> { Look l = looks.get(at); boolean on = !Catalog.liked(l.id); Catalog.like(l.id, on); heart(); say(on ? "Added to favourites" : "Removed from favourites"); });
        r.addView(love);
        Ui.Pane all = Ui.button(this, "Browse", false, () -> go(BROWSE));
        all.rad = 27; all.setMinimumHeight(Ui.dp(54)); all.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        LinearLayout.LayoutParams w = Ui.lp(0, -2, 1); w.leftMargin = w.rightMargin = Ui.dp(10);
        r.addView(all, w);
        r.addView(new Ui.Round(this, 6, "Edit", () -> open(looks.get(at))));
        Ui.Pane go = Ui.button(this, "Use", true, () -> use = new Use(this, root, looks.get(at).copy()).ask());
        go.rad = 27; go.setMinimumHeight(Ui.dp(54)); go.setMinimumWidth(Ui.dp(98));
        LinearLayout.LayoutParams q = Ui.lp(-2, -2, 0); q.leftMargin = Ui.dp(10);
        r.addView(go, q);
        LinearLayout e = Ui.row(this);
        effect = Ui.text(this, "", 13, Ui.Type.medium, 0xCCFFFFFF);
        onOff = new Ui.Toggle(this, true, false, "Live effect", this::live);
        e.addView(sw("Live effect", effect, onOff), Ui.lp(0, -2, 1));
        deep = new Ui.Toggle(this, P.spatial(), false, "Spatial", this::spatial);
        if (Motion.possible(this)) {
            LinearLayout.LayoutParams g = Ui.lp(0, -2, 1); g.leftMargin = Ui.dp(18);
            e.addView(sw("Spatial", Ui.text(this, "3D on tilt", 13, Ui.Type.medium, 0xCCFFFFFF), deep), g);
        }
        home.addView(e);
        home.addView(t, Ui.top(t, 14));
        home.addView(r, Ui.top(r, 14));
        root.addView(home, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        hint = Ui.text(this, "", 14, Ui.Type.medium, 0xFFFFFFFF);
        hint.setGravity(Gravity.CENTER); hint.setAlpha(0);
        hint.setShadowLayer(14, 0, 1, 0xCC000000);
        FrameLayout.LayoutParams f = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        f.bottomMargin = Ui.dp(318);
        root.addView(hint, f);

        wall = new Glass.Wall(this);
        wall.setVisibility(View.GONE); wall.setClickable(true);
        root.addView(wall, new FrameLayout.LayoutParams(-1, -1));
        holder = new FrameLayout(this);
        root.addView(holder, new FrameLayout.LayoutParams(-1, -1));

        fade = new View(this);
        fade.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xF2000000, 0xB3000000, 0x00000000}));
        fade.setVisibility(View.GONE);
        root.addView(fade, new FrameLayout.LayoutParams(-1, Ui.dp(130), Gravity.BOTTOM));

        dock = new Dock(this, this::go);
        f = new FrameLayout.LayoutParams(Math.min(Ui.dp(292), getResources().getDisplayMetrics().widthPixels - Ui.dp(40)), Ui.dp(62), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        f.bottomMargin = Ui.dp(32);
        root.addView(dock, f);
        setContentView(root);
        Catalog.saved = fresh;
        edge(this);

        live.stage.scene(scene, false);
        int to = getIntent().getIntExtra(PAGE, b == null ? 0 : b.getInt(PAGE));
        boolean play = b == null && !getIntent().hasExtra(PAGE) && P.b(P.INTRO, true);
        show(false, false);
        if (play) play(); else { live.stage.look(looks.get(at)); if (to > 0) go(to); }
        AodService.sync(this);
        Update.schedule(this);
        if (P.b(P.UPDATES, true)) Update.check(ok -> news(getIntent().getBooleanExtra(Update.SHOW, false)));
    }

    /** The popup waits until the opening has finished and nothing else is open. */
    private void news(boolean now) {
        if (isDestroyed() || update != null && update.open()) return;
        if (opening || use != null && use.open()) { h.postDelayed(() -> news(now), 900); return; }
        if (started) update = Update.show(this, root, now);
    }

    // ---------------------------------------------------------------- opening

    private Runnable skip;

    /** The flower opens over the wallpaper, which is already alive behind it. */
    private void play() {
        opening = true;
        String own = P.s(P.INTRO_PHOTO, "");
        live.stage.bare = true;
        live.stage.scene(Look.HOME, false);
        live.stage.look(own.isEmpty() ? looks.get(at) : Look.of(own));
        home.setAlpha(0); dock.setAlpha(0); dock.setTranslationY(Ui.dp(70)); home.setTranslationY(Ui.dp(30));
        Opening[] o = new Opening[1];
        Runnable enter = () -> {
            if (isDestroyed()) return;
            if (!own.isEmpty()) live.stage.look(looks.get(at));
            live.stage.bare = false;
            live.stage.scene(scene, true);
            home.animate().alpha(1).translationY(0).setStartDelay(180).setDuration(560).setInterpolator(Ui.EASE).start();
            dock.animate().alpha(1).translationY(0).setStartDelay(260).setDuration(640).setInterpolator(Ui.EASE).withEndAction(dock::invalidate).start();
            opening = false;
            if (!P.b("swiped", false)) h.postDelayed(() -> say("Swipe for more"), 1200);
        };
        // The user's own opening photo gets a moment to itself first.
        o[0] = new Opening(this, () -> { if (own.isEmpty()) enter.run(); }, () -> { root.removeView(o[0]); if (!own.isEmpty()) h.postDelayed(enter, 900); });
        root.addView(o[0], new FrameLayout.LayoutParams(-1, -1));
        skip = o[0]::skip;
        o[0].setOnClickListener(x -> skip.run());
        live.stage.onReady = o[0]::ready;
    }

    // ---------------------------------------------------------------- home

    private void show(boolean move, boolean right) {
        if (looks.isEmpty()) return;
        Look l = looks.get(at);
        name.setText(l.name);
        count.setText((at + 1) + " / " + looks.size());
        heart();
        effect.setText(Look.FX[l.fx]);
        onOff.flip(l.live, false);
        deep.flip(P.spatial(), false);
        if (move) live.stage.look(l, right);
        if (roomy == null) roomy = !((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).isLowRamDevice();
        int n = looks.size();
        if (roomy && n > 2) live.stage.near(looks.get((at + 1) % n).pack[scene], looks.get((at + n - 1) % n).pack[scene]);
        io.execute(() -> { Bitmap b = Catalog.thumb(getApplicationContext(), l.pack[Look.LOCK]); h.post(() -> { if (looks.get(at) != l || isDestroyed()) return;
            if (b != null) pics.put("#wall", b);
            Glass.look(this, b, move);
            // Everything already on the page takes the new colours too.
            if (themed != Theme.id()) { boolean first = themed < 0; themed = Theme.id(); dock.invalidate(); wall.invalidate(); if (!first) tint(); if (page > 0) refill(); }
        }); });
        if (move) { name.setAlpha(0); name.setTranslationX(Ui.dp(right ? 26 : -26)); name.animate().alpha(1).translationX(0).setDuration(480).setInterpolator(Ui.EASE).start(); }
    }

    private void heart() { boolean on = Catalog.liked(looks.get(at).id); love.fill(on, on ? "Remove from favourites" : "Add to favourites"); }

    /** One switch above Use: its name, what it does now, and the switch itself. */
    private LinearLayout sw(String s, TextView what, Ui.Toggle t) {
        LinearLayout r = Ui.row(this), c = Ui.col(this);
        TextView n = Ui.text(this, s, 15, Ui.Type.medium, 0xFFFFFFFF);
        for (TextView x : new TextView[]{n, what}) { x.setMaxLines(1); x.setShadowLayer(12, 0, 1, 0x99000000); c.addView(x); }
        r.addView(c, Ui.lp(0, -2, 1));
        r.addView(t);
        r.setOnClickListener(v -> t.performClick());
        return r;
    }

    /** Whether every wallpaper moves in depth with the phone, on the home and the lock screen. */
    private void spatial(boolean on) {
        P.set(P.SPATIAL, on);
        live.stage.look(looks.get(at));
        BloomWallpaper.changed();
        say(on ? "Tilt your phone" : "Spatial off");
    }

    /** The switch for the live effect. The wallpaper in use follows at once. */
    private void live(boolean on) {
        Look l = looks.get(at);
        l.live = on;
        P.set("live_" + l.id, on);
        live.stage.look(l);
        Look now = P.look();
        if (!P.s(P.LOOK, "").isEmpty() && now.id.equals(l.id)) { now.live = on; if (on && now.fx == 0) now.fx = l.fx; P.set(P.LOOK, now.json()); BloomWallpaper.changed(); }
        say(on ? "Live effect on" : "Live effect off");
    }

    private void tint() { for (int i = 0; i < home.getChildCount(); i++) home.getChildAt(i).invalidate(); }

    private void step(int d) {
        if (opening || looks.size() < 2) return;
        at = (at + d + looks.size()) % looks.size();
        if (!P.b("swiped", false)) P.set("swiped", true);
        Ui.tap(live);
        show(true, d > 0);
    }

    private void say(String s) {
        hint.setText(s);
        hint.animate().cancel();
        hint.animate().alpha(1).setStartDelay(0).setDuration(180).withEndAction(() -> hint.animate().alpha(0).setStartDelay(1100).setDuration(400).start()).start();
    }

    /** Sideways brings the next wallpaper; a tap shows the same one on lock, home and always-on. */
    private final class Hands implements View.OnTouchListener {
        private float x0, y0;
        private VelocityTracker v;
        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouch(View w, MotionEvent e) {
            if (v == null) v = VelocityTracker.obtain();
            v.addMovement(e);
            float dx = e.getX() - x0, dy = e.getY() - y0;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getX(); y0 = e.getY(); break;
                case MotionEvent.ACTION_MOVE: live.stage.push(dx / w.getWidth() * 2.4f, dy / w.getHeight() * 2); break;
                case MotionEvent.ACTION_UP:
                    v.computeCurrentVelocity(1000);
                    float s = v.getXVelocity();
                    if (Math.abs(dx) > Math.abs(dy) && (Math.abs(dx) > w.getWidth() * .22f || Math.abs(s) > 700 && Math.abs(dx) > Ui.dp(18))) step(dx < 0 ? 1 : -1);
                    else if (Math.hypot(dx, dy) < Ui.dp(10) && !opening) {
                        scene = scene == Look.HOME ? Look.AOD : scene == Look.AOD ? Look.LOCK : Look.HOME;
                        live.stage.scene(scene, true);
                        say(new String[]{"Always-on", "Lock screen", "Home screen"}[scene]);
                    }
                    // fall through
                case MotionEvent.ACTION_CANCEL: live.stage.push(0, 0); v.recycle(); v = null; break;
                default:
            }
            return true;
        }
    }

    // ---------------------------------------------------------------- pages

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); if (i.getBooleanExtra(Update.SHOW, false)) h.postDelayed(() -> news(true), 300); else if (Intent.ACTION_MAIN.equals(i.getAction()) && P.b(P.UPDATES, true)) Update.check(ok -> news(false)); if (i.hasExtra(PAGE)) go(i.getIntExtra(PAGE, 0)); }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt(PAGE, page); b.putInt("at", at); }
    @Override protected void onStart() { super.onStart(); started = true; live.stage.visible(page == 0); }
    @Override protected void onStop() { super.onStop(); started = false; live.stage.visible(false); }
    @Override protected void onResume() { super.onResume(); show(false, false); if (page == 1) refill(); }
    @Override protected void onDestroy() { if (Catalog.saved == fresh) Catalog.saved = null; live.close(); io.shutdownNow(); super.onDestroy(); }

    @SuppressWarnings("deprecation")
    @SuppressLint("MissingSuperCall")
    @Override public void onBackPressed() {
        if (update != null && update.back()) return;
        if (use != null && use.close()) { use = null; return; }
        if (opening) { skip.run(); return; }
        if (page != 0) go(0); else finish();
    }

    private void go(int k) {
        if (opening) { skip.run(); if (k == 0) return; }
        if (k == page && (k == 0 || holder.getChildCount() > 0)) return;
        page = k;
        dock.pick(k == BROWSE ? 0 : k, true);
        fade.setVisibility(k == 0 ? View.GONE : View.VISIBLE);
        wall.setVisibility(k == 0 ? View.GONE : View.VISIBLE);
        home.setVisibility(k == 0 ? View.VISIBLE : View.GONE);
        live.stage.visible(started && k == 0);
        if (k == 0) { holder.removeAllViews(); return; }
        View v = build();
        fill(v);
        rise(v);
    }

    private View build() { return page == 1 ? create() : page == BROWSE ? browse() : settings(); }

    /** A saved design has a new picture; the others keep theirs. */
    private final Runnable fresh = () -> { for (Look x : Catalog.mine()) pics.remove(x.id); if (page == 1 && started) refill(); };

    /** Builds the open page again where it stands. */
    private void refill() {
        View old = holder.getChildAt(0);
        int y = old == null ? 0 : old instanceof RecyclerView ? ((RecyclerView) old).computeVerticalScrollOffset() : old.getScrollY();
        View v = build();
        fill(v);
        if (y > 0) v.post(() -> v.scrollBy(0, y));
    }

    private void rise(View v) { v.setAlpha(0); v.setTranslationY(Ui.dp(26)); v.animate().alpha(1).translationY(0).setDuration(320).setInterpolator(Ui.EASE).withEndAction(Glass::touch).start(); }

    private void fill(View v) { holder.removeAllViews(); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -1); p.topMargin = bar(); holder.addView(v, p); }

    /** Pages scroll away under this line, so nothing runs through the phone's own clock and battery. */
    @android.annotation.SuppressLint({"DiscouragedApi", "InternalInsetResource"})
    private int bar() { int i = getResources().getIdentifier("status_bar_height", "dimen", "android"); return i > 0 ? Math.min(Ui.dp(56), getResources().getDimensionPixelSize(i)) : Ui.dp(24); }

    @SuppressWarnings("deprecation")
    private void open(Look l) { make(new Intent(this, Maker.class).putExtra(Maker.LOOK, l.json())); }
    @SuppressWarnings("deprecation")
    private void make(Intent i) { startActivity(i); overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out); }

    private static final class Hold extends RecyclerView.ViewHolder { Card c; Hold(View v) { super(v); if (v instanceof Card) c = (Card) v; } }

    /** The two ways to make a wallpaper and the always-on switch, with the user's own designs below. */
    private final class Cards extends RecyclerView.Adapter<Hold> {
        final List<Look> l;
        Cards(List<Look> l) { this.l = l; }
        @Override public int getItemCount() { return l.size() + 1; }
        @Override public int getItemViewType(int p) { return p == 0 ? 0 : 1; }
        @Override public Hold onCreateViewHolder(ViewGroup g, int t) {
            if (t == 1) return new Hold(new Card(MainActivity.this, false));
            View v = head(!l.isEmpty());
            v.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            Hold o = new Hold(v);
            o.setIsRecyclable(false);
            return o;
        }
        @Override public void onBindViewHolder(Hold o, int p) {
            if (o.c == null) return;
            Look k = l.get(p - 1);
            o.c.show(k);
            o.c.setOnClickListener(v -> { Ui.tap(v); open(k); });
            o.c.bin.setOnClickListener(v -> { Ui.tap(v); drop(k); });
        }
    }

    private RecyclerView.LayoutParams tile(int n) {
        int w = (getResources().getDisplayMetrics().widthPixels - Ui.dp(28)) / n - Ui.dp(n == 3 ? 8 : 12), g = Ui.dp(n == 3 ? 4 : 6);
        RecyclerView.LayoutParams p = new RecyclerView.LayoutParams(-1, (int) (w * (n == 3 ? 1.85f : 1.75f)));
        p.setMargins(g, g, g, g);
        return p;
    }

    private static void fit(ImageView i) {
        android.graphics.drawable.Drawable d = i.getDrawable();
        if (d == null || d.getIntrinsicWidth() <= 0 || i.getWidth() == 0) return;
        float w = d.getIntrinsicWidth(), z = Math.max(i.getWidth() / w, i.getHeight() / (float) d.getIntrinsicHeight());
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(z, z);
        m.postTranslate((i.getWidth() - w * z) / 2, 0);
        i.setImageMatrix(m);
    }

    private final class Card extends FrameLayout {
        private final ImageView i;
        private final TextView n;
        private final View bin;
        private String id;
        Card(Context c, boolean small) {
            super(c);
            setLayoutParams(tile(small ? 3 : 2));
            setBackgroundColor(0x1FFFFFFF);
            Ui.round(this, small ? 20 : 28);
            i = new ImageView(c);
            i.setScaleType(ImageView.ScaleType.MATRIX);
            // Full width, cut only at the foot: the clock and date stay whole.
            i.addOnLayoutChangeListener((v, l0, t0, r0, b0, l1, t1, r1, b1) -> fit(i));
            addView(i, new LayoutParams(-1, -1));
            LinearLayout t = Ui.col(c);
            t.setPadding(Ui.dp(small ? 10 : 14), Ui.dp(34), Ui.dp(small ? 8 : 14), Ui.dp(small ? 10 : 13));
            t.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xCC06040A, 0x0006040A}));
            n = Ui.text(c, "", small ? 12.5f : 15.5f, Ui.Type.bold, 0xFFFFFFFF);
            if (small) { n.setMaxLines(1); n.setEllipsize(android.text.TextUtils.TruncateAt.END); }
            t.addView(n);
            addView(t, new LayoutParams(-1, -2, Gravity.BOTTOM));
            bin = small ? new Ui.Heart(c) : new Ui.Round(c, 5, "Delete", () -> { });
            LayoutParams p = new LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            p.setMargins(0, Ui.dp(small ? 0 : 6), Ui.dp(small ? 0 : 6), 0);
            addView(bin, p);
            Ui.squish(this);
        }
        void show(Look k) {
            id = k.id;
            n.setText(k.name);
            setContentDescription(k.name);
            String key = id;
            Bitmap b = pics.get(key);
            i.setImageBitmap(b);
            fit(i);
            if (b != null) return;
            io.execute(() -> { Bitmap x = Catalog.card(getApplicationContext(), k); if (x == null) return; h.post(() -> { pics.put(key, x); if (key.equals(id)) { i.setAlpha(0f); i.setImageBitmap(x); fit(i); i.animate().alpha(1).setDuration(220).start(); } }); });
        }
    }

    // ---------------------------------------------------------------- browse

    private static final String ALL = "All", FAVOURITES = "Favourites", NEW = "New";
    private String group = ALL;

    /** Every wallpaper at a glance, three in a row. */
    private View browse() {
        RecyclerView g = new RecyclerView(this) {
            @Override protected float getTopFadingEdgeStrength() { return Math.min(1, computeVerticalScrollOffset() / (float) Ui.dp(24)); }
            @Override protected float getBottomFadingEdgeStrength() { return 0; }
        };
        g.setVerticalFadingEdgeEnabled(true);
        GridLayoutManager m = new GridLayoutManager(this, 3);
        m.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() { @Override public int getSpanSize(int p) { return p == 0 ? 3 : 1; } });
        g.setLayoutManager(m);
        g.setItemAnimator(null);
        g.setClipToPadding(false);
        g.setPadding(Ui.dp(14), 0, Ui.dp(14), Ui.dp(120));
        g.setAdapter(new Tiles());
        g.addOnScrollListener(new RecyclerView.OnScrollListener() { @Override public void onScrolled(RecyclerView r, int x, int y) { Glass.touch(); } });
        return g;
    }

    private List<Look> shown() {
        List<Look> l = new ArrayList<>();
        java.util.Set<String> f = Catalog.favs();
        for (Catalog.Item i : Catalog.all()) if (group.equals(ALL) || group.equals(FAVOURITES) && f.contains(i.look.id) || group.equals(NEW) && i.fresh || group.equals(i.cat)) l.add(i.look);
        return l;
    }

    private final class Tiles extends RecyclerView.Adapter<Hold> {
        private List<Look> l = shown();
        @Override public int getItemCount() { return l.size() + 1; }
        @Override public int getItemViewType(int p) { return p == 0 ? 0 : 1; }
        @Override public Hold onCreateViewHolder(ViewGroup g, int t) {
            if (t == 1) return new Hold(new Card(MainActivity.this, true));
            View v = head();
            v.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            Hold o = new Hold(v);
            o.setIsRecyclable(false);
            return o;
        }
        @Override public void onBindViewHolder(Hold o, int p) {
            if (o.c == null) return;
            Look k = l.get(p - 1);
            o.c.show(k);
            o.c.setOnClickListener(v -> { Ui.tap(v); at = Math.max(0, looks.indexOf(k)); go(0); live.stage.look(k); show(false, false); });
            Ui.Heart b = (Ui.Heart) o.c.bin;
            b.set(Catalog.liked(k.id), k.name);
            b.setOnClickListener(v -> { Ui.tap(v); boolean on = !Catalog.liked(k.id); Catalog.like(k.id, on); b.set(on, k.name); heart(); });
        }

        private View head() {
            LinearLayout c = Ui.col(MainActivity.this);
            c.setPadding(Ui.dp(6), Math.max(Ui.dp(14), Ui.dp(64) - bar()), Ui.dp(6), Ui.dp(8));
            c.addView(Ui.text(MainActivity.this, looks.size() + " wallpapers", 34, Ui.Type.bold, 0xFFFFFFFF));
            auto(pane(c, null));
            android.widget.HorizontalScrollView s = new android.widget.HorizontalScrollView(MainActivity.this);
            s.setHorizontalScrollBarEnabled(false); s.setHorizontalFadingEdgeEnabled(true); s.setFadingEdgeLength(Ui.dp(22));
            LinearLayout r = Ui.row(MainActivity.this);
            s.addView(r);
            c.addView(s, Ui.top(s, 16));
            TextView none = Ui.text(MainActivity.this, "Tap the heart on a wallpaper and it is kept here.", 15, Ui.Type.medium, Ui.Skin.ink(.8f));
            none.setGravity(Gravity.CENTER); none.setPadding(0, Ui.dp(40), 0, Ui.dp(40));
            c.addView(none);
            none.setVisibility(l.isEmpty() ? View.VISIBLE : View.GONE);
            groups(r, none);
            return c;
        }

        private void groups(LinearLayout r, TextView none) {
            r.removeAllViews();
            List<String> n = new ArrayList<>(java.util.Arrays.asList(ALL, FAVOURITES, NEW));
            n.addAll(Catalog.cats());
            for (String x : n) {
                LinearLayout.LayoutParams q = Ui.lp(-2, -2, 0); q.rightMargin = Ui.dp(8);
                r.addView(Ui.chip(MainActivity.this, x, x.equals(group), () -> {
                    if (x.equals(group)) return;
                    group = x;
                    int was = l.size();
                    l = shown();
                    notifyItemRangeRemoved(1, was); notifyItemRangeInserted(1, l.size());
                    none.setVisibility(l.isEmpty() ? View.VISIBLE : View.GONE);
                    groups(r, none);
                }), q);
            }
        }
    }

    /** The wallpaper that changes by itself: on or off, when, and which ones. */
    private void auto(Ui.Pane p) {
        LinearLayout more = Ui.col(this);
        add(p, toggle(this, "Auto-change", "A new wallpaper by itself", Shuffle.on(), v -> {
            Shuffle.set(this, v ? Shuffle.UNLOCK : Shuffle.OFF);
            h.postDelayed(() -> when(more), 300);
            if (v && !BloomWallpaper.active(this)) h.postDelayed(() -> { if (started) new Use(this, root, P.look()).begin(); }, 500);
        }), 0);
        add(p, more, 0);
        when(more);
    }

    private void when(LinearLayout c) {
        c.removeAllViews();
        if (!Shuffle.on()) return;
        add(c, new Ui.Seg(this, new String[]{"Every unlock", "Hourly", "Daily"}, P.i(P.AUTO, 1) - 1, v -> Shuffle.set(this, v + 1)), 14);
        add(c, new Ui.Seg(this, new String[]{"All", "Favourites", "My photos"}, P.i(P.AUTO_FROM, 0), v -> {
            P.set(P.AUTO_FROM, v);
            if (Shuffle.pool(v).isEmpty()) Toast.makeText(this, v == 1 ? "No favourites yet. All are used until you tap a heart." : "No photos yet. All are used until you make one under Create.", Toast.LENGTH_LONG).show();
        }), 10);
    }

    // ---------------------------------------------------------------- create

    private View create() {
        List<Look> l = Catalog.mine();
        RecyclerView g = new RecyclerView(this) {
            @Override protected float getTopFadingEdgeStrength() { return Math.min(1, computeVerticalScrollOffset() / (float) Ui.dp(24)); }
            @Override protected float getBottomFadingEdgeStrength() { return 0; }
        };
        g.setVerticalFadingEdgeEnabled(true);
        GridLayoutManager m = new GridLayoutManager(this, 2);
        m.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() { @Override public int getSpanSize(int p) { return p == 0 ? 2 : 1; } });
        g.setLayoutManager(m);
        g.setClipToPadding(false);
        g.setPadding(Ui.dp(14), 0, Ui.dp(14), Ui.dp(120));
        g.setAdapter(new Cards(l));
        g.addOnScrollListener(new RecyclerView.OnScrollListener() { @Override public void onScrolled(RecyclerView r, int x, int y) { Glass.touch(); } });
        return g;
    }

    private View head(boolean own) {
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(6), Math.max(Ui.dp(14), Ui.dp(64) - bar()), Ui.dp(6), Ui.dp(4));
        TextView t = Ui.text(this, "Create", 34, Ui.Type.bold, 0xFFFFFFFF);
        c.addView(t);
        LinearLayout r = Ui.row(this);
        r.addView(way(1, "1 Photo", "One photo for your screens"), Ui.lp(0, -2, 1));
        LinearLayout.LayoutParams q = Ui.lp(0, -2, 1); q.leftMargin = Ui.dp(12);
        r.addView(way(3, "3 Scenes", "A photo for each screen"), q);
        c.addView(r, Ui.top(r, 16));

        Ui.Pane k = pane(c, null);
        LinearLayout more = Ui.col(this);
        add(k, toggle(this, "Always-on", "The clock stays when the screen is off", P.on(), v -> { P.set(P.ON, v); AodService.sync(this); h.postDelayed(() -> dark(more), 300); }), 0);
        add(k, more, 0);
        dark(more);

        r = Ui.row(this);
        if (own) r.addView(Ui.text(this, "Your wallpapers", 18, Ui.Type.bold, 0xFFFFFFFF), Ui.lp(0, -2, 1));
        r.addView(Ui.chip(this, "Add many photos", false, () -> startActivity(new Intent(this, Batch.class))));
        c.addView(r, Ui.top(r, 22));
        return c;
    }

    /** Everything about always-on that matters every day; it shows once the switch is on. */
    private void dark(LinearLayout c) {
        c.removeAllViews();
        if (!P.on()) return;
        small(c, "Brightness", 12);
        add(c, new Ui.Slide(this, "Brightness when dark", 1, 60, P.bright(), v -> P.set(P.BRIGHT, v)), 0);
        Setup.Step next = null;
        int left = 0;
        for (Setup.Step s : Setup.steps(this)) if (!s.done) { left++; if (next == null) next = s; }
        LinearLayout r = Ui.row(this);
        if (next != null) {
            Setup.Step s = next;
            LinearLayout t = Ui.col(this);
            t.addView(Ui.text(this, s.title, 16, Ui.Type.medium, 0xFFFFFFFF));
            TextView w = Ui.text(this, s.why + (left > 1 ? " " + (left - 1) + " more after this." : ""), 13, Ui.Type.medium, Ui.Skin.ink(.78f));
            t.addView(w, Ui.top(w, 3));
            r.addView(t, Ui.lp(0, -2, 1));
            LinearLayout.LayoutParams q = Ui.lp(-2, -2, 0); q.leftMargin = Ui.dp(12);
            r.addView(Ui.chip(this, "Allow", true, s.go), q);
        } else r.addView(Ui.chip(this, "See it", false, () -> startActivity(AodService.aod(this).putExtra(AodActivity.PREVIEW, true))));
        add(c, r, 10);
    }

    /** A large tile with small phones on it, so it is understood without reading. */
    private View way(int n, String s, String why) {
        Ui.Pane p = Ui.card(this);
        p.setPadding(Ui.dp(14), Ui.dp(18), Ui.dp(14), Ui.dp(16));
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        p.addView(new Phones(this, n), Ui.lp(-1, Ui.dp(118), 0));
        TextView t = Ui.text(this, s, 20, Ui.Type.bold, 0xFFFFFFFF), w = Ui.text(this, why, 13, Ui.Type.medium, Ui.Skin.ink(.78f));
        t.setGravity(Gravity.CENTER); w.setGravity(Gravity.CENTER); w.setMinLines(2);
        p.addView(t, Ui.top(t, 14));
        p.addView(w, Ui.top(w, 4));
        p.setContentDescription(s + ". " + why);
        p.setOnClickListener(v -> { Ui.tap(v); make(new Intent(this, Maker.class).putExtra(Maker.COUNT, n)); });
        Ui.squish(p);
        return p;
    }

    /** One phone, or three side by side: dark, locked and home, wearing the wallpaper in use. */
    private final class Phones extends View {
        private final int n;
        private final Bitmap[] b = new Bitmap[3];
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final android.graphics.RectF r = new android.graphics.RectF();
        private final android.graphics.Path clip = new android.graphics.Path();
        Phones(Context c, int n) {
            super(c);
            this.n = n;
            Look l = P.look();
            io.execute(() -> { for (int i = 0; i < 3; i++) b[i] = i > 0 && l.pack[i].equals(l.pack[0]) ? b[0] : Catalog.thumb(getApplicationContext(), l.pack[i]); postInvalidate(); });
        }
        @Override protected void onDraw(Canvas c) {
            float g = Ui.dp(6), hh = getHeight(), w = Math.min(hh * .52f, (getWidth() - g * (n - 1)) / n), x = (getWidth() - w * n - g * (n - 1)) / 2, rad = Ui.dp(n == 1 ? 13 : 9), tall = Math.min(hh, w / .47f);
            for (int i = 0; i < n; i++, x += w + g) {
                int s = n == 1 ? Look.HOME : i;
                r.set(x, (hh - tall) / 2, x + w, (hh + tall) / 2);
                clip.rewind(); clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
                c.save(); c.clipPath(clip);
                p.setStyle(Paint.Style.FILL); p.setColor(0xFF15131C); c.drawRect(r, p);
                if (b[s] != null) {
                    float k = Math.max(r.width() / b[s].getWidth(), r.height() / b[s].getHeight()), bw = b[s].getWidth() * k, bh = b[s].getHeight() * k;
                    c.drawBitmap(b[s], null, new android.graphics.RectF(r.centerX() - bw / 2, r.centerY() - bh / 2, r.centerX() + bw / 2, r.centerY() + bh / 2), p);
                }
                if (s == Look.AOD) c.drawColor(0xB3000000);
                p.setColor(0xF2FFFFFF);
                if (s == Look.HOME) { // app icons
                    float d = w * .13f, gap = (w - 4 * d) / 5;
                    p.setColor(0xCCFFFFFF);
                    for (int q = 0; q < 8; q++) { float ix = r.left + gap + (q % 4) * (d + gap), iy = r.bottom - gap * 1.6f - d - (q / 4) * (d + gap); c.drawRoundRect(new android.graphics.RectF(ix, iy, ix + d, iy + d), d * .3f, d * .3f, p); }
                } else { p.setTypeface(Ui.Type.bold); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(w * .27f); c.drawText("9:41", r.centerX(), r.top + tall * .27f, p); }
                c.restore();
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Ui.dp(1.5f)); p.setColor(0x80FFFFFF);
                c.drawRoundRect(r, rad, rad, p);
            }
        }
    }

    private void drop(Look k) {
        new AlertDialog.Builder(this).setTitle("Delete " + k.name + "?").setMessage("The design and photos only it uses are removed from this app. Your gallery is not touched.")
                .setNegativeButton("Keep", null).setPositiveButton("Delete", (d, w) -> { Catalog.remove(this, k); refill(); }).show();
    }

    @SuppressWarnings("deprecation")
    private void photo(int n, int code) { startActivityForResult(new Intent(this, Photo.class).putExtra(Photo.COUNT, n), code); }

    @Override protected void onActivityResult(int r, int res, Intent d) {
        super.onActivityResult(r, res, d);
        if (r == Use.CODE) {
            // The phone's own screen was closed without setting Bloom, so nothing could change by itself.
            if (Shuffle.on() && !BloomWallpaper.active(this)) { Shuffle.set(this, Shuffle.OFF); Toast.makeText(this, "Auto-change needs Bloom as your wallpaper", Toast.LENGTH_LONG).show(); if (page > 0) refill(); }
            Use.result(this);
            return;
        }
        if (res != RESULT_OK || d == null) return;
        ArrayList<String> p = d.getStringArrayListExtra(Photo.PACKS);
        if (r == 2 && p != null && !p.isEmpty()) { P.set(P.INTRO_PHOTO, p.get(0)); replay(); }
    }

    private void replay() { go(0); play(); }

    // ---------------------------------------------------------------- settings

    static View toggle(Context c, String s, String why, boolean on, Ui.OnBool cb) {
        LinearLayout r = Ui.row(c);
        LinearLayout t = Ui.col(c);
        t.addView(Ui.text(c, s, 16.5f, Ui.Type.medium, Ui.Skin.s.ink));
        if (why != null) { TextView w = Ui.text(c, why, 13, Ui.Type.medium, Ui.Skin.ink(.70f)); t.addView(w, Ui.top(w, 3)); }
        r.addView(t, Ui.lp(0, -2, 1));
        Ui.Toggle g = new Ui.Toggle(c, on, false, s, cb);
        LinearLayout.LayoutParams p = Ui.lp(-2, -2, 0);
        p.leftMargin = Ui.dp(14);
        r.addView(g, p);
        r.setOnClickListener(v -> g.performClick());
        return r;
    }

    private Ui.Pane pane(LinearLayout to, String title) {
        if (title != null) { TextView t = Ui.text(this, title, 14, Ui.Type.medium, Ui.Skin.ink(.70f)); t.setPadding(Ui.dp(6), 0, 0, 0); to.addView(t, Ui.top(t, 22)); }
        Ui.Pane p = Ui.card(this);
        to.addView(p, Ui.top(p, title == null ? 14 : 8));
        return p;
    }

    private void add(LinearLayout p, View v, int m) { p.addView(v, Ui.top(v, m)); }
    private void small(LinearLayout p, String s, int m) { add(p, Ui.text(this, s, 14, Ui.Type.medium, Ui.Skin.ink(.74f)), m); }
    private LinearLayout chips(View... v) { LinearLayout r = Ui.row(this); for (int i = 0; i < v.length; i++) { LinearLayout.LayoutParams q = Ui.lp(-2, -2, 0); if (i > 0) q.leftMargin = Ui.dp(8); r.addView(v[i], q); } return r; }

    private View settings() {
        Ui.Page pg = new Ui.Page(this);
        pg.setVerticalScrollBarEnabled(false);
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(20), Math.max(Ui.dp(14), Ui.dp(64) - bar()), Ui.dp(20), Ui.dp(124));
        pg.addView(c);
        c.addView(Ui.text(this, "Settings", 34, Ui.Type.bold, 0xFFFFFFFF));

        themes(c);
        Ui.Pane p = pane(c, "Always-on");
        add(p, toggle(this, "Match room light", null, P.b(P.AUTODIM, true), v -> P.set(P.AUTODIM, v)), 0);
        add(p, toggle(this, "Only while charging", null, P.b(P.CHARGE_ONLY, false), v -> P.set(P.CHARGE_ONLY, v)), 10);
        add(p, toggle(this, "Quiet hours", null, P.b(P.NIGHT, false), v -> { P.set(P.NIGHT, v); h.postDelayed(() -> { if (page == 2) refill(); }, 420); }), 10);
        if (P.b(P.NIGHT, false)) add(p, chips(Ui.chip(this, "From " + hm(P.i(P.NIGHT_FROM, 1410)), false, () -> clock(P.NIGHT_FROM, 1410)), Ui.chip(this, "To " + hm(P.i(P.NIGHT_TO, 360)), false, () -> clock(P.NIGHT_TO, 360))), 10);

        p = pane(c, "Timing");
        small(p, "Turn screen off after", 0);
        int[] tm = {0, 10, 30, 60, 180};
        int now = 0;
        for (int i = 0; i < tm.length; i++) if (tm[i] == P.i(P.TIMER, 0)) now = i;
        add(p, new Ui.Seg(this, new String[]{"Never", "10 m", "30 m", "1 h", "3 h"}, now, v -> P.set(P.TIMER, tm[v])), 8);
        small(p, "Power key", 18);
        add(p, new Ui.Seg(this, new String[]{"Lights the screen", "Turns it off"}, P.i(P.POWER, 0), v -> P.set(P.POWER, v)), 8);

        p = pane(c, "Auto-change");
        auto(p);

        icons(c);

        p = pane(c, "Wallpaper");
        LinearLayout still = chips(Ui.chip(this, "Set a still lock photo", false, () -> new Use(this, root, looks.get(at).copy()).photo()));
        add(p, still, 0);
        small(p, "For phones that refuse a live lock screen", 6);

        p = pane(c, "Opening");
        add(p, toggle(this, "Play when the app opens", null, P.b(P.INTRO, true), v -> P.set(P.INTRO, v)), 0);
        boolean own = !P.s(P.INTRO_PHOTO, "").isEmpty();
        View pick = Ui.chip(this, own ? "Change photo" : "Use my photo", false, () -> photo(1, 2)), play = Ui.chip(this, "Play", false, this::replay);
        add(p, own ? chips(pick, play, Ui.chip(this, "Remove", false, () -> { P.set(P.INTRO_PHOTO, ""); refill(); })) : chips(pick, play), 12);

        p = pane(c, "Bloom Walls " + BuildConfig.VERSION_NAME);
        small(p, "No ads, no account. Bloom goes online only to look for a new version. Always-on rests at 15% battery and uses more on LCD screens.", 0);
        add(p, toggle(this, "Tell me about new versions", null, P.b(P.UPDATES, true), v -> { P.set(P.UPDATES, v); Update.schedule(this); }), 14);
        add(p, chips(Ui.chip(this, "Check for updates", false, () -> Update.check(ok -> {
            if (isDestroyed()) return;
            if (ok && Update.waiting() != null) news(true);
            else Toast.makeText(this, ok ? "You have the newest version" : "Could not reach GitHub", Toast.LENGTH_SHORT).show();
        }))), 12);
        add(p, chips(Ui.chip(this, "Credits", false, this::credits), Ui.chip(this, "Copy report", false, () -> { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Bloom", Setup.report(this))); Toast.makeText(this, "Report copied", Toast.LENGTH_SHORT).show(); })), 14);
        return pg;
    }

    /** The app's icon on the home screen. */
    private void icons(LinearLayout c) {
        Ui.Pane p = pane(c, "App icon");
        LinearLayout r = Ui.row(this);
        int now = Icons.now();
        for (int i = 0; i < Icons.ART.length; i++) {
            int k = i;
            LinearLayout one = Ui.col(this);
            one.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout f = new FrameLayout(this);
            if (i == now) { android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setCornerRadius(Ui.dp(21)); g.setStroke(Ui.dp(2.4f), 0xFFFFFFFF); f.setBackground(g); }
            ImageView v = new ImageView(this);
            v.setImageResource(Icons.ART[i]);
            Ui.round(v, 16);
            FrameLayout.LayoutParams z = new FrameLayout.LayoutParams(Ui.dp(56), Ui.dp(56), Gravity.CENTER);
            f.addView(v, z);
            one.addView(f, Ui.lp(Ui.dp(66), Ui.dp(66), 0));
            TextView t = Ui.text(this, Icons.NAMES[i], 13, i == now ? Ui.Type.bold : Ui.Type.medium, i == now ? 0xFFFFFFFF : Ui.Skin.ink(.78f));
            LinearLayout.LayoutParams q = Ui.lp(-2, -2, 0); q.topMargin = Ui.dp(6);
            one.addView(t, q);
            one.setContentDescription(Icons.NAMES[i] + " icon"); one.setSelected(i == now);
            one.setOnClickListener(x -> { if (Icons.now() == k) return; Ui.tap(x); P.set(P.ICON, k); refill(); Toast.makeText(this, "Your new icon appears when you leave Bloom", Toast.LENGTH_SHORT).show(); });
            Ui.squish(one);
            r.addView(one, Ui.lp(0, -2, 1));
        }
        add(p, r, 0);
    }

    /** The app's look: colours and props behind the glass. The wallpaper itself never changes. */
    private void themes(LinearLayout c) {
        Ui.Pane p = pane(c, "Theme");
        p.setPadding(0, Ui.dp(16), 0, Ui.dp(14));
        android.widget.HorizontalScrollView s = new android.widget.HorizontalScrollView(this);
        s.setHorizontalScrollBarEnabled(false); s.setHorizontalFadingEdgeEnabled(true); s.setFadingEdgeLength(Ui.dp(22));
        s.setPadding(Ui.dp(16), 0, Ui.dp(6), 0);
        LinearLayout r = Ui.row(this);
        int now = Theme.id();
        for (int i = 0; i < Theme.ALL.length; i++) {
            int k = i;
            LinearLayout one = Ui.col(this);
            one.setGravity(Gravity.CENTER_HORIZONTAL);
            one.addView(new Theme.Chip(this, i, i == now, i == 0 ? pics.get("#wall") : null), Ui.lp(Ui.dp(76), Ui.dp(104), 0));
            TextView t = Ui.text(this, Theme.ALL[i].name, 13.5f, i == now ? Ui.Type.bold : Ui.Type.medium, i == now ? 0xFFFFFFFF : Ui.Skin.ink(.78f));
            LinearLayout.LayoutParams q = Ui.lp(-2, -2, 0); q.topMargin = Ui.dp(8);
            one.addView(t, q);
            one.setContentDescription(Theme.ALL[i].name + " theme"); one.setSelected(i == now);
            one.setOnClickListener(v -> { if (Theme.id() == k) return; Ui.tap(v); P.set(P.THEME, k); themeX = s.getScrollX(); show(false, false); });
            Ui.squish(one);
            q = Ui.lp(-2, -2, 0); q.rightMargin = Ui.dp(10);
            r.addView(one, q);
        }
        s.addView(r);
        p.addView(s);
        s.post(() -> s.scrollTo(themeX, 0));
    }
    private int themeX, themed = -1;
    private Boolean roomy;

    private static String hm(int m) { return String.format(Locale.US, "%02d:%02d", m / 60, m % 60); }
    private void clock(String key, int d) { int m = P.i(key, d); new TimePickerDialog(this, (v, a, b) -> { P.set(key, a * 60 + b); refill(); }, m / 60, m % 60, android.text.format.DateFormat.is24HourFormat(this)).show(); }

    private void credits() {
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(22), Ui.dp(8), Ui.dp(22), Ui.dp(8));
        try {
            JSONArray a = new JSONArray(Catalog.read(this, "credits.json"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                TextView t = Ui.text(this, o.optString("title") + "\n" + o.optString("by") + ", " + o.optString("licence"), 13.5f, Ui.Type.medium, Ui.Skin.ink(.9f));
                String u = o.optString("page");
                t.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
                t.setOnClickListener(v -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (RuntimeException ignored) { } });
                c.addView(t);
            }
        } catch (java.io.IOException | JSONException e) { android.util.Log.w("Bloom", "credits", e); }
        android.widget.ScrollView s = new android.widget.ScrollView(this);
        s.addView(c);
        new AlertDialog.Builder(this).setTitle("Photos, fonts and tools").setView(s).setPositiveButton("Close", null).show();
    }
}
