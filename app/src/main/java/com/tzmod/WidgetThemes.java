package com.tzmod;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

/**
 * Extra looks for the home widget (Cfg.WTHEMES 1..3: table, classic list, chips).
 * Time and Gregorian date are TextClock views (they tick by themselves, in the zone of each
 * clock); the Persian date is plain text, refreshed at midnight and when the time or zone changes.
 * Only calls that RemoteViews is documented to accept are used, so the launcher never shows
 * "Problem loading widget".
 */
public class WidgetThemes {
    static final String ACT_TICK = "com.tzmod.WIDGET_TICK";

    /** One clock row. */
    static class K {
        TimeZone z;
        String custom = "";
        boolean h24;
    }

    static List<K> clocks(Context ctx, Cfg f) {
        List<K> out = new ArrayList<>();
        K m = new K();
        m.z = TimeZone.getTimeZone(f.on && !f.tz.isEmpty() ? f.tz : TimeZone.getDefault().getID());
        m.h24 = DateFormat.is24HourFormat(ctx);
        out.add(m);
        if (f.secOn) {
            for (int i = 0; i < f.cnt && i < Cfg.MAX_EXTRA; i++) {
                if (f.xtz[i].isEmpty()) continue;
                K k = new K();
                k.z = TimeZone.getTimeZone(f.xtz[i]);
                k.custom = f.xlbl[i];
                k.h24 = f.sec24;
                out.add(k);
            }
        }
        return out;
    }

    static boolean tehran(TimeZone z) {
        String id = z.getID();
        return "Asia/Tehran".equals(id) || "Iran".equals(id);
    }

    static RemoteViews build(Context ctx, Cfg f) {
        Date now = new Date();
        String pkg = ctx.getPackageName();
        List<K> ks = clocks(ctx, f);
        RemoteViews root = new RemoteViews(pkg, R.layout.tz_widget);

        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        root.setOnClickPendingIntent(R.id.w_root,
                PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

        boolean chips = f.wtheme == 3;
        int layout = f.wtheme == 2 ? R.layout.tz_w_classic : chips ? R.layout.tz_w_chip : R.layout.tz_w_table;

        if (chips) {
            // two clocks per row
            for (int i = 0; i < ks.size(); i += 2) {
                RemoteViews pair = new RemoteViews(pkg, R.layout.tz_w_pair);
                RemoteViews a = new RemoteViews(pkg, layout);
                fill(a, ks.get(i), f, now, false);
                pair.addView(R.id.w_p1, a);
                if (i + 1 < ks.size()) {
                    RemoteViews b = new RemoteViews(pkg, layout);
                    fill(b, ks.get(i + 1), f, now, false);
                    pair.addView(R.id.w_p2, b);
                }
                root.addView(R.id.w_box, pair);
            }
        } else {
            for (int i = 0; i < ks.size(); i++) {
                if (f.wtheme == 1 && i > 0) root.addView(R.id.w_box, new RemoteViews(pkg, R.layout.tz_w_div));
                RemoteViews r = new RemoteViews(pkg, layout);
                fill(r, ks.get(i), f, now, true);
                root.addView(R.id.w_box, r);
            }
        }
        return root;
    }

    static void fill(RemoteViews r, K k, Cfg c, Date now, boolean dates) {
        String id = k.z.getID();
        int col = c.colm == 2 ? (c.color | 0xFF000000) : 0xFFFFFFFF;
        int soft = (col & 0x00FFFFFF) | 0xCC000000;

        String fmt = k.h24 ? (c.secs ? "HH:mm:ss" : "HH:mm") : (c.secs ? "h:mm:ss a" : "h:mm a");
        r.setString(R.id.w_time, "setTimeZone", id);
        r.setCharSequence(R.id.w_time, "setFormat24Hour", fmt);
        r.setCharSequence(R.id.w_time, "setFormat12Hour", fmt);
        r.setTextColor(R.id.w_time, col);

        r.setTextViewText(R.id.w_label, Labels.make(k.z, k.custom, c.lbl, now));
        r.setTextColor(R.id.w_label, col);

        if (!dates) return;

        boolean sh = c.cal == 1 || c.cal == 2 || (c.cal == 3 && tehran(k.z));
        boolean gr = c.cal != 1;
        String p = sh ? Labels.shamsi(k.z, now, !gr) : null;
        if (p == null) gr = true;

        r.setViewVisibility(R.id.w_date, gr ? View.VISIBLE : View.GONE);
        if (gr) {
            r.setString(R.id.w_date, "setTimeZone", id);
            r.setCharSequence(R.id.w_date, "setFormat24Hour", "EEE, MMM d");
            r.setCharSequence(R.id.w_date, "setFormat12Hour", "EEE, MMM d");
            r.setTextColor(R.id.w_date, soft);
        }
        boolean bundled = c.pfont == 1;
        int on = bundled ? R.id.w_pdf : R.id.w_pd;
        int off = bundled ? R.id.w_pd : R.id.w_pdf;
        r.setViewVisibility(off, View.GONE);
        r.setViewVisibility(on, p != null ? View.VISIBLE : View.GONE);
        if (p != null) {
            String t = (gr ? "  ·  " : "") + "⁧" + (c.pdig ? Labels.pd(p) : p) + "⁩";
            r.setTextViewText(on, t);
            r.setTextColor(on, soft);
            r.setTextViewTextSize(on, TypedValue.COMPLEX_UNIT_SP, 11f * c.psc / 100f);
        }
    }

    // ---------- midnight refresh (for the Persian date and the zone abbreviations) ----------

    static PendingIntent tickIntent(Context ctx) {
        Intent i = new Intent(ctx, ClockWidget.class).setAction(ACT_TICK);
        return PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void cancel(Context ctx) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(tickIntent(ctx));
        } catch (Throwable ignored) {}
    }

    /** Wakes the widget just after the next midnight of any of its zones. */
    static void schedule(Context ctx) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Cfg f = Cfg.read(ctx.getContentResolver());
            if (f.wtheme == 0) { cancel(ctx); return; }
            long nowMs = System.currentTimeMillis();
            long best = nowMs + 12L * 3600_000L;
            for (K k : clocks(ctx, f)) {
                Calendar cal = Calendar.getInstance(k.z);
                cal.setTimeInMillis(nowMs);
                cal.add(Calendar.DAY_OF_MONTH, 1);
                cal.set(Calendar.HOUR_OF_DAY, 0);
                cal.set(Calendar.MINUTE, 0);
                cal.set(Calendar.SECOND, 3);
                cal.set(Calendar.MILLISECOND, 0);
                if (cal.getTimeInMillis() < best) best = cal.getTimeInMillis();
            }
            am.set(AlarmManager.RTC, best, tickIntent(ctx));
        } catch (Throwable ignored) {}
    }
}
