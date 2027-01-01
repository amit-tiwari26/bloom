package app.bloom.walls

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout

/** The small floating glass bar. Its drop of colour stretches as it moves. */
@SuppressLint("ViewConstructor")
class Dock(c: Context, go: Ui.OnInt) : FrameLayout(c) {
    private val g = Glass()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val icons = Array(3) { i -> Icon(c, i) }
    private val labels = Array(3) { i -> Ui.text(c, NAMES[i], 11.5f, Ui.Type.medium, 0) }
    private var sel = 0
    private var a = 0f
    private var b = 1f
    private var an: ValueAnimator? = null

    init {
        setWillNotDraw(false)
        val row = Ui.row(c)
        for (i in 0 until 3) {
            val t = Ui.col(c)
            t.gravity = Gravity.CENTER
            t.addView(icons[i], Ui.lp(Ui.dp(22f), Ui.dp(22f), 0f))
            labels[i].setPadding(0, Ui.dp(4f), 0, 0)
            labels[i].maxLines = 1
            t.addView(labels[i], Ui.lp(-2, -2, 0f))
            t.setOnClickListener { v -> if (i != sel) Ui.tap(v); go.set(i) }
            t.contentDescription = NAMES[i]
            row.addView(t, Ui.lp(0, -1, 1f))
        }
        val m = Ui.dp(5f)
        row.setPadding(m, m, m, m)
        addView(row, FrameLayout.LayoutParams(-1, -1))
        pick(0, false)
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); Glass.add(this) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); Glass.remove(this) }

    fun pick(k: Int, animate: Boolean) {
        val right = k > sel
        sel = k
        for (i in 0 until 3) {
            val col = if (i == k) Ui.Skin.s.onAccent else 0xF2FFFFFF.toInt()
            icons[i].col = col; icons[i].invalidate()
            labels[i].setTextColor(col)
            (icons[i].parent as View).isSelected = i == k
        }
        an?.cancel()
        if (!animate) { a = k.toFloat(); b = (k + 1).toFloat(); invalidate(); return }
        val fa = a
        val fb = b
        val n = ValueAnimator.ofFloat(0f, 1f)
        an = n
        n.setDuration(560)
        n.interpolator = null
        n.addUpdateListener { v ->
            val x = v.animatedFraction
            val lead = Ui.SPRING.getInterpolation(Math.min(1f, x * 1.35f))
            val lag = Ui.EASE.getInterpolation(Math.max(0f, x * 1.3f - .3f))
            a = fa + (k - fa) * (if (right) lag else lead)
            b = fb + (k + 1 - fb) * (if (right) lead else lag)
            invalidate()
        }
        n.start()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        g.draw(c, this, w, h, h / 2, .10f)
        val m = Ui.dp(5f).toFloat()
        val cw = (w - 2 * m) / 3
        val sq = Math.max(0f, b - a - 1) * Ui.dp(3f)
        r.set(Math.max(m, m + cw * a), m + sq, Math.min(w - m, m + cw * b), h - m - sq)
        p.style = Paint.Style.FILL; p.color = Ui.Skin.s.accent
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, p)
    }

    class Icon(c: Context, val k: Int) : View(c) {
        var col = 0
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val s = width / 24f
            c.scale(s, s)
            p.color = col; p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            val q = Path()
            if (k == 0) {
                q.addRoundRect(RectF(6f, 2.5f, 18f, 21.5f), 3.5f, 3.5f, Path.Direction.CW)
                q.moveTo(6f, 17f); q.cubicTo(9f, 12f, 11f, 12f, 13f, 15f); q.cubicTo(14.5f, 13f, 16f, 13f, 18f, 15.5f)
            } else if (k == 1) {
                q.addRoundRect(RectF(3f, 3f, 21f, 21f), 6f, 6f, Path.Direction.CW); q.moveTo(12f, 8f); q.lineTo(12f, 16f); q.moveTo(8f, 12f); q.lineTo(16f, 12f)
            } else if (k == 2) {
                val y = floatArrayOf(6f, 12f, 18f)
                val x = floatArrayOf(15.5f, 8f, 13f)
                for (i in 0 until 3) { q.moveTo(3f, y[i]); q.lineTo(x[i] - 2.5f, y[i]); q.moveTo(x[i] + 2.5f, y[i]); q.lineTo(21f, y[i]); q.addCircle(x[i], y[i], 2.5f, Path.Direction.CW) }
            } else if (k == 3) { q.moveTo(12f, 3f); q.lineTo(12f, 21f); q.moveTo(3f, 12f); q.lineTo(21f, 12f) }
            else { q.moveTo(20f, 14.2f); q.cubicTo(14f, 17f, 7.2f, 11.5f, 9.8f, 4f); q.cubicTo(1.6f, 6.6f, 1.6f, 17.6f, 9.4f, 20.2f); q.cubicTo(14f, 21.6f, 18.4f, 18.8f, 20f, 14.2f); q.close() }
            c.drawPath(q, p)
        }
    }

    companion object {
        val NAMES = arrayOf("Walls", "Create", "Settings")
    }
}
