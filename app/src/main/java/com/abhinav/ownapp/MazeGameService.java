package com.abhinav.ownapp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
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
import android.view.View;
import android.view.WindowManager;
import android.widget.RemoteViews;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * MazeGameService drives the tilt-controlled Maze game widget.
 *
 * Crash Fixes Applied:
 * 1. Eliminates ForegroundServiceDidNotStartInTimeException when toggling ON/OFF on OWN HOME.
 * 2. Reduces Bitmap from 672x864 (~2.32 MB, exceeding Binder IPC limits) to 336x432 (~580 KB)
 *    and reuses persistent Bitmaps without prematurely calling recycle() during RemoteViews IPC.
 * 3. Replaces O(N^2) Path.op(UNION) loop on the main thread with a fast two-pass cached wall layer.
 * 4. Preserves click PendingIntents on every frame update so tapping never stops working.
 * 5. Fixes Math.floor + bounds clamping in collision & goal checks and remaps sensor axes for landscape.
 */
@SuppressWarnings("all")
public class MazeGameService extends Service implements SensorEventListener {

    private static volatile boolean sIsPlaying = false;

    private static final String PREFS_MAZE = "MazeState";
    private static final int NOTIF_ID = 999;

    // 21x27 grid at 16px/cell = 336x432 (~580 KB ARGB_8888): crisp on widgets & safe under Binder 1 MB limit
    private static final int GRID_WIDTH = 21;
    private static final int GRID_HEIGHT = 27;
    private static final int PIXEL_SCALE = 16;
    private static final int BITMAP_WIDTH = GRID_WIDTH * PIXEL_SCALE;
    private static final int BITMAP_HEIGHT = GRID_HEIGHT * PIXEL_SCALE;

    private static final float FRICTION = 0.85f;
    private static final float BALL_RADIUS = 0.22f;
    private static final int NUM_SPIKES = 3;
    private static final long FRAME_DELAY_MS = 65L;

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private WindowManager windowManager;
    private final Handler gameLoopHandler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();

    private boolean isPlaying = false;
    private boolean isForeground = false;
    private boolean isSensorRegistered = false;

    private Paint wallShadowPaint, wallFillPaint, ballPaint, goalPaint, spikePaint, corePaint;
    private float ballX = 1.5f, ballY = 1.5f, velX = 0f, velY = 0f, accelX = 0f, accelY = 0f;
    private final float[] spikeX = new float[NUM_SPIKES];
    private final float[] spikeY = new float[NUM_SPIKES];
    private final float[] spikeVelX = new float[NUM_SPIKES];
    private final float[] spikeVelY = new float[NUM_SPIKES];
    private final int[][] mazeGrid = new int[GRID_HEIGHT][GRID_WIDTH];
    private final RectF tempRect = new RectF();

    // Cached static maze walls+goal layer (rebuilt only on new level) & reusable frame bitmap
    private Bitmap mazeStaticBitmap;
    private Bitmap frameBitmap;
    private Canvas frameCanvas;

    public static boolean isServicePlaying() {
        return sIsPlaying;
    }

