package ru.afteryester.s660alarm;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import java.util.Calendar;

/**
 * Unified extensible widget-slot & registry system for ALL 62 watch faces (v1.7.0).
 *
 * Adding a new widget type requires ONLY adding one WidgetDef entry in DEFS[] and
 * one case in resolveValue() — EVERY watch face automatically gains support inside
 * its own unique composition, style, safe bounds, and Day/Night color palette.
 *
 * Design guarantees:
 * - Zero per-frame allocations inside onDraw() (static pools & cached strings)
 * - API 19 compatible (-source 1.7 -target 1.7, no clipPath, no missing glyphs)
 * - Clean empty space when widgets are disabled (NO placeholders, boxes, or stubs)
 * - Smooth Day/Night color interpolation via ClockCanvasView.bCol()
 */
final class WidgetRegistry {
    // Bitmask IDs (up to 63 extensible widgets without changing any watch face!)
    static final long M_WEATHER    = 1L << 0;
    static final long M_ALARM      = 1L << 1;
    static final long M_BATTERY    = 1L << 2;
    static final long M_RAM        = 1L << 3;
    static final long M_RAM_PCT    = 1L << 4;
    static final long M_WIFI       = 1L << 5;
    static final long M_SIGNAL_DBM = 1L << 6;
    static final long M_CPU        = 1L << 7;
    static final long M_STORAGE    = 1L << 8;
    static final long M_TEMP       = 1L << 9;
    static final long M_LIGHT      = 1L << 10;
    static final long M_DAYPROG    = 1L << 11;
    static final long M_YEARPROG   = 1L << 12;
    static final long M_MOON       = 1L << 13;
    static final long M_UPTIME     = 1L << 14;
    static final long M_NIGHT      = 1L << 15;
    static final long M_OTA        = 1L << 16;
    static final long M_ALL        = (1L << 17) - 1L;

    // Visual slot styles matching the 62 watch face design languages
    static final int STYLE_PILL      = 0; // Translucent/tinted rounded capsule
    static final int STYLE_INLINE    = 1; // Borderless hairline typography with dot separators
    static final int STYLE_CARD      = 2; // Recessed squircle complication tile
    static final int STYLE_BADGE_LUX = 3; // Horological metallic-rimmed window
    static final int STYLE_MONO_HUD  = 4; // Technical monospace readout with micro corner brackets
    static final int STYLE_RETRO     = 5; // Warm amber/paper/split-flap instrument tag
    static final int STYLE_STACK     = 6; // Clean vertical column for dial side margins

    // Alignment anchors for slot (ax, ay)
    static final int ALIGN_LEFT   = 0;
    static final int ALIGN_CENTER = 1;
    static final int ALIGN_RIGHT  = 2;

    // Vector icon types (zero alloc Canvas drawing)
    static final int ICON_NONE    = 0;
    static final int ICON_WEATHER = 1;
    static final int ICON_ALARM   = 2;
    static final int ICON_BATTERY = 3;
    static final int ICON_WIFI    = 4;
    static final int ICON_MOON    = 5;
    static final int ICON_SIGNAL  = 6;

    static final class WidgetDef {
        final int id;
        final long mask;
        final String prefKey;
        final boolean defEnabled;
        final String label;
        final int icon;

        WidgetDef(int id, long mask, String prefKey, boolean defEnabled, String label, int icon) {
            this.id = id;
            this.mask = mask;
            this.prefKey = prefKey;
            this.defEnabled = defEnabled;
            this.label = label;
            this.icon = icon;
        }
    }

    /**
     * Single source of truth for all widgets.
     * Priority order is array order (Weather first so every face gives it the prime slot).
     */
    static final WidgetDef[] DEFS = new WidgetDef[] {
        new WidgetDef(0,  M_WEATHER,    Prefs.KEY_W_WEATHER,    true,  "Погода",    ICON_WEATHER),
        new WidgetDef(1,  M_ALARM,      Prefs.KEY_W_ALARM,      true,  "Будильник", ICON_ALARM),
        new WidgetDef(2,  M_BATTERY,    Prefs.KEY_W_BATTERY,    true,  "Батарея",   ICON_BATTERY),
        new WidgetDef(3,  M_WIFI,       Prefs.KEY_W_WIFI,       true,  "Сеть",      ICON_WIFI),
        new WidgetDef(4,  M_MOON,       Prefs.KEY_W_MOON,       true,  "Луна",      ICON_MOON),
        new WidgetDef(5,  M_RAM,        Prefs.KEY_W_RAM,        true,  "ОЗУ",       ICON_NONE),
        new WidgetDef(6,  M_TEMP,       Prefs.KEY_W_TEMP,       false, "Темп.",     ICON_NONE),
        new WidgetDef(7,  M_CPU,        Prefs.KEY_W_CPU,        false, "ЦП",        ICON_NONE),
        new WidgetDef(8,  M_RAM_PCT,    Prefs.KEY_W_RAM_PCT,    false, "ОЗУ %",     ICON_NONE),
        new WidgetDef(9,  M_SIGNAL_DBM, Prefs.KEY_W_SIGNAL_DBM, false, "Сигнал",    ICON_SIGNAL),
        new WidgetDef(10, M_STORAGE,    Prefs.KEY_W_STORAGE,    false, "ПЗУ",       ICON_NONE),
        new WidgetDef(11, M_LIGHT,      Prefs.KEY_W_LIGHT,      false, "Свет",      ICON_NONE),
        new WidgetDef(12, M_DAYPROG,    Prefs.KEY_W_DAYPROG,    false, "День",      ICON_NONE),
        new WidgetDef(13, M_YEARPROG,   Prefs.KEY_W_YEARPROG,   false, "Год",       ICON_NONE),
        new WidgetDef(14, M_UPTIME,     Prefs.KEY_W_UPTIME,     false, "Аптайм",    ICON_NONE),
        new WidgetDef(15, M_NIGHT,      Prefs.KEY_W_NIGHT,      true,  "Режим",     ICON_NONE),
        new WidgetDef(16, M_OTA,        Prefs.KEY_W_OTA,        true,  "Версия",    ICON_NONE)
    };

    static final class SlotSpec {
        final float ax, ay;
        final float maxW, boxH;
        final int style;
        final int align;
        final int maxItems;
        final boolean fullText;
        final boolean showBox;
        final long allowMask;

        SlotSpec(float ax, float ay, float maxW, float boxH, int style, int align, int maxItems,
                 boolean fullText, long allowMask) {
            this.ax = ax;
            this.ay = ay;
            this.maxW = maxW;
            this.boxH = boxH;
            this.style = style;
            this.align = align;
            this.maxItems = maxItems;
            this.fullText = fullText;
            this.showBox = (style != STYLE_INLINE && style != STYLE_STACK);
            this.allowMask = allowMask;
        }
    }

    static final class FacePalette {
        final int bgDay, bgNight;
        final int borderDay, borderNight;
        final int textDay, textNight;
        final int mutedDay, mutedNight;
        final int accDay, accNight;
        final boolean useDynamicAccent;

        FacePalette(int bgD, int bgN, int bdD, int bdN, int txD, int txN, int muD, int muN, int acD, int acN, boolean dyn) {
            this.bgDay = bgD; this.bgNight = bgN;
            this.borderDay = bdD; this.borderNight = bdN;
            this.textDay = txD; this.textNight = txN;
            this.mutedDay = muD; this.mutedNight = muN;
            this.accDay = acD; this.accNight = acN;
            this.useDynamicAccent = dyn;
        }
    }

    static final class FaceConfig {
        final FacePalette pal;
        final long nativeMask;
        final SlotSpec s1;
        final SlotSpec s2;

        FaceConfig(FacePalette pal, long nativeMask, SlotSpec s1, SlotSpec s2) {
            this.pal = pal;
            this.nativeMask = nativeMask;
            this.s1 = s1;
            this.s2 = s2;
        }
    }

    // Reusable zero-alloc item pool (single-threaded UI draw)
    private static final int MAX_POOL = 24;
    private static final WidgetDef[] P_DEF = new WidgetDef[MAX_POOL];
    private static final String[] P_TXT = new String[MAX_POOL];
    private static final boolean[] P_ACTIVE = new boolean[MAX_POOL];
    private static final float[] ITEM_W = new float[MAX_POOL];

    // Cached formatted strings for zero steady-state onDraw() allocations
    private static int cBatRound = Integer.MIN_VALUE;
    private static String cBatStr = "0%";
    private static int cRamMb = Integer.MIN_VALUE;
    private static String cRamStr = "ОЗУ 0 МБ";
    private static int cDayPct = Integer.MIN_VALUE;
    private static String cDayStr = "ДЕНЬ 0%";
    private static boolean cAlOn = false;
    private static int cAlH = -1, cAlM = -1;
    private static String cAlStr = "Выкл";

