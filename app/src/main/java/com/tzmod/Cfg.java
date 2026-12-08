package com.tzmod;

import android.content.ContentResolver;
import android.provider.Settings;
import java.util.Arrays;
import java.util.TimeZone;

/** Config lives in Settings.Global so every hooked process can read it. */
public class Cfg {
    public static final String K_ON = "tzmod_on", K_TZ = "tzmod_tz", K_SON = "tzmod_sec_on",
            K_STZ = "tzmod_sec_tz", K_SLBL = "tzmod_sec_label", K_S24 = "tzmod_sec_24",
            K_SB = "tzmod_sec_sb", K_LK = "tzmod_sec_lk",
            K_SIZE = "tzmod_lock_size", K_GIN = "tzmod_gap_in", K_GOUT = "tzmod_gap_out";

    public static final int SIZE_DEF = 46, SIZE_MIN = 24, SIZE_MAX = 80;
    public static final int GIN_DEF = 14, GOUT_DEF = 38, GAP_MAX = 80;

    public boolean on, secOn, sec24 = true;
    /** Where the second clock is shown. */
    public boolean sbOn = true, lkOn = true;
    /** Lock screen: time size (dp), gap time->date and date->next time (percent of the size). */
    public int size = SIZE_DEF, gapIn = GIN_DEF, gapOut = GOUT_DEF;
    public String tz = "", secTz = "", secLabel = "";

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

    public static Cfg read(ContentResolver r) {
        Cfg c = new Cfg();
        c.on = "1".equals(get(r, K_ON, "0"));
        c.tz = get(r, K_TZ, "");
        c.secOn = "1".equals(get(r, K_SON, "0"));
        c.secTz = get(r, K_STZ, "");
        String l = get(r, K_SLBL, "");
        c.secLabel = "-".equals(l) ? "" : l;
        c.sec24 = !"0".equals(get(r, K_S24, "1"));
        c.sbOn = !"0".equals(get(r, K_SB, "1"));
        c.lkOn = !"0".equals(get(r, K_LK, "1"));
        c.size = num(get(r, K_SIZE, "" + SIZE_DEF), SIZE_DEF, SIZE_MIN, SIZE_MAX);
        c.gapIn = num(get(r, K_GIN, "" + GIN_DEF), GIN_DEF, 0, GAP_MAX);
        c.gapOut = num(get(r, K_GOUT, "" + GOUT_DEF), GOUT_DEF, 0, GAP_MAX);
        if (!valid(c.tz)) c.tz = "";
        if (!valid(c.secTz)) c.secTz = "";
        return c;
    }

    public static boolean valid(String id) {
        if (id == null || id.isEmpty()) return false;
        return id.matches("GMT[+-]\\d{1,2}(:\\d{2})?")
                || Arrays.asList(TimeZone.getAvailableIDs()).contains(id);
    }
}
