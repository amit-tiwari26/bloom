package app.bloom.walls

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.Choreographer
import android.view.View

/**
 * The opening: a point of light, a glass flower unfolding from it, the wallpaper alive inside its petals, and then the
 * flower opens so wide that you are through it. The flower is a real hole in the dark, so nothing is copied or loaded twice.
 */
@SuppressLint("ViewConstructor")
class Opening(c: Context, private val burst: Runnable, private val end: Runnable) : View(c), Choreographer.FrameCallback {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val petal = Path()
    private val hole = Path()
    private val one = Path()
    private val m = Matrix()
    private var body: Shader? = null
    private var back: Shader? = null
    private var light: Shader? = null
    private var tint = 0
    private var t0 = 0L
    private var last = 0L
    /** Milliseconds shown so far; never jumps, so a slow start does not eat the first half. */
    private var t = 0f
    private var open = -1f
    private var span = 760f
    private var ready = false
    private var ended = false
    private var tapped = false
    var hold = 1500f

    init {
        petal.moveTo(0f, -.05f)
        petal.cubicTo(.30f, -.18f, .31f, -.72f, 0f, -1f)
        petal.cubicTo(-.31f, -.72f, -.30f, -.18f, 0f, -.05f)
        petal.close()
        line.style = Paint.Style.STROKE; line.strokeJoin = Paint.Join.ROUND
        glow.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        ink.typeface = Ui.Type.brand; ink.textSize = Ui.dp(44f).toFloat(); ink.color = 0xFFFFFFFF.toInt()
        contentDescription = "Skip the opening"
    }

