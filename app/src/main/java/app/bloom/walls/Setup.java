package app.bloom.walls;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The permissions a phone needs before the clock can appear, including each maker's hidden switches. */
final class Setup {
    static final class Step {
        final String title, why;
        final boolean done, needed;
        final Runnable go;
        Step(String title, String why, boolean done, boolean needed, Runnable go) { this.title = title; this.why = why; this.done = done; this.needed = needed; this.go = go; }
    }

    static List<Step> steps(Activity a) {
        List<Step> l = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 23)
            l.add(new Step("Display over other apps", Build.VERSION.SDK_INT >= 33
                    ? "Lets the clock open when the screen turns off. If the switch is greyed out: open App info, tap ⋮ at the top, then Allow restricted settings."
                    : "Lets the clock open when the screen turns off.",
                    AodService.canOverlay(a), true, () -> open(a, new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg(a)), new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))));
        if (Build.VERSION.SDK_INT >= 33)
            l.add(new Step("Notifications", "Keeps Bloom running, and gives it a second way to show the clock.", notifs(a), true, () -> {
                if (P.b("askedNotif", false)) open(a, new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
                else { P.set("askedNotif", true); a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1); }
            }));
        if (Build.VERSION.SDK_INT >= 23)
            l.add(new Step("Run without battery limits", "Stops the phone from closing Bloom overnight.", unlimited(a), true, () -> battery(a)));
        if (Build.VERSION.SDK_INT >= 34 && !((NotificationManager) a.getSystemService(Context.NOTIFICATION_SERVICE)).canUseFullScreenIntent())
            l.add(new Step("Full-screen notifications", "A second way for the clock to open when the phone blocks the first.", false, true, () -> open(a,
                    new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg(a)), new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()))));
        if (is("xiaomi", "redmi", "poco")) {
            // Xiaomi keeps these two apart from Android's own permissions, but does say whether they are on.
            Boolean lock = miui(a, 10020), pop = miui(a, 10021);
            if (lock != null) l.add(new Step("Show on Lock screen", "Xiaomi's own switch. Without it the clock opens behind the lock screen. Open Other permissions and allow it.", lock, true, () -> maker(a)));
            if (pop != null) l.add(new Step("Open windows in the background", "Also in Other permissions: Display pop-up windows while running in the background.", pop, true, () -> maker(a)));
        }
        if (is("vivo", "iqoo")) {
            Boolean lock = vivo(a, "control_locked_screen_action"), pop = vivo(a, "start_bg_activity");
            if (lock != null) l.add(new Step("Display on lock screen", "vivo's own switch, in Permissions. Without it the clock stays behind the lock screen.", lock, true, () -> maker(a)));
            if (pop != null) l.add(new Step("Background pop-ups", "Also in Permissions. Without it the clock opens only just after you used Bloom.", pop, true, () -> maker(a)));
        }
        String[] m = maker();
        if (m != null) l.add(new Step(m[0], m[1], P.b(P.OEM_DONE, false) && P.b(P.SEEN, false) && !P.b(P.BLOCKED, false), false, () -> { P.set(P.OEM_DONE, true); maker(a); }));
        return l;
    }

    /** Whether one of Xiaomi's private switches is on, or null when this phone does not say. */
    private static Boolean miui(Context c, int op) {
        try {
            Object o = c.getSystemService(Context.APP_OPS_SERVICE);
            Object r = android.app.AppOpsManager.class.getMethod("checkOpNoThrow", int.class, int.class, String.class).invoke(o, op, android.os.Process.myUid(), c.getPackageName());
            return (Integer) r == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Exception | LinkageError e) { return null; }
    }

    /** The same for vivo: its permission manager answers with 0 for allowed. */
    private static Boolean vivo(Context c, String table) {
        try (android.database.Cursor q = c.getContentResolver().query(Uri.parse("content://com.vivo.permissionmanager.provider.permission/" + table), null, "pkgname = ?", new String[]{c.getPackageName()}, null)) {
            if (q == null || !q.moveToFirst()) return null;
            int i = q.getColumnIndex("currentstate");
            return i < 0 ? null : q.getInt(i) == 0;
        } catch (RuntimeException e) { return null; }
    }

    static boolean guessesProximity() { return is("oppo", "realme", "oneplus", "vivo", "iqoo"); }

    static String report(Activity a) {
        StringBuilder b = new StringBuilder("Bloom ").append(BuildConfig.VERSION_NAME).append("\n").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append(" (").append(Build.DISPLAY).append(")\n");
        b.append("On: ").append(P.on()).append(", lock: ").append(P.b(P.LOCK, true)).append(", blocked: ").append(P.b(P.BLOCKED, false)).append(", ever shown: ").append(P.b(P.SEEN, false)).append(", route: ").append(P.i(P.ROUTE, 0)).append(", fails: ").append(P.i(P.FAILS, 0)).append(", service: ").append(AodService.alive).append("\n");
        for (Step s : steps(a)) b.append(s.done ? "[x] " : "[ ] ").append(s.title).append("\n");
        String why = AodService.whyNot(a);
        if (why != null) b.append("Resting because ").append(why).append("\n");
        return b.append("\n").append(P.s(P.NOTES, "No results yet")).toString();
    }

    static boolean ready(Activity a) {
        for (Step s : steps(a)) if (s.needed && !s.done) return false;
        return true;
    }

    static boolean notifs(Context c) {
        return Build.VERSION.SDK_INT < 24 || ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).areNotificationsEnabled();
    }

    static boolean unlimited(Context c) {
        return Build.VERSION.SDK_INT < 23 || ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).isIgnoringBatteryOptimizations(c.getPackageName());
    }

    @SuppressLint("BatteryLife")
    private static void battery(Activity a) {
        open(a, new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg(a)), new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
    }

    static Uri pkg(Context c) { return Uri.parse("package:" + c.getPackageName()); }

    private static String steps(String... s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length; i++) b.append(i == 0 ? "" : "\n").append(i + 1).append(". ").append(s[i]);
        return b.toString();
    }

    private static String brand() { return BuildConfig.DEBUG && !P.s("simBrand", "").isEmpty() ? P.s("simBrand", "") : (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.ROOT); }
    private static boolean is(String... n) { String b = brand(); for (String s : n) if (b.contains(s)) return true; return false; }

    /** {title, instructions} for makers that add their own switches, otherwise null. */
    static String[] maker() {
        if (is("xiaomi", "redmi", "poco")) return new String[]{"Xiaomi, Redmi and POCO steps", steps("In Other permissions, allow Show on Lock screen.", "There too, allow Display pop-up windows while running in the background.", "In App info, turn on Autostart.", "Set Battery saver to No restrictions.")};
        if (is("vivo", "iqoo")) return new String[]{"vivo and iQOO steps", steps("In Permissions, allow Display on lock screen.", "There too, allow Background pop-ups and Autostart.", "In Settings, Battery, allow high background power use for Bloom.")};
        if (is("oppo", "realme", "oneplus")) return new String[]{"OPPO, realme and OnePlus steps", steps("Tap Open, then Battery usage.", "Turn on Allow auto launch and Allow background activity.", "Go back and open Permissions. If you see Display on lock screen or Floating windows, allow them.", "In recent apps, tap the menu on Bloom and choose Lock.")};
        if (is("tecno", "infinix", "itel")) return new String[]{"Tecno, Infinix and itel steps", steps("In Phone Master, turn on Auto-start for Bloom.", "In App info, Battery, allow background use.")};
        if (is("samsung")) return new String[]{"Samsung steps", steps("In Settings, Battery, open Background usage limits.", "Open Never auto sleeping apps and add Bloom.", "If the phone has its own Always On Display, turn that off.")};
        if (is("huawei", "honor")) return new String[]{"Huawei and HONOR steps", steps("In App launch, switch Bloom to manual.", "Allow all three options.")};
        if (is("asus", "lava", "micromax", "lenovo", "meizu", "nubia", "zte", "motorola", "nokia", "hmd")) return new String[]{"Background use", steps("In App info, Battery, choose Unrestricted.", "If your phone has an Auto-start list, turn Bloom on in it.")};
        return null;
    }

    private static Intent comp(String p, String c) { return new Intent().setComponent(new ComponentName(p, c)); }

    private static void maker(Activity a) {
        Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg(a));
        if (is("xiaomi", "redmi", "poco"))
            open(a, new Intent("miui.intent.action.APP_PERM_EDITOR").setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity").putExtra("extra_pkgname", a.getPackageName()),
                    new Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", a.getPackageName()), info);
        else if (is("vivo", "iqoo"))
            open(a, comp("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity").setAction("secure.intent.action.softPermissionDetail").putExtra("packagename", a.getPackageName()),
                    comp("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"), info);
        else if (is("tecno", "infinix", "itel"))
            open(a, comp("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"), info);
        else if (is("huawei", "honor"))
            open(a, comp("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    comp("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"), info);
        else open(a, info);
    }

    /** Tries each screen in turn; makers move and lock these between versions. */
    static void open(Activity a, Intent... tries) {
        for (Intent i : tries) try { a.startActivity(i); return; } catch (RuntimeException ignored) { }
        try { a.startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (RuntimeException ignored) { }
    }
}
