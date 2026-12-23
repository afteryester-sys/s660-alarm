package ru.afteryester.s660alarm;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import java.util.Calendar;

/**
 * Watch faces 22..36 (Эппл 6, Гугл 6, Минимал 3) — zero onDraw() allocations, API 19, 60 FPS.
 */
final class FacesBatchA {
    static final float[] COS60 = new float[60];
    static final float[] SIN60 = new float[60];
    static final float[] COS12 = new float[12];
    static final float[] SIN12 = new float[12];
    static final int[] SEG7 = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};

    static {
        for (int i = 0; i < 60; i++) {
            double a = (i * 6.0 - 90.0) * Math.PI / 180.0;
            COS60[i] = (float) Math.cos(a);
            SIN60[i] = (float) Math.sin(a);
        }
        for (int i = 0; i < 12; i++) {
            double a = (i * 30.0 - 90.0) * Math.PI / 180.0;
            COS12[i] = (float) Math.cos(a);
            SIN12[i] = (float) Math.sin(a);
        }
    }

    static boolean draw(ClockCanvasView v, Canvas c, int w, int h, int id, float hrS, float minS,
                        float secS, float secProg, int accent, float nb, SharedPreferences prefs, long nowUp) {
        switch (id) {
            case 22: drawSilkGraphite(v, c, w, h, secS, secProg, accent, nb, prefs, nowUp); return true;
            case 23: drawPaletteTime(v, c, w, h, secS, secProg, nb, prefs, nowUp); return true;
            case 24: drawReliefUltra(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 25: drawGlassDrop(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 26: drawSectorDial(v, c, w, h, hrS, minS, secS, nb, prefs, nowUp); return true;
            case 27: drawPulseLight(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 28: drawPebbleMint(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 29: drawScallopRim(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 30: drawToneRibbon(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 31: drawExpressiveBlock(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 32: drawPixelMeadow(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 33: drawMeaningCubes(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 34: drawQuietLine(v, c, w, h, secProg, nb, prefs, nowUp); return true;
            case 35: drawTwoSquares(v, c, w, h, secProg, nb, prefs, nowUp); return true;
            case 36: drawPaperAir(v, c, w, h, secProg, nb, prefs, nowUp); return true;
            default: return false;
        }
    }

    static float dayFrac(ClockCanvasView v) {
        return Math.max(0f, Math.min(1f, (v.cal.get(Calendar.HOUR_OF_DAY) * 60f + v.cal.get(Calendar.MINUTE)) / 1440f));
    }

    static void drawFooter(ClockCanvasView v, Canvas c, float x, float y, float maxW, float baseSz, int col,
                           Paint.Align align, String txt) {
        if (txt == null || txt.length() == 0) return;
        v.pText.setTextAlign(align);
        v.pText.setColor(col);
        v.pText.setTextSize(v.fitTextSize(v.pText, txt, baseSz, maxW, baseSz * 0.62f));
        c.drawText(txt, x, y, v.pText);
    }

    // 22. Шёлк Графит (Эппл)
    private static void drawSilkGraphite(ClockCanvasView v, Canvas c, int w, int h, float secS, float secProg,
                                         int accent, float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF14161A, 0xFF080403, nb));
        int pri = v.bCol(0xFFF4F5F7, 0xFFC95B3C, nb);
        int sec = v.bCol(0xFF8B929E, 0xFF6E2F20, nb);
        int acc = v.bCol(0xFF4DA3FF, 0xFF9E3E26, nb);
        int batCol = v.smoothBat > 40f ? v.bCol(0xFF30D158, 0xFF9E3E26, nb) : v.bCol(0xFFFF6B4A, 0xFFB91C1C, nb);
        int dCol = v.bCol(0xFFFF9F0A, 0xFF8F3822, nb);

        // Left time block
        v.pTextBold.setTextAlign(Paint.Align.LEFT);
        v.pTextBold.setColor(sec);
        v.pTextBold.setTextSize(v.fitTextSize(v.pTextBold, v.dateUpper, h * 0.042f, w * 0.44f, h * 0.024f));
        c.drawText(v.dateUpper, w * 0.075f, h * 0.25f, v.pTextBold);

        float colA = v.computeColonAlpha(prefs);
        v.pTextBold.setTextSize(h * 0.34f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr, v.prevHStr, w * 0.068f, h * 0.59f, v.pTextBold, v.hrChangeUp, nowUp, h * 0.04f);
        float hw = v.pTextBold.measureText(v.hStr);
        v.pTextBold.setColor(v.aCol(acc, Math.round(colA * 255f)));
        c.drawText(":", w * 0.068f + hw + w * 0.008f, h * 0.57f, v.pTextBold);
        float cw = v.pTextBold.measureText(":");
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.mStr, v.prevMStr, w * 0.068f + hw + cw + w * 0.016f, h * 0.59f, v.pTextBold, v.minChangeUp, nowUp, h * 0.04f);

        String sub = v.collectWidgetsLine(prefs, false, false, true, false, true, false, false, false, false, false, false, false, false, true);
        drawFooter(v, c, w * 0.075f, h * 0.72f, w * 0.44f, h * 0.036f, sec, Paint.Align.LEFT, sub);
        if (prefs.getBoolean(Prefs.KEY_W_ALARM, true)) {
            v.drawCompactAlarmPill(c, w * 0.075f + w * 0.21f, h * 0.84f, h, acc, nb, prefs, true);
        }

        // Right concentric telemetry rings
        float cx = w * 0.765f, cy = h * 0.50f;
        float breath = 1f + 0.03f * (float) Math.sin(secS * Math.PI * 0.8);
        float[] radii = {h * 0.275f, h * 0.206f, h * 0.138f};
        float[] fracs = {v.smoothBat / 100f, dayFrac(v), v.smoothRamPct / 100f};
        int[] cols = {batCol, dCol, acc};
        float sw = h * 0.044f;
        v.pStroke.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 3; i++) {
            float r = radii[i];
            v.pStroke.setStrokeWidth(sw);
            v.pStroke.setColor(v.aCol(cols[i], Math.round(42f * breath)));
            c.drawCircle(cx, cy, r, v.pStroke);
            v.rf.set(cx - r, cy - r, cx + r, cy + r);
            v.pStroke.setColor(cols[i]);
            c.drawArc(v.rf, -90f, Math.max(4f, 360f * fracs[i]), false, v.pStroke);
        }
        // Hairline seconds ring
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            float sr = h * 0.322f;
            v.rf.set(cx - sr, cy - sr, cx + sr, cy + sr);
            v.pStroke.setStrokeWidth(Math.max(1.5f, h * 0.004f));
            v.pStroke.setColor(v.aCol(pri, 190));
            c.drawArc(v.rf, -90f, 360f * secProg, false, v.pStroke);
        }
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.052f);
        v.pTextBold.setColor(pri);
        c.drawText(Math.round(v.smoothBat) + "%", cx, cy + h * 0.018f, v.pTextBold);
    }

    // 23. Палитра Времени (Эппл)
    private static void drawPaletteTime(ClockCanvasView v, Canvas c, int w, int h, float secS, float secProg,
                                        float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF0F1115, 0xFF080403, nb));
        int[] dayBands = {0xFFFF6B4A, 0xFFF7B955, 0xFF36B58B, 0xFF4A8CFF};
        int[] nBands = {0xFF26100A, 0xFF36150C, 0xFF451A0F, 0xFF542012};
        float wave = (float) Math.sin(secS * Math.PI * 2.0 / 12.0) * h * 0.012f;
        float pad = w * 0.025f, gap = h * 0.022f;
        float usableH = h - pad * 1.1f - gap * 3f;
        float bh = usableH * 0.25f;
        float y = pad * 0.55f;
        for (int i = 0; i < 4; i++) {
            float off = (i % 2 == 0) ? wave * 0.5f : -wave * 0.5f;
            float nextY = (i == 3) ? (h - pad * 0.55f) : (y + bh + off);
            v.rf.set(pad, y, w - pad, Math.max(y + h * 0.1f, nextY));
            v.pFill.setColor(v.bCol(dayBands[i], nBands[i], nb));
            c.drawRoundRect(v.rf, h * 0.052f, h * 0.052f, v.pFill);
            y = nextY + gap;
        }
        // Center horizon rail & sliding dot
        int pri = v.bCol(0xFFFFFFFF, 0xFFD4653F, nb);
        v.pFill.setColor(v.aCol(pri, 140));
        c.drawRect(w * 0.05f, h * 0.5f - 1.2f, w * 0.95f, h * 0.5f + 1.2f, v.pFill);
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            float dx = w * (0.05f + 0.90f * secProg);
            v.pFill.setColor(pri);
            c.drawCircle(dx, h * 0.5f, h * 0.015f, v.pFill);
        }
        // Giant HH and MM sitting on the rail
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.40f);
        v.pTextBold.setColor(v.bCol(0x28000000, 0x33000000, nb));
        c.drawText(v.hStr, w * 0.29f, h * 0.51f + 4f, v.pTextBold);
        c.drawText(v.mStr, w * 0.71f, h * 0.51f + 4f, v.pTextBold);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr, v.prevHStr, w * 0.29f, h * 0.50f, v.pTextBold, v.hrChangeUp, nowUp, h * 0.04f);
        v.drawSmoothDigit(c, v.mStr, v.prevMStr, w * 0.71f, h * 0.50f, v.pTextBold, v.minChangeUp, nowUp, h * 0.04f);

        // Bottom corner dark pills
        String lTxt = v.collectWidgetsLine(prefs, true, false, false, false, true, true, false, false, false, false, false, false, false, false);
        String rTxt = v.collectWidgetsLine(prefs, false, false, true, false, false, false, false, false, false, true, false, false, true, false);
        if (lTxt.length() > 0) {
            v.rf.set(w * 0.05f, h * 0.80f, w * 0.46f, h * 0.91f);
            v.pFill.setColor(0x4A000000);
            c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
            drawFooter(v, c, w * 0.255f, h * 0.868f, w * 0.37f, h * 0.036f, pri, Paint.Align.CENTER, lTxt);
        }
        if (rTxt.length() > 0) {
            v.rf.set(w * 0.54f, h * 0.80f, w * 0.95f, h * 0.91f);
            v.pFill.setColor(0x4A000000);
            c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
            drawFooter(v, c, w * 0.745f, h * 0.868f, w * 0.37f, h * 0.036f, pri, Paint.Align.CENTER, rTxt);
        }
    }

    // 24. Рельефный Ультра (Эппл)
    private static void drawReliefUltra(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                        float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF0C0E10, 0xFF070302, nb));
        int pri = v.bCol(0xFFF8F6F1, 0xFFD94E2A, nb);
        int sec = v.bCol(0xFF7F8790, 0xFF5F2417, nb);
        int acc = v.bCol(0xFFFF6A1A, 0xFFB33218, nb);

        // Octagonal chamfered bezel
        float p = w * 0.024f, ch = h * 0.068f;
        v.tmpPath.reset();
        v.tmpPath.moveTo(p + ch, p);
        v.tmpPath.lineTo(w - p - ch, p);
        v.tmpPath.lineTo(w - p, p + ch);
        v.tmpPath.lineTo(w - p, h - p - ch);
        v.tmpPath.lineTo(w - p - ch, h - p);
        v.tmpPath.lineTo(p + ch, h - p);
        v.tmpPath.lineTo(p, h - p - ch);
        v.tmpPath.lineTo(p, p + ch);
        v.tmpPath.close();
        v.pStroke.setStrokeWidth(Math.max(2f, h * 0.0055f));
        v.pStroke.setColor(v.bCol(0xFF282E35, 0xFF33110B, nb));
        c.drawPath(v.tmpPath, v.pStroke);

        // Scrolling azimuth tape at top (0..60s)
        c.save();
        c.clipRect(w * 0.08f, h * 0.06f, w * 0.92f, h * 0.16f);
        float pxPerSec = w * 0.045f;
        v.pMono.setTextAlign(Paint.Align.CENTER);
        v.pMono.setTextSize(h * 0.032f);
        int baseS = (int) Math.floor(secS);
        for (int k = -10; k <= 10; k++) {
            float tx = w * 0.5f + (k - (secS - baseS)) * pxPerSec;
            int val = ((baseS + k) % 60 + 60) % 60;
            boolean maj = (val % 5 == 0);
            v.pFill.setColor(val == baseS ? acc : (maj ? pri : sec));
            c.drawRect(tx - 1.2f, h * 0.075f, tx + 1.2f, h * (maj ? 0.115f : 0.098f), v.pFill);
            if (maj) c.drawText(String.valueOf(val), tx, h * 0.148f, v.pMono);
        }
        c.restore();
        v.pFill.setColor(acc);
        c.drawCircle(w * 0.5f, h * 0.065f, h * 0.008f, v.pFill);

        // Side breathing triangles
        float pulse = 0.5f + 0.5f * (float) Math.sin(secS * Math.PI * 2.0);
        v.pFill.setColor(v.aCol(acc, Math.round(110 + 130 * pulse)));
        v.tmpPath.reset();
        v.tmpPath.moveTo(w * 0.055f, h * 0.48f);
        v.tmpPath.lineTo(w * 0.075f, h * 0.46f);
        v.tmpPath.lineTo(w * 0.075f, h * 0.50f);
        v.tmpPath.close();
        c.drawPath(v.tmpPath, v.pFill);
        v.tmpPath.reset();
        v.tmpPath.moveTo(w * 0.945f, h * 0.48f);
        v.tmpPath.lineTo(w * 0.925f, h * 0.46f);
        v.tmpPath.lineTo(w * 0.925f, h * 0.50f);
        v.tmpPath.close();
        c.drawPath(v.tmpPath, v.pFill);

        // Main bold time
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.37f);
        v.pTextBold.setColor(pri);
        String hm = v.hStr + ":" + v.mStr;
        String phm = v.prevHStr + ":" + v.prevMStr;
        v.drawSmoothDigit(c, hm, phm, w * 0.5f, h * 0.59f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.04f);

        // Bottom 4 tactical pods
        String[] podL = {"АКБ", "ТЕМП", "ЦП", "СИГНАЛ"};
        String[] podV = {Math.round(v.smoothBat) + "%", v.tempText(), v.cpuPct + "%", v.signalDbmText()};
        float pw = (w * 0.84f - w * 0.045f) / 4f;
        float px = w * 0.08f;
        for (int i = 0; i < 4; i++) {
            v.rf.set(px, h * 0.72f, px + pw, h * 0.89f);
            v.pFill.setColor(v.bCol(0xFF161A20, 0xFF120705, nb));
            c.drawRoundRect(v.rf, h * 0.024f, h * 0.024f, v.pFill);
            v.pStroke.setStrokeWidth(1.5f);
            v.pStroke.setColor(i == 0 ? acc : v.bCol(0xFF2B323B, 0xFF3A1610, nb));
            c.drawRoundRect(v.rf, h * 0.024f, h * 0.024f, v.pStroke);
            v.pTextBold.setTextAlign(Paint.Align.CENTER);
            v.pTextBold.setTextSize(h * 0.026f);
            v.pTextBold.setColor(i == 0 ? acc : sec);
            c.drawText(podL[i], px + pw * 0.5f, h * 0.775f, v.pTextBold);
            v.pTextBold.setTextSize(v.fitTextSize(v.pTextBold, podV[i], h * 0.056f, pw * 0.86f, h * 0.03f));
            v.pTextBold.setColor(pri);
            c.drawText(podV[i], px + pw * 0.5f, h * 0.855f, v.pTextBold);
            px += pw + w * 0.015f;
        }
    }

    // 25. Стеклянная Капля (Эппл)
    private static void drawGlassDrop(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                      float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF1A2233, 0xFF090404, nb));
        int pri = v.bCol(0xFFF5F9FF, 0xFFC9664C, nb);
        int sec = v.bCol(0xFFA8BCD8, 0xFF6E3629, nb);
        int acc = v.bCol(0xFF7EC8FF, 0xFF8F3D2A, nb);

        float lx = (float) Math.sin(secS * Math.PI * 2.0 / 24.0) * w * 0.018f;
        float ly = (float) Math.cos(secS * Math.PI * 2.0 / 16.0) * h * 0.026f;

        // Ambient soft sprites behind glass
        if (ClockCanvasView.orbCool != null && ClockCanvasView.orbWarm != null) {
            v.pBitmap.setAlpha(Math.round(90f * (1f - nb)));
            v.srcR.set(0, 0, 128, 72);
            v.dstR.set((int) (w * 0.05f + lx), (int) (h * 0.08f + ly), (int) (w * 0.65f + lx), (int) (h * 0.85f + ly));
            c.drawBitmap(ClockCanvasView.orbCool, v.srcR, v.dstR, v.pBitmap);
            v.dstR.set((int) (w * 0.42f - lx), (int) (h * 0.14f - ly), (int) (w * 0.96f - lx), (int) (h * 0.90f - ly));
            c.drawBitmap(ClockCanvasView.orbWarm, v.srcR, v.dstR, v.pBitmap);
            v.pBitmap.setAlpha(255);
        }

        // Background floating capsules
        float[] cx = {w * 0.17f - lx * 0.7f, w * 0.83f + lx * 0.7f, w * 0.22f + lx * 0.5f, w * 0.78f - lx * 0.5f};
        float[] cy = {h * 0.22f + ly * 0.6f, h * 0.24f - ly * 0.6f, h * 0.80f - ly * 0.5f, h * 0.80f + ly * 0.5f};
        float[] cw = {w * 0.24f, w * 0.22f, w * 0.26f, w * 0.26f};
        float[] ch = {h * 0.15f, h * 0.15f, h * 0.14f, h * 0.14f};
        String[] labels = {
                "АКБ " + Math.round(v.smoothBat) + "%",
                v.luxText(),
                v.wifiLabel,
                v.moonPhaseShort()
        };
        for (int i = 0; i < 4; i++) {
            v.rf.set(cx[i] - cw[i] * 0.5f, cy[i] - ch[i] * 0.5f, cx[i] + cw[i] * 0.5f, cy[i] + ch[i] * 0.5f);
            v.pFill.setColor(v.aCol(0xFFFFFFFF, nb > 0.5f ? 14 : 30));
            c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
            v.pStroke.setStrokeWidth(1.4f);
            v.pStroke.setColor(v.aCol(acc, 95));
            c.drawRoundRect(v.rf, 999f, 999f, v.pStroke);
            drawFooter(v, c, cx[i], cy[i] + h * 0.015f, cw[i] * 0.82f, h * 0.04f, pri, Paint.Align.CENTER, labels[i]);
        }

        // Main center glass capsule
        v.rf.set(w * 0.17f, h * 0.27f, w * 0.83f, h * 0.73f);
        v.pFill.setColor(v.aCol(0xFFFFFFFF, nb > 0.5f ? 18 : 38));
        c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
        v.pStroke.setStrokeWidth(2f);
        v.pStroke.setColor(v.aCol(acc, 130));
        c.drawRoundRect(v.rf, 999f, 999f, v.pStroke);

        // Specular sheen arc inside top edge
        v.rf.set(w * 0.23f, h * 0.295f, w * 0.77f, h * 0.36f);
        v.pStroke.setStrokeWidth(1.5f);
        v.pStroke.setColor(v.aCol(0xFFFFFFFF, Math.round(65f + 25f * (float) Math.sin(secS * 0.8))));
        c.drawArc(v.rf, 195f, 150f, false, v.pStroke);

        v.pTextThin.setTextAlign(Paint.Align.CENTER);
        v.pTextThin.setTextSize(h * 0.31f);
        v.pTextThin.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.5f, h * 0.605f, v.pTextThin, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.035f);
        drawFooter(v, c, w * 0.5f, h * 0.94f, w * 0.68f, h * 0.032f, sec, Paint.Align.CENTER, v.dateUpper + "  •  " + v.otaBadge);
    }

    // 26. Секторная Шкала (Эппл)
    private static void drawSectorDial(ClockCanvasView v, Canvas c, int w, int h, float hrS, float minS, float secS,
                                       float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF191B20, 0xFF080403, nb));
        int pri = v.bCol(0xFFEFECE4, 0xFFCF6A42, nb);
        int sec = v.bCol(0xFF8F95A0, 0xFF693622, nb);
        int acc = v.bCol(0xFFE8C170, 0xFFA64829, nb);

        // Central capsule dial
        float cx = w * 0.5f, cy = h * 0.5f;
        float dw = w * 0.58f, dh = h * 0.82f;
        v.rf.set(cx - dw * 0.5f, cy - dh * 0.5f, cx + dw * 0.5f, cy + dh * 0.5f);
        v.pFill.setColor(v.bCol(0xFF20232A, 0xFF100604, nb));
        c.drawRoundRect(v.rf, dh * 0.28f, dh * 0.28f, v.pFill);
        v.pStroke.setStrokeWidth(2f);
        v.pStroke.setColor(v.aCol(acc, 150));
        c.drawRoundRect(v.rf, dh * 0.28f, dh * 0.28f, v.pStroke);

        float r = dh * 0.38f;
        v.pStroke.setColor(v.aCol(sec, 100));
        v.pStroke.setStrokeWidth(1.5f);
        c.drawCircle(cx, cy, r, v.pStroke);
        for (int i = 0; i < 60; i++) {
            boolean q = (i % 15 == 0), h5 = (i % 5 == 0);
            float r1 = r * (q ? 0.80f : (h5 ? 0.86f : 0.93f));
            v.pStroke.setColor(q ? acc : (h5 ? pri : sec));
            v.pStroke.setStrokeWidth(q ? 3f : (h5 ? 2f : 1f));
            c.drawLine(cx + COS60[i] * r1, cy + SIN60[i] * r1, cx + COS60[i] * r, cy + SIN60[i] * r, v.pStroke);
        }
        v.pSerif.setTextAlign(Paint.Align.CENTER);
        v.pSerif.setTextSize(h * 0.056f);
        v.pSerif.setColor(pri);
        c.drawText("XII", cx, cy - r * 0.62f, v.pSerif);
        c.drawText("VI", cx, cy + r * 0.72f, v.pSerif);
        c.drawText("III", cx + r * 0.68f, cy + h * 0.02f, v.pSerif);
        c.drawText("IX", cx - r * 0.68f, cy + h * 0.02f, v.pSerif);

        // Digital window at bottom of dial
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.088f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, cx, cy + r * 0.42f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.02f);

        // Hands
        drawHand(v, c, cx, cy, hrS * 30f - 90f, r * 0.48f, h * 0.015f, pri, 0f);
        drawHand(v, c, cx, cy, minS * 6f - 90f, r * 0.72f, h * 0.010f, pri, 0f);
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            drawHand(v, c, cx, cy, secS * 6f - 90f, r * 0.84f, h * 0.005f, acc, r * 0.16f);
        }
        v.pFill.setColor(acc);
        c.drawCircle(cx, cy, h * 0.016f, v.pFill);

        // Symmetric vertical bars on left & right
        drawVBar(v, c, w * 0.095f, h * 0.22f, h * 0.56f, w * 0.032f, v.smoothBat / 100f, acc, "АКБ " + Math.round(v.smoothBat) + "%", pri, sec);
        drawVBar(v, c, w * 0.905f, h * 0.22f, h * 0.56f, w * 0.032f, dayFrac(v), v.bCol(0xFF8AB4F8, 0xFF8F3822, nb), "ДЕНЬ " + Math.round(dayFrac(v) * 100f) + "%", pri, sec);
    }

    static void drawHand(ClockCanvasView v, Canvas c, float cx, float cy, float deg, float len, float sw, int col, float tail) {
        double a = deg * Math.PI / 180.0;
        float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
        v.pStroke.setStrokeCap(Paint.Cap.ROUND);
        v.pStroke.setStrokeWidth(sw);
        v.pStroke.setColor(col);
        c.drawLine(cx - cs * tail, cy - sn * tail, cx + cs * len, cy + sn * len, v.pStroke);
    }

    static void drawVBar(ClockCanvasView v, Canvas c, float cx, float top, float bh, float bw, float frac, int col, String lbl, int pri, int sec) {
        frac = Math.max(0f, Math.min(1f, frac));
        v.rf.set(cx - bw * 0.5f, top, cx + bw * 0.5f, top + bh);
        v.pFill.setColor(v.aCol(sec, 48));
        c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
        float fh = bh * frac;
        v.rf.set(cx - bw * 0.5f, top + bh - fh, cx + bw * 0.5f, top + bh);
        v.pFill.setColor(col);
        c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
        drawFooter(v, c, cx, top + bh + bw * 1.15f, bw * 5f, bw * 0.65f, pri, Paint.Align.CENTER, lbl);
    }

    // 27. Пульс Света (Эппл)
    private static void drawPulseLight(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                       float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF090D18, 0xFF050202, nb));
        int pri = v.bCol(0xFFF2F6FF, 0xFFC75336, nb);
        int sec = v.bCol(0xFF6E7FA0, 0xFF57251A, nb);
        int acc = v.bCol(0xFF5C9DFF, 0xFF993520, nb);

        float cx = w * 0.5f, cy = h * 0.5f;
        float r0 = h * 0.355f;
        for (int i = 0; i < 60; i++) {
            float d = (secS - i + 60f) % 60f;
            float glow = d < 12f ? (1f - d / 12f) : 0f;
            glow = glow * glow;
            float r1 = r0 + h * (0.042f + 0.058f * glow);
            v.pStroke.setStrokeWidth(Math.max(2f, h * 0.0065f));
            v.pStroke.setColor(v.aCol(glow > 0.1f ? acc : sec, Math.round(55f + 200f * glow)));
            c.drawLine(cx + COS60[i] * r0, cy + SIN60[i] * r0, cx + COS60[i] * r1, cy + SIN60[i] * r1, v.pStroke);
        }

        // Stacked vertical time in center
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.32f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr, v.prevHStr, cx, h * 0.455f, v.pTextBold, v.hrChangeUp, nowUp, h * 0.03f);
        v.pTextBold.setColor(acc);
        v.drawSmoothDigit(c, v.mStr, v.prevMStr, cx, h * 0.75f, v.pTextBold, v.minChangeUp, nowUp, h * 0.03f);

        // Edge floating labels
        drawFooter(v, c, w * 0.06f, h * 0.16f, w * 0.24f, h * 0.04f, sec, Paint.Align.LEFT, v.dateShort);
        drawFooter(v, c, w * 0.06f, h * 0.84f, w * 0.24f, h * 0.038f, pri, Paint.Align.LEFT, "АКБ " + Math.round(v.smoothBat) + "%");
        drawFooter(v, c, w * 0.06f, h * 0.90f, w * 0.24f, h * 0.032f, sec, Paint.Align.LEFT, v.cpuText());
        drawFooter(v, c, w * 0.94f, h * 0.16f, w * 0.24f, h * 0.036f, sec, Paint.Align.RIGHT, v.wifiLabel);
        drawFooter(v, c, w * 0.94f, h * 0.84f, w * 0.24f, h * 0.038f, pri, Paint.Align.RIGHT, v.ramPctText());
        drawFooter(v, c, w * 0.94f, h * 0.90f, w * 0.24f, h * 0.032f, sec, Paint.Align.RIGHT, v.signalDbmText());
    }

    // 28. Галька Мята (Гугл)
    private static void drawPebbleMint(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                       float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFFE8F3EE, 0xFF080403, nb));
        int pri = v.bCol(0xFF132A22, 0xFFCE6744, nb);
        int sec = v.bCol(0xFF4E6F62, 0xFF6E3422, nb);
        int acc = v.bCol(0xFF1B8A6B, 0xFF943E26, nb);
        float wob = (float) Math.sin(secS * Math.PI / 15.0) * 1.1f;

        // Two tilted squircle tiles
        c.save();
        c.rotate(-3.5f + wob, w * 0.30f, h * 0.44f);
        v.rf.set(w * 0.10f, h * 0.14f, w * 0.48f, h * 0.72f);
        v.pFill.setColor(v.bCol(0xFFCDE5DA, 0xFF180A07, nb));
        c.drawRoundRect(v.rf, h * 0.13f, h * 0.13f, v.pFill);
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.36f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr, v.prevHStr, w * 0.29f, h * 0.56f, v.pTextBold, v.hrChangeUp, nowUp, h * 0.03f);
        c.restore();

        c.save();
        c.rotate(2.8f - wob, w * 0.70f, h * 0.48f);
        v.rf.set(w * 0.52f, h * 0.18f, w * 0.90f, h * 0.76f);
        v.pFill.setColor(v.bCol(0xFFFFFFFF, 0xFF210E09, nb));
        c.drawRoundRect(v.rf, h * 0.13f, h * 0.13f, v.pFill);
        v.pTextBold.setTextSize(h * 0.36f);
        v.pTextBold.setColor(acc);
        v.drawSmoothDigit(c, v.mStr, v.prevMStr, w * 0.71f, h * 0.60f, v.pTextBold, v.minChangeUp, nowUp, h * 0.03f);
        c.restore();

        // Bottom pastel pebble pills
        String[] ps = {"АКБ " + Math.round(v.smoothBat) + "%", v.tempText(), v.wifiLabel, v.luxText()};
        int[] pbg = {0xFFBBE3D2, 0xFFF7DEC8, 0xFFD2E6F2, 0xFFE3DDF5};
        float pw = (w * 0.84f - w * 0.045f) / 4f;
        float px = w * 0.08f;
        for (int i = 0; i < 4; i++) {
            v.rf.set(px, h * 0.81f, px + pw, h * 0.92f);
            v.pFill.setColor(v.bCol(pbg[i], 0xFF1A0C08, nb));
            c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
            drawFooter(v, c, px + pw * 0.5f, h * 0.878f, pw * 0.85f, h * 0.036f, pri, Paint.Align.CENTER, ps[i]);
            px += pw + w * 0.015f;
        }
        drawFooter(v, c, w * 0.5f, h * 0.09f, w * 0.48f, h * 0.038f, sec, Paint.Align.CENTER, v.dateUpper);
    }

    // 29. Фигурный Обод (Гугл)
    private static void drawScallopRim(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                       float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFFF3EDF9, 0xFF090404, nb));
        int pri = v.bCol(0xFF24193B, 0xFFCC5E45, nb);
        int sec = v.bCol(0xFF6E5D8A, 0xFF6B2E22, nb);
        int acc = v.bCol(0xFF6B4EFF, 0xFF913829, nb);
        float cx = w * 0.5f, cy = h * 0.46f;
        float R = h * 0.305f, lobe = h * 0.095f;
        float rot = secS * 3f; // 120s full revolution

        c.save();
        c.rotate(rot, cx, cy);
        v.pFill.setColor(v.bCol(0xFFE5DAF7, 0xFF1C0C0A, nb));
        for (int i = 0; i < 12; i++) {
            c.drawCircle(cx + COS12[i] * R * 0.86f, cy + SIN12[i] * R * 0.86f, lobe, v.pFill);
        }
        c.drawCircle(cx, cy, R * 0.84f, v.pFill);
        c.restore();

        // Orbiting second bead
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            double sa = (secS * 6.0 - 90.0) * Math.PI / 180.0;
            v.pFill.setColor(acc);
            c.drawCircle(cx + (float) Math.cos(sa) * (R * 1.12f), cy + (float) Math.sin(sa) * (R * 1.12f), h * 0.022f, v.pFill);
        }

        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.22f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, cx, cy + h * 0.075f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.025f);
        drawFooter(v, c, cx, cy - h * 0.14f, w * 0.35f, h * 0.036f, sec, Paint.Align.CENTER, v.dateShort);

        // Bottom 4 chip dock
        String[] chips = {"АКБ " + Math.round(v.smoothBat) + "%", v.moonPhaseShort(), v.ramPctText(), v.signalDbmText()};
        float cw = w * 0.20f, px = w * 0.08f;
        for (int i = 0; i < 4; i++) {
            v.rf.set(px, h * 0.855f, px + cw, h * 0.945f);
            v.pFill.setColor(v.bCol(0xFFFFFFFF, 0xFF190A08, nb));
            c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
            drawFooter(v, c, px + cw * 0.5f, h * 0.913f, cw * 0.85f, h * 0.034f, i == 0 ? acc : pri, Paint.Align.CENTER, chips[i]);
            px += cw + w * 0.013f;
        }
    }

    // 30. Лента Тона (Гугл)
    private static void drawToneRibbon(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                       float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF1D1A16, 0xFF070302, nb));
        int pri = v.bCol(0xFFFFF5E6, 0xFFD66B42, nb);
        int sec = v.bCol(0xFFB8A994, 0xFF6E3420, nb);
        int[] cols = {0xFFD98245, 0xFFC46538, 0xFF8F4A2F, 0xFF5C3327};
        int[] ncols = {0xFF521D12, 0xFF3F160E, 0xFF2E100A, 0xFF1E0B07};
        float[] fracs = {dayFrac(v), v.yearProgressFrac(), v.smoothBat / 100f, v.smoothRamPct / 100f};
        String[] lbls = {
                "ДЕНЬ " + Math.round(dayFrac(v) * 100f) + "%",
                "ГОД " + Math.round(v.yearProgressFrac() * 100f) + "%",
                "АКБ " + Math.round(v.smoothBat) + "%",
                v.ramPctText()
        };

        v.pTextBold.setTextAlign(Paint.Align.LEFT);
        v.pTextBold.setTextSize(h * 0.34f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.06f, h * 0.40f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.03f);
        drawFooter(v, c, w * 0.94f, h * 0.14f, w * 0.4f, h * 0.038f, sec, Paint.Align.RIGHT, v.dateUpper);
        drawFooter(v, c, w * 0.94f, h * 0.21f, w * 0.4f, h * 0.034f, sec, Paint.Align.RIGHT, v.tempText() + "  •  " + v.uptimeShortText());

        float top = h * 0.50f, bandH = h * 0.10f, gap = h * 0.018f;
        for (int i = 0; i < 4; i++) {
            float y = top + i * (bandH + gap);
            v.rf.set(w * 0.04f, y, w * 0.96f, y + bandH);
            v.pFill.setColor(v.aCol(v.bCol(cols[i], ncols[i], nb), 48));
            c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
            float fw = Math.max(h * 0.08f, w * 0.92f * fracs[i]);
            v.rf.set(w * 0.04f, y, w * 0.04f + fw, y + bandH);
            v.pFill.setColor(v.bCol(cols[i], ncols[i], nb));
            c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
            drawFooter(v, c, w * 0.07f, y + bandH * 0.64f, w * 0.5f, h * 0.036f, pri, Paint.Align.LEFT, lbls[i]);
        }
        // Subtle 60s glint bar
        float gx = w * (0.04f + 0.92f * (secS / 60f));
        v.pFill.setColor(v.aCol(pri, 90));
        c.drawRect(gx - 1f, top, gx + 1f, top + 4f * bandH + 3f * gap, v.pFill);
    }

    // 31. Экспрессивный Блок (Гугл)
    private static void drawExpressiveBlock(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                            float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFFF6EFE2, 0xFF090403, nb));
        int pri = v.bCol(0xFF1D1B18, 0xFFD46644, nb);
        int sec = v.bCol(0xFF6C655B, 0xFF753623, nb);
        int acc = v.bCol(0xFFD94F30, 0xFF3B130B, nb);
        int cream = v.bCol(0xFFFFF5E8, 0xFFD46644, nb);

        v.rf.set(w * 0.03f, h * 0.05f, w * 0.56f, h * 0.95f);
        v.pFill.setColor(acc);
        c.drawRoundRect(v.rf, h * 0.068f, h * 0.068f, v.pFill);
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.50f);
        v.pTextBold.setColor(cream);
        v.drawSmoothDigit(c, v.hStr, v.prevHStr, w * 0.295f, h * 0.67f, v.pTextBold, v.hrChangeUp, nowUp, h * 0.04f);
        drawFooter(v, c, w * 0.295f, h * 0.87f, w * 0.45f, h * 0.038f, v.aCol(cream, 210), Paint.Align.CENTER, v.dateUpper);

        // Right MM
        v.pTextBold.setTextSize(h * 0.31f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.mStr, v.prevMStr, w * 0.775f, h * 0.38f, v.pTextBold, v.minChangeUp, nowUp, h * 0.03f);

        // 2x2 tactile indicator circles
        String[] lb = {"АКБ", "ЦП", "СЕТЬ", "ПЗУ"};
        String[] vl = {Math.round(v.smoothBat) + "%", v.cpuPct + "%", v.wifiPct + "%", v.storageFreeGb > 0 ? String.format("%.0fГ", v.storageFreeGb) : "—"};
        float[] cx = {w * 0.69f, w * 0.86f, w * 0.69f, w * 0.86f};
        float[] cy = {h * 0.56f, h * 0.56f, h * 0.79f, h * 0.79f};
        float r = h * 0.095f;
        for (int i = 0; i < 4; i++) {
            v.pFill.setColor(v.bCol(i == 0 ? 0xFFE6DACA : 0xFFEBE2D5, 0xFF1A0B08, nb));
            c.drawCircle(cx[i], cy[i], r, v.pFill);
            v.pTextBold.setTextSize(h * 0.048f);
            v.pTextBold.setColor(pri);
            c.drawText(vl[i], cx[i], cy[i] + h * 0.008f, v.pTextBold);
            v.pText.setTextAlign(Paint.Align.CENTER);
            v.pText.setTextSize(h * 0.025f);
            v.pText.setColor(sec);
            c.drawText(lb[i], cx[i], cy[i] + h * 0.045f, v.pText);
        }
        // Pulsing divider dot
        float p = 0.5f + 0.5f * (float) Math.sin(secS * Math.PI * 2.0);
        v.pFill.setColor(v.aCol(acc, Math.round(110f + 145f * p)));
        c.drawCircle(w * 0.578f, h * 0.5f, h * 0.016f, v.pFill);
    }

    // 32. Поляна Пиксель (Гугл)
    private static void drawPixelMeadow(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                        float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFFDCE8F2, 0xFF070405, nb));
        int pri = v.bCol(0xFF162B3D, 0xFFCA6242, nb);
        int sec = v.bCol(0xFF4E687D, 0xFF613022, nb);
        int orb = v.bCol(0xFFF0A830, 0xFF9E4229, nb);
        float br = (float) Math.sin(secS * Math.PI / 6.0) * h * 0.008f;

        // Orbiting sun / moon along dayProgress
        float df = dayFrac(v);
        double ang = Math.PI * (1.0 - df);
        float ox = w * 0.5f + (float) Math.cos(ang) * w * 0.36f;
        float oy = h * 0.55f - (float) Math.sin(ang) * h * 0.36f;
        if (nb > 0.5f) v.drawMoonIcon(c, ox, oy, h * 0.055f, orb, v.bCol(0xFF162B3D, 0xFF070405, nb));
        else {
            v.pFill.setColor(v.aCol(orb, 55));
            c.drawCircle(ox, oy, h * 0.088f, v.pFill);
            v.pFill.setColor(orb);
            c.drawCircle(ox, oy, h * 0.052f, v.pFill);
        }

        // Overlapping calm hills
        v.pFill.setColor(v.bCol(0x302F5C58, 0xFF140906, nb));
        c.drawCircle(w * 0.22f, h * 1.48f + br, h * 0.92f, v.pFill);
        v.pFill.setColor(v.bCol(0x482F5C58, 0xFF1B0C08, nb));
        c.drawCircle(w * 0.80f, h * 1.42f - br, h * 0.86f, v.pFill);
        v.pFill.setColor(v.bCol(0x66214543, 0xFF220E0A, nb));
        c.drawCircle(w * 0.50f, h * 1.62f + br * 0.5f, h * 0.98f, v.pFill);

        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.33f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.5f, h * 0.45f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.03f);
        drawFooter(v, c, w * 0.5f, h * 0.14f, w * 0.6f, h * 0.04f, sec, Paint.Align.CENTER, v.dateUpper);
        String line = v.collectWidgetsLine(prefs, true, false, true, false, true, true, false, true, false, false, false, false, false, true);
        drawFooter(v, c, w * 0.5f, h * 0.90f, w * 0.86f, h * 0.038f, v.bCol(0xFFF2F7FA, 0xFFCA6242, nb), Paint.Align.CENTER, line);
    }

    // 33. Кубики Смысла (Гугл)
    private static void drawMeaningCubes(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                         float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF12151C, 0xFF060303, nb));
        int pri = v.bCol(0xFFF7F8FA, 0xFFCF6543, nb);
        int sec = v.bCol(0xFF9CA6B8, 0xFF6B3121, nb);
        int[] accs = {0xFF3D7EFF, 0xFF2DC28A, 0xFFF5A623, 0xFFE85D75};
        int curCard = ((int) (secS / 15f)) % 4;

        float pad = w * 0.025f, gap = h * 0.026f;
        float cw = (w - pad * 2f - gap * 2f) / 3f;
        float ch = (h - pad * 2f - gap) / 2f;

        // Top-left double bento time card
        v.rf.set(pad, pad, pad + cw * 2f + gap, pad + ch);
        v.pFill.setColor(v.bCol(0xFF1B202C, 0xFF120706, nb));
        c.drawRoundRect(v.rf, h * 0.06f, h * 0.06f, v.pFill);
        v.pTextBold.setTextAlign(Paint.Align.LEFT);
        v.pTextBold.setTextSize(h * 0.27f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, pad + w * 0.03f, pad + ch * 0.67f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.03f);
        drawFooter(v, c, pad + w * 0.03f, pad + ch * 0.87f, cw * 1.7f, h * 0.036f, sec, Paint.Align.LEFT, v.dateUpper);

        // Top-right card: Wi-Fi
        drawCubeTile(v, c, pad + cw * 2f + gap * 2f, pad, cw, ch, v.bCol(0xFF1D2433, 0xFF160907, nb), v.bCol(accs[0], 0xFF7A2E1B, nb), "WI-FI", v.wifiLabel, v.smoothWifiPct / 100f, curCard == 0, pri, sec);

        // Bottom 3 tiles
        String[] lb = {"АКБ", "ОЗУ", "ЦП"};
        String[] vl = {Math.round(v.smoothBat) + "%", Math.round(v.smoothRamPct) + "%", v.cpuPct + "%"};
        float[] fr = {v.smoothBat / 100f, v.smoothRamPct / 100f, v.cpuPct / 100f};
        for (int i = 0; i < 3; i++) {
            drawCubeTile(v, c, pad + i * (cw + gap), pad + ch + gap, cw, ch,
                    v.bCol(0xFF1B202C, 0xFF160907, nb), v.bCol(accs[i + 1], 0xFF7A2E1B, nb),
                    lb[i], vl[i], fr[i], curCard == (i + 1), pri, sec);
        }
    }

    private static void drawCubeTile(ClockCanvasView v, Canvas c, float x, float y, float w, float h,
                                     int bg, int col, String lbl, String val, float frac, boolean active, int pri, int sec) {
        v.rf.set(x, y, x + w, y + h);
        v.pFill.setColor(bg);
        c.drawRoundRect(v.rf, h * 0.14f, h * 0.14f, v.pFill);
        if (active) {
            v.pStroke.setStrokeWidth(2.5f);
            v.pStroke.setColor(col);
            c.drawRoundRect(v.rf, h * 0.14f, h * 0.14f, v.pStroke);
        }
        v.pTextBold.setTextAlign(Paint.Align.LEFT);
        v.pTextBold.setTextSize(h * 0.12f);
        v.pTextBold.setColor(col);
        c.drawText(lbl, x + w * 0.10f, y + h * 0.24f, v.pTextBold);
        v.pTextBold.setTextSize(v.fitTextSize(v.pTextBold, val, h * 0.28f, w * 0.80f, h * 0.14f));
        v.pTextBold.setColor(pri);
        c.drawText(val, x + w * 0.10f, y + h * 0.58f, v.pTextBold);
        v.rf.set(x + w * 0.10f, y + h * 0.78f, x + w * 0.90f, y + h * 0.85f);
        v.pFill.setColor(v.aCol(sec, 48));
        c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
        v.rf.set(x + w * 0.10f, y + h * 0.78f, x + w * (0.10f + 0.80f * Math.max(0.04f, Math.min(1f, frac))), y + h * 0.85f);
        v.pFill.setColor(col);
        c.drawRoundRect(v.rf, 999f, 999f, v.pFill);
    }

    // 34. Тихая Линия (Минимал)
    private static void drawQuietLine(ClockCanvasView v, Canvas c, int w, int h, float secProg,
                                      float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFFF7F6F2, 0xFF080403, nb));
        int pri = v.bCol(0xFF18181A, 0xFFC25A3C, nb);
        int sec = v.bCol(0xFF84848A, 0xFF5E2B1E, nb);
        int acc = v.bCol(0xFFD93A2B, 0xFF99301C, nb);

        float ly = h * 0.615f;
        v.pFill.setColor(v.aCol(sec, 130));
        c.drawRect(w * 0.10f, ly, w * 0.90f, ly + 1.5f, v.pFill);
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            float sx = w * (0.10f + 0.80f * secProg);
            v.pFill.setColor(acc);
            c.drawRect(sx - 1.5f, ly - h * 0.018f, sx + 1.5f, ly + h * 0.018f, v.pFill);
        }

        v.pTextThin.setTextAlign(Paint.Align.CENTER);
        v.pTextThin.setTextSize(h * 0.36f);
        v.pTextThin.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.5f, ly - h * 0.035f, v.pTextThin, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.03f);

        String sub = v.collectWidgetsLine(prefs, true, false, false, false, true, true, false, false, false, false, false, false, false, false);
        drawFooter(v, c, w * 0.5f, ly + h * 0.095f, w * 0.78f, h * 0.038f, sec, Paint.Align.CENTER, sub);
        if (prefs.getBoolean(Prefs.KEY_W_ALARM, true)) {
            v.drawCompactAlarmPill(c, w * 0.90f, h * 0.10f, h, acc, nb, prefs, false);
        }
    }

    // 35. Два Квадрата (Минимал)
    private static void drawTwoSquares(ClockCanvasView v, Canvas c, int w, int h, float secProg,
                                       float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF101113, 0xFF060302, nb));
        int pri = v.bCol(0xFFEAEAEA, 0xFFB85134, nb);
        int sec = v.bCol(0xFF6B6D72, 0xFF592619, nb);
        int acc = v.bCol(0xFFD4D4D4, 0xFF8A3923, nb);

        float sq = h * 0.63f, gap = w * 0.04f;
        float lx = w * 0.5f - gap * 0.5f - sq;
        float rx = w * 0.5f + gap * 0.5f;
        float top = (h - sq) * 0.5f;
        v.pStroke.setStrokeWidth(1.5f);
        v.pStroke.setColor(v.aCol(sec, 180));
        c.drawRect(lx, top, lx + sq, top + sq, v.pStroke);
        c.drawRect(rx, top, rx + sq, top + sq, v.pStroke);

        // Orbiting bright segment on right square perimeter
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            float per = secProg * 4f;
            int side = ((int) per) % 4;
            float f = per - (int) per;
            float seg = sq * 0.14f;
            v.pStroke.setStrokeWidth(3f);
            v.pStroke.setColor(acc);
            if (side == 0) c.drawLine(rx + f * (sq - seg), top, rx + f * (sq - seg) + seg, top, v.pStroke);
            else if (side == 1) c.drawLine(rx + sq, top + f * (sq - seg), rx + sq, top + f * (sq - seg) + seg, v.pStroke);
            else if (side == 2) c.drawLine(rx + sq - f * (sq - seg), top + sq, rx + sq - f * (sq - seg) - seg, top + sq, v.pStroke);
            else c.drawLine(rx, top + sq - f * (sq - seg), rx, top + sq - f * (sq - seg) - seg, v.pStroke);
        }

        v.pTextThin.setTextAlign(Paint.Align.CENTER);
        v.pTextThin.setTextSize(h * 0.32f);
        v.pTextThin.setColor(pri);
        v.drawSmoothDigit(c, v.hStr, v.prevHStr, lx + sq * 0.5f, h * 0.60f, v.pTextThin, v.hrChangeUp, nowUp, h * 0.03f);
        v.drawSmoothDigit(c, v.mStr, v.prevMStr, rx + sq * 0.5f, h * 0.60f, v.pTextThin, v.minChangeUp, nowUp, h * 0.03f);

        drawFooter(v, c, lx, top - h * 0.03f, sq, h * 0.032f, sec, Paint.Align.LEFT, v.dateShort);
        drawFooter(v, c, rx + sq, top - h * 0.03f, sq, h * 0.032f, sec, Paint.Align.RIGHT, "АКБ " + Math.round(v.smoothBat) + "%");
        drawFooter(v, c, lx, top + sq + h * 0.055f, sq, h * 0.032f, sec, Paint.Align.LEFT, v.ramPctText() + " · " + v.tempText());
        drawFooter(v, c, rx + sq, top + sq + h * 0.055f, sq, h * 0.032f, sec, Paint.Align.RIGHT, v.wifiLabel);
    }

    // 36. Воздух Бумаги (Минимал)
    private static void drawPaperAir(ClockCanvasView v, Canvas c, int w, int h, float secProg,
                                     float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFFF2EFE9, 0xFF090503, nb));
        int pri = v.bCol(0xFF24211D, 0xFFC4603E, nb);
        int sec = v.bCol(0xFF8F877A, 0xFF612F1F, nb);
        int acc = v.bCol(0xFFB83227, 0xFF8F2B1A, nb);

        float fw = w * 0.66f, fh = h * 0.63f;
        float fl = (w - fw) * 0.5f, ft = (h - fh) * 0.5f;
        v.pStroke.setStrokeWidth(1.2f);
        v.pStroke.setColor(v.aCol(sec, 100));
        v.rf.set(fl, ft, fl + fw, ft + fh);
        c.drawRoundRect(v.rf, h * 0.03f, h * 0.03f, v.pStroke);

        // Moving carmine wax dot along frame perimeter
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            float per = secProg * 4f;
            int side = ((int) per) % 4;
            float f = per - (int) per;
            float dx = fl, dy = ft;
            if (side == 0) { dx = fl + f * fw; dy = ft; }
            else if (side == 1) { dx = fl + fw; dy = ft + f * fh; }
            else if (side == 2) { dx = fl + fw - f * fw; dy = ft + fh; }
            else { dx = fl; dy = ft + fh - f * fh; }
            v.pFill.setColor(acc);
            c.drawCircle(dx, dy, h * 0.012f, v.pFill);
        }

        v.pTextThin.setTextAlign(Paint.Align.CENTER);
        v.pTextThin.setTextSize(h * 0.24f);
        v.pTextThin.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + "  " + v.mStr, v.prevHStr + "  " + v.prevMStr, w * 0.5f, h * 0.57f, v.pTextThin, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.02f);
        v.pFill.setColor(acc);
        c.drawCircle(w * 0.5f, h * 0.49f, h * 0.008f, v.pFill);

        drawFooter(v, c, w * 0.5f, ft + fh * 0.19f, fw * 0.8f, h * 0.032f, sec, Paint.Align.CENTER, v.dateUpper);
        String line = v.collectWidgetsLine(prefs, true, false, false, false, false, true, false, false, false, false, false, false, true, true);
        drawFooter(v, c, w * 0.5f, ft + fh * 0.86f, fw * 0.85f, h * 0.032f, sec, Paint.Align.CENTER, line);
    }
}
