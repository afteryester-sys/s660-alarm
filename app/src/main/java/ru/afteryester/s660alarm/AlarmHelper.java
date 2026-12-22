package ru.afteryester.s660alarm;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.Calendar;

public class AlarmHelper {
    private static final int REQ_ALARM = 1001;
    private static final int REQ_SNOOZE = 1002;
    private static final int REQ_OTA = 2001;

    public static long computeNextAlarmMillis(int hour, int minute) {
        Calendar now = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.set(Calendar.HOUR_OF_DAY, hour);
        target.set(Calendar.MINUTE, minute);
        target.set(Calendar.SECOND, 0);
        target.set(Calendar.MILLISECOND, 0);
        if (target.getTimeInMillis() <= now.getTimeInMillis() + 1000L) {
            target.add(Calendar.DAY_OF_MONTH, 1);
        }
        return target.getTimeInMillis();
    }

    public static void scheduleAlarm(Context c) {
        SharedPreferences p = Prefs.get(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent i = new Intent(c, AlarmReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, REQ_ALARM, i, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);

        if (!p.getBoolean(Prefs.KEY_ALARM_ENABLED, false)) return;

        int h = p.getInt(Prefs.KEY_ALARM_HOUR, 7);
        int m = p.getInt(Prefs.KEY_ALARM_MIN, 30);
        long when = computeNextAlarmMillis(h, m);
        am.setExact(AlarmManager.RTC_WAKEUP, when, pi);
    }

    public static void scheduleSnooze(Context c) {
        SharedPreferences p = Prefs.get(c);
        int mins = p.getInt(Prefs.KEY_ALARM_SNOOZE_MIN, 5);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(c, AlarmReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, REQ_SNOOZE, i, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        am.setExact(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + mins * 60_000L, pi);
    }

    public static void cancelSnooze(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(c, AlarmReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, REQ_SNOOZE, i, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
    }

    public static String getCountdownText(Context c) {
        SharedPreferences p = Prefs.get(c);
        if (!p.getBoolean(Prefs.KEY_ALARM_ENABLED, false)) return "Выкл";
        int h = p.getInt(Prefs.KEY_ALARM_HOUR, 7);
        int m = p.getInt(Prefs.KEY_ALARM_MIN, 30);
        long diff = computeNextAlarmMillis(h, m) - System.currentTimeMillis();
        long totalMin = Math.max(1L, diff / 60_000L);
        long dh = totalMin / 60L;
        long dm = totalMin % 60L;
        return String.format("%02d:%02d  (%dч %dм)", h, m, dh, dm);
    }

    public static void scheduleOtaCheck(Context c) {
        SharedPreferences p = Prefs.get(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent i = new Intent(c, OtaCheckReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, REQ_OTA, i, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);

        if (!p.getBoolean(Prefs.KEY_OTA_AUTO, true)) return;

        int hours = p.getInt(Prefs.KEY_OTA_INTERVAL_HOURS, 6);
        if (hours < 1) hours = 1;
        long intervalMs = hours * 3600_000L;
        am.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + intervalMs,
                intervalMs,
                pi
        );
    }
}
