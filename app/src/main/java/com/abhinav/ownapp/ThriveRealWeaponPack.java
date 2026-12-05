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
public class ThriveRealWeaponPack {

    // 10 Real-Life Replica Weapons (IDs 19 to 28)
    public static final int WEAPON_AK47 = 19;
    public static final int WEAPON_M4A1 = 20;
    public static final int WEAPON_P90 = 21;
    public static final int WEAPON_BARRETT = 22;
    public static final int WEAPON_AA12 = 23;
    public static final int WEAPON_TOMMY = 24;
    public static final int WEAPON_REVOLVER = 25;
    public static final int WEAPON_VECTOR = 26;
    public static final int WEAPON_JAVELIN = 27;
    public static final int WEAPON_KATANA = 28;

    public static boolean isRealWeapon(int weaponType) {
        return weaponType >= WEAPON_AK47 && weaponType <= WEAPON_KATANA;
    }

    public static float getWeightSpeedMultiplier(int weaponType) {
        switch (weaponType) {
            case WEAPON_AK47: return 0.89f;
            case WEAPON_M4A1: return 0.93f;
            case WEAPON_P90: return 1.08f;
            case WEAPON_BARRETT: return 0.74f;
            case WEAPON_AA12: return 0.84f;
            case WEAPON_TOMMY: return 0.90f;
            case WEAPON_REVOLVER: return 1.06f;
            case WEAPON_VECTOR: return 1.04f;
            case WEAPON_JAVELIN: return 0.75f;
            case WEAPON_KATANA: return 1.24f;
            default: return 1.0f;
        }
    }

    public static float getScopeDistance(int weaponType, float dp) {
        switch (weaponType) {
            case WEAPON_AK47: return 460f * dp;
            case WEAPON_M4A1: return 500f * dp;
            case WEAPON_P90: return 390f * dp;
            case WEAPON_BARRETT: return 920f * dp;
            case WEAPON_AA12: return 250f * dp;
            case WEAPON_TOMMY: return 380f * dp;
            case WEAPON_REVOLVER: return 440f * dp;
            case WEAPON_VECTOR: return 410f * dp;
            case WEAPON_JAVELIN: return 740f * dp;
            case WEAPON_KATANA: return 125f * dp;
            default: return 380f * dp;
        }
    }

    public static float getTargetCameraZoom(int weaponType) {
        switch (weaponType) {
            case WEAPON_AK47: return 0.94f;
            case WEAPON_M4A1: return 0.93f;
            case WEAPON_P90: return 0.99f;
            case WEAPON_BARRETT: return 0.74f;
            case WEAPON_AA12: return 1.01f;
            case WEAPON_TOMMY: return 0.97f;
            case WEAPON_REVOLVER: return 0.99f;
            case WEAPON_VECTOR: return 0.98f;
            case WEAPON_JAVELIN: return 0.84f;
            case WEAPON_KATANA: return 1.04f;
            default: return 1.00f;
        }
    }

    public static int getDefaultAmmo(int weaponType) {
        switch (weaponType) {
            case WEAPON_AK47: return 90;
            case WEAPON_M4A1: return 90;
            case WEAPON_P90: return 150;
            case WEAPON_BARRETT: return 8;
            case WEAPON_AA12: return 40;
            case WEAPON_TOMMY: return 100;
            case WEAPON_REVOLVER: return 36;
            case WEAPON_VECTOR: return 100;
            case WEAPON_JAVELIN: return 8;
            case WEAPON_KATANA: return -1;
            default: return -1;
        }
    }

    public static long getCooldownMs(int weaponType) {
        switch (weaponType) {
            case WEAPON_AK47: return 118L;
            case WEAPON_M4A1: return 245L;
            case WEAPON_P90: return 55L;
            case WEAPON_BARRETT: return 1020L;
            case WEAPON_AA12: return 255L;
            case WEAPON_TOMMY: return 78L;
            case WEAPON_REVOLVER: return 330L;
            case WEAPON_VECTOR: return 68L;
            case WEAPON_JAVELIN: return 1050L;
            case WEAPON_KATANA: return 260L;
            default: return 225L;
        }
    }

    public static String getShortName(int weaponType) {
        switch (weaponType) {
            case WEAPON_AK47: return "AK-47 Rifle";
            case WEAPON_M4A1: return "M4A1 Carbine";
            case WEAPON_P90: return "FN P90 PDW";
            case WEAPON_BARRETT: return "Barrett .50";
            case WEAPON_AA12: return "AA-12 Auto";
            case WEAPON_TOMMY: return "Tommy Gun";
            case WEAPON_REVOLVER: return "Colt Python";
            case WEAPON_VECTOR: return "KRISS Vector";
            case WEAPON_JAVELIN: return "FGM Javelin";
            case WEAPON_KATANA: return "Katana Blade";
            default: return "Eagle Gun";
        }
    }

    public static String getPowerDetails(int weaponType) {
        switch (weaponType) {
            case WEAPON_AK47: return "DMG: 36 • Heavy Knockback";
            case WEAPON_M4A1: return "DMG: 23x3 • 3-Round Burst";
            case WEAPON_P90: return "DMG: 18 • Fast Pierce Hose";
            case WEAPON_BARRETT: return "DMG: 195 • Wall-Pierce .50";
            case WEAPON_AA12: return "DMG: 18x5 • Auto Fire Shells";
            case WEAPON_TOMMY: return "DMG: 21 • Drum Mob Push";
            case WEAPON_REVOLVER: return "DMG: 58 • 3rd Shot 2.5x Crit";
            case WEAPON_VECTOR: return "DMG: 16x2 • Zero-Recoil Tap";
            case WEAPON_JAVELIN: return "DMG: 175 • Lock-On Missile";
            case WEAPON_KATANA: return "DMG: 115 • Dash & Cut Bullets";
            default: return "DMG: 32 • Med Scope";
        }
    }

    public static int getScopeColor(int weaponType) {
        switch (weaponType) {
            case WEAPON_AK47: return Color.parseColor("#D97706");
            case WEAPON_M4A1: return Color.parseColor("#38BDF8");
            case WEAPON_P90: return Color.parseColor("#60A5FA");
            case WEAPON_BARRETT: return Color.parseColor("#EF4444");
            case WEAPON_AA12: return Color.parseColor("#F97316");
            case WEAPON_TOMMY: return Color.parseColor("#FBBF24");
            case WEAPON_REVOLVER: return Color.parseColor("#FDE047");
            case WEAPON_VECTOR: return Color.parseColor("#2DD4BF");
            case WEAPON_JAVELIN: return Color.parseColor("#22C55E");
            case WEAPON_KATANA: return Color.parseColor("#F43F5E");
            default: return Color.parseColor("#FACC15");
        }
    }

