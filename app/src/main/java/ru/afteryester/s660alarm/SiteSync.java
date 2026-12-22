package ru.afteryester.s660alarm;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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

/**
 * Two-way real-time sync between Lenovo S660 Clock and afteryester.ru/services/clock
 * using static curl 8.21 + OpenSSL 3.5.7 (TLS 1.3).
 */
public class SiteSync {
    public interface OnRemoteConfigListener {
        void onConfigUpdated();
        void onRemoteCommand(JSONObject cmd);
    }

    private static final Object SYNC_LOCK = new Object();
    private static final AtomicBoolean RINGTONE_SYNCING = new AtomicBoolean(false);
    private static volatile long lastPushScheduled = 0L;

    // Cached latest telemetry for immediate pushSoon() calls
    public static volatile int lastBat = 80;
    public static volatile boolean lastCharging = false;
    public static volatile float lastBatTemp = 28f;
    public static volatile int lastRamFree = 500;
    public static volatile int lastRamTotal = 964;
    public static volatile String lastWifi = "Wi-Fi";
    public static volatile int lastWifiRssi = -100;
    public static volatile int lastWifiPct = 0;
    public static volatile float lastLux = -1f;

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

    public static String postJson(Context c, String urlStr, String jsonBody, String token) throws Exception {
        synchronized (SYNC_LOCK) {
            URL u = new URL(urlStr);
            String host = u.getHost();
            int port = u.getPort() > 0 ? u.getPort() : ("https".equalsIgnoreCase(u.getProtocol()) ? 443 : 80);
            String ip = InetAddress.getByName(host).getHostAddress();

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
            cmd.add("--connect-timeout"); cmd.add("8");
            cmd.add("--max-time"); cmd.add("20");
            cmd.add("-X"); cmd.add("POST");
            cmd.add("-H"); cmd.add("Content-Type: application/json");
            if (token != null && token.length() > 0) {
                cmd.add("-H"); cmd.add("X-Clock-Token: " + token);
            }
            cmd.add("--resolve"); cmd.add(host + ":" + port + ":" + ip);
            cmd.add("--data-binary"); cmd.add("@" + bodyFile.getAbsolutePath());
            cmd.add("-o"); cmd.add(respFile.getAbsolutePath());
            cmd.add(urlStr);

            Process p = Runtime.getRuntime().exec(cmd.toArray(new String[0]));
            InputStream es = p.getErrorStream();
            ByteArrayOutputStream ebuf = new ByteArrayOutputStream();
            byte[] tmp = new byte[512];
            int n;
            while ((n = es.read(tmp)) != -1) ebuf.write(tmp, 0, n);
            int rc = p.waitFor();
            bodyFile.delete();

            if (rc != 0) {
                respFile.delete();
                throw new Exception("curl(" + rc + "): " + new String(ebuf.toByteArray(), "UTF-8").trim());
            }
            FileInputStream fis = new FileInputStream(respFile);
            ByteArrayOutputStream rbuf = new ByteArrayOutputStream();
            byte[] rb = new byte[2048];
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
            cfg.put("widgets", w);
        } catch (Exception ignored) {}
        return cfg;
    }