    /** The wallpaper is drawn and may be shown. */
    fun ready() { ready = true }
    fun skip() { if (open < 0) { ready = true; tapped = true; span = 520f; hold = 0f } }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); Choreographer.getInstance().postFrameCallback(this) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Choreographer.getInstance().removeFrameCallback(this) }

    override fun doFrame(ns: Long) {
        if (ended) return
        if (last == 0L) t0 = ns
        t += if (last == 0L) 0f else Math.min(34f, (ns - last) / 1e6f)
        last = ns
        if (open < 0 && (t >= hold && ready || (ns - t0) / 1e6f > 3400)) { open = t; if (!tapped) Ui.tap(this); burst.run() }
        if (open >= 0 && t - open >= span) { ended = true; end.run(); return }
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun colours() {
        val a = Ui.Skin.s.accent
        if (a == tint && body != null) return
        tint = a
        val b = turn(a, 38f, 1.15f, .95f)
        val c = turn(a, -34f, 1.25f, .9f)
        body = LinearGradient(0f, 0f, 0f, -1f, intArrayOf(0xFFFFFFFF.toInt(), turn(a, 0f, 1.1f, .98f), b), floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP)
        back = LinearGradient(0f, 0f, 0f, -1f, intArrayOf(b, c, Ui.Pen.alpha(c, .55f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
        light = RadialGradient(0f, 0f, 1f, intArrayOf(0xFFFFFFFF.toInt(), Ui.Pen.alpha(turn(a, 0f, 1.1f, 1f), .55f), Ui.Pen.alpha(c, .16f), 0), floatArrayOf(0f, .10f, .42f, 1f), Shader.TileMode.CLAMP)
    }

    private fun lamp(c: Canvas, x: Float, y: Float, r: Float, a: Float) {
        if (a <= .004f || r <= 0) return
        c.save(); c.translate(x, y); c.scale(r, r)
        glow.shader = light; glow.alpha = Math.round(255 * clamp(a)); c.drawCircle(0f, 0f, 1f, glow); c.restore()
    }

    @Suppress("DEPRECATION")
    private fun cut(c: Canvas) { c.clipPath(hole, android.graphics.Region.Op.DIFFERENCE) }

    override fun onDraw(c: Canvas) {
        colours()
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2
        val cy = h * .43f
        val R = Math.min(w * .30f, h * .17f)
        val z = if (open < 0) 0f else clamp((t - open) / span)
        val `in` = z * z * (2.2f - 1.2f * z)
        val away = 1 - smooth((z - .42f) / .58f)
        val bloom = clamp((t - 260) / 1000)
        val breath = .018f * Math.sin((t * .0036f).toDouble()).toFloat()
        val size = R * (1 + breath) * (1 + `in` * 11)
        val wide = 1 + `in` * 2.4f
        val spin = -64 * (1 - out((t - 200) / 1350)) + `in` * 26

        // The dark, with the flower cut out of it. Petals turn from glass into windows as the wallpaper wakes behind them.
        var win = if (ready) smooth((t - 780) / 620) else 0f
        if (z > 0) win = Math.max(win, smooth(z / .25f))
        hole.rewind()
        for (i in 0 until N) {
            val s = spring(bloom * 1.42f - i * .055f)
            if (s <= 0) continue
            m.setScale(size * s * wide * (.30f + .70f * s), size * s); m.postRotate(spin + i * 360f / N); m.postTranslate(cx, cy)
            petal.transform(m, one); hole.addPath(one)
        }
        if (`in` > 0) hole.addCircle(cx, cy, size * .55f * `in`, Path.Direction.CW)
        c.save()
        if (win > 0) { if (android.os.Build.VERSION.SDK_INT >= 26) c.clipOutPath(hole) else cut(c) }
        c.drawColor((Math.round(255 * away) shl 24) or 0x050408)
        c.restore()
        if (win > 0 && win < 1) { p.shader = null; p.color = Ui.Pen.alpha(0xFF050408.toInt(), 1 - win); c.drawPath(hole, p) }

        // Soft light behind it all, and motes drawn in to the centre, then thrown out.
        val seed = smooth(t / 420)
        val flash = if (z > 0) Math.exp((-z * 7).toDouble()).toFloat() else 0f
        lamp(c, cx, cy, R * (.35f + 2.5f * seed + 2.2f * `in`), (.42f * seed * (1 - .35f * bloom) + .55f * flash) * away)
        for (i in 0 until 34) {
            val at = rnd(i, 1) * 420
            val k = clamp((t - at) / 620)
            val ang = rnd(i, 2) * 6.283f + t * .0002f
            val r: Float
            val a: Float
            if (z <= 0) { r = R * (2.9f + rnd(i, 3)) * (1 - out(k)) + R * (.9f + rnd(i, 4) * .9f) * smooth((t - 700) / 900); a = if (k <= 0) 0f else (.25f + .6f * rnd(i, 5)) * (.65f + .35f * Math.sin((t * .006f + i).toDouble()).toFloat()) }
            else { r = R * (.9f + rnd(i, 4) * .9f) + w * (.35f + rnd(i, 3) * .8f) * out(z); a = (.9f * (1 - z)) * (.4f + .6f * rnd(i, 5)) }
            val x = cx + Math.cos(ang.toDouble()).toFloat() * r
            val y = cy + Math.sin(ang.toDouble()).toFloat() * r
            lamp(c, x, y, Ui.dp(3 + 7 * rnd(i, 6)).toFloat(), a * seed)
        }

        // Petals: a second, wider row behind, then the seven of the icon. Glass: bright root, coloured tip, lit edge.
        val glass = (1 - .86f * win) * (1 - smooth(z / .5f))
        val edge = (1 - smooth((z - .15f) / .6f))
        for (row in 0 until 2) for (i in 0 until N) {
            val s = spring(bloom * 1.42f - i * .055f - (if (row == 0) .16f else 0f))
            if (s <= 0) continue
            val turn = (if (row == 0) 180f / N - spin * .5f else spin) + i * 360f / N
            val len = size * s * (if (row == 0) .80f else 1f)
            c.save(); c.translate(cx, cy); c.rotate(turn); c.scale(len * wide * (.30f + .70f * s) * (if (row == 0) 1.12f else 1f), len)
            if (row == 0) { p.shader = back; p.alpha = Math.round(150 * glass * (1 - win)); if (win < 1) c.drawPath(petal, p); c.restore(); continue }
            p.shader = body; p.alpha = Math.round(225 * glass); if (glass > .01f) c.drawPath(petal, p)
            c.restore()
            m.setScale(len * wide * (.30f + .70f * s), len); m.postRotate(turn); m.postTranslate(cx, cy)
            petal.transform(m, one)
            line.strokeWidth = Ui.dp(1.3f) + `in` * Ui.dp(5f); line.color = Ui.Pen.alpha(0xFFFFFFFF.toInt(), .78f * edge); c.drawPath(one, line)
        }
        lamp(c, cx, cy, R * (.16f + .22f * seed) * (1 + `in` * 5), seed * edge)
        // One ring of light runs outwards as it opens.
        if (z > 0) { line.strokeWidth = Ui.dp(2f) + Ui.dp(26f) * z; line.color = Ui.Pen.alpha(turn(tint, 0f, 1f, 1f), .34f * (1 - z) * (1 - z)); c.drawCircle(cx, cy, R + h * .72f * out(z), line) }

        // The name, letter by letter.
        val gap = Ui.dp(3f).toFloat()
        var full = -gap
        for (i in 0 until WORD.length) full += ink.measureText(WORD, i, i + 1) + gap
        var x = cx - full / 2
        val y = cy + R + Ui.dp(92f)
        for (i in 0 until WORD.length) {
            val k = out((t - 720 - i * 65) / 620)
            val a = k * (1 - smooth(z / .34f))
            ink.alpha = Math.round(255 * a)
            if (a > 0) { c.save(); c.translate(x, y + Ui.dp(26f) * (1 - k) - Ui.dp(10f) * z); c.drawText(WORD, i, i + 1, 0f, 0f, ink); c.restore() }
            x += ink.measureText(WORD, i, i + 1) + gap
        }
    }

    companion object {
        private const val N = 7
        private const val WORD = "Bloom"

        private fun clamp(v: Float): Float = if (v < 0) 0f else if (v > 1) 1f else v
        private fun smooth(v: Float): Float { val k = clamp(v); return k * k * (3 - 2 * k) }
        private fun out(v: Float): Float { val k = 1 - clamp(v); return 1 - k * k * k * k }
        /** Settles with one soft overshoot. */
        private fun spring(v: Float): Float = if (v <= 0) 0f else if (v >= 1) 1f else (1 - Math.pow(2.0, -8.5 * v) * Math.cos(v * 7.6)).toFloat()
        private fun rnd(i: Int, j: Int): Float { val v = Math.sin(i * 91.7 + j * 47.3) * 43758.5453; return (v - Math.floor(v)).toFloat() }
        private fun turn(c: Int, deg: Float, sat: Float, `val`: Float): Int { val h = FloatArray(3); Color.colorToHSV(c, h); h[0] = (h[0] + deg + 360) % 360; h[1] = Math.max(h[1], .30f) * sat; h[2] = Math.max(h[2], `val`); if (h[1] > 1) h[1] = 1f; return Color.HSVToColor(h) }
    }
}
