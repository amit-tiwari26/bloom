package app.bloom.walls

import android.content.Context
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A live scene on any surface: the wallpaper, the lock screen, the editor and the gallery all use this one class, so what
 * is previewed is exactly what is applied. It owns a drawing thread and draws only when something moves: a still phone
 * costs one frame a minute.
 */
class Stage(c: Context) : Choreographer.FrameCallback {
    companion object {
        private val IO: ExecutorService = Executors.newSingleThreadExecutor { r -> val t = Thread(r, "bloom-io"); t.priority = Thread.NORM_PRIORITY - 1; t }
        private const val GAP = 28_000_000L
        private const val SLOW = 60_000_000L

        private fun clip(v: Float): Float = Math.max(-1f, Math.min(1f, v))
    }

    private val c: Context = c.applicationContext
    private val th = HandlerThread("bloom-gl", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    val h = Handler(th.looper)
    private val ui = Handler(Looper.getMainLooper())
    private var egl: Egl? = null
    private var painter: Painter? = null
    private var motion: Motion? = null
    private var cho: Choreographer? = null

    private var w = 0
    private var hh = 0
    private var surface = false
    private var visible = false
    private var posted = false
    private var dirty = false
    private var artStale = false
    private var dead = false
    private var look: Look? = null
    private var wanted: Look? = null
    private var left: Look? = null
    private val tex = HashMap<String, Painter.Tex>()
    private val loading = HashSet<String>()

    private var scene = Look.LOCK
    private var cur: FloatArray? = null
    private var from: FloatArray? = null
    private var fromPack: String? = null
    private var shown: String? = null
    /** Where the next design opens from: 0 left edge, 1 right edge. */
    private var side = .5f
    private var t = 1f
    private var dur = 1f
    private var tx = 0f
    private var ty = 0f
    private var vx = 0f
    private var vy = 0f
    private var gx = 0f
    private var gy = 0f
    private var fx = 0f
    private var fy = 0f
    private var page = 0f
    private var dolly = 0f
    /** How much of the depth movement is on: it eases in and out with its switch. */
    private var deep = 0f
    private var spatial = false
    private var last = 0L
    private val t0 = SystemClock.uptimeMillis()
    private var slowRun = 0
    /** Graphics that cannot keep up draw the effect less often, and at worst not at all; the picture stays sharp. */
    private var lite = false
    /** How strong the live effect is now: it fades in and out, and is drawn at half the usual pace to spare the battery. */
    private var fxTime = 3f
    private var fxAmt = 0f
    private var leftAmt = 0f
    private var lastDraw = 0L
    private var gap = GAP
    /** On the home screen nothing sways by itself. */
    @Volatile var calm = false

    /** Sways gently by itself: for the gallery, and on phones with no motion sensor at all. */
    @Volatile var sway = false
    @Volatile var still = false
    /** No clock at all, for the opening. */
    @Volatile var bare = false
    /** Called on the main thread after the first real frame. */
    var onReady: Runnable? = null

    /** Photos likely to be wanted next, ready before the finger moves. */
    @Volatile private var near: Set<String> = emptySet()
    @Volatile private var needed: Set<String> = emptySet()

    private val minute: Runnable = object : Runnable {
        override fun run() {
            if (!visible) return
            dirty = true; kick()
            h.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000 + 30)
        }
    }

    // Stays below every field: the drawing thread may run this before the constructor is done.
    init {
        h.post {
            cho = Choreographer.getInstance()
            motion = Motion(this.c, h) { x, y -> gx = x; gy = y; kick() }
            try { egl = Egl(); painter = Painter(this.c) }
            catch (e: RuntimeException) { android.util.Log.e("Bloom", "graphics failed", e); egl = null }
        }
    }

    fun attach(win: Any, w: Int, hh: Int) {
        h.post {
            val e = egl
            if (dead || e == null) return@post
            this.w = w; this.hh = hh
            surface = e.window(win)
            GLES20.glDisable(GLES20.GL_BLEND)
            dirty = true
            now()
        }
    }

