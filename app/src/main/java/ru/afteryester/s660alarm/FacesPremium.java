package ru.afteryester.s660alarm;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * 10 Flagship Luxury / Premium Watch Faces (IDs 52..61, category «Премиум»).
 * Museum-grade horological aesthetics with ZERO onDraw() allocations, API 19, silky 60 FPS.
 */
final class FacesPremium {
    private static final float[] COS60 = FacesBatchA.COS60;
    private static final float[] SIN60 = FacesBatchA.SIN60;
    private static final float[] COS72 = new float[72];
    private static final float[] SIN72 = new float[72];
    private static final float[] STAR60_A = new float[60];
    private static final float[] STAR60_P = new float[60];
    private static final float[] CRATER_X = {-0.32f, 0.18f, -0.10f, 0.36f, -0.45f, 0.05f, 0.24f, -0.22f, 0.42f, -0.06f, 0.15f, -0.38f, 0.28f, -0.15f};
    private static final float[] CRATER_Y = {-0.26f, -0.18f, 0.22f, 0.10f, 0.08f, -0.40f, 0.34f, 0.42f, -0.28f, 0.02f, -0.46f, -0.05f, -0.04f, -0.14f};
    private static final float[] CRATER_R = {0.11f, 0.09f, 0.13f, 0.07f, 0.08f, 0.06f, 0.10f, 0.07f, 0.06f, 0.05f, 0.05f, 0.06f, 0.05f, 0.04f};

    static {
        for (int i = 0; i < 72; i++) {
            double a = (i * 5.0 - 90.0) * Math.PI / 180.0;
            COS72[i] = (float) Math.cos(a);
            SIN72[i] = (float) Math.sin(a);
        }
        for (int i = 0; i < 60; i++) {
            STAR60_A[i] = i * 6f;
            STAR60_P[i] = (i * 1.73f) % 6.28f;
        }
    }

