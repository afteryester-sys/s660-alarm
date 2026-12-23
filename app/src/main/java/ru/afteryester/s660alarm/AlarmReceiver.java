package ru.afteryester.s660alarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import java.util.List;

public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            PowerManager.WakeLock wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "s660alarm:ring"
            );
            wl.acquire(18_000L);
        }

        boolean isSnooze = intent != null && intent.getBooleanExtra("is_snooze", false);
        String alarmId = intent != null ? intent.getStringExtra("alarm_id") : null;
        String label = intent != null ? intent.getStringExtra("alarm_label") : "Подъём!";
        String ringtoneId = intent != null ? intent.getStringExtra("alarm_ringtone_id") : "default";
        boolean sunrise = intent == null || intent.getBooleanExtra("alarm_sunrise", true);
        boolean vibrate = intent == null || intent.getBooleanExtra("alarm_vibrate", true);
        int snoozeMin = intent != null ? intent.getIntExtra("alarm_snooze_min", 9) : 9;

        // If one-time alarm (days empty), disable it automatically and sync to site
        if (!isSnooze && alarmId != null && alarmId.length() > 0) {
            List<AlarmItem> list = Prefs.getAlarms(context);
            boolean modified = false;
            for (AlarmItem a : list) {
                if (alarmId.equals(a.id) && (a.days == null || a.days.isEmpty())) {
                    a.enabled = false;
                    modified = true;
                }
            }
            if (modified) {
                Prefs.setAlarmsInternal(context, list);
                Prefs.markConfigDirty(context);
            }
        }

        // Re-schedule next upcoming alarm
        AlarmHelper.scheduleAlarm(context);

        Intent ring = new Intent(context, AlarmRingActivity.class);
        ring.putExtra("alarm_id", alarmId != null ? alarmId : "");
        ring.putExtra("alarm_label", label != null ? label : "Подъём!");
        ring.putExtra("alarm_ringtone_id", ringtoneId != null ? ringtoneId : "default");
        ring.putExtra("alarm_sunrise", sunrise);
        ring.putExtra("alarm_vibrate", vibrate);
        ring.putExtra("alarm_snooze_min", snoozeMin);
        ring.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        context.startActivity(ring);
    }
}
