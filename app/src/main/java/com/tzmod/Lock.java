package com.tzmod;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.TypefaceSpan;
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
import de.robv.android.xposed.XModuleResources;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.WeakHashMap;

public class Lock {
    static final String VER = "v12-table";

    // ---- tuning ----
    static final float LEFT_DP = 28f;          // side margin (left AND right) of the block
    static final float BASE_TOP_DP = 40f;      // "my clocks only": distance below the status bar
    static final float SLICE_GAP_DP = 8f;      // "system + mine": gap under the system date
    static final float FALLBACK_TOP_DP = 150f; // used when the system date view is unknown
    static final float DATE_MIN_DP = 12f;      // smallest date / city text
    static final float TIME_LINE = 1.05f;      // Digital: height of a time line (x time size)
    static final float DATE_LINE = 1.25f;      // Digital: height of a date line (x date size)
    static final float ASC = 0.93f;            // font ascent (em)
    static final float CAP_GAP = 0.22f;        // ascent minus cap height (em)
    static final int GREEN = 0xFF34C759, AMBER = 0xFFFFCC00, RED = 0xFFFF453A;

    /** Index must match Cfg.FONTS. */
    static Typeface font(int i) {
        switch (i) {
            case 1: return Typeface.create("sans-serif-light", Typeface.NORMAL);
            case 2: return Typeface.create("sans-serif-thin", Typeface.NORMAL);
            case 3: return Typeface.create("sans-serif", Typeface.NORMAL);
            case 4: return Typeface.create("sans-serif-black", Typeface.NORMAL);
            case 5: return Typeface.create("sans-serif-condensed", Typeface.NORMAL);
            case 6: return Typeface.create("serif", Typeface.NORMAL);
            case 7: return Typeface.create("monospace", Typeface.NORMAL);
            case 8: return Typeface.create("casual", Typeface.NORMAL);
            case 9: return Typeface.create("cursive", Typeface.NORMAL);
            case 10: return Typeface.create("sans-serif", Typeface.BOLD);
            default: return Typeface.create("sans-serif-medium", Typeface.NORMAL);
        }
    }

    static boolean dozing(TextView main) {
        try { return XposedHelpers.getBooleanField(main, "isDozing"); } catch (Throwable t) { return false; }
    }

    static final Map<View, Overlay> side = new WeakHashMap<>();
    static final Map<View, Pre> tracked = new WeakHashMap<>();
    static final Set<View> idle = Collections.newSetFromMap(new WeakHashMap<View, Boolean>());
    static final Set<View> hidden = Collections.newSetFromMap(new WeakHashMap<View, Boolean>());
    static final Set<String> seen = new HashSet<>();
    static WeakReference<View> sliceRef;
    static boolean colorLogged = false;
    static boolean sliceHidden = false;
    static boolean observing = false;

    /** 0 = system clock only (module draws nothing), 1 = my clocks only, 2 = system + my extra clocks. */
    static int lockMode(Cfg f) {
        return f == null || !f.lkOn ? 0 : f.mode;
    }

    /** Hides / restores the ROM's own date view (KeyguardSliceView). Layout is untouched. */
    static void sliceVisible(boolean visible) {
        View sl = sliceRef == null ? null : sliceRef.get();
        if (sl == null) return;
        if (!visible) {
            if (sl.getAlpha() != 0f) sl.setAlpha(0f);
            sliceHidden = true;
        } else if (sliceHidden) {
            sl.setAlpha(1f);
            sliceHidden = false;
        }
    }

    static void restoreSystem(TextView main) {
        if (hidden.remove(main)) main.setAlpha(1f);
        sliceVisible(true);
    }

