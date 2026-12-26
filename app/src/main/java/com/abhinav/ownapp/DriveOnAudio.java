package com.abhinav.ownapp;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressWarnings("all")
public class DriveOnAudio {

    private static final int STATE_OFF      = 0;
    private static final int STATE_STARTING = 1;
    private static final int STATE_RUNNING  = 2;
    private static final int STATE_STOPPING = 3;

    // Fast 2048-entry Sine LUT (eliminates ~150,000 Math.sin calls/sec)
    private static final int SIN_SIZE = 2048;
    private static final int SIN_MASK = SIN_SIZE - 1;
    private static final double TWO_PI = Math.PI * 2.0;
    private static final double RAD_TO_IDX = SIN_SIZE / TWO_PI;
    private static final double[] SIN_LUT = new double[SIN_SIZE];

    static {
        for (int i = 0; i < SIN_SIZE; i++) {
            SIN_LUT[i] = Math.sin((i * TWO_PI) / SIN_SIZE);
        }
    }

    private static double fastSin(double rad) {
        return SIN_LUT[((int) (rad * RAD_TO_IDX)) & SIN_MASK];
    }

    private static double fastTanh(double x) {
        if (x > 3.0) return 1.0;
        if (x < -3.0) return -1.0;
        double x2 = x * x;
        return x * (27.0 + x2) / (27.0 + 9.0 * x2);
    }

    private volatile boolean soundEnabled = true;
    private volatile boolean vibrationEnabled = true;
    private volatile boolean streamAlive = false;
    private volatile boolean paused = true;
    private volatile boolean released = false;

    private ExecutorService sfxExecutor;
    private ToneGenerator toneGenerator;
    private final Vibrator vibrator;

    // Continuous Audio Stream State
    private volatile int engineState = STATE_OFF;
    private volatile int stateSampleCounter = 0;
    private volatile int currentVehicleModel = DriveOnCar.MODEL_SPORTS_GT;
    private volatile float targetRpm = 850f;
    private volatile float currentThrottle = 0f;
    private Thread engineThread;

    private long lastScreechTime = 0;
    private long lastBrakeTime = 0;
    private long lastNitroTime = 0;
    private long lastCrashTime = 0;

    public DriveOnAudio(Context context) {
        this.vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        try {
            this.sfxExecutor = Executors.newFixedThreadPool(2);
            this.toneGenerator = new ToneGenerator(AudioManager.STREAM_MUSIC, 55);
        } catch (Exception e) {
            this.sfxExecutor = null;
            this.toneGenerator = null;
        }
        // Deferred: audio stream starts cleanly when gameplay/engine starts (zero launch stall)
    }

    private synchronized void ensureHotAudioStream() {
        if (released) return;
        if (streamAlive && engineThread != null && engineThread.isAlive()) return;
        streamAlive = true;
        engineThread = new Thread(this::runContinuousEngineLoop, "DriveOnEngineAudio");
        engineThread.setPriority(Thread.NORM_PRIORITY + 1);
        engineThread.start();
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
        if (!paused && soundEnabled && engineState != STATE_OFF) {
            ensureHotAudioStream();
        }
    }

    public void setSoundEnabled(boolean enabled) {
        this.soundEnabled = enabled;
    }

    public void setVibrationEnabled(boolean enabled) {
        this.vibrationEnabled = enabled;
    }

    public synchronized void release() {
        released = true;
        paused = true;
        streamAlive = false;
        engineState = STATE_OFF;
        if (engineThread != null) {
            engineThread.interrupt();
            engineThread = null;
        }
        if (sfxExecutor != null) { sfxExecutor.shutdownNow(); sfxExecutor = null; }
        if (toneGenerator != null) { toneGenerator.release(); toneGenerator = null; }
    }

    /**
     * Triggers an immediate vehicle-specific Engine Ignition sequence.
     */
    public void startEngineIgnition(int vehicleModel) {
        if (released) return;
        this.currentVehicleModel = vehicleModel;
        this.stateSampleCounter = 0;
        this.engineState = STATE_STARTING;
        ensureHotAudioStream();
        vibrateOneShot(65, 210);
    }

