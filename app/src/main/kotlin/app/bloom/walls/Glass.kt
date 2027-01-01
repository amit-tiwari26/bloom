package app.bloom.walls

import android.animation.ValueAnimator
import android.annotation.TargetApi
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager

/**
 * Liquid glass. Every pane bends a small, soft copy of the wallpaper on show, so the whole app takes its colours from it
 * and nothing has to be blurred live. Android 13 and later bend the light with a shader, older phones with layered rings.
 */
class Glass {
    companion object {
        private const val LENS =
            "uniform shader bg; uniform float2 size; uniform float2 org; uniform float k; uniform float rad; uniform float band;" +
            "uniform float bend; uniform float tint;" +
            "float sd(float2 p){ float2 q=abs(p-size*.5)-(size*.5-rad); return length(max(q,0.))+min(max(q.x,q.y),0.)-rad; }" +
            "half4 main(float2 p){" +
            " float d=sd(p); float cover=clamp(.5-d,0.,1.); if(cover<=0.) return half4(0.);" +
            " float2 g=float2(sd(p+float2(1.,0.))-sd(p-float2(1.,0.)), sd(p+float2(0.,1.))-sd(p-float2(0.,1.)));" +
            " float2 n=g/max(length(g),.001);" +
            " float t=clamp(1.+d/band,0.,1.); float w=t*t*t; float2 o=-n*w*bend;" +
            " float3 c=float3(bg.eval((p+o*1.12+org)*k).r, bg.eval((p+o+org)*k).g, bg.eval((p+o*.88+org)*k).b);" +
            " c=c+tint*(1.-c);" +
            " float l=dot(n,normalize(float2(-.55,-.83))); float rim=smoothstep(-2.6,-.4,d);" +
            " c+=rim*(.09+.50*pow(max(l,0.),2.)+.28*pow(max(-l,0.),3.)) + w*.08*max(l,0.) + .03*(1.-p.y/size.y);" +
            " return half4(half3(clamp(c,0.,1.)),1.)*half(cover); }"

        // ---------------------------------------------------------------- the soft picture everything looks through

        private const val BW = 90
        private var now: Bitmap? = null
        private var from: Bitmap? = null
        private var to: Bitmap? = null
        private var shader: BitmapShader? = null
        private var scale = 1f
        private var fade: ValueAnimator? = null
        private val buf = arrayOfNulls<Bitmap>(3)
        private var cur = 0
        private val panes = ArrayList<View>()

        fun add(v: View) { panes.add(v) }
        fun remove(v: View) { panes.remove(v) }
        fun touch() { for (v in panes) if (v.isShown) v.invalidate() }

        /** The strongest colour of a picture, for the parts of the app that light up. */
        fun accent(b: Bitmap): Int {
            val c = Poster.colours(b)
            if (c.isEmpty()) return 0xFFFFFFFF.toInt()
            val h = FloatArray(3)
            Color.colorToHSV(c[0], h)
            h[1] = Math.min(h[1] * .62f, .46f); h[2] = 1f
            return Color.HSVToColor(h)
        }

        private fun soften(pic: Bitmap, w: Int, h: Int): Bitmap {
            val p = Paint(Paint.FILTER_BITMAP_FLAG)
            val H = Math.max(2, Math.round(BW * h / Math.max(1, w).toFloat()))
            var b = pic
            while (b.width > 44) { val n = Bitmap.createScaledBitmap(b, Math.max(22, b.width / 2), Math.max(44, b.height / 2), true); if (b !== pic) b.recycle(); b = n }
            val tiny = Bitmap.createBitmap(12, Math.max(12, Math.round(12f * H / BW)), Bitmap.Config.ARGB_8888)
            val k = Math.max(tiny.width / b.width.toFloat(), tiny.height / b.height.toFloat())
            val m = Matrix()
            m.setScale(k, k); m.postTranslate((tiny.width - b.width * k) / 2, (tiny.height - b.height * k) / 2)
            Canvas(tiny).drawBitmap(b, m, p)
            if (b !== pic) b.recycle()
            // Back up in small steps, so no squares show. Darker and richer than the picture: text on it stays white.
            val c = ColorMatrix(); val d = ColorMatrix()
            c.setSaturation(1.35f); d.setScale(.50f, .50f, .52f, 1f); c.postConcat(d)
            var out = tiny
            var s = 23
            while (true) {
                val n = Bitmap.createBitmap(s, if (s == BW) H else Math.max(2, Math.round(s * H / BW.toFloat())), Bitmap.Config.ARGB_8888)
                if (s == BW) p.colorFilter = ColorMatrixColorFilter(c)
                Canvas(n).drawBitmap(out, null, Rect(0, 0, n.width, n.height), p)
                out.recycle(); out = n
                if (s == BW) return out
                s = Math.min(BW, s * 2 - 1)
            }
        }

        /** Takes over the colours of a picture; melts from the last one. */
        @Suppress("DEPRECATION")
        fun look(c: Context, pic: Bitmap?, soft: Boolean) {
            val th = Theme.id()
            if (pic == null && th == 0) return
            val m = DisplayMetrics()
            (c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(m)
            val next: Bitmap; val tint: Int
            // Without a picture there is always a theme here.
            if (th > 0 || pic == null) { next = Theme.soft(th, BW, Math.max(2, Math.round(BW * m.heightPixels / m.widthPixels.toFloat()))); tint = Theme.ALL[th].accent }
            else { next = soften(pic, m.widthPixels, m.heightPixels); tint = accent(pic) }
            val was = Ui.Skin.s.accent
            scale = BW / m.widthPixels.toFloat()
            fade?.cancel()
            val old = now
            if (old == null || !soft || old.height != next.height) { to = next; Ui.Skin.s.accent = tint; show(next); return }
            from = old.copy(Bitmap.Config.ARGB_8888, false); to = next
            val f = ValueAnimator.ofFloat(0f, 1f).setDuration(620)
            fade = f
            val p = Paint()
            f.addUpdateListener { a ->
                val k = a.animatedValue as Float
                val first = from ?: return@addUpdateListener
                val then = to ?: return@addUpdateListener
                cur = (cur + 1) % 3
                var b = buf[cur]
                if (b == null || b.height != then.height) { b = Bitmap.createBitmap(BW, then.height, Bitmap.Config.ARGB_8888); buf[cur] = b }
                val v = Canvas(b)
                p.alpha = 255; v.drawBitmap(first, 0f, 0f, p)
                p.alpha = Math.round(255 * k); v.drawBitmap(then, 0f, 0f, p)
                Ui.Skin.s.accent = Ui.Pen.mix(was, tint, k)
                show(b)
            }
            f.start()
        }

        private fun show(b: Bitmap) {
            now = b
            val s = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shader = s
            if (Build.VERSION.SDK_INT >= 33) s.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
            // Switches, sliders and tabs wear the same colour, so they are drawn again with the panes.
            for (i in panes.size - 1 downTo 0) if (panes[i] is Wall) redraw(panes[i].rootView)
            touch()
        }

        private fun redraw(v: View) {
            v.invalidate()
            if (v is ViewGroup) for (i in 0 until v.childCount) redraw(v.getChildAt(i))
        }

        /** The soft picture itself, for the theme picker. */
        fun picture(): Bitmap? = now
    }

    /** A whole page of it, with the theme's props drifting behind the panes. */
    class Wall(c: Context) : View(c) {
        private val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        private val r = Rect()
        private var props: Theme.Props? = null
        private val t0 = SystemClock.uptimeMillis()
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); Glass.add(this) }
        override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.remove(this) }
        override fun onDraw(c: Canvas) {
            c.drawColor(0xFF08070B.toInt())
            val pic = now ?: return
            r.set(0, 0, width, height)
            c.drawBitmap(pic, null, r, p)
            val th = Theme.id()
            if (th == 0) { c.drawColor(0x66060509); return }
            c.drawColor(0x2E060509)
            var pr = props
            if (pr == null || pr.k != th) { pr = Theme.Props(th); props = pr }
            val move = P.b(P.MOTION, true)
            pr.draw(c, width.toFloat(), height.toFloat(), if (move) (SystemClock.uptimeMillis() - t0) / 1000f + 20 else 20f)
            if (move) postInvalidateDelayed(33)
        }
    }

    // ---------------------------------------------------------------- one pane

    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val r = RectF()
    private val q = RectF()
    private val loc = IntArray(2)
    private val m = Matrix()
    private var lens: Any? = null
    private var rim: Shader? = null
    private var sheen: Shader? = null
    private var rw = 0f
    private var rh = 0f

    /** Tint 0..1 is how milky the pane is. */
    fun draw(c: Canvas, v: View, w: Float, h: Float, rad: Float, tint: Float) {
        val rd = Math.min(rad, Math.min(w, h) / 2)
        r.set(0f, 0f, w, h)
        val pic = now; val sh = shader
        if (pic == null || sh == null) { p.shader = null; p.style = Paint.Style.FILL; p.color = 0x40FFFFFF; c.drawRoundRect(r, rd, rd, p); return }
        v.getLocationInWindow(loc)
        val ox = loc[0].toFloat(); val oy = loc[1].toFloat()
        if (Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated) { bend(c, sh, w, h, ox, oy, rd, tint); return }
        val z = 1 / scale
        m.setScale(z, z); m.postTranslate(-ox, -oy)
        sh.setLocalMatrix(m)
        p.style = Paint.Style.FILL; p.color = 0xFFFFFFFF.toInt(); p.shader = sh
        c.drawRoundRect(r, rd, rd, p)
        val band = Math.min(Ui.dp(13f).toFloat(), Math.min(w, h) * .3f)
        p.style = Paint.Style.STROKE
        for (i in 0 until 3) {
            val inn = band * (2 - i) / 3 + band / 6; val zz = z * (1.18f + i * .2f)
            val x = BitmapShader(pic, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR)
            val mm = Matrix()
            mm.setScale(zz, zz)
            mm.postTranslate(w / 2 - (ox + w / 2) * scale * zz, h / 2 - (oy + h / 2) * scale * zz)
            x.setLocalMatrix(mm)
            p.shader = x
            p.strokeWidth = band / 3 + 1
            q.set(inn, inn, w - inn, h - inn)
            c.drawRoundRect(q, Math.max(1f, rd - inn), Math.max(1f, rd - inn), p)
        }
        p.style = Paint.Style.FILL; p.shader = null
        p.color = Ui.Pen.alpha(0xFFFFFFFF.toInt(), tint)
        c.drawRoundRect(r, rd, rd, p)
        if (rim == null || rw != w || rh != h) {
            rw = w; rh = h
            sheen = LinearGradient(0f, 0f, 0f, h, intArrayOf(0x1CFFFFFF, 0x04FFFFFF, 0x00FFFFFF), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP)
            rim = LinearGradient(0f, 0f, w * .7f, h, intArrayOf(0x99FFFFFF.toInt(), 0x1AFFFFFF, 0x59FFFFFF), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
        }
        p.color = 0xFFFFFFFF.toInt(); p.shader = sheen
        c.drawRoundRect(r, rd, rd, p)
        val e = Math.max(1f, Ui.dp(1.1f).toFloat())
        p.shader = rim; p.style = Paint.Style.STROKE; p.strokeWidth = e
        r.inset(e / 2, e / 2)
        c.drawRoundRect(r, rd - e / 2, rd - e / 2, p)
        p.shader = null; p.style = Paint.Style.FILL
    }

    @TargetApi(33)
    private fun bend(c: Canvas, bg: BitmapShader, w: Float, h: Float, ox: Float, oy: Float, rad: Float, tint: Float) {
        var s = lens as RuntimeShader?
        if (s == null) { s = RuntimeShader(LENS); lens = s }
        bg.setLocalMatrix(null)
        s.setFloatUniform("size", w, h); s.setFloatUniform("org", ox, oy); s.setFloatUniform("k", scale); s.setFloatUniform("rad", rad)
        s.setFloatUniform("band", Math.min(Ui.dp(24f).toFloat(), Math.min(w, h) * .48f)); s.setFloatUniform("bend", Math.min(Ui.dp(70f).toFloat(), Math.min(w, h) * .9f)); s.setFloatUniform("tint", tint)
        s.setInputShader("bg", bg)
        p.style = Paint.Style.FILL; p.color = 0xFFFFFFFF.toInt(); p.shader = s
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
    }
}
