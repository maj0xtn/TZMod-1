package com.tzmod;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import java.util.ArrayList;
import java.util.Date;
import java.util.TimeZone;

/**
 * Home screen widget: main clock + up to five extra clocks, ticking by itself (TextClock).
 * Theme 0 is the glass grid below; themes 1..3 (table, classic list, chips) live in WidgetThemes.
 */
public class ClockWidget extends AppWidgetProvider {
    static final int[] CELL = {R.id.w_cell0, R.id.w_cell1, R.id.w_cell2, R.id.w_cell3, R.id.w_cell4, R.id.w_cell5};
    static final int[] CITY = {R.id.w_city0, R.id.w_city1, R.id.w_city2, R.id.w_city3, R.id.w_city4, R.id.w_city5};
    static final int[] TIME = {R.id.w_time0, R.id.w_time1, R.id.w_time2, R.id.w_time3, R.id.w_time4, R.id.w_time5};
    static final int[] DATE = {R.id.w_date0, R.id.w_date1, R.id.w_date2, R.id.w_date3, R.id.w_date4, R.id.w_date5};

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        RemoteViews rv = build(ctx);
        for (int id : ids) mgr.updateAppWidget(id, rv);
        WidgetThemes.schedule(ctx);
    }

    /** Midnight / time / zone changes: redraw (the Persian date is plain text, not a TextClock). */
    @Override
    public void onReceive(Context ctx, Intent i) {
        String a = i == null ? null : i.getAction();
        if (WidgetThemes.ACT_TICK.equals(a) || Intent.ACTION_DATE_CHANGED.equals(a)
                || Intent.ACTION_TIME_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) {
            refreshAll(ctx);
            return;
        }
        super.onReceive(ctx, i);
    }

    @Override
    public void onEnabled(Context ctx) { WidgetThemes.schedule(ctx); }

    @Override
    public void onDisabled(Context ctx) { WidgetThemes.cancel(ctx); }

    /** Called by the app after the settings changed. */
    static void refreshAll(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, ClockWidget.class));
            if (ids == null || ids.length == 0) return;
            RemoteViews rv = build(ctx);
            for (int id : ids) mgr.updateAppWidget(id, rv);
            WidgetThemes.schedule(ctx);
        } catch (Throwable ignored) {}
    }

    static String city(String id) {
        return id.substring(id.lastIndexOf('/') + 1).replace('_', ' ');
    }

    static RemoteViews build(Context ctx) {
        Cfg f = Cfg.read(ctx.getContentResolver());
        if (f.wtheme != 0) return WidgetThemes.build(ctx, f);
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_clock);
        Date now = new Date();

        // {time zone id ("" = system), label}
        ArrayList<String[]> z = new ArrayList<>();
        boolean over = f.on && !f.tz.isEmpty();
        String mainId = over ? f.tz : "";
        TimeZone mz = TimeZone.getTimeZone(over ? f.tz : TimeZone.getDefault().getID());
        z.add(new String[]{mainId, Labels.make(mz, "", f.lbl, now)});
        if (f.secOn) {
            for (int i = 0; i < f.cnt && i < Cfg.MAX_EXTRA; i++) {
                if (f.xtz[i].isEmpty()) continue;
                z.add(new String[]{f.xtz[i], Labels.make(TimeZone.getTimeZone(f.xtz[i]), f.xlbl[i], f.lbl, now)});
            }
        }
        int n = Math.min(CELL.length, z.size());
        boolean h24 = DateFormat.is24HourFormat(ctx);
        String tfmt = h24 ? "HH:mm" : "h:mm";
        float sp = n == 1 ? 46f : n == 2 ? 34f : n <= 4 ? 28f : 22f;

        for (int i = 0; i < CELL.length; i++) {
            if (i >= n) {
                rv.setViewVisibility(CELL[i], View.GONE);
                continue;
            }
            String[] e = z.get(i);
            rv.setViewVisibility(CELL[i], View.VISIBLE);
            rv.setTextViewText(CITY[i], e[1]);
            rv.setTextViewTextSize(TIME[i], TypedValue.COMPLEX_UNIT_SP, sp);
            rv.setCharSequence(TIME[i], "setFormat24Hour", tfmt);
            rv.setCharSequence(TIME[i], "setFormat12Hour", tfmt);
            rv.setCharSequence(DATE[i], "setFormat24Hour", "EEE, MMM d");
            rv.setCharSequence(DATE[i], "setFormat12Hour", "EEE, MMM d");
            if (!e[0].isEmpty()) {
                rv.setString(TIME[i], "setTimeZone", e[0]);
                rv.setString(DATE[i], "setTimeZone", e[0]);
            }
        }
        rv.setViewVisibility(R.id.w_row2, n > 2 ? View.VISIBLE : View.GONE);
        rv.setViewVisibility(R.id.w_row3, n > 4 ? View.VISIBLE : View.GONE);

        Intent open = new Intent(ctx, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        rv.setOnClickPendingIntent(R.id.w_root, pi);
        return rv;
    }
}
