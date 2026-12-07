package com.tzmod;

import android.app.Application;
import android.content.ContentResolver;
import android.text.TextUtils;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public class Hook implements IXposedHookLoadPackage {
    static volatile Cfg cfg;
    static volatile TimeZone mainTz;
    static boolean loaded;

    @Override
    public void handleLoadPackage(LoadPackageParam p) {
        if (p.packageName.equals("com.tzmod")) {
            try {
                XposedHelpers.findAndHookMethod("com.tzmod.MainActivity", p.classLoader,
                        "isActive", XC_MethodReplacement.returnConstant(true));
            } catch (Throwable t) { XposedBridge.log(t); }
            return;
        }
        if (p.packageName.equals("android")) return; // never touch system_server

        // Keep our zone even when the system resets the process default (tz change broadcast).
        try {
            XposedHelpers.findAndHookMethod(TimeZone.class, "setDefault", TimeZone.class,
                    new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam m) {
                            if (m.args[0] == null && mainTz != null) m.args[0] = mainTz;
                        }
                    });
        } catch (Throwable t) { XposedBridge.log(t); }

        // Read the config as early as a Context exists and apply it process-wide.
        try {
            XposedHelpers.findAndHookMethod(Application.class, "onCreate", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam m) {
                    if (loaded) return;
                    loaded = true;
                    try {
                        load(((Application) m.thisObject).getContentResolver());
                    } catch (Throwable t) { XposedBridge.log(t); }
                }
            });
        } catch (Throwable t) { XposedBridge.log(t); }

        if (p.packageName.equals("com.android.systemui")) hookClock(p.classLoader);
    }

    static void load(ContentResolver r) {
        cfg = Cfg.read(r);
        if (cfg.on && !cfg.tz.isEmpty()) {
            mainTz = TimeZone.getTimeZone(cfg.tz);
            TimeZone.setDefault(mainTz);
            try {
                android.icu.util.TimeZone.setDefault(android.icu.util.TimeZone.getTimeZone(cfg.tz));
            } catch (Throwable ignored) {}
        }
    }

    static void hookClock(ClassLoader cl) {
        try {
            Class<?> clock = XposedHelpers.findClass(
                    "com.android.systemui.statusbar.policy.Clock", cl);

            // The clock rebuilds its Calendar from the system zone on tz broadcasts: force ours.
            XposedBridge.hookAllMethods(clock, "updateClock", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam m) {
                    TimeZone z = mainTz;
                    if (z == null) return;
                    try { ((Calendar) XposedHelpers.getObjectField(m.thisObject, "mCalendar")).setTimeZone(z); } catch (Throwable ignored) {}
                    try { ((SimpleDateFormat) XposedHelpers.getObjectField(m.thisObject, "mClockFormat")).setTimeZone(z); } catch (Throwable ignored) {}
                    try { ((SimpleDateFormat) XposedHelpers.getObjectField(m.thisObject, "mContentDescriptionFormat")).setTimeZone(z); } catch (Throwable ignored) {}
                }
            });

            // Optional second clock appended to the status bar time.
            XposedBridge.hookAllMethods(clock, "getSmallTime", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam m) {
                    Cfg f = cfg;
                    if (f == null || !f.secOn || f.secTz.isEmpty()) return;
                    Object r = m.getResult();
                    if (!(r instanceof CharSequence)) return;
                    SimpleDateFormat sdf = new SimpleDateFormat(f.sec24 ? "HH:mm" : "h:mm a", Locale.getDefault());
                    sdf.setTimeZone(TimeZone.getTimeZone(f.secTz));
                    String s = " | " + sdf.format(new Date()) + (f.secLabel.isEmpty() ? "" : " " + f.secLabel);
                    m.setResult(TextUtils.concat((CharSequence) r, s));
                }
            });
        } catch (Throwable t) { XposedBridge.log(t); }
    }
}
