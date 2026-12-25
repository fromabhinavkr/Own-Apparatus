package com.abhinav.ownapp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.util.concurrent.ExecutorService;

@SuppressWarnings("all")
public class ThriveWeaponPack {

    // 10 New Unique Player Weapons (ID 8 is reserved for Enemy Bomber's WEAPON_BOMB)
    public static final int WEAPON_MINIGUN = 9;
    public static final int WEAPON_GRENADE_LAUNCHER = 10;
    public static final int WEAPON_CROSSBOW = 11;
    public static final int WEAPON_RAILGUN = 12;
    public static final int WEAPON_CRYO_CANNON = 13;
    public static final int WEAPON_PLASMA_RIFLE = 14;
    public static final int WEAPON_ACID_SPRAYER = 15;
    public static final int WEAPON_SAWBLADE = 16;
    public static final int WEAPON_GRAVITY_GUN = 17;
    public static final int WEAPON_DUAL_SMG = 18;

    public static final int TOTAL_PLAYER_WEAPONS = 39; // Knife(-1), 0..7, 9..18, 19..28, 29..38

    public static boolean isNewWeapon(int weaponType) {
        return (weaponType >= WEAPON_MINIGUN && weaponType <= WEAPON_DUAL_SMG)
                || ThriveRealWeaponPack.isRealWeapon(weaponType)
                || ThriveLegendWeaponPack.isLegendWeapon(weaponType);
    }

    public static int getNextPlayerWeapon(int currentWeapon) {
        if (currentWeapon == Thrive2ndActivity.WEAPON_ELECTRIC) return WEAPON_MINIGUN;
        if (currentWeapon == WEAPON_DUAL_SMG) return ThriveRealWeaponPack.WEAPON_AK47;
        if (currentWeapon == ThriveRealWeaponPack.WEAPON_KATANA) return ThriveLegendWeaponPack.WEAPON_URUMI;
        if (currentWeapon == ThriveLegendWeaponPack.WEAPON_M202_FLASH) return Thrive2ndActivity.WEAPON_KNIFE;
        return currentWeapon + 1;
    }

    public static int getStatsIndex(int weaponType) {
        if (weaponType == Thrive2ndActivity.WEAPON_KNIFE) return 0;
        if (weaponType >= 0 && weaponType <= 7) return weaponType + 1;
        if (isNewWeapon(weaponType)) return weaponType;
        return -1;
    }

    public static int mapPickupKindToWeapon(int kind) {
        if (ThriveRealWeaponPack.isRealWeapon(kind)) return kind;
        if (ThriveLegendWeaponPack.isLegendWeapon(kind)) return kind;
        switch (kind) {
            case 2: return Thrive2ndActivity.WEAPON_MACHINE_GUN;
            case 3: return Thrive2ndActivity.WEAPON_SHOTGUN;
            case 4: return Thrive2ndActivity.WEAPON_ROCKET;
            case 5: return Thrive2ndActivity.WEAPON_FLAMETHROWER;
            case 6: return Thrive2ndActivity.WEAPON_SNIPER;
            case 7: return Thrive2ndActivity.WEAPON_LASER;
            case 8: return Thrive2ndActivity.WEAPON_ELECTRIC;
            case 9: return WEAPON_MINIGUN;
            case 10: return WEAPON_GRENADE_LAUNCHER;
            case 11: return WEAPON_CROSSBOW;
            case 12: return WEAPON_RAILGUN;
            case 13: return WEAPON_CRYO_CANNON;
            case 14: return WEAPON_PLASMA_RIFLE;
            case 15: return WEAPON_ACID_SPRAYER;
            case 16: return WEAPON_SAWBLADE;
            case 17: return WEAPON_GRAVITY_GUN;
            case 18: return WEAPON_DUAL_SMG;
            default: return Thrive2ndActivity.WEAPON_EAGLE;
        }
    }

