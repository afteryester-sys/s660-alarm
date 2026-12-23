package ru.afteryester.s660alarm;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Full-screen bedside alarm activity with smooth breathing sunrise halo,
 * gentle clock pulse, eased slide-up controls, and fade-out dismissal (API 19).
 */
public class AlarmRingActivity extends Activity {
    private static volatile boolean sRinging = false;
    public static boolean isRinging() { return sRinging; }

    private MediaPlayer player;
    private Vibrator vibrator;
    private final Handler handler = new Handler();
    private float currentBright = 0.08f;
    private float targetBright = 0.12f;
    private int currentVolStep = 1;
    private int maxVol = 7;

    private String alarmLabel = "Подъём!";
    private String ringtoneId = "default";
    private boolean sunrise = true;
    private boolean vibrate = true;
    private int snoozeMin = 9;
    private boolean isTestAlarm = false;
    private TextView timeTv, labelTv, rtTv, queueTv;
    private Button snoozeBtn, stopBtn;
    private LinearLayout contentBox;
    private HaloView haloView;
    private boolean dismissing = false;
    private final java.util.List<String> stackedMissed = new java.util.ArrayList<String>();

    private final Runnable brightnessLerp = new Runnable() {
        @Override public void run() {
            if (dismissing) return;
            float diff = targetBright - currentBright;
            if (Math.abs(diff) > 0.002f) {
                currentBright += diff * 0.08f;
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = Math.max(0.04f, Math.min(1.0f, currentBright));
                getWindow().setAttributes(lp);
            }
            if (haloView != null) {
                haloView.sunriseFrac = Math.min(1f, Math.max(0.08f, currentBright));
                haloView.invalidate();
            }
            handler.postDelayed(this, 32L);
        }
    };

