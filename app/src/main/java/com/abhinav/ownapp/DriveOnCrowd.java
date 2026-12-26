package com.abhinav.ownapp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * DriveOnCrowd
 * ------------
 * High-performance (zero-GC per-frame) Road Traffic & Police Pursuit Engine for DriveOn.
 *
 * Features:
 * 1. 16 Distinct 2.5D Road Vehicle Types (Sedan, Hatchback, SUV, Taxi, Auto Rickshaw,
 *    Pickup Truck, Delivery Van, City Bus, School Bus, Ambulance, Fire Engine, Dump Truck,
 *    Cement Mixer, Semi-Trailer Truck, Sports Coupe, Commuter Scooter/Bike).
 * 2. Smart High-Traffic Hotspots: Roads around the Cricket Stadium, Hospital, Football Stadium,
 *    Airport, Hotel Resort, and Construction Site automatically maintain heavier, themed traffic
 *    (e.g., extra Ambulances near Hospital, extra Buses/Taxis/Autos near Cricket Stadium).
 * 3. Lane-following Traffic AI: Multi-lane right-hand traffic, smooth intersection turns,
 *    automatic braking behind slower cars, horn reactions, and Mega-Zone avoidance
 *    (Crater, Volcano, Himalaya Mountains).
 * 4. Police Pursuit & Helicopter-Stuck System:
 *    - Hitting road cars raises your Wanted Level (1–3 Stars) and dispatches Police Interceptors
 *      and SWAT units with flashing red/blue lightbars & siren pulses.
 *    - If police corner you at low speed, a Busting meter fills until you are BUSTED (-50 pts).
 *    - Switching to the Helicopter immediately leaves ground police STUCK below you with
 *      a "STUCK!" indicator, spinning/flashing helplessly while unable to catch you.
 */
@SuppressWarnings("all")
public class DriveOnCrowd {

    // ==================== 16 DISTINCT ROAD VEHICLE TYPES ====================
    public static final int TYPE_SEDAN          = 0;
    public static final int TYPE_HATCHBACK      = 1;
    public static final int TYPE_SUV            = 2;
    public static final int TYPE_TAXI           = 3;
    public static final int TYPE_AUTO_RICKSHAW  = 4;
    public static final int TYPE_PICKUP         = 5;
    public static final int TYPE_DELIVERY_VAN   = 6;
    public static final int TYPE_CITY_BUS       = 7;
    public static final int TYPE_SCHOOL_BUS     = 8;
    public static final int TYPE_AMBULANCE      = 9;
    public static final int TYPE_FIRE_TRUCK     = 10;
    public static final int TYPE_DUMP_TRUCK     = 11;
    public static final int TYPE_CEMENT_MIXER   = 12;
    public static final int TYPE_SEMI_TRAILER   = 13;
    public static final int TYPE_SPORTS_COUPE   = 14;
    public static final int TYPE_SCOOTER_BIKE   = 15;
    public static final int VEHICLE_TYPE_COUNT  = 16;

    // Pre-parsed color palettes (zero per-frame Color.parseColor allocations)
    private static final int[] CAR_COLORS = {
            0xFFE2E8F0, 0xFF3B82F6, 0xFFEF4444, 0xFF10B981, 0xFF6366F1,
            0xFFF97316, 0xFF14B8A6, 0xFF94A3B8, 0xFFEC4899, 0xFF334155
    };
    private static final int[] COUPE_COLORS = {
            0xFFDC2626, 0xFF0284C7, 0xFF9333EA, 0xFFF59E0B, 0xFF059669
    };
    private static final int[] TRAILER_COLORS = {
            0xFF1D4ED8, 0xFFB91C1C, 0xFF047857, 0xFFF8FAFC, 0xFFD97706
    };

    private static final int COL_SHADOW_48   = 0x48000000;
    private static final int COL_TIRE        = 0xFF111827;
    private static final int COL_GLASS       = 0xFF1E293B;
    private static final int COL_GLASS_SHINE = 0x55BAE6FD;
    private static final int COL_HEADLIGHT   = 0xFFFEF08A;
    private static final int COL_BEAM_NIGHT  = 0x30FEF08A;
    private static final int COL_BRAKE_DIM   = 0xFF991B1B;
    private static final int COL_BRAKE_ON    = 0xFFFF1744;
    private static final int COL_RED_SIREN   = 0xFFEF4444;
    private static final int COL_BLUE_SIREN  = 0xFF38BDF8;
    private static final int COL_GOLD_STAR   = 0xFFFACC15;
    private static final int COL_HUD_DARK    = 0xDD0F172A;

    // Road geometry constants (matched to DriveOnWorld)
    private static final float LANE_INNER_DP = 26f;
    private static final float LANE_OUTER_DP = 60f;
    private static final int TOTAL_TRAFFIC_COUNT = 112;
    private static final int MAX_POLICE_UNITS = 4;

    private final float dp;
    private final int themeState;
    private final boolean isSunnyDay;
    private final Random rng = new Random(7741);

    // Scratch objects for zero-GC rendering
    private final RectF tempRect = new RectF();
    private final RectF subRect = new RectF();
    private final Path tempPath = new Path();

    // Active entities
    public final List<TrafficVehicle> traffic = new ArrayList<>(TOTAL_TRAFFIC_COUNT);
    public final List<PoliceUnit> policeUnits = new ArrayList<>(MAX_POLICE_UNITS);
    private final List<Hotspot> hotspots = new ArrayList<>(24);

    // Police Pursuit & Wanted State
    private int wantedLevel = 0;            // 0 = clean, 1..3 = active pursuit stars
    private float wantedEscalateCd = 0f;    // prevents single crash giving instant 3 stars
    private float escapeTimer = 0f;         // seconds out of sight before wanted clears
    private float bustProgress = 0f;        // 0..1 arrest progress bar
    private boolean allPoliceStuck = false; // true when player switches to Helicopter

    // On-screen alert banners (seconds remaining)
    private float bannerTimer = 0f;
    private String bannerText = "";
    private int bannerColor = COL_RED_SIREN;

    public DriveOnCrowd(DriveOnWorld world) {
        this.dp = world.dp;
        this.themeState = world.themeState;
        this.isSunnyDay = world.isSunnyDay;
        reset(world);
    }

    public int getWantedLevel() { return wantedLevel; }
    public boolean isAllPoliceStuck() { return allPoliceStuck; }

    /**
     * Rebuilds hotspots, clears active police chases, and populates all road traffic.
     */
    public void reset(DriveOnWorld world) {
        traffic.clear();
        policeUnits.clear();
        hotspots.clear();

        wantedLevel = 0;
        wantedEscalateCd = 0f;
        escapeTimer = 0f;
        bustProgress = 0f;
        allPoliceStuck = false;
        bannerTimer = 0f;
        bannerText = "";

        if (world == null) return;

        // 1. Discover high-traffic landmarks from DriveOnWorld
        for (int i = 0, n = world.buildings.size(); i < n; i++) {
            DriveOnWorld.Building b = world.buildings.get(i);
            switch (b.type) {
                case CRICKET_STADIUM:
                    hotspots.add(new Hotspot(b.rect.centerX(), b.rect.centerY(), b.type, 16));
                    break;
                case HOSPITAL:
                    hotspots.add(new Hotspot(b.rect.centerX(), b.rect.centerY(), b.type, 16));
                    break;
                case FOOTBALL_STADIUM:
                    hotspots.add(new Hotspot(b.rect.centerX(), b.rect.centerY(), b.type, 10));
                    break;
                case AIRPORT:
                case HOTEL_POOL:
                case AMUSEMENT:
                case CONSTRUCTION:
                    hotspots.add(new Hotspot(b.rect.centerX(), b.rect.centerY(), b.type, 6));
                    break;
                default:
                    break;
            }
        }

        // 2. Spawn dense themed traffic directly on perimeter roads of every high-traffic hotspot
        int spawned = 0;
        for (int h = 0, hn = hotspots.size(); h < hn && spawned < 68; h++) {
            Hotspot hs = hotspots.get(h);
            int countForSpot = Math.min(hs.weight, 68 - spawned);
            for (int k = 0; k < countForSpot; k++) {
                TrafficVehicle tv = spawnVehicleNearHotspot(world, hs);
                if (tv != null) {
                    traffic.add(tv);
                    spawned++;
                }
            }
        }

        // 3. Fill remaining slots across city-wide open road corridors (ensuring all 16 types appear)
        int typeCycle = 0;
        while (traffic.size() < TOTAL_TRAFFIC_COUNT) {
            int forcedType = (typeCycle < VEHICLE_TYPE_COUNT) ? typeCycle : rng.nextInt(VEHICLE_TYPE_COUNT);
            typeCycle++;
            TrafficVehicle tv = spawnVehicleAnywhere(world, forcedType);
            if (tv != null) traffic.add(tv);
        }
    }

    /**
     * Reacts when the player honks the horn: nearby traffic briefly speeds up or honks back.
     */
    public void onPlayerHorn(float px, float py, DriveOnWorld world) {
        float range = 260f * dp;
        for (int i = 0, n = traffic.size(); i < n; i++) {
            TrafficVehicle tv = traffic.get(i);
            float dx = world.getShortestDist(px, tv.x);
            if (Math.abs(dx) > range) continue;
            float dy = world.getShortestDist(py, tv.y);
            if (Math.abs(dy) > range) continue;
            tv.hornYieldTimer = 1.2f;
        }
    }

    // ==================== MAIN UPDATE LOOP (60 FPS, ZERO GC) ====================

    /**
     * Updates all road traffic, resolves player-vs-traffic impacts, and runs the Police AI.
     *
     * @return score adjustment (e.g., -50 when busted by police, 0 otherwise)
     */
    public int update(DriveOnCar car, DriveOnWorld world, DriveOnAudio audio, float starPhase) {
        int scoreDelta = 0;
        final float dt = 1f / 60f;
        if (wantedEscalateCd > 0f) wantedEscalateCd = Math.max(0f, wantedEscalateCd - dt);
        if (bannerTimer > 0f) bannerTimer = Math.max(0f, bannerTimer - dt);

        boolean isHelicopter = (car.carModel == DriveOnCar.MODEL_HELICOPTER);

        // 1. Update all 16-type road traffic vehicles
        updateTraffic(car, world, audio, dt, isHelicopter);

        // 2. Update Police Pursuit / Helicopter-Stuck mechanism
        scoreDelta += updatePolice(car, world, audio, dt, isHelicopter);

        return scoreDelta;
    }

