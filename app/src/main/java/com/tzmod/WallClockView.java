package com.tzmod;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/** Analog wall clock drawn with a canvas. Three faces: 0 classic, 1 minimal, 2 modern. */
public class WallClockView extends View {
    static final int ACCENT = 0xFFFF6B5E;

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    int face = 0;
    int color = Color.WHITE;
    int h = 10, m = 8, s = -1;
    Typeface tf = Typeface.DEFAULT;

    public WallClockView(Context c) {
        super(c);
    }

    public void setFace(int f) {
        if (f != face) { face = f; invalidate(); }
    }

    public void setFont(Typeface t) {
        if (t != null && t != tf) { tf = t; invalidate(); }
    }

    public void setColor(int c) {
        if (c != color) { color = c; invalidate(); }
    }

    /** s = -1 means no second hand. */
    public void set(int hour, int min, int sec) {
        if (hour == h && min == m && sec == s) return;
        h = hour;
        m = min;
        s = sec;
        invalidate();
    }

    static int a(int c, int alpha) {
        return (c & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    void hand(Canvas cv, float cx, float cy, float angle, float len, float tail, float width, int c) {
        cv.save();
        cv.rotate(angle, cx, cy);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(width);
        p.setColor(c);
        cv.drawLine(cx, cy + tail, cx, cy - len, p);
        cv.restore();
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), hh = getHeight();
        float cx = w / 2f, cy = hh / 2f;
        float ring = Math.max(1.5f, Math.min(w, hh) * 0.015f);
        float r = Math.min(w, hh) / 2f - ring;
        if (r <= 4f) return;

        // glass face + ring
        p.setStyle(Paint.Style.FILL);
        p.setColor(a(color, 0x1E));
        cv.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(ring * 1.6f);
        p.setColor(a(color, 0xE6));
        cv.drawCircle(cx, cy, r, p);

        // ticks
        for (int i = 0; i < 60; i++) {
            boolean hour = i % 5 == 0;
            if (face == 2) {
                if (!hour) continue;
                double ang = Math.toRadians(i * 6.0);
                float dx = (float) Math.sin(ang), dy = (float) -Math.cos(ang);
                float rad = (i % 15 == 0) ? r * 0.055f : r * 0.032f;
                p.setStyle(Paint.Style.FILL);
                p.setColor(a(color, i % 15 == 0 ? 0xFF : 0xB0));
                cv.drawCircle(cx + dx * r * 0.84f, cy + dy * r * 0.84f, rad, p);
                continue;
            }
            if (face == 1 && !hour) continue;
            float len, wd;
            if (face == 0) {
                len = hour ? r * 0.10f : r * 0.045f;
                wd = hour ? r * 0.035f : r * 0.015f;
            } else {
                len = (i % 15 == 0) ? r * 0.17f : r * 0.09f;
                wd = r * 0.035f;
            }
            cv.save();
            cv.rotate(i * 6f, cx, cy);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(wd);
            p.setColor(a(color, hour ? 0xF0 : 0x80));
            float top = cy - r + ring * 2.2f;
            cv.drawLine(cx, top, cx, top + len, p);
            cv.restore();
        }

        // numerals (classic face only)
        if (face == 0) {
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(tf);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(r * 0.25f);
            p.setColor(a(color, 0xF2));
            float off = -(p.ascent() + p.descent()) / 2f;
            for (int n = 1; n <= 12; n++) {
                double ang = Math.toRadians(n * 30.0);
                float x = cx + (float) Math.sin(ang) * r * 0.68f;
                float y = cy - (float) Math.cos(ang) * r * 0.68f + off;
                cv.drawText(String.valueOf(n), x, y, p);
            }
        }

        // hands
        float hourA = ((h % 12) + m / 60f) * 30f;
        float minA = (m + (s >= 0 ? s / 60f : 0f)) * 6f;
        boolean bold = face == 2;
        hand(cv, cx, cy, hourA, r * 0.46f, r * 0.06f, r * (bold ? 0.09f : 0.065f), color);
        hand(cv, cx, cy, minA, r * 0.70f, r * 0.08f, r * (bold ? 0.06f : 0.045f), color);
        if (s >= 0) hand(cv, cx, cy, s * 6f, r * 0.80f, r * 0.14f, r * 0.02f, ACCENT);

        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        cv.drawCircle(cx, cy, r * 0.055f, p);
        if (s >= 0) {
            p.setColor(ACCENT);
            cv.drawCircle(cx, cy, r * 0.03f, p);
        }
    }
}
