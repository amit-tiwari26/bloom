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
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tells the user about a new release. It is the only thing in Bloom that goes online:
 * it asks GitHub for the number of the newest release. The user's browser downloads the file, and Android installs it
 * after checking that it carries the same signature.
 */
public class Update extends JobService {
    static final String SHOW = "update";
    private static final String HOME = BuildConfig.UPDATES, CH = "update";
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
        if (P.s(P.UPDATE_GO, "").isEmpty()) return;
        P.set(P.UPDATE_GO, "");
        tell(c, "Bloom is updated", "Version " + BuildConfig.VERSION_NAME + " is ready. Tap to open.", false);
    }

    // ---------------------------------------------------------------- the popup

    static final class Box {
        private final Activity a;
        private final FrameLayout root;
        private final String v;
        private FrameLayout sheet;

        Box(Activity a, FrameLayout root, String v) { this.a = a; this.root = root; this.v = v; first(); }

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
            Use.choice(a, p, "Update", "Downloads in your browser, about 50 MB", true, this::go);
            Use.choice(a, p, "What's new", null, false, () -> web(HOME + "/tag/v" + v));
            Use.choice(a, p, "Later", null, false, this::later);
        }

        /** The browser downloads the file and Android installs it. Bloom itself has no right to install apps. */
        private void go() {
            P.set(P.UPDATE_GO, v);
            if (!web(HOME + "/download/v" + v + "/Bloom.apk")) { P.set(P.UPDATE_GO, ""); page("No browser found", "Bloom could not open the download."); }
            else page("Almost done", "When the download is complete, open Bloom.apk and tap Update. If Play Protect asks, tap Scan app.");
            LinearLayout p = (LinearLayout) sheet.getChildAt(0);
            Use.choice(a, p, "Download again", null, false, this::go);
            Use.choice(a, p, "Close", null, false, this::later);
        }

        private boolean web(String u) { try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); return true; } catch (RuntimeException e) { return false; } }

        boolean open() { return sheet != null; }
        boolean back() { if (sheet == null) return false; later(); return true; }

        /** Asked again the next time the app is opened. A private build waits a day. */
        private void later() {
            P.set(P.UPDATE_LATER, v + " " + System.currentTimeMillis());
            root.removeView(sheet);
            sheet = null;
        }
    }

    /** Shows the popup when there is something to say. Null when there is not. */
    static Box show(Activity a, FrameLayout root, boolean now) {
        String v = waiting();
        if (v == null) return null;
        if (!now) {
            String[] l = P.s(P.UPDATE_LATER, "").split(" ");
            if (own() && l.length == 2 && l[0].equals(v) && System.currentTimeMillis() - Long.parseLong(l[1]) < 24 * 3600_000L) return null;
        }
        P.set(P.UPDATE_TOLD, v);
        ((NotificationManager) a.getSystemService(NOTIFICATION_SERVICE)).cancel(NOTE);
        return new Box(a, root, v);
    }
}