    private static final FaceConfig[] FACES = new FaceConfig[Prefs.FACE_COUNT];

    private static FacePalette pal(int bgD, int bgN, int bdD, int bdN, int txD, int txN, int muD, int muN, int acD, int acN) {
        return new FacePalette(bgD, bgN, bdD, bdN, txD, txN, muD, muN, acD, acN, false);
    }

    private static FacePalette palDyn(int bgD, int bgN, int bdD, int bdN, int txD, int txN, int muD, int muN) {
        return new FacePalette(bgD, bgN, bdD, bdN, txD, txN, muD, muN, 0xFFFF9F0A, 0xFFDC2626, true);
    }

    private static SlotSpec s(float ax, float ay, float maxW, float boxH, int style, int align, int maxItems, boolean full) {
        return new SlotSpec(ax, ay, maxW, boxH, style, align, maxItems, full, M_ALL);
    }

    static {
        // ---- 0..21 (ClockCanvasView.java) ----
        // 0. Стендбай Дуо — sleek top-center pill above giant digits
        FACES[0] = new FaceConfig(
            palDyn(0xFF15161B, 0xFF140303, 0x44FFFFFF, 0x55991B1B, 0xFFF5F5F7, 0xFFCC3333, 0xFF9CA3AF, 0xFF7F1D1D),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_TEMP | M_DAYPROG | M_UPTIME | M_LIGHT | M_NIGHT | M_OTA,
            s(0.50f, 0.205f, 0.86f, 0.068f, STYLE_PILL, ALIGN_CENTER, 3, true),
            null
        );
        // 1. Модуль Ультра — embedded inside bottom edge of top hero card
        FACES[1] = new FaceConfig(
            palDyn(0xFF191C22, 0xFF150404, 0xFF2B313B, 0xFF3E1010, 0xFFF5F5F7, 0xFFCC2E2E, 0xFF8B949E, 0xFF7F1D1D),
            M_ALARM | M_LIGHT | M_UPTIME | M_NIGHT | M_OTA,
            s(0.09f, 0.402f, 0.82f, 0.056f, STYLE_INLINE, ALIGN_LEFT, 4, true),
            null
        );
        // 2. Калифорния — symmetric upper corner flanks beside circular dial (clear of side text at 0.20..0.80)
        FACES[2] = new FaceConfig(
            pal(0xCC18171A, 0xCC100303, 0x55EFE8D8, 0x55661414, 0xFFEFE8D8, 0xFFCC3B3B, 0xFF9E978B, 0xFF7F1D1D, 0xFFD63333, 0xFFDC2626),
            M_ALARM | M_BATTERY | M_RAM | M_WIFI | M_TEMP | M_DAYPROG | M_UPTIME | M_LIGHT | M_OTA,
            s(0.045f, 0.105f, 0.20f, 0.068f, STYLE_BADGE_LUX, ALIGN_LEFT, 1, false),
            s(0.955f, 0.105f, 0.20f, 0.068f, STYLE_BADGE_LUX, ALIGN_RIGHT, 1, false)
        );
        // 3. Хронограф Про — HUD badge inside right panel + left margin stack
        FACES[3] = new FaceConfig(
            pal(0xFF14181F, 0xFF100303, 0xFF2E3542, 0xFF3A0F0F, 0xFFF2F5F9, 0xFFCC2E2E, 0xFF7F8A9C, 0xFF7F1D1D, 0xFFFF4F17, 0xFFDC2626),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_TEMP | M_LIGHT | M_DAYPROG | M_OTA,
            s(0.72f, 0.372f, 0.24f, 0.056f, STYLE_MONO_HUD, ALIGN_LEFT, 1, false),
            s(0.024f, 0.50f, 0.132f, 0.62f, STYLE_STACK, ALIGN_LEFT, 4, false)
        );
        // 4. Материалы Ю — pill cleanly below 2xN pastel grid + subtle header above grid
        FACES[4] = new FaceConfig(
            palDyn(0xFF1B212E, 0xFF180505, 0x38D0E4FF, 0x447F1D1D, 0xFFE3E2E6, 0xFFCC3333, 0xFF9CA3AF, 0xFF7F1D1D),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_LIGHT | M_TEMP | M_DAYPROG | M_OTA,
            s(0.715f, 0.935f, 0.45f, 0.064f, STYLE_PILL, ALIGN_CENTER, 2, true),
            s(0.715f, 0.065f, 0.45f, 0.056f, STYLE_INLINE, ALIGN_CENTER, 2, false)
        );
        // 5. Концентрик — balanced left flank beside concentric rings
        FACES[5] = new FaceConfig(
            palDyn(0xFF10151F, 0xFF120303, 0x44E2E8F0, 0x447F1D1D, 0xFFF5F5F7, 0xFFCC2E2E, 0xFF9CA3AF, 0xFF7F1D1D),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_LIGHT | M_TEMP | M_DAYPROG | M_OTA,
            s(0.024f, 0.50f, 0.142f, 0.68f, STYLE_STACK, ALIGN_LEFT, 5, false),
            null
        );
        // 6. Точки Матрица — monochrome dot-matrix HUD strip above digits
        FACES[6] = new FaceConfig(
            pal(0xFF0E0E10, 0xFF100303, 0xFF2B2B30, 0xFF3A0F0F, 0xFFF2F2F2, 0xFFCC2A2A, 0xFF7D7D82, 0xFF7F1D1D, 0xFFD71921, 0xFFDC2626),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_LIGHT | M_TEMP | M_UPTIME | M_OTA,
            s(0.50f, 0.195f, 0.86f, 0.066f, STYLE_MONO_HUD, ALIGN_CENTER, 3, true),
            null
        );
        // 7. Браун Классика — clean Swiss industrial upper corner tags clear of side text
        FACES[7] = new FaceConfig(
            pal(0xFF181818, 0xFF0E0303, 0xFF383834, 0xFF330C0C, 0xFFEAEAE6, 0xFFCC2E2E, 0xFF8C8C88, 0xFF7F1D1D, 0xFFF2C918, 0xFF991B1B),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_LIGHT | M_TEMP | M_DAYPROG | M_OTA,
            s(0.055f, 0.105f, 0.19f, 0.066f, STYLE_BADGE_LUX, ALIGN_LEFT, 1, false),
            s(0.945f, 0.105f, 0.19f, 0.066f, STYLE_BADGE_LUX, ALIGN_RIGHT, 1, false)
        );
        // 8. Ретро Флип — warm split-flap badge top-center between date & alarm
        FACES[8] = new FaceConfig(
            palDyn(0xFF1A1B20, 0xFF120303, 0xFF333640, 0xFF3B0E0E, 0xFFF2F2F0, 0xFFCC3333, 0xFF8E8E93, 0xFF7F1D1D),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_LIGHT | M_TEMP | M_DAYPROG | M_OTA,
            s(0.56f, 0.082f, 0.28f, 0.062f, STYLE_RETRO, ALIGN_CENTER, 1, false),
            null
        );
        // 9. Кибер Прибор — full-width bottom terminal strip strictly inside corner brackets
        FACES[9] = new FaceConfig(
            pal(0xCC06131C, 0xCC120303, 0x8800E5FF, 0x88991B1B, 0xFFE0F7FA, 0xFFCC3333, 0xFF4F7B88, 0xFF7F1D1D, 0xFF00E5FF, 0xFFDC2626),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_LIGHT | M_TEMP | M_DAYPROG | M_UPTIME | M_OTA,
            s(0.50f, 0.855f, 0.82f, 0.068f, STYLE_MONO_HUD, ALIGN_CENTER, 3, true),
            null
        );
        // 10. Северное Сияние — frosted glass pill floating calmly above date
        FACES[10] = new FaceConfig(
            pal(0x2AFFFFFF, 0x287F1D1D, 0x4CFFFFFF, 0x55991B1B, 0xFFF8FAFC, 0xFFCC3333, 0xBBF8FAFC, 0xFF7F1D1D, 0xFF5EEAD4, 0xFFDC2626),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_LIGHT | M_TEMP | M_DAYPROG | M_OTA,
            s(0.50f, 0.11f, 0.68f, 0.068f, STYLE_PILL, ALIGN_CENTER, 2, true),
            null
        );
        // 11. Ночной Уголь — ultra-dim borderless crimson inline strip preserving night vision
        FACES[11] = new FaceConfig(
            pal(0x00000000, 0x00000000, 0x00000000, 0x00000000, 0xFF991B1B, 0xFF991B1B, 0xFF6B1414, 0xFF6B1414, 0xFFDC2626, 0xFFDC2626),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_LIGHT | M_TEMP | M_DAYPROG | M_OTA,
            s(0.50f, 0.12f, 0.74f, 0.058f, STYLE_INLINE, ALIGN_CENTER, 3, true),
            null
        );
        // 12. Минимал Типографика — airy symmetric side wings flanking stacked HH/MM
        FACES[12] = new FaceConfig(
            palDyn(0x00000000, 0x00000000, 0x00000000, 0x00000000, 0xFFE4E4E7, 0xFFCC3333, 0xFF71717A, 0xFF7F1D1D),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_LIGHT | M_TEMP | M_DAYPROG | M_OTA,
            s(0.06f, 0.50f, 0.23f, 0.44f, STYLE_STACK, ALIGN_LEFT, 4, false),
            s(0.94f, 0.50f, 0.23f, 0.44f, STYLE_STACK, ALIGN_RIGHT, 4, false)
        );
        // 13. Баухаус Геометрия — editorial side stacks on warm paper
        FACES[13] = new FaceConfig(
            pal(0x00000000, 0x00000000, 0x00000000, 0x00000000, 0xFF18181B, 0xFFCC3333, 0xFF52525B, 0xFF7F1D1D, 0xFFE11D48, 0xFFDC2626),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_LIGHT | M_TEMP | M_OTA,
            s(0.05f, 0.34f, 0.19f, 0.22f, STYLE_STACK, ALIGN_LEFT, 2, false),
            s(0.95f, 0.67f, 0.19f, 0.22f, STYLE_STACK, ALIGN_RIGHT, 2, false)
        );
        // 14. Аналоговый Радар — emerald sonar telemetry columns flanking radar disc
        FACES[14] = new FaceConfig(
            pal(0x99041812, 0x99100303, 0x6610B981, 0x66991B1B, 0xFFD1FAE5, 0xFFCC3333, 0xFF10B981, 0xFF7F1D1D, 0xFF34D399, 0xFFDC2626),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_LIGHT | M_TEMP | M_OTA,
            s(0.048f, 0.32f, 0.19f, 0.24f, STYLE_STACK, ALIGN_LEFT, 2, false),
            s(0.952f, 0.70f, 0.19f, 0.24f, STYLE_STACK, ALIGN_RIGHT, 2, false)
        );
        // 15. Лунная Полночь — calm starlight badge under serif time
        FACES[15] = new FaceConfig(
            pal(0x331E293B, 0x33180404, 0x55FDE68A, 0x557F1D1D, 0xFFF8FAFC, 0xFFCC3333, 0xFF94A3B8, 0xFF7F1D1D, 0xFFFDE68A, 0xFF991B1B),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_DAYPROG | M_OTA,
            s(0.39f, 0.745f, 0.54f, 0.068f, STYLE_PILL, ALIGN_LEFT, 2, true),
            null
        );
        // 16. Станция Киото — clean railway footer strip beside vermilion pillar
        FACES[16] = new FaceConfig(
            pal(0xFF1C1714, 0xFF120303, 0x66DC2626, 0x667F1D1D, 0xFFF5EFE6, 0xFFCC3333, 0xFFA8A29E, 0xFF7F1D1D, 0xFFDC2626, 0xFF991B1B),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_TEMP | M_OTA,
            s(0.13f, 0.915f, 0.75f, 0.056f, STYLE_INLINE, ALIGN_LEFT, 4, true),
            null
        );
        // 17. Неон Трубка — glowing accent readout strictly inside top of neon frame
        FACES[17] = new FaceConfig(
            palDyn(0x880B0B14, 0x88120303, 0x99FFFFFF, 0x88991B1B, 0xFFFFFFFF, 0xFFFFB4B4, 0xBBFFFFFF, 0xFF7F1D1D),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_OTA,
            s(0.50f, 0.244f, 0.64f, 0.056f, STYLE_MONO_HUD, ALIGN_CENTER, 1, true),
            null
        );
        // 18. Авиационный Прибор — cockpit side telemetry columns beside dial
        FACES[18] = new FaceConfig(
            pal(0x990F172A, 0x99100303, 0x66475569, 0x55551111, 0xFFBEF264, 0xFFCC3333, 0xFF94A3B8, 0xFF7F1D1D, 0xFFF97316, 0xFFDC2626),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_TEMP | M_OTA,
            s(0.048f, 0.33f, 0.19f, 0.24f, STYLE_STACK, ALIGN_LEFT, 2, false),
            s(0.952f, 0.70f, 0.19f, 0.24f, STYLE_STACK, ALIGN_RIGHT, 2, false)
        );
        // 19. Стекло Градиент — visionOS frosted pill STRICTLY inside the floating glass card
        FACES[19] = new FaceConfig(
            pal(0x2AFFFFFF, 0x267F1D1D, 0x4DFFFFFF, 0x4D991B1B, 0xFFFFFFFF, 0xFFCC3333, 0xCCF8FAFC, 0xFF7F1D1D, 0xFFFFFFFF, 0xFFDC2626),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_OTA,
            s(0.50f, 0.215f, 0.64f, 0.062f, STYLE_PILL, ALIGN_CENTER, 2, true),
            null
        );
        // 20. Сканди Утро — calm tinted badge tucked cleanly above date on left column
        FACES[20] = new FaceConfig(
            pal(0xFF23302B, 0xFF1A0404, 0xFF334941, 0xFF3B0E0E, 0xFFF3F4F6, 0xFFCC3333, 0xFF9CA3AF, 0xFF7F1D1D, 0xFF6EE7B7, 0xFF991B1B),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_TEMP | M_DAYPROG,
            s(0.058f, 0.082f, 0.40f, 0.060f, STYLE_PILL, ALIGN_LEFT, 1, true),
            null
        );
        // 21. Винтаж Никси — warm brass tube-deck badge top-center between date & alarm
        FACES[21] = new FaceConfig(
            pal(0xCC1A0F08, 0xCC120303, 0xFF6E4121, 0xFF4A1212, 0xFFFFE0A3, 0xFFCC3333, 0xFFA87854, 0xFF7F1D1D, 0xFFFF6B00, 0xFFDC2626),
            M_BATTERY | M_RAM | M_WIFI | M_ALARM | M_OTA,
            s(0.50f, 0.168f, 0.64f, 0.058f, STYLE_RETRO, ALIGN_CENTER, 2, true),
            null
        );

        // ---- 22..36 (FacesBatchA.java) ----
        // 22. Шёлк Графит — crisp pill above date on left column
        FACES[22] = new FaceConfig(
            pal(0xFF1F232B, 0xFF160907, 0xFF2E3440, 0xFF3D1610, 0xFFF4F5F7, 0xFFC95B3C, 0xFF8B929E, 0xFF6E2F20, 0xFF4DA3FF, 0xFF9E3E26),
            M_WIFI | M_TEMP | M_MOON | M_ALARM,
            s(0.072f, 0.135f, 0.44f, 0.068f, STYLE_PILL, ALIGN_LEFT, 2, true),
            null
        );
        // 23. Палитра Времени — translucent dark pill floating calmly on middle-lower band
        FACES[23] = new FaceConfig(
            pal(0x5A000000, 0x5A000000, 0x44FFFFFF, 0x449E3E26, 0xFFFFFFFF, 0xFFD4653F, 0xDDFFFFFF, 0xFF9E502B, 0xFFFFE6A3, 0xFFD4653F),
            M_BATTERY | M_TEMP | M_DAYPROG | M_WIFI | M_SIGNAL_DBM | M_YEARPROG,
            s(0.50f, 0.675f, 0.80f, 0.078f, STYLE_PILL, ALIGN_CENTER, 3, true),
            null
        );
        // 24. Рельефный Ультра — tactical HUD strip strictly below azimuth tape & inside octagon bezel
        FACES[24] = new FaceConfig(
            pal(0xFF151920, 0xFF120705, 0xFF303842, 0xFF3A1610, 0xFFF8F6F1, 0xFFD94E2A, 0xFF7F8790, 0xFF5F2417, 0xFFFF6A1A, 0xFFB33218),
            M_BATTERY | M_TEMP | M_CPU | M_SIGNAL_DBM,
            s(0.50f, 0.228f, 0.72f, 0.068f, STYLE_MONO_HUD, ALIGN_CENTER, 3, true),
            null
        );
        // 25. Стеклянная Капля — liquid glass capsule centered between upper floating pills
        FACES[25] = new FaceConfig(
            pal(0x36FFFFFF, 0x241E0D09, 0x667EC8FF, 0x558F3D2A, 0xFFF5F9FF, 0xFFC9664C, 0xFFA8BCD8, 0xFF6E3629, 0xFF7EC8FF, 0xFF8F3D2A),
            M_BATTERY | M_LIGHT | M_WIFI | M_MOON | M_OTA,
            s(0.50f, 0.145f, 0.36f, 0.076f, STYLE_PILL, ALIGN_CENTER, 1, false),
            null
        );
        // 26. Секторная Шкала — symmetric corner luxury plaques above vertical bars
        FACES[26] = new FaceConfig(
            pal(0xFF20232A, 0xFF120705, 0x88E8C170, 0x77A64829, 0xFFEFECE4, 0xFFCF6A42, 0xFF8F95A0, 0xFF693622, 0xFFE8C170, 0xFFA64829),
            M_BATTERY | M_DAYPROG,
            s(0.095f, 0.105f, 0.165f, 0.076f, STYLE_BADGE_LUX, ALIGN_CENTER, 1, false),
            s(0.905f, 0.105f, 0.165f, 0.076f, STYLE_BADGE_LUX, ALIGN_CENTER, 1, false)
        );
        // 27. Пульс Света — symmetric outer flanks beside starburst ring
        FACES[27] = new FaceConfig(
            pal(0x00000000, 0x00000000, 0x00000000, 0x00000000, 0xFFF2F6FF, 0xFFC75336, 0xFF6E7FA0, 0xFF57251A, 0xFF5C9DFF, 0xFF993520),
            M_BATTERY | M_CPU | M_WIFI | M_RAM_PCT | M_SIGNAL_DBM,
            s(0.055f, 0.50f, 0.18f, 0.38f, STYLE_STACK, ALIGN_LEFT, 3, false),
            s(0.945f, 0.50f, 0.18f, 0.38f, STYLE_STACK, ALIGN_RIGHT, 3, false)
        );
        // 28. Галька Мята — symmetric pastel mint pills flanking top date clear of tilted tiles
        FACES[28] = new FaceConfig(
            pal(0xFFCCE4DA, 0xFF1B0C08, 0x661B8A6B, 0x55943E26, 0xFF132A22, 0xFFCE6744, 0xFF4E6F62, 0xFF6E3422, 0xFF1B8A6B, 0xFF943E26),
            M_BATTERY | M_TEMP | M_WIFI | M_LIGHT,
            s(0.030f, 0.082f, 0.20f, 0.062f, STYLE_PILL, ALIGN_LEFT, 1, false),
            s(0.970f, 0.082f, 0.20f, 0.062f, STYLE_PILL, ALIGN_RIGHT, 1, false)
        );
        // 29. Фигурный Обод — soft lavender/white chip flanks beside scalloped dial
        FACES[29] = new FaceConfig(
            pal(0xFFFFFFFF, 0xFF1B0C0A, 0x446B4EFF, 0x44913829, 0xFF24193B, 0xFFCC5E45, 0xFF6E5D8A, 0xFF6B2E22, 0xFF6B4EFF, 0xFF913829),
            M_BATTERY | M_MOON | M_RAM_PCT | M_SIGNAL_DBM,
            s(0.045f, 0.46f, 0.21f, 0.078f, STYLE_PILL, ALIGN_LEFT, 1, false),
            s(0.955f, 0.46f, 0.21f, 0.078f, STYLE_PILL, ALIGN_RIGHT, 1, false)
        );
        // 30. Лента Тона — warm terracotta pill tucked beneath date on top-right
        FACES[30] = new FaceConfig(
            pal(0xFF2C231C, 0xFF1B0A07, 0x77D98245, 0x668F3E22, 0xFFFFF5E6, 0xFFD66B42, 0xFFB8A994, 0xFF6E3420, 0xFFD98245, 0xFF994222),
            M_DAYPROG | M_YEARPROG | M_BATTERY | M_RAM_PCT | M_TEMP | M_UPTIME,
            s(0.94f, 0.34f, 0.36f, 0.074f, STYLE_PILL, ALIGN_RIGHT, 1, true),
            null
        );
        // 31. Экспрессивный Блок — cream-on-terracotta pill nestled inside top of hero block
        FACES[31] = new FaceConfig(
            pal(0x28FFF5E8, 0x26D46644, 0x55FFF5E8, 0x449E442A, 0xFFFFF5E8, 0xFFD46644, 0xDDFFF5E8, 0xFF9E442A, 0xFFFFE5B8, 0xFFD46644),
            M_BATTERY | M_CPU | M_WIFI | M_STORAGE,
            s(0.295f, 0.145f, 0.46f, 0.072f, STYLE_PILL, ALIGN_CENTER, 2, true),
            null
        );
        // 32. Поляна Пиксель — calm translucent sky pill floating above gentle hills
        FACES[32] = new FaceConfig(
            pal(0x52FFFFFF, 0x401A0C08, 0x44162B3D, 0x448F3A26, 0xFF162B3D, 0xFFCA6242, 0xFF4E687D, 0xFF613022, 0xFFF0A830, 0xFF9E4229),
            M_BATTERY | M_WIFI | M_TEMP | M_DAYPROG | M_LIGHT | M_MOON,
            s(0.50f, 0.625f, 0.72f, 0.072f, STYLE_PILL, ALIGN_CENTER, 3, true),
            null
        );
        // 33. Кубики Смысла — embedded chip INSIDE top-right area of the double bento time card
        FACES[33] = new FaceConfig(
            pal(0xFF252C3D, 0xFF1D0C0A, 0x663D7EFF, 0x667A2E1B, 0xFFF7F8FA, 0xFFCF6543, 0xFF9CA6B8, 0xFF6B3121, 0xFF3D7EFF, 0xFF9E3A24),
            M_WIFI | M_BATTERY | M_RAM_PCT | M_CPU,
            s(0.625f, 0.092f, 0.26f, 0.062f, STYLE_PILL, ALIGN_RIGHT, 1, false),
            null
        );
        // 34. Тихая Линия — pure typographic ink line top-left opposite alarm
        FACES[34] = new FaceConfig(
            pal(0x00000000, 0x00000000, 0x00000000, 0x00000000, 0xFF18181A, 0xFFC25A3C, 0xFF84848A, 0xFF5E2B1E, 0xFFD93A2B, 0xFF99301C),
            M_BATTERY | M_TEMP | M_DAYPROG | M_ALARM,
            s(0.10f, 0.10f, 0.56f, 0.062f, STYLE_INLINE, ALIGN_LEFT, 3, true),
            null
        );
        // 35. Два Квадрата — quiet monochrome inline strip strictly above twin squares
        FACES[35] = new FaceConfig(
            pal(0x00000000, 0x00000000, 0x00000000, 0x00000000, 0xFFEAEAEA, 0xFFB85134, 0xFF6B6D72, 0xFF592619, 0xFFD4D4D4, 0xFF8A3923),
            M_BATTERY | M_RAM_PCT | M_TEMP | M_WIFI,
            s(0.50f, 0.100f, 0.72f, 0.056f, STYLE_INLINE, ALIGN_CENTER, 3, true),
            null
        );
        // 36. Воздух Бумаги — delicate carmine/taupe inline strip strictly above paper frame
        FACES[36] = new FaceConfig(
            pal(0x00000000, 0x00000000, 0x00000000, 0x00000000, 0xFF24211D, 0xFFC4603E, 0xFF8F877A, 0xFF612F1F, 0xFFB83227, 0xFF8F2B1A),
            M_BATTERY | M_DAYPROG | M_YEARPROG | M_MOON,
            s(0.50f, 0.095f, 0.62f, 0.058f, STYLE_INLINE, ALIGN_CENTER, 3, true),
            null
        );

        // ---- 37..51 (FacesBatchB.java) ----
        // 37. Ось Покоя — twin hairline slots flanking the calm vertical axis
        FACES[37] = new FaceConfig(
            pal(0x00000000, 0x00000000, 0x00000000, 0x00000000, 0xFFECEEF2, 0xFFBF593B, 0xFF7C818B, 0xFF5E2B1E, 0xFF6CA0DC, 0xFF8F3E28),
            M_BATTERY | M_WIFI | M_LIGHT,
            s(0.44f, 0.195f, 0.36f, 0.058f, STYLE_INLINE, ALIGN_RIGHT, 1, true),
            s(0.56f, 0.195f, 0.36f, 0.058f, STYLE_INLINE, ALIGN_LEFT, 2, false)
        );
        // 38. Монолит Тени — austere stone inline strip above split monolith digits
        FACES[38] = new FaceConfig(
            pal(0x00000000, 0x00000000, 0x00000000, 0x00000000, 0xFFF3F3F0, 0xFFBD4C30, 0xFF7A7A82, 0xFF5E2618, 0xFFA8A8B0, 0xFF7A2F1D),
            M_BATTERY | M_WIFI | M_TEMP | M_DAYPROG | M_CPU,
            s(0.50f, 0.215f, 0.78f, 0.062f, STYLE_INLINE, ALIGN_CENTER, 3, true),
            null
        );
        // 39. Каменный Сад — serene zen inline strip on left above ripple area
        FACES[39] = new FaceConfig(
            pal(0x00000000, 0x00000000, 0x00000000, 0x00000000, 0xFF2A2825, 0xFFC25E3D, 0xFF7E7970, 0xFF5C2C1D, 0xFF8C5A3C, 0xFF8A3F26),
            M_BATTERY | M_DAYPROG | M_YEARPROG | M_MOON | M_ALARM,
            s(0.088f, 0.655f, 0.44f, 0.068f, STYLE_INLINE, ALIGN_LEFT, 2, true),
            null
        );
        // 40. Перекидной Зал — departure-board brass badge between flip tiles & bottom line
        FACES[40] = new FaceConfig(
            pal(0xFF1F2126, 0xFF140906, 0x66F0B429, 0x55A64C1E, 0xFFF4F1E8, 0xFFD16840, 0xFF9A9892, 0xFF6E3622, 0xFFF0B429, 0xFFA64C1E),
            M_WIFI | M_BATTERY | M_TEMP | M_DAYPROG | M_UPTIME,
            s(0.50f, 0.832f, 0.78f, 0.060f, STYLE_RETRO, ALIGN_CENTER, 3, true),
            null
        );
        // 41. Фосфорный Эфир — oscilloscope green top readout strictly above 7-seg digits
        FACES[41] = new FaceConfig(
            pal(0xAA081F15, 0xAA100503, 0x7757FF9A, 0x668C3B1F, 0xFF57FF9A, 0xFFB8522E, 0xFF247849, 0xFF522314, 0xFFA8FFD0, 0xFF8C3B1F),
            M_BATTERY | M_WIFI | M_TEMP | M_RAM_PCT | M_SIGNAL_DBM | M_CPU,
            s(0.50f, 0.112f, 0.82f, 0.058f, STYLE_MONO_HUD, ALIGN_CENTER, 3, true),
            null
        );
        // 42. Магнитная Кассета — cream label readout nestled in right side of orange header strip
        FACES[42] = new FaceConfig(
            pal(0x33000000, 0x33000000, 0x55FFFFFF, 0x44CC643E, 0xFFFFFFFF, 0xFFCC643E, 0xEEFFF5E6, 0xFF99391B, 0xFFFFE5B8, 0xFFCC643E),
            M_BATTERY | M_WIFI | M_TEMP | M_DAYPROG | M_UPTIME | M_STORAGE,
            s(0.875f, 0.172f, 0.36f, 0.052f, STYLE_RETRO, ALIGN_RIGHT, 1, false),
            null
        );
        // 43. Ламповый Тюнер — warm amber tuner readout strip nestled between digits & glass dial
        FACES[43] = new FaceConfig(
            pal(0xFF1A140F, 0xFF100604, 0x66B59970, 0x556B331B, 0xFFFFE1A3, 0xFFD16838, 0xFFB59970, 0xFF6B331B, 0xFFE64D2E, 0xFF9E2B16),
            M_BATTERY | M_DAYPROG | M_LIGHT | M_SIGNAL_DBM,
            s(0.50f, 0.502f, 0.78f, 0.062f, STYLE_RETRO, ALIGN_CENTER, 3, true),
            null
        );
        // 44. Телеграфный Штамп — ink stamp nestled strictly between punch tape & double frame
        FACES[44] = new FaceConfig(
            pal(0xFFE6D9B8, 0xFF140906, 0x88B53A2A, 0x668F2B1A, 0xFF241F17, 0xFFC4603C, 0xFF786D57, 0xFF612E1E, 0xFFB53A2A, 0xFF8F2B1A),
            M_BATTERY | M_RAM | M_WIFI | M_OTA | M_UPTIME,
            s(0.435f, 0.148f, 0.68f, 0.058f, STYLE_RETRO, ALIGN_CENTER, 2, true),
            null
        );
        // 45. Кинескоп Вечера — warm amber teletext band strictly inside CRT bezel
        FACES[45] = new FaceConfig(
            pal(0xBB23170C, 0xBB120703, 0x77FFB142, 0x669E421B, 0xFFFFB142, 0xFFCC5D28, 0xFF8F5E22, 0xFF5E2812, 0xFFFFD480, 0xFF9E421B),
            M_BATTERY | M_TEMP | M_RAM_PCT | M_CPU | M_STORAGE,
            s(0.50f, 0.715f, 0.76f, 0.072f, STYLE_MONO_HUD, ALIGN_CENTER, 3, true),
            null
        );
        // 46. Альтиметр Орион — cockpit MFD readout inside right panel between time & telemetry lines
        FACES[46] = new FaceConfig(
            pal(0xFF101820, 0xFF100604, 0x882EC4B6, 0x668F3822, 0xFFF0F4F8, 0xFFC95B3C, 0xFF7C8794, 0xFF5E291D, 0xFFFF8A3D, 0xFF99381D),
            M_BATTERY | M_TEMP | M_CPU | M_RAM_PCT | M_SIGNAL_DBM | M_DAYPROG,
            s(0.725f, 0.482f, 0.37f, 0.058f, STYLE_MONO_HUD, ALIGN_CENTER, 1, false),
            null
        );
        // 47. Студийный Пульт — recessed dark LCD strip bridging upper deck & LED meters
        FACES[47] = new FaceConfig(
            pal(0xFF15171A, 0xFF120705, 0xFF33373E, 0xFF3B150E, 0xFFF5F6F2, 0xFFCE5D3A, 0xFF9CA3AF, 0xFF632B1D, 0xFFFF4D1A, 0xFFA63317),
            M_BATTERY | M_RAM_PCT | M_CPU | M_WIFI,
            s(0.50f, 0.575f, 0.88f, 0.068f, STYLE_MONO_HUD, ALIGN_CENTER, 3, true),
            null
        );
        // 48. Предел Оборотов — race-dash readout centered inside upper tachometer arc
        FACES[48] = new FaceConfig(
            pal(0xCC14161A, 0xCC120504, 0x77E03131, 0x669E211A, 0xFFF7F7F5, 0xFFCA5236, 0xFF6F737A, 0xFF5A2218, 0xFFE03131, 0xFF9E211A),
            M_TEMP | M_CPU | M_BATTERY | M_RAM_PCT,
            s(0.50f, 0.355f, 0.40f, 0.068f, STYLE_MONO_HUD, ALIGN_CENTER, 1, true),
            null
        );
        // 49. Тепловой Мост — olive instrument readout clear between digits & channels
        FACES[49] = new FaceConfig(
            pal(0xFF212622, 0xFF120804, 0x66F2B705, 0x5599581A, 0xFFE6F2D9, 0xFFC26438, 0xFF7E8E76, 0xFF5C2F1C, 0xFFF2B705, 0xFF99581A),
            M_TEMP | M_CPU | M_RAM | M_RAM_PCT | M_SIGNAL_DBM,
            s(0.68f, 0.492f, 0.52f, 0.054f, STYLE_MONO_HUD, ALIGN_CENTER, 2, true),
            null
        );
        // 50. Глубокий Сонар — cyan telemetry slot inside right column beneath mono time
        FACES[50] = new FaceConfig(
            pal(0xBB092028, 0xBB100504, 0x883EE2C9, 0x668F3420, 0xFFB8F5FF, 0xFFC25335, 0xFF2F6E7A, 0xFF522317, 0xFF3EE2C9, 0xFF8F3420),
            M_BATTERY | M_CPU | M_RAM_PCT | M_SIGNAL_DBM,
            s(0.56f, 0.485f, 0.38f, 0.058f, STYLE_MONO_HUD, ALIGN_LEFT, 1, false),
            null
        );
        // 51. Хронометр Бюро — dark gilt badge under digital time + right above left dial
        FACES[51] = new FaceConfig(
            pal(0xFF26272B, 0xFF120705, 0x88FFD200, 0x66A86A1E, 0xFFF4F4F0, 0xFFC75D3B, 0xFF808286, 0xFF5C2B1C, 0xFFFFD200, 0xFFA86A1E),
            M_ALARM | M_BATTERY | M_TEMP | M_WIFI | M_LIGHT,
            s(0.522f, 0.515f, 0.40f, 0.062f, STYLE_BADGE_LUX, ALIGN_LEFT, 1, true),
            s(0.27f, 0.10f, 0.34f, 0.058f, STYLE_BADGE_LUX, ALIGN_CENTER, 1, false)
        );

        // ---- 52..61 (FacesPremium.java) ----
        // 52. Дымчатый Сапфир — champagne-gold plaque STRICTLY inside innermost sapphire bevel
        FACES[52] = new FaceConfig(
            pal(0xCC121720, 0xCC100604, 0x99D6B97A, 0x88994C2A, 0xFFF5F2EA, 0xFFCC6C47, 0xFF8E97A6, 0xFF633424, 0xFFD6B97A, 0xFF994C2A),
            M_BATTERY | M_TEMP | M_DAYPROG | M_YEARPROG | M_MOON,
            s(0.50f, 0.658f, 0.58f, 0.064f, STYLE_BADGE_LUX, ALIGN_CENTER, 2, true),
            null
        );
        // 53. Солнечное Гильоше — symmetric gold horological flanks outside circular dial
        FACES[53] = new FaceConfig(
            pal(0xBB191D26, 0xBB120705, 0x88DFC07C, 0x779E502B, 0xFFF7F1E1, 0xFFCF6A44, 0xFF9DA1A8, 0xFF663523, 0xFFDFC07C, 0xFF9E502B),
            M_MOON | M_BATTERY | M_TEMP | M_YEARPROG,
            s(0.052f, 0.50f, 0.18f, 0.36f, STYLE_STACK, ALIGN_LEFT, 3, false),
            s(0.948f, 0.50f, 0.18f, 0.36f, STYLE_STACK, ALIGN_RIGHT, 3, false)
        );
        // 54. Золотой Турбийон — obsidian & gold complication window under right serif digits
        FACES[54] = new FaceConfig(
            pal(0xCC121116, 0xCC100604, 0x99D8AE5E, 0x88994922, 0xFFF5ECD6, 0xFFC9643C, 0xFF8F8573, 0xFF5E2E1E, 0xFFD8AE5E, 0xFF994922),
            M_BATTERY | M_TEMP | M_MOON | M_YEARPROG,
            s(0.56f, 0.708f, 0.36f, 0.064f, STYLE_BADGE_LUX, ALIGN_LEFT, 1, true),
            null
        );
        // 55. Дальномер М — crisp optical viewfinder strip STRICTLY inside brightline frame
        FACES[55] = new FaceConfig(
            pal(0xCC171719, 0xCC100604, 0x66F4F2EC, 0x66A62121, 0xFFF4F2EC, 0xFFC95B3D, 0xFF7E7B76, 0xFF5C2B1E, 0xFFE02B2B, 0xFFA62121),
            M_BATTERY | M_LIGHT | M_TEMP | M_SIGNAL_DBM,
            s(0.50f, 0.698f, 0.70f, 0.066f, STYLE_MONO_HUD, ALIGN_CENTER, 2, true),
            null
        );
        // 56. Вокзальный Мастер — Swiss station departure badge under right board
        FACES[56] = new FaceConfig(
            pal(0xFFEBEAE4, 0xFF140906, 0x88D61E26, 0x77A62121, 0xFF141416, 0xFFC95E3E, 0xFF707075, 0xFF5F2C1E, 0xFFD61E26, 0xFFA62121),
            M_ALARM | M_BATTERY | M_TEMP | M_WIFI | M_YEARPROG,
            s(0.562f, 0.885f, 0.36f, 0.064f, STYLE_BADGE_LUX, ALIGN_LEFT, 1, true),
            null
        );
        // 57. Керамика Дзэн — quiet porcelain & cinnabar strip STRICTLY inside double cartouche frame
        FACES[57] = new FaceConfig(
            pal(0x00000000, 0x00000000, 0x00000000, 0x00000000, 0xFF222624, 0xFFC26444, 0xFF737B76, 0xFF5B3022, 0xFFC1442E, 0xFF993221),
            M_BATTERY | M_DAYPROG | M_LIGHT | M_YEARPROG,
            s(0.105f, 0.672f, 0.56f, 0.066f, STYLE_INLINE, ALIGN_LEFT, 3, true),
            null
        );
        // 58. Титановый Хронограф — symmetric brushed titanium badges flanking date top-left & top-right
        FACES[58] = new FaceConfig(
            pal(0xFF181B21, 0xFF100605, 0x88FF7F3E, 0x77A6421E, 0xFFF2F4F7, 0xFFCB6342, 0xFF8A94A3, 0xFF5E2E20, 0xFFFF7F3E, 0xFFA6421E),
            M_TEMP | M_BATTERY | M_CPU | M_DAYPROG | M_WIFI | M_STORAGE | M_RAM_PCT,
            s(0.040f, 0.098f, 0.21f, 0.064f, STYLE_BADGE_LUX, ALIGN_LEFT, 1, false),
            s(0.960f, 0.098f, 0.21f, 0.064f, STYLE_BADGE_LUX, ALIGN_RIGHT, 1, false)
        );
        // 59. Янтарный Горизонт — warm liquid-amber pill resting under mirrored reflection
        FACES[59] = new FaceConfig(
            pal(0x36F2A541, 0x2E993F1B, 0x66F2A541, 0x55993F1B, 0xFFFFF2DC, 0xFFD16938, 0xFFC9A172, 0xFF69341C, 0xFFF2A541, 0xFF993F1B),
            M_BATTERY | M_TEMP | M_DAYPROG | M_LIGHT | M_YEARPROG | M_MOON,
            s(0.50f, 0.812f, 0.72f, 0.068f, STYLE_PILL, ALIGN_CENTER, 3, true),
            null
        );
        // 60. Лунный Обсидиан — obsidian & champagne-gold complication plaque under serif time
        FACES[60] = new FaceConfig(
            pal(0xCC11131D, 0xCC100604, 0x88D4B473, 0x778F4A26, 0xFFF3EFE4, 0xFFC4603E, 0xFF7C8496, 0xFF572A1C, 0xFFD4B473, 0xFF8F4A26),
            M_MOON | M_BATTERY | M_TEMP | M_YEARPROG | M_DAYPROG | M_WIFI,
            s(0.545f, 0.542f, 0.39f, 0.066f, STYLE_BADGE_LUX, ALIGN_LEFT, 1, true),
            null
        );
        // 61. Женевский Изумруд — TWIN recessed emerald & rose-gold plaques flanking moonphase strictly inside double frame
        FACES[61] = new FaceConfig(
            pal(0xFF072119, 0xFF100705, 0xFFE0B286, 0xFF994D2B, 0xFFF7F1E3, 0xFFCA6C48, 0xFF8FB8A9, 0xFF5C3326, 0xFFE0B286, 0xFF994D2B),
            M_BATTERY | M_TEMP | M_DAYPROG | M_MOON | M_YEARPROG,
            s(0.265f, 0.73f, 0.33f, 0.078f, STYLE_BADGE_LUX, ALIGN_CENTER, 1, true),
            s(0.735f, 0.73f, 0.33f, 0.078f, STYLE_BADGE_LUX, ALIGN_CENTER, 1, false)
        );
    }

