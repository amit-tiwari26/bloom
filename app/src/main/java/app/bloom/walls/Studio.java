package app.bloom.walls;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

/** One design at full size and alive: look at it, change anything, use it. */
public class Studio extends Activity {
    static final String LOOK = "look", EDIT = "edit";
    static final String[] MATERIAL = {"Solid", "Liquid glass", "Frosted", "Neon", "Outline", "Chrome", "Clay", "Prism"};
    private static final String[] TABS = {"Poster", "Clock", "Font", "Style", "Colour", "Depth", "Motion", "Scenes", "Lines"};

    private Look k;
    private Live.Surf live;
    private FrameLayout root;
    private LinearLayout sheet, body, tabs;
    private Ui.Seg scenes;
    private int tab, scene = Look.LOCK, slot, height;
    private boolean open;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String s = b != null ? b.getString(LOOK) : getIntent().getStringExtra(LOOK);
        k = s == null ? P.look() : Look.from(s);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        live = new Live.Surf(this);
        root.addView(live, new FrameLayout.LayoutParams(-1, -1));
        live.stage.scene(scene, false);
        live.stage.look(k);
        live.setOnTouchListener(new Hands());

        LinearLayout top = Ui.row(this);
        top.addView(new Ui.Round(this, 4, "Back", this::finish));
        scenes = new Ui.Seg(this, new String[]{"Always-on", "Lock", "Home"}, scene, v -> { scene = v; live.stage.scene(v, true); });
        scenes.dark = true;
        LinearLayout.LayoutParams p = Ui.lp(0, -2, 1);
        p.leftMargin = p.rightMargin = Ui.dp(10);
        top.addView(scenes, p);
        top.addView(new Ui.Round(this, 3, "Surprise me", this::dice));
        FrameLayout.LayoutParams q = new FrameLayout.LayoutParams(-1, -2);
        q.setMargins(Ui.dp(14), Ui.dp(42), Ui.dp(14), 0);
        root.addView(top, q);

