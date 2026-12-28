package ru.afteryester.s660alarm;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.List;

public class AlarmHelper {
    private static final int REQ_ALARM = 1001;
    private static final int REQ_SNOOZE = 1002;
    private static final int REQ_OTA = 2001;
    private static final int REQ_BOOT_RETRY = 3001;
    private static final int REQ_WATCHDOG = 3002;

    public static AlarmItem findNextAlarm(List<AlarmItem> list, long nowMs) {
        if (list == null || list.isEmpty()) return null;
        AlarmItem best = null;
        long bestWhen = Long.MAX_VALUE;
        for (AlarmItem a : list) {
            if (a == null || !a.enabled) continue;
            long when = a.computeNextTriggerMillis(nowMs);
            if (when < bestWhen) {
                bestWhen = when;
                best = a;
            }
        }
        return best;
    }

    public static void scheduleAlarm(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent cancelI = new Intent(c, AlarmReceiver.class);
        PendingIntent cancelPi = PendingIntent.getBroadcast(c, REQ_ALARM, cancelI, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(cancelPi);

        List<AlarmItem> list = Prefs.getAlarms(c);
        Prefs.syncLegacyAlarmFromList(c, list);

        TimeSync.ensureLoaded(c);
        long now = TimeSync.nowMs();
        AlarmItem next = findNextAlarm(list, now);
        if (next == null) return;

        long whenWorld = next.computeNextTriggerMillis(now);
        long whenRtc = Math.max(System.currentTimeMillis() + 500L, TimeSync.worldToSystemRtcMs(whenWorld));
        Intent i = new Intent(c, AlarmReceiver.class);
        i.putExtra("alarm_id", next.id);
        i.putExtra("alarm_label", next.label);
        i.putExtra("alarm_sunrise", next.sunrise);
        i.putExtra("alarm_vibrate", next.vibrate);
        i.putExtra("alarm_snooze_min", next.snoozeMin);
        i.putExtra("alarm_ringtone_id", next.ringtoneId);
        i.putExtra("is_snooze", false);

        PendingIntent pi = PendingIntent.getBroadcast(c, REQ_ALARM, i, PendingIntent.FLAG_UPDATE_CURRENT);
        am.setExact(AlarmManager.RTC_WAKEUP, whenRtc, pi);
    }

    public static void scheduleSnooze(Context c, String label, String ringtoneId, boolean sunrise, boolean vibrate, int snoozeMin) {
        int mins = Math.max(1, Math.min(30, snoozeMin));
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(c, AlarmReceiver.class);
        i.putExtra("alarm_label", label != null ? label : "Будильник");
        i.putExtra("alarm_ringtone_id", ringtoneId != null ? ringtoneId : "default");
        i.putExtra("alarm_sunrise", sunrise);
        i.putExtra("alarm_vibrate", vibrate);
        i.putExtra("alarm_snooze_min", mins);
        i.putExtra("is_snooze", true);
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
        long now = TimeSync.nowMs(c);
        AlarmItem next = findNextAlarm(Prefs.getAlarms(c), now);
        if (next == null) return "Выкл";
        long diff = next.computeNextTriggerMillis(now) - now;
        long totalMin = Math.max(1L, diff / 60_000L);
        long dh = totalMin / 60L;
        long dm = totalMin % 60L;
        return String.format("%02d:%02d  (%dч %dм)", next.hour, next.minute, dh, dm);
    }

    public static void scheduleOtaCheck(Context c) {
        SharedPreferences p = Prefs.get(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent i = new Intent(c, OtaCheckReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, REQ_OTA, i, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);

        if (!Prefs.isOtaAutoCheck(c)) return;

        int hours = p.getInt(Prefs.KEY_OTA_INTERVAL_HOURS, 1);
        if (hours < 1) hours = 1;
        long intervalMs = hours * 3600_000L;
        // Use exact alarm on KitKat 4.4.2 and reschedule inside OtaCheckReceiver for guaranteed hourly checks
        am.setExact(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + intervalMs,
                pi
        );
    }

    /** Delayed relaunch safety net in case vendor launcher steals focus right after boot. */
    public static void scheduleBootRetry(Context c, long delayMs) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(c, BootReceiver.class);
        i.setAction(BootReceiver.ACTION_ENSURE_STARTED);
        PendingIntent pi = PendingIntent.getBroadcast(c, REQ_BOOT_RETRY, i, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        am.setExact(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs, pi);
    }

    /** Periodic self-healing watchdog: keeps S660 Clock alive if OS/vendor kills it. */
    public static void scheduleWatchdog(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(c, BootReceiver.class);
        i.setAction(BootReceiver.ACTION_ENSURE_STARTED);
        PendingIntent pi = PendingIntent.getBroadcast(c, REQ_WATCHDOG, i, PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        if (!Prefs.get(c).getBoolean(Prefs.KEY_AUTO_START_BOOT, true)) return;
        long intervalMs = 15L * 60_000L;
        am.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + intervalMs,
                intervalMs,
                pi
        );
    }
}
