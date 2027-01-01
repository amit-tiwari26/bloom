package app.bloom.walls

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Turns any photo into a scene with real depth: framed for a phone, subject cut out, background painted in behind it. */
class Build3D(c: Context, private val say: Say) {
    fun interface Say { fun say(s: String) }
    /** The framed photo, shown while the slower work goes on. */
    fun interface Framed { fun shot(b: Bitmap) }
    class Made {
        lateinit var id: String
        lateinit var shot: Bitmap
        lateinit var mask: FloatArray
        var cut = false
    }

    private val c: Context = c.applicationContext
    private val h = Handler(Looper.getMainLooper())
    /** The cutout tool did not come; other pictures do not wait for it again. */
    private var without = false
    @Volatile var stop = false

    /** Null when it did not work out. Call away from the main thread. The source is recycled. */
    fun make(src: Bitmap, framed: Boolean, f: Framed?): Made? {
        try {
            var shot = src
            if (!framed) {
                say.say("Finding the subject")
                var whole = mask(src)
                if (whole == null) {
                    val far = Layers.depth(c, src)
                    if (far != null) whole = Layers.scale(Layers.byDepth(src, far, -1f), Layers.MW, Layers.MH, 1, 720, high(src))
                }
                shot = Framing.auto(src, whole)
                src.recycle()
            }
            if (stop) return null
            f?.shot(shot)
            val m = mask(shot)
            say.say("Adding depth")
            val d = Layers.depth(c, shot)
            val r = Made()
            r.shot = shot; r.cut = m != null
            r.mask = if (m != null) Layers.scale(m, 720, 1440, 1, Layers.MW, Layers.MH) else if (d != null) Layers.byDepth(shot, d, -1f) else FloatArray(Layers.MW * Layers.MH)
            r.id = "u_" + System.currentTimeMillis().toString(36)
            if (stop) return null
            return if (Layers.write(c, r.id, shot, r.mask, d ?: Layers.flat())) r else null
        } catch (e: InterruptedException) { Thread.currentThread().interrupt(); return null }
        catch (e: Throwable) { android.util.Log.w("Bloom", "photo", e); return null }
    }

    /** Waits for the cutout; null when there is no clear subject. */
    private fun mask(b: Bitmap): FloatArray? {
        if (without) return null
        val `in` = Bitmap.createScaledBitmap(b, 720, high(b), true)
        val l = CountDownLatch(1)
        val out = arrayOfNulls<FloatArray>(1)
        val k = arrayOfNulls<Cutter>(1)
        h.post { val x = Cutter(c); k[0] = x; x.run(`in`, { s -> say.say(s) }, { m, _ -> out[0] = m; if (m == null && !x.worked()) without = true; l.countDown() }) }
        val ended = l.await(45, TimeUnit.SECONDS)
        if (!ended) without = true
        h.post { k[0]?.close(); if (ended && `in` !== b) `in`.recycle() }
        return out[0]
    }

    companion object {
        private fun high(b: Bitmap): Int = if (b.height == b.width * 2) 1440 else Math.max(64, Math.min(1440, Math.round(720f * b.height / b.width)))
    }
}
