package com.mkforge.privateforge;

import android.content.Context;
import android.content.SharedPreferences;

public class PrivateModule {

    public static SharedPreferences getPrefs(Context context) {
        Context deviceContext = context.createDeviceProtectedStorageContext();
        try {
            deviceContext.moveSharedPreferencesFrom(context, "privateforge");
        } catch (Exception ignored) {}
        return deviceContext.getSharedPreferences("privateforge", Context.MODE_PRIVATE);
    }

    public static boolean isHomeWifi(String ssid) {
        // SSIDs that can't be added to the list
        // return "Home_Wifi_SSID".equals(ssid);
        return false;
    }

    public static boolean isFailClosed() {
        // Block service stop when location is unavailable
        // return true;
        return false;
    }

    public static boolean shouldDisableBatterySaver() {
        // Automatically turn off battery saver while service is active
        // return true;
        return false;
    }
}