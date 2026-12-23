package com.mkforge.privateforge;

import rikka.shizuku.Shizuku;
import android.content.Context;
import java.lang.reflect.Method;
import android.Manifest;
import android.content.pm.PackageManager;

public class ShizukuUtil {

    private static final int REQ_SHIZUKU = 200;
    private static Shizuku.OnRequestPermissionResultListener pendingListener;
    private static Context pendingContext;
    private static Runnable pendingCallback;

    public static boolean isShizukuAvailable() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean hasWriteSecureSettings(Context context) {
        return context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
            == PackageManager.PERMISSION_GRANTED;
    }

    public static void grantWriteSecureSettings(Context context, Runnable onDone) {
        if (!isShizukuAvailable()) return;

        try {
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                pendingContext = context.getApplicationContext();
                pendingCallback = onDone;
                if (pendingListener == null) {
                    pendingListener = (requestCode, grantResult) -> {
                        if (requestCode != REQ_SHIZUKU) return;
                        Shizuku.removeRequestPermissionResultListener(pendingListener);
                        pendingListener = null;
                        Context ctx = pendingContext;
                        Runnable cb = pendingCallback;
                        pendingContext = null;
                        pendingCallback = null;
                        if (grantResult == PackageManager.PERMISSION_GRANTED && ctx != null) {
                            grantWriteSecureSettings(ctx, cb);
                        }
                    };

                    Shizuku.addRequestPermissionResultListener(pendingListener);
                }

                Shizuku.requestPermission(REQ_SHIZUKU);
                return;
            }
        } catch (Throwable ignored) {
            return;
        }

        String command = "pm grant " + context.getPackageName()
            + " " + Manifest.permission.WRITE_SECURE_SETTINGS;

        new Thread(() -> {
            try {
                Method newProcess = Shizuku.class.getDeclaredMethod(
                    "newProcess", String[].class, String[].class, String.class);
                newProcess.setAccessible(true);
                Process process = (Process) newProcess.invoke(
                    null, new String[]{"sh", "-c", command}, null, null);
                if (process != null) process.waitFor();
                if (onDone != null) onDone.run();
            } catch (Throwable ignored) {}
        }).start();
    }
}