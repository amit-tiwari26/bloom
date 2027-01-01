package app.bloom.walls

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import java.util.Locale

/** The permissions a phone needs before the clock can appear, including each maker's hidden switches. */
object Setup {
    class Step(val title: String, val why: String, val done: Boolean, val needed: Boolean, val go: Runnable)

    fun steps(a: Activity): List<Step> {
        val l = ArrayList<Step>()
        if (Build.VERSION.SDK_INT >= 23)
            l.add(Step("Display over other apps", if (Build.VERSION.SDK_INT >= 33)
                    "Shows the clock when the screen turns off. Switch greyed out? App info → ⋮ → Allow restricted settings."
                    else "Shows the clock when the screen turns off.",
                    AodService.canOverlay(a), true, Runnable { open(a, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg(a)), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) }))
        if (Build.VERSION.SDK_INT >= 33)
            l.add(Step("Notifications", "Keeps the clock running.", notifs(a), true, Runnable {
                if (P.b("askedNotif", false)) open(a, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName))
                else { P.set("askedNotif", true); a.requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1) }
            }))
        if (Build.VERSION.SDK_INT >= 23)
            l.add(Step("Run without battery limits", if (BuildConfig.PLAY) "Stops the phone from closing Bloom overnight. In the list, choose All apps, then Bloom, then Don't optimize." else "Stops the phone from closing Bloom overnight.", unlimited(a), true, Runnable { battery(a) }))
        if (Build.VERSION.SDK_INT >= 34 && !BuildConfig.PLAY && !(a.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).canUseFullScreenIntent())
            l.add(Step("Full-screen notifications", "A second way for the clock to open when the phone blocks the first.", false, true, Runnable { open(a,
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg(a)), Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName)) }))
        if (`is`("xiaomi", "redmi", "poco")) {
            // Xiaomi keeps these two apart from Android's own permissions, but does say whether they are on.
            val lock = miui(a, 10020); val pop = miui(a, 10021)
            if (lock != null) l.add(Step("Show on Lock screen", "Xiaomi's own switch. Without it the clock opens behind the lock screen. Open Other permissions and allow it.", lock, true, Runnable { maker(a) }))
            if (pop != null) l.add(Step("Open windows in the background", "Also in Other permissions: Display pop-up windows while running in the background.", pop, true, Runnable { maker(a) }))
        }
        if (`is`("vivo", "iqoo")) {
            val lock = vivo(a, "control_locked_screen_action"); val pop = vivo(a, "start_bg_activity")
            if (lock != null) l.add(Step("Display on lock screen", "vivo's own switch, in Permissions. Without it the clock stays behind the lock screen.", lock, true, Runnable { maker(a) }))
            if (pop != null) l.add(Step("Background pop-ups", "Also in Permissions. Without it the clock opens only just after you used Bloom.", pop, true, Runnable { maker(a) }))
        }
        val m = maker()
        if (m != null) l.add(Step(m[0], m[1], P.b(P.OEM_DONE, false) && P.b(P.SEEN, false) && !P.b(P.BLOCKED, false), false, Runnable { P.set(P.OEM_DONE, true); maker(a) }))
        return l
    }

    /** Whether one of Xiaomi's private switches is on, or null when this phone does not say. */
    private fun miui(c: Context, op: Int): Boolean? {
        try {
            val o = c.getSystemService(Context.APP_OPS_SERVICE)
            val r = android.app.AppOpsManager::class.java.getMethod("checkOpNoThrow", Int::class.java, Int::class.java, String::class.java).invoke(o, op, android.os.Process.myUid(), c.packageName)
            return (r as Int) == android.app.AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) { return null } catch (e: LinkageError) { return null }
    }

    /** The same for vivo: its permission manager answers with 0 for allowed. */
    private fun vivo(c: Context, table: String): Boolean? {
        try {
            return c.contentResolver.query(Uri.parse("content://com.vivo.permissionmanager.provider.permission/" + table), null, "pkgname = ?", arrayOf(c.packageName), null).use { q ->
                if (q == null || !q.moveToFirst()) return null
                val i = q.getColumnIndex("currentstate")
                if (i < 0) null else q.getInt(i) == 0
            }
        } catch (e: RuntimeException) { return null }
    }

    fun guessesProximity(): Boolean = `is`("oppo", "realme", "oneplus", "vivo", "iqoo")

    fun report(a: Activity): String {
        val b = StringBuilder("Bloom ").append(BuildConfig.VERSION_NAME).append("\n").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append(" (").append(Build.DISPLAY).append(")\n")
        b.append("On: ").append(P.on()).append(", blocked: ").append(P.b(P.BLOCKED, false)).append(", ever shown: ").append(P.b(P.SEEN, false)).append(", route: ").append(P.i(P.ROUTE, 0)).append(", fails: ").append(P.i(P.FAILS, 0)).append(", service: ").append(AodService.alive).append("\n")
        for (s in steps(a)) b.append(if (s.done) "[x] " else "[ ] ").append(s.title).append("\n")
        val why = AodService.whyNot(a)
        if (why != null) b.append("Resting because ").append(why).append("\n")
        return b.append("\n").append(P.s(P.NOTES, "No results yet")).toString()
    }

    fun ready(a: Activity): Boolean {
        for (s in steps(a)) if (s.needed && !s.done) return false
        return true
    }

    fun notifs(c: Context): Boolean =
        Build.VERSION.SDK_INT < 24 || (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()

    fun unlimited(c: Context): Boolean =
        Build.VERSION.SDK_INT < 23 || (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName)

    @SuppressLint("BatteryLife")
    private fun battery(a: Activity) {
        // Google Play only lets a few kinds of app ask directly; there the phone's own list opens.
        if (BuildConfig.PLAY) open(a, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        else open(a, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg(a)), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    fun pkg(c: Context): Uri = Uri.parse("package:" + c.packageName)

    private fun steps(vararg s: String): String {
        val b = StringBuilder()
        for (i in s.indices) b.append(if (i == 0) "" else "\n").append(i + 1).append(". ").append(s[i])
        return b.toString()
    }

    private fun brand(): String = if (BuildConfig.DEBUG && P.s("simBrand", "").isNotEmpty()) P.s("simBrand", "") else (Build.MANUFACTURER + " " + Build.BRAND).lowercase(Locale.ROOT)
    private fun `is`(vararg n: String): Boolean { val b = brand(); for (s in n) if (b.contains(s)) return true; return false }

    /** {title, instructions} for makers that add their own switches, otherwise null. */
    fun maker(): Array<String>? {
        if (`is`("xiaomi", "redmi", "poco")) return arrayOf("Xiaomi, Redmi and POCO steps", steps("In Other permissions, allow Show on Lock screen.", "There too, allow Display pop-up windows while running in the background.", "In App info, turn on Autostart.", "Set Battery saver to No restrictions."))
        if (`is`("vivo", "iqoo")) return arrayOf("vivo and iQOO steps", steps("In Permissions, allow Display on lock screen.", "There too, allow Background pop-ups and Autostart.", "In Settings, Battery, allow high background power use for Bloom."))
        if (`is`("oppo", "realme", "oneplus")) return arrayOf("OPPO, realme and OnePlus steps", steps("Tap Open, then Battery usage.", "Turn on Allow auto launch and Allow background activity.", "Go back and open Permissions. If you see Display on lock screen or Floating windows, allow them.", "In recent apps, tap the menu on Bloom and choose Lock."))
        if (`is`("tecno", "infinix", "itel")) return arrayOf("Tecno, Infinix and itel steps", steps("In Phone Master, turn on Auto-start for Bloom.", "In App info, Battery, allow background use."))
        if (`is`("samsung")) return arrayOf("Samsung steps", steps("In Settings, Battery, open Background usage limits.", "Open Never auto sleeping apps and add Bloom.", "If the phone has its own Always On Display, turn that off."))
        if (`is`("huawei", "honor")) return arrayOf("Huawei and HONOR steps", steps("In App launch, switch Bloom to manual.", "Allow all three options."))
        if (`is`("asus", "lava", "micromax", "lenovo", "meizu", "nubia", "zte", "motorola", "nokia", "hmd")) return arrayOf("Background use", steps("In App info, Battery, choose Unrestricted.", "If your phone has an Auto-start list, turn Bloom on in it."))
        return null
    }

    private fun comp(p: String, c: String): Intent = Intent().setComponent(ComponentName(p, c))

    private fun maker(a: Activity) {
        val info = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg(a))
        if (`is`("xiaomi", "redmi", "poco"))
            open(a, Intent("miui.intent.action.APP_PERM_EDITOR").setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity").putExtra("extra_pkgname", a.packageName),
                    Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", a.packageName), info)
        else if (`is`("vivo", "iqoo"))
            open(a, comp("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity").setAction("secure.intent.action.softPermissionDetail").putExtra("packagename", a.packageName),
                    comp("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"), info)
        else if (`is`("tecno", "infinix", "itel"))
            open(a, comp("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"), info)
        else if (`is`("huawei", "honor"))
            open(a, comp("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    comp("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"), info)
        else open(a, info)
    }

    /** Tries each screen in turn; makers move and lock these between versions. */
    fun open(a: Activity, vararg tries: Intent) {
        for (i in tries) try { a.startActivity(i); return } catch (ignored: RuntimeException) { }
        try { a.startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (ignored: RuntimeException) { }
    }
}
