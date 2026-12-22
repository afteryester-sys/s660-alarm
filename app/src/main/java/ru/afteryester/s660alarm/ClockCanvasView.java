package ru.afteryester.s660alarm;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

public class ClockCanvasView extends View {
    // Live metrics pushed from MainActivity
    public int batteryPct = -1;
    public boolean batteryCharging = false;
    public float batteryTempC = 0f;
    public int ramFreeMb = 0;
    public int ramTotalMb = 0;
    public String wifiLabel = "Нет Wi-Fi";
    public float lightLux = -1f;
    public String otaBadge = "v1.0.0";
    public String toastBanner = null;
    public long toastUntilMs = 0L;
    public float brightnessHudAlpha = 0f;
    public int brightnessHudPct = 50;

    private final Paint pTime = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pSub = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pMetric = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pCard = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pArcBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pArc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pHand = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rectF = new RectF();
    private final SimpleDateFormat fmtDate = new SimpleDateFormat("EEEE, d MMMM", new Locale("ru"));

    private long startMs = System.currentTimeMillis();

    public ClockCanvasView(Context context) {
        super(context);
        pTime.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        pTime.setTextAlign(Paint.Align.CENTER);

        pSub.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        pSub.setTextAlign(Paint.Align.CENTER);

        pMetric.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        pMetric.setTextAlign(Paint.Align.CENTER);

        pCard.setStyle(Paint.Style.FILL);
        pBorder.setStyle(Paint.Style.STROKE);
        pBorder.setStrokeWidth(1.5f);

        pArcBg.setStyle(Paint.Style.STROKE);
        pArcBg.setStrokeCap(Paint.Cap.ROUND);
        pArc.setStyle(Paint.Style.STROKE);
        pArc.setStrokeCap(Paint.Cap.ROUND);

        pHand.setStrokeCap(Paint.Cap.ROUND);
        pGlow.setStyle(Paint.Style.FILL);
    }

    private int alphaColor(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        SharedPreferences prefs = Prefs.get(getContext());
        int face = prefs.getInt(Prefs.KEY_FACE, 0);
        boolean night = prefs.getBoolean(Prefs.KEY_NIGHT_MODE, false);
        boolean showSec = prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true);
        int accent = Prefs.getAccentColor(getContext());

        // Background gradient (pure deep dark for bedtime)
        if (night || face == 3) {
            canvas.drawColor(0xFF050101);
        } else {
            Shader bg = new LinearGradient(0, 0, w, h,
                    new int[] { 0xFF050811, 0xFF0A1220, 0xFF050811 },
                    null, Shader.TileMode.CLAMP);
            pGlow.setShader(bg);
            canvas.drawRect(0, 0, w, h, pGlow);
            pGlow.setShader(null);
        }

        Calendar cal = Calendar.getInstance();
        int hr = cal.get(Calendar.HOUR_OF_DAY);
        int mn = cal.get(Calendar.MINUTE);
        int sc = cal.get(Calendar.SECOND);
        int ms = cal.get(Calendar.MILLISECOND);
        float secSmooth = sc + ms / 1000f;
        float minSmooth = mn + secSmooth / 60f;
        float hrSmooth = (hr % 12) + minSmooth / 60f;

        // Subtle ambient breathing glow behind clock (smooth radial gradient)
        if (!night && face != 3) {
            float pulse = 0.5f + 0.5f * (float) Math.sin((System.currentTimeMillis() - startMs) / 2200.0);
            float rad = h * (0.46f + pulse * 0.05f);
            android.graphics.RadialGradient rg = new android.graphics.RadialGradient(
                    w * 0.5f, h * 0.44f, rad,
                    new int[] { alphaColor(accent, (int) (36 + pulse * 18)), alphaColor(accent, 0) },
                    null, Shader.TileMode.CLAMP);
            pGlow.setShader(rg);
            canvas.drawCircle(w * 0.5f, h * 0.44f, rad, pGlow);
            pGlow.setShader(null);
        }

        // Draw selected watch face
        if (face == 0) {
            drawDigitalNeon(canvas, w, h, hr, mn, sc, ms, accent, showSec);
        } else if (face == 1) {
            drawAnalogChrono(canvas, w, h, hrSmooth, minSmooth, secSmooth, hr, mn, accent);
        } else if (face == 2) {
            drawOrbitFace(canvas, w, h, hrSmooth, minSmooth, secSmooth, hr, mn, sc, accent);
        } else {
            drawMinimalNight(canvas, w, h, hr, mn, sc, ms, accent);
        }

        // Top subtle face indicator dots + gear hint
        drawTopBar(canvas, w, h, face, accent, night, prefs);

        // Bottom customizable metrics widgets bar
        drawMetricsBar(canvas, w, h, accent, night, prefs);

