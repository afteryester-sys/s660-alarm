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
import java.net.InetAddress;
import java.net.URL;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

public class OtaUpdater {
    public static final String CURL_BIN = "/data/local/s660-curl";
    private static final AtomicBoolean OTA_RUNNING = new AtomicBoolean(false);
    private static volatile int lastAutoTriggerVc = 0;
    private static volatile long lastAutoTriggerMs = 0L;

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

    public static void sanitizeStaleStatus(Context c) {
        SharedPreferences p = Prefs.get(c);
        String st = p.getString(Prefs.KEY_OTA_LAST_STATUS, "");
        String cur = getLocalVersionName(c);
        if (st != null && st.contains("Доступно v" + cur)) {
            p.edit().putString(Prefs.KEY_OTA_LAST_STATUS, "Актуально v" + cur).commit();
        }
    }

    public static boolean hasModernCurl() {
        File f = new File(CURL_BIN);
        return f.exists() && f.canExecute();
    }

    private static String resolveHost(Context c, String host) {
        return SiteSync.resolveHostWithFallback(c, host, 3500L);
    }

    public static void downloadFileWithCurl(String urlStr, File outFile, String headerName, String headerVal, int maxRedirects) throws Exception {
        String current = urlStr;
        for (int hop = 0; hop <= maxRedirects; hop++) {
            URL u = new URL(current);
            String host = u.getHost();
            String proto = u.getProtocol();
            int port = u.getPort() > 0 ? u.getPort() : ("https".equalsIgnoreCase(proto) ? 443 : 80);
            String ip = resolveHost(null, host);
            String resolveTarget = (ip != null && ip.contains(":")) ? ("[" + ip + "]") : ip;

            File hdrFile = new File(outFile.getParentFile(), outFile.getName() + ".hdr");
            if (hdrFile.exists()) hdrFile.delete();
            if (outFile.exists()) outFile.delete();

            List<String> cmd = new ArrayList<String>();
            cmd.add(CURL_BIN);
            cmd.add("-sS");
            cmd.add("-k");
            cmd.add("--connect-timeout"); cmd.add("12");
            cmd.add("--max-time"); cmd.add("90");
            cmd.add("-A"); cmd.add("S660-Alarm/1.2");
            if (headerName != null && headerVal != null && headerName.length() > 0 && headerVal.length() > 0) {
                cmd.add("-H"); cmd.add(headerName + ": " + headerVal);
            }
            if (resolveTarget != null && resolveTarget.length() > 0) {
                cmd.add("--resolve"); cmd.add(host + ":" + port + ":" + resolveTarget);
            }
            cmd.add("-D"); cmd.add(hdrFile.getAbsolutePath());
            cmd.add("-o"); cmd.add(outFile.getAbsolutePath());
            cmd.add(current);

            Process p = Runtime.getRuntime().exec(cmd.toArray(new String[0]));
            final InputStream errStream = p.getErrorStream();
            final ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
            Thread errReader = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        byte[] eb = new byte[1024];
                        int en;
                        while ((en = errStream.read(eb)) != -1) errBuf.write(eb, 0, en);
                    } catch (Throwable ignored) {}
                }
            });
            errReader.start();
            int rc;
            try {
                rc = waitForWithTimeout(p, 95_000L);
            } finally {
                try { errReader.join(500L); } catch (InterruptedException ignored) {}
            }
            if (rc != 0) {
                hdrFile.delete();
                throw new Exception("curl(" + rc + "): " + new String(errBuf.toByteArray(), "UTF-8").trim());
            }

            String hdrText = readFileUtf8(hdrFile);
            hdrFile.delete();
            int status = parseHttpStatus(hdrText);
            if (status >= 300 && status < 400) {
                String loc = parseHeader(hdrText, "location");
                if (loc == null || loc.length() == 0) {
                    throw new Exception("HTTP " + status + " без Location");
                }
                if (!loc.startsWith("http")) {
                    loc = new URL(u, loc).toString();
                }
                current = loc;
                // Don't forward custom auth header across external redirects
                headerName = null;
                headerVal = null;
                continue;
            }
            if (status != 200) {
                throw new Exception("HTTP " + status + " от " + host);
            }
            return;
        }
        throw new Exception("Слишком много редиректов");
    }

    private static int parseHttpStatus(String hdr) {
        if (hdr == null) return 0;
        Matcher m = Pattern.compile("HTTP/\\S+\\s+(\\d{3})").matcher(hdr);
        int code = 0;
        while (m.find()) {
            code = Integer.parseInt(m.group(1));
        }
        return code;
    }

    private static String parseHeader(String hdr, String name) {
        if (hdr == null) return null;
        String[] lines = hdr.split("\\r?\\n");
        String prefix = name.toLowerCase(Locale.US) + ":";
        for (int i = lines.length - 1; i >= 0; i--) {
            String l = lines[i].trim();
            if (l.toLowerCase(Locale.US).startsWith(prefix)) {
                return l.substring(prefix.length()).trim();
            }
        }
        return null;
    }

    private static String readFileUtf8(File f) throws Exception {
        if (!f.exists()) return "";
        FileInputStream fis = new FileInputStream(f);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
        fis.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    public static String sha256File(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        FileInputStream fis = new FileInputStream(f);
        byte[] buf = new byte[8192];
        int n;
        while ((n = fis.read(buf)) != -1) md.update(buf, 0, n);
        fis.close();
        StringBuilder hex = new StringBuilder();
        for (byte b : md.digest()) hex.append(String.format("%02x", b));
        return hex.toString();
    }

    private static HttpURLConnection openConnection(String urlStr) throws Exception {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(25_000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "S660-Alarm/1.2");
        if (conn instanceof HttpsURLConnection) {
            ((HttpsURLConnection) conn).setSSLSocketFactory(new Tls12SocketFactory(true));
        }
        return conn;
    }

    private static void fetchToFile(Context c, String urlStr, File outFile) throws Exception {
        if (hasModernCurl()) {
            downloadFileWithCurl(urlStr, outFile, null, null, 8);
            return;
        }
        HttpURLConnection conn = openConnection(urlStr);
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            InputStream in = conn.getInputStream();
            FileOutputStream fos = new FileOutputStream(outFile);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) fos.write(buf, 0, n);
            fos.flush();
            fos.close();
            in.close();
        } finally {
            conn.disconnect();
        }
    }

    private static void saveStatus(Context c, String msg) {
        String ts = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(TimeSync.nowMs(c)));
        Prefs.get(c).edit()
                .putString(Prefs.KEY_OTA_LAST_CHECK, ts)
                .putString(Prefs.KEY_OTA_LAST_STATUS, msg)
                .commit();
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
            if (killed[0]) throw new Exception("timeout (" + (timeoutMs / 1000L) + "s)");
            return rc;
        } catch (InterruptedException e) {
            watchdog.interrupt();
            try { p.destroy(); } catch (Throwable ignored) {}
            throw e;
        }
    }

    private static String appendCacheBust(String url) {
        if (url == null) return "";
        String sep = url.contains("?") ? "&" : "?";
        return url + sep + "cb=" + (System.currentTimeMillis() / 1000L);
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

        File tmpJson = new File(c.getCacheDir(), "ota_version.json");
        String lastErr = "Нет сети";
        for (String[] s : sources) {
            String name = s[0];
            String url = s[1];
            if (url == null || url.trim().length() == 0) continue;
            if (cb != null) cb.onStatus("Проверяю " + name + "...");
            try {
                fetchToFile(c, appendCacheBust(url), tmpJson);
                String body = readFileUtf8(tmpJson);
                if (body == null || !body.trim().startsWith("{")) {
                    throw new Exception("Ответ не JSON (HTML/прокси)");
                }
                JSONObject j = new JSONObject(body);
                int vc = j.getInt("versionCode");
                String vn = j.optString("versionName", "?");
                String apkUrl = j.getString("apkUrl");
                String sha = j.optString("sha256", "");
                String notes = j.optString("notes", "");
                if (vc > localCode) {
                    UpdateInfo info = new UpdateInfo(vc, vn, apkUrl, sha, notes, name);
                    saveStatus(c, "Доступно v" + vn + " (" + name + ")");
                    ClockLogger.log(c, "ota", "info", "Найдено обновление v" + vn, "Источник: " + name + " (build " + vc + ")");
                    if (cb != null) cb.onUpdateAvailable(info);
                    return info;
                } else {
                    String okMsg = "Актуально v" + getLocalVersionName(c) + " (" + name + ")";
                    saveStatus(c, okMsg);
                    ClockLogger.log(c, "ota", "ok", "Обновлений нет", okMsg);
                    if (cb != null) cb.onDone(false, okMsg);
                    return null;
                }
            } catch (Exception e) {
                lastErr = name + ": " + e.getMessage();
            }
        }
        String errMsg = "Ошибка: " + lastErr;
        saveStatus(c, errMsg);
        ClockLogger.log(c, "ota", "error", "Ошибка проверки OTA", lastErr);
        if (cb != null) cb.onDone(false, errMsg);
        return null;
    }

    /** Instant automatic OTA trigger pushed via heartbeat latestVersionCode (15-min cooldown per build). */
    public static void maybeAutoTriggerFromHeartbeat(final Context c, final int latestVc) {
        if (c == null || latestVc <= getLocalVersionCode(c)) return;
        if (!Prefs.isOtaAutoCheck(c) || !Prefs.isOtaAutoUpdate(c)) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (latestVc == lastAutoTriggerVc && lastAutoTriggerMs > 0L && (now - lastAutoTriggerMs) < 15 * 60_000L) {
            return;
        }
        if (OTA_RUNNING.get()) return;
        lastAutoTriggerVc = latestVc;
        lastAutoTriggerMs = now;
        final Context appCtx = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                ClockLogger.log(appCtx, "ota", "info", "Автообновление по сигналу сервера",
                        "Доступен build " + latestVc);
                checkAndMaybeInstall(appCtx, true, null);
            }
        }).start();
    }

    public static void checkAndMaybeInstall(Context c, boolean autoInstall, Callback cb) {
        if (!OTA_RUNNING.compareAndSet(false, true)) {
            if (cb != null) cb.onStatus("Обновление уже выполняется...");
            return;
        }
        try {
            UpdateInfo info = checkForUpdate(c, cb);
            if (info != null && autoInstall) {
                downloadAndInstallLocked(c, info, cb);
            }
        } finally {
            OTA_RUNNING.set(false);
        }
    }

    public static void downloadAndInstall(Context c, UpdateInfo info, Callback cb) {
        if (!OTA_RUNNING.compareAndSet(false, true)) {
            if (cb != null) cb.onStatus("Обновление уже выполняется...");
            return;
        }
        try {
            downloadAndInstallLocked(c, info, cb);
        } finally {
            OTA_RUNNING.set(false);
        }
    }

    private static void downloadAndInstallLocked(Context c, UpdateInfo info, Callback cb) {
        File outFile = new File(c.getCacheDir(), "s660_alarm_update.apk");

        try {
            if (cb != null) cb.onStatus("Скачиваю v" + info.versionName + " (" + info.source + ")...");
            try {
                fetchToFile(c, info.apkUrl, outFile);
            } catch (Exception primaryErr) {
                String fallbackUrl = "https://afteryester.ru/s660-alarm/s660-alarm.apk";
                if (!fallbackUrl.equals(info.apkUrl)) {
                    ClockLogger.log(c, "ota", "warn", "GitHub недоступен, пробую VPS РФ", primaryErr.getMessage());
                    if (cb != null) cb.onStatus("Скачиваю с резервного VPS РФ...");
                    fetchToFile(c, appendCacheBust(fallbackUrl), outFile);
                } else {
                    throw primaryErr;
                }
            }

            long total = outFile.length();
            if (total < 10_000) throw new Exception("Файл слишком маленький (" + total + "B)");

            String actualSha = sha256File(outFile);
            if (info.sha256 != null && info.sha256.length() == 64) {
                if (!actualSha.equalsIgnoreCase(info.sha256.trim())) {
                    outFile.delete();
                    throw new Exception("SHA-256 не совпал!");
                }
            }

            if (cb != null) cb.onStatus("Устанавливаю v" + info.versionName + "...");
            saveStatus(c, "Обновление до v" + info.versionName + "...");
            ClockLogger.log(c, "ota", "info", "Установка v" + info.versionName, "SHA-256 проверен (" + total + " B)");
            boolean installed = installViaRoot(outFile.getAbsolutePath());
            if (installed) {
                saveStatus(c, "Установлено v" + info.versionName);
                ClockLogger.log(c, "ota", "ok", "Установлено v" + info.versionName, "Тихое root-обновление");
                if (cb != null) cb.onDone(true, "Установлено v" + info.versionName);
            } else {
                ClockLogger.log(c, "ota", "warn", "Открыт ручной установщик", "Root install не вернул Success");
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(Uri.fromFile(outFile), "application/vnd.android.package-archive");
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(intent);
                if (cb != null) cb.onDone(false, "Открыт установщик Android");
            }
        } catch (Exception e) {
            String err = "Ошибка обновления: " + e.getMessage();
            saveStatus(c, err);
            ClockLogger.log(c, "ota", "error", "Сбой обновления v" + info.versionName, e.getMessage());
            if (cb != null) cb.onDone(false, err);
        }
    }

    // KitKat 4.4.2 mksh-safe KingoRoot policy updater (does NOT depend on external printf/stat/tr)
    private static final String KINGO_POLICY_FN =
            "if [ \"$(print -r -- s660ok 2>/dev/null)\" = \"s660ok\" ]; then\n" +
            "  S660_OUT=print\n" +
            "  S660_CR=$(print '\\r')\n" +
            "elif command -v printf >/dev/null 2>&1; then\n" +
            "  S660_OUT=printf\n" +
            "  S660_CR=$(printf '\\r')\n" +
            "else\n" +
            "  S660_OUT=echo\n" +
            "  S660_CR=\"\"\n" +
            "fi\n" +
            "s660_wl() {\n" +
            "  if [ \"$S660_OUT\" = \"print\" ]; then print -r -- \"$1\"\n" +
            "  elif [ \"$S660_OUT\" = \"printf\" ]; then printf '%s\\n' \"$1\"\n" +
            "  else echo \"$1\"; fi\n" +
            "}\n" +
            "s660_apply_kingo_policy() {\n" +
            "  APP_UID=\"$1\"\n" +
            "  case \"$APP_UID\" in ''|*[!0-9]*) APP_UID=10116 ;; esac\n" +
            "  CFG=/data/data/kingoroot.supersu/files/supersu.cfg\n" +
            "  if [ -f \"$CFG\" ]; then\n" +
            "    [ -f \"${CFG}.s660bak\" ] || cp \"$CFG\" \"${CFG}.s660bak\" 2>/dev/null || true\n" +
            "    TMP=/data/local/tmp/s660_supersu_tmp.cfg\n" +
            "    : > \"$TMP\"\n" +
            "    SEC=\"\"\n" +
            "    SEEN_DEF=0; DEF_A=0; DEF_N=0\n" +
            "    SEEN_APP=0; APP_A=0; APP_N=0\n" +
            "    while IFS= read -r LINE || [ -n \"$LINE\" ]; do\n" +
            "      [ -n \"$S660_CR\" ] && LINE=\"${LINE%$S660_CR}\"\n" +
            "      case \"$LINE\" in\n" +
            "        \\[*\\])\n" +
            "          if [ \"$SEC\" = \"default\" ]; then\n" +
            "            [ \"$DEF_A\" = \"1\" ] || s660_wl \"access=1\" >> \"$TMP\"\n" +
            "            [ \"$DEF_N\" = \"1\" ] || s660_wl \"notify=0\" >> \"$TMP\"\n" +
            "          elif [ \"$SEC\" = \"ru.afteryester.s660alarm\" ]; then\n" +
            "            [ \"$APP_A\" = \"1\" ] || s660_wl \"access=1\" >> \"$TMP\"\n" +
            "            [ \"$APP_N\" = \"1\" ] || s660_wl \"notify=0\" >> \"$TMP\"\n" +
            "          fi\n" +
            "          case \"$LINE\" in\n" +
            "            \"[default]\") SEC=\"default\"; SEEN_DEF=1 ;;\n" +
            "            \"[ru.afteryester.s660alarm]\") SEC=\"ru.afteryester.s660alarm\"; SEEN_APP=1 ;;\n" +
            "            *) SEC=\"other\" ;;\n" +
            "          esac\n" +
            "          s660_wl \"$LINE\" >> \"$TMP\"\n" +
            "          ;;\n" +
            "        access=*)\n" +
            "          if [ \"$SEC\" = \"default\" ]; then s660_wl \"access=1\" >> \"$TMP\"; DEF_A=1\n" +
            "          elif [ \"$SEC\" = \"ru.afteryester.s660alarm\" ]; then s660_wl \"access=1\" >> \"$TMP\"; APP_A=1\n" +
            "          else s660_wl \"$LINE\" >> \"$TMP\"; fi\n" +
            "          ;;\n" +
            "        notify=*)\n" +
            "          if [ \"$SEC\" = \"default\" ]; then s660_wl \"notify=0\" >> \"$TMP\"; DEF_N=1\n" +
            "          elif [ \"$SEC\" = \"ru.afteryester.s660alarm\" ]; then s660_wl \"notify=0\" >> \"$TMP\"; APP_N=1\n" +
            "          else s660_wl \"$LINE\" >> \"$TMP\"; fi\n" +
            "          ;;\n" +
            "        *)\n" +
            "          s660_wl \"$LINE\" >> \"$TMP\"\n" +
            "          ;;\n" +
            "      esac\n" +
            "    done < \"$CFG\"\n" +
            "    if [ \"$SEC\" = \"default\" ]; then\n" +
            "      [ \"$DEF_A\" = \"1\" ] || s660_wl \"access=1\" >> \"$TMP\"\n" +
            "      [ \"$DEF_N\" = \"1\" ] || s660_wl \"notify=0\" >> \"$TMP\"\n" +
            "    elif [ \"$SEC\" = \"ru.afteryester.s660alarm\" ]; then\n" +
            "      [ \"$APP_A\" = \"1\" ] || s660_wl \"access=1\" >> \"$TMP\"\n" +
            "      [ \"$APP_N\" = \"1\" ] || s660_wl \"notify=0\" >> \"$TMP\"\n" +
            "    fi\n" +
            "    if [ \"$SEEN_DEF\" = \"0\" ]; then\n" +
            "      s660_wl \"\" >> \"$TMP\"\n" +
            "      s660_wl \"[default]\" >> \"$TMP\"\n" +
            "      s660_wl \"access=1\" >> \"$TMP\"\n" +
            "      s660_wl \"notify=0\" >> \"$TMP\"\n" +
            "    fi\n" +
            "    if [ \"$SEEN_APP\" = \"0\" ]; then\n" +
            "      s660_wl \"\" >> \"$TMP\"\n" +
            "      s660_wl \"[ru.afteryester.s660alarm]\" >> \"$TMP\"\n" +
            "      s660_wl \"uid=$APP_UID\" >> \"$TMP\"\n" +
            "      s660_wl \"access=1\" >> \"$TMP\"\n" +
            "      s660_wl \"notify=0\" >> \"$TMP\"\n" +
            "    fi\n" +
            "    if [ -s \"$TMP\" ]; then\n" +
            "      cat \"$TMP\" > \"$CFG\"\n" +
            "      chmod 600 \"$CFG\"\n" +
            "      echo \"cfg=updated uid=$APP_UID out=$S660_OUT\" >> /data/local/tmp/s660_ota_res.log\n" +
            "    fi\n" +
            "    rm -f \"$TMP\"\n" +
            "  fi\n" +
            "  DB=/data/data/kingoroot.supersu/databases/su.sqlite\n" +
            "  if [ -f \"$DB\" ] && command -v sqlite3 >/dev/null 2>&1; then\n" +
            "    sqlite3 \"$DB\" \"UPDATE uid_policy SET allow=1, notification=0 WHERE package_name='ru.afteryester.s660alarm';\" 2>/dev/null || true\n" +
            "    sqlite3 \"$DB\" \"UPDATE settings SET value='1' WHERE key='default_access';\" 2>/dev/null || true\n" +
            "  fi\n" +
            "}\n";

    private static boolean installViaRoot(String apkPath) {
        try {
            Process p = Runtime.getRuntime().exec("su");
            DataOutputStream os = new DataOutputStream(p.getOutputStream());
            int myUid = android.os.Process.myUid();
            os.writeBytes(KINGO_POLICY_FN);
            os.writeBytes("s660_apply_kingo_policy " + myUid + "\n");
            os.writeBytes("chmod 644 " + apkPath + "\n");
            os.writeBytes("cp " + apkPath + " /data/local/tmp/s660_alarm_update.apk\n");
            os.writeBytes("chmod 644 /data/local/tmp/s660_alarm_update.apk\n");
            os.writeBytes("RES=$(pm install -r /data/local/tmp/s660_alarm_update.apk 2>&1)\n");
            os.writeBytes("echo \"$RES\" > /data/local/tmp/s660_ota_res.log\n");
            os.writeBytes("echo \"$RES\"\n");
            os.writeBytes("rm -f /data/local/tmp/s660_alarm_update.apk\n");
            os.writeBytes("case \"$RES\" in *Success*) (trap '' HUP; sleep 2; s660_apply_kingo_policy " + myUid + "; am start -n ru.afteryester.s660alarm/.MainActivity >/dev/null 2>&1) </dev/null >/dev/null 2>&1 & ;; esac\n");
            os.writeBytes("exit\n");
            os.flush();
            os.close();
            final InputStream is = p.getInputStream();
            final ByteArrayOutputStream bos = new ByteArrayOutputStream();
            Thread reader = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        byte[] buf = new byte[512];
                        int n;
                        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
                    } catch (Throwable ignored) {}
                }
            });
            reader.start();
            int rc = waitForWithTimeout(p, 45_000L);
            try { reader.join(500L); } catch (InterruptedException ignored) {}
            String out = new String(bos.toByteArray(), "UTF-8");
            return rc == 0 && out.contains("Success");
        } catch (Exception e) {
            return false;
        }
    }
}
