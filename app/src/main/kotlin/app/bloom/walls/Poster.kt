package app.bloom.walls

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color

/** Ready compositions: a huge clock that belongs to the picture, with the subject stepping out of it. */
object Poster {
    val NAMES = arrayOf("Tall glass", "Side stack", "Rising fade", "Sideways", "Swing", "Colour pop", "Halo", "Neon wall")

    /** Arranges the design; pal holds the strongest colours of the photo. Returns how much of the clock the subject covers, or -1 when it only fits in front. */
    fun apply(c: Context, l: Look, kind: Int, pal: IntArray): Float {
        val a = if (pal.size > 0) pal[0] else 0xFFFFFFFF.toInt()
        val b = if (pal.size > 1) pal[1] else a
        l.weight = 800; l.stretch = 1f; l.spacing = 0f; l.x = .5f; l.rot = 0f; l.fade = 0f; l.split = false; l.back = 0; l.alpha = 1f; l.angle = 90f
        l.depth = 0; l.above = 1; l.below = 0; l.place = 0; l.line = 0; l.c1 = 0xFFFFFFFF.toInt(); l.c2 = 0xFFFFFFFF.toInt(); l.shadow = true; l.tone = 0; l.blur = 0f
        when (kind) {
            0 -> { l.font = "sixcaps"; l.layout = 2; l.size = .84f; l.material = 1; l.c2 = pale(a, .22f); l.above = 7; l.below = 8; l.place = 1; l.spacing = .05f }
            1 -> { l.font = "sixcaps"; l.layout = 1; l.size = .38f; l.x = .23f; l.split = true; l.material = 0; l.c2 = pale(a, .18f); l.above = 7; l.below = 8; l.place = 2; l.fade = .30f; l.back = 1 }
            2 -> { l.font = "shoulders"; l.weight = 900; l.layout = 0; l.size = .9f; l.stretch = 1.35f; l.material = 0; l.fade = .95f; l.above = 8; l.below = 9; l.place = 3; l.line = 1 }
            3 -> { l.font = "anton"; l.layout = 2; l.size = 1.2f; l.stretch = .8f; l.rot = -90f; l.x = .225f; l.split = true; l.material = 0; l.c1 = 0xFFF3F0EC.toInt(); l.c2 = 0xFF0B0B0E.toInt(); l.back = 2; l.b1 = deep(a, .88f); l.b2 = 0xFF0D1213.toInt(); l.above = 10; l.place = 2; l.line = 2 }
            4 -> { l.font = "oxanium"; l.layout = 1; l.size = 1.05f; l.stretch = 1.1f; l.rot = -30f; l.split = true; l.material = 0; l.c1 = deep(a, .80f); l.c2 = 0xFFFFFFFF.toInt(); l.back = 3; l.b1 = deep(a, .92f); l.b2 = 0xFF071015.toInt(); l.above = 0 }
            5 -> { l.font = "anton"; l.layout = 0; l.size = .9f; l.stretch = 1.5f; l.material = 0; l.c1 = pale(a, .55f); l.c2 = a; l.back = 1 }
            6 -> { l.font = "bebas"; l.layout = 2; l.size = .88f; l.stretch = 1.5f; l.material = 1; l.glass = .8f; l.c1 = 0xFFFFFFFF.toInt(); l.c2 = pale(b, .3f); l.back = 5; l.b1 = a; l.b2 = 0xFF08060E.toInt() }
            else -> { l.font = "righteous"; l.layout = 1; l.size = .80f; l.material = 3; l.c1 = a; l.c2 = b; l.split = true }
        }
        return fit(c, l)
    }

    private const val MW = 135
    private const val MH = 270
    private var had = ""
    private var mask: ByteArray? = null

    /** The finished cutouts, small. With a photo for each scene they lie on top of each other, so one clock suits them all. */
    @Synchronized private fun mask(c: Context, vararg packs: String): ByteArray {
        val each = linkedSetOf(*packs)
        each.remove("")
        val key = each.toString()
        val kept = mask
        if (key == had && kept != null) return kept
        val m = ByteArray(MW * MH)
        for (pack in each) {
            val o = android.graphics.BitmapFactory.Options()
            o.inSampleSize = 2; o.inScaled = false
            try {
                Pack.open(c, pack, "m").use { s ->
                    val b: Bitmap? = android.graphics.BitmapFactory.decodeStream(s, null, o)
                    if (b != null) { for (y in 0 until MH) for (x in 0 until MW) if (Color.green(b.getPixel(x * b.width / 2 / MW, y * b.height / MH)) > 110) m[y * MW + x] = 1 }
                }
            } catch (ignored: java.io.IOException) { }
            catch (ignored: RuntimeException) { }
        }
        had = key; mask = m
        return m
    }

