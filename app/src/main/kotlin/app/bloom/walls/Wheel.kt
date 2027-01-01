package app.bloom.walls

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.MotionEvent
import android.view.View

/** Every hue around, paler towards the middle. */
@SuppressLint("ViewConstructor")
class Wheel(c: Context, col: Int, private val cb: Ui.OnInt) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var ring: Shader? = null
    private val hsv = FloatArray(3)

    init { contentDescription = "Colour wheel"; set(col) }

    fun set(col: Int) { val h = hsv[0]; Color.colorToHSV(col, hsv); if (hsv[1] < .01f) hsv[0] = h; invalidate() }

    override fun onMeasure(w: Int, h: Int) { val s = Math.min(MeasureSpec.getSize(w), Ui.dp(168f)); setMeasuredDimension(s, s) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(e.actionMasked != MotionEvent.ACTION_UP)
        val r = width / 2f
        val x = e.x - r
        val y = e.y - r
        hsv[0] = (Math.toDegrees(Math.atan2(y.toDouble(), x.toDouble())) + 360).toFloat() % 360
        hsv[1] = Math.min(1f, Math.hypot(x.toDouble(), y.toDouble()).toFloat() / (r - Ui.dp(12f)))
        if (hsv[2] < .15f) hsv[2] = 1f // black has no hue to turn
        cb.set(Color.HSVToColor(hsv))
        invalidate()
        return true
    }

    override fun onDraw(c: Canvas) {
        val r = width / 2f
        val `in` = r - Ui.dp(12f)
        if (ring == null) ring = ComposeShader(SweepGradient(r, r, intArrayOf(0xFFFF0000.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt(), 0xFF00FFFF.toInt(), 0xFF0000FF.toInt(), 0xFFFF00FF.toInt(), 0xFFFF0000.toInt()), null),
            RadialGradient(r, r, `in`, 0xFFFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP), PorterDuff.Mode.SRC_OVER)
        p.style = Paint.Style.FILL; p.shader = ring
        c.drawCircle(r, r, `in`, p)
        p.shader = null
        val a = Math.toRadians(hsv[0].toDouble())
        val x = r + Math.cos(a).toFloat() * `in` * hsv[1]
        val y = r + Math.sin(a).toFloat() * `in` * hsv[1]
        p.color = 0xFFFFFFFF.toInt(); c.drawCircle(x, y, Ui.dp(11f).toFloat(), p)
        p.color = Color.HSVToColor(hsv); c.drawCircle(x, y, Ui.dp(8.5f).toFloat(), p)
    }
}
