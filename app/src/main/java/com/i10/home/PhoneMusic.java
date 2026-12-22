package com.i10.home;

import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Shows and controls music that a phone plays to the stereo over Bluetooth.
 * Song names come from the stereo's own Bluetooth announcements; the buttons go through the Bluetooth media service.
 * Neither needs notification access, which Android 8.1 does not offer on 1 GB stereos.
 */
class PhoneMusic {
    private static final String SONG_INFO = "com.android.getelementattrrsp"; // TopWay stereos
    private static final String TRACK = "android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT"; // Android 8.1
    private static final String LINK = "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED";
    private static final String STATE = "android.bluetooth.profile.extra.STATE";
    private static final String SOUND_ON = "com.tw.bt.playa2dpsinkcmd"; // TopWay: send the phone's sound to the speakers

    private final Context context;
    private final AudioManager audio;
    private final List<ComponentName> services = new ArrayList<>();
    private MediaBrowser browser;
    private MediaController controller;
    private int next;
    private long retryAt;
    private boolean closed, autoPaused;
    private String title = "", artist = "", lastSeen = "nothing yet";

    PhoneMusic(Context c) {
        context = c;
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        IntentFilter f = new IntentFilter(SONG_INFO);
        f.addAction(TRACK);
        f.addAction(LINK);
        c.registerReceiver(heard, f);
    }

    void close() {
        closed = true;
        context.unregisterReceiver(heard);
        drop();
    }

