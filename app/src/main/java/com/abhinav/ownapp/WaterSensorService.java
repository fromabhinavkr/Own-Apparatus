package com.abhinav.ownapp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;
import android.widget.RemoteViews;

import java.util.Random;

/**
 * WaterSensorService drives a realistic real-time liquid water physics & optical rendering
 * engine for WaterWidgetProvider.
 *
 * Key Liquid Properties Implemented:
 * 1. 1D Shallow-Water Coupled Spring-Column Wave Simulation with wall reflections & capillary meniscus.
 * 2. Full 360-degree orientation-aware gravity leveling (works in Portrait, Landscape, and inverted).
 * 3. Linear acceleration & shake impulse detection for genuine sloshing, crests, and turbulence.
 * 4. Dual-layer 3D depth parallax (translucent back wave + glowing luminous front wave).
 * 5. Animated underwater caustic light rays, buoyant rising air bubbles, specular surface shine,
 *    crest foam, airborne parabolic splash droplets, and polished glass wall reflections.
 * 6. Fixed-timestep throttled rendering (~28 FPS) with pre-allocated Bitmap/Canvas/Paints to prevent
 *    Binder IPC flooding, OOM errors, or widget crashes.
 */
@SuppressWarnings("all")
public class WaterSensorService extends Service implements SensorEventListener {

    private static volatile boolean sServiceRunning = false;

    // Canvas size chosen for crisp 2x2 widget quality while keeping Binder IPC fast & crash-free
    private static final int CANVAS_SIZE = 256;
    private static final float CORNER_RADIUS = 36f;
    private static final long FRAME_INTERVAL_MS = 36L; // ~28 FPS smooth fixed timestep

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private WindowManager windowManager;

    private final Handler frameHandler = new Handler(Looper.getMainLooper());
    private final WaterFluidRenderer fluidRenderer = new WaterFluidRenderer();

    private boolean isRunning = false;
    private boolean isForeground = false;
    private boolean isSensorRegistered = false;
    private boolean hasSensorSample = false;

    // Low-pass filtered gravity & high-pass linear acceleration (screen-aligned)
    private float gravX = 0f, gravY = 9.81f, gravZ = 0f;
    private float linAccX = 0f, linAccY = 0f;
    private long lastFrameTimeNs = 0L;

    private Bitmap frameBitmap;
    private Canvas frameCanvas;

    public static boolean isServiceRunning() {
        return sServiceRunning;
    }

    /**
     * Renders a single high-detail resting liquid water frame (used when widget is paused
     * or newly placed so it still looks like rich realistic water instead of a flat line).
     */
    public static Bitmap renderStaticWaterFrame(boolean isDarkTheme) {
        try {
            Bitmap bmp = Bitmap.createBitmap(CANVAS_SIZE, CANVAS_SIZE, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            WaterFluidRenderer preview = new WaterFluidRenderer();
            // Seed a gentle organic ripple so the paused water looks alive and glossy
            preview.seedAmbientMotion();
            preview.stepPhysics(0.036f, 0f, 9.81f, 0f, 0f);
            preview.draw(c, isDarkTheme);
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    private final Runnable frameLoopRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isRunning) return;
            try {
                long nowNs = System.nanoTime();
                float dt = (lastFrameTimeNs == 0L) ? 0.036f : (nowNs - lastFrameTimeNs) / 1_000_000_000f;
                lastFrameTimeNs = nowNs;
                dt = Math.max(0.016f, Math.min(0.06f, dt));

                // Step fluid physics and decay consumed linear acceleration impulses
                fluidRenderer.stepPhysics(dt, gravX, gravY, linAccX, linAccY);
                linAccX *= 0.45f;
                linAccY *= 0.45f;

                renderAndPushToWidgets();
            } catch (Throwable ignored) {}

            if (isRunning) {
                frameHandler.postDelayed(this, FRAME_INTERVAL_MS);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }
        try {
            frameBitmap = Bitmap.createBitmap(CANVAS_SIZE, CANVAS_SIZE, Bitmap.Config.ARGB_8888);
            frameCanvas = new Canvas(frameBitmap);
        } catch (Throwable ignored) {}
        fluidRenderer.seedAmbientMotion();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        MainActivity.sSilentStopServices.remove(getClass().getName());
        MainActivity.setWidgetUserPaused(this, WaterWidgetProvider.class, false);

        boolean inAppStart = intent != null && intent.getBooleanExtra(MainActivity.EXTRA_IN_APP_START, false);
        boolean needFgs = !inAppStart || MainActivity.shouldRunAsForegroundWidget(this, WaterWidgetProvider.class);

        if (needFgs && !isForeground) {
            startForegroundProtection();
        } else if (!needFgs && isForeground) {
            stopFgCompat();
        }

        isRunning = true;
        sServiceRunning = true;
        syncRunningPrefs(true);

        if (sensorManager != null && accelerometer != null && !isSensorRegistered) {
            try {
                sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME);
                isSensorRegistered = true;
            } catch (Throwable ignored) {}
        }

        // Start fixed-timestep fluid animation loop
        lastFrameTimeNs = System.nanoTime();
        frameHandler.removeCallbacks(frameLoopRunnable);
        frameHandler.post(frameLoopRunnable);

        return needFgs ? START_STICKY : START_NOT_STICKY;
    }

