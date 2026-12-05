package com.abhinav.ownapp;

import android.app.*;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.graphics.*;
import android.hardware.*;
import android.os.*;
import android.view.View;
import android.widget.RemoteViews;
import java.util.*;

@SuppressWarnings("all")
public class MazeGameService extends Service implements SensorEventListener {
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private final Handler gameLoopHandler = new Handler(Looper.getMainLooper());
    private boolean isPlaying = false, isForeground = false, isSensorRegistered = false;

    private static final int GRID_WIDTH = 21, GRID_HEIGHT = 27, PIXEL_SCALE = 32;
    private static final int BITMAP_WIDTH = GRID_WIDTH * PIXEL_SCALE, BITMAP_HEIGHT = GRID_HEIGHT * PIXEL_SCALE;
    private static final float FRICTION = 0.85f, BALL_RADIUS = 0.2f;
    private static final int NUM_SPIKES = 3;

    private Paint wallPaint, ballPaint, goalPaint, spikePaint;
    private float ballX = 1.5f, ballY = 1.5f, velX = 0f, velY = 0f, accelX = 0f, accelY = 0f;
    private final float[] spikeX = new float[NUM_SPIKES], spikeY = new float[NUM_SPIKES], spikeVelX = new float[NUM_SPIKES], spikeVelY = new float[NUM_SPIKES];
    private int[][] mazeGrid = new int[GRID_HEIGHT][GRID_WIDTH];
    private final Path mazeWallPath = new Path();

    @Override
    public void onCreate() {
        super.onCreate();
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        wallPaint = new Paint(Paint.ANTI_ALIAS_FLAG); ballPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        goalPaint = new Paint(Paint.ANTI_ALIAS_FLAG); spikePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        setupNeumorphicTheme();
    }

