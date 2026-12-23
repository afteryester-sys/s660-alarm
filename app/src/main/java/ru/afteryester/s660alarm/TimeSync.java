package ru.afteryester.s660alarm;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

/**
 * Software world-time synchronization against afteryester.ru (NTP-synced VPS).
 *
 * Computes offsetMs = worldNowMs - System.currentTimeMillis() using RTT midpoint
 * (similar to SNTP, without requiring root or triggering KingoRoot prompts).
 * Persists the offset in SharedPreferences so the clock stays accurate across reboots
 * even before the first heartbeat returns.
 */
public final class TimeSync {
    public static final String KEY_OFFSET_MS = "time_sync_offset_ms";
    public static final String KEY_SYNCED_AT = "time_sync_last_at";
    public static final String KEY_LAST_RTT_MS = "time_sync_last_rtt_ms";

    private static final long MIN_VALID_EPOCH_MS = 1_600_000_000_000L; // 2020-09-13
    private static final long MAX_ABS_OFFSET_MS = 24L * 3600L * 1000L;  // +/- 24h guard
    private static final long MAX_GOOD_RTT_MS = 4000L;
    private static final long SNAP_DIFF_MS = 1500L;
    private static final long RESCHEDULE_DIFF_MS = 2000L;
    private static final long PERSIST_DIFF_MS = 250L;

    private static volatile boolean loaded = false;
    private static volatile long offsetMs = 0L;
    private static volatile long persistedOffsetMs = 0L;
    private static volatile long lastSyncWallMs = 0L;
    private static volatile long lastRttMs = -1L;

    private TimeSync() {}

    public static void ensureLoaded(Context c) {
        if (loaded || c == null) return;
        synchronized (TimeSync.class) {
            if (loaded) return;
            try {
                SharedPreferences p = Prefs.get(c);
                long saved = p.getLong(KEY_OFFSET_MS, 0L);
                if (Math.abs(saved) <= MAX_ABS_OFFSET_MS) {
                    offsetMs = saved;
                    persistedOffsetMs = saved;
                }
                lastSyncWallMs = p.getLong(KEY_SYNCED_AT, 0L);
                lastRttMs = p.getLong(KEY_LAST_RTT_MS, -1L);
            } catch (Throwable ignored) {}
            loaded = true;
        }
    }

    /** Current NTP-synced world epoch millis (zero-alloc, safe in onDraw). */
    public static long nowMs() {
        return System.currentTimeMillis() + offsetMs;
    }

    /** Ensures persisted offset is loaded, then returns synced world epoch millis. */
    public static long nowMs(Context c) {
        ensureLoaded(c);
        return System.currentTimeMillis() + offsetMs;
    }

    public static long getOffsetMs() {
        return offsetMs;
    }

    public static long getOffsetMs(Context c) {
        ensureLoaded(c);
        return offsetMs;
    }

    public static long getLastRttMs() {
        return lastRttMs;
    }

    public static long getLastSyncWallMs() {
        return lastSyncWallMs;
    }

    /** Converts a synced world timestamp to Android system RTC time for AlarmManager. */
    public static long worldToSystemRtcMs(long worldMs) {
        return worldMs - offsetMs;
    }

    public static String formatOffset(long ms) {
        String sign = ms >= 0L ? "+" : "-";
        double sec = Math.abs(ms) / 1000.0;
        return String.format(Locale.US, "%s%.1f с", sign, sec);
    }

    /**
     * Applies one HTTP heartbeat time sample using midpoint RTT estimation.
     *
     * @param serverNowMs Server epoch millis right before responding
     * @param t0WallMs    Client System.currentTimeMillis() right before request
     * @param t0MonoMs    Client SystemClock.elapsedRealtime() right before request
     * @param t1MonoMs    Client SystemClock.elapsedRealtime() right after response
     * @return true if the sample was accepted
     */
    public static boolean applyServerSample(Context c, long serverNowMs, long t0WallMs, long t0MonoMs, long t1MonoMs) {
        if (c == null || serverNowMs < MIN_VALID_EPOCH_MS) return false;
        long rttMs = t1MonoMs - t0MonoMs;
        if (rttMs < 0L || rttMs > MAX_GOOD_RTT_MS) return false;

        long sampleOffset = serverNowMs - (t0WallMs + (rttMs / 2L));
        if (Math.abs(sampleOffset) > MAX_ABS_OFFSET_MS) return false;

        ensureLoaded(c);
        boolean firstSync = (lastSyncWallMs == 0L);
        long prevOffset = offsetMs;
        long nextOffset;

        if (firstSync || Math.abs(sampleOffset - prevOffset) >= SNAP_DIFF_MS) {
            nextOffset = sampleOffset;
        } else if (lastRttMs > 0L && rttMs < lastRttMs) {
            // Favor lower-RTT samples slightly more
            nextOffset = Math.round(prevOffset * 0.55 + sampleOffset * 0.45);
        } else {
            nextOffset = Math.round(prevOffset * 0.75 + sampleOffset * 0.25);
        }

        offsetMs = nextOffset;
        lastRttMs = rttMs;
        lastSyncWallMs = t0WallMs;

        boolean needPersist = firstSync || Math.abs(nextOffset - persistedOffsetMs) >= PERSIST_DIFF_MS;
        if (needPersist) {
            persistedOffsetMs = nextOffset;
            try {
                Prefs.get(c).edit()
                        .putLong(KEY_OFFSET_MS, nextOffset)
                        .putLong(KEY_SYNCED_AT, lastSyncWallMs)
                        .putLong(KEY_LAST_RTT_MS, rttMs)
                        .commit();
            } catch (Throwable ignored) {}
        }

        long delta = Math.abs(nextOffset - prevOffset);
        if (delta >= RESCHEDULE_DIFF_MS || (firstSync && Math.abs(nextOffset) >= RESCHEDULE_DIFF_MS)) {
            try {
                AlarmHelper.scheduleAlarm(c);
            } catch (Throwable ignored) {}
        }

        if ((firstSync && Math.abs(nextOffset) >= 1500L) || delta >= 5000L) {
            try {
                ClockLogger.log(c, "sync", "ok", "Время синхронизировано",
                        "Поправка " + formatOffset(nextOffset) + " (пинг " + rttMs + " мс)");
            } catch (Throwable ignored) {}
        }
        return true;
    }
}