    private void syncRunningPrefs(boolean running) {
        try {
            SharedPreferences prefs = getSharedPreferences(WaterWidgetProvider.PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().putBoolean(WaterWidgetProvider.PREF_GLOBAL_RUNNING, running).apply();
        } catch (Throwable ignored) {}
    }

    private void startForegroundProtection() {
        try {
            String chId = "water_channel";
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
                nm.createNotificationChannel(new NotificationChannel(chId, "Water Widget", NotificationManager.IMPORTANCE_LOW));
            }
            Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Notification.Builder(this, chId)
                    : new Notification.Builder(this);
            startForeground(1, b.setContentTitle("Water Widget Active").setSmallIcon(R.mipmap.ic_launcher).build());
            isForeground = true;
        } catch (Throwable ignored) {}
    }

    private void stopFgCompat() {
        if (!isForeground) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(Service.STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
        } catch (Throwable ignored) {}
        isForeground = false;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!isRunning || event == null || event.sensor == null
                || event.sensor.getType() != Sensor.TYPE_ACCELEROMETER) return;

        // Remap physical sensor axes to current screen orientation (Portrait / Landscape)
        float rawX = event.values[0];
        float rawY = event.values[1];
        float rawZ = event.values[2];

        float sx = rawX;
        float sy = rawY;
        int rotation = getDisplayRotation();
        if (rotation == Surface.ROTATION_90) {
            sx = -rawY;
            sy = rawX;
        } else if (rotation == Surface.ROTATION_180) {
            sx = -rawX;
            sy = -rawY;
        } else if (rotation == Surface.ROTATION_270) {
            sx = rawY;
            sy = -rawX;
        }

        if (!hasSensorSample) {
            gravX = sx;
            gravY = sy;
            gravZ = rawZ;
            hasSensorSample = true;
            return;
        }

        // Low-pass filter isolates gravity; high-pass delta isolates real shake/slosh acceleration
        final float alpha = 0.80f;
        float prevGx = gravX;
        float prevGy = gravY;
        gravX = alpha * gravX + (1f - alpha) * sx;
        gravY = alpha * gravY + (1f - alpha) * sy;
        gravZ = alpha * gravZ + (1f - alpha) * rawZ;

