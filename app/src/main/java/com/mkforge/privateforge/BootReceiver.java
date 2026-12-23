package com.mkforge.privateforge;

import android.Manifest;
import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;

        SharedPreferences preferences = context.getSharedPreferences("privateforge", Context.MODE_PRIVATE);
        if (!preferences.getBoolean("enabled", false)) return;

        boolean hasLocation = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
        boolean hasBackground = context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
        if (!hasLocation || !hasBackground) return;

        try {
            context.startForegroundService(new Intent(context, MonitorService.class));
        } catch (Exception ignored) {}
    }
}