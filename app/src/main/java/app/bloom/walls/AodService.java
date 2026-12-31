package app.bloom.walls;

import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import java.util.Calendar;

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
public class AodService extends Service {
    static final int ID_KEEP = 1, ID_SHOW = 2;
    private static final String CH_KEEP = "keep", CH_SHOW = "show";
    /** Longest wait for the phone's own lock to engage. */
    private static final long LOCK_WAIT = 35_000;

    private final Handler h = new Handler(Looper.getMainLooper());
    private PowerManager pm;
    private KeyguardManager km;
    private PowerManager.WakeLock cpu;
    private long offAt, launchAt;
    /** True while we light the screen ourselves, so that is not mistaken for the user waking the phone. */
    private boolean lighting;
    /** True from the first attempt to open the clock until the result is known. */
    private boolean launching, launchLocked;
    /** Set by the clock itself once it is in front with the screen lit. */
    static boolean opened;
    static boolean alive;
    private static AodService self;
    private String route = "";
    /** Waiting for the phone's own lock; and: this attempt is our own, not a lock by the user. */
    private boolean waiting, healing;
    /** After this many failures in a row the screen is no longer lit for an attempt, for a while. */
    private static final int REST_AFTER = 3;
    private static final long REST = 30 * 60_000L;

    static void sync(Context c) {
        Intent i = new Intent(c, AodService.class);
        try {
            if (!P.on()) c.stopService(i);
            else if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (RuntimeException e) {
            // Android refused a background start; opening the app starts the service again.
            android.util.Log.w("Bloom", "service start refused", e);
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        alive = true;
        self = this;
        pm = (PowerManager) getSystemService(POWER_SERVICE);
        km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        cpu = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bloom:launch");
        cpu.setReferenceCounted(false);
        channels();
        foreground();
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.setPriority(IntentFilter.SYSTEM_HIGH_PRIORITY - 1);
        registerReceiver(rx, f);
        watch(this);
        if (!pm.isInteractive()) h.postDelayed(heal, 600); // closed while the clock was up: bring it back
    }

    /** Called by the alarm and the job: revive the service if it is gone, and the clock if only that is gone. */
    static void check(Context c) {
        if (!P.on()) return;
        if (self != null) self.heal(false);
        else { App.note("restarted after the phone closed it"); sync(c); }
    }

    /** The screen is dark and the clock ought to be on it. */
    private final Runnable heal = () -> heal(false), sure = () -> heal(true);

    private void heal(boolean sure) {
        if (pm.isInteractive() || launching || waiting || P.b(P.DARK, false) || whyNot(this) != null) return;
        AodActivity v = AodActivity.current;
        if (v != null && v.lit && v.up()) return;
        // The power key may have been pressed this very moment, its message still on the way: look twice.
        if (!sure) { h.postDelayed(this.sure, 1500); return; }
        if (v != null) v.leave();
        App.log("bringing the clock back");
        healing = true;
        start();
    }

    /** Some phones close background apps. A cheap check every quarter of an hour brings Bloom back. */
    static void watch(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 2, new Intent(c, BootReceiver.class).setAction(BootReceiver.CHECK), immutable() | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            am.cancel(pi);
            if (P.on()) am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES, AlarmManager.INTERVAL_FIFTEEN_MINUTES, pi);
        } catch (RuntimeException e) { android.util.Log.w("Bloom", "no watchdog", e); }
        Keeper.sync(c);
    }