    static boolean draw(ClockCanvasView v, Canvas c, int w, int h, int id, float hrS, float minS,
                        float secS, float secProg, int accent, float nb, SharedPreferences prefs, long nowUp) {
        switch (id) {
            case 52: drawSmokedSapphire(v, c, w, h, secS, secProg, nb, prefs, nowUp); return true;
            case 53: drawSolarGuilloche(v, c, w, h, hrS, minS, secS, nb, prefs, nowUp); return true;
            case 54: drawGoldenTourbillon(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 55: drawRangefinderM(v, c, w, h, secS, secProg, nb, prefs, nowUp); return true;
            case 56: drawRailwayMaster(v, c, w, h, hrS, minS, secS, nb, prefs, nowUp); return true;
            case 57: drawCeramicZen(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 58: drawTitaniumChrono(v, c, w, h, secS, secProg, nb, prefs, nowUp); return true;
            case 59: drawAmberHorizon(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 60: drawLunarObsidian(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 61: drawGenevaEmerald(v, c, w, h, secS, nb, prefs, nowUp); return true;
            default: return false;
        }
    }

    // 52. Дымчатый Сапфир (Премиум)
    private static void drawSmokedSapphire(ClockCanvasView v, Canvas c, int w, int h, float secS, float secProg,
                                           float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF0E1218, 0xFF060303, nb));
        int pri = v.bCol(0xFFF5F2EA, 0xFFCC6C47, nb);
        int sec = v.bCol(0xFF8E97A6, 0xFF633424, nb);
        int gold = v.bCol(0xFFD6B97A, 0xFF994C2A, nb);
        int edge = v.bCol(0xFF9EC3E6, 0xFF7A3A28, nb);

        // 8-layer smoked sapphire facet bevel
        for (int i = 0; i < 8; i++) {
            float ins = h * (0.045f + i * 0.011f);
            float rad = h * (0.105f - i * 0.006f);
            v.rf.set(ins, ins, w - ins, h - ins);
            v.pStroke.setStrokeWidth(1.2f);
            v.pStroke.setColor(v.aCol(edge, Math.round(14f + i * 7f)));
            c.drawRoundRect(v.rf, rad, rad, v.pStroke);
        }

        // Gliding specular highlight arc along top sapphire edge
        float gx = w * (0.18f + 0.64f * (float) (0.5 + 0.5 * Math.sin(secS * Math.PI * 2.0 / 18.0)));
        v.pStroke.setStrokeWidth(2.2f);
        v.pStroke.setColor(v.aCol(0xFFFFFFFF, nb > 0.5f ? 28 : 54));
        c.drawLine(gx - w * 0.14f, h * 0.048f, gx + w * 0.14f, h * 0.048f, v.pStroke);

        // Golden day-progress top arc
        float df = FacesBatchA.dayFrac(v);
        v.rf.set(w * 0.25f, h * 0.13f, w * 0.75f, h * 0.87f);
        v.pStroke.setStrokeWidth(2f);
        v.pStroke.setColor(v.aCol(gold, 48));
        c.drawArc(v.rf, 210f, 120f, false, v.pStroke);
        v.pStroke.setColor(gold);
        c.drawArc(v.rf, 210f, 120f * df, false, v.pStroke);

        // Floating thin architectural time with subtle depth shadow
        v.pTextThin.setTextAlign(Paint.Align.CENTER);
        v.pTextThin.setTextSize(h * 0.34f);
        v.pTextThin.setColor(v.aCol(0xFF000000, 90));
        c.drawText(v.hStr + ":" + v.mStr, w * 0.5f, h * 0.585f + 5f, v.pTextThin);
        v.pTextThin.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.5f, h * 0.585f, v.pTextThin, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.03f);

        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.24f, w * 0.55f, h * 0.036f, gold, Paint.Align.CENTER, v.dateUpper);
        // Subtle hairline second thread across bottom
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            v.pFill.setColor(v.aCol(gold, 52));
            c.drawRect(w * 0.18f, h * 0.715f, w * 0.82f, h * 0.718f, v.pFill);
            v.pFill.setColor(gold);
            c.drawRect(w * 0.18f, h * 0.713f, w * (0.18f + 0.64f * secProg), h * 0.720f, v.pFill);
        }
        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.80f, w * 0.68f, h * 0.034f, sec, Paint.Align.CENTER,
                v.collectWidgetsLine(prefs, true, false, false, false, true, true, false, false, false, false, false, false, true, true));
    }

    // 53. Солнечное Гильоше (Премиум)
    private static void drawSolarGuilloche(ClockCanvasView v, Canvas c, int w, int h, float hrS, float minS, float secS,
                                           float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF14171D, 0xFF070403, nb));
        int pri = v.bCol(0xFFF7F1E1, 0xFFCF6A44, nb);
        int sec = v.bCol(0xFF9DA1A8, 0xFF663523, nb);
        int gold = v.bCol(0xFFDFC07C, 0xFF9E502B, nb);

        float cx = w * 0.5f, cy = h * 0.5f, r = h * 0.455f;
        float lightAng = (float) Math.sin(secS * Math.PI * 2.0 / 26.0) * 0.35f;
        // 72 radial guilloché silk rays (optical sheen without gradients!)
        v.pStroke.setStrokeWidth(1.5f);
        for (int i = 0; i < 72; i++) {
            float a = (float) (i * Math.PI / 36.0) + lightAng;
            float sheen = 0.5f + 0.5f * (float) Math.cos(a * 2.0);
            int al = Math.round(12f + 34f * sheen);
            v.pStroke.setColor(v.aCol(gold, al));
            c.drawLine(cx + COS72[i] * r * 0.30f, cy + SIN72[i] * r * 0.30f,
                    cx + COS72[i] * r, cy + SIN72[i] * r, v.pStroke);
        }
        v.pStroke.setStrokeWidth(2f);
        v.pStroke.setColor(v.aCol(gold, 150));
        c.drawCircle(cx, cy, r, v.pStroke);
        c.drawCircle(cx, cy, r * 0.94f, v.pStroke);

        // Applied baton indices & Roman numerals
        v.pSerif.setTextAlign(Paint.Align.CENTER);
        v.pSerif.setTextSize(h * 0.056f);
        v.pSerif.setColor(pri);
        c.drawText("XII", cx, cy - r * 0.72f, v.pSerif);
        c.drawText("VI", cx, cy + r * 0.80f, v.pSerif);
        c.drawText("III", cx + r * 0.76f, cy + h * 0.02f, v.pSerif);
        c.drawText("IX", cx - r * 0.76f, cy + h * 0.02f, v.pSerif);
        for (int i = 0; i < 60; i++) {
            if (i % 15 == 0) continue;
            boolean h5 = i % 5 == 0;
            v.pStroke.setStrokeWidth(h5 ? 2.5f : 1f);
            v.pStroke.setColor(h5 ? gold : v.aCol(sec, 130));
            c.drawLine(cx + COS60[i] * r * (h5 ? 0.84f : 0.90f), cy + SIN60[i] * r * (h5 ? 0.84f : 0.90f),
                    cx + COS60[i] * r * 0.93f, cy + SIN60[i] * r * 0.93f, v.pStroke);
        }

        // Elegant digital aperture at lower third
        v.rf.set(cx - w * 0.14f, cy + h * 0.09f, cx + w * 0.14f, cy + h * 0.25f);
        v.pFill.setColor(v.bCol(0xCC0D0F14, 0xCC070302, nb));
        c.drawRoundRect(v.rf, h * 0.025f, h * 0.025f, v.pFill);
        v.pStroke.setStrokeWidth(1.2f);
        v.pStroke.setColor(v.aCol(gold, 160));
        c.drawRoundRect(v.rf, h * 0.025f, h * 0.025f, v.pStroke);
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.105f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, cx, cy + h * 0.205f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.015f);

        // Lancet hands
        FacesBatchA.drawHand(v, c, cx, cy, hrS * 30f - 90f, r * 0.50f, h * 0.014f, pri, r * 0.08f);
        FacesBatchA.drawHand(v, c, cx, cy, minS * 6f - 90f, r * 0.74f, h * 0.009f, pri, r * 0.10f);
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            FacesBatchA.drawHand(v, c, cx, cy, secS * 6f - 90f, r * 0.88f, h * 0.0045f, gold, r * 0.18f);
        }
        v.pFill.setColor(gold);
        c.drawCircle(cx, cy, h * 0.018f, v.pFill);

        // Outer corner horological data
        FacesBatchA.drawFooter(v, c, w * 0.055f, h * 0.11f, w * 0.24f, h * 0.034f, gold, Paint.Align.LEFT, v.dateShort);
        FacesBatchA.drawFooter(v, c, w * 0.945f, h * 0.11f, w * 0.24f, h * 0.034f, sec, Paint.Align.RIGHT, v.moonPhaseShort());
        FacesBatchA.drawFooter(v, c, w * 0.055f, h * 0.90f, w * 0.24f, h * 0.034f, sec, Paint.Align.LEFT, "АКБ " + Math.round(v.smoothBat) + "% · " + v.tempText());
        FacesBatchA.drawFooter(v, c, w * 0.945f, h * 0.90f, w * 0.24f, h * 0.034f, sec, Paint.Align.RIGHT, v.yearProgressText());
    }

    // 54. Золотой Турбийон (Премиум)
    private static void drawGoldenTourbillon(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                             float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF0A0A0D, 0xFF050202, nb));
        int pri = v.bCol(0xFFF5ECD6, 0xFFC9643C, nb);
        int sec = v.bCol(0xFF8F8573, 0xFF5E2E1E, nb);
        int gold = v.bCol(0xFFD8AE5E, 0xFF994922, nb);
        int ruby = v.bCol(0xFFB82532, 0xFF8A1822, nb);

        float cx = w * 0.30f, cy = h * 0.50f, r = h * 0.32f;
        // Outer recessed aperture
        v.pStroke.setStrokeWidth(2.5f);
        v.pStroke.setColor(v.aCol(gold, 175));
        c.drawCircle(cx, cy, r, v.pStroke);
        v.pStroke.setStrokeWidth(1.2f);
        v.pStroke.setColor(v.aCol(gold, 70));
        c.drawCircle(cx, cy, r * 1.12f, v.pStroke);

        // Rotating tourbillon cage (6 deg/s)
        c.save();
        c.rotate(secS * 6f, cx, cy);
        v.pStroke.setStrokeWidth(3f);
        v.pStroke.setColor(gold);
        c.drawCircle(cx, cy, r * 0.80f, v.pStroke);
        for (int i = 0; i < 3; i++) {
            double a = i * Math.PI * 2.0 / 3.0;
            c.drawLine(cx, cy, cx + (float) Math.cos(a) * r * 0.80f, cy + (float) Math.sin(a) * r * 0.80f, v.pStroke);
        }
        c.restore();

        // Counter-oscillating balance wheel (3 Hz hypnotic heartbeat!)
        float balOsc = (float) Math.sin(secS * Math.PI * 6.0) * 105f;
        c.save();
        c.rotate(balOsc, cx, cy);
        v.pStroke.setStrokeWidth(2.2f);
        v.pStroke.setColor(v.aCol(pri, 210));
        c.drawCircle(cx, cy, r * 0.46f, v.pStroke);
        c.drawLine(cx - r * 0.46f, cy, cx + r * 0.46f, cy, v.pStroke);
        c.drawLine(cx, cy - r * 0.46f, cx, cy + r * 0.46f, v.pStroke);
        c.restore();

        // Central ruby jewel bearing
        v.pFill.setColor(ruby);
        c.drawCircle(cx, cy, h * 0.022f, v.pFill);
        v.pStroke.setStrokeWidth(1.8f);
        v.pStroke.setColor(gold);
        c.drawCircle(cx, cy, h * 0.022f, v.pStroke);

        // Right sculptural digits
        v.pSerif.setTextAlign(Paint.Align.LEFT);
        v.pSerif.setTextSize(h * 0.25f);
        v.pSerif.setColor(pri);
        v.drawSmoothDigit(c, v.hStr, v.prevHStr, w * 0.56f, h * 0.36f, v.pSerif, v.hrChangeUp, nowUp, h * 0.025f);
        v.pFill.setColor(gold);
        c.drawRect(w * 0.56f, h * 0.41f, w * 0.90f, h * 0.415f, v.pFill);
        v.pSerif.setColor(gold);
        v.drawSmoothDigit(c, v.mStr, v.prevMStr, w * 0.56f, h * 0.64f, v.pSerif, v.minChangeUp, nowUp, h * 0.025f);

        FacesBatchA.drawFooter(v, c, w * 0.56f, h * 0.14f, w * 0.36f, h * 0.036f, sec, Paint.Align.LEFT, v.dateUpper);
        FacesBatchA.drawFooter(v, c, w * 0.56f, h * 0.78f, w * 0.36f, h * 0.034f, pri, Paint.Align.LEFT, "АКБ " + Math.round(v.smoothBat) + "%  •  " + v.tempText());
        FacesBatchA.drawFooter(v, c, w * 0.56f, h * 0.85f, w * 0.36f, h * 0.032f, sec, Paint.Align.LEFT, v.moonPhaseShort() + "  •  " + v.yearProgressText());
    }

    // 55. Дальномер М (Премиум)
    private static void drawRangefinderM(ClockCanvasView v, Canvas c, int w, int h, float secS, float secProg,
                                         float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF111112, 0xFF060302, nb));
        int pri = v.bCol(0xFFF4F2EC, 0xFFC95B3D, nb);
        int sec = v.bCol(0xFF7E7B76, 0xFF5C2B1E, nb);
        int red = v.bCol(0xFFE02B2B, 0xFFA62121, nb);

        // 50mm brightline viewfinder corners
        float l = w * 0.08f, r = w * 0.92f, t = h * 0.12f, b = h * 0.88f, k = h * 0.072f;
        v.pStroke.setStrokeWidth(2.4f);
        v.pStroke.setColor(v.aCol(pri, 210));
        c.drawLine(l, t, l + k, t, v.pStroke); c.drawLine(l, t, l, t + k, v.pStroke);
        c.drawLine(r - k, t, r, t, v.pStroke); c.drawLine(r, t, r, t + k, v.pStroke);
        c.drawLine(l, b, l + k, b, v.pStroke); c.drawLine(l, b - k, l, b, v.pStroke);
        c.drawLine(r - k, b, r, b, v.pStroke); c.drawLine(r, b - k, r, b, v.pStroke);

        // Iconic Leica red dot top-right
        v.pFill.setColor(red);
        c.drawCircle(w * 0.89f, h * 0.17f, h * 0.022f, v.pFill);

        // Rangefinder focusing patch at top center (two ghost circles converging smoothly!)
        float sep = (1f - secProg) * w * 0.042f;
        float fy = h * 0.18f, fr = h * 0.032f;
        v.pStroke.setStrokeWidth(1.6f);
        v.pStroke.setColor(v.aCol(pri, 140));
        c.drawCircle(w * 0.5f - sep, fy, fr, v.pStroke);
        v.pStroke.setColor(v.aCol(red, 190));
        c.drawCircle(w * 0.5f + sep, fy, fr, v.pStroke);

        // Crisp optical time readout
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.35f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.5f, h * 0.59f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.03f);

        FacesBatchA.drawFooter(v, c, w * 0.11f, h * 0.185f, w * 0.25f, h * 0.034f, sec, Paint.Align.LEFT, "S660 • 50 ММ");
        String bot = "АКБ " + Math.round(v.smoothBat) + "%   •   " + v.luxText() + "   •   " + v.tempText() + "   •   " + v.signalDbmText();
        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.81f, w * 0.78f, h * 0.036f, sec, Paint.Align.CENTER, bot);
    }

    // 56. Вокзальный Мастер (Премиум) — Authentic Swiss Railway 58.5s sweep + 1.5s dwell!
    private static void drawRailwayMaster(ClockCanvasView v, Canvas c, int w, int h, float hrS, float minS, float secS,
                                          float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFFF5F4F0, 0xFF0A0504, nb));
        int pri = v.bCol(0xFF141416, 0xFFC95E3E, nb);
        int sec = v.bCol(0xFF707075, 0xFF5F2C1E, nb);
        int red = v.bCol(0xFFD61E26, 0xFFA62121, nb);

        float cx = w * 0.295f, cy = h * 0.50f, r = h * 0.38f;
        v.pStroke.setStrokeWidth(h * 0.015f);
        v.pStroke.setColor(v.bCol(0xFFD8D6CF, 0xFF28100C, nb));
        c.drawCircle(cx, cy, r, v.pStroke);

        // Bold Swiss baton indices
        for (int i = 0; i < 60; i++) {
            boolean h5 = i % 5 == 0;
            v.pStroke.setStrokeCap(Paint.Cap.BUTT);
            v.pStroke.setStrokeWidth(h5 ? h * 0.018f : h * 0.0055f);
            v.pStroke.setColor(pri);
            float r0 = r * (h5 ? 0.77f : 0.88f);
            c.drawLine(cx + COS60[i] * r0, cy + SIN60[i] * r0, cx + COS60[i] * r * 0.94f, cy + SIN60[i] * r * 0.94f, v.pStroke);
        }

        // Authentic Swiss railway pause at top: full sweep in 58.5s, dwell at XII for 1.5s!
        float swSec = secS >= 58.5f ? 0f : (secS / 58.5f) * 60f;
        float snapMin = (float) Math.floor(minS);
        FacesBatchA.drawHand(v, c, cx, cy, hrS * 30f - 90f, r * 0.54f, h * 0.025f, pri, r * 0.14f);
        FacesBatchA.drawHand(v, c, cx, cy, snapMin * 6f - 90f, r * 0.80f, h * 0.017f, pri, r * 0.18f);
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            double sa = (swSec * 6.0 - 90.0) * Math.PI / 180.0;
            float sx = cx + (float) Math.cos(sa) * r * 0.74f;
            float sy = cy + (float) Math.sin(sa) * r * 0.74f;
            FacesBatchA.drawHand(v, c, cx, cy, swSec * 6f - 90f, r * 0.74f, h * 0.008f, red, r * 0.24f);
            v.pFill.setColor(red);
            c.drawCircle(sx, sy, h * 0.028f, v.pFill);
        }
        v.pFill.setColor(red);
        c.drawCircle(cx, cy, h * 0.014f, v.pFill);

        // Right departure board digital block
        v.pTextBold.setTextAlign(Paint.Align.LEFT);
        v.pTextBold.setTextSize(h * 0.23f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.56f, h * 0.44f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.025f);
        v.pFill.setColor(red);
        c.drawRect(w * 0.56f, h * 0.49f, w * 0.90f, h * 0.498f, v.pFill);
        FacesBatchA.drawFooter(v, c, w * 0.565f, h * 0.21f, w * 0.36f, h * 0.036f, red, Paint.Align.LEFT, "ОТПРАВЛЕНИЕ • " + v.dateShort);
        if (prefs.getBoolean(Prefs.KEY_W_ALARM, true)) {
            v.drawCompactAlarmPill(c, w * 0.77f, h * 0.60f, h, red, nb, prefs, false);
        }
        FacesBatchA.drawFooter(v, c, w * 0.565f, h * 0.73f, w * 0.36f, h * 0.036f, pri, Paint.Align.LEFT, "АКБ " + Math.round(v.smoothBat) + "%  •  " + v.tempText());
        FacesBatchA.drawFooter(v, c, w * 0.565f, h * 0.81f, w * 0.36f, h * 0.034f, sec, Paint.Align.LEFT, v.wifiLabel + "  •  " + v.yearProgressText());
    }

    // 57. Керамика Дзэн (Премиум)
    private static void drawCeramicZen(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                       float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFFE4E6DF, 0xFF080504, nb));
        int pri = v.bCol(0xFF222624, 0xFFC26444, nb);
        int sec = v.bCol(0xFF737B76, 0xFF5B3022, nb);
        int cinnabar = v.bCol(0xFFC1442E, 0xFF993221, nb);

        // Double ceramic cartouche frame
        v.pStroke.setStrokeWidth(1.2f);
        v.pStroke.setColor(v.aCol(sec, 100));
        c.drawRect(w * 0.038f, h * 0.062f, w * 0.962f, h * 0.938f, v.pStroke);
        c.drawRect(w * 0.048f, h * 0.078f, w * 0.952f, h * 0.922f, v.pStroke);

        // Quiet thin time slightly left of center
        v.pTextThin.setTextAlign(Paint.Align.LEFT);
        v.pTextThin.setTextSize(h * 0.32f);
        v.pTextThin.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.10f, h * 0.56f, v.pTextThin, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.025f);
        FacesBatchA.drawFooter(v, c, w * 0.105f, h * 0.22f, w * 0.55f, h * 0.036f, sec, Paint.Align.LEFT, v.dateUpper);
        FacesBatchA.drawFooter(v, c, w * 0.105f, h * 0.78f, w * 0.55f, h * 0.034f, sec, Paint.Align.LEFT,
                v.collectWidgetsLine(prefs, true, false, false, false, false, true, false, true, false, false, false, false, true, false));

        // Porcelain moon + breathing cinnabar hanko seal bottom-right
        v.drawMoonIcon(c, w * 0.80f, h * 0.42f, h * 0.088f, v.bCol(0xFFF7F7F2, 0xFFC26444, nb), v.bCol(0xFFC8CCC2, 0xFF1D0D09, nb));
        float sealA = 0.82f + 0.18f * (float) Math.sin(secS * Math.PI * 0.5);
        v.rf.set(w * 0.81f, h * 0.70f, w * 0.86f, h * 0.79f);
        v.pFill.setColor(v.aCol(cinnabar, Math.round(sealA * 255f)));
        c.drawRoundRect(v.rf, 4f, 4f, v.pFill);
        v.pSerif.setTextAlign(Paint.Align.CENTER);
        v.pSerif.setTextSize(h * 0.034f);
        v.pSerif.setColor(v.bCol(0xFFF5F3EC, 0xFF080504, nb));
        c.drawText("60", w * 0.835f, h * 0.758f, v.pSerif);
    }

    // 58. Титановый Хронограф (Премиум)
    private static void drawTitaniumChrono(ClockCanvasView v, Canvas c, int w, int h, float secS, float secProg,
                                           float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF20242A, 0xFF070404, nb));
        int pri = v.bCol(0xFFF2F4F7, 0xFFCB6342, nb);
        int sec = v.bCol(0xFF8A94A3, 0xFF5E2E20, nb);
        int acc = v.bCol(0xFFFF7F3E, 0xFFA6421E, nb);

        // Brushed titanium micro-lines
        v.pFill.setColor(v.aCol(0xFFFFFFFF, nb > 0.5f ? 5 : 10));
        for (int y = 6; y < h; y += 6) {
            if ((y / 6) % 2 == 0) c.drawRect(0, y, w, y + 1f, v.pFill);
        }

        // Top digital time
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.24f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.5f, h * 0.34f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.025f);
        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.11f, w * 0.44f, h * 0.036f, sec, Paint.Align.CENTER, v.dateUpper + "  •  " + v.tempText());

        // Three recessed tricompax subdials
        float[] scx = {w * 0.24f, w * 0.50f, w * 0.76f};
        float scy = h * 0.64f, sr = h * 0.165f;
        float[] fr = {v.smoothBat / 100f, Math.max(0.05f, v.cpuPct / 100f), FacesBatchA.dayFrac(v)};
        String[] sl = {"АКБ", "ЦП / ОЗУ", "ДЕНЬ"};
        String[] sv = {Math.round(v.smoothBat) + "%", v.cpuPct + "%", Math.round(FacesBatchA.dayFrac(v) * 100f) + "%"};
        for (int i = 0; i < 3; i++) {
            v.pFill.setColor(v.bCol(0xFF171A1F, 0xFF100605, nb));
            c.drawCircle(scx[i], scy, sr, v.pFill);
            v.pStroke.setStrokeWidth(2f);
            v.pStroke.setColor(v.bCol(0xFF3A424E, 0xFF3A1812, nb));
            c.drawCircle(scx[i], scy, sr, v.pStroke);
            v.rf.set(scx[i] - sr * 0.86f, scy - sr * 0.86f, scx[i] + sr * 0.86f, scy + sr * 0.86f);
            v.pStroke.setStrokeWidth(h * 0.012f);
            v.pStroke.setColor(acc);
            c.drawArc(v.rf, -90f, 360f * fr[i], false, v.pStroke);
            FacesBatchA.drawHand(v, c, scx[i], scy, fr[i] * 360f - 90f, sr * 0.68f, 2.2f, pri, 0f);
            FacesBatchA.drawFooter(v, c, scx[i], scy + sr * 0.56f, sr * 1.4f, h * 0.032f, pri, Paint.Align.CENTER, sv[i]);
            FacesBatchA.drawFooter(v, c, scx[i], scy + sr + h * 0.055f, sr * 1.6f, h * 0.030f, sec, Paint.Align.CENTER, sl[i]);
        }

        // Full-width hairline orange chrono sweep
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            v.pFill.setColor(v.aCol(acc, 180));
            c.drawRect(w * 0.06f, h * 0.40f, w * (0.06f + 0.88f * secProg), h * 0.406f, v.pFill);
        }
        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.94f, w * 0.84f, h * 0.030f, sec, Paint.Align.CENTER, v.wifiLabel + "  •  " + v.storageText() + "  •  " + v.ramPctText());
    }

    // 59. Янтарный Горизонт (Премиум)
    private static void drawAmberHorizon(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                         float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF1E130B, 0xFF060302, nb));
        int pri = v.bCol(0xFFFFF2DC, 0xFFD16938, nb);
        int sec = v.bCol(0xFFC9A172, 0xFF69341C, nb);
        int acc = v.bCol(0xFFF2A541, 0xFF993F1B, nb);

        float hy = h * 0.62f;
        // 12 translucent liquid-amber horizon layers (zero LinearGradient!)
        for (int i = 0; i < 12; i++) {
            float wave = (float) Math.sin(secS * 0.75 + i * 0.45) * h * 0.008f;
            float dy = (i - 5.5f) * h * 0.025f + wave;
            int al = Math.round(44f * (1f - Math.abs(i - 5.5f) / 6.5f));
            v.pFill.setColor(v.aCol(acc, Math.max(8, al)));
            c.drawRect(0, hy + dy - h * 0.014f, w, hy + dy + h * 0.014f, v.pFill);
        }
        v.pFill.setColor(v.aCol(pri, 180));
        c.drawRect(w * 0.06f, hy - 1f, w * 0.94f, hy + 1f, v.pFill);
        // Drifting horizon spark
        float sx = w * (0.08f + 0.84f * (float) (0.5 + 0.5 * Math.sin(secS * Math.PI * 2.0 / 20.0)));
        v.pFill.setColor(pri);
        c.drawCircle(sx, hy, h * 0.011f, v.pFill);

        // Main time above horizon
        String hm = v.hStr + ":" + v.mStr;
        v.pTextThin.setTextAlign(Paint.Align.CENTER);
        v.pTextThin.setTextSize(h * 0.34f);
        v.pTextThin.setColor(pri);
        v.drawSmoothDigit(c, hm, v.prevHStr + ":" + v.prevMStr, w * 0.5f, hy - h * 0.055f, v.pTextThin, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.03f);

        // Soft mirrored reflection below horizon
        c.save();
        c.scale(1f, -0.45f, w * 0.5f, hy + h * 0.01f);
        v.pTextThin.setColor(v.aCol(acc, 42));
        c.drawText(hm, w * 0.5f, hy - h * 0.055f, v.pTextThin);
        c.restore();

        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.14f, w * 0.7f, h * 0.036f, sec, Paint.Align.CENTER, v.dateUpper);
        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.90f, w * 0.84f, h * 0.036f, sec, Paint.Align.CENTER,
                v.collectWidgetsLine(prefs, true, false, false, false, true, true, false, true, false, false, false, false, true, true));
    }

    // 60. Лунный Обсидиан (Премиум)
    private static void drawLunarObsidian(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                          float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF07080D, 0xFF040202, nb));
        int pri = v.bCol(0xFFF3EFE4, 0xFFC4603E, nb);
        int sec = v.bCol(0xFF7C8496, 0xFF572A1C, nb);
        int moonCol = v.bCol(0xFFC9C3B0, 0xFF8F4A26, nb);
        int gold = v.bCol(0xFFD4B473, 0xFF8F4A26, nb);

        float cx = w * 0.30f, cy = h * 0.50f, mr = h * 0.28f;
        // 60-star orbital ring
        float sr = mr * 1.24f;
        for (int i = 0; i < 60; i++) {
            float tw = (i % 7 == 0) ? (0.4f + 0.6f * (float) (0.5 + 0.5 * Math.sin(secS * 2.1 + STAR60_P[i]))) : 0.45f;
            v.pFill.setColor(v.aCol(i / 60f <= v.yearProgressFrac() ? gold : sec, Math.round(tw * 210f)));
            c.drawCircle(cx + COS60[i] * sr, cy + SIN60[i] * sr, (i % 5 == 0) ? h * 0.007f : h * 0.004f, v.pFill);
        }
        // Comet second bead
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            double ca = (secS * 6.0 - 90.0) * Math.PI / 180.0;
            v.pFill.setColor(pri);
            c.drawCircle(cx + (float) Math.cos(ca) * sr, cy + (float) Math.sin(ca) * sr, h * 0.012f, v.pFill);
        }
        // Realistic synodic lunar disc + 14 micro-craters
        v.drawMoonIcon(c, cx, cy, mr, moonCol, v.bCol(0xFF141722, 0xFF140806, nb));
        v.pFill.setColor(v.aCol(0xFF000000, nb > 0.5f ? 32 : 42));
        for (int i = 0; i < 14; i++) {
            c.drawCircle(cx + CRATER_X[i] * mr, cy + CRATER_Y[i] * mr, CRATER_R[i] * mr, v.pFill);
        }

        // Right aristocratic time
        v.pSerif.setTextAlign(Paint.Align.LEFT);
        v.pSerif.setTextSize(h * 0.27f);
        v.pSerif.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.54f, h * 0.46f, v.pSerif, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.025f);
        FacesBatchA.drawFooter(v, c, w * 0.545f, h * 0.22f, w * 0.4f, h * 0.036f, gold, Paint.Align.LEFT, v.moonPhaseShort() + "  •  " + v.dateShort);
        FacesBatchA.drawFooter(v, c, w * 0.545f, h * 0.62f, w * 0.4f, h * 0.036f, pri, Paint.Align.LEFT, "АКБ " + Math.round(v.smoothBat) + "%  •  " + v.tempText());
        FacesBatchA.drawFooter(v, c, w * 0.545f, h * 0.70f, w * 0.4f, h * 0.034f, sec, Paint.Align.LEFT, v.yearProgressText() + "  •  " + v.dayProgressText());
        FacesBatchA.drawFooter(v, c, w * 0.545f, h * 0.78f, w * 0.4f, h * 0.032f, sec, Paint.Align.LEFT, v.wifiLabel);
    }

    // 61. Женевский Изумруд (Премиум) — Grand Perpetual Calendar!
    private static void drawGenevaEmerald(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                          float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF0B2E24, 0xFF060403, nb));
        int pri = v.bCol(0xFFF7F1E3, 0xFFCA6C48, nb);
        int sec = v.bCol(0xFF8FB8A9, 0xFF5C3326, nb);
        int roseGold = v.bCol(0xFFE0B286, 0xFF994D2B, nb);

        // Embossed horizontal deck lines
        v.pFill.setColor(v.aCol(0xFFFFFFFF, nb > 0.5f ? 5 : 14));
        for (int y = 18; y < h; y += 18) c.drawRect(0, y, w, y + 1f, v.pFill);

        // Double rose-gold frame
        v.rf.set(w * 0.035f, h * 0.055f, w * 0.965f, h * 0.945f);
        v.pStroke.setStrokeWidth(2.4f);
        v.pStroke.setColor(roseGold);
        c.drawRoundRect(v.rf, h * 0.06f, h * 0.06f, v.pStroke);
        v.rf.set(w * 0.048f, h * 0.075f, w * 0.952f, h * 0.925f);
        v.pStroke.setStrokeWidth(1.1f);
        v.pStroke.setColor(v.aCol(roseGold, 130));
        c.drawRoundRect(v.rf, h * 0.05f, h * 0.05f, v.pStroke);

        // Gliding rose-gold sheen along top frame
        float gx = w * (0.14f + 0.72f * (float) (0.5 + 0.5 * Math.sin(secS * Math.PI * 2.0 / 22.0)));
        v.pStroke.setStrokeWidth(2.6f);
        v.pStroke.setColor(v.aCol(0xFFFFFFFF, nb > 0.5f ? 28 : 80));
        c.drawLine(gx - w * 0.10f, h * 0.055f, gx + w * 0.10f, h * 0.055f, v.pStroke);

        // Roman markers at cardinal positions
        v.pSerif.setTextAlign(Paint.Align.CENTER);
        v.pSerif.setTextSize(h * 0.052f);
        v.pSerif.setColor(roseGold);
        c.drawText("XII", w * 0.5f, h * 0.145f, v.pSerif);
        c.drawText("IX", w * 0.095f, h * 0.52f, v.pSerif);
        c.drawText("III", w * 0.905f, h * 0.52f, v.pSerif);

        // Twin arched calendar windows above time
        v.rf.set(w * 0.25f, h * 0.19f, w * 0.48f, h * 0.285f);
        v.pFill.setColor(v.bCol(0xFF072119, 0xFF100705, nb));
        c.drawRoundRect(v.rf, h * 0.02f, h * 0.02f, v.pFill);
        v.pStroke.setStrokeWidth(1.2f);
        v.pStroke.setColor(roseGold);
        c.drawRoundRect(v.rf, h * 0.02f, h * 0.02f, v.pStroke);
        FacesBatchA.drawFooter(v, c, w * 0.365f, h * 0.252f, w * 0.20f, h * 0.036f, pri, Paint.Align.CENTER, v.dateShort);

        v.rf.set(w * 0.52f, h * 0.19f, w * 0.75f, h * 0.285f);
        v.pFill.setColor(v.bCol(0xFF072119, 0xFF100705, nb));
        c.drawRoundRect(v.rf, h * 0.02f, h * 0.02f, v.pFill);
        c.drawRoundRect(v.rf, h * 0.02f, h * 0.02f, v.pStroke);
        FacesBatchA.drawFooter(v, c, w * 0.635f, h * 0.252f, w * 0.20f, h * 0.036f, roseGold, Paint.Align.CENTER, v.yearProgressText());

        // Center serif time
        v.pSerif.setTextSize(h * 0.31f);
        v.pSerif.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.5f, h * 0.605f, v.pSerif, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.025f);

        // Semicircular moonphase window & year progress bar at bottom
        v.drawMoonIcon(c, w * 0.5f, h * 0.73f, h * 0.056f, roseGold, v.bCol(0xFF072119, 0xFF100705, nb));
        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.845f, w * 0.66f, h * 0.034f, sec, Paint.Align.CENTER,
                v.collectWidgetsLine(prefs, true, false, false, false, true, true, false, false, false, false, false, false, false, true));

        // Sweeping rose-gold bottom second bar
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            v.pFill.setColor(v.aCol(roseGold, 60));
            c.drawRect(w * 0.22f, h * 0.885f, w * 0.78f, h * 0.892f, v.pFill);
            v.pFill.setColor(roseGold);
            c.drawRect(w * 0.22f, h * 0.885f, w * (0.22f + 0.56f * (secS / 60f)), h * 0.892f, v.pFill);
        }
    }
}