    private void updateTraffic(DriveOnCar car, DriveOnWorld world, DriveOnAudio audio, float dt, boolean isHelicopter) {
        final float step = world.gridStep;
        final float playerR = (car.carModel == DriveOnCar.MODEL_HEAVY_TRUCK) ? 30f * dp
                : (car.carModel == DriveOnCar.MODEL_SUPERBIKE ? 18f * dp : 24f * dp);

        int count = traffic.size();
        for (int i = 0; i < count; i++) {
            TrafficVehicle tv = traffic.get(i);
            if (tv.hitCooldown > 0f) tv.hitCooldown = Math.max(0f, tv.hitCooldown - dt);
            if (tv.turnCooldown > 0f) tv.turnCooldown = Math.max(0f, tv.turnCooldown - dt);
            if (tv.hornYieldTimer > 0f) tv.hornYieldTimer = Math.max(0f, tv.hornYieldTimer - dt);
            if (tv.type == TYPE_CEMENT_MIXER) tv.animPhase += 0.14f;

            // Direction unit vector (0=East, 1=South, 2=West, 3=North)
            float dirX = (tv.dir == 0) ? 1f : (tv.dir == 2 ? -1f : 0f);
            float dirY = (tv.dir == 1) ? 1f : (tv.dir == 3 ? -1f : 0f);

            // Check distance to nearest vehicle directly ahead in same lane to avoid pile-ups
            float desiredSpd = tv.baseSpeed * (tv.hornYieldTimer > 0f ? 1.25f : 1.0f);
            boolean blockedAhead = false;

            float lookAhead = tv.halfLen * 2.6f + 46f * dp;
            for (int j = 0; j < count; j++) {
                if (i == j) continue;
                TrafficVehicle other = traffic.get(j);
                float dx = world.getShortestDist(tv.x, other.x);
                if (Math.abs(dx) > lookAhead) continue;
                float dy = world.getShortestDist(tv.y, other.y);
                if (Math.abs(dy) > lookAhead) continue;

                float forwardDist = dx * dirX + dy * dirY;
                float sideDist = Math.abs(-dx * dirY + dy * dirX);
                float minClear = tv.halfLen + other.halfLen + 22f * dp;
                if (forwardDist > 0f && forwardDist < minClear + 32f * dp && sideDist < (tv.halfWid + other.halfWid + 6f * dp)) {
                    if (forwardDist < minClear) {
                        desiredSpd = 0f;
                        blockedAhead = true;
                        break;
                    } else {
                        float t = (forwardDist - minClear) / (32f * dp);
                        desiredSpd = Math.min(desiredSpd, other.curSpeed * 0.85f + desiredSpd * t * 0.35f);
                        blockedAhead = true;
                    }
                }
            }

            // Also brake smoothly if player ground vehicle is stopped directly in front
            if (!isHelicopter && !blockedAhead) {
                float pdx = world.getShortestDist(tv.x, car.x);
                float pdy = world.getShortestDist(tv.y, car.y);
                if (Math.abs(pdx) < lookAhead && Math.abs(pdy) < lookAhead) {
                    float fDist = pdx * dirX + pdy * dirY;
                    float sDist = Math.abs(-pdx * dirY + pdy * dirX);
                    if (fDist > 0f && fDist < tv.halfLen + playerR + 34f * dp && sDist < tv.halfWid + playerR) {
                        desiredSpd *= 0.25f;
                        blockedAhead = true;
                    }
                }
            }

            tv.braking = blockedAhead || (desiredSpd < tv.curSpeed - 0.15f * dp);
            tv.curSpeed += (desiredSpd - tv.curSpeed) * (tv.braking ? 0.14f : 0.06f);

            // Advance along road lane
            float nextX = world.wrapMapCoord(tv.x + dirX * tv.curSpeed);
            float nextY = world.wrapMapCoord(tv.y + dirY * tv.curSpeed);

            // Prevent driving into Mega-Zones (Crater, Volcano, Himalaya Mountains)
            if (isInsideMegaZone(world, nextX + dirX * (tv.halfLen + 36f * dp), nextY + dirY * (tv.halfLen + 36f * dp))) {
                // Smooth U-turn onto opposite lane
                tv.dir = (tv.dir + 2) & 3;
                snapToLane(tv, world);
                tv.turnCooldown = 1.0f;
            } else {
                tv.x = nextX;
                tv.y = nextY;
            }

            // Smooth intersection turning (preserving hotspot density around Cricket Stadium & Hospital!)
            if (tv.turnCooldown <= 0f) {
                float nearestGx = Math.round((tv.x + world.WORLD_HALF) / step) * step - world.WORLD_HALF;
                float nearestGy = Math.round((tv.y + world.WORLD_HALF) / step) * step - world.WORLD_HALF;
                float distToIntX = Math.abs(world.getShortestDist(tv.x, nearestGx));
                float distToIntY = Math.abs(world.getShortestDist(tv.y, nearestGy));

                if (distToIntX < 70f * dp && distToIntY < 70f * dp) {
                    int newDir = chooseIntersectionTurn(tv, world, nearestGx, nearestGy);
                    if (newDir != tv.dir) {
                        tv.dir = newDir;
                        snapToLaneAtIntersection(tv, world, nearestGx, nearestGy);
                    }
                    tv.turnCooldown = 1.6f;
                }
            }

            // Smooth visual heading interpolation
            float targetAngle = dirToAngle(tv.dir);
            float diff = normalizeAngle(targetAngle - tv.angle);
            tv.angle += diff * 0.22f;

            // Player ground vehicle vs Traffic vehicle collision -> Triggers Police Pursuit!
            if (!isHelicopter) {
                float dx = world.getShortestDist(tv.x, car.x);
                float maxReach = tv.halfLen + playerR + 6f * dp;
                if (Math.abs(dx) < maxReach) {
                    float dy = world.getShortestDist(tv.y, car.y);
                    if (Math.abs(dy) < maxReach) {
                        float minR = (tv.halfLen * 0.62f + tv.halfWid * 0.45f) + playerR * 0.85f;
                        float dSq = dx * dx + dy * dy;
                        if (dSq < minR * minR) {
                            float dist = (float) Math.sqrt(dSq);
                            float nx = (dist > 0.001f) ? dx / dist : 1f;
                            float ny = (dist > 0.001f) ? dy / dist : 0f;
                            float overlap = minR - dist;

                            // Separate player and bumped traffic vehicle
                            car.x = world.wrapMapCoord(car.x + nx * overlap * 0.72f);
                            car.y = world.wrapMapCoord(car.y + ny * overlap * 0.72f);
                            tv.x = world.wrapMapCoord(tv.x - nx * overlap * 0.28f);
                            tv.y = world.wrapMapCoord(tv.y - ny * overlap * 0.28f);

                            float relSpd = (float) Math.sqrt(car.vx * car.vx + car.vy * car.vy) / dp;
                            float vn = car.vx * nx + car.vy * ny;
                            if (vn < 0f) {
                                car.vx = (car.vx - 1.35f * vn * nx) * 0.72f;
                                car.vy = (car.vy - 1.35f * vn * ny) * 0.72f;
                            }
                            tv.curSpeed *= 0.25f;

                            if (tv.hitCooldown <= 0f && relSpd > 1.2f) {
                                tv.hitCooldown = 1.1f;
                                if (audio != null) {
                                    audio.playBuildingCrash(Math.min(1f, relSpd / 11f));
                                    audio.vibrateCrash(Math.min(1f, relSpd / 11f));
                                }
                                onPlayerHitTraffic(car, world, tv.type);
                            }
                        }
                    }
                }
            }
        }
    }

    // ==================== POLICE PURSUIT & HELICOPTER-STUCK AI ====================

    private void onPlayerHitTraffic(DriveOnCar car, DriveOnWorld world, int hitType) {
        escapeTimer = 0f;
        if (wantedLevel == 0) {
            wantedLevel = 1;
            wantedEscalateCd = 2.8f;
            showBanner("POLICE ALERT! YOU HIT A VEHICLE!", COL_RED_SIREN, 2.8f);
        } else if (wantedEscalateCd <= 0f && wantedLevel < 3) {
            wantedLevel++;
            wantedEscalateCd = 3.5f;
            showBanner("WANTED LEVEL " + wantedLevel + " ★ POLICE REINFORCEMENTS!", COL_RED_SIREN, 2.5f);
        }
        // Hitting an emergency vehicle immediately raises wanted to at least 2 stars
        if ((hitType == TYPE_AMBULANCE || hitType == TYPE_FIRE_TRUCK) && wantedLevel < 2) {
            wantedLevel = 2;
            showBanner("EMERGENCY VEHICLE HIT! ★★ PURSUIT!", COL_RED_SIREN, 2.8f);
        }

        ensurePoliceSquad(car, world);
    }

    private void ensurePoliceSquad(DriveOnCar car, DriveOnWorld world) {
        int targetUnits = (wantedLevel <= 0) ? 0 : Math.min(MAX_POLICE_UNITS, wantedLevel + 1);
        while (policeUnits.size() < targetUnits) {
            int idx = policeUnits.size();
            boolean isSwat = (wantedLevel >= 3 && idx >= 2);
            PoliceUnit u = spawnPoliceInterceptor(car, world, idx, isSwat);
            policeUnits.add(u);
        }
    }

