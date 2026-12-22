package ru.afteryester.s660alarm;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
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
import java.util.List;

/**
 * Syncs Lenovo S660 Clock with afteryester.ru/services/clock admin panel
 * using static curl 8.21 + OpenSSL 3.5.7 (TLS 1.3).
 */
public class SiteSync {
    public interface OnRemoteConfigListener {
        void onConfigUpdated();
        void onRemoteCommand(String type);
    }

    public static String postJson(Context c, String urlStr, String jsonBody, String token) throws Exception {
        URL u = new URL(urlStr);
        String host = u.getHost();
        int port = u.getPort() > 0 ? u.getPort() : ("https".equalsIgnoreCase(u.getProtocol()) ? 443 : 80);
        String ip = InetAddress.getByName(host).getHostAddress();

        File bodyFile = new File(c.getCacheDir(), "sync_req.json");
        File respFile = new File(c.getCacheDir(), "sync_resp.json");
        FileOutputStream fos = new FileOutputStream(bodyFile);
        fos.write(jsonBody.getBytes("UTF-8"));
        fos.flush();
        fos.close();

        List<String> cmd = new ArrayList<String>();
        cmd.add(OtaUpdater.CURL_BIN);
        cmd.add("-sS");
        cmd.add("-k");
        cmd.add("--connect-timeout"); cmd.add("8");
        cmd.add("--max-time"); cmd.add("12");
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
                            .putString(Prefs.KEY_SITE_STATUS, "Подключено")
                            .commit();
                    if (j.has("config")) applyRemoteConfig(c, j.getJSONObject("config"));
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static void sendHeartbeat(Context c, int batPct, boolean charging, float batTemp,
                                     int ramFreeMb, int ramTotalMb, String wifiLabel, float lightLux,
                                     OnRemoteConfigListener listener) {
        SharedPreferences p = Prefs.get(c);
        String token = p.getString(Prefs.KEY_SITE_TOKEN, null);
        if (token == null || token.length() < 8) return;
        String base = p.getString(Prefs.KEY_SITE_BASE, Prefs.DEFAULT_SITE_BASE);

        try {
            JSONObject req = new JSONObject();
            req.put("token", token);
            req.put("battery", batPct);
            req.put("charging", charging);
            req.put("batteryTemp", batTemp);
            req.put("ramFreeMb", ramFreeMb);
            req.put("ramTotalMb", ramTotalMb);
            req.put("cpuPct", 0);
            req.put("wifiLabel", wifiLabel);
            req.put("lightLux", lightLux);
            req.put("appVersion", OtaUpdater.getLocalVersionName(c));
            req.put("versionCode", OtaUpdater.getLocalVersionCode(c));
            req.put("uptimeSec", SystemClock.elapsedRealtime() / 1000L);
            req.put("otaStatus", p.getString(Prefs.KEY_OTA_LAST_STATUS, ""));

            String resp = postJson(c, base + "/api/clock/device/heartbeat", req.toString(), token);
            JSONObject j = new JSONObject(resp);
            if (!j.optBoolean("paired", true)) {
                p.edit().remove(Prefs.KEY_SITE_TOKEN).putString(Prefs.KEY_SITE_STATUS, "Отвязано").commit();
                return;
            }
            p.edit().putString(Prefs.KEY_SITE_STATUS, "Онлайн").commit();

            int remoteVer = j.optInt("configVersion", 0);
            int localVer = p.getInt(Prefs.KEY_SITE_CONFIG_VER, 0);
            if (remoteVer > localVer && j.has("config")) {
                applyRemoteConfig(c, j.getJSONObject("config"));
                p.edit().putInt(Prefs.KEY_SITE_CONFIG_VER, remoteVer).commit();
                if (listener != null) listener.onConfigUpdated();
            }

            JSONArray cmds = j.optJSONArray("commands");
            if (cmds != null && listener != null) {
                for (int i = 0; i < cmds.length(); i++) {
                    JSONObject cmd = cmds.getJSONObject(i);
                    listener.onRemoteCommand(cmd.optString("type", ""));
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

        JSONArray ef = cfg.optJSONArray("enabledFaces");
        if (ef != null && ef.length() > 0) {
            List<Integer> list = new ArrayList<Integer>();
            for (int i = 0; i < ef.length(); i++) list.add(ef.optInt(i));
            ed.commit();
            Prefs.setEnabledFaces(c, list);
            ed = Prefs.get(c).edit();
        }

        JSONObject al = cfg.optJSONObject("alarm");
        if (al != null) {
            if (al.has("enabled")) ed.putBoolean(Prefs.KEY_ALARM_ENABLED, al.optBoolean("enabled"));
            if (al.has("hour")) ed.putInt(Prefs.KEY_ALARM_HOUR, al.optInt("hour"));
            if (al.has("minute")) ed.putInt(Prefs.KEY_ALARM_MIN, al.optInt("minute"));
            if (al.has("sunrise")) ed.putBoolean(Prefs.KEY_ALARM_SUNRISE, al.optBoolean("sunrise"));
            if (al.has("vibrate")) ed.putBoolean(Prefs.KEY_ALARM_VIBRATE, al.optBoolean("vibrate"));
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
    }
}
