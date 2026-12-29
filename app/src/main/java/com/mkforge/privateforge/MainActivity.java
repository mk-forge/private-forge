package com.mkforge.privateforge;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import android.widget.TextView;
import android.content.Intent;
import java.util.ArrayList;
import android.net.wifi.WifiManager;
import android.Manifest;
import android.widget.Button;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import androidx.activity.result.ActivityResultLauncher;
import android.os.Handler;
import android.widget.Toast;
import android.content.pm.PackageManager;
import android.net.Network;
import java.util.HashSet;
import android.location.LocationManager;
import android.widget.EditText;
import androidx.appcompat.app.AppCompatDelegate;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Looper;
import android.widget.ListView;
import java.util.Collections;
import androidx.activity.result.contract.ActivityResultContracts;
import android.net.wifi.WifiInfo;
import androidx.annotation.NonNull;
import android.provider.Settings;
import android.net.NetworkCapabilities;

public class MainActivity extends AppCompatActivity {

    private static final String GITHUB_URL = "https://github.com/mk-forge/private-forge";
    private SharedPreferences preferences;
    private EditText dnsInput;
    private NetworkAdapter networkAdapter;
    private ArrayList<String> homeNetworks;
    private Button toggleButton;
    private TextView statusText;
    private boolean pendingServiceStart;
    private boolean pendingBatterySetup;

