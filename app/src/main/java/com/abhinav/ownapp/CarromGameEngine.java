package com.abhinav.ownapp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Standalone Realistic Carrom Board Engine & Renderer with Mitered Rosewood Frame, Birch Plywood & Lathe-Turned 3D Coins. */
@SuppressWarnings("SpellCheckingInspection")
public class CarromGameEngine {

    public interface Callback {
        void onPlayClack(float intensity); void onPlayPocket(); void onPlayWin();
        void onVibrate(int ms); void onSpawnParticles(float x, float y, int color);
        void onGameOver(String title, String scoreText, boolean victory);
    }

    private static final class Piece {
        int type; float x, y, vx, vy; final float radius, mass; boolean pocketed; // 0=W, 1=B, 2=Queen, 3=Striker
        Piece(int type, float x, float y, float radius, float mass) {
            this.type = type; this.x = x; this.y = y; this.radius = radius; this.mass = mass;
        }
    }

    private static final class PocketDrop {
        final int type; final float startX, startY, pkX, pkY, radius; float progress;
        PocketDrop(int type, float startX, float startY, float pkX, float pkY, float radius) {
            this.type = type; this.startX = startX; this.startY = startY; this.pkX = pkX; this.pkY = pkY; this.radius = radius;
        }
    }

    private static final float FRAME_FRAC = 0.074f;
    private static final float[][] POCKETS = {{0.066f, 0.066f}, {0.934f, 0.066f}, {0.066f, 0.934f}, {0.934f, 0.934f}};
    private static final int COL_BTN_BLUE = 0xFF4B89F5;

    private final float dp; private final Callback callback; private final Random rng = new Random();
    private int colCard = 0xFF262A34, colCardBorder = 0xFF343946, colSliderTrack = 0xFF42495B;
    private int colPillTile = 0xFFDCE4FF, colToastBg = 0xDD1E232E, colToastText = 0xFFDCE4FF;

