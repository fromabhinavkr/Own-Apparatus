package com.abhinav.ownapp;

import android.app.*;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.graphics.*;
import android.hardware.*;
import android.os.*;
import android.widget.RemoteViews;

@SuppressWarnings("all")
public class HourglassService extends Service implements SensorEventListener {
    private boolean isRunning = false, isForeground = false, isSensorRegistered = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private float tiltX = 0, tiltY = 9.8f;

    private final int GRID_SIZE = 21, UPDATE_RATE = 100;
    private int[][] sandGrid = new int[GRID_SIZE][GRID_SIZE];
    private final int[] SHAPE_WIDTHS = {9, 7, 7, 6, 5, 4, 3, 2, 1, 0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 7, 9};

    private final Runnable physicsLoop = new Runnable() {
        @Override public void run() {
            if (isRunning) { updatePhysics(); drawWidget(); handler.postDelayed(this, UPDATE_RATE); }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        initializeSand();
    }

    private void initializeSand() {
        for (int y = 1; y <= 8; y++) for (int x = 0; x < GRID_SIZE; x++)
            if (Math.abs(x - (GRID_SIZE / 2)) <= SHAPE_WIDTHS[y]) sandGrid[x][y] = 1;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        MainActivity.sSilentStopServices.remove(getClass().getName());
        MainActivity.setWidgetUserPaused(this, HourglassWidget.class, false);
        boolean inAppStart = intent != null && intent.getBooleanExtra(MainActivity.EXTRA_IN_APP_START, false);
        boolean needFgs = !inAppStart || MainActivity.shouldRunAsForegroundWidget(this, HourglassWidget.class);
        if (needFgs && !isForeground) startForegroundProtection();
        else if (!needFgs && isForeground) stopFgCompat();

        isRunning = true;
        if (sensorManager != null && accelerometer != null && !isSensorRegistered) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
            isSensorRegistered = true;
        }
        handler.removeCallbacks(physicsLoop);
        handler.post(physicsLoop);
        return needFgs ? START_STICKY : START_NOT_STICKY;
    }

    private void updatePhysics() {
        int[][] newGrid = new int[GRID_SIZE][GRID_SIZE];
        int dropX = 0, dropY = 1;
        if (Math.abs(tiltX) > Math.abs(tiltY)) { dropX = (tiltX > 0) ? -1 : 1; dropY = 0; }
        else { dropX = 0; dropY = (tiltY > 0) ? 1 : -1; }

        int startX = (dropX > 0) ? GRID_SIZE - 1 : 0, endX = (dropX > 0) ? -1 : GRID_SIZE, stepX = (dropX > 0) ? -1 : 1;
        int startY = (dropY > 0) ? GRID_SIZE - 1 : 0, endY = (dropY > 0) ? -1 : GRID_SIZE, stepY = (dropY > 0) ? -1 : 1;

        for (int y = startY; y != endY; y += stepY) {
            for (int x = startX; x != endX; x += stepX) {
                if (sandGrid[x][y] != 1) continue;
                int nextX = x + dropX, nextY = y + dropY;
                int d1 = Math.random() > 0.5 ? 1 : -1, d2 = -d1;
                int sx1 = x + ((dropX == 0) ? d1 : dropX), sy1 = y + ((dropY == 0) ? d1 : dropY);
                int sx2 = x + ((dropX == 0) ? d2 : dropX), sy2 = y + ((dropY == 0) ? d2 : dropY);

                if (isInsideHourglass(nextX, nextY) && sandGrid[nextX][nextY] == 0 && newGrid[nextX][nextY] == 0) newGrid[nextX][nextY] = 1;
                else if (isInsideHourglass(sx1, sy1) && sandGrid[sx1][sy1] == 0 && newGrid[sx1][sy1] == 0) newGrid[sx1][sy1] = 1;
                else if (isInsideHourglass(sx2, sy2) && sandGrid[sx2][sy2] == 0 && newGrid[sx2][sy2] == 0) newGrid[sx2][sy2] = 1;
                else newGrid[x][y] = 1;
            }
        }
        sandGrid = newGrid;
    }

    private boolean isInsideHourglass(int x, int y) {
        return x >= 0 && x < GRID_SIZE && y >= 0 && y < GRID_SIZE && Math.abs(x - (GRID_SIZE / 2)) <= SHAPE_WIDTHS[y];
    }

    private void drawWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        ComponentName thisWidget = new ComponentName(this, HourglassWidget.class);
        RemoteViews views = new RemoteViews(getPackageName(), R.layout.hourglass_widget);

        SharedPreferences themePrefs = getSharedPreferences(SnakeWidget.PREFS_NAME, Context.MODE_PRIVATE);
        boolean isDarkTheme = themePrefs.getBoolean(SnakeWidget.PREF_IS_DARK, true);
        int rootBgColor = isDarkTheme ? Color.parseColor("#151515") : Color.WHITE;
        int buttonTint = isDarkTheme ? Color.WHITE : Color.parseColor("#222222");
        int activeSandColor = isDarkTheme ? Color.parseColor("#E0E0E0") : Color.parseColor("#333333");
        int emptyGlassColor = isDarkTheme ? Color.parseColor("#333333") : Color.parseColor("#E0E0E0");

        views.setInt(R.id.hourglass_bg_layer, "setColorFilter", rootBgColor);
        views.setInt(R.id.btn_toggle_hourglass, "setColorFilter", buttonTint);

        Bitmap bitmap = Bitmap.createBitmap(420, 420, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap); canvas.drawColor(Color.TRANSPARENT);
        Paint paint = new Paint(); paint.setAntiAlias(true);
        int cellSize = 420 / GRID_SIZE; float radius = (cellSize / 2f) - 2f;

        for (int y = 0; y < GRID_SIZE; y++) for (int x = 0; x < GRID_SIZE; x++) {
            if (!isInsideHourglass(x, y)) continue;
            paint.setColor(sandGrid[x][y] == 1 ? activeSandColor : emptyGlassColor);
            canvas.drawCircle((x * cellSize) + (cellSize / 2f), (y * cellSize) + (cellSize / 2f), radius, paint);
        }

        views.setImageViewBitmap(R.id.hourglass_image_view, bitmap);
        views.setImageViewResource(R.id.btn_toggle_hourglass, isRunning ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        manager.updateAppWidget(thisWidget, views);
    }

    @Override public void onSensorChanged(SensorEvent e) { if (e.sensor.getType() == Sensor.TYPE_ACCELEROMETER) { tiltX = e.values[0]; tiltY = e.values[1]; } }
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private void startForegroundProtection() {
        String chId = "hourglass_channel";
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null)
            nm.createNotificationChannel(new NotificationChannel(chId, "Hourglass Widget", NotificationManager.IMPORTANCE_LOW));
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? new Notification.Builder(this, chId) : new Notification.Builder(this);
        startForeground(3, b.setContentTitle("Own's Hourglass").setSmallIcon(R.mipmap.ic_launcher).build());
        isForeground = true;
    }

    private void stopFgCompat() {
        if (!isForeground) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(Service.STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
        isForeground = false;
    }

    @Override
    public void onDestroy() {
        boolean silent = MainActivity.sSilentStopServices.remove(getClass().getName());
        if (!silent) MainActivity.setWidgetUserPaused(this, HourglassWidget.class, true);
        isRunning = false;
        handler.removeCallbacks(physicsLoop);
        if (sensorManager != null && isSensorRegistered) { sensorManager.unregisterListener(this); isSensorRegistered = false; }
        try { drawWidget(); } catch (Exception ignored) {}
        stopFgCompat();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}