        // Brightness HUD overlay when swiping up/down
        if (brightnessHudAlpha > 0.01f) {
            drawBrightnessHud(canvas, w, h, accent);
        }

        // Toast banner
        if (toastBanner != null && System.currentTimeMillis() < toastUntilMs) {
            pCard.setColor(0xCC111827);
            float bw = Math.min(w * 0.7f, pSub.measureText(toastBanner) + 64f);
            rectF.set((w - bw) / 2f, 22f, (w + bw) / 2f, 70f);
            canvas.drawRoundRect(rectF, 24f, 24f, pCard);
            pBorder.setColor(alphaColor(accent, 140));
            canvas.drawRoundRect(rectF, 24f, 24f, pBorder);
            pSub.setColor(0xFFFFFFFF);
            pSub.setTextSize(22f);
            canvas.drawText(toastBanner, w / 2f, 54f, pSub);
        }

        // Schedule next frame (~25 FPS for smooth analog/orbit, ~4 FPS for digital)
        long delay = (face == 1 || face == 2 || brightnessHudAlpha > 0.01f) ? 33L : 250L;
        postInvalidateDelayed(delay);
    }

    private void drawDigitalNeon(Canvas canvas, int w, int h, int hr, int mn, int sc, int ms, int accent, boolean showSec) {
        String hStr = String.format(Locale.US, "%02d", hr);
        String mStr = String.format(Locale.US, "%02d", mn);
        float colonAlpha = (ms < 500) ? 1f : 0.32f;

        float timeSize = h * 0.44f;
        pTime.setTextSize(timeSize);
        float cy = h * 0.50f;

        // Soft aligned glow layer
        float leftX = w / 2f - timeSize * 0.68f;
        float rightX = w / 2f + timeSize * 0.68f;
        pTime.setColor(alphaColor(accent, 42));
        canvas.drawText(hStr, leftX, cy + 4f, pTime);
        canvas.drawText(mStr, rightX, cy + 4f, pTime);

        // Main digits
        pTime.setColor(0xFFF8FAFC);
        canvas.drawText(hStr, leftX, cy, pTime);
        canvas.drawText(mStr, rightX, cy, pTime);

        // Animated colon
        pTime.setColor(alphaColor(accent, (int) (colonAlpha * 255)));
        canvas.drawText(":", w / 2f, cy - timeSize * 0.06f, pTime);

        // Seconds pill
        if (showSec) {
            pSub.setTextSize(h * 0.075f);
            pSub.setColor(accent);
            canvas.drawText(String.format(Locale.US, ":%02d", sc), w / 2f + timeSize * 1.48f, cy - timeSize * 0.02f, pSub);
        }

        // Date
        pSub.setTextSize(h * 0.055f);
        pSub.setColor(0xFFB6C2D4);
        String dateText = capitalize(fmtDate.format(Calendar.getInstance().getTime()));
        canvas.drawText(dateText, w / 2f, cy + h * 0.135f, pSub);

        // Thin progress line for current minute
        float barW = w * 0.44f;
        float barX = (w - barW) / 2f;
        float barY = cy + h * 0.18f;
        pArcBg.setStrokeWidth(4f);
        pArcBg.setColor(alphaColor(accent, 45));
        canvas.drawLine(barX, barY, barX + barW, barY, pArcBg);
        pArc.setStrokeWidth(4f);
        pArc.setColor(accent);
        canvas.drawLine(barX, barY, barX + barW * ((sc + ms / 1000f) / 60f), barY, pArc);
    }

    private void drawAnalogChrono(Canvas canvas, int w, int h, float hrSmooth, float minSmooth, float secSmooth, int hr, int mn, int accent) {
        float cx = w * 0.5f;
        float cy = h * 0.45f;
        float r = Math.min(w, h) * 0.34f;

        // Outer dial ring
        pArcBg.setStrokeWidth(3f);
        pArcBg.setColor(alphaColor(accent, 60));
        canvas.drawCircle(cx, cy, r, pArcBg);

        // Day progress arc
        rectF.set(cx - r - 12f, cy - r - 12f, cx + r + 12f, cy + r + 12f);
        pArc.setStrokeWidth(5f);
        pArc.setColor(alphaColor(accent, 190));
        float daySweep = ((hr + mn / 60f) / 24f) * 360f;
        canvas.drawArc(rectF, -90f, daySweep, false, pArc);

        // Tick marks
        for (int i = 0; i < 60; i++) {
            double ang = Math.toRadians(i * 6 - 90);
            boolean major = (i % 5 == 0);
            float r1 = r - (major ? 18f : 9f);
            float r2 = r - 3f;
            pHand.setStrokeWidth(major ? 3.5f : 1.5f);
            pHand.setColor(major ? 0xFFE2E8F0 : alphaColor(0xFF94A3B8, 120));
            canvas.drawLine(
                    cx + (float) Math.cos(ang) * r1,
                    cy + (float) Math.sin(ang) * r1,
                    cx + (float) Math.cos(ang) * r2,
                    cy + (float) Math.sin(ang) * r2,
                    pHand
            );
        }

        // Digital insert
        pSub.setTextSize(r * 0.22f);
        pSub.setColor(alphaColor(0xFFE2E8F0, 175));
        canvas.drawText(String.format(Locale.US, "%02d:%02d", hr, mn), cx, cy + r * 0.44f, pSub);

        // Hour hand
        double hAng = Math.toRadians(hrSmooth * 30 - 90);
        pHand.setStrokeWidth(7f);
        pHand.setColor(0xFFF8FAFC);
        canvas.drawLine(cx, cy, cx + (float) Math.cos(hAng) * (r * 0.50f), cy + (float) Math.sin(hAng) * (r * 0.50f), pHand);

        // Minute hand
        double mAng = Math.toRadians(minSmooth * 6 - 90);
        pHand.setStrokeWidth(4.5f);
        pHand.setColor(0xFFCBD5E1);
        canvas.drawLine(cx, cy, cx + (float) Math.cos(mAng) * (r * 0.74f), cy + (float) Math.sin(mAng) * (r * 0.74f), pHand);

        // Smooth second hand
        double sAng = Math.toRadians(secSmooth * 6 - 90);
        pHand.setStrokeWidth(2.5f);
        pHand.setColor(accent);
        canvas.drawLine(cx - (float) Math.cos(sAng) * 18f, cy - (float) Math.sin(sAng) * 18f,
                cx + (float) Math.cos(sAng) * (r * 0.84f), cy + (float) Math.sin(sAng) * (r * 0.84f), pHand);

        pGlow.setColor(accent);
        canvas.drawCircle(cx, cy, 7f, pGlow);
    }

    private void drawOrbitFace(Canvas canvas, int w, int h, float hrSmooth, float minSmooth, float secSmooth, int hr, int mn, int sc, int accent) {
        float cx = w * 0.5f;
        float cy = h * 0.45f;
        float rBase = Math.min(w, h) * 0.35f;

        float[] radii = new float[] { rBase, rBase - 22f, rBase - 44f };
        float[] sweeps = new float[] {
                (secSmooth / 60f) * 360f,
                (minSmooth / 60f) * 360f,
                (hrSmooth / 12f) * 360f
        };
        int[] colors = new int[] {
                accent,
                alphaColor(accent, 185),
                0xFFE2E8F0
        };

        for (int i = 0; i < 3; i++) {
            float rr = radii[i];
            rectF.set(cx - rr, cy - rr, cx + rr, cy + rr);
            pArcBg.setStrokeWidth(11f);
            pArcBg.setColor(alphaColor(colors[i], 30));
            canvas.drawCircle(cx, cy, rr, pArcBg);

            pArc.setStrokeWidth(11f);
            pArc.setColor(colors[i]);
            canvas.drawArc(rectF, -90f, sweeps[i], false, pArc);
        }

        // Center digital clock
        pTime.setTextSize(h * 0.17f);
        pTime.setColor(0xFFF8FAFC);
        canvas.drawText(String.format(Locale.US, "%02d:%02d", hr, mn), cx, cy + h * 0.05f, pTime);

        pSub.setTextSize(h * 0.05f);
        pSub.setColor(accent);
        canvas.drawText(String.format(Locale.US, "%02d сек", sc), cx, cy + h * 0.125f, pSub);
    }

    private void drawMinimalNight(Canvas canvas, int w, int h, int hr, int mn, int sc, int ms, int accent) {
        pTime.setTextSize(h * 0.48f);
        pTime.setColor(alphaColor(accent, 195));
        String sep = (ms < 500) ? ":" : " ";
        canvas.drawText(String.format(Locale.US, "%02d%s%02d", hr, sep, mn), w / 2f, h * 0.56f, pTime);

        pSub.setTextSize(h * 0.052f);
        pSub.setColor(alphaColor(accent, 120));
        canvas.drawText(capitalize(fmtDate.format(Calendar.getInstance().getTime())), w / 2f, h * 0.70f, pSub);
    }

    private void drawTopBar(Canvas canvas, int w, int h, int face, int accent, boolean night, SharedPreferences prefs) {
        // Watchface indicator dots centered at top
        float dotSpacing = 22f;
        float startX = (w - (Prefs.FACE_NAMES.length - 1) * dotSpacing) / 2f;
        for (int i = 0; i < Prefs.FACE_NAMES.length; i++) {
            pGlow.setColor(i == face ? accent : alphaColor(0xFFFFFFFF, 55));
            canvas.drawCircle(startX + i * dotSpacing, 26f, i == face ? 5.5f : 3.5f, pGlow);
        }

        // Top-right settings label / touch target
        pMetric.setTextSize(18f);
        pMetric.setColor(alphaColor(0xFFE2E8F0, night ? 90 : 170));
        canvas.drawText("Меню", w - 58f, 34f, pMetric);

        // Top-left night/alarm shortcut
        boolean alarmOn = prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
        pMetric.setColor(alarmOn ? accent : alphaColor(0xFF94A3B8, night ? 80 : 140));
        String leftText = alarmOn ? "⏰ " + String.format(Locale.US, "%02d:%02d",
                prefs.getInt(Prefs.KEY_ALARM_HOUR, 7), prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) : "⏰ Выкл";
        canvas.drawText(leftText, 78f, 34f, pMetric);
    }

    private void drawMetricsBar(Canvas canvas, int w, int h, int accent, boolean night, SharedPreferences prefs) {
        java.util.ArrayList<String[]> items = new java.util.ArrayList<String[]>();

        if (prefs.getBoolean(Prefs.KEY_W_ALARM, true)) {
            items.add(new String[] { "БУДИЛЬНИК", AlarmHelper.getCountdownText(getContext()) });
        }
        if (prefs.getBoolean(Prefs.KEY_W_BATTERY, true) && batteryPct >= 0) {
            String bt = batteryPct + "%" + (batteryCharging ? " ⚡" : "") + "  " + String.format(Locale.US, "%.0f°", batteryTempC);
            items.add(new String[] { "БАТАРЕЯ", bt });
        }
        if (prefs.getBoolean(Prefs.KEY_W_RAM, true) && ramTotalMb > 0) {
            items.add(new String[] { "ОЗУ СВОБОДНО", ramFreeMb + " / " + ramTotalMb + " МБ" });
        }
        if (prefs.getBoolean(Prefs.KEY_W_WIFI, true)) {
            items.add(new String[] { "WI-FI", wifiLabel });
        }
        if (prefs.getBoolean(Prefs.KEY_W_LIGHT, false) && lightLux >= 0f) {
            items.add(new String[] { "СВЕТ", String.format(Locale.US, "%.0f lx", lightLux) });
        }
        if (prefs.getBoolean(Prefs.KEY_W_OTA, true)) {
            items.add(new String[] { "ПРОШИВКА", otaBadge });
        }

        if (items.isEmpty()) return;

        float marginX = 24f;
        float gap = 12f;
        float cardH = 68f;
        float cardY = h - cardH - 18f;
        float totalW = w - marginX * 2f - gap * (items.size() - 1);
        float cardW = totalW / items.size();

        for (int i = 0; i < items.size(); i++) {
            float x = marginX + i * (cardW + gap);
            rectF.set(x, cardY, x + cardW, cardY + cardH);

            pCard.setColor(night ? 0x331F0505 : 0x66111827);
            canvas.drawRoundRect(rectF, 16f, 16f, pCard);

            pBorder.setColor(alphaColor(accent, night ? 45 : 70));
            canvas.drawRoundRect(rectF, 16f, 16f, pBorder);

            pMetric.setTextSize(12.5f);
            pMetric.setColor(alphaColor(accent, night ? 130 : 210));
            canvas.drawText(items.get(i)[0], x + cardW / 2f, cardY + 24f, pMetric);

            pMetric.setTextSize(18f);
            pMetric.setColor(night ? alphaColor(accent, 190) : 0xFFF1F5F9);
            canvas.drawText(items.get(i)[1], x + cardW / 2f, cardY + 50f, pMetric);
        }
    }

    private void drawBrightnessHud(Canvas canvas, int w, int h, int accent) {
        int a = (int) (Math.min(1f, brightnessHudAlpha) * 230);
        float bw = 260f;
        float bh = 54f;
        rectF.set((w - bw) / 2f, 84f, (w + bw) / 2f, 84f + bh);
        pCard.setColor(Color.argb(a, 15, 23, 42));
        canvas.drawRoundRect(rectF, 27f, 27f, pCard);
        pBorder.setColor(alphaColor(accent, a));
        canvas.drawRoundRect(rectF, 27f, 27f, pBorder);
        pSub.setTextSize(22f);
        pSub.setColor(Color.argb(a, 255, 255, 255));
        canvas.drawText("☀ Яркость: " + brightnessHudPct + "%", w / 2f, 119f, pSub);
    }

    private String capitalize(String s) {
        if (s == null || s.length() == 0) return "";
        return s.substring(0, 1).toUpperCase(new Locale("ru")) + s.substring(1);
    }
}
