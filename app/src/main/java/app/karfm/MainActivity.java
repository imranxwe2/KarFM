package app.karfm;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int PICK = 10, LOCATION = 11, TREE = 12, DRIVE_LOCATION = 13;
    private static final int BG = 0xff100b21, CARD = 0xff1c1435, TEXT = 0xfff8eaff,
        MUTED = 0xffc1acd7, ACCENT = 0xff45f3e5, PINK = 0xffff4fa3, PURPLE = 0xffa979ff;
    private PlayerService service;
    private final ArrayList<Uri> pendingTracks = new ArrayList<>();
    private final ArrayList<Uri> pendingTrees = new ArrayList<>();
    private boolean pendingAutomatic;
    private boolean bound, binding, updating, draggingVolume;
    private LinearLayout root, list, pointRows;
    private ScrollView scroller;
    private TextView now, speed, volumeText, status;
    private Button play;
    private Switch automatic;
    private Switch gainMode, equalizer;
    private Switch disconnectGuard;
    private TextView ceilingText, timerText, profileText;
    private SeekBar ceilingBar;
    private String shownProfile = "";
    private Uri shownTrack;
    private String shownTitle = "";
    private int cardCount;
    private final ArrayList<LinearLayout> panels = new ArrayList<>();
    private final ArrayList<View> panelGaps = new ArrayList<>();
    private final ArrayList<String> panelPages = new ArrayList<>();
    private final Button[] tabs = new Button[4];
    private final String[] pages = {"PLAYER", "DRIVE MODE", "SOUND", "LIBRARY"};
    private String page = "PLAYER";
    private Switch driveSwitch, testSwitch;
    private TextView driveRead, analysisStatus, folderStatus;
    private DriveGraph driveGraph;
    private SeekBar testBar;
    private LinearLayout folderRows;
    private boolean beforeTest;
    private ArrayList<Uri> displayedTracks=new ArrayList<>();
    private final ArrayList<TextView> trackDetails=new ArrayList<>();
    private String displayedFolders="";
    private TextView route, eqStatus;
    private LinearLayout eqRows;
    private int[] shownBands = new int[0];
    private SeekBar volume;
    private CurveView graph;
    private final TextView[] pointLabels = new TextView[5];
    private final SeekBar[] pointBars = new SeekBar[5];
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        public void run() { if (service != null) sync(); handler.postDelayed(this, 1000); }
    };
    private final ServiceConnection connection = new ServiceConnection() {
        public void onServiceConnected(ComponentName n, IBinder b) {
            service = ((PlayerService.LocalBinder)b).service(); bound = true;
            if (!pendingTracks.isEmpty()) { service.addTracks(pendingTracks); pendingTracks.clear(); }
            for(Uri tree:pendingTrees) service.folders().add(tree);
            pendingTrees.clear();
            if (pendingAutomatic) { service.setAutomatic(true); pendingAutomatic = false; }
            rebuildList(); sync();
            if(service.needsDriveConsent()) {
                new AlertDialog.Builder(MainActivity.this).setTitle("Automatic speed volume")
                    .setMessage("Drive Mode is on by default. Allow precise location so KarFM can read driving speed for remixing and automatic volume while playing. You can turn it off anytime.")
                    .setCancelable(false)
                    .setNegativeButton("Turn off",(d,w) -> { if(service!=null) { service.setDriveMode(false); sync(); } })
                    .setPositiveButton("Continue",(d,w) -> requestPermissions(new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},DRIVE_LOCATION))
                    .show();
            }
        }
        public void onServiceDisconnected(ComponentName n) { service = null; bound = false; }
    };
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private GradientDrawable background(int color, float radius) {
        GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(radius)); return g;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    private TextView label(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (size >= 18) t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        else if (size <= 12) t.setTypeface(Typeface.create("monospace", Typeface.BOLD));
        return t;
    }
    private void gap(LinearLayout l, int height) { l.addView(new View(this), -1, dp(height)); }
    private LinearLayout card(String section) {
        LinearLayout l = column(); l.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable panel = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{CARD, 0xff15102d});
        panel.setCornerRadius(dp(16)); panel.setStroke(dp(1), cardCount++ % 2 == 0 ? 0xff824475 : 0xff51427e);
        l.setBackground(panel); root.addView(l, -1, -2);
        View space = new View(this); root.addView(space, -1, dp(14));
        panels.add(l); panelGaps.add(space); panelPages.add(section); return l;
    }
    private void showPage(String selected) {
        page = selected;
        for (int i = 0; i < panels.size(); i++) {
            int visibility = panelPages.get(i).equals(page) ? View.VISIBLE : View.GONE;
            panels.get(i).setVisibility(visibility); panelGaps.get(i).setVisibility(visibility);
        }
        for (int i = 0; i < tabs.length; i++) {
            boolean active = pages[i].equals(page);
            tabs[i].setTextColor(active ? BG : ACCENT);
            GradientDrawable shape = background(active ? ACCENT : CARD, 10);
            shape.setStroke(dp(1), active ? ACCENT : 0xff824475);
            tabs[i].setBackground(new RippleDrawable(ColorStateList.valueOf(0x55ff4fa3), shape, null));
        }
        if (scroller != null) scroller.post(() -> scroller.scrollTo(0, 0));
    }
    private Button button(String s) {
        Button b = new Button(this); b.setText(s); b.setTextColor(ACCENT); b.setAllCaps(false);
        b.setTypeface(Typeface.create("monospace", Typeface.BOLD)); b.setTextSize(12);
        GradientDrawable shape = background(0xff271b46, 10); shape.setStroke(dp(1), 0xff92558f);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55ff4fa3), shape, null));
        b.setMinHeight(dp(44)); b.setPadding(dp(7), dp(6), dp(7), dp(6)); return b;
    }
    private SeekBar neonSeek() {
        SeekBar s = new SeekBar(this);
        s.setProgressTintList(ColorStateList.valueOf(PINK));
        s.setThumbTintList(ColorStateList.valueOf(ACCENT));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(0xff534070));
        return s;
    }
    private void neonSwitch(Switch s) {
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{ACCENT, MUTED}));
        s.setTrackTintList(new ColorStateList(states, new int[]{0xffb72b85, 0xff49375f}));
    }
    private void weighted(LinearLayout l, View v) { l.addView(v, new LinearLayout.LayoutParams(0, -2, 1)); }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        scroller = new ScrollView(this); scroller.setBackgroundColor(BG);
        if (Build.VERSION.SDK_INT >= 35) {
            scroller.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom); return insets;
            });
        }
        root = column(); root.setPadding(dp(18), dp(20), dp(18), dp(24)); scroller.addView(root); setContentView(scroller);
        NeonHeader hero = new NeonHeader(this);
        GradientDrawable frame = background(BG, 16); frame.setStroke(dp(1), PINK);
        hero.setBackground(frame); hero.setClipToOutline(true);
        root.addView(hero, -1, dp(174)); gap(root, 16);
        LinearLayout nav = row(); root.addView(nav);
        for (int i = 0; i < pages.length; i++) {
            final String name = pages[i]; tabs[i] = button(name); weighted(nav, tabs[i]);
            tabs[i].setOnClickListener(v -> showPage(name));
        }
        gap(root, 14);
        status = label("", 14, PINK); root.addView(status);
        LinearLayout player = card("PLAYER");
        player.addView(label("●  NOW PLAYING", 12, PINK)); gap(player, 8);
        now = label("Choose a track", 22, TEXT); player.addView(now); gap(player, 10);
        LinearLayout controls = row(); player.addView(controls);
        Button prev = button("Previous"); weighted(controls, prev);
        play = button("Play"); weighted(controls, play);
        Button next = button("Next"); weighted(controls, next);
        prev.setOnClickListener(v -> { if (service != null) service.previous(); });
        play.setOnClickListener(v -> {
            if (service != null) {
                if (service.playing() || service.preparing()) service.pause(); else service.play();
            }
        });
        next.setOnClickListener(v -> { if (service != null) service.next(); });
        gap(player, 10); volumeText = label("Base volume", 16, TEXT); player.addView(volumeText);
        volume = neonSeek(); player.addView(volume);
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { if (user && service != null) service.setBase(p); }
            public void onStartTrackingTouch(SeekBar s) { draggingVolume = true; }
            public void onStopTrackingTouch(SeekBar s) { draggingVolume = false; }
        });
        player.addView(label("Bluetooth audio uses your phone’s selected media output.", 13, MUTED));
        route = label("Audio route pending", 13, MUTED); player.addView(route);
        Button bluetooth = button("Bluetooth settings"); player.addView(bluetooth);
        bluetooth.setOnClickListener(v -> openSettings(Settings.ACTION_BLUETOOTH_SETTINGS));
        Button quickAdd = button("Add audio files"); player.addView(quickAdd);
        quickAdd.setOnClickListener(v -> pick());
        timerText = label("SLEEP TIMER  /  OFF", 12, PINK); player.addView(timerText); gap(player, 6);
        Button timer = button("Set sleep timer"); player.addView(timer);
        timer.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Sleep timer")
            .setItems(new String[]{"Off", "15 minutes", "30 minutes", "60 minutes"}, (d, n) -> {
                if (service != null) { service.setSleepMinutes(new int[]{0, 15, 30, 60}[n]); sync(); }
            }).show());
        LinearLayout compatibility = card("SOUND");
        compatibility.addView(label("Volume compatibility", 20, TEXT));
        gainMode = new Switch(this); neonSwitch(gainMode); gainMode.setText(R.string.in_app_gain); gainMode.setTextColor(TEXT);
        compatibility.addView(gainMode);
        compatibility.addView(label("On adjusts KarFM audio only. Off changes Android’s media volume for all apps. Set a comfortable car volume while parked first.", 14, MUTED));
        disconnectGuard = new Switch(this); neonSwitch(disconnectGuard);
        disconnectGuard.setText(R.string.pause_bluetooth); disconnectGuard.setTextColor(TEXT);
        compatibility.addView(disconnectGuard);
        disconnectGuard.setOnCheckedChangeListener((v, checked) -> {
            if (!updating && service != null) service.setPauseOnDisconnect(checked);
        });
        gainMode.setOnCheckedChangeListener((v, checked) -> {
            if (!updating && service != null) { service.setGainMode(checked); sync(); }
        });
        Button guide = button("Bluetooth volume guide"); compatibility.addView(guide);
        guide.setOnClickListener(v -> volumeGuide());
        LinearLayout eqCard = card("SOUND");
        equalizer = new Switch(this); neonSwitch(equalizer); equalizer.setText(R.string.equalizer); equalizer.setTextSize(20);
        equalizer.setTextColor(TEXT); eqCard.addView(equalizer);
        equalizer.setOnCheckedChangeListener((v, checked) -> {
            if (!updating && service != null) service.setEqEnabled(checked);
        });
        eqStatus = label("Select a track to detect supported EQ bands.", 14, MUTED); eqCard.addView(eqStatus);
        profileText = label("OUTPUT PROFILE  /  default", 12, PINK); eqCard.addView(profileText);
        eqRows = column(); eqCard.addView(eqRows);
        Button flat = button("Reset EQ to 0 dB"); eqCard.addView(flat);
        flat.setOnClickListener(v -> {
            if (service != null) {
                int count = service.eqDb().length;
                for (int i = 0; i < count; i++) service.setEqDb(i, 0);
                shownBands = new int[0]; sync();
            }
        });
        LinearLayout presets = row(); eqCard.addView(presets);
        for (String preset : new String[]{"Bass", "Vocal", "Treble"}) {
            Button b = button(preset); weighted(presets, b);
            b.setOnClickListener(v -> {
                if (service != null) {
                    service.applyPreset(preset); rebuildEq(service.eqHz());
                }
            });
        }
        LinearLayout drive = card("PLAYER");
        automatic = new Switch(this); neonSwitch(automatic); automatic.setText("Legacy volume boost"); automatic.setTextColor(TEXT);
        automatic.setTextSize(20); drive.addView(automatic);
        drive.addView(label("Drive Mode handles automatic speed volume by default. Enabling legacy boost turns Drive Mode off.",13,MUTED));
        automatic.setOnCheckedChangeListener((v, checked) -> {
            if (updating || service == null) return;
            if (checked && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION);
                return;
            }
            if (!service.setAutomatic(checked)) toast(service.error().isEmpty() ? "Precise location is required." : service.error());
            sync();
        });
        speed = label("GPS speed unavailable", 15, MUTED); drive.addView(speed); gap(drive, 12);
        ceilingText = label("Automatic ceiling", 15, PINK); drive.addView(ceilingText);
        ceilingBar = neonSeek(); ceilingBar.setMax(100); drive.addView(ceilingBar);
        drive.addView(label("The ceiling limits automatic boosts. Your manual base volume is preserved.", 13, MUTED));
        ceilingBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int p, boolean user) {
                if (user && service != null) { service.setCeiling(p); ceilingText.setText(getString(R.string.ceiling_value, p)); }
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
        drive.addView(label("Speed / extra volume", 18, TEXT));
        drive.addView(label("Drag the points. Horizontal axis is km/h, vertical axis is added volume (% of range).", 13, MUTED));
        graph = new CurveView(this); drive.addView(graph, -1, dp(210));
        graph.setListener(points -> { if (service != null) { service.setCurve(points); updatePointControls(points); } });
        Button editPoints = button("Show point sliders"); drive.addView(editPoints);
        pointRows = column(); drive.addView(pointRows); pointRows.setVisibility(View.GONE);
        editPoints.setOnClickListener(v -> {
            boolean show = pointRows.getVisibility() != View.VISIBLE;
            pointRows.setVisibility(show ? View.VISIBLE : View.GONE);
            editPoints.setText(show ? "Hide point sliders" : "Show point sliders");
        });
        graph.setOnClickListener(v -> editPoints.performClick());
        for (int i = 0; i < 5; i++) {
            final int n = i;
            TextView t = label("", 13, MUTED); pointLabels[i] = t; pointRows.addView(t);
            SeekBar s = neonSeek(); s.setMax(40); pointBars[i] = s; pointRows.addView(s);
            s.setContentDescription("Extra volume at " + VolumeCurve.SPEEDS[i] + " kilometers per hour");
            s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar bar, int value, boolean user) {
                    if (!user || service == null) return;
                    int[] points = service.curve();
                    points[n] = VolumeCurve.clampPoint(n, value, points);
                    service.setCurve(points); graph.setPoints(points); updatePointControls(points);
                }
                public void onStartTrackingTouch(SeekBar b) {}
                public void onStopTrackingTouch(SeekBar b) {}
            });
        }
        Button reset = button("Reset curve"); drive.addView(reset);
        reset.setOnClickListener(v -> { if (service != null) { service.setCurve(VolumeCurve.DEFAULTS); sync(); } });
        LinearLayout mode=card("DRIVE MODE");
        mode.addView(label("●  DRIVE MODE",12,PINK));
        driveSwitch=new Switch(this); neonSwitch(driveSwitch); driveSwitch.setText("Speed remix & automatic volume");
        driveSwitch.setTextColor(TEXT); driveSwitch.setTextSize(20); mode.addView(driveSwitch);
        driveSwitch.setOnCheckedChangeListener((v,checked) -> {
            if(updating || service==null) return;
            if(checked && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},DRIVE_LOCATION);
                return;
            }
            if(!checked && service.testSpeed()>=0) endTest();
            if(!service.setDriveMode(checked)) toast(service.error().isEmpty() ? "GPS unavailable." : service.error());
            sync();
        });
        driveRead=label("Speed unavailable",16,ACCENT); mode.addView(driveRead);
        analysisStatus=label("Add a music folder to analyze songs.",14,MUTED); mode.addView(analysisStatus);
        gap(mode,10); mode.addView(label("Intensity / speed",18,TEXT));
        mode.addView(label("Drag the points vertically. Grid marks are 5 km/h; playback changes continuously.",13,MUTED));
        driveGraph=new DriveGraph(this); mode.addView(driveGraph,-1,dp(210));
        driveGraph.listener(p -> { if(service!=null) service.setDrivePoints(p); });
        Button resetDrive=button("Reset intensity curve"); mode.addView(resetDrive);
        resetDrive.setOnClickListener(v -> { if(service!=null) { service.setDrivePoints(DriveCurve.DEFAULT); sync(); } });
        testSwitch=new Switch(this); neonSwitch(testSwitch); testSwitch.setText("Parked speed test");
        testSwitch.setTextColor(TEXT); mode.addView(testSwitch);
        testBar=neonSeek(); testBar.setMax(120); testBar.setContentDescription("Simulated speed in kilometers per hour");
        mode.addView(testBar);
        testSwitch.setOnCheckedChangeListener((v,checked) -> {
            if(updating || service==null) return;
            if(checked) {
                beforeTest=service.driveMode(); service.setTestSpeed(testBar.getProgress());
                service.setDriveMode(true);
            } else endTest();
            sync();
        });
        testBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b,int p,boolean user) {
                if(user && service!=null && service.testSpeed()>=0) service.setTestSpeed(p);
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
        LinearLayout library = card("LIBRARY"); library.addView(label("Local library", 20, TEXT));
        Button add = button("Add audio files"); library.addView(add); add.setOnClickListener(v -> pick());
        Button addFolder=button("Add music folder"); library.addView(addFolder);
        addFolder.setOnClickListener(v -> pickFolder());
        library.addView(label("Includes subfolders. Read-only access is retained when the provider permits it. Cloud files may require a download.",13,MUTED));
        folderStatus=label("",14,ACCENT); library.addView(folderStatus);
        folderRows=column(); library.addView(folderRows);
        Button retry=button("Retry failed analysis"); library.addView(retry);
        retry.setOnClickListener(v -> { if(service!=null) service.folders().retry(); });
        list = column(); library.addView(list);
        Button clear = button("Clear library"); library.addView(clear);
        clear.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage("Remove all tracks from KarFM? Your files will remain on the device.")
            .setNegativeButton("Cancel", null).setPositiveButton("Clear", (d, w) -> {
                if (service != null) {
                    ArrayList<Uri> old = service.tracks(); service.clearTracks();
                    for (Uri uri : old) {
                        try { getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                        catch (SecurityException ignored) {}
                    }
                    rebuildList();
                }
            }).show());
        showPage(state == null ? "PLAYER" : state.getString("page", "PLAYER"));
        binding = bindService(new Intent(this, PlayerService.class), connection, BIND_AUTO_CREATE);
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state); state.putString("page", page);
    }
    @Override protected void onStart() {
        super.onStart(); handler.post(refresh);
    }
    @Override protected void onStop() {
        if(service!=null && service.testSpeed()>=0) endTest();
        handler.removeCallbacks(refresh); super.onStop();
    }
    private void endTest() {
        if(service==null) return;
        if(!beforeTest) service.setDriveMode(false);
        else service.setTestSpeed(-1);
    }
    @Override protected void onDestroy() {
        if (binding) { unbindService(connection); binding = false; bound = false; service = null; }
        super.onDestroy();
    }
    private void sync() {
        if (service == null) return;
        updating = true;
        automatic.setChecked(service.automatic());
        gainMode.setChecked(service.gainMode()); equalizer.setChecked(service.eqEnabled());
        disconnectGuard.setChecked(service.pauseOnDisconnect());
        ceilingText.setText(getString(R.string.ceiling_value, service.ceiling()));
        ceilingBar.setProgress(service.ceiling());
        int minutes = service.sleepMinutes();
        timerText.setText(minutes == 0 ? getString(R.string.timer_off) : getString(R.string.timer_minutes, minutes));
        profileText.setText(getString(R.string.output_profile, service.profile().toUpperCase(Locale.US)));
        route.setText(service.route());
        int[] bands = service.eqHz();
        if (!Arrays.equals(shownBands, bands) || !shownProfile.equals(service.profile())) {
            shownBands = bands.clone(); shownProfile = service.profile(); rebuildEq(bands);
        }
        eqStatus.setText(!service.eqStatus().isEmpty() ? service.eqStatus() : bands.length == 0
            ? "Select a track to detect supported EQ bands."
            : "Adjust each band in dB. Positive gain uses automatic headroom.");
        ArrayList<Uri> tracks = service.tracks(); int i = service.index();
        if(!tracks.equals(displayedTracks)) rebuildList();
        for(int n=0;n<tracks.size() && n<trackDetails.size();n++) {
            TrackAnalysis a=service.folders().result(tracks.get(n));
            String detail=a==null ? "Normal playback · analysis pending or unavailable" :
                a.flat ? String.format(Locale.US,"%.1f BPM · flat · volume only",a.bpm) :
                String.format(Locale.US,"%.1f BPM · %.0f bars · L/M/H %.2f / %.2f / %.2f",
                    a.bpm,a.duration/a.bar(),a.bands[0],a.bands[1],a.bands[2]);
            if(a!=null && !a.flat) detail+=String.format(Locale.US,"\nPreset · build %.0fs / drop %.0fs · pitch estimates %.0f / %.0f / %.0f",
                a.build,a.drop,a.notes[0],a.notes[1],a.notes[2]);
            trackDetails.get(n).setText(detail);
        }
        FolderLibrary folders=service.folders();
        if(folders!=null) {
            folderStatus.setText(folders.status()); analysisStatus.setText(folders.status());
            String key=folders.roots().toString();
            if(!key.equals(displayedFolders)) {
                displayedFolders=key; folderRows.removeAllViews();
                for(Uri uri:folders.roots()) {
                    Button remove=button("Remove folder · "+title(this,uri)); folderRows.addView(remove);
                    remove.setOnClickListener(v -> new AlertDialog.Builder(this)
                        .setMessage("Remove this folder from KarFM? Original files stay untouched.")
                        .setNegativeButton("Cancel",null).setPositiveButton("Remove",(d,w) -> service.folders().remove(uri)).show());
                }
            }
        }
        driveSwitch.setChecked(service.driveMode());
        boolean testing=service.testSpeed()>=0;
        testSwitch.setChecked(testing); testBar.setEnabled(testing);
        if(testing && testBar.getProgress()!=(int)service.testSpeed()) testBar.setProgress((int)service.testSpeed());
        double ds=service.driveSpeed();
        driveRead.setText(ds<0 ? "GPS speed unavailable · normal playback" :
            String.format(Locale.US,"%.0f km/h  ·  %.0f%% intensity%s",ds,service.driveIntensity()*100,testing ? " · TEST" : ""));
        driveGraph.points(service.drivePoints()); driveGraph.speed(ds);
        Uri current = i >= 0 && i < tracks.size() ? tracks.get(i) : null;
        if (!Objects.equals(current, shownTrack)) {
            shownTrack = current; shownTitle = current == null ? "" : title(this, current);
        }
        now.setText(current == null ? "Choose a track" : shownTitle);
        play.setText(service.preparing() ? "Cancel" : service.playing() ? "Pause" : "Play");
        speed.setText(service.speed() < 0 ? (service.automatic() ? "Waiting for GPS speed" : "Automatic adjustment off")
            : String.format(Locale.US, "%.0f km/h  •  GPS", service.speed()));
        volumeText.setText(getString(service.gainMode() ? R.string.gain_value : R.string.volume_value,
            service.base(), service.controlMax(), service.currentVolume()));
        if (!draggingVolume) { volume.setMax(service.controlMax()); volume.setProgress(service.base()); }
        int[] points = service.curve(); graph.setPoints(points); updatePointControls(points);
        status.setText(service.error());
        status.setVisibility(service.error().isEmpty() ? View.GONE : View.VISIBLE);
        updating = false;
    }
    private void updatePointControls(int[] points) {
        for (int i = 0; i < 5; i++) {
            pointLabels[i].setText(getString(R.string.curve_point, VolumeCurve.SPEEDS[i], points[i]));
            if (pointBars[i].getProgress() != points[i]) pointBars[i].setProgress(points[i]);
        }
    }
    private void rebuildEq(int[] bands) {
        eqRows.removeAllViews();
        if (service == null) return;
        int[] values = service.eqDb();
        int min = service.eqMin(), max = service.eqMax();
        for (int i = 0; i < bands.length; i++) {
            final int band = i;
            String frequency = bands[i] >= 1000 ? String.format(Locale.US, "%.1f kHz", bands[i] / 1000.0) : bands[i] + " Hz";
            TextView t = label(frequency + "   " + values[i] + " dB  ·  Tap to edit", 15, TEXT); eqRows.addView(t);
            t.setOnClickListener(v -> editDb(band, frequency, min, max));
            SeekBar bar = neonSeek(); bar.setMax(max - min); bar.setProgress(values[i] - min);
            bar.setContentDescription(frequency + " equalizer gain"); eqRows.addView(bar);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar b, int p, boolean user) {
                    if (user && service != null) {
                        service.setEqDb(band, p + min); t.setText(getString(R.string.eq_band_value, frequency, p + min));
                    }
                }
                public void onStartTrackingTouch(SeekBar b) {}
                public void onStopTrackingTouch(SeekBar b) {}
            });
        }
    }
    private void editDb(int band, String frequency, int min, int max) {
        if (service == null || band >= service.eqDb().length) return;
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        input.setText(String.valueOf(service.eqDb()[band])); input.selectAll();
        new AlertDialog.Builder(this).setTitle(frequency + " gain (dB)")
            .setMessage("Enter a whole number from " + min + " to " + max + ".")
            .setView(input).setNegativeButton("Cancel", null)
            .setPositiveButton("Apply", (d, w) -> {
                try {
                    int value = Integer.parseInt(input.getText().toString());
                    if (value < min || value > max) { toast("Gain is outside the supported range."); return; }
                    if (service != null) { service.setEqDb(band, value); rebuildEq(service.eqHz()); }
                } catch (NumberFormatException ex) { toast("Enter a whole number."); }
            }).show();
    }
    private void openSettings(String action) {
        try { startActivity(new Intent(action)); }
        catch (ActivityNotFoundException ex) { toast("Open Settings manually on this device."); }
    }
    private void volumeGuide() {
        new AlertDialog.Builder(this).setTitle("Bluetooth volume guide")
            .setMessage("While parked, start with low volume. Pair the phone and select Bluetooth audio in the car.\n\nIf phone and car volume sync poorly, try In-app gain mode. It can attenuate KarFM up to its original level. Set the car volume to a comfortable maximum first.\n\nTo try independent Bluetooth volume, open Settings → About phone and tap Build number seven times. Then open System → Developer options → Disable absolute volume, if available. Turn it on, reconnect Bluetooth and test both volume controls. Menus vary by phone. Turn it off again if it worsens sound.")
            .setNegativeButton("Close", null)
            .setPositiveButton("Developer options", (d, w) -> openSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)).show();
    }
    private void rebuildList() {
        list.removeAllViews(); trackDetails.clear(); if (service == null) return;
        ArrayList<Uri> tracks = service.tracks();
        displayedTracks=new ArrayList<>(tracks);
        if (tracks.isEmpty()) { list.addView(label("Add music downloaded to this device.", 15, MUTED)); return; }
        for (int i = 0; i < tracks.size(); i++) {
            final int index = i;
            Button b = button((i + 1) + ".  " + title(this, tracks.get(i)));
            b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START); b.setSingleLine(true);
            list.addView(b, -1, -2); b.setOnClickListener(v -> { if (service != null) service.select(index); });
            TextView detail=label("",12,MUTED); list.addView(detail); trackDetails.add(detail);
        }
    }
    private void pick() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(intent, PICK); } catch (ActivityNotFoundException e) { toast("No file picker available."); }
    }
    private void pickFolder() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION |
                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try { startActivityForResult(intent,TREE); } catch(ActivityNotFoundException ex) { toast("No folder picker available."); }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if(request==TREE && result==RESULT_OK && data!=null && data.getData()!=null) {
            Uri tree=data.getData();
            try {
                getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                if(service!=null) service.folders().add(tree);
                else pendingTrees.add(tree);
            } catch(RuntimeException ex) { toast("This provider cannot retain folder access. Choose another folder."); }
            return;
        }
        if (request != PICK || result != RESULT_OK || data == null) return;
        ArrayList<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
        } else if (data.getData() != null) uris.add(data.getData());
        ArrayList<Uri> retained = new ArrayList<>();
        for (Uri uri : uris) {
            if (uri == null) continue;
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                retained.add(uri);
            } catch (RuntimeException e) { toast("A selected file could not be retained."); }
        }
        if (service != null) { service.addTracks(retained); rebuildList(); }
        else pendingTracks.addAll(retained);
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if(code==DRIVE_LOCATION) {
            if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED && service!=null)
                service.setDriveMode(true);
            else {
                if(service!=null) service.setDriveMode(false);
                toast("Precise location is needed for Drive Mode.");
            }
            if(service!=null) sync();
        } else if (code == LOCATION) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                if (service == null) pendingAutomatic = true;
                else if (!service.setAutomatic(true)) toast(service.error());
            } else toast("Precise location is needed for GPS speed.");
            if (service != null) sync();
        }
    }
    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
    public static String title(Context context, Uri uri) {
        try (Cursor c = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) { String s = c.getString(0); if (s != null) return s; }
        } catch (RuntimeException ignored) {}
        return uri.getLastPathSegment() == null ? "Audio file" : uri.getLastPathSegment();
    }
}
