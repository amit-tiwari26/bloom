package app.bloom.walls

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Picks one photo, or one for each scene, frames it and builds its depth. Hands back the new photo ids in "packs". */
class Photo : Activity() {
    companion object {
        const val COUNT = "count"
        const val PACKS = "packs"
        private val WHERE = arrayOf("Always-on", "Lock screen", "Home screen")

        /** A 4K photo is read whole; phones with little memory for each app take it a little smaller. */
        private fun edge(): Float = if (Runtime.getRuntime().maxMemory() >= (192L shl 20)) 4096f else 3000f

        @Suppress("DEPRECATION")
        fun load(c: Context, u: Uri): Bitmap? {
            try {
                if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, u)) { d, i, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val k = edge() / Math.max(i.size.width, i.size.height)
                    if (k < 1) d.setTargetSize(Math.max(1, Math.round(i.size.width * k)), Math.max(1, Math.round(i.size.height * k)))
                }.copy(Bitmap.Config.ARGB_8888, false)
                val o = BitmapFactory.Options()
                o.inJustDecodeBounds = true
                c.contentResolver.openInputStream(u).use { s -> BitmapFactory.decodeStream(s, null, o) }
                o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.max(o.outWidth, o.outHeight) / 2400)))
                o.inJustDecodeBounds = false
                val b: Bitmap? = c.contentResolver.openInputStream(u).use { s -> BitmapFactory.decodeStream(s, null, o) }
                var deg = 0
                if (Build.VERSION.SDK_INT >= 24) c.contentResolver.openInputStream(u).use { s ->
                    val e = ExifInterface(s!!).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
                    deg = if (e == 6) 90 else if (e == 3) 180 else if (e == 8) 270 else 0
                }
                if (b == null || deg == 0) return b
                val m = Matrix(); m.postRotate(deg.toFloat())
                return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
            } catch (e: Exception) { android.util.Log.w("Bloom", "photo", e); return null }
            catch (e: OutOfMemoryError) { android.util.Log.w("Bloom", "photo", e); return null }
        }
    }

    private var count = 0
    private val packs = ArrayList<String>()
    private lateinit var frame: Frame
    private lateinit var root: FrameLayout
    private lateinit var title: TextView
    private lateinit var note: TextView
    private lateinit var bar: LinearLayout
    private lateinit var busy: View
    private var cutter: Cutter? = null
    @Volatile private var gone = false
    private var working = false
    private val h = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        count = intent.getIntExtra(COUNT, 1)
        root = FrameLayout(this)
        root.addView(Glass.Wall(this), FrameLayout.LayoutParams(-1, -1))
        frame = Frame(this)
        root.addView(frame, FrameLayout.LayoutParams(-1, -1))
        val top = Ui.col(this)
        title = Ui.text(this, "", 21f, Ui.Type.bold, 0xFFFFFFFF.toInt())
        title.setShadowLayer(14f, 0f, 1f, 0xAA000000.toInt())
        note = Ui.text(this, "Pinch and drag. Leave room above for the clock.", 14.5f, Ui.Type.medium, 0xE6FFFFFF.toInt())
        note.setShadowLayer(14f, 0f, 1f, 0xCC000000.toInt())
        top.addView(title)
        top.addView(note, Ui.top(note, 6))
        top.setPadding(Ui.dp(24f), Ui.dp(56f), Ui.dp(24f), 0)
        root.addView(top, FrameLayout.LayoutParams(-1, -2))
        bar = Ui.row(this)
        bar.addView(Ui.button(this, "Another photo", false, Runnable { pick() }), Ui.lp(0, -2, 1f))
        val go = Ui.button(this, "Done", true, Runnable { build() })
        val p = Ui.lp(0, -2, 1f)
        p.leftMargin = Ui.dp(12f)
        bar.addView(go, p)
        val q = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
        q.setMargins(Ui.dp(20f), 0, Ui.dp(20f), Ui.dp(44f))
        root.addView(bar, q)
        busy = Pulse(this)
        busy.visibility = View.GONE
        root.addView(busy, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        MainActivity.edge(this)
        titles()
        val u = intent.data
        if (u != null) open(u) else if (b == null) pick()
    }

    private fun titles() { title.text = if (count == 1) "Frame your photo" else (packs.size + 1).toString() + " of 3: " + WHERE[Math.min(2, packs.size)] }

    @Suppress("DEPRECATION")
    private fun pick() {
        if (working) return
        val i = if (Build.VERSION.SDK_INT >= 33) Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*") else Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        try { startActivityForResult(i, 1) }
        catch (e: RuntimeException) { try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 1) } catch (x: RuntimeException) { finish() } }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(r: Int, res: Int, d: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(r, res, d)
        val u = d?.data
        if (res != RESULT_OK || u == null) { if (frame.src == null) finish(); return }
        open(u)
    }

    /** The picture shown now, so that moving it later starts from the same one. */
    private var uri: Uri? = null

    private fun open(u: Uri) {
        uri = u
        Thread {
            val b = load(this, u)
            h.post { if (gone) return@post; if (b == null) note.text = "This photo could not be opened. Try another one." else frame.set(b) }
        }.start()
    }

    private fun build() {
        if (frame.src == null || working) return
        working = true
        val shot: Bitmap
        try { shot = frame.crop() } catch (e: OutOfMemoryError) { working = false; note.text = "Not enough free memory. Close some apps and try again."; return }
        bar.visibility = View.GONE
        busy.visibility = View.VISIBLE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        title.text = "Building depth"
        note.text = "Finding the subject…"
        cutter?.close()
        val cut = Cutter(this)
        cutter = cut
        val small = Bitmap.createScaledBitmap(shot, 720, 1440, true)
        cut.run(small, { s -> note.text = s }, { mask, problem ->
            if (problem != null) App.note("cutout: " + problem)
            note.text = "Measuring how far everything is…"
            Thread {
                val id = "u_" + java.lang.Long.toString(System.currentTimeMillis(), 36)
                var ok = false
                try {
                    val d = Layers.depth(applicationContext, shot)
                    if (d == null) App.note("depth model did not run on this phone")
                    h.post { if (!gone) note.text = "Painting the scene behind…" }
                    val m = if (mask != null) Layers.scale(mask, 720, 1440, 1, Layers.MW, Layers.MH) else if (d != null) Layers.byDepth(shot, d, -1f) else FloatArray(Layers.MW * Layers.MH)
                    ok = Layers.write(applicationContext, id, shot, m, d ?: Layers.flat())
                } catch (e: Throwable) { android.util.Log.w("Bloom", "layers failed", e) }
                val good = ok
                h.post { done(if (good) id else null) }
            }.start()
        })
    }

    private fun done(id: String?) {
        if (gone) return
        working = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        busy.visibility = View.GONE
        bar.visibility = View.VISIBLE
        if (id == null) { titles(); note.text = "This photo could not be processed. Try a smaller one."; return }
        packs.add(id)
        if (packs.size < count) { titles(); note.text = "Now the next scene."; frame.set(null); pick(); return }
        setResult(RESULT_OK, Intent().putStringArrayListExtra(PACKS, packs).setData(uri))
        finish()
    }

    override fun onDestroy() { gone = true; cutter?.close(); Thread { Layers.close() }.start(); super.onDestroy() }

    /** The photo behind a phone-shaped window. It may be pulled down to leave room above; that room is filled softly. */
    @SuppressLint("ViewConstructor")
    class Frame(c: Context) : View(c) {
        var src: Bitmap? = null
        private var s = 0f
        private var x = 0f
        private var y = 0f
        private var lx = 0f
        private var ly = 0f
        private val z = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                var k = d.scaleFactor; val n = Math.max(min(), Math.min(min() * 6, s * k))
                k = n / s; s = n
                x = d.focusX - (d.focusX - x) * k; y = d.focusY - (d.focusY - y) * k
                fit()
                return true
            }
        })

        private fun min(): Float { val b = src; return if (b == null) 1f else Math.max(width / b.width.toFloat(), height * .55f / b.height) }

        fun set(b: Bitmap?) {
            src = b
            if (b != null && width > 0) { s = Math.max(width / b.width.toFloat(), height * .8f / b.height); x = (width - b.width * s) / 2; y = height - b.height * s; fit() }
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) { set(src) }

        private fun fit() {
            val b = src ?: return
            val w = b.width * s; val h = b.height * s
            x = Math.min(0f, Math.max(width - w, x))
            y = Math.min(height * .4f, Math.max(height - h, y))
            if (y + h < height) y = height - h
            invalidate()
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (src == null) return true
            z.onTouchEvent(e)
            var fx = 0f; var fy = 0f
            var n = e.pointerCount; val up = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1
            for (i in 0 until n) if (i != up) { fx += e.getX(i); fy += e.getY(i) }
            n -= if (up >= 0) 1 else 0; fx /= n; fy /= n
            if (e.actionMasked == MotionEvent.ACTION_MOVE) { x += fx - lx; y += fy - ly; fit() }
            lx = fx; ly = fy
            return true
        }

        override fun onDraw(c: Canvas) { src?.let { Framing.paint(c, it, x, y, s, width.toFloat(), height.toFloat()) } }

        /** What the window shows, one to two. The centre of a taller screen's crop keeps its width. */
        fun crop(): Bitmap {
            val b = Bitmap.createBitmap(Layers.W, Layers.H, Bitmap.Config.ARGB_8888)
            val k = Math.max(Layers.W / width.toFloat(), Layers.H / height.toFloat())
            val c = Canvas(b)
            c.translate((Layers.W - width * k) / 2, 0f)
            Framing.paint(c, src!!, x * k, y * k + (Layers.H - height * k) / 2, s * k, width * k, Layers.H.toFloat())
            return b
        }
    }

    /** Rings that open slowly while the phone works. */
    class Pulse(c: Context) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        init { isClickable = true }
        override fun onDraw(c: Canvas) {
            c.drawColor(0x99060409.toInt())
            val t = System.currentTimeMillis() % 2600 / 2600f; val x = width / 2f; val y = height * .55f
            p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(2f).toFloat()
            for (i in 0 until 3) { val k = (t + i / 3f) % 1; p.color = Ui.Pen.alpha(Ui.Skin.s.accent, (1 - k) * .9f); c.drawCircle(x, y, Ui.dp(14f) + k * Ui.dp(84f), p) }
            p.style = Paint.Style.FILL; p.color = 0xFFFFFFFF.toInt(); c.drawCircle(x, y, Ui.dp(7f).toFloat(), p)
            if (visibility == VISIBLE) postInvalidateOnAnimation()
        }
    }
}
