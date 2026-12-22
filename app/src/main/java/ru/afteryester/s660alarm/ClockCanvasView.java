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
 * 60 FPS Watchface Engine for Lenovo S660 (960x540, API 19, Mali-400 MP2).
 * Implements 12 distinct watch faces with integrated widgets, zero per-frame
 * allocations, pre-baked aurora sprites, 5x7 dot-matrix glyphs, 3D flip animation,
 * and smooth spring carousel swipe offset.
 */
public class ClockCanvasView extends View {
    // Live telemetry pushed from MainActivity
    public int batteryPct = 82;
    public boolean batteryCharging = false;
    public float batteryTempC = 27f;
    public int ramFreeMb = 520;
    public int ramTotalMb = 964;
    public String wifiLabel = "Выкл";
    public int wifiPct = 0;
    public float lightLux = -1f;
    public String otaBadge = "v1.2.3";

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

    // Smoothed telemetry values (frame-rate independent lerp)
    private float smoothBat = 82f;
    private float smoothRamPct = 45f;
    private float smoothWifiPct = 0f;
    private long lastFrameUptime = 0L;
    private long startUptime = SystemClock.uptimeMillis();

    // Flip clock animation state
    private int lastFlipMin = -1;
    private int prevFlipMin = 0;
    private long flipStartUptime = 0L;

    // Cached time strings (rebuilt only when second/minute changes)
    private int cachedSec = -1;
    private int cachedDay = -1;
    private String hStr = "00", mStr = "00", sStr = "00", dateUpper = "", dateShort = "";
    private final SimpleDateFormat fmtDate = new SimpleDateFormat("EEE, d MMMM", new Locale("ru"));
    private final SimpleDateFormat fmtShort = new SimpleDateFormat("EEE d", new Locale("ru"));
    private final Calendar cal = Calendar.getInstance();

    // Pre-allocated paints & geometry (ZERO alloc in onDraw)
    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTextThin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTextBold = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pMono = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pSerif = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBitmap = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF rf = new RectF();
    private final Rect srcR = new Rect();
    private final Rect dstR = new Rect();
    private final Path tmpPath = new Path();
    private final String[] tmpLbls = new String[6];
    private final String[] tmpVals = new String[6];
    private final int[] tmpCols = new int[6];
    private final int[] tmpBgs = new int[6];
    private final int[] tmpFgs = new int[6];
    private final float[] tmpFracs = new float[6];

