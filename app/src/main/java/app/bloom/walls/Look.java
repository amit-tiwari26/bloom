package app.bloom.walls;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** One finished design: which photos, and how the clock, motion and scenes behave. Plain data, saved as JSON. */
final class Look implements Cloneable {
    static final int AOD = 0, LOCK = 1, HOME = 2;

    String id = "", name = "";
    /** The photo for each scene. All three are the same for a single-photo wallpaper. */
    String[] pack = {"", "", ""};

    String font = "outfit";
    int weight = 600;
    int material = 1;
    int c1 = 0xFFFFFFFF, c2 = 0xFFFFFFFF;
    float angle = 90, alpha = 1;
    float x = .5f, y = .2f, size = .8f, stretch = 1, spacing = 0;
    /** 0 one line, 1 stacked, 2 no colon, 3 staggered. */
    int layout = 0;
    /** 0 behind the subject, 1 in front, 2 minutes in front, 3 hours in front. */
    int depth = 0;
    /** 0 as the phone, 1 twelve hour, 2 twenty-four hour. */
    int hours = 0;
    /** 0 1 2 3, or Devanagari. */
    int digits = 0;
    boolean shadow = true;

    /** Lines above and below the time. */
    int above = 1, below = 0;
    String text = "", city = "";

    /** Turn of the whole clock in degrees, and how much its feet melt away. */
    float rot = 0, fade = 0;
    /** Hours in the first colour and minutes in the second, instead of a blend. */
    boolean split = false;
    /** Small lines: 0 above and below, 1 two corners, 2 right side, 3 both above. */
    int place = 0;
    /** Small lines: 0 clean, 1 thin outline, 2 the clock's own font. */
    int line = 0;
    /** Behind the subject: 0 the photo, 1 the photo without colour, 2 two halves, 3 stripes, 4 plain, 5 halo. */
    int back = 0, b1 = 0xFFE3151F, b2 = 0xFF0D1213;

    /** With only the home photo changed, what stands behind the subject on the other two scenes; -1 = the same. */
    int ob = -1, o1 = 0, o2 = 0;

    float tilt = 0;
    /** Liquid glass: 0 perfectly clear, 1 frosted. */
    float glass = .25f;
    /** What drifts behind the subject: 0 nothing, 1 glow, 2 snow, 3 rain, 4 stars, 5 petals, 6 leaves; and whether it is on. */
    int fx = 1;
    boolean live = true;
    static final String[] FX = {"Nothing", "Glow", "Snow", "Rain", "Stars", "Petals", "Leaves"};
    int tone = 0;
    float blur = 0;
    /** Clock on the home screen: 0 same, 1 small, 2 hidden. */
    int home = 0;
    /** Always-on: 0 subject and clock, 1 clock only. */
    int aod = 0;

    static Look of(String id) { Look l = new Look(); l.id = id; l.pack = new String[]{id, id, id}; return l; }

    boolean set() { return !pack[0].equals(pack[1]) || !pack[1].equals(pack[2]); }

    Look copy() {
        try { Look l = (Look) clone(); l.pack = pack.clone(); return l; } catch (CloneNotSupportedException e) { throw new AssertionError(e); }
    }

    String json() {
        try {
            return new JSONObject().put("id", id).put("name", name).put("pack", new JSONArray().put(pack[0]).put(pack[1]).put(pack[2]))
                    .put("font", font).put("weight", weight).put("material", material).put("c1", c1).put("c2", c2).put("angle", angle).put("alpha", alpha)
                    .put("x", x).put("y", y).put("size", size).put("stretch", stretch).put("spacing", spacing).put("layout", layout).put("depth", depth)
                    .put("hours", hours).put("digits", digits).put("shadow", shadow).put("above", above).put("below", below).put("text", text).put("city", city)
                    .put("tilt", tilt).put("fx", fx).put("live", live).put("tone", tone).put("blur", blur).put("home", home).put("aod", aod)
                    .put("rot", rot).put("fade", fade).put("split", split).put("place", place).put("line", line).put("back", back).put("b1", b1).put("b2", b2).put("glass", glass).put("ob", ob).put("o1", o1).put("o2", o2).put("v", 3).toString();
        } catch (JSONException e) { return "{}"; }
    }

    static Look from(String s) {
        Look l = new Look();
        try {
            JSONObject o = new JSONObject(s);
            l.id = o.optString("id"); l.name = o.optString("name");
            JSONArray p = o.optJSONArray("pack");
            for (int i = 0; i < 3; i++) l.pack[i] = p == null ? l.id : p.getString(i);
            l.font = o.optString("font", l.font); l.weight = o.optInt("weight", l.weight); l.material = o.optInt("material", l.material);
            l.c1 = o.optInt("c1", l.c1); l.c2 = o.optInt("c2", l.c1); l.angle = f(o, "angle", l.angle); l.alpha = f(o, "alpha", 1);
            l.x = f(o, "x", l.x); l.y = f(o, "y", l.y); l.size = f(o, "size", l.size); l.stretch = f(o, "stretch", 1); l.spacing = f(o, "spacing", 0);
            l.layout = o.optInt("layout"); l.depth = o.optInt("depth"); l.hours = o.optInt("hours"); l.digits = o.optInt("digits"); l.shadow = o.optBoolean("shadow", true);
            l.above = o.optInt("above", 1); l.below = o.optInt("below"); l.text = o.optString("text"); l.city = o.optString("city");
            l.tone = o.optInt("tone"); l.blur = f(o, "blur", 0); l.home = o.optInt("home"); l.aod = o.optInt("aod");
            l.rot = f(o, "rot", 0); l.fade = f(o, "fade", 0); l.split = o.optBoolean("split"); l.place = o.optInt("place"); l.line = o.optInt("line");
            l.back = o.optInt("back"); l.b1 = o.optInt("b1", l.b1); l.b2 = o.optInt("b2", l.b2);
            l.ob = o.optInt("ob", -1); l.o1 = o.optInt("o1"); l.o2 = o.optInt("o2");
            l.glass = Math.max(0, Math.min(1, f(o, "glass", .35f)));
            // Frosted used to be a material of its own.
            if (l.material == 2) { l.material = 1; l.glass = 1; }
            // Tilt belongs to the phone, not to a design: one switch for all of them. A design from before 1.5.2 has no effect of its own: ours get theirs, own photos stay as they were.
            l.fx = o.optInt("fx", 1); l.live = o.optBoolean("live", true);
            if (o.has("v") && o.optInt("v") < 3) { int n = Catalog.effect(l.pack[HOME]); l.fx = Math.max(1, n); l.live = n > 0; }
            l.fx = Math.max(0, Math.min(FX.length - 1, l.fx));
            // Before 1.4 the clock on the home screen was small and stood above the subject.
            if (o.optInt("v") < 2 && l.home == 1) l.home = 0;
        } catch (JSONException e) { android.util.Log.w("Bloom", "bad look", e); }
        return l;
    }

    private static float f(JSONObject o, String k, float d) { return (float) o.optDouble(k, d); }

    /** True when the clock picture itself has to be drawn again for this change. */
    boolean sameArt(Look o) {
        return o != null && font.equals(o.font) && weight == o.weight && size == o.size && stretch == o.stretch && spacing == o.spacing && layout == o.layout
                && x == o.x && y == o.y && depth == o.depth && hours == o.hours && digits == o.digits && above == o.above && below == o.below && text.equals(o.text) && city.equals(o.city) && rot == o.rot && place == o.place && line == o.line;
    }
}
