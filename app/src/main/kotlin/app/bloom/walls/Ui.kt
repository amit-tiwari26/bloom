package app.bloom.walls

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The app's controls, drawn by hand so they look and feel the same on every phone. */
object Ui {
    fun interface OnInt { fun set(v: Int) }
    fun interface OnBool { fun set(v: Boolean) }

    val SPRING: TimeInterpolator = TimeInterpolator { x -> if (x >= 1) 1f else (1 - Math.pow(2.0, (-9 * x).toDouble()) * Math.cos(x * 8.2)).toFloat() }
    val EASE: TimeInterpolator = PathInterpolator(.2f, .8f, .2f, 1f)
    var d = 1f

    fun init(c: Context) {
        d = c.resources.displayMetrics.density
        Type.medium = Fonts.face(c, "outfit", 500)
        Type.bold = Fonts.face(c, "outfit", 650)
        Type.brand = Fonts.face(c, "unbounded", 700)
    }

    object Type {
        lateinit var medium: Typeface
        lateinit var bold: Typeface
        lateinit var brand: Typeface
    }
    class Skin {
        val base = 0xFF08070B.toInt()
        val ink = 0xFFFFFFFF.toInt()
        val onAccent = 0xFF0E0B14.toInt()
        /** Follows the wallpaper on show. */
        var accent = 0xFFE6DEFF.toInt()

