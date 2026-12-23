package ru.afteryester.s660alarm;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 5-tab Pill-Slider Control Menu for Lenovo S660 (960x540, API 19):
 *   0: Главная      — telemetry tiles, night mode, brightness, sleep/lock, reconnect
 *   1: Циферблаты   — sub-tabs: Стили (12, Day/Night preview) | Виджеты (10) | Будильники
 *   2: Будильники   — Apple-style alarms list, repeat schedule, labels, custom ringtones
 *   3: Настройки    — pairing, auto-brightness, schedules, sound wake, boot, OTA
 *   4: Логи         — clean status-coded event log with filters & offline sync
 */
public class SettingsActivity extends Activity {
    public static final String EXTRA_INITIAL_TAB = "initial_tab";
    private static final int REQ_PICK_AUDIO = 4201;

    private static volatile SettingsActivity sActive = null;
    public static boolean isInForeground() { return sActive != null; }
    public static void notifyRemoteConfigUpdated() {
        final SettingsActivity a = sActive;
        if (a != null) {
            a.runOnUiThread(new Runnable() {
                @Override public void run() { a.renderCurrentTab(); }
            });
        }
    }

    private int activeTab = 0;
    private int facesSubTab = 0; // 0: Стили | 1: Виджеты | 2: Будильники
    private boolean previewNightFaces = false;
    private String logFilter = "all"; // all | ok | warn | error
    private String selectedCat = "ALL";
    private final SoundWakeDetector testSoundWake = new SoundWakeDetector();
    private TextView soundTestTv;
    private LinearLayout tabButtonsHost;
    private LinearLayout contentHost;
    private ScrollView contentScroll;
    private TextView otaStatusTv, pairCodeTv, siteStatusTv;
    private Button otaCheckBtn, otaInstallBtn, pairBtn;
    private OtaUpdater.UpdateInfo pendingUpdate;
    private MediaPlayer previewPlayer;
    private String previewRtId = null;

    private final Handler handler = new Handler();
    private boolean pollingPair = false;
    private boolean updatingNightSwitch = false;
    private float swipeDownX = 0f, swipeDownY = 0f;
    private volatile boolean suppressTabSwipe = false;

