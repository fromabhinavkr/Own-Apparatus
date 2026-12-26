package com.abhinav.ownapp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * DriveOnCar
 * ----------
 * Realistic 2.5D Player Vehicle Renderer & Physics/VFX Engine (Zero-GC Pooled).
 * Upgrades all 5 playable vehicles with sculpted 2.5D bodywork, dynamic body roll,
 * specular glass, carbon spoilers, side mirrors, exhaust tips, LED light bloom,
 * continuous rubber/dirt skid ribbons, volumetric drift smoke, and nitro flames.
 */
@SuppressWarnings("all")
public class DriveOnCar {

    public static final int MODEL_SPORTS_GT   = 0;
    public static final int MODEL_SUPERBIKE   = 1;
    public static final int MODEL_HEAVY_TRUCK = 2;
    public static final int MODEL_BUGGY_RAID  = 3;
    public static final int MODEL_HELICOPTER  = 4;

    private static final float[] GEAR_SPEED_MULTS = { 0.22f, 0.42f, 0.64f, 0.84f, 1.05f };
    private static final float[] GEAR_ACCEL_MULTS = { 1.30f, 1.15f, 1.00f, 0.88f, 0.78f };
    private static final float[] TRUCK_AXLE_X     = { -44f, -34f, -4f, 5f };

    // Particle types for multi-layer volumetric rendering
    private static final int P_DRIFT_SMOKE = 0;
    private static final int P_OFFROAD_DUST = 1;
    private static final int P_NITRO_FLAME = 2;
    private static final int P_EXHAUST_POP = 3;

    // Pre-parsed color constants (zero Color.parseColor allocations per frame)
    private static final int COL_SHADOW_SOFT   = 0x48000000;
    private static final int COL_SHADOW_DEEP   = 0x6A000000;
    private static final int COL_SHADOW_HELI   = 0x30000000;
    private static final int COL_TIRE          = 0xFF0F172A;
    private static final int COL_TIRE_TREAD    = 0xFF1E293B;
    private static final int COL_ALLOY         = 0xFFCBD5E1;
    private static final int COL_CARBON        = 0xFF18181B;
    private static final int COL_GLASS_DARK    = 0xFF0F172A;
    private static final int COL_GLASS_TINT    = 0xFF1E293B;
    private static final int COL_GLASS_GLINT   = 0x55E0F2FE;
    private static final int COL_CHROME        = 0xFFE2E8F0;
    private static final int COL_BEAM_START    = 0x50FEF9C3;
    private static final int COL_HEADLIGHT_ON  = 0xFFFEF08A;
    private static final int COL_HEADLIGHT_OFF = 0xFF475569;
    private static final int COL_BRAKE_BLOOM   = 0x66FF1744;
    private static final int COL_BRAKE_ON      = 0xFFFF1744;
    private static final int COL_BRAKE_DIM     = 0xFFB91C1C;
    private static final int COL_NITRO_CORE    = 0xFFE0F2FE;
    private static final int COL_NITRO_BLUE    = 0xFF38BDF8;
    private static final int COL_NITRO_GOLD    = 0xFFFDE047;
    private static final int COL_FLAME_ORANGE  = 0xFFF97316;
    private static final int COL_SMOKE_LIGHT   = 0xFFE2E8F0;
    private static final int COL_SMOKE_DARK    = 0xFF94A3B8;
    private static final int COL_DUST_TAN      = 0xFFC8A165;
    private static final int COL_SKID_ASPHALT  = 0xFF0B0F17;
    private static final int COL_SKID_DIRT     = 0xFF4E342E;

    public float x = 0f, y = 0f;
    public float vx = 0f, vy = 0f;
    public float angle = (float) (-Math.PI / 2.0);
    public float angularVelocity = 0f;
    public float visualSteerAngle = 0f;
    public float bodyRoll = 0f;
    public float forwardSpeed = 0f;
    public float rotorAngle = 0f;
    public float rotorSpinSpeed = 15f;

    public float targetSteerInput = 0f;
    public float steerInput = 0f;
    public boolean gasPressed = false;
    public boolean brakePressed = false;
    public boolean boostPressed = false;

    public int carModel = MODEL_SPORTS_GT;
    public int currentGear = 3;
    public float nitro = 100f, maxNitro = 100f;
    public float speedKmh = 0f;
    public float topSpeedKmh = 0f;
    public float totalDistanceMeters = 0f;
    public int coinsCollected = 0;
    public boolean isDrifting = false;
    public boolean isBoosting = false;
    public boolean isEngineOn = true;

    public final List<SkidMark> skidMarks = new ArrayList<>(220);
    public final List<SmokeParticle> smokeParticles = new ArrayList<>(180);

    private final List<SkidMark> skidPool = new ArrayList<>(220);
    private final List<SmokeParticle> smokePool = new ArrayList<>(180);
    private final Random rng = new Random();

    // Scratch geometry & cached shaders (zero per-frame allocations)
    private final RectF tempRect = new RectF();
    private final RectF subRect = new RectF();
    private final Path tempPath = new Path();
    private final Paint skidStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private LinearGradient cachedBeamGrad, cachedGtPaintGrad, cachedTruckCabGrad, cachedHeliBodyGrad;
    private float cachedShaderDp = -1f;

    // Continuous skid tracking & backfire state
    private boolean hasPrevSkid = false;
    private float prevLx, prevLy, prevRx, prevRy;
    private boolean wasGasPressed = false;
    private int backfireFrames = 0;

