package ru.afteryester.s660alarm;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/**
 * 60 FPS Watchface Engine v1.3.0 for Lenovo S660 (960x540, API 19, Mali-400 MP2).
 * - True night variant palette for ALL 12 watch faces (smooth animated day <-> night blend)
 * - Smooth crossfade on watch face switches (no abrupt snaps)
 * - Smooth minute transitions & eased second-bar/ring rewind (59 -> 0)
 * - 10 integrated widgets (battery, ram, wifi, alarm, light, ota, temp, dayprog, uptime, night)
 * - Crisp vector connection status overlay (crossed Wi-Fi / offline phone dot)
 * - Smooth fade-to-black sleep curtain & wake ripple effect
 * - Zero per-frame allocations inside onDraw()
 */
public class ClockCanvasView extends View {
    // Live telemetry pushed from MainActivity
    public int batteryPct = 82;
    public boolean batteryCharging = false;
    public float batteryTempC = 27f;
    public int ramFreeMb = 520;
    public int ramTotalMb = 964;
    public int cpuPct = 0;
    public float storageFreeGb = 0f;
    public String wifiLabel = "Выкл";
    public int wifiPct = 0;
    public float lightLux = -1f;
    public String otaBadge = "v1.4.2";

    // Connection & mode state pushed from MainActivity
    public boolean effectiveNightTarget = false;
    public String nightReason = ""; // "" | "РУЧН." | "ДАТЧИК" | "РАСП."
    public boolean sleepTarget = false;
    public boolean wifiConnected = true;
    public boolean sitePaired = false;
    public boolean siteOnline = true;
    public boolean siteHealing = false;

    // Overlays
    public String toastBanner = null;
    public long toastUntilMs = 0L;
    public float brightnessHudAlpha = 0f;
    public int brightnessHudPct = 70;
    public float menuHintAlpha = 1f;
    public float menuPullOffsetY = 0f;

    // Smooth swipe / carousel state (driven by MainActivity)
    public float swipeOffsetX = 0f;
    public int previewAdjacentFace = -1;
    public boolean isStoreThumb = false;
    public int forcedFaceId = -1;
    public boolean forcedNightPreview = false;

    // Smoothed telemetry & visual transition state (frame-rate independent)
    float smoothBat = 82f;
    float smoothRamPct = 45f;
    float smoothWifiPct = 0f;
    private float nightBlend = 0f;
    private float sleepBlend = 0f;
    private float wakeRippleT = 1f;
    private long lastFrameUptime = 0L;
    private long startUptime = SystemClock.uptimeMillis();

    // Smooth watchface crossfade transition state
    private int currentFaceShown = -1;
    private int transitionFromFace = -1;
    private long transitionStartUp = 0L;
    private static final float FACE_FADE_MS = 420f;

    // Smooth minute/hour change transition state
    private int lastFlipMin = -1;
    private int prevFlipMin = 0;
    String prevHStr = "00", prevMStr = "00";
    long minChangeUp = 0L;
    long hrChangeUp = 0L;
    private static final float DIGIT_ANIM_MS = 380f;

    // Cached time strings (rebuilt only when second/minute changes)
    private int cachedSec = -1;
    private int cachedDay = -1;
    String hStr = "00", mStr = "00", sStr = "00", dateUpper = "", dateShort = "";
    String weekBadge = "Н01";
    private final SimpleDateFormat fmtDate = new SimpleDateFormat("EEE, d MMMM", new Locale("ru"));
    private final SimpleDateFormat fmtShort = new SimpleDateFormat("EEE d", new Locale("ru"));
    final Calendar cal = Calendar.getInstance();

    // Pre-allocated paints & geometry (ZERO alloc in onDraw)
    final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint pTextThin = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint pTextBold = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint pMono = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint pSerif = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint pBitmap = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint pLayer = new Paint(Paint.FILTER_BITMAP_FLAG);
    final RectF rf = new RectF();
    final Rect srcR = new Rect();
    final Rect dstR = new Rect();
    final Path tmpPath = new Path();
    final String[] tmpLbls = new String[8];
    final String[] tmpVals = new String[8];
    final int[] tmpCols = new int[8];
    final int[] tmpBgs = new int[8];
    final int[] tmpFgs = new int[8];
    final float[] tmpFracs = new float[8];

    // Pre-baked tiny sprites (128x72) SHARED statically across all instances (saves ~11 MB RAM on S660!)
    static Bitmap aurora1, aurora2, auroraNight, orbWarm, orbCool;
    private static int spritesBaked = 0;
    private int lastW = 0, lastH = 0;

    // Pre-allocated starfield for face 15 (Лунная Полночь) — ZERO onDraw() alloc
    private static final float[] STAR_X = {0.07f,0.13f,0.19f,0.24f,0.31f,0.38f,0.44f,0.52f,0.59f,0.66f,0.74f,0.81f,0.88f,0.93f,0.09f,0.16f,0.28f,0.35f,0.48f,0.62f,0.71f,0.84f,0.91f,0.12f,0.22f,0.56f,0.77f,0.86f};
    private static final float[] STAR_Y = {0.11f,0.28f,0.08f,0.42f,0.16f,0.09f,0.22f,0.12f,0.31f,0.14f,0.26f,0.09f,0.19f,0.35f,0.64f,0.78f,0.71f,0.84f,0.77f,0.82f,0.68f,0.74f,0.62f,0.48f,0.56f,0.88f,0.46f,0.53f};
    private static final float[] STAR_R = {1.4f,1.9f,1.2f,1.6f,2.1f,1.3f,1.5f,2.0f,1.2f,1.7f,1.4f,1.8f,1.3f,1.5f,1.2f,1.6f,1.4f,1.1f,1.8f,1.3f,1.5f,1.9f,1.2f,1.4f,1.1f,1.6f,1.3f,1.5f};
    private static final float[] STAR_P = {0.2f,1.1f,2.3f,0.7f,1.9f,3.1f,0.4f,2.7f,1.5f,0.9f,2.1f,3.5f,0.6f,1.8f,2.9f,0.3f,1.4f,2.6f,0.8f,2.2f,3.3f,0.5f,1.7f,2.8f,1.2f,2.4f,0.1f,3.0f};

    // 5x7 dot-matrix font bitmasks for digits 0..9 and ':'
    private static final int[][] DOT_FONT = new int[][] {
            {0x0E,0x11,0x13,0x15,0x19,0x11,0x0E}, // 0
            {0x04,0x0C,0x04,0x04,0x04,0x04,0x0E}, // 1
            {0x0E,0x11,0x01,0x02,0x04,0x08,0x1F}, // 2
            {0x1F,0x02,0x04,0x02,0x01,0x11,0x0E}, // 3
            {0x02,0x06,0x0A,0x12,0x1F,0x02,0x02}, // 4
            {0x1F,0x10,0x1E,0x01,0x01,0x11,0x0E}, // 5
            {0x06,0x08,0x10,0x1E,0x11,0x11,0x0E}, // 6
            {0x1F,0x01,0x02,0x04,0x08,0x08,0x08}, // 7
            {0x0E,0x11,0x11,0x0E,0x11,0x11,0x0E}, // 8
            {0x0E,0x11,0x11,0x0F,0x01,0x02,0x0C}, // 9
            {0x00,0x04,0x04,0x00,0x04,0x04,0x00}  // :
    };

    public ClockCanvasView(Context context) {
        super(context);
        pFill.setStyle(Paint.Style.FILL);
        pStroke.setStyle(Paint.Style.STROKE);
        pStroke.setStrokeCap(Paint.Cap.ROUND);

        pText.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        pTextThin.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        pTextBold.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        pMono.setTypeface(Typeface.MONOSPACE);
        pSerif.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
    }

    public void triggerWakeRipple() {
        wakeRippleT = 0f;
    }

    public void snapNightImmediate(boolean night) {
        nightBlend = night ? 1f : 0f;
    }

