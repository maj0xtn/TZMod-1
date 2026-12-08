package com.tzmod;

import android.content.Context;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewParent;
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
    static final String TAG = "tzmod_side";
    static boolean logged;

    static void hook(ClassLoader cl) {
        try {
            Class<?> clk = XposedHelpers.findClassIfExists("com.android.systemui.shared.clocks.AnimatableClockView", cl);
            if (clk == null) XposedBridge.log("TZMod: lock clock class not found");
            else XposedBridge.log("TZMod: hooked lock clock x" + XposedBridge.hookAllMethods(clk, "refreshTime", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam m) {
                    TimeZone z = Hook.mainTz;
                    if (z == null) return;
                    try { ((Calendar) XposedHelpers.getObjectField(m.thisObject, "time")).setTimeZone(z); } catch (Throwable ignored) {}
                }
                @Override protected void afterHookedMethod(MethodHookParam m) {
                    side((TextView) m.thisObject);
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

    static CharSequence sideText(TextView main) {
        Cfg f = Hook.cfg;
        if (f == null || !f.secOn || f.secTz.isEmpty()) return null;
        boolean stacked = main.getText().toString().contains("\n");
        TimeZone z = TimeZone.getTimeZone(f.secTz);
        SimpleDateFormat h = new SimpleDateFormat(f.sec24 ? "HH" : "hh", Locale.getDefault());
        SimpleDateFormat mm = new SimpleDateFormat("mm", Locale.getDefault());
        h.setTimeZone(z);
        mm.setTimeZone(z);
        Date now = new Date();
        String t = h.format(now) + (stacked ? "\n" : ":") + mm.format(now);
        SpannableString s = new SpannableString(t + "\n" + city(f));
        s.setSpan(new RelativeSizeSpan(0.25f), t.length() + 1, s.length(), 0);
        return s;
    }

    /** Puts a copy of the big lock clock (other time zone + city) beside it. */
    static void side(TextView main) {
        try {
            ViewParent vp = main.getParent();
            if (!(vp instanceof FrameLayout)) {
                if (!logged) { logged = true; XposedBridge.log("TZMod: clock parent is " + vp); }
                return;
            }
            FrameLayout frame = (FrameLayout) vp;
            Context ctx = main.getContext();
            float d = ctx.getResources().getDisplayMetrics().density;
            int lid = ctx.getResources().getIdentifier("lockscreen_clock_view_large", "id", "com.android.systemui");
            boolean large = (lid != 0 && frame.getId() == lid) || main.getTextSize() >= 64 * d;
            TextView tv = null;
            for (int i = 0; i < frame.getChildCount(); i++) {
                View c = frame.getChildAt(i);
                if (TAG.equals(c.getTag())) tv = (TextView) c;
            }
            CharSequence s = large ? sideText(main) : null;
            if (s == null) {
                if (tv != null) tv.setVisibility(View.GONE);
                return;
            }
            if (tv == null) {
                tv = new TextView(ctx);
                tv.setTag(TAG);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL);
                lp.setMarginEnd((int) (24 * d));
                frame.addView(tv, lp);
                XposedBridge.log("TZMod: side clock added to " + frame.getClass().getName());
            }
            tv.setVisibility(View.VISIBLE);
            tv.setTypeface(main.getTypeface());
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, main.getTextSize());
            tv.setTextColor(main.getCurrentTextColor());
            tv.setLineSpacing(main.getLineSpacingExtra(), main.getLineSpacingMultiplier());
            tv.setLetterSpacing(main.getLetterSpacing());
            tv.setIncludeFontPadding(main.getIncludeFontPadding());
            try { tv.setFontVariationSettings(main.getFontVariationSettings()); } catch (Throwable ignored) {}
            tv.setGravity(Gravity.CENTER_HORIZONTAL);
            tv.setText(s);
        } catch (Throwable t) { XposedBridge.log(t); }
    }
}
