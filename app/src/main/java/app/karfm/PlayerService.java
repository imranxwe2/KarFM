package app.karfm;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.*;
import android.media.audiofx.Equalizer;
import android.media.audiofx.AudioEffect;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import java.util.ArrayList;
import java.util.LinkedHashSet;

public class PlayerService extends Service implements LocationListener {
    public class LocalBinder extends Binder { PlayerService service() { return PlayerService.this; } }
    private final IBinder binder = new LocalBinder();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AudioManager audio;
    private AudioFocusRequest focusRequest;
    private static final AudioAttributes MUSIC = new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private LocationManager locations;
    private MediaSession session;
    private MediaPlayer player;
    private Equalizer eq;
    private SharedPreferences prefs;
    private final ArrayList<Uri> tracks = new ArrayList<>();
    private final LinkedHashSet<Uri> manualTracks = new LinkedHashSet<>();
    private FolderLibrary folders;
    private final FolderLibrary.Listener folderListener=() -> handler.post(this::refreshFolderTracks);
    private boolean driveMode;
    private double driveSpeed = -1, testSpeed = -1, intensity, driveGain = 1, texture;
    private int[] drivePoints = DriveCurve.DEFAULT.clone();
    private MediaPlayer incoming;
    private Equalizer incomingEq;
    private boolean incomingReady, fading;
    private long lastDriveTick, fadeStart, zoneSince, lastRateUpdate;
    private int appliedZone = -1, candidateZone = -1, incomingZone = -1;
    private float appliedRate = 1f, fade;
    private final Percussion percussion=new Percussion();
    private boolean accentScheduled;
    private double accentTime;
    private final Runnable accent=new Runnable() {
        public void run() {
            accentScheduled=false;
            TrackAnalysis a=currentAnalysis();
            if(!playing || player==null || !driveMode || driveSpeed()<0 || a==null || a.flat || intensity<=.20) return;
            try {
                double pos=player.getCurrentPosition()/1000.0;
                if(Math.abs(pos-accentTime)<.085) {
                    float amount=(float)(Math.min(1,(intensity-.20)/.30)*.035*driveGain*texture);
                    if(gainMode) amount*=gainOut/100f;
                    percussion.hit(amount);
                }
            } catch(RuntimeException ignored) {}
        }
    };
    private final Runnable driveTick = new Runnable() {
        @Override public void run() {
            updateDriveAudio();
            handler.postDelayed(this, 50);
        }
    };
    private int index = -1, base, lastApplied = -1;
    private boolean gainMode, eqEnabled, systemBoostOwned;
    private int gainBase, gainOut, eqMin, eqMax;
    private int[] eqHz = new int[0], eqDb = new int[0];
    private String eqError = "";
    private String profile = "default";
    private boolean pauseOnDisconnect, sawBluetooth;
    private int ceiling, resumeIndex = -1, resumePosition, failedInRow;
    private long sleepDeadline, playbackStarted, lastBluetooth;
    private boolean playing, prepared, auto, listening, foreground, resumeOnFocus;
    private double speed = -1, smoothSpeed = -1;
    private long lastFix;
    private String error = "";
    private int[] points = VolumeCurve.DEFAULTS.clone();
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction()) && playing) {
                if (sawBluetooth && pauseOnDisconnect) pauseForRouteLoss("Paused after audio output disconnected.");
                else pause();
            }
        }
    };
    private final AudioManager.OnAudioFocusChangeListener focus = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            resumeOnFocus = change != AudioManager.AUDIOFOCUS_LOSS && (playing || resumeOnFocus);
            pauseInternal(resumeOnFocus);
        } else if (change == AudioManager.AUDIOFOCUS_GAIN && resumeOnFocus) {
            resumeOnFocus = false;
            if (prepared && player != null) {
                playing = true;
                if ((auto || (driveMode && testSpeed<0)) && !startLocation()) {
                    auto = false; prefs.edit().putBoolean("auto", false).apply();
                    driveMode=false;
                }
                try { showForeground(); player.start(); }
                catch (RuntimeException ex) { error = "Could not resume background playback."; pauseInternal(); }
            }
        }
    };
    private final Runnable tick = new Runnable() {
        public void run() {
            if (sleepDeadline > 0 && SystemClock.elapsedRealtime() >= sleepDeadline) {
                sleepDeadline = 0; if (playing) pause();
            }
            if (playing) {
                checkRoute();
                if (playing && player != null && prepared) {
                    try {
                        resumeIndex = index; resumePosition = player.getCurrentPosition();
                        prefs.edit().putInt("resumeIndex", resumeIndex)
                            .putInt("resumePosition", resumePosition).apply();
                    } catch (IllegalStateException ignored) {}
                    if (SystemClock.elapsedRealtime() - playbackStarted > 10000) failedInRow = 0;
                }
            }
            if (!gainMode && (!auto || !playing) && volume() != base) {
                base = volume(); lastApplied = base;
            }
            if (auto && playing && listening) {
                if (SystemClock.elapsedRealtime() - lastFix > 10000) {
                    speed = smoothSpeed = -1;
                    applyOffset(0);
                } else if (smoothSpeed >= 0) {
                    applyOffset(VolumeCurve.boost(smoothSpeed, points), true);
                }
            }
            handler.postDelayed(this, 2000);
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("karfm", MODE_PRIVATE);
        audio = getSystemService(AudioManager.class);
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(MUSIC).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(focus, handler).build();
        locations = getSystemService(LocationManager.class);
        base = volume();
        gainMode = prefs.getBoolean("gainMode", audio.isVolumeFixed());
        gainBase = prefs.getInt("gainBase", 60);
        gainOut = gainBase;
        eqEnabled = prefs.getBoolean("eqEnabled", false);
        pauseOnDisconnect = prefs.getBoolean("pauseOnDisconnect", true);
        ceiling = Math.max(0, Math.min(100, prefs.getInt("ceiling", 85)));
        auto = prefs.getBoolean("auto", false) &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        for (int i = 0; i < points.length; i++) points[i] = prefs.getInt("point" + i, VolumeCurve.DEFAULTS[i]);
        String saved = prefs.getString("tracks", "");
        if (!saved.isEmpty()) for (String s : saved.split("\\n")) if (!s.isEmpty()) tracks.add(Uri.parse(s));
        driveMode = prefs.getBoolean("driveMode", true);
        // Drive Mode owns the gain curve when enabled.
        if(driveMode && auto) {
            auto=false; prefs.edit().putBoolean("auto",false).apply();
        }
        for (int i=0;i<5;i++) drivePoints[i]=prefs.getInt("drivePoint"+i,DriveCurve.DEFAULT[i]);
        resumeIndex = prefs.getInt("resumeIndex", -1);
        resumePosition = prefs.getInt("resumePosition", 0);
        if (resumeIndex >= 0 && resumeIndex < tracks.size()) index = resumeIndex;
        else { resumeIndex = -1; resumePosition = 0; }
        session = new MediaSession(this, "KarFM");
        session.setCallback(new MediaSession.Callback() {
            public void onPlay() { play(); }
            public void onPause() { pause(); }
            public void onSkipToNext() { next(); }
            public void onSkipToPrevious() { previous(); }
            public void onStop() { stopPlayback(); }
            public void onSeekTo(long pos) {
                if (prepared && player != null) {
                    try {
                        discardIncoming(); cancelAccent(); lastBar=Long.MIN_VALUE;
                        int duration = player.getDuration();
                        if (duration > 0) player.seekTo((int)Math.max(0, Math.min(pos, duration)));
                    } catch (IllegalStateException ignored) {}
                }
            }
        });
        session.setActive(false);
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("playback", "Music playback", NotificationManager.IMPORTANCE_LOW));
        folders = FolderLibrary.acquire(this, handler, folderListener);
        String manual=prefs.getString("manualTracks", null);
        if (manual == null) {
            manualTracks.addAll(tracks); manualTracks.removeAll(folders.files());
            saveManual();
        } else for (String s:manual.split("\\n")) if (!s.isEmpty()) manualTracks.add(Uri.parse(s));
        refreshFolderTracks();
        handler.post(tick);
        handler.post(driveTick);
        handler.postDelayed(folderRefresh,60000);
    }
    @Override public IBinder onBind(Intent intent) { return binder; }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            switch (intent.getAction()) {
                case "toggle": if (playing) pause(); else play(); break;
                case "next": next(); break;
                case "previous": previous(); break;
                case "stop": stopPlayback(); break;
            }
        }
        return START_NOT_STICKY;
    }
    public ArrayList<Uri> tracks() { return new ArrayList<>(tracks); }
    public int index() { return index; }
    public boolean playing() { return playing; }
    public boolean preparing() { return player != null && !prepared; }
    public boolean automatic() { return auto; }
    public double speed() { return speed; }
    public int base() { return gainMode ? gainBase : base; }
    public int currentVolume() { return gainMode ? gainOut : volume(); }
    public boolean gainMode() { return gainMode; }
    public int controlMax() { return gainMode ? 100 : maxVolume(); }
    public int[] eqHz() { return eqHz.clone(); }
    public int[] eqDb() { return eqDb.clone(); }
    public int eqMin() { return eqMin; }
    public int eqMax() { return eqMax; }
    public boolean eqEnabled() { return eqEnabled; }
    public String profile() { return profile; }
    public boolean pauseOnDisconnect() { return pauseOnDisconnect; }
    public void setPauseOnDisconnect(boolean value) {
        pauseOnDisconnect = value; prefs.edit().putBoolean("pauseOnDisconnect", value).apply();
    }
    public int ceiling() { return ceiling; }
    public void setCeiling(int value) {
        ceiling = Math.max(0, Math.min(100, value));
        prefs.edit().putInt("ceiling", ceiling).apply();
        if (auto && speed >= 0) applyOffset(VolumeCurve.boost(smoothSpeed, points));
    }
    public int sleepMinutes() {
        return sleepDeadline <= 0 ? 0 : (int)Math.max(1, (sleepDeadline - SystemClock.elapsedRealtime() + 59999) / 60000);
    }
    public void setSleepMinutes(int minutes) {
        sleepDeadline = minutes <= 0 ? 0 : SystemClock.elapsedRealtime() + minutes * 60000L;
    }
    public String eqStatus() { return eqError; }
    public String route() {
        if (!playing || player == null || Build.VERSION.SDK_INT < 28) return "Route shown during playback on Android 9+";
        try {
            AudioDeviceInfo device = player.getRoutedDevice();
            if (device == null) return "Audio route pending";
            if (device.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= 31 && device.getType() == AudioDeviceInfo.TYPE_BLE_HEADSET))
                return "Bluetooth · " + device.getProductName();
            return "Audio output · " + device.getProductName();
        } catch (RuntimeException ex) { return "Audio route unavailable"; }
    }
    private boolean bluetoothDevice(AudioDeviceInfo d) {
        return d != null && (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            (Build.VERSION.SDK_INT >= 31 && d.getType() == AudioDeviceInfo.TYPE_BLE_HEADSET));
    }
    private void checkRoute() {
        if (Build.VERSION.SDK_INT < 28 || player == null) return;
        try {
            AudioDeviceInfo d = player.getRoutedDevice();
            if (d == null) {
                if (sawBluetooth && pauseOnDisconnect && SystemClock.elapsedRealtime() - lastBluetooth > 4000) {
                    pauseForRouteLoss("Paused because the Bluetooth route was lost.");
                }
                return;
            }
            boolean bt = bluetoothDevice(d);
            if (bt) { sawBluetooth = true; lastBluetooth = SystemClock.elapsedRealtime(); }
            else if (sawBluetooth && pauseOnDisconnect) {
                pauseForRouteLoss("Paused because Bluetooth audio disconnected."); return;
            } else if (!bt) sawBluetooth = false;
            String nextProfile = bt ? "Bluetooth" :
                (d.getType() == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                 d.getType() == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                 d.getType() == AudioDeviceInfo.TYPE_USB_HEADSET) ? "Wired" : "Speaker";
            if (!nextProfile.equals(profile)) {
                profile = nextProfile;
                if (eq != null) {
                    for (int i = 0; i < eqDb.length; i++) {
                        eqDb[i] = Math.max(eqMin, Math.min(eqMax, prefs.getInt(profile + "_eq" + i, 0)));
                        eq.setBandLevel((short)i, (short)(eqDb[i] * 100));
                    }
                    applyPlayerVolume();
                }
            }
        } catch (RuntimeException ex) { eqError = "Could not apply output profile."; }
    }
    private void pauseForRouteLoss(String message) {
        sawBluetooth = false;
        // Do not restore a Bluetooth volume index onto a newly selected speaker route.
        if (!gainMode) { base = volume(); lastApplied = base; systemBoostOwned = false; }
        error = message; pause();
    }
    public int maxVolume() { return audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC); }
    public String error() { return error; }
    public int[] curve() { return points.clone(); }
    public void setCurve(int[] values) {
        points = values.clone();
        SharedPreferences.Editor e = prefs.edit();
        for (int i = 0; i < points.length; i++) e.putInt("point" + i, points[i]);
        e.apply();
        if (auto && speed >= 0) applyOffset(VolumeCurve.boost(smoothSpeed, points));
    }
    public void addTracks(ArrayList<Uri> added) {
        manualTracks.addAll(added); saveManual();
        for (Uri uri : added) if (!tracks.contains(uri)) tracks.add(uri);
        saveTracks();
    }
    private void saveManual() {
        StringBuilder b=new StringBuilder();
        for(Uri u:manualTracks) b.append(u).append('\n');
        prefs.edit().putString("manualTracks",b.toString()).apply();
    }
    private void refreshFolderTracks() {
        if(folders==null) return;
        LinkedHashSet<Uri> merged=new LinkedHashSet<>(manualTracks); merged.addAll(folders.files());
        if(tracks.equals(new ArrayList<>(merged))) return;
        Uri current=index>=0 && index<tracks.size() ? tracks.get(index) : null;
        if(current!=null && !merged.contains(current)) { stopPlayback(); current=null; }
        tracks.clear(); tracks.addAll(merged);
        index=current==null ? -1 : tracks.indexOf(current);
        resumeIndex=index; resumePosition=0;
        saveTracks();
    }
    public FolderLibrary folders() { return folders; }
    public boolean driveMode() { return driveMode; }
    public boolean needsDriveConsent() {
        return driveMode && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED;
    }
    public int[] drivePoints() { return drivePoints.clone(); }
    public void setDrivePoints(int[] p) {
        drivePoints=p.clone(); SharedPreferences.Editor e=prefs.edit();
        for(int i=0;i<5;i++) e.putInt("drivePoint"+i,p[i]); e.apply();
    }
    public double driveIntensity() { return intensity; }
    public double driveSpeed() { return testSpeed>=0 ? testSpeed : driveSpeed; }
    public double testSpeed() { return testSpeed; }
    public void setTestSpeed(double v) {
        testSpeed= v<0 ? -1 : DriveCurve.clamp(v,0,120);
        if(testSpeed>=0 && !auto) stopLocation();
        else if(testSpeed<0 && driveMode && playing && !auto) {
            if(!startLocation()) setDriveMode(false);
        }
    }
    private final Runnable folderRefresh=new Runnable() {
        public void run() {
            if(folders!=null && !folders.roots().isEmpty()) folders.refresh();
            handler.postDelayed(this,60000);
        }
    };
    public boolean setDriveMode(boolean enabled) {
        if(enabled && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED && testSpeed<0)
            return false;
        if(enabled && auto) setAutomatic(false);
        driveMode=enabled;
        if(enabled && playing && testSpeed<0 && !startLocation()) { driveMode=false; return false; }
        if(!enabled) { testSpeed=-1; intensity=0; if(!auto) stopLocation(); resetDriveAudio(); }
        prefs.edit().putBoolean("driveMode",driveMode).apply();
        if(foreground) try { showForeground(); } catch(RuntimeException ex) { error="Location service unavailable."; }
        return true;
    }
    public void clearTracks() {
        stopPlayback(); tracks.clear(); index = resumeIndex = -1; resumePosition = 0;
        manualTracks.clear(); saveManual();
        for(Uri root:folders.roots()) folders.remove(root);
        prefs.edit().remove("resumeIndex").remove("resumePosition").apply(); saveTracks();
    }
    private void saveTracks() {
        StringBuilder b = new StringBuilder();
        for (Uri uri : tracks) b.append(uri).append('\n');
        prefs.edit().putString("tracks", b.toString()).apply();
    }
    private int volume() { return audio.getStreamVolume(AudioManager.STREAM_MUSIC); }
    public void setGainMode(boolean enabled) {
        if (gainMode == enabled) return;
        if (gainMode) setGain(gainBase);
        else if (auto) restoreBase();
        gainMode = enabled;
        base = volume(); lastApplied = base;
        prefs.edit().putBoolean("gainMode", enabled).apply();
        if (auto && speed >= 0) applyOffset(VolumeCurve.boost(smoothSpeed, points));
        else restoreBase();
        applyPlayerVolume();
    }
    private void setGain(int value) {
        gainOut = Math.max(0, Math.min(100, value));
        applyPlayerVolume();
    }
    private void restoreBase() {
        if (gainMode) setGain(gainBase);
        else {
            int actual = volume();
            if (systemBoostOwned && actual == lastApplied) writeVolume(base);
            else { base = actual; lastApplied = actual; }
            systemBoostOwned = false;
        }
    }
    private void applyPlayerVolume() {
        if (player == null) return;
        float scalar=playerScalar() * (fading ? 1f-fade : 1f);
        try { player.setVolume(scalar, scalar); } catch (IllegalStateException ignored) {}
        if(incoming!=null && incomingReady) {
            float other=playerScalar()*(fading ? fade : 0f);
            try { incoming.setVolume(other,other); } catch(RuntimeException ignored) {}
        }
    }
    private float playerScalar() {
        // Reserve headroom for the largest positive EQ band.
        double peak = 0;
        if (eqEnabled && eq != null) for (int db : eqDb) peak = Math.max(peak, db);
        if(driveMode && intensity>0 && currentAnalysis()!=null && !currentAnalysis().flat)
            peak+=highBoost();
        float scalar = (float)Math.pow(10, -peak / 20.0);
        if (gainMode) scalar *= gainOut / 100f;
        return scalar*(float)driveGain;
    }
    private TrackAnalysis currentAnalysis() {
        return folders==null || index<0 || index>=tracks.size() ? null : folders.result(tracks.get(index));
    }
    private double highBoost() { return Math.max(0,intensity-.20)*5*texture; }
    private void driveEq(Equalizer effect) {
        if(effect==null) return;
        boolean enhanced=driveMode && currentAnalysis()!=null && !currentAnalysis().flat && intensity>.20;
        try {
            int count=effect.getNumberOfBands();
            short[] range=effect.getBandLevelRange();
            for(short i=0;i<count;i++) {
                int hz=effect.getCenterFreq(i)/1000;
                double db=eqEnabled && i<eqDb.length ? eqDb[i] : 0;
                // Emphasize existing high-frequency transients without removing bass or mids.
                if(enhanced && hz>=2500) db+=highBoost();
                int mb=Math.max(range[0],Math.min(range[1],(int)Math.round(db*100)));
                effect.setBandLevel(i,(short)mb);
            }
            effect.setEnabled(eqEnabled || enhanced);
        } catch(RuntimeException ignored) {}
    }
    private void updateDriveAudio() {
        if(!driveMode) { lastDriveTick=0; return; }
        long now=SystemClock.elapsedRealtime();
        double dt=lastDriveTick==0 ? .05 : Math.min(.15,Math.max(.01,(now-lastDriveTick)/1000.0));
        lastDriveTick=now;
        if(driveMode && testSpeed<0 && now-lastFix>10000) driveSpeed=-1;
        double s=driveSpeed();
        double target=driveMode && s>=0 ? DriveCurve.intensity(s,drivePoints) : 0;
        intensity=DriveCurve.approach(intensity,target,dt*.16);
        double gain=driveMode && s>=0 ? DriveCurve.volume(s) : 1;
        driveGain=DriveCurve.approach(driveGain,gain,dt*.10);
        TrackAnalysis available=currentAnalysis();
        texture=DriveCurve.approach(texture,driveMode && s>=0 && available!=null && !available.flat ? 1 : 0,dt*.25);
        if(!playing || !prepared || player==null) return;
        TrackAnalysis a=currentAnalysis();
        boolean remix=driveMode && s>=0 && a!=null && !a.flat;
        if(now-lastRateUpdate>=100) {
            boolean tonal=currentAnalysis()!=null && !currentAnalysis().flat;
            float rate=tonal ? (float)(1-.06*(1-Math.min(1,intensity/.50))*texture) : 1f;
            rate=(float)DriveCurve.approach(appliedRate,rate,.0015);
            if(Math.abs(rate-appliedRate)>.0001f) {
                try {
                    player.setPlaybackParams(player.getPlaybackParams().setSpeed(rate).setPitch(1f));
                    appliedRate=rate;
                } catch(RuntimeException ignored) {}
            }
            driveEq(eq); driveEq(incomingEq); lastRateUpdate=now;
        }
        if(!remix) {
            cancelAccent();
            if(!fading) discardIncoming();
            appliedZone=candidateZone=-1;
        } else if(!fading) {
            int zone=DriveCurve.zone(intensity);
            // A small dead band and dwell prevent changes around a boundary.
            if(appliedZone>=0 && zone!=appliedZone) {
                double[] bounds={.20,.50,.95};
                if(zone<appliedZone && appliedZone>0 && intensity>bounds[appliedZone-1]-.025) zone=appliedZone;
            }
            if(zone!=candidateZone) { candidateZone=zone; zoneSince=now; }
            if(appliedZone<0) { appliedZone=0; }
            if(zone!=appliedZone && now-zoneSince>=1800) {
                double dest=zone==0 ? a.calm : zone==2 ? a.build : zone==3 ? a.drop : -1;
                try {
                    double pos=player.getCurrentPosition()/1000.0;
                    if(dest<0 || Math.abs(dest-pos)<a.bar()*1.5 || dest>=a.duration-2) {
                        discardIncoming(); appliedZone=zone;
                    } else {
                        if(incoming==null || incomingZone!=zone) prepareIncoming(dest,zone);
                        if(incomingReady) {
                            double bars=(pos-a.beatOffset)/a.bar();
                            long bar=(long)Math.floor(bars);
                            if(lastBar!=Long.MIN_VALUE && bar!=lastBar) {
                                incoming.setVolume(0,0);
                                incoming.start();
                                try { incoming.setPlaybackParams(incoming.getPlaybackParams().setSpeed(appliedRate).setPitch(1f)); }
                                catch(RuntimeException ignored) {}
                                fading=true; fadeStart=now; fade=0; appliedZone=zone;
                            }
                        }
                    }
                } catch(RuntimeException ex) { discardIncoming(); appliedZone=zone; }
            } else if(incoming!=null) discardIncoming();
        }
        if(remix && intensity>.20 && !accentScheduled) {
            try {
                double pos=player.getCurrentPosition()/1000.0, half=30/a.bpm;
                accentTime=a.beatOffset+(Math.floor((pos-a.beatOffset)/half)+1)*half;
                long delay=Math.max(1,Math.round((accentTime-pos)*1000/Math.max(.5,appliedRate)));
                accentScheduled=true; handler.postDelayed(accent,delay);
            } catch(RuntimeException ignored) {}
        }
        try {
            if(remix && a!=null) lastBar=(long)Math.floor((player.getCurrentPosition()/1000.0-a.beatOffset)/a.bar());
        } catch(RuntimeException ignored) {}
        if(fading) {
            double duration=a==null ? 600 : Math.max(300,Math.min(1200,a.bar()*500));
            fade=(float)Math.min(1,(now-fadeStart)/duration);
            if(fade>=1) promoteIncoming();
        }
        applyPlayerVolume();
    }
    private long lastBar=Long.MIN_VALUE;
    private void cancelAccent() {
        handler.removeCallbacks(accent); accentScheduled=false;
    }
    private void prepareIncoming(double dest,int zone) {
        discardIncoming(); incomingZone=zone;
        try {
            MediaPlayer p=new MediaPlayer(); incoming=p;
            p.setAudioAttributes(MUSIC); p.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            p.setDataSource(this,tracks.get(index)); p.setVolume(0,0);
            p.setOnPreparedListener(m -> {
                if(m!=incoming) return;
                try {
                    incomingEq=new Equalizer(0,m.getAudioSessionId()); driveEq(incomingEq);
                } catch(RuntimeException ignored) {}
                try { m.seekTo((long)(dest*1000),MediaPlayer.SEEK_CLOSEST); }
                catch(RuntimeException ex) { discardIncoming(); }
            });
            p.setOnSeekCompleteListener(m -> { if(m==incoming) incomingReady=true; });
            p.setOnErrorListener((m,w,e) -> { if(m==incoming) discardIncoming(); return true; });
            p.prepareAsync();
        } catch(Exception ex) { discardIncoming(); }
    }
    private void discardIncoming() {
        if(incomingEq!=null) { try { incomingEq.release(); } catch(RuntimeException ignored) {} incomingEq=null; }
        if(incoming!=null) { try { incoming.release(); } catch(RuntimeException ignored) {} incoming=null; }
        incomingReady=fading=false; incomingZone=-1; fade=0;
    }
    private void promoteIncoming() {
        if(incoming==null) { fading=false; return; }
        MediaPlayer old=player;
        if(eq!=null) try { eq.release(); } catch(RuntimeException ignored) {}
        player=incoming; eq=incomingEq; incoming=null; incomingEq=null;
        incomingReady=fading=false; incomingZone=-1; fade=0; lastBar=Long.MIN_VALUE;
        if(old!=null) try { old.release(); } catch(RuntimeException ignored) {}
        if(eq==null) attachEq();
        MediaPlayer p=player;
        p.setOnErrorListener((m,w,e) -> { failedTrack(m); return true; });
        p.setOnCompletionListener(m -> completeTrack(m));
        updateSession();
    }
    private void resetDriveAudio() {
        cancelAccent(); discardIncoming(); appliedZone=candidateZone=-1; lastBar=Long.MIN_VALUE;
        intensity=0; texture=0; driveGain=1; appliedRate=1f;
        if(player!=null && prepared) {
            try { if(playing) player.setPlaybackParams(player.getPlaybackParams().setSpeed(1f).setPitch(1f)); }
            catch(RuntimeException ignored) {}
            driveEq(eq); applyPlayerVolume();
        }
    }
    private void attachEq() {
        releaseEq();
        eqError = "";
        try {
            int sessionId = player.getAudioSessionId();
            if (sessionId == 0) throw new IllegalStateException("No audio session");
            eq = new Equalizer(0, sessionId);
            int count = eq.getNumberOfBands();
            short[] range = eq.getBandLevelRange();
            eqMin = Math.max(-12, (int)Math.ceil(range[0] / 100.0));
            eqMax = Math.min(12, (int)Math.floor(range[1] / 100.0));
            eqHz = new int[count]; eqDb = new int[count];
            for (short i = 0; i < count; i++) {
                eqHz[i] = Math.round(eq.getCenterFreq(i) / 1000f);
                eqDb[i] = Math.max(eqMin, Math.min(eqMax, prefs.getInt(profile + "_eq" + i,
                    profile.equals("default") ? prefs.getInt("eq" + i, 0) : 0)));
                eq.setBandLevel(i, (short)(eqDb[i] * 100));
            }
            if (eq.setEnabled(eqEnabled) != AudioEffect.SUCCESS && eqEnabled)
                eqError = "Equalizer could not be enabled on this route.";
        } catch (RuntimeException ex) {
            releaseEq(); eqError = "Equalizer unavailable on this device or audio route.";
        }
        applyPlayerVolume();
    }
    private void releaseEq() {
        if (eq != null) {
            try { eq.release(); } catch (RuntimeException ignored) {}
            eq = null;
        }
        eqHz = new int[0]; eqDb = new int[0];
    }
    public void setEqEnabled(boolean enabled) {
        eqEnabled = enabled;
        prefs.edit().putBoolean("eqEnabled", enabled).apply();
        if (eq != null) {
            try {
                if (eq.setEnabled(enabled) != AudioEffect.SUCCESS)
                    eqError = "Equalizer could not be changed on this route.";
                else eqError = "";
            }
            catch (RuntimeException ex) { eqError = "Equalizer could not be enabled."; }
        }
        applyPlayerVolume();
    }
    public void setEqDb(int band, int db) {
        if (eq == null || band < 0 || band >= eqDb.length) return;
        int value = Math.max(eqMin, Math.min(eqMax, db));
        try {
            eq.setBandLevel((short)band, (short)(value * 100));
            eqDb[band] = value;
            prefs.edit().putInt(profile + "_eq" + band, value).apply();
            applyPlayerVolume();
        } catch (RuntimeException ex) { eqError = "Equalizer adjustment unavailable."; }
    }
    public void applyPreset(String preset) {
        for (int i = 0; i < eqHz.length; i++) {
            int hz = eqHz[i], db = 0;
            if ("Bass".equals(preset)) db = hz < 150 ? 5 : hz < 400 ? 2 : 0;
            if ("Vocal".equals(preset)) db = hz < 150 ? -2 : hz >= 700 && hz <= 3500 ? 3 : 0;
            if ("Treble".equals(preset)) db = hz > 5000 ? 4 : hz > 2000 ? 2 : 0;
            setEqDb(i, db);
        }
    }
    private void writeVolume(int v) {
        try {
            if (audio.isVolumeFixed()) { error = "This device uses fixed media volume."; return; }
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.max(0, Math.min(maxVolume(), v)), 0);
            lastApplied = volume();
        } catch (RuntimeException ex) { error = "Device did not allow media volume adjustment."; }
    }
    public void setBase(int value) {
        if (gainMode) {
            gainBase = Math.max(0, Math.min(100, value));
            prefs.edit().putInt("gainBase", gainBase).apply();
            if (auto && speed >= 0) applyOffset(VolumeCurve.boost(smoothSpeed, points));
            else setGain(gainBase);
            return;
        }
        base = Math.max(0, Math.min(maxVolume(), value));
        lastApplied = volume(); systemBoostOwned = false;
        if (auto && speed >= 0) {
            applyOffset(VolumeCurve.boost(smoothSpeed, points));
            if (volume() != base && volume() == VolumeCurve.target(base, maxVolume(),
                    VolumeCurve.boost(smoothSpeed, points), ceiling)) systemBoostOwned = true;
        }
        else writeVolume(base);
    }
    private void applyOffset(double percent) {
        applyOffset(percent, false);
    }
    private void applyOffset(double percent, boolean gradual) {
        if (gainMode) {
            int target = VolumeCurve.target(gainBase, 100, percent, ceiling);
            if (gradual) target = Math.max(gainOut - 3, Math.min(gainOut + 3, target));
            setGain(target); return;
        }
        // Respect changes made with hardware buttons or the car's absolute-volume controls.
        int actual = volume();
        if (lastApplied >= 0 && actual != lastApplied) {
            int oldOffset = systemBoostOwned ? Math.max(0, lastApplied - base) : 0;
            base = Math.max(0, actual - oldOffset);
            systemBoostOwned = false;
        }
        int target = VolumeCurve.target(base, maxVolume(), percent, ceiling);
        if (gradual) target = Math.max(actual - 1, Math.min(actual + 1, target));
        if (actual != target) {
            writeVolume(target);
            systemBoostOwned = volume() == target && target != base;
        } else {
            lastApplied = actual;
            if (actual == base) systemBoostOwned = false;
        }
    }
    public boolean setAutomatic(boolean enabled) {
        if (enabled && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return false;
        if (auto == enabled) return true;
        if (enabled) {
            if(driveMode) setDriveMode(false);
            if (!gainMode) { base = volume(); lastApplied = base; systemBoostOwned = false; }
            auto = true;
            if (playing && !startLocation()) { auto = false; return false; }
        } else {
            stopLocation(); auto = false; restoreBase(); speed = smoothSpeed = -1;
        }
        prefs.edit().putBoolean("auto", auto).apply();
        if (foreground) {
            try { showForeground(); }
            catch (RuntimeException ex) {
                stopLocation(); auto = false; restoreBase();
                prefs.edit().putBoolean("auto", false).apply();
                error = "Background location could not be started."; return false;
            }
        }
        return true;
    }
    private boolean startLocation() {
        if (listening) return true;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            error = "Precise location permission is required."; return false;
        }
        try {
            if (!locations.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                error = "Turn on device location to use speed adjustment."; return false;
            }
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
            listening = true; lastFix = SystemClock.elapsedRealtime(); return true;
        } catch (RuntimeException ex) { error = "GPS unavailable or permission denied."; return false; }
    }
    private void stopLocation() {
        if (listening) {
            try { locations.removeUpdates(this); } catch (RuntimeException ignored) {}
            listening = false;
        }
        speed = smoothSpeed = driveSpeed = -1;
    }
    @Override public void onLocationChanged(Location location) {
        long age = SystemClock.elapsedRealtimeNanos() - location.getElapsedRealtimeNanos();
        if (age < 0 || age > 10000000000L) return;
        if (!location.hasSpeed() || !Float.isFinite(location.getSpeed()) ||
            location.getSpeed() < 0 || location.getSpeed() > 120) return;
        if (location.hasSpeedAccuracy() && (!Float.isFinite(location.getSpeedAccuracyMetersPerSecond()) ||
            location.getSpeedAccuracyMetersPerSecond() > 5)) return;
        speed = Math.max(0, location.getSpeed() * 3.6);
        if (speed < 3) speed = 0;
        smoothSpeed = smoothSpeed < 0 ? speed : 0.35 * speed + 0.65 * smoothSpeed;
        lastFix = location.getElapsedRealtimeNanos() / 1000000L;
        driveSpeed = smoothSpeed;
    }
    @Override public void onProviderDisabled(String provider) { speed = smoothSpeed = driveSpeed = -1; lastFix = 0; }
    @Override public void onProviderEnabled(String provider) {}
    @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
    public void select(int i) {
        if (i < 0 || i >= tracks.size()) return;
        failedInRow = 0;
        startTrack(i, 0);
    }
    private void startTrack(int i, int position) {
        try { startService(new Intent(this, PlayerService.class)); }
        catch (RuntimeException ex) { error = "Playback service could not start. Open KarFM and try again."; return; }
        index = i; pendingSeek = Math.max(0, position); load();
    }
    private int pendingSeek;
    private void failedTrack(MediaPlayer failed) {
        handler.post(() -> {
            if (failed != player) return;
            failedInRow++;
            if (tracks.size() > 1 && failedInRow < tracks.size()) {
                startTrack((index + 1) % tracks.size(), 0);
            } else {
                stopPlayback(); error = "No playable files remain. Check the local library.";
            }
        });
    }
    private void releasePlayer() {
        resetDriveAudio();
        releaseEq();
        if (player != null) { player.release(); player = null; }
        prepared = false; playing = false;
    }
    private void load() {
        releasePlayer(); error = "";
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(MUSIC);
            player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            player.setDataSource(this, tracks.get(index));
            player.setOnPreparedListener(p -> {
                if (p != player) return;
                prepared = true; attachEq(); applyPlayerVolume();
                if (pendingSeek > 0) {
                    try {
                        int duration = p.getDuration();
                        if (duration > 0 && pendingSeek < duration - 1000) p.seekTo(pendingSeek);
                    } catch (IllegalStateException ignored) {}
                    pendingSeek = 0;
                }
                play();
            });
            player.setOnCompletionListener(this::completeTrack);
            player.setOnErrorListener((p, what, extra) -> {
                failedTrack(p); return true;
            });
            player.prepareAsync();
            MediaPlayer preparingPlayer = player;
            handler.postDelayed(() -> {
                if (player == preparingPlayer && !prepared) failedTrack(preparingPlayer);
            }, 15000);
        } catch (Exception ex) { failedTrack(player); }
    }
    private void completeTrack(MediaPlayer p) {
        if(p!=player) return;
        if(fading && incoming!=null) { promoteIncoming(); applyPlayerVolume(); return; }
        failedInRow=0;
        if(index+1<tracks.size()) next();
        else {
            stopPlayback(); resumeIndex=-1; resumePosition=0;
            prefs.edit().remove("resumeIndex").remove("resumePosition").apply();
        }
    }
    public void play() {
        if (tracks.isEmpty()) { error = "Add audio files first."; return; }
        error = "";
        if (player == null) {
            int i = index >= 0 ? index : 0;
            startTrack(i, i == resumeIndex ? resumePosition : 0); return;
        }
        if (!prepared) return;
        try { startService(new Intent(this, PlayerService.class)); }
        catch (RuntimeException ex) { error = "Open KarFM to resume playback."; return; }
        int result;
        try { result = audio.requestAudioFocus(focusRequest); }
        catch (RuntimeException ex) { error = "Audio focus unavailable."; return; }
        if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { error = "Audio focus unavailable."; return; }
        playing = true;
        if ((auto || (driveMode && testSpeed<0)) && !startLocation()) {
            auto = false; driveMode=false;
            prefs.edit().putBoolean("auto", false).putBoolean("driveMode",false).apply();
        }
        try {
            showForeground(); player.start();
            playbackStarted = SystemClock.elapsedRealtime(); updateSession();
        } catch (RuntimeException ex) {
            error = "Could not start playback or background service."; stopPlayback();
        }
    }
    private void pauseInternal() { pauseInternal(false); }
    private void pauseInternal(boolean keepForeground) {
        cancelAccent();
        discardIncoming();
        if (playing && player != null && prepared) {
            try {
                resumeIndex = index; resumePosition = player.getCurrentPosition();
                prefs.edit().putInt("resumeIndex", resumeIndex).putInt("resumePosition", resumePosition).apply();
            } catch (IllegalStateException ignored) {}
        }
        if (prepared && player != null && playing) {
            try { player.pause(); } catch (IllegalStateException ignored) {}
        }
        playing = false; stopLocation(); driveSpeed=-1;
        applyPlayerVolume();
        if (auto) restoreBase();
        updateSession();
        if (foreground) {
            if (keepForeground) {
                try { showForeground(); return; }
                catch (RuntimeException ignored) {}
            }
            stopForeground(STOP_FOREGROUND_DETACH); foreground = false;
            postPausedMediaNotification();
        }
    }
    // Media-session notifications are exempt from Android 13's notification permission.
    @SuppressLint("NotificationPermission")
    private void postPausedMediaNotification() {
        try { getSystemService(NotificationManager.class).notify(1, notification()); }
        catch (RuntimeException ignored) {}
    }
    public void pause() {
        boolean cancelLoading = preparing();
        resumeOnFocus = false; sawBluetooth = false;
        pauseInternal();
        if (cancelLoading) { releasePlayer(); updateSession(); }
        audio.abandonAudioFocusRequest(focusRequest);
    }
    public void stopPlayback() {
        pause(); releasePlayer(); stopForeground(STOP_FOREGROUND_REMOVE);
        getSystemService(NotificationManager.class).cancel(1);
        foreground = false; session.setActive(false); stopSelf(); updateSession();
    }
    public void next() { if (!tracks.isEmpty()) select((index + 1) % tracks.size()); }
    public void previous() { if (!tracks.isEmpty()) select((index <= 0 ? tracks.size() : index) - 1); }
    private PendingIntent action(String name, int id) {
        return PendingIntent.getService(this, id, new Intent(this, PlayerService.class).setAction(name),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private void updateSession() {
        if (session == null) return;
        long pos = 0;
        try { if (prepared && player != null) pos = player.getCurrentPosition(); }
        catch (IllegalStateException ignored) {}
        session.setPlaybackState(new PlaybackState.Builder().setActions(
            PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE |
            PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP |
            PlaybackState.ACTION_SEEK_TO).setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                pos, playing ? appliedRate : 0f).build());
        if (index >= 0 && index < tracks.size()) session.setMetadata(new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, MainActivity.title(this, tracks.get(index))).build());
    }
    private Notification notification() {
        PendingIntent open = PendingIntent.getActivity(this, 10, new Intent(this, MainActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String name = index >= 0 && index < tracks.size() ? MainActivity.title(this, tracks.get(index)) : "KarFM";
        return new Notification.Builder(this, "playback")
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(name).setContentText("KarFM")
            .setContentIntent(open).setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_previous, "Previous", action("previous", 1))
            .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                playing ? "Pause" : "Play", action("toggle", 2))
            .addAction(android.R.drawable.ic_media_next, "Next", action("next", 3))
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2)).build();
    }
    private void showForeground() {
        session.setActive(true);
        updateSession();
        Notification n = notification();
        if (Build.VERSION.SDK_INT >= 29) {
            int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK;
            if ((auto || driveMode) && listening) type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
            startForeground(1, n, type);
        } else startForeground(1, n);
        foreground = true;
    }
    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null); stopLocation(); unregisterReceiver(noisy);
        if(folders!=null) folders.release(folderListener);
        percussion.close();
        if (!gainMode && systemBoostOwned) restoreBase();
        getSystemService(NotificationManager.class).cancel(1);
        releasePlayer(); audio.abandonAudioFocusRequest(focusRequest); session.release(); super.onDestroy();
    }
}
