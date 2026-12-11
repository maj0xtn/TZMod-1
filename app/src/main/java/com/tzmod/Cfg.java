package com.tzmod;

import android.content.ContentResolver;
import android.provider.Settings;
import java.util.Arrays;
import java.util.TimeZone;

/** Config lives in Settings.Global so every hooked process can read it. */
public class Cfg {
    /** Extra clocks besides the main one (main + 5 = 6 clocks in total). */
    public static final int MAX_EXTRA = 5;

    // ---- old keys (kept, so old settings survive) ----
    public static final String K_ON = "tzmod_on", K_TZ = "tzmod_tz", K_SON = "tzmod_sec_on",
            K_S24 = "tzmod_sec_24", K_SB = "tzmod_sec_sb", K_LK = "tzmod_sec_lk",
            K_CNT = "tzmod_cnt", K_SBCNT = "tzmod_sb_cnt", K_SECS = "tzmod_secs",
            K_SIZE = "tzmod_lock_size", K_GIN = "tzmod_gap_in", K_GOUT = "tzmod_gap_out",
            K_FONT = "tzmod_font", K_ALIGN = "tzmod_align", K_OX = "tzmod_ox", K_OY = "tzmod_oy";

    // ---- new keys (v1.1) ----
    /** Lock screen: 0 system clock only, 1 my clocks only, 2 system clock + my extra clocks. */
    public static final String K_MODE = "tzmod_lk_mode";
    public static final String K_STYLE = "tzmod_style", K_FACE = "tzmod_face";
    public static final String K_DPCT = "tzmod_date_pct", K_CPCT = "tzmod_city_pct", K_LSP = "tzmod_lsp";
    public static final String K_COLM = "tzmod_colm", K_COLOR = "tzmod_color", K_ALPHA = "tzmod_alpha",
            K_SHADOW = "tzmod_shadow";
    public static final String K_CAL = "tzmod_cal", K_PDIG = "tzmod_pdig",
            K_SDATE = "tzmod_show_date", K_SCITY = "tzmod_show_city";
    /** Which clocks show on the lock screen: bit 0 = main clock, bits 1..MAX_EXTRA = the extra clocks. */
    public static final String K_LKMASK = "tzmod_lk_mask";
    /** Clock label parts (bit mask, see Labels), Persian date font / size, home widget theme. */
    public static final String K_LBL = "tzmod_lbl", K_PFONT = "tzmod_pfont", K_PSC = "tzmod_psc",
            K_WTHEME = "tzmod_wtheme";
    public static final String K_FDOT = "tzmod_f_dot", K_FDELTA = "tzmod_f_delta", K_FDST = "tzmod_f_dst",
            K_FDIM = "tzmod_f_dim", K_FDRIFT = "tzmod_f_drift";

    /** Extra clock i (0-based). Clock 0 keeps the old key names so old settings survive. */
    public static String kTz(int i) { return i == 0 ? "tzmod_sec_tz" : "tzmod_z" + (i + 1) + "_tz"; }
    public static String kLbl(int i) { return i == 0 ? "tzmod_sec_label" : "tzmod_z" + (i + 1) + "_label"; }

    /** Font names; the order must match Lock.font(). */
    public static final String[] FONTS = {"Default (medium)", "Light", "Thin", "Regular", "Black",
            "Condensed", "Serif", "Monospace", "Casual", "Cursive", "Bold"};
    public static final String[] ALIGNS = {"Left", "Center", "Right"};
    public static final String[] MODES = {"System clock only", "My clocks only", "System clock + my clocks"};
    public static final String[] STYLES = {"Digital", "Stacked", "Wall clock", "Glass cards", "World bar", "Table"};
    public static final String[] FACES = {"Classic", "Minimal", "Modern"};
    public static final String[] CALS = {"Gregorian", "Shamsi (Persian)", "Both", "Auto (Shamsi for Tehran)"};
    public static final String[] LABEL_PARTS = {"Flag", "City (or your own label)", "Country",
            "Abbreviation (EST)", "UTC offset (UTC+3:30)"};
    public static final String[] PFONTS = {"System font", "DejaVu Sans (bundled)"};
    public static final String[] WTHEMES = {"Glass grid", "Table", "Classic list", "Chips"};
    public static final String[] COLORS = {"System theme", "White", "Custom"};

