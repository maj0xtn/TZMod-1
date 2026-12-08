package com.tzmod;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;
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
    static final String VER = "v7-dates";
    static final float TIME_DP = 38f;    // time size
    static final float LEFT_DP = 28f;    // distance from left edge
    static final float TOP_DP = 100f;    // fallback top when the date view is unknown
    static final float LINE_MULT = 0.88f; // line spacing (smaller = closer)

    static final Map<View, TextView> side = new WeakHashMap<>();
    static final Map<View, Pre> tracked = new WeakHashMap<>();
    static final Set<View> idle = Collections.newSetFromMap(new WeakHashMap<View, Boolean>());
    static final Set<View> hidden = Collections.newSetFromMap(new WeakHashMap<View, Boolean>());
    static final Set<String> seen = new HashSet<>();
    static WeakReference<View> sliceRef;
    static boolean colorLogged = false;

    static void hook(ClassLoader cl) {
        XposedBridge.log("TZMod: lock build " + VER);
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
            if (sl == null) {
                XposedBridge.log("TZMod: lock date class not found");
            } else {
                XC_MethodHook h = new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam m) {
                        try { sliceRef = new WeakReference<>((View) m.thisObject); } catch (Throwable ignored) {}
                    }
                };
                for (String n : new String[]{"showSlice", "onAttachedToWindow"})
                    XposedBridge.log("TZMod: hooked lock date " + n + " x" + XposedBridge.hookAllMethods(sl, n, h).size());
            }
        } catch (Throwable t) { XposedBridge.log(t); }
    }

    static String city(String id) {
        return id.substring(id.lastIndexOf('/') + 1).replace('_', ' ');
    }

    static boolean isTehran(TimeZone z) {
        String id = z.getID();
        return "Asia/Tehran".equals(id) || "Iran".equals(id);
    }

    /** Persian (Shamsi) date, e.g. ۱۶ آذر ۱۴۰۵. Null if ICU fails. */
    static String shamsi(TimeZone z, Date now) {
        try {
            android.icu.text.SimpleDateFormat f = new android.icu.text.SimpleDateFormat(
                    "d MMMM y", new android.icu.util.ULocale("fa_IR@calendar=persian"));
            f.setTimeZone(android.icu.util.TimeZone.getTimeZone(z.getID()));
            return f.format(now);
        } catch (Throwable t) {
            XposedBridge.log(t);
            return null;
        }
    }

    /** One block: "09:27  New York" then the date line below it. */
    static void addBlock(SpannableStringBuilder b, TimeZone z, boolean h24, String label) {
        Date now = new Date();
        SimpleDateFormat tf = new SimpleDateFormat(h24 ? "HH:mm" : "hh:mm", Locale.getDefault());
        tf.setTimeZone(z);
        b.append(tf.format(now)).append("  ");
        int s = b.length();
        b.append(label);
        b.setSpan(new RelativeSizeSpan(0.4f), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.append('\n');
        s = b.length();
        SimpleDateFormat df = new SimpleDateFormat("EEE, MMM d", Locale.getDefault());
        df.setTimeZone(z);
        b.append(df.format(now));
        if (isTehran(z)) {
            String p = shamsi(z, now);
            if (p != null) b.append("  \u00B7  \u2067").append(p).append('\u2069');
        }
        b.setSpan(new RelativeSizeSpan(0.34f), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Two blocks: main time zone, then the second one. Null when the feature is off. */
    static CharSequence buildText(TextView main) {
        Cfg f = Hook.cfg;
        if (f == null || !f.secOn || f.secTz.isEmpty()) return null;
        TimeZone mz = Hook.mainTz != null ? Hook.mainTz : TimeZone.getDefault();
        TimeZone sz = TimeZone.getTimeZone(f.secTz);
        boolean h24 = DateFormat.is24HourFormat(main.getContext());
        SpannableStringBuilder b = new SpannableStringBuilder();
        addBlock(b, mz, h24, city(mz.getID()));
        b.append('\n');
        addBlock(b, sz, f.sec24, f.secLabel.isEmpty() ? city(f.secTz) : f.secLabel);
        return b;
    }

    /** The theme color the system clock uses (it keeps it in private fields). */
    static int color(TextView main) {
        try {
            boolean doz = XposedHelpers.getBooleanField(main, "isDozing");
            int c = XposedHelpers.getIntField(main, doz ? "dozingColor" : "lockScreenColor");
            if (!colorLogged) { colorLogged = true; XposedBridge.log("TZMod: clock color via fields ok"); }
            return c;
        } catch (Throwable t) {
            if (!colorLogged) { colorLogged = true; XposedBridge.log("TZMod: clock color fields missing, using white"); }
            return Color.WHITE;
        }
    }

    static float topInset(ViewGroup root) {
        float d = root.getResources().getDisplayMetrics().density;
        float v = 0;
        try {
            WindowInsets wi = root.getRootWindowInsets();
            if (wi != null) v = wi.getInsets(WindowInsets.Type.statusBars()).top;
        } catch (Throwable ignored) {}
        return Math.max(v, 28 * d);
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
                public void onViewAttachedToWindow(View v) {
                    v.getViewTreeObserver().addOnPreDrawListener(pre);
                    idle.remove(v);
                }
                public void onViewDetachedFromWindow(View v) {
                    v.getViewTreeObserver().removeOnPreDrawListener(pre);
                    TextView tv = side.get(v);
                    if (tv != null) tv.setAlpha(0f);
                }
            });
            if (main.isAttachedToWindow()) main.getViewTreeObserver().addOnPreDrawListener(pre);
        }
        refresh(main);
    }

    /** Topmost ViewGroup above v (the window's root view). */
    static ViewGroup root(View v) {
        ViewGroup r = null;
        ViewParent p = v.getParent();
        while (p != null) {
            if (p instanceof ViewGroup) r = (ViewGroup) p;
            p = p.getParent();
        }
        return r;
    }

    /** Creates/updates the overlay clock (text + style). */
    static void refresh(TextView main) {
        try {
            ViewGroup root = root(main);
            if (root == null) return;
            TextView tv = side.get(main);
            CharSequence s = buildText(main);
            if (s == null) {
                if (tv != null) tv.setVisibility(View.GONE);
                if (hidden.remove(main)) main.setAlpha(1f);
                return;
            }
            float d = main.getResources().getDisplayMetrics().density;
            if (tv == null) {
                tv = new TextView(main.getContext());
                tv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                tv.setTextDirection(View.TEXT_DIRECTION_LTR);
                tv.setGravity(Gravity.LEFT);
                tv.setIncludeFontPadding(false);
                tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, TIME_DP);
                tv.setLineSpacing(0f, LINE_MULT);
                tv.setAlpha(0f);
                side.put(main, tv);
            }
            if (tv.getParent() != root) {
                if (tv.getParent() instanceof ViewGroup) ((ViewGroup) tv.getParent()).removeView(tv);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.TOP);
                lp.leftMargin = (int) (LEFT_DP * d);
                root.addView(tv, lp);
                XposedBridge.log("TZMod: side clock added to " + root.getClass().getName());
            }
            tv.setVisibility(View.VISIBLE);
            tv.setTextColor(color(main));
            if (!tv.getText().toString().equals(s.toString())) tv.setText(s);
        } catch (Throwable t) { XposedBridge.log(t); }
    }

    /** Runs before every draw: hides the system clock and places the overlay. */
    static void sync(TextView main) {
        ViewGroup root = root(main);
        if (root == null) return;
        TextView tv = side.get(main);
        if (tv == null || tv.getParent() != root) {
            if (idle.add(main)) { refresh(main); tv = side.get(main); }
            if (tv == null || tv.getParent() != root) return;
        }
        if (tv.getVisibility() == View.GONE) return;

        if (main.getAlpha() != 0f) { main.setAlpha(0f); hidden.add(main); }

        int c = color(main);
        if (tv.getCurrentTextColor() != c) tv.setTextColor(c);

        float d = main.getResources().getDisplayMetrics().density;
        int[] a = new int[2];
        int[] b = new int[2];
        int[] sp = new int[2];
        root.getLocationInWindow(b);

        float top = TOP_DP * d;
        String mode = "fallback";
        View sl = sliceRef == null ? null : sliceRef.get();
        if (sl != null && sl.isAttachedToWindow() && sl.getHeight() > 0 && tv.getHeight() > 0) {
            main.getLocationInWindow(a);
            sl.getLocationInWindow(sp);
            float sTop = sp[1] - b[1];
            float sBot = sTop + sl.getHeight();
            if (main.getHeight() > 0 && (a[1] - b[1]) < sTop) {
                top = Math.max(sTop - tv.getHeight() - 6 * d, topInset(root) + 4 * d);
                mode = "above-date";
            } else {
                top = sBot + 6 * d;
                mode = "below-date";
            }
        }
        if (seen.size() < 8 && seen.add("pos mode=" + mode)) XposedBridge.log("TZMod: pos mode=" + mode);

        float al = 1f;
        ViewParent p = main.getParent();
        View v = p instanceof View ? (View) p : null;
        while (v != null && v != root) {
            al *= v.getAlpha();
            p = v.getParent();
            v = p instanceof View ? (View) p : null;
        }
        boolean show = main.isShown() && main.getWidth() > 0 && tv.getHeight() > 0;
        float alpha = show ? al : 0f;
        if (tv.getAlpha() != alpha) tv.setAlpha(alpha);
        tv.setTranslationY(top - tv.getTop());
    }
}
