package com.tzmod;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    /** Hooked by the module itself to return true when LSPosed loaded it. */
    public static boolean isActive() { return false; }

    Cfg c;
    TextView status, preview;
    Switch swOn, swSec, sw24, swSb, swLk;
    SeekBar skSize, skIn, skOut;
    TextView lbSize, lbIn, lbOut;
    Button btnTz, btnSecTz;
    EditText etLabel;
    LinearLayout root;
    final Handler h = new Handler();

    final Runnable tick = new Runnable() {
        public void run() {
            SimpleDateFormat f = new SimpleDateFormat("EEE HH:mm:ss", Locale.getDefault());
            StringBuilder s = new StringBuilder("System (" + TimeZone.getDefault().getID() + "): " + f.format(new Date()));
            if (!c.tz.isEmpty()) {
                f.setTimeZone(TimeZone.getTimeZone(c.tz));
                s.append("\nCustom (" + c.tz + "): " + f.format(new Date()));
            }
            preview.setText(s);
            h.postDelayed(this, 1000);
        }
    };

    int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setPadding(0, dp(12), 0, dp(4));
        root.addView(t);
        return t;
    }

    Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        root.addView(b);
        return b;
    }

    Switch sw(String s) {
        Switch w = new Switch(this);
        w.setText(s);
        w.setPadding(0, dp(8), 0, dp(8));
        root.addView(w);
        return w;
    }

    SeekBar seek(final TextView label, final String name, final int min, int max, int val, final String unit) {
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(val - min);
        label.setText(name + ": " + val + unit);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int p, boolean user) {
                label.setText(name + ": " + (p + min) + unit);
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        root.addView(s);
        return s;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        c = Cfg.read(getContentResolver());
        ScrollView sv = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(40));
        sv.addView(root);
        setContentView(sv);

        text("TZ Mod", 26, true);
        status = text("", 14, false);
        preview = text("", 16, false);

        text("Main time zone (status bar, lock screen, shade, launcher)", 15, true);
        swOn = sw("Override time zone");
        btnTz = button("", v -> pick(true));

        text("Second clock in status bar", 15, true);
        swSec = sw("Show second clock");
        btnSecTz = button("", v -> pick(false));
        etLabel = new EditText(this);
        etLabel.setHint("Label, e.g. LON");
        etLabel.setSingleLine();
        etLabel.setText(c.secLabel);
        root.addView(etLabel);
        sw24 = sw("24-hour format");
        swSb = sw("Show in status bar and notification panel");
        swLk = sw("Show on lock screen");

        text("Lock screen look", 15, true);
        lbSize = text("", 14, false);
        skSize = seek(lbSize, "Clock size", Cfg.SIZE_MIN, Cfg.SIZE_MAX, c.size, " dp");
        lbIn = text("", 14, false);
        skIn = seek(lbIn, "Gap: time to its date", 0, Cfg.GAP_MAX, c.gapIn, " %");
        lbOut = text("", 14, false);
        skOut = seek(lbOut, "Gap: date to next clock", 0, Cfg.GAP_MAX, c.gapOut, " %");
        button("Reset look to default", v -> {
            skSize.setProgress(Cfg.SIZE_DEF - Cfg.SIZE_MIN);
            skIn.setProgress(Cfg.GIN_DEF);
            skOut.setProgress(Cfg.GOUT_DEF);
        });

        text("Apply", 15, true);
        button("Save & restart SystemUI", v -> save(true));
        button("Save only", v -> save(false));
        button("Restart launcher", v -> restartLauncher());

        text("System (root)", 15, true);
        button("Set as REAL system time zone", v -> setSystem());
        button("Turn automatic time zone back on", v -> run("settings put global auto_time_zone 1", "Done"));

        refresh();
        tick.run();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacks(tick);
        super.onDestroy();
    }

    void refresh() {
        swOn.setChecked(c.on);
        swSec.setChecked(c.secOn);
        sw24.setChecked(c.sec24);
        swSb.setChecked(c.sbOn);
        swLk.setChecked(c.lkOn);
        btnTz.setText(c.tz.isEmpty() ? "Choose time zone" : c.tz);
        btnSecTz.setText(c.secTz.isEmpty() ? "Choose time zone" : c.secTz);
        status.setText(isActive() ? "Module active in LSPosed"
                : "Module NOT active: enable it in LSPosed and tick System UI");
    }

    void sync() {
        c.on = swOn.isChecked();
        c.secOn = swSec.isChecked();
        c.sec24 = sw24.isChecked();
        c.sbOn = swSb.isChecked();
        c.lkOn = swLk.isChecked();
        c.size = skSize.getProgress() + Cfg.SIZE_MIN;
        c.gapIn = skIn.getProgress();
        c.gapOut = skOut.getProgress();
        c.secLabel = etLabel.getText().toString().trim();
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    String q(String s) { return "'" + s.replace("'", "'\\''") + "'"; }

    void put(StringBuilder b, String k, String v) {
        b.append("settings put global ").append(k).append(' ').append(q(v)).append(';');
    }

    void run(final String cmd, final String ok) {
        new Thread(() -> {
            boolean good = false;
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
                good = p.waitFor() == 0;
            } catch (Exception ignored) {}
            final boolean g = good;
            runOnUiThread(() -> toast(g ? ok : "Root command failed (grant su to TZ Mod)"));
        }).start();
    }

    void save(boolean restart) {
        sync();
        if (c.on && c.tz.isEmpty()) { toast("Choose a main time zone first"); return; }
        StringBuilder b = new StringBuilder();
        put(b, Cfg.K_ON, c.on ? "1" : "0");
        put(b, Cfg.K_TZ, c.tz.isEmpty() ? "-" : c.tz);
        put(b, Cfg.K_SON, c.secOn ? "1" : "0");
        put(b, Cfg.K_STZ, c.secTz.isEmpty() ? "-" : c.secTz);
        put(b, Cfg.K_SLBL, c.secLabel.isEmpty() ? "-" : c.secLabel);
        put(b, Cfg.K_S24, c.sec24 ? "1" : "0");
        put(b, Cfg.K_SB, c.sbOn ? "1" : "0");
        put(b, Cfg.K_LK, c.lkOn ? "1" : "0");
        put(b, Cfg.K_SIZE, String.valueOf(c.size));
        put(b, Cfg.K_GIN, String.valueOf(c.gapIn));
        put(b, Cfg.K_GOUT, String.valueOf(c.gapOut));
        if (restart) b.append("kill $(pidof com.android.systemui)");
        run(b.toString(), restart ? "Saved, SystemUI restarting" : "Saved");
    }

    void restartLauncher() {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo ri = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        if (ri == null) { toast("Launcher not found"); return; }
        run("am force-stop " + ri.activityInfo.packageName, "Launcher restarted");
    }

    void setSystem() {
        sync();
        if (c.tz.isEmpty()) { toast("Choose a main time zone first"); return; }
        run("settings put global auto_time_zone 0; service call alarm 3 s16 " + q(c.tz)
                + "; setprop persist.sys.timezone " + q(c.tz), "System time zone set");
    }

    void pick(final boolean main) {
        sync();
        final List<String> all = new ArrayList<>(Arrays.asList(TimeZone.getAvailableIDs()));
        Collections.sort(all);
        final List<String> shown = new ArrayList<>(all);
        final ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, shown);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), 0, dp(16), 0);
        final EditText search = new EditText(this);
        search.setHint("Search: Tehran, London, GMT+3:30");
        search.setSingleLine();
        ListView lv = new ListView(this);
        lv.setAdapter(ad);
        box.addView(search);
        box.addView(lv, new LinearLayout.LayoutParams(-1, dp(380)));
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("Time zone").setView(box).create();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int n) {}
            public void onTextChanged(CharSequence s, int a, int b, int n) {}
            public void afterTextChanged(Editable e) {
                String raw = e.toString().trim();
                String s = raw.toLowerCase().replace(' ', '_');
                shown.clear();
                if (raw.toUpperCase().matches("GMT[+-]\\d{1,2}(:\\d{2})?")) shown.add(raw.toUpperCase());
                for (String id : all) if (id.toLowerCase().contains(s)) shown.add(id);
                ad.notifyDataSetChanged();
            }
        });
        lv.setOnItemClickListener((p, v, pos, id) -> {
            String z = shown.get(pos);
            if (main) c.tz = z; else c.secTz = z;
            d.dismiss();
            refresh();
        });
        d.show();
    }
}