    private void setupNeumorphicTheme() {
        wallPaint.setColor(Color.parseColor("#2C2F36")); wallPaint.setPathEffect(new CornerPathEffect(25.0f)); wallPaint.setShadowLayer(14f, 8f, 8f, Color.parseColor("#0A0B0E"));
        ballPaint.setColor(Color.parseColor("#4A90E2")); ballPaint.setShadowLayer(10f, 0f, 6f, Color.BLACK);
        goalPaint.setColor(Color.parseColor("#34C759")); goalPaint.setShadowLayer(10f, 0f, 6f, Color.BLACK);
        spikePaint.setColor(Color.parseColor("#FF3B30")); spikePaint.setShadowLayer(10f, 0f, 6f, Color.BLACK);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        MainActivity.sSilentStopServices.remove(getClass().getName());
        boolean inAppStart = intent != null && intent.getBooleanExtra(MainActivity.EXTRA_IN_APP_START, false);
        boolean autoStart = intent != null && intent.getBooleanExtra(MainActivity.EXTRA_AUTO_START, false);
        boolean needFgs = !inAppStart || MainActivity.shouldRunAsForegroundWidget(this, MazeWidgetProvider.class);

        if (isPlaying) {
            if (autoStart) return needFgs ? START_STICKY : START_NOT_STICKY; // Already running on resume: don't toggle off
            MainActivity.setWidgetUserPaused(this, MazeWidgetProvider.class, true);
            stopGame();
            return START_NOT_STICKY;
        }

        MainActivity.setWidgetUserPaused(this, MazeWidgetProvider.class, false);
        if (needFgs && !isForeground) { startForeground(999, createNotification()); isForeground = true; }
        else if (!needFgs && isForeground) stopFgCompat();

        isPlaying = true;
        if (!loadState()) generatePerfectMaze();
        if (sensorManager != null && accelerometer != null && !isSensorRegistered) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME);
            isSensorRegistered = true;
        }
        gameLoopHandler.removeCallbacks(gameRunnable);
        gameLoopHandler.post(gameRunnable);
        return needFgs ? START_STICKY : START_NOT_STICKY;
    }

    private void stopGame() {
        isPlaying = false;
        if (sensorManager != null && isSensorRegistered) { sensorManager.unregisterListener(this); isSensorRegistered = false; }
        gameLoopHandler.removeCallbacks(gameRunnable);
        saveState(); renderFrame(true); stopFgCompat(); stopSelf();
    }

    private void stopFgCompat() {
        if (!isForeground) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(Service.STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
        isForeground = false;
    }

    private boolean isColliding(float x, float y) {
        float[] pts = {x - BALL_RADIUS, y - BALL_RADIUS, x + BALL_RADIUS, y - BALL_RADIUS, x - BALL_RADIUS, y + BALL_RADIUS, x + BALL_RADIUS, y + BALL_RADIUS};
        for (int i = 0; i < pts.length; i += 2) {
            int gx = (int) pts[i], gy = (int) pts[i + 1];
            if (gx < 0 || gx >= GRID_WIDTH || gy < 0 || gy >= GRID_HEIGHT || mazeGrid[gy][gx] == 1) return true;
        }
        return false;
    }

    private final Runnable gameRunnable = new Runnable() {
        @Override public void run() {
            if (!isPlaying) return;
            velX = (velX + accelX) * FRICTION; velY = (velY + accelY) * FRICTION;
            float moveDist = (float) Math.hypot(velX, velY); int steps = (int) Math.ceil(moveDist / 0.2f);
            if (steps > 0) {
                float stepX = velX / steps, stepY = velY / steps;
                for (int s = 0; s < steps; s++) {
                    if (!isColliding(ballX + stepX, ballY)) ballX += stepX; else { velX = 0f; stepX = 0f; }
                    if (!isColliding(ballX, ballY + stepY)) ballY += stepY; else { velY = 0f; stepY = 0f; }
                }
            }
            for (int i = 0; i < NUM_SPIKES; i++) {
                spikeX[i] += spikeVelX[i]; spikeY[i] += spikeVelY[i];
                if (spikeX[i] <= 1f || spikeX[i] >= GRID_WIDTH - 1f) spikeVelX[i] *= -1;
                if (spikeY[i] <= 1f || spikeY[i] >= GRID_HEIGHT - 1f) spikeVelY[i] *= -1;
                if (Math.hypot(ballX - spikeX[i], ballY - spikeY[i]) < (BALL_RADIUS + 0.35f)) { ballX = 1.5f; ballY = 1.5f; velX = 0f; velY = 0f; break; }
            }
            if (mazeGrid[(int) ballY][(int) ballX] == 2) { generatePerfectMaze(); saveState(); }
            renderFrame(false);
            gameLoopHandler.postDelayed(this, 80);
        }
    };

    private void renderFrame(boolean showIcon) {
        try {
            Bitmap bitmap = Bitmap.createBitmap(BITMAP_WIDTH, BITMAP_HEIGHT, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
            canvas.drawPath(mazeWallPath, wallPaint);
            for (int y = 0; y < GRID_HEIGHT; y++) for (int x = 0; x < GRID_WIDTH; x++)
                if (mazeGrid[y][x] == 2) canvas.drawRoundRect(new RectF(x * PIXEL_SCALE, y * PIXEL_SCALE, (x + 1) * PIXEL_SCALE, (y + 1) * PIXEL_SCALE), 10f, 10f, goalPaint);
            canvas.drawCircle(ballX * PIXEL_SCALE, ballY * PIXEL_SCALE, PIXEL_SCALE * 0.35f, ballPaint);
            Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG); corePaint.setColor(Color.WHITE);
            for (int i = 0; i < NUM_SPIKES; i++) {
                canvas.drawCircle(spikeX[i] * PIXEL_SCALE, spikeY[i] * PIXEL_SCALE, PIXEL_SCALE * 0.3f, spikePaint);
                canvas.drawCircle(spikeX[i] * PIXEL_SCALE, spikeY[i] * PIXEL_SCALE, PIXEL_SCALE * 0.1f, corePaint);
            }
            updateWidget(bitmap, showIcon);
            bitmap.recycle();
        } catch (Exception ignored) {}
    }

    private void updateWidget(Bitmap bitmap, boolean showIcon) {
        try {
            RemoteViews views = new RemoteViews(getPackageName(), R.layout.widget_maze);
            views.setImageViewBitmap(R.id.maze_canvas, bitmap);
            views.setViewVisibility(R.id.maze_status_icon, showIcon ? View.VISIBLE : View.GONE);
            AppWidgetManager.getInstance(this).updateAppWidget(new ComponentName(this, MazeWidgetProvider.class), views);
        } catch (Exception ignored) {}
    }

    private void saveState() {
        SharedPreferences.Editor ed = getSharedPreferences("MazeState", MODE_PRIVATE).edit();
        ed.putFloat("ballX", ballX).putFloat("ballY", ballY);
        for (int i = 0; i < NUM_SPIKES; i++) ed.putFloat("spikeX_" + i, spikeX[i]).putFloat("spikeY_" + i, spikeY[i]).putFloat("spikeVelX_" + i, spikeVelX[i]).putFloat("spikeVelY_" + i, spikeVelY[i]);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < GRID_HEIGHT; i++) for (int j = 0; j < GRID_WIDTH; j++) sb.append(mazeGrid[i][j]).append(",");
        ed.putString("grid", sb.toString()).apply();
    }

    private boolean loadState() {
        SharedPreferences p = getSharedPreferences("MazeState", MODE_PRIVATE);
        String gridStr = p.getString("grid", null); if (gridStr == null) return false;
        ballX = p.getFloat("ballX", 1.5f); ballY = p.getFloat("ballY", 1.5f);
        spikeX[0] = p.getFloat("spikeX_0", 10.5f); spikeY[0] = p.getFloat("spikeY_0", 13.5f); spikeVelX[0] = p.getFloat("spikeVelX_0", 0.25f); spikeVelY[0] = p.getFloat("spikeVelY_0", 0.25f);
        spikeX[1] = p.getFloat("spikeX_1", 17.5f); spikeY[1] = p.getFloat("spikeY_1", 5.5f); spikeVelX[1] = p.getFloat("spikeVelX_1", -0.3f); spikeVelY[1] = p.getFloat("spikeVelY_1", 0.2f);
        spikeX[2] = p.getFloat("spikeX_2", 3.5f); spikeY[2] = p.getFloat("spikeY_2", 21.5f); spikeVelX[2] = p.getFloat("spikeVelX_2", 0.2f); spikeVelY[2] = p.getFloat("spikeVelY_2", -0.3f);
        String[] parts = gridStr.split(","); if (parts.length < GRID_HEIGHT * GRID_WIDTH) return false;
        int idx = 0;
        try {
            for (int i = 0; i < GRID_HEIGHT; i++) for (int j = 0; j < GRID_WIDTH; j++) mazeGrid[i][j] = Integer.parseInt(parts[idx++]);
            buildMazePath(); return true;
        } catch (Exception e) { return false; }
    }

    private void generatePerfectMaze() {
        for (int i = 0; i < GRID_HEIGHT; i++) for (int j = 0; j < GRID_WIDTH; j++) mazeGrid[i][j] = 1;
        carvePathsDFS(1, 1, new boolean[GRID_HEIGHT][GRID_WIDTH]);
        mazeGrid[1][1] = 0; mazeGrid[GRID_HEIGHT - 2][GRID_WIDTH - 2] = 2;
        ballX = 1.5f; ballY = 1.5f;
        spikeX[0] = 10.5f; spikeY[0] = 13.5f; spikeVelX[0] = 0.25f; spikeVelY[0] = 0.25f;
        spikeX[1] = 17.5f; spikeY[1] = 5.5f; spikeVelX[1] = -0.3f; spikeVelY[1] = 0.2f;
        spikeX[2] = 3.5f; spikeY[2] = 21.5f; spikeVelX[2] = 0.2f; spikeVelY[2] = -0.3f;
        buildMazePath();
    }

    private void carvePathsDFS(int cx, int cy, boolean[][] visited) {
        visited[cy][cx] = true; mazeGrid[cy][cx] = 0;
        int[] dx = {0, 0, -2, 2}, dy = {-2, 2, 0, 0};
        List<Integer> dirs = Arrays.asList(0, 1, 2, 3); Collections.shuffle(dirs, new Random());
        for (int d : dirs) {
            int nx = cx + dx[d], ny = cy + dy[d];
            if (nx > 0 && nx < GRID_WIDTH - 1 && ny > 0 && ny < GRID_HEIGHT - 1 && !visited[ny][nx]) {
                mazeGrid[cy + dy[d] / 2][cx + dx[d] / 2] = 0; carvePathsDFS(nx, ny, visited);
            }
        }
    }

    private void buildMazePath() {
        mazeWallPath.reset(); Path cell = new Path();
        for (int y = 0; y < GRID_HEIGHT; y++) for (int x = 0; x < GRID_WIDTH; x++) if (mazeGrid[y][x] == 1) {
            cell.reset(); cell.addRect(x * PIXEL_SCALE, y * PIXEL_SCALE, (x + 1) * PIXEL_SCALE, (y + 1) * PIXEL_SCALE, Path.Direction.CW);
            mazeWallPath.op(cell, Path.Op.UNION);
        }
    }

    @Override public void onSensorChanged(SensorEvent e) { if (e.sensor.getType() == Sensor.TYPE_ACCELEROMETER) { accelX = -e.values[0] * 0.05f; accelY = e.values[1] * 0.05f; } }
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private Notification createNotification() {
        String chId = "maze_service"; NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (nm != null) nm.createNotificationChannel(new NotificationChannel(chId, "Maze Game", NotificationManager.IMPORTANCE_LOW));
            return new Notification.Builder(this, chId).setContentTitle("Maze Active").setSmallIcon(R.drawable.ic_launcher_foreground).build();
        }
        return new Notification.Builder(this).setContentTitle("Maze Active").setSmallIcon(R.drawable.ic_launcher_foreground).build();
    }

    @Override
    public void onDestroy() {
        boolean silent = MainActivity.sSilentStopServices.remove(getClass().getName());
        if (isPlaying) {
            isPlaying = false;
            if (sensorManager != null && isSensorRegistered) { sensorManager.unregisterListener(this); isSensorRegistered = false; }
            gameLoopHandler.removeCallbacks(gameRunnable);
            saveState(); renderFrame(true);
            if (!silent) MainActivity.setWidgetUserPaused(this, MazeWidgetProvider.class, true);
        }
        stopFgCompat();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}