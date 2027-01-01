package app.bloom.walls

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.LruCache
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONException

/** One wallpaper at a time, alive and full screen. Swipe for the next. Create and Settings lie one tap away. */
open class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private lateinit var holder: FrameLayout
    private lateinit var wall: Glass.Wall
    private lateinit var live: Live.Surf
    private lateinit var home: LinearLayout
    private lateinit var name: TextView
    private lateinit var count: TextView
    private lateinit var hint: TextView
    private lateinit var effect: TextView
    private lateinit var onOff: Ui.Toggle
    private lateinit var deep: Ui.Toggle
    private lateinit var love: Ui.Round
    private lateinit var dock: Dock
    private lateinit var fade: View
    private var use: Use? = null
    private var update: Update.Box? = null
    private var page = 0
    private var at = 0
    private var scene = Look.HOME
    private var started = false
    private var opening = false
    private val looks = ArrayList<Look>()
    private val h = Handler(Looper.getMainLooper())
    private val io: ExecutorService = Executors.newFixedThreadPool(2)
    private val pics: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(48 shl 20) { override fun sizeOf(k: String, b: Bitmap): Int = b.byteCount }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        for (i in Catalog.all()) looks.add(i.look)
        val used = P.look().id
        for (i in looks.indices) if (looks[i].id == used) at = i
        if (b != null) at = Math.min(looks.size - 1, b.getInt("at"))

        root = FrameLayout(this)
        root.setBackgroundColor(0xFF000000.toInt())
        live = Live.Surf(this)
        root.addView(live, FrameLayout.LayoutParams(-1, -1))
        live.setOnTouchListener(Hands())
        live.contentDescription = "Wallpaper. Swipe for the next one."

        home = Ui.col(this)
        home.setPadding(Ui.dp(24), Ui.dp(110), Ui.dp(20), Ui.dp(118))
        home.background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xD9000000.toInt(), 0x8C000000.toInt(), 0x00000000))
        val r = Ui.row(this)
        val t = Ui.row(this)
        name = Ui.text(this, "", 28f, Ui.Type.bold, 0xFFFFFFFF.toInt())
        name.maxLines = 1; name.ellipsize = TextUtils.TruncateAt.END
        count = Ui.text(this, "", 14f, Ui.Type.medium, 0xB8FFFFFF.toInt())
        t.addView(name, Ui.lp(0, -2, 1f)); t.addView(count)
        love = Ui.Round(this, 8, "Add to favourites") { val l = looks[at]; val on = !Catalog.liked(l.id); Catalog.like(l.id, on); heart(); say(if (on) "Added to favourites" else "Removed from favourites") }
        r.addView(love)
        val all = Ui.button(this, "Browse", false) { go(BROWSE) }
        all.rad = 27f; all.minimumHeight = Ui.dp(54); all.setPadding(Ui.dp(8), 0, Ui.dp(8), 0)
        val w = Ui.lp(0, -2, 1f); w.leftMargin = Ui.dp(10); w.rightMargin = Ui.dp(10)
        r.addView(all, w)
        r.addView(Ui.Round(this, 6, "Edit") { open(looks[at]) })
        val wear = Ui.button(this, "Use", true) { use = Use(this, root, looks[at].copy()).ask() }
        wear.rad = 27f; wear.minimumHeight = Ui.dp(54); wear.minimumWidth = Ui.dp(98)
        val q = Ui.lp(-2, -2, 0f); q.leftMargin = Ui.dp(10)
        r.addView(wear, q)
        val e = Ui.row(this)
        effect = Ui.text(this, "", 13f, Ui.Type.medium, 0xCCFFFFFF.toInt())
        onOff = Ui.Toggle(this, true, false, "Live effect") { v -> live(v) }
        e.addView(sw("Live effect", effect, onOff), Ui.lp(0, -2, 1f))
        deep = Ui.Toggle(this, P.spatial(), false, "Spatial") { v -> spatial(v) }
        if (Motion.possible(this)) {
            val g = Ui.lp(0, -2, 1f); g.leftMargin = Ui.dp(18)
            e.addView(sw("Spatial", Ui.text(this, "3D on tilt", 13f, Ui.Type.medium, 0xCCFFFFFF.toInt()), deep), g)
        }
        home.addView(e)
        home.addView(t, Ui.top(t, 14))
        home.addView(r, Ui.top(r, 14))
        root.addView(home, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        hint = Ui.text(this, "", 14f, Ui.Type.medium, 0xFFFFFFFF.toInt())
        hint.gravity = Gravity.CENTER; hint.alpha = 0f
        hint.setShadowLayer(14f, 0f, 1f, 0xCC000000.toInt())
        var f = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
        f.bottomMargin = Ui.dp(318)
        root.addView(hint, f)

        wall = Glass.Wall(this)
        wall.visibility = View.GONE; wall.isClickable = true
        root.addView(wall, FrameLayout.LayoutParams(-1, -1))
        holder = FrameLayout(this)
        root.addView(holder, FrameLayout.LayoutParams(-1, -1))

        fade = View(this)
        fade.background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xF2000000.toInt(), 0xB3000000.toInt(), 0x00000000))
        fade.visibility = View.GONE
        root.addView(fade, FrameLayout.LayoutParams(-1, Ui.dp(130), Gravity.BOTTOM))

        dock = Dock(this) { k -> go(k) }
        f = FrameLayout.LayoutParams(Math.min(Ui.dp(292), resources.displayMetrics.widthPixels - Ui.dp(40)), Ui.dp(62), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        f.bottomMargin = Ui.dp(32)
        root.addView(dock, f)
        setContentView(root)
        Catalog.saved = fresh
        edge(this)

        live.stage.scene(scene, false)
        val to = intent.getIntExtra(PAGE, if (b == null) 0 else b.getInt(PAGE))
        val play = b == null && !intent.hasExtra(PAGE) && P.b(P.INTRO, true)
        show(false, false)
        if (play) play() else { live.stage.look(looks[at]); if (to > 0) go(to) }
        AodService.sync(this)
        Update.schedule(this)
        Shop.start(this)
        if (P.b(P.UPDATES, true)) Update.check { news(intent.getBooleanExtra(Update.SHOW, false)) }
    }

    /** The popup waits until the opening has finished and nothing else is open. */
    private fun news(now: Boolean) {
        if (isDestroyed || update?.open() == true) return
        if (opening || use?.open() == true) { h.postDelayed({ news(now) }, 900); return }
        if (started) update = Update.show(this, root, now)
    }

    // ---------------------------------------------------------------- opening

    private lateinit var skip: Runnable

    /** The flower opens over the wallpaper, which is already alive behind it. */
    private fun play() {
        opening = true
        val own = P.s(P.INTRO_PHOTO, "")
        live.stage.bare = true
        live.stage.scene(Look.HOME, false)
        live.stage.look(if (own.isEmpty()) looks[at] else Look.of(own))
        home.alpha = 0f; dock.alpha = 0f; dock.translationY = Ui.dp(70).toFloat(); home.translationY = Ui.dp(30).toFloat()
        lateinit var o: Opening
        val enter = Runnable {
            if (isDestroyed) return@Runnable
            if (!own.isEmpty()) live.stage.look(looks[at])
            live.stage.bare = false
            live.stage.scene(scene, true)
            home.animate().alpha(1f).translationY(0f).setStartDelay(180).setDuration(560).setInterpolator(Ui.EASE).start()
            dock.animate().alpha(1f).translationY(0f).setStartDelay(260).setDuration(640).setInterpolator(Ui.EASE).withEndAction { dock.invalidate() }.start()
            opening = false
            if (!P.b("swiped", false)) h.postDelayed({ say("Swipe for more") }, 1200)
        }
        // The user's own opening photo gets a moment to itself first.
        o = Opening(this, { if (own.isEmpty()) enter.run() }, { root.removeView(o); if (!own.isEmpty()) h.postDelayed(enter, 900) })
        root.addView(o, FrameLayout.LayoutParams(-1, -1))
        skip = Runnable { o.skip() }
        o.setOnClickListener { skip.run() }
        live.stage.onReady = Runnable { o.ready() }
    }

    // ---------------------------------------------------------------- home

    private fun show(move: Boolean, right: Boolean) {
        if (looks.isEmpty()) return
        val l = looks[at]
        name.text = l.name
        count.text = (if (Catalog.locked(l)) "Pro  ·  " else "") + "${at + 1} / ${looks.size}"
        heart()
        effect.text = Look.FX[l.fx]
        onOff.flip(l.live, false)
        deep.flip(P.spatial(), false)
        if (move) live.stage.look(l, right)
        val able = roomy ?: !(getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
        roomy = able
        val n = looks.size
        if (able && n > 2) live.stage.near(looks[(at + 1) % n].pack[scene], looks[(at + n - 1) % n].pack[scene])
        io.execute { val b = Catalog.thumb(applicationContext, l.pack[Look.LOCK]); h.post {
            if (looks[at] !== l || isDestroyed) return@post
            if (b != null) pics.put("#wall", b)
            Glass.look(this, b, move)
            // Everything already on the page takes the new colours too.
            if (themed != Theme.id()) { val first = themed < 0; themed = Theme.id(); dock.invalidate(); wall.invalidate(); if (!first) tint(); if (page > 0) refill() }
        } }
        if (move) { name.alpha = 0f; name.translationX = Ui.dp(if (right) 26 else -26).toFloat(); name.animate().alpha(1f).translationX(0f).setDuration(480).setInterpolator(Ui.EASE).start() }
    }

    private fun heart() { val on = Catalog.liked(looks[at].id); love.fill(on, if (on) "Remove from favourites" else "Add to favourites") }

    /** One switch above Use: its name, what it does now, and the switch itself. */
    private fun sw(s: String, what: TextView, t: Ui.Toggle): LinearLayout {
        val r = Ui.row(this)
        val c = Ui.col(this)
        val n = Ui.text(this, s, 15f, Ui.Type.medium, 0xFFFFFFFF.toInt())
        for (x in arrayOf(n, what)) { x.maxLines = 1; x.setShadowLayer(12f, 0f, 1f, 0x99000000.toInt()); c.addView(x) }
        r.addView(c, Ui.lp(0, -2, 1f))
        r.addView(t)
        r.setOnClickListener { t.performClick() }
        return r
    }

    /** Whether every wallpaper moves in depth with the phone, on the home and the lock screen. */
    private fun spatial(on: Boolean) {
        P.set(P.SPATIAL, on)
        live.stage.look(looks[at])
        BloomWallpaper.changed()
        say(if (on) "Tilt your phone" else "Spatial off")
    }

    /** The switch for the live effect. The wallpaper in use follows at once. */
    private fun live(on: Boolean) {
        val l = looks[at]
        l.live = on
        P.set("live_" + l.id, on)
        live.stage.look(l)
        val now = P.look()
        if (!P.s(P.LOOK, "").isEmpty() && now.id == l.id) { now.live = on; if (on && now.fx == 0) now.fx = l.fx; P.set(P.LOOK, now.json()); BloomWallpaper.changed() }
        say(if (on) "Live effect on" else "Live effect off")
    }

    private fun tint() { for (i in 0 until home.childCount) home.getChildAt(i).invalidate() }

    private fun step(d: Int) {
        if (opening || looks.size < 2) return
        at = (at + d + looks.size) % looks.size
        if (!P.b("swiped", false)) P.set("swiped", true)
        Ui.tap(live)
        show(true, d > 0)
    }

    private fun say(s: String) {
        hint.text = s
        hint.animate().cancel()
        hint.animate().alpha(1f).setStartDelay(0).setDuration(180).withEndAction { hint.animate().alpha(0f).setStartDelay(1100).setDuration(400).start() }.start()
    }

    /** Sideways brings the next wallpaper; a tap shows the same one on lock, home and always-on. */
    private inner class Hands : View.OnTouchListener {
        private var x0 = 0f
        private var y0 = 0f
        private var v: VelocityTracker? = null
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(w: View, e: MotionEvent): Boolean {
            val k = v ?: VelocityTracker.obtain().also { v = it }
            k.addMovement(e)
            val dx = e.x - x0
            val dy = e.y - y0
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y }
                MotionEvent.ACTION_MOVE -> live.stage.push(dx / w.width * 2.4f, dy / w.height * 2)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (e.actionMasked == MotionEvent.ACTION_UP) {
                        k.computeCurrentVelocity(1000)
                        val s = k.xVelocity
                        if (Math.abs(dx) > Math.abs(dy) && (Math.abs(dx) > w.width * .22f || Math.abs(s) > 700 && Math.abs(dx) > Ui.dp(18))) step(if (dx < 0) 1 else -1)
                        else if (Math.hypot(dx.toDouble(), dy.toDouble()) < Ui.dp(10) && !opening) {
                            scene = if (scene == Look.HOME) Look.AOD else if (scene == Look.AOD) Look.LOCK else Look.HOME
                            live.stage.scene(scene, true)
                            say(arrayOf("Always-on", "Lock screen", "Home screen")[scene])
                        }
                    }
                    live.stage.push(0f, 0f); k.recycle(); v = null
                }
            }
            return true
        }
    }

    // ---------------------------------------------------------------- pages

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (i.getBooleanExtra(Update.SHOW, false)) h.postDelayed({ news(true) }, 300) else if (Intent.ACTION_MAIN == i.action && P.b(P.UPDATES, true)) Update.check { news(false) }; if (i.hasExtra(PAGE)) go(i.getIntExtra(PAGE, 0)) }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putInt(PAGE, page); b.putInt("at", at) }
    override fun onStart() { super.onStart(); started = true; live.stage.visible(page == 0) }
    override fun onStop() { super.onStop(); started = false; live.stage.visible(false) }
    override fun onResume() { super.onResume(); show(false, false); if (page == 1) refill() }
    override fun onDestroy() { if (Catalog.saved === fresh) Catalog.saved = null; live.close(); io.shutdownNow(); super.onDestroy() }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    @SuppressLint("MissingSuperCall")
    override fun onBackPressed() {
        if (update?.back() == true) return
        if (use?.close() == true) { use = null; return }
        if (opening) { skip.run(); return }
        if (page != 0) go(0) else finish()
    }

    private fun go(k: Int) {
        if (opening) { skip.run(); if (k == 0) return }
        if (k == page && (k == 0 || holder.childCount > 0)) return
        page = k
        dock.pick(if (k == BROWSE) 0 else k, true)
        fade.visibility = if (k == 0) View.GONE else View.VISIBLE
        wall.visibility = if (k == 0) View.GONE else View.VISIBLE
        home.visibility = if (k == 0) View.VISIBLE else View.GONE
        live.stage.visible(started && k == 0)
        if (k == 0) { holder.removeAllViews(); return }
        val v = build()
        fill(v)
        rise(v)
    }

    private fun build(): View = if (page == 1) create() else if (page == BROWSE) browse() else settings()

    /** A saved design has a new picture; the others keep theirs. */
    private val fresh: Runnable = Runnable { for (x in Catalog.mine()) pics.remove(x.id); if (page == 1 && started) refill() }

    /** Builds the open page again where it stands. */
    private fun refill() {
        val old: View? = holder.getChildAt(0)
        val y = if (old == null) 0 else if (old is RecyclerView) old.computeVerticalScrollOffset() else old.scrollY
        val v = build()
        fill(v)
        if (y > 0) v.post { v.scrollBy(0, y) }
    }

    private fun rise(v: View) { v.alpha = 0f; v.translationY = Ui.dp(26).toFloat(); v.animate().alpha(1f).translationY(0f).setDuration(320).setInterpolator(Ui.EASE).withEndAction { Glass.touch() }.start() }

    private fun fill(v: View) { holder.removeAllViews(); val p = FrameLayout.LayoutParams(-1, -1); p.topMargin = bar(); holder.addView(v, p) }

    /** Pages scroll away under this line, so nothing runs through the phone's own clock and battery. */
    @SuppressLint("DiscouragedApi", "InternalInsetResource")
    private fun bar(): Int { val i = resources.getIdentifier("status_bar_height", "dimen", "android"); return if (i > 0) Math.min(Ui.dp(56), resources.getDimensionPixelSize(i)) else Ui.dp(24) }

    private fun open(l: Look) { make(Intent(this, Maker::class.java).putExtra(Maker.LOOK, l.json())) }
    @Suppress("DEPRECATION")
    private fun make(i: Intent) { startActivity(i); overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out) }

    private class Hold(v: View) : RecyclerView.ViewHolder(v) { val c: Card? = v as? Card }

    /** The two ways to make a wallpaper and the always-on switch, with the user's own designs below. */
    private inner class Cards(val l: List<Look>) : RecyclerView.Adapter<Hold>() {
        override fun getItemCount(): Int = l.size + 1
        override fun getItemViewType(p: Int): Int = if (p == 0) 0 else 1
        override fun onCreateViewHolder(g: ViewGroup, t: Int): Hold {
            if (t == 1) return Hold(Card(this@MainActivity, false))
            val v = head(!l.isEmpty())
            v.layoutParams = RecyclerView.LayoutParams(-1, -2)
            val o = Hold(v)
            o.setIsRecyclable(false)
            return o
        }
        override fun onBindViewHolder(o: Hold, p: Int) {
            val c = o.c ?: return
            val k = l[p - 1]
            c.show(k)
            c.setOnClickListener { v -> Ui.tap(v); open(k) }
            c.bin.setOnClickListener { v -> Ui.tap(v); drop(k) }
        }
    }

    private fun tile(n: Int): RecyclerView.LayoutParams {
        val w = (resources.displayMetrics.widthPixels - Ui.dp(28)) / n - Ui.dp(if (n == 3) 8 else 12)
        val g = Ui.dp(if (n == 3) 4 else 6)
        val p = RecyclerView.LayoutParams(-1, (w * (if (n == 3) 1.85f else 1.75f)).toInt())
        p.setMargins(g, g, g, g)
        return p
    }

    private inner class Card(c: Context, small: Boolean) : FrameLayout(c) {
        private val i: ImageView
        private val n: TextView
        private val pro: TextView
        val bin: View
        private var id: String? = null
        init {
            layoutParams = tile(if (small) 3 else 2)
            setBackgroundColor(0x1FFFFFFF)
            Ui.round(this, if (small) 20f else 28f)
            val pic = ImageView(c)
            i = pic
            pic.scaleType = ImageView.ScaleType.MATRIX
            // Full width, cut only at the foot: the clock and date stay whole.
            pic.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit(pic) }
            addView(pic, FrameLayout.LayoutParams(-1, -1))
            val t = Ui.col(c)
            t.setPadding(Ui.dp(if (small) 10 else 14), Ui.dp(34), Ui.dp(if (small) 8 else 14), Ui.dp(if (small) 10 else 13))
            t.background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xCC06040A.toInt(), 0x0006040A))
            n = Ui.text(c, "", if (small) 12.5f else 15.5f, Ui.Type.bold, 0xFFFFFFFF.toInt())
            if (small) { n.maxLines = 1; n.ellipsize = TextUtils.TruncateAt.END }
            t.addView(n)
            addView(t, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            bin = if (small) Ui.Heart(c) else Ui.Round(c, 5, "Delete") { }
            val p = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
            p.setMargins(0, Ui.dp(if (small) 0 else 6), Ui.dp(if (small) 0 else 6), 0)
            addView(bin, p)
            pro = Ui.text(c, "PRO", 11f, Ui.Type.bold, 0xFF0E0B14.toInt())
            pro.setPadding(Ui.dp(7), Ui.dp(3), Ui.dp(7), Ui.dp(3))
            pro.background = GradientDrawable().apply { setColor(0xF2FFFFFF.toInt()); cornerRadius = Ui.dp(10).toFloat() }
            val o = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
            o.setMargins(Ui.dp(10), Ui.dp(11), 0, 0)
            addView(pro, o)
            Ui.squish(this)
        }
        fun show(k: Look) {
            val key = k.id
            id = key
            n.text = k.name
            val shut = Catalog.locked(k)
            pro.visibility = if (shut) View.VISIBLE else View.GONE
            contentDescription = if (shut) k.name + ", Bloom Pro" else k.name
            val b: Bitmap? = pics.get(key)
            i.setImageBitmap(b)
            fit(i)
            if (b != null) return
            io.execute { val x = Catalog.card(applicationContext, k) ?: return@execute; h.post { pics.put(key, x); if (key == id) { i.alpha = 0f; i.setImageBitmap(x); fit(i); i.animate().alpha(1f).setDuration(220).start() } } }
        }
    }

    // ---------------------------------------------------------------- browse

    private var group = ALL

    /** Every wallpaper at a glance, three in a row. */
    private fun browse(): View {
        val g = object : RecyclerView(this) {
            override fun getTopFadingEdgeStrength(): Float = Math.min(1f, computeVerticalScrollOffset() / Ui.dp(24).toFloat())
            override fun getBottomFadingEdgeStrength(): Float = 0f
        }
        g.isVerticalFadingEdgeEnabled = true
        val m = GridLayoutManager(this, 3)
        m.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() { override fun getSpanSize(p: Int): Int = if (p == 0) 3 else 1 }
        g.layoutManager = m
        g.itemAnimator = null
        g.clipToPadding = false
        g.setPadding(Ui.dp(14), 0, Ui.dp(14), Ui.dp(120))
        g.adapter = Tiles()
        g.addOnScrollListener(object : RecyclerView.OnScrollListener() { override fun onScrolled(r: RecyclerView, x: Int, y: Int) { Glass.touch() } })
        return g
    }

    private fun shown(): List<Look> {
        val l = ArrayList<Look>()
        val f = Catalog.favs()
        for (i in Catalog.all()) if (group == ALL || group == FAVOURITES && f.contains(i.look.id) || group == NEW && i.fresh || group == i.cat) l.add(i.look)
        return l
    }

    private inner class Tiles : RecyclerView.Adapter<Hold>() {
        private var l: List<Look> = shown()
        override fun getItemCount(): Int = l.size + 1
        override fun getItemViewType(p: Int): Int = if (p == 0) 0 else 1
        override fun onCreateViewHolder(g: ViewGroup, t: Int): Hold {
            if (t == 1) return Hold(Card(this@MainActivity, true))
            val v = head()
            v.layoutParams = RecyclerView.LayoutParams(-1, -2)
            val o = Hold(v)
            o.setIsRecyclable(false)
            return o
        }
        override fun onBindViewHolder(o: Hold, p: Int) {
            val c = o.c ?: return
            val k = l[p - 1]
            c.show(k)
            c.setOnClickListener { v -> Ui.tap(v); at = Math.max(0, looks.indexOf(k)); go(0); live.stage.look(k); show(false, false) }
            val b = c.bin as Ui.Heart
            b.set(Catalog.liked(k.id), k.name)
            b.setOnClickListener { v -> Ui.tap(v); val on = !Catalog.liked(k.id); Catalog.like(k.id, on); b.set(on, k.name); heart() }
        }

        private fun head(): View {
            val c = Ui.col(this@MainActivity)
            c.setPadding(Ui.dp(6), Math.max(Ui.dp(14), Ui.dp(64) - bar()), Ui.dp(6), Ui.dp(8))
            c.addView(Ui.text(this@MainActivity, "${looks.size} wallpapers", 34f, Ui.Type.bold, 0xFFFFFFFF.toInt()))
            auto(pane(c, null))
            val s = HorizontalScrollView(this@MainActivity)
            s.isHorizontalScrollBarEnabled = false; s.isHorizontalFadingEdgeEnabled = true; s.setFadingEdgeLength(Ui.dp(22))
            val r = Ui.row(this@MainActivity)
            s.addView(r)
            c.addView(s, Ui.top(s, 16))
            val none = Ui.text(this@MainActivity, "Tap the heart on a wallpaper and it is kept here.", 15f, Ui.Type.medium, Ui.Skin.ink(.8f))
            none.gravity = Gravity.CENTER; none.setPadding(0, Ui.dp(40), 0, Ui.dp(40))
            c.addView(none)
            none.visibility = if (l.isEmpty()) View.VISIBLE else View.GONE
            groups(r, none)
            return c
        }

        private fun groups(r: LinearLayout, none: TextView) {
            r.removeAllViews()
            val n = arrayListOf(ALL, FAVOURITES, NEW)
            n.addAll(Catalog.cats())
            for (x in n) {
                val q = Ui.lp(-2, -2, 0f); q.rightMargin = Ui.dp(8)
                r.addView(Ui.chip(this@MainActivity, x, x == group, Runnable {
                    if (x == group) return@Runnable
                    group = x
                    val was = l.size
                    l = shown()
                    notifyItemRangeRemoved(1, was); notifyItemRangeInserted(1, l.size)
                    none.visibility = if (l.isEmpty()) View.VISIBLE else View.GONE
                    groups(r, none)
                }), q)
            }
        }
    }

    /** The wallpaper that changes by itself: on or off, when, and which ones. */
    private fun auto(p: Ui.Pane) {
        val more = Ui.col(this)
        add(p, toggle(this, "Auto-change", "A new wallpaper by itself", Shuffle.on()) { v ->
            Shuffle.set(this, if (v) Shuffle.UNLOCK else Shuffle.OFF)
            h.postDelayed({ `when`(more) }, 300)
            if (v && !BloomWallpaper.active(this)) h.postDelayed({ if (started) Use(this, root, P.look()).begin() }, 500)
        }, 0)
        add(p, more, 0)
        `when`(more)
    }

    private fun `when`(c: LinearLayout) {
        c.removeAllViews()
        if (!Shuffle.on()) return
        add(c, Ui.Seg(this, arrayOf("Every unlock", "Hourly", "Daily"), P.i(P.AUTO, 1) - 1) { v -> Shuffle.set(this, v + 1) }, 14)
        add(c, Ui.Seg(this, arrayOf("All", "Favourites", "My photos"), P.i(P.AUTO_FROM, 0)) { v ->
            P.set(P.AUTO_FROM, v)
            if (Shuffle.pool(v).isEmpty()) Toast.makeText(this, if (v == 1) "No favourites yet. All are used until you tap a heart." else "No photos yet. All are used until you make one under Create.", Toast.LENGTH_LONG).show()
        }, 10)
    }

    // ---------------------------------------------------------------- create

    private fun create(): View {
        val l = Catalog.mine()
        val g = object : RecyclerView(this) {
            override fun getTopFadingEdgeStrength(): Float = Math.min(1f, computeVerticalScrollOffset() / Ui.dp(24).toFloat())
            override fun getBottomFadingEdgeStrength(): Float = 0f
        }
        g.isVerticalFadingEdgeEnabled = true
        val m = GridLayoutManager(this, 2)
        m.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() { override fun getSpanSize(p: Int): Int = if (p == 0) 2 else 1 }
        g.layoutManager = m
        g.clipToPadding = false
        g.setPadding(Ui.dp(14), 0, Ui.dp(14), Ui.dp(120))
        g.adapter = Cards(l)
        g.addOnScrollListener(object : RecyclerView.OnScrollListener() { override fun onScrolled(r: RecyclerView, x: Int, y: Int) { Glass.touch() } })
        return g
    }

    private fun head(own: Boolean): View {
        val c = Ui.col(this)
        c.setPadding(Ui.dp(6), Math.max(Ui.dp(14), Ui.dp(64) - bar()), Ui.dp(6), Ui.dp(4))
        val t = Ui.text(this, "Create", 34f, Ui.Type.bold, 0xFFFFFFFF.toInt())
        c.addView(t)
        var r = Ui.row(this)
        r.addView(way(1, "1 Photo", "One photo for your screens"), Ui.lp(0, -2, 1f))
        val q = Ui.lp(0, -2, 1f); q.leftMargin = Ui.dp(12)
        r.addView(way(3, "3 Scenes", "A photo for each screen"), q)
        c.addView(r, Ui.top(r, 16))

        val k = pane(c, null)
        val more = Ui.col(this)
        add(k, toggle(this, "Always-on", "The clock stays when the screen is off", P.on()) { v -> P.set(P.ON, v); AodService.sync(this); h.postDelayed({ dark(more) }, 300) }, 0)
        add(k, more, 0)
        dark(more)

        r = Ui.row(this)
        if (own) r.addView(Ui.text(this, "Your wallpapers", 18f, Ui.Type.bold, 0xFFFFFFFF.toInt()), Ui.lp(0, -2, 1f))
        r.addView(Ui.chip(this, "Add many photos", false) { startActivity(Intent(this, Batch::class.java)) })
        c.addView(r, Ui.top(r, 22))
        return c
    }

    /** Everything about always-on that matters every day; it shows once the switch is on. */
    private fun dark(c: LinearLayout) {
        c.removeAllViews()
        if (!P.on()) return
        small(c, "Brightness", 12)
        add(c, Ui.Slide(this, "Brightness when dark", 1, 60, P.bright()) { v -> P.set(P.BRIGHT, v) }, 0)
        var next: Setup.Step? = null
        var left = 0
        for (s in Setup.steps(this)) if (!s.done) { left++; if (next == null) next = s }
        val r = Ui.row(this)
        val s = next
        if (s != null) {
            val t = Ui.col(this)
            t.addView(Ui.text(this, s.title, 16f, Ui.Type.medium, 0xFFFFFFFF.toInt()))
            val w = Ui.text(this, s.why + (if (left > 1) " ${left - 1} more after this." else ""), 13f, Ui.Type.medium, Ui.Skin.ink(.78f))
            t.addView(w, Ui.top(w, 3))
            r.addView(t, Ui.lp(0, -2, 1f))
            val q = Ui.lp(-2, -2, 0f); q.leftMargin = Ui.dp(12)
            r.addView(Ui.chip(this, "Allow", true, s.go), q)
        } else r.addView(Ui.chip(this, "See it", false) { startActivity(AodService.aod(this).putExtra(AodActivity.PREVIEW, true)) })
        add(c, r, 10)
    }

    /** A large tile with small phones on it, so it is understood without reading. */
    private fun way(n: Int, s: String, why: String): View {
        val p = Ui.card(this)
        p.setPadding(Ui.dp(14), Ui.dp(18), Ui.dp(14), Ui.dp(16))
        p.setGravity(Gravity.CENTER_HORIZONTAL)
        p.addView(Phones(this, n), Ui.lp(-1, Ui.dp(118), 0f))
        val t = Ui.text(this, s, 20f, Ui.Type.bold, 0xFFFFFFFF.toInt())
        val w = Ui.text(this, why, 13f, Ui.Type.medium, Ui.Skin.ink(.78f))
        t.gravity = Gravity.CENTER; w.gravity = Gravity.CENTER; w.minLines = 2
        p.addView(t, Ui.top(t, 14))
        p.addView(w, Ui.top(w, 4))
        p.contentDescription = "$s. $why"
        p.setOnClickListener { v -> Ui.tap(v); make(Intent(this, Maker::class.java).putExtra(Maker.COUNT, n)) }
        Ui.squish(p)
        return p
    }

    /** One phone, or three side by side: dark, locked and home, wearing the wallpaper in use. */
    private inner class Phones(c: Context, private val n: Int) : View(c) {
        private val b = arrayOfNulls<Bitmap>(3)
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val r = RectF()
        private val clip = Path()
        init {
            val l = P.look()
            io.execute { for (i in 0 until 3) b[i] = if (i > 0 && l.pack[i] == l.pack[0]) b[0] else Catalog.thumb(applicationContext, l.pack[i]); postInvalidate() }
        }
        override fun onDraw(c: Canvas) {
            val g = Ui.dp(6).toFloat()
            val hh = height.toFloat()
            val w = Math.min(hh * .52f, (width - g * (n - 1)) / n)
            var x = (width - w * n - g * (n - 1)) / 2
            val rad = Ui.dp(if (n == 1) 13 else 9).toFloat()
            val tall = Math.min(hh, w / .47f)
            for (i in 0 until n) {
                val s = if (n == 1) Look.HOME else i
                r.set(x, (hh - tall) / 2, x + w, (hh + tall) / 2)
                clip.rewind(); clip.addRoundRect(r, rad, rad, Path.Direction.CW)
                c.save(); c.clipPath(clip)
                p.style = Paint.Style.FILL; p.color = 0xFF15131C.toInt(); c.drawRect(r, p)
                val pic = b[s]
                if (pic != null) {
                    val k = Math.max(r.width() / pic.width, r.height() / pic.height)
                    val bw = pic.width * k
                    val bh = pic.height * k
                    c.drawBitmap(pic, null, RectF(r.centerX() - bw / 2, r.centerY() - bh / 2, r.centerX() + bw / 2, r.centerY() + bh / 2), p)
                }
                if (s == Look.AOD) c.drawColor(0xB3000000.toInt())
                p.color = 0xF2FFFFFF.toInt()
                if (s == Look.HOME) { // app icons
                    val d = w * .13f
                    val gap = (w - 4 * d) / 5
                    p.color = 0xCCFFFFFF.toInt()
                    for (q in 0 until 8) { val ix = r.left + gap + (q % 4) * (d + gap); val iy = r.bottom - gap * 1.6f - d - (q / 4) * (d + gap); c.drawRoundRect(RectF(ix, iy, ix + d, iy + d), d * .3f, d * .3f, p) }
                } else { p.typeface = Ui.Type.bold; p.textAlign = Paint.Align.CENTER; p.textSize = w * .27f; c.drawText("9:41", r.centerX(), r.top + tall * .27f, p) }
                c.restore()
                p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(1.5f).toFloat(); p.color = 0x80FFFFFF.toInt()
                c.drawRoundRect(r, rad, rad, p)
                x += w + g
            }
        }
    }

    private fun drop(k: Look) {
        AlertDialog.Builder(this).setTitle("Delete " + k.name + "?").setMessage("The design and photos only it uses are removed from this app. Your gallery is not touched.")
                .setNegativeButton("Keep", null).setPositiveButton("Delete") { _, _ -> Catalog.remove(this, k); refill() }.show()
    }

    @Suppress("DEPRECATION")
    private fun photo(n: Int, code: Int) { startActivityForResult(Intent(this, Photo::class.java).putExtra(Photo.COUNT, n), code) }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(r: Int, res: Int, d: Intent?) {
        super.onActivityResult(r, res, d)
        if (r == Use.CODE) {
            // The phone's own screen was closed without setting Bloom, so nothing could change by itself.
            if (Shuffle.on() && !BloomWallpaper.active(this)) { Shuffle.set(this, Shuffle.OFF); Toast.makeText(this, "Auto-change needs Bloom as your wallpaper", Toast.LENGTH_LONG).show(); if (page > 0) refill() }
            Use.result(this)
            return
        }
        if (res != RESULT_OK || d == null) return
        val p = d.getStringArrayListExtra(Photo.PACKS)
        if (r == 2 && p != null && !p.isEmpty()) { P.set(P.INTRO_PHOTO, p[0]); replay() }
    }

    private fun replay() { go(0); play() }

    // ---------------------------------------------------------------- settings

    private fun pane(to: LinearLayout, title: String?): Ui.Pane {
        if (title != null) { val t = Ui.text(this, title, 14f, Ui.Type.medium, Ui.Skin.ink(.70f)); t.setPadding(Ui.dp(6), 0, 0, 0); to.addView(t, Ui.top(t, 22)) }
        val p = Ui.card(this)
        to.addView(p, Ui.top(p, if (title == null) 14 else 8))
        return p
    }

    private fun add(p: LinearLayout, v: View, m: Int) { p.addView(v, Ui.top(v, m)) }
    private fun small(p: LinearLayout, s: String, m: Int) { add(p, Ui.text(this, s, 14f, Ui.Type.medium, Ui.Skin.ink(.74f)), m) }
    private fun chips(vararg v: View): LinearLayout { val r = Ui.row(this); for (i in v.indices) { val q = Ui.lp(-2, -2, 0f); if (i > 0) q.leftMargin = Ui.dp(8); r.addView(v[i], q) }; return r }

    private fun settings(): View {
        val pg = Ui.Page(this)
        pg.isVerticalScrollBarEnabled = false
        val c = Ui.col(this)
        c.setPadding(Ui.dp(20), Math.max(Ui.dp(14), Ui.dp(64) - bar()), Ui.dp(20), Ui.dp(124))
        pg.addView(c)
        c.addView(Ui.text(this, "Settings", 34f, Ui.Type.bold, 0xFFFFFFFF.toInt()))

        themes(c)
        var p = pane(c, "Always-on")
        add(p, toggle(this, "Match room light", null, P.b(P.AUTODIM, true)) { v -> P.set(P.AUTODIM, v) }, 0)
        add(p, toggle(this, "Only while charging", null, P.b(P.CHARGE_ONLY, false)) { v -> P.set(P.CHARGE_ONLY, v) }, 10)
        add(p, toggle(this, "Quiet hours", null, P.b(P.NIGHT, false)) { v -> P.set(P.NIGHT, v); h.postDelayed({ if (page == 2) refill() }, 420) }, 10)
        if (P.b(P.NIGHT, false)) add(p, chips(Ui.chip(this, "From " + hm(P.i(P.NIGHT_FROM, 1410)), false) { clock(P.NIGHT_FROM, 1410) }, Ui.chip(this, "To " + hm(P.i(P.NIGHT_TO, 360)), false) { clock(P.NIGHT_TO, 360) }), 10)

        p = pane(c, "Timing")
        small(p, "Turn screen off after", 0)
        val tm = intArrayOf(0, 10, 30, 60, 180)
        var now = 0
        for (i in tm.indices) if (tm[i] == P.i(P.TIMER, 0)) now = i
        add(p, Ui.Seg(this, arrayOf("Never", "10 m", "30 m", "1 h", "3 h"), now) { v -> P.set(P.TIMER, tm[v]) }, 8)
        small(p, "Power key", 18)
        add(p, Ui.Seg(this, arrayOf("Lights the screen", "Turns it off"), P.i(P.POWER, 0)) { v -> P.set(P.POWER, v) }, 8)

        p = pane(c, "Auto-change")
        auto(p)

        icons(c)

        p = pane(c, "Wallpaper")
        val still = chips(Ui.chip(this, "Set a still lock photo", false) { Use(this, root, looks[at].copy()).photo() })
        add(p, still, 0)
        small(p, "For phones that refuse a live lock screen", 6)

        p = pane(c, "Opening")
        add(p, toggle(this, "Play when the app opens", null, P.b(P.INTRO, true)) { v -> P.set(P.INTRO, v) }, 0)
        val own = !P.s(P.INTRO_PHOTO, "").isEmpty()
        val pick = Ui.chip(this, if (own) "Change photo" else "Use my photo", false) { photo(1, 2) }
        val play = Ui.chip(this, "Play", false) { replay() }
        add(p, if (own) chips(pick, play, Ui.chip(this, "Remove", false) { P.set(P.INTRO_PHOTO, ""); refill() }) else chips(pick, play), 12)

        if (BuildConfig.PLAY) {
            p = pane(c, "Bloom Pro")
            val have = P.b(P.PRO, false)
            small(p, if (have) "Yours. Thank you for supporting Bloom." else "${Catalog.pro().size} extra wallpapers, paid once. Everything else is free.", 0)
            if (!have) add(p, chips(Ui.chip(this, "See Bloom Pro", false) { use = Use(this, root, looks[at].copy()).offer { refill(); show(false, false) } }), 12)
        }

        p = pane(c, "Bloom Walls " + BuildConfig.VERSION_NAME)
        small(p, "No ads, no account. " + (if (BuildConfig.PLAY) "Your photos never leave your phone." else "Bloom goes online only to look for a new version.") + " Always-on rests at 15% battery and uses more on LCD screens.", 0)
        if (!BuildConfig.PLAY) add(p, toggle(this, "Tell me about new versions", null, P.b(P.UPDATES, true)) { v -> P.set(P.UPDATES, v); Update.schedule(this) }, 14)
        if (!BuildConfig.PLAY) add(p, chips(Ui.chip(this, "Check for updates", false) { Update.check { ok ->
            if (isDestroyed) return@check
            if (ok && Update.waiting() != null) news(true)
            else Toast.makeText(this, if (ok) "You have the newest version" else "Could not reach GitHub", Toast.LENGTH_SHORT).show()
        } }), 12)
        add(p, chips(Ui.chip(this, "Credits", false) { credits() }, Ui.chip(this, "Copy report", false) { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Bloom", Setup.report(this))); Toast.makeText(this, "Report copied", Toast.LENGTH_SHORT).show() }), 14)
        return pg
    }

    /** The app's icon on the home screen. */
    private fun icons(c: LinearLayout) {
        val p = pane(c, "App icon")
        val r = Ui.row(this)
        val now = Icons.now()
        for (i in Icons.ART.indices) {
            val one = Ui.col(this)
            one.setGravity(Gravity.CENTER_HORIZONTAL)
            val f = FrameLayout(this)
            if (i == now) { val g = GradientDrawable(); g.setCornerRadius(Ui.dp(21).toFloat()); g.setStroke(Ui.dp(2.4f), 0xFFFFFFFF.toInt()); f.background = g }
            val v = ImageView(this)
            v.setImageResource(Icons.ART[i])
            Ui.round(v, 16f)
            val z = FrameLayout.LayoutParams(Ui.dp(56), Ui.dp(56), Gravity.CENTER)
            f.addView(v, z)
            one.addView(f, Ui.lp(Ui.dp(66), Ui.dp(66), 0f))
            val t = Ui.text(this, Icons.NAMES[i], 13f, if (i == now) Ui.Type.bold else Ui.Type.medium, if (i == now) 0xFFFFFFFF.toInt() else Ui.Skin.ink(.78f))
            val q = Ui.lp(-2, -2, 0f); q.topMargin = Ui.dp(6)
            one.addView(t, q)
            one.contentDescription = Icons.NAMES[i] + " icon"; one.isSelected = i == now
            one.setOnClickListener { x -> if (Icons.now() == i) return@setOnClickListener; Ui.tap(x); P.set(P.ICON, i); refill(); Toast.makeText(this, "Your new icon appears when you leave Bloom", Toast.LENGTH_SHORT).show() }
            Ui.squish(one)
            r.addView(one, Ui.lp(0, -2, 1f))
        }
        add(p, r, 0)
    }

    /** The app's look: colours and props behind the glass. The wallpaper itself never changes. */
    private fun themes(c: LinearLayout) {
        val p = pane(c, "Theme")
        p.setPadding(0, Ui.dp(16), 0, Ui.dp(14))
        val s = HorizontalScrollView(this)
        s.isHorizontalScrollBarEnabled = false; s.isHorizontalFadingEdgeEnabled = true; s.setFadingEdgeLength(Ui.dp(22))
        s.setPadding(Ui.dp(16), 0, Ui.dp(6), 0)
        val r = Ui.row(this)
        val now = Theme.id()
        for (i in Theme.ALL.indices) {
            val one = Ui.col(this)
            one.setGravity(Gravity.CENTER_HORIZONTAL)
            one.addView(Theme.Chip(this, i, i == now, if (i == 0) pics.get("#wall") else null), Ui.lp(Ui.dp(76), Ui.dp(104), 0f))
            val t = Ui.text(this, Theme.ALL[i].name, 13.5f, if (i == now) Ui.Type.bold else Ui.Type.medium, if (i == now) 0xFFFFFFFF.toInt() else Ui.Skin.ink(.78f))
            var q = Ui.lp(-2, -2, 0f); q.topMargin = Ui.dp(8)
            one.addView(t, q)
            one.contentDescription = Theme.ALL[i].name + " theme"; one.isSelected = i == now
            one.setOnClickListener { v -> if (Theme.id() == i) return@setOnClickListener; Ui.tap(v); P.set(P.THEME, i); themeX = s.scrollX; show(false, false) }
            Ui.squish(one)
            q = Ui.lp(-2, -2, 0f); q.rightMargin = Ui.dp(10)
            r.addView(one, q)
        }
        s.addView(r)
        p.addView(s)
        s.post { s.scrollTo(themeX, 0) }
    }
    private var themeX = 0
    private var themed = -1
    private var roomy: Boolean? = null

    private fun clock(key: String, d: Int) { val m = P.i(key, d); TimePickerDialog(this, { _, a, b -> P.set(key, a * 60 + b); refill() }, m / 60, m % 60, android.text.format.DateFormat.is24HourFormat(this)).show() }

    private fun credits() {
        val c = Ui.col(this)
        c.setPadding(Ui.dp(22), Ui.dp(8), Ui.dp(22), Ui.dp(8))
        try {
            val a = JSONArray(Catalog.read(this, "credits.json"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val t = Ui.text(this, o.optString("title") + "\n" + o.optString("by") + ", " + o.optString("licence"), 13.5f, Ui.Type.medium, Ui.Skin.ink(.9f))
                val u = o.optString("page")
                t.setPadding(0, Ui.dp(9), 0, Ui.dp(9))
                t.setOnClickListener { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } catch (ignored: RuntimeException) { } }
                c.addView(t)
            }
        } catch (e: IOException) { android.util.Log.w("Bloom", "credits", e) }
        catch (e: JSONException) { android.util.Log.w("Bloom", "credits", e) }
        val s = ScrollView(this)
        s.addView(c)
        AlertDialog.Builder(this).setTitle("Photos, fonts and tools").setView(s).setPositiveButton("Close", null).show()
    }

    companion object {
        const val PAGE = "page"
        private const val BROWSE = 3
        private const val ALL = "All"
        private const val FAVOURITES = "Favourites"
        private const val NEW = "New"

        @Suppress("DEPRECATION")
        fun edge(a: Activity) {
            val w = a.window
            w.statusBarColor = 0; w.navigationBarColor = 0
            if (Build.VERSION.SDK_INT >= 29) { w.isNavigationBarContrastEnforced = false }
            if (Build.VERSION.SDK_INT >= 28) { val p = w.attributes; p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES; w.attributes = p }
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }

        private fun fit(i: ImageView) {
            val d = i.drawable
            if (d == null || d.intrinsicWidth <= 0 || i.width == 0) return
            val w = d.intrinsicWidth.toFloat()
            val z = Math.max(i.width / w, i.height / d.intrinsicHeight.toFloat())
            val m = Matrix()
            m.setScale(z, z)
            m.postTranslate((i.width - w * z) / 2, 0f)
            i.imageMatrix = m
        }

        fun toggle(c: Context, s: String, why: String?, on: Boolean, cb: Ui.OnBool): View {
            val r = Ui.row(c)
            val t = Ui.col(c)
            t.addView(Ui.text(c, s, 16.5f, Ui.Type.medium, Ui.Skin.s.ink))
            if (why != null) { val w = Ui.text(c, why, 13f, Ui.Type.medium, Ui.Skin.ink(.70f)); t.addView(w, Ui.top(w, 3)) }
            r.addView(t, Ui.lp(0, -2, 1f))
            val g = Ui.Toggle(c, on, false, s, cb)
            val p = Ui.lp(-2, -2, 0f)
            p.leftMargin = Ui.dp(14)
            r.addView(g, p)
            r.setOnClickListener { g.performClick() }
            return r
        }

        private fun hm(m: Int): String = String.format(Locale.US, "%02d:%02d", m / 60, m % 60)
    }
}
