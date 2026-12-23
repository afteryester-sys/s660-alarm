package ru.afteryester.s660alarm;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.PowerManager;
import java.io.DataOutputStream;
import java.util.Calendar;

/**
 * Schedule evaluation, root lock/unlock, screen wake, and Wi-Fi self-healing helpers (API 19).
 */
public class PowerHelper {
    public static int parseTimeToMinutes(String hhmm, int fallbackMin) {
        if (hhmm == null) return fallbackMin;
        try {
            String[] parts = hhmm.trim().split(":");
            if (parts.length != 2) return fallbackMin;
            int h = Math.max(0, Math.min(23, Integer.parseInt(parts[0].trim())));
            int m = Math.max(0, Math.min(59, Integer.parseInt(parts[1].trim())));
            return h * 60 + m;
        } catch (Exception e) {
            return fallbackMin;
        }
    }

    /** Returns true if current wall-clock time is inside [start, end) window (handles midnight wrap). */
    public static boolean isNowInWindow(String startHhMm, String endHhMm) {
        int s = parseTimeToMinutes(startHhMm, 23 * 60);
        int e = parseTimeToMinutes(endHhMm, 7 * 60);
        if (s == e) return false;
        Calendar cal = Calendar.getInstance();
        int cur = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        if (s < e) {
            return cur >= s && cur < e;
        }
        return cur >= s || cur < e;
    }

    public static boolean isNightScheduledNow(Context c) {
        SharedPreferences p = Prefs.get(c);
        if (!p.getBoolean(Prefs.KEY_NIGHT_SCHEDULE_ENABLED, false)) return false;
        return isNowInWindow(
                p.getString(Prefs.KEY_NIGHT_START, "23:00"),
                p.getString(Prefs.KEY_NIGHT_END, "07:00")
        );
    }

    public static boolean isScreenOffScheduledNow(Context c) {
        SharedPreferences p = Prefs.get(c);
        if (!p.getBoolean(Prefs.KEY_SCREEN_OFF_SCHEDULE_ENABLED, false)) return false;
        return isNowInWindow(
                p.getString(Prefs.KEY_SCREEN_OFF_START, "01:00"),
                p.getString(Prefs.KEY_SCREEN_OFF_END, "06:30")
        );
    }

    public static float computeAutoBrightness(float lux) {
        if (lux < 0f) return 0.35f;
        if (lux <= 1f) return 0.05f;
        if (lux <= 5f) return 0.09f;
        if (lux <= 25f) return 0.18f;
        if (lux <= 100f) return 0.36f;
        if (lux <= 300f) return 0.58f;
        if (lux <= 800f) return 0.78f;
        return 0.96f;
    }

    public static boolean runRootCmd(String cmd, final long timeoutMs) {
        final Process[] holder = new Process[1];
        try {
            Process p = Runtime.getRuntime().exec("su");
            holder[0] = p;
            DataOutputStream os = new DataOutputStream(p.getOutputStream());
            os.writeBytes(cmd + "\nexit\n");
            os.flush();
            os.close();

            Thread killer = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        Thread.sleep(timeoutMs);
                        Process proc = holder[0];
                        if (proc != null) proc.destroy();
                    } catch (InterruptedException ignored) {}
                }
            });
            killer.start();
            int rc = p.waitFor();
            killer.interrupt();
            return rc == 0;
        } catch (Throwable t) {
            try { if (holder[0] != null) holder[0].destroy(); } catch (Throwable ignored) {}
            return false;
        }
    }

    public static void hardwareWakeAndUnlock(final Context c) {
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                @SuppressWarnings("deprecation")
                PowerManager.WakeLock wl = pm.newWakeLock(
                        PowerManager.FULL_WAKE_LOCK
                                | PowerManager.ACQUIRE_CAUSES_WAKEUP
                                | PowerManager.ON_AFTER_RELEASE,
                        "s660alarm:wakeup"
                );
                wl.acquire(4500L);
            }
        } catch (Exception ignored) {}

        new Thread(new Runnable() {
            @Override public void run() {
                PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
                boolean isOn = false;
                try {
                    if (pm != null) {
                        @SuppressWarnings("deprecation")
                        boolean screen = pm.isScreenOn();
                        isOn = screen;
                    }
                } catch (Exception ignored) {}
                if (!isOn) {
                    // Android 4.4.2 (KitKat) does not have keyevent 224 (WAKEUP); keyevent 26 toggles screen on cleanly when asleep
                    runRootCmd("input keyevent 26", 4000L);
                }
            }
        }).start();
    }

    public static void hardwareLockScreen(final Context c) {
        new Thread(new Runnable() {
            @Override public void run() {
                PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
                boolean isOn = true;
                try {
                    if (pm != null) {
                        @SuppressWarnings("deprecation")
                        boolean screen = pm.isScreenOn();
                        isOn = screen;
                    }
                } catch (Exception ignored) {}
                if (isOn) {
                    boolean ok = runRootCmd("input keyevent 26", 4000L);
                    ClockLogger.log(c, "screen", ok ? "ok" : "warn",
                            ok ? "Экран заблокирован (root)" : "Не удалось заблокировать экран",
                            ok ? "Отправлена команда блокировки питания" : "Root-команда вернула ошибку");
                }
            }
        }).start();
    }

    public static boolean softReassociateWifiRoot() {
        return runRootCmd("wpa_cli -i wlan0 reassociate >/dev/null 2>&1; ip route flush cache >/dev/null 2>&1", 6000L);
    }

    public static boolean bounceWifiRoot() {
        return runRootCmd("svc wifi disable; sleep 2; svc wifi enable", 12000L);
    }
}