    /** Swiping Bloom out of recent apps must not switch the clock off. */
    @Override public void onTaskRemoved(Intent i) {
        super.onTaskRemoved(i);
        if (!P.on()) return;
        AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(this, 3, new Intent(this, BootReceiver.class).setAction(BootReceiver.CHECK), immutable() | PendingIntent.FLAG_UPDATE_CURRENT);
        try { am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 2000, pi); } catch (RuntimeException ignored) { }
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        foreground();
        if (!P.on()) { stopSelf(); return START_NOT_STICKY; }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        alive = false;
        self = null;
        if (!P.on()) watch(this);
        h.removeCallbacksAndMessages(null);
        try { unregisterReceiver(rx); } catch (IllegalArgumentException ignored) { }
        if (cpu.isHeld()) cpu.release();
        super.onDestroy();
    }

    private void channels() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel k = new NotificationChannel(CH_KEEP, "Always-on is running", NotificationManager.IMPORTANCE_MIN);
        k.setShowBadge(false);
        NotificationChannel s = new NotificationChannel(CH_SHOW, "Show always-on", NotificationManager.IMPORTANCE_HIGH);
        s.setSound(null, null);
        s.enableVibration(false);
        s.setShowBadge(false);
        nm.createNotificationChannel(k);
        nm.createNotificationChannel(s);
    }

    @SuppressWarnings("deprecation")
    private Notification.Builder builder(String ch) {
        return Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, ch)
                : new Notification.Builder(this).setPriority(CH_KEEP.equals(ch) ? Notification.PRIORITY_MIN : Notification.PRIORITY_MAX);
    }

    static int immutable() { return Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0; }

    private void foreground() {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, Home.class), immutable());
        Notification n = builder(CH_KEEP).setSmallIcon(R.drawable.ic_bloom).setContentTitle("Always-on is running")
                .setContentText("Your wallpaper stays awake when the screen turns off").setContentIntent(open)
                .setOngoing(true).setShowWhen(false).build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(ID_KEEP, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(ID_KEEP, n);
        } catch (RuntimeException e) { // Android may refuse this after it restarts us itself; crashing would end the restarts too
            android.util.Log.w("Bloom", "not in the foreground", e);
        }
    }

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(a)) screenOff();
            else if (Intent.ACTION_USER_PRESENT.equals(a)) {
                Shuffle.opened();
                if (launching && launchLocked) cancelLaunch(); // unlocked by the user before the clock came up
                AodActivity v = AodActivity.current;
                // With no lock screen set, Android sends this every time the screen lights, including for us.
                if (v != null && !v.preview && v.overLock) v.unlocked();
            } else if (!lighting && !launching) { // the user woke the phone first
                P.set(P.DARK, false);
                cancelLaunch();
            }
        }
    };

    private void cancelLaunch() {
        h.removeCallbacksAndMessages(null);
        waiting = false;
        launching = lighting = false;
        clearShow();
        if (cpu.isHeld()) cpu.release();
    }

    private void screenOff() {
        App.log("screen off");
        Shuffle.dark(this);
        h.removeCallbacks(heal);
        h.removeCallbacks(sure);
        AodActivity v = AodActivity.current;
        if (v != null && (v.preview || !v.seen)) { // only a preview, or it opened behind the lock screen and nobody saw it
            v.leave();
            v = null;
        }
        if (v != null) {
            if (launching) cancelLaunch();
            boolean wasLit = v.lit && !v.preview;
            if (wasLit && P.i(P.POWER, 0) == 0) {
                // The power key leads from always-on to the phone's own lock screen.
                v.leave();
                cpu.acquire(3000); // or the processor may sleep before the wake below runs
                h.postDelayed(this::wake, 20);
                // Some phones refuse that wake. Then the screen would stay black for good: open it afresh.
                h.postDelayed(() -> { if (!pm.isInteractive()) { App.note("screen did not light, opening again"); if (AodActivity.current != null) AodActivity.current.leave(); start(); } }, 1300);
            } else {
                v.leave();
                if (wasLit) P.set(P.DARK, true); // the user chose a fully dark screen for this press
            }
            return;
        }
        // A lock in the middle of an attempt means power was pressed again: that attempt is void, so begin a new one.
        healing = false;
        start();
    }

    private void start() {
        String why = whyNot(this);
        if (why != null) { App.note("not shown: " + why); return; }
        cancelLaunch();
        offAt = SystemClock.elapsedRealtime();
        waiting = true;
        cpu.acquire(LOCK_WAIT + 10_000);
        h.postDelayed(waitForLock, 16);
    }

    /**
     * Turning the screen on again before the phone has locked itself would cancel that lock and
     * leave the phone open behind the clock. So a phone with a PIN is always allowed to lock first.
     */
    private final Runnable waitForLock = new Runnable() {
        @Override public void run() {
            App.log("check interactive=" + pm.isInteractive() + " secure=" + secure() + " locked=" + km.isKeyguardLocked());
            if (pm.isInteractive()) { // some phones report the screen as on until their closing animation ends
                if (SystemClock.elapsedRealtime() - offAt < 1500) h.postDelayed(this, 30); else cancelLaunch();
                return;
            }
            if (secure() && !locked()) {
                if (SystemClock.elapsedRealtime() - offAt > LOCK_WAIT) {
                    App.note("phone did not lock itself in time");
                    P.set(P.SLOW_LOCK, true);
                    cancelLaunch();
                } else h.postDelayed(this, 30);
                return;
            }
            if (P.b(P.SLOW_LOCK, false)) P.set(P.SLOW_LOCK, false);
            waiting = false;
            launch();
        }
    };

    private boolean locked() { return km.isKeyguardLocked() || Build.VERSION.SDK_INT >= 22 && km.isDeviceLocked(); }
    private boolean secure() { return Build.VERSION.SDK_INT >= 23 ? km.isDeviceSecure() : km.isKeyguardSecure(); }

    static boolean canOverlay(Context c) { return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c); }

    static boolean canFullScreen(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 24 && !nm.areNotificationsEnabled()) return false;
        return Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent();
    }

    static Intent aod(Context c) {
        return new Intent(c, AodActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_NO_USER_ACTION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
    }

    private void launch() {
        launching = true;
        launchAt = SystemClock.elapsedRealtime();
        launchLocked = km.isKeyguardLocked();
        opened = false;
        int last = P.i(P.ROUTE, 0);
        if (last == 2 && !healing) { // the silent way gets a moment first: it may work again, and it does not flash the lock screen
            route = "directly";
            if (canOverlay(this)) direct();
            h.postDelayed(this::stubborn, 280);
            return;
        }
        if (canOverlay(this)) {
            route = "directly";
            direct();
            h.postDelayed(() -> { if (!coming()) fullScreen(); verdict(); }, last == 1 ? 60 : 420);
        } else {
            fullScreen();
            verdict();
        }
    }

    /** The silent way is on the screen or about to be: opening a second time would only make it jump. */
    private void stubborn() {
        if (coming()) h.postDelayed(() -> { if (launching) wakeThenOpen(); }, 1500); else wakeThenOpen();
    }

    /** Always-on is on its way: the wallpaper behind it keeps the dark scene. */
    static boolean busy() { return self != null && (self.launching || self.waiting); }

    private static boolean coming() { AodActivity v = AodActivity.current; return v != null && v.lit && v.begun(); }

    private void direct() {
        if (App.simulateBlock() && !pm.isInteractive()) return;
        try { startActivity(aod(this)); } catch (RuntimeException e) { android.util.Log.w("Bloom", "direct launch failed", e); }
    }

    private void verdict() { verdict(1100); }
    private void verdict(int ms) {
        h.postDelayed(() -> {
            if (ms > 1000 && coming()) { verdict(900); return; } // slow, but on its way
            // A phone that blocks everything should not light up for nothing at every lock, so after a few
            // failures in a row this route rests. The two silent ones are still tried every time.
            boolean rest = P.i(P.FAILS, 0) >= REST_AFTER && System.currentTimeMillis() - P.sp.getLong(P.FAILED_AT, 0) < REST;
            if (rest || healing) { if (rest) P.set(P.BLOCKED, true); done("blocked by the phone"); }
            else wakeThenOpen();
        }, ms);
    }

    @SuppressWarnings("deprecation")
    private void wakeThenOpen() {
        App.log("lighting the screen first");
        clearShow();
        lighting = true;
        route = "after lighting the screen";
        launchAt = SystemClock.elapsedRealtime();
        try {
            pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "bloom:open").acquire(2500);
        } catch (RuntimeException e) { android.util.Log.w("Bloom", "wake failed", e); }
        h.postDelayed(() -> {
            if (AodActivity.current != null) AodActivity.current.leave(); // stuck behind the lock screen
            direct();
        }, 250);
        h.postDelayed(() -> { String r = route; fullScreen(); route = r; }, 1000);
        h.postDelayed(() -> {
            lighting = false;
            P.set(P.ROUTE, 0);
            P.set(P.FAILS, P.i(P.FAILS, 0) + 1);
            P.sp.edit().putLong(P.FAILED_AT, System.currentTimeMillis()).apply();
            P.set(P.BLOCKED, true);
            if (AodActivity.current != null) AodActivity.current.leave();
            done("blocked by the phone, even with the screen lit");
        }, 2400);
    }

    /** The clock is in front of the user: settle the attempt at once, and remember the route that worked. */
    static void arrived() {
        boolean first = !opened;
        opened = true;
        AodService s = self;
        if (s == null || !first || !s.launching) return;
        int r = s.lighting ? 2 : "by notification".equals(s.route) ? 1 : 0;
        if (P.i(P.ROUTE, 0) != r) P.set(P.ROUTE, r);
        if (P.i(P.FAILS, 0) != 0) P.set(P.FAILS, 0);
        s.h.removeCallbacksAndMessages(null);
        s.lighting = false;
        s.done("opened " + s.route);
    }

    private void done(String result) {
        App.note(result);
        launching = false;
        clearShow();
        if (cpu.isHeld()) cpu.release();
        guard();
        if (!opened) BloomWallpaper.settled();
    }

    /** One look a little later: a dark screen with no clock on it, after an attempt that went well, is put right. */
    private void guard() {
        if (!opened) return;
        h.removeCallbacks(heal);
        h.postDelayed(heal, 2500);
    }

    private void fullScreen() {
        App.log("full-screen route");
        route = "by notification";
        if (!canFullScreen(this) || App.simulateBlock()) return;
        PendingIntent pi = PendingIntent.getActivity(this, 1, aod(this), immutable() | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = builder(CH_SHOW).setSmallIcon(R.drawable.ic_bloom).setContentTitle("Always-on")
                .setCategory(Notification.CATEGORY_ALARM).setFullScreenIntent(pi, true).setAutoCancel(true).build();
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(ID_SHOW, n);
    }

    private void clearShow() { clearShow(this); }
    static void clearShow(Context c) { ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).cancel(ID_SHOW); }

    @SuppressWarnings("deprecation")
    private void wake() {
        App.log("wake to lock screen");
        try {
            pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "bloom:wake").acquire(800);
        } catch (RuntimeException e) { android.util.Log.w("Bloom", "wake failed", e); }
    }

    /** All the reasons not to light the screen right now. Also re-checked every minute while it is lit. */
    /** Always-on will take over this dark screen, so the wallpaper may already wait in its dark scene. */
    static boolean willShow(Context c) { return self != null && shouldShow(c); }

    static boolean shouldShow(Context c) { return whyNot(c) == null; }

    /** The rule that keeps the clock away at this moment, in the user's words, or null when it may show. */
    static String whyNot(Context c) {
        if (!P.on()) return "Bloom is off";
        // Without either permission Android blocks the clock, and trying would only light up an open home screen.
        if (!canOverlay(c) && !canFullScreen(c)) return "it still needs your permission: open Create and tap Allow";
        AudioManager am = (AudioManager) c.getSystemService(AUDIO_SERVICE);
        if (am != null && am.getMode() != AudioManager.MODE_NORMAL) return "a call is active";
        Calendar n = Calendar.getInstance();
        if (P.inNight(n.get(Calendar.HOUR_OF_DAY) * 60 + n.get(Calendar.MINUTE))) return "quiet hours are running";
        int[] b = battery(c);
        if (b[1] == 1) return null;
        if (P.b(P.CHARGE_ONLY, false)) return "it is set to show only while charging";
        int min = P.i(P.MIN_BATT, 15);
        return min > 0 && b[0] <= min ? "battery is at or below " + min + "%" : null;
    }

    /** {percent, plugged in ? 1 : 0} */
    static int[] battery(Context c) {
        Intent i = c.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return new int[]{100, 0};
        int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100), s = Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
        return new int[]{Math.round(l * 100f / s), i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 ? 1 : 0};
    }
}
