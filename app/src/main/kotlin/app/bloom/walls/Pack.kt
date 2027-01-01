package app.bloom.walls

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

/**
 * The four pictures behind one photo. "p" is the photo, "b" the scene with the subject painted out, "m" two greys side by
 * side (the subject's mask | the area where "b" is needed), "d" two depth maps side by side (subject | scene behind).
 */
class Pack {
    val part = arrayOfNulls<Bitmap>(4)
    var small = false
    /** The photo is untouched right up to the outline, so the painted scene is only needed once something moves. */
    var exact = false

    fun recycle() { for (b in part) b?.recycle() }

    companion object {
        val PARTS = arrayOf("p", "b", "m", "d")

        /** Previews this narrow get by with half the pixels. */
        fun small(screenW: Int): Boolean = screenW < 560

        fun mine(id: String): Boolean = id.startsWith("u_")
        fun dir(c: Context, id: String): File = File(c.filesDir, "walls/$id")

        fun open(c: Context, id: String, name: String): InputStream =
            if (mine(id)) FileInputStream(File(dir(c, id), file(name))) else c.assets.open("walls/" + id + "/" + file(name))

        private fun file(n: String): String = if (n == "x") n else "$n.webp"

        fun load(c: Context, id: String, screenW: Int): Pack? {
            val p = Pack()
            p.small = small(screenW)
            try {
                for (i in 0 until 4) {
                    val o = BitmapFactory.Options()
                    o.inPreferredConfig = Bitmap.Config.ARGB_8888
                    o.inScaled = false
                    if (i == 0 && p.small) o.inSampleSize = 2
                    open(c, id, PARTS[i]).use { s -> p.part[i] = BitmapFactory.decodeStream(s, null, o) }
                    if (p.part[i] == null) return null
                }
                try { open(c, id, "x").use { p.exact = true } } catch (e: IOException) { p.exact = false }
                // Side-by-side greys become the red and green channels of one texture.
                p.part[2] = fold(p.part[2]!!)
                p.part[3] = fold(p.part[3]!!)
                return p
            } catch (e: Throwable) {
                if (e !is IOException && e !is OutOfMemoryError && e !is RuntimeException) throw e
                android.util.Log.w("Bloom", "cannot load $id", e); return null
            }
        }

        private fun fold(b: Bitmap): Bitmap {
            val w = b.width / 2
            val h = b.height
            val row = IntArray(w * 2)
            val out = IntArray(w * h)
            for (y in 0 until h) {
                b.getPixels(row, 0, w * 2, 0, y, w * 2, 1)
                for (x in 0 until w) out[y * w + x] = 0xFF000000.toInt() or ((row[x] and 0xFF) shl 16) or ((row[x + w] and 0xFF) shl 8)
            }
            b.recycle()
            return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        }
    }
}
