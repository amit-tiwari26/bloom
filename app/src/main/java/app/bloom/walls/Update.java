package app.bloom.walls;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tells the user about a new release and installs it from inside the app. It is the only thing in Bloom that goes online:
 * it asks GitHub for the number of the newest release, and downloads that release when the user taps Update.
 * Android itself checks that the new file carries the same signature.
 */
public class Update extends JobService {
    static final String SHOW = "update";
    private static final String HOME = "https://github.com/amit-tiwari26/bloom/releases", CH = "update";
    private static final int JOB = 8, NOTE = 3;
    private static final Pattern TAG = Pattern.compile("/releases/tag/v(\\d+(?:\\.\\d+){1,3})$");
    private static final Handler ui = new Handler(Looper.getMainLooper());

    // ---------------------------------------------------------------- is there a newer one

    /** A private build brings its own wallpapers, and a public release cannot replace it. */
    private static boolean own() { return BuildConfig.VERSION_CODE >= 1000; }

    static boolean newer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = (i < x.length ? Integer.parseInt(x[i]) : 0) - (i < y.length ? Integer.parseInt(y[i]) : 0);
            if (d != 0) return d > 0;
        }
        return false;
    }

    /** The version that waits to be installed, or null. */
    static String waiting() {
        String v = P.s(P.UPDATE, "");
        return !v.isEmpty() && newer(v, BuildConfig.VERSION_NAME) ? v : null;
    }

    /** GitHub answers "latest" with a redirect whose address ends in the version. Nothing about the phone or the user is sent. */
    private static boolean ask() {
        HttpURLConnection c = null;
        try {
            c = open(HOME + "/latest");
            c.setInstanceFollowRedirects(false);
            c.setRequestMethod("HEAD");
            c.getResponseCode();
            String to = c.getHeaderField("Location");
            Matcher m = TAG.matcher(to == null ? "" : to);
            if (!m.find()) return false;
            P.set(P.UPDATE, m.group(1));
            return true;
        } catch (IOException | RuntimeException e) { App.log("update check: " + e); return false; }
        finally { if (c != null) c.disconnect(); }
    }

    private static HttpURLConnection open(String u) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(12000); c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "Bloom");
        return c;
    }

    /** Looks once in the background; done gets false when GitHub could not be reached. */
    static void check(Result done) { new Thread(() -> { boolean ok = ask(); ui.post(() -> done.got(ok)); }).start(); }
    interface Result { void got(boolean ok); }

    // ---------------------------------------------------------------- twice a day, also with the app closed

    static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        try {
            if (!P.b(P.UPDATES, true)) { js.cancel(JOB); return; }
            for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == JOB) return;
            js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Update.class)).setPeriodic(12 * 3600_000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
        } catch (RuntimeException e) { android.util.Log.w("Bloom", "no update job", e); }
    }

    @Override public boolean onStartJob(JobParameters p) {
        check(ok -> {
            String v = waiting();
            if (v != null && !v.equals(P.s(P.UPDATE_TOLD, ""))) { P.set(P.UPDATE_TOLD, v); tell(this, "Bloom " + v + " is available", "Tap to update", true); }
            jobFinished(p, !ok);
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) { return true; }

    @SuppressWarnings("deprecation")
    private static void tell(Context c, String title, String text, boolean ask) {
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CH, "New versions", NotificationManager.IMPORTANCE_HIGH));
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (ask) i.putExtra(SHOW, true);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH) : new Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH);
        nm.notify(NOTE, b.setSmallIcon(R.drawable.ic_bloom).setContentTitle(title).setContentText(text).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, NOTE, i, PendingIntent.FLAG_UPDATE_CURRENT | AodService.immutable())).build());
    }

    /** Android closes an app to replace it, so the new one says that it is ready. */
    static void replaced(Context c) {
        clean(c);
        if (P.s(P.UPDATE_GO, "").isEmpty()) return;
        P.set(P.UPDATE_GO, "");
        tell(c, "Bloom is updated", "Version " + BuildConfig.VERSION_NAME + " is ready. Tap to open.", false);
    }

    // ---------------------------------------------------------------- the popup

    /** Set while the popup is open, so the installer can answer it. */
    private static Update.Box box;

    static final class Box {
        private final Activity a;
        private final FrameLayout root;
        private final String v;
        private FrameLayout sheet;
        private boolean busy, granting;
        private volatile boolean stop;

        Box(Activity a, FrameLayout root, String v) { this.a = a; this.root = root; this.v = v; box = this; first(); }

        private LinearLayout page(String title, String text) {
            if (sheet != null) root.removeView(sheet);
            LinearLayout p = Use.open(a, root);
            sheet = (FrameLayout) p.getParent();
            p.addView(Ui.text(a, title, 22, Ui.Type.bold, 0xFFFFFFFF));
            TextView t = Ui.text(a, text, 15, Ui.Type.medium, 0xD9FFFFFF);
            p.addView(t, Ui.top(t, 8));
            return p;
        }

        private void first() {
            if (own()) {
                LinearLayout p = page("Bloom " + v + " is out", "This copy has your own set of wallpapers, so it needs its own new APK. The public one cannot replace it.");
                Use.choice(a, p, "OK", null, true, this::later);
                return;
            }
            LinearLayout p = page("Bloom " + v + " is available", "You have " + BuildConfig.VERSION_NAME + ". Your wallpapers and settings stay.");
            Use.choice(a, p, "Update", "Download and install, about 45 MB", true, this::go);
            Use.choice(a, p, "What's new", null, false, () -> web(HOME + "/tag/v" + v));
            Use.choice(a, p, "Later", null, false, this::later);
        }

        /** Asked again after a day, or at once from Settings. */
        private void later() { P.set(P.UPDATE_LATER, v + " " + System.currentTimeMillis()); close(); }

        boolean open() { return sheet != null; }

        boolean close() {
            if (sheet == null) return false;
            stop = true;
            P.set(P.UPDATE_GO, "");
            root.removeView(sheet);
            sheet = null;
            if (box == this) box = null;
            return true;
        }

        private void web(String u) { try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (RuntimeException ignored) { } }

        /** Since Android 8 the user allows each app once to install updates. */
        void go() {
            if (busy) return;
            P.set(P.UPDATE_GO, v); // some phones restart the app when the switch is turned on
            if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
                LinearLayout p = page("One switch first", "Android asks this once. Turn on \"Allow from this source\" for Bloom, then come back.");
                Use.choice(a, p, "Open the switch", null, true, () -> {
                    granting = true;
                    try { a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))); }
                    catch (RuntimeException e) { failed("This phone has no such switch."); }
                });
                Use.choice(a, p, "Later", null, false, this::later);
                return;
            }
            load();
        }

        /** Back from the switch. */
        void back() { if (granting && Build.VERSION.SDK_INT >= 26 && a.getPackageManager().canRequestPackageInstalls()) { granting = false; load(); } }

        private void load() {
            busy = true; stop = false;
            LinearLayout p = page("Downloading Bloom " + v, "Starting");
            TextView t = (TextView) p.getChildAt(1);
            Use.choice(a, p, "Cancel", null, false, this::later);
            Context c = a.getApplicationContext();
            new Thread(() -> {
                String bad;
                try { fetch(c, t); if (stop) return; ui.post(() -> t.setText("Tap Update when Android asks.")); install(c); return; }
                catch (IOException e) { App.note("update: " + e); bad = "The download did not finish. Check your connection and try again."; }
                catch (RuntimeException e) { App.note("update: " + e); bad = "The file could not be installed here."; }
                String s = bad;
                ui.post(() -> { if (!stop) failed(s); });
            }).start();
        }

        private void fetch(Context c, TextView t) throws IOException {
            File f = file(c);
            HttpURLConnection k = Update.open(HOME + "/download/v" + v + "/Bloom.apk");
            try {
                if (k.getResponseCode() != 200) throw new IOException("answer " + k.getResponseCode());
                long all = k.getContentLength(), got = 0, told = 0;
                try (InputStream in = k.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                    byte[] b = new byte[1 << 16];
                    for (int n; !stop && (n = in.read(b)) > 0; ) {
                        out.write(b, 0, n); got += n;
                        if (got - told < 400_000 && got != all) continue;
                        told = got;
                        String s = all > 0 ? got * 100 / all + "%  \u00b7  " + (got >> 20) + " of " + (all >> 20) + " MB" : (got >> 20) + " MB";
                        ui.post(() -> t.setText(s));
                    }
                }
                if (stop) { clean(c); return; }
                if (all > 0 && got != all) throw new IOException("only " + got + " of " + all);
            } finally { k.disconnect(); }
            PackageInfo i = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
            if (i == null || !c.getPackageName().equals(i.packageName)) throw new IOException("not a Bloom file");
        }

        private void install(Context c) throws IOException {
            File f = file(c);
            PackageInstaller pi = c.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams q = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            q.setAppPackageName(c.getPackageName());
            q.setSize(f.length());
            int id = pi.createSession(q);
            try (PackageInstaller.Session s = pi.openSession(id)) {
                try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("bloom", 0, f.length())) {
                    byte[] b = new byte[1 << 16];
                    for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                    s.fsync(out);
                }
                int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0); // the installer adds its answer
                s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Answer.class), flags).getIntentSender());
            }
        }

        void failed(String why) {
            busy = false;
            P.set(P.UPDATE_GO, "");
            if (sheet == null || a.isDestroyed()) return;
            LinearLayout p = page("Not updated yet", why);
            Use.choice(a, p, "Try again", null, true, this::go);
            Use.choice(a, p, "Download in the browser", null, false, () -> web(HOME + "/download/v" + v + "/Bloom.apk"));
            Use.choice(a, p, "Later", null, false, this::later);
        }
    }

    private static File file(Context c) { return new File(c.getCacheDir(), "update.apk"); }
    static void clean(Context c) { File f = file(c); if (f.exists() && !f.delete()) App.log("update file stays"); }

    /** Shows the popup when there is something to say. Null when there is not. */
    static Box show(Activity a, FrameLayout root, boolean now) {
        String v = waiting();
        if (v == null) return null;
        boolean going = v.equals(P.s(P.UPDATE_GO, ""));
        if (!now && !going) {
            String[] l = P.s(P.UPDATE_LATER, "").split(" ");
            if (l.length == 2 && l[0].equals(v) && System.currentTimeMillis() - Long.parseLong(l[1]) < 24 * 3600_000L) return null;
        }
        P.set(P.UPDATE_TOLD, v);
        ((NotificationManager) a.getSystemService(NOTIFICATION_SERVICE)).cancel(NOTE);
        Box b = new Box(a, root, v);
        if (going && !own() && Build.VERSION.SDK_INT >= 26 && a.getPackageManager().canRequestPackageInstalls()) b.go();
        return b;
    }

    /** What Android's installer answers: first a question for the user, then how it went. */
    public static class Answer extends BroadcastReceiver {
        @SuppressWarnings("deprecation")
        @Override public void onReceive(Context c, Intent i) {
            int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent q = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (q != null) try { c.startActivity(q.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (RuntimeException e) { App.note("update: " + e); }
            }
            if (s == PackageInstaller.STATUS_SUCCESS) return;
            App.note("update answer " + s + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            if (box != null) box.failed(s == PackageInstaller.STATUS_FAILURE_ABORTED ? "The installation was stopped."
                    : s == PackageInstaller.STATUS_FAILURE_STORAGE ? "There is not enough free space." : "Android did not install the file.");
        }
    }
}
