package com.i10.home;

import android.Manifest;
import android.app.Activity;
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
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.format.DateFormat;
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
    private AppsView menu;
    private boolean menuOpen;
    private String choosing; // which button the menu is choosing an app for, or null
    private PhoneMusic phone;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("home", MODE_PRIVATE);
        view = new DashView(this, this);
        menu = new AppsView(this, menuTaps);
        phone = new PhoneMusic(this);
        setContentView(view);
        startForegroundService(new Intent(this, DriveService.class));
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        startForegroundService(new Intent(this, DriveService.class)); // starts GPS now that it is allowed
    }

    @Override protected void onResume() { super.onResume(); fullScreen(); view.setActive(true); handler.removeCallbacks(tick); handler.post(tick); }
    @Override protected void onPause() { super.onPause(); view.setActive(false); handler.removeCallbacks(tick); }
    @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); if (focus) fullScreen(); }
    @Override public void onBackPressed() { closeMenu(); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); closeMenu(); } // Home button
    @Override protected void onDestroy() { super.onDestroy(); phone.close(); }

    private void fullScreen() {
        (menuOpen ? menu : view).setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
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
            d.speed = s.speed();
            d.badge = s.obdLive() ? "OBD2" : s.gpsLive() ? "GPS" : "Searching";
            d.badgeIcon = s.obdLive() ? DashView.I_OBD : s.gpsLive() ? DashView.I_GPS : DashView.I_WAIT;
            String km = String.format(Locale.US, "%.1f km", s.tripKm());
            int m = s.tripMinutes();
            String time = m < 60 ? m + " min" : m / 60 + " h " + m % 60 + " m";
            if (s.obdLive()) {
                reading(d, 0, DashView.I_RPM, s.rpm() < 0 ? "--" : String.format(Locale.US, "%,d", s.rpm()), "", "Engine RPM");
                reading(d, 1, DashView.I_TEMP, s.coolant() == Integer.MIN_VALUE ? "--" : s.coolant() + " °C", "", "Coolant");
                reading(d, 2, DashView.I_FUEL, s.kmpl() < 0 ? "--" : String.format(Locale.US, "%.1f", Math.min(99.9, s.kmpl())), "kmpl", "Mileage");
                reading(d, 3, DashView.I_RESET, km, "", "Trip, " + time);
            } else { // without the adapter these come from GPS
                reading(d, 0, DashView.I_ROAD, km, "", "Trip distance");
                reading(d, 1, DashView.I_TIME, time, "", "Driving time");
                reading(d, 2, DashView.I_RPM, s.average() < 0 ? "--" : s.average() + " km/h", "", "Avg speed");
                reading(d, 3, DashView.I_RESET, "Reset", "", "New trip");
            }
        }
        song(d);
        view.show(d);
    }

    private static void reading(DashView.Data d, int n, int icon, String value, String unit, String name) {
        d.icon[n] = icon; d.value[n] = value; d.unit[n] = unit; d.name[n] = name;
    }

    // ---- music ----

    private void song(DashView.Data d) {
        phone.keepLinked();
        d.fromAuto = prefs.getBoolean("fromAuto", false);
        if (d.fromAuto) {
            d.playing = phone.autoPlaying();
            boolean linked = phone.connected();
            d.title = linked ? phone.title() : "";
            d.artist = linked ? phone.artist() : "";
            if (d.title.isEmpty()) {
                d.title = d.playing ? "Playing from your phone" : "Music from your phone";
                d.artist = linked ? "Tap to open" : "Connect Bluetooth for song names";
            }
            return;
        }
        d.playing = phone.playing();
        d.title = phone.title();
        d.artist = phone.artist();
        if (d.title.isEmpty()) { d.title = "Bluetooth music"; d.artist = d.playing ? "Playing from your phone" : "Play a song on your phone"; }
    }

    /** Package of the app behind the Android Auto button. */
    private String autoApp() {
        String saved = prefs.getString("app_auto", null);
        ComponentName c = saved == null ? null : ComponentName.unflattenFromString(saved);
        return c == null ? "com.stevenw.headlessunit.android" : c.getPackageName();
    }

    private void music(int what) {
        boolean auto = prefs.getBoolean("fromAuto", false);
        if (what == DashView.PLAY) { if (auto) phone.autoPlayPause(autoApp()); else phone.playPause(); refresh(); }
        else if (auto) phone.autoSkip(autoApp(), what == DashView.NEXT);
        else phone.skip(what == DashView.NEXT);
    }

    private void source(boolean auto) { prefs.edit().putBoolean("fromAuto", auto).apply(); refresh(); }

    // ---- taps ----

    @Override public void tap(int w) {
        switch (w) {
            case DashView.PHONE: open("phone", "Choose the Bluetooth phone app", "Bluetooth"); break;
            case DashView.RADIO: open("radio", "Choose the radio app", "Radio"); break;
            case DashView.AUTO: source(true); open("auto", "Choose the Android Auto app", "com.stevenw.headlessunit.android"); break;
            case DashView.SONG: tap(prefs.getBoolean("fromAuto", false) ? DashView.AUTO : DashView.PHONE); break;
            case DashView.FROM_BT: source(false); break;
            case DashView.FROM_AUTO: source(true); break;
            case DashView.SETTINGS: open("settings", "Choose the settings app", "Settings"); break;
            case DashView.ALL: allApps(); break;
            case DashView.THEME: prefs.edit().putBoolean("night", !prefs.getBoolean("night", true)).apply(); refresh(); break;
            case DashView.PREV: case DashView.PLAY: case DashView.NEXT: music(w); break;
            case DashView.RESET: askReset(); break;
            case DashView.SOURCE: chooseAdapter(); break;
            default: break;
        }
    }

    /** Hold a button to change which app it opens. */
    @Override public void hold(int w) {
        switch (w) {
            case DashView.PHONE: pick("phone", "Choose the Bluetooth phone app"); break;
            case DashView.RADIO: pick("radio", "Choose the radio app"); break;
            case DashView.AUTO: pick("auto", "Choose the Android Auto app"); break;
            case DashView.SONG: new AlertDialog.Builder(this).setTitle("Music details").setMessage(phone.details() + "\n\n" + phone.autoDetails(autoApp())).setPositiveButton("Close", null).show(); break;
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
        if (i == null && usual.contains(".")) i = getPackageManager().getLaunchIntentForPackage(usual);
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

    // ---- app menu ----

    private void pick(String key, String title) { choosing = key; openMenu(title); }
    private void allApps() { choosing = null; openMenu("Apps"); }

    private void openMenu(String title) {
        final List<AppsView.Item> items = new ArrayList<>();
        for (App a : apps()) items.add(new AppsView.Item(a.name, a.id));
        if (choosing == null) items.add(new AppsView.Item("Home screen", null));
        menu.show(items, title, prefs.getBoolean("night", true));
        menuOpen = true;
        view.setActive(false);
        setContentView(menu);
        fullScreen();
        new Thread("icons") {
            @Override public void run() {
                for (AppsView.Item i : items) {
                    Bitmap b = icons.get(i.target);
                    if (b == null) { b = icon(i.target); icons.put(i.target, b); }
                    i.icon = b;
                    menu.postInvalidate();
                }
            }
        }.start();
    }

    private void closeMenu() {
        if (!menuOpen) return;
        menuOpen = false;
        setContentView(view);
        view.setActive(true);
        fullScreen();
        refresh();
    }

    private final java.util.Map<Object, Bitmap> icons = Collections.synchronizedMap(new java.util.HashMap<Object, Bitmap>());

    /** Gives every icon the same size; newer layered icons get rounded square corners to match the stereo's own. */
    private Bitmap icon(Object target) {
        int n = AppsView.ICON;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        try {
            Drawable d = target == null ? getPackageManager().getApplicationIcon(getPackageName()) : getPackageManager().getActivityIcon((ComponentName) target);
            if (d instanceof AdaptiveIconDrawable) {
                Path p = new Path();
                p.addRoundRect(0, 0, n, n, 30, 30, Path.Direction.CW);
                c.clipPath(p);
                AdaptiveIconDrawable a = (AdaptiveIconDrawable) d;
                for (Drawable layer : new Drawable[]{a.getBackground(), a.getForeground()})
                    if (layer != null) { layer.setBounds(-n / 4, -n / 4, n + n / 4, n + n / 4); layer.draw(c); }
            } else { d.setBounds(0, 0, n, n); d.draw(c); }
        } catch (Exception ignored) { } // app removed while the menu was opening
        return b;
    }

    private final AppsView.Taps menuTaps = new AppsView.Taps() {
        @Override public void closed() { closeMenu(); }
        @Override public void picked(AppsView.Item i) {
            ComponentName id = (ComponentName) i.target;
            if (choosing != null) {
                prefs.edit().putString("app_" + choosing, id.flattenToString()).apply();
                closeMenu();
                Toast.makeText(MainActivity.this, i.name + " saved. Hold the button to change it.", Toast.LENGTH_LONG).show();
            } else if (id == null) go(new Intent(Settings.ACTION_HOME_SETTINGS));
            else { go(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(id)); closeMenu(); }
        }
        @Override public void held(AppsView.Item i) { // app info, where it can be uninstalled
            if (i.target != null) go(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ((ComponentName) i.target).getPackageName())));
        }
    };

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