        sheet = Ui.col(this);
        root.addView(sheet, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);
        MainActivity.edge(this);
        open = getIntent().getBooleanExtra(EDIT, false);
        panel();
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putString(LOOK, k.json()); }
    @Override protected void onStart() { super.onStart(); live.stage.still(!P.b(P.MOTION, true)); live.stage.visible(true); }
    @Override protected void onStop() { super.onStop(); live.stage.visible(false); }
    @Override protected void onDestroy() { io.shutdownNow(); live.close(); super.onDestroy(); }
    @SuppressWarnings("deprecation")
    @SuppressLint("MissingSuperCall")
    @Override public void onBackPressed() { if (open) { open = false; panel(); } else finish(); }

    private void push() { live.stage.look(k); }

    // ---------------------------------------------------------------- panel

    private void panel() {
        sheet.removeAllViews();
        int nav = Ui.dp(30);
        if (!open) {
            sheet.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6060409, 0x99060409, 0x00060409}));
            sheet.setPadding(Ui.dp(20), Ui.dp(56), Ui.dp(20), nav + Ui.dp(6));
            TextView n = Ui.text(this, k.name.isEmpty() ? "My Bloom" : k.name, 26, Ui.Type.bold, 0xFFFFFFFF);
            sheet.addView(n);
            TextView d = Ui.text(this, k.set() ? "Three scenes that open into each other. Tilt the phone to look around." : "Tilt the phone to look around the scene.", 14.5f, Ui.Type.medium, 0xCCFFFFFF);
            sheet.addView(d, Ui.top(d, 6));
            LinearLayout r = Ui.row(this);
            r.addView(Ui.button(this, "Customise", false, () -> { open = true; panel(); }), Ui.lp(0, -2, 1));
            View go = Ui.button(this, "Use", true, this::use);
            LinearLayout.LayoutParams p = Ui.lp(0, -2, 1);
            p.leftMargin = Ui.dp(12);
            r.addView(go, p);
            sheet.addView(r, Ui.top(r, 18));
            return;
        }
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xF20D0A14); float R = Ui.dp(26); g.setCornerRadii(new float[]{R, R, R, R, 0, 0, 0, 0});
        sheet.setBackground(g);
        sheet.setPadding(0, Ui.dp(12), 0, nav);
        LinearLayout head = Ui.row(this);
        head.setPadding(Ui.dp(20), 0, Ui.dp(20), Ui.dp(8));
        TextView t = Ui.text(this, "Drag the clock, pinch to resize", 14, Ui.Type.medium, Ui.Skin.ink(.68f));
        head.addView(t, Ui.lp(0, -2, 1));
        head.addView(Ui.chip(this, "Done", true, () -> { open = false; panel(); }));
        sheet.addView(head);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        tabs = Ui.row(this);
        tabs.setPadding(Ui.dp(16), 0, Ui.dp(8), Ui.dp(10));
        hs.addView(tabs);
        sheet.addView(hs);
        Ui.Page page = new Ui.Page(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(20), Ui.dp(4), Ui.dp(20), Ui.dp(20));
        page.addView(body);
        height = (int) (getResources().getDisplayMetrics().heightPixels * .31f);
        sheet.addView(page, Ui.lp(-1, height, 0));
        go(tab);
    }

    private void go(int i) {
        tab = i;
        tabs.removeAllViews();
        for (int j = 0; j < TABS.length; j++) {
            int x = j;
            LinearLayout.LayoutParams p = Ui.lp(-2, -2, 0);
            p.rightMargin = Ui.dp(8);
            tabs.addView(Ui.chip(this, TABS[j], j == i, () -> go(x)), p);
        }
        tabs.post(() -> { View v = tabs.getChildAt(i); View s = (View) tabs.getParent(); if (v != null) ((HorizontalScrollView) s).smoothScrollTo(v.getLeft() - (s.getWidth() - v.getWidth()) / 2, 0); });
        fill();
    }

    private void fill() {
        body.removeAllViews();
        switch (tab) {
            case 0: poster(); break;
            case 1: clock(); break;
            case 2: fonts(); break;
            case 3: style(); break;
            case 4: colour(); break;
            case 5: depth(); break;
            case 6: motion(); break;
            case 7: scenes(); break;
            default: lines();
        }
    }

    private void label(String s) { TextView t = Ui.text(this, s, 14, Ui.Type.medium, Ui.Skin.ink(.72f)); body.addView(t, Ui.top(t, body.getChildCount() == 0 ? 2 : 18)); }
    private void seg(String s, String[] o, int sel, Ui.OnInt cb) { label(s); View v = new Ui.Seg(this, o, sel, x -> { cb.set(x); push(); }); body.addView(v, Ui.top(v, 8)); }
    private void slide(String s, int lo, int hi, int val, Ui.OnInt cb) { label(s); View v = new Ui.Slide(this, s, lo, hi, val, x -> { cb.set(x); push(); }); body.addView(v, Ui.top(v, 2)); }

    private void chips(String s, String[] o, int sel, Ui.OnInt cb) {
        if (s != null) label(s);
        Flow f = new Flow(this);
        for (int i = 0; i < o.length; i++) { int x = i; f.addView(Ui.chip(this, o[i], i == sel, () -> { cb.set(x); push(); fill(); })); }
        body.addView(f, Ui.top(f, 8));
    }

    private void toggle(String s, String why, boolean on, Ui.OnBool cb) { View v = MainActivity.toggle(this, s, why, on, x -> { cb.set(x); push(); }); body.addView(v, Ui.top(v, 14)); }

    static final int[][] BACKS = {{0xFFE3151F, 0xFF0D1213}, {0xFFFF7A1A, 0xFF1A0D22}, {0xFF2F6BFF, 0xFF060B1E}, {0xFF8E3BFF, 0xFF0B0616}, {0xFF17C98B, 0xFF04140F}, {0xFFF3F0EC, 0xFF15151A}, {0xFFFFC93C, 0xFF151008}, {0xFFFF4F8B, 0xFF19060F}};

    /** One tap turns the photo into a finished poster. */
    private void poster() {
        label("Tap one, then change anything");
        GridLayout g = new GridLayout(this);
        g.setColumnCount(4);
        int w = (getResources().getDisplayMetrics().widthPixels - Ui.dp(40)) / 4, H = (w - Ui.dp(8)) * 2;
        ImageView[] v = new ImageView[Poster.NAMES.length];
        for (int i = 0; i < v.length; i++) {
            int x = i;
            LinearLayout c = Ui.col(this);
            v[i] = new ImageView(this);
            v[i].setScaleType(ImageView.ScaleType.CENTER_CROP);
            v[i].setBackgroundColor(0x14FFFFFF);
            Ui.round(v[i], 14);
            c.addView(v[i], Ui.lp(-1, H, 0));
            TextView t = Ui.text(this, Poster.NAMES[i], 12, Ui.Type.medium, Ui.Skin.ink(.85f));
            t.setGravity(Gravity.CENTER);
            c.addView(t, Ui.top(t, 5));
            c.setOnClickListener(y -> { Ui.tap(y); io.execute(() -> { Look l = k.copy(); pose(l, x); h.post(() -> { k = l; push(); }); }); });
            Ui.squish(c);
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = w - Ui.dp(8); p.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(8));
            g.addView(c, p);
        }
        body.addView(g, Ui.top(g, 8));
        String key = k.pack[Look.LOCK];
        if (!key.equals(shotsOf)) { shots = new Bitmap[v.length]; shotsOf = key; }
        Bitmap[] mine = shots;
        Look base = k.copy();
        io.execute(() -> { for (int i = 0; i < v.length && !isDestroyed(); i++) {
            if (mine[i] == null) { Look l = base.copy(); pose(l, i); mine[i] = Painter.still(this, l, Look.LOCK, 216, 432, 0, 0, true); }
            int x = i; h.post(() -> v[x].setImageBitmap(mine[x])); } });
    }

    private final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor();
    private Bitmap[] shots;
    private String shotsOf = "";
    private void pose(Look l, int i) { Poster.apply(this, l, i, Poster.colours(Catalog.thumb(this, l.pack[Look.LOCK]))); }

    private void clock() {
        seg("Layout", new String[]{"One line", "Stacked", "No colon", "Staggered"}, k.layout, v -> k.layout = v);
        slide("Size", 25, 180, Math.round(k.size * 100), v -> k.size = v / 100f);
        slide("Tall stretch", 60, 400, Math.round(k.stretch * 100), v -> k.stretch = v / 100f);
        slide("Turn", -90, 90, Math.round(k.rot), v -> { k.rot = Math.abs(v) < 3 ? 0 : v; });
        slide("Letter spacing", -12, 25, Math.round(k.spacing * 100), v -> k.spacing = v / 100f);
        seg("Hours", new String[]{"As phone", "12", "24"}, k.hours, v -> k.hours = v);
        seg("Digits", new String[]{"0123", "०१२३", "٠١٢٣"}, k.digits, v -> k.digits = v);
    }

    private void fonts() {
        slide("Weight", Fonts.get(k.font).variable() ? Fonts.get(k.font).lo : 400, Fonts.get(k.font).variable() ? Fonts.get(k.font).hi : 900, k.weight, v -> k.weight = v);
        GridLayout g = new GridLayout(this);
        g.setColumnCount(4);
        int w = (getResources().getDisplayMetrics().widthPixels - Ui.dp(40)) / 4;
        String[] t = ClockArt.time(this, k, null);
        for (Fonts.F f : Fonts.ALL) {
            boolean on = f.id.equals(k.font);
            LinearLayout c = Ui.col(this);
            c.setGravity(Gravity.CENTER);
            TextView a = Ui.text(this, t[1], 27, Fonts.face(this, f.id, 600), on ? Ui.Skin.s.onAccent : 0xFFFFFFFF);
            a.setGravity(Gravity.CENTER); a.setMaxLines(1);
            TextView n = Ui.text(this, f.name, 11.5f, Ui.Type.medium, on ? Ui.Skin.s.onAccent : Ui.Skin.ink(.72f));
            n.setGravity(Gravity.CENTER); n.setMaxLines(1);
            c.addView(a, Ui.lp(-1, Ui.dp(42), 0)); c.addView(n);
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setCornerRadius(Ui.dp(18)); d.setColor(on ? Ui.Skin.s.accent : 0x14FFFFFF);
            c.setBackground(d);
            c.setContentDescription(f.name);
            c.setOnClickListener(v -> { Ui.tap(v); k.font = f.id; push(); fill(); });
            Ui.squish(c);
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = w - Ui.dp(8); p.height = Ui.dp(76); p.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
            g.addView(c, p);
        }
        body.addView(g, Ui.top(g, 8));
    }

    private void style() {
        chips("Material", MATERIAL, k.material, v -> k.material = v);
        slide("Opacity", 15, 100, Math.round(k.alpha * 100), v -> k.alpha = v / 100f);
        slide("Fade the feet", 0, 100, Math.round(k.fade * 100), v -> k.fade = v / 100f);
        toggle("Shadow on the scene", null, k.shadow, v -> k.shadow = v);
    }

    private int colour() { return colour(slot); }

    private int colour(int which) {
        seg("Colour to change", new String[]{"First", "Second"}, slot, v -> { slot = v; h.post(this::fill); });
        int now = slot == 0 ? k.c1 : k.c2;
        toggle("Hours in the first, minutes in the second", null, k.split, v -> k.split = v);
        LinearLayout r = Ui.row(this);
        EditText hex = field(String.format(Locale.US, "#%06X", now & 0xFFFFFF), "Hex");
        Ui.Slide[] rgb = new Ui.Slide[3];
        Wheel[] w = new Wheel[1];
        boolean[] self = {false};
        Ui.OnInt put = c -> { c |= 0xFF000000; if (slot == 0) { boolean flat = k.c1 == k.c2; k.c1 = c; if (flat) k.c2 = c; } else k.c2 = c; push(); };
        Runnable show = () -> { int c = slot == 0 ? k.c1 : k.c2; self[0] = true; hex.setText(String.format(Locale.US, "#%06X", c & 0xFFFFFF)); self[0] = false; for (int i = 0; i < 3; i++) { rgb[i].val = c >> (16 - 8 * i) & 255; rgb[i].invalidate(); } };
        w[0] = new Wheel(this, now, c -> { put.set(c); show.run(); });
        r.addView(w[0]);
        LinearLayout s = Ui.col(this);
        String[] names = {"Red", "Green", "Blue"};
        for (int i = 0; i < 3; i++) {
            int sh = 16 - 8 * i;
            TextView n = Ui.text(this, names[i], 12.5f, Ui.Type.medium, Ui.Skin.ink(.72f));
            s.addView(n);
            rgb[i] = new Ui.Slide(this, names[i], 0, 255, now >> sh & 255, v -> { int c = slot == 0 ? k.c1 : k.c2; c = c & ~(255 << sh) | v << sh; put.set(c); w[0].set(c); self[0] = true; hex.setText(String.format(Locale.US, "#%06X", c & 0xFFFFFF)); self[0] = false; });
            s.addView(rgb[i], Ui.lp(-1, Ui.dp(40), 0));
        }
        LinearLayout.LayoutParams p = Ui.lp(0, -2, 1);
        p.leftMargin = Ui.dp(16);
        r.addView(s, p);
        body.addView(r, Ui.top(r, 12));
        hex.addTextChangedListener(new After(t -> {
            if (self[0]) return;
            String x = t.trim().replace("#", "");
            if (x.length() != 6) return;
            try { int c = 0xFF000000 | Integer.parseInt(x, 16); put.set(c); w[0].set(c); for (int i = 0; i < 3; i++) { rgb[i].val = c >> (16 - 8 * i) & 255; rgb[i].invalidate(); } } catch (NumberFormatException ignored) { }
        }));
        body.addView(hex, Ui.top(hex, 8));
        label("Pairs, and colours from this photo");
        Flow f = new Flow(this);
        for (int[] c : PAIRS) f.addView(new Ui.Swatch(this, c[0], c[1], c[0] == k.c1 && c[1] == k.c2, "Colour pair", () -> { k.c1 = c[0]; k.c2 = c[1]; push(); fill(); }));
        body.addView(f, Ui.top(f, 6));
        int mine = f.hashCode();
        f.setId(mine & 0xFFFFFF | 1);
        new Thread(() -> { int[] c = Poster.colours(Catalog.thumb(this, k.pack[Look.LOCK])); h.post(() -> { for (int i = 0; i < c.length; i++) { int x = c[i], y = c[(i + 1) % c.length]; f.addView(new Ui.Swatch(this, x, y, x == k.c1 && y == k.c2, "From the photo", () -> { k.c1 = x; k.c2 = y; push(); fill(); }), i); } }); }).start();
        slide("Gradient direction", 0, 360, Math.round(k.angle), v -> k.angle = v);
        return now;
    }

    static final int[][] PAIRS = {{0xFFFFFFFF, 0xFFFFFFFF}, {0xFFFFFFFF, 0xFFBFC8D8}, {0xFFFFE2A8, 0xFFFF8A3D}, {0xFFFF5C5C, 0xFFFF2E88}, {0xFFFF3B5C, 0xFF3B6CFF}, {0xFFB18CFF, 0xFF5B2BFF}, {0xFF7CF5FF, 0xFF2F7BFF},
            {0xFFB9FF8A, 0xFF13B981}, {0xFFFFF36B, 0xFFFFB300}, {0xFFFFC2DD, 0xFFB9A2FF}, {0xFF111111, 0xFF111111}, {0xFF2B2B33, 0xFF000000}};

    private void depth() {
        chips("Where the clock stands", new String[]{"Behind the subject", "In front", "Minutes in front", "Hours in front"}, k.depth, v -> k.depth = v);
        chips("Behind the subject", new String[]{"Photo", "Photo without colour", "Two halves", "Stripes", "Plain", "Halo"}, k.back, v -> k.back = v);
        if (k.back > 1) {
            Flow f = new Flow(this);
            for (int[] c : BACKS) f.addView(new Ui.Swatch(this, c[0], c[1], c[0] == k.b1 && c[1] == k.b2, "Background colours", () -> { k.b1 = c[0]; k.b2 = c[1]; push(); fill(); }));
            for (int c : Poster.colours(Catalog.thumb(this, k.pack[Look.LOCK]))) { int d = Poster.deep(c, .9f); f.addView(new Ui.Swatch(this, d, 0xFF0D1213, d == k.b1 && k.b2 == 0xFF0D1213, "From the photo", () -> { k.b1 = d; k.b2 = 0xFF0D1213; push(); fill(); })); }
            body.addView(f, Ui.top(f, 10));
        }
        slide("Blur the background", 0, 100, Math.round(k.blur * 100), v -> k.blur = v / 100f);
        chips("Photo tone", new String[]{"Original", "Mono", "Warm", "Cool", "Noir", "Bloom", "Vivid"}, k.tone, v -> k.tone = v);
    }

    private void motion() {
        slide("Spatial scene", 0, 100, Math.round(k.tilt * 100), v -> k.tilt = v / 100f);
        chips("In the air", new String[]{"Nothing", "Dust", "Snow", "Rain", "Embers"}, k.fx, v -> k.fx = v);
        TextView t = Ui.text(this, "Effects in the air keep the screen drawing, so they use a little more battery. Nothing moves while the phone lies still without them.", 13.5f, Ui.Type.medium, Ui.Skin.ink(.68f));
        body.addView(t, Ui.top(t, 14));
    }

    private void scenes() {
        label("A photo for each scene");
        LinearLayout r = Ui.row(this);
        String[] n = {"Always-on", "Lock", "Home"};
        for (int i = 0; i < 3; i++) {
            int x = i;
            LinearLayout c = Ui.col(this);
            ImageView v = new ImageView(this);
            v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            v.setImageBitmap(Catalog.thumb(this, k.pack[i]));
            v.setContentDescription("Change the photo for " + n[i]);
            Ui.round(v, 16);
            c.addView(v, Ui.lp(-1, Ui.dp(150), 0));
            TextView t = Ui.text(this, n[i], 13, Ui.Type.medium, Ui.Skin.ink(.85f));
            t.setGravity(Gravity.CENTER);
            c.addView(t, Ui.top(t, 6));
            c.setOnClickListener(w -> { Ui.tap(w); choose(x); });
            Ui.squish(c);
            LinearLayout.LayoutParams p = Ui.lp(0, -2, 1);
            if (i > 0) p.leftMargin = Ui.dp(10);
            r.addView(c, p);
        }
        body.addView(r, Ui.top(r, 8));
        if (k.set()) { View b = Ui.button(this, "Use the lock photo for all", false, () -> { k.pack = new String[]{k.pack[1], k.pack[1], k.pack[1]}; push(); fill(); }); body.addView(b, Ui.top(b, 14)); }
        seg("Always-on shows", new String[]{"Subject and clock", "Only the clock"}, k.aod, v -> { k.aod = v; show(Look.AOD); });
        seg("Clock on the home screen", new String[]{"Same", "Small", "Hidden"}, k.home, v -> { k.home = v; show(Look.HOME); });
    }

    private void show(int s) { if (scene != s) { scene = s; scenes.pick(s); live.stage.scene(s, true); } }

    private int slotPhoto;

    /** A strip of every photo there is, and the way to add one's own. */
    private void choose(int s) {
        slotPhoto = s;
        show(s);
        body.removeAllViews();
        LinearLayout r = Ui.row(this);
        r.addView(Ui.chip(this, "Back", false, this::fill));
        LinearLayout.LayoutParams p = Ui.lp(-2, -2, 0);
        p.leftMargin = Ui.dp(8);
        r.addView(Ui.chip(this, "From my gallery", true, () -> photo(1, 1)), p);
        body.addView(r);
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
        for (Look l : Catalog.mine()) all.addAll(Arrays.asList(l.pack));
        for (Catalog.Item i : Catalog.all()) all.addAll(Arrays.asList(i.look.pack));
        GridLayout g = new GridLayout(this);
        g.setColumnCount(4);
        int w = (getResources().getDisplayMetrics().widthPixels - Ui.dp(40)) / 4;
        ArrayList<ImageView> v = new ArrayList<>();
        ArrayList<String> ids = new ArrayList<>(all);
        for (String id : ids) {
            ImageView i = new ImageView(this);
            i.setScaleType(ImageView.ScaleType.CENTER_CROP);
            i.setBackgroundColor(0x14FFFFFF);
            Ui.round(i, 14);
            i.setOnClickListener(x -> { Ui.tap(x); k.pack[s] = id; push(); fill(); });
            GridLayout.LayoutParams q = new GridLayout.LayoutParams();
            q.width = w - Ui.dp(8); q.height = (w - Ui.dp(8)) * 2; q.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
            g.addView(i, q);
            v.add(i);
        }
        body.addView(g, Ui.top(g, 10));
        new Thread(() -> { for (int i = 0; i < ids.size() && !isDestroyed(); i++) { Bitmap b = Catalog.thumb(this, ids.get(i)); ImageView x = v.get(i); h.post(() -> x.setImageBitmap(b)); } }).start();
    }

    @SuppressWarnings("deprecation")
    private void photo(int n, int code) { startActivityForResult(new Intent(this, Photo.class).putExtra(Photo.COUNT, n), code); }

    @Override protected void onActivityResult(int r, int res, Intent d) {
        super.onActivityResult(r, res, d);
        if (r == 1 && res == RESULT_OK && d != null) { k.pack[slotPhoto] = d.getStringArrayListExtra(Photo.PACKS).get(0); push(); fill(); }
        if (r == 2 && BloomWallpaper.active(this)) finished();
    }

    private void lines() {
        chips("Above the time", ClockArt.INFO, k.above, v -> k.above = v);
        chips("Below the time", ClockArt.INFO, k.below, v -> k.below = v);
        seg("Where they stand", new String[]{"Around", "Corners", "Right side", "Both above"}, k.place, v -> k.place = v);
        seg("Their look", new String[]{"Clean", "Thin outline", "Clock font"}, k.line, v -> k.line = v);
        if (k.above == ClockArt.INFO_TEXT || k.below == ClockArt.INFO_TEXT) {
            label("Your text");
            EditText e = field(k.text, "Write something short");
            e.addTextChangedListener(new After(t -> { k.text = t; push(); }));
            body.addView(e, Ui.top(e, 8));
        }
        if (k.above == ClockArt.INFO_CITY || k.below == ClockArt.INFO_CITY) {
            String[] z = {"Asia/Kolkata", "Asia/Dubai", "Europe/London", "America/New_York", "America/Los_Angeles", "America/Toronto", "Asia/Tokyo", "Asia/Singapore", "Australia/Sydney", "Europe/Paris", "Europe/Moscow", "Asia/Hong_Kong", "Africa/Johannesburg", "America/Sao_Paulo"};
            String[] n = new String[z.length];
            for (int i = 0; i < z.length; i++) n[i] = z[i].substring(z[i].lastIndexOf('/') + 1).replace('_', ' ');
            if (k.city.isEmpty()) { k.city = z[2]; push(); }
            chips("City", n, Arrays.asList(z).indexOf(k.city), v -> k.city = z[v]);
        }
    }

    private EditText field(String s, String hint) {
        EditText e = new EditText(this);
        e.setText(s); e.setHint(hint); e.setTextSize(16); e.setTypeface(Ui.Type.medium); e.setTextColor(0xFFFFFFFF); e.setHintTextColor(Ui.Skin.ink(.6f));
        e.setSingleLine(true); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(Ui.dp(14)); g.setColor(0x1AFFFFFF);
        e.setBackground(g);
        e.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        return e;
    }

    interface Text { void is(String s); }
    static final class After implements TextWatcher {
        private final Text t;
        After(Text t) { this.t = t; }
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void afterTextChanged(Editable e) { t.is(e.toString()); }
    }

    /** Lays chips out like words. */
    static final class Flow extends ViewGroup {
        Flow(android.content.Context c) { super(c); }
        private int run(int w, boolean put) {
            int x = 0, y = 0, row = 0, g = Ui.dp(8);
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (!put) v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                if (x + v.getMeasuredWidth() > w && x > 0) { x = 0; y += row + g; row = 0; }
                if (put) v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
                x += v.getMeasuredWidth() + g; row = Math.max(row, v.getMeasuredHeight());
            }
            return y + row;
        }
        @Override protected void onMeasure(int w, int h) { int W = MeasureSpec.getSize(w); setMeasuredDimension(W, run(W, false)); }
        @Override protected void onLayout(boolean c, int l, int t, int r, int b) { run(r - l, true); }
    }

    // ---------------------------------------------------------------- hands

    /** One finger moves the clock when it starts on it and tilts the scene elsewhere; two resize it. */
    private final class Hands implements View.OnTouchListener {
        private float x, y;
        private boolean on, two;
        private final ScaleGestureDetector z = new ScaleGestureDetector(Studio.this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) { k.size = Math.max(.25f, Math.min(1.8f, k.size * d.getScaleFactor())); push(); return true; }
        });
        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouch(View v, MotionEvent e) {
            float w = v.getWidth(), hh = v.getHeight();
            if (open) z.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x = e.getX(); y = e.getY(); two = false;
                    float[] d = live.stage.digits();
                    on = open && Math.abs(x / w - d[0]) < d[2] + .06f && Math.abs(y / hh - d[1]) < d[3] + .04f;
                    break;
                case MotionEvent.ACTION_POINTER_DOWN: two = true; break;
                case MotionEvent.ACTION_MOVE:
                    if (two) break;
                    if (on) {
                        k.x += (e.getX() - x) / w; k.y += (e.getY() - y) / hh;
                        k.x = Math.max(.05f, Math.min(.95f, k.x)); k.y = Math.max(.06f, Math.min(.92f, k.y));
                        x = e.getX(); y = e.getY();
                        push();
                    } else live.stage.push((e.getX() - x) / w * 2, (e.getY() - y) / hh * 2);
                    break;
                case MotionEvent.ACTION_UP:
                    if (on && Math.abs(k.x - .5f) < .025f && k.x != .5f) { k.x = .5f; Ui.tap(v); push(); }
                    // fall through
                case MotionEvent.ACTION_CANCEL: live.stage.push(0, 0); break;
                default:
            }
            return true;
        }
    }

    private final Random rnd = new Random();

    /** A fresh combination that always reads well. */
    private void dice() {
        if (rnd.nextInt(3) > 0) { int x = rnd.nextInt(Poster.NAMES.length); io.execute(() -> { Look l = k.copy(); pose(l, x); h.post(() -> { k = l; push(); if (open && tab > 0) fill(); }); }); return; }
        k.rot = 0; k.fade = 0; k.back = 0; k.split = false; k.place = 0; k.line = 0; k.x = .5f; k.y = .2f; k.above = 1; k.below = 0;
        k.font = Fonts.ALL[rnd.nextInt(Fonts.ALL.length)].id;
        k.weight = 300 + rnd.nextInt(6) * 100;
        k.material = rnd.nextInt(MATERIAL.length);
        int[] c = PAIRS[rnd.nextInt(10)];
        k.c1 = c[0]; k.c2 = c[1];
        k.angle = rnd.nextInt(8) * 45;
        k.layout = rnd.nextInt(4);
        k.size = k.layout == 1 || k.layout == 3 ? .62f : .84f;
        k.stretch = rnd.nextInt(3) == 0 ? 1.5f : 1;
        k.alpha = 1;
        push();
        if (open) fill();
    }

    // ---------------------------------------------------------------- use

    private void use() {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(0x99000000);
        f.setOnClickListener(v -> root.removeView(f));
        Ui.Pane p = Ui.card(this);
        p.solid = 0xFF16111F;
        p.setClickable(true);
        TextView t = Ui.text(this, "Use " + (k.name.isEmpty() ? "this Bloom" : k.name), 21, Ui.Type.bold, 0xFFFFFFFF);
        p.addView(t);
        option(p, f, "Everywhere", "Always-on, lock and home, moving into each other", true, () -> { P.set(P.LOOK, k.json()); everywhere(); });
        option(p, f, "Live wallpaper", "Home screen, and lock screen where your phone allows it", false, () -> { P.set(P.LOOK, k.json()); wallpaper(); });
        option(p, f, "Lock photo", "A still picture without motion, for phones that refuse live lock screens", false, this::photoOnly);
        option(p, f, "Save to Mine", "Keep it for later", false, () -> save(true));
        FrameLayout.LayoutParams q = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        q.setMargins(Ui.dp(12), 0, Ui.dp(12), Ui.dp(34));
        f.addView(p, q);
        root.addView(f, new FrameLayout.LayoutParams(-1, -1));
        p.setTranslationY(Ui.dp(300));
        p.animate().translationY(0).setDuration(380).setInterpolator(Ui.EASE).start();
    }

    private void option(LinearLayout p, View f, String a, String b, boolean main, Runnable r) {
        Ui.Pane c = new Ui.Pane(this);
        c.rad = 18;
        if (main) { c.solid = Ui.Skin.s.accent; c.edge = 0; }
        c.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(13));
        c.addView(Ui.text(this, a, 16.5f, Ui.Type.bold, main ? Ui.Skin.s.onAccent : 0xFFFFFFFF));
        TextView t = Ui.text(this, b, 13.5f, Ui.Type.medium, main ? 0xCC1D0B33 : Ui.Skin.ink(.72f));
        c.addView(t, Ui.top(t, 2));
        c.setOnClickListener(v -> { Ui.tap(v); root.removeView(f); r.run(); });
        Ui.squish(c);
        p.addView(c, Ui.top(c, p.getChildCount() == 1 ? 16 : 10));
    }

    private void save(boolean say) {
        if (!k.id.startsWith("m_")) { k.id = "m_" + Long.toString(System.currentTimeMillis(), 36); if (k.name.isEmpty()) k.name = "My Bloom"; }
        Look l = k.copy();
        new Thread(() -> { Catalog.save(getApplicationContext(), l); if (say) h.post(() -> say("Saved to Mine")); }).start();
    }

    private void say(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    /** Own photos are kept under Mine as well, so a design in use can always be found again. */
    private void keep() { for (String p : k.pack) if (Pack.mine(p)) { save(false); return; } }

    private void everywhere() {
        P.set(P.ON, true);
        P.set(P.LOCK, true);
        AodService.sync(this);
        wallpaper();
    }

    @SuppressWarnings("deprecation")
    private void wallpaper() {
        keep();
        if (BloomWallpaper.active(this)) { BloomWallpaper.changed(); finished(); return; }
        try { startActivityForResult(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(this, BloomWallpaper.class)), 2); }
        catch (RuntimeException e) {
            try { startActivityForResult(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER), 2); }
            catch (RuntimeException x) { say("This phone has no live wallpapers, so the photo is set instead"); photoOnly(); }
        }
    }

    private void finished() {
        if (P.on() && !Setup.ready(this)) startActivity(new Intent(this, MainActivity.class).putExtra(MainActivity.PAGE, 2).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        else say("Bloom is set");
        finish();
    }

    private void photoOnly() {
        keep();
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int w = m.widthPixels, hh = root.getHeight();
        Look l = k.copy();
        new Thread(() -> {
            Bitmap b = Painter.still(getApplicationContext(), l, Look.LOCK, w, hh, 0, 0, false);
            boolean ok = false;
            if (b != null) try { WallpaperManager.getInstance(this).setBitmap(b, null, true, WallpaperManager.FLAG_LOCK); ok = true; } catch (java.io.IOException | RuntimeException e) { android.util.Log.w("Bloom", "lock photo", e); }
            boolean y = ok;
            h.post(() -> say(y ? "Lock photo set" : "This phone did not accept the photo"));
        }).start();
    }
}
