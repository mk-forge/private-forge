package com.mkforge.privateforge;

import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.content.Context;
import android.provider.Settings;
import android.content.ContentResolver;
import android.os.PowerManager;

public class BatteryUtil {

    public static boolean isSuperPowerSaveEnabled(Context context) {
        try {
            return Settings.System.getInt(context.getContentResolver(), "super_powersave_mode_state", 0) == 1;
        } catch (SecurityException e) {
            return false;
        }
    }

    public static boolean isSleepStandbyOptimizationEnabled(Context context) {
        try {
            return Settings.System.getInt(context.getContentResolver(), "sleep_standby_optimization", 0) == 1
                || Settings.System.getInt(context.getContentResolver(), "oplus_customize_sleep_standby_optimization", 0) == 1;
        } catch (SecurityException e) {
            return false;
        }
    }

    public static Boolean isBackgroundActivityAllowed(Context context) {
        ActivityManager am = context.getSystemService(ActivityManager.class);
        if (am != null && am.isBackgroundRestricted()) {
            return false;
        }

        try {
            AppOpsManager appOps = context.getSystemService(AppOpsManager.class);
            int mode = appOps.checkOpNoThrow("android:run_any_in_background",
                android.os.Process.myUid(), context.getPackageName());
            return mode != AppOpsManager.MODE_IGNORED && mode != AppOpsManager.MODE_ERRORED;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isIgnoringBatteryOptimizations(Context context) {
        PowerManager pm = context.getSystemService(PowerManager.class);
        return pm.isIgnoringBatteryOptimizations(context.getPackageName());
    }

    public static boolean disableBatterySaver(Context context) {
        ContentResolver resolver = context.getContentResolver();
        try {
            if (Settings.Global.getInt(resolver, "low_power", 0) == 1) {
                Settings.Global.putInt(resolver, "low_power", 0);
            }

            return true;
        } catch (SecurityException e) {
            return false;
        }
    }
}