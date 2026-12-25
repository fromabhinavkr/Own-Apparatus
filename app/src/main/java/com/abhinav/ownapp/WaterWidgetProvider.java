package com.abhinav.ownapp;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.widget.RemoteViews;

/**
 * WaterWidgetProvider manages the interactive liquid water home screen & in-app widget.
 * It syncs play/pause state cleanly with WaterSensorService, renders a realistic liquid
 * water frame even when paused, and uses crash-safe smart service startup.
 */
public class WaterWidgetProvider extends AppWidgetProvider {

    public static final String ACTION_TOGGLE = "TOGGLE_WATER";
    public static final String PREFS_NAME = "WaterWidgetPrefs";
    public static final String PREF_IS_RUNNING = "is_running_";
    public static final String PREF_GLOBAL_RUNNING = "water_global_running";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (appWidgetIds == null) return;
        for (int appWidgetId : appWidgetIds) {
            updateWidgetUI(context, appWidgetManager, appWidgetId);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            super.onReceive(context, intent);
        } catch (Throwable ignored) {}

        if (intent == null) return;

        if (ACTION_TOGGLE.equals(intent.getAction())) {
            int appWidgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID
            );

            // Determine current true running state (prefer live service state to avoid desync)
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            boolean currentlyRunning = WaterSensorService.isServiceRunning()
                    || prefs.getBoolean(PREF_GLOBAL_RUNNING, false);

            boolean newState = !currentlyRunning;
            SharedPreferences.Editor editor = prefs.edit().putBoolean(PREF_GLOBAL_RUNNING, newState);
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                editor.putBoolean(PREF_IS_RUNNING + appWidgetId, newState);
            }
            editor.apply();

            // Keep MainActivity auto-start pause state synchronized with user tap
            MainActivity.setWidgetUserPaused(context, WaterWidgetProvider.class, !newState);

            if (newState) {
                // Smart start avoids Android 12+ foreground service exceptions when hosted in-app
                MainActivity.startWidgetServiceSmart(context, WaterSensorService.class, WaterWidgetProvider.class);
            } else {
                try {
                    context.stopService(new Intent(context.getApplicationContext(), WaterSensorService.class));
                } catch (Throwable ignored) {}
            }

            // Refresh all active water widget instances so icons & water frame stay synchronized
            try {
                AppWidgetManager awm = AppWidgetManager.getInstance(context.getApplicationContext());
                int[] allIds = awm.getAppWidgetIds(new ComponentName(context, WaterWidgetProvider.class));
                if (allIds != null && allIds.length > 0) {
                    for (int id : allIds) {
                        prefs.edit().putBoolean(PREF_IS_RUNNING + id, newState).apply();
                        updateWidgetUI(context, awm, id);
                    }
                } else if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    updateWidgetUI(context, awm, appWidgetId);
                }
            } catch (Throwable ignored) {}
        }
    }

    @Override
    public void onDisabled(Context context) {
        super.onDisabled(context);
        // Stop sensor service cleanly once the last water widget is removed
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().putBoolean(PREF_GLOBAL_RUNNING, false).apply();
            context.stopService(new Intent(context.getApplicationContext(), WaterSensorService.class));
        } catch (Throwable ignored) {}
    }

    /**
     * Builds the PendingIntent used by the play/pause toggle button on each widget instance.
     * Shared with WaterSensorService so frame updates never lose button clickability.
     */
    public static PendingIntent createTogglePendingIntent(Context context, int appWidgetId) {
        Intent intent = new Intent(context.getApplicationContext(), WaterWidgetProvider.class);
        intent.setAction(ACTION_TOGGLE);
        intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);

        return PendingIntent.getBroadcast(
                context.getApplicationContext(),
                appWidgetId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    private void updateWidgetUI(Context context, AppWidgetManager appWidgetManager, int appWidgetId) {
        try {
            SharedPreferences waterPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            boolean isRunning = WaterSensorService.isServiceRunning()
                    || waterPrefs.getBoolean(PREF_GLOBAL_RUNNING, false);

            // Global theme state shared across widgets
            SharedPreferences themePrefs = context.getSharedPreferences(SnakeWidget.PREFS_NAME, Context.MODE_PRIVATE);
            boolean isDarkTheme = themePrefs.getBoolean(SnakeWidget.PREF_IS_DARK, true);

            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.water_widget);

            // Tint container background and play/pause icon based on theme
            int rootBgColor = isDarkTheme ? Color.parseColor("#151515") : Color.WHITE;
            int iconTintColor = isDarkTheme ? Color.WHITE : Color.parseColor("#222222");
            views.setInt(R.id.water_bg_layer, "setColorFilter", rootBgColor);
            views.setInt(R.id.btn_toggle_water, "setColorFilter", iconTintColor);

            int iconRes = isRunning ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play;
            views.setImageViewResource(R.id.btn_toggle_water, iconRes);
            views.setOnClickPendingIntent(R.id.btn_toggle_water, createTogglePendingIntent(context, appWidgetId));

            // Render a realistic resting liquid frame immediately when paused or newly placed
            if (!WaterSensorService.isServiceRunning()) {
                Bitmap staticWater = WaterSensorService.renderStaticWaterFrame(isDarkTheme);
                if (staticWater != null) {
                    views.setImageViewBitmap(R.id.water_canvas, staticWater);
                }
            }

            appWidgetManager.updateAppWidget(appWidgetId, views);
        } catch (Throwable ignored) {}
    }
}