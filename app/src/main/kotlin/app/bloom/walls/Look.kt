package app.bloom.walls

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One finished design: which photos, and how the clock, motion and scenes behave. Plain data, saved as JSON. */
class Look : Cloneable {
    var id = ""
    var name = ""
    /** The photo for each scene. All three are the same for a single-photo wallpaper. */
    var pack: Array<String> = arrayOf("", "", "")

    var font = "outfit"
    var weight = 600
    var material = 1
    var c1 = 0xFFFFFFFF.toInt()
    var c2 = 0xFFFFFFFF.toInt()
    var angle = 90f
    var alpha = 1f
    var x = .5f
    var y = .2f
    var size = .8f
    var stretch = 1f
    var spacing = 0f
    /** 0 one line, 1 stacked, 2 no colon, 3 staggered. */
    var layout = 0
    /** 0 behind the subject, 1 in front, 2 minutes in front, 3 hours in front. */
    var depth = 0
    /** 0 as the phone, 1 twelve hour, 2 twenty-four hour. */
    var hours = 0
    /** 0 1 2 3, or Devanagari. */
    var digits = 0
    var shadow = true

    /** Lines above and below the time. */
    var above = 1
    var below = 0
    var text = ""
    var city = ""

    /** Turn of the whole clock in degrees, and how much its feet melt away. */
    var rot = 0f
    var fade = 0f
    /** Hours in the first colour and minutes in the second, instead of a blend. */
    var split = false
    /** Small lines: 0 above and below, 1 two corners, 2 right side, 3 both above. */
    var place = 0
    /** Small lines: 0 clean, 1 thin outline, 2 the clock's own font. */
    var line = 0
    /** Behind the subject: 0 the photo, 1 the photo without colour, 2 two halves, 3 stripes, 4 plain, 5 halo. */
    var back = 0
    var b1 = 0xFFE3151F.toInt()
    var b2 = 0xFF0D1213.toInt()

    /** With only the home photo changed, what stands behind the subject on the other two scenes; -1 = the same. */
    var ob = -1
    var o1 = 0
    var o2 = 0

    var tilt = 0f
    /** Liquid glass: 0 perfectly clear, 1 frosted. */
    var glass = .25f
    /** What drifts behind the subject: 0 nothing, 1 glow, 2 snow, 3 rain, 4 stars, 5 petals, 6 leaves; and whether it is on. */
    var fx = 1
    var live = true
    var tone = 0
    var blur = 0f
    /** Clock on the home screen: 0 same, 1 small, 2 hidden. */
    var home = 0
    /** Always-on: 0 subject and clock, 1 clock only. */
    var aod = 0

    fun set(): Boolean = pack[0] != pack[1] || pack[1] != pack[2]

    fun copy(): Look {
        try { val l = clone() as Look; l.pack = pack.clone(); return l } catch (e: CloneNotSupportedException) { throw AssertionError(e) }
    }

    fun json(): String {
        try {
            // Floats go in as doubles: put as they are, they would be written with other digits.
            return JSONObject().put("id", id).put("name", name).put("pack", JSONArray().put(pack[0]).put(pack[1]).put(pack[2]))
                .put("font", font).put("weight", weight).put("material", material).put("c1", c1).put("c2", c2).put("angle", angle.toDouble()).put("alpha", alpha.toDouble())
                .put("x", x.toDouble()).put("y", y.toDouble()).put("size", size.toDouble()).put("stretch", stretch.toDouble()).put("spacing", spacing.toDouble()).put("layout", layout).put("depth", depth)
                .put("hours", hours).put("digits", digits).put("shadow", shadow).put("above", above).put("below", below).put("text", text).put("city", city)
                .put("tilt", tilt.toDouble()).put("fx", fx).put("live", live).put("tone", tone).put("blur", blur.toDouble()).put("home", home).put("aod", aod)
                .put("rot", rot.toDouble()).put("fade", fade.toDouble()).put("split", split).put("place", place).put("line", line).put("back", back).put("b1", b1).put("b2", b2).put("glass", glass.toDouble()).put("ob", ob).put("o1", o1).put("o2", o2).put("v", 3).toString()
        } catch (e: JSONException) { return "{}" }
    }

