package com.tzmod;

import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.WeakHashMap;

public class Lock {
    static final String TAG = "tzmod_side";
    static final Set<String> seen = new HashSet<>();
    static final Map<View, Pre> tracked = new WeakHashMap<>();
    static final Set<View> failed = Collections.newSetFromMap(new WeakHashMap<View, Boolean>());

    static void hook(ClassLoader cl) {
        try {
            Class<?> clk = XposedHelpers.findClassIfExists("com.android.systemui.shared.clocks.AnimatableClockView", cl);
            if (clk == null) {
                XposedBridge.log("TZMod: lock clock class not found");
            } else {
                XC_MethodHook h = new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam m) {
                        if (!m.method.getName().equals("refreshTime")) return;
                        TimeZone z = Hook.mainTz;
                        if (z == null) return;
                        try { ((Calendar) XposedHelpers.getObjectField(m.thisObject, "time")).setTimeZone(z); } catch (Throwable ignored) {}
                    }
                    @Override protected void afterHookedMethod(MethodHookParam m) {
                        try { track((TextView) m.thisObject); } catch (Throwable t) { XposedBridge.log(t); }
                    }
                };
                for (String n : new String[]{"refreshTime", "refreshFormat", "onAttachedToWindow"})
                    XposedBridge.log("TZMod: hooked lock clock " + n + " x" + XposedBridge.hookAllMethods(clk, n, h).size());
            }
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

    static class Pre implements ViewTreeObserver.OnPreDrawListener {
        final WeakReference<TextView> ref;
        Pre(TextView v) { ref = new WeakReference<>(v); }
        public boolean onPreDraw() {
            TextView m = ref.get();
            if (m != null) { try { sync(m); } catch (Throwable ignored) {} }
            return true;
        }
    }

    static void track(final TextView main) {
        if (!tracked.containsKey(main)) {
            final Pre pre = new Pre(main);
            tracked.put(main, pre);
            main.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                public void onViewAttachedToWindow(View v) { v.getViewTreeObserver().addOnPreDrawListener(pre); }
                public void onViewDetachedFromWindow(View v) { v.getViewTreeObserver().removeOnPreDrawListener(pre); }
            });
            if (main.isAttachedToWindow()) main.getViewTreeObserver().addOnPreDrawListener(pre);
        }
        refresh(main);
    }

    static TextView find(ViewGroup g, View main) {
        String tag = TAG + System.identityHashCode(main);
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (tag.equals(c.getTag())) return (TextView) c;
        }
        return null;
    }

    static void chain(TextView main, float d, boolean large) {
        StringBuilder b = new StringBuilder("TZMod: clock size=" + (int) (main.getTextSize() / d) + "dp large=" + large + " chain:");
        View v = main;
        for (int i = 0; i < 5 && v != null; i++) {
            String id;
            try { id = v.getId() == View.NO_ID ? "-" : v.getResources().getResourceEntryName(v.getId()); } catch (Throwable t) { id = "?"; }
            b.append(' ').append(v.getClass().getSimpleName()).append('#').append(id);
            ViewParent p = v.getParent();
            v = p instanceof View ? (View) p : null;
        }
        if (seen.add(b.toString())) XposedBridge.log(b.toString());
    }

    /** Creates/updates the second clock (text + style) next to the big lock clock. */
    static void refresh(TextView main) {
        try {
            ViewParent vp = main.getParent();
            if (!(vp instanceof ViewGroup)) return;
            ViewGroup g = (ViewGroup) vp;
            float d = main.getResources().getDisplayMetrics().density;
            boolean large = main.getTextSize() >= 80 * d;
            chain(main, d, large);
            TextView tv = find(g, main);
            CharSequence s = large ? sideText(main) : null;
            if (s == null) {
                if (tv != null) tv.setVisibility(View.GONE);
                return;
            }
            if (tv == null) {
                if (g instanceof LinearLayout) {
                    failed.add(main);
                    XposedBridge.log("TZMod: unsupported parent " + g.getClass().getName());
                    return;
                }
                tv = new TextView(main.getContext());
                tv.setTag(TAG + System.identityHashCode(main));
                tv.setId(View.generateViewId());
                if (g instanceof FrameLayout)
                    g.addView(tv, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.TOP));
                else
                    g.addView(tv, new ViewGroup.LayoutParams(-2, -2));
                XposedBridge.log("TZMod: side clock added to " + g.getClass().getName());
            }
            tv.setVisibility(View.VISIBLE);
            tv.setTypeface(main.getTypeface());
            try { tv.setFontVariationSettings(main.getFontVariationSettings()); } catch (Throwable ignored) {}
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, main.getTextSize());
            tv.setTextColor(main.getCurrentTextColor());
            tv.setLineSpacing(main.getLineSpacingExtra(), main.getLineSpacingMultiplier());
            tv.setLetterSpacing(main.getLetterSpacing());
            tv.setIncludeFontPadding(main.getIncludeFontPadding());
            tv.setGravity(Gravity.CENTER_HORIZONTAL);
            tv.setText(s);
        } catch (Throwable t) { XposedBridge.log(t); }
    }

    /** Runs before every draw: follows the main clock's position, alpha, scale and visibility. */
    static void sync(TextView main) {
        ViewParent vp = main.getParent();
        if (!(vp instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) vp;
        TextView tv = find(g, main);
        if (tv == null) {
            Cfg f = Hook.cfg;
            if (f != null && f.secOn && !failed.contains(main)) refresh(main);
            return;
        }
        if (tv.getVisibility() == View.GONE) return;
        float d = main.getResources().getDisplayMetrics().density;
        float gap = 12 * d;
        tv.setVisibility(main.getVisibility() == View.VISIBLE ? View.VISIBLE : View.INVISIBLE);
        float fit = 1f;
        int w = tv.getWidth();
        float avail = g.getWidth() - (main.getRight() + gap) - gap;
        if (w > 0 && avail > 0 && w > avail) fit = Math.max(0.4f, avail / w);
        tv.setPivotX(0);
        tv.setPivotY(tv.getHeight() / 2f);
        tv.setScaleX(main.getScaleX() * fit);
        tv.setScaleY(main.getScaleY() * fit);
        tv.setAlpha(main.getAlpha());
        tv.setTranslationX(main.getRight() + gap + main.getTranslationX() - tv.getLeft());
        tv.setTranslationY(main.getTop() + (main.getHeight() - tv.getHeight()) / 2f + main.getTranslationY() - tv.getTop());
    }
}