    public static final int SIZE_DEF = 46, SIZE_MIN = 24, SIZE_MAX = 80;
    public static final int GIN_DEF = 14, GOUT_DEF = 38, GAP_MAX = 80;
    public static final int OX_MIN = -150, OX_MAX = 150, OY_MIN = -200, OY_MAX = 400;
    public static final int DPCT_DEF = 38, DPCT_MIN = 20, DPCT_MAX = 60;
    public static final int CPCT_DEF = 38, CPCT_MIN = 20, CPCT_MAX = 80;
    /** Letter spacing in hundredths of an em. */
    public static final int LSP_MAX = 30;
    public static final int ALPHA_MIN = 20, ALPHA_MAX = 100;
    /** Negative numbers are stored with this bias (settings tool dislikes a leading '-'). */
    static final int BIAS = 1000;

    public boolean on, secOn, sec24 = true, secs;
    /** Where the extra clocks are shown. */
    public boolean sbOn = true, lkOn = true;
    /** Number of extra clocks on the lock screen (0..MAX_EXTRA) / in the status bar. */
    public int cnt = 1, sbCnt = 1;
    /** Lock screen: time size (dp), gaps (percent of the size), font, alignment, offsets (dp). */
    public int size = SIZE_DEF, gapIn = GIN_DEF, gapOut = GOUT_DEF;
    public int font = 0, align = 0, ox = 0, oy = 0;

    // new
    public int mode = 1, style = 0, face = 0;
    /** Per-clock lock screen switches (see K_LKMASK). */
    public int lkMask = 1;
    public int dscale = DPCT_DEF, cscale = CPCT_DEF, lsp = 0;
    public int colm = 0, color = 0xFFFFFFFF, alpha = ALPHA_MAX;
    public boolean shadow, pdig, showDate = true, showCity = true;
    /** 0 Gregorian, 1 Shamsi, 2 both, 3 auto (Shamsi added only for Tehran, the old behaviour). */
    public int cal = 3;
    /** Label parts next to each clock (default: the city only, as before). */
    public int lbl = Labels.LB_CITY;
    /** Persian date: font (0 system, 1 bundled DejaVu) and text size in percent. */
    public int pfont = 1, psc = 100;
    /** Home widget look, see WTHEMES. */
    public int wtheme = 0;
    /** Special features. */
    public boolean fDot, fDelta, fDst, fDim, fDrift;

    public String tz = "";
    public String[] xtz = new String[MAX_EXTRA];
    public String[] xlbl = new String[MAX_EXTRA];

    public Cfg() {
        Arrays.fill(xtz, "");
        Arrays.fill(xlbl, "");
    }

    static String get(ContentResolver r, String k, String d) {
        try {
            String v = Settings.Global.getString(r, k);
            return v == null ? d : v;
        } catch (Throwable t) {
            return d;
        }
    }

    static int num(String s, int def, int min, int max) {
        try {
            int v = Integer.parseInt(s.trim());
            return Math.max(min, Math.min(max, v));
        } catch (Throwable t) {
            return def;
        }
    }

    static boolean flag(ContentResolver r, String k, boolean def) {
        String v = get(r, k, def ? "1" : "0");
        return "1".equals(v);
    }

    /** Value to store for a possibly negative number. */
    public static String enc(int v) { return String.valueOf(v + BIAS); }

    static int dec(String s, int def, int min, int max) {
        return num(s, def + BIAS, min + BIAS, max + BIAS) - BIAS;
    }

    /** ARGB colour stored as an unsigned decimal (no leading '-'). */
    public static String encColor(int argb) { return String.valueOf(argb & 0xFFFFFFFFL); }

    static int decColor(String s, int def) {
        try {
            return (int) Long.parseLong(s.trim());
        } catch (Throwable t) {
            return def;
        }
    }

