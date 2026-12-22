package com.i10.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * The dashboard. A ready-made picture holds everything that never changes; the needle, clock, readings,
 * music and equaliser are drawn over it. Sizes are on a 1066.67 x 600 grid.
 */
class DashView extends View {
    static final int NONE = -1, AUTO = 0, PHONE = 1, RADIO = 2, SETTINGS = 3, ALL = 4, THEME = 5,
            PREV = 6, PLAY = 7, NEXT = 8, SONG = 9, RESET = 10, SOURCE = 11, FROM_BT = 12, FROM_AUTO = 13;
    // places in the icon strip
    static final int I_RPM = 0, I_TEMP = 1, I_FUEL = 2, I_RESET = 3, I_ROAD = 4, I_TIME = 5, I_OBD = 6, I_GPS = 7, I_WAIT = 8;

    interface Taps { void tap(int what); void hold(int what); }

    static final class Data {
        String clock = "", date = "", title = "", artist = "", badge = "Searching";
        int badgeIcon = I_WAIT, speed = -1; // -1: nothing is reporting a speed
        String[] value = {"--", "--", "--", "--"}, unit = {"", "", "", ""}, name = {"", "", "", ""};
        int[] icon = {I_ROAD, I_TIME, I_RPM, I_RESET};
        boolean playing, fromAuto, night = true;
    }

    private static final float CX = 212, CY = 218, RIM = 176, MUSIC = 859;
    private static final int BARS = 17, FRAME = 50; // 20 pictures a second is enough, and light on a basic chip
    private final Look look;
    private final Paint p;
    private final RectF r = new RectF();
    private final Rect cut = new Rect();
    private final Path tri = new Path();
    private final Shader arcRed, barRed;
    private final Taps taps;
    private Data d = new Data();
    private Bitmap bg, icons;
    private boolean bgNight, active, queued, held;
    private float scale = 1, dx, dy, needle, level;
    private long last;
    private double beat;
    private int down = NONE;

    DashView(Context c, Taps taps) {
        super(c);
        this.taps = taps;
        look = new Look(c);
        p = look.p;
        tri.moveTo(MUSIC - 8, 302); tri.lineTo(MUSIC - 8, 330); tri.lineTo(MUSIC + 15, 316); tri.close();
        SweepGradient s = new SweepGradient(CX, CY, new int[]{0xFF8D0F12, 0xFFFF4A3A, 0xFFFF4A3A}, new float[]{0, 0.45f, 1});
        Matrix m = new Matrix();
        m.setRotate(133, CX, CY); // just before zero on the dial
        s.setLocalMatrix(m);
        arcRed = s;
        barRed = new LinearGradient(0, 0, 0, 1, 0xFFFF5A48, 0xFF7D0F12, Shader.TileMode.CLAMP);
    }

    void show(Data data) { d = data; invalidate(); }

    /** Movement only runs while the dashboard is on screen. */
    void setActive(boolean on) { active = on; last = 0; queued = false; removeCallbacks(frame); if (on) invalidate(); }

    private final Runnable frame = new Runnable() {
        @Override public void run() { queued = false; if (active) invalidate(); }
    };

    /** Moves the needle and bars on by the time that has passed. Returns true while anything is still moving. */
    boolean step(long now) {
        float dt = last == 0 ? 0 : Math.max(0, Math.min(0.2f, (now - last) / 1000f));
        last = now;
        float goal = Math.max(0, Math.min(180, d.speed));
        needle += (goal - needle) * (1 - (float) Math.exp(-dt * 4.5));
        if (Math.abs(goal - needle) < 0.15f) needle = goal;
        float want = d.playing ? 1 : 0;
        level += (want - level) * (1 - (float) Math.exp(-dt * 5));
        if (Math.abs(want - level) < 0.01f) level = want;
        if (level > 0) beat += dt;
        return needle != goal || level != want || d.playing;
    }

