package ru.afteryester.s660alarm;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

public class MainActivity extends Activity implements SensorEventListener {
    private ClockCanvasView clockView;
    private GestureDetector gestureDetector;
    private SensorManager sensorManager;
    private Sensor lightSensor;
    private final Handler handler = new Handler();
    private float startDragBrightness = 0.5f;
    private boolean draggingVertical = false;
    private float downX = 0f;
    private float downY = 0f;

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            int temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
            if (level >= 0 && scale > 0) {
                clockView.batteryPct = (int) ((level * 100f) / scale);
            }
            clockView.batteryCharging = (status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL);
            clockView.batteryTempC = temp / 10f;
        }
    };

    private final Runnable metricsTick = new Runnable() {
        @Override
        public void run() {
            updateSystemMetrics();
            handler.postDelayed(this, 5000L);
        }
    };

    private final Runnable hudFadeTick = new Runnable() {
        @Override
        public void run() {
            if (clockView.brightnessHudAlpha > 0f) {
                clockView.brightnessHudAlpha = Math.max(0f, clockView.brightnessHudAlpha - 0.08f);
                clockView.invalidate();
                if (clockView.brightnessHudAlpha > 0f) {
                    handler.postDelayed(this, 45L);
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        clockView = new ClockCanvasView(this);
        clockView.otaBadge = "v" + OtaUpdater.getLocalVersionName(this);
        setContentView(clockView);

        setupGestures();
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
        }

        // Ensure alarms and auto-OTA schedule are active
        AlarmHelper.scheduleAlarm(this);
        AlarmHelper.scheduleOtaCheck(this);

        applyBrightness(Prefs.get(this).getFloat(Prefs.KEY_BRIGHTNESS, 0.55f), false);
        hideSystemUI();
    }

    private void setupGestures() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                int w = clockView.getWidth();
                if (e.getY() < 76f) {
                    if (e.getX() > w - 160f) {
                        startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                        return true;
                    }
                    if (e.getX() < 180f) {
                        SharedPreferences p = Prefs.get(MainActivity.this);
                        boolean enabled = !p.getBoolean(Prefs.KEY_ALARM_ENABLED, false);
                        p.edit().putBoolean(Prefs.KEY_ALARM_ENABLED, enabled).commit();
                        AlarmHelper.scheduleAlarm(MainActivity.this);
                        showBanner(enabled ? "⏰ Будильник включён" : "⏰ Будильник выключен");
                        return true;
                    }
                }
                return false;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                SharedPreferences p = Prefs.get(MainActivity.this);
                boolean night = !p.getBoolean(Prefs.KEY_NIGHT_MODE, false);
                p.edit().putBoolean(Prefs.KEY_NIGHT_MODE, night).commit();
                applyBrightness(night ? 0.06f : p.getFloat(Prefs.KEY_BRIGHTNESS, 0.55f), false);
                showBanner(night ? "🌙 Ночной режим" : "☀ Обычный режим");
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null || draggingVertical) return false;
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > 90f) {
                    SharedPreferences p = Prefs.get(MainActivity.this);
                    int face = p.getInt(Prefs.KEY_FACE, 0);
                    int count = Prefs.FACE_NAMES.length;
                    face = (dx < 0) ? (face + 1) % count : (face - 1 + count) % count;
                    p.edit().putInt(Prefs.KEY_FACE, face).commit();
                    showBanner(Prefs.FACE_NAMES[face]);
                    return true;
                }
                return false;
            }
        });

        clockView.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                gestureDetector.onTouchEvent(ev);
                if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = ev.getX();
                    downY = ev.getY();
                    draggingVertical = false;
                    startDragBrightness = getWindow().getAttributes().screenBrightness;
                    if (startDragBrightness < 0f) {
                        startDragBrightness = Prefs.get(MainActivity.this).getFloat(Prefs.KEY_BRIGHTNESS, 0.55f);
                    }
                } else if (ev.getAction() == MotionEvent.ACTION_MOVE) {
                    float dx = Math.abs(ev.getX() - downX);
                    float dy = downY - ev.getY();
                    if (Math.abs(dy) > 35f && Math.abs(dy) > dx * 1.3f) {
                        draggingVertical = true;
                        float delta = dy / (float) clockView.getHeight();
                        float nb = Math.max(0.03f, Math.min(1.0f, startDragBrightness + delta));
                        applyBrightness(nb, true);
                    }
                } else if (ev.getAction() == MotionEvent.ACTION_UP || ev.getAction() == MotionEvent.ACTION_CANCEL) {
                    if (draggingVertical) {
                        float nb = getWindow().getAttributes().screenBrightness;
                        if (nb >= 0.03f) {
                            Prefs.get(MainActivity.this).edit().putFloat(Prefs.KEY_BRIGHTNESS, nb).commit();
                        }
                        handler.removeCallbacks(hudFadeTick);
                        handler.postDelayed(hudFadeTick, 900L);
                    }
                    draggingVertical = false;
                }
                return true;
            }
        });
    }

    private void applyBrightness(float b, boolean showHud) {
        b = Math.max(0.03f, Math.min(1.0f, b));
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = b;
        getWindow().setAttributes(lp);
        if (showHud) {
            clockView.brightnessHudPct = (int) (b * 100f);
            clockView.brightnessHudAlpha = 1.0f;
            clockView.invalidate();
        }
    }

    private void showBanner(String msg) {
        clockView.toastBanner = msg;
        clockView.toastUntilMs = System.currentTimeMillis() + 1800L;
        clockView.invalidate();
    }

    private void updateSystemMetrics() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                clockView.ramFreeMb = (int) (mi.availMem / (1024L * 1024L));
                clockView.ramTotalMb = (int) (mi.totalMem / (1024L * 1024L));
            }
        } catch (Exception ignored) {}

        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null && wm.isWifiEnabled()) {
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null && wi.getNetworkId() != -1) {
                    int rssi = wi.getRssi();
                    int pct = Math.max(0, Math.min(100, WifiManager.calculateSignalLevel(rssi, 100)));
                    String ssid = wi.getSSID();
                    if (ssid != null) ssid = ssid.replace("\"", "");
                    if (ssid == null || ssid.equals("<unknown ssid>")) ssid = "Wi-Fi";
                    if (ssid.length() > 10) ssid = ssid.substring(0, 10);
                    clockView.wifiLabel = ssid + " " + pct + "%";
                } else {
                    clockView.wifiLabel = "Не подкл.";
                }
            } else {
                clockView.wifiLabel = "Выкл";
            }
        } catch (Exception e) {
            clockView.wifiLabel = "Н/Д";
        }

        clockView.otaBadge = "v" + OtaUpdater.getLocalVersionName(this);
        clockView.invalidate();
    }

    private void hideSystemUI() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        );
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUI();
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sensorManager != null && lightSensor != null) {
            sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_NORMAL);
        }
        handler.post(metricsTick);
        SharedPreferences p = Prefs.get(this);
        boolean night = p.getBoolean(Prefs.KEY_NIGHT_MODE, false);
        applyBrightness(night ? 0.06f : p.getFloat(Prefs.KEY_BRIGHTNESS, 0.55f), false);
        clockView.invalidate();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(metricsTick);
        try { unregisterReceiver(batteryReceiver); } catch (Exception ignored) {}
        if (sensorManager != null) sensorManager.unregisterListener(this);
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUI();
    }

    @Override
    public void onBackPressed() {
        // Kiosk Home Launcher: swallow Back button
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_LIGHT) {
            clockView.lightLux = event.values[0];
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