        companion object {
            val s = Skin()
            fun ink(a: Float): Int = Pen.alpha(s.ink, a)
        }
    }
    /** A rounded patch in the colour of the wallpaper on show, always the present one. */
    class Lit(private val r: Float) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: Canvas) { p.color = Skin.s.accent; c.drawRoundRect(RectF(bounds), r, r, p) }
        override fun setAlpha(a: Int) { }
        override fun setColorFilter(f: ColorFilter?) { }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
    object Pen {
        fun alpha(c: Int, a: Float): Int = (c and 0xFFFFFF) or (Math.round(255 * Math.max(0f, Math.min(1f, a))) shl 24)
        fun mix(a: Int, b: Int, t: Float): Int {
            var r = 0
            for (s in 0 until 32 step 8) { val x = (a ushr s) and 255; val y = (b ushr s) and 255; r = r or (Math.round(x + (y - x) * t) shl s) }
            return r
        }
    }

    fun dp(v: Float): Int = Math.round(v * d)
    /** Kotlin does not widen whole numbers by itself. */
    fun dp(v: Int): Int = Math.round(v * d)

    fun text(c: Context, s: String, size: Float, f: Typeface?, col: Int): TextView {
        val t = TextView(c)
        t.text = s; t.textSize = size; t.typeface = f; t.setTextColor(col)
        t.includeFontPadding = false
        t.setLineSpacing(0f, 1.12f)
        return t
    }

    /** The font's tall ascent makes centred labels look high; this settles them on the optical centre. */
    @Suppress("UNUSED_PARAMETER")
    fun settle(t: TextView, size: Float) { t.translationY = 0f }

    /** Content fades out before it reaches the status bar instead of colliding with it. */
    class Page(c: Context) : ScrollView(c) {
        init { isVerticalFadingEdgeEnabled = true }
        override fun getTopFadingEdgeStrength(): Float = Math.min(1f, scrollY / dp(24).toFloat())
        override fun getBottomFadingEdgeStrength(): Float = 0f
        override fun onScrollChanged(l: Int, t: Int, ol: Int, ot: Int) { super.onScrollChanged(l, t, ol, ot); Glass.touch() }
    }

    fun lp(w: Int, h: Int, wt: Float): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, wt)
    fun top(v: View, m: Int): LinearLayout.LayoutParams {
        val p = lp(-1, -2, 0f)
        p.topMargin = dp(m)
        v.layoutParams = p
        return p
    }

    fun row(c: Context): LinearLayout { val l = LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l }
    fun col(c: Context): LinearLayout { val l = LinearLayout(c); l.orientation = LinearLayout.VERTICAL; return l }

    /** Gives any view a soft squeeze while pressed. */
    @SuppressLint("ClickableViewAccessibility")
    fun squish(v: View) {
        v.setOnTouchListener { x, e ->
            val a = e.actionMasked
            if (a == MotionEvent.ACTION_DOWN) x.animate().scaleX(.95f).scaleY(.95f).setDuration(110).setInterpolator(EASE).start()
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) x.animate().scaleX(1f).scaleY(1f).setDuration(520).setInterpolator(SPRING).start()
            false
        }
    }

    fun tap(v: View) { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }

    /** A pane of glass that holds other views. A solid colour makes it a plain filled shape. */
    class Pane(c: Context) : LinearLayout(c) {
        var rad = 28f
        var tint = .09f
        var main = false
        var clear = false
        private val g = Glass()
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()

        init { setWillNotDraw(false); orientation = VERTICAL }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); Glass.add(this) }
        override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.remove(this) }
        override fun onDraw(c: Canvas) {
            if (!main && !clear) { g.draw(c, this, width.toFloat(), height.toFloat(), dp(rad).toFloat(), tint); return }
            val k = Math.min(dp(rad).toFloat(), height / 2f)
            r.set(0f, 0f, width.toFloat(), height.toFloat())
            p.color = if (main) Skin.s.accent else 0x17FFFFFF
            c.drawRoundRect(r, k, k, p)
        }
    }

    fun card(c: Context): Pane { val p = Pane(c); p.setPadding(dp(20), dp(16), dp(20), dp(16)); return p }

    fun button(c: Context, s: String, main: Boolean, r: Runnable): Pane {
        val p = Pane(c)
        p.rad = 26f
        p.main = main
        p.setGravity(Gravity.CENTER)
        p.minimumHeight = dp(50)
        p.setPadding(dp(18), dp(8), dp(18), dp(8))
        val t = text(c, s, 16f, Type.bold, if (main) Skin.s.onAccent else Skin.s.ink)
        t.gravity = Gravity.CENTER
        settle(t, 16f)
        p.addView(t)
        p.setOnClickListener { v -> tap(v); r.run() }
        p.contentDescription = s
        squish(p)
        return p
    }

    /** Switch with a droplet that stretches as it travels. */
    @SuppressLint("ViewConstructor")
    class Toggle(c: Context, private var on: Boolean, private val big: Boolean, label: String, var cb: OnBool?) : View(c) {
        private var pos = if (on) 1f else 0f
        private var vel = 0f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private var an: ValueAnimator? = null

        init {
            contentDescription = label
            isClickable = true; isFocusable = true
            // this.on is the switch as it is now; a bare "on" here would be the value it was made with.
            setOnClickListener { v -> tap(v); flip(!this.on, true) }
        }

        fun flip(v: Boolean, tell: Boolean) {
            if (v == on) return
            on = v
            an?.cancel()
            val m = ValueAnimator.ofFloat(pos, if (v) 1f else 0f)
            an = m
            m.setDuration(620)
            m.interpolator = SPRING
            m.addUpdateListener { a -> val n = a.animatedValue as Float; vel = Math.min(1f, Math.abs(n - pos) * 9); pos = n; invalidate() }
            m.start()
            if (tell) cb?.set(v)
        }

        override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(dp(if (big) 116 else 60), dp(if (big) 64 else 48)) }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = (if (big) height else dp(34)).toFloat()
            val y0 = (height - h) / 2
            val k = Math.max(0f, Math.min(1f, pos))
            r.set(0f, y0, w, y0 + h)
            p.style = Paint.Style.FILL; p.shader = null
            p.color = Pen.mix(Skin.ink(.16f), Skin.s.accent, k)
            c.drawRoundRect(r, h / 2, h / 2, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = dp(1).toFloat(); p.color = Skin.ink(.22f)
            r.inset(dp(.5f).toFloat(), dp(.5f).toFloat())
            c.drawRoundRect(r, h / 2, h / 2, p)
            val m = dp(if (big) 6f else 3.5f).toFloat()
            val s = h - 2 * m
            val st = s * .34f * vel
            val x = m + (w - 2 * m - s) * pos
            r.set(x - st * .5f, y0 + m + st * .22f, x + s + st * .5f, y0 + h - m - st * .22f)
            p.style = Paint.Style.FILL
            p.color = 0xFFFFFFFF.toInt()
            p.shader = LinearGradient(0f, r.top, 0f, r.bottom, 0xFFFFFFFF.toInt(), 0xFFE3DDD8.toInt(), Shader.TileMode.CLAMP)
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, p)
            p.shader = null
            if (big) {
                p.color = Pen.mix(0x55000000, Skin.s.accent, k)
                val cx = r.centerX()
                val cy = r.centerY() + s * .27f
                val fh = s * .56f
                val f = Path()
                f.moveTo(cx, cy - fh); f.cubicTo(cx + fh * .1f, cy - fh * .62f, cx + fh * .42f, cy - fh * .5f, cx + fh * .36f, cy - fh * .22f)
                f.cubicTo(cx + fh * .3f, cy + fh * .06f, cx - fh * .3f, cy + fh * .06f, cx - fh * .36f, cy - fh * .22f)
                f.cubicTo(cx - fh * .42f, cy - fh * .5f, cx - fh * .1f, cy - fh * .62f, cx, cy - fh); f.close()
                c.drawPath(f, p)
            }
            if (vel > 0) { vel *= .86f; if (vel < .02f) vel = 0f; postInvalidateOnAnimation() }
        }

        override fun onInitializeAccessibilityNodeInfo(i: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(i)
            i.className = "android.widget.Switch"; i.isCheckable = true
            @Suppress("DEPRECATION")
            i.setChecked(on)
        }
    }

    /** Slider with a glass drop for a thumb. */
    @SuppressLint("ViewConstructor")
    class Slide(c: Context, label: String, val min: Int, val max: Int, `val`: Int, val cb: OnInt) : View(c) {
        var `val`: Int = Math.max(min, Math.min(max, `val`))
        private var held = false
        private var grow = 0f
        private var downX = 0f
        private var downY = 0f
        private val slop = ViewConfiguration.get(c).scaledTouchSlop
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()

        init {
            contentDescription = label
            isFocusable = true
        }

        override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(MeasureSpec.getSize(w), dp(48)) }

        private fun at(x: Float) {
            val pad = dp(15).toFloat()
            val v = Math.round(min + (max - min) * Math.max(0f, Math.min(1f, (x - pad) / (width - 2 * pad))))
            if (v != `val`) { `val` = v; cb.set(v); invalidate() }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y }
                MotionEvent.ACTION_MOVE -> {
                    // Claim the gesture only once it is clearly sideways, so the page can still scroll.
                    if (!held && Math.abs(e.x - downX) > slop && Math.abs(e.x - downX) > Math.abs(e.y - downY)) {
                        held = true
                        parent.requestDisallowInterceptTouchEvent(true)
                    }
                    if (held) at(e.x)
                    invalidate()
                }
                else -> {
                    if (e.actionMasked == MotionEvent.ACTION_UP) { at(e.x); tap(this) }
                    held = false; invalidate()
                }
            }
            return true
        }

        override fun onDraw(c: Canvas) {
            val pad = dp(15).toFloat()
            val cy = height / 2f
            val w = width - 2 * pad
            val x = pad + w * (`val` - min) / (max - min).toFloat()
            val t = dp(5).toFloat()
            r.set(0f, cy - t, width.toFloat(), cy + t)
            p.style = Paint.Style.FILL; p.color = Skin.ink(.18f)
            c.drawRoundRect(r, t, t, p)
            r.right = x
            p.color = Skin.s.accent
            c.drawRoundRect(r, t, t, p)
            val want = if (held) 1f else 0f
            grow += (want - grow) * .25f
            val rx = dp(17) + dp(5) * grow
            val ry = dp(12) + dp(3) * grow
            r.set(x - rx, cy - ry, x + rx, cy + ry)
            p.color = Pen.alpha(0xFFFFFFFF.toInt(), 1 - .35f * grow)
            c.drawRoundRect(r, ry, ry, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = dp(1).toFloat(); p.color = 0x33000000
            c.drawRoundRect(r, ry, ry, p)
            if (Math.abs(want - grow) > .02f) postInvalidateOnAnimation()
        }

        @Suppress("DEPRECATION")
        override fun onInitializeAccessibilityNodeInfo(i: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(i)
            i.className = "android.widget.SeekBar"
            i.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, min.toFloat(), max.toFloat(), `val`.toFloat())
            i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }

        override fun performAccessibilityAction(a: Int, b: Bundle?): Boolean {
            val s = Math.max(1, (max - min) / 10)
            if (a == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || a == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                `val` = Math.max(min, Math.min(max, `val` + (if (a == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) s else -s)))
                cb.set(`val`); invalidate()
                return true
            }
            return super.performAccessibilityAction(a, b)
        }
    }

    /** A row of choices with one liquid highlight. The leading edge moves first, so it stretches. */
    @SuppressLint("ViewConstructor")
    class Seg(c: Context, items: Array<String>, private var sel: Int, cb: OnInt) : ViewGroup(c) {
        /** On top of a photo it needs a darker ground. */
        var dark = false
        private var a = 0f
        private var b = 0f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val g = Glass()
        private var an: ValueAnimator? = null

        init {
            setWillNotDraw(false)
            for (k in items.indices) {
                val t = text(c, items[k], 14.5f, Type.medium, 0)
                t.gravity = Gravity.CENTER
                t.maxLines = 1
                settle(t, 14.5f)
                // this.sel is the present choice; a bare "sel" here would be the first one.
                t.setOnClickListener { v -> if (k != this.sel) { tap(v); go(k); cb.set(k) } }
                addView(t)
            }
            tint()
        }

        private fun tint() {
            for (i in 0 until childCount) {
                val t = getChildAt(i) as TextView
                t.setTextColor(if (i == sel) Skin.s.onAccent else Skin.ink(.86f))
                t.isSelected = i == sel
            }
        }

        fun pick(k: Int) { if (k != sel) go(k) }

        private fun go(k: Int) {
            val fa = a
            val fb = b
            val ta = k.toFloat()
            val tb = (k + 1).toFloat()
            val right = k > sel
            sel = k
            tint()
            an?.cancel()
            val m = ValueAnimator.ofFloat(0f, 1f)
            an = m
            m.setDuration(480)
            m.interpolator = null
            m.addUpdateListener { v ->
                val x = v.animatedFraction
                val lead = EASE.getInterpolation(Math.min(1f, x * 1.7f))
                val lag = EASE.getInterpolation(Math.max(0f, x * 1.25f - .25f))
                a = fa + (ta - fa) * (if (right) lag else lead)
                b = fb + (tb - fb) * (if (right) lead else lag)
                invalidate()
            }
            m.start()
        }

        override fun onMeasure(w: Int, h: Int) {
            val W = MeasureSpec.getSize(w)
            val n = childCount
            val cw = (W - dp(8)) / n
            for (i in 0 until n) {
                val t = getChildAt(i) as TextView
                t.textSize = 14.5f
                val tw = t.paint.measureText(t.text.toString())
                if (tw > cw - dp(8)) t.textSize = Math.max(11f, 14.5f * (cw - dp(8)) / tw)
                t.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(40), MeasureSpec.EXACTLY))
            }
            setMeasuredDimension(W, dp(48))
        }

        override fun onLayout(ch: Boolean, l: Int, t: Int, rr: Int, bb: Int) {
            val n = childCount
            val cw = (width - dp(8)) / n
            for (i in 0 until n) getChildAt(i).layout(dp(4) + cw * i, dp(4), dp(4) + cw * (i + 1), dp(44))
            if (an?.isRunning != true) { a = sel.toFloat(); b = (sel + 1).toFloat() }
        }

        override fun onDraw(c: Canvas) {
            val h = height / 2f
            r.set(0f, 0f, width.toFloat(), height.toFloat())
            p.color = Skin.ink(.10f)
            if (dark) g.draw(c, this, width.toFloat(), height.toFloat(), h, .10f) else c.drawRoundRect(r, h, h, p)
            val cw = (width - dp(8)) / childCount.toFloat()
            r.set(dp(4) + cw * a, dp(4).toFloat(), dp(4) + cw * b, dp(44).toFloat())
            p.color = Skin.s.accent
            c.drawRoundRect(r, dp(20).toFloat(), dp(20).toFloat(), p)
        }
    }

    /** A row of round swatches. */
    @SuppressLint("ViewConstructor")
    class Swatch(c: Context, val a: Int, val b: Int, var sel: Boolean, label: String, r: Runnable) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        init {
            contentDescription = label
            isSelected = sel
            setOnClickListener { v -> tap(v); r.run() }
            squish(this)
        }
        override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(dp(50), dp(50)) }
        override fun onDraw(c: Canvas) {
            val x = width / 2f
            val y = height / 2f
            val r = dp(if (sel) 16 else 19).toFloat()
            p.style = Paint.Style.FILL; p.color = Color.WHITE
            p.shader = LinearGradient(x - r, y - r, x + r, y + r, a, b, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            if (sel) { p.strokeWidth = dp(2.4f).toFloat(); p.color = Skin.s.ink; c.drawCircle(x, y, dp(21.5f).toFloat(), p) }
            else { p.strokeWidth = dp(1).toFloat(); p.color = 0x4DFFFFFF; c.drawCircle(x, y, r, p) }
        }
    }

    /** A small round button with a drawn icon: 0 torch, 1 camera, 2 close, 3 dice, 4 back, 5 bin, 6 sliders, 7 plus, 8 heart. */
    @SuppressLint("ViewConstructor")
    class Round(c: Context, private val k: Int, label: String, r: Runnable) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val g = Glass()
        /** A heart that has been given is filled. */
        var full = false
        fun fill(on: Boolean, label: String) { full = on; contentDescription = label; invalidate() }
        init { contentDescription = label; setOnClickListener { v -> tap(v); r.run() }; squish(this) }
        override fun onMeasure(w: Int, h: Int) { val z = dp(if (k < 2) 56 else if (k == 6 || k == 8) 54 else 48); setMeasuredDimension(z, z) }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val s = w * .46f / 24
            g.draw(c, this, w, w, w / 2, .10f)
            p.style = Paint.Style.STROKE
            c.translate(w * .27f, w * .27f); c.scale(s, s)
            p.color = 0xFFFFFFFF.toInt(); p.strokeWidth = 2f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            val q = Path()
            when (k) {
                0 -> { q.moveTo(7f, 2f); q.lineTo(17f, 2f); q.lineTo(17f, 6f); q.lineTo(14.5f, 10f); q.lineTo(14.5f, 22f); q.lineTo(9.5f, 22f); q.lineTo(9.5f, 10f); q.lineTo(7f, 6f); q.close(); q.moveTo(12f, 13f); q.lineTo(12f, 15f) }
                1 -> { q.addRoundRect(RectF(2f, 6f, 22f, 20f), 3f, 3f, Path.Direction.CW); q.addCircle(12f, 13f, 4f, Path.Direction.CW); q.moveTo(8f, 6f); q.lineTo(9.5f, 3f); q.lineTo(14.5f, 3f); q.lineTo(16f, 6f) }
                2 -> { q.moveTo(5f, 5f); q.lineTo(19f, 19f); q.moveTo(19f, 5f); q.lineTo(5f, 19f) }
                3 -> { q.addRoundRect(RectF(3f, 3f, 21f, 21f), 4f, 4f, Path.Direction.CW); for (a in floatArrayOf(8f, 16f, 12f)) q.addCircle(a, a, .8f, Path.Direction.CW) }
                4 -> { q.moveTo(15f, 4f); q.lineTo(7f, 12f); q.lineTo(15f, 20f) }
                6 -> {
                    val y = floatArrayOf(6f, 12f, 18f)
                    val x = floatArrayOf(15f, 8f, 13f)
                    for (i in 0 until 3) { q.moveTo(3f, y[i]); q.lineTo(x[i] - 2.4f, y[i]); q.moveTo(x[i] + 2.4f, y[i]); q.lineTo(21f, y[i]); q.addCircle(x[i], y[i], 2.4f, Path.Direction.CW) }
                }
                8 -> { heart(q); if (full) { p.style = Paint.Style.FILL_AND_STROKE; p.color = LOVE } }
                7 -> { q.moveTo(12f, 4f); q.lineTo(12f, 20f); q.moveTo(4f, 12f); q.lineTo(20f, 12f) }
                else -> { q.moveTo(4f, 6f); q.lineTo(20f, 6f); q.moveTo(6f, 6f); q.lineTo(7f, 21f); q.lineTo(17f, 21f); q.lineTo(18f, 6f); q.moveTo(9f, 6f); q.lineTo(9f, 3f); q.lineTo(15f, 3f); q.lineTo(15f, 6f) }
            }
            c.drawPath(q, p)
        }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); Glass.add(this) }
        override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.remove(this) }
    }

    const val LOVE = 0xFFFF4F78.toInt()

    /** In a field of 24. */
    fun heart(q: Path) { q.moveTo(12f, 20.5f); q.cubicTo(5f, 15.5f, 2.5f, 12f, 2.5f, 8.6f); q.cubicTo(2.5f, 3.2f, 9.2f, 1.8f, 12f, 6.4f); q.cubicTo(14.8f, 1.8f, 21.5f, 3.2f, 21.5f, 8.6f); q.cubicTo(21.5f, 12f, 19f, 15.5f, 12f, 20.5f); q.close() }

    /** The small heart on a card: no glass of its own, so a page full of them scrolls freely. */
    class Heart(c: Context) : View(c) {
        private var on = false
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val q = Path()
        init { heart(q); p.strokeWidth = 2f; p.strokeJoin = Paint.Join.ROUND; squish(this) }
        fun set(on: Boolean, name: String) { this.on = on; contentDescription = (if (on) "Remove from favourites: " else "Add to favourites: ") + name; invalidate() }
        override fun onMeasure(w: Int, h: Int) { setMeasuredDimension(dp(44), dp(44)) }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val r = dp(15).toFloat()
            val s = dp(17) / 24f
            p.style = Paint.Style.FILL; p.color = 0x73000000
            c.drawCircle(w / 2, w / 2, r, p)
            c.translate(w / 2 - 12 * s, w / 2 - 11.4f * s); c.scale(s, s)
            p.style = if (on) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE; p.color = if (on) LOVE else 0xFFFFFFFF.toInt()
            c.drawPath(q, p)
        }
    }

    /** A pill in a row of choices. */
    fun chip(c: Context, s: String, on: Boolean, r: Runnable): TextView {
        val t = text(c, s, 14.5f, Type.medium, if (on) Skin.s.onAccent else Skin.ink(.9f))
        t.gravity = Gravity.CENTER
        t.setPadding(dp(16), 0, dp(16), 0)
        t.minHeight = dp(40)
        val g = GradientDrawable()
        g.setCornerRadius(dp(20).toFloat()); g.setColor(if (on) Skin.s.accent else 0x1AFFFFFF)
        t.background = if (on) Lit(dp(20).toFloat()) else g
        t.isSelected = on
        t.setOnClickListener { v -> tap(v); r.run() }
        squish(t)
        return t
    }

    /** Rounds the corners of anything, video surfaces included. */
    fun round(v: View, rad: Float) {
        v.clipToOutline = true
        v.outlineProvider = object : ViewOutlineProvider() { override fun getOutline(x: View, o: Outline) { o.setRoundRect(0, 0, x.width, x.height, dp(rad).toFloat()) } }
    }
}