    /**
     * Triggers an immediate vehicle-specific Engine Shutdown sequence.
     */
    public void stopEngineLoop() {
        if (released) return;
        if (this.engineState != STATE_OFF) {
            this.stateSampleCounter = 0;
            this.engineState = STATE_STOPPING;
            ensureHotAudioStream();
            vibrateOneShot(45, 150);
        }
    }

    /**
     * Instantly switches the active vehicle sound profile (with a subtle signature rev flare).
     */
    public void switchVehicleImmediate(int newVehicleModel) {
        if (released) return;
        this.currentVehicleModel = newVehicleModel;
        if (this.engineState == STATE_RUNNING) {
            this.stateSampleCounter = 5500;
            this.engineState = STATE_STARTING;
            ensureHotAudioStream();
        }
    }

    public void updateEngineTelemetry(int vehicleModel, float speedKmh, int gear, boolean throttle, boolean boosting) {
        this.currentVehicleModel = vehicleModel;
        if (this.engineState == STATE_OFF || this.engineState == STATE_STOPPING) return;

        float gearMaxSpd = Math.max(32f, gear * 44f);
        float gearRatio = Math.min(1.25f, Math.max(0f, speedKmh / gearMaxSpd));
        float idleRpm = (vehicleModel == DriveOnCar.MODEL_HEAVY_TRUCK) ? 620f
                : (vehicleModel == DriveOnCar.MODEL_SUPERBIKE ? 1300f
                : (vehicleModel == DriveOnCar.MODEL_HELICOPTER ? 1500f : 820f));
        float maxRpm = (vehicleModel == DriveOnCar.MODEL_HEAVY_TRUCK) ? 2800f
                : (vehicleModel == DriveOnCar.MODEL_SUPERBIKE ? 9500f
                : (vehicleModel == DriveOnCar.MODEL_HELICOPTER ? 4500f : 6200f));

        float calcRpm = idleRpm + gearRatio * (maxRpm - idleRpm);
        if (throttle) calcRpm += (maxRpm - idleRpm) * 0.14f;
        if (boosting) calcRpm *= 1.18f;

        this.targetRpm = calcRpm;
        this.currentThrottle = (throttle || boosting) ? 1.0f : 0.25f;
    }