    fun resize(w: Int, hh: Int) { h.post { if (dead) return@post; this.w = w; this.hh = hh; dirty = true; now() } }

    /** Waits until the drawing thread has let go of the surface, because Android destroys it right after. */
    fun detach() { sync { surface = false; egl?.buffer(1, 1) } }

    /** Draws before returning, when Android asks for a frame at once. */
    fun drawNow() { sync({ if (!dead) { dirty = true; now() } }, 200) }

    /** One frame although nobody is looking: it is the first thing seen when the screen lights again. */
    fun paint() { h.post { if (!dead) { dirty = true; now() } } }

    private fun sync(r: Runnable) { sync(r, 600) }
    private fun sync(r: Runnable, ms: Int) {
        val l = CountDownLatch(1)
        if (!h.post { try { r.run() } finally { l.countDown() } }) return
        try { l.await(ms.toLong(), TimeUnit.MILLISECONDS) } catch (e: InterruptedException) { Thread.currentThread().interrupt() }
    }

    fun close() {
        h.post {
            dead = true; surface = false; visible = false
            motion?.run(false)
            h.removeCallbacksAndMessages(null)
            cho?.removeFrameCallback(this)
            // Gone for good: a late detach() may still be waiting in line and must not touch it.
            val e = egl
            if (e != null) { for (x in tex.values) x.free(); tex.clear(); painter?.close(); e.close(); egl = null }
            th.quitSafely()
        }
    }

    /** The next design comes in from the side the finger pulled it from. */
    fun look(l: Look, right: Boolean) { h.post { side = if (right) 1f else 0f }; look(l) }

    fun look(l: Look) { val k = l.copy(); h.post { wanted = k; setting(); settle() } }

    fun near(vararg ids: String) { h.post { near = ids.toHashSet(); settle() } }

    /** The new design takes over once its photo is ready; until then the old one stays, so there is never a black frame. */
    private fun settle() {
        val want = wanted
        if (dead || egl == null || want == null) return
        val need = want.pack[scene]
        for (s in want.pack) have(s)
        for (s in near) have(s)
        if (tex.containsKey(need)) {
            val old = look
            val same = old != null && old.pack[scene] == need
            look = want
            if (old == null || cur == null || !same && !visible) { // nobody is looking: it is simply there the next time
                cur = Painter.scene(want, scene); shown = need; t = 1f; left = null; fromPack = null; artStale = true
                if (old != null) now()
            }
            else if (!same) { left = old; leftAmt = fxAmt; fxAmt = 0f; painter?.leave(); artStale = true; move(old.pack[scene], 620f) }
            else if (t >= 1) cur = Painter.scene(want, scene)
            else if (from == null) from = cur?.clone()
            dirty = true; kick()
            val ready = onReady
            if (old == null && ready != null) ui.post(ready)
        }
        needed = want.pack.toHashSet()
        fetch(need)
        for (s in want.pack) fetch(s)
        if (tex.containsKey(need)) for (s in near) fetch(s)
        // Photos no scene needs any more.
        val keep = want.pack.toHashSet()
        keep.addAll(near)
        look?.let { keep.addAll(it.pack) }
        val fp = fromPack
        if (t < 1 && fp != null) keep.add(fp)
        val i = tex.values.iterator()
        while (i.hasNext()) { val x = i.next(); if (!keep.contains(x.id)) { x.free(); i.remove() } }
    }

    private fun have(s: String) { if (s.isNotEmpty() && !tex.containsKey(s)) { val x = Painter.take(s, Pack.small(width())); if (x != null) tex[s] = x } }

    private fun width(): Int = if (w > 0) w else c.resources.displayMetrics.widthPixels