    static void drawForFace(ClockCanvasView v, Canvas c, int w, int h, int faceId,
                            int accent, float nb, SharedPreferences prefs) {
        if (faceId < 0 || faceId >= FACES.length) return;
        FaceConfig cfg = FACES[faceId];
        if (cfg == null || cfg.s1 == null) return;

        v.refreshWeatherCache(prefs);

        long skipMask = cfg.nativeMask;
        if (nb < 0.2f && !v.sleepTarget) {
            skipMask |= M_NIGHT;
        }
        FacePalette pal = cfg.pal;
        int bgCol = v.bCol(pal.bgDay, pal.bgNight, nb);
        int bdCol = v.bCol(pal.borderDay, pal.borderNight, nb);
        int txCol = v.bCol(pal.textDay, pal.textNight, nb);
        int muCol = v.bCol(pal.mutedDay, pal.mutedNight, nb);
        int acCol = pal.useDynamicAccent ? accent : v.bCol(pal.accDay, pal.accNight, nb);
        float y1Override = (faceId == 1 && v.face1FullHero) ? 0.76f : -1f;

        if (cfg.s1.allowMask == M_ALL && (cfg.s2 == null || cfg.s2.allowMask == M_ALL)) {
            int total = collectEnabled(v, prefs, skipMask, M_ALL);
            if (total == 0) return; // Clean empty space — NO placeholders or stubs!
            int n1 = Math.min(total, cfg.s1.maxItems);
            if (n1 > 0) {
                drawSlot(v, c, w, h, cfg.s1, y1Override, 0, n1, bgCol, bdCol, txCol, muCol, acCol, nb);
            }
            if (cfg.s2 != null && total > n1) {
                int n2 = Math.min(total - n1, cfg.s2.maxItems);
                if (n2 > 0) {
                    drawSlot(v, c, w, h, cfg.s2, -1f, n1, n2, bgCol, bdCol, txCol, muCol, acCol, nb);
                }
            }
        } else {
            // Per-slot allowMask path with deduplication so s2 never repeats an s1 widget
            int n1 = Math.min(collectEnabled(v, prefs, skipMask, cfg.s1.allowMask), cfg.s1.maxItems);
            long usedMask = 0L;
            for (int i = 0; i < n1; i++) usedMask |= P_DEF[i].mask;
            if (n1 > 0) {
                drawSlot(v, c, w, h, cfg.s1, y1Override, 0, n1, bgCol, bdCol, txCol, muCol, acCol, nb);
            }
            if (cfg.s2 != null) {
                int n2 = Math.min(collectEnabled(v, prefs, skipMask | usedMask, cfg.s2.allowMask), cfg.s2.maxItems);
                if (n2 > 0) {
                    drawSlot(v, c, w, h, cfg.s2, -1f, 0, n2, bgCol, bdCol, txCol, muCol, acCol, nb);
                }
            }
        }
    }