    /** True when the clock picture itself has to be drawn again for this change. */
    fun sameArt(o: Look?): Boolean {
        return o != null && font == o.font && weight == o.weight && size == o.size && stretch == o.stretch && spacing == o.spacing && layout == o.layout
            && x == o.x && y == o.y && depth == o.depth && hours == o.hours && digits == o.digits && above == o.above && below == o.below && text == o.text && city == o.city && rot == o.rot && place == o.place && line == o.line
    }

    companion object {
        const val AOD = 0
        const val LOCK = 1
        const val HOME = 2
        val FX = arrayOf("Nothing", "Glow", "Snow", "Rain", "Stars", "Petals", "Leaves")

        fun of(id: String): Look { val l = Look(); l.id = id; l.pack = arrayOf(id, id, id); return l }

        fun from(s: String): Look {
            val l = Look()
            try {
                val o = JSONObject(s)
                l.id = o.optString("id"); l.name = o.optString("name")
                val p = o.optJSONArray("pack")
                for (i in 0 until 3) l.pack[i] = if (p == null) l.id else p.getString(i)
                l.font = o.optString("font", l.font); l.weight = o.optInt("weight", l.weight); l.material = o.optInt("material", l.material)
                l.c1 = o.optInt("c1", l.c1); l.c2 = o.optInt("c2", l.c1); l.angle = f(o, "angle", l.angle); l.alpha = f(o, "alpha", 1f)
                l.x = f(o, "x", l.x); l.y = f(o, "y", l.y); l.size = f(o, "size", l.size); l.stretch = f(o, "stretch", 1f); l.spacing = f(o, "spacing", 0f)
                l.layout = o.optInt("layout"); l.depth = o.optInt("depth"); l.hours = o.optInt("hours"); l.digits = o.optInt("digits"); l.shadow = o.optBoolean("shadow", true)
                l.above = o.optInt("above", 1); l.below = o.optInt("below"); l.text = o.optString("text"); l.city = o.optString("city")
                l.tone = o.optInt("tone"); l.blur = f(o, "blur", 0f); l.home = o.optInt("home"); l.aod = o.optInt("aod")
                l.rot = f(o, "rot", 0f); l.fade = f(o, "fade", 0f); l.split = o.optBoolean("split"); l.place = o.optInt("place"); l.line = o.optInt("line")
                l.back = o.optInt("back"); l.b1 = o.optInt("b1", l.b1); l.b2 = o.optInt("b2", l.b2)
                l.ob = o.optInt("ob", -1); l.o1 = o.optInt("o1"); l.o2 = o.optInt("o2")
                l.glass = Math.max(0f, Math.min(1f, f(o, "glass", .35f)))
                // Frosted used to be a material of its own.
                if (l.material == 2) { l.material = 1; l.glass = 1f }
                // Tilt belongs to the phone, not to a design: one switch for all of them. A design from before 1.5.2 has no effect of its own: ours get theirs, own photos stay as they were.
                l.fx = o.optInt("fx", 1); l.live = o.optBoolean("live", true)
                if (o.has("v") && o.optInt("v") < 3) { val n = Catalog.effect(l.pack[HOME]); l.fx = Math.max(1, n); l.live = n > 0 }
                l.fx = Math.max(0, Math.min(FX.size - 1, l.fx))
                // Before 1.4 the clock on the home screen was small and stood above the subject.
                if (o.optInt("v") < 2 && l.home == 1) l.home = 0
            } catch (e: JSONException) { android.util.Log.w("Bloom", "bad look", e) }
            return l
        }

        private fun f(o: JSONObject, k: String, d: Float): Float = o.optDouble(k, d.toDouble()).toFloat()
    }
}
