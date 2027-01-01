package app.bloom.walls

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout

/**
 * The always-on screen. It stays above the phone's own lock screen; a touch lights the picture up and brings the phone's
 * fingerprint or PIN, and once that is done the scene moves on to the home picture, which the live wallpaper then continues.
 */
class AodActivity : Activity(), SensorEventListener {
    var preview = false
    var lit = false
    /** True once the window was really in front with the screen on, not merely created. */
    var seen = false
    /** Whether a lock screen was underneath when it opened. */
    var overLock = false
    /** False while the dark always-on scene shows, true once a touch has lit it up. */
    private var awakeScene = false
    private var leaving = false
    private var live: Live.Surf? = null
    /** The live view's stage; it exists from onCreate on. */
    private val stage: Stage get() = live!!.stage
    private lateinit var root: FrameLayout
    private lateinit var veil: View
    private val h = Handler(Looper.getMainLooper())
    private lateinit var pm: PowerManager
    private lateinit var km: KeyguardManager
    private var pocket: PowerManager.WakeLock? = null
    private var awake: PowerManager.WakeLock? = null
    private var lux = -1f
    private var factor = 1f
    private var sensors: SensorManager? = null
    private var fading: ValueAnimator? = null
    private var shown = -1f
    private var stopped = false
    private var ready = false
    private var asked = false
    private lateinit var touch: Touch

