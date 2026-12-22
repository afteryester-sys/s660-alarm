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
import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import org.json.JSONObject;
import java.util.List;

public class MainActivity extends Activity implements SensorEventListener {
    private static volatile boolean sForeground = false;
    public static boolean isInForeground() { return sForeground; }

    private ClockCanvasView clockView;
    private GestureDetector gestureDetector;
    private SensorManager sensorManager;
    private Sensor lightSensor;
    private final Handler handler = new Handler();

    private float startDragBrightness = 0.72f;
    private boolean draggingVertical = false;
    private boolean draggingHorizontal = false;
    private boolean draggingMenuPull = false;
    private float downX = 0f, downY = 0f;
    private boolean menuOpenedThisGesture = false;

    // Smooth ease-out carousel settle animation
    private boolean settling = false;
    private float settleFromX = 0f;
    private float settleToX = 0f;
    private long settleStartUp = 0L;
    private int pendingCommitFace = -1;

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
        @Override public void run() {
            updateSystemMetrics();
            handler.postDelayed(this, 3500L);
        }
    };

    private final Runnable syncTick = new Runnable() {
        @Override public void run() {
            new Thread(new Runnable() {
                @Override public void run() {
                    SiteSync.sendHeartbeat(
                            MainActivity.this,
                            clockView.batteryPct,
                            clockView.batteryCharging,
                            clockView.batteryTempC,
                            clockView.ramFreeMb,
                            clockView.ramTotalMb,
                            clockView.wifiLabel,
                            clockView.lightLux,
                            new SiteSync.OnRemoteConfigListener() {
                                @Override public void onConfigUpdated() {
                                    runOnUiThread(new Runnable() {
                                        @Override public void run() {
                                            SharedPreferences p = Prefs.get(MainActivity.this);
                                            boolean night = p.getBoolean(Prefs.KEY_NIGHT_MODE, false);
                                            applyBrightness(night ? 0.06f : p.getFloat(Prefs.KEY_BRIGHTNESS, 0.72f), false);
                                            int f = p.getInt(Prefs.KEY_FACE, 0);
                                            if (f >= 0 && f < Prefs.FACE_COUNT) showBanner(Prefs.FACE_NAMES[f]);
                                            SettingsActivity.notifyRemoteConfigUpdated();
                                        }
                                    });
                                }
                                @Override public void onRemoteCommand(final JSONObject cmd) {
                                    final String type = cmd.optString("type", "");
                                    if ("test_alarm".equals(type)) {
                                        runOnUiThread(new Runnable() {
                                            @Override public void run() {
                                                SiteSync.handleTestAlarmCommand(MainActivity.this, cmd);
                                            }
                                        });
                                    } else if ("ota".equals(type)) {
                                        OtaUpdater.checkAndMaybeInstall(getApplicationContext(), true, null);
                                    } else if ("check_ota".equals(type)) {
                                        OtaUpdater.checkForUpdate(getApplicationContext(), new OtaUpdater.Callback() {
                                            @Override public void onStatus(String msg) {}
                                            @Override public void onUpdateAvailable(final OtaUpdater.UpdateInfo info) {
                                                runOnUiThread(new Runnable() {
                                                    @Override public void run() {
                                                        showBanner("Доступно v" + info.versionName);
                                                    }
                                                });
                                            }
                                            @Override public void onDone(boolean updated, final String msg) {
                                                runOnUiThread(new Runnable() {
                                                    @Override public void run() { showBanner(msg); }
                                                });
                                            }
                                        });
                                    }
                                }
                            }
                    );
                }
            }).start();
            handler.postDelayed(this, 2500L);
        }
    };

    private final Runnable startupOtaCheck = new Runnable() {
        @Override public void run() {
            if (!Prefs.isOtaAutoCheck(MainActivity.this)) return;
            final boolean autoInstall = Prefs.isOtaAutoUpdate(MainActivity.this);
            new Thread(new Runnable() {
                @Override public void run() {
                    OtaUpdater.checkAndMaybeInstall(getApplicationContext(), autoInstall, new OtaUpdater.Callback() {
                        @Override public void onStatus(String msg) {}
                        @Override public void onUpdateAvailable(final OtaUpdater.UpdateInfo info) {
                            if (!autoInstall) {
                                runOnUiThread(new Runnable() {
                                    @Override public void run() { showBanner("Обновление v" + info.versionName); }
                                });
                            }
                        }
                        @Override public void onDone(boolean updated, String msg) {}
                    });
                }
            }).start();
        }
    };

    private final Runnable settleTick = new Runnable() {
        @Override public void run() {
            if (!settling) return;
            float t = Math.min(1f, (SystemClock.uptimeMillis() - settleStartUp) / 260f);
            float ease = 1f - (1f - t) * (1f - t) * (1f - t);
            clockView.swipeOffsetX = settleFromX + (settleToX - settleFromX) * ease;
            if (t >= 1f) {
                settling = false;
                clockView.swipeOffsetX = 0f;
                clockView.previewAdjacentFace = -1;
                if (pendingCommitFace >= 0) {
                    Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_FACE, pendingCommitFace).commit();
                    Prefs.markConfigDirty(MainActivity.this);
                    showBanner(Prefs.FACE_NAMES[pendingCommitFace]);
                    pendingCommitFace = -1;
                }
            } else {
                handler.postDelayed(this, 16L);
            }
        }
    };

    private final Runnable hudFadeTick = new Runnable() {
        @Override public void run() {
            if (clockView.brightnessHudAlpha > 0f) {
                clockView.brightnessHudAlpha = Math.max(0f, clockView.brightnessHudAlpha - 0.08f);
                if (clockView.brightnessHudAlpha > 0f) handler.postDelayed(this, 32L);
            }
        }
    };

    private final Runnable menuHintFadeTick = new Runnable() {
        @Override public void run() {
            if (clockView.menuHintAlpha > 0f) {
                clockView.menuHintAlpha = Math.max(0f, clockView.menuHintAlpha - 0.04f);
                if (clockView.menuHintAlpha > 0f) handler.postDelayed(this, 40L);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON |
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        );

        OtaUpdater.sanitizeStaleStatus(this);

        clockView = new ClockCanvasView(this);
        clockView.otaBadge = "v" + OtaUpdater.getLocalVersionName(this);
        clockView.menuHintAlpha = 1f;
        setContentView(clockView);

        setupGestures();
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);

        AlarmHelper.scheduleAlarm(this);
        AlarmHelper.scheduleOtaCheck(this);

        SharedPreferences p = Prefs.get(this);
        boolean night = p.getBoolean(Prefs.KEY_NIGHT_MODE, false);
        applyBrightness(night ? 0.06f : p.getFloat(Prefs.KEY_BRIGHTNESS, 0.72f), false);
        hideSystemUI();

        handler.postDelayed(menuHintFadeTick, 4500L);
        handler.postDelayed(startupOtaCheck, 20000L);
    }

    private void openMenu(int tabIndex) {
        Intent i = new Intent(MainActivity.this, SettingsActivity.class);
        i.putExtra(SettingsActivity.EXTRA_INITIAL_TAB, tabIndex);
        startActivity(i);
    }

    private int getAdjacentFace(int dir) {
        List<Integer> enabled = Prefs.getEnabledFaces(this);
        int cur = Prefs.get(this).getInt(Prefs.KEY_FACE, 0);
        int idx = enabled.indexOf(cur);
        if (idx < 0) idx = 0;
        int next = (idx + dir + enabled.size()) % enabled.size();
        return enabled.get(next);
    }

    private void setupGestures() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                int w = clockView.getWidth();
                int h = clockView.getHeight();
                // Bottom pill handle tap zone -> easy Menu access!
                if (e.getY() > h - 88f) {
                    if (e.getX() < w * 0.25f) openMenu(1); // Faces
                    else openMenu(0); // Home
                    return true;
                }
                // Top-right corner -> Settings/Menu
                if (e.getY() < 80f && e.getX() > w - 180f) {
                    openMenu(0);
                    return true;
                }
                // Top-left corner -> Alarms tab
                if (e.getY() < 80f && e.getX() < 200f) {
                    openMenu(2);
                    return true;
                }
                // Gentle tap on screen brings back the Menu pill hint briefly
                clockView.menuHintAlpha = 1f;
                handler.removeCallbacks(menuHintFadeTick);
                handler.postDelayed(menuHintFadeTick, 3500L);
                return false;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                SharedPreferences p = Prefs.get(MainActivity.this);
                boolean night = !p.getBoolean(Prefs.KEY_NIGHT_MODE, false);
                p.edit().putBoolean(Prefs.KEY_NIGHT_MODE, night).commit();
                Prefs.markConfigDirty(MainActivity.this);
                applyBrightness(night ? 0.06f : p.getFloat(Prefs.KEY_BRIGHTNESS, 0.72f), false);
                showBanner(night ? "Ночной режим" : "Обычный режим");
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                openMenu(1);
            }
        });

        clockView.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                gestureDetector.onTouchEvent(ev);
                int w = clockView.getWidth();
                int h = clockView.getHeight();
                if (w <= 0 || h <= 0) return true;

                int act = ev.getAction();
                if (act == MotionEvent.ACTION_DOWN) {
                    settling = false;
                    handler.removeCallbacks(settleTick);
                    downX = ev.getX();
                    downY = ev.getY();
                    draggingVertical = false;
                    draggingHorizontal = false;
                    draggingMenuPull = false;
                    menuOpenedThisGesture = false;
                    clockView.menuPullOffsetY = 0f;
                    startDragBrightness = getWindow().getAttributes().screenBrightness;
                    if (startDragBrightness < 0f) startDragBrightness = Prefs.get(MainActivity.this).getFloat(Prefs.KEY_BRIGHTNESS, 0.72f);
                } else if (act == MotionEvent.ACTION_MOVE) {
                    float dx = ev.getX() - downX;
                    float dyUp = downY - ev.getY(); // positive when swiping UP
                    if (!draggingHorizontal && !draggingVertical && !draggingMenuPull) {
                        if (Math.abs(dx) > 28f && Math.abs(dx) > Math.abs(dyUp) * 1.25f) {
                            draggingHorizontal = true;
                        } else if (downY > h * 0.62f && dyUp > 20f && Math.abs(dyUp) > Math.abs(dx)) {
                            draggingMenuPull = true;
                        } else if (downY < h * 0.24f && (-dyUp) > 24f && Math.abs(dyUp) > Math.abs(dx)) {
                            draggingMenuPull = true;
                        } else if (Math.abs(dyUp) > 28f && Math.abs(dyUp) > Math.abs(dx) * 1.2f) {
                            draggingVertical = true;
                        }
                    }
                    if (draggingHorizontal) {
                        clockView.swipeOffsetX = dx;
                        clockView.previewAdjacentFace = getAdjacentFace(dx < 0 ? 1 : -1);
                    } else if (draggingMenuPull) {
                        float pull = (downY > h * 0.62f) ? dyUp : -dyUp;
                        clockView.menuPullOffsetY = Math.max(0f, Math.min(40f, pull * 0.45f));
                        if (!menuOpenedThisGesture && pull > 56f) {
                            menuOpenedThisGesture = true;
                            clockView.menuPullOffsetY = 0f;
                            draggingMenuPull = false;
                            openMenu(0);
                        }
                    } else if (draggingVertical) {
                        float delta = dyUp / (float) h;
                        applyBrightness(startDragBrightness + delta, true);
                    }
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    clockView.menuPullOffsetY = 0f;
                    if (draggingHorizontal) {
                        float dx = clockView.swipeOffsetX;
                        settleFromX = dx;
                        settleStartUp = SystemClock.uptimeMillis();
                        if (Math.abs(dx) > w * 0.22f) {
                            settleToX = dx < 0 ? -w : w;
                            pendingCommitFace = clockView.previewAdjacentFace;
                        } else {
                            settleToX = 0f;
                            pendingCommitFace = -1;
                        }
                        settling = true;
                        handler.post(settleTick);
                    } else if (draggingVertical) {
                        float nb = getWindow().getAttributes().screenBrightness;
                        if (nb >= 0.04f) {
                            SharedPreferences.Editor ed = Prefs.get(MainActivity.this).edit()
                                    .putFloat(Prefs.KEY_BRIGHTNESS, nb);
                            // Don't blind user by turning off Night Mode on tiny downward drags
                            if (nb >= 0.22f) {
                                ed.putBoolean(Prefs.KEY_NIGHT_MODE, false);
                            }
                            ed.commit();
                            Prefs.markConfigDirty(MainActivity.this);
                        }
                        handler.removeCallbacks(hudFadeTick);
                        handler.postDelayed(hudFadeTick, 850L);
                    }
                    draggingHorizontal = false;
                    draggingVertical = false;
                    draggingMenuPull = false;
                }
                return true;
            }
        });
    }

    private void applyBrightness(float b, boolean showHud) {
        b = Math.max(0.04f, Math.min(1.0f, b));
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = b;
        getWindow().setAttributes(lp);
        if (showHud) {
            clockView.brightnessHudPct = (int) (b * 100f);
            clockView.brightnessHudAlpha = 1.0f;
        }
    }

    private void showBanner(String msg) {
        clockView.toastBanner = msg;
        clockView.toastUntilMs = System.currentTimeMillis() + 1800L;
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
                    if (ssid == null || ssid.trim().length() == 0 || ssid.equals("<unknown ssid>") || ssid.equals("0x")) ssid = "Wi-Fi";
                    if (ssid.length() > 10) ssid = ssid.substring(0, 10);
                    clockView.wifiPct = pct;
                    clockView.wifiLabel = ssid + " " + pct + "%";
                    SiteSync.lastWifiRssi = rssi;
                    SiteSync.lastWifiPct = pct;
                } else {
                    clockView.wifiPct = 0;
                    clockView.wifiLabel = "Не подкл.";
                    SiteSync.lastWifiRssi = -100;
                    SiteSync.lastWifiPct = 0;
                }
            } else {
                clockView.wifiPct = 0;
                clockView.wifiLabel = "Выкл";
                SiteSync.lastWifiRssi = -100;
                SiteSync.lastWifiPct = 0;
            }
        } catch (Exception e) {
            clockView.wifiPct = 0;
            clockView.wifiLabel = "Н/Д";
            SiteSync.lastWifiRssi = -100;
            SiteSync.lastWifiPct = 0;
        }
        clockView.otaBadge = "v" + OtaUpdater.getLocalVersionName(this);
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
        sForeground = true;
        hideSystemUI();
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sensorManager != null && lightSensor != null) {
            sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_NORMAL);
        }
        handler.post(metricsTick);
        handler.post(syncTick);
        SharedPreferences p = Prefs.get(this);
        boolean night = p.getBoolean(Prefs.KEY_NIGHT_MODE, false);
        applyBrightness(night ? 0.06f : p.getFloat(Prefs.KEY_BRIGHTNESS, 0.72f), false);
    }

    @Override
    protected void onPause() {
        sForeground = false;
        handler.removeCallbacks(metricsTick);
        handler.removeCallbacks(syncTick);
        try { unregisterReceiver(batteryReceiver); } catch (Exception ignored) {}
        if (sensorManager != null) sensorManager.unregisterListener(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(startupOtaCheck);
        handler.removeCallbacks(menuHintFadeTick);
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUI();
    }

    @Override public void onBackPressed() {}

    @Override public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_LIGHT) clockView.lightLux = event.values[0];
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