    private static int collectEnabled(ClockCanvasView v, SharedPreferences prefs, long skipMask, long allowMask) {
        int n = 0;
        for (int i = 0; i < DEFS.length && n < MAX_POOL; i++) {
            WidgetDef d = DEFS[i];
            if ((d.mask & skipMask) != 0L) continue;
            if ((d.mask & allowMask) == 0L) continue;
            if (!prefs.getBoolean(d.prefKey, d.defEnabled)) continue;
            P_DEF[n] = d;
            P_TXT[n] = resolveValue(v, prefs, d.id, false, false);
            P_ACTIVE[n] = resolveActive(v, prefs, d.id);
            if (P_TXT[n] != null && P_TXT[n].length() > 0) {
                n++;
            }
        }
        return n;
    }

    static String resolveValue(ClockCanvasView v, SharedPreferences prefs, int id, boolean full, boolean isThumb) {
        switch (id) {
            case 0: // WEATHER
                return full ? (isThumb ? v.wxThumbText : v.wxFullText) : v.wxCompactText;
            case 1: { // ALARM (cached)
                boolean on = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
                int ah = prefs.getInt(Prefs.KEY_ALARM_HOUR, 7);
                int am = prefs.getInt(Prefs.KEY_ALARM_MIN, 30);
                if (on != cAlOn || ah != cAlH || am != cAlM) {
                    cAlOn = on; cAlH = ah; cAlM = am;
                    cAlStr = on ? (v.two2(ah) + ":" + v.two2(am)) : "Выкл";
                }
                return cAlStr;
            }
            case 2: { // BATTERY (cached)
                int br = Math.round(v.smoothBat);
                if (br != cBatRound) { cBatRound = br; cBatStr = br + "%"; }
                return cBatStr;
            }
            case 3: // WIFI
                return v.wifiLabel;
            case 4: // MOON
                return v.moonPhaseShort();
            case 5: { // RAM MB (cached)
                if (v.ramFreeMb != cRamMb) { cRamMb = v.ramFreeMb; cRamStr = "ОЗУ " + cRamMb + " МБ"; }
                return cRamStr;
            }
            case 6: // TEMP
                return v.tempText();
            case 7: // CPU
                return v.cpuText();
            case 8: // RAM PCT
                return v.ramPctText();
            case 9: // SIGNAL DBM
                return v.signalDbmText();
            case 10: // STORAGE
                return v.storageText();
            case 11: // LIGHT
                return v.luxText();
            case 12: { // DAYPROG (cached compact)
                if (full) return v.dayProgressText();
                int dp = Math.round(dayPct(v));
                if (dp != cDayPct) { cDayPct = dp; cDayStr = "ДЕНЬ " + dp + "%"; }
                return cDayStr;
            }
            case 13: // YEARPROG
                return v.yearProgressText();
            case 14: // UPTIME
                return v.uptimeShortText();
            case 15: // NIGHT
                return v.nightChipText(v.effectiveNightTarget ? 1f : 0f);
            case 16: // OTA
                return v.otaBadge;
            default:
                return "";
        }
    }