        // Accumulate peak shake impulse for the next animation frame
        float instLinX = sx - prevGx;
        float instLinY = sy - prevGy;
        if (Math.abs(instLinX) > Math.abs(linAccX)) linAccX = instLinX;
        if (Math.abs(instLinY) > Math.abs(linAccY)) linAccY = instLinY;
    }

    private int getDisplayRotation() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Display d = getDisplay();
                if (d != null) return d.getRotation();
            }
            if (windowManager != null) {
                Display d = windowManager.getDefaultDisplay();
                if (d != null) return d.getRotation();
            }
        } catch (Throwable ignored) {}
        return Surface.ROTATION_0;
    }

    private void renderAndPushToWidgets() {
        AppWidgetManager awm = AppWidgetManager.getInstance(getApplicationContext());
        ComponentName provider = new ComponentName(this, WaterWidgetProvider.class);
        int[] widgetIds = awm.getAppWidgetIds(provider);
        if (widgetIds == null || widgetIds.length == 0) {
            // No active water widgets exist anymore; stop cleanly to save battery
            stopSelf();
            return;
        }

        if (frameBitmap == null || frameBitmap.isRecycled()) {
            frameBitmap = Bitmap.createBitmap(CANVAS_SIZE, CANVAS_SIZE, Bitmap.Config.ARGB_8888);
            frameCanvas = new Canvas(frameBitmap);
        }

        SharedPreferences themePrefs = getSharedPreferences(SnakeWidget.PREFS_NAME, Context.MODE_PRIVATE);
        boolean isDarkTheme = themePrefs.getBoolean(SnakeWidget.PREF_IS_DARK, true);

        // Draw realistic liquid water frame onto reusable Bitmap
        fluidRenderer.draw(frameCanvas, isDarkTheme);

        int bgTint = isDarkTheme ? Color.parseColor("#151515") : Color.WHITE;
        int btnTint = isDarkTheme ? Color.WHITE : Color.parseColor("#222222");
        int iconRes = isRunning ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play;

        // Update each widget instance individually so its PendingIntent stays intact
        for (int appWidgetId : widgetIds) {
            try {
                RemoteViews views = new RemoteViews(getPackageName(), R.layout.water_widget);
                views.setInt(R.id.water_bg_layer, "setColorFilter", bgTint);
                views.setInt(R.id.btn_toggle_water, "setColorFilter", btnTint);
                views.setImageViewResource(R.id.btn_toggle_water, iconRes);
                views.setOnClickPendingIntent(
                        R.id.btn_toggle_water,
                        WaterWidgetProvider.createTogglePendingIntent(this, appWidgetId)
                );
                views.setImageViewBitmap(R.id.water_canvas, frameBitmap);
                awm.updateAppWidget(appWidgetId, views);
            } catch (Throwable ignored) {}
        }
    }

    @Override
    public void onDestroy() {
        boolean silent = MainActivity.sSilentStopServices.remove(getClass().getName());
        if (!silent) {
            MainActivity.setWidgetUserPaused(this, WaterWidgetProvider.class, true);
        }

        isRunning = false;
        sServiceRunning = false;
        syncRunningPrefs(false);
        frameHandler.removeCallbacksAndMessages(null);

        if (sensorManager != null && isSensorRegistered) {
            try { sensorManager.unregisterListener(this); } catch (Throwable ignored) {}
            isSensorRegistered = false;
        }

        // Push one final paused frame with Play icon before exiting
        try { renderAndPushToWidgets(); } catch (Throwable ignored) {}

        if (frameBitmap != null && !frameBitmap.isRecycled()) {
            try { frameBitmap.recycle(); } catch (Throwable ignored) {}
            frameBitmap = null;
            frameCanvas = null;
        }

        stopFgCompat();
        super.onDestroy();
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    @Override public IBinder onBind(Intent intent) { return null; }

    // =========================================================================
    // REALISTIC LIQUID WATER PHYSICS & OPTICAL RENDERING ENGINE
    // =========================================================================
    private static class WaterFluidRenderer {

        private static final int COLS = 32;
        private static final int MAX_BUBBLES = 18;
        private static final int MAX_DROPLETS = 16;

        // Water surface spans wider than CANVAS_SIZE so tilting up to 45/90/180 deg never shows gaps
        private static final float CX = CANVAS_SIZE * 0.5f;
        private static final float CY = CANVAS_SIZE * 0.5f;
        private static final float SPAN_HALF = CANVAS_SIZE * 0.80f; // 204.8 px half-span -> covers full diagonal
        private static final float SURFACE_BASE_Y = CY + 6f;      // ~52% full glass tank
        private static final float BOTTOM_EXTENT = CANVAS_SIZE * 1.45f;

        // 1D Shallow-water spring columns (front wave & lagging back wave for 3D depth)
        private final float[] colH = new float[COLS];
        private final float[] colV = new float[COLS];
        private final float[] backH = new float[COLS];
        private final float[] leftDelta = new float[COLS];
        private final float[] rightDelta = new float[COLS];

        // Orientation-aware gravity angle physics (radians, full 360-degree support)
        private float waterAngleRad = 0f;
        private float angleVelocity = 0f;
        private float lastStableTargetAngle = 0f;
        private float simTime = 0f;
        private float sloshEnergy = 0f;

        private final Random rng = new Random();
        private final Bubble[] bubbles = new Bubble[MAX_BUBBLES];
        private final SplashDrop[] droplets = new SplashDrop[MAX_DROPLETS];

        // Pre-allocated drawing primitives (zero per-frame GC allocations)
        private final Path clipPath = new Path();
        private final Path backWavePath = new Path();
        private final Path frontWavePath = new Path();
        private final Path surfaceLinePath = new Path();
        private final Path causticPath = new Path();
        private final Path glarePath = new Path();

        private final Paint backWaterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint frontWaterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint causticPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bubbleFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bubbleStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bubbleGlintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint meniscusGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint meniscusRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint foamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dropPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glassGlarePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glassRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private static class Bubble {
            float x, y, radius, riseSpeed, wobblePhase, wobbleAmp, alpha;
        }

        private static class SplashDrop {
            boolean active;
            float x, y, vx, vy, radius, alpha;
        }

        WaterFluidRenderer() {
            clipPath.addRoundRect(0f, 0f, CANVAS_SIZE, CANVAS_SIZE, CORNER_RADIUS, CORNER_RADIUS, Path.Direction.CW);

            // Back liquid wave shader (slightly darker translucent blue for 3D glass depth)
            backWaterPaint.setStyle(Paint.Style.FILL);
            backWaterPaint.setShader(new LinearGradient(
                    0f, SURFACE_BASE_Y - 26f, 0f, CANVAS_SIZE + 60f,
                    new int[]{
                            Color.parseColor("#8838D9F5"),
                            Color.parseColor("#B8008EC4"),
                            Color.parseColor("#D8004A77")
                    },
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP
            ));

            // Front liquid wave shader (crystal cyan surface -> deep sapphire abyss)
            frontWaterPaint.setStyle(Paint.Style.FILL);
            frontWaterPaint.setShader(new LinearGradient(
                    0f, SURFACE_BASE_Y - 24f, 0f, CANVAS_SIZE + 55f,
                    new int[]{
                            Color.parseColor("#D68DF3FF"),
                            Color.parseColor("#E41DC4F2"),
                            Color.parseColor("#EE0084C2"),
                            Color.parseColor("#F6004B7A"),
                            Color.parseColor("#FA002C4D")
                    },
                    new float[]{0f, 0.16f, 0.46f, 0.78f, 1f},
                    Shader.TileMode.CLAMP
            ));

            // Underwater shimmering caustic light rays
            causticPaint.setStyle(Paint.Style.FILL);
            causticPaint.setShader(new LinearGradient(
                    0f, SURFACE_BASE_Y - 12f, 0f, CANVAS_SIZE + 20f,
                    Color.parseColor("#42C8F9FF"),
                    Color.parseColor("#0000A8E8"),
                    Shader.TileMode.CLAMP
            ));

            // Air bubble styles
            bubbleFillPaint.setStyle(Paint.Style.FILL);
            bubbleStrokePaint.setStyle(Paint.Style.STROKE);
            bubbleStrokePaint.setStrokeWidth(1.1f);
            bubbleGlintPaint.setStyle(Paint.Style.FILL);

            // Bright liquid meniscus glow + crisp specular surface ribbon
            meniscusGlowPaint.setStyle(Paint.Style.STROKE);
            meniscusGlowPaint.setStrokeCap(Paint.Cap.ROUND);
            meniscusGlowPaint.setStrokeJoin(Paint.Join.ROUND);
            meniscusGlowPaint.setStrokeWidth(7.5f);
            meniscusGlowPaint.setColor(Color.parseColor("#58B8F6FF"));

            meniscusRimPaint.setStyle(Paint.Style.STROKE);
            meniscusRimPaint.setStrokeCap(Paint.Cap.ROUND);
            meniscusRimPaint.setStrokeJoin(Paint.Join.ROUND);
            meniscusRimPaint.setStrokeWidth(2.4f);
            meniscusRimPaint.setColor(Color.parseColor("#E6ECFDFF"));

            foamPaint.setStyle(Paint.Style.FILL);
            dropPaint.setStyle(Paint.Style.FILL);

            // Glass container inner specular highlight along top-left edge
            glarePath.addRoundRect(10f, 14f, 22f, CANVAS_SIZE - 28f, 8f, 8f, Path.Direction.CW);
            glassGlarePaint.setStyle(Paint.Style.FILL);
            glassGlarePaint.setShader(new LinearGradient(
                    10f, 14f, 22f, CANVAS_SIZE - 28f,
                    new int[]{Color.parseColor("#38FFFFFF"), Color.parseColor("#14FFFFFF"), Color.parseColor("#00FFFFFF")},
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP
            ));

            glassRimPaint.setStyle(Paint.Style.STROKE);
            glassRimPaint.setStrokeWidth(2.5f);

            // Initialize pools
            for (int i = 0; i < MAX_BUBBLES; i++) {
                bubbles[i] = new Bubble();
                respawnBubble(bubbles[i], true);
            }
            for (int i = 0; i < MAX_DROPLETS; i++) {
                droplets[i] = new SplashDrop();
            }
        }

        void seedAmbientMotion() {
            for (int i = 0; i < COLS; i++) {
                float u = (float) i / (COLS - 1);
                colH[i] = (float) (Math.sin(u * Math.PI * 3.0) * 3.8 + Math.cos(u * Math.PI * 5.0) * 1.6);
                backH[i] = (float) (Math.sin(u * Math.PI * 2.5 + 1.1) * 4.2);
                colV[i] = 0f;
            }
        }

        private void respawnBubble(Bubble b, boolean randomHeight) {
            b.x = CX + (rng.nextFloat() * 2f - 1f) * (CANVAS_SIZE * 0.42f);
            b.y = randomHeight
                    ? SURFACE_BASE_Y + 18f + rng.nextFloat() * (CANVAS_SIZE * 0.52f)
                    : SURFACE_BASE_Y + CANVAS_SIZE * 0.46f + rng.nextFloat() * 48f;
            b.radius = 2.0f + rng.nextFloat() * 4.8f;
            b.riseSpeed = 16f + (b.radius * 5.5f) + rng.nextFloat() * 14f;
            b.wobblePhase = rng.nextFloat() * (float) (Math.PI * 2.0);
            b.wobbleAmp = 2.2f + rng.nextFloat() * 4.5f;
            b.alpha = 0.28f + rng.nextFloat() * 0.44f;
        }

        private void spawnSplashDroplet(float x, float y, float vx, float vy) {
            for (SplashDrop d : droplets) {
                if (!d.active) {
                    d.active = true;
                    d.x = x;
                    d.y = y;
                    d.vx = vx;
                    d.vy = vy;
                    d.radius = 2.2f + rng.nextFloat() * 3.2f;
                    d.alpha = 0.92f;
                    return;
                }
            }
        }

        /**
         * Advances the fluid dynamics simulation by dt seconds:
         * - Smooth gravity-following rotation with inertia
         * - Coupled shallow-water spring columns with neighbor wave propagation
         * - Slosh impulse injection, wall splash droplets, and buoyant air bubbles
         */
        void stepPhysics(float dt, float gx, float gy, float ax, float ay) {
            simTime += dt;

            // 1. Compute target gravity angle across full 360 degrees
            float planarMag = (float) Math.hypot(gx, gy);
            if (planarMag > 1.35f) {
                // atan2(gx, gy): positive when left edge tilts down -> Canvas rotates CW -> water pools left
                lastStableTargetAngle = (float) Math.atan2(gx, gy);
            } else {
                // Device lying nearly flat on table: slowly relax back toward upright
                lastStableTargetAngle *= (1f - Math.min(1f, dt * 1.2f));
            }

            // Shortest-arc angular difference avoids wrap-around spins at +/-180 deg
            float angleDiff = (float) Math.atan2(
                    Math.sin(lastStableTargetAngle - waterAngleRad),
                    Math.cos(lastStableTargetAngle - waterAngleRad)
            );

            // Spring-damper gravity leveling torque
            float springK = 22.0f;
            float angDamp = 3.6f;
            float prevAngVel = angleVelocity;
            angleVelocity += (angleDiff * springK - angleVelocity * angDamp) * dt;
            angleVelocity = Math.max(-7.5f, Math.min(7.5f, angleVelocity));
            waterAngleRad += angleVelocity * dt;
            waterAngleRad = (float) Math.atan2(Math.sin(waterAngleRad), Math.cos(waterAngleRad));

            // 2. Project lateral & vertical shake acceleration into the liquid frame
            float cosA = (float) Math.cos(waterAngleRad);
            float sinA = (float) Math.sin(waterAngleRad);
            float liquidLatAccel = ax * cosA + ay * sinA;
            float liquidVertAccel = -ax * sinA + ay * cosA;
            float angularJerk = (angleVelocity - prevAngVel) / Math.max(0.016f, dt);

            // Track overall slosh agitation energy for bubbles & foam
            float instantAgitation = Math.abs(angleVelocity) * 1.8f
                    + Math.abs(liquidLatAccel) * 0.55f
                    + Math.abs(liquidVertAccel) * 0.40f;
            sloshEnergy = Math.min(12f, sloshEnergy * 0.90f + instantAgitation * 0.35f);

            // 3. Inject physical slosh forces into the 1D wave columns
            float sloshDrive = clampFloat(-angleVelocity * 24f + liquidLatAccel * 7.5f - angularJerk * 1.2f, -95f, 95f);
            float verticalJolt = clampFloat(liquidVertAccel * 4.5f, -55f, 55f);

            for (int i = 0; i < COLS; i++) {
                // Normalized column coordinate u in [-1, +1]
                float u = ((float) i / (COLS - 1)) * 2f - 1f;

                // Lateral slosh tilts momentum across columns (pushes one wall up, opposite down)
                colV[i] += sloshDrive * u * dt * 14f;

                // Vertical shake introduces realistic choppy surface harmonics
                if (Math.abs(verticalJolt) > 4f) {
                    float chop = (float) Math.sin(u * 9.0f + simTime * 11.0f);
                    colV[i] += verticalJolt * chop * dt * 10f;
                }

                // Subtle organic living ripple so water never looks dead or frozen
                float ambient = (float) (
                        Math.sin(simTime * 2.4f + i * 0.42f) * 7.5f
                                + Math.cos(simTime * 3.7f - i * 0.28f) * 4.0f
                );
                colV[i] += ambient * dt;
            }

            // 4. Solve shallow-water wave equation (3 sub-steps for stable, crisp traveling ripples)
            final float tension = 0.042f;
            final float damping = 0.036f;
            final float spread = 0.24f;

            for (int step = 0; step < 3; step++) {
                for (int i = 0; i < COLS; i++) {
                    float force = -tension * colH[i] - damping * colV[i];
                    colV[i] += force;
                    colH[i] += colV[i];
                    colH[i] = clampFloat(colH[i], -42f, 42f);
                }

                for (int pass = 0; pass < 3; pass++) {
                    for (int i = 0; i < COLS; i++) {
                        if (i > 0) {
                            leftDelta[i] = spread * (colH[i] - colH[i - 1]);
                            colV[i - 1] += leftDelta[i];
                        }
                        if (i < COLS - 1) {
                            rightDelta[i] = spread * (colH[i] - colH[i + 1]);
                            colV[i + 1] += rightDelta[i];
                        }
                    }
                    for (int i = 0; i < COLS; i++) {
                        if (i > 0) colH[i - 1] += leftDelta[i];
                        if (i < COLS - 1) colH[i + 1] += rightDelta[i];
                    }
                }
            }

            // Keep mean water volume conserved so glass never appears to lose or gain water
            float avgH = 0f;
            for (int i = 0; i < COLS; i++) avgH += colH[i];
            avgH /= COLS;
            for (int i = 0; i < COLS; i++) {
                colH[i] -= avgH;
                // Back wave smoothly trails the front wave with a gentle out-of-phase parallax ripple
                int mirrorIdx = Math.max(0, Math.min(COLS - 1, (COLS - 1 - i)));
                float targetBack = -colH[i] * 0.42f + colH[mirrorIdx] * 0.18f
                        + (float) Math.sin(simTime * 2.1f + i * 0.35f + 1.4f) * (2.6f + sloshEnergy * 0.45f);
                backH[i] += (targetBack - backH[i]) * Math.min(1f, dt * 8.5f);
            }

            // 5. Launch airborne splash droplets from energetic wave crests inside visible glass area
            if (sloshEnergy > 2.2f) {
                for (int i = 6; i < COLS - 6; i += 2) {
                    if (colV[i] < -3.6f && rng.nextFloat() < 0.22f) {
                        float dropX = columnToX(i);
                        float dropY = SURFACE_BASE_Y + colH[i] - 4f;
                        float dropVx = (colV[i] * 5f) + (rng.nextFloat() * 2f - 1f) * 48f;
                        float dropVy = -55f - Math.min(125f, Math.abs(colV[i]) * 18f);
                        spawnSplashDroplet(dropX, dropY, dropVx, dropVy);
                    }
                }
            }

            // 6. Update airborne splash droplets under gravity; splash back on water impact
            for (SplashDrop d : droplets) {
                if (!d.active) continue;
                d.vy += 310f * dt; // Gravity pulling droplet down into liquid
                d.x += d.vx * dt;
                d.y += d.vy * dt;

                // Soft bounce off container bounds
                float wallLim = CANVAS_SIZE * 0.46f;
                if (d.x < CX - wallLim) { d.x = CX - wallLim; d.vx = Math.abs(d.vx) * 0.45f; }
                else if (d.x > CX + wallLim) { d.x = CX + wallLim; d.vx = -Math.abs(d.vx) * 0.45f; }

                float surfY = sampleSurfaceY(d.x);
                if (d.y >= surfY) {
                    // Impact creates a subtle ripple back on the water surface
                    int idx = xToColumn(d.x);
                    colV[idx] += Math.min(6f, d.vy * 0.025f);
                    d.active = false;
                } else if (d.y < -40f) {
                    d.active = false;
                }
            }

            // 7. Update buoyant rising air bubbles inside liquid body
            for (Bubble b : bubbles) {
                b.wobblePhase += dt * (2.6f + sloshEnergy * 0.3f);
                b.y -= (b.riseSpeed + sloshEnergy * 4.5f) * dt;
                b.x += (float) Math.sin(b.wobblePhase) * b.wobbleAmp * dt * 2.2f
                        + clampFloat(sloshDrive * 0.14f, -18f, 18f) * dt;

                float surfY = sampleSurfaceY(b.x);
                if (b.y - b.radius <= surfY + 3f) {
                    // Bubble pops at surface with tiny ripple
                    int idx = xToColumn(b.x);
                    colV[idx] -= 0.18f;
                    respawnBubble(b, false);
                }
            }
        }

        private float columnToX(int idx) {
            return (CX - SPAN_HALF) + ((float) idx / (COLS - 1)) * (SPAN_HALF * 2f);
        }

        private int xToColumn(float x) {
            float t = (x - (CX - SPAN_HALF)) / (SPAN_HALF * 2f);
            return Math.max(0, Math.min(COLS - 1, Math.round(t * (COLS - 1))));
        }

        private float sampleSurfaceY(float x) {
            float t = (x - (CX - SPAN_HALF)) / (SPAN_HALF * 2f);
            float fIdx = Math.max(0f, Math.min(COLS - 1.001f, t * (COLS - 1)));
            int i0 = (int) fIdx;
            float frac = fIdx - i0;
            return SURFACE_BASE_Y + colH[i0] * (1f - frac) + colH[i0 + 1] * frac;
        }

        // Capillary meniscus curves water gently upward right where it meets the glass walls
        private float computeWallMeniscusOffset(float x) {
            float distFromCenter = Math.abs(x - CX);
            float glassHalf = CANVAS_SIZE * 0.48f;
            float edgeRatio = Math.max(0f, Math.min(1f, (distFromCenter - glassHalf * 0.72f) / (glassHalf * 0.28f)));
            return -(edgeRatio * edgeRatio) * 5.2f;
        }

        /**
         * Renders the multi-layered realistic liquid water scene onto the Canvas.
         */
        void draw(Canvas canvas, boolean isDarkTheme) {
            canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR);
            canvas.save();
            canvas.clipPath(clipPath);

            // Rotate into gravity-aligned liquid space around the glass center
            canvas.save();
            canvas.rotate((float) Math.toDegrees(waterAngleRad), CX, CY);

            // A. Build smooth cubic/quad splines for Back Wave (3D depth) and Front Wave
            buildWavePaths();

            // 1. Draw translucent far-side water wave (adds rich 3D volume)
            canvas.drawPath(backWavePath, backWaterPaint);

            // 2. Draw main front water body with multi-stop depth gradient
            canvas.drawPath(frontWavePath, frontWaterPaint);

            // 3. Draw shimmering underwater caustic light shafts clipped inside front water
            canvas.save();
            canvas.clipPath(frontWavePath);
            drawUnderwaterCaustics(canvas);

            // 4. Draw buoyant translucent air bubbles with specular highlights
            drawBubbles(canvas);
            canvas.restore();

            // 5. Draw luminous surface meniscus glow, crisp liquid shine & crest foam
            canvas.drawPath(surfaceLinePath, meniscusGlowPaint);
            canvas.drawPath(surfaceLinePath, meniscusRimPaint);
            drawWaveCrestFoam(canvas);

            // 6. Draw airborne splash droplets
            drawSplashDroplets(canvas);

            canvas.restore(); // Exit gravity-rotated liquid frame

            // 7. Draw glass tank optical reflections & subtle polished rim overlay
            canvas.drawPath(glarePath, glassGlarePaint);
            glassRimPaint.setColor(isDarkTheme ? Color.parseColor("#2AFFFFFF") : Color.parseColor("#280077AA"));
            canvas.drawRoundRect(1.5f, 1.5f, CANVAS_SIZE - 1.5f, CANVAS_SIZE - 1.5f, CORNER_RADIUS, CORNER_RADIUS, glassRimPaint);

            canvas.restore();
        }

        private void buildWavePaths() {
            backWavePath.rewind();
            frontWavePath.rewind();
            surfaceLinePath.rewind();

            float startX = columnToX(0);
            float endX = columnToX(COLS - 1);

            // --- Back wave smooth curve ---
            float bY0 = SURFACE_BASE_Y - 5f + backH[0];
            backWavePath.moveTo(startX, bY0);
            for (int i = 0; i < COLS - 1; i++) {
                float x0 = columnToX(i);
                float y0 = SURFACE_BASE_Y - 5f + backH[i];
                float x1 = columnToX(i + 1);
                float y1 = SURFACE_BASE_Y - 5f + backH[i + 1];
                backWavePath.quadTo(x0, y0, (x0 + x1) * 0.5f, (y0 + y1) * 0.5f);
            }
            backWavePath.lineTo(endX, SURFACE_BASE_Y - 5f + backH[COLS - 1]);
            backWavePath.lineTo(endX, SURFACE_BASE_Y + BOTTOM_EXTENT);
            backWavePath.lineTo(startX, SURFACE_BASE_Y + BOTTOM_EXTENT);
            backWavePath.close();

            // --- Front wave smooth curve with capillary wall meniscus ---
            float fY0 = SURFACE_BASE_Y + colH[0] + computeWallMeniscusOffset(startX);
            frontWavePath.moveTo(startX, fY0);
            surfaceLinePath.moveTo(startX, fY0);

            for (int i = 0; i < COLS - 1; i++) {
                float x0 = columnToX(i);
                float y0 = SURFACE_BASE_Y + colH[i] + computeWallMeniscusOffset(x0);
                float x1 = columnToX(i + 1);
                float y1 = SURFACE_BASE_Y + colH[i + 1] + computeWallMeniscusOffset(x1);
                float midX = (x0 + x1) * 0.5f;
                float midY = (y0 + y1) * 0.5f;
                frontWavePath.quadTo(x0, y0, midX, midY);
                surfaceLinePath.quadTo(x0, y0, midX, midY);
            }
            float fYEnd = SURFACE_BASE_Y + colH[COLS - 1] + computeWallMeniscusOffset(endX);
            frontWavePath.lineTo(endX, fYEnd);
            surfaceLinePath.lineTo(endX, fYEnd);

            frontWavePath.lineTo(endX, SURFACE_BASE_Y + BOTTOM_EXTENT);
            frontWavePath.lineTo(startX, SURFACE_BASE_Y + BOTTOM_EXTENT);
            frontWavePath.close();
        }

        private void drawUnderwaterCaustics(Canvas canvas) {
            for (int r = 0; r < 4; r++) {
                float sway = (float) Math.sin(simTime * (1.1f + r * 0.25f) + r * 1.9f) * 18f;
                float topX = (CX - 92f) + r * 60f + sway;
                float topW = 14f + (r % 2) * 8f;
                float botSpread = 34f + r * 4f;
                float botShift = 28f + sway * 0.6f;

                causticPath.rewind();
                causticPath.moveTo(topX, SURFACE_BASE_Y - 14f);
                causticPath.lineTo(topX + topW, SURFACE_BASE_Y - 14f);
                causticPath.lineTo(topX + topW + botSpread + botShift, SURFACE_BASE_Y + 190f);
                causticPath.lineTo(topX - botSpread * 0.3f + botShift, SURFACE_BASE_Y + 190f);
                causticPath.close();
                canvas.drawPath(causticPath, causticPaint);
            }
        }

        private void drawBubbles(Canvas canvas) {
            for (Bubble b : bubbles) {
                int aFill = (int) (b.alpha * 95f);
                int aRim = (int) (b.alpha * 210f);
                int aGlint = (int) (b.alpha * 245f);

                bubbleFillPaint.setColor(Color.argb(aFill, 200, 246, 255));
                bubbleStrokePaint.setColor(Color.argb(aRim, 230, 252, 255));
                bubbleGlintPaint.setColor(Color.argb(aGlint, 255, 255, 255));

                canvas.drawCircle(b.x, b.y, b.radius, bubbleFillPaint);
                canvas.drawCircle(b.x, b.y, b.radius, bubbleStrokePaint);
                // Specular highlight dot on top-left of each bubble
                canvas.drawCircle(b.x - b.radius * 0.34f, b.y - b.radius * 0.34f, Math.max(0.8f, b.radius * 0.28f), bubbleGlintPaint);
            }
        }

        private void drawWaveCrestFoam(Canvas canvas) {
            if (sloshEnergy < 1.2f) return;
            for (int i = 4; i < COLS - 4; i++) {
                float energy = Math.abs(colV[i]);
                if (energy > 2.0f || colH[i] < -6f) {
                    float x = columnToX(i);
                    float y = SURFACE_BASE_Y + colH[i] + computeWallMeniscusOffset(x) + 1.5f;
                    int alpha = Math.min(180, (int) ((energy * 24f) + Math.max(0f, -colH[i] * 6f)));
                    foamPaint.setColor(Color.argb(alpha, 235, 252, 255));
                    float rad = Math.min(4.2f, 1.5f + energy * 0.35f);
                    canvas.drawCircle(x, y, rad, foamPaint);
                }
            }
        }

        private void drawSplashDroplets(Canvas canvas) {
            for (SplashDrop d : droplets) {
                if (!d.active) continue;
                int a = (int) (d.alpha * 225f);
                dropPaint.setColor(Color.argb(a, 118, 232, 255));
                canvas.drawCircle(d.x, d.y, d.radius, dropPaint);
                bubbleGlintPaint.setColor(Color.argb(a, 255, 255, 255));
                canvas.drawCircle(d.x - d.radius * 0.3f, d.y - d.radius * 0.3f, Math.max(0.9f, d.radius * 0.32f), bubbleGlintPaint);
            }
        }

        private static float clampFloat(float v, float min, float max) {
            return Math.max(min, Math.min(max, v));
        }
    }
}