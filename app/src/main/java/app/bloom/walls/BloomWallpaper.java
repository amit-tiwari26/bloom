package app.bloom.walls;

import android.app.KeyguardManager;
import android.app.WallpaperColors;
import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;
import java.util.ArrayList;

/** The live wallpaper: the lock scene while the phone is locked, the home scene once it is open, and the move between them. */
public class BloomWallpaper extends WallpaperService {
    private static final ArrayList<Scene> all = new ArrayList<>();

    /** The design or a setting changed: every running copy takes it over at once. */
    static void changed() { changed(true); }
    /** Telling the phone about new colours makes it redraw its own menus, so a change at every unlock keeps quiet. */
    static void changed(boolean tell) { for (Scene s : all) s.reload(tell); }

    static void settled() { for (Scene s : all) s.settle(true); }

    /** Whether Bloom is the phone's wallpaper now. */
    static boolean active(Context c) {
        try {
            WallpaperInfo i = WallpaperManager.getInstance(c).getWallpaperInfo();
            return i != null && c.getPackageName().equals(i.getPackageName());
        } catch (RuntimeException e) { return false; }
    }

    @Override public Engine onCreateEngine() { return new Scene(); }

    @SuppressWarnings("deprecation")
    private final class Scene extends Engine {
        private Stage stage;
        private KeyguardManager km;
        private PowerManager pm;
        private boolean registered, fixed;
        private WallpaperColors colors;
        private final Handler h = new Handler(Looper.getMainLooper());

        private final BroadcastReceiver rx = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                String a = String.valueOf(i.getAction());
                switch (a) {
                    // The next time the screen lights, the scene opens up from the dark one.
                    case Intent.ACTION_SCREEN_OFF: if (!isPreview()) Shuffle.dark(c); stage.scene(AodService.willShow(c) ? Look.AOD : Look.LOCK, false); stage.paint(); break;
                    case Intent.ACTION_USER_PRESENT: Shuffle.opened(); stage.scene(Look.HOME, !AodActivity.handed()); break;
                    case Intent.ACTION_SCREEN_ON: settle(true); if (!isPreview()) Shuffle.due(c); break;
                    case PowerManager.ACTION_POWER_SAVE_MODE_CHANGED: saver(); break;
                    default: stage.refresh(); if (!isPreview()) Shuffle.quiet(c);
                }
            }
        };

        @Override public void onCreate(SurfaceHolder sh) {
            super.onCreate(sh);
            sh.setFormat(PixelFormat.RGBA_8888);
            setOffsetNotificationsEnabled(true);
            km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            pm = (PowerManager) getSystemService(POWER_SERVICE);
            stage = new Stage(BloomWallpaper.this);
            stage.calm = true;
            size();
            stage.scene(isPreview() || !km.isKeyguardLocked() ? Look.HOME : Look.LOCK, false);
            all.add(this);
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            for (String s : new String[]{Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT, Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, PowerManager.ACTION_POWER_SAVE_MODE_CHANGED}) f.addAction(s);
            registerReceiver(rx, f);
            registered = true;
            reload(true);
        }

        private void size() {
            android.util.DisplayMetrics m = new android.util.DisplayMetrics();
            ((android.view.WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
            float k = Live.Surf.scale(Math.min(m.widthPixels, m.heightPixels));
            try { if (k < 1) getSurfaceHolder().setFixedSize(Math.round(m.widthPixels * k), Math.round(m.heightPixels * k)); else if (fixed) getSurfaceHolder().setSizeFromLayout(); fixed = k < 1; } catch (RuntimeException ignored) { }
        }

        @Override public void onDesiredSizeChanged(int w, int hh) { size(); }

        void reload(boolean tell) {
            stage.look(P.look());
            saver();
            colors = null;
            if (tell && Build.VERSION.SDK_INT >= 27) h.post(this::notifyColorsChanged);
        }

        private void saver() { stage.still(pm.isPowerSaveMode()); }

        private void settle(boolean animate) {
            if (isPreview()) return;
            stage.scene(!pm.isInteractive() || AodService.busy() ? Look.AOD : km.isKeyguardLocked() ? Look.LOCK : Look.HOME, animate && !AodActivity.handed());
        }

        @Override public Bundle onCommand(String a, int x, int y, int z, Bundle e, boolean r) {
            if ("android.wallpaper.keyguardgoingaway".equals(a)) stage.scene(Look.HOME, !AodActivity.handed());
            else if ("android.wallpaper.wakingup".equals(a)) settle(true);
            return super.onCommand(a, x, y, z, e, r);
        }

        @Override public void onVisibilityChanged(boolean v) { if (v) settle(true); stage.visible(v); }
        @Override public void onOffsetsChanged(float x, float y, float sx, float sy, int px, int py) { if (sx > 0 && sx < 1) stage.page((x - .5f) * .7f); }
        @Override public void onSurfaceChanged(SurfaceHolder s, int f, int w, int hh) { super.onSurfaceChanged(s, f, w, hh); stage.attach(s.getSurface(), w, hh); }
        @Override public void onSurfaceRedrawNeeded(SurfaceHolder s) { stage.drawNow(); }
        @Override public void onSurfaceDestroyed(SurfaceHolder s) { stage.detach(); super.onSurfaceDestroyed(s); }

        @Override public WallpaperColors onComputeColors() {
            if (Build.VERSION.SDK_INT < 27) return null;
            if (colors == null) {
                Bitmap b = Catalog.thumb(BloomWallpaper.this, P.look().pack[Look.HOME]);
                if (b != null) colors = WallpaperColors.fromBitmap(b);
            }
            return colors;
        }

        @Override public void onDestroy() {
            all.remove(this);
            if (registered) { registered = false; unregisterReceiver(rx); }
            stage.close();
            super.onDestroy();
        }
    }
}
