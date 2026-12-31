package app.bloom.walls;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/** The app's own icon on the home screen, one of four. */
final class Icons {
    static final String[] NAMES = {"Flower", "Drop", "Letter B", "Ring"};
    static final int[] ART = {R.drawable.icon_0, R.drawable.icon_1, R.drawable.icon_2, R.drawable.icon_3};
    /** The first keeps the name the app always had, so an icon already on a home screen stays where it is. */
    private static final String[] DOOR = {"MainActivity", "IconDrop", "IconB", "IconRing"};

    /** The phone's own wallpaper screen is open and will come back here. */
    static boolean away;

    static int now() { return Math.max(0, Math.min(DOOR.length - 1, P.i(P.ICON, 0))); }

    private static ComponentName door(Context c, int i) { return new ComponentName(c, "app.bloom.walls." + DOOR[i]); }

    private static boolean open(Context c, int i) {
        int s = c.getPackageManager().getComponentEnabledSetting(door(c, i));
        return s == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT ? i == 0 : s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
    }

    /** The new one is put up before the old one is taken down, so the app is never without an icon. */
    private static void apply(Context c) {
        int k = now();
        try {
            if (!open(c, k)) c.getPackageManager().setComponentEnabledSetting(door(c, k), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            for (int i = 0; i < DOOR.length; i++) if (i != k && open(c, i)) c.getPackageManager().setComponentEnabledSetting(door(c, i), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        } catch (RuntimeException e) { android.util.Log.w("Bloom", "icon", e); }
    }

    /** Android closes an app whose icon is swapped while it is open. So the swap waits until the user has left it. */
    static void watch(Application a) {
        Handler h = new Handler(Looper.getMainLooper());
        a.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            private int up;
            private final Runnable swap = () -> { if (up == 0) apply(a); };
            @Override public void onActivityStarted(Activity x) { up++; away = false; h.removeCallbacks(swap); }
            @Override public void onActivityStopped(Activity x) { up--; if (up == 0 && !away && x instanceof MainActivity && !x.isChangingConfigurations()) h.postDelayed(swap, 500); }
            @Override public void onActivityCreated(Activity x, Bundle b) { }
            @Override public void onActivityResumed(Activity x) { }
            @Override public void onActivityPaused(Activity x) { }
            @Override public void onActivitySaveInstanceState(Activity x, Bundle b) { }
            @Override public void onActivityDestroyed(Activity x) { }
        });
    }
}
