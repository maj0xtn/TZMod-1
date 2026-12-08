package com.tzmod;

import android.text.Layout;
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
    static final String VER = "v4-overlay";
    static final Set<String> seen = new HashSet<>();
    static final Map<View, TextView> side = new WeakHashMap<>();
    static final Map<View, Pre> tracked = new WeakHashMap<>();
    static final Set<View> idle = Collections.newSetFromMap(new WeakHashMap<View, Boolean>());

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

    static void chain(TextView main, ViewGroup root) {
        float d = main.getResources().getDisplayMetrics().density;
        StringBuilder b = new StringBuilder("TZMod: clock size=" + (int) (main.getTextSize() / d) + "dp chain:");
        View v = main;
        for (int i = 0; i < 6 && v != null; i++) {
            String id;
            try { id = v.getId() == View.NO_ID ? "-" : v.getResources().getResourceEntryName(v.getId()); } catch (Throwable t) { id = "?"; }
            b.append(' ').append(v.getClass().getSimpleName()).append('#').append(id);
            ViewParent p = v.getParent();
            v = p instanceof View ? (View) p : null;
        }
        b.append(" root=").append(root == null ? "null" : root.getClass().getSimpleName());
        if (seen.size() < 6 && seen.add(b.toString())) XposedBridge.log(b.toString());
    }

    /** Right edge of the drawn text, in the clock's own pixels. */
    static float textRight(TextView t) {
        Layout l = t.getLayout();
        if (l == null) return t.getWidth();
        float tw = 0;
        for (int i = 0; i < l.getLineCount(); i++) tw = Math.max(tw, l.getLineWidth(i));
        float inner = t.getWidth() - t.getCompoundPaddingLeft() - t.getCompoundPaddingRight();
        int g = Gravity.getAbsoluteGravity(t.getGravity(), t.getLayoutDirection()) & Gravity.HORIZONTAL_GRAVITY_MASK;
        float start;
        if (g == Gravity.RIGHT) start = inner - tw;
        else if (g == Gravity.CENTER_HORIZONTAL) start = (inner - tw) / 2f;
        else start = 0;
        return t.getCompoundPaddingLeft() + start + tw;
    }

    /** Creates/updates the second clock (text + style). Layout only changes here, never per frame. */
    static void refresh(TextView main) {
        try {
            ViewGroup root = root(main);
            if (root == null) return;
            chain(main, root);
            TextView tv = side.get(main);
            CharSequence s = sideText(main);
            if (s == null) {
                if (tv != null) tv.setVisibility(View.GONE);
                return;
            }
            if (tv == null) {
                tv = new TextView(main.getContext());
                tv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                tv.setTextDirection(View.TEXT_DIRECTION_LTR);
                tv.setGravity(Gravity.CENTER_HORIZONTAL);
                tv.setAlpha(0f);
                side.put(main, tv);
            }
            if (tv.getParent() != root) {
                if (tv.getParent() instanceof ViewGroup) ((ViewGroup) tv.getParent()).removeView(tv);
                root.addView(tv, new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.TOP));
                XposedBridge.log("TZMod: side clock added to " + root.getClass().getName());
            }
            tv.setVisibility(View.VISIBLE);
            tv.setTypeface(main.getTypeface());
            try { tv.setFontVariationSettings(main.getFontVariationSettings()); } catch (Throwable ignored) {}
            tv.setLineSpacing(main.getLineSpacingExtra(), main.getLineSpacingMultiplier());
            tv.setLetterSpacing(main.getLetterSpacing());
            tv.setIncludeFontPadding(main.getIncludeFontPadding());
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, main.getTextSize());
            tv.setTextColor(main.getCurrentTextColor());
            if (!tv.getText().toString().equals(s.toString())) tv.setText(s);
        } catch (Throwable t) { XposedBridge.log(t); }
    }

    /** Runs before every draw: places the second clock next to the main one (transform only, no relayout). */
    static void sync(TextView main) {
        ViewGroup root = root(main);
        if (root == null) return;
        TextView tv = side.get(main);
        if (tv == null || tv.getParent() != root) {
            if (idle.add(main)) { refresh(main); tv = side.get(main); }
            if (tv == null || tv.getParent() != root) return;
        }
        if (tv.getVisibility() == View.GONE) return;

        if (tv.getTextSize() != main.getTextSize()) tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, main.getTextSize());
        if (tv.getCurrentTextColor() != main.getCurrentTextColor()) tv.setTextColor(main.getCurrentTextColor());

        float d = main.getResources().getDisplayMetrics().density;
        float gap = 12 * d;
        int[] a = new int[2];
        int[] b = new int[2];
        main.getLocationInWindow(a);
        root.getLocationInWindow(b);

        float sx = 1f, sy = 1f, al = 1f;
        View v = main;
        while (v != null && v != root) {
            sx *= v.getScaleX();
            sy *= v.getScaleY();
            al *= v.getAlpha();
            ViewParent p = v.getParent();
            v = p instanceof View ? (View) p : null;
        }

        boolean show = main.isShown() && main.getWidth() > 0 && tv.getWidth() > 0 && tv.getHeight() > 0;
        float left = (a[0] - b[0]) + textRight(main) * sx + gap;
        float cy = (a[1] - b[1]) + main.getHeight() * sy / 2f;
        float avail = root.getWidth() - left - gap;
        float w = tv.getWidth() * sx;
        float fit = 1f;
        if (avail > 0 && w > avail) fit = Math.max(0.4f, avail / w);

        tv.setPivotX(0f);
        tv.setPivotY(tv.getHeight() / 2f);
        tv.setScaleX(sx * fit);
        tv.setScaleY(sy * fit);
        tv.setAlpha(show ? al : 0f);
        tv.setTranslationX(left - tv.getLeft());
        tv.setTranslationY(cy - (tv.getTop() + tv.getHeight() / 2f));
    }
}