    public boolean isFullyAsleep() {
        return sleepBlend > 0.995f && sleepTarget;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w != lastW || h != lastH) {
            lastW = w;
            lastH = h;
            bakeAuroraSprites();
        }
    }

    private void bakeAuroraSprites() {
        if (spritesBaked == 1 && aurora1 != null) return;
        spritesBaked = 1;
        try {
            int sw = 128, sh = 72;
            aurora1 = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            Canvas c1 = new Canvas(aurora1);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new RadialGradient(sw * 0.5f, sh * 0.5f, sw * 0.45f,
                    new int[]{0xBB0D9488, 0x661B5E99, 0x00060A18}, null, Shader.TileMode.CLAMP));
            c1.drawRect(0, 0, sw, sh, p);

            aurora2 = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            Canvas c2 = new Canvas(aurora2);
            p.setShader(new RadialGradient(sw * 0.5f, sh * 0.5f, sw * 0.48f,
                    new int[]{0x996D28D9, 0x44DB2777, 0x00060A18}, null, Shader.TileMode.CLAMP));
            c2.drawRect(0, 0, sw, sh, p);

            auroraNight = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            Canvas c3 = new Canvas(auroraNight);
            p.setShader(new RadialGradient(sw * 0.5f, sh * 0.5f, sw * 0.48f,
                    new int[]{0x667F1D1D, 0x33450A0A, 0x00030000}, null, Shader.TileMode.CLAMP));
            c3.drawRect(0, 0, sw, sh, p);

            orbWarm = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            Canvas c4 = new Canvas(orbWarm);
            p.setShader(new RadialGradient(sw * 0.5f, sh * 0.5f, sw * 0.46f,
                    new int[]{0xCCFB923C, 0x77DB2777, 0x000A0C16}, null, Shader.TileMode.CLAMP));
            c4.drawRect(0, 0, sw, sh, p);

            orbCool = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            Canvas c5 = new Canvas(orbCool);
            p.setShader(new RadialGradient(sw * 0.5f, sh * 0.5f, sw * 0.46f,
                    new int[]{0xCC38BDF8, 0x666366F1, 0x000A0C16}, null, Shader.TileMode.CLAMP));
            c5.drawRect(0, 0, sw, sh, p);
        } catch (Throwable ignored) {}
    }

    int aCol(int col, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)), Color.red(col), Color.green(col), Color.blue(col));
    }

    /** Smooth color interpolation between day color and authentic night-mode crimson/ember variant. */
    int bCol(int dayCol, int nightCol, float nb) {
        if (nb <= 0.002f) return dayCol;
        if (nb >= 0.998f) return nightCol;
        int a = Math.round(Color.alpha(dayCol) + (Color.alpha(nightCol) - Color.alpha(dayCol)) * nb);
        int r = Math.round(Color.red(dayCol) + (Color.red(nightCol) - Color.red(dayCol)) * nb);
        int g = Math.round(Color.green(dayCol) + (Color.green(nightCol) - Color.green(dayCol)) * nb);
        int b = Math.round(Color.blue(dayCol) + (Color.blue(nightCol) - Color.blue(dayCol)) * nb);
        return Color.argb(a, r, g, b);
    }

    float easeOutCubic(float t) {
        float inv = 1f - Math.max(0f, Math.min(1f, t));
        return 1f - inv * inv * inv;
    }

    float easeInOutCubic(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }

    /**
     * Smooth second progress (0..1) with an eased 0.8s rewind from 1 -> 0 at minute wrap
     * instead of harsh teleporting from 59.99s -> 0.00s.
     */
    float smoothSecondProgress(int sc, int ms) {
        float s = sc + ms / 1000f;
        if (s < 59.2f) {
            return s / 59.2f;
        }
        float rt = (s - 59.2f) / 0.8f; // 0..1
        return 1f - easeInOutCubic(rt);
    }

    float computeColonAlpha(SharedPreferences prefs) {
        String mode = prefs.getString(Prefs.KEY_COLON_MODE, "gentle");
        if ("solid".equals(mode)) return 1.0f;
        long nowMs = System.currentTimeMillis();
        if ("classic".equals(mode)) {
            return ((nowMs / 1000L) % 2L == 0L) ? 1.0f : 0.08f;
        }
        double phase = (nowMs % 2400L) / 2400.0;
        return 0.28f + 0.72f * (float) (0.5 + 0.5 * Math.cos(phase * Math.PI * 2.0));
    }

    private void updateClockStrings(long nowUp) {
        cal.setTimeInMillis(System.currentTimeMillis());
        int sc = cal.get(Calendar.SECOND);
        int dy = cal.get(Calendar.DAY_OF_YEAR);
        if (sc != cachedSec) {
            cachedSec = sc;
            int hr = cal.get(Calendar.HOUR_OF_DAY);
            int mn = cal.get(Calendar.MINUTE);
            String newH = two(hr);
            String newM = two(mn);
            if (lastFlipMin != -1 && !newH.equals(hStr)) {
                prevHStr = hStr;
                hrChangeUp = nowUp;
            }
            if (lastFlipMin != -1 && !newM.equals(mStr)) {
                prevMStr = mStr;
                minChangeUp = nowUp;
            }
            hStr = newH;
            mStr = newM;
            sStr = two(sc);
            if (lastFlipMin == -1) {
                lastFlipMin = mn;
                prevFlipMin = mn;
                prevHStr = hStr;
                prevMStr = mStr;
            } else if (mn != lastFlipMin) {
                prevFlipMin = lastFlipMin;
                lastFlipMin = mn;
                minChangeUp = nowUp;
            }
        }
        if (dy != cachedDay) {
            cachedDay = dy;
            dateUpper = fmtDate.format(cal.getTime()).toUpperCase(new Locale("ru"));
            dateShort = fmtShort.format(cal.getTime()).toUpperCase(new Locale("ru"));
            int wk = cal.get(Calendar.WEEK_OF_YEAR);
            weekBadge = "Н" + two(wk);
        }
    }

    private String two(int v) {
        return v < 10 ? "0" + v : Integer.toString(v);
    }

    String dayProgressText() {
        int mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        int pct = Math.max(0, Math.min(100, Math.round((mins / 1440f) * 100f)));
        return "ДЕНЬ " + pct + "% · " + weekBadge;
    }

    String uptimeShortText() {
        long sec = SystemClock.elapsedRealtime() / 1000L;
        long d = sec / 86400L;
        long h = (sec % 86400L) / 3600L;
        long m = (sec % 3600L) / 60L;
        if (d > 0) return d + "д " + h + "ч";
        if (h > 0) return h + "ч " + m + "м";
        return m + " мин";
    }

    String tempText() {
        return Math.round(batteryTempC) + "°C";
    }

    String ramPctText() {
        return "ОЗУ " + Math.round(smoothRamPct) + "%";
    }

    String signalDbmText() {
        return SiteSync.lastWifiRssi > -100 && SiteSync.lastWifiRssi < 0
                ? (SiteSync.lastWifiRssi + " дБм") : "— дБм";
    }

    String cpuText() {
        return "ЦП " + cpuPct + "%";
    }

    String storageText() {
        return storageFreeGb > 0f ? String.format(Locale.US, "ПЗУ %.1f ГБ", storageFreeGb) : "ПЗУ —";
    }

    float yearProgressFrac() {
        int doy = cal.get(Calendar.DAY_OF_YEAR);
        int maxD = cal.getActualMaximum(Calendar.DAY_OF_YEAR);
        return maxD > 0 ? Math.max(0f, Math.min(1f, (float) doy / maxD)) : 0f;
    }

    String yearProgressText() {
        int doy = cal.get(Calendar.DAY_OF_YEAR);
        int pct = Math.round(yearProgressFrac() * 100f);
        return "Д" + doy + " · " + pct + "%";
    }

    /** Synodic lunar phase 0..1 (0 = new moon, 0.5 = full moon). Reference: 2000-01-06 18:14 UTC. */
    float moonPhaseFrac() {
        double days = (System.currentTimeMillis() - 947182440000.0) / 86400000.0;
        double phase = (days / 29.53058867) % 1.0;
        if (phase < 0.0) phase += 1.0;
        return (float) phase;
    }

    String moonPhaseShort() {
        float p = moonPhaseFrac();
        if (p < 0.06f || p > 0.94f) return "Новолун.";
        if (p < 0.22f) return "Раст. серп";
        if (p < 0.30f) return "1-я четв.";
        if (p < 0.44f) return "Раст. луна";
        if (p < 0.56f) return "Полнолун.";
        if (p < 0.72f) return "Убыв. луна";
        if (p < 0.80f) return "Посл. четв.";
        return "Убыв. серп";
    }

    void drawMoonIcon(Canvas c, float cx, float cy, float r, int litCol, int shadowCol) {
        float p = moonPhaseFrac();
        pFill.setColor(shadowCol);
        c.drawCircle(cx, cy, r, pFill);
        pFill.setColor(litCol);
        float illum = (float) (0.5 - 0.5 * Math.cos(p * Math.PI * 2.0));
        if (illum <= 0.04f) {
            pStroke.setColor(aCol(litCol, 90));
            pStroke.setStrokeWidth(Math.max(1f, r * 0.1f));
            c.drawCircle(cx, cy, r, pStroke);
            return;
        }
        if (illum >= 0.96f) {
            c.drawCircle(cx, cy, r, pFill);
            return;
        }
        boolean waxing = p < 0.5f;
        rf.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(rf, waxing ? -90f : 90f, 180f, true, pFill);
        float termW = r * Math.abs(1f - 2f * illum);
        rf.set(cx - termW, cy - r, cx + termW, cy + r);
        if (illum > 0.5f) {
            c.drawOval(rf, pFill);
        } else {
            pFill.setColor(shadowCol);
            c.drawOval(rf, pFill);
        }
    }

    String collectWidgetsLine(SharedPreferences prefs, boolean incBat, boolean incRam, boolean incWifi,
                              boolean incOta, boolean incTemp, boolean incDay, boolean incUp, boolean incLight,
                              boolean incRamPct, boolean incDbm, boolean incCpu, boolean incStorage,
                              boolean incYear, boolean incMoon) {
        String s = "";
        if (incBat && prefs.getBoolean(Prefs.KEY_W_BATTERY, true)) s = appendSep(s, "БАТ " + Math.round(smoothBat) + "%");
        if (incRam && prefs.getBoolean(Prefs.KEY_W_RAM, true)) s = appendSep(s, "ОЗУ " + ramFreeMb + " МБ");
        if (incRamPct && prefs.getBoolean(Prefs.KEY_W_RAM_PCT, false)) s = appendSep(s, ramPctText());
        if (incCpu && prefs.getBoolean(Prefs.KEY_W_CPU, false)) s = appendSep(s, cpuText());
        if (incStorage && prefs.getBoolean(Prefs.KEY_W_STORAGE, false)) s = appendSep(s, storageText());
        if (incTemp && prefs.getBoolean(Prefs.KEY_W_TEMP, false)) s = appendSep(s, tempText());
        if (incWifi && prefs.getBoolean(Prefs.KEY_W_WIFI, true)) s = appendSep(s, wifiLabel);
        if (incDbm && prefs.getBoolean(Prefs.KEY_W_SIGNAL_DBM, false)) s = appendSep(s, signalDbmText());
        if (incLight && prefs.getBoolean(Prefs.KEY_W_LIGHT, false)) s = appendSep(s, luxText());
        if (incDay && prefs.getBoolean(Prefs.KEY_W_DAYPROG, false)) s = appendSep(s, dayProgressText());
        if (incYear && prefs.getBoolean(Prefs.KEY_W_YEARPROG, false)) s = appendSep(s, yearProgressText());
        if (incMoon && prefs.getBoolean(Prefs.KEY_W_MOON, true)) s = appendSep(s, moonPhaseShort());
        if (incUp && prefs.getBoolean(Prefs.KEY_W_UPTIME, false)) s = appendSep(s, uptimeShortText());
        if (incOta && prefs.getBoolean(Prefs.KEY_W_OTA, true)) s = appendSep(s, otaBadge);
        return s;
    }

    String nightChipText(float nb) {
        if (sleepTarget) return "СОН";
        if (nb > 0.5f) {
            if (nightReason != null && nightReason.length() > 0) return "НОЧЬ · " + nightReason;
            return "НОЧЬ";
        }
        return "ДЕНЬ";
    }

    /** Smooth vertical roll + crossfade when a digit (hour/minute) updates. */
    void drawSmoothDigit(Canvas c, String cur, String prev, float x, float y, Paint p,
                                 long changeUp, long nowUp, float travelPx) {
        if (isStoreThumb || changeUp <= 0L || cur.equals(prev)) {
            c.drawText(cur, x, y, p);
            return;
        }
        float rawT = (nowUp - changeUp) / DIGIT_ANIM_MS;
        if (rawT >= 1f) {
            c.drawText(cur, x, y, p);
            return;
        }
        float t = easeOutCubic(rawT);
        int origAlpha = p.getAlpha();
        // Outgoing value lifts gently and fades
        p.setAlpha(Math.round(origAlpha * (1f - t)));
        c.drawText(prev, x, y - travelPx * t, p);
        // Incoming value glides in smoothly from below
        p.setAlpha(Math.round(origAlpha * t));
        c.drawText(cur, x, y + travelPx * (1f - t), p);
        p.setAlpha(origAlpha);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        long nowUp = SystemClock.uptimeMillis();
        float dt = (lastFrameUptime == 0L) ? 0.016f : Math.min(0.05f, (nowUp - lastFrameUptime) / 1000f);
        lastFrameUptime = nowUp;

        // Smooth frame-rate-independent interpolation
        float lerpK = 1f - (float) Math.exp(-5.0 * dt);
        float targetBat = batteryPct >= 0 ? batteryPct : 0f;
        float targetRam = ramTotalMb > 0 ? (1f - (float) ramFreeMb / ramTotalMb) * 100f : 0f;
        smoothBat += (targetBat - smoothBat) * lerpK;
        smoothRamPct += (targetRam - smoothRamPct) * lerpK;
        smoothWifiPct += (wifiPct - smoothWifiPct) * lerpK;

        SharedPreferences prefs = Prefs.get(getContext());
        int activeFace = (forcedFaceId >= 0) ? forcedFaceId : prefs.getInt(Prefs.KEY_FACE, 0);

        if (isStoreThumb) {
            nightBlend = forcedNightPreview ? 1f : 0f;
            sleepBlend = 0f;
            currentFaceShown = activeFace;
        } else {
            // Smooth day <-> night transition (~650ms perceptual settle)
            float targetNb = effectiveNightTarget ? 1f : 0f;
            float nLerp = 1f - (float) Math.exp(-4.6 * dt);
            nightBlend += (targetNb - nightBlend) * nLerp;
            if (Math.abs(targetNb - nightBlend) < 0.002f) nightBlend = targetNb;

            // Smooth sleep blackout curtain (~600ms)
            float targetSb = sleepTarget ? 1f : 0f;
            float sLerp = 1f - (float) Math.exp(-5.2 * dt);
            sleepBlend += (targetSb - sleepBlend) * sLerp;
            if (Math.abs(targetSb - sleepBlend) < 0.002f) sleepBlend = targetSb;

            // Wake ripple
            if (wakeRippleT < 1f) {
                wakeRippleT = Math.min(1f, wakeRippleT + dt * 1.4f);
            }

            // Detect non-swipe face change for smooth crossfade
            if (currentFaceShown == -1) {
                currentFaceShown = activeFace;
            } else if (activeFace != currentFaceShown) {
                if (Math.abs(swipeOffsetX) < 0.5f) {
                    transitionFromFace = currentFaceShown;
                    transitionStartUp = nowUp;
                }
                currentFaceShown = activeFace;
            }
        }

        // Ultra-low CPU draw when fully asleep
        if (!isStoreThumb && sleepTarget && sleepBlend > 0.99f && wakeRippleT >= 1f) {
            canvas.drawColor(0xFF000000);
            postInvalidateDelayed(250L);
            return;
        }

        updateClockStrings(nowUp);

        int rawAccentIdx = prefs.getInt(Prefs.KEY_ACCENT, 1);
        if (rawAccentIdx < 0 || rawAccentIdx >= Prefs.ACCENT_COLORS.length) rawAccentIdx = 1;
        int dayAccent = Prefs.ACCENT_COLORS[rawAccentIdx];
        int nightAccent = 0xFFDC2626;
        int accent = bCol(dayAccent, nightAccent, nightBlend);

        int hr = cal.get(Calendar.HOUR_OF_DAY);
        int mn = cal.get(Calendar.MINUTE);
        int sc = cal.get(Calendar.SECOND);
        int ms = cal.get(Calendar.MILLISECOND);
        float secSmooth = sc + ms / 1000f;
        float secProg = smoothSecondProgress(sc, ms);
        float minSmooth = mn + secSmooth / 60f;
        float hrSmooth = (hr % 12) + minSmooth / 60f;

        if (!isStoreThumb && Math.abs(swipeOffsetX) > 0.5f && previewAdjacentFace >= 0) {
            transitionFromFace = -1;
            canvas.save();
            canvas.translate(swipeOffsetX, 0f);
            renderFace(canvas, w, h, activeFace, hrSmooth, minSmooth, secSmooth, secProg, ms, accent, nightBlend, prefs, nowUp);
            canvas.restore();

            float adjX = swipeOffsetX > 0 ? swipeOffsetX - w : swipeOffsetX + w;
            canvas.save();
            canvas.translate(adjX, 0f);
            renderFace(canvas, w, h, previewAdjacentFace, hrSmooth, minSmooth, secSmooth, secProg, ms, accent, nightBlend, prefs, nowUp);
            canvas.restore();
        } else if (!isStoreThumb && transitionFromFace >= 0) {
            float rawT = (nowUp - transitionStartUp) / FACE_FADE_MS;
            if (rawT >= 1f) {
                transitionFromFace = -1;
                renderFace(canvas, w, h, activeFace, hrSmooth, minSmooth, secSmooth, secProg, ms, accent, nightBlend, prefs, nowUp);
            } else {
                float t = easeOutCubic(rawT);
                // Outgoing face settles slightly back
                float outScale = 1f - 0.03f * t;
                canvas.save();
                canvas.scale(outScale, outScale, w * 0.5f, h * 0.5f);
                renderFace(canvas, w, h, transitionFromFace, hrSmooth, minSmooth, secSmooth, secProg, ms, accent, nightBlend, prefs, nowUp);
                canvas.restore();

                // Incoming face fades & eases in smoothly
                int a = Math.round(t * 255f);
                pLayer.setAlpha(a);
                float inScale = 0.96f + 0.04f * t;
                int saveCount = canvas.saveLayer(0, 0, w, h, pLayer, Canvas.ALL_SAVE_FLAG);
                canvas.scale(inScale, inScale, w * 0.5f, h * 0.5f);
                renderFace(canvas, w, h, activeFace, hrSmooth, minSmooth, secSmooth, secProg, ms, accent, nightBlend, prefs, nowUp);
                canvas.restoreToCount(saveCount);
                pLayer.setAlpha(255);
            }
        } else {
            renderFace(canvas, w, h, activeFace, hrSmooth, minSmooth, secSmooth, secProg, ms, accent, nightBlend, prefs, nowUp);
        }

        if (isStoreThumb && prefs.getBoolean(Prefs.KEY_W_WEATHER, true)) {
            drawWeatherPill(canvas, w, h, activeFace, accent, nightBlend, prefs);
        }

        if (!isStoreThumb) {
            // Wake ripple glow when awakened by finger snap / sound
            if (wakeRippleT < 1f) {
                float rt = easeOutCubic(wakeRippleT);
                pStroke.setColor(aCol(accent, Math.round((1f - rt) * 140f)));
                pStroke.setStrokeWidth(4f * (1f - rt) + 1f);
                canvas.drawCircle(w * 0.5f, h * 0.5f, Math.max(w, h) * 0.55f * rt, pStroke);
            }

            if (prefs.getBoolean(Prefs.KEY_SHOW_CONN_OVERLAY, true)) {
                drawConnectionOverlay(canvas, w, h, nightBlend, nowUp);
            }
            boolean showOfflinePill = sitePaired && !siteOnline && prefs.getBoolean(Prefs.KEY_SHOW_CONN_OVERLAY, true);
            if (!showOfflinePill && prefs.getBoolean(Prefs.KEY_W_WEATHER, true)) {
                drawWeatherPill(canvas, w, h, activeFace, accent, nightBlend, prefs);
            }
            drawTopEdgeHints(canvas, w, h, accent, nightBlend, prefs);
            if (brightnessHudAlpha > 0.01f) drawBrightnessHud(canvas, w, h, accent);
            if (toastBanner != null && System.currentTimeMillis() < toastUntilMs) drawToast(canvas, w, h, accent);

            // Smooth sleep fade-to-black curtain
            if (sleepBlend > 0.004f) {
                canvas.drawColor(Color.argb(Math.round(Math.min(1f, sleepBlend) * 255f), 0, 0, 0));
            }
            postInvalidateOnAnimation();
        }
    }

    private void renderFace(Canvas c, int w, int h, int id, float hrS, float minS, float secS, float secProg, int ms,
                            int accent, float nb, SharedPreferences prefs, long nowUp) {
        if (id >= 22 && id <= 36) {
            FacesBatchA.draw(this, c, w, h, id, hrS, minS, secS, secProg, accent, nb, prefs, nowUp);
            return;
        }
        if (id >= 37 && id <= 51) {
            FacesBatchB.draw(this, c, w, h, id, hrS, minS, secS, secProg, accent, nb, prefs, nowUp);
            return;
        }
        if (id >= 52 && id <= 61) {
            FacesPremium.draw(this, c, w, h, id, hrS, minS, secS, secProg, accent, nb, prefs, nowUp);
            return;
        }
        switch (id) {
            case 0: drawStandByDuo(c, w, h, secProg, accent, nb, prefs, nowUp); break;
            case 1: drawModularUltra(c, w, h, accent, nb, prefs, nowUp); break;
            case 2: drawCalifornia(c, w, h, hrS, minS, secS, accent, nb, prefs); break;
            case 3: drawChronographPro(c, w, h, hrS, minS, secS, accent, nb, prefs); break;
            case 4: drawPixelMaterialYou(c, w, h, secProg, accent, nb, prefs, nowUp); break;
            case 5: drawGoogleConcentric(c, w, h, minS, secProg, accent, nb, prefs, nowUp); break;
            case 6: drawNothingDotMatrix(c, w, h, nb, prefs); break;
            case 7: drawBraunClassic(c, w, h, hrS, minS, secS, nb, prefs); break;
            case 8: drawRetroFlip(c, w, h, accent, nb, prefs, nowUp); break;
            case 9: drawCyberHud(c, w, h, secProg, accent, nb, prefs, nowUp); break;
            case 10: drawAuroraGlass(c, w, h, accent, nb, prefs, nowUp); break;
            case 11: drawNightEmber(c, w, h, nb, prefs, nowUp); break;
            case 12: drawMinimalTypo(c, w, h, secProg, accent, nb, prefs, nowUp); break;
            case 13: drawBauhausGeo(c, w, h, hrS, minS, secS, accent, nb, prefs); break;
            case 14: drawAnalogRadar(c, w, h, hrS, minS, secS, accent, nb, prefs, nowUp); break;
            case 15: drawLunarMidnight(c, w, h, accent, nb, prefs, nowUp); break;
            case 16: drawKyotoStation(c, w, h, secProg, accent, nb, prefs, nowUp); break;
            case 17: drawNeonTube(c, w, h, secProg, accent, nb, prefs, nowUp); break;
            case 18: drawAviationDial(c, w, h, hrS, minS, secS, accent, nb, prefs); break;
            case 19: drawGlassGradient(c, w, h, accent, nb, prefs, nowUp); break;
            case 20: drawNordicMorning(c, w, h, secProg, accent, nb, prefs, nowUp); break;
            default: drawVintageNixie(c, w, h, accent, nb, prefs, nowUp); break;
        }
    }

    // ---- 1. Apple StandBy Duo ----
    private void drawStandByDuo(Canvas c, int w, int h, float secProg, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF0A0A0C, 0xFF030000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean wUp = prefs.getBoolean(Prefs.KEY_W_UPTIME, false);
        boolean wNight = prefs.getBoolean(Prefs.KEY_W_NIGHT, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cy = h * 0.52f;
        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(h * 0.55f);

        pTextBold.setColor(bCol(accent, 0xFFCC1F1F, nb));
        drawSmoothDigit(c, hStr, prevHStr, w * 0.275f, cy + h * 0.19f, pTextBold, hrChangeUp, nowUp, h * 0.06f);
        pTextBold.setColor(bCol(0xFFF5F5F7, 0xFF991B1B, nb));
        drawSmoothDigit(c, mStr, prevMStr, w * 0.725f, cy + h * 0.19f, pTextBold, minChangeUp, nowUp, h * 0.06f);

        double divPhase = (System.currentTimeMillis() % 3200L) / 3200.0;
        float pulse = 0.25f + 0.55f * (float) (0.5 + 0.5 * Math.cos(divPhase * Math.PI * 2.0));
        pFill.setColor(aCol(bCol(accent, 0xFF991B1B, nb), Math.round(pulse * (nb > 0.5f ? 85f : 120f))));
        c.drawRect(w * 0.5f - 1.5f, h * 0.24f, w * 0.5f + 1.5f, h * 0.76f, pFill);

        pTextBold.setTextAlign(Paint.Align.LEFT);
        pTextBold.setColor(bCol(accent, 0xFF7F1D1D, nb));
        String topMeta = dateUpper;
        if (wDay) topMeta = appendSep(topMeta, dayProgressText());
        if (wLight) topMeta = appendSep(topMeta, luxText());
        if (wNight && nb > 0.2f) topMeta = appendSep(topMeta, nightChipText(nb));
        if (wOta) topMeta = appendSep(topMeta, otaBadge);
        float maxTopW = wAlarm ? w * 0.68f : w * 0.88f;
        pTextBold.setTextSize(fitTextSize(pTextBold, topMeta, h * 0.044f, maxTopW, h * 0.026f));
        c.drawText(topMeta, w * 0.06f, h * 0.11f, pTextBold);

        if (wAlarm) {
            drawCompactAlarmPill(c, w * 0.94f, h * 0.095f, h, accent, nb, prefs, true);
        }

        int botCol = bCol(0xFF9CA3AF, 0xFF7F1D1D, nb);
        pText.setTextSize(h * 0.036f);
        pText.setColor(botCol);
        String bLeft = "";
        if (wBat) bLeft = appendSep(bLeft, "ЗАРЯД " + Math.round(smoothBat) + "%");
        if (wTemp) bLeft = appendSep(bLeft, tempText());
        if (bLeft.length() > 0) {
            pText.setTextAlign(Paint.Align.LEFT);
            pText.setTextSize(fitTextSize(pText, bLeft, h * 0.036f, w * 0.34f, h * 0.024f));
            c.drawText(bLeft, w * 0.06f, h * 0.89f, pText);
            if (wBat && batteryCharging) {
                float bw = pText.measureText(bLeft);
                drawBoltIcon(c, w * 0.06f + bw + h * 0.022f, h * 0.876f, h * 0.032f, bCol(0xFF34D399, 0xFF991B1B, nb));
            }
        }
        if (wWifi) {
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setTextSize(fitTextSize(pText, wifiLabel, h * 0.036f, w * 0.28f, h * 0.024f));
            c.drawText(wifiLabel, w * 0.5f, h * 0.89f, pText);
        }
        String bRight = "";
        if (wRam) bRight = appendSep(bRight, "ОЗУ " + ramFreeMb + " МБ");
        if (wUp) bRight = appendSep(bRight, uptimeShortText());
        if (bRight.length() > 0) {
            pText.setTextAlign(Paint.Align.RIGHT);
            pText.setTextSize(fitTextSize(pText, bRight, h * 0.036f, w * 0.34f, h * 0.024f));
            c.drawText(bRight, w * 0.94f, h * 0.89f, pText);
        }

        if (showSec) {
            pFill.setColor(bCol(0xFF1F2937, 0xFF2B0909, nb));
            c.drawRect(w * 0.06f, h * 0.935f, w * 0.94f, h * 0.944f, pFill);
            pFill.setColor(bCol(accent, 0xFF991B1B, nb));
            c.drawRect(w * 0.06f, h * 0.935f, w * (0.06f + 0.88f * secProg), h * 0.944f, pFill);
        }
    }

    // ---- 2. Apple Modular Ultra ----
    private void drawModularUltra(Canvas c, int w, int h, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF000000, 0xFF020000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean wUp = prefs.getBoolean(Prefs.KEY_W_UPTIME, false);
        boolean wNight = prefs.getBoolean(Prefs.KEY_W_NIGHT, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        int n = 0;
        if (wBat && n < 4) {
            tmpFracs[n] = smoothBat / 100f; tmpCols[n] = bCol(0xFF30D158, 0xFF991B1B, nb);
            tmpVals[n] = Math.round(smoothBat) + "%"; tmpLbls[n] = "БАТАРЕЯ"; n++;
        }
        if (wRam && n < 4) {
            tmpFracs[n] = smoothRamPct / 100f; tmpCols[n] = bCol(0xFF0A84FF, 0xFF7F1D1D, nb);
            tmpVals[n] = Math.round(smoothRamPct) + "%"; tmpLbls[n] = "ПАМЯТЬ"; n++;
        }
        if (wWifi && n < 4) {
            tmpFracs[n] = smoothWifiPct / 100f; tmpCols[n] = bCol(0xFF64D2FF, 0xFF991B1B, nb);
            tmpVals[n] = wifiPct > 0 ? Math.round(smoothWifiPct) + "%" : "—"; tmpLbls[n] = "СЕТЬ"; n++;
        }
        boolean lightInRing = false;
        if (wLight && n < 4) {
            float lFrac = lightLux >= 0f ? Math.min(1f, lightLux / 1000f) : 0f;
            tmpFracs[n] = lFrac; tmpCols[n] = bCol(0xFFFFD60A, 0xFFB91C1C, nb);
            tmpVals[n] = lightLux >= 0f ? Math.round(lightLux) + "" : "—"; tmpLbls[n] = "СВЕТ ЛК"; n++;
            lightInRing = true;
        }
        if (wTemp && n < 4) {
            tmpFracs[n] = Math.min(1f, batteryTempC / 50f); tmpCols[n] = bCol(0xFFFF6B6B, 0xFFDC2626, nb);
            tmpVals[n] = tempText(); tmpLbls[n] = "ТЕМП."; n++;
        }
        if (wDay && n < 4) {
            int mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
            tmpFracs[n] = mins / 1440f; tmpCols[n] = bCol(0xFFBF5AF2, 0xFF7F1D1D, nb);
            tmpVals[n] = Math.round((mins / 1440f) * 100f) + "%"; tmpLbls[n] = "ДЕНЬ " + weekBadge; n++;
        }

        int cardBg = bCol(0xFF121417, 0xFF0E0303, nb);
        int cardBorder = bCol(0xFF24282E, 0xFF330C0C, nb);
        float topCardBottom = n > 0 ? h * 0.45f : h * 0.90f;
        rf.set(w * 0.05f, h * 0.06f, w * 0.95f, topCardBottom);
        pFill.setColor(cardBg);
        c.drawRoundRect(rf, h * 0.04f, h * 0.04f, pFill);
        pStroke.setStrokeWidth(1.5f);
        pStroke.setColor(cardBorder);
        c.drawRoundRect(rf, h * 0.04f, h * 0.04f, pStroke);

        float timeY = n > 0 ? h * 0.34f : h * 0.56f;
        pTextBold.setTextAlign(Paint.Align.LEFT);
        pTextBold.setTextSize(n > 0 ? h * 0.265f : h * 0.34f);
        pTextBold.setColor(bCol(0xFFF5F5F7, 0xFFCC1F1F, nb));
        String hmText = hStr + ":" + mStr;
        String prevHm = prevHStr + ":" + prevMStr;
        float hmW = pTextBold.measureText(hmText);
        drawSmoothDigit(c, hmText, prevHm, w * 0.09f, timeY, pTextBold, Math.max(minChangeUp, hrChangeUp), nowUp, h * 0.03f);
        float timeRight = w * 0.09f + hmW;

        if (showSec) {
            pTextBold.setTextSize(h * 0.105f);
            pTextBold.setColor(bCol(accent, 0xFF991B1B, nb));
            String secText = ":" + sStr;
            float secX = w * 0.09f + hmW + w * 0.015f;
            c.drawText(secText, secX, timeY, pTextBold);
            timeRight = secX + pTextBold.measureText(secText);
        }

        pText.setTextAlign(Paint.Align.RIGHT);
        pText.setColor(bCol(0xFF9CA3AF, 0xFF7F1D1D, nb));
        String meta = dateUpper;
        if (wLight && !lightInRing) meta = appendSep(meta, luxText());
        if (wUp) meta = appendSep(meta, uptimeShortText());
        if (wNight && nb > 0.2f) meta = appendSep(meta, nightChipText(nb));
        if (wOta) meta = appendSep(meta, otaBadge);
        float maxMetaW = Math.max(w * 0.18f, (w * 0.91f) - (timeRight + w * 0.025f));
        pText.setTextSize(fitTextSize(pText, meta, h * 0.040f, maxMetaW, h * 0.024f));
        if (pText.measureText(meta) > maxMetaW) {
            meta = dateShort;
            if (wOta) meta = appendSep(meta, otaBadge);
            pText.setTextSize(fitTextSize(pText, meta, h * 0.038f, maxMetaW, h * 0.024f));
        }
        c.drawText(meta, w * 0.91f, h * 0.19f, pText);
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            drawAlarmLine(c, w * 0.91f, timeY, h * 0.052f, alOn ? bCol(accent, 0xFFDC2626, nb) : bCol(0xFF6B7280, 0xFF551111, nb), Paint.Align.RIGHT, prefs, true);
        }

        if (n > 0) {
            float totalW = w * 0.90f;
            float gap = w * 0.018f;
            float cardW = (totalW - gap * (n - 1)) / n;
            float y0 = h * 0.49f, y1 = h * 0.93f;
            for (int i = 0; i < n; i++) {
                drawRingCard(c, w * 0.05f + i * (cardW + gap), y0, cardW, y1 - y0,
                        tmpFracs[i], tmpCols[i], tmpVals[i], tmpLbls[i], nb);
            }
        }
    }

    private void drawRingCard(Canvas c, float x, float y, float cw, float ch, float frac, int col, String val, String label, float nb) {
        rf.set(x, y, x + cw, y + ch);
        pFill.setColor(bCol(0xFF121417, 0xFF0E0303, nb));
        c.drawRoundRect(rf, ch * 0.12f, ch * 0.12f, pFill);
        pStroke.setStrokeWidth(1.5f);
        pStroke.setColor(bCol(0xFF24282E, 0xFF330C0C, nb));
        c.drawRoundRect(rf, ch * 0.12f, ch * 0.12f, pStroke);

        float cx = x + cw * 0.5f, cy = y + ch * 0.44f, r = Math.min(ch * 0.28f, cw * 0.28f);
        rf.set(cx - r, cy - r, cx + r, cy + r);
        pStroke.setStrokeWidth(ch * 0.055f);
        pStroke.setColor(bCol(0xFF1F242B, 0xFF240707, nb));
        c.drawCircle(cx, cy, r, pStroke);
        pStroke.setColor(col);
        c.drawArc(rf, -90f, Math.max(2f, Math.min(1f, frac) * 360f), false, pStroke);

        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(fitTextSize(pTextBold, val, ch * 0.16f, r * 1.55f, 10f));
        pTextBold.setColor(bCol(0xFFF5F5F7, 0xFFCC1F1F, nb));
        c.drawText(val, cx, cy + ch * 0.055f, pTextBold);

        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(fitTextSize(pText, label, ch * 0.095f, cw * 0.86f, 8f));
        pText.setColor(bCol(0xFF7D8590, 0xFF7F1D1D, nb));
        c.drawText(label, cx, y + ch * 0.87f, pText);
    }

    // ---- 3. Apple California ----
    private void drawCalifornia(Canvas c, int w, int h, float hrS, float minS, float secS, int accent, float nb, SharedPreferences prefs) {
        c.drawColor(bCol(0xFF0E0E10, 0xFF030000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean wUp = prefs.getBoolean(Prefs.KEY_W_UPTIME, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cx = w * 0.5f, cy = h * 0.5f, r = h * 0.43f;
        pFill.setColor(bCol(0xFF151518, 0xFF0B0202, nb));
        c.drawCircle(cx, cy, r, pFill);
        pStroke.setStrokeWidth(2.5f);
        pStroke.setColor(bCol(0xFF2B2B30, 0xFF330C0C, nb));
        c.drawCircle(cx, cy, r, pStroke);

        drawTicks(c, cx, cy, r, bCol(0xFFEFE8D8, 0xFF991B1B, nb), bCol(0xFF767168, 0xFF4F0E0E, nb), true);

        pSerif.setTextAlign(Paint.Align.CENTER);
        pSerif.setTextSize(r * 0.21f);
        pSerif.setColor(bCol(0xFFEFE8D8, 0xFFB91C1C, nb));
        c.drawText("XII", cx, cy - r * 0.64f, pSerif);
        c.drawText("VI", cx, cy + r * 0.78f, pSerif);
        c.drawText("III", cx + r * 0.68f, cy + r * 0.07f, pSerif);
        c.drawText("IX", cx - r * 0.68f, cy + r * 0.07f, pSerif);

        int sideCol = bCol(0xFF9E978B, 0xFF7F1D1D, nb);
        int dimCol = bCol(0xFF6B655D, 0xFF551111, nb);
        pText.setTextSize(h * 0.038f);
        pText.setColor(sideCol);
        pText.setTextAlign(Paint.Align.LEFT);
        c.drawText(dateShort, w * 0.05f, h * 0.20f, pText);
        if (wDay) c.drawText(dayProgressText(), w * 0.05f, h * 0.34f, pText);
        if (wLight) c.drawText(luxText(), w * 0.05f, h * 0.48f, pText);
        if (wOta) {
            pText.setColor(dimCol);
            c.drawText(otaBadge, w * 0.05f, h * 0.62f, pText);
        }
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            drawAlarmLine(c, w * 0.05f, h * 0.80f, h * 0.038f, alOn ? bCol(0xFFD63333, 0xFFDC2626, nb) : dimCol, Paint.Align.LEFT, prefs, true);
        }

        pText.setTextAlign(Paint.Align.RIGHT);
        pText.setColor(sideCol);
        if (wBat) c.drawText("БАТ " + Math.round(smoothBat) + "%", w * 0.95f, h * 0.20f, pText);
        if (wTemp) c.drawText(tempText(), w * 0.95f, h * 0.34f, pText);
        if (wRam) c.drawText("ОЗУ " + ramFreeMb + " МБ", w * 0.95f, h * 0.48f, pText);
        if (wUp) c.drawText(uptimeShortText(), w * 0.95f, h * 0.62f, pText);
        if (wWifi) c.drawText(wifiLabel, w * 0.95f, h * 0.80f, pText);

        drawAnalogHands(c, cx, cy, r, hrS, minS, secS,
                bCol(0xFFF5F0E6, 0xFFCC1F1F, nb),
                bCol(0xFFF5F0E6, 0xFFAA1919, nb),
                bCol(0xFFD63333, 0xFF7F1D1D, nb), showSec);
    }

    // ---- 4. Apple Chronograph Pro ----
    private void drawChronographPro(Canvas c, int w, int h, float hrS, float minS, float secS, int accent, float nb, SharedPreferences prefs) {
        c.drawColor(bCol(0xFF0B0D10, 0xFF030000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cx = w * 0.42f, cy = h * 0.50f, r = h * 0.43f;
        pFill.setColor(bCol(0xFF13161B, 0xFF0B0202, nb));
        c.drawCircle(cx, cy, r, pFill);
        pStroke.setStrokeWidth(3f);
        pStroke.setColor(bCol(0xFF2C333E, 0xFF330C0C, nb));
        c.drawCircle(cx, cy, r, pStroke);
        drawTicks(c, cx, cy, r, bCol(0xFFE6EAF0, 0xFF991B1B, nb), bCol(0xFF5A6270, 0xFF450A0A, nb), false);

        if (wBat) {
            float bcy = cy + r * 0.42f, sr = r * 0.24f;
            rf.set(cx - sr, bcy - sr, cx + sr, bcy + sr);
            pStroke.setStrokeWidth(sr * 0.14f);
            pStroke.setColor(bCol(0xFF242A33, 0xFF290808, nb));
            c.drawCircle(cx, bcy, sr, pStroke);
            pStroke.setColor(bCol(0xFFFF4F17, 0xFFDC2626, nb));
            c.drawArc(rf, -90f, (smoothBat / 100f) * 360f, false, pStroke);
            pTextBold.setTextAlign(Paint.Align.CENTER);
            pTextBold.setTextSize(sr * 0.55f);
            pTextBold.setColor(bCol(0xFFF2F5F9, 0xFFCC1F1F, nb));
            c.drawText(Math.round(smoothBat) + "", cx, bcy + sr * 0.2f, pTextBold);
        }

        float rx = w * 0.72f;
        pTextBold.setTextAlign(Paint.Align.LEFT);
        pTextBold.setTextSize(h * 0.048f);
        pTextBold.setColor(bCol(0xFFE6EAF0, 0xFF991B1B, nb));
        c.drawText(dateShort, rx, h * 0.19f, pTextBold);
        pTextBold.setColor(bCol(0xFFFF4F17, 0xFFDC2626, nb));
        c.drawText(showSec ? (hStr + ":" + mStr + ":" + sStr) : (hStr + ":" + mStr), rx, h * 0.31f, pTextBold);

        float barY = h * 0.44f;
        float barStep = h * 0.118f;
        if (wRam) {
            drawTinyBar(c, rx, barY, w * 0.22f, h * 0.022f, smoothRamPct / 100f, bCol(0xFF0A84FF, 0xFF991B1B, nb), "ОЗУ " + Math.round(smoothRamPct) + "%", nb);
            barY += barStep;
        }
        if (wWifi) {
            drawTinyBar(c, rx, barY, w * 0.22f, h * 0.022f, smoothWifiPct / 100f, bCol(0xFF30D158, 0xFF7F1D1D, nb), "СЕТЬ " + Math.round(smoothWifiPct) + "%", nb);
            barY += barStep;
        }
        if (wLight) {
            float lFrac = lightLux >= 0f ? Math.min(1f, lightLux / 1000f) : 0f;
            drawTinyBar(c, rx, barY, w * 0.22f, h * 0.022f, lFrac, bCol(0xFFFFD60A, 0xFFB91C1C, nb), "СВЕТ " + luxText(), nb);
            barY += barStep;
        }
        if (wTemp && barY < h * 0.78f) {
            drawTinyBar(c, rx, barY, w * 0.22f, h * 0.022f, Math.min(1f, batteryTempC / 50f), bCol(0xFFFF6B6B, 0xFFDC2626, nb), "ТЕМП " + tempText(), nb);
        }
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            drawAlarmLine(c, rx, h * 0.85f, h * 0.036f, alOn ? bCol(0xFFFF4F17, 0xFFDC2626, nb) : bCol(0xFF6B7280, 0xFF551111, nb), Paint.Align.LEFT, prefs, true);
        }
        if (wOta || wDay) {
            pMono.setTextAlign(Paint.Align.LEFT);
            pMono.setTextSize(h * 0.026f);
            pMono.setColor(bCol(0xFF5A6270, 0xFF6B1414, nb));
            String foot = "";
            if (wOta) foot = appendSep(foot, otaBadge);
            if (wDay) foot = appendSep(foot, weekBadge);
            c.drawText(foot, rx, h * 0.92f, pMono);
        }

        drawAnalogHands(c, cx, cy, r, hrS, minS, secS,
                bCol(0xFFF2F5F9, 0xFFCC1F1F, nb),
                bCol(0xFFCBD5E1, 0xFFAA1919, nb),
                bCol(0xFFFF4F17, 0xFFDC2626, nb), showSec);
    }

    // ---- 5. Google Pixel Material You ----
    private void drawPixelMaterialYou(Canvas c, int w, int h, float secProg, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF111318, 0xFF030000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(h * 0.44f);
        pTextBold.setColor(bCol(0xFFE3E2E6, 0xFFAA1919, nb));
        drawSmoothDigit(c, hStr, prevHStr, w * 0.25f, h * 0.44f, pTextBold, hrChangeUp, nowUp, h * 0.05f);
        pTextBold.setColor(bCol(accent, 0xFFDC2626, nb));
        drawSmoothDigit(c, mStr, prevMStr, w * 0.25f, h * 0.84f, pTextBold, minChangeUp, nowUp, h * 0.05f);

        if (wOta) {
            pText.setTextAlign(Paint.Align.LEFT);
            pText.setTextSize(h * 0.032f);
            pText.setColor(bCol(0xFF6B7280, 0xFF6B1414, nb));
            c.drawText(otaBadge, w * 0.05f, h * 0.08f, pText);
        }
        if (showSec) {
            pFill.setColor(bCol(0xFF23262F, 0xFF240707, nb));
            c.drawRect(w * 0.11f, h * 0.90f, w * 0.39f, h * 0.912f, pFill);
            pFill.setColor(bCol(accent, 0xFF991B1B, nb));
            c.drawRect(w * 0.11f, h * 0.90f, w * (0.11f + 0.28f * secProg), h * 0.912f, pFill);
        }

        int n = 0;
        tmpBgs[n] = bCol(0xFFD0E4FF, 0xFF1E0505, nb); tmpFgs[n] = bCol(0xFF003258, 0xFFCC1F1F, nb);
        tmpVals[n] = Integer.toString(cal.get(Calendar.DAY_OF_MONTH)); tmpLbls[n] = "ЧИСЛО"; n++;
        if (wBat) {
            tmpBgs[n] = bCol(0xFFC2F0D8, 0xFF1A0404, nb); tmpFgs[n] = bCol(0xFF003923, 0xFFB91C1C, nb);
            tmpVals[n] = Math.round(smoothBat) + "%"; tmpLbls[n] = batteryCharging ? "ЗАРЯДКА" : "ЗАРЯД"; n++;
        }
        if (wRam) {
            tmpBgs[n] = bCol(0xFFE2DFF9, 0xFF190404, nb); tmpFgs[n] = bCol(0xFF211A3D, 0xFFB91C1C, nb);
            tmpVals[n] = ramFreeMb + ""; tmpLbls[n] = "СВОБ. МБ"; n++;
        }
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            tmpBgs[n] = alOn ? bCol(0xFFFFDAD6, 0xFF2E0808, nb) : bCol(0xFF1E2129, 0xFF120303, nb);
            tmpFgs[n] = alOn ? bCol(0xFF410002, 0xFFDC2626, nb) : bCol(0xFF9CA3AF, 0xFF6B1414, nb);
            tmpVals[n] = alOn ? two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "ВЫКЛ";
            tmpLbls[n] = "БУДИЛЬНИК"; n++;
        }
        if (wWifi) {
            tmpBgs[n] = bCol(0xFFCCE5FF, 0xFF1A0505, nb); tmpFgs[n] = bCol(0xFF002F4F, 0xFFB91C1C, nb);
            tmpVals[n] = wifiPct > 0 ? wifiPct + "%" : "—"; tmpLbls[n] = "СЕТЬ"; n++;
        }
        if (wLight) {
            tmpBgs[n] = bCol(0xFFFFEAB3, 0xFF1F0606, nb); tmpFgs[n] = bCol(0xFF3E2D00, 0xFFB91C1C, nb);
            tmpVals[n] = lightLux >= 0f ? Math.round(lightLux) + "" : "—"; tmpLbls[n] = "СВЕТ ЛК"; n++;
        }
        if (wTemp && n < 8) {
            tmpBgs[n] = bCol(0xFFFFDDD2, 0xFF1C0404, nb); tmpFgs[n] = bCol(0xFF4A1809, 0xFFB91C1C, nb);
            tmpVals[n] = tempText(); tmpLbls[n] = "ТЕМП."; n++;
        }
        if (wDay && n < 8) {
            tmpBgs[n] = bCol(0xFFD9F99D, 0xFF180404, nb); tmpFgs[n] = bCol(0xFF1A2E05, 0xFFB91C1C, nb);
            tmpVals[n] = weekBadge; tmpLbls[n] = "НЕДЕЛЯ"; n++;
        }

        int cols = 2;
        int rows = (n + 1) / 2;
        float gx0 = w * 0.49f, gy0 = h * 0.12f, gw = w * 0.45f, gh = h * 0.76f;
        float gapX = w * 0.022f, gapY = h * 0.036f;
        float pw = (gw - gapX) / cols;
        float ph = (gh - gapY * (rows - 1)) / Math.max(1, rows);
        for (int i = 0; i < n; i++) {
            int col = i % cols;
            int row = i / cols;
            drawPillTile(c, gx0 + col * (pw + gapX), gy0 + row * (ph + gapY), pw, ph,
                    tmpBgs[i], tmpFgs[i], tmpVals[i], tmpLbls[i]);
        }
    }

    private void drawPillTile(Canvas c, float x, float y, float pw, float ph, int bg, int fg, String val, String lbl) {
        float minSide = Math.min(ph, pw);
        rf.set(x, y, x + pw, y + ph);
        pFill.setColor(bg);
        c.drawRoundRect(rf, minSide * 0.28f, minSide * 0.28f, pFill);
        float maxTextW = pw * 0.82f;
        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(fitTextSize(pTextBold, val, Math.min(ph * 0.30f, pw * 0.28f), maxTextW, 10f));
        pTextBold.setColor(fg);
        c.drawText(val, x + pw * 0.5f, y + ph * 0.52f, pTextBold);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(fitTextSize(pText, lbl, Math.min(ph * 0.14f, pw * 0.14f), maxTextW, 8f));
        pText.setColor(aCol(fg, 190));
        c.drawText(lbl, x + pw * 0.5f, y + ph * 0.80f, pText);
    }

    // ---- 6. Google Concentric ----
    private void drawGoogleConcentric(Canvas c, int w, int h, float minS, float secProg, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF000000, 0xFF020000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cx = w * 0.42f, cy = h * 0.50f;
        float r1 = h * 0.41f, r2 = h * 0.29f;

        if (showSec) {
            rf.set(cx - r1, cy - r1, cx + r1, cy + r1);
            pStroke.setStrokeWidth(h * 0.025f);
            pStroke.setColor(bCol(0xFF1A1F28, 0xFF240707, nb));
            c.drawCircle(cx, cy, r1, pStroke);
            pStroke.setColor(bCol(accent, 0xFF991B1B, nb));
            c.drawArc(rf, -90f, secProg * 360f, false, pStroke);
        }

        rf.set(cx - r2, cy - r2, cx + r2, cy + r2);
        pStroke.setStrokeWidth(h * 0.025f);
        pStroke.setColor(bCol(0xFF1A1F28, 0xFF240707, nb));
        c.drawCircle(cx, cy, r2, pStroke);
        pStroke.setColor(bCol(0xFFE2E8F0, 0xFFCC1F1F, nb));
        c.drawArc(rf, -90f, (minS / 60f) * 360f, false, pStroke);

        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(h * 0.22f);
        pTextBold.setColor(bCol(0xFFF5F5F7, 0xFFCC1F1F, nb));
        drawSmoothDigit(c, hStr, prevHStr, cx, cy + h * 0.075f, pTextBold, hrChangeUp, nowUp, h * 0.04f);

        float wx = cx + r2 * 0.75f, wy = cy - h * 0.06f, ww = r1 * (showSec ? 0.65f : 0.46f), wh = h * 0.12f;
        rf.set(wx, wy, wx + ww, wy + wh);
        pFill.setColor(bCol(0xFF0C1220, 0xFF140303, nb));
        c.drawRoundRect(rf, wh * 0.5f, wh * 0.5f, pFill);
        pStroke.setStrokeWidth(2.2f);
        pStroke.setColor(bCol(accent, 0xFF991B1B, nb));
        c.drawRoundRect(rf, wh * 0.5f, wh * 0.5f, pStroke);
        pTextBold.setTextSize(h * 0.062f);
        pTextBold.setColor(bCol(accent, 0xFFDC2626, nb));
        c.drawText(showSec ? (mStr + ":" + sStr) : mStr, wx + ww * 0.5f, cy + h * 0.022f, pTextBold);

        float maxRightW = Math.max(w * 0.16f, (w * 0.95f) - (wx + ww + w * 0.025f));
        pText.setTextAlign(Paint.Align.RIGHT);
        pText.setColor(bCol(0xFF9CA3AF, 0xFF7F1D1D, nb));
        float ry = h * 0.16f;
        float step = h * 0.098f;
        float baseTs = h * 0.038f;
        pText.setTextSize(fitTextSize(pText, dateShort, baseTs, maxRightW, h * 0.024f));
        c.drawText(dateShort, w * 0.95f, ry, pText); ry += step;
        if (wBat) { String t = "БАТ " + Math.round(smoothBat) + "%"; pText.setTextSize(fitTextSize(pText, t, baseTs, maxRightW, h * 0.024f)); c.drawText(t, w * 0.95f, ry, pText); ry += step; }
        if (wTemp) { String t = tempText(); pText.setTextSize(fitTextSize(pText, t, baseTs, maxRightW, h * 0.024f)); c.drawText(t, w * 0.95f, ry, pText); ry += step; }
        if (wRam) { String t = "ОЗУ " + ramFreeMb + " МБ"; pText.setTextSize(fitTextSize(pText, t, baseTs, maxRightW, h * 0.024f)); c.drawText(t, w * 0.95f, ry, pText); ry += step; }
        if (wWifi) { pText.setTextSize(fitTextSize(pText, wifiLabel, baseTs, maxRightW, h * 0.024f)); c.drawText(wifiLabel, w * 0.95f, ry, pText); ry += step; }
        if (wLight) { String t = luxText(); pText.setTextSize(fitTextSize(pText, t, baseTs, maxRightW, h * 0.024f)); c.drawText(t, w * 0.95f, ry, pText); ry += step; }
        if (wDay) { String t = weekBadge; pText.setTextSize(fitTextSize(pText, t, baseTs, maxRightW, h * 0.024f)); c.drawText(t, w * 0.95f, ry, pText); ry += step; }
        if (wAlarm && ry < h * 0.85f) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            drawAlarmLine(c, w * 0.95f, ry, h * 0.036f, alOn ? bCol(accent, 0xFFDC2626, nb) : bCol(0xFF6B7280, 0xFF551111, nb), Paint.Align.RIGHT, prefs, true);
        }
        if (wOta) {
            pText.setColor(bCol(0xFF6B7280, 0xFF551111, nb));
            pText.setTextSize(h * 0.030f);
            c.drawText(otaBadge, w * 0.95f, h * 0.92f, pText);
        }
    }

    // ---- 7. Nothing Dot-Matrix ----
    private void drawNothingDotMatrix(Canvas c, int w, int h, float nb, SharedPreferences prefs) {
        c.drawColor(bCol(0xFF000000, 0xFF020000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wUp = prefs.getBoolean(Prefs.KEY_W_UPTIME, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        int d0 = hStr.charAt(0) - '0', d1 = hStr.charAt(1) - '0';
        int d2 = mStr.charAt(0) - '0', d3 = mStr.charAt(1) - '0';
        float cell = Math.min(w * 0.032f, h * 0.064f);
        float totalW = (5 * 4 + 3 + 4 * 1.4f) * cell;
        float startX = (w - totalW) * 0.5f;
        float startY = (h - 7 * cell) * 0.48f;
        float cAlpha = computeColonAlpha(prefs);
        int digitCol = bCol(0xFFF2F2F2, 0xFFBB1B1B, nb);
        int dotOff = bCol(0xFF181818, 0xFF1A0404, nb);
        int colonColor = aCol(bCol(0xFFD71921, 0xFF991B1B, nb), Math.round(32 + 223 * cAlpha));

        float x = startX;
        drawDotGlyph(c, d0, x, startY, cell, digitCol, dotOff); x += 6.2f * cell;
        drawDotGlyph(c, d1, x, startY, cell, digitCol, dotOff); x += 6.0f * cell;
        drawDotGlyph(c, 10, x, startY, cell, colonColor, dotOff); x += 3.8f * cell;
        drawDotGlyph(c, d2, x, startY, cell, digitCol, dotOff); x += 6.2f * cell;
        drawDotGlyph(c, d3, x, startY, cell, digitCol, dotOff);

        int metaCol = bCol(0xFF7D7D82, 0xFF7F1D1D, nb);
        pMono.setTextSize(h * 0.036f);
        pMono.setTextAlign(Paint.Align.LEFT);
        pMono.setColor(metaCol);
        String topLeft = dateShort;
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            topLeft = topLeft + "  •  " + (alOn ? "БУД " + two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "БУД ВЫКЛ");
        }
        c.drawText(topLeft, w * 0.06f, h * 0.11f, pMono);

        if (showSec) {
            pFill.setColor(aCol(bCol(0xFFD71921, 0xFF991B1B, nb), Math.round(55 + 200 * cAlpha)));
            c.drawCircle(w * 0.92f, h * 0.095f, h * 0.015f, pFill);
            pMono.setTextAlign(Paint.Align.RIGHT);
            pMono.setColor(metaCol);
            c.drawText(sStr, w * 0.89f, h * 0.11f, pMono);
        }

        if (wBat) {
            int filled = Math.round(smoothBat / 10f);
            for (int i = 0; i < 10; i++) {
                pFill.setColor(i < filled ? (filled <= 2 ? 0xFFD71921 : digitCol) : dotOff);
                c.drawCircle(w * 0.06f + i * h * 0.036f, h * 0.88f, h * 0.011f, pFill);
            }
            pMono.setTextAlign(Paint.Align.LEFT);
            pMono.setColor(metaCol);
            c.drawText(Math.round(smoothBat) + "%", w * 0.06f + 10.5f * h * 0.036f, h * 0.892f, pMono);
        }

        pMono.setTextAlign(Paint.Align.RIGHT);
        pMono.setColor(metaCol);
        String rightMeta = "";
        if (wTemp) rightMeta = appendSep(rightMeta, tempText());
        if (wRam) rightMeta = appendSep(rightMeta, ramFreeMb + " МБ");
        if (wWifi) rightMeta = appendSep(rightMeta, wifiLabel);
        if (wLight) rightMeta = appendSep(rightMeta, luxText());
        if (wUp) rightMeta = appendSep(rightMeta, uptimeShortText());
        if (wOta) rightMeta = appendSep(rightMeta, otaBadge);
        if (rightMeta.length() > 0) {
            pMono.setTextSize(fitTextSize(pMono, rightMeta, h * 0.034f, w * 0.56f, h * 0.022f));
            c.drawText(rightMeta, w * 0.94f, h * 0.892f, pMono);
        }
    }

    private void drawDotGlyph(Canvas c, int idx, float ox, float oy, float cell, int color, int offCol) {
        int[] rows = DOT_FONT[idx];
        float r = cell * 0.36f;
        for (int row = 0; row < 7; row++) {
            int bits = rows[row];
            for (int col = 0; col < 5; col++) {
                boolean on = ((bits >> (4 - col)) & 1) == 1;
                pFill.setColor(on ? color : (idx == 10 ? 0x00000000 : offCol));
                c.drawCircle(ox + col * cell + cell * 0.5f, oy + row * cell + cell * 0.5f, r, pFill);
            }
        }
    }

    // ---- 8. Braun Classic ----
    private void drawBraunClassic(Canvas c, int w, int h, float hrS, float minS, float secS, float nb, SharedPreferences prefs) {
        c.drawColor(bCol(0xFF121212, 0xFF030000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cx = w * 0.5f, cy = h * 0.5f, r = h * 0.43f;
        pFill.setColor(bCol(0xFF181818, 0xFF0B0202, nb));
        c.drawCircle(cx, cy, r, pFill);
        pStroke.setStrokeWidth(2f);
        pStroke.setColor(bCol(0xFF2E2E2E, 0xFF330C0C, nb));
        c.drawCircle(cx, cy, r, pStroke);

        drawTicks(c, cx, cy, r, bCol(0xFFE8E8E6, 0xFF991B1B, nb), bCol(0xFF5C5C58, 0xFF450A0A, nb), false);

        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(r * 0.11f);
        pText.setColor(bCol(0xFF8C8C88, 0xFF7F1D1D, nb));
        c.drawText("S660", cx, cy - r * 0.33f, pText);

        rf.set(cx + r * 0.42f, cy - r * 0.10f, cx + r * 0.64f, cy + r * 0.10f);
        pFill.setColor(bCol(0xFF242424, 0xFF170404, nb));
        c.drawRoundRect(rf, 4f, 4f, pFill);
        pStroke.setStrokeWidth(1.5f);
        pStroke.setColor(bCol(0xFF70706C, 0xFF551111, nb));
        c.drawRoundRect(rf, 4f, 4f, pStroke);
        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(r * 0.12f);
        pTextBold.setColor(bCol(0xFFEAEAE6, 0xFFCC1F1F, nb));
        c.drawText(Integer.toString(cal.get(Calendar.DAY_OF_MONTH)), cx + r * 0.53f, cy + r * 0.045f, pTextBold);

        int sideCol = bCol(0xFF8C8C88, 0xFF7F1D1D, nb);
        int dimCol = bCol(0xFF6E6E6A, 0xFF551111, nb);
        pText.setTextSize(h * 0.036f);
        pText.setTextAlign(Paint.Align.LEFT);
        if (wOta) { pText.setColor(dimCol); c.drawText(otaBadge, w * 0.06f, h * 0.22f, pText); }
        if (wDay) { pText.setColor(sideCol); c.drawText(weekBadge, w * 0.06f, h * 0.36f, pText); }
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            pText.setColor(alOn ? bCol(0xFFD93829, 0xFFDC2626, nb) : dimCol);
            c.drawText(alOn ? "БУД " + two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "БУД ВЫКЛ",
                    w * 0.06f, h * 0.51f, pText);
        }
        if (wLight) { pText.setColor(sideCol); c.drawText(luxText(), w * 0.06f, h * 0.78f, pText); }

        pText.setTextAlign(Paint.Align.RIGHT);
        if (wBat) {
            pText.setColor(smoothBat < 20 ? bCol(0xFFF2C918, 0xFFDC2626, nb) : sideCol);
            c.drawText("БАТ " + Math.round(smoothBat) + "%", w * 0.94f, h * 0.22f, pText);
        }
        pText.setColor(sideCol);
        if (wTemp) c.drawText(tempText(), w * 0.94f, h * 0.36f, pText);
        if (wRam) c.drawText("ОЗУ " + ramFreeMb + " МБ", w * 0.94f, h * 0.51f, pText);
        if (wWifi) c.drawText(wifiLabel, w * 0.94f, h * 0.78f, pText);

        drawAnalogHands(c, cx, cy, r, hrS, minS, secS,
                bCol(0xFFEAEAE6, 0xFFCC1F1F, nb),
                bCol(0xFFEAEAE6, 0xFFAA1919, nb),
                bCol(0xFFF2C918, 0xFF991B1B, nb), showSec);
    }

    // ---- 9. Retro Flip Clock ----
    private void drawRetroFlip(Canvas c, int w, int h, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF0A0A0C, 0xFF030000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cardW = w * 0.39f, cardH = h * 0.70f, topY = h * 0.15f;
        float hFlipT = (hrChangeUp > 0L && !hStr.equals(prevHStr)) ? Math.min(1f, (nowUp - hrChangeUp) / 420f) : 1f;
        drawFlipCard(c, w * 0.08f, topY, cardW, cardH, prevHStr, hStr, hFlipT, nb);

        float flipT = (minChangeUp > 0L) ? Math.min(1f, (nowUp - minChangeUp) / 400f) : 1f;
        drawFlipCard(c, w * 0.53f, topY, cardW, cardH, two(prevFlipMin), mStr, flipT, nb);

        int metaCol = bCol(0xFF8E8E93, 0xFF7F1D1D, nb);
        pText.setTextSize(h * 0.036f);
        pText.setColor(metaCol);
        pText.setTextAlign(Paint.Align.LEFT);
        String topTxt = dateUpper;
        if (wDay) topTxt = appendSep(topTxt, weekBadge);
        if (wOta) topTxt = appendSep(topTxt, otaBadge);
        c.drawText(topTxt, w * 0.08f, h * 0.095f, pText);
        if (wAlarm) {
            drawCompactAlarmPill(c, w * 0.92f, h * 0.08f, h, accent, nb, prefs, false);
        }

        String bLeft = "";
        if (wBat) bLeft = appendSep(bLeft, "БАТ " + Math.round(smoothBat) + "%");
        if (wTemp) bLeft = appendSep(bLeft, tempText());
        if (wRam) bLeft = appendSep(bLeft, "ОЗУ " + ramFreeMb + " МБ");
        if (bLeft.length() > 0) {
            pText.setTextAlign(Paint.Align.LEFT);
            pText.setColor(metaCol);
            c.drawText(bLeft, w * 0.08f, h * 0.925f, pText);
        }
        if (showSec) {
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setColor(bCol(accent, 0xFF991B1B, nb));
            c.drawText(sStr + " сек", w * 0.5f, h * 0.925f, pText);
        }
        String bRight = "";
        if (wWifi) bRight = appendSep(bRight, wifiLabel);
        if (wLight) bRight = appendSep(bRight, luxText());
        if (bRight.length() > 0) {
            pText.setTextAlign(Paint.Align.RIGHT);
            pText.setColor(metaCol);
            c.drawText(bRight, w * 0.92f, h * 0.925f, pText);
        }
    }

    private void drawFlipCard(Canvas c, float x, float y, float cw, float ch, String oldTxt, String newTxt, float t, float nb) {
        float cy = y + ch * 0.5f, rad = ch * 0.075f;
        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(ch * 0.68f);
        float textY = cy + ch * 0.24f;
        int topBg = bCol(0xFF1E1F23, 0xFF140404, nb);
        int botBg = bCol(0xFF16171B, 0xFF0E0202, nb);
        int topFg = bCol(0xFFF2F2F0, 0xFFCC1F1F, nb);
        int botFg = bCol(0xFFE5E5E3, 0xFFAA1919, nb);
        int creaseCol = bCol(0xFF050507, 0xFF020000, nb);

        c.save();
        c.clipRect(x, y, x + cw, cy);
        rf.set(x, y, x + cw, y + ch);
        pFill.setColor(topBg);
        c.drawRoundRect(rf, rad, rad, pFill);
        pTextBold.setColor(topFg);
        c.drawText(newTxt, x + cw * 0.5f, textY, pTextBold);
        c.restore();

        c.save();
        c.clipRect(x, cy, x + cw, y + ch);
        rf.set(x, y, x + cw, y + ch);
        pFill.setColor(botBg);
        c.drawRoundRect(rf, rad, rad, pFill);
        pTextBold.setColor(botFg);
        c.drawText(t >= 0.5f ? newTxt : oldTxt, x + cw * 0.5f, textY, pTextBold);
        c.restore();

        if (t < 1f) {
            if (t < 0.5f) {
                float p = t * 2f;
                float scaleY = 1f - p * p;
                c.save();
                c.scale(1f, Math.max(0.01f, scaleY), x + cw * 0.5f, cy);
                c.clipRect(x, y, x + cw, cy);
                rf.set(x, y, x + cw, y + ch);
                pFill.setColor(topBg);
                c.drawRoundRect(rf, rad, rad, pFill);
                pTextBold.setColor(topFg);
                c.drawText(oldTxt, x + cw * 0.5f, textY, pTextBold);
                pFill.setColor(Color.argb((int) (p * 110), 0, 0, 0));
                c.drawRect(x, y, x + cw, cy, pFill);
                c.restore();
            } else {
                float p = (t - 0.5f) * 2f;
                float scaleY = 1f - (1f - p) * (1f - p) * (1f - p);
                c.save();
                c.scale(1f, Math.max(0.01f, scaleY), x + cw * 0.5f, cy);
                c.clipRect(x, cy, x + cw, y + ch);
                rf.set(x, y, x + cw, y + ch);
                pFill.setColor(botBg);
                c.drawRoundRect(rf, rad, rad, pFill);
                pTextBold.setColor(botFg);
                c.drawText(newTxt, x + cw * 0.5f, textY, pTextBold);
                c.restore();
            }
        }
        pFill.setColor(creaseCol);
        c.drawRect(x, cy - 2.5f, x + cw, cy + 2.5f, pFill);
    }

    // ---- 10. Cyber HUD ----
    private void drawCyberHud(Canvas c, int w, int h, float secProg, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF04070B, 0xFF020000, nb));
        int hudCol = bCol(0xFF00E5FF, 0xFFDC2626, nb);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, true);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean wUp = prefs.getBoolean(Prefs.KEY_W_UPTIME, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float scanY = ((nowUp - startUptime) % 6000L) / 6000f * h;
        pFill.setColor(aCol(hudCol, nb > 0.5f ? 8 : 11));
        c.drawRect(0, scanY, w, scanY + 2f, pFill);

        pStroke.setStrokeWidth(2.5f);
        pStroke.setColor(hudCol);
        float m = w * 0.045f, l = h * 0.08f;
        c.drawLine(m, m, m + l, m, pStroke); c.drawLine(m, m, m, m + l, pStroke);
        c.drawLine(w - m, m, w - m - l, m, pStroke); c.drawLine(w - m, m, w - m, m + l, pStroke);
        c.drawLine(m, h - m, m + l, h - m, pStroke); c.drawLine(m, h - m, m, h - m - l, pStroke);
        c.drawLine(w - m, h - m, w - m - l, h - m, pStroke); c.drawLine(w - m, h - m, w - m, h - m - l, pStroke);

        pMono.setTextSize(h * 0.034f);
        pMono.setColor(bCol(0xFF4F7B88, 0xFF7F1D1D, nb));
        pMono.setTextAlign(Paint.Align.LEFT);
        String hdr = dateUpper + (wOta ? " // " + otaBadge : " // S660");
        if (wUp) hdr += " // РАБ " + uptimeShortText();
        c.drawText(hdr, w * 0.08f, h * 0.12f, pMono);
        if (wAlarm) {
            pMono.setTextAlign(Paint.Align.RIGHT);
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            pMono.setColor(alOn ? bCol(0xFF00E676, 0xFFDC2626, nb) : bCol(0xFF4F7B88, 0xFF551111, nb));
            c.drawText(alOn ? "БУД " + two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) + " [ВКЛ]" : "БУД [ВЫКЛ]",
                    w * 0.92f, h * 0.12f, pMono);
        }

        pMono.setTextAlign(Paint.Align.CENTER);
        pMono.setTextSize(h * 0.29f);
        pMono.setColor(bCol(0xFFE0F7FA, 0xFFCC1F1F, nb));
        String hm = hStr + ":" + mStr;
        String prevHm = prevHStr + ":" + prevMStr;
        if (showSec) {
            drawSmoothDigit(c, hm, prevHm, w * 0.45f, h * 0.49f, pMono, Math.max(minChangeUp, hrChangeUp), nowUp, h * 0.04f);
            pMono.setTextSize(h * 0.12f);
            pMono.setColor(hudCol);
            c.drawText(sStr, w * 0.77f, h * 0.49f, pMono);
            pFill.setColor(aCol(hudCol, 50));
            c.drawRect(w * 0.08f, h * 0.56f, w * 0.92f, h * 0.565f, pFill);
            pFill.setColor(hudCol);
            c.drawRect(w * 0.08f, h * 0.56f, w * (0.08f + 0.84f * secProg), h * 0.565f, pFill);
        } else {
            drawSmoothDigit(c, hm, prevHm, w * 0.50f, h * 0.49f, pMono, Math.max(minChangeUp, hrChangeUp), nowUp, h * 0.04f);
            pFill.setColor(aCol(hudCol, 50));
            c.drawRect(w * 0.08f, h * 0.56f, w * 0.92f, h * 0.565f, pFill);
        }

        int n = 0;
        if (wBat) { tmpFracs[n] = smoothBat / 100f; tmpCols[n] = bCol(0xFF00E676, 0xFF991B1B, nb); tmpLbls[n] = "БАТ " + Math.round(smoothBat) + "%"; n++; }
        if (wRam) { tmpFracs[n] = smoothRamPct / 100f; tmpCols[n] = hudCol; tmpLbls[n] = "ОЗУ " + Math.round(smoothRamPct) + "%"; n++; }
        if (wWifi) { tmpFracs[n] = smoothWifiPct / 100f; tmpCols[n] = bCol(0xFFFFB300, 0xFF991B1B, nb); tmpLbls[n] = "СЕТЬ " + Math.round(smoothWifiPct) + "%"; n++; }
        if (wLight) { tmpFracs[n] = lightLux >= 0f ? Math.min(1f, lightLux / 1000f) : 0f; tmpCols[n] = bCol(0xFFFFD60A, 0xFFB91C1C, nb); tmpLbls[n] = lightLux >= 0f ? ("СВЕТ " + Math.round(lightLux)) : "СВЕТ —"; n++; }
        if (wTemp) { tmpFracs[n] = Math.min(1f, batteryTempC / 50f); tmpCols[n] = bCol(0xFFFF3D57, 0xFFDC2626, nb); tmpLbls[n] = "ТЕМП " + Math.round(batteryTempC) + "°C"; n++; }
        if (wDay && n < 6) {
            int mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
            tmpFracs[n] = mins / 1440f; tmpCols[n] = bCol(0xFFBF5AF2, 0xFF7F1D1D, nb); tmpLbls[n] = "ДЕНЬ " + Math.round((mins / 1440f) * 100f) + "%"; n++;
        }

        if (n > 0) {
            float totalW = w * 0.84f, bgap = w * 0.022f;
            float bw = (totalW - bgap * (n - 1)) / n;
            float bx0 = w * 0.08f;
            for (int i = 0; i < n; i++) {
                drawTinyBar(c, bx0 + i * (bw + bgap), h * 0.70f, bw, h * 0.045f, tmpFracs[i], tmpCols[i], tmpLbls[i], nb);
            }
        }
    }

    // ---- 11. Aurora Glass ----
    private void drawAuroraGlass(Canvas c, int w, int h, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF060A18, 0xFF030000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        double t = (nowUp - startUptime) / 4200.0;
        if (nb < 0.98f) {
            int dayA = Math.round((1f - nb) * 255f);
            pBitmap.setAlpha(dayA);
            if (aurora1 != null) {
                float x1 = (float) (Math.sin(t) * w * 0.22);
                float y1 = (float) (Math.cos(t * 0.7) * h * 0.15);
                srcR.set(0, 0, aurora1.getWidth(), aurora1.getHeight());
                dstR.set((int) (x1 - w * 0.1f), (int) (y1 - h * 0.15f), (int) (x1 + w * 0.95f), (int) (y1 + h * 0.95f));
                c.drawBitmap(aurora1, srcR, dstR, pBitmap);
            }
            if (aurora2 != null) {
                float x2 = (float) (Math.cos(t * 0.8) * w * 0.24);
                float y2 = (float) (Math.sin(t * 0.6) * h * 0.16);
                srcR.set(0, 0, aurora2.getWidth(), aurora2.getHeight());
                dstR.set((int) (x2 + w * 0.08f), (int) (y2 - h * 0.05f), (int) (x2 + w * 1.1f), (int) (y2 + h * 1.05f));
                c.drawBitmap(aurora2, srcR, dstR, pBitmap);
            }
        }
        if (nb > 0.02f && auroraNight != null) {
            pBitmap.setAlpha(Math.round(nb * 255f));
            float x1 = (float) (Math.sin(t * 0.5) * w * 0.18);
            srcR.set(0, 0, auroraNight.getWidth(), auroraNight.getHeight());
            dstR.set((int) (x1 - w * 0.05f), (int) (-h * 0.1f), (int) (x1 + w * 1.05f), (int) (h * 1.05f));
            c.drawBitmap(auroraNight, srcR, dstR, pBitmap);
        }
        pBitmap.setAlpha(255);

        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(h * 0.048f);
        pText.setColor(bCol(0xCCF8FAFC, 0xFF7F1D1D, nb));
        c.drawText(wDay ? appendSep(dateUpper, weekBadge) : dateUpper, w * 0.5f, h * 0.20f, pText);

        pTextThin.setTextAlign(Paint.Align.CENTER);
        pTextThin.setTextSize(h * 0.36f);
        pTextThin.setColor(bCol(0xFFF8FAFC, 0xFFCC1F1F, nb));
        String hm = hStr + ":" + mStr;
        String prevHm = prevHStr + ":" + prevMStr;
        if (showSec) {
            float hmW = pTextThin.measureText(hm);
            drawSmoothDigit(c, hm, prevHm, w * 0.5f - h * 0.06f, h * 0.56f, pTextThin, Math.max(minChangeUp, hrChangeUp), nowUp, h * 0.04f);
            pText.setTextAlign(Paint.Align.LEFT);
            pText.setTextSize(h * 0.095f);
            pText.setColor(bCol(0xBBF8FAFC, 0xFF991B1B, nb));
            c.drawText(":" + sStr, w * 0.5f - h * 0.06f + hmW * 0.5f + h * 0.01f, h * 0.55f, pText);
        } else {
            drawSmoothDigit(c, hm, prevHm, w * 0.5f, h * 0.56f, pTextThin, Math.max(minChangeUp, hrChangeUp), nowUp, h * 0.04f);
        }

        int n = 0;
        if (wBat && n < 6) { tmpLbls[n] = "БАТАРЕЯ"; tmpVals[n] = Math.round(smoothBat) + "%"; n++; }
        if (wTemp && n < 6) { tmpLbls[n] = "ТЕМП."; tmpVals[n] = tempText(); n++; }
        if (wRam && n < 6) { tmpLbls[n] = "ОЗУ"; tmpVals[n] = ramFreeMb + " МБ"; n++; }
        if (wWifi && n < 6) { tmpLbls[n] = "СЕТЬ"; tmpVals[n] = wifiLabel; n++; }
        if (wLight && n < 6) { tmpLbls[n] = "СВЕТ"; tmpVals[n] = luxText(); n++; }
        if (wAlarm && n < 6) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            tmpLbls[n] = "БУДИЛЬНИК";
            tmpVals[n] = alOn ? two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "Выкл";
            n++;
        }
        if (n > 0) {
            float maxArea = w * 0.88f, gap = w * 0.018f;
            float pw = Math.min(w * 0.19f, (maxArea - gap * (n - 1)) / n);
            float px0 = (w - (n * pw + (n - 1) * gap)) * 0.5f, py = h * 0.72f, ph = h * 0.15f;
            for (int i = 0; i < n; i++) {
                float x = px0 + i * (pw + gap);
                rf.set(x, py, x + pw, py + ph);
                pFill.setColor(bCol(0x22FFFFFF, 0x227F1D1D, nb));
                c.drawRoundRect(rf, ph * 0.32f, ph * 0.32f, pFill);
                pStroke.setStrokeWidth(1.2f);
                pStroke.setColor(bCol(0x40FFFFFF, 0x44991B1B, nb));
                c.drawRoundRect(rf, ph * 0.32f, ph * 0.32f, pStroke);
                float maxPillW = pw * 0.84f;
                pText.setTextAlign(Paint.Align.CENTER);
                pText.setTextSize(fitTextSize(pText, tmpLbls[i], ph * 0.22f, maxPillW, 8f));
                pText.setColor(bCol(0xBBF8FAFC, 0xFF7F1D1D, nb));
                c.drawText(tmpLbls[i], x + pw * 0.5f, py + ph * 0.36f, pText);
                pTextBold.setTextAlign(Paint.Align.CENTER);
                pTextBold.setTextSize(fitTextSize(pTextBold, tmpVals[i], n >= 5 ? ph * 0.24f : ph * 0.30f, maxPillW, 9f));
                pTextBold.setColor(bCol(0xFFF8FAFC, 0xFFCC1F1F, nb));
                c.drawText(tmpVals[i], x + pw * 0.5f, py + ph * 0.76f, pTextBold);
            }
        }
        if (wOta) {
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setTextSize(h * 0.028f);
            pText.setColor(bCol(0x88F8FAFC, 0xFF551111, nb));
            c.drawText(otaBadge, w * 0.5f, h * 0.93f, pText);
        }
    }

    // ---- 12. Night Ember ----
    private void drawNightEmber(Canvas c, int w, int h, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(0xFF040000);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        double t = (nowUp - startUptime) / 60000.0;
        float dx = (float) Math.sin(t) * w * 0.012f;
        float dy = (float) Math.cos(t * 0.7) * h * 0.015f;

        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(h * 0.042f);
        pText.setColor(0xFF6B1414);
        c.drawText(wDay ? appendSep(dateUpper, weekBadge) : dateUpper, w * 0.5f + dx, h * 0.24f + dy, pText);

        pTextThin.setTextSize(h * 0.42f);
        float cAlpha = computeColonAlpha(prefs);
        float midX = w * 0.5f + dx;
        float midY = h * 0.62f + dy;
        float gapHalf = h * 0.055f;
        pTextThin.setColor(0xFFDC2626);
        pTextThin.setTextAlign(Paint.Align.RIGHT);
        drawSmoothDigit(c, hStr, prevHStr, midX - gapHalf, midY, pTextThin, hrChangeUp, nowUp, h * 0.04f);
        pTextThin.setTextAlign(Paint.Align.LEFT);
        drawSmoothDigit(c, mStr, prevMStr, midX + gapHalf, midY, pTextThin, minChangeUp, nowUp, h * 0.04f);
        pTextThin.setTextAlign(Paint.Align.CENTER);
        pTextThin.setColor(aCol(0xFFDC2626, Math.round(255 * cAlpha)));
        c.drawText(":", midX, midY - h * 0.025f, pTextThin);

        if (showSec) {
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setTextSize(h * 0.046f);
            pText.setColor(0xFF8A1B1B);
            c.drawText(sStr, midX, h * 0.72f + dy, pText);
        }

        pText.setTextSize(h * 0.036f);
        pText.setColor(0xFF7F1D1D);
        if (wAlarm) {
            drawAlarmLine(c, w * 0.07f, h * 0.89f, h * 0.036f, 0xFF7F1D1D, Paint.Align.LEFT, prefs, true);
        }
        String bCenter = "";
        if (wBat) bCenter = appendSep(bCenter, Math.round(smoothBat) + "%");
        if (wTemp) bCenter = appendSep(bCenter, tempText());
        if (wRam) bCenter = appendSep(bCenter, ramFreeMb + " МБ");
        if (bCenter.length() > 0) {
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setColor(0xFF7F1D1D);
            c.drawText(bCenter, w * 0.5f, h * 0.89f, pText);
        }
        String bRight = "";
        if (wWifi) bRight = appendSep(bRight, wifiPct > 0 ? "Сеть" : "—");
        if (wLight) bRight = appendSep(bRight, luxText());
        if (wOta) bRight = appendSep(bRight, otaBadge);
        if (bRight.length() > 0) {
            pText.setTextAlign(Paint.Align.RIGHT);
            pText.setColor(0xFF7F1D1D);
            c.drawText(bRight, w * 0.93f, h * 0.89f, pText);
        }
    }

    // ---- 13. Минимал Типографика (ID 12) ----
    private void drawMinimalTypo(Canvas c, int w, int h, float secProg, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF0A0A0D, 0xFF020000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(h * 0.036f);
        pText.setColor(bCol(0xFF71717A, 0xFF6B1414, nb));
        String top = wDay ? appendSep(dateUpper, dayProgressText()) : dateUpper;
        c.drawText(top, w * 0.5f, h * 0.12f, pText);

        pTextThin.setTextAlign(Paint.Align.CENTER);
        pTextThin.setTextSize(h * 0.39f);
        pTextThin.setColor(bCol(0xFFFAFAFA, 0xFFB91C1C, nb));
        drawSmoothDigit(c, hStr, prevHStr, w * 0.5f, h * 0.48f, pTextThin, hrChangeUp, nowUp, h * 0.045f);
        pTextThin.setColor(bCol(accent, 0xFFDC2626, nb));
        drawSmoothDigit(c, mStr, prevMStr, w * 0.5f, h * 0.80f, pTextThin, minChangeUp, nowUp, h * 0.045f);

        if (showSec) {
            float barW = w * 0.34f;
            pFill.setColor(bCol(0xFF27272A, 0xFF240707, nb));
            c.drawRect(w * 0.5f - barW * 0.5f, h * 0.86f, w * 0.5f + barW * 0.5f, h * 0.866f, pFill);
            pFill.setColor(bCol(accent, 0xFF991B1B, nb));
            c.drawRect(w * 0.5f - barW * 0.5f, h * 0.86f, w * 0.5f - barW * 0.5f + barW * secProg, h * 0.866f, pFill);
        }

        int mCol = bCol(0xFF71717A, 0xFF7F1D1D, nb);
        pText.setTextSize(h * 0.032f);
        pText.setColor(mCol);
        String bl = "";
        if (wBat) bl = appendSep(bl, Math.round(smoothBat) + "%");
        if (wTemp) bl = appendSep(bl, tempText());
        if (wRam) bl = appendSep(bl, ramFreeMb + " МБ");
        if (bl.length() > 0) { pText.setTextAlign(Paint.Align.LEFT); c.drawText(bl, w * 0.06f, h * 0.935f, pText); }
        String br = "";
        if (wWifi) br = appendSep(br, wifiLabel);
        if (wLight) br = appendSep(br, luxText());
        if (wOta) br = appendSep(br, otaBadge);
        if (br.length() > 0) { pText.setTextAlign(Paint.Align.RIGHT); c.drawText(br, w * 0.94f, h * 0.935f, pText); }
        if (wAlarm) drawAlarmLine(c, w * 0.94f, h * 0.12f, h * 0.034f, bCol(accent, 0xFFDC2626, nb), Paint.Align.RIGHT, prefs, true);
    }

    // ---- 14. Баухаус Геометрия (ID 13) ----
    private void drawBauhausGeo(Canvas c, int w, int h, float hrS, float minS, float secS, int accent, float nb, SharedPreferences prefs) {
        c.drawColor(bCol(0xFFF3EFE6, 0xFF040000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cx = w * 0.5f, cy = h * 0.5f, r = h * 0.43f;
        pFill.setColor(bCol(0xFFFFFFFF, 0xFF0D0202, nb));
        c.drawCircle(cx, cy, r, pFill);
        pStroke.setStrokeWidth(4f);
        pStroke.setColor(bCol(0xFF18181B, 0xFF450A0A, nb));
        c.drawCircle(cx, cy, r, pStroke);

        // Iconic Bauhaus geometric blocks at 12 / 3 / 6 / 9
        pFill.setColor(bCol(0xFFE11D48, 0xFF991B1B, nb));
        c.drawCircle(cx, cy - r * 0.72f, r * 0.085f, pFill);
        pFill.setColor(bCol(0xFF2563EB, 0xFF7F1D1D, nb));
        c.drawRect(cx + r * 0.63f, cy - r * 0.08f, cx + r * 0.80f, cy + r * 0.08f, pFill);
        pFill.setColor(bCol(0xFFFACC15, 0xFFB91C1C, nb));
        c.drawCircle(cx, cy + r * 0.72f, r * 0.085f, pFill);
        pFill.setColor(bCol(0xFF18181B, 0xFF551111, nb));
        c.drawRect(cx - r * 0.80f, cy - r * 0.08f, cx - r * 0.63f, cy + r * 0.08f, pFill);

        int ink = bCol(0xFF18181B, 0xFF991B1B, nb);
        int sub = bCol(0xFF52525B, 0xFF7F1D1D, nb);
        pTextBold.setTextSize(h * 0.036f);
        pTextBold.setColor(ink);
        pTextBold.setTextAlign(Paint.Align.LEFT);
        c.drawText(dateShort, w * 0.05f, h * 0.18f, pTextBold);
        pText.setTextSize(h * 0.034f);
        pText.setColor(sub);
        if (wAlarm) drawAlarmLine(c, w * 0.05f, h * 0.50f, h * 0.036f, bCol(0xFFE11D48, 0xFFDC2626, nb), Paint.Align.LEFT, prefs, true);
        if (wLight) c.drawText(luxText(), w * 0.05f, h * 0.74f, pText);
        if (wOta) c.drawText(otaBadge, w * 0.05f, h * 0.88f, pText);

        pText.setTextAlign(Paint.Align.RIGHT);
        if (wBat) c.drawText("БАТ " + Math.round(smoothBat) + "%", w * 0.95f, h * 0.18f, pText);
        if (wTemp) c.drawText(tempText(), w * 0.95f, h * 0.34f, pText);
        if (wRam) c.drawText("ОЗУ " + ramFreeMb + " МБ", w * 0.95f, h * 0.50f, pText);
        if (wWifi) c.drawText(wifiLabel, w * 0.95f, h * 0.84f, pText);

        drawAnalogHands(c, cx, cy, r, hrS, minS, secS,
                bCol(0xFF18181B, 0xFFCC1F1F, nb),
                bCol(0xFF27272A, 0xFFAA1919, nb),
                bCol(0xFFE11D48, 0xFFDC2626, nb), showSec);
    }

    // ---- 15. Аналоговый Радар (ID 14) ----
    private void drawAnalogRadar(Canvas c, int w, int h, float hrS, float minS, float secS, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF040D0A, 0xFF020000, nb));
        int radCol = bCol(0xFF10B981, 0xFFDC2626, nb);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cx = w * 0.5f, cy = h * 0.5f, r = h * 0.43f;
        // Concentric radar rings
        pStroke.setStrokeWidth(1.4f);
        pStroke.setColor(aCol(radCol, 55));
        c.drawCircle(cx, cy, r, pStroke);
        c.drawCircle(cx, cy, r * 0.68f, pStroke);
        c.drawCircle(cx, cy, r * 0.36f, pStroke);
        c.drawLine(cx - r, cy, cx + r, cy, pStroke);
        c.drawLine(cx, cy - r, cx, cy + r, pStroke);

        // Soft sweeping radar wedge (zero alloc)
        float sweepAng = ((nowUp - startUptime) % 4000L) / 4000f * 360f - 90f;
        rf.set(cx - r, cy - r, cx + r, cy + r);
        pFill.setColor(aCol(radCol, nb > 0.5f ? 22 : 34));
        c.drawArc(rf, sweepAng - 46f, 46f, true, pFill);
        pFill.setColor(aCol(radCol, nb > 0.5f ? 42 : 68));
        c.drawArc(rf, sweepAng - 10f, 10f, true, pFill);

        drawTicks(c, cx, cy, r, radCol, aCol(radCol, 90), false);
        drawAnalogHands(c, cx, cy, r, hrS, minS, secS,
                bCol(0xFFD1FAE5, 0xFFCC1F1F, nb),
                radCol,
                bCol(0xFF34D399, 0xFF991B1B, nb), showSec);

        // Digital mini readout at bottom center
        pMono.setTextAlign(Paint.Align.CENTER);
        pMono.setTextSize(h * 0.048f);
        pMono.setColor(radCol);
        c.drawText(hStr + ":" + mStr, cx, cy + r * 0.54f, pMono);

        pMono.setTextSize(h * 0.032f);
        pMono.setColor(aCol(radCol, 195));
        pMono.setTextAlign(Paint.Align.LEFT);
        c.drawText(dateShort, w * 0.05f, h * 0.14f, pMono);
        if (wAlarm) drawAlarmLine(c, w * 0.05f, h * 0.50f, h * 0.034f, radCol, Paint.Align.LEFT, prefs, true);
        if (wLight) c.drawText("СВЕТ " + luxText(), w * 0.05f, h * 0.72f, pMono);
        if (wOta) c.drawText(otaBadge, w * 0.05f, h * 0.90f, pMono);

        pMono.setTextAlign(Paint.Align.RIGHT);
        if (wBat) c.drawText("БАТ " + Math.round(smoothBat) + "%", w * 0.95f, h * 0.14f, pMono);
        if (wTemp) c.drawText("ТЕМП " + tempText(), w * 0.95f, h * 0.32f, pMono);
        if (wRam) c.drawText("ОЗУ " + ramFreeMb + " МБ", w * 0.95f, h * 0.50f, pMono);
        if (wWifi) c.drawText(wifiLabel, w * 0.95f, h * 0.90f, pMono);
    }

    // ---- 16. Лунная Полночь (ID 15) ----
    private void drawLunarMidnight(Canvas c, int w, int h, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF070B1A, 0xFF020000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        // Gently twinkling pre-allocated stars
        double st = (nowUp - startUptime) / 1400.0;
        int starCol = bCol(0xFFE2E8F0, 0xFF7F1D1D, nb);
        for (int i = 0; i < STAR_X.length; i++) {
            float tw = 0.25f + 0.75f * (float) (0.5 + 0.5 * Math.sin(st + STAR_P[i]));
            pFill.setColor(aCol(starCol, Math.round(tw * (nb > 0.5f ? 90f : 190f))));
            c.drawCircle(STAR_X[i] * w, STAR_Y[i] * h, STAR_R[i], pFill);
        }

        // Clean crescent moon on the left
        float mx = w * 0.20f, my = h * 0.44f, mr = h * 0.17f;
        pFill.setColor(aCol(bCol(0xFFFEF3C7, 0xFF991B1B, nb), nb > 0.5f ? 35 : 42));
        c.drawCircle(mx, my, mr * 1.45f, pFill);
        pFill.setColor(bCol(0xFFFEF3C7, 0xFFB91C1C, nb));
        c.drawCircle(mx, my, mr, pFill);
        pFill.setColor(bCol(0xFF070B1A, 0xFF020000, nb));
        c.drawCircle(mx + mr * 0.38f, my - mr * 0.15f, mr * 0.88f, pFill);

        // Crisp serif time on the right
        pSerif.setTextAlign(Paint.Align.LEFT);
        pSerif.setTextSize(h * 0.30f);
        pSerif.setColor(bCol(0xFFF8FAFC, 0xFFCC1F1F, nb));
        drawSmoothDigit(c, hStr + ":" + mStr, prevHStr + ":" + prevMStr, w * 0.39f, h * 0.54f, pSerif, Math.max(minChangeUp, hrChangeUp), nowUp, h * 0.04f);

        pText.setTextAlign(Paint.Align.LEFT);
        pText.setTextSize(h * 0.042f);
        pText.setColor(bCol(0xFF94A3B8, 0xFF7F1D1D, nb));
        c.drawText(wDay ? appendSep(dateUpper, weekBadge) : dateUpper, w * 0.39f, h * 0.26f, pText);
        if (showSec) {
            pText.setColor(bCol(0xFFFDE68A, 0xFF991B1B, nb));
            c.drawText(sStr + " сек", w * 0.39f, h * 0.65f, pText);
        }

        int bot = bCol(0xFF64748B, 0xFF6B1414, nb);
        pText.setTextSize(h * 0.034f);
        pText.setColor(bot);
        if (wAlarm) drawAlarmLine(c, w * 0.06f, h * 0.89f, h * 0.034f, bCol(0xFFFDE68A, 0xFFDC2626, nb), Paint.Align.LEFT, prefs, true);
        String mid = "";
        if (wBat) mid = appendSep(mid, Math.round(smoothBat) + "%");
        if (wRam) mid = appendSep(mid, ramFreeMb + " МБ");
        if (mid.length() > 0) { pText.setTextAlign(Paint.Align.CENTER); pText.setColor(bot); c.drawText(mid, w * 0.5f, h * 0.89f, pText); }
        String rt = "";
        if (wWifi) rt = appendSep(rt, wifiLabel);
        if (wOta) rt = appendSep(rt, otaBadge);
        if (rt.length() > 0) { pText.setTextAlign(Paint.Align.RIGHT); pText.setColor(bot); c.drawText(rt, w * 0.94f, h * 0.89f, pText); }
    }

    // ---- 17. Станция Киото (ID 16) ----
    private void drawKyotoStation(Canvas c, int w, int h, float secProg, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF14110F, 0xFF030000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        int vermilion = bCol(0xFFDC2626, 0xFF991B1B, nb);
        int paper = bCol(0xFFF5EFE6, 0xFFCC1F1F, nb);
        int muted = bCol(0xFFA8A29E, 0xFF7F1D1D, nb);

        // Signature vertical vermilion marker bar
        pFill.setColor(vermilion);
        c.drawRect(w * 0.08f, h * 0.16f, w * 0.095f, h * 0.82f, pFill);

        pTextBold.setTextAlign(Paint.Align.LEFT);
        pTextBold.setTextSize(h * 0.044f);
        pTextBold.setColor(vermilion);
        c.drawText(dateUpper, w * 0.13f, h * 0.22f, pTextBold);

        pTextBold.setTextSize(h * 0.44f);
        pTextBold.setColor(paper);
        drawSmoothDigit(c, hStr + ":" + mStr, prevHStr + ":" + prevMStr, w * 0.125f, h * 0.66f, pTextBold, Math.max(minChangeUp, hrChangeUp), nowUp, h * 0.05f);

        if (showSec) {
            pFill.setColor(bCol(0xFF292524, 0xFF240707, nb));
            c.drawRect(w * 0.13f, h * 0.74f, w * 0.88f, h * 0.752f, pFill);
            pFill.setColor(vermilion);
            c.drawRect(w * 0.13f, h * 0.74f, w * (0.13f + 0.75f * secProg), h * 0.752f, pFill);
        }

        pText.setTextSize(h * 0.036f);
        pText.setColor(muted);
        String bl = "";
        if (wBat) bl = appendSep(bl, "ЗАРЯД " + Math.round(smoothBat) + "%");
        if (wTemp) bl = appendSep(bl, tempText());
        if (wRam) bl = appendSep(bl, "ОЗУ " + ramFreeMb + " МБ");
        if (bl.length() > 0) { pText.setTextAlign(Paint.Align.LEFT); c.drawText(bl, w * 0.13f, h * 0.84f, pText); }
        String br = "";
        if (wWifi) br = appendSep(br, wifiLabel);
        if (wOta) br = appendSep(br, otaBadge);
        if (br.length() > 0) { pText.setTextAlign(Paint.Align.RIGHT); c.drawText(br, w * 0.88f, h * 0.84f, pText); }
        if (wAlarm) drawAlarmLine(c, w * 0.88f, h * 0.22f, h * 0.040f, paper, Paint.Align.RIGHT, prefs, true);
    }

    // ---- 18. Неон Трубка (ID 17) ----
    private void drawNeonTube(Canvas c, int w, int h, float secProg, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF06060C, 0xFF020000, nb));
        int glowCol = bCol(accent, 0xFFDC2626, nb);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        // Layered rounded neon frame (zero blur allocation!)
        rf.set(w * 0.05f, h * 0.10f, w * 0.95f, h * 0.90f);
        pStroke.setStrokeWidth(10f);
        pStroke.setColor(aCol(glowCol, 28));
        c.drawRoundRect(rf, 28f, 28f, pStroke);
        pStroke.setStrokeWidth(4f);
        pStroke.setColor(aCol(glowCol, 72));
        c.drawRoundRect(rf, 28f, 28f, pStroke);
        pStroke.setStrokeWidth(1.8f);
        pStroke.setColor(glowCol);
        c.drawRoundRect(rf, 28f, 28f, pStroke);

        float cAlpha = computeColonAlpha(prefs);
        float cy = h * 0.59f;
        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(h * 0.42f);

        // Outer neon halo pass + crisp bright core
        pTextBold.setColor(aCol(glowCol, 65));
        c.drawText(hStr, w * 0.30f, cy + 2f, pTextBold);
        c.drawText(mStr, w * 0.70f, cy + 2f, pTextBold);
        pTextBold.setColor(bCol(0xFFFFFFFF, 0xFFFFB4B4, nb));
        drawSmoothDigit(c, hStr, prevHStr, w * 0.30f, cy, pTextBold, hrChangeUp, nowUp, h * 0.05f);
        drawSmoothDigit(c, mStr, prevMStr, w * 0.70f, cy, pTextBold, minChangeUp, nowUp, h * 0.05f);
        pTextBold.setColor(aCol(glowCol, Math.round(255 * cAlpha)));
        c.drawText(":", w * 0.50f, cy - h * 0.025f, pTextBold);

        if (showSec) {
            pFill.setColor(aCol(glowCol, 45));
            c.drawRect(w * 0.14f, h * 0.73f, w * 0.86f, h * 0.742f, pFill);
            pFill.setColor(glowCol);
            c.drawRect(w * 0.14f, h * 0.73f, w * (0.14f + 0.72f * secProg), h * 0.742f, pFill);
        }

        pMono.setTextSize(h * 0.034f);
        pMono.setColor(aCol(glowCol, 195));
        pMono.setTextAlign(Paint.Align.LEFT);
        c.drawText(dateUpper, w * 0.09f, h * 0.19f, pMono);
        if (wAlarm) drawAlarmLine(c, w * 0.91f, h * 0.19f, h * 0.034f, glowCol, Paint.Align.RIGHT, prefs, true);

        String foot = "";
        if (wBat) foot = appendSep(foot, "БАТ " + Math.round(smoothBat) + "%");
        if (wRam) foot = appendSep(foot, "ОЗУ " + ramFreeMb + " МБ");
        if (wWifi) foot = appendSep(foot, wifiLabel);
        if (wOta) foot = appendSep(foot, otaBadge);
        if (foot.length() > 0) {
            pMono.setTextAlign(Paint.Align.CENTER);
            pMono.setTextSize(fitTextSize(pMono, foot, h * 0.032f, w * 0.76f, h * 0.022f));
            c.drawText(foot, w * 0.5f, h * 0.84f, pMono);
        }
    }

    // ---- 19. Авиационный Прибор (ID 18) ----
    private void drawAviationDial(Canvas c, int w, int h, float hrS, float minS, float secS, int accent, float nb, SharedPreferences prefs) {
        c.drawColor(bCol(0xFF0A0F14, 0xFF020000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, true);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cx = w * 0.5f, cy = h * 0.50f, r = h * 0.42f;
        int bezel = bCol(0xFF334155, 0xFF330C0C, nb);
        int lum = bCol(0xFFBEF264, 0xFFCC1F1F, nb);

        // Cockpit bezel & dial
        pFill.setColor(bCol(0xFF0F172A, 0xFF090101, nb));
        c.drawCircle(cx, cy, r, pFill);
        pStroke.setStrokeWidth(6f);
        pStroke.setColor(bezel);
        c.drawCircle(cx, cy, r, pStroke);

        // Horizon pitch ticks
        pStroke.setStrokeWidth(1.5f);
        pStroke.setColor(aCol(bCol(0xFF38BDF8, 0xFF7F1D1D, nb), 90));
        c.drawLine(cx - r * 0.5f, cy, cx + r * 0.5f, cy, pStroke);
        c.drawLine(cx - r * 0.25f, cy - r * 0.16f, cx + r * 0.25f, cy - r * 0.16f, pStroke);
        c.drawLine(cx - r * 0.25f, cy + r * 0.16f, cx + r * 0.25f, cy + r * 0.16f, pStroke);

        drawTicks(c, cx, cy, r, lum, bCol(0xFF475569, 0xFF450A0A, nb), false);

        // Cardinal compass labels
        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(r * 0.16f);
        pTextBold.setColor(lum);
        c.drawText("12", cx, cy - r * 0.68f, pTextBold);
        c.drawText("6", cx, cy + r * 0.78f, pTextBold);
        c.drawText("3", cx + r * 0.72f, cy + r * 0.06f, pTextBold);
        c.drawText("9", cx - r * 0.72f, cy + r * 0.06f, pTextBold);

        drawAnalogHands(c, cx, cy, r, hrS, minS, secS, lum, lum, bCol(0xFFF97316, 0xFF991B1B, nb), showSec);

        // Avionics corner badges
        int txtCol = bCol(0xFF94A3B8, 0xFF7F1D1D, nb);
        pMono.setTextSize(h * 0.032f);
        pMono.setColor(txtCol);
        pMono.setTextAlign(Paint.Align.LEFT);
        c.drawText(dateShort, w * 0.05f, h * 0.16f, pMono);
        if (wAlarm) drawAlarmLine(c, w * 0.05f, h * 0.50f, h * 0.034f, bCol(0xFFF97316, 0xFFDC2626, nb), Paint.Align.LEFT, prefs, true);
        if (wOta) c.drawText(otaBadge, w * 0.05f, h * 0.88f, pMono);

        pMono.setTextAlign(Paint.Align.RIGHT);
        if (wBat) c.drawText("БАТ " + Math.round(smoothBat) + "%", w * 0.95f, h * 0.16f, pMono);
        if (wTemp) c.drawText("ТЕМП " + tempText(), w * 0.95f, h * 0.34f, pMono);
        if (wRam) c.drawText("ОЗУ " + ramFreeMb + " МБ", w * 0.95f, h * 0.52f, pMono);
        if (wWifi) c.drawText(wifiLabel, w * 0.95f, h * 0.88f, pMono);
    }

    // ---- 20. Стекло Градиент (ID 19) ----
    private void drawGlassGradient(Canvas c, int w, int h, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF0A0C16, 0xFF030000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        double t = (nowUp - startUptime) / 4800.0;
        if (nb < 0.98f) {
            pBitmap.setAlpha(Math.round((1f - nb) * 255f));
            if (orbWarm != null) {
                float x1 = (float) (Math.sin(t) * w * 0.18);
                srcR.set(0, 0, orbWarm.getWidth(), orbWarm.getHeight());
                dstR.set((int) (x1 - w * 0.05f), (int) (-h * 0.1f), (int) (x1 + w * 0.78f), (int) (h * 0.95f));
                c.drawBitmap(orbWarm, srcR, dstR, pBitmap);
            }
            if (orbCool != null) {
                float x2 = (float) (Math.cos(t * 0.8) * w * 0.18);
                srcR.set(0, 0, orbCool.getWidth(), orbCool.getHeight());
                dstR.set((int) (x2 + w * 0.25f), (int) (h * 0.05f), (int) (x2 + w * 1.08f), (int) (h * 1.1f));
                c.drawBitmap(orbCool, srcR, dstR, pBitmap);
            }
        }
        pBitmap.setAlpha(255);

        // Floating visionOS glass card
        rf.set(w * 0.12f, h * 0.16f, w * 0.88f, h * 0.84f);
        pFill.setColor(bCol(0x28FFFFFF, 0x227F1D1D, nb));
        c.drawRoundRect(rf, 36f, 36f, pFill);
        pStroke.setStrokeWidth(1.5f);
        pStroke.setColor(bCol(0x55FFFFFF, 0x55991B1B, nb));
        c.drawRoundRect(rf, 36f, 36f, pStroke);

        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(h * 0.044f);
        pText.setColor(bCol(0xDCF8FAFC, 0xFF991B1B, nb));
        c.drawText(dateUpper, w * 0.5f, h * 0.29f, pText);

        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(h * 0.34f);
        pTextBold.setColor(bCol(0xFFFFFFFF, 0xFFCC1F1F, nb));
        drawSmoothDigit(c, hStr + ":" + mStr, prevHStr + ":" + prevMStr, w * 0.5f, h * 0.62f, pTextBold, Math.max(minChangeUp, hrChangeUp), nowUp, h * 0.045f);
        if (showSec) {
            pText.setTextSize(h * 0.044f);
            pText.setColor(bCol(0xBBFFFFFF, 0xFF7F1D1D, nb));
            c.drawText(sStr + " сек", w * 0.5f, h * 0.72f, pText);
        }

        String row = "";
        if (wBat) row = appendSep(row, "БАТ " + Math.round(smoothBat) + "%");
        if (wRam) row = appendSep(row, "ОЗУ " + ramFreeMb + " МБ");
        if (wWifi) row = appendSep(row, wifiLabel);
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            row = appendSep(row, alOn ? ("БУД " + two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30))) : "БУД ВЫКЛ");
        }
        if (wOta) row = appendSep(row, otaBadge);
        if (row.length() > 0) {
            pText.setTextSize(fitTextSize(pText, row, h * 0.032f, w * 0.70f, h * 0.022f));
            pText.setColor(bCol(0xCCF8FAFC, 0xFF7F1D1D, nb));
            c.drawText(row, w * 0.5f, h * 0.80f, pText);
        }
    }

    // ---- 21. Сканди Утро (ID 20) ----
    private void drawNordicMorning(Canvas c, int w, int h, float secProg, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF1A1D21, 0xFF030000, nb));
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wTemp = prefs.getBoolean(Prefs.KEY_W_TEMP, true);
        boolean wDay = prefs.getBoolean(Prefs.KEY_W_DAYPROG, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        // Left airy editorial time column
        pText.setTextAlign(Paint.Align.LEFT);
        pText.setTextSize(h * 0.044f);
        pText.setColor(bCol(0xFF9CA3AF, 0xFF7F1D1D, nb));
        c.drawText(dateUpper, w * 0.06f, h * 0.16f, pText);

        pTextBold.setTextAlign(Paint.Align.LEFT);
        pTextBold.setTextSize(h * 0.40f);
        pTextBold.setColor(bCol(0xFFF3F4F6, 0xFFCC1F1F, nb));
        drawSmoothDigit(c, hStr, prevHStr, w * 0.055f, h * 0.50f, pTextBold, hrChangeUp, nowUp, h * 0.045f);
        pTextBold.setColor(bCol(0xFF6EE7B7, 0xFF991B1B, nb));
        drawSmoothDigit(c, mStr, prevMStr, w * 0.055f, h * 0.84f, pTextBold, minChangeUp, nowUp, h * 0.045f);

        if (showSec) {
            pFill.setColor(bCol(0xFF2B3138, 0xFF240707, nb));
            c.drawRect(w * 0.06f, h * 0.90f, w * 0.45f, h * 0.912f, pFill);
            pFill.setColor(bCol(0xFF6EE7B7, 0xFF991B1B, nb));
            c.drawRect(w * 0.06f, h * 0.90f, w * (0.06f + 0.39f * secProg), h * 0.912f, pFill);
        }

        // Right calm vertical tinted status cards
        int n = 0;
        if (wBat) { tmpLbls[n] = "БАТАРЕЯ"; tmpVals[n] = Math.round(smoothBat) + "%"; tmpCols[n] = bCol(0xFF23302B, 0xFF1A0404, nb); tmpFgs[n] = bCol(0xFF6EE7B7, 0xFFCC1F1F, nb); n++; }
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            tmpLbls[n] = "БУДИЛЬНИК"; tmpVals[n] = alOn ? two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "Выкл";
            tmpCols[n] = bCol(0xFF2F2820, 0xFF1E0505, nb); tmpFgs[n] = bCol(0xFFFCD34D, 0xFFDC2626, nb); n++;
        }
        if (wRam) { tmpLbls[n] = "ПАМЯТЬ"; tmpVals[n] = ramFreeMb + " МБ"; tmpCols[n] = bCol(0xFF222834, 0xFF180404, nb); tmpFgs[n] = bCol(0xFF93C5FD, 0xFFB91C1C, nb); n++; }
        if (wWifi) { tmpLbls[n] = "СЕТЬ"; tmpVals[n] = wifiLabel; tmpCols[n] = bCol(0xFF282633, 0xFF1A0404, nb); tmpFgs[n] = bCol(0xFFC4B5FD, 0xFFB91C1C, nb); n++; }
        if (wTemp && n < 5) { tmpLbls[n] = "ТЕМП."; tmpVals[n] = tempText(); tmpCols[n] = bCol(0xFF332325, 0xFF1F0505, nb); tmpFgs[n] = bCol(0xFFFDA4AF, 0xFFB91C1C, nb); n++; }
        if (wDay && n < 5) { tmpLbls[n] = "НЕДЕЛЯ"; tmpVals[n] = weekBadge; tmpCols[n] = bCol(0xFF242B30, 0xFF170404, nb); tmpFgs[n] = bCol(0xFFE5E7EB, 0xFF991B1B, nb); n++; }

        if (n > 0) {
            float rx = w * 0.52f, rw = w * 0.42f, ry0 = h * 0.12f, rh = h * 0.78f, gap = h * 0.025f;
            float ch = (rh - gap * (n - 1)) / n;
            for (int i = 0; i < n; i++) {
                float y = ry0 + i * (ch + gap);
                rf.set(rx, y, rx + rw, y + ch);
                pFill.setColor(tmpCols[i]);
                c.drawRoundRect(rf, 18f, 18f, pFill);
                pText.setTextAlign(Paint.Align.LEFT);
                pText.setTextSize(fitTextSize(pText, tmpLbls[i], Math.min(ch * 0.30f, 18f), rw * 0.42f, 10f));
                pText.setColor(bCol(0xFFCBD5E1, 0xFF7F1D1D, nb));
                c.drawText(tmpLbls[i], rx + 20f, y + ch * 0.60f, pText);
                pTextBold.setTextAlign(Paint.Align.RIGHT);
                pTextBold.setTextSize(fitTextSize(pTextBold, tmpVals[i], Math.min(ch * 0.40f, 24f), rw * 0.48f, 11f));
                pTextBold.setColor(tmpFgs[i]);
                c.drawText(tmpVals[i], rx + rw - 20f, y + ch * 0.63f, pTextBold);
            }
        }
    }

    // ---- 22. Винтаж Никси (ID 21) ----
    private void drawVintageNixie(Canvas c, int w, int h, int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(bCol(0xFF0A0604, 0xFF020000, nb));
        int tubeGlow = bCol(0xFFFF6B00, 0xFFDC2626, nb);
        int tubeCore = bCol(0xFFFFE0A3, 0xFFCC1F1F, nb);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        // 4 glass nixie capsules for HH MM (+ optional small SS)
        float count = showSec ? 5.2f : 4f;
        float gap = w * 0.022f;
        float tw = Math.min(w * 0.17f, (w * 0.86f - gap * 4) / count);
        float th = h * 0.56f;
        float startX = (w - (tw * 4 + gap * 3.5f)) * 0.5f;
        float ty = h * 0.22f;

        char[] digits = new char[]{hStr.charAt(0), hStr.charAt(1), mStr.charAt(0), mStr.charAt(1)};
        for (int i = 0; i < 4; i++) {
            float x = startX + i * (tw + gap) + (i >= 2 ? gap * 0.5f : 0f);
            rf.set(x, ty, x + tw, ty + th);
            pFill.setColor(bCol(0xFF1A0F08, 0xFF0F0202, nb));
            c.drawRoundRect(rf, tw * 0.26f, tw * 0.26f, pFill);
            pStroke.setStrokeWidth(2f);
            pStroke.setColor(bCol(0xFF4A2E1A, 0xFF3A0C0C, nb));
            c.drawRoundRect(rf, tw * 0.26f, tw * 0.26f, pStroke);

            // Subtle cathode mesh lines
            pStroke.setStrokeWidth(0.9f);
            pStroke.setColor(aCol(bCol(0xFFFF8C3A, 0xFF7F1D1D, nb), 26));
            for (int g = 1; g <= 5; g++) {
                float gy = ty + th * (g / 6f);
                c.drawLine(x + 8f, gy, x + tw - 8f, gy, pStroke);
            }

            // Warm nixie halo + bright filament digit
            String d = Character.toString(digits[i]);
            pTextBold.setTextAlign(Paint.Align.CENTER);
            pTextBold.setTextSize(th * 0.66f);
            pTextBold.setColor(aCol(tubeGlow, 90));
            c.drawText(d, x + tw * 0.5f, ty + th * 0.72f + 2f, pTextBold);
            pTextBold.setColor(tubeCore);
            c.drawText(d, x + tw * 0.5f, ty + th * 0.72f, pTextBold);
        }

        // Top & bottom warm brass metadata
        pText.setTextSize(h * 0.036f);
        pText.setColor(bCol(0xFFA87854, 0xFF7F1D1D, nb));
        pText.setTextAlign(Paint.Align.LEFT);
        c.drawText(dateUpper, w * 0.07f, h * 0.12f, pText);
        if (wAlarm) drawAlarmLine(c, w * 0.93f, h * 0.12f, h * 0.036f, tubeGlow, Paint.Align.RIGHT, prefs, true);

        if (showSec) {
            pMono.setTextAlign(Paint.Align.CENTER);
            pMono.setTextSize(h * 0.044f);
            pMono.setColor(tubeGlow);
            c.drawText(sStr + " сек", w * 0.5f, h * 0.855f, pMono);
        }
        pText.setTextSize(h * 0.033f);
        pText.setColor(bCol(0xFFA87854, 0xFF6B1414, nb));
        String bl = "";
        if (wBat) bl = appendSep(bl, "БАТ " + Math.round(smoothBat) + "%");
        if (wRam) bl = appendSep(bl, "ОЗУ " + ramFreeMb + " МБ");
        if (bl.length() > 0) { pText.setTextAlign(Paint.Align.LEFT); c.drawText(bl, w * 0.07f, h * 0.91f, pText); }
        String br = "";
        if (wWifi) br = appendSep(br, wifiLabel);
        if (wOta) br = appendSep(br, otaBadge);
        if (br.length() > 0) { pText.setTextAlign(Paint.Align.RIGHT); c.drawText(br, w * 0.93f, h * 0.91f, pText); }
    }

    // ---- Top-center Frosted-Glass Connection Status Pill (blinks softly when offline) ----
    // ---- Regional Weather Pill (ALL 62 watch faces, zero alloc, Day/Night smooth) ----
    private void drawWeatherPill(Canvas c, int w, int h, int faceId, int accent, float nb, SharedPreferences prefs) {
        boolean hasData = prefs.getBoolean(Prefs.KEY_WEATHER_HAS, false);
        String city = prefs.getString(Prefs.KEY_WEATHER_CITY, "Барнаул");
        if (city == null || city.length() == 0) city = "Барнаул";
        String txt;
        int code = prefs.getInt(Prefs.KEY_WEATHER_CODE, 0);
        if (hasData) {
            int t = Math.round(prefs.getFloat(Prefs.KEY_WEATHER_TEMP_C, 0f));
            String tStr = (t > 0 ? "+" : "") + t + "°C";
            String cond = prefs.getString(Prefs.KEY_WEATHER_LABEL, "");
            if (isStoreThumb) {
                txt = tStr + " · " + city;
            } else {
                txt = cond != null && cond.length() > 0 && !cond.equals("—")
                        ? (tStr + " · " + cond + " · " + city)
                        : (tStr + " · " + city);
            }
        } else {
            txt = city + " · —°C";
        }

        // Avoid face-specific top-center graphics (24 azimuth tape, 55 rangefinder patch)
        float cy = (faceId == 24 || faceId == 55) ? h * 0.942f : h * 0.058f;
        float ph = Math.max(16f, h * 0.062f);
        float iconS = ph * 0.62f;
        pTextBold.setTextAlign(Paint.Align.LEFT);
        float maxTxtW = w * 0.44f;
        float ts = fitTextSize(pTextBold, txt, ph * 0.48f, maxTxtW, ph * 0.34f);
        pTextBold.setTextSize(ts);
        float tw = pTextBold.measureText(txt);
        float pw = iconS + ph * 0.32f + tw + ph * 0.72f;
        float left = w * 0.5f - pw * 0.5f;
        float top = cy - ph * 0.5f;

        // Subtle frosted-glass capsule adapted smoothly to Day/Night
        rf.set(left, top, left + pw, top + ph);
        pFill.setColor(bCol(0x880B0F18, 0xAA0C0202, nb));
        c.drawRoundRect(rf, ph * 0.5f, ph * 0.5f, pFill);
        pStroke.setStrokeWidth(Math.max(1f, ph * 0.036f));
        pStroke.setColor(bCol(aCol(0xFFFFFFFF, 44), aCol(0xFFDC2626, 75), nb));
        c.drawRoundRect(rf, ph * 0.5f, ph * 0.5f, pStroke);

        float ix = left + ph * 0.36f + iconS * 0.5f;
        int iconCol = bCol(0xFFFDE68A, 0xFFCC4433, nb);
        int textCol = bCol(0xFFF8FAFC, 0xFFD96459, nb);
        drawWeatherIcon(c, ix, cy, iconS * 0.48f, code, hasData, iconCol, bCol(0xFFCBD5E1, 0xFF993322, nb));

        pTextBold.setColor(textCol);
        float textBase = cy + ts * 0.35f;
        c.drawText(txt, left + ph * 0.36f + iconS + ph * 0.24f, textBase, pTextBold);
    }

    private void drawWeatherIcon(Canvas c, float cx, float cy, float r, int code, boolean hasData, int sunCol, int cloudCol) {
        if (!hasData || code == 0 || code == 1) {
            pFill.setColor(sunCol);
            c.drawCircle(cx, cy, r * 0.58f, pFill);
            pStroke.setStrokeWidth(Math.max(1f, r * 0.16f));
            pStroke.setColor(sunCol);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                c.drawLine(cx + (float) Math.cos(a) * r * 0.78f, cy + (float) Math.sin(a) * r * 0.78f,
                        cx + (float) Math.cos(a) * r * 1.05f, cy + (float) Math.sin(a) * r * 1.05f, pStroke);
            }
            return;
        }
        // Simple crisp vector cloud
        pFill.setColor(cloudCol);
        c.drawCircle(cx - r * 0.32f, cy + r * 0.12f, r * 0.38f, pFill);
        c.drawCircle(cx + r * 0.05f, cy - r * 0.08f, r * 0.48f, pFill);
        c.drawCircle(cx + r * 0.42f, cy + r * 0.16f, r * 0.32f, pFill);
        rf.set(cx - r * 0.65f, cy + r * 0.10f, cx + r * 0.72f, cy + r * 0.50f);
        c.drawRoundRect(rf, r * 0.2f, r * 0.2f, pFill);
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95) {
            pStroke.setStrokeWidth(Math.max(1f, r * 0.16f));
            pStroke.setColor(bCol(0xFF60A5FA, 0xFF993322, nightBlend));
            c.drawLine(cx - r * 0.3f, cy + r * 0.62f, cx - r * 0.42f, cy + r * 0.92f, pStroke);
            c.drawLine(cx + r * 0.2f, cy + r * 0.62f, cx + r * 0.08f, cy + r * 0.92f, pStroke);
        } else if ((code >= 71 && code <= 77) || code == 85 || code == 86) {
            pFill.setColor(bCol(0xFFE2E8F0, 0xFFAA4433, nightBlend));
            c.drawCircle(cx - r * 0.28f, cy + r * 0.78f, r * 0.13f, pFill);
            c.drawCircle(cx + r * 0.22f, cy + r * 0.78f, r * 0.13f, pFill);
        }
    }

    private void drawConnectionOverlay(Canvas c, int w, int h, float nb, long nowUp) {
        boolean showWifiErr = !wifiConnected;
        boolean showSiteErr = sitePaired && !siteOnline;
        if (!showWifiErr && !showSiteErr) return;

        // Smooth 1.5s breathing/blink cycle so loss of connection is clearly visible yet calm
        double blinkPhase = (nowUp % 1500L) / 1500.0;
        float blink = 0.42f + 0.58f * (float) (0.5 + 0.5 * Math.cos(blinkPhase * Math.PI * 2.0));
        int baseCol = siteHealing ? 0xFFF59E0B : 0xFFEF4444;
        int iconCol = aCol(baseCol, Math.round((nb > 0.5f ? 210 : 255) * (0.55f + 0.45f * blink)));
        int txtCol = aCol(nb > 0.5f ? 0xFFFECACA : 0xFFF8FAFC, Math.round(180 + 75 * blink));
        int borderCol = aCol(baseCol, Math.round((nb > 0.5f ? 150 : 200) * blink));

        String label;
        if (siteHealing) label = "Переподкл.";
        else if (showWifiErr && showSiteErr) label = "Нет Wi-Fi и связи";
        else if (showWifiErr) label = "Нет Wi-Fi";
        else label = "Нет связи";

        float textSize = Math.max(13f, Math.min(16f, h * 0.030f));
        pTextBold.setTextSize(textSize);
        pTextBold.setTextAlign(Paint.Align.LEFT);
        float txtW = pTextBold.measureText(label);

        float iconsW = (showWifiErr && showSiteErr) ? 42f : 22f;
        float pillH = Math.max(30f, h * 0.062f);
        float pillW = iconsW + 10f + txtW + 30f;
        float cx = w * 0.5f;
        float cy = Math.max(pillH * 0.5f + 8f, h * 0.052f);
        float left = cx - pillW * 0.5f;
        float top = cy - pillH * 0.5f;
        float rad = pillH * 0.5f;

        // Soft outer glowing halo behind glass pill (subtle depth)
        rf.set(left - 5f, top - 4f, left + pillW + 5f, top + pillH + 5f);
        pFill.setColor(aCol(baseCol, Math.round((nb > 0.5f ? 42 : 62) * blink)));
        c.drawRoundRect(rf, rad + 5f, rad + 5f, pFill);

        // Dark translucent backdrop shadow
        rf.set(left - 1f, top + 2f, left + pillW + 1f, top + pillH + 3f);
        pFill.setColor(0x55000000);
        c.drawRoundRect(rf, rad, rad, pFill);

        // Frosted-glass capsule base
        rf.set(left, top, left + pillW, top + pillH);
        pFill.setColor(nb > 0.5f ? 0xD41B0505 : 0xCC0D1628);
        c.drawRoundRect(rf, rad, rad, pFill);

        // Upper glass sheen highlight band (gives crisp liquid-glass look on API 19!)
        c.save();
        c.clipRect(left + 2f, top + 1f, left + pillW - 2f, cy + 1f);
        rf.set(left + 1f, top + 1f, left + pillW - 1f, top + pillH - 1f);
        pFill.setColor(nb > 0.5f ? 0x18FFFFFF : 0x22FFFFFF);
        c.drawRoundRect(rf, rad, rad, pFill);
        c.restore();

        // Crisp glowing glass rim border
        rf.set(left, top, left + pillW, top + pillH);
        pStroke.setStrokeWidth(1.4f);
        pStroke.setColor(borderCol);
        c.drawRoundRect(rf, rad, rad, pStroke);

        // Icons on the left inside capsule
        float ix = left + 16f;
        if (showWifiErr && showSiteErr) {
            drawCrossedWifiIcon(c, ix + 8f, cy, 17f, iconCol);
            drawOfflinePhoneIcon(c, ix + 29f, cy, 15f, iconCol);
        } else if (showWifiErr) {
            drawCrossedWifiIcon(c, ix + 9f, cy, 18f, iconCol);
        } else {
            drawOfflinePhoneIcon(c, ix + 9f, cy, 16f, iconCol);
        }

        // Crisp status label
        pTextBold.setColor(txtCol);
        float baseline = cy + textSize * 0.35f;
        c.drawText(label, ix + iconsW + 8f, baseline, pTextBold);
    }

    private void drawCrossedWifiIcon(Canvas c, float cx, float cy, float s, int col) {
        pStroke.setColor(col);
        pStroke.setStrokeWidth(1.9f);
        rf.set(cx - s * 0.52f, cy - s * 0.25f, cx + s * 0.52f, cy + s * 0.78f);
        c.drawArc(rf, -135f, 90f, false, pStroke);
        rf.set(cx - s * 0.30f, cy - s * 0.02f, cx + s * 0.30f, cy + s * 0.58f);
        c.drawArc(rf, -135f, 90f, false, pStroke);
        pFill.setColor(col);
        c.drawCircle(cx, cy + s * 0.26f, 1.8f, pFill);
        // Diagonal red slash
        c.drawLine(cx - s * 0.45f, cy - s * 0.40f, cx + s * 0.45f, cy + s * 0.44f, pStroke);
    }

    private void drawOfflinePhoneIcon(Canvas c, float cx, float cy, float s, int col) {
        pStroke.setColor(col);
        pStroke.setStrokeWidth(1.8f);
        rf.set(cx - s * 0.30f, cy - s * 0.46f, cx + s * 0.30f, cy + s * 0.46f);
        c.drawRoundRect(rf, 2.5f, 2.5f, pStroke);
        pFill.setColor(col);
        c.drawCircle(cx + s * 0.24f, cy - s * 0.32f, 3.0f, pFill);
        c.drawLine(cx - s * 0.48f, cy - s * 0.36f, cx + s * 0.48f, cy + s * 0.38f, pStroke);
    }

    // ---- Shared Helpers ----
    float fitTextSize(Paint paint, String text, float maxTs, float maxW, float minTs) {
        paint.setTextSize(maxTs);
        if (text == null || text.length() == 0 || maxW <= 0f) return maxTs;
        float tw = paint.measureText(text);
        if (tw <= maxW) return maxTs;
        return Math.max(minTs, maxTs * (maxW / tw));
    }

    String luxText() {
        return lightLux >= 0f ? Math.round(lightLux) + " лк" : "— лк";
    }

    String appendSep(String base, String part) {
        if (part == null || part.length() == 0) return base;
        return base.length() == 0 ? part : (base + "  •  " + part);
    }

    private void drawAlarmIcon(Canvas c, float cx, float cy, float s, int col) {
        pStroke.setColor(col);
        pStroke.setStrokeWidth(Math.max(1.4f, s * 0.11f));
        float r = s * 0.34f;
        c.drawCircle(cx, cy + s * 0.04f, r, pStroke);
        c.drawLine(cx, cy + s * 0.04f, cx, cy - r * 0.45f, pStroke);
        c.drawLine(cx, cy + s * 0.04f, cx + r * 0.42f, cy + r * 0.25f, pStroke);
        c.drawLine(cx - s * 0.34f, cy - s * 0.24f, cx - s * 0.18f, cy - s * 0.38f, pStroke);
        c.drawLine(cx + s * 0.34f, cy - s * 0.24f, cx + s * 0.18f, cy - s * 0.38f, pStroke);
    }

    void drawBoltIcon(Canvas c, float cx, float cy, float s, int col) {
        tmpPath.reset();
        tmpPath.moveTo(cx + s * 0.10f, cy - s * 0.45f);
        tmpPath.lineTo(cx - s * 0.26f, cy + s * 0.06f);
        tmpPath.lineTo(cx + s * 0.02f, cy + s * 0.06f);
        tmpPath.lineTo(cx - s * 0.10f, cy + s * 0.45f);
        tmpPath.lineTo(cx + s * 0.26f, cy - s * 0.06f);
        tmpPath.lineTo(cx - s * 0.02f, cy - s * 0.06f);
        tmpPath.close();
        pFill.setColor(col);
        c.drawPath(tmpPath, pFill);
    }

    private void drawAlarmLine(Canvas c, float x, float y, float textSize, int col, Paint.Align align,
                               SharedPreferences prefs, boolean showOffRu) {
        boolean on = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
        String txt = on
                ? two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30))
                : (showOffRu ? "Выкл" : "ВЫКЛ");
        pText.setTextSize(textSize);
        pText.setColor(col);
        pText.setTextAlign(align);
        float iconS = textSize * 0.96f;
        float gap = iconS * 0.28f;
        float tw = pText.measureText(txt);
        float iconCx, textX;
        if (align == Paint.Align.RIGHT) {
            textX = x;
            iconCx = x - tw - gap - iconS * 0.5f;
        } else {
            iconCx = x + iconS * 0.5f;
            textX = x + iconS + gap;
        }
        drawAlarmIcon(c, iconCx, y - textSize * 0.34f, iconS, col);
        c.drawText(txt, textX, y, pText);
    }

    private void drawTicks(Canvas c, float cx, float cy, float r, int majCol, int minCol, boolean skipCardinals) {
        for (int i = 0; i < 60; i++) {
            boolean major = (i % 5 == 0);
            if (skipCardinals && (i % 15 == 0)) continue;
            double ang = Math.toRadians(i * 6 - 90);
            float cos = (float) Math.cos(ang), sin = (float) Math.sin(ang);
            float r1 = r - (major ? r * 0.14f : r * 0.06f);
            float r2 = r - r * 0.025f;
            pStroke.setStrokeWidth(major ? 3.2f : 1.3f);
            pStroke.setColor(major ? majCol : minCol);
            c.drawLine(cx + cos * r1, cy + sin * r1, cx + cos * r2, cy + sin * r2, pStroke);
        }
    }

    private void drawAnalogHands(Canvas c, float cx, float cy, float r, float hrS, float minS, float secS,
                                 int hCol, int mCol, int sCol, boolean showSec) {
        double hAng = Math.toRadians(hrS * 30 - 90);
        pStroke.setStrokeWidth(r * 0.048f);
        pStroke.setColor(hCol);
        c.drawLine(cx, cy, cx + (float) Math.cos(hAng) * (r * 0.48f), cy + (float) Math.sin(hAng) * (r * 0.48f), pStroke);

        double mAng = Math.toRadians(minS * 6 - 90);
        pStroke.setStrokeWidth(r * 0.030f);
        pStroke.setColor(mCol);
        c.drawLine(cx, cy, cx + (float) Math.cos(mAng) * (r * 0.74f), cy + (float) Math.sin(mAng) * (r * 0.74f), pStroke);

        if (showSec) {
            double sAng = Math.toRadians(secS * 6 - 90);
            pStroke.setStrokeWidth(r * 0.015f);
            pStroke.setColor(sCol);
            c.drawLine(cx - (float) Math.cos(sAng) * (r * 0.16f), cy - (float) Math.sin(sAng) * (r * 0.16f),
                    cx + (float) Math.cos(sAng) * (r * 0.85f), cy + (float) Math.sin(sAng) * (r * 0.85f), pStroke);
        }
        pFill.setColor(sCol);
        c.drawCircle(cx, cy, r * 0.038f, pFill);
    }

    private void drawTinyBar(Canvas c, float x, float y, float bw, float bh, float frac, int col, String label, float nb) {
        pMono.setTextAlign(Paint.Align.LEFT);
        pMono.setTextSize(14f);
        pMono.setColor(bCol(0xFFA0C4CE, 0xFF7F1D1D, nb));
        c.drawText(label, x, y - 9f, pMono);
        rf.set(x, y, x + bw, y + bh);
        pFill.setColor(bCol(0xFF0E1B24, 0xFF1A0404, nb));
        c.drawRoundRect(rf, 4f, 4f, pFill);
        float fillW = Math.max(4f, Math.min(1f, frac) * bw);
        rf.set(x, y, x + fillW, y + bh);
        pFill.setColor(col);
        c.drawRoundRect(rf, 4f, 4f, pFill);
    }

    void drawCompactAlarmPill(Canvas c, float rightX, float centerY, int h, int accent, float nb, SharedPreferences prefs, boolean showBg) {
        boolean on = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
        String txt = on ? two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "Выкл";
        float ts = h * 0.04f;
        pText.setTextSize(ts);
        pText.setTextAlign(Paint.Align.RIGHT);
        float iconS = ts * 0.96f;
        float tw = pText.measureText(txt) + iconS + iconS * 0.30f;
        if (showBg) {
            rf.set(rightX - tw - 28f, centerY - h * 0.033f, rightX + 4f, centerY + h * 0.033f);
            pFill.setColor(bCol(0xFF17171B, 0xFF140303, nb));
            c.drawRoundRect(rf, h * 0.033f, h * 0.033f, pFill);
        }
        int col = on ? bCol(accent, 0xFFDC2626, nb) : bCol(0xFF8E8E93, 0xFF6B1414, nb);
        float textRight = rightX - 10f;
        pText.setColor(col);
        c.drawText(txt, textRight, centerY + h * 0.014f, pText);
        drawAlarmIcon(c, textRight - pText.measureText(txt) - iconS * 0.78f, centerY, iconS, col);
    }

    private void drawTopEdgeHints(Canvas c, int w, int h, int accent, float nb, SharedPreferences prefs) {
        float pull = Math.min(28f, Math.max(0f, menuPullOffsetY));
        float barW = 104f;
        float barH = 5f;
        float barY = h - 13f - pull * 0.65f;
        int handleA = nb > 0.5f ? 62 : Math.round(75 + 95 * Math.min(1f, menuHintAlpha));
        rf.set((w - barW) * 0.5f, barY, (w + barW) * 0.5f, barY + barH);
        pFill.setColor(aCol(nb > 0.5f ? 0xFF991B1B : 0xFFFFFFFF, handleA));
        c.drawRoundRect(rf, 3f, 3f, pFill);

        if (menuHintAlpha > 0.04f || pull > 3f) {
            float txtAlpha = Math.max(menuHintAlpha, Math.min(1f, pull / 20f));
            int a = Math.round((nb > 0.5f ? 115 : 195) * txtAlpha);
            String hint = pull > 16f ? "ОТКРЫТЬ МЕНЮ" : "МЕНЮ";
            pTextBold.setTextSize(14f);
            pTextBold.setTextAlign(Paint.Align.LEFT);
            float chevW = 12f;
            float contentW = chevW + 8f + pTextBold.measureText(hint);
            float tw = contentW + 34f;
            float py = h - 52f - pull * 0.7f;
            rf.set((w - tw) * 0.5f, py, (w + tw) * 0.5f, py + 30f);
            pFill.setColor(aCol(0xFF0F172A, Math.round(145 * txtAlpha)));
            c.drawRoundRect(rf, 15f, 15f, pFill);
            pStroke.setStrokeWidth(1.2f);
            pStroke.setColor(aCol(accent, Math.round(130 * txtAlpha)));
            c.drawRoundRect(rf, 15f, 15f, pStroke);

            float cx0 = (w - contentW) * 0.5f;
            pStroke.setStrokeWidth(2.0f);
            pStroke.setColor(aCol(0xFFFFFFFF, a));
            tmpPath.reset();
            tmpPath.moveTo(cx0, py + 17f);
            tmpPath.lineTo(cx0 + chevW * 0.5f, py + 11f);
            tmpPath.lineTo(cx0 + chevW, py + 17f);
            c.drawPath(tmpPath, pStroke);

            pTextBold.setColor(aCol(0xFFFFFFFF, a));
            c.drawText(hint, cx0 + chevW + 8f, py + 20f, pTextBold);
        }
    }

    private void drawBrightnessHud(Canvas c, int w, int h, int accent) {
        int a = (int) (Math.min(1f, brightnessHudAlpha) * 230);
        float bw = 240f, bh = 50f;
        rf.set((w - bw) * 0.5f, 70f, (w + bw) * 0.5f, 70f + bh);
        pFill.setColor(Color.argb(a, 15, 23, 42));
        c.drawRoundRect(rf, 25f, 25f, pFill);
        pStroke.setStrokeWidth(1.5f);
        pStroke.setColor(aCol(accent, a));
        c.drawRoundRect(rf, 25f, 25f, pStroke);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(20f);
        pText.setColor(Color.argb(a, 255, 255, 255));
        c.drawText("Яркость " + brightnessHudPct + "%", w * 0.5f, 102f, pText);
    }

    private void drawToast(Canvas c, int w, int h, int accent) {
        pText.setTextSize(19f);
        pText.setTextAlign(Paint.Align.CENTER);
        float bw = Math.min(w * 0.72f, pText.measureText(toastBanner) + 54f);
        rf.set((w - bw) * 0.5f, 18f, (w + bw) * 0.5f, 62f);
        pFill.setColor(0xD80B0F1A);
        c.drawRoundRect(rf, 22f, 22f, pFill);
        pStroke.setStrokeWidth(1.5f);
        pStroke.setColor(aCol(accent, 170));
        c.drawRoundRect(rf, 22f, 22f, pStroke);
        pText.setColor(0xFFFFFFFF);
        c.drawText(toastBanner, w * 0.5f, 47f, pText);
    }
}
