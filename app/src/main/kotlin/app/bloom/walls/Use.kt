package app.bloom.walls

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast

/** Puts a design on the phone. The small sheet that asks where, and everything after the answer. */
class Use(private val a: Activity, private val root: FrameLayout, private val k: Look) {
    private var sheet: FrameLayout? = null
    private val h = Handler(Looper.getMainLooper())

    fun open(): Boolean = sheet != null

    fun close(): Boolean {
        val f = sheet ?: return false
        sheet = null
        f.getChildAt(0).animate().translationY(Ui.dp(360f).toFloat()).setDuration(240).start()
        f.animate().alpha(0f).setDuration(240).withEndAction { root.removeView(f) }.start()
        return true
    }

    /** Two choices. */
    fun ask(): Use {
        if (shut { ask() }) return this
        val p = Use.open(a, root)
        val f = p.parent as FrameLayout
        sheet = f
        f.setOnClickListener { close() }
        p.addView(Ui.text(a, "Use " + (if (k.name.isEmpty()) "this" else k.name), 22f, Ui.Type.bold, 0xFFFFFFFF.toInt()))
        option(p, "Everywhere", "Always-on, lock and home", true) { everywhere() }
        option(p, "Wallpaper only", "Lock and home", false) { wallpaper(false) }
        return this
    }

    /** A Pro wallpaper opens the offer first, and carries on once it is bought. */
    private fun shut(then: () -> Unit): Boolean { if (!Catalog.locked(k)) return false; offer(then); return true }

    /** What Bloom Pro is, what it costs, and a way back for those who have it. */
    fun offer(then: () -> Unit): Use {
        val l = Catalog.pro()
        val p = Use.open(a, root)
        sheet = p.parent as FrameLayout
        sheet?.setOnClickListener { close() }
        p.addView(Ui.text(a, "Bloom Pro", 22f, Ui.Type.bold, 0xFFFFFFFF.toInt()))
        val t = Ui.text(a, "Opens ${l.size} extra wallpapers: " + l.joinToString(", ") { it.name } + ". You pay once. It is not a subscription, and everything else in Bloom stays free.", 15f, Ui.Type.medium, 0xD9FFFFFF.toInt())
        p.addView(t, Ui.top(t, 8))
        val end = { ok: Boolean, why: String? ->
            if (!a.isDestroyed) { if (why != null) say(why); if (ok) { close(); say("Bloom Pro is yours"); then() } }
        }
        val price = Shop.price()
        choice(a, p, if (price == null) "Get Bloom Pro" else "Get Bloom Pro for $price", "Paid through Google Play", true) { Shop.buy(a, end) }
        choice(a, p, "I already have it", null, false) { Shop.restore(a, end) }
        choice(a, p, "Not now", null, false) { close() }
        return this
    }

    /** Puts Bloom on the phone for auto-change, with the wallpaper it already has. */
    fun begin() { P.set(P.LOOK, k.json()); set(false) }

    /** One wallpaper picked by hand is meant to stay. */
    private fun hold() { if (Shuffle.on()) { Shuffle.set(a, Shuffle.OFF); say("Auto-change is off, so this one stays") } }

    fun everywhere() { if (shut { everywhere() }) return; hold(); P.set(P.LOOK, k.json()); P.set(P.ON, true); AodService.sync(a); set(false) }

    /** With only the home screen wanted, always-on and the lock scene keep the photos they have. */
    fun wallpaper(home: Boolean) {
        if (shut { wallpaper(home) }) return
        hold()
        val l = k.copy()
        l.ob = -1
        if (home && BloomWallpaper.active(a)) {
            val now = P.look()
            l.pack[Look.AOD] = now.pack[Look.AOD]; l.pack[Look.LOCK] = now.pack[Look.LOCK]
            val kept = now.ob >= 0
            l.ob = if (kept) now.ob else now.back; l.o1 = if (kept) now.o1 else now.b1; l.o2 = if (kept) now.o2 else now.b2
        }
        P.set(P.LOOK, l.json())
        set(home)
    }

    private fun option(p: LinearLayout, s: String, why: String?, main: Boolean, r: Runnable) { choice(a, p, s, why, main) { close(); r.run() } }

    private fun say(s: String) { Toast.makeText(a, s, Toast.LENGTH_SHORT).show() }

    /** Own designs are kept under Create, so one in use can always be found again. */
    private fun keep() {
        var own = a is Maker
        for (p in k.pack) own = own or Pack.mine(p)
        if (!own) return
        if (!k.id.startsWith("m_")) { k.id = "m_" + System.currentTimeMillis().toString(36); if (k.name.isEmpty()) k.name = "My Bloom" }
        val l = k.copy()
        Thread { Catalog.save(a.applicationContext, l) }.start()
    }

