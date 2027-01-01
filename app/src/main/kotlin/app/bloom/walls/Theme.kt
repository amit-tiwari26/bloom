package app.bloom.walls

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/** The app's own look (never the wallpaper's): a colour mood and a few slow props behind the glass. */
class Theme private constructor(val name: String, val base: Int, val accent: Int, vararg val pools: Int) {
    companion object {
        const val WALL = 0
        const val SAKURA = 1
        const val OCEAN = 2
        const val COSMOS = 3
        const val DIWALI = 4
        const val JUNGLE = 5
        const val RETRO = 6
        const val PEARL = 7

        val ALL = arrayOf(
            Theme("Wallpaper", 0xFF08070B.toInt(), 0xFFE6DEFF.toInt()),
            Theme("Sakura", 0xFF2E0F24.toInt(), 0xFFFFB3CF.toInt(), 0xFFB8336F.toInt(), 0xFF6E2A6B.toInt(), 0xFFD96C8F.toInt(), 0xFF3B1640.toInt(), 0xFF8E2C5C.toInt()),
            Theme("Ocean", 0xFF04202F.toInt(), 0xFF8FEBFF.toInt(), 0xFF0E7C9A.toInt(), 0xFF0A4C86.toInt(), 0xFF13A09A.toInt(), 0xFF062F52.toInt(), 0xFF0B6A8E.toInt()),
            Theme("Cosmos", 0xFF0B0A24.toInt(), 0xFFC9B6FF.toInt(), 0xFF4A2FB0.toInt(), 0xFF1D2A80.toInt(), 0xFF7A2F9E.toInt(), 0xFF120F40.toInt(), 0xFF2B3FA8.toInt()),
            Theme("Diwali", 0xFF260C10.toInt(), 0xFFFFC46B.toInt(), 0xFFC4541A.toInt(), 0xFF8E1F3A.toInt(), 0xFFDB8A24.toInt(), 0xFF4A1140.toInt(), 0xFF9C3A1C.toInt()),
            Theme("Jungle", 0xFF06221C.toInt(), 0xFFC4F08A.toInt(), 0xFF157A55.toInt(), 0xFF0B4F4E.toInt(), 0xFF5B8F2E.toInt(), 0xFF07352F.toInt(), 0xFF1C8F6B.toInt()),
            Theme("Retro", 0xFF170A33.toInt(), 0xFFFF9BE8.toInt(), 0xFF7A1FA8.toInt(), 0xFF1F3FB8.toInt(), 0xFFD0307F.toInt(), 0xFF240F5C.toInt(), 0xFF3A6BE0.toInt()),
            Theme("Pearl", 0xFF16181D.toInt(), 0xFFE9EDF5.toInt(), 0xFF4B5361.toInt(), 0xFF343A46.toInt(), 0xFF66707F.toInt(), 0xFF20242C.toInt(), 0xFF565F6E.toInt()),
        )

        fun id(): Int = Math.max(0, Math.min(ALL.size - 1, P.i(P.THEME, 0)))

        /** The soft colours, small enough to paint at once; glass bends this same picture. */
        fun soft(k: Int, w: Int, h: Int): Bitmap {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            ground(c, k, w.toFloat(), h.toFloat())
            return b
        }

        private val AT = arrayOf(floatArrayOf(.12f, .08f, .95f), floatArrayOf(.95f, .30f, .85f), floatArrayOf(.25f, .56f, .85f), floatArrayOf(.90f, .76f, .80f), floatArrayOf(.10f, .97f, .75f))

        private fun ground(c: Canvas, k: Int, w: Float, h: Float) {
            val t = ALL[k]
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            c.drawColor(t.base)
            for (i in t.pools.indices) {
                val x = AT[i][0] * w; val y = AT[i][1] * h; val r = AT[i][2] * w
                p.shader = RadialGradient(x, y, r, intArrayOf(Ui.Pen.alpha(t.pools[i], .88f), Ui.Pen.alpha(t.pools[i], .42f), Ui.Pen.alpha(t.pools[i], 0f)), floatArrayOf(0f, .48f, 1f), Shader.TileMode.CLAMP)
                c.drawRect(x - r, y - r, x + r, y + r, p)
            }
        }
    }

