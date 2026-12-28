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
        boolean isBoot = Intent.ACTION_BOOT_COMPLETED.equals(action)
                || (action != null && action.contains("QUICKBOOT_POWERON"));
        boolean isUnlock = Intent.ACTION_USER_PRESENT.equals(action);
        boolean autoStart = Prefs.get(context).getBoolean(Prefs.KEY_AUTO_START_BOOT, true);

        AlarmHelper.scheduleAlarm(context);
        AlarmHelper.scheduleOtaCheck(context);
        AlarmHelper.scheduleWatchdog(context);
        ClockSyncService.ensureStarted(context);

        if (isBoot) {
            ClockLogger.log(context, "boot", "ok", "Телефон загружен", "Запуск S660 Clock после перезагрузки");
        } else if (isReplaced) {
            ClockLogger.log(context, "ota", "ok", "Приложение обновлено",
                    "Версия v" + OtaUpdater.getLocalVersionName(context));
        }

        if (isReplaced || (autoStart && (isBoot || isRetry || isUnlock))) {
            boolean anyFg = MainActivity.isInForeground()
                    || SettingsActivity.isInForeground()
                    || AlarmRingActivity.isRinging();
            boolean screenOn = PowerHelper.isScreenInteractive(context);
            if (isReplaced || (!anyFg && (!isRetry || screenOn))) {
                launchMain(context);
                if (isRetry && !anyFg && screenOn) {
                    ClockLogger.log(context, "boot", "warn", "Автовосстановление часов",
                            "Возврат на главный экран сторожевым таймером");
                }
            }
            if (!isRetry && !isUnlock) {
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