    // Live telemetry inside SettingsActivity (keeps tiles & heartbeats fresh)
    private volatile int liveBat = SiteSync.lastBat;
    private volatile boolean liveCharging = SiteSync.lastCharging;
    private volatile float liveBatTemp = SiteSync.lastBatTemp;
    private volatile int liveRamFree = SiteSync.lastRamFree;
    private volatile int liveRamTotal = SiteSync.lastRamTotal;
    private volatile String liveWifi = SiteSync.lastWifi;
    private TextView tileBatLbl, tileBatVal, tileRamVal, tileWifiVal, tileSiteVal;

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            parseBatteryIntent(intent);
        }
    };

    private final Runnable metricsTick = new Runnable() {
        @Override public void run() {
            updateLiveMetrics();
            handler.postDelayed(this, 2500L);
        }
    };

    private final Runnable pollPairTick = new Runnable() {
        @Override public void run() {
            if (!pollingPair) return;
            new Thread(new Runnable() {
                @Override public void run() {
                    final boolean ok = SiteSync.pollPairing(SettingsActivity.this);
                    if (ok) {
                        pollingPair = false;
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                toast("Подключено к afteryester.ru!");
                                renderCurrentTab();
                            }
                        });
                    }
                }
            }).start();
            if (pollingPair) handler.postDelayed(this, 2500L);
        }
    };

    private final Runnable liveSyncTick = new Runnable() {
        @Override public void run() {
            updateLiveMetrics();
            new Thread(new Runnable() {
                @Override public void run() {
                    SiteSync.sendHeartbeat(
                            SettingsActivity.this,
                            liveBat, liveCharging, liveBatTemp,
                            liveRamFree, liveRamTotal, liveWifi, SiteSync.lastLux,
                            new SiteSync.OnRemoteConfigListener() {
                                @Override public void onConfigUpdated() {
                                    runOnUiThread(new Runnable() {
                                        @Override public void run() {
                                            applyWindowBrightness();
                                            renderCurrentTab();
                                        }
                                    });
                                }
                                @Override public void onRemoteCommand(final JSONObject cmd) {
                                    final String type = cmd.optString("type", "");
                                    if ("test_alarm".equals(type)) {
                                        runOnUiThread(new Runnable() {
                                            @Override public void run() { SiteSync.handleTestAlarmCommand(SettingsActivity.this, cmd); }
                                        });
                                    } else if ("ota".equals(type)) {
                                        OtaUpdater.checkAndMaybeInstall(getApplicationContext(), true, null);
                                    } else if ("check_ota".equals(type)) {
                                        OtaUpdater.checkForUpdate(getApplicationContext(), new OtaUpdater.Callback() {
                                            @Override public void onStatus(String msg) {}
                                            @Override public void onUpdateAvailable(final OtaUpdater.UpdateInfo info) {
                                                runOnUiThread(new Runnable() {
                                                    @Override public void run() {
                                                        pendingUpdate = info;
                                                        renderCurrentTab();
                                                    }
                                                });
                                            }
                                            @Override public void onDone(boolean updated, String msg) {
                                                runOnUiThread(new Runnable() {
                                                    @Override public void run() { renderCurrentTab(); }
                                                });
                                            }
                                        });
                                    } else if ("screen_off".equals(type)) {
                                        Prefs.get(SettingsActivity.this).edit().putBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, true).commit();
                                        Prefs.markConfigDirty(SettingsActivity.this);
                                        runOnUiThread(new Runnable() { @Override public void run() { finish(); } });
                                    } else if ("screen_on".equals(type) || "unlock".equals(type)) {
                                        Prefs.get(SettingsActivity.this).edit().putBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, false).commit();
                                        Prefs.markConfigDirty(SettingsActivity.this);
                                        PowerHelper.hardwareWakeAndUnlock(SettingsActivity.this);
                                    } else if ("lock".equals(type)) {
                                        PowerHelper.hardwareLockScreen(SettingsActivity.this);
                                    } else if ("reconnect".equals(type)) {
                                        SiteSync.forceResetAndReconnect(getApplicationContext());
                                    }
                                }
                            }
                    );
                    runOnUiThread(new Runnable() {
                        @Override public void run() { updateTelemetryTiles(); }
                    });
                }
            }).start();
            handler.postDelayed(this, 3000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activeTab = Math.max(0, Math.min(4, getIntent().getIntExtra(EXTRA_INITIAL_TAB, 0)));
        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        );
        OtaUpdater.sanitizeStaleStatus(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0A0E17);
        root.setPadding(dp(12), dp(8), dp(12), dp(6));

        // Top pill-slider bar — finger-friendly 44dp+ targets
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        HorizontalScrollView railScroll = new HorizontalScrollView(this);
        railScroll.setHorizontalScrollBarEnabled(false);
        GradientDrawable railBg = new GradientDrawable();
        railBg.setColor(0xFF151C2B);
        railBg.setCornerRadius(999f);
        railBg.setStroke(dp(1), 0xFF2A3854);
        railScroll.setBackground(railBg);
        railScroll.setPadding(dp(4), dp(4), dp(4), dp(4));

        tabButtonsHost = new LinearLayout(this);
        tabButtonsHost.setOrientation(LinearLayout.HORIZONTAL);
        tabButtonsHost.setGravity(Gravity.CENTER_VERTICAL);
        railScroll.addView(tabButtonsHost);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rlp.rightMargin = dp(8);
        topRow.addView(railScroll, rlp);

        LinearLayout closeBtn = new LinearLayout(this);
        closeBtn.setOrientation(LinearLayout.HORIZONTAL);
        closeBtn.setGravity(Gravity.CENTER);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setColor(0xFF1E293B);
        closeBg.setCornerRadius(999f);
        closeBg.setStroke(dp(1), 0xFF334155);
        closeBtn.setBackground(closeBg);
        closeBtn.setPadding(dp(14), 0, dp(16), 0);
        closeBtn.setMinimumHeight(dp(44));
        closeBtn.setClickable(true);
        closeBtn.setFocusable(true);
        closeBtn.addView(new TabIconView(this, 4, 0xFFF8FAFC), new LinearLayout.LayoutParams(dp(17), dp(17)));
        TextView closeTv = labelTv("Часы", 13.5f, 0xFFF8FAFC);
        closeTv.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        LinearLayout.LayoutParams ctlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ctlp.leftMargin = dp(5);
        closeBtn.addView(closeTv, ctlp);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        topRow.addView(closeBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44)));
        root.addView(topRow);

        contentScroll = new ScrollView(this) {
            @Override
            public boolean onInterceptTouchEvent(MotionEvent ev) {
                if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                    suppressTabSwipe = false;
                    swipeDownX = ev.getX();
                    swipeDownY = ev.getY();
                } else if (ev.getAction() == MotionEvent.ACTION_UP && !suppressTabSwipe) {
                    float dx = ev.getX() - swipeDownX;
                    float dy = ev.getY() - swipeDownY;
                    if (Math.abs(dx) > 150f && Math.abs(dx) > Math.abs(dy) * 2.5f) {
                        int next = dx < 0 ? Math.min(4, activeTab + 1) : Math.max(0, activeTab - 1);
                        if (next != activeTab) {
                            activeTab = next;
                            renderCurrentTab();
                            contentScroll.scrollTo(0, 0);
                            return true;
                        }
                    }
                }
                return super.onInterceptTouchEvent(ev);
            }
        };
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        slp.topMargin = 10;
        contentHost = new LinearLayout(this);
        contentHost.setOrientation(LinearLayout.VERTICAL);
        contentHost.setPadding(4, 4, 4, 24);
        contentScroll.addView(contentHost);
        root.addView(contentScroll, slp);

        setContentView(root);
        applyWindowBrightness();
        renderTabBar();
        renderCurrentTab();
    }

    private void applyWindowBrightness() {
        SharedPreferences p = Prefs.get(this);
        boolean night = p.getBoolean(Prefs.KEY_NIGHT_MODE, false);
        float b = night ? 0.18f : Math.max(0.25f, p.getFloat(Prefs.KEY_BRIGHTNESS, 0.72f));
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = b;
        getWindow().setAttributes(lp);
    }

    private void renderTabBar() {
        tabButtonsHost.removeAllViews();
        int alarmCount = 0;
        for (AlarmItem a : Prefs.getAlarms(this)) if (a.enabled) alarmCount++;
        String otaSt = Prefs.get(this).getString(Prefs.KEY_OTA_LAST_STATUS, "");
        String curVer = OtaUpdater.getLocalVersionName(this);
        boolean hasUpd = otaSt != null && otaSt.contains("Доступно v") && !otaSt.contains("Доступно v" + curVer);
        String[] labels = new String[] {
                "Главная",
                "Циферблаты · " + Prefs.getEnabledFaces(this).size(),
                alarmCount > 0 ? "Будильники · " + alarmCount : "Будильники",
                hasUpd ? "Настройки · UPD" : "Настройки",
                "Логи"
        };
        int[] iconTypes = new int[] { 0, 1, 2, 3, 5 };
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean act = (i == activeTab);
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.HORIZONTAL);
            tab.setGravity(Gravity.CENTER);
            GradientDrawable tbg = new GradientDrawable();
            tbg.setColor(act ? 0xFFF8FAFC : 0x00000000);
            tbg.setCornerRadius(999f);
            tab.setBackground(tbg);
            tab.setPadding(dp(14), 0, dp(15), 0);
            tab.setMinimumHeight(dp(40));
            tab.setClickable(true);
            tab.setFocusable(true);

            int iconCol = act ? 0xFF2563EB : 0xFF94A3B8;
            tab.addView(new TabIconView(this, iconTypes[i], iconCol), new LinearLayout.LayoutParams(dp(17), dp(17)));

            TextView tv = labelTv(labels[i], 13.5f, act ? 0xFF0F172A : 0xFFCBD5E1);
            tv.setTypeface(Typeface.create("sans-serif", act ? Typeface.BOLD : Typeface.NORMAL));
            tv.setSingleLine(true);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.leftMargin = dp(6);
            tab.addView(tv, tlp);

            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    activeTab = idx;
                    renderCurrentTab();
                    contentScroll.scrollTo(0, 0);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(40));
            lp.rightMargin = dp(3);
            tabButtonsHost.addView(tab, lp);
        }
    }

    private void renderCurrentTab() {
        tileBatLbl = null; tileBatVal = null; tileRamVal = null; tileWifiVal = null; tileSiteVal = null;
        renderTabBar();
        contentHost.removeAllViews();
        if (activeTab == 0) buildHomeTab();
        else if (activeTab == 1) buildFacesTab();
        else if (activeTab == 2) buildAlarmsTab();
        else if (activeTab == 3) buildSettingsTab();
        else buildLogsTab();
    }

    // ==================== TAB 0: ГЛАВНАЯ ====================
    private void buildHomeTab() {
        final SharedPreferences prefs = Prefs.get(this);

        // Telemetry 4-tile row (live-updated while SettingsActivity is resumed)
        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout batTile = statTile(liveCharging ? "ЗАРЯДКА" : "БАТАРЕЯ", liveBat + "%", 0xFF34D399);
        tileBatLbl = (TextView) batTile.getChildAt(0);
        tileBatVal = (TextView) batTile.getChildAt(1);
        tiles.addView(batTile, tileLp(8));

        LinearLayout ramTile = statTile("ОЗУ СВОБ.", liveRamFree + " МБ", 0xFF60A5FA);
        tileRamVal = (TextView) ramTile.getChildAt(1);
        tiles.addView(ramTile, tileLp(8));

        LinearLayout wifiTile = statTile("WI-FI", liveWifi, 0xFFFBBF24);
        tileWifiVal = (TextView) wifiTile.getChildAt(1);
        tiles.addView(wifiTile, tileLp(8));

        String tok = prefs.getString(Prefs.KEY_SITE_TOKEN, null);
        String st = tok != null ? prefs.getString(Prefs.KEY_SITE_STATUS, "Онлайн") : "Не привязан";
        LinearLayout siteTile = statTile("САЙТ", st, tok != null ? 0xFF38BDF8 : 0xFF94A3B8);
        tileSiteVal = (TextView) siteTile.getChildAt(1);
        tiles.addView(siteTile, tileLp(0));
        contentHost.addView(tiles);

        // Quick Controls card
        LinearLayout card = makeCard();
        card.addView(cardTitle("Быстрое управление"));

        final Switch nightSw = new Switch(this);
        nightSw.setChecked(prefs.getBoolean(Prefs.KEY_NIGHT_MODE, false));
        nightSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                if (updatingNightSwitch) return;
                prefs.edit().putBoolean(Prefs.KEY_NIGHT_MODE, on).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
                applyWindowBrightness();
            }
        });
        card.addView(wrapSwitchRow("Ночной режим", "Тёмно-красный экран для спальни", nightSw));

        final TextView brLbl = labelTv("Яркость экрана: " + Math.round(prefs.getFloat(Prefs.KEY_BRIGHTNESS, 0.72f) * 100) + "%", 14.5f, 0xFFE2E8F0);
        brLbl.setPadding(0, dp(10), 0, dp(4));
        card.addView(brLbl);

        final SeekBar sb = new SeekBar(this);
        sb.setMax(96);
        sb.setProgress(Math.max(0, Math.min(96, Math.round(prefs.getFloat(Prefs.KEY_BRIGHTNESS, 0.72f) * 100) - 4)));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int prog, boolean fromUser) {
                brLbl.setText("Яркость экрана: " + (prog + 4) + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { suppressTabSwipe = true; }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                suppressTabSwipe = false;
                commitBrightnessFromSeek(prefs, seekBar.getProgress(), nightSw);
            }
        });
        card.addView(wrapSeekWithSteppers(sb, 8, new Runnable() {
            @Override public void run() { commitBrightnessFromSeek(prefs, sb.getProgress(), nightSw); }
        }));

        card.addView(sectionSub("Акцентный цвет"));
        card.addView(buildAccentRow(prefs));

        card.addView(sectionSub("Мигание точек"));
        card.addView(buildColonModeRow(prefs));

        contentHost.addView(card, cardLp());

        // Quick Actions card — big 2x3 finger-friendly button grid
        LinearLayout actionsCard = makeCard();
        int curFace = prefs.getInt(Prefs.KEY_FACE, 0);
        String faceName = (curFace >= 0 && curFace < Prefs.FACE_COUNT) ? Prefs.FACE_NAMES[curFace] : "—";
        actionsCard.addView(labelTv("Активный циферблат: " + faceName, 15f, 0xFFF8FAFC));
        actionsCard.addView(labelTv("Будильник: " + AlarmHelper.getCountdownText(this), 14f, 0xFF93C5FD));
        actionsCard.addView(labelTv("OTA: v" + OtaUpdater.getLocalVersionName(this) + " • " + prefs.getString(Prefs.KEY_OTA_LAST_STATUS, "Готово"), 13f, 0xFF94A3B8));

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(12), 0, 0);

        Button facesBtn = pillBtn("Сменить стиль", 0xFF2563EB, 0xFFFFFFFF, 14f);
        facesBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { activeTab = 1; renderCurrentTab(); }
        });
        btnRow.addView(facesBtn, rowBtnLp(dp(8), dp(48)));

        Button alBtn = pillBtn("Будильники", 0xFF1E293B, 0xFFF8FAFC, 14f);
        alBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { activeTab = 2; renderCurrentTab(); }
        });
        btnRow.addView(alBtn, rowBtnLp(dp(8), dp(48)));

        Button testBtn = pillBtn("Тест звонка", 0xFF334155, 0xFFF8FAFC, 14f);
        testBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent ring = new Intent(SettingsActivity.this, AlarmRingActivity.class);
                ring.putExtra("alarm_label", "Тест звонка");
                ring.putExtra("is_test", true);
                startActivity(ring);
            }
        });
        btnRow.addView(testBtn, rowBtnLp(0, dp(48)));
        actionsCard.addView(btnRow);

        // Screen power & reconnect row (bigger 48dp buttons)
        LinearLayout pwrRow = new LinearLayout(this);
        pwrRow.setOrientation(LinearLayout.HORIZONTAL);
        pwrRow.setPadding(0, dp(8), 0, 0);

        Button sleepBtn = pillBtn("Сон экрана", 0xFF1E293B, 0xFFFCA5A5, 13.5f);
        sleepBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.edit().putBoolean(Prefs.KEY_SCREEN_OFF_MANUAL, true).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
                ClockLogger.log(SettingsActivity.this, "screen", "info", "Экран выключен", "Вручную с телефона");
                finish();
            }
        });
        pwrRow.addView(sleepBtn, rowBtnLp(dp(8), dp(48)));

        Button lockBtn = pillBtn("Блокировать", 0xFF1E293B, 0xFFE2E8F0, 13.5f);
        lockBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                PowerHelper.hardwareLockScreen(SettingsActivity.this);
                toast("Блокирую экран...");
            }
        });
        pwrRow.addView(lockBtn, rowBtnLp(dp(8), dp(48)));

        Button recBtn = pillBtn("Переподкл.", 0xFF0EA5E9, 0xFF05131E, 13.5f);
        recBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SiteSync.forceResetAndReconnect(SettingsActivity.this);
                toast("Переподключение запущено");
            }
        });
        pwrRow.addView(recBtn, rowBtnLp(0, dp(48)));
        actionsCard.addView(pwrRow);
        contentHost.addView(actionsCard, cardLp());
    }

    // ==================== TAB 1: ЦИФЕРБЛАТЫ (3 ПОДВКЛАДКИ: СТИЛИ / ВИДЖЕТЫ / БУДИЛЬНИКИ) ====================
    private void buildFacesTab() {
        final SharedPreferences prefs = Prefs.get(this);

        // Sub-tab pill bar inside Циферблаты (42dp touch height)
        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable subBg = new GradientDrawable();
        subBg.setColor(0xFF151C2B);
        subBg.setCornerRadius(999f);
        subBg.setStroke(dp(1), 0xFF28344B);
        subRow.setBackground(subBg);
        subRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        String[] subNames = new String[] { "Стили (" + Prefs.FACE_COUNT + ")", "Виджеты (17)", "Будильники" };
        for (int i = 0; i < subNames.length; i++) {
            final int sIdx = i;
            boolean act = (facesSubTab == i);
            Button sb = pillBtn(subNames[i], act ? 0xFF2563EB : 0x00000000, act ? 0xFFFFFFFF : 0xFFCBD5E1, 13.5f);
            sb.setPadding(dp(12), 0, dp(12), 0);
            sb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    facesSubTab = sIdx;
                    renderCurrentTab();
                }
            });
            subRow.addView(sb, rowBtnLp(i < 2 ? dp(4) : 0, dp(40)));
        }
        contentHost.addView(subRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (facesSubTab == 1) {
            buildWidgetsSubTab(prefs);
            return;
        } else if (facesSubTab == 2) {
            buildQuickAlarmsSubTab();
            return;
        }

        // Sub-tab 0: Стили (22) + Day/Night preview switcher
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, dp(10), 0, dp(8));

        HorizontalScrollView catScroll = new HorizontalScrollView(this);
        catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        String[] cats = new String[]{"ALL", "Премиум", "Эппл", "Гугл", "Минимал", "Ретро", "Приборы"};
        String[] labels = new String[]{"Все", "Премиум", "Эппл", "Гугл", "Минимал", "Ретро", "Приборы"};
        for (int i = 0; i < cats.length; i++) {
            final String cat = cats[i];
            boolean act = cat.equals(selectedCat);
            Button cb = pillBtn(labels[i], act ? 0xFFF8FAFC : 0xFF161D2C, act ? 0xFF0A0E17 : 0xFFCBD5E1, 13f);
            cb.setPadding(dp(14), 0, dp(14), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
            lp.rightMargin = dp(6);
            cb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selectedCat = cat;
                    renderCurrentTab();
                }
            });
            chips.addView(cb, lp);
        }
        catScroll.addView(chips);
        bar.addView(catScroll, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button nightPrevBtn = pillBtn(previewNightFaces ? "Ночь" : "День",
                previewNightFaces ? 0xFF7F1D1D : 0xFF1E293B,
                previewNightFaces ? 0xFFFECACA : 0xFFFDE68A, 13f);
        nightPrevBtn.setPadding(dp(16), 0, dp(16), 0);
        nightPrevBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                previewNightFaces = !previewNightFaces;
                renderCurrentTab();
            }
        });
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
        nlp.leftMargin = dp(8);
        bar.addView(nightPrevBtn, nlp);
        contentHost.addView(bar);

        // 2-column spacious live watchface grid (huge thumb-friendly cards on 960x540 landscape)
        final int activeFace = prefs.getInt(Prefs.KEY_FACE, 0);
        final List<Integer> enabled = Prefs.getEnabledFaces(this);
        LinearLayout row = null;
        int col = 0;
        for (int i = 0; i < Prefs.FACE_COUNT; i++) {
            if (!"ALL".equals(selectedCat) && !Prefs.FACE_CATEGORIES[i].equals(selectedCat)) continue;
            final int id = i;
            if (col % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = dp(12);
                contentHost.addView(row, rlp);
            }
            boolean isActive = (id == activeFace);
            final boolean inCarousel = enabled.contains(id);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF131926);
            bg.setCornerRadius(dp(14));
            bg.setStroke(isActive ? dp(2) : dp(1), isActive ? 0xFF38BDF8 : 0xFF263147);
            card.setBackground(bg);
            card.setPadding(dp(10), dp(10), dp(10), dp(10));

            ClockCanvasView thumb = new ClockCanvasView(this);
            thumb.isStoreThumb = true;
            thumb.forcedFaceId = id;
            thumb.forcedNightPreview = previewNightFaces;
            thumb.otaBadge = "v" + OtaUpdater.getLocalVersionName(this);
            thumb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    applyFaceAndClose(prefs, id);
                }
            });
            card.addView(thumb, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(112)));

            TextView name = labelTv(Prefs.FACE_NAMES[id], 15f, 0xFFF1F5F9);
            name.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            name.setPadding(dp(4), dp(8), dp(4), dp(6));
            card.addView(name);

            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            Button applyBtn = pillBtn(isActive ? "Активен" : "Выбрать",
                    isActive ? 0xFFF8FAFC : 0xFF2563EB, isActive ? 0xFF0A0E17 : 0xFFFFFFFF, 13.5f);
            applyBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    applyFaceAndClose(prefs, id);
                }
            });
            btns.addView(applyBtn, new LinearLayout.LayoutParams(0, dp(44), 1.15f));

            Button toggleBtn = pillBtn(inCarousel ? "В ленте" : "+ В ленту",
                    0xFF1F2A3E, inCarousel ? 0xFF34D399 : 0xFFCBD5E1, 13f);
            if (inCarousel) {
                GradientDrawable tbBg = (GradientDrawable) toggleBtn.getBackground();
                tbBg.setStroke(dp(1), 0xFF34D399);
            }
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(44), 0.95f);
            tlp.leftMargin = dp(8);
            toggleBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    List<Integer> cur = Prefs.getEnabledFaces(SettingsActivity.this);
                    if (cur.contains(id)) {
                        if (cur.size() > 1) cur.remove(Integer.valueOf(id));
                    } else {
                        cur.add(id);
                    }
                    Prefs.setEnabledFaces(SettingsActivity.this, cur);
                    Prefs.markConfigDirty(SettingsActivity.this);
                    renderCurrentTab();
                }
            });
            btns.addView(toggleBtn, tlp);
            card.addView(btns);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            clp.rightMargin = (col % 2 == 0) ? dp(10) : 0;
            row.addView(card, clp);
            col++;
        }
        if (row != null && col % 2 != 0) {
            row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        }
    }

    private void applyFaceAndClose(SharedPreferences prefs, int id) {
        prefs.edit().putInt(Prefs.KEY_FACE, id).putBoolean(Prefs.KEY_NIGHT_MODE, previewNightFaces).commit();
        List<Integer> cur = Prefs.getEnabledFaces(SettingsActivity.this);
        if (!cur.contains(id)) {
            cur.add(id);
            Prefs.setEnabledFaces(SettingsActivity.this, cur);
        }
        Prefs.markConfigDirty(SettingsActivity.this);
        ClockLogger.log(SettingsActivity.this, "config", "ok", "Сменён циферблат", Prefs.FACE_NAMES[id]);
        toast("Установлен: " + Prefs.FACE_NAMES[id]);
        finish();
    }

    private void buildWidgetsSubTab(final SharedPreferences prefs) {
        LinearLayout wCard = makeCard();
        wCard.addView(cardTitle("Виджеты на циферблатах"));
        wCard.addView(sectionSub("Мигание точек"));
        wCard.addView(buildColonModeRow(prefs));
        wCard.addView(sectionSub("Нажмите на плитку, чтобы включить или выключить"));

        String[] wLabels = new String[] {
                "Секунды", "Погода (регион)", "Батарея", "ОЗУ (МБ)",
                "ОЗУ (%)", "Процессор (ЦП)", "Память (ПЗУ)", "Wi-Fi",
                "Сигнал (дБм)", "Будильник", "Свет (лк)", "Версия / OTA",
                "Темп. батареи", "Прогресс дня", "Прогресс года", "Фаза луны",
                "Аптайм", "Статус ночи"
        };
        String[] wKeys = new String[] {
                Prefs.KEY_SHOW_SECONDS, Prefs.KEY_W_WEATHER, Prefs.KEY_W_BATTERY, Prefs.KEY_W_RAM,
                Prefs.KEY_W_RAM_PCT, Prefs.KEY_W_CPU, Prefs.KEY_W_STORAGE, Prefs.KEY_W_WIFI,
                Prefs.KEY_W_SIGNAL_DBM, Prefs.KEY_W_ALARM, Prefs.KEY_W_LIGHT, Prefs.KEY_W_OTA,
                Prefs.KEY_W_TEMP, Prefs.KEY_W_DAYPROG, Prefs.KEY_W_YEARPROG, Prefs.KEY_W_MOON,
                Prefs.KEY_W_UPTIME, Prefs.KEY_W_NIGHT
        };
        boolean[] wDefs = new boolean[] {
                true, true, true, true,
                false, false, false, true,
                false, true, false, true,
                false, false, false, true,
                false, true
        };
        LinearLayout row = null;
        for (int i = 0; i < wKeys.length; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = dp(8);
                wCard.addView(row, rlp);
            }
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(48), 1f);
            tlp.rightMargin = (i % 2 == 0) ? dp(8) : 0;
            row.addView(widgetToggleTile(prefs, wLabels[i], wKeys[i], wDefs[i]), tlp);
        }
        if (row != null && wKeys.length % 2 != 0) {
            row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        }

        wCard.addView(sectionSub("Регион погоды"));
        String curCity = prefs.getString(Prefs.KEY_WEATHER_CITY, "Барнаул");
        boolean hasWx = prefs.getBoolean(Prefs.KEY_WEATHER_HAS, false);
        String wxLbl = hasWx
                ? (curCity + "  ·  " + (Math.round(prefs.getFloat(Prefs.KEY_WEATHER_TEMP_C, 0f)) > 0 ? "+" : "")
                        + Math.round(prefs.getFloat(Prefs.KEY_WEATHER_TEMP_C, 0f)) + "°C  ("
                        + prefs.getString(Prefs.KEY_WEATHER_LABEL, "—") + ")")
                : (curCity + "  ·  ожидание данных");
        Button cityBtn = pillBtn(wxLbl, 0xFF1E293B, 0xFFF8FAFC, 14f);
        cityBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle("Выберите город для погоды")
                        .setItems(Prefs.WEATHER_PRESET_NAMES, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                prefs.edit()
                                        .putString(Prefs.KEY_WEATHER_CITY, Prefs.WEATHER_PRESET_NAMES[which])
                                        .putFloat(Prefs.KEY_WEATHER_LAT, (float) Prefs.WEATHER_PRESET_LATS[which])
                                        .putFloat(Prefs.KEY_WEATHER_LON, (float) Prefs.WEATHER_PRESET_LONS[which])
                                        .putBoolean(Prefs.KEY_WEATHER_HAS, false)
                                        .putBoolean(Prefs.KEY_W_WEATHER, true)
                                        .commit();
                                Prefs.markConfigDirty(SettingsActivity.this);
                                toast("Город: " + Prefs.WEATHER_PRESET_NAMES[which]);
                                renderCurrentTab();
                            }
                        }).show();
            }
        });
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        wCard.addView(cityBtn, cblp);

        wCard.addView(sectionSub("Цвет акцента"));
        wCard.addView(buildAccentRow(prefs));
        contentHost.addView(wCard, cardLp());
    }

    private void buildQuickAlarmsSubTab() {
        final List<AlarmItem> alarms = Prefs.getAlarms(this);
        LinearLayout card = makeCard();
        LinearLayout hr = new LinearLayout(this);
        hr.setOrientation(LinearLayout.HORIZONTAL);
        hr.setGravity(Gravity.CENTER_VERTICAL);
        hr.addView(cardTitle("Будильники на циферблатах"), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button addBtn = pillBtn("+ Добавить", 0xFF2563EB, 0xFFFFFFFF, 12.5f);
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAlarmEditorDialog(null); }
        });
        hr.addView(addBtn);
        card.addView(hr);

        card.addView(labelTv("Ближайший: " + AlarmHelper.getCountdownText(this), 13f, 0xFF93C5FD));
        if (alarms.isEmpty()) {
            card.addView(labelTv("Будильников нет — добавьте первый.", 13.5f, 0xFF94A3B8));
        } else {
            for (final AlarmItem a : alarms) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(a.enabled ? 0xFF192234 : 0xFF111622);
                bg.setCornerRadius(14f);
                bg.setStroke(1, a.enabled ? 0xFF334466 : 0xFF1E293B);
                row.setBackground(bg);
                row.setPadding(14, 9, 12, 9);
                LinearLayout info = new LinearLayout(this);
                info.setOrientation(LinearLayout.VERTICAL);
                info.addView(labelTv(a.getTimeString() + "  ·  " + a.label, 18f, a.enabled ? 0xFFF8FAFC : 0xFF64748B));
                info.addView(labelTv(a.getDaysSummary() + " · " + Prefs.getRingtoneDisplayName(this, a.ringtoneId), 12f, 0xFF94A3B8));
                info.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { showAlarmEditorDialog(a); }
                });
                row.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                Switch sw = new Switch(this);
                sw.setChecked(a.enabled);
                sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        a.enabled = on;
                        Prefs.setAlarmsInternal(SettingsActivity.this, alarms);
                        AlarmHelper.scheduleAlarm(SettingsActivity.this);
                        Prefs.markConfigDirty(SettingsActivity.this);
                        ClockLogger.log(SettingsActivity.this, "alarm", "info",
                                on ? "Будильник включён" : "Будильник выключен", a.getTimeString() + " " + a.label);
                        handler.postDelayed(new Runnable() {
                            @Override public void run() { if (sActive == SettingsActivity.this) renderCurrentTab(); }
                        }, 180L);
                    }
                });
                row.addView(sw);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = 8;
                card.addView(row, rlp);
            }
        }
        Button fullBtn = pillBtn("Открыть все настройки будильников и рингтоны", 0xFF1E293B, 0xFFE2E8F0, 12.5f);
        fullBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { activeTab = 2; renderCurrentTab(); }
        });
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        flp.topMargin = 12;
        card.addView(fullBtn, flp);
        contentHost.addView(card, cardLp());
    }

    // ==================== TAB 2: БУДИЛЬНИКИ И СВОИ ЗВОНКИ ====================
    private void buildAlarmsTab() {
        final List<AlarmItem> alarms = Prefs.getAlarms(this);

        LinearLayout headerCard = makeCard();
        LinearLayout hr = new LinearLayout(this);
        hr.setOrientation(LinearLayout.HORIZONTAL);
        hr.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = cardTitle("Будильники (" + alarms.size() + ")");
        hr.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button addBtn = pillBtn("+ Добавить", 0xFF2563EB, 0xFFFFFFFF, 13f);
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAlarmEditorDialog(null); }
        });
        hr.addView(addBtn);
        headerCard.addView(hr);

        if (alarms.isEmpty()) {
            headerCard.addView(labelTv("Нет будильников. Нажмите «+ Добавить».", 14f, 0xFF94A3B8));
        } else {
            for (final AlarmItem a : alarms) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(a.enabled ? 0xFF192234 : 0xFF111622);
                bg.setCornerRadius(14f);
                bg.setStroke(1, a.enabled ? 0xFF334466 : 0xFF1E293B);
                row.setBackground(bg);
                row.setPadding(16, 10, 14, 10);

                LinearLayout info = new LinearLayout(this);
                info.setOrientation(LinearLayout.VERTICAL);
                TextView timeTv = labelTv(a.getTimeString(), 28f, a.enabled ? 0xFFF8FAFC : 0xFF64748B);
                timeTv.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
                info.addView(timeTv);
                info.addView(labelTv(a.label + " · " + a.getDaysSummary(), 13f, a.enabled ? 0xFFCBD5E1 : 0xFF64748B));
                info.addView(labelTv("Мелодия: " + Prefs.getRingtoneDisplayName(this, a.ringtoneId)
                        + (a.sunrise ? " • Рассвет" : "")
                        + (a.vibrate ? " • Вибро" : "")
                        + " • +" + a.snoozeMin + "м", 11.5f, 0xFF60A5FA));
                info.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { showAlarmEditorDialog(a); }
                });
                row.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                Button ringBtn = pillBtn("Тест", 0xFF243047, 0xFFF8FAFC, 13.5f);
                ringBtn.setPadding(dp(16), 0, dp(16), 0);
                ringBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Intent ring = new Intent(SettingsActivity.this, AlarmRingActivity.class);
                        ring.putExtra("alarm_label", a.label);
                        ring.putExtra("alarm_ringtone_id", a.ringtoneId);
                        ring.putExtra("alarm_sunrise", a.sunrise);
                        ring.putExtra("alarm_vibrate", a.vibrate);
                        ring.putExtra("alarm_snooze_min", a.snoozeMin);
                        ring.putExtra("is_test", true);
                        startActivity(ring);
                    }
                });
                LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, dp(42));
                rblp.rightMargin = dp(14);
                row.addView(ringBtn, rblp);

                Switch sw = new Switch(this);
                sw.setChecked(a.enabled);
                sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                        a.enabled = on;
                        Prefs.setAlarmsInternal(SettingsActivity.this, alarms);
                        AlarmHelper.scheduleAlarm(SettingsActivity.this);
                        Prefs.markConfigDirty(SettingsActivity.this);
                        handler.postDelayed(new Runnable() {
                            @Override public void run() { if (sActive == SettingsActivity.this) renderCurrentTab(); }
                        }, 180L);
                    }
                });
                row.addView(sw);

                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rowLp.topMargin = 8;
                headerCard.addView(row, rowLp);
            }
        }
        contentHost.addView(headerCard, cardLp());

        // Custom ringtones section
        LinearLayout rtCard = makeCard();
        LinearLayout rhr = new LinearLayout(this);
        rhr.setOrientation(LinearLayout.HORIZONTAL);
        rhr.setGravity(Gravity.CENTER_VERTICAL);
        rhr.addView(cardTitle("Свои звонки"), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button uploadBtn = pillBtn("+ Загрузить с телефона", 0xFF0EA5E9, 0xFF05131E, 12.5f);
        uploadBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickLocalAudioFile(); }
        });
        rhr.addView(uploadBtn);
        rtCard.addView(rhr);

        JSONArray rts = Prefs.getRingtonesJson(this);
        if (rts.length() == 0) {
            rtCard.addView(labelTv("Загрузите MP3/WAV/OGG на сайте afteryester.ru/services/clock или нажмите кнопку выше.", 12.5f, 0xFF94A3B8));
        } else {
            for (int i = 0; i < rts.length(); i++) {
                JSONObject j = rts.optJSONObject(i);
                if (j == null) continue;
                final String rtId = j.optString("id");
                final String rtName = j.optString("name", rtId);
                final File local = SiteSync.findLocalRingtoneFile(this, rtId);
                boolean playing = rtId.equals(previewRtId);

                LinearLayout rRow = new LinearLayout(this);
                rRow.setOrientation(LinearLayout.HORIZONTAL);
                rRow.setGravity(Gravity.CENTER_VERTICAL);
                rRow.setPadding(0, 6, 0, 6);
                rRow.addView(labelTv(rtName + (local != null ? "  • ОК" : "  (загрузка...)"), 13.5f,
                        local != null ? 0xFFE2E8F0 : 0xFF94A3B8), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                Button playBtn = pillBtn(playing ? "Стоп" : "Слушать", 0xFF1E293B, 0xFFF8FAFC, 12f);
                playBtn.setEnabled(local != null);
                playBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { togglePreview(rtId, local); }
                });
                rRow.addView(playBtn);

                Button delBtn = pillBtn("×", 0xFF3F1D24, 0xFFFCA5A5, 14f);
                LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                delLp.leftMargin = 8;
                delBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { confirmDeleteRingtone(rtId, rtName); }
                });
                rRow.addView(delBtn, delLp);
                rtCard.addView(rRow);
            }
        }
        contentHost.addView(rtCard, cardLp());
    }

    private void showAlarmEditorDialog(final AlarmItem existing) {
        final AlarmItem item = existing != null ? AlarmItem.fromJson(existing.toJson()) : new AlarmItem();
        if (existing == null) {
            item.enabled = true;
            for (int d = 1; d <= 5; d++) item.days.add(d);
        }

        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(24, 14, 24, 14);
        sv.addView(body);

        final Button timeBtn = pillBtn(item.getTimeString() + "  (изменить время)", 0xFF2563EB, 0xFFFFFFFF, 18f);
        timeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new TimePickerDialog(SettingsActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker view, int h, int m) {
                        item.hour = h; item.minute = m;
                        timeBtn.setText(item.getTimeString() + "  (изменить время)");
                    }
                }, item.hour, item.minute, true).show();
            }
        });
        body.addView(timeBtn);

        final EditText labelEt = new EditText(this);
        labelEt.setHint("Название (например: Работа)");
        labelEt.setText(item.label);
        labelEt.setTextColor(Color.WHITE);
        labelEt.setHintTextColor(0xFF64748B);
        body.addView(labelEt);

        body.addView(sectionSub("Дни повтора"));
        final String[] dn = new String[]{"Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"};
        final Button[] dayBtns = new Button[7];
        LinearLayout daysRow = new LinearLayout(this);
        daysRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 7; i++) {
            final int d = i + 1;
            final Button db = pillBtn(dn[i], item.days.contains(d) ? 0xFF2563EB : 0xFF1E293B, 0xFFFFFFFF, 13f);
            dayBtns[i] = db;
            db.setPadding(dp(4), 0, dp(4), 0);
            db.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (item.days.contains(d)) item.days.remove(Integer.valueOf(d));
                    else item.days.add(d);
                    Collections.sort(item.days);
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(item.days.contains(d) ? 0xFF2563EB : 0xFF1E293B);
                    bg.setCornerRadius(999f);
                    db.setBackground(bg);
                }
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, dp(42), 1f);
            dlp.rightMargin = (i < 6) ? dp(4) : 0;
            daysRow.addView(db, dlp);
        }
        body.addView(daysRow);

        // Quick repeat presets (matching Website!)
        LinearLayout presetsRow = new LinearLayout(this);
        presetsRow.setOrientation(LinearLayout.HORIZONTAL);
        presetsRow.setPadding(0, 6, 0, 0);
        final String[] pNames = new String[]{"Будни", "Выходные", "Каждый день", "Один раз"};
        final int[][] pDays = new int[][]{{1,2,3,4,5}, {6,7}, {1,2,3,4,5,6,7}, {}};
        for (int i = 0; i < pNames.length; i++) {
            final int[] set = pDays[i];
            Button pb = pillBtn(pNames[i], 0xFF151C2B, 0xFFCBD5E1, 11f);
            pb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    item.days.clear();
                    for (int d : set) item.days.add(d);
                    for (int k = 0; k < 7; k++) {
                        GradientDrawable bg = new GradientDrawable();
                        bg.setColor(item.days.contains(k + 1) ? 0xFF2563EB : 0xFF1E293B);
                        bg.setCornerRadius(999f);
                        dayBtns[k].setBackground(bg);
                    }
                }
            });
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            plp.rightMargin = (i < pNames.length - 1) ? 5 : 0;
            presetsRow.addView(pb, plp);
        }
        body.addView(presetsRow);

        // Ringtone picker button
        final Button rtBtn = pillBtn("Мелодия: " + Prefs.getRingtoneDisplayName(this, item.ringtoneId), 0xFF1E293B, 0xFFF8FAFC, 13f);
        rtBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                JSONArray rts = Prefs.getRingtonesJson(SettingsActivity.this);
                final List<String> ids = new ArrayList<String>();
                final List<String> names = new ArrayList<String>();
                ids.add("default"); names.add("Стандартный сигнал Android");
                for (int i = 0; i < rts.length(); i++) {
                    JSONObject j = rts.optJSONObject(i);
                    if (j != null) {
                        ids.add(j.optString("id"));
                        names.add(j.optString("name", j.optString("id")));
                    }
                }
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle("Выберите мелодию")
                        .setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                item.ringtoneId = ids.get(which);
                                rtBtn.setText("Мелодия: " + names.get(which));
                            }
                        }).show();
            }
        });
        LinearLayout.LayoutParams rtlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rtlp.topMargin = 10;
        body.addView(rtBtn, rtlp);

        // Snooze duration selector (matching Website!)
        final int[] snoozeOpts = new int[]{1, 3, 5, 9, 10, 15, 20, 30};
        final Button snBtn = pillBtn("Повтор (Snooze): " + item.snoozeMin + " мин", 0xFF1E293B, 0xFFF8FAFC, 13f);
        snBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String[] lbls = new String[snoozeOpts.length];
                for (int i = 0; i < snoozeOpts.length; i++) lbls[i] = snoozeOpts[i] + " мин";
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle("Интервал повтора")
                        .setItems(lbls, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                item.snoozeMin = snoozeOpts[which];
                                snBtn.setText("Повтор (Snooze): " + item.snoozeMin + " мин");
                            }
                        }).show();
            }
        });
        LinearLayout.LayoutParams snlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        snlp.topMargin = 8;
        body.addView(snBtn, snlp);

        final CheckBox sunriseCb = new CheckBox(this);
        sunriseCb.setText("Плавный рассвет (рост яркости и громкости)");
        sunriseCb.setTextColor(Color.WHITE);
        sunriseCb.setChecked(item.sunrise);
        body.addView(sunriseCb);

        final CheckBox vibCb = new CheckBox(this);
        vibCb.setText("Вибрация");
        vibCb.setTextColor(Color.WHITE);
        vibCb.setChecked(item.vibrate);
        body.addView(vibCb);

        AlertDialog.Builder ab = new AlertDialog.Builder(this)
                .setTitle(existing != null ? "Изменить будильник" : "Новый будильник")
                .setView(sv)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        String lbl = labelEt.getText().toString().trim();
                        item.label = lbl.length() > 0 ? lbl : "Будильник";
                        item.sunrise = sunriseCb.isChecked();
                        item.vibrate = vibCb.isChecked();
                        item.enabled = (existing == null) ? true : existing.enabled;

                        List<AlarmItem> list = Prefs.getAlarms(SettingsActivity.this);
                        if (existing != null) {
                            for (int i = 0; i < list.size(); i++) {
                                if (existing.id.equals(list.get(i).id)) {
                                    list.set(i, item);
                                    break;
                                }
                            }
                        } else {
                            list.add(item);
                        }
                        Prefs.setAlarmsInternal(SettingsActivity.this, list);
                        AlarmHelper.scheduleAlarm(SettingsActivity.this);
                        Prefs.markConfigDirty(SettingsActivity.this);
                        toast("Будильник сохранён");
                        renderCurrentTab();
                    }
                })
                .setNegativeButton("Отмена", null);

        if (existing != null) {
            ab.setNeutralButton("Удалить", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface dialog, int which) {
                    List<AlarmItem> list = Prefs.getAlarms(SettingsActivity.this);
                    for (int i = list.size() - 1; i >= 0; i--) {
                        if (existing.id.equals(list.get(i).id)) list.remove(i);
                    }
                    Prefs.setAlarmsInternal(SettingsActivity.this, list);
                    AlarmHelper.scheduleAlarm(SettingsActivity.this);
                    Prefs.markConfigDirty(SettingsActivity.this);
                    toast("Удалено");
                    renderCurrentTab();
                }
            });
        }
        ab.show();
    }

    // ==================== TAB 3: НАСТРОЙКИ, АВТОЗАПУСК, OTA, ТЕСТЫ ====================
    private void buildSettingsTab() {
        final SharedPreferences prefs = Prefs.get(this);

        // Site pairing card
        LinearLayout pairCard = makeCard();
        pairCard.addView(cardTitle("Связь с afteryester.ru"));
        String curTok = prefs.getString(Prefs.KEY_SITE_TOKEN, null);
        siteStatusTv = labelTv("Статус: " + (curTok != null ? "Подключено (" + prefs.getString(Prefs.KEY_SITE_STATUS, "Онлайн") + ")" : "Не привязано"),
                14f, curTok != null ? 0xFF34D399 : 0xFFCBD5E1);
        pairCard.addView(siteStatusTv);
        pairCodeTv = labelTv("", 30f, 0xFF38BDF8);
        pairCodeTv.setVisibility(View.GONE);
        pairCard.addView(pairCodeTv);

        pairBtn = pillBtn(curTok != null ? "Переподключить по коду" : "Подключить сайт (код)", 0xFF38BDF8, 0xFF07131E, 13f);
        pairBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { requestPairCode(); }
        });
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pblp.topMargin = 8;
        pairCard.addView(pairBtn, pblp);
        contentHost.addView(pairCard, cardLp());

        // Smart Display, Auto-Brightness, Schedules & Sound Wake card
        LinearLayout smartCard = makeCard();
        smartCard.addView(cardTitle("Умный экран, ночь и звук"));

        final Switch connOvSw = makeSwitch("Иконка потери Wi-Fi / связи поверх часов", prefs.getBoolean(Prefs.KEY_SHOW_CONN_OVERLAY, true));
        connOvSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_SHOW_CONN_OVERLAY, on).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        smartCard.addView(connOvSw);

        final Switch autoBrSw = makeSwitch("Автояркость по датчику освещённости", prefs.getBoolean(Prefs.KEY_AUTO_BRIGHTNESS, false));
        autoBrSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_AUTO_BRIGHTNESS, on).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        smartCard.addView(autoBrSw);

        final Switch autoDarkSw = makeSwitch("Плавный ночной режим в полной темноте", prefs.getBoolean(Prefs.KEY_AUTO_NIGHT_DARK, false));
        autoDarkSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_AUTO_NIGHT_DARK, on).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        smartCard.addView(autoDarkSw);

        final TextView luxThrLbl = labelTv("Порог темноты: " + prefs.getInt(Prefs.KEY_NIGHT_LUX_THRESHOLD, 3) + " лк", 14f, 0xFFE2E8F0);
        luxThrLbl.setPadding(0, dp(8), 0, dp(2));
        smartCard.addView(luxThrLbl);
        final SeekBar luxSb = new SeekBar(this);
        luxSb.setMax(40);
        luxSb.setProgress(Math.max(0, Math.min(40, prefs.getInt(Prefs.KEY_NIGHT_LUX_THRESHOLD, 3))));
        luxSb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int prog, boolean fromUser) {
                luxThrLbl.setText("Порог темноты: " + prog + " лк");
            }
            @Override public void onStartTrackingTouch(SeekBar s) { suppressTabSwipe = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                suppressTabSwipe = false;
                prefs.edit().putInt(Prefs.KEY_NIGHT_LUX_THRESHOLD, s.getProgress()).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        smartCard.addView(wrapSeekWithSteppers(luxSb, 2, new Runnable() {
            @Override public void run() {
                prefs.edit().putInt(Prefs.KEY_NIGHT_LUX_THRESHOLD, luxSb.getProgress()).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        }));

        // Night mode schedule
        final Switch nightSchedSw = makeSwitch("Ночной режим по расписанию", prefs.getBoolean(Prefs.KEY_NIGHT_SCHEDULE_ENABLED, false));
        nightSchedSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_NIGHT_SCHEDULE_ENABLED, on).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        smartCard.addView(nightSchedSw);
        smartCard.addView(buildWindowRow(prefs, Prefs.KEY_NIGHT_START, "23:00", Prefs.KEY_NIGHT_END, "07:00", "Ночь"));

        // Screen off schedule
        final Switch offSchedSw = makeSwitch("Выключать экран по расписанию", prefs.getBoolean(Prefs.KEY_SCREEN_OFF_SCHEDULE_ENABLED, false));
        offSchedSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_SCREEN_OFF_SCHEDULE_ENABLED, on).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        smartCard.addView(offSchedSw);
        smartCard.addView(buildWindowRow(prefs, Prefs.KEY_SCREEN_OFF_START, "01:00", Prefs.KEY_SCREEN_OFF_END, "06:30", "Сон"));

        // Sound wake section
        smartCard.addView(sectionSub("Пробуждение экрана по звуку (щелчок / хлопок)"));
        final Switch swWake = makeSwitch("Зажигать экран по звуку во сне", prefs.getBoolean(Prefs.KEY_SOUND_WAKE_ENABLED, false));
        swWake.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_SOUND_WAKE_ENABLED, on).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        smartCard.addView(swWake);

        LinearLayout wakeModeRow = new LinearLayout(this);
        wakeModeRow.setOrientation(LinearLayout.HORIZONTAL);
        String curWakeMode = Prefs.getSoundWakeMode(this);
        String[][] wModes = new String[][] {
                {"snap", "Щелчок"},
                {"clap", "2 хлопка"},
                {"any", "Любой громкий"}
        };
        for (int i = 0; i < wModes.length; i++) {
            final String wm = wModes[i][0];
            boolean act = wm.equals(curWakeMode);
            Button mb = pillBtn(wModes[i][1], act ? 0xFFF8FAFC : 0xFF1E293B, act ? 0xFF0A0E17 : 0xFFCBD5E1, 12f);
            mb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putString(Prefs.KEY_SOUND_WAKE_MODE, wm).commit();
                    Prefs.markConfigDirty(SettingsActivity.this);
                    renderCurrentTab();
                }
            });
            wakeModeRow.addView(mb, rowBtnLp(i < 2 ? 6 : 0));
        }
        smartCard.addView(wakeModeRow);

        final TextView sensLbl = labelTv("Чувствительность звука: " + prefs.getInt(Prefs.KEY_SOUND_WAKE_SENS, 65) + "%", 14f, 0xFFE2E8F0);
        sensLbl.setPadding(0, dp(10), 0, dp(2));
        smartCard.addView(sensLbl);
        final SeekBar sensSb = new SeekBar(this);
        sensSb.setMax(99);
        sensSb.setProgress(Math.max(0, Math.min(99, prefs.getInt(Prefs.KEY_SOUND_WAKE_SENS, 65) - 1)));
        sensSb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int prog, boolean fromUser) {
                sensLbl.setText("Чувствительность звука: " + (prog + 1) + "%");
                testSoundWake.updateParams(Prefs.getSoundWakeMode(SettingsActivity.this), prog + 1, true);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { suppressTabSwipe = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                suppressTabSwipe = false;
                prefs.edit().putInt(Prefs.KEY_SOUND_WAKE_SENS, s.getProgress() + 1).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        smartCard.addView(wrapSeekWithSteppers(sensSb, 5, new Runnable() {
            @Override public void run() {
                prefs.edit().putInt(Prefs.KEY_SOUND_WAKE_SENS, sensSb.getProgress() + 1).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        }));

        LinearLayout testWakeRow = new LinearLayout(this);
        testWakeRow.setOrientation(LinearLayout.HORIZONTAL);
        testWakeRow.setGravity(Gravity.CENTER_VERTICAL);
        testWakeRow.setPadding(0, 8, 0, 0);
        final Button testWakeBtn = pillBtn(testSoundWake.isRunning() ? "Стоп тест" : "Тест микрофона", 0xFF0EA5E9, 0xFF05131E, 12.5f);
        soundTestTv = labelTv("Нажмите тест и щёлкните пальцами", 12.5f, 0xFF94A3B8);
        testWakeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (testSoundWake.isRunning()) {
                    testSoundWake.stop();
                    testWakeBtn.setText("Тест микрофона");
                    if (soundTestTv != null) soundTestTv.setText("Остановлено");
                } else {
                    testSoundWake.updateParams(Prefs.getSoundWakeMode(SettingsActivity.this),
                            prefs.getInt(Prefs.KEY_SOUND_WAKE_SENS, 65), true);
                    testWakeBtn.setText("Стоп тест");
                    testSoundWake.start(SettingsActivity.this, new SoundWakeDetector.Listener() {
                        @Override public void onTriggered(final String mode, final int peak) {
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    if (soundTestTv != null) {
                                        soundTestTv.setTextColor(0xFF34D399);
                                        soundTestTv.setText("СРАБОТАЛО! (" + mode + ", пик " + peak + "%)");
                                    }
                                }
                            });
                        }
                        @Override public void onLevelSample(final int pct, final float crest) {
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    if (soundTestTv != null && !soundTestTv.getText().toString().startsWith("СРАБОТАЛО")) {
                                        soundTestTv.setTextColor(0xFF93C5FD);
                                        soundTestTv.setText("Пик: " + pct + "% · резкость: " + String.format("%.1f", crest));
                                    }
                                }
                            });
                        }
                    });
                }
            }
        });
        testWakeRow.addView(testWakeBtn);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        stlp.leftMargin = 10;
        testWakeRow.addView(soundTestTv, stlp);
        smartCard.addView(testWakeRow);
        contentHost.addView(smartCard, cardLp());

        // Auto-start & OTA card
        LinearLayout otaCard = makeCard();
        otaCard.addView(cardTitle("Автозапуск и обновления (GitHub TLS 1.3)"));
        otaCard.addView(labelTv("Версия: v" + OtaUpdater.getLocalVersionName(this) + " (build " + OtaUpdater.getLocalVersionCode(this) + ") • ID: " + Prefs.getDeviceId(this), 13f, 0xFF94A3B8));

        final Switch bootSw = makeSwitch("Автозапуск при перезагрузке телефона", prefs.getBoolean(Prefs.KEY_AUTO_START_BOOT, true));
        bootSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_AUTO_START_BOOT, on).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        otaCard.addView(bootSw);

        final Switch chkSw = makeSwitch("Автопоиск обновлений", Prefs.isOtaAutoCheck(this));
        chkSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_OTA_AUTO_CHECK, on).putBoolean(Prefs.KEY_OTA_AUTO, on).commit();
                AlarmHelper.scheduleOtaCheck(SettingsActivity.this);
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        otaCard.addView(chkSw);

        final Switch updSw = makeSwitch("Автообновление (тихая установка APK)", Prefs.isOtaAutoUpdate(this));
        updSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_OTA_AUTO_UPDATE, on).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        otaCard.addView(updSw);

        otaCard.addView(sectionSub("Интервал автопоиска"));
        LinearLayout ivRow = new LinearLayout(this);
        ivRow.setOrientation(LinearLayout.HORIZONTAL);
        int curIv = prefs.getInt(Prefs.KEY_OTA_INTERVAL_HOURS, 6);
        int[] ivs = new int[]{1, 3, 6, 12, 24};
        for (int i = 0; i < ivs.length; i++) {
            final int h = ivs[i];
            boolean act = (h == curIv);
            Button ib = pillBtn(h + "ч", act ? 0xFFF8FAFC : 0xFF1E293B, act ? 0xFF0A0E17 : 0xFFCBD5E1, 12f);
            ib.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt(Prefs.KEY_OTA_INTERVAL_HOURS, h).commit();
                    AlarmHelper.scheduleOtaCheck(SettingsActivity.this);
                    Prefs.markConfigDirty(SettingsActivity.this);
                    renderCurrentTab();
                }
            });
            ivRow.addView(ib, rowBtnLp(i < ivs.length - 1 ? 6 : 0));
        }
        otaCard.addView(ivRow);

        otaStatusTv = labelTv("Статус: " + prefs.getString(Prefs.KEY_OTA_LAST_STATUS, "Готово к проверке"), 13.5f, 0xFF93C5FD);
        otaStatusTv.setPadding(0, 10, 0, 8);
        otaCard.addView(otaStatusTv);

        LinearLayout otaBtns = new LinearLayout(this);
        otaBtns.setOrientation(LinearLayout.HORIZONTAL);
        otaCheckBtn = pillBtn("Проверить сейчас", 0xFF38BDF8, 0xFF07131E, 13f);
        otaCheckBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runManualOtaCheck(); }
        });
        otaBtns.addView(otaCheckBtn, rowBtnLp(8));

        otaInstallBtn = pillBtn("Установить", 0xFF34D399, 0xFF052E16, 13f);
        otaInstallBtn.setVisibility(pendingUpdate != null ? View.VISIBLE : View.GONE);
        otaInstallBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (pendingUpdate != null) runManualOtaInstall(pendingUpdate); }
        });
        otaBtns.addView(otaInstallBtn, rowBtnLp(0));
        otaCard.addView(otaBtns);
        contentHost.addView(otaCard, cardLp());

        // Tests & System
        LinearLayout sysCard = makeCard();
        sysCard.addView(cardTitle("Тесты и система"));
        LinearLayout sysRow = new LinearLayout(this);
        sysRow.setOrientation(LinearLayout.HORIZONTAL);

        Button testRing = pillBtn("Тест звонка", 0xFF2563EB, 0xFFFFFFFF, 13f);
        testRing.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent ring = new Intent(SettingsActivity.this, AlarmRingActivity.class);
                ring.putExtra("alarm_label", "Тест звонка");
                ring.putExtra("is_test", true);
                startActivity(ring);
            }
        });
        sysRow.addView(testRing, rowBtnLp(8));

        Button wifiBtn = pillBtn("Настройки Wi-Fi", 0xFF334155, 0xFFFFFFFF, 13f);
        wifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)); }
                catch (Exception e) { toast("Системные настройки недоступны"); }
            }
        });
        sysRow.addView(wifiBtn, rowBtnLp(6));

        Button recBtn = pillBtn("Переподкл. связь", 0xFF0EA5E9, 0xFF05131E, 13f);
        recBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SiteSync.forceResetAndReconnect(SettingsActivity.this);
                toast("Переподключение запущено");
            }
        });
        sysRow.addView(recBtn, rowBtnLp(0));
        sysCard.addView(sysRow);
        contentHost.addView(sysCard, cardLp());
    }

    private View buildWindowRow(final SharedPreferences prefs, final String startKey, final String startDef,
                                final String endKey, final String endDef, final String label) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, 2, 0, 8);
        String sVal = prefs.getString(startKey, startDef);
        String eVal = prefs.getString(endKey, endDef);
        final Button sBtn = pillBtn(label + " с " + sVal, 0xFF1E293B, 0xFFE2E8F0, 12f);
        final Button eBtn = pillBtn("до " + eVal, 0xFF1E293B, 0xFFE2E8F0, 12f);
        sBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int min = PowerHelper.parseTimeToMinutes(prefs.getString(startKey, startDef), 23 * 60);
                new TimePickerDialog(SettingsActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker view, int h, int m) {
                        String val = String.format("%02d:%02d", h, m);
                        prefs.edit().putString(startKey, val).commit();
                        Prefs.markConfigDirty(SettingsActivity.this);
                        sBtn.setText(label + " с " + val);
                    }
                }, min / 60, min % 60, true).show();
            }
        });
        eBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int min = PowerHelper.parseTimeToMinutes(prefs.getString(endKey, endDef), 7 * 60);
                new TimePickerDialog(SettingsActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker view, int h, int m) {
                        String val = String.format("%02d:%02d", h, m);
                        prefs.edit().putString(endKey, val).commit();
                        Prefs.markConfigDirty(SettingsActivity.this);
                        eBtn.setText("до " + val);
                    }
                }, min / 60, min % 60, true).show();
            }
        });
        r.addView(sBtn, rowBtnLp(6));
        r.addView(eBtn, rowBtnLp(0));
        return r;
    }

    // ==================== TAB 4: ЛОГИ СОБЫТИЙ ====================
    private void buildLogsTab() {
        LinearLayout card = makeCard();
        LinearLayout hr = new LinearLayout(this);
        hr.setOrientation(LinearLayout.HORIZONTAL);
        hr.setGravity(Gravity.CENTER_VERTICAL);
        hr.addView(cardTitle("Журнал событий телефона"), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button clearBtn = pillBtn("Очистить", 0xFF3F1D24, 0xFFFCA5A5, 12f);
        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClockLogger.clear(SettingsActivity.this);
                renderCurrentTab();
            }
        });
        hr.addView(clearBtn);
        card.addView(hr);

        LinearLayout filters = new LinearLayout(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        filters.setPadding(0, 6, 0, 10);
        String[][] fDefs = new String[][] { {"all", "Все"}, {"ok", "Успешно"}, {"warn", "Предупр."}, {"error", "Ошибки"} };
        for (int i = 0; i < fDefs.length; i++) {
            final String fk = fDefs[i][0];
            boolean act = fk.equals(logFilter);
            Button fb = pillBtn(fDefs[i][1], act ? 0xFFF8FAFC : 0xFF1E293B, act ? 0xFF0A0E17 : 0xFFCBD5E1, 12f);
            fb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    logFilter = fk;
                    renderCurrentTab();
                }
            });
            filters.addView(fb, rowBtnLp(i < 3 ? 6 : 0));
        }
        card.addView(filters);

        List<JSONObject> logs = ClockLogger.getRecent(this, logFilter, 60);
        if (logs.isEmpty()) {
            card.addView(labelTv("Пока нет событий по выбранному фильтру.", 13.5f, 0xFF94A3B8));
        } else {
            java.text.SimpleDateFormat tf = new java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.getDefault());
            for (JSONObject j : logs) {
                String st = j.optString("status", "info");
                int iconType = "ok".equals(st) ? 6 : ("error".equals(st) ? 8 : ("warn".equals(st) ? 7 : 5));
                int stCol = "ok".equals(st) ? 0xFF34D399 : ("error".equals(st) ? 0xFFF87171 : ("warn".equals(st) ? 0xFFFBBF24 : 0xFF60A5FA));

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                GradientDrawable rbg = new GradientDrawable();
                rbg.setColor(0xFF0F1523);
                rbg.setCornerRadius(12f);
                rbg.setStroke(1, 0xFF1E293B);
                row.setBackground(rbg);
                row.setPadding(12, 8, 12, 8);

                row.addView(new TabIconView(this, iconType, stCol), new LinearLayout.LayoutParams(dp(18), dp(18)));

                LinearLayout info = new LinearLayout(this);
                info.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                ilp.leftMargin = 10;
                TextView t1 = labelTv(j.optString("title", "Событие"), 13.5f, 0xFFF1F5F9);
                t1.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
                info.addView(t1);
                String det = j.optString("detail", "");
                if (det.length() > 0) info.addView(labelTv(det, 11.5f, 0xFF94A3B8));
                row.addView(info, ilp);

                TextView timeTv = labelTv(tf.format(new java.util.Date(j.optLong("ts", 0L))), 11f, 0xFF64748B);
                row.addView(timeTv);

                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = 6;
                card.addView(row, rlp);
            }
        }
        contentHost.addView(card, cardLp());
    }

    // ==================== Shared UI Rows ====================
    private View buildAccentRow(final SharedPreferences prefs) {
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        int cur = prefs.getInt(Prefs.KEY_ACCENT, 1);
        for (int i = 0; i < Prefs.ACCENT_COLORS.length; i++) {
            final int idx = i;
            Button cb = pillBtn(Prefs.ACCENT_NAMES[i], Prefs.ACCENT_COLORS[i], 0xFF070B14, 12.5f);
            if (i == cur) {
                GradientDrawable abg = (GradientDrawable) cb.getBackground();
                abg.setStroke(dp(3), 0xFFFFFFFF);
            }
            cb.setPadding(dp(4), 0, dp(4), 0);
            cb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt(Prefs.KEY_ACCENT, idx).putBoolean(Prefs.KEY_NIGHT_MODE, false).commit();
                    Prefs.markConfigDirty(SettingsActivity.this);
                    renderCurrentTab();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
            lp.rightMargin = (i < Prefs.ACCENT_COLORS.length - 1) ? dp(6) : 0;
            colorRow.addView(cb, lp);
        }
        return colorRow;
    }

    private View buildColonModeRow(final SharedPreferences prefs) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String cur = Prefs.getColonMode(this);
        String[][] modes = new String[][] {
                {"gentle", "Плавные"},
                {"classic", "Медленно (1с)"},
                {"solid", "Всегда горят"}
        };
        for (int i = 0; i < modes.length; i++) {
            final String mode = modes[i][0];
            boolean act = mode.equals(cur);
            Button b = pillBtn(modes[i][1], act ? 0xFFF8FAFC : 0xFF1E293B, act ? 0xFF0A0E17 : 0xFFCBD5E1, 13f);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putString(Prefs.KEY_COLON_MODE, mode).commit();
                    Prefs.markConfigDirty(SettingsActivity.this);
                    renderCurrentTab();
                }
            });
            row.addView(b, rowBtnLp(i < modes.length - 1 ? dp(8) : 0, dp(42)));
        }
        return row;
    }

    // ==================== Audio Upload & Preview ====================
    private void pickLocalAudioFile() {
        try {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("audio/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(intent, "Выберите мелодию"), REQ_PICK_AUDIO);
        } catch (Exception e) {
            toast("Нет файлового менеджера. Загрузите через сайт.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_AUDIO && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            toast("Загружаю мелодию...");
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        String name = queryDisplayName(uri);
                        String mime = getContentResolver().getType(uri);
                        InputStream is = getContentResolver().openInputStream(uri);
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = is.read(buf)) != -1) {
                            bos.write(buf, 0, n);
                            if (bos.size() > 15 * 1024 * 1024) throw new Exception("Файл > 15 МБ");
                        }
                        is.close();
                        SiteSync.uploadLocalRingtone(SettingsActivity.this, name, bos.toByteArray(), mime);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                toast("Мелодия загружена и синхронизирована!");
                                renderCurrentTab();
                            }
                        });
                    } catch (final Exception e) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { toast("Ошибка: " + e.getMessage()); }
                        });
                    }
                }
            }).start();
        }
    }

    private String queryDisplayName(Uri uri) {
        String name = "ringtone.mp3";
        try {
            Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                if (c.moveToFirst()) {
                    int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) name = c.getString(idx);
                }
                c.close();
            }
        } catch (Exception ignored) {}
        return name;
    }

    private void stopPreview() {
        if (previewPlayer != null) {
            try { previewPlayer.stop(); } catch (Exception ignored) {}
            try { previewPlayer.release(); } catch (Exception ignored) {}
            previewPlayer = null;
        }
        previewRtId = null;
    }

    private void togglePreview(String rtId, File f) {
        if (rtId.equals(previewRtId)) {
            stopPreview();
            renderCurrentTab();
            return;
        }
        stopPreview();
        if (f == null || !f.exists()) return;
        try {
            previewPlayer = new MediaPlayer();
            previewPlayer.setAudioStreamType(AudioManager.STREAM_ALARM);
            FileInputStream fis = new FileInputStream(f);
            try {
                previewPlayer.setDataSource(fis.getFD());
            } finally {
                fis.close();
            }
            previewPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) {
                    stopPreview();
                    runOnUiThread(new Runnable() { @Override public void run() { renderCurrentTab(); } });
                }
            });
            previewPlayer.prepare();
            previewPlayer.start();
            previewRtId = rtId;
            renderCurrentTab();
        } catch (Exception e) {
            stopPreview();
            toast("Не удалось воспроизвести");
        }
    }

    private void confirmDeleteRingtone(final String rtId, final String rtName) {
        new AlertDialog.Builder(this)
                .setTitle("Удалить мелодию?")
                .setMessage("«" + rtName + "» будет удалена и сброшена в привязанных будильниках.")
                .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (rtId.equals(previewRtId)) stopPreview();
                        new Thread(new Runnable() {
                            @Override public void run() {
                                try {
                                    SiteSync.deleteRemoteRingtone(SettingsActivity.this, rtId);
                                    runOnUiThread(new Runnable() {
                                        @Override public void run() {
                                            toast("Мелодия удалена");
                                            renderCurrentTab();
                                        }
                                    });
                                } catch (final Exception e) {
                                    runOnUiThread(new Runnable() {
                                        @Override public void run() { toast("Ошибка: " + e.getMessage()); }
                                    });
                                }
                            }
                        }).start();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    // ==================== Pairing & OTA ====================
    private void requestPairCode() {
        if (pairBtn != null) pairBtn.setEnabled(false);
        if (pairCodeTv != null) {
            pairCodeTv.setVisibility(View.VISIBLE);
            pairCodeTv.setTextColor(0xFF93C5FD);
            pairCodeTv.setTextSize(18f);
            pairCodeTv.setText("Генерирую код...");
        }
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final String code = SiteSync.generateAndRegisterCode(SettingsActivity.this);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (pairCodeTv != null) {
                                pairCodeTv.setTextColor(0xFF38BDF8);
                                pairCodeTv.setTextSize(30f);
                                pairCodeTv.setText("КОД:  " + code.substring(0, 3) + " " + code.substring(3));
                            }
                            if (siteStatusTv != null) siteStatusTv.setText("Введите код на afteryester.ru/services/clock");
                            if (pairBtn != null) pairBtn.setEnabled(true);
                            pollingPair = true;
                            handler.postDelayed(pollPairTick, 2500L);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (pairCodeTv != null) {
                                pairCodeTv.setTextColor(0xFFEF4444);
                                pairCodeTv.setTextSize(14f);
                                pairCodeTv.setText("Ошибка: " + e.getMessage());
                            }
                            if (pairBtn != null) pairBtn.setEnabled(true);
                        }
                    });
                }
            }
        }).start();
    }

    private void runManualOtaCheck() {
        if (otaCheckBtn != null) otaCheckBtn.setEnabled(false);
        if (otaInstallBtn != null) otaInstallBtn.setVisibility(View.GONE);
        pendingUpdate = null;
        new Thread(new Runnable() {
            @Override public void run() {
                OtaUpdater.checkForUpdate(SettingsActivity.this, new OtaUpdater.Callback() {
                    @Override public void onStatus(final String msg) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { if (otaStatusTv != null) otaStatusTv.setText("Статус: " + msg); }
                        });
                    }
                    @Override public void onUpdateAvailable(final OtaUpdater.UpdateInfo info) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                pendingUpdate = info;
                                if (otaStatusTv != null) otaStatusTv.setText("Доступно v" + info.versionName + " — " + info.notes);
                                if (otaInstallBtn != null) otaInstallBtn.setVisibility(View.VISIBLE);
                                if (otaCheckBtn != null) otaCheckBtn.setEnabled(true);
                            }
                        });
                    }
                    @Override public void onDone(boolean updated, final String msg) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (otaStatusTv != null) otaStatusTv.setText("Статус: " + msg);
                                if (otaCheckBtn != null) otaCheckBtn.setEnabled(true);
                            }
                        });
                    }
                });
            }
        }).start();
    }

    private void runManualOtaInstall(final OtaUpdater.UpdateInfo info) {
        if (otaInstallBtn != null) otaInstallBtn.setEnabled(false);
        if (otaCheckBtn != null) otaCheckBtn.setEnabled(false);
        new Thread(new Runnable() {
            @Override public void run() {
                OtaUpdater.downloadAndInstall(SettingsActivity.this, info, new OtaUpdater.Callback() {
                    @Override public void onStatus(final String msg) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { if (otaStatusTv != null) otaStatusTv.setText("Статус: " + msg); }
                        });
                    }
                    @Override public void onUpdateAvailable(OtaUpdater.UpdateInfo i) {}
                    @Override public void onDone(boolean updated, final String msg) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (otaStatusTv != null) otaStatusTv.setText("Статус: " + msg);
                                if (otaInstallBtn != null) otaInstallBtn.setEnabled(true);
                                if (otaCheckBtn != null) otaCheckBtn.setEnabled(true);
                            }
                        });
                    }
                });
            }
        }).start();
    }

    // ==================== Lifecycle ====================
    @Override
    protected void onResume() {
        super.onResume();
        sActive = this;
        try {
            Intent sticky = registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (sticky != null) parseBatteryIntent(sticky);
        } catch (Exception ignored) {}
        updateLiveMetrics();
        handler.postDelayed(metricsTick, 2500L);
        handler.postDelayed(liveSyncTick, 1500L);
    }

    @Override
    protected void onPause() {
        if (sActive == this) sActive = null;
        handler.removeCallbacks(liveSyncTick);
        handler.removeCallbacks(metricsTick);
        try { unregisterReceiver(batteryReceiver); } catch (Exception ignored) {}
        if (testSoundWake.isRunning()) testSoundWake.stop();
        stopPreview();
        super.onPause();
    }

    private void parseBatteryIntent(Intent intent) {
        if (intent == null) return;
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        int temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
        if (level >= 0 && scale > 0) {
            liveBat = (int) ((level * 100f) / scale);
            SiteSync.lastBat = liveBat;
        }
        liveCharging = (status == BatteryManager.BATTERY_STATUS_CHARGING
                || status == BatteryManager.BATTERY_STATUS_FULL);
        liveBatTemp = temp / 10f;
        SiteSync.lastCharging = liveCharging;
        SiteSync.lastBatTemp = liveBatTemp;
        runOnUiThread(new Runnable() {
            @Override public void run() { updateTelemetryTiles(); }
        });
    }

    private void updateLiveMetrics() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                liveRamFree = (int) (mi.availMem / (1024L * 1024L));
                liveRamTotal = (int) (mi.totalMem / (1024L * 1024L));
                SiteSync.lastRamFree = liveRamFree;
                SiteSync.lastRamTotal = liveRamTotal;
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
                    liveWifi = ssid + " " + pct + "%";
                    SiteSync.lastWifi = liveWifi;
                    SiteSync.lastWifiRssi = rssi;
                    SiteSync.lastWifiPct = pct;
                } else {
                    liveWifi = "Не подкл.";
                    SiteSync.lastWifi = liveWifi;
                    SiteSync.lastWifiRssi = -100;
                    SiteSync.lastWifiPct = 0;
                }
            } else {
                liveWifi = "Выкл";
                SiteSync.lastWifi = liveWifi;
                SiteSync.lastWifiRssi = -100;
                SiteSync.lastWifiPct = 0;
            }
        } catch (Exception e) {
            liveWifi = "Н/Д";
            SiteSync.lastWifi = liveWifi;
            SiteSync.lastWifiRssi = -100;
            SiteSync.lastWifiPct = 0;
        }
        runOnUiThread(new Runnable() {
            @Override public void run() { updateTelemetryTiles(); }
        });
    }

    private void updateTelemetryTiles() {
        if (tileBatLbl != null) tileBatLbl.setText(liveCharging ? "ЗАРЯДКА" : "БАТАРЕЯ");
        if (tileBatVal != null) tileBatVal.setText(liveBat + "%");
        if (tileRamVal != null) tileRamVal.setText(liveRamFree + " МБ");
        if (tileWifiVal != null) tileWifiVal.setText(liveWifi);
        if (tileSiteVal != null) {
            SharedPreferences p = Prefs.get(this);
            String tok = p.getString(Prefs.KEY_SITE_TOKEN, null);
            String st = tok != null ? p.getString(Prefs.KEY_SITE_STATUS, "Онлайн") : "Не привязан";
            tileSiteVal.setText(st);
            tileSiteVal.setTextColor(tok != null ? 0xFF38BDF8 : 0xFF94A3B8);
        }
    }

    @Override
    protected void onDestroy() {
        pollingPair = false;
        handler.removeCallbacks(pollPairTick);
        stopPreview();
        super.onDestroy();
    }

    // ==================== Tiny Style Helpers ====================
    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** Crisp Canvas vector icons for API 19 (replaces missing Roboto/emoji glyphs). */
    private static class TabIconView extends View {
        private final int type;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rf = new RectF();

        TabIconView(Context c, int type, int color) {
            super(c);
            this.type = type;
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float s = Math.min(w, h);
            if (s <= 0f) return;
            float sw = Math.max(1.5f, s * 0.105f);
            p.setStrokeWidth(sw);

            if (type == 0) {
                // Home house
                path.reset();
                path.moveTo(s * 0.14f, s * 0.46f);
                path.lineTo(s * 0.50f, s * 0.14f);
                path.lineTo(s * 0.86f, s * 0.46f);
                c.drawPath(path, p);
                path.reset();
                path.moveTo(s * 0.24f, s * 0.42f);
                path.lineTo(s * 0.24f, s * 0.85f);
                path.lineTo(s * 0.76f, s * 0.85f);
                path.lineTo(s * 0.76f, s * 0.42f);
                c.drawPath(path, p);
            } else if (type == 1) {
                // 2x2 watchfaces grid
                float r = s * 0.08f;
                rf.set(s * 0.14f, s * 0.14f, s * 0.44f, s * 0.44f);
                c.drawRoundRect(rf, r, r, p);
                rf.set(s * 0.56f, s * 0.14f, s * 0.86f, s * 0.44f);
                c.drawRoundRect(rf, r, r, p);
                rf.set(s * 0.14f, s * 0.56f, s * 0.44f, s * 0.86f);
                c.drawRoundRect(rf, r, r, p);
                rf.set(s * 0.56f, s * 0.56f, s * 0.86f, s * 0.86f);
                c.drawRoundRect(rf, r, r, p);
            } else if (type == 2) {
                // Alarm clock
                c.drawCircle(s * 0.50f, s * 0.54f, s * 0.31f, p);
                c.drawLine(s * 0.50f, s * 0.54f, s * 0.50f, s * 0.37f, p);
                c.drawLine(s * 0.50f, s * 0.54f, s * 0.62f, s * 0.61f, p);
                c.drawLine(s * 0.18f, s * 0.24f, s * 0.31f, s * 0.14f, p);
                c.drawLine(s * 0.82f, s * 0.24f, s * 0.69f, s * 0.14f, p);
            } else if (type == 3) {
                // Settings gear
                float cx = s * 0.50f, cy = s * 0.50f;
                c.drawCircle(cx, cy, s * 0.24f, p);
                c.drawCircle(cx, cy, s * 0.09f, p);
                for (int i = 0; i < 6; i++) {
                    double a = Math.toRadians(i * 60.0);
                    float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                    c.drawLine(cx + cos * s * 0.28f, cy + sin * s * 0.28f,
                            cx + cos * s * 0.42f, cy + sin * s * 0.42f, p);
                }
            } else if (type == 4) {
                // Back chevron
                path.reset();
                path.moveTo(s * 0.65f, s * 0.18f);
                path.lineTo(s * 0.31f, s * 0.50f);
                path.lineTo(s * 0.65f, s * 0.82f);
                c.drawPath(path, p);
            } else if (type == 5) {
                // Log list icon
                c.drawLine(s * 0.20f, s * 0.28f, s * 0.82f, s * 0.28f, p);
                c.drawLine(s * 0.20f, s * 0.52f, s * 0.82f, s * 0.52f, p);
                c.drawLine(s * 0.20f, s * 0.76f, s * 0.60f, s * 0.76f, p);
            } else if (type == 6) {
                // OK checkmark circle
                c.drawCircle(s * 0.50f, s * 0.50f, s * 0.36f, p);
                path.reset();
                path.moveTo(s * 0.33f, s * 0.52f);
                path.lineTo(s * 0.46f, s * 0.65f);
                path.lineTo(s * 0.69f, s * 0.38f);
                c.drawPath(path, p);
            } else if (type == 7) {
                // Warning triangle
                path.reset();
                path.moveTo(s * 0.50f, s * 0.16f);
                path.lineTo(s * 0.86f, s * 0.82f);
                path.lineTo(s * 0.14f, s * 0.82f);
                path.close();
                c.drawPath(path, p);
                c.drawLine(s * 0.50f, s * 0.42f, s * 0.50f, s * 0.62f, p);
                c.drawPoint(s * 0.50f, s * 0.72f, p);
            } else if (type == 8) {
                // Error cross circle
                c.drawCircle(s * 0.50f, s * 0.50f, s * 0.36f, p);
                c.drawLine(s * 0.36f, s * 0.36f, s * 0.64f, s * 0.64f, p);
                c.drawLine(s * 0.64f, s * 0.36f, s * 0.36f, s * 0.64f, p);
            }
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private LinearLayout makeCard() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF131926);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), 0xFF232E44);
        l.setBackground(bg);
        l.setPadding(dp(14), dp(12), dp(14), dp(12));
        return l;
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        return lp;
    }

    private LinearLayout statTile(String lbl, String val, int valColor) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF131926);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), 0xFF232E44);
        l.setBackground(bg);
        l.setPadding(dp(12), dp(8), dp(12), dp(8));
        TextView lblTv = labelTv(lbl, 11f, 0xFF64748B);
        lblTv.setSingleLine(true);
        lblTv.setEllipsize(TextUtils.TruncateAt.END);
        l.addView(lblTv);
        TextView v = labelTv(val, 16f, valColor);
        v.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        l.addView(v);
        return l;
    }

    private LinearLayout.LayoutParams tileLp(int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = rightMargin;
        return lp;
    }

    private LinearLayout.LayoutParams rowBtnLp(int rightMargin) {
        return rowBtnLp(rightMargin, dp(42));
    }

    private LinearLayout.LayoutParams rowBtnLp(int rightMargin, int heightPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, heightPx, 1f);
        lp.rightMargin = rightMargin;
        return lp;
    }

    private void commitBrightnessFromSeek(SharedPreferences prefs, int prog, Switch nightSw) {
        float nb = (prog + 4) / 100f;
        SharedPreferences.Editor ed = prefs.edit().putFloat(Prefs.KEY_BRIGHTNESS, nb);
        boolean exitNight = nb >= 0.22f && nightSw.isChecked();
        if (exitNight) ed.putBoolean(Prefs.KEY_NIGHT_MODE, false);
        ed.commit();
        Prefs.markConfigDirty(SettingsActivity.this);
        if (exitNight) {
            updatingNightSwitch = true;
            nightSw.setChecked(false);
            updatingNightSwitch = false;
        }
        applyWindowBrightness();
    }

    private LinearLayout wrapSwitchRow(String title, String subtitle, final Switch sw) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(50));
        row.setPadding(dp(12), dp(8), dp(10), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF192234);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), 0xFF26334D);
        row.setBackground(bg);

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView t = labelTv(title, 14.5f, 0xFFF8FAFC);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        txt.addView(t);
        if (subtitle != null && subtitle.length() > 0) {
            txt.addView(labelTv(subtitle, 12f, 0xFF94A3B8));
        }
        row.addView(txt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = dp(10);
        row.addView(sw, slp);
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sw.toggle(); }
        });
        LinearLayout.LayoutParams outer = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        outer.topMargin = dp(6);
        row.setLayoutParams(outer);
        return row;
    }

    private LinearLayout wrapSeekWithSteppers(final SeekBar sb, final int step, final Runnable onCommit) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(2), 0, dp(6));

        Button minus = pillBtn("−", 0xFF1E293B, 0xFFF8FAFC, 20f);
        minus.setPadding(0, 0, 0, 0);
        minus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sb.setProgress(Math.max(0, sb.getProgress() - step));
                if (onCommit != null) onCommit.run();
            }
        });
        r.addView(minus, new LinearLayout.LayoutParams(dp(44), dp(42)));

        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        sblp.leftMargin = dp(8);
        sblp.rightMargin = dp(8);
        r.addView(sb, sblp);

        Button plus = pillBtn("+", 0xFF1E293B, 0xFFF8FAFC, 20f);
        plus.setPadding(0, 0, 0, 0);
        plus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sb.setProgress(Math.min(sb.getMax(), sb.getProgress() + step));
                if (onCommit != null) onCommit.run();
            }
        });
        r.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(42)));
        return r;
    }

    private View widgetToggleTile(final SharedPreferences prefs, String label, final String key, boolean defVal) {
        final boolean on = prefs.getBoolean(key, defVal);
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(on ? 0xFF162A3E : 0xFF111723);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(on ? 2 : 1), on ? 0xFF34D399 : 0xFF243047);
        tile.setBackground(bg);

        View dot = new View(this);
        GradientDrawable dbg = new GradientDrawable();
        dbg.setShape(GradientDrawable.OVAL);
        dbg.setColor(on ? 0xFF34D399 : 0xFF475569);
        dot.setBackground(dbg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dlp.rightMargin = dp(10);
        tile.addView(dot, dlp);

        TextView tv = labelTv(label, 14f, on ? 0xFFF8FAFC : 0xFF94A3B8);
        tv.setTypeface(Typeface.create("sans-serif", on ? Typeface.BOLD : Typeface.NORMAL));
        tile.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView st = labelTv(on ? "ВКЛ" : "ВЫКЛ", 11.5f, on ? 0xFF34D399 : 0xFF64748B);
        st.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        tile.addView(st);

        tile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.edit().putBoolean(key, !on).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
                renderCurrentTab();
            }
        });
        return tile;
    }

    private TextView cardTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(16.5f);
        tv.setTextColor(0xFFF8FAFC);
        tv.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        tv.setPadding(0, 0, 0, dp(6));
        return tv;
    }

    private TextView sectionSub(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12.5f);
        tv.setTextColor(0xFF60A5FA);
        tv.setPadding(0, dp(10), 0, dp(6));
        return tv;
    }

    private TextView labelTv(String text, float sp, int col) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(col);
        return tv;
    }

    private Switch makeSwitch(String text, boolean checked) {
        Switch sw = new Switch(this);
        sw.setText(text);
        sw.setTextSize(14.5f);
        sw.setTextColor(Color.WHITE);
        sw.setChecked(checked);
        sw.setMinimumHeight(dp(46));
        sw.setPadding(dp(4), dp(8), dp(4), dp(8));
        return sw;
    }

    private CheckBox prefCheck(final SharedPreferences prefs, String text, final String key, boolean defVal) {
        CheckBox cb = new CheckBox(this);
        cb.setText(text);
        cb.setTextSize(14f);
        cb.setTextColor(0xFFE2E8F0);
        cb.setMinimumHeight(dp(44));
        cb.setChecked(prefs.getBoolean(key, defVal));
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(key, on).commit();
                Prefs.markConfigDirty(SettingsActivity.this);
            }
        });
        return cb;
    }

    private Button pillBtn(String text, int bg, int fg, float sp) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(sp);
        b.setTextColor(fg);
        b.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(40));
        b.setMinimumHeight(dp(40));
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(999f);
        b.setBackground(d);
        b.setPadding(dp(14), dp(6), dp(14), dp(6));
        return b;
    }
}
