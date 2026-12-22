package com.i10.home;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

/** Fonts, colours and text drawing shared by the dashboard and the app menu. */
final class Look {
    static final float W = 1066.67f, H = 600;
    final Typeface regular, medium, bold;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    Look(Context c) {
        regular = Typeface.createFromAsset(c.getAssets(), "fonts/Poppins-Regular.ttf");
        medium = Typeface.createFromAsset(c.getAssets(), "fonts/Poppins-Medium.ttf");
        bold = Typeface.createFromAsset(c.getAssets(), "fonts/Poppins-Bold.ttf");
    }

    static int ink(boolean night) { return night ? 0xFFFFFFFF : 0xFF15171B; }
    static int sub(boolean night) { return night ? 0xFFB9BDC6 : 0xFF4A515B; }
    static int red(boolean night) { return night ? 0xFFFF3B30 : 0xFFE3261D; }

    static Bitmap picture(Resources r, int id) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        return BitmapFactory.decodeResource(r, id, o);
    }

    /** Draws one line, shrinking then trimming it so it always fits. Returns the width used. */
    float text(Canvas c, String s, float x, float y, float size, float max, int color, Typeface f, Paint.Align a) {
        p.setTypeface(f); p.setColor(color); p.setTextAlign(a); p.setTextSize(size);
        float w = p.measureText(s);
        if (w > max) { p.setTextSize(size * Math.max(0.72f, max / w)); w = p.measureText(s); }
        if (w > max) {
            int n = s.length();
            while (n > 1 && p.measureText(s.substring(0, n) + "…") > max) n--;
            s = s.substring(0, n).trim() + "…";
            w = p.measureText(s);
        }
        c.drawText(s, x, y, p);
        return w;
    }
}
