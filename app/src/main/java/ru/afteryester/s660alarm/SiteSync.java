package ru.afteryester.s660alarm;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import android.os.SystemClock;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URL;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Two-way real-time sync between Lenovo S660 Clock and afteryester.ru/services/clock
 * using static curl 8.21 + OpenSSL 3.5.7 (TLS 1.3), with strict process timeout killer
 * and escalating Wi-Fi self-healing recovery.
 */
public class SiteSync {
    public interface OnRemoteConfigListener {
        void onConfigUpdated();
        void onRemoteCommand(JSONObject cmd);
    }

    private static final Object SYNC_LOCK = new Object();
    private static final AtomicBoolean RINGTONE_SYNCING = new AtomicBoolean(false);
    private static final AtomicBoolean SYNC_IN_FLIGHT = new AtomicBoolean(false);
    private static final AtomicInteger FAIL_COUNT = new AtomicInteger(0);

    private static volatile long lastPushScheduled = 0L;
    private static volatile long lastSuccessMs = 0L;
    private static volatile long lastSoftHealMs = 0L;
    private static volatile long lastRootReassocMs = 0L;
    private static volatile long lastWifiBounceMs = 0L;
    private static volatile boolean wasOfflineLogged = false;
    private static volatile boolean currentlyOnline = false;
    private static volatile boolean healingNow = false;

    // Cached latest telemetry for immediate pushSoon() calls
    public static volatile int lastBat = 80;
    public static volatile boolean lastCharging = false;
    public static volatile float lastBatTemp = 28f;
    public static volatile int lastRamFree = 500;
    public static volatile int lastRamTotal = 964;
    public static volatile String lastWifi = "Wi-Fi";
    public static volatile int lastWifiRssi = -100;
    public static volatile int lastWifiPct = 0;
    public static volatile int lastCpuPct = 0;
    public static volatile float lastStorageFreeGb = 0f;
    public static volatile float lastLux = -1f;
    public static volatile boolean lastEffectiveNight = false;
    public static volatile boolean lastScreenSleeping = false;

    public static boolean isOnline() {
        return currentlyOnline && lastSuccessMs > 0L && (System.currentTimeMillis() - lastSuccessMs) < 18_000L;
    }

    public static boolean isHealing() {
        return healingNow;
    }

    public static int getFailCount() {
        return FAIL_COUNT.get();
    }

    public static long getLastSuccessMs() {
        return lastSuccessMs;
    }

    public static void forceResetAndReconnect(final Context c) {
        FAIL_COUNT.set(0);
        wasOfflineLogged = false;
        ClockLogger.log(c, "sync", "info", "Ручное переподключение", "Перезапуск канала синхронизации");
        new Thread(new Runnable() {
            @Override public void run() {
                healingNow = true;
                try {
                    try {
                        WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                        if (wm != null) {
                            if (!wm.isWifiEnabled()) wm.setWifiEnabled(true);
                            wm.reassociate();
                            wm.reconnect();
                        }
                    } catch (Exception ignored) {}
                    PowerHelper.softReassociateWifiRoot();
                    try { Thread.sleep(1500L); } catch (InterruptedException ignored) {}
                    sendHeartbeat(c, lastBat, lastCharging, lastBatTemp, lastRamFree, lastRamTotal, lastWifi, lastLux, null);
                } finally {
                    healingNow = false;
                }
            }
        }).start();
    }

    public static void pushSoon(final Context c) {
        final long now = SystemClock.uptimeMillis();
        if (now - lastPushScheduled < 180L) return;
        lastPushScheduled = now;
        final String tok = Prefs.get(c).getString(Prefs.KEY_SITE_TOKEN, null);
        if (tok == null || tok.length() < 8) return;
        new Thread(new Runnable() {
            @Override public void run() {
                sendHeartbeat(c, lastBat, lastCharging, lastBatTemp, lastRamFree, lastRamTotal, lastWifi, lastLux, null);
            }
        }).start();
    }