    /**
     * Tries every height and a few sizes and keeps the best: as large as possible, the subject clearly stepping over the
     * digits, yet every digit still easy to read, nothing over the edge, and room for the small lines.
     */
    fun fit(c: Context, l: Look): Float {
        val m = mask(c, *l.pack)
        val room = if (l.rot != 0f) .07f else if (l.place == 0 || l.place == 2) .115f else if (l.place == 1) .125f else .175f
        val size = l.size
        val x0 = l.x
        var best = -9f
        var bs = 0f
        var by = 0f
        var bx = x0
        var bc = 0f
        val side = l.layout == 1 && l.rot == 0f && Math.abs(x0 - .5f) > .1f
        ClockArt.widest.set(true)
        try {
            var s = 1f
            while (s > .5f) {
                for (flip in 0 until (if (side) 2 else 1)) {
                    l.size = size * s; l.y = .5f; l.x = if (flip == 0) x0 else 1 - x0
                    val k = ClockArt.draw(c, l, 270, 600)
                    // What the edge of the screen forced, not what was asked for.
                    val px = k.cx
                    val sin = Math.sin(Math.toRadians(l.rot.toDouble())).toFloat()
                    val cos = Math.cos(Math.toRadians(l.rot.toDouble())).toFloat()
                    var n = 0
                    val ux = FloatArray(k.w * k.h / 4 + 1)
                    val uy = FloatArray(ux.size)
                    val bin = ByteArray(ux.size)
                    val ink = FloatArray(4)
                    val px8 = k.px!!
                    for (j in 0 until k.h step 2) for (i in 0 until k.w step 2) {
                        val q = (j * k.w + i) * 4
                        if ((px8.get(q).toInt() and 255) + (px8.get(q + 1).toInt() and 255) < 128 || n >= ux.size) continue
                        val dx = k.left + i / 270f - px
                        val dy = (k.top + j / 600f - k.cy) * 600 / 270f
                        val u = (dx * cos + dy * sin) / k.lw
                        val v = (dy * cos - dx * sin) / k.lh
                        bin[n] = (if (k.tall) (if (v > k.cut) 2 else 0) + (if (u > 0) 1 else 0) else Math.max(0, Math.min(3, ((u + 1) * 2).toInt()))).toByte()
                        ux[n] = k.left + i / 270f; uy[n] = k.top + j / 600f - k.cy; ink[bin[n].toInt()]++; n++
                    }
                    if (n == 0) continue
                    var y = room + k.hh
                    while (y + k.hh < .86f) {
                        val cov = FloatArray(4)
                        var all = 0f
                        for (i in 0 until n) {
                            val a = ((.5f + (ux[i] - .5f) * .9f / 1.03f) * MW).toInt()
                            val b = ((.5f + (uy[i] + y - .5f) / 1.03f) * MH).toInt()
                            if (a >= 0 && a < MW && b >= 0 && b < MH && m[b * MW + a].toInt() != 0) { cov[bin[i].toInt()]++; all++ }
                        }
                        var worst = 0f
                        for (i in 0 until 4) worst = Math.max(worst, cov[i] / Math.max(1f, ink[i]))
                        all /= n
                        if (worst > .31f) { y += .0125f; continue }
                        val score = s * 1.1f + Math.min(all, .17f) * 3.2f - Math.max(0f, worst - .22f) * 2.4f - Math.max(0f, y - .45f) * 5 - Math.max(0f, y - .33f) * (if (l.rot != 0f || side) .3f else .9f) - flip * .03f
                        if (score > best) { best = score; bs = s; by = y; bx = l.x; bc = all }
                        y += .0125f
                    }
                }
                s -= .08f
            }
        } finally { ClockArt.widest.remove() }
        if (best > -9) { l.size = size * bs; l.x = bx; l.y = by; if (bx != x0) l.place = 3; return bc }
        // The subject fills the picture: a smaller clock low in front of it, never across the face.
        l.size = Math.min(size, .7f) * (if (l.layout == 1) .8f else 1f); l.x = .5f; l.y = .80f; l.rot = 0f; l.depth = 1; l.fade = 0f; l.place = 0; l.above = 1; l.below = 0
        if (l.stretch > 1) l.stretch = 1f
        return -1f
    }

    fun pale(c: Int, s: Float): Int { val h = FloatArray(3); Color.colorToHSV(c, h); h[1] = Math.min(h[1], s); h[2] = 1f; return Color.HSVToColor(h) }
    fun deep(c: Int, v: Float): Int { val h = FloatArray(3); Color.colorToHSV(c, h); h[1] = if (h[1] < .12f) h[1] else Math.max(.80f, h[1]); h[2] = v; return Color.HSVToColor(h) }

    /** The strongest different hues in the photo, brightened so they read as a clock. */
    fun colours(b: Bitmap?): IntArray {
        if (b == null) return IntArray(0)
        val t = Bitmap.createScaledBitmap(b, 40, 80, true)
        val score = FloatArray(12)
        val hsv = FloatArray(3)
        val sum = Array(12) { FloatArray(3) }
        for (y in 0 until 80) for (x in 0 until 40) {
            Color.colorToHSV(t.getPixel(x, y), hsv)
            val w = hsv[1] * hsv[1] * hsv[2]
            val i = (hsv[0] / 30).toInt() % 12
            score[i] += w; sum[i][0] += hsv[0] * w; sum[i][1] += hsv[1] * w; sum[i][2] += hsv[2] * w
        }
        val out = IntArray(4)
        for (n in 0 until 4) {
            var best = 0
            for (i in 1 until 12) if (score[i] > score[best]) best = i
            val w = Math.max(.001f, score[best])
            out[n] = Color.HSVToColor(floatArrayOf(sum[best][0] / w, Math.min(.85f, sum[best][1] / w), Math.max(.92f, sum[best][2] / w)))
            score[best] = -1f
        }
        return out
    }
}