    public static Cfg read(ContentResolver r) {
        Cfg c = new Cfg();
        c.on = "1".equals(get(r, K_ON, "0"));
        c.tz = get(r, K_TZ, "");
        c.secOn = "1".equals(get(r, K_SON, "0"));
        c.sec24 = !"0".equals(get(r, K_S24, "1"));
        c.secs = "1".equals(get(r, K_SECS, "0"));
        c.sbOn = !"0".equals(get(r, K_SB, "1"));
        c.lkOn = !"0".equals(get(r, K_LK, "1"));
        c.cnt = num(get(r, K_CNT, "1"), 1, 0, MAX_EXTRA);
        c.sbCnt = num(get(r, K_SBCNT, "1"), 1, 1, MAX_EXTRA);
        c.size = num(get(r, K_SIZE, "" + SIZE_DEF), SIZE_DEF, SIZE_MIN, SIZE_MAX);
        c.gapIn = num(get(r, K_GIN, "" + GIN_DEF), GIN_DEF, 0, GAP_MAX);
        c.gapOut = num(get(r, K_GOUT, "" + GOUT_DEF), GOUT_DEF, 0, GAP_MAX);
        c.font = num(get(r, K_FONT, "0"), 0, 0, FONTS.length - 1);
        c.align = num(get(r, K_ALIGN, "0"), 0, 0, ALIGNS.length - 1);
        c.ox = dec(get(r, K_OX, enc(0)), 0, OX_MIN, OX_MAX);
        c.oy = dec(get(r, K_OY, enc(0)), 0, OY_MIN, OY_MAX);

        // lock screen mode: when never set, keep the old behaviour (my clocks only if extra clocks were on)
        String m = get(r, K_MODE, "");
        c.mode = m.isEmpty() ? (c.secOn ? 1 : 0) : num(m, 1, 0, MODES.length - 1);
        // which clocks show: when never set, derive it from the old settings (main + the first `cnt` extras)
        String lm = get(r, K_LKMASK, "");
        if (lm.isEmpty()) {
            int mk = 1;
            if (c.secOn) for (int i = 0; i < c.cnt && i < MAX_EXTRA; i++) mk |= 2 << i;
            c.lkMask = mk;
        } else {
            c.lkMask = num(lm, 1, 0, (1 << (MAX_EXTRA + 1)) - 1);
        }
        c.style = num(get(r, K_STYLE, "0"), 0, 0, STYLES.length - 1);
        c.face = num(get(r, K_FACE, "0"), 0, 0, FACES.length - 1);
        c.dscale = num(get(r, K_DPCT, "" + DPCT_DEF), DPCT_DEF, DPCT_MIN, DPCT_MAX);
        c.cscale = num(get(r, K_CPCT, "" + CPCT_DEF), CPCT_DEF, CPCT_MIN, CPCT_MAX);
        c.lsp = num(get(r, K_LSP, "0"), 0, 0, LSP_MAX);
        c.colm = num(get(r, K_COLM, "0"), 0, 0, COLORS.length - 1);
        c.color = decColor(get(r, K_COLOR, encColor(0xFFFFFFFF)), 0xFFFFFFFF);
        c.alpha = num(get(r, K_ALPHA, "" + ALPHA_MAX), ALPHA_MAX, ALPHA_MIN, ALPHA_MAX);
        c.shadow = flag(r, K_SHADOW, false);
        c.cal = num(get(r, K_CAL, "3"), 3, 0, CALS.length - 1);
        c.pdig = flag(r, K_PDIG, false);
        c.showDate = flag(r, K_SDATE, true);
        c.showCity = flag(r, K_SCITY, true);
        c.lbl = num(get(r, K_LBL, "" + Labels.LB_CITY), Labels.LB_CITY, 0, 31);
        c.pfont = num(get(r, K_PFONT, "1"), 1, 0, PFONTS.length - 1);
        c.psc = num(get(r, K_PSC, "100"), 100, 70, 140);
        c.wtheme = num(get(r, K_WTHEME, "0"), 0, 0, WTHEMES.length - 1);
        c.fDot = flag(r, K_FDOT, false);
        c.fDelta = flag(r, K_FDELTA, false);
        c.fDst = flag(r, K_FDST, false);
        c.fDim = flag(r, K_FDIM, false);
        c.fDrift = flag(r, K_FDRIFT, false);

        if (!valid(c.tz)) c.tz = "";
        for (int i = 0; i < MAX_EXTRA; i++) {
            String z = get(r, kTz(i), "");
            c.xtz[i] = valid(z) ? z : "";
            String l = get(r, kLbl(i), "");
            c.xlbl[i] = "-".equals(l) ? "" : l;
        }
        return c;
    }

    public static boolean valid(String id) {
        if (id == null || id.isEmpty()) return false;
        return id.matches("GMT[+-]\\d{1,2}(:\\d{2})?")
                || Arrays.asList(TimeZone.getAvailableIDs()).contains(id);
    }
}
