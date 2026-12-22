package ru.afteryester.s660alarm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class OtaCheckReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context context, Intent intent) {
        if (!Prefs.get(context).getBoolean(Prefs.KEY_OTA_AUTO, true)) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                OtaUpdater.checkAndMaybeInstall(context, true, null);
            }
        }).start();
    }
}