    private final Runnable sunriseStep = new Runnable() {
        @Override
        public void run() {
            targetBright = Math.min(1.0f, targetBright + 0.08f);
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null && currentVolStep < maxVol) {
                currentVolStep++;
                am.setStreamVolume(AudioManager.STREAM_ALARM, currentVolStep, 0);
            }
            handler.postDelayed(this, 1800L);
        }
    };

    private static class HaloView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final long startUp = SystemClock.uptimeMillis();
        private RadialGradient g1;
        private int lastW = 0, lastH = 0;
        public float sunriseFrac = 0.25f;

        HaloView(Context c) {
            super(c);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w != lastW || h != lastH) {
                lastW = w;
                lastH = h;
                g1 = new RadialGradient(
                        w * 0.5f, h * 0.52f, Math.max(w, h) * 0.55f,
                        new int[]{0x99FBBF24, 0x55EA580C, 0x000A0F1C},
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP
                );
                p.setShader(g1);
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            c.drawColor(0xFF070A12);
            double phase = (SystemClock.uptimeMillis() - startUp) / 2200.0;
            float breath = 0.5f + 0.5f * (float) Math.sin(phase * Math.PI * 2.0);
            float scale = 0.90f + 0.14f * breath + sunriseFrac * 0.20f;
            int alpha = Math.round(Math.min(255, (70 + 95 * breath) * (0.45f + 0.65f * sunriseFrac)));
            p.setAlpha(alpha);
            c.save();
            c.scale(scale, scale, w * 0.5f, h * 0.52f);
            c.drawRect(0, 0, w, h, p);
            c.restore();

            // Two calm expanding ripple rings around the alarm clock
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < 2; i++) {
                float rt = (float) (((SystemClock.uptimeMillis() - startUp + i * 1100L) % 2200L) / 2200.0);
                float r = h * (0.20f + rt * 0.42f);
                p.setStrokeWidth(2.5f * (1f - rt) + 0.8f);
                p.setColor(Color.argb(Math.round((1f - rt) * 85), 251, 191, 36));
                c.drawCircle(w * 0.5f, h * 0.44f, r, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setShader(g1);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON |
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON |
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        );

        parseIntent(getIntent());

        FrameLayout frame = new FrameLayout(this);
        haloView = new HaloView(this);
        frame.addView(haloView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        contentBox = new LinearLayout(this);
        contentBox.setOrientation(LinearLayout.VERTICAL);
        contentBox.setGravity(Gravity.CENTER);
        contentBox.setPadding(48, 28, 48, 28);

        timeTv = new TextView(this);
        timeTv.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(TimeSync.nowMs(this))));
        timeTv.setTextSize(104f);
        timeTv.setTextColor(Color.WHITE);
        timeTv.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        timeTv.setGravity(Gravity.CENTER);
        contentBox.addView(timeTv);

        labelTv = new TextView(this);
        labelTv.setText(alarmLabel);
        labelTv.setTextSize(28f);
        labelTv.setTextColor(0xFFFBBF24);
        labelTv.setGravity(Gravity.CENTER);
        labelTv.setPadding(0, 0, 0, 6);
        contentBox.addView(labelTv);

        rtTv = new TextView(this);
        rtTv.setText("Мелодия: " + Prefs.getRingtoneDisplayName(this, ringtoneId));
        rtTv.setTextSize(15f);
        rtTv.setTextColor(0xFFCBD5E1);
        rtTv.setGravity(Gravity.CENTER);
        rtTv.setPadding(0, 0, 0, 8);
        contentBox.addView(rtTv);

        queueTv = new TextView(this);
        queueTv.setTextSize(14f);
        queueTv.setTextColor(0xFFFCA5A5);
        queueTv.setGravity(Gravity.CENTER);
        queueTv.setPadding(0, 0, 0, 24);
        queueTv.setVisibility(View.GONE);
        contentBox.addView(queueTv);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);

        snoozeBtn = new Button(this);
        snoozeBtn.setText("Отложить +" + snoozeMin + " мин");
        snoozeBtn.setTextSize(20f);
        snoozeBtn.setTextColor(Color.WHITE);
        snoozeBtn.setAllCaps(false);
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(0xCC1E293B);
        sbBg.setStroke(2, 0x44FFFFFF);
        sbBg.setCornerRadius(999f);
        snoozeBtn.setBackground(sbBg);
        snoozeBtn.setPadding(40, 20, 40, 20);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp1.rightMargin = 24;
        snoozeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AlarmHelper.scheduleSnooze(AlarmRingActivity.this, alarmLabel, ringtoneId, sunrise, vibrate, snoozeMin);
                ClockLogger.log(AlarmRingActivity.this, "alarm", "info", "Будильник отложен",
                        alarmLabel + " (+" + snoozeMin + " мин)");
                smoothDismiss();
            }
        });
        btns.addView(snoozeBtn, lp1);

        stopBtn = new Button(this);
        stopBtn.setText("Выключить");
        stopBtn.setTextSize(20f);
        stopBtn.setTextColor(0xFF0A0F1C);
        stopBtn.setAllCaps(false);
        GradientDrawable stBg = new GradientDrawable();
        stBg.setColor(0xFFFBBF24);
        stBg.setCornerRadius(999f);
        stopBtn.setBackground(stBg);
        stopBtn.setPadding(52, 20, 52, 20);
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!isTestAlarm) {
                    AlarmHelper.cancelSnooze(AlarmRingActivity.this);
                }
                ClockLogger.log(AlarmRingActivity.this, "alarm", "ok",
                        isTestAlarm ? "Тест звонка завершён" : "Будильник выключен", alarmLabel);
                smoothDismiss();
            }
        });
        btns.addView(stopBtn);
        contentBox.addView(btns);
        frame.addView(contentBox, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(frame);

        // Smooth entrance animation (never scale(0))
        contentBox.setAlpha(0f);
        contentBox.setScaleX(0.94f);
        contentBox.setScaleY(0.94f);
        contentBox.setTranslationY(24f);
        contentBox.animate()
                .alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(420L)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .start();

        sRinging = true;
        startRingingNow();
    }

    private void smoothDismiss() {
        if (dismissing) return;
        dismissing = true;
        stopAlarm();
        if (contentBox != null) {
            contentBox.animate()
                    .alpha(0f).scaleX(0.96f).scaleY(0.96f)
                    .setDuration(220L)
                    .withEndAction(new Runnable() {
                        @Override public void run() { finish(); }
                    })
                    .start();
        } else {
            finish();
        }
    }

    private void parseIntent(Intent in) {
        alarmLabel = "Подъём!";
        ringtoneId = "default";
        sunrise = Prefs.get(this).getBoolean(Prefs.KEY_ALARM_SUNRISE, true);
        vibrate = Prefs.get(this).getBoolean(Prefs.KEY_ALARM_VIBRATE, true);
        snoozeMin = Math.max(1, Math.min(30, Prefs.get(this).getInt(Prefs.KEY_ALARM_SNOOZE_MIN, 9)));
        isTestAlarm = false;
        if (in != null) {
            if (in.hasExtra("alarm_label")) alarmLabel = in.getStringExtra("alarm_label");
            if (alarmLabel == null || alarmLabel.trim().length() == 0) alarmLabel = "Подъём!";
            if (in.hasExtra("alarm_ringtone_id")) ringtoneId = in.getStringExtra("alarm_ringtone_id");
            if (ringtoneId == null || ringtoneId.length() == 0) ringtoneId = "default";
            sunrise = in.getBooleanExtra("alarm_sunrise", sunrise);
            vibrate = in.getBooleanExtra("alarm_vibrate", vibrate);
            snoozeMin = Math.max(1, Math.min(30, in.getIntExtra("alarm_snooze_min", snoozeMin)));
            isTestAlarm = in.getBooleanExtra("is_test", false);
        }
    }

    private void startRingingNow() {
        dismissing = false;
        currentBright = sunrise ? 0.08f : 0.72f;
        targetBright = sunrise ? 0.14f : 0.85f;
        handler.post(brightnessLerp);
        startAlarmSound(sunrise);
        ClockLogger.log(this, "alarm", "info",
                isTestAlarm ? "Звенит тест" : "Сработал будильник", alarmLabel);
        if (vibrate) {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null) {
                vibrator.vibrate(new long[] { 0, 700, 500 }, 0);
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Remember the alarm that was ALREADY ringing before switching to the new one
        String prevTime = timeTv != null ? timeTv.getText().toString() : "";
        String prevLabel = alarmLabel;
        boolean wasRinging = sRinging && !dismissing;
        int prevVol = currentVolStep;
        float prevBright = currentBright;
        float prevTargetBright = targetBright;

        setIntent(intent);
        parseIntent(intent);
        String nowStr = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(TimeSync.nowMs(this)));

        if (wasRinging) {
            // Stack missed/previous alarm instead of silently losing it
            String entry = prevLabel + (prevTime.length() > 0 ? (" (" + prevTime + ")") : "");
            if (!stackedMissed.contains(entry)) stackedMissed.add(entry);
            while (stackedMissed.size() > 5) stackedMissed.remove(0);

            if (timeTv != null) timeTv.setText(nowStr);
            if (labelTv != null) labelTv.setText(alarmLabel);
            if (rtTv != null) rtTv.setText("Мелодия: " + Prefs.getRingtoneDisplayName(this, ringtoneId));
            if (snoozeBtn != null) snoozeBtn.setText("Отложить +" + snoozeMin + " мин");
            if (queueTv != null) {
                StringBuilder sb = new StringBuilder("Не выключены ранее (" + stackedMissed.size() + "): ");
                for (int i = 0; i < stackedMissed.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(stackedMissed.get(i));
                }
                queueTv.setText(sb.toString());
                queueTv.setVisibility(View.VISIBLE);
            }
            // DO NOT reset sunrise volume or brightness downward — keep escalating cleanly!
            // Also keep the single active MediaPlayer/Vibrator so two alarms NEVER overlap!
            currentVolStep = Math.max(prevVol, currentVolStep);
            currentBright = Math.max(prevBright, 0.72f);
            targetBright = Math.max(prevTargetBright, 1.0f);
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int mx = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                int nextVol = Math.min(mx, Math.max(prevVol + 1, mx / 2));
                currentVolStep = nextVol;
                am.setStreamVolume(AudioManager.STREAM_ALARM, nextVol, 0);
            }
            ClockLogger.log(this, "alarm", "warn", "Наслоение будильников",
                    alarmLabel + " (в очереди: " + (stackedMissed.size() + 1) + ", громкость сохранена)");
            return;
        }

        // Not currently ringing: start fresh normally
        stackedMissed.clear();
        if (queueTv != null) queueTv.setVisibility(View.GONE);
        stopAlarm();
        if (timeTv != null) timeTv.setText(nowStr);
        if (labelTv != null) labelTv.setText(alarmLabel);
        if (rtTv != null) rtTv.setText("Мелодия: " + Prefs.getRingtoneDisplayName(this, ringtoneId));
        if (snoozeBtn != null) snoozeBtn.setText("Отложить +" + snoozeMin + " мин");
        sRinging = true;
        startRingingNow();
    }

    private void startAlarmSound(boolean useSunrise) {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                currentVolStep = useSunrise ? Math.max(1, maxVol / 5) : maxVol;
                am.setStreamVolume(AudioManager.STREAM_ALARM, currentVolStep, 0);
            }
            if (useSunrise) {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = currentBright;
                getWindow().setAttributes(lp);
                handler.postDelayed(sunriseStep, 1800L);
            }

            File custom = SiteSync.findLocalRingtoneFile(this, ringtoneId);
            player = new MediaPlayer();
            if (custom != null && custom.exists() && custom.length() > 128) {
                FileInputStream fis = new FileInputStream(custom);
                try {
                    player.setDataSource(fis.getFD());
                } finally {
                    fis.close();
                }
            } else {
                Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
                if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
                if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
                player.setDataSource(this, uri);
            }
            player.setAudioStreamType(AudioManager.STREAM_ALARM);
            player.setLooping(true);
            player.prepare();
            player.start();
        } catch (Exception e) {
            try {
                if (player != null) {
                    try { player.release(); } catch (Exception ignored) {}
                }
                Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
                if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
                player = new MediaPlayer();
                player.setDataSource(this, uri);
                player.setAudioStreamType(AudioManager.STREAM_ALARM);
                player.setLooping(true);
                player.prepare();
                player.start();
            } catch (Exception ignored) {}
        }
    }

    private void stopAlarm() {
        handler.removeCallbacksAndMessages(null);
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) {}
            try { player.release(); } catch (Exception ignored) {}
            player = null;
        }
        if (vibrator != null) {
            try { vibrator.cancel(); } catch (Exception ignored) {}
            vibrator = null;
        }
    }

    @Override
    protected void onDestroy() {
        stackedMissed.clear();
        sRinging = false;
        stopAlarm();
        super.onDestroy();
    }
}
