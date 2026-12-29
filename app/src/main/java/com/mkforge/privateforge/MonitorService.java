package com.mkforge.privateforge;

import android.app.Service;
import android.os.IBinder;
import android.content.Intent;
import android.app.NotificationManager;
import android.net.wifi.WifiManager;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import java.util.Set;
import android.os.Handler;
import android.net.ConnectivityManager;
import androidx.core.app.NotificationCompat;
import android.database.ContentObserver;
import android.app.NotificationChannel;
import android.net.Network;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import android.os.Looper;
import java.util.HashSet;
import android.net.wifi.WifiInfo;
import android.content.ContentResolver;
import android.app.Notification;
import android.net.NetworkRequest;
import android.graphics.Canvas;
import androidx.annotation.NonNull;
import android.net.NetworkCapabilities;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.location.LocationManager;
import androidx.core.content.ContextCompat;

public class MonitorService extends Service {

    private static final String CHANNEL_ID = "monitor";
    public static volatile MonitorService monitorService;
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;
    private ContentObserver dnsObserver;
    private SharedPreferences preferences;
    private Handler handler;
    private Runnable wifiLostApply;
    private volatile Network wifiNetwork;
    private volatile String lastSSID;
    private volatile boolean pendingWifiLoss;
    private SharedPreferences.OnSharedPreferenceChangeListener ssidListener;
    private NetworkRequest request;
    private BroadcastReceiver locationReceiver;

