package app.bloom.walls

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Makes a wallpaper on one page: tap a phone, choose a photo, pick the clock, set it. One phone for a single photo; or
 * three side by side for always-on, lock screen and home screen. Every photo gets its depth by itself.
 */
class Maker : Activity() {
    private lateinit var k: Look
    private var count = 0
    private var tab = 0
    private var onlyHome = false
    /** What the user has chosen by hand is not changed again when another photo comes in. */
    private var styled = false
    private var moved = false
    private lateinit var phones: Array<Phone>
    private lateinit var root: FrameLayout
    private lateinit var body: LinearLayout
    private lateinit var set: Ui.Pane
    private var use: Use? = null
    private lateinit var maker: Build3D
    private var making = -1
    @Volatile private var gone = false
    private val source = arrayOfNulls<Uri>(3)
    private val io: ExecutorService = Executors.newSingleThreadExecutor()
    private val soft: ExecutorService = Executors.newSingleThreadExecutor()
    private val h = Handler(Looper.getMainLooper())

    @Suppress("DEPRECATION")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val s: String? = if (b != null) b.getString(LOOK) else intent.getStringExtra(LOOK)
        k = if (s == null) Look() else Look.from(s)
        if (s == null) { k.name = "My Bloom" }
        count = if (b != null) b.getInt(COUNT) else if (k.set()) 3 else intent.getIntExtra(COUNT, 1)
        moved = first().isNotEmpty()
        styled = moved
        if (b != null) slot = b.getInt("slot")

        root = FrameLayout(this)
        root.addView(Glass.Wall(this), FrameLayout.LayoutParams(-1, -1))
        val m = resources.displayMetrics
        val page = Ui.Page(this)
        page.isVerticalScrollBarEnabled = false
        page.isFillViewport = true
        val c = Ui.col(this)
        c.gravity = Gravity.CENTER_HORIZONTAL
        c.setPadding(Ui.dp(16f), Ui.dp(44f), Ui.dp(16f), 0)
        page.addView(c)

        val top = Ui.row(this)
        top.addView(Ui.Round(this, 4, "Back") { finish() })
        var q = Ui.lp(0, -2, 1f)
        q.leftMargin = Ui.dp(14f)
        top.addView(Ui.text(this, if (count == 3) "3 Scenes" else "1 Photo", 26f, Ui.Type.bold, 0xFFFFFFFF.toInt()), q)
        top.addView(Ui.Round(this, 6, "More options") { more() })
        c.addView(top, Ui.lp(-1, -2, 0f))

