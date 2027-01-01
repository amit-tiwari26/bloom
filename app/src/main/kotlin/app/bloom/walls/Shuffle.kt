package app.bloom.walls

import android.content.Context
import android.os.PowerManager

/** Changes the wallpaper by itself. It does so while the screen is dark, so the new one is simply there. */
object Shuffle {
    const val OFF = 0
    const val UNLOCK = 1
    const val HOUR = 2
    /** Unlocked since the last change. Lighting the screen only to read the time does not use a wallpaper up. */
    private var opened = true
    private var closed = -9999L

    fun on(): Boolean = P.i(P.AUTO, OFF) > OFF

    fun set(c: Context, mode: Int) {
        P.set(P.AUTO, mode)
        P.set(P.AUTO_AT, minute())
        opened = true
        Keeper.sync(c)
    }

    fun opened() { opened = true }

    /** The screen has just gone off. Asked by the wallpaper and by always-on, whichever hears of it first. */
    fun dark(c: Context) {
        if (P.i(P.AUTO, OFF) != UNLOCK) { due(c); return }
        val v = AodActivity.current
        val now = android.os.SystemClock.elapsedRealtime()
        // Power pressed on always-on only closes it. The second listener hears of the same press a moment later.
        if (v != null && !v.preview) { closed = now; return }
        if (!opened || now - closed < 2000 || !BloomWallpaper.active(c)) return
        opened = false
        next(c)
    }

    /** An hour, or a day, has gone by. */
    fun due(c: Context) {
        val m = P.i(P.AUTO, OFF)
        if (m < HOUR) return
        val now = minute()
        val last = P.i(P.AUTO_AT, 0)
        if ((if (m == HOUR) now - last >= 60 else day(now) != day(last)) && BloomWallpaper.active(c)) next(c)
    }

    /** The same, but never in front of the user's eyes. */
    @JvmStatic fun quiet(c: Context) {
        if (P.i(P.AUTO, OFF) < HOUR) return
        val v = AodActivity.current
        if (v != null && !v.preview || !(c.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive) due(c)
    }

    private fun minute(): Int = (System.currentTimeMillis() / 60_000).toInt()
    private fun day(min: Int): Int = (min + java.util.TimeZone.getDefault().getOffset(min * 60_000L) / 60_000) / 1440

    /** 0 all, 1 favourites, 2 the user's own. */
    fun pool(from: Int): List<Look> {
        val l = ArrayList<Look>()
        if (from == 2) return Catalog.mine().filter { !Catalog.locked(it) }
        val f: Set<String>? = if (from == 1) Catalog.favs() else null
        for (i in Catalog.all()) if (f == null || f.contains(i.look.id)) if (!Catalog.locked(i.look)) l.add(i.look)
        return l
    }

    /** Like a pack of cards: every wallpaper has its turn before one comes again. */
    fun next(c: Context) {
        P.set(P.AUTO_AT, minute())
        var l = pool(P.i(P.AUTO_FROM, 0))
        if (l.isEmpty()) l = pool(0)
        val ids = ArrayList<String>()
        for (x in l) ids.add(x.id)
        val now = P.look().id
        val bag = ArrayList(P.s(P.AUTO_BAG, "").split("\n"))
        bag.retainAll(ids); bag.remove(now)
        if (bag.isEmpty()) { bag.addAll(ids); bag.remove(now); bag.shuffle() }
        if (bag.isEmpty()) return
        val id = bag.removeAt(0)
        P.set(P.AUTO_BAG, android.text.TextUtils.join("\n", bag))
        P.set(P.LOOK, l[ids.indexOf(id)].json())
        App.log("auto-change to $id")
        BloomWallpaper.changed(P.i(P.AUTO, OFF) != UNLOCK)
        AodActivity.fresh()
    }
}
