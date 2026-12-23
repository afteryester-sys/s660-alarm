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
import android.net.ConnectivityManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.StatFs;
import android.os.SystemClock;
import java.io.RandomAccessFile;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import org.json.JSONObject;
import java.util.List;

public class MainActivity extends Activity implements SensorEventListener {
    public static final String EXTRA_WAKE_NOW = "wake_now";
    private static volatile boolean sForeground = false;
    public static boolean isInForeground() { return sForeground; }

    private ClockCanvasView clockView;
    private AlarmsDrawerView alarmsDrawer;
    private GestureDetector gestureDetector;
    private SensorManager sensorManager;
    private Sensor lightSensor;
    private WifiManager.WifiLock wifiLock;
    private final SoundWakeDetector soundWake = new SoundWakeDetector();
    private final Handler handler = new Handler();

    // Touch & swipe state
    private float startDragBrightness = 0.72f;
    private boolean draggingVertical = false;
    private boolean draggingHorizontal = false;
    private boolean draggingMenuPull = false;
    private boolean draggingAlarmsDrawer = false;
    private float downX = 0f, downY = 0f;
    private boolean menuOpenedThisGesture = false;

    // Smooth brightness interpolation
    private float currentBrightness = 0.72f;
    private float targetBrightness = 0.72f;
    private boolean brightnessAnimating = false;

    // Smart ambient light & sleep state
    private float smoothedLux = -1f;
    private long prevCpuTotal = 0L, prevCpuIdle = 0L;
    private int lastStorageTick = 0;
    private boolean sensorDarkNight = false;
    private long darkStateSinceUp = 0L;
    private boolean darkCandidate = false;
    private long tempWakeUntilMs = 0L;
    private boolean lastLoggedNight = false;
    private boolean lastLoggedSleep = false;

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