    // ---------------------------------------------------------------- props

    /** Draws one theme's props. Heavy shapes are kept between frames; only positions change. */
    class Props(val k: Int) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        private val s = Paint(Paint.ANTI_ALIAS_FLAG)
        private val petal = Path()
        private val leaf = Path()
        private val q = Path()
        private val r = RectF()
        private var w = 0f
        private var h = 0f
        private var u = 0f
        private var a: Shader? = null
        private var b: Shader? = null
        private var d: Shader? = null
        private var e: Shader? = null

        init {
            s.style = Paint.Style.STROKE; s.strokeCap = Paint.Cap.ROUND; s.strokeJoin = Paint.Join.ROUND
            // One unit long, stem at 0,0, tip up.
            petal.moveTo(0f, 0f); petal.cubicTo(-.62f, -.28f, -.52f, -.92f, -.13f, -1f); petal.lineTo(0f, -.86f); petal.lineTo(.13f, -1f); petal.cubicTo(.52f, -.92f, .62f, -.28f, 0f, 0f); petal.close()
            leaf.moveTo(0f, 0f); leaf.cubicTo(-.34f, -.22f, -.34f, -.68f, 0f, -1f); leaf.cubicTo(.34f, -.68f, .34f, -.22f, 0f, 0f); leaf.close()
        }

        companion object {
            /** The same for a given number, spread evenly over 0..1. */
            private fun rnd(i: Int, j: Int): Float { val v = Math.sin(i * 127.1 + j * 311.7) * 43758.5453; return (v - Math.floor(v)).toFloat() }
            private fun wrap(v: Float): Float = v - Math.floor(v.toDouble()).toFloat()
            private fun sin(v: Double): Float = Math.sin(v).toFloat()

            private fun light(col: Int): Shader = RadialGradient(0f, 0f, 1f, intArrayOf(col, Ui.Pen.alpha(col, .35f * (col ushr 24) / 255f), Ui.Pen.alpha(col, 0f)), floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP)
        }

        fun draw(c: Canvas, w: Float, h: Float, t: Float) {
            if (this.w != w || this.h != h) { this.w = w; this.h = h; u = Math.min(w, h * .56f); a = null; b = null; d = null; e = null }
            p.shader = null; p.style = Paint.Style.FILL
            when (k) {
                SAKURA -> sakura(c, t)
                OCEAN -> ocean(c, t)
                COSMOS -> cosmos(c, t)
                DIWALI -> diwali(c, t)
                JUNGLE -> jungle(c, t)
                RETRO -> retro(c, t)
                PEARL -> pearl(c, t)
            }
        }

        private fun shape(c: Canvas, f: Path, x: Float, y: Float, size: Float, turn: Float, flat: Float, col: Int) {
            c.save(); c.translate(x, y); c.rotate(turn); c.scale(size * flat, size)
            p.color = col; c.drawPath(f, p); c.restore()
        }

        private fun glow(c: Canvas, x: Float, y: Float, rad: Float, g: Shader?, al: Float) {
            c.save(); c.translate(x, y); c.scale(rad, rad); p.shader = g; p.alpha = Math.round(255 * al); c.drawCircle(0f, 0f, 1f, p); p.shader = null; p.alpha = 255; c.restore()
        }

        private fun flower(c: Canvas, x: Float, y: Float, size: Float, turn: Float) {
            for (i in 0 until 5) shape(c, petal, x, y, size, turn + i * 72, .92f, if (i % 2 == 0) 0xFFFFD3E2.toInt() else 0xFFFFC0D6.toInt())
            p.color = 0xFFE0608F.toInt(); c.drawCircle(x, y, size * .17f, p)
            s.color = 0xFFF08FB2.toInt(); s.strokeWidth = size * .035f
            for (i in 0 until 5) {
                val g = Math.toRadians((turn + 36 + i * 72).toDouble()); val dx = Math.cos(g).toFloat() * size * .36f; val dy = Math.sin(g).toFloat() * size * .36f
                c.drawLine(x, y, x + dx, y + dy, s); p.color = 0xFFFFE9A8.toInt(); c.drawCircle(x + dx, y + dy, size * .05f, p)
            }
        }

