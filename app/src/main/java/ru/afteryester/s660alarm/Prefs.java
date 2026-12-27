package ru.afteryester.s660alarm;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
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
    public static final String KEY_COLON_MODE = "colon_mode"; // "gentle" | "classic" | "solid"

    // Legacy single alarm mirror (used by watchfaces for fast zero-alloc reads)
    public static final String KEY_ALARM_ENABLED = "alarm_enabled";
    public static final String KEY_ALARM_HOUR = "alarm_hour";
    public static final String KEY_ALARM_MIN = "alarm_min";
    public static final String KEY_ALARM_SUNRISE = "alarm_sunrise";
    public static final String KEY_ALARM_VIBRATE = "alarm_vibrate";
    public static final String KEY_ALARM_SNOOZE_MIN = "alarm_snooze_min";

    // Multi-alarm Apple-style list + custom ringtones metadata
    public static final String KEY_ALARMS_JSON = "alarms_json";
    public static final String KEY_RINGTONES_JSON = "ringtones_json";

    // Widgets (existing + 4 new in v1.3.0)
    public static final String KEY_W_BATTERY = "w_battery";
    public static final String KEY_W_RAM = "w_ram";
    public static final String KEY_W_WIFI = "w_wifi";
    public static final String KEY_W_ALARM = "w_alarm";
    public static final String KEY_W_LIGHT = "w_light";
    public static final String KEY_W_OTA = "w_ota";
    public static final String KEY_W_TEMP = "w_temp";
    public static final String KEY_W_DAYPROG = "w_dayprog";
    public static final String KEY_W_UPTIME = "w_uptime";
    public static final String KEY_W_NIGHT = "w_night";
    // v1.5.0 New bedside & telemetry widgets (16 total)
    public static final String KEY_W_RAM_PCT = "w_ram_pct";
    public static final String KEY_W_SIGNAL_DBM = "w_signal_dbm";
    public static final String KEY_W_CPU = "w_cpu";
    public static final String KEY_W_STORAGE = "w_storage";
    public static final String KEY_W_YEARPROG = "w_yearprog";
    public static final String KEY_W_MOON = "w_moon";
    public static final String KEY_W_WEATHER = "w_weather";
    public static final String KEY_SHOW_SECONDS = "show_seconds";

    // Regional weather widget (default: Барнаул, fetched via VPS Open-Meteo proxy)
    public static final String KEY_WEATHER_CITY = "weather_city";
    public static final String KEY_WEATHER_LAT = "weather_lat";
    public static final String KEY_WEATHER_LON = "weather_lon";
    public static final String KEY_WEATHER_TEMP_C = "weather_temp_c";
    public static final String KEY_WEATHER_LABEL = "weather_label";
    public static final String KEY_WEATHER_CODE = "weather_code";
    public static final String KEY_WEATHER_HAS = "weather_has";
    public static final String[] WEATHER_PRESET_NAMES = new String[] {
            "Барнаул", "Новосибирск", "Москва", "Санкт-Петербург", "Томск", "Омск",
            "Красноярск", "Екатеринбург", "Казань", "Краснодар", "Сочи", "Владивосток"
    };
    public static final double[] WEATHER_PRESET_LATS = new double[] {
            53.3548, 55.0084, 55.7558, 59.9343, 56.4977, 54.9885,
            56.0153, 56.8389, 55.7961, 45.0355, 43.6028, 43.1155
    };
    public static final double[] WEATHER_PRESET_LONS = new double[] {
            83.7698, 82.9357, 37.6173, 30.3351, 84.9744, 73.3242,
            92.8932, 60.6057, 49.1064, 38.9753, 39.7342, 131.8855
    };

    // Smart brightness, Night schedule, Screen sleep & Sound Wake
    public static final String KEY_AUTO_BRIGHTNESS = "auto_brightness";
    public static final String KEY_AUTO_NIGHT_DARK = "auto_night_dark";
    public static final String KEY_NIGHT_LUX_THRESHOLD = "night_lux_threshold"; // 0..40 lx
    public static final String KEY_NIGHT_SCHEDULE_ENABLED = "night_schedule_enabled";
    public static final String KEY_NIGHT_START = "night_start";
    public static final String KEY_NIGHT_END = "night_end";
    public static final String KEY_SCREEN_OFF_SCHEDULE_ENABLED = "screen_off_schedule_enabled";
    public static final String KEY_SCREEN_OFF_START = "screen_off_start";
    public static final String KEY_SCREEN_OFF_END = "screen_off_end";
    public static final String KEY_SCREEN_OFF_MANUAL = "screen_off_manual";
    public static final String KEY_SOUND_WAKE_ENABLED = "sound_wake_enabled";
    public static final String KEY_SOUND_WAKE_MODE = "sound_wake_mode"; // "snap" | "clap" | "any"
    public static final String KEY_SOUND_WAKE_SENS = "sound_wake_sens"; // 1..100
    public static final String KEY_SOUND_WAKE_HOLD_SEC = "sound_wake_hold_sec"; // 10..300
    public static final String KEY_SHOW_CONN_OVERLAY = "show_conn_overlay";

    // System & OTA
    public static final String KEY_AUTO_START_BOOT = "auto_start_boot";
    public static final String KEY_OTA_AUTO = "ota_auto"; // legacy alias
    public static final String KEY_OTA_AUTO_CHECK = "ota_auto_check";
    public static final String KEY_OTA_AUTO_UPDATE = "ota_auto_update";
    public static final String KEY_OTA_INTERVAL_HOURS = "ota_interval_hours";
    public static final String KEY_OTA_GITHUB_URL = "ota_github_url";
    public static final String KEY_OTA_VPS_URL = "ota_vps_url";
    public static final String KEY_OTA_LAST_CHECK = "ota_last_check";
    public static final String KEY_OTA_LAST_STATUS = "ota_last_status";

    // Site Sync / Pairing (two-way real-time)
    public static final String KEY_DEVICE_ID = "device_id";
    public static final String KEY_SITE_TOKEN = "site_token";
    public static final String KEY_SITE_BASE = "site_base_url";
    public static final String KEY_SITE_CONFIG_VER = "site_config_ver";
    public static final String KEY_SITE_DIRTY = "site_config_dirty";
    public static final String KEY_SITE_DIRTY_AT = "site_config_dirty_at";
    public static final String KEY_PAIR_CODE = "pair_code";
    public static final String KEY_SITE_STATUS = "site_status";
    public static final String KEY_LAST_GOOD_IP = "last_good_ip";
    public static final String KEY_LAST_GOOD_HOST = "last_good_host";

    public static final String DEFAULT_GITHUB_MANIFEST =
            "https://raw.githubusercontent.com/afteryester-sys/s660-alarm/main/releases/version.json";
    public static final String DEFAULT_VPS_MANIFEST =
            "https://afteryester.ru/s660-alarm/version.json";
    public static final String DEFAULT_SITE_BASE = "https://afteryester.ru";

    public static final int FACE_COUNT = 62;

    public static final String[] FACE_NAMES = new String[] {
            // 0..21 (existing)
            "Стендбай Дуо",
            "Модуль Ультра",
            "Калифорния",
            "Хронограф Про",
            "Материалы Ю",
            "Концентрик",
            "Точки Матрица",
            "Браун Классика",
            "Ретро Флип",
            "Кибер Прибор",
            "Северное Сияние",
            "Ночной Уголь",
            "Минимал Типографика",
            "Баухаус Геометрия",
            "Аналоговый Радар",
            "Лунная Полночь",
            "Станция Киото",
            "Неон Трубка",
            "Авиационный Прибор",
            "Стекло Градиент",
            "Сканди Утро",
            "Винтаж Никси",
            // 22..27 Эппл (6)
            "Шёлк Графит",
            "Палитра Времени",
            "Рельефный Ультра",
            "Стеклянная Капля",
            "Секторная Шкала",
            "Пульс Света",
            // 28..33 Гугл (6)
            "Галька Мята",
            "Фигурный Обод",
            "Лента Тона",
            "Экспрессивный Блок",
            "Поляна Пиксель",
            "Кубики Смысла",
            // 34..39 Минимал (6)
            "Тихая Линия",
            "Два Квадрата",
            "Воздух Бумаги",
            "Ось Покоя",
            "Монолит Тени",
            "Каменный Сад",
            // 40..45 Ретро (6)
            "Перекидной Зал",
            "Фосфорный Эфир",
            "Магнитная Кассета",
            "Ламповый Тюнер",
            "Телеграфный Штамп",
            "Кинескоп Вечера",
            // 46..51 Приборы (6)
            "Альтиметр Орион",
            "Студийный Пульт",
            "Предел Оборотов",
            "Тепловой Мост",
            "Глубокий Сонар",
            "Хронометр Бюро",
            // 52..61 Премиум (10)
            "Дымчатый Сапфир",
            "Солнечное Гильоше",
            "Золотой Турбийон",
            "Дальномер М",
            "Вокзальный Мастер",
            "Керамика Дзэн",
            "Титановый Хронограф",
            "Янтарный Горизонт",
            "Лунный Обсидиан",
            "Женевский Изумруд"
    };

    public static final String[] FACE_CATEGORIES = new String[] {
            // 0..21
            "Эппл", "Эппл", "Эппл", "Эппл",
            "Гугл", "Гугл",
            "Минимал", "Минимал",
            "Ретро", "Приборы",
            "Эппл", "Минимал",
            "Минимал", "Минимал",
            "Приборы", "Минимал",
            "Ретро", "Приборы",
            "Приборы", "Эппл",
            "Гугл", "Ретро",
            // 22..27 Эппл
            "Эппл", "Эппл", "Эппл", "Эппл", "Эппл", "Эппл",
            // 28..33 Гугл
            "Гугл", "Гугл", "Гугл", "Гугл", "Гугл", "Гугл",
            // 34..39 Минимал
            "Минимал", "Минимал", "Минимал", "Минимал", "Минимал", "Минимал",
            // 40..45 Ретро
            "Ретро", "Ретро", "Ретро", "Ретро", "Ретро", "Ретро",
            // 46..51 Приборы
            "Приборы", "Приборы", "Приборы", "Приборы", "Приборы", "Приборы",
            // 52..61 Премиум
            "Премиум", "Премиум", "Премиум", "Премиум", "Премиум",
            "Премиум", "Премиум", "Премиум", "Премиум", "Премиум"
    };

    public static final int[] ACCENT_COLORS = new int[] {
            0xFF00E5FF, // Циан
            0xFFFF9F0A, // Янтарь
            0xFF30D158, // Мята
            0xFFFF6B81, // Коралл
            0xFFD71921, // Красный
            0xFF8AB4F8  // Синий
    };

    public static final String[] ACCENT_NAMES = new String[] {
            "Циан", "Янтарь", "Мята", "Коралл", "Красный", "Синий"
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

    public static String getColonMode(Context c) {
        String m = get(c).getString(KEY_COLON_MODE, "gentle");
        if ("classic".equals(m) || "solid".equals(m)) return m;
        return "gentle";
    }

    public static String getSoundWakeMode(Context c) {
        String m = get(c).getString(KEY_SOUND_WAKE_MODE, "snap");
        if ("clap".equals(m) || "any".equals(m)) return m;
        return "snap";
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
        String csv = get(c).getString(KEY_ENABLED_FACES, null);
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

    public static List<AlarmItem> getAlarms(Context c) {
        SharedPreferences p = get(c);
        String raw = p.getString(KEY_ALARMS_JSON, null);
        List<AlarmItem> list = new ArrayList<AlarmItem>();
        if (raw != null && raw.trim().length() > 0) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    list.add(AlarmItem.fromJson(arr.getJSONObject(i)));
                }
                return list;
            } catch (Exception ignored) {}
        }
        // Migrate legacy single alarm once
        AlarmItem def = new AlarmItem();
        def.id = "a_default";
        def.enabled = p.getBoolean(KEY_ALARM_ENABLED, false);
        def.hour = p.getInt(KEY_ALARM_HOUR, 7);
        def.minute = p.getInt(KEY_ALARM_MIN, 30);
        def.label = "Подъём";
        def.sunrise = p.getBoolean(KEY_ALARM_SUNRISE, true);
        def.vibrate = p.getBoolean(KEY_ALARM_VIBRATE, true);
        def.snoozeMin = p.getInt(KEY_ALARM_SNOOZE_MIN, 9);
        for (int d = 1; d <= 5; d++) def.days.add(d);
        list.add(def);
        setAlarmsInternal(c, list);
        return list;
    }

    public static void setAlarmsInternal(Context c, List<AlarmItem> list) {
        JSONArray arr = new JSONArray();
        if (list != null) {
            for (AlarmItem a : list) arr.put(a.toJson());
        }
        get(c).edit().putString(KEY_ALARMS_JSON, arr.toString()).commit();
        syncLegacyAlarmFromList(c, list);
    }

    public static void syncLegacyAlarmFromList(Context c, List<AlarmItem> list) {
        AlarmItem next = AlarmHelper.findNextAlarm(list, TimeSync.nowMs(c));
        SharedPreferences.Editor ed = get(c).edit();
        if (next != null) {
            ed.putBoolean(KEY_ALARM_ENABLED, true);
            ed.putInt(KEY_ALARM_HOUR, next.hour);
            ed.putInt(KEY_ALARM_MIN, next.minute);
            ed.putBoolean(KEY_ALARM_SUNRISE, next.sunrise);
            ed.putBoolean(KEY_ALARM_VIBRATE, next.vibrate);
            ed.putInt(KEY_ALARM_SNOOZE_MIN, next.snoozeMin);
        } else {
            ed.putBoolean(KEY_ALARM_ENABLED, false);
        }
        ed.commit();
    }

    public static JSONArray getRingtonesJson(Context c) {
        try {
            String raw = get(c).getString(KEY_RINGTONES_JSON, "[]");
            return new JSONArray(raw != null ? raw : "[]");
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public static String getRingtoneDisplayName(Context c, String id) {
        if (id == null || id.length() == 0 || "default".equals(id)) return "Стандартный";
        JSONArray arr = getRingtonesJson(c);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject j = arr.optJSONObject(i);
            if (j != null && id.equals(j.optString("id"))) {
                return j.optString("name", id);
            }
        }
        return "Стандартный";
    }

    public static boolean isOtaAutoCheck(Context c) {
        SharedPreferences p = get(c);
        if (p.contains(KEY_OTA_AUTO_CHECK)) return p.getBoolean(KEY_OTA_AUTO_CHECK, true);
        return p.getBoolean(KEY_OTA_AUTO, true);
    }

    public static boolean isOtaAutoUpdate(Context c) {
        SharedPreferences p = get(c);
        if (p.contains(KEY_OTA_AUTO_UPDATE)) return p.getBoolean(KEY_OTA_AUTO_UPDATE, true);
        return p.getBoolean(KEY_OTA_AUTO, true);
    }

    /** Marks local settings dirty and immediately pushes to site in background. */
    public static void markConfigDirty(final Context c) {
        get(c).edit()
                .putBoolean(KEY_SITE_DIRTY, true)
                .putLong(KEY_SITE_DIRTY_AT, System.currentTimeMillis())
                .commit();
        SiteSync.pushSoon(c.getApplicationContext());
    }
}
