package ru.afteryester.s660alarm;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class Prefs {
    public static final String PREF_NAME = "s660_alarm_prefs";

    public static final String KEY_FACE = "watch_face"; // 0..11
    public static final String KEY_ENABLED_FACES = "enabled_faces_csv";
    public static final String KEY_ACCENT = "accent_index"; // 0..5
    public static final String KEY_NIGHT_MODE = "night_mode";
    public static final String KEY_BRIGHTNESS = "brightness"; // 0.04..1.0

    // Alarm
    public static final String KEY_ALARM_ENABLED = "alarm_enabled";
    public static final String KEY_ALARM_HOUR = "alarm_hour";
    public static final String KEY_ALARM_MIN = "alarm_min";
    public static final String KEY_ALARM_SUNRISE = "alarm_sunrise";
    public static final String KEY_ALARM_VIBRATE = "alarm_vibrate";
    public static final String KEY_ALARM_SNOOZE_MIN = "alarm_snooze_min";

    // Widgets
    public static final String KEY_W_BATTERY = "w_battery";
    public static final String KEY_W_RAM = "w_ram";
    public static final String KEY_W_WIFI = "w_wifi";
    public static final String KEY_W_ALARM = "w_alarm";
    public static final String KEY_W_LIGHT = "w_light";
    public static final String KEY_W_OTA = "w_ota";
    public static final String KEY_SHOW_SECONDS = "show_seconds";

    // OTA
    public static final String KEY_OTA_AUTO = "ota_auto";
    public static final String KEY_OTA_INTERVAL_HOURS = "ota_interval_hours";
    public static final String KEY_OTA_GITHUB_URL = "ota_github_url";
    public static final String KEY_OTA_VPS_URL = "ota_vps_url";
    public static final String KEY_OTA_LAST_CHECK = "ota_last_check";
    public static final String KEY_OTA_LAST_STATUS = "ota_last_status";

    // Site Sync / Pairing
    public static final String KEY_DEVICE_ID = "device_id";
    public static final String KEY_SITE_TOKEN = "site_token";
    public static final String KEY_SITE_BASE = "site_base_url";
    public static final String KEY_SITE_CONFIG_VER = "site_config_ver";
    public static final String KEY_PAIR_CODE = "pair_code";
    public static final String KEY_SITE_STATUS = "site_status";

    public static final String DEFAULT_GITHUB_MANIFEST =
            "https://raw.githubusercontent.com/afteryester-sys/s660-alarm/main/releases/version.json";
    public static final String DEFAULT_VPS_MANIFEST =
            "https://afteryester.ru/s660-alarm/version.json";
    public static final String DEFAULT_SITE_BASE = "https://afteryester.ru";

    public static final int FACE_COUNT = 12;

    public static final String[] FACE_NAMES = new String[] {
            "Apple StandBy Duo",
            "Apple Modular Ultra",
            "Apple California",
            "Apple Chronograph Pro",
            "Google Material You",
            "Google Concentric",
            "Nothing Dot-Matrix",
            "Braun Classic",
            "Retro Flip Clock",
            "Cyber HUD",
            "Aurora Glass",
            "Night Ember"
    };

    public static final String[] FACE_CATEGORIES = new String[] {
            "Apple", "Apple", "Apple", "Apple",
            "Google", "Google",
            "Минимал", "Минимал",
            "Ретро", "HUD",
            "Apple", "Минимал"
    };

    public static final int[] ACCENT_COLORS = new int[] {
            0xFF00E5FF, // Cyan
            0xFFFF9F0A, // Amber (Apple StandBy)
            0xFF30D158, // Mint
            0xFFFF6B81, // Coral
            0xFFD71921, // Nothing Red
            0xFF8AB4F8  // Google Pixel Blue
    };

    public static final String[] ACCENT_NAMES = new String[] {
            "Cyan", "Amber", "Mint", "Coral", "Red", "Pixel"
    };

    public static SharedPreferences get(Context c) {
        return c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static int getAccentColor(Context c) {
        SharedPreferences p = get(c);
        if (p.getBoolean(KEY_NIGHT_MODE, false)) {
            return 0xFFDC2626;
        }
        int idx = p.getInt(KEY_ACCENT, 1);
        if (idx < 0 || idx >= ACCENT_COLORS.length) idx = 1;
        return ACCENT_COLORS[idx];
    }

    public static String getDeviceId(Context c) {
        SharedPreferences p = get(c);
        String id = p.getString(KEY_DEVICE_ID, null);
        if (id == null || id.length() < 6) {
            id = "s660-" + UUID.randomUUID().toString().substring(0, 8);
            p.edit().putString(KEY_DEVICE_ID, id).commit();
        }
        return id;
    }

    public static List<Integer> getEnabledFaces(Context c) {
        String csv = get(c).getString(KEY_ENABLED_FACES, "0,1,2,3,4,5,6,7,8,9,10,11");
        List<Integer> list = new ArrayList<Integer>();
        Set<Integer> seen = new HashSet<Integer>();
        if (csv != null) {
            for (String part : csv.split(",")) {
                try {
                    int id = Integer.parseInt(part.trim());
                    if (id >= 0 && id < FACE_COUNT && seen.add(id)) {
                        list.add(id);
                    }
                } catch (Exception ignored) {}
            }
        }
        if (list.isEmpty()) {
            for (int i = 0; i < FACE_COUNT; i++) list.add(i);
        }
        return list;
    }

    public static void setEnabledFaces(Context c, List<Integer> list) {
        if (list == null || list.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i));
        }
        get(c).edit().putString(KEY_ENABLED_FACES, sb.toString()).commit();
    }
}