    private void runContinuousEngineLoop() {
        final int sampleRate = 22050;
        final double twoPiOverSr = TWO_PI / sampleRate;
        final int chunkSamples = 512; // ~23ms low-latency buffer with lower write overhead
        int minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufferBytes = Math.max(minBuf, chunkSamples * 4);

        AudioTrack track = null;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build())
                        .setBufferSizeInBytes(bufferBytes)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build();
            } else {
                track = new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        bufferBytes, AudioTrack.MODE_STREAM);
            }

            boolean trackPlaying = false;
            short[] buffer = new short[chunkSamples];
            double phase = 0.0, subPhase = 0.0, auxPhase = 0.0, crankPhase = 0.0;
            float smoothRpm = 850f, smoothLoad = 0.3f;
            double lpState1 = 0.0, lpState2 = 0.0, heliWindLp = 0.0;
            long rng = 0x12345678L;

            while (streamAlive && !Thread.currentThread().isInterrupted()) {
                if (paused || !soundEnabled || engineState == STATE_OFF) {
                    if (trackPlaying) {
                        try { track.pause(); track.flush(); } catch (Exception ignored) {}
                        trackPlaying = false;
                    }
                    Thread.sleep(45);
                    continue;
                }

                if (!trackPlaying) {
                    track.play();
                    trackPlaying = true;
                }

                int model = currentVehicleModel;
                for (int i = 0; i < chunkSamples; i++) {
                    rng ^= (rng << 13); rng ^= (rng >>> 17); rng ^= (rng << 5);
                    double whiteNoise = ((rng & 0xFFFF) * (1.0 / 32768.0)) - 1.0;

                    int state = engineState;
                    double sample = 0.0;

                    if (state == STATE_OFF) {
                        buffer[i] = 0;
                        continue;
                    } else if (state == STATE_STARTING) {
                        int step = stateSampleCounter++;
                        int totalStartSamples = (model == DriveOnCar.MODEL_HELICOPTER) ? 16500
                                : (model == DriveOnCar.MODEL_HEAVY_TRUCK ? 15000 : 11500);

                        if (step >= totalStartSamples) {
                            engineState = STATE_RUNNING;
                        } else {
                            double p = (double) step / totalStartSamples;
                            if (model == DriveOnCar.MODEL_HELICOPTER) {
                                double tickGate = (p < 0.35 && ((step / 420) % 2 == 0)) ? Math.exp(-((step % 420) * (1.0 / 80.0))) : 0.0;
                                double igniterTick = whiteNoise * tickGate * 0.55;

                                double spoolHz = 280.0 + p * Math.sqrt(p) * 920.0;
                                subPhase += spoolHz * twoPiOverSr;
                                double turbineWhine = fastSin(subPhase) * (0.18 + 0.25 * p);

                                double rotorHz = 2.5 + p * p * 11.5;
                                phase += rotorHz * twoPiOverSr;
                                double bp = 0.5 + 0.5 * fastSin(phase);
                                double bp2 = bp * bp;
                                double bladePulse = bp2 * bp2 * bp;
                                auxPhase += 52.0 * twoPiOverSr;
                                heliWindLp += 0.12 * (whiteNoise - heliWindLp);
                                double rotorSlap = (fastSin(auxPhase) * 0.9 + heliWindLp * 1.4) * bladePulse * p;

                                sample = (igniterTick + turbineWhine + rotorSlap) * 0.55;
                            } else if (model == DriveOnCar.MODEL_SUPERBIKE) {
                                if (p < 0.32) {
                                    crankPhase += 11.0 * twoPiOverSr;
                                    double sCrank = fastSin(crankPhase);
                                    double crankMod = 0.4 + 0.6 * (sCrank > 0.0 ? sCrank : 0.0);
                                    phase += 135.0 * twoPiOverSr;
                                    sample = (fastSin(phase) + fastSin(phase * 2.0) * 0.5 + whiteNoise * 0.2) * crankMod * 0.38;
                                } else {
                                    double revP = (p - 0.32) * (1.0 / 0.68);
                                    double flare = fastSin(revP * Math.PI);
                                    double hz = 75.0 + flare * 130.0;
                                    phase += hz * twoPiOverSr;
                                    double scream = fastSin(phase) + 0.7 * fastSin(phase * 2.0) + 0.45 * fastSin(phase * 3.0);
                                    sample = fastTanh((scream + whiteNoise * 0.3) * (1.8 + flare)) * 0.45;
                                }
                            } else if (model == DriveOnCar.MODEL_HEAVY_TRUCK) {
                                if (p < 0.48) {
                                    crankPhase += 4.2 * twoPiOverSr;
                                    double sCrank = fastSin(crankPhase);
                                    double cPos = sCrank > 0.0 ? sCrank : 0.0;
                                    double comp = 0.3 + 0.7 * (cPos * cPos);
                                    phase += (42.0 + 12.0 * sCrank) * twoPiOverSr;
                                    sample = fastTanh((fastSin(phase) * 2.2 + whiteNoise * 0.35) * comp) * 0.48;
                                } else {
                                    double revP = (p - 0.48) * (1.0 / 0.52);
                                    double flare = fastSin(revP * Math.PI);
                                    double hz = 24.0 + flare * 28.0;
                                    phase += hz * twoPiOverSr;
                                    subPhase += (650.0 + flare * 550.0) * twoPiOverSr;
                                    double diesel = fastSin(phase) + 0.8 * fastSin(phase * 0.5) + fastSin(subPhase) * 0.15;
                                    sample = fastTanh((diesel + whiteNoise * 0.45) * 2.1) * 0.46;
                                }
                            } else {
                                if (p < 0.38) {
                                    crankPhase += 7.5 * twoPiOverSr;
                                    double sCrank = fastSin(crankPhase);
                                    double crankMod = 0.35 + 0.65 * (sCrank > 0.0 ? sCrank : 0.0);
                                    phase += 64.0 * twoPiOverSr;
                                    sample = (fastTanh(fastSin(phase) * 2.4) + whiteNoise * 0.25) * crankMod * 0.42;
                                } else {
                                    double revP = (p - 0.38) * (1.0 / 0.62);
                                    double flare = fastSin(revP * Math.PI);
                                    double hz = 42.0 + flare * 68.0;
                                    phase += hz * twoPiOverSr;
                                    double v8 = fastSin(phase) + 0.65 * fastSin(phase * 2.0) + 0.55 * fastSin(phase * 0.5);
                                    sample = fastTanh((v8 + whiteNoise * 0.45) * (1.9 + flare)) * 0.45;
                                }
                            }
                        }
                    } else if (state == STATE_STOPPING) {
                        int step = stateSampleCounter++;
                        int totalStopSamples = (model == DriveOnCar.MODEL_HELICOPTER) ? 14000
                                : (model == DriveOnCar.MODEL_HEAVY_TRUCK ? 12000 : 8500);

                        if (step >= totalStopSamples) {
                            engineState = STATE_OFF;
                            buffer[i] = 0;
                            continue;
                        } else {
                            double p = (double) step / totalStopSamples;
                            double decay = 1.0 - p;

                            if (model == DriveOnCar.MODEL_HELICOPTER) {
                                double spoolHz = 1100.0 - Math.sqrt(p) * 860.0;
                                subPhase += spoolHz * twoPiOverSr;
                                double whine = fastSin(subPhase) * 0.28 * decay;

                                double rotorHz = 14.0 * (decay * decay) + 1.5;
                                phase += rotorHz * twoPiOverSr;
                                double bp = 0.5 + 0.5 * fastSin(phase);
                                double bp2 = bp * bp;
                                double bladePulse = bp2 * bp2 * bp;
                                auxPhase += 48.0 * twoPiOverSr;
                                heliWindLp += 0.10 * (whiteNoise - heliWindLp);
                                double slap = (fastSin(auxPhase) * 0.8 + heliWindLp * 1.3) * bladePulse * decay;

                                sample = (whine + slap) * 0.55;
                            } else if (model == DriveOnCar.MODEL_HEAVY_TRUCK) {
                                if (p < 0.45) {
                                    double dpVal = p * (1.0 / 0.45);
                                    double hz = 26.0 * (1.0 - dpVal * 0.75);
                                    phase += hz * twoPiOverSr;
                                    double shudder = fastSin(phase) * (1.0 - dpVal);
                                    sample = fastTanh((shudder + whiteNoise * 0.3) * 2.2) * 0.45;
                                } else {
                                    double hp = (p - 0.45) * (1.0 / 0.55);
                                    double hissEnv = fastSin(hp * Math.PI) * (1.0 - hp * 0.5);
                                    lpState1 += 0.45 * (whiteNoise - lpState1);
                                    sample = lpState1 * hissEnv * 0.48;
                                }
                            } else if (model == DriveOnCar.MODEL_SUPERBIKE) {
                                double hz = 85.0 * (decay * decay) + 12.0;
                                phase += hz * twoPiOverSr;
                                double click = (p > 0.82 && p < 0.86) ? whiteNoise * 0.7 : 0.0;
                                sample = (fastSin(phase) * decay * 0.4 + click) * 0.45;
                            } else {
                                double hz = 48.0 * (decay * Math.sqrt(decay)) + 10.0;
                                phase += hz * twoPiOverSr;
                                double pop = ((p > 0.25 && p < 0.30) || (p > 0.52 && p < 0.56)) ? whiteNoise * 0.85 : 0.0;
                                double burble = fastSin(phase) + 0.6 * fastSin(phase * 0.5) + pop;
                                sample = fastTanh(burble * 1.9) * decay * 0.44;
                            }
                        }
                    } else {
                        // STATE_RUNNING: Continuous Real-Time Synthesis
                        smoothRpm += (targetRpm - smoothRpm) * 0.0045f;
                        smoothLoad += (currentThrottle - smoothLoad) * 0.006f;

                        if (model == DriveOnCar.MODEL_HELICOPTER) {
                            double normRpm = (smoothRpm - 1400.0) * (1.0 / 3100.0);
                            if (normRpm < 0.0) normRpm = 0.0; else if (normRpm > 1.5) normRpm = 1.5;
                            double mainRotorHz = 12.5 + normRpm * 6.5;
                            double tailRotorHz = mainRotorHz * 5.25;
                            double turbineHz   = 980.0 + normRpm * 680.0;

                            phase += mainRotorHz * twoPiOverSr;
                            if (phase > TWO_PI * 100.0) phase -= TWO_PI * 100.0;

                            subPhase += tailRotorHz * twoPiOverSr;
                            if (subPhase > TWO_PI * 100.0) subPhase -= TWO_PI * 100.0;

                            auxPhase += turbineHz * twoPiOverSr;
                            if (auxPhase > TWO_PI * 100.0) auxPhase -= TWO_PI * 100.0;

                            double bp = 0.5 + 0.5 * fastSin(phase);
                            double bp2 = bp * bp;
                            double bladeEnv = bp2 * bp2 * bp2;
                            double subThump = fastSin(phase * 3.0) * 0.95 + fastSin(phase * 4.0) * 0.55;

                            heliWindLp += 0.14 * (whiteNoise - heliWindLp);
                            double vortexSlap = (subThump + heliWindLp * (1.3 + smoothLoad * 0.6)) * (0.22 + 0.78 * bladeEnv);

                            double tailBuzz = fastTanh(fastSin(subPhase) * 1.6) * 0.18;
                            double jetWhine = fastSin(auxPhase) * 0.09;

                            sample = fastTanh((vortexSlap * 1.35 + tailBuzz + jetWhine) * (0.75 + smoothLoad * 0.35)) * 0.58;
                        } else {
                            double baseHz = 24.0 + (smoothRpm * (86.0 / 6200.0));
                            double lpfAlpha = 0.11 + smoothLoad * 0.09;
                            if (model == DriveOnCar.MODEL_HEAVY_TRUCK) {
                                baseHz = 18.0 + (smoothRpm * (44.0 / 2800.0));
                                lpfAlpha = 0.08 + smoothLoad * 0.06;
                            } else if (model == DriveOnCar.MODEL_SUPERBIKE) {
                                baseHz = 36.0 + (smoothRpm * (145.0 / 9500.0));
                                lpfAlpha = 0.16 + smoothLoad * 0.12;
                            } else if (model == DriveOnCar.MODEL_BUGGY_RAID) {
                                baseHz = 26.0 + (smoothRpm * (82.0 / 6200.0));
                                lpfAlpha = 0.12 + smoothLoad * 0.08;
                            }

                            phase += baseHz * twoPiOverSr;
                            subPhase += (baseHz * 0.5) * twoPiOverSr;
                            if (phase > TWO_PI * 100.0) phase -= TWO_PI * 100.0;
                            if (subPhase > TWO_PI * 100.0) subPhase -= TWO_PI * 100.0;

                            double cyl1 = fastSin(phase);
                            double subBurble = fastSin(subPhase) * (model == DriveOnCar.MODEL_SUPERBIKE ? 0.25 : 0.75);
                            double firingGate = 0.55 + 0.45 * (cyl1 > 0.0 ? cyl1 : 0.0);

                            double rawExhaust = (cyl1 + fastSin(phase * 2.0 + 0.4) * 0.65 + subBurble) * (0.7 + smoothLoad * 0.5)
                                    + (whiteNoise * firingGate * (0.55 + smoothLoad * 0.65));
                            lpState1 += lpfAlpha * (fastTanh(rawExhaust * 1.6) - lpState1);
                            lpState2 += lpfAlpha * (lpState1 - lpState2);
                            sample = lpState2 * (0.18 + smoothLoad * 0.16);
                        }
                    }

                    if (sample > 0.95) sample = 0.95;
                    else if (sample < -0.95) sample = -0.95;
                    buffer[i] = (short) (sample * 22000);
                }
                track.write(buffer, 0, chunkSamples);
            }
        } catch (Exception ignored) {
        } finally {
            if (track != null) {
                try { track.stop(); track.release(); } catch (Exception ignored) {}
            }
        }
    }

    public void vibrateTap() { vibrateOneShot(16, 120); }
    public void vibrateDrift() { vibrateOneShot(14, 65); }
    public void vibrateCrash(float intensity) {
        if (!vibrationEnabled || vibrator == null || !vibrator.hasVibrator()) return;
        vibrateOneShot(Math.min(150, Math.max(30, (int) (intensity * 100f))), 245);
    }

    private void vibrateOneShot(int durationMs, int amplitude) {
        if (!vibrationEnabled || vibrator == null || !vibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, Math.min(255, Math.max(1, amplitude))));
            } else vibrator.vibrate(durationMs);
        } catch (Exception ignored) {}
    }

    public void playClickBeep() {
        if (soundEnabled && toneGenerator != null && sfxExecutor != null && !sfxExecutor.isShutdown()) {
            sfxExecutor.execute(() -> { try { toneGenerator.startTone(ToneGenerator.TONE_PROP_ACK, 35); } catch (Exception ignored) {} });
        }
    }

    public void playGearShift(final int newGear) {
        if (!soundEnabled || sfxExecutor == null) return;
        vibrateOneShot(22, 165);
        playPcmSound(sfxExecutor, 85, (i, numSamples, sampleRate, noise) -> {
            double t = (double) i / sampleRate, p = (double) i / numSamples;
            return fastTanh((fastSin(TWO_PI * 120.0 * t) + noise * 0.5) * 1.8) * Math.exp(-p * 5.0) * 0.42;
        });
    }

    public void playBrakeSound(final float speedKmh) {
        long now = System.currentTimeMillis();
        if (!soundEnabled || sfxExecutor == null || speedKmh < 12f || now - lastBrakeTime < 140) return;
        lastBrakeTime = now;
        final double gain = Math.min(0.38, 0.14 + (speedKmh / 240.0) * 0.24);
        playPcmSound(sfxExecutor, 115, (i, numSamples, sampleRate, noise) -> {
            double p = (double) i / numSamples;
            return (fastSin(TWO_PI * (2050.0 - 220.0 * p) * ((double) i / sampleRate)) * 0.35 + noise * 0.65) * fastSin(p * Math.PI) * gain;
        });
    }

    public void playCarHorn(final int carModel) {
        if (!soundEnabled || sfxExecutor == null) return;
        vibrateOneShot(45, 160);
        playPcmSound(sfxExecutor, 220, (i, numSamples, sampleRate, noise) -> {
            double t = (double) i / sampleRate, p = (double) i / numSamples;
            double env = (p < 0.08) ? (p / 0.08) : ((p > 0.85) ? ((1.0 - p) / 0.15) : 1.0);
            double f1 = (carModel == DriveOnCar.MODEL_HEAVY_TRUCK) ? 185.0 : (carModel == DriveOnCar.MODEL_SUPERBIKE ? 560.0 : 410.0);
            double f2 = (carModel == DriveOnCar.MODEL_HEAVY_TRUCK) ? 233.0 : (carModel == DriveOnCar.MODEL_SUPERBIKE ? 680.0 : 512.0);
            return (fastTanh(fastSin(TWO_PI * f1 * t) * 2.2) * 0.5 + fastTanh(fastSin(TWO_PI * f2 * t) * 2.2) * 0.5) * env * 0.72;
        });
    }

    public void playDriftScreech() {
        long now = System.currentTimeMillis();
        if (!soundEnabled || sfxExecutor == null || now - lastScreechTime < 140) return;
        lastScreechTime = now;
        playPcmSound(sfxExecutor, 120, (i, numSamples, sampleRate, noise) -> {
            double t = (double) i / sampleRate, p = (double) i / numSamples;
            return (fastSin(TWO_PI * (1420.0 + 160.0 * fastSin(t * 55.0)) * t) * 0.45 + noise * 0.45) * fastSin(p * Math.PI) * 0.36;
        });
    }

    public void playNitroBoost() {
        long now = System.currentTimeMillis();
        if (!soundEnabled || sfxExecutor == null || now - lastNitroTime < 150) return;
        lastNitroTime = now;
        playPcmSound(sfxExecutor, 140, (i, numSamples, sampleRate, noise) -> {
            double t = (double) i / sampleRate, p = (double) i / numSamples;
            return fastTanh((fastSin(TWO_PI * (90.0 + 50.0 * p) * t) * 0.7 + noise * 0.275) * 1.6) * fastSin(p * Math.PI) * 0.55;
        });
    }

    public void playBuildingCrash(final float intensity) {
        long now = System.currentTimeMillis();
        if (!soundEnabled || sfxExecutor == null || now - lastCrashTime < 120) return;
        lastCrashTime = now;
        final double gain = Math.min(1.0, Math.max(0.38, intensity));
        playPcmSound(sfxExecutor, 210, (i, numSamples, sampleRate, noise) -> {
            double t = (double) i / sampleRate, p = (double) i / numSamples;
            double concreteBoom = fastSin(TWO_PI * (95.0 * Math.exp(-p * 4.2) + 28.0) * t);
            double metalRing = fastSin(TWO_PI * 520.0 * t) * Math.exp(-p * 6.0) * 0.35;
            double d = 1.0 - p;
            return fastTanh((concreteBoom * 0.85 + metalRing + noise * 0.4875) * 2.3) * (d * Math.sqrt(d)) * gain;
        });
    }

    public void playTreeCrash(final float intensity) {
        long now = System.currentTimeMillis();
        if (!soundEnabled || sfxExecutor == null || now - lastCrashTime < 120) return;
        lastCrashTime = now;
        final double gain = Math.min(0.95, Math.max(0.35, intensity));
        playPcmSound(sfxExecutor, 175, (i, numSamples, sampleRate, noise) -> {
            double t = (double) i / sampleRate, p = (double) i / numSamples;
            double d = 1.0 - p;
            return fastTanh((fastSin(TWO_PI * (210.0 * Math.exp(-p * 5.0) + 65.0) * t) * 0.75 + noise * fastSin(p * Math.PI) * 0.595) * 2.0) * (d * Math.sqrt(d)) * gain;
        });
    }

    public void playPickupChime() {
        if (!soundEnabled || sfxExecutor == null) return;
        vibrateTap();
        playPcmSound(sfxExecutor, 150, (i, numSamples, sampleRate, noise) -> {
            double p = (double) i / numSamples;
            return fastSin(TWO_PI * ((p < 0.5) ? 587.33 : 880.0) * ((double) i / sampleRate)) * (1.0 - p * 0.7) * 0.55;
        });
    }

    private interface WaveGenerator { double sampleAt(int index, int totalSamples, int sampleRate, double whiteNoise); }

    private void playPcmSound(ExecutorService executor, final int durationMs, final WaveGenerator generator) {
        if (executor == null || executor.isShutdown()) return;
        executor.execute(() -> {
            AudioTrack track = null;
            try {
                final int sampleRate = 16000;
                final int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                long rng = System.nanoTime() ^ 0x9E3779B97F4A7C15L;
                for (int i = 0; i < numSamples; i++) {
                    rng ^= (rng << 13); rng ^= (rng >>> 17); rng ^= (rng << 5);
                    double whiteNoise = ((rng & 0xFFFF) * (1.0 / 32768.0)) - 1.0;
                    double s = generator.sampleAt(i, numSamples, sampleRate, whiteNoise);
                    if (s > 1.0) s = 1.0; else if (s < -1.0) s = -1.0;
                    pcm[i] = (short) (s * 24000);
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    track = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setBufferSizeInBytes(numSamples * 2)
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .build();
                } else {
                    track = new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, numSamples * 2, AudioTrack.MODE_STATIC);
                }
                track.write(pcm, 0, numSamples);
                track.play();
                Thread.sleep(durationMs + 18L);
            } catch (Exception ignored) {
            } finally {
                if (track != null) { try { track.stop(); track.release(); } catch (Exception ignored) {} }
            }
        });
    }
}