    private PoliceUnit spawnPoliceInterceptor(DriveOnCar car, DriveOnWorld world, int slotIdx, boolean isSwat) {
        // Spawn on a nearby road ~520–780dp away from the player (off-screen entry)
        double ang = car.angle + Math.PI + (slotIdx - 1.5) * 0.95;
        float dist = (560f + rng.nextFloat() * 220f) * dp;
        float sx = world.wrapMapCoord(car.x + (float) Math.cos(ang) * dist);
        float sy = world.wrapMapCoord(car.y + (float) Math.sin(ang) * dist);

        // Snap spawn cleanly to nearest road line so police never spawn inside a building
        float step = world.gridStep;
        float gx = Math.round((sx + world.WORLD_HALF) / step) * step - world.WORLD_HALF;
        float gy = Math.round((sy + world.WORLD_HALF) / step) * step - world.WORLD_HALF;
        if (Math.abs(world.getShortestDist(sx, gx)) < Math.abs(world.getShortestDist(sy, gy))) {
            sx = gx + ((slotIdx % 2 == 0) ? LANE_INNER_DP : -LANE_INNER_DP) * dp;
        } else {
            sy = gy + ((slotIdx % 2 == 0) ? LANE_INNER_DP : -LANE_INNER_DP) * dp;
        }

        float dx = world.getShortestDist(sx, car.x);
        float dy = world.getShortestDist(sy, car.y);
        float heading = (float) Math.atan2(dy, dx);
        return new PoliceUnit(sx, sy, heading, slotIdx, isSwat);
    }

    private int updatePolice(DriveOnCar car, DriveOnWorld world, DriveOnAudio audio, float dt, boolean isHelicopter) {
        if (wantedLevel <= 0 || policeUnits.isEmpty()) {
            allPoliceStuck = false;
            bustProgress = Math.max(0f, bustProgress - dt * 1.2f);
            return 0;
        }

        ensurePoliceSquad(car, world);

        boolean anyClose = false;
        boolean anyWithinVisual = false;
        int stuckCount = 0;

        float playerR = 26f * dp;
        float policeR = 23f * dp;
        float chaseMaxSpd = (11.2f + wantedLevel * 1.45f) * dp;

        for (int i = 0, n = policeUnits.size(); i < n; i++) {
            PoliceUnit u = policeUnits.get(i);
            u.sirenPhase += 0.25f;

            float dxToPlayer = world.getShortestDist(u.x, car.x);
            float dyToPlayer = world.getShortestDist(u.y, car.y);
            float distToPlayer = (float) Math.sqrt(dxToPlayer * dxToPlayer + dyToPlayer * dyToPlayer);

            if (distToPlayer < 1350f * dp) anyWithinVisual = true;

            // --- HELICOPTER MODE: GROUND POLICE GET STUCK! ---
            if (isHelicopter) {
                bustProgress = 0f;
                // Police try to drive closer on the ground, then get completely stuck under/near the chopper or at obstacles!
                boolean blockedByObstacle = isBlockedByWorld(world, u.x + (float) Math.cos(u.angle) * 38f * dp,
                        u.y + (float) Math.sin(u.angle) * 38f * dp, policeR);
                if (distToPlayer < 210f * dp || blockedByObstacle) {
                    u.stuck = true;
                    u.vx *= 0.80f;
                    u.vy *= 0.80f;
                    u.stuckJitter += 0.22f;
                    // Look upward/around helplessly with slight wheel twitch
                    float lookAng = (float) Math.atan2(dyToPlayer, dxToPlayer);
                    u.angle += normalizeAngle(lookAng - u.angle) * 0.06f + (float) Math.sin(u.stuckJitter) * 0.025f;
                    stuckCount++;
                } else {
                    // Drive on ground toward helicopter's shadow until reaching obstacle or under it
                    u.stuck = false;
                    float desiredAng = (float) Math.atan2(dyToPlayer, dxToPlayer);
                    u.angle += normalizeAngle(desiredAng - u.angle) * 0.10f;
                    float spd = chaseMaxSpd * 0.72f;
                    u.vx += ((float) Math.cos(u.angle) * spd - u.vx) * 0.12f;
                    u.vy += ((float) Math.sin(u.angle) * spd - u.vy) * 0.12f;
                    u.x = world.wrapMapCoord(u.x + u.vx);
                    u.y = world.wrapMapCoord(u.y + u.vy);
                    if (resolvePoliceWorldCollision(u, world, policeR)) {
                        u.stuck = true;
                        u.vx = 0f;
                        u.vy = 0f;
                        stuckCount++;
                    }
                }
                continue;
            }

            // --- GROUND MODE: ACTIVE HIGH-SPEED POLICE INTERCEPT ---
            u.stuck = false;

            // Flanking intercept point so police box the player in cleanly
            float flankAngle = car.angle + ((u.slotIdx % 2 == 0) ? 1.25f : -1.25f);
            float flankDist = (distToPlayer > 160f * dp) ? (52f * dp) : (18f * dp);
            float targetX = car.x + car.vx * 8f + (float) Math.cos(flankAngle) * flankDist;
            float targetY = car.y + car.vy * 8f + (float) Math.sin(flankAngle) * flankDist;

            float tx = world.getShortestDist(u.x, targetX);
            float ty = world.getShortestDist(u.y, targetY);
            float desiredAng = (float) Math.atan2(ty, tx);

            // Simple obstacle feeler steering so police smoothly round building corners
            float probeDist = 52f * dp;
            if (isBlockedByWorld(world, u.x + (float) Math.cos(desiredAng) * probeDist, u.y + (float) Math.sin(desiredAng) * probeDist, policeR)) {
                float leftAng = desiredAng - 0.85f;
                float rightAng = desiredAng + 0.85f;
                boolean leftBlocked = isBlockedByWorld(world, u.x + (float) Math.cos(leftAng) * probeDist, u.y + (float) Math.sin(leftAng) * probeDist, policeR);
                desiredAng = leftBlocked ? rightAng : leftAng;
            }

            u.angle += normalizeAngle(desiredAng - u.angle) * 0.14f;
            float targetSpd = u.isSwat ? chaseMaxSpd * 0.94f : chaseMaxSpd;
            if (distToPlayer > 700f * dp) targetSpd *= 1.18f; // rubber-band catch-up when far

            u.vx += ((float) Math.cos(u.angle) * targetSpd - u.vx) * 0.11f;
            u.vy += ((float) Math.sin(u.angle) * targetSpd - u.vy) * 0.11f;

            // Separate from fellow police units
            for (int j = 0; j < n; j++) {
                if (i == j) continue;
                PoliceUnit other = policeUnits.get(j);
                float sx = world.getShortestDist(other.x, u.x);
                float sy = world.getShortestDist(other.y, u.y);
                float dSq = sx * sx + sy * sy;
                float minSep = 54f * dp;
                if (dSq > 0.01f && dSq < minSep * minSep) {
                    float d = (float) Math.sqrt(dSq);
                    u.vx += (sx / d) * 0.45f * dp;
                    u.vy += (sy / d) * 0.45f * dp;
                }
            }

            u.x = world.wrapMapCoord(u.x + u.vx);
            u.y = world.wrapMapCoord(u.y + u.vy);
            resolvePoliceWorldCollision(u, world, policeR);

            // Police vs Player physical ramming & arrest proximity check
            float pdx = world.getShortestDist(u.x, car.x);
            float pdy = world.getShortestDist(u.y, car.y);
            float pdSq = pdx * pdx + pdy * pdy;
            float hitMin = playerR + policeR;
            if (pdSq < hitMin * hitMin) {
                float d = (float) Math.sqrt(pdSq);
                float nx = (d > 0.001f) ? pdx / d : 1f;
                float ny = (d > 0.001f) ? pdy / d : 0f;
                float overlap = hitMin - d;
                car.x = world.wrapMapCoord(car.x + nx * overlap * 0.55f);
                car.y = world.wrapMapCoord(car.y + ny * overlap * 0.55f);
                u.x = world.wrapMapCoord(u.x - nx * overlap * 0.45f);
                u.y = world.wrapMapCoord(u.y - ny * overlap * 0.45f);
                // Police box-in slows the player down
                car.vx *= 0.88f;
                car.vy *= 0.88f;
                u.vx *= 0.65f;
                u.vy *= 0.65f;
                if (u.ramSoundCd <= 0f && audio != null) {
                    u.ramSoundCd = 0.7f;
                    audio.playBuildingCrash(0.55f);
                    audio.vibrateCrash(0.55f);
                }
            }
            if (u.ramSoundCd > 0f) u.ramSoundCd = Math.max(0f, u.ramSoundCd - dt);
            if (pdSq < (86f * dp) * (86f * dp)) anyClose = true;
        }

        allPoliceStuck = isHelicopter && (stuckCount > 0 || !policeUnits.isEmpty());

        // Check Busting / Arrest timer (only possible when NOT in Helicopter!)
        if (!isHelicopter && anyClose && car.speedKmh < 30f) {
            bustProgress += dt * 0.62f;
            if (bustProgress >= 1.0f) {
                // CAUGHT BY POLICE!
                bustProgress = 0f;
                wantedLevel = 0;
                allPoliceStuck = false;
                policeUnits.clear();
                car.vx *= 0.1f;
                car.vy *= 0.1f;
                car.forwardSpeed = 0f;
                showBanner("BUSTED BY POLICE! FINE -50 PTS", COL_RED_SIREN, 3.4f);
                if (audio != null) {
                    audio.playCarHorn(DriveOnCar.MODEL_HEAVY_TRUCK);
                    audio.vibrateCrash(1.0f);
                }
                return -50;
            }
        } else {
            bustProgress = Math.max(0f, bustProgress - dt * 0.75f);
        }

        // Escape cooldown if player gets far away (especially flying off in Helicopter)
        if (!anyWithinVisual) {
            escapeTimer += dt;
            if (escapeTimer >= (isHelicopter ? 6.5f : 9.0f)) {
                wantedLevel = 0;
                allPoliceStuck = false;
                bustProgress = 0f;
                policeUnits.clear();
                showBanner("POLICE EVADED!", 0xFF22C55E, 2.4f);
            }
        } else {
            escapeTimer = Math.max(0f, escapeTimer - dt * 0.5f);
        }

        return 0;
    }

    private void showBanner(String msg, int color, float seconds) {
        this.bannerText = msg;
        this.bannerColor = color;
        this.bannerTimer = seconds;
    }

    // ==================== RENDERING: TRAFFIC, POLICE, MINIMAP & HUD ====================

