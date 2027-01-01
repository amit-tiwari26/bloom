package app.bloom.walls

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import java.util.Calendar

/**
 * Stays alive while always-on is enabled and opens the clock each time the screen goes off.
 *
 * Three routes are used because phone makers block different ones:
 *   1. startActivity(), allowed in the background by the "display over other apps" permission;
 *   2. a full-screen notification, the route alarm apps use;
 *   3. lighting the screen first and opening the clock then, for phones that refuse while it is off.
 * All are tried at every lock, the one that worked last time first. If none works, the block is recorded so the app can
 * tell the user how to fix it, and only the third, which lights the screen, takes a rest.
 * "Works" means the clock was really in front of the user: some phones open it behind the lock screen and report no error.
 */
class AodService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var pm: PowerManager
    private lateinit var km: KeyguardManager
    private lateinit var cpu: PowerManager.WakeLock
    private var offAt = 0L
    private var launchAt = 0L
    /** True while we light the screen ourselves, so that is not mistaken for the user waking the phone. */
    private var lighting = false
    /** True from the first attempt to open the clock until the result is known. */
    private var launching = false
    private var launchLocked = false
    private var route = ""
    /** Waiting for the phone's own lock; and: this attempt is our own, not a lock by the user. */
    private var waiting = false
    private var healing = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        alive = true
        self = this
        pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        cpu = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bloom:launch")
        cpu.setReferenceCounted(false)
        channels()
        foreground()
        val f = IntentFilter(Intent.ACTION_SCREEN_OFF)
        f.addAction(Intent.ACTION_SCREEN_ON)
        f.addAction(Intent.ACTION_USER_PRESENT)
        f.priority = IntentFilter.SYSTEM_HIGH_PRIORITY - 1
        registerReceiver(rx, f)
        watch(this)
        if (!pm.isInteractive) h.postDelayed(heal, 600) // closed while the clock was up: bring it back
    }

    /** The screen is dark and the clock ought to be on it. */
    private val heal: Runnable = Runnable { heal(false) }
    private val sure: Runnable = Runnable { heal(true) }

    private fun heal(sure: Boolean) {
        if (pm.isInteractive || launching || waiting || P.b(P.DARK, false) || whyNot(this) != null) return
        val v = AodActivity.current
        if (v != null && v.lit && v.up()) return
        // The power key may have been pressed this very moment, its message still on the way: look twice.
        if (!sure) { h.postDelayed(this.sure, 1500); return }
        v?.leave()
        App.log("bringing the clock back")
        healing = true
        start()
    }

    /** Swiping Bloom out of recent apps must not switch the clock off. */
    override fun onTaskRemoved(i: Intent?) {
        super.onTaskRemoved(i)
        if (!P.on()) return
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(this, 3, Intent(this, BootReceiver::class.java).setAction(BootReceiver.CHECK), immutable() or PendingIntent.FLAG_UPDATE_CURRENT)
        try { am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 2000, pi) } catch (ignored: RuntimeException) { }
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        foreground()
        if (!P.on()) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    override fun onDestroy() {
        alive = false
        self = null
        if (!P.on()) watch(this)
        h.removeCallbacksAndMessages(null)
        try { unregisterReceiver(rx) } catch (ignored: IllegalArgumentException) { }
        if (cpu.isHeld) cpu.release()
        super.onDestroy()
    }

    private fun channels() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val k = NotificationChannel(CH_KEEP, "Always-on is running", NotificationManager.IMPORTANCE_MIN)
        k.setShowBadge(false)
        val s = NotificationChannel(CH_SHOW, "Show always-on", NotificationManager.IMPORTANCE_HIGH)
        s.setSound(null, null)
        s.enableVibration(false)
        s.setShowBadge(false)
        nm.createNotificationChannel(k)
        nm.createNotificationChannel(s)
    }

    @Suppress("DEPRECATION")
    private fun builder(ch: String): Notification.Builder =
        if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, ch)
        else Notification.Builder(this).setPriority(if (CH_KEEP == ch) Notification.PRIORITY_MIN else Notification.PRIORITY_MAX)

    private fun foreground() {
        val open = PendingIntent.getActivity(this, 0, Intent(this, Home::class.java), immutable())
        val n = builder(CH_KEEP).setSmallIcon(R.drawable.ic_bloom).setContentTitle("Always-on is running")
            .setContentText("Your wallpaper stays awake when the screen turns off").setContentIntent(open)
            .setOngoing(true).setShowWhen(false).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(ID_KEEP, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(ID_KEEP, n)
        } catch (e: RuntimeException) { // Android may refuse this after it restarts us itself; crashing would end the restarts too
            android.util.Log.w("Bloom", "not in the foreground", e)
        }
    }

    private val rx: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val a = i.action
            if (Intent.ACTION_SCREEN_OFF == a) screenOff()
            else if (Intent.ACTION_USER_PRESENT == a) {
                Shuffle.opened()
                if (launching && launchLocked) cancelLaunch() // unlocked by the user before the clock came up
                val v = AodActivity.current
                // With no lock screen set, Android sends this every time the screen lights, including for us.
                if (v != null && !v.preview && v.overLock) v.unlocked()
            } else if (!lighting && !launching) { // the user woke the phone first
                P.set(P.DARK, false)
                cancelLaunch()
            }
        }
    }

    private fun cancelLaunch() {
        h.removeCallbacksAndMessages(null)
        waiting = false
        lighting = false
        launching = false
        clearShow()
        if (cpu.isHeld) cpu.release()
    }

    private fun screenOff() {
        App.log("screen off")
        Shuffle.dark(this)
        h.removeCallbacks(heal)
        h.removeCallbacks(sure)
        var v = AodActivity.current
        if (v != null && (v.preview || !v.seen)) { // only a preview, or it opened behind the lock screen and nobody saw it
            v.leave()
            v = null
        }
        if (v != null) {
            if (launching) cancelLaunch()
            val wasLit = v.lit && !v.preview
            if (wasLit && P.i(P.POWER, 0) == 0) {
                // The power key leads from always-on to the phone's own lock screen.
                v.leave()
                cpu.acquire(3000) // or the processor may sleep before the wake below runs
                h.postDelayed({ wake() }, 20)
                // Some phones refuse that wake. Then the screen would stay black for good: open it afresh.
                h.postDelayed({ if (!pm.isInteractive) { App.note("screen did not light, opening again"); AodActivity.current?.leave(); start() } }, 1300)
            } else {
                v.leave()
                if (wasLit) P.set(P.DARK, true) // the user chose a fully dark screen for this press
            }
            return
        }
        // A lock in the middle of an attempt means power was pressed again: that attempt is void, so begin a new one.
        healing = false
        start()
    }

    private fun start() {
        val why = whyNot(this)
        if (why != null) { App.note("not shown: $why"); return }
        cancelLaunch()
        offAt = SystemClock.elapsedRealtime()
        waiting = true
        cpu.acquire(LOCK_WAIT + 10_000)
        h.postDelayed(waitForLock, 16)
    }

    /**
     * Turning the screen on again before the phone has locked itself would cancel that lock and
     * leave the phone open behind the clock. So a phone with a PIN is always allowed to lock first.
     */
    private val waitForLock: Runnable = object : Runnable {
        override fun run() {
            App.log("check interactive=" + pm.isInteractive + " secure=" + secure() + " locked=" + km.isKeyguardLocked)
            if (pm.isInteractive) { // some phones report the screen as on until their closing animation ends
                if (SystemClock.elapsedRealtime() - offAt < 1500) h.postDelayed(this, 30) else cancelLaunch()
                return
            }
            if (secure() && !locked()) {
                if (SystemClock.elapsedRealtime() - offAt > LOCK_WAIT) {
                    App.note("phone did not lock itself in time")
                    P.set(P.SLOW_LOCK, true)
                    cancelLaunch()
                } else h.postDelayed(this, 30)
                return
            }
            if (P.b(P.SLOW_LOCK, false)) P.set(P.SLOW_LOCK, false)
            waiting = false
            launch()
        }
    }

    private fun locked(): Boolean = km.isKeyguardLocked || (Build.VERSION.SDK_INT >= 22 && km.isDeviceLocked)
    private fun secure(): Boolean = if (Build.VERSION.SDK_INT >= 23) km.isDeviceSecure else km.isKeyguardSecure

    private fun launch() {
        launching = true
        launchAt = SystemClock.elapsedRealtime()
        launchLocked = km.isKeyguardLocked
        opened = false
        val last = P.i(P.ROUTE, 0)
        if (last == 2 && !healing) { // the silent way gets a moment first: it may work again, and it does not flash the lock screen
            route = "directly"
            if (canOverlay(this)) direct()
            h.postDelayed({ stubborn() }, 280)
            return
        }
        if (canOverlay(this)) {
            route = "directly"
            direct()
            h.postDelayed({ if (!coming()) fullScreen(); verdict() }, if (last == 1) 60L else 420L)
        } else {
            fullScreen()
            verdict()
        }
    }

    /** The silent way is on the screen or about to be: opening a second time would only make it jump. */
    private fun stubborn() {
        if (coming()) h.postDelayed({ if (launching) wakeThenOpen() }, 1500) else wakeThenOpen()
    }

    private fun direct() {
        if (App.simulateBlock() && !pm.isInteractive) return
        try { startActivity(aod(this)) } catch (e: RuntimeException) { android.util.Log.w("Bloom", "direct launch failed", e) }
    }

    private fun verdict() { verdict(1100) }
    private fun verdict(ms: Int) {
        h.postDelayed({
            if (ms > 1000 && coming()) verdict(900) // slow, but on its way
            else {
                // A phone that blocks everything should not light up for nothing at every lock, so after a few
                // failures in a row this route rests. The two silent ones are still tried every time.
                val rest = P.i(P.FAILS, 0) >= REST_AFTER && System.currentTimeMillis() - P.sp.getLong(P.FAILED_AT, 0) < REST
                if (rest || healing) { if (rest) P.set(P.BLOCKED, true); done("blocked by the phone") }
                else wakeThenOpen()
            }
        }, ms.toLong())
    }

    @Suppress("DEPRECATION")
    private fun wakeThenOpen() {
        App.log("lighting the screen first")
        clearShow()
        lighting = true
        route = "after lighting the screen"
        launchAt = SystemClock.elapsedRealtime()
        try {
            pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "bloom:open").acquire(2500)
        } catch (e: RuntimeException) { android.util.Log.w("Bloom", "wake failed", e) }
        h.postDelayed({
            AodActivity.current?.leave() // stuck behind the lock screen
            direct()
        }, 250)
        h.postDelayed({ val r = route; fullScreen(); route = r }, 1000)
        h.postDelayed({
            lighting = false
            P.set(P.ROUTE, 0)
            P.set(P.FAILS, P.i(P.FAILS, 0) + 1)
            P.sp.edit().putLong(P.FAILED_AT, System.currentTimeMillis()).apply()
            P.set(P.BLOCKED, true)
            AodActivity.current?.leave()
            done("blocked by the phone, even with the screen lit")
        }, 2400)
    }

    private fun done(result: String) {
        App.note(result)
        launching = false
        clearShow()
        if (cpu.isHeld) cpu.release()
        guard()
        if (!opened) BloomWallpaper.settled()
    }

    /** One look a little later: a dark screen with no clock on it, after an attempt that went well, is put right. */
    private fun guard() {
        if (!opened) return
        h.removeCallbacks(heal)
        h.postDelayed(heal, 2500)
    }

    private fun fullScreen() {
        App.log("full-screen route")
        route = "by notification"
        if (!canFullScreen(this) || App.simulateBlock()) return
        val pi = PendingIntent.getActivity(this, 1, aod(this), immutable() or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = builder(CH_SHOW).setSmallIcon(R.drawable.ic_bloom).setContentTitle("Always-on")
            .setCategory(Notification.CATEGORY_ALARM).setFullScreenIntent(pi, true).setAutoCancel(true).build()
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ID_SHOW, n)
    }

    private fun clearShow() { Companion.clearShow(this) }

    @Suppress("DEPRECATION")
    private fun wake() {
        App.log("wake to lock screen")
        try {
            pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "bloom:wake").acquire(800)
        } catch (e: RuntimeException) { android.util.Log.w("Bloom", "wake failed", e) }
    }

    companion object {
        const val ID_KEEP = 1
        const val ID_SHOW = 2
        private const val CH_KEEP = "keep"
        private const val CH_SHOW = "show"
        /** Longest wait for the phone's own lock to engage. */
        private const val LOCK_WAIT = 35_000L
        /** Set by the clock itself once it is in front with the screen lit. */
        var opened = false
        var alive = false
        @SuppressLint("StaticFieldLeak")
        private var self: AodService? = null
        /** After this many failures in a row the screen is no longer lit for an attempt, for a while. */
        private const val REST_AFTER = 3
        private const val REST = 30 * 60_000L

        @JvmStatic
        fun sync(c: Context) {
            val i = Intent(c, AodService::class.java)
            try {
                if (!P.on()) c.stopService(i)
                else if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i)
                else c.startService(i)
            } catch (e: RuntimeException) {
                // Android refused a background start; opening the app starts the service again.
                android.util.Log.w("Bloom", "service start refused", e)
            }
        }

        /** Called by the alarm and the job: revive the service if it is gone, and the clock if only that is gone. */
        @JvmStatic
        fun check(c: Context) {
            if (!P.on()) return
            val s = self
            if (s != null) s.heal(false)
            else { App.note("restarted after the phone closed it"); sync(c) }
        }

        /** Some phones close background apps. A cheap check every quarter of an hour brings Bloom back. */
        fun watch(c: Context) {
            val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(c, 2, Intent(c, BootReceiver::class.java).setAction(BootReceiver.CHECK), immutable() or PendingIntent.FLAG_UPDATE_CURRENT)
            try {
                am.cancel(pi)
                if (P.on()) am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES, AlarmManager.INTERVAL_FIFTEEN_MINUTES, pi)
            } catch (e: RuntimeException) { android.util.Log.w("Bloom", "no watchdog", e) }
            Keeper.sync(c)
        }

        fun immutable(): Int = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0

        fun canOverlay(c: Context): Boolean = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c)

        fun canFullScreen(c: Context): Boolean {
            if (BuildConfig.PLAY) return false // Google Play keeps that permission for alarms and calls
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 24 && !nm.areNotificationsEnabled()) return false
            return Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()
        }

        fun aod(c: Context): Intent =
            Intent(c, AodActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_NO_USER_ACTION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)

        /** Always-on is on its way: the wallpaper behind it keeps the dark scene. */
        fun busy(): Boolean { val s = self; return s != null && (s.launching || s.waiting) }

        private fun coming(): Boolean { val v = AodActivity.current; return v != null && v.lit && v.begun() }

        /** The clock is in front of the user: settle the attempt at once, and remember the route that worked. */
        fun arrived() {
            val first = !opened
            opened = true
            val s = self
            if (s == null || !first || !s.launching) return
            val r = if (s.lighting) 2 else if ("by notification" == s.route) 1 else 0
            if (P.i(P.ROUTE, 0) != r) P.set(P.ROUTE, r)
            if (P.i(P.FAILS, 0) != 0) P.set(P.FAILS, 0)
            s.h.removeCallbacksAndMessages(null)
            s.lighting = false
            s.done("opened " + s.route)
        }

        fun clearShow(c: Context) { (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(ID_SHOW) }

        /** All the reasons not to light the screen right now. Also re-checked every minute while it is lit. */
        /** Always-on will take over this dark screen, so the wallpaper may already wait in its dark scene. */
        fun willShow(c: Context): Boolean = self != null && shouldShow(c)

        fun shouldShow(c: Context): Boolean = whyNot(c) == null

        /** The rule that keeps the clock away at this moment, in the user's words, or null when it may show. */
        fun whyNot(c: Context): String? {
            if (!P.on()) return "Bloom is off"
            // Without either permission Android blocks the clock, and trying would only light up an open home screen.
            if (!canOverlay(c) && !canFullScreen(c)) return "it still needs your permission: open Create and tap Allow"
            val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager?
            if (am != null && am.mode != AudioManager.MODE_NORMAL) return "a call is active"
            val n = Calendar.getInstance()
            if (P.inNight(n.get(Calendar.HOUR_OF_DAY) * 60 + n.get(Calendar.MINUTE))) return "quiet hours are running"
            val b = battery(c)
            if (b[1] == 1) return null
            if (P.b(P.CHARGE_ONLY, false)) return "it is set to show only while charging"
            val min = P.i(P.MIN_BATT, 15)
            return if (min > 0 && b[0] <= min) "battery is at or below $min%" else null
        }

        /** {percent, plugged in ? 1 : 0} */
        fun battery(c: Context): IntArray {
            val i = c.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return intArrayOf(100, 0)
            val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100)
            val s = Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100))
            return intArrayOf(Math.round(l * 100f / s), if (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) 1 else 0)
        }
    }
}
