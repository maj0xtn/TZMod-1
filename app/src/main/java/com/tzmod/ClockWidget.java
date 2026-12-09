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
import java.util.TimeZone;

/** Home screen widget: main clock + up to three extra clocks, ticking by itself (TextClock). */
public class ClockWidget extends AppWidgetProvider {
    static final int[] CELL = {R.id.w_cell0, R.id.w_cell1, R.id.w_cell2, R.id.w_cell3};
    static final int[] CITY = {R.id.w_city0, R.id.w_city1, R.id.w_city2, R.id.w_city3};
    static final int[] TIME = {R.id.w_time0, R.id.w_time1, R.id.w_time2, R.id.w_time3};
    static final int[] DATE = {R.id.w_date0, R.id.w_date1, R.id.w_date2, R.id.w_date3};

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        RemoteViews rv = build(ctx);
        for (int id : ids) mgr.updateAppWidget(id, rv);
    }

    /** Called by the app after the settings changed. */
    static void refreshAll(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, ClockWidget.class));
            if (ids == null || ids.length == 0) return;
            RemoteViews rv = build(ctx);
            for (int id : ids) mgr.updateAppWidget(id, rv);
        } catch (Throwable ignored) {}
    }

    static String city(String id) {
        return id.substring(id.lastIndexOf('/') + 1).replace('_', ' ');
    }

    static RemoteViews build(Context ctx) {
        Cfg f = Cfg.read(ctx.getContentResolver());
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_clock);

        // {time zone id ("" = system), label}
        ArrayList<String[]> z = new ArrayList<>();
        boolean over = f.on && !f.tz.isEmpty();
        String mainId = over ? f.tz : "";
        z.add(new String[]{mainId, city(over ? f.tz : TimeZone.getDefault().getID())});
        if (f.secOn) {
            for (int i = 0; i < f.cnt && i < Cfg.MAX_EXTRA; i++) {
                if (f.xtz[i].isEmpty()) continue;
                z.add(new String[]{f.xtz[i], f.xlbl[i].isEmpty() ? city(f.xtz[i]) : f.xlbl[i]});
            }
        }
        int n = Math.min(4, z.size());
        boolean h24 = DateFormat.is24HourFormat(ctx);
        String tfmt = h24 ? "HH:mm" : "h:mm";
        float sp = n == 1 ? 46f : n == 2 ? 34f : 28f;

        for (int i = 0; i < 4; i++) {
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

        Intent open = new Intent(ctx, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        rv.setOnClickPendingIntent(R.id.w_root, pi);
        return rv;
    }
}
