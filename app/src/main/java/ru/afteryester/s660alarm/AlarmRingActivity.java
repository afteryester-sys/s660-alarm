package ru.afteryester.s660alarm;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class AlarmRingActivity extends Activity {
    private static volatile boolean sRinging = false;
    public static boolean isRinging() { return sRinging; }

    private MediaPlayer player;
    private Vibrator vibrator;
    private final Handler handler = new Handler();
    private float currentBright = 0.08f;
    private int currentVolStep = 1;
    private int maxVol = 7;

    private String alarmLabel = "Подъём!";
    private String ringtoneId = "default";
    private boolean sunrise = true;
    private boolean vibrate = true;
    private int snoozeMin = 9;
    private boolean isTestAlarm = false;
    private TextView timeTv, labelTv, rtTv;
    private Button snoozeBtn;

    private final Runnable sunriseStep = new Runnable() {
        @Override
        public void run() {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            currentBright = Math.min(1.0f, currentBright + 0.06f);
            lp.screenBrightness = currentBright;
            getWindow().setAttributes(lp);

            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null && currentVolStep < maxVol) {
                currentVolStep++;
                am.setStreamVolume(AudioManager.STREAM_ALARM, currentVolStep, 0);
            }
            handler.postDelayed(this, 1800L);
        }
    };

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

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF0A0F1C);
        root.setPadding(48, 28, 48, 28);

        timeTv = new TextView(this);
        timeTv.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        timeTv.setTextSize(104f);
        timeTv.setTextColor(Color.WHITE);
        timeTv.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        timeTv.setGravity(Gravity.CENTER);
        root.addView(timeTv);

        labelTv = new TextView(this);
        labelTv.setText(alarmLabel);
        labelTv.setTextSize(28f);
        labelTv.setTextColor(0xFFFBBF24);
        labelTv.setGravity(Gravity.CENTER);
        labelTv.setPadding(0, 0, 0, 6);
        root.addView(labelTv);

        rtTv = new TextView(this);
        rtTv.setText("Мелодия: " + Prefs.getRingtoneDisplayName(this, ringtoneId));
        rtTv.setTextSize(15f);
        rtTv.setTextColor(0xFF94A3B8);
        rtTv.setGravity(Gravity.CENTER);
        rtTv.setPadding(0, 0, 0, 32);
        root.addView(rtTv);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);

        snoozeBtn = new Button(this);
        snoozeBtn.setText("Отложить +" + snoozeMin + " мин");
        snoozeBtn.setTextSize(20f);
        snoozeBtn.setTextColor(Color.WHITE);
        snoozeBtn.setAllCaps(false);
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(0xFF1E293B);
        sbBg.setCornerRadius(28f);
        snoozeBtn.setBackground(sbBg);
        snoozeBtn.setPadding(40, 22, 40, 22);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp1.rightMargin = 24;
        snoozeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AlarmHelper.scheduleSnooze(AlarmRingActivity.this, alarmLabel, ringtoneId, sunrise, vibrate, snoozeMin);
                stopAlarm();
                finish();
            }
        });
        btns.addView(snoozeBtn, lp1);

        Button stopBtn = new Button(this);
        stopBtn.setText("Выключить");
        stopBtn.setTextSize(20f);
        stopBtn.setTextColor(0xFF0A0F1C);
        stopBtn.setAllCaps(false);
        GradientDrawable stBg = new GradientDrawable();
        stBg.setColor(0xFFFBBF24);
        stBg.setCornerRadius(28f);
        stopBtn.setBackground(stBg);
        stopBtn.setPadding(52, 22, 52, 22);
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!isTestAlarm) {
                    AlarmHelper.cancelSnooze(AlarmRingActivity.this);
                }
                stopAlarm();
                finish();
            }
        });
        btns.addView(stopBtn);
        root.addView(btns);
        setContentView(root);

        sRinging = true;
        startRingingNow();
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
        currentBright = 0.08f;
        startAlarmSound(sunrise);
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
        setIntent(intent);
        stopAlarm();
        parseIntent(intent);
        if (timeTv != null) timeTv.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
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
                // Pass FileDescriptor over Binder so Android 4.4 mediaserver can read app-private files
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
            // Fallback to default system alarm if custom audio failed to decode on API 19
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
        sRinging = false;
        stopAlarm();
        super.onDestroy();
    }
}
