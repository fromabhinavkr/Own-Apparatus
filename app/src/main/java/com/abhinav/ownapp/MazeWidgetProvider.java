package com.abhinav.ownapp;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.view.View;
import android.widget.RemoteViews;

/**
 * MazeWidgetProvider manages the interactive Maze widget on both the system launcher
 * and OWN HOME. It cleanly starts/stops MazeGameService without triggering Android 8+/12+
 * ForegroundServiceDidNotStartInTimeException crashes and preserves clickability on every update.
 */
public class MazeWidgetProvider extends AppWidgetProvider {

    // Kept identical to AndroidManifest.xml intent-filter action
    public static final String ACTION_TOGGLE_MAZE = "com.example.ownphotoonwall.TOGGLE_MAZE";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (context == null || appWidgetManager == null || appWidgetIds == null) return;
        boolean playing = MazeGameService.isServicePlaying();
        Bitmap staticPreview = playing ? null : MazeGameService.renderStaticMazeFrame(context);

        for (int id : appWidgetIds) {
            updateWidgetInstance(context, appWidgetManager, id, staticPreview, !playing);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            super.onReceive(context, intent);
        } catch (Throwable ignored) {}

        if (context == null || intent == null) return;
        String action = intent.getAction();

        // Handle Theme / Configuration Changes
        if (Intent.ACTION_CONFIGURATION_CHANGED.equals(action)) {
            try {
                AppWidgetManager awm = AppWidgetManager.getInstance(context.getApplicationContext());
                ComponentName thisWidget = new ComponentName(context.getApplicationContext(), MazeWidgetProvider.class);
                int[] allWidgetIds = awm.getAppWidgetIds(thisWidget);
                onUpdate(context, awm, allWidgetIds);
            } catch (Throwable ignored) {}
        }
        // Handle Game Start/Stop Tap safely
        else if (ACTION_TOGGLE_MAZE.equals(action)) {
            if (MazeGameService.isServicePlaying()) {
                // Turning OFF: never call startForegroundService() to stop a running service!
                MainActivity.setWidgetUserPaused(context, MazeWidgetProvider.class, true);
                try {
                    context.getApplicationContext().stopService(
                            new Intent(context.getApplicationContext(), MazeGameService.class)
                    );
                } catch (Throwable ignored) {}
            } else {
                // Turning ON: use smart startup so in-app OWN HOME widgets don't crash FGS rules
                MainActivity.setWidgetUserPaused(context, MazeWidgetProvider.class, false);
                MainActivity.startWidgetServiceSmart(context, MazeGameService.class, MazeWidgetProvider.class);
            }
        }
    }

    @Override
    public void onDisabled(Context context) {
        super.onDisabled(context);
        // Stop game service cleanly once the last Maze widget is removed
        if (context == null) return;
        try {
            context.getApplicationContext().stopService(
                    new Intent(context.getApplicationContext(), MazeGameService.class)
            );
        } catch (Throwable ignored) {}
    }

    /**
     * Builds the tap PendingIntent for a specific widget instance.
     * Shared with MazeGameService so live frame updates never wipe out tap-to-toggle clicks.
     */
    public static PendingIntent createTogglePendingIntent(Context context, int appWidgetId) {
        Context appCtx = context.getApplicationContext();
        Intent intent = new Intent(appCtx, MazeWidgetProvider.class);
        intent.setAction(ACTION_TOGGLE_MAZE);
        intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(appCtx, appWidgetId, intent, flags);
    }

    private void updateWidgetInstance(Context context, AppWidgetManager awm, int appWidgetId,
                                      Bitmap previewBitmap, boolean showIcon) {
        try {
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_maze);
            PendingIntent pi = createTogglePendingIntent(context, appWidgetId);
            views.setOnClickPendingIntent(R.id.maze_canvas, pi);
            views.setOnClickPendingIntent(R.id.maze_status_icon, pi);
            views.setViewVisibility(R.id.maze_status_icon, showIcon ? View.VISIBLE : View.GONE);
            if (previewBitmap != null && !previewBitmap.isRecycled()) {
                views.setImageViewBitmap(R.id.maze_canvas, previewBitmap);
            }
            awm.updateAppWidget(appWidgetId, views);
        } catch (Throwable ignored) {}
    }
}