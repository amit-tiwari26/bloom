package app.bloom.walls

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import org.json.JSONArray
import org.json.JSONException

/** The wallpapers that come with the app, and the ones the user made. */
object Catalog {
    class Item(val look: Look, val cat: String, val fresh: Boolean, val pro: Boolean)

    private var items: ArrayList<Item>? = null

    @Synchronized fun init(c: Context) {
        if (items != null) return
        val l = ArrayList<Item>()
        items = l
        try {
            val a = JSONArray(read(c, "catalog.json"))
            for (i in 0 until a.length()) { val o = a.getJSONObject(i); val k = Look.from(o.toString()); k.live = P.b("live_" + k.id, true); l.add(Item(k, o.optString("cat"), o.optBoolean("new"), o.optBoolean("pro"))) }
        } catch (e: IOException) { android.util.Log.e("Bloom", "catalog", e) }
        catch (e: JSONException) { android.util.Log.e("Bloom", "catalog", e) }
    }

    /** An update can leave out the wallpaper in use. The first one takes its place, so the screen never stays black. */
    fun mend() {
        if (all().isEmpty() || P.s(P.LOOK, "").isEmpty()) return
        val have = LinkedHashSet<String>()
        for (i in all()) have.addAll(i.look.pack)
        for (p in P.look().pack) if (!Pack.mine(p) && !have.contains(p)) { P.set(P.LOOK, first().json()); return }
    }

    fun read(c: Context, name: String): String {
        return c.assets.open(name).use { s ->
            val o = ByteArrayOutputStream()
            val b = ByteArray(16384)
            while (true) { val n = s.read(b); if (n <= 0) break; o.write(b, 0, n) }
            o.toString("UTF-8")
        }
    }

    fun all(): List<Item> = items!!

    /** The wallpapers of Bloom Pro. Only the Google Play build has them closed. */
    fun pro(): List<Look> = all().filter { it.pro }.map { it.look }

    /** Whether a design uses a Pro wallpaper that has not been bought. */
    fun locked(l: Look): Boolean {
        if (!BuildConfig.PLAY || P.b(P.PRO, false)) return false
        for (i in all()) if (i.pro && i.look.pack[Look.HOME] in l.pack) return true
        return false
    }

    /** The effect that belongs to one of our own photos, 0 for any other. */
    fun effect(pack: String): Int { items?.let { for (i in it) if (i.look.pack[Look.HOME] == pack) return i.look.fx }; return 0 }
    fun first(): Look = if (all().isEmpty()) Look() else all()[0].look.copy()
    fun cats(): List<String> { val s = LinkedHashSet<String>(); for (i in all()) s.add(i.cat); return ArrayList(s) }

    fun mine(): MutableList<Look> {
        val l = ArrayList<Look>()
        try { val a = JSONArray(P.s(P.MINE, "[]")); for (i in 0 until a.length()) l.add(Look.from(a.getString(i))) } catch (ignored: JSONException) { }
        return l
    }

    private fun store(l: List<Look>) { val a = JSONArray(); for (x in l) a.put(x.json()); P.set(P.MINE, a.toString()) }

    /** Keeps a design under Create with its picture. Call away from the main thread. */
    fun save(c: Context, l: Look) {
        val b = Painter.still(c, l, Look.HOME, 360, 780, 0f, 0f, true)
        if (b != null) { write(b, File(folder(c, "thumbs"), l.id + ".webp"), 86); b.recycle() }
        synchronized(this) {
            val m = mine()
            for (i in m.size - 1 downTo 0) if (m[i].id == l.id) m.removeAt(i)
            m.add(0, l)
            store(m)
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post { saved?.run() }
    }

    /** Told on the drawing thread of the app once a design has been saved. */
    var saved: Runnable? = null

    @Synchronized fun remove(c: Context, l: Look) {
        val m = mine()
        for (i in m.size - 1 downTo 0) if (m[i].id == l.id) m.removeAt(i)
        store(m)
        File(folder(c, "thumbs"), l.id + ".webp").delete()
        // Photos stay only while some design still uses them.
        val used = linkedSetOf(*P.look().pack)
        used.add(P.s(P.INTRO_PHOTO, ""))
        for (x in m) used.addAll(x.pack)
        for (p in l.pack) if (Pack.mine(p) && !used.contains(p)) { val d = Pack.dir(c, p); val f = d.listFiles(); if (f != null) for (x in f) x.delete(); d.delete() }
    }

    /** Photos that were tried and never kept. A day of grace: one may still be on the workbench. */
    fun sweep(c: Context) {
        val d = File(c.filesDir, "walls").listFiles() ?: return
        val used = linkedSetOf(*P.look().pack)
        used.add(P.s(P.INTRO_PHOTO, ""))
        for (x in mine()) used.addAll(x.pack)
        for (x in d) if (Pack.mine(x.name) && !used.contains(x.name) && System.currentTimeMillis() - x.lastModified() > 86_400_000L) { val f = x.listFiles(); if (f != null) for (y in f) y.delete(); x.delete() }
    }

    // ---------------------------------------------------------------- favourites

    fun favs(): LinkedHashSet<String> { val s = LinkedHashSet(P.s(P.FAVS, "").split("\n")); s.remove(""); return s }
    fun liked(id: String): Boolean = favs().contains(id)
    fun like(id: String, on: Boolean) { val s = favs(); if (on) s.add(id) else s.remove(id); P.set(P.FAVS, android.text.TextUtils.join("\n", s)) }

    fun folder(c: Context, n: String): File { val f = File(c.filesDir, n); f.mkdirs(); return f }

    @Suppress("DEPRECATION")
    fun write(b: Bitmap, f: File, q: Int): Boolean {
        try { return FileOutputStream(f).use { o -> b.compress(Bitmap.CompressFormat.WEBP, q, o) } } catch (e: IOException) { return false }
    }

    /** The card picture of a design. */
    fun card(c: Context, l: Look): Bitmap? {
        val f = File(folder(c, "thumbs"), l.id + ".webp")
        if (f.exists()) return BitmapFactory.decodeFile(f.path)
        try { return c.assets.open("thumbs/" + l.id + ".webp").use { s -> BitmapFactory.decodeStream(s) } } catch (e: IOException) { return thumb(c, l.pack[Look.LOCK]) }
    }

    /** A small version of a photo, with no clock. */
    fun thumb(c: Context, pack: String): Bitmap? {
        val o = BitmapFactory.Options()
        o.inSampleSize = 4; o.inScaled = false
        try { return Pack.open(c, pack, "p").use { s -> BitmapFactory.decodeStream(s, null, o) } } catch (e: IOException) { return null }
        catch (e: RuntimeException) { return null }
    }
}