    private final ActivityResultLauncher<String> permissionRequest = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> {});

    private final ActivityResultLauncher<String> locationRequest = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> {
            if (!granted) {
                if (!shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    toast("Allow location permission");
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null)));
                }

                pendingServiceStart = false;
                return;
            }

            if (pendingServiceStart) {
                pendingServiceStart = false;
                toggleService();
            } else {
                addCurrentWifi();
            }

            permissionRequest.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        preferences = PrivateModule.getPrefs(this);
        AppCompatDelegate.setDefaultNightMode(savedTheme());
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        dnsInput = findViewById(R.id.dns_input);
        ListView networkList = findViewById(R.id.network_list);
        toggleButton = findViewById(R.id.toggle_button);
        statusText = findViewById(R.id.status_text);

        homeNetworks = new ArrayList<>();
        homeNetworks.addAll(preferences.getStringSet("ssids", new HashSet<>()));
        Collections.sort(homeNetworks);
        networkAdapter = new NetworkAdapter(this, homeNetworks);
        networkList.setAdapter(networkAdapter);
        dnsInput.setText(preferences.getString("dns_host", ""));

        findViewById(R.id.btn_add_current).setOnClickListener(v -> addCurrentWifi());
        findViewById(R.id.btn_shizuku).setOnClickListener(v -> openShizuku());
        findViewById(R.id.theme_button).setOnClickListener(v -> toggleTheme());
        findViewById(R.id.github_button).setOnClickListener(v -> openGithub());
        toggleButton.setOnClickListener(v -> toggleService());

        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            permissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!ShizukuUtil.hasWriteSecureSettings(this)) {
            ShizukuUtil.grantWriteSecureSettings(this, () -> runOnUiThread(this::refreshStatus));
        }

        boolean serviceEnabled = preferences.getBoolean("enabled", false);
        if (serviceEnabled) {
            try {
                startForegroundService(new Intent(this, MonitorService.class));
            } catch (Exception ignored) {}

            boolean hasLocationPermission = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;

            if (!hasLocationPermission) {
                toast("Allow location permission");
                if (PrivateModule.isFailClosed()) {
                    openAppSettings();
                }
            } else if (!getSystemService(LocationManager.class).isLocationEnabled()) {
                toast("Turn on Location");
                if (PrivateModule.isFailClosed()) {
                    startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
                }
            } else if (PrivateModule.isFailClosed()) {
                checkBatterySettings();
            }
        } else if (pendingBatterySetup) {
            pendingBatterySetup = false;
            if (BatteryUtil.isIgnoringBatteryOptimizations(this)) {
                toggleService();
            }
        }

        refreshStatus();
    }

    private void addSSID(String rawSSID) {
        String ssid = rawSSID == null ? "" : rawSSID.replace("\"", "");
        if (ssid.isEmpty() || ssid.equals(WifiManager.UNKNOWN_SSID)) {
            toast("SSID unavailable");
            return;
        }

        if (PrivateModule.isHomeWifi(ssid)) {
            toast("Cannot add " + ssid);
            return;
        }

        if (homeNetworks.contains(ssid)) {
            toast(ssid + " already saved");
            return;
        }

        homeNetworks.add(ssid);
        Collections.sort(homeNetworks);
        saveNetworks();
        networkAdapter.notifyDataSetChanged();
        toast("Added " + ssid);
        MonitorService monitorService = MonitorService.monitorService;
        if (monitorService != null) monitorService.reloadDNS();
    }

    void removeNetwork(int position) {
        String removed = homeNetworks.remove(position);
        saveNetworks();
        networkAdapter.notifyDataSetChanged();
        toast("Removed " + removed);
        MonitorService monitorService = MonitorService.monitorService;
        if (monitorService != null) monitorService.reloadDNS();
    }

    private void saveNetworks() {
        preferences.edit().putStringSet("ssids", new HashSet<>(homeNetworks)).apply();
    }

    private void toggleService() {
        if (preferences.getBoolean("enabled", false)) {
            if (isOnHomeWifi()) {
                toast("Cannot stop service on home Wi-Fi");
                return;
            }

            preferences.edit().putBoolean("enabled", false).apply();
            try {
                stopService(new Intent(this, MonitorService.class));
            } catch (Exception ignored) {
                toast("Background activity is restricted");
            }

            refreshStatus();
            return;
        }

        String dnsHost = dnsInput.getText().toString().trim();
        if (dnsHost.length() > 253 || !dnsHost.matches("[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")) {
            toast("Invalid DNS hostname");
            return;
        }

        if (!ShizukuUtil.hasWriteSecureSettings(this)) {
            toast(ShizukuUtil.isShizukuAvailable()
                ? "Grant Shizuku permission"
                : "Shizuku not running");
            return;
        }

        if (!checkBatterySettings()) return;

        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
            pendingServiceStart = true;
            locationRequest.launch(Manifest.permission.ACCESS_FINE_LOCATION);
            return;
        }

        if (!getSystemService(LocationManager.class).isLocationEnabled()) {
            toast("Turn on Location");
            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            return;
        }

        preferences.edit()
            .putString("dns_host", dnsHost)
            .putBoolean("enabled", true)
            .apply();
        startForegroundService(new Intent(this, MonitorService.class));
        refreshStatus();
    }

    private boolean isOnHomeWifi() {
        if (!getSystemService(LocationManager.class).isLocationEnabled()) {
            return PrivateModule.isFailClosed();
        }

        MonitorService monitorService = MonitorService.monitorService;
        if (monitorService == null) return false;

        String ssid = monitorService.getLastSSID();
        if (ssid == null || ssid.equals(WifiManager.UNKNOWN_SSID)) {
            return PrivateModule.isFailClosed();
        }

        return PrivateModule.isHomeWifi(ssid.replace("\"", ""));
    }

    private void addCurrentWifi() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
            locationRequest.launch(Manifest.permission.ACCESS_FINE_LOCATION);
            return;
        }

        if (!getSystemService(LocationManager.class).isLocationEnabled()) {
            toast("Turn on Location");
            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            return;
        }

        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        Network network = cm.getActiveNetwork();
        NetworkCapabilities caps = network == null ? null : cm.getNetworkCapabilities(network);
        if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            toast("Not connected to Wi-Fi");
            return;
        }

        NetworkRequest request = new NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build();

        // getNetworkCapabilities hides the SSID, only a callback with this flag gets it
        final Handler timeoutHandler = new Handler(Looper.getMainLooper());
        final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback(
            ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
            @Override
            public void onCapabilitiesChanged(@NonNull Network network,
                @NonNull NetworkCapabilities capabilities) {
                timeoutHandler.removeCallbacksAndMessages(null);
                try {
                    cm.unregisterNetworkCallback(this);
                } catch (IllegalArgumentException ignored) {}

                if (capabilities.getTransportInfo() instanceof WifiInfo) {
                    addSSID(((WifiInfo) capabilities.getTransportInfo()).getSSID());
                } else {
                    toast("Wi-Fi info unavailable");
                }
            }
        };

        cm.registerNetworkCallback(request, callback, new Handler(Looper.getMainLooper()));
        // Cleanup if the callback never runs
        timeoutHandler.postDelayed(() -> {
            try {
                cm.unregisterNetworkCallback(callback);
                toast("Wi-Fi info timeout");
            } catch (IllegalArgumentException ignored) {}
        }, 5000);
    }

    private void openShizuku() {
        Intent intent = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
        if (intent != null) {
            startActivity(intent);
        } else {
            toast("Shizuku not installed");
        }
    }

    private void openGithub() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL)));
        } catch (Exception e) {
            toast("No browser available");
        }
    }

    private int savedTheme() {
        return preferences.getInt("theme", AppCompatDelegate.MODE_NIGHT_YES);
    }

    private void toggleTheme() {
        int theme = savedTheme() == AppCompatDelegate.MODE_NIGHT_YES
            ? AppCompatDelegate.MODE_NIGHT_NO
            : AppCompatDelegate.MODE_NIGHT_YES;
        preferences.edit().putInt("theme", theme).apply();
        AppCompatDelegate.setDefaultNightMode(theme);
    }

    private void refreshStatus() {
        boolean hasPermission = ShizukuUtil.hasWriteSecureSettings(this);
        boolean shizukuRunning = ShizukuUtil.isShizukuAvailable();
        boolean serviceEnabled = preferences.getBoolean("enabled", false);

        statusText.setText("Permission: " + (hasPermission ? "OK" : "missing")
            + " | Shizuku: " + (shizukuRunning ? "running" : "not running")
            + " | Service: " + (serviceEnabled ? "ON" : "OFF"));
        statusText.setTextColor(getColor(
            serviceEnabled ? android.R.color.holo_green_dark : android.R.color.holo_red_dark));

        toggleButton.setText(serviceEnabled ? "Stop service" : "Start service");
        dnsInput.setEnabled(!serviceEnabled);
    }

    private boolean checkBatterySettings() {
        if (PrivateModule.shouldDisableBatterySaver() && !BatteryUtil.disableBatterySaver(this)) {
            toast("Turn off battery saver");
            return false;
        }

        if (BatteryUtil.isSuperPowerSaveEnabled(this)) {
            toast("Turn off super power saving mode");
            return false;
        }

        if (!BatteryUtil.isIgnoringBatteryOptimizations(this)) {
            pendingBatterySetup = true;
            toast("Disable battery optimization");
            requestIgnoreBatteryOptimizations();
            return false;
        }

        Boolean bgAllowed = BatteryUtil.isBackgroundActivityAllowed(this);
        if (bgAllowed != null && !bgAllowed) {
            toastAndOpenSettings("Background activity is restricted");
            return false;
        }

        if (BatteryUtil.isSleepStandbyOptimizationEnabled(this)) {
            toast("Disable sleep standby optimization");
            return false;
        }

        if (!preferences.getBoolean("background_setup_shown", false)) {
            preferences.edit().putBoolean("background_setup_shown", true).apply();
            toastAndOpenSettings("Enable background activity and autostart");
            return false;
        }

        return true;
    }

    private void requestIgnoreBatteryOptimizations() {
        Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
        intent.setData(Uri.parse("package:" + getPackageName()));
        try {
            startActivity(intent);
        } catch (Exception e) {
            openAppSettings();
        }
    }

    private void openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", getPackageName(), null));
        startActivity(intent);
    }

    private void toastAndOpenSettings(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
        new Handler(Looper.getMainLooper()).postDelayed(this::openAppSettings, 1500);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}