    private static float dayPct(ClockCanvasView v) {
        int mins = v.cal.get(Calendar.HOUR_OF_DAY) * 60 + v.cal.get(Calendar.MINUTE);
        return Math.max(0f, Math.min(100f, (mins / 1440f) * 100f));
    }

    private static boolean resolveActive(ClockCanvasView v, SharedPreferences prefs, int id) {
        if (id == 1) return prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
        if (id == 0) return prefs.getBoolean(Prefs.KEY_WEATHER_HAS, false);
        if (id == 3) return v.wifiConnected;
        return true;
    }

    private static void drawSlot(ClockCanvasView v, Canvas c, int w, int h, SlotSpec sp, float ayOverride,
                                 int start, int count, int bgCol, int bdCol, int txCol, int muCol, int acCol, float nb) {
        if (count <= 0) return;

        if (sp.style == STYLE_STACK) {
            drawStackSlot(v, c, w, h, sp, ayOverride, start, count, txCol, muCol, acCol, nb);
            return;
        }

        SharedPreferences prefs = Prefs.get(v.getContext());
        if (sp.fullText && count <= 2) {
            for (int i = 0; i < count; i++) {
                P_TXT[start + i] = resolveValue(v, prefs, P_DEF[start + i].id, true, v.isStoreThumb);
            }
        }

        float minPh = v.isStoreThumb ? 7f : 18f;
        float minBaseTs = v.isStoreThumb ? 4.2f : 9.5f;
        float minTs = v.isStoreThumb ? 3.5f : 8.5f;
        float ph = Math.max(minPh, h * sp.boxH);
        float maxSlotW = w * sp.maxW;
        float iconS = ph * 0.56f;
        float sepGap = (sp.style == STYLE_INLINE) ? ph * 0.55f : ph * 0.30f;
        float padX = (sp.style == STYLE_INLINE) ? 0f : ph * 0.42f;
        boolean mono = (sp.style == STYLE_MONO_HUD);
        Paint tp = mono ? v.pMono : ((sp.style == STYLE_BADGE_LUX) ? v.pSerif : v.pTextBold);
        float baseTs = ph * (mono ? 0.44f : (sp.style == STYLE_INLINE ? 0.52f : 0.46f));
        if (baseTs < minBaseTs) baseTs = minBaseTs;

        float ts = baseTs;
        float totalW = 0f;
        for (int attempt = 0; attempt < 3; attempt++) {
            tp.setTextSize(ts);
            totalW = padX * 2f;
            float curIcon = iconS * (ts / baseTs);
            for (int i = 0; i < count; i++) {
                WidgetDef d = P_DEF[start + i];
                String txt = P_TXT[start + i];
                float iw = (d.icon != ICON_NONE) ? (curIcon + ph * 0.20f) : 0f;
                float tw = tp.measureText(txt);
                ITEM_W[i] = iw + tw;
                totalW += ITEM_W[i];
                if (i < count - 1) totalW += sepGap;
            }
            if (totalW <= maxSlotW || ts <= minTs) break;
            float scale = Math.max(0.55f, (maxSlotW - padX * 2f) / Math.max(1f, totalW - padX * 2f));
            ts = Math.max(minTs, ts * scale);
        }

        while (count > 1 && totalW > maxSlotW) {
            totalW -= (ITEM_W[count - 1] + sepGap);
            count--;
        }

        float drawW = Math.min(totalW, maxSlotW);
        float anchorX = w * sp.ax;
        float cy = h * (ayOverride >= 0f ? ayOverride : sp.ay);
        float left;
        if (sp.align == ALIGN_LEFT) left = anchorX;
        else if (sp.align == ALIGN_RIGHT) left = anchorX - drawW;
        else left = anchorX - drawW * 0.5f;

        if (left < 4f) left = 4f;
        if (left + drawW > w - 4f) left = w - 4f - drawW;
        float top = cy - ph * 0.5f;

        if (sp.showBox) {
            float rad;
            if (sp.style == STYLE_PILL) rad = ph * 0.5f;
            else if (sp.style == STYLE_CARD) rad = ph * 0.26f;
            else if (sp.style == STYLE_BADGE_LUX) rad = ph * 0.22f;
            else if (sp.style == STYLE_RETRO) rad = ph * 0.16f;
            else rad = ph * 0.10f;

            v.rf.set(left, top, left + drawW, top + ph);
            v.pFill.setColor(bgCol);
            c.drawRoundRect(v.rf, rad, rad, v.pFill);

            if (sp.style == STYLE_MONO_HUD) {
                float k = Math.min(ph * 0.28f, 9f);
                v.pStroke.setStrokeWidth(Math.max(1.2f, ph * 0.04f));
                v.pStroke.setColor(bdCol);
                c.drawLine(left, top + k, left, top, v.pStroke);
                c.drawLine(left, top, left + k, top, v.pStroke);
                c.drawLine(left + drawW - k, top, left + drawW, top, v.pStroke);
                c.drawLine(left + drawW, top, left + drawW, top + k, v.pStroke);
                c.drawLine(left, top + ph - k, left, top + ph, v.pStroke);
                c.drawLine(left, top + ph, left + k, top + ph, v.pStroke);
                c.drawLine(left + drawW - k, top + ph, left + drawW, top + ph, v.pStroke);
                c.drawLine(left + drawW, top + ph - k, left + drawW, top + ph, v.pStroke);
            } else {
                v.pStroke.setStrokeWidth(Math.max(1f, ph * (sp.style == STYLE_BADGE_LUX ? 0.038f : 0.032f)));
                v.pStroke.setColor(bdCol);
                c.drawRoundRect(v.rf, rad, rad, v.pStroke);
            }
        }

        float curIcon = iconS * (ts / baseTs);
        float x = left + padX;
        tp.setTextAlign(Paint.Align.LEFT);
        tp.setTextSize(ts);

        for (int i = 0; i < count; i++) {
            WidgetDef d = P_DEF[start + i];
            String txt = P_TXT[start + i];
            boolean act = P_ACTIVE[start + i];
            int itemTx = act ? txCol : muCol;

            if (d.icon != ICON_NONE) {
                float icx = x + curIcon * 0.5f;
                drawMiniIcon(v, c, d.icon, icx, cy, curIcon * 0.48f, acCol, itemTx, muCol, nb, prefs);
                x += curIcon + ph * 0.20f;
            }

            float rem = (left + drawW - padX) - x;
            float drawTs = ts;
            float drawMinTs = v.isStoreThumb ? 3.2f : 8f;
            if (rem > 6f && tp.measureText(txt) > rem + 1f) {
                drawTs = Math.max(drawMinTs, ts * (rem / tp.measureText(txt)));
                tp.setTextSize(drawTs);
            }
            tp.setColor(itemTx);
            c.drawText(txt, x, cy + drawTs * 0.35f, tp);
            x += tp.measureText(txt);
            tp.setTextSize(ts);

            if (i < count - 1) {
                v.pFill.setColor(v.aCol(muCol, 145));
                c.drawCircle(x + sepGap * 0.5f, cy, Math.max(1.4f, ph * 0.055f), v.pFill);
                x += sepGap;
            }
        }
    }

