package com.abhinav.ownapp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.*;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import androidx.annotation.NonNull;

@SuppressWarnings("all")
@SuppressLint("ViewConstructor")
public class DriveOnEngine extends View implements Choreographer.FrameCallback {

    public interface GameListener { void onScoreUpdated(int score); void onGameStarted(); }

    // Pre-parsed color constants (zero per-frame Color.parseColor allocations)
    private static final int COL_SHADOW_28 = 0x28000000, COL_SHADOW_24 = 0x24000000, COL_MINIMAP_BG = 0xDD0F172A;
    private static final int COL_CYAN = 0xFF38BDF8, COL_GREEN_BORDER = 0xFF4CD964, COL_GREEN_ACTIVE = 0xFF34C759;
    private static final int COL_RED_ACTIVE = 0xFFEF4444, COL_YELLOW_BOOST = 0xFFFACC15, COL_ORANGE_BOOST = 0xFFF59E0B;
    private static final int COL_BAR_TRACK = 0x3394A3B8, COL_DISABLED_STROKE = 0x5594A3B8;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG), subTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ambientPaint = new Paint(Paint.ANTI_ALIAS_FLAG), bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF tempRect = new RectF(), minimapRect = new RectF();
    private final Path minimapClipPath = new Path();

    private final float dp;
    private final int themeState;
    private final boolean isSunnyDay, isMoonlightMode, isAmoledStarMode;
    private int hudPillBgColor, hudBoxBgColor, hudTitleColor, hudSubTextColor;

    private float screenW, screenH;
    private int safeInsetLeft = 0, safeInsetRight = 0;

    // Cached shaders, HUD metrics & static world minimap bitmap
    private RadialGradient sunnyAmbientShader, moonlightAmbientShader;
    private int cachedModelId = -1, lastSpeedRounded = -1, lastGearBadge = -99;
    private String cachedModelName = "Sports GT", cachedSpeedText = "GEAR 3 • 0 KM/H";
    private float cachedModelTextW = 0f, cachedHornTextW = -1f, minimapWorldSpanPx = 0f;
    private Bitmap minimapWorldBitmap;

    public final DriveOnCar car = new DriveOnCar();
    public final DriveOnWorld world;
    public final DriveOnAudio audio;
    public final DriveOnCrowd crowd;

    private float camX = 0f, camY = 0f, camZoom = 1.0f, starPhase = 0f, driftScoreCarry = 0f;
    private boolean playing = false, paused = false, activityPaused = false, destroyed = false, leftPressed = false, rightPressed = false;
    private int handlingMode = 1, score = 0;

    private final RectF rightCarPillRect = new RectF(), rightHornPillRect = new RectF();
    private final RectF gasPedalRect = new RectF(), brakePedalRect = new RectF(), nitroBtnRect = new RectF();
    private final RectF gearDownRect = new RectF(), gearUpRect = new RectF();
    private final RectF dpadLeftRect = new RectF(), dpadRightRect = new RectF(), engineBtnRect = new RectF();
    private GameListener listener;

    public DriveOnEngine(Context context, int themeState) {
        super(context);
        this.themeState = themeState;
        this.isSunnyDay = (themeState == 0); this.isMoonlightMode = (themeState == 1); this.isAmoledStarMode = (themeState == 2);
        this.dp = context.getResources().getDisplayMetrics().density;
        this.audio = new DriveOnAudio(context); this.audio.setPaused(true);
        this.world = new DriveOnWorld(dp, themeState);
        this.crowd = new DriveOnCrowd(this.world);

        if (isSunnyDay) { hudPillBgColor = 0xFFF4F7F2; hudBoxBgColor = 0xFFFFFFFF; hudTitleColor = 0xFF1B3022; hudSubTextColor = 0xFF4A6B53; }
        else if (isMoonlightMode) { hudPillBgColor = 0xFF162E4F; hudBoxBgColor = 0xFFBAE6FD; hudTitleColor = 0xFFF0F9FF; hudSubTextColor = 0xFF93C5FD; }
        else { hudPillBgColor = 0xFF111624; hudBoxBgColor = 0xFF38BDF8; hudTitleColor = 0xFFF8FAFC; hudSubTextColor = 0xFF94A3B8; }

        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD)); textPaint.setTextAlign(Paint.Align.CENTER);
        subTextPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD)); subTextPaint.setTextAlign(Paint.Align.LEFT);
    }

    public void setSafeInsets(int left, int right) { this.safeInsetLeft = left; this.safeInsetRight = right; invalidate(); }
    public void setGameListener(GameListener listener) { this.listener = listener; }
    public void setVibrationEnabled(boolean enabled) { audio.setVibrationEnabled(enabled); }
    public void setMusicEnabled(boolean enabled) { audio.setSoundEnabled(enabled); }
    public void setHandlingMode(int mode) { this.handlingMode = mode; }
    public boolean isPlaying() { return playing; }

    public void onActivityPause() { activityPaused = true; Choreographer.getInstance().removeFrameCallback(this); audio.setPaused(true); }

    public void onActivityResume() {
        if (destroyed) return;
        activityPaused = false;
        if (!paused) {
            if (playing && car.isEngineOn) audio.setPaused(false);
            Choreographer.getInstance().removeFrameCallback(this);
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    public void onActivityDestroy() {
        if (destroyed) return;
        destroyed = true; Choreographer.getInstance().removeFrameCallback(this);
        audio.release(); recycleMinimapBitmap(); world.releaseCaches();
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); onActivityDestroy(); }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        screenW = w; screenH = h;
        if (w > 0 && h > 0) {
            sunnyAmbientShader = new RadialGradient(screenW * 0.2f, screenH * 0.15f, screenW * 0.55f, new int[]{ 0x22FFFFFF, 0x10FEF08A, Color.TRANSPARENT }, new float[]{ 0f, 0.45f, 1f }, Shader.TileMode.CLAMP);
            moonlightAmbientShader = new RadialGradient(screenW * 0.78f, screenH * 0.18f, screenW * 0.65f, new int[]{ 0x307DD3FC, 0x1638BDF8, 0x28020617 }, new float[]{ 0f, 0.5f, 1f }, Shader.TileMode.CLAMP);
        }
        if (oldw == 0 || oldh == 0) resetGameInternal(false); // Avoid regenerating world & traffic at launch
    }

    public void resetGame() { resetGameInternal(true); }

    private void resetGameInternal(boolean regenerateWorld) {
        score = 0; driftScoreCarry = 0f; car.reset(0f, 0f);
        if (regenerateWorld) { world.generateOpenWorld(); recycleMinimapBitmap(); crowd.reset(world); }
        camX = car.x; camY = car.y; camZoom = 1.0f;
        leftPressed = false; rightPressed = false; playing = false; paused = false;
        audio.setPaused(true); Choreographer.getInstance().removeFrameCallback(this);
        if (!activityPaused && !destroyed) Choreographer.getInstance().postFrameCallback(this);
        invalidate();
    }

    public void pauseGame() {
        paused = true; leftPressed = false; rightPressed = false;
        car.targetSteerInput = 0f; car.steerInput = 0f; car.gasPressed = false; car.brakePressed = false; car.boostPressed = false;
        Choreographer.getInstance().removeFrameCallback(this); audio.setPaused(true);
    }

    public void resumeGame() {
        paused = false; if (playing && car.isEngineOn && !activityPaused) audio.setPaused(false);
        Choreographer.getInstance().removeFrameCallback(this);
        if (!activityPaused && !destroyed) Choreographer.getInstance().postFrameCallback(this);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (paused) return true;
        int action = event.getActionMasked(), index = event.getActionIndex();
        float tx = event.getX(index), ty = event.getY(index);

        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (engineBtnRect.contains(tx, ty)) {
                car.isEngineOn = !car.isEngineOn;
                if (car.isEngineOn) { audio.setPaused(false); audio.startEngineIgnition(car.carModel); } else audio.stopEngineLoop();
                return true;
            }
            if (rightCarPillRect.contains(tx, ty)) {
                car.cycleCarModel(); audio.vibrateTap();
                if (car.isEngineOn && playing) { audio.setPaused(false); audio.switchVehicleImmediate(car.carModel); } else audio.playClickBeep();
                return true;
            }
            if (rightHornPillRect.contains(tx, ty)) { audio.playCarHorn(car.carModel); world.triggerHornWave(car.x, car.y); crowd.onPlayerHorn(car.x, car.y, world); return true; }
            if (gearDownRect.contains(tx, ty)) { car.shiftGearDown(audio); return true; }
            if (gearUpRect.contains(tx, ty)) { car.shiftGearUp(audio); return true; }
            if (!playing) {
                playing = true;
                if (car.isEngineOn) { audio.setPaused(false); audio.startEngineIgnition(car.carModel); }
                if (listener != null) listener.onGameStarted();
            }
        }

        boolean l = false, r = false, gas = false, brake = false, boost = false;
        for (int i = 0; i < event.getPointerCount(); i++) {
            if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) && i == index) continue;
            if (action == MotionEvent.ACTION_CANCEL) break;
            float px = event.getX(i), py = event.getY(i);
            if (dpadLeftRect.contains(px, py)) l = true;
            else if (dpadRightRect.contains(px, py)) r = true;
            else if (gasPedalRect.contains(px, py)) gas = true;
            else if (brakePedalRect.contains(px, py)) brake = true;
            else if (nitroBtnRect.contains(px, py)) { boost = true; gas = true; }
        }
        leftPressed = l; rightPressed = r; car.gasPressed = gas; car.brakePressed = brake; car.boostPressed = boost;
        car.targetSteerInput = (leftPressed && !rightPressed) ? -1f : ((rightPressed && !leftPressed) ? 1f : 0f);
        return true;
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (paused || activityPaused || destroyed) return;
        starPhase += 0.05f;

        if (playing) {
            boolean onRoad = world.isPointOnRoad(car.x, car.y);
            car.updatePhysics(dp, onRoad, handlingMode, audio, world);
            int pts = world.updateAndResolveCollisions(car, audio);
            int policeDelta = crowd.update(car, world, audio, starPhase);
            if (car.isDrifting) {
                driftScoreCarry += 0.35f;
                if (driftScoreCarry >= 1f) { int dPts = (int) driftScoreCarry; driftScoreCarry -= dPts; pts += dPts; }
            }
            if (pts != 0 || policeDelta != 0) {
                score = Math.max(0, score + pts + policeDelta);
                if (listener != null) listener.onScoreUpdated(score);
            }
        }

        float dx = world.getShortestDist(camX, car.x), dy = world.getShortestDist(camY, car.y);
        camX = world.wrapMapCoord(camX + (dx + car.vx * 12f) * 0.12f);
        camY = world.wrapMapCoord(camY + (dy + car.vy * 12f) * 0.12f);
        camZoom += ((1.0f - Math.min(0.24f, (car.speedKmh / 240f) * 0.22f)) - camZoom) * 0.08f;

        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (screenW <= 0 || screenH <= 0) return;

        float halfDiag = ((float) Math.sqrt(screenW * screenW + screenH * screenH) * 0.5f) / camZoom + 64f * dp;
        canvas.save();
        canvas.translate(screenW * 0.5f, screenH * 0.5f);
        canvas.scale(camZoom, camZoom);
        canvas.rotate(-(float) Math.toDegrees(car.angle) - 90f);
        canvas.translate(-camX, -camY);

        world.drawWorldGroundAndRoads(canvas, paint, strokePaint, camX, camY, halfDiag, halfDiag, starPhase);
        car.drawSkidMarksAndSmoke(world, canvas, paint, camX, camY, halfDiag, halfDiag, dp);
        crowd.drawVehiclesAndPolice(canvas, paint, strokePaint, world, camX, camY, halfDiag, halfDiag, starPhase);

        if (car.carModel == DriveOnCar.MODEL_HELICOPTER) {
            world.drawBuildingsAndTrees(canvas, paint, strokePaint, camX, camY, halfDiag, halfDiag, starPhase);
            world.drawPickupsAndWaves(canvas, paint, strokePaint, camX, camY, halfDiag, halfDiag, starPhase, car.carModel);
            car.drawCar(canvas, paint, strokePaint, camX, camY, dp, themeState, starPhase);
        } else {
            car.drawCar(canvas, paint, strokePaint, camX, camY, dp, themeState, starPhase);
            world.drawBuildingsAndTrees(canvas, paint, strokePaint, camX, camY, halfDiag, halfDiag, starPhase);
            world.drawPickupsAndWaves(canvas, paint, strokePaint, camX, camY, halfDiag, halfDiag, starPhase, car.carModel);
        }

        canvas.restore();
        drawAtmosphericLighting(canvas);
        drawLeftMinimap(canvas);
        drawRightSmartPills(canvas);
        drawSpeedometerGearShifterAndPedals(canvas);
        drawDPadControls(canvas);
        crowd.drawPoliceHud(canvas, paint, strokePaint, textPaint, screenW, screenH, safeInsetLeft, safeInsetRight, starPhase);
    }

    private void drawAtmosphericLighting(Canvas canvas) {
        if (isSunnyDay && sunnyAmbientShader != null) { ambientPaint.setShader(sunnyAmbientShader); canvas.drawRect(0, 0, screenW, screenH, ambientPaint); ambientPaint.setShader(null); }
        else if (isMoonlightMode && moonlightAmbientShader != null) { ambientPaint.setShader(moonlightAmbientShader); canvas.drawRect(0, 0, screenW, screenH, ambientPaint); ambientPaint.setShader(null); }
    }

    private void recycleMinimapBitmap() {
        if (minimapWorldBitmap != null) { if (!minimapWorldBitmap.isRecycled()) minimapWorldBitmap.recycle(); minimapWorldBitmap = null; }
    }

    // Pre-renders the entire static minimap (roads, lotus lakes, landmarks & 4-massif shaded-relief Himalaya range) ONCE
    private void ensureMinimapBitmap(float scale) {
        float targetWorldSpan = world.WORLD_SIZE * scale;
        if (minimapWorldBitmap != null && !minimapWorldBitmap.isRecycled() && Math.abs(minimapWorldSpanPx - targetWorldSpan) < 1f) return;
        recycleMinimapBitmap();
        minimapWorldSpanPx = targetWorldSpan;

        int texSize = Math.min(1024, Math.max(512, Math.round(targetWorldSpan * 1.5f)));
        minimapWorldBitmap = Bitmap.createBitmap(texSize, texSize, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(minimapWorldBitmap);
        Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG), msp = new Paint(Paint.ANTI_ALIAS_FLAG);
        msp.setStyle(Paint.Style.STROKE); msp.setStrokeCap(Paint.Cap.ROUND); msp.setStrokeJoin(Paint.Join.ROUND);
        RectF rTmp = new RectF(), rSub = new RectF(); Path pTmp = new Path();
        float texScale = texSize / world.WORLD_SIZE, texDp = dp * (texSize / targetWorldSpan);

        msp.setColor(0x4494A3B8); msp.setStrokeWidth(1.4f * texDp);
        for (int i = 0; i <= DriveOnWorld.GRID_COUNT; i++) { float pos = i * world.gridStep * texScale; c.drawLine(pos, 0f, pos, texSize, msp); c.drawLine(0f, pos, texSize, pos, msp); }

        mp.setStyle(Paint.Style.FILL);
        for (DriveOnWorld.Lake l : world.lakes) {
            float dx = (l.cx + world.WORLD_HALF) * texScale, dy = (l.cy + world.WORLD_HALF) * texScale, lrx = l.rx * texScale, lry = l.ry * texScale;
            rTmp.set(dx - lrx, dy - lry, dx + lrx, dy + lry); mp.setColor(0xFFC7C2B7); c.drawRoundRect(rTmp, 3f * texDp, 3f * texDp, mp);
            rSub.set(dx - lrx * 0.78f, dy - lry * 0.58f, dx + lrx * 0.78f, dy + lry * 0.58f); mp.setColor(0xFF0284C7); c.drawOval(rSub, mp);
            rSub.set(dx - lrx * 0.50f, dy - lry * 0.36f, dx + lrx * 0.50f, dy + lry * 0.36f); mp.setColor(0xFF76C4E5); c.drawOval(rSub, mp);
            mp.setColor(0xFF8BC34A); c.drawCircle(dx - lrx * 0.58f, dy - lry * 0.58f, lrx * 0.28f, mp);
            mp.setColor(Color.WHITE); c.drawCircle(dx + lrx * 0.15f, dy - lry * 0.12f, 1.4f * texDp, mp);
        }

        for (DriveOnWorld.Building b : world.buildings) {
            float dx = (b.rect.centerX() + world.WORLD_HALF) * texScale, dy = (b.rect.centerY() + world.WORLD_HALF) * texScale;
            float sw = b.rect.width() * 0.5f * texScale, sh = b.rect.height() * 0.5f * texScale;
            rTmp.set(dx - sw, dy - sh, dx + sw, dy + sh);
            switch (b.type) {
                case HOTEL_POOL:
                    mp.setColor(0xFFC8B598); c.drawRoundRect(rTmp, 3f * texDp, 3f * texDp, mp);
                    mp.setColor(0xFFB6BEBC); c.drawCircle(dx, dy + sh * 0.12f, sw * 0.56f, mp);
                    mp.setColor(0xFF00B0FF); c.drawCircle(dx, dy + sh * 0.12f, sw * 0.40f, mp);
                    mp.setColor(0xFFEAE3D2); c.drawCircle(dx + sw * 0.05f, dy + sh * 0.10f, sw * 0.16f, mp);
                    mp.setColor(0xFF29C5F6); c.drawRect(dx - sw * 0.65f, dy - sh * 0.60f, dx - sw * 0.38f, dy - sh * 0.44f, mp);
                    mp.setColor(0xFFB87044); c.drawRect(dx - sw * 0.50f, dy - sh * 0.92f, dx + sw * 0.88f, dy - sh * 0.66f, mp); c.drawRect(dx + sw * 0.42f, dy - sh * 0.66f, dx + sw * 0.72f, dy + sh * 0.52f, mp);
                    break;
                case ASTEROID_CRATER:
                    mp.setColor(0xFF9E5B36); c.drawRoundRect(rTmp, 4f * texDp, 4f * texDp, mp);
                    rSub.set(dx - sw * 0.58f, dy - sh * 0.48f, dx + sw * 0.60f, dy + sh * 0.44f); mp.setColor(0xFF4A2518); c.drawOval(rSub, mp);
                    rSub.set(dx - sw * 0.36f, dy - sh * 0.28f, dx + sw * 0.38f, dy + sh * 0.28f); mp.setColor(0xFFA86640); c.drawOval(rSub, mp);
                    mp.setColor(0xFFE6D2BA); c.drawCircle(dx, dy, sw * 0.14f, mp); mp.setColor(0xFFF97316); c.drawCircle(dx + sw * 0.05f, dy, 1.8f * texDp, mp);
                    break;
                case VOLCANO:
                    mp.setColor(0xFF14171F); c.drawRoundRect(rTmp, 4f * texDp, 4f * texDp, mp);
                    rSub.set(dx - sw * 0.78f, dy - sh * 0.74f, dx + sw * 0.78f, dy + sh * 0.74f); mp.setColor(0xFF2E3545); c.drawOval(rSub, mp);
                    msp.setColor(0xFFF97316); msp.setStrokeWidth(2.2f * texDp); c.drawLine(dx, dy, dx + sw * 0.65f, dy + sh * 0.55f, msp);
                    rSub.set(dx - sw * 0.36f, dy - sh * 0.28f, dx + sw * 0.36f, dy + sh * 0.28f); mp.setColor(0xFFDC2626); c.drawOval(rSub, mp);
                    rSub.set(dx - sw * 0.24f, dy - sh * 0.18f, dx + sw * 0.24f, dy + sh * 0.18f); mp.setColor(0xFFF97316); c.drawOval(rSub, mp);
                    mp.setColor(0xFFFEF08A); c.drawCircle(dx, dy + sh * 0.03f, sw * 0.11f, mp); mp.setColor(0xFFE2E8F0); c.drawCircle(dx - sw * 1.26f, dy - sh * 1.28f, sw * 0.14f, mp);
                    break;
                case FOREST:
                    mp.setColor(0xFF15803D); c.drawRoundRect(rTmp, 4f * texDp, 4f * texDp, mp);
                    mp.setColor(0xFF84CC16); c.drawCircle(dx - sw * 0.35f, dy - sh * 0.35f, sw * 0.35f, mp); c.drawCircle(dx + sw * 0.30f, dy + sh * 0.25f, sw * 0.32f, mp);
                    mp.setColor(0xFF22C55E); c.drawCircle(dx + sw * 0.25f, dy - sh * 0.30f, sw * 0.28f, mp); c.drawCircle(dx - sw * 0.25f, dy + sh * 0.30f, sw * 0.30f, mp);
                    break;
                case AMUSEMENT: mp.setColor(0xFFA3E635); c.drawRoundRect(rTmp, 3f * texDp, 3f * texDp, mp); mp.setColor(0xFFF472B6); c.drawCircle(dx, dy, sw * 0.42f, mp); break;
                case HOSPITAL:
                    mp.setColor(0xFFF8FAFC); c.drawRoundRect(rTmp, 2f * texDp, 2f * texDp, mp); mp.setColor(0xFFEF4444);
                    c.drawRect(dx - sw * 0.22f, dy - sh * 0.65f, dx + sw * 0.22f, dy + sh * 0.65f, mp); c.drawRect(dx - sw * 0.65f, dy - sh * 0.22f, dx + sw * 0.65f, dy + sh * 0.22f, mp);
                    break;
                case POLICE: mp.setColor(0xFF2563EB); c.drawRoundRect(rTmp, 2f * texDp, 2f * texDp, mp); mp.setColor(0xFF38BDF8); c.drawCircle(dx, dy, sw * 0.38f, mp); break;
                case AIRPORT:
                    mp.setColor(0xFF475569); c.drawRoundRect(rTmp, 3f * texDp, 3f * texDp, mp);
                    mp.setColor(0xFF1E293B); c.drawRect(dx - sw, dy - sh * 0.22f, dx + sw, dy + sh * 0.12f, mp);
                    mp.setColor(0xFFF5E6CC); c.drawCircle(dx, dy + sh * 0.52f, sw * 0.34f, mp);
                    mp.setColor(0xFF38BDF8); c.drawCircle(dx, dy + sh * 0.52f, sw * 0.18f, mp); c.drawRect(dx - sw * 0.18f, dy - sh * 0.78f, dx + sw * 0.18f, dy - sh * 0.42f, mp);
                    break;
                case NUCLEAR:
                    mp.setColor(0xFF558B2F); c.drawRoundRect(rTmp, 3f * texDp, 3f * texDp, mp); mp.setColor(0xFF0284C7); c.drawRect(dx + sw * 0.72f, dy - sh, dx + sw, dy + sh, mp);
                    mp.setColor(0xFF64748B); c.drawRect(dx - sw * 0.78f, dy - sh * 0.20f, dx - sw * 0.35f, dy + sh * 0.18f, mp); c.drawRect(dx - sw * 0.24f, dy - sh * 0.22f, dx + sw * 0.20f, dy + sh * 0.20f, mp);
                    mp.setColor(0xFFF8FAFC); c.drawCircle(dx - sw * 0.02f, dy - sh * 0.02f, sw * 0.18f, mp);
                    mp.setColor(0xFFCBD5E1); c.drawCircle(dx + sw * 0.28f, dy - sh * 0.48f, sw * 0.18f, mp); c.drawCircle(dx + sw * 0.60f, dy - sh * 0.44f, sw * 0.16f, mp);
                    mp.setColor(Color.WHITE); c.drawCircle(dx + sw * 0.32f, dy - sh * 0.56f, sw * 0.10f, mp); c.drawCircle(dx + sw * 0.64f, dy - sh * 0.52f, sw * 0.09f, mp);
                    mp.setColor(0xFFFACC15); c.drawCircle(dx + sw * 0.44f, dy + sh * 0.44f, 1.8f * texDp, mp);
                    break;
                case CRICKET_STADIUM:
                    mp.setColor(0xFFD6D3CD); c.drawRoundRect(rTmp, 3f * texDp, 3f * texDp, mp);
                    rSub.set(dx - sw * 0.88f, dy - sh * 0.90f, dx + sw * 0.88f, dy + sh * 0.90f); mp.setColor(0xFF334155); c.drawOval(rSub, mp);
                    rSub.set(dx - sw * 0.82f, dy - sh * 0.84f, dx + sw * 0.82f, dy + sh * 0.84f); mp.setColor(0xFFF8FAFC); c.drawOval(rSub, mp);
                    rSub.set(dx - sw * 0.44f, dy - sh * 0.48f, dx + sw * 0.44f, dy + sh * 0.48f); mp.setColor(0xFFD99B26); c.drawOval(rSub, mp);
                    rSub.set(dx - sw * 0.30f, dy - sh * 0.34f, dx + sw * 0.30f, dy + sh * 0.34f); mp.setColor(0xFF4C8535); c.drawOval(rSub, mp);
                    mp.setColor(0xFFE2C799); c.drawRect(dx - 0.8f * texDp, dy - sh * 0.14f, dx + 0.8f * texDp, dy + sh * 0.14f, mp);
                    break;
                case HIMALAYA_MOUNTAINS:
                    c.save(); pTmp.reset(); pTmp.addRoundRect(rTmp, 4f * texDp, 4f * texDp, Path.Direction.CW); c.clipPath(pTmp);
                    mp.setStyle(Paint.Style.FILL); mp.setColor(0xFFF2E4C8); c.drawRect(rTmp, mp);
                    mp.setColor(0xFFE5CFA6);
                    rSub.set(dx - sw * 0.85f, dy - sh * 0.95f, dx + sw * 0.25f, dy - sh * 0.15f); c.drawOval(rSub, mp);
                    rSub.set(dx - sw * 0.88f, dy - sh * 0.25f, dx - sw * 0.20f, dy + sh * 0.85f); c.drawOval(rSub, mp);
                    pTmp.reset(); pTmp.moveTo(dx - sw, dy - sh); pTmp.lineTo(dx - sw * 0.72f, dy - sh); pTmp.quadTo(dx - sw * 0.86f, dy - sh * 0.45f, dx - sw * 0.78f, dy + sh * 0.10f); pTmp.quadTo(dx - sw * 0.88f, dy + sh * 0.55f, dx - sw * 0.68f, dy + sh); pTmp.lineTo(dx - sw, dy + sh); pTmp.close();
                    mp.setColor(0xFFD4E0E3); c.drawPath(pTmp, mp); msp.setStyle(Paint.Style.STROKE); msp.setColor(0xFF8FA6B0); msp.setStrokeWidth(0.7f * texDp); c.drawPath(pTmp, msp);
                    mp.setColor(0xFFE5CFA6);
                    rSub.set(dx - sw * 0.90f, dy - sh * 0.86f, dx - sw * 0.76f, dy - sh * 0.70f); c.drawOval(rSub, mp);
                    rSub.set(dx - sw * 0.96f, dy - sh * 0.66f, dx - sw * 0.84f, dy - sh * 0.54f); c.drawOval(rSub, mp);
                    mp.setColor(0xFF9AB56F);
                    rSub.set(dx - sw * 0.72f, dy + sh * 0.02f, dx + sw * 0.38f, dy + sh * 0.98f); c.drawOval(rSub, mp);
                    rSub.set(dx + sw * 0.20f, dy - sh * 0.55f, dx + sw * 1.05f, dy + sh * 0.98f); c.drawOval(rSub, mp);
                    mp.setColor(0xFF6E944E);
                    rSub.set(dx - sw * 0.52f, dy + sh * 0.15f, dx + sw * 0.25f, dy + sh * 0.88f); c.drawOval(rSub, mp);
                    rSub.set(dx + sw * 0.35f, dy + sh * 0.35f, dx + sw * 0.98f, dy + sh * 0.98f); c.drawOval(rSub, mp);
                    mp.setColor(0xFF244F32);
                    rSub.set(dx - sw * 0.08f, dy - sh * 0.08f, dx + sw * 0.65f, dy + sh * 0.28f); c.drawOval(rSub, mp);
                    rSub.set(dx + sw * 0.38f, dy - sh * 0.38f, dx + sw * 0.96f, dy + sh * 0.38f); c.drawOval(rSub, mp);
                    rSub.set(dx - sw * 0.38f, dy + sh * 0.32f, dx + sw * 0.28f, dy + sh * 0.82f); c.drawOval(rSub, mp);
                    msp.setColor(0xFF4A778C); msp.setStrokeWidth(0.75f * texDp);
                    c.drawLine(dx - sw * 0.72f, dy - sh * 0.78f, dx - sw * 0.12f, dy - sh * 0.42f, msp);
                    c.drawLine(dx - sw * 0.52f, dy - sh * 0.66f, dx + sw * 0.04f, dy - sh * 0.56f, msp);
                    c.drawLine(dx + sw * 0.18f, dy - sh * 0.32f, dx + sw * 0.78f, dy - sh * 0.08f, msp);
                    msp.setColor(0xFFF5EBD6); msp.setStrokeWidth(0.9f * texDp);
                    c.drawLine(dx - sw * 0.60f, dy + sh * 0.12f, dx - sw * 0.48f, dy + sh * 0.52f, msp); c.drawLine(dx - sw * 0.48f, dy + sh * 0.52f, dx - sw * 0.36f, dy + sh * 0.92f, msp);
                    drawCartographicReliefRidge(c, mp, msp, pTmp, texDp, dx, dy, sw, sh, new float[][]{ { -0.02f, -0.48f }, { 0.18f, -0.62f }, { 0.42f, -0.70f }, { 0.64f, -0.72f }, { 0.82f, -0.60f } }, 0.26f, 0.24f, true);
                    drawCartographicReliefRidge(c, mp, msp, pTmp, texDp, dx, dy, sw, sh, new float[][]{ { -0.28f, 0.04f }, { -0.12f, -0.18f }, { 0.06f, -0.32f }, { 0.26f, -0.24f }, { 0.46f, -0.08f } }, 0.34f, 0.30f, true);
                    drawCartographicReliefRidge(c, mp, msp, pTmp, texDp, dx, dy, sw, sh, new float[][]{ { -0.22f, 0.52f }, { -0.02f, 0.32f }, { 0.22f, 0.24f }, { 0.42f, 0.30f } }, 0.24f, 0.20f, false);
                    drawCartographicReliefRidge(c, mp, msp, pTmp, texDp, dx, dy, sw, sh, new float[][]{ { -0.08f, 0.92f }, { 0.18f, 0.64f }, { 0.46f, 0.38f }, { 0.72f, 0.14f }, { 0.94f, -0.04f } }, 0.22f, 0.28f, true);
                    mp.setStyle(Paint.Style.FILL);
                    for (int f = 0; f < 42; f++) { double fa = f * 2.39996; mp.setColor((f % 2 == 0) ? 0xFF1D4228 : 0xFF356640); c.drawCircle(dx + ((f % 2 == 0 ? 0.22f : -0.18f) + (float) Math.cos(fa) * 0.36f) * sw, dy + (0.22f + (float) Math.sin(fa) * 0.42f) * sh, (0.9f + (f % 3) * 0.4f) * texDp, mp); }
                    c.restore(); msp.setStyle(Paint.Style.STROKE); msp.setColor(0xFF5C4632); msp.setStrokeWidth(1.2f * texDp); c.drawRoundRect(rTmp, 4f * texDp, 4f * texDp, msp);
                    break;
                case FOOTBALL_STADIUM:
                    mp.setColor(0xFF9FA6AD); c.drawRoundRect(rTmp, 3f * texDp, 3f * texDp, mp);
                    rSub.set(dx - sw * 0.90f, dy - sh * 0.82f, dx + sw * 0.90f, dy - sh * 0.20f); mp.setColor(0xFFF1F5F9); c.drawRoundRect(rSub, 4f * texDp, 4f * texDp, mp);
                    rSub.set(dx - sw * 0.90f, dy + sh * 0.20f, dx + sw * 0.90f, dy + sh * 0.82f); mp.setColor(0xFFE12D39); c.drawRoundRect(rSub, 4f * texDp, 4f * texDp, mp);
                    mp.setColor(0xFF0088DD); c.drawRect(dx - sw * 0.90f, dy - sh * 0.28f, dx + sw * 0.90f, dy + sh * 0.28f, mp);
                    rSub.set(dx - sw * 0.62f, dy - sh * 0.54f, dx + sw * 0.62f, dy + sh * 0.54f); mp.setColor(0xFFC68B8E); c.drawRoundRect(rSub, 3f * texDp, 3f * texDp, mp);
                    mp.setColor(0xFF689F38); c.drawRect(dx - sw * 0.44f, dy - sh * 0.38f, dx + sw * 0.44f, dy + sh * 0.38f, mp);
                    break;
                case CONSTRUCTION:
                    mp.setColor(0xFFD97706); c.drawRoundRect(rTmp, 3f * texDp, 3f * texDp, mp);
                    mp.setColor(0xFF94A3B8); c.drawRect(dx - sw * 0.85f, dy - sh * 0.85f, dx - sw * 0.42f, dy + sh * 0.35f, mp); c.drawRect(dx + sw * 0.45f, dy - sh * 0.80f, dx + sw * 0.88f, dy + sh * 0.85f, mp);
                    mp.setColor(0xFFFACC15); c.drawRect(dx - sw * 0.25f, dy - sh * 0.12f, dx + sw * 0.55f, dy + sh * 0.12f, mp);
                    break;
                default: mp.setColor(0xFF64748B); c.drawRect(rTmp, mp); break;
            }
        }
    }

    private void drawLeftMinimap(Canvas canvas) {
        float mapSize = 112f * dp, halfMap = mapSize * 0.5f, cornerR = 20f * dp, margin = 16f * dp;
        float left = margin + safeInsetLeft, top = margin, mapCX = left + halfMap, mapCY = top + halfMap;
        minimapRect.set(left, top, left + mapSize, top + mapSize);

        paint.setStyle(Paint.Style.FILL); paint.setColor(COL_SHADOW_28);
        tempRect.set(left, top + 2.5f * dp, left + mapSize, top + mapSize + 2.5f * dp); canvas.drawRoundRect(tempRect, cornerR, cornerR, paint);
        paint.setColor(COL_MINIMAP_BG); canvas.drawRoundRect(minimapRect, cornerR, cornerR, paint);

        float radarWorldRadius = world.gridStep * 3.2f, scale = halfMap / radarWorldRadius, rSpan = halfMap * 1.45f;
        ensureMinimapBitmap(scale);

        canvas.save();
        minimapClipPath.reset(); minimapClipPath.addRoundRect(minimapRect, cornerR, cornerR, Path.Direction.CW);
        canvas.clipPath(minimapClipPath);
        canvas.translate(mapCX, mapCY);
        canvas.rotate(-(float) Math.toDegrees(car.angle) - 90f);

        if (minimapWorldBitmap != null && !minimapWorldBitmap.isRecycled()) {
            float worldSpan = minimapWorldSpanPx, baseLeft = -(car.x + world.WORLD_HALF) * scale, baseTop = -(car.y + world.WORLD_HALF) * scale;
            int sTx = (baseLeft > -rSpan) ? -1 : 0, eTx = (baseLeft + worldSpan < rSpan) ? 1 : 0, sTy = (baseTop > -rSpan) ? -1 : 0, eTy = (baseTop + worldSpan < rSpan) ? 1 : 0;
            for (int tx = sTx; tx <= eTx; tx++) {
                float tileL = baseLeft + tx * worldSpan;
                for (int ty = sTy; ty <= eTy; ty++) { float tileT = baseTop + ty * worldSpan; tempRect.set(tileL, tileT, tileL + worldSpan, tileT + worldSpan); canvas.drawBitmap(minimapWorldBitmap, null, tempRect, bitmapPaint); }
            }
        }

        // Dynamic Pickups + Road Traffic & Police Radar Dots on Minimap
        paint.setStyle(Paint.Style.FILL);
        boolean isFlying = (car.carModel == DriveOnCar.MODEL_HELICOPTER);
        float pickupR = 1.8f * dp;
        for (int i = 0, n = world.pickups.size(); i < n; i++) {
            DriveOnWorld.OrbPickup orb = world.pickups.get(i);
            if ((isFlying && orb.altitude == 0) || (!isFlying && orb.altitude == 1)) continue;
            float dx = world.getShortestDist(car.x, orb.x) * scale, dy = world.getShortestDist(car.y, orb.y) * scale;
            if (Math.abs(dx) > rSpan || Math.abs(dy) > rSpan) continue;
            paint.setColor((orb.kind == 2) ? COL_RED_ACTIVE : (orb.kind == 1 ? COL_CYAN : COL_YELLOW_BOOST));
            canvas.drawCircle(dx, dy, pickupR, paint);
        }
        crowd.drawOnMinimap(canvas, paint, car, world, scale, rSpan, starPhase);
        canvas.restore();

        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(COL_CYAN); strokePaint.setStrokeWidth(2.2f * dp);
        canvas.drawLine(mapCX, mapCY, mapCX, mapCY - 8f * dp, strokePaint);
        paint.setColor(Color.WHITE); canvas.drawCircle(mapCX, mapCY, 3.8f * dp, paint);
        strokePaint.setColor(isAmoledStarMode ? COL_CYAN : COL_GREEN_BORDER); strokePaint.setStrokeWidth(2.5f * dp);
        canvas.drawRoundRect(minimapRect, cornerR, cornerR, strokePaint);
    }

    private void drawCartographicReliefRidge(Canvas canvas, Paint paint, Paint strokePaint, Path path, float texDp, float dx, float dy, float sw, float sh, float[][] spine, float sunReach, float shadowReach, boolean sharpPeaks) {
        int steps = 22, segCount = spine.length - 1;
        float[] rx = new float[23], ry = new float[23], lx = new float[23], ly = new float[23], sx = new float[23], sy = new float[23];
        for (int i = 0; i <= steps; i++) {
            float t = i / 22f, scaled = t * segCount; int idx = Math.min(segCount - 1, (int) scaled); float frac = scaled - idx;
            float bx = spine[idx][0] + (spine[idx + 1][0] - spine[idx][0]) * frac, by = spine[idx][1] + (spine[idx + 1][1] - spine[idx][1]) * frac;
            float env = (float) Math.sin(t * Math.PI), jitter = (float) Math.sin(i * 2.7f) * 0.028f * env;
            rx[i] = dx + (bx + jitter) * sw; ry[i] = dy + (by - jitter) * sh;
            float spurMod = env * (0.65f + 0.35f * (float) Math.abs(Math.cos(i * 1.9f)));
            lx[i] = rx[i] - sw * sunReach * spurMod * 0.85f; ly[i] = ry[i] - sh * sunReach * spurMod * 0.75f;
            sx[i] = rx[i] + sw * shadowReach * spurMod * 0.85f; sy[i] = ry[i] + sh * shadowReach * spurMod * 0.75f;
        }
        paint.setStyle(Paint.Style.FILL);
        path.reset(); path.moveTo(rx[0], ry[0]); for (int i = 1; i <= steps; i++) path.lineTo(rx[i], ry[i]); for (int i = steps; i >= 0; i--) path.lineTo(lx[i], ly[i]); path.close();
        paint.setColor(0xFFD8AE72); canvas.drawPath(path, paint);
        path.reset(); path.moveTo(rx[0], ry[0]); for (int i = 1; i <= steps; i++) path.lineTo(rx[i], ry[i]); for (int i = steps; i >= 0; i--) path.lineTo(sx[i], sy[i]); path.close();
        paint.setColor(sharpPeaks ? 0xFF21362A : 0xFF7A8F52); canvas.drawPath(path, paint);

        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeWidth(0.6f * texDp);
        for (int i = 0; i < steps; i++) {
            path.reset(); path.moveTo(rx[i], ry[i]); path.lineTo(rx[i + 1], ry[i + 1]); path.lineTo(lx[i], ly[i]); path.close(); paint.setColor((i % 2 == 0) ? 0xFFF5E4C4 : 0xFFC49252); canvas.drawPath(path, paint);
            path.reset(); path.moveTo(rx[i], ry[i]); path.lineTo(rx[i + 1], ry[i + 1]); path.lineTo(sx[i], sy[i]); path.close(); paint.setColor((i % 2 == 0) ? 0xFF182920 : 0xFF3B2F23); canvas.drawPath(path, paint);
            strokePaint.setColor(0xFF9E713B); canvas.drawLine(rx[i], ry[i], lx[i], ly[i], strokePaint);
            strokePaint.setColor(0xFF111F18); canvas.drawLine(rx[i], ry[i], sx[i], sy[i], strokePaint);
        }
        if (sharpPeaks) {
            path.reset(); path.moveTo(rx[0], ry[0]); for (int i = 1; i <= steps; i++) path.lineTo(rx[i], ry[i]);
            strokePaint.setColor(0xFFFFFDF7); strokePaint.setStrokeWidth(0.95f * texDp); canvas.drawPath(path, strokePaint);
        }
    }

    private void drawRightSmartPills(Canvas canvas) {
        float rightEdge = screenW - 16f * dp - safeInsetRight, topY = 12f * dp;
        textPaint.setTextAlign(Paint.Align.LEFT); textPaint.setTextSize(16.0f * dp);
        if (cachedModelId != car.carModel) { cachedModelId = car.carModel; cachedModelName = car.getModelName(); cachedModelTextW = textPaint.measureText(cachedModelName); }
        float padStart = 8f * dp, boxSize = 38f * dp, textMargin = 12f * dp, padEnd = 24f * dp, pillH = 50f * dp;
        float pillW = padStart + boxSize + textMargin + cachedModelTextW + padEnd, leftX = rightEdge - pillW;

        rightCarPillRect.set(leftX, topY, rightEdge, topY + pillH);
        paint.setStyle(Paint.Style.FILL); paint.setColor(COL_SHADOW_24);
        tempRect.set(leftX, topY + 2.5f * dp, rightEdge, topY + pillH + 2.5f * dp); canvas.drawRoundRect(tempRect, pillH * 0.5f, pillH * 0.5f, paint);
        paint.setColor(hudPillBgColor); canvas.drawRoundRect(rightCarPillRect, pillH * 0.5f, pillH * 0.5f, paint);

        float boxLeft = leftX + padStart, boxTop = topY + 6f * dp;
        tempRect.set(boxLeft, boxTop, boxLeft + boxSize, boxTop + boxSize);
        paint.setColor(hudPillBgColor); canvas.drawRoundRect(tempRect, 10f * dp, 10f * dp, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(COL_CYAN); strokePaint.setStrokeWidth(2.2f * dp); canvas.drawRoundRect(tempRect, 10f * dp, 10f * dp, strokePaint);
        car.drawMiniIcon(canvas, paint, strokePaint, boxLeft + boxSize * 0.5f, boxTop + boxSize * 0.5f, dp, themeState);
        textPaint.setColor(hudTitleColor); canvas.drawText(cachedModelName, boxLeft + boxSize + textMargin, topY + 31.0f * dp, textPaint);

        float hornTop = topY + pillH + 8f * dp, hornBox = 32f * dp, hornH = 44f * dp;
        textPaint.setTextSize(14.0f * dp); if (cachedHornTextW < 0f) cachedHornTextW = textPaint.measureText("Horn");
        float hornW = padStart + hornBox + textMargin + cachedHornTextW + 20f * dp, hLeft = rightEdge - hornW;
        rightHornPillRect.set(hLeft, hornTop, rightEdge, hornTop + hornH);
        paint.setStyle(Paint.Style.FILL); paint.setColor(hudPillBgColor); canvas.drawRoundRect(rightHornPillRect, hornH * 0.5f, hornH * 0.5f, paint);

        float hbLeft = hLeft + padStart, hbTop = hornTop + 6f * dp;
        tempRect.set(hbLeft, hbTop, hbLeft + hornBox, hbTop + hornBox);
        paint.setColor(hudPillBgColor); canvas.drawRoundRect(tempRect, 10f * dp, 10f * dp, paint);
        strokePaint.setColor(COL_CYAN); canvas.drawRoundRect(tempRect, 10f * dp, 10f * dp, strokePaint);
        paint.setColor(COL_CYAN); canvas.drawCircle(hbLeft + hornBox * 0.5f, hbTop + hornBox * 0.5f, 5.5f * dp, paint);
        textPaint.setColor(hudTitleColor); canvas.drawText("Horn", hbLeft + hornBox + textMargin, hornTop + 27.5f * dp, textPaint);
    }

    private void drawSpeedometerGearShifterAndPedals(Canvas canvas) {
        float speedCX = screenW * 0.5f, speedBottom = screenH - 16f * dp, pillW = 178f * dp, pillH = 56f * dp;
        tempRect.set(speedCX - pillW * 0.5f, speedBottom - pillH, speedCX + pillW * 0.5f, speedBottom);
        paint.setStyle(Paint.Style.FILL); paint.setColor(hudPillBgColor); canvas.drawRoundRect(tempRect, 20f * dp, 20f * dp, paint);

        textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(17.5f * dp); textPaint.setColor(hudTitleColor);
        int speedRounded = Math.round(car.speedKmh), gearKey = (car.forwardSpeed < -0.3f * dp) ? -1 : car.currentGear;
        if (speedRounded != lastSpeedRounded || gearKey != lastGearBadge) {
            lastSpeedRounded = speedRounded; lastGearBadge = gearKey;
            cachedSpeedText = (gearKey == -1 ? "GEAR R • " : ("GEAR " + gearKey + " • ")) + speedRounded + " KM/H";
        }
        canvas.drawText(cachedSpeedText, speedCX, speedBottom - 25f * dp, textPaint);

        float barW = pillW - 32f * dp, barH = 6.5f * dp, barLeft = speedCX - barW * 0.5f, barTop = speedBottom - 14f * dp;
        paint.setColor(COL_BAR_TRACK); tempRect.set(barLeft, barTop, barLeft + barW, barTop + barH); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint);
        paint.setColor(car.isBoosting ? COL_YELLOW_BOOST : COL_CYAN); tempRect.set(barLeft, barTop, barLeft + barW * (car.nitro / car.maxNitro), barTop + barH); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint);

        float gearBtnW = 52f * dp, gearBtnH = 48f * dp, gearGap = 10f * dp;
        gearDownRect.set(speedCX - pillW * 0.5f - gearGap - gearBtnW, speedBottom - gearBtnH - 4f * dp, speedCX - pillW * 0.5f - gearGap, speedBottom - 4f * dp);
        gearUpRect.set(speedCX + pillW * 0.5f + gearGap, speedBottom - gearBtnH - 4f * dp, speedCX + pillW * 0.5f + gearGap + gearBtnW, speedBottom - 4f * dp);

        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeWidth(2.6f * dp);
        paint.setColor(hudPillBgColor); canvas.drawRoundRect(gearDownRect, 15f * dp, 15f * dp, paint);
        strokePaint.setColor(car.currentGear > 1 ? COL_CYAN : COL_DISABLED_STROKE); canvas.drawRoundRect(gearDownRect, 15f * dp, 15f * dp, strokePaint);
        textPaint.setTextSize(13f * dp); textPaint.setColor(car.currentGear > 1 ? hudTitleColor : hudSubTextColor); canvas.drawText("G -", gearDownRect.centerX(), gearDownRect.centerY() + 5f * dp, textPaint);

        paint.setColor(hudPillBgColor); canvas.drawRoundRect(gearUpRect, 15f * dp, 15f * dp, paint);
        strokePaint.setColor(car.currentGear < 5 ? COL_GREEN_ACTIVE : COL_DISABLED_STROKE); canvas.drawRoundRect(gearUpRect, 15f * dp, 15f * dp, strokePaint);
        textPaint.setColor(car.currentGear < 5 ? hudTitleColor : hudSubTextColor); canvas.drawText("G +", gearUpRect.centerX(), gearUpRect.centerY() + 5f * dp, textPaint);

        float rightEdge = screenW - 20f * dp - safeInsetRight, pedalBottom = screenH - 18f * dp;
        float gasW = 68f * dp, gasH = 96f * dp, brakeW = 62f * dp, brakeH = 76f * dp;
        gasPedalRect.set(rightEdge - gasW, pedalBottom - gasH, rightEdge, pedalBottom);
        brakePedalRect.set(gasPedalRect.left - 14f * dp - brakeW, pedalBottom - brakeH, gasPedalRect.left - 14f * dp, pedalBottom);
        nitroBtnRect.set(gasPedalRect.left - 4f * dp, gasPedalRect.top - 56f * dp, rightEdge, gasPedalRect.top - 10f * dp);

        strokePaint.setStrokeWidth(3.0f * dp);
        paint.setColor(car.brakePressed ? COL_RED_ACTIVE : hudPillBgColor); canvas.drawRoundRect(brakePedalRect, 18f * dp, 18f * dp, paint);
        strokePaint.setColor(COL_RED_ACTIVE); canvas.drawRoundRect(brakePedalRect, 18f * dp, 18f * dp, strokePaint);
        textPaint.setTextSize(10.5f * dp); textPaint.setColor(car.brakePressed ? Color.WHITE : hudTitleColor); canvas.drawText("BRAKE/REV", brakePedalRect.centerX(), brakePedalRect.centerY() + 4f * dp, textPaint);

        paint.setColor(car.gasPressed ? COL_GREEN_ACTIVE : hudPillBgColor); canvas.drawRoundRect(gasPedalRect, 18f * dp, 18f * dp, paint);
        strokePaint.setColor(COL_GREEN_ACTIVE); canvas.drawRoundRect(gasPedalRect, 18f * dp, 18f * dp, strokePaint);
        textPaint.setTextSize(11.5f * dp); textPaint.setColor(car.gasPressed ? Color.WHITE : hudTitleColor); canvas.drawText("GAS", gasPedalRect.centerX(), gasPedalRect.centerY() + 4f * dp, textPaint);

        paint.setColor(car.isBoosting ? COL_ORANGE_BOOST : hudPillBgColor); canvas.drawRoundRect(nitroBtnRect, 16f * dp, 16f * dp, paint);
        strokePaint.setColor(COL_CYAN); canvas.drawRoundRect(nitroBtnRect, 16f * dp, 16f * dp, strokePaint);
        textPaint.setTextSize(11.0f * dp); textPaint.setColor(car.isBoosting ? Color.WHITE : hudTitleColor); canvas.drawText("NITRO", nitroBtnRect.centerX(), nitroBtnRect.centerY() + 4f * dp, textPaint);
    }

    private void drawDPadControls(Canvas canvas) {
        float startX = 24f * dp + safeInsetLeft, startY = screenH - 124f * dp, btnSize = 62f * dp, gap = 14f * dp;
        engineBtnRect.set(startX, startY - 60f * dp, startX + 90f * dp, startY - 12f * dp);
        paint.setStyle(Paint.Style.FILL); paint.setColor(hudPillBgColor); canvas.drawRoundRect(engineBtnRect, 12f * dp, 12f * dp, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(car.isEngineOn ? COL_GREEN_ACTIVE : COL_RED_ACTIVE); strokePaint.setStrokeWidth(2.6f * dp); canvas.drawRoundRect(engineBtnRect, 12f * dp, 12f * dp, strokePaint);
        textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(13f * dp); textPaint.setColor(car.isEngineOn ? hudTitleColor : COL_RED_ACTIVE);
        canvas.drawText(car.isEngineOn ? "ENGINE ON" : "ENGINE OFF", engineBtnRect.centerX(), engineBtnRect.centerY() + 5f * dp, textPaint);

        dpadLeftRect.set(startX, startY, startX + btnSize, startY + btnSize);
        paint.setColor(leftPressed ? COL_CYAN : hudPillBgColor); canvas.drawRoundRect(dpadLeftRect, 18f * dp, 18f * dp, paint);
        strokePaint.setColor(COL_CYAN); strokePaint.setStrokeWidth(3.0f * dp); canvas.drawRoundRect(dpadLeftRect, 18f * dp, 18f * dp, strokePaint);
        textPaint.setTextSize(22f * dp); textPaint.setColor(leftPressed ? Color.WHITE : hudTitleColor); canvas.drawText("◄", dpadLeftRect.centerX(), dpadLeftRect.centerY() + 8f * dp, textPaint);

        dpadRightRect.set(startX + btnSize + gap, startY, startX + btnSize * 2f + gap, startY + btnSize);
        paint.setColor(rightPressed ? COL_CYAN : hudPillBgColor); canvas.drawRoundRect(dpadRightRect, 18f * dp, 18f * dp, paint);
        strokePaint.setColor(COL_CYAN); strokePaint.setStrokeWidth(3.0f * dp); canvas.drawRoundRect(dpadRightRect, 18f * dp, 18f * dp, strokePaint);
        textPaint.setColor(rightPressed ? Color.WHITE : hudTitleColor); canvas.drawText("►", dpadRightRect.centerX(), dpadRightRect.centerY() + 8f * dp, textPaint);
    }
}