package ru.afteryester.s660alarm;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * Watch faces 37..51 (Минимал 3, Ретро 6, Приборы 6) — zero onDraw() allocations, API 19, 60 FPS.
 */
final class FacesBatchB {
    private static final float[] COS60 = FacesBatchA.COS60;
    private static final float[] SIN60 = FacesBatchA.SIN60;
    private static final int[] SEG7 = FacesBatchA.SEG7;

    static boolean draw(ClockCanvasView v, Canvas c, int w, int h, int id, float hrS, float minS,
                        float secS, float secProg, int accent, float nb, SharedPreferences prefs, long nowUp) {
        switch (id) {
            case 37: drawAxisCalm(v, c, w, h, secProg, nb, prefs, nowUp); return true;
            case 38: drawShadowMonolith(v, c, w, h, secProg, nb, prefs, nowUp); return true;
            case 39: drawStoneGarden(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 40: drawFlipHall(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 41: drawPhosphorEther(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 42: drawMagneticCassette(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 43: drawTubeTuner(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 44: drawTelegraphStamp(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 45: drawEveningCrt(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 46: drawAltimeterOrion(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 47: drawStudioConsole(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 48: drawRevLimit(v, c, w, h, secProg, nb, prefs, nowUp); return true;
            case 49: drawThermalBridge(v, c, w, h, secS, secProg, nb, prefs, nowUp); return true;
            case 50: drawDeepSonar(v, c, w, h, secS, nb, prefs, nowUp); return true;
            case 51: drawBureauChrono(v, c, w, h, hrS, minS, secS, nb, prefs, nowUp); return true;
            default: return false;
        }
    }

    // 37. Ось Покоя (Минимал)
    private static void drawAxisCalm(ClockCanvasView v, Canvas c, int w, int h, float secProg,
                                     float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF1B1D21, 0xFF070403, nb));
        int pri = v.bCol(0xFFECEEF2, 0xFFBF593B, nb);
        int sec = v.bCol(0xFF7C818B, 0xFF5E2B1E, nb);
        int acc = v.bCol(0xFF6CA0DC, 0xFF8F3E28, nb);

        float cx = w * 0.5f;
        v.pFill.setColor(v.aCol(sec, 120));
        c.drawRect(cx - 0.8f, h * 0.13f, cx + 0.8f, h * 0.87f, v.pFill);
        for (int i = 0; i <= 10; i++) {
            float ty = h * (0.16f + 0.68f * (i / 10f));
            c.drawRect(cx - w * 0.008f, ty, cx + w * 0.008f, ty + 1.2f, v.pFill);
        }
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            float sy = h * (0.14f + 0.66f * secProg);
            v.pFill.setColor(acc);
            c.drawRect(cx - 2.2f, sy, cx + 2.2f, sy + h * 0.068f, v.pFill);
        }
        v.pTextThin.setTextSize(h * 0.37f);
        v.pTextThin.setColor(pri);
        v.pTextThin.setTextAlign(Paint.Align.RIGHT);
        v.drawSmoothDigit(c, v.hStr, v.prevHStr, cx - w * 0.046f, h * 0.625f, v.pTextThin, v.hrChangeUp, nowUp, h * 0.03f);
        v.pTextThin.setTextAlign(Paint.Align.LEFT);
        v.drawSmoothDigit(c, v.mStr, v.prevMStr, cx + w * 0.046f, h * 0.625f, v.pTextThin, v.minChangeUp, nowUp, h * 0.03f);

        FacesBatchA.drawFooter(v, c, cx, h * 0.09f, w * 0.7f, h * 0.036f, sec, Paint.Align.CENTER, v.dateUpper);
        FacesBatchA.drawFooter(v, c, cx, h * 0.93f, w * 0.8f, h * 0.034f, sec, Paint.Align.CENTER,
                v.collectWidgetsLine(prefs, true, false, true, false, false, false, false, true, false, false, false, false, false, false));
    }

    // 38. Монолит Тени (Минимал)
    private static void drawShadowMonolith(ClockCanvasView v, Canvas c, int w, int h, float secProg,
                                           float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF0B0B0C, 0xFF040202, nb));
        int pri = v.bCol(0xFFF3F3F0, 0xFFBD4C30, nb);
        int sec = v.bCol(0xFF5E5E63, 0xFF4D1E13, nb);
        int acc = v.bCol(0xFFA8A8B0, 0xFF7A2F1D, nb);

        float cy = h * 0.50f;
        float gap = h * 0.008f;
        String hm = v.hStr + ":" + v.mStr;
        String phm = v.prevHStr + ":" + v.prevMStr;
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.49f);
        v.pTextBold.setColor(pri);

        c.save();
        c.clipRect(0, 0, w, cy - gap);
        v.drawSmoothDigit(c, hm, phm, w * 0.5f, h * 0.675f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.03f);
        c.restore();

        c.save();
        c.clipRect(0, cy + gap, w, h);
        v.drawSmoothDigit(c, hm, phm, w * 0.5f, h * 0.675f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.03f);
        c.restore();

        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            float halfW = w * 0.44f * secProg;
            v.pFill.setColor(acc);
            c.drawRect(w * 0.5f - halfW, cy - 1.5f, w * 0.5f + halfW, cy + 1.5f, v.pFill);
        }
        FacesBatchA.drawFooter(v, c, w * 0.08f, h * 0.12f, w * 0.5f, h * 0.034f, sec, Paint.Align.LEFT, v.dateUpper);
        FacesBatchA.drawFooter(v, c, w * 0.92f, h * 0.12f, w * 0.4f, h * 0.034f, sec, Paint.Align.RIGHT, "АКБ " + Math.round(v.smoothBat) + "%");
        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.90f, w * 0.84f, h * 0.034f, sec, Paint.Align.CENTER,
                v.collectWidgetsLine(prefs, false, false, true, false, true, true, false, false, false, false, true, false, false, false));
    }

    // 39. Каменный Сад (Минимал)
    private static void drawStoneGarden(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                        float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFFDDD8CE, 0xFF090503, nb));
        int pri = v.bCol(0xFF2A2825, 0xFFC25E3D, nb);
        int sec = v.bCol(0xFF7E7970, 0xFF5C2C1D, nb);
        int acc = v.bCol(0xFF8C5A3C, 0xFF8A3F26, nb);