        private fun sakura(c: Canvas, t: Float) {
            val sway = sin(t * .5) * 1.6f
            c.save(); c.rotate(sway, w, 0f)
            s.color = 0xFF3A1822.toInt()
            q.rewind(); q.moveTo(w + u * .04f, u * .10f); q.cubicTo(w - u * .16f, u * .13f, w - u * .26f, u * .26f, w - u * .50f, u * .25f); s.strokeWidth = u * .022f; c.drawPath(q, s)
            q.rewind(); q.moveTo(w - u * .19f, u * .19f); q.cubicTo(w - u * .20f, u * .28f, w - u * .13f, u * .36f, w - u * .15f, u * .45f); s.strokeWidth = u * .012f; c.drawPath(q, s)
            val f = arrayOf(floatArrayOf(.50f, .245f, .052f), floatArrayOf(.38f, .235f, .066f), floatArrayOf(.27f, .205f, .078f), floatArrayOf(.13f, .135f, .070f), floatArrayOf(.05f, .17f, .060f), floatArrayOf(.17f, .30f, .060f), floatArrayOf(.14f, .40f, .050f), floatArrayOf(.42f, .285f, .040f))
            for (i in f.indices) flower(c, w - u * f[i][0], u * f[i][1], u * f[i][2], (i * 31).toFloat())
            c.restore()
            for (i in 0 until 15) {
                val z = .5f + rnd(i, 1) * .7f; val y = wrap(rnd(i, 2) + t * .028f * z); val x = wrap(rnd(i, 3) - t * .012f * z + sin(t * .7 + i) * .022f)
                shape(c, petal, x * w * 1.1f - w * .05f, y * h * 1.1f - h * .05f, u * .040f * z, t * 34 * z + i * 40, .35f + .6f * Math.abs(sin(t * 1.1 * z + i)), Ui.Pen.alpha(0xFFFFC6DA.toInt(), .42f + .4f * (z - .5f)))
            }
        }

        private fun bubble(c: Canvas, x: Float, y: Float, rad: Float) {
            if (d == null) { d = RadialGradient(0f, 0f, 1f, intArrayOf(0x08FFFFFF, 0x14FFFFFF, 0x7AD8FAFF), floatArrayOf(0f, .72f, 1f), Shader.TileMode.CLAMP); e = RadialGradient(0f, 0f, 1f, 0xE6FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP) }
            glow(c, x, y, rad, d, 1f); glow(c, x - rad * .38f, y - rad * .42f, rad * .30f, e, .95f); glow(c, x + rad * .36f, y + rad * .44f, rad * .34f, e, .35f)
        }