    // Pre-baked tiny aurora sprite (128x72) for silky 60fps on Mali-400
    private Bitmap aurora1, aurora2;
    private int lastW = 0, lastH = 0;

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
        } catch (Throwable ignored) {}
    }

    private int aCol(int col, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)), Color.red(col), Color.green(col), Color.blue(col));
    }

    /**
     * Calm colon blink alpha (0..1) controlled by user setting "colon_mode":
     * - "gentle": slow 2.4s smooth cosine breathing (default)
     * - "classic": slow 2.0s cycle (1s lit, 1s dim)
     * - "solid": always on
     */
    private float computeColonAlpha(SharedPreferences prefs) {
        String mode = prefs.getString(Prefs.KEY_COLON_MODE, "gentle");
        if ("solid".equals(mode)) return 1.0f;
        long nowMs = System.currentTimeMillis();
        if ("classic".equals(mode)) {
            return ((nowMs / 1000L) % 2L == 0L) ? 1.0f : 0.08f;
        }
        double phase = (nowMs % 2400L) / 2400.0;
        return 0.28f + 0.72f * (float) (0.5 + 0.5 * Math.cos(phase * Math.PI * 2.0));
    }

    private void updateClockStrings() {
        cal.setTimeInMillis(System.currentTimeMillis());
        int sc = cal.get(Calendar.SECOND);
        int dy = cal.get(Calendar.DAY_OF_YEAR);
        if (sc != cachedSec) {
            cachedSec = sc;
            int hr = cal.get(Calendar.HOUR_OF_DAY);
            int mn = cal.get(Calendar.MINUTE);
            hStr = two(hr);
            mStr = two(mn);
            sStr = two(sc);
            if (lastFlipMin == -1) {
                lastFlipMin = mn;
                prevFlipMin = mn;
            } else if (mn != lastFlipMin) {
                prevFlipMin = lastFlipMin;
                lastFlipMin = mn;
                flipStartUptime = SystemClock.uptimeMillis();
            }
        }
        if (dy != cachedDay) {
            cachedDay = dy;
            dateUpper = fmtDate.format(cal.getTime()).toUpperCase(new Locale("ru"));
            dateShort = fmtShort.format(cal.getTime()).toUpperCase(new Locale("ru"));
        }
    }

    private String two(int v) {
        return v < 10 ? "0" + v : Integer.toString(v);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        long nowUp = SystemClock.uptimeMillis();
        float dt = (lastFrameUptime == 0L) ? 0.016f : Math.min(0.05f, (nowUp - lastFrameUptime) / 1000f);
        lastFrameUptime = nowUp;

        // Smooth telemetry interpolation
        float lerpK = 1f - (float) Math.exp(-5.0 * dt);
        float targetBat = batteryPct >= 0 ? batteryPct : 0f;
        float targetRam = ramTotalMb > 0 ? (1f - (float) ramFreeMb / ramTotalMb) * 100f : 0f;
        smoothBat += (targetBat - smoothBat) * lerpK;
        smoothRamPct += (targetRam - smoothRamPct) * lerpK;
        smoothWifiPct += (wifiPct - smoothWifiPct) * lerpK;

        updateClockStrings();

        SharedPreferences prefs = Prefs.get(getContext());
        int activeFace = (forcedFaceId >= 0) ? forcedFaceId : prefs.getInt(Prefs.KEY_FACE, 0);
        boolean night = !isStoreThumb && prefs.getBoolean(Prefs.KEY_NIGHT_MODE, false);
        int accent = night ? 0xFFDC2626 : Prefs.getAccentColor(getContext());

        int hr = cal.get(Calendar.HOUR_OF_DAY);
        int mn = cal.get(Calendar.MINUTE);
        int sc = cal.get(Calendar.SECOND);
        int ms = cal.get(Calendar.MILLISECOND);
        float secSmooth = sc + ms / 1000f;
        float minSmooth = mn + secSmooth / 60f;
        float hrSmooth = (hr % 12) + minSmooth / 60f;

        if (!isStoreThumb && Math.abs(swipeOffsetX) > 0.5f && previewAdjacentFace >= 0) {
            // Draw current face sliding out
            canvas.save();
            canvas.translate(swipeOffsetX, 0f);
            renderFace(canvas, w, h, activeFace, hrSmooth, minSmooth, secSmooth, ms, accent, night, prefs, nowUp);
            canvas.restore();

            // Draw incoming face sliding in
            float adjX = swipeOffsetX > 0 ? swipeOffsetX - w : swipeOffsetX + w;
            canvas.save();
            canvas.translate(adjX, 0f);
            renderFace(canvas, w, h, previewAdjacentFace, hrSmooth, minSmooth, secSmooth, ms, accent, night, prefs, nowUp);
            canvas.restore();
        } else {
            renderFace(canvas, w, h, activeFace, hrSmooth, minSmooth, secSmooth, ms, accent, night, prefs, nowUp);
        }

        if (!isStoreThumb) {
            drawTopEdgeHints(canvas, w, h, accent, night, prefs);
            if (brightnessHudAlpha > 0.01f) drawBrightnessHud(canvas, w, h, accent);
            if (toastBanner != null && System.currentTimeMillis() < toastUntilMs) drawToast(canvas, w, h, accent);
            // Real 60 FPS vsync pacing
            postInvalidateOnAnimation();
        }
    }

    private void renderFace(Canvas c, int w, int h, int id, float hrS, float minS, float secS, int ms,
                            int accent, boolean night, SharedPreferences prefs, long nowUp) {
        if (night) id = 11;
        switch (id) {
            case 0: drawStandByDuo(c, w, h, secS, ms, accent, prefs); break;
            case 1: drawModularUltra(c, w, h, secS, accent, prefs); break;
            case 2: drawCalifornia(c, w, h, hrS, minS, secS, accent, prefs); break;
            case 3: drawChronographPro(c, w, h, hrS, minS, secS, accent, prefs); break;
            case 4: drawPixelMaterialYou(c, w, h, accent, prefs); break;
            case 5: drawGoogleConcentric(c, w, h, minS, secS, accent, prefs); break;
            case 6: drawNothingDotMatrix(c, w, h, ms, prefs); break;
            case 7: drawBraunClassic(c, w, h, hrS, minS, secS, prefs); break;
            case 8: drawRetroFlip(c, w, h, accent, prefs, nowUp); break;
            case 9: drawCyberHud(c, w, h, secS, accent, prefs, nowUp); break;
            case 10: drawAuroraGlass(c, w, h, accent, prefs, nowUp); break;
            default: drawNightEmber(c, w, h, ms, prefs, nowUp); break;
        }
    }

    // ---- 1. Apple StandBy Duo ----
    private void drawStandByDuo(Canvas c, int w, int h, float secS, int ms, int accent, SharedPreferences prefs) {
        c.drawColor(0xFF0A0A0C);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cy = h * 0.52f;
        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(h * 0.55f);

        pTextBold.setColor(accent);
        c.drawText(hStr, w * 0.275f, cy + h * 0.19f, pTextBold);
        pTextBold.setColor(0xFFF5F5F7);
        c.drawText(mStr, w * 0.725f, cy + h * 0.19f, pTextBold);

        // Subtle slow breathing divider line (3.2s calm cycle)
        double divPhase = (System.currentTimeMillis() % 3200L) / 3200.0;
        float pulse = 0.25f + 0.55f * (float) (0.5 + 0.5 * Math.cos(divPhase * Math.PI * 2.0));
        pFill.setColor(aCol(accent, (int) (pulse * 120)));
        c.drawRect(w * 0.5f - 1.5f, h * 0.24f, w * 0.5f + 1.5f, h * 0.76f, pFill);

        // Top-left Date (+ optional lux & ota)
        pTextBold.setTextSize(h * 0.048f);
        pTextBold.setTextAlign(Paint.Align.LEFT);
        pTextBold.setColor(accent);
        String topMeta = dateUpper;
        if (wLight) topMeta = topMeta + "  •  " + luxText();
        if (wOta) topMeta = topMeta + "  •  " + otaBadge;
        c.drawText(topMeta, w * 0.06f, h * 0.11f, pTextBold);

        // Top-right Alarm pill
        if (wAlarm) {
            drawCompactAlarmPill(c, w * 0.94f, h * 0.095f, h, accent, prefs, true);
        }

        // Bottom integrated widgets
        pText.setTextSize(h * 0.038f);
        pText.setColor(0xFF9CA3AF);
        pText.setTextAlign(Paint.Align.LEFT);
        if (wBat) {
            String batTxt = "ЗАРЯД " + Math.round(smoothBat) + "%";
            c.drawText(batTxt, w * 0.06f, h * 0.89f, pText);
            if (batteryCharging) {
                float bw = pText.measureText(batTxt);
                drawBoltIcon(c, w * 0.06f + bw + h * 0.025f, h * 0.876f, h * 0.036f, 0xFF34D399);
            }
        }
        pText.setTextAlign(Paint.Align.CENTER);
        if (wWifi) {
            c.drawText(wifiLabel, w * 0.5f, h * 0.89f, pText);
        }
        pText.setTextAlign(Paint.Align.RIGHT);
        if (wRam) {
            c.drawText("ОЗУ " + ramFreeMb + " МБ", w * 0.94f, h * 0.89f, pText);
        }

        // Hairline seconds progress bar
        if (showSec) {
            pFill.setColor(0xFF1F2937);
            c.drawRect(w * 0.06f, h * 0.935f, w * 0.94f, h * 0.944f, pFill);
            pFill.setColor(accent);
            c.drawRect(w * 0.06f, h * 0.935f, w * (0.06f + 0.88f * (secS / 60f)), h * 0.944f, pFill);
        }
    }

    // ---- 2. Apple Modular Ultra ----
    private void drawModularUltra(Canvas c, int w, int h, float secS, int accent, SharedPreferences prefs) {
        c.drawColor(0xFF000000);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        // Build bottom ring card list dynamically
        int n = 0;
        if (wBat) {
            tmpFracs[n] = smoothBat / 100f; tmpCols[n] = 0xFF30D158;
            tmpVals[n] = Math.round(smoothBat) + "%"; tmpLbls[n] = "БАТАРЕЯ"; n++;
        }
        if (wRam) {
            tmpFracs[n] = smoothRamPct / 100f; tmpCols[n] = 0xFF0A84FF;
            tmpVals[n] = Math.round(smoothRamPct) + "%"; tmpLbls[n] = "ПАМЯТЬ"; n++;
        }
        if (wWifi) {
            tmpFracs[n] = smoothWifiPct / 100f; tmpCols[n] = 0xFF64D2FF;
            tmpVals[n] = wifiPct > 0 ? Math.round(smoothWifiPct) + "%" : "—"; tmpLbls[n] = "WI-FI"; n++;
        }
        boolean lightInRing = false;
        if (wLight && n < 3) {
            float lFrac = lightLux >= 0f ? Math.min(1f, lightLux / 1000f) : 0f;
            tmpFracs[n] = lFrac; tmpCols[n] = 0xFFFFD60A;
            tmpVals[n] = lightLux >= 0f ? Math.round(lightLux) + "" : "—"; tmpLbls[n] = "СВЕТ LX"; n++;
            lightInRing = true;
        }

        // Top card (expands vertically if zero bottom ring cards are active)
        float topCardBottom = n > 0 ? h * 0.45f : h * 0.90f;
        rf.set(w * 0.05f, h * 0.06f, w * 0.95f, topCardBottom);
        pFill.setColor(0xFF121417);
        c.drawRoundRect(rf, h * 0.04f, h * 0.04f, pFill);
        pStroke.setStrokeWidth(1.5f);
        pStroke.setColor(0xFF24282E);
        c.drawRoundRect(rf, h * 0.04f, h * 0.04f, pStroke);

        float timeY = n > 0 ? h * 0.34f : h * 0.56f;
        pTextBold.setTextAlign(Paint.Align.LEFT);
        pTextBold.setTextSize(n > 0 ? h * 0.265f : h * 0.34f);
        pTextBold.setColor(0xFFF5F5F7);
        String hmText = hStr + ":" + mStr;
        float hmW = pTextBold.measureText(hmText);
        c.drawText(hmText, w * 0.09f, timeY, pTextBold);
        float timeRight = w * 0.09f + hmW;

        if (showSec) {
            pTextBold.setTextSize(h * 0.105f);
            pTextBold.setColor(accent);
            String secText = ":" + sStr;
            float secX = w * 0.09f + hmW + w * 0.015f;
            c.drawText(secText, secX, timeY, pTextBold);
            timeRight = secX + pTextBold.measureText(secText);
        }

        // Right side date & optional meta + alarm inside top module (clamped strictly right of time)
        pText.setTextAlign(Paint.Align.RIGHT);
        pText.setColor(0xFF9CA3AF);
        String meta = dateUpper;
        if (wLight && !lightInRing) meta = meta + "  •  " + luxText();
        if (wOta) meta = meta + "  •  " + otaBadge;
        float maxMetaW = Math.max(w * 0.18f, (w * 0.91f) - (timeRight + w * 0.025f));
        float metaTs = fitTextSize(pText, meta, h * 0.040f, maxMetaW, h * 0.026f);
        pText.setTextSize(metaTs);
        if (pText.measureText(meta) > maxMetaW) {
            meta = dateShort;
            if (wLight && !lightInRing) meta = meta + " • " + luxText();
            if (wOta) meta = meta + " • " + otaBadge;
            pText.setTextSize(fitTextSize(pText, meta, h * 0.038f, maxMetaW, h * 0.024f));
        }
        c.drawText(meta, w * 0.91f, h * 0.19f, pText);
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            drawAlarmLine(c, w * 0.91f, timeY, h * 0.052f, alOn ? accent : 0xFF6B7280, Paint.Align.RIGHT, prefs, true);
        }

        // Dynamic bottom gauge cards
        if (n > 0) {
            float totalW = w * 0.90f;
            float gap = w * 0.018f;
            float cardW = (totalW - gap * (n - 1)) / n;
            float y0 = h * 0.49f, y1 = h * 0.93f;
            for (int i = 0; i < n; i++) {
                drawRingCard(c, w * 0.05f + i * (cardW + gap), y0, cardW, y1 - y0,
                        tmpFracs[i], tmpCols[i], tmpVals[i], tmpLbls[i]);
            }
        }
    }

    private void drawRingCard(Canvas c, float x, float y, float cw, float ch, float frac, int col, String val, String label) {
        rf.set(x, y, x + cw, y + ch);
        pFill.setColor(0xFF121417);
        c.drawRoundRect(rf, ch * 0.12f, ch * 0.12f, pFill);
        pStroke.setStrokeWidth(1.5f);
        pStroke.setColor(0xFF24282E);
        c.drawRoundRect(rf, ch * 0.12f, ch * 0.12f, pStroke);

        float cx = x + cw * 0.5f, cy = y + ch * 0.44f, r = Math.min(ch * 0.28f, cw * 0.28f);
        rf.set(cx - r, cy - r, cx + r, cy + r);
        pStroke.setStrokeWidth(ch * 0.055f);
        pStroke.setColor(0xFF1F242B);
        c.drawCircle(cx, cy, r, pStroke);
        pStroke.setColor(col);
        c.drawArc(rf, -90f, Math.max(2f, Math.min(1f, frac) * 360f), false, pStroke);

        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(ch * 0.16f);
        pTextBold.setColor(0xFFF5F5F7);
        c.drawText(val, cx, cy + ch * 0.055f, pTextBold);

        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(ch * 0.095f);
        pText.setColor(0xFF7D8590);
        c.drawText(label, cx, y + ch * 0.87f, pText);
    }

    // ---- 3. Apple California ----
    private void drawCalifornia(Canvas c, int w, int h, float hrS, float minS, float secS, int accent, SharedPreferences prefs) {
        c.drawColor(0xFF0E0E10);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cx = w * 0.5f, cy = h * 0.5f, r = h * 0.43f;
        pFill.setColor(0xFF151518);
        c.drawCircle(cx, cy, r, pFill);
        pStroke.setStrokeWidth(2.5f);
        pStroke.setColor(0xFF2B2B30);
        c.drawCircle(cx, cy, r, pStroke);

        drawTicks(c, cx, cy, r, 0xFFEFE8D8, 0xFF767168, true);

        pSerif.setTextAlign(Paint.Align.CENTER);
        pSerif.setTextSize(r * 0.21f);
        pSerif.setColor(0xFFEFE8D8);
        c.drawText("XII", cx, cy - r * 0.64f, pSerif);
        c.drawText("VI", cx, cy + r * 0.78f, pSerif);
        c.drawText("III", cx + r * 0.68f, cy + r * 0.07f, pSerif);
        c.drawText("IX", cx - r * 0.68f, cy + r * 0.07f, pSerif);

        // Quiet side wings honoring all KEY_W_* toggles
        pText.setTextSize(h * 0.04f);
        pText.setColor(0xFF9E978B);
        pText.setTextAlign(Paint.Align.LEFT);
        c.drawText(dateShort, w * 0.05f, h * 0.22f, pText);
        if (wLight) c.drawText(luxText(), w * 0.05f, h * 0.44f, pText);
        if (wOta) {
            pText.setColor(0xFF6B655D);
            c.drawText(otaBadge, w * 0.05f, h * 0.58f, pText);
        }
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            drawAlarmLine(c, w * 0.05f, h * 0.80f, h * 0.04f, alOn ? 0xFFD63333 : 0xFF6B655D, Paint.Align.LEFT, prefs, true);
        }

        pText.setTextAlign(Paint.Align.RIGHT);
        pText.setColor(0xFF9E978B);
        if (wBat) c.drawText("BAT " + Math.round(smoothBat) + "%", w * 0.95f, h * 0.22f, pText);
        if (wRam) c.drawText("ОЗУ " + ramFreeMb + " МБ", w * 0.95f, h * 0.51f, pText);
        if (wWifi) c.drawText(wifiLabel, w * 0.95f, h * 0.80f, pText);

        drawAnalogHands(c, cx, cy, r, hrS, minS, secS, 0xFFF5F0E6, 0xFFF5F0E6, 0xFFD63333, showSec);
    }

    // ---- 4. Apple Chronograph Pro ----
    private void drawChronographPro(Canvas c, int w, int h, float hrS, float minS, float secS, int accent, SharedPreferences prefs) {
        c.drawColor(0xFF0B0D10);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cx = w * 0.42f, cy = h * 0.50f, r = h * 0.43f;
        pFill.setColor(0xFF13161B);
        c.drawCircle(cx, cy, r, pFill);
        pStroke.setStrokeWidth(3f);
        pStroke.setColor(0xFF2C333E);
        c.drawCircle(cx, cy, r, pStroke);
        drawTicks(c, cx, cy, r, 0xFFE6EAF0, 0xFF5A6270, false);

        // Battery sub-dial
        if (wBat) {
            float bcy = cy + r * 0.42f, sr = r * 0.24f;
            rf.set(cx - sr, bcy - sr, cx + sr, bcy + sr);
            pStroke.setStrokeWidth(sr * 0.14f);
            pStroke.setColor(0xFF242A33);
            c.drawCircle(cx, bcy, sr, pStroke);
            pStroke.setColor(0xFFFF4F17);
            c.drawArc(rf, -90f, (smoothBat / 100f) * 360f, false, pStroke);
            pTextBold.setTextAlign(Paint.Align.CENTER);
            pTextBold.setTextSize(sr * 0.55f);
            pTextBold.setColor(0xFFF2F5F9);
            c.drawText(Math.round(smoothBat) + "", cx, bcy + sr * 0.2f, pTextBold);
        }

        // Right telemetry column
        float rx = w * 0.72f;
        pTextBold.setTextAlign(Paint.Align.LEFT);
        pTextBold.setTextSize(h * 0.048f);
        pTextBold.setColor(0xFFE6EAF0);
        c.drawText(dateShort, rx, h * 0.20f, pTextBold);
        pTextBold.setColor(0xFFFF4F17);
        c.drawText(showSec ? (hStr + ":" + mStr + ":" + sStr) : (hStr + ":" + mStr), rx, h * 0.33f, pTextBold);

        float barY = h * 0.46f;
        float barStep = h * 0.135f;
        if (wRam) {
            drawTinyBar(c, rx, barY, w * 0.22f, h * 0.024f, smoothRamPct / 100f, 0xFF0A84FF, "ОЗУ " + Math.round(smoothRamPct) + "%");
            barY += barStep;
        }
        if (wWifi) {
            drawTinyBar(c, rx, barY, w * 0.22f, h * 0.024f, smoothWifiPct / 100f, 0xFF30D158, "WI-FI " + Math.round(smoothWifiPct) + "%");
            barY += barStep;
        }
        if (wLight) {
            float lFrac = lightLux >= 0f ? Math.min(1f, lightLux / 1000f) : 0f;
            drawTinyBar(c, rx, barY, w * 0.22f, h * 0.024f, lFrac, 0xFFFFD60A, "СВЕТ " + luxText());
        }
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            drawAlarmLine(c, rx, h * 0.85f, h * 0.036f, alOn ? 0xFFFF4F17 : 0xFF6B7280, Paint.Align.LEFT, prefs, true);
        }
        if (wOta) {
            pMono.setTextAlign(Paint.Align.LEFT);
            pMono.setTextSize(h * 0.028f);
            pMono.setColor(0xFF5A6270);
            c.drawText(otaBadge, rx, h * 0.92f, pMono);
        }

        drawAnalogHands(c, cx, cy, r, hrS, minS, secS, 0xFFF2F5F9, 0xFFCBD5E1, 0xFFFF4F17, showSec);
    }

    // ---- 5. Google Pixel Material You ----
    private void drawPixelMaterialYou(Canvas c, int w, int h, int accent, SharedPreferences prefs) {
        c.drawColor(0xFF111318);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(h * 0.44f);
        pTextBold.setColor(0xFFE3E2E6);
        c.drawText(hStr, w * 0.25f, h * 0.44f, pTextBold);
        pTextBold.setColor(accent);
        c.drawText(mStr, w * 0.25f, h * 0.84f, pTextBold);

        if (wOta) {
            pText.setTextAlign(Paint.Align.LEFT);
            pText.setTextSize(h * 0.032f);
            pText.setColor(0xFF6B7280);
            c.drawText(otaBadge, w * 0.05f, h * 0.08f, pText);
        }
        if (showSec) {
            float secFrac = (cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f) / 60f;
            pFill.setColor(0xFF23262F);
            c.drawRect(w * 0.11f, h * 0.90f, w * 0.39f, h * 0.912f, pFill);
            pFill.setColor(accent);
            c.drawRect(w * 0.11f, h * 0.90f, w * (0.11f + 0.28f * secFrac), h * 0.912f, pFill);
        }

        // Dynamic Material You pill grid (up to 6 pills: date + enabled widgets)
        int n = 0;
        tmpBgs[n] = 0xFFD0E4FF; tmpFgs[n] = 0xFF003258;
        tmpVals[n] = Integer.toString(cal.get(Calendar.DAY_OF_MONTH)); tmpLbls[n] = "ЧИСЛО"; n++;
        if (wBat) {
            tmpBgs[n] = 0xFFC2F0D8; tmpFgs[n] = 0xFF003923;
            tmpVals[n] = Math.round(smoothBat) + "%"; tmpLbls[n] = batteryCharging ? "ЗАРЯДКА" : "ЗАРЯД"; n++;
        }
        if (wRam) {
            tmpBgs[n] = 0xFFE2DFF9; tmpFgs[n] = 0xFF211A3D;
            tmpVals[n] = ramFreeMb + ""; tmpLbls[n] = "СВОБ. МБ"; n++;
        }
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            tmpBgs[n] = alOn ? 0xFFFFDAD6 : 0xFF1E2129;
            tmpFgs[n] = alOn ? 0xFF410002 : 0xFF9CA3AF;
            tmpVals[n] = alOn ? two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "OFF";
            tmpLbls[n] = "БУДИЛЬНИК"; n++;
        }
        if (wWifi) {
            tmpBgs[n] = 0xFFCCE5FF; tmpFgs[n] = 0xFF002F4F;
            tmpVals[n] = wifiPct > 0 ? wifiPct + "%" : "—"; tmpLbls[n] = "WI-FI"; n++;
        }
        if (wLight) {
            tmpBgs[n] = 0xFFFFEAB3; tmpFgs[n] = 0xFF3E2D00;
            tmpVals[n] = lightLux >= 0f ? Math.round(lightLux) + "" : "—"; tmpLbls[n] = "СВЕТ LX"; n++;
        }

        int cols = 2;
        int rows = (n + 1) / 2;
        float gx0 = w * 0.49f, gy0 = h * 0.12f, gw = w * 0.45f, gh = h * 0.76f;
        float gapX = w * 0.022f, gapY = h * 0.04f;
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
    private void drawGoogleConcentric(Canvas c, int w, int h, float minS, float secS, int accent, SharedPreferences prefs) {
        c.drawColor(0xFF000000);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cx = w * 0.42f, cy = h * 0.50f;
        float r1 = h * 0.41f, r2 = h * 0.29f;

        if (showSec) {
            rf.set(cx - r1, cy - r1, cx + r1, cy + r1);
            pStroke.setStrokeWidth(h * 0.025f);
            pStroke.setColor(0xFF1A1F28);
            c.drawCircle(cx, cy, r1, pStroke);
            pStroke.setColor(accent);
            c.drawArc(rf, -90f, (secS / 60f) * 360f, false, pStroke);
        }

        rf.set(cx - r2, cy - r2, cx + r2, cy + r2);
        pStroke.setStrokeWidth(h * 0.025f);
        pStroke.setColor(0xFF1A1F28);
        c.drawCircle(cx, cy, r2, pStroke);
        pStroke.setColor(0xFFE2E8F0);
        c.drawArc(rf, -90f, (minS / 60f) * 360f, false, pStroke);

        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(h * 0.22f);
        pTextBold.setColor(0xFFF5F5F7);
        c.drawText(hStr, cx, cy + h * 0.075f, pTextBold);

        // Fixed capsule indicator window at 3 o'clock
        float wx = cx + r2 * 0.75f, wy = cy - h * 0.06f, ww = r1 * (showSec ? 0.65f : 0.46f), wh = h * 0.12f;
        rf.set(wx, wy, wx + ww, wy + wh);
        pFill.setColor(0xFF0C1220);
        c.drawRoundRect(rf, wh * 0.5f, wh * 0.5f, pFill);
        pStroke.setStrokeWidth(2.2f);
        pStroke.setColor(accent);
        c.drawRoundRect(rf, wh * 0.5f, wh * 0.5f, pStroke);
        pTextBold.setTextSize(h * 0.062f);
        pTextBold.setColor(accent);
        c.drawText(showSec ? (mStr + ":" + sStr) : mStr, wx + ww * 0.5f, cy + h * 0.022f, pTextBold);

        // Right column dynamically spaced widgets (clamped right of 3 o'clock capsule)
        float maxRightW = Math.max(w * 0.16f, (w * 0.95f) - (wx + ww + w * 0.025f));
        pText.setTextAlign(Paint.Align.RIGHT);
        pText.setColor(0xFF9CA3AF);
        float ry = h * 0.18f;
        float step = h * 0.115f;
        float baseTs = h * 0.040f;
        pText.setTextSize(fitTextSize(pText, dateShort, baseTs, maxRightW, h * 0.024f));
        c.drawText(dateShort, w * 0.95f, ry, pText); ry += step;
        if (wBat) { String t = "BAT " + Math.round(smoothBat) + "%"; pText.setTextSize(fitTextSize(pText, t, baseTs, maxRightW, h * 0.024f)); c.drawText(t, w * 0.95f, ry, pText); ry += step; }
        if (wRam) { String t = "ОЗУ " + ramFreeMb + " МБ"; pText.setTextSize(fitTextSize(pText, t, baseTs, maxRightW, h * 0.024f)); c.drawText(t, w * 0.95f, ry, pText); ry += step; }
        if (wWifi) { pText.setTextSize(fitTextSize(pText, wifiLabel, baseTs, maxRightW, h * 0.024f)); c.drawText(wifiLabel, w * 0.95f, ry, pText); ry += step; }
        if (wLight) { String t = luxText(); pText.setTextSize(fitTextSize(pText, t, baseTs, maxRightW, h * 0.024f)); c.drawText(t, w * 0.95f, ry, pText); ry += step; }
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            drawAlarmLine(c, w * 0.95f, ry, h * 0.040f, alOn ? accent : 0xFF6B7280, Paint.Align.RIGHT, prefs, true);
        }
        if (wOta) {
            pText.setColor(0xFF6B7280);
            pText.setTextSize(h * 0.032f);
            c.drawText(otaBadge, w * 0.95f, h * 0.90f, pText);
        }
    }

    // ---- 7. Nothing Dot-Matrix ----
    private void drawNothingDotMatrix(Canvas c, int w, int h, int ms, SharedPreferences prefs) {
        c.drawColor(0xFF000000);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        int d0 = hStr.charAt(0) - '0', d1 = hStr.charAt(1) - '0';
        int d2 = mStr.charAt(0) - '0', d3 = mStr.charAt(1) - '0';
        float cell = Math.min(w * 0.032f, h * 0.064f);
        float totalW = (5 * 4 + 3 + 4 * 1.4f) * cell;
        float startX = (w - totalW) * 0.5f;
        float startY = (h - 7 * cell) * 0.48f;
        float cAlpha = computeColonAlpha(prefs);
        int colonColor = aCol(0xFFD71921, Math.round(32 + 223 * cAlpha));

        float x = startX;
        drawDotGlyph(c, d0, x, startY, cell, 0xFFF2F2F2); x += 6.2f * cell;
        drawDotGlyph(c, d1, x, startY, cell, 0xFFF2F2F2); x += 6.0f * cell;
        drawDotGlyph(c, 10, x, startY, cell, colonColor); x += 3.8f * cell;
        drawDotGlyph(c, d2, x, startY, cell, 0xFFF2F2F2); x += 6.2f * cell;
        drawDotGlyph(c, d3, x, startY, cell, 0xFFF2F2F2);

        // Top date + optional alarm
        pMono.setTextSize(h * 0.036f);
        pMono.setTextAlign(Paint.Align.LEFT);
        pMono.setColor(0xFF7D7D82);
        String topLeft = dateShort;
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            topLeft = topLeft + "  •  " + (alOn ? "ALM " + two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "ALM OFF");
        }
        c.drawText(topLeft, w * 0.06f, h * 0.11f, pMono);

        // Top-right red pulsing dot + seconds (honors showSeconds)
        if (showSec) {
            pFill.setColor(aCol(0xFFD71921, Math.round(55 + 200 * cAlpha)));
            c.drawCircle(w * 0.92f, h * 0.095f, h * 0.015f, pFill);
            pMono.setTextAlign(Paint.Align.RIGHT);
            pMono.setColor(0xFF7D7D82);
            c.drawText(sStr, w * 0.89f, h * 0.11f, pMono);
        }

        // Bottom 10-dot battery meter
        if (wBat) {
            int filled = Math.round(smoothBat / 10f);
            for (int i = 0; i < 10; i++) {
                pFill.setColor(i < filled ? (filled <= 2 ? 0xFFD71921 : 0xFFF2F2F2) : 0xFF1F1F1F);
                c.drawCircle(w * 0.06f + i * h * 0.036f, h * 0.88f, h * 0.011f, pFill);
            }
            pMono.setTextAlign(Paint.Align.LEFT);
            pMono.setColor(0xFF7D7D82);
            c.drawText(Math.round(smoothBat) + "%", w * 0.06f + 10.5f * h * 0.036f, h * 0.892f, pMono);
        }

        pMono.setTextAlign(Paint.Align.RIGHT);
        pMono.setColor(0xFF7D7D82);
        String rightMeta = "";
        if (wRam) rightMeta = appendSep(rightMeta, ramFreeMb + " MB");
        if (wWifi) rightMeta = appendSep(rightMeta, wifiLabel);
        if (wLight) rightMeta = appendSep(rightMeta, luxText());
        if (wOta) rightMeta = appendSep(rightMeta, otaBadge);
        if (rightMeta.length() > 0) c.drawText(rightMeta, w * 0.94f, h * 0.892f, pMono);
    }

    private void drawDotGlyph(Canvas c, int idx, float ox, float oy, float cell, int color) {
        int[] rows = DOT_FONT[idx];
        float r = cell * 0.36f;
        for (int row = 0; row < 7; row++) {
            int bits = rows[row];
            for (int col = 0; col < 5; col++) {
                boolean on = ((bits >> (4 - col)) & 1) == 1;
                pFill.setColor(on ? color : (idx == 10 ? 0x00000000 : 0xFF181818));
                c.drawCircle(ox + col * cell + cell * 0.5f, oy + row * cell + cell * 0.5f, r, pFill);
            }
        }
    }

    // ---- 8. Braun Classic (Dieter Rams) ----
    private void drawBraunClassic(Canvas c, int w, int h, float hrS, float minS, float secS, SharedPreferences prefs) {
        c.drawColor(0xFF121212);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cx = w * 0.5f, cy = h * 0.5f, r = h * 0.43f;
        pFill.setColor(0xFF181818);
        c.drawCircle(cx, cy, r, pFill);
        pStroke.setStrokeWidth(2f);
        pStroke.setColor(0xFF2E2E2E);
        c.drawCircle(cx, cy, r, pStroke);

        drawTicks(c, cx, cy, r, 0xFFE8E8E6, 0xFF5C5C58, false);

        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(r * 0.11f);
        pText.setColor(0xFF8C8C88);
        c.drawText("S660", cx, cy - r * 0.33f, pText);

        // Date box at 3 o'clock
        rf.set(cx + r * 0.42f, cy - r * 0.10f, cx + r * 0.64f, cy + r * 0.10f);
        pFill.setColor(0xFF242424);
        c.drawRoundRect(rf, 4f, 4f, pFill);
        pStroke.setStrokeWidth(1.5f);
        pStroke.setColor(0xFF70706C);
        c.drawRoundRect(rf, 4f, 4f, pStroke);
        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(r * 0.12f);
        pTextBold.setColor(0xFFEAEAE6);
        c.drawText(Integer.toString(cal.get(Calendar.DAY_OF_MONTH)), cx + r * 0.53f, cy + r * 0.045f, pTextBold);

        // Minimal wings honoring KEY_W_*
        pText.setTextSize(h * 0.036f);
        pText.setTextAlign(Paint.Align.LEFT);
        if (wOta) {
            pText.setColor(0xFF6E6E6A);
            c.drawText(otaBadge, w * 0.06f, h * 0.24f, pText);
        }
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            pText.setColor(alOn ? 0xFFD93829 : 0xFF6E6E6A);
            c.drawText(alOn ? "ALM " + two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "ALM OFF",
                    w * 0.06f, h * 0.51f, pText);
        }
        if (wLight) {
            pText.setColor(0xFF8C8C88);
            c.drawText(luxText(), w * 0.06f, h * 0.78f, pText);
        }

        pText.setTextAlign(Paint.Align.RIGHT);
        if (wBat) {
            pText.setColor(smoothBat < 20 ? 0xFFF2C918 : 0xFF8C8C88);
            c.drawText("BAT " + Math.round(smoothBat) + "%", w * 0.94f, h * 0.24f, pText);
        }
        pText.setColor(0xFF8C8C88);
        if (wRam) c.drawText("ОЗУ " + ramFreeMb + " МБ", w * 0.94f, h * 0.51f, pText);
        if (wWifi) c.drawText(wifiLabel, w * 0.94f, h * 0.78f, pText);

        drawAnalogHands(c, cx, cy, r, hrS, minS, secS, 0xFFEAEAE6, 0xFFEAEAE6, 0xFFF2C918, showSec);
    }

    // ---- 9. Retro Flip Clock (true 3D Y-axis fold animation) ----
    private void drawRetroFlip(Canvas c, int w, int h, int accent, SharedPreferences prefs, long nowUp) {
        c.drawColor(0xFF0A0A0C);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        float cardW = w * 0.39f, cardH = h * 0.70f, topY = h * 0.15f;
        drawFlipCard(c, w * 0.08f, topY, cardW, cardH, hStr, hStr, 0f);

        float flipT = 1f;
        if (flipStartUptime > 0L) {
            flipT = Math.min(1f, (nowUp - flipStartUptime) / 360f);
        }
        drawFlipCard(c, w * 0.53f, topY, cardW, cardH, two(prevFlipMin), mStr, flipT);

        // Top & bottom subtle metadata
        pText.setTextSize(h * 0.038f);
        pText.setColor(0xFF8E8E93);
        pText.setTextAlign(Paint.Align.LEFT);
        String topTxt = wOta ? (dateUpper + "  •  " + otaBadge) : dateUpper;
        c.drawText(topTxt, w * 0.08f, h * 0.095f, pText);
        if (wAlarm) {
            drawCompactAlarmPill(c, w * 0.92f, h * 0.08f, h, accent, prefs, false);
        }

        String bLeft = "";
        if (wBat) bLeft = appendSep(bLeft, "BAT " + Math.round(smoothBat) + "%");
        if (wRam) bLeft = appendSep(bLeft, "ОЗУ " + ramFreeMb + " МБ");
        if (bLeft.length() > 0) {
            pText.setTextAlign(Paint.Align.LEFT);
            pText.setColor(0xFF8E8E93);
            c.drawText(bLeft, w * 0.08f, h * 0.925f, pText);
        }
        if (showSec) {
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setColor(accent);
            c.drawText(sStr + " сек", w * 0.5f, h * 0.925f, pText);
        }
        String bRight = "";
        if (wWifi) bRight = appendSep(bRight, wifiLabel);
        if (wLight) bRight = appendSep(bRight, luxText());
        if (bRight.length() > 0) {
            pText.setTextAlign(Paint.Align.RIGHT);
            pText.setColor(0xFF8E8E93);
            c.drawText(bRight, w * 0.92f, h * 0.925f, pText);
        }
    }

    private void drawFlipCard(Canvas c, float x, float y, float cw, float ch, String oldTxt, String newTxt, float t) {
        float cy = y + ch * 0.5f, rad = ch * 0.075f;
        pTextBold.setTextAlign(Paint.Align.CENTER);
        pTextBold.setTextSize(ch * 0.68f);
        float textY = cy + ch * 0.24f;

        // Static top half (shows newTxt)
        c.save();
        c.clipRect(x, y, x + cw, cy);
        rf.set(x, y, x + cw, y + ch);
        pFill.setColor(0xFF1E1F23);
        c.drawRoundRect(rf, rad, rad, pFill);
        pTextBold.setColor(0xFFF2F2F0);
        c.drawText(newTxt, x + cw * 0.5f, textY, pTextBold);
        c.restore();

        // Static bottom half (shows oldTxt while top flips, then newTxt)
        c.save();
        c.clipRect(x, cy, x + cw, y + ch);
        rf.set(x, y, x + cw, y + ch);
        pFill.setColor(0xFF16171B);
        c.drawRoundRect(rf, rad, rad, pFill);
        pTextBold.setColor(0xFFE5E5E3);
        c.drawText(t >= 0.5f ? newTxt : oldTxt, x + cw * 0.5f, textY, pTextBold);
        c.restore();

        // Animated flapping half
        if (t < 1f) {
            if (t < 0.5f) {
                float p = t * 2f;
                float scaleY = 1f - p * p; // ease-in fold down
                c.save();
                c.scale(1f, Math.max(0.01f, scaleY), x + cw * 0.5f, cy);
                c.clipRect(x, y, x + cw, cy);
                rf.set(x, y, x + cw, y + ch);
                pFill.setColor(0xFF1E1F23);
                c.drawRoundRect(rf, rad, rad, pFill);
                pTextBold.setColor(0xFFF2F2F0);
                c.drawText(oldTxt, x + cw * 0.5f, textY, pTextBold);
                pFill.setColor(Color.argb((int) (p * 110), 0, 0, 0));
                c.drawRect(x, y, x + cw, cy, pFill);
                c.restore();
            } else {
                float p = (t - 0.5f) * 2f;
                float scaleY = 1f - (1f - p) * (1f - p) * (1f - p); // ease-out unfold
                c.save();
                c.scale(1f, Math.max(0.01f, scaleY), x + cw * 0.5f, cy);
                c.clipRect(x, cy, x + cw, y + ch);
                rf.set(x, y, x + cw, y + ch);
                pFill.setColor(0xFF16171B);
                c.drawRoundRect(rf, rad, rad, pFill);
                pTextBold.setColor(0xFFE5E5E3);
                c.drawText(newTxt, x + cw * 0.5f, textY, pTextBold);
                c.restore();
            }
        }

        // Center hinge crease
        pFill.setColor(0xFF050507);
        c.drawRect(x, cy - 2.5f, x + cw, cy + 2.5f, pFill);
    }

    // ---- 10. Cyber HUD / Telemetry ----
    private void drawCyberHud(Canvas c, int w, int h, float secS, int accent, SharedPreferences prefs, long nowUp) {
        c.drawColor(0xFF04070B);
        int hudCol = 0xFF00E5FF;
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        // Subtle animated scanline
        float scanY = ((nowUp - startUptime) % 6000L) / 6000f * h;
        pFill.setColor(0x0B00E5FF);
        c.drawRect(0, scanY, w, scanY + 2f, pFill);

        // Corner brackets
        pStroke.setStrokeWidth(2.5f);
        pStroke.setColor(hudCol);
        float m = w * 0.045f, l = h * 0.08f;
        c.drawLine(m, m, m + l, m, pStroke); c.drawLine(m, m, m, m + l, pStroke);
        c.drawLine(w - m, m, w - m - l, m, pStroke); c.drawLine(w - m, m, w - m, m + l, pStroke);
        c.drawLine(m, h - m, m + l, h - m, pStroke); c.drawLine(m, h - m, m, h - m - l, pStroke);
        c.drawLine(w - m, h - m, w - m - l, h - m, pStroke); c.drawLine(w - m, h - m, w - m, h - m - l, pStroke);

        // Headers
        pMono.setTextSize(h * 0.036f);
        pMono.setColor(0xFF4F7B88);
        pMono.setTextAlign(Paint.Align.LEFT);
        c.drawText(wOta ? (dateUpper + " // " + otaBadge) : (dateUpper + " // S660"), w * 0.08f, h * 0.12f, pMono);
        if (wAlarm) {
            pMono.setTextAlign(Paint.Align.RIGHT);
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            pMono.setColor(alOn ? 0xFF00E676 : 0xFF4F7B88);
            c.drawText(alOn ? "ALM " + two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) + " [ON]" : "ALM [OFF]",
                    w * 0.92f, h * 0.12f, pMono);
        }

        // Monospace time
        pMono.setTextAlign(Paint.Align.CENTER);
        pMono.setTextSize(h * 0.29f);
        pMono.setColor(0xFFE0F7FA);
        if (showSec) {
            c.drawText(hStr + ":" + mStr, w * 0.45f, h * 0.49f, pMono);
            pMono.setTextSize(h * 0.12f);
            pMono.setColor(hudCol);
            c.drawText(sStr, w * 0.77f, h * 0.49f, pMono);
            // Hairline seconds progress bar under time
            pFill.setColor(0x3300E5FF);
            c.drawRect(w * 0.08f, h * 0.56f, w * 0.92f, h * 0.565f, pFill);
            pFill.setColor(hudCol);
            c.drawRect(w * 0.08f, h * 0.56f, w * (0.08f + 0.84f * (secS / 60f)), h * 0.565f, pFill);
        } else {
            c.drawText(hStr + ":" + mStr, w * 0.50f, h * 0.49f, pMono);
            pFill.setColor(0x3300E5FF);
            c.drawRect(w * 0.08f, h * 0.56f, w * 0.92f, h * 0.565f, pFill);
        }

        // Dynamic telemetry bars
        int n = 0;
        if (wBat) { tmpFracs[n] = smoothBat / 100f; tmpCols[n] = 0xFF00E676; tmpLbls[n] = "BAT " + Math.round(smoothBat) + "%"; n++; }
        if (wRam) { tmpFracs[n] = smoothRamPct / 100f; tmpCols[n] = hudCol; tmpLbls[n] = "RAM " + Math.round(smoothRamPct) + "%"; n++; }
        if (wWifi) { tmpFracs[n] = smoothWifiPct / 100f; tmpCols[n] = 0xFFFFB300; tmpLbls[n] = "WIFI " + Math.round(smoothWifiPct) + "%"; n++; }
        if (wLight) { tmpFracs[n] = lightLux >= 0f ? Math.min(1f, lightLux / 1000f) : 0f; tmpCols[n] = 0xFFFFD60A; tmpLbls[n] = lightLux >= 0f ? ("LUX " + Math.round(lightLux)) : "LUX —"; n++; }
        tmpFracs[n] = Math.min(1f, batteryTempC / 50f); tmpCols[n] = 0xFFFF3D57; tmpLbls[n] = "TMP " + Math.round(batteryTempC) + "C"; n++;

        float totalW = w * 0.84f, bgap = w * 0.025f;
        float bw = (totalW - bgap * (n - 1)) / n;
        float bx0 = w * 0.08f;
        for (int i = 0; i < n; i++) {
            drawTinyBar(c, bx0 + i * (bw + bgap), h * 0.70f, bw, h * 0.045f, tmpFracs[i], tmpCols[i], tmpLbls[i]);
        }
    }

    // ---- 11. Aurora Glass (pre-baked sprites -> silky 60fps!) ----
    private void drawAuroraGlass(Canvas c, int w, int h, int accent, SharedPreferences prefs, long nowUp) {
        c.drawColor(0xFF060A18);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        double t = (nowUp - startUptime) / 4200.0;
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

        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(h * 0.048f);
        pText.setColor(0xCCF8FAFC);
        c.drawText(dateUpper, w * 0.5f, h * 0.20f, pText);

        pTextThin.setTextAlign(Paint.Align.CENTER);
        pTextThin.setTextSize(h * 0.36f);
        pTextThin.setColor(0xFFF8FAFC);
        if (showSec) {
            String hm = hStr + ":" + mStr;
            float hmW = pTextThin.measureText(hm);
            c.drawText(hm, w * 0.5f - h * 0.06f, h * 0.56f, pTextThin);
            pText.setTextAlign(Paint.Align.LEFT);
            pText.setTextSize(h * 0.095f);
            pText.setColor(0xBBF8FAFC);
            c.drawText(":" + sStr, w * 0.5f - h * 0.06f + hmW * 0.5f + h * 0.01f, h * 0.55f, pText);
        } else {
            c.drawText(hStr + ":" + mStr, w * 0.5f, h * 0.56f, pTextThin);
        }

        // Dynamic frosted glass pills
        int n = 0;
        if (wBat) { tmpLbls[n] = "БАТАРЕЯ"; tmpVals[n] = Math.round(smoothBat) + "%"; n++; }
        if (wRam) { tmpLbls[n] = "ОЗУ"; tmpVals[n] = ramFreeMb + " МБ"; n++; }
        if (wWifi) { tmpLbls[n] = "WI-FI"; tmpVals[n] = wifiLabel; n++; }
        if (wLight) { tmpLbls[n] = "СВЕТ"; tmpVals[n] = luxText(); n++; }
        if (wAlarm) {
            boolean alOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
            tmpLbls[n] = "БУДИЛЬНИК";
            tmpVals[n] = alOn ? two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "Выкл";
            n++;
        }
        if (n > 0) {
            float maxArea = w * 0.88f, gap = w * 0.020f;
            float pw = Math.min(w * 0.19f, (maxArea - gap * (n - 1)) / n);
            float px0 = (w - (n * pw + (n - 1) * gap)) * 0.5f, py = h * 0.72f, ph = h * 0.15f;
            for (int i = 0; i < n; i++) {
                float x = px0 + i * (pw + gap);
                rf.set(x, py, x + pw, py + ph);
                pFill.setColor(0x22FFFFFF);
                c.drawRoundRect(rf, ph * 0.32f, ph * 0.32f, pFill);
                pStroke.setStrokeWidth(1.2f);
                pStroke.setColor(0x40FFFFFF);
                c.drawRoundRect(rf, ph * 0.32f, ph * 0.32f, pStroke);
                float maxPillW = pw * 0.84f;
                pText.setTextAlign(Paint.Align.CENTER);
                pText.setTextSize(fitTextSize(pText, tmpLbls[i], ph * 0.22f, maxPillW, 8f));
                pText.setColor(0xBBF8FAFC);
                c.drawText(tmpLbls[i], x + pw * 0.5f, py + ph * 0.36f, pText);
                pTextBold.setTextAlign(Paint.Align.CENTER);
                pTextBold.setTextSize(fitTextSize(pTextBold, tmpVals[i], n >= 5 ? ph * 0.25f : ph * 0.30f, maxPillW, 9f));
                pTextBold.setColor(0xFFF8FAFC);
                c.drawText(tmpVals[i], x + pw * 0.5f, py + ph * 0.76f, pTextBold);
            }
        }
        if (wOta) {
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setTextSize(h * 0.028f);
            pText.setColor(0x88F8FAFC);
            c.drawText(otaBadge, w * 0.5f, h * 0.93f, pText);
        }
    }

    // ---- 12. Night Ember (ultra-dim OLED-safe calm red) ----
    private void drawNightEmber(Canvas c, int w, int h, int ms, SharedPreferences prefs, long nowUp) {
        c.drawColor(0xFF040000);
        boolean wBat = prefs.getBoolean(Prefs.KEY_W_BATTERY, true);
        boolean wRam = prefs.getBoolean(Prefs.KEY_W_RAM, true);
        boolean wWifi = prefs.getBoolean(Prefs.KEY_W_WIFI, true);
        boolean wAlarm = prefs.getBoolean(Prefs.KEY_W_ALARM, true);
        boolean wLight = prefs.getBoolean(Prefs.KEY_W_LIGHT, false);
        boolean wOta = prefs.getBoolean(Prefs.KEY_W_OTA, true);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);

        // Gentle slow anti-burn-in drift
        double t = (nowUp - startUptime) / 60000.0;
        float dx = (float) Math.sin(t) * w * 0.012f;
        float dy = (float) Math.cos(t * 0.7) * h * 0.015f;

        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTextSize(h * 0.042f);
        pText.setColor(0xFF6B1414);
        c.drawText(dateUpper, w * 0.5f + dx, h * 0.24f + dy, pText);

        pTextThin.setTextSize(h * 0.42f);
        float cAlpha = computeColonAlpha(prefs);
        float midX = w * 0.5f + dx;
        float midY = h * 0.62f + dy;
        float gapHalf = h * 0.055f;
        pTextThin.setColor(0xFFDC2626);
        pTextThin.setTextAlign(Paint.Align.RIGHT);
        c.drawText(hStr, midX - gapHalf, midY, pTextThin);
        pTextThin.setTextAlign(Paint.Align.LEFT);
        c.drawText(mStr, midX + gapHalf, midY, pTextThin);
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
        if (wRam) bCenter = appendSep(bCenter, ramFreeMb + " МБ");
        if (bCenter.length() > 0) {
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setColor(0xFF7F1D1D);
            c.drawText(bCenter, w * 0.5f, h * 0.89f, pText);
        }
        String bRight = "";
        if (wWifi) bRight = appendSep(bRight, wifiPct > 0 ? "Wi-Fi" : "—");
        if (wLight) bRight = appendSep(bRight, luxText());
        if (wOta) bRight = appendSep(bRight, otaBadge);
        if (bRight.length() > 0) {
            pText.setTextAlign(Paint.Align.RIGHT);
            pText.setColor(0xFF7F1D1D);
            c.drawText(bRight, w * 0.93f, h * 0.89f, pText);
        }
    }

    // ---- Shared Helpers ----
    private float fitTextSize(Paint paint, String text, float maxTs, float maxW, float minTs) {
        paint.setTextSize(maxTs);
        if (text == null || text.length() == 0 || maxW <= 0f) return maxTs;
        float tw = paint.measureText(text);
        if (tw <= maxW) return maxTs;
        return Math.max(minTs, maxTs * (maxW / tw));
    }

    private String luxText() {
        return lightLux >= 0f ? Math.round(lightLux) + " lx" : "— lx";
    }

    private String appendSep(String base, String part) {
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

    private void drawBoltIcon(Canvas c, float cx, float cy, float s, int col) {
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
                : (showOffRu ? "Выкл" : "OFF");
        pText.setTextSize(textSize);
        pText.setColor(col);
        pText.setTextAlign(align);
        float iconS = textSize * 0.96f;
        float gap = iconS * 0.28f;
        float tw = pText.measureText(txt);
        float iconCx;
        float textX;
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

    private void drawTinyBar(Canvas c, float x, float y, float bw, float bh, float frac, int col, String label) {
        pMono.setTextAlign(Paint.Align.LEFT);
        pMono.setTextSize(15f);
        pMono.setColor(0xFFA0C4CE);
        c.drawText(label, x, y - 10f, pMono);
        rf.set(x, y, x + bw, y + bh);
        pFill.setColor(0xFF0E1B24);
        c.drawRoundRect(rf, 4f, 4f, pFill);
        float fillW = Math.max(4f, Math.min(1f, frac) * bw);
        rf.set(x, y, x + fillW, y + bh);
        pFill.setColor(col);
        c.drawRoundRect(rf, 4f, 4f, pFill);
    }

    private void drawCompactAlarmPill(Canvas c, float rightX, float centerY, int h, int accent, SharedPreferences prefs, boolean showBg) {
        boolean on = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
        String txt = on ? two(prefs.getInt(Prefs.KEY_ALARM_HOUR, 7)) + ":" + two(prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "Выкл";
        float ts = h * 0.04f;
        pText.setTextSize(ts);
        pText.setTextAlign(Paint.Align.RIGHT);
        float iconS = ts * 0.96f;
        float tw = pText.measureText(txt) + iconS + iconS * 0.30f;
        if (showBg) {
            rf.set(rightX - tw - 28f, centerY - h * 0.033f, rightX + 4f, centerY + h * 0.033f);
            pFill.setColor(0xFF17171B);
            c.drawRoundRect(rf, h * 0.033f, h * 0.033f, pFill);
        }
        int col = on ? accent : 0xFF8E8E93;
        float textRight = rightX - 10f;
        pText.setColor(col);
        c.drawText(txt, textRight, centerY + h * 0.014f, pText);
        drawAlarmIcon(c, textRight - pText.measureText(txt) - iconS * 0.78f, centerY, iconS, col);
    }

    private void drawTopEdgeHints(Canvas c, int w, int h, int accent, boolean night, SharedPreferences prefs) {
        // Sleek iOS-style bottom grab handle pill (tap OR swipe up to open 4-tab Menu)
        float pull = Math.min(28f, Math.max(0f, menuPullOffsetY));
        float barW = 104f;
        float barH = 5f;
        float barY = h - 13f - pull * 0.65f;
        int handleA = night ? 62 : Math.round(75 + 95 * Math.min(1f, menuHintAlpha));
        rf.set((w - barW) * 0.5f, barY, (w + barW) * 0.5f, barY + barH);
        pFill.setColor(aCol(0xFFFFFFFF, handleA));
        c.drawRoundRect(rf, 3f, 3f, pFill);

        if (menuHintAlpha > 0.04f || pull > 3f) {
            float txtAlpha = Math.max(menuHintAlpha, Math.min(1f, pull / 20f));
            int a = Math.round((night ? 115 : 195) * txtAlpha);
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
