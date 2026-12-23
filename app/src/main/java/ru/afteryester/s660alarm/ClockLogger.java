package ru.afteryester.s660alarm;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Thread-safe persistent ring-buffer event logger (API 19 compatible).
 * Keeps last 150 events locally and queues offline events for upload to site.
 */
public class ClockLogger {
    private static final int MAX_LOCAL = 150;
    private static final int MAX_UPLOAD_BATCH = 40;
    private static final String FILE_NAME = "clock_logs.json";
    private static final Object LOCK = new Object();

    private static boolean loaded = false;
    private static final List<JSONObject> entries = new ArrayList<JSONObject>();
    private static final List<JSONObject> pending = new ArrayList<JSONObject>();
    private static String lastDedupKey = "";
    private static long lastDedupMs = 0L;

    private static void ensureLoaded(Context c) {
        if (loaded) return;
        loaded = true;
        File f = new File(c.getFilesDir(), FILE_NAME);
        if (!f.exists()) return;
        try {
            FileInputStream fis = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
            fis.close();
            JSONObject root = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
            JSONArray eArr = root.optJSONArray("entries");
            if (eArr != null) {
                for (int i = 0; i < eArr.length(); i++) {
                    JSONObject j = eArr.optJSONObject(i);
                    if (j != null) entries.add(j);
                }
            }
            JSONArray pArr = root.optJSONArray("pending");
            if (pArr != null) {
                for (int i = 0; i < pArr.length(); i++) {
                    JSONObject j = pArr.optJSONObject(i);
                    if (j != null) pending.add(j);
                }
            }
        } catch (Exception ignored) {}
    }

    private static void persist(Context c) {
        try {
            JSONObject root = new JSONObject();
            JSONArray eArr = new JSONArray();
            for (JSONObject j : entries) eArr.put(j);
            JSONArray pArr = new JSONArray();
            for (JSONObject j : pending) pArr.put(j);
            root.put("entries", eArr);
            root.put("pending", pArr);

            File f = new File(c.getFilesDir(), FILE_NAME);
            File tmp = new File(c.getFilesDir(), FILE_NAME + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            fos.write(root.toString().getBytes("UTF-8"));
            fos.flush();
            fos.close();
            tmp.renameTo(f);
        } catch (Exception ignored) {}
    }

    public static void log(Context c, String category, String status, String title, String detail) {
        log(c, "phone", category, status, title, detail);
    }

    public static void log(Context c, String source, String category, String status, String title, String detail) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        long now = System.currentTimeMillis();
        String dedupKey = category + "|" + status + "|" + title;
        synchronized (LOCK) {
            ensureLoaded(app);
            // Collapse identical noisy events within 25s
            if (dedupKey.equals(lastDedupKey) && (now - lastDedupMs) < 25_000L) {
                return;
            }
            lastDedupKey = dedupKey;
            lastDedupMs = now;

            try {
                JSONObject j = new JSONObject();
                j.put("id", "p_" + UUID.randomUUID().toString().substring(0, 8));
                j.put("ts", now);
                j.put("source", source != null ? source : "phone");
                j.put("category", category != null ? category : "system");
                j.put("status", status != null ? status : "info");
                j.put("title", title != null ? title : "");
                j.put("detail", detail != null ? detail : "");

                entries.add(0, j);
                while (entries.size() > MAX_LOCAL) entries.remove(entries.size() - 1);

                pending.add(j);
                while (pending.size() > MAX_LOCAL) pending.remove(0);

                persist(app);
            } catch (Exception ignored) {}
        }
    }

    public static JSONArray peekPendingBatch(Context c) {
        Context app = c.getApplicationContext();
        JSONArray out = new JSONArray();
        synchronized (LOCK) {
            ensureLoaded(app);
            int count = Math.min(MAX_UPLOAD_BATCH, pending.size());
            for (int i = 0; i < count; i++) {
                out.put(pending.get(i));
            }
        }
        return out;
    }

    public static void ackPendingBatch(Context c, int uploadedCount) {
        if (uploadedCount <= 0) return;
        Context app = c.getApplicationContext();
        synchronized (LOCK) {
            ensureLoaded(app);
            int rm = Math.min(uploadedCount, pending.size());
            for (int i = 0; i < rm; i++) pending.remove(0);
            persist(app);
        }
    }

    public static List<JSONObject> getRecent(Context c, String statusFilter, int limit) {
        Context app = c.getApplicationContext();
        List<JSONObject> out = new ArrayList<JSONObject>();
        synchronized (LOCK) {
            ensureLoaded(app);
            for (JSONObject j : entries) {
                if (statusFilter != null && statusFilter.length() > 0 && !"all".equals(statusFilter)) {
                    if (!statusFilter.equals(j.optString("status"))) continue;
                }
                out.add(j);
                if (out.size() >= limit) break;
            }
        }
        return out;
    }

    public static void clear(Context c) {
        Context app = c.getApplicationContext();
        synchronized (LOCK) {
            ensureLoaded(app);
            entries.clear();
            pending.clear();
            lastDedupKey = "";
            persist(app);
        }
    }
}
