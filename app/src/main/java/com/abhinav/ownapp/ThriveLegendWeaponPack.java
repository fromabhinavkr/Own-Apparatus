package com.abhinav.ownapp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.util.concurrent.ExecutorService;

@SuppressWarnings("all")
public class ThriveLegendWeaponPack {

    // 4 Close-Assassin-Killing Melee Weapons + 6 Iconic Real-Life Firearms (IDs 29 to 38)
    public static final int WEAPON_URUMI = 29;
    public static final int WEAPON_HAMMER = 30;
    public static final int WEAPON_AXE = 31;
    public static final int WEAPON_SCYTHE = 32;
    public static final int WEAPON_M1_GARAND = 33;
    public static final int WEAPON_MP5SD = 34;
    public static final int WEAPON_M249_SAW = 35;
    public static final int WEAPON_DOUBLE_BARREL = 36;
    public static final int WEAPON_STEYR_AUG = 37;
    public static final int WEAPON_M202_FLASH = 38;
    public static volatile int urumiSwingDir = 1; // +1 forehand sweep, -1 backhand figure-8 return
    public static int toggleUrumiSwingDir() {
        urumiSwingDir = -urumiSwingDir;
        return urumiSwingDir;
    }

    public static final long SCYTHE_RED_GLOW_DURATION_MS = 2000L;
    private static volatile long scytheRedGlowUntilMs = 0L;

    public static void triggerScytheRedGlow(long nowMs) {
        scytheRedGlowUntilMs = nowMs + SCYTHE_RED_GLOW_DURATION_MS;
    }

    public static void resetScytheRedGlow() {
        scytheRedGlowUntilMs = 0L;
    }
    public static volatile boolean hammerThrowCharged = false;
    public static volatile boolean hammerInFlight = false;

    public static void resetHammerState() {
        hammerThrowCharged = false;
        hammerInFlight = false;
    }

    public static boolean isScytheRedGlowActive(long nowMs) {
        return nowMs < scytheRedGlowUntilMs;
    }

    public static float getScytheRedGlowStrength(long nowMs) {
        long rem = scytheRedGlowUntilMs - nowMs;
        if (rem <= 0L) return 0f;
        // Full power for 1.6s, smooth fade-out over the final 0.4s
        return (rem < 400L) ? (rem / 400f) : 1.0f;
    }

    public static boolean isLegendWeapon(int weaponType) {
        return weaponType >= WEAPON_URUMI && weaponType <= WEAPON_M202_FLASH;
    }

    public static boolean isLegendMeleeWeapon(int weaponType) {
        return weaponType >= WEAPON_URUMI && weaponType <= WEAPON_SCYTHE;
    }

    public static float getWeightSpeedMultiplier(int weaponType) {
        switch (weaponType) {
            case WEAPON_URUMI: return 1.22f;
            case WEAPON_HAMMER: return 0.90f;
            case WEAPON_AXE: return 1.06f;
            case WEAPON_SCYTHE: return 1.12f;
            case WEAPON_M1_GARAND: return 0.92f;
            case WEAPON_MP5SD: return 1.07f;
            case WEAPON_M249_SAW: return 0.78f;
            case WEAPON_DOUBLE_BARREL: return 0.97f;
            case WEAPON_STEYR_AUG: return 1.02f;
            case WEAPON_M202_FLASH: return 0.76f;
            default: return 1.0f;
        }
    }

    public static float getScopeDistance(int weaponType, float dp) {
        switch (weaponType) {
            case WEAPON_URUMI: return 138f * dp;
            case WEAPON_HAMMER: return 126f * dp;
            case WEAPON_AXE: return 118f * dp;
            case WEAPON_SCYTHE: return 148f * dp;
            case WEAPON_M1_GARAND: return 620f * dp;
            case WEAPON_MP5SD: return 385f * dp;
            case WEAPON_M249_SAW: return 490f * dp;
            case WEAPON_DOUBLE_BARREL: return 235f * dp;
            case WEAPON_STEYR_AUG: return 610f * dp;
            case WEAPON_M202_FLASH: return 560f * dp;
            default: return 380f * dp;
        }
    }

    public static float getTargetCameraZoom(int weaponType) {
        switch (weaponType) {
            case WEAPON_URUMI: case WEAPON_SCYTHE: return 1.02f;
            case WEAPON_HAMMER: case WEAPON_AXE: case WEAPON_DOUBLE_BARREL: return 1.04f;
            case WEAPON_M1_GARAND: case WEAPON_STEYR_AUG: return 0.88f;
            case WEAPON_MP5SD: return 0.99f;
            case WEAPON_M249_SAW: return 0.92f;
            case WEAPON_M202_FLASH: return 0.89f;
            default: return 1.00f;
        }
    }

    public static int getDefaultAmmo(int weaponType) {
        switch (weaponType) {
            case WEAPON_URUMI:
            case WEAPON_HAMMER:
            case WEAPON_AXE:
            case WEAPON_SCYTHE: return -1;
            case WEAPON_M1_GARAND: return 64;
            case WEAPON_MP5SD: return 120;
            case WEAPON_M249_SAW: return 160;
            case WEAPON_DOUBLE_BARREL: return 24;
            case WEAPON_STEYR_AUG: return 90;
            case WEAPON_M202_FLASH: return 16;
            default: return -1;
        }
    }

    public static long getCooldownMs(int weaponType) {
        switch (weaponType) {
            case WEAPON_URUMI: return 275L;
            case WEAPON_HAMMER: return 590L;
            case WEAPON_AXE: return 370L;
            case WEAPON_SCYTHE: return 340L;
            case WEAPON_M1_GARAND: return 285L;
            case WEAPON_MP5SD: return 74L;
            case WEAPON_M249_SAW: return 68L;
            case WEAPON_DOUBLE_BARREL: return 660L;
            case WEAPON_STEYR_AUG: return 132L;
            case WEAPON_M202_FLASH: return 960L;
            default: return 225L;
        }
    }

    public static String getShortName(int weaponType) {
        switch (weaponType) {
            case WEAPON_URUMI: return "Urumi Whip";
            case WEAPON_HAMMER: return "Heavy Hammer";
            case WEAPON_AXE: return "Battle Axe";
            case WEAPON_SCYTHE: return "War Scythe";
            case WEAPON_M1_GARAND: return "M1 Garand";
            case WEAPON_MP5SD: return "H&K MP5SD";
            case WEAPON_M249_SAW: return "M249 SAW";
            case WEAPON_DOUBLE_BARREL: return "Coach Gun";
            case WEAPON_STEYR_AUG: return "Steyr AUG";
            case WEAPON_M202_FLASH: return "M202 FLASH";
            default: return "Eagle Gun";
        }
    }

    public static String getPowerDetails(int weaponType) {
        switch (weaponType) {
            case WEAPON_URUMI: return "DMG: 95 • 360° Whip & Cuts";
            case WEAPON_HAMMER: return "DMG: 145 • 10K Flying Throw";
            case WEAPON_AXE: return "DMG: 125 • Bleed Cleave";
            case WEAPON_SCYTHE: return "DMG: 105 • Pull & +5 HP Kill";
            case WEAPON_M1_GARAND: return "DMG: 66 • 8th Shot PING 2x";
            case WEAPON_MP5SD: return "DMG: 20 • Silent Anti-Dodge";
            case WEAPON_M249_SAW: return "DMG: 22 • 4th Fire Tracer";
            case WEAPON_DOUBLE_BARREL: return "DMG: 20x10 • Twin Blast";
            case WEAPON_STEYR_AUG: return "DMG: 38 • 2x Pierce Optic";
            case WEAPON_M202_FLASH: return "DMG: 105x2 • Napalm Salvo";
            default: return "DMG: 32 • Med Scope";
        }
    }

    public static int getScopeColor(int weaponType) {
        switch (weaponType) {
            case WEAPON_URUMI: return Color.parseColor("#F59E0B");
            case WEAPON_HAMMER: return Color.parseColor("#94A3B8");
            case WEAPON_AXE: return Color.parseColor("#EF4444");
            case WEAPON_SCYTHE: return Color.parseColor("#C084FC");
            case WEAPON_M1_GARAND: return Color.parseColor("#FACC15");
            case WEAPON_MP5SD: return Color.parseColor("#2DD4BF");
            case WEAPON_M249_SAW: return Color.parseColor("#FB923C");
            case WEAPON_DOUBLE_BARREL: return Color.parseColor("#F97316");
            case WEAPON_STEYR_AUG: return Color.parseColor("#4ADE80");
            case WEAPON_M202_FLASH: return Color.parseColor("#EF4444");
            default: return Color.parseColor("#FACC15");
        }
    }

    public static int getCrateAuraColor(int weaponType) {
        switch (weaponType) {
            case WEAPON_URUMI: return Color.parseColor("#F59E0B");
            case WEAPON_HAMMER: return Color.parseColor("#CBD5E1");
            case WEAPON_AXE: return Color.parseColor("#DC2626");
            case WEAPON_SCYTHE: return Color.parseColor("#A855F7");
            case WEAPON_M1_GARAND: return Color.parseColor("#D97706");
            case WEAPON_MP5SD: return Color.parseColor("#14B8A6");
            case WEAPON_M249_SAW: return Color.parseColor("#EA580C");
            case WEAPON_DOUBLE_BARREL: return Color.parseColor("#B45309");
            case WEAPON_STEYR_AUG: return Color.parseColor("#22C55E");
            case WEAPON_M202_FLASH: return Color.parseColor("#EF4444");
            default: return Color.parseColor("#38BDF8");
        }
    }

