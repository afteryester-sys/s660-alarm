package ru.afteryester.s660alarm;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;

public class OtaUpdater {
    public interface Callback {
        void onStatus(String msg);
        void onUpdateAvailable(UpdateInfo info);
        void onDone(boolean updated, String msg);
    }

    public static class UpdateInfo {
        public final int versionCode;
        public final String versionName;
        public final String apkUrl;
        public final String sha256;
        public final String notes;
        public final String source;

        public UpdateInfo(int vc, String vn, String url, String sha, String notes, String source) {
            this.versionCode = vc;
            this.versionName = vn;
            this.apkUrl = url;
            this.sha256 = sha;
            this.notes = notes;
            this.source = source;
        }
    }

    public static int getLocalVersionCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionCode;
        } catch (Exception e) {
            return 1;
        }
    }

    public static String getLocalVersionName(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName;
        } catch (Exception e) {
            return "1.0.0";
        }
    }

    private static HttpURLConnection openConnection(String urlStr) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(25_000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "S660-Alarm/1.0");
        if (conn instanceof HttpsURLConnection) {
            ((HttpsURLConnection) conn).setSSLSocketFactory(new Tls12SocketFactory(true));
        }
        return conn;
    }

    private static String fetchString(String urlStr) throws Exception {
        HttpURLConnection conn = openConnection(urlStr);
        try {
            int code = conn.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc != null) return fetchString(loc);
            }
            if (code != 200) throw new Exception("HTTP " + code);
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            in.close();
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    private static void saveStatus(Context c, String msg) {
        String ts = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        Prefs.get(c).edit()
                .putString(Prefs.KEY_OTA_LAST_CHECK, ts)
                .putString(Prefs.KEY_OTA_LAST_STATUS, msg)
                .commit();
    }

    public static UpdateInfo checkForUpdate(Context c, Callback cb) {
        SharedPreferences p = Prefs.get(c);
        String ghUrl = p.getString(Prefs.KEY_OTA_GITHUB_URL, Prefs.DEFAULT_GITHUB_MANIFEST);
        String vpsUrl = p.getString(Prefs.KEY_OTA_VPS_URL, Prefs.DEFAULT_VPS_MANIFEST);
        int localCode = getLocalVersionCode(c);

        String[][] sources = new String[][] {
                { "GitHub", ghUrl },
                { "VPS РФ", vpsUrl }
        };

        String lastErr = "Нет сети";
        for (String[] s : sources) {
            String name = s[0];
            String url = s[1];
            if (url == null || url.trim().length() == 0) continue;
            if (cb != null) cb.onStatus("Проверяю " + name + "...");
            try {
                String body = fetchString(url);
                JSONObject j = new JSONObject(body);
                int vc = j.getInt("versionCode");
                String vn = j.optString("versionName", "?");
                String apkUrl = j.getString("apkUrl");
                String sha = j.optString("sha256", "");
                String notes = j.optString("notes", "");
                if (vc > localCode) {
                    UpdateInfo info = new UpdateInfo(vc, vn, apkUrl, sha, notes, name);
                    saveStatus(c, "Доступно v" + vn + " (" + name + ")");
                    if (cb != null) cb.onUpdateAvailable(info);
                    return info;
                } else {
                    String okMsg = "Актуально v" + getLocalVersionName(c) + " (" + name + ")";
                    saveStatus(c, okMsg);
                    if (cb != null) cb.onDone(false, okMsg);
                    return null;
                }
            } catch (Exception e) {
                lastErr = name + ": " + e.getMessage();
            }
        }
        String errMsg = "Ошибка: " + lastErr;
        saveStatus(c, errMsg);
        if (cb != null) cb.onDone(false, errMsg);
        return null;
    }

    public static void checkAndMaybeInstall(Context c, boolean autoInstall, Callback cb) {
        UpdateInfo info = checkForUpdate(c, cb);
        if (info != null && autoInstall) {
            downloadAndInstall(c, info, cb);
        }
    }

    public static void downloadAndInstall(Context c, UpdateInfo info, Callback cb) {
        File tmpFile = new File("/cache/s660_alarm_update.apk");
        File fallbackFile = new File(c.getCacheDir(), "s660_alarm_update.apk");
        File outFile = fallbackFile;

        try {
            if (cb != null) cb.onStatus("Скачиваю v" + info.versionName + "...");
            HttpURLConnection conn = openConnection(info.apkUrl);
            int code = conn.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc != null) conn = openConnection(loc);
                code = conn.getResponseCode();
            }
            if (code != 200) throw new Exception("HTTP " + code);

            InputStream in = conn.getInputStream();
            FileOutputStream fos = new FileOutputStream(outFile);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            int n;
            long total = 0;
            while ((n = in.read(buf)) != -1) {
                fos.write(buf, 0, n);
                md.update(buf, 0, n);
                total += n;
            }
            fos.flush();
            fos.close();
            in.close();
            conn.disconnect();

            if (total < 10_000) throw new Exception("Файл слишком маленький (" + total + "B)");

            StringBuilder hex = new StringBuilder();
            for (byte b : md.digest()) hex.append(String.format("%02x", b));
            String actualSha = hex.toString();

            if (info.sha256 != null && info.sha256.length() == 64) {
                if (!actualSha.equalsIgnoreCase(info.sha256.trim())) {
                    outFile.delete();
                    throw new Exception("SHA-256 не совпал!");
                }
            }

            if (cb != null) cb.onStatus("Устанавливаю v" + info.versionName + "...");
            boolean installed = installViaRoot(outFile.getAbsolutePath());
            if (installed) {
                saveStatus(c, "Обновлено до v" + info.versionName);
                if (cb != null) cb.onDone(true, "Установлено v" + info.versionName);
            } else {
                // Fallback to manual Android installer
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(Uri.fromFile(outFile), "application/vnd.android.package-archive");
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(intent);
                if (cb != null) cb.onDone(false, "Открыт установщик Android");
            }
        } catch (Exception e) {
            String err = "Ошибка обновления: " + e.getMessage();
            saveStatus(c, err);
            if (cb != null) cb.onDone(false, err);
        }
    }

    private static boolean installViaRoot(String apkPath) {
        try {
            Process p = Runtime.getRuntime().exec("su");
            DataOutputStream os = new DataOutputStream(p.getOutputStream());
            os.writeBytes("chmod 644 " + apkPath + "\n");
            os.writeBytes("cp " + apkPath + " /data/local/tmp/s660_alarm_update.apk\n");
            os.writeBytes("chmod 644 /data/local/tmp/s660_alarm_update.apk\n");
            os.writeBytes("pm install -r /data/local/tmp/s660_alarm_update.apk\n");
            os.writeBytes("rm -f /data/local/tmp/s660_alarm_update.apk\n");
            os.writeBytes("am start -n ru.afteryester.s660alarm/.MainActivity\n");
            os.writeBytes("exit\n");
            os.flush();
            os.close();
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }
}
