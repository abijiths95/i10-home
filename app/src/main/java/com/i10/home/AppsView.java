package com.i10.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** Full-screen app menu: large icons, six across and two down, swiped sideways like the stereo's own. */
class AppsView extends View {
    static final int ICON = 116; // pixels on the 1280 x 720 screen
    private static final float W = 1280, H = 720, LEFT = 70, CELL = 190, TOP = 150, ROW = 235;
    private static final int COLS = 6, PAGE = 12;

    static final class Item {
        final String name; final Object target; volatile Bitmap icon;
        Item(String name, Object target) { this.name = name; this.target = target; }
    }
    interface Taps { void picked(Item i); void held(Item i); void closed(); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Typeface normal = Typeface.create("sans-serif", Typeface.NORMAL), light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final RectF r = new RectF();
    private final Taps taps;
    private List<Item> items = new ArrayList<>();
    private String heading = "";
    private boolean night = true, moved, held;
    private int page, down = -1;
    private float scale = 1, dx, dy, startX, startY, drag;

    AppsView(Context c, Taps t) { super(c); taps = t; }

    void show(List<Item> list, String title, boolean dark) {
        items = list; heading = title; night = dark; page = 0; drag = 0; down = -1;
        invalidate();
    }

    private int pages() { return Math.max(1, (items.size() + PAGE - 1) / PAGE); }

    @Override protected void onDraw(Canvas c) {
        scale = Math.min(getWidth() / W, getHeight() / H);
        dx = (getWidth() - W * scale) / 2;
        dy = (getHeight() - H * scale) / 2;
        int ink = night ? 0xFFF1F2F3 : 0xFF14171A, sub = night ? 0xFFA4ABB2 : 0xFF4B5359;
        c.drawColor(night ? 0xFF14171A : 0xFFE8EBED);
        c.save();
        c.translate(dx, dy);
        c.scale(scale, scale);
        for (int g = Math.max(0, page - 1); g <= Math.min(pages() - 1, page + 1); g++) {
            float shift = (g - page) * W + drag;
            if (Math.abs(shift) >= W) continue;
            for (int n = 0; n < PAGE && g * PAGE + n < items.size(); n++) {
                int at = g * PAGE + n;
                float x = LEFT + (n % COLS) * CELL + shift, y = TOP + (n / COLS) * ROW;
                if (at == down) { p.setColor(night ? 0x24FFFFFF : 0x18000000); r.set(x + 8, y - 16, x + CELL - 8, y + 182); c.drawRoundRect(r, 14, 14, p); }
                Bitmap b = items.get(at).icon;
                r.set(x + (CELL - ICON) / 2, y, x + (CELL + ICON) / 2, y + ICON);
                if (b != null) { p.setColor(0xFFFFFFFF); c.drawBitmap(b, null, r, p); }
                else { p.setColor(night ? 0xFF24292E : 0xFFD2D7DA); c.drawRoundRect(r, 26, 26, p); }
                label(c, items.get(at).name, x + CELL / 2, y + ICON + 38, ink);
            }
        }
        p.setTypeface(light); p.setTextSize(40); p.setColor(ink); p.setTextAlign(Paint.Align.LEFT);
        c.drawText(heading, 88, 84, p);
        p.setTypeface(normal); p.setTextSize(24); p.setTextAlign(Paint.Align.RIGHT);
        c.drawText("Close", 1192, 82, p);
        if (pages() > 1) for (int g = 0; g < pages(); g++) {
            p.setColor(g == page ? ink : (night ? 0xFF4A5158 : 0xFFB4BABF));
            float x = W / 2 + (g - (pages() - 1) / 2f) * 44;
            r.set(x - 16, 666, x + 16, 671);
            c.drawRoundRect(r, 2.5f, 2.5f, p);
        }
        c.restore();
    }

    private void label(Canvas c, String s, float x, float y, int color) {
        p.setTypeface(normal); p.setTextSize(22); p.setColor(color); p.setTextAlign(Paint.Align.CENTER);
        if (p.measureText(s) > CELL - 16) {
            int n = s.length();
            while (n > 1 && p.measureText(s.substring(0, n) + "…") > CELL - 16) n--;
            s = s.substring(0, n).trim() + "…";
        }
        c.drawText(s, x, y, p);
    }

    private int hit(float px, float py) {
        float x = (px - dx) / scale - LEFT, y = (py - dy) / scale - (TOP - 16);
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
                if (x > 1080 && y < 120) taps.closed();
                else if (w >= 0) taps.picked(items.get(w));
            }
        }
        invalidate();
        return true;
    }
}
