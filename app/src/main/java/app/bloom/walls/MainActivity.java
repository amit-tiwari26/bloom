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
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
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

/** The gallery, the user's own designs, and always-on. */
public class MainActivity extends Activity {
    static final String PAGE = "page";
    private static final String[] NAMES = {"Wallpapers", "Mine", "Always-on"};

    private FrameLayout root, holder;
    private LinearLayout nav;
    private int page;
    private RecyclerView grid;
    private Live.Tex hero;
    private Look heroLook;
    private int heroScene = Look.AOD;
    private boolean resumed, opening;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> pics = new LruCache<String, Bitmap>(36 << 20) { @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); } };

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
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.Skin.s.base);
        holder = new FrameLayout(this);
        root.addView(holder, new FrameLayout.LayoutParams(-1, -1));
        nav = Ui.row(this);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        nav.setPadding(Ui.dp(18), Ui.dp(22), Ui.dp(18), Ui.dp(32));
        nav.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xFF0A0810, 0xF20A0810, 0x000A0810}));
        root.addView(nav, p);
        setContentView(root);
        edge(this);
        page = getIntent().getIntExtra(PAGE, b == null ? 0 : b.getInt(PAGE));
        go(page);
        boolean play = b == null && !getIntent().hasExtra(PAGE) && P.b(P.INTRO, true);
        if (play) play();
        AodService.sync(this);
    }

    private void play() {
        opening = true;
        Opening[] o = new Opening[1];
        View night = new View(this); // hides the gallery while it loads underneath
        night.setBackgroundColor(0xFF000000);
        root.addView(night, new FrameLayout.LayoutParams(-1, -1));
        o[0] = new Opening(this, P.s(P.INTRO_PHOTO, ""), () -> { root.removeView(o[0]); root.removeView(night); opening = false; cycle(); });
        root.addView(o[0], new FrameLayout.LayoutParams(-1, -1));
        h.postDelayed(() -> night.animate().alpha(0).setDuration(450).start(), 3150);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); if (i.hasExtra(PAGE)) go(i.getIntExtra(PAGE, 0)); }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt(PAGE, page); }

    @Override protected void onResume() { super.onResume(); resumed = true; if (page > 0) go(page); else gallery(); if (hero != null) hero.stage.visible(true); cycle(); }
    @Override protected void onPause() { super.onPause(); resumed = false; h.removeCallbacks(next); if (hero != null) hero.stage.visible(false); }
    @Override protected void onDestroy() { if (hero != null) hero.stage.close(); io.shutdownNow(); super.onDestroy(); }
    @SuppressWarnings("deprecation")
    @SuppressLint("MissingSuperCall")
    @Override public void onBackPressed() { if (page != 0) go(0); else finish(); }

    private void go(int k) {
        page = k;
        nav.removeAllViews();
        for (int i = 0; i < 3; i++) {
            int x = i;
            TextView t = Ui.chip(this, NAMES[i], i == k, () -> { if (x != page) go(x); });
            t.setMinHeight(Ui.dp(48));
            t.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
            LinearLayout.LayoutParams p = Ui.lp(0, Ui.dp(48), 1);
            if (i > 0) p.leftMargin = Ui.dp(8);
            nav.addView(t, p);
        }
        View v = k == 0 ? gallery() : k == 1 ? mine() : always();
        for (int i = 0; i < holder.getChildCount(); i++) holder.getChildAt(i).setVisibility(View.GONE);
        if (v.getParent() == null) { for (int i = holder.getChildCount() - 1; i >= 0; i--) if (holder.getChildAt(i) != grid) holder.removeViewAt(i); holder.addView(v, new FrameLayout.LayoutParams(-1, -1)); }
        v.setVisibility(View.VISIBLE);
        if (hero != null) hero.stage.visible(k == 0 && resumed);
        cycle();
    }

    // ---------------------------------------------------------------- gallery

    private String cat = "All", mineSeen = "";
    private final ArrayList<Look> shown = new ArrayList<>();

    private View gallery() {
        if (grid != null) {
            String now = P.s(P.MINE, "");
            if (!now.equals(mineSeen)) { mineSeen = now; for (Look x : Catalog.mine()) pics.remove(x.id); filter(); grid.getAdapter().notifyItemRangeChanged(1, 1); grid.getAdapter().notifyDataSetChanged(); }
            return grid;
        }
        mineSeen = P.s(P.MINE, "");
        filter();
        grid = new RecyclerView(this);
        GridLayoutManager m = new GridLayoutManager(this, 2);
        m.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() { @Override public int getSpanSize(int p) { return p < 2 ? 2 : 1; } });
        grid.setLayoutManager(m);
        grid.setItemAnimator(null);
        grid.setClipToPadding(false);
        grid.setPadding(Ui.dp(10), 0, Ui.dp(10), Ui.dp(120));
        grid.setAdapter(new Cards(shown, true));
        return grid;
    }

    private void filter() {
        shown.clear();
        if (cat.equals("All") || cat.equals("Mine")) shown.addAll(Catalog.mine());
        for (Catalog.Item i : Catalog.all()) if (cat.equals("All") || cat.equals(i.cat) || cat.equals("3 scenes") && i.look.set()) shown.add(i.look);
    }

    private View hero() {
        FrameLayout f = new FrameLayout(this);
        int hh = Math.min((int) (getResources().getDisplayMetrics().heightPixels * .80f), Ui.dp(760));
        for (Catalog.Item i : Catalog.all()) if (i.look.set()) { heroLook = i.look; break; }
        if (heroLook == null) heroLook = Catalog.first();
        hero = new Live.Tex(this);
        hero.stage.sway = true;
        hero.stage.scene(heroScene, false);
        hero.stage.look(heroLook);
        hero.stage.visible(resumed);
        f.addView(hero, new FrameLayout.LayoutParams(-1, -1));
        View shade = new View(this);
        shade.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xFF0A0810, 0xB30A0810, 0x000A0810}));
        f.addView(shade, new FrameLayout.LayoutParams(-1, Ui.dp(210), Gravity.BOTTOM));
        LinearLayout t = Ui.col(this);
        t.addView(Ui.text(this, heroLook.name, 30, Ui.Type.bold, 0xFFFFFFFF));
        heroLine = Ui.text(this, "", 15, Ui.Type.medium, 0xD9FFFFFF);
        t.addView(heroLine, Ui.top(heroLine, 4));
        FrameLayout.LayoutParams q = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        q.setMargins(Ui.dp(14), 0, Ui.dp(14), Ui.dp(18));
        f.addView(t, q);
        f.setOnClickListener(v -> { Ui.tap(v); open(heroLook); });
        f.setLayoutParams(new RecyclerView.LayoutParams(-1, hh));
        line();
        cycle();
        return f;
    }

    private TextView heroLine;
    private void line() { if (heroLine != null) heroLine.setText(new String[]{"Always-on", "Lock screen", "Home screen"}[heroScene]); }

    private final Runnable next = new Runnable() {
        @Override public void run() {
            if (!resumed || hero == null || page != 0 || opening) return;
            heroScene = (heroScene + 1) % 3;
            hero.stage.scene(heroScene, true);
            line();
            h.postDelayed(this, heroScene == Look.AOD ? 2300 : 3200);
        }
    };
    private void cycle() { h.removeCallbacks(next); if (resumed && page == 0 && !opening) h.postDelayed(next, 1800); }

    private View bar() {
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.setHorizontalScrollBarEnabled(false);
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(12));
        List<String> l = new ArrayList<>();
        l.add("All"); if (!Catalog.mine().isEmpty()) l.add("Mine"); l.add("3 scenes"); l.addAll(Catalog.cats());
        for (String c : l) {
            LinearLayout.LayoutParams p = Ui.lp(-2, -2, 0);
            p.rightMargin = Ui.dp(8);
            r.addView(Ui.chip(this, c, c.equals(cat), () -> { cat = c; filter(); int x = s.getScrollX(); grid.getAdapter().notifyDataSetChanged(); h.post(() -> { View v = grid.getChildCount() > 1 ? grid.findViewById(BAR) : null; if (v != null) v.setScrollX(x); }); }), p);
        }
        s.setId(BAR);
        s.addView(r);
        s.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
        return s;
    }
    private static final int BAR = 0x00B100;

    private void open(Look l) { startActivity(new Intent(this, Studio.class).putExtra(Studio.LOOK, l.json())); }

    private static final class Hold extends RecyclerView.ViewHolder { Card c; Hold(View v) { super(v); if (v instanceof Card) c = (Card) v; } }

    private final class Cards extends RecyclerView.Adapter<Hold> {
        final List<Look> l; final boolean head;
        Cards(List<Look> l, boolean head) { this.l = l; this.head = head; }
        private int off() { return head ? 2 : 0; }
        @Override public int getItemCount() { return l.size() + off(); }
        @Override public int getItemViewType(int p) { return head && p < 2 ? p : 2; }
        @Override public Hold onCreateViewHolder(ViewGroup g, int t) {
            if (t == 0) { Hold o = new Hold(hero()); o.setIsRecyclable(false); return o; }
            if (t == 1) { FrameLayout f = new FrameLayout(MainActivity.this); f.setLayoutParams(new RecyclerView.LayoutParams(-1, -2)); return new Hold(f); }
            return new Hold(new Card(MainActivity.this));
        }
        @Override public void onBindViewHolder(Hold o, int p) {
            if (getItemViewType(p) == 1) { ((FrameLayout) o.itemView).removeAllViews(); ((FrameLayout) o.itemView).addView(bar()); return; }
            if (o.c == null) return;
            Look k = l.get(p - off());
            o.c.show(k);
            o.c.setOnClickListener(v -> { Ui.tap(v); open(k); });
            o.c.setOnLongClickListener(head ? null : v -> { drop(k); return true; });
            o.c.setLongClickable(!head);
        }
    }

    private final class Card extends FrameLayout {
        private final ImageView i;
        private final TextView n, s;
        private String id;
        Card(Context c) {
            super(c);
            int w = (getResources().getDisplayMetrics().widthPixels - Ui.dp(20)) / 2 - Ui.dp(12);
            RecyclerView.LayoutParams p = new RecyclerView.LayoutParams(-1, w * 2);
            p.setMargins(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
            setLayoutParams(p);
            setBackgroundColor(0xFF17131F);
            Ui.round(this, 24);
            i = new ImageView(c);
            i.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(i, new LayoutParams(-1, -1));
            LinearLayout t = Ui.col(c);
            t.setPadding(Ui.dp(14), Ui.dp(34), Ui.dp(14), Ui.dp(13));
            t.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xCC06040A, 0x0006040A}));
            n = Ui.text(c, "", 15.5f, Ui.Type.bold, 0xFFFFFFFF);
            s = Ui.text(c, "3 scenes", 12.5f, Ui.Type.medium, 0xD9FFFFFF);
            t.addView(n); t.addView(s);
            addView(t, new LayoutParams(-1, -2, Gravity.BOTTOM));
            Ui.squish(this);
        }
        void show(Look k) {
            id = k.id;
            n.setText(k.name);
            s.setVisibility(k.set() ? VISIBLE : GONE);
            setContentDescription(k.name);
            String key = id;
            Bitmap b = pics.get(key);
            i.setImageBitmap(b);
            if (b != null) return;
            io.execute(() -> { Bitmap x = Catalog.card(getApplicationContext(), k); if (x == null) return; h.post(() -> { pics.put(key, x); if (key.equals(id)) { i.setAlpha(0f); i.setImageBitmap(x); i.animate().alpha(1).setDuration(220).start(); } }); });
        }
    }

    // ---------------------------------------------------------------- mine

    private View mine() {
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(10), Ui.dp(56), Ui.dp(10), 0);
        TextView t = Ui.text(this, "Make your own", 28, Ui.Type.bold, 0xFFFFFFFF);
        t.setPadding(Ui.dp(10), 0, 0, 0);
        c.addView(t);
        TextView d = Ui.text(this, "Any photo from your gallery becomes a 3D scene. It never leaves your phone.", 15, Ui.Type.medium, Ui.Skin.ink(.75f));
        d.setPadding(Ui.dp(10), 0, Ui.dp(10), 0);
        c.addView(d, Ui.top(d, 6));
        LinearLayout r = Ui.row(this);
        r.addView(Ui.button(this, "One photo", true, () -> photo(1, 1)), Ui.lp(0, -2, 1));
        LinearLayout.LayoutParams p = Ui.lp(0, -2, 1);
        p.leftMargin = Ui.dp(10);
        r.addView(Ui.button(this, "Three scenes", false, () -> photo(3, 1)), p);
        r.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        c.addView(r, Ui.top(r, 18));
        LinearLayout r2 = Ui.row(this);
        r2.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        r2.addView(Ui.button(this, "Add many at once, or a ZIP", false, () -> startActivity(new Intent(this, Batch.class))), Ui.lp(0, -2, 1));
        c.addView(r2, Ui.top(r2, 10));
        List<Look> l = Catalog.mine();
        for (Look x : l) pics.remove(x.id);
        if (l.isEmpty()) {
            TextView e = Ui.text(this, "Your saved designs will appear here. Use one photo for a single scene, or three for always-on, lock and home.", 15, Ui.Type.medium, Ui.Skin.ink(.68f));
            e.setPadding(Ui.dp(10), 0, Ui.dp(10), 0);
            c.addView(e, Ui.top(e, 26));
            return c;
        }
        RecyclerView g = new RecyclerView(this);
        g.setLayoutManager(new GridLayoutManager(this, 2));
        g.setClipToPadding(false);
        g.setPadding(0, Ui.dp(12), 0, Ui.dp(120));
        g.setAdapter(new Cards(l, false));
        c.addView(g, Ui.lp(-1, 0, 1));
        return c;
    }

    private void drop(Look k) {
        new AlertDialog.Builder(this).setTitle("Delete " + k.name + "?").setMessage("The design and photos only it uses are removed from this app. Your gallery is not touched.")
                .setNegativeButton("Keep", null).setPositiveButton("Delete", (d, w) -> { Catalog.remove(this, k); go(1); }).show();
    }

    @SuppressWarnings("deprecation")
    private void photo(int n, int code) { startActivityForResult(new Intent(this, Photo.class).putExtra(Photo.COUNT, n), code); }

    @Override protected void onActivityResult(int r, int res, Intent d) {
        super.onActivityResult(r, res, d);
        if (res != RESULT_OK || d == null) return;
        ArrayList<String> p = d.getStringArrayListExtra(Photo.PACKS);
        if (r == 2) { P.set(P.INTRO_PHOTO, p.get(0)); go(2); play(); return; }
        Look l = new Look();
        l.name = "My Bloom";
        l.pack = p.size() == 3 ? p.toArray(new String[0]) : new String[]{p.get(0), p.get(0), p.get(0)};
        startActivity(new Intent(this, Studio.class).putExtra(Studio.LOOK, l.json()).putExtra(Studio.EDIT, true));
    }

    // ---------------------------------------------------------------- always-on

    static View toggle(Context c, String s, String why, boolean on, Ui.OnBool cb) {
        LinearLayout r = Ui.row(c);
        LinearLayout t = Ui.col(c);
        t.addView(Ui.text(c, s, 16, Ui.Type.medium, Ui.Skin.s.ink));
        if (why != null) { TextView w = Ui.text(c, why, 13.5f, Ui.Type.medium, Ui.Skin.ink(.68f)); t.addView(w, Ui.top(w, 3)); }
        r.addView(t, Ui.lp(0, -2, 1));
        Ui.Toggle g = new Ui.Toggle(c, on, false, s, cb);
        LinearLayout.LayoutParams p = Ui.lp(-2, -2, 0);
        p.leftMargin = Ui.dp(14);
        r.addView(g, p);
        r.setOnClickListener(v -> g.performClick());
        return r;
    }

    private Ui.Pane pane(LinearLayout to, String title) {
        Ui.Pane p = Ui.card(this);
        if (title != null) p.addView(Ui.text(this, title, 18, Ui.Type.bold, Ui.Skin.s.ink));
        to.addView(p, Ui.top(p, 14));
        return p;
    }

    private void add(LinearLayout p, View v, int m) { p.addView(v, Ui.top(v, m)); }
    private void small(LinearLayout p, String s, int m) { add(p, Ui.text(this, s, 14, Ui.Type.medium, Ui.Skin.ink(.74f)), m); }

    private View always() {
        Ui.Page pg = new Ui.Page(this);
        LinearLayout c = Ui.col(this);
        c.setPadding(Ui.dp(16), Ui.dp(56), Ui.dp(16), Ui.dp(130));
        pg.addView(c);
        c.addView(Ui.text(this, "Always-on", 28, Ui.Type.bold, 0xFFFFFFFF));
        Ui.Pane p = pane(c, null);
        add(p, toggle(this, "Always-on display", "Your wallpaper stays awake, dim, when the screen turns off", P.on(), v -> { P.set(P.ON, v); AodService.sync(this); h.postDelayed(() -> go(2), 420); }), 0);
        add(p, toggle(this, "Bloom lock screen", "Tap the dark scene and it opens into your lock scene. Your PIN or fingerprint still unlocks the phone. Off: a tap shows the phone's own lock screen.", P.b(P.LOCK, true), v -> P.set(P.LOCK, v)), 16);
        View see = Ui.button(this, "See it now", false, () -> startActivity(AodService.aod(this).putExtra(AodActivity.PREVIEW, true)));
        add(p, see, 18);

        if (P.on()) {
            List<Setup.Step> l = Setup.steps(this);
            boolean all = true;
            for (Setup.Step s : l) all &= s.done;
            if (!all || P.b(P.BLOCKED, false)) {
                p = pane(c, P.b(P.BLOCKED, false) ? "Your phone blocked always-on" : "Let it appear");
                small(p, "Phones ask for these before any app may show itself on a sleeping screen.", 6);
                for (Setup.Step s : l) {
                    LinearLayout r = Ui.row(this);
                    LinearLayout t = Ui.col(this);
                    t.addView(Ui.text(this, s.title, 15.5f, Ui.Type.bold, Ui.Skin.s.ink));
                    if (!s.done) { TextView w = Ui.text(this, s.why, 13.5f, Ui.Type.medium, Ui.Skin.ink(.72f)); t.addView(w, Ui.top(w, 3)); }
                    r.addView(t, Ui.lp(0, -2, 1));
                    LinearLayout.LayoutParams q = Ui.lp(-2, -2, 0);
                    q.leftMargin = Ui.dp(12);
                    if (s.done) r.addView(Ui.text(this, "Done", 14, Ui.Type.medium, Ui.Skin.s.accent), q); else r.addView(Ui.chip(this, "Open", true, s.go), q);
                    add(p, r, 16);
                }
            }
        }

        p = pane(c, "How it behaves");
        small(p, "Brightness when dark", 14);
        add(p, new Ui.Slide(this, "Brightness when dark", 1, 60, P.bright(), v -> P.set(P.BRIGHT, v)), 0);
        add(p, toggle(this, "Follow the light in the room", null, P.b(P.AUTODIM, true), v -> P.set(P.AUTODIM, v)), 8);
        small(p, "Lock scene goes dark after", 16);
        add(p, new Ui.Seg(this, new String[]{"6 s", "10 s", "20 s", "30 s"}, P.i(P.DIM_AFTER, 1), v -> P.set(P.DIM_AFTER, v)), 8);
        small(p, "Turn the screen fully off after", 16);
        int[] tm = {0, 10, 30, 60, 180};
        int at = 0;
        for (int i = 0; i < tm.length; i++) if (tm[i] == P.i(P.TIMER, 0)) at = i;
        add(p, new Ui.Seg(this, new String[]{"Never", "10 min", "30 min", "1 h", "3 h"}, at, v -> P.set(P.TIMER, tm[v])), 8);
        small(p, "Power key on the dark scene", 16);
        add(p, new Ui.Seg(this, new String[]{"Opens the lock scene", "Screen fully off"}, P.i(P.POWER, 0), v -> P.set(P.POWER, v)), 8);
        add(p, toggle(this, "Only while charging", null, P.b(P.CHARGE_ONLY, false), v -> P.set(P.CHARGE_ONLY, v)), 16);
        add(p, toggle(this, "Quiet hours", P.b(P.NIGHT, false) ? "Off from " + hm(P.i(P.NIGHT_FROM, 1410)) + " to " + hm(P.i(P.NIGHT_TO, 360)) : "Keep the screen off at night", P.b(P.NIGHT, false), v -> { P.set(P.NIGHT, v); h.postDelayed(() -> go(2), 420); }), 16);
        if (P.b(P.NIGHT, false)) {
            LinearLayout r = Ui.row(this);
            r.addView(Ui.chip(this, "From " + hm(P.i(P.NIGHT_FROM, 1410)), false, () -> clock(P.NIGHT_FROM, 1410)));
            LinearLayout.LayoutParams q = Ui.lp(-2, -2, 0); q.leftMargin = Ui.dp(8);
            r.addView(Ui.chip(this, "To " + hm(P.i(P.NIGHT_TO, 360)), false, () -> clock(P.NIGHT_TO, 360)), q);
            add(p, r, 10);
        }
        small(p, "It rests at 15% battery. On LCD screens the whole backlight stays on, so it uses more there than on AMOLED.", 16);

        p = pane(c, "Live wallpaper");
        add(p, toggle(this, "Move with the phone", "The spatial scene. It pauses by itself in battery saver.", P.b(P.MOTION, true), v -> { P.set(P.MOTION, v); BloomWallpaper.changed(); }), 14);
        add(p, toggle(this, "Clock on the phone's own lock screen", "Turn off if you see two clocks there. Android does not let apps remove the phone's own.", P.b(P.SYS_CLOCK, true), v -> { P.set(P.SYS_CLOCK, v); BloomWallpaper.changed(); }), 16);

        p = pane(c, "Opening");
        add(p, toggle(this, "Play it when the app opens", null, P.b(P.INTRO, true), v -> P.set(P.INTRO, v)), 14);
        small(p, "Put your own photo in it. Its subject stands in the red, blue and purple light. The photo stays on this phone.", 14);
        LinearLayout r = Ui.row(this);
        r.addView(Ui.chip(this, P.s(P.INTRO_PHOTO, "").isEmpty() ? "Choose photo" : "Change photo", true, () -> photo(1, 2)));
        LinearLayout.LayoutParams q = Ui.lp(-2, -2, 0); q.leftMargin = Ui.dp(8);
        r.addView(Ui.chip(this, "Play", false, this::play), q);
        if (!P.s(P.INTRO_PHOTO, "").isEmpty()) { q = Ui.lp(-2, -2, 0); q.leftMargin = Ui.dp(8); r.addView(Ui.chip(this, "Remove", false, () -> { P.set(P.INTRO_PHOTO, ""); go(2); }), q); }
        add(p, r, 12);

        p = pane(c, "About");
        small(p, "Bloom " + BuildConfig.VERSION_NAME + ". No ads, no account, and no internet permission.", 8);
        r = Ui.row(this);
        r.addView(Ui.chip(this, "Photo credits", false, this::credits));
        q = Ui.lp(-2, -2, 0); q.leftMargin = Ui.dp(8);
        r.addView(Ui.chip(this, "Copy report", false, () -> { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Bloom", Setup.report(this))); Toast.makeText(this, "Report copied", Toast.LENGTH_SHORT).show(); }), q);
        add(p, r, 14);
        return pg;
    }

    private static String hm(int m) { return String.format(Locale.US, "%02d:%02d", m / 60, m % 60); }
    private void clock(String key, int d) { int m = P.i(key, d); new TimePickerDialog(this, (v, a, b) -> { P.set(key, a * 60 + b); go(2); }, m / 60, m % 60, android.text.format.DateFormat.is24HourFormat(this)).show(); }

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
