package app.bloom.walls

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import java.util.Random
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Every option there is, on the design at full size. Opened from the editor, and hands the design back to it. */
class Studio : Activity() {
    private lateinit var k: Look
    private lateinit var live: Live.Surf
    private lateinit var root: FrameLayout
    private lateinit var sheet: LinearLayout
    private lateinit var body: LinearLayout

    /** Which part of More is open, or none. */
    private var sub = -1
    private lateinit var scenes: Ui.Seg
    private var tab = 0
    private var scene = Look.HOME
    private var slot = 0
    private var height = 0
    private val h = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val s = if (b != null) b.getString(LOOK) else intent.getStringExtra(LOOK)
        k = if (s == null) P.look() else Look.from(s)
        root = FrameLayout(this)
        root.setBackgroundColor(0xFF000000.toInt())
        live = Live.Surf(this)
        if (b != null) slotPhoto = b.getInt("slot")
        root.addView(live, FrameLayout.LayoutParams(-1, -1))
        live.stage.scene(scene, false)
        live.stage.look(k)
        live.setOnTouchListener(Hands())

        val q = FrameLayout.LayoutParams(-2, -2)
        q.setMargins(Ui.dp(14), Ui.dp(44), 0, 0)
        root.addView(Ui.Round(this, 4, "Back") { done() }, q)

