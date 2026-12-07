package com.tzmod;

import android.content.ContentResolver;
import android.provider.Settings;
import java.util.Arrays;
import java.util.TimeZone;

/** Config lives in Settings.Global so every hooked process can read it. */
public class Cfg {
    public static final String K_ON = "tzmod_on", K_TZ = "tzmod_tz", K_SON = "tzmod_sec_on",
            K_STZ = "tzmod_sec_tz", K_SLBL = "tzmod_sec_label", K_S24 = "tzmod_sec_24";

    public boolean on, secOn, sec24 = true;
    public String tz = "", secTz = "", secLabel = "";

    static String get(ContentResolver r, String k, String d) {
        try {
            String v = Settings.Global.getString(r, k);
            return v == null ? d : v;
        } catch (Throwable t) {
            return d;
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