    private fun fetch(id: String) {
        if (id.isEmpty() || tex.containsKey(id) || !loading.add(id)) return
        val sw = width()
        IO.execute {
            // Swiped past already: no time lost on it.
            val stale = !needed.contains(id) && !near.contains(id)
            val p = if (stale) null else Pack.load(c, id, sw)
            val sent = h.post {
                loading.remove(id)
                if (p == null) { if (stale && !dead && (needed.contains(id) || near.contains(id))) fetch(id); return@post }
                val pn = painter
                if (!dead && egl != null && pn != null) { if (!tex.containsKey(id)) tex[id] = Painter.share(pn.upload(id, p)); settle() }
                p.recycle()
            }
            if (!sent && p != null) p.recycle()
        }
    }

    fun scene(s: Int, animate: Boolean) {
        h.post {
            if (s == scene && t >= 1) return@post
            if (s == scene) return@post
            val l = look
            val was = l?.pack?.get(scene)
            scene = s
            sensors()
            if (l == null || cur == null) return@post
            if (!animate) { t = 1f; cur = Painter.scene(l, s); shown = l.pack[s]; dirty = true; kick(); settle(); return@post }
            left = null
            move(was, if (s == Look.AOD) 300f else if (s == Look.HOME) 320f else 220f)
        }
    }

    private fun move(was: String?, ms: Float) {
        from = cur?.clone()
        fromPack = was
        dur = ms
        t = 0f
        dirty = true
        kick()
    }

    fun scene(): Int = scene

    fun visible(v: Boolean) {
        h.post {
            if (dead) return@post
            visible = v
            if (v) setting()
            sensors()
            h.removeCallbacks(minute)
            if (v) { gap = GAP; lite = false; slowRun = 0; last = 0; dirty = true; artStale = true; minute.run() }
        }
    }

    /** Reads the switch again. */
    private fun setting() { val s = P.spatial(); if (s != spatial) { spatial = s; sensors(); dirty = true; kick() } }

    private fun sensors() {
        val m = motion ?: return
        val run = visible && moves()
        m.run(run)
        if (!run) { gx = 0f; gy = 0f }
    }

    /** Battery saver. */
    fun still(s: Boolean) { h.post { still = s; sensors(); kick() } }

    fun page(x: Float) { h.post { if (page != x) { page = x; dirty = true; kick() } } }

    /** A finger on the preview tilts the scene too. */
    fun push(x: Float, y: Float) { h.post { fx = -x; fy = -y; kick() } }

    fun refresh() { h.post { artStale = true; dirty = true; kick() } }

    private fun kick() { val k = cho; if (!posted && surface && visible && k != null) { posted = true; k.postFrameCallback(this) } }

    private fun moves(): Boolean = spatial && !still && scene != Look.AOD
    private fun falling(): Boolean { val l = look; return l != null && l.fx > 0 && l.live && !still && !lite && scene != Look.AOD }
    private fun alive(): Boolean = falling() || fxAmt > .01f && scene != Look.AOD || sway && !still && scene != Look.AOD

    override fun doFrame(ns: Long) {
        posted = false
        if (!surface || !visible || look == null) return
        // The time of the screen refresh, not of this call: steps of exactly one frame are what makes movement look smooth.
        val dt = if (last == 0L) .012f else Math.min(.05f, (ns - last) / 1e9f)
        if (last != 0L) measure((ns - last) / 1e6f)
        fxAmt += ((if (falling()) 1 else 0) - fxAmt) * Math.min(1f, dt * 3)
        if (fxAmt > .01f) fxTime = (fxTime + dt) % 1800f
        last = ns
        if (sway && !still) { val s = (SystemClock.uptimeMillis() - t0) / 1000f; gx = Math.sin(s * .9).toFloat() * .75f; gy = Math.cos(s * .7).toFloat() * .45f }
        // On the always-on scene the picture wanders a few pixels every minute, so nothing burns into the screen.
        val min = (System.currentTimeMillis() / 60_000 % 1440).toDouble()
        val wx = if (scene == Look.AOD) Math.sin(min * 1.7).toFloat() * .4f else clip(gx + fx + page)
        val wy = if (scene == Look.AOD) Math.cos(min * 1.1).toFloat() * .4f else clip(gy + fy)
        // Keeps up with the hand: the further behind, the faster it follows, so a turn has no delay and a still hand no jitter.
        val off = Math.hypot((wx - tx).toDouble(), (wy - ty).toDouble()).toFloat()
        val k = 1 - Math.exp((-dt * Math.min(140f, 16 + 900 * off)).toDouble()).toFloat()
        val ox = tx; val oy = ty; val od = deep
        tx += (wx - tx) * k; ty += (wy - ty) * k
        val want = if (moves()) 1f else 0f
        deep += (want - deep) * (1 - Math.exp((-dt * 7).toDouble()).toFloat())
        if (Math.abs(want - deep) < .004f) deep = want
        val moving = (deep > 0 || scene == Look.AOD) && (Math.abs(tx - ox) + Math.abs(ty - oy) > .0006f || off > .012f) || deep != od
        val anim = t < 1; val live = alive()
        val draw = dirty || anim || moving || live && ns - lastDraw >= (if (calm || gap > GAP) gap else GAP / 2)
        if (anim) t = Math.min(1f, t + dt * 1000 / dur)
        if (draw) { lastDraw = ns; render(); if (anim && t >= 1) { left = null; side = .5f; shown = look?.pack?.get(scene); sensors(); settle(); dirty = true } }
        if (moving || anim || live || dirty) kick() else last = 0
    }

