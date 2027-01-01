package app.bloom.walls

import android.app.KeyguardManager
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

/** The live wallpaper: the lock scene while the phone is locked, the home scene once it is open, and the move between them. */
class BloomWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = Scene()

    @Suppress("DEPRECATION")
    private inner class Scene : Engine() {
        private lateinit var stage: Stage
        private lateinit var km: KeyguardManager
        private lateinit var pm: PowerManager
        private var registered = false
        private var fixed = false
        private var colors: WallpaperColors? = null
        private val h = Handler(Looper.getMainLooper())

        private val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val a = i.action.toString()
                when (a) {
                    // The next time the screen lights, the scene opens up from the dark one.
                    Intent.ACTION_SCREEN_OFF -> { if (!isPreview) Shuffle.dark(c); stage.scene(if (AodService.willShow(c)) Look.AOD else Look.LOCK, false); stage.paint() }
                    Intent.ACTION_USER_PRESENT -> { Shuffle.opened(); stage.scene(Look.HOME, !AodActivity.handed()) }
                    Intent.ACTION_SCREEN_ON -> { settle(true); if (!isPreview) Shuffle.due(c) }
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> saver()
                    else -> { stage.refresh(); if (!isPreview) Shuffle.quiet(c) }
                }
            }
        }

        override fun onCreate(sh: SurfaceHolder) {
            super.onCreate(sh)
            sh.setFormat(PixelFormat.RGBA_8888)
            setOffsetNotificationsEnabled(true)
            km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            stage = Stage(this@BloomWallpaper)
            stage.calm = true
            size()
            stage.scene(if (isPreview || !km.isKeyguardLocked) Look.HOME else Look.LOCK, false)
            all.add(this)
            val f = IntentFilter(Intent.ACTION_SCREEN_OFF)
            for (s in arrayOf(Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT, Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)) f.addAction(s)
            registerReceiver(rx, f)
            registered = true
            reload(true)
        }

        private fun size() {
            val m = android.util.DisplayMetrics()
            (getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.getRealMetrics(m)
            val k = Live.Surf.scale(Math.min(m.widthPixels, m.heightPixels))
            try { if (k < 1) surfaceHolder.setFixedSize(Math.round(m.widthPixels * k), Math.round(m.heightPixels * k)) else if (fixed) surfaceHolder.setSizeFromLayout(); fixed = k < 1 } catch (ignored: RuntimeException) { }
        }

        override fun onDesiredSizeChanged(w: Int, hh: Int) { size() }

        fun reload(tell: Boolean) {
            stage.look(P.look())
            saver()
            colors = null
            if (tell && Build.VERSION.SDK_INT >= 27) h.post { notifyColorsChanged() }
        }

        private fun saver() { stage.still(pm.isPowerSaveMode) }

        fun settle(animate: Boolean) {
            if (isPreview) return
            stage.scene(if (!pm.isInteractive || AodService.busy()) Look.AOD else if (km.isKeyguardLocked) Look.LOCK else Look.HOME, animate && !AodActivity.handed())
        }

        override fun onCommand(a: String?, x: Int, y: Int, z: Int, e: Bundle?, r: Boolean): Bundle? {
            if ("android.wallpaper.keyguardgoingaway" == a) stage.scene(Look.HOME, !AodActivity.handed())
            else if ("android.wallpaper.wakingup" == a) settle(true)
            return super.onCommand(a, x, y, z, e, r)
        }

        override fun onVisibilityChanged(v: Boolean) { if (v) settle(true); stage.visible(v) }
        override fun onOffsetsChanged(x: Float, y: Float, sx: Float, sy: Float, px: Int, py: Int) { if (sx > 0 && sx < 1) stage.page((x - .5f) * .7f) }
        override fun onSurfaceChanged(s: SurfaceHolder, f: Int, w: Int, hh: Int) { super.onSurfaceChanged(s, f, w, hh); stage.attach(s.surface, w, hh) }
        override fun onSurfaceRedrawNeeded(s: SurfaceHolder) { stage.drawNow() }
        override fun onSurfaceDestroyed(s: SurfaceHolder) { stage.detach(); super.onSurfaceDestroyed(s) }

        override fun onComputeColors(): WallpaperColors? {
            if (Build.VERSION.SDK_INT < 27) return null
            if (colors == null) {
                val b = Catalog.thumb(this@BloomWallpaper, P.look().pack[Look.HOME])
                if (b != null) colors = WallpaperColors.fromBitmap(b)
            }
            return colors
        }

        override fun onDestroy() {
            all.remove(this)
            if (registered) { registered = false; unregisterReceiver(rx) }
            stage.close()
            super.onDestroy()
        }
    }

    companion object {
        private val all = ArrayList<Scene>()

        /** The design or a setting changed: every running copy takes it over at once. */
        fun changed() { changed(true) }
        /** Telling the phone about new colours makes it redraw its own menus, so a change at every unlock keeps quiet. */
        fun changed(tell: Boolean) { for (s in all) s.reload(tell) }

        fun settled() { for (s in all) s.settle(true) }

        /** Whether Bloom is the phone's wallpaper now. */
        fun active(c: Context): Boolean {
            try {
                val i = WallpaperManager.getInstance(c).wallpaperInfo
                return i != null && c.packageName == i.packageName
            } catch (e: RuntimeException) { return false }
        }
    }
}
