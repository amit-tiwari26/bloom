package app.bloom.walls

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.io.File

/** Debug builds only: renders each design to a file for the gallery cards. */
class Shots : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val r = goAsync()
        Thread {
            ClockArt.frozen = 1795846140000L
            if (i.getBooleanExtra("wide", false)) ClockArt.widest.set(true)
            val d = File(c.getExternalFilesDir(null), "shots"); d.mkdirs()
            for (k in Catalog.all()) for (s in 0 until 3) { val b = Painter.still(c, k.look, s, 540, if (s == 1) 1080 else 1200, 0f, 0f, true); if (b != null) Catalog.write(b, File(d, k.look.id + "_" + s + ".webp"), 90) }
            for (l in Catalog.mine()) { val b = Painter.still(c, l, 1, 540, 1080, 0f, 0f, true); if (b != null) Catalog.write(b, File(d, l.id + "_1.webp"), 90) }
            ClockArt.frozen = 0
            android.util.Log.i("Bloom", "shots done")
            r.finish()
        }.start()
    }
}