        // The phones take whatever height the controls leave.
        var high = root(m) - Ui.dp((44 + 54 + 16 + (if (count == 3) 24 else 0) + 14 + 48 + 172 + 58 + (if (count == 3) 0 else 60) + 12 + 54 + 28).toFloat())
        high = Math.max(Ui.dp(190f), high)
        val shape = m.widthPixels / root(m).toFloat()
        var wide = Math.round(high * shape)
        val room = (m.widthPixels - Ui.dp(32f) - Ui.dp(10f) * (count - 1)) / count
        if (wide > room) { wide = room; high = Math.round(wide / shape) }
        val row = Ui.row(this)
        row.gravity = Gravity.CENTER
        phones = Array(count) { i -> Phone(if (count == 3) i else Look.HOME) }
        for (i in 0 until count) {
            val one = Ui.col(this)
            one.gravity = Gravity.CENTER_HORIZONTAL
            one.addView(phones[i], Ui.lp(wide, high, 0f))
            if (count == 3) { val t = Ui.text(this, NAMES[i], 13.5f, Ui.Type.medium, 0xFFFFFFFF.toInt()); t.gravity = Gravity.CENTER; one.addView(t, Ui.top(t, 8)) }
            q = Ui.lp(-2, -2, 0f)
            if (i > 0) q.leftMargin = Ui.dp(10f)
            row.addView(one, q)
        }
        val hold = FrameLayout(this)
        hold.addView(row, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        q = Ui.lp(-1, 0, 1f); q.topMargin = Ui.dp(16f)
        c.addView(hold, q)

        val tabs = Ui.Seg(this, TABS, 0) { i -> tab = i; fill() }
        tabs.dark = true
        c.addView(tabs, Ui.top(tabs, 14))
        val f = FrameLayout(this)
        body = Ui.col(this)
        body.gravity = Gravity.CENTER_VERTICAL
        f.addView(body, FrameLayout.LayoutParams(-1, -1))
        body.setPadding(0, Ui.dp(6f), 0, 0)
        c.addView(f, Ui.lp(-1, Ui.dp(172f), 0f))

        if (count == 1) {
            val where = Ui.Seg(this, arrayOf("Home + lock screen", "Only home screen"), 0) { v -> onlyHome = v == 1 }
            where.dark = true
            c.addView(where, Ui.top(where, 12))
        }
        set = Ui.button(this, "Set wallpaper", true) { apply() }
        set.minimumHeight = Ui.dp(54f)
        // The button stays in reach on every screen; on a small one the options scroll above it.
        val a = FrameLayout.LayoutParams(-1, -1)
        val z = FrameLayout.LayoutParams(-1, Ui.dp(54f), Gravity.BOTTOM)
        a.bottomMargin = Ui.dp((12 + 54 + 28).toFloat()); z.setMargins(Ui.dp(16f), 0, Ui.dp(16f), Ui.dp(28f))
        root.addView(page, a)
        root.addView(set, z)
        root.setOnApplyWindowInsetsListener { _, i ->
            val low = Math.max(Ui.dp(28f), i.systemWindowInsetBottom + Ui.dp(10f))
            if (z.bottomMargin != low) { z.bottomMargin = low; a.bottomMargin = low + Ui.dp((12 + 54).toFloat()); root.post { root.requestLayout() } }
            i
        }
        setContentView(root)
        MainActivity.edge(this)
        maker = Build3D(this) { t -> h.post { if (!gone && making >= 0) phone(making).say(t) } }
        fill()
        push()
    }