    private static void drawStackSlot(ClockCanvasView v, Canvas c, int w, int h, SlotSpec sp, float ayOverride,
                                      int start, int count, int txCol, int muCol, int acCol, float nb) {
        SharedPreferences prefs = Prefs.get(v.getContext());
        float maxW = w * sp.maxW;
        float totalH = h * sp.boxH;
        float rowH = Math.min(h * 0.068f, totalH / Math.max(1, count));
        float usedH = rowH * count;
        float topY = h * (ayOverride >= 0f ? ayOverride : sp.ay) - usedH * 0.5f;
        float anchorX = w * sp.ax;
        float minTs = v.isStoreThumb ? 4.0f : 10f;
        float fitMinTs = v.isStoreThumb ? 3.2f : 8.5f;
        float iconGap = Math.max(2f, rowH * 0.16f);
        float ts = Math.max(minTs, rowH * 0.44f);
        float iconS = rowH * 0.46f;

        Paint tp = v.pTextBold;
        for (int i = 0; i < count; i++) {
            WidgetDef d = P_DEF[start + i];
            String txt = P_TXT[start + i];
            boolean act = P_ACTIVE[start + i];
            int col = act ? txCol : muCol;
            float cy = topY + i * rowH + rowH * 0.5f;

            float hasIcon = (d.icon != ICON_NONE) ? (iconS + iconGap) : 0f;
            float fitTs = v.fitTextSize(tp, txt, ts, Math.max(12f, maxW - hasIcon), fitMinTs);
            tp.setTextSize(fitTs);
            tp.setColor(col);
            float tw = tp.measureText(txt);
            float base = cy + fitTs * 0.35f;

            if (sp.align == ALIGN_RIGHT) {
                tp.setTextAlign(Paint.Align.RIGHT);
                c.drawText(txt, anchorX, base, tp);
                if (d.icon != ICON_NONE) {
                    drawMiniIcon(v, c, d.icon, anchorX - tw - iconGap - iconS * 0.5f, cy, iconS * 0.46f, acCol, col, muCol, nb, prefs);
                }
            } else if (sp.align == ALIGN_LEFT) {
                float tx = anchorX;
                if (d.icon != ICON_NONE) {
                    drawMiniIcon(v, c, d.icon, anchorX + iconS * 0.5f, cy, iconS * 0.46f, acCol, col, muCol, nb, prefs);
                    tx += iconS + iconGap;
                }
                tp.setTextAlign(Paint.Align.LEFT);
                c.drawText(txt, tx, base, tp);
            } else {
                float blockW = hasIcon + tw;
                float bx = anchorX - blockW * 0.5f;
                if (d.icon != ICON_NONE) {
                    drawMiniIcon(v, c, d.icon, bx + iconS * 0.5f, cy, iconS * 0.46f, acCol, col, muCol, nb, prefs);
                    bx += iconS + iconGap;
                }
                tp.setTextAlign(Paint.Align.LEFT);
                c.drawText(txt, bx, base, tp);
            }
        }
    }