    private static int waitForWithTimeout(final Process p, final long timeoutMs) throws Exception {
        final boolean[] killed = new boolean[] { false };
        Thread watchdog = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    Thread.sleep(timeoutMs);
                    killed[0] = true;
                    p.destroy();
                } catch (InterruptedException ignored) {}
            }
        });
        watchdog.start();
        try {
            int rc = p.waitFor();
            watchdog.interrupt();
            if (killed[0]) throw new Exception("curl timeout (" + timeoutMs + "ms)");
            return rc;
        } catch (InterruptedException e) {
            watchdog.interrupt();
            try { p.destroy(); } catch (Throwable ignored) {}
            throw e;
        }
    }

    private static String resolveHostFresh(String host) throws Exception {
        InetAddress[] addrs = InetAddress.getAllByName(host);
        if (addrs != null && addrs.length > 0) {
            // Prefer IPv4 for MTK Android 4.4 Wi-Fi reliability
            for (InetAddress a : addrs) {
                String ha = a.getHostAddress();
                if (ha != null && ha.indexOf(':') < 0) return ha;
            }
            return addrs[0].getHostAddress();
        }
        return InetAddress.getByName(host).getHostAddress();
    }

    public static String postJson(Context c, String urlStr, String jsonBody, String token) throws Exception {
        synchronized (SYNC_LOCK) {
            URL u = new URL(urlStr);
            String host = u.getHost();
            int port = u.getPort() > 0 ? u.getPort() : ("https".equalsIgnoreCase(u.getProtocol()) ? 443 : 80);
            String ip = resolveHostFresh(host);
            String resolveTarget = (ip != null && ip.contains(":")) ? ("[" + ip + "]") : ip;

            File bodyFile = new File(c.getCacheDir(), "sync_req_" + Thread.currentThread().getId() + ".json");
            File respFile = new File(c.getCacheDir(), "sync_resp_" + Thread.currentThread().getId() + ".json");
            FileOutputStream fos = new FileOutputStream(bodyFile);
            fos.write(jsonBody.getBytes("UTF-8"));
            fos.flush();
            fos.close();

            List<String> cmd = new ArrayList<String>();
            cmd.add(OtaUpdater.CURL_BIN);
            cmd.add("-sS");
            cmd.add("-k");
            cmd.add("--connect-timeout"); cmd.add("7");
            cmd.add("--max-time"); cmd.add("18");
            cmd.add("-X"); cmd.add("POST");
            cmd.add("-H"); cmd.add("Content-Type: application/json");
            if (token != null && token.length() > 0) {
                cmd.add("-H"); cmd.add("X-Clock-Token: " + token);
            }
            cmd.add("--resolve"); cmd.add(host + ":" + port + ":" + resolveTarget);
            cmd.add("--data-binary"); cmd.add("@" + bodyFile.getAbsolutePath());
            cmd.add("-o"); cmd.add(respFile.getAbsolutePath());
            cmd.add(urlStr);

            Process p = Runtime.getRuntime().exec(cmd.toArray(new String[0]));
            final ByteArrayOutputStream ebuf = new ByteArrayOutputStream();
            final InputStream es = p.getErrorStream();
            Thread errReader = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        byte[] tmp = new byte[512];
                        int n;
                        while ((n = es.read(tmp)) != -1) ebuf.write(tmp, 0, n);
                    } catch (Throwable ignored) {}
                }
            });
            errReader.start();

            int rc;
            try {
                rc = waitForWithTimeout(p, 22_000L);
            } finally {
                try { errReader.join(500L); } catch (InterruptedException ignored) {}
                bodyFile.delete();
            }

            if (rc != 0) {
                respFile.delete();
                throw new Exception("curl(" + rc + "): " + new String(ebuf.toByteArray(), "UTF-8").trim());
            }
            FileInputStream fis = new FileInputStream(respFile);
            ByteArrayOutputStream rbuf = new ByteArrayOutputStream();
            byte[] rb = new byte[2048];
            int n;
            while ((n = fis.read(rb)) != -1) rbuf.write(rb, 0, n);
            fis.close();
            respFile.delete();
            return new String(rbuf.toByteArray(), "UTF-8");
        }
    }

    public static String generateAndRegisterCode(Context c) throws Exception {
        SharedPreferences p = Prefs.get(c);
        String base = p.getString(Prefs.KEY_SITE_BASE, Prefs.DEFAULT_SITE_BASE);
        String deviceId = Prefs.getDeviceId(c);
        SecureRandom sr = new SecureRandom();
        String code = String.format("%06d", sr.nextInt(1_000_000));

        JSONObject req = new JSONObject();
        req.put("deviceId", deviceId);
        req.put("model", "Lenovo S660");
        req.put("appVersion", OtaUpdater.getLocalVersionName(c));
        req.put("versionCode", OtaUpdater.getLocalVersionCode(c));
        req.put("code", code);

        String resp = postJson(c, base + "/api/clock/device/register-code", req.toString(), null);
        JSONObject j = new JSONObject(resp);
        if (!j.optBoolean("ok", false)) {
            throw new Exception(j.optString("error", "Ошибка регистрации кода"));
        }
        p.edit().putString(Prefs.KEY_PAIR_CODE, code).putString(Prefs.KEY_SITE_STATUS, "Ожидает код " + code).commit();
        ClockLogger.log(c, "sync", "info", "Сгенерирован код привязки", "Код: " + code);
        return code;
    }

    public static boolean pollPairing(Context c) {
        try {
            SharedPreferences p = Prefs.get(c);
            String base = p.getString(Prefs.KEY_SITE_BASE, Prefs.DEFAULT_SITE_BASE);
            JSONObject req = new JSONObject();
            req.put("deviceId", Prefs.getDeviceId(c));
            String resp = postJson(c, base + "/api/clock/device/poll-pair", req.toString(), null);
            JSONObject j = new JSONObject(resp);
            if (j.optBoolean("paired", false)) {
                String tok = j.optString("token", "");
                if (tok.length() > 8) {
                    p.edit()
                            .putString(Prefs.KEY_SITE_TOKEN, tok)
                            .remove(Prefs.KEY_PAIR_CODE)
                            .putBoolean(Prefs.KEY_SITE_DIRTY, false)
                            .putInt(Prefs.KEY_SITE_CONFIG_VER, j.optInt("configVersion", 0))
                            .putString(Prefs.KEY_SITE_STATUS, "Подключено")
                            .commit();
                    currentlyOnline = true;
                    lastSuccessMs = System.currentTimeMillis();
                    FAIL_COUNT.set(0);
                    ClockLogger.log(c, "sync", "ok", "Привязка к сайту", "Подключено к afteryester.ru");
                    if (j.has("config")) applyRemoteConfig(c, j.getJSONObject("config"));
                    if (j.has("ringtones")) syncRingtonesAsync(c.getApplicationContext(), j.getJSONArray("ringtones"));
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static JSONObject exportLocalConfig(Context c) {
        SharedPreferences p = Prefs.get(c);
        JSONObject cfg = new JSONObject();
        try {
            cfg.put("activeFace", p.getInt(Prefs.KEY_FACE, 0));
            cfg.put("accent", p.getInt(Prefs.KEY_ACCENT, 1));
            cfg.put("brightness", p.getFloat(Prefs.KEY_BRIGHTNESS, 0.72f));
            cfg.put("nightMode", p.getBoolean(Prefs.KEY_NIGHT_MODE, false));
            cfg.put("showSeconds", p.getBoolean(Prefs.KEY_SHOW_SECONDS, true));
            cfg.put("colonMode", Prefs.getColonMode(c));
            cfg.put("autoStartOnBoot", p.getBoolean(Prefs.KEY_AUTO_START_BOOT, true));
            cfg.put("otaAutoCheck", Prefs.isOtaAutoCheck(c));
            cfg.put("otaAutoUpdate", Prefs.isOtaAutoUpdate(c));
            cfg.put("otaIntervalHours", p.getInt(Prefs.KEY_OTA_INTERVAL_HOURS, 6));

            // v1.3.0 Smart brightness / night / sleep / sound wake / connection overlay
            cfg.put("autoBrightness", p.getBoolean(Prefs.KEY_AUTO_BRIGHTNESS, false));
            cfg.put("autoNightDark", p.getBoolean(Prefs.KEY_AUTO_NIGHT_DARK, false));
            cfg.put("nightLuxThreshold", p.getInt(Prefs.KEY_NIGHT_LUX_THRESHOLD, 3));
            cfg.put("nightScheduleEnabled", p.getBoolean(Prefs.KEY_NIGHT_SCHEDULE_ENABLED, false));
            cfg.put("nightStart", p.getString(Prefs.KEY_NIGHT_START, "23:00"));
            cfg.put("nightEnd", p.getString(Prefs.KEY_NIGHT_END, "07:00"));
            cfg.put("screenOffScheduleEnabled", p.getBoolean(Prefs.KEY_SCREEN_OFF_SCHEDULE_ENABLED, false));
            cfg.put("screenOffStart", p.getString(Prefs.KEY_SCREEN_OFF_START, "01:00"));
            cfg.put("screenOffEnd", p.getString(Prefs.KEY_SCREEN_OFF_END, "06:30"));
            cfg.put("screenOffManual", p.getBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, false));
            cfg.put("soundWakeEnabled", p.getBoolean(Prefs.KEY_SOUND_WAKE_ENABLED, false));
            cfg.put("soundWakeMode", Prefs.getSoundWakeMode(c));
            cfg.put("soundWakeSensitivity", p.getInt(Prefs.KEY_SOUND_WAKE_SENS, 65));
            cfg.put("soundWakeHoldSec", p.getInt(Prefs.KEY_SOUND_WAKE_HOLD_SEC, 30));
            cfg.put("showConnOverlay", p.getBoolean(Prefs.KEY_SHOW_CONN_OVERLAY, true));
            cfg.put("weatherCity", p.getString(Prefs.KEY_WEATHER_CITY, "Барнаул"));
            cfg.put("weatherLat", (double) p.getFloat(Prefs.KEY_WEATHER_LAT, 53.3548f));
            cfg.put("weatherLon", (double) p.getFloat(Prefs.KEY_WEATHER_LON, 83.7698f));

            JSONArray ef = new JSONArray();
            for (Integer id : Prefs.getEnabledFaces(c)) ef.put(id);
            cfg.put("enabledFaces", ef);

            JSONArray alarmsArr = new JSONArray();
            for (AlarmItem a : Prefs.getAlarms(c)) alarmsArr.put(a.toJson());
            cfg.put("alarms", alarmsArr);

            JSONObject w = new JSONObject();
            w.put("battery", p.getBoolean(Prefs.KEY_W_BATTERY, true));
            w.put("ram", p.getBoolean(Prefs.KEY_W_RAM, true));
            w.put("wifi", p.getBoolean(Prefs.KEY_W_WIFI, true));
            w.put("alarm", p.getBoolean(Prefs.KEY_W_ALARM, true));
            w.put("light", p.getBoolean(Prefs.KEY_W_LIGHT, false));
            w.put("ota", p.getBoolean(Prefs.KEY_W_OTA, true));
            w.put("temp", p.getBoolean(Prefs.KEY_W_TEMP, false));
            w.put("dayprog", p.getBoolean(Prefs.KEY_W_DAYPROG, false));
            w.put("uptime", p.getBoolean(Prefs.KEY_W_UPTIME, false));
            w.put("night", p.getBoolean(Prefs.KEY_W_NIGHT, true));
            w.put("ramPct", p.getBoolean(Prefs.KEY_W_RAM_PCT, false));
            w.put("signalDbm", p.getBoolean(Prefs.KEY_W_SIGNAL_DBM, false));
            w.put("cpu", p.getBoolean(Prefs.KEY_W_CPU, false));
            w.put("storage", p.getBoolean(Prefs.KEY_W_STORAGE, false));
            w.put("yearprog", p.getBoolean(Prefs.KEY_W_YEARPROG, false));
            w.put("moon", p.getBoolean(Prefs.KEY_W_MOON, true));
            w.put("weather", p.getBoolean(Prefs.KEY_W_WEATHER, true));
            cfg.put("widgets", w);
        } catch (Exception ignored) {}
        return cfg;
    }

    private static void maybeSelfHeal(final Context c, int fails, String errMsg) {
        long now = System.currentTimeMillis();
        if (fails == 3 && !wasOfflineLogged) {
            wasOfflineLogged = true;
            ClockLogger.log(c, "wifi", "error", "Потеряна связь с сайтом", errMsg);
        }
        // Stage 1: Android WifiManager reassociate (after 5 fails, cooldown 60s)
        if (fails >= 5 && (now - lastSoftHealMs) > 60_000L) {
            lastSoftHealMs = now;
            healingNow = true;
            try {
                WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    if (!wm.isWifiEnabled()) wm.setWifiEnabled(true);
                    wm.reassociate();
                    wm.reconnect();
                }
                ClockLogger.log(c, "wifi", "warn", "Автовосстановление Wi-Fi (шаг 1)", "Переподключение WifiManager (ошибок: " + fails + ")");
            } catch (Exception ignored) {
            } finally {
                healingNow = false;
            }
        }
        // Stage 2: Root wpa_cli reassociate + route cache flush (after 9 fails, cooldown 5 min)
        else if (fails >= 9 && (now - lastRootReassocMs) > 5 * 60_000L) {
            lastRootReassocMs = now;
            healingNow = true;
            try {
                boolean ok = PowerHelper.softReassociateWifiRoot();
                ClockLogger.log(c, "wifi", ok ? "warn" : "error",
                        "Автовосстановление Wi-Fi (шаг 2)", "wpa_cli reassociate + сброс кэша маршрутов");
            } finally {
                healingNow = false;
            }
        }
        // Stage 3: Full root Wi-Fi radio bounce (after 15 fails, cooldown 15 min)
        else if (fails >= 15 && (now - lastWifiBounceMs) > 15 * 60_000L) {
            lastWifiBounceMs = now;
            healingNow = true;
            try {
                boolean ok = PowerHelper.bounceWifiRoot();
                ClockLogger.log(c, "wifi", ok ? "warn" : "error",
                        "Перезапуск Wi-Fi адаптера (шаг 3)", "svc wifi disable/enable (ошибок: " + fails + ")");
            } finally {
                healingNow = false;
            }
        }
    }

    public static void sendHeartbeat(Context c, int batPct, boolean charging, float batTemp,
                                     int ramFreeMb, int ramTotalMb, String wifiLabel, float lightLux,
                                     OnRemoteConfigListener listener) {
        lastBat = batPct; lastCharging = charging; lastBatTemp = batTemp;
        lastRamFree = ramFreeMb; lastRamTotal = ramTotalMb; lastWifi = wifiLabel; lastLux = lightLux;

        SharedPreferences p = Prefs.get(c);
        String token = p.getString(Prefs.KEY_SITE_TOKEN, null);
        if (token == null || token.length() < 8) {
            currentlyOnline = false;
            return;
        }
        if (!SYNC_IN_FLIGHT.compareAndSet(false, true)) return;

        String base = p.getString(Prefs.KEY_SITE_BASE, Prefs.DEFAULT_SITE_BASE);
        try {
            boolean dirty = p.getBoolean(Prefs.KEY_SITE_DIRTY, false);
            long dirtyAtSent = p.getLong(Prefs.KEY_SITE_DIRTY_AT, 0L);
            int knownVer = p.getInt(Prefs.KEY_SITE_CONFIG_VER, 0);

            JSONObject req = new JSONObject();
            req.put("token", token);
            req.put("battery", batPct);
            req.put("charging", charging);
            req.put("batteryTemp", batTemp);
            req.put("ramFreeMb", ramFreeMb);
            req.put("ramTotalMb", ramTotalMb);
            req.put("cpuPct", lastCpuPct);
            req.put("storageFreeGb", lastStorageFreeGb);
            req.put("wifiLabel", wifiLabel);
            req.put("wifiRssi", lastWifiRssi);
            req.put("wifiPct", lastWifiPct);
            req.put("lightLux", lightLux);
            req.put("effectiveNight", lastEffectiveNight);
            req.put("screenSleeping", lastScreenSleeping);
            req.put("clientNow", System.currentTimeMillis());
            req.put("appVersion", OtaUpdater.getLocalVersionName(c));
            req.put("versionCode", OtaUpdater.getLocalVersionCode(c));
            req.put("uptimeSec", SystemClock.elapsedRealtime() / 1000L);
            req.put("otaStatus", p.getString(Prefs.KEY_OTA_LAST_STATUS, ""));
            req.put("knownVersion", knownVer);
            req.put("failCount", FAIL_COUNT.get());

            if (dirty) {
                req.put("configDirty", true);
                req.put("baseVersion", knownVer);
                req.put("dirtyAt", dirtyAtSent);
                req.put("config", exportLocalConfig(c));
            }

            JSONArray pendingLogs = ClockLogger.peekPendingBatch(c);
            if (pendingLogs.length() > 0) {
                req.put("logs", pendingLogs);
            }

            long t0Wall = System.currentTimeMillis();
            long t0Mono = SystemClock.elapsedRealtime();
            String resp = postJson(c, base + "/api/clock/device/heartbeat", req.toString(), token);
            long t1Mono = SystemClock.elapsedRealtime();
            JSONObject j = new JSONObject(resp);
            if (!j.optBoolean("paired", true)) {
                currentlyOnline = false;
                p.edit().remove(Prefs.KEY_SITE_TOKEN).putString(Prefs.KEY_SITE_STATUS, "Отвязано").commit();
                ClockLogger.log(c, "sync", "warn", "Устройство отвязано сайтом", "Требуется повторная привязка по коду");
                return;
            }

            if (j.has("serverNow")) {
                TimeSync.applyServerSample(c, j.optLong("serverNow", 0L), t0Wall, t0Mono, t1Mono);
            }

            if (pendingLogs.length() > 0) {
                ClockLogger.ackPendingBatch(c, pendingLogs.length());
            }

            int prevFails = FAIL_COUNT.getAndSet(0);
            currentlyOnline = true;
            lastSuccessMs = System.currentTimeMillis();
            if (wasOfflineLogged || prevFails >= 3) {
                wasOfflineLogged = false;
                ClockLogger.log(c, "wifi", "ok", "Связь с сайтом восстановлена", "После " + prevFails + " ошибок");
            }
            p.edit().putString(Prefs.KEY_SITE_STATUS, "Онлайн").commit();

            int remoteVer = j.optInt("configVersion", knownVer);
            boolean configApplied = j.optBoolean("configApplied", false);
            long currentDirtyAt = p.getLong(Prefs.KEY_SITE_DIRTY_AT, 0L);
            boolean localEditInFlight = p.getBoolean(Prefs.KEY_SITE_DIRTY, false) && (currentDirtyAt != dirtyAtSent);

            if (localEditInFlight) {
                if (configApplied && remoteVer > knownVer) {
                    p.edit().putInt(Prefs.KEY_SITE_CONFIG_VER, remoteVer).commit();
                }
            } else if (configApplied) {
                p.edit().putBoolean(Prefs.KEY_SITE_DIRTY, false).putInt(Prefs.KEY_SITE_CONFIG_VER, remoteVer).commit();
            } else if (remoteVer > knownVer && j.has("config")) {
                applyRemoteConfig(c, j.getJSONObject("config"));
                p.edit()
                        .putBoolean(Prefs.KEY_SITE_DIRTY, false)
                        .putInt(Prefs.KEY_SITE_CONFIG_VER, remoteVer)
                        .commit();
                if (listener != null) listener.onConfigUpdated();
            }

            if (j.has("weather")) {
                JSONObject wx = j.optJSONObject("weather");
                if (wx != null && !wx.isNull("tempC")) {
                    String city = wx.optString("city", p.getString(Prefs.KEY_WEATHER_CITY, "Барнаул"));
                    float tempC = (float) wx.optDouble("tempC", 0.0);
                    int code = wx.optInt("weatherCode", 0);
                    String lbl = wx.optString("label", "—");
                    p.edit()
                            .putBoolean(Prefs.KEY_WEATHER_HAS, true)
                            .putString(Prefs.KEY_WEATHER_CITY, city)
                            .putFloat(Prefs.KEY_WEATHER_TEMP_C, tempC)
                            .putInt(Prefs.KEY_WEATHER_CODE, code)
                            .putString(Prefs.KEY_WEATHER_LABEL, lbl)
                            .commit();
                }
            }

            JSONArray rts = j.optJSONArray("ringtones");
            if (rts != null) {
                p.edit().putString(Prefs.KEY_RINGTONES_JSON, rts.toString()).commit();
                syncRingtonesAsync(c.getApplicationContext(), rts);
            }

            JSONArray cmds = j.optJSONArray("commands");
            if (cmds != null && listener != null) {
                for (int i = 0; i < cmds.length(); i++) {
                    JSONObject cmd = cmds.optJSONObject(i);
                    if (cmd != null) listener.onRemoteCommand(cmd);
                }
            }
        } catch (Exception e) {
            currentlyOnline = false;
            int fails = FAIL_COUNT.incrementAndGet();
            p.edit().putString(Prefs.KEY_SITE_STATUS, fails >= 3 ? "Нет связи (" + fails + ")" : "Повтор...").commit();
            maybeSelfHeal(c, fails, e.getMessage());
        } finally {
            SYNC_IN_FLIGHT.set(false);
        }
    }

    private static void applyRemoteConfig(Context c, JSONObject cfg) {
        SharedPreferences.Editor ed = Prefs.get(c).edit();
        if (cfg.has("activeFace")) ed.putInt(Prefs.KEY_FACE, cfg.optInt("activeFace", 0));
        if (cfg.has("accent")) ed.putInt(Prefs.KEY_ACCENT, cfg.optInt("accent", 1));
        if (cfg.has("brightness")) ed.putFloat(Prefs.KEY_BRIGHTNESS, (float) cfg.optDouble("brightness", 0.72));
        if (cfg.has("nightMode")) ed.putBoolean(Prefs.KEY_NIGHT_MODE, cfg.optBoolean("nightMode", false));
        if (cfg.has("showSeconds")) ed.putBoolean(Prefs.KEY_SHOW_SECONDS, cfg.optBoolean("showSeconds", true));
        if (cfg.has("colonMode")) ed.putString(Prefs.KEY_COLON_MODE, cfg.optString("colonMode", "gentle"));
        if (cfg.has("autoStartOnBoot")) ed.putBoolean(Prefs.KEY_AUTO_START_BOOT, cfg.optBoolean("autoStartOnBoot", true));
        if (cfg.has("otaAutoCheck")) {
            boolean chk = cfg.optBoolean("otaAutoCheck", true);
            ed.putBoolean(Prefs.KEY_OTA_AUTO_CHECK, chk);
            ed.putBoolean(Prefs.KEY_OTA_AUTO, chk);
        }
        if (cfg.has("otaAutoUpdate")) ed.putBoolean(Prefs.KEY_OTA_AUTO_UPDATE, cfg.optBoolean("otaAutoUpdate", true));
        if (cfg.has("otaIntervalHours")) ed.putInt(Prefs.KEY_OTA_INTERVAL_HOURS, cfg.optInt("otaIntervalHours", 6));

        // v1.3.0 config fields
        if (cfg.has("autoBrightness")) ed.putBoolean(Prefs.KEY_AUTO_BRIGHTNESS, cfg.optBoolean("autoBrightness", false));
        if (cfg.has("autoNightDark")) ed.putBoolean(Prefs.KEY_AUTO_NIGHT_DARK, cfg.optBoolean("autoNightDark", false));
        if (cfg.has("nightLuxThreshold")) ed.putInt(Prefs.KEY_NIGHT_LUX_THRESHOLD, Math.max(0, Math.min(40, cfg.optInt("nightLuxThreshold", 3))));
        if (cfg.has("nightScheduleEnabled")) ed.putBoolean(Prefs.KEY_NIGHT_SCHEDULE_ENABLED, cfg.optBoolean("nightScheduleEnabled", false));
        if (cfg.has("nightStart")) ed.putString(Prefs.KEY_NIGHT_START, cfg.optString("nightStart", "23:00"));
        if (cfg.has("nightEnd")) ed.putString(Prefs.KEY_NIGHT_END, cfg.optString("nightEnd", "07:00"));
        if (cfg.has("screenOffScheduleEnabled")) ed.putBoolean(Prefs.KEY_SCREEN_OFF_SCHEDULE_ENABLED, cfg.optBoolean("screenOffScheduleEnabled", false));
        if (cfg.has("screenOffStart")) ed.putString(Prefs.KEY_SCREEN_OFF_START, cfg.optString("screenOffStart", "01:00"));
        if (cfg.has("screenOffEnd")) ed.putString(Prefs.KEY_SCREEN_OFF_END, cfg.optString("screenOffEnd", "06:30"));
        if (cfg.has("screenOffManual")) ed.putBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, cfg.optBoolean("screenOffManual", false));
        if (cfg.has("soundWakeEnabled")) ed.putBoolean(Prefs.KEY_SOUND_WAKE_ENABLED, cfg.optBoolean("soundWakeEnabled", false));
        if (cfg.has("soundWakeMode")) ed.putString(Prefs.KEY_SOUND_WAKE_MODE, cfg.optString("soundWakeMode", "snap"));
        if (cfg.has("soundWakeSensitivity")) ed.putInt(Prefs.KEY_SOUND_WAKE_SENS, Math.max(1, Math.min(100, cfg.optInt("soundWakeSensitivity", 65))));
        if (cfg.has("soundWakeHoldSec")) ed.putInt(Prefs.KEY_SOUND_WAKE_HOLD_SEC, Math.max(10, Math.min(300, cfg.optInt("soundWakeHoldSec", 30))));
        if (cfg.has("showConnOverlay")) ed.putBoolean(Prefs.KEY_SHOW_CONN_OVERLAY, cfg.optBoolean("showConnOverlay", true));
        if (cfg.has("weatherCity")) ed.putString(Prefs.KEY_WEATHER_CITY, cfg.optString("weatherCity", "Барнаул"));
        if (cfg.has("weatherLat")) ed.putFloat(Prefs.KEY_WEATHER_LAT, (float) cfg.optDouble("weatherLat", 53.3548));
        if (cfg.has("weatherLon")) ed.putFloat(Prefs.KEY_WEATHER_LON, (float) cfg.optDouble("weatherLon", 83.7698));

        JSONArray ef = cfg.optJSONArray("enabledFaces");
        if (ef != null && ef.length() > 0) {
            List<Integer> list = new ArrayList<Integer>();
            for (int i = 0; i < ef.length(); i++) list.add(ef.optInt(i));
            ed.commit();
            Prefs.setEnabledFaces(c, list);
            ed = Prefs.get(c).edit();
        }

        JSONArray alarmsArr = cfg.optJSONArray("alarms");
        if (alarmsArr != null) {
            List<AlarmItem> list = new ArrayList<AlarmItem>();
            for (int i = 0; i < alarmsArr.length(); i++) {
                list.add(AlarmItem.fromJson(alarmsArr.optJSONObject(i)));
            }
            ed.commit();
            Prefs.setAlarmsInternal(c, list);
            ed = Prefs.get(c).edit();
        } else {
            JSONObject al = cfg.optJSONObject("alarm");
            if (al != null) {
                if (al.has("enabled")) ed.putBoolean(Prefs.KEY_ALARM_ENABLED, al.optBoolean("enabled"));
                if (al.has("hour")) ed.putInt(Prefs.KEY_ALARM_HOUR, al.optInt("hour"));
                if (al.has("minute")) ed.putInt(Prefs.KEY_ALARM_MIN, al.optInt("minute"));
                if (al.has("sunrise")) ed.putBoolean(Prefs.KEY_ALARM_SUNRISE, al.optBoolean("sunrise"));
                if (al.has("vibrate")) ed.putBoolean(Prefs.KEY_ALARM_VIBRATE, al.optBoolean("vibrate"));
                if (al.has("snoozeMin")) ed.putInt(Prefs.KEY_ALARM_SNOOZE_MIN, al.optInt("snoozeMin"));
            }
        }

        JSONObject w = cfg.optJSONObject("widgets");
        if (w != null) {
            if (w.has("battery")) ed.putBoolean(Prefs.KEY_W_BATTERY, w.optBoolean("battery"));
            if (w.has("ram")) ed.putBoolean(Prefs.KEY_W_RAM, w.optBoolean("ram"));
            if (w.has("wifi")) ed.putBoolean(Prefs.KEY_W_WIFI, w.optBoolean("wifi"));
            if (w.has("alarm")) ed.putBoolean(Prefs.KEY_W_ALARM, w.optBoolean("alarm"));
            if (w.has("light")) ed.putBoolean(Prefs.KEY_W_LIGHT, w.optBoolean("light"));
            if (w.has("ota")) ed.putBoolean(Prefs.KEY_W_OTA, w.optBoolean("ota"));
            if (w.has("temp")) ed.putBoolean(Prefs.KEY_W_TEMP, w.optBoolean("temp"));
            if (w.has("dayprog")) ed.putBoolean(Prefs.KEY_W_DAYPROG, w.optBoolean("dayprog"));
            if (w.has("uptime")) ed.putBoolean(Prefs.KEY_W_UPTIME, w.optBoolean("uptime"));
            if (w.has("night")) ed.putBoolean(Prefs.KEY_W_NIGHT, w.optBoolean("night"));
            if (w.has("ramPct")) ed.putBoolean(Prefs.KEY_W_RAM_PCT, w.optBoolean("ramPct"));
            if (w.has("signalDbm")) ed.putBoolean(Prefs.KEY_W_SIGNAL_DBM, w.optBoolean("signalDbm"));
            if (w.has("cpu")) ed.putBoolean(Prefs.KEY_W_CPU, w.optBoolean("cpu"));
            if (w.has("storage")) ed.putBoolean(Prefs.KEY_W_STORAGE, w.optBoolean("storage"));
            if (w.has("yearprog")) ed.putBoolean(Prefs.KEY_W_YEARPROG, w.optBoolean("yearprog"));
            if (w.has("moon")) ed.putBoolean(Prefs.KEY_W_MOON, w.optBoolean("moon"));
            if (w.has("weather")) ed.putBoolean(Prefs.KEY_W_WEATHER, w.optBoolean("weather"));
        }

        ed.commit();
        AlarmHelper.scheduleAlarm(c);
        AlarmHelper.scheduleOtaCheck(c);
        AlarmHelper.scheduleWatchdog(c);
    }

    public static File getRingtonesDir(Context c) {
        File dir = new File(c.getFilesDir(), "ringtones");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static File findLocalRingtoneFile(Context c, String rtId) {
        if (rtId == null || rtId.length() == 0 || "default".equals(rtId)) return null;
        File dir = getRingtonesDir(c);
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            String n = f.getName();
            if (n.startsWith(rtId + ".")) return f;
        }
        return null;
    }

    public static void syncRingtonesAsync(final Context c, final JSONArray remoteList) {
        if (remoteList == null) return;
        if (!RINGTONE_SYNCING.compareAndSet(false, true)) return;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    SharedPreferences p = Prefs.get(c);
                    String token = p.getString(Prefs.KEY_SITE_TOKEN, null);
                    String base = p.getString(Prefs.KEY_SITE_BASE, Prefs.DEFAULT_SITE_BASE);
                    if (token == null || token.length() < 8) return;

                    File dir = getRingtonesDir(c);
                    Set<String> keepIds = new HashSet<String>();
                    for (int i = 0; i < remoteList.length(); i++) {
                        JSONObject j = remoteList.optJSONObject(i);
                        if (j == null) continue;
                        String id = j.optString("id", "");
                        String ext = j.optString("ext", ".mp3");
                        String sha = j.optString("sha256", "");
                        if (id.length() == 0) continue;
                        keepIds.add(id);
                        File target = new File(dir, id + ext);
                        boolean needDownload = !target.exists() || target.length() < 128;
                        if (!needDownload && sha.length() == 64) {
                            try {
                                needDownload = !OtaUpdater.sha256File(target).equalsIgnoreCase(sha);
                            } catch (Exception e) {
                                needDownload = true;
                            }
                        }
                        if (needDownload && OtaUpdater.hasModernCurl()) {
                            File tmp = new File(dir, id + ext + ".part");
                            try {
                                OtaUpdater.downloadFileWithCurl(
                                        base + "/api/clock/device/ringtones/" + id,
                                        tmp, "X-Clock-Token", token, 4
                                );
                                if (sha.length() == 64 && !OtaUpdater.sha256File(tmp).equalsIgnoreCase(sha)) {
                                    tmp.delete();
                                } else {
                                    if (target.exists()) target.delete();
                                    tmp.renameTo(target);
                                }
                            } catch (Exception ignored) {
                                if (tmp.exists()) tmp.delete();
                            }
                        }
                    }
                    File[] local = dir.listFiles();
                    if (local != null) {
                        for (File f : local) {
                            String n = f.getName();
                            int dot = n.indexOf('.');
                            String idPart = dot > 0 ? n.substring(0, dot) : n;
                            if (!n.endsWith(".part") && !keepIds.contains(idPart)) {
                                f.delete();
                            }
                        }
                    }
                } finally {
                    RINGTONE_SYNCING.set(false);
                }
            }
        }).start();
    }

    public static String uploadLocalRingtone(Context c, String fileName, byte[] data, String mime) throws Exception {
        SharedPreferences p = Prefs.get(c);
        String token = p.getString(Prefs.KEY_SITE_TOKEN, null);
        if (token == null || token.length() < 8) {
            throw new Exception("Сначала подключите сайт в Настройках");
        }
        String base = p.getString(Prefs.KEY_SITE_BASE, Prefs.DEFAULT_SITE_BASE);
        JSONObject req = new JSONObject();
        req.put("name", fileName);
        req.put("mime", mime != null ? mime : "audio/mpeg");
        req.put("dataBase64", Base64.encodeToString(data, Base64.NO_WRAP));

        String resp = postJson(c, base + "/api/clock/device/ringtones", req.toString(), token);
        JSONObject j = new JSONObject(resp);
        if (!j.optBoolean("ok", false)) {
            throw new Exception(j.optString("error", "Ошибка загрузки"));
        }
        JSONObject rt = j.optJSONObject("ringtone");
        if (rt == null) throw new Exception("Пустой ответ сервера");
        String id = rt.getString("id");
        String ext = rt.optString("ext", ".mp3");

        File out = new File(getRingtonesDir(c), id + ext);
        FileOutputStream fos = new FileOutputStream(out);
        fos.write(data);
        fos.flush();
        fos.close();

        JSONArray rtsArr = j.optJSONArray("ringtones");
        SharedPreferences.Editor ed = p.edit();
        if (rtsArr != null) {
            ed.putString(Prefs.KEY_RINGTONES_JSON, rtsArr.toString());
        } else {
            JSONArray cur = Prefs.getRingtonesJson(c);
            cur.put(rt);
            ed.putString(Prefs.KEY_RINGTONES_JSON, cur.toString());
        }
        int newVer = j.optInt("configVersion", -1);
        if (newVer > 0 && !p.getBoolean(Prefs.KEY_SITE_DIRTY, false)) {
            ed.putInt(Prefs.KEY_SITE_CONFIG_VER, newVer);
        }
        ed.commit();
        ClockLogger.log(c, "alarm", "ok", "Загружена мелодия", fileName);
        return id;
    }

    public static void deleteRemoteRingtone(Context c, String rtId) throws Exception {
        SharedPreferences p = Prefs.get(c);
        String token = p.getString(Prefs.KEY_SITE_TOKEN, null);
        if (token == null || token.length() < 8) {
            throw new Exception("Сначала подключите сайт в Настройках");
        }
        String base = p.getString(Prefs.KEY_SITE_BASE, Prefs.DEFAULT_SITE_BASE);
        synchronized (SYNC_LOCK) {
            URL u = new URL(base + "/api/clock/device/ringtones/" + rtId);
            String host = u.getHost();
            int port = u.getPort() > 0 ? u.getPort() : ("https".equalsIgnoreCase(u.getProtocol()) ? 443 : 80);
            String ip = resolveHostFresh(host);
            String resolveTarget = (ip != null && ip.contains(":")) ? ("[" + ip + "]") : ip;
            File respFile = new File(c.getCacheDir(), "sync_del_" + Thread.currentThread().getId() + ".json");

            List<String> cmd = new ArrayList<String>();
            cmd.add(OtaUpdater.CURL_BIN);
            cmd.add("-sS");
            cmd.add("-k");
            cmd.add("--connect-timeout"); cmd.add("8");
            cmd.add("--max-time"); cmd.add("15");
            cmd.add("-X"); cmd.add("DELETE");
            cmd.add("-H"); cmd.add("X-Clock-Token: " + token);
            cmd.add("--resolve"); cmd.add(host + ":" + port + ":" + resolveTarget);
            cmd.add("-o"); cmd.add(respFile.getAbsolutePath());
            cmd.add(u.toString());

            Process proc = Runtime.getRuntime().exec(cmd.toArray(new String[0]));
            int rc = waitForWithTimeout(proc, 18_000L);
            if (rc != 0) {
                respFile.delete();
                throw new Exception("curl(" + rc + ")");
            }
            FileInputStream fis = new FileInputStream(respFile);
            ByteArrayOutputStream rbuf = new ByteArrayOutputStream();
            byte[] tmp = new byte[512];
            int n;
            while ((n = fis.read(tmp)) != -1) rbuf.write(tmp, 0, n);
            fis.close();
            respFile.delete();
            JSONObject j = new JSONObject(new String(rbuf.toByteArray(), "UTF-8"));
            if (!j.optBoolean("ok", false)) {
                throw new Exception(j.optString("error", "Ошибка удаления"));
            }
            File local = findLocalRingtoneFile(c, rtId);
            if (local != null && local.exists()) local.delete();
            if (j.has("weather")) {
                JSONObject wx = j.optJSONObject("weather");
                if (wx != null && !wx.isNull("tempC")) {
                    String city = wx.optString("city", p.getString(Prefs.KEY_WEATHER_CITY, "Барнаул"));
                    float tempC = (float) wx.optDouble("tempC", 0.0);
                    int code = wx.optInt("weatherCode", 0);
                    String lbl = wx.optString("label", "—");
                    p.edit()
                            .putBoolean(Prefs.KEY_WEATHER_HAS, true)
                            .putString(Prefs.KEY_WEATHER_CITY, city)
                            .putFloat(Prefs.KEY_WEATHER_TEMP_C, tempC)
                            .putInt(Prefs.KEY_WEATHER_CODE, code)
                            .putString(Prefs.KEY_WEATHER_LABEL, lbl)
                            .commit();
                }
            }

            JSONArray rts = j.optJSONArray("ringtones");
            if (rts != null) p.edit().putString(Prefs.KEY_RINGTONES_JSON, rts.toString()).commit();
            if (j.has("config")) applyRemoteConfig(c, j.getJSONObject("config"));
            int newVer = j.optInt("configVersion", -1);
            if (newVer > 0) p.edit().putInt(Prefs.KEY_SITE_CONFIG_VER, newVer).putBoolean(Prefs.KEY_SITE_DIRTY, false).commit();
            ClockLogger.log(c, "alarm", "ok", "Удалена мелодия", rtId);
        }
    }

    public static void handleTestAlarmCommand(Context c, JSONObject cmd) {
        Intent ring = new Intent(c, AlarmRingActivity.class);
        ring.putExtra("alarm_label", cmd.optString("label", "Тест звонка"));
        ring.putExtra("alarm_ringtone_id", cmd.optString("ringtoneId", "default"));
        ring.putExtra("alarm_sunrise", cmd.optBoolean("sunrise", false));
        ring.putExtra("alarm_vibrate", cmd.optBoolean("vibrate", true));
        ring.putExtra("alarm_snooze_min", 5);
        ring.putExtra("is_test", true);
        ring.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        c.startActivity(ring);
        ClockLogger.log(c, "web", "alarm", "ok", "Тест звонка запущен", cmd.optString("label", "Тест звонка"));
    }
}