    @Override
    public void onCreate() {
        super.onCreate();
        monitorService = this;
        preferences = PrivateModule.getPrefs(this);
        handler = new Handler(Looper.getMainLooper());
        wifiLostApply = () -> {
            pendingWifiLoss = false;
            wifiNetwork = null;
            lastSSID = null;
            applyDNS(null);
        };

        ssidListener = (prefs, key) -> {
            if ("ssids".equals(key)) {
                applyDNS(lastSSID);
            }
        };
        preferences.registerOnSharedPreferenceChangeListener(ssidListener);

        createChannel();
        startForeground(1, buildNotification());
        setupMonitoring();
        setupDNSObserver();
        locationReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                reloadWifi();
            }
        };

        ContextCompat.registerReceiver(this, locationReceiver,
            new IntentFilter(LocationManager.MODE_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED);

        if (!ShizukuUtil.hasWriteSecureSettings(this)) {
            ShizukuUtil.grantWriteSecureSettings(this, () -> applyDNS(lastSSID));
        }
    }

    private void reloadWifi() {
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback);
        } catch (IllegalArgumentException ignored) {}

        connectivityManager.registerNetworkCallback(request, networkCallback, handler);
    }

    private void applyDNS(String ssid) {
        // Wait for the Wi-Fi loss debounce to finish
        if (pendingWifiLoss) return;

        Set<String> excludedNetworks = preferences.getStringSet("ssids", new HashSet<>());
        Boolean enable = resolvePrivateDNS(ssid, wifiNetwork != null, excludedNetworks);
        if (enable != null) setPrivateDNS(enable);
    }

    public void reloadDNS() {
        applyDNS(lastSSID);
    }

    static Boolean resolvePrivateDNS(String rawSSID, boolean onWifi, Set<String> excludedNetworks) {
        // On Wi-Fi but no location access granted
        if (onWifi && (rawSSID == null || rawSSID.equals(WifiManager.UNKNOWN_SSID))) {
            return true;
        }

        if (rawSSID == null) return true;
        String ssid = rawSSID.replace("\"", "");
        return !excludedNetworks.contains(ssid) || PrivateModule.isHomeWifi(ssid);
    }

    private void setPrivateDNS(boolean enabled) {
        ContentResolver resolver = getContentResolver();
        try {
            String currentMode = Settings.Global.getString(resolver, "private_dns_mode");
            String currentHost = Settings.Global.getString(resolver, "private_dns_specifier");

            if (enabled) {
                String host = preferences.getString("dns_host", "");
                if (host.isEmpty()) {
                    if (!"off".equals(currentMode)) {
                        Settings.Global.putString(resolver, "private_dns_mode", "off");
                    }

                    return;
                }

                if (!host.equals(currentHost)) {
                    Settings.Global.putString(resolver, "private_dns_specifier", host);
                }

                if (!"hostname".equals(currentMode)) {
                    Settings.Global.putString(resolver, "private_dns_mode", "hostname");
                }
            } else {
                if (!"off".equals(currentMode)) {
                    Settings.Global.putString(resolver, "private_dns_mode", "off");
                }
            }
        } catch (SecurityException ignored) { /* WRITE_SECURE_SETTINGS not granted yet */ }
    }

    private void setupMonitoring() {
        connectivityManager = getSystemService(ConnectivityManager.class);

        request = new NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build();

        // Without the flag getSSID always returns unknown
        networkCallback = new ConnectivityManager.NetworkCallback(
            ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
            @Override
            public void onCapabilitiesChanged(@NonNull Network network,
                @NonNull NetworkCapabilities capabilities) {
                handler.removeCallbacks(wifiLostApply);
                pendingWifiLoss = false;
                wifiNetwork = network;
                lastSSID = capabilities.getTransportInfo() instanceof WifiInfo
                    ? ((WifiInfo) capabilities.getTransportInfo()).getSSID()
                    : null;

                applyDNS(lastSSID);
            }

            @Override
            public void onLost(@NonNull Network network) {
                if (!network.equals(wifiNetwork)) return;
                pendingWifiLoss = true;
                handler.postDelayed(wifiLostApply, 5000);
            }
        };

        Network active = connectivityManager.getActiveNetwork();
        NetworkCapabilities current = active == null ? null : connectivityManager.getNetworkCapabilities(active);
        if (current == null || !current.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            applyDNS(null);
        }

        connectivityManager.registerNetworkCallback(request, networkCallback, handler);
    }

    private void setupDNSObserver() {
        dnsObserver = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange) {
                if (PrivateModule.shouldDisableBatterySaver()) {
                    BatteryUtil.disableBatterySaver(MonitorService.this);
                }

                applyDNS(lastSSID);
            }
        };

        ContentResolver resolver = getContentResolver();
        resolver.registerContentObserver(
            Settings.Global.getUriFor("private_dns_mode"), true, dnsObserver);
        resolver.registerContentObserver(
            Settings.Global.getUriFor("private_dns_specifier"), true, dnsObserver);

        if (PrivateModule.shouldDisableBatterySaver()) {
            resolver.registerContentObserver(
                Settings.Global.getUriFor("low_power"), true, dnsObserver);
        }
    }

    private void createChannel() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        // Remove red dot shown by the foreground service
        manager.deleteNotificationChannel("privateforge");

        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID, "PrivateForge", NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    private Bitmap logoBitmap() {
        Drawable logo = getDrawable(R.drawable.ic_logo);
        if (logo == null) return null;
        Bitmap bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        logo.setBounds(0, 0, 128, 128);
        logo.draw(new Canvas(bitmap));
        return bitmap;
    }

    private Notification buildNotification() {
        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("PrivateForge running")
            .setContentText("Watching Wi-Fi and switching Private DNS")
            .setSmallIcon(R.drawable.ic_notification)
            .setLargeIcon(logoBitmap())
            .setOngoing(true)
            .setShowWhen(false)
            .build();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        monitorService = null;
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback);
        } catch (Exception ignored) {}

        try {
            getContentResolver().unregisterContentObserver(dnsObserver);
        } catch (Exception ignored) {}

        handler.removeCallbacks(wifiLostApply);
        preferences.unregisterOnSharedPreferenceChangeListener(ssidListener);
        try {
            if (locationReceiver != null) unregisterReceiver(locationReceiver);
        } catch (Exception ignored) {}
    }

    public String getLastSSID() {
        return lastSSID;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (connectivityManager == null) return START_NOT_STICKY;
        reloadWifi();
        applyDNS(lastSSID);
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}