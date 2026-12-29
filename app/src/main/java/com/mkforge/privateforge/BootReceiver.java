package com.mkforge.privateforge;

import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.SharedPreferences;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;

        SharedPreferences preferences = PrivateModule.getPrefs(context);
        if (!preferences.getBoolean("enabled", false)) return;

        try {
            context.startForegroundService(new Intent(context, MonitorService.class));
        } catch (Exception ignored) {}
    }
}