    private fun now() { if (surface && look != null) render() }

    private fun render() {
        dirty = false
        val l = look ?: return
        val pn = painter ?: return
        val eg = egl ?: return
        val lf = left
        l.tilt = deep
        if (lf != null) lf.tilt = deep
        pn.prepare(l, w, hh, artStale)
        artStale = false
        val time = fxTime
        GLES20.glViewport(0, 0, w, hh)
        val to = Painter.scene(l, scene)
        if (bare) to[Painter.CA] = 0f
        val fp = fromPack
        val old = if (t < 1 && fp != null) tex[fp] else null
        val now = tex[l.pack[scene]] ?: old ?: tex[shown ?: ""]
        if (now == null) { settle(); return }
        val fr = from
        val cr = cur
        val put: FloatArray
        if (t < 1 && fr != null && cr != null) {
            val e = 1 - Math.pow((1 - t).toDouble(), 3.2).toFloat(); val z = Math.sin(Math.PI * Math.min(1f, t * 1.15f)).toFloat() * (1 - t)
            for (i in to.indices) cr[i] = fr[i] + (to[i] - fr[i]) * e
            dolly = z * .20f
            if (old != null && old !== now) {
                GLES20.glDisable(GLES20.GL_BLEND)
                val at = if (lf != null) Painter.scene(lf, scene) else cr
                if (lf != null) System.arraycopy(to, 0, cr, 0, to.size)
                if (bare) at[Painter.CA] = 0f
                pn.draw(lf ?: l, old, at, tx, ty, dolly, 1f, .5f, .5f, time, if (lf != null) leftAmt else fxAmt, w, hh, true, lf != null)
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                pn.draw(l, now, cr, tx, ty, -dolly * .6f, e * .999f, if (lf != null) side else .5f, if (lf != null) .5f else .66f, time, fxAmt, w, hh, true, false)
                GLES20.glDisable(GLES20.GL_BLEND)
                if (!eg.swap()) surface = false
                return
            }
            put = cr
        } else { cur = to; put = to; dolly = 0f }
        pn.draw(l, now, put, tx, ty, dolly, 1f, .5f, .5f, time, fxAmt, w, hh, true, false)
        if (!eg.swap()) surface = false
    }

    /** Time between two frames in a row. Many long ones mean the graphics cannot keep up. */
    private fun measure(ms: Float) { if (ms > 34) { if (++slowRun > 30) { slowRun = 0; if (gap < SLOW) gap = SLOW else lite = true } } else if (slowRun > 0) slowRun-- }

    /** Where the digits are on the screen now, for dragging them: centre and half size, 0..1. */
    fun digits(): FloatArray { val a = painter?.art; return if (a == null) floatArrayOf(.5f, .2f, .3f, .06f) else floatArrayOf(a.cx, a.cy, a.hw, a.hh) }
}