    @Override protected void onDraw(Canvas c) {
        boolean moving = step(SystemClock.elapsedRealtime());
        scale = Math.min(getWidth() / Look.W, getHeight() / Look.H);
        dx = (getWidth() - Look.W * scale) / 2;
        dy = (getHeight() - Look.H * scale) / 2;
        if (bg == null || bgNight != d.night) {
            bg = Look.picture(getResources(), d.night ? R.drawable.bg_night : R.drawable.bg_day);
            icons = Look.picture(getResources(), d.night ? R.drawable.icons_night : R.drawable.icons_day);
            bgNight = d.night;
        }
        int ink = Look.ink(d.night), sub = Look.sub(d.night), red = Look.red(d.night);
        c.drawColor(d.night ? 0xFF0B0B0E : 0xFFDDE1E6);
        c.save();
        c.translate(dx, dy);
        c.scale(scale, scale);
        r.set(0, 0, Look.W, Look.H);
        p.setColor(0xFFFFFFFF);
        c.drawBitmap(bg, null, r, p);

        // speedometer
        float turn = 270 * needle / 180;
        p.setStyle(Paint.Style.STROKE);
        if (needle > 0) {
            p.setShader(arcRed);
            p.setStrokeWidth(13);
            r.set(CX - RIM + 16, CY - RIM + 16, CX + RIM - 16, CY + RIM - 16);
            c.drawArc(r, 135, turn, false, p);
            p.setShader(null);
        }
        double a = Math.toRadians(135 + turn);
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        p.setColor(red);
        p.setStrokeWidth(5);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(CX + 74 * cos, CY + 74 * sin, CX + (RIM - 12) * cos, CY + (RIM - 12) * sin, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
        look.text(c, d.speed < 0 ? "--" : String.valueOf(Math.round(d.speed > 180 ? d.speed : needle)), CX, CY + 18, 76, 150, ink, look.bold, Paint.Align.CENTER);
        p.setTypeface(look.regular); p.setTextSize(16);
        float w = p.measureText(d.badge), left = CX - (w + 29) / 2;
        icon(c, d.badgeIcon, left, 316, 22);
        look.text(c, d.badge, left + 29, 332, 16, 120, ink, look.regular, Paint.Align.LEFT);

        // clock and readings
        look.text(c, d.clock, 533, 158, 108, 262, ink, look.bold, Paint.Align.CENTER);
        look.text(c, d.date, 533, 204, 20, 250, sub, look.regular, Paint.Align.CENTER);
        for (int n = 0; n < 4; n++) {
            float x = 404 + 136 * (n % 2), y = 278 + 66 * (n / 2);
            icon(c, d.icon[n], x, y - 17, 28);
            float used = look.text(c, d.value[n], x + 36, y + 1, 20, d.unit[n].isEmpty() ? 94 : 58, ink, look.medium, Paint.Align.LEFT);
            if (!d.unit[n].isEmpty()) look.text(c, d.unit[n], x + 41 + used, y + 1, 13, 36, ink, look.medium, Paint.Align.LEFT);
            look.text(c, d.name[n], x + 36, y + 21, 13, 96, sub, look.regular, Paint.Align.LEFT);
        }

        // music
        for (int k = 0; k < BARS; k++) {
            float x = 690 + k * 20.2f, h = bar(k);
            p.setShader(barRed);
            c.save();
            c.translate(x, 190 - h);
            c.scale(1, h);
            c.drawRect(0, 0, 14, 1, p);
            c.restore();
            p.setShader(null);
            p.setColor((red & 0xFFFFFF) | 0x29000000);
            c.drawRect(x, 194, x + 14, 194 + h * 0.13f, p);
        }
        look.text(c, d.title, MUSIC, 244, 27, 336, ink, look.medium, Paint.Align.CENTER);
        look.text(c, d.artist, MUSIC, 270, 17, 336, sub, look.regular, Paint.Align.CENTER);
        p.setColor(d.night ? 0xFFB0191A : 0xFFFFFFFF);
        if (d.playing) { c.drawRect(MUSIC - 10, 303, MUSIC - 4, 329, p); c.drawRect(MUSIC + 4, 303, MUSIC + 10, 329, p); } else c.drawPath(tri, p);
        p.setColor(red);
        if (d.fromAuto) r.set(851, 360, 977, 400); else r.set(741, 360, 851, 400);
        c.drawRoundRect(r, 10, 10, p);
        look.text(c, "Bluetooth", 796, 385.5f, 15, 100, d.fromAuto ? ink : 0xFFFFFFFF, d.fromAuto ? look.regular : look.medium, Paint.Align.CENTER);
        look.text(c, "Android Auto", 914, 385.5f, 15, 116, d.fromAuto ? 0xFFFFFFFF : ink, d.fromAuto ? look.medium : look.regular, Paint.Align.CENTER);

        if (down != NONE) { p.setColor(d.night ? 0x2EFFFFFF : 0x1F000000); area(down); c.drawRoundRect(r, 18, 18, p); }
        c.restore();
        if (moving && active && !queued) { queued = true; postDelayed(frame, FRAME); }
    }

    /** Bar height. The movement is decoration: stereos do not share the sound itself with apps. */
    private float bar(int k) {
        double t = beat * 0.16;
        double v = 0.5 + 0.30 * Math.sin(t * (2 + k % 3) * 2 * Math.PI + k * 1.7) + 0.20 * Math.sin(t * (5 + k % 4) * 2 * Math.PI + k * 2.9);
        return 8 + level * (16 + 124 * (float) Math.max(0, Math.min(1, v)));
    }

    private void icon(Canvas c, int which, float x, float y, float size) {
        cut.set(which * 64, 0, which * 64 + 64, 64);
        float edge = size * 4 / 56; // the strip leaves 4 empty pixels round each icon
        r.set(x - edge, y - edge, x + size + edge, y + size + edge);
        p.setColor(0xFFFFFFFF);
        c.drawBitmap(icons, cut, r, p);
    }

    private void area(int what) {
        if (what <= THEME) { float q = 115.6f + 167.2f * what; r.set(q - 66, 428, q + 66, 554); }
        else if (what == PREV) r.set(744, 280, 822, 354);
        else if (what == PLAY) r.set(823, 280, 895, 354);
        else if (what == NEXT) r.set(896, 280, 974, 354);
        else if (what == SONG) r.set(686, 36, 1032, 279);
        else if (what == RESET) r.set(534, 322, 672, 380);
        else if (what == SOURCE) r.set(142, 302, 282, 350);
        else if (what == FROM_BT) r.set(735, 355, 851, 406);
        else r.set(851, 355, 983, 406);
    }

    int hit(float px, float py) {
        float x = (px - dx) / scale, y = (py - dy) / scale;
        for (int i = 0; i <= FROM_AUTO; i++) { area(i); if (r.contains(x, y)) return i; }
        return NONE;
    }

    private final Runnable holding = new Runnable() {
        @Override public void run() { int w = down; held = true; down = NONE; invalidate(); if (w != NONE) taps.hold(w); }
    };

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            held = false;
            down = hit(e.getX(), e.getY());
            if (down != NONE) postDelayed(holding, 700);
        } else if (a == MotionEvent.ACTION_MOVE) {
            if (down != NONE && hit(e.getX(), e.getY()) != down) { down = NONE; removeCallbacks(holding); }
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(holding);
            int w = down;
            down = NONE;
            if (a == MotionEvent.ACTION_UP && !held && w != NONE) taps.tap(w);
        }
        invalidate();
        return true;
    }
}
