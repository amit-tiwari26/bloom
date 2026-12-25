package app.bloom.walls;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Always-on and lock screen in one window. It stays above the phone's own lock screen while the scene moves from the dark
 * always-on picture to the lock picture and, once the phone is unlocked, on to the home picture, which the live wallpaper
 * then continues. The phone's own PIN or fingerprint still does the unlocking.
 */
public class AodActivity extends Activity implements SensorEventListener {
    static final String PREVIEW = "preview";
    static AodActivity current;

    boolean preview, lit;
    /** True once the window was really in front with the screen on, not merely created. */
    boolean seen;
    /** Whether a lock screen was underneath when it opened. */
    boolean overLock;
    /** False while the dark always-on scene shows, true on the bright lock scene. */
    private boolean awakeScene, leaving;
    private Live.Surf live;
    private FrameLayout root, extras;
    private View veil;
    private final Handler h = new Handler(Looper.getMainLooper());
    private PowerManager pm;
    private KeyguardManager km;
    private PowerManager.WakeLock pocket, awake;
    private float lux = -1, factor = 1;
    private SensorManager sensors;
    private ValueAnimator fading;
    private float shown = -1;
    private boolean stopped, torch, ready, asked;
    private Touch touch;

    @SuppressWarnings("deprecation")
    @SuppressLint("ClickableViewAccessibility")
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        current = this;
        preview = getIntent().getBooleanExtra(PREVIEW, false);
        pm = (PowerManager) getSystemService(POWER_SERVICE);
        km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        Window w = getWindow();
        // While the screen is dark this window slips in front of the phone's lock screen first, and only then is the light
        // turned on, so nothing else is seen in between. Phones that do not take it that way get the usual order.
        boolean early = Build.VERSION.SDK_INT >= 27 && !preview && !pm.isInteractive();
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(!early); }
        if (early) { h.postDelayed(this::wake, 220); h.postDelayed(() -> { if (!pm.isInteractive() && !isFinishing()) { App.log("usual order"); if (Build.VERSION.SDK_INT >= 27) setTurnScreenOn(true); wake(); } }, 700); }
        w.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | (early ? 0 : WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (App.simulateHidden() && Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(false); w.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED); }
        overridePendingTransition(0, 0);

        root = new FrameLayout(this);
        live = new Live.Surf(this);
        root.addView(live, new FrameLayout.LayoutParams(-1, -1));
        extras = new FrameLayout(this);
        extras.setAlpha(0);
        TextView hint = Ui.text(this, "Swipe up", 14, Ui.Type.medium, 0xCCFFFFFF);
        hint.setShadowLayer(12, 0, 1, 0x99000000);
        extras.addView(hint, at(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 44));
        if (Build.VERSION.SDK_INT >= 23 && getPackageManager().hasSystemFeature("android.hardware.camera.flash")) extras.addView(new Ui.Round(this, 0, "Torch", this::torch), at(Gravity.BOTTOM | Gravity.START, 34, 74));
        extras.addView(new Ui.Round(this, 1, "Camera", this::camera), at(Gravity.BOTTOM | Gravity.END, 34, 74));
        root.addView(extras, new FrameLayout.LayoutParams(-1, -1));
        veil = new View(this);
        veil.setBackgroundColor(0xFF000000);
        root.addView(veil, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        hideBars();
        touch = new Touch(this);
        root.addView(touch, 1, new FrameLayout.LayoutParams(-1, -1));
        root.setOnTouchListener(new Swipe());
        live.stage.onReady = () -> { ready = true; App.log("first picture"); veil.animate().alpha(0).setDuration(90).start(); wake(); drain(); };
        h.postDelayed(() -> veil.animate().alpha(0).setDuration(300).start(), 1500);
        begin();
    }

    private FrameLayout.LayoutParams at(int g, int side, int bottom) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, g);
        p.setMargins(Ui.dp(side), 0, Ui.dp(side), Ui.dp(bottom));
        return p;
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        boolean was = preview;
        preview = i.getBooleanExtra(PREVIEW, false);
        // Opened by two routes at once: the picture is up already and must not start over.
        if (lit && ready && !leaving && !stopped && was == preview) { AodService.clearShow(this); arrived(); return; }
        begin();
    }

    boolean begun() { return !stopped; }

    @SuppressWarnings("deprecation")
    private void wake() {
        if (pm.isInteractive() || isFinishing()) return;
        try { pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "bloom:light").acquire(1500); } catch (RuntimeException e) { if (Build.VERSION.SDK_INT >= 27) setTurnScreenOn(true); }
    }

    /** Really on the screen, as opposed to created and stopped. */
    boolean up() { return !stopped && pm.isInteractive(); }

    /** Several makers time the screen out over the lock screen although the window asks them not to. This asks twice. */
    @SuppressWarnings("deprecation")
    private void awake(boolean on) {
        if (preview) return;
        try {
            if (on) {
                if (awake == null) { awake = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK, "bloom:aod"); awake.setReferenceCounted(false); }
                awake.acquire(12 * 3600_000L);
            } else if (awake != null && awake.isHeld()) awake.release();
        } catch (RuntimeException e) { android.util.Log.w("Bloom", "no screen lock", e); }
    }

    private void begin() {
        overLock = km.isKeyguardLocked();
        App.log("aod shown preview=" + preview + " locked=" + overLock);
        lit = true; leaving = false; awakeScene = false;
        awake(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        h.removeCallbacks(rest);
        live.stage.look(P.look());
        asked = false;
        // The home picture dims into the dark one, so the way there is one movement and not two pictures.
        boolean flow = !preview && BloomWallpaper.active(this);
        live.stage.scene(flow ? Look.HOME : Look.AOD, false);
        live.stage.visible(true);
        extras.setAlpha(0);
        float to = level(P.bright()) * factor;
        if (flow && to < .2f) { brightness(.2f); bright(false, 520); } else bright(false, 0);
        if (ready) drain();
        int timer = P.i(P.TIMER, 0);
        h.removeCallbacks(dark);
        if (!preview && timer > 0) h.postDelayed(dark, timer * 60_000L);
        AodService.clearShow(this);
        arrived();
    }

    private final Runnable dark = () -> { P.set(P.DARK, true); sleep(); };
    private final Runnable rest = () -> toAod();

    /** A gentle curve: the lower half of the slider covers only the darkest levels. */
    static float level(int percent) { float x = percent / 100f; return Math.max(0.01f, x * x * 0.7f + 0.01f); }

    private void drain() { if (lit && !leaving && !awakeScene) live.stage.scene(Look.AOD, true); }

    private void toLock() {
        if (leaving) return;
        if (P.direct()) { unlock(); return; }
        awakeScene = true;
        live.stage.still(!P.b(P.MOTION, true));
        live.stage.scene(Look.LOCK, true);
        extras.animate().alpha(1).setStartDelay(250).setDuration(400).start();
        bright(true, 500);
        touched();
    }

    private void toAod() {
        if (leaving || !awakeScene) return;
        awakeScene = false;
        live.stage.scene(Look.AOD, true);
        extras.animate().alpha(0).setStartDelay(0).setDuration(250).start();
        bright(false, 700);
        if (torch) torch();
    }

    private void touched() { h.removeCallbacks(rest); if (awakeScene) h.postDelayed(rest, P.dimAfter() * 1000L); }

    /** The power key was pressed on this window: swap scenes; the service lights the screen again. */
    void power() { if (P.direct()) leave(); else if (awakeScene) toAod(); else toLock(); }

    /** When the lock scene last opened into home; the wallpaper then simply takes over, without playing the move again. */
    static long handedAt = -100000;
    static boolean handed() { return current != null || android.os.SystemClock.uptimeMillis() - handedAt < 2500; }

    /** The phone has been unlocked, by swipe and PIN or by finger: bloom into the home picture and hand over to the wallpaper. */
    void unlocked() {
        handedAt = android.os.SystemClock.uptimeMillis();
        if (leaving || isFinishing()) return;
        leaving = true;
        h.removeCallbacks(rest);
        extras.animate().alpha(0).setStartDelay(0).setDuration(160).start();
        if (fading != null) fading.cancel();
        brightness(-1);
        live.stage.scene(Look.HOME, true);
        // The phone is usable from here on: the last bit of the movement plays while the icons already fade in.
        h.postDelayed(this::leaveSoft, BloomWallpaper.active(this) ? 150 : 110);
    }

    @SuppressWarnings("deprecation")
    private void leaveSoft() {
        if (isFinishing()) return;
        if (current == this) current = null;
        awake(false);
        finish();
        overridePendingTransition(R.anim.stay, R.anim.soft_out);
    }

    private void unlock() {
        if (preview) { unlocked(); return; }
        if (!km.isKeyguardLocked()) { unlocked(); return; }
        if (asked) return;
        asked = true;
        h.removeCallbacks(rest);
        if (P.direct()) { // the picture lights up under the finger while the phone brings its fingerprint or PIN
            awakeScene = true;
            bright(true, 0);
            live.stage.scene(Look.LOCK, true);
        }
        if (Build.VERSION.SDK_INT < 26) { // older phones: the window asks, and the service hears when the phone is open
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
            if (!km.isKeyguardSecure()) unlocked(); else leave();
            return;
        }
        km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() { unlocked(); }
            @Override public void onDismissCancelled() { asked = false; if (P.direct()) toAod(); else touched(); }
            @Override public void onDismissError() { asked = false; leave(); }
        });
    }

    private void torch() {
        if (Build.VERSION.SDK_INT < 23) return;
        try {
            CameraManager m = (CameraManager) getSystemService(CAMERA_SERVICE);
            for (String id : m.getCameraIdList()) if (Boolean.TRUE.equals(m.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) { m.setTorchMode(id, !torch); torch = !torch; break; }
        } catch (Exception e) { android.util.Log.w("Bloom", "no torch", e); }
        touched();
    }

    private void camera() {
        try { startActivity(new Intent(km.isKeyguardLocked() ? MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE : MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); }
        catch (RuntimeException e) { touched(); }
    }

    /** Follows the finger: the lock scene lifts towards home as it is dragged up. */
    private final class Swipe implements View.OnTouchListener {
        private float x0, y0;
        private VelocityTracker v;
        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouch(View w, MotionEvent e) {
            if (v == null) v = VelocityTracker.obtain();
            v.addMovement(e);
            float dy = e.getY() - y0;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getX(); y0 = e.getY(); h.removeCallbacks(rest);
                    if (!lit) break;
                    touch.at(x0, y0);
                    // Where screens have their fingerprint reader, the first contact already counts.
                    if (P.direct() && !preview && y0 > w.getHeight() * .60f && Math.abs(x0 / w.getWidth() - .5f) < .24f) { Ui.tap(w); unlock(); }
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (awakeScene && !leaving) { live.stage.push((e.getX() - x0) / w.getWidth() * 2, dy / w.getHeight() * 2.4f); extras.setTranslationY(Math.min(0, dy * .35f)); if (!P.direct()) extras.setAlpha(Math.max(0, 1 + dy / (w.getHeight() * .3f))); }
                    break;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    v.computeCurrentVelocity(1000);
                    boolean up = e.getActionMasked() == MotionEvent.ACTION_UP && (v.getYVelocity() < -900 || dy < -w.getHeight() * .18f) && dy < -Ui.dp(30);
                    v.recycle(); v = null;
                    live.stage.push(0, 0);
                    extras.animate().translationY(0).setStartDelay(0).setDuration(260).setInterpolator(Ui.EASE).start();
                    if (!lit) { relight(); break; }
                    if (leaving) break;
                    if (up) unlock();
                    else if (Math.abs(dy) < Ui.dp(12) && !awakeScene) toLock();
                    if (awakeScene && P.direct()) touched();
                    else if (awakeScene) { extras.animate().alpha(1).setStartDelay(0).start(); touched(); }
                    break;
                default:
            }
            return true;
        }
    }

    /** A soft light under the finger: the answer to a touch comes in the same instant. */
    @SuppressLint("ViewConstructor")
    private static final class Touch extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.DITHER_FLAG);
        private float x, y, k = 1;
        private ValueAnimator a;
        Touch(Context c) { super(c); int t = Ui.Skin.s.accent; p.setShader(new android.graphics.RadialGradient(0, 0, 1, new int[]{0xB3FFFFFF, Ui.Pen.alpha(t, .42f), Ui.Pen.alpha(t, .14f), 0}, new float[]{0, .16f, .5f, 1}, android.graphics.Shader.TileMode.CLAMP)); }
        void at(float x, float y) {
            this.x = x; this.y = y;
            if (a != null) a.cancel();
            a = ValueAnimator.ofFloat(0, 1).setDuration(620);
            a.setInterpolator(Ui.EASE);
            a.addUpdateListener(v -> { k = (float) v.getAnimatedValue(); invalidate(); });
            a.start();
        }
        @Override protected void onDraw(android.graphics.Canvas c) {
            if (k >= 1) return;
            float r = Ui.dp(40) + Ui.dp(230) * k;
            p.setAlpha(Math.round(255 * (1 - k)));
            c.translate(x, y); c.scale(r, r); c.drawCircle(0, 0, 1, p);
        }
    }

    private void relight() { veil.animate().alpha(0).setDuration(200).start(); P.set(P.DARK, false); begin(); }

    /** Lock uses the phone's own brightness; always-on fades down to the user's level, adjusted for the room. */
    private void bright(boolean full, int ms) {
        if (fading != null) fading.cancel();
        float to = full ? -1 : Math.max(.01f, Math.min(1, level(P.bright()) * factor));
        if (full || ms == 0 || shown < 0 && ms < 100) { brightness(to); return; }
        fading = ValueAnimator.ofFloat(shown < 0 ? Math.max(.25f, to) : shown, to).setDuration(ms);
        // Every change makes Android lay the window out again, so a few steps are smoother than sixty.
        long[] at = {0};
        fading.addUpdateListener(a -> { long now = android.os.SystemClock.uptimeMillis(); if (a.getAnimatedFraction() >= 1 || now - at[0] >= 70) { at[0] = now; brightness((float) a.getAnimatedValue()); } });
        fading.start();
    }

    private void brightness(float v) {
        shown = v;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = v;
        lp.buttonBrightness = 0;
        getWindow().setAttributes(lp);
    }

    @SuppressWarnings("deprecation")
    private void hideBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) { c.hide(WindowInsets.Type.systemBars()); c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); }
        } else root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) { asked = false; hideBars(); arrived(); } }

    /** The window gains focus only when nothing, such as the phone's lock screen, is in front of it. */
    private void arrived() {
        if (preview || current != this || !hasWindowFocus()) return;
        if (!pm.isInteractive()) { h.postDelayed(this::arrived, 60); return; } // the screen is still turning on
        seen = true;
        AodService.arrived();
        if (P.b(P.BLOCKED, false)) P.set(P.BLOCKED, false);
        if (!P.b(P.SEEN, false)) P.set(P.SEEN, true);
    }

    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            live.stage.refresh();
            if (!preview && lit && !awakeScene && !AodService.shouldShow(c)) sleep();
        }
    };

    @Override protected void onStart() {
        super.onStart();
        stopped = false;
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(tick, f);
        Sensor l = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_LIGHT);
        if (l != null) sensors.registerListener(this, l, SensorManager.SENSOR_DELAY_NORMAL);
        if (lit) awake(true);
        live.stage.visible(true);
        if (!preview && P.pocket()) h.postDelayed(this::armPocket, 900);
    }

    /** Lets the phone cut the backlight while the proximity sensor is covered, but only once that sensor has said "clear". */
    private void armPocket() {
        Sensor s = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        if (stopped || s == null || !pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return;
        sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL);
    }

    private void near(boolean covered) {
        if (stopped || preview) return;
        if (!covered) {
            h.removeCallbacks(doubt);
            if (pocket != null) return;
            pocket = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "bloom:pocket");
            pocket.setReferenceCounted(false);
            pocket.acquire(12 * 3600_000L);
        } else if (pocket != null) h.postDelayed(doubt, 2500);
    }

    /** "Covered" while light still reaches the front of the phone: the sensor is wrong, so stop trusting it. */
    private final Runnable doubt = () -> {
        if (stopped || pocket == null || lux < 12) return;
        App.note("proximity sensor is unreliable, no longer used");
        P.set(P.POCKET, false);
        if (pocket.isHeld()) pocket.release();
        pocket = null;
    };

    @Override protected void onStop() {
        super.onStop();
        stopped = true;
        live.stage.visible(false);
        try { unregisterReceiver(tick); } catch (IllegalArgumentException ignored) { }
        if (sensors != null) sensors.unregisterListener(this);
        h.removeCallbacks(doubt);
        if (pocket != null) { if (pocket.isHeld()) pocket.release(); pocket = null; }
        awake(false);
        // A call, an alarm or the camera has taken over. A brief stop while the screen is still turning on is normal.
        h.postDelayed(() -> { if (stopped && pm.isInteractive()) leave(); }, 700);
    }

    @Override public void onSensorChanged(SensorEvent e) {
        if (e.sensor.getType() == Sensor.TYPE_PROXIMITY) { near(e.values[0] < Math.min(5f, e.sensor.getMaximumRange())); return; }
        lux = e.values[0];
        if (!P.b(P.AUTODIM, true)) return;
        float want = lux < 2 ? 0.5f : lux < 15 ? 0.8f : lux < 200 ? 1f : lux < 1500 ? 2f : 4f;
        if (want == factor) return;
        factor = want;
        if (lit && !awakeScene && !leaving) bright(false, 500);
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    /** Timer, low battery or quiet hours: go dark and let the phone's normal timeout cut the screen. */
    private void sleep() {
        if (!lit) return;
        App.log("aod sleeps");
        lit = false;
        awake(false);
        veil.animate().alpha(1).setDuration(500).start();
        live.stage.visible(false);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        brightness(.01f);
    }

    @SuppressWarnings("deprecation")
    void leave() {
        if (current == this) current = null;
        if (isFinishing()) return;
        App.log("aod leaves");
        if (fading != null) fading.cancel();
        h.removeCallbacksAndMessages(null);
        awake(false);
        finish();
        overridePendingTransition(0, 0);
    }

    @SuppressWarnings("deprecation")
    @SuppressLint("MissingSuperCall")
    @Override public void onBackPressed() { if (preview) leave(); else if (awakeScene) toAod(); }

    @Override protected void onDestroy() {
        if (current == this) current = null;
        if (torch) torch();
        h.removeCallbacksAndMessages(null);
        live.close();
        super.onDestroy();
    }
}
