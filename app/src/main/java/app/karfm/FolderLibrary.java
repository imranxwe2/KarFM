package app.karfm;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.os.Handler;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.InputStream;
import java.security.MessageDigest;

/** Read-only SAF trees. Failed scans retain the last successful snapshot. */
public final class FolderLibrary {
    public interface Listener { void changed(); }
    private final Context context;
    private final SharedPreferences prefs, cache;
    private final Handler main;
    private final ArrayList<Listener> listeners=new ArrayList<>();
    private static FolderLibrary shared;
    private int clients;
    private boolean analysisRunning;
    public static FolderLibrary acquire(Context c, Handler h, Listener l) {
        if(shared==null) shared=new FolderLibrary(c.getApplicationContext(),h);
        shared.clients++; shared.listeners.add(l); return shared;
    }
    public void release(Listener l) {
        listeners.remove(l);
        if(--clients==0) { close(); shared=null; }
    }
    private void notifyChanged() {
        for(Listener l:new ArrayList<>(listeners)) l.changed();
    }
    public boolean busy() { return scanning || analysisRunning; }
    private final ExecutorService scanner=Executors.newSingleThreadExecutor();
    private final ExecutorService analyzer=Executors.newSingleThreadExecutor();
    private final LinkedHashSet<String> roots=new LinkedHashSet<>();
    private final LinkedHashMap<String,String> files=new LinkedHashMap<>();
    private final HashMap<String,TrackAnalysis> results=new HashMap<>();
    private final ArrayList<ContentObserver> observers=new ArrayList<>();
    private Future<?> scanTask, analysisTask;
    private boolean closed, scanning, rescan;
    private int done, total;
    private String status="No folders added";
    private int generation;
    private FolderLibrary(Context c, Handler h) {
        context=c; main=h;
        prefs=c.getSharedPreferences("folders",Context.MODE_PRIVATE);
        cache=c.getSharedPreferences("analysis",Context.MODE_PRIVATE);
        roots.addAll(prefs.getStringSet("roots",Collections.emptySet()));
        try {
            JSONObject saved=new JSONObject(prefs.getString("files","{}"));
            Iterator<String> it=saved.keys();
            while(it.hasNext()) { String k=it.next(); files.put(k,saved.getString(k)); }
        } catch(JSONException ignored) {}
        loadResults(); observe(); refresh();
        if(!roots.isEmpty()) AnalysisJob.ensurePeriodic(context);
    }
    public ArrayList<Uri> roots() {
        ArrayList<Uri> out=new ArrayList<>(); for(String s:roots) out.add(Uri.parse(s)); return out;
    }
    public ArrayList<Uri> files() {
        ArrayList<Uri> out=new ArrayList<>(); for(String s:files.keySet()) out.add(Uri.parse(s)); return out;
    }
    public TrackAnalysis result(Uri u) { return u==null ? null : results.get(u.toString()); }
    public String status() { return status; }
    public void add(Uri tree) {
        roots.add(tree.toString()); saveRoots(); observe(); refresh(); AnalysisJob.schedule(context);
    }
    public void remove(Uri tree) {
        roots.remove(tree.toString()); saveRoots();
        try { context.getContentResolver().releasePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch(RuntimeException ignored) {}
        observe(); refresh();
        if(roots.isEmpty()) AnalysisJob.cancel(context);
    }
    private void saveRoots() { prefs.edit().putStringSet("roots",new HashSet<>(roots)).apply(); }
    private final Runnable delayed=() -> refresh();
    private void observe() {
        for(ContentObserver o:observers) try { context.getContentResolver().unregisterContentObserver(o); } catch(RuntimeException ignored) {}
        observers.clear();
        for(String root:roots) {
            ContentObserver o=new ContentObserver(main) {
                @Override public void onChange(boolean self) { main.removeCallbacks(delayed); main.postDelayed(delayed,1500); }
            };
            try { context.getContentResolver().registerContentObserver(Uri.parse(root),true,o); observers.add(o); }
            catch(RuntimeException ignored) {}
        }
    }
    private void loadResults() {
        results.clear();
        for(Map.Entry<String,String> e:files.entrySet()) {
            try {
                JSONObject o=new JSONObject(cache.getString(e.getKey(),"{}"));
                if(e.getValue().equals(o.getString("fingerprint"))) results.put(e.getKey(),TrackAnalysis.from(o.getJSONObject("analysis")));
            } catch(Exception ignored) {}
        }
    }
    public void refresh() {
        if(closed) return;
        if(scanning) { rescan=true; return; }
        scanning=true; status="Scanning folders…"; notifyChanged();
        ArrayList<String> current=new ArrayList<>(roots);
        scanTask=scanner.submit(() -> {
            LinkedHashMap<String,String> found=new LinkedHashMap<>(); boolean failed=false;
            HashSet<String> failedRoots=new HashSet<>();
            for(String root:current) {
                try { scan(Uri.parse(root),found); }
                catch(Exception e) { failed=true; failedRoots.add(root); }
            }
            final boolean hadFailure=failed;
            main.post(() -> {
                if(closed) return;
                scanning=false;
                if(!failedRoots.isEmpty()) {
                    // Preserve previous entries on any incomplete scan.
                    found.putAll(files);
                }
                boolean different=!files.equals(found);
                files.clear(); files.putAll(found);
                if(different) {
                    JSONObject obj=new JSONObject();
                    try { for(Map.Entry<String,String> e:files.entrySet()) obj.put(e.getKey(),e.getValue()); }
                    catch(JSONException ignored) {}
                    prefs.edit().putString("files",obj.toString()).apply();
                    if(analysisTask!=null) analysisTask.cancel(true);
                    analysisRunning=false;
                    generation++; loadResults();
                }
                if(analysisTask==null || analysisTask.isDone())
                    status=hadFailure ? "A folder is unavailable; previous entries retained." : files.size()+" songs in folders";
                notifyChanged(); analyzeMissing();
                if(rescan) { rescan=false; refresh(); }
            });
        });
    }
    private void scan(Uri tree, Map<String,String> out) throws Exception {
        ContentResolver r=context.getContentResolver();
        ArrayDeque<String> queue=new ArrayDeque<>(); HashSet<String> visited=new HashSet<>();
        queue.add(DocumentsContract.getTreeDocumentId(tree));
        String[] cols={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_MIME_TYPE,Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_SIZE,Document.COLUMN_LAST_MODIFIED};
        while(!queue.isEmpty()) {
            if(Thread.currentThread().isInterrupted()) throw new InterruptedException();
            String id=queue.remove(); if(!visited.add(id)) continue;
            Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
            try(Cursor c=r.query(children,cols,null,null,null)) {
                if(c==null) throw new IllegalStateException("Provider unavailable");
                while(c.moveToNext()) {
                    String child=c.getString(0), mime=c.getString(1), name=c.getString(2);
                    if(Document.MIME_TYPE_DIR.equals(mime)) { queue.add(child); continue; }
                    if((mime!=null && mime.startsWith("audio/")) || audioName(name)) {
                        Uri uri=DocumentsContract.buildDocumentUriUsingTree(tree,child);
                        // Some providers omit modification times. Hash their content to detect edits.
                        String fp=c.isNull(3)||c.isNull(4)||c.getLong(4)<=0 ? fingerprint(r,uri)
                            : c.getLong(3)+":"+c.getLong(4);
                        out.put(uri.toString(),fp);
                    }
                }
            }
        }
    }
    private String fingerprint(ContentResolver resolver,Uri uri) throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=resolver.openInputStream(uri)) {
            if(in==null) throw new IllegalStateException("File unavailable");
            byte[] buf=new byte[65536]; int n;
            while((n=in.read(buf))!=-1) {
                if(Thread.currentThread().isInterrupted()) throw new InterruptedException();
                digest.update(buf,0,n);
            }
        }
        StringBuilder hex=new StringBuilder("hash:");
        for(byte b:digest.digest()) hex.append(String.format(Locale.ROOT,"%02x",b & 255));
        return hex.toString();
    }
    private static boolean audioName(String n) {
        return n!=null && n.toLowerCase(Locale.ROOT).matches(".*\\.(mp3|m4a|aac|flac|wav|ogg|opus|aiff|wma)");
    }
    private void analyzeMissing() {
        if(analysisTask!=null && !analysisTask.isDone()) return;
        ArrayList<Map.Entry<String,String>> todo=new ArrayList<>();
        for(Map.Entry<String,String> e:files.entrySet()) {
            if(results.containsKey(e.getKey())) continue;
            String failed=cache.getString("failed:"+e.getKey(),"");
            if(!failed.equals(e.getValue())) todo.add(new AbstractMap.SimpleImmutableEntry<>(e));
        }
        done=0; total=todo.size(); if(total==0) { notifyChanged(); return; }
        final int g=generation;
        analysisRunning=true; status="Analyzing 0 / "+total; notifyChanged();
        analysisTask=analyzer.submit(() -> {
            int n=0;
            for(Map.Entry<String,String> e:todo) {
                if(Thread.currentThread().isInterrupted()) return;
                TrackAnalysis a=null;
                try { a=TrackAnalysis.analyze(context,Uri.parse(e.getKey())); } catch(Exception ignored) {}
                final TrackAnalysis result=a; final int progress=++n;
                main.post(() -> {
                    if(closed || generation!=g || !e.getValue().equals(files.get(e.getKey()))) return;
                    if(result!=null) {
                        try {
                            JSONObject o=new JSONObject(); o.put("fingerprint",e.getValue()); o.put("analysis",result.json());
                            cache.edit().putString(e.getKey(),o.toString()).remove("failed:"+e.getKey()).apply();
                            results.put(e.getKey(),result);
                        } catch(JSONException ignored) {}
                    } else cache.edit().putString("failed:"+e.getKey(),e.getValue()).apply();
                    done=progress; if(done==total) analysisRunning=false;
                    status=done==total ? "Analysis complete · "+results.size()+" ready"
                        : "Analyzing "+done+" / "+total;
                    notifyChanged();
                });
            }
        });
    }
    public void retry() {
        SharedPreferences.Editor e=cache.edit();
        for(String s:files.keySet()) e.remove("failed:"+s);
        e.apply(); analyzeMissing();
    }
    private void close() {
        closed=true; generation++; main.removeCallbacks(delayed);
        scanner.shutdownNow(); analyzer.shutdownNow();
        for(ContentObserver o:observers) try { context.getContentResolver().unregisterContentObserver(o); } catch(RuntimeException ignored) {}
    }
}
