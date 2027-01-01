package app.bloom.walls

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import java.util.zip.ZipInputStream

/** Many pictures at once, or a whole ZIP of them: each is framed, given depth and a clock of its own, and kept under Create. */
class Batch : Activity() {
    private lateinit var title: TextView
    private lateinit var note: TextView
    private lateinit var button: TextView
    private lateinit var grid: GridLayout
    @Volatile private var gone = false
    private var made = 0
    private var failed = 0
    private lateinit var maker: Build3D
    private val h = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        maker = Build3D(this) { s -> say(s) }
        val root = FrameLayout(this)
        root.addView(Glass.Wall(this), FrameLayout.LayoutParams(-1, -1))
        val pg = Ui.Page(this)
        val c = Ui.col(this)
        c.setPadding(Ui.dp(16f), Ui.dp(56f), Ui.dp(16f), Ui.dp(130f))
        title = Ui.text(this, "Adding your pictures", 26f, Ui.Type.bold, 0xFFFFFFFF.toInt())
        note = Ui.text(this, "Choose pictures, or a ZIP file full of them.", 15f, Ui.Type.medium, Ui.Skin.ink(.78f))
        c.addView(title)
        c.addView(note, Ui.top(note, 6))
        grid = GridLayout(this)
        grid.columnCount = 3
        c.addView(grid, Ui.top(grid, 16))
        pg.addView(c)
        root.addView(pg, FrameLayout.LayoutParams(-1, -1))
        button = Ui.chip(this, "Stop", true) { finish() }
        button.minHeight = Ui.dp(50f)
        val p = FrameLayout.LayoutParams(-1, Ui.dp(50f), Gravity.BOTTOM)
        p.setMargins(Ui.dp(20f), 0, Ui.dp(20f), Ui.dp(44f))
        root.addView(button, p)
        setContentView(root)
        MainActivity.edge(this)
        if (b == null) pick()
    }

    @Suppress("DEPRECATION")
    private fun pick() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "application/zip", "application/x-zip-compressed")).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        try { startActivityForResult(i, 1) } catch (e: RuntimeException) { finish() }
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onActivityResult(r: Int, res: Int, d: Intent?) {
        super.onActivityResult(r, res, d)
        val l = ArrayList<Uri>()
        if (res == RESULT_OK && d != null) {
            val m = d.clipData
            val one = d.data
            if (m != null) { for (i in 0 until m.itemCount) l.add(m.getItemAt(i).uri) }
            else if (one != null) l.add(one)
        }
        if (l.isEmpty()) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        say("Starting. This takes a few seconds for each picture.")
        Thread({ try { run(l) } finally { Layers.close(); h.post { done() } } }, "bloom-batch").start()
    }

    private fun say(s: String) { h.post { if (!gone) note.text = s } }

    private fun run(l: List<Uri>) {
        for (u in l) {
            if (gone || made >= MAX) return
            val name = name(u)
            val type = contentResolver.getType(u).toString()
            if (type.contains("zip") || name.lowercase(Locale.ROOT).endsWith(".zip")) zip(u)
            else one(Photo.load(this, u), name)
        }
    }

    /** Pictures are read straight out of the archive; nothing from it is unpacked onto the phone. */
    private fun zip(u: Uri) {
        try {
            contentResolver.openInputStream(u).use { s ->
                ZipInputStream(java.io.BufferedInputStream(s, 1 shl 16)).use { z ->
                    val b = ByteArray(1 shl 16)
                    while (true) {
                        val e = z.nextEntry ?: break
                        if (gone || made >= MAX) break
                        val n = e.name
                        val k = n.lowercase(Locale.ROOT)
                        if (e.isDirectory || n.contains("__MACOSX") || !(k.endsWith(".jpg") || k.endsWith(".jpeg") || k.endsWith(".png") || k.endsWith(".webp"))) continue
                        val o = ByteArrayOutputStream(1 shl 22)
                        while (true) {
                            val c = z.read(b)
                            if (c <= 0 || o.size() >= MAX_BYTES) break
                            o.write(b, 0, c)
                        }
                        one(decode(o.toByteArray()), n.substring(n.lastIndexOf('/') + 1))
                    }
                }
            }
        } catch (e: Throwable) {
            if (e !is IOException && e !is RuntimeException && e !is OutOfMemoryError) throw e
            android.util.Log.w("Bloom", "zip", e); failed++
        }
    }

    private fun name(u: Uri): String {
        try {
            contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null).use { c ->
                if (c != null && c.moveToFirst()) { val s: String? = c.getString(0); if (s != null) return s }
            }
        } catch (ignored: RuntimeException) { }
        return ""
    }

    private fun one(src: Bitmap?, file: String) {
        if (src == null) { failed++; return }
        val n = made + failed + 1
        say("Picture $n: finding the subject")
        try {
            val r = maker.make(src, false, null)
            if (gone) return
            if (r == null) { failed++; return }
            val shot = r.shot
            val k = r.mask
            val id = r.id
            val l = style(id, shot, n, (r.cut || crisp(k)) && !scenery(k))
            l.name = title(file)
            shot.recycle()
            Catalog.save(applicationContext, l)
            made++
            val big = Catalog.card(this, l)
            val t = if (big == null) null else Bitmap.createScaledBitmap(big, 270, 270 * big.height / big.width, true)
            h.post { if (!gone) { card(t, l.name); title.text = if (made == 1) "1 added" else "$made added" } }
        } catch (e: Throwable) { android.util.Log.w("Bloom", "batch", e); failed++ }
        // Pictures live outside the normal heap, so the system does not see the need to clear them by itself.
        Runtime.getRuntime().gc()
    }

    /** A different poster for each picture, in its own colours: the first in turn that truly fits it. */
    private fun style(id: String, b: Bitmap, n: Int, sure: Boolean): Look {
        val order = if (sure) intArrayOf(0, 2, 1, 5, 4, 0, 6, 3, 2, 7) else intArrayOf(0, 2, 1, 7, 2, 0, 1)
        val pal = Poster.colours(b)
        var best: Look? = null
        var most = -2f
        for (i in order.indices) {
            val l = Look.of("m_" + id.substring(2))
            l.pack = arrayOf(id, id, id)
            val got = Poster.apply(this, l, order[(n + i) % order.size], pal)
            if (!sure) l.back = 0
            if (got > most) { most = got; best = l }
            if (got > .05f) break
        }
        return best!! // the first one always beats -2
    }

    private fun card(t: Bitmap?, name: String) {
        val i = ImageView(this)
        i.scaleType = ImageView.ScaleType.CENTER_CROP
        i.setImageBitmap(t)
        i.contentDescription = name
        Ui.round(i, 16f)
        val w = (resources.displayMetrics.widthPixels - Ui.dp(32f)) / 3 - Ui.dp(8f)
        val p = GridLayout.LayoutParams()
        p.width = w; p.height = w * 2; p.setMargins(Ui.dp(4f), Ui.dp(4f), Ui.dp(4f), Ui.dp(4f))
        grid.addView(i, p)
        i.alpha = 0f
        i.animate().alpha(1f).setDuration(260).start()
    }

    private fun done() {
        if (gone) return
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        note.text = (if (made == 0) "No picture could be added." else "They are in Create. Open any one to change its clock.") + (if (failed > 0) " " + failed + (if (failed == 1) " file" else " files") + " could not be read." else "")
        button.text = "Done"
    }

    override fun onDestroy() { gone = true; maker.stop = true; super.onDestroy() }

    companion object {
        private const val MAX = 200
        private const val MAX_BYTES = 60 shl 20

        private fun decode(b: ByteArray): Bitmap? {
            val o = BitmapFactory.Options()
            o.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(b, 0, b.size, o)
            if (o.outWidth <= 0) return null
            o.inJustDecodeBounds = false
            while (Math.min(o.outWidth, o.outHeight) / (if (o.inSampleSize < 1) 1 else o.inSampleSize) > 3000) o.inSampleSize = Math.max(1, o.inSampleSize) * 2
            try {
                val p: Bitmap? = BitmapFactory.decodeByteArray(b, 0, b.size, o)
                if (p == null || android.os.Build.VERSION.SDK_INT < 24) return p
                // Cameras save an upright photo lying on its side with a note about it.
                val e = android.media.ExifInterface(java.io.ByteArrayInputStream(b)).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)
                val turn = if (e == 6) 90 else if (e == 3) 180 else if (e == 8) 270 else 0
                if (turn == 0) return p
                val m = android.graphics.Matrix()
                m.postRotate(turn.toFloat())
                val up = Bitmap.createBitmap(p, 0, 0, p.width, p.height, m, true)
                if (up !== p) p.recycle()
                return up
            } catch (e: IOException) { return null }
            catch (e: OutOfMemoryError) { return null }
        }

        /** "goku-powering-up-in-a-burst-4k-ws.jpg" reads better as "Goku Powering Up". */
        fun title(f: String): String {
            val s = f.replace(Regex("\\.[A-Za-z]+$"), "").replace(Regex("[-_][a-z0-9]{2}$"), "").replace(Regex("(?i)\\b(4k|8k|hd|wallpaper)\\b"), " ")
            val b = StringBuilder()
            var n = 0
            for (w in s.split(Regex("[-_\\s]+"))) {
                if (w.isEmpty() || b.length + w.length > 17 && n > 0) { if (n > 0) break; continue }
                if (n++ > 0) b.append(' ')
                b.append(Character.toUpperCase(w[0])).append(w.substring(1))
                if (n == 3) break
            }
            val r = b.toString().replace(Regex("(?i) (in|the|with|a|and|of|over|x|up)$"), "")
            return if (r.isEmpty() || r.matches(Regex("(?i)(img|pxl|dsc|screenshot).*|\\d+.*"))) "My Bloom" else r
        }

        /** Ground, sea or skyline from side to side: the picture itself is the point, so its background stays. */
        private fun scenery(k: FloatArray): Boolean {
            var wide = 0
            var rows = 0
            for (y in 0 until Layers.MH) { var n = 0; for (x in 0 until Layers.MW) if (k[y * Layers.MW + x] > .5f) n++; if (n > Layers.MW / 20) rows++; if (n > Layers.MW * .96f) wide++ }
            return rows < Layers.MH / 6 || wide > rows * .6f
        }

        /** Whether a cutout has a definite edge; a vague one is not put on a new background. */
        private fun crisp(k: FloatArray): Boolean { var mid = 0; var `in` = 0; for (v in k) if (v > .85f) `in`++ else if (v > .12f) mid++; return `in` > k.size * .05f && mid < `in` * .10f }
    }
}
