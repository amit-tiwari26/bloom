package app.bloom.walls;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import java.util.HashMap;

/** The clock fonts. All are open-licence; those marked variable can take any weight between their two limits. */
final class Fonts {
    static final class F {
        final String id, name; final int lo, hi;
        F(String id, String name, int lo, int hi) { this.id = id; this.name = name; this.lo = lo; this.hi = hi; }
        boolean variable() { return hi > lo; }
    }

    static final F[] ALL = {
            new F("outfit", "Outfit", 100, 900), new F("inter", "Inter", 100, 900), new F("bricolage", "Bricolage", 200, 800), new F("unbounded", "Unbounded", 200, 900),
            new F("shoulders", "Shoulders", 100, 900), new F("bebas", "Bebas", 0, 0), new F("anton", "Anton", 0, 0), new F("sixcaps", "Six Caps", 0, 0),
            new F("playfair", "Playfair", 400, 900), new F("bodoni", "Bodoni", 400, 900), new F("rozha", "Rozha", 0, 0), new F("fredoka", "Fredoka", 300, 700),
            new F("orbitron", "Orbitron", 400, 900), new F("oxanium", "Oxanium", 200, 800), new F("zendots", "Zen Dots", 0, 0), new F("audiowide", "Audiowide", 0, 0),
            new F("righteous", "Righteous", 0, 0), new F("bungee", "Bungee", 0, 0), new F("monoton", "Monoton", 0, 0), new F("glitch", "Glitch", 0, 0),
            new F("climate", "Climate", 0, 0), new F("mono", "Major Mono", 0, 0), new F("pacifico", "Pacifico", 0, 0)};

    static F get(String id) { for (F f : ALL) if (f.id.equals(id)) return f; return ALL[0]; }

    private static final HashMap<String, Typeface> cache = new HashMap<>();

    static synchronized Typeface face(Context c, String id, int weight) {
        F f = get(id);
        int w = f.variable() ? Math.max(f.lo, Math.min(f.hi, Math.round(weight / 25f) * 25)) : 0;
        String k = f.id + w;
        Typeface t = cache.get(k);
        if (t != null) return t;
        try {
            if (android.os.Build.VERSION.SDK_INT < 26) { // these phones know no in-between weights, so there is a plain and a bold one
                t = Typeface.createFromAsset(c.getAssets(), "fonts/" + f.id + ".ttf");
                if (w >= 600) t = Typeface.create(t, Typeface.BOLD);
                cache.put(k, t);
                return t;
            }
            Typeface.Builder b = new Typeface.Builder(c.getAssets(), "fonts/" + f.id + ".ttf");
            if (w > 0) b.setFontVariationSettings("'wght' " + w);
            t = b.build();
        } catch (RuntimeException e) { android.util.Log.w("Bloom", "font " + id, e); }
        if (t == null) t = Typeface.DEFAULT_BOLD;
        if (cache.size() > 80) cache.clear();
        cache.put(k, t);
        return t;
    }

    static void ui(Paint p, Context c, int weight) { p.setTypeface(face(c, "outfit", weight)); }
}