    /**
     * Renders all visible road traffic vehicles and pursuing/stuck police interceptors in world space.
     */
    public void drawVehiclesAndPolice(Canvas canvas, Paint paint, Paint strokePaint, DriveOnWorld world,
                                      float camX, float camY, float viewW, float viewH, float starPhase) {
        float cullPad = 90f * dp;

        // 1. Draw Road Traffic (16 distinct vehicle types)
        for (int i = 0, n = traffic.size(); i < n; i++) {
            TrafficVehicle tv = traffic.get(i);
            float dx = world.getShortestDist(camX, tv.x);
            if (Math.abs(dx) > viewW + cullPad) continue;
            float dy = world.getShortestDist(camY, tv.y);
            if (Math.abs(dy) > viewH + cullPad) continue;

            canvas.save();
            canvas.translate(camX + dx, camY + dy);
            canvas.rotate((float) Math.toDegrees(tv.angle));
            drawTrafficVehicle(canvas, paint, strokePaint, tv, starPhase);
            canvas.restore();
        }

        // 2. Draw Police Units + Siren Waves + "STUCK!" Indicator When Airborne
        for (int i = 0, n = policeUnits.size(); i < n; i++) {
            PoliceUnit u = policeUnits.get(i);
            float dx = world.getShortestDist(camX, u.x);
            if (Math.abs(dx) > viewW + cullPad) continue;
            float dy = world.getShortestDist(camY, u.y);
            if (Math.abs(dy) > viewH + cullPad) continue;

            float wx = camX + dx, wy = camY + dy;

            // Pulsing red/blue siren shockwave ring on the ground
            float waveP = (u.sirenPhase * 0.14f) % 1.0f;
            boolean redFlash = ((int) u.sirenPhase) % 2 == 0;
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(2.4f * dp);
            strokePaint.setColor(Color.argb(Math.max(0, (int) ((1f - waveP) * 185f)),
                    redFlash ? 239 : 56, redFlash ? 68 : 189, redFlash ? 68 : 248));
            canvas.drawCircle(wx, wy, (22f + waveP * 38f) * dp, strokePaint);

            canvas.save();
            canvas.translate(wx, wy);
            canvas.rotate((float) Math.toDegrees(u.angle));
            drawPoliceUnitBody(canvas, paint, strokePaint, u, redFlash);
            canvas.restore();

            // Floating "STUCK!" badge over stuck ground police when player is in Helicopter
            if (u.stuck) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xDD0F172A);
                tempRect.set(wx - 24f * dp, wy - 36f * dp, wx + 24f * dp, wy - 20f * dp);
                canvas.drawRoundRect(tempRect, 6f * dp, 6f * dp, paint);
                strokePaint.setColor(0xFFFACC15);
                strokePaint.setStrokeWidth(1.5f * dp);
                canvas.drawRoundRect(tempRect, 6f * dp, 6f * dp, strokePaint);
                paint.setColor(0xFFFACC15);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(8.5f * dp);
                canvas.drawText("STUCK!", wx, wy - 25f * dp, paint);
            }
        }
    }

    /**
     * Draws nearby traffic dots and flashing red/blue police blips inside the rotated minimap canvas.
     */
    public void drawOnMinimap(Canvas canvas, Paint paint, DriveOnCar car, DriveOnWorld world,
                              float scale, float rSpan, float starPhase) {
        paint.setStyle(Paint.Style.FILL);

        // Subtle warm-amber dots for road traffic (dense clusters visibly show around Cricket Stadium & Hospital!)
        paint.setColor(0xBBFDE68A);
        float tDotR = 1.15f * dp;
        for (int i = 0, n = traffic.size(); i < n; i++) {
            TrafficVehicle tv = traffic.get(i);
            float dx = world.getShortestDist(car.x, tv.x) * scale;
            if (Math.abs(dx) > rSpan) continue;
            float dy = world.getShortestDist(car.y, tv.y) * scale;
            if (Math.abs(dy) > rSpan) continue;
            canvas.drawCircle(dx, dy, tDotR, paint);
        }

        // Flashing Red/Blue Police Dots on Minimap
        boolean redFlash = ((int) (starPhase * 8f)) % 2 == 0;
        float pDotR = 2.6f * dp;
        for (int i = 0, n = policeUnits.size(); i < n; i++) {
            PoliceUnit u = policeUnits.get(i);
            float dx = world.getShortestDist(car.x, u.x) * scale;
            if (Math.abs(dx) > rSpan) continue;
            float dy = world.getShortestDist(car.y, u.y) * scale;
            if (Math.abs(dy) > rSpan) continue;
            paint.setColor(redFlash ? COL_RED_SIREN : COL_BLUE_SIREN);
            canvas.drawCircle(dx, dy, pDotR, paint);
        }
    }

    /**
     * Draws Wanted Stars, "POLICE STUCK! (AIRBORNE)" indicator, Busting gauge, and alert banners on screen HUD.
     */
    public void drawPoliceHud(Canvas canvas, Paint paint, Paint strokePaint, Paint textPaint,
                              float screenW, float screenH, int safeLeft, int safeRight, float starPhase) {
        float cx = screenW * 0.5f;
        // Start cleanly below the top-center Pause & Score pill (~12dp margin + ~54dp pill height)
        float cursorY = 74f * dp;

        // 1. Wanted Stars & Pursuit Status Pill
        if (wantedLevel > 0) {
            boolean redFlash = ((int) (starPhase * 10f)) % 2 == 0;
            float pillW = allPoliceStuck ? 228f * dp : 164f * dp;
            float pillH = 30f * dp;

            tempRect.set(cx - pillW * 0.5f, cursorY, cx + pillW * 0.5f, cursorY + pillH);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(COL_HUD_DARK);
            canvas.drawRoundRect(tempRect, 15f * dp, 15f * dp, paint);

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(2.0f * dp);
            strokePaint.setColor(allPoliceStuck ? COL_GOLD_STAR : (redFlash ? COL_RED_SIREN : COL_BLUE_SIREN));
            canvas.drawRoundRect(tempRect, 15f * dp, 15f * dp, strokePaint);

            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(12.0f * dp);
            String stars = (wantedLevel == 1) ? "★☆☆" : (wantedLevel == 2 ? "★★☆" : "★★★");
            if (allPoliceStuck) {
                textPaint.setColor(COL_GOLD_STAR);
                canvas.drawText(stars + "  POLICE STUCK! (AIR)", cx, cursorY + 19.5f * dp, textPaint);
            } else {
                textPaint.setColor(redFlash ? COL_RED_SIREN : COL_BLUE_SIREN);
                canvas.drawText(stars + "  POLICE CHASE", cx, cursorY + 19.5f * dp, textPaint);
            }
            cursorY += pillH + 8f * dp;
        }

        // 2. Busting Progress Meter (appears when police are actively pinning you down on ground)
        if (bustProgress > 0.03f) {
            float barW = 190f * dp, barH = 15f * dp;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xDD0F172A);
            tempRect.set(cx - barW * 0.5f, cursorY, cx + barW * 0.5f, cursorY + barH);
            canvas.drawRoundRect(tempRect, 7.5f * dp, 7.5f * dp, paint);

            paint.setColor(COL_RED_SIREN);
            tempRect.set(cx - barW * 0.5f + 2f * dp, cursorY + 2f * dp,
                    cx - barW * 0.5f + 2f * dp + (barW - 4f * dp) * Math.min(1f, bustProgress), cursorY + barH - 2f * dp);
            canvas.drawRoundRect(tempRect, 5.5f * dp, 5.5f * dp, paint);

            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(9.5f * dp);
            textPaint.setColor(Color.WHITE);
            canvas.drawText("BUSTING...", cx, cursorY + 11f * dp, textPaint);
            cursorY += barH + 8f * dp;
        }

        // 3. Transient Alert / Busted Toast Banner
        if (bannerTimer > 0f && bannerText.length() > 0) {
            float alphaFrac = Math.min(1f, bannerTimer * 1.4f);
            int alpha = (int) (alphaFrac * 235f);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(12.0f * dp);
            float bw = Math.max(220f * dp, textPaint.measureText(bannerText) + 34f * dp);
            float bh = 32f * dp;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(alpha, 15, 23, 42));
            tempRect.set(cx - bw * 0.5f, cursorY, cx + bw * 0.5f, cursorY + bh);
            canvas.drawRoundRect(tempRect, 12f * dp, 12f * dp, paint);

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(2f * dp);
            strokePaint.setColor((alpha << 24) | (bannerColor & 0x00FFFFFF));
            canvas.drawRoundRect(tempRect, 12f * dp, 12f * dp, strokePaint);

            textPaint.setColor((alpha << 24) | 0x00FFFFFF);
            canvas.drawText(bannerText, cx, cursorY + 20.5f * dp, textPaint);
        }
    }

    // ==================== DETAILED 2.5D VEHICLE RENDERERS (16 TYPES + POLICE) ====================

    private void drawTrafficVehicle(Canvas canvas, Paint paint, Paint strokePaint, TrafficVehicle tv, float starPhase) {
        float hl = tv.halfLen, hw = tv.halfWid;
        paint.setStyle(Paint.Style.FILL);

        // Night headlight cones for realism
        if (!isSunnyDay) {
            paint.setColor(COL_BEAM_NIGHT);
            tempPath.reset();
            tempPath.moveTo(hl, -hw * 0.65f);
            tempPath.lineTo(hl + 58f * dp, -hw * 2.2f);
            tempPath.lineTo(hl + 58f * dp, hw * 2.2f);
            tempPath.lineTo(hl, hw * 0.65f);
            tempPath.close();
            canvas.drawPath(tempPath, paint);
        }

        // Ground drop shadow
        paint.setColor(COL_SHADOW_48);
        tempRect.set(-hl + 3f * dp, -hw + 4f * dp, hl + 3f * dp, hw + 4f * dp);
        canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);

        switch (tv.type) {
            case TYPE_SCOOTER_BIKE:
                // Two-Wheeler Scooter / Commuter Bike with handlebars & helmeted rider
                paint.setColor(COL_TIRE);
                tempRect.set(-hl, -2.5f * dp, -hl + 7f * dp, 2.5f * dp); canvas.drawRoundRect(tempRect, 1.5f * dp, 1.5f * dp, paint);
                tempRect.set(hl - 7f * dp, -2.5f * dp, hl, 2.5f * dp); canvas.drawRoundRect(tempRect, 1.5f * dp, 1.5f * dp, paint);
                paint.setColor(tv.bodyColor);
                tempRect.set(-hl + 3f * dp, -hw * 0.72f, hl - 3f * dp, hw * 0.72f); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint);
                paint.setColor(0xFF475569); canvas.drawRect(hl - 7f * dp, -hw * 1.1f, hl - 5f * dp, hw * 1.1f, paint);
                paint.setColor(0xFF1F2937); canvas.drawCircle(-2f * dp, 0f, 4.2f * dp, paint); // rider shoulders
                paint.setColor(tv.accentColor); canvas.drawCircle(-1f * dp, 0f, 3.0f * dp, paint); // helmet
                paint.setColor(COL_HEADLIGHT); canvas.drawCircle(hl - 1.5f * dp, 0f, 1.8f * dp, paint);
                return;

            case TYPE_AUTO_RICKSHAW:
                // Iconic Yellow-Top & Dark-Green Three-Wheeler Auto Rickshaw
                paint.setColor(COL_TIRE);
                canvas.drawRect(-hl + 2f * dp, -hw - 1f * dp, -hl + 8f * dp, hw + 1f * dp, paint);
                paint.setColor(0xFF15803D); // green lower chassis
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 6f * dp, 6f * dp, paint);
                paint.setColor(0xFFFACC15); // yellow canopy top
                tempRect.set(-hl + 1.5f * dp, -hw + 1.5f * dp, hl * 0.35f, hw - 1.5f * dp); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint);
                paint.setColor(COL_GLASS);
                tempRect.set(hl * 0.30f, -hw * 0.72f, hl * 0.72f, hw * 0.72f); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
                paint.setColor(COL_HEADLIGHT); canvas.drawCircle(hl - 1f * dp, 0f, 2.2f * dp, paint);
                drawTailLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_CITY_BUS:
                // Long Blue/White City Transit Bus with twin roof AC units & skylights
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(0xFF0284C7);
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 6f * dp, 6f * dp, paint);
                paint.setColor(0xFFF8FAFC);
                tempRect.set(-hl + 3f * dp, -hw + 2.5f * dp, hl - 6f * dp, hw - 2.5f * dp); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint);
                paint.setColor(COL_GLASS);
                tempRect.set(hl - 8f * dp, -hw + 2f * dp, hl - 1.5f * dp, hw - 2f * dp); canvas.drawRoundRect(tempRect, 2.5f * dp, 2.5f * dp, paint);
                paint.setColor(0xFFCBD5E1);
                canvas.drawRect(-hl * 0.55f, -hw * 0.55f, -hl * 0.15f, hw * 0.55f, paint);
                canvas.drawRect(hl * 0.10f, -hw * 0.55f, hl * 0.45f, hw * 0.55f, paint);
                paint.setColor(0xFF475569);
                canvas.drawCircle(-hl * 0.35f, 0f, 3.2f * dp, paint);
                canvas.drawCircle(hl * 0.27f, 0f, 3.2f * dp, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_SCHOOL_BUS:
                // Long Yellow School Bus with black stripes & emergency roof hatches
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(0xFFF59E0B);
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);
                paint.setColor(0xFF1E293B);
                canvas.drawRect(-hl + 4f * dp, -hw + 1.5f * dp, hl - 8f * dp, -hw + 3.2f * dp, paint);
                canvas.drawRect(-hl + 4f * dp, hw - 3.2f * dp, hl - 8f * dp, hw - 1.5f * dp, paint);
                tempRect.set(hl - 9f * dp, -hw + 2.5f * dp, hl - 3f * dp, hw - 2.5f * dp); canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
                paint.setColor(0xFFFDE68A);
                canvas.drawRect(-hl * 0.45f, -5f * dp, -hl * 0.20f, 5f * dp, paint);
                canvas.drawRect(hl * 0.08f, -5f * dp, hl * 0.32f, 5f * dp, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_AMBULANCE:
                // White Emergency Ambulance with Red Cross & Flashing Red/Blue Strobe
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(0xFFF8FAFC);
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);
                paint.setColor(0xFFDC2626);
                canvas.drawRect(-hl + 2f * dp, -hw + 1f * dp, hl * 0.35f, -hw + 3f * dp, paint);
                canvas.drawRect(-hl + 2f * dp, hw - 3f * dp, hl * 0.35f, hw - 1f * dp, paint);
                // Red Cross on ambulance roof
                canvas.drawRect(-hl * 0.42f, -3f * dp, -hl * 0.08f, 3f * dp, paint);
                canvas.drawRect(-hl * 0.30f, -7.5f * dp, -hl * 0.20f, 7.5f * dp, paint);
                paint.setColor(COL_GLASS);
                tempRect.set(hl * 0.38f, -hw * 0.80f, hl * 0.78f, hw * 0.80f); canvas.drawRoundRect(tempRect, 2.5f * dp, 2.5f * dp, paint);
                boolean ambFlash = ((int) (starPhase * 10f)) % 2 == 0;
                paint.setColor(ambFlash ? COL_RED_SIREN : COL_BLUE_SIREN);
                canvas.drawRect(hl * 0.22f, -hw * 0.65f, hl * 0.34f, 0f, paint);
                paint.setColor(ambFlash ? COL_BLUE_SIREN : COL_RED_SIREN);
                canvas.drawRect(hl * 0.22f, 0f, hl * 0.34f, hw * 0.65f, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_FIRE_TRUCK:
                // Crimson Fire Engine with Silver Extendable Ladder & Flashing Beacons
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(0xFFDC2626);
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);
                paint.setColor(Color.WHITE);
                canvas.drawRect(hl * 0.45f, -hw, hl * 0.56f, hw, paint);
                paint.setColor(COL_GLASS);
                canvas.drawRect(hl * 0.68f, -hw * 0.82f, hl * 0.90f, hw * 0.82f, paint);
                // Silver extendable roof ladder
                paint.setColor(0xFFE2E8F0);
                canvas.drawRect(-hl + 3f * dp, -4.5f * dp, hl * 0.38f, -2.5f * dp, paint);
                canvas.drawRect(-hl + 3f * dp, 2.5f * dp, hl * 0.38f, 4.5f * dp, paint);
                for (float lx = -hl + 7f * dp; lx < hl * 0.34f; lx += 6.5f * dp) {
                    canvas.drawRect(lx, -3f * dp, lx + 1.8f * dp, 3f * dp, paint);
                }
                boolean fireFlash = ((int) (starPhase * 12f)) % 2 == 0;
                paint.setColor(fireFlash ? 0xFFFF1744 : 0xFFFEF08A);
                canvas.drawCircle(hl * 0.58f, -hw * 0.62f, 2.6f * dp, paint);
                canvas.drawCircle(hl * 0.58f, hw * 0.62f, 2.6f * dp, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_DUMP_TRUCK:
                // Heavy Yellow/Orange Construction Dump Truck with Gravel Bed
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(0xFF475569); // steel dump bed
                tempRect.set(-hl, -hw, hl * 0.25f, hw); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
                paint.setColor(0xFF78716C); // gravel pile
                tempRect.set(-hl + 3f * dp, -hw + 3f * dp, hl * 0.18f, hw - 3f * dp); canvas.drawOval(tempRect, paint);
                paint.setColor(0xFFA8A29E);
                canvas.drawCircle(-hl * 0.42f, -2f * dp, 4.5f * dp, paint);
                canvas.drawCircle(-hl * 0.22f, 2f * dp, 4.0f * dp, paint);
                paint.setColor(0xFFF59E0B); // yellow cab
                tempRect.set(hl * 0.30f, -hw * 0.88f, hl, hw * 0.88f); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint);
                paint.setColor(COL_GLASS);
                canvas.drawRect(hl * 0.64f, -hw * 0.72f, hl * 0.88f, hw * 0.72f, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_CEMENT_MIXER:
                // Cement Mixer Truck with Rotating Striped Concrete Drum
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(0xFF334155); canvas.drawRect(-hl + 2f * dp, -hw * 0.82f, hl * 0.32f, hw * 0.82f, paint);
                paint.setColor(0xFFF8FAFC);
                tempRect.set(-hl + 1f * dp, -hw * 0.88f, hl * 0.24f, hw * 0.88f); canvas.drawOval(tempRect, paint);
                // Animated rotating blue mixer stripes
                paint.setColor(0xFF0284C7);
                float stripeOff = (float) Math.sin(tv.animPhase) * (hw * 0.45f);
                canvas.drawRect(-hl * 0.62f, stripeOff - 3f * dp, -hl * 0.32f, stripeOff + 3f * dp, paint);
                canvas.drawRect(-hl * 0.18f, -stripeOff - 3f * dp, hl * 0.08f, -stripeOff + 3f * dp, paint);
                paint.setColor(0xFF0284C7); // cab
                tempRect.set(hl * 0.34f, -hw * 0.86f, hl, hw * 0.86f); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint);
                paint.setColor(COL_GLASS); canvas.drawRect(hl * 0.66f, -hw * 0.70f, hl * 0.88f, hw * 0.70f, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_SEMI_TRAILER:
                // Long 18-Wheeler Articulated Container Semi-Truck
                paint.setColor(COL_TIRE);
                canvas.drawRect(-hl + 6f * dp, -hw - 1.5f * dp, -hl + 18f * dp, hw + 1.5f * dp, paint);
                canvas.drawRect(hl * 0.28f, -hw - 1.5f * dp, hl * 0.42f, hw + 1.5f * dp, paint);
                canvas.drawRect(hl * 0.72f, -hw - 1.5f * dp, hl * 0.86f, hw + 1.5f * dp, paint);
                // Long ribbed shipping container trailer
                paint.setColor(tv.bodyColor);
                tempRect.set(-hl, -hw, hl * 0.44f, hw); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
                strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0x33000000); strokePaint.setStrokeWidth(1.2f * dp);
                for (float rx = -hl + 8f * dp; rx < hl * 0.40f; rx += 9f * dp) canvas.drawLine(rx, -hw + 2f * dp, rx, hw - 2f * dp, strokePaint);
                // Tractor cab
                paint.setColor(tv.accentColor);
                tempRect.set(hl * 0.50f, -hw * 0.86f, hl, hw * 0.86f); canvas.drawRoundRect(tempRect, 4.5f * dp, 4.5f * dp, paint);
                paint.setColor(COL_GLASS); canvas.drawRect(hl * 0.74f, -hw * 0.70f, hl * 0.90f, hw * 0.70f, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_PICKUP:
                // Pickup Truck with Open Cargo Bed & Wooden Crates
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(tv.bodyColor);
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);
                paint.setColor(0xFF1E293B); // dark truck bed
                canvas.drawRect(-hl + 2.5f * dp, -hw + 2.5f * dp, -hl * 0.05f, hw - 2.5f * dp, paint);
                paint.setColor(0xFFB45309); // cargo crate
                canvas.drawRect(-hl + 5f * dp, -hw * 0.55f, -hl * 0.35f, hw * 0.55f, paint);
                paint.setColor(COL_GLASS);
                tempRect.set(hl * 0.20f, -hw * 0.78f, hl * 0.56f, hw * 0.78f); canvas.drawRoundRect(tempRect, 2.5f * dp, 2.5f * dp, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_DELIVERY_VAN:
                // Commercial White Cargo Van with Side Accent Stripe
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(0xFFF8FAFC);
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 6f * dp, 6f * dp, paint);
                paint.setColor(tv.accentColor);
                canvas.drawRect(-hl + 3f * dp, -3.5f * dp, hl * 0.35f, 3.5f * dp, paint);
                paint.setColor(COL_GLASS);
                tempRect.set(hl * 0.45f, -hw * 0.80f, hl * 0.82f, hw * 0.80f); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_TAXI:
                // Yellow City Taxi Cab with Checkered Stripe & Glowing Roof Sign
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(0xFFFACC15);
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 7f * dp, 7f * dp, paint);
                paint.setColor(COL_GLASS);
                tempRect.set(-hl * 0.44f, -hw * 0.80f, hl * 0.44f, hw * 0.80f); canvas.drawRoundRect(tempRect, 4.5f * dp, 4.5f * dp, paint);
                paint.setColor(0xFFEAB308);
                tempRect.set(-hl * 0.24f, -hw * 0.68f, hl * 0.18f, hw * 0.68f); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
                // Taxi roof beacon sign
                paint.setColor(0xFF111827); canvas.drawRect(-2.5f * dp, -5.5f * dp, 2.5f * dp, 5.5f * dp, paint);
                paint.setColor(0xFFFEF08A); canvas.drawRect(-1.5f * dp, -4f * dp, 1.5f * dp, 4f * dp, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_SPORTS_COUPE:
                // Sleek Racing-Stripe Sports Coupe with Rear Carbon Wing
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(tv.bodyColor);
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 8f * dp, 8f * dp, paint);
                paint.setColor(Color.WHITE);
                canvas.drawRect(-hl + 2f * dp, -2.6f * dp, hl - 2f * dp, -0.6f * dp, paint);
                canvas.drawRect(-hl + 2f * dp, 0.6f * dp, hl - 2f * dp, 2.6f * dp, paint);
                paint.setColor(COL_GLASS);
                tempRect.set(-hl * 0.38f, -hw * 0.78f, hl * 0.36f, hw * 0.78f); canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);
                paint.setColor(0xFF0F172A); // rear spoiler wing
                canvas.drawRect(-hl + 1f * dp, -hw * 0.92f, -hl + 4.5f * dp, hw * 0.92f, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_SUV:
                // 4x4 Family SUV with Roof Rails & Sunroof
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(tv.bodyColor);
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 6.5f * dp, 6.5f * dp, paint);
                paint.setColor(COL_GLASS);
                tempRect.set(-hl * 0.68f, -hw * 0.80f, hl * 0.52f, hw * 0.80f); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint);
                paint.setColor(tv.bodyColor);
                tempRect.set(-hl * 0.52f, -hw * 0.68f, hl * 0.24f, hw * 0.68f); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
                paint.setColor(0xFF0F172A); canvas.drawRect(-hl * 0.22f, -hw * 0.44f, hl * 0.12f, hw * 0.44f, paint); // sunroof
                paint.setColor(0xFFCBD5E1); // twin roof rails
                canvas.drawRect(-hl * 0.50f, -hw * 0.62f, hl * 0.22f, -hw * 0.50f, paint);
                canvas.drawRect(-hl * 0.50f, hw * 0.50f, hl * 0.22f, hw * 0.62f, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            case TYPE_HATCHBACK:
                // Compact Urban Hatchback
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(tv.bodyColor);
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 8f * dp, 8f * dp, paint);
                paint.setColor(COL_GLASS);
                tempRect.set(-hl * 0.60f, -hw * 0.80f, hl * 0.46f, hw * 0.80f); canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);
                paint.setColor(tv.accentColor);
                tempRect.set(-hl * 0.42f, -hw * 0.65f, hl * 0.16f, hw * 0.65f); canvas.drawRoundRect(tempRect, 3.5f * dp, 3.5f * dp, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;

            default: // TYPE_SEDAN
                drawFourWheels(canvas, paint, hl, hw);
                paint.setColor(tv.bodyColor);
                tempRect.set(-hl, -hw, hl, hw); canvas.drawRoundRect(tempRect, 7.5f * dp, 7.5f * dp, paint);
                paint.setColor(COL_GLASS);
                tempRect.set(-hl * 0.46f, -hw * 0.80f, hl * 0.46f, hw * 0.80f); canvas.drawRoundRect(tempRect, 4.5f * dp, 4.5f * dp, paint);
                paint.setColor(tv.accentColor);
                tempRect.set(-hl * 0.24f, -hw * 0.66f, hl * 0.18f, hw * 0.66f); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
                paint.setColor(COL_GLASS_SHINE);
                canvas.drawRect(hl * 0.22f, -hw * 0.64f, hl * 0.38f, hw * 0.64f, paint);
                drawFrontAndRearLights(canvas, paint, hl, hw, tv.braking);
                return;
        }
    }

    private void drawPoliceUnitBody(Canvas canvas, Paint paint, Paint strokePaint, PoliceUnit u, boolean redFlash) {
        float hl = u.isSwat ? 30f * dp : 26f * dp;
        float hw = u.isSwat ? 15.5f * dp : 13.5f * dp;
        paint.setStyle(Paint.Style.FILL);

        // Headlight beams
        paint.setColor(0x36FEF08A);
        tempPath.reset();
        tempPath.moveTo(hl, -hw * 0.65f);
        tempPath.lineTo(hl + 85f * dp, -hw * 2.5f);
        tempPath.lineTo(hl + 85f * dp, hw * 2.5f);
        tempPath.lineTo(hl, hw * 0.65f);
        tempPath.close();
        canvas.drawPath(tempPath, paint);

        // Shadow & wheels
        paint.setColor(0x58000000);
        tempRect.set(-hl + 3.5f * dp, -hw + 4.5f * dp, hl + 3.5f * dp, hw + 4.5f * dp);
        canvas.drawRoundRect(tempRect, 6f * dp, 6f * dp, paint);
        drawFourWheels(canvas, paint, hl, hw);

        // Black & White Police Interceptor / Dark Navy SWAT SUV body
        paint.setColor(u.isSwat ? 0xFF0F172A : 0xFF111827);
        tempRect.set(-hl, -hw, hl, hw);
        canvas.drawRoundRect(tempRect, 7f * dp, 7f * dp, paint);

        // Crisp white doors / center roof panel
        paint.setColor(u.isSwat ? 0xFF1E3A8A : 0xFFF8FAFC);
        canvas.drawRect(-hl * 0.36f, -hw + 0.5f * dp, hl * 0.34f, hw - 0.5f * dp, paint);

        // Windshield & rear glass
        paint.setColor(0xFF1E293B);
        tempRect.set(-hl * 0.50f, -hw * 0.80f, hl * 0.50f, hw * 0.80f);
        canvas.drawRoundRect(tempRect, 4.5f * dp, 4.5f * dp, paint);
        paint.setColor(u.isSwat ? 0xFF1E293B : 0xFFF8FAFC);
        tempRect.set(-hl * 0.26f, -hw * 0.68f, hl * 0.22f, hw * 0.68f);
        canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);

        // Front steel push-bumper bar
        paint.setColor(0xFF94A3B8);
        canvas.drawRect(hl - 1f * dp, -hw * 0.72f, hl + 2.5f * dp, hw * 0.72f, paint);

        // Bright Flashing Red & Blue Roof Lightbar + Glow Halos
        paint.setColor(redFlash ? 0x66EF4444 : 0x6638BDF8);
        canvas.drawCircle(0f, -hw * 0.45f, 12f * dp, paint);
        paint.setColor(redFlash ? 0x6638BDF8 : 0x66EF4444);
        canvas.drawCircle(0f, hw * 0.45f, 12f * dp, paint);

        paint.setColor(redFlash ? COL_RED_SIREN : COL_BLUE_SIREN);
        canvas.drawRect(-2.4f * dp, -hw * 0.72f, 2.4f * dp, 0f, paint);
        paint.setColor(redFlash ? COL_BLUE_SIREN : COL_RED_SIREN);
        canvas.drawRect(-2.4f * dp, 0f, 2.4f * dp, hw * 0.72f, paint);

        drawFrontAndRearLights(canvas, paint, hl, hw, u.stuck);
    }

    private void drawFourWheels(Canvas canvas, Paint paint, float hl, float hw) {
        paint.setColor(COL_TIRE);
        float wl = 7.5f * dp, ww = 3.2f * dp;
        canvas.drawRect(-hl * 0.64f - wl * 0.5f, -hw - 1.2f * dp, -hl * 0.64f + wl * 0.5f, -hw + ww - 1.2f * dp, paint);
        canvas.drawRect(-hl * 0.64f - wl * 0.5f, hw - ww + 1.2f * dp, -hl * 0.64f + wl * 0.5f, hw + 1.2f * dp, paint);
        canvas.drawRect(hl * 0.58f - wl * 0.5f, -hw - 1.2f * dp, hl * 0.58f + wl * 0.5f, -hw + ww - 1.2f * dp, paint);
        canvas.drawRect(hl * 0.58f - wl * 0.5f, hw - ww + 1.2f * dp, hl * 0.58f + wl * 0.5f, hw + 1.2f * dp, paint);
    }

    private void drawFrontAndRearLights(Canvas canvas, Paint paint, float hl, float hw, boolean braking) {
        paint.setColor(COL_HEADLIGHT);
        canvas.drawRect(hl - 2.2f * dp, -hw * 0.78f, hl + 0.5f * dp, -hw * 0.42f, paint);
        canvas.drawRect(hl - 2.2f * dp, hw * 0.42f, hl + 0.5f * dp, hw * 0.78f, paint);
        drawTailLights(canvas, paint, hl, hw, braking);
    }

    private void drawTailLights(Canvas canvas, Paint paint, float hl, float hw, boolean braking) {
        paint.setColor(braking ? COL_BRAKE_ON : COL_BRAKE_DIM);
        canvas.drawRect(-hl - 0.5f * dp, -hw * 0.78f, -hl + 2.0f * dp, -hw * 0.42f, paint);
        canvas.drawRect(-hl - 0.5f * dp, hw * 0.42f, -hl + 2.0f * dp, hw * 0.78f, paint);
    }

    // ==================== SPAWNING, LANE MATH & COLLISION HELPERS ====================

    private TrafficVehicle spawnVehicleNearHotspot(DriveOnWorld world, Hotspot hs) {
        float step = world.gridStep;
        // Find the grid road lines framing this hotspot block
        int blockIx = Math.max(0, Math.min(DriveOnWorld.GRID_COUNT - 1, (int) Math.floor((hs.x + world.WORLD_HALF) / step)));
        int blockIy = Math.max(0, Math.min(DriveOnWorld.GRID_COUNT - 1, (int) Math.floor((hs.y + world.WORLD_HALF) / step)));

        int edge = rng.nextInt(4); // 0=top road, 1=bottom road, 2=left road, 3=right road
        float along = (0.12f + rng.nextFloat() * 0.76f) * step;
        int dir;
        float x, y;
        boolean fastLane = rng.nextBoolean();
        float laneOff = (fastLane ? LANE_INNER_DP : LANE_OUTER_DP) * dp;

        if (edge == 0 || edge == 1) {
            float gy = world.wrapMapCoord(-world.WORLD_HALF + (blockIy + (edge == 1 ? 1 : 0)) * step);
            float gxStart = -world.WORLD_HALF + blockIx * step;
            dir = rng.nextBoolean() ? 0 : 2;
            x = world.wrapMapCoord(gxStart + along);
            y = world.wrapMapCoord(gy + (dir == 0 ? laneOff : -laneOff));
        } else {
            float gx = world.wrapMapCoord(-world.WORLD_HALF + (blockIx + (edge == 3 ? 1 : 0)) * step);
            float gyStart = -world.WORLD_HALF + blockIy * step;
            dir = rng.nextBoolean() ? 1 : 3;
            x = world.wrapMapCoord(gx + (dir == 1 ? -laneOff : laneOff));
            y = world.wrapMapCoord(gyStart + along);
        }

        if (isInsideMegaZone(world, x, y)) return null;
        int type = pickHotspotVehicleType(hs.type);
        TrafficVehicle tv = createVehicle(x, y, dir, fastLane, type);
        tv.homeHotspot = hs;
        return tv;
    }

    private int pickHotspotVehicleType(DriveOnWorld.ZoneType zone) {
        int r = rng.nextInt(100);
        if (zone == DriveOnWorld.ZoneType.HOSPITAL) {
            if (r < 28) return TYPE_AMBULANCE;
            if (r < 42) return TYPE_TAXI;
            if (r < 54) return TYPE_AUTO_RICKSHAW;
            if (r < 68) return TYPE_SEDAN;
            if (r < 80) return TYPE_SUV;
            if (r < 90) return TYPE_HATCHBACK;
            return TYPE_DELIVERY_VAN;
        } else if (zone == DriveOnWorld.ZoneType.CRICKET_STADIUM || zone == DriveOnWorld.ZoneType.FOOTBALL_STADIUM) {
            if (r < 18) return TYPE_CITY_BUS;
            if (r < 34) return TYPE_TAXI;
            if (r < 48) return TYPE_AUTO_RICKSHAW;
            if (r < 62) return TYPE_SEDAN;
            if (r < 74) return TYPE_SUV;
            if (r < 84) return TYPE_SPORTS_COUPE;
            if (r < 92) return TYPE_SCOOTER_BIKE;
            return TYPE_HATCHBACK;
        } else if (zone == DriveOnWorld.ZoneType.CONSTRUCTION) {
            if (r < 32) return TYPE_DUMP_TRUCK;
            if (r < 58) return TYPE_CEMENT_MIXER;
            if (r < 76) return TYPE_PICKUP;
            if (r < 90) return TYPE_SEMI_TRAILER;
            return TYPE_DELIVERY_VAN;
        } else if (zone == DriveOnWorld.ZoneType.AIRPORT) {
            if (r < 26) return TYPE_TAXI;
            if (r < 48) return TYPE_CITY_BUS;
            if (r < 66) return TYPE_DELIVERY_VAN;
            if (r < 82) return TYPE_SUV;
            return TYPE_SEDAN;
        }
        return rng.nextInt(VEHICLE_TYPE_COUNT);
    }

    private TrafficVehicle spawnVehicleAnywhere(DriveOnWorld world, int type) {
        float step = world.gridStep;
        for (int attempt = 0; attempt < 25; attempt++) {
            int ix = rng.nextInt(DriveOnWorld.GRID_COUNT);
            int iy = rng.nextInt(DriveOnWorld.GRID_COUNT);
            boolean horiz = rng.nextBoolean();
            boolean fastLane = rng.nextBoolean();
            float laneOff = (fastLane ? LANE_INNER_DP : LANE_OUTER_DP) * dp;
            float along = (0.12f + rng.nextFloat() * 0.76f) * step;

            int dir;
            float x, y;
            if (horiz) {
                dir = rng.nextBoolean() ? 0 : 2;
                x = world.wrapMapCoord(-world.WORLD_HALF + ix * step + along);
                y = world.wrapMapCoord(-world.WORLD_HALF + iy * step + (dir == 0 ? laneOff : -laneOff));
            } else {
                dir = rng.nextBoolean() ? 1 : 3;
                x = world.wrapMapCoord(-world.WORLD_HALF + ix * step + (dir == 1 ? -laneOff : laneOff));
                y = world.wrapMapCoord(-world.WORLD_HALF + iy * step + along);
            }
            if (!isInsideMegaZone(world, x, y)) return createVehicle(x, y, dir, fastLane, type);
        }
        return createVehicle(0f, LANE_OUTER_DP * dp, 0, false, type);
    }

    private TrafficVehicle createVehicle(float x, float y, int dir, boolean fastLane, int type) {
        float halfLen, halfWid, baseSpeed;
        int bodyCol = CAR_COLORS[rng.nextInt(CAR_COLORS.length)];
        int accentCol = darkenColor(bodyCol, 0.85f);

        switch (type) {
            case TYPE_SCOOTER_BIKE:  halfLen = 14f * dp; halfWid = 6.2f * dp;  baseSpeed = 5.4f * dp; accentCol = COUPE_COLORS[rng.nextInt(COUPE_COLORS.length)]; break;
            case TYPE_AUTO_RICKSHAW: halfLen = 16f * dp; halfWid = 10.5f * dp; baseSpeed = 4.2f * dp; break;
            case TYPE_HATCHBACK:     halfLen = 21f * dp; halfWid = 12.2f * dp; baseSpeed = 5.2f * dp; break;
            case TYPE_SEDAN:         halfLen = 24f * dp; halfWid = 12.8f * dp; baseSpeed = 5.8f * dp; break;
            case TYPE_TAXI:          halfLen = 24f * dp; halfWid = 12.8f * dp; baseSpeed = 6.0f * dp; break;
            case TYPE_SPORTS_COUPE:  halfLen = 25f * dp; halfWid = 13.5f * dp; baseSpeed = 7.4f * dp; bodyCol = COUPE_COLORS[rng.nextInt(COUPE_COLORS.length)]; break;
            case TYPE_SUV:           halfLen = 27f * dp; halfWid = 14.5f * dp; baseSpeed = 5.5f * dp; break;
            case TYPE_PICKUP:        halfLen = 28f * dp; halfWid = 14.2f * dp; baseSpeed = 5.2f * dp; break;
            case TYPE_DELIVERY_VAN:  halfLen = 30f * dp; halfWid = 14.8f * dp; baseSpeed = 4.9f * dp; accentCol = COUPE_COLORS[rng.nextInt(COUPE_COLORS.length)]; break;
            case TYPE_AMBULANCE:     halfLen = 31f * dp; halfWid = 15.2f * dp; baseSpeed = 6.8f * dp; break;
            case TYPE_DUMP_TRUCK:    halfLen = 35f * dp; halfWid = 16.5f * dp; baseSpeed = 4.1f * dp; break;
            case TYPE_CEMENT_MIXER:  halfLen = 36f * dp; halfWid = 16.5f * dp; baseSpeed = 4.0f * dp; break;
            case TYPE_SCHOOL_BUS:    halfLen = 42f * dp; halfWid = 16.5f * dp; baseSpeed = 4.3f * dp; break;
            case TYPE_FIRE_TRUCK:    halfLen = 42f * dp; halfWid = 17.2f * dp; baseSpeed = 6.6f * dp; break;
            case TYPE_CITY_BUS:      halfLen = 44f * dp; halfWid = 17.0f * dp; baseSpeed = 4.4f * dp; break;
            case TYPE_SEMI_TRAILER:  halfLen = 52f * dp; halfWid = 17.5f * dp; baseSpeed = 3.9f * dp; bodyCol = TRAILER_COLORS[rng.nextInt(TRAILER_COLORS.length)]; accentCol = CAR_COLORS[rng.nextInt(CAR_COLORS.length)]; break;
            default:                 halfLen = 24f * dp; halfWid = 13.0f * dp; baseSpeed = 5.5f * dp; break;
        }

        // Inner lane drives slightly faster than outer lane
        if (fastLane) baseSpeed *= 1.12f;
        return new TrafficVehicle(x, y, dir, fastLane, type, halfLen, halfWid, baseSpeed, bodyCol, accentCol);
    }

    private int chooseIntersectionTurn(TrafficVehicle tv, DriveOnWorld world, float gx, float gy) {
        int straight = tv.dir;
        int right = (tv.dir + 1) & 3;
        int left = (tv.dir + 3) & 3;

        // If this vehicle belongs to a high-traffic hotspot (Cricket Stadium / Hospital), keep it orbiting nearby!
        if (tv.homeHotspot != null) {
            float hx = world.getShortestDist(gx, tv.homeHotspot.x);
            float hy = world.getShortestDist(gy, tv.homeHotspot.y);
            if (Math.abs(hx) > world.gridStep * 1.15f || Math.abs(hy) > world.gridStep * 1.15f) {
                int bestDir = straight;
                float bestScore = -1e9f;
                int[] cands = { straight, right, left };
                for (int c : cands) {
                    float dx = (c == 0) ? 1f : (c == 2 ? -1f : 0f);
                    float dy = (c == 1) ? 1f : (c == 3 ? -1f : 0f);
                    if (isInsideMegaZone(world, gx + dx * 320f * dp, gy + dy * 320f * dp)) continue;
                    float sc = dx * hx + dy * hy;
                    if (sc > bestScore) { bestScore = sc; bestDir = c; }
                }
                return bestDir;
            }
        }

        // Normal intersection choice: avoid Mega-Zones, mostly go straight with realistic turns
        float roll = rng.nextFloat();
        int chosen = (roll < 0.56f) ? straight : (roll < 0.78f ? right : left);
        float dx = (chosen == 0) ? 1f : (chosen == 2 ? -1f : 0f);
        float dy = (chosen == 1) ? 1f : (chosen == 3 ? -1f : 0f);
        if (isInsideMegaZone(world, gx + dx * 320f * dp, gy + dy * 320f * dp)) {
            int[] fallbacks = { right, left, straight, (tv.dir + 2) & 3 };
            for (int f : fallbacks) {
                float fdx = (f == 0) ? 1f : (f == 2 ? -1f : 0f);
                float fdy = (f == 1) ? 1f : (f == 3 ? -1f : 0f);
                if (!isInsideMegaZone(world, gx + fdx * 320f * dp, gy + fdy * 320f * dp)) return f;
            }
        }
        return chosen;
    }

    private void snapToLane(TrafficVehicle tv, DriveOnWorld world) {
        float step = world.gridStep;
        float laneOff = (tv.fastLane ? LANE_INNER_DP : LANE_OUTER_DP) * dp;
        if (tv.dir == 0 || tv.dir == 2) {
            float gy = Math.round((tv.y + world.WORLD_HALF) / step) * step - world.WORLD_HALF;
            tv.y = world.wrapMapCoord(gy + (tv.dir == 0 ? laneOff : -laneOff));
        } else {
            float gx = Math.round((tv.x + world.WORLD_HALF) / step) * step - world.WORLD_HALF;
            tv.x = world.wrapMapCoord(gx + (tv.dir == 1 ? -laneOff : laneOff));
        }
    }

    private void snapToLaneAtIntersection(TrafficVehicle tv, DriveOnWorld world, float gx, float gy) {
        float laneOff = (tv.fastLane ? LANE_INNER_DP : LANE_OUTER_DP) * dp;
        if (tv.dir == 0 || tv.dir == 2) {
            tv.y = world.wrapMapCoord(gy + (tv.dir == 0 ? laneOff : -laneOff));
        } else {
            tv.x = world.wrapMapCoord(gx + (tv.dir == 1 ? -laneOff : laneOff));
        }
    }

    private boolean isInsideMegaZone(DriveOnWorld world, float px, float py) {
        float wx = world.wrapMapCoord(px), wy = world.wrapMapCoord(py);
        for (int i = 0, n = world.buildings.size(); i < n; i++) {
            DriveOnWorld.Building b = world.buildings.get(i);
            if (b.type == DriveOnWorld.ZoneType.ASTEROID_CRATER
                    || b.type == DriveOnWorld.ZoneType.VOLCANO
                    || b.type == DriveOnWorld.ZoneType.HIMALAYA_MOUNTAINS) {
                float dx = world.getShortestDist(b.rect.centerX(), wx);
                float dy = world.getShortestDist(b.rect.centerY(), wy);
                if (Math.abs(dx) < b.rect.width() * 0.5f + 24f * dp && Math.abs(dy) < b.rect.height() * 0.5f + 24f * dp) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isBlockedByWorld(DriveOnWorld world, float px, float py, float rad) {
        float wx = world.wrapMapCoord(px), wy = world.wrapMapCoord(py);
        for (int i = 0, n = world.buildings.size(); i < n; i++) {
            DriveOnWorld.Building b = world.buildings.get(i);
            float dx = world.getShortestDist(b.rect.centerX(), wx);
            if (Math.abs(dx) > b.rect.width() * 0.5f + rad) continue;
            float dy = world.getShortestDist(b.rect.centerY(), wy);
            if (Math.abs(dy) <= b.rect.height() * 0.5f + rad) return true;
        }
        for (int i = 0, n = world.lakes.size(); i < n; i++) {
            DriveOnWorld.Lake l = world.lakes.get(i);
            float dx = world.getShortestDist(l.cx, wx);
            if (Math.abs(dx) > l.rx + rad) continue;
            float dy = world.getShortestDist(l.cy, wy);
            if (Math.abs(dy) <= l.ry + rad) return true;
        }
        return false;
    }

    private boolean resolvePoliceWorldCollision(PoliceUnit u, DriveOnWorld world, float rad) {
        boolean collided = false;
        for (int i = 0, n = world.buildings.size(); i < n; i++) {
            DriveOnWorld.Building b = world.buildings.get(i);
            float bCX = b.rect.centerX(), bCY = b.rect.centerY();
            float dx = world.getShortestDist(bCX, u.x);
            if (Math.abs(dx) > b.rect.width() * 0.5f + rad) continue;
            float dy = world.getShortestDist(bCY, u.y);
            if (Math.abs(dy) > b.rect.height() * 0.5f + rad) continue;
            if (pushOutOfBox(u, world, b.rect.left, b.rect.top, b.rect.right, b.rect.bottom, bCX + dx, bCY + dy, rad)) collided = true;
        }
        for (int i = 0, n = world.lakes.size(); i < n; i++) {
            DriveOnWorld.Lake l = world.lakes.get(i);
            float dx = world.getShortestDist(l.cx, u.x);
            if (Math.abs(dx) > l.rx + rad) continue;
            float dy = world.getShortestDist(l.cy, u.y);
            if (Math.abs(dy) > l.ry + rad) continue;
            if (pushOutOfBox(u, world, l.rect.left, l.rect.top, l.rect.right, l.rect.bottom, l.cx + dx, l.cy + dy, rad)) collided = true;
        }
        return collided;
    }

    private boolean pushOutOfBox(PoliceUnit u, DriveOnWorld world, float l, float t, float r, float b, float cx, float cy, float rad) {
        float clX = Math.max(l, Math.min(cx, r)), clY = Math.max(t, Math.min(cy, b));
        float ix = cx - clX, iy = cy - clY, dSq = ix * ix + iy * iy;
        if (dSq >= rad * rad) return false;
        float dist = (float) Math.sqrt(dSq), nx, ny, ov;
        if (dist > 0.001f) { nx = ix / dist; ny = iy / dist; ov = rad - dist; }
        else { nx = 1f; ny = 0f; ov = rad; }
        u.x = world.wrapMapCoord(u.x + nx * ov);
        u.y = world.wrapMapCoord(u.y + ny * ov);
        float vn = u.vx * nx + u.vy * ny;
        if (vn < 0f) { u.vx -= 1.2f * vn * nx; u.vy -= 1.2f * vn * ny; }
        return true;
    }

    private static float dirToAngle(int dir) {
        if (dir == 1) return (float) (Math.PI * 0.5);
        if (dir == 2) return (float) Math.PI;
        if (dir == 3) return (float) (-Math.PI * 0.5);
        return 0f;
    }

    private static float normalizeAngle(float a) {
        while (a > Math.PI) a -= (float) (Math.PI * 2.0);
        while (a < -Math.PI) a += (float) (Math.PI * 2.0);
        return a;
    }

    private static int darkenColor(int col, float factor) {
        int r = (int) (Color.red(col) * factor);
        int g = (int) (Color.green(col) * factor);
        int b = (int) (Color.blue(col) * factor);
        return Color.argb(255, Math.max(0, r), Math.max(0, g), Math.max(0, b));
    }

    // ==================== DATA CLASSES ====================

    private static final class Hotspot {
        final float x, y;
        final DriveOnWorld.ZoneType type;
        final int weight;
        Hotspot(float x, float y, DriveOnWorld.ZoneType type, int weight) {
            this.x = x; this.y = y; this.type = type; this.weight = weight;
        }
    }

    public static final class TrafficVehicle {
        public float x, y, angle, curSpeed, baseSpeed, halfLen, halfWid;
        public int dir, type, bodyColor, accentColor;
        public boolean fastLane, braking;
        public float hitCooldown = 0f, turnCooldown = 0f, hornYieldTimer = 0f, animPhase = 0f;
        Hotspot homeHotspot;

        public TrafficVehicle(float x, float y, int dir, boolean fastLane, int type,
                              float halfLen, float halfWid, float baseSpeed, int bodyColor, int accentColor) {
            this.x = x; this.y = y; this.dir = dir; this.fastLane = fastLane; this.type = type;
            this.halfLen = halfLen; this.halfWid = halfWid; this.baseSpeed = baseSpeed; this.curSpeed = baseSpeed;
            this.bodyColor = bodyColor; this.accentColor = accentColor;
            this.angle = dirToAngle(dir);
        }
    }

    public static final class PoliceUnit {
        public float x, y, vx, vy, angle, sirenPhase, stuckJitter, ramSoundCd;
        public int slotIdx;
        public boolean isSwat, stuck;

        public PoliceUnit(float x, float y, float angle, int slotIdx, boolean isSwat) {
            this.x = x; this.y = y; this.angle = angle; this.slotIdx = slotIdx; this.isSwat = isSwat;
        }
    }
}