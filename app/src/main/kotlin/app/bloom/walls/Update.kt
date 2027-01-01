package app.bloom.walls

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.FrameLayout
import android.widget.LinearLayout
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern

/**
 * Tells the user about a new release. It is the only thing in Bloom that goes online:
 * it asks GitHub for the number of the newest release. The user's browser downloads the file, and Android installs it
 * after checking that it carries the same signature.
 */
class Update : JobService() {
    fun interface Result { fun got(ok: Boolean) }

    override fun onStartJob(p: JobParameters): Boolean {
        check { ok ->
            val v = waiting()
            if (v != null && v != P.s(P.UPDATE_TOLD, "")) { P.set(P.UPDATE_TOLD, v); tell(this, "Bloom $v is available", "Tap to update", true) }
            jobFinished(p, !ok)
        }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean = true

    // ---------------------------------------------------------------- the popup

    class Box(private val a: Activity, private val root: FrameLayout, private val v: String) {
        private var sheet: FrameLayout? = null

        init { first() }

        private fun page(title: String, text: String): LinearLayout {
            if (sheet != null) root.removeView(sheet)
            val p = Use.open(a, root)
            sheet = p.parent as FrameLayout
            p.addView(Ui.text(a, title, 22f, Ui.Type.bold, 0xFFFFFFFF.toInt()))
            val t = Ui.text(a, text, 15f, Ui.Type.medium, 0xD9FFFFFF.toInt())
            p.addView(t, Ui.top(t, 8))
            return p
        }

        private fun first() {
            if (own()) {
                val p = page("Bloom $v is out", "This copy has your own set of wallpapers, so it needs its own new APK. The public one cannot replace it.")
                Use.choice(a, p, "OK", null, true) { later() }
                return
            }
            val p = page("Bloom $v is available", "You have " + BuildConfig.VERSION_NAME + ". Your wallpapers and settings stay.")
            Use.choice(a, p, "Update", "Downloads in your browser, about 70 MB", true) { go() }
            Use.choice(a, p, "What's new", null, false) { web("$HOME/tag/v$v") }
            Use.choice(a, p, "Later", null, false) { later() }
        }

        /** The browser downloads the file and Android installs it. Bloom itself has no right to install apps. */
        private fun go() {
            P.set(P.UPDATE_GO, v)
            if (!web("$HOME/download/v$v/Bloom.apk")) { P.set(P.UPDATE_GO, ""); page("No browser found", "Bloom could not open the download.") }
            else page("Almost done", "When the download is complete, open Bloom.apk and tap Update. If Play Protect asks, tap Scan app.")
            val p = sheet!!.getChildAt(0) as LinearLayout
            Use.choice(a, p, "Download again", null, false) { go() }
            Use.choice(a, p, "Close", null, false) { later() }
        }

        private fun web(u: String): Boolean { try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))); return true } catch (e: RuntimeException) { return false } }

        fun open(): Boolean = sheet != null
        fun back(): Boolean { if (sheet == null) return false; later(); return true }

        /** Asked again the next time the app is opened. A private build waits a day. */
        private fun later() {
            P.set(P.UPDATE_LATER, v + " " + System.currentTimeMillis())
            root.removeView(sheet)
            sheet = null
        }
    }

    companion object {
        const val SHOW = "update"
        private const val HOME = BuildConfig.UPDATES
        private const val CH = "update"
        private const val JOB = 8
        private const val NOTE = 3
        private val TAG = Pattern.compile("/releases/tag/v(\\d+(?:\\.\\d+){1,3})$")
        private val ui = Handler(Looper.getMainLooper())

        // ---------------------------------------------------------------- is there a newer one

        /** A private build brings its own wallpapers, and a public release cannot replace it. */
        private fun own(): Boolean = BuildConfig.VERSION_CODE >= 1000

        fun newer(a: String, b: String): Boolean {
            val dot = Pattern.compile("\\.")
            val x = dot.split(a)
            val y = dot.split(b)
            for (i in 0 until Math.max(x.size, y.size)) {
                val d = (if (i < x.size) Integer.parseInt(x[i]) else 0) - (if (i < y.size) Integer.parseInt(y[i]) else 0)
                if (d != 0) return d > 0
            }
            return false
        }

        /** The version that waits to be installed, or null. */
        fun waiting(): String? {
            if (BuildConfig.PLAY) return null
            val v = P.s(P.UPDATE, "")
            return if (!v.isEmpty() && newer(v, BuildConfig.VERSION_NAME)) v else null
        }

        /** GitHub answers "latest" with a redirect whose address ends in the version. Nothing about the phone or the user is sent. */
        private fun ask(): Boolean {
            var c: HttpURLConnection? = null
            try {
                c = open("$HOME/latest")
                c.instanceFollowRedirects = false
                c.requestMethod = "HEAD"
                c.getResponseCode()
                val to: String? = c.getHeaderField("Location")
                val m = TAG.matcher(to ?: "")
                if (!m.find()) return false
                P.set(P.UPDATE, m.group(1)!!)
                return true
            } catch (e: IOException) { App.log("update check: $e"); return false }
            catch (e: RuntimeException) { App.log("update check: $e"); return false }
            finally { c?.disconnect() }
        }

        private fun open(u: String): HttpURLConnection {
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 12000; c.readTimeout = 20000
            c.setRequestProperty("User-Agent", "Bloom")
            return c
        }

        /** Looks once in the background; done gets false when GitHub could not be reached. */
        fun check(done: Result) { if (!BuildConfig.PLAY) Thread { val ok = ask(); ui.post { done.got(ok) } }.start() }

        // ---------------------------------------------------------------- twice a day, also with the app closed

        @JvmStatic fun schedule(c: Context) {
            val js = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler? ?: return
            try {
                if (BuildConfig.PLAY || !P.b(P.UPDATES, true)) { js.cancel(JOB); return }
                for (j in js.allPendingJobs) if (j.id == JOB) return
                js.schedule(JobInfo.Builder(JOB, ComponentName(c, Update::class.java)).setPeriodic(12 * 3600_000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build())
            } catch (e: RuntimeException) { android.util.Log.w("Bloom", "no update job", e) }
        }

        @Suppress("DEPRECATION")
        private fun tell(c: Context, title: String, text: String, ask: Boolean) {
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CH, "New versions", NotificationManager.IMPORTANCE_HIGH))
            val i = Intent(c, Home::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (ask) i.putExtra(SHOW, true)
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, CH) else Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH)
            nm.notify(NOTE, b.setSmallIcon(R.drawable.ic_bloom).setContentTitle(title).setContentText(text).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, NOTE, i, PendingIntent.FLAG_UPDATE_CURRENT or AodService.immutable())).build())
        }

        /** Android closes an app to replace it, so the new one says that it is ready. */
        @JvmStatic fun replaced(c: Context) {
            if (P.s(P.UPDATE_GO, "").isEmpty()) return
            P.set(P.UPDATE_GO, "")
            tell(c, "Bloom is updated", "Version " + BuildConfig.VERSION_NAME + " is ready. Tap to open.", false)
        }

        /** Shows the popup when there is something to say. Null when there is not. */
        fun show(a: Activity, root: FrameLayout, now: Boolean): Box? {
            val v = waiting() ?: return null
            if (!now) {
                val l = Pattern.compile(" ").split(P.s(P.UPDATE_LATER, ""))
                if (own() && l.size == 2 && l[0] == v && System.currentTimeMillis() - java.lang.Long.parseLong(l[1]) < 24 * 3600_000L) return null
            }
            P.set(P.UPDATE_TOLD, v)
            (a.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTE)
            return Box(a, root, v)
        }
    }
}