    /** From Android 14 a lock screen can have a wallpaper of its own, which then has to be asked for again. */
    private fun apart(): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 34) return false
        try {
            val m = WallpaperManager.getInstance(a)
            if (m.getWallpaperId(WallpaperManager.FLAG_LOCK) < 0) return false
            val i = m.getWallpaperInfo(WallpaperManager.FLAG_LOCK)
            return i == null || i.packageName != a.packageName
        } catch (e: RuntimeException) { return false }
    }

    @Suppress("DEPRECATION")
    private fun set(home: Boolean) {
        keep()
        if (BloomWallpaper.active(a) && (home || !apart())) { BloomWallpaper.changed(); finished(a); return }
        if (home) say("If your phone asks, choose Home screen")
        Icons.away = true
        try { a.startActivityForResult(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(a, BloomWallpaper::class.java)), CODE) }
        catch (e: RuntimeException) {
            try { a.startActivityForResult(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER), CODE) }
            catch (x: RuntimeException) { say("No live wallpapers here, so the still photo is set"); photo() }
        }
    }

    fun photo() {
        if (shut { photo() }) return
        val w = a.resources.displayMetrics.widthPixels
        val hh = root.height
        val l = k.copy()
        Thread {
            val b = Painter.still(a.applicationContext, l, Look.LOCK, w, hh, 0f, 0f, false)
            var ok = false
            if (b != null) {
                try { if (android.os.Build.VERSION.SDK_INT >= 24) WallpaperManager.getInstance(a).setBitmap(b, null, true, WallpaperManager.FLAG_LOCK) else WallpaperManager.getInstance(a).setBitmap(b); ok = true }
                catch (e: java.io.IOException) { android.util.Log.w("Bloom", "lock photo", e) }
                catch (e: RuntimeException) { android.util.Log.w("Bloom", "lock photo", e) }
            }
            val y = ok
            h.post { say(if (y) "Lock photo set" else "This phone did not accept the photo") }
        }.start()
    }

    companion object {
        const val CODE = 22

        /** A glass sheet that rises from the bottom. */
        fun open(a: Activity, root: FrameLayout): LinearLayout {
            val f = FrameLayout(a)
            f.setBackgroundColor(0x80000000.toInt())
            f.isClickable = true
            val p = Ui.card(a)
            p.rad = 34f
            p.setPadding(Ui.dp(20f), Ui.dp(22f), Ui.dp(20f), Ui.dp(18f))
            p.isClickable = true
            val q = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
            q.setMargins(Ui.dp(12f), 0, Ui.dp(12f), Ui.dp(28f))
            f.addView(p, q)
            root.addView(f, FrameLayout.LayoutParams(-1, -1))
            f.alpha = 0f
            f.animate().alpha(1f).setDuration(200).start()
            p.translationY = Ui.dp(300f).toFloat()
            p.animate().translationY(0f).setDuration(460).setInterpolator(Ui.EASE).withEndAction { p.invalidate() }.start()
            return p
        }

        fun choice(a: Activity, p: LinearLayout, s: String, why: String?, main: Boolean, r: Runnable) {
            val c = Ui.Pane(a)
            c.rad = 22f; c.main = main; c.clear = !main
            c.minimumHeight = Ui.dp(56f)
            c.gravity = Gravity.CENTER_VERTICAL
            c.setPadding(Ui.dp(18f), Ui.dp(10f), Ui.dp(18f), Ui.dp(10f))
            c.addView(Ui.text(a, s, 16.5f, Ui.Type.bold, if (main) Ui.Skin.s.onAccent else 0xFFFFFFFF.toInt()))
            if (why != null) { val t = Ui.text(a, why, 13f, Ui.Type.medium, if (main) 0xCC0E0B14.toInt() else 0xB8FFFFFF.toInt()); c.addView(t, Ui.top(t, 2)) }
            c.setOnClickListener { v -> Ui.tap(v); r.run() }
            Ui.squish(c)
            p.addView(c, Ui.top(c, if (p.childCount == 1) 18 else 8))
        }

        fun result(a: Activity) { if (BloomWallpaper.active(a)) finished(a) }

        private fun finished(a: Activity) {
            if (P.on() && !Setup.ready(a)) a.startActivity(Intent(a, Home::class.java).putExtra(MainActivity.PAGE, 1).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            else Toast.makeText(a, "Wallpaper is set", Toast.LENGTH_SHORT).show()
            if (a is Maker) a.finish()
        }
    }
}
