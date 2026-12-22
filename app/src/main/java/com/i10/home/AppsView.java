package com.i10.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** Full-screen app menu: large icons, five across and two down, swiped sideways like the stereo's own. */
class AppsView extends View {
    static final int ICON = 127; // pixels on the 1280 x 720 screen
    private static final float LEFT = 43.3f, CELL = 196, TOP = 112, ROW = 216;
    private static final int COLS = 5, PAGE = 10;

    static final class Item {
        final String name; final Object target; volatile Bitmap icon;
        Item(String name, Object target) { this.name = name; this.target = target; }
    }
    interface Taps { void picked(Item i); void held(Item i); void closed(); }

    private final Look look;
    private final Paint p;
    private final RectF r = new RectF();
    private final Taps taps;
    private List<Item> items = new ArrayList<>();
    private Bitmap bg;
    private boolean bgNight;
    private String heading = "";
    private boolean night = true, moved, held;
    private int page, down = -1;
    private float scale = 1, dx, dy, startX, startY, drag;

    AppsView(Context c, Taps t) { super(c); taps = t; look = new Look(c); p = look.p; }

    void show(List<Item> list, String title, boolean dark) {
        items = list; heading = title; night = dark; page = 0; drag = 0; down = -1;
        invalidate();
    }

    private int pages() { return Math.max(1, (items.size() + PAGE - 1) / PAGE); }

    @Override protected void onDraw(Canvas c) {
        scale = Math.min(getWidth() / Look.W, getHeight() / Look.H);
        dx = (getWidth() - Look.W * scale) / 2;
        dy = (getHeight() - Look.H * scale) / 2;
        if (bg == null || bgNight != night) {
            bg = Look.picture(getResources(), night ? R.drawable.apps_night : R.drawable.apps_day);
            bgNight = night;
        }
        int ink = Look.ink(night);
        c.drawColor(night ? 0xFF0B0B0E : 0xFFDDE1E6);
        c.save();
        c.translate(dx, dy);
        c.scale(scale, scale);
        r.set(0, 0, Look.W, Look.H);
        p.setColor(0xFFFFFFFF);
        c.drawBitmap(bg, null, r, p);
        for (int g = Math.max(0, page - 1); g <= Math.min(pages() - 1, page + 1); g++) {
            float shift = (g - page) * Look.W + drag;
            if (Math.abs(shift) >= Look.W) continue;
            for (int n = 0; n < PAGE && g * PAGE + n < items.size(); n++) {
                int at = g * PAGE + n;
                float q = LEFT + (n % COLS + 0.5f) * CELL + shift, y = TOP + (n / COLS) * ROW;
                r.set(q - 88, y, q + 88, y + 196);
                p.setColor(at == down ? (night ? 0x3CFFFFFF : 0x30000000) : (night ? 0x14FFFFFF : 0xA6FFFFFF));
                c.drawRoundRect(r, 20, 20, p);
                Bitmap b = items.get(at).icon;
                r.set(q - 53, y + 24, q + 53, y + 130);
                if (b != null) { p.setColor(0xFFFFFFFF); c.drawBitmap(b, null, r, p); }
                else { p.setColor(night ? 0x18FFFFFF : 0x14000000); c.drawRoundRect(r, 25, 25, p); }
                look.text(c, items.get(at).name, q, y + 168, 18.5f, 160, ink, look.regular, Paint.Align.CENTER);
            }
        }
        look.text(c, heading, 48, 64, 32, 900, ink, look.bold, Paint.Align.LEFT);
        if (pages() > 1) {
            float x = Look.W / 2 - ((pages() - 1) * 22 + 30) / 2f;
            for (int g = 0; g < pages(); g++) {
                float w = g == page ? 30 : 14;
                p.setColor(g == page ? Look.red(night) : (night ? 0x59FFFFFF : 0x5915171B));
                r.set(x, 560, x + w, 566);
                c.drawRoundRect(r, 3, 3, p);
                x += w + 8;
            }
        }
        c.restore();
    }

    private int hit(float px, float py) {
        float x = (px - dx) / scale - LEFT, y = (py - dy) / scale - TOP;
        if (x < 0 || y < 0 || x >= COLS * CELL || y >= 2 * ROW) return -1;
        int at = page * PAGE + (int) (y / ROW) * COLS + (int) (x / CELL);
        return at < items.size() ? at : -1;
    }

    private final Runnable holding = new Runnable() {
        @Override public void run() { int w = down; held = true; down = -1; invalidate(); if (w >= 0) taps.held(items.get(w)); }
    };

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        float move = (e.getX() - startX) / scale;
        if (a == MotionEvent.ACTION_DOWN) {
            startX = e.getX(); startY = e.getY(); moved = false; held = false;
            down = hit(startX, startY);
            if (down >= 0) postDelayed(holding, 700);
        } else if (a == MotionEvent.ACTION_MOVE) {
            if (!held && (moved || Math.abs(move) > 24)) {
                if (!moved) { moved = true; down = -1; removeCallbacks(holding); }
                boolean edge = move > 0 ? page == 0 : page == pages() - 1;
                drag = edge ? move / 4 : move;
            }
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(holding);
            int w = down;
            down = -1; drag = 0;
            if (a == MotionEvent.ACTION_UP && moved) {
                if (move < -120 && page < pages() - 1) page++;
                else if (move > 120 && page > 0) page--;
            } else if (a == MotionEvent.ACTION_UP && !held) {
                float x = (startX - dx) / scale, y = (startY - dy) / scale;
                if (x > 960 && y < 96) taps.closed();
                else if (w >= 0) taps.picked(items.get(w));
            }
        }
        invalidate();
        return true;
    }
}
