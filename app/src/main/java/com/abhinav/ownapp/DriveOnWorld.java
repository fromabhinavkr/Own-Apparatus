package com.abhinav.ownapp;

import android.graphics.*;
import android.os.SystemClock;
import java.util.*;

@SuppressWarnings("all")
public class DriveOnWorld {

    public final float dp;
    public final int themeState;
    public final boolean isSunnyDay, isMoonlightMode, isAmoledStarMode;

    public static final int GRID_COUNT = 12;
    public final float WORLD_SIZE, WORLD_HALF, gridStep;

    public final List<Building> buildings = new ArrayList<>();
    public final List<TreeObstacle> trees = new ArrayList<>();
    public final List<Lake> lakes = new ArrayList<>();
    public final List<OrbPickup> pickups = new ArrayList<>();
    public final List<AmbientStar> stars = new ArrayList<>();
    public final List<SoundWave> hornWaves = new ArrayList<>();

    private final RectF tempRect = new RectF(), destRect = new RectF(), subRect = new RectF();
    private final Path tempPath = new Path();
    private final DashPathEffect laneDash, kartDash, railSleeperDash, rutDash;
    private final int groundColor, roadAsphaltColor, roadEdgeColor, laneLineColor, sidewalkColor, bldgBase, treeDark, treeMid, treeSun;
    private final Random pickupRng = new Random();

    // Zero-GC Adaptive Offscreen Tile Cache (preserves 100% of landmark art & animations at 60 FPS)
    private static final long MAX_CACHE_BYTES = 32L * 1024L * 1024L;
    private final Paint bakePaint = new Paint(Paint.ANTI_ALIAS_FLAG), bakeStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final LinkedHashMap<Integer, TileEntry> tileCache = new LinkedHashMap<>(32, 0.75f, true);
    private long cacheBytes = 0L, frameNowMs = 0L;
    private boolean refreshedThisFrame = false;

    private static final class TileEntry {
        final Bitmap bmp; final Canvas canvas; long lastMs, delayMs;
        TileEntry(Bitmap b, long now, long d) { bmp = b; canvas = new Canvas(b); lastMs = now; delayMs = d; }
    }
    private interface TileDrawer { void draw(Canvas c, Paint p, Paint sp); }

    public enum ZoneType { NORMAL, POLICE, HOSPITAL, AIRPORT, NUCLEAR, CONSTRUCTION, AMUSEMENT, FOREST, HOTEL_POOL, CRICKET_STADIUM, FOOTBALL_STADIUM, ASTEROID_CRATER, VOLCANO, HIMALAYA_MOUNTAINS }

    public DriveOnWorld(float dp, int themeState) {
        this.dp = dp; this.themeState = themeState;
        this.isSunnyDay = (themeState == 0); this.isMoonlightMode = (themeState == 1); this.isAmoledStarMode = (themeState == 2);
        this.gridStep = 1600f * dp; this.WORLD_SIZE = gridStep * GRID_COUNT; this.WORLD_HALF = WORLD_SIZE / 2f;
        this.laneDash = new DashPathEffect(new float[]{ 24f * dp, 24f * dp }, 0f);
        this.kartDash = new DashPathEffect(new float[]{ 10f * dp, 10f * dp }, 0f);
        this.railSleeperDash = new DashPathEffect(new float[]{ 3.5f * dp, 7.5f * dp }, 0f);
        this.rutDash = new DashPathEffect(new float[]{ 14f * dp, 8f * dp }, 0f);
        bakeStroke.setStyle(Paint.Style.STROKE); bakeStroke.setStrokeCap(Paint.Cap.ROUND); bakeStroke.setStrokeJoin(Paint.Join.ROUND);

        if (isSunnyDay) {
            groundColor = 0xFF7CB86B; roadAsphaltColor = 0xFF334155; roadEdgeColor = 0xFFE2E8F0; laneLineColor = 0xFFFACC15; sidewalkColor = 0xFF94A3B8;
            bldgBase = 0xFF64748B; treeDark = 0xFF15803D; treeMid = 0xFF16A34A; treeSun = 0xFF4ADE80;
        } else if (isMoonlightMode) {
            groundColor = 0xFF071324; roadAsphaltColor = 0xFF182232; roadEdgeColor = 0xFF64748B; laneLineColor = 0xFFFDE047; sidewalkColor = 0xFF283548;
            bldgBase = 0xFF1E293B; treeDark = 0xFF065F46; treeMid = 0xFF059669; treeSun = 0xFF34D399;
        } else {
            groundColor = 0xFF030710; roadAsphaltColor = 0xFF0D131F; roadEdgeColor = 0xFF475569; laneLineColor = 0xFFFACC15; sidewalkColor = 0xFF1E293B;
            bldgBase = 0xFF0F172A; treeDark = 0xFF065F46; treeMid = 0xFF059669; treeSun = 0xFF34D399;
        }
        generateOpenWorld();
    }

    public void releaseCaches() {
        for (TileEntry e : tileCache.values()) if (e != null && e.bmp != null && !e.bmp.isRecycled()) e.bmp.recycle();
        tileCache.clear(); cacheBytes = 0L;
    }

    private void trimCache(long needBytes) {
        Iterator<Map.Entry<Integer, TileEntry>> it = tileCache.entrySet().iterator();
        while (it.hasNext() && cacheBytes + needBytes > MAX_CACHE_BYTES) {
            TileEntry e = it.next().getValue();
            if (e != null && e.bmp != null && !e.bmp.isRecycled()) { cacheBytes -= e.bmp.getByteCount(); e.bmp.recycle(); }
            it.remove();
        }
        if (cacheBytes < 0L) cacheBytes = 0L;
    }

    private void renderIntoTile(TileEntry e, float localL, float localT, float tileW, float tileH, long minRefreshMs, TileDrawer fn) {
        long t0 = System.nanoTime();
        e.bmp.eraseColor(Color.TRANSPARENT);
        int sc = e.canvas.save();
        e.canvas.scale(e.bmp.getWidth() / tileW, e.bmp.getHeight() / tileH);
        e.canvas.translate(-localL, -localT);
        bakePaint.reset(); bakePaint.setAntiAlias(true);
        bakeStroke.reset(); bakeStroke.setAntiAlias(true); bakeStroke.setStyle(Paint.Style.STROKE); bakeStroke.setStrokeCap(Paint.Cap.ROUND); bakeStroke.setStrokeJoin(Paint.Join.ROUND);
        fn.draw(e.canvas, bakePaint, bakeStroke);
        e.canvas.restoreToCount(sc);
        long dtMs = (System.nanoTime() - t0) / 1_000_000L;
        e.lastMs = frameNowMs;
        e.delayMs = (minRefreshMs <= 0L) ? 0L : Math.max(minRefreshMs, dtMs * 16L);
    }

    private void drawCachedZone(Canvas canvas, int keyBase, float cx, float cy, float w, float h, float pad, int gridN, int tilePx, long minRefreshMs, float camX, float camY, float viewW, float viewH, TileDrawer fn) {
        float tileW = (w + pad) * 2f / gridN, tileH = (h + pad) * 2f / gridN, halfTW = tileW * 0.5f, halfTH = tileH * 0.5f;
        for (int ty = 0; ty < gridN; ty++) {
            float ly = -h - pad + ty * tileH;
            if (Math.abs((cy + ly + halfTH) - camY) > viewH + halfTH) continue;
            for (int tx = 0; tx < gridN; tx++) {
                float lx = -w - pad + tx * tileW;
                if (Math.abs((cx + lx + halfTW) - camX) > viewW + halfTW) continue;
                int key = (keyBase << 8) | (ty << 4) | tx;
                TileEntry e = tileCache.get(key);
                if (e == null || e.bmp == null || e.bmp.isRecycled()) {
                    try {
                        long bytes = (long) tilePx * tilePx * 4L; trimCache(bytes);
                        e = new TileEntry(Bitmap.createBitmap(tilePx, tilePx, Bitmap.Config.ARGB_8888), frameNowMs, minRefreshMs);
                        tileCache.put(key, e); cacheBytes += e.bmp.getByteCount();
                        renderIntoTile(e, lx, ly, tileW, tileH, minRefreshMs, fn);
                    } catch (OutOfMemoryError oom) { releaseCaches(); e = null; }
                } else if (minRefreshMs > 0L && !refreshedThisFrame && (frameNowMs - e.lastMs >= e.delayMs)) {
                    renderIntoTile(e, lx, ly, tileW, tileH, minRefreshMs, fn);
                    refreshedThisFrame = true;
                }
                if (e != null && e.bmp != null && !e.bmp.isRecycled()) {
                    destRect.set(cx + lx, cy + ly, cx + lx + tileW, cy + ly + tileH);
                    canvas.drawBitmap(e.bmp, null, destRect, bmpPaint);
                }
            }
        }
    }

    public float wrapMapCoord(float coord) {
        float c = coord % WORLD_SIZE;
        if (c < -WORLD_HALF) c += WORLD_SIZE; else if (c > WORLD_HALF) c -= WORLD_SIZE;
        return c;
    }

    public float getShortestDist(float cam, float obj) {
        float d = (obj - cam) % WORLD_SIZE;
        if (d > WORLD_HALF) d -= WORLD_SIZE; else if (d < -WORLD_HALF) d += WORLD_SIZE;
        return d;
    }

    private int toroidalGridDist(int x1, int y1, int x2, int y2) {
        int dx = Math.abs(x1 - x2), dy = Math.abs(y1 - y2);
        return Math.min(dx, GRID_COUNT - dx) + Math.min(dy, GRID_COUNT - dy);
    }

    private int toroidalChebyshevDist(int x1, int y1, int x2, int y2) {
        int dx = Math.abs(x1 - x2), dy = Math.abs(y1 - y2);
        return Math.max(Math.min(dx, GRID_COUNT - dx), Math.min(dy, GRID_COUNT - dy));
    }

    public void generateOpenWorld() {
        releaseCaches();
        buildings.clear(); trees.clear(); lakes.clear(); pickups.clear(); stars.clear(); hornWaves.clear();
        Random r = new Random(2026);
        float roadW = 176f * dp;
        int[][] cellZone = new int[GRID_COUNT][GRID_COUNT];
        for (int ix = 0; ix < GRID_COUNT; ix++) Arrays.fill(cellZone[ix], -1);

        // Well-spaced landmarks near spawn (6,6)
        cellZone[6][6] = ZoneType.HOTEL_POOL.ordinal(); cellZone[4][6] = ZoneType.CONSTRUCTION.ordinal();
        cellZone[6][4] = ZoneType.AIRPORT.ordinal();    cellZone[8][6] = ZoneType.AMUSEMENT.ordinal();
        cellZone[6][8] = ZoneType.FOREST.ordinal();     cellZone[8][8] = -2;
        cellZone[0][4] = ZoneType.HOSPITAL.ordinal();   cellZone[11][4] = ZoneType.POLICE.ordinal();
        cellZone[0][0] = ZoneType.NUCLEAR.ordinal();    cellZone[2][6] = ZoneType.FOOTBALL_STADIUM.ordinal();
        cellZone[4][8] = ZoneType.CRICKET_STADIUM.ordinal();

        // Reserve 3x3 Asteroid Crater (1..3, 7..9), 3x3 Active Volcano (9..11, 8..10), 4x4 Himalaya Mountains (7..10, 0..3)
        for (int cx = 1; cx <= 3; cx++) for (int cy = 7; cy <= 9; cy++) cellZone[cx][cy] = (cx == 2 && cy == 8) ? ZoneType.ASTEROID_CRATER.ordinal() : -3;
        for (int vx = 9; vx <= 11; vx++) for (int vy = 8; vy <= 10; vy++) cellZone[vx][vy] = (vx == 10 && vy == 9) ? ZoneType.VOLCANO.ordinal() : -3;
        for (int hx = 7; hx <= 10; hx++) for (int hy = 0; hy <= 3; hy++) cellZone[hx][hy] = (hx == 8 && hy == 1) ? ZoneType.HIMALAYA_MOUNTAINS.ordinal() : -3;

        int[] extraSpecials = { ZoneType.HOTEL_POOL.ordinal(), -2, ZoneType.CONSTRUCTION.ordinal(), ZoneType.FOREST.ordinal(), ZoneType.HOSPITAL.ordinal(), ZoneType.POLICE.ordinal(), ZoneType.CRICKET_STADIUM.ordinal(), ZoneType.AIRPORT.ordinal(), ZoneType.NUCLEAR.ordinal(), ZoneType.AMUSEMENT.ordinal(), ZoneType.FOOTBALL_STADIUM.ordinal() };
        for (int spCode : extraSpecials) {
            boolean placed = false;
            for (int attempt = 0; attempt < 250 && !placed; attempt++) {
                int cxIdx = r.nextInt(GRID_COUNT), cyIdx = r.nextInt(GRID_COUNT);
                if (cellZone[cxIdx][cyIdx] != -1) continue;
                boolean valid = true;
                for (int ix = 0; ix < GRID_COUNT && valid; ix++) {
                    for (int iy = 0; iy < GRID_COUNT; iy++) {
                        int existing = cellZone[ix][iy];
                        if (existing == -1) continue;
                        if (toroidalChebyshevDist(cxIdx, cyIdx, ix, iy) < 2 || toroidalGridDist(cxIdx, cyIdx, ix, iy) < 3) { valid = false; break; }
                        if (existing == spCode && toroidalGridDist(cxIdx, cyIdx, ix, iy) < 6) { valid = false; break; }
                    }
                }
                if (valid) { cellZone[cxIdx][cyIdx] = spCode; placed = true; }
            }
        }

        int archCounter = 0;
        for (int ix = 0; ix < GRID_COUNT; ix++) {
            for (int iy = 0; iy < GRID_COUNT; iy++) {
                float gx = -WORLD_HALF + ix * gridStep, gy = -WORLD_HALF + iy * gridStep;
                float blockLeft = gx + roadW * 0.65f, blockRight = gx + gridStep - roadW * 0.65f;
                float blockTop = gy + roadW * 0.65f, blockBottom = gy + gridStep - roadW * 0.65f;
                float cx = (blockLeft + blockRight) * 0.5f, cy = (blockTop + blockBottom) * 0.5f, blockW = blockRight - blockLeft;
                int code = cellZone[ix][iy];
                if (code == -3) continue;
                else if (code == -2) lakes.add(new Lake(cx, cy, blockW * 0.90f, blockW * 0.90f, dp));
                else if (code != -1) {
                    ZoneType zt = ZoneType.values()[code];
                    if (zt == ZoneType.HIMALAYA_MOUNTAINS) {
                        float sp = blockW * 3.873f, hcx = cx + gridStep * 0.5f, hcy = cy + gridStep * 0.5f;
                        buildings.add(new Building(hcx - sp * 0.5f, hcy - sp * 0.5f, sp, sp, zt, 0, dp));
                    } else if (zt == ZoneType.ASTEROID_CRATER || zt == ZoneType.VOLCANO) {
                        float sp = blockW * 3.16f;
                        buildings.add(new Building(cx - sp * 0.5f, cy - sp * 0.5f, sp, sp, zt, 0, dp));
                    } else if (zt == ZoneType.AMUSEMENT || zt == ZoneType.FOREST || zt == ZoneType.AIRPORT || zt == ZoneType.CONSTRUCTION || zt == ZoneType.HOTEL_POOL || zt == ZoneType.CRICKET_STADIUM || zt == ZoneType.NUCLEAR || zt == ZoneType.FOOTBALL_STADIUM) {
                        buildings.add(new Building(cx - blockW * 0.45f, cy - blockW * 0.45f, blockW * 0.90f, blockW * 0.90f, zt, 0, dp));
                    } else {
                        buildings.add(new Building(cx - blockW * 0.38f, cy - blockW * 0.38f, blockW * 0.76f, blockW * 0.76f, zt, 0, dp));
                    }
                } else {
                    float subW = blockW * 0.36f;
                    float[][] offsets = { { blockLeft + 52f * dp, blockTop + 52f * dp }, { cx + 22f * dp, blockTop + 52f * dp }, { blockLeft + 52f * dp, cy + 22f * dp }, { cx + 22f * dp, cy + 22f * dp } };
                    for (int s = 0; s < 4; s++) {
                        int styleId = (archCounter * 5 + ix * 3 + iy * 7 + s) % 8; archCounter++;
                        buildings.add(new Building(offsets[s][0], offsets[s][1], subW, subW, ZoneType.NORMAL, styleId, dp));
                    }
                }
                if (code == -1 || code == ZoneType.HOSPITAL.ordinal() || code == ZoneType.POLICE.ordinal() || code == ZoneType.NUCLEAR.ordinal()) {
                    trees.add(new TreeObstacle(blockLeft + 20f * dp, blockTop + 20f * dp, 28f * dp));
                    trees.add(new TreeObstacle(blockRight - 20f * dp, blockTop + 20f * dp, 26f * dp));
                    trees.add(new TreeObstacle(blockLeft + 20f * dp, blockBottom - 20f * dp, 26f * dp));
                    trees.add(new TreeObstacle(blockRight - 20f * dp, blockBottom - 20f * dp, 28f * dp));
                }
            }
        }
        for (int i = 0; i < 240; i++) spawnRandomPickup();
        if (!isSunnyDay) {
            int[] starPalette = { Color.WHITE, 0xFFE0F2FE, 0xFFFEF08A, 0xFFBAE6FD };
            int starCount = isAmoledStarMode ? 450 : 280;
            for (int i = 0; i < starCount; i++) {
                stars.add(new AmbientStar((r.nextFloat() - 0.5f) * WORLD_SIZE, (r.nextFloat() - 0.5f) * WORLD_SIZE, (1.3f + r.nextFloat() * 2.2f) * dp, starPalette[i % starPalette.length], r.nextFloat() * 6.28318f));
            }
        }
    }

    public void spawnRandomPickup() {
        float px = wrapMapCoord((pickupRng.nextFloat() - 0.5f) * WORLD_SIZE), py = wrapMapCoord((pickupRng.nextFloat() - 0.5f) * WORLD_SIZE);
        boolean inObs = false;
        for (int i = 0, n = buildings.size(); i < n; i++) if (buildings.get(i).rect.contains(px, py)) { inObs = true; break; }
        if (!inObs) for (int i = 0, n = lakes.size(); i < n; i++) if (lakes.get(i).rect.contains(px, py)) { inObs = true; break; }
        if (!inObs) for (int i = 0, n = trees.size(); i < n; i++) { TreeObstacle t = trees.get(i); float dx = t.x - px, dy = t.y - py; if (dx * dx + dy * dy < t.radius * t.radius) { inObs = true; break; } }
        float rng = pickupRng.nextFloat(); int kind = (rng < 0.25f) ? 2 : (rng < 0.6f ? 1 : 0), alt = inObs ? 1 : 0;
        if (!inObs && pickupRng.nextFloat() < 0.5f) {
            boolean horiz = pickupRng.nextBoolean();
            float roadPos = Math.round(((pickupRng.nextFloat() - 0.5f) * WORLD_SIZE) / gridStep) * gridStep;
            if (horiz) py = roadPos + (pickupRng.nextFloat() - 0.5f) * 45f * dp; else px = roadPos + (pickupRng.nextFloat() - 0.5f) * 45f * dp;
        }
        pickups.add(new OrbPickup(px, py, kind, alt));
    }

    public void triggerHornWave(float x, float y) { hornWaves.add(new SoundWave(x, y, 260f * dp)); }

    public boolean isPointOnRoad(float px, float py) {
        float hr = 91.52f * dp, mx = wrapMapCoord(px) % gridStep, my = wrapMapCoord(py) % gridStep;
        return Math.abs(mx) <= hr || Math.abs(mx - gridStep) <= hr || Math.abs(mx + gridStep) <= hr
                || Math.abs(my) <= hr || Math.abs(my - gridStep) <= hr || Math.abs(my + gridStep) <= hr;
    }

    private void resolveBoxCollision(DriveOnCar car, DriveOnAudio audio, float boxL, float boxT, float boxR, float boxB, float cX, float cY, float carR) {
        float clX = Math.max(boxL, Math.min(cX, boxR)), clY = Math.max(boxT, Math.min(cY, boxB)), ix = cX - clX, iy = cY - clY, dSq = ix * ix + iy * iy;
        if (dSq >= carR * carR) return;
        float dist = (float) Math.sqrt(dSq), nx, ny, overlap;
        if (dist > 0.001f) { nx = ix / dist; ny = iy / dist; overlap = carR - dist; }
        else {
            float dL = Math.abs(cX - boxL), dR = Math.abs(boxR - cX), dT = Math.abs(cY - boxT), dB = Math.abs(boxB - cY), m = Math.min(Math.min(dL, dR), Math.min(dT, dB));
            if (m == dL) { nx = -1f; ny = 0f; overlap = dL + carR; } else if (m == dR) { nx = 1f; ny = 0f; overlap = dR + carR; }
            else if (m == dT) { nx = 0f; ny = -1f; overlap = dT + carR; } else { nx = 0f; ny = 1f; overlap = dB + carR; }
        }
        car.x = wrapMapCoord(car.x + nx * overlap); car.y = wrapMapCoord(car.y + ny * overlap);
        float impactSpd = (float) Math.sqrt(car.vx * car.vx + car.vy * car.vy) / dp, vn = car.vx * nx + car.vy * ny;
        if (vn < 0f) { car.vx = (car.vx - 1.45f * vn * nx) * 0.65f; car.vy = (car.vy - 1.45f * vn * ny) * 0.65f; }
        if (impactSpd > 1.8f && audio != null) { audio.playBuildingCrash(impactSpd / 13f); audio.vibrateCrash(impactSpd / 13f); }
    }

    public int updateAndResolveCollisions(DriveOnCar car, DriveOnAudio audio) {
        int pts = 0; float carR = 26f * dp; boolean isFlying = (car.carModel == DriveOnCar.MODEL_HELICOPTER);
        if (!isFlying) {
            for (int i = 0, n = buildings.size(); i < n; i++) {
                Building b = buildings.get(i); float bCX = b.rect.centerX(), bCY = b.rect.centerY();
                float dx = getShortestDist(bCX, car.x); if (Math.abs(dx) > b.rect.width() * 0.5f + carR) continue;
                float dy = getShortestDist(bCY, car.y); if (Math.abs(dy) > b.rect.height() * 0.5f + carR) continue;
                resolveBoxCollision(car, audio, b.rect.left, b.rect.top, b.rect.right, b.rect.bottom, bCX + dx, bCY + dy, carR);
            }
            for (int i = 0, n = lakes.size(); i < n; i++) {
                Lake l = lakes.get(i);
                float dx = getShortestDist(l.cx, car.x); if (Math.abs(dx) > l.rx + carR) continue;
                float dy = getShortestDist(l.cy, car.y); if (Math.abs(dy) > l.ry + carR) continue;
                resolveBoxCollision(car, audio, l.rect.left, l.rect.top, l.rect.right, l.rect.bottom, l.cx + dx, l.cy + dy, carR);
            }
            for (int i = 0, n = trees.size(); i < n; i++) {
                TreeObstacle t = trees.get(i); float minD = carR + t.radius * 0.72f;
                float dx = getShortestDist(t.x, car.x); if (Math.abs(dx) > minD) continue;
                float dy = getShortestDist(t.y, car.y); if (Math.abs(dy) > minD) continue;
                float dSq = dx * dx + dy * dy;
                if (dSq < minD * minD) {
                    float dist = (float) Math.sqrt(dSq), nx = (dist > 0.001f) ? dx / dist : 1f, ny = (dist > 0.001f) ? dy / dist : 0f;
                    car.x = wrapMapCoord(car.x + nx * (minD - dist)); car.y = wrapMapCoord(car.y + ny * (minD - dist));
                    float impactSpd = (float) Math.sqrt(car.vx * car.vx + car.vy * car.vy) / dp, vn = car.vx * nx + car.vy * ny;
                    car.vx = (car.vx - 1.35f * vn * nx) * 0.72f; car.vy = (car.vy - 1.35f * vn * ny) * 0.72f;
                    if (impactSpd > 1.8f && audio != null) { audio.playTreeCrash(impactSpd / 14f); audio.vibrateCrash(impactSpd / 14f); }
                }
            }
        }
        float pLim = carR + 24f * dp, pLimSq = pLim * pLim;
        for (int i = pickups.size() - 1; i >= 0; i--) {
            OrbPickup orb = pickups.get(i);
            if ((isFlying && orb.altitude == 0) || (!isFlying && orb.altitude == 1)) continue;
            float dx = getShortestDist(orb.x, car.x); if (Math.abs(dx) > pLim) continue;
            float dy = getShortestDist(orb.y, car.y); if (Math.abs(dy) > pLim) continue;
            if (dx * dx + dy * dy < pLimSq) {
                if (orb.kind == 2) { car.nitro = car.maxNitro; pts += 15; }
                else { pts += (orb.kind == 1) ? 50 : 25; car.nitro = Math.min(car.maxNitro, car.nitro + (orb.kind == 1 ? 45f : 25f)); }
                if (orb.altitude == 1) pts += 25;
                car.coinsCollected++; if (audio != null) audio.playPickupChime();
                pickups.remove(i); spawnRandomPickup();
            }
        }
        for (int i = hornWaves.size() - 1; i >= 0; i--) {
            SoundWave sw = hornWaves.get(i); sw.radius += (sw.maxRadius - sw.radius) * 0.18f; sw.alpha -= 12;
            if (sw.alpha <= 0) hornWaves.remove(i);
        }
        return pts;
    }

    public void drawWorldGroundAndRoads(Canvas canvas, Paint paint, Paint strokePaint, float camX, float camY, float viewW, float viewH, float starPhase) {
        canvas.drawColor(groundColor);
        if (isAmoledStarMode) drawAmbientStars(canvas, paint, camX, camY, viewW, viewH, starPhase);
        float halfR = 88f * dp, sidewalkW = halfR + 18f * dp;
        float srX = (float) Math.floor((camX - viewW) / gridStep) * gridStep, srY = (float) Math.floor((camY - viewH) / gridStep) * gridStep;

        for (float gx = srX; gx <= camX + viewW; gx += gridStep) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(sidewalkColor); canvas.drawRect(gx - sidewalkW, camY - viewH, gx + sidewalkW, camY + viewH, paint);
            paint.setColor(roadAsphaltColor); canvas.drawRect(gx - halfR, camY - viewH, gx + halfR, camY + viewH, paint);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setColor(roadEdgeColor); strokePaint.setStrokeWidth(2.4f * dp);
            canvas.drawLine(gx - halfR, camY - viewH, gx - halfR, camY + viewH, strokePaint); canvas.drawLine(gx + halfR, camY - viewH, gx + halfR, camY + viewH, strokePaint);
            strokePaint.setColor(laneLineColor); strokePaint.setStrokeWidth(2.2f * dp);
            canvas.drawLine(gx - 3f * dp, camY - viewH, gx - 3f * dp, camY + viewH, strokePaint); canvas.drawLine(gx + 3f * dp, camY - viewH, gx + 3f * dp, camY + viewH, strokePaint);
            strokePaint.setColor(roadEdgeColor); strokePaint.setStrokeWidth(1.8f * dp); strokePaint.setPathEffect(laneDash);
            canvas.drawLine(gx - halfR * 0.5f, camY - viewH, gx - halfR * 0.5f, camY + viewH, strokePaint); canvas.drawLine(gx + halfR * 0.5f, camY - viewH, gx + halfR * 0.5f, camY + viewH, strokePaint);
            strokePaint.setPathEffect(null);
        }
        for (float gy = srY; gy <= camY + viewH; gy += gridStep) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(sidewalkColor); canvas.drawRect(camX - viewW, gy - sidewalkW, camX + viewW, gy + sidewalkW, paint);
            paint.setColor(roadAsphaltColor); canvas.drawRect(camX - viewW, gy - halfR, camX + viewW, gy + halfR, paint);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setColor(roadEdgeColor); strokePaint.setStrokeWidth(2.4f * dp);
            canvas.drawLine(camX - viewW, gy - halfR, camX + viewW, gy - halfR, strokePaint); canvas.drawLine(camX - viewW, gy + halfR, camX + viewW, gy + halfR, strokePaint);
            strokePaint.setColor(laneLineColor); strokePaint.setStrokeWidth(2.2f * dp);
            canvas.drawLine(camX - viewW, gy - 3f * dp, camX + viewW, gy - 3f * dp, strokePaint); canvas.drawLine(camX - viewW, gy + 3f * dp, camX + viewW, gy + 3f * dp, strokePaint);
            strokePaint.setColor(roadEdgeColor); strokePaint.setStrokeWidth(1.8f * dp); strokePaint.setPathEffect(laneDash);
            canvas.drawLine(camX - viewW, gy - halfR * 0.5f, camX + viewW, gy - halfR * 0.5f, strokePaint); canvas.drawLine(camX - viewW, gy + halfR * 0.5f, camX + viewW, gy + halfR * 0.5f, strokePaint);
            strokePaint.setPathEffect(null);
            for (float gx = srX; gx <= camX + viewW; gx += gridStep) {
                paint.setColor(roadAsphaltColor); canvas.drawRect(gx - halfR, gy - halfR, gx + halfR, gy + halfR, paint);
                paint.setColor(0xCCE2E8F0);
                for (int s = -3; s <= 3; s++) {
                    float off = s * 18f * dp;
                    canvas.drawRect(gx + off - 4f * dp, gy - halfR - 14f * dp, gx + off + 4f * dp, gy - halfR - 2f * dp, paint);
                    canvas.drawRect(gx + off - 4f * dp, gy + halfR + 2f * dp, gx + off + 4f * dp, gy + halfR + 14f * dp, paint);
                    canvas.drawRect(gx - halfR - 14f * dp, gy + off - 4f * dp, gx - halfR - 2f * dp, gy + off + 4f * dp, paint);
                    canvas.drawRect(gx + halfR + 2f * dp, gy + off - 4f * dp, gx + halfR + 14f * dp, gy + off + 4f * dp, paint);
                }
            }
        }
    }

    private void drawAmbientStars(Canvas canvas, Paint paint, float camX, float camY, float viewW, float viewH, float starPhase) {
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0, n = stars.size(); i < n; i++) {
            AmbientStar s = stars.get(i);
            float dx = getShortestDist(camX, s.x); if (Math.abs(dx) > viewW) continue;
            float dy = getShortestDist(camY, s.y); if (Math.abs(dy) > viewH) continue;
            paint.setColor(s.color); paint.setAlpha(110 + (int) (140 * (0.5f + 0.5f * Math.sin(starPhase + s.phase))));
            canvas.drawCircle(camX + dx, camY + dy, s.radius, paint);
        }
        paint.setAlpha(255);
    }

    public void drawPickupsAndWaves(Canvas canvas, Paint paint, Paint strokePaint, float camX, float camY, float viewW, float viewH, float starPhase, int currentVehicleModel) {
        boolean isFlying = (currentVehicleModel == DriveOnCar.MODEL_HELICOPTER);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0, n = pickups.size(); i < n; i++) {
            OrbPickup orb = pickups.get(i);
            if ((isFlying && orb.altitude == 0) || (!isFlying && orb.altitude == 1)) continue;
            float dx = getShortestDist(camX, orb.x); if (Math.abs(dx) > viewW) continue;
            float dy = getShortestDist(camY, orb.y); if (Math.abs(dy) > viewH) continue;
            float cx = camX + dx, cy = camY + dy;
            if (orb.kind == 2) {
                float fR = 8f * dp, fH = 16f * dp;
                paint.setColor(0x44000000); tempRect.set(cx - fR, cy - fR * 0.5f + 8f * dp, cx + fR, cy + fR * 0.5f + 8f * dp); canvas.drawOval(tempRect, paint);
                paint.setColor(0xFFB91C1C); canvas.drawRect(cx - fR, cy - fH, cx + fR, cy, paint);
                tempRect.set(cx - fR, cy - fR * 0.5f, cx + fR, cy + fR * 0.5f); canvas.drawOval(tempRect, paint);
                paint.setColor(0xFFEF4444); tempRect.set(cx - fR, cy - fH - fR * 0.5f, cx + fR, cy - fH + fR * 0.5f); canvas.drawOval(tempRect, paint);
                paint.setColor(0xFFFCA5A5); canvas.drawRect(cx - 3f * dp, cy - fH * 0.5f - 4f * dp, cx + 3f * dp, cy - fH * 0.5f + 4f * dp, paint);
            } else {
                float r = 10f * dp, th = 2.5f * dp, aw = r * Math.abs((float) Math.cos(starPhase * 3f + (orb.x % 100f)));
                int faceCol = (orb.kind == 1) ? 0xFF38BDF8 : 0xFFFACC15, rimCol = (orb.kind == 1) ? 0xFF0284C7 : 0xFFCA8A04;
                paint.setColor(0x44000000); tempRect.set(cx - r, cy - r * 0.5f + 10f * dp, cx + r, cy + r * 0.5f + 10f * dp); canvas.drawOval(tempRect, paint);
                cy += (float) Math.sin(starPhase * 4f + (orb.y % 100f)) * 4f * dp;
                paint.setColor(rimCol); tempRect.set(cx - aw, cy - r + th, cx + aw, cy + r + th); canvas.drawOval(tempRect, paint);
                paint.setColor(faceCol); tempRect.set(cx - aw, cy - r, cx + aw, cy + r); canvas.drawOval(tempRect, paint);
                paint.setColor(rimCol); tempRect.set(cx - aw * 0.6f, cy - r * 0.6f, cx + aw * 0.6f, cy + r * 0.6f); canvas.drawOval(tempRect, paint);
            }
        }
        strokePaint.setStyle(Paint.Style.STROKE);
        for (int i = 0, n = hornWaves.size(); i < n; i++) {
            SoundWave sw = hornWaves.get(i);
            float dx = getShortestDist(camX, sw.x), dy = getShortestDist(camY, sw.y);
            if (Math.abs(dx) > viewW || Math.abs(dy) > viewH) continue;
            strokePaint.setColor(0xFF38BDF8); strokePaint.setAlpha(Math.max(0, sw.alpha)); strokePaint.setStrokeWidth(4f * dp);
            canvas.drawCircle(camX + dx, camY + dy, sw.radius, strokePaint);
        }
        strokePaint.setAlpha(255);
    }

    public void drawBuildingsAndTrees(Canvas canvas, Paint paint, Paint strokePaint, float camX, float camY, float viewW, float viewH, float starPhase) {
        frameNowMs = SystemClock.uptimeMillis(); refreshedThisFrame = false;
        paint.setStyle(Paint.Style.FILL);

        // 1. Cached Botanical Lotus Lakes
        for (int i = 0, n = lakes.size(); i < n; i++) {
            Lake l = lakes.get(i);
            float dx = getShortestDist(camX, l.cx); if (Math.abs(dx) > viewW + l.rx) continue;
            float dy = getShortestDist(camY, l.cy); if (Math.abs(dy) > viewH + l.ry) continue;
            drawCachedZone(canvas, 2000 + i, camX + dx, camY + dy, l.rx, l.ry, 24f * dp, 1, 768, 110L, camX, camY, viewW, viewH, (c, p, sp) -> drawDetailedLake25D(c, p, sp, l, 0f, 0f, starPhase));
        }

        // 2. Cached Landmarks, Seamless Tiled Mega-Zones & Realistic 2.5D Buildings
        for (int i = 0, n = buildings.size(); i < n; i++) {
            Building b = buildings.get(i);
            float w = b.rect.width() * 0.5f, h = b.rect.height() * 0.5f;
            float dx = getShortestDist(camX, b.rect.centerX()); if (Math.abs(dx) > viewW + w) continue;
            float dy = getShortestDist(camY, b.rect.centerY()); if (Math.abs(dy) > viewH + h) continue;
            float cx = camX + dx, cy = camY + dy; int id = 1000 + i;

            switch (b.type) {
                case AMUSEMENT:          drawCachedZone(canvas, id, cx, cy, w, h, 24f * dp, 1, 768, 110L, camX, camY, viewW, viewH, (c, p, sp) -> drawDetailedAmusementPark(c, p, sp, 0f, 0f, w, h, starPhase)); continue;
                case FOREST:             drawCachedZone(canvas, id, cx, cy, w, h, 68f * dp, 1, 768, 0L,   camX, camY, viewW, viewH, (c, p, sp) -> drawDenseRainforest25D(c, p, sp, b, 0f, 0f, w, h)); continue;
                case AIRPORT:            drawCachedZone(canvas, id, cx, cy, w, h, 24f * dp, 1, 768, 90L,  camX, camY, viewW, viewH, (c, p, sp) -> drawDetailedAirport25D(c, p, sp, 0f, 0f, w, h, starPhase)); continue;
                case CONSTRUCTION:       drawCachedZone(canvas, id, cx, cy, w, h, 28f * dp, 1, 768, 110L, camX, camY, viewW, viewH, (c, p, sp) -> drawDetailedConstructionSite25D(c, p, sp, 0f, 0f, w, h, starPhase)); continue;
                case HOTEL_POOL:         drawCachedZone(canvas, id, cx, cy, w, h, 24f * dp, 1, 768, 120L, camX, camY, viewW, viewH, (c, p, sp) -> drawDetailedHotelPoolEstate25D(c, p, sp, 0f, 0f, w, h, starPhase)); continue;
                case CRICKET_STADIUM:    drawCachedZone(canvas, id, cx, cy, w, h, 24f * dp, 1, 768, 100L, camX, camY, viewW, viewH, (c, p, sp) -> drawDetailedCricketStadium25D(c, p, sp, 0f, 0f, w, h, starPhase)); continue;
                case FOOTBALL_STADIUM:   drawCachedZone(canvas, id, cx, cy, w, h, 24f * dp, 1, 768, 100L, camX, camY, viewW, viewH, (c, p, sp) -> drawDetailedFootballStadium25D(c, p, sp, 0f, 0f, w, h, starPhase)); continue;
                case NUCLEAR:            drawCachedZone(canvas, id, cx, cy, w, h, 28f * dp, 1, 768, 110L, camX, camY, viewW, viewH, (c, p, sp) -> drawDetailedNuclearPlant25D(c, p, sp, 0f, 0f, w, h, starPhase)); continue;
                case ASTEROID_CRATER:    drawCachedZone(canvas, id, cx, cy, w, h, 28f * dp, 2, 640, 0L,   camX, camY, viewW, viewH, (c, p, sp) -> drawDetailedAsteroidCrater25D(c, p, sp, 0f, 0f, w, h, 0f)); drawMegaLiveOverlay(canvas, paint, strokePaint, b.type, cx, cy, w, h, starPhase); continue;
                case VOLCANO:            drawCachedZone(canvas, id, cx, cy, w, h, 36f * dp, 2, 640, 0L,   camX, camY, viewW, viewH, (c, p, sp) -> drawDetailedVolcano25D(c, p, sp, 0f, 0f, w, h, 0f)); drawMegaLiveOverlay(canvas, paint, strokePaint, b.type, cx, cy, w, h, starPhase); continue;
                case HIMALAYA_MOUNTAINS: drawCachedZone(canvas, id, cx, cy, w, h, 32f * dp, 3, 512, 0L,   camX, camY, viewW, viewH, (c, p, sp) -> drawDetailedHimalayaMountains25D(c, p, sp, 0f, 0f, w, h, 0f)); drawMegaLiveOverlay(canvas, paint, strokePaint, b.type, cx, cy, w, h, starPhase); continue;
                case HOSPITAL:           drawRealisticHospital25D(canvas, paint, strokePaint, cx, cy, w, h, starPhase); continue;
                case POLICE:             drawRealisticPolice25D(canvas, paint, strokePaint, cx, cy, w, h, starPhase); continue;
                default:                 drawRealisticCityBuilding25D(canvas, paint, strokePaint, cx, cy, w, h, b.styleId % 8, starPhase); continue;
            }
        }

        // 3. Roadside Trees
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0, n = trees.size(); i < n; i++) {
            TreeObstacle t = trees.get(i);
            float dx = getShortestDist(camX, t.x); if (Math.abs(dx) > viewW + t.radius) continue;
            float dy = getShortestDist(camY, t.y); if (Math.abs(dy) > viewH + t.radius) continue;
            float cx = camX + dx, cy = camY + dy, r = t.radius;
            paint.setColor(0x44000000); canvas.drawCircle(cx + 6f * dp, cy + 7f * dp, r * 1.05f, paint);
            paint.setColor(treeDark); canvas.drawCircle(cx, cy, r, paint);
            canvas.drawCircle(cx - r * 0.48f, cy - r * 0.32f, r * 0.68f, paint); canvas.drawCircle(cx + r * 0.48f, cy - r * 0.28f, r * 0.65f, paint);
            canvas.drawCircle(cx - r * 0.38f, cy + r * 0.45f, r * 0.66f, paint); canvas.drawCircle(cx + r * 0.42f, cy + r * 0.42f, r * 0.64f, paint);
            paint.setColor(treeMid); canvas.drawCircle(cx - r * 0.12f, cy - r * 0.12f, r * 0.72f, paint);
            paint.setColor(treeSun); canvas.drawCircle(cx - r * 0.28f, cy - r * 0.28f, r * 0.42f, paint); canvas.drawCircle(cx + r * 0.22f, cy - r * 0.20f, r * 0.28f, paint);
        }
    }

    // Lightweight 60 FPS Live Animations Over Static-Tiled Mega-Zones (Crater, Volcano, Himalaya)
    private void drawMegaLiveOverlay(Canvas canvas, Paint paint, Paint strokePaint, ZoneType type, float cx, float cy, float w, float h, float starPhase) {
        float pulse = 0.5f + 0.5f * (float) Math.sin(starPhase * 4.5f);
        paint.setStyle(Paint.Style.FILL);
        if (type == ZoneType.VOLCANO) {
            float vx = cx - w * 0.02f, vy = cy - h * 0.02f;
            paint.setColor(Color.argb((int) (45 + pulse * 65), 254, 240, 138)); canvas.drawCircle(vx + w * 0.02f, vy + h * 0.05f, w * (0.14f + pulse * 0.03f), paint);
            drawConstructionDustAndSmoke(canvas, paint, vx - w * 0.15f, vy - h * 0.20f, starPhase * 0.75f, true);
        } else if (type == ZoneType.ASTEROID_CRATER) {
            float coreX = cx + w * 0.08f, coreY = cy - h * 0.04f;
            paint.setColor(Color.argb((int) (40 + pulse * 60), 249, 115, 22)); canvas.drawCircle(coreX, coreY, w * (0.06f + pulse * 0.015f), paint);
            drawConstructionDustAndSmoke(canvas, paint, coreX, coreY, starPhase * 0.8f, true);
        }
        float ang = (type == ZoneType.VOLCANO ? -0.26f : 0.22f) * starPhase;
        float hx = cx + (float) Math.cos(ang) * w * 0.38f, hy = cy + (float) Math.sin(ang) * h * 0.30f;
        canvas.save(); canvas.translate(hx, hy); canvas.rotate((float) Math.toDegrees(ang) + (type == ZoneType.VOLCANO ? -90f : 90f));
        paint.setColor(0x40000000); tempRect.set(14f * dp, 18f * dp, 36f * dp, 28f * dp); canvas.drawOval(tempRect, paint);
        paint.setColor(type == ZoneType.VOLCANO ? 0xFFFACC15 : 0xFFDC2626); canvas.drawRect(-18f * dp, -2f * dp, -2f * dp, 2f * dp, paint);
        tempRect.set(-7f * dp, -5.5f * dp, 12f * dp, 5.5f * dp); canvas.drawOval(tempRect, paint);
        paint.setColor(0xFF38BDF8); tempRect.set(2f * dp, -4f * dp, 11f * dp, 4f * dp); canvas.drawOval(tempRect, paint);
        canvas.rotate(starPhase * 30f); strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFFE2E8F0); strokePaint.setStrokeWidth(2f * dp);
        canvas.drawLine(-19f * dp, -19f * dp, 19f * dp, 19f * dp, strokePaint); canvas.drawLine(-19f * dp, 19f * dp, 19f * dp, -19f * dp, strokePaint);
        canvas.restore();
    }

    // Realistic 2.5D Extruded Building Helper (drop shadow + 3D south/east wall + sunlit/night windows + parapet roof)
    private void drawExtrudedSlab(Canvas canvas, Paint paint, Paint strokePaint, float l, float t, float r, float b, float elev, int wallCol, int roofCol, int rimCol, boolean windows) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x48000000); tempRect.set(l + elev * 1.15f, t + elev * 1.25f, r + elev * 1.15f, b + elev * 1.25f); canvas.drawRoundRect(tempRect, 6f * dp, 6f * dp, paint);
        paint.setColor(wallCol); tempRect.set(l, t + elev * 0.45f, r + elev * 0.35f, b + elev * 0.65f); canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);
        if (windows) {
            paint.setColor(isSunnyDay ? 0xFF93C5FD : 0xFFFDE047);
            for (float wx = l + 8f * dp; wx < r - 8f * dp; wx += 11f * dp) canvas.drawRect(wx, b + elev * 0.14f, wx + 5.5f * dp, b + elev * 0.44f, paint);
        }
        paint.setColor(roofCol); tempRect.set(l, t, r, b); canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(rimCol); strokePaint.setStrokeWidth(1.8f * dp); canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, strokePaint);
        paint.setStyle(Paint.Style.FILL);
    }

    // Realistic Real-Life 2.5D Urban Buildings (8 architectural styles in compact horizontal code)
    private void drawRealisticCityBuilding25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, int style, float starPhase) {
        int lotCol = isSunnyDay ? 0xFFC5C9CE : 0xFF162030, wallD = isSunnyDay ? 0xFF475569 : 0xFF1E293B, roofL = isSunnyDay ? 0xFFE2E8F0 : 0xFF334155, roofM = isSunnyDay ? 0xFFCBD5E1 : 0xFF283548, glass = isSunnyDay ? 0xFF0284C7 : 0xFF0EA5E9;
        paint.setStyle(Paint.Style.FILL); paint.setColor(lotCol); tempRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(tempRect, 9f * dp, 9f * dp, paint);
        if (style == 0) { // L-Shaped Modern Apartment + Garden Lawn, Penthouse, Water Tank & AC Chillers
            paint.setColor(isSunnyDay ? 0xFF65A30D : 0xFF14532D); canvas.drawRect(cx - w * 0.10f, cy - h * 0.10f, cx + w * 0.86f, cy + h * 0.86f, paint);
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.88f, cy - h * 0.88f, cx + w * 0.88f, cy - h * 0.16f, 10f * dp, wallD, roofL, 0xFF94A3B8, true);
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.88f, cy - h * 0.22f, cx - w * 0.16f, cy + h * 0.88f, 10f * dp, wallD, roofL, 0xFF94A3B8, true);
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.72f, cy - h * 0.72f, cx - w * 0.24f, cy - h * 0.34f, 4f * dp, 0xFF64748B, roofM, 0xFF94A3B8, false);
            drawRooftopAC(canvas, paint, cx + w * 0.22f, cy - h * 0.52f); drawRooftopAC(canvas, paint, cx + w * 0.50f, cy - h * 0.52f); drawRooftopAC(canvas, paint, cx - w * 0.52f, cy + h * 0.34f);
            paint.setColor(0xFF94A3B8); canvas.drawCircle(cx - w * 0.52f, cy + h * 0.64f, 8f * dp, paint); paint.setColor(0xFFE2E8F0); canvas.drawCircle(cx - w * 0.54f, cy + h * 0.62f, 5f * dp, paint);
        } else if (style == 1) { // Twin Corporate Skyscrapers + Glass Skybridge + Blinking Aviation Beacons
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.88f, cy - h * 0.84f, cx - w * 0.16f, cy + h * 0.84f, 14f * dp, 0xFF1E293B, roofM, 0xFF64748B, true);
            drawExtrudedSlab(canvas, paint, strokePaint, cx + w * 0.16f, cy - h * 0.84f, cx + w * 0.88f, cy + h * 0.84f, 14f * dp, 0xFF1E293B, roofM, 0xFF64748B, true);
            paint.setColor(glass); canvas.drawRect(cx - w * 0.76f, cy - h * 0.66f, cx - w * 0.28f, cy + h * 0.66f, paint); canvas.drawRect(cx + w * 0.28f, cy - h * 0.66f, cx + w * 0.76f, cy + h * 0.66f, paint);
            paint.setColor(0xFF38BDF8); canvas.drawRect(cx - w * 0.20f, cy - 11f * dp, cx + w * 0.20f, cy + 11f * dp, paint);
            strokePaint.setColor(0xFFE0F2FE); strokePaint.setStrokeWidth(1.5f * dp); canvas.drawLine(cx - w * 0.20f, cy, cx + w * 0.20f, cy, strokePaint);
            if (((int) (starPhase * 5f)) % 2 == 0) { paint.setColor(0xFFEF4444); canvas.drawCircle(cx - w * 0.52f, cy - h * 0.74f, 3.2f * dp, paint); canvas.drawCircle(cx + w * 0.52f, cy + h * 0.74f, 3.2f * dp, paint); }
        } else if (style == 2) { // Solar-Powered Tech Campus (Blue Photovoltaic Arrays + Atrium Skylight)
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.88f, cy - h * 0.86f, cx + w * 0.88f, cy + h * 0.86f, 10f * dp, wallD, roofL, 0xFF94A3B8, true);
            paint.setColor(0xFF1D4ED8);
            for (int r = 0; r < 2; r++) for (int c = 0; c < 3; c++) {
                float sx = cx - w * 0.74f + c * (w * 0.52f), sy = cy - h * 0.72f + r * (h * 0.44f);
                canvas.drawRect(sx, sy, sx + w * 0.42f, sy + h * 0.30f, paint);
                strokePaint.setColor(0xFF93C5FD); strokePaint.setStrokeWidth(1f * dp); canvas.drawLine(sx, sy + h * 0.15f, sx + w * 0.42f, sy + h * 0.15f, strokePaint);
            }
            paint.setColor(glass); tempRect.set(cx - w * 0.56f, cy + h * 0.28f, cx + w * 0.56f, cy + h * 0.68f); canvas.drawRoundRect(tempRect, 6f * dp, 6f * dp, paint);
            paint.setColor(0xFFBAE6FD); canvas.drawRect(cx - w * 0.50f, cy + h * 0.44f, cx + w * 0.50f, cy + h * 0.50f, paint);
        } else if (style == 3) { // European Courtyard Apartment Block (Terracotta Roof + Central Garden & Fountain)
            int terraD = isSunnyDay ? 0xFF9C5B34 : 0xFF5C341D, terraL = isSunnyDay ? 0xFFC27849 : 0xFF784527;
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.88f, cy - h * 0.88f, cx + w * 0.88f, cy + h * 0.88f, 11f * dp, 0xFF78350F, terraD, terraL, true);
            paint.setColor(terraL); canvas.drawRect(cx - w * 0.84f, cy - h * 0.84f, cx + w * 0.84f, cy - h * 0.42f, paint); canvas.drawRect(cx - w * 0.84f, cy - h * 0.84f, cx - w * 0.42f, cy + h * 0.84f, paint);
            paint.setColor(isSunnyDay ? 0xFF15803D : 0xFF064E3B); tempRect.set(cx - w * 0.42f, cy - h * 0.42f, cx + w * 0.42f, cy + h * 0.42f); canvas.drawRoundRect(tempRect, 6f * dp, 6f * dp, paint);
            paint.setColor(0xFFE2E8F0); canvas.drawCircle(cx, cy, w * 0.14f, paint); paint.setColor(0xFF38BDF8); canvas.drawCircle(cx, cy, w * 0.09f, paint);
        } else if (style == 4) { // Stepped Art-Deco High-Rise Tower + Rooftop Helipad
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.86f, cy - h * 0.86f, cx + w * 0.86f, cy + h * 0.86f, 13f * dp, wallD, roofM, 0xFF94A3B8, true);
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.62f, cy - h * 0.62f, cx + w * 0.62f, cy + h * 0.62f, 9f * dp, 0xFF334155, roofL, 0xFFCBD5E1, true);
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.36f, cy - h * 0.36f, cx + w * 0.36f, cy + h * 0.36f, 6f * dp, 0xFF1E293B, 0xFF334155, 0xFFFACC15, false);
            strokePaint.setColor(0xFFFACC15); strokePaint.setStrokeWidth(2f * dp); canvas.drawCircle(cx, cy, w * 0.22f, strokePaint);
            paint.setColor(Color.WHITE); canvas.drawRect(cx - 5f * dp, cy - 7f * dp, cx - 2.5f * dp, cy + 7f * dp, paint); canvas.drawRect(cx + 2.5f * dp, cy - 7f * dp, cx + 5f * dp, cy + 7f * dp, paint); canvas.drawRect(cx - 5f * dp, cy - 1.5f * dp, cx + 5f * dp, cy + 1.5f * dp, paint);
        } else if (style == 5) { // U-Shaped Commercial Mall + Front Parking Bays with Cars
            paint.setColor(0xFF334155); canvas.drawRect(cx - w * 0.32f, cy - h * 0.84f, cx + w * 0.32f, cy + h * 0.28f, paint);
            for (int c = -2; c <= 2; c++) {
                float py = cy - h * 0.62f + (c + 2) * 16f * dp;
                paint.setColor((c % 2 == 0) ? 0xFFF8FAFC : 0xFFEF4444); tempRect.set(cx - w * 0.24f, py, cx - w * 0.06f, py + 9f * dp); canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
                paint.setColor((c % 2 == 0) ? 0xFF38BDF8 : 0xFFFACC15); tempRect.set(cx + w * 0.06f, py, cx + w * 0.24f, py + 9f * dp); canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
            }
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.88f, cy - h * 0.84f, cx - w * 0.34f, cy + h * 0.86f, 9f * dp, wallD, 0xFFD6D3D1, 0xFF94A3B8, true);
            drawExtrudedSlab(canvas, paint, strokePaint, cx + w * 0.34f, cy - h * 0.84f, cx + w * 0.88f, cy + h * 0.86f, 9f * dp, wallD, 0xFFD6D3D1, 0xFF94A3B8, true);
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.88f, cy + h * 0.28f, cx + w * 0.88f, cy + h * 0.86f, 9f * dp, wallD, roofL, 0xFF94A3B8, true);
            paint.setColor(0xFF38BDF8); canvas.drawRect(cx - w * 0.45f, cy + h * 0.46f, cx + w * 0.45f, cy + h * 0.66f, paint);
        } else if (style == 6) { // Futuristic Cylindrical Glass Tower (Radial Mullions + Sunlit Dome)
            paint.setColor(0x50000000); canvas.drawCircle(cx + 12f * dp, cy + 14f * dp, w * 0.78f, paint);
            paint.setColor(0xFF1E293B); canvas.drawCircle(cx + 3f * dp, cy + 5f * dp, w * 0.76f, paint);
            paint.setColor(glass); canvas.drawCircle(cx, cy, w * 0.74f, paint);
            paint.setColor(0xFF7DD3FC); canvas.drawCircle(cx - w * 0.14f, cy - h * 0.14f, w * 0.46f, paint);
            paint.setColor(0xFFE0F2FE); canvas.drawCircle(cx - w * 0.20f, cy - h * 0.20f, w * 0.22f, paint);
            strokePaint.setColor(0xFF0F172A); strokePaint.setStrokeWidth(1.6f * dp);
            for (int k = 0; k < 6; k++) { double a = k * (Math.PI / 3.0); canvas.drawLine(cx - (float) Math.cos(a) * w * 0.74f, cy - (float) Math.sin(a) * h * 0.74f, cx + (float) Math.cos(a) * w * 0.74f, cy + (float) Math.sin(a) * h * 0.74f, strokePaint); }
            canvas.drawCircle(cx, cy, w * 0.74f, strokePaint); paint.setColor(0xFF334155); canvas.drawCircle(cx, cy, w * 0.18f, paint);
        } else { // Industrial Logistics Warehouse (Sawtooth Skylights + Loading Bays + Delivery Trucks)
            drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.88f, cy - h * 0.86f, cx + w * 0.88f, cy + h * 0.66f, 8f * dp, 0xFF44403C, 0xFF78716C, 0xFFA8A29E, false);
            for (int k = -1; k <= 1; k++) {
                float sy = cy - h * 0.10f + k * h * 0.42f;
                paint.setColor(0xFF57534E); canvas.drawRect(cx - w * 0.74f, sy - 8f * dp, cx + w * 0.74f, sy + 8f * dp, paint);
                paint.setColor(0xFFBAE6FD); canvas.drawRect(cx - w * 0.72f, sy - 4f * dp, cx + w * 0.72f, sy + 2f * dp, paint);
            }
            paint.setColor(0xFF334155); canvas.drawRect(cx - w * 0.80f, cy + h * 0.68f, cx + w * 0.80f, cy + h * 0.94f, paint);
            paint.setColor(0xFFF8FAFC); canvas.drawRect(cx - w * 0.56f, cy + h * 0.72f, cx - w * 0.14f, cy + h * 0.90f, paint); canvas.drawRect(cx + w * 0.16f, cy + h * 0.72f, cx + w * 0.58f, cy + h * 0.90f, paint);
        }
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF0D1B2A); strokePaint.setStrokeWidth(2.0f * dp);
        tempRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(tempRect, 9f * dp, 9f * dp, strokePaint);
    }

    // Realistic 2.5D Medical Center Hospital (Cross Wings, Helipad, Glass Atrium, AC Units & Ambulances)
    private void drawRealisticHospital25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(isSunnyDay ? 0xFFB8C4B8 : 0xFF132230); tempRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(tempRect, 14f * dp, 14f * dp, paint);
        drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.42f, cy - h * 0.92f, cx + w * 0.42f, cy + h * 0.92f, 12f * dp, 0xFF64748B, 0xFFE2E8F0, 0xFF94A3B8, true);
        drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.92f, cy - h * 0.42f, cx + w * 0.92f, cy + h * 0.42f, 12f * dp, 0xFF64748B, 0xFFF8FAFC, 0xFFCBD5E1, true);
        paint.setColor(0xFF0284C7); canvas.drawRect(cx - w * 0.76f, cy - h * 0.24f, cx - w * 0.46f, cy + h * 0.24f, paint); canvas.drawRect(cx + w * 0.46f, cy - h * 0.24f, cx + w * 0.76f, cy + h * 0.24f, paint);
        paint.setColor(0xFFEF4444); canvas.drawRect(cx - 7f * dp, cy - 22f * dp, cx + 7f * dp, cy + 22f * dp, paint); canvas.drawRect(cx - 22f * dp, cy - 7f * dp, cx + 22f * dp, cy + 7f * dp, paint);
        paint.setColor(0xFF334155); canvas.drawCircle(cx, cy + h * 0.64f, 22f * dp, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFFFACC15); strokePaint.setStrokeWidth(2.4f * dp); canvas.drawCircle(cx, cy + h * 0.64f, 20f * dp, strokePaint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE);
        canvas.drawRect(cx - 7f * dp, cy + h * 0.64f - 9f * dp, cx - 3.5f * dp, cy + h * 0.64f + 9f * dp, paint); canvas.drawRect(cx + 3.5f * dp, cy + h * 0.64f - 9f * dp, cx + 7f * dp, cy + h * 0.64f + 9f * dp, paint); canvas.drawRect(cx - 7f * dp, cy + h * 0.64f - 2f * dp, cx + 7f * dp, cy + h * 0.64f + 2f * dp, paint);
        boolean flash = ((int) (starPhase * 8f)) % 2 == 0;
        for (int a = 0; a < 2; a++) {
            float ax = cx - w * 0.72f + a * 26f * dp, ay = cy + h * 0.68f;
            paint.setColor(Color.WHITE); tempRect.set(ax - 7f * dp, ay - 12f * dp, ax + 7f * dp, ay + 12f * dp); canvas.drawRoundRect(tempRect, 2.5f * dp, 2.5f * dp, paint);
            paint.setColor(0xFFEF4444); canvas.drawRect(ax - 5f * dp, ay - 2f * dp, ax + 5f * dp, ay + 2f * dp, paint);
            paint.setColor(flash ? 0xFFEF4444 : 0xFF38BDF8); canvas.drawCircle(ax, ay - 8f * dp, 2.4f * dp, paint);
        }
        drawRooftopAC(canvas, paint, cx - w * 0.22f, cy - h * 0.66f); drawRooftopAC(canvas, paint, cx + w * 0.22f, cy - h * 0.66f);
    }

    // Realistic 2.5D Police Headquarters (Extruded Navy HQ, Radar Dome, Patrol Cruisers & Flashing Lightbars)
    private void drawRealisticPolice25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF334155); tempRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(tempRect, 14f * dp, 14f * dp, paint);
        drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.88f, cy - h * 0.88f, cx + w * 0.88f, cy + h * 0.24f, 11f * dp, 0xFF1E3A8A, 0xFF2563EB, 0xFF93C5FD, true);
        drawExtrudedSlab(canvas, paint, strokePaint, cx - w * 0.62f, cy - h * 0.66f, cx + w * 0.62f, cy + h * 0.04f, 6f * dp, 0xFF1E293B, 0xFFF8FAFC, 0xFF38BDF8, false);
        paint.setColor(0xFF1D4ED8); canvas.drawCircle(cx, cy - h * 0.31f, 16f * dp, paint); paint.setColor(0xFF38BDF8); canvas.drawCircle(cx, cy - h * 0.31f, 9f * dp, paint);
        paint.setColor(0xFFE2E8F0); canvas.drawCircle(cx + w * 0.44f, cy - h * 0.50f, 9f * dp, paint);
        boolean siren = ((int) (starPhase * 10f)) % 2 == 0;
        for (int c = -2; c <= 2; c++) {
            float px = cx + c * (w * 0.30f), py = cy + h * 0.64f;
            paint.setColor(0xFF0F172A); tempRect.set(px - 7f * dp, py - 12f * dp, px + 7f * dp, py + 12f * dp); canvas.drawRoundRect(tempRect, 2.5f * dp, 2.5f * dp, paint);
            paint.setColor(Color.WHITE); canvas.drawRect(px - 6f * dp, py - 4f * dp, px + 6f * dp, py + 4f * dp, paint);
            paint.setColor(siren ? 0xFFEF4444 : 0xFF38BDF8); canvas.drawRect(px - 5f * dp, py - 2f * dp, px, py + 1f * dp, paint);
            paint.setColor(siren ? 0xFF38BDF8 : 0xFFEF4444); canvas.drawRect(px, py - 2f * dp, px + 5f * dp, py + 1f * dp, paint);
        }
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF0D1B2A); strokePaint.setStrokeWidth(2.4f * dp);
        tempRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(tempRect, 14f * dp, 14f * dp, strokePaint);
    }

    // ==================== LANDMARK 1: MEDITERRANEAN LUXURY HOTEL & MULTI-POOL RESORT ====================
    private void drawDetailedHotelPoolEstate25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        int baseEarthCol = isSunnyDay ? 0xFFC8B598 : (isMoonlightMode ? 0xFF1E2631 : 0xFF111722);
        int lawnGreenCol = isSunnyDay ? 0xFF4F7932 : (isMoonlightMode ? 0xFF163A24 : 0xFF0C2617);
        int darkFoliageCol = isSunnyDay ? 0xFF2E5222 : (isMoonlightMode ? 0xFF0F291A : 0xFF07190F);
        int flagstoneBase = isSunnyDay ? 0xFFB6BEBC : 0xFF475569, flagstoneLight = isSunnyDay ? 0xFFCBD2D0 : 0xFF64748B, flagstoneDark = isSunnyDay ? 0xFF9DA7A5 : 0xFF334155;
        int creamDeckCol = isSunnyDay ? 0xFFEAE3D2 : 0xFF94A3B8, creamShadowCol = isSunnyDay ? 0xFFCFC5B0 : 0xFF64748B;
        int terracottaDark = isSunnyDay ? 0xFF9C5B34 : 0xFF5C341D, terracottaLight = isSunnyDay ? 0xFFB87044 : 0xFF784527;
        int flatRoofGrey = isSunnyDay ? 0xFFD5DBD8 : 0xFF475569, flatRoofWhite = isSunnyDay ? 0xFFEEF2F5 : 0xFF64748B, poolRimWhite = isSunnyDay ? 0xFFF8FAFC : 0xFFCBD5E1;
        int waterOuter = isSunnyDay ? 0xFF29C5F6 : 0xFF0284C7, waterMid = isSunnyDay ? 0xFF00B0FF : 0xFF0369A1, waterDeep = isSunnyDay ? 0xFF0091EA : 0xFF075985, waterShallow = isSunnyDay ? 0xFF70E1FF : 0xFF38BDF8;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x44000000); subRect.set(cx - w + 10f * dp, cy - h + 12f * dp, cx + w + 10f * dp, cy + h + 12f * dp); canvas.drawRoundRect(subRect, 26f * dp, 26f * dp, paint);
        tempRect.set(cx - w, cy - h, cx + w, cy + h); paint.setColor(baseEarthCol); canvas.drawRoundRect(tempRect, 26f * dp, 26f * dp, paint);

        canvas.save(); tempPath.reset(); tempPath.addRoundRect(tempRect, 26f * dp, 26f * dp, Path.Direction.CW); canvas.clipPath(tempPath);

        paint.setColor(darkFoliageCol); canvas.drawRect(cx - w, cy - h, cx - w * 0.25f, cy + h * 0.12f, paint);
        canvas.drawCircle(cx - w * 0.55f, cy + h * 0.08f, w * 0.35f, paint);
        subRect.set(cx + w * 0.45f, cy - h * 0.15f, cx + w * 0.78f, cy + h * 0.85f); canvas.drawOval(subRect, paint);
        paint.setColor(lawnGreenCol); subRect.set(cx - w * 0.72f, cy + h * 0.62f, cx + w * 0.65f, cy + h * 1.18f); canvas.drawOval(subRect, paint);

        paint.setColor(isSunnyDay ? 0xFFA48E6E : 0xFF1E242B); subRect.set(cx - w * 1.05f, cy + h * 0.06f, cx - w * 0.32f, cy + h * 0.88f); canvas.drawOval(subRect, paint);
        canvas.save(); canvas.translate(cx - w * 0.55f, cy + h * 0.80f); canvas.rotate(-22f);
        paint.setColor(0xFF5C5346); subRect.set(-20f * dp, -10f * dp, 20f * dp, 10f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFFCBD5E1); strokePaint.setStrokeWidth(1.2f * dp);
        canvas.drawRect(-16f * dp, -7f * dp, 16f * dp, 7f * dp, strokePaint); canvas.drawLine(0f, -7f * dp, 0f, 7f * dp, strokePaint); canvas.restore();

        tempPath.reset(); tempPath.moveTo(cx - w * 0.68f, cy + h * 0.98f); tempPath.quadTo(cx - w * 0.08f, cy + h * 0.58f, cx + w * 0.34f, cy + h * 0.98f);
        strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setColor(creamShadowCol); strokePaint.setStrokeWidth(14f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(creamDeckCol); strokePaint.setStrokeWidth(10f * dp); canvas.drawPath(tempPath, strokePaint);

        // Organic Grey Flagstone Lagoon Patio
        float poolCX = cx - w * 0.01f, poolCY = cy + h * 0.12f, poolR = w * 0.25f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(flagstoneDark); subRect.set(poolCX - w * 0.34f, poolCY - h * 0.35f, poolCX + w * 0.35f, poolCY + h * 0.36f); canvas.drawOval(subRect, paint);
        paint.setColor(flagstoneBase); subRect.set(poolCX - w * 0.33f, poolCY - h * 0.34f, poolCX + w * 0.34f, poolCY + h * 0.35f); canvas.drawOval(subRect, paint);
        subRect.set(poolCX - w * 0.39f, poolCY + h * 0.06f, poolCX - w * 0.16f, poolCY + h * 0.44f); canvas.drawOval(subRect, paint);

        float[][] stonePatches = { { -0.26f, -0.18f, 22f, 14f }, { -0.18f, -0.27f, 25f, 15f }, { 0.04f, -0.28f, 28f, 14f }, { 0.22f, -0.20f, 24f, 16f }, { 0.27f, -0.02f, 20f, 26f }, { 0.25f, 0.18f, 24f, 18f }, { 0.12f, 0.28f, 28f, 15f }, { -0.08f, 0.29f, 26f, 14f }, { -0.25f, 0.22f, 22f, 16f }, { -0.30f, 0.04f, 18f, 24f }, { 0.18f, 0.26f, 22f, 14f }, { -0.22f, -0.08f, 20f, 15f } };
        for (int i = 0; i < stonePatches.length; i++) {
            paint.setColor((i % 2 == 0) ? flagstoneLight : flagstoneDark);
            float sx = poolCX + stonePatches[i][0] * w, sy = poolCY + stonePatches[i][1] * h, srw = stonePatches[i][2] * dp, srh = stonePatches[i][3] * dp;
            subRect.set(sx - srw, sy - srh, sx + srw, sy + srh); canvas.drawRoundRect(subRect, 8f * dp, 8f * dp, paint);
        }

        float stepCX = cx - w * 0.28f, stepCY = cy - h * 0.33f;
        paint.setColor(creamShadowCol); canvas.drawCircle(stepCX, stepCY, w * 0.082f, paint);
        paint.setColor(creamDeckCol); canvas.drawCircle(stepCX, stepCY, w * 0.068f, paint);
        paint.setColor(0xFFF8FAFC); canvas.drawCircle(stepCX, stepCY, w * 0.052f, paint);
        strokePaint.setColor(0xFF9D174D); strokePaint.setStrokeWidth(7f * dp); subRect.set(stepCX - w * 0.06f, stepCY + h * 0.04f, stepCX + w * 0.06f, stepCY + h * 0.16f); canvas.drawArc(subRect, 115f, 130f, false, strokePaint);

        // Central Freeform Lagoon Pool, Island Jacuzzi & 3 Bridges
        paint.setStyle(Paint.Style.FILL);
        buildLagoonPoolPath(tempPath, poolCX, poolCY, poolR, poolR, 1.05f); paint.setColor(poolRimWhite); canvas.drawPath(tempPath, paint);
        buildLagoonPoolPath(tempPath, poolCX, poolCY, poolR, poolR, 1.00f); paint.setColor(waterOuter); canvas.drawPath(tempPath, paint);
        buildLagoonPoolPath(tempPath, poolCX + 4f * dp, poolCY + 3f * dp, poolR, poolR, 0.92f); paint.setColor(waterShallow); canvas.drawPath(tempPath, paint);
        buildLagoonPoolPath(tempPath, poolCX, poolCY, poolR, poolR, 0.84f); paint.setColor(waterMid); canvas.drawPath(tempPath, paint);
        buildLagoonPoolPath(tempPath, poolCX - 4f * dp, poolCY - 2f * dp, poolR, poolR, 0.62f); paint.setColor(waterDeep); canvas.drawPath(tempPath, paint);
        if (!isSunnyDay) {
            paint.setColor(0x5538BDF8);
            canvas.drawCircle(poolCX - poolR * 0.42f, poolCY + poolR * 0.25f, 34f * dp, paint);
            canvas.drawCircle(poolCX + poolR * 0.45f, poolCY + poolR * 0.15f, 34f * dp, paint);
            canvas.drawCircle(poolCX, poolCY - poolR * 0.48f, 28f * dp, paint);
        }
        drawAnimatedWaterRipples(canvas, strokePaint, poolCX - poolR * 0.35f, poolCY + poolR * 0.18f, poolR * 0.38f, poolR * 0.26f, starPhase);
        drawAnimatedWaterRipples(canvas, strokePaint, poolCX + poolR * 0.42f, poolCY + poolR * 0.16f, poolR * 0.34f, poolR * 0.32f, starPhase + 1.7f);
        drawAnimatedWaterRipples(canvas, strokePaint, poolCX - poolR * 0.04f, poolCY - poolR * 0.52f, poolR * 0.36f, poolR * 0.18f, starPhase + 3.1f);

        float miniIslX = poolCX - poolR * 0.56f, miniIslY = poolCY + poolR * 0.42f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(poolRimWhite); canvas.drawCircle(miniIslX, miniIslY, 13f * dp, paint);
        paint.setColor(lawnGreenCol); canvas.drawCircle(miniIslX, miniIslY, 10f * dp, paint); drawResortPalmTree(canvas, strokePaint, paint, miniIslX, miniIslY, 11f * dp);

        float islX = poolCX + poolR * 0.10f, islY = poolCY - poolR * 0.04f, islR = poolR * 0.46f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x33000000); canvas.drawCircle(islX + 4f * dp, islY + 5f * dp, islR, paint);
        paint.setColor(poolRimWhite); canvas.drawCircle(islX, islY, islR, paint);
        paint.setColor(creamDeckCol); canvas.drawCircle(islX, islY, islR * 0.92f, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.BUTT); strokePaint.setColor(0xFF8D6E63); strokePaint.setStrokeWidth(7f * dp);
        subRect.set(islX - islR * 0.72f, islY - islR * 0.72f, islX + islR * 0.72f, islY + islR * 0.72f);
        canvas.drawArc(subRect, -65f, 110f, false, strokePaint); canvas.drawArc(subRect, 110f, 95f, false, strokePaint);

        float jacR = islR * 0.46f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(poolRimWhite); canvas.drawCircle(islX, islY, jacR + 3f * dp, paint);
        paint.setColor(waterOuter); canvas.drawCircle(islX, islY, jacR, paint); paint.setColor(waterMid); canvas.drawCircle(islX, islY, jacR * 0.70f, paint);
        paint.setColor(poolRimWhite); canvas.drawCircle(islX, islY, 2.5f * dp, paint);
        strokePaint.setStyle(Paint.Style.STROKE);
        for (int r = 0; r < 3; r++) {
            float p = ((starPhase * 0.45f) + r * 0.33f) % 1.0f;
            strokePaint.setColor(Color.argb(Math.max(0, Math.round((1f - p) * 190f)), 224, 247, 250)); strokePaint.setStrokeWidth(1.5f * dp);
            canvas.drawCircle(islX, islY, 3f * dp + p * (jacR * 0.85f), strokePaint);
        }
        drawResortPalmTree(canvas, strokePaint, paint, islX - islR * 0.62f, islY - islR * 0.42f, 16f * dp);
        drawResortPalmTree(canvas, strokePaint, paint, islX - islR * 0.68f, islY + islR * 0.15f, 14f * dp);
        drawResortPalmTree(canvas, strokePaint, paint, islX + islR * 0.64f, islY - islR * 0.12f, 15f * dp);
        drawResortPalmTree(canvas, strokePaint, paint, islX - islR * 0.15f, islY + islR * 0.72f, 13f * dp);

        drawPoolFootbridge(canvas, paint, strokePaint, islX + islR * 0.65f, islY - islR * 0.65f, poolCX + poolR * 0.56f, poolCY - poolR * 0.52f);
        drawPoolFootbridge(canvas, paint, strokePaint, islX - islR * 0.18f, islY + islR * 0.90f, poolCX - poolR * 0.16f, poolCY + poolR * 0.86f);
        drawPoolFootbridge(canvas, paint, strokePaint, islX - islR * 0.92f, islY - islR * 0.15f, poolCX - poolR * 0.44f, poolCY - poolR * 0.12f);
        drawConicalRoof25D(canvas, paint, poolCX - poolR * 0.58f, poolCY - poolR * 0.08f, 24f * dp, 0xFF8D5B3C, 0xFFA6704F, 0xFF6E442A);

        float kp1X = poolCX - poolR * 0.96f, kp1Y = poolCY + poolR * 0.62f, kp2X = poolCX - poolR * 0.90f, kp2Y = poolCY + poolR * 0.96f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(poolRimWhite); subRect.set(kp1X - 24f * dp, kp1Y - 14f * dp, kp1X + 24f * dp, kp1Y + 14f * dp); canvas.drawOval(subRect, paint);
        paint.setColor(waterOuter); subRect.set(kp1X - 20f * dp, kp1Y - 11f * dp, kp1X + 20f * dp, kp1Y + 11f * dp); canvas.drawOval(subRect, paint);
        paint.setColor(poolRimWhite); canvas.drawCircle(kp2X, kp2Y, 15f * dp, paint); paint.setColor(waterMid); canvas.drawCircle(kp2X, kp2Y, 12f * dp, paint);

        float[][] deckLoungers = { { poolCX - poolR * 0.82f, poolCY + poolR * 0.25f, 65f }, { poolCX - poolR * 0.72f, poolCY + poolR * 0.52f, 40f }, { poolCX - poolR * 0.05f, poolCY + poolR * 0.92f, 0f }, { poolCX + poolR * 0.22f, poolCY + poolR * 0.90f, -15f }, { poolCX + poolR * 0.85f, poolCY + poolR * 0.35f, -65f }, { poolCX + poolR * 0.88f, poolCY - poolR * 0.05f, -90f }, { poolCX + poolR * 0.72f, poolCY - poolR * 0.42f, -125f } };
        for (float[] dl : deckLoungers) {
            canvas.save(); canvas.translate(dl[0], dl[1]); canvas.rotate(dl[2]);
            paint.setColor(0xFF5D4037); subRect.set(-6f * dp, -4f * dp, -1.5f * dp, 4f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);
            subRect.set(1.5f * dp, -4f * dp, 6f * dp, 4f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);
            paint.setColor(0xFFF8FAFC); canvas.drawCircle(0f, -6f * dp, 3.5f * dp, paint); canvas.restore();
        }

        // West Wing: Lap Pool, 4-Quadrant Courtyard & Private Plunge Villas
        RectF westPatio = new RectF(cx - w * 0.67f, cy - h * 0.66f, cx - w * 0.39f, cy - h * 0.40f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(creamShadowCol); subRect.set(westPatio.left - 3f * dp, westPatio.top - 3f * dp, westPatio.right + 3f * dp, westPatio.bottom + 3f * dp); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        paint.setColor(creamDeckCol); canvas.drawRoundRect(westPatio, 4f * dp, 4f * dp, paint);

        RectF lapPool = new RectF(cx - w * 0.61f, cy - h * 0.59f, cx - w * 0.43f, cy - h * 0.47f);
        paint.setColor(poolRimWhite); canvas.drawRect(lapPool.left - 2.5f * dp, lapPool.top - 2.5f * dp, lapPool.right + 2.5f * dp, lapPool.bottom + 2.5f * dp, paint);
        paint.setColor(waterOuter); canvas.drawRect(lapPool, paint);
        paint.setColor(waterMid); canvas.drawRect(lapPool.left + 6f * dp, lapPool.top + 4f * dp, lapPool.right - 6f * dp, lapPool.bottom - 4f * dp, paint);
        drawAnimatedWaterRipples(canvas, strokePaint, lapPool.centerX(), lapPool.centerY(), lapPool.width() * 0.38f, lapPool.height() * 0.32f, starPhase + 0.8f);

        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF1E3A8A);
        for (int i = 0; i < 6; i++) {
            float lx = lapPool.left + 6f * dp + i * (lapPool.width() - 12f * dp) / 5f;
            canvas.drawRect(lx - 2.2f * dp, lapPool.top - 10f * dp, lx + 2.2f * dp, lapPool.top - 4.5f * dp, paint);
            canvas.drawRect(lx - 2.2f * dp, lapPool.bottom + 4.5f * dp, lx + 2.2f * dp, lapPool.bottom + 10f * dp, paint);
        }

        RectF courtRect = new RectF(cx - w * 0.37f, cy - h * 0.82f, cx - w * 0.19f, cy - h * 0.54f);
        paint.setColor(creamDeckCol); canvas.drawRect(courtRect, paint);
        float cMidX = courtRect.centerX(), cMidY = courtRect.centerY(), pad = 5f * dp, gap = 4.5f * dp;
        paint.setColor(lawnGreenCol);
        canvas.drawRect(courtRect.left + pad, courtRect.top + pad, cMidX - gap, cMidY - gap, paint); canvas.drawRect(cMidX + gap, courtRect.top + pad, courtRect.right - pad, cMidY - gap, paint);
        canvas.drawRect(courtRect.left + pad, cMidY + gap, cMidX - gap, courtRect.bottom - pad, paint); canvas.drawRect(cMidX + gap, cMidY + gap, courtRect.right - pad, courtRect.bottom - pad, paint);
        paint.setColor(creamShadowCol); canvas.drawCircle(cMidX, cMidY, 7f * dp, paint); paint.setColor(waterOuter); canvas.drawCircle(cMidX, cMidY, 4.5f * dp, paint);

        RectF leftWing = new RectF(cx - w * 0.82f, cy - h * 0.76f, cx - w * 0.69f, cy - h * 0.34f);
        for (int p = 0; p < 6; p++) {
            float py = leftWing.top + 8f * dp + p * ((leftWing.height() - 16f * dp) / 6f);
            paint.setColor(poolRimWhite); canvas.drawRect(leftWing.left - 11f * dp, py, leftWing.left, py + 14f * dp, paint);
            paint.setColor(waterOuter); canvas.drawRect(leftWing.left - 9.5f * dp, py + 1.5f * dp, leftWing.left - 1f * dp, py + 12.5f * dp, paint);
        }
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, leftWing.left, leftWing.top, leftWing.right, leftWing.bottom, false, terracottaDark, terracottaLight);

        canvas.save(); canvas.translate(cx - w * 0.64f, cy - h * 0.86f); canvas.rotate(-12f);
        paint.setColor(poolRimWhite); canvas.drawRect(-18f * dp, -26f * dp, 18f * dp, -14f * dp, paint);
        paint.setColor(waterOuter); canvas.drawRect(-15f * dp, -24f * dp, -2f * dp, -16f * dp, paint); canvas.drawRect(2f * dp, -24f * dp, 15f * dp, -16f * dp, paint);
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, -28f * dp, -14f * dp, 28f * dp, 14f * dp, true, terracottaDark, terracottaLight); canvas.restore();

        float rowY = cy - h * 0.24f;
        for (int v = 0; v < 3; v++) {
            float vx = cx - w * 0.76f + v * (w * 0.165f), vw = w * 0.15f, vh = h * 0.13f;
            for (int sp = 0; sp < 3; sp++) {
                float pLeft = vx - vw * 0.48f + sp * (vw * 0.33f), pRight = pLeft + vw * 0.28f, pTop = rowY + vh * 0.45f, pBot = rowY + vh * 1.08f;
                paint.setColor(poolRimWhite); canvas.drawRect(pLeft - 1.5f * dp, pTop, pRight + 1.5f * dp, pBot + 1.5f * dp, paint);
                paint.setColor(waterOuter); canvas.drawRect(pLeft, pTop + 2f * dp, pRight, pBot, paint);
                paint.setColor(Color.WHITE); canvas.drawCircle((pLeft + pRight) * 0.5f, pTop + 4f * dp, 2.8f * dp, paint);
            }
            drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, vx - vw * 0.5f, rowY - vh * 0.5f, vx + vw * 0.5f, rowY + vh * 0.5f, true, terracottaDark, terracottaLight);
        }

        // Upper Plaza, Curved Pergola Terrace & Reflective Water Colonnade
        RectF upperPlaza = new RectF(cx - w * 0.19f, cy - h * 0.62f, cx + w * 0.11f, cy - h * 0.36f);
        paint.setColor(creamDeckCol); canvas.drawRect(upperPlaza, paint); paint.setColor(0xFF5D4037);
        for (int r = 0; r < 2; r++) for (int c = 0; c < 5; c++) canvas.drawCircle(upperPlaza.left + 16f * dp + c * 22f * dp, upperPlaza.top + 18f * dp + r * 20f * dp, 3.2f * dp, paint);

        float pergCX = cx + w * 0.37f, pergCY = cy - h * 0.52f;
        paint.setColor(creamDeckCol); subRect.set(pergCX - w * 0.25f, pergCY - h * 0.32f, pergCX + w * 0.25f, pergCY + h * 0.32f); canvas.drawArc(subRect, 90f, 90f, true, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.BUTT); strokePaint.setColor(0xFF6D4C41); strokePaint.setStrokeWidth(8f * dp);
        subRect.set(pergCX - w * 0.22f, pergCY - h * 0.28f, pergCX + w * 0.22f, pergCY + h * 0.28f); canvas.drawArc(subRect, 92f, 86f, false, strokePaint);
        subRect.set(pergCX - w * 0.16f, pergCY - h * 0.20f, pergCX + w * 0.16f, pergCY + h * 0.20f); canvas.drawArc(subRect, 92f, 86f, false, strokePaint);

        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF26A69A);
        canvas.drawRect(cx + w * 0.25f, cy - h * 0.58f, cx + w * 0.30f, cy - h * 0.40f, paint);
        canvas.drawRect(cx + w * 0.32f, cy - h * 0.58f, cx + w * 0.36f, cy - h * 0.36f, paint);
        canvas.drawRect(cx + w * 0.38f, cy - h * 0.58f, cx + w * 0.41f, cy - h * 0.24f, paint);

        // Main Luxury Hotel Megastructure (Terracotta + Flat HVAC Roofs)
        RectF topFlatRoof = new RectF(cx - w * 0.48f, cy - h * 0.98f, cx + w * 0.96f, cy - h * 0.64f);
        paint.setColor(0x44000000); canvas.drawRect(topFlatRoof.left + 8f * dp, topFlatRoof.top + 10f * dp, topFlatRoof.right + 8f * dp, topFlatRoof.bottom + 10f * dp, paint);
        paint.setColor(flatRoofGrey); canvas.drawRect(topFlatRoof, paint);
        strokePaint.setColor(0xFF94A3B8); strokePaint.setStrokeWidth(2f * dp); canvas.drawRect(topFlatRoof, strokePaint);
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, cx - w * 0.50f, cy - h * 0.96f, cx - w * 0.14f, cy - h * 0.84f, true, terracottaDark, terracottaLight);
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, cx - w * 0.18f, cy - h * 0.84f, cx - w * 0.13f, cy - h * 0.62f, false, terracottaDark, terracottaLight);
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, cx - w * 0.05f, cy - h * 0.90f, cx + w * 0.18f, cy - h * 0.74f, true, terracottaDark, terracottaLight);
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, cx - w * 0.06f, cy - h * 0.70f, cx + w * 0.20f, cy - h * 0.62f, true, terracottaDark, terracottaLight);
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, cx + w * 0.64f, cy - h * 0.76f, cx + w * 0.98f, cy - h * 0.66f, true, terracottaDark, terracottaLight);

        RectF rightWingFlat = new RectF(cx + w * 0.38f, cy - h * 0.66f, cx + w * 0.66f, cy + h * 0.46f);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x44000000); canvas.drawRect(rightWingFlat.left + 8f * dp, rightWingFlat.top + 10f * dp, rightWingFlat.right + 8f * dp, rightWingFlat.bottom + 10f * dp, paint);
        paint.setColor(flatRoofWhite); canvas.drawRect(rightWingFlat, paint);
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, cx + w * 0.19f, cy - h * 0.66f, cx + w * 0.52f, cy - h * 0.58f, true, terracottaDark, terracottaLight);
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, cx + w * 0.45f, cy - h * 0.66f, cx + w * 0.53f, cy - h * 0.14f, false, terracottaDark, terracottaLight);
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, cx + w * 0.37f, cy - h * 0.16f, cx + w * 0.45f, cy + h * 0.44f, false, terracottaDark, terracottaLight);
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, cx + w * 0.56f, cy - h * 0.12f, cx + w * 0.62f, cy + h * 0.44f, false, terracottaDark, terracottaLight);
        canvas.save(); canvas.translate(cx + w * 0.46f, cy + h * 0.56f); canvas.rotate(28f);
        drawPitchedTerracottaRoof25D(canvas, paint, strokePaint, -w * 0.11f, -h * 0.08f, w * 0.11f, h * 0.08f, true, terracottaDark, terracottaLight); canvas.restore();
        drawRooftopHVACDetails(canvas, paint, strokePaint, cx + w * 0.22f, cy - h * 0.92f, w * 0.68f, h * 0.20f);
        drawRooftopHVACDetails(canvas, paint, strokePaint, cx + w * 0.46f, cy - h * 0.52f, w * 0.16f, h * 0.88f);

        // Porte-Cochere Roundabout & Parking Strip
        float rbX = cx + w * 0.88f, rbY = cy - h * 0.38f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(creamShadowCol); canvas.drawCircle(rbX, rbY, w * 0.16f, paint); paint.setColor(creamDeckCol); canvas.drawCircle(rbX, rbY, w * 0.12f, paint);
        paint.setColor(poolRimWhite); canvas.drawCircle(rbX - w * 0.02f, rbY, 12f * dp, paint); paint.setColor(lawnGreenCol); canvas.drawCircle(rbX - w * 0.02f, rbY, 8f * dp, paint);

        canvas.save(); canvas.translate(cx + w * 0.86f, cy + h * 0.12f); canvas.rotate(-7f);
        paint.setColor(poolRimWhite); subRect.set(-w * 0.16f, -24f * dp, w * 0.16f, 24f * dp); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        paint.setColor(0xFF334155); canvas.drawRect(-w * 0.15f, -18f * dp, w * 0.15f, 18f * dp, paint);
        strokePaint.setColor(0xFF94A3B8); strokePaint.setStrokeWidth(1.2f * dp);
        int[] carPalette = { 0xFFEF4444, 0xFFF8FAFC, 0xFF38BDF8, 0xFF1E293B, 0xFFFACC15 };
        for (int slot = -4; slot <= 4; slot++) {
            float sx = slot * 13f * dp; canvas.drawLine(sx, -18f * dp, sx, -8f * dp, strokePaint);
            if (slot < 4 && slot != 0) { paint.setColor(carPalette[Math.abs(slot) % carPalette.length]); subRect.set(sx + 2.5f * dp, -16f * dp, sx + 10.5f * dp, -6f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint); }
        }
        canvas.restore();

        float[][] resortPalms = { { poolCX - poolR * 0.25f, poolCY - poolR * 0.88f, 16f }, { poolCX + poolR * 0.08f, poolCY - poolR * 0.86f, 15f }, { poolCX - poolR * 0.92f, poolCY + poolR * 0.28f, 15f }, { poolCX - poolR * 0.65f, poolCY + poolR * 0.86f, 17f }, { poolCX - poolR * 0.22f, poolCY + poolR * 0.94f, 18f }, { poolCX + poolR * 0.68f, poolCY + poolR * 0.78f, 17f }, { poolCX + poolR * 0.92f, poolCY + poolR * 0.45f, 16f }, { cx + w * 0.68f, cy + h * 0.02f, 20f }, { cx - w * 0.02f, cy + h * 0.78f, 16f }, { cx + w * 0.25f, cy + h * 0.84f, 17f } };
        for (float[] rp : resortPalms) drawResortPalmTree(canvas, strokePaint, paint, rp[0], rp[1], rp[2] * dp);

        canvas.restore();
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF1E293B); strokePaint.setStrokeWidth(3.0f * dp);
        subRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(subRect, 26f * dp, 26f * dp, strokePaint);
    }

    private void buildLagoonPoolPath(Path out, float cx, float cy, float a, float b, float scale) {
        out.reset();
        for (int i = 0; i < 72; i++) {
            double t = i * (Math.PI * 2.0 / 72.0);
            double r = 0.84 + 0.14 * Math.sin(t - 0.3) + 0.12 * Math.cos(2.0 * t + 0.6) - 0.10 * Math.cos(3.0 * t - 0.4) + 0.06 * Math.sin(4.0 * t);
            float px = cx + (float) (a * scale * r * Math.cos(t)), py = cy + (float) (b * scale * r * Math.sin(t));
            if (i == 0) out.moveTo(px, py); else out.lineTo(px, py);
        }
        out.close();
    }

    private void drawAnimatedWaterRipples(Canvas canvas, Paint strokePaint, float rcx, float rcy, float rx, float ry, float phase) {
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = -2; i <= 2; i++) {
            float wy = rcy + i * (ry * 0.36f), shift = (float) Math.sin(phase * 2.6f + i * 1.1f) * (5f * dp), span = rx * (0.85f - Math.abs(i) * 0.14f);
            strokePaint.setColor(Color.argb(135, 224, 247, 250)); strokePaint.setStrokeWidth(1.5f * dp);
            tempPath.reset(); tempPath.moveTo(rcx - span + shift, wy); tempPath.cubicTo(rcx - span * 0.3f, wy - 4.5f * dp, rcx + span * 0.3f, wy + 4.5f * dp, rcx + span + shift, wy); canvas.drawPath(tempPath, strokePaint);
        }
        for (int ring = 0; ring < 3; ring++) {
            float p = ((phase * 0.32f) + ring * 0.33f) % 1.0f, rad = 4f * dp + p * Math.min(rx, ry) * 0.78f;
            strokePaint.setColor(Color.argb(Math.max(0, Math.round((1f - p) * 165f)), 255, 255, 255)); strokePaint.setStrokeWidth(1.3f * dp); canvas.drawCircle(rcx, rcy, rad, strokePaint);
        }
        strokePaint.setAlpha(255);
    }

    private void drawPoolFootbridge(Canvas canvas, Paint paint, Paint strokePaint, float x1, float y1, float x2, float y2) {
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.BUTT);
        strokePaint.setColor(0x38000000); strokePaint.setStrokeWidth(8.5f * dp); canvas.drawLine(x1 + 2.5f * dp, y1 + 3f * dp, x2 + 2.5f * dp, y2 + 3f * dp, strokePaint);
        strokePaint.setColor(0xFFCBD5E1); strokePaint.setStrokeWidth(7.5f * dp); canvas.drawLine(x1, y1, x2, y2, strokePaint);
        strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(5.0f * dp); canvas.drawLine(x1, y1, x2, y2, strokePaint);
    }

    private void drawPitchedTerracottaRoof25D(Canvas canvas, Paint paint, Paint strokePaint, float left, float top, float right, float bottom, boolean horizRidge, int darkTile, int lightTile) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x40000000); canvas.drawRect(left + 5f * dp, top + 6f * dp, right + 5f * dp, bottom + 6f * dp, paint);
        paint.setColor(darkTile); canvas.drawRect(left, top, right, bottom, paint);
        paint.setColor(lightTile);
        if (horizRidge) canvas.drawRect(left, top, right, (top + bottom) * 0.5f, paint); else canvas.drawRect(left, top, (left + right) * 0.5f, bottom, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFFD99B72); strokePaint.setStrokeWidth(1.8f * dp);
        if (horizRidge) { float my = (top + bottom) * 0.5f; canvas.drawLine(left + 3f * dp, my, right - 3f * dp, my, strokePaint); }
        else { float mx = (left + right) * 0.5f; canvas.drawLine(mx, top + 3f * dp, mx, bottom - 3f * dp, strokePaint); }
    }

    private void drawRooftopHVACDetails(Canvas canvas, Paint paint, Paint strokePaint, float startX, float startY, float areaW, float areaH) {
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF94A3B8); strokePaint.setStrokeWidth(2.2f * dp);
        canvas.drawLine(startX + 10f * dp, startY + areaH * 0.35f, startX + areaW - 10f * dp, startY + areaH * 0.35f, strokePaint);
        canvas.drawLine(startX + areaW * 0.45f, startY + 8f * dp, startX + areaW * 0.45f, startY + areaH - 8f * dp, strokePaint);
        int cols = Math.max(2, (int) (areaW / (34f * dp))), rows = Math.max(2, (int) (areaH / (34f * dp)));
        for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) {
            float ux = startX + (c + 0.5f) * (areaW / cols), uy = startY + (r + 0.5f) * (areaH / rows);
            if ((r + c) % 2 == 0) drawRooftopAC(canvas, paint, ux, uy);
            else { paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF64748B); canvas.drawRect(ux - 5f * dp, uy - 3.5f * dp, ux + 5f * dp, uy + 3.5f * dp, paint); }
        }
    }

    private void drawResortPalmTree(Canvas canvas, Paint strokePaint, Paint fillPaint, float px, float py, float rad) {
        fillPaint.setStyle(Paint.Style.FILL); fillPaint.setColor(0x33000000); canvas.drawCircle(px + 3f * dp, py + 4f * dp, rad * 0.85f, fillPaint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setStrokeWidth(2.4f * dp);
        for (int i = 0; i < 10; i++) {
            double ang = i * (Math.PI * 2.0 / 10.0) + 0.15;
            strokePaint.setColor((i % 2 == 0) ? 0xFF2E7D32 : 0xFF66BB6A);
            canvas.drawLine(px, py, px + (float) Math.cos(ang) * rad, py + (float) Math.sin(ang) * rad, strokePaint);
        }
        fillPaint.setColor(0xFF5D4037); canvas.drawCircle(px, py, 2.8f * dp, fillPaint);
    }

    // ==================== LANDMARK 2: BOTANICAL LOTUS LAKE SANCTUARY ====================
    private void drawDetailedLake25D(Canvas canvas, Paint paint, Paint strokePaint, Lake l, float cx, float cy, float starPhase) {
        float w = l.rx, h = l.ry;
        int mortarCol = isSunnyDay ? 0xFFB5B0A6 : 0xFF334155, slabLightCol = isSunnyDay ? 0xFFD5D0C5 : 0xFF475569, slabMidCol = isSunnyDay ? 0xFFC7C2B7 : 0xFF3E4C5E;
        int waterShallow = isSunnyDay ? 0xFF76C4E5 : 0xFF0284C7, waterMid = isSunnyDay ? 0xFF58ACE0 : 0xFF0369A1, waterDeep = isSunnyDay ? 0xFF3B8EC2 : 0xFF075985, waterCore = isSunnyDay ? 0xFF2A75A8 : 0xFF0C4A6E;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x44000000); subRect.set(cx - w + 10f * dp, cy - h + 12f * dp, cx + w + 10f * dp, cy + h + 12f * dp); canvas.drawRoundRect(subRect, 28f * dp, 28f * dp, paint);
        tempRect.set(cx - w, cy - h, cx + w, cy + h); paint.setColor(mortarCol); canvas.drawRoundRect(tempRect, 28f * dp, 28f * dp, paint);

        canvas.save(); tempPath.reset(); tempPath.addRoundRect(tempRect, 28f * dp, 28f * dp, Path.Direction.CW); canvas.clipPath(tempPath);

        float tileStep = 44f * dp;
        for (float gx = cx - w + 22f * dp; gx < cx + w; gx += tileStep) {
            for (float gy = cy - h + 22f * dp; gy < cy + h; gy += tileStep) {
                int hash = Math.abs((int) ((gx - cx) * 13 + (gy - cy) * 31));
                float jx = ((hash % 11) - 5) * 1.4f * dp, jy = (((hash / 11) % 11) - 5) * 1.4f * dp, tw = (17f + (hash % 5)) * dp, th = (15f + ((hash / 7) % 6)) * dp;
                paint.setColor((hash % 2 == 0) ? slabLightCol : slabMidCol); subRect.set(gx + jx - tw, gy + jy - th, gx + jx + tw, gy + jy + th); canvas.drawRoundRect(subRect, 5f * dp, 5f * dp, paint);
            }
        }
        paint.setColor(isSunnyDay ? 0xFF8BC34A : 0xFF14532D);
        canvas.drawCircle(cx + w * 0.82f, cy - h * 0.82f, w * 0.42f, paint); canvas.drawCircle(cx + w * 0.85f, cy + h * 0.85f, w * 0.36f, paint); canvas.drawCircle(cx - w * 0.88f, cy + h * 0.72f, w * 0.34f, paint);

        float rgX = cx - w * 0.62f, rgY = cy - h * 0.64f, rgR = w * 0.36f;
        paint.setColor(0xFF7D7461); canvas.drawCircle(rgX, rgY, rgR, paint);
        for (int i = 0; i < 16; i++) {
            double ang = i * (Math.PI * 2.0 / 16.0);
            float bx = rgX + (float) Math.cos(ang) * (rgR * 0.76f), by = rgY + (float) Math.sin(ang) * (rgR * 0.76f);
            paint.setColor(0xFF689F38); canvas.drawCircle(bx + 2f * dp, by + 3f * dp, 18f * dp, paint);
            paint.setColor(0xFF9CCC65); canvas.drawCircle(bx, by, 16f * dp, paint);
            paint.setColor(Color.WHITE); canvas.drawCircle(bx - 5f * dp, by - 4f * dp, 2.5f * dp, paint); canvas.drawCircle(bx + 5f * dp, by + 3f * dp, 2.2f * dp, paint); canvas.drawCircle(bx + 3f * dp, by - 5f * dp, 2.0f * dp, paint);
        }
        paint.setColor(0xFF558B2F); canvas.drawCircle(rgX, rgY, rgR * 0.54f, paint);
        paint.setColor(0xFF7CB342); canvas.drawCircle(rgX - 4f * dp, rgY - 4f * dp, rgR * 0.48f, paint);
        for (int rIdx = 0; rIdx < 14; rIdx++) {
            double ra = rIdx * 2.39996; float dist = (float) Math.sqrt(rIdx / 14.0) * (rgR * 0.44f);
            float rxPos = rgX + (float) Math.cos(ra) * dist, ryPos = rgY + (float) Math.sin(ra) * dist;
            paint.setColor(0xFFEC407A); canvas.drawCircle(rxPos, ryPos, 7.5f * dp, paint);
            paint.setColor(0xFFF48FB1); canvas.drawCircle(rxPos - 1f * dp, ryPos - 1f * dp, 5.2f * dp, paint);
            paint.setColor(0xFFFCE4EC); canvas.drawCircle(rxPos - 1.5f * dp, ryPos - 1.5f * dp, 2.6f * dp, paint);
        }

        float pondCX = cx + w * 0.04f, pondCY = cy + h * 0.06f;
        l.buildKidneyPath(tempPath, pondCX, pondCY, 1.00f); paint.setColor(waterShallow); canvas.drawPath(tempPath, paint);
        for (int i = 0; i < l.submergedStones.size(); i++) {
            Lake.StoneNode sn = l.submergedStones.get(i); paint.setColor(sn.col);
            subRect.set(pondCX + sn.ox - sn.rx, pondCY + sn.oy - sn.ry, pondCX + sn.ox + sn.rx, pondCY + sn.oy + sn.ry); canvas.drawOval(subRect, paint);
        }
        l.buildKidneyPath(tempPath, pondCX, pondCY, 0.84f); paint.setColor(waterMid); canvas.drawPath(tempPath, paint);
        l.buildKidneyPath(tempPath, pondCX, pondCY, 0.66f); paint.setColor(waterDeep); canvas.drawPath(tempPath, paint);
        l.buildKidneyPath(tempPath, pondCX, pondCY, 0.44f); paint.setColor(waterCore); canvas.drawPath(tempPath, paint);

        float[][] koiOffsets = { { -w * 0.20f, h * 0.18f, 0.4f }, { -w * 0.02f, h * 0.24f, 2.1f }, { w * 0.12f, -h * 0.04f, 3.8f }, { w * 0.24f, -h * 0.16f, 5.2f } };
        for (int k = 0; k < koiOffsets.length; k++) {
            float ka = starPhase * 0.9f + koiOffsets[k][2];
            float kx = pondCX + koiOffsets[k][0] + (float) Math.cos(ka) * 18f * dp, ky = pondCY + koiOffsets[k][1] + (float) Math.sin(ka) * 12f * dp;
            canvas.save(); canvas.translate(kx, ky); canvas.rotate((float) Math.toDegrees(ka) + 90f);
            paint.setColor((k % 2 == 0) ? 0xFFEF5350 : 0xFFE0F7FA); subRect.set(-6f * dp, -2.2f * dp, 6f * dp, 2.2f * dp); canvas.drawOval(subRect, paint);
            paint.setColor(Color.WHITE); canvas.drawCircle(-5.5f * dp, 0f, 1.8f * dp, paint); canvas.restore();
        }

        float[][] rippleCenters = { { pondCX - w * 0.22f, pondCY + h * 0.16f }, { pondCX + w * 0.16f, pondCY - h * 0.02f } };
        strokePaint.setStyle(Paint.Style.STROKE);
        for (int rc = 0; rc < rippleCenters.length; rc++) {
            float rcx = rippleCenters[rc][0], rcy = rippleCenters[rc][1], maxRippleR = w * 0.26f;
            for (int ring = 0; ring < 6; ring++) {
                float p = ((starPhase * 0.22f) + ring / 6.0f + rc * 0.35f) % 1.0f;
                strokePaint.setColor(Color.argb(Math.max(0, Math.round((1.0f - p) * 195f)), 179, 229, 252));
                strokePaint.setStrokeWidth((2.2f - p * 1.1f) * dp); canvas.drawCircle(rcx, rcy, 6f * dp + p * maxRippleR, strokePaint);
            }
        }
        strokePaint.setAlpha(255);

        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < l.lilyPads.size(); i++) {
            Lake.LilyPadNode lp = l.lilyPads.get(i);
            float lpx = pondCX + lp.ox + (float) Math.sin(starPhase * 1.5f + i) * 1.8f * dp, lpy = pondCY + lp.oy + (float) Math.cos(starPhase * 1.3f + i) * 1.8f * dp;
            paint.setColor(0x38000000); tempRect.set(lpx - lp.r + 3f * dp, lpy - lp.r + 4f * dp, lpx + lp.r + 3f * dp, lpy + lp.r + 4f * dp); canvas.drawArc(tempRect, lp.rotDeg, 325f, true, paint);
            paint.setColor(0xFF689F38); tempRect.set(lpx - lp.r, lpy - lp.r, lpx + lp.r, lpy + lp.r); canvas.drawArc(tempRect, lp.rotDeg, 325f, true, paint);
            paint.setColor(0xFF9CCC65); tempRect.inset(2.5f * dp, 2.5f * dp); canvas.drawArc(tempRect, lp.rotDeg, 325f, true, paint);
            if (lp.hasLotus) drawWhiteLotus25D(canvas, paint, lpx, lpy, lp.r * 0.82f, starPhase + i);
        }
        for (int i = 0; i < l.shoreBoulders.size(); i++) {
            Lake.StoneNode b = l.shoreBoulders.get(i);
            canvas.save(); canvas.translate(pondCX + b.ox, pondCY + b.oy); canvas.rotate(b.angleDeg);
            paint.setColor(0x44000000); subRect.set(-b.rx + 2.5f * dp, -b.ry + 3f * dp, b.rx + 2.5f * dp, b.ry + 3f * dp); canvas.drawRoundRect(subRect, 6f * dp, 6f * dp, paint);
            paint.setColor(b.col); subRect.set(-b.rx, -b.ry, b.rx, b.ry); canvas.drawRoundRect(subRect, 6f * dp, 6f * dp, paint);
            paint.setColor(0xFFE5E2DC); subRect.set(-b.rx * 0.65f, -b.ry * 0.65f, b.rx * 0.45f, b.ry * 0.35f); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
            canvas.restore();
        }
        for (int i = 0; i < l.shoreFlowers.size(); i++) {
            Lake.FlowerNode fn = l.shoreFlowers.get(i); float fx = pondCX + fn.ox, fy = pondCY + fn.oy;
            paint.setColor(0xFF558B2F); canvas.drawCircle(fx, fy, fn.r * 1.35f, paint); paint.setColor(0xFF8BC34A); canvas.drawCircle(fx - 1.5f * dp, fy - 1.5f * dp, fn.r, paint);
            paint.setColor(fn.petalCol); canvas.drawCircle(fx, fy, fn.r * 0.68f, paint); paint.setColor(0xFFFFF59D); canvas.drawCircle(fx, fy, fn.r * 0.28f, paint);
        }
        float[][] cattails = { { pondCX - w * 0.56f, pondCY + h * 0.24f }, { pondCX - w * 0.50f, pondCY + h * 0.42f } };
        for (float[] ct : cattails) {
            drawTropicalPalmRosette(canvas, strokePaint, paint, ct[0], ct[1], 32f * dp);
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF6D4C41);
            subRect.set(ct[0] - 14f * dp, ct[1] - 6f * dp, ct[0] - 4f * dp, ct[1] + 6f * dp); canvas.drawOval(subRect, paint);
            subRect.set(ct[0] - 8f * dp, ct[1] + 4f * dp, ct[0] + 2f * dp, ct[1] + 14f * dp); canvas.drawOval(subRect, paint);
            paint.setColor(0xFFFF5252); canvas.drawCircle(ct[0] + 10f * dp, ct[1] - 4f * dp, 3.5f * dp, paint);
        }
        drawFanPalmFronds25D(canvas, strokePaint, paint, cx + w * 0.58f, cy - h * 0.72f, 82f * dp);
        drawFanPalmFronds25D(canvas, strokePaint, paint, cx + w * 0.78f, cy - h * 0.42f, 76f * dp);
        drawFanPalmFronds25D(canvas, strokePaint, paint, cx + w * 0.68f, cy + h * 0.68f, 74f * dp);
        drawFanPalmFronds25D(canvas, strokePaint, paint, cx - w * 0.78f, cy - h * 0.04f, 70f * dp);
        drawTropicalPalmRosette(canvas, strokePaint, paint, cx + w * 0.34f, cy - h * 0.48f, 44f * dp);
        drawTropicalPalmRosette(canvas, strokePaint, paint, cx + w * 0.52f, cy - h * 0.24f, 40f * dp);

        canvas.restore();
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF689F38); strokePaint.setStrokeWidth(3.2f * dp);
        subRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(subRect, 28f * dp, 28f * dp, strokePaint);
    }

    private void drawWhiteLotus25D(Canvas canvas, Paint paint, float x, float y, float radius, float phase) {
        canvas.save(); canvas.translate(x, y); canvas.rotate((float) Math.sin(phase) * 6f);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x33000000); canvas.drawCircle(2f * dp, 3f * dp, radius * 0.92f, paint);
        paint.setColor(0xFFE2E8F0); subRect.set(-radius * 0.28f, -radius, radius * 0.28f, radius);
        for (int i = 0; i < 8; i++) { canvas.drawOval(subRect, paint); canvas.rotate(22.5f); }
        paint.setColor(Color.WHITE); float innerR = radius * 0.82f; subRect.set(-innerR * 0.26f, -innerR, innerR * 0.26f, innerR);
        for (int i = 0; i < 8; i++) { canvas.drawOval(subRect, paint); canvas.rotate(22.5f); }
        paint.setColor(0xFFF59E0B); canvas.drawCircle(0f, 0f, radius * 0.28f, paint);
        paint.setColor(0xFFFEF08A); canvas.drawCircle(-1f * dp, -1f * dp, radius * 0.16f, paint); canvas.restore();
    }

    private void drawFanPalmFronds25D(Canvas canvas, Paint strokePaint, Paint fillPaint, float px, float py, float rad) {
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 24; i++) {
            double ang = i * (Math.PI * 2.0 / 24.0); float ex = px + (float) Math.cos(ang) * rad, ey = py + (float) Math.sin(ang) * rad;
            strokePaint.setColor(0x33000000); strokePaint.setStrokeWidth(3.2f * dp); canvas.drawLine(px + 4f * dp, py + 5f * dp, ex + 4f * dp, ey + 5f * dp, strokePaint);
            strokePaint.setColor((i % 2 == 0) ? 0xFF689F38 : 0xFF8BC34A); strokePaint.setStrokeWidth(2.8f * dp); canvas.drawLine(px, py, ex, ey, strokePaint);
        }
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(0xFF558B2F); canvas.drawCircle(px, py, 8f * dp, fillPaint);
        fillPaint.setColor(0xFF9CCC65); canvas.drawCircle(px, py, 4.5f * dp, fillPaint);
    }

// ==================== END OF PART 1 OF 3 — PASTE PART 2 DIRECTLY BELOW ====================
// ==================== PART 2 OF 3 — PASTE DIRECTLY BELOW PART 1 ====================

    // ==================== LANDMARK 3: ACTIVE CONSTRUCTION SITE ====================
    private void drawDetailedConstructionSite25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        int sandEarthCol = isSunnyDay ? 0xFFDFC19B : (isMoonlightMode ? 0xFF6E563B : 0xFF4A3825);
        int warmSandCol  = isSunnyDay ? 0xFFCDA477 : (isMoonlightMode ? 0xFF574129 : 0xFF38291A);
        int mudTrackCol  = isSunnyDay ? 0xFF8A5A2E : 0xFF3E2723, deepMudCol = isSunnyDay ? 0xFF5C3A1B : 0xFF271815;

        paint.setStyle(Paint.Style.FILL); paint.setColor(sandEarthCol); tempRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(tempRect, 20f * dp, 20f * dp, paint);
        canvas.save(); tempPath.reset(); tempPath.addRoundRect(tempRect, 20f * dp, 20f * dp, Path.Direction.CW); canvas.clipPath(tempPath);

        paint.setColor(warmSandCol);
        subRect.set(cx - w * 0.90f, cy + h * 0.36f, cx + w * 0.08f, cy + h * 0.96f); canvas.drawOval(subRect, paint);
        subRect.set(cx - w * 0.42f, cy - h * 0.85f, cx + w * 0.25f, cy - h * 0.12f); canvas.drawOval(subRect, paint);

        tempPath.reset();
        tempPath.moveTo(cx + w * 0.12f, cy - h); tempPath.cubicTo(cx + w * 0.22f, cy - h * 0.40f, cx + w * 0.44f, cy - h * 0.10f, cx + w * 0.40f, cy + h * 0.42f);
        tempPath.moveTo(cx - w * 0.18f, cy - h); tempPath.cubicTo(cx - w * 0.14f, cy - h * 0.35f, cx + w * 0.06f, cy + h * 0.25f, cx + w * 0.02f, cy + h);
        tempPath.moveTo(cx - w * 0.45f, cy + h * 0.72f); tempPath.cubicTo(cx - w * 0.10f, cy + h * 0.58f, cx + w * 0.12f, cy + h * 0.65f, cx + w * 0.22f, cy + h);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setColor(mudTrackCol); strokePaint.setStrokeWidth(42f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(deepMudCol); strokePaint.setStrokeWidth(6f * dp); strokePaint.setPathEffect(rutDash); canvas.drawPath(tempPath, strokePaint); strokePaint.setPathEffect(null);

        // Rebar bundles, timber stacks, precast boxes, brick pallets & containers
        paint.setStyle(Paint.Style.FILL);
        float[][] rebarBundles = { { cx - w * 0.26f, cy - h * 0.62f, 75f * dp }, { cx + w * 0.08f, cy + h * 0.02f, 68f * dp } };
        for (float[] rb : rebarBundles) {
            paint.setColor(0xFF334155); canvas.drawRect(rb[0] - 18f * dp, rb[1] - rb[2] * 0.5f, rb[0] + 18f * dp, rb[1] + rb[2] * 0.5f, paint);
            strokePaint.setColor(0xFF94A3B8); strokePaint.setStrokeWidth(2.2f * dp);
            for (int bar = -14; bar <= 14; bar += 5) canvas.drawLine(rb[0] + bar * dp, rb[1] - rb[2] * 0.48f, rb[0] + bar * dp, rb[1] + rb[2] * 0.48f, strokePaint);
        }
        for (int tb = 0; tb < 5; tb++) {
            float tx = cx - w * 0.04f + (tb % 2) * 26f * dp, ty = cy - h * 0.28f + tb * 12f * dp;
            paint.setColor(0x44000000); canvas.drawRect(tx + 3f * dp, ty + 3f * dp, tx + 22f * dp, ty + 11f * dp, paint);
            paint.setColor(0xFFFDE047); canvas.drawRect(tx, ty, tx + 20f * dp, ty + 8f * dp, paint);
        }
        float[][] precastBoxes = { { cx - w * 0.36f, cy - h * 0.72f }, { cx - w * 0.32f, cy - h * 0.60f }, { cx - w * 0.06f, cy - h * 0.74f }, { cx + w * 0.28f, cy + h * 0.02f }, { cx + w * 0.35f, cy + h * 0.08f }, { cx + w * 0.25f, cy + h * 0.14f }, { cx + w * 0.38f, cy - h * 0.05f }, { cx - w * 0.56f, cy + h * 0.50f } };
        for (float[] pb : precastBoxes) drawHollowPrecastBox25D(canvas, paint, pb[0], pb[1], 19f * dp, 16f * dp);

        float[][] brickPallets = { { cx - w * 0.18f, cy - h * 0.80f }, { cx + w * 0.16f, cy - h * 0.22f }, { cx - w * 0.12f, cy + h * 0.22f } };
        for (float[] bp : brickPallets) {
            paint.setColor(0x44000000); canvas.drawRect(bp[0] - 9f * dp, bp[1] - 7f * dp, bp[0] + 15f * dp, bp[1] + 11f * dp, paint);
            paint.setColor(0xFFC2410C); canvas.drawRect(bp[0] - 12f * dp, bp[1] - 10f * dp, bp[0] + 12f * dp, bp[1] + 8f * dp, paint);
            paint.setColor(0xFFEA580C); canvas.drawRect(bp[0] - 10f * dp, bp[1] - 8f * dp, bp[0] + 10f * dp, bp[1] - 1f * dp, paint);
        }
        paint.setColor(0xFF64748B); canvas.drawCircle(cx + w * 0.32f, cy - h * 0.78f, 22f * dp, paint);
        paint.setColor(0xFF94A3B8); canvas.drawCircle(cx + w * 0.30f, cy - h * 0.80f, 14f * dp, paint);
        drawSiteContainer25D(canvas, paint, cx + w * 0.32f, cy - h * 0.64f, 24f * dp, 14f * dp, 0xFF0284C7);
        drawSiteContainer25D(canvas, paint, cx + w * 0.02f, cy - h * 0.14f, 18f * dp, 18f * dp, 0xFF10B981);

        // Unbuilt concrete wings, JCB excavators, lorries, workers, dust & 3 lattice tower cranes
        drawUnbuiltConcreteWing25D(canvas, paint, strokePaint, cx - w * 0.92f, cy - h * 0.88f, cx - w * 0.50f, cy + h * 0.36f, true, true);
        drawUnbuiltConcreteWing25D(canvas, paint, strokePaint, cx - w * 0.52f, cy - h * 0.08f, cx - w * 0.02f, cy + h * 0.36f, false, false);
        drawUnbuiltConcreteWing25D(canvas, paint, strokePaint, cx + w * 0.54f, cy - h * 0.84f, cx + w * 0.94f, cy + h * 0.64f, true, false);
        drawUnbuiltConcreteWing25D(canvas, paint, strokePaint, cx + w * 0.16f, cy + h * 0.44f, cx + w * 0.88f, cy + h * 0.90f, true, true);

        drawActiveJCBExcavator25D(canvas, paint, strokePaint, cx - w * 0.36f, cy + h * 0.64f, -25f, starPhase);
        drawActiveJCBExcavator25D(canvas, paint, strokePaint, cx + w * 0.08f, cy - h * 0.52f, 145f, starPhase + 1.8f);

        float lorry1Prog = (starPhase * 0.14f) % 1.0f, l1X = (cx - w * 0.16f) + lorry1Prog * (w * 0.20f), l1Y = (cy - h * 0.85f) + lorry1Prog * (h * 1.65f);
        drawMaterialLorry25D(canvas, paint, strokePaint, l1X, l1Y, 82f, true, starPhase);
        float lorry2Prog = ((starPhase * 0.14f) + 0.5f) % 1.0f, l2X = (cx + w * 0.38f) - lorry2Prog * (w * 0.22f), l2Y = (cy + h * 0.32f) - lorry2Prog * (h * 1.10f);
        drawMaterialLorry25D(canvas, paint, strokePaint, l2X, l2Y, -102f, false, starPhase + 2.0f);
        drawMaterialLorry25D(canvas, paint, strokePaint, cx - w * 0.44f, cy - h * 0.92f, 0f, false, starPhase);

        float[][] workers = { { cx - w * 0.22f, cy - h * 0.35f }, { cx + w * 0.20f, cy + h * 0.22f }, { cx - w * 0.65f, cy + h * 0.12f }, { cx + w * 0.42f, cy + h * 0.62f } };
        for (int wk = 0; wk < workers.length; wk++) {
            float wx = workers[wk][0] + (float) Math.sin(starPhase * 2.5f + wk) * 8f * dp, wy = workers[wk][1] + (float) Math.cos(starPhase * 2.0f + wk) * 6f * dp;
            paint.setColor(0xFF1D4ED8); canvas.drawCircle(wx, wy + 2f * dp, 4.5f * dp, paint);
            paint.setColor(0xFFFACC15); canvas.drawCircle(wx, wy, 3.5f * dp, paint);
        }
        drawConstructionDustAndSmoke(canvas, paint, cx - w * 0.36f, cy + h * 0.64f, starPhase, true);
        drawConstructionDustAndSmoke(canvas, paint, cx + w * 0.08f, cy - h * 0.52f, starPhase + 1.5f, true);
        drawConstructionDustAndSmoke(canvas, paint, l1X, l1Y, starPhase * 1.4f, false);
        drawConstructionDustAndSmoke(canvas, paint, l2X, l2Y, starPhase * 1.4f + 2.2f, false);

        drawLatticeTowerCrane25D(canvas, paint, strokePaint, cx - w * 0.82f, cy - h * 0.84f, w * 0.56f, 48f + (float) Math.sin(starPhase * 0.45f) * 14f, 0xFFF1F5F9, 0xFF94A3B8, 0, starPhase);
        drawLatticeTowerCrane25D(canvas, paint, strokePaint, cx + w * 0.52f, cy - h * 0.72f, w * 0.46f, 135f + (float) Math.cos(starPhase * 0.50f) * 18f, 0xFFFACC15, 0xFFCA8A04, 1, starPhase + 1.2f);
        drawLatticeTowerCrane25D(canvas, paint, strokePaint, cx + w * 0.86f, cy + h * 0.68f, w * 0.64f, -142f + (float) Math.sin(starPhase * 0.40f + 1f) * 16f, 0xFFF59E0B, 0xFFB45309, 2, starPhase + 2.5f);

        canvas.restore();
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF78350F); strokePaint.setStrokeWidth(3.2f * dp);
        subRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(subRect, 20f * dp, 20f * dp, strokePaint);
    }

    private void drawUnbuiltConcreteWing25D(Canvas canvas, Paint paint, Paint strokePaint, float left, float top, float right, float bottom, boolean darkDeckLeft, boolean yellowBeamsCorner) {
        float w = right - left, h = bottom - top;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x55000000); canvas.drawRect(left + 16f * dp, top + 18f * dp, right + 16f * dp, bottom + 18f * dp, paint);
        paint.setColor(0xFF94A3B8); canvas.drawRect(left - 6f * dp, top + 6f * dp, right + 6f * dp, bottom + 6f * dp, paint);
        paint.setColor(0xFFCBD5E1); canvas.drawRect(left, top, right, bottom, paint);
        paint.setColor(0xFF2B3444);
        if (darkDeckLeft) canvas.drawRect(left + 4f * dp, top + 4f * dp, left + w * 0.58f, bottom - 4f * dp, paint);
        else canvas.drawRect(left + w * 0.45f, top + 4f * dp, right - 4f * dp, bottom - 4f * dp, paint);

        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF475569); strokePaint.setStrokeWidth(1.4f * dp);
        for (float gx = left + 18f * dp; gx < right; gx += 18f * dp) canvas.drawLine(gx, top + 4f * dp, gx, bottom - 4f * dp, strokePaint);
        for (float gy = top + 18f * dp; gy < bottom; gy += 18f * dp) canvas.drawLine(left + 4f * dp, gy, right - 4f * dp, gy, strokePaint);

        if (yellowBeamsCorner) {
            strokePaint.setColor(0xFFFACC15); strokePaint.setStrokeWidth(2.8f * dp); float yStart = bottom - h * 0.38f;
            for (float by = yStart; by < bottom - 4f * dp; by += 7f * dp) canvas.drawLine(right - w * 0.38f, by, right - 2f * dp, by, strokePaint);
            for (float bx = right - w * 0.36f; bx < right - 4f * dp; bx += 9f * dp) canvas.drawLine(bx, yStart - 4f * dp, bx, bottom - 2f * dp, strokePaint);
        }
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFE2E8F0);
        for (float cxPos = left + 8f * dp; cxPos < right - 8f * dp; cxPos += 24f * dp) {
            canvas.drawRect(cxPos, top - 3f * dp, cxPos + 6f * dp, top + 5f * dp, paint);
            canvas.drawRect(cxPos, bottom - 5f * dp, cxPos + 6f * dp, bottom + 3f * dp, paint);
        }
        drawHollowPrecastBox25D(canvas, paint, left + w * 0.28f, top + h * 0.26f, 26f * dp, 22f * dp);
        canvas.save(); canvas.translate(left + w * 0.34f, bottom - h * 0.28f); canvas.rotate(-32f);
        drawHollowPrecastBox25D(canvas, paint, 0f, 0f, 28f * dp, 20f * dp); canvas.restore();
        if (w > 120f * dp) drawHollowPrecastBox25D(canvas, paint, right - w * 0.26f, top + h * 0.45f, 24f * dp, 24f * dp);
    }

    private void drawHollowPrecastBox25D(Canvas canvas, Paint paint, float cx, float cy, float w, float h) {
        float hw = w * 0.5f, hh = h * 0.5f; paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x55000000); canvas.drawRect(cx - hw + 5f * dp, cy - hh + 6f * dp, cx + hw + 5f * dp, cy + hh + 6f * dp, paint);
        paint.setColor(0xFFCBD5E1); canvas.drawRect(cx - hw, cy - hh, cx + hw, cy + hh, paint);
        paint.setColor(0xFF1E293B); canvas.drawRect(cx - hw + 3.5f * dp, cy - hh + 3.5f * dp, cx + hw - 3.5f * dp, cy + hh - 3.5f * dp, paint);
    }

    private void drawSiteContainer25D(Canvas canvas, Paint paint, float cx, float cy, float w, float h, int col) {
        float hw = w * 0.5f, hh = h * 0.5f; paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x44000000); canvas.drawRect(cx - hw + 4f * dp, cy - hh + 5f * dp, cx + hw + 4f * dp, cy + hh + 5f * dp, paint);
        paint.setColor(col); subRect.set(cx - hw, cy - hh, cx + hw, cy + hh); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
    }

    private void drawActiveJCBExcavator25D(Canvas canvas, Paint paint, Paint strokePaint, float x, float y, float baseAngleDeg, float phase) {
        canvas.save(); canvas.translate(x, y); canvas.rotate(baseAngleDeg);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF3E2723); subRect.set(14f * dp, -20f * dp, 52f * dp, 20f * dp); canvas.drawOval(subRect, paint);
        paint.setColor(0xFF5D4037); subRect.set(18f * dp, -14f * dp, 46f * dp, 14f * dp); canvas.drawOval(subRect, paint);
        paint.setColor(0xFF1E293B);
        subRect.set(-14f * dp, -13f * dp, 14f * dp, -8f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        subRect.set(-14f * dp, 8f * dp, 14f * dp, 13f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);

        canvas.rotate((float) Math.sin(phase * 1.8f) * 24f);
        paint.setColor(0x44000000); subRect.set(-8f * dp, -5f * dp, 16f * dp, 15f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        paint.setColor(0xFFF59E0B); subRect.set(-12f * dp, -10f * dp, 12f * dp, 10f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        paint.setColor(0xFF1E293B); subRect.set(-2f * dp, -8f * dp, 9f * dp, 3f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);

        float reach = (0.5f + 0.5f * (float) Math.sin(phase * 3.6f)) * 14f * dp;
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setColor(0xFFD97706); strokePaint.setStrokeWidth(5f * dp); canvas.drawLine(6f * dp, 4f * dp, 24f * dp + reach * 0.5f, 4f * dp, strokePaint);
        strokePaint.setColor(0xFFFACC15); strokePaint.setStrokeWidth(3.8f * dp); canvas.drawLine(6f * dp, 4f * dp, 28f * dp + reach, 4f * dp, strokePaint);

        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF334155); subRect.set(26f * dp + reach, -2f * dp, 35f * dp + reach, 10f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        paint.setColor(0xFF4E342E); canvas.drawCircle(30f * dp + reach, 4f * dp, 3.5f * dp, paint); canvas.restore();
    }

    private void drawMaterialLorry25D(Canvas canvas, Paint paint, Paint strokePaint, float x, float y, float angleDeg, boolean loadBricks, float phase) {
        canvas.save(); canvas.translate(x, y); canvas.rotate(angleDeg);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x44000000); subRect.set(-22f * dp, -5f * dp, 26f * dp, 15f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        paint.setColor(0xFF475569); subRect.set(-26f * dp, -10f * dp, 8f * dp, 10f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        paint.setColor(0xFFCBD5E1); canvas.drawRect(-24f * dp, -8.5f * dp, 6f * dp, 8.5f * dp, paint);
        if (loadBricks) {
            paint.setColor(0xFFC2410C);
            for (int r = 0; r < 3; r++) { float bx = -22f * dp + r * 9.5f * dp; canvas.drawRect(bx, -7f * dp, bx + 7.5f * dp, -1f * dp, paint); canvas.drawRect(bx, 1f * dp, bx + 7.5f * dp, 7f * dp, paint); }
        } else {
            paint.setColor(0xFF64748B); subRect.set(-23f * dp, -7.5f * dp, 5f * dp, 7.5f * dp); canvas.drawOval(subRect, paint);
            paint.setColor(0xFF94A3B8); canvas.drawCircle(-14f * dp, -2f * dp, 5f * dp, paint); canvas.drawCircle(-5f * dp, 2f * dp, 4.5f * dp, paint); canvas.drawCircle(-9f * dp, -1f * dp, 4f * dp, paint);
        }
        paint.setColor(loadBricks ? 0xFF2563EB : 0xFFEA580C); subRect.set(9f * dp, -9f * dp, 22f * dp, 9f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        paint.setColor(0xFF1E293B); canvas.drawRect(16f * dp, -7.5f * dp, 20f * dp, 7.5f * dp, paint); canvas.restore();
    }

    private void drawLatticeTowerCrane25D(Canvas canvas, Paint paint, Paint strokePaint, float baseX, float baseY, float jibLen, float angleDeg, int mainCol, int rimCol, int loadKind, float phase) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF475569); canvas.drawRect(baseX - 12f * dp, baseY - 12f * dp, baseX + 12f * dp, baseY + 12f * dp, paint);
        canvas.save(); canvas.translate(baseX + 22f * dp, baseY + 26f * dp); canvas.rotate(angleDeg);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0x38000000); strokePaint.setStrokeWidth(8f * dp); canvas.drawLine(-jibLen * 0.28f, 0f, jibLen, 0f, strokePaint); canvas.restore();

        canvas.save(); canvas.translate(baseX, baseY); canvas.rotate(angleDeg);
        float counterLen = jibLen * 0.28f, halfTruss = 5.5f * dp, trolleyPos = jibLen * (0.42f + 0.36f * (0.5f + 0.5f * (float) Math.sin(phase * 0.9f)));
        paint.setColor(0x44000000); canvas.drawRect(trolleyPos - 8f * dp, 14f * dp, trolleyPos + 8f * dp, 28f * dp, paint);
        if (loadKind == 0) drawHollowPrecastBox25D(canvas, paint, trolleyPos, 6f * dp, 16f * dp, 14f * dp);
        else if (loadKind == 1) { paint.setColor(0xFF334155); canvas.drawRect(trolleyPos - 18f * dp, 2f * dp, trolleyPos + 18f * dp, 10f * dp, paint); }
        else { paint.setColor(0xFFC2410C); canvas.drawRect(trolleyPos - 10f * dp, 2f * dp, trolleyPos + 10f * dp, 12f * dp, paint); }

        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setColor(rimCol); strokePaint.setStrokeWidth(1.8f * dp);
        for (float lx = -counterLen; lx < jibLen - 12f * dp; lx += 12f * dp) { canvas.drawLine(lx, -halfTruss, lx + 12f * dp, halfTruss, strokePaint); canvas.drawLine(lx, halfTruss, lx + 12f * dp, -halfTruss, strokePaint); }
        strokePaint.setColor(mainCol); strokePaint.setStrokeWidth(3.0f * dp);
        canvas.drawLine(-counterLen, -halfTruss, jibLen, -halfTruss * 0.5f, strokePaint); canvas.drawLine(-counterLen, halfTruss, jibLen, halfTruss * 0.5f, strokePaint); canvas.drawLine(-counterLen, 0f, jibLen, 0f, strokePaint);

        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF64748B); canvas.drawRect(-counterLen + 2f * dp, -halfTruss - 2f * dp, -counterLen + 18f * dp, halfTruss + 2f * dp, paint);
        paint.setColor(0xFFF8FAFC); subRect.set(-6f * dp, halfTruss, 8f * dp, halfTruss + 9f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        paint.setColor(mainCol); canvas.drawCircle(0f, 0f, 8f * dp, paint); canvas.restore();
    }

    private void drawConstructionDustAndSmoke(Canvas canvas, Paint paint, float ox, float oy, float phase, boolean heavyDiggingDust) {
        paint.setStyle(Paint.Style.FILL); int count = heavyDiggingDust ? 6 : 4;
        for (int i = 0; i < count; i++) {
            float p = ((phase * 0.55f) + i * (1.0f / count)) % 1.0f; double ang = i * 1.7 + phase * 0.3;
            float dist = p * (heavyDiggingDust ? 38f : 24f) * dp, rad = (6f + p * (heavyDiggingDust ? 18f : 12f)) * dp;
            int alpha = Math.max(0, Math.round((1.0f - p) * (heavyDiggingDust ? 135 : 95)));
            paint.setColor((i % 2 == 0) ? Color.argb(alpha, 212, 163, 115) : Color.argb(alpha, 100, 116, 139));
            canvas.drawCircle(ox + (float) Math.cos(ang) * dist, oy + (float) Math.sin(ang) * dist, rad, paint);
        }
        paint.setAlpha(255);
    }

    // ==================== LANDMARK 4: INTERNATIONAL AIRPORT ====================
    private void drawDetailedAirport25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        int apronCol = isSunnyDay ? 0xFF576A76 : (isMoonlightMode ? 0xFF1E293B : 0xFF111827);
        int runwayCol = isSunnyDay ? 0xFF45545E : (isMoonlightMode ? 0xFF0F172A : 0xFF090D16);
        int roofCreamCol = isSunnyDay ? 0xFFF5E6CC : 0xFFCBD5E1, roofTrimCol = isSunnyDay ? 0xFFD7C09D : 0xFF94A3B8;
        int skylightCol = isSunnyDay ? 0xFF00A8E8 : 0xFF38BDF8, skylightRimCol = isSunnyDay ? 0xFF80DEEA : 0xFFBAE6FD;
        int guideLineCol = isSunnyDay ? 0xFF90A4AE : 0xFF475569;

        paint.setStyle(Paint.Style.FILL); paint.setColor(apronCol); tempRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(tempRect, 20f * dp, 20f * dp, paint);
        canvas.save(); tempPath.reset(); tempPath.addRoundRect(tempRect, 20f * dp, 20f * dp, Path.Direction.CW); canvas.clipPath(tempPath);

        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.SQUARE); strokePaint.setColor(guideLineCol); strokePaint.setStrokeWidth(2.2f * dp);
        canvas.drawLine(cx - w * 0.76f, cy - h * 0.44f, cx - w * 0.76f, cy - h * 0.34f, strokePaint);
        canvas.drawLine(cx - w * 0.76f, cy - h * 0.34f, cx + w * 0.68f, cy - h * 0.34f, strokePaint);
        canvas.drawLine(cx + w * 0.68f, cy - h * 0.34f, cx + w * 0.68f, cy - h * 0.44f, strokePaint);
        canvas.drawLine(cx - w * 0.86f, cy + h * 0.20f, cx + w * 0.86f, cy + h * 0.20f, strokePaint);
        canvas.drawLine(cx - w * 0.86f, cy + h * 0.20f, cx - w * 0.86f, cy + h * 0.38f, strokePaint);
        canvas.drawLine(cx + w * 0.86f, cy + h * 0.20f, cx + w * 0.86f, cy + h * 0.38f, strokePaint);
        canvas.drawLine(cx - w * 0.56f, cy + h * 0.78f, cx + w * 0.56f, cy + h * 0.78f, strokePaint);
        drawHexagonPad(canvas, paint, strokePaint, cx - w * 0.72f, cy + h * 0.74f, w * 0.16f, runwayCol, guideLineCol);
        drawHexagonPad(canvas, paint, strokePaint, cx + w * 0.72f, cy + h * 0.74f, w * 0.16f, runwayCol, guideLineCol);

        // Main Runway, Threshold Markings & Edge Lights
        float rwTop = cy - h * 0.25f, rwBot = cy + h * 0.11f, rwCY = (rwTop + rwBot) * 0.5f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(runwayCol);
        canvas.drawRect(cx - w, rwTop, cx + w, rwBot, paint);
        canvas.drawRect(cx - w * 0.10f, cy - h * 0.44f, cx + w * 0.10f, cy + h * 0.28f, paint);
        canvas.drawRect(cx - w * 0.13f, cy + h * 0.86f, cx + w * 0.13f, cy + h, paint);

        strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(4.5f * dp);
        canvas.drawLine(cx - w, rwTop, cx - w * 0.10f, rwTop, strokePaint); canvas.drawLine(cx + w * 0.10f, rwTop, cx + w, rwTop, strokePaint);
        canvas.drawLine(cx - w, rwBot, cx - w * 0.10f, rwBot, strokePaint); canvas.drawLine(cx + w * 0.10f, rwBot, cx + w, rwBot, strokePaint);
        canvas.drawLine(cx - w * 0.10f, cy - h * 0.42f, cx - w * 0.10f, rwTop, strokePaint); canvas.drawLine(cx + w * 0.10f, cy - h * 0.42f, cx + w * 0.10f, rwTop, strokePaint);
        canvas.drawLine(cx - w * 0.10f, rwBot, cx - w * 0.10f, cy + h * 0.26f, strokePaint); canvas.drawLine(cx + w * 0.10f, rwBot, cx + w * 0.10f, cy + h * 0.26f, strokePaint);

        paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE);
        for (int z = -2; z <= 2; z++) {
            float zx = cx + z * (w * 0.034f);
            canvas.drawRect(zx - 3.5f * dp, cy - h * 0.42f, zx + 3.5f * dp, rwTop - 4f * dp, paint);
            canvas.drawRect(zx - 3.5f * dp, rwBot + 4f * dp, zx + 3.5f * dp, cy + h * 0.26f, paint);
            canvas.drawRect(zx - 3.5f * dp, cy + h * 0.88f, zx + 3.5f * dp, cy + h * 0.99f, paint);
        }
        strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(3.2f * dp); strokePaint.setPathEffect(laneDash);
        canvas.drawLine(cx - w, rwCY, cx + w, rwCY, strokePaint); strokePaint.setPathEffect(null);

        for (int lIdx = -5; lIdx <= 5; lIdx++) {
            if (lIdx == 0) continue;
            float lx = cx + lIdx * (w * 0.17f);
            if (!isSunnyDay) { paint.setColor(0x55FACC15); canvas.drawCircle(lx, rwTop + 7f * dp, 7.5f * dp, paint); canvas.drawCircle(lx, rwBot - 7f * dp, 7.5f * dp, paint); }
            paint.setColor(0xFFFACC15); canvas.drawRect(lx - 3f * dp, rwTop + 4f * dp, lx + 3f * dp, rwTop + 10f * dp, paint); canvas.drawRect(lx - 3f * dp, rwBot - 10f * dp, lx + 3f * dp, rwBot - 4f * dp, paint);
        }

        // Hangar, Radar Tower, Tech Facility & Ground Support Trucks
        RectF hangarRect = new RectF(cx - w * 0.88f, cy - h * 0.88f, cx - w * 0.64f, cy - h * 0.50f);
        paint.setColor(0x44000000); canvas.drawRect(hangarRect.left + 8f * dp, hangarRect.top + 10f * dp, hangarRect.right + 8f * dp, hangarRect.bottom + 10f * dp, paint);
        paint.setColor(roofCreamCol); canvas.drawRect(hangarRect, paint);
        paint.setColor(roofTrimCol); canvas.drawRect(hangarRect.centerX() - 4f * dp, hangarRect.top, hangarRect.centerX() + 4f * dp, hangarRect.bottom, paint);
        strokePaint.setColor(roofTrimCol); strokePaint.setStrokeWidth(2f * dp);
        for (int hr = 1; hr <= 5; hr++) { float ry = hangarRect.top + hr * (hangarRect.height() / 6f); canvas.drawLine(hangarRect.left, ry, hangarRect.right, ry, strokePaint); }
        strokePaint.setColor(0xFFCFD8DC);
        canvas.drawLine(hangarRect.left + 6f * dp, hangarRect.bottom, hangarRect.left, hangarRect.bottom + 14f * dp, strokePaint);
        canvas.drawLine(hangarRect.right - 6f * dp, hangarRect.bottom, hangarRect.right, hangarRect.bottom + 14f * dp, strokePaint);

        float radX = cx - w * 0.52f, radY = cy - h * 0.80f;
        paint.setColor(0xFFE53935); canvas.drawCircle(radX, radY, 16f * dp, paint); paint.setColor(0xFFFFB300); canvas.drawCircle(radX, radY, 11f * dp, paint); paint.setColor(0xFF8E24AA); canvas.drawCircle(radX, radY, 7f * dp, paint);

        RectF techRect = new RectF(cx - w * 0.60f, cy - h * 0.70f, cx - w * 0.34f, cy - h * 0.50f);
        paint.setColor(0x44000000); canvas.drawRect(techRect.left + 7f * dp, techRect.top + 8f * dp, techRect.right + 7f * dp, techRect.bottom + 8f * dp, paint);
        paint.setColor(0xFFCFD8DC); canvas.drawRect(techRect, paint);
        subRect.set(techRect); subRect.inset(3f * dp, 3f * dp); paint.setColor(0xFFA1887F); canvas.drawRect(subRect, paint);
        drawRooftopAC(canvas, paint, techRect.right - 22f * dp, techRect.top + 10f * dp); drawRooftopAC(canvas, paint, techRect.right - 10f * dp, techRect.top + 10f * dp);
        RectF satBox = new RectF(techRect.left + 4f * dp, techRect.bottom - 20f * dp, techRect.left + 26f * dp, techRect.bottom + 2f * dp);
        paint.setColor(0x44000000); canvas.drawRect(satBox.left + 4f * dp, satBox.top + 4f * dp, satBox.right + 4f * dp, satBox.bottom + 4f * dp, paint);
        paint.setColor(Color.WHITE); canvas.drawRect(satBox, paint); paint.setColor(roofTrimCol); canvas.drawCircle(satBox.centerX(), satBox.centerY(), 7.5f * dp, paint);

        drawGroundSupportTruck(canvas, paint, cx - w * 0.27f, cy - h * 0.58f, 16f * dp, 38f * dp, 0xFFFFB300, true);
        drawGroundSupportTruck(canvas, paint, cx - w * 0.18f, cy - h * 0.58f, 16f * dp, 36f * dp, 0xFFE53935, false);

        // Control Center, Shuttle Bus & Helipad with Spinning Rescue Chopper
        RectF ctrlStem = new RectF(cx - w * 0.11f, cy - h * 0.80f, cx + w * 0.11f, cy - h * 0.44f);
        RectF ctrlTop  = new RectF(cx - w * 0.19f, cy - h * 0.88f, cx + w * 0.19f, cy - h * 0.78f);
        paint.setColor(0x44000000);
        subRect.set(ctrlStem.left + 8f * dp, ctrlStem.top + 10f * dp, ctrlStem.right + 8f * dp, ctrlStem.bottom + 10f * dp); canvas.drawRoundRect(subRect, 6f * dp, 6f * dp, paint);
        subRect.set(ctrlTop.left + 8f * dp, ctrlTop.top + 10f * dp, ctrlTop.right + 8f * dp, ctrlTop.bottom + 10f * dp); canvas.drawRoundRect(subRect, 6f * dp, 6f * dp, paint);
        paint.setColor(roofCreamCol); canvas.drawRoundRect(ctrlStem, 6f * dp, 6f * dp, paint); canvas.drawRoundRect(ctrlTop, 6f * dp, 6f * dp, paint);
        float skW = (ctrlStem.width() - 18f * dp) * 0.5f, skH = (ctrlStem.height() - 32f * dp) / 5f;
        paint.setColor(skylightCol);
        for (int r = 0; r < 5; r++) {
            float sy = ctrlStem.top + 14f * dp + r * (skH + 2.5f * dp);
            canvas.drawRect(ctrlStem.left + 7f * dp, sy, ctrlStem.left + 7f * dp + skW, sy + skH, paint);
            canvas.drawRect(ctrlStem.centerX() + 2f * dp, sy, ctrlStem.centerX() + 2f * dp + skW, sy + skH, paint);
        }
        for (int c = -1; c <= 1; c++) { float bx = ctrlTop.centerX() + c * (ctrlTop.width() * 0.25f); subRect.set(bx - 10f * dp, ctrlTop.top + 5f * dp, bx + 10f * dp, ctrlTop.bottom - 5f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint); }

        RectF whiteBus = new RectF(cx + w * 0.15f, cy - h * 0.62f, cx + w * 0.22f, cy - h * 0.46f);
        paint.setColor(0x44000000); subRect.set(whiteBus.left + 4f * dp, whiteBus.top + 5f * dp, whiteBus.right + 4f * dp, whiteBus.bottom + 5f * dp); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        paint.setColor(Color.WHITE); canvas.drawRoundRect(whiteBus, 4f * dp, 4f * dp, paint);
        paint.setColor(skylightCol); canvas.drawRect(whiteBus.left + 3f * dp, whiteBus.top + 4f * dp, whiteBus.right - 3f * dp, whiteBus.top + 9f * dp, paint); canvas.drawRect(whiteBus.left + 3f * dp, whiteBus.bottom - 9f * dp, whiteBus.right - 3f * dp, whiteBus.bottom - 4f * dp, paint);

        float hpX = cx + w * 0.68f, hpY = cy - h * 0.64f, hpR = w * 0.18f;
        strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(3.2f * dp); canvas.drawCircle(hpX, hpY, hpR, strokePaint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE); float hBarW = hpR * 0.18f, hBarH = hpR * 0.58f;
        canvas.drawRect(hpX - hpR * 0.45f, hpY - hBarH, hpX - hpR * 0.45f + hBarW, hpY + hBarH, paint);
        canvas.drawRect(hpX + hpR * 0.45f - hBarW, hpY - hBarH, hpX + hpR * 0.45f, hpY + hBarH, paint);
        canvas.drawRect(hpX - hpR * 0.45f, hpY - hBarW * 0.45f, hpX + hpR * 0.45f, hpY + hBarW * 0.45f, paint);

        canvas.save(); canvas.translate(hpX + 4f * dp, hpY);
        paint.setColor(0x44000000); subRect.set(-24f * dp, -3f * dp, 30f * dp, 15f * dp); canvas.drawOval(subRect, paint);
        paint.setColor(0xFFFF7043); canvas.drawRect(-38f * dp, -2.5f * dp, -6f * dp, 2.5f * dp, paint); canvas.drawRect(-34f * dp, -7f * dp, -30f * dp, 7f * dp, paint);
        subRect.set(-12f * dp, -9.5f * dp, 26f * dp, 9.5f * dp); canvas.drawOval(subRect, paint);
        paint.setColor(0xFFFFCA28); subRect.set(-6f * dp, -6.5f * dp, 18f * dp, 6.5f * dp); canvas.drawOval(subRect, paint);
        paint.setColor(skylightCol); subRect.set(10f * dp, -6f * dp, 23f * dp, 6f * dp); canvas.drawOval(subRect, paint);
        canvas.rotate(starPhase * 22f); strokePaint.setColor(0xFF263238); strokePaint.setStrokeWidth(3f * dp);
        canvas.drawLine(-32f * dp, -32f * dp, 32f * dp, 32f * dp, strokePaint); canvas.drawLine(-32f * dp, 32f * dp, 32f * dp, -32f * dp, strokePaint);
        paint.setColor(Color.WHITE); canvas.drawCircle(0f, 0f, 3.5f * dp, paint); canvas.restore();

        // Main Domed Passenger Terminal, Jetways, Parked Planes & Baggage Carts
        float termCX = cx, domeCY = cy + h * 0.44f, domeR = w * 0.17f;
        RectF lowerWing = new RectF(cx - w * 0.30f, cy + h * 0.56f, cx + w * 0.30f, cy + h * 0.86f);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x44000000);
        canvas.drawCircle(termCX + 10f * dp, domeCY + 12f * dp, domeR, paint); canvas.drawRect(lowerWing.left + 10f * dp, lowerWing.top - 16f * dp, lowerWing.right + 10f * dp, lowerWing.bottom + 10f * dp, paint);

        float[] jetwayYs = { cy + h * 0.38f, cy + h * 0.51f };
        for (int j = 0; j < 2; j++) {
            float jy = jetwayYs[j];
            paint.setColor(0xFFECEFF1); canvas.drawRect(cx - w * 0.30f, jy - 5f * dp, cx - domeR * 0.85f, jy + 5f * dp, paint); canvas.drawRect(cx + domeR * 0.85f, jy - 5f * dp, cx + w * 0.30f, jy + 5f * dp, paint);
            paint.setColor(0xFFE53935); canvas.drawRect(cx - w * 0.30f, jy - 11f * dp, cx - w * 0.24f, jy - 5f * dp, paint); canvas.drawRect(cx + w * 0.24f, jy - 11f * dp, cx + w * 0.30f, jy - 5f * dp, paint);
        }
        paint.setColor(roofTrimCol); canvas.drawCircle(termCX, domeCY, domeR, paint); canvas.drawRoundRect(lowerWing, 6f * dp, 6f * dp, paint);
        paint.setColor(roofCreamCol); canvas.drawCircle(termCX, domeCY, domeR - 4f * dp, paint); canvas.drawRect(termCX - domeR + 4f * dp, domeCY, termCX + domeR - 4f * dp, lowerWing.top + 8f * dp, paint);
        subRect.set(lowerWing); subRect.inset(4f * dp, 4f * dp); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        drawRadialSkylightDome(canvas, paint, strokePaint, termCX, domeCY, domeR * 0.58f, skylightCol, skylightRimCol);
        drawRadialSkylightDome(canvas, paint, strokePaint, termCX, lowerWing.centerY(), domeR * 0.56f, skylightCol, skylightRimCol);

        paint.setStyle(Paint.Style.FILL); paint.setColor(skylightCol);
        for (int s = 0; s < 3; s++) {
            float lx = lowerWing.left + 12f * dp + s * 14f * dp, rx = lowerWing.right - 12f * dp - s * 14f * dp;
            subRect.set(lx - 3.5f * dp, lowerWing.top + 10f * dp, lx + 3.5f * dp, lowerWing.bottom - 10f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
            subRect.set(rx - 3.5f * dp, lowerWing.top + 10f * dp, rx + 3.5f * dp, lowerWing.bottom - 10f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        }

        drawDetailedJetAirliner25D(canvas, paint, strokePaint, cx - w * 0.50f, cy + h * 0.45f, 0f, 1.12f, 255, 8f * dp, 10f * dp, 0xFFFF5252, 0xFF1976D2, false, starPhase);
        drawDetailedJetAirliner25D(canvas, paint, strokePaint, cx + w * 0.45f, cy + h * 0.34f, 180f, 0.85f, 255, 7f * dp, 9f * dp, 0xFFE53935, 0xFF0288D1, false, starPhase);
        drawTurbopropPlane25D(canvas, paint, strokePaint, cx + w * 0.72f, cy + h * 0.74f, starPhase);

        float bagY = cy + h * 0.32f; int[] cartCols = { 0xFFE53935, 0xFF43A047, 0xFF1E88E5 };
        for (int c = 0; c < 3; c++) {
            float bx = cx - w * 0.84f + c * 15f * dp;
            paint.setColor(Color.WHITE); canvas.drawRect(bx - 5.5f * dp, bagY - 4f * dp, bx + 5.5f * dp, bagY + 4f * dp, paint);
            paint.setColor(cartCols[c]); canvas.drawRect(bx - 3.5f * dp, bagY - 2.5f * dp, bx + 3.5f * dp, bagY + 2.5f * dp, paint);
        }
        paint.setColor(Color.WHITE); subRect.set(cx - w * 0.84f + 42f * dp, bagY - 4.5f * dp, cx - w * 0.84f + 54f * dp, bagY + 4.5f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        drawGroundSupportTruck(canvas, paint, cx - w * 0.77f, cy + h * 0.74f, 14f * dp, 34f * dp, 0xFFFBC02D, true);
        drawGroundSupportTruck(canvas, paint, cx - w * 0.67f, cy + h * 0.76f, 12f * dp, 20f * dp, 0xFFF57F17, false);

        // Live Animated Jet Airliner Takeoff Cycle
        float cycleDuration = 1.45f, rawCycle = starPhase * 0.18f, t = (rawCycle % cycleDuration) / cycleDuration;
        int liveryIdx = ((int) (rawCycle / cycleDuration)) % 4;
        int[][] liveries = { { 0xFFFF5252, 0xFF0288D1 }, { 0xFF1E88E5, 0xFFFFB300 }, { 0xFF00897B, 0xFFFBC02D }, { 0xFF8E24AA, 0xFFFF7043 } };
        float planeX, planeScale = 0.82f, shadowOffX = 8f * dp, shadowOffY = 12f * dp; int planeAlpha = 255; boolean showTakeoffStreaks = false;
        if (t < 0.16f) { float p = t / 0.16f; planeX = (cx - w * 0.88f) + p * (w * 0.12f); if (p > 0.5f) showTakeoffStreaks = true; }
        else if (t < 0.55f) { float p = (t - 0.16f) / 0.39f; planeX = (cx - w * 0.76f) + (p * p) * (w * 0.96f); showTakeoffStreaks = true; }
        else if (t < 0.92f) {
            float p = (t - 0.55f) / 0.37f; planeX = (cx + w * 0.20f) + p * (w * 0.78f); planeScale = 0.82f + p * 0.58f;
            shadowOffX = (8f + p * 48f) * dp; shadowOffY = (12f + p * 56f) * dp; showTakeoffStreaks = true;
            if (p > 0.45f) planeAlpha = Math.max(0, Math.round(255f * (1f - (p - 0.45f) / 0.55f)));
        } else { planeAlpha = 0; planeX = cx - w * 0.88f; }
        if (planeAlpha > 5) drawDetailedJetAirliner25D(canvas, paint, strokePaint, planeX, rwCY, 0f, planeScale, planeAlpha, shadowOffX, shadowOffY, liveries[liveryIdx][0], liveries[liveryIdx][1], showTakeoffStreaks, starPhase);

        canvas.restore();
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF37474F); strokePaint.setStrokeWidth(3f * dp);
        subRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(subRect, 20f * dp, 20f * dp, strokePaint);
    }

    private void drawDetailedJetAirliner25D(Canvas canvas, Paint paint, Paint strokePaint, float x, float y, float angleDeg, float scale, int alpha, float shadowDx, float shadowDy, int wingStripeCol, int accentCol, boolean speedTrails, float starPhase) {
        canvas.save(); canvas.translate(x, y); canvas.rotate(angleDeg);
        paint.setStyle(Paint.Style.FILL); paint.setColor(Color.argb(Math.min(95, (alpha * 95) / 255), 0, 0, 0));
        canvas.save(); canvas.translate(shadowDx, shadowDy); float shadowScale = scale * Math.max(0.55f, 1.0f - (shadowDx / (120f * dp))); canvas.scale(shadowScale, shadowScale); drawAirlinerSilhouettePath(canvas, paint); canvas.restore();
        canvas.scale(scale, scale);

        if (speedTrails && alpha > 20) {
            strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(Color.argb(Math.min(180, (alpha * 180) / 255), 255, 255, 255)); strokePaint.setStrokeWidth(1.6f * dp);
            float[] trailYs = { -38f * dp, -26f * dp, -14f * dp, 14f * dp, 26f * dp, 38f * dp };
            for (int i = 0; i < trailYs.length; i++) { float len = (i == 1 || i == 4) ? 82f * dp : 58f * dp; canvas.drawLine(-18f * dp - len, trailYs[i], -18f * dp, trailYs[i], strokePaint); }
        }
        paint.setStyle(Paint.Style.FILL); paint.setColor(applyAlpha(0xFFCFD8DC, alpha));
        float[] engYs = { -22f * dp, -12f * dp, 12f * dp, 22f * dp };
        for (float ey : engYs) { subRect.set(-6f * dp, ey - 2.6f * dp, 8f * dp, ey + 2.6f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint); }

        tempPath.reset(); tempPath.moveTo(10f * dp, -4.5f * dp); tempPath.lineTo(-10f * dp, -48f * dp); tempPath.lineTo(-18f * dp, -48f * dp); tempPath.lineTo(-8f * dp, -4.5f * dp); tempPath.lineTo(-8f * dp, 4.5f * dp); tempPath.lineTo(-18f * dp, 48f * dp); tempPath.lineTo(-10f * dp, 48f * dp); tempPath.lineTo(10f * dp, 4.5f * dp); tempPath.close();
        paint.setColor(applyAlpha(Color.WHITE, alpha)); canvas.drawPath(tempPath, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(applyAlpha(wingStripeCol, alpha)); strokePaint.setStrokeWidth(3.2f * dp);
        canvas.drawLine(6f * dp, -6f * dp, -12f * dp, -45f * dp, strokePaint); canvas.drawLine(6f * dp, 6f * dp, -12f * dp, 45f * dp, strokePaint);
        strokePaint.setStrokeWidth(2.2f * dp); canvas.drawLine(0f, -12f * dp, -15f * dp, -42f * dp, strokePaint); canvas.drawLine(0f, 12f * dp, -15f * dp, 42f * dp, strokePaint);

        tempPath.reset(); tempPath.moveTo(-28f * dp, -3f * dp); tempPath.lineTo(-39f * dp, -16f * dp); tempPath.lineTo(-43f * dp, -16f * dp); tempPath.lineTo(-36f * dp, 0f); tempPath.lineTo(-43f * dp, 16f * dp); tempPath.lineTo(-39f * dp, 16f * dp); tempPath.lineTo(-28f * dp, 3f * dp); tempPath.close();
        paint.setColor(applyAlpha(Color.WHITE, alpha)); canvas.drawPath(tempPath, paint);
        strokePaint.setColor(applyAlpha(wingStripeCol, alpha)); strokePaint.setStrokeWidth(2.2f * dp);
        canvas.drawLine(-31f * dp, -3f * dp, -41f * dp, -15f * dp, strokePaint); canvas.drawLine(-31f * dp, 3f * dp, -41f * dp, 15f * dp, strokePaint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(applyAlpha(0xFFDCE4EC, alpha)); subRect.set(-40f * dp, -5.2f * dp, 36f * dp, 5.2f * dp); canvas.drawRoundRect(subRect, 12f * dp, 12f * dp, paint);
        paint.setColor(applyAlpha(Color.WHITE, alpha)); subRect.set(-39f * dp, -5.2f * dp, 36f * dp, 2.2f * dp); canvas.drawRoundRect(subRect, 10f * dp, 10f * dp, paint);
        paint.setColor(applyAlpha(accentCol, alpha)); subRect.set(24f * dp, -3.8f * dp, 33f * dp, 3.8f * dp); canvas.drawArc(subRect, -75f, 150f, true, paint);

        paint.setColor(applyAlpha(!isSunnyDay ? 0xFFFDE047 : accentCol, alpha));
        for (int wIdx = -6; wIdx <= 5; wIdx++) { float wx = wIdx * 4.2f * dp; canvas.drawCircle(wx, -3.2f * dp, 0.9f * dp, paint); canvas.drawCircle(wx, 3.2f * dp, 0.9f * dp, paint); }
        paint.setColor(applyAlpha(wingStripeCol, alpha)); subRect.set(-42f * dp, -1.3f * dp, -28f * dp, 1.3f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);
        if (!isSunnyDay && alpha > 40) {
            paint.setColor(applyAlpha(0xFFEF4444, alpha)); canvas.drawCircle(-14f * dp, -47f * dp, 2.4f * dp, paint);
            paint.setColor(applyAlpha(0xFF22C55E, alpha)); canvas.drawCircle(-14f * dp, 47f * dp, 2.4f * dp, paint);
            if (((int) (starPhase * 5f)) % 2 == 0) { paint.setColor(applyAlpha(Color.WHITE, alpha)); canvas.drawCircle(-41f * dp, 0f, 3.0f * dp, paint); }
        }
        canvas.restore();
    }

    private void drawAirlinerSilhouettePath(Canvas canvas, Paint paint) {
        tempPath.reset(); tempPath.moveTo(36f * dp, 0f); tempPath.lineTo(10f * dp, -5f * dp); tempPath.lineTo(-10f * dp, -48f * dp); tempPath.lineTo(-18f * dp, -48f * dp); tempPath.lineTo(-8f * dp, -5f * dp); tempPath.lineTo(-28f * dp, -4f * dp); tempPath.lineTo(-39f * dp, -16f * dp); tempPath.lineTo(-43f * dp, 0f); tempPath.lineTo(-39f * dp, 16f * dp); tempPath.lineTo(-28f * dp, 4f * dp); tempPath.lineTo(-8f * dp, 5f * dp); tempPath.lineTo(-18f * dp, 48f * dp); tempPath.lineTo(-10f * dp, 48f * dp); tempPath.lineTo(10f * dp, 5f * dp); tempPath.close();
        canvas.drawPath(tempPath, paint);
    }

    private void drawTurbopropPlane25D(Canvas canvas, Paint paint, Paint strokePaint, float x, float y, float starPhase) {
        canvas.save(); canvas.translate(x, y); paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFE53935); subRect.set(-34f * dp, 6f * dp, -10f * dp, 16f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        paint.setColor(0xFFFFB300); canvas.drawRect(-32f * dp, 8f * dp, -12f * dp, 11f * dp, paint);
        paint.setColor(0x44000000); subRect.set(-37f * dp, 4f * dp, 47f * dp, 14f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        subRect.set(1f * dp, -22f * dp, 9f * dp, 34f * dp); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        paint.setColor(Color.WHITE); subRect.set(-42f * dp, -3f * dp, 42f * dp, 7f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        paint.setColor(0xFFE53935); canvas.drawRect(-40f * dp, -3f * dp, 40f * dp, 0f, paint);
        paint.setColor(Color.WHITE); subRect.set(-14f * dp, 22f * dp, 14f * dp, 28f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        paint.setColor(0xFFE53935); canvas.drawRect(-12f * dp, 25f * dp, 12f * dp, 28f * dp, paint);
        paint.setColor(Color.WHITE); subRect.set(-4.5f * dp, -26f * dp, 4.5f * dp, 30f * dp); canvas.drawRoundRect(subRect, 6f * dp, 6f * dp, paint);
        paint.setColor(0xFF29B6F6); subRect.set(-3.5f * dp, -22f * dp, 3.5f * dp, -14f * dp); canvas.drawArc(subRect, 180f, 180f, true, paint);
        float propW = 13f * dp * (0.35f + 0.65f * Math.abs((float) Math.cos(starPhase * 18f)));
        paint.setColor(0xFFFBC02D); subRect.set(-propW, -29f * dp, propW, -26.5f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint); canvas.restore();
    }

    private void drawRadialSkylightDome(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float r, int glassCol, int rimCol) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE); canvas.drawCircle(cx, cy, r + 3f * dp, paint); paint.setColor(glassCol); canvas.drawCircle(cx, cy, r, paint);
        paint.setColor(rimCol); canvas.drawCircle(cx, cy, r * 0.72f, paint); paint.setColor(glassCol); canvas.drawCircle(cx, cy, r * 0.58f, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(2.2f * dp);
        for (int i = 0; i < 4; i++) { double a = i * (Math.PI / 4.0); float dx = (float) Math.cos(a) * r, dy = (float) Math.sin(a) * r; canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, strokePaint); }
        paint.setColor(Color.WHITE); canvas.drawCircle(cx, cy, r * 0.34f, paint); paint.setColor(0xFF263238); canvas.drawCircle(cx, cy, 2.5f * dp, paint);
    }

    private void drawHexagonPad(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float radius, int fillCol, int strokeCol) {
        tempPath.reset();
        for (int i = 0; i < 6; i++) { double a = i * (Math.PI / 3.0); float px = cx + (float) Math.cos(a) * radius, py = cy + (float) Math.sin(a) * radius; if (i == 0) tempPath.moveTo(px, py); else tempPath.lineTo(px, py); }
        tempPath.close();
        paint.setStyle(Paint.Style.FILL); paint.setColor(fillCol); canvas.drawPath(tempPath, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(strokeCol); strokePaint.setStrokeWidth(2f * dp); canvas.drawPath(tempPath, strokePaint);
    }

    private void drawGroundSupportTruck(Canvas canvas, Paint paint, float cx, float cy, float w, float h, int bodyCol, boolean isTanker) {
        float hw = w * 0.5f, hh = h * 0.5f; paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x44000000); subRect.set(cx - hw + 3f * dp, cy - hh + 4f * dp, cx + hw + 3f * dp, cy + hh + 4f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        paint.setColor(Color.WHITE); subRect.set(cx - hw, cy + hh * 0.35f, cx + hw, cy + hh); canvas.drawRoundRect(subRect, 2.5f * dp, 2.5f * dp, paint);
        paint.setColor(0xFF29B6F6); canvas.drawRect(cx - hw + 2f * dp, cy + hh * 0.55f, cx + hw - 2f * dp, cy + hh * 0.82f, paint);
        paint.setColor(bodyCol); subRect.set(cx - hw, cy - hh, cx + hw, cy + hh * 0.35f); float r = isTanker ? 5f * dp : 2f * dp; canvas.drawRoundRect(subRect, r, r, paint);
        paint.setColor(0xFFFFF59D);
        if (isTanker) { canvas.drawCircle(cx, cy - hh * 0.55f, 2.5f * dp, paint); canvas.drawCircle(cx, cy - hh * 0.10f, 2.5f * dp, paint); }
        else canvas.drawRect(cx - 2f * dp, cy - hh + 3f * dp, cx + 2f * dp, cy + hh * 0.25f, paint);
    }

    private void drawRooftopAC(Canvas canvas, Paint paint, float x, float y) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE); canvas.drawRect(x - 4.5f * dp, y - 4.5f * dp, x + 4.5f * dp, y + 4.5f * dp, paint);
        paint.setColor(0xFF263238); canvas.drawCircle(x, y, 2.5f * dp, paint);
    }

    private int applyAlpha(int color, int alpha) { return (Math.min(255, Math.max(0, alpha)) << 24) | (color & 0x00FFFFFF); }

    // ==================== LANDMARK 5: DENSE TROPICAL RAINFOREST ====================
    private void drawDenseRainforest25D(Canvas canvas, Paint paint, Paint strokePaint, Building b, float cx, float cy, float w, float h) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF052E16);
        tempRect.set(cx - w * 0.92f, cy - h * 0.92f, cx + w * 0.92f, cy + h * 0.92f); canvas.drawRoundRect(tempRect, 64f * dp, 64f * dp, paint);
        paint.setColor(0xFF6D543E); subRect.set(cx - w * 0.24f, cy + h * 0.56f, cx + w * 0.30f, cy + h * 0.94f); canvas.drawOval(subRect, paint);
        paint.setColor(0xFF8D7358); subRect.set(cx - w * 0.16f, cy + h * 0.64f, cx + w * 0.22f, cy + h * 0.88f); canvas.drawOval(subRect, paint);
        drawTropicalPalmRosette(canvas, strokePaint, paint, cx - w * 0.12f, cy + h * 0.78f, 32f * dp);
        drawTropicalPalmRosette(canvas, strokePaint, paint, cx + w * 0.16f, cy + h * 0.80f, 30f * dp);
        drawTropicalPalmRosette(canvas, strokePaint, paint, cx + w * 0.02f, cy + h * 0.86f, 26f * dp);
        if (b.forestCrowns == null) return;
        paint.setColor(0x44000000);
        for (int i = 0, n = b.forestCrowns.size(); i < n; i++) { CanopyCrown c = b.forestCrowns.get(i); canvas.drawCircle(cx + c.ox + 9f * dp, cy + c.oy + 11f * dp, c.radius * 1.04f, paint); }
        for (int i = 0, n = b.forestCrowns.size(); i < n; i++) {
            CanopyCrown c = b.forestCrowns.get(i); float tx = cx + c.ox, ty = cy + c.oy, r = c.radius;
            paint.setColor(c.shadowCol); canvas.drawCircle(tx, ty, r, paint);
            for (int p = 0; p < 6; p++) canvas.drawCircle(tx + c.puffDx[p], ty + c.puffDy[p], c.puffR[p], paint);
            paint.setColor(c.midCol); canvas.drawCircle(tx - r * 0.08f, ty - r * 0.08f, r * 0.78f, paint);
            for (int p = 0; p < 6; p++) canvas.drawCircle(tx + c.puffDx[p] * 0.76f - r * 0.05f, ty + c.puffDy[p] * 0.76f - r * 0.05f, c.puffR[p] * 0.78f, paint);
            paint.setColor(c.highlightCol);
            canvas.drawCircle(tx - r * 0.24f, ty - r * 0.24f, r * 0.44f, paint); canvas.drawCircle(tx + r * 0.18f, ty - r * 0.22f, r * 0.34f, paint);
            canvas.drawCircle(tx - r * 0.14f, ty + r * 0.18f, r * 0.32f, paint); canvas.drawCircle(tx + r * 0.14f, ty + r * 0.12f, r * 0.26f, paint);
        }
    }

    private void drawTropicalPalmRosette(Canvas canvas, Paint strokePaint, Paint fillPaint, float px, float py, float rad) {
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        for (int f = 0; f < 9; f++) {
            double ang = f * (Math.PI * 2.0 / 9.0) + 0.2; float ex = px + (float) Math.cos(ang) * rad, ey = py + (float) Math.sin(ang) * rad;
            strokePaint.setColor(0xFF14532D); strokePaint.setStrokeWidth(4.5f * dp); canvas.drawLine(px, py, ex, ey, strokePaint);
            strokePaint.setColor(0xFF4D7C0F); strokePaint.setStrokeWidth(2.2f * dp); canvas.drawLine(px, py, ex, ey, strokePaint);
        }
        fillPaint.setStyle(Paint.Style.FILL); fillPaint.setColor(0xFF65A30D); canvas.drawCircle(px, py, 4.5f * dp, fillPaint);
    }

    // ==================== LANDMARK 6: AMUSEMENT THEME PARK ====================
    private void drawDetailedAmusementPark(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFE9F3C0); tempRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(tempRect, 28f * dp, 28f * dp, paint);
        canvas.save(); tempPath.reset(); tempPath.addRoundRect(tempRect, 28f * dp, 28f * dp, Path.Direction.CW); canvas.clipPath(tempPath);

        // Winding Park Walkways
        tempPath.reset();
        tempPath.moveTo(cx - w * 0.65f, cy - h); tempPath.cubicTo(cx - w * 0.65f, cy - h * 0.2f, cx - w * 0.55f, cy + h * 0.4f, cx - w * 0.58f, cy + h);
        tempPath.moveTo(cx - w * 0.02f, cy - h); tempPath.cubicTo(cx - w * 0.05f, cy - h * 0.45f, cx - w * 0.45f, cy - h * 0.35f, cx - w * 0.62f, cy - h * 0.15f);
        tempPath.moveTo(cx - w * 0.04f, cy - h * 0.55f); tempPath.cubicTo(cx + w * 0.22f, cy - h * 0.45f, cx + w * 0.28f, cy + h * 0.1f, cx + w * 0.85f, cy + h * 0.25f);
        tempPath.moveTo(cx + w * 0.58f, cy - h); tempPath.cubicTo(cx + w * 0.62f, cy - h * 0.55f, cx + w * 0.92f, cy - h * 0.45f, cx + w, cy - h * 0.35f);
        tempPath.moveTo(cx - w, cy - h * 0.48f); tempPath.lineTo(cx - w * 0.62f, cy - h * 0.42f);
        tempPath.moveTo(cx - w * 0.60f, cy + h * 0.22f); tempPath.cubicTo(cx - w * 0.20f, cy + h * 0.30f, cx - w * 0.25f, cy + h * 0.75f, cx - w * 0.12f, cy + h);
        tempPath.moveTo(cx + w * 0.68f, cy + h * 0.22f); tempPath.cubicTo(cx + w * 0.52f, cy + h * 0.50f, cx + w * 0.52f, cy + h * 0.78f, cx + w * 0.60f, cy + h);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setColor(0xFFE2BEA0); strokePaint.setStrokeWidth(28f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFFF5DBC4); strokePaint.setStrokeWidth(22f * dp); canvas.drawPath(tempPath, strokePaint);

        // Steam Train Loop, Station & Animated Train Cars
        float trCX = cx - w * 0.40f, trCY = cy - h * 0.68f;
        RectF outerTrack = new RectF(trCX - w * 0.22f, trCY - h * 0.17f, trCX + w * 0.22f, trCY + h * 0.17f);
        RectF innerLoop  = new RectF(trCX - w * 0.12f, trCY - h * 0.04f, trCX + w * 0.30f, trCY + h * 0.12f);
        strokePaint.setColor(0xFF8D6E63); strokePaint.setStrokeWidth(9f * dp); strokePaint.setPathEffect(railSleeperDash);
        canvas.drawRoundRect(outerTrack, 32f * dp, 32f * dp, strokePaint); canvas.drawRoundRect(innerLoop, 22f * dp, 22f * dp, strokePaint); strokePaint.setPathEffect(null);
        strokePaint.setColor(0xFFB7950B); strokePaint.setStrokeWidth(2.2f * dp);
        canvas.drawRoundRect(outerTrack, 32f * dp, 32f * dp, strokePaint); canvas.drawRoundRect(innerLoop, 22f * dp, 22f * dp, strokePaint);

        RectF stRect = new RectF(trCX - w * 0.11f, trCY - h * 0.09f, trCX + w * 0.07f, trCY + h * 0.04f);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x33000000); canvas.drawRect(stRect.left + 5f * dp, stRect.top + 6f * dp, stRect.right + 5f * dp, stRect.bottom + 6f * dp, paint);
        paint.setColor(0xFFF28B9B); canvas.drawRect(stRect, paint);
        tempPath.reset(); tempPath.moveTo(stRect.left, stRect.bottom); tempPath.lineTo(stRect.centerX(), stRect.centerY()); tempPath.lineTo(stRect.right, stRect.bottom); tempPath.close();
        paint.setColor(0xFFD96B7B); canvas.drawPath(tempPath, paint);
        strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(1.5f * dp);
        canvas.drawLine(stRect.left, stRect.top, stRect.centerX(), stRect.centerY(), strokePaint); canvas.drawLine(stRect.right, stRect.top, stRect.centerX(), stRect.centerY(), strokePaint);
        for (int carIdx = 0; carIdx < 3; carIdx++) {
            double ta = starPhase * 1.4 - carIdx * 0.22; float tx = trCX + (float) Math.cos(ta) * (w * 0.22f), ty = trCY + (float) Math.sin(ta) * (h * 0.17f);
            paint.setColor(carIdx == 0 ? 0xFFC0392B : 0xFF8E44AD); subRect.set(tx - 6f * dp, ty - 4f * dp, tx + 6f * dp, ty + 4f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        }

        // Go-Kart Track, Fairytale Castle & Roller Coaster
        float gkX = cx - w * 0.82f, gkY = cy - h * 0.12f;
        tempPath.reset(); tempPath.moveTo(gkX - w * 0.08f, gkY - h * 0.16f); tempPath.cubicTo(gkX - w * 0.16f, gkY - h * 0.30f, gkX + w * 0.10f, gkY - h * 0.30f, gkX + w * 0.10f, gkY - h * 0.12f); tempPath.lineTo(gkX + w * 0.10f, gkY + h * 0.12f); tempPath.cubicTo(gkX + w * 0.10f, gkY + h * 0.30f, gkX - w * 0.16f, gkY + h * 0.30f, gkX - w * 0.08f, gkY + h * 0.12f); tempPath.cubicTo(gkX - w * 0.06f, gkY + h * 0.02f, gkX + w * 0.02f, gkY + h * 0.02f, gkX + w * 0.02f, gkY + h * 0.12f);
        strokePaint.setColor(0xFF7F8C8D); strokePaint.setStrokeWidth(24f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFFECF0F1); strokePaint.setStrokeWidth(2f * dp); strokePaint.setPathEffect(kartDash); canvas.drawPath(tempPath, strokePaint); strokePaint.setPathEffect(null);
        paint.setColor(0xFFE8889A); canvas.drawRect(gkX - w * 0.04f, gkY - h * 0.10f, gkX + w * 0.02f, gkY - h * 0.04f, paint);

        float casX = cx - w * 0.12f, casY = cy - h * 0.12f;
        paint.setColor(0x38000000); canvas.drawCircle(casX + 18f * dp, casY + 18f * dp, w * 0.16f, paint);
        paint.setColor(0xFF9E826B); canvas.drawRect(casX - w * 0.11f, casY - h * 0.10f, casX + w * 0.11f, casY + h * 0.10f, paint);
        float[][] bastions = { { casX - w * 0.14f, casY - h * 0.02f, 24f * dp }, { casX - w * 0.08f, casY - h * 0.12f, 22f * dp }, { casX + w * 0.09f, casY + h * 0.08f, 26f * dp } };
        for (float[] bTower : bastions) {
            paint.setColor(0xFF8D735D); canvas.drawCircle(bTower[0], bTower[1], bTower[2], paint); paint.setColor(0xFFB89B82); canvas.drawCircle(bTower[0], bTower[1], bTower[2] * 0.72f, paint);
            strokePaint.setColor(0xFFD7CCC8); strokePaint.setStrokeWidth(3.5f * dp); strokePaint.setPathEffect(railSleeperDash); canvas.drawCircle(bTower[0], bTower[1], bTower[2] * 0.86f, strokePaint); strokePaint.setPathEffect(null);
        }
        float[][] pinkCones = { { casX - w * 0.05f, casY + h * 0.06f, 26f * dp }, { casX + w * 0.01f, casY - h * 0.06f, 34f * dp }, { casX + w * 0.12f, casY - h * 0.12f, 25f * dp } };
        for (float[] pc : pinkCones) drawConicalRoof25D(canvas, paint, pc[0], pc[1], pc[2], 0xFFE06377, 0xFFF48FB1, 0xFFAD1457);

        float rcX = cx + w * 0.16f, rcY = cy + h * 0.50f;
        RectF loop1 = new RectF(rcX - w * 0.30f, rcY - h * 0.22f, rcX + w * 0.18f, rcY + h * 0.20f);
        RectF loop2 = new RectF(rcX - w * 0.08f, rcY - h * 0.16f, rcX + w * 0.34f, rcY + h * 0.16f);
        strokePaint.setColor(0x26000000); strokePaint.setStrokeWidth(12f * dp);
        canvas.save(); canvas.translate(14f * dp, 16f * dp); canvas.drawOval(loop1, strokePaint); canvas.drawOval(loop2, strokePaint); canvas.restore();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x33000000); canvas.drawCircle(rcX - w * 0.05f + 16f * dp, rcY + 14f * dp, w * 0.13f, paint);
        paint.setColor(0xFF7F8C8D); canvas.drawCircle(rcX - w * 0.12f, rcY + h * 0.02f, w * 0.11f, paint);
        paint.setColor(0xFF95A5A6); canvas.drawCircle(rcX - w * 0.04f, rcY - h * 0.01f, w * 0.09f, paint);
        paint.setColor(0xFFBDC3C7); canvas.drawCircle(rcX + w * 0.02f, rcY - h * 0.04f, w * 0.065f, paint);
        strokePaint.setColor(0xFF5499C7); strokePaint.setStrokeWidth(8.5f * dp); strokePaint.setPathEffect(railSleeperDash); canvas.drawOval(loop1, strokePaint); canvas.drawOval(loop2, strokePaint); strokePaint.setPathEffect(null);
        strokePaint.setColor(0xFF85C1E9); strokePaint.setStrokeWidth(3.5f * dp); canvas.drawOval(loop1, strokePaint); canvas.drawOval(loop2, strokePaint);

        int[] coasterCols = { 0xFFE74C3C, 0xFFF1C40F, 0xFF2ECC71, 0xFF9B59B6 };
        for (int c = 0; c < 4; c++) {
            double ca = starPhase * 2.4 - c * 0.16; float carX = loop1.centerX() + (float) Math.cos(ca) * (loop1.width() * 0.5f), carY = loop1.centerY() + (float) Math.sin(ca) * (loop1.height() * 0.5f);
            paint.setColor(coasterCols[c]); subRect.set(carX - 6f * dp, carY - 4.5f * dp, carX + 6f * dp, carY + 4.5f * dp); canvas.drawRoundRect(subRect, 2.5f * dp, 2.5f * dp, paint);
        }

        // Skull Cave, Ferris Wheel, Water Slide, Bumper Boats, Circus Tent, Teacups & Pirate Ships
        float skX = cx + w * 0.42f, skY = cy - h * 0.72f;
        paint.setColor(0x33000000); canvas.drawCircle(skX + 8f * dp, skY + 8f * dp, w * 0.09f, paint);
        paint.setColor(0xFF7F8C8D); canvas.drawCircle(skX, skY, w * 0.09f, paint); paint.setColor(0xFF95A5A6); canvas.drawCircle(skX - 4f * dp, skY - 4f * dp, w * 0.07f, paint);
        paint.setColor(0xFF2C3E50); canvas.drawCircle(skX - 12f * dp, skY - 8f * dp, 7f * dp, paint); canvas.drawCircle(skX + 8f * dp, skY - 12f * dp, 7f * dp, paint); canvas.drawCircle(skX - 10f * dp, skY + 12f * dp, 9f * dp, paint);

        float fwX = cx + w * 0.74f, fwY = cy - h * 0.78f, shadowCX = fwX + 18f * dp, shadowCY = fwY + 38f * dp;
        strokePaint.setColor(0x30000000); strokePaint.setStrokeWidth(2.5f * dp); canvas.drawCircle(shadowCX, shadowCY, 32f * dp, strokePaint);
        for (int s = 0; s < 8; s++) {
            double sa = starPhase * 0.8 + s * (Math.PI / 4.0); float sx = shadowCX + (float) Math.cos(sa) * 32f * dp, sy = shadowCY + (float) Math.sin(sa) * 32f * dp;
            canvas.drawLine(shadowCX, shadowCY, sx, sy, strokePaint); paint.setColor(0x30000000); canvas.drawCircle(sx, sy, 4.5f * dp, paint);
        }
        paint.setColor(0xFF5499C7); subRect.set(fwX - 46f * dp, fwY - 6f * dp, fwX + 46f * dp, fwY + 6f * dp); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        for (int g = -3; g <= 3; g++) {
            float gxPos = fwX + g * 12f * dp + (float) Math.sin(starPhase + g) * 3f * dp;
            paint.setColor(coasterCols[Math.abs(g) % coasterCols.length]); subRect.set(gxPos - 4.5f * dp, fwY - 9f * dp, gxPos + 4.5f * dp, fwY + 9f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        }

        float wsX = cx + w * 0.56f, wsY = cy - h * 0.36f;
        tempPath.reset(); tempPath.moveTo(wsX - w * 0.18f, wsY + 12f * dp); tempPath.lineTo(wsX + w * 0.12f, wsY + 12f * dp); tempPath.lineTo(wsX - w * 0.08f, wsY + 38f * dp); tempPath.lineTo(wsX - w * 0.18f, wsY + 38f * dp); tempPath.close();
        paint.setColor(0x33000000); canvas.drawPath(tempPath, paint);
        subRect.set(wsX + w * 0.08f, wsY - 22f * dp, wsX + w * 0.24f, wsY + 22f * dp); paint.setColor(0xFFB39DDB); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        subRect.inset(4f * dp, 4f * dp); paint.setColor(0xFF4DD0E1); canvas.drawRect(subRect, paint);
        paint.setColor(0xFF26C6DA); canvas.drawRect(wsX - w * 0.18f, wsY - 9f * dp, wsX + w * 0.12f, wsY + 9f * dp, paint);
        paint.setColor(0xFF80DEEA); canvas.drawRect(wsX - w * 0.18f, wsY - 5f * dp, wsX + w * 0.12f, wsY + 5f * dp, paint);
        paint.setColor(0xFFB39DDB); canvas.drawRect(wsX - w * 0.24f, wsY - 14f * dp, wsX - w * 0.16f, wsY + 14f * dp, paint);
        float raftX = (wsX - w * 0.15f) + ((starPhase * 0.6f) % 1.0f) * (w * 0.30f);
        paint.setColor(0xFFFACC15); subRect.set(raftX - 6f * dp, wsY - 4f * dp, raftX + 6f * dp, wsY + 4f * dp); canvas.drawOval(subRect, paint);

        float bpX = cx + w * 0.66f, bpY = cy + h * 0.02f;
        subRect.set(bpX - w * 0.22f, bpY - h * 0.14f, bpX + w * 0.22f, bpY + h * 0.14f); paint.setColor(0xFFA3E4D7); canvas.drawRoundRect(subRect, 48f * dp, 48f * dp, paint);
        subRect.inset(5f * dp, 5f * dp); paint.setColor(0xFF76D7C4); canvas.drawRoundRect(subRect, 44f * dp, 44f * dp, paint);
        paint.setColor(0xFFF28B9B); canvas.drawRect(bpX - w * 0.15f, bpY - h * 0.15f, bpX - w * 0.07f, bpY - h * 0.07f, paint);
        for (int bIdx = 0; bIdx < 4; bIdx++) {
            float bx = bpX + (bIdx - 1.5f) * 26f * dp + (float) Math.sin(starPhase + bIdx) * 5f * dp, by = bpY + ((bIdx % 2 == 0) ? -12f : 16f) * dp;
            paint.setColor(Color.WHITE); subRect.set(bx - 5f * dp, by - 8f * dp, bx + 5f * dp, by + 8f * dp); canvas.drawOval(subRect, paint);
            paint.setColor(coasterCols[bIdx]); subRect.set(bx - 3.5f * dp, by - 5f * dp, bx + 3.5f * dp, by + 5f * dp); canvas.drawOval(subRect, paint);
        }

        float stX = cx - w * 0.68f, stY = cy + h * 0.56f;
        paint.setColor(0xFF76D7C4); subRect.set(stX - w * 0.15f, stY - 18f * dp, stX + w * 0.15f, stY + 18f * dp); canvas.drawRoundRect(subRect, 20f * dp, 20f * dp, paint);
        paint.setColor(0xFFD38D5F); canvas.drawRect(stX - 14f * dp, stY - 26f * dp, stX + 14f * dp, stY + 26f * dp, paint);
        drawStripedTent(canvas, paint, cx - w * 0.34f, cy + h * 0.68f, 44f * dp, 12, 0xFFE05A5A, 0xFFF4F6F7);

        float tcX = cx - w * 0.45f, tcY = cy + h * 0.20f;
        for (int cup = 0; cup < 8; cup++) {
            double ca = starPhase * 1.5 + cup * (Math.PI / 4.0); float cupX = tcX + (float) Math.cos(ca) * 32f * dp, cupY = tcY + (float) Math.sin(ca) * 32f * dp;
            paint.setColor(coasterCols[cup % coasterCols.length]); canvas.drawCircle(cupX, cupY, 8.5f * dp, paint);
            paint.setColor(Color.WHITE); canvas.drawCircle(cupX, cupY, 4f * dp, paint);
        }
        drawStripedTent(canvas, paint, tcX, tcY, 22f * dp, 10, 0xFFF39C12, 0xFF85C1E9);

        float psX = cx + w * 0.72f, psY = cy + h * 0.66f;
        for (int ship = -1; ship <= 1; ship += 2) {
            float sy = psY + ship * 22f * dp, swing = (float) Math.sin(starPhase * 2.2f + ship) * 10f * dp;
            paint.setColor(0xFF8D6E63); subRect.set(psX - 28f * dp + swing, sy - 9f * dp, psX + 28f * dp + swing, sy + 9f * dp); canvas.drawOval(subRect, paint);
            paint.setColor(0xFFD7CCC8); canvas.drawRect(psX - 16f * dp + swing, sy - 5f * dp, psX + 16f * dp + swing, sy + 5f * dp, paint);
        }
        paint.setColor(0xFF6D4C41); canvas.drawRect(psX - 4f * dp, psY - 38f * dp, psX + 4f * dp, psY + 38f * dp, paint);

        float[][] parkTrees = { { cx - w * 0.44f, cy - h * 0.34f, 32f * dp }, { cx - w * 0.62f, cy - h * 0.04f, 26f * dp }, { cx + w * 0.20f, cy - h * 0.42f, 28f * dp }, { cx + w * 0.44f, cy - h * 0.20f, 26f * dp }, { cx + w * 0.86f, cy - h * 0.38f, 28f * dp }, { cx + w * 0.84f, cy + h * 0.30f, 26f * dp }, { cx - w * 0.04f, cy + h * 0.70f, 28f * dp }, { cx + w * 0.46f, cy + h * 0.68f, 26f * dp } };
        for (int i = 0; i < parkTrees.length; i++) {
            float ptx = parkTrees[i][0], pty = parkTrees[i][1], ptr = parkTrees[i][2];
            paint.setColor(0x33000000); canvas.drawCircle(ptx + 5f * dp, pty + 6f * dp, ptr, paint);
            paint.setColor((i % 2 == 0) ? 0xFF6AB04C : 0xFF78E08F); canvas.drawCircle(ptx, pty, ptr, paint);
            strokePaint.setColor(0xFF44BD32); strokePaint.setStrokeWidth(2.5f * dp); canvas.drawCircle(ptx, pty, ptr * 0.68f, strokePaint); canvas.drawCircle(ptx, pty, ptr * 0.36f, strokePaint);
        }
        canvas.restore();
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFFC5E1A5); strokePaint.setStrokeWidth(3f * dp);
        subRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(subRect, 28f * dp, 28f * dp, strokePaint);
    }

    private void drawConicalRoof25D(Canvas canvas, Paint paint, float cx, float cy, float radius, int midCol, int lightCol, int darkCol) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x33000000); canvas.drawCircle(cx + 6f * dp, cy + 7f * dp, radius, paint);
        subRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
        paint.setColor(midCol); canvas.drawCircle(cx, cy, radius, paint);
        paint.setColor(lightCol); canvas.drawArc(subRect, 180f, 135f, true, paint);
        paint.setColor(darkCol); canvas.drawArc(subRect, 0f, 120f, true, paint);
        paint.setColor(0xFFFCE4EC); canvas.drawCircle(cx, cy, 3f * dp, paint);
    }

    private void drawStripedTent(Canvas canvas, Paint paint, float cx, float cy, float radius, int wedges, int col1, int col2) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x33000000); canvas.drawCircle(cx + 6f * dp, cy + 7f * dp, radius, paint);
        subRect.set(cx - radius, cy - radius, cx + radius, cy + radius); float sweep = 360f / wedges;
        for (int i = 0; i < wedges; i++) { paint.setColor((i % 2 == 0) ? col1 : col2); canvas.drawArc(subRect, i * sweep, sweep + 0.5f, true, paint); }
        paint.setColor(Color.WHITE); canvas.drawCircle(cx, cy, radius * 0.14f, paint);
    }

    // ==================== LANDMARK 7: INTERNATIONAL CRICKET STADIUM ====================
    private void drawDetailedCricketStadium25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        int plazaBaseCol = isSunnyDay ? 0xFFD6D3CD : (isMoonlightMode ? 0xFF1E293B : 0xFF0F172A);
        int plazaTileCol = isSunnyDay ? 0xFFE5E2DC : (isMoonlightMode ? 0xFF283548 : 0xFF182232);
        int plazaJointCol = isSunnyDay ? 0xFFB8B4AC : 0xFF334155;
        int turfDarkCol = isSunnyDay ? 0xFF3B6E28 : (isMoonlightMode ? 0xFF193E1E : 0xFF112E15);
        int turfLightCol = isSunnyDay ? 0xFF4C8535 : (isMoonlightMode ? 0xFF214E27 : 0xFF173B1C);

        paint.setStyle(Paint.Style.FILL); paint.setColor(0x44000000); subRect.set(cx - w + 10f * dp, cy - h + 12f * dp, cx + w + 10f * dp, cy + h + 12f * dp); canvas.drawRoundRect(subRect, 28f * dp, 28f * dp, paint);
        tempRect.set(cx - w, cy - h, cx + w, cy + h); paint.setColor(plazaBaseCol); canvas.drawRoundRect(tempRect, 28f * dp, 28f * dp, paint);
        canvas.save(); tempPath.reset(); tempPath.addRoundRect(tempRect, 28f * dp, 28f * dp, Path.Direction.CW); canvas.clipPath(tempPath);

        paint.setColor(plazaTileCol); subRect.set(cx - w * 0.96f, cy - h * 0.96f, cx + w * 0.96f, cy + h * 0.96f); canvas.drawOval(subRect, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(plazaJointCol); strokePaint.setStrokeWidth(1.4f * dp);
        for (int i = 0; i < 24; i++) { double ang = i * (Math.PI * 2.0 / 24.0); float cosA = (float) Math.cos(ang), sinA = (float) Math.sin(ang); canvas.drawLine(cx + cosA * w * 0.78f, cy + sinA * h * 0.82f, cx + cosA * w * 1.05f, cy + sinA * h * 1.05f, strokePaint); }

        for (int side = -1; side <= 1; side += 2) {
            canvas.save(); canvas.translate(cx + side * w * 0.62f, cy - h * 0.88f); canvas.rotate(side * 24f);
            paint.setStyle(Paint.Style.FILL); paint.setColor(isSunnyDay ? 0xFFC7C3BA : 0xFF334155); subRect.set(-w * 0.28f, -14f * dp, w * 0.28f, 14f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
            strokePaint.setColor(0xFF64748B); strokePaint.setStrokeWidth(1.2f * dp); for (float sx = -w * 0.24f; sx <= w * 0.24f; sx += 12f * dp) canvas.drawLine(sx, -13f * dp, sx, 13f * dp, strokePaint); canvas.restore();
        }
        RectF glassCanopy = new RectF(cx - w * 0.09f, cy - h * 0.99f, cx + w * 0.09f, cy - h * 0.82f);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x38000000); canvas.drawRect(glassCanopy.left + 4f * dp, glassCanopy.top + 4f * dp, glassCanopy.right + 4f * dp, glassCanopy.bottom + 4f * dp, paint);
        paint.setColor(0xFF2E7D32); canvas.drawRect(glassCanopy, paint); paint.setColor(0xFF4CAF50); canvas.drawRect(glassCanopy.left + 2.5f * dp, glassCanopy.top + 2.5f * dp, glassCanopy.right - 2.5f * dp, glassCanopy.bottom - 2.5f * dp, paint);
        strokePaint.setColor(0xFFA5D6A7); strokePaint.setStrokeWidth(1.1f * dp);
        for (float gx = glassCanopy.left + 6f * dp; gx < glassCanopy.right; gx += 6f * dp) canvas.drawLine(gx, glassCanopy.top, gx, glassCanopy.bottom, strokePaint);
        for (float gy = glassCanopy.top + 6f * dp; gy < glassCanopy.bottom; gy += 6f * dp) canvas.drawLine(glassCanopy.left, gy, glassCanopy.right, gy, strokePaint);

        float[][] plazaTrees = { { -0.22f, -0.92f }, { -0.34f, -0.88f }, { 0.22f, -0.92f }, { 0.35f, -0.87f }, { -0.86f, -0.52f }, { 0.86f, -0.52f }, { -0.86f, 0.54f }, { 0.86f, 0.54f }, { -0.28f, 0.91f }, { 0.28f, 0.91f } };
        paint.setStyle(Paint.Style.FILL);
        for (float[] pt : plazaTrees) { float tx = cx + pt[0] * w, ty = cy + pt[1] * h; paint.setColor(0x38000000); canvas.drawCircle(tx + 4f * dp, ty + 5f * dp, 9f * dp, paint); paint.setColor(0xFF2E5A27); canvas.drawCircle(tx, ty, 8.5f * dp, paint); paint.setColor(0xFF558B2F); canvas.drawCircle(tx - 2f * dp, ty - 2f * dp, 5.5f * dp, paint); }

        int[] fanShirtCols = { 0xFFEF4444, 0xFF3B82F6, 0xFFFACC15, 0xFF10B981, Color.WHITE };
        for (int f = 0; f < 28; f++) {
            double baseAng = f * (Math.PI * 2.0 / 28.0); float walkShift = (float) Math.sin(starPhase * 1.8f + f * 0.7f) * 0.025f, rDist = 0.89f + (f % 3) * 0.028f + walkShift;
            float fx = cx + (float) Math.cos(baseAng + walkShift * 0.4f) * (w * rDist), fy = cy + (float) Math.sin(baseAng + walkShift * 0.4f) * (h * rDist);
            paint.setColor(0x44000000); canvas.drawCircle(fx + 1.5f * dp, fy + 2f * dp, 2.6f * dp, paint); paint.setColor(fanShirtCols[f % fanShirtCols.length]); canvas.drawCircle(fx, fy, 2.5f * dp, paint);
        }

        // Stadium Dimensions, Seating Bowl & Live Crowd Mexican Wave
        float roofOuterRX = w * 0.85f, roofOuterRY = h * 0.90f, roofRimRX = w * 0.81f, roofRimRY = h * 0.86f, roofInnerRX = w * 0.36f, roofInnerRY = h * 0.42f, fieldRX = w * 0.25f, fieldRY = h * 0.31f;
        paint.setColor(0x55000000); subRect.set(cx - roofOuterRX + 14f * dp, cy - roofOuterRY + 16f * dp, cx + roofOuterRX + 14f * dp, cy + roofOuterRY + 16f * dp); canvas.drawOval(subRect, paint);
        paint.setColor(0xFF1E293B); subRect.set(cx - roofInnerRX * 1.18f, cy - roofInnerRY * 1.18f, cx + roofInnerRX * 1.18f, cy + roofInnerRY * 1.18f); canvas.drawOval(subRect, paint);

        int bowlSectors = 60; float sectorSweep = 360f / bowlSectors, waveCenterAng = (starPhase * 85f) % 360f;
        RectF upperTierRect = new RectF(cx - roofInnerRX * 1.12f, cy - roofInnerRY * 1.12f, cx + roofInnerRX * 1.12f, cy + roofInnerRY * 1.12f);
        RectF vipRingRect   = new RectF(cx - roofInnerRX * 0.95f, cy - roofInnerRY * 0.95f, cx + roofInnerRX * 0.95f, cy + roofInnerRY * 0.95f);
        RectF lowerTierRect = new RectF(cx - roofInnerRX * 0.90f, cy - roofInnerRY * 0.90f, cx + roofInnerRX * 0.90f, cy + roofInnerRY * 0.90f);
        for (int s = 0; s < bowlSectors; s++) {
            float startAng = s * sectorSweep; boolean inWave = Math.abs(((startAng - waveCenterAng + 540f) % 360f) - 180f) < 24f;
            paint.setColor(inWave ? 0xFFFEF08A : ((s % 2 == 0) ? 0xFFD99B26 : 0xFFC4881B)); canvas.drawArc(upperTierRect, startAng, sectorSweep - 0.9f, true, paint);
            paint.setColor(0xFF334155); canvas.drawArc(vipRingRect, startAng, sectorSweep, true, paint);
            paint.setColor(inWave ? 0xFFFDE047 : ((s % 2 == 0) ? 0xFFEAB308 : 0xFFCA8A04)); canvas.drawArc(lowerTierRect, startAng, sectorSweep - 0.9f, true, paint);
        }
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0x441E293B); strokePaint.setStrokeWidth(1.0f * dp);
        for (float rF = 0.74f; rF <= 1.08f; rF += 0.045f) { if (Math.abs(rF - 0.92f) < 0.03f) continue; subRect.set(cx - roofInnerRX * rF, cy - roofInnerRY * rF, cx + roofInnerRX * rF, cy + roofInnerRY * rF); canvas.drawOval(subRect, strokePaint); }

        float[] vomAngles = { 40f, 140f, 220f, 320f }; paint.setStyle(Paint.Style.FILL);
        for (float vAng : vomAngles) {
            canvas.save(); canvas.translate(cx, cy); canvas.rotate(vAng);
            paint.setColor(0xFF0F172A); canvas.drawRect(roofInnerRX * 0.76f, -5.5f * dp, roofInnerRX * 0.92f, 5.5f * dp, paint);
            paint.setColor(0xFF94A3B8); canvas.drawRect(roofInnerRX * 0.75f, -6.5f * dp, roofInnerRX * 0.78f, 6.5f * dp, paint); canvas.restore();
        }
        int[] crowdCols = { 0xFFEF4444, 0xFF38BDF8, Color.WHITE, 0xFF22C55E, 0xFFF97316 };
        for (int c = 0; c < 96; c++) {
            double cAng = (c * 137.5) * (Math.PI / 180.0); float band = 0.74f + (c % 7) * 0.048f, px = cx + (float) Math.cos(cAng) * (roofInnerRX * band), py = cy + (float) Math.sin(cAng) * (roofInnerRY * band);
            paint.setColor(crowdCols[c % crowdCols.length]); canvas.drawCircle(px, py, 1.5f * dp, paint);
            if ((float) Math.sin(starPhase * 7.5f + c * 1.9f) > 0.92f) { paint.setColor(0x88FFFFFF); canvas.drawCircle(px, py, 4.5f * dp, paint); paint.setColor(Color.WHITE); canvas.drawCircle(px, py, 2.0f * dp, paint); }
        }

        // Cricket Outfield, Mowed Stripes, LED Boundary & 22-Yard Clay Pitch
        paint.setColor(0xFF334155); subRect.set(cx - fieldRX - 8f * dp, cy - fieldRY - 8f * dp, cx + fieldRX + 8f * dp, cy + fieldRY + 8f * dp); canvas.drawOval(subRect, paint);
        RectF fieldOval = new RectF(cx - fieldRX, cy - fieldRY, cx + fieldRX, cy + fieldRY); paint.setColor(turfDarkCol); canvas.drawOval(fieldOval, paint);
        canvas.save(); tempPath.reset(); tempPath.addOval(fieldOval, Path.Direction.CW); canvas.clipPath(tempPath);
        float stripeH = (fieldRY * 2f) / 18f; paint.setColor(turfLightCol);
        for (int i = 0; i < 18; i += 2) canvas.drawRect(cx - fieldRX, (cy - fieldRY) + i * stripeH, cx + fieldRX, (cy - fieldRY) + (i + 1) * stripeH, paint);
        float vStripeW = (fieldRX * 2f) / 12f; paint.setColor(0x14FFFFFF);
        for (int j = 0; j < 12; j += 2) canvas.drawRect((cx - fieldRX) + j * vStripeW, cy - fieldRY, (cx - fieldRX) + (j + 1) * vStripeW, cy + fieldRY, paint);
        canvas.restore();

        float boundRX = fieldRX * 0.90f, boundRY = fieldRY * 0.90f;
        int[] ledSponsorCols = { 0xFFEF4444, 0xFF38BDF8, 0xFFFACC15, 0xFF22C55E, 0xFFA855F7 };
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeWidth(3.2f * dp); int ledShift = (int) (starPhase * 2.5f);
        subRect.set(cx - boundRX - 3.5f * dp, cy - boundRY - 3.5f * dp, cx + boundRX + 3.5f * dp, cy + boundRY + 3.5f * dp);
        for (int b = 0; b < 36; b++) { strokePaint.setColor(ledSponsorCols[(b + ledShift) % ledSponsorCols.length]); canvas.drawArc(subRect, b * 10f + 1f, 8f, false, strokePaint); }
        strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(1.6f * dp); subRect.set(cx - boundRX, cy - boundRY, cx + boundRX, cy + boundRY); canvas.drawOval(subRect, strokePaint);

        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFF8FAFC);
        subRect.set(cx - 16f * dp, cy - boundRY - 6f * dp, cx + 16f * dp, cy - boundRY - 2f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);
        subRect.set(cx - 16f * dp, cy + boundRY + 2f * dp, cx + 16f * dp, cy + boundRY + 6f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);
        paint.setColor(Color.WHITE); canvas.drawRect(cx + boundRX + 1.5f * dp, cy - 28f * dp, cx + boundRX + 4.5f * dp, cy - 8f * dp, paint); canvas.drawRect(cx + boundRX + 1.5f * dp, cy + 16f * dp, cx + boundRX + 4.5f * dp, cy + 36f * dp, paint);
        paint.setColor(0xFFE2E8F0); canvas.drawRect(cx + fieldRX * 0.88f, cy + 2f * dp, cx + roofInnerRX * 1.05f, cy + 14f * dp, paint);

        strokePaint.setColor(0xEEFFFFFF); strokePaint.setStrokeWidth(1.5f * dp); strokePaint.setPathEffect(kartDash);
        subRect.set(cx - fieldRX * 0.56f, cy - fieldRY * 0.56f, cx + fieldRX * 0.56f, cy + fieldRY * 0.56f); canvas.drawOval(subRect, strokePaint); strokePaint.setPathEffect(null);

        float pitchHalfW = 7.5f * dp, pitchHalfH = 34f * dp;
        paint.setColor(isSunnyDay ? 0xFF88A85D : 0xFF3B5230);
        subRect.set(cx - 21f * dp, cy - pitchHalfH * 0.92f, cx - 10f * dp, cy + pitchHalfH * 0.92f); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        subRect.set(cx + 10f * dp, cy - pitchHalfH * 0.92f, cx + 21f * dp, cy + pitchHalfH * 0.92f); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        paint.setColor(isSunnyDay ? 0xFFE2C799 : 0xFF9C8663); subRect.set(cx - pitchHalfW, cy - pitchHalfH, cx + pitchHalfW, cy + pitchHalfH); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        paint.setColor(isSunnyDay ? 0xFFCCA974 : 0xFF7D694B);
        subRect.set(cx - 4.5f * dp, cy - pitchHalfH * 0.65f, cx + 4.5f * dp, cy - pitchHalfH * 0.30f); canvas.drawOval(subRect, paint);
        subRect.set(cx - 4.5f * dp, cy + pitchHalfH * 0.30f, cx + 4.5f * dp, cy + pitchHalfH * 0.65f); canvas.drawOval(subRect, paint);

        strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(1.2f * dp);
        float northStumpY = cy - pitchHalfH + 5f * dp, southStumpY = cy + pitchHalfH - 5f * dp, northPopY = northStumpY + 4.5f * dp, southPopY = southStumpY - 4.5f * dp;
        canvas.drawLine(cx - pitchHalfW, northStumpY, cx + pitchHalfW, northStumpY, strokePaint); canvas.drawLine(cx - pitchHalfW, northPopY, cx + pitchHalfW, northPopY, strokePaint);
        canvas.drawLine(cx - 5.5f * dp, northStumpY - 3f * dp, cx - 5.5f * dp, northPopY, strokePaint); canvas.drawLine(cx + 5.5f * dp, northStumpY - 3f * dp, cx + 5.5f * dp, northPopY, strokePaint);
        canvas.drawLine(cx - pitchHalfW, southStumpY, cx + pitchHalfW, southStumpY, strokePaint); canvas.drawLine(cx - pitchHalfW, southPopY, cx + pitchHalfW, southPopY, strokePaint);
        canvas.drawLine(cx - 5.5f * dp, southPopY, cx - 5.5f * dp, southStumpY + 3f * dp, strokePaint); canvas.drawLine(cx + 5.5f * dp, southPopY, cx + 5.5f * dp, southStumpY + 3f * dp, strokePaint);
        paint.setColor(0xFFFACC15); for (int st = -1; st <= 1; st++) { canvas.drawCircle(cx + st * 2.0f * dp, northStumpY, 1.1f * dp, paint); canvas.drawCircle(cx + st * 2.0f * dp, southStumpY, 1.1f * dp, paint); }

        // Live Animated Cricket Match
        float matchCycle = (starPhase * 0.22f) % 1.0f; int shotIndex = ((int) (starPhase * 0.22f)) % 4;
        float targetShotAng = (shotIndex == 0) ? -0.55f : (shotIndex == 1 ? 0.72f : (shotIndex == 2 ? 2.35f : -2.15f));
        float bowlerX = cx - 3.0f * dp, bowlerY, ballX, ballY, hitProgress = 0f; boolean ballHit = false;
        if (matchCycle < 0.35f) { float runP = matchCycle / 0.35f; bowlerY = (northStumpY - 22f * dp) + runP * 24f * dp; ballX = bowlerX + 1.5f * dp; ballY = bowlerY; }
        else if (matchCycle < 0.52f) { float bowlP = (matchCycle - 0.35f) / 0.17f; bowlerY = northPopY + 2f * dp; ballX = cx + (1f - bowlP) * (-1.5f * dp); ballY = northPopY + bowlP * (southPopY - northPopY); }
        else { ballHit = true; hitProgress = (matchCycle - 0.52f) / 0.48f; bowlerY = northPopY + 1f * dp; float easeOut = 1f - (1f - hitProgress) * (1f - hitProgress); ballX = cx + easeOut * (float) Math.cos(targetShotAng) * (boundRX * 0.98f); ballY = southPopY + easeOut * ((float) Math.sin(targetShotAng) * (boundRY * 0.98f) - (southPopY - cy)); }

        float runSwap = ballHit ? (float) Math.sin(hitProgress * Math.PI * 2.0) * 0.5f + 0.5f : 0f;
        float[][] fielderCoords = { { 0.00f, 0.52f }, { -0.10f, 0.48f }, { -0.42f, 0.18f }, { -0.44f, -0.16f }, { -0.26f, -0.48f }, { 0.28f, -0.48f }, { 0.44f, 0.14f }, { 0.52f, 0.68f }, { -0.68f, -0.56f }, { 0.66f, -0.58f } };
        for (int fIdx = 0; fIdx < fielderCoords.length; fIdx++) {
            float fx = cx + fielderCoords[fIdx][0] * fieldRX, fy = cy + fielderCoords[fIdx][1] * fieldRY;
            if (ballHit && fIdx == (6 + shotIndex)) { fx += (ballX - fx) * hitProgress * 0.65f; fy += (ballY - fy) * hitProgress * 0.65f; }
            drawCricketPlayerDot(canvas, paint, fx, fy, 0xFF1D4ED8, 0xFF38BDF8, false, 0f);
        }
        drawCricketPlayerDot(canvas, paint, bowlerX, bowlerY, 0xFF1D4ED8, 0xFF38BDF8, false, 0f);
        drawCricketPlayerDot(canvas, paint, cx, northStumpY - 5.5f * dp, Color.WHITE, 0xFF0F172A, false, 0f);
        drawCricketPlayerDot(canvas, paint, cx + 26f * dp, southPopY, Color.WHITE, 0xFF0F172A, false, 0f);
        drawCricketPlayerDot(canvas, paint, cx + 2.2f * dp, southPopY - runSwap * (southPopY - northPopY), 0xFFFACC15, Color.WHITE, true, (ballHit && hitProgress < 0.25f) ? -65f : 25f);
        drawCricketPlayerDot(canvas, paint, cx + 4.5f * dp, northPopY + runSwap * (southPopY - northPopY), 0xFFFACC15, Color.WHITE, true, 15f);

        if (ballHit) {
            strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(Color.argb((int) ((1f - hitProgress) * 180f), 255, 255, 255)); strokePaint.setStrokeWidth(1.6f * dp); canvas.drawLine(cx, southPopY, ballX, ballY, strokePaint);
            if (hitProgress > 0.78f) { float ringP = (hitProgress - 0.78f) / 0.22f; strokePaint.setColor(Color.argb(Math.max(0, (int) ((1f - ringP) * 240f)), 250, 204, 21)); strokePaint.setStrokeWidth(2.4f * dp); canvas.drawCircle(ballX, ballY, (3f + ringP * 16f) * dp, strokePaint); }
        }
        paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE); canvas.drawCircle(ballX, ballY, 2.1f * dp, paint); paint.setColor(0xFFEF4444); canvas.drawCircle(ballX, ballY, 1.4f * dp, paint);

        // Crescent Roof Shadow & 60-Pleat Origami Tensile Roof + Floodlight Beams
        canvas.save(); tempPath.reset(); subRect.set(cx - roofInnerRX * 1.12f, cy - roofInnerRY * 1.12f, cx + roofInnerRX * 1.12f, cy + roofInnerRY * 1.12f); tempPath.addOval(subRect, Path.Direction.CW); canvas.clipPath(tempPath);
        tempPath.reset(); subRect.set(cx - roofInnerRX * 1.15f, cy - roofInnerRY * 1.15f, cx + roofInnerRX * 1.15f, cy + roofInnerRY * 1.15f); tempPath.addOval(subRect, Path.Direction.CW);
        subRect.set(cx - fieldRX * 1.15f, cy - fieldRY * 0.88f, cx + fieldRX * 0.66f, cy + fieldRY * 1.06f); tempPath.addOval(subRect, Path.Direction.CCW);
        tempPath.setFillType(Path.FillType.EVEN_ODD); paint.setColor(isSunnyDay ? 0x54000000 : 0x38000000); canvas.drawPath(tempPath, paint); tempPath.setFillType(Path.FillType.WINDING); canvas.restore();

        paint.setColor(0xFF334155); subRect.set(cx - roofOuterRX, cy - roofOuterRY, cx + roofOuterRX, cy + roofOuterRY); canvas.drawOval(subRect, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeWidth(5.5f * dp);
        subRect.set(cx - (roofOuterRX + roofRimRX) * 0.5f, cy - (roofOuterRY + roofRimRY) * 0.5f, cx + (roofOuterRX + roofRimRX) * 0.5f, cy + (roofOuterRY + roofRimRY) * 0.5f);
        for (int s = 0; s < 60; s++) { strokePaint.setColor((s % 2 == 0) ? 0xFF1E293B : 0xFF475569); canvas.drawArc(subRect, s * 6f + 0.4f, 5.2f, false, strokePaint); }

        double dTheta = (Math.PI * 2.0) / 60.0;
        for (int i = 0; i < 60; i++) {
            double a1 = i * dTheta, aMid = (i + 0.5) * dTheta, a2 = (i + 1.0) * dTheta;
            float ox1 = cx + (float) Math.cos(a1) * roofRimRX, oy1 = cy + (float) Math.sin(a1) * roofRimRY, oxM = cx + (float) Math.cos(aMid) * roofRimRX, oyM = cy + (float) Math.sin(aMid) * roofRimRY, ox2 = cx + (float) Math.cos(a2) * roofRimRX, oy2 = cy + (float) Math.sin(a2) * roofRimRY;
            float ix1 = cx + (float) Math.cos(a1) * roofInnerRX, iy1 = cy + (float) Math.sin(a1) * roofInnerRY, ixM = cx + (float) Math.cos(aMid) * (roofInnerRX * 1.02f), iyM = cy + (float) Math.sin(aMid) * (roofInnerRY * 1.02f), ix2 = cx + (float) Math.cos(a2) * roofInnerRX, iy2 = cy + (float) Math.sin(a2) * roofInnerRY;
            float sunDot = (float) Math.cos(a1 - 2.35);
            int litCol = isSunnyDay ? (sunDot > 0 ? 0xFFFBFBF9 : 0xFFF1EFEA) : 0xFFCBD5E1, shadCol = isSunnyDay ? (sunDot > 0 ? 0xFFE4E2DD : 0xFFD5D3CE) : 0xFF94A3B8;
            paint.setStyle(Paint.Style.FILL); paint.setColor(litCol); tempPath.reset(); tempPath.moveTo(ox1, oy1); tempPath.lineTo(oxM, oyM); tempPath.lineTo(ixM, iyM); tempPath.lineTo(ix1, iy1); tempPath.close(); canvas.drawPath(tempPath, paint);
            paint.setColor(shadCol); tempPath.reset(); tempPath.moveTo(oxM, oyM); tempPath.lineTo(ox2, oy2); tempPath.lineTo(ix2, iy2); tempPath.lineTo(ixM, iyM); tempPath.close(); canvas.drawPath(tempPath, paint);
            strokePaint.setColor(isSunnyDay ? 0xFFC7C5C0 : 0xFF64748B); strokePaint.setStrokeWidth(1.1f * dp); canvas.drawLine(ox1, oy1, ix1, iy1, strokePaint);
        }
        float midCableRX = (roofRimRX + roofInnerRX) * 0.48f, midCableRY = (roofRimRY + roofInnerRY) * 0.48f;
        strokePaint.setColor(isSunnyDay ? 0xFF94A3B8 : 0xFF475569); strokePaint.setStrokeWidth(1.6f * dp); subRect.set(cx - midCableRX, cy - midCableRY, cx + midCableRX, cy + midCableRY); canvas.drawOval(subRect, strokePaint);
        strokePaint.setColor(0xFF64748B); strokePaint.setStrokeWidth(2.4f * dp); subRect.set(cx - roofRimRX, cy - roofRimRY, cx + roofRimRX, cy + roofRimRY); canvas.drawOval(subRect, strokePaint);
        strokePaint.setColor(0xFF475569); strokePaint.setStrokeWidth(3.0f * dp); subRect.set(cx - roofInnerRX, cy - roofInnerRY, cx + roofInnerRX, cy + roofInnerRY); canvas.drawOval(subRect, strokePaint);

        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 60; i++) {
            double a = i * dTheta; float cosA = (float) Math.cos(a), sinA = (float) Math.sin(a);
            paint.setColor(0xFF64748B); canvas.drawCircle(cx + cosA * midCableRX, cy + sinA * midCableRY, 2.0f * dp, paint);
            float lx = cx + cosA * roofInnerRX, ly = cy + sinA * roofInnerRY;
            paint.setColor(0xFF1E293B); canvas.drawCircle(lx, ly, 2.2f * dp, paint);
            if (!isSunnyDay || (i % 3 == 0)) { paint.setColor(0xFFFEF08A); canvas.drawCircle(lx, ly, 1.3f * dp, paint); }
        }
        float[] beamAngles = { -2.4f, -0.75f, 0.75f, 2.4f }; int beamAlpha = (isSunnyDay ? 26 : 58) + ((ballHit && hitProgress > 0.75f) ? (int) (Math.sin(starPhase * 16f) * 18f) : 0);
        paint.setColor(Color.argb(Math.max(10, beamAlpha), 240, 249, 255));
        for (float bAng : beamAngles) {
            float srcX = cx + (float) Math.cos(bAng) * roofInnerRX, srcY = cy + (float) Math.sin(bAng) * roofInnerRY, perpX = (float) -Math.sin(bAng) * (36f * dp), perpY = (float) Math.cos(bAng) * (36f * dp);
            tempPath.reset(); tempPath.moveTo(srcX, srcY); tempPath.lineTo(cx + perpX, cy + perpY); tempPath.lineTo(cx - perpX, cy - perpY); tempPath.close(); canvas.drawPath(tempPath, paint);
        }
        canvas.restore();
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF1E293B); strokePaint.setStrokeWidth(3.0f * dp);
        subRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(subRect, 28f * dp, 28f * dp, strokePaint);
    }

    private void drawCricketPlayerDot(Canvas canvas, Paint paint, float x, float y, int jerseyCol, int helmetCol, boolean hasBat, float batAngleDeg) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x55000000); canvas.drawCircle(x + 1.2f * dp, y + 1.5f * dp, 2.8f * dp, paint);
        if (hasBat) { canvas.save(); canvas.translate(x, y); canvas.rotate(batAngleDeg); paint.setColor(0xFFD97706); subRect.set(1.2f * dp, -1.0f * dp, 5.8f * dp, 1.0f * dp); canvas.drawRoundRect(subRect, 0.8f * dp, 0.8f * dp, paint); canvas.restore(); }
        paint.setColor(jerseyCol); canvas.drawCircle(x, y, 2.7f * dp, paint); paint.setColor(helmetCol); canvas.drawCircle(x - 0.4f * dp, y - 0.4f * dp, 1.4f * dp, paint);
    }

    // ==================== LANDMARK 8: INTERNATIONAL FOOTBALL STADIUM ====================
    private void drawDetailedFootballStadium25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        int plazaCol = isSunnyDay ? 0xFF9FA6AD : (isMoonlightMode ? 0xFF1E293B : 0xFF0F172A);
        int plazaInnerCol = isSunnyDay ? 0xFFB5BCC4 : (isMoonlightMode ? 0xFF283548 : 0xFF182232);
        int trackPinkCol = isSunnyDay ? 0xFFC68B8E : 0xFF7D4E52, trackCarpet = isSunnyDay ? 0xFF9E6266 : 0xFF593437;
        int turfDarkCol = isSunnyDay ? 0xFF558B2F : (isMoonlightMode ? 0xFF1B4322 : 0xFF123017);
        int turfLightCol = isSunnyDay ? 0xFF689F38 : (isMoonlightMode ? 0xFF23532B : 0xFF183D1E);

        paint.setStyle(Paint.Style.FILL); paint.setColor(0x44000000); subRect.set(cx - w + 10f * dp, cy - h + 12f * dp, cx + w + 10f * dp, cy + h + 12f * dp); canvas.drawRoundRect(subRect, 28f * dp, 28f * dp, paint);
        tempRect.set(cx - w, cy - h, cx + w, cy + h); paint.setColor(plazaCol); canvas.drawRoundRect(tempRect, 28f * dp, 28f * dp, paint);
        canvas.save(); tempPath.reset(); tempPath.addRoundRect(tempRect, 28f * dp, 28f * dp, Path.Direction.CW); canvas.clipPath(tempPath);

        paint.setColor(plazaInnerCol); subRect.set(cx - w * 0.96f, cy - h * 0.94f, cx + w * 0.96f, cy + h * 0.94f); canvas.drawRoundRect(subRect, 42f * dp, 42f * dp, paint);
        float[][] cornerTrees = { { -0.86f, -0.82f }, { -0.74f, -0.88f }, { 0.86f, -0.82f }, { 0.74f, -0.88f }, { -0.86f, 0.82f }, { -0.74f, 0.88f }, { 0.86f, 0.82f }, { 0.74f, 0.88f } };
        for (float[] ct : cornerTrees) { float tx = cx + ct[0] * w, ty = cy + ct[1] * h; paint.setColor(0x38000000); canvas.drawCircle(tx + 3.5f * dp, ty + 4.5f * dp, 10f * dp, paint); paint.setColor(0xFF2E5A27); canvas.drawCircle(tx, ty, 9.5f * dp, paint); paint.setColor(0xFF558B2F); canvas.drawCircle(tx - 2f * dp, ty - 2f * dp, 6f * dp, paint); }

        // Tri-Color Outer Shell (White / Blue / Red)
        float stdW = w * 0.92f, stdH = h * 0.82f, stdCorner = stdH * 0.58f;
        RectF outerShellRect = new RectF(cx - stdW, cy - stdH, cx + stdW, cy + stdH);
        paint.setColor(0x58000000); subRect.set(outerShellRect.left + 14f * dp, outerShellRect.top + 16f * dp, outerShellRect.right + 14f * dp, outerShellRect.bottom + 16f * dp); canvas.drawRoundRect(subRect, stdCorner, stdCorner, paint);

        canvas.save(); tempPath.reset(); tempPath.addRoundRect(outerShellRect, stdCorner, stdCorner, Path.Direction.CW); canvas.clipPath(tempPath);
        paint.setColor(isSunnyDay ? 0xFFF1F5F9 : 0xFFCBD5E1); canvas.drawRect(cx - stdW, cy - stdH, cx + stdW, cy - stdH * 0.34f, paint);
        paint.setColor(isSunnyDay ? 0xFF0088DD : 0xFF0284C7); canvas.drawRect(cx - stdW, cy - stdH * 0.34f, cx + stdW, cy + stdH * 0.34f, paint);
        paint.setColor(isSunnyDay ? 0xFFDC2626 : 0xFFB91C1C); canvas.drawRect(cx - stdW, cy + stdH * 0.34f, cx + stdW, cy + stdH, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0x22000000); strokePaint.setStrokeWidth(1.2f * dp);
        for (int i = 0; i < 36; i++) { double ang = i * (Math.PI * 2.0 / 36.0); canvas.drawLine(cx + (float) Math.cos(ang) * (stdW * 0.65f), cy + (float) Math.sin(ang) * (stdH * 0.65f), cx + (float) Math.cos(ang) * (stdW * 1.05f), cy + (float) Math.sin(ang) * (stdH * 1.05f), strokePaint); }
        canvas.restore();
        strokePaint.setColor(0xFF475569); strokePaint.setStrokeWidth(2.6f * dp); canvas.drawRoundRect(outerShellRect, stdCorner, stdCorner, strokePaint);

        // 6-Tier Spectator Bowl, Crowd, Flags & Camera Flashes
        float bowlW = stdW * 0.86f, bowlH = stdH * 0.83f, bowlCorner = bowlH * 0.56f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF262936); subRect.set(cx - bowlW, cy - bowlH, cx + bowlW, cy + bowlH); canvas.drawRoundRect(subRect, bowlCorner, bowlCorner, paint);
        for (int tier = 0; tier < 6; tier++) {
            float tF = 1.0f - tier * 0.052f, tw = bowlW * tF, th = bowlH * tF, tc = bowlCorner * tF;
            strokePaint.setColor((tier % 2 == 0) ? 0xFF94A3B8 : 0xFF64748B); strokePaint.setStrokeWidth(3.2f * dp); subRect.set(cx - tw, cy - th, cx + tw, cy + th); canvas.drawRoundRect(subRect, tc, tc, strokePaint);
            strokePaint.setColor(0x331E293B); strokePaint.setStrokeWidth(1.4f * dp); subRect.set(cx - tw + 2f * dp, cy - th + 2f * dp, cx + tw - 2f * dp, cy + th - 2f * dp); canvas.drawRoundRect(subRect, tc, tc, strokePaint);
        }
        strokePaint.setColor(0x88CBD5E1); strokePaint.setStrokeWidth(2.2f * dp);
        for (int a = 0; a < 28; a++) { if (a % 7 == 0) continue; double ang = a * (Math.PI * 2.0 / 28.0); float cosA = (float) Math.cos(ang), sinA = (float) Math.sin(ang); canvas.drawLine(cx + cosA * (bowlW * 0.68f), cy + sinA * (bowlH * 0.68f), cx + cosA * (bowlW * 0.99f), cy + sinA * (bowlH * 0.99f), strokePaint); }
        strokePaint.setStrokeWidth(2.0f * dp);
        strokePaint.setColor(0xFF38BDF8); canvas.drawLine(cx - bowlW * 0.52f, cy - bowlH * 0.88f, cx + bowlW * 0.52f, cy - bowlH * 0.88f, strokePaint); canvas.drawLine(cx - bowlW * 0.56f, cy - bowlH * 0.78f, cx + bowlW * 0.56f, cy - bowlH * 0.78f, strokePaint);
        strokePaint.setColor(0xFFEF4444); canvas.drawLine(cx - bowlW * 0.52f, cy + bowlH * 0.88f, cx + bowlW * 0.52f, cy + bowlH * 0.88f, strokePaint); canvas.drawLine(cx - bowlW * 0.56f, cy + bowlH * 0.78f, cx + bowlW * 0.56f, cy + bowlH * 0.78f, strokePaint);

        int[] fanColors = { 0xFFEF4444, 0xFF38BDF8, 0xFFFACC15, Color.WHITE, 0xFF22C55E, 0xFFF97316, 0xFFE879F9 };
        paint.setStyle(Paint.Style.FILL);
        for (int tier = 0; tier < 6; tier++) {
            float rScale = 0.98f - tier * 0.052f; int dotsInTier = 76 - tier * 4;
            for (int d = 0; d < dotsInTier; d++) {
                double theta = d * (Math.PI * 2.0 / dotsInTier) + tier * 0.15; float cosT = (float) Math.cos(theta), sinT = (float) Math.sin(theta);
                if ((Math.abs(cosT) < 0.13f && Math.abs(sinT) > 0.90f) || (Math.abs(sinT) < 0.15f && Math.abs(cosT) > 0.90f)) continue;
                float stretch = Math.min(1.02f, (1.0f + 0.14f * (float) Math.pow(Math.sin(2.0 * theta), 2.0)) * 0.92f);
                float fx = cx + cosT * bowlW * rScale * stretch, fy = cy + sinT * bowlH * rScale * stretch, wb = (float) Math.sin(starPhase * 4.5f - theta * 2.0) * 1.2f * dp;
                paint.setColor(fanColors[(d * 3 + tier * 5) % fanColors.length]); canvas.drawCircle(fx, fy + (wb > 0 ? -wb : 0f), 1.8f * dp, paint);
                if ((d + tier * 3) % 11 == 0) { paint.setColor((sinT < 0.15f) ? 0xFF00A8E8 : 0xFFE11D48); float fSw = (float) Math.sin(starPhase * 6.0f + d) * 3.0f * dp; subRect.set(fx - 3.5f * dp + fSw, fy - 2.0f * dp, fx + 3.5f * dp + fSw, fy + 2.0f * dp); canvas.drawRoundRect(subRect, 1f * dp, 1f * dp, paint); }
                if (((d * 7 + tier * 13) % 29 == 0) && Math.sin(starPhase * 8.0f + d) > 0.93) { paint.setColor(0x99FFFFFF); canvas.drawCircle(fx, fy, 4.8f * dp, paint); paint.setColor(Color.WHITE); canvas.drawCircle(fx, fy, 2.0f * dp, paint); }
            }
        }

        // Athletics Track Apron & 4 Cardinal Tunnel Portals
        float trackW = bowlW * 0.68f, trackH = bowlH * 0.66f, trackCorner = trackH * 0.62f;
        RectF trackRect = new RectF(cx - trackW, cy - trackH, cx + trackW, cy + trackH);
        paint.setColor(0xFFCBD5E1); subRect.set(trackRect.left - 5f * dp, trackRect.top - 5f * dp, trackRect.right + 5f * dp, trackRect.bottom + 5f * dp); canvas.drawRoundRect(subRect, trackCorner + 4f * dp, trackCorner + 4f * dp, paint);
        paint.setColor(trackPinkCol); canvas.drawRoundRect(trackRect, trackCorner, trackCorner, paint);
        strokePaint.setColor(0x44FFFFFF); strokePaint.setStrokeWidth(1.1f * dp);
        subRect.set(trackRect.left + 5f * dp, trackRect.top + 5f * dp, trackRect.right - 5f * dp, trackRect.bottom - 5f * dp); canvas.drawRoundRect(subRect, trackCorner - 4f * dp, trackCorner - 4f * dp, strokePaint);
        subRect.set(trackRect.left + 10f * dp, trackRect.top + 10f * dp, trackRect.right - 10f * dp, trackRect.bottom - 10f * dp); canvas.drawRoundRect(subRect, trackCorner - 8f * dp, trackCorner - 8f * dp, strokePaint);

        drawCardinalTunnelPortal(canvas, paint, strokePaint, cx, cy - trackH, bowlH - trackH, 0f, trackCarpet);
        drawCardinalTunnelPortal(canvas, paint, strokePaint, cx, cy + trackH, bowlH - trackH, 180f, trackCarpet);
        drawCardinalTunnelPortal(canvas, paint, strokePaint, cx - trackW, cy, bowlW - trackW, 270f, trackCarpet);
        drawCardinalTunnelPortal(canvas, paint, strokePaint, cx + trackW, cy, bowlW - trackW, 90f, trackCarpet);

        // FIFA Pitch, 14 Mowed Stripes, LED Boards, Markings, Goals & Live 11v11 Match
        float pitchW = trackW * 0.72f, pitchH = trackH * 0.76f; RectF pitchRect = new RectF(cx - pitchW, cy - pitchH, cx + pitchW, cy + pitchH);
        paint.setStyle(Paint.Style.FILL); paint.setColor(turfDarkCol); canvas.drawRect(pitchRect, paint);
        float stripeStep = (pitchW * 2f) / 14f; paint.setColor(turfLightCol);
        for (int s = 0; s < 14; s += 2) canvas.drawRect(pitchRect.left + s * stripeStep, pitchRect.top, pitchRect.left + (s + 1) * stripeStep, pitchRect.bottom, paint);

        int[] ledCols = { 0xFFEF4444, 0xFF38BDF8, 0xFFFACC15, Color.WHITE, 0xFF10B981 }; int ledPhase = (int) (starPhase * 2.2f);
        for (int b = 0; b < 16; b++) {
            float bx = pitchRect.left + b * ((pitchW * 2f) / 16f), bw = (pitchW * 2f) / 16f - 2f * dp;
            paint.setColor(ledCols[(b + ledPhase) % ledCols.length]); canvas.drawRect(bx, pitchRect.top - 4.0f * dp, bx + bw, pitchRect.top - 1.8f * dp, paint); canvas.drawRect(bx, pitchRect.bottom + 1.8f * dp, bx + bw, pitchRect.bottom + 4.0f * dp, paint);
        }

        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFFF1F5F9); strokePaint.setStrokeWidth(1.5f * dp);
        canvas.drawRect(pitchRect, strokePaint); canvas.drawLine(cx, pitchRect.top, cx, pitchRect.bottom, strokePaint);
        canvas.drawCircle(cx, cy, pitchH * 0.28f, strokePaint); paint.setColor(Color.WHITE); canvas.drawCircle(cx, cy, 2.0f * dp, paint);

        float penBoxW = pitchW * 0.28f, penBoxH = pitchH * 0.56f, goalBoxW = pitchW * 0.11f, goalBoxH = pitchH * 0.26f, penSpotOff = pitchW * 0.20f, arcR = pitchH * 0.22f, cArc = 5.5f * dp;
        canvas.drawRect(pitchRect.left, cy - penBoxH, pitchRect.left + penBoxW, cy + penBoxH, strokePaint); canvas.drawRect(pitchRect.left, cy - goalBoxH, pitchRect.left + goalBoxW, cy + goalBoxH, strokePaint);
        canvas.drawCircle(pitchRect.left + penSpotOff, cy, 1.6f * dp, paint); subRect.set(pitchRect.left + penSpotOff - arcR, cy - arcR, pitchRect.left + penSpotOff + arcR, cy + arcR); canvas.drawArc(subRect, -52f, 104f, false, strokePaint);
        canvas.drawRect(pitchRect.right - penBoxW, cy - penBoxH, pitchRect.right, cy + penBoxH, strokePaint); canvas.drawRect(pitchRect.right - goalBoxW, cy - goalBoxH, pitchRect.right, cy + goalBoxH, strokePaint);
        canvas.drawCircle(pitchRect.right - penSpotOff, cy, 1.6f * dp, paint); subRect.set(pitchRect.right - penSpotOff - arcR, cy - arcR, pitchRect.right - penSpotOff + arcR, cy + arcR); canvas.drawArc(subRect, 128f, 104f, false, strokePaint);
        subRect.set(pitchRect.left - cArc, pitchRect.top - cArc, pitchRect.left + cArc, pitchRect.top + cArc); canvas.drawArc(subRect, 0f, 90f, false, strokePaint);
        subRect.set(pitchRect.right - cArc, pitchRect.top - cArc, pitchRect.right + cArc, pitchRect.top + cArc); canvas.drawArc(subRect, 90f, 90f, false, strokePaint);
        subRect.set(pitchRect.right - cArc, pitchRect.bottom - cArc, pitchRect.right + cArc, pitchRect.bottom + cArc); canvas.drawArc(subRect, 180f, 90f, false, strokePaint);
        subRect.set(pitchRect.left - cArc, pitchRect.bottom - cArc, pitchRect.left + cArc, pitchRect.bottom + cArc); canvas.drawArc(subRect, 270f, 90f, false, strokePaint);

        float goalDepth = 7.0f * dp, goalHalfSpan = goalBoxH * 0.58f;
        paint.setColor(0x38000000); canvas.drawRect(pitchRect.left - goalDepth + 2f * dp, cy - goalHalfSpan + 2f * dp, pitchRect.left, cy + goalHalfSpan + 2f * dp, paint); canvas.drawRect(pitchRect.right, cy - goalHalfSpan + 2f * dp, pitchRect.right + goalDepth + 2f * dp, cy + goalHalfSpan + 2f * dp, paint);
        paint.setColor(0x55FFFFFF); canvas.drawRect(pitchRect.left - goalDepth, cy - goalHalfSpan, pitchRect.left, cy + goalHalfSpan, paint); canvas.drawRect(pitchRect.right, cy - goalHalfSpan, pitchRect.right + goalDepth, cy + goalHalfSpan, paint);
        strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(2.0f * dp); canvas.drawRect(pitchRect.left - goalDepth, cy - goalHalfSpan, pitchRect.left, cy + goalHalfSpan, strokePaint); canvas.drawRect(pitchRect.right, cy - goalHalfSpan, pitchRect.right + goalDepth, cy + goalHalfSpan, strokePaint);

        float[][] teamRedRel = { { -0.68f, -0.45f }, { -0.66f, 0.08f }, { -0.64f, 0.52f }, { -0.38f, -0.32f }, { -0.32f, 0.35f }, { -0.18f, -0.05f }, { -0.10f, 0.58f }, { -0.04f, -0.02f }, { 0.14f, 0.02f }, { 0.22f, 0.34f } };
        float[][] teamBlueRel = { { -0.28f, -0.62f }, { -0.14f, -0.25f }, { 0.04f, -0.42f }, { 0.16f, -0.52f }, { 0.24f, -0.12f }, { 0.32f, 0.04f }, { 0.42f, -0.22f }, { 0.38f, 0.42f }, { 0.52f, 0.58f }, { 0.64f, -0.28f } };
        float shiftX = (float) Math.sin(starPhase * 0.9f) * (pitchW * 0.08f), shiftY = (float) Math.cos(starPhase * 1.1f) * (pitchH * 0.08f);
        for (int i = 0; i < teamRedRel.length; i++) drawFootballPlayer25D(canvas, paint, cx + teamRedRel[i][0] * pitchW + shiftX * ((i % 2 == 0) ? 1f : -0.7f), cy + teamRedRel[i][1] * pitchH + shiftY * ((i % 3 == 0) ? 1f : -0.8f), 0xFFDC2626, Color.WHITE);
        for (int i = 0; i < teamBlueRel.length; i++) drawFootballPlayer25D(canvas, paint, cx + teamBlueRel[i][0] * pitchW - shiftX * ((i % 2 == 0) ? 0.9f : -0.6f), cy + teamBlueRel[i][1] * pitchH - shiftY * ((i % 3 == 0) ? 0.8f : -0.9f), 0xFF0284C7, 0xFFFACC15);

        float gkDive = (float) Math.sin(starPhase * 3.2f) * (goalHalfSpan * 0.65f);
        drawFootballPlayer25D(canvas, paint, pitchRect.left + 3.5f * dp, cy + gkDive, 0xFF16A34A, Color.WHITE);
        drawFootballPlayer25D(canvas, paint, pitchRect.right - 3.5f * dp, cy - gkDive, 0xFF9333EA, 0xFFFACC15);
        drawFootballPlayer25D(canvas, paint, cx - pitchW * 0.12f + shiftX * 0.5f, cy + pitchH * 0.62f, 0xFF1E293B, 0xFF94A3B8);
        drawFootballPlayer25D(canvas, paint, pitchRect.left - 14f * dp, cy - pitchH * 0.42f, 0xFF334155, Color.WHITE);
        drawFootballPlayer25D(canvas, paint, pitchRect.right + 16f * dp, cy + pitchH * 0.48f, 0xFF334155, Color.WHITE);

        float[][] ballWaypoints = { { -0.18f, -0.05f }, { -0.04f, -0.02f }, { 0.14f, 0.02f }, { 0.32f, 0.04f }, { 0.22f, 0.34f }, { 0.64f, -0.28f }, { 0.98f, 0.00f }, { 0.00f, 0.00f } };
        float rawStep = (starPhase * 1.15f) % ballWaypoints.length; int wpA = (int) rawStep, wpB = (wpA + 1) % ballWaypoints.length; float frac = rawStep - wpA;
        float bx1 = cx + ballWaypoints[wpA][0] * pitchW, by1 = cy + ballWaypoints[wpA][1] * pitchH, bx2 = cx + ballWaypoints[wpB][0] * pitchW, by2 = cy + ballWaypoints[wpB][1] * pitchH;
        float ballX = bx1 + (bx2 - bx1) * frac, ballY = by1 + (by2 - by1) * frac;
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0x91FFFFFF); strokePaint.setStrokeWidth(1.5f * dp);
        canvas.drawLine(bx1 + (bx2 - bx1) * Math.max(0f, frac - 0.25f), by1 + (by2 - by1) * Math.max(0f, frac - 0.25f), ballX, ballY, strokePaint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x44000000); canvas.drawCircle(ballX + 1.2f * dp, ballY + 1.5f * dp, 2.2f * dp, paint);
        paint.setColor(Color.WHITE); canvas.drawCircle(ballX, ballY, 2.2f * dp, paint);
        if (wpA == 6) { strokePaint.setColor(Color.argb(Math.max(0, (int) ((1f - frac) * 235f)), 250, 204, 21)); strokePaint.setStrokeWidth(2.6f * dp); canvas.drawCircle(pitchRect.right, cy, (4f + frac * 22f) * dp, strokePaint); }

        // East-Side 2.5D Digital Scoreboard ("0 : 0")
        canvas.save(); canvas.translate(cx + bowlW * 0.90f, cy);
        tempPath.reset(); tempPath.moveTo(-10f * dp, -34f * dp); tempPath.lineTo(8f * dp, -42f * dp); tempPath.lineTo(8f * dp, 42f * dp); tempPath.lineTo(-10f * dp, 34f * dp); tempPath.close();
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x55000000); canvas.save(); canvas.translate(4f * dp, 5f * dp); canvas.drawPath(tempPath, paint); canvas.restore();
        paint.setColor(0xFF475569); canvas.drawPath(tempPath, paint); strokePaint.setColor(0xFF94A3B8); strokePaint.setStrokeWidth(1.5f * dp); canvas.drawPath(tempPath, strokePaint);
        paint.setColor(0xFF1E293B); subRect.set(-7f * dp, -30f * dp, 5f * dp, 30f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        int ledGreen = (wpA == 6 && ((int) (starPhase * 10f) % 2 == 0)) ? 0xFFFACC15 : 0xFF84CC16;
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(ledGreen); strokePaint.setStrokeWidth(2.4f * dp);
        subRect.set(-4.2f * dp, -23f * dp, 2.2f * dp, -7f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, strokePaint);
        subRect.set(-4.2f * dp, 7f * dp, 2.2f * dp, 23f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, strokePaint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(ledGreen); canvas.drawCircle(-2.8f * dp, 0f, 1.5f * dp, paint); canvas.drawCircle(1.2f * dp, 0f, 1.5f * dp, paint);
        canvas.restore();

        // 4 Triple-Pod Floodlight Towers & Volumetric Light Cones
        float[][] lightBanks = { { cx - bowlW * 0.34f, cy - bowlH * 0.96f, 1f }, { cx + bowlW * 0.30f, cy - bowlH * 0.96f, 1f }, { cx - bowlW * 0.34f, cy + bowlH * 0.96f, -1f }, { cx + bowlW * 0.30f, cy + bowlH * 0.96f, -1f } };
        int coneAlpha = isSunnyDay ? 42 : 76;
        for (float[] lb : lightBanks) {
            float lx = lb[0], ly = lb[1], dirY = lb[2];
            paint.setStyle(Paint.Style.FILL); paint.setColor(Color.argb(coneAlpha, 224, 242, 254));
            for (int pod = -1; pod <= 1; pod++) {
                float px = lx + pod * 11f * dp;
                tempPath.reset(); tempPath.moveTo(px - 3.5f * dp, ly); tempPath.lineTo(px + 3.5f * dp, ly); tempPath.lineTo(px + (pod * 14f + 28f) * dp, ly + dirY * (bowlH * 0.56f)); tempPath.lineTo(px + (pod * 14f - 22f) * dp, ly + dirY * (bowlH * 0.56f)); tempPath.close(); canvas.drawPath(tempPath, paint);
            }
            paint.setColor(0xFF475569); subRect.set(lx - 18f * dp, ly - 3.5f * dp, lx + 18f * dp, ly + 3.5f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
            for (int pod = -1; pod <= 1; pod++) {
                float px = lx + pod * 11f * dp;
                paint.setColor(0xFF64748B); subRect.set(px - 4.2f * dp, ly - 5.5f * dp, px + 4.2f * dp, ly + 5.5f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
                paint.setColor(0xFF94A3B8); canvas.drawCircle(px, ly - dirY * 1.5f * dp, 3.0f * dp, paint);
                paint.setColor(0xFFF8FAFC); canvas.drawCircle(px, ly + dirY * 2.5f * dp, 2.4f * dp, paint);
            }
        }
        canvas.restore();
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF1E293B); strokePaint.setStrokeWidth(3.0f * dp);
        subRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(subRect, 28f * dp, 28f * dp, strokePaint);
    }

    private void drawCardinalTunnelPortal(Canvas canvas, Paint paint, Paint strokePaint, float portX, float portY, float depth, float rotDeg, int carpetCol) {
        canvas.save(); canvas.translate(portX, portY); canvas.rotate(rotDeg);
        float halfSpan = 22f * dp, tunnelHalfW = 7.5f * dp;
        paint.setStyle(Paint.Style.FILL); paint.setColor(carpetCol); canvas.drawRect(-tunnelHalfW * 1.35f, 0f, tunnelHalfW * 1.35f, 16f * dp, paint);
        paint.setColor(0xFFCBD5E1); canvas.drawRect(-halfSpan, -depth, -tunnelHalfW, 2f * dp, paint); canvas.drawRect(tunnelHalfW, -depth, halfSpan, 2f * dp, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF94A3B8); strokePaint.setStrokeWidth(1.2f * dp);
        for (float sy = -depth + 4f * dp; sy < 0f; sy += 4.2f * dp) { canvas.drawLine(-halfSpan + 1.5f * dp, sy, -tunnelHalfW - 1.5f * dp, sy, strokePaint); canvas.drawLine(tunnelHalfW + 1.5f * dp, sy, halfSpan - 1.5f * dp, sy, strokePaint); }
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFF1F5F9); canvas.drawRect(-tunnelHalfW - 2.2f * dp, -depth * 0.48f, tunnelHalfW + 2.2f * dp, 3f * dp, paint);
        paint.setColor(0xFF1E293B); canvas.drawRect(-tunnelHalfW, -depth * 0.42f, tunnelHalfW, 3f * dp, paint); canvas.restore();
    }

    private void drawFootballPlayer25D(Canvas canvas, Paint paint, float x, float y, int shirtCol, int accentCol) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x55000000); canvas.drawCircle(x + 1.2f * dp, y + 1.5f * dp, 2.7f * dp, paint);
        paint.setColor(shirtCol); canvas.drawCircle(x, y, 2.6f * dp, paint); paint.setColor(accentCol); canvas.drawCircle(x - 0.5f * dp, y - 0.5f * dp, 1.3f * dp, paint);
    }

// ==================== END OF PART 2 OF 3 — PASTE PART 3 DIRECTLY BELOW ====================
// ==================== PART 3 OF 3 — PASTE DIRECTLY BELOW PART 2 ====================

    // ==================== LANDMARK 9: COASTAL NUCLEAR POWER PLANT ====================
    private void drawDetailedNuclearPlant25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        int forestGroundCol = isSunnyDay ? 0xFF3B6928 : (isMoonlightMode ? 0xFF0F291A : 0xFF07180E);
        int compoundGrass   = isSunnyDay ? 0xFF558B2F : (isMoonlightMode ? 0xFF163822 : 0xFF0C2415);
        int concretePadCol  = isSunnyDay ? 0xFFB0B7BC : (isMoonlightMode ? 0xFF334155 : 0xFF1E293B);
        int concreteDarkCol = isSunnyDay ? 0xFF8C959C : (isMoonlightMode ? 0xFF1E293B : 0xFF0F172A);
        int roadCol = isSunnyDay ? 0xFF374151 : 0xFF182232, bldgWallCol = isSunnyDay ? 0xFF64748B : 0xFF1E293B, bldgRoofCol = isSunnyDay ? 0xFFCBD5E1 : 0xFF475569;
        int seaDeepCol = isSunnyDay ? 0xFF0D5C75 : 0xFF082F49, seaMidCol = isSunnyDay ? 0xFF157A96 : 0xFF0369A1, pipeBlueCol = 0xFF0284C7, pipeHighlight = 0xFF38BDF8;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x55000000); subRect.set(cx - w + 10f * dp, cy - h + 12f * dp, cx + w + 10f * dp, cy + h + 12f * dp); canvas.drawRoundRect(subRect, 26f * dp, 26f * dp, paint);
        tempRect.set(cx - w, cy - h, cx + w, cy + h); paint.setColor(forestGroundCol); canvas.drawRoundRect(tempRect, 26f * dp, 26f * dp, paint);
        canvas.save(); tempPath.reset(); tempPath.addRoundRect(tempRect, 26f * dp, 26f * dp, Path.Direction.CW); canvas.clipPath(tempPath);

        // Eastern Coastal Sea & Ripples
        tempPath.reset(); tempPath.moveTo(cx + w * 0.72f, cy - h); tempPath.cubicTo(cx + w * 0.86f, cy - h * 0.45f, cx + w * 0.82f, cy + h * 0.25f, cx + w * 0.90f, cy + h); tempPath.lineTo(cx + w, cy + h); tempPath.lineTo(cx + w, cy - h); tempPath.close();
        paint.setColor(seaDeepCol); canvas.drawPath(tempPath, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setColor(seaMidCol); strokePaint.setStrokeWidth(14f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0x88BAE6FD); strokePaint.setStrokeWidth(2.2f * dp);
        for (int wLine = -6; wLine <= 6; wLine++) { float wy = cy + wLine * (h * 0.14f), wx = cx + w * 0.88f + (float) Math.sin(starPhase * 2.4f + wLine) * 4f * dp; canvas.drawLine(wx, wy - 12f * dp, wx + 6f * dp, wy + 12f * dp, strokePaint); }

        RectF compoundRect = new RectF(cx - w * 0.88f, cy - h * 0.88f, cx + w * 0.82f, cy + h * 0.88f);
        paint.setStyle(Paint.Style.FILL); paint.setColor(compoundGrass); canvas.drawRoundRect(compoundRect, 8f * dp, 8f * dp, paint);

        // Internal Asphalt Road Grid & Crosswalks
        float rLeft = cx - w * 0.82f, rMidL = cx - w * 0.28f, rMidR = cx + w * 0.24f, rTop = cy - h * 0.82f, rUpperM = cy - h * 0.36f, rLowerM = cy + h * 0.28f, rBot = cy + h * 0.82f;
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.SQUARE); strokePaint.setStrokeJoin(Paint.Join.MITER);
        strokePaint.setColor(concretePadCol); strokePaint.setStrokeWidth(20f * dp); drawNuclearRoadNetwork(canvas, strokePaint, cx, cy, w, h, rLeft, rMidL, rMidR, rTop, rUpperM, rLowerM, rBot);
        strokePaint.setColor(roadCol); strokePaint.setStrokeWidth(16f * dp); drawNuclearRoadNetwork(canvas, strokePaint, cx, cy, w, h, rLeft, rMidL, rMidR, rTop, rUpperM, rLowerM, rBot);
        strokePaint.setColor(0xCCE2E8F0); strokePaint.setStrokeWidth(1.2f * dp); strokePaint.setPathEffect(kartDash); drawNuclearRoadNetwork(canvas, strokePaint, cx, cy, w, h, rLeft, rMidL, rMidR, rTop, rUpperM, rLowerM, rBot); strokePaint.setPathEffect(null);

        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFE2E8F0);
        float[][] crosswalks = { { rLeft, cy - h * 0.56f, 1f }, { rMidL, cy - h * 0.42f, 1f }, { rMidL, cy + h * 0.35f, 1f }, { cx - w * 0.52f, rUpperM, 0f } };
        for (float[] cw : crosswalks) for (int s = -2; s <= 2; s++) {
            if (cw[2] > 0.5f) canvas.drawRect(cw[0] + s * 2.5f * dp - 0.8f * dp, cw[1] - 4f * dp, cw[0] + s * 2.5f * dp + 0.8f * dp, cw[1] + 4f * dp, paint);
            else canvas.drawRect(cw[0] - 4f * dp, cw[1] + s * 2.5f * dp - 0.8f * dp, cw[0] + 4f * dp, cw[1] + s * 2.5f * dp + 0.8f * dp, paint);
        }

        // Top-Left: Chemical Storage Tanks & Control Substation
        RectF tankPad = new RectF(cx - w * 0.76f, cy - h * 0.76f, cx - w * 0.52f, cy - h * 0.44f);
        paint.setColor(concreteDarkCol); canvas.drawRoundRect(tankPad, 4f * dp, 4f * dp, paint);
        paint.setColor(concretePadCol); canvas.drawRect(tankPad.left + 3f * dp, tankPad.top + 3f * dp, tankPad.right - 3f * dp, tankPad.bottom - 20f * dp, paint); canvas.drawRect(tankPad.left + 3f * dp, tankPad.bottom - 17f * dp, tankPad.right - 3f * dp, tankPad.bottom - 3f * dp, paint);
        float[][] tanks = { { cx - w * 0.70f, cy - h * 0.68f, 12f }, { cx - w * 0.62f, cy - h * 0.68f, 12f }, { cx - w * 0.69f, cy - h * 0.52f, 16f }, { cx - w * 0.58f, cy - h * 0.52f, 16f } };
        for (float[] tk : tanks) {
            float tx = tk[0], ty = tk[1], tr = tk[2] * dp;
            paint.setColor(0x55000000); canvas.drawCircle(tx + 3.5f * dp, ty + 4.5f * dp, tr, paint);
            paint.setColor(0xFF94A3B8); canvas.drawCircle(tx, ty, tr, paint); paint.setColor(0xFFE2E8F0); canvas.drawCircle(tx - tr * 0.15f, ty - tr * 0.15f, tr * 0.78f, paint); paint.setColor(Color.WHITE); canvas.drawCircle(tx - tr * 0.28f, ty - tr * 0.28f, tr * 0.35f, paint);
            strokePaint.setColor(0xFF64748B); strokePaint.setStrokeWidth(1.0f * dp); canvas.drawLine(tx - tr, ty, tx + tr, ty, strokePaint); canvas.drawLine(tx, ty - tr, tx, ty + tr, strokePaint);
        }
        subRect.set(cx - w * 0.48f, cy - h * 0.76f, cx - w * 0.32f, cy - h * 0.44f); paint.setColor(concretePadCol); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        drawIndustrialBox25D(canvas, paint, strokePaint, cx - w * 0.42f, cy - h * 0.66f, 24f * dp, 32f * dp, 0xFF1E3A8A, 0xFF2563EB, true);

        // Middle-Left: Open-Roof Turbine Hall, Rotor Shaft & Yellow Gantry Cranes
        RectF turbHall = new RectF(cx - w * 0.80f, cy - h * 0.22f, cx - w * 0.38f, cy + h * 0.18f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x55000000); subRect.set(turbHall.left + 8f * dp, turbHall.top + 10f * dp, turbHall.right + 8f * dp, turbHall.bottom + 10f * dp); canvas.drawRoundRect(subRect, 5f * dp, 5f * dp, paint);
        paint.setColor(bldgWallCol); subRect.set(turbHall.left, turbHall.top + 6f * dp, turbHall.right, turbHall.bottom + 8f * dp); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        paint.setColor(bldgRoofCol); canvas.drawRoundRect(turbHall, 4f * dp, 4f * dp, paint);

        RectF bayRect = new RectF(turbHall.left + 10f * dp, turbHall.top + 22f * dp, turbHall.right - 10f * dp, turbHall.bottom - 10f * dp);
        paint.setColor(0xFF1E293B); canvas.drawRect(bayRect, paint);
        strokePaint.setColor(0xFF475569); strokePaint.setStrokeWidth(1.4f * dp); for (float gx = bayRect.left + 12f * dp; gx < bayRect.right; gx += 14f * dp) canvas.drawLine(gx, bayRect.top, gx, bayRect.bottom, strokePaint);

        float shaftCY = bayRect.centerY();
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF0369A1); subRect.set(bayRect.left + 8f * dp, shaftCY - 12f * dp, bayRect.right - 8f * dp, shaftCY + 12f * dp); canvas.drawRoundRect(subRect, 6f * dp, 6f * dp, paint);
        paint.setColor(0xFF38BDF8); subRect.set(bayRect.left + 10f * dp, shaftCY - 6f * dp, bayRect.right - 10f * dp, shaftCY + 2f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        for (int stage = 0; stage < 4; stage++) {
            float sx = bayRect.left + 22f * dp + stage * ((bayRect.width() - 44f * dp) / 3f), spinOff = (float) Math.sin(starPhase * 12f + stage) * 6f * dp;
            paint.setColor(0xFF0F172A); canvas.drawRect(sx - 5f * dp, shaftCY - 14f * dp, sx + 5f * dp, shaftCY + 14f * dp, paint);
            paint.setColor(0xFFCBD5E1); canvas.drawRect(sx - 2.5f * dp, shaftCY + spinOff - 4f * dp, sx + 2.5f * dp, shaftCY + spinOff + 4f * dp, paint);
        }
        float craneShift = (float) Math.sin(starPhase * 0.7f) * 14f * dp;
        float[] craneXs = { bayRect.centerX() - 28f * dp + craneShift, bayRect.centerX() + 28f * dp + craneShift };
        for (float crX : craneXs) {
            paint.setColor(0x55000000); canvas.drawRect(crX - 5f * dp, bayRect.top + 2f * dp, crX + 7f * dp, bayRect.bottom + 2f * dp, paint);
            paint.setColor(0xFFFACC15); canvas.drawRect(crX - 6f * dp, bayRect.top - 2f * dp, crX + 4f * dp, bayRect.bottom + 2f * dp, paint);
            paint.setColor(0xFFCA8A04); canvas.drawRect(crX - 4f * dp, shaftCY - 8f * dp, crX + 2f * dp, shaftCY + 8f * dp, paint);
        }
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeWidth(4.0f * dp);
        strokePaint.setColor(0xFFFACC15); canvas.drawLine(turbHall.right, cy - h * 0.08f, cx - w * 0.22f, cy - h * 0.08f, strokePaint); canvas.drawLine(turbHall.right, cy - h * 0.02f, cx - w * 0.22f, cy - h * 0.02f, strokePaint);
        strokePaint.setColor(pipeBlueCol); canvas.drawLine(turbHall.right, cy + h * 0.06f, cx - w * 0.22f, cy + h * 0.06f, strokePaint);

        // Center: Reactor Containment Dome & Red/White Exhaust Stack
        RectF reactBase = new RectF(cx - w * 0.24f, cy - h * 0.24f, cx + w * 0.20f, cy + h * 0.20f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x60000000); subRect.set(reactBase.left + 10f * dp, reactBase.top + 12f * dp, reactBase.right + 10f * dp, reactBase.bottom + 12f * dp); canvas.drawRoundRect(subRect, 6f * dp, 6f * dp, paint);
        paint.setColor(bldgWallCol); subRect.set(reactBase.left, reactBase.top + 10f * dp, reactBase.right, reactBase.bottom + 12f * dp); canvas.drawRoundRect(subRect, 5f * dp, 5f * dp, paint);
        paint.setColor(isSunnyDay ? 0xFFBAE6FD : 0xFFFDE047);
        for (int wy = 0; wy < 2; wy++) for (int wx = -4; wx <= 4; wx++) { float winX = reactBase.centerX() + wx * 16f * dp, winY = reactBase.bottom + 1f * dp + wy * 5f * dp; canvas.drawRect(winX - 4f * dp, winY, winX + 4f * dp, winY + 2.8f * dp, paint); }
        paint.setColor(bldgRoofCol); canvas.drawRoundRect(reactBase, 5f * dp, 5f * dp, paint);
        paint.setColor(concreteDarkCol); canvas.drawRect(reactBase.left + 8f * dp, reactBase.top + 8f * dp, reactBase.right - 8f * dp, reactBase.bottom - 8f * dp, paint);

        float domeCX = reactBase.centerX() - 10f * dp, domeCY = reactBase.centerY() - 14f * dp, domeR = w * 0.145f;
        paint.setColor(0x55000000); canvas.drawCircle(domeCX + 8f * dp, domeCY + 10f * dp, domeR, paint);
        paint.setColor(0xFF94A3B8); canvas.drawCircle(domeCX, domeCY + 4f * dp, domeR, paint);
        paint.setColor(0xFFDC2626); canvas.drawCircle(domeCX, domeCY + 1f * dp, domeR, paint);
        paint.setShader(new RadialGradient(domeCX - domeR * 0.28f, domeCY - domeR * 0.28f, domeR * 1.15f, new int[]{ Color.WHITE, 0xFFE2E8F0, 0xFF94A3B8, 0xFF475569 }, new float[]{ 0f, 0.45f, 0.82f, 1f }, Shader.TileMode.CLAMP));
        canvas.drawCircle(domeCX, domeCY - 2f * dp, domeR * 0.96f, paint); paint.setShader(null);
        paint.setColor(0xFF334155); subRect.set(domeCX - 8f * dp, domeCY - 8f * dp, domeCX + 8f * dp, domeCY + 8f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        paint.setColor(0xFF38BDF8); canvas.drawRect(domeCX - 4f * dp, domeCY - 4f * dp, domeCX + 4f * dp, domeCY + 4f * dp, paint);
        strokePaint.setColor(0xFF475569); strokePaint.setStrokeWidth(3.0f * dp); canvas.drawLine(domeCX, domeCY + 8f * dp, domeCX, domeCY + domeR + 4f * dp, strokePaint);

        float stackX = reactBase.right + 16f * dp, stackY = reactBase.centerY() - 10f * dp;
        for (int s = -1; s <= 1; s += 2) { paint.setColor(0xFF94A3B8); canvas.drawCircle(stackX - 10f * dp, stackY + s * 16f * dp, 9f * dp, paint); paint.setColor(0xFFE2E8F0); canvas.drawCircle(stackX - 12f * dp, stackY + s * 16f * dp - 2f * dp, 5.5f * dp, paint); }
        canvas.drawLine(stackX, stackY, stackX + 18f * dp, stackY + 12f * dp, strokePaint);
        for (int band = 0; band < 6; band++) { float by = stackY - band * 6.5f * dp, br = (6.5f - band * 0.4f) * dp; paint.setColor((band % 2 == 0) ? 0xFFDC2626 : Color.WHITE); subRect.set(stackX - br, by - 4.5f * dp, stackX + br, by + 4.5f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint); }
        if (((int) (starPhase * 6f)) % 2 == 0) { paint.setColor(0xFFEF4444); canvas.drawCircle(stackX, stackY - 34f * dp, 3.2f * dp, paint); }

        // Middle-Right: Blue Cooling Pipelines & Coastal Outfall Sluice
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setStrokeJoin(Paint.Join.ROUND);
        float[][] pipeRoutes = { { cx + w * 0.30f, cy - h * 0.32f, cx + w * 0.30f, cy - h * 0.14f, cx + w * 0.68f, cy - h * 0.14f }, { cx + w * 0.56f, cy - h * 0.30f, cx + w * 0.56f, cy - h * 0.18f, cx + w * 0.68f, cy - h * 0.18f } };
        for (float[] pr : pipeRoutes) {
            tempPath.reset(); tempPath.moveTo(pr[0], pr[1]); tempPath.lineTo(pr[2], pr[3]); tempPath.lineTo(pr[4], pr[5]);
            strokePaint.setColor(0xFF075985); strokePaint.setStrokeWidth(7.5f * dp); canvas.drawPath(tempPath, strokePaint);
            strokePaint.setColor(pipeBlueCol); strokePaint.setStrokeWidth(5.0f * dp); canvas.drawPath(tempPath, strokePaint);
            strokePaint.setColor(pipeHighlight); strokePaint.setStrokeWidth(1.8f * dp); canvas.drawPath(tempPath, strokePaint);
        }
        RectF sluiceRect = new RectF(cx + w * 0.66f, cy - h * 0.22f, cx + w * 0.85f, cy - h * 0.04f);
        drawIndustrialBox25D(canvas, paint, strokePaint, sluiceRect.centerX(), sluiceRect.centerY() - 8f * dp, sluiceRect.width() * 0.5f, sluiceRect.height() * 0.45f, bldgWallCol, 0xFF0284C7, true);
        paint.setStyle(Paint.Style.FILL);
        for (int bay = 0; bay < 4; bay++) {
            float bx = sluiceRect.left + 6f * dp + bay * ((sluiceRect.width() - 12f * dp) / 3.5f), by = sluiceRect.bottom - 2f * dp;
            paint.setColor(concreteDarkCol); canvas.drawRect(bx - 3f * dp, by, bx + 3f * dp, by + 16f * dp, paint);
            for (int f = 0; f < 4; f++) {
                float fp = ((starPhase * 0.85f) + f * 0.25f + bay * 0.15f) % 1.0f;
                paint.setColor(Color.argb(Math.max(0, Math.round((1f - fp) * 220f)), 224, 242, 254));
                canvas.drawCircle(bx + (float) Math.sin(starPhase * 5f + f + bay) * 3f * dp, by + 6f * dp + fp * 32f * dp, (3.2f + fp * 5.5f) * dp, paint);
            }
        }

        // Top-Right: Twin Hyperboloid Cooling Towers & Steam Plumes
        drawHyperboloidCoolingTower25D(canvas, paint, strokePaint, cx + w * 0.28f, cy - h * 0.50f, w * 0.175f, h * 0.185f, starPhase, 0f);
        drawHyperboloidCoolingTower25D(canvas, paint, strokePaint, cx + w * 0.62f, cy - h * 0.46f, w * 0.155f, h * 0.165f, starPhase, 1.8f);

        // Bottom-Left: High-Voltage Switchyard, Corona Arcs & 4 Transmission Pylons
        RectF switchYard = new RectF(cx - w * 0.80f, cy + h * 0.34f, cx - w * 0.32f, cy + h * 0.78f);
        paint.setStyle(Paint.Style.FILL); paint.setColor(isSunnyDay ? 0xFF9E9D89 : 0xFF262B36);
        subRect.set(switchYard.left, switchYard.top, switchYard.right, switchYard.centerY() + 8f * dp); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        for (int row = 0; row < 3; row++) {
            float ry = switchYard.top + 10f * dp + row * 16f * dp;
            strokePaint.setColor(0xFF94A3B8); strokePaint.setStrokeWidth(1.4f * dp); canvas.drawLine(switchYard.left + 8f * dp, ry, switchYard.right - 8f * dp, ry, strokePaint);
            for (int col = 0; col < 9; col++) {
                float ix = switchYard.left + 12f * dp + col * ((switchYard.width() - 24f * dp) / 8f);
                paint.setColor(0xFF475569); canvas.drawRect(ix - 2.5f * dp, ry - 3.5f * dp, ix + 2.5f * dp, ry + 3.5f * dp, paint);
                paint.setColor(0xFFE2E8F0); canvas.drawCircle(ix, ry - 1.5f * dp, 1.8f * dp, paint);
                if ((row + col * 3) % 7 == 0 && Math.sin(starPhase * 9f + col) > 0.90) { paint.setColor(0xFF38BDF8); canvas.drawCircle(ix, ry, 4.2f * dp, paint); paint.setColor(Color.WHITE); canvas.drawCircle(ix, ry, 1.8f * dp, paint); }
            }
        }
        for (int p = 0; p < 4; p++) {
            float px = switchYard.left + 22f * dp + p * ((switchYard.width() - 44f * dp) / 3f), py = switchYard.bottom - 14f * dp;
            drawTransmissionPylon25D(canvas, paint, strokePaint, px, py);
            strokePaint.setColor(0x441E293B); strokePaint.setStrokeWidth(1.1f * dp);
            canvas.drawLine(px - 8f * dp, switchYard.top + 10f * dp, px - 10f * dp, py - 18f * dp, strokePaint);
            canvas.drawLine(px + 8f * dp, switchYard.top + 10f * dp, px + 10f * dp, py - 18f * dp, strokePaint);
        }

        // Bottom-Center: Admin Complex, Parking Lots & Main Security Gatehouse
        drawIndustrialBox25D(canvas, paint, strokePaint, cx - w * 0.02f, cy + h * 0.42f, w * 0.16f, h * 0.065f, bldgWallCol, bldgRoofCol, true);
        int[] empCars = { Color.WHITE, 0xFF38BDF8, 0xFFEF4444, 0xFFCBD5E1, 0xFFFACC15 };
        for (int side = -1; side <= 1; side += 2) {
            float lotX = cx - w * 0.02f + side * w * 0.14f, medX = cx - w * 0.02f + side * w * 0.055f;
            RectF pLot = new RectF(lotX - 24f * dp, cy + h * 0.54f, lotX + 24f * dp, cy + h * 0.76f);
            paint.setStyle(Paint.Style.FILL); paint.setColor(roadCol); canvas.drawRoundRect(pLot, 3f * dp, 3f * dp, paint);
            paint.setColor(compoundGrass); subRect.set(medX - 9f * dp, cy + h * 0.54f, medX + 9f * dp, cy + h * 0.74f); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
            strokePaint.setColor(0xFF94A3B8); strokePaint.setStrokeWidth(1.0f * dp);
            for (int r = 0; r < 5; r++) {
                float py = pLot.top + 6f * dp + r * 11f * dp; canvas.drawLine(pLot.left + 3f * dp, py, pLot.right - 3f * dp, py, strokePaint);
                if ((r + side) % 2 == 0) { paint.setColor(empCars[(r + (side > 0 ? 2 : 0)) % empCars.length]); subRect.set(pLot.left + 5f * dp, py + 2f * dp, pLot.left + 15f * dp, py + 8f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint); }
            }
        }
        float gateX = cx - w * 0.02f, gateY = cy + h * 0.86f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(roadCol); canvas.drawRect(gateX - 26f * dp, cy + h * 0.50f, gateX + 26f * dp, cy + h, paint);
        strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(1.4f * dp); strokePaint.setPathEffect(kartDash); canvas.drawLine(gateX, cy + h * 0.50f, gateX, cy + h, strokePaint); strokePaint.setPathEffect(null);
        for (int b = -4; b <= 4; b++) { paint.setColor((b % 2 == 0) ? 0xFFFACC15 : 0xFF0F172A); canvas.drawRect(gateX + b * 5.5f * dp - 2.5f * dp, gateY + 4f * dp, gateX + b * 5.5f * dp + 2.5f * dp, gateY + 7.5f * dp, paint); }
        drawIndustrialBox25D(canvas, paint, strokePaint, gateX, gateY - 4f * dp, 30f * dp, 7f * dp, bldgWallCol, 0xFFE2E8F0, false);

        // Bottom-Right: Radwaste Building, Warehouse & Rotating Clarifier Basin
        float radX = cx + w * 0.44f, radY = cy + h * 0.44f;
        drawIndustrialBox25D(canvas, paint, strokePaint, radX, radY, 36f * dp, 26f * dp, bldgWallCol, bldgRoofCol, true);
        drawRadiationTrefoil(canvas, paint, radX, radY - 2f * dp, 9.5f * dp);
        drawIndustrialBox25D(canvas, paint, strokePaint, cx + w * 0.52f, cy + h * 0.68f, 44f * dp, 28f * dp, bldgWallCol, 0xFF1D4ED8, true);

        float clarX = cx + w * 0.74f, clarY = cy + h * 0.44f, clarR = 32f * dp;
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x55000000); canvas.drawCircle(clarX + 4f * dp, clarY + 5f * dp, clarR, paint);
        paint.setColor(concretePadCol); canvas.drawCircle(clarX, clarY, clarR, paint);
        paint.setColor(0xFF0369A1); canvas.drawCircle(clarX, clarY, clarR - 4f * dp, paint); paint.setColor(0xFF0284C7); canvas.drawCircle(clarX, clarY, clarR * 0.65f, paint);
        canvas.save(); canvas.translate(clarX, clarY); canvas.rotate(starPhase * 18f);
        strokePaint.setColor(0xFFCBD5E1); strokePaint.setStrokeWidth(4.0f * dp); canvas.drawLine(-clarR + 3f * dp, 0f, clarR - 3f * dp, 0f, strokePaint);
        paint.setColor(0xFF64748B); canvas.drawCircle(0f, 0f, 6f * dp, paint); canvas.restore();

        // Security Wall, 4 Watchtowers & Forest Perimeter Trees
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF475569); strokePaint.setStrokeWidth(5.0f * dp); canvas.drawRoundRect(compoundRect, 8f * dp, 8f * dp, strokePaint);
        strokePaint.setColor(0xFFCBD5E1); strokePaint.setStrokeWidth(2.0f * dp); canvas.drawRoundRect(compoundRect, 8f * dp, 8f * dp, strokePaint);
        float[][] watchTowers = { { compoundRect.left, compoundRect.top }, { compoundRect.right, compoundRect.top }, { compoundRect.left, compoundRect.bottom }, { compoundRect.right, compoundRect.bottom } };
        for (float[] wt : watchTowers) {
            drawIndustrialBox25D(canvas, paint, strokePaint, wt[0], wt[1], 11f * dp, 11f * dp, 0xFF334155, 0xFF94A3B8, false);
            if (!isSunnyDay) { paint.setStyle(Paint.Style.FILL); paint.setColor(0x44FEF08A); canvas.drawCircle(wt[0], wt[1], 18f * dp, paint); }
        }
        float[][] plantTrees = { { -0.94f, -0.82f }, { -0.94f, -0.45f }, { -0.94f, 0.05f }, { -0.94f, 0.52f }, { -0.94f, 0.86f }, { -0.72f, -0.94f }, { -0.35f, -0.94f }, { 0.12f, -0.94f }, { 0.55f, -0.94f }, { -0.75f, 0.94f }, { -0.42f, 0.94f }, { 0.35f, 0.94f }, { 0.68f, 0.94f }, { -0.76f, -0.30f }, { -0.52f, -0.30f }, { -0.18f, -0.30f }, { 0.04f, -0.82f }, { -0.08f, 0.58f }, { -0.08f, 0.68f }, { 0.04f, 0.58f }, { 0.04f, 0.68f }, { 0.28f, 0.34f }, { 0.28f, 0.76f }, { 0.76f, 0.18f }, { 0.78f, 0.68f } };
        paint.setStyle(Paint.Style.FILL);
        for (int t = 0; t < plantTrees.length; t++) {
            float tx = cx + plantTrees[t][0] * w, ty = cy + plantTrees[t][1] * h, tr = ((t < 13) ? 14f : 9.5f) * dp;
            paint.setColor(0x44000000); canvas.drawCircle(tx + 3f * dp, ty + 4f * dp, tr, paint);
            paint.setColor(isSunnyDay ? 0xFF15803D : 0xFF064E3B); canvas.drawCircle(tx, ty, tr, paint);
            paint.setColor(isSunnyDay ? 0xFF4ADE80 : 0xFF10B981); canvas.drawCircle(tx - tr * 0.25f, ty - tr * 0.25f, tr * 0.55f, paint);
        }
        canvas.restore();
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF0F172A); strokePaint.setStrokeWidth(3.0f * dp);
        subRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(subRect, 26f * dp, 26f * dp, strokePaint);
    }

    private void drawHyperboloidCoolingTower25D(Canvas canvas, Paint paint, Paint strokePaint, float baseX, float baseY, float baseR, float heightShift, float starPhase, float phaseOff) {
        float topX = baseX - heightShift * 0.12f, topY = baseY - heightShift * 0.48f, topR = baseR * 0.66f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x55000000); canvas.drawCircle(baseX + 14f * dp, baseY + 16f * dp, baseR * 1.05f, paint);
        paint.setColor(0xFF94A3B8); canvas.drawCircle(baseX, baseY, baseR * 1.06f, paint); paint.setColor(0xFF0F3A47); canvas.drawCircle(baseX, baseY, baseR, paint);

        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFFCBD5E1); strokePaint.setStrokeWidth(2.0f * dp);
        for (int i = 0; i < 28; i++) {
            double a1 = i * (Math.PI * 2.0 / 28.0), a2 = (i + 0.5) * (Math.PI * 2.0 / 28.0);
            canvas.drawLine(baseX + (float) Math.cos(a1) * baseR, baseY + (float) Math.sin(a1) * baseR, baseX + (float) Math.cos(a2) * (baseR * 0.90f), baseY + (float) Math.sin(a2) * (baseR * 0.90f) - 4f * dp, strokePaint);
        }
        paint.setStyle(Paint.Style.FILL);
        for (int r = 0; r <= 16; r++) {
            float t = r / 16f, rx = baseX + (topX - baseX) * t, ry = baseY + (topY - baseY) * t, rad = baseR * 0.92f * (1.0f - 0.36f * (float) Math.sin(t * Math.PI * 0.78));
            paint.setColor(isSunnyDay ? Color.rgb((int) (175 + t * 45), (int) (180 + t * 45), (int) (186 + t * 42)) : Color.rgb((int) (60 + t * 35), (int) (72 + t * 35), (int) (88 + t * 38)));
            canvas.drawCircle(rx, ry, rad, paint);
        }
        strokePaint.setColor(0x28000000); strokePaint.setStrokeWidth(1.2f * dp);
        for (int s = 0; s < 18; s++) { double ang = s * (Math.PI * 2.0 / 18.0); float cosA = (float) Math.cos(ang), sinA = (float) Math.sin(ang); canvas.drawLine(baseX + cosA * (baseR * 0.90f), baseY + sinA * (baseR * 0.90f), topX + cosA * topR, topY + sinA * topR, strokePaint); }

        RectF checkOut = new RectF(topX - topR * 1.02f, topY - topR * 1.02f, topX + topR * 1.02f, topY + topR * 1.02f);
        RectF checkIn  = new RectF(topX - topR * 0.97f, topY - topR * 0.97f, topX + topR * 0.97f, topY + topR * 0.97f);
        strokePaint.setStrokeCap(Paint.Cap.BUTT); strokePaint.setStrokeWidth(3.6f * dp); float sweep = 360f / 32f;
        for (int c = 0; c < 32; c++) { strokePaint.setColor((c % 2 == 0) ? 0xFFDC2626 : Color.WHITE); canvas.drawArc(checkOut, c * sweep, sweep, false, strokePaint); strokePaint.setColor((c % 2 == 1) ? 0xFFDC2626 : Color.WHITE); canvas.drawArc(checkIn, c * sweep, sweep, false, strokePaint); }

        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFCBD5E1); canvas.drawCircle(topX, topY, topR * 0.94f, paint);
        paint.setShader(new RadialGradient(topX + topR * 0.12f, topY + topR * 0.12f, topR * 0.90f, new int[]{ 0xFF1E293B, 0xFF334155, 0xFF64748B }, new float[]{ 0f, 0.65f, 1f }, Shader.TileMode.CLAMP));
        canvas.drawCircle(topX, topY, topR * 0.86f, paint); paint.setShader(null);

        for (int p = 0; p < 12; p++) {
            float prog = ((starPhase * 0.24f) + (p / 12f) + phaseOff * 0.15f) % 1.0f;
            float sx = topX + prog * (baseR * 0.45f) + (float) Math.sin(prog * 5f + p + phaseOff) * (8f * dp), sy = topY - prog * (baseR * 1.15f) + (float) Math.cos(prog * 4f + p) * (6f * dp);
            float sRad = topR * (0.42f + prog * 0.48f); int alpha = Math.max(0, Math.round((1f - prog * 0.82f) * 210f));
            paint.setColor(Color.argb(alpha, 180, 190, 200)); canvas.drawCircle(sx + 4f * dp, sy + 5f * dp, sRad, paint);
            paint.setColor(Color.argb(alpha, 248, 250, 252)); canvas.drawCircle(sx - sRad * 0.15f, sy - sRad * 0.15f, sRad * 0.82f, paint);
        }
        paint.setAlpha(255);
    }

    private void drawNuclearRoadNetwork(Canvas canvas, Paint strokePaint, float cx, float cy, float w, float h, float rLeft, float rMidL, float rMidR, float rTop, float rUpperM, float rLowerM, float rBot) {
        subRect.set(rLeft, rTop, rMidR, rBot); canvas.drawRoundRect(subRect, 14f * dp, 14f * dp, strokePaint);
        canvas.drawLine(rLeft, rUpperM, rMidR, rUpperM, strokePaint); canvas.drawLine(rLeft, rLowerM, cx + w * 0.56f, rLowerM, strokePaint);
        canvas.drawLine(rMidL, rTop, rMidL, rBot, strokePaint); canvas.drawLine(cx + w * 0.04f, rTop, cx + w * 0.04f, rUpperM, strokePaint);
    }

    private void drawIndustrialBox25D(Canvas canvas, Paint paint, Paint strokePaint, float bx, float by, float hw, float hh, int wallCol, int roofCol, boolean drawWindows) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x50000000); subRect.set(bx - hw + 5f * dp, by - hh + 6f * dp, bx + hw + 5f * dp, by + hh + 8f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        paint.setColor(wallCol); subRect.set(bx - hw, by - hh + 4f * dp, bx + hw, by + hh + 6f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        if (drawWindows) { paint.setColor(isSunnyDay ? 0xFFBAE6FD : 0xFFFDE047); for (float wx = bx - hw + 6f * dp; wx < bx + hw - 6f * dp; wx += 9f * dp) canvas.drawRect(wx, by + hh + 1f * dp, wx + 4.5f * dp, by + hh + 4f * dp, paint); }
        paint.setColor(roofCol); subRect.set(bx - hw, by - hh, bx + hw, by + hh); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF94A3B8); strokePaint.setStrokeWidth(1.2f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, strokePaint);
    }

    private void drawTransmissionPylon25D(Canvas canvas, Paint paint, Paint strokePaint, float px, float py) {
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0x38000000); strokePaint.setStrokeWidth(2.0f * dp); canvas.drawLine(px + 4f * dp, py + 4f * dp, px + 16f * dp, py - 14f * dp, strokePaint);
        strokePaint.setColor(0xFFCBD5E1); strokePaint.setStrokeWidth(1.6f * dp);
        canvas.drawLine(px - 6f * dp, py + 6f * dp, px, py - 22f * dp, strokePaint); canvas.drawLine(px + 6f * dp, py + 6f * dp, px, py - 22f * dp, strokePaint);
        canvas.drawLine(px - 11f * dp, py - 10f * dp, px + 11f * dp, py - 10f * dp, strokePaint); canvas.drawLine(px - 8f * dp, py - 17f * dp, px + 8f * dp, py - 17f * dp, strokePaint);
    }

    private void drawRadiationTrefoil(Canvas canvas, Paint paint, float rx, float ry, float rad) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFFACC15); canvas.drawCircle(rx, ry, rad, paint);
        paint.setColor(0xFF0F172A); subRect.set(rx - rad * 0.82f, ry - rad * 0.82f, rx + rad * 0.82f, ry + rad * 0.82f);
        for (int b = 0; b < 3; b++) canvas.drawArc(subRect, b * 120f - 30f, 60f, true, paint);
        paint.setColor(0xFFFACC15); canvas.drawCircle(rx, ry, rad * 0.28f, paint); paint.setColor(0xFF0F172A); canvas.drawCircle(rx, ry, rad * 0.16f, paint);
    }

    // ==================== LANDMARK 10: BARRINGER ASTEROID CRATER (10x MEGA-ZONE) ====================
    private void drawDetailedAsteroidCrater25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        int plateauDeepCol = isSunnyDay ? 0xFF783A1E : (isMoonlightMode ? 0xFF180E0A : 0xFF0E0806);
        int desertBaseCol  = isSunnyDay ? 0xFF984E2C : (isMoonlightMode ? 0xFF24150F : 0xFF150C09);
        int desertMidCol   = isSunnyDay ? 0xFFB4653B : (isMoonlightMode ? 0xFF321E16 : 0xFF1E120D);
        int desertLightCol = isSunnyDay ? 0xFFCC8052 : (isMoonlightMode ? 0xFF422A1F : 0xFF291912);
        int alkaliTanCol   = isSunnyDay ? 0xFFE4BF97 : (isMoonlightMode ? 0xFF614C3A : 0xFF403125);
        int rimWallDark = isSunnyDay ? 0xFF36170C : 0xFF100704, rimWallMid = isSunnyDay ? 0xFF5E2D1A : 0xFF211009;
        int moenkopiRedCol = isSunnyDay ? 0xFF8A3920 : 0xFF33150C, kaibabBuffCol = isSunnyDay ? 0xFFD49A68 : 0xFF543B28;
        int craterFloorCol = isSunnyDay ? 0xFF9E5934 : 0xFF331C12, playaCreamCol = isSunnyDay ? 0xFFDDD0BE : 0xFF6E6256;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x66000000); subRect.set(cx - w + 14f * dp, cy - h + 16f * dp, cx + w + 14f * dp, cy + h + 16f * dp); canvas.drawRoundRect(subRect, 38f * dp, 38f * dp, paint);
        tempRect.set(cx - w, cy - h, cx + w, cy + h); paint.setColor(plateauDeepCol); canvas.drawRoundRect(tempRect, 38f * dp, 38f * dp, paint);
        canvas.save(); tempPath.reset(); tempPath.addRoundRect(tempRect, 38f * dp, 38f * dp, Path.Direction.CW); canvas.clipPath(tempPath);

        float craterCX = cx + w * 0.04f, craterCY = cy - h * 0.04f, rimRX = w * 0.55f, rimRY = h * 0.44f;
        buildEjectaBlanketPath(tempPath, cx, cy, w * 0.96f, h * 0.94f, 0.4f); paint.setColor(desertBaseCol); canvas.drawPath(tempPath, paint);
        buildEjectaBlanketPath(tempPath, craterCX, craterCY, rimRX * 1.62f, rimRY * 1.68f, 1.1f); paint.setColor(desertMidCol); canvas.drawPath(tempPath, paint);

        float[][] outerMesas = { { -0.78f, -0.76f, 0.18f, 0.11f, 0.5f }, { 0.74f, -0.78f, 0.20f, 0.12f, 1.8f }, { -0.82f, 0.18f, 0.14f, 0.18f, 2.9f }, { 0.82f, 0.42f, 0.16f, 0.14f, 4.1f } };
        for (float[] m : outerMesas) {
            float mx = cx + m[0] * w, my = cy + m[1] * h, mrx = m[2] * w, mry = m[3] * h;
            buildEjectaBlanketPath(tempPath, mx + 8f * dp, my + 10f * dp, mrx, mry, m[4]); paint.setColor(0x44000000); canvas.drawPath(tempPath, paint);
            buildEjectaBlanketPath(tempPath, mx, my, mrx, mry, m[4]); paint.setColor(moenkopiRedCol); canvas.drawPath(tempPath, paint);
            buildEjectaBlanketPath(tempPath, mx - 4f * dp, my - 4f * dp, mrx * 0.72f, mry * 0.72f, m[4] + 0.4f); paint.setColor(kaibabBuffCol); canvas.drawPath(tempPath, paint);
        }

        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setStrokeJoin(Paint.Join.ROUND);
        float[][][] arroyos = { { { -0.98f, -0.46f }, { -0.64f, -0.54f }, { -0.22f, -0.66f }, { 0.20f, -0.96f } }, { { -0.64f, -0.54f }, { -0.48f, -0.74f }, { -0.32f, -0.88f }, { -0.18f, -0.98f } }, { { -0.42f, -0.60f }, { -0.02f, -0.76f }, { 0.46f, -0.82f }, { 0.96f, -0.74f } }, { { 0.54f, -0.50f }, { 0.72f, -0.40f }, { 0.86f, -0.20f }, { 0.99f, -0.06f } }, { { -0.98f, 0.64f }, { -0.76f, 0.74f }, { -0.60f, 0.86f }, { -0.50f, 0.99f } } };
        for (float[][] arr : arroyos) {
            tempPath.reset(); tempPath.moveTo(cx + arr[0][0] * w, cy + arr[0][1] * h); tempPath.cubicTo(cx + arr[1][0] * w, cy + arr[1][1] * h, cx + arr[2][0] * w, cy + arr[2][1] * h, cx + arr[3][0] * w, cy + arr[3][1] * h);
            strokePaint.setColor(rimWallDark); strokePaint.setAlpha(140); strokePaint.setStrokeWidth(18f * dp); canvas.drawPath(tempPath, strokePaint);
            strokePaint.setColor(desertLightCol); strokePaint.setAlpha(190); strokePaint.setStrokeWidth(11f * dp); canvas.drawPath(tempPath, strokePaint);
            strokePaint.setColor(alkaliTanCol); strokePaint.setAlpha(isSunnyDay ? 175 : 95); strokePaint.setStrokeWidth(4.5f * dp); canvas.drawPath(tempPath, strokePaint);
        }
        strokePaint.setAlpha(255);

        float[] sevOff = { -gridStep * 0.5f, gridStep * 0.5f };
        for (float ro : sevOff) {
            drawSeveredRoadStub(canvas, paint, strokePaint, cx + ro, cy - h, 140f * dp, 135f * dp, 0f, starPhase);
            drawSeveredRoadStub(canvas, paint, strokePaint, cx + ro, cy + h, 140f * dp, 135f * dp, 180f, starPhase);
            drawSeveredRoadStub(canvas, paint, strokePaint, cx - w, cy + ro, 140f * dp, 135f * dp, 270f, starPhase);
            drawSeveredRoadStub(canvas, paint, strokePaint, cx + w, cy + ro, 140f * dp, 135f * dp, 90f, starPhase);
        }

        float[] lobeScales = { 1.44f, 1.29f, 1.16f }; int[] lobeColors = { desertBaseCol, desertMidCol, desertLightCol };
        for (int l = 0; l < 3; l++) {
            paint.setStyle(Paint.Style.FILL);
            buildEjectaBlanketPath(tempPath, craterCX + 8f * dp, craterCY + 10f * dp, rimRX * lobeScales[l], rimRY * lobeScales[l], l * 1.5f); paint.setColor(0x38000000); canvas.drawPath(tempPath, paint);
            buildEjectaBlanketPath(tempPath, craterCX, craterCY, rimRX * lobeScales[l], rimRY * lobeScales[l], l * 1.5f); paint.setColor(lobeColors[l]); canvas.drawPath(tempPath, paint);
        }
        float[][] secCraters = { { -0.68f, -0.36f, 34f }, { -0.76f, -0.14f, 24f }, { -0.46f, -0.62f, 28f }, { 0.66f, -0.48f, 38f }, { 0.78f, -0.26f, 26f }, { 0.74f, 0.14f, 32f }, { 0.52f, 0.52f, 30f }, { -0.22f, 0.64f, 36f }, { -0.74f, 0.48f, 28f } };
        for (float[] sc : secCraters) {
            float scx = cx + sc[0] * w, scy = cy + sc[1] * h, scr = sc[2] * dp;
            paint.setColor(alkaliTanCol); canvas.drawCircle(scx - 2f * dp, scy + 2f * dp, scr * 1.18f, paint);
            paint.setColor(rimWallDark); canvas.drawCircle(scx, scy, scr, paint);
            paint.setColor(desertMidCol); canvas.drawCircle(scx + scr * 0.16f, scy + scr * 0.18f, scr * 0.76f, paint);
            drawCraggyRock25D(canvas, paint, scx, scy, scr * 0.28f, 0xFF3E2723, kaibabBuffCol, sc[2]);
        }
        for (int b = 0; b < 90; b++) {
            double ang = b * 2.39996; float df = 1.15f + (b % 9) * 0.055f, bx = craterCX + (float) Math.cos(ang) * (rimRX * df), by = craterCY + (float) Math.sin(ang) * (rimRY * df);
            if (b % 3 == 0) { paint.setColor(0x38000000); canvas.drawCircle(bx + 2f * dp, by + 2f * dp, (4.5f + (b % 4)) * dp, paint); paint.setColor(isSunnyDay ? 0xFF4D5D3B : 0xFF1E2916); canvas.drawCircle(bx, by, (4.2f + (b % 4)) * dp, paint); }
            else drawCraggyRock25D(canvas, paint, bx, by, (4.5f + (b % 5) * 2.2f) * dp, rimWallMid, (b % 2 == 0) ? alkaliTanCol : kaibabBuffCol, b * 1.7f);
        }
        float[][] alkaliLobes = { { 0.22f, 0.54f, 0.16f, 0.12f, 0.8f }, { -0.24f, 0.72f, 0.11f, 0.12f, 2.1f }, { -0.56f, -0.02f, 0.12f, 0.18f, 3.4f } };
        for (float[] al : alkaliLobes) { buildEjectaBlanketPath(tempPath, cx + al[0] * w, cy + al[1] * h, al[2] * w, al[3] * h, al[4]); paint.setColor(alkaliTanCol); paint.setAlpha(isSunnyDay ? 175 : 95); canvas.drawPath(tempPath, paint); }
        paint.setAlpha(255);

        // Uplifted Crater Rim & 108 Exterior Erosion Gullies
        buildBarringerCraterPath(tempPath, craterCX + 22f * dp, craterCY + 26f * dp, rimRX * 1.14f, rimRY * 1.14f); paint.setColor(0x58000000); canvas.drawPath(tempPath, paint);
        buildBarringerCraterPath(tempPath, craterCX, craterCY, rimRX * 1.13f, rimRY * 1.13f); paint.setColor(moenkopiRedCol); canvas.drawPath(tempPath, paint);
        buildBarringerCraterPath(tempPath, craterCX - 12f * dp, craterCY + 10f * dp, rimRX * 1.06f, rimRY * 1.06f); paint.setColor(kaibabBuffCol); paint.setAlpha(isSunnyDay ? 180 : 105); canvas.drawPath(tempPath, paint); paint.setAlpha(255);
        for (int g = 0; g < 108; g++) {
            double ang = g * (Math.PI * 2.0 / 108.0); float[] pRim = evalBarringerPoint(ang, rimRX, rimRY, 1.00f), pToe = evalBarringerPoint(ang + Math.sin(g) * 0.015, rimRX, rimRY, 1.12f + (g % 4) * 0.035f);
            strokePaint.setColor((g % 3 == 0) ? rimWallDark : ((g % 2 == 0) ? kaibabBuffCol : desertMidCol)); strokePaint.setAlpha(isSunnyDay ? 165 : 110); strokePaint.setStrokeWidth((2.0f + (g % 3) * 1.4f) * dp);
            canvas.drawLine(craterCX + pRim[0], craterCY + pRim[1], craterCX + pToe[0], craterCY + pToe[1], strokePaint);
        }
        strokePaint.setAlpha(255);

        // Inner Crater Cliff Escarpments, 120 3D Rock Facets, Talus Scree Lobes & Basin Floor
        buildBarringerCraterPath(tempPath, craterCX, craterCY, rimRX, rimRY); paint.setStyle(Paint.Style.FILL); paint.setColor(rimWallDark); canvas.drawPath(tempPath, paint);
        canvas.save(); buildBarringerCraterPath(tempPath, craterCX, craterCY, rimRX, rimRY); canvas.clipPath(tempPath);

        float[] strataScales = { 0.94f, 0.86f, 0.77f, 0.67f, 0.56f }; int[] strataCols = { moenkopiRedCol, kaibabBuffCol, rimWallMid, desertMidCol, craterFloorCol };
        for (int s = 0; s < strataScales.length; s++) { buildBarringerCraterPath(tempPath, craterCX, craterCY + (s * 5f * dp), rimRX * strataScales[s], rimRY * strataScales[s]); paint.setColor(strataCols[s]); canvas.drawPath(tempPath, paint); }

        double dAng = (Math.PI * 2.0) / 120.0;
        for (int i = 0; i < 120; i++) {
            double a1 = i * dAng, aMid = (i + 0.5) * dAng, a2 = (i + 1.0) * dAng;
            float[] r1 = evalBarringerPoint(a1, rimRX, rimRY, 1.00f), r2 = evalBarringerPoint(a2, rimRX, rimRY, 1.00f);
            float midSc = 0.76f + (i % 3) * 0.03f, toeSc = 0.47f + (i % 5) * 0.025f;
            float[] m1 = evalBarringerPoint(a1, rimRX, rimRY, midSc), mM = evalBarringerPoint(aMid, rimRX, rimRY, midSc - 0.04f), m2 = evalBarringerPoint(a2, rimRX, rimRY, midSc), tM = evalBarringerPoint(aMid, rimRX, rimRY, toeSc);
            float sunF = (float) Math.sin(aMid + 0.25);
            int lCol = isSunnyDay ? (sunF > -0.15f ? 0xFFC87D4E : 0xFF4A2215) : 0xFF47281B, rCol = isSunnyDay ? (sunF > -0.15f ? 0xFF7A3B24 : 0xFF2B120A) : 0xFF24120B, tCol = isSunnyDay ? ((i % 2 == 0) ? 0xFFD69667 : 0xFF9C5532) : 0xFF382015;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(lCol); tempPath.reset(); tempPath.moveTo(craterCX + r1[0], craterCY + r1[1]); tempPath.lineTo(craterCX + r2[0], craterCY + r2[1]); tempPath.lineTo(craterCX + mM[0], craterCY + mM[1]); tempPath.close(); canvas.drawPath(tempPath, paint);
            paint.setColor(rCol); tempPath.reset(); tempPath.moveTo(craterCX + r2[0], craterCY + r2[1]); tempPath.lineTo(craterCX + m2[0], craterCY + m2[1]); tempPath.lineTo(craterCX + mM[0], craterCY + mM[1]); tempPath.close(); canvas.drawPath(tempPath, paint);
            paint.setColor(tCol); tempPath.reset(); tempPath.moveTo(craterCX + m1[0], craterCY + m1[1]); tempPath.lineTo(craterCX + m2[0], craterCY + m2[1]); tempPath.lineTo(craterCX + tM[0], craterCY + tM[1] + 10f * dp); tempPath.close(); canvas.drawPath(tempPath, paint);
            strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(rimWallDark); strokePaint.setAlpha(190); strokePaint.setStrokeWidth((1.8f + (i % 3) * 1.1f) * dp); canvas.drawLine(craterCX + r1[0], craterCY + r1[1], craterCX + tM[0], craterCY + tM[1] + 10f * dp, strokePaint);
        }
        strokePaint.setAlpha(255); strokePaint.setStrokeWidth(2.8f * dp); strokePaint.setPathEffect(rutDash);
        for (int b = 0; b < 5; b++) { strokePaint.setColor((b % 2 == 0) ? rimWallDark : alkaliTanCol); strokePaint.setAlpha((b % 2 == 0) ? 215 : 145); buildBarringerCraterPath(tempPath, craterCX, craterCY + b * 2.5f * dp, rimRX * (0.94f - b * 0.06f), rimRY * (0.94f - b * 0.06f)); canvas.drawPath(tempPath, strokePaint); }
        strokePaint.setPathEffect(null); strokePaint.setAlpha(255);

        float floorRX = rimRX * 0.50f, floorRY = rimRY * 0.48f, floorCY = craterCY + 14f * dp;
        buildOrganicFloorContourPath(tempPath, craterCX, floorCY, floorRX * 1.06f, floorRY * 1.06f, 0.3f); paint.setStyle(Paint.Style.FILL); paint.setColor(rimWallMid); canvas.drawPath(tempPath, paint);
        buildOrganicFloorContourPath(tempPath, craterCX, floorCY, floorRX, floorRY, 1.2f);
        paint.setShader(new RadialGradient(craterCX, floorCY, Math.max(floorRX, floorRY), new int[]{ isSunnyDay ? 0xFF783E22 : 0xFF1F100A, craterFloorCol, isSunnyDay ? 0xFFBA7348 : 0xFF422518, rimWallDark }, new float[]{ 0f, 0.45f, 0.82f, 1f }, Shader.TileMode.CLAMP));
        canvas.drawPath(tempPath, paint); paint.setShader(null);

        for (int tl = 0; tl < 36; tl++) {
            float[] ePt = evalBarringerPoint(tl * (Math.PI * 2.0 / 36.0), floorRX, floorRY, 0.96f);
            buildEjectaBlanketPath(tempPath, craterCX + ePt[0], floorCY + ePt[1], floorRX * (0.11f + (tl % 3) * 0.03f), floorRY * (0.09f + (tl % 4) * 0.025f), tl * 0.9f);
            paint.setColor((tl % 2 == 0) ? desertMidCol : desertLightCol); paint.setAlpha(isSunnyDay ? 165 : 110); canvas.drawPath(tempPath, paint);
        }
        paint.setAlpha(255);
        buildOrganicFloorContourPath(tempPath, craterCX - floorRX * 0.04f, floorCY + floorRY * 0.04f, floorRX * 0.76f, floorRY * 0.72f, 2.5f); paint.setColor(desertLightCol); paint.setAlpha(isSunnyDay ? 150 : 95); canvas.drawPath(tempPath, paint);
        buildOrganicFloorContourPath(tempPath, craterCX + floorRX * 0.02f, floorCY + floorRY * 0.06f, floorRX * 0.56f, floorRY * 0.52f, 4.0f); paint.setColor(kaibabBuffCol); paint.setAlpha(isSunnyDay ? 140 : 85); canvas.drawPath(tempPath, paint); paint.setAlpha(255);

        float playaX = craterCX - floorRX * 0.06f, playaY = floorCY + floorRY * 0.02f;
        buildOrganicFloorContourPath(tempPath, playaX, playaY - floorRY * 0.06f, floorRX * 0.36f, floorRY * 0.25f, 0.8f); paint.setColor(playaCreamCol); canvas.drawPath(tempPath, paint);
        buildOrganicFloorContourPath(tempPath, playaX + floorRX * 0.08f, playaY + floorRY * 0.26f, floorRX * 0.22f, floorRY * 0.32f, 2.2f); paint.setColor(alkaliTanCol); canvas.drawPath(tempPath, paint);
        buildOrganicFloorContourPath(tempPath, playaX, playaY - floorRY * 0.06f, floorRX * 0.24f, floorRY * 0.16f, 1.9f); paint.setColor(isSunnyDay ? 0xFFF5EBE0 : 0xFF8C8074); canvas.drawPath(tempPath, paint);

        // Molten Impact Abyss, Tectonic Magma Rifts & 5 Shattered Iron-Nickel Asteroid Monoliths
        float coreX = craterCX + floorRX * 0.14f, coreY = floorCY - floorRY * 0.06f, coreR = floorRX * 0.28f, lavaPulse = 0.5f + 0.5f * (float) Math.sin(starPhase * 4.2f);
        float[][] riftSpecs = { { -2.65f, 1.35f, 0.35f }, { -1.85f, 1.10f, -0.25f }, { -0.85f, 1.05f, 0.28f }, { 0.15f, 1.25f, -0.32f }, { 0.95f, 1.15f, 0.22f }, { 1.75f, 1.30f, -0.28f }, { 2.55f, 1.00f, 0.30f } };
        for (float[] rs : riftSpecs) drawTectonicMagmaRift(canvas, paint, strokePaint, coreX, coreY, rs[0], coreR * rs[1] * 1.45f, rs[2], coreR * 0.12f, lavaPulse);

        buildOrganicFloorContourPath(tempPath, coreX, coreY, coreR * 1.12f, coreR * 0.92f, 3.1f); paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF1F0D07); canvas.drawPath(tempPath, paint);
        buildOrganicFloorContourPath(tempPath, coreX, coreY, coreR * 0.92f, coreR * 0.76f, 1.4f);
        paint.setShader(new RadialGradient(coreX, coreY, coreR * 0.92f, new int[]{ 0xFFFEF08A, 0xFFF97316, 0xFFDC2626, 0xFF450A0A, 0xFF1C0A05 }, new float[]{ 0f, 0.22f + lavaPulse * 0.08f, 0.52f, 0.82f, 1f }, Shader.TileMode.CLAMP));
        canvas.drawPath(tempPath, paint); paint.setShader(null);

        float[][] monoliths = { { 0f, 0f, 0.42f, 0.2f }, { -0.44f, -0.22f, 0.24f, 1.4f }, { 0.46f, -0.18f, 0.22f, 2.7f }, { -0.32f, 0.34f, 0.20f, 3.9f }, { 0.38f, 0.30f, 0.25f, 5.1f } };
        for (float[] mf : monoliths) {
            float mx = coreX + mf[0] * coreR, my = coreY + mf[1] * coreR, mRad = mf[2] * coreR;
            drawCraggyRock25D(canvas, paint, mx, my, mRad, 0xFF18181B, 0xFF52525B, mf[3]);
            strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(Color.argb((int) (175 + lavaPulse * 80), 251, 146, 60)); strokePaint.setStrokeWidth(2.0f * dp);
            canvas.drawLine(mx - mRad * 0.45f, my - mRad * 0.20f, mx + mRad * 0.35f, my + mRad * 0.25f, strokePaint);
            canvas.drawLine(mx + mRad * 0.10f, my - mRad * 0.40f, mx - mRad * 0.20f, my + mRad * 0.35f, strokePaint);
        }

        // Boulders, Switchback Trail, Barringer Research Outpost, Rovers & Pitch-Black North Cliff Shadow
        for (int br = 0; br < 42; br++) {
            double bAng = br * 2.39996; float ring = 0.28f + (br % 6) * 0.11f, bx = playaX + (float) Math.cos(bAng) * (floorRX * ring), by = playaY + (float) Math.sin(bAng) * (floorRY * ring);
            if ((bx - coreX) * (bx - coreX) + (by - coreY) * (by - coreY) < coreR * coreR * 0.72f) continue;
            drawCraggyRock25D(canvas, paint, bx, by, (5.0f + (br % 5) * 3.2f) * dp, (br % 3 == 0) ? 0xFF3E2723 : rimWallMid, (br % 2 == 0) ? playaCreamCol : kaibabBuffCol, br * 1.3f);
        }
        tempPath.reset(); tempPath.moveTo(craterCX - floorRX * 0.12f, craterCY + rimRY * 0.96f); tempPath.cubicTo(craterCX - floorRX * 0.45f, craterCY + rimRY * 0.72f, craterCX + floorRX * 0.18f, craterCY + rimRY * 0.56f, playaX - floorRX * 0.18f, playaY + floorRY * 0.18f);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(rimWallDark); strokePaint.setStrokeWidth(9f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(alkaliTanCol); strokePaint.setStrokeWidth(5.5f * dp); canvas.drawPath(tempPath, strokePaint);

        float campX = playaX - floorRX * 0.22f, campY = playaY - floorRY * 0.04f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF64748B); subRect.set(campX - 28f * dp, campY - 20f * dp, campX + 28f * dp, campY + 20f * dp); canvas.drawRoundRect(subRect, 5f * dp, 5f * dp, paint);
        strokePaint.setColor(0xFFCBD5E1); strokePaint.setStrokeWidth(5f * dp); canvas.drawLine(campX - 12f * dp, campY - 6f * dp, campX + 10f * dp, campY - 6f * dp, strokePaint);
        for (int d = -1; d <= 1; d += 2) { float dxp = campX + d * 11f * dp, dyp = campY - 6f * dp; paint.setColor(0x55000000); canvas.drawCircle(dxp + 2.5f * dp, dyp + 3f * dp, 9.5f * dp, paint); paint.setColor(0xFFF8FAFC); canvas.drawCircle(dxp, dyp, 9.5f * dp, paint); paint.setColor(0xFF38BDF8); canvas.drawCircle(dxp - 2f * dp, dyp - 2f * dp, 4.2f * dp, paint); }
        float rigX = campX + 6f * dp, rigY = campY + 10f * dp;
        paint.setColor(0xFF0F172A); canvas.drawRect(rigX - 7f * dp, rigY - 7f * dp, rigX + 7f * dp, rigY + 7f * dp, paint);
        strokePaint.setColor(0xFFEF4444); strokePaint.setStrokeWidth(2.4f * dp); canvas.drawLine(rigX - 6f * dp, rigY + 6f * dp, rigX + 14f * dp, rigY - 16f * dp, strokePaint); canvas.drawLine(rigX + 6f * dp, rigY + 6f * dp, rigX + 14f * dp, rigY - 16f * dp, strokePaint);
        paint.setColor(Color.WHITE); canvas.drawCircle(rigX + 14f * dp, rigY - 16f * dp, 2.5f * dp, paint);

        for (int rv = 0; rv < 2; rv++) {
            float rAng = rv * 3.14f + 0.6f, rxp = playaX + (float) Math.cos(rAng) * (floorRX * (0.26f + rv * 0.14f)), ryp = playaY + (float) Math.sin(rAng) * (floorRY * (0.26f + rv * 0.14f));
            canvas.save(); canvas.translate(rxp, ryp); canvas.rotate((float) Math.toDegrees(rAng) + 90f);
            paint.setColor(0x4BFEF08A); tempPath.reset(); tempPath.moveTo(0f, -6f * dp); tempPath.lineTo(-12f * dp, -26f * dp); tempPath.lineTo(12f * dp, -26f * dp); tempPath.close(); canvas.drawPath(tempPath, paint);
            paint.setColor(0x55000000); subRect.set(-6f * dp, -7f * dp, 8f * dp, 9f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
            paint.setColor(0xFF1E293B); canvas.drawRect(-7.5f * dp, -6f * dp, 7.5f * dp, 6f * dp, paint);
            paint.setColor(Color.WHITE); subRect.set(-5.5f * dp, -7.5f * dp, 5.5f * dp, 7.5f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
            paint.setColor(0xFFFACC15); canvas.drawRect(-3.5f * dp, -4.5f * dp, 3.5f * dp, 4.5f * dp, paint); canvas.restore();
        }
        tempPath.reset(); tempPath.moveTo(craterCX - rimRX * 0.48f, craterCY - rimRY * 0.96f); tempPath.quadTo(craterCX + rimRX * 0.06f, craterCY - rimRY * 1.06f, craterCX + rimRX * 0.74f, craterCY - rimRY * 0.72f); tempPath.lineTo(craterCX + rimRX * 0.56f, craterCY - rimRY * 0.28f); tempPath.lineTo(craterCX + rimRX * 0.32f, craterCY - rimRY * 0.36f); tempPath.lineTo(craterCX + rimRX * 0.12f, craterCY - rimRY * 0.26f); tempPath.lineTo(craterCX - rimRX * 0.10f, craterCY - rimRY * 0.34f); tempPath.lineTo(craterCX - rimRX * 0.28f, craterCY - rimRY * 0.62f); tempPath.close();
        paint.setStyle(Paint.Style.FILL); paint.setColor(isSunnyDay ? 0xDC080507 : 0xF0020204); canvas.drawPath(tempPath, paint);
        canvas.restore(); // End bowl clip

        // Rim Crest, Boulders, Visitor Center, Parking Lot & South-East Dirt Trail
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(isSunnyDay ? 0xFFE6B38A : 0xFF64748B); strokePaint.setStrokeWidth(2.6f * dp);
        buildBarringerCraterPath(tempPath, craterCX, craterCY, rimRX, rimRY); canvas.drawPath(tempPath, strokePaint);
        for (int r = 0; r < 84; r++) {
            float[] pt = evalBarringerPoint(r * (Math.PI * 2.0 / 84.0), rimRX, rimRY, 1.00f + (r % 5) * 0.022f);
            drawCraggyRock25D(canvas, paint, craterCX + pt[0], craterCY + pt[1], (3.2f + (r % 5) * 2.0f) * dp, (r % 3 == 0) ? 0xFF3E2723 : rimWallMid, (r % 2 == 0) ? alkaliTanCol : kaibabBuffCol, r * 1.1f);
        }

        float vcX = cx - w * 0.56f, vcY = cy + h * 0.28f;
        tempPath.reset(); tempPath.moveTo(cx - w * 0.45f, cy + h); tempPath.cubicTo(cx - w * 0.38f, cy + h * 0.80f, cx - w * 0.36f, cy + h * 0.58f, vcX + 52f * dp, vcY + 48f * dp);
        strokePaint.setStrokeCap(Paint.Cap.BUTT); strokePaint.setColor(0xFF0F172A); strokePaint.setStrokeWidth(24f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFF334155); strokePaint.setStrokeWidth(19f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFFFACC15); strokePaint.setStrokeWidth(1.5f * dp); strokePaint.setPathEffect(kartDash); canvas.drawPath(tempPath, strokePaint); strokePaint.setPathEffect(null);

        canvas.save(); canvas.translate(vcX + 18f * dp, vcY + 56f * dp); canvas.rotate(-32f);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF0F172A); subRect.set(-56f * dp, -38f * dp, 56f * dp, 38f * dp); canvas.drawRoundRect(subRect, 6f * dp, 6f * dp, paint);
        paint.setColor(0xFF334155); subRect.set(-52f * dp, -34f * dp, 52f * dp, 34f * dp); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        strokePaint.setColor(0xFF94A3B8); strokePaint.setStrokeWidth(1.1f * dp);
        int[] lotCars = { Color.WHITE, 0xFFCBD5E1, 0xFFEF4444, 0xFF38BDF8, 0xFF0F172A, 0xFFFACC15 };
        for (int row = -1; row <= 1; row += 2) {
            float ry = row * 15f * dp; canvas.drawLine(-44f * dp, ry, 44f * dp, ry, strokePaint);
            for (int c = -4; c <= 4; c++) { float sx = c * 9.8f * dp; canvas.drawLine(sx, ry - 6f * dp, sx, ry + 6f * dp, strokePaint); if ((c + row * 3) % 2 == 0) { paint.setColor(lotCars[Math.abs(c * 3 + row) % lotCars.length]); subRect.set(sx + 1.8f * dp, ry - 4.5f * dp, sx + 7.8f * dp, ry + 4.5f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint); } }
        }
        canvas.restore();

        canvas.save(); canvas.translate(vcX, vcY); canvas.rotate(-10f);
        paint.setColor(0x55000000); subRect.set(-50f * dp, -28f * dp, 68f * dp, 20f * dp); canvas.drawRoundRect(subRect, 6f * dp, 6f * dp, paint);
        paint.setColor(0xFFCBD5E1); subRect.set(-44f * dp, -30f * dp, 60f * dp, -6f * dp); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        tempPath.reset(); tempPath.moveTo(-60f * dp, -8f * dp); tempPath.lineTo(-10f * dp, -20f * dp); tempPath.lineTo(14f * dp, -10f * dp); tempPath.lineTo(46f * dp, -24f * dp); tempPath.lineTo(70f * dp, -10f * dp); tempPath.lineTo(64f * dp, 5f * dp); tempPath.lineTo(38f * dp, -6f * dp); tempPath.lineTo(12f * dp, 5f * dp); tempPath.lineTo(-12f * dp, -4f * dp); tempPath.lineTo(-56f * dp, 7f * dp); tempPath.close();
        paint.setColor(0xFFF8FAFC); canvas.drawPath(tempPath, paint); strokePaint.setColor(0xFF94A3B8); strokePaint.setStrokeWidth(1.5f * dp); canvas.drawPath(tempPath, strokePaint);
        paint.setColor(0xFF9C4A2D); subRect.set(-30f * dp, 0f, 4f * dp, 19f * dp); canvas.drawRoundRect(subRect, 2.5f * dp, 2.5f * dp, paint);
        paint.setColor(0xFFB85D3B); subRect.set(8f * dp, -2f * dp, 34f * dp, 15f * dp); canvas.drawRoundRect(subRect, 2.5f * dp, 2.5f * dp, paint);
        paint.setColor(0xFFE2E8F0); canvas.drawCircle(18f * dp, 19f * dp, 11.5f * dp, paint); paint.setColor(0xFF64748B); canvas.drawCircle(18f * dp, 19f * dp, 7.5f * dp, paint); canvas.restore();

        tempPath.reset(); tempPath.moveTo(cx + w * 0.34f, cy + h * 0.56f); tempPath.cubicTo(cx + w * 0.64f, cy + h * 0.60f, cx + w * 0.78f, cy + h * 0.80f, cx + w * 0.66f, cy + h * 0.90f); tempPath.quadTo(cx + w * 0.54f, cy + h * 0.96f, cx + w * 0.62f, cy + h);
        strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setColor(rimWallMid); strokePaint.setStrokeWidth(11f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(alkaliTanCol); strokePaint.setStrokeWidth(7f * dp); canvas.drawPath(tempPath, strokePaint);
        float jx = cx + w * 0.54f, jy = cy + h * 0.72f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFF59E0B); subRect.set(jx - 7f * dp, jy - 4.5f * dp, jx + 7f * dp, jy + 4.5f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        paint.setColor(Color.WHITE); canvas.drawRect(jx - 4f * dp, jy - 3.5f * dp, jx + 2f * dp, jy + 3.5f * dp, paint);

        canvas.restore();
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF3E2723); strokePaint.setStrokeWidth(3.6f * dp);
        subRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(subRect, 38f * dp, 38f * dp, strokePaint);
    }

    private void drawCraggyRock25D(Canvas canvas, Paint paint, float rx, float ry, float rad, int baseCol, int highlightCol, float seed) {
        paint.setStyle(Paint.Style.FILL);
        tempPath.reset();
        for (int v = 0; v < 7; v++) { double a = v * (Math.PI * 2.0 / 7.0) + seed; float rM = rad * (0.76f + 0.28f * (float) Math.sin(v * 2.7f + seed)); float px = rx + 2.5f * dp + (float) Math.cos(a) * rM, py = ry + 3.0f * dp + (float) Math.sin(a) * (rM * 0.85f); if (v == 0) tempPath.moveTo(px, py); else tempPath.lineTo(px, py); }
        tempPath.close(); paint.setColor(0x55000000); canvas.drawPath(tempPath, paint);
        tempPath.reset();
        for (int v = 0; v < 7; v++) { double a = v * (Math.PI * 2.0 / 7.0) + seed; float rM = rad * (0.76f + 0.28f * (float) Math.sin(v * 2.7f + seed)); float px = rx + (float) Math.cos(a) * rM, py = ry + (float) Math.sin(a) * (rM * 0.85f); if (v == 0) tempPath.moveTo(px, py); else tempPath.lineTo(px, py); }
        tempPath.close(); paint.setColor(baseCol); canvas.drawPath(tempPath, paint);
        tempPath.reset();
        for (int v = 0; v < 7; v++) { double a = v * (Math.PI * 2.0 / 7.0) + seed + 0.3; float rM = rad * 0.56f * (0.78f + 0.25f * (float) Math.cos(v * 2.3f + seed)); float px = (rx - rad * 0.16f) + (float) Math.cos(a) * rM, py = (ry - rad * 0.16f) + (float) Math.sin(a) * (rM * 0.82f); if (v == 0) tempPath.moveTo(px, py); else tempPath.lineTo(px, py); }
        tempPath.close(); paint.setColor(highlightCol); canvas.drawPath(tempPath, paint);
    }

    private void drawTectonicMagmaRift(Canvas canvas, Paint paint, Paint strokePaint, float startX, float startY, float baseAng, float length, float bend, float maxHalfW, float pulse) {
        int segs = 6; float[] cxPts = new float[segs + 1], cyPts = new float[segs + 1]; cxPts[0] = startX; cyPts[0] = startY;
        for (int i = 1; i <= segs; i++) { float t = i / (float) segs; double a = baseAng + bend * t + ((i % 2 == 0) ? 1f : -1f) * 0.14f * (1f - t * 0.5f); cxPts[i] = startX + (float) Math.cos(a) * (length * t); cyPts[i] = startY + (float) Math.sin(a) * (length * t * 0.82f); }
        float sN = (float) -Math.sin(baseAng), cN = (float) Math.cos(baseAng);
        tempPath.reset();
        for (int i = 0; i <= segs; i++) { float wf = (1f - i / (float) segs) * maxHalfW; if (i == 0) tempPath.moveTo(cxPts[i] + sN * wf, cyPts[i] + cN * wf); else tempPath.lineTo(cxPts[i] + sN * wf, cyPts[i] + cN * wf); }
        for (int i = segs; i >= 0; i--) { float wf = (1f - i / (float) segs) * maxHalfW; tempPath.lineTo(cxPts[i] - sN * wf, cyPts[i] - cN * wf); }
        tempPath.close(); paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF1F0B06); canvas.drawPath(tempPath, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < segs; i++) {
            float wf = 1f - (i / (float) segs) * 0.78f;
            strokePaint.setColor(Color.argb((int) (185 + pulse * 70), 234, 88, 12)); strokePaint.setStrokeWidth(maxHalfW * 0.95f * wf); canvas.drawLine(cxPts[i], cyPts[i], cxPts[i + 1], cyPts[i + 1], strokePaint);
            strokePaint.setColor(Color.argb((int) (160 + pulse * 95), 254, 240, 138)); strokePaint.setStrokeWidth(maxHalfW * 0.36f * wf); canvas.drawLine(cxPts[i], cyPts[i], cxPts[i + 1], cyPts[i + 1], strokePaint);
        }
        double forkAng = baseAng + (bend > 0 ? -0.65 : 0.65); float fx = cxPts[2] + (float) Math.cos(forkAng) * (length * 0.38f), fy = cyPts[2] + (float) Math.sin(forkAng) * (length * 0.32f);
        strokePaint.setColor(0xFF1F0B06); strokePaint.setStrokeWidth(maxHalfW * 0.70f); canvas.drawLine(cxPts[2], cyPts[2], fx, fy, strokePaint);
        strokePaint.setColor(0xFFF97316); strokePaint.setStrokeWidth(maxHalfW * 0.35f); canvas.drawLine(cxPts[2], cyPts[2], fx, fy, strokePaint);
    }

    private void buildOrganicFloorContourPath(Path out, float cx, float cy, float rx, float ry, float seed) {
        out.reset();
        for (int i = 0; i < 72; i++) {
            double t = i * (Math.PI * 2.0 / 72.0), r = 0.90 + 0.065 * Math.cos(3.0 * t + seed) + 0.050 * Math.sin(5.0 * t - seed * 0.7) + 0.035 * Math.cos(8.0 * t + seed * 1.3) + 0.020 * Math.sin(13.0 * t);
            float px = cx + (float) (rx * r * Math.cos(t)), py = cy + (float) (ry * r * Math.sin(t)); if (i == 0) out.moveTo(px, py); else out.lineTo(px, py);
        }
        out.close();
    }

    private float[] evalBarringerPoint(double t, float rx, float ry, float scale) {
        double uAng = t + 0.13962634, r = 0.92 + 0.068 * Math.cos(4.0 * uAng) + 0.026 * Math.sin(3.0 * t + 0.4) + 0.019 * Math.cos(7.0 * t - 0.8) + 0.012 * Math.sin(13.0 * t) + 0.008 * Math.cos(21.0 * t + 1.1);
        return new float[]{ (float) (rx * scale * r * Math.cos(t)), (float) (ry * scale * r * Math.sin(t)) };
    }

    private void buildBarringerCraterPath(Path out, float cx, float cy, float rx, float ry) {
        out.reset();
        for (int i = 0; i < 120; i++) { float[] pt = evalBarringerPoint(i * (Math.PI * 2.0 / 120.0), rx, ry, 1.0f); if (i == 0) out.moveTo(cx + pt[0], cy + pt[1]); else out.lineTo(cx + pt[0], cy + pt[1]); }
        out.close();
    }

    private void buildEjectaBlanketPath(Path out, float cx, float cy, float rx, float ry, float phaseOff) {
        out.reset();
        for (int i = 0; i < 96; i++) {
            double t = i * (Math.PI * 2.0 / 96.0), r = 0.90 + 0.08 * Math.cos(4.0 * t + phaseOff) + 0.06 * Math.sin(5.0 * t - phaseOff) + 0.04 * Math.cos(9.0 * t + 0.7) + 0.025 * Math.sin(17.0 * t);
            float px = cx + (float) (rx * r * Math.cos(t)), py = cy + (float) (ry * r * Math.sin(t)); if (i == 0) out.moveTo(px, py); else out.lineTo(px, py);
        }
        out.close();
    }

    private void drawSeveredRoadStub(Canvas canvas, Paint paint, Paint strokePaint, float edgeX, float edgeY, float roadW, float stubLen, float rotDeg, float starPhase) {
        canvas.save(); canvas.translate(edgeX, edgeY); canvas.rotate(rotDeg); float hw = roadW * 0.5f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(sidewalkColor); canvas.drawRect(-hw - 14f * dp, 0f, hw + 14f * dp, stubLen * 0.78f, paint);
        paint.setColor(roadAsphaltColor); canvas.drawRect(-hw, 0f, hw, stubLen * 0.85f, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF0F172A); strokePaint.setStrokeWidth(2.2f * dp);
        for (int c = -2; c <= 2; c++) { float cxO = c * (hw * 0.36f); canvas.drawLine(cxO, stubLen * 0.35f, cxO + (c % 2 == 0 ? 9f : -9f) * dp, stubLen * 0.78f, strokePaint); }
        paint.setColor(0xFF3B1B10); subRect.set(-hw * 1.28f, stubLen * 0.54f, hw * 1.28f, stubLen * 1.16f); canvas.drawOval(subRect, paint);
        paint.setColor(0xFF9C5230); subRect.set(-hw * 1.12f, stubLen * 0.66f, hw * 1.12f, stubLen * 1.24f); canvas.drawOval(subRect, paint);
        boolean blink = ((int) (starPhase * 7f)) % 2 == 0;
        for (int b = -1; b <= 1; b++) {
            float bx = b * (hw * 0.56f), by = stubLen * 0.42f;
            paint.setColor(0xFFFACC15); subRect.set(bx - 12f * dp, by - 3.5f * dp, bx + 12f * dp, by + 3.5f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);
            paint.setColor(0xFF0F172A); canvas.drawRect(bx - 5f * dp, by - 3.5f * dp, bx + 5f * dp, by + 3.5f * dp, paint);
            paint.setColor(blink ? 0xFFEF4444 : 0xFF38BDF8); canvas.drawCircle(bx, by - 4.8f * dp, 3.0f * dp, paint);
        }
        canvas.restore();
    }

    // ==================== LANDMARK 11: ACTIVE STRATOVOLCANO (10x MEGA-ZONE) ====================
    private void drawDetailedVolcano25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        int ashAbyssCol = 0xFF0B0C10, basaltDeepCol = isSunnyDay ? 0xFF14171F : 0xFF0D0F14, basaltMidCol = isSunnyDay ? 0xFF1E232E : 0xFF151922;
        int basaltLightCol = isSunnyDay ? 0xFF2E3545 : 0xFF222733, basaltSlateRim = isSunnyDay ? 0xFF3E4759 : 0xFF2C3340, scorchedRedCol = 0xFF2A120C;
        float pulseFast = 0.5f + 0.5f * (float) Math.sin(starPhase * 5.2f), pulseSlow = 0.5f + 0.5f * (float) Math.sin(starPhase * 2.1f);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x77000000); subRect.set(cx - w + 16f * dp, cy - h + 18f * dp, cx + w + 16f * dp, cy + h + 18f * dp); canvas.drawRoundRect(subRect, 38f * dp, 38f * dp, paint);
        tempRect.set(cx - w, cy - h, cx + w, cy + h); paint.setColor(ashAbyssCol); canvas.drawRoundRect(tempRect, 38f * dp, 38f * dp, paint);
        canvas.save(); tempPath.reset(); tempPath.addRoundRect(tempRect, 38f * dp, 38f * dp, Path.Direction.CW); canvas.clipPath(tempPath);

        float volCX = cx - w * 0.02f, volCY = cy - h * 0.02f, coneRX = w * 0.78f, coneRY = h * 0.74f, calRX = w * 0.36f, calRY = h * 0.28f;
        buildVolcanicFlowPath(tempPath, cx, cy, w * 0.96f, h * 0.95f, 0.5f); paint.setColor(basaltDeepCol); canvas.drawPath(tempPath, paint);
        buildVolcanicFlowPath(tempPath, volCX, volCY, coneRX * 1.18f, coneRY * 1.18f, 1.7f); paint.setColor(basaltMidCol); canvas.drawPath(tempPath, paint);

        float[] sevOff = { -gridStep * 0.5f, gridStep * 0.5f };
        for (float ro : sevOff) {
            drawLavaEngulfedRoadStub(canvas, paint, strokePaint, cx + ro, cy - h, 140f * dp, 140f * dp, 0f, starPhase);
            drawLavaEngulfedRoadStub(canvas, paint, strokePaint, cx + ro, cy + h, 140f * dp, 140f * dp, 180f, starPhase);
            drawLavaEngulfedRoadStub(canvas, paint, strokePaint, cx - w, cy + ro, 140f * dp, 140f * dp, 270f, starPhase);
            drawLavaEngulfedRoadStub(canvas, paint, strokePaint, cx + w, cy + ro, 140f * dp, 140f * dp, 90f, starPhase);
        }

        // Layered Pahoehoe Shield, 120 3D Basalt Ridges & Ropy Rock Folds
        float[] shieldScales = { 1.06f, 0.92f, 0.78f }; int[] shieldCols = { basaltDeepCol, basaltMidCol, basaltLightCol };
        for (int s = 0; s < 3; s++) {
            paint.setStyle(Paint.Style.FILL);
            buildVolcanicFlowPath(tempPath, volCX + 12f * dp, volCY + 14f * dp, coneRX * shieldScales[s], coneRY * shieldScales[s], s * 1.9f); paint.setColor(0x55000000); canvas.drawPath(tempPath, paint);
            buildVolcanicFlowPath(tempPath, volCX, volCY, coneRX * shieldScales[s], coneRY * shieldScales[s], s * 1.9f); paint.setColor(shieldCols[s]); canvas.drawPath(tempPath, paint);
        }
        double dAng = (Math.PI * 2.0) / 120.0;
        for (int i = 0; i < 120; i++) {
            double a1 = i * dAng, aMid = (i + 0.5) * dAng, a2 = (i + 1.0) * dAng;
            float[] rim1 = evalCalderaRimPoint(a1, calRX, calRY, 1.04f), rim2 = evalCalderaRimPoint(a2, calRX, calRY, 1.04f), midM = evalCalderaRimPoint(aMid, coneRX, coneRY, 0.62f + (i % 4) * 0.045f);
            float toeR = 0.94f + (i % 5) * 0.04f; float[] toe1 = evalCalderaRimPoint(a1, coneRX, coneRY, toeR), toe2 = evalCalderaRimPoint(a2, coneRX, coneRY, toeR);
            float nwL = (float) Math.cos(aMid + 2.25);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor((nwL > 0.1f) ? basaltSlateRim : ((i % 2 == 0) ? basaltLightCol : basaltMidCol)); tempPath.reset(); tempPath.moveTo(volCX + rim1[0], volCY + rim1[1]); tempPath.lineTo(volCX + rim2[0], volCY + rim2[1]); tempPath.lineTo(volCX + midM[0], volCY + midM[1]); tempPath.close(); canvas.drawPath(tempPath, paint);
            paint.setColor((nwL > 0.1f) ? basaltMidCol : basaltDeepCol); tempPath.reset(); tempPath.moveTo(volCX + rim2[0], volCY + rim2[1]); tempPath.lineTo(volCX + toe2[0], volCY + toe2[1]); tempPath.lineTo(volCX + midM[0], volCY + midM[1]); tempPath.close(); canvas.drawPath(tempPath, paint);
            strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(ashAbyssCol); strokePaint.setAlpha(190); strokePaint.setStrokeWidth((1.8f + (i % 3) * 1.1f) * dp); canvas.drawLine(volCX + rim1[0], volCY + rim1[1], volCX + toe1[0], volCY + toe1[1], strokePaint);
        }
        strokePaint.setAlpha(255); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        for (int rf = 0; rf < 84; rf++) {
            double rAng = rf * (Math.PI * 2.0 / 84.0) + (rf % 3) * 0.08; float[] pc = evalCalderaRimPoint(rAng, calRX, calRY, 1.14f + (rf % 7) * 0.15f);
            float arcW = (18f + (rf % 5) * 7f) * dp; canvas.save(); canvas.translate(volCX + pc[0], volCY + pc[1]); canvas.rotate((float) Math.toDegrees(rAng) + 90f);
            for (int fold = 0; fold < 3; fold++) { float fy = fold * 4.5f * dp; strokePaint.setColor((fold % 2 == 0) ? basaltSlateRim : ashAbyssCol); strokePaint.setAlpha(185); strokePaint.setStrokeWidth(2.4f * dp); subRect.set(-arcW, fy - 6f * dp, arcW, fy + 6f * dp); canvas.drawArc(subRect, 200f, 140f, false, strokePaint); }
            canvas.restore();
        }
        strokePaint.setAlpha(255);

        // Glowing Outer Surface Lava Fractures & 3 Parasitic Fumarole Vents
        float[][] outerLava = { { -2.55f, 2.15f, -0.35f }, { -2.10f, 1.95f, 0.28f }, { -1.45f, 1.80f, -0.22f }, { -0.75f, 1.85f, 0.25f }, { 2.65f, 1.90f, 0.30f }, { 1.85f, 1.75f, -0.26f } };
        for (float[] ols : outerLava) { float[] sp = evalCalderaRimPoint(ols[0], calRX, calRY, 1.02f); drawSlopeLavaStream(canvas, paint, strokePaint, volCX + sp[0], volCY + sp[1], ols[0], calRX * ols[1], ols[2], 14f * dp, pulseFast); }
        float[][] parVents = { { -0.64f, -0.52f, 44f }, { 0.66f, -0.44f, 38f }, { -0.58f, 0.54f, 42f } };
        for (int pv = 0; pv < parVents.length; pv++) {
            float vx = cx + parVents[pv][0] * w, vy = cy + parVents[pv][1] * h, vr = parVents[pv][2] * dp;
            drawCraggyRock25D(canvas, paint, vx, vy, vr, basaltDeepCol, basaltSlateRim, pv * 2.1f);
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF180704); canvas.drawCircle(vx, vy, vr * 0.48f, paint);
            paint.setColor(0xFFEA580C); canvas.drawCircle(vx, vy, (vr * 0.28f) + pulseFast * 3f * dp, paint); paint.setColor(0xFFFEF08A); canvas.drawCircle(vx, vy, vr * 0.14f, paint);
        }

        // Abyssal Caldera Throat, Wall Cascades, Molten Magma Lake, Veins & Churning Vortex
        buildCalderaPath(tempPath, volCX, volCY, calRX * 1.08f, calRY * 1.08f); paint.setStyle(Paint.Style.FILL); paint.setColor(scorchedRedCol); canvas.drawPath(tempPath, paint);
        canvas.save(); buildCalderaPath(tempPath, volCX, volCY, calRX, calRY); canvas.clipPath(tempPath);
        paint.setColor(0xFF0D0403); canvas.drawRect(volCX - calRX, volCY - calRY, volCX + calRX, volCY + calRY, paint);
        float[] iwSc = { 0.94f, 0.86f, 0.78f }; int[] iwCols = { 0xFF1C0806, 0xFF2E0B07, 0xFF471109 };
        for (int iw = 0; iw < 3; iw++) { buildCalderaPath(tempPath, volCX + iw * 4f * dp, volCY + (iw + 1) * 9f * dp, calRX * iwSc[iw], calRY * iwSc[iw]); paint.setColor(iwCols[iw]); canvas.drawPath(tempPath, paint); }

        float[][] cascades = { { -2.35f, 0.96f, 0.52f, 0.12f }, { -2.12f, 0.96f, 0.48f, -0.10f }, { -1.65f, 0.95f, 0.56f, 0.08f }, { -0.45f, 0.96f, 0.50f, -0.14f }, { -0.15f, 0.98f, 0.44f, 0.10f }, { 0.22f, 0.96f, 0.46f, -0.08f }, { 2.55f, 0.94f, 0.54f, 0.11f } };
        for (float[] wc : cascades) drawInnerWallLavaCascade(canvas, paint, strokePaint, volCX, volCY, calRX, calRY, wc[0], wc[1], wc[2], wc[3], pulseFast);

        float lakeCX = volCX + calRX * 0.06f, lakeCY = volCY + calRY * 0.14f, lakeRX = calRX * 0.78f, lakeRY = calRY * 0.72f;
        buildCalderaPath(tempPath, lakeCX, lakeCY, lakeRX, lakeRY);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(lakeCX, lakeCY + lakeRY * 0.12f, Math.max(lakeRX, lakeRY), new int[]{ Color.WHITE, 0xFFFEF08A, 0xFFFACC15, 0xFFF97316, 0xFFDC2626, 0xFF7F1D1D, 0xFF280705 }, new float[]{ 0f, 0.16f + pulseFast * 0.05f, 0.34f, 0.56f, 0.76f, 0.90f, 1f }, Shader.TileMode.CLAMP));
        canvas.drawPath(tempPath, paint); paint.setShader(null);

        for (int p = 0; p < 14; p++) {
            double pAng = p * (Math.PI * 2.0 / 14.0); float pDist = 0.42f + (p % 3) * 0.18f;
            buildVolcanicFlowPath(tempPath, lakeCX + (float) Math.cos(pAng) * (lakeRX * pDist), lakeCY + (float) Math.sin(pAng) * (lakeRY * pDist), lakeRX * (0.18f + (p % 4) * 0.04f), lakeRY * (0.12f + (p % 3) * 0.03f), p * 1.3f);
            paint.setColor((p % 2 == 0) ? 0xAA2A0805 : 0x99450A0A); canvas.drawPath(tempPath, paint);
        }
        drawCalderaMagmaVeins(canvas, strokePaint, lakeCX, lakeCY, lakeRX * 0.90f, lakeRY * 0.85f, starPhase, pulseFast);
        drawChurningMagmaVortex(canvas, paint, strokePaint, lakeCX + lakeRX * 0.04f, lakeCY + lakeRY * 0.10f, Math.min(lakeRX, lakeRY) * 0.58f, starPhase, pulseFast);
        canvas.restore(); // End caldera clip

        // Breached SE Lava River, Rim Monoliths, Volcanic Bombs, Vulcanology Outpost & Pyroclastic Plume
        drawBreachedRimLavaRiver(canvas, paint, strokePaint, volCX, volCY, calRX, calRY, coneRX, coneRY, starPhase, pulseFast);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(Color.argb((int) (180 + pulseFast * 75), 249, 115, 22)); strokePaint.setStrokeWidth(4.5f * dp);
        buildCalderaPath(tempPath, volCX, volCY, calRX, calRY); canvas.drawPath(tempPath, strokePaint);
        for (int r = 0; r < 72; r++) {
            double ang = r * (Math.PI * 2.0 / 72.0); if (ang > 0.38 && ang < 0.88) continue;
            float[] pt = evalCalderaRimPoint(ang, calRX, calRY, 1.02f + (r % 3) * 0.025f);
            float cragR = (10f + (r % 5) * 5.5f) * dp * ((Math.abs(ang - 0.15) < 0.22 || Math.abs(ang - 2.85) < 0.25) ? 1.65f : 1f);
            drawCraggyRock25D(canvas, paint, volCX + pt[0], volCY + pt[1], cragR, (r % 2 == 0) ? basaltDeepCol : ashAbyssCol, (Math.cos(ang + 2.2) > 0) ? basaltSlateRim : basaltLightCol, r * 1.3f);
            if (r % 2 == 0) { float[] inPt = evalCalderaRimPoint(ang, calRX, calRY, 0.96f); paint.setStyle(Paint.Style.FILL); paint.setColor(0xC8EF4444); canvas.drawCircle(volCX + inPt[0], volCY + inPt[1], 3.5f * dp, paint); }
        }
        for (int vb = 0; vb < 36; vb++) {
            double bAng = vb * 2.39996; float df = 1.18f + (vb % 7) * 0.14f, bx = volCX + (float) Math.cos(bAng) * (calRX * df), by = volCY + (float) Math.sin(bAng) * (calRY * df);
            drawCraggyRock25D(canvas, paint, bx, by, (4.5f + (vb % 4) * 2.5f) * dp, ashAbyssCol, basaltLightCol, vb * 1.7f);
            if (vb % 3 == 0) { paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFF97316); canvas.drawCircle(bx - 1f * dp, by - 1f * dp, 2.2f * dp, paint); }
        }
        float campX = cx - w * 0.62f, campY = cy + h * 0.56f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF334155); subRect.set(campX - 46f * dp, campY - 32f * dp, campX + 46f * dp, campY + 32f * dp); canvas.drawRoundRect(subRect, 8f * dp, 8f * dp, paint);
        paint.setColor(0xFFE2E8F0); canvas.drawCircle(campX - 18f * dp, campY - 8f * dp, 12f * dp, paint); canvas.drawCircle(campX + 8f * dp, campY - 10f * dp, 10f * dp, paint);
        paint.setColor(0xFFEA580C); subRect.set(campX - 24f * dp, campY + 8f * dp, campX + 14f * dp, campY + 22f * dp); canvas.drawRoundRect(subRect, 3f * dp, 3f * dp, paint);
        paint.setColor(0xFFFACC15); subRect.set(campX + 22f * dp, campY - 4f * dp, campX + 38f * dp, campY + 6f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);
        subRect.set(campX + 22f * dp, campY + 10f * dp, campX + 38f * dp, campY + 20f * dp); canvas.drawRoundRect(subRect, 2f * dp, 2f * dp, paint);

        drawVolcanicPyroclasticPlume(canvas, paint, strokePaint, volCX - calRX * 0.42f, volCY - calRY * 0.72f, w * 0.34f, starPhase, pulseFast);
        drawVolcanicPyroclasticPlume(canvas, paint, strokePaint, volCX + calRX * 0.56f, volCY - calRY * 0.42f, w * 0.16f, starPhase + 2.4f, pulseSlow);

        canvas.restore();
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF7F1D1D); strokePaint.setStrokeWidth(3.8f * dp);
        subRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(subRect, 38f * dp, 38f * dp, strokePaint);
    }

    private void drawChurningMagmaVortex(Canvas canvas, Paint paint, Paint strokePaint, float vx, float vy, float maxR, float starPhase, float pulse) {
        canvas.save(); canvas.translate(vx, vy); canvas.rotate(starPhase * 8f);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        for (int arm = 0; arm < 4; arm++) {
            double armOff = arm * (Math.PI * 0.5); tempPath.reset();
            for (int s = 0; s <= 36; s++) { float t = s / 36f; double th = armOff + t * Math.PI * 3.2 + Math.sin(t * 6.0 + starPhase) * 0.18; float px = (float) Math.cos(th) * (t * maxR), py = (float) Math.sin(th) * (t * maxR * 0.82f); if (s == 0) tempPath.moveTo(px, py); else tempPath.lineTo(px, py); }
            strokePaint.setColor(0x88450A0A); strokePaint.setStrokeWidth(8.5f * dp); canvas.drawPath(tempPath, strokePaint);
            strokePaint.setColor(Color.argb((int) (200 + pulse * 55), 249, 115, 22)); strokePaint.setStrokeWidth(5.0f * dp); canvas.drawPath(tempPath, strokePaint);
            strokePaint.setColor(Color.argb((int) (180 + pulse * 75), 254, 240, 138)); strokePaint.setStrokeWidth(2.2f * dp); canvas.drawPath(tempPath, strokePaint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFACC15); subRect.set(-maxR * 0.22f, -maxR * 0.18f, maxR * 0.22f, maxR * 0.18f); canvas.drawOval(subRect, paint);
        paint.setColor(Color.WHITE); subRect.set(-maxR * 0.10f, -maxR * 0.08f, maxR * 0.10f, maxR * 0.08f); canvas.drawOval(subRect, paint); canvas.restore();
    }

    private void drawCalderaMagmaVeins(Canvas canvas, Paint strokePaint, float cx, float cy, float rx, float ry, float starPhase, float pulse) {
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setStrokeJoin(Paint.Join.ROUND);
        for (int v = 0; v < 12; v++) {
            double baseAng = v * (Math.PI * 2.0 / 12.0) + 0.2;
            float curX = cx + (float) Math.cos(baseAng) * (rx * 0.18f), curY = cy + (float) Math.sin(baseAng) * (ry * 0.18f), midX = curX, midY = curY;
            tempPath.reset(); tempPath.moveTo(curX, curY);
            for (int s = 1; s <= 5; s++) {
                float t = 0.18f + (s / 5f) * 0.78f; double a = baseAng + ((s + v) % 2 == 0 ? 1f : -1f) * 0.16f;
                curX = cx + (float) Math.cos(a) * (rx * t); curY = cy + (float) Math.sin(a) * (ry * t); tempPath.lineTo(curX, curY);
                if (s == 2) { midX = curX; midY = curY; }
            }
            strokePaint.setColor(0xBEB91C1C); strokePaint.setStrokeWidth(6.0f * dp); canvas.drawPath(tempPath, strokePaint);
            strokePaint.setColor(Color.argb((int) (195 + pulse * 60), 249, 115, 22)); strokePaint.setStrokeWidth(3.2f * dp); canvas.drawPath(tempPath, strokePaint);
            strokePaint.setColor(Color.argb((int) (165 + pulse * 90), 254, 240, 138)); strokePaint.setStrokeWidth(1.4f * dp); canvas.drawPath(tempPath, strokePaint);
            double forkAng = baseAng + ((v % 2 == 0) ? 0.55 : -0.55); float fx = midX + (float) Math.cos(forkAng) * (rx * 0.28f), fy = midY + (float) Math.sin(forkAng) * (ry * 0.28f);
            strokePaint.setColor(0xFFEA580C); strokePaint.setStrokeWidth(2.4f * dp); canvas.drawLine(midX, midY, fx, fy, strokePaint);
            strokePaint.setColor(0xFFFEF08A); strokePaint.setStrokeWidth(1.0f * dp); canvas.drawLine(midX, midY, fx, fy, strokePaint);
        }
    }

    private void drawInnerWallLavaCascade(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float calRX, float calRY, float ang, float startSc, float endSc, float wiggle, float pulse) {
        tempPath.reset(); float firstX = 0f, firstY = 0f, lastX = 0f, lastY = 0f;
        for (int s = 0; s <= 5; s++) {
            float t = s / 5f; float[] pt = evalCalderaRimPoint(ang + Math.sin(t * Math.PI * 2.0) * wiggle, calRX, calRY, startSc - t * (startSc - endSc));
            float px = cx + pt[0], py = cy + pt[1] + t * 14f * dp;
            if (s == 0) { tempPath.moveTo(px, py); firstX = px; firstY = py; } else tempPath.lineTo(px, py);
            if (s == 5) { lastX = px; lastY = py; }
        }
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setColor(0xBE991B1B); strokePaint.setStrokeWidth(11f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(Color.argb((int) (200 + pulse * 55), 249, 115, 22)); strokePaint.setStrokeWidth(6.5f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFFFEF08A); strokePaint.setStrokeWidth(2.8f * dp); canvas.drawPath(tempPath, strokePaint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFFACC15); canvas.drawCircle(lastX, lastY, 5.5f * dp, paint); paint.setColor(Color.WHITE); canvas.drawCircle(firstX, firstY, 2.5f * dp, paint);
    }

    private void drawBreachedRimLavaRiver(Canvas canvas, Paint paint, Paint strokePaint, float volCX, float volCY, float calRX, float calRY, float coneRX, float coneRY, float starPhase, float pulse) {
        float[] sP = evalCalderaRimPoint(0.62, calRX, calRY, 0.88f), mP = evalCalderaRimPoint(0.70, coneRX, coneRY, 0.72f), eP = evalCalderaRimPoint(0.57, coneRX, coneRY, 1.08f);
        float sx = volCX + sP[0], sy = volCY + sP[1], mx = volCX + mP[0], my = volCY + mP[1], ex = volCX + eP[0], ey = volCY + eP[1];
        tempPath.reset(); tempPath.moveTo(sx, sy); tempPath.quadTo(mx, my, ex, ey);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setColor(0xFF140705); strokePaint.setStrokeWidth(48f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFF991B1B); strokePaint.setStrokeWidth(36f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFFF97316); strokePaint.setStrokeWidth(24f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(Color.argb((int) (210 + pulse * 45), 254, 240, 138)); strokePaint.setStrokeWidth(12f * dp); canvas.drawPath(tempPath, strokePaint);
        paint.setStyle(Paint.Style.FILL);
        for (int k = 0; k < 7; k++) {
            float prog = (k / 7.0f + 0.08f) % 1.0f, inv = 1f - prog;
            float lx = inv * inv * sx + 2f * inv * prog * mx + prog * prog * ex, ly = inv * inv * sy + 2f * inv * prog * my + prog * prog * ey, rad = ((k % 2 == 0) ? 5.5f : 3.5f) * dp;
            paint.setColor((k % 2 == 0) ? 0xFF27100B : Color.WHITE); subRect.set(lx - rad * 1.4f, ly - rad, lx + rad * 1.4f, ly + rad); canvas.drawOval(subRect, paint);
        }
        buildVolcanicFlowPath(tempPath, ex, ey, 46f * dp, 34f * dp, 2.4f); paint.setColor(0xFF7F1D1D); canvas.drawPath(tempPath, paint);
        buildVolcanicFlowPath(tempPath, ex - 4f * dp, ey - 4f * dp, 32f * dp, 24f * dp, 1.1f); paint.setColor(0xFFF97316); canvas.drawPath(tempPath, paint);
        paint.setColor(0xFFFEF08A); canvas.drawCircle(ex - 6f * dp, ey - 5f * dp, 10f * dp, paint);
    }

    private void drawSlopeLavaStream(Canvas canvas, Paint paint, Paint strokePaint, float startX, float startY, float baseAng, float length, float bend, float startW, float pulse) {
        int segs = 6; float[] px = new float[segs + 1], py = new float[segs + 1]; px[0] = startX; py[0] = startY;
        for (int i = 1; i <= segs; i++) { float t = i / (float) segs; double a = baseAng + bend * t + Math.sin(t * Math.PI * 2.5) * 0.14; px[i] = startX + (float) Math.cos(a) * (length * t); py[i] = startY + (float) Math.sin(a) * (length * t * 0.84f); }
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < segs; i++) {
            float wf = 1f - (i / (float) segs) * 0.72f;
            strokePaint.setColor(0xFF2A0A06); strokePaint.setStrokeWidth(startW * wf); canvas.drawLine(px[i], py[i], px[i + 1], py[i + 1], strokePaint);
            strokePaint.setColor(Color.argb((int) (185 + pulse * 70), 234, 88, 12)); strokePaint.setStrokeWidth(startW * 0.52f * wf); canvas.drawLine(px[i], py[i], px[i + 1], py[i + 1], strokePaint);
            strokePaint.setColor(Color.argb((int) (160 + pulse * 95), 254, 240, 138)); strokePaint.setStrokeWidth(startW * 0.22f * wf); canvas.drawLine(px[i], py[i], px[i + 1], py[i + 1], strokePaint);
        }
    }

    private void drawVolcanicPyroclasticPlume(Canvas canvas, Paint paint, Paint strokePaint, float ventX, float ventY, float maxSpan, float starPhase, float pulse) {
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 14; i++) {
            float p = ((starPhase * 0.18f) + (i / 14f)) % 1.0f;
            float dx = ventX - p * maxSpan * 0.85f + (float) Math.sin(p * 5f + i) * 14f * dp, dy = ventY - p * maxSpan * 0.72f + (float) Math.cos(p * 4f + i) * 10f * dp, rad = (18f + p * 54f) * dp;
            int alpha = Math.max(0, Math.round((1f - p * 0.75f) * 215f));
            paint.setColor(Color.argb(Math.min(110, alpha / 2), 0, 0, 0)); canvas.drawCircle(dx + 14f * dp, dy + 18f * dp, rad * 1.05f, paint);
            if (p < 0.45f) { paint.setColor(Color.argb(Math.max(0, Math.round((0.45f - p) * 260f)), 234, 88, 12)); canvas.drawCircle(dx + 4f * dp, dy + 6f * dp, rad * 0.92f, paint); }
            paint.setColor(Color.argb(alpha, 148, 163, 184)); canvas.drawCircle(dx, dy, rad, paint);
            paint.setColor(Color.argb(alpha, 226, 232, 240)); canvas.drawCircle(dx - rad * 0.18f, dy - rad * 0.18f, rad * 0.74f, paint);
            paint.setColor(Color.argb(alpha, 248, 250, 252)); canvas.drawCircle(dx - rad * 0.28f, dy - rad * 0.28f, rad * 0.45f, paint);
        }
        paint.setAlpha(255);
    }

    private float[] evalCalderaRimPoint(double t, float rx, float ry, float scale) {
        double r = 0.90 + 0.075 * Math.cos(3.0 * t + 0.4) + 0.055 * Math.sin(5.0 * t - 0.6) + 0.038 * Math.cos(8.0 * t + 1.1) + 0.022 * Math.sin(13.0 * t);
        return new float[]{ (float) (rx * scale * r * Math.cos(t)), (float) (ry * scale * r * Math.sin(t)) };
    }

    private void buildCalderaPath(Path out, float cx, float cy, float rx, float ry) {
        out.reset();
        for (int i = 0; i < 96; i++) { float[] pt = evalCalderaRimPoint(i * (Math.PI * 2.0 / 96.0), rx, ry, 1.0f); if (i == 0) out.moveTo(cx + pt[0], cy + pt[1]); else out.lineTo(cx + pt[0], cy + pt[1]); }
        out.close();
    }

    private void buildVolcanicFlowPath(Path out, float cx, float cy, float rx, float ry, float seed) {
        out.reset();
        for (int i = 0; i < 96; i++) {
            double t = i * (Math.PI * 2.0 / 96.0), r = 0.88 + 0.085 * Math.cos(4.0 * t + seed) + 0.065 * Math.sin(7.0 * t - seed * 0.8) + 0.042 * Math.cos(11.0 * t + seed * 1.4) + 0.025 * Math.sin(17.0 * t);
            float px = cx + (float) (rx * r * Math.cos(t)), py = cy + (float) (ry * r * Math.sin(t)); if (i == 0) out.moveTo(px, py); else out.lineTo(px, py);
        }
        out.close();
    }

    private void drawLavaEngulfedRoadStub(Canvas canvas, Paint paint, Paint strokePaint, float edgeX, float edgeY, float roadW, float stubLen, float rotDeg, float starPhase) {
        canvas.save(); canvas.translate(edgeX, edgeY); canvas.rotate(rotDeg); float hw = roadW * 0.5f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(sidewalkColor); canvas.drawRect(-hw - 14f * dp, 0f, hw + 14f * dp, stubLen * 0.76f, paint);
        paint.setColor(roadAsphaltColor); canvas.drawRect(-hw, 0f, hw, stubLen * 0.82f, paint);
        paint.setColor(0xFFEA580C); subRect.set(-hw * 1.32f, stubLen * 0.48f, hw * 1.32f, stubLen * 1.18f); canvas.drawOval(subRect, paint);
        paint.setColor(0xFFFEF08A); subRect.set(-hw * 1.24f, stubLen * 0.52f, hw * 1.24f, stubLen * 1.12f); canvas.drawOval(subRect, paint);
        paint.setColor(0xFF14171F); subRect.set(-hw * 1.20f, stubLen * 0.56f, hw * 1.20f, stubLen * 1.24f); canvas.drawOval(subRect, paint);
        boolean blink = ((int) (starPhase * 8f)) % 2 == 0;
        for (int b = -1; b <= 1; b++) {
            float bx = b * (hw * 0.56f), by = stubLen * 0.36f;
            paint.setColor(0xFFFACC15); subRect.set(bx - 12f * dp, by - 3.5f * dp, bx + 12f * dp, by + 3.5f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);
            paint.setColor(0xFF0F172A); canvas.drawRect(bx - 5f * dp, by - 3.5f * dp, bx + 5f * dp, by + 3.5f * dp, paint);
            paint.setColor(blink ? 0xFFEF4444 : 0xFFF97316); canvas.drawCircle(bx, by - 4.8f * dp, 3.2f * dp, paint);
        }
        canvas.restore();
    }

    // ==================== LANDMARK 12: GREAT HIMALAYA MOUNTAINS (15x MEGA-ZONE) ====================
    private void drawDetailedHimalayaMountains25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        int valleyForestCol = isSunnyDay ? 0xFF1D382B : (isMoonlightMode ? 0xFF0B1B15 : 0xFF06100C);
        int lowerTurfCol    = isSunnyDay ? 0xFF2E523D : (isMoonlightMode ? 0xFF12291F : 0xFF0A1812);
        int graniteDarkCol  = isSunnyDay ? 0xFF3B332E : 0xFF1A1614, foothillBrown = isSunnyDay ? 0xFF6E503B : 0xFF2E2118, foothillOchre = isSunnyDay ? 0xFFBA8556 : 0xFF4D3624;
        int slateShadowCol  = isSunnyDay ? 0xFF193252 : 0xFF0D1B2E, cobaltShadowCol = isSunnyDay ? 0xFF264E82 : 0xFF152C4A;
        int iceBlueMidCol   = isSunnyDay ? 0xFF6CA2DE : 0xFF386696, snowPowderBlue = isSunnyDay ? 0xFFC2DCF5 : 0xFF6E92B8, snowPureWhite = isSunnyDay ? Color.WHITE : 0xFFE2ECF7;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x66000000); subRect.set(cx - w + 16f * dp, cy - h + 18f * dp, cx + w + 16f * dp, cy + h + 18f * dp); canvas.drawRoundRect(subRect, 44f * dp, 44f * dp, paint);
        tempRect.set(cx - w, cy - h, cx + w, cy + h); paint.setColor(valleyForestCol); canvas.drawRoundRect(tempRect, 44f * dp, 44f * dp, paint);
        canvas.save(); tempPath.reset(); tempPath.addRoundRect(tempRect, 44f * dp, 44f * dp, Path.Direction.CW); canvas.clipPath(tempPath);

        // Stepped Topographic Elevation Contours & 12 Avalanche-Buried Road Stubs
        buildOrganicFloorContourPath(tempPath, cx, cy, w * 0.96f, h * 0.96f, 0.5f); paint.setColor(lowerTurfCol); canvas.drawPath(tempPath, paint);
        buildOrganicFloorContourPath(tempPath, cx - w * 0.03f, cy + h * 0.03f, w * 0.90f, h * 0.89f, 1.4f); paint.setColor(graniteDarkCol); canvas.drawPath(tempPath, paint);
        buildOrganicFloorContourPath(tempPath, cx - w * 0.04f, cy + h * 0.02f, w * 0.84f, h * 0.83f, 2.3f); paint.setColor(foothillBrown); canvas.drawPath(tempPath, paint);
        buildOrganicFloorContourPath(tempPath, cx - w * 0.02f, cy - h * 0.02f, w * 0.76f, h * 0.75f, 3.2f); paint.setColor(foothillOchre); canvas.drawPath(tempPath, paint);
        buildOrganicFloorContourPath(tempPath, cx + w * 0.02f, cy - h * 0.06f, w * 0.68f, h * 0.64f, 4.1f); paint.setColor(slateShadowCol); canvas.drawPath(tempPath, paint);
        buildOrganicFloorContourPath(tempPath, cx + w * 0.01f, cy - h * 0.08f, w * 0.60f, h * 0.56f, 5.0f); paint.setColor(cobaltShadowCol); canvas.drawPath(tempPath, paint);

        float[] roadOff = { -gridStep, 0f, gridStep };
        for (float ro : roadOff) {
            drawAvalancheRoadStub(canvas, paint, strokePaint, cx + ro, cy - h, 140f * dp, 145f * dp, 0f, starPhase);
            drawAvalancheRoadStub(canvas, paint, strokePaint, cx + ro, cy + h, 140f * dp, 145f * dp, 180f, starPhase);
            drawAvalancheRoadStub(canvas, paint, strokePaint, cx - w, cy + ro, 140f * dp, 145f * dp, 270f, starPhase);
            drawAvalancheRoadStub(canvas, paint, strokePaint, cx + w, cy + ro, 140f * dp, 145f * dp, 90f, starPhase);
        }

        // Glaciers, Braided Meltwater Rivers, Turquoise Glacial Lakes & Mountain Pass Highway
        drawGlacierStream25D(canvas, paint, strokePaint, cx - w * 0.08f, cy - h * 0.22f, cx - w * 0.26f, cy + h * 0.18f, cx - w * 0.18f, cy + h * 0.62f, 56f * dp);
        drawGlacierStream25D(canvas, paint, strokePaint, cx + w * 0.16f, cy - h * 0.18f, cx + w * 0.42f, cy + h * 0.16f, cx + w * 0.58f, cy + h * 0.56f, 48f * dp);
        drawGlacierStream25D(canvas, paint, strokePaint, cx - w * 0.24f, cy - h * 0.36f, cx - w * 0.54f, cy - h * 0.48f, cx - w * 0.78f, cy - h * 0.68f, 42f * dp);
        drawAlpineMeltwaterRiver(canvas, strokePaint, cx - w * 0.18f, cy + h * 0.60f, cx - w * 0.10f, cy + h * 0.80f, cx - w * 0.22f, cy + h, starPhase);
        drawAlpineMeltwaterRiver(canvas, strokePaint, cx + w * 0.56f, cy + h * 0.54f, cx + w * 0.74f, cy + h * 0.72f, cx + w * 0.96f, cy + h * 0.82f, starPhase + 1.5f);

        float[][] glacialLakes = { { -0.18f, 0.60f, 76f, 48f, 0.8f }, { 0.56f, 0.54f, 64f, 42f, 2.1f }, { -0.62f, -0.46f, 58f, 38f, 3.6f } };
        for (float[] gl : glacialLakes) {
            float lx = cx + gl[0] * w, ly = cy + gl[1] * h, lrx = gl[2] * dp, lry = gl[3] * dp;
            paint.setStyle(Paint.Style.FILL);
            buildOrganicFloorContourPath(tempPath, lx, ly, lrx * 1.22f, lry * 1.22f, gl[4]); paint.setColor(snowPureWhite); canvas.drawPath(tempPath, paint);
            buildOrganicFloorContourPath(tempPath, lx, ly, lrx, lry, gl[4]); paint.setColor(0xFF0369A1); canvas.drawPath(tempPath, paint);
            buildOrganicFloorContourPath(tempPath, lx - 4f * dp, ly - 3f * dp, lrx * 0.74f, lry * 0.74f, gl[4] + 0.6f); paint.setColor(0xFF00B0FF); canvas.drawPath(tempPath, paint);
            buildOrganicFloorContourPath(tempPath, lx - 6f * dp, ly - 5f * dp, lrx * 0.42f, lry * 0.42f, gl[4] + 1.2f); paint.setColor(0xFF70E1FF); canvas.drawPath(tempPath, paint);
        }
        drawHimalayanMountainPassRoad(canvas, paint, strokePaint, cx, cy, w, h, starPhase);

        // 5 Serrated Mountain Ridge Chains + 41 Multi-Tiered 2.5D Alpine Peaks
        float[][][] ridgeChains = {
                { { -0.78f, -0.66f }, { -0.52f, -0.74f }, { -0.22f, -0.78f }, { 0.08f, -0.76f }, { 0.42f, -0.72f }, { 0.74f, -0.62f } },
                { { -0.82f, -0.28f }, { -0.56f, -0.44f }, { -0.26f, -0.50f }, { 0.04f, -0.48f }, { 0.36f, -0.44f }, { 0.66f, -0.32f }, { 0.84f, -0.18f } },
                { { -0.76f, 0.12f }, { -0.48f, -0.12f }, { -0.22f, -0.22f }, { -0.02f, -0.28f }, { 0.22f, -0.20f }, { 0.48f, -0.08f }, { 0.78f, 0.14f } },
                { { -0.68f, 0.42f }, { -0.38f, 0.22f }, { -0.08f, 0.12f }, { 0.20f, 0.18f }, { 0.48f, 0.28f }, { 0.76f, 0.48f } },
                { { -0.42f, 0.76f }, { -0.04f, 0.68f }, { 0.32f, 0.74f }, { 0.68f, 0.72f } }
        };
        for (int rc = 0; rc < ridgeChains.length; rc++) {
            boolean hs = (rc >= 1 && rc <= 3);
            drawHimalayanMassifChain25D(canvas, paint, strokePaint, cx, cy, w, h, ridgeChains[rc], hs ? 95f * dp : 72f * dp, hs, graniteDarkCol, foothillOchre, slateShadowCol, cobaltShadowCol, iceBlueMidCol, snowPureWhite);
        }
        float[][] foothillPeaks = { { -0.84f, -0.74f, 165f, 0.45f, 0.4f }, { -0.58f, -0.82f, 175f, 0.50f, 1.1f }, { -0.24f, -0.84f, 180f, 0.55f, 1.8f }, { 0.12f, -0.84f, 175f, 0.55f, 2.5f }, { 0.48f, -0.80f, 170f, 0.50f, 3.2f }, { 0.80f, -0.72f, 165f, 0.45f, 3.9f }, { -0.86f, -0.42f, 185f, 0.40f, 4.6f }, { -0.86f, -0.06f, 190f, 0.35f, 5.3f }, { -0.82f, 0.28f, 185f, 0.32f, 6.0f }, { -0.68f, 0.46f, 175f, 0.35f, 0.8f }, { 0.86f, -0.38f, 180f, 0.42f, 1.5f }, { 0.86f, 0.02f, 190f, 0.38f, 2.2f }, { 0.82f, 0.36f, 185f, 0.35f, 2.9f }, { 0.74f, 0.66f, 175f, 0.32f, 3.6f }, { 0.44f, 0.78f, 170f, 0.30f, 4.3f }, { 0.14f, 0.76f, 165f, 0.32f, 5.0f }, { -0.36f, 0.78f, 165f, 0.30f, 5.7f }, { -0.42f, 0.48f, 170f, 0.38f, 6.4f } };
        for (float[] fp : foothillPeaks) drawRealisticAlpinePeak25D(canvas, paint, strokePaint, cx + fp[0] * w, cy + fp[1] * h, fp[2] * dp, fp[3], fp[4], graniteDarkCol, foothillBrown, foothillOchre, slateShadowCol, cobaltShadowCol, iceBlueMidCol, snowPowderBlue, snowPureWhite);

        float[][] highSnowPeaks = { { -0.64f, -0.58f, 210f, 0.82f, 0.5f }, { -0.38f, -0.66f, 225f, 0.86f, 1.3f }, { -0.10f, -0.68f, 235f, 0.88f, 2.1f }, { 0.20f, -0.66f, 230f, 0.86f, 2.9f }, { 0.48f, -0.60f, 215f, 0.84f, 3.7f }, { 0.68f, -0.48f, 200f, 0.78f, 4.5f }, { -0.62f, -0.26f, 220f, 0.84f, 5.3f }, { -0.42f, -0.38f, 245f, 0.90f, 6.1f }, { -0.18f, -0.44f, 265f, 0.94f, 0.9f }, { 0.10f, -0.44f, 260f, 0.92f, 1.7f }, { 0.36f, -0.38f, 245f, 0.90f, 2.5f }, { 0.60f, -0.24f, 220f, 0.82f, 3.3f }, { -0.52f, 0.02f, 230f, 0.85f, 4.1f }, { -0.28f, -0.14f, 280f, 0.95f, 4.9f }, { 0.24f, -0.14f, 275f, 0.94f, 5.7f }, { 0.50f, 0.02f, 235f, 0.85f, 6.5f }, { -0.54f, 0.26f, 205f, 0.74f, 1.2f }, { -0.24f, 0.16f, 240f, 0.88f, 2.0f }, { 0.02f, 0.10f, 250f, 0.90f, 2.8f }, { 0.28f, 0.18f, 235f, 0.86f, 3.6f }, { 0.52f, 0.28f, 205f, 0.75f, 4.4f }, { 0.32f, 0.44f, 195f, 0.68f, 5.2f }, { -0.02f, -0.24f, 330f, 0.98f, 0.2f } };
        for (float[] sp : highSnowPeaks) drawRealisticAlpinePeak25D(canvas, paint, strokePaint, cx + sp[0] * w, cy + sp[1] * h, sp[2] * dp, sp[3], sp[4], graniteDarkCol, foothillBrown, foothillOchre, slateShadowCol, cobaltShadowCol, iceBlueMidCol, snowPowderBlue, snowPureWhite);

        // 320 Snow-Dusted Deodar Pine Trees, 85 Moraine Boulders, Cairn Ledge, Monastery, Base Camp & Cloud Banks
        for (int tr = 0; tr < 320; tr++) { double tang = tr * 2.39996; float ring = 0.56f + (tr % 14) * 0.031f; drawSnowPineTree25D(canvas, paint, cx + (float) Math.cos(tang) * (w * ring), cy + (float) Math.sin(tang) * (h * ring), (6.5f + (tr % 4) * 2.4f) * dp, ring < 0.74f); }
        for (int b = 0; b < 85; b++) { double bang = b * 1.913; float bring = 0.42f + (b % 11) * 0.048f; drawCraggyRock25D(canvas, paint, cx + (float) Math.cos(bang) * (w * bring), cy + (float) Math.sin(bang) * (h * bring), (4.5f + (b % 5) * 2.5f) * dp, graniteDarkCol, (bring < 0.65f) ? snowPowderBlue : foothillOchre, b * 1.3f); }

        drawForegroundCairnPromontory25D(canvas, paint, strokePaint, cx - w * 0.56f, cy + h * 0.68f, 195f * dp, 145f * dp);
        float monX = cx + w * 0.28f, monY = cy + h * 0.58f;
        drawCraggyRock25D(canvas, paint, monX, monY, 48f * dp, graniteDarkCol, foothillOchre, 2.2f);
        drawIndustrialBox25D(canvas, paint, strokePaint, monX, monY - 6f * dp, 22f * dp, 14f * dp, 0xFF991B1B, 0xFFF8FAFC, true);
        drawIndustrialBox25D(canvas, paint, strokePaint, monX, monY - 10f * dp, 13f * dp, 8f * dp, 0xFFB91C1C, 0xFFFACC15, false);
        drawStoneCairn25D(canvas, paint, monX - 28f * dp, monY + 4f * dp, 1.15f);

        float bcX = cx - w * 0.06f, bcY = cy + h * 0.42f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF475569); subRect.set(bcX - 62f * dp, bcY - 36f * dp, bcX + 62f * dp, bcY + 36f * dp); canvas.drawOval(subRect, paint);
        paint.setColor(snowPureWhite); subRect.set(bcX - 52f * dp, bcY - 28f * dp, bcX + 52f * dp, bcY + 28f * dp); canvas.drawOval(subRect, paint);
        int[] flagCols = { 0xFF2563EB, Color.WHITE, 0xFFDC2626, 0xFF16A34A, 0xFFFACC15 };
        float[][] flagSpans = { { bcX - 46f * dp, bcY - 18f * dp, bcX + 42f * dp, bcY - 12f * dp }, { bcX - 42f * dp, bcY - 8f * dp, bcX + 46f * dp, bcY + 14f * dp } };
        for (float[] fs : flagSpans) {
            strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF334155); strokePaint.setStrokeWidth(1.2f * dp); canvas.drawLine(fs[0], fs[1], fs[2], fs[3], strokePaint);
            paint.setStyle(Paint.Style.FILL);
            for (int f = 0; f < 14; f++) { float t = f / 13f, fx = fs[0] + (fs[2] - fs[0]) * t, fy = fs[1] + (fs[3] - fs[1]) * t; paint.setColor(flagCols[f % 5]); canvas.drawRect(fx - 2.2f * dp, fy, fx + 2.2f * dp, fy + 3.5f * dp, paint); }
        }
        float[][] tents = { { -34f, -8f }, { -18f, -14f }, { -2f, -8f }, { 14f, -12f }, { 28f, -6f }, { -30f, 8f }, { -12f, 12f }, { 6f, 8f }, { 22f, 10f }, { 36f, 4f } };
        for (int t = 0; t < tents.length; t++) {
            float tx = bcX + tents[t][0] * dp, ty = bcY + tents[t][1] * dp;
            paint.setColor(0x55000000); canvas.drawCircle(tx + 2f * dp, ty + 2.5f * dp, 6f * dp, paint);
            paint.setColor((t % 3 == 0) ? 0xFFF97316 : ((t % 2 == 0) ? 0xFFFACC15 : 0xFF0284C7)); canvas.drawCircle(tx, ty, 6f * dp, paint);
            paint.setColor(Color.WHITE); canvas.drawCircle(tx - 1.5f * dp, ty - 1.5f * dp, 2.4f * dp, paint);
        }

        // Orographic Cloud Banks & Summit Spindrift Snow Banners
        float[][] cloudBanks = { { -0.45f, -0.32f, 110f, 42f, 0f }, { 0.38f, -0.36f, 125f, 46f, 1.5f }, { -0.22f, 0.04f, 115f, 40f, 3.1f }, { 0.46f, 0.12f, 105f, 38f, 4.7f }, { -0.52f, -0.62f, 120f, 44f, 2.3f }, { 0.22f, -0.64f, 130f, 45f, 5.4f } };
        for (float[] cb : cloudBanks) {
            float clX = cx + cb[0] * w, clY = cy + cb[1] * h, cw = cb[2] * dp, ch = cb[3] * dp;
            paint.setColor(Color.argb(isSunnyDay ? 68 : 42, 240, 249, 255)); subRect.set(clX - cw, clY - ch, clX + cw, clY + ch); canvas.drawOval(subRect, paint);
            paint.setColor(Color.argb(isSunnyDay ? 95 : 55, 255, 255, 255)); subRect.set(clX - cw * 0.65f, clY - ch * 0.70f, clX + cw * 0.55f, clY + ch * 0.55f); canvas.drawOval(subRect, paint);
        }
        for (int spIdx = 12; spIdx < highSnowPeaks.length; spIdx += 2) {
            float sx = cx + highSnowPeaks[spIdx][0] * w, sy = cy + highSnowPeaks[spIdx][1] * h - highSnowPeaks[spIdx][2] * dp * 0.16f;
            for (int p = 0; p < 7; p++) {
                float prog = (p / 7.0f + spIdx * 0.13f) % 1.0f, px = sx + prog * 75f * dp, py = sy - prog * 18f * dp + (float) Math.sin(prog * 6f + spIdx) * 5f * dp, rad = (6f + prog * 24f) * dp;
                paint.setColor(Color.argb(Math.max(0, Math.round((1f - prog) * 175f)), 248, 250, 252)); subRect.set(px - rad * 1.5f, py - rad * 0.6f, px + rad * 1.5f, py + rad * 0.6f); canvas.drawOval(subRect, paint);
            }
        }
        paint.setAlpha(255); canvas.restore();
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(0xFF1E3A5F); strokePaint.setStrokeWidth(3.8f * dp);
        subRect.set(cx - w, cy - h, cx + w, cy + h); canvas.drawRoundRect(subRect, 44f * dp, 44f * dp, strokePaint);
    }

    private void drawRealisticAlpinePeak25D(Canvas canvas, Paint paint, Paint strokePaint, float baseX, float baseY, float baseR, float snowRatio, float seed, int graniteDark, int brownRock, int ochreRock, int slateShadow, int cobaltShadow, int iceBlue, int powderBlue, int pureSnow) {
        float apexX = baseX - baseR * 0.14f, apexY = baseY - baseR * 0.22f;
        buildCraggyPeakContour(tempPath, baseX + baseR * 0.16f, baseY + baseR * 0.18f, baseR * 0.98f, seed);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x48071120); canvas.drawPath(tempPath, paint);

        float[] tierSc = { 1.00f, 0.82f, 0.65f, 0.48f, 0.30f };
        for (int t = 0; t < 5; t++) {
            float sc = tierSc[t], pr = 1f - sc, tx = baseX + (apexX - baseX) * pr, ty = baseY + (apexY - baseY) * pr;
            buildCraggyPeakContour(tempPath, tx, ty, baseR * sc, seed + t * 0.85f);
            if (t == 0) paint.setColor(graniteDark); else if (t == 1) paint.setColor((snowRatio > 0.75f) ? slateShadow : brownRock);
            else if (t == 2) paint.setColor((snowRatio > 0.60f) ? cobaltShadow : ochreRock);
            else if (t == 3) paint.setShader(new RadialGradient(tx - baseR * sc * 0.25f, ty - baseR * sc * 0.25f, baseR * sc * 1.15f, new int[]{ pureSnow, powderBlue, iceBlue, cobaltShadow }, new float[]{ 0f, 0.38f, 0.72f, 1f }, Shader.TileMode.CLAMP));
            else paint.setColor(pureSnow);
            canvas.drawPath(tempPath, paint); paint.setShader(null);
        }

        float[] ridgeX = new float[6], ridgeY = new float[6];
        for (int s = 0; s < 12; s++) {
            double baseAng = s * (Math.PI * 2.0 / 12.0) + (seed % 0.5f) * 0.4f;
            float spurLen = baseR * (0.86f + 0.20f * (float) Math.sin(s * 2.5f + seed)), sunDot = (float) Math.cos(baseAng + 2.35), perpX = (float) -Math.sin(baseAng), perpY = (float) Math.cos(baseAng);
            ridgeX[0] = apexX; ridgeY[0] = apexY;
            for (int k = 1; k <= 5; k++) {
                float frac = k / 5f; double a = baseAng + ((k + s) % 2 == 0 ? 1f : -1f) * 0.09f * (1f - frac * 0.4f);
                ridgeX[k] = baseX + (apexX - baseX) * (1f - frac) + (float) Math.cos(a) * (spurLen * frac);
                ridgeY[k] = baseY + (apexY - baseY) * (1f - frac) + (float) Math.sin(a) * (spurLen * frac * 0.88f);
            }
            for (int k = 0; k < 5; k++) {
                float f1 = k / 5f, f2 = (k + 1) / 5f, w1 = baseR * (0.04f + f1 * 0.16f), w2 = baseR * (0.04f + f2 * 0.16f);
                int litC = (f1 < snowRatio) ? ((sunDot > -0.2f) ? pureSnow : powderBlue) : ((sunDot > -0.1f) ? ochreRock : brownRock);
                int drkC = (f1 < snowRatio) ? ((sunDot > 0.2f) ? iceBlue : ((k % 2 == 0) ? cobaltShadow : slateShadow)) : ((k % 2 == 0) ? graniteDark : slateShadow);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(litC); tempPath.reset(); tempPath.moveTo(ridgeX[k], ridgeY[k]); tempPath.lineTo(ridgeX[k + 1], ridgeY[k + 1]); tempPath.lineTo(ridgeX[k + 1] + perpX * w2, ridgeY[k + 1] + perpY * w2); tempPath.lineTo(ridgeX[k] + perpX * w1, ridgeY[k] + perpY * w1); tempPath.close(); canvas.drawPath(tempPath, paint);
                paint.setColor(drkC); tempPath.reset(); tempPath.moveTo(ridgeX[k], ridgeY[k]); tempPath.lineTo(ridgeX[k + 1], ridgeY[k + 1]); tempPath.lineTo(ridgeX[k + 1] - perpX * w2, ridgeY[k + 1] - perpY * w2); tempPath.lineTo(ridgeX[k] - perpX * w1, ridgeY[k] - perpY * w1); tempPath.close(); canvas.drawPath(tempPath, paint);
                if (k >= 1 && (k + s) % 2 == 0) {
                    float cxG = ridgeX[k] - perpX * (w1 * 0.45f), cyG = ridgeY[k] - perpY * (w1 * 0.45f);
                    paint.setColor((s % 2 == 0) ? ochreRock : graniteDark); tempPath.reset(); tempPath.moveTo(cxG, cyG - 4f * dp); tempPath.lineTo(cxG + perpX * (w1 * 0.55f), cyG + 5f * dp); tempPath.lineTo(cxG - perpX * (w1 * 0.35f), cyG + 7f * dp); tempPath.close(); canvas.drawPath(tempPath, paint);
                }
            }
            strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setColor((sunDot > -0.25f) ? pureSnow : powderBlue); strokePaint.setStrokeWidth((2.4f - (s % 2) * 0.6f) * dp);
            for (int k = 0; k < 5; k++) { if (k / 5f > snowRatio + 0.15f) strokePaint.setColor(ochreRock); canvas.drawLine(ridgeX[k], ridgeY[k], ridgeX[k + 1], ridgeY[k + 1], strokePaint); }
        }
        strokePaint.setColor(pureSnow); strokePaint.setStrokeWidth(2.8f * dp);
        canvas.drawLine(apexX - 10f * dp, apexY + 4f * dp, apexX, apexY, strokePaint); canvas.drawLine(apexX, apexY, apexX + 12f * dp, apexY + 6f * dp, strokePaint);
    }

    private void drawHimalayanMassifChain25D(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float[][] chainPts, float halfW, boolean heavySnow, int graniteDark, int ochreRock, int slateShadow, int cobaltShadow, int iceBlue, int pureSnow) {
        for (int i = 0; i < chainPts.length - 1; i++) {
            float x1 = cx + chainPts[i][0] * w, y1 = cy + chainPts[i][1] * h, dx = (cx + chainPts[i + 1][0] * w) - x1, dy = (cy + chainPts[i + 1][1] * h) - y1;
            float len = (float) Math.sqrt(dx * dx + dy * dy); if (len < 1f) continue; float nx = -dy / len, ny = dx / len;
            for (int s = 0; s < 6; s++) {
                float t1 = s / 6f, t2 = (s + 1) / 6f, sx1 = x1 + dx * t1, sy1 = y1 + dy * t1 - ((s % 2 == 0) ? 6f * dp : -4f * dp), sx2 = x1 + dx * t2, sy2 = y1 + dy * t2 - (((s + 1) % 2 == 0) ? 6f * dp : -4f * dp);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(heavySnow ? pureSnow : ochreRock); tempPath.reset(); tempPath.moveTo(sx1, sy1); tempPath.lineTo(sx2, sy2); tempPath.lineTo(sx2 + nx * halfW, sy2 + ny * halfW); tempPath.lineTo(sx1 + nx * halfW, sy1 + ny * halfW); tempPath.close(); canvas.drawPath(tempPath, paint);
                paint.setColor(heavySnow ? ((s % 2 == 0) ? cobaltShadow : iceBlue) : graniteDark); tempPath.reset(); tempPath.moveTo(sx1, sy1); tempPath.lineTo(sx2, sy2); tempPath.lineTo(sx2 - nx * halfW, sy2 - ny * halfW); tempPath.lineTo(sx1 - nx * halfW, sy1 - ny * halfW); tempPath.close(); canvas.drawPath(tempPath, paint);
                strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeWidth(1.8f * dp);
                strokePaint.setColor(heavySnow ? slateShadow : graniteDark); canvas.drawLine(sx1, sy1, sx1 - nx * (halfW * 0.92f), sy1 - ny * (halfW * 0.92f), strokePaint);
                strokePaint.setColor(heavySnow ? iceBlue : ochreRock); canvas.drawLine(sx1, sy1, sx1 + nx * (halfW * 0.85f), sy1 + ny * (halfW * 0.85f), strokePaint);
                strokePaint.setColor(heavySnow ? pureSnow : 0xFFE2EEFA); strokePaint.setStrokeWidth(2.6f * dp); canvas.drawLine(sx1, sy1, sx2, sy2, strokePaint);
            }
        }
    }

    private void buildCraggyPeakContour(Path out, float cx, float cy, float radius, float seed) {
        out.reset();
        for (int i = 0; i < 36; i++) {
            double t = i * (Math.PI * 2.0 / 36.0), r = 0.84 + 0.10 * Math.cos(3.0 * t + seed) + 0.08 * Math.sin(5.0 * t - seed * 1.2) + 0.06 * Math.cos(9.0 * t + seed * 2.1) + 0.04 * Math.sin(15.0 * t);
            float px = cx + (float) (radius * r * Math.cos(t)), py = cy + (float) (radius * 0.88f * r * Math.sin(t)); if (i == 0) out.moveTo(px, py); else out.lineTo(px, py);
        }
        out.close();
    }

    private void drawSnowPineTree25D(Canvas canvas, Paint paint, float tx, float ty, float rad, boolean snowCapped) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x44000000); canvas.drawCircle(tx + 2.5f * dp, ty + 3.0f * dp, rad, paint);
        paint.setColor(0xFF1B3B2B); canvas.drawCircle(tx, ty, rad, paint);
        paint.setColor(0xFF2D5A3F); canvas.drawCircle(tx - rad * 0.15f, ty - rad * 0.15f, rad * 0.72f, paint);
        if (snowCapped) { paint.setColor(0xFFF1F5F9); canvas.drawCircle(tx - rad * 0.24f, ty - rad * 0.24f, rad * 0.44f, paint); }
    }

    private void drawAlpineMeltwaterRiver(Canvas canvas, Paint strokePaint, float x1, float y1, float mx, float my, float x2, float y2, float starPhase) {
        tempPath.reset(); tempPath.moveTo(x1, y1); tempPath.quadTo(mx, my, x2, y2);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setColor(0xFF475569); strokePaint.setStrokeWidth(22f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFF0284C7); strokePaint.setStrokeWidth(15f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFF38BDF8); strokePaint.setStrokeWidth(8f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(2.2f * dp); strokePaint.setPathEffect(kartDash); canvas.drawPath(tempPath, strokePaint); strokePaint.setPathEffect(null);
    }

    private void drawHimalayanMountainPassRoad(Canvas canvas, Paint paint, Paint strokePaint, float cx, float cy, float w, float h, float starPhase) {
        float x0 = cx - w * 0.34f, y0 = cy + h, x1 = cx - w * 0.42f, y1 = cy + h * 0.74f, x2 = cx - w * 0.12f, y2 = cy + h * 0.68f, x3 = cx - w * 0.06f, y3 = cy + h * 0.44f;
        tempPath.reset(); tempPath.moveTo(x0, y0); tempPath.cubicTo(x1, y1, x2, y2, x3, y3);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setColor(0xFFCBD5E1); strokePaint.setStrokeWidth(20f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFF1E293B); strokePaint.setStrokeWidth(14f * dp); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFFFACC15); strokePaint.setStrokeWidth(1.4f * dp); strokePaint.setPathEffect(kartDash); canvas.drawPath(tempPath, strokePaint); strokePaint.setPathEffect(null);

        canvas.save(); canvas.translate(cx - w * 0.21f, cy + h * 0.72f); canvas.rotate(-18f);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF334155); canvas.drawRect(-22f * dp, -9f * dp, 22f * dp, 9f * dp, paint);
        strokePaint.setColor(0xFFEF4444); strokePaint.setStrokeWidth(2.2f * dp); canvas.drawLine(-22f * dp, -8f * dp, 22f * dp, -8f * dp, strokePaint); canvas.drawLine(-22f * dp, 8f * dp, 22f * dp, 8f * dp, strokePaint); canvas.restore();

        for (int trk = 0; trk < 2; trk++) {
            float prog = (trk == 0) ? 0.28f : 0.74f, inv = 1f - prog;
            float tx = inv * inv * inv * x0 + 3f * inv * inv * prog * x1 + 3f * inv * prog * prog * x2 + prog * prog * prog * x3;
            float ty = inv * inv * inv * y0 + 3f * inv * inv * prog * y1 + 3f * inv * prog * prog * y2 + prog * prog * prog * y3;
            paint.setStyle(Paint.Style.FILL); paint.setColor((trk == 0) ? 0xFFEA580C : 0xFFFACC15); subRect.set(tx - 4.5f * dp, ty - 6.5f * dp, tx + 4.5f * dp, ty + 6.5f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);
            paint.setColor(Color.WHITE); canvas.drawRect(tx - 3.5f * dp, ty - 5.5f * dp, tx + 3.5f * dp, ty - 1.5f * dp, paint);
        }
    }

    private void drawForegroundCairnPromontory25D(Canvas canvas, Paint paint, Paint strokePaint, float lx, float ly, float pw, float ph) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x66000000); subRect.set(lx - pw + 8f * dp, ly - ph * 0.6f + 10f * dp, lx + pw + 8f * dp, ly + ph + 10f * dp); canvas.drawRoundRect(subRect, 12f * dp, 12f * dp, paint);
        tempPath.reset(); tempPath.moveTo(lx - pw, ly - ph * 0.45f); tempPath.lineTo(lx + pw * 0.72f, ly - ph * 0.65f); tempPath.lineTo(lx + pw * 0.95f, ly + ph * 0.35f); tempPath.lineTo(lx + pw * 0.45f, ly + ph); tempPath.lineTo(lx - pw * 0.85f, ly + ph * 0.85f); tempPath.close();
        paint.setColor(0xFF3D312A); canvas.drawPath(tempPath, paint);
        tempPath.reset(); tempPath.moveTo(lx - pw * 0.85f, ly - ph * 0.38f); tempPath.lineTo(lx + pw * 0.68f, ly - ph * 0.58f); tempPath.lineTo(lx + pw * 0.56f, ly + ph * 0.12f); tempPath.lineTo(lx - pw * 0.65f, ly + ph * 0.24f); tempPath.close();
        paint.setColor(0xFF6E5A4F); canvas.drawPath(tempPath, paint);
        paint.setColor(0xFFC2A385); subRect.set(lx - pw * 0.55f, ly + ph * 0.08f, lx + pw * 0.15f, ly + ph * 0.58f); canvas.drawRoundRect(subRect, 4f * dp, 4f * dp, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setColor(Color.WHITE); strokePaint.setStrokeWidth(4.0f * dp);
        canvas.drawLine(lx - pw * 0.78f, ly - ph * 0.10f, lx - pw * 0.12f, ly + ph * 0.68f, strokePaint); canvas.drawLine(lx - pw * 0.45f, ly - ph * 0.32f, lx + pw * 0.35f, ly - ph * 0.18f, strokePaint);
        drawStoneCairn25D(canvas, paint, lx + pw * 0.46f, ly - ph * 0.42f, 1.35f); drawStoneCairn25D(canvas, paint, lx + pw * 0.22f, ly - ph * 0.22f, 1.05f);
    }

    private void drawStoneCairn25D(Canvas canvas, Paint paint, float cx, float cy, float scale) {
        paint.setStyle(Paint.Style.FILL); paint.setColor(0x66000000); subRect.set(cx - 12f * dp * scale, cy - 2f * dp, cx + 4f * dp * scale, cy + 6f * dp * scale); canvas.drawOval(subRect, paint);
        for (int tier = 0; tier < 5; tier++) {
            float tw = (8.5f - tier * 1.4f) * dp * scale, th = 3.2f * dp * scale, ty = cy - tier * (3.6f * dp * scale);
            paint.setColor((tier % 2 == 0) ? 0xFF3E322B : 0xFF786659); subRect.set(cx - tw, ty - th, cx + tw, ty + th); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);
            paint.setColor(0xFFD6C7B8); canvas.drawRect(cx - tw * 0.75f, ty - th, cx + tw * 0.25f, ty, paint);
        }
    }

    private void drawGlacierStream25D(Canvas canvas, Paint paint, Paint strokePaint, float x1, float y1, float mx, float my, float x2, float y2, float width) {
        tempPath.reset(); tempPath.moveTo(x1, y1); tempPath.quadTo(mx, my, x2, y2);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setColor(0xFF334155); strokePaint.setStrokeWidth(width * 1.25f); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFF93C5FD); strokePaint.setStrokeWidth(width); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFFF8FAFC); strokePaint.setStrokeWidth(width * 0.62f); canvas.drawPath(tempPath, strokePaint);
        strokePaint.setColor(0xFF1D4ED8); strokePaint.setStrokeWidth(width * 0.45f); strokePaint.setPathEffect(railSleeperDash); canvas.drawPath(tempPath, strokePaint); strokePaint.setPathEffect(null);
    }

    private void drawAvalancheRoadStub(Canvas canvas, Paint paint, Paint strokePaint, float edgeX, float edgeY, float roadW, float stubLen, float rotDeg, float starPhase) {
        canvas.save(); canvas.translate(edgeX, edgeY); canvas.rotate(rotDeg); float hw = roadW * 0.5f;
        paint.setStyle(Paint.Style.FILL); paint.setColor(sidewalkColor); canvas.drawRect(-hw - 14f * dp, 0f, hw + 14f * dp, stubLen * 0.76f, paint);
        paint.setColor(roadAsphaltColor); canvas.drawRect(-hw, 0f, hw, stubLen * 0.82f, paint);
        paint.setColor(0xFF254E80); subRect.set(-hw * 1.35f, stubLen * 0.48f, hw * 1.35f, stubLen * 1.18f); canvas.drawOval(subRect, paint);
        paint.setColor(0xFFB4D2F0); subRect.set(-hw * 1.24f, stubLen * 0.54f, hw * 1.24f, stubLen * 1.22f); canvas.drawOval(subRect, paint);
        paint.setColor(Color.WHITE); subRect.set(-hw * 1.10f, stubLen * 0.60f, hw * 1.10f, stubLen * 1.26f); canvas.drawOval(subRect, paint);
        boolean blink = ((int) (starPhase * 6f)) % 2 == 0;
        for (int b = -1; b <= 1; b++) {
            float bx = b * (hw * 0.56f), by = stubLen * 0.36f;
            paint.setColor(0xFFFACC15); subRect.set(bx - 12f * dp, by - 3.5f * dp, bx + 12f * dp, by + 3.5f * dp); canvas.drawRoundRect(subRect, 1.5f * dp, 1.5f * dp, paint);
            paint.setColor(0xFF0F172A); canvas.drawRect(bx - 5f * dp, by - 3.5f * dp, bx + 5f * dp, by + 3.5f * dp, paint);
            paint.setColor(blink ? 0xFFF97316 : 0xFF38BDF8); canvas.drawCircle(bx, by - 4.8f * dp, 3.0f * dp, paint);
        }
        canvas.restore();
    }

    // ==================== WORLD DATA CLASSES ====================
    public static class CanopyCrown {
        public final float ox, oy, radius;
        public final int shadowCol, midCol, highlightCol;
        public final float[] puffDx = new float[6], puffDy = new float[6], puffR = new float[6];
        public CanopyCrown(float ox, float oy, float radius, int shadowCol, int midCol, int highlightCol, Random rng) {
            this.ox = ox; this.oy = oy; this.radius = radius; this.shadowCol = shadowCol; this.midCol = midCol; this.highlightCol = highlightCol;
            for (int p = 0; p < 6; p++) {
                double a = p * (Math.PI / 3.0) + (rng.nextDouble() - 0.5) * 0.45; float dist = radius * (0.48f + rng.nextFloat() * 0.22f);
                puffDx[p] = (float) Math.cos(a) * dist; puffDy[p] = (float) Math.sin(a) * dist; puffR[p] = radius * (0.52f + rng.nextFloat() * 0.18f);
            }
        }
    }

    public static class Building {
        public final RectF rect; public final ZoneType type; public final int styleId; public final List<CanopyCrown> forestCrowns;
        public Building(float x, float y, float w, float h, ZoneType type, int styleId, float dp) {
            this.rect = new RectF(x, y, x + w, y + h); this.type = type; this.styleId = styleId;
            if (type == ZoneType.FOREST) {
                this.forestCrowns = new ArrayList<>(95); Random rng = new Random((long) (x * 31 + y * 17)); float hw = w * 0.5f, hh = h * 0.5f;
                int[][] pal = { { 0xFF064E3B, 0xFF15803D, 0xFF4ADE80 }, { 0xFF14532D, 0xFF16A34A, 0xFF86EFAC }, { 0xFF1A2E05, 0xFF3F6212, 0xFF84CC16 }, { 0xFF365314, 0xFF65A30D, 0xFFBEF264 }, { 0xFF052E16, 0xFF166534, 0xFF22C55E }, { 0xFF14532D, 0xFF4D7C0F, 0xFFA3E635 }, { 0xFF065F46, 0xFF059669, 0xFF6EE7B7 } };
                float cellW = (w * 0.94f) / 9f, cellH = (h * 0.94f) / 9f;
                for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) {
                    float ox = -hw * 0.94f + (c + 0.5f) * cellW + (rng.nextFloat() - 0.5f) * cellW * 0.65f, oy = -hh * 0.94f + (r + 0.5f) * cellH + (rng.nextFloat() - 0.5f) * cellH * 0.65f;
                    if (oy > hh * 0.52f && Math.abs(ox) < hw * 0.24f) continue;
                    int[] p = pal[rng.nextInt(pal.length)]; forestCrowns.add(new CanopyCrown(ox, oy, (34f + rng.nextFloat() * 24f) * dp, p[0], p[1], p[2], rng));
                }
                for (int e = 0; e < 14; e++) { int[] p = pal[(e % 2 == 0) ? 3 : 5]; forestCrowns.add(new CanopyCrown((rng.nextFloat() - 0.5f) * w * 0.78f, (rng.nextFloat() - 0.5f) * h * 0.72f, (44f + rng.nextFloat() * 18f) * dp, p[0], p[1], p[2], rng)); }
            } else this.forestCrowns = null;
        }
    }

    public static class Lake {
        public final float cx, cy, rx, ry, pondA, pondB; public final RectF rect;
        public final List<StoneNode> shoreBoulders = new ArrayList<>(), submergedStones = new ArrayList<>();
        public final List<FlowerNode> shoreFlowers = new ArrayList<>(); public final List<LilyPadNode> lilyPads = new ArrayList<>();
        public Lake(float cx, float cy, float w, float h, float dp) {
            this.cx = cx; this.cy = cy; this.rx = w * 0.5f; this.ry = h * 0.5f; this.rect = new RectF(cx - rx, cy - ry, cx + rx, cy + ry); this.pondA = rx * 0.76f; this.pondB = ry * 0.48f;
            Random rng = new Random((long) (cx * 19 + cy * 37)); int[] sCols = { 0xFFB8B4AC, 0xFFA6A29A, 0xFFC9C5BD, 0xFF949088 }, subCols = { 0xFF5499C7, 0xFF66ABD4, 0xFF4889B5 };
            for (int i = 0; i < 64; i++) { float[] pt = evalKidneyPoint(i * (Math.PI * 2.0 / 64.0), (i % 2 == 0) ? 1.03f : 0.98f); shoreBoulders.add(new StoneNode(pt[0], pt[1], (11f + rng.nextFloat() * 8f) * dp, (8f + rng.nextFloat() * 6f) * dp, rng.nextFloat() * 360f, sCols[i % 4])); }
            for (int i = 0; i < 48; i++) { float[] pt = evalKidneyPoint(i * (Math.PI * 2.0 / 48.0) + 0.05, (i % 2 == 0) ? 0.90f : 0.83f); submergedStones.add(new StoneNode(pt[0], pt[1], (8f + rng.nextFloat() * 6f) * dp, (6f + rng.nextFloat() * 5f) * dp, 0f, subCols[i % 3])); }
            for (int i = 0; i < 28; i++) { float[] pt = evalKidneyPoint(i * (Math.PI * 2.0 / 28.0), 1.12f); shoreFlowers.add(new FlowerNode(pt[0], pt[1], (7f + rng.nextFloat() * 4f) * dp, (i % 3 == 0) ? 0xFFFF7043 : 0xFFFDD835)); }
            float[][] pads = { { -0.44f, 0.22f, 24f, 1f }, { -0.48f, 0.34f, 22f, 0f }, { -0.32f, 0.38f, 20f, 0f }, { 0.08f, -0.32f, 28f, 1f }, { 0.24f, -0.24f, 22f, 1f }, { 0.22f, -0.44f, 19f, 0f }, { 0.36f, -0.22f, 18f, 0f }, { 0.18f, -0.08f, 18f, 0f }, { 0.42f, -0.04f, 18f, 0f }, { 0.34f, 0.04f, 25f, 0f }, { 0.16f, 0.12f, 20f, 0f }, { 0.12f, 0.24f, 26f, 1f }, { 0.28f, 0.26f, 22f, 0f }, { -0.14f, -0.12f, 17f, 0f } };
            for (float[] p : pads) lilyPads.add(new LilyPadNode(p[0] * rx, p[1] * ry, p[2] * dp, rng.nextFloat() * 360f, p[3] > 0.5f));
        }
        public float[] evalKidneyPoint(double t, float scale) {
            double r = 0.88 + 0.17 * Math.cos(2.0 * t) + 0.06 * Math.sin(t - 0.4), u = pondA * scale * r * Math.cos(t), v = pondB * scale * r * Math.sin(t) + 0.14 * pondB * scale * Math.cos(2.0 * t);
            return new float[]{ (float) (u * 0.8480481 + v * 0.52991926), (float) (-u * 0.52991926 + v * 0.8480481) };
        }
        public void buildKidneyPath(Path out, float centerX, float centerY, float scale) {
            out.reset(); for (int i = 0; i < 64; i++) { float[] pt = evalKidneyPoint(i * (Math.PI * 2.0 / 64.0), scale); if (i == 0) out.moveTo(centerX + pt[0], centerY + pt[1]); else out.lineTo(centerX + pt[0], centerY + pt[1]); } out.close();
        }
        public static class StoneNode { public final float ox, oy, rx, ry, angleDeg; public final int col; public StoneNode(float ox, float oy, float rx, float ry, float ang, int c) { this.ox = ox; this.oy = oy; this.rx = rx; this.ry = ry; this.angleDeg = ang; this.col = c; } }
        public static class FlowerNode { public final float ox, oy, r; public final int petalCol; public FlowerNode(float ox, float oy, float r, int c) { this.ox = ox; this.oy = oy; this.r = r; this.petalCol = c; } }
        public static class LilyPadNode { public final float ox, oy, r, rotDeg; public final boolean hasLotus; public LilyPadNode(float ox, float oy, float r, float rot, boolean lotus) { this.ox = ox; this.oy = oy; this.r = r; this.rotDeg = rot; this.hasLotus = lotus; } }
    }

    public static class TreeObstacle { public final float x, y, radius; public TreeObstacle(float x, float y, float r) { this.x = x; this.y = y; this.radius = r; } }
    public static class OrbPickup { public final float x, y; public final int kind, altitude; public OrbPickup(float x, float y, int kind, int altitude) { this.x = x; this.y = y; this.kind = kind; this.altitude = altitude; } }
    public static class AmbientStar { public final float x, y, radius, phase; public final int color; public AmbientStar(float x, float y, float r, int c, float p) { this.x = x; this.y = y; this.radius = r; this.color = c; this.phase = p; } }
    public static class SoundWave { public final float x, y, maxRadius; public float radius = 16f; public int alpha = 220; public SoundWave(float x, float y, float maxR) { this.x = x; this.y = y; this.maxRadius = maxR; } }
}