package app.bloom.walls

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader

/** Cuts a phone-shaped picture out of any photo, with room for the clock above the subject's head. */
object Framing {
    private const val A = 360
    private const val B = 240
    private var of: java.lang.ref.WeakReference<Bitmap>? = null
    private var ofRows = 0
    private var veil: Bitmap? = null

    /** The soft colours above a photo. Kept while the same photo is dragged about, so the finger never waits for them. */
    @Synchronized private fun veil(src: Bitmap, rows: Int): Bitmap {
        val kept = veil
        if (kept != null && of?.get() === src && ofRows == rows) return kept
        val e = Bitmap.createScaledBitmap(Bitmap.createBitmap(src, 0, 0, src.width, rows), 60, 12, true)
        // Blended by hand: the graphics chip would draw so wide a blend in visible steps.
        // Whole colours are compared, never single channels, so the sky keeps its own hue; a streak or a head at the top does not count.
        val Z = 4
        val `in` = Array(Z) { FloatArray(3) }
        val part = IntArray(15 * 12)
        val one = LongArray(part.size)
        for (t in 0 until Z) {
            e.getPixels(part, 0, 15, t * 15, 0, 15, 12)
            for (i in part.indices) { val v = part[i]; val u = ((v shr 16) and 255) * 3 + ((v shr 8) and 255) * 6 + (v and 255); one[i] = (u.toLong() shl 24) or (v and 0xFFFFFF).toLong() }
            java.util.Arrays.sort(one)
            val lo = one.size * 3 / 10
            val hi = one.size * 55 / 100
            for (i in lo until hi) for (q in 0 until 3) `in`[t][q] += ((one[i] shr (16 - 8 * q)) and 255L).toFloat() / (hi - lo)
        }
        val wide = IntArray(A * B)
        val rn = java.util.Random(4)
        for (i in 0 until A) {
            val x = Math.max(0f, Math.min(Z - 1.0001f, (i + .5f) / A * Z - .5f))
            var t = x - x.toInt()
            t = t * t * (3 - 2 * t)
            for (j in 0 until B) {
                val up = .84f + .16f * Math.min(1f, j / (B * .8f))
                var v = 0
                for (q in 0 until 3) v = v or (Math.min(255, ((`in`[x.toInt()][q] * (1 - t) + `in`[x.toInt() + 1][q] * t) * up + rn.nextFloat()).toInt()) shl (16 - 8 * q))
                wide[j * A + i] = 0xFF000000.toInt() or v
            }
        }
        of = java.lang.ref.WeakReference(src); ofRows = rows
        val made = Bitmap.createBitmap(wide, A, B, Bitmap.Config.ARGB_8888)
        veil = made
        return made
    }

    /** Draws the photo at X, Y with scale S. Room above it is filled with its own top edge, softly continued. */
    fun paint(c: Canvas, src: Bitmap, X: Float, Y: Float, S: Float, w: Float, h: Float) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val W = src.width * S
        val m = Matrix()
        m.setScale(S, S); m.postTranslate(X, Y)
        c.drawBitmap(src, m, p)
        if (Y <= 0) return
        // One soft veil of the photo's own top colours, laid over the empty room and melting into the picture below.
        val r = Math.min(h * .13f, src.height * S * .22f)
        val l = c.saveLayer(0f, 0f, w, Y + r, null)
        val e = veil(src, Math.max(1, Math.min(src.height, (r / S).toInt())))
        val sh = android.graphics.BitmapShader(e, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        p.shader = sh
        val k = Matrix(); k.setScale(W / A, (Y + r) / B); k.postTranslate(X, 0f)
        sh.setLocalMatrix(k)
        c.drawRect(0f, 0f, w, Y + r, p)
        val q = Paint()
        q.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        q.shader = LinearGradient(0f, Y, 0f, Y + r, 0xFFFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, Y + r, q)
        c.restoreToCount(l)
    }