        private fun ocean(c: Canvas, t: Float) {
            if (a == null) a = LinearGradient(0f, 0f, 0f, h * .62f, 0x3BBFF6FF, 0x00BFF6FF, Shader.TileMode.CLAMP)
            p.shader = a
            for (i in 0 until 4) {
                val x = w * (.30f + i * .24f + .03f * sin(t * .22 + i * 1.7)); val n = u * (.05f + .03f * i % .07f)
                q.rewind(); q.moveTo(x, -4f); q.lineTo(x + n, -4f); q.lineTo(x - u * .22f + n * 3, h * .62f); q.lineTo(x - u * .34f, h * .62f); q.close(); c.drawPath(q, p)
            }
            p.shader = null
            // A little shoal passing by.
            for (i in 0 until 6) {
                val x = wrap(.35f + t * .016f + i * .055f + rnd(i, 4) * .03f) * 1.5f - .25f; val y = .105f + rnd(i, 5) * .085f + .004f * sin(t * 1.3 + i); val z = u * (.026f + rnd(i, 6) * .014f)
                c.save(); c.translate(x * w, y * h); c.scale(z, z); p.color = 0x8CC8F6FF.toInt()
                q.rewind(); q.moveTo(1f, 0f); q.quadTo(.2f, -.62f, -.7f, -.04f); q.lineTo(-1.25f, -.40f + .12f * sin((t * 7 + i).toDouble())); q.lineTo(-1.25f, .40f + .12f * sin((t * 7 + i).toDouble())); q.lineTo(-.7f, .04f); q.quadTo(.2f, .62f, 1f, 0f); q.close(); c.drawPath(q, p); c.restore()
            }
            for (i in 0 until 7) {
                val x = w * (if (i < 4) .02f + i * .055f else .82f + (i - 4) * .07f); val H = h * (.10f + rnd(i, 7) * .10f); val l = u * .05f * sin(t * .8 + i)
                s.color = if (i % 2 == 0) 0x8C0B5C62.toInt() else 0x8C127C74.toInt(); s.strokeWidth = u * .022f
                q.rewind(); q.moveTo(x, h + 4); q.cubicTo(x - l, h - H * .4f, x + l * 1.4f, h - H * .7f, x + l, h - H); c.drawPath(q, s)
            }
            for (i in 0 until 13) {
                val z = .35f + rnd(i, 1) * rnd(i, 8) * 1.7f; val y = 1.06f - wrap(rnd(i, 2) + t * .022f * (1.5f - z * .5f)) * 1.12f
                bubble(c, w * (rnd(i, 3) + .02f * sin(t * 1.2 + i * 2)), h * y, u * .042f * z)
            }
            bubble(c, w * .84f, h * .15f + u * .012f * sin(t * .9), u * .105f)
        }

