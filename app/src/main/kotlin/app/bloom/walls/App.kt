package app.bloom.walls

import android.app.Application
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        P.init(this)
        Ui.init(this)
        Catalog.init(this)
        Catalog.mend()
        Thread({ Catalog.sweep(this) }, "bloom-sweep").start()
        Icons.watch(this)
    }

    companion object {
        /** Debug builds can pretend to be a phone that refuses to open apps while its screen is off. */
        fun simulateBlock(): Boolean = BuildConfig.DEBUG && P.b("simBlock", false)
        /** ...or like one that opens them behind the lock screen, where nobody sees them. */
        fun simulateHidden(): Boolean = BuildConfig.DEBUG && P.b("simHide", false)
        fun log(s: String) { if (BuildConfig.DEBUG) android.util.Log.i("BLOOM", s) }

        /** Keeps the last few results on the phone, for the report a user can choose to copy. Nothing is sent. */
        fun note(s: String) {
            log(s)
            val old = P.s(P.NOTES, "").split("\n")
            val b = StringBuilder(SimpleDateFormat("d MMM HH:mm:ss", Locale.ENGLISH).format(Date())).append("  ").append(s)
            var i = 0
            while (i < old.size && i < 14) { if (!old[i].isEmpty()) b.append('\n').append(old[i]); i++ }
            P.set(P.NOTES, b.toString())
        }
    }
}
