package app.bloom.walls

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface

/** The clock fonts. All are open-licence; those marked variable can take any weight between their two limits. */
object Fonts {
    class F(val id: String, val name: String, val lo: Int, val hi: Int) {
        fun variable(): Boolean = hi > lo
    }

    val ALL = arrayOf(
        F("outfit", "Outfit", 100, 900), F("inter", "Inter", 100, 900), F("bricolage", "Bricolage", 200, 800), F("unbounded", "Unbounded", 200, 900),
        F("shoulders", "Shoulders", 100, 900), F("bebas", "Bebas", 0, 0), F("anton", "Anton", 0, 0), F("sixcaps", "Six Caps", 0, 0),
        F("playfair", "Playfair", 400, 900), F("bodoni", "Bodoni", 400, 900), F("rozha", "Rozha", 0, 0), F("fredoka", "Fredoka", 300, 700),
        F("orbitron", "Orbitron", 400, 900), F("oxanium", "Oxanium", 200, 800), F("zendots", "Zen Dots", 0, 0), F("audiowide", "Audiowide", 0, 0),
        F("righteous", "Righteous", 0, 0), F("bungee", "Bungee", 0, 0), F("monoton", "Monoton", 0, 0), F("glitch", "Glitch", 0, 0),
        F("climate", "Climate", 0, 0), F("mono", "Major Mono", 0, 0), F("pacifico", "Pacifico", 0, 0))

    fun get(id: String): F { for (f in ALL) if (f.id == id) return f; return ALL[0] }

    private val cache = HashMap<String, Typeface>()

    @Synchronized fun face(c: Context, id: String, weight: Int): Typeface {
        val f = get(id)
        val w = if (f.variable()) Math.max(f.lo, Math.min(f.hi, Math.round(weight / 25f) * 25)) else 0
        val k = f.id + w
        var t: Typeface? = cache[k]
        if (t != null) return t
        try {
            if (android.os.Build.VERSION.SDK_INT < 26) { // these phones know no in-between weights, so there is a plain and a bold one
                t = Typeface.createFromAsset(c.assets, "fonts/" + f.id + ".ttf")
                if (w >= 600) t = Typeface.create(t, Typeface.BOLD)
                cache[k] = t!!
                return t
            }
            val b = Typeface.Builder(c.assets, "fonts/" + f.id + ".ttf")
            if (w > 0) b.setFontVariationSettings("'wght' $w")
            t = b.build()
        } catch (e: RuntimeException) { android.util.Log.w("Bloom", "font $id", e) }
        val r = t ?: Typeface.DEFAULT_BOLD
        if (cache.size > 80) cache.clear()
        cache[k] = r
        return r
    }

    fun ui(p: Paint, c: Context, weight: Int) { p.typeface = face(c, "outfit", weight) }
}