    public static float getWeightSpeedMultiplier(int weaponType) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) return ThriveRealWeaponPack.getWeightSpeedMultiplier(weaponType);
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) return ThriveLegendWeaponPack.getWeightSpeedMultiplier(weaponType);
        switch (weaponType) {
            case WEAPON_MINIGUN: return 0.72f;
            case WEAPON_GRENADE_LAUNCHER: return 0.82f;
            case WEAPON_CROSSBOW: return 0.98f;
            case WEAPON_RAILGUN: return 0.78f;
            case WEAPON_CRYO_CANNON: return 0.86f;
            case WEAPON_PLASMA_RIFLE: return 0.91f;
            case WEAPON_ACID_SPRAYER: return 0.88f;
            case WEAPON_SAWBLADE: return 0.93f;
            case WEAPON_GRAVITY_GUN: return 0.83f;
            case WEAPON_DUAL_SMG: return 1.14f;
            default: return 1.0f;
        }

    }

    public static float getScopeDistance(int weaponType, float dp) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) return ThriveRealWeaponPack.getScopeDistance(weaponType, dp);
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) return ThriveLegendWeaponPack.getScopeDistance(weaponType, dp);
        switch (weaponType) {
            case WEAPON_MINIGUN: return 470f * dp;
            case WEAPON_GRENADE_LAUNCHER: return 430f * dp;
            case WEAPON_CROSSBOW: return 600f * dp;
            case WEAPON_RAILGUN: return 780f * dp;
            case WEAPON_CRYO_CANNON: return 330f * dp;
            case WEAPON_PLASMA_RIFLE: return 490f * dp;
            case WEAPON_ACID_SPRAYER: return 290f * dp;
            case WEAPON_SAWBLADE: return 460f * dp;
            case WEAPON_GRAVITY_GUN: return 450f * dp;
            case WEAPON_DUAL_SMG: return 360f * dp;
            default: return 380f * dp;
        }
    }

    public static float getTargetCameraZoom(int weaponType) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) return ThriveRealWeaponPack.getTargetCameraZoom(weaponType);
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) return ThriveLegendWeaponPack.getTargetCameraZoom(weaponType);
        switch (weaponType) {
            case WEAPON_MINIGUN: return 0.90f;
            case WEAPON_GRENADE_LAUNCHER: return 0.93f;
            case WEAPON_CROSSBOW: return 0.87f;
            case WEAPON_RAILGUN: return 0.79f;
            case WEAPON_CRYO_CANNON: return 0.98f;
            case WEAPON_PLASMA_RIFLE: return 0.94f;
            case WEAPON_ACID_SPRAYER: return 1.00f;
            case WEAPON_SAWBLADE: return 0.96f;
            case WEAPON_GRAVITY_GUN: return 0.92f;
            case WEAPON_DUAL_SMG: return 1.01f;
            default: return 1.00f;
        }
    }

    public static int getDefaultAmmo(int weaponType) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) return ThriveRealWeaponPack.getDefaultAmmo(weaponType);
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) return ThriveLegendWeaponPack.getDefaultAmmo(weaponType);
        switch (weaponType) {
            case WEAPON_MINIGUN: return 140;
            case WEAPON_GRENADE_LAUNCHER: return 18;
            case WEAPON_CROSSBOW: return 20;
            case WEAPON_RAILGUN: return 10;
            case WEAPON_CRYO_CANNON: return 50;
            case WEAPON_PLASMA_RIFLE: return 40;
            case WEAPON_ACID_SPRAYER: return 65;
            case WEAPON_SAWBLADE: return 22;
            case WEAPON_GRAVITY_GUN: return 12;
            case WEAPON_DUAL_SMG: return 110;
            default: return -1;
        }
    }

    public static long getCooldownMs(int weaponType) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) return ThriveRealWeaponPack.getCooldownMs(weaponType);
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) return ThriveLegendWeaponPack.getCooldownMs(weaponType);
        switch (weaponType) {
            case WEAPON_MINIGUN: return 52L;
            case WEAPON_GRENADE_LAUNCHER: return 640L;
            case WEAPON_CROSSBOW: return 460L;
            case WEAPON_RAILGUN: return 880L;
            case WEAPON_CRYO_CANNON: return 135L;
            case WEAPON_PLASMA_RIFLE: return 255L;
            case WEAPON_ACID_SPRAYER: return 80L;
            case WEAPON_SAWBLADE: return 380L;
            case WEAPON_GRAVITY_GUN: return 920L;
            case WEAPON_DUAL_SMG: return 72L;
            default: return 225L;
        }
    }

    public static String getShortName(int weaponType) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) return ThriveRealWeaponPack.getShortName(weaponType);
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) return ThriveLegendWeaponPack.getShortName(weaponType);
        switch (weaponType) {
            case WEAPON_MINIGUN: return "M134 Minigun";
            case WEAPON_GRENADE_LAUNCHER: return "MGL-6 Grenade";
            case WEAPON_CROSSBOW: return "Crossbow";
            case WEAPON_RAILGUN: return "Gauss Railgun";
            case WEAPON_CRYO_CANNON: return "Cryo Cannon";
            case WEAPON_PLASMA_RIFLE: return "Plasma Rifle";
            case WEAPON_ACID_SPRAYER: return "Bio-Acid Gun";
            case WEAPON_SAWBLADE: return "Ripper Saw";
            case WEAPON_GRAVITY_GUN: return "Vortex Gun";
            case WEAPON_DUAL_SMG: return "Dual SMGs";
            default: return "Eagle Gun";
        }
    }

    public static String getPowerDetails(int weaponType) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) return ThriveRealWeaponPack.getPowerDetails(weaponType);
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) return ThriveLegendWeaponPack.getPowerDetails(weaponType);
        switch (weaponType) {
            case WEAPON_MINIGUN: return "DMG: 24 • Rotary Hail";
            case WEAPON_GRENADE_LAUNCHER: return "DMG: 110 • Bounce Cluster";
            case WEAPON_CROSSBOW: return "DMG: 115 • Multi-Pierce";
            case WEAPON_RAILGUN: return "DMG: 170 • Wall-Piercer";
            case WEAPON_CRYO_CANNON: return "DMG: 26 • Freeze & 2x Shatter";
            case WEAPON_PLASMA_RIFLE: return "DMG: 62 • Homing Orbs";
            case WEAPON_ACID_SPRAYER: return "DMG: 16+ • Corrosive DoT";
            case WEAPON_SAWBLADE: return "DMG: 85 • 4x Ricochet Blade";
            case WEAPON_GRAVITY_GUN: return "DMG: 85+ • Black Hole Pull";
            case WEAPON_DUAL_SMG: return "DMG: 17x2 • Fast Akimbo";
            default: return "DMG: 32 • Med Scope";
        }
    }

    public static int getScopeColor(int weaponType) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) return ThriveRealWeaponPack.getScopeColor(weaponType);
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) return ThriveLegendWeaponPack.getScopeColor(weaponType);
        switch (weaponType) {
            case WEAPON_MINIGUN: return Color.parseColor("#F59E0B");
            case WEAPON_GRENADE_LAUNCHER: return Color.parseColor("#84CC16");
            case WEAPON_CROSSBOW: return Color.parseColor("#E2E8F0");
            case WEAPON_RAILGUN: return Color.parseColor("#38BDF8");
            case WEAPON_CRYO_CANNON: return Color.parseColor("#67E8F9");
            case WEAPON_PLASMA_RIFLE: return Color.parseColor("#E879F9");
            case WEAPON_ACID_SPRAYER: return Color.parseColor("#A3E635");
            case WEAPON_SAWBLADE: return Color.parseColor("#CBD5E1");
            case WEAPON_GRAVITY_GUN: return Color.parseColor("#A855F7");
            case WEAPON_DUAL_SMG: return Color.parseColor("#FBBF24");
            default: return Color.parseColor("#FACC15");
        }
    }

    public static int getCrateAuraColor(int weaponType) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) return ThriveRealWeaponPack.getCrateAuraColor(weaponType);
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) return ThriveLegendWeaponPack.getCrateAuraColor(weaponType);
        switch (weaponType) {
            case WEAPON_MINIGUN: return Color.parseColor("#F59E0B");
            case WEAPON_GRENADE_LAUNCHER: return Color.parseColor("#22C55E");
            case WEAPON_CROSSBOW: return Color.parseColor("#CBD5E1");
            case WEAPON_RAILGUN: return Color.parseColor("#38BDF8");
            case WEAPON_CRYO_CANNON: return Color.parseColor("#22D3EE");
            case WEAPON_PLASMA_RIFLE: return Color.parseColor("#E879F9");
            case WEAPON_ACID_SPRAYER: return Color.parseColor("#84CC16");
            case WEAPON_SAWBLADE: return Color.parseColor("#F43F5E");
            case WEAPON_GRAVITY_GUN: return Color.parseColor("#9333EA");
            case WEAPON_DUAL_SMG: return Color.parseColor("#FACC15");
            default: return Color.parseColor("#38BDF8");
        }
    }

    public static void vibrateForWeapon(Vibrator vibrator, boolean enabled, int weaponType) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) { ThriveRealWeaponPack.vibrateForWeapon(vibrator, enabled, weaponType); return; }
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) { ThriveLegendWeaponPack.vibrateForWeapon(vibrator, enabled, weaponType); return; }
        if (!enabled || vibrator == null || !vibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                switch (weaponType) {
                    case WEAPON_MINIGUN: vibrator.vibrate(VibrationEffect.createOneShot(14, 145)); break;
                    case WEAPON_GRENADE_LAUNCHER: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 32, 16, 48}, new int[]{0, 210, 0, 255}, -1)); break;
                    case WEAPON_CROSSBOW: vibrator.vibrate(VibrationEffect.createOneShot(24, 155)); break;
                    case WEAPON_RAILGUN: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 40, 14, 75}, new int[]{0, 255, 80, 255}, -1)); break;
                    case WEAPON_CRYO_CANNON: vibrator.vibrate(VibrationEffect.createOneShot(18, 105)); break;
                    case WEAPON_PLASMA_RIFLE: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 18, 10, 26}, new int[]{0, 175, 0, 215}, -1)); break;
                    case WEAPON_ACID_SPRAYER: vibrator.vibrate(VibrationEffect.createOneShot(16, 95)); break;
                    case WEAPON_SAWBLADE: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 22, 12, 22}, new int[]{0, 200, 90, 230}, -1)); break;
                    case WEAPON_GRAVITY_GUN: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 55, 20, 65}, new int[]{0, 160, 220, 255}, -1)); break;
                    case WEAPON_DUAL_SMG: vibrator.vibrate(VibrationEffect.createOneShot(12, 125)); break;
                }
            } else {
                vibrator.vibrate((weaponType == WEAPON_RAILGUN || weaponType == WEAPON_GRAVITY_GUN) ? 70 : 20);
            }
        } catch (Exception ignored) {}
    }

    public static void playWeaponSound(ExecutorService audioExecutor, boolean musicEnabled, final int weaponType, long[] lastSoundTimeMs) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) { ThriveRealWeaponPack.playWeaponSound(audioExecutor, musicEnabled, weaponType, lastSoundTimeMs); return; }
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) { ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, weaponType, 0, lastSoundTimeMs); return; }
        if (!musicEnabled || audioExecutor == null) return;
        long now = System.currentTimeMillis();
        int throttleMs = (weaponType == WEAPON_MINIGUN || weaponType == WEAPON_DUAL_SMG) ? 45
                : (weaponType == WEAPON_ACID_SPRAYER || weaponType == WEAPON_CRYO_CANNON ? 65 : 0);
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
                    case WEAPON_MINIGUN: durationMs = 58; break;
                    case WEAPON_GRENADE_LAUNCHER: durationMs = 210; break;
                    case WEAPON_CROSSBOW: durationMs = 150; break;
                    case WEAPON_RAILGUN: durationMs = 340; break;
                    case WEAPON_CRYO_CANNON: durationMs = 115; break;
                    case WEAPON_PLASMA_RIFLE: durationMs = 165; break;
                    case WEAPON_ACID_SPRAYER: durationMs = 85; break;
                    case WEAPON_SAWBLADE: durationMs = 195; break;
                    case WEAPON_GRAVITY_GUN: durationMs = 310; break;
                    case WEAPON_DUAL_SMG: durationMs = 62; break;
                    default: durationMs = 120; break;
                }
                final int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                double ph1 = 0.0, ph2 = 0.0, filt = 0.0;

                for (int i = 0; i < numSamples; i++) {
                    double p = (double) i / numSamples;
                    double white = Math.random() * 2.0 - 1.0;
                    double s = 0.0;

                    switch (weaponType) {
                        case WEAPON_MINIGUN: {
                            double f = 210.0 * Math.exp(-p * 8.0) + 55.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            ph2 += (2.0 * Math.PI * 115.0) / sampleRate;
                            s = Math.tanh((Math.sin(ph1) * 0.8 + Math.sin(ph2) * 0.4 + white * 0.55) * 1.9) * Math.pow(1.0 - p, 1.5);
                            break;
                        }
                        case WEAPON_GRENADE_LAUNCHER: { // Hollow "thoomp" tube pop
                            double f = 155.0 * Math.exp(-p * 4.5) + 48.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            filt = filt * 0.85 + white * 0.15;
                            s = (Math.sin(ph1) * 0.92 + filt * 0.35) * Math.sin(Math.min(1.0, p * 4.0) * Math.PI * 0.5) * Math.pow(1.0 - p, 1.3);
                            break;
                        }
                        case WEAPON_CROSSBOW: { // Tight string twang
                            double f = 310.0 + 180.0 * Math.exp(-p * 12.0);
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            ph2 += (2.0 * Math.PI * (f * 2.02)) / sampleRate;
                            s = (Math.sin(ph1) * 0.72 + Math.sin(ph2) * 0.35 + (p < 0.08 ? white * 0.6 : 0.0)) * Math.pow(1.0 - p, 1.8);
                            break;
                        }
                        case WEAPON_RAILGUN: { // Magnetic crack + deep hyper-discharge
                            double f = 1400.0 * Math.exp(-p * 6.5) + 42.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            ph2 += (2.0 * Math.PI * (88.0 * Math.exp(-p * 2.2) + 34.0)) / sampleRate;
                            double crack = (p < 0.10) ? white * 1.3 * (1.0 - p / 0.10) : 0.0;
                            s = crack + Math.tanh((Math.sin(ph1) * 0.6 + Math.sin(ph2) * 0.85) * 2.5) * Math.pow(1.0 - p, 1.1);
                            break;
                        }
                        case WEAPON_CRYO_CANNON: { // Icy crystalline shimmer hiss
                            double f = 1850.0 + 700.0 * Math.sin(p * 32.0);
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            filt = filt * 0.65 + white * 0.35;
                            s = (filt * 0.65 + Math.sin(ph1) * 0.38) * Math.sin(p * Math.PI);
                            break;
                        }
                        case WEAPON_PLASMA_RIFLE: { // Sci-fi harmonic warble pulse
                            double f = 980.0 * Math.exp(-p * 3.8) + 190.0 + 95.0 * Math.sin(p * 45.0);
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            ph2 += (2.0 * Math.PI * (f * 0.5)) / sampleRate;
                            s = (Math.sin(ph1) * 0.65 + Math.sin(ph2) * 0.45) * Math.pow(1.0 - p, 0.9);
                            break;
                        }
                        case WEAPON_ACID_SPRAYER: { // Wet bubbling squelch
                            double f = 260.0 + 220.0 * Math.sin(p * 55.0);
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            filt = filt * 0.78 + white * 0.22;
                            s = (filt * 0.60 + Math.sin(ph1) * 0.42) * Math.sin(p * Math.PI);
                            break;
                        }
                        case WEAPON_SAWBLADE: { // Metallic buzzsaw whine
                            double f = 540.0 + 420.0 * (1.0 - p);
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            double saw = (ph1 % (2.0 * Math.PI)) / Math.PI - 1.0;
                            ph2 += (2.0 * Math.PI * (f * 1.48)) / sampleRate;
                            s = (saw * 0.55 + Math.sin(ph2) * 0.40) * Math.pow(1.0 - p, 0.85);
                            break;
                        }
                        case WEAPON_GRAVITY_GUN: { // Deep sub-bass gravity warp
                            double f = 140.0 - 85.0 * p + 28.0 * Math.sin(p * 28.0);
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            ph2 += (2.0 * Math.PI * (f * 1.5)) / sampleRate;
                            s = Math.tanh((Math.sin(ph1) * 0.85 + Math.sin(ph2) * 0.45) * 2.1) * Math.sin(p * Math.PI);
                            break;
                        }
                        case WEAPON_DUAL_SMG: { // Crisp snappy high-rate double-tap pop
                            double f = 310.0 * Math.exp(-p * 10.0) + 85.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            s = (Math.sin(ph1) * 0.65 + white * 0.52) * Math.pow(1.0 - p, 1.9);
                            break;
                        }
                    }
                    pcm[i] = (short) (Math.max(-1.0, Math.min(1.0, s)) * 23500);
                }

                int byteSize = numSamples * 2;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    track = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setBufferSizeInBytes(byteSize).setTransferMode(AudioTrack.MODE_STATIC).build();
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
    // 1. REALISTIC MONOCHROME SHADOW ICONS FOR TOP-RIGHT SMART PILL HUD
    // =========================================================================
    public static void drawSmartPillWeaponIcon(Canvas canvas, float cx, float cy, float s, int weaponType,
                                               int iconColor, Paint paint, Paint strokePaint, Path path, RectF rect) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) { ThriveRealWeaponPack.drawSmartPillWeaponIcon(canvas, cx, cy, s, weaponType, iconColor, paint, strokePaint, path, rect); return; }
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) { ThriveLegendWeaponPack.drawSmartPillWeaponIcon(canvas, cx, cy, s, weaponType, iconColor, paint, strokePaint, path, rect); return; }
        canvas.save();
        canvas.translate(cx, cy);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(iconColor);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(iconColor);

        switch (weaponType) {
            case WEAPON_MINIGUN: { // M134 Rotary Gatling: chainsaw top handle, motor block, underslung ammo box, 3 rotary barrels + clamps
                // Top chainsaw arch handle
                strokePaint.setStrokeWidth(2.2f * s);
                path.reset();
                path.moveTo(-11f * s, -3.5f * s);
                path.lineTo(-9f * s, -9.5f * s);
                path.lineTo(1f * s, -9.5f * s);
                path.lineTo(3f * s, -3.5f * s);
                canvas.drawPath(path, strokePaint);
                // Rear spade grip
                rect.set(-18f * s, -3.5f * s, -14.5f * s, 3.5f * s);
                canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint);
                // Motor drum body
                rect.set(-14f * s, -5f * s, -1f * s, 4f * s);
                canvas.drawRoundRect(rect, 2f * s, 2f * s, paint);
                // Underslung ammo drum box
                path.reset();
                path.moveTo(-11f * s, 4f * s);
                path.lineTo(-2f * s, 4f * s);
                path.lineTo(-3.5f * s, 11.5f * s);
                path.lineTo(-12.5f * s, 11.5f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Rotary 3-barrel bundle with clear gaps
                rect.set(-1f * s, -4.4f * s, 18.5f * s, -2.5f * s); canvas.drawRect(rect, paint);
                rect.set(-1f * s, -1.0f * s, 18.5f * s, 1.0f * s); canvas.drawRect(rect, paint);
                rect.set(-1f * s, 2.5f * s, 18.5f * s, 4.4f * s); canvas.drawRect(rect, paint);
                // 2 barrel clamp rings
                rect.set(5.5f * s, -5.2f * s, 8.2f * s, 5.2f * s); canvas.drawRoundRect(rect, 1f * s, 1f * s, paint);
                rect.set(13.5f * s, -5.2f * s, 16.0f * s, 5.2f * s); canvas.drawRoundRect(rect, 1f * s, 1f * s, paint);
                break;
            }
            case WEAPON_GRENADE_LAUNCHER: { // MGL-6: folding stock, big circular revolving drum, stubby 40mm barrel + foregrip
                // Folding skeletal stock
                strokePaint.setStrokeWidth(2.1f * s);
                path.reset();
                path.moveTo(-18f * s, -4f * s);
                path.lineTo(-9f * s, -4f * s);
                path.lineTo(-10f * s, 1f * s);
                path.lineTo(-18f * s, 4.5f * s);
                path.close();
                canvas.drawPath(path, strokePaint);
                // Pistol grip
                path.reset();
                path.moveTo(-9.5f * s, 2f * s);
                path.lineTo(-5.5f * s, 2f * s);
                path.lineTo(-8.5f * s, 11f * s);
                path.lineTo(-12.5f * s, 10f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Top bridge & flip sight
                rect.set(-9f * s, -6.5f * s, 6f * s, -3.5f * s); canvas.drawRect(rect, paint);
                rect.set(-3f * s, -9.5f * s, 0f, -6.5f * s); canvas.drawRect(rect, paint);
                // Prominent 6-chamber revolving cylinder drum
                rect.set(-5.5f * s, -4.5f * s, 5.5f * s, 6.5f * s);
                canvas.drawRoundRect(rect, 3.8f * s, 3.8f * s, paint);
                // Thick 40mm barrel
                rect.set(5.5f * s, -4.8f * s, 18.5f * s, 1.2f * s);
                canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                // Vertical foregrip
                rect.set(9.5f * s, 1.2f * s, 13.0f * s, 9.5f * s);
                canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                break;
            }
            case WEAPON_CROSSBOW: { // Tactical Compound Crossbow: tilted for dramatic bow limbs, cams, string & broadhead bolt
                canvas.rotate(-18f);
                // Rear skeleton stock
                path.reset();
                path.moveTo(-18f * s, -2.5f * s);
                path.lineTo(-7f * s, -2.5f * s);
                path.lineTo(-7f * s, 2.5f * s);
                path.lineTo(-18f * s, 5.5f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Pistol grip
                rect.set(-9f * s, 2f * s, -5.5f * s, 9.5f * s);
                canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                // Grooved flight rail
                rect.set(-7f * s, -2.2f * s, 14f * s, 2.0f * s);
                canvas.drawRect(rect, paint);
                // Swept recurve bow limbs
                strokePaint.setStrokeWidth(2.6f * s);
                path.reset();
                path.moveTo(10.5f * s, 0f);
                path.quadTo(9f * s, -9f * s, 1.5f * s, -13.5f * s);
                path.moveTo(10.5f * s, 0f);
                path.quadTo(9f * s, 9f * s, 1.5f * s, 13.5f * s);
                canvas.drawPath(path, strokePaint);
                // Twin cam pulleys
                canvas.drawCircle(1.5f * s, -13.5f * s, 2.3f * s, paint);
                canvas.drawCircle(1.5f * s, 13.5f * s, 2.3f * s, paint);
                // Drawn bowstring
                strokePaint.setStrokeWidth(1.3f * s);
                canvas.drawLine(1.5f * s, -13.5f * s, -3.5f * s, 0f, strokePaint);
                canvas.drawLine(1.5f * s, 13.5f * s, -3.5f * s, 0f, strokePaint);
                // Sharp broadhead arrowhead at front
                path.reset();
                path.moveTo(13.5f * s, -4.2f * s);
                path.lineTo(20.5f * s, 0f);
                path.lineTo(13.5f * s, 4.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case WEAPON_RAILGUN: { // Gauss Railgun: bullpup rear, scope, twin split parallel magnetic rails with visible gap & coil bridges
                // Bullpup heavy rear stock
                path.reset();
                path.moveTo(-18.5f * s, -4.5f * s);
                path.lineTo(-3f * s, -5.5f * s);
                path.lineTo(-3f * s, 4.5f * s);
                path.lineTo(-18.5f * s, 6f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Forward slanted grip
                path.reset();
                path.moveTo(-7f * s, 4f * s);
                path.lineTo(-3f * s, 4f * s);
                path.lineTo(-5.5f * s, 11.5f * s);
                path.lineTo(-9.5f * s, 10.5f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Top tactical rail optic
                rect.set(-12f * s, -9.2f * s, -2f * s, -6.2f * s);
                canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                // Twin parallel accelerator rails with gap between
                rect.set(-3f * s, -5.2f * s, 19.5f * s, -2.0f * s); canvas.drawRect(rect, paint);
                rect.set(-3f * s, 1.4f * s, 19.5f * s, 4.6f * s); canvas.drawRect(rect, paint);
                // 3 magnetic capacitor coil bridges
                rect.set(1.5f * s, -2.2f * s, 3.6f * s, 1.6f * s); canvas.drawRect(rect, paint);
                rect.set(7.5f * s, -2.2f * s, 9.6f * s, 1.6f * s); canvas.drawRect(rect, paint);
                rect.set(13.5f * s, -2.2f * s, 15.6f * s, 1.6f * s); canvas.drawRect(rect, paint);
                break;
            }
            case WEAPON_CRYO_CANNON: { // Cryo Cannon: dual dorsal nitrogen tanks + flared cryogenic bell nozzle + frost star
                // Rear grip & stock
                path.reset();
                path.moveTo(-17f * s, 2f * s);
                path.lineTo(-11f * s, 2f * s);
                path.lineTo(-14f * s, 10.5f * s);
                path.lineTo(-18f * s, 9.5f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Main cryogenic chassis
                rect.set(-16f * s, -2.5f * s, 8f * s, 3.8f * s);
                canvas.drawRoundRect(rect, 2f * s, 2f * s, paint);
                // Twin rounded liquid-nitrogen canisters on top
                rect.set(-13.5f * s, -8.5f * s, -4.5f * s, -3.5f * s);
                canvas.drawRoundRect(rect, 2.5f * s, 2.5f * s, paint);
                rect.set(-3.0f * s, -8.5f * s, 6.0f * s, -3.5f * s);
                canvas.drawRoundRect(rect, 2.5f * s, 2.5f * s, paint);
                // Flared trumpet bell emitter
                path.reset();
                path.moveTo(8f * s, -2.8f * s);
                path.lineTo(16.5f * s, -7.2f * s);
                path.lineTo(16.5f * s, 7.8f * s);
                path.lineTo(8f * s, 3.8f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Cooling fins on muzzle
                strokePaint.setStrokeWidth(1.6f * s);
                canvas.drawLine(19f * s, -4f * s, 19f * s, 4.5f * s, strokePaint);
                break;
            }
            case WEAPON_PLASMA_RIFLE: { // Sci-Fi Plasma Rifle: raised optic bridge, vented shroud, forked twin muzzle prongs
                // Angled carbine stock
                path.reset();
                path.moveTo(-18f * s, -2f * s);
                path.lineTo(-9f * s, -4f * s);
                path.lineTo(-9f * s, 3.5f * s);
                path.lineTo(-18f * s, 6.5f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Grip + energy mag
                rect.set(-10f * s, 3f * s, -6.5f * s, 10.5f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                rect.set(-1f * s, 3.5f * s, 4.5f * s, 9.0f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint);
                // Main receiver body
                rect.set(-9.5f * s, -4.5f * s, 11.5f * s, 4.0f * s);
                canvas.drawRoundRect(rect, 2.2f * s, 2.2f * s, paint);
                // Raised hollow carry handle / holo rail
                strokePaint.setStrokeWidth(2.0f * s);
                path.reset();
                path.moveTo(-7.5f * s, -4.5f * s);
                path.lineTo(-5f * s, -9.2f * s);
                path.lineTo(6.5f * s, -9.2f * s);
                path.lineTo(8.5f * s, -4.5f * s);
                canvas.drawPath(path, strokePaint);
                // Twin forked plasma prongs
                path.reset();
                path.moveTo(11.5f * s, -4.2f * s);
                path.lineTo(19f * s, -5.2f * s);
                path.lineTo(18f * s, -1.6f * s);
                path.lineTo(11.5f * s, -1.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                path.reset();
                path.moveTo(11.5f * s, 1.0f * s);
                path.lineTo(18f * s, 1.4f * s);
                path.lineTo(19f * s, 4.8f * s);
                path.lineTo(11.5f * s, 3.8f * s);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case WEAPON_ACID_SPRAYER: { // Bio-Acid Sprayer: prominent spherical bio-tank dome on top, sprayer frame, flared nozzle + droplets
                // Rear trigger handle
                path.reset();
                path.moveTo(-15.5f * s, 2.5f * s);
                path.lineTo(-10.5f * s, 2.5f * s);
                path.lineTo(-13.5f * s, 11f * s);
                path.lineTo(-17.5f * s, 10f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Lower pressurized body
                rect.set(-15f * s, -1.5f * s, 9f * s, 3.8f * s);
                canvas.drawRoundRect(rect, 2f * s, 2f * s, paint);
                // Large round chemical dome tank on top
                canvas.drawCircle(-4f * s, -5.5f * s, 6.2f * s, paint);
                // Valve cap on top of dome
                rect.set(-6f * s, -13.2f * s, -2f * s, -11.2f * s);
                canvas.drawRoundRect(rect, 1f * s, 1f * s, paint);
                // Forward chemical pipe + wide spray misting nozzle
                path.reset();
                path.moveTo(8.5f * s, -1.2f * s);
                path.lineTo(14.5f * s, -4.5f * s);
                path.lineTo(14.5f * s, 5.5f * s);
                path.lineTo(8.5f * s, 3.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // 3 mist droplets at tip
                canvas.drawCircle(17.8f * s, -3.5f * s, 1.6f * s, paint);
                canvas.drawCircle(19.2f * s, 0.5f * s, 1.8f * s, paint);
                canvas.drawCircle(17.6f * s, 4.5f * s, 1.5f * s, paint);
                break;
            }
            case WEAPON_SAWBLADE: { // Ripper Disc Launcher: grip, flat shroud, jagged 8-tooth circular sawblade protruding out front
                // Grip & rear brace
                path.reset();
                path.moveTo(-16f * s, 1f * s);
                path.lineTo(-10.5f * s, 1f * s);
                path.lineTo(-13.5f * s, 10.5f * s);
                path.lineTo(-17.5f * s, 9.5f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Slotted launcher housing
                rect.set(-16.5f * s, -4.5f * s, 3.5f * s, 3.2f * s);
                canvas.drawRoundRect(rect, 2f * s, 2f * s, paint);
                // Top rail guard
                rect.set(-10f * s, -7.2f * s, 2f * s, -4.5f * s);
                canvas.drawRect(rect, paint);
                // Serrated circular sawblade protruding from front (drawn as crisp toothed ring)
                float discX = 10.2f * s, discY = -0.6f * s;
                strokePaint.setStrokeWidth(2.6f * s);
                canvas.drawCircle(discX, discY, 5.5f * s, strokePaint);
                path.reset();
                for (int i = 0; i < 8; i++) {
                    double a1 = i * (Math.PI / 4.0);
                    double a2 = a1 + 0.34;
                    float x1 = discX + (float) Math.cos(a1) * 5.8f * s;
                    float y1 = discY + (float) Math.sin(a1) * 5.8f * s;
                    float xt = discX + (float) Math.cos(a1 + 0.14) * 9.8f * s;
                    float yt = discY + (float) Math.sin(a1 + 0.14) * 9.8f * s;
                    float x2 = discX + (float) Math.cos(a2) * 5.8f * s;
                    float y2 = discY + (float) Math.sin(a2) * 5.8f * s;
                    path.moveTo(x1, y1); path.lineTo(xt, yt); path.lineTo(x2, y2); path.close();
                }
                canvas.drawPath(path, paint);
                break;
            }
            case WEAPON_GRAVITY_GUN: { // Singularity Gun: industrial core + 3 curved manipulator claws cradling a floating orb
                // Rear grip
                path.reset();
                path.moveTo(-15.5f * s, 3f * s);
                path.lineTo(-10.5f * s, 3f * s);
                path.lineTo(-13.5f * s, 11f * s);
                path.lineTo(-17.5f * s, 10f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Ribbed core body
                rect.set(-16.5f * s, -4.8f * s, 1.5f * s, 4.5f * s);
                canvas.drawRoundRect(rect, 2.5f * s, 2.5f * s, paint);
                // Top & bottom curved manipulator claws
                strokePaint.setStrokeWidth(2.6f * s);
                path.reset();
                path.moveTo(1f * s, -3.2f * s);
                path.lineTo(8.5f * s, -9.2f * s);
                path.lineTo(16.5f * s, -6.5f * s);
                path.moveTo(1f * s, 3.2f * s);
                path.lineTo(8.5f * s, 9.2f * s);
                path.lineTo(16.5f * s, 6.5f * s);
                canvas.drawPath(path, strokePaint);
                // Center emitter prong
                rect.set(1.5f * s, -1.6f * s, 7.5f * s, 1.6f * s);
                canvas.drawRect(rect, paint);
                // Levitating singularity orb
                canvas.drawCircle(13.8f * s, 0f, 3.8f * s, paint);
                break;
            }
            case WEAPON_DUAL_SMG: { // Paired Akimbo SMGs: two crisp compact offset SMGs with stick mags + suppressors
                for (int k = 0; k < 2; k++) {
                    float ox = (k == 0) ? -2.8f * s : 2.8f * s;
                    float oy = (k == 0) ? -5.8f * s : 4.2f * s;
                    // Compact SMG body
                    rect.set(ox - 11f * s, oy - 3.2f * s, ox + 4.5f * s, oy + 1.5f * s);
                    canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, paint);
                    // Suppressor barrel
                    rect.set(ox + 4.5f * s, oy - 2.3f * s, ox + 13.5f * s, oy + 0.5f * s);
                    canvas.drawRoundRect(rect, 0.8f * s, 0.8f * s, paint);
                    // Rear pistol grip
                    path.reset();
                    path.moveTo(ox - 10f * s, oy + 1.5f * s);
                    path.lineTo(ox - 6.5f * s, oy + 1.5f * s);
                    path.lineTo(ox - 8.5f * s, oy + 7.2f * s);
                    path.lineTo(ox - 11.8f * s, oy + 6.5f * s);
                    path.close();
                    canvas.drawPath(path, paint);
                    // Forward angled extended stick magazine
                    path.reset();
                    path.moveTo(ox - 2.5f * s, oy + 1.5f * s);
                    path.lineTo(ox + 0.8f * s, oy + 1.5f * s);
                    path.lineTo(ox + 3.2f * s, oy + 8.5f * s);
                    path.lineTo(ox - 0.2f * s, oy + 8.8f * s);
                    path.close();
                    canvas.drawPath(path, paint);
                }
                break;
            }
        }
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }

    // =========================================================================
    // 2. FULL-COLOR SIDE-PROFILE WEAPON SILHOUETTES FOR 3D TESSERACT CRATES
    // =========================================================================
    public static void drawSideProfileWeaponSilhouette(Canvas canvas, float cx, float cy, float s, int weaponType,
                                                       Paint paint, Paint strokePaint, Path path, RectF rect) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) { ThriveRealWeaponPack.drawSideProfileWeaponSilhouette(canvas, cx, cy, s, weaponType, paint, strokePaint, path, rect); return; }
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) { ThriveLegendWeaponPack.drawSideProfileWeaponSilhouette(canvas, cx, cy, s, weaponType, paint, strokePaint, path, rect); return; }
        canvas.save();
        canvas.translate(cx, cy);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.parseColor("#0D1B2A"));
        strokePaint.setStrokeWidth(1.6f * s);
        paint.setStyle(Paint.Style.FILL);

        switch (weaponType) {
            case WEAPON_MINIGUN: {
                // Underslung brass ammo box
                rect.set(-12f * s, 3f * s, -1f * s, 10.5f * s);
                paint.setColor(Color.parseColor("#D97706")); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                // Motor housing
                rect.set(-16f * s, -5.5f * s, -1f * s, 4f * s);
                paint.setColor(Color.parseColor("#334155")); canvas.drawRoundRect(rect, 2f * s, 2f * s, paint); canvas.drawRoundRect(rect, 2f * s, 2f * s, strokePaint);
                // Top chainsaw handle
                strokePaint.setStrokeWidth(2.2f * s); strokePaint.setColor(Color.parseColor("#F59E0B"));
                path.reset(); path.moveTo(-12f * s, -5.5f * s); path.lineTo(-9f * s, -10.5f * s); path.lineTo(1f * s, -10.5f * s); path.lineTo(3f * s, -5.5f * s);
                canvas.drawPath(path, strokePaint);
                strokePaint.setColor(Color.parseColor("#0D1B2A")); strokePaint.setStrokeWidth(1.5f * s);
                // Multi-barrels
                paint.setColor(Color.parseColor("#CBD5E1"));
                rect.set(-1f * s, -4.8f * s, 20f * s, -2.2f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(-1f * s, -1.2f * s, 20f * s, 1.2f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(-1f * s, 2.2f * s, 20f * s, 4.8f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                // Clamps
                paint.setColor(Color.parseColor("#F59E0B"));
                rect.set(6f * s, -5.5f * s, 8.8f * s, 5.5f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(14.5f * s, -5.5f * s, 17f * s, 5.5f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_GRENADE_LAUNCHER: {
                // Stock & grip
                paint.setColor(Color.parseColor("#334155"));
                rect.set(-20f * s, -4f * s, -8f * s, 1.5f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                rect.set(-11f * s, 1.5f * s, -6.5f * s, 9.5f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                // Revolving 6-shot drum
                paint.setColor(Color.parseColor("#15803D"));
                rect.set(-6.5f * s, -5.5f * s, 6.5f * s, 6.5f * s); canvas.drawRoundRect(rect, 4f * s, 4f * s, paint); canvas.drawRoundRect(rect, 4f * s, 4f * s, strokePaint);
                paint.setColor(Color.parseColor("#FACC15"));
                canvas.drawCircle(-2f * s, 0.5f * s, 2f * s, paint); canvas.drawCircle(2.5f * s, 0.5f * s, 2f * s, paint);
                // 40mm barrel + foregrip
                paint.setColor(Color.parseColor("#475569"));
                rect.set(6.5f * s, -4.8f * s, 20f * s, 1.5f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(10.5f * s, 1.5f * s, 14f * s, 9f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, strokePaint);
                break;
            }
            case WEAPON_CROSSBOW: {
                // Wood/carbon stock & rail
                paint.setColor(Color.parseColor("#78350F"));
                rect.set(-20f * s, -2.8f * s, -6f * s, 3.2f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#475569"));
                rect.set(-6f * s, -2.4f * s, 15f * s, 2.2f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                // Bow limbs
                strokePaint.setStrokeWidth(2.6f * s); strokePaint.setColor(Color.parseColor("#CBD5E1"));
                path.reset(); path.moveTo(11f * s, 0f); path.quadTo(9f * s, -8.5f * s, 0f, -11.5f * s);
                path.moveTo(11f * s, 0f); path.quadTo(9f * s, 8.5f * s, 0f, 11.5f * s);
                canvas.drawPath(path, strokePaint);
                // String
                strokePaint.setStrokeWidth(1.2f * s); strokePaint.setColor(Color.parseColor("#FDE047"));
                canvas.drawLine(0f, -11.5f * s, -4f * s, 0f, strokePaint); canvas.drawLine(0f, 11.5f * s, -4f * s, 0f, strokePaint);
                // Broadhead bolt
                strokePaint.setColor(Color.parseColor("#0D1B2A")); strokePaint.setStrokeWidth(1.4f * s);
                path.reset(); path.moveTo(14f * s, -4f * s); path.lineTo(22f * s, 0f); path.lineTo(14f * s, 4f * s); path.close();
                paint.setColor(Color.parseColor("#38BDF8")); canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_RAILGUN: {
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(-20f * s, -5.5f * s, -3f * s, 5f * s); canvas.drawRoundRect(rect, 2f * s, 2f * s, paint); canvas.drawRoundRect(rect, 2f * s, 2f * s, strokePaint);
                rect.set(-9f * s, 4.5f * s, -4.5f * s, 10.5f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, strokePaint);
                // Glowing cyan core rail channel
                paint.setColor(Color.parseColor("#38BDF8"));
                rect.set(-3f * s, -2.2f * s, 19f * s, 2.2f * s); canvas.drawRect(rect, paint);
                // Split silver rails
                paint.setColor(Color.parseColor("#E2E8F0"));
                rect.set(-3f * s, -5.5f * s, 21f * s, -2.2f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(-3f * s, 2.2f * s, 21f * s, 5.5f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_CRYO_CANNON: {
                paint.setColor(Color.parseColor("#334155"));
                rect.set(-18f * s, -2.5f * s, 9f * s, 4.5f * s); canvas.drawRoundRect(rect, 2f * s, 2f * s, paint); canvas.drawRoundRect(rect, 2f * s, 2f * s, strokePaint);
                rect.set(-17f * s, 4f * s, -12f * s, 10f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                // Twin glowing frost canisters
                paint.setColor(Color.parseColor("#22D3EE"));
                rect.set(-14f * s, -8.5f * s, -4.5f * s, -2.5f * s); canvas.drawRoundRect(rect, 3f * s, 3f * s, paint); canvas.drawRoundRect(rect, 3f * s, 3f * s, strokePaint);
                rect.set(-3f * s, -8.5f * s, 6.5f * s, -2.5f * s); canvas.drawRoundRect(rect, 3f * s, 3f * s, paint); canvas.drawRoundRect(rect, 3f * s, 3f * s, strokePaint);
                // Bell nozzle
                path.reset(); path.moveTo(9f * s, -2.8f * s); path.lineTo(19f * s, -7.5f * s); path.lineTo(19f * s, 8.2f * s); path.lineTo(9f * s, 4.5f * s); path.close();
                paint.setColor(Color.parseColor("#CFFAFE")); canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_PLASMA_RIFLE: {
                paint.setColor(Color.parseColor("#4C1D95"));
                rect.set(-18f * s, -4.5f * s, 12f * s, 4.2f * s); canvas.drawRoundRect(rect, 2.5f * s, 2.5f * s, paint); canvas.drawRoundRect(rect, 2.5f * s, 2.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#1E1B4B"));
                rect.set(-12f * s, 4f * s, -7.5f * s, 10f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                // Glowing magenta energy core
                paint.setColor(Color.parseColor("#E879F9"));
                rect.set(-5f * s, -2.2f * s, 6f * s, 2.0f * s); canvas.drawRoundRect(rect, 2f * s, 2f * s, paint);
                // Twin plasma prongs
                paint.setColor(Color.parseColor("#CBD5E1"));
                rect.set(12f * s, -4.8f * s, 20.5f * s, -1.5f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(12f * s, 1.2f * s, 20.5f * s, 4.5f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_ACID_SPRAYER: {
                paint.setColor(Color.parseColor("#334155"));
                rect.set(-17f * s, -1.5f * s, 10f * s, 4.2f * s); canvas.drawRoundRect(rect, 2f * s, 2f * s, paint); canvas.drawRoundRect(rect, 2f * s, 2f * s, strokePaint);
                rect.set(-16f * s, 3.8f * s, -11f * s, 10f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                // Bulbous neon green acid dome
                paint.setColor(Color.parseColor("#84CC16"));
                canvas.drawCircle(-4f * s, -5.2f * s, 6.2f * s, paint); canvas.drawCircle(-4f * s, -5.2f * s, 6.2f * s, strokePaint);
                paint.setColor(Color.parseColor("#D9F99D"));
                canvas.drawCircle(-5.5f * s, -6.8f * s, 2f * s, paint);
                // Nozzle
                path.reset(); path.moveTo(9.5f * s, -1.5f * s); path.lineTo(17.5f * s, -4.8f * s); path.lineTo(17.5f * s, 5.8f * s); path.lineTo(9.5f * s, 3.8f * s); path.close();
                paint.setColor(Color.parseColor("#4D7C0F")); canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_SAWBLADE: {
                // Saw disc protruding from front
                float dx = 11f * s, dy = 0f;
                paint.setColor(Color.parseColor("#F1F5F9"));
                canvas.drawCircle(dx, dy, 8.2f * s, paint); canvas.drawCircle(dx, dy, 8.2f * s, strokePaint);
                paint.setColor(Color.parseColor("#F43F5E"));
                canvas.drawCircle(dx, dy, 3.0f * s, paint);
                // Red/grey ripper shroud
                paint.setColor(Color.parseColor("#E11D48"));
                rect.set(-17f * s, -5f * s, 6.5f * s, 3.8f * s); canvas.drawRoundRect(rect, 2.2f * s, 2.2f * s, paint); canvas.drawRoundRect(rect, 2.2f * s, 2.2f * s, strokePaint);
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(-16f * s, 3.5f * s, -11f * s, 10f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                break;
            }
            case WEAPON_GRAVITY_GUN: {
                paint.setColor(Color.parseColor("#312E81"));
                rect.set(-18f * s, -5.2f * s, 2f * s, 5.2f * s); canvas.drawRoundRect(rect, 2.5f * s, 2.5f * s, paint); canvas.drawRoundRect(rect, 2.5f * s, 2.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#1E1B4B"));
                rect.set(-16f * s, 4.8f * s, -11f * s, 10.5f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                // Claws
                strokePaint.setStrokeWidth(2.6f * s); strokePaint.setColor(Color.parseColor("#CBD5E1"));
                path.reset(); path.moveTo(2f * s, -3.5f * s); path.lineTo(10f * s, -9.5f * s); path.lineTo(18f * s, -6.5f * s);
                path.moveTo(2f * s, 3.5f * s); path.lineTo(10f * s, 9.5f * s); path.lineTo(18f * s, 6.5f * s);
                canvas.drawPath(path, strokePaint);
                // Glowing dark-violet singularity orb
                paint.setColor(Color.parseColor("#A855F7")); canvas.drawCircle(15f * s, 0f, 4.8f * s, paint);
                paint.setColor(Color.parseColor("#0F0720")); canvas.drawCircle(15f * s, 0f, 2.6f * s, paint);
                break;
            }
            case WEAPON_DUAL_SMG: {
                for (int k = 0; k < 2; k++) {
                    float ox = (k == 0) ? -3f * s : 3f * s;
                    float oy = (k == 0) ? -5.5f * s : 4.5f * s;
                    paint.setColor(Color.parseColor("#1E293B"));
                    rect.set(ox - 12f * s, oy - 3.2f * s, ox + 5f * s, oy + 1.8f * s);
                    canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                    paint.setColor(Color.parseColor("#FACC15"));
                    rect.set(ox - 2f * s, oy + 1.8f * s, ox + 2f * s, oy + 8.2f * s);
                    canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                    paint.setColor(Color.parseColor("#64748B"));
                    rect.set(ox + 5f * s, oy - 2.2f * s, ox + 14.5f * s, oy + 0.8f * s);
                    canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                }
                break;
            }
        }
        canvas.restore();
    }

    // =========================================================================
    // 3. TOP-DOWN HELD WEAPON RENDERING ON THE CHARACTER
    // =========================================================================
    public static void drawTopDownGun(Canvas canvas, float gx, float gy, float r, float dp, int weaponType,
                                      float starPhase, Paint paint, Paint strokePaint, Path path, RectF rect) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) { ThriveRealWeaponPack.drawTopDownGun(canvas, gx, gy, r, dp, weaponType, starPhase, paint, strokePaint, path, rect); return; }
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) { ThriveLegendWeaponPack.drawTopDownGun(canvas, gx, gy, r, dp, weaponType, starPhase, paint, strokePaint, path, rect); return; }
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.parseColor("#0D1B2A"));
        strokePaint.setStrokeWidth(2.1f * dp);
        paint.setStyle(Paint.Style.FILL);

        switch (weaponType) {
            case WEAPON_MINIGUN: {
                // Underslung brass drum sticking left
                rect.set(gx + r * 0.20f, gy - r * 0.65f, gx + r * 0.95f, gy - r * 0.12f);
                paint.setColor(Color.parseColor("#D97706")); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                // Heavy rotary motor housing
                rect.set(gx - r * 0.15f, gy - r * 0.28f, gx + r * 1.15f, gy + r * 0.28f);
                paint.setColor(Color.parseColor("#334155")); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                // 3 rotating steel barrels
                float jitter = (float) Math.sin(starPhase * 12f) * r * 0.03f;
                paint.setColor(Color.parseColor("#CBD5E1"));
                rect.set(gx + r * 1.10f, gy - r * 0.24f + jitter, gx + r * 2.55f, gy - r * 0.09f + jitter); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(gx + r * 1.10f, gy - r * 0.07f, gx + r * 2.55f, gy + r * 0.07f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(gx + r * 1.10f, gy + r * 0.09f - jitter, gx + r * 2.55f, gy + r * 0.24f - jitter); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                // Clamp collar
                paint.setColor(Color.parseColor("#F59E0B"));
                rect.set(gx + r * 1.95f, gy - r * 0.27f, gx + r * 2.18f, gy + r * 0.27f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_GRENADE_LAUNCHER: {
                // Revolving 6-shot cylinder
                paint.setColor(Color.parseColor("#15803D"));
                canvas.drawCircle(gx + r * 0.78f, gy, r * 0.36f, paint); canvas.drawCircle(gx + r * 0.78f, gy, r * 0.36f, strokePaint);
                // Receiver & thick 40mm barrel
                paint.setColor(Color.parseColor("#334155"));
                rect.set(gx, gy - r * 0.18f, gx + r * 2.05f, gy + r * 0.18f);
                canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                break;
            }
            case WEAPON_CROSSBOW: {
                // Main stock & rail
                paint.setColor(Color.parseColor("#475569"));
                rect.set(gx - r * 0.15f, gy - r * 0.14f, gx + r * 1.85f, gy + r * 0.14f);
                canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, strokePaint);
                // Wide swept bow limbs (perpendicular to rail)
                strokePaint.setStrokeWidth(3.2f * dp); strokePaint.setColor(Color.parseColor("#E2E8F0"));
                path.reset();
                path.moveTo(gx + r * 1.55f, gy);
                path.quadTo(gx + r * 1.45f, gy - r * 0.72f, gx + r * 0.85f, gy - r * 1.02f);
                path.moveTo(gx + r * 1.55f, gy);
                path.quadTo(gx + r * 1.45f, gy + r * 0.72f, gx + r * 0.85f, gy + r * 1.02f);
                canvas.drawPath(path, strokePaint);
                // Drawn bowstring
                strokePaint.setStrokeWidth(1.5f * dp); strokePaint.setColor(Color.parseColor("#FACC15"));
                canvas.drawLine(gx + r * 0.85f, gy - r * 1.02f, gx + r * 0.65f, gy, strokePaint);
                canvas.drawLine(gx + r * 0.85f, gy + r * 1.02f, gx + r * 0.65f, gy, strokePaint);
                // Steel bolt tip
                paint.setColor(Color.parseColor("#38BDF8"));
                path.reset(); path.moveTo(gx + r * 1.75f, gy - r * 0.16f); path.lineTo(gx + r * 2.25f, gy); path.lineTo(gx + r * 1.75f, gy + r * 0.16f); path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case WEAPON_RAILGUN: {
                // Rear capacitor housing
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(gx - r * 0.25f, gy - r * 0.26f, gx + r * 1.05f, gy + r * 0.26f);
                canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                // Glowing cyan core
                paint.setColor(Color.parseColor("#38BDF8"));
                rect.set(gx + r * 0.95f, gy - r * 0.09f, gx + r * 2.70f, gy + r * 0.09f);
                canvas.drawRect(rect, paint);
                // Twin parallel silver rails
                paint.setColor(Color.parseColor("#E2E8F0"));
                rect.set(gx + r * 0.95f, gy - r * 0.24f, gx + r * 2.85f, gy - r * 0.09f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(gx + r * 0.95f, gy + r * 0.09f, gx + r * 2.85f, gy + r * 0.24f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_CRYO_CANNON: {
                // Twin side frost canisters
                paint.setColor(Color.parseColor("#22D3EE"));
                rect.set(gx + r * 0.25f, gy - r * 0.42f, gx + r * 1.35f, gy - r * 0.16f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                rect.set(gx + r * 0.25f, gy + r * 0.16f, gx + r * 1.35f, gy + r * 0.42f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                // Main tube & flared frost bell
                paint.setColor(Color.parseColor("#334155"));
                rect.set(gx, gy - r * 0.20f, gx + r * 1.60f, gy + r * 0.20f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                path.reset(); path.moveTo(gx + r * 1.55f, gy - r * 0.18f); path.lineTo(gx + r * 2.20f, gy - r * 0.38f); path.lineTo(gx + r * 2.20f, gy + r * 0.38f); path.lineTo(gx + r * 1.55f, gy + r * 0.18f); path.close();
                paint.setColor(Color.parseColor("#CFFAFE")); canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_PLASMA_RIFLE: {
                paint.setColor(Color.parseColor("#4C1D95"));
                rect.set(gx, gy - r * 0.24f, gx + r * 1.65f, gy + r * 0.24f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                paint.setColor(Color.parseColor("#E879F9"));
                rect.set(gx + r * 0.35f, gy - r * 0.10f, gx + r * 1.45f, gy + r * 0.10f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
                // Twin front prongs
                paint.setColor(Color.parseColor("#CBD5E1"));
                rect.set(gx + r * 1.60f, gy - r * 0.24f, gx + r * 2.25f, gy - r * 0.08f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(gx + r * 1.60f, gy + r * 0.08f, gx + r * 2.25f, gy + r * 0.24f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_ACID_SPRAYER: {
                paint.setColor(Color.parseColor("#334155"));
                rect.set(gx, gy - r * 0.20f, gx + r * 1.95f, gy + r * 0.20f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                // Round green bio tank on top
                paint.setColor(Color.parseColor("#84CC16"));
                canvas.drawCircle(gx + r * 0.82f, gy, r * 0.34f, paint); canvas.drawCircle(gx + r * 0.82f, gy, r * 0.34f, strokePaint);
                paint.setColor(Color.parseColor("#D9F99D"));
                canvas.drawCircle(gx + r * 0.75f, gy - r * 0.08f, r * 0.12f, paint);
                break;
            }
            case WEAPON_SAWBLADE: {
                // Protruding spinning steel disc
                paint.setColor(Color.parseColor("#F1F5F9"));
                canvas.drawCircle(gx + r * 1.72f, gy, r * 0.42f, paint); canvas.drawCircle(gx + r * 1.72f, gy, r * 0.42f, strokePaint);
                // Red ripper chassis
                paint.setColor(Color.parseColor("#E11D48"));
                rect.set(gx, gy - r * 0.26f, gx + r * 1.55f, gy + r * 0.26f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                break;
            }
            case WEAPON_GRAVITY_GUN: {
                paint.setColor(Color.parseColor("#312E81"));
                rect.set(gx, gy - r * 0.26f, gx + r * 1.45f, gy + r * 0.26f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                // Splayed claws
                strokePaint.setStrokeWidth(2.6f * dp); strokePaint.setColor(Color.parseColor("#CBD5E1"));
                path.reset();
                path.moveTo(gx + r * 1.40f, gy - r * 0.20f); path.lineTo(gx + r * 2.05f, gy - r * 0.44f);
                path.moveTo(gx + r * 1.40f, gy + r * 0.20f); path.lineTo(gx + r * 2.05f, gy + r * 0.44f);
                canvas.drawPath(path, strokePaint);
                // Pulsing black-hole orb
                float pScale = 0.22f + 0.05f * (float) Math.sin(starPhase * 6f);
                paint.setColor(Color.parseColor("#A855F7")); canvas.drawCircle(gx + r * 1.98f, gy, r * (pScale + 0.10f), paint);
                paint.setColor(Color.parseColor("#0F0720")); canvas.drawCircle(gx + r * 1.98f, gy, r * pScale, paint);
                break;
            }
            case WEAPON_DUAL_SMG: { // Compact tactical SMG with suppressor (called for both left & right hands)
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(gx, gy - r * 0.16f, gx + r * 1.15f, gy + r * 0.16f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                paint.setColor(Color.parseColor("#64748B"));
                rect.set(gx + r * 1.15f, gy - r * 0.10f, gx + r * 1.78f, gy + r * 0.10f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                paint.setColor(Color.parseColor("#FACC15"));
                rect.set(gx + r * 0.52f, gy - r * 0.22f, gx + r * 0.80f, gy + r * 0.22f); canvas.drawRect(rect, paint);
                break;
            }
        }
    }

    // =========================================================================
    // 4. UNIQUE PROJECTILE RENDERING FOR ALL 10 NEW WEAPONS
    // =========================================================================
    public static void drawProjectile(Canvas canvas, float x, float y, float dx, float dy, float radius,
                                      int weaponType, int life, float dp, float starPhase,
                                      Paint paint, Paint strokePaint, Path path, RectF rect) {
        if (ThriveRealWeaponPack.isRealWeapon(weaponType)) { ThriveRealWeaponPack.drawProjectile(canvas, x, y, dx, dy, radius, weaponType, life, dp, starPhase, paint, strokePaint, path, rect); return; }
        if (ThriveLegendWeaponPack.isLegendWeapon(weaponType)) { ThriveLegendWeaponPack.drawProjectile(canvas, x, y, dx, dy, radius, weaponType, life, dp, starPhase, paint, strokePaint, path, rect); return; }

        paint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        float angleDeg = (float) Math.toDegrees(Math.atan2(dy, dx));

        switch (weaponType) {
            case WEAPON_GRENADE_LAUNCHER: { // Tumbling 40mm frag shell with blinking armed ring
                canvas.save(); canvas.translate(x, y); canvas.rotate(life * 14f);
                paint.setColor(Color.parseColor("#15803D")); canvas.drawCircle(0, 0, radius, paint);
                strokePaint.setColor(Color.parseColor("#0D1B2A")); strokePaint.setStrokeWidth(1.8f * dp); canvas.drawCircle(0, 0, radius, strokePaint);
                paint.setColor((life % 8 < 4) ? Color.parseColor("#EF4444") : Color.parseColor("#FACC15"));
                canvas.drawCircle(0, 0, radius * 0.42f, paint);
                canvas.restore();
                break;
            }
            case WEAPON_CROSSBOW: { // Feathered piercing steel crossbow bolt
                canvas.save(); canvas.translate(x, y); canvas.rotate(angleDeg);
                paint.setColor(Color.parseColor("#E2E8F0"));
                rect.set(-radius * 2.8f, -1.6f * dp, radius * 2.2f, 1.6f * dp); canvas.drawRect(rect, paint);
                paint.setColor(Color.parseColor("#38BDF8"));
                path.reset(); path.moveTo(radius * 1.8f, -4.5f * dp); path.lineTo(radius * 3.8f, 0f); path.lineTo(radius * 1.8f, 4.5f * dp); path.close();
                canvas.drawPath(path, paint);
                paint.setColor(Color.parseColor("#F59E0B"));
                path.reset(); path.moveTo(-radius * 2.8f, -4f * dp); path.lineTo(-radius * 1.6f, 0f); path.lineTo(-radius * 2.8f, 4f * dp); path.close();
                canvas.drawPath(path, paint);
                canvas.restore();
                break;
            }
            case WEAPON_CRYO_CANNON: { // Rotating icy frost diamond shard
                canvas.save(); canvas.translate(x, y); canvas.rotate(angleDeg);
                paint.setColor(Color.parseColor("#5522D3EE")); canvas.drawCircle(0, 0, radius * 1.55f, paint);
                paint.setColor(Color.parseColor("#CFFAFE"));
                path.reset(); path.moveTo(-radius * 1.4f, 0f); path.lineTo(0f, -radius * 0.9f); path.lineTo(radius * 1.7f, 0f); path.lineTo(0f, radius * 0.9f); path.close();
                canvas.drawPath(path, paint);
                strokePaint.setColor(Color.parseColor("#06B6D4")); strokePaint.setStrokeWidth(1.5f * dp); canvas.drawPath(path, strokePaint);
                canvas.restore();
                break;
            }
            case WEAPON_PLASMA_RIFLE: { // Glowing homing plasma sphere
                paint.setColor(Color.parseColor("#44E879F9")); canvas.drawCircle(x, y, radius * 2.1f, paint);
                paint.setColor(Color.parseColor("#D946EF")); canvas.drawCircle(x, y, radius * 1.25f, paint);
                paint.setColor(Color.WHITE); canvas.drawCircle(x, y, radius * 0.62f, paint);
                break;
            }
            case WEAPON_ACID_SPRAYER: { // Bubbling corrosive acid glob
                paint.setColor(Color.parseColor("#84CC16")); paint.setAlpha(Math.min(240, life * 10));
                canvas.drawCircle(x, y, radius, paint);
                paint.setColor(Color.parseColor("#D9F99D")); paint.setAlpha(Math.min(200, life * 8));
                canvas.drawCircle(x - radius * 0.25f, y - radius * 0.25f, radius * 0.42f, paint);
                paint.setAlpha(255);
                break;
            }
            case WEAPON_SAWBLADE: { // Rapidly spinning jagged steel buzzsaw disc
                canvas.save(); canvas.translate(x, y); canvas.rotate(life * 28f);
                paint.setColor(Color.parseColor("#E2E8F0"));
                path.reset();
                for (int i = 0; i < 8; i++) {
                    double a1 = i * (Math.PI / 4.0);
                    float x1 = (float) Math.cos(a1) * radius * 0.85f, y1 = (float) Math.sin(a1) * radius * 0.85f;
                    float xt = (float) Math.cos(a1 + 0.16) * radius * 1.45f, yt = (float) Math.sin(a1 + 0.16) * radius * 1.45f;
                    float x2 = (float) Math.cos(a1 + 0.38) * radius * 0.85f, y2 = (float) Math.sin(a1 + 0.38) * radius * 0.85f;
                    if (i == 0) path.moveTo(x1, y1); else path.lineTo(x1, y1);
                    path.lineTo(xt, yt); path.lineTo(x2, y2);
                }
                path.close();
                canvas.drawPath(path, paint);
                strokePaint.setColor(Color.parseColor("#0F172A")); strokePaint.setStrokeWidth(1.6f * dp); canvas.drawPath(path, strokePaint);
                paint.setColor(Color.parseColor("#F43F5E")); canvas.drawCircle(0, 0, radius * 0.38f, paint);
                canvas.restore();
                break;
            }
            case WEAPON_GRAVITY_GUN: { // Swirling black hole singularity orb
                float pulse = 1.0f + 0.15f * (float) Math.sin(starPhase * 8f);
                paint.setColor(Color.parseColor("#2E9333EA")); canvas.drawCircle(x, y, radius * 3.8f * pulse, paint);
                strokePaint.setColor(Color.parseColor("#C084FC")); strokePaint.setStrokeWidth(2.2f * dp);
                canvas.drawCircle(x, y, radius * 2.2f * pulse, strokePaint);
                paint.setColor(Color.parseColor("#7E22CE")); canvas.drawCircle(x, y, radius * 1.35f, paint);
                paint.setColor(Color.parseColor("#05010D")); canvas.drawCircle(x, y, radius * 0.90f, paint);
                break;
            }
            default: { // Minigun & Dual SMG hot brass tracer
                canvas.save(); canvas.translate(x, y); canvas.rotate(angleDeg);
                paint.setColor(weaponType == WEAPON_MINIGUN ? Color.parseColor("#F59E0B") : Color.parseColor("#FDE047"));
                rect.set(-radius * 2.0f, -radius * 0.65f, radius * 2.0f, radius * 0.65f);
                canvas.drawRoundRect(rect, radius, radius, paint);
                canvas.restore();
                break;
            }
        }
    }
}