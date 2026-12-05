package com.abhinav.ownapp;

import android.app.*;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.graphics.*;
import android.hardware.*;
import android.os.*;
import android.widget.RemoteViews;

@SuppressWarnings("all")
public class WaterSensorService extends Service implements SensorEventListener {
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private float currentWaterAngle = 0, currentVelocity = 0;
    private boolean isRunning = false, isForeground = false, isSensorRegistered = false;

    @Override
    public void onCreate() {
        super.onCreate();
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager != null) accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        MainActivity.sSilentStopServices.remove(getClass().getName());
        MainActivity.setWidgetUserPaused(this, WaterWidgetProvider.class, false);
        boolean inAppStart = intent != null && intent.getBooleanExtra(MainActivity.EXTRA_IN_APP_START, false);
        boolean needFgs = !inAppStart || MainActivity.shouldRunAsForegroundWidget(this, WaterWidgetProvider.class);
        if (needFgs && !isForeground) startForegroundProtection();
        else if (!needFgs && isForeground) stopFgCompat();

        isRunning = true;
        if (sensorManager != null && accelerometer != null && !isSensorRegistered) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME);
            isSensorRegistered = true;
        }
        updateWidget(0f); // Render immediately so flat device doesn't look stuck
        return needFgs ? START_STICKY : START_NOT_STICKY;
    }

    private void startForegroundProtection() {
        String chId = "water_channel";
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null)
            nm.createNotificationChannel(new NotificationChannel(chId, "Water Widget", NotificationManager.IMPORTANCE_LOW));
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? new Notification.Builder(this, chId) : new Notification.Builder(this);
        startForeground(1, b.setContentTitle("Water Widget Active").setSmallIcon(R.mipmap.ic_launcher).build());
        isForeground = true;
    }

    private void stopFgCompat() {
        if (!isForeground) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(Service.STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
        isForeground = false;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (isRunning && event.sensor.getType() == Sensor.TYPE_ACCELEROMETER && Math.abs(event.values[0]) > 0.05f) {
            updateWidget(event.values[0]);
        }
    }

    private void updateWidget(float tilt) {
        float targetAngle = tilt * 0.15f, springStrength = 0.05f, damping = 0.92f;
        currentVelocity = (currentVelocity + (targetAngle - currentWaterAngle) * springStrength) * damping;
        currentWaterAngle = Math.max(-1.0f, Math.min(1.0f, currentWaterAngle + currentVelocity));

        Bitmap bitmap = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Path containerPath = new Path(); containerPath.addRoundRect(0, 0, 300, 300, 40, 40, Path.Direction.CW);
        canvas.clipPath(containerPath); canvas.drawColor(Color.TRANSPARENT);

        Paint paint = new Paint(); paint.setStyle(Paint.Style.FILL); paint.setAntiAlias(true); paint.setAlpha(220);
        paint.setShader(new LinearGradient(0, 100, 0, 300, Color.parseColor("#72E7FF"), Color.parseColor("#005073"), Shader.TileMode.CLAMP));

        float centerX = 150, centerY = 200;
        float x1 = centerX - (450 * (float) Math.cos(currentWaterAngle)), y1 = centerY - (450 * (float) Math.sin(currentWaterAngle));
        float x2 = centerX + (450 * (float) Math.cos(currentWaterAngle)), y2 = centerY + (float) Math.sin(currentWaterAngle) * 450;

        Path waterPath = new Path();
        waterPath.moveTo(x1, y1); waterPath.quadTo(centerX, centerY - 10, x2, y2);
        waterPath.lineTo(300, 300); waterPath.lineTo(0, 300); waterPath.close();
        canvas.drawPath(waterPath, paint);

        RemoteViews views = new RemoteViews(getPackageName(), R.layout.water_widget);
        SharedPreferences themePrefs = getSharedPreferences(SnakeWidget.PREFS_NAME, Context.MODE_PRIVATE);
        boolean isDarkTheme = themePrefs.getBoolean(SnakeWidget.PREF_IS_DARK, true);
        views.setInt(R.id.water_bg_layer, "setColorFilter", isDarkTheme ? Color.parseColor("#151515") : Color.WHITE);
        views.setInt(R.id.btn_toggle_water, "setColorFilter", isDarkTheme ? Color.WHITE : Color.parseColor("#222222"));
        views.setImageViewResource(R.id.btn_toggle_water, isRunning ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        views.setImageViewBitmap(R.id.water_canvas, bitmap);

        AppWidgetManager.getInstance(getApplicationContext()).updateAppWidget(new ComponentName(this, WaterWidgetProvider.class), views);
    }

    @Override
    public void onDestroy() {
        boolean silent = MainActivity.sSilentStopServices.remove(getClass().getName());
        if (!silent) MainActivity.setWidgetUserPaused(this, WaterWidgetProvider.class, true);
        isRunning = false;
        if (sensorManager != null && isSensorRegistered) { sensorManager.unregisterListener(this); isSensorRegistered = false; }
        try { updateWidget(0f); } catch (Exception ignored) {}
        stopFgCompat();
        super.onDestroy();
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    @Override public IBinder onBind(Intent intent) { return null; }
}