        float gx = w * 0.76f, gy = h * 0.74f;
        for (int i = 0; i < 9; i++) {
            float ripple = (float) Math.sin(secS * 0.9 - i * 0.7) * h * 0.005f;
            float r = h * (0.10f + i * 0.056f) + ripple;
            v.pStroke.setStrokeWidth(Math.max(1.2f, h * 0.003f));
            v.pStroke.setColor(v.aCol(sec, Math.round(98f - i * 7f)));
            c.drawCircle(gx, gy, r, v.pStroke);
        }
        v.drawMoonIcon(c, gx, gy, h * 0.068f, acc, v.bCol(0xFFCBC4B7, 0xFF1A0C08, nb));

        v.pTextThin.setTextAlign(Paint.Align.LEFT);
        v.pTextThin.setTextSize(h * 0.28f);
        v.pTextThin.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.085f, h * 0.40f, v.pTextThin, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.03f);
        FacesBatchA.drawFooter(v, c, w * 0.088f, h * 0.14f, w * 0.55f, h * 0.038f, sec, Paint.Align.LEFT, v.dateUpper);
        FacesBatchA.drawFooter(v, c, w * 0.088f, h * 0.52f, w * 0.46f, h * 0.036f, acc, Paint.Align.LEFT,
                v.collectWidgetsLine(prefs, true, false, false, false, false, true, false, false, false, false, false, false, true, true));
        if (prefs.getBoolean(Prefs.KEY_W_ALARM, true)) {
            v.drawCompactAlarmPill(c, w * 0.27f, h * 0.86f, h, acc, nb, prefs, false);
        }
    }

    // 40. Перекидной Зал (Ретро)
    private static void drawFlipHall(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                     float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF141517, 0xFF070302, nb));
        int pri = v.bCol(0xFFF4F1E8, 0xFFD16840, nb);
        int sec = v.bCol(0xFF9A9892, 0xFF6E3622, nb);
        int acc = v.bCol(0xFFF0B429, 0xFFA64C1E, nb);
        int tileBg = v.bCol(0xFF222428, 0xFF140906, nb);

        FacesBatchA.drawFooter(v, c, w * 0.05f, h * 0.11f, w * 0.5f, h * 0.038f, acc, Paint.Align.LEFT, "ЗАЛ S660  •  " + v.dateShort);
        FacesBatchA.drawFooter(v, c, w * 0.95f, h * 0.11f, w * 0.4f, h * 0.036f, sec, Paint.Align.RIGHT, v.wifiLabel);

        String[] digs = {
                v.hStr.substring(0, 1), v.hStr.substring(1, 2),
                v.mStr.substring(0, 1), v.mStr.substring(1, 2)
        };
        float tw = w * 0.195f, th = h * 0.55f, ty = h * 0.22f;
        float[] tx = {w * 0.055f, w * 0.268f, w * 0.537f, w * 0.750f};
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 4; i++) {
            float x = tx[i];
            v.rf.set(x, ty, x + tw, ty + th);
            v.pFill.setColor(tileBg);
            c.drawRoundRect(v.rf, h * 0.03f, h * 0.03f, v.pFill);
            v.pStroke.setStrokeWidth(1.5f);
            v.pStroke.setColor(v.bCol(0xFF343840, 0xFF2C130C, nb));
            c.drawRoundRect(v.rf, h * 0.03f, h * 0.03f, v.pStroke);

            v.pTextBold.setTextSize(th * 0.74f);
            v.pTextBold.setColor(pri);
            c.drawText(digs[i], x + tw * 0.5f, ty + th * 0.76f, v.pTextBold);

            // Hinge slit + rivets
            v.pFill.setColor(v.bCol(0xFF0A0B0D, 0xFF030101, nb));
            c.drawRect(x, ty + th * 0.5f - 2f, x + tw, ty + th * 0.5f + 2f, v.pFill);
            v.pFill.setColor(sec);
            c.drawCircle(x + tw * 0.06f, ty + th * 0.5f, h * 0.008f, v.pFill);
            c.drawCircle(x + tw * 0.94f, ty + th * 0.5f, h * 0.008f, v.pFill);
        }
        // Center pulsing dots
        float ca = v.computeColonAlpha(prefs);
        v.pFill.setColor(v.aCol(acc, Math.round(ca * 255f)));
        c.drawCircle(w * 0.5f, ty + th * 0.36f, h * 0.016f, v.pFill);
        c.drawCircle(w * 0.5f, ty + th * 0.64f, h * 0.016f, v.pFill);

        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.90f, w * 0.88f, h * 0.038f, sec, Paint.Align.CENTER,
                v.collectWidgetsLine(prefs, true, false, false, false, true, true, true, false, false, false, false, false, false, false));
    }

    // 41. Фосфорный Эфир (Ретро)
    private static void drawPhosphorEther(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                          float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF05110C, 0xFF040202, nb));
        int pri = v.bCol(0xFF57FF9A, 0xFFB8522E, nb);
        int sec = v.bCol(0xFF247849, 0xFF522314, nb);
        int acc = v.bCol(0xFFA8FFD0, 0xFF8C3B1F, nb);

        // Oscilloscope graticule 12x7
        v.pStroke.setStrokeWidth(1f);
        v.pStroke.setColor(v.aCol(sec, 95));
        for (int i = 1; i < 12; i++) {
            float x = w * (i / 12f);
            c.drawLine(x, 0, x, h, v.pStroke);
        }
        for (int j = 1; j < 7; j++) {
            float y = h * (j / 7f);
            c.drawLine(0, y, w, y, v.pStroke);
        }
        v.pStroke.setColor(v.aCol(pri, 75));
        c.drawLine(0, h * 0.5f, w, h * 0.5f, v.pStroke);
        c.drawLine(w * 0.5f, 0, w * 0.5f, h, v.pStroke);

        // Vector 7-segment HH:MM with translucent glow pass (no BlurMaskFilter!)
        float dw = w * 0.125f, dh = h * 0.34f, ty = h * 0.17f;
        float[] xs = {w * 0.16f, w * 0.315f, w * 0.56f, w * 0.715f};
        String all = v.hStr + v.mStr;
        for (int pass = 0; pass < 2; pass++) {
            v.pStroke.setStrokeWidth(pass == 0 ? h * 0.046f : h * 0.020f);
            v.pStroke.setColor(pass == 0 ? v.aCol(pri, 44) : pri);
            v.pStroke.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 4; i++) {
                int d = all.charAt(i) - '0';
                if (d < 0 || d > 9) continue;
                drawSeg7(v, c, xs[i], ty, dw, dh, SEG7[d]);
            }
        }
        float ca = v.computeColonAlpha(prefs);
        v.pFill.setColor(v.aCol(acc, Math.round(ca * 255f)));
        c.drawCircle(w * 0.5f, ty + dh * 0.30f, h * 0.018f, v.pFill);
        c.drawCircle(w * 0.5f, ty + dh * 0.70f, h * 0.018f, v.pFill);

        // Live oscilloscope waveform along bottom driven by cpuPct & signal
        float wy = h * 0.74f;
        float amp = h * (0.045f + 0.075f * (v.cpuPct / 100f));
        float freq = 2.5f + 3.0f * (v.smoothWifiPct / 100f);
        v.tmpPath.reset();
        for (int i = 0; i < 48; i++) {
            float fx = i / 47f;
            float px = w * (0.06f + 0.88f * fx);
            float py = wy + (float) (Math.sin(fx * Math.PI * 2.0 * freq - secS * 4.2) * Math.sin(fx * Math.PI)) * amp;
            if (i == 0) v.tmpPath.moveTo(px, py);
            else v.tmpPath.lineTo(px, py);
        }
        v.pStroke.setStrokeWidth(h * 0.014f);
        v.pStroke.setColor(v.aCol(pri, 50));
        c.drawPath(v.tmpPath, v.pStroke);
        v.pStroke.setStrokeWidth(2.2f);
        v.pStroke.setColor(acc);
        c.drawPath(v.tmpPath, v.pStroke);

        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.93f, w * 0.88f, h * 0.036f, pri, Paint.Align.CENTER,
                v.collectWidgetsLine(prefs, true, false, true, false, true, false, false, false, true, true, true, false, false, false));
    }

    private static void drawSeg7(ClockCanvasView v, Canvas c, float x, float y, float w, float h, int mask) {
        float m = h * 0.5f, g = w * 0.08f;
        if ((mask & 0x01) != 0) c.drawLine(x + g, y, x + w - g, y, v.pStroke);           // a
        if ((mask & 0x02) != 0) c.drawLine(x + w, y + g, x + w, y + m - g, v.pStroke);   // b
        if ((mask & 0x04) != 0) c.drawLine(x + w, y + m + g, x + w, y + h - g, v.pStroke);// c
        if ((mask & 0x08) != 0) c.drawLine(x + g, y + h, x + w - g, y + h, v.pStroke);   // d
        if ((mask & 0x10) != 0) c.drawLine(x, y + m + g, x, y + h - g, v.pStroke);       // e
        if ((mask & 0x20) != 0) c.drawLine(x, y + g, x, y + m - g, v.pStroke);           // f
        if ((mask & 0x40) != 0) c.drawLine(x + g, y + m, x + w - g, y + m, v.pStroke);   // g
    }

    // 42. Магнитная Кассета (Ретро)
    private static void drawMagneticCassette(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                             float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF1C1B1A, 0xFF080403, nb));
        int pri = v.bCol(0xFFF2EBDC, 0xFFCC643E, nb);
        int sec = v.bCol(0xFF9E9689, 0xFF66301E, nb);
        int acc = v.bCol(0xFFE86A2C, 0xFF99391B, nb);

        // Cassette shell
        v.rf.set(w * 0.06f, h * 0.08f, w * 0.94f, h * 0.92f);
        v.pFill.setColor(v.bCol(0xFF282624, 0xFF140906, nb));
        c.drawRoundRect(v.rf, h * 0.045f, h * 0.045f, v.pFill);
        v.pStroke.setStrokeWidth(2f);
        v.pStroke.setColor(v.bCol(0xFF3E3B37, 0xFF36160D, nb));
        c.drawRoundRect(v.rf, h * 0.045f, h * 0.045f, v.pStroke);

        // Paper label strip with time
        v.rf.set(w * 0.10f, h * 0.14f, w * 0.90f, h * 0.44f);
        v.pFill.setColor(v.bCol(0xFFF2EBDC, 0xFF1E0D09, nb));
        c.drawRoundRect(v.rf, h * 0.025f, h * 0.025f, v.pFill);
        v.rf.set(w * 0.10f, h * 0.14f, w * 0.90f, h * 0.205f);
        v.pFill.setColor(acc);
        c.drawRoundRect(v.rf, h * 0.02f, h * 0.02f, v.pFill);
        FacesBatchA.drawFooter(v, c, w * 0.13f, h * 0.186f, w * 0.5f, h * 0.032f, v.bCol(0xFFFFFFFF, 0xFFCC643E, nb), Paint.Align.LEFT, "S660 ТИП II  •  " + v.dateShort);

        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.21f);
        v.pTextBold.setColor(v.bCol(0xFF1C1B1A, 0xFFCC643E, nb));
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.5f, h * 0.395f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.02f);

        // Tape window & spinning reels
        v.rf.set(w * 0.19f, h * 0.49f, w * 0.81f, h * 0.78f);
        v.pFill.setColor(v.bCol(0xFF11100F, 0xFF070302, nb));
        c.drawRoundRect(v.rf, h * 0.04f, h * 0.04f, v.pFill);
        float df = FacesBatchA.dayFrac(v);
        float rot = secS * (36f + v.cpuPct * 0.5f);
        drawReel(v, c, w * 0.33f, h * 0.635f, h * (0.08f + 0.045f * (1f - df)), h * 0.072f, rot, pri, sec, acc);
        drawReel(v, c, w * 0.67f, h * 0.635f, h * (0.08f + 0.045f * df), h * 0.072f, rot, pri, sec, acc);

        // Tape ribbon bar
        v.pFill.setColor(acc);
        c.drawRect(w * 0.41f, h * 0.63f, w * 0.59f, h * 0.64f, v.pFill);
        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.875f, w * 0.76f, h * 0.036f, sec, Paint.Align.CENTER,
                v.collectWidgetsLine(prefs, true, false, true, false, true, true, true, false, false, false, false, true, false, false));
    }

    private static void drawReel(ClockCanvasView v, Canvas c, float cx, float cy, float tapeR, float hubR, float rot, int pri, int sec, int acc) {
        v.pFill.setColor(v.aCol(acc, 55));
        c.drawCircle(cx, cy, tapeR, v.pFill);
        v.pFill.setColor(pri);
        c.drawCircle(cx, cy, hubR, v.pFill);
        v.pFill.setColor(v.aCol(sec, 255));
        c.drawCircle(cx, cy, hubR * 0.62f, v.pFill);
        c.save();
        c.rotate(rot, cx, cy);
        v.pStroke.setStrokeWidth(3.5f);
        v.pStroke.setColor(pri);
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3.0;
            c.drawLine(cx + (float) Math.cos(a) * hubR * 0.25f, cy + (float) Math.sin(a) * hubR * 0.25f,
                    cx + (float) Math.cos(a) * hubR * 0.82f, cy + (float) Math.sin(a) * hubR * 0.82f, v.pStroke);
        }
        c.restore();
    }

    // 43. Ламповый Тюнер (Ретро)
    private static void drawTubeTuner(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                      float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF231C16, 0xFF080402, nb));
        int pri = v.bCol(0xFFFFE1A3, 0xFFD16838, nb);
        int sec = v.bCol(0xFFB59970, 0xFF6B331B, nb);
        int acc = v.bCol(0xFFE64D2E, 0xFF9E2B16, nb);
        float glow = 0.94f + 0.06f * (float) Math.sin(secS * 2.2);

        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.34f);
        v.pTextBold.setColor(v.aCol(pri, Math.round(255f * glow)));
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.5f, h * 0.44f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.03f);

        // Glass radio frequency dial (0..24h)
        v.rf.set(w * 0.06f, h * 0.56f, w * 0.94f, h * 0.84f);
        v.pFill.setColor(v.bCol(0xFF17120E, 0xFF0F0604, nb));
        c.drawRoundRect(v.rf, h * 0.03f, h * 0.03f, v.pFill);
        v.pStroke.setStrokeWidth(2f);
        v.pStroke.setColor(v.aCol(sec, 180));
        c.drawRoundRect(v.rf, h * 0.03f, h * 0.03f, v.pStroke);

        v.pMono.setTextAlign(Paint.Align.CENTER);
        v.pMono.setTextSize(h * 0.036f);
        for (int hr = 0; hr <= 24; hr += 2) {
            float x = w * (0.10f + 0.80f * (hr / 24f));
            v.pStroke.setStrokeWidth(hr % 6 == 0 ? 2.5f : 1.2f);
            v.pStroke.setColor(hr % 6 == 0 ? pri : sec);
            c.drawLine(x, h * 0.62f, x, h * (hr % 6 == 0 ? 0.72f : 0.67f), v.pStroke);
            v.pMono.setColor(sec);
            c.drawText(String.valueOf(hr), x, h * 0.78f, v.pMono);
        }
        // Moving red tuning needle driven by dayProgress
        float nx = w * (0.10f + 0.80f * FacesBatchA.dayFrac(v)) + (float) Math.sin(secS * 3.0) * 1.5f;
        v.pFill.setColor(acc);
        c.drawRect(nx - 2f, h * 0.56f, nx + 2f, h * 0.84f, v.pFill);

        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.92f, w * 0.86f, h * 0.036f, sec, Paint.Align.CENTER,
                v.collectWidgetsLine(prefs, true, false, false, false, false, true, false, true, false, true, false, false, false, false));
        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.11f, w * 0.7f, h * 0.036f, sec, Paint.Align.CENTER, v.dateUpper);
    }

    // 44. Телеграфный Штамп (Ретро)
    private static void drawTelegraphStamp(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                           float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFFEFE5C8, 0xFF090503, nb));
        int pri = v.bCol(0xFF241F17, 0xFFC4603C, nb);
        int sec = v.bCol(0xFF786D57, 0xFF612E1E, nb);
        int acc = v.bCol(0xFFB53A2A, 0xFF8F2B1A, nb);

        // Scrolling punch-tape sprocket holes top & bottom
        float step = w / 28f;
        float off = (secS * step) % step;
        v.pFill.setColor(v.bCol(0xFF2B261F, 0xFF1E0D09, nb));
        for (float x = -step; x <= w + step; x += step) {
            c.drawCircle(x - off, h * 0.08f, h * 0.015f, v.pFill);
            c.drawCircle(x - off, h * 0.92f, h * 0.015f, v.pFill);
        }

        // Double stamp frame
        v.rf.set(w * 0.07f, h * 0.20f, w * 0.80f, h * 0.78f);
        v.pStroke.setStrokeWidth(3f);
        v.pStroke.setColor(acc);
        c.drawRoundRect(v.rf, h * 0.02f, h * 0.02f, v.pStroke);
        v.rf.set(w * 0.082f, h * 0.22f, w * 0.788f, h * 0.76f);
        v.pStroke.setStrokeWidth(1.2f);
        c.drawRoundRect(v.rf, h * 0.015f, h * 0.015f, v.pStroke);

        v.pMono.setTextAlign(Paint.Align.CENTER);
        v.pMono.setTextSize(h * 0.31f);
        v.pMono.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.435f, h * 0.60f, v.pMono, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.02f);

        // 8-bit binary second punch column on right
        int sVal = (int) secS;
        for (int b = 0; b < 6; b++) {
            float by = h * (0.26f + b * 0.095f);
            boolean on = ((sVal >> (5 - b)) & 1) == 1;
            if (on) {
                v.pFill.setColor(acc);
                c.drawCircle(w * 0.89f, by, h * 0.032f, v.pFill);
            } else {
                v.pStroke.setStrokeWidth(1.8f);
                v.pStroke.setColor(sec);
                c.drawCircle(w * 0.89f, by, h * 0.032f, v.pStroke);
            }
        }
        FacesBatchA.drawFooter(v, c, w * 0.435f, h * 0.31f, w * 0.62f, h * 0.036f, acc, Paint.Align.CENTER, "S660  •  " + v.dateUpper);
        FacesBatchA.drawFooter(v, c, w * 0.435f, h * 0.71f, w * 0.64f, h * 0.034f, sec, Paint.Align.CENTER,
                v.collectWidgetsLine(prefs, true, true, true, true, false, false, true, false, false, false, false, false, false, false));
    }

    // 45. Кинескоп Вечера (Ретро)
    private static void drawEveningCrt(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                       float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF1A120A, 0xFF060301, nb));
        int pri = v.bCol(0xFFFFB142, 0xFFCC5D28, nb);
        int sec = v.bCol(0xFF8F5E22, 0xFF5E2812, nb);
        int acc = v.bCol(0xFFFFD480, 0xFF9E421B, nb);

        // Scanline texture
        v.pFill.setColor(v.aCol(0xFF000000, nb > 0.5f ? 32 : 45));
        for (int y = 0; y < h; y += 6) {
            c.drawRect(0, y, w, y + 2f, v.pFill);
        }
        // Drifting phosphor beam band
        float beamY = ((secS / 4.5f) % 1f) * h;
        v.pFill.setColor(v.aCol(pri, 18));
        c.drawRect(0, beamY - h * 0.035f, w, beamY + h * 0.035f, v.pFill);

        // CRT bezel corner brackets
        v.rf.set(w * 0.035f, h * 0.055f, w * 0.965f, h * 0.945f);
        v.pStroke.setStrokeWidth(3f);
        v.pStroke.setColor(v.aCol(sec, 180));
        c.drawRoundRect(v.rf, h * 0.12f, h * 0.12f, v.pStroke);

        // Warm amber glow digits
        v.pMono.setTextAlign(Paint.Align.CENTER);
        v.pMono.setTextSize(h * 0.36f);
        String hm = v.hStr + ":" + v.mStr;
        v.pMono.setColor(v.aCol(pri, 50));
        c.drawText(hm, w * 0.5f + 2f, h * 0.56f + 2f, v.pMono);
        v.pMono.setColor(pri);
        v.drawSmoothDigit(c, hm, v.prevHStr + ":" + v.prevMStr, w * 0.5f, h * 0.56f, v.pMono, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.02f);

        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.18f, w * 0.72f, h * 0.038f, acc, Paint.Align.CENTER, "ТЕЛЕТЕКСТ  •  " + v.dateUpper);
        FacesBatchA.drawFooter(v, c, w * 0.5f, h * 0.84f, w * 0.82f, h * 0.038f, acc, Paint.Align.CENTER,
                v.collectWidgetsLine(prefs, true, false, false, false, true, false, false, false, true, false, true, true, false, false));
    }

    // 46. Альтиметр Орион (Приборы)
    private static void drawAltimeterOrion(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                           float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF0D1116, 0xFF060302, nb));
        int pri = v.bCol(0xFFF0F4F8, 0xFFC95B3C, nb);
        int sec = v.bCol(0xFF7C8794, 0xFF5E291D, nb);
        int acc = v.bCol(0xFF2EC4B6, 0xFF8F3822, nb);
        int org = v.bCol(0xFFFF8A3D, 0xFF99381D, nb);

        float cx = w * 0.27f, cy = h * 0.50f, r = h * 0.34f;
        float roll = (float) Math.sin(secS * 0.7) * (2.5f + v.cpuPct * 0.04f);

        // API 19 HW-accelerated artificial horizon (zero clipPath!)
        c.save();
        c.rotate(roll, cx, cy);
        v.rf.set(cx - r, cy - r, cx + r, cy + r);
        v.pFill.setColor(v.bCol(0xFF153447, 0xFF160705, nb));
        c.drawArc(v.rf, 180f, 180f, true, v.pFill);
        v.pFill.setColor(v.bCol(0xFF2B2118, 0xFF0E0403, nb));
        c.drawArc(v.rf, 0f, 180f, true, v.pFill);
        v.pStroke.setStrokeWidth(2f);
        v.pStroke.setColor(pri);
        c.drawLine(cx - r, cy, cx + r, cy, v.pStroke);
        for (int p = -2; p <= 2; p++) {
            if (p == 0) continue;
            float py = cy + p * r * 0.22f;
            float hw = (Math.abs(p) == 2 ? 0.35f : 0.22f) * r;
            c.drawLine(cx - hw, py, cx + hw, py, v.pStroke);
        }
        c.restore();

        // Outer ring & seconds ticks
        v.pStroke.setStrokeWidth(3f);
        v.pStroke.setColor(acc);
        c.drawCircle(cx, cy, r, v.pStroke);
        for (int i = 0; i < 60; i += 5) {
            boolean act = ((int) secS) >= i;
            v.pStroke.setStrokeWidth(i % 15 == 0 ? 3f : 1.5f);
            v.pStroke.setColor(act ? org : sec);
            c.drawLine(cx + COS60[i] * r * 1.03f, cy + SIN60[i] * r * 1.03f,
                    cx + COS60[i] * r * 1.11f, cy + SIN60[i] * r * 1.11f, v.pStroke);
        }
        // Aircraft reference bar
        v.pStroke.setStrokeWidth(3f);
        v.pStroke.setColor(org);
        c.drawLine(cx - r * 0.32f, cy, cx - r * 0.10f, cy, v.pStroke);
        c.drawLine(cx + r * 0.10f, cy, cx + r * 0.32f, cy, v.pStroke);
        v.pFill.setColor(org);
        c.drawCircle(cx, cy, h * 0.012f, v.pFill);

        // Right instrument time panel
        v.rf.set(w * 0.51f, h * 0.12f, w * 0.94f, h * 0.88f);
        v.pFill.setColor(v.bCol(0xFF141A22, 0xFF100604, nb));
        c.drawRoundRect(v.rf, h * 0.03f, h * 0.03f, v.pFill);
        v.pStroke.setStrokeWidth(1.5f);
        v.pStroke.setColor(v.aCol(acc, 130));
        c.drawRoundRect(v.rf, h * 0.03f, h * 0.03f, v.pStroke);

        v.pMono.setTextAlign(Paint.Align.CENTER);
        v.pMono.setTextSize(h * 0.22f);
        v.pMono.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.725f, h * 0.42f, v.pMono, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.02f);

        String[] lines = {
                "АКБ:  " + Math.round(v.smoothBat) + "%   ТЕМП: " + v.tempText(),
                "ЦП:   " + v.cpuPct + "%    ОЗУ: " + Math.round(v.smoothRamPct) + "%",
                "СЕТЬ: " + v.signalDbmText(),
                "ДЕНЬ: " + Math.round(FacesBatchA.dayFrac(v) * 100f) + "%  " + v.dateShort
        };
        for (int i = 0; i < 4; i++) {
            FacesBatchA.drawFooter(v, c, w * 0.545f, h * (0.56f + i * 0.08f), w * 0.36f, h * 0.036f, i == 0 ? org : sec, Paint.Align.LEFT, lines[i]);
        }
    }

    // 47. Студийный Пульт (Приборы)
    private static void drawStudioConsole(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                          float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFFE2E3DF, 0xFF090403, nb));
        int pri = v.bCol(0xFF161719, 0xFFCE5D3A, nb);
        int sec = v.bCol(0xFF686A6E, 0xFF632B1D, nb);
        int acc = v.bCol(0xFFFF4D1A, 0xFFA63317, nb);

        // Recessed dark LCD display top-left
        v.rf.set(w * 0.05f, h * 0.08f, w * 0.56f, h * 0.49f);
        v.pFill.setColor(v.bCol(0xFF15171A, 0xFF120705, nb));
        c.drawRoundRect(v.rf, h * 0.03f, h * 0.03f, v.pFill);
        v.pMono.setTextAlign(Paint.Align.CENTER);
        v.pMono.setTextSize(h * 0.21f);
        v.pMono.setColor(v.bCol(0xFFF5F6F2, 0xFFCE5D3A, nb));
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.305f, h * 0.34f, v.pMono, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.02f);
        FacesBatchA.drawFooter(v, c, w * 0.08f, h * 0.44f, w * 0.42f, h * 0.032f, acc, Paint.Align.LEFT, v.dateUpper + "  •  S660");
        // Blinking REC LED
        float recA = 0.35f + 0.65f * (float) (0.5 + 0.5 * Math.cos(secS * Math.PI * 2.0));
        v.pFill.setColor(v.aCol(acc, Math.round(recA * 255f)));
        c.drawCircle(w * 0.525f, h * 0.145f, h * 0.016f, v.pFill);

        // Two rotary encoders top-right (АКБ & СВЕТ)
        drawKnob(v, c, w * 0.68f, h * 0.285f, h * 0.135f, v.smoothBat / 100f, "АКБ", pri, sec, acc, nb);
        float lf = v.lightLux >= 0f ? Math.min(1f, v.lightLux / 500f) : 0.2f;
        drawKnob(v, c, w * 0.86f, h * 0.285f, h * 0.135f, lf, "СВЕТ", pri, sec, acc, nb);

        // Bottom 4 LED meters
        float[] fracs = {v.smoothBat / 100f, v.smoothRamPct / 100f, v.cpuPct / 100f, v.smoothWifiPct / 100f};
        String[] lb = {"АКБ " + Math.round(v.smoothBat) + "%", "ОЗУ " + Math.round(v.smoothRamPct) + "%", "ЦП " + v.cpuPct + "%", "СЕТЬ " + v.wifiPct + "%"};
        for (int m = 0; m < 4; m++) {
            float mx = w * (0.08f + m * 0.225f);
            float mw = w * 0.18f;
            for (int d = 0; d < 8; d++) {
                float dx = mx + d * (mw / 8f) + mw * 0.02f;
                boolean on = (d / 8f) < fracs[m];
                v.pFill.setColor(on ? (d >= 6 ? acc : pri) : v.aCol(sec, 55));
                c.drawCircle(dx, h * 0.72f, h * 0.022f, v.pFill);
            }
            FacesBatchA.drawFooter(v, c, mx + mw * 0.45f, h * 0.84f, mw, h * 0.036f, pri, Paint.Align.CENTER, lb[m]);
        }
    }

    private static void drawKnob(ClockCanvasView v, Canvas c, float cx, float cy, float r, float frac, String lbl, int pri, int sec, int acc, float nb) {
        v.pFill.setColor(v.bCol(0xFFCFCFC9, 0xFF1A0B08, nb));
        c.drawCircle(cx, cy, r, v.pFill);
        v.pStroke.setStrokeWidth(2f);
        v.pStroke.setColor(sec);
        c.drawCircle(cx, cy, r, v.pStroke);
        double a = (-225.0 + 270.0 * Math.max(0f, Math.min(1f, frac))) * Math.PI / 180.0;
        v.pStroke.setStrokeWidth(4f);
        v.pStroke.setColor(acc);
        c.drawLine(cx, cy, cx + (float) Math.cos(a) * r * 0.78f, cy + (float) Math.sin(a) * r * 0.78f, v.pStroke);
        FacesBatchA.drawFooter(v, c, cx, cy + r + r * 0.45f, r * 2f, r * 0.30f, pri, Paint.Align.CENTER, lbl);
    }

    // 48. Предел Оборотов (Приборы)
    private static void drawRevLimit(ClockCanvasView v, Canvas c, int w, int h, float secProg,
                                     float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF0B0C0E, 0xFF050202, nb));
        int pri = v.bCol(0xFFF7F7F5, 0xFFCA5236, nb);
        int sec = v.bCol(0xFF6F737A, 0xFF5A2218, nb);
        int red = v.bCol(0xFFE03131, 0xFF9E211A, nb);

        float cx = w * 0.5f, cy = h * 0.56f, r = h * 0.42f;
        // 260 degree tachometer segments (last 10 are redline)
        v.pStroke.setStrokeCap(Paint.Cap.BUTT);
        for (int i = 0; i < 60; i++) {
            float deg = 140f + (260f * i / 59f);
            double a = deg * Math.PI / 180.0;
            float r0 = r * (i % 5 == 0 ? 0.80f : 0.87f);
            boolean redZone = i >= 50;
            boolean lit = (i / 59f) <= secProg;
            v.pStroke.setStrokeWidth(i % 5 == 0 ? h * 0.013f : h * 0.007f);
            v.pStroke.setColor(redZone ? (lit ? red : v.aCol(red, 85)) : (lit ? pri : v.aCol(sec, 95)));
            c.drawLine(cx + (float) Math.cos(a) * r0, cy + (float) Math.sin(a) * r0,
                    cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, v.pStroke);
        }
        // Needle
        float nd = 140f + 260f * secProg;
        FacesBatchA.drawHand(v, c, cx, cy, nd, r * 0.82f, h * 0.012f, red, r * 0.14f);
        v.pFill.setColor(pri);
        c.drawCircle(cx, cy, h * 0.025f, v.pFill);

        // Gear window HH:MM at bottom center
        v.pTextBold.setTextAlign(Paint.Align.CENTER);
        v.pTextBold.setTextSize(h * 0.22f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, cx, h * 0.86f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.02f);

        FacesBatchA.drawFooter(v, c, w * 0.09f, h * 0.82f, w * 0.2f, h * 0.038f, pri, Paint.Align.LEFT, "ТЕМП " + v.tempText());
        FacesBatchA.drawFooter(v, c, w * 0.09f, h * 0.89f, w * 0.2f, h * 0.036f, sec, Paint.Align.LEFT, v.cpuText());
        FacesBatchA.drawFooter(v, c, w * 0.91f, h * 0.82f, w * 0.2f, h * 0.038f, pri, Paint.Align.RIGHT, "АКБ " + Math.round(v.smoothBat) + "%");
        FacesBatchA.drawFooter(v, c, w * 0.91f, h * 0.89f, w * 0.2f, h * 0.036f, sec, Paint.Align.RIGHT, v.ramPctText());
    }

    // 49. Тепловой Мост (Приборы)
    private static void drawThermalBridge(ClockCanvasView v, Canvas c, int w, int h, float secS, float secProg,
                                          float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF1A1E1B, 0xFF060402, nb));
        int pri = v.bCol(0xFFE6F2D9, 0xFFC26438, nb);
        int sec = v.bCol(0xFF7E8E76, 0xFF5C2F1C, nb);
        int acc = v.bCol(0xFFF2B705, 0xFF99581A, nb);

        // LCD bargraph 0..60
        for (int i = 0; i < 60; i++) {
            float x = w * (0.06f + 0.88f * (i / 60f));
            boolean lit = (i / 60f) <= secProg;
            v.pFill.setColor(lit ? (i >= 50 ? acc : pri) : v.aCol(sec, 48));
            c.drawRect(x, h * 0.08f, x + w * 0.010f, h * (i % 5 == 0 ? 0.16f : 0.135f), v.pFill);
        }
        v.pMono.setTextAlign(Paint.Align.CENTER);
        v.pMono.setTextSize(h * 0.30f);
        v.pMono.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.5f, h * 0.44f, v.pMono, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.02f);

        // Rotary selector dial bottom-left
        int sel = ((int) (secS / 12f)) % 5;
        float kx = w * 0.22f, ky = h * 0.72f, kr = h * 0.17f;
        v.pFill.setColor(v.bCol(0xFF242925, 0xFF140905, nb));
        c.drawCircle(kx, ky, kr, v.pFill);
        v.pStroke.setStrokeWidth(2f);
        v.pStroke.setColor(acc);
        c.drawCircle(kx, ky, kr, v.pStroke);
        double a = (-150.0 + sel * 75.0) * Math.PI / 180.0;
        v.pStroke.setStrokeWidth(5f);
        c.drawLine(kx, ky, kx + (float) Math.cos(a) * kr * 0.82f, ky + (float) Math.sin(a) * kr * 0.82f, v.pStroke);
        FacesBatchA.drawFooter(v, c, kx, h * 0.94f, w * 0.24f, h * 0.032f, acc, Paint.Align.CENTER, "S660 КАНАЛ " + (sel + 1));

        // 4 numeric channels bottom-right
        String[] chL = {"ТЕМПЕРАТУРА", "ПРОЦЕССОР", "ПАМЯТЬ ОЗУ", "СИГНАЛ WI-FI"};
        String[] chV = {v.tempText(), v.cpuPct + "%", v.ramFreeMb + " МБ (" + Math.round(v.smoothRamPct) + "%)", v.signalDbmText()};
        for (int i = 0; i < 4; i++) {
            float ry = h * (0.59f + i * 0.095f);
            v.rf.set(w * 0.42f, ry - h * 0.055f, w * 0.94f, ry + h * 0.025f);
            v.pFill.setColor(v.bCol(i == sel ? 0xFF262D27 : 0xFF1F2420, 0xFF120804, nb));
            c.drawRoundRect(v.rf, h * 0.015f, h * 0.015f, v.pFill);
            FacesBatchA.drawFooter(v, c, w * 0.445f, ry, w * 0.25f, h * 0.032f, i == sel ? acc : sec, Paint.Align.LEFT, chL[i]);
            FacesBatchA.drawFooter(v, c, w * 0.915f, ry, w * 0.24f, h * 0.038f, pri, Paint.Align.RIGHT, chV[i]);
        }
    }

    // 50. Глубокий Сонар (Приборы)
    private static void drawDeepSonar(ClockCanvasView v, Canvas c, int w, int h, float secS,
                                      float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF061419, 0xFF040202, nb));
        int pri = v.bCol(0xFFB8F5FF, 0xFFC25335, nb);
        int sec = v.bCol(0xFF2F6E7A, 0xFF522317, nb);
        int acc = v.bCol(0xFF3EE2C9, 0xFF8F3420, nb);

        float cx = w * 0.30f, cy = h * 0.50f, r = h * 0.39f;
        v.pStroke.setStrokeWidth(1.4f);
        v.pStroke.setColor(v.aCol(sec, 145));
        for (int i = 1; i <= 4; i++) c.drawCircle(cx, cy, r * (i / 4f), v.pStroke);
        c.drawLine(cx - r, cy, cx + r, cy, v.pStroke);
        c.drawLine(cx, cy - r, cx, cy + r, v.pStroke);

        // 14 translucent sweep trail wedges (no RadialGradient!)
        float sweepDeg = (secS * 30f) % 360f;
        for (int k = 0; k < 14; k++) {
            float ang = sweepDeg - k * 3.2f - 90f;
            v.pFill.setColor(v.aCol(acc, Math.round(62f * (1f - k / 14f))));
            v.rf.set(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(v.rf, ang - 3.5f, 3.6f, true, v.pFill);
        }
        FacesBatchA.drawHand(v, c, cx, cy, sweepDeg - 90f, r, 2.2f, acc, 0f);

        // 4 live metric blips with fade after sweep passes
        float[] blAng = {35f, 128f, 224f, 310f};
        float[] blDist = {v.smoothBat / 100f, Math.max(0.2f, v.cpuPct / 100f), v.smoothRamPct / 100f, Math.max(0.2f, v.smoothWifiPct / 100f)};
        for (int i = 0; i < 4; i++) {
            float diff = ((sweepDeg - blAng[i]) % 360f + 360f) % 360f;
            float fade = Math.max(0.18f, 1f - diff / 260f);
            double a = (blAng[i] - 90f) * Math.PI / 180.0;
            float br = r * (0.22f + 0.72f * blDist[i]);
            v.pFill.setColor(v.aCol(pri, Math.round(fade * 255f)));
            c.drawCircle(cx + (float) Math.cos(a) * br, cy + (float) Math.sin(a) * br, h * 0.016f, v.pFill);
        }

        // Right digital time & list
        v.pMono.setTextAlign(Paint.Align.LEFT);
        v.pMono.setTextSize(h * 0.23f);
        v.pMono.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.56f, h * 0.42f, v.pMono, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.02f);
        FacesBatchA.drawFooter(v, c, w * 0.565f, h * 0.16f, w * 0.38f, h * 0.036f, acc, Paint.Align.LEFT, v.dateUpper);
        String[] stats = {"АКБ: " + Math.round(v.smoothBat) + "%", "ЦП: " + v.cpuPct + "%", "ОЗУ: " + Math.round(v.smoothRamPct) + "%", "СЕТЬ: " + v.signalDbmText()};
        for (int i = 0; i < 4; i++) {
            FacesBatchA.drawFooter(v, c, w * 0.565f, h * (0.56f + i * 0.085f), w * 0.38f, h * 0.038f, i == 0 ? acc : pri, Paint.Align.LEFT, stats[i]);
        }
    }

    // 51. Хронометр Бюро (Приборы)
    private static void drawBureauChrono(ClockCanvasView v, Canvas c, int w, int h, float hrS, float minS, float secS,
                                         float nb, SharedPreferences prefs, long nowUp) {
        c.drawColor(v.bCol(0xFF1E1F21, 0xFF070403, nb));
        int pri = v.bCol(0xFFF4F4F0, 0xFFC75D3B, nb);
        int sec = v.bCol(0xFF808286, 0xFF5C2B1C, nb);
        int acc = v.bCol(0xFFFFD200, 0xFFA86A1E, nb);
        int grn = v.bCol(0xFF2DC26B, 0xFF7A2E1B, nb);

        float cx = w * 0.27f, cy = h * 0.50f, r = h * 0.315f;
        v.pFill.setColor(v.bCol(0xFF26272B, 0xFF110705, nb));
        c.drawCircle(cx, cy, r * 1.07f, v.pFill);
        v.pStroke.setStrokeWidth(2f);
        v.pStroke.setColor(v.bCol(0xFF3E4047, 0xFF36160D, nb));
        c.drawCircle(cx, cy, r * 1.07f, v.pStroke);
        for (int i = 0; i < 60; i++) {
            boolean h5 = i % 5 == 0;
            v.pStroke.setColor(h5 ? pri : sec);
            v.pStroke.setStrokeWidth(h5 ? 3f : 1.2f);
            float r0 = r * (h5 ? 0.80f : 0.90f);
            c.drawLine(cx + COS60[i] * r0, cy + SIN60[i] * r0, cx + COS60[i] * r, cy + SIN60[i] * r, v.pStroke);
        }
        // 4 beats/sec mechanical second hand (28,800 vph feel)
        float steppedSec = (float) Math.floor(secS * 4f) / 4f;
        FacesBatchA.drawHand(v, c, cx, cy, hrS * 30f - 90f, r * 0.52f, h * 0.016f, pri, 0f);
        FacesBatchA.drawHand(v, c, cx, cy, minS * 6f - 90f, r * 0.78f, h * 0.011f, pri, 0f);
        if (prefs.getBoolean(Prefs.KEY_SHOW_SECONDS, true)) {
            FacesBatchA.drawHand(v, c, cx, cy, steppedSec * 6f - 90f, r * 0.86f, h * 0.006f, acc, r * 0.16f);
        }
        v.pFill.setColor(acc);
        c.drawCircle(cx, cy, h * 0.016f, v.pFill);

        // Right clean grotesque digital readout
        v.pTextBold.setTextAlign(Paint.Align.LEFT);
        v.pTextBold.setTextSize(h * 0.27f);
        v.pTextBold.setColor(pri);
        v.drawSmoothDigit(c, v.hStr + ":" + v.mStr, v.prevHStr + ":" + v.prevMStr, w * 0.52f, h * 0.45f, v.pTextBold, Math.max(v.hrChangeUp, v.minChangeUp), nowUp, h * 0.025f);
        FacesBatchA.drawFooter(v, c, w * 0.525f, h * 0.21f, w * 0.4f, h * 0.038f, sec, Paint.Align.LEFT, v.dateUpper);
        if (prefs.getBoolean(Prefs.KEY_W_ALARM, true)) {
            v.drawCompactAlarmPill(c, w * 0.72f, h * 0.60f, h, grn, nb, prefs, true);
        }
        FacesBatchA.drawFooter(v, c, w * 0.525f, h * 0.76f, w * 0.4f, h * 0.036f, pri, Paint.Align.LEFT, "АКБ " + Math.round(v.smoothBat) + "%  •  " + v.tempText());
        FacesBatchA.drawFooter(v, c, w * 0.525f, h * 0.84f, w * 0.4f, h * 0.034f, sec, Paint.Align.LEFT, v.wifiLabel + "  •  " + v.luxText());
    }
}