    /**
     * Renders a single paused maze frame for MazeWidgetProvider.onUpdate so the widget
     * never looks blank on first placement or after reboot.
     */
    public static Bitmap renderStaticMazeFrame(Context context) {
        try {
            int[][] grid = new int[GRID_HEIGHT][GRID_WIDTH];
            float bX = 1.5f, bY = 1.5f;
            float[] sX = {10.5f, 17.5f, 3.5f};
            float[] sY = {13.5f, 5.5f, 21.5f};

            SharedPreferences p = context.getApplicationContext().getSharedPreferences(PREFS_MAZE, MODE_PRIVATE);
            String gridStr = p.getString("grid", null);
            boolean loaded = false;
            if (gridStr != null) {
                String[] parts = gridStr.split(",");
                if (parts.length >= GRID_HEIGHT * GRID_WIDTH) {
                    int idx = 0;
                    for (int y = 0; y < GRID_HEIGHT; y++) {
                        for (int x = 0; x < GRID_WIDTH; x++) {
                            grid[y][x] = Integer.parseInt(parts[idx++]);
                        }
                    }
                    bX = clampFloat(p.getFloat("ballX", 1.5f), 1.2f, GRID_WIDTH - 1.2f);
                    bY = clampFloat(p.getFloat("ballY", 1.5f), 1.2f, GRID_HEIGHT - 1.2f);
                    for (int i = 0; i < NUM_SPIKES; i++) {
                        sX[i] = p.getFloat("spikeX_" + i, sX[i]);
                        sY[i] = p.getFloat("spikeY_" + i, sY[i]);
                    }
                    loaded = true;
                }
            }

            if (!loaded) {
                for (int y = 0; y < GRID_HEIGHT; y++) {
                    for (int x = 0; x < GRID_WIDTH; x++) {
                        grid[y][x] = (x == 0 || y == 0 || x == GRID_WIDTH - 1 || y == GRID_HEIGHT - 1) ? 1 : 0;
                    }
                }
                grid[GRID_HEIGHT - 2][GRID_WIDTH - 2] = 2;
            }

            Bitmap bmp = Bitmap.createBitmap(BITMAP_WIDTH, BITMAP_HEIGHT, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);

            Paint shadowP = createWallShadowPaint();
            Paint fillP = createWallFillPaint();
            Paint gPaint = createGoalPaint();
            Paint bPaint = createBallPaint();
            Paint spPaint = createSpikePaint();
            Paint cPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            cPaint.setColor(Color.WHITE);

            drawMazeWallsAndGoal(c, grid, shadowP, fillP, gPaint);
            c.drawCircle(bX * PIXEL_SCALE, bY * PIXEL_SCALE, PIXEL_SCALE * 0.36f, bPaint);
            for (int i = 0; i < NUM_SPIKES; i++) {
                c.drawCircle(sX[i] * PIXEL_SCALE, sY[i] * PIXEL_SCALE, PIXEL_SCALE * 0.30f, spPaint);
                c.drawCircle(sX[i] * PIXEL_SCALE, sY[i] * PIXEL_SCALE, PIXEL_SCALE * 0.11f, cPaint);
            }
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }
        setupNeumorphicTheme();
        ensureBitmapsReady();
    }

