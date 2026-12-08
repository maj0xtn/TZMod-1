package com.tzmod;

import android.app.Application;
import android.content.ContentResolver;
import android.text.TextUtils;
import android.widget.TextView;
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
        if (p.packageName.equals("android")) return;
        XposedBridge.log("TZMod: loaded in " + p.packageName);

        try {
            XposedHelpers.findAndHookMethod(TimeZone.class, "setDefault", TimeZone.class,
                    new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam m) {
                            if (m.args[0] == null && mainTz != null) m.args[0] = mainTz;
                        }
                    });
        } catch (Throwable t) { XposedBridge.log(t); }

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
        XposedBridge.log("TZMod: cfg on=" + cfg.on + " tz=" + cfg.tz + " sec=" + cfg.secOn + " " + cfg.secTz);
        if (cfg.on && !cfg.tz.isEmpty()) {
            mainTz = TimeZone.getTimeZone(cfg.tz);
            TimeZone.setDefault(mainTz);
        }
    }

    static String secText() {
        Cfg f = cfg;
        if (f == null || !f.secOn || f.secTz.isEmpty()) return null;
        SimpleDateFormat sdf = new SimpleDateFormat(f.sec24 ? "HH:mm" : "h:mm a", Locale.getDefault());
        sdf.setTimeZone(TimeZone.getTimeZone(f.secTz));
        return " | " + sdf.format(new Date()) + (f.secLabel.isEmpty() ? "" : " " + f.secLabel);
    }

    static void hookClock(ClassLoader cl) {
        try {
            Class<?> clock = XposedHelpers.findClass(
                    "com.android.systemui.statusbar.policy.Clock", cl);
            int n = XposedBridge.hookAllMethods(clock, "updateClock", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam m) {
                    TimeZone z = mainTz;
                    if (z == null) return;
                    try { ((Calendar) XposedHelpers.getObjectField(m.thisObject, "mCalendar")).setTimeZone(z); } catch (Throwable ignored) {}
                    try { ((SimpleDateFormat) XposedHelpers.getObjectField(m.thisObject, "mClockFormat")).setTimeZone(z); } catch (Throwable ignored) {}
                    try { ((SimpleDateFormat) XposedHelpers.getObjectField(m.thisObject, "mContentDescriptionFormat")).setTimeZone(z); } catch (Throwable ignored) {}
                }
                @Override protected void afterHookedMethod(MethodHookParam m) {
                    try {
                        String s = secText();
                        if (s == null) return;
                        TextView tv = (TextView) m.thisObject;
                        CharSequence cur = tv.getText();
                        int i = cur.toString().indexOf(" | ");
                        if (i >= 0) cur = cur.subSequence(0, i);
                        tv.setText(TextUtils.concat(cur, s));
                    } catch (Throwable t) { XposedBridge.log(t); }
                }
            }).size();
            XposedBridge.log("TZMod: hooked updateClock x" + n);
        } catch (Throwable t) { XposedBridge.log(t); }
    }
}
