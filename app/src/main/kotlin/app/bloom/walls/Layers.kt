package app.bloom.walls

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.FloatBuffer
import java.util.Collections

/**
 * Turns the user's own photo into the same four layers the built-in wallpapers have: a depth model on the phone measures
 * how far everything is, and the scene behind the subject is painted in from its surroundings.
 */
object Layers {
    const val W = 1200
    const val H = 2400
    const val MW = 800
    const val MH = 1600
    const val PW = 500
    const val PH = 1000
    const val DW = 300
    const val DH = 600

    private var kept: OrtSession? = null

    @Synchronized private fun session(c: Context, env: OrtEnvironment): OrtSession {
        kept?.let { return it }
        val o = ByteArrayOutputStream(28 shl 20)
        c.assets.open("model/depth.onnx").use { s -> val b = ByteArray(1 shl 16); var n = s.read(b); while (n > 0) { o.write(b, 0, n); n = s.read(b) } }
        val so = OrtSession.SessionOptions()
        // Hands working memory back after each picture instead of keeping the peak.
        so.setCPUArenaAllocator(false)
        so.setMemoryPatternOptimization(false)
        so.setIntraOpNumThreads(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 2)))
        val made = env.createSession(o.toByteArray(), so)
        kept = made
        return made
    }

    /** Frees the model's memory once a round of photos is finished. */
    @Synchronized fun close() { try { kept?.close() } catch (ignored: Throwable) { }; kept = null }

    /** Distance of every point, 1 = near, DW x DH; or null when the model cannot run on this phone. */
    @Synchronized fun depth(c: Context, photo: Bitmap): FloatArray? {
        if (android.os.Build.VERSION.SDK_INT < 24) return null // the model's engine needs Android 7
        val w = 266; val h = 532
        try {
            val env = OrtEnvironment.getEnvironment()
            val ses = session(c, env)
            val b = Bitmap.createScaledBitmap(photo, w, h, true)
            val px = IntArray(w * h)
            b.getPixels(px, 0, w, 0, 0, w, h)
            if (b !== photo) b.recycle()
            val inp = FloatArray(3 * w * h)
            val mean = floatArrayOf(.485f, .456f, .406f); val std = floatArrayOf(.229f, .224f, .225f)
            for (i in px.indices) for (k in 0 until 3) inp[k * w * h + i] = (((px[i] shr (16 - 8 * k)) and 255) / 255f - mean[k]) / std[k]
            val out = OnnxTensor.createTensor(env, FloatBuffer.wrap(inp), longArrayOf(1, 3, h.toLong(), w.toLong())).use { t ->
                ses.run(Collections.singletonMap(ses.inputNames.iterator().next(), t)).use { r ->
                    val f = (r.get(0) as OnnxTensor).floatBuffer
                    val v = FloatArray(f.remaining())
                    f.get(v)
                    v
                }
            }
            if (out.size != w * h) return null
            val d = scale(out, w, h, 1, DW, DH); val s = d.clone()
            java.util.Arrays.sort(s)
            val lo = s[s.size / 100]; val hi = s[s.size - 1 - s.size / 100]
            if (hi - lo < 1e-4) return null
            for (i in d.indices) d[i] = clamp((d[i] - lo) / (hi - lo))
            return d
        } catch (e: Throwable) { android.util.Log.w("Bloom", "depth model unavailable", e); return null }
    }

    /** A guess for phones the model cannot run on: the ground comes nearer towards the bottom. */
    fun flat(): FloatArray { val d = FloatArray(DW * DH); for (y in 0 until DH) for (x in 0 until DW) d[y * DW + x] = .1f + .6f * y / DH; return d }

    /** Everything nearer than a line counts as the subject, with its edge drawn along the photo's own edges. */
    fun byDepth(photo: Bitmap, depth: FloatArray, line: Float): FloatArray {
        val d = scale(depth, DW, DH, 1, MW, MH); val m = FloatArray(MW * MH); val g = grey(photo)
        val at = if (line < 0) split(depth) else line
        for (i in m.indices) m[i] = clamp((d[i] - at) / .06f + .5f)
        clean(m)
        val r = 11
        val mg = box(g, MW, MH, r); val mm = box(m, MW, MH, r); var gm = FloatArray(m.size); var gg = FloatArray(m.size)
        for (i in m.indices) { gm[i] = g[i] * m[i]; gg[i] = g[i] * g[i] }
        gm = box(gm, MW, MH, r); gg = box(gg, MW, MH, r)
        var a = FloatArray(m.size); var b = FloatArray(m.size)
        for (i in m.indices) { a[i] = (gm[i] - mg[i] * mm[i]) / (gg[i] - mg[i] * mg[i] + 1e-3f); b[i] = mm[i] - a[i] * mg[i] }
        a = box(a, MW, MH, r); b = box(b, MW, MH, r)
        for (i in m.indices) m[i] = clamp(a[i] * g[i] + b[i])
        return m
    }

    /** The depth that best parts near from far in this picture. */
    private fun split(d: FloatArray): Float {
        val n = IntArray(64)
        for (v in d) n[Math.max(0, Math.min(63, (v * 64).toInt()))]++
        val all = d.size.toFloat(); var sum = 0f; var best = -1f; var at = .5f; var w = 0f; var s = 0f
        for (i in 0 until 64) sum += i * n[i]
        for (i in 0 until 63) {
            w += n[i]; s += i * n[i]
            if (w == 0f || w == all || i < 14 || i > 46) continue
            val a = s / w - (sum - s) / (all - w); val v = w * (all - w) * a * a
            if (v > best) { best = v; at = (i + 1) / 64f }
        }
        return at
    }

    /** Drops loose specks and closes pinholes, so only whole things step in front of the clock. */
    private fun clean(m: FloatArray) {
        for (pass in 0 until 2) {
            val inn = pass == 0
            val id = IntArray(m.size); val q = IntArray(m.size)
            val size = ArrayList<Int>()
            var most = 0
            for (i in m.indices) {
                if (id[i] != 0 || (m[i] > .5f) != inn) continue
                var a = 0; var b = 0; val k = size.size + 1
                q[b++] = i; id[i] = k
                while (a < b) {
                    val p = q[a++]; val x = p % MW
                    for (e in 0 until 4) {
                        val o = if (e == 0) p - 1 else if (e == 1) p + 1 else if (e == 2) p - MW else p + MW
                        if (o < 0 || o >= m.size || e == 0 && x == 0 || e == 1 && x == MW - 1 || id[o] != 0 || (m[o] > .5f) != inn) continue
                        id[o] = k; q[b++] = o
                    }
                }
                size.add(b); most = Math.max(most, b)
            }
            for (i in m.indices) if (id[i] != 0 && size[id[i] - 1] < (if (inn) most * .06f else m.size * .002f)) m[i] = if (inn) 0f else 1f
        }
    }

    private fun grey(photo: Bitmap): FloatArray {
        val c = rgb(Bitmap.createScaledBitmap(photo, MW, MH, true)); val g = FloatArray(MW * MH)
        for (i in g.indices) g[i] = (c[i * 3] * .299f + c[i * 3 + 1] * .587f + c[i * 3 + 2] * .114f) / 255f
        return g
    }

    /** Writes the four pictures. The mask is MW x MH, the depth DW x DH. */
    fun write(c: Context, id: String, photo: Bitmap, mask: FloatArray, depth: FloatArray): Boolean {
        val m = FloatArray(mask.size); val hard = FloatArray(mask.size)
        for (i in m.indices) { val v = clamp((mask[i] - .06f) / .88f); m[i] = if (v < .03f) 0f else v; hard[i] = if (m[i] > .05f) 1f else 0f }
        val R = 4
        val need = box(grow(hard, MW, MH, 2), MW, MH, 1)

        // The scene with the subject painted out.
        val hole = scale(grow(hard, MW, MH, R + 3), MW, MH, 1, PW, PH); val small = rgb(Bitmap.createScaledBitmap(photo, PW, PH, true)); val know = FloatArray(PW * PH)
        for (i in know.indices) know[i] = if (hole[i] < .02f) 1f else 0f
        val plate = fill(small, know, PW, PH, 3)
        val rn = java.util.Random(2)
        val px = IntArray(PW * PH)
        for (i in px.indices) { val n = if (know[i] > 0) 0f else rn.nextGaussian().toFloat() * 2; px[i] = Color.rgb(b(plate[i * 3] + n), b(plate[i * 3 + 1] + n), b(plate[i * 3 + 2] + n)) }
        val bp = Bitmap.createBitmap(px, PW, PH, Bitmap.Config.ARGB_8888)

        // Two depth maps: the subject's carried outwards, the scene's carried in behind it.
        val M = scale(m, MW, MH, 1, DW, DH); val inn = FloatArray(M.size); val hd = FloatArray(M.size); val ou = FloatArray(M.size)
        var n = 0
        for (i in M.indices) { inn[i] = if (M[i] > .9f) 1f else 0f; n += inn[i].toInt(); hd[i] = if (M[i] > .02f) 1f else 0f }
        if (n < 20) for (i in M.indices) inn[i] = if (M[i] > .4f) 1f else 0f
        val gr = grow(hd, DW, DH, 4)
        for (i in M.indices) ou[i] = 1 - gr[i]
        var df = fill(depth, inn, DW, DH, 1); var db = fill(depth, ou, DW, DH, 1)
        var lo = 1f; var hi = 0f
        for (i in df.indices) if (inn[i] > 0) { lo = Math.min(lo, df[i]); hi = Math.max(hi, df[i]) }
        for (i in df.indices) { df[i] = .58f + .42f * clamp((df[i] - lo) / Math.max(hi - lo, .12f)); db[i] = clamp(db[i]) * .52f }
        df = box(box(df, DW, DH, 2), DW, DH, 2); db = box(box(db, DW, DH, 2), DW, DH, 2)

        val d = Pack.dir(c, id)
        d.mkdirs()
        // `and`, not `&&`: every picture is written even when one fails.
        return mark(File(d, "x")) and Catalog.write(photo, File(d, "p.webp"), 95) and Catalog.write(bp, File(d, "b.webp"), 82) and
                Catalog.write(pair(m, need, MW, MH), File(d, "m.webp"), 90) and Catalog.write(pair(df, db, DW, DH), File(d, "d.webp"), 95)
    }

    /** Tells the painter that the photo is untouched up to the outline. */
    private fun mark(f: File): Boolean { try { FileOutputStream(f).use { o -> o.write('1'.code) }; return true } catch (e: IOException) { return false } }

    private fun pair(l: FloatArray, r: FloatArray, w: Int, h: Int): Bitmap {
        val p = IntArray(w * 2 * h)
        for (y in 0 until h) for (x in 0 until w) { val u = b(l[y * w + x] * 255); val v = b(r[y * w + x] * 255); p[y * w * 2 + x] = Color.rgb(u, u, u); p[y * w * 2 + w + x] = Color.rgb(v, v, v) }
        return Bitmap.createBitmap(p, w * 2, h, Bitmap.Config.ARGB_8888)
    }

    /** Fills the unknown area from its surroundings, coarse to fine. */
    fun fill(v: FloatArray, w: FloatArray, W: Int, H: Int, ch: Int): FloatArray {
        val a = FloatArray(v.size)
        for (i in w.indices) for (k in 0 until ch) a[i * ch + k] = v[i * ch + k] * w[i]
        return level(a, w, W, H, ch)
    }

    private fun level(a: FloatArray, w: FloatArray, W: Int, H: Int, ch: Int): FloatArray {
        val out = FloatArray(a.size); var up: FloatArray? = null
        val w2 = (W + 1) / 2; val h2 = (H + 1) / 2
        if (W > 1 || H > 1) {
            val a2 = FloatArray(w2 * h2 * ch); val b2 = FloatArray(w2 * h2)
            for (y in 0 until H) for (x in 0 until W) { val i = y * W + x; val j = (y / 2) * w2 + x / 2; b2[j] += w[i] * .25f; for (k in 0 until ch) a2[j * ch + k] += a[i * ch + k] * .25f }
            up = level(a2, b2, w2, h2, ch)
        }
        for (y in 0 until H) for (x in 0 until W) {
            val i = y * W + x
            val q = Math.min(1f, w[i])
            for (k in 0 until ch) {
                val u = if (up == null || q >= 1) 0f else at(up, w2, h2, ch, k, (x + .5f) / 2 - .5f, (y + .5f) / 2 - .5f); val own = if (w[i] > 1e-4f) a[i * ch + k] / w[i] else 0f
                out[i * ch + k] = if (up == null) own else own * q + u * (1 - q)
            }
        }
        return out
    }

    fun at(v: FloatArray, w: Int, h: Int, ch: Int, k: Int, x: Float, y: Float): Float {
        val cx = Math.max(0f, Math.min((w - 1).toFloat(), x)); val cy = Math.max(0f, Math.min((h - 1).toFloat(), y))
        val x0 = cx.toInt(); val y0 = cy.toInt(); val x1 = Math.min(w - 1, x0 + 1); val y1 = Math.min(h - 1, y0 + 1)
        val fx = cx - x0; val fy = cy - y0
        return (v[(y0 * w + x0) * ch + k] * (1 - fx) + v[(y0 * w + x1) * ch + k] * fx) * (1 - fy) + (v[(y1 * w + x0) * ch + k] * (1 - fx) + v[(y1 * w + x1) * ch + k] * fx) * fy
    }

    fun scale(v: FloatArray, w: Int, h: Int, ch: Int, W: Int, H: Int): FloatArray {
        val o = FloatArray(W * H * ch)
        for (y in 0 until H) for (x in 0 until W) for (k in 0 until ch) o[(y * W + x) * ch + k] = at(v, w, h, ch, k, (x + .5f) * w / W - .5f, (y + .5f) * h / H - .5f)
        return o
    }

    private fun grow(v: FloatArray, w: Int, h: Int, r: Int): FloatArray { val b = box(v, w, h, r); for (i in b.indices) b[i] = if (b[i] > .0015f) 1f else 0f; return b }

    fun box(v: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val t = FloatArray(v.size); val o = FloatArray(v.size)
        val n = (2 * r + 1).toFloat()
        for (y in 0 until h) {
            var s = 0.0
            for (x in -r..r) s += v[y * w + Math.max(0, Math.min(w - 1, x))]
            for (x in 0 until w) { t[y * w + x] = (s / n).toFloat(); s += v[y * w + Math.min(w - 1, x + r + 1)] - v[y * w + Math.max(0, x - r)] }
        }
        for (x in 0 until w) {
            var s = 0.0
            for (y in -r..r) s += t[Math.max(0, Math.min(h - 1, y)) * w + x]
            for (y in 0 until h) { o[y * w + x] = (s / n).toFloat(); s += t[Math.min(h - 1, y + r + 1) * w + x] - t[Math.max(0, y - r) * w + x] }
        }
        return o
    }

    private fun rgb(b: Bitmap): FloatArray {
        val n = b.width * b.height
        val p = IntArray(n)
        b.getPixels(p, 0, b.width, 0, 0, b.width, b.height)
        val o = FloatArray(n * 3)
        for (i in 0 until n) { o[i * 3] = ((p[i] shr 16) and 255).toFloat(); o[i * 3 + 1] = ((p[i] shr 8) and 255).toFloat(); o[i * 3 + 2] = (p[i] and 255).toFloat() }
        return o
    }

    fun clamp(v: Float): Float = if (v < 0) 0f else if (v > 1) 1f else v
    private fun b(v: Float): Int = if (v < 0) 0 else if (v > 255) 255 else Math.round(v)
}