    public static void sendHeartbeat(Context c, int batPct, boolean charging, float batTemp,
                                     int ramFreeMb, int ramTotalMb, String wifiLabel, float lightLux,
                                     OnRemoteConfigListener listener) {
        lastBat = batPct; lastCharging = charging; lastBatTemp = batTemp;
        lastRamFree = ramFreeMb; lastRamTotal = ramTotalMb; lastWifi = wifiLabel; lastLux = lightLux;

        SharedPreferences p = Prefs.get(c);
        String token = p.getString(Prefs.KEY_SITE_TOKEN, null);
        if (token == null || token.length() < 8) return;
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
            req.put("cpuPct", 0);
            req.put("wifiLabel", wifiLabel);
            req.put("wifiRssi", lastWifiRssi);
            req.put("wifiPct", lastWifiPct);
            req.put("lightLux", lightLux);
            req.put("clientNow", System.currentTimeMillis());
            req.put("appVersion", OtaUpdater.getLocalVersionName(c));
            req.put("versionCode", OtaUpdater.getLocalVersionCode(c));
            req.put("uptimeSec", SystemClock.elapsedRealtime() / 1000L);
            req.put("otaStatus", p.getString(Prefs.KEY_OTA_LAST_STATUS, ""));
            req.put("knownVersion", knownVer);

            if (dirty) {
                req.put("configDirty", true);
                req.put("baseVersion", knownVer);
                req.put("dirtyAt", dirtyAtSent);
                req.put("config", exportLocalConfig(c));
            }

            String resp = postJson(c, base + "/api/clock/device/heartbeat", req.toString(), token);
            JSONObject j = new JSONObject(resp);
            if (!j.optBoolean("paired", true)) {
                p.edit().remove(Prefs.KEY_SITE_TOKEN).putString(Prefs.KEY_SITE_STATUS, "Отвязано").commit();
                return;
            }
            p.edit().putString(Prefs.KEY_SITE_STATUS, "Онлайн").commit();

            int remoteVer = j.optInt("configVersion", knownVer);
            boolean configApplied = j.optBoolean("configApplied", false);
            long currentDirtyAt = p.getLong(Prefs.KEY_SITE_DIRTY_AT, 0L);
            boolean localEditInFlight = p.getBoolean(Prefs.KEY_SITE_DIRTY, false) && (currentDirtyAt != dirtyAtSent);

            if (localEditInFlight) {
                // User made a newer local edit while this heartbeat was in flight; keep dirty=true so next push sends it!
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
            p.edit().putString(Prefs.KEY_SITE_STATUS, "Нет связи").commit();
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
        }

        ed.commit();
        AlarmHelper.scheduleAlarm(c);
        AlarmHelper.scheduleOtaCheck(c);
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
                    // Prune deleted ringtones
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

        // Save local copy immediately so phone can play it right away
        File out = new File(getRingtonesDir(c), id + ext);
        FileOutputStream fos = new FileOutputStream(out);
        fos.write(data);
        fos.flush();
        fos.close();

        // Add to local ringtone list cache and sync bumped configVersion so next edit doesn't conflict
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
            String ip = InetAddress.getByName(host).getHostAddress();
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
            InputStream es = proc.getErrorStream();
            ByteArrayOutputStream ebuf = new ByteArrayOutputStream();
            byte[] tmp = new byte[512];
            int n;
            while ((n = es.read(tmp)) != -1) ebuf.write(tmp, 0, n);
            int rc = proc.waitFor();
            if (rc != 0) {
                respFile.delete();
                throw new Exception("curl(" + rc + ")");
            }
            FileInputStream fis = new FileInputStream(respFile);
            ByteArrayOutputStream rbuf = new ByteArrayOutputStream();
            while ((n = fis.read(tmp)) != -1) rbuf.write(tmp, 0, n);
            fis.close();
            respFile.delete();
            JSONObject j = new JSONObject(new String(rbuf.toByteArray(), "UTF-8"));
            if (!j.optBoolean("ok", false)) {
                throw new Exception(j.optString("error", "Ошибка удаления"));
            }
            File local = findLocalRingtoneFile(c, rtId);
            if (local != null && local.exists()) local.delete();
            JSONArray rts = j.optJSONArray("ringtones");
            if (rts != null) p.edit().putString(Prefs.KEY_RINGTONES_JSON, rts.toString()).commit();
            if (j.has("config")) applyRemoteConfig(c, j.getJSONObject("config"));
            int newVer = j.optInt("configVersion", -1);
            if (newVer > 0) p.edit().putInt(Prefs.KEY_SITE_CONFIG_VER, newVer).putBoolean(Prefs.KEY_SITE_DIRTY, false).commit();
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
    }
}
