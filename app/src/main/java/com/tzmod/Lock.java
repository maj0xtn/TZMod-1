package com.tzmod;

import android.text.TextUtils;
import android.widget.TextView;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.util.Calendar;
import java.util.TimeZone;

public class Lock {
    static void hook(ClassLoader cl) {
        try {
            Class<?> clk = XposedHelpers.findClassIfExists("com.android.systemui.shared.clocks.AnimatableClockView", cl);
            if (clk == null) XposedBridge.log("TZMod: lock clock class not found");
            else XposedBridge.log("TZMod: hooked lock clock x" + XposedBridge.hookAllMethods(clk, "refreshTime", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam m) {
                    TimeZone z = Hook.mainTz;
                    if (z == null) return;
                    try { ((Calendar) XposedHelpers.getObjectField(m.thisObject, "time")).setTimeZone(z); } catch (Throwable ignored) {}
                }
            }).size());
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
}
