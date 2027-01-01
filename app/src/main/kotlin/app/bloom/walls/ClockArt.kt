package app.bloom.walls

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.BatteryManager
import android.text.format.DateFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Draws the time as four grey pictures packed in one texture: the part behind the subject, the part in front of it, a
 * soft height map that the glass and metal styles read their curves from, and the small lines of text.
 */
class ClockArt {
    var px: ByteBuffer? = null
    var w = 0
    var h = 0
    /** Where the picture sits on the screen, 0..1. */
    var left = 0f
    var top = 0f
    var right = 0f
    var bottom = 0f
    /** Middle of the digits themselves, the point the clock scales around. */
    var cx = 0f
    var cy = 0f
    /** Half the size of the digits, for touch and gradients. */
    var hw = 0f
    var hh = 0f
    /** The same before the turn, in screen widths, and where hours end and minutes begin along it (-1..1). */
    var lw = 0f
    var lh = 0f
    var cut = 0f
    var tall = false

    companion object {
        const val INFO_NONE = 0
        const val INFO_DATE = 1
        const val INFO_BATTERY = 2
        const val INFO_TEXT = 3
        const val INFO_CITY = 4
        const val INFO_ALARM = 5
        const val INFO_DATE_LONG = 6
        const val INFO_DAY = 7
        const val INFO_WEEKDAY = 8
        const val INFO_YEAR = 9
        const val INFO_SHORT = 10
        val INFO = arrayOf("Nothing", "Date", "Battery", "Your text", "World clock", "Next alarm", "Full date", "30 May", "Saturday", "30 May 2026", "Sat, May 30")

        /** A fixed moment for the gallery pictures; 0 means now. */
        var frozen = 0L

        fun now(): Long = if (frozen != 0L) frozen else System.currentTimeMillis()

        /** The widest digits, used by one thread while it looks for a place for the clock. */
        val widest = ThreadLocal<Boolean>()

        fun time(c: Context, l: Look, z: TimeZone?): Array<String> {
            if (widest.get() != null) return arrayOf(digits(if (l.layout > 0 || l.hours == 2) "08" else "10", l.digits), digits("48", l.digits))
            val k = Calendar.getInstance(z ?: TimeZone.getDefault())
            k.timeInMillis = now()
            val h24 = l.hours == 2 || l.hours == 0 && DateFormat.is24HourFormat(c)
            var hr = k.get(Calendar.HOUR_OF_DAY)
            if (!h24) { hr %= 12; if (hr == 0) hr = 12 }
            val a = if (h24 || l.layout > 0) String.format(Locale.US, "%02d", hr) else hr.toString(); val b = String.format(Locale.US, "%02d", k.get(Calendar.MINUTE))
            return arrayOf(digits(a, l.digits), digits(b, l.digits))
        }

        fun digits(s: String, kind: Int): String {
            if (kind == 0) return s
            val b = StringBuilder()
            for (ch in s) b.append(if (ch >= '0' && ch <= '9') ((if (kind == 1) 0x966 else 0x660) + (ch - '0')).toChar() else ch)
            return b.toString()
        }

        fun info(c: Context, l: Look, kind: Int): String {
            val now = Date(now())
            when (kind) {
                INFO_DATE -> return SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(now)
                INFO_DATE_LONG -> return SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)
                INFO_DAY -> return SimpleDateFormat("d MMM", Locale.getDefault()).format(now)
                INFO_WEEKDAY -> return SimpleDateFormat("EEEE", Locale.getDefault()).format(now)
                INFO_YEAR -> return SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(now)
                INFO_SHORT -> return SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now)
                INFO_BATTERY -> {
                    val i = c.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return ""
                    val pc = Math.round(i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100f / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)))
                    return (if (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) "Charging " else "Battery ") + pc + "%"
                }
                INFO_TEXT -> return l.text
                INFO_CITY -> {
                    if (l.city.isEmpty()) return ""
                    val t = time(c, l, TimeZone.getTimeZone(l.city))
                    return l.city.substring(l.city.lastIndexOf('/') + 1).replace('_', ' ') + "  " + t[0] + ":" + t[1]
                }
                INFO_ALARM -> {
                    val a = (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextAlarmClock
                    return if (a == null) "No alarm" else "Alarm " + DateFormat.format(if (DateFormat.is24HourFormat(c)) "EEE HH:mm" else "EEE h:mm a", a.triggerTime)
                }
                else -> return ""
            }
        }

        /** Two paths, hours (with any colon) and minutes, centred on the origin, for a screen w pixels wide. */
        private fun shapes(o: ClockArt, c: Context, l: Look, w: Float, p: Paint): Array<Path> {
            val t = time(c, l, null)
            p.typeface = Fonts.face(c, l.font, l.weight)
            p.textSize = 200f
            p.letterSpacing = l.spacing
            // Sized by a fixed pattern, so the clock does not breathe as the digits change.
            val two = l.layout == 1 || l.layout == 3
            val ref = p.measureText(digits(if (two) "00" else if (l.layout == 2) "0000" else "00:00", l.digits)) + (if (l.layout == 2) 14 else 0)
            p.textSize = 200 * l.size * w * (if (two) .78f else 1f) / ref
            val a = Path(); val b = Path()
            val r = RectF()
            val full = Path()
            val zero = digits("0", l.digits)
            p.getTextPath(zero, 0, zero.length, 0f, 0f, full)
            full.computeBounds(r, true)
            val dh = r.height(); val mid = r.centerY()
            if (two) {
                val gap = dh * .12f; val dx = if (l.layout == 3) p.measureText(zero) * .42f else 0f
                p.textAlign = Paint.Align.CENTER
                p.getTextPath(t[0], 0, t[0].length, -dx, -mid - (dh + gap) / 2, a)
                p.getTextPath(t[1], 0, t[1].length, dx, -mid + (dh + gap) / 2, b)
                p.textAlign = Paint.Align.LEFT
            } else {
                val s = if (l.layout == 2) t[0] else t[0] + ":"
                val gap = if (l.layout == 2) p.textSize * .07f else 0f; val wa = p.measureText(s); val wb = p.measureText(t[1]); val x = -(wa + gap + wb) / 2
                if (l.layout == 2) p.getTextPath(s, 0, s.length, x, -mid, a)
                else {
                    p.getTextPath(t[0], 0, t[0].length, x, -mid, a)
                    // The colon is lifted to the middle of the digits; most fonts leave it sitting low.
                    val colon = Path()
                    p.getTextPath(":", 0, 1, x + p.measureText(t[0]), -mid, colon)
                    colon.computeBounds(r, true)
                    colon.offset(0f, -r.centerY())
                    a.addPath(colon)
                }
                p.getTextPath(t[1], 0, t[1].length, x + wa + gap, -mid, b)
            }
            val m = Matrix()
            m.setScale(1f, l.stretch)
            a.transform(m); b.transform(m)
            val u = RectF()
            a.computeBounds(r, true); b.computeBounds(u, true)
            o.tall = two; o.cut = if (two) (r.bottom + u.top) / 2 else (r.right + u.left) / 2
            u.union(r)
            // Centred on what is drawn, so turning and scaling keep it in place.
            o.cut = if (two) (o.cut - u.centerY()) / (u.height() / 2) else (o.cut - u.centerX()) / (u.width() / 2)
            o.lw = u.width() / 2 / w; o.lh = u.height() / 2 / w
            m.reset(); if (!two) m.setTranslate(-u.centerX(), 0f); m.postRotate(l.rot)
            a.transform(m); b.transform(m)
            return arrayOf(a, b)
        }

        fun draw(c: Context, l: Look, sw: Int, sh: Int): ClockArt {
            val o = ClockArt()
            val k = Math.min(1f, 1080f / sw)
            val W = sw * k; val H = sh * k
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val s = shapes(o, c, l, W, p)
            val ra = RectF(); val rb = RectF(); val all = RectF()
            s[0].computeBounds(ra, true); s[1].computeBounds(rb, true)
            all.set(ra); all.union(rb)
            // Nothing is ever cut by the edge of the screen: too wide is made smaller, too far out is moved in.
            val most = Math.min(1f, Math.min(.93f * W / Math.max(1f, all.width()), Math.min(.90f * H, 1700f) / Math.max(1f, all.height())))
            if (most < 1) { val m = Matrix(); m.setScale(most, most); s[0].transform(m); s[1].transform(m); all.left *= most; all.right *= most; all.top *= most; all.bottom *= most; o.lw *= most; o.lh *= most }
            val X = Math.max(.03f - all.left / W, Math.min(.97f - all.right / W, l.x)); val Y = Math.max(.02f - all.top / H, Math.min(.98f - all.bottom / H, l.y))
            o.cx = X; o.cy = Y; o.hw = all.width() / 2 / W; o.hh = all.height() / 2 / H

            // Small lines of text around it.
            val q = Paint(Paint.ANTI_ALIAS_FLAG)
            q.typeface = Fonts.face(c, if (l.line == 2) l.font else if (l.line == 1) "bebas" else if (Fonts.get(l.font).variable() && l.font != "unbounded") l.font else "outfit", if (l.line == 2) l.weight else 600)
            var ts = W * (if (l.line == 1) .088f else if (l.line == 2) .066f else if (l.place == 0) .052f else .056f)
            q.textSize = ts
            if (l.line == 1) { q.style = Paint.Style.STROKE; q.strokeWidth = Math.max(1.6f, W * .0024f); q.letterSpacing = .05f }
            var up = info(c, l, l.above); var dn = info(c, l, l.below)
            if (l.line > 0) { up = up.uppercase(Locale.getDefault()); dn = dn.uppercase(Locale.getDefault()) }
            var upW = q.measureText(up); var dnW = q.measureText(dn); val ux: Float; val uy: Float; val dx: Float; val dy: Float; val z = .90f * W / Math.max(1f, Math.max(upW, dnW))
            // A long line of the user's own is made smaller until it fits the screen.
            if (z < 1) { ts *= z; q.textSize = ts; upW = q.measureText(up); dnW = q.measureText(dn) }
            val edgeL = W * .07f - X * W; val edgeR = W * .93f - X * W
            if (l.place == 1) {
                val a0 = Math.max(edgeL, Math.min(all.left, -W * .2f)); val a1 = Math.min(edgeR, Math.max(all.right, W * .2f))
                ux = a0; dx = a1 - dnW; dy = all.top - ts * .75f; uy = dy
            } else if (l.place == 2) {
                ux = edgeR - upW; dx = edgeR - dnW; uy = Math.max(all.top + ts * .9f, H * .13f - Y * H); dy = uy + ts * 1.32f
            } else if (l.place == 3) {
                ux = -upW / 2; dx = -dnW / 2; dy = all.top - ts * .55f; uy = if (dn.isEmpty()) dy else dy - ts * 1.12f
            } else { ux = -upW / 2; dx = -dnW / 2; uy = all.top - ts * .85f; dy = all.bottom + ts * 1.6f }

            val r = Math.max(6f, Math.min(W * .02f, Math.max(o.lw, o.lh) * W * .03f)); val pad = r * 2.6f + 4
            val box = RectF(all.left - pad, all.top - pad, all.right + pad, all.bottom + pad)
            if (up.isNotEmpty()) box.union(ux - 6, uy - ts * 1.1f, ux + upW + 6, uy + ts * .4f)
            if (dn.isNotEmpty()) box.union(dx - 6, dy - ts * 1.1f, dx + dnW + 6, dy + ts * .4f)
            o.w = Math.min(2048, Math.ceil(box.width().toDouble()).toInt())
            o.h = Math.min(2048, Math.ceil(box.height().toDouble()).toInt())
            o.left = X + box.left / W; o.top = Y + box.top / H
            o.right = o.left + o.w / W; o.bottom = o.top + o.h / H

            val g = Bitmap.createBitmap(o.w, o.h, Bitmap.Config.ALPHA_8)
            val v = Canvas(g)
            v.translate(-box.left, -box.top)
            val out = ByteArray(o.w * o.h * 4); val one = ByteArray(g.rowBytes * o.h)
            val hf = l.depth == 1 || l.depth == 3; val mf = l.depth == 1 || l.depth == 2
            // Fonts that come in one weight are thickened by hand.
            if (!Fonts.get(l.font).variable() && l.weight > 420) { p.style = Paint.Style.FILL_AND_STROKE; p.strokeJoin = Paint.Join.ROUND; p.strokeWidth = (l.weight - 400) / 500f * W * .020f * Math.min(1.4f, l.size) }
            else p.style = Paint.Style.FILL
            if (!hf) v.drawPath(s[0], p)
            if (!mf) v.drawPath(s[1], p)
            take(g, one, out, o.w, o.h, 0)
            if (hf || mf) {
                if (hf) v.drawPath(s[0], p)
                if (mf) v.drawPath(s[1], p)
                take(g, one, out, o.w, o.h, 1)
            }
            p.maskFilter = BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL)
            v.drawPath(s[0], p); v.drawPath(s[1], p)
            take(g, one, out, o.w, o.h, 2)
            if (up.isNotEmpty()) v.drawText(up, ux, uy, q)
            if (dn.isNotEmpty()) v.drawText(dn, dx, dy, q)
            take(g, one, out, o.w, o.h, 3)
            g.recycle()
            val px = ByteBuffer.allocateDirect(out.size).order(ByteOrder.nativeOrder())
            px.put(out).position(0)
            o.px = px
            return o
        }

        private fun take(g: Bitmap, one: ByteArray, out: ByteArray, w: Int, h: Int, ch: Int) {
            g.copyPixelsToBuffer(ByteBuffer.wrap(one))
            val rb = g.rowBytes
            for (y in 0 until h) { var i = y * rb; var j = y * w * 4 + ch; for (x in 0 until w) { out[j] = one[i]; i++; j += 4 } }
            g.eraseColor(0)
        }
    }
}
