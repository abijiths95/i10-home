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
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL), normal = Typeface.create("sans-serif", Typeface.NORMAL), medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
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
        tri.moveTo(565, 520); tri.lineTo(565, 548); tri.lineTo(588, 534); tri.close();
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
        int ink = d.night ? 0xFFF1F2F3 : 0xFF14171A, sub = d.night ? 0xFFA4ABB2 : 0xFF4B5359;
        int accent = d.night ? 0xFFE0523F : 0xFFB3261E, on = d.night ? 0xFF111316 : 0xFFFFFFFF;
        c.drawColor(d.night ? 0xFF0E1013 : 0xFFDFE2E5);
        c.save();
        c.translate(dx, dy);
        c.scale(scale, scale);
        r.set(0, 0, W, H);
        c.drawBitmap(bg, null, r, p);

        text(c, d.clock, 32, 88, 72, 300, ink, light, Paint.Align.LEFT);
        text(c, d.date, 34, 122, 20, 300, ink, normal, Paint.Align.LEFT);
        text(c, d.trip, 62, 159, 17, 200, sub, normal, Paint.Align.LEFT);

        text(c, d.speed, 928, 184, 184, 340, ink, light, Paint.Align.RIGHT);
        text(c, "km/h", 926, 226, 22, 80, sub, normal, Paint.Align.RIGHT);
        text(c, d.source, 814, 277, 17, 208, ink, normal, Paint.Align.CENTER);

        reading(c, "RPM", d.rpm, "", 383, ink, sub);
        reading(c, "Coolant", d.temp, "", 461, ink, sub);
        reading(c, "Mileage", d.kmpl, "kmpl", 539, ink, sub);

        text(c, d.title, 34, 527, 24, 400, ink, normal, Paint.Align.LEFT);
        text(c, d.artist, 34, 555, 17, 270, sub, normal, Paint.Align.LEFT);
        if (!d.len.isEmpty()) text(c, d.pos + " / " + d.len, 436, 555, 16, 120, sub, normal, Paint.Align.RIGHT);
        if (d.progress > 0) { p.setColor(accent); c.drawRect(34, 486.5f, 34 + 634 * Math.min(1, d.progress), 489.5f, p); }
        p.setColor(on);
        if (d.playing) { c.drawRect(564, 521, 570, 547, p); c.drawRect(578, 521, 584, 547, p); } else c.drawPath(tri, p);

        for (int i = 0; i < 7; i++)
            text(c, i == THEME ? (d.night ? "Day" : "Night") : RAIL[i], 1007, 30 + 77.1f * i + 60, 15, 92, sub, normal, Paint.Align.CENTER);
        if (down != NONE) { p.setColor(d.night ? 0x24FFFFFF : 0x18000000); area(down); c.drawRoundRect(r, 10, 10, p); }
        c.restore();
    }

    /** One row of the engine list: name on the left, value on the right. */
    private void reading(Canvas c, String name, String value, String unit, float y, int ink, int sub) {
        text(c, name, 740, y, 18, 84, sub, normal, Paint.Align.LEFT);
        float right = 928;
        if (!unit.isEmpty()) {
            text(c, unit, right, y, 17, 50, sub, normal, Paint.Align.RIGHT);
            right -= p.measureText(unit) + 6;
        }
        text(c, value, right, y, 28, right - 820, ink, normal, Paint.Align.RIGHT);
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
        if (what <= THEME) { float t = 30 + 77.1f * what; r.set(956, t, 1058, t + 77); }
        else if (what == PREV) r.set(460, 494, 534, 574);
        else if (what == PLAY) r.set(534, 494, 614, 574);
        else if (what == NEXT) r.set(614, 494, 690, 574);
        else if (what == SONG) r.set(24, 494, 448, 574);
        else if (what == RESET) r.set(24, 132, 270, 176);
        else r.set(694, 240, 934, 302);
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
