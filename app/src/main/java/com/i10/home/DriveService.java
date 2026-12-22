package com.i10.home;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

/** Keeps speed, trip and mileage going while Maps or another app is on screen. */
public class DriveService extends Service implements LocationListener {
    static volatile DriveService now;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private ObdReader obd;
    private String address = "";
    private boolean gpsOn;
    private float gpsKmh;
    private long gpsAt, lastTick, lastSave;
    private double km, seconds, fuelKm, litres;

    @Override public void onCreate() {
        prefs = getSharedPreferences("home", MODE_PRIVATE);
        km = prefs.getFloat("km", 0);
        seconds = prefs.getFloat("seconds", 0);
        fuelKm = prefs.getFloat("fuelKm", 0);
        litres = prefs.getFloat("litres", 0);
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("drive", "Speed and trip", NotificationManager.IMPORTANCE_MIN));
        startForeground(1, new Notification.Builder(this, "drive").setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentTitle("Tracking speed and trip").build());
        now = this;
        lastTick = SystemClock.elapsedRealtime();
        handler.post(tick);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) { startGps(); useAdapter(); return START_STICKY; }
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        save();
        if (obd != null) obd.quit();
        if (gpsOn) ((LocationManager) getSystemService(Context.LOCATION_SERVICE)).removeUpdates(this);
        now = null;
    }

    private void startGps() {
        if (gpsOn) return;
        try {
            ((LocationManager) getSystemService(Context.LOCATION_SERVICE))
                    .requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
            gpsOn = true;
        } catch (SecurityException | IllegalArgumentException ignored) { } // no permission yet, or no GPS
    }

    void useAdapter() {
        String want = prefs.getString("obd", "");
        if (want.equals(address)) return;
        if (obd != null) obd.quit();
        obd = null;
        address = want;
        if (!want.isEmpty()) { obd = new ObdReader(want); obd.start(); }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long t = SystemClock.elapsedRealtime();
            double dt = Math.min(2, (t - lastTick) / 1000.0);
            lastTick = t;
            int v = speed();
            if (v > 0) km += v * dt / 3600;
            if (v > 0 || rpm() > 0) seconds += dt;
            if (obdLive() && obd.fuelRate >= 0) { litres += obd.fuelRate * dt; fuelKm += Math.max(0, obd.speed) * dt / 3600; }
            if (t - lastSave > 15000) save();
            handler.postDelayed(this, 500);
        }
    };

    private void save() {
        lastSave = SystemClock.elapsedRealtime();
        prefs.edit().putFloat("km", (float) km).putFloat("seconds", (float) seconds)
                .putFloat("fuelKm", (float) fuelKm).putFloat("litres", (float) litres).apply();
    }

    void resetTrip() { km = seconds = fuelKm = litres = 0; save(); }

    boolean obdLive() { return obd != null && obd.connected; }
    boolean adapterChosen() { return obd != null; }
    boolean gpsLive() { return gpsAt > 0 && SystemClock.elapsedRealtime() - gpsAt < 5000; }

    /** km/h, or -1 when nothing is reporting a speed. */
    int speed() {
        if (obdLive() && obd.speed >= 0) return obd.speed;
        if (gpsLive()) return gpsKmh < 3 ? 0 : Math.round(gpsKmh); // GPS drifts a little when parked
        return -1;
    }
    int rpm() { return obdLive() ? obd.rpm : -1; }
    int coolant() { return obdLive() ? obd.coolant : Integer.MIN_VALUE; }
    double tripKm() { return km; }
    int tripMinutes() { return (int) (seconds / 60); }
    /** km/h over the whole trip, or -1 at the start. */
    int average() { return seconds > 60 ? (int) Math.round(km / (seconds / 3600)) : -1; }
    /** Trip average, or -1 until there is enough driving to mean anything. */
    double kmpl() { return obdLive() && fuelKm > 0.5 && litres > 0.01 ? fuelKm / litres : -1; }

    @Override public void onLocationChanged(Location l) {
        if (!l.hasSpeed()) return;
        gpsKmh = l.getSpeed() * 3.6f;
        gpsAt = SystemClock.elapsedRealtime();
    }
    @Override public void onStatusChanged(String p, int s, Bundle b) { }
    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { }
}
