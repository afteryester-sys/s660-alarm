package ru.afteryester.s660alarm;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.DataOutputStream;
import java.util.Calendar;

/**
 * Schedule evaluation, safe wake/unlock (WakeLock + Keyguard first, root fallback only if still off),
 * debounced root lock, and Wi-Fi self-healing helpers (API 19).
 */
public class PowerHelper {
    private static volatile long lastWakeUpMs = 0L;
    private static volatile long lastLockUpMs = 0L;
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
        cal.setTimeInMillis(TimeSync.nowMs());
        int cur = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        if (s < e) {
            return cur >= s && cur < e;
        }
        return cur >= s || cur < e;
    }

    public static boolean isNightScheduledNow(Context c) {
        TimeSync.ensureLoaded(c);
        SharedPreferences p = Prefs.get(c);
        if (!p.getBoolean(Prefs.KEY_NIGHT_SCHEDULE_ENABLED, false)) return false;
        return isNowInWindow(
                p.getString(Prefs.KEY_NIGHT_START, "23:00"),
                p.getString(Prefs.KEY_NIGHT_END, "07:00")
        );
    }

    public static boolean isScreenOffScheduledNow(Context c) {
        TimeSync.ensureLoaded(c);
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

    @SuppressWarnings("deprecation")
    public static boolean isScreenInteractive(Context c) {
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isScreenOn();
        } catch (Exception e) {
            return true;
        }
    }

    @SuppressWarnings("deprecation")
    public static void dismissKeyguardLegacy(Context c) {
        try {
            KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null) {
                KeyguardManager.KeyguardLock kl = km.newKeyguardLock("s660alarm:unlock");
                kl.disableKeyguard();
            }
        } catch (Throwable ignored) {}
    }

    public static void hardwareWakeAndUnlock(final Context c) {
        final long now = SystemClock.uptimeMillis();
        if (now - lastWakeUpMs < 1200L) return;
        lastWakeUpMs = now;

        final Context appCtx = c.getApplicationContext();

        // Step 1: Root-free hardware wake via WakeLock (reliable on MT6582 KitKat)
        try {
            PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                @SuppressWarnings("deprecation")
                PowerManager.WakeLock wl = pm.newWakeLock(
                        PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                                | PowerManager.ACQUIRE_CAUSES_WAKEUP
                                | PowerManager.ON_AFTER_RELEASE,
                        "s660alarm:wakeup"
                );
                wl.acquire(6000L);
            }
        } catch (Throwable ignored) {}

        // Step 2: Root-free Keyguard dismiss & bring MainActivity forward with FLAG_TURN_SCREEN_ON
        dismissKeyguardLegacy(appCtx);
        try {
            Intent i = new Intent(appCtx, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            i.putExtra(MainActivity.EXTRA_WAKE_NOW, true);
            appCtx.startActivity(i);
        } catch (Throwable ignored) {}

        // Step 3: Only fall back to root keyevent 26 if screen is STILL genuinely off after 650ms
        // (avoids the race where ACQUIRE_CAUSES_WAKEUP wakes the screen and keyevent 26 toggles it right back OFF)
        new Thread(new Runnable() {
            @Override public void run() {
                try { Thread.sleep(650L); } catch (InterruptedException ignored) {}
                if (!isScreenInteractive(appCtx)) {
                    boolean ok = runRootCmd("input keyevent 26", 4000L);
                    ClockLogger.log(appCtx, "screen", ok ? "ok" : "warn",
                            ok ? "Экран разбужен (root)" : "Ошибка пробуждения (root)",
                            ok ? "Резервная команда keyevent 26 выполнена" : "Проверьте права root");
                }
            }
        }).start();
    }

    public static void hardwareLockScreen(final Context c) {
        final long now = SystemClock.uptimeMillis();
        if (now - lastLockUpMs < 1800L) return;
        lastLockUpMs = now;

        final Context appCtx = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                if (!isScreenInteractive(appCtx)) {
                    ClockLogger.log(appCtx, "screen", "info", "Экран уже выключен", "Повторная блокировка не требуется");
                    return;
                }
                boolean ok = runRootCmd("input keyevent 26", 4000L);
                ClockLogger.log(appCtx, "screen", ok ? "ok" : "warn",
                        ok ? "Экран заблокирован (root)" : "Не удалось заблокировать экран",
                        ok ? "Отправлена команда блокировки питания" : "Root-команда вернула ошибку");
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