    /** The whole screen, its bars included. */
    @Suppress("DEPRECATION")
    private fun root(m: DisplayMetrics): Int { val r = DisplayMetrics(); windowManager.defaultDisplay.getRealMetrics(r); return Math.max(r.heightPixels, m.heightPixels) }

    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putString(LOOK, k.json()); b.putInt(COUNT, count); b.putInt("slot", slot) }
    override fun onStart() { super.onStart(); for (p in phones) p.live.stage.visible(true) }
    override fun onStop() { super.onStop(); for (p in phones) p.live.stage.visible(false) }
    override fun onDestroy() {
        gone = true; maker.stop = true
        for (p in phones) p.live.stage.close()
        io.execute { Layers.close() }
        io.shutdown(); soft.shutdownNow()
        super.onDestroy()
    }
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    @SuppressLint("MissingSuperCall")
    override fun onBackPressed() { val u = use; if (u != null && u.close()) use = null else finish() }

    /** Any photo chosen so far, the lock screen's before the others. */
    private fun first(): String { for (i in intArrayOf(Look.LOCK, Look.AOD, Look.HOME)) if (k.pack[i].isNotEmpty()) return k.pack[i]; return "" }

    private fun push() {
        for (p in phones) p.show()
        set.alpha = if (first().isEmpty() || making >= 0) .4f else 1f
    }

    // ---------------------------------------------------------------- the phones

    /** One small phone, alive. A tap chooses its photo, a drag moves the clock. */
    @SuppressLint("ViewConstructor")
    private inner class Phone(val scene: Int) : FrameLayout(this@Maker) {
        val live: Live.Tex
        private val wait: ImageView
        private val ask: LinearLayout
        private val note: TextView
        private val change: TextView
        private val clock: TextView
        private val busy: View
        private var x0 = 0f
        private var y0 = 0f
        private var x = 0f
        private var y = 0f
        private var drag = false
        private val slop = ViewConfiguration.get(this@Maker).scaledTouchSlop

        init {
            setBackgroundColor(0xFF0B0A10.toInt())
            Ui.round(this, 26f)
            live = Live.Tex(this@Maker)
            live.stage.scene(scene, false)
            addView(live, FrameLayout.LayoutParams(-1, -1))
            wait = ImageView(this@Maker)
            wait.scaleType = ImageView.ScaleType.CENTER_CROP
            wait.visibility = View.GONE
            addView(wait, FrameLayout.LayoutParams(-1, -1))
            busy = Photo.Pulse(this@Maker)
            busy.isClickable = false
            busy.visibility = View.GONE
            addView(busy, FrameLayout.LayoutParams(-1, -1))
            // The phone draws this one itself; it only shows where it will be.
            clock = Ui.text(this@Maker, "", if (count == 3) 24f else 40f, Fonts.face(this@Maker, "inter", 300), 0xE6FFFFFF.toInt())
            clock.setShadowLayer(10f, 0f, 1f, 0x66000000)
            var p = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            p.topMargin = Ui.dp(if (count == 3) 26f else 44f)
            addView(clock, p)
            ask = Ui.col(this@Maker)
            ask.gravity = Gravity.CENTER
            val i = Dock.Icon(this@Maker, 3)
            i.col = 0xFFFFFFFF.toInt()
            ask.addView(i, Ui.lp(Ui.dp(34f), Ui.dp(34f), 0f))
            val t = Ui.text(this@Maker, if (count == 3) "Photo" else "Choose a photo", if (count == 3) 14f else 16f, Ui.Type.medium, 0xE6FFFFFF.toInt())
            t.gravity = Gravity.CENTER
            ask.addView(t, Ui.top(t, 10))
            addView(ask, FrameLayout.LayoutParams(-1, -1))
            note = Ui.text(this@Maker, "", if (count == 3) 11.5f else 14f, Ui.Type.medium, 0xFFFFFFFF.toInt())
            note.gravity = Gravity.CENTER
            note.setPadding(Ui.dp(8f), 0, Ui.dp(8f), Ui.dp(18f))
            note.setShadowLayer(8f, 0f, 1f, 0xCC000000.toInt())
            addView(note, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            change = Ui.text(this@Maker, "Change", 12.5f, Ui.Type.medium, 0xFFFFFFFF.toInt())
            change.setPadding(Ui.dp(12f), Ui.dp(7f), Ui.dp(12f), Ui.dp(7f))
            var g = GradientDrawable()
            g.cornerRadius = Ui.dp(16f).toFloat(); g.setColor(0x8C000000.toInt())
            change.background = g
            p = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            p.bottomMargin = Ui.dp(12f)
            addView(change, p)
            val line = View(this@Maker)
            g = GradientDrawable()
            g.cornerRadius = Ui.dp(26f).toFloat(); g.setStroke(Ui.dp(1.5f), 0x4DFFFFFF)
            line.background = g
            addView(line, FrameLayout.LayoutParams(-1, -1))
            contentDescription = if (count == 3) "Photo for " + NAMES[scene] else "Choose a photo"
            isClickable = true
            setOnClickListener { pick(scene) }
        }

        fun show() {
            val has = k.pack[scene].isNotEmpty()
            val mine = making == scene
            ask.visibility = if (has || mine) View.GONE else View.VISIBLE
            change.visibility = if (has && !mine) View.VISIBLE else View.GONE
            busy.visibility = if (mine) View.VISIBLE else View.GONE
            note.visibility = if (mine) View.VISIBLE else View.GONE
            val phones = scene == Look.LOCK && has && !mine
            clock.visibility = if (phones) View.VISIBLE else View.GONE
            if (phones) { val n = Calendar.getInstance(); clock.text = String.format(java.util.Locale.US, "%d:%02d", if (android.text.format.DateFormat.is24HourFormat(this@Maker)) n.get(Calendar.HOUR_OF_DAY) else (n.get(Calendar.HOUR) + 11) % 12 + 1, n.get(Calendar.MINUTE)) }
            if (has && !mine) {
                live.stage.look(k)
                live.stage.refresh()
                if (wait.visibility == View.VISIBLE) wait.animate().alpha(0f).setStartDelay(260).setDuration(320).withEndAction { wait.visibility = View.GONE; wait.setImageBitmap(null) }.start()
            }
        }

        fun say(s: String) { note.text = s }

        fun shot(b: Bitmap) { wait.animate().cancel(); wait.setImageBitmap(b); wait.alpha = 1f; wait.visibility = View.VISIBLE }

        fun clear() { wait.animate().cancel(); wait.visibility = View.GONE; wait.setImageBitmap(null) }

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean = true

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (k.pack[scene].isEmpty() || making >= 0) return super.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x = e.x; x0 = x; y = e.y; y0 = y; drag = false; parent.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_MOVE -> {
                    if (!drag && Math.hypot((e.x - x0).toDouble(), (e.y - y0).toDouble()) > slop) { drag = true; parent.requestDisallowInterceptTouchEvent(true); x = e.x; y = e.y }
                    if (drag) {
                        k.x = Math.max(.05f, Math.min(.95f, k.x + (e.x - x) / width))
                        k.y = Math.max(.06f, Math.min(.92f, k.y + (e.y - y) / height))
                        x = e.x; y = e.y; moved = true
                        push()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!drag) { Ui.tap(this); performClick() }
                    else { if (Math.abs(k.x - .5f) < .03f) { k.x = .5f; push() }; if (tab == 2) fill() }
                }
            }
            return true
        }
        override fun performClick(): Boolean = super.performClick()
    }

    // ---------------------------------------------------------------- photos

    private var slot = 0

    @Suppress("DEPRECATION")
    private fun pick(scene: Int) {
        if (making >= 0) return
        slot = scene
        val i = if (Build.VERSION.SDK_INT >= 33) Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*") else Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        try { startActivityForResult(i, 1 + scene) }
        catch (e: RuntimeException) {
            try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 1 + scene) }
            catch (x: RuntimeException) { toast("No photo app was found on this phone") }
        }
    }

    private fun toast(s: String) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show() }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(r: Int, res: Int, d: Intent?) {
        super.onActivityResult(r, res, d)
        if (r == Use.CODE) { Use.result(this); return }
        if (res != RESULT_OK || d == null) return
        if (r == MORE) { k = Look.from(d.getStringExtra(Studio.LOOK)!!); moved = true; styled = true; fill(); push(); return }
        val u = d.data
        if (r == FRAME) { val p = d.getStringArrayListExtra(Photo.PACKS); if (u != null) source[slot] = u; if (p != null && p.isNotEmpty()) arrived(slot, p[0]); return }
        if (r >= 1 && r <= 3 && u != null) build(r - 1, u)
    }

    private fun build(scene: Int, u: Uri) {
        if (making >= 0) return
        making = scene
        val p = phone(scene)
        phones(true)
        p.say("Opening")
        push()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        io.execute {
            val b: Bitmap? = Photo.load(this, u)
            if (b != null) { val quick = small(b); h.post { if (!gone) p.shot(quick) } }
            val m: Build3D.Made? = if (b == null || gone) null else maker.make(b, false) { s -> val q = small(s); h.post { if (!gone) p.shot(q) } }
            m?.shot?.recycle()
            h.post {
                if (gone) return@post
                making = -1
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                phones(false)
                if (m == null) { p.clear(); push(); toast(if (b == null) "This photo could not be opened. Try another one." else "This photo did not work. Try another one."); return@post }
                source[scene] = u
                arrived(scene, m.id!!)
            }
        }
    }

    private fun phones(busy: Boolean) { for (p in phones) p.isEnabled = !busy }
    private fun phone(scene: Int): Phone = phones[if (count == 3) scene else 0]

    /** A photo is ready. The clock is arranged so that it suits every photo chosen so far. */
    private fun arrived(scene: Int, id: String) {
        if (count == 3) k.pack[scene] = id else k.pack = arrayOf(id, id, id)
        val style = !styled
        val fit = !moved
        val base = k.copy()
        val was = base.json()
        soft.execute {
            var l = base
            val t: Bitmap? = Catalog.thumb(applicationContext, any(base))
            if (style) {
                val pal = Poster.colours(t)
                var good: Look? = null
                for (i in intArrayOf(0, 2, 5, 1)) {
                    val x = base.copy()
                    val got = Poster.apply(applicationContext, x, i, pal)
                    x.back = 0; x.tilt = base.tilt
                    if (good == null || got > .05f) good = x
                    if (got > .05f) break
                }
                l = good!!
            } else if (fit) { l.depth = 0; Poster.fit(applicationContext, l) }
            val n = l
            h.post {
                if (gone) return@post
                // A font, a colour or a place chosen while this ran is the user's own: it stays.
                val z = k.copy()
                val y = Look.from(was)
                z.pack = y.pack; z.fx = y.fx; z.live = y.live
                if (z.json() != y.json()) { Glass.look(this, t, true); push(); return@post }
                // Photos and choices that arrived in the meantime stay.
                n.pack = k.pack.clone(); n.fx = k.fx; n.live = k.live
                k = n
                fontX = -1
                Glass.look(this, t, true)
                fill(); push()
            }
        }
    }

    // ---------------------------------------------------------------- the clock

    private fun fill() {
        body.removeAllViews()
        when (tab) { 0 -> fonts(); 1 -> size(); 2 -> place(); 3 -> colour(); else -> effect() }
    }

    private fun strip(title: String?, top: Int): LinearLayout {
        if (title != null) { val t = Ui.text(this, title, 13.5f, Ui.Type.medium, Ui.Skin.ink(.78f)); t.setPadding(Ui.dp(4f), 0, 0, 0); body.addView(t, Ui.top(t, top)) }
        val s = HorizontalScrollView(this)
        s.isHorizontalScrollBarEnabled = false
        s.isHorizontalFadingEdgeEnabled = true; s.setFadingEdgeLength(Ui.dp(26f))
        val r = Ui.row(this)
        s.addView(r)
        body.addView(s, Ui.top(s, if (title == null) top else 4))
        return r
    }

    /** What drifts behind the subject, or nothing at all. */
    private fun effect() {
        val t = MainActivity.toggle(this, "Live effect", "Moves behind the subject", k.live) { v -> k.live = v; if (v && k.fx == 0) k.fx = 1; push(); h.postDelayed({ if (tab == 4) fill() }, 420) }
        body.addView(t, Ui.top(t, 0))
        if (Motion.possible(this)) {
            val d = MainActivity.toggle(this, "Spatial", "Moves in 3D as you tilt the phone", P.spatial()) { v -> P.set(P.SPATIAL, v); push(); BloomWallpaper.changed() }
            body.addView(d, Ui.top(d, 2))
        }
        if (!k.live) return
        val r = strip(null, 6)
        for (i in 1 until Look.FX.size) { val p = Ui.lp(-2, -2, 0f); p.rightMargin = Ui.dp(8f); r.addView(Ui.chip(this, Look.FX[i], i == k.fx) { k.fx = i; push(); fill() }, p) }
    }

    private var fontX = -1

    private fun fonts() {
        val r = strip(null, 0)
        val s = r.parent as HorizontalScrollView
        val t = ClockArt.time(this, k, null)
        for (f in Fonts.ALL) {
            val on = f.id == k.font
            val c = Ui.col(this)
            c.gravity = Gravity.CENTER
            val a = Ui.text(this, t[0] + ":" + t[1], 26f, Fonts.face(this, f.id, 600), if (on) Ui.Skin.s.onAccent else 0xFFFFFFFF.toInt())
            val n = Ui.text(this, f.name, 12f, Ui.Type.medium, if (on) Ui.Skin.s.onAccent else Ui.Skin.ink(.78f))
            a.gravity = Gravity.CENTER; a.maxLines = 1; n.gravity = Gravity.CENTER; n.maxLines = 1
            val w = a.paint.measureText(a.text.toString())
            if (w > Ui.dp(88f)) a.textSize = 26f * Ui.dp(88f) / w
            c.addView(a, Ui.lp(-1, Ui.dp(50f), 0f)); c.addView(n)
            val d = GradientDrawable()
            d.cornerRadius = Ui.dp(22f).toFloat(); d.setColor(0x26FFFFFF)
            c.background = if (on) Ui.Lit(Ui.dp(22f).toFloat()) else d
            c.contentDescription = f.name; c.isSelected = on
            c.setOnClickListener { v -> Ui.tap(v); k.font = f.id; styled = true; fontX = s.scrollX; push(); fill() }
            Ui.squish(c)
            val p = Ui.lp(Ui.dp(100f), Ui.dp(96f), 0f)
            p.rightMargin = Ui.dp(8f)
            r.addView(c, p)
        }
        glass()
        s.post {
            // A font chosen for the user is brought into view.
            if (fontX < 0) for (i in Fonts.ALL.indices) if (Fonts.ALL[i].id == k.font) { s.scrollTo(Math.max(0, i * Ui.dp(108f) - Ui.dp(108f)), 0); return@post }
            s.scrollTo(fontX, 0)
        }
    }

    /** Any font can be liquid glass; the slider runs from perfectly clear to frosted. */
    private fun glass() {
        val r = Ui.row(this)
        val on = k.material == 1
        r.addView(Ui.chip(this, "Liquid Glass", on) { k.material = if (on) 0 else 1; styled = true; push(); keepScroll() })
        if (on) {
            val a = Ui.text(this, "Clear", 13f, Ui.Type.medium, Ui.Skin.ink(.86f))
            val b = Ui.text(this, "Frosted", 13f, Ui.Type.medium, Ui.Skin.ink(.86f))
            val p = Ui.lp(-2, -2, 0f); p.leftMargin = Ui.dp(12f)
            r.addView(a, p)
            val m = Ui.lp(0, -2, 1f); m.rightMargin = Ui.dp(10f); m.leftMargin = m.rightMargin
            r.addView(Ui.Slide(this, "Clear to frosted", 0, 100, Math.round(k.glass * 100)) { v -> k.glass = v / 100f; styled = true; push() }, m)
            r.addView(b)
        }
        body.addView(r, Ui.top(r, 10))
    }

    private fun size() {
        val r = Ui.row(this)
        r.addView(Ui.text(this, "A", 15f, Ui.Type.bold, Ui.Skin.ink(.86f)))
        val p = Ui.lp(0, -2, 1f)
        p.rightMargin = Ui.dp(12f); p.leftMargin = p.rightMargin
        r.addView(Ui.Slide(this, "Clock size", 25, 160, Math.round(k.size * 100)) { v -> k.size = v / 100f; moved = true; styled = true; push() }, p)
        r.addView(Ui.text(this, "A", 28f, Ui.Type.bold, Ui.Skin.ink(.86f)))
        body.addView(r, Ui.top(r, 0))
    }

    private fun place() {
        val y = if (k.y < .34f) 0 else if (k.y < .62f) 1 else 2
        val x = if (k.x < .4f) 0 else if (k.x < .6f) 1 else 2
        val a = Ui.Seg(this, arrayOf("Top", "Middle", "Bottom"), y) { v -> k.y = floatArrayOf(.2f, .47f, .78f)[v]; placed() }
        val b = Ui.Seg(this, arrayOf("Left", "Centre", "Right"), x) { v -> k.x = floatArrayOf(.26f, .5f, .74f)[v]; placed() }
        body.addView(a, Ui.top(a, 0))
        body.addView(b, Ui.top(b, 6))
        val r = Ui.row(this)
        r.gravity = Gravity.CENTER
        r.addView(Ui.chip(this, "Best place", false) { if (first().isNotEmpty()) { moved = false; styled = true; arrived(if (count == 3) scene() else Look.LOCK, first()) } })
        if (source[slot] != null) {
            val p = Ui.lp(-2, -2, 0f); p.leftMargin = Ui.dp(8f)
            r.addView(Ui.chip(this, "Move the photo", false) { frame() }, p)
        }
        body.addView(r, Ui.top(r, 8))
    }

    private fun scene(): Int { for (i in intArrayOf(Look.LOCK, Look.AOD, Look.HOME)) if (k.pack[i].isNotEmpty()) return i; return Look.LOCK }

    private fun placed() { moved = true; push() }

    @Suppress("DEPRECATION")
    private fun frame() { startActivityForResult(Intent(this, Photo::class.java).putExtra(Photo.COUNT, 1).setData(source[slot]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), FRAME) }

    private fun colour() {
        val r = strip("Clock", 0)
        val b = strip("Behind", 6)
        for (c in Studio.PAIRS) r.addView(Ui.Swatch(this, c[0], c[1], c[0] == k.c1 && c[1] == k.c2, "Clock colour") { ink(c[0], c[1]) })
        b.addView(Ui.Swatch(this, 0xFFB7E0FF.toInt(), 0xFF4C7A3F.toInt(), k.back == 0, "The photo as it is") { back(0, k.b1, k.b2) })
        b.addView(Ui.Swatch(this, 0xFFD0D0D0.toInt(), 0xFF303030.toInt(), k.back == 1, "Photo in black and white") { back(1, k.b1, k.b2) })
        for (c in Studio.BACKS) b.addView(Ui.Swatch(this, c[0], c[1], k.back == 5 && c[0] == k.b1 && c[1] == k.b2, "Colour behind the subject") { back(5, c[0], c[1]) })
        val id = first()
        if (id.isNotEmpty()) soft.execute {
            val c = Poster.colours(Catalog.thumb(applicationContext, id))
            h.post {
                if (r.parent == null || !r.isAttachedToWindow) return@post
                for (i in c.indices) { val x = c[i]; val y = c[(i + 1) % c.size]; r.addView(Ui.Swatch(this, x, y, x == k.c1 && y == k.c2, "From the photo") { ink(x, y) }, i) }
            }
        }
    }

    private fun ink(a: Int, b: Int) { k.c1 = a; k.c2 = b; styled = true; push(); keepScroll() }
    private fun back(kind: Int, a: Int, b: Int) { k.back = kind; k.b1 = a; k.b2 = b; styled = true; push(); keepScroll() }

    /** Marks the new choice without losing the place in the row. */
    private fun keepScroll() {
        val x = intArrayOf(0, 0)
        var n = 0
        for (i in 0 until body.childCount) if (body.getChildAt(i) is HorizontalScrollView) x[n++] = body.getChildAt(i).scrollX
        fill()
        n = 0
        for (i in 0 until body.childCount) if (body.getChildAt(i) is HorizontalScrollView) { val s = body.getChildAt(i); val to = x[n++]; s.post { s.scrollTo(to, 0) } }
    }

    // ---------------------------------------------------------------- done

    @Suppress("DEPRECATION")
    private fun more() {
        if (making >= 0) { toast("One moment, your photo is almost ready"); return }
        if (first().isEmpty()) { toast("Choose a photo first"); return }
        startActivityForResult(Intent(this, Studio::class.java).putExtra(Studio.LOOK, filled().json()), MORE)
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    /** A scene left empty takes one of the other photos. */
    private fun filled(): Look { val l = k.copy(); val f = first(); for (i in 0 until 3) if (l.pack[i].isEmpty()) l.pack[i] = f; return l }

    private fun apply() {
        if (making >= 0) return
        if (first().isEmpty()) { toast("Choose a photo first"); return }
        val l = filled()
        // One design keeps one name, so trying again never saves it twice.
        val id: String? = l.id
        val name: String? = l.name
        if (id == null || !id.startsWith("m_")) { l.id = "m_" + System.currentTimeMillis().toString(36); if (name.isNullOrEmpty()) l.name = "My Bloom" }
        k.id = l.id
        k.name = l.name
        val u = Use(this, root, l)
        use = u
        if (count == 3) u.everywhere() else u.wallpaper(onlyHome)
    }

    companion object {
        const val LOOK = "look"
        const val COUNT = "count"
        private val NAMES = arrayOf("Always-on", "Lock screen", "Home screen")
        private val TABS = arrayOf("Font", "Size", "Place", "Colour", "Live")
        private const val MORE = 40
        private const val FRAME = 60

        private fun small(b: Bitmap): Bitmap { val w = 360; return Bitmap.createScaledBitmap(b, w, Math.max(1, Math.round(w * b.height / b.width.toFloat())), true) }

        private fun any(l: Look): String { for (i in intArrayOf(Look.LOCK, Look.AOD, Look.HOME)) if (l.pack[i].isNotEmpty()) return l.pack[i]; return "" }
    }
}