    public static int getCrateAuraColor(int weaponType) {
        switch (weaponType) {
            case WEAPON_AK47: return Color.parseColor("#D97706");
            case WEAPON_M4A1: return Color.parseColor("#0EA5E9");
            case WEAPON_P90: return Color.parseColor("#3B82F6");
            case WEAPON_BARRETT: return Color.parseColor("#DC2626");
            case WEAPON_AA12: return Color.parseColor("#EA580C");
            case WEAPON_TOMMY: return Color.parseColor("#CA8A04");
            case WEAPON_REVOLVER: return Color.parseColor("#EAB308");
            case WEAPON_VECTOR: return Color.parseColor("#14B8A6");
            case WEAPON_JAVELIN: return Color.parseColor("#16A34A");
            case WEAPON_KATANA: return Color.parseColor("#E11D48");
            default: return Color.parseColor("#38BDF8");
        }
    }

    public static void vibrateForWeapon(Vibrator vibrator, boolean enabled, int weaponType) {
        if (!enabled || vibrator == null || !vibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                switch (weaponType) {
                    case WEAPON_AK47: vibrator.vibrate(VibrationEffect.createOneShot(20, 175)); break;
                    case WEAPON_M4A1: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 12, 16, 12, 16, 12}, new int[]{0, 160, 0, 160, 0, 160}, -1)); break;
                    case WEAPON_P90: vibrator.vibrate(VibrationEffect.createOneShot(10, 110)); break;
                    case WEAPON_BARRETT: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 65, 25, 80}, new int[]{0, 255, 110, 240}, -1)); break;
                    case WEAPON_AA12: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 28, 12, 34}, new int[]{0, 235, 0, 180}, -1)); break;
                    case WEAPON_TOMMY: vibrator.vibrate(VibrationEffect.createOneShot(14, 145)); break;
                    case WEAPON_REVOLVER: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 28, 14, 24}, new int[]{0, 240, 0, 150}, -1)); break;
                    case WEAPON_VECTOR: vibrator.vibrate(VibrationEffect.createOneShot(9, 95)); break;
                    case WEAPON_JAVELIN: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 35, 35, 95}, new int[]{0, 150, 70, 255}, -1)); break;
                    case WEAPON_KATANA: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 18, 10, 32}, new int[]{0, 165, 0, 245}, -1)); break;
                }
            } else {
                vibrator.vibrate((weaponType == WEAPON_BARRETT || weaponType == WEAPON_JAVELIN) ? 85 : 22);
            }
        } catch (Exception ignored) {}
    }

    public static void playWeaponSound(ExecutorService audioExecutor, boolean musicEnabled, final int weaponType, long[] lastSoundTimeMs) {
        if (!musicEnabled || audioExecutor == null) return;
        long now = System.currentTimeMillis();
        int throttleMs = (weaponType == WEAPON_P90 || weaponType == WEAPON_VECTOR || weaponType == WEAPON_TOMMY) ? 45
                : (weaponType == WEAPON_AK47 ? 55 : 0);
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
                    case WEAPON_AK47: durationMs = 115; break;
                    case WEAPON_M4A1: durationMs = 165; break;
                    case WEAPON_P90: durationMs = 55; break;
                    case WEAPON_BARRETT: durationMs = 390; break;
                    case WEAPON_AA12: durationMs = 165; break;
                    case WEAPON_TOMMY: durationMs = 78; break;
                    case WEAPON_REVOLVER: durationMs = 185; break;
                    case WEAPON_VECTOR: durationMs = 52; break;
                    case WEAPON_JAVELIN: durationMs = 340; break;
                    case WEAPON_KATANA: durationMs = 135; break;
                    default: durationMs = 110; break;
                }
                final int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                double ph1 = 0.0, ph2 = 0.0, filt = 0.0;

                for (int i = 0; i < numSamples; i++) {
                    double p = (double) i / numSamples;
                    double white = Math.random() * 2.0 - 1.0;
                    double s = 0.0;

                    switch (weaponType) {
                        case WEAPON_AK47: { // Distinct throaty 7.62mm metallic bark
                            double f = 195.0 * Math.exp(-p * 6.5) + 52.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            ph2 += (2.0 * Math.PI * 420.0 * Math.exp(-p * 9.0)) / sampleRate;
                            filt = filt * 0.72 + white * 0.28;
                            s = Math.tanh((Math.sin(ph1) * 0.85 + Math.sin(ph2) * 0.35 + filt * 0.85) * 2.1) * Math.pow(1.0 - p, 1.45);
                            break;
                        }
                        case WEAPON_M4A1: { // 3 sharp rapid tactical 5.56mm bursts
                            double burstPhase = (p * 3.0) % 1.0;
                            double f = 290.0 * Math.exp(-burstPhase * 10.0) + 75.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            s = (Math.sin(ph1) * 0.70 + white * 0.55) * Math.pow(1.0 - burstPhase, 2.2);
                            break;
                        }
                        case WEAPON_P90: { // Crisp high-velocity 5.7mm zip
                            double f = 410.0 * Math.exp(-p * 11.0) + 110.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            s = (Math.sin(ph1) * 0.60 + white * 0.50) * Math.pow(1.0 - p, 1.9);
                            break;
                        }
                        case WEAPON_BARRETT: { // Massive .50 cal cannon boom + supersonic whip crack
                            double crack = (p < 0.12) ? white * 1.4 * (1.0 - p / 0.12) : 0.0;
                            double f = 120.0 * Math.exp(-p * 4.5) + 28.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            ph2 += (2.0 * Math.PI * (f * 0.5)) / sampleRate;
                            filt = filt * 0.88 + white * 0.12;
                            s = crack + Math.tanh((Math.sin(ph1) * 0.90 + Math.sin(ph2) * 0.70 + filt * 0.75) * 2.8) * Math.pow(1.0 - p, 1.15);
                            break;
                        }
                        case WEAPON_AA12: { // Heavy muffled auto-shotgun thump + dragon's breath sizzle
                            double f = 155.0 * Math.exp(-p * 6.0) + 40.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            filt = filt * 0.80 + white * 0.20;
                            s = Math.tanh((Math.sin(ph1) * 0.85 + filt * 0.80) * 2.1) * Math.pow(1.0 - p, 1.35);
                            break;
                        }
                        case WEAPON_TOMMY: { // Punchy .45 ACP vintage typewriter clatter
                            double f = 215.0 * Math.exp(-p * 8.5) + 60.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            s = Math.tanh((Math.sin(ph1) * 0.78 + white * 0.48) * 1.8) * Math.pow(1.0 - p, 1.7);
                            break;
                        }
                        case WEAPON_REVOLVER: { // Sharp magnum .357 steel snap + ringing echo
                            double f = 320.0 * Math.exp(-p * 7.0) + 68.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            ph2 += (2.0 * Math.PI * 980.0 * Math.exp(-p * 4.5)) / sampleRate;
                            s = Math.tanh((Math.sin(ph1) * 0.82 + Math.sin(ph2) * 0.28 + white * 0.62) * 2.2) * Math.pow(1.0 - p, 1.4);
                            break;
                        }
                        case WEAPON_VECTOR: { // Tight muted tactical twin-tap snap
                            double f = 360.0 * Math.exp(-p * 12.0) + 95.0;
                            ph1 += (2.0 * Math.PI * f) / sampleRate;
                            s = (Math.sin(ph1) * 0.58 + white * 0.42) * Math.pow(1.0 - p, 2.0);
                            break;
                        }
                        case WEAPON_JAVELIN: { // Soft-launch pop followed by roaring rocket ignition
                            if (p < 0.28) {
                                double f = 140.0 * (1.0 - p);
                                ph1 += (2.0 * Math.PI * f) / sampleRate;
                                s = (Math.sin(ph1) * 0.75 + white * 0.25) * Math.sin((p / 0.28) * Math.PI);
                            } else {
                                double p2 = (p - 0.28) / 0.72;
                                filt = filt * 0.84 + white * 0.16;
                                ph2 += (2.0 * Math.PI * (95.0 + 60.0 * p2)) / sampleRate;
                                s = Math.tanh((filt * 1.1 + Math.sin(ph2) * 0.65) * 2.2) * Math.pow(1.0 - p2, 0.7);
                            }
                            break;
                        }
                        case WEAPON_KATANA: { // Crisp steel unsheathing ring + air swoosh
                            double fRing = 2400.0 - 900.0 * p;
                            ph1 += (2.0 * Math.PI * fRing) / sampleRate;
                            ph2 += (2.0 * Math.PI * (760.0 - 520.0 * p)) / sampleRate;
                            filt = filt * 0.68 + white * 0.32;
                            s = (Math.sin(ph1) * 0.28 * Math.pow(1.0 - p, 1.5) + Math.sin(ph2) * 0.35 + filt * 0.65) * Math.sin(p * Math.PI);
                            break;
                        }
                    }
                    pcm[i] = (short) (Math.max(-1.0, Math.min(1.0, s)) * 24000);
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
    // 1. AUTHENTIC REAL-LIFE MONOCHROME SHADOW ICONS FOR HUD & WEAPON PICKER
    // =========================================================================
    public static void drawSmartPillWeaponIcon(Canvas canvas, float cx, float cy, float s, int weaponType,
                                               int iconColor, Paint paint, Paint strokePaint, Path path, RectF rect) {
        canvas.save();
        canvas.translate(cx, cy);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(iconColor);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(iconColor);

        switch (weaponType) {
            case WEAPON_AK47: { // Iconic AK-47: dropped wooden stock, pistol grip, curved banana mag, gas tube, tall front sight
                // Dropped wooden buttstock
                path.reset();
                path.moveTo(-19f * s, -2.5f * s);
                path.lineTo(-9.5f * s, -4.5f * s);
                path.lineTo(-9.5f * s, 1.2f * s);
                path.lineTo(-19f * s, 4.8f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Receiver body
                rect.set(-9.8f * s, -5.0f * s, 4.5f * s, 1.2f * s);
                canvas.drawRoundRect(rect, 1f * s, 1f * s, paint);
                // Angled pistol grip
                path.reset();
                path.moveTo(-8.5f * s, 1.0f * s);
                path.lineTo(-5.0f * s, 1.0f * s);
                path.lineTo(-7.2f * s, 9.5f * s);
                path.lineTo(-10.8f * s, 8.8f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Signature curved forward-sweeping banana magazine
                path.reset();
                path.moveTo(-1.0f * s, 1.0f * s);
                path.lineTo(3.2f * s, 1.0f * s);
                path.quadTo(4.6f * s, 7.2f * s, 8.2f * s, 11.2f * s);
                path.lineTo(4.0f * s, 12.2f * s);
                path.quadTo(0.4f * s, 7.8f * s, -1.0f * s, 1.0f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Wooden handguard + upper gas tube
                rect.set(4.5f * s, -4.4f * s, 12.2f * s, 0.2f * s); canvas.drawRect(rect, paint);
                // Thin barrel extending forward + tall front sight post
                rect.set(12.2f * s, -2.6f * s, 19.5f * s, -0.4f * s); canvas.drawRect(rect, paint);
                path.reset();
                path.moveTo(15.2f * s, -2.5f * s);
                path.lineTo(16.8f * s, -6.5f * s);
                path.lineTo(17.8f * s, -2.5f * s);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case WEAPON_M4A1: { // Iconic M4A1: collapsible buttstock, hollow carry handle, A-frame sight, straight STANAG mag
                // Collapsible M4 buttstock
                path.reset();
                path.moveTo(-19.2f * s, -4.5f * s);
                path.lineTo(-12.5f * s, -4.5f * s);
                path.lineTo(-12.5f * s, 1.5f * s);
                path.lineTo(-19.2f * s, 4.5f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Buffer tube
                rect.set(-12.8f * s, -3.6f * s, -8.5f * s, -0.8f * s); canvas.drawRect(rect, paint);
                // Upper + lower receiver
                rect.set(-8.8f * s, -4.6f * s, 3.8f * s, 1.4f * s); canvas.drawRect(rect, paint);
                // Hollow M4 carry handle on top
                strokePaint.setStrokeWidth(1.9f * s);
                path.reset();
                path.moveTo(-7.2f * s, -4.6f * s);
                path.lineTo(-6.2f * s, -8.4f * s);
                path.lineTo(1.5f * s, -8.4f * s);
                path.lineTo(2.5f * s, -4.6f * s);
                canvas.drawPath(path, strokePaint);
                // Pistol grip
                path.reset();
                path.moveTo(-8.2f * s, 1.2f * s);
                path.lineTo(-4.8f * s, 1.2f * s);
                path.lineTo(-7.0f * s, 9.2f * s);
                path.lineTo(-10.4f * s, 8.6f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Slightly curved STANAG magazine
                path.reset();
                path.moveTo(-0.8f * s, 1.2f * s);
                path.lineTo(3.0f * s, 1.2f * s);
                path.lineTo(4.4f * s, 9.8f * s);
                path.lineTo(0.6f * s, 10.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Ribbed handguard + front triangle A-frame sight + birdcage barrel
                rect.set(3.8f * s, -4.2f * s, 12.0f * s, 0.2f * s); canvas.drawRoundRect(rect, 1f * s, 1f * s, paint);
                rect.set(12.0f * s, -3.0f * s, 19.6f * s, -1.0f * s); canvas.drawRect(rect, paint);
                path.reset();
                path.moveTo(11.8f * s, -3.0f * s);
                path.lineTo(13.8f * s, -7.8f * s);
                path.lineTo(15.2f * s, -3.0f * s);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case WEAPON_P90: { // Unmistakable FN P90 bullpup silhouette with hollow dual-thumbhole grip frame & top mag
                // Top flat horizontal magazine + raised sight bridge
                rect.set(-14.5f * s, -6.2f * s, 12.5f * s, -2.5f * s); canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, paint);
                rect.set(4.5f * s, -9.2f * s, 11.5f * s, -6.2f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                // Front stubby barrel tip
                rect.set(12.5f * s, -4.6f * s, 18.2f * s, -1.6f * s); canvas.drawRect(rect, paint);
                // Sculpted bullpup lower frame with 2 crisp hollow thumbholes (drawn via stroke + solid butt)
                path.reset();
                path.moveTo(-17.5f * s, -5.2f * s);
                path.lineTo(-10.5f * s, -5.2f * s);
                path.lineTo(-11.5f * s, 7.2f * s);
                path.lineTo(-17.5f * s, 6.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Outer P90 ergonomic loop & center pistol grip pillar (leaves 2 signature holes!)
                strokePaint.setStrokeWidth(2.8f * s);
                path.reset();
                path.moveTo(-11.5f * s, 6.0f * s);
                path.lineTo(9.5f * s, 6.0f * s);
                path.lineTo(13.8f * s, -2.2f * s);
                canvas.drawPath(path, strokePaint);
                // Inner grip divider separating front/rear thumbholes
                path.reset();
                path.moveTo(-1.5f * s, -2.5f * s);
                path.lineTo(2.0f * s, -2.5f * s);
                path.lineTo(-0.5f * s, 6.2f * s);
                path.lineTo(-4.0f * s, 6.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case WEAPON_BARRETT: { // Barrett M82 .50 Cal: giant arrowhead brake, tall scope, boxy mag, bipod
                // Heavy flat rear stock + receiver
                rect.set(-19.5f * s, -3.5f * s, 3.5f * s, 2.2f * s); canvas.drawRect(rect, paint);
                // Rear grip
                rect.set(-10.5f * s, 2.0f * s, -7.2f * s, 8.2f * s); canvas.drawRoundRect(rect, 1f * s, 1f * s, paint);
                // Chunky boxy .50 BMG magazine
                rect.set(-4.5f * s, 2.0f * s, 1.5f * s, 8.8f * s); canvas.drawRect(rect, paint);
                // Tall optic scope on rings
                rect.set(-11.0f * s, -8.6f * s, 1.2f * s, -5.6f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                rect.set(-8.5f * s, -5.6f * s, -6.8f * s, -3.5f * s); canvas.drawRect(rect, paint);
                rect.set(-3.0f * s, -5.6f * s, -1.3f * s, -3.5f * s); canvas.drawRect(rect, paint);
                // Long heavy barrel
                rect.set(3.5f * s, -2.6f * s, 14.5f * s, -0.2f * s); canvas.drawRect(rect, paint);
                // Deployed bipod leg under front
                strokePaint.setStrokeWidth(1.8f * s);
                canvas.drawLine(4.5f * s, 2.0f * s, 9.2f * s, 8.8f * s, strokePaint);
                // Signature huge dual-baffle arrowhead muzzle brake
                path.reset();
                path.moveTo(14.0f * s, -5.0f * s);
                path.lineTo(19.8f * s, -2.8f * s);
                path.lineTo(19.8f * s, 0.4f * s);
                path.lineTo(14.0f * s, 2.6f * s);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case WEAPON_AA12: { // AA-12 Auto Shotgun: boxy continuous body + giant protruding circular drum magazine
                // Boxy flat-top body & integrated stock
                path.reset();
                path.moveTo(-19.0f * s, -4.2f * s);
                path.lineTo(12.0f * s, -4.8f * s);
                path.lineTo(12.0f * s, 1.8f * s);
                path.lineTo(-10.0f * s, 1.8f * s);
                path.lineTo(-19.0f * s, 5.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Pistol grip
                path.reset();
                path.moveTo(-9.5f * s, 1.6f * s);
                path.lineTo(-6.0f * s, 1.6f * s);
                path.lineTo(-8.2f * s, 9.8f * s);
                path.lineTo(-11.8f * s, 9.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Prominent giant circular 20-shell drum magazine
                canvas.drawCircle(1.8f * s, 5.5f * s, 6.2f * s, paint);
                // Thick shotgun barrel + front sight nub
                rect.set(12.0f * s, -4.0f * s, 19.2f * s, -0.4f * s); canvas.drawRect(rect, paint);
                rect.set(14.5f * s, -6.5f * s, 16.5f * s, -4.0f * s); canvas.drawRect(rect, paint);
                break;
            }
            case WEAPON_TOMMY: { // M1928 Thompson: dropped stock, iconic round drum mag, vertical foregrip, finned barrel
                // Dropped vintage wooden stock
                path.reset();
                path.moveTo(-19.5f * s, 0.5f * s);
                path.lineTo(-9.5f * s, -4.2f * s);
                path.lineTo(-9.5f * s, 0.8f * s);
                path.lineTo(-18.5f * s, 7.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Slim boxy receiver
                rect.set(-9.5f * s, -4.8f * s, 6.5f * s, 0.4f * s); canvas.drawRect(rect, paint);
                // Rear grip
                path.reset();
                path.moveTo(-8.5f * s, 0.2f * s);
                path.lineTo(-5.5f * s, 0.2f * s);
                path.lineTo(-7.8f * s, 8.5f * s);
                path.lineTo(-10.8f * s, 7.8f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Iconic big round gangster drum magazine
                canvas.drawCircle(0.8f * s, 4.8f * s, 5.8f * s, paint);
                // Classic vertical front wooden pistol grip
                path.reset();
                path.moveTo(8.0f * s, -0.4f * s);
                path.lineTo(11.2f * s, -0.4f * s);
                path.lineTo(9.8f * s, 7.6f * s);
                path.lineTo(6.8f * s, 7.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Barrel + Cutts compensator front sight
                rect.set(6.5f * s, -3.8f * s, 19.2f * s, -1.0f * s); canvas.drawRect(rect, paint);
                rect.set(16.8f * s, -6.2f * s, 18.8f * s, -3.6f * s); canvas.drawRect(rect, paint);
                break;
            }
            case WEAPON_REVOLVER: { // Colt Python .357: curved grip, hammer spur, central cylinder, heavy ventilated barrel
                // Curved revolver grip
                path.reset();
                path.moveTo(-11.5f * s, 0.5f * s);
                path.lineTo(-5.8f * s, 0.5f * s);
                path.quadTo(-8.5f * s, 7.5f * s, -11.5f * s, 12.2f * s);
                path.lineTo(-16.2f * s, 10.2f * s);
                path.quadTo(-13.8f * s, 5.2f * s, -11.5f * s, 0.5f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Hammer spur at back top
                path.reset();
                path.moveTo(-11.5f * s, -4.5f * s);
                path.lineTo(-14.2f * s, -7.8f * s);
                path.lineTo(-9.5f * s, -6.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Frame + prominent revolving cylinder drum
                rect.set(-11.5f * s, -5.2f * s, 2.0f * s, 1.5f * s); canvas.drawRoundRect(rect, 1.8f * s, 1.8f * s, paint);
                rect.set(-5.8f * s, -5.8f * s, 1.5f * s, 2.2f * s); canvas.drawRoundRect(rect, 2.4f * s, 2.4f * s, paint);
                // Trigger guard ring
                strokePaint.setStrokeWidth(1.6f * s);
                canvas.drawCircle(-4.5f * s, 3.8f * s, 2.8f * s, strokePaint);
                // Heavy Colt Python full-underlug barrel + top ventilated rib
                rect.set(2.0f * s, -5.2f * s, 18.5f * s, -0.2f * s); canvas.drawRect(rect, paint);
                rect.set(3.5f * s, -7.4f * s, 17.5f * s, -6.0f * s); canvas.drawRect(rect, paint);
                // Rib posts + front ramp sight
                rect.set(6.5f * s, -6.2f * s, 8.2f * s, -5.0f * s); canvas.drawRect(rect, paint);
                rect.set(12.0f * s, -6.2f * s, 13.7f * s, -5.0f * s); canvas.drawRect(rect, paint);
                path.reset(); path.moveTo(15.5f * s, -6.0f * s); path.lineTo(18.2f * s, -8.5f * s); path.lineTo(18.2f * s, -5.0f * s); path.close();
                canvas.drawPath(path, paint);
                break;
            }
            case WEAPON_VECTOR: { // KRISS Vector: unmistakable dropped angled V-housing, forward-slanted mag, skeleton stock
                // Skeleton folding stock
                strokePaint.setStrokeWidth(2.0f * s);
                path.reset();
                path.moveTo(-18.5f * s, -4.5f * s);
                path.lineTo(-9.5f * s, -4.5f * s);
                path.lineTo(-10.5f * s, 0.5f * s);
                path.lineTo(-18.5f * s, 3.0f * s);
                path.close();
                canvas.drawPath(path, strokePaint);
                // High straight upper receiver & rail
                rect.set(-10.0f * s, -6.5f * s, 11.5f * s, -1.2f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint);
                // Rear grip
                path.reset();
                path.moveTo(-9.2f * s, -1.2f * s);
                path.lineTo(-5.5f * s, -1.2f * s);
                path.lineTo(-8.2f * s, 7.8f * s);
                path.lineTo(-11.8f * s, 7.0f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Iconic KRISS Super-V dropped angular chassis
                path.reset();
                path.moveTo(-2.5f * s, -1.5f * s);
                path.lineTo(10.5f * s, -1.5f * s);
                path.lineTo(6.8f * s, 6.2f * s);
                path.lineTo(0.2f * s, 6.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Forward-angled extended stick mag coming out of the V-housing
                path.reset();
                path.moveTo(1.2f * s, 5.8f * s);
                path.lineTo(4.6f * s, 5.8f * s);
                path.lineTo(2.0f * s, 13.0f * s);
                path.lineTo(-1.4f * s, 12.2f * s);
                path.close();
                canvas.drawPath(path, paint);
                // Stubby shrouded suppressor muzzle
                rect.set(11.5f * s, -5.0f * s, 19.0f * s, -1.6f * s); canvas.drawRoundRect(rect, 1f * s, 1f * s, paint);
                break;
            }
            case WEAPON_JAVELIN: { // FGM-148 Javelin: thick tube with iconic bulbous end-caps + side CLU targeting unit
                // Main missile launch tube
                rect.set(-14.5f * s, -5.8f * s, 14.5f * s, 2.2f * s); canvas.drawRect(rect, paint);
                // Signature bulbous rounded foam shock-absorber end-caps at both ends
                rect.set(-19.5f * s, -7.2f * s, -13.5f * s, 3.6f * s); canvas.drawRoundRect(rect, 3.0f * s, 3.0f * s, paint);
                rect.set(13.5f * s, -7.2f * s, 19.5f * s, 3.6f * s); canvas.drawRoundRect(rect, 3.0f * s, 3.0f * s, paint);
                // Boxy CLU (Command Launch Unit) hanging beneath center
                rect.set(-6.5f * s, 2.2f * s, 4.5f * s, 9.8f * s); canvas.drawRoundRect(rect, 2.0f * s, 2.0f * s, paint);
                // CLU forward optic lens hood
                rect.set(4.5f * s, 3.2f * s, 8.8f * s, 8.2f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint);
                // Top carry strap arch
                strokePaint.setStrokeWidth(1.6f * s);
                path.reset();
                path.moveTo(-7.5f * s, -5.8f * s);
                path.quadTo(0f, -10.5f * s, 7.5f * s, -5.8f * s);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_KATANA: { // Japanese Katana: graceful curved single-edge blade, tsuba oval guard, wrapped tsuka hilt
                canvas.rotate(-32f);
                // Slightly curved wrapped tsuka handle
                rect.set(-19.5f * s, -2.0f * s, -8.5f * s, 2.0f * s);
                canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint);
                // Iconic oval tsuba handguard
                rect.set(-9.0f * s, -6.2f * s, -6.5f * s, 6.2f * s);
                canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, paint);
                // Gracefully curved single-edged katana blade tapering to kissaki tip
                path.reset();
                path.moveTo(-6.5f * s, -2.0f * s);
                path.quadTo(6.5f * s, -3.6f * s, 20.5f * s, -6.4f * s);
                path.lineTo(17.5f * s, -1.6f * s);
                path.quadTo(5.5f * s, 0.8f * s, -6.5f * s, 1.8f * s);
                path.close();
                canvas.drawPath(path, paint);
                break;
            }
        }
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }

    // =========================================================================
    // 2. FULL-COLOR REAL-LIFE SIDE-PROFILE SILHOUETTES FOR 3D CRATES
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
            case WEAPON_AK47: {
                // Wood stock & foregrip
                paint.setColor(Color.parseColor("#92400E"));
                path.reset(); path.moveTo(-20f * s, -2.5f * s); path.lineTo(-10f * s, -4.5f * s); path.lineTo(-10f * s, 1.5f * s); path.lineTo(-20f * s, 5.2f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                rect.set(4.5f * s, -4.4f * s, 12.5f * s, 0.5f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                // Gunmetal receiver + barrel
                paint.setColor(Color.parseColor("#334155"));
                rect.set(-10f * s, -5.0f * s, 4.5f * s, 1.5f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(12.5f * s, -2.6f * s, 20.5f * s, -0.4f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                // Curved steel/bakelite banana mag
                paint.setColor(Color.parseColor("#B45309"));
                path.reset(); path.moveTo(-1f * s, 1.2f * s); path.lineTo(3.5f * s, 1.2f * s); path.quadTo(5f * s, 7.5f * s, 8.8f * s, 11.8f * s); path.lineTo(4.2f * s, 12.5f * s); path.quadTo(0.5f * s, 8f * s, -1f * s, 1.2f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_M4A1: {
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(-20f * s, -4.2f * s, -12.5f * s, 3.2f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#334155"));
                rect.set(-10f * s, -4.8f * s, 12.5f * s, 1.5f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#64748B"));
                rect.set(-1f * s, 1.5f * s, 3.5f * s, 10.5f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                paint.setColor(Color.parseColor("#0EA5E9"));
                rect.set(-6f * s, -8.5f * s, 2f * s, -5.0f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, strokePaint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(12.5f * s, -2.8f * s, 20.5f * s, -0.6f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_P90: {
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(-18f * s, -5.5f * s, 14f * s, 5.5f * s); canvas.drawRoundRect(rect, 3f * s, 3f * s, paint); canvas.drawRoundRect(rect, 3f * s, 3f * s, strokePaint);
                // Translucent amber top magazine
                paint.setColor(Color.parseColor("#F59E0B"));
                rect.set(-14f * s, -6.5f * s, 12f * s, -2.8f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                // Dark thumbhole cutouts
                paint.setColor(Color.parseColor("#091326"));
                rect.set(-10f * s, -0.5f * s, -2.5f * s, 3.8f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint);
                rect.set(1.5f * s, -0.5f * s, 9.5f * s, 3.8f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(14f * s, -4.2f * s, 19.5f * s, -1.2f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_BARRETT: {
                paint.setColor(Color.parseColor("#334155"));
                rect.set(-20f * s, -3.5f * s, 4f * s, 2.4f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                rect.set(-4.5f * s, 2.2f * s, 2.0f * s, 9.2f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(4f * s, -2.4f * s, 15.5f * s, -0.2f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                paint.setColor(Color.parseColor("#EF4444"));
                rect.set(-11f * s, -8.5f * s, 1.5f * s, -5.2f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#CBD5E1"));
                path.reset(); path.moveTo(15f * s, -5.2f * s); path.lineTo(21f * s, -2.8f * s); path.lineTo(21f * s, 0.4f * s); path.lineTo(15f * s, 2.8f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_AA12: {
                paint.setColor(Color.parseColor("#475569"));
                rect.set(-19f * s, -4.5f * s, 13f * s, 2.2f * s); canvas.drawRoundRect(rect, 2f * s, 2f * s, paint); canvas.drawRoundRect(rect, 2f * s, 2f * s, strokePaint);
                paint.setColor(Color.parseColor("#EA580C"));
                canvas.drawCircle(2f * s, 5.8f * s, 6.2f * s, paint); canvas.drawCircle(2f * s, 5.8f * s, 6.2f * s, strokePaint);
                paint.setColor(Color.parseColor("#FDE047"));
                canvas.drawCircle(2f * s, 5.8f * s, 2.2f * s, paint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(13f * s, -3.8f * s, 20f * s, -0.2f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_TOMMY: {
                paint.setColor(Color.parseColor("#92400E"));
                path.reset(); path.moveTo(-20f * s, 1f * s); path.lineTo(-9.5f * s, -4.2f * s); path.lineTo(-9.5f * s, 1f * s); path.lineTo(-19f * s, 7.5f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                rect.set(7.5f * s, -0.5f * s, 11.2f * s, 7.5f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, strokePaint);
                paint.setColor(Color.parseColor("#334155"));
                rect.set(-9.5f * s, -4.8f * s, 20f * s, -0.4f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                paint.setColor(Color.parseColor("#CA8A04"));
                canvas.drawCircle(0.8f * s, 4.8f * s, 5.8f * s, paint); canvas.drawCircle(0.8f * s, 4.8f * s, 5.8f * s, strokePaint);
                break;
            }
            case WEAPON_REVOLVER: {
                paint.setColor(Color.parseColor("#92400E"));
                path.reset(); path.moveTo(-11.5f * s, 0.5f * s); path.lineTo(-5.8f * s, 0.5f * s); path.lineTo(-11.5f * s, 12.2f * s); path.lineTo(-16.2f * s, 10.2f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                paint.setColor(Color.parseColor("#E2E8F0"));
                rect.set(-11.5f * s, -5.5f * s, 19.5f * s, 0.5f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#FACC15"));
                rect.set(-5.8f * s, -6.0f * s, 1.8f * s, 2.2f * s); canvas.drawRoundRect(rect, 2.2f * s, 2.2f * s, paint); canvas.drawRoundRect(rect, 2.2f * s, 2.2f * s, strokePaint);
                break;
            }
            case WEAPON_VECTOR: {
                paint.setColor(Color.parseColor("#F1F5F9"));
                rect.set(-12f * s, -6.2f * s, 12.5f * s, -1.0f * s); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(rect, 1.5f * s, 1.5f * s, strokePaint);
                paint.setColor(Color.parseColor("#14B8A6"));
                path.reset(); path.moveTo(-2.5f * s, -1.2f * s); path.lineTo(11f * s, -1.2f * s); path.lineTo(7f * s, 6.5f * s); path.lineTo(0f, 6.5f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(12.5f * s, -4.8f * s, 20f * s, -1.4f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                path.reset(); path.moveTo(1f * s, 6f * s); path.lineTo(4.6f * s, 6f * s); path.lineTo(2f * s, 12.8f * s); path.lineTo(-1.5f * s, 12f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                break;
            }
            case WEAPON_JAVELIN: {
                paint.setColor(Color.parseColor("#15803D"));
                rect.set(-15f * s, -5.8f * s, 15f * s, 2.4f * s); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(-20f * s, -7.2f * s, -14f * s, 3.8f * s); canvas.drawRoundRect(rect, 3f * s, 3f * s, paint); canvas.drawRoundRect(rect, 3f * s, 3f * s, strokePaint);
                rect.set(14f * s, -7.2f * s, 20f * s, 3.8f * s); canvas.drawRoundRect(rect, 3f * s, 3f * s, paint); canvas.drawRoundRect(rect, 3f * s, 3f * s, strokePaint);
                paint.setColor(Color.parseColor("#334155"));
                rect.set(-6.5f * s, 2.4f * s, 6.5f * s, 9.8f * s); canvas.drawRoundRect(rect, 2f * s, 2f * s, paint); canvas.drawRoundRect(rect, 2f * s, 2f * s, strokePaint);
                paint.setColor(Color.parseColor("#22C55E"));
                canvas.drawCircle(4f * s, 6f * s, 2.2f * s, paint);
                break;
            }
            case WEAPON_KATANA: {
                canvas.rotate(-22f);
                paint.setColor(Color.parseColor("#991B1B"));
                rect.set(-20f * s, -2.2f * s, -8.5f * s, 2.2f * s); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, paint); canvas.drawRoundRect(rect, 1.2f * s, 1.2f * s, strokePaint);
                paint.setColor(Color.parseColor("#FACC15"));
                rect.set(-9.2f * s, -6.5f * s, -6.4f * s, 6.5f * s); canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, paint); canvas.drawRoundRect(rect, 1.4f * s, 1.4f * s, strokePaint);
                paint.setColor(Color.parseColor("#F8FAFC"));
                path.reset(); path.moveTo(-6.4f * s, -2.2f * s); path.quadTo(7f * s, -3.8f * s, 21.5f * s, -6.8f * s); path.lineTo(18.5f * s, -1.6f * s); path.quadTo(6f * s, 1.0f * s, -6.4f * s, 2.0f * s); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                break;
            }
        }
        canvas.restore();
    }

    // =========================================================================
    // 3. TOP-DOWN REAL-LIFE HELD WEAPONS ON THE CHARACTER
    // =========================================================================
    public static void drawTopDownGun(Canvas canvas, float gx, float gy, float r, float dp, int weaponType,
                                      float starPhase, Paint paint, Paint strokePaint, Path path, RectF rect) {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.parseColor("#0D1B2A"));
        strokePaint.setStrokeWidth(2.1f * dp);
        paint.setStyle(Paint.Style.FILL);

        switch (weaponType) {
            case WEAPON_AK47: {
                // Wooden handguard + dark steel receiver & barrel
                paint.setColor(Color.parseColor("#334155"));
                rect.set(gx, gy - r * 0.16f, gx + r * 1.15f, gy + r * 0.16f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                paint.setColor(Color.parseColor("#92400E"));
                rect.set(gx + r * 1.05f, gy - r * 0.18f, gx + r * 1.78f, gy + r * 0.18f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                paint.setColor(Color.parseColor("#64748B"));
                rect.set(gx + r * 1.78f, gy - r * 0.08f, gx + r * 2.48f, gy + r * 0.08f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_M4A1: {
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(gx, gy - r * 0.17f, gx + r * 1.85f, gy + r * 0.17f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                paint.setColor(Color.parseColor("#38BDF8"));
                rect.set(gx + r * 0.35f, gy - r * 0.07f, gx + r * 1.05f, gy + r * 0.07f); canvas.drawRect(rect, paint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(gx + r * 1.85f, gy - r * 0.08f, gx + r * 2.42f, gy + r * 0.08f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_P90: {
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(gx - r * 0.10f, gy - r * 0.22f, gx + r * 1.65f, gy + r * 0.22f); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, paint); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, strokePaint);
                // Top amber translucent magazine
                paint.setColor(Color.parseColor("#F59E0B"));
                rect.set(gx + r * 0.10f, gy - r * 0.13f, gx + r * 1.38f, gy + r * 0.13f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(gx + r * 1.65f, gy - r * 0.09f, gx + r * 1.98f, gy + r * 0.09f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_BARRETT: {
                paint.setColor(Color.parseColor("#334155"));
                rect.set(gx - r * 0.25f, gy - r * 0.22f, gx + r * 1.30f, gy + r * 0.22f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                paint.setColor(Color.parseColor("#94A3B8"));
                rect.set(gx + r * 1.30f, gy - r * 0.10f, gx + r * 2.95f, gy + r * 0.10f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                // Iconic giant arrowhead brake
                paint.setColor(Color.parseColor("#CBD5E1"));
                path.reset(); path.moveTo(gx + r * 2.85f, gy - r * 0.28f); path.lineTo(gx + r * 3.35f, gy - r * 0.12f); path.lineTo(gx + r * 3.35f, gy + r * 0.12f); path.lineTo(gx + r * 2.85f, gy + r * 0.28f); path.close();
                canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
                // Scope
                paint.setColor(Color.parseColor("#EF4444"));
                rect.set(gx + r * 0.25f, gy - r * 0.12f, gx + r * 1.15f, gy + r * 0.12f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
                break;
            }
            case WEAPON_AA12: {
                // Big drum peeking on side
                paint.setColor(Color.parseColor("#EA580C"));
                canvas.drawCircle(gx + r * 0.95f, gy - r * 0.18f, r * 0.36f, paint); canvas.drawCircle(gx + r * 0.95f, gy - r * 0.18f, r * 0.36f, strokePaint);
                paint.setColor(Color.parseColor("#475569"));
                rect.set(gx, gy - r * 0.21f, gx + r * 2.15f, gy + r * 0.21f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                break;
            }
            case WEAPON_TOMMY: {
                paint.setColor(Color.parseColor("#CA8A04"));
                canvas.drawCircle(gx + r * 0.92f, gy, r * 0.40f, paint); canvas.drawCircle(gx + r * 0.92f, gy, r * 0.40f, strokePaint);
                paint.setColor(Color.parseColor("#334155"));
                rect.set(gx, gy - r * 0.14f, gx + r * 2.25f, gy + r * 0.14f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, strokePaint);
                break;
            }
            case WEAPON_REVOLVER: {
                paint.setColor(Color.parseColor("#FACC15"));
                rect.set(gx + r * 0.35f, gy - r * 0.20f, gx + r * 0.92f, gy + r * 0.20f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                paint.setColor(Color.parseColor("#E2E8F0"));
                rect.set(gx + r * 0.85f, gy - r * 0.12f, gx + r * 1.92f, gy + r * 0.12f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_VECTOR: {
                paint.setColor(Color.parseColor("#F1F5F9"));
                rect.set(gx, gy - r * 0.20f, gx + r * 1.55f, gy + r * 0.20f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                paint.setColor(Color.parseColor("#14B8A6"));
                rect.set(gx + r * 0.45f, gy - r * 0.12f, gx + r * 1.25f, gy + r * 0.12f); canvas.drawRect(rect, paint);
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(gx + r * 1.55f, gy - r * 0.11f, gx + r * 2.15f, gy + r * 0.11f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                break;
            }
            case WEAPON_JAVELIN: {
                // Thick olive shoulder tube + bulbous black end-caps + side CLU box
                paint.setColor(Color.parseColor("#15803D"));
                rect.set(gx - r * 1.05f, gy - r * 0.28f, gx + r * 1.75f, gy + r * 0.28f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
                paint.setColor(Color.parseColor("#1E293B"));
                rect.set(gx - r * 1.45f, gy - r * 0.36f, gx - r * 0.95f, gy + r * 0.36f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                rect.set(gx + r * 1.65f, gy - r * 0.36f, gx + r * 2.18f, gy + r * 0.36f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
                // Side CLU targeting box
                paint.setColor(Color.parseColor("#334155"));
                rect.set(gx + r * 0.15f, gy + r * 0.22f, gx + r * 1.05f, gy + r * 0.62f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);
                paint.setColor(Color.parseColor("#22C55E"));
                canvas.drawCircle(gx + r * 0.90f, gy + r * 0.42f, r * 0.12f, paint);
                break;
            }
        }
    }

    // =========================================================================
    // 4. REAL-LIFE PROJECTILE RENDERING
    // =========================================================================
    public static void drawProjectile(Canvas canvas, float x, float y, float dx, float dy, float radius,
                                      int weaponType, int life, float dp, float starPhase,
                                      Paint paint, Paint strokePaint, Path path, RectF rect) {
        paint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        float angleDeg = (float) Math.toDegrees(Math.atan2(dy, dx));

        switch (weaponType) {
            case WEAPON_BARRETT: { // Heavy supersonic .50 BMG gold-copper slug with bright wake
                canvas.save(); canvas.translate(x, y); canvas.rotate(angleDeg);
                paint.setColor(Color.parseColor("#66EF4444"));
                rect.set(-radius * 4.5f, -radius * 0.85f, radius * 2.5f, radius * 0.85f); canvas.drawRoundRect(rect, radius, radius, paint);
                paint.setColor(Color.parseColor("#FDE047"));
                rect.set(-radius * 2.2f, -radius * 0.52f, radius * 2.6f, radius * 0.52f); canvas.drawRoundRect(rect, radius, radius, paint);
                canvas.restore();
                break;
            }
            case WEAPON_AA12: { // Fiery Dragon's Breath incendiary pellet
                paint.setColor(Color.parseColor("#F97316")); canvas.drawCircle(x, y, radius * 1.25f, paint);
                paint.setColor(Color.parseColor("#FEF08A")); canvas.drawCircle(x, y, radius * 0.65f, paint);
                break;
            }
            case WEAPON_JAVELIN: { // Guided anti-tank Javelin missile with exhaust flare
                canvas.save(); canvas.translate(x, y); canvas.rotate(angleDeg);
                paint.setColor(Color.parseColor("#475569"));
                rect.set(-14f * dp, -6.5f * dp, -7f * dp, 6.5f * dp); canvas.drawRect(rect, paint);
                paint.setColor(Color.parseColor("#16A34A"));
                rect.set(-11f * dp, -3.8f * dp, 7f * dp, 3.8f * dp); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint);
                paint.setColor(Color.parseColor("#F8FAFC"));
                path.reset(); path.moveTo(6f * dp, -4.5f * dp); path.lineTo(16f * dp, 0f); path.lineTo(6f * dp, 4.5f * dp); path.close();
                canvas.drawPath(path, paint);
                paint.setColor((life % 4 < 2) ? Color.parseColor("#FDE047") : Color.parseColor("#F97316"));
                canvas.drawCircle(-14f * dp, 0f, 5.2f * dp, paint);
                canvas.restore();
                break;
            }
            default: { // Crisp ballistic tracers tailored to each caliber
                canvas.save(); canvas.translate(x, y); canvas.rotate(angleDeg);
                int col = (weaponType == WEAPON_M4A1) ? Color.parseColor("#38BDF8")
                        : (weaponType == WEAPON_P90 ? Color.parseColor("#93C5FD")
                        : (weaponType == WEAPON_VECTOR ? Color.parseColor("#2DD4BF")
                        : (weaponType == WEAPON_REVOLVER ? Color.parseColor("#FEF08A") : Color.parseColor("#F59E0B"))));
                paint.setColor(col);
                float lenMult = (weaponType == WEAPON_REVOLVER || weaponType == WEAPON_AK47) ? 2.4f : 1.9f;
                rect.set(-radius * lenMult, -radius * 0.62f, radius * lenMult, radius * 0.62f);
                canvas.drawRoundRect(rect, radius, radius, paint);
                canvas.restore();
                break;
            }
        }
    }
}