    public DriveOnCar() {
        skidStrokePaint.setStyle(Paint.Style.STROKE);
        skidStrokePaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void reset(float startX, float startY) {
        x = startX; y = startY; vx = 0f; vy = 0f;
        angle = (float) (-Math.PI / 2.0);
        angularVelocity = 0f; visualSteerAngle = 0f; bodyRoll = 0f; forwardSpeed = 0f;
        rotorAngle = 0f; rotorSpinSpeed = 15f;
        targetSteerInput = 0f; steerInput = 0f;
        gasPressed = false; brakePressed = false; boostPressed = false;
        isEngineOn = true; nitro = maxNitro; speedKmh = 0f;
        isDrifting = false; isBoosting = false;
        hasPrevSkid = false; wasGasPressed = false; backfireFrames = 0;
        skidMarks.clear(); smokeParticles.clear();
    }

    public void cycleCarModel() {
        carModel = (carModel + 1) % 5;
        hasPrevSkid = false;
    }

    public void shiftGearUp(DriveOnAudio audio) {
        if (currentGear < 5) {
            currentGear++;
            if (speedKmh > 65f) backfireFrames = 4;
            if (audio != null) audio.playGearShift(currentGear);
        }
    }

    public void shiftGearDown(DriveOnAudio audio) {
        if (currentGear > 1) {
            currentGear--;
            if (speedKmh > 50f) backfireFrames = 6;
            if (audio != null) audio.playGearShift(currentGear);
        }
    }

    public String getModelName() {
        switch (carModel) {
            case MODEL_SUPERBIKE:   return "Superbike";
            case MODEL_HEAVY_TRUCK: return "Heavy Truck";
            case MODEL_BUGGY_RAID:  return "Buggy Raid";
            case MODEL_HELICOPTER:  return "Helicopter";
            default:                return "Sports GT";
        }
    }

    private void ensureShaders(float dp) {
        if (cachedShaderDp == dp) return;
        cachedShaderDp = dp;
        cachedBeamGrad = new LinearGradient(26f * dp, 0f, 225f * dp, 0f, COL_BEAM_START, Color.TRANSPARENT, Shader.TileMode.CLAMP);
        cachedGtPaintGrad = new LinearGradient(0f, -17f * dp, 0f, 17f * dp,
                new int[]{ 0xFFCBD5E1, 0xFFF8FAFC, 0xFFE2E8F0, 0xFF94A3B8 },
                new float[]{ 0f, 0.35f, 0.72f, 1f }, Shader.TileMode.CLAMP);
        cachedTruckCabGrad = new LinearGradient(0f, -15f * dp, 0f, 15f * dp,
                new int[]{ 0xFF1D4ED8, 0xFF3B82F6, 0xFF2563EB, 0xFF1E3A8A },
                new float[]{ 0f, 0.35f, 0.7f, 1f }, Shader.TileMode.CLAMP);
        cachedHeliBodyGrad = new LinearGradient(0f, -13f * dp, 0f, 13f * dp,
                new int[]{ 0xFF047857, 0xFF10B981, 0xFF059669, 0xFF064E3B },
                new float[]{ 0f, 0.35f, 0.72f, 1f }, Shader.TileMode.CLAMP);
    }

    private SkidMark obtainSkidMark(float lx1, float ly1, float lx2, float ly2, float rx1, float ry1, float rx2, float ry2, float width, boolean offRoad, boolean singleTrack) {
        int n = skidPool.size();
        SkidMark sm = (n > 0) ? skidPool.remove(n - 1) : new SkidMark();
        sm.set(lx1, ly1, lx2, ly2, rx1, ry1, rx2, ry2, width, offRoad, singleTrack);
        return sm;
    }

    private SmokeParticle obtainSmokeParticle(float x, float y, float dx, float dy, float r, float grow, int c, int l, int kind) {
        int n = smokePool.size();
        SmokeParticle sp = (n > 0) ? smokePool.remove(n - 1) : new SmokeParticle();
        sp.set(x, y, dx, dy, r, grow, c, l, kind);
        return sp;
    }

    // ==================== PHYSICS & REALISTIC DRIFT/SMOKE/EXHAUST SIMULATION ====================

    public void updatePhysics(float dp, boolean isOnRoad, int handlingMode, DriveOnAudio audio, DriveOnWorld world) {
        float steerLerp = (targetSteerInput == 0f) ? 0.28f : 0.16f;
        steerInput += (targetSteerInput - steerInput) * steerLerp;
        if (Math.abs(steerInput) < 0.01f && targetSteerInput == 0f) steerInput = 0f;

        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);

        forwardSpeed = vx * cos + vy * sin;
        float lateralSpeed = -vx * sin + vy * cos;
        visualSteerAngle += (steerInput * 0.54f - visualSteerAngle) * 0.25f;

        float modelAccel, modelTopSpd;
        if (carModel == MODEL_SUPERBIKE) { modelAccel = 1.24f; modelTopSpd = 1.12f; }
        else if (carModel == MODEL_HEAVY_TRUCK) { modelAccel = 0.78f; modelTopSpd = 0.84f; }
        else if (carModel == MODEL_BUGGY_RAID) { modelAccel = 1.08f; modelTopSpd = 0.98f; }
        else if (carModel == MODEL_HELICOPTER) { modelAccel = 0.90f; modelTopSpd = 1.35f; }
        else { modelAccel = 1.05f; modelTopSpd = 1.06f; }

        float surfaceTopMult = (isOnRoad || carModel == MODEL_HELICOPTER) ? 1.0f : (carModel == MODEL_BUGGY_RAID ? 0.94f : 0.78f);

        int gearIdx = Math.max(0, Math.min(4, currentGear - 1));
        float maxForwardSpd = 17.5f * dp * modelTopSpd * surfaceTopMult * GEAR_SPEED_MULTS[gearIdx];
        float accelRate = 0.36f * dp * modelAccel * GEAR_ACCEL_MULTS[gearIdx];

        boolean effectiveGas = gasPressed && isEngineOn;
        boolean effectiveBoost = boostPressed && isEngineOn && nitro > 1.5f && (effectiveGas || forwardSpeed > 1.0f * dp);

        // Trigger realistic exhaust backfire pop when lifting off throttle at high speed
        if (wasGasPressed && !effectiveGas && speedKmh > 90f && carModel != MODEL_HELICOPTER && carModel != MODEL_HEAVY_TRUCK) {
            backfireFrames = 5;
        }
        wasGasPressed = effectiveGas;
        isBoosting = effectiveBoost;

        if (isBoosting) {
            maxForwardSpd *= 1.38f;
            accelRate *= 1.65f;
            nitro = Math.max(0f, nitro - 0.52f);
            if (audio != null) audio.playNitroBoost();
        } else if (nitro < maxNitro) {
            nitro = Math.min(maxNitro, nitro + (isDrifting ? 0.24f : 0.08f));
        }

        if (effectiveGas || isBoosting) {
            if (forwardSpeed < 0f) forwardSpeed += 0.65f * dp;
            else forwardSpeed += accelRate;
        } else if (brakePressed) {
            if (forwardSpeed > 0.5f * dp) {
                forwardSpeed -= 0.62f * dp;
                if (audio != null) audio.playBrakeSound(speedKmh);
            } else if (isEngineOn) {
                forwardSpeed -= 0.25f * dp;
            } else {
                forwardSpeed *= 0.92f;
            }
        } else {
            forwardSpeed *= isOnRoad ? 0.984f : 0.960f;
        }

        if (forwardSpeed > maxForwardSpd) forwardSpeed = maxForwardSpd + (forwardSpeed - maxForwardSpd) * 0.92f;
        if (forwardSpeed < -6.0f * dp) forwardSpeed = -6.0f * dp;

        if (audio != null && isEngineOn) {
            audio.updateEngineTelemetry(carModel, speedKmh, currentGear, effectiveGas, isBoosting);
        }

        float speedFactor = Math.min(1.0f, Math.abs(forwardSpeed) / (2.5f * dp));
        float reverseDir = (forwardSpeed >= -0.15f * dp) ? 1f : -1f;
        float turnRate = (handlingMode == 0) ? 0.064f : (handlingMode == 1 ? 0.058f : 0.052f);
        if (carModel == MODEL_SUPERBIKE) turnRate *= 1.14f;
        else if (carModel == MODEL_HEAVY_TRUCK) turnRate *= 0.82f;
        else if (carModel == MODEL_HELICOPTER) turnRate *= 0.65f;

        angularVelocity += (steerInput * turnRate * speedFactor * reverseDir - angularVelocity) * 0.28f;
        angle += angularVelocity;

        float baseGrip = (handlingMode == 0) ? 0.78f : (handlingMode == 1 ? 0.85f : 0.90f);
        if (!isOnRoad && carModel != MODEL_BUGGY_RAID && carModel != MODEL_HELICOPTER) baseGrip = Math.min(0.94f, baseGrip + 0.04f);
        lateralSpeed *= baseGrip;

        float rollMult = (carModel == MODEL_SUPERBIKE) ? 4.8f : -2.6f;
        bodyRoll += (steerInput * speedFactor * rollMult * dp - bodyRoll) * 0.22f;

        float newCos = (float) Math.cos(angle);
        float newSin = (float) Math.sin(angle);
        vx = newCos * forwardSpeed - newSin * lateralSpeed;
        vy = newSin * forwardSpeed + newCos * lateralSpeed;

        x = world.wrapMapCoord(x + vx);
        y = world.wrapMapCoord(y + vy);

        float totalSpd = (float) Math.sqrt(vx * vx + vy * vy);
        speedKmh = (totalSpd / dp) * 14.5f;
        if (speedKmh < 1.2f && !effectiveGas && !brakePressed) {
            speedKmh = 0f; vx = 0f; vy = 0f; forwardSpeed = 0f;
        }
        if (speedKmh > topSpeedKmh) topSpeedKmh = speedKmh;
        totalDistanceMeters += (totalSpd / dp) * 0.045f;

        // --- REALISTIC TIRE TRACKS, DRIFT SMOKE, OFF-ROAD DUST & EXHAUST VFX ---
        if (carModel == MODEL_HELICOPTER) {
            isDrifting = false;
            hasPrevSkid = false;
            float targetSpin = isEngineOn ? (16f + speedKmh * 0.22f) : 0f;
            rotorSpinSpeed += (targetSpin - rotorSpinSpeed) * 0.06f;
            rotorAngle += rotorSpinSpeed;
        } else {
            float rearOffset = (carModel == MODEL_HEAVY_TRUCK) ? -40f * dp : (carModel == MODEL_SUPERBIKE ? -18f * dp : -22f * dp);
            float wheelSpread = (carModel == MODEL_SUPERBIKE) ? 0f : (carModel == MODEL_BUGGY_RAID ? 17.5f * dp : (carModel == MODEL_HEAVY_TRUCK ? 16.5f * dp : 14.5f * dp));
            float trackWidth = (carModel == MODEL_SUPERBIKE) ? 3.4f * dp : (carModel == MODEL_HEAVY_TRUCK ? 6.2f * dp : (carModel == MODEL_BUGGY_RAID ? 5.6f * dp : 4.4f * dp));

            float rxCenter = x + newCos * rearOffset;
            float ryCenter = y + newSin * rearOffset;
            float lx = rxCenter - newSin * wheelSpread, ly = ryCenter + newCos * wheelSpread;
            float rx = rxCenter + newSin * wheelSpread, ry = ryCenter - newCos * wheelSpread;

            float absLat = Math.abs(lateralSpeed);
            isDrifting = absLat > 1.75f * dp && Math.abs(forwardSpeed) > 4.0f * dp;
            boolean hardBraking = brakePressed && forwardSpeed > 4.2f * dp;
            boolean leaveTracks = isDrifting || hardBraking || (!isOnRoad && totalSpd > 2.2f * dp);

            if (leaveTracks) {
                if (hasPrevSkid) {
                    float stepDx = world.getShortestDist(prevLx, lx), stepDy = world.getShortestDist(prevLy, ly);
                    if (stepDx * stepDx + stepDy * stepDy < (90f * dp) * (90f * dp)) {
                        skidMarks.add(obtainSkidMark(prevLx, prevLy, lx, ly, prevRx, prevRy, rx, ry, trackWidth, !isOnRoad, carModel == MODEL_SUPERBIKE));
                        if (skidMarks.size() > 210) {
                            SkidMark old = skidMarks.remove(0);
                            if (skidPool.size() < 210) skidPool.add(old);
                        }
                    }
                }
                prevLx = lx; prevLy = ly; prevRx = rx; prevRy = ry;
                hasPrevSkid = true;

                // Volumetric tire smoke emitted from EACH rear wheel with realistic lateral billow
                if (isDrifting || hardBraking) {
                    float driftIntensity = Math.min(1.5f, absLat / (3.0f * dp) + (hardBraking ? 0.45f : 0f));
                    float latSign = (lateralSpeed >= 0f) ? 1f : -1f;
                    int wheels = (carModel == MODEL_SUPERBIKE) ? 1 : 2;
                    for (int w = 0; w < wheels; w++) {
                        if (rng.nextFloat() < 0.60f + driftIntensity * 0.25f) {
                            float wx = (w == 0) ? lx : rx;
                            float wy = (w == 0) ? ly : ry;
                            float puffDx = -vx * 0.14f - newSin * latSign * (0.7f + rng.nextFloat() * 0.9f) * dp + (rng.nextFloat() - 0.5f) * 0.9f * dp;
                            float puffDy = -vy * 0.14f + newCos * latSign * (0.7f + rng.nextFloat() * 0.9f) * dp + (rng.nextFloat() - 0.5f) * 0.9f * dp;
                            int smokeCol = isOnRoad ? (rng.nextBoolean() ? COL_SMOKE_LIGHT : COL_SMOKE_DARK) : COL_DUST_TAN;
                            int kind = isOnRoad ? P_DRIFT_SMOKE : P_OFFROAD_DUST;
                            smokeParticles.add(obtainSmokeParticle(
                                    wx + (rng.nextFloat() - 0.5f) * 4f * dp,
                                    wy + (rng.nextFloat() - 0.5f) * 4f * dp,
                                    puffDx, puffDy,
                                    (4.8f + rng.nextFloat() * 3.8f) * dp,
                                    (0.32f + driftIntensity * 0.18f) * dp,
                                    smokeCol, 26 + rng.nextInt(12), kind));
                        }
                    }
                    if (isDrifting && audio != null) {
                        audio.playDriftScreech();
                        if (rng.nextFloat() < 0.25f) audio.vibrateDrift();
                    }
                } else if (!isOnRoad && rng.nextFloat() < 0.48f) {
                    // Realistic off-road dirt rooster-tail dust
                    float wx = rng.nextBoolean() ? lx : rx;
                    float wy = rng.nextBoolean() ? ly : ry;
                    smokeParticles.add(obtainSmokeParticle(
                            wx, wy,
                            -vx * 0.18f + (rng.nextFloat() - 0.5f) * 1.1f * dp,
                            -vy * 0.18f + (rng.nextFloat() - 0.5f) * 1.1f * dp,
                            (4.2f + rng.nextFloat() * 3.5f) * dp, 0.28f * dp,
                            COL_DUST_TAN, 24, P_OFFROAD_DUST));
                }
            } else {
                hasPrevSkid = false;
            }

            // Heavy Truck subtle diesel exhaust puffs from twin vertical stacks when accelerating
            if (carModel == MODEL_HEAVY_TRUCK && effectiveGas && rng.nextFloat() < 0.35f) {
                float sx = x + newCos * 8f * dp + (rng.nextBoolean() ? -newSin : newSin) * 13f * dp;
                float sy = y + newSin * 8f * dp + (rng.nextBoolean() ? newCos : -newCos) * 13f * dp;
                smokeParticles.add(obtainSmokeParticle(
                        sx, sy, -newCos * 1.4f * dp, -newSin * 1.4f * dp,
                        (3.2f + rng.nextFloat() * 2.2f) * dp, 0.24f * dp, 0xFF475569, 20, P_DRIFT_SMOKE));
            }
        }

        // Nitro Afterburner & Exhaust Backfire Flame Particles
        if (isBoosting || backfireFrames > 0) {
            boolean boostFlame = isBoosting;
            if (backfireFrames > 0) backfireFrames--;
            float exDist = (carModel == MODEL_HEAVY_TRUCK) ? -48f * dp : (carModel == MODEL_SUPERBIKE ? -23f * dp : -31f * dp);
            float exSpread = (carModel == MODEL_SUPERBIKE || carModel == MODEL_HELICOPTER) ? 0f : 7.5f * dp;
            int pipes = (exSpread > 0f) ? 2 : 1;
            for (int p = 0; p < pipes; p++) {
                float side = (pipes == 1) ? 0f : (p == 0 ? -exSpread : exSpread);
                float exX = x + newCos * exDist - newSin * side;
                float exY = y + newSin * exDist + newCos * side;
                int col = boostFlame ? (rng.nextBoolean() ? COL_NITRO_BLUE : COL_NITRO_GOLD) : COL_FLAME_ORANGE;
                smokeParticles.add(obtainSmokeParticle(
                        exX + (rng.nextFloat() - 0.5f) * 2.2f * dp,
                        exY + (rng.nextFloat() - 0.5f) * 2.2f * dp,
                        -newCos * (boostFlame ? 5.2f : 3.2f) * dp + (rng.nextFloat() - 0.5f) * 0.9f * dp,
                        -newSin * (boostFlame ? 5.2f : 3.2f) * dp + (rng.nextFloat() - 0.5f) * 0.9f * dp,
                        (boostFlame ? 4.4f : 3.6f) * dp,
                        boostFlame ? -0.14f * dp : -0.18f * dp,
                        col, boostFlame ? 11 : 7, boostFlame ? P_NITRO_FLAME : P_EXHAUST_POP));
            }
        }

        // O(N) in-place compaction with aerodynamic drag & pooling
        int write = 0;
        for (int i = 0, n = smokeParticles.size(); i < n; i++) {
            SmokeParticle sp = smokeParticles.get(i);
            sp.x += sp.dx; sp.y += sp.dy;
            if (sp.kind == P_DRIFT_SMOKE || sp.kind == P_OFFROAD_DUST) {
                sp.dx *= 0.94f; sp.dy *= 0.94f;
            }
            sp.radius = Math.max(1.2f * dp, sp.radius + sp.growRate);
            sp.life--;
            if (sp.life > 0) {
                if (write != i) smokeParticles.set(write, sp);
                write++;
            } else if (smokePool.size() < 180) {
                smokePool.add(sp);
            }
        }
        while (smokeParticles.size() > write) smokeParticles.remove(smokeParticles.size() - 1);

        write = 0;
        for (int i = 0, n = skidMarks.size(); i < n; i++) {
            SkidMark sm = skidMarks.get(i);
            sm.alpha -= 1;
            if (sm.alpha > 0) {
                if (write != i) skidMarks.set(write, sm);
                write++;
            } else if (skidPool.size() < 210) {
                skidPool.add(sm);
            }
        }
        while (skidMarks.size() > write) skidMarks.remove(skidMarks.size() - 1);
    }