        private fun cosmos(c: Canvas, t: Float) {
            for (i in 0 until 70) {
                val z = rnd(i, 1); val al = .25f + .65f * (.5f + .5f * sin(t * (.6 + z * 1.6) + i * 2.4))
                p.color = Ui.Pen.alpha(if (i % 9 == 0) 0xFFFFE0B8.toInt() else 0xFFFFFFFF.toInt(), al); c.drawCircle(rnd(i, 2) * w, rnd(i, 3) * h, u * (.0016f + .0034f * z * z), p)
            }
            val R = u * .135f; val x = w * .82f; val y = h * .115f + u * .010f * sin(t * .5)
            if (a == null) {
                a = RadialGradient(-.38f, -.42f, 1.75f, intArrayOf(0xFFFFE3C2.toInt(), 0xFFE79BC6.toInt(), 0xFF6A3FC0.toInt(), 0xFF1A1250.toInt()), floatArrayOf(0f, .28f, .66f, 1f), Shader.TileMode.CLAMP); b = light(0x66B08CFF)
                d = RadialGradient(-.35f, -.4f, 1.7f, intArrayOf(0xFFEAF0FF.toInt(), 0xFF8E9BC8.toInt(), 0xFF20264F.toInt()), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
            }
            glow(c, x, y, R * 2.3f, b, 1f)
            c.save(); c.translate(x, y); c.rotate(-20f)
            r.set(-R * 1.95f, -R * .50f, R * 1.95f, R * .50f)
            ring(c, R, 180f)
            glow(c, 0f, 0f, R, a, 1f)
            ring(c, R, 0f)
            c.restore()
            val g = t * .10; glow(c, w * .52f + u * .10f * Math.cos(g).toFloat(), h * .075f + u * .03f * sin(g), u * .026f, d, 1f)
            val n = t % 9f
            if (n < .9f) { val v = n / .9f; val X = w * (.15f + .5f * v); val Y = h * (.03f + .10f * v); s.color = Ui.Pen.alpha(0xFFFFFFFF.toInt(), .8f * (1 - v)); s.strokeWidth = u * .005f; c.drawLine(X, Y, X - u * .13f, Y - u * .055f, s) }
        }
        private fun ring(c: Canvas, R: Float, from: Float) {
            s.strokeCap = Paint.Cap.BUTT
            s.color = 0xD9F2D3E8.toInt(); s.strokeWidth = R * .13f; c.drawArc(r, from, 180f, false, s)
            r.inset(R * .22f, R * .06f); s.color = 0x8CC9A6FF.toInt(); s.strokeWidth = R * .10f; c.drawArc(r, from, 180f, false, s); r.inset(-R * .22f, -R * .06f)
            s.strokeCap = Paint.Cap.ROUND
        }

        private fun lantern(c: Canvas, x: Float, len: Float, z: Float, t: Float, i: Int) {
            val turn = 3.2f * sin(t * .8 + i * 1.9)
            c.save(); c.rotate(turn, x, 0f)
            s.color = 0x80FFD9A0.toInt(); s.strokeWidth = u * .004f; c.drawLine(x, -4f, x, len, s)
            val fl = .82f + .10f * sin(t * 5.3 + i * 3) + .08f * sin(t * 8.1 + i)
            glow(c, x, len + z * .9f, z * 3.0f, b, fl)
            c.translate(x, len); c.scale(z, z)
            q.rewind(); q.moveTo(-.34f, .12f); q.cubicTo(-1.0f, .55f, -.95f, 1.30f, -.34f, 1.72f); q.lineTo(.34f, 1.72f); q.cubicTo(.95f, 1.30f, 1.0f, .55f, .34f, .12f); q.close()
            p.shader = a; c.drawPath(q, p); p.shader = null
            s.color = 0x66B2370E; s.strokeWidth = .045f
            for (m in floatArrayOf(-.52f, 0f, .52f)) { q.rewind(); q.moveTo(m * .55f, .12f); q.cubicTo(m * 1.35f, .6f, m * 1.35f, 1.25f, m * .55f, 1.72f); c.drawPath(q, s) }
            p.color = 0xFFE9A23A.toInt(); c.drawRoundRect(-.40f, 0f, .40f, .15f, .06f, .06f, p); c.drawRoundRect(-.40f, 1.69f, .40f, 1.84f, .06f, .06f, p)
            s.color = 0xFFE9A23A.toInt(); s.strokeWidth = .05f; for (j in -1..1) c.drawLine(j * .2f, 1.84f, j * .24f, 2.35f, s)
            c.restore()
        }

        private fun diwali(c: Canvas, t: Float) {
            if (a == null) { a = RadialGradient(0f, .95f, 1.05f, intArrayOf(0xFFFFF6D0.toInt(), 0xFFFFC04D.toInt(), 0xFFE4571F.toInt(), 0xFFA32222.toInt()), floatArrayOf(0f, .32f, .78f, 1f), Shader.TileMode.CLAMP); b = light(0x8CFFA63D.toInt()); d = light(0xCCFFD27A.toInt()) }
            lantern(c, w * .56f, h * .022f, u * .036f, t, 1); lantern(c, w * .74f, h * .050f, u * .052f, t, 2); lantern(c, w * .91f, h * .028f, u * .066f, t, 3)
            for (i in 0 until 20) {
                val z = .4f + rnd(i, 1); val y = 1.04f - wrap(rnd(i, 2) + t * .020f * z) * 1.08f
                glow(c, w * (rnd(i, 3) + .03f * sin(t * .6 + i)), h * y, u * .020f * z, d, .35f + .5f * Math.abs(sin(t * .9 + i * 1.3)))
            }
            for (i in 0 until 5) {
                val x = w * (.10f + i * .20f); val y = h * .972f; val z = u * .055f; val fl = 1 + .10f * sin((t * 7 + i * 2).toDouble()) + .06f * sin((t * 11 + i).toDouble())
                glow(c, x, y - z * .75f, z * 2.1f, b, .9f)
                shape(c, leaf, x, y - z * .12f, z * 1.15f * fl, 3 * sin((t * 3 + i).toDouble()), 1f, 0xFFFFC24A.toInt()); shape(c, leaf, x, y - z * .14f, z * .62f * fl, 2 * sin((t * 3 + i).toDouble()), 1f, 0xFFFFF7D8.toInt())
                q.rewind(); q.moveTo(x - z, y - z * .16f); q.quadTo(x, y + z * .02f, x + z, y - z * .16f); q.cubicTo(x + z * .72f, y + z * .66f, x - z * .72f, y + z * .66f, x - z, y - z * .16f); q.close(); p.color = 0xFFA8431F.toInt(); c.drawPath(q, p)
                s.color = 0xFFE9A23A.toInt(); s.strokeWidth = z * .07f; q.rewind(); q.moveTo(x - z * .82f, y + z * .08f); q.quadTo(x, y + z * .30f, x + z * .82f, y + z * .08f); c.drawPath(q, s)
            }
        }

        /** A palm-like frond: pairs of leaves along a bent stem. */
        private fun frond(c: Canvas, x: Float, y: Float, len: Float, turn: Float, dark: Int, lit: Int) {
            c.save(); c.translate(x, y); c.rotate(turn)
            s.color = dark; s.strokeWidth = len * .018f; q.rewind(); q.moveTo(0f, 0f); q.quadTo(len * .06f, -len * .5f, 0f, -len); c.drawPath(q, s)
            for (i in 1..9) {
                val f = i / 9.5f; val sx = len * .12f * f * (1 - f); val z = len * (.42f - .24f * Math.abs(f - .35f) - .10f * f); val g = 74 - 40 * f
                shape(c, leaf, sx, -len * f, z, -g, .62f, dark); shape(c, leaf, sx, -len * f, z, g, .62f, lit)
            }
            shape(c, leaf, 0f, -len * .98f, len * .20f, 0f, .7f, lit)
            c.restore()
        }

        private fun jungle(c: Canvas, t: Float) {
            val m = sin(t * .55) * 2.2f; val n = sin(t * .43 + 1) * 2.4f
            frond(c, w * 1.04f, -u * .03f, u * .52f, -122 + m, 0xFF0C4A38.toInt(), 0xFF12654A.toInt())
            frond(c, w * 1.05f, u * .02f, u * .46f, -92 - n, 0xFF17784F.toInt(), 0xFF239A63.toInt())
            frond(c, w * 1.02f, -u * .06f, u * .40f, -152 + n, 0xFF2B8F4E.toInt(), 0xFF55B85F.toInt())
            frond(c, -w * .04f, h * 1.01f, u * .50f, 38 + n, 0xFF0C4A38.toInt(), 0xFF12654A.toInt())
            frond(c, -w * .05f, h * 1.0f, u * .40f, 66 - m, 0xFF17784F.toInt(), 0xFF2BA068.toInt())
            frond(c, w * 1.04f, h * 1.02f, u * .46f, -44 + m, 0xFF0F5A40.toInt(), 0xFF1D8457.toInt())
            if (a == null) a = light(0xE6E9FF9A.toInt())
            for (i in 0 until 16) glow(c, w * (rnd(i, 2) + .05f * sin(t * .31 + i * 2)), h * (rnd(i, 3) + .02f * sin(t * .47 + i)), u * (.012f + .016f * rnd(i, 1)), a, Math.max(0f, sin(t * (.7 + rnd(i, 4) * .8) + i * 1.7)))
        }

        private fun retro(c: Canvas, t: Float) {
            val R = u * .20f; val x = w * .80f; val y = h * .125f
            if (a == null) { a = LinearGradient(0f, y - R, 0f, y + R, intArrayOf(0xFFFFE36E.toInt(), 0xFFFF7A5C.toInt(), 0xFFFF2E9A.toInt()), null, Shader.TileMode.CLAMP); b = light(0x80FF4FB8.toInt()); d = LinearGradient(0f, h * .80f, 0f, h, 0x00FF6BE0, 0xCCFF6BE0.toInt(), Shader.TileMode.CLAMP) }
            for (i in 0 until 34) { p.color = Ui.Pen.alpha(0xFFFFFFFF.toInt(), .2f + .5f * Math.abs(sin(t * .8 + i * 1.9))); c.drawCircle(rnd(i, 2) * w, rnd(i, 3) * h * .7f, u * (.0016f + .002f * rnd(i, 1)), p) }
            glow(c, x, y, R * 1.9f, b, .85f + .1f * sin(t * .9))
            p.shader = a
            c.save(); q.rewind(); q.addCircle(x, y, R, Path.Direction.CW); c.clipPath(q)
            c.drawRect(x - R, y - R, x + R, y + R * .02f, p)
            for (i in 0 until 6) { val top = y + R * (.02f + i * .165f); val gap = R * (.03f + i * .016f); c.drawRect(x - R, top + gap, x + R, top + R * .165f, p) }
            c.restore(); p.shader = null
            val H = h * .80f; val D = h - H; s.shader = d; s.color = 0xFFFFFFFF.toInt(); s.strokeWidth = Math.max(1f, u * .0032f)
            for (i in -9..9) c.drawLine(w * .5f + i * w * .055f, H, w * .5f + i * w * .24f, h, s)
            for (i in 0 until 9) { val f = (i + wrap(t * .28f)) / 9f; val Y = H + D * f * f; c.drawLine(0f, Y, w, Y, s) }
            s.shader = null
        }

        private fun pearl(c: Canvas, t: Float) {
            if (a == null) { a = RadialGradient(-.36f, -.44f, 1.65f, intArrayOf(0xFFFFFFFF.toInt(), 0xFFD5DAE6.toInt(), 0xFF8C94A6.toInt(), 0xFF3A404D.toInt()), floatArrayOf(0f, .30f, .68f, 1f), Shader.TileMode.CLAMP); b = RadialGradient(0f, 0f, 1f, 0x66000000, 0, Shader.TileMode.CLAMP); d = null }
            s.color = 0x38FFFFFF; s.strokeWidth = u * .003f
            for (i in 0 until 4) c.drawCircle(w * .86f, h * .11f, u * (.24f + i * .085f + .006f * sin(t * .6 + i)), s)
            val o = arrayOf(floatArrayOf(.84f, .105f, .110f), floatArrayOf(.62f, .070f, .036f), floatArrayOf(.69f, .165f, .022f), floatArrayOf(.05f, .50f, .046f), floatArrayOf(.96f, .60f, .060f), floatArrayOf(.12f, .965f, .080f), floatArrayOf(.90f, .955f, .040f))
            for (i in o.indices) { val x = w * o[i][0]; val y = h * o[i][1] + u * .016f * sin(t * .55 + i * 1.7); val z = u * o[i][2]; glow(c, x + z * .2f, y + z * .45f, z * 1.35f, b, 1f); glow(c, x, y, z, a, 1f) }
        }
    }

