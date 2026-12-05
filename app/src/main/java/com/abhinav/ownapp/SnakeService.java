package com.abhinav.ownapp;

import android.app.*;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.View;
import android.widget.RemoteViews;

@SuppressWarnings("all")
public class SnakeService extends Service {
    private static final SnakeEngine engine = new SnakeEngine();
    private static boolean isRunning = false;
    private boolean isForeground = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final int UPDATE_RATE = 500;

    private final Runnable gameLoop = new Runnable() {
        @Override public void run() {
            if (isRunning) { engine.move(); updateWidget(); handler.postDelayed(this, UPDATE_RATE); }
        }
    };

    @Override public void onCreate() { super.onCreate(); }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        MainActivity.sSilentStopServices.remove(getClass().getName());
        MainActivity.setWidgetUserPaused(this, SnakeWidget.class, false);
        boolean inAppStart = intent != null && intent.getBooleanExtra(MainActivity.EXTRA_IN_APP_START, false);
        boolean needFgs = !inAppStart || MainActivity.shouldRunAsForegroundWidget(this, SnakeWidget.class);
        if (needFgs && !isForeground) startForegroundProtection();
        else if (!needFgs && isForeground) stopFgCompat();

        isRunning = true;
        handler.removeCallbacks(gameLoop);
        updateWidget();
        handler.postDelayed(gameLoop, UPDATE_RATE);
        return needFgs ? START_STICKY : START_NOT_STICKY;
    }

    private void startForegroundProtection() {
        String chId = "snake_game_channel";
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null)
            nm.createNotificationChannel(new NotificationChannel(chId, "Snake Widget", NotificationManager.IMPORTANCE_LOW));
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? new Notification.Builder(this, chId) : new Notification.Builder(this);
        startForeground(2, b.setContentTitle("Own's Auto Snake").setContentText("Game is running...").setSmallIcon(R.mipmap.ic_launcher).build());
        isForeground = true;
    }

    private void stopFgCompat() {
        if (!isForeground) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(Service.STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
        isForeground = false;
    }

    private void updateWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        ComponentName thisWidget = new ComponentName(this, SnakeWidget.class);
        RemoteViews views = new RemoteViews(getPackageName(), R.layout.snake_widget);

        SharedPreferences prefs = getSharedPreferences(SnakeWidget.PREFS_NAME, Context.MODE_PRIVATE);
        boolean isDarkTheme = prefs.getBoolean(SnakeWidget.PREF_IS_DARK, true);
        int rootBgColor = isDarkTheme ? Color.BLACK : Color.WHITE;
        int snakeColor = isDarkTheme ? Color.WHITE : Color.BLACK;
        int buttonTint = isDarkTheme ? Color.WHITE : Color.parseColor("#222222");

        views.setInt(R.id.widget_bg_layer, "setColorFilter", rootBgColor);

        Bitmap bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap); canvas.drawColor(Color.TRANSPARENT);
        Paint paint = new Paint(); paint.setAntiAlias(true);
        int cellSize = 400 / engine.width; float padding = 0.5f, cornerRadius = cellSize * 0.35f;

        paint.setColor(Color.RED);
        canvas.drawRoundRect(new RectF((engine.food.x * cellSize) + padding, (engine.food.y * cellSize) + padding, ((engine.food.x + 1) * cellSize) - padding, ((engine.food.y + 1) * cellSize) - padding), cornerRadius, cornerRadius, paint);

        paint.setColor(snakeColor);
        for (Point p : engine.snake) {
            canvas.drawRoundRect(new RectF((p.x * cellSize) + padding, (p.y * cellSize) + padding, ((p.x + 1) * cellSize) - padding, ((p.y + 1) * cellSize) - padding), cornerRadius, cornerRadius, paint);
        }

        views.setImageViewBitmap(R.id.widget_image_view, bitmap);
        views.setImageViewResource(R.id.btn_toggle, isRunning ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        views.setInt(R.id.btn_toggle, "setColorFilter", buttonTint);
        views.setViewVisibility(R.id.widget_title_text, isRunning ? View.GONE : View.VISIBLE);
        views.setTextColor(R.id.widget_title_text, isDarkTheme ? Color.parseColor("#888888") : Color.parseColor("#666666"));
        manager.updateAppWidget(thisWidget, views);
    }

    @Override
    public void onDestroy() {
        boolean silent = MainActivity.sSilentStopServices.remove(getClass().getName());
        if (!silent) MainActivity.setWidgetUserPaused(this, SnakeWidget.class, true);
        isRunning = false;
        handler.removeCallbacks(gameLoop);
        try { updateWidget(); } catch (Exception ignored) {}
        stopFgCompat();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}