    // ==================== RENDERING: CONTINUOUS SKIDS & VOLUMETRIC SMOKE ====================

    public void drawSkidMarksAndSmoke(DriveOnWorld world, Canvas canvas, Paint paint, float camX, float camY, float viewW, float viewH, float dp) {
        // 1. Continuous rubber tire tracks / off-road dirt ruts
        for (int i = 0, n = skidMarks.size(); i < n; i++) {
            SkidMark sm = skidMarks.get(i);
            float dx1 = world.getShortestDist(camX, sm.lx1), dy1 = world.getShortestDist(camY, sm.ly1);
            if (Math.abs(dx1) > viewW || Math.abs(dy1) > viewH) continue;
            float dx2 = world.getShortestDist(camX, sm.lx2), dy2 = world.getShortestDist(camY, sm.ly2);

            skidStrokePaint.setColor(sm.offRoad ? COL_SKID_DIRT : COL_SKID_ASPHALT);
            skidStrokePaint.setAlpha(Math.min(135, sm.alpha));
            skidStrokePaint.setStrokeWidth(sm.width);
            canvas.drawLine(camX + dx1, camY + dy1, camX + dx2, camY + dy2, skidStrokePaint);

            if (!sm.singleTrack) {
                float rdx1 = world.getShortestDist(camX, sm.rx1), rdy1 = world.getShortestDist(camY, sm.ry1);
                float rdx2 = world.getShortestDist(camX, sm.rx2), rdy2 = world.getShortestDist(camY, sm.ry2);
                canvas.drawLine(camX + rdx1, camY + rdy1, camX + rdx2, camY + rdy2, skidStrokePaint);
            }
        }

        // 2. Multi-layered volumetric smoke, off-road dust & nitro flames
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0, n = smokeParticles.size(); i < n; i++) {
            SmokeParticle sp = smokeParticles.get(i);
            float dx = world.getShortestDist(camX, sp.x), dy = world.getShortestDist(camY, sp.y);
            if (Math.abs(dx) > viewW || Math.abs(dy) > viewH) continue;
            float px = camX + dx, py = camY + dy;
            float lifeFrac = (float) sp.life / sp.maxLife;

            if (sp.kind == P_NITRO_FLAME || sp.kind == P_EXHAUST_POP) {
                // Outer plasma glow + bright white-hot core
                paint.setColor(sp.color);
                paint.setAlpha((int) (220f * lifeFrac));
                canvas.drawCircle(px, py, sp.radius * 1.35f, paint);
                paint.setColor(COL_NITRO_CORE);
                paint.setAlpha((int) (240f * lifeFrac));
                canvas.drawCircle(px, py, sp.radius * 0.62f, paint);
            } else {
                // Volumetric 2-layer smoke/dust puff (soft billow outer + sunlit inner cloud)
                int outerAlpha = (int) (125f * lifeFrac * lifeFrac);
                paint.setColor(sp.color);
                paint.setAlpha(outerAlpha);
                canvas.drawCircle(px + 1.5f * dp, py + 1.8f * dp, sp.radius * 1.12f, paint);
                paint.setColor(sp.kind == P_DRIFT_SMOKE ? Color.WHITE : 0xFFE6C896);
                paint.setAlpha((int) (145f * lifeFrac));
                canvas.drawCircle(px - sp.radius * 0.16f, py - sp.radius * 0.16f, sp.radius * 0.68f, paint);
            }
        }
        paint.setAlpha(255);
    }

    public void drawMiniIcon(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float dp, int themeState) {
        ensureShaders(dp);
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(0.32f, 0.32f);
        canvas.rotate(-90f);
        if (carModel == MODEL_SUPERBIKE) drawSuperbike(canvas, paint, strokePaint, dp, themeState, true, 0f);
        else if (carModel == MODEL_HEAVY_TRUCK) drawHeavyTruck(canvas, paint, strokePaint, dp, themeState, true, 0f);
        else if (carModel == MODEL_BUGGY_RAID) drawBuggy(canvas, paint, strokePaint, dp, themeState, true, 0f);
        else if (carModel == MODEL_HELICOPTER) drawHelicopter(canvas, paint, strokePaint, dp, themeState, true, 0f);
        else drawSportsGT(canvas, paint, strokePaint, dp, themeState, true, 0f);
        canvas.restore();
    }

    public void drawCar(Canvas canvas, Paint paint, Paint strokePaint, float camX, float camY, float dp, int themeState, float starPhase) {
        ensureShaders(dp);
        canvas.save();
        canvas.translate(camX, camY);
        canvas.rotate((float) Math.toDegrees(angle));

        if (carModel == MODEL_SUPERBIKE) drawSuperbike(canvas, paint, strokePaint, dp, themeState, false, starPhase);
        else if (carModel == MODEL_HEAVY_TRUCK) drawHeavyTruck(canvas, paint, strokePaint, dp, themeState, false, starPhase);
        else if (carModel == MODEL_BUGGY_RAID) drawBuggy(canvas, paint, strokePaint, dp, themeState, false, starPhase);
        else if (carModel == MODEL_HELICOPTER) drawHelicopter(canvas, paint, strokePaint, dp, themeState, false, starPhase);
        else drawSportsGT(canvas, paint, strokePaint, dp, themeState, false, starPhase);

        canvas.restore();
    }

    private void drawHeadlightBeams(Canvas canvas, Paint paint, float startX, float spreadY, float len, float dp) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(cachedBeamGrad);
        tempPath.reset();
        tempPath.moveTo(startX, -spreadY);
        tempPath.lineTo(startX + len, -spreadY * 4.4f);
        tempPath.lineTo(startX + len, spreadY * 4.4f);
        tempPath.lineTo(startX, spreadY);
        tempPath.close();
        canvas.drawPath(tempPath, paint);
        paint.setShader(null);
    }

    private void drawInlineNitroCone(Canvas canvas, Paint paint, float exX, float exY, float dp, float starPhase) {
        float flicker = 1.0f + 0.28f * (float) Math.sin(starPhase * 28f + exY);
        float len = (isBoosting ? 24f : 13f) * dp * flicker;
        float wid = (isBoosting ? 3.8f : 2.8f) * dp;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(isBoosting ? COL_NITRO_BLUE : COL_FLAME_ORANGE);
        tempPath.reset();
        tempPath.moveTo(exX, exY - wid);
        tempPath.lineTo(exX - len, exY);
        tempPath.lineTo(exX, exY + wid);
        tempPath.close();
        canvas.drawPath(tempPath, paint);

        paint.setColor(COL_NITRO_CORE);
        tempPath.reset();
        tempPath.moveTo(exX, exY - wid * 0.5f);
        tempPath.lineTo(exX - len * 0.58f, exY);
        tempPath.lineTo(exX, exY + wid * 0.5f);
        tempPath.close();
        canvas.drawPath(tempPath, paint);
    }

    // ==================== 1. REALISTIC 2.5D SPORTS GT SUPERCAR ====================
    private void drawSportsGT(Canvas canvas, Paint paint, Paint strokePaint, float dp, int themeState, boolean isIcon, float starPhase) {
        float halfL = 30f * dp, halfW = 15.5f * dp;
        float rollY = isIcon ? 0f : bodyRoll * 0.42f;
        paint.setStyle(Paint.Style.FILL);

        // Dual focused night headlight beams
        if (!isIcon && themeState != 0 && isEngineOn) {
            drawHeadlightBeams(canvas, paint, halfL - 2f * dp, halfW * 0.68f, 195f * dp, dp);
        }

        // Live exhaust / nitro flame cones directly from dual exhaust tips
        if (!isIcon && (isBoosting || backfireFrames > 0)) {
            drawInlineNitroCone(canvas, paint, -halfL - 1f * dp, -halfW * 0.40f, dp, starPhase);
            drawInlineNitroCone(canvas, paint, -halfL - 1f * dp, halfW * 0.40f, dp, starPhase);
        }

        // Soft 2.5D layered ground shadow
        if (!isIcon) {
            paint.setColor(COL_SHADOW_SOFT);
            tempRect.set(-halfL + 4f * dp, -halfW + 5.5f * dp, halfL + 5.5f * dp, halfW + 6.5f * dp);
            canvas.drawRoundRect(tempRect, 11f * dp, 11f * dp, paint);
            paint.setColor(COL_SHADOW_DEEP);
            tempRect.set(-halfL + 2f * dp, -halfW + 3f * dp, halfL + 2.5f * dp, halfW + 3.5f * dp);
            canvas.drawRoundRect(tempRect, 10f * dp, 10f * dp, paint);
        }

        // Front carbon splitter & rear diffuser + chrome dual exhaust tips
        paint.setColor(COL_CARBON);
        tempRect.set(halfL - 5f * dp, -halfW * 0.88f, halfL + 2.2f * dp, halfW * 0.88f);
        canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint);
        paint.setColor(COL_CHROME);
        canvas.drawRect(-halfL - 2.2f * dp, -halfW * 0.48f, -halfL + 1f * dp, -halfW * 0.28f, paint);
        canvas.drawRect(-halfL - 2.2f * dp, halfW * 0.28f, -halfL + 1f * dp, halfW * 0.48f, paint);

        // Rear & Steerable Front Wide Performance Tires with Alloy Rims
        float wheelL = 10.5f * dp, wheelW = 4.6f * dp;
        paint.setColor(COL_TIRE);
        tempRect.set(-halfL * 0.62f - wheelL * 0.5f, -halfW - 1.4f * dp, -halfL * 0.62f + wheelL * 0.5f, -halfW + wheelW - 1.4f * dp);
        canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
        tempRect.set(-halfL * 0.62f - wheelL * 0.5f, halfW - wheelW + 1.4f * dp, -halfL * 0.62f + wheelL * 0.5f, halfW + 1.4f * dp);
        canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);

        float frontX = halfL * 0.58f, steerDeg = isIcon ? 0f : (float) Math.toDegrees(visualSteerAngle);
        for (int side = -1; side <= 1; side += 2) {
            canvas.save();
            canvas.translate(frontX, side * (halfW - 0.2f * dp));
            canvas.rotate(steerDeg);
            paint.setColor(COL_TIRE);
            tempRect.set(-wheelL * 0.5f, -wheelW * 0.5f, wheelL * 0.5f, wheelW * 0.5f);
            canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
            canvas.restore();
        }

        // Sculpted Aerodynamic Supercar Body Silhouette (flared wheel arches + tapered nose)
        tempPath.reset();
        tempPath.moveTo(halfL, -halfW * 0.62f);
        tempPath.cubicTo(halfL + 1.5f * dp, -halfW * 0.25f, halfL + 1.5f * dp, halfW * 0.25f, halfL, halfW * 0.62f);
        tempPath.cubicTo(halfL * 0.72f, halfW * 1.04f, halfL * 0.30f, halfW * 1.02f, 0f, halfW * 0.92f);
        tempPath.cubicTo(-halfL * 0.35f, halfW * 1.05f, -halfL * 0.78f, halfW * 1.04f, -halfL, halfW * 0.80f);
        tempPath.lineTo(-halfL, -halfW * 0.80f);
        tempPath.cubicTo(-halfL * 0.78f, -halfW * 1.04f, -halfL * 0.35f, -halfW * 1.05f, 0f, -halfW * 0.92f);
        tempPath.cubicTo(halfL * 0.30f, -halfW * 1.02f, halfL * 0.72f, -halfW * 1.04f, halfL, -halfW * 0.62f);
        tempPath.close();

        paint.setShader(cachedGtPaintGrad);
        canvas.drawPath(tempPath, paint);
        paint.setShader(null);

        // Metallic body outline
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(0xFF0F172A);
        strokePaint.setStrokeWidth(1.8f * dp);
        canvas.drawPath(tempPath, strokePaint);

        // Twin Crimson Racing Stripes + Sculpted Hood Air Vent
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFDC2626);
        canvas.drawRect(-halfL + 2f * dp, -3.4f * dp, halfL - 1.5f * dp, -0.7f * dp, paint);
        canvas.drawRect(-halfL + 2f * dp, 0.7f * dp, halfL - 1.5f * dp, 3.4f * dp, paint);
        paint.setColor(COL_CARBON);
        tempRect.set(halfL * 0.36f, -halfW * 0.34f, halfL * 0.64f, halfW * 0.34f);
        canvas.drawRoundRect(tempRect, 2.5f * dp, 2.5f * dp, paint);

        // Side Mirrors (aerodynamic wing stalks)
        paint.setColor(0xFFDC2626);
        subRect.set(halfL * 0.14f, -halfW - 2.6f * dp, halfL * 0.28f, -halfW + 1.0f * dp);
        canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);
        subRect.set(halfL * 0.14f, halfW - 1.0f * dp, halfL * 0.28f, halfW + 2.6f * dp);
        canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);

        // 2.5D Upper Cabin Greenhouse (shifts slightly with bodyRoll for true 3D feel!)
        canvas.save();
        canvas.translate(0f, rollY);

        // Panoramic Tinted Windshield + Rear Engine Glass Canopy
        paint.setColor(COL_GLASS_DARK);
        tempRect.set(-halfL * 0.52f, -halfW * 0.78f, halfL * 0.36f, halfW * 0.78f);
        canvas.drawRoundRect(tempRect, 7.5f * dp, 7.5f * dp, paint);

        // Rear Mid-Engine Bay Louvres Visible Under Glass
        paint.setColor(0xFF334155);
        for (int lv = 0; lv < 3; lv++) {
            float lx = -halfL * 0.44f + lv * 3.6f * dp;
            canvas.drawRect(lx, -halfW * 0.46f, lx + 2.0f * dp, halfW * 0.46f, paint);
        }

        // Sculpted Pearl-White Roof Panel with Specular Glass Glint
        paint.setColor(0xFFF1F5F9);
        tempRect.set(-halfL * 0.22f, -halfW * 0.60f, halfL * 0.12f, halfW * 0.60f);
        canvas.drawRoundRect(tempRect, 4.5f * dp, 4.5f * dp, paint);
        paint.setColor(0xFFDC2626);
        canvas.drawRect(-halfL * 0.21f, -3.0f * dp, halfL * 0.11f, -0.7f * dp, paint);
        canvas.drawRect(-halfL * 0.21f, 0.7f * dp, halfL * 0.11f, 3.0f * dp, paint);

        // Diagonal Windshield Glint Reflection
        paint.setColor(COL_GLASS_GLINT);
        tempPath.reset();
        tempPath.moveTo(halfL * 0.15f, -halfW * 0.62f);
        tempPath.lineTo(halfL * 0.31f, -halfW * 0.46f);
        tempPath.lineTo(halfL * 0.24f, halfW * 0.56f);
        tempPath.lineTo(halfL * 0.12f, halfW * 0.42f);
        tempPath.close();
        canvas.drawPath(tempPath, paint);
        canvas.restore();

        // Carbon-Fiber GT Rear Wing Spoiler with Endplates
        paint.setColor(0x44000000);
        canvas.drawRect(-halfL + 1.5f * dp, -halfW * 0.94f + 2f * dp, -halfL + 7.5f * dp, halfW * 0.94f + 2f * dp, paint);
        paint.setColor(COL_CARBON);
        tempRect.set(-halfL - 0.5f * dp, -halfW * 0.96f, -halfL + 5.2f * dp, halfW * 0.96f);
        canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
        paint.setColor(0xFFDC2626);
        canvas.drawRect(-halfL - 1.0f * dp, -halfW * 0.98f, -halfL + 5.8f * dp, -halfW * 0.86f, paint);
        canvas.drawRect(-halfL - 1.0f * dp, halfW * 0.86f, -halfL + 5.8f * dp, halfW * 0.98f, paint);

        // Sharp LED Headlights + Full-Width LED Tail Light Bar & Brake Bloom
        paint.setColor(isEngineOn ? COL_HEADLIGHT_ON : COL_HEADLIGHT_OFF);
        tempRect.set(halfL - 5f * dp, -halfW * 0.78f, halfL - 0.2f * dp, -halfW * 0.40f);
        canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
        tempRect.set(halfL - 5f * dp, halfW * 0.40f, halfL - 0.2f * dp, halfW * 0.78f);
        canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);

        if (brakePressed && !isIcon) {
            paint.setColor(COL_BRAKE_BLOOM);
            canvas.drawCircle(-halfL, -halfW * 0.58f, 7.5f * dp, paint);
            canvas.drawCircle(-halfL, halfW * 0.58f, 7.5f * dp, paint);
        }
        paint.setColor(brakePressed ? COL_BRAKE_ON : COL_BRAKE_DIM);
        canvas.drawRect(-halfL - 0.8f * dp, -halfW * 0.74f, -halfL + 1.5f * dp, halfW * 0.74f, paint);
    }

    // ==================== 2. REALISTIC 2.5D MOTOGP SUPERBIKE ====================
    private void drawSuperbike(Canvas canvas, Paint paint, Paint strokePaint, float dp, int themeState, boolean isIcon, float starPhase) {
        float leanY = isIcon ? 0f : bodyRoll * 0.65f;
        paint.setStyle(Paint.Style.FILL);

        if (!isIcon && themeState != 0 && isEngineOn) {
            drawHeadlightBeams(canvas, paint, 18f * dp, 4.5f * dp, 165f * dp, dp);
        }
        if (!isIcon && (isBoosting || backfireFrames > 0)) {
            drawInlineNitroCone(canvas, paint, -21f * dp, 4.8f * dp, dp, starPhase);
        }

        // Dynamic shadow (shifts laterally with bike lean)
        if (!isIcon) {
            paint.setColor(COL_SHADOW_DEEP);
            tempRect.set(-24f * dp, -5.5f * dp + 3.5f * dp - leanY * 0.35f, 23f * dp, 5.5f * dp + 3.5f * dp - leanY * 0.35f);
            canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);
        }

        // Wide Rear Slick Tire & Steerable Front Tire
        paint.setColor(COL_TIRE);
        tempRect.set(-24f * dp, -4.4f * dp, -11f * dp, 4.4f * dp);
        canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
        canvas.save();
        canvas.translate(15.5f * dp, 0f);
        if (!isIcon) canvas.rotate((float) Math.toDegrees(visualSteerAngle));
        tempRect.set(-6.5f * dp, -3.4f * dp, 6.5f * dp, 3.4f * dp);
        canvas.drawRoundRect(tempRect, 2.5f * dp, 2.5f * dp, paint);
        canvas.restore();

        // Lean the chassis & MotoGP rider smoothly into turns!
        canvas.save();
        canvas.translate(0f, leanY);

        // Titanium Side Exhaust Pipe
        paint.setColor(COL_ALLOY);
        tempRect.set(-20f * dp, 3.6f * dp, -6f * dp, 6.6f * dp);
        canvas.drawRoundRect(tempRect, 1.5f * dp, 1.5f * dp, paint);
        paint.setColor(COL_CARBON);
        canvas.drawRect(-21.5f * dp, 4.0f * dp, -19.5f * dp, 6.2f * dp, paint);

        // Sculpted Ducati-Red Aerodynamic Fairing + Aero Winglets
        paint.setColor(0xFFDC2626);
        tempPath.reset();
        tempPath.moveTo(20f * dp, 0f);
        tempPath.quadTo(16f * dp, -7.2f * dp, 2f * dp, -7.8f * dp);
        tempPath.lineTo(-18f * dp, -4.2f * dp);
        tempPath.lineTo(-18f * dp, 4.2f * dp);
        tempPath.lineTo(2f * dp, 7.8f * dp);
        tempPath.quadTo(16f * dp, 7.2f * dp, 20f * dp, 0f);
        tempPath.close();
        canvas.drawPath(tempPath, paint);

        // Carbon Aero Winglets & Clip-on Handlebars
        paint.setColor(COL_CARBON);
        canvas.drawRect(9f * dp, -10.5f * dp, 12.5f * dp, 10.5f * dp, paint);
        paint.setColor(0xFF94A3B8);
        canvas.drawRect(7.5f * dp, -10.0f * dp, 9.5f * dp, 10.0f * dp, paint);

        // Tinted Bubble Windscreen + Glint
        paint.setColor(COL_GLASS_DARK);
        tempRect.set(8.5f * dp, -4.6f * dp, 17.5f * dp, 4.6f * dp);
        canvas.drawOval(tempRect, paint);
        paint.setColor(COL_GLASS_GLINT);
        tempRect.set(11f * dp, -3.2f * dp, 15.5f * dp, 1.5f * dp);
        canvas.drawOval(tempRect, paint);

        // Sculpted Fuel Tank + White Racing Stripe
        paint.setColor(0xFFF8FAFC);
        canvas.drawRect(-15f * dp, -1.2f * dp, 10f * dp, 1.2f * dp, paint);

        // Realistic Helmeted MotoGP Rider (Leather Racing Suit + Visor Helmet)
        paint.setColor(0xFF1E293B);
        tempRect.set(-11f * dp, -6.5f * dp, 2.5f * dp, 6.5f * dp);
        canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);
        paint.setColor(0xFFEF4444); // red racing shoulder pads
        canvas.drawCircle(-1f * dp, -4.8f * dp, 2.4f * dp, paint);
        canvas.drawCircle(-1f * dp, 4.8f * dp, 2.4f * dp, paint);
        paint.setColor(0xFFF8FAFC); // glossy white racing helmet
        canvas.drawCircle(1.8f * dp, 0f, 4.6f * dp, paint);
        paint.setColor(0xFF0EA5E9); // iridium blue visor
        tempRect.set(3.2f * dp, -3.2f * dp, 6.5f * dp, 3.2f * dp);
        canvas.drawOval(tempRect, paint);

        // Headlight & Tail Brake Light
        paint.setColor(isEngineOn ? COL_HEADLIGHT_ON : COL_HEADLIGHT_OFF);
        canvas.drawCircle(18.5f * dp, 0f, 2.2f * dp, paint);
        if (brakePressed && !isIcon) {
            paint.setColor(COL_BRAKE_BLOOM);
            canvas.drawCircle(-18.5f * dp, 0f, 5.5f * dp, paint);
        }
        paint.setColor(brakePressed ? COL_BRAKE_ON : COL_BRAKE_DIM);
        canvas.drawRect(-19f * dp, -2.8f * dp, -17f * dp, 2.8f * dp, paint);
        canvas.restore();
    }

    // ==================== 3. REALISTIC 2.5D LONG-HAUL HEAVY TRUCK ====================
    private void drawHeavyTruck(Canvas canvas, Paint paint, Paint strokePaint, float dp, int themeState, boolean isIcon, float starPhase) {
        float rollY = isIcon ? 0f : bodyRoll * 0.30f;
        paint.setStyle(Paint.Style.FILL);

        if (!isIcon && themeState != 0 && isEngineOn) {
            drawHeadlightBeams(canvas, paint, 28f * dp, 12f * dp, 200f * dp, dp);
        }
        if (!isIcon && isBoosting) {
            drawInlineNitroCone(canvas, paint, 7f * dp, -13.5f * dp, dp, starPhase);
            drawInlineNitroCone(canvas, paint, 7f * dp, 13.5f * dp, dp, starPhase);
        }

        // Deep Ground Shadow
        if (!isIcon) {
            paint.setColor(COL_SHADOW_DEEP);
            tempRect.set(-48f * dp, -15f * dp + 5f * dp, 31f * dp, 18f * dp + 5f * dp);
            canvas.drawRoundRect(tempRect, 6f * dp, 6f * dp, paint);
        }

        // Heavy Rear Trailer & Tractor Axles + Steerable Front Tires
        paint.setColor(COL_TIRE);
        for (int i = 0; i < TRUCK_AXLE_X.length; i++) {
            float tx = TRUCK_AXLE_X[i] * dp;
            tempRect.set(tx, -19.2f * dp, tx + 8.5f * dp, -14.2f * dp); canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
            tempRect.set(tx, 14.2f * dp, tx + 8.5f * dp, 19.2f * dp); canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
        }
        float steerDeg = isIcon ? 0f : (float) Math.toDegrees(visualSteerAngle);
        for (int side = -1; side <= 1; side += 2) {
            canvas.save();
            canvas.translate(20f * dp, side * 16.5f * dp);
            canvas.rotate(steerDeg);
            tempRect.set(-4.5f * dp, -2.6f * dp, 4.5f * dp, 2.6f * dp);
            canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
            canvas.restore();
        }

        // Fifth-wheel Chassis Frame Connecting Trailer & Tractor
        paint.setColor(0xFF1E293B);
        canvas.drawRect(6f * dp, -9f * dp, 13f * dp, 9f * dp, paint);

        // Long Ribbed Cargo Trailer (with subtle 2.5D body roll)
        canvas.save();
        canvas.translate(0f, rollY * 0.7f);
        paint.setColor(0xFFE2E8F0);
        tempRect.set(-50f * dp, -16.5f * dp, 7f * dp, 16.5f * dp);
        canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
        paint.setColor(0xFFF8FAFC);
        tempRect.set(-48.5f * dp, -15f * dp, 5.5f * dp, 15f * dp);
        canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);

        // Corrugated Roof Structural Ribs + Front Refrigeration Unit
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(0xFFCBD5E1);
        strokePaint.setStrokeWidth(1.4f * dp);
        for (float rx = -44f * dp; rx <= 0f; rx += 7.5f * dp) canvas.drawLine(rx, -14.5f * dp, rx, 14.5f * dp, strokePaint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF2563EB);
        canvas.drawRect(-46f * dp, -15.5f * dp, 4f * dp, -13.2f * dp, paint);
        canvas.drawRect(-46f * dp, 13.2f * dp, 4f * dp, 15.5f * dp, paint);
        paint.setColor(0xFF94A3B8);
        tempRect.set(4.5f * dp, -8f * dp, 8.5f * dp, 8f * dp);
        canvas.drawRoundRect(tempRect, 1.5f * dp, 1.5f * dp, paint);

        // Rear Trailer Brake Lights
        if (brakePressed && !isIcon) {
            paint.setColor(COL_BRAKE_BLOOM);
            canvas.drawCircle(-50f * dp, -11f * dp, 7f * dp, paint);
            canvas.drawCircle(-50f * dp, 11f * dp, 7f * dp, paint);
        }
        paint.setColor(brakePressed ? COL_BRAKE_ON : COL_BRAKE_DIM);
        canvas.drawRect(-51f * dp, -14f * dp, -48.5f * dp, -8f * dp, paint);
        canvas.drawRect(-51f * dp, 8f * dp, -48.5f * dp, 14f * dp, paint);
        canvas.restore();

        // Metallic Blue Aerodynamic Tractor Cab + Chrome Grille, Mirrors & Exhaust Stacks
        canvas.save();
        canvas.translate(0f, rollY);
        paint.setShader(cachedTruckCabGrad);
        tempRect.set(10f * dp, -14.8f * dp, 29f * dp, 14.8f * dp);
        canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);
        paint.setShader(null);

        // Chrome Front Bumper & Grille
        paint.setColor(COL_CHROME);
        tempRect.set(27.5f * dp, -13.5f * dp, 30.2f * dp, 13.5f * dp);
        canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);

        // Panoramic Windshield + Side Windows + Glint
        paint.setColor(COL_GLASS_DARK);
        tempRect.set(19.5f * dp, -12.6f * dp, 25.8f * dp, 12.6f * dp);
        canvas.drawRoundRect(tempRect, 2.5f * dp, 2.5f * dp, paint);
        paint.setColor(COL_GLASS_GLINT);
        canvas.drawRect(21.5f * dp, -10.5f * dp, 24.5f * dp, 3f * dp, paint);

        // Roof Aero Fairing + Twin Chrome Mirrors + Twin Vertical Chrome Exhaust Stacks
        paint.setColor(0xFF1D4ED8);
        tempRect.set(11.5f * dp, -11.5f * dp, 18.5f * dp, 11.5f * dp);
        canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
        paint.setColor(COL_CHROME);
        canvas.drawRect(21f * dp, -17.5f * dp, 23.5f * dp, -14.5f * dp, paint);
        canvas.drawRect(21f * dp, 14.5f * dp, 23.5f * dp, 17.5f * dp, paint);
        canvas.drawCircle(9.5f * dp, -13.5f * dp, 2.8f * dp, paint);
        canvas.drawCircle(9.5f * dp, 13.5f * dp, 2.8f * dp, paint);
        paint.setColor(COL_CARBON);
        canvas.drawCircle(9.5f * dp, -13.5f * dp, 1.4f * dp, paint);
        canvas.drawCircle(9.5f * dp, 13.5f * dp, 1.4f * dp, paint);

        // Cab Headlights + Amber Roof Clearance Lights
        paint.setColor(isEngineOn ? COL_HEADLIGHT_ON : COL_HEADLIGHT_OFF);
        canvas.drawRect(27f * dp, -12.5f * dp, 30f * dp, -8.2f * dp, paint);
        canvas.drawRect(27f * dp, 8.2f * dp, 30f * dp, 12.5f * dp, paint);
        paint.setColor(0xFFF59E0B);
        for (int m = -1; m <= 1; m++) canvas.drawCircle(18.5f * dp, m * 5.2f * dp, 1.2f * dp, paint);
        canvas.restore();
    }

    // ==================== 4. REALISTIC 2.5D DAKAR RALLY BUGGY RAID ====================
    private void drawBuggy(Canvas canvas, Paint paint, Paint strokePaint, float dp, int themeState, boolean isIcon, float starPhase) {
        float rollY = isIcon ? 0f : bodyRoll * 0.45f;
        paint.setStyle(Paint.Style.FILL);

        if (!isIcon && themeState != 0 && isEngineOn) {
            drawHeadlightBeams(canvas, paint, 20f * dp, 10f * dp, 185f * dp, dp);
        }
        if (!isIcon && (isBoosting || backfireFrames > 0)) {
            drawInlineNitroCone(canvas, paint, -25f * dp, -5.5f * dp, dp, starPhase);
            drawInlineNitroCone(canvas, paint, -25f * dp, 5.5f * dp, dp, starPhase);
        }

        if (!isIcon) {
            paint.setColor(COL_SHADOW_DEEP);
            tempRect.set(-26f * dp, -17f * dp + 5f * dp, 28f * dp, 19f * dp + 5f * dp);
            canvas.drawRoundRect(tempRect, 8f * dp, 8f * dp, paint);
        }

        // Exposed Tubular Suspension A-Arms & Coilover Shocks
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(0xFF94A3B8);
        strokePaint.setStrokeWidth(2.6f * dp);
        canvas.drawLine(17f * dp, -18f * dp, 17f * dp, 18f * dp, strokePaint);
        canvas.drawLine(-18f * dp, -18f * dp, -18f * dp, 18f * dp, strokePaint);
        strokePaint.setColor(0xFFEF4444); // red coilover shocks
        strokePaint.setStrokeWidth(2.2f * dp);
        canvas.drawLine(14f * dp, -15f * dp, 14f * dp, -10f * dp, strokePaint);
        canvas.drawLine(14f * dp, 10f * dp, 14f * dp, 15f * dp, strokePaint);

        // Oversized Knobby Off-Road Tires (Rear + Steerable Front)
        paint.setColor(COL_TIRE);
        tempRect.set(-25f * dp, -23f * dp, -11f * dp, -14.5f * dp); canvas.drawRoundRect(tempRect, 3.2f * dp, 3.2f * dp, paint);
        tempRect.set(-25f * dp, 14.5f * dp, -11f * dp, 23f * dp); canvas.drawRoundRect(tempRect, 3.2f * dp, 3.2f * dp, paint);

        float steerDeg = isIcon ? 0f : (float) Math.toDegrees(visualSteerAngle);
        for (int side = -1; side <= 1; side += 2) {
            canvas.save();
            canvas.translate(18f * dp, side * 18.5f * dp);
            canvas.rotate(steerDeg);
            paint.setColor(COL_TIRE);
            tempRect.set(-6.8f * dp, -4.4f * dp, 6.8f * dp, 4.4f * dp);
            canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
            canvas.restore();
        }

        // Sculpted Desert-Amber Rally Body & Open Cockpit with Dual Bucket Seats
        canvas.save();
        canvas.translate(0f, rollY);
        paint.setColor(0xFFF59E0B);
        tempPath.reset();
        tempPath.moveTo(25f * dp, -8f * dp);
        tempPath.lineTo(25f * dp, 8f * dp);
        tempPath.lineTo(10f * dp, 13.5f * dp);
        tempPath.lineTo(-22f * dp, 12.5f * dp);
        tempPath.lineTo(-24f * dp, 8f * dp);
        tempPath.lineTo(-24f * dp, -8f * dp);
        tempPath.lineTo(-22f * dp, -12.5f * dp);
        tempPath.lineTo(10f * dp, -13.5f * dp);
        tempPath.close();
        canvas.drawPath(tempPath, paint);

        // Dark Cockpit Tub + Dual Racing Bucket Seats
        paint.setColor(0xFF1E293B);
        tempRect.set(-10f * dp, -10.5f * dp, 11f * dp, 10.5f * dp);
        canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint);
        paint.setColor(0xFFDC2626);
        subRect.set(-6f * dp, -8.5f * dp, 3f * dp, -1.5f * dp); canvas.drawRoundRect(subRect, 2.5f * dp, 2.5f * dp, paint);
        subRect.set(-6f * dp, 1.5f * dp, 3f * dp, 8.5f * dp); canvas.drawRoundRect(subRect, 2.5f * dp, 2.5f * dp, paint);

        // Matte-Black Tubular Steel Roll Cage & Cross-Bracing
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(0xFF0F172A);
        strokePaint.setStrokeWidth(2.6f * dp);
        tempRect.set(-11f * dp, -10.5f * dp, 11f * dp, 10.5f * dp);
        canvas.drawRoundRect(tempRect, 4.5f * dp, 4.5f * dp, strokePaint);
        canvas.drawLine(-10f * dp, -9.5f * dp, 10f * dp, 9.5f * dp, strokePaint);
        canvas.drawLine(-10f * dp, 9.5f * dp, 10f * dp, -9.5f * dp, strokePaint);

        // Roof 4-Pod LED Rally Lightbar
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(COL_CARBON);
        canvas.drawRect(9.5f * dp, -9.5f * dp, 12.5f * dp, 9.5f * dp, paint);
        paint.setColor(isEngineOn ? COL_HEADLIGHT_ON : COL_HEADLIGHT_OFF);
        for (int p = 0; p < 4; p++) canvas.drawCircle(11.8f * dp, (-6.8f + p * 4.5f) * dp, 1.6f * dp, paint);

        // Rear-Mounted Spare Knobby Tire with Alloy Hub
        paint.setColor(COL_TIRE);
        canvas.drawCircle(-18.5f * dp, 0f, 7.2f * dp, paint);
        paint.setColor(COL_ALLOY);
        canvas.drawCircle(-18.5f * dp, 0f, 3.0f * dp, paint);
        paint.setColor(COL_CARBON);
        canvas.drawCircle(-18.5f * dp, 0f, 1.2f * dp, paint);

        // Front Bull-Bar & Brake Lights
        paint.setColor(COL_CARBON);
        canvas.drawRect(24.5f * dp, -9f * dp, 26.8f * dp, 9f * dp, paint);
        if (brakePressed && !isIcon) {
            paint.setColor(COL_BRAKE_BLOOM);
            canvas.drawCircle(-23.5f * dp, -8.5f * dp, 6f * dp, paint);
            canvas.drawCircle(-23.5f * dp, 8.5f * dp, 6f * dp, paint);
        }
        paint.setColor(brakePressed ? COL_BRAKE_ON : COL_BRAKE_DIM);
        canvas.drawRect(-24.8f * dp, -10.5f * dp, -22.5f * dp, -6.5f * dp, paint);
        canvas.drawRect(-24.8f * dp, 6.5f * dp, -22.5f * dp, 10.5f * dp, paint);
        canvas.restore();
    }

    // ==================== 5. REALISTIC 2.5D TWIN-TURBINE HELICOPTER ====================
    private void drawHelicopter(Canvas canvas, Paint paint, Paint strokePaint, float dp, int themeState, boolean isIcon, float starPhase) {
        paint.setStyle(Paint.Style.FILL);

        // Altitude-Offset Ground Shadow (gives dramatic flying height depth!)
        if (!isIcon) {
            paint.setColor(COL_SHADOW_HELI);
            canvas.save();
            canvas.translate(-52f * dp, 62f * dp);
            canvas.scale(0.84f, 0.84f);
            tempRect.set(-42f * dp, -4f * dp, -10f * dp, 4f * dp); canvas.drawRect(tempRect, paint);
            tempRect.set(-20f * dp, -13f * dp, 28f * dp, 13f * dp); canvas.drawRoundRect(tempRect, 14f * dp, 14f * dp, paint);
            canvas.rotate(rotorAngle);
            canvas.drawCircle(2f * dp, 0f, 36f * dp, paint);
            canvas.restore();
            canvas.scale(1.16f, 1.16f);

            // Night Ground Searchlight Beam
            if (themeState != 0 && isEngineOn) {
                drawHeadlightBeams(canvas, paint, 24f * dp, 9f * dp, 180f * dp, dp);
            }
            if (isBoosting) {
                drawInlineNitroCone(canvas, paint, -16f * dp, -5.5f * dp, dp, starPhase);
                drawInlineNitroCone(canvas, paint, -16f * dp, 5.5f * dp, dp, starPhase);
            }
        }

        // Tubular Aluminum Landing Skids & Cross-Tubes
        paint.setColor(0xFF94A3B8);
        tempRect.set(-18f * dp, -16.8f * dp, 24f * dp, -14.0f * dp); canvas.drawRoundRect(tempRect, 1.5f * dp, 1.5f * dp, paint);
        tempRect.set(-18f * dp, 14.0f * dp, 24f * dp, 16.8f * dp); canvas.drawRoundRect(tempRect, 1.5f * dp, 1.5f * dp, paint);
        canvas.drawRect(-8f * dp, -15f * dp, -5.5f * dp, 15f * dp, paint);
        canvas.drawRect(10f * dp, -15f * dp, 12.5f * dp, 15f * dp, paint);

        // Tapered Tail Boom + Horizontal Stabilizer Wings
        paint.setColor(0xFF047857);
        tempPath.reset();
        tempPath.moveTo(-12f * dp, -5.2f * dp);
        tempPath.lineTo(-44f * dp, -2.2f * dp);
        tempPath.lineTo(-44f * dp, 2.2f * dp);
        tempPath.lineTo(-12f * dp, 5.2f * dp);
        tempPath.close();
        canvas.drawPath(tempPath, paint);
        paint.setColor(0xFF059669);
        tempRect.set(-37f * dp, -11f * dp, -31f * dp, 11f * dp);
        canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
        paint.setColor(0xFFFACC15); // high-vis tail stripe
        canvas.drawRect(-39f * dp, -2.8f * dp, -36.5f * dp, 2.8f * dp, paint);

        // Sculpted Metallic Emerald Fuselage + Twin Turbine Nacelles
        paint.setShader(cachedHeliBodyGrad);
        tempRect.set(-20f * dp, -13f * dp, 28f * dp, 13f * dp);
        canvas.drawRoundRect(tempRect, 13f * dp, 13f * dp, paint);
        paint.setShader(null);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(0xFF064E3B);
        strokePaint.setStrokeWidth(1.5f * dp);
        canvas.drawRoundRect(tempRect, 13f * dp, 13f * dp, strokePaint);

        // Twin Turbine Engine Exhaust Cowlings
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF334155);
        subRect.set(-15f * dp, -8.5f * dp, -1f * dp, -3.5f * dp); canvas.drawRoundRect(subRect, 2.5f * dp, 2.5f * dp, paint);
        subRect.set(-15f * dp, 3.5f * dp, -1f * dp, 8.5f * dp); canvas.drawRoundRect(subRect, 2.5f * dp, 2.5f * dp, paint);

        // Wrap-Around Panoramic Cockpit Glass + Specular Glint
        paint.setColor(COL_GLASS_DARK);
        tempRect.set(7.5f * dp, -10.2f * dp, 26f * dp, 10.2f * dp);
        canvas.drawOval(tempRect, paint);
        paint.setColor(COL_GLASS_GLINT);
        tempRect.set(12f * dp, -7.8f * dp, 22.5f * dp, 2.5f * dp);
        canvas.drawOval(tempRect, paint);

        // Navigation Strobes (Port Red, Starboard Green, Blinking Tail White)
        if (!isIcon) {
            paint.setColor(0xFFEF4444); canvas.drawCircle(2f * dp, -13.2f * dp, 1.8f * dp, paint);
            paint.setColor(0xFF22C55E); canvas.drawCircle(2f * dp, 13.2f * dp, 1.8f * dp, paint);
            if (((int) (starPhase * 6f)) % 2 == 0) {
                paint.setColor(Color.WHITE); canvas.drawCircle(-44f * dp, 0f, 2.4f * dp, paint);
            }
        }

        // High-Speed Spinning Tail Rotor
        canvas.save();
        canvas.translate(-43f * dp, 0f);
        canvas.rotate(rotorAngle * 2.8f);
        paint.setColor(0x66475569);
        canvas.drawCircle(0f, 0f, 6.8f * dp, paint);
        paint.setColor(COL_CARBON);
        canvas.drawRect(-6.8f * dp, -1.0f * dp, 6.8f * dp, 1.0f * dp, paint);
        canvas.restore();

        // 4-Blade Composite Main Rotor + Motion Blur Disc & Yellow Safety Tips
        canvas.save();
        canvas.translate(2f * dp, 0f);
        canvas.rotate(rotorAngle);
        paint.setColor(0x360F172A);
        canvas.drawCircle(0f, 0f, 36f * dp, paint);
        strokePaint.setColor(0x28FACC15);
        strokePaint.setStrokeWidth(2.4f * dp);
        canvas.drawCircle(0f, 0f, 34.5f * dp, strokePaint);

        paint.setColor(COL_CARBON);
        canvas.drawRect(-36f * dp, -2.1f * dp, 36f * dp, 2.1f * dp, paint);
        canvas.drawRect(-2.1f * dp, -36f * dp, 2.1f * dp, 36f * dp, paint);
        paint.setColor(0xFFFACC15); // yellow high-vis blade tips
        canvas.drawRect(-36f * dp, -2.1f * dp, -32.5f * dp, 2.1f * dp, paint);
        canvas.drawRect(32.5f * dp, -2.1f * dp, 36f * dp, 2.1f * dp, paint);
        canvas.drawRect(-2.1f * dp, -36f * dp, 2.1f * dp, -32.5f * dp, paint);
        canvas.drawRect(-2.1f * dp, 32.5f * dp, 2.1f * dp, 36f * dp, paint);

        paint.setColor(0xFF475569); canvas.drawCircle(0f, 0f, 5.2f * dp, paint);
        paint.setColor(COL_CHROME); canvas.drawCircle(0f, 0f, 2.4f * dp, paint);
        canvas.restore();
    }

    // ==================== POOLED EFFECT DATA CLASSES ====================

    public static class SkidMark {
        public float lx1, ly1, lx2, ly2, rx1, ry1, rx2, ry2, width;
        public int alpha = 135;
        public boolean offRoad, singleTrack;

        public void set(float lx1, float ly1, float lx2, float ly2, float rx1, float ry1, float rx2, float ry2, float width, boolean offRoad, boolean singleTrack) {
            this.lx1 = lx1; this.ly1 = ly1; this.lx2 = lx2; this.ly2 = ly2;
            this.rx1 = rx1; this.ry1 = ry1; this.rx2 = rx2; this.ry2 = ry2;
            this.width = width; this.offRoad = offRoad; this.singleTrack = singleTrack;
            this.alpha = 135;
        }
    }

    public static class SmokeParticle {
        public float x, y, dx, dy, radius, growRate;
        public int color, life, maxLife, kind;

        public void set(float x, float y, float dx, float dy, float r, float grow, int c, int l, int kind) {
            this.x = x; this.y = y; this.dx = dx; this.dy = dy;
            this.radius = r; this.growRate = grow;
            this.color = c; this.life = l; this.maxLife = l; this.kind = kind;
        }
    }
}