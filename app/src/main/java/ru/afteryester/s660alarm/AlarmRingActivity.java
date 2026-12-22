package ru.afteryester.s660alarm;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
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
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class AlarmRingActivity extends Activity {
    private MediaPlayer player;
    private Vibrator vibrator;
    private Handler handler = new Handler();
    private float currentBright = 0.08f;
    private int currentVolStep = 1;
    private int maxVol = 7;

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

        SharedPreferences prefs = Prefs.get(this);
        boolean sunrise = prefs.getBoolean(Prefs.KEY_ALARM_SUNRISE, true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF0A0F1C);
        root.setPadding(48, 32, 48, 32);

        TextView timeTv = new TextView(this);
        timeTv.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        timeTv.setTextSize(108f);
        timeTv.setTextColor(Color.WHITE);
        timeTv.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        timeTv.setGravity(Gravity.CENTER);
        root.addView(timeTv);

        TextView labelTv = new TextView(this);
        labelTv.setText("⏰ ПОДЪЁМ!");
        labelTv.setTextSize(28f);
        labelTv.setTextColor(0xFFFBBF24);
        labelTv.setGravity(Gravity.CENTER);
        labelTv.setPadding(0, 0, 0, 36);
        root.addView(labelTv);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);

        int snoozeMin = prefs.getInt(Prefs.KEY_ALARM_SNOOZE_MIN, 5);
        Button snoozeBtn = new Button(this);
        snoozeBtn.setText("Отложить +" + snoozeMin + " мин");
        snoozeBtn.setTextSize(22f);
        snoozeBtn.setTextColor(Color.WHITE);
        snoozeBtn.setBackgroundColor(0xFF1E293B);
        snoozeBtn.setPadding(44, 28, 44, 28);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp1.rightMargin = 28;
        snoozeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AlarmHelper.scheduleSnooze(AlarmRingActivity.this);
                stopAlarm();
                finish();
            }
        });
        btns.addView(snoozeBtn, lp1);

        Button stopBtn = new Button(this);
        stopBtn.setText("ВЫКЛЮЧИТЬ");
        stopBtn.setTextSize(22f);
        stopBtn.setTextColor(0xFF0A0F1C);
        stopBtn.setBackgroundColor(0xFFFBBF24);
        stopBtn.setPadding(56, 28, 56, 28);
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AlarmHelper.cancelSnooze(AlarmRingActivity.this);
                stopAlarm();
                finish();
            }
        });
        btns.addView(stopBtn);
        root.addView(btns);
        setContentView(root);

        startAlarmSound(sunrise);
        if (prefs.getBoolean(Prefs.KEY_ALARM_VIBRATE, true)) {
            vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null) {
                vibrator.vibrate(new long[] { 0, 700, 500 }, 0);
            }
        }
    }

    private void startAlarmSound(boolean sunrise) {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
                currentVolStep = sunrise ? Math.max(1, maxVol / 5) : maxVol;
                am.setStreamVolume(AudioManager.STREAM_ALARM, currentVolStep, 0);
            }
            if (sunrise) {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = currentBright;
                getWindow().setAttributes(lp);
                handler.postDelayed(sunriseStep, 1800L);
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
        stopAlarm();
        super.onDestroy();
    }
}
