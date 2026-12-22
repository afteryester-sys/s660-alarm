package ru.afteryester.s660alarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    public static final String ACTION_ENSURE_STARTED = "ru.afteryester.s660alarm.ACTION_ENSURE_STARTED";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent != null ? intent.getAction() : "";
        boolean isReplaced = Intent.ACTION_MY_PACKAGE_REPLACED.equals(action);
        boolean isRetry = ACTION_ENSURE_STARTED.equals(action);
        boolean autoStart = Prefs.get(context).getBoolean(Prefs.KEY_AUTO_START_BOOT, true);

        AlarmHelper.scheduleAlarm(context);
        AlarmHelper.scheduleOtaCheck(context);

        if (isReplaced || autoStart) {
            boolean anyFg = MainActivity.isInForeground()
                    || SettingsActivity.isInForeground()
                    || AlarmRingActivity.isRinging();
            if (isReplaced || !anyFg) {
                launchMain(context);
            }
            // Vendor launchers on MTK Android 4.4 sometimes steal focus shortly after boot
            if (!isRetry) {
                AlarmHelper.scheduleBootRetry(context, 7000L);
            }
        }
    }

    private void launchMain(Context context) {
        try {
            Intent launch = new Intent(context, MainActivity.class);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            context.startActivity(launch);
        } catch (Exception ignored) {}
    }
}