    @Suppress("DEPRECATION")
    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        current = this
        preview = intent.getBooleanExtra(PREVIEW, false)
        pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        sensors = getSystemService(Context.SENSOR_SERVICE) as SensorManager?
        val w = window
        // While the screen is dark this window slips in front of the phone's lock screen first, and only then is the light
        // turned on, so nothing else is seen in between. Phones that do not take it that way get the usual order.
        val early = Build.VERSION.SDK_INT >= 27 && !preview && !pm.isInteractive
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(!early) }
        if (early) {
            h.postDelayed({ wake() }, 160)
            h.postDelayed({ if (!pm.isInteractive && !isFinishing) { App.log("usual order"); if (Build.VERSION.SDK_INT >= 27) setTurnScreenOn(true); wake() } }, 600)
        }
        w.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or (if (early) 0 else WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON) or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_FULLSCREEN)
        if (App.simulateHidden() && Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(false); w.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED) }
        overridePendingTransition(0, 0)

        root = FrameLayout(this)
        val surf = Live.Surf(this)
        live = surf
        root.addView(surf, FrameLayout.LayoutParams(-1, -1))
        veil = View(this)
        veil.setBackgroundColor(0xFF000000.toInt())
        root.addView(veil, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        hideBars()
        touch = Touch(this)
        root.addView(touch, 1, FrameLayout.LayoutParams(-1, -1))
        root.setOnTouchListener(Swipe())
        stage.onReady = Runnable { ready = true; App.log("first picture"); veil.animate().alpha(0f).setDuration(90).start(); wake(); drain() }
        h.postDelayed({ veil.animate().alpha(0f).setDuration(300).start() }, 1500)
        begin()
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        intent = i
        val was = preview
        preview = i.getBooleanExtra(PREVIEW, false)
        // Opened by two routes at once: the picture is up already and must not start over.
        if (lit && ready && !leaving && !stopped && was == preview) { AodService.clearShow(this); arrived(); return }
        begin()
    }

    fun begun(): Boolean = !stopped

    @Suppress("DEPRECATION")
    private fun wake() {
        if (pm.isInteractive || isFinishing) return
        try { pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "bloom:light").acquire(1500) } catch (e: RuntimeException) { if (Build.VERSION.SDK_INT >= 27) setTurnScreenOn(true) }
    }

    /** Really on the screen, as opposed to created and stopped. */
    fun up(): Boolean = !stopped && pm.isInteractive

    /** Several makers time the screen out over the lock screen although the window asks them not to. This asks twice. */
    @Suppress("DEPRECATION")
    private fun awake(on: Boolean) {
        if (preview) return
        try {
            val held = awake
            if (on) {
                val l = held ?: pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK, "bloom:aod").also { awake = it; it.setReferenceCounted(false) }
                l.acquire(12 * 3600_000L)
            } else if (held != null && held.isHeld) held.release()
        } catch (e: RuntimeException) { android.util.Log.w("Bloom", "no screen lock", e) }
    }

    private fun begin() {
        overLock = km.isKeyguardLocked
        App.log("aod shown preview=$preview locked=$overLock")
        lit = true; leaving = false; awakeScene = false
        awake(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        stage.look(P.look())
        asked = false
        // The home picture dims into the dark one, so the way there is one movement and not two pictures.
        val flow = !preview && BloomWallpaper.active(this)
        stage.scene(if (flow) Look.HOME else Look.AOD, false)
        stage.visible(true)
        val to = level(P.bright()) * factor
        if (flow && to < .2f) { brightness(.2f); bright(false, 320) } else bright(false, 0)
        if (ready) drain()
        val timer = P.i(P.TIMER, 0)
        h.removeCallbacks(dark)
        if (!preview && timer > 0) h.postDelayed(dark, timer * 60_000L)
        AodService.clearShow(this)
        arrived()
    }

    private val dark: Runnable = Runnable { P.set(P.DARK, true); sleep() }

    private fun drain() { if (lit && !leaving && !awakeScene) stage.scene(Look.AOD, true) }

    /** The unlocking was given up: back to the dark picture. */
    private fun toAod() {
        if (leaving || !awakeScene) return
        awakeScene = false
        stage.scene(Look.AOD, true)
        bright(false, 400)
    }

    /** True while the window is see-through, so that nothing of it is left for the phone to slide in or out. */
    private var ghost = false

    /**
     * After the PIN the phone plays its "an app opens, an app closes" animation on whatever window is in front. This window
     * therefore steps out of sight behind the PIN screen, where the wallpaper shows the same picture, and comes back if
     * the unlocking is given up.
     */
    private fun ghost(on: Boolean) {
        if (ghost == on || (on && (!canGhost() || preview || isFinishing))) return
        ghost = on
        App.log("aod see-through=$on")
        if (on && Build.VERSION.SDK_INT >= 30) setTranslucent(true)
        val lp = window.attributes
        // Not quite zero: Android gives no focus to a window that is fully invisible, and it could never come back.
        lp.alpha = if (on) .01f else 1f
        window.attributes = lp
        if (!on && Build.VERSION.SDK_INT >= 30) setTranslucent(false)
    }

    /** The PIN screen has come up in front: its own fade is over after this. */
    private val hide: Runnable = Runnable { if (asked && awakeScene && !leaving && !hasWindowFocus()) ghost(true) }

    /** The phone has been unlocked, by swipe and PIN or by finger: bloom into the home picture and hand over to the wallpaper. */
    fun unlocked() {
        handedAt = SystemClock.uptimeMillis()
        if (leaving || isFinishing) return
        leaving = true
        fading?.cancel()
        brightness(-1f)
        h.removeCallbacks(hide)
        if (ghost) { leaveNow(); return }
        stage.scene(Look.HOME, true)
        if (canGhost()) { fadeAway(); return }
        // The phone is usable from here on: the last bit of the movement plays while the icons already fade in.
        h.postDelayed({ leaveSoft() }, if (BloomWallpaper.active(this)) 150L else 110L)
    }

    /** Unlocked without a PIN screen in between: home is laid out behind the window first, then the window fades itself. */
    private fun fadeAway() {
        if (Build.VERSION.SDK_INT >= 30) setTranslucent(true)
        val a = ValueAnimator.ofFloat(1f, 0f).setDuration(200)
        a.startDelay = if (BloomWallpaper.active(this)) 150L else 110L
        a.addUpdateListener { v -> val lp = window.attributes; lp.alpha = v.animatedValue as Float; window.attributes = lp }
        a.start()
        h.postDelayed({ leaveNow() }, a.startDelay + 230)
    }

    @Suppress("DEPRECATION")
    private fun leaveNow() {
        if (current === this) current = null
        if (isFinishing) return
        awake(false)
        finish()
        overridePendingTransition(0, 0)
    }

    @Suppress("DEPRECATION")
    private fun leaveSoft() {
        if (isFinishing) return
        if (current === this) current = null
        awake(false)
        finish()
        overridePendingTransition(R.anim.stay, R.anim.soft_out)
    }

    @Suppress("DEPRECATION")
    private fun unlock() {
        if (preview) { unlocked(); return }
        if (!km.isKeyguardLocked) { unlocked(); return }
        if (asked) return
        asked = true
        // The picture lights up under the finger while the phone brings its fingerprint or PIN.
        awakeScene = true
        bright(true, 0)
        stage.scene(Look.LOCK, true)
        if (Build.VERSION.SDK_INT < 26) { // older phones: the window asks, and the service hears when the phone is open
            window.addFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD)
            if (!km.isKeyguardSecure) unlocked() else leave()
            return
        }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { unlocked() }
            override fun onDismissCancelled() { asked = false; h.removeCallbacks(hide); if (!leaving) ghost(false); toAod() }
            override fun onDismissError() { asked = false; h.removeCallbacks(hide); leave() }
        })
    }

    /** A tap or a swipe up asks the phone to unlock. */
    private inner class Swipe : View.OnTouchListener {
        private var x0 = 0f
        private var y0 = 0f
        private var v: VelocityTracker? = null
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(w: View, e: MotionEvent): Boolean {
            val t = v ?: VelocityTracker.obtain().also { v = it }
            t.addMovement(e)
            val dy = e.y - y0
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x0 = e.x; y0 = e.y
                    if (!lit) return true
                    touch.at(x0, y0)
                    // Where screens have their fingerprint reader, the first contact already counts.
                    if (!preview && y0 > w.height * .60f && Math.abs(x0 / w.width - .5f) < .24f) { Ui.tap(w); unlock() }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    t.computeCurrentVelocity(1000)
                    val up = e.actionMasked == MotionEvent.ACTION_UP && (t.yVelocity < -900 || dy < -w.height * .18f) && dy < -Ui.dp(30f)
                    t.recycle(); v = null
                    if (!lit) { relight(); return true }
                    if (leaving) return true
                    if (up) unlock()
                    else if (Math.abs(dy) < Ui.dp(12f)) unlock()
                }
            }
            return true
        }
    }

    /** A soft light under the finger: the answer to a touch comes in the same instant. */
    @SuppressLint("ViewConstructor")
    private class Touch(c: Context) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        private var x = 0f
        private var y = 0f
        private var k = 1f
        private var a: ValueAnimator? = null
        init {
            val t = Ui.Skin.s.accent
            p.shader = RadialGradient(0f, 0f, 1f, intArrayOf(0xB3FFFFFF.toInt(), Ui.Pen.alpha(t, .42f), Ui.Pen.alpha(t, .14f), 0), floatArrayOf(0f, .16f, .5f, 1f), Shader.TileMode.CLAMP)
        }
        fun at(x: Float, y: Float) {
            this.x = x; this.y = y
            a?.cancel()
            val n = ValueAnimator.ofFloat(0f, 1f).setDuration(620)
            a = n
            n.interpolator = Ui.EASE
            n.addUpdateListener { v -> k = v.animatedValue as Float; invalidate() }
            n.start()
        }
        override fun onDraw(c: Canvas) {
            if (k >= 1) return
            val r = Ui.dp(40f) + Ui.dp(230f) * k
            p.alpha = Math.round(255 * (1 - k))
            c.translate(x, y); c.scale(r, r); c.drawCircle(0f, 0f, 1f, p)
        }
    }

    private fun relight() { veil.animate().alpha(0f).setDuration(200).start(); P.set(P.DARK, false); begin() }

    /** Lock uses the phone's own brightness; always-on fades down to the user's level, adjusted for the room. */
    private fun bright(full: Boolean, ms: Int) {
        fading?.cancel()
        val to = if (full) -1f else Math.max(.01f, Math.min(1f, level(P.bright()) * factor))
        if (full || ms == 0 || (shown < 0 && ms < 100)) { brightness(to); return }
        val f = ValueAnimator.ofFloat(if (shown < 0) Math.max(.25f, to) else shown, to).setDuration(ms.toLong())
        fading = f
        // Every change makes Android lay the window out again, so a few steps are smoother than sixty.
        var at = 0L
        f.addUpdateListener { a -> val now = SystemClock.uptimeMillis(); if (a.animatedFraction >= 1 || now - at >= 70) { at = now; brightness(a.animatedValue as Float) } }
        f.start()
    }

    private fun brightness(v: Float) {
        shown = v
        val lp = window.attributes
        lp.screenBrightness = v
        lp.buttonBrightness = 0f
        window.attributes = lp
    }

    @Suppress("DEPRECATION")
    private fun hideBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            val c = window.insetsController
            if (c != null) { c.hide(WindowInsets.Type.systemBars()); c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        } else root.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    override fun onWindowFocusChanged(f: Boolean) {
        super.onWindowFocusChanged(f)
        h.removeCallbacks(hide)
        if (f) { asked = false; if (!leaving) { ghost(false); toAod() }; hideBars(); arrived() } else if (asked) h.postDelayed(hide, 350)
    }

    /** The window gains focus only when nothing, such as the phone's lock screen, is in front of it. */
    private fun arrived() {
        if (preview || current !== this || !hasWindowFocus()) return
        if (!pm.isInteractive) { h.postDelayed({ arrived() }, 60); return } // the screen is still turning on
        seen = true
        AodService.arrived()
        if (P.b(P.BLOCKED, false)) P.set(P.BLOCKED, false)
        if (!P.b(P.SEEN, false)) P.set(P.SEEN, true)
    }

    private val tick: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            stage.refresh()
            if (!preview && lit && !awakeScene && !AodService.shouldShow(c)) sleep()
        }
    }

    override fun onStart() {
        super.onStart()
        stopped = false
        val f = IntentFilter(Intent.ACTION_TIME_TICK)
        f.addAction(Intent.ACTION_TIME_CHANGED)
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED)
        f.addAction(Intent.ACTION_BATTERY_CHANGED)
        registerReceiver(tick, f)
        val l = sensors?.getDefaultSensor(Sensor.TYPE_LIGHT)
        if (l != null) sensors?.registerListener(this, l, SensorManager.SENSOR_DELAY_NORMAL)
        if (lit) awake(true)
        stage.visible(true)
        if (!preview && P.pocket()) h.postDelayed({ armPocket() }, 900)
    }

    /** Lets the phone cut the backlight while the proximity sensor is covered, but only once that sensor has said "clear". */
    private fun armPocket() {
        val s = sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (stopped || s == null || !pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
        sensors?.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL)
    }

    private fun near(covered: Boolean) {
        if (stopped || preview) return
        if (!covered) {
            h.removeCallbacks(doubt)
            if (pocket != null) return
            val p = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "bloom:pocket")
            pocket = p
            p.setReferenceCounted(false)
            p.acquire(12 * 3600_000L)
        } else if (pocket != null) h.postDelayed(doubt, 2500)
    }

    /** "Covered" while light still reaches the front of the phone: the sensor is wrong, so stop trusting it. */
    private val doubt: Runnable = Runnable {
        val p = pocket
        if (stopped || p == null || lux < 12) return@Runnable
        App.note("proximity sensor is unreliable, no longer used")
        P.set(P.POCKET, false)
        if (p.isHeld) p.release()
        pocket = null
    }

    override fun onStop() {
        super.onStop()
        stopped = true
        stage.visible(false)
        try { unregisterReceiver(tick) } catch (ignored: IllegalArgumentException) { }
        sensors?.unregisterListener(this)
        h.removeCallbacks(doubt)
        val p = pocket
        if (p != null) { if (p.isHeld) p.release(); pocket = null }
        awake(false)
        // A call, an alarm or the camera has taken over. A brief stop while the screen is still turning on is normal.
        h.postDelayed({ if (stopped && pm.isInteractive) leave() }, 700)
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type == Sensor.TYPE_PROXIMITY) { near(e.values[0] < Math.min(5f, e.sensor.maximumRange)); return }
        lux = e.values[0]
        if (!P.b(P.AUTODIM, true)) return
        val want = if (lux < 2) 0.5f else if (lux < 15) 0.8f else if (lux < 200) 1f else if (lux < 1500) 2f else 4f
        if (want == factor) return
        factor = want
        if (lit && !awakeScene && !leaving) bright(false, 500)
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) { }

    /** Timer, low battery or quiet hours: go dark and let the phone's normal timeout cut the screen. */
    private fun sleep() {
        if (!lit) return
        App.log("aod sleeps")
        lit = false
        awake(false)
        veil.animate().alpha(1f).setDuration(500).start()
        stage.visible(false)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        brightness(.01f)
    }

    @Suppress("DEPRECATION")
    fun leave() {
        if (current === this) current = null
        if (isFinishing) return
        App.log("aod leaves")
        fading?.cancel()
        h.removeCallbacksAndMessages(null)
        awake(false)
        finish()
        overridePendingTransition(0, 0)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    @SuppressLint("MissingSuperCall")
    override fun onBackPressed() { if (preview) leave() else toAod() }

    override fun onDestroy() {
        if (current === this) current = null
        h.removeCallbacksAndMessages(null)
        live!!.close()
        super.onDestroy()
    }

    companion object {
        const val PREVIEW = "preview"
        @SuppressLint("StaticFieldLeak")
        var current: AodActivity? = null

        /** A gentle curve: the lower half of the slider covers only the darkest levels. */
        fun level(percent: Int): Float { val x = percent / 100f; return Math.max(0.01f, x * x * 0.7f + 0.01f) }

        /** The wallpaper changed by itself while the clock is up. */
        fun fresh() { val v = current; if (v != null && !v.leaving) v.live?.stage?.look(P.look()) }

        /** When this window last opened into home; the wallpaper then simply takes over, without playing the move again. */
        var handedAt = -100000L
        fun handed(): Boolean = current != null || SystemClock.uptimeMillis() - handedAt < 2500

        /** From Android 11 a window may turn see-through while it is open. */
        private fun canGhost(): Boolean = Build.VERSION.SDK_INT >= 30
    }
}