    static void hook(ClassLoader cl) {
        XposedBridge.log("TZMod: lock build " + VER);
        loadFont();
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

    /** Loads the Persian font that is shipped inside the module's APK. */
    static void loadFont() {
        if (Labels.faBundled != null || Hook.modulePath == null) return;
        try {
            XModuleResources r = XModuleResources.createInstance(Hook.modulePath, null);
            Labels.faBundled = Typeface.createFromAsset(r.getAssets(), "fa_dejavu.ttf");
            XposedBridge.log("TZMod: bundled Persian font loaded");
        } catch (Throwable t) { XposedBridge.log(t); }
    }

    /** Live settings: any change of a tzmod_* setting re-applies the look at once (no restart). */
    static void observe(Context ctx) {
        if (observing || ctx == null) return;
        observing = true;
        try {
            final ContentResolver cr = ctx.getContentResolver();
            cr.registerContentObserver(Settings.Global.CONTENT_URI, true,
                    new ContentObserver(new Handler(Looper.getMainLooper())) {
                        @Override public void onChange(boolean selfChange, Uri uri) {
                            try {
                                if (uri != null && !uri.toString().contains("tzmod")) return;
                                Hook.load(cr);
                                for (View v : new ArrayList<View>(tracked.keySet())) {
                                    if (v instanceof TextView) refresh((TextView) v);
                                }
                            } catch (Throwable t) { XposedBridge.log(t); }
                        }
                    });
        } catch (Throwable t) {
            observing = false;
            XposedBridge.log(t);
        }
    }

    // ---------- text ----------

    static String city(String id) {
        return id.substring(id.lastIndexOf('/') + 1).replace('_', ' ');
    }

    static boolean isTehran(TimeZone z) {
        String id = z.getID();
        return "Asia/Tehran".equals(id) || "Iran".equals(id);
    }

    /** Latin digits -> Persian digits. */
    static String pd(String s) {
        StringBuilder b = null;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '0' && ch <= '9') {
                if (b == null) b = new StringBuilder(s);
                b.setCharAt(i, (char) ('\u06F0' + (ch - '0')));
            }
        }
        return b == null ? s : b.toString();
    }

    /** Persian (Shamsi) date. Null if ICU fails. */
    static String shamsi(TimeZone z, Date now, boolean year, boolean dow) {
        try {
            android.icu.text.SimpleDateFormat f = new android.icu.text.SimpleDateFormat(
                    (dow ? "EEE d MMMM" : "d MMMM") + (year ? " y" : ""),
                    new android.icu.util.ULocale("fa_IR@calendar=persian"));
            f.setTimeZone(android.icu.util.TimeZone.getTimeZone(z.getID()));
            return f.format(now);
        } catch (Throwable t) {
            XposedBridge.log(t);
            return null;
        }
    }

    /**
     * Date lines for a zone. [0] = main line, [1] = optional second line (the Shamsi date).
     * Calendar setting: 0 Gregorian, 1 Shamsi only, 2 both, 3 auto (both for Tehran only).
     */
    static String[] dateLines(TimeZone z, Date now, boolean year, Cfg f) {
        int cal = f == null ? 3 : f.cal;
        boolean shOnly = cal == 1;
        boolean both = cal == 2 || (cal == 3 && isTehran(z));
        SimpleDateFormat df = new SimpleDateFormat("EEE, MMM d", Locale.getDefault());
        df.setTimeZone(z);
        String greg = df.format(now);
        if (f != null && f.pdig) greg = pd(greg);
        if (shOnly || both) {
            String sh = shamsi(z, now, year, shOnly);
            if (sh != null) return shOnly ? new String[]{sh, ""} : new String[]{greg, sh};
        }
        return new String[]{greg, ""};
    }

    /** One-line date (status bar panel): "Tue, Dec 8  ·  ۱۷ آذر". */
    static String dateText(TimeZone z, Date now, boolean year, Cfg f) {
        String[] l = dateLines(z, now, year, f);
        if (!l[1].isEmpty()) return l[0] + "  \u00B7  \u2067" + l[1] + "\u2069";
        if (f != null && f.cal == 1) return "\u2067" + l[0] + "\u2069";
        return l[0];
    }

    /** Used by Hook for the notification panel. */
    static String dateLine(TimeZone z, Date now, boolean year) {
        return dateText(z, now, year, Hook.cfg);
    }

    // ---------- data ----------

    /** One clock, already formatted. */
    static class Item {
        boolean main;
        String label = "";
        String time = "", hh = "", mm = "", ss = "";
        String date = "", date2 = "";
        String sub = "";
        int dot;          // 0 none, 1 green, 2 amber, 3 red
        int h, m, s;      // zone-local, for the wall clock
    }

    static String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    static String hm(int minutes) {
        int h = minutes / 60, m = minutes % 60;
        return m == 0 ? String.valueOf(h) : h + ":" + two(m);
    }

    static long dayNum(TimeZone z, long t) {
        return Math.floorDiv(t + z.getOffset(t), 86400000L);
    }

    static long dstMin = -1;
    static final Map<String, String> dstCache = new HashMap<>();

    /** "DST 3d" when the zone's UTC offset changes within two weeks, else "". Cached per minute. */
    static String dst(TimeZone z, long now) {
        long min = now / 60000L;
        if (min != dstMin) {
            dstMin = min;
            dstCache.clear();
        }
        String id = z.getID();
        String v = dstCache.get(id);
        if (v == null) {
            v = dstCalc(z, now);
            dstCache.put(id, v);
        }
        return v;
    }

    /** Scans the next 14 days in 6-hour steps (plain java.util.TimeZone, no hidden ICU classes). */
    static String dstCalc(TimeZone z, long now) {
        try {
            final long step = 6L * 3600000L;
            int base = z.getOffset(now);
            for (int i = 1; i <= 56; i++) {
                long t = now + i * step;
                if (z.getOffset(t) != base) {
                    long days = (t - now) / 86400000L;
                    return days <= 0 ? "DST <1d" : "DST " + days + "d";
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

    static Item item(TimeZone z, boolean main, boolean h24, String label, Date now, boolean secs,
                     Cfg f, TimeZone ref) {
        Item it = new Item();
        it.main = main;
        it.label = label;
        long t = now.getTime();
        Calendar c = Calendar.getInstance(z);
        c.setTime(now);
        it.h = c.get(Calendar.HOUR_OF_DAY);
        it.m = c.get(Calendar.MINUTE);
        it.s = c.get(Calendar.SECOND);
        int h = h24 ? it.h : (it.h % 12 == 0 ? 12 : it.h % 12);
        it.hh = two(h);
        it.mm = two(it.m);
        it.ss = two(it.s);
        it.time = it.hh + ":" + it.mm + (secs ? ":" + it.ss : "");
        String[] dl = dateLines(z, now, true, f);
        it.date = dl[0];
        it.date2 = dl[1];

        if (f.fDot) {
            int hr = it.h;
            it.dot = (hr >= 9 && hr < 21) ? 1 : ((hr >= 7 && hr < 9) || (hr >= 21 && hr < 23)) ? 2 : 3;
        }
        StringBuilder sb = new StringBuilder();
        if (f.fDelta && !main) {
            int diff = (int) ((z.getOffset(t) - ref.getOffset(t)) / 60000L);
            long dd = dayNum(z, t) - dayNum(ref, t);
            if (diff != 0) {
                sb.append(diff > 0 ? "+" : "\u2212").append(hm(Math.abs(diff))).append('h');
                if (dd != 0) sb.append(' ').append(dd > 0 ? "+" : "\u2212").append(Math.abs(dd)).append('d');
            }
        }
        if (f.fDst) {
            String d = dst(z, t);
            if (!d.isEmpty()) {
                if (sb.length() > 0) sb.append("  ");
                sb.append(d);
            }
        }
        it.sub = sb.toString();

        if (f.pdig) {
            it.time = pd(it.time);
            it.hh = pd(it.hh);
            it.mm = pd(it.mm);
            it.ss = pd(it.ss);
            it.sub = pd(it.sub);
        }
        return it;
    }

    /**
     * The clocks to show, in order. Which ones is decided by the per-clock switches (lkMask):
     * bit 0 = the main clock, bits 1..MAX_EXTRA = the extra clocks. Empty when the module draws nothing.
     */
    static List<Item> items(Context ctx, boolean secsOk) {
        ArrayList<Item> out = new ArrayList<>();
        Cfg f = Hook.cfg;
        int mode = lockMode(f);
        if (f == null || mode == 0) return out;
        boolean secs = f.secs && secsOk;
        TimeZone mz = Hook.mainTz != null ? Hook.mainTz : TimeZone.getDefault();
        boolean h24 = DateFormat.is24HourFormat(ctx);
        Date now = new Date();
        // mode 2 keeps the system clock, which already shows the main zone
        if (mode == 1 && (f.lkMask & 1) != 0) out.add(item(mz, true, h24, Labels.make(mz, "", f.lbl, now), now, secs, f, mz));
        for (int i = 0; i < Cfg.MAX_EXTRA; i++) {
            if ((f.lkMask & (2 << i)) == 0) continue;
            String id = f.xtz[i];
            if (id.isEmpty()) continue;
            TimeZone z = TimeZone.getTimeZone(id);
            out.add(item(z, false, f.sec24, Labels.make(z, f.xlbl[i], f.lbl, now), now, secs, f, mz));
        }
        return out;
    }

    /** The theme colour the system clock uses (it keeps it in private fields). */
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

    static int lockColor(TextView main, Cfg f) {
        if (f != null && f.colm == 1) return Color.WHITE;
        if (f != null && f.colm == 2) return f.color;
        return color(main);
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

    static float availFor(ViewGroup root, float d) {
        float w = root.getWidth();
        if (w <= 0) w = root.getResources().getDisplayMetrics().widthPixels;
        return Math.max(120f * d, w - 2f * LEFT_DP * d);
    }

    /** Bottom edge (in root coordinates) of the keyguard status block, which holds clock, date and media. */
    static float statusBottom(View start, ViewGroup root, int[] rootLoc) {
        int[] loc = new int[2];
        ViewParent p = start.getParent();
        for (int i = 0; i < 14 && p instanceof View && p != root; i++) {
            View v = (View) p;
            String n = v.getClass().getName();
            if (n.contains("KeyguardStatusView") && !n.contains("Controller")) {
                v.getLocationInWindow(loc);
                float bottom = (loc[1] - rootLoc[1]) + v.getHeight();
                return bottom > 0 && bottom < root.getHeight() * 0.65f ? bottom : -1f;
            }
            p = v.getParent();
        }
        return -1f;
    }

    // ---------- text helpers ----------

    static void set(TextView t, CharSequence s) {
        if (!t.getText().toString().equals(s.toString())) t.setText(s);
    }

    static boolean hasPersian(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '\u0600' && ch <= '\u06FF') return true;
        }
        return false;
    }

    /** Persian text gets the chosen font and size; everything else stays as it is. */
    static CharSequence faStyle(String t, Cfg f) {
        if (f == null || t.isEmpty() || !hasPersian(t)) return t;
        SpannableString s = new SpannableString(t);
        if (f.pfont == 1 && Labels.faBundled != null)
            s.setSpan(new TypefaceSpan(Labels.faBundled), 0, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (f.psc != 100)
            s.setSpan(new RelativeSizeSpan(f.psc / 100f), 0, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** Like set(), for a date line (may be Persian). */
    static void setDate(TextView t, String s) {
        if (!t.getText().toString().equals(s)) t.setText(faStyle(s, Hook.cfg));
    }

    static void col(TextView t, int c) {
        if (t.getCurrentTextColor() != c) t.setTextColor(c);
    }

    static int dotColor(int dot) {
        return dot == 1 ? GREEN : dot == 2 ? AMBER : RED;
    }

    /** Adds " ●" in the zone's call-time colour. A zero-width marker makes colour changes visible to set(). */
    static void appendDot(SpannableStringBuilder b, int dot) {
        if (dot == 0) return;
        b.append(' ');
        int s = b.length();
        b.append('\u25CF');
        b.setSpan(new ForegroundColorSpan(dotColor(dot)), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.append(dot == 1 ? '\u200B' : dot == 2 ? '\u200C' : '\u200D');
    }

    /** City label + call-time dot + the small "+3:30h  DST 3d" note. */
    static SpannableStringBuilder labelDot(Item it) {
        SpannableStringBuilder b = new SpannableStringBuilder(it.label);
        appendDot(b, it.dot);
        if (!it.sub.isEmpty()) {
            b.append("  ");
            int s = b.length();
            b.append(it.sub);
            b.setSpan(new RelativeSizeSpan(0.82f), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }

    /** Digital style: "06:33  THR ●" (the label is smaller). */
    static CharSequence digitalLine(Item it, float cityRatio, boolean showCity) {
        SpannableStringBuilder b = new SpannableStringBuilder(it.time);
        if (showCity && !it.label.isEmpty()) {
            b.append("  ");
            int s = b.length();
            b.append(labelDot(it));
            b.setSpan(new RelativeSizeSpan(cityRatio), s, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }

    // ---------- overlay view ----------

    static class Cell {
        final int style;
        LinearLayout root;
        TextView time, hh, mm, city, date, date2;
        WallClockView wall;
        Cell(int style) { this.style = style; }
    }

    static class Overlay {
        final LinearLayout box;
        final ArrayList<Cell> cells = new ArrayList<>();
        final ArrayList<TextView> strong = new ArrayList<>();
        final ArrayList<TextView> soft = new ArrayList<>();
        final ArrayList<TextView> dim = new ArrayList<>();
        final ArrayList<WallClockView> walls = new ArrayList<>();
        final ArrayList<View> lines = new ArrayList<>();
        final ArrayList<View> cards = new ArrayList<>();
        TextView barDate, barDate2;
        String sig = "";
        float avail = -1f;
        int lastColor;
        boolean colored;
        boolean running;
        WeakReference<TextView> mainRef;

        // look, set by rebuild()
        float d = 1f, sizePx, datePx, cityPx, gInPx, gOutPx, availPx, cityRatio;
        int g = Gravity.LEFT, style;
        float lsp;
        boolean shadow, showDate = true, showCity = true;
        Typeface tf = Typeface.DEFAULT;

        Overlay(Context c) {
            box = new LinearLayout(c);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            box.setAlpha(0f);
        }

        static String sigOf(Cfg f, int n, float availPx) {
            return f.style + "|" + f.face + "|" + f.align + "|" + f.size + "|" + f.dscale + "|" + f.cscale
                    + "|" + f.lsp + "|" + f.font + "|" + f.shadow + "|" + f.showDate + "|" + f.showCity
                    + "|" + f.gapIn + "|" + f.gapOut + "|" + f.secs + "|" + n + "|" + Math.round(availPx)
                    + "|" + f.pfont + "|" + f.psc;
        }

        void apply(Cfg f, List<Item> items, float density, float availWidth, boolean secsNow) {
            String s = sigOf(f, items.size(), availWidth);
            if (!s.equals(sig)) {
                sig = s;
                rebuild(f, items.size(), density, availWidth);
            }
            avail = availWidth;
            bind(items, secsNow);
        }

        // ----- building blocks -----

        /** level 0 = full colour, 1 = soft, 2 = dim. */
        TextView text(float px, int level, boolean isTime) {
            TextView t = new TextView(box.getContext());
            t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            t.setTextDirection(View.TEXT_DIRECTION_LTR);
            t.setIncludeFontPadding(false);
            t.setMaxLines(1);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setTypeface(tf);
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
            t.setGravity(g);
            if (isTime) {
                t.setFontFeatureSettings("tnum");
                if (lsp != 0f) t.setLetterSpacing(lsp);
            }
            if (shadow) t.setShadowLayer(3f * d, 0f, d, 0x99000000);
            (level == 0 ? strong : level == 1 ? soft : dim).add(t);
            return t;
        }

        /** Second date line (Shamsi): right-to-left text, same alignment as the rest. */
        TextView text2(float px) {
            TextView t = text(px, 2, false);
            t.setTextDirection(View.TEXT_DIRECTION_RTL);
            return t;
        }

        LinearLayout vbox() {
            LinearLayout l = new LinearLayout(box.getContext());
            l.setOrientation(LinearLayout.VERTICAL);
            l.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            return l;
        }

        LinearLayout hrow(int gravity) {
            LinearLayout l = new LinearLayout(box.getContext());
            l.setOrientation(LinearLayout.HORIZONTAL);
            l.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            l.setGravity(gravity);
            return l;
        }

        void rebuild(Cfg f, int n, float density, float availWidth) {
            box.removeAllViews();
            cells.clear();
            strong.clear();
            soft.clear();
            dim.clear();
            walls.clear();
            lines.clear();
            cards.clear();
            barDate = null;
            barDate2 = null;
            colored = false;

            d = density;
            availPx = availWidth;
            style = f.style;
            showDate = f.showDate;
            showCity = f.showCity;
            cityRatio = f.cscale / 100f;
            lsp = f.lsp / 100f;
            shadow = f.shadow;
            tf = font(f.font);
            g = f.align == 1 ? Gravity.CENTER_HORIZONTAL : f.align == 2 ? Gravity.RIGHT : Gravity.LEFT;
            sizePx = f.size * d;
            datePx = Math.max(DATE_MIN_DP * d, sizePx * f.dscale / 100f);
            cityPx = Math.max(DATE_MIN_DP * d, sizePx * f.cscale / 100f);
            gInPx = f.gapIn / 100f * sizePx;
            gOutPx = f.gapOut / 100f * sizePx;

            switch (style) {
                case 1: buildStacked(n); break;
                case 2: buildWall(f, n); break;
                case 3: buildGlass(f, n); break;
                case 4: buildBar(f, n); break;
                case 5: buildTable(f, n); break;
                default: buildDigital(n); break;
            }
        }

        /** Fixed line heights, so the gaps do not depend on font metrics. */
        void buildDigital(int n) {
            int th = Math.round(sizePx * TIME_LINE);
            int dh = Math.round(datePx * DATE_LINE);
            int mDate = Math.round(gInPx - (th - ASC * sizePx) - CAP_GAP * datePx);
            int mTime = Math.round(gOutPx - (dh - ASC * datePx) - CAP_GAP * sizePx);
            for (int i = 0; i < n; i++) {
                Cell c = new Cell(0);
                c.root = vbox();
                c.time = text(sizePx, 0, true);
                c.date = text(datePx, 2, false);
                c.date2 = text2(datePx);
                c.root.addView(c.time, new LinearLayout.LayoutParams(-1, th));
                LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, dh);
                dl.topMargin = mDate;
                c.root.addView(c.date, dl);
                c.root.addView(c.date2, new LinearLayout.LayoutParams(-1, dh));
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                rl.topMargin = i == 0 ? 0 : mTime;
                box.addView(c.root, rl);
                cells.add(c);
            }
        }

        /** Hour over minute, big. Two columns at most; every cell in a row has the same height. */
        void buildStacked(int n) {
            int cols = n <= 2 ? Math.max(1, n) : 2;
            int bigPx = Math.round(sizePx * 1.25f);
            int lineH = Math.round(bigPx * 0.95f);
            int rowsN = (n + cols - 1) / cols;
            for (int r = 0; r < rowsN; r++) {
                LinearLayout row = hrow(Gravity.LEFT);
                for (int k = 0; k < cols; k++) {
                    int i = r * cols + k;
                    if (i >= n) {
                        row.addView(new View(box.getContext()), new LinearLayout.LayoutParams(0, 1, 1f));
                        continue;
                    }
                    Cell c = new Cell(1);
                    c.root = vbox();
                    c.hh = text(bigPx, 0, true);
                    c.mm = text(bigPx, 1, true);
                    c.city = text(cityPx, 1, false);
                    c.date = text(datePx, 2, false);
                    c.date2 = text2(datePx);
                    c.root.addView(c.hh, new LinearLayout.LayoutParams(-1, lineH));
                    c.root.addView(c.mm, new LinearLayout.LayoutParams(-1, lineH));
                    LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
                    cl.topMargin = Math.round(Math.max(gInPx, 3f * d));
                    c.root.addView(c.city, cl);
                    c.root.addView(c.date, new LinearLayout.LayoutParams(-1, -2));
                    c.root.addView(c.date2, new LinearLayout.LayoutParams(-1, -2));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
                    if (k > 0) lp.leftMargin = Math.round(gOutPx);
                    row.addView(c.root, lp);
                    cells.add(c);
                }
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                if (r > 0) rl.topMargin = Math.round(gOutPx);
                box.addView(row, rl);
            }
        }

        /** Analog wall clocks. Up to three in a row, four = 2 x 2. */
        void buildWall(Cfg f, int n) {
            int cols = n <= 3 ? Math.max(1, n) : 2;
            float gap = Math.max(gOutPx, 8f * d);
            float want = sizePx * (n == 1 ? 3.2f : 2.4f);
            float dia = Math.min(want, (availPx - (cols - 1) * gap) / cols);
            int diaPx = Math.round(dia);
            int rowsN = (n + cols - 1) / cols;
            for (int r = 0; r < rowsN; r++) {
                LinearLayout row = hrow(g);
                for (int k = 0; k < cols; k++) {
                    int i = r * cols + k;
                    if (i >= n) break;
                    Cell c = new Cell(2);
                    c.root = vbox();
                    c.wall = new WallClockView(box.getContext());
                    c.wall.setFace(f.face);
                    c.wall.setFont(tf);
                    walls.add(c.wall);
                    c.root.addView(c.wall, new LinearLayout.LayoutParams(diaPx, diaPx));
                    c.city = text(cityPx, 1, false);
                    c.city.setGravity(Gravity.CENTER_HORIZONTAL);
                    c.date = text(datePx, 2, false);
                    c.date.setGravity(Gravity.CENTER_HORIZONTAL);
                    c.date2 = text2(datePx);
                    c.date2.setGravity(Gravity.CENTER_HORIZONTAL);
                    LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
                    cl.topMargin = Math.round(Math.max(gInPx, 4f * d));
                    c.root.addView(c.city, cl);
                    c.root.addView(c.date, new LinearLayout.LayoutParams(-1, -2));
                    c.root.addView(c.date2, new LinearLayout.LayoutParams(-1, -2));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(diaPx, -1);
                    if (k > 0) lp.leftMargin = Math.round(gap);
                    row.addView(c.root, lp);
                    cells.add(c);
                }
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                if (r > 0) rl.topMargin = Math.round(gap);
                box.addView(row, rl);
            }
        }

        /**
         * Glass cards: a dark tint (keeps the text readable on any wallpaper) under a frosted
         * gradient with a thin light edge. All cards have the same size. One or two columns.
         */
        void buildGlass(Cfg f, int n) {
            int cols = n <= 1 ? 1 : 2;
            float gap = Math.max(gOutPx * 0.5f, 10f * d);
            float cardW = cols == 1 ? Math.min(availPx, sizePx * 4.8f) : (availPx - gap) / 2f;
            float padX = 16f * d, padY = 14f * d;
            int chars = f.secs ? 8 : 5;
            float timePx = Math.min(sizePx, (cardW - 2f * padX) / (chars * 0.60f));
            // text sizes follow the (fitted) time size, so the hierarchy looks the same in every card
            float cPx = Math.max(DATE_MIN_DP * d, timePx * f.cscale / 100f);
            float dPx = Math.max(DATE_MIN_DP * d, timePx * f.dscale / 100f);
            int rowsN = (n + cols - 1) / cols;
            for (int r = 0; r < rowsN; r++) {
                LinearLayout row = hrow(g);
                for (int k = 0; k < cols; k++) {
                    int i = r * cols + k;
                    if (i >= n) break;
                    Cell c = new Cell(3);
                    c.root = vbox();
                    c.city = text(cPx, 1, false);
                    c.time = text(timePx, 0, true);
                    c.date = text(dPx, 2, false);
                    c.date2 = text2(dPx);
                    c.root.addView(c.city, new LinearLayout.LayoutParams(-1, -2));
                    LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
                    tl.topMargin = Math.round(Math.max(gInPx * 0.35f, 2f * d));
                    c.root.addView(c.time, tl);
                    LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
                    dl.topMargin = Math.round(Math.max(gInPx * 0.25f, 2f * d));
                    c.root.addView(c.date, dl);
                    c.root.addView(c.date2, new LinearLayout.LayoutParams(-1, -2));

                    GradientDrawable base = new GradientDrawable();
                    base.setCornerRadius(26f * d);
                    base.setColor(0x40000000);
                    GradientDrawable glass = new GradientDrawable();
                    glass.setOrientation(GradientDrawable.Orientation.TL_BR);
                    glass.setColors(new int[]{0x38FFFFFF, 0x0DFFFFFF});
                    glass.setCornerRadius(26f * d);
                    glass.setStroke(Math.max(1, Math.round(d)), 0x59FFFFFF);
                    c.root.setBackground(new LayerDrawable(new Drawable[]{base, glass}));
                    c.root.setPadding(Math.round(padX), Math.round(padY), Math.round(padX), Math.round(padY));
                    cards.add(c.root);

                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.round(cardW), -1);
                    if (k > 0) lp.leftMargin = Math.round(gap);
                    row.addView(c.root, lp);
                    cells.add(c);
                }
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                if (r > 0) rl.topMargin = Math.round(gap);
                box.addView(row, rl);
            }
        }

        /** One row: city over time, thin dividers, and the date lines under it. */
        void buildBar(Cfg f, int n) {
            float colW = Math.min(availPx / Math.max(1, n), sizePx * 2.8f);
            int chars = f.secs ? 8 : 5;
            float timePx = Math.min(sizePx * 0.85f, (colW - 8f * d) / (chars * 0.60f));
            float cPx = Math.max(DATE_MIN_DP * d, timePx * f.cscale / 100f);
            LinearLayout row = hrow(g);
            for (int i = 0; i < n; i++) {
                if (i > 0) {
                    View ln = new View(box.getContext());
                    row.addView(ln, new LinearLayout.LayoutParams(Math.max(1, Math.round(d)),
                            Math.round(timePx * 1.6f)));
                    lines.add(ln);
                }
                Cell c = new Cell(4);
                c.root = vbox();
                c.city = text(cPx, 1, false);
                c.city.setGravity(Gravity.CENTER_HORIZONTAL);
                c.time = text(timePx, 0, true);
                c.time.setGravity(Gravity.CENTER_HORIZONTAL);
                c.root.addView(c.city, new LinearLayout.LayoutParams(-1, -2));
                c.root.addView(c.time, new LinearLayout.LayoutParams(-1, -2));
                row.addView(c.root, new LinearLayout.LayoutParams(Math.round(colW), -2));
                cells.add(c);
            }
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
            barDate = text(datePx, 2, false);
            barDate2 = text2(datePx);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
            dl.topMargin = Math.round(Math.max(gInPx, 4f * d));
            box.addView(barDate, dl);
            box.addView(barDate2, new LinearLayout.LayoutParams(-1, -2));
        }

        /** Table: one glass box, one row per clock: time | label over the date lines. */
        void buildTable(Cfg f, int n) {
            float padX = 16f * d;
            int chars = f.secs ? 8 : 5;
            float timePx = Math.min(sizePx, (availPx - 2f * padX) * 0.5f / (chars * 0.60f));
            float cPx = Math.max(DATE_MIN_DP * d, timePx * f.cscale / 100f);
            float dPx = Math.max(DATE_MIN_DP * d, timePx * f.dscale / 100f);
            android.graphics.Paint pm = new android.graphics.Paint();
            pm.setTypeface(tf);
            pm.setTextSize(timePx);
            pm.setFontFeatureSettings("tnum");
            if (lsp != 0f) pm.setLetterSpacing(lsp);
            int tw = Math.round(pm.measureText(f.secs ? "00:00:00" : "00:00")) + Math.round(4f * d);
            int rv = Math.round(Math.max(6f * d, 0.16f * timePx));
            int lw = Math.max(1, Math.round(d));

            LinearLayout table = vbox();
            GradientDrawable base = new GradientDrawable();
            base.setCornerRadius(22f * d);
            base.setColor(0x40000000);
            GradientDrawable glass = new GradientDrawable();
            glass.setOrientation(GradientDrawable.Orientation.TL_BR);
            glass.setColors(new int[]{0x38FFFFFF, 0x0DFFFFFF});
            glass.setCornerRadius(22f * d);
            glass.setStroke(lw, 0x59FFFFFF);
            table.setBackground(new LayerDrawable(new Drawable[]{base, glass}));
            cards.add(table);

            for (int i = 0; i < n; i++) {
                if (i > 0) {
                    View ln = new View(box.getContext());
                    table.addView(ln, new LinearLayout.LayoutParams(-1, lw));
                    lines.add(ln);
                }
                Cell c = new Cell(5);
                c.root = hrow(Gravity.CENTER_VERTICAL);
                c.time = text(timePx, 0, true);
                c.time.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(tw, -2);
                tl.leftMargin = Math.round(padX);
                c.root.addView(c.time, tl);
                View vl = new View(box.getContext());
                lines.add(vl);
                LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(lw, -1);
                vp.leftMargin = Math.round(padX * 0.7f);
                vp.rightMargin = Math.round(padX * 0.7f);
                vp.topMargin = rv;
                vp.bottomMargin = rv;
                c.root.addView(vl, vp);
                LinearLayout info = vbox();
                c.city = text(cPx, 1, false);
                c.city.setGravity(Gravity.LEFT);
                c.date = text(dPx, 2, false);
                c.date.setGravity(Gravity.LEFT);
                c.date2 = text2(dPx);
                c.date2.setGravity(Gravity.LEFT);
                info.addView(c.city, new LinearLayout.LayoutParams(-1, -2));
                info.addView(c.date, new LinearLayout.LayoutParams(-1, -2));
                info.addView(c.date2, new LinearLayout.LayoutParams(-1, -2));
                LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(0, -2, 1f);
                il.rightMargin = Math.round(padX);
                il.topMargin = rv;
                il.bottomMargin = rv;
                c.root.addView(info, il);
                table.addView(c.root, new LinearLayout.LayoutParams(-1, -2));
                cells.add(c);
            }
            box.addView(table, new LinearLayout.LayoutParams(-1, -2));
        }

        // ----- data -----

        void bind(List<Item> items, boolean secsNow) {
            int n = Math.min(cells.size(), items.size());
            // when one clock has a second date line, the others keep the space, so all cards stay equal
            boolean any2 = false;
            for (int i = 0; i < n; i++) if (showDate && !items.get(i).date2.isEmpty()) any2 = true;
            for (int i = 0; i < n; i++) {
                Cell c = cells.get(i);
                Item it = items.get(i);
                if (c.time != null) set(c.time, c.style == 0 ? digitalLine(it, cityRatio, showCity) : it.time);
                if (c.hh != null) set(c.hh, it.hh);
                if (c.mm != null) set(c.mm, it.mm);
                if (c.city != null) {
                    CharSequence l = showCity ? labelDot(it) : "";
                    set(c.city, l);
                    c.city.setVisibility(l.length() == 0 ? View.GONE : View.VISIBLE);
                }
                if (c.date != null) {
                    String t = showDate ? it.date : "";
                    setDate(c.date, t);
                    c.date.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
                }
                if (c.date2 != null) {
                    String t = showDate ? it.date2 : "";
                    setDate(c.date2, t);
                    c.date2.setVisibility(!t.isEmpty() ? View.VISIBLE
                            : (any2 && c.style != 0 ? View.INVISIBLE : View.GONE));
                }
                if (c.wall != null) c.wall.set(it.h, it.m, secsNow ? it.s : -1);
            }
            if (barDate != null && !items.isEmpty()) {
                Item it = items.get(0);
                String t = showDate ? it.date : "";
                setDate(barDate, t);
                barDate.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
                String t2 = showDate ? it.date2 : "";
                setDate(barDate2, t2);
                barDate2.setVisibility(t2.isEmpty() ? View.GONE : View.VISIBLE);
            }
        }

        void color(int c) {
            if (colored && c == lastColor) return;
            colored = true;
            lastColor = c;
            int rgb = c & 0x00FFFFFF;
            int a = Color.alpha(c);
            int softC = rgb | (Math.round(a * 0.82f) << 24);
            int dimC = rgb | (Math.round(a * 0.66f) << 24);
            for (TextView t : strong) col(t, c);
            for (TextView t : soft) col(t, softC);
            for (TextView t : dim) col(t, dimC);
            for (WallClockView w : walls) w.setColor(c);
            for (View v : lines) v.setBackgroundColor(rgb | 0x55000000);
            // light text -> dark tint under the glass; dark text -> light tint
            float lum = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f;
            int base = lum > 0.5f ? 0x40000000 : 0x40FFFFFF;
            for (View v : cards) {
                if (v.getBackground() instanceof LayerDrawable) {
                    LayerDrawable ld = (LayerDrawable) v.getBackground();
                    if (ld.getDrawable(0) instanceof GradientDrawable)
                        ((GradientDrawable) ld.getDrawable(0)).setColor(base);
                    if (ld.getDrawable(1) instanceof GradientDrawable) {
                        GradientDrawable gl = (GradientDrawable) ld.getDrawable(1);
                        gl.setColors(new int[]{rgb | 0x38000000, rgb | 0x0D000000});
                        gl.setStroke(Math.max(1, Math.round(d)), rgb | 0x59000000);
                    }
                }
            }
        }

        /** Seconds: re-writes the texts once per second while the lock screen is awake. */
        final Runnable tick = new Runnable() {
            @Override public void run() {
                try {
                    TextView m = mainRef == null ? null : mainRef.get();
                    Cfg f = Hook.cfg;
                    if (m == null || f == null || !f.secs || !box.isAttachedToWindow()) {
                        running = false;
                        return;
                    }
                    if (!dozing(m) && box.getAlpha() > 0f && box.getVisibility() == View.VISIBLE) {
                        List<Item> s = items(box.getContext(), true);
                        if (!s.isEmpty()) bind(s, true);
                    }
                    box.postDelayed(this, 1000 - System.currentTimeMillis() % 1000);
                } catch (Throwable e) {
                    running = false;
                    XposedBridge.log(e);
                }
            }
        };

        void startTick() {
            if (running) return;
            running = true;
            box.post(tick);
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
        observe(main.getContext());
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

    /** Creates/updates the overlay (structure, texts and colour). */
    static void refresh(TextView main) {
        try {
            ViewGroup root = root(main);
            if (root == null) return;
            Cfg cf = Hook.cfg;
            Overlay o = side.get(main);
            boolean awake = !dozing(main);
            List<Item> items = items(main.getContext(), awake);
            if (cf == null || items.isEmpty()) {
                if (o != null) o.box.setVisibility(View.GONE);
                restoreSystem(main);
                return;
            }
            float d = main.getResources().getDisplayMetrics().density;
            if (o == null) {
                o = new Overlay(main.getContext());
                o.mainRef = new WeakReference<>(main);
                side.put(main, o);
            }
            if (o.box.getParent() != root) {
                if (o.box.getParent() instanceof ViewGroup) ((ViewGroup) o.box.getParent()).removeView(o.box);
                // Full width with equal side margins: every line is aligned to the same
                // left / center / right axis (no width-dependent math, nothing jumps).
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.LEFT | Gravity.TOP);
                lp.leftMargin = Math.round(LEFT_DP * d);
                lp.rightMargin = Math.round(LEFT_DP * d);
                root.addView(o.box, lp);
                XposedBridge.log("TZMod: side clock added to " + root.getClass().getName());
            }
            o.box.setVisibility(View.VISIBLE);
            o.apply(cf, items, d, availFor(root, d), awake);
            o.color(lockColor(main, cf));
            if (cf.secs) o.startTick();
        } catch (Throwable t) { XposedBridge.log(t); }
    }

    /** Runs before every draw: hides/shows the system pieces, picks the position and alpha. */
    static void sync(TextView main) {
        ViewGroup root = root(main);
        if (root == null) return;
        Cfg cf = Hook.cfg;
        int mode = lockMode(cf);
        Overlay o = side.get(main);
        if (mode == 0) {
            if (o != null) o.box.setVisibility(View.GONE);
            restoreSystem(main);
            return;
        }
        if (o == null || o.box.getParent() != root) {
            if (idle.add(main)) { refresh(main); o = side.get(main); }
            if (o == null || o.box.getParent() != root) return;
        }
        float d = main.getResources().getDisplayMetrics().density;
        float av = availFor(root, d);
        if (Math.abs(av - o.avail) > 2f) { refresh(main); }

        boolean ours = o.box.getVisibility() == View.VISIBLE;
        if (ours && mode == 1) {
            // "my clocks only": the system clock AND the system date are hidden completely
            if (main.getAlpha() != 0f) { main.setAlpha(0f); hidden.add(main); }
            sliceVisible(false);
        } else {
            restoreSystem(main);
        }
        if (!ours) return;
        o.color(lockColor(main, cf));

        int[] a = new int[2];
        int[] b = new int[2];
        int[] sp = new int[2];
        root.getLocationInWindow(b);

        float top;
        if (mode == 1) {
            // fixed spot: independent of the system clock layout, so nothing jumps
            top = topInset(root) + BASE_TOP_DP * d;
        } else {
            // under the system clock + date, and under the media card if one is shown
            top = topInset(root) + FALLBACK_TOP_DP * d;
            float anchor = -1f;
            View sl = sliceRef == null ? null : sliceRef.get();
            if (sl != null && sl.isAttachedToWindow() && sl.getHeight() > 0) {
                sl.getLocationInWindow(sp);
                anchor = (sp[1] - b[1]) + sl.getHeight();
            }
            anchor = Math.max(anchor, statusBottom(main, root, b));
            if (anchor > 0) top = anchor + SLICE_GAP_DP * d;
        }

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
        boolean doz = dozing(main);
        TimeZone mz = Hook.mainTz != null ? Hook.mainTz : TimeZone.getDefault();
        Calendar cal = Calendar.getInstance(mz);
        // opacity setting + night dimming (23:00-06:00 in the main zone)
        alpha *= cf.alpha / 100f;
        int hr = cal.get(Calendar.HOUR_OF_DAY);
        if (cf.fDim && (hr >= 23 || hr < 6)) alpha *= 0.6f;
        if (o.box.getAlpha() != alpha) o.box.setAlpha(alpha);

        float dx = cf.ox * d, dy = cf.oy * d;
        if (cf.fDrift && doz) {
            // anti burn-in: moves the block by a few dp every minute while the screen is dozing
            int mi = cal.get(Calendar.MINUTE);
            dx += ((mi % 5) - 2) * 1.5f * d;
            dy += (((mi / 5) % 5) - 2) * 1.5f * d;
        }
        o.box.setTranslationX(dx);
        o.box.setTranslationY(top + dy - o.box.getTop());
    }
}
