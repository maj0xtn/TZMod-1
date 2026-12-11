package com.tzmod;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    /** Hooked by the module itself to return true when LSPosed loaded it. */
    public static boolean isActive() { return false; }

    static final int X = Cfg.MAX_EXTRA;

    // glass palette
    static final int TXT = 0xFFFFFFFF, TXT2 = 0xB8FFFFFF, TXT3 = 0x70FFFFFF;
    static final int ACC = 0xFF8FE8FF, DARK = 0xFF0B1020, GOOD = 0xFF34C759, BAD = 0xFFFF453A;
    static final int[] SWATCH = {0xFFFFFFFF, 0xFFFFD60A, 0xFFFF9F0A, 0xFFFF453A, 0xFFFF375F,
            0xFFBF5AF2, 0xFF64D2FF, 0xFF30D158, 0xFF5E5CE6, 0xFF8E8E93};

    interface IntCb { void on(int v); }
    interface BoolCb { void on(boolean v); }

    Cfg c;
    final Handler h = new Handler();
    LinearLayout content, previewBox;
    TextView nowText, statusPill, btnTz, modeDesc;
    Switch swOn;
    TextView[] btnX = new TextView[X];
    EditText[] etX = new EditText[X];
    Switch[] swShow = new Switch[X + 1];
    LinearLayout faceHolder;
    TextView faSample;
    Typeface faTf;
    Chips colChips;
    final ArrayList<Runnable> upd = new ArrayList<>();
    boolean live = true;
    boolean rootWarned = false;

    final Runnable tick = new Runnable() {
        public void run() {
            for (Runnable r : new ArrayList<Runnable>(upd)) r.run();
            h.postDelayed(this, 1000);
        }
    };

    final Runnable applyRun = new Runnable() {
        public void run() { save(false, true); }
    };

    // ---------- small helpers ----------

    int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    LinearLayout vbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout hbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    TextView label(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    void add(LinearLayout p, View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(topDp);
        p.addView(v, lp);
    }

    GradientDrawable glass(float r, int a1, int a2, int stroke) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{(a1 << 24) | 0xFFFFFF, (a2 << 24) | 0xFFFFFF});
        g.setCornerRadius(dp(r));
        g.setStroke(Math.max(1, dp(1)), (stroke << 24) | 0xFFFFFF);
        return g;
    }

    GradientDrawable solid(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }

    TextView button(String s, boolean primary, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(s);
        b.setGravity(Gravity.CENTER);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(primary ? DARK : TXT);
        b.setBackground(primary ? solid(ACC, 16) : glass(16, 0x2A, 0x10, 0x4A));
        b.setPadding(dp(16), dp(13), dp(16), dp(13));
        b.setOnClickListener(l);
        return b;
    }

    EditText input(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(TXT3);
        e.setTextColor(TXT);
        e.setSingleLine();
        e.setTextSize(15);
        e.setBackground(glass(12, 0x20, 0x0C, 0x40));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        return e;
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    /** Frosted card. Returns the inner column. */
    LinearLayout card(String title, String sub) {
        LinearLayout k = vbox();
        k.setBackground(glass(24, 0x30, 0x12, 0x55));
        k.setPadding(dp(18), dp(16), dp(18), dp(18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        content.addView(k, lp);
        k.addView(label(title, 17, TXT, true));
        if (sub != null) add(k, label(sub, 12.5f, TXT2, false), 2);
        return k;
    }

    Switch sw(LinearLayout parent, String title, String desc, boolean val, final BoolCb cb) {
        LinearLayout r = hbox();
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tx = vbox();
        tx.addView(label(title, 15, TXT, false));
        if (desc != null) tx.addView(label(desc, 12, TXT2, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch s = new Switch(this);
        int[][] st = new int[][]{{android.R.attr.state_checked}, new int[]{}};
        s.setTrackTintList(new ColorStateList(st, new int[]{0x998FE8FF, 0x44FFFFFF}));
        s.setThumbTintList(new ColorStateList(st, new int[]{ACC, 0xFFD0D6E4}));
        s.setChecked(val);
        s.setOnCheckedChangeListener((b, on) -> cb.on(on));
        r.addView(s);
        add(parent, r, 10);
        return s;
    }

    class Slider {
        final SeekBar bar;
        final TextView val;
        final int lo;
        final String unit;

        Slider(LinearLayout parent, String name, int min, int max, int v, String unit, final IntCb cb) {
            this.lo = min;
            this.unit = unit;
            LinearLayout r = hbox();
            r.addView(label(name, 14, TXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
            val = label(v + unit, 14, ACC, true);
            r.addView(val);
            add(parent, r, 12);
            bar = new SeekBar(MainActivity.this);
            bar.setMax(max - min);
            bar.setProgress(v - min);
            bar.setProgressTintList(ColorStateList.valueOf(ACC));
            bar.setThumbTintList(ColorStateList.valueOf(ACC));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x44FFFFFF));
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar b, int p, boolean user) {
                    val.setText((p + lo) + Slider.this.unit);
                    if (user) cb.on(p + lo);
                }
                public void onStartTrackingTouch(SeekBar b) {}
                public void onStopTrackingTouch(SeekBar b) {}
            });
            parent.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    Slider slider(LinearLayout parent, String name, int min, int max, int v, String unit, IntCb cb) {
        return new Slider(parent, name, min, max, v, unit, cb);
    }

    class Chips {
        final HorizontalScrollView sv;
        final LinearLayout row;
        final TextView[] t;
        int sel;

        Chips(String[] names, int selected, final IntCb cb, boolean fontPreview) {
            sel = selected;
            sv = new HorizontalScrollView(MainActivity.this);
            sv.setHorizontalScrollBarEnabled(false);
            row = hbox();
            sv.addView(row);
            t = new TextView[names.length];
            for (int i = 0; i < names.length; i++) {
                final int k = i;
                TextView x = new TextView(MainActivity.this);
                x.setText(names[i]);
                x.setTextSize(14);
                x.setGravity(Gravity.CENTER);
                x.setPadding(dp(14), dp(9), dp(14), dp(9));
                if (fontPreview) x.setTypeface(fontOf(i));
                x.setOnClickListener(v -> { select(k); cb.on(k); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = dp(8);
                row.addView(x, lp);
                t[i] = x;
            }
            style();
        }

        void select(int i) {
            sel = i;
            style();
        }

        void style() {
            for (int i = 0; i < t.length; i++) {
                boolean on = i == sel;
                t[i].setTextColor(on ? DARK : TXT);
                t[i].setBackground(on ? solid(ACC, 14) : glass(14, 0x28, 0x10, 0x44));
            }
        }
    }

    Chips chips(LinearLayout parent, String[] names, int sel, IntCb cb, boolean fonts, int topDp) {
        Chips ch = new Chips(names, sel, cb, fonts);
        add(parent, ch.sv, topDp);
        return ch;
    }

    /** Same order as Cfg.FONTS (the lock screen has its own copy of this list). */
    static Typeface fontOf(int i) {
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

    /** Soft colour blobs behind the glass cards. */
    static class Bg extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Bg(android.content.Context ctx) { super(ctx); }

        void blob(Canvas cv, float x, float y, float r, int color) {
            p.setShader(new RadialGradient(x, y, r, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
            cv.drawCircle(x, y, r, p);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), hh = getHeight();
            p.setShader(new LinearGradient(0, 0, w * 0.4f, hh,
                    new int[]{0xFF0A0F26, 0xFF1A1040, 0xFF06262E}, null, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, hh, p);
            blob(cv, w * 0.12f, hh * 0.10f, w * 0.65f, 0x887C5CFF);
            blob(cv, w * 0.95f, hh * 0.32f, w * 0.70f, 0x5500D4FF);
            blob(cv, w * 0.10f, hh * 0.68f, w * 0.80f, 0x55FF4FA3);
            blob(cv, w * 0.90f, hh * 0.95f, w * 0.70f, 0x4435F2B6);
        }
    }

    // ---------- life cycle ----------

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        c = Cfg.read(getContentResolver());
        // every clock slot is always available; a slot shows when it has a time zone and its switch is on
        c.secOn = true;
        c.cnt = X;
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);

        FrameLayout frame = new FrameLayout(this);
        frame.addView(new Bg(this), new FrameLayout.LayoutParams(-1, -1));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        content = vbox();
        sv.addView(content, new ViewGroup.LayoutParams(-1, -2));
        frame.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);

        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        } else {
            frame.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        final int pad = dp(16);
        content.setPadding(pad, pad + dp(24), pad, pad + dp(24));
        frame.setOnApplyWindowInsetsListener((v, ins) -> {
            content.setPadding(pad, pad + ins.getSystemWindowInsetTop(), pad,
                    pad + ins.getSystemWindowInsetBottom() + dp(16));
            return ins;
        });

        buildUi();
        tick.run();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacks(tick);
        h.removeCallbacks(applyRun);
        super.onDestroy();
    }

    // ---------- screen ----------

    void buildUi() {
        upd.clear();
        content.removeAllViews();

        // header
        LinearLayout head = vbox();
        head.addView(label("TZ Mod", 32, TXT, true));
        head.addView(label("Time zones, lock screen clocks and a home widget", 13.5f, TXT2, false));
        statusPill = label("", 13, TXT, true);
        statusPill.setBackground(glass(16, 0x2A, 0x10, 0x4A));
        statusPill.setPadding(dp(14), dp(7), dp(14), dp(7));
        boolean act = isActive();
        SpannableStringBuilder sp = new SpannableStringBuilder("\u25CF  " + (act
                ? "Module active in LSPosed"
                : "Module NOT active: enable it in LSPosed and tick System UI"));
        sp.setSpan(new ForegroundColorSpan(act ? GOOD : BAD), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        statusPill.setText(sp);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2);
        plp.topMargin = dp(10);
        head.addView(statusPill, plp);
        content.addView(head);

        // now
        LinearLayout kNow = card("Now", null);
        nowText = label("", 15, TXT, false);
        add(kNow, nowText, 8);
        upd.add(new Runnable() { public void run() { nowText.setText(nowString()); } });

        // preview
        LinearLayout kPrev = card("Lock screen preview", "Approximate. Use \"Lock screen now\" below to see the real one.");
        previewBox = vbox();
        add(kPrev, previewBox, 12);

        // mode
        LinearLayout kMode = card("Lock screen clock", "What shows on the lock screen");
        final String[] md = {
                "The system clock only. The module draws nothing here (it still applies your time zone).",
                "Only your clocks. The system clock and date are hidden completely; your block stays in a fixed spot.",
                "The system clock stays and your extra clocks appear under it."};
        int mode = c.lkOn ? c.mode : 0;
        chips(kMode, Cfg.MODES, mode, v -> {
            c.mode = v;
            c.lkOn = true;
            modeDesc.setText(md[v]);
            changed();
        }, false, 12);
        modeDesc = label(md[mode], 12.5f, TXT2, false);
        add(kMode, modeDesc, 10);

        // style
        LinearLayout kStyle = card("Clock style", "Digital, analog wall clock, glass cards and more");
        faceHolder = vbox();
        chips(kStyle, Cfg.STYLES, c.style, v -> {
            c.style = v;
            faceHolder.setVisibility(v == 2 ? View.VISIBLE : View.GONE);
            changed();
        }, false, 12);
        add(kStyle, faceHolder, 0);
        faceHolder.addView(label("Wall clock face", 13, TXT2, false));
        chips(faceHolder, Cfg.FACES, c.face, v -> { c.face = v; changed(); }, false, 6);
        faceHolder.setVisibility(c.style == 2 ? View.VISIBLE : View.GONE);
        add(kStyle, label("Alignment", 13, TXT2, false), 14);
        chips(kStyle, Cfg.ALIGNS, c.align, v -> { c.align = v; changed(); }, false, 6);

        // clocks: four slots
        LinearLayout kZ = card("Clocks", "Up to six clocks. Pick a time zone for each one and choose which of them show on the lock screen.");
        add(kZ, label("Clock 1  \u00B7  main", 14, ACC, true), 14);
        swOn = sw(kZ, "Override the main time zone", "Status bar, lock screen, shade and launcher", c.on, v -> {
            c.on = v;
            changed();
        });
        btnTz = button("", false, v -> pick(-1));
        add(kZ, btnTz, 10);
        swShow[0] = sw(kZ, "Show on the lock screen", null, (c.lkMask & 1) != 0, v -> setBit(0, v));
        for (int i = 0; i < X; i++) {
            final int k = i;
            add(kZ, label("Clock " + (i + 2), 14, ACC, true), 18);
            btnX[i] = button("", false, v -> pick(k));
            add(kZ, btnX[i], 8);
            etX[i] = input("Label, e.g. LON");
            etX[i].setText(c.xlbl[i]);
            etX[i].addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int n) {}
                public void onTextChanged(CharSequence s, int a, int b, int n) {}
                public void afterTextChanged(Editable e) {
                    c.xlbl[k] = e.toString().trim();
                    changed();
                }
            });
            add(kZ, etX[i], 8);
            swShow[i + 1] = sw(kZ, "Show on the lock screen", null, (c.lkMask & (2 << i)) != 0, v -> setBit(k + 1, v));
        }
        add(kZ, label("Options", 14, ACC, true), 18);
        sw(kZ, "24-hour format (extra clocks)", null, c.sec24, v -> { c.sec24 = v; changed(); });
        sw(kZ, "Show seconds", "Lock screen and status bar", c.secs, v -> { c.secs = v; changed(); });
        sw(kZ, "Also in the status bar and shade", null, c.sbOn, v -> { c.sbOn = v; changed(); });
        slider(kZ, "Extra clocks in the status bar", 1, X, c.sbCnt, "", v -> { c.sbCnt = v; changed(); });
        updateTzButtons();

        // typography
        LinearLayout kT = card("Size and type", "Everything that controls how big the text is");
        slider(kT, "Time size", Cfg.SIZE_MIN, Cfg.SIZE_MAX, c.size, " dp", v -> { c.size = v; changed(); });
        slider(kT, "Date size (of time size)", Cfg.DPCT_MIN, Cfg.DPCT_MAX, c.dscale, " %", v -> { c.dscale = v; changed(); });
        slider(kT, "City label size (of time size)", Cfg.CPCT_MIN, Cfg.CPCT_MAX, c.cscale, " %", v -> { c.cscale = v; changed(); });
        slider(kT, "Letter spacing", 0, Cfg.LSP_MAX, c.lsp, " /100 em", v -> { c.lsp = v; changed(); });
        slider(kT, "Gap: time to its date", 0, Cfg.GAP_MAX, c.gapIn, " %", v -> { c.gapIn = v; changed(); });
        slider(kT, "Gap: between clocks", 0, Cfg.GAP_MAX, c.gapOut, " %", v -> { c.gapOut = v; changed(); });
        add(kT, label("Font", 13, TXT2, false), 14);
        chips(kT, Cfg.FONTS, c.font, v -> { c.font = v; changed(); }, true, 6);

        // position
        LinearLayout kP = card("Position", "The block has a fixed spot, so it never jumps. Nudge it here.");
        slider(kP, "Horizontal offset", Cfg.OX_MIN, Cfg.OX_MAX, c.ox, " dp", v -> { c.ox = v; changed(); });
        slider(kP, "Vertical offset", Cfg.OY_MIN, Cfg.OY_MAX, c.oy, " dp", v -> { c.oy = v; changed(); });

        // colour
        LinearLayout kC = card("Colour", "Text colour, opacity and shadow");
        colChips = chips(kC, Cfg.COLORS, c.colm, v -> {
            c.colm = v;
            if (v == 2) pickColor();
            changed();
        }, false, 12);
        LinearLayout sws = hbox();
        for (int i = 0; i < SWATCH.length; i++) {
            final int col = SWATCH[i];
            View s = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(col);
            g.setStroke(Math.max(1, dp(1)), 0x88FFFFFF);
            s.setBackground(g);
            s.setOnClickListener(v -> {
                c.color = col;
                c.colm = 2;
                colChips.select(2);
                changed();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(28), dp(28));
            lp.rightMargin = dp(8);
            sws.addView(s, lp);
        }
        HorizontalScrollView swsv = new HorizontalScrollView(this);
        swsv.setHorizontalScrollBarEnabled(false);
        swsv.addView(sws);
        add(kC, swsv, 12);
        add(kC, button("Custom colour (hex)", false, v -> pickColor()), 12);
        slider(kC, "Opacity", Cfg.ALPHA_MIN, Cfg.ALPHA_MAX, c.alpha, " %", v -> { c.alpha = v; changed(); });
        sw(kC, "Text shadow", "Helps on bright wallpapers", c.shadow, v -> { c.shadow = v; changed(); });

        // dates
        LinearLayout kD = card("Date and calendar", null);
        chips(kD, Cfg.CALS, c.cal, v -> { c.cal = v; changed(); }, false, 12);
        sw(kD, "Persian digits", "Use \u06F1\u06F2\u06F3 instead of 123", c.pdig, v -> { c.pdig = v; changed(); });
        sw(kD, "Show the date", null, c.showDate, v -> { c.showDate = v; changed(); });
        sw(kD, "Show the city name", null, c.showCity, v -> { c.showCity = v; changed(); });

        // special features
        LinearLayout kF = card("Special features", "Off by default. Turn on what you like.");
        sw(kF, "Call-time dot", "Green: good time to call, amber: early or late, red: asleep", c.fDot, v -> { c.fDot = v; changed(); });
        sw(kF, "Time difference", "Shows +3:30h and +1d / \u22121d against your main clock", c.fDelta, v -> { c.fDelta = v; changed(); });
        sw(kF, "Daylight-saving heads-up", "Shows DST 3d when a zone's time shifts within two weeks", c.fDst, v -> { c.fDst = v; changed(); });
        sw(kF, "Night dimming", "Clocks fade between 23:00 and 06:00", c.fDim, v -> { c.fDim = v; changed(); });
        sw(kF, "Burn-in guard", "Moves the block a few dp every minute while the screen is dozing", c.fDrift, v -> { c.fDrift = v; changed(); });

        // labels and Persian font
        LinearLayout kL = card("Clock labels", "What is written next to each clock (your own label replaces the city)");
        for (int i = 0; i < Cfg.LABEL_PARTS.length; i++) {
            final int bit = 1 << i;
            sw(kL, Cfg.LABEL_PARTS[i], null, (c.lbl & bit) != 0, v -> {
                c.lbl = v ? (c.lbl | bit) : (c.lbl & ~bit);
                changed();
            });
        }
        LinearLayout kF2 = card("Persian date", "Font and size of the Persian (Shamsi) date");
        chips(kF2, Cfg.PFONTS, c.pfont, v -> { c.pfont = v; updateFaSample(); changed(); }, false, 12);
        slider(kF2, "Persian text size", 70, 140, c.psc, " %", v -> { c.psc = v; updateFaSample(); changed(); });
        faSample = label("", 20, TXT, false);
        add(kF2, faSample, 10);
        updateFaSample();

        // widget
        LinearLayout kW = card("Home screen widget", "A glass widget with your clocks. It ticks by itself and follows these settings.");
        add(kW, label("Look", 13, TXT2, false), 12);
        chips(kW, Cfg.WTHEMES, c.wtheme, v -> { c.wtheme = v; changed(); }, false, 6);
        add(kW, button("Add widget to home screen", true, v -> pinWidget()), 12);

        // actions
        LinearLayout kA = card("Apply", null);
        sw(kA, "Apply changes live", "Every change reaches the lock screen within a second", live, v -> live = v);
        add(kA, button("Apply now", true, v -> save(false, false)), 12);
        add(kA, button("Apply and restart SystemUI", false, v -> save(true, false)), 8);
        add(kA, button("Lock screen now (preview)", false, v -> lockNow()), 8);
        add(kA, button("Restart launcher", false, v -> restartLauncher()), 8);
        add(kA, button("Reset look to default", false, v -> resetLook()), 8);

        // system
        LinearLayout kS = card("System (root)", null);
        add(kS, button("Set as REAL system time zone", false, v -> setSystem()), 12);
        add(kS, button("Turn automatic time zone back on", false, v -> run("settings put global auto_time_zone 1", "Done", false)), 8);

        rebuildPreview();
    }

    /** Sample line under the Persian font settings. */
    void updateFaSample() {
        if (faSample == null) return;
        try {
            if (faTf == null) faTf = Typeface.createFromAsset(getAssets(), "fa_dejavu.ttf");
        } catch (Throwable ignored) {}
        String p = Labels.shamsi(TimeZone.getDefault(), new Date(), true);
        faSample.setText(p == null ? "" : p);
        faSample.setTypeface(c.pfont == 1 && faTf != null ? faTf : Typeface.DEFAULT);
        faSample.setTextSize(20f * c.psc / 100f);
    }

    void updateTzButtons() {
        btnTz.setText(c.tz.isEmpty() ? "Choose main time zone" : c.tz);
        for (int i = 0; i < X; i++)
            btnX[i].setText(c.xtz[i].isEmpty() ? "Choose time zone for clock " + (i + 1) : c.xtz[i]);
    }

    /** Lock screen switch of a clock slot: 0 = main, 1..3 = extra clocks. */
    void setBit(int bit, boolean on) {
        c.lkMask = on ? (c.lkMask | (1 << bit)) : (c.lkMask & ~(1 << bit));
        changed();
    }

    /** Any change: refresh the preview and (live mode) write the settings after a short pause. */
    void changed() {
        rebuildPreview();
        if (live) {
            h.removeCallbacks(applyRun);
            h.postDelayed(applyRun, 450);
        }
    }

    // ---------- times ----------

    static String city(String id) {
        return id.substring(id.lastIndexOf('/') + 1).replace('_', ' ');
    }

    String pd(String s) {
        StringBuilder b = new StringBuilder(s);
        for (int i = 0; i < b.length(); i++) {
            char ch = b.charAt(i);
            if (ch >= '0' && ch <= '9') b.setCharAt(i, (char) ('\u06F0' + (ch - '0')));
        }
        return b.toString();
    }

    String fmt(TimeZone tz, String pattern, Locale loc) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, loc);
        f.setTimeZone(tz);
        String s = f.format(new Date());
        return c.pdig ? pd(s) : s;
    }

    String nowString() {
        SimpleDateFormat f = new SimpleDateFormat("EEE HH:mm:ss", Locale.getDefault());
        StringBuilder s = new StringBuilder("System (" + TimeZone.getDefault().getID() + "): " + f.format(new Date()));
        if (!c.tz.isEmpty()) {
            f.setTimeZone(TimeZone.getTimeZone(c.tz));
            s.append("\nMain (").append(c.tz).append("): ").append(f.format(new Date()));
        }
        for (int i = 0; i < X; i++) {
            if (c.xtz[i].isEmpty()) continue;
            f.setTimeZone(TimeZone.getTimeZone(c.xtz[i]));
            s.append("\nClock ").append(i + 1).append(" (").append(c.xtz[i]).append("): ").append(f.format(new Date()));
        }
        return s.toString();
    }

    // ---------- preview ----------

    ArrayList<String[]> zoneList() {
        ArrayList<String[]> z = new ArrayList<>();
        String mid = c.on && !c.tz.isEmpty() ? c.tz : TimeZone.getDefault().getID();
        Date now = new Date();
        if (c.mode == 1 && (c.lkMask & 1) != 0)
            z.add(new String[]{mid, Labels.make(TimeZone.getTimeZone(mid), "", c.lbl, now)});
        for (int i = 0; i < X; i++) {
            if ((c.lkMask & (2 << i)) == 0 || c.xtz[i].isEmpty()) continue;
            z.add(new String[]{c.xtz[i], Labels.make(TimeZone.getTimeZone(c.xtz[i]), c.xlbl[i], c.lbl, now)});
        }
        return z;
    }

    int grav() {
        return c.align == 1 ? Gravity.CENTER_HORIZONTAL : c.align == 2 ? Gravity.RIGHT : Gravity.LEFT;
    }

    TextView ptext(float sp, int col, Typeface tf, boolean time) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(col);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        t.setSingleLine();
        t.setGravity(grav());
        if (time) {
            t.setFontFeatureSettings("tnum");
            if (c.lsp > 0) t.setLetterSpacing(c.lsp / 100f);
        }
        if (c.shadow) t.setShadowLayer(dp(3), 0, dp(1), 0x99000000);
        return t;
    }

    void rebuildPreview() {
        if (previewBox == null) return;
        previewBox.removeAllViews();
        // keep the "now" updater (first), drop the old preview updaters
        while (upd.size() > 1) upd.remove(upd.size() - 1);
        ArrayList<String[]> z = zoneList();
        if (c.mode == 0 || !c.lkOn) {
            previewBox.addView(label("The system clock is used. The module draws nothing on the lock screen.", 13, TXT2, false));
            return;
        }
        if (z.isEmpty()) {
            previewBox.addView(label("Nothing to show yet. Choose a time zone for a clock and switch it on.", 13, TXT2, false));
            return;
        }
        int n = Math.min(z.size(), 3);
        float sz = Math.max(18f, c.size * 0.55f);
        int col = c.colm == 2 ? c.color : Color.WHITE;
        Typeface tf = fontOf(c.font);
        final boolean vert = c.style == 0 || c.style == 5;
        LinearLayout holder = vert ? vbox() : hbox();
        holder.setGravity(grav());
        for (int i = 0; i < n; i++) {
            View v = pcell(z.get(i)[0], z.get(i)[1], sz, col, tf);
            LinearLayout.LayoutParams lp = vert
                    ? new LinearLayout.LayoutParams(-1, -2)
                    : new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) {
                if (vert) lp.topMargin = dp(Math.max(6, c.gapOut * sz / 100f / 2f));
                else lp.leftMargin = dp(10);
            }
            holder.addView(v, lp);
        }
        holder.setAlpha(c.alpha / 100f);
        previewBox.addView(holder, new LinearLayout.LayoutParams(-1, -2));
        for (Runnable r : upd) r.run();
    }

    View pcell(String id, String name, float sz, int col, Typeface tf) {
        final TimeZone tz = TimeZone.getTimeZone(id);
        final boolean h24 = DateFormat.is24HourFormat(this);
        final boolean secs = c.secs;
        final String tp = (h24 ? "HH" : "hh") + ":mm" + (secs ? ":ss" : "");
        final float dsz = Math.max(11f, sz * c.dscale / 100f);
        final float csz = Math.max(11f, sz * c.cscale / 100f);
        LinearLayout box = vbox();
        final float cr = c.cscale / 100f;
        final String label = name;
        final boolean sd = c.showDate, sc = c.showCity;
        switch (c.style) {
            case 1: {
                final TextView hh = ptext(sz * 1.25f, col, tf, true);
                final TextView mm = ptext(sz * 1.25f, (col & 0x00FFFFFF) | 0xCC000000, tf, true);
                final TextView cd = ptext(csz, col, tf, false);
                final TextView dd = ptext(dsz, (col & 0x00FFFFFF) | 0xC8000000, tf, false);
                box.addView(hh);
                box.addView(mm);
                if (sc) box.addView(cd);
                if (sd) box.addView(dd);
                upd.add(new Runnable() {
                    public void run() {
                        hh.setText(fmt(tz, h24 ? "HH" : "hh", Locale.US));
                        mm.setText(fmt(tz, "mm", Locale.US));
                        cd.setText(label);
                        dd.setText(fmt(tz, "EEE, MMM d", Locale.getDefault()));
                    }
                });
                break;
            }
            case 2: {
                final WallClockView wv = new WallClockView(this);
                wv.setFace(c.face);
                wv.setFont(tf);
                wv.setColor(col);
                int dia = dp(Math.min(120f, c.size * 1.9f));
                box.addView(wv, new LinearLayout.LayoutParams(dia, dia));
                final TextView cd = ptext(csz, col, tf, false);
                cd.setGravity(Gravity.CENTER_HORIZONTAL);
                final TextView dd = ptext(dsz, (col & 0x00FFFFFF) | 0xC8000000, tf, false);
                dd.setGravity(Gravity.CENTER_HORIZONTAL);
                if (sc) add(box, cd, 4);
                if (sd) box.addView(dd);
                upd.add(new Runnable() {
                    public void run() {
                        Calendar cal = Calendar.getInstance(tz);
                        wv.set(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), secs ? cal.get(Calendar.SECOND) : -1);
                        cd.setText(label);
                        dd.setText(fmt(tz, "EEE, MMM d", Locale.getDefault()));
                    }
                });
                break;
            }
            case 3: {
                final TextView cd = ptext(csz, col, tf, false);
                final TextView tt = ptext(Math.min(sz, 30f), col, tf, true);
                final TextView dd = ptext(dsz, (col & 0x00FFFFFF) | 0xC8000000, tf, false);
                if (sc) box.addView(cd);
                box.addView(tt);
                if (sd) box.addView(dd);
                box.setBackground(new LayerDrawable(new Drawable[]{solid(0x40000000, 22), glass(22, 0x38, 0x0D, 0x59)}));
                box.setPadding(dp(16), dp(14), dp(16), dp(14));
                upd.add(new Runnable() {
                    public void run() {
                        cd.setText(label);
                        tt.setText(fmt(tz, tp, Locale.US));
                        dd.setText(fmt(tz, "EEE, MMM d", Locale.getDefault()));
                    }
                });
                break;
            }
            case 5: {
                final TextView tt = ptext(Math.min(sz, 26f), col, tf, true);
                tt.setGravity(Gravity.LEFT);
                final TextView cd = ptext(csz, col, tf, false);
                cd.setGravity(Gravity.LEFT);
                final TextView dd = ptext(dsz, (col & 0x00FFFFFF) | 0xC8000000, tf, false);
                dd.setGravity(Gravity.LEFT);
                LinearLayout info = vbox();
                if (sc) info.addView(cd);
                if (sd) info.addView(dd);
                View sep = new View(this);
                sep.setBackgroundColor((col & 0x00FFFFFF) | 0x55000000);
                LinearLayout row = hbox();
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(tt);
                LinearLayout.LayoutParams sp5 = new LinearLayout.LayoutParams(Math.max(1, dp(1)), dp(30));
                sp5.leftMargin = dp(10);
                sp5.rightMargin = dp(10);
                row.addView(sep, sp5);
                row.addView(info);
                box.addView(row);
                box.setBackground(new LayerDrawable(new Drawable[]{solid(0x40000000, 16), glass(16, 0x38, 0x0D, 0x59)}));
                box.setPadding(dp(14), dp(8), dp(14), dp(8));
                upd.add(new Runnable() {
                    public void run() {
                        tt.setText(fmt(tz, tp, Locale.US));
                        cd.setText(label);
                        dd.setText(fmt(tz, "EEE, MMM d", Locale.getDefault()));
                    }
                });
                break;
            }
            case 4: {
                final TextView cd = ptext(csz, col, tf, false);
                cd.setGravity(Gravity.CENTER_HORIZONTAL);
                final TextView tt = ptext(Math.min(sz * 0.85f, 24f), col, tf, true);
                tt.setGravity(Gravity.CENTER_HORIZONTAL);
                if (sc) box.addView(cd);
                box.addView(tt);
                box.setPadding(dp(8), 0, dp(8), 0);
                upd.add(new Runnable() {
                    public void run() {
                        cd.setText(label);
                        tt.setText(fmt(tz, tp, Locale.US));
                    }
                });
                break;
            }
            default: {
                final TextView tt = ptext(sz, col, tf, true);
                final TextView dd = ptext(dsz, (col & 0x00FFFFFF) | 0xC8000000, tf, false);
                box.addView(tt);
                if (sd) box.addView(dd);
                upd.add(new Runnable() {
                    public void run() {
                        SpannableStringBuilder b = new SpannableStringBuilder(fmt(tz, tp, Locale.US));
                        if (sc) {
                            b.append("  ");
                            int s0 = b.length();
                            b.append(label);
                            b.setSpan(new RelativeSizeSpan(cr), s0, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        }
                        tt.setText(b);
                        dd.setText(fmt(tz, "EEE, MMM d", Locale.getDefault()));
                    }
                });
                break;
            }
        }
        return box;
    }

    // ---------- dialogs ----------

    void pickColor() {
        final EditText et = input("#RRGGBB");
        et.setText(String.format("#%06X", c.color & 0xFFFFFF));
        et.setTextColor(0xFF000000);
        et.setBackground(null);
        LinearLayout w = vbox();
        w.setPadding(dp(20), dp(8), dp(20), 0);
        w.addView(et);
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Custom colour")
                .setView(w)
                .setPositiveButton("OK", (dlg, which) -> {
                    try {
                        int v = Color.parseColor(et.getText().toString().trim());
                        c.color = 0xFF000000 | v;
                        c.colm = 2;
                        if (colChips != null) colChips.select(2);
                        changed();
                    } catch (Exception e) {
                        toast("Not a valid colour");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** which: -1 = main time zone, 0.. = extra clock. */
    void pick(final int which) {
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
        AlertDialog.Builder bld = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Time zone").setView(box);
        if (which >= 0) {
            bld.setNeutralButton("Clear", (dlg, w2) -> {
                c.xtz[which] = "";
                updateTzButtons();
                changed();
            });
        }
        final AlertDialog d = bld.create();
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
            String zone = shown.get(pos);
            if (which < 0) {
                c.tz = zone;
                c.on = true;
                swOn.setChecked(true);
                swShow[0].setChecked(true);
                c.lkMask |= 1;
            } else {
                c.xtz[which] = zone;
                swShow[which + 1].setChecked(true);
                c.lkMask |= 2 << which;
            }
            d.dismiss();
            updateTzButtons();
            changed();
        });
        d.show();
    }

    void pinWidget() {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(this);
            ComponentName cn = new ComponentName(this, ClockWidget.class);
            if (Build.VERSION.SDK_INT >= 26 && m.isRequestPinAppWidgetSupported()) {
                m.requestPinAppWidget(cn, null, null);
                toast("Confirm adding the widget");
            } else {
                toast("Long-press the home screen, open Widgets and pick TZ Mod clocks");
            }
        } catch (Throwable t) {
            toast("Long-press the home screen, open Widgets and pick TZ Mod clocks");
        }
    }

    void resetLook() {
        c.style = 0;
        c.face = 0;
        c.size = Cfg.SIZE_DEF;
        c.dscale = Cfg.DPCT_DEF;
        c.cscale = Cfg.CPCT_DEF;
        c.lsp = 0;
        c.gapIn = Cfg.GIN_DEF;
        c.gapOut = Cfg.GOUT_DEF;
        c.font = 0;
        c.align = 0;
        c.ox = 0;
        c.oy = 0;
        c.colm = 0;
        c.color = 0xFFFFFFFF;
        c.alpha = Cfg.ALPHA_MAX;
        c.shadow = false;
        buildUi();
        changed();
    }

    // ---------- root ----------

    String q(String s) { return "'" + s.replace("'", "'\\''") + "'"; }

    void put(StringBuilder b, String k, String v) {
        b.append("settings put global ").append(k).append(' ').append(q(v)).append(';');
    }

    void run(final String cmd, final String ok, final boolean silent) {
        new Thread(() -> {
            boolean good = false;
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
                good = p.waitFor() == 0;
            } catch (Exception ignored) {}
            final boolean g = good;
            runOnUiThread(() -> {
                if (g) ClockWidget.refreshAll(this);
                if (!g) {
                    if (!silent || !rootWarned) toast("Root command failed (grant su to TZ Mod)");
                    rootWarned = true;
                } else if (!silent) {
                    toast(ok);
                }
            });
        }).start();
    }

    void save(boolean restart, boolean silent) { save(restart, silent, null); }

    /** after: an extra root command that runs once the settings are written (may be null). */
    void save(boolean restart, boolean silent, String after) {
        if (c.on && c.tz.isEmpty()) {
            if (!silent) toast("Choose a main time zone first");
            return;
        }
        StringBuilder b = new StringBuilder();
        put(b, Cfg.K_ON, c.on ? "1" : "0");
        put(b, Cfg.K_TZ, c.tz.isEmpty() ? "-" : c.tz);
        put(b, Cfg.K_SON, "1");
        put(b, Cfg.K_S24, c.sec24 ? "1" : "0");
        put(b, Cfg.K_SB, c.sbOn ? "1" : "0");
        put(b, Cfg.K_LK, "1");
        put(b, Cfg.K_SECS, c.secs ? "1" : "0");
        put(b, Cfg.K_CNT, String.valueOf(X));
        put(b, Cfg.K_LKMASK, String.valueOf(c.lkMask));
        put(b, Cfg.K_SBCNT, String.valueOf(c.sbCnt));
        for (int i = 0; i < X; i++) {
            put(b, Cfg.kTz(i), c.xtz[i].isEmpty() ? "-" : c.xtz[i]);
            put(b, Cfg.kLbl(i), c.xlbl[i].isEmpty() ? "-" : c.xlbl[i]);
        }
        put(b, Cfg.K_SIZE, String.valueOf(c.size));
        put(b, Cfg.K_GIN, String.valueOf(c.gapIn));
        put(b, Cfg.K_GOUT, String.valueOf(c.gapOut));
        put(b, Cfg.K_FONT, String.valueOf(c.font));
        put(b, Cfg.K_ALIGN, String.valueOf(c.align));
        put(b, Cfg.K_OX, Cfg.enc(c.ox));
        put(b, Cfg.K_OY, Cfg.enc(c.oy));
        put(b, Cfg.K_MODE, String.valueOf(c.lkOn ? c.mode : 0));
        put(b, Cfg.K_STYLE, String.valueOf(c.style));
        put(b, Cfg.K_FACE, String.valueOf(c.face));
        put(b, Cfg.K_DPCT, String.valueOf(c.dscale));
        put(b, Cfg.K_CPCT, String.valueOf(c.cscale));
        put(b, Cfg.K_LSP, String.valueOf(c.lsp));
        put(b, Cfg.K_COLM, String.valueOf(c.colm));
        put(b, Cfg.K_COLOR, Cfg.encColor(c.color));
        put(b, Cfg.K_ALPHA, String.valueOf(c.alpha));
        put(b, Cfg.K_SHADOW, c.shadow ? "1" : "0");
        put(b, Cfg.K_CAL, String.valueOf(c.cal));
        put(b, Cfg.K_PDIG, c.pdig ? "1" : "0");
        put(b, Cfg.K_SDATE, c.showDate ? "1" : "0");
        put(b, Cfg.K_SCITY, c.showCity ? "1" : "0");
        put(b, Cfg.K_LBL, String.valueOf(c.lbl));
        put(b, Cfg.K_PFONT, String.valueOf(c.pfont));
        put(b, Cfg.K_PSC, String.valueOf(c.psc));
        put(b, Cfg.K_WTHEME, String.valueOf(c.wtheme));
        put(b, Cfg.K_FDOT, c.fDot ? "1" : "0");
        put(b, Cfg.K_FDELTA, c.fDelta ? "1" : "0");
        put(b, Cfg.K_FDST, c.fDst ? "1" : "0");
        put(b, Cfg.K_FDIM, c.fDim ? "1" : "0");
        put(b, Cfg.K_FDRIFT, c.fDrift ? "1" : "0");
        // the system status bar clock shows seconds too
        b.append("settings put secure clock_seconds ").append(c.secs ? "1" : "0").append(';');
        if (after != null) b.append(after).append(';');
        if (restart) b.append("kill $(pidof com.android.systemui)");
        run(b.toString(), after != null ? "Screen locked. Press the power button to see it"
                : restart ? "Saved, SystemUI restarting" : "Saved", silent);
    }

    void lockNow() {
        h.removeCallbacks(applyRun);
        save(false, false, "input keyevent 26");
    }

    void restartLauncher() {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo ri = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        if (ri == null) { toast("Launcher not found"); return; }
        run("am force-stop " + ri.activityInfo.packageName, "Launcher restarted", false);
    }

    void setSystem() {
        if (c.tz.isEmpty()) { toast("Choose a main time zone first"); return; }
        run("settings put global auto_time_zone 0; service call alarm 3 s16 " + q(c.tz)
                + "; setprop persist.sys.timezone " + q(c.tz), "System time zone set", false);
    }
}
