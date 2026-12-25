package io.github.vkardin.klokko;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Four times a day: a new version installs itself while the app is closed, or a notification tells about it. */
public class UpdateJob extends JobService {
    private static final int ID = 7001;
    private static final long EVERY = 6 * 3600_000L;

    static void schedule(Context c) {
        try {
            JobScheduler jobs = c.getSystemService(JobScheduler.class);
            JobInfo old = jobs.getPendingJob(ID);
            if (old != null && old.getIntervalMillis() == EVERY) return;
            jobs.schedule(new JobInfo.Builder(ID, new ComponentName(c, UpdateJob.class))
                    .setPeriodic(EVERY)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setRequiresBatteryNotLow(true)
                    .setPersisted(true)
                    .build());
        } catch (RuntimeException ignored) {
            // new versions are still offered when the settings are opened
        }
    }

    @Override public boolean onStartJob(JobParameters p) {
        Updater.auto(getApplicationContext(), () -> jobFinished(p, false));
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return false; }
}
