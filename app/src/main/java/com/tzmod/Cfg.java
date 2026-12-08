package com.tzmod;

import android.content.ContentResolver;
import android.provider.Settings;
import java.util.Arrays;
import java.util.TimeZone;

/** Config lives in Settings.Global so every hooked process can read it. */
public class Cfg {
    /** Extra clocks besides the main one (main + 3 = 4 clocks in total). */
    public static final int MAX_EXTRA = 3;

    public static final String K_ON = "tzmod_on", K_TZ = "tzmod_tz", K_SON = "tzmod_sec_on",
            K_S24 = "tzmod_sec_24", K_SB = "tzmod_sec_sb", K_LK = "tzmod_sec_lk",
            K_CNT = "tzmod_cnt", K_SBCNT = "tzmod_sb_cnt", K_SECS = "tzmod_secs",
            K_SIZE = "tzmod_lock_size", K_GIN = "tzmod_gap_in", K_GOUT = "tzmod_gap_out",
            K_FONT = "tzmod_font", K_ALIGN = "tzmod_align", K_OX = "tzmod_ox", K_OY = "tzmod_oy";

    /** Extra clock i (0-based). Clock 0 keeps the old key names so old settings survive. */
    public static String kTz(int i) { return i == 0 ? "tzmod_sec_tz" : "tzmod_z" + (i + 1) + "_tz"; }
    public static String kLbl(int i) { return i == 0 ? "tzmod_sec_label" : "tzmod_z" + (i + 1) + "_label"; }

    /** Font names; the order must match Lock.font(). */
    public static final String[] FONTS = {"Default (medium)", "Light", "Thin", "Regular", "Black",
            "Condensed", "Serif", "Monospace", "Casual", "Cursive", "Bold"};
    public static final String[] ALIGNS = {"Left", "Center", "Right"};

    public static final int SIZE_DEF = 46, SIZE_MIN = 24, SIZE_MAX = 80;
    public static final int GIN_DEF = 14, GOUT_DEF = 38, GAP_MAX = 80;
    public static final int OX_MIN = -150, OX_MAX = 150, OY_MIN = -200, OY_MAX = 400;
    /** Negative numbers are stored with this bias (settings tool dislikes a leading '-'). */
    static final int BIAS = 1000;

    public boolean on, secOn, sec24 = true, secs;
    /** Where the extra clocks are shown. */
    public boolean sbOn = true, lkOn = true;
    /** Number of extra clocks on the lock screen / in the status bar. */
    public int cnt = 1, sbCnt = 1;
    /** Lock screen: time size (dp), gaps (percent of the size), font, alignment, offsets (dp). */
    public int size = SIZE_DEF, gapIn = GIN_DEF, gapOut = GOUT_DEF;
    public int font = 0, align = 0, ox = 0, oy = 0;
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

    /** Value to store for a possibly negative number. */
    public static String enc(int v) { return String.valueOf(v + BIAS); }

    static int dec(String s, int def, int min, int max) {
        return num(s, def + BIAS, min + BIAS, max + BIAS) - BIAS;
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
        c.cnt = num(get(r, K_CNT, "1"), 1, 1, MAX_EXTRA);
        c.sbCnt = num(get(r, K_SBCNT, "1"), 1, 1, MAX_EXTRA);
        c.size = num(get(r, K_SIZE, "" + SIZE_DEF), SIZE_DEF, SIZE_MIN, SIZE_MAX);
        c.gapIn = num(get(r, K_GIN, "" + GIN_DEF), GIN_DEF, 0, GAP_MAX);
        c.gapOut = num(get(r, K_GOUT, "" + GOUT_DEF), GOUT_DEF, 0, GAP_MAX);
        c.font = num(get(r, K_FONT, "0"), 0, 0, FONTS.length - 1);
        c.align = num(get(r, K_ALIGN, "0"), 0, 0, ALIGNS.length - 1);
        c.ox = dec(get(r, K_OX, enc(0)), 0, OX_MIN, OX_MAX);
        c.oy = dec(get(r, K_OY, enc(0)), 0, OY_MIN, OY_MAX);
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
