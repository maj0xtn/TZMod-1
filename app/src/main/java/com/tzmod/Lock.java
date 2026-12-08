package com.tzmod;

import android.content.Context;
import android.graphics.Color;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public class Lock {
    static void hook(ClassLoader cl) {
        side(cl);
        try {
            Class<?> clk = XposedHelpers.findClassIfExists("com.android.systemui.shared.clocks.AnimatableClockView", cl);
            if (clk == null) XposedBridge.log("TZMod: lock clock class not found");
            else XposedBridge.log("TZMod: hooked lock clock x" + XposedBridge.hookAllMethods(clk, "refreshTime", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam m) {
                    TimeZone z = Hook.mainTz;
                    if (z == null) return;
                    try { ((Calendar) XposedHelpers.getObjectField(m.thisObject, "time")).setTimeZone(z); } catch (Throwable ignored) {}
                }
            }).size());
        } catch (Throwable t) { XposedBridge.log(t); }
        try {
            Class<?> sl = XposedHelpers.findClassIfExists("com.android.keyguard.KeyguardSliceView", cl);
            if (sl == null) XposedBridge.log("TZMod: lock date class not found");
            else XposedBridge.log("TZMod: hooked lock date x" + XposedBridge.hookAllMethods(sl, "showSlice", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam m) {
                    try {
                        String s = Hook.secText();
                        if (s == null) return;
                        TextView tv = (TextView) XposedHelpers.getObjectField(m.thisObject, "mTitle");
                        CharSequence cur = tv.getText();
                        int i = cur.toString().indexOf(" | ");
                        if (i >= 0) cur = cur.subSequence(0, i);
                        tv.setText(TextUtils.concat(cur, s));
                    } catch (Throwable e) { XposedBridge.log(e); }
                }
            }).size());
        } catch (Throwable t) { XposedBridge.log(t); }
    }

    static String city(Cfg f) {
        if (!f.secLabel.isEmpty()) return f.secLabel;
        String id = f.secTz;
        return id.substring(id.lastIndexOf('/') + 1).replace('_', ' ');
    }

    static CharSequence sideText() {
        Cfg f = Hook.cfg;
        if (f == null || !f.secOn || f.secTz.isEmpty()) return null;
        SimpleDateFormat sdf = new SimpleDateFormat(f.sec24 ? "HH:mm" : "h:mm", Locale.getDefault());
        sdf.setTimeZone(TimeZone.getTimeZone(f.secTz));
        String t = sdf.format(new Date());
        SpannableString s = new SpannableString(t + "\n" + city(f));
        s.setSpan(new RelativeSizeSpan(0.5f), t.length() + 1, s.length(), 0);
        return s;
    }

    /** Adds a second clock + city name beside the big lock screen clock. */
    static void side(ClassLoader cl) {
        try {
            Class<?> sw = XposedHelpers.findClassIfExists("com.android.keyguard.KeyguardClockSwitch", cl);
            if (sw == null) { XposedBridge.log("TZMod: KeyguardClockSwitch not found"); return; }
            XposedBridge.log("TZMod: hooked clock switch x" + XposedBridge.hookAllMethods(sw, "onFinishInflate", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam m) {
                    try {
                        View root = (View) m.thisObject;
                        Context ctx = root.getContext();
                        int id = ctx.getResources().getIdentifier("lockscreen_clock_view_large", "id", "com.android.systemui");
                        View f = id == 0 ? null : root.findViewById(id);
                        if (!(f instanceof FrameLayout)) { XposedBridge.log("TZMod: large clock frame not found, id=" + id); return; }
                        final TextView tv = new TextView(ctx);
                        tv.setTextColor(Color.WHITE);
                        tv.setTextSize(28);
                        tv.setGravity(Gravity.CENTER_HORIZONTAL);
                        tv.setShadowLayer(6, 0, 0, 0x99000000);
                        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL);
                        lp.setMarginEnd((int) (24 * ctx.getResources().getDisplayMetrics().density));
                        ((FrameLayout) f).addView(tv, lp);
                        Runnable r = new Runnable() {
                            public void run() {
                                CharSequence s = sideText();
                                tv.setVisibility(s == null ? View.GONE : View.VISIBLE);
                                if (s != null) tv.setText(s);
                                tv.postDelayed(this, 5000);
                            }
                        };
                        tv.post(r);
                        XposedBridge.log("TZMod: side clock added");
                    } catch (Throwable t) { XposedBridge.log(t); }
                }
            }).size());
        } catch (Throwable t) { XposedBridge.log(t); }
    }
}
