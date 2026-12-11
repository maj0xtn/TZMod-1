package com.tzmod;

import android.graphics.Typeface;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Clock labels made of several parts (flag, city, country, abbreviation, UTC offset). No Xposed here. */
public class Labels {
    public static final int LB_FLAG = 1, LB_CITY = 2, LB_COUNTRY = 4, LB_ABBR = 8, LB_OFFSET = 16;

    /** Persian font shipped inside the module (set by whoever loads it). */
    public static Typeface faBundled;

    public static String city(String id) {
        return id.substring(id.lastIndexOf('/') + 1).replace('_', ' ');
    }

    /** Two-letter country code of a zone id, or null (e.g. for GMT+3:30). */
    static String region(String id) {
        try {
            String r = android.icu.util.TimeZone.getRegion(id);
            return r != null && r.length() == 2 && Character.isLetter(r.charAt(0)) ? r : null;
        } catch (Throwable t) {
            return null;
        }
    }

    static String flag(String id) {
        String r = region(id);
        if (r == null) return null;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 2; i++) b.appendCodePoint(0x1F1E6 + (Character.toUpperCase(r.charAt(i)) - 'A'));
        return b.toString();
    }

    static String country(String id) {
        String r = region(id);
        return r == null ? "" : new Locale("", r).getDisplayCountry(Locale.getDefault());
    }

    static String abbr(TimeZone z, Date now) {
        return z.getDisplayName(z.inDaylightTime(now), TimeZone.SHORT, Locale.ENGLISH);
    }

    static String offset(TimeZone z, Date now) {
        int m = z.getOffset(now.getTime()) / 60000;
        int a = Math.abs(m);
        return "UTC" + (m < 0 ? "-" : "+") + (a / 60)
                + (a % 60 == 0 ? "" : ":" + (a % 60 < 10 ? "0" : "") + (a % 60));
    }

    /** Label made of the parts chosen in bits. A custom label replaces the city. */
    public static String make(TimeZone z, String custom, int bits, Date now) {
        String id = z.getID();
        StringBuilder b = new StringBuilder();
        boolean afterFlag = false;
        if ((bits & LB_FLAG) != 0) {
            String fl = flag(id);
            if (fl != null) { b.append(fl); afterFlag = true; }
        }
        String[] parts = {
                !custom.isEmpty() ? custom : ((bits & LB_CITY) != 0 ? city(id) : ""),
                (bits & LB_COUNTRY) != 0 ? country(id) : "",
                (bits & LB_ABBR) != 0 ? abbr(z, now) : "",
                (bits & LB_OFFSET) != 0 ? offset(z, now) : ""};
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (b.length() > 0) b.append(afterFlag ? " " : "  ·  ");
            afterFlag = false;
            b.append(p);
        }
        if (b.length() == 0) b.append(!custom.isEmpty() ? custom : city(id));
        return b.toString();
    }

    /** Latin digits -> Persian digits. */
    public static String pd(String s) {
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

    /** Persian (Shamsi) date such as "17 Azar" in Persian letters, or null if ICU fails. */
    public static String shamsi(TimeZone z, Date now, boolean dow) {
        try {
            android.icu.text.SimpleDateFormat f = new android.icu.text.SimpleDateFormat(
                    dow ? "EEE d MMMM" : "d MMMM", new android.icu.util.ULocale("fa_IR@calendar=persian"));
            f.setTimeZone(android.icu.util.TimeZone.getTimeZone(z.getID()));
            return f.format(now);
        } catch (Throwable t) {
            return null;
        }
    }
}