    public static void vibrateForWeapon(Vibrator vibrator, boolean enabled, int weaponType) {
        if (!enabled || vibrator == null || !vibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                switch (weaponType) {
                    case WEAPON_URUMI: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 10, 24, 16, 22, 10}, new int[]{0, 95, 0, 175, 0, 85}, -1)); break;
                    case WEAPON_HAMMER: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 55, 18, 70}, new int[]{0, 255, 90, 220}, -1)); break;
                    case WEAPON_AXE: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 30, 12, 40}, new int[]{0, 225, 0, 195}, -1)); break;
                    case WEAPON_SCYTHE: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 22, 12, 34}, new int[]{0, 175, 0, 235}, -1)); break;
                    case WEAPON_M1_GARAND: vibrator.vibrate(VibrationEffect.createOneShot(28, 210)); break;
                    case WEAPON_MP5SD: vibrator.vibrate(VibrationEffect.createOneShot(9, 85)); break;
                    case WEAPON_M249_SAW: vibrator.vibrate(VibrationEffect.createOneShot(14, 150)); break;
                    case WEAPON_DOUBLE_BARREL: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 42, 16, 58}, new int[]{0, 255, 0, 240}, -1)); break;
                    case WEAPON_STEYR_AUG: vibrator.vibrate(VibrationEffect.createOneShot(18, 165)); break;
                    case WEAPON_M202_FLASH: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 40, 20, 80}, new int[]{0, 210, 90, 255}, -1)); break;
                }
            } else {
                vibrator.vibrate((weaponType == WEAPON_HAMMER || weaponType == WEAPON_DOUBLE_BARREL || weaponType == WEAPON_M202_FLASH) ? 75 : 22);
            }
        } catch (Exception ignored) {}
    }

    // =========================================================================
    // 1. REAL-LIFE SYNTHESIZED WEAPON ACOUSTICS (M1 PING, URUMI WHIP, MP5SD...)
    // =========================================================================
    public static void playWeaponSound(ExecutorService audioExecutor, boolean musicEnabled,
                                       final int weaponType, final int extraParam, long[] lastSoundTimeMs) {
        if (!musicEnabled || audioExecutor == null) return;
        long now = System.currentTimeMillis();
        int throttleMs = (weaponType == WEAPON_MP5SD || weaponType == WEAPON_M249_SAW) ? 48
                : (weaponType == WEAPON_STEYR_AUG ? 55 : 0);
        if (throttleMs > 0 && weaponType >= 0 && weaponType < lastSoundTimeMs.length) {
            if (now - lastSoundTimeMs[weaponType] < throttleMs) return;
            lastSoundTimeMs[weaponType] = now;
        }

        audioExecutor.execute(() -> {
            AudioTrack track = null;
            try {
                final int sampleRate = 16000;
                int durationMs;
                switch (weaponType) {
                    case WEAPON_URUMI: durationMs = 340; break;
                    case WEAPON_HAMMER: durationMs = 310; break;
                    case WEAPON_AXE: durationMs = 175; break;
                    case WEAPON_SCYTHE: durationMs = 230; break;
                    case WEAPON_M1_GARAND: durationMs = (extraParam == 1) ? 430 : 185; break;
                    case WEAPON_MP5SD: durationMs = 62; break;
                    case WEAPON_M249_SAW: durationMs = 74; break;
                    case WEAPON_DOUBLE_BARREL: durationMs = 260; break;
                    case WEAPON_STEYR_AUG: durationMs = 105; break;
                    case WEAPON_M202_FLASH: durationMs = 330; break;
                    default: durationMs = 120; break;
                }
                final int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                double ph1 = 0.0, ph2 = 0.0, ph3 = 0.0, filt = 0.0, bp = 0.0, lp = 0.0, prevWhite = 0.0;
                final double twoPi = 2.0 * Math.PI;
                final double invSr = 1.0 / sampleRate;

                for (int i = 0; i < numSamples; i++) {
                    double t = i * invSr;
                    double p = (double) i / numSamples;
                    double white = Math.random() * 2.0 - 1.0;
                    double s = 0.0;

                    switch (weaponType) {
                        case WEAPON_URUMI: {
                            // Real Kalaripayattu Urumi: Doppler air-slice + flexible spring-steel flex shimmer + whip-tip snap
                            double dirPitch = (extraParam < 0) ? 0.93 : 1.05;

                            // 1. Resonant 2-pole bandpass Doppler air-whoosh (double-pass figure-8 cadence)
                            double sweepWave = 0.5 + 0.5 * Math.sin(twoPi * 2.15 * t - 0.6);
                            double fCut = (620.0 + 1380.0 * sweepWave) * dirPitch;
                            double fCoef = Math.min(0.82, 2.0 * Math.sin(Math.PI * fCut * invSr));
                            double hp = white - lp - 0.36 * bp;
                            bp += fCoef * hp;
                            lp += fCoef * bp;
                            double airEnv = Math.sin(Math.min(1.0, p / 0.14) * Math.PI * 0.5) * Math.pow(1.0 - p, 0.72);
                            double airSlice = bp * (0.65 + 0.55 * sweepWave) * airEnv * 1.15;

                            // 2. Flexible tempered spring-steel ribbon resonance (pitch bends as thin steel flexes)
                            double flexBend = 1.0 + 0.065 * Math.sin(twoPi * 8.5 * t);
                            ph1 += twoPi * (1960.0 * dirPitch * flexBend) * invSr;
                            ph2 += twoPi * (2940.0 * dirPitch * (2.0 - flexBend)) * invSr;
                            ph3 += twoPi * (4320.0 * dirPitch * flexBend) * invSr;
                            double steelEnv = Math.sin(p * Math.PI) * Math.exp(-t * 3.8);
                            double steelSing = (Math.sin(ph1) * 0.24 + Math.sin(ph2) * 0.15 + Math.sin(ph3) * 0.09) * steelEnv;

                            // 3. Thin razor whip-tip snap at the wrist reversal apex (high-passed, zero bass punch)
                            double hpTick = (white - prevWhite) * 0.5;
                            double snapDt = p - 0.48;
                            double whipSnap = (snapDt > 0.0 && snapDt < 0.065)
                                    ? hpTick * Math.sin((snapDt / 0.065) * Math.PI) * 0.95 : 0.0;

                            s = airSlice + steelSing + whipSnap;
                            break;
                        }
                        case WEAPON_HAMMER: { // Crushing 20lb sledgehammer ground slam + anvil ring
                            double fSub = 115.0 * Math.exp(-p * 5.5) + 28.0;
                            ph1 += twoPi * fSub * invSr;
                            ph2 += twoPi * 365.0 * invSr;
                            filt = filt * 0.88 + white * 0.12;
                            double impact = (p < 0.12) ? white * 0.9 * (1.0 - p / 0.12) : 0.0;
                            double anvil = Math.sin(ph2) * 0.22 * Math.exp(-t * 14.0);
                            s = impact + Math.tanh((Math.sin(ph1) * 0.95 + filt * 0.85) * 2.5) * Math.pow(1.0 - p, 1.15) + anvil;
                            break;
                        }
                        case WEAPON_AXE: { // Heavy bearded axe air cleave + meaty steel chop
                            double fWhoosh = 320.0 - 210.0 * p;
                            ph1 += twoPi * fWhoosh * invSr;
                            ph2 += twoPi * 125.0 * Math.exp(-p * 6.0) * invSr;
                            filt = filt * 0.72 + white * 0.28;
                            double chop = (p > 0.28 && p < 0.48) ? (Math.sin(ph2) * 0.95 + white * 0.55) * Math.sin(((p - 0.28) / 0.20) * Math.PI) : 0.0;
                            s = (filt * 0.55 + Math.sin(ph1) * 0.28) * Math.sin(p * Math.PI) + chop;
                            break;
                        }
                        case WEAPON_SCYTHE: { // Long curved scythe hollow air-reap + eerie steel shimmer
                            double fBlade = 1680.0 - 620.0 * p;
                            ph1 += twoPi * fBlade * invSr;
                            ph2 += twoPi * (410.0 - 250.0 * p) * invSr;
                            filt = filt * 0.62 + white * 0.38;
                            double sheen = Math.sin(ph1) * 0.28 * Math.exp(-t * 7.5);
                            s = (filt * 0.65 + Math.sin(ph2) * 0.30) * Math.sin(p * Math.PI) + sheen;
                            break;
                        }
                        case WEAPON_M1_GARAND: { // Punchy WWII .30-06 rifle + iconic 8th-shot spring-steel EN-BLOC CLIP "PING!"
                            double shotT = t;
                            double shotOut = 0.0;
                            if (shotT < 0.175) {
                                double sp = shotT / 0.175;
                                double f = 175.0 * Math.exp(-sp * 6.5) + 46.0;
                                ph1 += twoPi * f * invSr;
                                filt = filt * 0.78 + white * 0.22;
                                double crack = (sp < 0.14) ? white * 1.25 * (1.0 - sp / 0.14) : 0.0;
                                shotOut = crack + Math.tanh((Math.sin(ph1) * 0.85 + filt * 0.80) * 2.2) * Math.pow(1.0 - sp, 1.45);
                            }
                            double pingOut = 0.0;
                            if (extraParam == 1 && t >= 0.055) {
                                // Tuning-fork en-bloc steel clip resonance (~2580 Hz + beating harmonic + 5180 Hz overtone)
                                double pt = t - 0.055;
                                double pEnv = Math.min(1.0, pt / 0.002) * Math.exp(-pt * 8.2);
                                ph2 += twoPi * 2585.0 * invSr;
                                ph3 += twoPi * 2614.0 * invSr;
                                double overtone = Math.sin(twoPi * 5190.0 * pt) * 0.28 * Math.exp(-pt * 14.0);
                                pingOut = ((Math.sin(ph2) * 0.58 + Math.sin(ph3) * 0.42) + overtone) * pEnv * 0.88;
                            }
                            s = shotOut * 0.88 + pingOut;
                            break;
                        }
                        case WEAPON_MP5SD: { // Integrally suppressed whisper-quiet subsonic gas puff + crisp roller-bolt clack
                            double fBolt = 520.0 * Math.exp(-p * 14.0) + 125.0;
                            ph1 += twoPi * fBolt * invSr;
                            filt = filt * 0.60 + white * 0.40;
                            double clack = (p < 0.16) ? Math.sin(ph1) * 0.55 : 0.0;
                            double puff = filt * 0.42 * Math.pow(1.0 - p, 2.2);
                            s = (clack + puff) * 0.78;
                            break;
                        }
                        case WEAPON_M249_SAW: { // Heavy belt-fed 5.56mm SAW bark + metallic feed-link rattle
                            double f = 225.0 * Math.exp(-p * 8.5) + 60.0;
                            ph1 += twoPi * f * invSr;
                            ph2 += twoPi * 1650.0 * invSr;
                            s = (Math.tanh((Math.sin(ph1) * 0.78 + white * 0.55) * 1.9) + Math.sin(ph2) * 0.14) * Math.pow(1.0 - p, 1.65);
                            break;
                        }
                        case WEAPON_DOUBLE_BARREL: { // Staggered twin-barrel 12-gauge KA-BOOM!
                            double f1 = 148.0 * Math.exp(-p * 5.8) + 34.0;
                            ph1 += twoPi * f1 * invSr;
                            filt = filt * 0.82 + white * 0.18;
                            double b1 = Math.tanh((Math.sin(ph1) * 0.88 + filt * 0.85) * 2.4) * Math.pow(1.0 - p, 1.35);
                            double b2 = 0.0;
                            if (t >= 0.022) {
                                double p2 = (t - 0.022) / (durationMs / 1000.0 - 0.022);
                                double f2 = 135.0 * Math.exp(-p2 * 5.5) + 30.0;
                                ph2 += twoPi * f2 * invSr;
                                b2 = Math.tanh((Math.sin(ph2) * 0.90 + white * 0.65) * 2.2) * Math.pow(1.0 - p2, 1.45) * 0.85;
                            }
                            s = (b1 + b2) * 0.72;
                            break;
                        }
                        case WEAPON_STEYR_AUG: { // Crisp high-velocity Austrian bullpup 5.56mm snap
                            double f = 305.0 * Math.exp(-p * 9.5) + 78.0;
                            ph1 += twoPi * f * invSr;
                            double crack = (p < 0.12) ? white * 1.05 * (1.0 - p / 0.12) : 0.0;
                            s = crack + (Math.sin(ph1) * 0.70 + white * 0.42) * Math.pow(1.0 - p, 1.75);
                            break;
                        }
                        case WEAPON_M202_FLASH: { // Twin 66mm incendiary rocket whoosh + roaring motor ignition
                            double f = 115.0 * Math.exp(-p * 3.0) + 42.0;
                            ph1 += twoPi * f * invSr;
                            filt = filt * 0.84 + white * 0.16;
                            double whoosh = Math.tanh((filt * 1.15 + Math.sin(ph1) * 0.70) * 2.1);
                            double env = Math.min(1.0, p / 0.08) * Math.pow(1.0 - p, 0.85);
                            s = whoosh * env;
                            break;
                        }
                    }
                    prevWhite = white;
                    pcm[i] = (short) (Math.max(-1.0, Math.min(1.0, s)) * 24000);
                }

                int byteSize = numSamples * 2;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    AudioTrack.Builder builder = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setBufferSizeInBytes(byteSize).setTransferMode(AudioTrack.MODE_STATIC);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY);
                    track = builder.build();
                } else {
                    track = new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, byteSize, AudioTrack.MODE_STATIC);
                }
                track.write(pcm, 0, numSamples);
                track.play();
                Thread.sleep(durationMs + 20L);
            } catch (Exception ignored) {
            } finally {
                if (track != null) {
                    try { track.stop(); } catch (Exception ignored) {}
                    try { track.release(); } catch (Exception ignored) {}
                }
            }
        });
    }

    // =========================================================================
    // 2. AUTHENTIC MONOCHROME SHADOW ICONS FOR TOP HUD & WEAPON PICKER
    // =========================================================================
    public static void drawSmartPillWeaponIcon(Canvas canvas, float cx, float cy, float s, int weaponType,
                                               int iconColor, Paint paint, Paint strokePaint, Path path, RectF rect) {
        canvas.save();
        canvas.translate(cx, cy);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(iconColor);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(iconColor);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        switch (weaponType) {
            case WEAPON_URUMI: { // Kalaripayattu basket-cup hilt + 3 flowing whip-sword steel ribbons
                // Hilt grip & pommel
                rect.set(-18.5f * s, -2.0f * s, -10.5f * s, 2.0f * s);
                canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, paint);
                canvas.drawCircle(-18.5f * s, 0f, 2.6f * s, paint);
                // Traditional curved cup knuckle guard
                strokePaint.setStrokeWidth(2.2f * s);
                rect.set(-15.5f * s, -5.5f * s, -8.5f * s, 5.5f * s);
                canvas.drawArc(rect, -95f, 190f, false, strokePaint);
                rect.set(-10.5f * s, -6.2f * s, -8.0f * s, 6.2f * s);
                canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                // 3 Wavy whip-steel ribbons sweeping out
                strokePaint.setStrokeWidth(2.0f * s);
                path.reset();
                path.moveTo(-8.0f * s, -2.8f * s);
                path.cubicTo(-1.0f * s, -11.5f * s, 6.5f * s, -2.0f * s, 17.5f * s, -9.2f * s);
                canvas.drawPath(path, strokePaint);

                strokePaint.setStrokeWidth(2.3f * s);
                path.reset();
                path.moveTo(-8.0f * s, 0f);
                path.cubicTo(0f, -6.0f * s, 7.5f * s, 6.5f * s, 19.5f * s, -0.5f * s);
                canvas.drawPath(path, strokePaint);

                strokePaint.setStrokeWidth(1.8f * s);
                path.reset();
                path.moveTo(-8.0f * s, 2.8f * s);
                path.cubicTo(0.5f * s, 11.5f * s, 8.5f * s, 2.5f * s, 17.0f * s, 9.2f * s);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_HAMMER: { // Ornate Norse War Hammer with flared pommel, stepped bevels & top finial
                canvas.rotate(-34f);
                // Tapered handle + flared ornate pommel
                rect.set(-18.2f * s, -2.0f * s, 8.2f * s, 2.0f * s);
                canvas.drawRoundRect(rect, 1.0f * s, 1.0f * s, paint);
                path.reset();
                path.moveTo(-17.8f * s, -2.4f * s); path.lineTo(-20.6f * s, -3.8f * s);
                path.lineTo(-20.6f * s, 3.8f * s); path.lineTo(-17.8f * s, 2.4f * s); path.close();
                canvas.drawPath(path, paint);
                // Center heavy collar block + top finial dome
                rect.set(5.2f * s, -7.2f * s, 14.8f * s, 7.2f * s);
                canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, paint);
                rect.set(14.5f * s, -3.0f * s, 17.6f * s, 3.0f * s);
                canvas.drawRoundRect(rect, 1.6f * s, 1.6f * s, paint);
                // Stepped beveled upper & lower striking heads
                path.reset();
                path.moveTo(4.0f * s, -12.4f * s); path.lineTo(15.6f * s, -12.4f * s);
                path.lineTo(16.6f * s, -7.0f * s); path.lineTo(3.0f * s, -7.0f * s); path.close();
                canvas.drawPath(path, paint);
                path.reset();
                path.moveTo(3.0f * s, 7.0f * s); path.lineTo(16.6f * s, 7.0f * s);
                path.lineTo(15.6f * s, 12.4f * s); path.lineTo(4.0f * s, 12.4f * s); path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case WEAPON_AXE: { // Ornate Double-Bit Battle Axe matching the forged crescent silhouette
                canvas.rotate(-32f);
                // Tapered handle + flared diamond pommel
                rect.set(-16.5f * s, -1.9f * s, 13.5f * s, 1.9f * s);
                canvas.drawRoundRect(rect, 1.0f * s, 1.0f * s, paint);
                path.reset();
                path.moveTo(-15.5f * s, -2.0f * s); path.lineTo(-19.5f * s, -3.6f * s);
                path.lineTo(-21.2f * s, 0f); path.lineTo(-19.5f * s, 3.6f * s);
                path.lineTo(-15.5f * s, 2.0f * s); path.close();
                canvas.drawPath(path, paint);
                // Flat heavy socket cap
                rect.set(7.0f * s, -3.2f * s, 14.5f * s, 3.2f * s);
                canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                // Twin sweeping horned crescent blades (upper & lower)
                for (int side = -1; side <= 1; side += 2) {
                    path.reset();
                    path.moveTo(7.4f * s, side * 2.6f * s);
                    path.quadTo(6.8f * s, side * 8.2f * s, 1.6f * s, side * 10.6f * s);
                    path.cubicTo(8.5f * s, side * 14.6f * s, 14.5f * s, side * 14.2f * s, 18.2f * s, side * 9.0f * s);
                    path.quadTo(13.8f * s, side * 7.8f * s, 13.4f * s, side * 2.6f * s);
                    path.close();
                    canvas.drawPath(path, paint);
                }
                break;
            }
            case WEAPON_SCYTHE: { // Sleek Grim Reaper Scythe with swept dorsal fang & razor crescent blade
                // Curved gothic polearm shaft
                strokePaint.setStrokeWidth(2.4f * s);
                path.reset();
                path.moveTo(-16.5f * s, 11.8f * s);
                path.quadTo(-2.5f * s, 1.0f * s, 12.2f * s, -8.5f * s);
                canvas.drawPath(path, strokePaint);
                // Sharp pommel butt-spike
                path.reset();
                path.moveTo(-15.5f * s, 10.6f * s);
                path.lineTo(-20.2f * s, 14.2f * s);
                path.lineTo(-14.2f * s, 13.4f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Single wicked swept dorsal counter-fang behind socket
                path.reset();
                path.moveTo(9.8f * s, -7.2f * s);
                path.quadTo(15.2f * s, -12.6f * s, 19.2f * s, -11.4f * s);
                path.quadTo(15.2f * s, -7.2f * s, 11.8f * s, -4.6f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Long sweeping lethal crescent reaper blade
                path.reset();
                path.moveTo(13.2f * s, -9.2f * s);
                path.cubicTo(4.8f * s, -15.4f * s, -9.8f * s, -12.8f * s, -17.6f * s, -2.2f * s);
                path.cubicTo(-9.0f * s, -7.2f * s, 2.6f * s, -8.4f * s, 9.8f * s, -4.4f * s);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case WEAPON_M1_GARAND: { // Classic WWII M1 Garand: full wood stock, flush internal mag, long barrel & gas tube
                // Iconic sloped wood buttstock & wrist
                path.reset();
                path.moveTo(-20.0f * s, -0.5f * s);
                path.lineTo(-10.5f * s, -3.6f * s);
                path.lineTo(-9.0f * s, 0.8f * s);
                path.lineTo(-19.5f * s, 6.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Smooth flush receiver + wooden forend (distinctive NO protruding mag!)
                path.reset();
                path.moveTo(-10.8f * s, -3.8f * s);
                path.lineTo(11.5f * s, -4.0f * s);
                path.lineTo(11.5f * s, 0.2f * s);
                path.lineTo(-1.0f * s, 1.6f * s);
                path.lineTo(-9.2f * s, 1.0f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Trigger guard loop
                strokePaint.setStrokeWidth(1.5f * s);
                canvas.drawCircle(-6.2f * s, 2.2f * s, 2.2f * s, strokePaint);
                // Long exposed barrel, under-barrel gas cylinder & bayonet lug + front sight ears
                rect.set(11.5f * s, -3.5f * s, 20.2f * s, -1.3f * s); canvas.drawRect(rect, paint);
                rect.set(11.5f * s, -1.2f * s, 17.8f * s, 0.4f * s); canvas.drawRect(rect, paint);
                rect.set(17.4f * s, -6.2f * s, 19.0f * s, -3.5f * s); canvas.drawRect(rect, paint);
                break;
            }
            case WEAPON_MP5SD: { // H&K MP5SD: retractable stock, curved 30-rd mag, thick cylindrical suppressor
                // Retractable stock rails + buttpad
                rect.set(-19.5f * s, -4.5f * s, -17.0f * s, 3.5f * s); canvas.drawRoundRect(rect, 1f * s, 1f * s, paint);
                rect.set(-17.0f * s, -3.0f * s, -10.0f * s, -0.8f * s); canvas.drawRect(rect, paint);
                // MP5 receiver + rear diopter drum sight
                rect.set(-10.2f * s, -4.8f * s, 4.5f * s, 1.5f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                rect.set(-8.5f * s, -7.2f * s, -5.2f * s, -4.8f * s); canvas.drawRect(rect, paint);
                // Pistol grip
                path.reset();
                path.moveTo(-9.2f * s, 1.4f * s); path.lineTo(-5.8f * s, 1.4f * s);
                path.lineTo(-8.2f * s, 9.5f * s); path.lineTo(-11.4f * s, 8.8f * s); path.close();
                canvas.drawPath(path, paint);
                // Signature slender curved 9mm magazine
                path.reset();
                path.moveTo(-1.8f * s, 1.4f * s); path.lineTo(1.6f * s, 1.4f * s);
                path.quadTo(2.8f * s, 7.0f * s, 5.4f * s, 11.2f * s);
                path.lineTo(2.2f * s, 12.0f * s);
                path.quadTo(-0.5f * s, 7.2f * s, -1.8f * s, 1.4f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Thick ribbed integral SD suppressor cylinder
                rect.set(4.5f * s, -4.4f * s, 19.6f * s, 0.8f * s);
                canvas.drawRoundRect(rect, 2.0f * s, 2.0f * s, paint);
                break;
            }
            case WEAPON_M249_SAW: { // M249 SAW: heavy boxy receiver, huge 200-rd box mag, bipod, carry handle
                // Tubular LMG stock
                path.reset();
                path.moveTo(-19.8f * s, -3.8f * s); path.lineTo(-11.5f * s, -4.2f * s);
                path.lineTo(-11.5f * s, 2.0f * s); path.lineTo(-19.8f * s, 4.6f * s); path.close();
                canvas.drawPath(path, paint);
                // Bulky LMG receiver + top carry handle
                rect.set(-11.8f * s, -5.2f * s, 9.5f * s, 1.8f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                strokePaint.setStrokeWidth(1.8f * s);
                path.reset(); path.moveTo(-4.0f * s, -5.2f * s); path.lineTo(-2.5f * s, -8.8f * s); path.lineTo(4.5f * s, -8.8f * s); path.lineTo(5.8f * s, -5.2f * s);
                canvas.drawPath(path, strokePaint);
                // Rear pistol grip
                path.reset();
                path.moveTo(-11.0f * s, 1.8f * s); path.lineTo(-7.8f * s, 1.8f * s);
                path.lineTo(-9.8f * s, 9.2f * s); path.lineTo(-13.0f * s, 8.6f * s); path.close();
                canvas.drawPath(path, paint);
                // Iconic big rectangular 200-round ammo box under receiver
                rect.set(-4.8f * s, 1.8f * s, 4.8f * s, 10.6f * s);
                canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, paint);
                // Heavy barrel + folded front bipod leg
                rect.set(9.5f * s, -4.0f * s, 20.0f * s, -1.2f * s); canvas.drawRect(rect, paint);
                rect.set(16.2f * s, -6.8f * s, 18.0f * s, -4.0f * s); canvas.drawRect(rect, paint);
                strokePaint.setStrokeWidth(1.8f * s);
                canvas.drawLine(9.5f * s, 1.6f * s, 14.5f * s, 8.2f * s, strokePaint);
                break;
            }
            case WEAPON_DOUBLE_BARREL: { // Break-Action Double-Barrel Coach Shotgun
                // Classic curved wooden shotgun stock
                path.reset();
                path.moveTo(-20.0f * s, 1.5f * s);
                path.lineTo(-8.5f * s, -3.5f * s);
                path.lineTo(-6.5f * s, 1.0f * s);
                path.lineTo(-18.5f * s, 8.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Steel break-action receiver + top lever
                rect.set(-8.5f * s, -4.2f * s, -0.5f * s, 1.5f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                rect.set(-7.2f * s, -6.2f * s, -3.5f * s, -4.2f * s); canvas.drawRect(rect, paint);
                // Twin stacked visible barrels with hairline separation
                rect.set(-0.5f * s, -4.6f * s, 19.5f * s, -2.1f * s); canvas.drawRect(rect, paint);
                rect.set(-0.5f * s, -1.6f * s, 19.5f * s, 0.9f * s); canvas.drawRect(rect, paint);
                // Chunky wooden forend beneath barrels
                rect.set(0.2f * s, 0.5f * s, 9.8f * s, 3.6f * s); canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, paint);
                break;
            }
            case WEAPON_STEYR_AUG: { // Unmistakable Steyr AUG Bullpup: rear mag, sloped foregrip, raised integral scope
                // Iconic tapered bullpup polymer stock + receiver
                path.reset();
                path.moveTo(-19.5f * s, -4.2f * s);
                path.lineTo(10.5f * s, -4.2f * s);
                path.lineTo(10.5f * s, 1.2f * s);
                path.lineTo(-3.5f * s, 2.0f * s);
                path.lineTo(-19.5f * s, 5.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Bullpup magazine behind trigger grip
                path.reset();
                path.moveTo(-13.8f * s, 2.5f * s); path.lineTo(-10.0f * s, 2.5f * s);
                path.lineTo(-8.8f * s, 10.6f * s); path.lineTo(-12.6f * s, 11.0f * s); path.close();
                canvas.drawPath(path, paint);
                // Full handguard trigger loop + pistol grip
                path.reset();
                path.moveTo(-3.5f * s, 1.5f * s); path.lineTo(0.2f * s, 1.5f * s);
                path.lineTo(-2.0f * s, 9.5f * s); path.lineTo(-5.5f * s, 8.8f * s); path.close();
                canvas.drawPath(path, paint);
                // Iconic forward folding vertical foregrip
                path.reset();
                path.moveTo(5.8f * s, 1.0f * s); path.lineTo(8.8f * s, 1.0f * s);
                path.lineTo(10.5f * s, 8.2f * s); path.lineTo(7.5f * s, 8.6f * s); path.close();
                canvas.drawPath(path, paint);
                // Signature raised Swarovski integrated carry-handle scope
                rect.set(-4.5f * s, -9.2f * s, 7.5f * s, -6.2f * s); canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, paint);
                rect.set(-2.5f * s, -6.4f * s, -0.5f * s, -4.0f * s); canvas.drawRect(rect, paint);
                rect.set(3.5f * s, -6.4f * s, 5.5f * s, -4.0f * s); canvas.drawRect(rect, paint);
                // Long protruding bullpup barrel
                rect.set(10.5f * s, -3.2f * s, 20.2f * s, -1.0f * s); canvas.drawRect(rect, paint);
                break;
            }
            case WEAPON_M202_FLASH: { // Iconic Boxy 4-Tube M202 FLASH Incendiary Launcher
                // Main boxy 4-barrel housing
                rect.set(-16.5f * s, -6.5f * s, 16.5f * s, 2.5f * s);
                canvas.drawRoundRect(rect, 1.8f * s, 1.8f * s, paint);
                // Protruding quad rocket canister clip at rear
                rect.set(-20.0f * s, -5.2f * s, -16.5f * s, 1.2f * s); canvas.drawRect(rect, paint);
                // Hinged rear shoulder rest & front fold-down grip cover
                path.reset();
                path.moveTo(-16.0f * s, 2.5f * s); path.lineTo(-10.5f * s, 2.5f * s);
                path.lineTo(-13.0f * s, 9.5f * s); path.lineTo(-16.5f * s, 9.0f * s); path.close();
                canvas.drawPath(path, paint);
                path.reset();
                path.moveTo(10.5f * s, 2.5f * s); path.lineTo(16.0f * s, 2.5f * s);
                path.lineTo(14.5f * s, 9.2f * s); path.lineTo(10.5f * s, 9.2f * s); path.close();
                canvas.drawPath(path, paint);
                // Center trigger grip
                rect.set(-2.5f * s, 2.5f * s, 1.8f * s, 9.5f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                // Side flip-up optical sight + top carry handle
                rect.set(2.5f * s, -10.2f * s, 7.2f * s, -6.5f * s); canvas.drawRoundRect(rect, 1.0f * s, 1.0f * s, paint);
                strokePaint.setStrokeWidth(1.6f * s);
                path.reset(); path.moveTo(-9.5f * s, -6.5f * s); path.lineTo(-7.5f * s, -9.8f * s); path.lineTo(0.5f * s, -9.8f * s); path.lineTo(2.0f * s, -6.5f * s);
                canvas.drawPath(path, strokePaint);
                break;
            }
        }
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }

    // =========================================================================
    // 3. FULL-COLOR SIDE-PROFILE SILHOUETTES FOR 3D TESSERACT CRATES
    // =========================================================================
    public static void drawSideProfileWeaponSilhouette(Canvas canvas, float cx, float cy, float s, int weaponType,
                                                       Paint paint, Paint strokePaint, Path path, RectF rect) {
        canvas.save();
        canvas.translate(cx, cy);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.parseColor("#0D1B2A"));
        strokePaint.setStrokeWidth(1.5f * s);
        paint.setStyle(Paint.Style.FILL);

        switch (weaponType) {
            case WEAPON_URUMI: {
                paint.setColor(Color.parseColor("#D97706"));
                rect.set(-19f * s, -2.5f * s, -9f * s, 2.5f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#FACC15"));
                rect.set(-11f * s, -6.8f * s, -8f * s, 6.8f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                strokePaint.setColor(Color.parseColor("#F8FAFC")); strokePaint.setStrokeWidth(2.2f * s);
                path.reset(); path.moveTo(-8f * s, -2.5f * s); path.cubicTo(0f, -11f * s, 8f * s, -1f * s, 19f * s, -9f * s); canvas.drawPath(path, strokePaint);
                path.reset(); path.moveTo(-8f * s, 0f); path.cubicTo(0f, -6f * s, 8f * s, 6f * s, 20f * s, 0f); canvas.drawPath(path, strokePaint);
                path.reset(); path.moveTo(-8f * s, 2.5f * s); path.cubicTo(0f, 11f * s, 8f * s, 2f * s, 18f * s, 9f * s); canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_HAMMER: {
                canvas.rotate(-26f);
                // Carved wooden haft + crimson-brown leather grip wrap + iron pommel
                paint.setColor(Color.parseColor("#7C4A22"));
                rect.set(-18.5f * s, -2.1f * s, 9.5f * s, 2.1f * s);
                canvas.drawRoundRect(rect, 1.1f * s, 1.1f * s, paint); canvas.drawRoundRect(rect, 1.1f * s, 1.1f * s, strokePaint);
                paint.setColor(Color.parseColor("#991B1B"));
                rect.set(-14.5f * s, -2.4f * s, -5.0f * s, 2.4f * s); canvas.drawRect(rect, paint);
                paint.setColor(Color.parseColor("#64748B"));
                rect.set(-20.4f * s, -3.5f * s, -17.2f * s, 3.5f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, strokePaint);
                // Antiqued steel & bronze stepped war-hammer head + top finial
                paint.setColor(Color.parseColor("#64748B"));
                rect.set(4.5f * s, -12.0f * s, 16.2f * s, 12.0f * s); canvas.drawRoundRect(rect, 2.2f * s, 2.2f * s, paint); canvas.drawRoundRect(rect, 2.2f * s, 2.2f * s, strokePaint);
                paint.setColor(Color.parseColor("#A18253"));
                rect.set(5.6f * s, -6.4f * s, 15.0f * s, 6.4f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                paint.setColor(Color.parseColor("#CBD5E1"));
                canvas.drawCircle(10.3f * s, 0f, 3.4f * s, paint);
                rect.set(16.0f * s, -2.6f * s, 18.6f * s, 2.6f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, strokePaint);
                break;
            }
            case WEAPON_AXE: {
                canvas.rotate(-26f);
                // Dark walnut haft + orange-tan upper grip wrap + steel diamond pommel
                paint.setColor(Color.parseColor("#4A2511"));
                rect.set(-16.5f * s, -2.0f * s, 14.0f * s, 2.0f * s);
                canvas.drawRoundRect(rect, 1f * s, 1f * s, paint); canvas.drawRoundRect(rect, 1f * s, 1f * s, strokePaint);
                paint.setColor(Color.parseColor("#C25E24"));
                rect.set(1.2f * s, -2.3f * s, 6.8f * s, 2.3f * s); canvas.drawRect(rect, paint);
                paint.setColor(Color.parseColor("#94A3B8"));
                path.reset(); path.moveTo(-15.5f * s, -2.0f * s); path.lineTo(-19.5f * s, -3.5f * s);
                path.lineTo(-21.2f * s, 0f); path.lineTo(-19.5f * s, 3.5f * s); path.lineTo(-15.5f * s, 2.0f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);

                // Twin sweeping gunmetal & razor-silver double-bit blades with gold inlay
                for (int side = -1; side <= 1; side += 2) {
                    paint.setColor(Color.parseColor("#E2E8F0"));
                    path.reset();
                    path.moveTo(7.2f * s, side * 2.4f * s);
                    path.quadTo(6.8f * s, side * 8.2f * s, 1.4f * s, side * 10.8f * s);
                    path.cubicTo(8.4f * s, side * 14.8f * s, 14.8f * s, side * 14.2f * s, 18.6f * s, side * 8.8f * s);
                    path.quadTo(13.8f * s, side * 7.8f * s, 13.4f * s, side * 2.4f * s);
                    path.close();
                    canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);

                    paint.setColor(Color.parseColor("#334155"));
                    path.reset();
                    path.moveTo(8.0f * s, side * 2.4f * s);
                    path.quadTo(7.8f * s, side * 7.4f * s, 5.4f * s, side * 9.8f * s);
                    path.quadTo(10.8f * s, side * 10.6f * s, 14.6f * s, side * 8.4f * s);
                    path.quadTo(12.8f * s, side * 6.6f * s, 12.6f * s, side * 2.4f * s);
                    path.close();
                    canvas.drawPath(path, paint);

                    paint.setColor(Color.parseColor("#D4A74F"));
                    canvas.drawCircle(10.5f * s, side * 7.2f * s, 1.8f * s, paint);
                }
                // Central forged steel socket + gold top cap
                paint.setColor(Color.parseColor("#64748B"));
                rect.set(7.2f * s, -3.2f * s, 14.2f * s, 3.2f * s);
                canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, strokePaint);
                paint.setColor(Color.parseColor("#E5B85B"));
                rect.set(13.8f * s, -2.8f * s, 15.2f * s, 2.8f * s); canvas.drawRect(rect, paint);
                break;
            }
            case WEAPON_SCYTHE: {
                // Dark obsidian curved snath + crimson grip wrap
                strokePaint.setColor(Color.parseColor("#18181B")); strokePaint.setStrokeWidth(2.8f * s);
                path.reset(); path.moveTo(-16.5f * s, 11.8f * s); path.quadTo(-2.5f * s, 1.0f * s, 12.2f * s, -8.5f * s);
                canvas.drawPath(path, strokePaint);
                strokePaint.setColor(Color.parseColor("#991B1B")); strokePaint.setStrokeWidth(3.0f * s);
                canvas.drawLine(-9.0f * s, 6.2f * s, -2.5f * s, 1.2f * s, strokePaint);

                strokePaint.setColor(Color.parseColor("#0D1B2A")); strokePaint.setStrokeWidth(1.4f * s);
                // Razor blood-crimson crescent blade
                paint.setColor(Color.parseColor("#B91C1C"));
                path.reset();
                path.moveTo(13.2f * s, -9.2f * s);
                path.cubicTo(4.8f * s, -15.4f * s, -9.8f * s, -12.8f * s, -17.6f * s, -2.2f * s);
                path.cubicTo(-9.0f * s, -7.2f * s, 2.6f * s, -8.4f * s, 9.8f * s, -4.4f * s);
                path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);

                // Forged dark-gold socket & single swept dorsal counter-fang
                paint.setColor(Color.parseColor("#C4A765"));
                path.reset();
                path.moveTo(8.6f * s, -6.2f * s); path.quadTo(14.8f * s, -12.6f * s, 19.2f * s, -11.2f * s);
                path.quadTo(15.2f * s, -6.8f * s, 11.4f * s, -4.2f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_M1_GARAND: {
                paint.setColor(Color.parseColor("#92400E"));
                path.reset(); path.moveTo(-20.5f * s, 0f); path.lineTo(-10f * s, -3.8f * s); path.lineTo(12f * s, -3.8f * s); path.lineTo(12f * s, 0.5f * s); path.lineTo(-9f * s, 1.5f * s); path.lineTo(-19.5f * s, 6.5f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                paint.setColor(Color.parseColor("#475569"));
                rect.set(-4f * s, -4.6f * s, 5f * s, -1.6f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(12f * s, -3.6f * s, 21f * s, -1.0f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_MP5SD: {
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(-19f * s, -4.5f * s, -16.5f * s, 3.5f * s); canvas.drawRect(rect, paint);
                rect.set(-10.5f * s, -4.8f * s, 5f * s, 1.6f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, strokePaint);
                paint.setColor(Color.parseColor("#14B8A6"));
                rect.set(5f * s, -4.4f * s, 20.5f * s, 0.8f * s); canvas.drawRoundRect(rect, 2f * s, 2f * s, paint); canvas.drawRoundRect(rect, 2f * s, 2f * s, strokePaint);
                paint.setColor(Color.parseColor("#334155"));
                path.reset(); path.moveTo(-1.5f * s, 1.5f * s); path.lineTo(2.0f * s, 1.5f * s); path.lineTo(5.2f * s, 11.5f * s); path.lineTo(1.8f * s, 12.2f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_M249_SAW: {
                paint.setColor(Color.parseColor("#334155"));
                rect.set(-19f * s, -4.5f * s, 10f * s, 2.0f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#15803D"));
                rect.set(-5f * s, 2.0f * s, 5.2f * s, 11.0f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#F59E0B"));
                rect.set(-2f * s, 2.0f * s, 2.5f * s, 4.5f * s); canvas.drawRect(rect, paint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(10f * s, -4.0f * s, 21f * s, -1.0f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_DOUBLE_BARREL: {
                paint.setColor(Color.parseColor("#9A3412"));
                path.reset(); path.moveTo(-20.5f * s, 1.5f * s); path.lineTo(-8f * s, -3.5f * s); path.lineTo(-6f * s, 1.5f * s); path.lineTo(-18.5f * s, 8.5f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                rect.set(0f, 0.5f * s, 10f * s, 4.0f * s); canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, paint); canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, strokePaint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(-8f * s, -4.5f * s, 20.5f * s, 0.8f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_STEYR_AUG: {
                paint.setColor(Color.parseColor("#3F6212"));
                path.reset(); path.moveTo(-19.5f * s, -4.2f * s); path.lineTo(10.5f * s, -4.2f * s); path.lineTo(10.5f * s, 1.5f * s); path.lineTo(-19.5f * s, 5.2f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                paint.setColor(Color.parseColor("#F59E0B"));
                rect.set(-14f * s, 2.5f * s, -9.5f * s, 10.8f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(-4.5f * s, -9.2f * s, 7.5f * s, -5.8f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(10.5f * s, -3.2f * s, 20.8f * s, -0.8f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_M202_FLASH: {
                paint.setColor(Color.parseColor("#3F6212"));
                rect.set(-16.5f * s, -6.5f * s, 17f * s, 2.8f * s); canvas.drawRoundRect(rect, 2f * s, 2f * s, paint); canvas.drawRoundRect(rect, 2f * s, 2f * s, strokePaint);
                paint.setColor(Color.parseColor("#EF4444"));
                rect.set(-20.5f * s, -5.2f * s, -16.5f * s, 1.2f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(-2.5f * s, 2.8f * s, 2.2f * s, 9.8f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, strokePaint);
                rect.set(11f * s, 2.8f * s, 16f * s, 9.5f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, strokePaint);
                break;
            }
        }
        canvas.restore();
    }

    // =========================================================================
    // 4. TOP-DOWN MELEE RENDERING (URUMI WHIP, HEAVY HAMMER, BATTLE AXE, SCYTHE)
    // =========================================================================
    public static void drawTopDownMelee(Canvas canvas, float r, float dp, int weaponType,
                                        float slashPhase, float starPhase,
                                        Paint paint, Paint strokePaint, Path path, RectF rect) {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.parseColor("#0D1B2A"));
        strokePaint.setStrokeWidth(2.0f * dp);
        paint.setStyle(Paint.Style.FILL);

        if (weaponType == WEAPON_URUMI) {
            // Traditional Kalaripayattu brass knuckle cup-hilt ("kinnam") held in the gripping hand
            paint.setColor(Color.parseColor("#B45309"));
            rect.set(r * 0.72f, -r * 0.26f, r * 0.94f, r * 0.26f);
            canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint);
            canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
            paint.setColor(Color.parseColor("#FACC15"));
            rect.set(r * 0.90f, -r * 0.34f, r * 1.02f, r * 0.34f);
            canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
            canvas.drawRoundRect(rect, 2f * dp, 2f * dp, strokePaint);

            float hiltTipX = r * 1.00f;
            int dir = urumiSwingDir;

            if (slashPhase > 0.03f) {
                float t = 1.0f - slashPhase; // Smooth 0 -> 1 sweep progression
                float fadeOut = Math.min(1f, slashPhase * 3.4f);

                // 1. Multi-layer silky silver motion-blur wake trailing behind the 3 whipping steel ribbons
                float[] ghostLag = { 0.20f, 0.13f, 0.07f, 0.03f };
                int[] ghostAlpha = { 34, 64, 108, 165 };
                for (int g = 0; g < ghostLag.length; g++) {
                    float gt = Math.max(0f, t - ghostLag[g]);
                    int a = (int) (ghostAlpha[g] * fadeOut);
                    for (int w = 0; w < 3; w++) {
                        drawFlexibleUrumiRibbon(canvas, hiltTipX, r, dp, w, gt, dir,
                                (g < 2) ? Color.parseColor("#BAE6FD") : Color.parseColor("#F8FAFC"),
                                a, (2.4f - w * 0.3f) * dp, path, strokePaint);
                    }
                }

                // 2. Crisp razor-sharp live spring-steel ribbons (dark steel core + bright sunlit edge)
                for (int w = 0; w < 3; w++) {
                    drawFlexibleUrumiRibbon(canvas, hiltTipX, r, dp, w, t, dir,
                            Color.parseColor("#94A3B8"), (int) (245 * fadeOut), (2.7f - w * 0.25f) * dp, path, strokePaint);
                    drawFlexibleUrumiRibbon(canvas, hiltTipX, r, dp, w, t, dir,
                            Color.WHITE, (int) (255 * fadeOut), (1.35f - w * 0.15f) * dp, path, strokePaint);
                }
                strokePaint.setAlpha(255);
            } else {
                // Idle battle-ready stance: 3 flexible steel ribbons gently coiling & rippling behind the wrist
                for (int w = 0; w < 3; w++) {
                    float ph = starPhase * 3.2f + w * 1.35f;
                    float len = r * (3.15f + (w == 1 ? 0.55f : 0f));
                    float flutter1 = (float) Math.sin(ph) * r * 0.42f + (w - 1) * r * 0.36f;
                    float flutter2 = (float) Math.cos(ph * 0.9f) * r * 0.58f + (w - 1) * r * 0.44f;

                    path.reset();
                    path.moveTo(hiltTipX, (w - 1) * r * 0.08f);
                    path.cubicTo(hiltTipX + len * 0.34f, flutter1,
                            hiltTipX + len * 0.68f, -flutter2 * 0.7f,
                            hiltTipX + len, flutter2 * 0.55f);

                    strokePaint.setColor(Color.parseColor("#64748B"));
                    strokePaint.setStrokeWidth((2.3f - w * 0.25f) * dp);
                    canvas.drawPath(path, strokePaint);
                    strokePaint.setColor(w == 1 ? Color.WHITE : Color.parseColor("#E2E8F0"));
                    strokePaint.setStrokeWidth((1.15f - w * 0.12f) * dp);
                    canvas.drawPath(path, strokePaint);
                }
            }
        } else if (weaponType == WEAPON_HAMMER) {
            // Hide held hammer while the player's hammer is spinning mid-air
            if (!hammerInFlight) {
                drawDetailedWarHammer(canvas, r, dp, slashPhase, starPhase, hammerThrowCharged, paint, strokePaint, path, rect);
            }
        } else if (weaponType == WEAPON_AXE) {
            drawDetailedBattleAxe(canvas, r, dp, slashPhase, starPhase, paint, strokePaint, path, rect);
        } else if (weaponType == WEAPON_SCYTHE) {
            drawDetailedWarScythe(canvas, r, dp, slashPhase, starPhase, paint, strokePaint, path, rect);
        }
    }

    private static void drawDetailedBattleAxe(Canvas canvas, float r, float dp, float slashPhase, float starPhase,
                                              Paint paint, Paint strokePaint, Path path, RectF rect) {
        int outline    = 0xFF121014;
        int woodDark   = 0xFF2B1409;
        int woodMid    = 0xFF5C2E14;
        int woodLit    = 0xFF8C4E27;
        int strapDark  = 0xFF3E1C0E;
        int strapLit   = 0xFF9E5A38;
        int wrapDark   = 0xFF7C2D12;
        int wrapMid    = 0xFFD96B27;
        int wrapLit    = 0xFFFDBA74;
        int goldDark   = 0xFF785118;
        int goldMid    = 0xFFD4A244;
        int goldLit    = 0xFFFDE68A;
        int ironDark   = 0xFF232833;
        int ironMid    = 0xFF475060;
        int ironLit    = 0xFF94A3B8;
        int edgeMid    = 0xFFCBD5E1;
        int edgeBright = 0xFFF8FAFC;

        paint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);

        // =====================================================================
        // 1. FLARED WOOD POMMEL BASE + SPEARHEAD STEEL CAP & GOLD FERRULE
        // =====================================================================
        // Flared wooden butt
        path.reset();
        path.moveTo(r * 0.40f, -r * 0.12f);
        path.quadTo(r * 0.24f, -r * 0.16f, r * 0.10f, -r * 0.22f);
        path.quadTo(-r * 0.02f, 0f, r * 0.10f, r * 0.22f);
        path.quadTo(r * 0.24f, r * 0.16f, r * 0.40f, r * 0.12f);
        path.close();
        paint.setShader(new LinearGradient(0f, -r * 0.22f, 0f, r * 0.22f,
                new int[]{woodDark, woodLit, woodMid, woodDark}, new float[]{0f, 0.35f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.15f * dp);
        canvas.drawPath(path, strokePaint);

        // Sharp faceted steel spearhead pommel emblem (matching Image 1)
        path.reset();
        path.moveTo(r * 0.34f, 0f);
        path.lineTo(r * 0.12f, -r * 0.20f);
        path.lineTo(r * 0.01f, 0f);
        path.lineTo(r * 0.12f, r * 0.20f);
        path.close();
        paint.setShader(new LinearGradient(r * 0.02f, -r * 0.18f, r * 0.34f, r * 0.18f,
                new int[]{ironLit, ironMid, ironDark}, new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setColor(edgeBright); strokePaint.setStrokeWidth(0.85f * dp);
        canvas.drawLine(r * 0.04f, 0f, r * 0.30f, 0f, strokePaint);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.05f * dp);
        canvas.drawPath(path, strokePaint);

        // =====================================================================
        // 2. DARK WALNUT SHAFT + SPIRAL LEATHER WRAP + ORANGE UPPER GRIP WRAP
        // =====================================================================
        rect.set(r * 0.40f, -r * 0.115f, r * 1.94f, r * 0.115f);
        paint.setShader(new LinearGradient(0f, -r * 0.12f, 0f, r * 0.12f,
                new int[]{woodDark, woodLit, woodMid, woodDark}, new float[]{0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint); paint.setShader(null);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.15f * dp);
        canvas.drawRoundRect(rect, 2f * dp, 2f * dp, strokePaint);

        // Spiral dark-brown leather cord winding along the handle (r*0.48 -> r*1.44)
        for (int k = 0; k < 7; k++) {
            float sx = r * (0.48f + k * 0.138f);
            strokePaint.setColor(strapDark); strokePaint.setStrokeWidth(2.6f * dp);
            canvas.drawLine(sx - r * 0.05f, -r * 0.12f, sx + r * 0.06f, r * 0.12f, strokePaint);
            strokePaint.setColor(strapLit); strokePaint.setStrokeWidth(1.25f * dp);
            canvas.drawLine(sx - r * 0.045f, -r * 0.105f, sx + r * 0.055f, r * 0.105f, strokePaint);
        }

        // Gold pommel ferrule ring
        paint.setShader(new LinearGradient(0f, -r * 0.14f, 0f, r * 0.14f,
                new int[]{goldDark, goldLit, goldMid, goldDark}, new float[]{0f, 0.35f, 0.70f, 1f}, Shader.TileMode.CLAMP));
        rect.set(r * 0.37f, -r * 0.135f, r * 0.46f, r * 0.135f);
        canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, paint);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.0f * dp);
        canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, strokePaint);

        // Bright burnt-orange woven leather upper neck wrap (signature detail from Image 1)
        rect.set(r * 1.48f, -r * 0.13f, r * 1.90f, r * 0.13f);
        paint.setShader(new LinearGradient(0f, -r * 0.13f, 0f, r * 0.13f,
                new int[]{wrapDark, wrapLit, wrapMid, wrapDark}, new float[]{0f, 0.36f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, 1.8f * dp, 1.8f * dp, paint); paint.setShader(null);
        strokePaint.setColor(wrapDark); strokePaint.setStrokeWidth(0.95f * dp);
        for (int k = 0; k < 3; k++) {
            float wx = r * (1.55f + k * 0.115f);
            canvas.drawLine(wx - r * 0.04f, -r * 0.12f, wx + r * 0.05f, r * 0.12f, strokePaint);
            canvas.drawLine(wx + r * 0.05f, -r * 0.12f, wx - r * 0.04f, r * 0.12f, strokePaint);
        }
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.05f * dp);
        canvas.drawRoundRect(rect, 1.8f * dp, 1.8f * dp, strokePaint);

        // Twin polished gold collar rings framing the orange upper wrap
        paint.setShader(new LinearGradient(0f, -r * 0.15f, 0f, r * 0.15f,
                new int[]{goldDark, goldLit, goldMid, goldDark}, new float[]{0f, 0.35f, 0.70f, 1f}, Shader.TileMode.CLAMP));
        rect.set(r * 1.44f, -r * 0.145f, r * 1.52f, r * 0.145f);
        canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, paint); canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, strokePaint);
        rect.set(r * 1.86f, -r * 0.145f, r * 1.94f, r * 0.145f);
        canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, paint); canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, strokePaint);
        paint.setShader(null);

        // =====================================================================
        // 3. TWIN SWEEPING DOUBLE-BIT CRESCENT BLADES (SYMMETRIC -Y & +Y)
        // =====================================================================
        for (int side = -1; side <= 1; side += 2) {
            // 3A. Outer gleaming razor-steel crescent blade sweeping into twin sharp horns
            path.reset();
            path.moveTo(r * 1.94f, side * r * 0.18f);
            // Sweeps back smoothly along lower cheek into rear horned tip
            path.cubicTo(r * 1.90f, side * r * 0.56f, r * 1.72f, side * r * 0.78f, r * 1.44f, side * r * 0.90f);
            // Wide razor-sharp outer crescent arc curving forward past the socket into upper horn tip
            path.cubicTo(r * 1.92f, side * r * 1.24f, r * 2.52f, side * r * 1.22f, r * 2.86f, side * r * 0.74f);
            // Sweeps inward along upper cheek back to socket collar
            path.cubicTo(r * 2.52f, side * r * 0.66f, r * 2.48f, side * r * 0.42f, r * 2.48f, side * r * 0.18f);
            path.close();

            paint.setShader(new LinearGradient(r * 1.70f, side * r * 0.25f, r * 2.75f, side * r * 1.15f,
                    new int[]{ironMid, edgeMid, edgeBright, edgeMid}, new float[]{0f, 0.45f, 0.76f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);

            // Gleaming white specular edge arc along the sharpened cutting curve
            path.reset();
            path.moveTo(r * 1.48f, side * r * 0.90f);
            path.cubicTo(r * 1.94f, side * r * 1.20f, r * 2.50f, side * r * 1.18f, r * 2.82f, side * r * 0.75f);
            strokePaint.setColor(edgeBright); strokePaint.setStrokeWidth(1.55f * dp);
            canvas.drawPath(path, strokePaint);

            // 3B. Recessed Dark Gunmetal Inner Blade Cheek + Beveled Flange
            path.reset();
            path.moveTo(r * 1.96f, side * r * 0.18f);
            path.cubicTo(r * 1.96f, side * r * 0.54f, r * 1.88f, side * r * 0.70f, r * 1.78f, side * r * 0.80f);
            path.cubicTo(r * 2.08f, side * r * 0.96f, r * 2.42f, side * r * 0.92f, r * 2.58f, side * r * 0.68f);
            path.cubicTo(r * 2.44f, side * r * 0.56f, r * 2.44f, side * r * 0.36f, r * 2.44f, side * r * 0.18f);
            path.close();

            paint.setShader(new LinearGradient(r * 1.96f, side * r * 0.20f, r * 2.56f, side * r * 0.92f,
                    new int[]{ironDark, ironMid, ironDark}, new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.1f * dp);
            canvas.drawPath(path, strokePaint);

            // 3C. Signature Gold-Trimmed Triangular/Crescent Inlay & Gold Rivet Stud (from Image 1)
            path.reset();
            path.moveTo(r * 2.02f, side * r * 0.72f);
            path.quadTo(r * 2.24f, side * r * 0.84f, r * 2.44f, side * r * 0.68f);
            path.lineTo(r * 2.24f, side * r * 0.54f);
            path.close();
            paint.setColor(0xFF1A1D24); canvas.drawPath(path, paint);
            strokePaint.setColor(goldMid); strokePaint.setStrokeWidth(1.9f * dp); canvas.drawPath(path, strokePaint);
            strokePaint.setColor(goldLit); strokePaint.setStrokeWidth(0.75f * dp); canvas.drawPath(path, strokePaint);

            // Polished gold stud between socket & inlay + twin steel rivets on outer blade flange
            paint.setColor(goldMid); canvas.drawCircle(r * 2.22f, side * r * 0.39f, 2.0f * dp, paint);
            paint.setColor(goldLit); canvas.drawCircle(r * 2.24f, side * r * 0.37f, 0.8f * dp, paint);
            paint.setColor(ironDark);
            canvas.drawCircle(r * 1.94f, side * r * 0.95f, 1.15f * dp, paint);
            canvas.drawCircle(r * 2.52f, side * r * 0.87f, 1.15f * dp, paint);

            // Crisp dark outline framing the full outer crescent blade
            path.reset();
            path.moveTo(r * 1.94f, side * r * 0.18f);
            path.cubicTo(r * 1.90f, side * r * 0.56f, r * 1.72f, side * r * 0.78f, r * 1.44f, side * r * 0.90f);
            path.cubicTo(r * 1.92f, side * r * 1.24f, r * 2.52f, side * r * 1.22f, r * 2.86f, side * r * 0.74f);
            path.cubicTo(r * 2.52f, side * r * 0.66f, r * 2.48f, side * r * 0.42f, r * 2.48f, side * r * 0.18f);
            path.close();
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.3f * dp);
            canvas.drawPath(path, strokePaint);
        }

        // =====================================================================
        // 4. CENTRAL ENGRAVED STEEL SOCKET HOUSING + POLISHED GOLD TOP CAP
        // =====================================================================
        rect.set(r * 1.90f, -r * 0.22f, r * 2.50f, r * 0.22f);
        paint.setShader(new LinearGradient(r * 1.90f, -r * 0.22f, r * 2.50f, r * 0.22f,
                new int[]{ironDark, ironLit, ironMid, ironDark}, new float[]{0f, 0.36f, 0.70f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, 2.2f * dp, 2.2f * dp, paint); paint.setShader(null);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.25f * dp);
        canvas.drawRoundRect(rect, 2.2f * dp, 2.2f * dp, strokePaint);

        // Embossed Norse V-crest & corner rivets on socket face
        strokePaint.setColor(edgeBright); strokePaint.setStrokeWidth(1.05f * dp);
        path.reset();
        path.moveTo(r * 2.42f, -r * 0.13f); path.lineTo(r * 2.08f, 0f); path.lineTo(r * 2.42f, r * 0.13f);
        canvas.drawPath(path, strokePaint);
        strokePaint.setColor(ironDark); strokePaint.setStrokeWidth(0.9f * dp);
        canvas.drawLine(r * 2.02f, 0f, r * 2.42f, 0f, strokePaint);
        paint.setColor(edgeBright);
        canvas.drawCircle(r * 1.98f, -r * 0.14f, 1.0f * dp, paint);
        canvas.drawCircle(r * 1.98f, r * 0.14f, 1.0f * dp, paint);

        // Flat polished gold top finial cap crowning the axe socket
        rect.set(r * 2.48f, -r * 0.20f, r * 2.59f, r * 0.20f);
        paint.setShader(new LinearGradient(0f, -r * 0.20f, 0f, r * 0.20f,
                new int[]{goldDark, goldLit, goldMid, goldDark}, new float[]{0f, 0.36f, 0.70f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, 1.8f * dp, 1.8f * dp, paint); paint.setShader(null);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.15f * dp);
        canvas.drawRoundRect(rect, 1.8f * dp, 1.8f * dp, strokePaint);

        // Restore clean paint state
        paint.setShader(null); paint.setAlpha(255); paint.setStyle(Paint.Style.FILL);
        strokePaint.setAlpha(255); strokePaint.setStyle(Paint.Style.STROKE);
    }

    private static void drawDetailedWarScythe(Canvas canvas, float r, float dp, float slashPhase, float starPhase,
                                              Paint paint, Paint strokePaint, Path path, RectF rect) {
        long now = System.currentTimeMillis();
        float glow = getScytheRedGlowStrength(now);
        float pulse = (glow > 0f) ? (0.78f + 0.22f * (float) Math.sin(starPhase * 9.5f)) * glow : 0f;

        int outlineCol = (glow > 0f) ? 0xFF38060A : 0xFF0E0B10;
        int steelDark  = 0xFF1A1E28;
        int steelMid   = 0xFF475061;
        int steelLit   = 0xFFCBD5E1;
        int goldDark   = 0xFF5C4724;
        int goldMid    = 0xFFB09352;
        int goldLit    = 0xFFE8D59E;
        int shaftDark  = 0xFF100E14;
        int shaftMid   = 0xFF282430;
        int shaftLit   = 0xFF4C4659;

        // =====================================================================
        // 0. 2-SECOND BLOOD-RED REAPER AURA (EVERY 5 SCYTHE KILLS)
        // =====================================================================
        if (glow > 0f) {
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(r * 2.15f, -r * 0.95f, r * 2.15f,
                    new int[]{Color.argb((int) (155 * pulse), 255, 22, 42),
                            Color.argb((int) (75 * pulse), 185, 16, 36),
                            Color.TRANSPARENT},
                    new float[]{0f, 0.54f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(r * 2.15f, -r * 0.95f, r * 2.15f, paint);
            paint.setShader(null);

            // Molten crimson aura tracing the lethal crescent arc
            path.reset();
            path.moveTo(r * 2.86f, -r * 0.08f);
            path.cubicTo(r * 3.38f, -r * 0.96f, r * 2.66f, -r * 1.92f, r * 0.96f, -r * 2.28f);
            path.cubicTo(r * 2.02f, -r * 1.56f, r * 2.52f, -r * 0.86f, r * 2.38f, -r * 0.16f);
            path.close();
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setColor(Color.rgb(255, 24, 40));
            strokePaint.setAlpha((int) (115 * pulse));
            strokePaint.setStrokeWidth(9.5f * dp);
            canvas.drawPath(path, strokePaint);
            strokePaint.setAlpha((int) (195 * pulse));
            strokePaint.setStrokeWidth(4.5f * dp);
            canvas.drawPath(path, strokePaint);
            strokePaint.setAlpha(255);
        }

        // =====================================================================
        // 1. SHARP CURVED REAPER BUTT-SPIKE POMMEL (REAR END OF POLEARM)
        // =====================================================================
        path.reset();
        path.moveTo(-r * 0.12f, -r * 0.10f);
        path.lineTo(-r * 0.34f, -r * 0.18f);
        path.quadTo(-r * 0.62f, -r * 0.06f, -r * 0.92f, -r * 0.24f); // Curved rear fang tip
        path.quadTo(-r * 0.66f, r * 0.12f, -r * 0.28f, r * 0.16f);
        path.lineTo(-r * 0.12f, r * 0.10f);
        path.close();

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(-r * 0.90f, -r * 0.22f, -r * 0.12f, r * 0.16f,
                new int[]{steelLit, steelMid, steelDark}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(outlineCol); strokePaint.setStrokeWidth(1.2f * dp);
        canvas.drawPath(path, strokePaint);

        // =====================================================================
        // 2. SLEEK CURVED GOTHIC OBSIDIAN POLEARM SHAFT + CRIMSON LEATHER GRIP
        // =====================================================================
        path.reset();
        path.moveTo(-r * 0.16f, -r * 0.10f);
        path.quadTo(r * 1.15f, -r * 0.16f, r * 2.54f, -r * 0.11f);
        path.lineTo(r * 2.54f, r * 0.11f);
        path.quadTo(r * 1.15f, r * 0.05f, -r * 0.16f, r * 0.10f);
        path.close();

        paint.setShader(new LinearGradient(0f, -r * 0.14f, 0f, r * 0.14f,
                new int[]{shaftLit, shaftMid, shaftDark}, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setColor(outlineCol); strokePaint.setStrokeWidth(1.25f * dp);
        canvas.drawPath(path, strokePaint);

        // Crimson leather grip wrap centered where the character's hand holds the snath
        paint.setShader(new LinearGradient(0f, -r * 0.13f, 0f, r * 0.13f,
                new int[]{0xFF450A0A, 0xFFB91C1C, 0xFF5C0A0A}, new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
        rect.set(r * 0.44f, -r * 0.125f, r * 1.16f, r * 0.115f);
        canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint); paint.setShader(null);
        strokePaint.setColor(0xFF280505); strokePaint.setStrokeWidth(0.95f * dp);
        for (int k = 0; k < 5; k++) {
            float wx = r * (0.52f + k * 0.13f);
            canvas.drawLine(wx - r * 0.04f, -r * 0.12f, wx + r * 0.04f, r * 0.10f, strokePaint);
        }
        // Subtle metallic ferrule bands framing the leather grip
        paint.setColor(goldMid);
        rect.set(r * 0.40f, -r * 0.135f, r * 0.47f, r * 0.125f); canvas.drawRect(rect, paint);
        rect.set(r * 1.14f, -r * 0.135f, r * 1.21f, r * 0.125f); canvas.drawRect(rect, paint);
        rect.set(r * 2.18f, -r * 0.135f, r * 2.26f, r * 0.125f); canvas.drawRect(rect, paint);

        // Glowing crimson soul-vein running along the upper shaft during 5-kill surge
        if (glow > 0f) {
            strokePaint.setColor(Color.argb((int) (220 * pulse), 255, 50, 60));
            strokePaint.setStrokeWidth(1.25f * dp);
            canvas.drawLine(r * 1.24f, -r * 0.04f, r * 2.24f, -r * 0.04f, strokePaint);
        }

        // =====================================================================
        // 3. MASSIVE RAZOR-SHARP CRESCENT REAPER BLADE (OBSIDIAN + BLOOD STEEL)
        // =====================================================================
        // 3A. Main forged blade body sweeping out to a needle-sharp reaping tip
        path.reset();
        path.moveTo(r * 2.86f, -r * 0.08f);
        // Sweeping outer curved back of the blade all the way to the lethal tip
        path.cubicTo(r * 3.36f, -r * 0.94f, r * 2.66f, -r * 1.90f, r * 0.96f, -r * 2.26f);
        // Razor-honed inner crescent edge with a wicked hooked throat barb near the collar
        path.cubicTo(r * 1.98f, -r * 1.56f, r * 2.48f, -r * 0.94f, r * 2.40f, -r * 0.44f);
        path.lineTo(r * 2.12f, -r * 0.50f); // Cruel inner reaper hook barb!
        path.lineTo(r * 2.34f, -r * 0.24f);
        path.lineTo(r * 2.42f, -r * 0.08f);
        path.close();

        int bladeBack = (glow > 0f) ? 0xFF7F1D1D : 0xFF1F0A10;
        int bladeMid  = (glow > 0f) ? 0xFFFF1E2E : 0xFF991B1B;
        int bladeEdge = (glow > 0f) ? 0xFFFFB4B4 : 0xFFE2E8F0;
        paint.setShader(new LinearGradient(r * 3.10f, -r * 0.42f, r * 1.30f, -r * 1.95f,
                new int[]{bladeBack, bladeMid, bladeEdge}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);

        // 3B. Dark metallic bevel & recessed blood-fuller groove curving inside the blade
        path.reset();
        path.moveTo(r * 2.62f, -r * 0.22f);
        path.cubicTo(r * 2.88f, -r * 0.86f, r * 2.36f, -r * 1.48f, r * 1.38f, -r * 1.96f);
        strokePaint.setColor(glow > 0f ? Color.argb((int) (235 * pulse), 255, 110, 110) : 0xFF450A0A);
        strokePaint.setStrokeWidth(2.4f * dp);
        canvas.drawPath(path, strokePaint);

        // 3C. Gleaming razor-sharp inner cutting edge specular glint
        path.reset();
        path.moveTo(r * 2.38f, -r * 0.44f);
        path.cubicTo(r * 2.48f, -r * 0.94f, r * 1.98f, -r * 1.56f, r * 1.00f, -r * 2.24f);
        strokePaint.setColor(glow > 0f ? Color.argb((int) (250 * pulse), 255, 225, 225) : 0xFFF8FAFC);
        strokePaint.setStrokeWidth((glow > 0f ? 2.0f : 1.3f) * dp);
        canvas.drawPath(path, strokePaint);

        // Crisp dark outline around the full crescent blade
        path.reset();
        path.moveTo(r * 2.86f, -r * 0.08f);
        path.cubicTo(r * 3.36f, -r * 0.94f, r * 2.66f, -r * 1.90f, r * 0.96f, -r * 2.26f);
        path.cubicTo(r * 1.98f, -r * 1.56f, r * 2.48f, -r * 0.94f, r * 2.40f, -r * 0.44f);
        path.lineTo(r * 2.12f, -r * 0.50f);
        path.lineTo(r * 2.34f, -r * 0.24f);
        path.lineTo(r * 2.42f, -r * 0.08f);
        path.close();
        strokePaint.setColor(outlineCol); strokePaint.setStrokeWidth(1.3f * dp);
        canvas.drawPath(path, strokePaint);

        // =====================================================================
        // 4. ARMORED GOTHIC SPINE RIDGE + SINGLE WICKED DORSAL COUNTER-FANG
        //    (REPLACES THE BROOM/FORK WITH A SLEEK, TERRIFYING REAPER CREST!)
        // =====================================================================
        // 4A. Tapered dark-gold & obsidian armored rib hugging the upper outer spine of the blade
        path.reset();
        path.moveTo(r * 2.32f, -r * 0.14f);
        path.lineTo(r * 2.88f, -r * 0.16f);
        path.cubicTo(r * 3.24f, -r * 0.72f, r * 2.94f, -r * 1.28f, r * 2.28f, -r * 1.68f); // Tapers cleanly into outer spine
        path.cubicTo(r * 2.78f, -r * 1.22f, r * 2.98f, -r * 0.76f, r * 2.72f, -r * 0.30f);
        path.lineTo(r * 2.38f, -r * 0.22f);
        path.close();
        paint.setShader(new LinearGradient(r * 2.32f, -r * 1.65f, r * 3.16f, -r * 0.14f,
                new int[]{goldLit, goldMid, goldDark}, new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setColor(outlineCol); strokePaint.setStrokeWidth(1.15f * dp);
        canvas.drawPath(path, strokePaint);

        // 4B. Sleek Gothic Collar Housing + Single Curved Swept-Back Reaper Counter-Fang (+Y side)
        path.reset();
        path.moveTo(r * 2.28f, -r * 0.16f);
        path.lineTo(r * 2.92f, -r * 0.18f);
        path.quadTo(r * 3.10f, r * 0.04f, r * 2.88f, r * 0.22f);
        // Single menacing aerodynamic curved counter-horn sweeping smoothly back along shaft
        path.cubicTo(r * 2.76f, r * 0.44f, r * 2.40f, r * 0.62f, r * 1.98f, r * 0.66f); // Sharp counter-fang tip!
        path.cubicTo(r * 2.26f, r * 0.48f, r * 2.46f, r * 0.30f, r * 2.46f, r * 0.14f);
        path.lineTo(r * 2.26f, r * 0.16f);
        path.close();

        paint.setShader(new LinearGradient(r * 2.00f, r * 0.64f, r * 3.04f, -r * 0.16f,
                new int[]{steelLit, steelMid, steelDark}, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setColor(outlineCol); strokePaint.setStrokeWidth(1.25f * dp);
        canvas.drawPath(path, strokePaint);

        // Gold trim bevel tracing the outer ridge of the curved counter-fang
        path.reset();
        path.moveTo(r * 2.86f, r * 0.16f);
        path.quadTo(r * 2.54f, r * 0.48f, r * 2.06f, r * 0.62f);
        strokePaint.setColor(glow > 0f ? Color.argb((int) (235 * pulse), 255, 85, 85) : goldLit);
        strokePaint.setStrokeWidth(1.1f * dp);
        canvas.drawPath(path, strokePaint);

        // 4C. Faceted Glowing Crimson Soul-Diamond embedded in the scythe socket (replaces the round eye!)
        float gx = r * 2.66f, gy = 0f;
        path.reset();
        path.moveTo(gx + r * 0.18f, gy);
        path.lineTo(gx, gy - r * 0.11f);
        path.lineTo(gx - r * 0.18f, gy);
        path.lineTo(gx, gy + r * 0.11f);
        path.close();
        paint.setColor(glow > 0f ? Color.rgb(255, 64, 72) : 0xFFDC2626);
        canvas.drawPath(path, paint);
        paint.setColor(glow > 0f ? Color.WHITE : 0xFFFCA5A5);
        canvas.drawCircle(gx + r * 0.03f, gy - r * 0.02f, r * 0.04f, paint);
        strokePaint.setColor(goldLit); strokePaint.setStrokeWidth(1.0f * dp);
        canvas.drawPath(path, strokePaint);

        // Restore clean paint state
        paint.setShader(null);
        paint.setAlpha(255);
        paint.setStyle(Paint.Style.FILL);
        strokePaint.setAlpha(255);
        strokePaint.setStyle(Paint.Style.STROKE);
    }

    public static void drawFlyingWarHammer(Canvas canvas, float x, float y, float r, float dp,
                                           float spinDeg, float starPhase,
                                           Paint paint, Paint strokePaint, Path path, RectF rect) {
        // Ground contact shadow beneath the flying hammer
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(95, 0, 0, 0));
        canvas.drawOval(x - r * 0.85f, y + r * 0.32f, x + r * 0.85f, y + r * 0.88f, paint);

        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(spinDeg);

        // Spinning golden kinetic wind rings around the flying war hammer
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.argb(125, 250, 204, 21));
        strokePaint.setStrokeWidth(3.2f * dp);
        canvas.drawArc(-r * 1.45f, -r * 1.45f, r * 1.45f, r * 1.45f, 0f, 120f, false, strokePaint);
        canvas.drawArc(-r * 1.45f, -r * 1.45f, r * 1.45f, r * 1.45f, 180f, 120f, false, strokePaint);
        strokePaint.setAlpha(255);

        // Center the ornate Norse hammer on its mass center so it spins naturally
        canvas.translate(-r * 1.65f, 0f);
        drawDetailedWarHammer(canvas, r, dp, 0.8f, starPhase, true, paint, strokePaint, path, rect);
        canvas.restore();
    }

    private static void drawDetailedWarHammer(Canvas canvas, float r, float dp, float slashPhase,
                                              float starPhase, boolean charged,
                                              Paint paint, Paint strokePaint, Path path, RectF rect) {
        int outline    = 0xFF141210;
        int steelDark  = 0xFF333942;
        int steelMid   = 0xFF646E7A;
        int steelLit   = 0xFFB8C2CC;
        int bronzeDark = 0xFF4F3B24;
        int bronzeMid  = 0xFF9C7B4F;
        int bronzeLit  = 0xFFD9BC8A;
        int woodDark   = 0xFF422310;
        int woodMid    = 0xFF784320;
        int woodLit    = 0xFFA66638;

        float chargePulse = charged ? (0.72f + 0.28f * (float) Math.sin(starPhase * 8.5f)) : 0f;

        // 0. Charged Golden-Amber Rune Aura when 10 kills reached (next swing throws!)
        if (charged) {
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(r * 2.26f, 0f, r * 1.18f,
                    new int[]{Color.argb((int) (140 * chargePulse), 250, 204, 21),
                            Color.argb((int) (68 * chargePulse), 245, 158, 11), Color.TRANSPARENT},
                    new float[]{0.15f, 0.60f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(r * 2.26f, 0f, r * 1.18f, paint);
            paint.setShader(null);
        }

        // =====================================================================
        // 1. FLARED ENGRAVED IRON POMMEL CAP (EXTENDS BEHIND THE PLAYER'S HAND)
        // =====================================================================
        paint.setStyle(Paint.Style.FILL);
        path.reset();
        path.moveTo(r * 0.14f, -r * 0.19f);
        path.lineTo(r * 0.42f, -r * 0.13f);
        path.lineTo(r * 0.42f, r * 0.13f);
        path.lineTo(r * 0.14f, r * 0.19f);
        path.quadTo(r * 0.08f, 0f, r * 0.14f, -r * 0.19f);
        path.close();
        paint.setShader(new LinearGradient(r * 0.12f, -r * 0.18f, r * 0.42f, r * 0.18f,
                new int[]{steelDark, steelLit, steelMid, steelDark}, new float[]{0f, 0.35f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.25f * dp);
        canvas.drawPath(path, strokePaint);
        // Bronze pommel ring accent
        strokePaint.setColor(bronzeMid); strokePaint.setStrokeWidth(1.2f * dp);
        canvas.drawLine(r * 0.36f, -r * 0.13f, r * 0.36f, r * 0.13f, strokePaint);

        // =====================================================================
        // 2. CARVED HARDWOOD SHAFT + CRIMSON LEATHER GRIP WRAP (CENTERED IN HAND)
        // =====================================================================
        rect.set(r * 0.40f, -r * 0.115f, r * 1.98f, r * 0.115f);
        paint.setShader(new LinearGradient(0f, -r * 0.12f, 0f, r * 0.12f,
                new int[]{woodDark, woodLit, woodMid, woodDark}, new float[]{0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint); paint.setShader(null);
        // Fine wood grain lines along upper shaft
        strokePaint.setColor(woodDark); strokePaint.setAlpha(135); strokePaint.setStrokeWidth(0.8f * dp);
        canvas.drawLine(r * 1.24f, -r * 0.045f, r * 1.88f, -r * 0.045f, strokePaint);
        canvas.drawLine(r * 1.28f, r * 0.045f, r * 1.86f, r * 0.045f, strokePaint);
        strokePaint.setAlpha(255);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.2f * dp);
        canvas.drawRoundRect(rect, 2f * dp, 2f * dp, strokePaint);

        // Crimson-leather wrapped handle grip (sits right in the player's gripping hand at r*0.78)
        rect.set(r * 0.48f, -r * 0.13f, r * 1.18f, r * 0.13f);
        paint.setShader(new LinearGradient(0f, -r * 0.13f, 0f, r * 0.13f,
                new int[]{0xFF450A0A, 0xFFB91C1C, 0xFF7F1D1D, 0xFF2E0707}, new float[]{0f, 0.34f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint); paint.setShader(null);
        // Criss-cross leather wrap bands + steel binding ferrules
        strokePaint.setColor(0xFF2E0707); strokePaint.setStrokeWidth(1.0f * dp);
        for (int k = 0; k < 5; k++) {
            float wx = r * (0.56f + k * 0.13f);
            canvas.drawLine(wx - r * 0.04f, -r * 0.12f, wx + r * 0.04f, r * 0.12f, strokePaint);
        }
        paint.setColor(steelMid);
        rect.set(r * 0.44f, -r * 0.145f, r * 0.52f, r * 0.145f); canvas.drawRect(rect, paint);
        rect.set(r * 1.15f, -r * 0.145f, r * 1.23f, r * 0.145f); canvas.drawRect(rect, paint);
        // Heavy neck collar right beneath hammerhead
        paint.setShader(new LinearGradient(0f, -r * 0.17f, 0f, r * 0.17f, steelDark, steelLit, Shader.TileMode.CLAMP));
        rect.set(r * 1.76f, -r * 0.165f, r * 1.96f, r * 0.165f);
        canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint); paint.setShader(null);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.1f * dp); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, strokePaint);

        // =====================================================================
        // 3. MASSIVE STEPPED BEVELED NORSE WAR-HAMMER HEAD (MATCHING IMAGE 1)
        // =====================================================================
        // 3A. Top bronze/iron finial cap crowning the hammerhead
        path.reset();
        path.moveTo(r * 2.60f, -r * 0.22f);
        path.lineTo(r * 2.74f, -r * 0.16f);
        path.quadTo(r * 2.84f, 0f, r * 2.74f, r * 0.16f);
        path.lineTo(r * 2.60f, r * 0.22f);
        path.close();
        paint.setShader(new LinearGradient(r * 2.60f, -r * 0.22f, r * 2.82f, r * 0.22f,
                new int[]{bronzeDark, bronzeLit, bronzeMid}, new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.2f * dp); canvas.drawPath(path, strokePaint);

        // 3B. Twin Stepped Octagonal Striking Faces (upper -Y and lower +Y hammer ends)
        for (int side = -1; side <= 1; side += 2) {
            float yInner = side * r * 0.34f;
            float yMid   = side * r * 0.68f;
            float yOuter = side * r * 0.78f;

            // Main heavy forged iron striking block
            path.reset();
            path.moveTo(r * 1.92f, yInner);
            path.lineTo(r * 1.88f, yMid);
            path.lineTo(r * 2.02f, yOuter);
            path.lineTo(r * 2.54f, yOuter);
            path.lineTo(r * 2.68f, yMid);
            path.lineTo(r * 2.64f, yInner);
            path.close();

            paint.setShader(new LinearGradient(r * 1.88f, yInner, r * 2.68f, yOuter,
                    new int[]{steelDark, steelLit, steelMid, steelDark}, new float[]{0f, 0.36f, 0.70f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);

            // Recessed antiqued bronze side plate + metallic rivets
            rect.set(r * 2.02f, Math.min(yInner + side * r * 0.08f, yMid - side * r * 0.06f),
                    r * 2.54f, Math.max(yInner + side * r * 0.08f, yMid - side * r * 0.06f));
            paint.setColor(bronzeDark); canvas.drawRect(rect, paint);
            strokePaint.setColor(charged ? Color.rgb(253, 224, 71) : bronzeLit);
            strokePaint.setStrokeWidth(1.05f * dp);
            canvas.drawRect(rect, strokePaint);

            // Engraved geometric Nordic fretwork lines inside the face
            float cyFace = (yInner + yMid) * 0.5f;
            strokePaint.setColor(charged ? Color.argb((int) (235 * chargePulse), 255, 238, 120) : bronzeMid);
            strokePaint.setStrokeWidth(0.9f * dp);
            canvas.drawLine(r * 2.10f, cyFace, r * 2.46f, cyFace, strokePaint);
            canvas.drawLine(r * 2.28f, cyFace - r * 0.09f, r * 2.28f, cyFace + r * 0.09f, strokePaint);

            // Crisp beveled outer contour
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.3f * dp);
            canvas.drawPath(path, strokePaint);
            // Bright chamfered metallic edge highlight along striking face
            strokePaint.setColor(steelLit); strokePaint.setStrokeWidth(1.0f * dp);
            canvas.drawLine(r * 2.04f, yMid, r * 2.52f, yMid, strokePaint);
        }

        // 3C. Central Reinforced Bronze & Iron Medallion Housing
        rect.set(r * 1.94f, -r * 0.36f, r * 2.62f, r * 0.36f);
        paint.setShader(new LinearGradient(r * 1.94f, -r * 0.36f, r * 2.62f, r * 0.36f,
                new int[]{bronzeDark, bronzeLit, bronzeMid, bronzeDark}, new float[]{0f, 0.36f, 0.70f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, 2.5f * dp, 2.5f * dp, paint); paint.setShader(null);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.3f * dp);
        canvas.drawRoundRect(rect, 2.5f * dp, 2.5f * dp, strokePaint);

        // Twin heavy iron clamp bands strapping the center block + 4 corner rivets
        paint.setColor(steelDark);
        rect.set(r * 1.96f, -r * 0.36f, r * 2.06f, r * 0.36f); canvas.drawRect(rect, paint);
        rect.set(r * 2.50f, -r * 0.36f, r * 2.60f, r * 0.36f); canvas.drawRect(rect, paint);
        paint.setColor(steelLit);
        float[] rxR = { r * 2.01f, r * 2.55f };
        for (float rx : rxR) {
            canvas.drawCircle(rx, -r * 0.24f, 1.3f * dp, paint);
            canvas.drawCircle(rx, r * 0.24f, 1.3f * dp, paint);
        }

        // Central engraved Norse circular emblem (glows bright molten gold when 10-kill throw is charged!)
        float cxHead = r * 2.28f;
        paint.setColor(charged ? Color.rgb(254, 240, 138) : bronzeDark);
        canvas.drawCircle(cxHead, 0f, r * 0.20f, paint);
        strokePaint.setColor(charged ? Color.rgb(255, 255, 255) : bronzeLit);
        strokePaint.setStrokeWidth(1.25f * dp);
        canvas.drawCircle(cxHead, 0f, r * 0.20f, strokePaint);
        // Crossed Norse rune knot inside medallion
        strokePaint.setColor(charged ? Color.rgb(217, 119, 6) : bronzeLit);
        strokePaint.setStrokeWidth(1.05f * dp);
        canvas.drawLine(cxHead - r * 0.11f, -r * 0.11f, cxHead + r * 0.11f, r * 0.11f, strokePaint);
        canvas.drawLine(cxHead + r * 0.11f, -r * 0.11f, cxHead - r * 0.11f, r * 0.11f, strokePaint);

        paint.setShader(null); paint.setAlpha(255); paint.setStyle(Paint.Style.FILL);
        strokePaint.setAlpha(255); strokePaint.setStyle(Paint.Style.STROKE);
    }

    private static void drawFlexibleUrumiRibbon(Canvas canvas, float startX, float r, float dp,
                                                int ribbonIdx, float t, int dir, int color,
                                                int alpha, float strokeW, Path path, Paint strokePaint) {
        final int segs = 12;
        float len = r * (ribbonIdx == 1 ? 4.65f : (ribbonIdx == 0 ? 4.05f : 3.55f));
        float segLen = len / segs;

        // Flexible steel curves backward from centrifugal lag early, then snaps taut & whips past at apex
        float lagCurve = dir * (1.55f - 1.15f * t) * (1.0f + (ribbonIdx - 1) * 0.14f);
        float px = startX;
        float py = (ribbonIdx - 1) * r * 0.08f;

        path.reset();
        path.moveTo(px, py);
        for (int s = 1; s <= segs; s++) {
            float u = s / (float) segs;
            float whipWave = (float) Math.sin(u * 5.8f - t * 11.5f + ribbonIdx * 1.6f) * (0.34f * u);
            float ang = (ribbonIdx - 1) * 0.13f + lagCurve * (u * u * 1.75f + u * 0.65f) + whipWave;
            px += (float) Math.cos(ang) * segLen;
            py += (float) Math.sin(ang) * segLen;
            path.lineTo(px, py);
        }

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setColor(color);
        strokePaint.setAlpha(Math.max(0, Math.min(255, alpha)));
        strokePaint.setStrokeWidth(strokeW);
        canvas.drawPath(path, strokePaint);
    }

    // =========================================================================
    // 5. TOP-DOWN REAL-LIFE HELD GUNS ON THE CHARACTER
    // =========================================================================
    public static void drawTopDownGun(Canvas canvas, float gx, float gy, float r, float dp, int weaponType,
                                      float starPhase, Paint paint, Paint strokePaint, Path path, RectF rect) {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.parseColor("#0D1B2A"));
        strokePaint.setStrokeWidth(2.0f * dp);
        paint.setStyle(Paint.Style.FILL);

        switch (weaponType) {
            case WEAPON_M1_GARAND: {
                paint.setColor(Color.parseColor("#92400E"));
                rect.set(gx - r * 0.15f, gy - r * 0.16f, gx + r * 1.85f, gy + r * 0.16f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                paint.setColor(Color.parseColor("#475569"));
                rect.set(gx + r * 0.45f, gy - r * 0.12f, gx + r * 1.15f, gy + r * 0.12f); canvas.drawRect(rect, paint);
                rect.set(gx + r * 1.85f, gy - r * 0.08f, gx + r * 2.68f, gy + r * 0.08f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_MP5SD: {
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(gx, gy - r * 0.16f, gx + r * 1.15f, gy + r * 0.16f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                paint.setColor(Color.parseColor("#0F766E"));
                rect.set(gx + r * 1.10f, gy - r * 0.18f, gx + r * 2.15f, gy + r * 0.18f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                break;
            }
            case WEAPON_M249_SAW: {
                // Big olive ammo box poking to the left
                paint.setColor(Color.parseColor("#15803D"));
                rect.set(gx + r * 0.35f, gy - r * 0.60f, gx + r * 1.05f, gy - r * 0.16f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                paint.setColor(Color.parseColor("#334155"));
                rect.set(gx, gy - r * 0.22f, gx + r * 1.65f, gy + r * 0.22f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(gx + r * 1.65f, gy - r * 0.10f, gx + r * 2.55f, gy + r * 0.10f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_DOUBLE_BARREL: {
                paint.setColor(Color.parseColor("#9A3412"));
                rect.set(gx, gy - r * 0.17f, gx + r * 0.88f, gy + r * 0.17f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                // Side-by-side twin 12-gauge barrels
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(gx + r * 0.85f, gy - r * 0.20f, gx + r * 2.15f, gy - r * 0.02f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(gx + r * 0.85f, gy + r * 0.02f, gx + r * 2.15f, gy + r * 0.20f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_STEYR_AUG: {
                paint.setColor(Color.parseColor("#3F6212"));
                rect.set(gx - r * 0.20f, gy - r * 0.18f, gx + r * 1.55f, gy + r * 0.18f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(gx + r * 0.45f, gy - r * 0.10f, gx + r * 1.32f, gy + r * 0.10f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(gx + r * 1.55f, gy - r * 0.08f, gx + r * 2.45f, gy + r * 0.08f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_M202_FLASH: {
                // Bulky boxy 4-tube olive launcher resting on right shoulder
                paint.setColor(Color.parseColor("#3F6212"));
                rect.set(gx - r * 0.95f, gy - r * 0.34f, gx + r * 1.85f, gy + r * 0.34f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                paint.setColor(Color.parseColor("#EF4444"));
                rect.set(gx - r * 1.25f, gy - r * 0.26f, gx - r * 0.92f, gy + r * 0.26f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                // Center tube seam
                strokePaint.setColor(Color.parseColor("#1A2E05")); strokePaint.setStrokeWidth(1.5f * dp);
                canvas.drawLine(gx - r * 0.90f, gy, gx + r * 1.80f, gy, strokePaint);
                break;
            }
        }
    }

    // =========================================================================
    // 6. UNIQUE PROJECTILE RENDERING FOR ALL 6 NEW GUNS
    // =========================================================================
    public static void drawProjectile(Canvas canvas, float x, float y, float dx, float dy, float radius,
                                      int weaponType, int life, float dp, float starPhase,
                                      Paint paint, Paint strokePaint, Path path, RectF rect) {
        paint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        float angleDeg = (float) Math.toDegrees(Math.atan2(dy, dx));

        if (weaponType == WEAPON_M202_FLASH) {
            // Blazing 66mm M74 incendiary rocket
            canvas.save(); canvas.translate(x, y); canvas.rotate(angleDeg);
            paint.setColor(Color.parseColor("#66F97316"));
            canvas.drawCircle(-4f * dp, 0f, radius * 1.5f, paint);
            paint.setColor(Color.parseColor("#3F6212"));
            rect.set(-9f * dp, -3.5f * dp, 6f * dp, 3.5f * dp); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
            paint.setColor(Color.parseColor("#EF4444"));
            path.reset(); path.moveTo(5f * dp, -4.2f * dp); path.lineTo(13f * dp, 0f); path.lineTo(5f * dp, 4.2f * dp); path.close();
            canvas.drawPath(path, paint);
            paint.setColor((life % 4 < 2) ? Color.parseColor("#FEF08A") : Color.parseColor("#F97316"));
            canvas.drawCircle(-11f * dp, 0f, 4.8f * dp, paint);
            canvas.restore();
            return;
        }

        if (weaponType == WEAPON_DOUBLE_BARREL) {
            paint.setColor(Color.parseColor("#FB923C")); canvas.drawCircle(x, y, radius * 1.1f, paint);
            paint.setColor(Color.parseColor("#FEF08A")); canvas.drawCircle(x, y, radius * 0.55f, paint);
            return;
        }

        canvas.save(); canvas.translate(x, y); canvas.rotate(angleDeg);
        int col = (weaponType == WEAPON_MP5SD) ? Color.parseColor("#2DD4BF")
                : (weaponType == WEAPON_STEYR_AUG ? Color.parseColor("#4ADE80")
                : (weaponType == WEAPON_M249_SAW ? Color.parseColor("#FB923C") : Color.parseColor("#FDE047")));
        paint.setColor(col);
        float lenMult = (weaponType == WEAPON_M1_GARAND || weaponType == WEAPON_STEYR_AUG) ? 2.6f : 1.8f;
        rect.set(-radius * lenMult, -radius * 0.60f, radius * lenMult, radius * 0.60f);
        canvas.drawRoundRect(rect, radius, radius, paint);
        canvas.restore();
    }
}