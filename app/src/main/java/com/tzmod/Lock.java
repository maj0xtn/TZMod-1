package com.tzmod;

import android.content.Context;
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
    static final String VER = "v8-tuned";

    // ---- tuning ----
    static final float LEFT_DP = 28f;          // distance from the left edge
    // time size and the two gaps (IN = time -> its date, OUT = date -> next time)
    // are user settings now (Cfg.size / gapIn / gapOut), set in the TZ Mod app.
    static final float CITY_RATIO = 0.42f;     // city name size relative to the time
    static final float DATE_RATIO = 0.36f;     // date size relative to the time
    static final float DATE_MIN_DP = 12f;      // smallest date size
    // Spacing (fractions of the time size). Every line has a FIXED height, so
    // the gaps are identical in both modes and do not depend on font metrics.
    static final float TIME_LINE = 1.05f;      // height of a time line
    static final float DATE_LINE = 1.25f;      // height of a date line (x date size)
    static final float DYN_GAP_DP = 4f;        // Dynamic: extra gap under the system date
    static final float SMALL_GAP_DP = 9f;      // Small: gap above the system date
    static float userSize() { Cfg f = Hook.cfg; return f == null ? Cfg.SIZE_DEF : f.size; }
    static float inGap() { Cfg f = Hook.cfg; return (f == null ? Cfg.GIN_DEF : f.gapIn) / 100f; }
    static float outGap() { Cfg f = Hook.cfg; return (f == null ? Cfg.GOUT_DEF : f.gapOut) / 100f; }
    static final float ASC = 0.93f;            // font ascent (em)
    static final float CAP_GAP = 0.22f;        // ascent minus cap height (em)
    static final float FALLBACK_TOP_DP = 100f; // used when the system date view is unknown

    static final Map<View, Overlay> side = new WeakHashMap<>();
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

    // ---------- text ----------

    static String city(String id) {
        return id.substring(id.lastIndexOf('/') + 1).replace('_', ' ');
    }

    static boolean isTehran(TimeZone z) {
        String id = z.getID();
        return "Asia/Tehran".equals(id) || "Iran".equals(id);
    }

    /** Persian (Shamsi) date. Null if ICU fails. */
    static String shamsi(TimeZone z, Date now, boolean year) {
        try {
            android.icu.text.SimpleDateFormat f = new android.icu.text.SimpleDateFormat(
                    year ? "d MMMM y" : "d MMMM",
                    new android.icu.util.ULocale("fa_IR@calendar=persian"));
            f.setTimeZone(android.icu.util.TimeZone.getTimeZone(z.getID()));
            return f.format(now);
        } catch (Throwable t) {
            XposedBridge.log(t);
            return null;
        }
    }

    /** "Tue, Dec 8" and, for Tehran, the Shamsi date after a dot. */
    static String dateLine(TimeZone z, Date now, boolean year) {
        SimpleDateFormat df = new SimpleDateFormat("EEE, MMM d", Locale.getDefault());
        df.setTimeZone(z);
        StringBuilder b = new StringBuilder(df.format(now));
        if (isTehran(z)) {
            String p = shamsi(z, now, year);
            if (p != null) b.append("  \u00B7  \u2067").append(p).append('\u2069');
        }
        return b.toString();
    }

    static CharSequence timeLine(TimeZone z, boolean h24, String label, Date now) {
        SimpleDateFormat tf = new SimpleDateFormat(h24 ? "HH:mm" : "hh:mm", Locale.getDefault());
        tf.setTimeZone(z);
        SpannableStringBuilder b = new SpannableStringBuilder(tf.format(now));
        b.append("  ");
        int s = b.length();
        b.append(label);
        b.setSpan(new RelativeSizeSpan(CITY_RATIO), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return b;
    }

    /** {time1, date1, time2, date2}. Null when the feature is off. */
    static CharSequence[] build(Context ctx) {
        Cfg f = Hook.cfg;
        if (f == null || !f.secOn || !f.lkOn || f.secTz.isEmpty()) return null;
        TimeZone mz = Hook.mainTz != null ? Hook.mainTz : TimeZone.getDefault();
        TimeZone sz = TimeZone.getTimeZone(f.secTz);
        boolean h24 = DateFormat.is24HourFormat(ctx);
        Date now = new Date();
        return new CharSequence[]{
                timeLine(mz, h24, city(mz.getID()), now),
                dateLine(mz, now, true),
                timeLine(sz, f.sec24, f.secLabel.isEmpty() ? city(f.secTz) : f.secLabel, now),
                dateLine(sz, now, true)};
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

    // ---------- overlay view ----------

    static TextView text(Context c) {
        TextView t = new TextView(c);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        t.setGravity(Gravity.LEFT);
        t.setIncludeFontPadding(false);
        t.setMaxLines(1);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    static void col(TextView t, int c) {
        if (t.getCurrentTextColor() != c) t.setTextColor(c);
    }

    static void set(TextView t, CharSequence s) {
        if (!t.getText().toString().equals(s.toString())) t.setText(s);
    }

    /** Fixed line height + top margin (only touches the view when something changed). */
    static void fix(View v, int height, int top) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        if (lp.topMargin != top || lp.height != height) {
            lp.topMargin = top;
            lp.height = height;
            v.setLayoutParams(lp);
        }
    }

    static class Overlay {
        final LinearLayout box;
        final TextView t1, d1, t2, d2;
        float size = -1f;

        Overlay(Context c) {
            box = new LinearLayout(c);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            box.setAlpha(0f);
            t1 = text(c);
            d1 = text(c);
            t2 = text(c);
            d2 = text(c);
            box.addView(t1, new LinearLayout.LayoutParams(-2, -2));
            box.addView(d1, new LinearLayout.LayoutParams(-2, -2));
            box.addView(t2, new LinearLayout.LayoutParams(-2, -2));
            box.addView(d2, new LinearLayout.LayoutParams(-2, -2));
        }

        void size(float dp, float density) {
            size = dp;
            float tp = dp * density;                                  // time size, px
            float dpx = Math.max(DATE_MIN_DP * density, tp * DATE_RATIO); // date size, px
            t1.setTextSize(TypedValue.COMPLEX_UNIT_PX, tp);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_PX, tp);
            d1.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpx);
            d2.setTextSize(TypedValue.COMPLEX_UNIT_PX, dpx);
            int th = Math.round(tp * TIME_LINE);
            int dh = Math.round(dpx * DATE_LINE);
            // space between a time line's baseline-bottom and its date's cap-top
            int mDate = Math.round(inGap() * tp - (th - ASC * tp) - CAP_GAP * dpx);
            int mTime = Math.round(outGap() * tp - (dh - ASC * dpx) - CAP_GAP * tp);
            fix(t1, th, 0);
            fix(d1, dh, mDate);
            fix(t2, th, mTime);
            fix(d2, dh, mDate);
        }

        void texts(CharSequence[] s) {
            set(t1, s[0]);
            set(d1, s[1]);
            set(t2, s[2]);
            set(d2, s[3]);
        }

        void color(int c) {
            col(t1, c);
            col(d1, c);
            col(t2, c);
            col(d2, c);
        }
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
                    Overlay o = side.get(v);
                    if (o != null) o.box.setAlpha(0f);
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

    /** Creates/updates the overlay (text + color). */
    static void refresh(TextView main) {
        try {
            ViewGroup root = root(main);
            if (root == null) return;
            Overlay o = side.get(main);
            CharSequence[] s = build(main.getContext());
            if (s == null) {
                if (o != null) o.box.setVisibility(View.GONE);
                if (hidden.remove(main)) main.setAlpha(1f);
                return;
            }
            float d = main.getResources().getDisplayMetrics().density;
            if (o == null) {
                o = new Overlay(main.getContext());
                o.size(userSize(), d);
                side.put(main, o);
            }
            if (o.box.getParent() != root) {
                if (o.box.getParent() instanceof ViewGroup) ((ViewGroup) o.box.getParent()).removeView(o.box);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.TOP);
                lp.leftMargin = (int) (LEFT_DP * d);
                root.addView(o.box, lp);
                XposedBridge.log("TZMod: side clock added to " + root.getClass().getName());
            }
            o.box.setVisibility(View.VISIBLE);
            o.color(color(main));
            o.texts(s);
        } catch (Throwable t) { XposedBridge.log(t); }
    }

    /** Runs before every draw: hides the system clock, picks size and position. */
    static void sync(TextView main) {
        ViewGroup root = root(main);
        if (root == null) return;
        Overlay o = side.get(main);
        if (o == null || o.box.getParent() != root) {
            if (idle.add(main)) { refresh(main); o = side.get(main); }
            if (o == null || o.box.getParent() != root) return;
        }
        if (o.box.getVisibility() == View.GONE) return;

        if (main.getAlpha() != 0f) { main.setAlpha(0f); hidden.add(main); }
        o.color(color(main));

        float d = main.getResources().getDisplayMetrics().density;
        int[] a = new int[2];
        int[] b = new int[2];
        int[] sp = new int[2];
        root.getLocationInWindow(b);

        float top = FALLBACK_TOP_DP * d;
        float sz = userSize();
        String mode = "fallback";
        View sl = sliceRef == null ? null : sliceRef.get();
        if (sl != null && sl.isAttachedToWindow() && sl.getHeight() > 0) {
            main.getLocationInWindow(a);
            sl.getLocationInWindow(sp);
            float sTop = sp[1] - b[1];
            float sBot = sTop + sl.getHeight();
            if (main.getHeight() > 0 && (a[1] - b[1]) < sTop) {
                // Small mode: clock is above the date -> block goes above the date
                top = Math.max(sTop - o.box.getHeight() - SMALL_GAP_DP * d, topInset(root) + 8 * d);
                mode = "above-date";
            } else {
                // Dynamic mode: date is at the top -> block goes below it
                top = sBot + DYN_GAP_DP * d;
                mode = "below-date";
            }
        }
        o.size(sz, d);
        if (seen.size() < 8 && seen.add("pos mode=" + mode)) XposedBridge.log("TZMod: pos mode=" + mode);

        float al = 1f;
        ViewParent p = main.getParent();
        View v = p instanceof View ? (View) p : null;
        while (v != null && v != root) {
            al *= v.getAlpha();
            p = v.getParent();
            v = p instanceof View ? (View) p : null;
        }
        boolean show = main.isShown() && main.getWidth() > 0 && o.box.getHeight() > 0;
        float alpha = show ? al : 0f;
        if (o.box.getAlpha() != alpha) o.box.setAlpha(alpha);
        o.box.setTranslationY(top - o.box.getTop());
    }
}
