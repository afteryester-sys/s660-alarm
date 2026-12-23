package ru.afteryester.s660alarm;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Low-power transient acoustic detector for Lenovo S660 (API 19).
 * Detects finger snaps, double hand claps, or sharp custom sound spikes using 8 kHz mono PCM16.
 * Runs only when explicitly enabled AND (screen sleeping OR in live calibration test).
 */
public class SoundWakeDetector {
    public interface Listener {
        void onTriggered(String mode, int peakLevelPct);
        void onLevelSample(int levelPct, float crest);
    }

    private final AtomicBoolean running = new AtomicBoolean(false);
    private Thread worker;
    private PowerManager.WakeLock wakeLock;
    private volatile String mode = "snap"; // "snap" | "clap" | "any"
    private volatile int sensitivity = 65; // 1..100 (higher = easier to trigger)
    private volatile long lastTriggerUp = 0L;
    private volatile long firstClapUp = 0L;
    private volatile boolean testMode = false;

    public boolean isRunning() {
        return running.get();
    }

    public void updateParams(String newMode, int newSens, boolean isTest) {
        if ("clap".equals(newMode) || "any".equals(newMode)) this.mode = newMode;
        else this.mode = "snap";
        this.sensitivity = Math.max(1, Math.min(100, newSens));
        this.testMode = isTest;
    }

    public synchronized void start(final Context ctx, final Listener listener) {
        if (running.get()) return;
        running.set(true);

        final Context app = ctx.getApplicationContext();
        try {
            PowerManager pm = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "s660alarm:soundwake");
                wakeLock.setReferenceCounted(false);
            }
            if (wakeLock != null && !wakeLock.isHeld()) wakeLock.acquire();
        } catch (Exception ignored) {}

        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                AudioRecord rec = null;
                try {
                    int sr = 8000;
                    int minBuf = AudioRecord.getMinBufferSize(
                            sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                    if (minBuf <= 0) minBuf = 1024;
                    int bufSize = Math.max(minBuf, 1024);
                    rec = new AudioRecord(
                            MediaRecorder.AudioSource.MIC,
                            sr,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            bufSize
                    );
                    if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                        ClockLogger.log(app, "screen", "error", "Микрофон недоступен", "Не удалось запустить AudioRecord");
                        running.set(false);
                        return;
                    }
                    rec.startRecording();
                    short[] frame = new short[256]; // 32 ms @ 8 kHz
                    double noiseFloor = 220.0;
                    long lastMeterUp = 0L;

                    while (running.get()) {
                        int read = rec.read(frame, 0, frame.length);
                        if (read <= 0) {
                            try { Thread.sleep(25L); } catch (InterruptedException ignored) { break; }
                            continue;
                        }
                        double sumSq = 0.0;
                        int peak = 0;
                        for (int i = 0; i < read; i++) {
                            int v = Math.abs(frame[i]);
                            if (v > peak) peak = v;
                            sumSq += (double) frame[i] * frame[i];
                        }
                        double rms = Math.sqrt(sumSq / read);
                        float crest = rms > 1.0 ? (float) (peak / rms) : 1.0f;

                        // Adaptive ambient noise floor
                        if (rms < noiseFloor) {
                            noiseFloor = noiseFloor * 0.85 + rms * 0.15;
                        } else if (rms < noiseFloor * 2.2) {
                            noiseFloor = noiseFloor * 0.992 + rms * 0.008;
                        }
                        noiseFloor = Math.max(120.0, Math.min(4500.0, noiseFloor));

                        int sens = sensitivity; // 1..100
                        double mult = 8.5 - (sens / 100.0) * 5.8;
                        double peakMin = 4200.0 + (100 - sens) * 145.0;
                        double rmsTrig = Math.max(700.0 + (100 - sens) * 26.0, noiseFloor * mult);

                        long nowUp = SystemClock.uptimeMillis();
                        int levelPct = (int) Math.min(100, Math.max(0, (peak / 20000.0) * 100.0));

                        if (testMode && listener != null && nowUp - lastMeterUp >= 90L) {
                            lastMeterUp = nowUp;
                            listener.onLevelSample(levelPct, crest);
                        }

                        if (nowUp - lastTriggerUp < 1100L) continue;

                        boolean hit = false;
                        String curMode = mode;
                        if ("snap".equals(curMode)) {
                            hit = peak >= peakMin && rms >= rmsTrig * 0.65 && crest >= 3.3f;
                        } else if ("clap".equals(curMode)) {
                            boolean single = peak >= peakMin * 0.95 && rms >= rmsTrig * 0.85 && crest >= 2.2f;
                            if (single) {
                                long gap = nowUp - firstClapUp;
                                if (firstClapUp > 0L && gap >= 180L && gap <= 1100L) {
                                    firstClapUp = 0L;
                                    hit = true;
                                } else {
                                    firstClapUp = nowUp;
                                }
                            }
                        } else {
                            hit = peak >= peakMin * 0.85 && rms >= rmsTrig;
                        }

                        if (hit) {
                            lastTriggerUp = nowUp;
                            if (listener != null) listener.onTriggered(curMode, levelPct);
                        }
                    }
                } catch (Throwable t) {
                    ClockLogger.log(app, "screen", "error", "Ошибка детектора звука", String.valueOf(t.getMessage()));
                } finally {
                    if (rec != null) {
                        try { rec.stop(); } catch (Exception ignored) {}
                        try { rec.release(); } catch (Exception ignored) {}
                    }
                    running.set(false);
                    releaseWakeLock();
                }
            }
        }, "s660-sound-wake");
        worker.setPriority(Thread.MIN_PRIORITY + 1);
        worker.start();
    }

    public synchronized void stop() {
        running.set(false);
        if (worker != null) {
            try { worker.interrupt(); } catch (Exception ignored) {}
            worker = null;
        }
        releaseWakeLock();
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            try { wakeLock.release(); } catch (Exception ignored) {}
        }
    }
}
