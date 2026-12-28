package ru.afteryester.s660alarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

public class OtaCheckReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context context, Intent intent) {
        if (!Prefs.isOtaAutoCheck(context)) return;
        final boolean autoInstall = Prefs.isOtaAutoUpdate(context);
        final PendingResult pending = goAsync();
        final Context appCtx = context.getApplicationContext();
        // Always reschedule next exact hourly check immediately
        AlarmHelper.scheduleOtaCheck(appCtx);
        PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
        final PowerManager.WakeLock wl = pm != null
                ? pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "s660alarm:ota")
                : null;
        if (wl != null) {
            try { wl.acquire(120_000L); } catch (Exception ignored) {}
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    ClockLogger.log(appCtx, "ota", "info", "Автопроверка обновлений", autoInstall ? "Режим: автоустановка" : "Режим: только поиск");
                    OtaUpdater.checkAndMaybeInstall(appCtx, autoInstall, null);
                } finally {
                    if (wl != null && wl.isHeld()) {
                        try { wl.release(); } catch (Exception ignored) {}
                    }
                    try { pending.finish(); } catch (Exception ignored) {}
                }
            }
        }).start();
    }
}
