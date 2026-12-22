package ru.afteryester.s660alarm;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;

public class SettingsActivity extends Activity {
    private TextView otaStatusTv, pairCodeTv, siteStatusTv;
    private Button otaCheckBtn, otaInstallBtn, pairBtn;
    private OtaUpdater.UpdateInfo pendingUpdate;
    private final Handler handler = new Handler();
    private boolean pollingPair = false;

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
                                pairCodeTv.setText("✓ Подключено к afteryester.ru!");
                                pairCodeTv.setTextColor(0xFF34D399);
                                siteStatusTv.setText("Сайт: Подключено");
                                pairBtn.setText("Переподключить");
                            }
                        });
                    }
                }
            }).start();
            if (pollingPair) handler.postDelayed(this, 2500L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final SharedPreferences prefs = Prefs.get(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF070B14);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 20, 32, 32);
        scroll.addView(root);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Настройки S660 Clock");
        title.setTextSize(24f);
        title.setTextColor(0xFFF8FAFC);
        header.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button storeBtn = makeBtn("Стор (12)", 0xFF2563EB, 0xFFFFFFFF);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.rightMargin = 10;
        storeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, StoreActivity.class));
            }
        });
        header.addView(storeBtn, slp);

        Button backBtn = makeBtn("← Назад", 0xFF1E293B, 0xFFFFFFFF);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        header.addView(backBtn);
        root.addView(header);

        // --- SECTION: SITE PAIRING ---
        root.addView(sectionTitle("СВЯЗЬ С САЙТОМ AFTERYESTER.RU"));
        String curTok = prefs.getString(Prefs.KEY_SITE_TOKEN, null);
        siteStatusTv = new TextView(this);
        siteStatusTv.setText("Сайт: " + (curTok != null ? "Подключено (" + prefs.getString(Prefs.KEY_SITE_STATUS, "Онлайн") + ")" : "Не привязано"));
        siteStatusTv.setTextSize(16f);
        siteStatusTv.setTextColor(curTok != null ? 0xFF34D399 : 0xFFCBD5E1);
        root.addView(siteStatusTv);

        pairCodeTv = new TextView(this);
        pairCodeTv.setTextSize(34f);
        pairCodeTv.setTextColor(0xFF38BDF8);
        pairCodeTv.setPadding(0, 6, 0, 8);
        pairCodeTv.setVisibility(View.GONE);
        root.addView(pairCodeTv);

        LinearLayout siteBtns = new LinearLayout(this);
        siteBtns.setOrientation(LinearLayout.HORIZONTAL);
        pairBtn = makeBtn(curTok != null ? "Переподключить по коду" : "Подключить сайт (код)", 0xFF38BDF8, 0xFF07131E);
        pairBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                requestPairCode();
            }
        });
        siteBtns.addView(pairBtn);
        root.addView(siteBtns);

        // --- SECTION: ALARM ---
        root.addView(sectionTitle("БУДИЛЬНИК"));
        final Switch alarmSw = makeSwitch("Будильник (" +
                String.format("%02d:%02d", prefs.getInt(Prefs.KEY_ALARM_HOUR, 7), prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) + ")",
                prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false));
        alarmSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_ALARM_ENABLED, on).commit();
                AlarmHelper.scheduleAlarm(SettingsActivity.this);
            }
        });
        root.addView(alarmSw);

        LinearLayout alarmRow = new LinearLayout(this);
        alarmRow.setOrientation(LinearLayout.HORIZONTAL);
        Button timeBtn = makeBtn("Выбрать время", 0xFF38BDF8, 0xFF07131E);
        timeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new TimePickerDialog(SettingsActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(TimePicker view, int h, int m) {
                        prefs.edit().putInt(Prefs.KEY_ALARM_HOUR, h).putInt(Prefs.KEY_ALARM_MIN, m).putBoolean(Prefs.KEY_ALARM_ENABLED, true).commit();
                        alarmSw.setChecked(true);
                        alarmSw.setText("Будильник (" + String.format("%02d:%02d", h, m) + ")");
                        AlarmHelper.scheduleAlarm(SettingsActivity.this);
                    }
                }, prefs.getInt(Prefs.KEY_ALARM_HOUR, 7), prefs.getInt(Prefs.KEY_ALARM_MIN, 30), true).show();
            }
        });
        alarmRow.addView(timeBtn);

        Button testRingBtn = makeBtn("Тест звонка", 0xFF334155, 0xFFFFFFFF);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        trLp.leftMargin = 12;
        testRingBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, AlarmRingActivity.class));
            }
        });
        alarmRow.addView(testRingBtn, trLp);
        root.addView(alarmRow);

        root.addView(prefCheck(prefs, "Плавный рассвет (рост яркости и громкости)", Prefs.KEY_ALARM_SUNRISE, true));
        root.addView(prefCheck(prefs, "Вибрация при звонке", Prefs.KEY_ALARM_VIBRATE, true));

        // --- SECTION: ACCENT COLOR ---
        root.addView(sectionTitle("ЦВЕТОВАЯ ТЕМА"));
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < Prefs.ACCENT_COLORS.length; i++) {
            final int idx = i;
            Button cb = makeBtn(Prefs.ACCENT_NAMES[i], Prefs.ACCENT_COLORS[i], 0xFF070B14);
            cb.setTextSize(12f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = (i < Prefs.ACCENT_COLORS.length - 1) ? 6 : 0;
            cb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt(Prefs.KEY_ACCENT, idx).putBoolean(Prefs.KEY_NIGHT_MODE, false).commit();
                    finish();
                }
            });
            colorRow.addView(cb, lp);
        }
        root.addView(colorRow);

        // --- SECTION: WIDGETS ---
        root.addView(sectionTitle("ВИДЖЕТЫ"));
        root.addView(prefCheck(prefs, "Секунды", Prefs.KEY_SHOW_SECONDS, true));
        root.addView(prefCheck(prefs, "Будильник", Prefs.KEY_W_ALARM, true));
        root.addView(prefCheck(prefs, "Батарея и температура", Prefs.KEY_W_BATTERY, true));
        root.addView(prefCheck(prefs, "Свободная ОЗУ", Prefs.KEY_W_RAM, true));
        root.addView(prefCheck(prefs, "Wi-Fi", Prefs.KEY_W_WIFI, true));
        root.addView(prefCheck(prefs, "Версия / OTA", Prefs.KEY_W_OTA, true));

        // --- SECTION: OTA ---
        root.addView(sectionTitle("ОБНОВЛЕНИЯ (GITHUB TLS 1.3)"));
        TextView verTv = new TextView(this);
        verTv.setText("Версия: v" + OtaUpdater.getLocalVersionName(this) + " (build " + OtaUpdater.getLocalVersionCode(this) + ")");
        verTv.setTextSize(16f);
        verTv.setTextColor(0xFFCBD5E1);
        root.addView(verTv);

        final Switch autoOtaSw = makeSwitch("Автоматическая проверка и тихое обновление (6ч)", prefs.getBoolean(Prefs.KEY_OTA_AUTO, true));
        autoOtaSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_OTA_AUTO, on).commit();
                AlarmHelper.scheduleOtaCheck(SettingsActivity.this);
            }
        });
        root.addView(autoOtaSw);

        otaStatusTv = new TextView(this);
        otaStatusTv.setText("Статус: " + prefs.getString(Prefs.KEY_OTA_LAST_STATUS, "Ещё не проверялось"));
        otaStatusTv.setTextSize(15f);
        otaStatusTv.setTextColor(0xFF93C5FD);
        otaStatusTv.setPadding(0, 6, 0, 10);
        root.addView(otaStatusTv);

        LinearLayout otaBtns = new LinearLayout(this);
        otaBtns.setOrientation(LinearLayout.HORIZONTAL);
        otaCheckBtn = makeBtn("Проверить обновления", 0xFF38BDF8, 0xFF07131E);
        otaCheckBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runManualOtaCheck(); }
        });
        otaBtns.addView(otaCheckBtn);

        otaInstallBtn = makeBtn("Установить", 0xFF34D399, 0xFF052E16);
        otaInstallBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ip.leftMargin = 12;
        otaInstallBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (pendingUpdate != null) runManualOtaInstall(pendingUpdate); }
        });
        otaBtns.addView(otaInstallBtn, ip);
        root.addView(otaBtns);

        // --- SECTION: SYSTEM ---
        root.addView(sectionTitle("СИСТЕМА"));
        Button wifiBtn = makeBtn("Настройки Wi-Fi / Android", 0xFF334155, 0xFFFFFFFF);
        wifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));
            }
        });
        root.addView(wifiBtn);

        setContentView(scroll);
    }

    private void requestPairCode() {
        pairBtn.setEnabled(false);
        pairCodeTv.setVisibility(View.VISIBLE);
        pairCodeTv.setTextColor(0xFF93C5FD);
        pairCodeTv.setText("Генерирую код...");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final String code = SiteSync.generateAndRegisterCode(SettingsActivity.this);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            pairCodeTv.setTextColor(0xFF38BDF8);
                            pairCodeTv.setText("КОД:  " + code.substring(0, 3) + " " + code.substring(3));
                            siteStatusTv.setText("Введите код на afteryester.ru/services/clock");
                            pairBtn.setEnabled(true);
                            pollingPair = true;
                            handler.postDelayed(pollPairTick, 2500L);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            pairCodeTv.setTextColor(0xFFEF4444);
                            pairCodeTv.setText("Ошибка: " + e.getMessage());
                            pairCodeTv.setTextSize(16f);
                            pairBtn.setEnabled(true);
                        }
                    });
                }
            }
        }).start();
    }

    private void runManualOtaCheck() {
        otaCheckBtn.setEnabled(false);
        otaInstallBtn.setVisibility(View.GONE);
        pendingUpdate = null;
        new Thread(new Runnable() {
            @Override public void run() {
                OtaUpdater.checkForUpdate(SettingsActivity.this, new OtaUpdater.Callback() {
                    @Override public void onStatus(final String msg) {
                        runOnUiThread(new Runnable() { @Override public void run() { otaStatusTv.setText("Статус: " + msg); } });
                    }
                    @Override public void onUpdateAvailable(final OtaUpdater.UpdateInfo info) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                pendingUpdate = info;
                                otaStatusTv.setText("Доступно v" + info.versionName + " (" + info.source + ") — " + info.notes);
                                otaInstallBtn.setVisibility(View.VISIBLE);
                                otaCheckBtn.setEnabled(true);
                            }
                        });
                    }
                    @Override public void onDone(boolean updated, final String msg) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                otaStatusTv.setText("Статус: " + msg);
                                otaCheckBtn.setEnabled(true);
                            }
                        });
                    }
                });
            }
        }).start();
    }

    private void runManualOtaInstall(final OtaUpdater.UpdateInfo info) {
        otaInstallBtn.setEnabled(false);
        otaCheckBtn.setEnabled(false);
        new Thread(new Runnable() {
            @Override public void run() {
                OtaUpdater.downloadAndInstall(SettingsActivity.this, info, new OtaUpdater.Callback() {
                    @Override public void onStatus(final String msg) {
                        runOnUiThread(new Runnable() { @Override public void run() { otaStatusTv.setText("Статус: " + msg); } });
                    }
                    @Override public void onUpdateAvailable(OtaUpdater.UpdateInfo i) {}
                    @Override public void onDone(boolean updated, final String msg) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                otaStatusTv.setText("Статус: " + msg);
                                otaInstallBtn.setEnabled(true);
                                otaCheckBtn.setEnabled(true);
                            }
                        });
                    }
                });
            }
        }).start();
    }

    @Override
    protected void onDestroy() {
        pollingPair = false;
        handler.removeCallbacks(pollPairTick);
        super.onDestroy();
    }

    private TextView sectionTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13f);
        tv.setTextColor(0xFF38BDF8);
        tv.setPadding(0, 22, 0, 8);
        return tv;
    }

    private Switch makeSwitch(String text, boolean checked) {
        Switch sw = new Switch(this);
        sw.setText(text);
        sw.setTextSize(16f);
        sw.setTextColor(Color.WHITE);
        sw.setChecked(checked);
        sw.setPadding(0, 6, 0, 6);
        return sw;
    }

    private CheckBox prefCheck(final SharedPreferences prefs, String text, final String key, boolean defVal) {
        CheckBox cb = new CheckBox(this);
        cb.setText(text);
        cb.setTextSize(15f);
        cb.setTextColor(0xFFE2E8F0);
        cb.setChecked(prefs.getBoolean(key, defVal));
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(key, on).commit();
            }
        });
        return cb;
    }

    private Button makeBtn(String text, int bg, int fg) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(fg);
        b.setAllCaps(false);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(10f);
        b.setBackground(d);
        b.setPadding(20, 12, 20, 12);
        return b;
    }
}
