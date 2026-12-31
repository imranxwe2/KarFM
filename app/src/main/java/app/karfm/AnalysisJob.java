package app.karfm;

import android.app.job.*;
import android.content.*;
import android.os.Handler;
import android.os.Looper;

/** Android may defer or stop background jobs. Completed tracks remain cached. */
public class AnalysisJob extends JobService {
    private static final int IMMEDIATE=4101, PERIODIC=4102;
    private final Handler main=new Handler(Looper.getMainLooper());
    private FolderLibrary library;
    private JobParameters params;
    private final FolderLibrary.Listener listener=() -> main.post(this::check);
    static void ensurePeriodic(Context c) {
        JobScheduler s=c.getSystemService(JobScheduler.class);
        ComponentName name=new ComponentName(c,AnalysisJob.class);
        if(s.getPendingJob(PERIODIC)==null)
            s.schedule(new JobInfo.Builder(PERIODIC,name).setPeriodic(15*60*1000L).setPersisted(true).build());
    }
    static void schedule(Context c) {
        ensurePeriodic(c);
        JobScheduler s=c.getSystemService(JobScheduler.class);
        ComponentName name=new ComponentName(c,AnalysisJob.class);
        if(s.getPendingJob(IMMEDIATE)==null)
            s.schedule(new JobInfo.Builder(IMMEDIATE,name).setPersisted(true).setMinimumLatency(1000).build());
    }
    static void cancel(Context c) {
        JobScheduler s=c.getSystemService(JobScheduler.class); s.cancel(IMMEDIATE); s.cancel(PERIODIC);
    }
    @Override public boolean onStartJob(JobParameters p) {
        // Only one job owns the shared index at a time.
        if(params!=null) return false;
        params=p; library=FolderLibrary.acquire(this,main,listener);
        library.refresh(); main.post(this::check); return true;
    }
    private void check() {
        if(params==null || library==null) return;
        if(library.busy()) { main.postDelayed(this::check,2000); return; }
        JobParameters p=params; finish(); jobFinished(p,false);
    }
    private void finish() {
        params=null; main.removeCallbacksAndMessages(null);
        if(library!=null) { library.release(listener); library=null; }
    }
    @Override public boolean onStopJob(JobParameters p) { finish(); return true; }
    @Override public void onDestroy() { finish(); super.onDestroy(); }
}