    /** A small picture of the theme for the picker. */
    @SuppressLint("ViewConstructor")
    class Chip(c: Context, private val k: Int, private val on: Boolean, wall: Bitmap?) : View(c) {
        private var pic: Bitmap? = if (k == WALL) wall else null
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        init { Ui.round(this, 22f) }

        override fun onDraw(c: Canvas) {
            val w = width; val h = height
            var b = pic
            if (k != WALL && b == null) {
                b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); pic = b
                val v = Canvas(b); ground(v, k, w.toFloat(), h.toFloat()); v.save(); v.translate(-w * .5f, 0f); v.scale(1.5f, 1.5f); Props(k).draw(v, w.toFloat(), h * 1.6f, 3.3f); v.restore()
            }
            if (b != null) { val z = Math.max(w / b.width.toFloat(), h / b.height.toFloat()); c.save(); c.translate((w - b.width * z) / 2, (h - b.height * z) / 2); c.scale(z, z); c.drawBitmap(b, 0f, 0f, p); c.restore() }
            p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(if (on) 5f else 2f).toFloat(); p.color = if (on) 0xFFFFFFFF.toInt() else 0x40FFFFFF
            c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), Ui.dp(22f).toFloat(), Ui.dp(22f).toFloat(), p)
        }
    }
}