    static void drawMiniIcon(ClockCanvasView v, Canvas c, int icon, float cx, float cy, float r,
                             int acCol, int txCol, int muCol, float nb, SharedPreferences prefs) {
        switch (icon) {
            case ICON_WEATHER: {
                boolean has = prefs.getBoolean(Prefs.KEY_WEATHER_HAS, false);
                int code = prefs.getInt(Prefs.KEY_WEATHER_CODE, 0);
                int sunCol = v.bCol(0xFFFDE68A, acCol, nb);
                int cloudCol = v.bCol(txCol, muCol, nb * 0.5f);
                v.drawWeatherIcon(c, cx, cy, r, code, has, sunCol, cloudCol);
                break;
            }
            case ICON_ALARM: {
                v.pStroke.setColor(acCol);
                v.pStroke.setStrokeWidth(Math.max(1.2f, r * 0.22f));
                float rr = r * 0.72f;
                c.drawCircle(cx, cy + r * 0.08f, rr, v.pStroke);
                c.drawLine(cx, cy + r * 0.08f, cx, cy - rr * 0.45f, v.pStroke);
                c.drawLine(cx, cy + r * 0.08f, cx + rr * 0.48f, cy + rr * 0.26f, v.pStroke);
                c.drawLine(cx - r * 0.72f, cy - r * 0.48f, cx - r * 0.36f, cy - r * 0.80f, v.pStroke);
                c.drawLine(cx + r * 0.72f, cy - r * 0.48f, cx + r * 0.36f, cy - r * 0.80f, v.pStroke);
                break;
            }
            case ICON_BATTERY: {
                float bw = r * 1.65f, bh = r * 1.0f;
                v.rf.set(cx - bw * 0.5f, cy - bh * 0.5f, cx + bw * 0.5f - r * 0.16f, cy + bh * 0.5f);
                v.pStroke.setColor(txCol);
                v.pStroke.setStrokeWidth(Math.max(1f, r * 0.18f));
                c.drawRoundRect(v.rf, r * 0.2f, r * 0.2f, v.pStroke);
                float frac = Math.max(0.08f, Math.min(1f, v.smoothBat / 100f));
                float innerW = (v.rf.width() - r * 0.34f) * frac;
                v.pFill.setColor(v.batteryCharging ? acCol : (v.smoothBat <= 20f ? 0xFFEF4444 : txCol));
                c.drawRect(v.rf.left + r * 0.17f, v.rf.top + r * 0.17f,
                        v.rf.left + r * 0.17f + innerW, v.rf.bottom - r * 0.17f, v.pFill);
                v.pFill.setColor(txCol);
                c.drawRect(v.rf.right, cy - bh * 0.22f, v.rf.right + r * 0.22f, cy + bh * 0.22f, v.pFill);
                break;
            }
            case ICON_WIFI: {
                v.pStroke.setColor(v.wifiConnected ? acCol : muCol);
                v.pStroke.setStrokeWidth(Math.max(1.2f, r * 0.20f));
                v.rf.set(cx - r * 0.95f, cy - r * 0.45f, cx + r * 0.95f, cy + r * 1.45f);
                c.drawArc(v.rf, -135f, 90f, false, v.pStroke);
                v.rf.set(cx - r * 0.55f, cy - r * 0.02f, cx + r * 0.55f, cy + r * 1.08f);
                c.drawArc(v.rf, -135f, 90f, false, v.pStroke);
                v.pFill.setColor(v.wifiConnected ? acCol : muCol);
                c.drawCircle(cx, cy + r * 0.55f, Math.max(1.4f, r * 0.18f), v.pFill);
                break;
            }
            case ICON_MOON: {
                v.drawMoonIcon(c, cx, cy, r * 0.85f, acCol, v.aCol(muCol, 90));
                break;
            }
            case ICON_SIGNAL: {
                v.pFill.setColor(acCol);
                float bw = Math.max(1.5f, r * 0.28f);
                float gap = bw * 0.7f;
                float x0 = cx - (bw * 3f + gap * 2f) * 0.5f;
                for (int b = 0; b < 3; b++) {
                    float bh = r * (0.55f + b * 0.42f);
                    c.drawRect(x0 + b * (bw + gap), cy + r * 0.7f - bh, x0 + b * (bw + gap) + bw, cy + r * 0.7f, v.pFill);
                }
                break;
            }
            default:
                break;
        }
    }
}
