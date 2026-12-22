package ru.afteryester.s660alarm;

import android.content.Context;
import android.content.SharedPreferences;

public class Prefs {
    public static final String PREF_NAME = "s660_alarm_prefs";

    public static final String KEY_FACE = "watch_face"; // 0..3
    public static final String KEY_ACCENT = "accent_index"; // 0..4
    public static final String KEY_NIGHT_MODE = "night_mode";
    public static final String KEY_BRIGHTNESS = "brightness"; // 0.03..1.0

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

    public static final String DEFAULT_GITHUB_MANIFEST =
            "https://raw.githubusercontent.com/afteryester-sys/s660-alarm/main/releases/version.json";
    public static final String DEFAULT_VPS_MANIFEST =
            "https://afteryester.ru/s660-alarm/version.json";

    public static SharedPreferences get(Context c) {
        return c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static final int[] ACCENT_COLORS = new int[] {
            0xFF38BDF8, // Cyan
            0xFFFBBF24, // Amber
            0xFF34D399, // Mint
            0xFFFB7185, // Coral
            0xFFEF4444  // Night Red
    };

    public static final String[] ACCENT_NAMES = new String[] {
            "Неон Cyan", "Янтарь", "Мята", "Коралл", "Красный"
    };

    public static final String[] FACE_NAMES = new String[] {
            "Цифровой Неон", "Хронограф", "Орбита", "Ночной Минимал"
    };

    public static int getAccentColor(Context c) {
        SharedPreferences p = get(c);
        if (p.getBoolean(KEY_NIGHT_MODE, false)) {
            return 0xFFDC2626;
        }
        int idx = p.getInt(KEY_ACCENT, 0);
        if (idx < 0 || idx >= ACCENT_COLORS.length) idx = 0;
        return ACCENT_COLORS[idx];
    }
}
