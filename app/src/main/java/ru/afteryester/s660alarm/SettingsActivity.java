package ru.afteryester.s660alarm;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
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
    private TextView otaStatusTv;
    private Button otaCheckBtn;
    private Button otaInstallBtn;
    private OtaUpdater.UpdateInfo pendingUpdate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final SharedPreferences prefs = Prefs.get(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF070B14);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(36, 24, 36, 36);
        scroll.addView(root);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("⚙ Настройки S660 Clock");
        title.setTextSize(26f);
        title.setTextColor(0xFFF8FAFC);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(title, tp);

        Button backBtn = makeBtn("← Назад", 0xFF1E293B, 0xFFFFFFFF);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        header.addView(backBtn);
        root.addView(header);

        // --- SECTION: ALARM ---
        root.addView(sectionTitle("⏰ БУДИЛЬНИК"));
        final Switch alarmSw = makeSwitch("Будильник включён (" +
                String.format("%02d:%02d", prefs.getInt(Prefs.KEY_ALARM_HOUR, 7), prefs.getInt(Prefs.KEY_ALARM_MIN, 30)) + ")",
                prefs.getBoolean(Prefs.KEY_ALARM_ENABLED, false));
        alarmSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_ALARM_ENABLED, on).commit();
                AlarmHelper.scheduleAlarm(SettingsActivity.this);
            }
        });
        root.addView(alarmSw);

        LinearLayout alarmRow = new LinearLayout(this);
        alarmRow.setOrientation(LinearLayout.HORIZONTAL);
        Button timeBtn = makeBtn("Выбрать время", 0xFF38BDF8, 0xFF07131E);
        timeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int h = prefs.getInt(Prefs.KEY_ALARM_HOUR, 7);
                int m = prefs.getInt(Prefs.KEY_ALARM_MIN, 30);
                new TimePickerDialog(SettingsActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override
                    public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
                        prefs.edit()
                                .putInt(Prefs.KEY_ALARM_HOUR, hourOfDay)
                                .putInt(Prefs.KEY_ALARM_MIN, minute)
                                .putBoolean(Prefs.KEY_ALARM_ENABLED, true)
                                .commit();
                        alarmSw.setChecked(true);
                        alarmSw.setText("Будильник включён (" + String.format("%02d:%02d", hourOfDay, minute) + ")");
                        AlarmHelper.scheduleAlarm(SettingsActivity.this);
                    }
                }, h, m, true).show();
            }
        });
        alarmRow.addView(timeBtn);

        Button testRingBtn = makeBtn("Тест звонка", 0xFF334155, 0xFFFFFFFF);
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        trLp.leftMargin = 16;
        testRingBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, AlarmRingActivity.class));
            }
        });
        alarmRow.addView(testRingBtn, trLp);
        root.addView(alarmRow);

        root.addView(prefCheck(prefs, "Плавный рассвет (рост яркости и громкости)", Prefs.KEY_ALARM_SUNRISE, true));
        root.addView(prefCheck(prefs, "Вибрация при звонке", Prefs.KEY_ALARM_VIBRATE, true));

        // --- SECTION: FACE & COLOR ---
        root.addView(sectionTitle("🎨 ЦИФЕРБЛАТ И ЦВЕТ"));
        LinearLayout faceRow = new LinearLayout(this);
        faceRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < Prefs.FACE_NAMES.length; i++) {
            final int idx = i;
            boolean active = (prefs.getInt(Prefs.KEY_FACE, 0) == i);
            Button fb = makeBtn(Prefs.FACE_NAMES[i], active ? 0xFF38BDF8 : 0xFF1E293B, active ? 0xFF07131E : 0xFFE2E8F0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = (i < Prefs.FACE_NAMES.length - 1) ? 8 : 0;
            fb.setTextSize(13f);
            fb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.edit().putInt(Prefs.KEY_FACE, idx).commit();
                    recreate();
                }
            });
            faceRow.addView(fb, lp);
        }
        root.addView(faceRow);

        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        colorRow.setPadding(0, 12, 0, 0);
        for (int i = 0; i < Prefs.ACCENT_COLORS.length; i++) {
            final int idx = i;
            Button cb = makeBtn(Prefs.ACCENT_NAMES[i], Prefs.ACCENT_COLORS[i], 0xFF070B14);
            cb.setTextSize(13f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = (i < Prefs.ACCENT_COLORS.length - 1) ? 8 : 0;
            cb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.edit().putInt(Prefs.KEY_ACCENT, idx).putBoolean(Prefs.KEY_NIGHT_MODE, false).commit();
                    recreate();
                }
            });
            colorRow.addView(cb, lp);
        }
        root.addView(colorRow);

        // --- SECTION: WIDGETS ---
        root.addView(sectionTitle("📊 ВИДЖЕТЫ НА ЭКРАНЕ"));
        root.addView(prefCheck(prefs, "Показывать секунды (на цифровом)", Prefs.KEY_SHOW_SECONDS, true));
        root.addView(prefCheck(prefs, "Виджет: Ближайший будильник", Prefs.KEY_W_ALARM, true));
        root.addView(prefCheck(prefs, "Виджет: Батарея и температура", Prefs.KEY_W_BATTERY, true));
        root.addView(prefCheck(prefs, "Виджет: Свободная ОЗУ", Prefs.KEY_W_RAM, true));
        root.addView(prefCheck(prefs, "Виджет: Wi-Fi сигнал", Prefs.KEY_W_WIFI, true));
        root.addView(prefCheck(prefs, "Виджет: Датчик освещённости (lx)", Prefs.KEY_W_LIGHT, false));
        root.addView(prefCheck(prefs, "Виджет: Версия прошивки / OTA", Prefs.KEY_W_OTA, true));

        // --- SECTION: OTA UPDATES ---
        root.addView(sectionTitle("🔄 ОБНОВЛЕНИЯ (GITHUB + VPS РФ)"));
        TextView verTv = new TextView(this);
        verTv.setText("Текущая версия: v" + OtaUpdater.getLocalVersionName(this) +
                " (build " + OtaUpdater.getLocalVersionCode(this) + ")");
        verTv.setTextSize(17f);
        verTv.setTextColor(0xFFCBD5E1);
        root.addView(verTv);

        final Switch autoOtaSw = makeSwitch("Автоматическая проверка и тихое обновление (каждые 6ч)",
                prefs.getBoolean(Prefs.KEY_OTA_AUTO, true));
        autoOtaSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(Prefs.KEY_OTA_AUTO, on).commit();
                AlarmHelper.scheduleOtaCheck(SettingsActivity.this);
            }
        });
        root.addView(autoOtaSw);

        otaStatusTv = new TextView(this);
        String lastStatus = prefs.getString(Prefs.KEY_OTA_LAST_STATUS, "Ещё не проверялось");
        String lastCheck = prefs.getString(Prefs.KEY_OTA_LAST_CHECK, "");
        otaStatusTv.setText("Статус: " + lastStatus + (lastCheck.length() > 0 ? " (" + lastCheck + ")" : ""));
        otaStatusTv.setTextSize(16f);
        otaStatusTv.setTextColor(0xFF93C5FD);
        otaStatusTv.setPadding(0, 8, 0, 12);
        root.addView(otaStatusTv);

        LinearLayout otaBtns = new LinearLayout(this);
        otaBtns.setOrientation(LinearLayout.HORIZONTAL);
        otaCheckBtn = makeBtn("Проверить обновления", 0xFF38BDF8, 0xFF07131E);
        otaCheckBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runManualOtaCheck();
            }
        });
        otaBtns.addView(otaCheckBtn);

        otaInstallBtn = makeBtn("Скачать и установить", 0xFF34D399, 0xFF052E16);
        otaInstallBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ip.leftMargin = 16;
        otaInstallBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (pendingUpdate != null) runManualOtaInstall(pendingUpdate);
            }
        });
        otaBtns.addView(otaInstallBtn, ip);
        root.addView(otaBtns);

        // --- SECTION: SYSTEM ---
        root.addView(sectionTitle("📱 СИСТЕМА"));
        Button wifiBtn = makeBtn("Открыть настройки Wi-Fi / Android", 0xFF334155, 0xFFFFFFFF);
        wifiBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));
            }
        });
        root.addView(wifiBtn);

        setContentView(scroll);
    }

    private void runManualOtaCheck() {
        otaCheckBtn.setEnabled(false);
        otaInstallBtn.setVisibility(View.GONE);
        pendingUpdate = null;
        new Thread(new Runnable() {
            @Override
            public void run() {
                OtaUpdater.checkForUpdate(SettingsActivity.this, new OtaUpdater.Callback() {
                    @Override public void onStatus(final String msg) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { otaStatusTv.setText("Статус: " + msg); }
                        });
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
            @Override
            public void run() {
                OtaUpdater.downloadAndInstall(SettingsActivity.this, info, new OtaUpdater.Callback() {
                    @Override public void onStatus(final String msg) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { otaStatusTv.setText("Статус: " + msg); }
                        });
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

    private TextView sectionTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(14f);
        tv.setTextColor(0xFF38BDF8);
        tv.setPadding(0, 26, 0, 10);
        return tv;
    }

    private Switch makeSwitch(String text, boolean checked) {
        Switch sw = new Switch(this);
        sw.setText(text);
        sw.setTextSize(17f);
        sw.setTextColor(Color.WHITE);
        sw.setChecked(checked);
        sw.setPadding(0, 8, 0, 8);
        return sw;
    }

    private CheckBox prefCheck(final SharedPreferences prefs, String text, final String key, boolean defVal) {
        CheckBox cb = new CheckBox(this);
        cb.setText(text);
        cb.setTextSize(16f);
        cb.setTextColor(0xFFE2E8F0);
        cb.setChecked(prefs.getBoolean(key, defVal));
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                prefs.edit().putBoolean(key, on).commit();
            }
        });
        return cb;
    }

    private Button makeBtn(String text, int bg, int fg) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(fg);
        b.setBackgroundColor(bg);
        b.setPadding(22, 14, 22, 14);
        b.setAllCaps(false);
        return b;
    }
}