    private final RectF boardRect = new RectF(), sliderRect = new RectF(), tmpRect = new RectF(); private final Rect srcRect = new Rect();
    private boolean sliderVertical; private Bitmap boardCache; private int cachedBoardPx = -1, cachedPiecePx = -1;
    private final Bitmap[] pieceCache = new Bitmap[5]; // 0=W, 1=B, 2=Queen, 3=Striker OK, 4=Striker Invalid

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG), textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DashPathEffect aimDash;

    private final List<Piece> pieces = new ArrayList<>(); private final List<PocketDrop> pocketDrops = new ArrayList<>();
    private Piece striker; private boolean vsAI = true, gameOver, draggingSlider, aiming, pocketedOwn, pocketedQueen, strikerFoul;
    private int turn, phase, whitePocketed, blackPocketed, queenState; // phase:0=pos,1=aim,2=move,3=AI; queen:0=board,1/2=pend,3/4=cov
    private float aimX, aimY, aiTimer, aiTargetX = 0.5f, aiShotVx, aiShotVy, toastTimer; private String toastText = "";

    public CarromGameEngine(float dp, Callback callback) {
        this.dp = dp; this.callback = callback;
        this.aimDash = new DashPathEffect(new float[]{8f * dp, 6f * dp}, 0f);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
    }

    public void setThemeColors(int card, int border, int sliderTrack, int pillTile, int toastBg, int toastText) {
        this.colCard = card; this.colCardBorder = border; this.colSliderTrack = sliderTrack;
        this.colPillTile = pillTile; this.colToastBg = toastBg; this.colToastText = toastText;
    }

    public void setVsAI(boolean vsAI) { this.vsAI = vsAI; }

    public void setLayout(RectF board, RectF slider, boolean verticalSlider) {
        if (board == null || slider == null || board.width() <= 1f || board.height() <= 1f) return;
        boardRect.set(board); sliderRect.set(slider); sliderVertical = verticalSlider;
        int bPx = Math.max(128, Math.round(boardRect.width()));
        if (Math.abs(bPx - cachedBoardPx) > 4) rebuildBoardCache(bPx);
        int pPx = Math.max(48, Math.round(boardRect.width() * 0.115f));
        if (Math.abs(pPx - cachedPiecePx) > 3) rebuildPieceCaches(pPx);
    }

    public void start() {
        pieces.clear(); pocketDrops.clear(); gameOver = false; turn = 0; phase = 0; aiming = false; draggingSlider = false;
        whitePocketed = 0; blackPocketed = 0; queenState = 0;
        toastText = "Slide bar to place, pull striker to shoot"; toastTimer = 3.2f;

        // Authentic 19-coin Y-formation tournament rack (Queen + 9 White + 9 Black)
        float r = 0.0285f, sp = r * 2.04f;
        pieces.add(new Piece(2, 0.5f, 0.5f, r, 1f));
        for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(i * 60.0 - 90.0);
            pieces.add(new Piece(i % 2 == 0 ? 0 : 1, 0.5f + (float) Math.cos(a) * sp, 0.5f + (float) Math.sin(a) * sp, r, 1f));
        }
        for (int i = 0; i < 12; i++) {
            double a = Math.toRadians(i * 30.0 - 90.0);
            float d = (i % 2 == 0) ? sp * 2f : sp * 1.732f;
            int t = (i % 4 == 0) ? 0 : ((i % 2 == 0) ? 1 : ((i % 4 == 1) ? 1 : 0));
            pieces.add(new Piece(t, 0.5f + (float) Math.cos(a) * d, 0.5f + (float) Math.sin(a) * d, r, 1f));
        }
        int wc = 0; for (Piece p : pieces) if (p.type == 0) wc++;
        for (Piece p : pieces) { if (wc > 9 && p.type == 0) { p.type = 1; wc--; } else if (wc < 9 && p.type == 1) { p.type = 0; wc++; } }

        striker = new Piece(3, 0.5f, 0.818f, 0.0375f, 2.35f); pieces.add(striker); placeStrikerSafely();
    }

    public String getHudStatusText() {
        String who = turn == 0 ? "P1(W)" : (vsAI ? "AI(B)" : "P2(B)");
        return who + "  •  W:" + whitePocketed + " B:" + blackPocketed + ((queenState == 1 || queenState == 2) ? " ★" : "");
    }

    public void release() {
        if (boardCache != null && !boardCache.isRecycled()) boardCache.recycle();
        boardCache = null; cachedBoardPx = -1;
        for (int i = 0; i < pieceCache.length; i++) {
            if (pieceCache[i] != null && !pieceCache[i].isRecycled()) pieceCache[i].recycle();
            pieceCache[i] = null;
        }
        cachedPiecePx = -1;
    }

    // ==================== INPUT & SHOOTING ====================

    private float getBaselineY() { return turn == 0 ? 0.818f : 0.182f; }

    private void placeStrikerSafely() {
        striker.pocketed = false; striker.vx = 0f; striker.vy = 0f; striker.y = getBaselineY(); striker.x = 0.5f;
        if (isStrikerPlacementValid()) return;
        for (float off = 0.02f; off < 0.56f; off += 0.02f) {
            if (0.5f + off <= 0.785f) { striker.x = 0.5f + off; if (isStrikerPlacementValid()) return; }
            if (0.5f - off >= 0.215f) { striker.x = 0.5f - off; if (isStrikerPlacementValid()) return; }
        }
        striker.x = 0.5f;
    }

    private boolean isStrikerPlacementValid() {
        for (Piece p : pieces) {
            if (p == striker || p.pocketed) continue;
            float dx = p.x - striker.x, dy = p.y - striker.y, md = p.radius + striker.radius + 0.004f;
            if (dx * dx + dy * dy < md * md) return false;
        }
        return true;
    }

    public void handleTouch(int act, float tx, float ty) {
        if (gameOver || phase == 2 || phase == 3 || striker == null) return;
        float pad = boardRect.width() * FRAME_FRAC, inL = boardRect.left + pad, inT = boardRect.top + pad, inSz = boardRect.width() - pad * 2f;
        if (inSz <= 1f) return;
        float sx = inL + striker.x * inSz, sy = inT + striker.y * inSz;

        if (act == MotionEvent.ACTION_DOWN) {
            if (isNear(sliderRect, tx, ty, 18f * dp)) { draggingSlider = true; updateSlider(tx, ty); callback.onVibrate(14); return; }
            if (Math.hypot(tx - sx, ty - sy) < Math.max(58f * dp, striker.radius * inSz * 2.8f)) {
                if (!isStrikerPlacementValid()) { toastText = "Move striker clear of coins"; toastTimer = 1.6f; callback.onVibrate(25); return; }
                aiming = true; phase = 1; aimX = tx; aimY = ty; callback.onVibrate(14);
            } else if (boardRect.contains(tx, ty) && Math.abs((ty - inT) / inSz - getBaselineY()) < 0.09f) {
                striker.x = Math.max(0.215f, Math.min(0.785f, (tx - inL) / inSz)); callback.onVibrate(12);
            }
        } else if (act == MotionEvent.ACTION_MOVE) {
            if (draggingSlider) updateSlider(tx, ty); else if (aiming) { aimX = tx; aimY = ty; }
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            if (draggingSlider) draggingSlider = false;
            else if (aiming) {
                aiming = false; float px = sx - aimX, py = sy - aimY, pd = (float) Math.hypot(px, py);
                if (pd > 16f * dp && isStrikerPlacementValid()) {
                    float pow = Math.min(1f, pd / (inSz * 0.28f)), sp = Math.min(2.70f, (0.28f + 0.72f * pow) * 2.70f);
                    launchShot((px / pd) * sp, (py / pd) * sp);
                } else phase = 0;
            }
        }
    }

    private void updateSlider(float tx, float ty) {
        float f = sliderVertical ? (ty - sliderRect.top) / Math.max(1f, sliderRect.height()) : (tx - sliderRect.left) / Math.max(1f, sliderRect.width());
        striker.x = 0.215f + Math.max(0f, Math.min(1f, f)) * (0.785f - 0.215f); striker.y = getBaselineY();
    }

    private void launchShot(float vx, float vy) {
        striker.vx = vx; striker.vy = vy; phase = 2; aiming = false;
        pocketedOwn = false; pocketedQueen = false; strikerFoul = false;
        callback.onPlayClack(0.92f); callback.onVibrate(22);
    }

    private static boolean isNear(RectF r, float x, float y, float pad) {
        return x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad;
    }

    // ==================== SUB-STEPPED ELASTIC PHYSICS & RULES ====================

    public void update(float dt) {
        dt = Math.max(0f, Math.min(dt, 0.045f)); // Clamp delta to prevent wall tunneling on frame spikes
        if (toastTimer > 0f) toastTimer -= dt;
        for (int i = pocketDrops.size() - 1; i >= 0; i--) {
            PocketDrop d = pocketDrops.get(i); d.progress += dt * 4.8f;
            if (d.progress >= 1f) pocketDrops.remove(i);
        }
        if (gameOver) return;
        if (phase == 3) {
            aiTimer -= dt; striker.x += (aiTargetX - striker.x) * Math.min(1f, 8.5f * dt);
            if (aiTimer <= 0f) launchShot(aiShotVx, aiShotVy);
            return;
        }
        if (phase != 2) return;

        final int subSteps = 5; float sdt = dt / subSteps, minW = 0.036f, maxW = 0.964f, pkR2 = 0.049f * 0.049f;
        for (int step = 0; step < subSteps; step++) {
            for (int i = 0; i < pieces.size(); i++) {
                Piece p = pieces.get(i); if (p.pocketed) continue;
                p.x += p.vx * sdt; p.y += p.vy * sdt;
                float sp = (float) Math.hypot(p.vx, p.vy);
                if (sp > 0f) {
                    float fac = (float) Math.pow(0.985f, sdt * 60f), ns = sp * fac, dec = 0.21f * sdt;
                    if (ns <= dec) { p.vx = 0f; p.vy = 0f; } else { float s = fac * (ns - dec) / ns; p.vx *= s; p.vy *= s; }
                }
                boolean hit = false;
                if (p.x - p.radius < minW) { p.x = minW + p.radius; p.vx = Math.abs(p.vx) * 0.83f; hit = true; }
                else if (p.x + p.radius > maxW) { p.x = maxW - p.radius; p.vx = -Math.abs(p.vx) * 0.83f; hit = true; }
                if (p.y - p.radius < minW) { p.y = minW + p.radius; p.vy = Math.abs(p.vy) * 0.83f; hit = true; }
                else if (p.y + p.radius > maxW) { p.y = maxW - p.radius; p.vy = -Math.abs(p.vy) * 0.83f; hit = true; }
                if (hit && step == 0 && sp > 0.24f) callback.onPlayClack(Math.min(0.82f, sp * 0.36f));

                for (float[] pk : POCKETS) {
                    float dx = p.x - pk[0], dy = p.y - pk[1];
                    if (dx * dx + dy * dy < pkR2) { handlePocketed(p, pk[0], pk[1]); break; }
                }
            }
            for (int i = 0; i < pieces.size(); i++) {
                Piece a = pieces.get(i); if (a.pocketed) continue;
                for (int j = i + 1; j < pieces.size(); j++) {
                    Piece b = pieces.get(j); if (b.pocketed) continue;
                    float dx = b.x - a.x, dy = b.y - a.y, md = a.radius + b.radius, d2 = dx * dx + dy * dy;
                    if (d2 < md * md && d2 > 1e-7f) {
                        float d = (float) Math.sqrt(d2), nx = dx / d, ny = dy / d, ov = md - d;
                        float iA = 1f / a.mass, iB = 1f / b.mass, iS = iA + iB;
                        a.x -= nx * ov * (iA / iS); a.y -= ny * ov * (iA / iS); b.x += nx * ov * (iB / iS); b.y += ny * ov * (iB / iS);
                        float vn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
                        if (vn < 0f) {
                            float imp = -1.89f * vn / iS;
                            a.vx -= imp * iA * nx; a.vy -= imp * iA * ny; b.vx += imp * iB * nx; b.vy += imp * iB * ny;
                            if (-vn > 0.12f) { callback.onPlayClack(Math.min(1f, -vn * 0.56f)); if (-vn > 0.65f) callback.onVibrate(10); }
                        }
                    }
                }
            }
        }
        for (Piece p : pieces) if (!p.pocketed && (Math.abs(p.vx) > 0.008f || Math.abs(p.vy) > 0.008f)) return;
        finishShot();
    }

    private void handlePocketed(Piece p, float pkX, float pkY) {
        pocketDrops.add(new PocketDrop(p.type, p.x, p.y, pkX, pkY, p.radius));
        p.pocketed = true; p.vx = 0f; p.vy = 0f; callback.onPlayPocket(); callback.onVibrate(28);
        float pad = boardRect.width() * FRAME_FRAC, inSz = boardRect.width() - pad * 2f;
        int col = p.type == 0 ? 0xFFFFF4D6 : (p.type == 1 ? 0xFF8E9AAF : (p.type == 2 ? 0xFFFF4D6D : 0xFF60A5FA));
        callback.onSpawnParticles(boardRect.left + pad + pkX * inSz, boardRect.top + pad + pkY * inSz, col);
        if (p.type == 3) { strikerFoul = true; toastText = "Striker Foul! Coin returned"; toastTimer = 2.0f; }
        else if (p.type == 2) { pocketedQueen = true; queenState = turn == 0 ? 1 : 2; toastText = "Queen Pocketed! Cover it next"; toastTimer = 2.2f; }
        else if (p.type == 0) { whitePocketed++; if (turn == 0) pocketedOwn = true; }
        else if (p.type == 1) { blackPocketed++; if (turn == 1) pocketedOwn = true; }
    }

    private void finishShot() {
        if (queenState == 1 || queenState == 2) {
            int owner = queenState == 1 ? 0 : 1;
            if (turn == owner) {
                if (strikerFoul) { respawnCoin(2); queenState = 0; }
                else if (pocketedOwn) { queenState = owner == 0 ? 3 : 4; toastText = "Queen Covered! +3 Bonus"; toastTimer = 2.2f; }
                else if (!pocketedQueen) { respawnCoin(2); queenState = 0; toastText = "Queen Returned to Center"; toastTimer = 2.0f; }
            }
        }
        if (strikerFoul) {
            int mt = turn == 0 ? 0 : 1;
            if ((mt == 0 && whitePocketed > 0) || (mt == 1 && blackPocketed > 0)) {
                respawnCoin(mt); if (mt == 0) whitePocketed--; else blackPocketed--;
            }
        }
        if (whitePocketed >= 9 || blackPocketed >= 9) {
            gameOver = true; boolean p1Won = whitePocketed >= 9;
            int s1 = whitePocketed + (queenState == 3 ? 3 : 0), s2 = blackPocketed + (queenState == 4 ? 3 : 0);
            callback.onPlayWin();
            callback.onGameOver(p1Won ? "White Wins!" : (vsAI ? "AI Wins!" : "Black Wins!"), "Score:  W " + s1 + "  -  B " + s2, p1Won || !vsAI);
            return;
        }
        if (strikerFoul || (!pocketedOwn && !pocketedQueen)) turn = 1 - turn;
        placeStrikerSafely();
        if (vsAI && turn == 1) planAiShot(); else phase = 0;
    }

    private void respawnCoin(int type) {
        for (Piece p : pieces) {
            if (p.type != type || !p.pocketed) continue;
            p.pocketed = false; p.vx = 0f; p.vy = 0f; p.x = 0.5f; p.y = 0.5f;
            for (float r = 0f; r < 0.28f; r += 0.03f) for (int a = 0; a < 8; a++) {
                float tx = 0.5f + (float) Math.cos(a * Math.PI / 4.0) * r, ty = 0.5f + (float) Math.sin(a * Math.PI / 4.0) * r;
                if (isSpotFree(tx, ty, p.radius, p)) { p.x = tx; p.y = ty; return; }
            }
            return;
        }
    }

    private boolean isSpotFree(float x, float y, float rad, Piece ignore) {
        for (Piece p : pieces) {
            if (p == ignore || p.pocketed) continue;
            float dx = p.x - x, dy = p.y - y, md = p.radius + rad + 0.005f;
            if (dx * dx + dy * dy < md * md) return false;
        }
        return true;
    }

    private void planAiShot() {
        phase = 3; aiTimer = 0.68f;
        float bestSc = -9999f, bestSx = striker.x, bestVx = 0f, bestVy = 1.65f, sy = getBaselineY();
        Piece fallbackTarget = null;
        for (Piece t : pieces) {
            if (t.pocketed || (t.type != 1 && t.type != 2)) continue;
            if (fallbackTarget == null || t.type == 1) fallbackTarget = t;
            for (float[] pk : POCKETS) {
                float tpx = pk[0] - t.x, tpy = pk[1] - t.y, dPk = (float) Math.hypot(tpx, tpy) + 0.001f, nx = tpx / dPk, ny = tpy / dPk;
                float gx = t.x - nx * (t.radius + striker.radius), gy = t.y - ny * (t.radius + striker.radius);
                float cSx = Math.max(0.22f, Math.min(0.78f, gx - nx * 0.16f));
                if (!isSpotFree(cSx, sy, striker.radius, striker)) continue;
                float sx = gx - cSx, sy2 = gy - sy, dSh = (float) Math.hypot(sx, sy2) + 0.001f, snx = sx / dSh, sny = sy2 / dSh;
                float align = snx * nx + sny * ny; if (align <= 0.24f) continue;
                int blockers = countLineBlockers(cSx, sy, gx, gy, striker.radius * 0.92f, t) + countLineBlockers(t.x, t.y, pk[0], pk[1], t.radius * 0.90f, t);
                float sc = align * 125f - dPk * 42f - dSh * 18f - blockers * 58f + (t.type == 2 ? 15f : 0f);
                if (sc > bestSc) {
                    bestSc = sc; bestSx = cSx; float pow = Math.min(2.40f, 1.28f + (dSh + dPk) * 0.92f);
                    double ang = Math.atan2(sny, snx) + (rng.nextFloat() - 0.5f) * 0.045f;
                    bestVx = (float) Math.cos(ang) * pow; bestVy = (float) Math.sin(ang) * pow;
                }
            }
        }
        if (bestSc < -9000f && fallbackTarget != null) {
            float dx = fallbackTarget.x - bestSx, dy = fallbackTarget.y - sy, d = (float) Math.hypot(dx, dy) + 0.001f;
            bestVx = (dx / d) * 1.95f; bestVy = (dy / d) * 1.95f;
        }
        aiTargetX = bestSx; aiShotVx = bestVx; aiShotVy = bestVy;
    }

    private int countLineBlockers(float x1, float y1, float x2, float y2, float clearance, Piece target) {
        float vx = x2 - x1, vy = y2 - y1, len2 = vx * vx + vy * vy; if (len2 < 1e-6f) return 0; int count = 0;
        for (Piece p : pieces) {
            if (p == striker || p == target || p.pocketed) continue;
            float proj = ((p.x - x1) * vx + (p.y - y1) * vy) / len2; if (proj <= 0.05f || proj >= 0.95f) continue;
            float cx = x1 + vx * proj, cy = y1 + vy * proj, dx = p.x - cx, dy = p.y - cy, md = p.radius + clearance;
            if (dx * dx + dy * dy < md * md) count++;
        }
        return count;
    }

    // ==================== REALISTIC TOURNAMENT CARROM BOARD CACHE ====================

    private void rebuildBoardCache(int sizePx) {
        if (boardCache != null && !boardCache.isRecycled()) boardCache.recycle();
        cachedBoardPx = sizePx; boardCache = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(boardCache); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE); s.setStrokeCap(Paint.Cap.ROUND); s.setStrokeJoin(Paint.Join.ROUND);

        float sz = sizePx, outerRad = sz * 0.072f, pad = sz * FRAME_FRAC, inL = pad, inT = pad, inSz = sz - pad * 2f, innerRad = sz * 0.036f;
        RectF full = new RectF(0f, 0f, sz, sz), play = new RectF(inL, inT, inL + inSz, inT + inSz);

        // 1. Mitered Indian Rosewood / Kikar hardwood frame with directional studio lighting
        c.save();
        Path outerClip = new Path(); outerClip.addRoundRect(full, outerRad, outerRad, Path.Direction.CW); c.clipPath(outerClip);
        drawWoodRail(c, p, s, new float[]{0,0, sz,0, inL+inSz,inT, inL,inT},
                new LinearGradient(0, 0, sz, pad, new int[]{0xFF8B4724, 0xFF632D14, 0xFF471E0B}, null, Shader.TileMode.CLAMP), true, sz, pad);
        drawWoodRail(c, p, s, new float[]{0,0, inL,inT, inL,inT+inSz, 0,sz},
                new LinearGradient(0, 0, pad, sz, new int[]{0xFF80401E, 0xFF5A2710, 0xFF3E1909}, null, Shader.TileMode.CLAMP), false, sz, pad);
        drawWoodRail(c, p, s, new float[]{sz,0, sz,sz, inL+inSz,inT+inSz, inL+inSz,inT},
                new LinearGradient(inL+inSz, 0, sz, sz, new int[]{0xFF542510, 0xFF361508, 0xFF1F0A03}, null, Shader.TileMode.CLAMP), false, sz, pad);
        drawWoodRail(c, p, s, new float[]{0,sz, inL,inT+inSz, inL+inSz,inT+inSz, sz,sz},
                new LinearGradient(0, inT+inSz, sz, sz, new int[]{0xFF481E0B, 0xFF2B1005, 0xFF170702}, null, Shader.TileMode.CLAMP), true, sz, pad);

        // Miter joint seams & varnished outer rim catchlight
        s.setColor(0x88140602); s.setStrokeWidth(Math.max(1.2f, sz * 0.0028f));
        c.drawLine(0, 0, inL, inT, s); c.drawLine(sz, 0, inL + inSz, inT, s);
        c.drawLine(0, sz, inL, inT + inSz, s); c.drawLine(sz, sz, inL + inSz, inT + inSz, s);

        // Brushed-brass curved tournament corner caps with micro-rivets
        float br = pad * 0.96f, riv = Math.max(1.6f, sz * 0.0052f);
        float[][] corners = {{0,0,1,1}, {sz,0,-1,1}, {0,sz,1,-1}, {sz,sz,-1,-1}};
        for (float[] cn : corners) {
            p.setShader(new LinearGradient(cn[0], cn[1], cn[0] + cn[2] * br, cn[1] + cn[3] * br,
                    new int[]{0xFFF4DC9E, 0xFFC79B51, 0xFF7B5723}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cn[0] + cn[2] * br * 0.22f, cn[1] + cn[3] * br * 0.22f, br * 0.72f, p); p.setShader(null);
            s.setColor(0x882E1807); s.setStrokeWidth(Math.max(1f, sz * 0.0024f));
            c.drawCircle(cn[0] + cn[2] * br * 0.22f, cn[1] + cn[3] * br * 0.22f, br * 0.72f, s);
            p.setColor(0xFF5A3B14); c.drawCircle(cn[0] + cn[2] * pad * 0.48f, cn[1] + cn[3] * pad * 0.48f, riv, p);
            p.setColor(0xAAFFF0C8); c.drawCircle(cn[0] + cn[2] * pad * 0.48f - riv * 0.28f, cn[1] + cn[3] * pad * 0.48f - riv * 0.28f, riv * 0.45f, p);
        }
        c.restore();

        // Outer varnished bevel highlight/shadow stroke
        s.setShader(new LinearGradient(0, 0, sz, sz, 0x88FFDDB4, 0x990D0401, Shader.TileMode.CLAMP));
        s.setStrokeWidth(Math.max(2f, sz * 0.0056f));
        c.drawRoundRect(new RectF(s.getStrokeWidth() * 0.5f, s.getStrokeWidth() * 0.5f, sz - s.getStrokeWidth() * 0.5f, sz - s.getStrokeWidth() * 0.5f), outerRad, outerRad, s);
        s.setShader(null);

        // 2. Satin Birch Plywood Surface + fine wood grain + subtle boric powder bloom
        p.setShader(new RadialGradient(play.centerX() - inSz * 0.14f, play.centerY() - inSz * 0.14f, inSz * 0.90f,
                new int[]{0xFFFFF7E3, 0xFFF5E3BA, 0xFFE6C88F, 0xFFD9B679}, new float[]{0f, 0.36f, 0.78f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(play, innerRad, innerRad, p); p.setShader(null);

        c.save();
        Path playClip = new Path(); playClip.addRoundRect(play, innerRad, innerRad, Path.Direction.CW); c.clipPath(playClip);
        Random grng = new Random(2026L); Path gp = new Path();
        for (int i = 0; i < 48; i++) {
            float gy = inT + (inSz / 48f) * (i + 0.25f), wv = (grng.nextFloat() - 0.5f) * inSz * 0.028f;
            s.setColor(i % 3 == 0 ? 0x1A8F5E28 : 0x0F7A4D1E); s.setStrokeWidth(Math.max(0.8f, sz * (0.0018f + grng.nextFloat() * 0.0015f)));
            gp.reset(); gp.moveTo(inL, gy); gp.quadTo(inL + inSz * 0.5f, gy + wv, inL + inSz, gy - wv * 0.55f); c.drawPath(gp, s);
        }
        // Subtle boric-acid powder dusting micro-texture across center playing zone
        p.setColor(0x18FFFFFF);
        for (int i = 0; i < 160; i++) {
            float px = inL + (0.12f + grng.nextFloat() * 0.76f) * inSz, py = inT + (0.12f + grng.nextFloat() * 0.76f) * inSz;
            c.drawCircle(px, py, Math.max(0.7f, sz * (0.0012f + grng.nextFloat() * 0.0018f)), p);
        }

        // Deep recessed wood bumper cushion shadows cast onto birch surface
        float shW = inSz * 0.044f;
        p.setShader(new LinearGradient(inL, inT, inL, inT + shW, 0x5E1A0802, 0x00000000, Shader.TileMode.CLAMP)); c.drawRect(inL, inT, inL + inSz, inT + shW, p);
        p.setShader(new LinearGradient(inL, inT, inL + shW, inT, 0x4E1A0802, 0x00000000, Shader.TileMode.CLAMP)); c.drawRect(inL, inT, inL + shW, inT + inSz, p);
        p.setShader(new LinearGradient(inL, inT + inSz, inL, inT + inSz - shW * 0.65f, 0x261A0802, 0x00000000, Shader.TileMode.CLAMP)); c.drawRect(inL, inT + inSz - shW * 0.65f, inL + inSz, inT + inSz, p);
        p.setShader(new LinearGradient(inL + inSz, inT, inL + inSz - shW * 0.65f, inT, 0x261A0802, 0x00000000, Shader.TileMode.CLAMP)); c.drawRect(inL + inSz - shW * 0.65f, inT, inL + inSz, inT + inSz, p);
        p.setShader(null);

        // 3. Ornate Tournament Center Mughal Compass Rose
        float cx = play.centerX(), cy = play.centerY(), rOuter = inSz * 0.142f;
        s.setColor(0xFF9E1A24); s.setStrokeWidth(Math.max(1.8f, sz * 0.0046f)); c.drawCircle(cx, cy, rOuter, s);
        s.setColor(0xFF1F1814); s.setStrokeWidth(Math.max(1.1f, sz * 0.0024f)); c.drawCircle(cx, cy, rOuter * 0.91f, s);
        s.setColor(0x559E1A24); c.drawCircle(cx, cy, rOuter * 0.56f, s);

        // Decorative outer scalloped lotus petals + 8-point two-tone star facets
        Path facet = new Path();
        for (int i = 0; i < 8; i++) {
            double aTip = Math.toRadians(i * 45.0 - 90.0), aL = Math.toRadians(i * 45.0 - 112.5), aR = Math.toRadians(i * 45.0 - 67.5);
            float tX = cx + (float) Math.cos(aTip) * rOuter * 0.89f, tY = cy + (float) Math.sin(aTip) * rOuter * 0.89f;
            float lX = cx + (float) Math.cos(aL) * rOuter * 0.28f, lY = cy + (float) Math.sin(aL) * rOuter * 0.28f;
            float rX = cx + (float) Math.cos(aR) * rOuter * 0.28f, rY = cy + (float) Math.sin(aR) * rOuter * 0.28f;
            float mX = cx + (float) Math.cos(aL) * rOuter * 0.64f, mY = cy + (float) Math.sin(aL) * rOuter * 0.64f;
            // Secondary delicate diamond petal between primary compass points
            s.setColor(0xAA231B16); s.setStrokeWidth(Math.max(0.9f, sz * 0.0020f));
            c.drawLine(cx, cy, mX, mY, s);
            p.setColor(0xFF9E1A24); c.drawCircle(mX, mY, Math.max(1.2f, sz * 0.0042f), p);

            facet.reset(); facet.moveTo(cx, cy); facet.lineTo(tX, tY); facet.lineTo(lX, lY); facet.close();
            p.setColor(i % 2 == 0 ? 0xFFB31E2A : 0xFF241D18); c.drawPath(facet, p);
            facet.reset(); facet.moveTo(cx, cy); facet.lineTo(tX, tY); facet.lineTo(rX, rY); facet.close();
            p.setColor(i % 2 == 0 ? 0xFF241D18 : 0xFFD99A5B); c.drawPath(facet, p);
        }
        p.setColor(0xFFFFF5DC); c.drawCircle(cx, cy, inSz * 0.038f, p);
        p.setColor(0xFFC41E2D); c.drawCircle(cx, cy, inSz * 0.031f, p);
        s.setColor(0xFF1F1814); s.setStrokeWidth(Math.max(1.1f, sz * 0.0025f)); c.drawCircle(cx, cy, inSz * 0.031f, s);

        // 4. Four Tournament Double Baselines + Red/Cream Bullseye Base Circles
        drawCachedBaseline(c, p, s, inL, inT, inSz, 0.21f, 0.818f, 0.79f, 0.818f, true, sz);
        drawCachedBaseline(c, p, s, inL, inT, inSz, 0.21f, 0.182f, 0.79f, 0.182f, true, sz);
        drawCachedBaseline(c, p, s, inL, inT, inSz, 0.182f, 0.21f, 0.182f, 0.79f, false, sz);
        drawCachedBaseline(c, p, s, inL, inT, inSz, 0.818f, 0.21f, 0.818f, 0.79f, false, sz);

        // 5. Four Traditional Diagonal Foul Arrows + Curved Crescent Arcs & Barbed Arrowheads
        s.setColor(0xFF211A15); s.setStrokeWidth(Math.max(1.2f, sz * 0.0030f));
        for (float[] pk : POCKETS) {
            float dx = pk[0] < 0.5f ? -1f : 1f, dy = pk[1] < 0.5f ? -1f : 1f;
            float x1 = inL + (0.5f + dx * 0.155f) * inSz, y1 = inT + (0.5f + dy * 0.155f) * inSz;
            float x2 = inL + (0.5f + dx * 0.355f) * inSz, y2 = inT + (0.5f + dy * 0.355f) * inSz;
            c.drawLine(x1, y1, x2, y2, s);
            float arcR = inSz * 0.045f, arcCx = x1 + dx * arcR * 0.46f, arcCy = y1 + dy * arcR * 0.46f;
            float baseAng = (float) Math.toDegrees(Math.atan2(-dy, -dx));
            c.drawArc(new RectF(arcCx - arcR, arcCy - arcR, arcCx + arcR, arcCy + arcR), baseAng - 56f, 112f, false, s);
            double a = Math.atan2(y2 - y1, x2 - x1); float ah = inSz * 0.022f;
            c.drawLine(x2, y2, x2 - (float) Math.cos(a - 0.52) * ah, y2 - (float) Math.sin(a - 0.52) * ah, s);
            c.drawLine(x2, y2, x2 - (float) Math.cos(a + 0.52) * ah, y2 - (float) Math.sin(a + 0.52) * ah, s);
            // Tiny decorative arrowhead barbs at crescent tips
            for (float sign : new float[]{-1f, 1f}) {
                double ta = Math.toRadians(baseAng + sign * 56f);
                float tx = arcCx + (float) Math.cos(ta) * arcR, ty = arcCy + (float) Math.sin(ta) * arcR;
                p.setColor(0xFF211A15); c.drawCircle(tx, ty, Math.max(1f, sz * 0.0026f), p);
            }
        }

        // 6. Recessed Deep Corner Pockets with Beveled Wood Rim & Braided Cotton Net Mesh
        float pkR = inSz * 0.052f;
        for (float[] pk : POCKETS) {
            float px = inL + pk[0] * inSz, py = inT + pk[1] * inSz;
            // Lit beveled plywood rim around pocket cutout
            p.setShader(new LinearGradient(px - pkR, py - pkR, px + pkR, py + pkR, 0xFF3E1E0C, 0xFFE9C992, Shader.TileMode.CLAMP));
            c.drawCircle(px, py, pkR * 1.13f, p); p.setShader(null);
            // Deep cavity gradient
            p.setShader(new RadialGradient(px + pkR * 0.16f, py + pkR * 0.16f, pkR * 1.12f,
                    new int[]{0xFF141110, 0xFF0A0808, 0xFF030202}, new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(px, py, pkR, p); p.setShader(null);

            c.save(); Path pkClip = new Path(); pkClip.addCircle(px, py, pkR * 0.90f, Path.Direction.CW); c.clipPath(pkClip);
            s.setColor(0x32E7D3AA); s.setStrokeWidth(Math.max(0.8f, sz * 0.0019f));
            float step = pkR * 0.42f;
            for (float o = -pkR; o <= pkR; o += step) {
                c.drawLine(px + o - pkR, py - pkR, px + o + pkR, py + pkR, s);
                c.drawLine(px + o + pkR, py - pkR, px + o - pkR, py + pkR, s);
            }
            c.restore();
            s.setColor(0x991B0C04); s.setStrokeWidth(Math.max(1.5f, sz * 0.0038f)); c.drawCircle(px, py, pkR, s);
        }
        c.restore();

        // Crisp recessed inner rebound frame lip with subtle catchlight on bottom-right cushion
        s.setColor(0xFF1C0B04); s.setStrokeWidth(Math.max(2.2f, sz * 0.0056f)); c.drawRoundRect(play, innerRad, innerRad, s);
        s.setColor(0x35FFDDB0); s.setStrokeWidth(Math.max(1f, sz * 0.0024f));
        c.drawRoundRect(new RectF(play.left - 1.5f, play.top - 1.5f, play.right + 1.5f, play.bottom + 1.5f), innerRad + 1.5f, innerRad + 1.5f, s);
    }

    private static void drawWoodRail(Canvas c, Paint p, Paint s, float[] pts, Shader grad, boolean horiz, float sz, float pad) {
        Path rail = new Path(); rail.moveTo(pts[0], pts[1]); rail.lineTo(pts[2], pts[3]); rail.lineTo(pts[4], pts[5]); rail.lineTo(pts[6], pts[7]); rail.close();
        p.setShader(grad); c.drawPath(rail, p); p.setShader(null);
        c.save(); c.clipPath(rail);
        s.setColor(0x28180802); s.setStrokeWidth(Math.max(1f, sz * 0.0024f));
        for (int i = 0; i < 12; i++) {
            float off = (i + 0.4f) * (pad / 12f);
            if (horiz) { float y = (pts[1] == 0 ? 0 : sz - pad) + off; c.drawLine(0, y, sz, y, s); }
            else { float x = (pts[0] == 0 ? 0 : sz - pad) + off; c.drawLine(x, 0, x, sz, s); }
        }
        c.restore();
    }

    private static void drawCachedBaseline(Canvas c, Paint p, Paint s, float inL, float inT, float inSz,
                                           float x1, float y1, float x2, float y2, boolean horiz, float sz) {
        float th = inSz * 0.021f, ax1 = inL + x1 * inSz, ay1 = inT + y1 * inSz, ax2 = inL + x2 * inSz, ay2 = inT + y2 * inSz;
        s.setColor(0xFF211914);
        if (horiz) {
            s.setStrokeWidth(Math.max(1.5f, sz * 0.0038f)); c.drawLine(ax1, ay1 - th, ax2, ay2 - th, s);
            s.setStrokeWidth(Math.max(1.0f, sz * 0.0023f)); c.drawLine(ax1, ay1 + th, ax2, ay2 + th, s);
        } else {
            s.setStrokeWidth(Math.max(1.5f, sz * 0.0038f)); c.drawLine(ax1 - th, ay1, ax2 - th, ay2, s);
            s.setStrokeWidth(Math.max(1.0f, sz * 0.0023f)); c.drawLine(ax1 + th, ay1, ax2 + th, ay2, s);
        }
        float[] ex = {ax1, ax2}, ey = {ay1, ay2};
        for (int i = 0; i < 2; i++) {
            p.setColor(0xFFC41E2D); c.drawCircle(ex[i], ey[i], th * 0.96f, p);
            s.setColor(0xFFFFF4D8); s.setStrokeWidth(Math.max(0.9f, sz * 0.0022f)); c.drawCircle(ex[i], ey[i], th * 0.54f, s);
            s.setColor(0xFF211914); s.setStrokeWidth(Math.max(1.2f, sz * 0.0030f)); c.drawCircle(ex[i], ey[i], th * 1.00f, s);
        }
    }

    // ==================== HYPER-REALISTIC 3D LATHE-TURNED COINS & PEARL STRIKER ====================

    private void rebuildPieceCaches(int bmpSz) {
        cachedPiecePx = bmpSz;
        for (int i = 0; i < pieceCache.length; i++) {
            if (pieceCache[i] != null && !pieceCache[i].isRecycled()) pieceCache[i].recycle();
            Bitmap bmp = Bitmap.createBitmap(bmpSz, bmpSz, Bitmap.Config.ARGB_8888);
            drawRealisticDisc(new Canvas(bmp), i, bmpSz * 0.5f, bmpSz * 0.5f, bmpSz * 0.43f);
            pieceCache[i] = bmp;
        }
    }

    /** Renders beveled, lathe-turned 3D wooden Carrom coins with wood grain & dual-lit grooves, plus tournament pearl acrylic striker. */
    private static void drawRealisticDisc(Canvas c, int kind, float cx, float cy, float r) {
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE); s.setStrokeCap(Paint.Cap.ROUND);
        RectF ov = new RectF();

        // Subtle 3D cylindrical side-wall thickness offset toward bottom-right
        int sideCol = kind == 0 ? 0xFF9F7A48 : (kind == 1 ? 0xFF0A090C : (kind == 2 ? 0xFF5A0610 : (kind == 3 ? 0xFF8AA2C8 : 0xFFA53B3B)));
        f.setColor(sideCol); c.drawCircle(cx + r * 0.035f, cy + r * 0.045f, r * 0.99f, f);

        if (kind == 0) { // POLISHED BOXWOOD WHITE COIN
            f.setShader(new RadialGradient(cx - r * 0.34f, cy - r * 0.34f, r * 1.48f,
                    new int[]{0xFFFFFEF8, 0xFFF7E7C6, 0xFFE2C38E, 0xFFB8925C}, new float[]{0f, 0.38f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, f); f.setShader(null);
            drawCoinWoodGrain(c, cx, cy, r, 0x1E8F6430);
            drawTurnedGroove(c, s, cx, cy, r * 0.78f, r * 0.075f, 0x998B6838, 0xCCFFFFFF);
            drawTurnedGroove(c, s, cx, cy, r * 0.50f, r * 0.068f, 0x888B6838, 0xAAFFFFFF);
            drawTurnedGroove(c, s, cx, cy, r * 0.24f, r * 0.055f, 0x778B6838, 0x99FFFFFF);
            f.setColor(0x669C7744); c.drawCircle(cx, cy, r * 0.09f, f);
            s.setColor(0xFF7B5A2E); s.setStrokeWidth(Math.max(1.1f, r * 0.065f)); c.drawCircle(cx, cy, r * 0.97f, s);

        } else if (kind == 1) { // POLISHED ROSEWOOD-EBONY BLACK COIN
            f.setShader(new RadialGradient(cx - r * 0.34f, cy - r * 0.34f, r * 1.48f,
                    new int[]{0xFF6B6E7D, 0xFF333640, 0xFF17191F, 0xFF0A0B0E}, new float[]{0f, 0.36f, 0.75f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, f); f.setShader(null);
            drawCoinWoodGrain(c, cx, cy, r, 0x229CA6BC);
            drawTurnedGroove(c, s, cx, cy, r * 0.78f, r * 0.075f, 0xCC06070A, 0x88B2BCD4);
            drawTurnedGroove(c, s, cx, cy, r * 0.50f, r * 0.068f, 0xBB06070A, 0x77A4AEBF);
            drawTurnedGroove(c, s, cx, cy, r * 0.24f, r * 0.055f, 0xAA06070A, 0x669DA7BA);
            f.setColor(0x66AEB8CE); c.drawCircle(cx, cy, r * 0.09f, f);
            s.setColor(0xFF07080B); s.setStrokeWidth(Math.max(1.1f, r * 0.065f)); c.drawCircle(cx, cy, r * 0.97f, s);

        } else if (kind == 2) { // LACQUERED RUBY-CRIMSON QUEEN COIN WITH GOLD INLAY
            f.setShader(new RadialGradient(cx - r * 0.34f, cy - r * 0.34f, r * 1.48f,
                    new int[]{0xFFFF7A88, 0xFFD91E36, 0xFF960E1F, 0xFF5C0611}, new float[]{0f, 0.36f, 0.76f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, f); f.setShader(null);
            drawCoinWoodGrain(c, cx, cy, r, 0x1EFFE0B0);
            drawTurnedGroove(c, s, cx, cy, r * 0.78f, r * 0.072f, 0xFF6B0915, 0xFFF4CF73);
            drawTurnedGroove(c, s, cx, cy, r * 0.52f, r * 0.058f, 0xAA6B0915, 0xDDFFE59A);
            // Tiny golden 8-point royal crown star in center
            Path star = new Path();
            for (int i = 0; i < 16; i++) {
                double a = Math.toRadians(i * 22.5 - 90.0); float sr = (i % 2 == 0) ? r * 0.32f : r * 0.14f;
                float px = cx + (float) Math.cos(a) * sr, py = cy + (float) Math.sin(a) * sr;
                if (i == 0) star.moveTo(px, py); else star.lineTo(px, py);
            }
            star.close(); f.setColor(0xFFF6D57E); c.drawPath(star, f);
            f.setColor(0xFFB51629); c.drawCircle(cx, cy, r * 0.09f, f);
            s.setColor(0xFF4F050E); s.setStrokeWidth(Math.max(1.1f, r * 0.065f)); c.drawCircle(cx, cy, r * 0.97f, s);

        } else { // TOURNAMENT PEARL ACRYLIC STRIKER (kind==3 valid, kind==4 invalid)
            boolean valid = (kind == 3);
            f.setShader(new RadialGradient(cx - r * 0.32f, cy - r * 0.32f, r * 1.48f,
                    valid ? new int[]{0xFFFFFFFF, 0xFFF5F7FF, 0xFFD9E3F5, 0xFFAEBED9} : new int[]{0xFFFFEDED, 0xFFFFC4C4, 0xFFF28B8B, 0xFFD45252},
                    new float[]{0f, 0.38f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, f); f.setShader(null);

            int ringOuter = valid ? 0xFF1D3E9E : 0xFFB91C1C, ringAccent = valid ? 0xFFD4A441 : 0xFFFCA5A5, ringInner = valid ? 0xFF3B82F6 : 0xFFEF4444;
            s.setColor(ringOuter); s.setStrokeWidth(Math.max(1.8f, r * 0.11f)); c.drawCircle(cx, cy, r * 0.81f, s);
            s.setColor(ringAccent); s.setStrokeWidth(Math.max(1.0f, r * 0.045f)); c.drawCircle(cx, cy, r * 0.69f, s);
            s.setColor(ringInner); s.setStrokeWidth(Math.max(1.2f, r * 0.055f)); c.drawCircle(cx, cy, r * 0.54f, s);

            // Tournament 8-point inlaid compass medallion
            Path star = new Path();
            for (int i = 0; i < 16; i++) {
                double a = Math.toRadians(i * 22.5 - 90.0); float sr = (i % 2 == 0) ? r * 0.48f : r * 0.18f;
                float px = cx + (float) Math.cos(a) * sr, py = cy + (float) Math.sin(a) * sr;
                if (i == 0) star.moveTo(px, py); else star.lineTo(px, py);
            }
            star.close(); f.setColor(ringOuter); c.drawPath(star, f);
            f.setColor(ringAccent); c.drawCircle(cx, cy, r * 0.16f, f);
            f.setColor(Color.WHITE); c.drawCircle(cx, cy, r * 0.09f, f);
            s.setColor(valid ? 0xFF1A3482 : 0xFF7F1D1D); s.setStrokeWidth(Math.max(1.2f, r * 0.065f)); c.drawCircle(cx, cy, r * 0.97f, s);
        }

        // Studio glossy chamfer specular arc along upper-left edge
        ov.set(cx - r * 0.89f, cy - r * 0.89f, cx + r * 0.89f, cy + r * 0.89f);
        s.setColor(kind == 1 ? 0x77E2EAFF : 0xAAFFFFFF); s.setStrokeWidth(Math.max(1f, r * 0.055f));
        c.drawArc(ov, 195f, 75f, false, s);
    }

    private static void drawCoinWoodGrain(Canvas c, float cx, float cy, float r, int col) {
        c.save(); Path clip = new Path(); clip.addCircle(cx, cy, r * 0.94f, Path.Direction.CW); c.clipPath(clip);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG); g.setStyle(Paint.Style.STROKE); g.setColor(col); g.setStrokeWidth(Math.max(0.8f, r * 0.045f));
        Path p = new Path();
        for (int i = -2; i <= 2; i++) {
            float y = cy + i * r * 0.32f; p.reset(); p.moveTo(cx - r, y - r * 0.12f); p.quadTo(cx, y + r * 0.18f, cx + r, y - r * 0.08f); c.drawPath(p, g);
        }
        c.restore();
    }

    private static void drawTurnedGroove(Canvas c, Paint s, float cx, float cy, float gr, float sw, int darkCol, int hiCol) {
        s.setColor(darkCol); s.setStrokeWidth(Math.max(1.0f, sw)); c.drawCircle(cx, cy, gr, s);
        s.setColor(hiCol); s.setStrokeWidth(Math.max(0.75f, sw * 0.56f));
        RectF ov = new RectF(cx - gr, cy - gr, cx + gr, cy + gr);
        c.drawArc(ov, 15f, 110f, false, s); // Catchlight along bottom-right inner groove wall
    }

    // ==================== MAIN GAME RENDERING ====================

    public void draw(Canvas c) {
        if (boardRect.width() <= 1f || boardRect.height() <= 1f) return;

        // Grounded studio drop shadow under the wooden Carrom frame
        paint.setColor(0x62000000);
        tmpRect.set(boardRect.left + 4f * dp, boardRect.top + 8f * dp, boardRect.right + 5f * dp, boardRect.bottom + 11f * dp);
        c.drawRoundRect(tmpRect, boardRect.width() * 0.072f, boardRect.width() * 0.072f, paint);

        Bitmap bc = boardCache;
        if (bc != null && !bc.isRecycled()) { srcRect.set(0, 0, bc.getWidth(), bc.getHeight()); c.drawBitmap(bc, srcRect, boardRect, bmpPaint); }

        float pad = boardRect.width() * FRAME_FRAC, inL = boardRect.left + pad, inT = boardRect.top + pad, inSz = boardRect.width() - pad * 2f;
        if (inSz <= 1f) return;

        // 1. Smooth pocket-drop shrinking & fading animations
        for (int i = 0; i < pocketDrops.size(); i++) {
            PocketDrop d = pocketDrops.get(i); float t = d.progress, sc = Math.max(0.18f, 1f - t * 0.78f);
            float px = inL + (d.startX + (d.pkX - d.startX) * t) * inSz, py = inT + (d.startY + (d.pkY - d.startY) * t) * inSz;
            bmpPaint.setAlpha(Math.max(0, Math.min(255, (int) ((1f - t * 0.85f) * 255f))));
            drawCachedPiece(c, d.type, px, py, d.radius * inSz * sc, false);
        }
        bmpPaint.setAlpha(255);

        // 2. Slingshot Aiming Guide + Cushion Bounce / Ghost Coin Preview
        if (aiming && striker != null && !striker.pocketed) drawAimGuide(c, inL, inT, inSz);

        // 3. Active Coins & Striker with dual-layer contact + directional cast shadows
        for (int i = 0; i < pieces.size(); i++) {
            Piece p = pieces.get(i); if (p.pocketed) continue;
            float px = inL + p.x * inSz, py = inT + p.y * inSz, pr = p.radius * inSz;
            int cacheIdx = p.type == 3 ? (((phase != 0 && phase != 1) || isStrikerPlacementValid()) ? 3 : 4) : p.type;
            drawCachedPiece(c, cacheIdx, px, py, pr, true);
        }

        // 4. Striker Position Slider Rail & Floating Rules Toast Pill
        drawSlider(c);
        if (toastTimer > 0f && !toastText.isEmpty()) {
            textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(12.5f * dp);
            float tw = Math.min(boardRect.width() - 24f * dp, textPaint.measureText(toastText) + 28f * dp);
            tmpRect.set(boardRect.centerX() - tw * 0.5f, boardRect.top + 12f * dp, boardRect.centerX() + tw * 0.5f, boardRect.top + 40f * dp);
            paint.setColor(colToastBg); c.drawRoundRect(tmpRect, 14f * dp, 14f * dp, paint);
            textPaint.setColor(colToastText); c.drawText(toastText, tmpRect.centerX(), tmpRect.centerY() + 4.5f * dp, textPaint);
        }
    }

    private void drawCachedPiece(Canvas c, int cacheIdx, float px, float py, float pr, boolean withShadow) {
        if (withShadow) {
            paint.setColor(0x36000000); c.drawCircle(px + pr * 0.20f, py + pr * 0.24f, pr * 1.06f, paint);
            paint.setColor(0x46000000); c.drawCircle(px + pr * 0.09f, py + pr * 0.11f, pr * 1.01f, paint);
        }
        Bitmap bmp = pieceCache[cacheIdx];
        if (bmp != null && !bmp.isRecycled()) {
            float drawR = pr * 1.16f; tmpRect.set(px - drawR, py - drawR, px + drawR, py + drawR);
            srcRect.set(0, 0, bmp.getWidth(), bmp.getHeight()); c.drawBitmap(bmp, srcRect, tmpRect, bmpPaint);
        }
    }

    private void drawAimGuide(Canvas c, float inL, float inT, float inSz) {
        float sx = inL + striker.x * inSz, sy = inT + striker.y * inSz, px = sx - aimX, py = sy - aimY, pd = (float) Math.hypot(px, py);
        float maxP = inSz * 0.28f, pow = Math.min(1f, pd / maxP); if (pd <= 12f * dp) return;

        strokePaint.setColor(pow < 0.45f ? 0xAA24C965 : (pow < 0.78f ? 0xAAF59E0B : 0xAAEF473A));
        strokePaint.setStrokeWidth(3.2f * dp); c.drawCircle(sx, sy, striker.radius * inSz + pow * 38f * dp, strokePaint);

        float nx = px / pd, ny = py / pd, maxRay = 0.22f + pow * 0.56f, hitT = maxRay;
        boolean hitWallX = false, hitWallY = false, hitCoin = false;
        float minW = 0.036f + striker.radius, maxW = 0.964f - striker.radius;
        if (nx > 1e-4f) { float t = (maxW - striker.x) / nx; if (t > 0f && t < hitT) { hitT = t; hitWallX = true; hitWallY = false; } }
        else if (nx < -1e-4f) { float t = (minW - striker.x) / nx; if (t > 0f && t < hitT) { hitT = t; hitWallX = true; hitWallY = false; } }
        if (ny > 1e-4f) { float t = (maxW - striker.y) / ny; if (t > 0f && t < hitT) { hitT = t; hitWallY = true; hitWallX = false; } }
        else if (ny < -1e-4f) { float t = (minW - striker.y) / ny; if (t > 0f && t < hitT) { hitT = t; hitWallY = true; hitWallX = false; } }

        for (Piece p : pieces) {
            if (p == striker || p.pocketed) continue;
            float ox = p.x - striker.x, oy = p.y - striker.y, proj = ox * nx + oy * ny; if (proj <= 0f) continue;
            float perp2 = (ox * ox + oy * oy) - proj * proj, sumR = striker.radius + p.radius;
            if (perp2 < sumR * sumR) {
                float t = proj - (float) Math.sqrt(sumR * sumR - perp2);
                if (t > 0f && t < hitT) { hitT = t; hitCoin = true; hitWallX = false; hitWallY = false; }
            }
        }
        float endX = inL + (striker.x + nx * hitT) * inSz, endY = inT + (striker.y + ny * hitT) * inSz;
        strokePaint.setColor(0xEEFFFFFF); strokePaint.setStrokeWidth(2.6f * dp); strokePaint.setPathEffect(aimDash);
        c.drawLine(sx, sy, endX, endY, strokePaint);
        if ((hitWallX || hitWallY) && hitT < maxRay) {
            float rem = Math.min(0.18f, maxRay - hitT) * inSz, rnx = hitWallX ? -nx : nx, rny = hitWallY ? -ny : ny;
            strokePaint.setColor(0x88FFFFFF); c.drawLine(endX, endY, endX + rnx * rem, endY + rny * rem, strokePaint);
        }
        strokePaint.setPathEffect(null);
        if (hitCoin) { strokePaint.setColor(0xBBFFFFFF); strokePaint.setStrokeWidth(1.8f * dp); c.drawCircle(endX, endY, striker.radius * inSz, strokePaint); }
        strokePaint.setColor(0x99EF473A); strokePaint.setStrokeWidth(2.4f * dp);
        c.drawLine(sx, sy, sx - nx * Math.min(pd, maxP), sy - ny * Math.min(pd, maxP), strokePaint);
    }

    private void drawSlider(Canvas c) {
        float cr = Math.min(sliderRect.width(), sliderRect.height()) * 0.5f;
        paint.setColor(colCard); c.drawRoundRect(sliderRect, cr, cr, paint);
        strokePaint.setColor(colCardBorder); strokePaint.setStrokeWidth(1.5f * dp); c.drawRoundRect(sliderRect, cr, cr, strokePaint);
        strokePaint.setColor(colSliderTrack); strokePaint.setStrokeWidth(4.5f * dp);
        if (sliderVertical) c.drawLine(sliderRect.centerX(), sliderRect.top + 18f * dp, sliderRect.centerX(), sliderRect.bottom - 18f * dp, strokePaint);
        else c.drawLine(sliderRect.left + 18f * dp, sliderRect.centerY(), sliderRect.right - 18f * dp, sliderRect.centerY(), strokePaint);

        float f = striker != null ? Math.max(0f, Math.min(1f, (striker.x - 0.215f) / (0.785f - 0.215f))) : 0.5f;
        float kx = sliderVertical ? sliderRect.centerX() : (sliderRect.left + 18f * dp + f * (sliderRect.width() - 36f * dp));
        float ky = sliderVertical ? (sliderRect.top + 18f * dp + f * (sliderRect.height() - 36f * dp)) : sliderRect.centerY();
        paint.setColor(colPillTile); c.drawCircle(kx, ky, 15f * dp, paint);
        paint.setColor(COL_BTN_BLUE); c.drawCircle(kx, ky, 7f * dp, paint);
    }

    /** Renders a realistic miniature rosewood Carrom board & 3D lathe-turned coins for the Hub card. */
    public static void drawMiniPreview(Canvas c, RectF r, float dp) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG); s.setStyle(Paint.Style.STROKE);
        p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, new int[]{0xFF7B3C1D, 0xFF471E0C, 0xFF210B04}, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 14f * dp, 14f * dp, p); p.setShader(null);
        float ins = r.width() * 0.095f; RectF play = new RectF(r.left + ins, r.top + ins, r.right - ins, r.bottom - ins);
        p.setShader(new RadialGradient(play.centerX() - play.width() * 0.15f, play.centerY() - play.height() * 0.15f, play.width() * 0.85f,
                0xFFFFF7E3, 0xFFDCB87A, Shader.TileMode.CLAMP));
        c.drawRoundRect(play, 8f * dp, 8f * dp, p); p.setShader(null);

        p.setColor(0xFF100E0D); float pr = r.width() * 0.064f;
        c.drawCircle(play.left + pr * 1.15f, play.top + pr * 1.15f, pr, p); c.drawCircle(play.right - pr * 1.15f, play.top + pr * 1.15f, pr, p);
        c.drawCircle(play.left + pr * 1.15f, play.bottom - pr * 1.15f, pr, p); c.drawCircle(play.right - pr * 1.15f, play.bottom - pr * 1.15f, pr, p);
        s.setColor(0xFFA81D29); s.setStrokeWidth(1.5f * dp); c.drawCircle(r.centerX(), r.centerY(), r.width() * 0.165f, s);

        float cr = r.width() * 0.060f;
        drawRealisticDisc(c, 2, r.centerX(), r.centerY(), cr);
        drawRealisticDisc(c, 0, r.centerX() - cr * 2.15f, r.centerY(), cr);
        drawRealisticDisc(c, 1, r.centerX() + cr * 2.15f, r.centerY(), cr);
        drawRealisticDisc(c, 3, r.centerX(), play.bottom - r.width() * 0.145f, cr * 1.28f);

        s.setColor(0xFF8C4A26); s.setStrokeWidth(1.3f * dp); c.drawRoundRect(r, 14f * dp, 14f * dp, s);
    }
}