    private final BroadcastReceiver netReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateSystemMetrics();
            SiteSync.pushSoon(getApplicationContext());
        }
    };

    private final Runnable brightnessAnimTick = new Runnable() {
        @Override public void run() {
            float diff = targetBrightness - currentBrightness;
            if (Math.abs(diff) < 0.004f) {
                currentBrightness = targetBrightness;
                brightnessAnimating = false;
                writeWindowBrightness(currentBrightness);
                return;
            }
            currentBrightness += diff * 0.14f; // smooth ~450ms settle at 60Hz
            writeWindowBrightness(currentBrightness);
            handler.postDelayed(this, 16L);
        }
    };

    private final Runnable modeEvalTick = new Runnable() {
        @Override public void run() {
            evaluateModesAndBrightness(false);
            handler.postDelayed(this, 1000L);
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
                                            evaluateModesAndBrightness(false);
                                            int f = p.getInt(Prefs.KEY_FACE, 0);
                                            if (f >= 0 && f < Prefs.FACE_COUNT) showBanner(Prefs.FACE_NAMES[f]);
                                            if (alarmsDrawer != null) {
                                                alarmsDrawer.applyTheme(clockView.effectiveNightTarget, Prefs.getAccentColor(MainActivity.this));
                                                if (alarmsDrawer.isOpen()) alarmsDrawer.refresh();
                                            }
                                            SettingsActivity.notifyRemoteConfigUpdated();
                                        }
                                    });
                                }
                                @Override public void onRemoteCommand(final JSONObject cmd) {
                                    handleRemoteCmd(cmd);
                                }
                            }
                    );
                }
            }).start();
            handler.postDelayed(this, 2500L);
        }
    };

    private void handleRemoteCmd(final JSONObject cmd) {
        final String type = cmd.optString("type", "");
        if ("test_alarm".equals(type)) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    tempWakeUntilMs = System.currentTimeMillis() + 60_000L;
                    evaluateModesAndBrightness(false);
                    SiteSync.handleTestAlarmCommand(MainActivity.this, cmd);
                }
            });
        } else if ("ota".equals(type)) {
            ClockLogger.log(this, "web", "ota", "info", "Удалённая команда OTA", "Запуск обновления с сайта");
            OtaUpdater.checkAndMaybeInstall(getApplicationContext(), true, null);
        } else if ("check_ota".equals(type)) {
            OtaUpdater.checkForUpdate(getApplicationContext(), new OtaUpdater.Callback() {
                @Override public void onStatus(String msg) {}
                @Override public void onUpdateAvailable(final OtaUpdater.UpdateInfo info) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() { showBanner("Доступно v" + info.versionName); }
                    });
                }
                @Override public void onDone(boolean updated, final String msg) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() { showBanner(msg); }
                    });
                }
            });
        } else if ("screen_off".equals(type)) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    tempWakeUntilMs = 0L;
                    Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, true).commit();
                    Prefs.markConfigDirty(MainActivity.this);
                    evaluateModesAndBrightness(false);
                    ClockLogger.log(MainActivity.this, "web", "screen", "ok", "Экран выключен", "Команда с сайта");
                }
            });
        } else if ("screen_on".equals(type)) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    tempWakeUntilMs = System.currentTimeMillis() + 60_000L;
                    Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, false).commit();
                    Prefs.markConfigDirty(MainActivity.this);
                    applyWakeWindowFlags();
                    PowerHelper.hardwareWakeAndUnlock(MainActivity.this);
                    clockView.triggerWakeRipple();
                    evaluateModesAndBrightness(true);
                    showBanner("Экран включён");
                    ClockLogger.log(MainActivity.this, "web", "screen", "ok", "Экран включён", "Команда с сайта");
                }
            });
        } else if ("lock".equals(type)) {
            ClockLogger.log(this, "web", "screen", "info", "Блокировка экрана", "Команда с сайта");
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    clearTurnScreenOnFlag();
                }
            });
            PowerHelper.hardwareLockScreen(this);
        } else if ("unlock".equals(type)) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    tempWakeUntilMs = System.currentTimeMillis() + 60_000L;
                    Prefs.get(MainActivity.this).edit().putBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, false).commit();
                    Prefs.markConfigDirty(MainActivity.this);
                    applyWakeWindowFlags();
                    PowerHelper.hardwareWakeAndUnlock(MainActivity.this);
                    clockView.triggerWakeRipple();
                    evaluateModesAndBrightness(true);
                    showBanner("Разблокировано");
                    ClockLogger.log(MainActivity.this, "web", "screen", "ok", "Экран разблокирован", "Команда с сайта");
                }
            });
        } else if ("reconnect".equals(type)) {
            SiteSync.forceResetAndReconnect(getApplicationContext());
            runOnUiThread(new Runnable() {
                @Override public void run() { showBanner("Переподключение..."); }
            });
        }
    }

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

        TimeSync.ensureLoaded(this);
        OtaUpdater.sanitizeStaleStatus(this);

        // Hold high-perf Wi-Fi lock so MT6582 doesn't silently drop connections overnight
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "s660alarm:wifilock");
                wifiLock.setReferenceCounted(false);
                if (!wifiLock.isHeld()) wifiLock.acquire();
            }
        } catch (Exception ignored) {}

        FrameLayout root = new FrameLayout(this);
        clockView = new ClockCanvasView(this);
        clockView.otaBadge = "v" + OtaUpdater.getLocalVersionName(this);
        clockView.menuHintAlpha = 1f;
        root.addView(clockView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        alarmsDrawer = new AlarmsDrawerView(this, new AlarmsDrawerView.Listener() {
            @Override public void onOpenFullAlarms() {
                openMenu(2);
            }
            @Override public void onAlarmsChanged() {
                evaluateModesAndBrightness(false);
            }
        });
        root.addView(alarmsDrawer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        setupGestures();
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);

        AlarmHelper.scheduleAlarm(this);
        AlarmHelper.scheduleOtaCheck(this);
        AlarmHelper.scheduleWatchdog(this);
        ClockSyncService.ensureStarted(this);

        evaluateModesAndBrightness(true);
        hideSystemUI();
        handleWakeIntent(getIntent());

        handler.postDelayed(menuHintFadeTick, 4500L);
        handler.postDelayed(startupOtaCheck, 20000L);
        ClockLogger.log(this, "boot", "ok", "Часы запущены", "S660 Clock v" + OtaUpdater.getLocalVersionName(this));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleWakeIntent(intent);
    }

    private void handleWakeIntent(Intent intent) {
        if (intent != null && intent.getBooleanExtra(EXTRA_WAKE_NOW, false)) {
            intent.removeExtra(EXTRA_WAKE_NOW);
            tempWakeUntilMs = System.currentTimeMillis() + 60_000L;
            Prefs.get(this).edit().putBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, false).commit();
            applyWakeWindowFlags();
            if (clockView != null) {
                clockView.triggerWakeRipple();
                evaluateModesAndBrightness(true);
            }
        }
    }

    private final Runnable clearWakeFlagTask = new Runnable() {
        @Override public void run() { clearTurnScreenOnFlag(); }
    };

    private void applyWakeWindowFlags() {
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON |
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD |
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        );
        PowerHelper.dismissKeyguardLegacy(this);
        handler.removeCallbacks(clearWakeFlagTask);
        handler.postDelayed(clearWakeFlagTask, 2000L);
    }

    private void clearTurnScreenOnFlag() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
    }

    private void evaluateModesAndBrightness(boolean immediate) {
        SharedPreferences p = Prefs.get(this);
        boolean manualNight = p.getBoolean(Prefs.KEY_NIGHT_MODE, false);
        boolean schedNight = PowerHelper.isNightScheduledNow(this);
        boolean autoDark = p.getBoolean(Prefs.KEY_AUTO_NIGHT_DARK, false);
        if (!autoDark) sensorDarkNight = false;

        boolean effectiveNight = manualNight || schedNight || sensorDarkNight;
        String reason = manualNight ? "РУЧН." : (schedNight ? "РАСП." : (sensorDarkNight ? "ДАТЧИК" : ""));
        clockView.effectiveNightTarget = effectiveNight;
        clockView.nightReason = reason;
        SiteSync.lastEffectiveNight = effectiveNight;

        if (effectiveNight != lastLoggedNight) {
            lastLoggedNight = effectiveNight;
            if (immediate) {
                clockView.snapNightImmediate(effectiveNight);
            } else {
                ClockLogger.log(this, "night", "info",
                        effectiveNight ? "Ночной режим включён" : "Ночной режим выключен",
                        effectiveNight ? ("Причина: " + reason) : "Возврат в дневной стиль");
            }
        }

        // Sleep / Screen-Off evaluation
        boolean manualSleep = p.getBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, false);
        boolean schedSleep = PowerHelper.isScreenOffScheduledNow(this);
        boolean tempAwake = System.currentTimeMillis() < tempWakeUntilMs;
        boolean shouldSleep = (manualSleep || schedSleep) && !tempAwake && !AlarmRingActivity.isRinging();

        clockView.sleepTarget = shouldSleep;
        SiteSync.lastScreenSleeping = shouldSleep;

        if (shouldSleep != lastLoggedSleep) {
            lastLoggedSleep = shouldSleep;
            if (!immediate) {
                ClockLogger.log(this, "screen", "info",
                        shouldSleep ? "Экран переведён в сон" : "Экран проснулся",
                        manualSleep ? "Вручную" : (schedSleep ? "По расписанию" : "Обычный режим"));
            }
        }

        // Sync sound wake detector lifecycle (only listens while sleeping!)
        boolean soundWakeEnabled = p.getBoolean(Prefs.KEY_SOUND_WAKE_ENABLED, false);
        if (soundWakeEnabled && shouldSleep) {
            soundWake.updateParams(Prefs.getSoundWakeMode(this), p.getInt(Prefs.KEY_SOUND_WAKE_SENS, 65), false);
            if (!soundWake.isRunning()) {
                soundWake.start(this, new SoundWakeDetector.Listener() {
                    @Override public void onTriggered(final String mode, final int peakLevelPct) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                int holdSec = Math.max(10, Math.min(300, Prefs.get(MainActivity.this).getInt(Prefs.KEY_SOUND_WAKE_HOLD_SEC, 30)));
                                tempWakeUntilMs = System.currentTimeMillis() + holdSec * 1000L;
                                PowerHelper.hardwareWakeAndUnlock(MainActivity.this);
                                clockView.triggerWakeRipple();
                                evaluateModesAndBrightness(false);
                                String mLbl = "clap".equals(mode) ? "двойному хлопку" : ("snap".equals(mode) ? "щелчку" : "звуку");
                                showBanner("Пробуждение по " + mLbl);
                                ClockLogger.log(MainActivity.this, "screen", "ok",
                                        "Пробуждение по звуку", "Режим: " + mode + ", пик " + peakLevelPct + "%");
                            }
                        });
                    }
                    @Override public void onLevelSample(int levelPct, float crest) {}
                });
            }
        } else if (soundWake.isRunning()) {
            soundWake.stop();
        }

        // Connection status for overlay icons
        clockView.sitePaired = p.getString(Prefs.KEY_SITE_TOKEN, null) != null;
        clockView.siteOnline = SiteSync.isOnline();
        clockView.siteHealing = SiteSync.isHealing();

        // Smooth brightness target calculation
        float desired;
        if (shouldSleep) {
            desired = 0.01f;
        } else if (effectiveNight) {
            desired = 0.06f;
        } else if (p.getBoolean(Prefs.KEY_AUTO_BRIGHTNESS, false) && smoothedLux >= 0f) {
            desired = PowerHelper.computeAutoBrightness(smoothedLux);
        } else {
            desired = p.getFloat(Prefs.KEY_BRIGHTNESS, 0.72f);
        }
        applyBrightnessSmooth(desired, false, immediate);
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
                // If sleeping, a gentle tap wakes the display smoothly
                if (clockView.sleepTarget) {
                    int holdSec = Math.max(10, Math.min(300, Prefs.get(MainActivity.this).getInt(Prefs.KEY_SOUND_WAKE_HOLD_SEC, 30)));
                    tempWakeUntilMs = System.currentTimeMillis() + holdSec * 1000L;
                    clockView.triggerWakeRipple();
                    evaluateModesAndBrightness(false);
                    return true;
                }
                int w = clockView.getWidth();
                int h = clockView.getHeight();
                if (e.getY() > h - 88f) {
                    if (e.getX() < w * 0.25f) openMenu(1);
                    else openMenu(0);
                    return true;
                }
                if (e.getY() < 80f && e.getX() > w - 180f) {
                    openMenu(0);
                    return true;
                }
                if (e.getY() < 80f && e.getX() < 200f) {
                    openMenu(2);
                    return true;
                }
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
                evaluateModesAndBrightness(false);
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
                if (clockView.sleepTarget) return true;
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
                    draggingAlarmsDrawer = false;
                    menuOpenedThisGesture = false;
                    clockView.menuPullOffsetY = 0f;
                    startDragBrightness = currentBrightness;
                } else if (act == MotionEvent.ACTION_MOVE) {
                    float dx = ev.getX() - downX;
                    float dyUp = downY - ev.getY();
                    float rightEdgeZone = Math.max(44f * getResources().getDisplayMetrics().density, w * 0.14f);
                    boolean startedOnRightEdge = downX >= (w - rightEdgeZone);
                    if (!draggingHorizontal && !draggingVertical && !draggingMenuPull && !draggingAlarmsDrawer) {
                        if (startedOnRightEdge && dx < -22f && Math.abs(dx) > Math.abs(dyUp) * 1.15f) {
                            draggingAlarmsDrawer = true;
                            MotionEvent cancelEv = MotionEvent.obtain(ev);
                            cancelEv.setAction(MotionEvent.ACTION_CANCEL);
                            gestureDetector.onTouchEvent(cancelEv);
                            cancelEv.recycle();
                            if (alarmsDrawer != null) {
                                alarmsDrawer.applyTheme(clockView.effectiveNightTarget, Prefs.getAccentColor(MainActivity.this));
                                alarmsDrawer.beginDragOpen();
                            }
                        } else if (Math.abs(dx) > 28f && Math.abs(dx) > Math.abs(dyUp) * 1.25f) {
                            draggingHorizontal = true;
                        } else if (downY > h * 0.62f && dyUp > 20f && Math.abs(dyUp) > Math.abs(dx)) {
                            draggingMenuPull = true;
                        } else if (downY < h * 0.24f && (-dyUp) > 24f && Math.abs(dyUp) > Math.abs(dx)) {
                            draggingMenuPull = true;
                        } else if (Math.abs(dyUp) > 28f && Math.abs(dyUp) > Math.abs(dx) * 1.2f) {
                            draggingVertical = true;
                        }
                    }
                    if (draggingAlarmsDrawer) {
                        if (alarmsDrawer != null) alarmsDrawer.updateDragOpen(dx);
                    } else if (draggingHorizontal) {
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
                        applyBrightnessSmooth(startDragBrightness + delta, true, true);
                    }
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    clockView.menuPullOffsetY = 0f;
                    if (draggingAlarmsDrawer) {
                        if (alarmsDrawer != null) alarmsDrawer.finishDragOpen(ev.getX() - downX);
                    } else if (draggingHorizontal) {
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
                        float nb = currentBrightness;
                        if (nb >= 0.04f) {
                            SharedPreferences.Editor ed = Prefs.get(MainActivity.this).edit()
                                    .putFloat(Prefs.KEY_BRIGHTNESS, nb)
                                    .putBoolean(Prefs.KEY_AUTO_BRIGHTNESS, false);
                            if (nb >= 0.22f) ed.putBoolean(Prefs.KEY_NIGHT_MODE, false);
                            ed.commit();
                            Prefs.markConfigDirty(MainActivity.this);
                        }
                        handler.removeCallbacks(hudFadeTick);
                        handler.postDelayed(hudFadeTick, 850L);
                    }
                    draggingHorizontal = false;
                    draggingVertical = false;
                    draggingMenuPull = false;
                    draggingAlarmsDrawer = false;
                }
                return true;
            }
        });
    }

    private void writeWindowBrightness(float b) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = Math.max(0.01f, Math.min(1.0f, b));
        getWindow().setAttributes(lp);
    }

    private void applyBrightnessSmooth(float b, boolean showHud, boolean immediate) {
        b = Math.max(0.01f, Math.min(1.0f, b));
        targetBrightness = b;
        if (immediate) {
            brightnessAnimating = false;
            handler.removeCallbacks(brightnessAnimTick);
            currentBrightness = b;
            writeWindowBrightness(b);
        } else if (!brightnessAnimating) {
            brightnessAnimating = true;
            handler.post(brightnessAnimTick);
        }
        if (showHud) {
            clockView.brightnessHudPct = Math.round(b * 100f);
            clockView.brightnessHudAlpha = 1.0f;
        }
    }

    private void showBanner(String msg) {
        clockView.toastBanner = msg;
        clockView.toastUntilMs = System.currentTimeMillis() + 1900L;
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
                    clockView.wifiConnected = true;
                    SiteSync.lastWifiRssi = rssi;
                    SiteSync.lastWifiPct = pct;
                } else {
                    clockView.wifiPct = 0;
                    clockView.wifiLabel = "Не подкл.";
                    clockView.wifiConnected = false;
                    SiteSync.lastWifiRssi = -100;
                    SiteSync.lastWifiPct = 0;
                }
            } else {
                clockView.wifiPct = 0;
                clockView.wifiLabel = "Выкл";
                clockView.wifiConnected = false;
                SiteSync.lastWifiRssi = -100;
                SiteSync.lastWifiPct = 0;
            }
        } catch (Exception e) {
            clockView.wifiPct = 0;
            clockView.wifiLabel = "Н/Д";
            clockView.wifiConnected = false;
            SiteSync.lastWifiRssi = -100;
            SiteSync.lastWifiPct = 0;
        }
        clockView.otaBadge = "v" + OtaUpdater.getLocalVersionName(this);
        clockView.sitePaired = Prefs.get(this).getString(Prefs.KEY_SITE_TOKEN, null) != null;
        clockView.siteOnline = SiteSync.isOnline();
        clockView.siteHealing = SiteSync.isHealing();
        sampleCpuAndStorage();
    }

    @SuppressWarnings("deprecation")
    private void sampleCpuAndStorage() {
        try {
            RandomAccessFile raf = new RandomAccessFile("/proc/stat", "r");
            String line = raf.readLine();
            raf.close();
            if (line != null && line.startsWith("cpu ")) {
                String[] tok = line.trim().split("\\s+");
                if (tok.length >= 5) {
                    long user = Long.parseLong(tok[1]);
                    long nice = Long.parseLong(tok[2]);
                    long sys = Long.parseLong(tok[3]);
                    long idle = Long.parseLong(tok[4]);
                    long iowait = tok.length > 5 ? Long.parseLong(tok[5]) : 0L;
                    long irq = tok.length > 6 ? Long.parseLong(tok[6]) : 0L;
                    long sirq = tok.length > 7 ? Long.parseLong(tok[7]) : 0L;
                    long total = user + nice + sys + idle + iowait + irq + sirq;
                    long dTotal = total - prevCpuTotal;
                    long dIdle = idle - prevCpuIdle;
                    if (prevCpuTotal > 0L && dTotal > 0L) {
                        int pct = Math.max(0, Math.min(100, Math.round((float) (dTotal - dIdle) * 100f / dTotal)));
                        clockView.cpuPct = pct;
                        SiteSync.lastCpuPct = pct;
                    }
                    prevCpuTotal = total;
                    prevCpuIdle = idle;
                }
            }
        } catch (Throwable ignored) {}

        // Refresh free internal storage every ~10 metric ticks (~35s)
        if (lastStorageTick == 0 || lastStorageTick % 10 == 0) {
            try {
                StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
                long availBytes = (long) sf.getAvailableBlocks() * (long) sf.getBlockSize();
                float freeGb = Math.max(0f, availBytes / (1024f * 1024f * 1024f));
                clockView.storageFreeGb = freeGb;
                SiteSync.lastStorageFreeGb = freeGb;
            } catch (Throwable ignored) {}
        }
        lastStorageTick++;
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
        IntentFilter nf = new IntentFilter();
        nf.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        nf.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        nf.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        registerReceiver(netReceiver, nf);
        if (sensorManager != null && lightSensor != null) {
            sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_NORMAL);
        }
        handler.post(metricsTick);
        handler.post(syncTick);
        handler.post(modeEvalTick);
        evaluateModesAndBrightness(false);
    }

    @Override
    protected void onPause() {
        sForeground = false;
        handler.removeCallbacks(metricsTick);
        handler.removeCallbacks(syncTick);
        handler.removeCallbacks(modeEvalTick);
        handler.removeCallbacks(brightnessAnimTick);
        brightnessAnimating = false;
        if (soundWake.isRunning()) soundWake.stop();
        try { unregisterReceiver(batteryReceiver); } catch (Exception ignored) {}
        try { unregisterReceiver(netReceiver); } catch (Exception ignored) {}
        if (sensorManager != null) sensorManager.unregisterListener(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(startupOtaCheck);
        handler.removeCallbacks(menuHintFadeTick);
        if (soundWake.isRunning()) soundWake.stop();
        if (wifiLock != null && wifiLock.isHeld()) {
            try { wifiLock.release(); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUI();
    }

    @Override public void onBackPressed() {
        if (alarmsDrawer != null && alarmsDrawer.isOpen()) {
            alarmsDrawer.close();
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_LIGHT) return;
        float lux = Math.max(0f, event.values[0]);
        clockView.lightLux = lux;
        SiteSync.lastLux = lux;
        if (smoothedLux < 0f) smoothedLux = lux;
        else smoothedLux = smoothedLux * 0.78f + lux * 0.22f;

        SharedPreferences p = Prefs.get(this);
        if (p.getBoolean(Prefs.KEY_AUTO_NIGHT_DARK, false)) {
            int thr = p.getInt(Prefs.KEY_NIGHT_LUX_THRESHOLD, 3);
            float exitThr = thr + Math.max(3f, thr * 0.8f);
            boolean wantDark = sensorDarkNight ? (smoothedLux <= exitThr) : (smoothedLux <= thr);
            long nowUp = SystemClock.uptimeMillis();
            if (wantDark != darkCandidate) {
                darkCandidate = wantDark;
                darkStateSinceUp = nowUp;
            } else if (wantDark != sensorDarkNight) {
                long needMs = wantDark ? 3500L : 2500L;
                if (nowUp - darkStateSinceUp >= needMs) {
                    sensorDarkNight = wantDark;
                    evaluateModesAndBrightness(false);
                }
            }
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