    /** The subject's width decides the zoom and its head sits just under the clock. The mask covers the whole photo, 720 wide. */
    fun auto(src: Bitmap, mask: FloatArray?): Bitmap {
        val W = src.width.toFloat()
        val H = src.height.toFloat()
        var x0 = .3f
        var x1 = .7f
        var y0 = .3f
        var hx = .5f
        var a0 = .4f
        var a1 = .6f
        var below = 1f
        if (mask != null) {
            val w = 720
            val h = mask.size / 720
            val col = FloatArray(w)
            val row = FloatArray(h)
            var sum = 0f
            for (y in 0 until h) for (x in 0 until w) if (mask[y * w + x] > .5f) { col[x]++; row[y]++; sum++ }
            x0 = edge(col, sum, .015f, false) / w; x1 = edge(col, sum, .015f, true) / w; y0 = edge(row, sum, .006f, false) / h
            val y1 = edge(row, sum, .01f, true) / h
            var n = 0f
            var s = 0f
            var y = (y0 * h).toInt()
            while (y < (y0 + (y1 - y0) * .25f) * h) { for (x in 0 until w) if (mask[y * w + x] > .5f) { n++; s += x }; y++ }
            if (n > 0) hx = s / n / w
            // The head and a little of the shoulders, from side to side.
            val crown = FloatArray(w)
            var all = 0f
            y = (y0 * h).toInt()
            while (y < (y0 + (y1 - y0) * .22f) * h) { for (x in 0 until w) if (mask[y * w + x] > .5f) { crown[x]++; all++ }; y++ }
            if (all > 0) { a0 = edge(crown, all, .01f, false) / w; a1 = edge(crown, all, .01f, true) / w }
            below = y0 + (y1 - y0) * .6f
        }
        var cw = Math.min(W, Math.max((x1 - x0) * W * 1.02f, H * .36f))
        cw = Math.min(cw, H * .68f)
        // The whole head always fits, with air on both sides.
        if (mask != null) cw = Math.min(W, Math.max(cw, (a1 - a0) * W * 1.1f))
        val ch = cw * 2
        var top = y0 * H - .34f * ch
        if (mask != null && y0 < .02f) top = Math.max(0f, top)
        if (mask == null) top = Math.min(0f, H - ch)
        if (top + ch > H) top = H - ch
        var cx = (hx * .65f + (x0 + x1) / 2 * .35f) * W
        // A face is never cut by the side of the picture.
        var f = face(src)
        // What looks like a face away from the subject, such as a moon or a pattern, is left out of it.
        if (f != null && mask != null && (f[0] < a0 * W || f[0] > a1 * W || f[2] < y0 * H || f[2] > below * H || f[1] * 2 > (a1 - a0) * W)) f = null
        if (f != null) cx = Math.max(f[0] + f[1] * 1.6f - cw / 2, Math.min(f[0] - f[1] * 1.6f + cw / 2, cx))
        if (mask != null) { val air = Math.max(0f, (cw - (a1 - a0) * W) / 2 * .5f); cx = Math.max(a1 * W + air - cw / 2, Math.min(a0 * W - air + cw / 2, cx)) }
        val left = Math.max(0f, Math.min(W - cw, cx - cw / 2))
        val S = Layers.W / cw
        val b = Bitmap.createBitmap(Layers.W, Layers.H, Bitmap.Config.ARGB_8888)
        paint(Canvas(b), src, -left * S, -top * S, S, Layers.W.toFloat(), Layers.H.toFloat())
        return b
    }

    /** Middle of the main face and the distance between its eyes, in photo pixels; null when there is none. */
    private fun face(src: Bitmap): FloatArray? {
        try {
            val w = 480
            val h = Math.max(2, 480 * src.height / src.width)
            val s = Bitmap.createScaledBitmap(src, w, h, true)
            val b = s.copy(Bitmap.Config.RGB_565, false)
            val f = arrayOfNulls<android.media.FaceDetector.Face>(4)
            val n = android.media.FaceDetector(w, h, 4).findFaces(b, f)
            b.recycle()
            var best: android.media.FaceDetector.Face? = null
            for (i in 0 until n) { val x = f[i]!!; if (x.confidence() > .5f && (best == null || x.eyesDistance() > best.eyesDistance())) best = x }
            if (best == null) return null
            val p = android.graphics.PointF()
            best.getMidPoint(p)
            val k = src.width / w.toFloat()
            return floatArrayOf(p.x * k, best.eyesDistance() * k, p.y * k)
        } catch (e: RuntimeException) { return null }
    }

    private fun edge(v: FloatArray, sum: Float, part: Float, end: Boolean): Float {
        var s = 0f
        for (i in v.indices) { val j = if (end) v.size - 1 - i else i; s += v[j]; if (s > sum * part) return j.toFloat() }
        return if (end) (v.size - 1).toFloat() else 0f
    }
}