    private final BroadcastReceiver heard = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            Bundle b = i.getExtras();
            if (LINK.equals(i.getAction())) {
                if (i.getIntExtra(STATE, -1) == 0) { title = ""; artist = ""; }
                return;
            }
            if (b != null) read(b);
        }
    };

    /** The announcements are undocumented, so take any field that says title or artist. */
    void read(Bundle b) {
        String t = "", a = "";
        StringBuilder names = new StringBuilder();
        for (String key : b.keySet()) {
            Object v;
            try { v = b.get(key); } catch (RuntimeException e) { continue; }
            if (names.length() > 0) names.append(", ");
            names.append(key);
            if (v instanceof MediaMetadata) {
                t = text(((MediaMetadata) v).getString(MediaMetadata.METADATA_KEY_TITLE));
                a = text(((MediaMetadata) v).getString(MediaMetadata.METADATA_KEY_ARTIST));
            } else if (v instanceof String) {
                String k = key.toLowerCase();
                if (k.contains("title") || k.contains("song") || k.equals("name")) t = text((String) v);
                else if (k.contains("artist")) a = text((String) v);
            }
        }
        lastSeen = names.toString();
        if (!t.isEmpty()) { title = t; artist = a; }
    }

    private static String text(String s) { return s == null ? "" : s.trim(); }

    /** Call now and then: links to the Bluetooth media service, and tries again if it went away. */
    void keepLinked() {
        if (closed || controller != null || SystemClock.elapsedRealtime() < retryAt) return;
        retryAt = SystemClock.elapsedRealtime() + 6000;
        if (next >= services.size()) { find(); next = 0; }
        if (services.isEmpty()) return;
        drop();
        try {
            browser = new MediaBrowser(context, services.get(next++), linked, null);
            browser.connect();
        } catch (RuntimeException e) { browser = null; }
    }

    private void find() {
        LinkedHashSet<ComponentName> all = new LinkedHashSet<>();
        for (ResolveInfo r : context.getPackageManager().queryIntentServices(new Intent("android.media.browse.MediaBrowserService"), 0)) {
            String pkg = r.serviceInfo.packageName, name = r.serviceInfo.name;
            if ((pkg + name).toLowerCase().contains("bluetooth") || pkg.equals("com.tw.bt")) all.add(new ComponentName(pkg, name));
        }
        all.add(new ComponentName("com.android.bluetooth", "com.android.bluetooth.a2dpsink.mbs.A2dpMediaBrowserService"));
        services.clear();
        services.addAll(all);
    }

    private void drop() {
        controller = null;
        MediaBrowser b = browser;
        browser = null;
        if (b != null) try { b.disconnect(); } catch (RuntimeException ignored) { }
    }

    private final MediaBrowser.ConnectionCallback linked = new MediaBrowser.ConnectionCallback() {
        @Override public void onConnected() {
            if (browser == null) return;
            try { controller = new MediaController(context, browser.getSessionToken()); }
            catch (RuntimeException e) { controller = null; }
        }
        @Override public void onConnectionSuspended() { controller = null; }
        @Override public void onConnectionFailed() { controller = null; retryAt = SystemClock.elapsedRealtime() + 2000; }
    };

    private String fromService(String key) {
        MediaMetadata m = controller == null ? null : controller.getMetadata();
        return m == null ? "" : text(m.getString(key));
    }

    String title() { return title.isEmpty() ? fromService(MediaMetadata.METADATA_KEY_TITLE) : title; }
    String artist() { return title.isEmpty() ? fromService(MediaMetadata.METADATA_KEY_ARTIST) : artist; }

    boolean playing() {
        if (audio.isMusicActive()) return true; // the service often reports "paused" on these stereos, so trust the sound
        PlaybackState s = controller == null ? null : controller.getPlaybackState();
        return s != null && s.getState() == PlaybackState.STATE_PLAYING;
    }

    void playPause() {
        boolean stop = playing();
        if (!stop) context.sendBroadcast(new Intent(SOUND_ON).putExtra("playCmd", 1));
        if (controller == null) { key(audio, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); return; }
        if (stop) controller.getTransportControls().pause(); else controller.getTransportControls().play();
    }

    void skip(boolean forward) {
        if (controller == null) key(audio, forward ? KeyEvent.KEYCODE_MEDIA_NEXT : KeyEvent.KEYCODE_MEDIA_PREVIOUS);
        else if (forward) controller.getTransportControls().skipToNext();
        else controller.getTransportControls().skipToPrevious();
    }

    // ---- Android Auto: the sound comes through the receiver app, but the phone's Bluetooth link still
    // carries the song name and obeys play and skip, as long as the same phone is connected.

    /** True when a phone is connected for Bluetooth music (profile 11 is the receiving side). */
    boolean connected() {
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        try { return bt != null && bt.isEnabled() && bt.getProfileConnectionState(11) == 2; }
        catch (RuntimeException e) { return false; }
    }

    /** The receiver app may keep its sound open while paused, so remember a pause made here. */
    boolean autoPlaying() {
        boolean sound = audio.isMusicActive();
        if (!sound) autoPaused = false;
        return sound && !autoPaused;
    }

    void autoPlayPause(String app) {
        boolean stop = autoPlaying();
        autoPaused = stop;
        // No SOUND_ON here: it would move the sound from Android Auto to Bluetooth.
        if (controller != null && connected()) {
            if (stop) controller.getTransportControls().pause(); else controller.getTransportControls().play();
        } else autoKey(app, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
    }

    void autoSkip(String app, boolean forward) {
        autoPaused = false;
        if (controller != null && connected()) skip(forward);
        else autoKey(app, forward ? KeyEvent.KEYCODE_MEDIA_NEXT : KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    }

    /** Without the Bluetooth link, press the button straight in the receiver app if it listens for one. */
    private void autoKey(String app, int code) {
        List<ResolveInfo> ears = context.getPackageManager().queryBroadcastReceivers(new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(app), 0);
        if (ears.isEmpty()) { key(audio, code); return; }
        ComponentName to = new ComponentName(app, ears.get(0).activityInfo.name);
        for (int press : new int[]{KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP})
            context.sendBroadcast(new Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(to).putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(press, code)));
    }

    /** What the receiver app offers to other apps, for working out better support. */
    String autoDetails(String app) {
        StringBuilder b = new StringBuilder("Android Auto app: ").append(app);
        try {
            PackageInfo i = context.getPackageManager().getPackageInfo(app, PackageManager.GET_RECEIVERS | PackageManager.GET_SERVICES);
            b.append(" ").append(i.versionName);
            if (i.receivers != null) for (ActivityInfo r : i.receivers) if (r.exported) b.append("\n  R ").append(r.name);
            if (i.services != null) for (ServiceInfo s : i.services) if (s.exported) b.append("\n  S ").append(s.name);
        } catch (PackageManager.NameNotFoundException e) { b.append(" (not found)"); }
        return b.toString();
    }

    /** Presses a media button for whichever app is playing, such as Android Auto. */
    static void key(AudioManager a, int code) {
        a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    String details() {
        StringBuilder b = new StringBuilder("Phone connected for music: ").append(connected() ? "yes" : "no").append("\nButtons linked: ").append(controller == null ? "no" : "yes");
        b.append("\nSong name: ").append(title().isEmpty() ? "none" : "received");
        b.append("\nLast announcement: ").append(lastSeen).append("\nServices tried:");
        for (ComponentName c : services) b.append("\n  ").append(c.getClassName());
        return b.toString();
    }
}
