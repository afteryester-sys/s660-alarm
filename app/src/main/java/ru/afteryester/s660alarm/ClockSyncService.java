package ru.afteryester.s660alarm;

import android.app.ActivityManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.IBinder;
import org.json.JSONObject;

/**
 * Lightweight background heartbeat service so afteryester.ru can wake, unlock,
 * update, or test-alarm the Lenovo S660 even when the screen is hardware-off
 * (MainActivity paused). Sleeps quietly whenever an Activity is already foreground.
 */
public class ClockSyncService extends Service {
    private final Handler handler = new Handler();
    private WifiManager.WifiLock wifiLock;
    private volatile boolean running = false;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            boolean fg = (MainActivity.isInForeground() || SettingsActivity.isInForeground())
                    && PowerHelper.isScreenInteractive(ClockSyncService.this);
            if (!fg && Prefs.get(ClockSyncService.this).getString(Prefs.KEY_SITE_TOKEN, null) != null) {
                refreshMetrics();
                new Thread(new Runnable() {
                    @Override public void run() {
                        SiteSync.sendHeartbeat(
                                ClockSyncService.this,
                                SiteSync.lastBat,
                                SiteSync.lastCharging,
                                SiteSync.lastBatTemp,
                                SiteSync.lastRamFree,
                                SiteSync.lastRamTotal,
                                SiteSync.lastWifi,
                                SiteSync.lastLux,
                                new SiteSync.OnRemoteConfigListener() {
                                    @Override public void onConfigUpdated() {
                                        // Check if remote requested screen wake
                                        if (!Prefs.get(ClockSyncService.this).getBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, false)) {
                                            // keep current hardware power unless explicit command
                                        }
                                    }
                                    @Override public void onRemoteCommand(JSONObject cmd) {
                                        handleBgCmd(cmd);
                                    }
                                }
                        );
                    }
                }).start();
            }
            handler.postDelayed(this, fg ? 10_000L : 6_000L);
        }
    };

    private void handleBgCmd(JSONObject cmd) {
        String type = cmd.optString("type", "");
        if ("screen_on".equals(type) || "unlock".equals(type)) {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, false).commit();
            Prefs.markConfigDirty(this);
            PowerHelper.hardwareWakeAndUnlock(this);
            ClockLogger.log(this, "web", "screen", "ok", "Экран разбужен (фон)", "Команда с сайта при выкл. экране");
        } else if ("screen_off".equals(type)) {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, true).commit();
            Prefs.markConfigDirty(this);
            ClockLogger.log(this, "web", "screen", "ok", "Сон экрана (фон)", "Команда с сайта");
        } else if ("lock".equals(type)) {
            PowerHelper.hardwareLockScreen(this);
        } else if ("test_alarm".equals(type)) {
            PowerHelper.hardwareWakeAndUnlock(this);
            SiteSync.handleTestAlarmCommand(this, cmd);
        } else if ("ota".equals(type)) {
            ClockLogger.log(this, "web", "ota", "info", "Удалённая команда OTA (фон)", "Запуск обновления при выкл. экране");
            OtaUpdater.checkAndMaybeInstall(getApplicationContext(), true, null);
        } else if ("check_ota".equals(type)) {
            OtaUpdater.checkForUpdate(getApplicationContext(), null);
        } else if ("reconnect".equals(type)) {
            SiteSync.forceResetAndReconnect(getApplicationContext());
        }
    }

    private void bringClockToFront() {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(i);
        } catch (Exception ignored) {}
    }

    private void refreshMetrics() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                SiteSync.lastRamFree = (int) (mi.availMem / (1024L * 1024L));
                SiteSync.lastRamTotal = (int) (mi.totalMem / (1024L * 1024L));
            }
        } catch (Exception ignored) {}
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null && wm.isWifiEnabled()) {
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null && wi.getNetworkId() != -1) {
                    int rssi = wi.getRssi();
                    int pct = Math.max(0, Math.min(100, WifiManager.calculateSignalLevel(rssi, 100)));
                    String ssid = wi.getSSID();
                    if (ssid != null) ssid = ssid.replace("\"", "");
                    if (ssid == null || ssid.trim().length() == 0 || ssid.equals("<unknown ssid>") || ssid.equals("0x")) ssid = "Wi-Fi";
                    if (ssid.length() > 10) ssid = ssid.substring(0, 10);
                    SiteSync.lastWifi = ssid + " " + pct + "%";
                    SiteSync.lastWifiRssi = rssi;
                    SiteSync.lastWifiPct = pct;
                }
            }
        } catch (Exception ignored) {}
    }

    public static void ensureStarted(Context c) {
        try {
            c.getApplicationContext().startService(new Intent(c.getApplicationContext(), ClockSyncService.class));
        } catch (Exception ignored) {}
    }

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "s660alarm:bgsync");
                wifiLock.setReferenceCounted(false);
                if (!wifiLock.isHeld()) wifiLock.acquire();
            }
        } catch (Exception ignored) {}
        running = true;
        handler.postDelayed(tick, 4000L);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!running) {
            running = true;
            handler.postDelayed(tick, 4000L);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(tick);
        if (wifiLock != null && wifiLock.isHeld()) {
            try { wifiLock.release(); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