        sheet = Ui.col(this)
        root.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        MainActivity.edge(this)
        Thread { val x = Catalog.thumb(applicationContext, k.pack[Look.LOCK]); h.post { if (!isDestroyed) { val was = Ui.Skin.s.accent; Glass.look(this, x, false); if (was != Ui.Skin.s.accent) panel() } } }.start()
        panel()
    }

    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putString(LOOK, k.json()); b.putInt("slot", slotPhoto) }
    override fun onStart() { super.onStart(); live.stage.visible(true) }
    override fun onStop() { super.onStop(); live.stage.visible(false) }
    override fun onDestroy() { io.shutdownNow(); act.shutdown(); live.close(); super.onDestroy() }
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    @SuppressLint("MissingSuperCall")
    override fun onBackPressed() { if (tab == 3 && sub >= 0) { sub = -1; fill() } else done() }

    /** Leaving keeps what was changed. */
    @Suppress("DEPRECATION")
    private fun done() { if (posing > 0) { leave = true; return }; setResult(RESULT_OK, Intent().putExtra(LOOK, k.json())); finish(); overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out) }

    private fun push() { live.stage.look(k) }

    // ---------------------------------------------------------------- panel

    private fun panel() {
        sheet.removeAllViews()
        val at = sheet.layoutParams as FrameLayout.LayoutParams
        at.setMargins(Ui.dp(10), 0, Ui.dp(10), Ui.dp(24))
        sheet.background = null
        sheet.setPadding(0, 0, 0, 0)
        val g = Ui.Pane(this)
        g.rad = 34f; g.tint = .05f
        g.setPadding(0, Ui.dp(12), 0, Ui.dp(8))
        val head = Ui.row(this)
        head.setPadding(Ui.dp(12), 0, Ui.dp(12), Ui.dp(6))
        head.addView(Ui.Seg(this, TABS, tab) { i -> tab = i; sub = -1; fill() }, Ui.lp(0, -2, 1f))
        g.addView(head)
        val page = Ui.Page(this)
        body = Ui.col(this)
        body.setPadding(Ui.dp(18), Ui.dp(6), Ui.dp(18), Ui.dp(16))
        page.addView(body)
        height = (resources.displayMetrics.heightPixels * .27f).toInt()
        g.addView(page, Ui.lp(-1, height, 0f))
        val r = Ui.row(this)
        r.setPadding(Ui.dp(4), 0, Ui.dp(4), Ui.dp(12))
        r.addView(Ui.Round(this, 3, "Surprise me") { dice() })
        val m = Ui.lp(0, -2, 1f); m.leftMargin = Ui.dp(10)
        r.addView(seg(), m)
        r.addView(go(), gap())
        sheet.addView(r)
        sheet.addView(g)
        fill()
    }

    private fun seg(): View {
        scenes = Ui.Seg(this, arrayOf("Dark", "Lock", "Home"), scene) { v -> scene = v; live.stage.scene(v, true) }
        scenes.dark = true
        return scenes
    }

    private fun go(): View { val p = Ui.button(this, "Done", true) { done() }; p.rad = 27f; p.minimumHeight = Ui.dp(54); p.minimumWidth = Ui.dp(98); return p }

    private fun fill() {
        body.removeAllViews()
        if (tab == 0) poster() else if (tab == 1) fonts() else if (tab == 2) colour()
        else if (sub < 0) more()
        else {
            val r = Ui.row(this)
            r.addView(Ui.chip(this, "\u2039  " + MORE[sub], false) { sub = -1; fill() })
            body.addView(r, Ui.top(r, 4))
            when (sub) { 0 -> clock(); 1 -> style(); 2 -> depth(); 3 -> scenes(); 4 -> lines(); else -> effect() }
        }
    }

    private fun more() {
        val g = GridLayout(this)
        g.columnCount = 3
        val w = (resources.displayMetrics.widthPixels - Ui.dp(56)) / 3
        for (i in MORE.indices) {
            val c = Ui.Pane(this)
            c.clear = true; c.rad = 22f
            c.setGravity(Gravity.CENTER)
            val n = Ui.text(this, MORE[i], 15.5f, Ui.Type.medium, 0xFFFFFFFF.toInt())
            n.gravity = Gravity.CENTER
            c.addView(n)
            c.contentDescription = MORE[i]
            c.setOnClickListener { v -> Ui.tap(v); sub = i; fill() }
            Ui.squish(c)
            val p = GridLayout.LayoutParams()
            p.width = w - Ui.dp(8); p.height = Ui.dp(72); p.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4))
            g.addView(c, p)
        }
        body.addView(g, Ui.top(g, 6))
        val t = Ui.text(this, "Drag the clock, pinch to resize", 13f, Ui.Type.medium, Ui.Skin.ink(.66f))
        t.gravity = Gravity.CENTER
        body.addView(t, Ui.top(t, 12))
    }

    private fun label(s: String) { val t = Ui.text(this, s, 14f, Ui.Type.medium, Ui.Skin.ink(.72f)); body.addView(t, Ui.top(t, if (body.childCount == 0) 2 else 18)) }
    private fun seg(s: String, o: Array<String>, sel: Int, cb: Ui.OnInt) { label(s); val v = Ui.Seg(this, o, sel) { x -> cb.set(x); push() }; body.addView(v, Ui.top(v, 8)) }
    private fun slide(s: String, lo: Int, hi: Int, `val`: Int, cb: Ui.OnInt) { label(s); val v = Ui.Slide(this, s, lo, hi, `val`) { x -> cb.set(x); push() }; body.addView(v, Ui.top(v, 2)) }

    private fun chips(s: String?, o: Array<String>, sel: Int, cb: Ui.OnInt) {
        if (s != null) label(s)
        val f = Flow(this)
        for (i in o.indices) f.addView(Ui.chip(this, o[i], i == sel) { cb.set(i); push(); fill() })
        body.addView(f, Ui.top(f, 8))
    }

    private fun toggle(s: String, why: String?, on: Boolean, cb: Ui.OnBool) { val v = MainActivity.toggle(this, s, why, on) { x -> cb.set(x); push() }; body.addView(v, Ui.top(v, 14)) }

    /** One tap turns the photo into a finished poster. */
    private fun poster() {
        val g = GridLayout(this)
        g.columnCount = 4
        val w = (resources.displayMetrics.widthPixels - Ui.dp(56)) / 4
        val H = (w - Ui.dp(8)) * 2
        val v = Array(Poster.NAMES.size) { ImageView(this) }
        for (i in v.indices) {
            val c = Ui.col(this)
            v[i].scaleType = ImageView.ScaleType.CENTER_CROP
            v[i].setBackgroundColor(0x14FFFFFF)
            Ui.round(v[i], 14f)
            c.addView(v[i], Ui.lp(-1, H, 0f))
            val t = Ui.text(this, Poster.NAMES[i], 12f, Ui.Type.medium, Ui.Skin.ink(.85f))
            t.gravity = Gravity.CENTER
            c.addView(t, Ui.top(t, 5))
            c.setOnClickListener { y -> Ui.tap(y); wear(i, null) }
            Ui.squish(c)
            val p = GridLayout.LayoutParams()
            p.width = w - Ui.dp(8); p.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(8))
            g.addView(c, p)
        }
        body.addView(g, Ui.top(g, 8))
        val key = k.pack[Look.LOCK]
        if (key != shotsOf) { shots = arrayOfNulls(v.size); shotsOf = key }
        val mine = shots
        val base = k.copy()
        io.execute { for (i in v.indices) {
            if (isDestroyed) break
            if (mine[i] == null) { val l = base.copy(); pose(l, i); mine[i] = Painter.still(this, l, Look.HOME, 216, 432, 0f, 0f, true) }
            h.post { v[i].setImageBitmap(mine[i]) } } }
    }

    private val io: ExecutorService = Executors.newSingleThreadExecutor()
    private var shots = arrayOfNulls<Bitmap>(0)
    private var shotsOf = ""
    private fun pose(l: Look, i: Int) { Poster.apply(this, l, i, Poster.colours(Catalog.thumb(this, l.pack[Look.LOCK]))) }

    private fun clock() {
        seg("Layout", arrayOf("One line", "Stacked", "No colon", "Staggered"), k.layout) { v -> k.layout = v }
        slide("Size", 25, 180, Math.round(k.size * 100)) { v -> k.size = v / 100f }
        slide("Height", 60, 400, Math.round(k.stretch * 100)) { v -> k.stretch = v / 100f }
        slide("Rotate", -90, 90, Math.round(k.rot)) { v -> k.rot = if (Math.abs(v) < 3) 0f else v.toFloat() }
        slide("Spacing", -12, 25, Math.round(k.spacing * 100)) { v -> k.spacing = v / 100f }
        seg("Hours", arrayOf("As phone", "12", "24"), k.hours) { v -> k.hours = v }
        seg("Digits", arrayOf("0123", "०१२३", "٠١٢٣"), k.digits) { v -> k.digits = v }
    }

    private fun fonts() {
        toggle("Liquid Glass", "Clear glass that bends the picture behind it", k.material == 1) { v -> k.material = if (v) 1 else 0; h.postDelayed({ if (tab == 1) fill() }, 420) }
        if (k.material == 1) slide("Clear to frosted", 0, 100, Math.round(k.glass * 100)) { v -> k.glass = v / 100f }
        slide("Weight", if (Fonts.get(k.font).variable()) Fonts.get(k.font).lo else 400, if (Fonts.get(k.font).variable()) Fonts.get(k.font).hi else 900, k.weight) { v -> k.weight = v }
        val g = GridLayout(this)
        g.columnCount = 4
        val w = (resources.displayMetrics.widthPixels - Ui.dp(56)) / 4
        val t = ClockArt.time(this, k, null)
        for (f in Fonts.ALL) {
            val on = f.id == k.font
            val c = Ui.col(this)
            c.setGravity(Gravity.CENTER)
            val a = Ui.text(this, t[1], 27f, Fonts.face(this, f.id, 600), if (on) Ui.Skin.s.onAccent else 0xFFFFFFFF.toInt())
            a.gravity = Gravity.CENTER; a.maxLines = 1
            val n = Ui.text(this, f.name, 11.5f, Ui.Type.medium, if (on) Ui.Skin.s.onAccent else Ui.Skin.ink(.72f))
            n.gravity = Gravity.CENTER; n.maxLines = 1
            c.addView(a, Ui.lp(-1, Ui.dp(42), 0f)); c.addView(n)
            val d = GradientDrawable()
            d.setCornerRadius(Ui.dp(18).toFloat()); d.setColor(0x14FFFFFF)
            c.background = if (on) Ui.Lit(Ui.dp(18).toFloat()) else d
            c.contentDescription = f.name
            c.setOnClickListener { v -> Ui.tap(v); k.font = f.id; push(); fill() }
            Ui.squish(c)
            val p = GridLayout.LayoutParams()
            p.width = w - Ui.dp(8); p.height = Ui.dp(76); p.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4))
            g.addView(c, p)
        }
        body.addView(g, Ui.top(g, 8))
    }

    private fun style() {
        var now = 0
        for (i in MADE.indices) if (MADE[i] == k.material) now = i
        chips("Digits made of", MATERIAL, now) { v -> k.material = MADE[v] }
        if (k.material == 1) slide("Clear to frosted", 0, 100, Math.round(k.glass * 100)) { v -> k.glass = v / 100f }
        slide("Opacity", 15, 100, Math.round(k.alpha * 100)) { v -> k.alpha = v / 100f }
        slide("Fade at the bottom", 0, 100, Math.round(k.fade * 100)) { v -> k.fade = v / 100f }
        toggle("Shadow", null, k.shadow) { v -> k.shadow = v }
    }

    private var custom = false

    /** Ready pairs first; the wheel only for those who ask for it. */
    private fun colour() {
        val f = Flow(this)
        for (c in PAIRS) f.addView(Ui.Swatch(this, c[0], c[1], c[0] == k.c1 && c[1] == k.c2, "Colour pair") { k.c1 = c[0]; k.c2 = c[1]; push(); fill() })
        body.addView(f, Ui.top(f, 8))
        Thread { val c = Poster.colours(Catalog.thumb(this, k.pack[Look.LOCK])); h.post { for (i in c.indices) { val x = c[i]; val y = c[(i + 1) % c.size]; f.addView(Ui.Swatch(this, x, y, x == k.c1 && y == k.c2, "From the photo") { k.c1 = x; k.c2 = y; push(); fill() }, i) } } }.start()
        toggle("Hours and minutes in two colours", null, k.split) { v -> k.split = v }
        if (!custom) {
            val r = Ui.row(this)
            r.addView(Ui.chip(this, "Pick my own", false) { custom = true; fill() })
            body.addView(r, Ui.top(r, 14))
            return
        }
        seg("My colours", arrayOf("First", "Second"), slot) { v -> slot = v; h.post { fill() } }
        val now = if (slot == 0) k.c1 else k.c2
        val hsv = FloatArray(3)
        Color.colorToHSV(now, hsv)
        var hue = now
        var light = hsv[2]
        val put = Runnable { val x = FloatArray(3); Color.colorToHSV(hue, x); x[2] = light; val c = Color.HSVToColor(x); if (slot == 0) { val flat = k.c1 == k.c2; k.c1 = c; if (flat) k.c2 = c } else k.c2 = c; push() }
        val r = Ui.row(this)
        val t = Ui.col(this)
        r.addView(Wheel(this, now) { c -> hue = c; put.run() })
        t.addView(Ui.text(this, "Brightness", 14f, Ui.Type.medium, Ui.Skin.ink(.74f)))
        t.addView(Ui.Slide(this, "Brightness", 0, 100, Math.round(light * 100)) { v -> light = v / 100f; put.run() })
        val p = Ui.lp(0, -2, 1f)
        p.leftMargin = Ui.dp(16)
        r.addView(t, p)
        body.addView(r, Ui.top(r, 12))
    }

    private fun depth() {
        chips("Clock", arrayOf("Behind the subject", "In front", "Minutes in front", "Hours in front"), k.depth) { v -> k.depth = v }
        chips("Background", arrayOf("Photo", "Black and white", "Two halves", "Stripes", "Plain", "Halo"), k.back) { v -> k.back = v }
        if (k.back > 1) {
            val f = Flow(this)
            val dark = 0xFF0D1213.toInt()
            for (c in BACKS) f.addView(Ui.Swatch(this, c[0], c[1], c[0] == k.b1 && c[1] == k.b2, "Background colours") { k.b1 = c[0]; k.b2 = c[1]; push(); fill() })
            for (c in Poster.colours(Catalog.thumb(this, k.pack[Look.LOCK]))) { val d = Poster.deep(c, .9f); f.addView(Ui.Swatch(this, d, dark, d == k.b1 && k.b2 == dark, "From the photo") { k.b1 = d; k.b2 = dark; push(); fill() }) }
            body.addView(f, Ui.top(f, 10))
        }
        slide("Background blur", 0, 100, Math.round(k.blur * 100)) { v -> k.blur = v / 100f }
        chips("Filter", arrayOf("Original", "Mono", "Warm", "Cool", "Noir", "Bloom", "Vivid"), k.tone) { v -> k.tone = v }
    }

    /** What drifts behind the subject, or nothing at all. */
    private fun effect() {
        if (Motion.possible(this)) toggle("Spatial", "Moves in 3D as you tilt the phone, on every wallpaper.", P.spatial()) { v -> P.set(P.SPATIAL, v); BloomWallpaper.changed() }
        toggle("Live effect", "Moves behind the subject. Off keeps the picture still.", k.live) { v -> k.live = v; if (v && k.fx == 0) k.fx = 1; h.postDelayed({ if (sub == 5) fill() }, 420) }
        if (k.live) chips("Which one", Look.FX.copyOfRange(1, Look.FX.size), k.fx - 1) { v -> k.fx = v + 1 }
    }

    private fun scenes() {
        label("A photo for each scene")
        val r = Ui.row(this)
        val n = arrayOf("Always-on", "Lock", "Home")
        for (i in 0 until 3) {
            val c = Ui.col(this)
            val v = ImageView(this)
            v.scaleType = ImageView.ScaleType.CENTER_CROP
            v.setImageBitmap(Catalog.thumb(this, k.pack[i]))
            v.contentDescription = "Change the photo for " + n[i]
            Ui.round(v, 16f)
            c.addView(v, Ui.lp(-1, Ui.dp(150), 0f))
            val t = Ui.text(this, n[i], 13f, Ui.Type.medium, Ui.Skin.ink(.85f))
            t.gravity = Gravity.CENTER
            c.addView(t, Ui.top(t, 6))
            c.setOnClickListener { w -> Ui.tap(w); choose(i) }
            Ui.squish(c)
            val p = Ui.lp(0, -2, 1f)
            if (i > 0) p.leftMargin = Ui.dp(10)
            r.addView(c, p)
        }
        body.addView(r, Ui.top(r, 8))
        if (k.set()) { val b = Ui.button(this, "Use the lock photo for all", false) { k.pack = arrayOf(k.pack[1], k.pack[1], k.pack[1]); push(); fill() }; body.addView(b, Ui.top(b, 14)) }
        seg("Always-on shows", arrayOf("Subject and clock", "Only the clock"), k.aod) { v -> k.aod = v; show(Look.AOD) }
        seg("Clock on the home screen", arrayOf("Large", "Small", "Hidden"), k.home) { v -> k.home = v; show(Look.HOME) }
    }

    private fun show(s: Int) { if (scene != s) { scene = s; scenes.pick(s); live.stage.scene(s, true) } }

    private var slotPhoto = 0

    /** A strip of every photo there is, and the way to add one's own. */
    private fun choose(s: Int) {
        slotPhoto = s
        show(s)
        body.removeAllViews()
        val r = Ui.row(this)
        r.addView(Ui.chip(this, "Back", false) { fill() })
        val p = Ui.lp(-2, -2, 0f)
        p.leftMargin = Ui.dp(8)
        r.addView(Ui.chip(this, "From my gallery", true) { photo(1, 1) }, p)
        body.addView(r)
        val all = LinkedHashSet<String>()
        for (l in Catalog.mine()) all.addAll(l.pack)
        for (i in Catalog.all()) all.addAll(i.look.pack)
        val g = GridLayout(this)
        g.columnCount = 4
        val w = (resources.displayMetrics.widthPixels - Ui.dp(56)) / 4
        val v = ArrayList<ImageView>()
        val ids = ArrayList(all)
        for (id in ids) {
            val i = ImageView(this)
            i.scaleType = ImageView.ScaleType.CENTER_CROP
            i.setBackgroundColor(0x14FFFFFF)
            Ui.round(i, 14f)
            i.setOnClickListener { x -> Ui.tap(x); k.pack[s] = id; push(); fill() }
            val q = GridLayout.LayoutParams()
            q.width = w - Ui.dp(8); q.height = (w - Ui.dp(8)) * 2; q.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4))
            g.addView(i, q)
            v.add(i)
        }
        body.addView(g, Ui.top(g, 10))
        Thread { for (i in ids.indices) { if (isDestroyed) break; val b = Catalog.thumb(this, ids[i]); val x = v[i]; h.post { x.setImageBitmap(b) } } }.start()
    }

    @Suppress("DEPRECATION")
    private fun photo(n: Int, code: Int) { startActivityForResult(Intent(this, Photo::class.java).putExtra(Photo.COUNT, n), code) }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(r: Int, res: Int, d: Intent?) {
        super.onActivityResult(r, res, d)
        if (r == 1 && res == RESULT_OK && d != null) { k.pack[slotPhoto] = d.getStringArrayListExtra(Photo.PACKS)!![0]; push(); fill() }
    }

    private fun lines() {
        chips("Above the time", ClockArt.INFO, k.above) { v -> k.above = v }
        chips("Below the time", ClockArt.INFO, k.below) { v -> k.below = v }
        seg("Where they stand", arrayOf("Around", "Corners", "Right side", "Both above"), k.place) { v -> k.place = v }
        seg("Their look", arrayOf("Clean", "Thin outline", "Clock font"), k.line) { v -> k.line = v }
        if (k.above == ClockArt.INFO_TEXT || k.below == ClockArt.INFO_TEXT) {
            label("Your text")
            val e = field(k.text, "Write something short")
            e.addTextChangedListener(After { t -> k.text = t; push() })
            body.addView(e, Ui.top(e, 8))
        }
        if (k.above == ClockArt.INFO_CITY || k.below == ClockArt.INFO_CITY) {
            val z = arrayOf("Asia/Kolkata", "Asia/Dubai", "Europe/London", "America/New_York", "America/Los_Angeles", "America/Toronto", "Asia/Tokyo", "Asia/Singapore", "Australia/Sydney", "Europe/Paris", "Europe/Moscow", "Asia/Hong_Kong", "Africa/Johannesburg", "America/Sao_Paulo")
            val n = Array(z.size) { i -> z[i].substring(z[i].lastIndexOf('/') + 1).replace('_', ' ') }
            if (k.city.isEmpty()) { k.city = z[2]; push() }
            chips("City", n, z.indexOf(k.city)) { v -> k.city = z[v] }
        }
    }

    private fun field(s: String, hint: String): EditText {
        val e = EditText(this)
        e.setText(s); e.hint = hint; e.textSize = 16f; e.typeface = Ui.Type.medium; e.setTextColor(0xFFFFFFFF.toInt()); e.setHintTextColor(Ui.Skin.ink(.6f))
        e.setSingleLine(true); e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val g = GradientDrawable()
        g.setCornerRadius(Ui.dp(14).toFloat()); g.setColor(0x1AFFFFFF)
        e.background = g
        e.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12))
        return e
    }

    fun interface Text { fun `is`(s: String) }
    class After(private val t: Text) : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
        override fun afterTextChanged(e: Editable) { t.`is`(e.toString()) }
    }

    /** Lays chips out like words. */
    class Flow(c: Context) : ViewGroup(c) {
        private fun run(w: Int, put: Boolean): Int {
            var x = 0
            var y = 0
            var row = 0
            val g = Ui.dp(8)
            for (i in 0 until childCount) {
                val v = getChildAt(i)
                if (!put) v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                if (x + v.measuredWidth > w && x > 0) { x = 0; y += row + g; row = 0 }
                if (put) v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
                x += v.measuredWidth + g; row = Math.max(row, v.measuredHeight)
            }
            return y + row
        }
        override fun onMeasure(w: Int, h: Int) { val W = MeasureSpec.getSize(w); setMeasuredDimension(W, run(W, false)) }
        override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) { run(r - l, true) }
    }

    // ---------------------------------------------------------------- hands

    /** One finger moves the clock when it starts on it and tilts the scene elsewhere; two resize it. */
    private inner class Hands : View.OnTouchListener {
        private var x = 0f
        private var y = 0f
        private var on = false
        private var two = false
        private val z = ScaleGestureDetector(this@Studio, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean { k.size = Math.max(.25f, Math.min(1.8f, k.size * d.scaleFactor)); push(); return true }
        })
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val w = v.width.toFloat()
            val hh = v.height.toFloat()
            z.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x = e.x; y = e.y; two = false
                    val d = live.stage.digits()
                    on = Math.abs(x / w - d[0]) < d[2] + .06f && Math.abs(y / hh - d[1]) < d[3] + .04f
                }
                MotionEvent.ACTION_POINTER_DOWN -> two = true
                MotionEvent.ACTION_MOVE -> if (!two) {
                    if (on) {
                        k.x += (e.x - x) / w; k.y += (e.y - y) / hh
                        k.x = Math.max(.05f, Math.min(.95f, k.x)); k.y = Math.max(.06f, Math.min(.92f, k.y))
                        x = e.x; y = e.y
                        push()
                    } else live.stage.push((e.x - x) / w * 2, (e.y - y) / hh * 2)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (e.actionMasked == MotionEvent.ACTION_UP && on && Math.abs(k.x - .5f) < .025f && k.x != .5f) { k.x = .5f; Ui.tap(v); push() }
                    live.stage.push(0f, 0f)
                }
            }
            return true
        }
    }

    /** A tap goes ahead of the small pictures still being drawn, and Done waits for it. */
    private val act: ExecutorService = Executors.newSingleThreadExecutor()
    private var posing = 0
    private var leave = false

    private fun wear(x: Int, then: Runnable?) {
        val l = k.copy()
        posing++
        act.execute { pose(l, x); h.post { posing--; if (isDestroyed) return@post; k = l; push(); then?.run(); if (leave && posing == 0) done() } }
    }

    private val rnd = Random()

    /** A fresh combination that always reads well. */
    private fun dice() {
        if (rnd.nextInt(3) > 0) { val x = rnd.nextInt(Poster.NAMES.size); wear(x) { if (tab > 0) fill() }; return }
        k.rot = 0f; k.fade = 0f; k.back = 0; k.split = false; k.place = 0; k.line = 0; k.x = .5f; k.y = .2f; k.above = 1; k.below = 0
        k.font = Fonts.ALL[rnd.nextInt(Fonts.ALL.size)].id
        k.weight = 300 + rnd.nextInt(6) * 100
        k.material = rnd.nextInt(MATERIAL.size)
        val c = PAIRS[rnd.nextInt(10)]
        k.c1 = c[0]; k.c2 = c[1]
        k.angle = (rnd.nextInt(8) * 45).toFloat()
        k.layout = rnd.nextInt(4)
        k.size = if (k.layout == 1 || k.layout == 3) .62f else .84f
        k.stretch = if (rnd.nextInt(3) == 0) 1.5f else 1f
        k.alpha = 1f
        push()
        fill()
    }

    companion object {
        const val LOOK = "look"
        val MATERIAL = arrayOf("Solid", "Liquid Glass", "Neon", "Outline", "Chrome", "Clay", "Prism")
        /** What each of them is called in a saved design; 2 was Frosted, now the far end of the glass slider. */
        private val MADE = intArrayOf(0, 1, 3, 4, 5, 6, 7)
        private val TABS = arrayOf("Style", "Font", "Colour", "More")
        private val MORE = arrayOf("Size", "Material", "Depth", "Photos", "Text", "Live effect")

        val BACKS = arrayOf(
            intArrayOf(0xFFE3151F.toInt(), 0xFF0D1213.toInt()), intArrayOf(0xFFFF7A1A.toInt(), 0xFF1A0D22.toInt()), intArrayOf(0xFF2F6BFF.toInt(), 0xFF060B1E.toInt()), intArrayOf(0xFF8E3BFF.toInt(), 0xFF0B0616.toInt()),
            intArrayOf(0xFF17C98B.toInt(), 0xFF04140F.toInt()), intArrayOf(0xFFF3F0EC.toInt(), 0xFF15151A.toInt()), intArrayOf(0xFFFFC93C.toInt(), 0xFF151008.toInt()), intArrayOf(0xFFFF4F8B.toInt(), 0xFF19060F.toInt()))

        val PAIRS = arrayOf(
            intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt()), intArrayOf(0xFFFFFFFF.toInt(), 0xFFBFC8D8.toInt()), intArrayOf(0xFFFFE2A8.toInt(), 0xFFFF8A3D.toInt()), intArrayOf(0xFFFF5C5C.toInt(), 0xFFFF2E88.toInt()),
            intArrayOf(0xFFFF3B5C.toInt(), 0xFF3B6CFF.toInt()), intArrayOf(0xFFB18CFF.toInt(), 0xFF5B2BFF.toInt()), intArrayOf(0xFF7CF5FF.toInt(), 0xFF2F7BFF.toInt()),
            intArrayOf(0xFFB9FF8A.toInt(), 0xFF13B981.toInt()), intArrayOf(0xFFFFF36B.toInt(), 0xFFFFB300.toInt()), intArrayOf(0xFFFFC2DD.toInt(), 0xFFB9A2FF.toInt()), intArrayOf(0xFF111111.toInt(), 0xFF111111.toInt()), intArrayOf(0xFF2B2B33.toInt(), 0xFF000000.toInt()))

        private fun gap(): LinearLayout.LayoutParams { val p = Ui.lp(-2, -2, 0f); p.leftMargin = Ui.dp(10); return p }
    }
}
