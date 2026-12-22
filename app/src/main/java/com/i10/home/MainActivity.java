package com.i10.home;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements DashView.Taps {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private DashView view;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("home", MODE_PRIVATE);
        view = new DashView(this, this);
        setContentView(view);
        startForegroundService(new Intent(this, DriveService.class));
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        startForegroundService(new Intent(this, DriveService.class)); // starts GPS now that it is allowed
    }

    @Override protected void onResume() { super.onResume(); fullScreen(); handler.removeCallbacks(tick); handler.post(tick); }
    @Override protected void onPause() { super.onPause(); handler.removeCallbacks(tick); }
    @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); if (focus) fullScreen(); }
    @Override public void onBackPressed() { } // a home screen has nowhere to go back to

    private void fullScreen() {
        view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() { refresh(); handler.postDelayed(this, 500); }
    };

    private void refresh() {
        DashView.Data d = new DashView.Data();
        Date t = new Date();
        d.night = prefs.getBoolean("night", true);
        d.clock = DateFormat.format(DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm", t).toString();
        d.date = DateFormat.format("EEEE, d MMMM", t).toString();
        DriveService s = DriveService.now;
        if (s != null) {
            d.trip = String.format(Locale.US, "Trip %.1f km, %d min", s.tripKm(), s.tripMinutes());
            if (s.speed() >= 0) d.speed = String.valueOf(s.speed());
            d.source = s.obdLive() ? "OBD2 adapter connected"
                    : s.adapterChosen() ? (s.gpsLive() ? "Adapter offline: using GPS" : "Connecting to adapter")
                    : s.gpsLive() ? "Speed from GPS" : "Waiting for GPS";
            if (s.rpm() >= 0) d.rpm = String.format(Locale.US, "%,d", s.rpm());
            if (s.coolant() != Integer.MIN_VALUE) d.temp = s.coolant() + " °C";
            if (s.kmpl() > 0) d.kmpl = String.format(Locale.US, "%.1f", Math.min(99.9, s.kmpl()));
        }
        song(d);
        view.show(d);
    }

    // ---- music ----

    private boolean canReadSongs() {
        String on = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return on != null && on.contains(getPackageName());
    }

    private MediaController player() {
        if (!canReadSongs()) return null;
        try {
            MediaSessionManager m = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> all = m.getActiveSessions(new ComponentName(this, MediaListener.class));
            for (MediaController c : all) if (playing(c)) return c;
            return all.isEmpty() ? null : all.get(0);
        } catch (SecurityException e) { return null; }
    }

    private static boolean playing(MediaController c) {
        return c.getPlaybackState() != null && c.getPlaybackState().getState() == PlaybackState.STATE_PLAYING;
    }

    private void song(DashView.Data d) {
        MediaController c = player();
        MediaMetadata m = c == null ? null : c.getMetadata();
        String title = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_TITLE);
        d.playing = c != null ? playing(c) : ((AudioManager) getSystemService(AUDIO_SERVICE)).isMusicActive();
        if (title == null || title.isEmpty()) {
            d.title = d.playing ? "Music playing" : "Music";
            d.artist = canReadSongs() || lowRam() ? "Tap to open your player" : "Hold here to show song names";
            return;
        }
        d.title = title;
        String artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        d.artist = artist == null ? "" : artist;
        long len = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        PlaybackState st = c.getPlaybackState();
        if (len > 0 && st != null) {
            long pos = st.getPosition();
            if (d.playing) pos += (long) ((SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
            pos = Math.max(0, Math.min(len, pos));
            d.progress = pos / (float) len;
            d.pos = clock(pos);
            d.len = clock(len);
        }
    }

    private static String clock(long ms) { return String.format(Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60); }
    private boolean lowRam() { return ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).isLowRamDevice(); }

    private void mediaKey(int key) {
        AudioManager a = (AudioManager) getSystemService(AUDIO_SERVICE);
        a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
    }

    // ---- taps ----

    @Override public void tap(int w) {
        switch (w) {
            case DashView.MAPS: open("maps", "Choose your maps app", "Maps"); break;
            case DashView.PHONE: open("phone", "Choose the Bluetooth phone app", "Bluetooth"); break;
            case DashView.RADIO: open("radio", "Choose the radio app", "Radio"); break;
            case DashView.YTMUSIC: open("ytmusic", "Choose an app for this button", "YT Music"); break;
            case DashView.SONG: open("music", "Choose your music app", "YT Music"); break;
            case DashView.SETTINGS: go(new Intent(Settings.ACTION_SETTINGS)); break;
            case DashView.ALL: allApps(); break;
            case DashView.THEME: prefs.edit().putBoolean("night", !prefs.getBoolean("night", true)).apply(); refresh(); break;
            case DashView.PREV: mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS); break;
            case DashView.PLAY: mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); break;
            case DashView.NEXT: mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT); break;
            case DashView.RESET: askReset(); break;
            case DashView.SOURCE: chooseAdapter(); break;
            default: break;
        }
    }

    /** Hold a button to change which app it opens. */
    @Override public void hold(int w) {
        switch (w) {
            case DashView.MAPS: pick("maps", "Choose your maps app"); break;
            case DashView.PHONE: pick("phone", "Choose the Bluetooth phone app"); break;
            case DashView.RADIO: pick("radio", "Choose the radio app"); break;
            case DashView.YTMUSIC: pick("ytmusic", "Choose an app for this button"); break;
            case DashView.SONG:
                if (canReadSongs() || lowRam()) pick("music", "Choose your music app");
                else go(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
                break;
            case DashView.ALL: go(new Intent(Settings.ACTION_HOME_SETTINGS)); break;
            default: tap(w); break;
        }
    }

    private void go(Intent i) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { Toast.makeText(this, "This stereo does not have that screen", Toast.LENGTH_LONG).show(); }
    }

    private void open(String key, String title, String usual) {
        String saved = prefs.getString("app_" + key, null);
        Intent i = null;
        if (saved != null) i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(ComponentName.unflattenFromString(saved));
        if (i != null && getPackageManager().resolveActivity(i, 0) == null) i = null; // app was removed
        if (i == null) for (App a : apps()) if (a.name.trim().equalsIgnoreCase(usual)) { // name shown under the icon on this stereo
            i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.id);
            break;
        }
        if (i == null) pick(key, title); else go(i);
    }

    private static final class App {
        final String name; final ComponentName id;
        App(String name, ComponentName id) { this.name = name; this.id = id; }
    }

    private List<App> apps() {
        PackageManager pm = getPackageManager();
        List<App> out = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0))
            if (!r.activityInfo.packageName.equals(getPackageName()))
                out.add(new App(r.loadLabel(pm).toString(), new ComponentName(r.activityInfo.packageName, r.activityInfo.name)));
        Collections.sort(out, new Comparator<App>() {
            @Override public int compare(App a, App b) { return a.name.compareToIgnoreCase(b.name); }
        });
        return out;
    }

    private void pick(final String key, String title) {
        final List<App> all = apps();
        String[] names = new String[all.size()];
        for (int i = 0; i < names.length; i++) names[i] = all.get(i).name;
        new AlertDialog.Builder(this).setTitle(title).setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface di, int n) {
                prefs.edit().putString("app_" + key, all.get(n).id.flattenToString()).apply();
                Toast.makeText(MainActivity.this, all.get(n).name + " saved. Hold the button to change it.", Toast.LENGTH_LONG).show();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void allApps() {
        final List<App> all = apps();
        String[] names = new String[all.size() + 1];
        names[0] = "Change home screen (go back to the old one)";
        for (int i = 1; i < names.length; i++) names[i] = all.get(i - 1).name;
        new AlertDialog.Builder(this).setTitle("All apps").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface di, int n) {
                if (n == 0) go(new Intent(Settings.ACTION_HOME_SETTINGS));
                else go(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(all.get(n - 1).id));
            }
        }).setNegativeButton("Close", null).show();
    }

    private void askReset() {
        new AlertDialog.Builder(this).setTitle("Reset trip?").setPositiveButton("Reset", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface di, int n) { if (DriveService.now != null) DriveService.now.resetTrip(); refresh(); }
        }).setNegativeButton("Cancel", null).show();
    }

    private void chooseAdapter() {
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        final List<String> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        ids.add(""); names.add("No adapter, use GPS only");
        if (bt != null && bt.isEnabled() && bt.getBondedDevices() != null)
            for (BluetoothDevice dev : bt.getBondedDevices()) { ids.add(dev.getAddress()); names.add(dev.getName() == null ? dev.getAddress() : dev.getName()); }
        ids.add(null); names.add("Pair a new adapter in Bluetooth settings");
        new AlertDialog.Builder(this).setTitle("OBD2 adapter").setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface di, int n) {
                if (ids.get(n) == null) { go(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); return; }
                prefs.edit().putString("obd", ids.get(n)).apply();
                if (DriveService.now != null) DriveService.now.useAdapter();
                refresh();
            }
        }).setNegativeButton("Cancel", null).show();
    }
}
