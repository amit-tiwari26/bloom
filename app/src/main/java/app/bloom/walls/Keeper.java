package app.bloom.walls;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** A second, separate way back. Some phones drop an app's alarms when they close it but keep its scheduled jobs. */
public class Keeper extends JobService {
    private static final int ID = 7;

    /** Needed by always-on and by a wallpaper that changes with the clock. */
    static void sync(Context c) { set(c, P.on() || P.i(P.AUTO, 0) >= Shuffle.HOUR); }

    private static void set(Context c, boolean on) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        try {
            if (!on) { js.cancel(ID); return; }
            for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == ID) return; // rescheduling would restart its wait
            js.schedule(new JobInfo.Builder(ID, new ComponentName(c, Keeper.class)).setPeriodic(15 * 60_000L).setPersisted(true).build());
        } catch (RuntimeException e) { android.util.Log.w("Bloom", "no job", e); }
    }

    @Override public boolean onStartJob(JobParameters p) { AodService.check(this); Shuffle.quiet(this); return false; }
    @Override public boolean onStopJob(JobParameters p) { return false; }
}