    private static Paint createWallShadowPaint() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.parseColor("#2C2F36"));
        p.setShadowLayer(7f, 4f, 4f, Color.parseColor("#0A0B0E"));
        return p;
    }

    private static Paint createWallFillPaint() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.parseColor("#2C2F36"));
        return p;
    }

    private static Paint createBallPaint() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.parseColor("#4A90E2"));
        p.setShadowLayer(5f, 0f, 3f, Color.BLACK);
        return p;
    }

    private static Paint createGoalPaint() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.parseColor("#34C759"));
        p.setShadowLayer(5f, 0f, 3f, Color.BLACK);
        return p;
    }

    private static Paint createSpikePaint() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.parseColor("#FF3B30"));
        p.setShadowLayer(5f, 0f, 3f, Color.BLACK);
        return p;
    }

    private void setupNeumorphicTheme() {
        wallShadowPaint = createWallShadowPaint();
        wallFillPaint = createWallFillPaint();
        ballPaint = createBallPaint();
        goalPaint = createGoalPaint();
        spikePaint = createSpikePaint();
        corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        corePaint.setColor(Color.WHITE);
    }

    private void ensureBitmapsReady() {
        try {
            if (mazeStaticBitmap == null || mazeStaticBitmap.isRecycled()) {
                mazeStaticBitmap = Bitmap.createBitmap(BITMAP_WIDTH, BITMAP_HEIGHT, Bitmap.Config.ARGB_8888);
            }
            if (frameBitmap == null || frameBitmap.isRecycled()) {
                frameBitmap = Bitmap.createBitmap(BITMAP_WIDTH, BITMAP_HEIGHT, Bitmap.Config.ARGB_8888);
                frameCanvas = new Canvas(frameBitmap);
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        MainActivity.sSilentStopServices.remove(getClass().getName());
        boolean inAppStart = intent != null && intent.getBooleanExtra(MainActivity.EXTRA_IN_APP_START, false);
        boolean autoStart = intent != null && intent.getBooleanExtra(MainActivity.EXTRA_AUTO_START, false);
        boolean needFgs = !inAppStart || MainActivity.shouldRunAsForegroundWidget(this, MazeWidgetProvider.class);

        // CRITICAL SAFETY: If this start might have come via startForegroundService(),
        // always satisfy Android's startForeground() contract immediately before any early return/stopSelf!
        if (needFgs && !isForeground) {
            startForegroundSafe();
        } else if (!needFgs && isForeground) {
            stopFgCompat();
        }

        if (isPlaying) {
            if (autoStart) {
                return needFgs ? START_STICKY : START_NOT_STICKY;
            }
            MainActivity.setWidgetUserPaused(this, MazeWidgetProvider.class, true);
            stopGame();
            return START_NOT_STICKY;
        }

        MainActivity.setWidgetUserPaused(this, MazeWidgetProvider.class, false);
        isPlaying = true;
        sIsPlaying = true;

        if (!loadState()) {
            generatePerfectMaze();
        }

        if (sensorManager != null && accelerometer != null && !isSensorRegistered) {
            try {
                sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME);
                isSensorRegistered = true;
            } catch (Throwable ignored) {}
        }

        gameLoopHandler.removeCallbacks(gameRunnable);
        gameLoopHandler.post(gameRunnable);
        return needFgs ? START_STICKY : START_NOT_STICKY;
    }

    private void startForegroundSafe() {
        try {
            startForeground(NOTIF_ID, createNotification());
            isForeground = true;
        } catch (Throwable ignored) {}
    }

    private void stopGame() {
        isPlaying = false;
        sIsPlaying = false;
        if (sensorManager != null && isSensorRegistered) {
            try { sensorManager.unregisterListener(this); } catch (Throwable ignored) {}
            isSensorRegistered = false;
        }
        gameLoopHandler.removeCallbacks(gameRunnable);
        saveState();
        renderFrame(true);
        stopFgCompat();
        stopSelf();
    }

    private void stopFgCompat() {
        if (!isForeground) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(Service.STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
        } catch (Throwable ignored) {}
        isForeground = false;
    }

    private boolean isColliding(float x, float y) {
        if (Float.isNaN(x) || Float.isNaN(y)) return true;
        float[] pts = {
                x - BALL_RADIUS, y - BALL_RADIUS,
                x + BALL_RADIUS, y - BALL_RADIUS,
                x - BALL_RADIUS, y + BALL_RADIUS,
                x + BALL_RADIUS, y + BALL_RADIUS
        };
        for (int i = 0; i < pts.length; i += 2) {
            int gx = (int) Math.floor(pts[i]);
            int gy = (int) Math.floor(pts[i + 1]);
            if (gx < 0 || gx >= GRID_WIDTH || gy < 0 || gy >= GRID_HEIGHT || mazeGrid[gy][gx] == 1) {
                return true;
            }
        }
        return false;
    }

    private final Runnable gameRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isPlaying) return;
            try {
                velX = clampFloat((velX + accelX) * FRICTION, -0.85f, 0.85f);
                velY = clampFloat((velY + accelY) * FRICTION, -0.85f, 0.85f);

                float moveDist = (float) Math.hypot(velX, velY);
                int steps = Math.min(16, (int) Math.ceil(moveDist / 0.18f));
                if (steps > 0) {
                    float stepX = velX / steps;
                    float stepY = velY / steps;
                    for (int s = 0; s < steps; s++) {
                        if (!isColliding(ballX + stepX, ballY)) {
                            ballX += stepX;
                        } else {
                            velX = 0f;
                            stepX = 0f;
                        }
                        if (!isColliding(ballX, ballY + stepY)) {
                            ballY += stepY;
                        } else {
                            velY = 0f;
                            stepY = 0f;
                        }
                    }
                }

                // Clamp coordinates safely within grid bounds
                ballX = clampFloat(ballX, 1.0f, GRID_WIDTH - 1.01f);
                ballY = clampFloat(ballY, 1.0f, GRID_HEIGHT - 1.01f);

                for (int i = 0; i < NUM_SPIKES; i++) {
                    spikeX[i] += spikeVelX[i];
                    spikeY[i] += spikeVelY[i];
                    if (spikeX[i] <= 1f || spikeX[i] >= GRID_WIDTH - 1f) {
                        spikeVelX[i] *= -1f;
                        spikeX[i] = clampFloat(spikeX[i], 1f, GRID_WIDTH - 1f);
                    }
                    if (spikeY[i] <= 1f || spikeY[i] >= GRID_HEIGHT - 1f) {
                        spikeVelY[i] *= -1f;
                        spikeY[i] = clampFloat(spikeY[i], 1f, GRID_HEIGHT - 1f);
                    }
                    if (Math.hypot(ballX - spikeX[i], ballY - spikeY[i]) < (BALL_RADIUS + 0.35f)) {
                        ballX = 1.5f;
                        ballY = 1.5f;
                        velX = 0f;
                        velY = 0f;
                        break;
                    }
                }

                int cellX = Math.max(0, Math.min(GRID_WIDTH - 1, (int) Math.floor(ballX)));
                int cellY = Math.max(0, Math.min(GRID_HEIGHT - 1, (int) Math.floor(ballY)));
                if (mazeGrid[cellY][cellX] == 2) {
                    generatePerfectMaze();
                    saveState();
                }

                renderFrame(false);
            } catch (Throwable ignored) {}

            if (isPlaying) {
                gameLoopHandler.postDelayed(this, FRAME_DELAY_MS);
            }
        }
    };

    private void renderFrame(boolean showIcon) {
        try {
            AppWidgetManager awm = AppWidgetManager.getInstance(getApplicationContext());
            ComponentName provider = new ComponentName(getApplicationContext(), MazeWidgetProvider.class);
            int[] widgetIds = awm.getAppWidgetIds(provider);
            if (widgetIds == null || widgetIds.length == 0) {
                if (isPlaying) stopGame();
                return;
            }

            ensureBitmapsReady();
            if (frameBitmap == null || frameCanvas == null || mazeStaticBitmap == null) return;

            // 1. Copy pre-rendered static maze wall + goal layer (sub-millisecond)
            frameCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
            frameCanvas.drawBitmap(mazeStaticBitmap, 0f, 0f, null);

            // 2. Draw moving ball & spikes
            frameCanvas.drawCircle(ballX * PIXEL_SCALE, ballY * PIXEL_SCALE, PIXEL_SCALE * 0.36f, ballPaint);
            for (int i = 0; i < NUM_SPIKES; i++) {
                frameCanvas.drawCircle(spikeX[i] * PIXEL_SCALE, spikeY[i] * PIXEL_SCALE, PIXEL_SCALE * 0.30f, spikePaint);
                frameCanvas.drawCircle(spikeX[i] * PIXEL_SCALE, spikeY[i] * PIXEL_SCALE, PIXEL_SCALE * 0.11f, corePaint);
            }

            // 3. Push to each widget instance while preserving tap-to-toggle PendingIntent
            for (int id : widgetIds) {
                try {
                    RemoteViews views = new RemoteViews(getPackageName(), R.layout.widget_maze);
                    PendingIntent pi = MazeWidgetProvider.createTogglePendingIntent(this, id);
                    views.setOnClickPendingIntent(R.id.maze_canvas, pi);
                    views.setOnClickPendingIntent(R.id.maze_status_icon, pi);
                    views.setImageViewBitmap(R.id.maze_canvas, frameBitmap);
                    views.setViewVisibility(R.id.maze_status_icon, showIcon ? View.VISIBLE : View.GONE);
                    awm.updateAppWidget(id, views);
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    /**
     * Fast two-pass neumorphic wall renderer:
     * Pass 1 casts unified drop shadows behind horizontal/vertical wall strips.
     * Pass 2 draws crisp solid wall fills on top so overlapping strips have zero internal seams.
     * Runs in <2ms (replaces O(N^2) Path.op(UNION) which blocked the main thread).
     */
    private static void drawMazeWallsAndGoal(Canvas canvas, int[][] grid, Paint shadowP, Paint fillP, Paint goalP) {
        final float r = PIXEL_SCALE * 0.35f;
        final RectF rect = new RectF();

        // Pass 1: Unified neumorphic shadows for all wall runs
        drawWallPass(canvas, grid, shadowP, r, rect);
        // Pass 2: Seamless wall fill on top to mask internal strip intersections
        drawWallPass(canvas, grid, fillP, r, rect);

        // Pass 3: Green Goal tile
        for (int y = 0; y < GRID_HEIGHT; y++) {
            for (int x = 0; x < GRID_WIDTH; x++) {
                if (grid[y][x] == 2) {
                    rect.set(x * PIXEL_SCALE, y * PIXEL_SCALE, (x + 1) * PIXEL_SCALE, (y + 1) * PIXEL_SCALE);
                    canvas.drawRoundRect(rect, 6f, 6f, goalP);
                }
            }
        }
    }

    private static void drawWallPass(Canvas canvas, int[][] grid, Paint paint, float radius, RectF rect) {
        // Horizontal merged wall runs
        for (int y = 0; y < GRID_HEIGHT; y++) {
            int x = 0;
            while (x < GRID_WIDTH) {
                if (grid[y][x] == 1) {
                    int start = x;
                    while (x < GRID_WIDTH && grid[y][x] == 1) x++;
                    rect.set(start * PIXEL_SCALE, y * PIXEL_SCALE, x * PIXEL_SCALE, (y + 1) * PIXEL_SCALE);
                    canvas.drawRoundRect(rect, radius, radius, paint);
                } else {
                    x++;
                }
            }
        }
        // Vertical connectors between vertically adjacent wall cells (eliminates corner notches)
        for (int x = 0; x < GRID_WIDTH; x++) {
            int y = 0;
            while (y < GRID_HEIGHT) {
                if (grid[y][x] == 1) {
                    int start = y;
                    while (y < GRID_HEIGHT && grid[y][x] == 1) y++;
                    if (y - start > 1) {
                        rect.set(x * PIXEL_SCALE, start * PIXEL_SCALE, (x + 1) * PIXEL_SCALE, y * PIXEL_SCALE);
                        canvas.drawRoundRect(rect, radius, radius, paint);
                    }
                } else {
                    y++;
                }
            }
        }
    }

    private void rebuildStaticMazeLayer() {
        ensureBitmapsReady();
        if (mazeStaticBitmap == null || mazeStaticBitmap.isRecycled()) return;
        Canvas staticCanvas = new Canvas(mazeStaticBitmap);
        staticCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
        drawMazeWallsAndGoal(staticCanvas, mazeGrid, wallShadowPaint, wallFillPaint, goalPaint);
    }

    private void saveState() {
        try {
            SharedPreferences.Editor ed = getSharedPreferences(PREFS_MAZE, MODE_PRIVATE).edit();
            ed.putFloat("ballX", ballX).putFloat("ballY", ballY);
            for (int i = 0; i < NUM_SPIKES; i++) {
                ed.putFloat("spikeX_" + i, spikeX[i])
                        .putFloat("spikeY_" + i, spikeY[i])
                        .putFloat("spikeVelX_" + i, spikeVelX[i])
                        .putFloat("spikeVelY_" + i, spikeVelY[i]);
            }
            StringBuilder sb = new StringBuilder(GRID_HEIGHT * GRID_WIDTH * 2);
            for (int i = 0; i < GRID_HEIGHT; i++) {
                for (int j = 0; j < GRID_WIDTH; j++) {
                    sb.append(mazeGrid[i][j]).append(",");
                }
            }
            ed.putString("grid", sb.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private boolean loadState() {
        try {
            SharedPreferences p = getSharedPreferences(PREFS_MAZE, MODE_PRIVATE);
            String gridStr = p.getString("grid", null);
            if (gridStr == null) return false;
            String[] parts = gridStr.split(",");
            if (parts.length < GRID_HEIGHT * GRID_WIDTH) return false;

            int idx = 0;
            for (int i = 0; i < GRID_HEIGHT; i++) {
                for (int j = 0; j < GRID_WIDTH; j++) {
                    mazeGrid[i][j] = Integer.parseInt(parts[idx++]);
                }
            }

            ballX = clampFloat(p.getFloat("ballX", 1.5f), 1.2f, GRID_WIDTH - 1.2f);
            ballY = clampFloat(p.getFloat("ballY", 1.5f), 1.2f, GRID_HEIGHT - 1.2f);
            spikeX[0] = p.getFloat("spikeX_0", 10.5f); spikeY[0] = p.getFloat("spikeY_0", 13.5f); spikeVelX[0] = p.getFloat("spikeVelX_0", 0.25f); spikeVelY[0] = p.getFloat("spikeVelY_0", 0.25f);
            spikeX[1] = p.getFloat("spikeX_1", 17.5f); spikeY[1] = p.getFloat("spikeY_1", 5.5f);  spikeVelX[1] = p.getFloat("spikeVelX_1", -0.3f); spikeVelY[1] = p.getFloat("spikeVelY_1", 0.2f);
            spikeX[2] = p.getFloat("spikeX_2", 3.5f);  spikeY[2] = p.getFloat("spikeY_2", 21.5f); spikeVelX[2] = p.getFloat("spikeVelX_2", 0.2f);  spikeVelY[2] = p.getFloat("spikeVelY_2", -0.3f);

            rebuildStaticMazeLayer();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private void generatePerfectMaze() {
        for (int i = 0; i < GRID_HEIGHT; i++) {
            for (int j = 0; j < GRID_WIDTH; j++) {
                mazeGrid[i][j] = 1;
            }
        }
        carvePathsDFS(1, 1, new boolean[GRID_HEIGHT][GRID_WIDTH]);
        mazeGrid[1][1] = 0;
        mazeGrid[GRID_HEIGHT - 2][GRID_WIDTH - 2] = 2;
        ballX = 1.5f;
        ballY = 1.5f;
        velX = 0f;
        velY = 0f;
        spikeX[0] = 10.5f; spikeY[0] = 13.5f; spikeVelX[0] = 0.25f; spikeVelY[0] = 0.25f;
        spikeX[1] = 17.5f; spikeY[1] = 5.5f;  spikeVelX[1] = -0.3f; spikeVelY[1] = 0.2f;
        spikeX[2] = 3.5f;  spikeY[2] = 21.5f; spikeVelX[2] = 0.2f;  spikeVelY[2] = -0.3f;
        rebuildStaticMazeLayer();
    }

    private void carvePathsDFS(int cx, int cy, boolean[][] visited) {
        visited[cy][cx] = true;
        mazeGrid[cy][cx] = 0;
        int[] dx = {0, 0, -2, 2};
        int[] dy = {-2, 2, 0, 0};
        List<Integer> dirs = Arrays.asList(0, 1, 2, 3);
        Collections.shuffle(dirs, random);
        for (int d : dirs) {
            int nx = cx + dx[d];
            int ny = cy + dy[d];
            if (nx > 0 && nx < GRID_WIDTH - 1 && ny > 0 && ny < GRID_HEIGHT - 1 && !visited[ny][nx]) {
                mazeGrid[cy + dy[d] / 2][cx + dx[d] / 2] = 0;
                carvePathsDFS(nx, ny, visited);
            }
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (!isPlaying || e == null || e.sensor == null || e.sensor.getType() != Sensor.TYPE_ACCELEROMETER) return;
        float rawX = e.values[0];
        float rawY = e.values[1];
        float sx = rawX, sy = rawY;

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

        accelX = -sx * 0.05f;
        accelY = sy * 0.05f;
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

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private Notification createNotification() {
        String chId = "maze_service";
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (nm != null) {
                nm.createNotificationChannel(new NotificationChannel(chId, "Maze Game", NotificationManager.IMPORTANCE_LOW));
            }
            return new Notification.Builder(this, chId)
                    .setContentTitle("Maze Active")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .build();
        }
        return new Notification.Builder(this)
                .setContentTitle("Maze Active")
                .setSmallIcon(R.mipmap.ic_launcher)
                .build();
    }

    @Override
    public void onDestroy() {
        boolean silent = MainActivity.sSilentStopServices.remove(getClass().getName());
        boolean wasPlaying = isPlaying;
        isPlaying = false;
        sIsPlaying = false;

        if (sensorManager != null && isSensorRegistered) {
            try { sensorManager.unregisterListener(this); } catch (Throwable ignored) {}
            isSensorRegistered = false;
        }
        gameLoopHandler.removeCallbacksAndMessages(null);

        if (wasPlaying) {
            saveState();
            renderFrame(true);
            if (!silent) {
                MainActivity.setWidgetUserPaused(this, MazeWidgetProvider.class, true);
            }
        }

        stopFgCompat();

        // Let GC collect frameBitmap safely (avoids recycled-bitmap draw races in in-app AppWidgetHostView)
        frameBitmap = null;
        frameCanvas = null;
        if (mazeStaticBitmap != null && !mazeStaticBitmap.isRecycled()) {
            try { mazeStaticBitmap.recycle(); } catch (Throwable ignored) {}
            mazeStaticBitmap = null;
        }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private static float clampFloat(float v, float min, float max) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return min;
        return Math.max(min, Math.min(max, v));
    }
}