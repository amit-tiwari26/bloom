package app.bloom.walls

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** The app's own icon on the home screen, one of four. */
object Icons {
    val NAMES = arrayOf("Flower", "Drop", "Letter B", "Ring")
    val ART = intArrayOf(R.drawable.icon_0, R.drawable.icon_1, R.drawable.icon_2, R.drawable.icon_3)
    /** The first keeps the name the app always had, so an icon already on a home screen stays where it is. */
    private val DOOR = arrayOf("MainActivity", "IconDrop", "IconB", "IconRing")

    /** The phone's own wallpaper screen is open and will come back here. */
    var away = false

    fun now(): Int = Math.max(0, Math.min(DOOR.size - 1, P.i(P.ICON, 0)))

    private fun door(c: Context, i: Int): ComponentName = ComponentName(c, "app.bloom.walls." + DOOR[i])

    private fun open(c: Context, i: Int): Boolean {
        val s = c.packageManager.getComponentEnabledSetting(door(c, i))
        return if (s == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) i == 0 else s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }

    /** The new one is put up before the old one is taken down, so the app is never without an icon. */
    private fun apply(c: Context) {
        val k = now()
        try {
            if (!open(c, k)) c.packageManager.setComponentEnabledSetting(door(c, k), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            for (i in DOOR.indices) if (i != k && open(c, i)) c.packageManager.setComponentEnabledSetting(door(c, i), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        } catch (e: RuntimeException) { android.util.Log.w("Bloom", "icon", e) }
    }

    /** Android closes an app whose icon is swapped while it is open. So the swap waits until the user has left it. */
    fun watch(a: Application) {
        val h = Handler(Looper.getMainLooper())
        a.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var up = 0
            private val swap = Runnable { if (up == 0) Icons.apply(a) }
            override fun onActivityStarted(x: Activity) { up++; away = false; h.removeCallbacks(swap) }
            override fun onActivityStopped(x: Activity) { up--; if (up == 0 && !away && x is MainActivity && !x.isChangingConfigurations) h.postDelayed(swap, 500) }
            override fun onActivityCreated(x: Activity, b: Bundle?) { }
            override fun onActivityResumed(x: Activity) { }
            override fun onActivityPaused(x: Activity) { }
            override fun onActivitySaveInstanceState(x: Activity, b: Bundle) { }
            override fun onActivityDestroyed(x: Activity) { }
        })
    }
}
