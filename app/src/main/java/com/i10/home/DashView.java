package com.i10.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/** The whole dashboard: one ready-made picture with live text drawn over it. Sizes are on a 1066.67 x 600 grid. */
class DashView extends View {
    static final int NONE = -1, MAPS = 0, PHONE = 1, RADIO = 2, YTMUSIC = 3, SETTINGS = 4, ALL = 5, THEME = 6,
            PREV = 7, PLAY = 8, NEXT = 9, SONG = 10, RESET = 11, SOURCE = 12;

    interface Taps { void tap(int what); void hold(int what); }

    static final class Data {
        String clock = "", date = "", trip = "", speed = "--", source = "", title = "", artist = "", pos = "", len = "", rpm = "--", temp = "--", kmpl = "--";
        float progress;
        boolean playing, night = true;
    }

    private static final float W = 1066.67f, H = 600;
    private static final String[] RAIL = {"Maps", "Phone", "Radio", "YT Music", "Settings", "All apps", ""};
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Typeface normal = Typeface.create("sans-serif", Typeface.NORMAL), medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final RectF r = new RectF();
    private final Path tri = new Path();
    private final Taps taps;
    private Data d = new Data();
    private Bitmap bg;
    private boolean bgNight;
    private float scale = 1, dx, dy;
    private int down = NONE;
    private boolean held;

    DashView(Context c, Taps taps) {
        super(c);
        this.taps = taps;
        tri.moveTo(258, 514); tri.lineTo(258, 546); tri.lineTo(285, 530); tri.close();
    }

    void show(Data data) { d = data; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        scale = Math.min(getWidth() / W, getHeight() / H);
        dx = (getWidth() - W * scale) / 2;
        dy = (getHeight() - H * scale) / 2;
        if (bg == null || bgNight != d.night) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            bg = BitmapFactory.decodeResource(getResources(), d.night ? R.drawable.bg_night : R.drawable.bg_day, o);
            bgNight = d.night;
        }
        int ink = d.night ? 0xFFFFF8F0 : 0xFF0B2636, sub = d.night ? 0xFFD3E0E8 : 0xFF2F4B5A;
        int accent = d.night ? 0xFFFFB08A : 0xFFB93820, on = d.night ? 0xFF0B1E33 : 0xFFFFFFFF;
        c.drawColor(d.night ? 0xFF0B1E33 : 0xFF8CC6E7);
        c.save();
        c.translate(dx, dy);
        c.scale(scale, scale);
        r.set(0, 0, W, H);
        c.drawBitmap(bg, null, r, p);

        text(c, d.clock, 32, 96, 84, 400, ink, normal, Paint.Align.LEFT);
        text(c, d.date, 34, 133, 23, 400, ink, normal, Paint.Align.LEFT);
        text(c, d.trip, 48, 190, 20, 214, ink, medium, Paint.Align.LEFT);
        text(c, "km/h", 935, 186, 28, 80, ink, medium, Paint.Align.RIGHT);
        text(c, d.speed, 856, 186, 196, 400, ink, medium, Paint.Align.RIGHT);
        text(c, d.source, 785, 244, 20, 270, ink, medium, Paint.Align.CENTER);

        text(c, d.title, 136, 405, 27, 356, ink, medium, Paint.Align.LEFT);
        text(c, d.artist, 136, 435, 19, 356, sub, normal, Paint.Align.LEFT);
        text(c, d.pos, 42, 480, 16, 50, sub, normal, Paint.Align.LEFT);
        text(c, d.len, 493, 480, 16, 50, sub, normal, Paint.Align.RIGHT);
        p.setColor(accent);
        if (d.progress > 0) { r.set(98, 471, 98 + 339 * Math.min(1, d.progress), 477); c.drawRoundRect(r, 3, 3, p); }
        p.setColor(on);
        if (d.playing) { c.drawRect(256, 515, 264, 545, p); c.drawRect(272, 515, 280, 545, p); } else c.drawPath(tri, p);

        text(c, d.rpm, 583, 530, 27, 76, ink, medium, Paint.Align.LEFT);
        text(c, "rpm", 583, 557, 17, 76, sub, normal, Paint.Align.LEFT);
        text(c, d.temp, 709, 530, 27, 76, ink, medium, Paint.Align.LEFT);
        text(c, "coolant", 709, 557, 17, 76, sub, normal, Paint.Align.LEFT);
        text(c, d.kmpl, 829, 530, 27, 60, ink, medium, Paint.Align.LEFT);
        float end = 829 + p.measureText(d.kmpl);
        text(c, "kmpl", end + 5, 530, 17, 50, ink, medium, Paint.Align.LEFT);
        text(c, "mileage", 829, 557, 17, 90, sub, normal, Paint.Align.LEFT);

        for (int i = 0; i < 7; i++)
            text(c, i == THEME ? (d.night ? "Day" : "Night") : RAIL[i], 1005, 30 + 77.1f * i + 63, 16, 86, ink, medium, Paint.Align.CENTER);
        if (down != NONE) { p.setColor(d.night ? 0x33FFFFFF : 0x22000000); area(down); c.drawRoundRect(r, 20, 20, p); }
        c.restore();
    }

    /** Draws one line, shrinking then trimming it so it always fits. */
    private void text(Canvas c, String s, float x, float y, float size, float max, int color, Typeface f, Paint.Align a) {
        p.setTypeface(f); p.setColor(color); p.setTextAlign(a); p.setTextSize(size);
        float w = p.measureText(s);
        if (w > max) { p.setTextSize(size * Math.max(0.75f, max / w)); }
        if (p.measureText(s) > max) {
            int n = s.length();
            while (n > 1 && p.measureText(s.substring(0, n) + "…") > max) n--;
            s = s.substring(0, n) + "…";
        }
        c.drawText(s, x, y, p);
    }

    private void area(int what) {
        if (what <= THEME) { float t = 30 + 77.1f * what; r.set(963, t, 1047, t + 77); }
        else if (what == PREV) r.set(118, 494, 200, 568);
        else if (what == PLAY) r.set(208, 494, 328, 568);
        else if (what == NEXT) r.set(336, 494, 420, 568);
        else if (what == SONG) r.set(34, 362, 501, 456);
        else if (what == RESET) r.set(28, 156, 318, 210);
        else r.set(635, 210, 935, 264);
    }

    int hit(float px, float py) {
        float x = (px - dx) / scale, y = (py - dy) / scale;
        for (int i = 0; i <= SOURCE; i++) { area(i); if (r.contains(x, y)) return i; }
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
