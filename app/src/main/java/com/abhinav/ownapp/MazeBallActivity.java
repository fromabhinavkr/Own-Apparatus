package com.abhinav.ownapp;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressWarnings({"all", "deprecation", "SpellCheckingInspection", "FieldCanBeLocal"})
@SuppressLint("SetTextI18n")
public class MazeBallActivity extends Activity {

    // Unified Pill States
    private enum PillState {
        COLLAPSED,
        PAUSED,
        GAME_OVER
    }

    private PillState currentPillState = PillState.COLLAPSED;

    private GameView gameView;
    private GameSoundEngine soundEngine;

    // Unified Single-Pill HUD & Integrated Menu Views
    private FrameLayout hudOverlayContainer;
    private LinearLayout unifiedHudPill;
    private LinearLayout pillMenuContainer;
    private View pillBackdrop;
    private FrameLayout btnPauseToggle;
    private GameIconView pauseToggleIconView;
    private FrameLayout subtitleIconBox;
    private GameIconView subtitleIconView;

    private TextView tvLivesText, tvRingsText, tvBestText;
    private TextView tvPillMenuTitle, tvPillMenuSubtitle;
    private Button btnPillPrimary, btnPillRestart, btnPillModes, btnPillQuit;

    // Controls & Mode Selection
    private RelativeLayout controlsContainer;
    private RelativeLayout modeSelectionOverlay;

    private boolean isLeftPressed = false, isRightPressed = false;
    private int highScore = 0;
    private boolean beatHighScoreThisRun = false;

    private static final String PREFS_NAME = "MAZE_BALL_PREFS";
    private static final String HIGH_SCORE_KEY = "HIGH_SCORE";

    // Theme Variables (0 = Light Sunny, 1 = Dark Moon, 2 = AMOLED Space)
    private int themeState;
    private int brickColor, brickBorderColor, obstacleColor, ballColor;
    private int titleColor, secondaryTextColor, pauseIconColor, primaryBlue, dangerRed, goldAccent;

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_maze_ball);

        // --- True Edge-to-Edge Immersive Fullscreen (Removes Status Bar & Navigation Bar) ---
        applyImmersiveFullscreen();

        View decorView = getWindow().getDecorView();
        ViewCompat.setOnApplyWindowInsetsListener(decorView, (v, windowInsets) -> {
            Insets cutout = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout());
            View contentView = findViewById(android.R.id.content);
            if (contentView != null) {
                // Zero padding on all sides so the sky/space stretches 100% fullscreen edge-to-edge
                contentView.setPadding(0, 0, 0, 0);
            }
            // Keep only the floating top HUD pill comfortably clear of any top camera cutout
            View hudContainer = findViewById(R.id.hudOverlayContainer);
            if (hudContainer != null) {
                int safeTop = Math.max(dp(14), cutout.top + dp(8));
                hudContainer.setPadding(dp(16), safeTop, dp(16), 0);
            }
            return WindowInsetsCompat.CONSUMED;
        });
        // ------------------------------------------------------------------------------------

        SharedPreferences appPrefs = getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);

        // --- 3-STATE THEME SYNC LOGIC ---
        themeState = appPrefs.getInt("app_theme_state", -1);
        if (themeState == -1) {
            boolean oldDark = appPrefs.getBoolean(SnakeWidget.PREF_IS_DARK, true);
            themeState = oldDark ? 1 : 0;
        }

        SharedPreferences gamePrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        highScore = gamePrefs.getInt(HIGH_SCORE_KEY, 0);

        // Semantic Accent Colors
        primaryBlue = Color.parseColor("#0B57D0");
        dangerRed = Color.parseColor("#FF453A");
        goldAccent = Color.parseColor("#FFD700");

        // Local UI styling variables based on 3-state theme
        int bgColor, overlayBgColor, textColor;
        int pillBgColor, pillStrokeColor, boxBgColor, pauseBtnBgColor, dividerColor, backdropDimColor;
        int heartIconColor, ringIconColor, secondaryBtnBgColor, quitBtnBgColor, quitBtnTextColor;
        GradientDrawable menuCardBgDrawable;

        if (themeState == 0) { // Light Mode: Sunny Real-Life Environment
            bgColor = Color.parseColor("#5FA8E8");
            brickColor = Color.parseColor("#A6543D");
            brickBorderColor = Color.parseColor("#6E3222");
            ballColor = Color.parseColor("#D91E18");
            obstacleColor = Color.parseColor("#F4C430");
            textColor = Color.parseColor("#1C1C1E");

            overlayBgColor = Color.parseColor("#E6FFFFFF");
            backdropDimColor = Color.parseColor("#8C000000");
            titleColor = Color.parseColor("#1C1C1E");
            secondaryTextColor = Color.parseColor("#636366");

            menuCardBgDrawable = new GradientDrawable();
            menuCardBgDrawable.setColor(Color.parseColor("#F5F5F7"));
            menuCardBgDrawable.setCornerRadius(dp(28));
            menuCardBgDrawable.setStroke(dp(1), Color.parseColor("#D1D1D6"));

            pillBgColor = Color.parseColor("#F5F5F7");
            pillStrokeColor = Color.parseColor("#D1D1D6");
            boxBgColor = Color.parseColor("#FFFFFF");
            pauseBtnBgColor = Color.parseColor("#E5E5EA");
            pauseIconColor = Color.parseColor("#1C1C1E");
            heartIconColor = Color.parseColor("#E53935");
            ringIconColor = Color.parseColor("#D4A000");
            dividerColor = Color.parseColor("#1F000000");
            secondaryBtnBgColor = Color.parseColor("#E5E5EA");
            quitBtnBgColor = Color.parseColor("#FDECEC");
            quitBtnTextColor = Color.parseColor("#D32F2F");

        } else if (themeState == 1) { // Dark Mode: Moon Real-Life Environment
            bgColor = Color.parseColor("#0A1428");
            brickColor = Color.parseColor("#3B4558");
            brickBorderColor = Color.parseColor("#1B212E");
            ballColor = Color.parseColor("#E52521");
            obstacleColor = Color.parseColor("#FFD700");
            textColor = Color.parseColor("#F2F2F7");

            overlayBgColor = Color.parseColor("#E6000000");
            backdropDimColor = Color.parseColor("#A6000000");
            titleColor = Color.parseColor("#F2F2F7");
            secondaryTextColor = Color.parseColor("#98989F");

            menuCardBgDrawable = new GradientDrawable();
            menuCardBgDrawable.setColor(Color.parseColor("#1E2128"));
            menuCardBgDrawable.setCornerRadius(dp(28));
            menuCardBgDrawable.setStroke(dp(1), Color.parseColor("#343A46"));

            pillBgColor = Color.parseColor("#1E2128");
            pillStrokeColor = Color.parseColor("#343A46");
            boxBgColor = Color.parseColor("#2B303B");
            pauseBtnBgColor = Color.parseColor("#2E3440");
            pauseIconColor = Color.parseColor("#F2F2F7");
            heartIconColor = Color.parseColor("#FF453A");
            ringIconColor = Color.parseColor("#FFD700");
            dividerColor = Color.parseColor("#24FFFFFF");
            secondaryBtnBgColor = Color.parseColor("#2C313C");
            quitBtnBgColor = Color.parseColor("#3B2024");
            quitBtnTextColor = Color.parseColor("#FF6961");

        } else { // AMOLED Mode: Space Real-Life Environment
            bgColor = Color.parseColor("#000000");
            brickColor = Color.parseColor("#242830");
            brickBorderColor = Color.parseColor("#0C0E12");
            ballColor = Color.parseColor("#F02828");
            obstacleColor = Color.parseColor("#FFD700");
            textColor = Color.WHITE;

            overlayBgColor = Color.parseColor("#F2000000");
            backdropDimColor = Color.parseColor("#BF000000");
            titleColor = Color.WHITE;
            secondaryTextColor = Color.parseColor("#8E8E93");

            menuCardBgDrawable = new GradientDrawable();
            menuCardBgDrawable.setColor(Color.parseColor("#111113"));
            menuCardBgDrawable.setCornerRadius(dp(28));
            menuCardBgDrawable.setStroke(dp(1), Color.parseColor("#2C2C2E"));

            pillBgColor = Color.parseColor("#111113");
            pillStrokeColor = Color.parseColor("#2C2C2E");
            boxBgColor = Color.parseColor("#1C1C1F");
            pauseBtnBgColor = Color.parseColor("#242426");
            pauseIconColor = Color.WHITE;
            heartIconColor = Color.parseColor("#FF453A");
            ringIconColor = Color.parseColor("#FFD700");
            dividerColor = Color.parseColor("#26FFFFFF");
            secondaryBtnBgColor = Color.parseColor("#222225");
            quitBtnBgColor = Color.parseColor("#33171A");
            quitBtnTextColor = Color.parseColor("#FF6961");
        }

        findViewById(R.id.rootMazeBall).setBackgroundColor(bgColor);
        getWindow().getDecorView().setBackgroundColor(bgColor);

        // --- Bind Unified Single-Pill HUD & Integrated Menu Views ---
        hudOverlayContainer = findViewById(R.id.hudOverlayContainer);
        ViewCompat.requestApplyInsets(decorView);
        unifiedHudPill = findViewById(R.id.unifiedHudPill);
        pillMenuContainer = findViewById(R.id.pillMenuContainer);
        pillBackdrop = findViewById(R.id.pillBackdrop);
        controlsContainer = findViewById(R.id.controlsContainer);

        FrameLayout livesIconBox = findViewById(R.id.livesIconBox);
        tvLivesText = findViewById(R.id.tvLivesText);
        View pillDivider1 = findViewById(R.id.pillDivider1);

        FrameLayout ringsIconBox = findViewById(R.id.ringsIconBox);
        tvRingsText = findViewById(R.id.tvRingsText);
        tvBestText = findViewById(R.id.tvBestText);
        View pillDivider2 = findViewById(R.id.pillDivider2);

        btnPauseToggle = findViewById(R.id.btnPauseToggle);
        View pillHorizontalDivider = findViewById(R.id.pillHorizontalDivider);

        tvPillMenuTitle = findViewById(R.id.tvPillMenuTitle);
        subtitleIconBox = findViewById(R.id.subtitleIconBox);
        tvPillMenuSubtitle = findViewById(R.id.tvPillMenuSubtitle);
        btnPillPrimary = findViewById(R.id.btnPillPrimary);
        btnPillRestart = findViewById(R.id.btnPillRestart);
        btnPillModes = findViewById(R.id.btnPillModes);
        btnPillQuit = findViewById(R.id.btnPillQuit);

        // Apply Unified Pill Shape (26dp radius = perfect pill at 54dp collapsed height & smooth card when expanded)
        unifiedHudPill.setBackground(createRoundedRect(pillBgColor, pillStrokeColor, dp(26), dp(1)));
        pillBackdrop.setBackgroundColor(backdropDimColor);

        // Inject Crisp Vector Icons inside Mathematical Squircle Containers
        GameIconView livesIconView = new GameIconView(this);
        livesIconBox.addView(livesIconView);
        livesIconBox.setBackground(createSquircleShape(boxBgColor));
        livesIconView.setIcon(GameIconView.ICON_HEART, heartIconColor);

        GameIconView ringsIconView = new GameIconView(this);
        ringsIconBox.addView(ringsIconView);
        ringsIconBox.setBackground(createSquircleShape(boxBgColor));
        ringsIconView.setIcon(GameIconView.ICON_RING, ringIconColor);

        pauseToggleIconView = new GameIconView(this);
        btnPauseToggle.addView(pauseToggleIconView);
        btnPauseToggle.setBackground(createSquircleShape(pauseBtnBgColor));
        pauseToggleIconView.setIcon(GameIconView.ICON_PAUSE, pauseIconColor);

        subtitleIconView = new GameIconView(this);
        subtitleIconBox.addView(subtitleIconView);
        subtitleIconView.setIcon(GameIconView.ICON_STAR, themeState == 0 ? Color.parseColor("#B8860B") : goldAccent);

        // Apply Typography & Divider Colors
        tvLivesText.setTextColor(titleColor);
        tvRingsText.setTextColor(titleColor);
        tvBestText.setTextColor(secondaryTextColor);
        pillDivider1.setBackgroundColor(dividerColor);
        pillDivider2.setBackgroundColor(dividerColor);
        pillHorizontalDivider.setBackgroundColor(dividerColor);

        tvPillMenuTitle.setTextColor(titleColor);
        tvPillMenuSubtitle.setTextColor(secondaryTextColor);

        // Style Integrated Menu Buttons inside the Pill
        btnPillPrimary.setBackground(createPillShape(primaryBlue));
        btnPillPrimary.setTextColor(Color.WHITE);

        btnPillRestart.setBackground(createPillShape(secondaryBtnBgColor));
        btnPillRestart.setTextColor(textColor);

        btnPillModes.setBackground(createPillShape(secondaryBtnBgColor));
        btnPillModes.setTextColor(textColor);

        btnPillQuit.setBackground(createPillShape(quitBtnBgColor));
        btnPillQuit.setTextColor(quitBtnTextColor);

        tvBestText.setText(String.format(Locale.getDefault(), "BEST %04d", highScore));

        // --- Bind Mode Selection Overlay ---
        modeSelectionOverlay = findViewById(R.id.modeSelectionOverlay);
        LinearLayout modeSelectionCard = findViewById(R.id.modeSelectionCard);
        TextView tvModeTitle = findViewById(R.id.tvModeTitle);
        Button btnModeLandscape = findViewById(R.id.btnModeLandscape);
        Button btnModePortrait = findViewById(R.id.btnModePortrait);

        modeSelectionOverlay.setBackgroundColor(overlayBgColor);
        modeSelectionCard.setBackground(menuCardBgDrawable);
        tvModeTitle.setTextColor(titleColor);

        btnModeLandscape.setBackground(createPillShape(primaryBlue));
        btnModeLandscape.setTextColor(Color.WHITE);

        btnModePortrait.setBackground(createPillShape(secondaryBtnBgColor));
        btnModePortrait.setTextColor(textColor);

        // --- Floating Controls (Vector Icons instead of Unicode Symbols) ---
        FrameLayout btnLeft = findViewById(R.id.btnLeft);
        FrameLayout btnRight = findViewById(R.id.btnRight);
        FrameLayout btnJump = findViewById(R.id.btnJump);

        setupModernFAB(btnLeft, GameIconView.ICON_ARROW_LEFT, themeState != 0);
        setupModernFAB(btnRight, GameIconView.ICON_ARROW_RIGHT, themeState != 0);
        setupModernFAB(btnJump, GameIconView.ICON_ARROW_UP, themeState != 0);

        soundEngine = new GameSoundEngine();

        FrameLayout container = findViewById(R.id.gameCanvasContainer);
        gameView = new GameView(this);
        container.addView(gameView);

        // Touch Listeners (handle ACTION_CANCEL so controls never stick)
        btnLeft.setOnTouchListener((v, event) -> {
            if (currentPillState != PillState.COLLAPSED) return true;
            if (event.getAction() == MotionEvent.ACTION_DOWN) isLeftPressed = true;
            else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) isLeftPressed = false;
            return true;
        });

        btnRight.setOnTouchListener((v, event) -> {
            if (currentPillState != PillState.COLLAPSED) return true;
            if (event.getAction() == MotionEvent.ACTION_DOWN) isRightPressed = true;
            else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) isRightPressed = false;
            return true;
        });

        btnJump.setOnTouchListener((v, event) -> {
            if (currentPillState != PillState.COLLAPSED) return true;
            if (event.getAction() == MotionEvent.ACTION_DOWN) gameView.triggerJump();
            return true;
        });

        // --- Unified Pill Interactive Listeners ---
        btnPauseToggle.setOnClickListener(v -> {
            if (modeSelectionOverlay.getVisibility() == View.VISIBLE) return;

            if (currentPillState == PillState.COLLAPSED) {
                openPauseMenu();
            } else if (currentPillState == PillState.PAUSED) {
                resumeFromPauseMenu();
            } else if (currentPillState == PillState.GAME_OVER) {
                restartFromPillMenu();
            }
        });

        // Tapping outside the expanded pill resumes when paused
        pillBackdrop.setOnClickListener(v -> {
            if (currentPillState == PillState.PAUSED) {
                resumeFromPauseMenu();
            }
        });

        // Primary Action inside Expanded Pill (Resume when Paused / Play Again when Game Over)
        btnPillPrimary.setOnClickListener(v -> {
            if (currentPillState == PillState.PAUSED) {
                resumeFromPauseMenu();
            } else if (currentPillState == PillState.GAME_OVER) {
                restartFromPillMenu();
            }
        });

        // Restart Action inside Expanded Pill (Pause Menu)
        btnPillRestart.setOnClickListener(v -> restartFromPillMenu());

        // Switch Mode Action inside Expanded Pill (both Pause & Game Over)
        btnPillModes.setOnClickListener(v -> returnToModeSelection());

        // Quit Action inside Expanded Pill (both Pause & Game Over)
        btnPillQuit.setOnClickListener(v -> finish());

        // Mode Selection Buttons
        btnModeLandscape.setOnClickListener(v -> setOrientationAndStart(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, false));
        btnModePortrait.setOnClickListener(v -> setOrientationAndStart(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, true));
    }

    // ========================================================
    // UNIFIED SINGLE-PILL MORPHING & MENU TRANSITION ENGINE
    // ========================================================

    /**
     * Smoothly morphs the single HUD pill into the requested state (COLLAPSED, PAUSED, or GAME_OVER).
     */
    private void setPillState(PillState targetState, int finalScore) {
        if (currentPillState == targetState) return;
        currentPillState = targetState;

        // Release any active control inputs immediately on state transition
        isLeftPressed = false;
        isRightPressed = false;

        // Configure sleek Dynamic Island-style morph transition
        TransitionSet transition = new TransitionSet();
        transition.setOrdering(TransitionSet.ORDERING_TOGETHER);
        transition.addTransition(new ChangeBounds().setDuration(260));
        transition.addTransition(new Fade(Fade.IN).setDuration(200).setStartDelay(60));
        transition.addTransition(new Fade(Fade.OUT).setDuration(120));
        transition.setInterpolator(new DecelerateInterpolator(1.6f));

        TransitionManager.beginDelayedTransition(hudOverlayContainer, transition);

        ViewGroup.LayoutParams pillParams = unifiedHudPill.getLayoutParams();

        if (targetState == PillState.COLLAPSED) {
            // Collapse back into sleek floating single pill
            pillParams.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            unifiedHudPill.setLayoutParams(pillParams);
            pillMenuContainer.setVisibility(View.GONE);
            pauseToggleIconView.setIcon(GameIconView.ICON_PAUSE, pauseIconColor);

            // Fade out backdrop & restore controls
            pillBackdrop.animate().alpha(0f).setDuration(200).withEndAction(() -> {
                if (currentPillState == PillState.COLLAPSED) {
                    pillBackdrop.setVisibility(View.GONE);
                }
            }).start();
            controlsContainer.animate().alpha(1f).setDuration(200).start();

        } else if (targetState == PillState.PAUSED) {
            // Expand single pill into integrated Pause Menu
            pillParams.width = dp(296);
            unifiedHudPill.setLayoutParams(pillParams);
            pillMenuContainer.setVisibility(View.VISIBLE);
            pauseToggleIconView.setIcon(GameIconView.ICON_PLAY, pauseIconColor);

            tvPillMenuTitle.setText("PAUSED");
            tvPillMenuTitle.setTextColor(titleColor);
            subtitleIconBox.setVisibility(View.GONE);
            tvPillMenuSubtitle.setText(gameView.isPortraitMode() ? "Tower Climber" : "Classic Runner");
            tvPillMenuSubtitle.setTextColor(secondaryTextColor);

            btnPillPrimary.setText("Resume");
            btnPillRestart.setVisibility(View.VISIBLE);

            // Fade in backdrop & dim bottom controls
            pillBackdrop.setVisibility(View.VISIBLE);
            pillBackdrop.setAlpha(0f);
            pillBackdrop.animate().alpha(1f).setDuration(220).start();
            controlsContainer.animate().alpha(0.25f).setDuration(200).start();

        } else if (targetState == PillState.GAME_OVER) {
            // Expand single pill into integrated Game Over Menu
            pillParams.width = dp(296);
            unifiedHudPill.setLayoutParams(pillParams);
            pillMenuContainer.setVisibility(View.VISIBLE);
            pauseToggleIconView.setIcon(GameIconView.ICON_GAMEOVER, dangerRed);

            tvPillMenuTitle.setText("GAME OVER");
            tvPillMenuTitle.setTextColor(dangerRed);

            if (beatHighScoreThisRun && finalScore > 0) {
                int bestColor = themeState == 0 ? Color.parseColor("#B8860B") : goldAccent;
                subtitleIconBox.setVisibility(View.VISIBLE);
                subtitleIconView.setIcon(GameIconView.ICON_STAR, bestColor);
                tvPillMenuSubtitle.setText(String.format(Locale.getDefault(), "NEW BEST  |  Score: %d", finalScore));
                tvPillMenuSubtitle.setTextColor(bestColor);
            } else {
                subtitleIconBox.setVisibility(View.GONE);
                tvPillMenuSubtitle.setText(String.format(Locale.getDefault(), "Score: %d  |  Best: %d", finalScore, highScore));
                tvPillMenuSubtitle.setTextColor(secondaryTextColor);
            }

            btnPillPrimary.setText("Play Again");
            btnPillRestart.setVisibility(View.GONE);

            // Fade in backdrop & dim bottom controls
            pillBackdrop.setVisibility(View.VISIBLE);
            pillBackdrop.setAlpha(0f);
            pillBackdrop.animate().alpha(1f).setDuration(240).start();
            controlsContainer.animate().alpha(0.25f).setDuration(200).start();
        }
    }

    private void openPauseMenu() {
        gameView.pause();
        setPillState(PillState.PAUSED, 0);
    }

    private void resumeFromPauseMenu() {
        setPillState(PillState.COLLAPSED, 0);
        gameView.resume();
    }

    private void restartFromPillMenu() {
        beatHighScoreThisRun = false;
        setPillState(PillState.COLLAPSED, 0);
        gameView.restartGame();
    }

    private void returnToModeSelection() {
        gameView.pause();
        setPillState(PillState.COLLAPSED, 0);

        // Smoothly present mode selection card again
        View card = findViewById(R.id.modeSelectionCard);
        modeSelectionOverlay.setVisibility(View.VISIBLE);
        modeSelectionOverlay.setEnabled(true);
        modeSelectionOverlay.setAlpha(0f);
        if (card != null) {
            card.setAlpha(0f);
            card.setScaleX(0.92f);
            card.setScaleY(0.92f);
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240).start();
        }
        modeSelectionOverlay.animate().alpha(1f).setDuration(240).start();
    }

    // --- CINEMATIC SMOOTH TRANSITION ENGINE ---
    @SuppressLint("SourceLockedOrientationActivity")
    private void setOrientationAndStart(int orientation, boolean isPortrait) {
        setRequestedOrientation(orientation);
        applyImmersiveFullscreen();
        beatHighScoreThisRun = false;

        // Prevent double taps during transition
        modeSelectionOverlay.setEnabled(false);

        // Ensure pill starts cleanly collapsed
        if (currentPillState != PillState.COLLAPSED) {
            setPillState(PillState.COLLAPSED, 0);
        }

        // Smoothly fade out the menu card instantly
        View card = findViewById(R.id.modeSelectionCard);
        if (card != null) {
            card.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(250).start();
        }

        // Wait 400ms for Android system to physically rotate the screen bounds
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            applyImmersiveFullscreen();
            gameView.setMode(isPortrait);

            // Post ensuring the new layout bounds are perfectly measured before calculating camera
            gameView.post(() -> {
                gameView.prepareGame(); // Generates level and locks camera instantly without running physics

                // Crossfade the dark background overlay out to reveal the generated maze
                modeSelectionOverlay.animate()
                        .alpha(0f)
                        .setDuration(400)
                        .withEndAction(() -> {
                            modeSelectionOverlay.setVisibility(View.GONE);
                            modeSelectionOverlay.setAlpha(1f);
                            modeSelectionOverlay.setEnabled(true);
                            if (card != null) {
                                card.setAlpha(1f);
                                card.setScaleX(1f);
                                card.setScaleY(1f);
                            }
                            gameView.startGame(); // Start ball movement
                        }).start();
            });
        }, 400);
    }

    /**
     * Hides the Android status bar and navigation bar completely and extends rendering
     * into display cutout areas for true edge-to-edge fullscreen gameplay.
     */
    private void applyImmersiveFullscreen() {
        Window window = getWindow();
        if (window == null) return;

        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(lp);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            View decorView = window.getDecorView();
            decorView.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
            );
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyImmersiveFullscreen();
        }
    }

    // --- UI SHAPE & DENSITY HELPERS ---
    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable createPillShape(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setCornerRadius(1000f);
        shape.setColor(color);
        return shape;
    }

    private Drawable createSquircleShape(int color) {
        return new SquircleDrawable(color);
    }

    private GradientDrawable createRoundedRect(int fillColor, int strokeColor, float cornerRadiusPx, int strokeWidthPx) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setColor(fillColor);
        shape.setCornerRadius(cornerRadiusPx);
        shape.setStroke(strokeWidthPx, strokeColor);
        return shape;
    }

    private void setupModernFAB(FrameLayout btn, int vectorIconType, boolean isDarkTheme) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(isDarkTheme ? Color.parseColor("#4DFFFFFF") : Color.parseColor("#73000000"));
        btn.setBackground(shape);

        GameIconView arrowIcon = new GameIconView(this);
        arrowIcon.setIcon(vectorIconType, Color.parseColor("#F2F2F7"));
        btn.addView(arrowIcon, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
    }

    private void saveHighScore(int newScore) {
        if (newScore > highScore) {
            highScore = newScore;
            beatHighScoreThisRun = true;
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putInt(HIGH_SCORE_KEY, highScore).apply();
            new Handler(Looper.getMainLooper()).post(() ->
                    tvBestText.setText(String.format(Locale.getDefault(), "BEST %04d", highScore))
            );
        }
    }

    private void triggerDeathVibration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager vibratorManager = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                if (vibratorManager != null) {
                    Vibrator vibrator = vibratorManager.getDefaultVibrator();
                    vibrator.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE));
                }
            } else {
                Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE));
                    } else {
                        vibrator.vibrate(150);
                    }
                }
            }
        } catch (Exception e) {
            Log.w("MazeBallActivity", "Vibration unavailable", e);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyImmersiveFullscreen();
        if (modeSelectionOverlay.getVisibility() == View.GONE && currentPillState == PillState.COLLAPSED) {
            gameView.resume();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Automatically pause cleanly into the pill if user leaves mid-game
        if (modeSelectionOverlay.getVisibility() == View.GONE && currentPillState == PillState.COLLAPSED) {
            openPauseMenu();
        } else {
            gameView.pause();
        }
    }

    @Override
    public void onBackPressed() {
        if (modeSelectionOverlay.getVisibility() == View.VISIBLE) {
            finish();
        } else if (currentPillState == PillState.COLLAPSED) {
            openPauseMenu();
        } else if (currentPillState == PillState.PAUSED) {
            resumeFromPauseMenu();
        } else {
            finish();
        }
    }

    // --- FIX: Smooth Exit to prevent Gallery layout glitch ---
    @Override
    public void finish() {
        // Reset orientation to portrait so the underlying Gallery doesn't get stretched/glitched
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        super.finish();
        // Use a fade transition to seamlessly mask the system rotation step
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (soundEngine != null) {
            soundEngine.release();
        }
    }

    // =====================================================
    // PROCEDURAL GAME SOUND EFFECTS ENGINE (Zero Audio Assets)
    // =====================================================
    public static class GameSoundEngine {
        private static final int SAMPLE_RATE = 22050;
        private final ExecutorService audioExecutor = Executors.newFixedThreadPool(4);
        private volatile boolean released = false;

        private final short[] pcmRing;
        private final short[] pcmJump;
        private final short[] pcmSpaceJump;
        private final short[] pcmBounce;
        private final short[] pcmSpike;
        private final short[] pcmVirus;
        private final short[] pcmFall;
        private final short[] pcmGameOver;

        public GameSoundEngine() {
            pcmRing = synthRingChime();
            pcmJump = synthJump(false);
            pcmSpaceJump = synthJump(true);
            pcmBounce = synthBounce();
            pcmSpike = synthSpikeHit();
            pcmVirus = synthVirusHit();
            pcmFall = synthFall();
            pcmGameOver = synthGameOver();
        }

        public void playRing() { playBuffer(pcmRing, 0.72f); }
        public void playJump(boolean isSpace) { playBuffer(isSpace ? pcmSpaceJump : pcmJump, 0.55f); }
        public void playBounce(float intensity) {
            float vol = Math.max(0.14f, Math.min(0.65f, intensity));
            playBuffer(pcmBounce, vol);
        }
        public void playSpikeHit() { playBuffer(pcmSpike, 0.85f); }
        public void playVirusHit() { playBuffer(pcmVirus, 0.85f); }
        public void playFall() { playBuffer(pcmFall, 0.72f); }
        public void playGameOver() { playBuffer(pcmGameOver, 0.80f); }

        private void playBuffer(final short[] samples, final float volume) {
            if (released || samples == null || samples.length == 0) return;
            try {
                audioExecutor.execute(() -> {
                    if (released) return;
                    AudioTrack track = null;
                    try {
                        int byteLength = samples.length * 2;
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            AudioAttributes attrs = new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_GAME)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build();
                            AudioFormat format = new AudioFormat.Builder()
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(SAMPLE_RATE)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                    .build();
                            track = new AudioTrack.Builder()
                                    .setAudioAttributes(attrs)
                                    .setAudioFormat(format)
                                    .setBufferSizeInBytes(byteLength)
                                    .setTransferMode(AudioTrack.MODE_STATIC)
                                    .build();
                        } else {
                            track = new AudioTrack(
                                    AudioManager.STREAM_MUSIC,
                                    SAMPLE_RATE,
                                    AudioFormat.CHANNEL_OUT_MONO,
                                    AudioFormat.ENCODING_PCM_16BIT,
                                    byteLength,
                                    AudioTrack.MODE_STATIC
                            );
                        }

                        if (track.getState() != AudioTrack.STATE_INITIALIZED) return;
                        track.write(samples, 0, samples.length);
                        track.setVolume(volume);
                        track.play();

                        long durationMs = (long) ((samples.length * 1000L) / SAMPLE_RATE) + 35L;
                        Thread.sleep(durationMs);
                    } catch (Throwable ignored) {
                    } finally {
                        if (track != null) {
                            try { track.stop(); } catch (Throwable ignored) {}
                            try { track.release(); } catch (Throwable ignored) {}
                        }
                    }
                });
            } catch (Throwable ignored) {
            }
        }

        // Bright shimmering golden ring chime (two-tone bell arpeggio)
        private short[] synthRingChime() {
            int count = (int) (SAMPLE_RATE * 0.24f);
            short[] out = new short[count];
            for (int i = 0; i < count; i++) {
                double t = i / (double) SAMPLE_RATE;
                double env = Math.exp(-t * 14.0);
                double f1 = (t < 0.065) ? 1318.5 : 1975.5; // E6 -> B6
                double wave = Math.sin(2.0 * Math.PI * f1 * t) * 0.65
                        + Math.sin(2.0 * Math.PI * (f1 * 2.0) * t) * 0.25
                        + Math.sin(2.0 * Math.PI * (f1 * 3.0) * t) * 0.10;
                double attack = Math.min(1.0, i / 90.0);
                out[i] = clampSample(wave * env * attack * 0.85);
            }
            return out;
        }

        // Tactile upward pitch-swept launch jump
        private short[] synthJump(boolean isSpace) {
            int count = (int) (SAMPLE_RATE * (isSpace ? 0.18f : 0.13f));
            short[] out = new short[count];
            double phase = 0.0;
            for (int i = 0; i < count; i++) {
                double t = i / (double) SAMPLE_RATE;
                double frac = i / (double) count;
                double freq = isSpace ? (160.0 + frac * 240.0) : (210.0 + frac * 340.0);
                phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;
                double env = Math.sin(Math.PI * frac) * Math.exp(-t * 7.5);
                double wave = Math.sin(phase) * 0.78 + Math.sin(phase * 2.0) * 0.16;
                out[i] = clampSample(wave * env * 0.82);
            }
            return out;
        }

        // Realistic rubber-on-masonry impact thud
        private short[] synthBounce() {
            int count = (int) (SAMPLE_RATE * 0.075f);
            short[] out = new short[count];
            double phase = 0.0;
            Random r = new Random(101);
            for (int i = 0; i < count; i++) {
                double t = i / (double) SAMPLE_RATE;
                double freq = 135.0 * Math.exp(-t * 28.0) + 48.0;
                phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;
                double env = Math.exp(-t * 42.0);
                double noise = (r.nextDouble() * 2.0 - 1.0) * Math.exp(-t * 90.0) * 0.22;
                double wave = Math.sin(phase) * 0.85 + noise;
                out[i] = clampSample(wave * env * 0.90);
            }
            return out;
        }

        // Sharp metallic spike clink + rubber puncture pop
        private short[] synthSpikeHit() {
            int count = (int) (SAMPLE_RATE * 0.26f);
            short[] out = new short[count];
            double phase = 0.0;
            Random r = new Random(202);
            for (int i = 0; i < count; i++) {
                double t = i / (double) SAMPLE_RATE;
                double popFreq = 520.0 * Math.exp(-t * 16.0) + 75.0;
                phase += (2.0 * Math.PI * popFreq) / SAMPLE_RATE;
                double pop = Math.sin(phase) * Math.exp(-t * 15.0) * 0.65;
                double metal = (Math.sin(2.0 * Math.PI * 2480.0 * t)
                        + 0.6 * Math.sin(2.0 * Math.PI * 3710.0 * t)) * Math.exp(-t * 26.0) * 0.35;
                double burst = (r.nextDouble() * 2.0 - 1.0) * Math.exp(-t * 38.0) * 0.45;
                out[i] = clampSample((pop + metal + burst) * 0.92);
            }
            return out;
        }

        // Spinning virus (flyspike) electric metallic buzz-zap collision
        private short[] synthVirusHit() {
            int count = (int) (SAMPLE_RATE * 0.30f);
            short[] out = new short[count];
            double phase = 0.0;
            Random r = new Random(303);
            for (int i = 0; i < count; i++) {
                double t = i / (double) SAMPLE_RATE;
                double lfo = Math.sin(2.0 * Math.PI * 38.0 * t);
                double freq = (320.0 * Math.exp(-t * 4.5) + 95.0) + lfo * 65.0;
                phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;
                // Harsh metallic sawtooth + FM ring modulation
                double saw = 2.0 * ((phase / (2.0 * Math.PI)) - Math.floor(0.5 + phase / (2.0 * Math.PI)));
                double zap = Math.sin(phase * 1.5 + Math.sin(2.0 * Math.PI * 190.0 * t) * 2.5);
                double staticNoise = (r.nextDouble() * 2.0 - 1.0) * Math.exp(-t * 18.0) * 0.25;
                double env = Math.exp(-t * 9.5);
                out[i] = clampSample((saw * 0.42 + zap * 0.45 + staticNoise) * env * 0.90);
            }
            return out;
        }

        // Smooth descending pit fall whistle
        private short[] synthFall() {
            int count = (int) (SAMPLE_RATE * 0.32f);
            short[] out = new short[count];
            double phase = 0.0;
            for (int i = 0; i < count; i++) {
                double t = i / (double) SAMPLE_RATE;
                double frac = i / (double) count;
                double freq = 640.0 * Math.pow(0.22, frac);
                phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;
                double env = Math.sin(Math.PI * frac);
                out[i] = clampSample(Math.sin(phase) * env * 0.72);
            }
            return out;
        }

        // Resonant 3-note descending Game Over chord
        private short[] synthGameOver() {
            int count = (int) (SAMPLE_RATE * 0.62f);
            short[] out = new short[count];
            double[] notes = new double[]{392.0, 349.23, 261.63}; // G4 -> F4 -> C4
            double noteDur = 0.19;
            for (int i = 0; i < count; i++) {
                double t = i / (double) SAMPLE_RATE;
                int idx = Math.min(2, (int) (t / noteDur));
                double localT = t - idx * noteDur;
                double f = notes[idx];
                double env = Math.exp(-localT * (idx == 2 ? 4.8 : 9.0)) * Math.min(1.0, localT / 0.008);
                double wave = Math.sin(2.0 * Math.PI * f * t) * 0.65
                        + Math.sin(2.0 * Math.PI * (f * 0.5) * t) * 0.25
                        + Math.sin(2.0 * Math.PI * (f * 2.0) * t) * 0.10;
                out[i] = clampSample(wave * env * 0.85);
            }
            return out;
        }

        private short clampSample(double v) {
            double clamped = Math.max(-1.0, Math.min(1.0, v));
            return (short) (clamped * 32767.0);
        }

        public void release() {
            released = true;
            audioExecutor.shutdownNow();
        }
    }

    // =====================================================
    // MATHEMATICAL SQUIRCLE DRAWABLE (Continuous Superellipse)
    // =====================================================
    public static class SquircleDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private static final float SQUIRCLE_K = 0.88f; // Continuous superellipse control ratio (~n=3.7)

        public SquircleDrawable(int color) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
        }

        @Override
        protected void onBoundsChange(@NonNull Rect bounds) {
            super.onBoundsChange(bounds);
            rebuildSquirclePath(bounds);
        }

        private void rebuildSquirclePath(Rect b) {
            path.reset();
            float left = b.left;
            float top = b.top;
            float right = b.right;
            float bottom = b.bottom;
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float rx = b.width() / 2f;
            float ry = b.height() / 2f;

            path.moveTo(cx, top);
            path.cubicTo(cx + rx * SQUIRCLE_K, top, right, cy - ry * SQUIRCLE_K, right, cy);
            path.cubicTo(right, cy + ry * SQUIRCLE_K, cx + rx * SQUIRCLE_K, bottom, cx, bottom);
            path.cubicTo(cx - rx * SQUIRCLE_K, bottom, left, cy + ry * SQUIRCLE_K, left, cy);
            path.cubicTo(left, cy - ry * SQUIRCLE_K, cx - rx * SQUIRCLE_K, top, cx, top);
            path.close();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            canvas.drawPath(path, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    // =====================================================
    // MATHEMATICAL VECTOR ICON ENGINE (Density-Scaled)
    // =====================================================
    public static class GameIconView extends View {
        public static final int ICON_HEART = 0;
        public static final int ICON_RING = 1;
        public static final int ICON_PAUSE = 2;
        public static final int ICON_PLAY = 3;
        public static final int ICON_GAMEOVER = 4;
        public static final int ICON_STAR = 5;
        public static final int ICON_ARROW_LEFT = 6;
        public static final int ICON_ARROW_RIGHT = 7;
        public static final int ICON_ARROW_UP = 8;

        private int iconType = ICON_HEART;
        private Paint paint;
        private final Path iconPath = new Path();
        private final RectF iconRect = new RectF();

        public GameIconView(Context context) {
            super(context);
            init();
        }

        private void init() {
            paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        public void setIcon(int type, int color) {
            this.iconType = type;
            paint.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float d = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;

            if (iconType == ICON_HEART) {
                paint.setStyle(Paint.Style.FILL);
                iconPath.reset();
                iconPath.moveTo(cx, cy + 5.5f * d);
                iconPath.cubicTo(cx - 10.5f * d, cy - 1.2f * d, cx - 5.5f * d, cy - 8.2f * d, cx, cy - 2.6f * d);
                iconPath.cubicTo(cx + 5.5f * d, cy - 8.2f * d, cx + 10.5f * d, cy - 1.2f * d, cx, cy + 5.5f * d);
                canvas.drawPath(iconPath, paint);

            } else if (iconType == ICON_RING) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.4f * d);
                canvas.drawCircle(cx, cy, 5.2f * d, paint);

            } else if (iconType == ICON_PAUSE) {
                paint.setStyle(Paint.Style.FILL);
                float barW = 2.8f * d;
                float barH = 10.5f * d;
                float gap = 2.6f * d;
                float radius = 1.4f * d;

                iconRect.set(cx - gap / 2f - barW, cy - barH / 2f, cx - gap / 2f, cy + barH / 2f);
                canvas.drawRoundRect(iconRect, radius, radius, paint);

                iconRect.set(cx + gap / 2f, cy - barH / 2f, cx + gap / 2f + barW, cy + barH / 2f);
                canvas.drawRoundRect(iconRect, radius, radius, paint);

            } else if (iconType == ICON_PLAY) {
                paint.setStyle(Paint.Style.FILL);
                iconPath.reset();
                float offsetX = 1.0f * d;
                iconPath.moveTo(cx - 4.0f * d + offsetX, cy - 5.5f * d);
                iconPath.lineTo(cx + 5.2f * d + offsetX, cy);
                iconPath.lineTo(cx - 4.0f * d + offsetX, cy + 5.5f * d);
                iconPath.close();
                canvas.drawPath(iconPath, paint);

            } else if (iconType == ICON_GAMEOVER) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.4f * d);
                float half = 4.2f * d;
                canvas.drawLine(cx - half, cy - half, cx + half, cy + half, paint);
                canvas.drawLine(cx + half, cy - half, cx - half, cy + half, paint);

            } else if (iconType == ICON_STAR) {
                paint.setStyle(Paint.Style.FILL);
                iconPath.reset();
                float outerR = 5.8f * d;
                float innerR = 2.5f * d;
                for (int i = 0; i < 10; i++) {
                    double angle = Math.toRadians(-90 + i * 36);
                    float r = (i % 2 == 0) ? outerR : innerR;
                    float px = cx + (float) (Math.cos(angle) * r);
                    float py = cy + (float) (Math.sin(angle) * r);
                    if (i == 0) iconPath.moveTo(px, py);
                    else iconPath.lineTo(px, py);
                }
                iconPath.close();
                canvas.drawPath(iconPath, paint);

            } else if (iconType == ICON_ARROW_LEFT) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3.6f * d);
                iconPath.reset();
                iconPath.moveTo(cx + 4.5f * d, cy - 9.5f * d);
                iconPath.lineTo(cx - 5.5f * d, cy);
                iconPath.lineTo(cx + 4.5f * d, cy + 9.5f * d);
                canvas.drawPath(iconPath, paint);

            } else if (iconType == ICON_ARROW_RIGHT) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3.6f * d);
                iconPath.reset();
                iconPath.moveTo(cx - 4.5f * d, cy - 9.5f * d);
                iconPath.lineTo(cx + 5.5f * d, cy);
                iconPath.lineTo(cx - 4.5f * d, cy + 9.5f * d);
                canvas.drawPath(iconPath, paint);

            } else if (iconType == ICON_ARROW_UP) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3.8f * d);
                iconPath.reset();
                iconPath.moveTo(cx - 10.0f * d, cy + 4.5f * d);
                iconPath.lineTo(cx, cy - 5.5f * d);
                iconPath.lineTo(cx + 10.0f * d, cy + 4.5f * d);
                canvas.drawPath(iconPath, paint);
            }
        }
    }

    // =========================================================================
    // ZERO-ALLOCATION REALISTIC PHYSICS & PHOTOREALISTIC PROCEDURAL GAME ENGINE
    // =========================================================================
    private class GameView extends View {
        private Thread gameThread;
        private boolean isPlaying = false;
        private boolean isGameOver = false;
        private boolean isPortraitMode = false;

        private final Object stateLock = new Object();

        // Reusable Paint & Geometry Buffers (Zero-Allocation per frame)
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint brickTilePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint ballSpherePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ballSpecularPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ballShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cloudPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint ringGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint flyCorePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Path spikePath = new Path();
        private final Path spikeRightFacetPath = new Path();
        private final Path spikeTipPath = new Path();
        private final Path flyspikePath = new Path();
        private final Path ballClipPath = new Path();
        private final Path mountainPath = new Path();
        private final RectF tempRect = new RectF();
        private final Matrix reusableMatrix = new Matrix();

        // Pre-baked Procedural High-Detail Bitmaps & Cached Shaders
        private Bitmap brickTileBitmap;
        private Bitmap moonBitmap;
        private Bitmap planetBitmap;
        private Bitmap marsPlanetBitmap;
        private Bitmap iceMoonBitmap;
        private Bitmap galaxyBitmap1;
        private Bitmap galaxyBitmap2;
        private Bitmap[] cloudBitmaps;
        private int cachedBgW = -1, cachedBgH = -1;
        private Shader skyShader;
        private Shader sunHaloShader;
        private Shader moonHaloShader;
        private Shader nebulaShader1, nebulaShader2, nebulaShader3;
        private Shader blockDropShadowShader;

        // Physics Constants (Realistic tactile feel)
        private static final float GRAVITY = 1.1f;
        private static final float JUMP_FORCE = -23f;
        private static final float MOVE_SPEED = 1.3f;
        private static final float MAX_SPEED = 11f;
        private static final float FRICTION = 0.88f;
        private static final float AIR_DRAG = 0.985f;
        private static final float BOUNCE_FACTOR = 0.38f;
        private static final float BALL_RADIUS = 32f;
        private static final int BLOCK_SIZE = 100;

        // Space Mode Vacuum Physics (Low-gravity floaty hang-time with matching jump apex & near-zero friction)
        private static final float SPACE_GRAVITY = 0.58f;
        private static final float SPACE_JUMP_FORCE = -16.8f;
        private static final float SPACE_MOVE_SPEED = 0.68f;
        private static final float SPACE_FRICTION = 0.992f;
        private static final float SPACE_AIR_DRAG = 1.0f;
        private static final float SPACE_BOUNCE_FACTOR = 0.45f;

        // Death Cause Constants for Distinct Sound Effects
        private static final int DEATH_SPIKE = 0;
        private static final int DEATH_VIRUS = 1;
        private static final int DEATH_FALL = 2;

        // Ball Position, Velocity, True Rolling Rotation & Elastic Squash-Stretch
        private float ballX = 200, ballY = 200, ballVX = 0, ballVY = 0;
        private float ballAngle = 0f;         // Radians: true rolling rotation
        private float ballAngularVel = 0f;    // Radians/frame
        private float ballScaleX = 1f;        // Elastic squash & stretch X
        private float ballScaleY = 1f;        // Elastic squash & stretch Y
        private boolean onGround = false;
        private int jumpCount = 0;
        private int maxJumps = 2;
        private float cameraX = 0, cameraY = 0;
        private int score = 0;
        private int lives = 3;

        private float lastSafeX = 200, lastSafeY = 200;
        private long immunityEndTime = 0;
        private long pausedImmunityRemaining = 0;

        private float furthestGeneratedX = 0;
        private float furthestGeneratedY = 0;
        private float wallGeneratedY = 0;
        private int nextPlatformType = 0;
        private boolean justHadGap = false;

        private final Random random = new Random();

        private final List<RectF> blocks = new ArrayList<>();
        private final List<RectF> spikes = new ArrayList<>();
        private final List<Ring> rings = new ArrayList<>();
        private final List<Flyspike> flyspikes = new ArrayList<>();

        // Environmental Parallax Entities
        private final List<Star> stars = new ArrayList<>();
        private final List<Cloud> clouds = new ArrayList<>();
        private final Particle[] particles = new Particle[72];

        // Space Shooting Star State
        private boolean meteorActive = false;
        private float meteorX, meteorY, meteorVX, meteorVY, meteorLife;
        private long nextMeteorTime = 0;

        private class Ring {
            float x, y;
            boolean collected = false;
            float animTime = 0;

            Ring(float x, float y) {
                this.x = x;
                this.y = y;
            }
        }

        private class Flyspike {
            float x, y, radius;
            float rotation = 0;

            Flyspike(float x, float y, float radius) {
                this.x = x;
                this.y = y;
                this.radius = radius;
            }
        }

        private class Star {
            float x, y, radius, parallaxSpeed;
            int baseAlpha;
            int color;
            float twinkleSpeed;
            float twinkleRange;
            float phase;
            boolean hasCrossGlint;

            Star(boolean isSpaceMode) {
                x = random.nextFloat() * 2400f;
                y = random.nextFloat() * 2400f;
                float depth = random.nextFloat();
                radius = isSpaceMode ? (0.9f + depth * 2.6f) : (0.8f + depth * 1.8f);
                parallaxSpeed = 0.015f + depth * 0.09f;
                baseAlpha = isSpaceMode ? (115 + random.nextInt(110)) : (70 + random.nextInt(95));
                twinkleSpeed = 1.2f + random.nextFloat() * 3.8f;
                twinkleRange = 35f + random.nextFloat() * 65f;
                phase = random.nextFloat() * (float) (Math.PI * 2);
                hasCrossGlint = isSpaceMode && depth > 0.90f;

                // Realistic astronomical star color temperatures
                int cPick = random.nextInt(10);
                if (cPick < 3) color = Color.parseColor("#CFE4FF");      // Blue-white (B/A)
                else if (cPick < 7) color = Color.WHITE;                 // Pure white (F)
                else if (cPick < 9) color = Color.parseColor("#FFF4D4"); // Warm solar (G)
                else color = Color.parseColor("#FFD2A1");                // Amber giant (K)
            }
        }

        private class Cloud {
            float x, y, scale, parallaxSpeed, driftSpeed;
            int alpha;
            int variant;
            boolean flipX;

            Cloud(int mode, int index) {
                x = (index * 310f) + random.nextFloat() * 240f;
                y = 25f + random.nextFloat() * 440f;
                float depth = random.nextFloat();
                scale = (mode == 2) ? (1.15f + depth * 1.45f) : (0.95f + depth * 1.25f);
                parallaxSpeed = 0.025f + (depth * 0.065f);
                driftSpeed = (mode == 2) ? (0.06f + random.nextFloat() * 0.08f) : (0.14f + random.nextFloat() * 0.24f);
                variant = index % 4;
                flipX = random.nextBoolean();

                if (mode == 0) {
                    // Sunny realistic daytime cumulus & stratocumulus opacity
                    alpha = 185 + random.nextInt(70);
                } else if (mode == 1) {
                    // Moonlit translucent night clouds
                    alpha = 130 + random.nextInt(80);
                } else {
                    // Ethereal deep-space cosmic nebula clouds on pure AMOLED black
                    alpha = 115 + random.nextInt(85);
                }
            }
        }

        private class Particle {
            boolean active = false;
            float x, y, vx, vy, radius, life, maxLife;
            int color;
            boolean affectedByGravity = true;
        }

        public GameView(Context context) {
            super(context);
            for (int i = 0; i < particles.length; i++) {
                particles[i] = new Particle();
            }
            initProceduralAssets();
            initBackgroundElements();
        }

        public void setMode(boolean portrait) {
            this.isPortraitMode = portrait;
        }

        public boolean isPortraitMode() {
            return this.isPortraitMode;
        }

        // Separate generation from starting the thread to allow seamless transitions
        public void prepareGame() {
            isPlaying = false;
            try {
                if (gameThread != null && gameThread.isAlive()) gameThread.join();
            } catch (InterruptedException ignored) {
            }

            score = 0;
            lives = 3;
            isGameOver = false;
            pausedImmunityRemaining = 0;
            for (Particle pt : particles) pt.active = false;
            initLevel();
            updateUI();
            postInvalidate(); // Draw the very first frame behind the overlay
        }

        public void startGame() {
            resume();
        }

        public void restartGame() {
            prepareGame();
            startGame();
        }

        private void initLevel() {
            synchronized (stateLock) {
                blocks.clear();
                spikes.clear();
                rings.clear();
                flyspikes.clear();
                ballVX = 0;
                ballVY = 0;
                ballAngle = 0f;
                ballAngularVel = 0f;
                ballScaleX = 1f;
                ballScaleY = 1f;
                jumpCount = 0;
                justHadGap = false;
                immunityEndTime = 0;

                float screenW = getWidth() == 0 ? 1000 : getWidth();
                float screenH = getHeight() == 0 ? 2000 : getHeight();

                if (isPortraitMode) {
                    maxJumps = 3;
                    ballX = screenW / 2f;
                    ballY = -200;
                    lastSafeX = ballX;
                    lastSafeY = ballY;

                    // Pre-calculate precise camera to prevent the opening "Snap" jump
                    cameraY = ballY - (screenH / 1.6f);
                    cameraX = 0;

                    furthestGeneratedY = 0;
                    wallGeneratedY = 0;
                    nextPlatformType = random.nextBoolean() ? 0 : 1;
                    generatePortraitChunks(cameraY - screenH - 1000);
                } else {
                    maxJumps = 2;
                    ballX = 200;
                    ballY = 200;
                    lastSafeX = ballX;
                    lastSafeY = ballY;

                    // Pre-calculate precise camera
                    cameraX = ballX - screenW / 3f;
                    cameraY = 0;

                    furthestGeneratedX = cameraX - 500;
                    generateLandscapeChunks(cameraX + screenW + 1000);
                }
            }
        }

        public void triggerJump() {
            synchronized (stateLock) {
                if (!isGameOver && isPlaying && (onGround || jumpCount < maxJumps)) {
                    ballVY = (themeState == 2) ? SPACE_JUMP_FORCE : JUMP_FORCE;
                    // Elastic vertical launch stretch
                    ballScaleX = 0.84f;
                    ballScaleY = 1.22f;
                    if (soundEngine != null) soundEngine.playJump(themeState == 2);
                    // No air/dust particles in the vacuum of space
                    if (themeState != 2) {
                        int dustCol = themeState == 0 ? Color.parseColor("#EFE0D0") : Color.parseColor("#A4C2E0");
                        spawnParticles(ballX, ballY + BALL_RADIUS * 0.85f, onGround ? 7 : 5, dustCol, 0.7f, true);
                    }
                    onGround = false;
                    jumpCount++;
                }
            }
        }

        private void spawnParticles(float x, float y, int count, int color, float speedScale, boolean gravity) {
            int spawned = 0;
            for (int i = 0; i < particles.length && spawned < count; i++) {
                Particle pt = particles[i];
                if (!pt.active) {
                    pt.active = true;
                    pt.x = x + (random.nextFloat() - 0.5f) * 14f;
                    pt.y = y + (random.nextFloat() - 0.5f) * 10f;
                    float angle = random.nextFloat() * (float) (Math.PI * 2);
                    float speed = (1.5f + random.nextFloat() * 4.2f) * speedScale;
                    pt.vx = (float) Math.cos(angle) * speed;
                    pt.vy = (float) Math.sin(angle) * speed - (gravity ? 2.2f : 0f);
                    pt.radius = 2.4f + random.nextFloat() * 3.8f;
                    pt.maxLife = 16f + random.nextFloat() * 18f;
                    pt.life = pt.maxLife;
                    pt.color = color;
                    pt.affectedByGravity = gravity;
                    spawned++;
                }
            }
        }

        /**
         * Pre-bakes procedural textures and reusable shaders once at startup so the
         * 60fps render loop stays smooth with zero per-frame Bitmap/Shader allocation.
         */
        private void initProceduralAssets() {
            // 1. Pre-bake High-Detail 3D Masonry Brick Tile Bitmap & Repeating Shader
            brickTileBitmap = createRealisticBrickBitmap(BLOCK_SIZE, themeState);
            brickTilePaint.setStyle(Paint.Style.FILL);
            brickTilePaint.setShader(new BitmapShader(brickTileBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));

            // 2. Pre-configure 3D Realistic Ball Shaders & Reusable Object Shaders
            int ballHighlight, ballMid, ballDeep;
            if (themeState == 0) { // Sunny Warm Glossy Red Sphere
                ballHighlight = Color.parseColor("#FF7A6B");
                ballMid = Color.parseColor("#D81B15");
                ballDeep = Color.parseColor("#540505");
            } else if (themeState == 1) { // Moonlit Deep Crimson Sphere
                ballHighlight = Color.parseColor("#FF8282");
                ballMid = Color.parseColor("#CC1419");
                ballDeep = Color.parseColor("#3B040D");
            } else { // Deep-Space High-Contrast Ruby Sphere
                ballHighlight = Color.parseColor("#FF8A8A");
                ballMid = Color.parseColor("#E51924");
                ballDeep = Color.parseColor("#380008");
            }

            ballSpherePaint.setStyle(Paint.Style.FILL);
            ballSpherePaint.setShader(new RadialGradient(
                    -BALL_RADIUS * 0.34f, -BALL_RADIUS * 0.36f, BALL_RADIUS * 1.48f,
                    new int[]{ballHighlight, ballMid, ballDeep},
                    new float[]{0.0f, 0.56f, 1.0f},
                    Shader.TileMode.CLAMP
            ));

            ballSpecularPaint.setStyle(Paint.Style.FILL);
            ballSpecularPaint.setShader(new RadialGradient(
                    -BALL_RADIUS * 0.36f, -BALL_RADIUS * 0.40f, BALL_RADIUS * 0.62f,
                    new int[]{Color.parseColor("#B5FFFFFF"), Color.parseColor("#24FFFFFF"), Color.TRANSPARENT},
                    new float[]{0.0f, 0.42f, 1.0f},
                    Shader.TileMode.CLAMP
            ));

            ballShadowPaint.setStyle(Paint.Style.FILL);
            ballShadowPaint.setShader(new RadialGradient(
                    0f, 0f, 1f,
                    new int[]{Color.parseColor("#B8000000"), Color.parseColor("#55000000"), Color.TRANSPARENT},
                    new float[]{0.0f, 0.55f, 1.0f},
                    Shader.TileMode.CLAMP
            ));

            ringGlowPaint.setStyle(Paint.Style.FILL);
            ringGlowPaint.setShader(new RadialGradient(
                    0f, 0f, 48f,
                    new int[]{Color.parseColor("#44FFD700"), Color.parseColor("#18FFB800"), Color.TRANSPARENT},
                    new float[]{0.0f, 0.52f, 1.0f},
                    Shader.TileMode.CLAMP
            ));

            flyCorePaint.setStyle(Paint.Style.FILL);
            flyCorePaint.setShader(new RadialGradient(
                    -4f, -4f, 15f,
                    new int[]{Color.parseColor("#AEE0FF"), Color.parseColor("#216BB8"), Color.parseColor("#0B1F38")},
                    new float[]{0.0f, 0.58f, 1.0f},
                    Shader.TileMode.CLAMP
            ));

            blockDropShadowShader = new LinearGradient(
                    0f, 0f, 0f, 16f,
                    Color.parseColor("#66000000"), Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
            );

            // 3. Pre-bake Photorealistic Full Moon Bitmap (for Dark Moon Mode)
            if (themeState == 1) {
                moonBitmap = createRealisticMoonBitmap(196);
            }

            // 4. Pre-bake Deep-Space Galaxies & Multi-Depth Planets (for AMOLED Space Mode)
            if (themeState == 2) {
                planetBitmap = createRealisticSpacePlanetBitmap(340);
                marsPlanetBitmap = createRealisticRockyPlanetBitmap(
                        148,
                        Color.parseColor("#E38C64"),
                        Color.parseColor("#A8472A"),
                        Color.parseColor("#1A0805"),
                        Color.parseColor("#88FFB994"),
                        4021
                );
                iceMoonBitmap = createRealisticRockyPlanetBitmap(
                        92,
                        Color.parseColor("#E2F2FF"),
                        Color.parseColor("#6D94B8"),
                        Color.parseColor("#0A1320"),
                        Color.parseColor("#88C8EAFF"),
                        7717
                );
                galaxyBitmap1 = createRealisticSpiralGalaxyBitmap(280, true, -26f, 5101);
                galaxyBitmap2 = createRealisticSpiralGalaxyBitmap(210, false, 34f, 8219);
            }

            // 5. Pre-bake Volumetric Real-Life Cloud Sprites ONLY for Sunny & Moon Modes (No clouds in Space)
            if (themeState != 2) {
                cloudBitmaps = new Bitmap[4];
                for (int i = 0; i < cloudBitmaps.length; i++) {
                    cloudBitmaps[i] = createVolumetricCloudBitmap(184, 88, themeState, 4099 + i * 733 + themeState * 131);
                }
            } else {
                cloudBitmaps = null;
            }
        }

        private void ensureBackgroundShaders(int w, int h) {
            if (w == cachedBgW && h == cachedBgH && skyShader != null) return;
            cachedBgW = w;
            cachedBgH = h;
            float maxDim = Math.max(w, h);

            if (themeState == 0) {
                // Realistic Daylight Atmospheric Sky Gradient (Deep zenith blue -> Warm sunlit horizon)
                skyShader = new LinearGradient(
                        0f, 0f, 0f, h,
                        new int[]{
                                Color.parseColor("#2E7AD1"),
                                Color.parseColor("#63B0EE"),
                                Color.parseColor("#B8E0F7"),
                                Color.parseColor("#EAF4FA")
                        },
                        new float[]{0f, 0.42f, 0.80f, 1f},
                        Shader.TileMode.CLAMP
                );
                sunHaloShader = new RadialGradient(
                        0f, 0f, maxDim * 0.36f,
                        new int[]{
                                Color.parseColor("#FFFFFDF5"),
                                Color.parseColor("#EEFFF3C4"),
                                Color.parseColor("#66FFE699"),
                                Color.parseColor("#18FFD97D"),
                                Color.TRANSPARENT
                        },
                        new float[]{0f, 0.11f, 0.28f, 0.58f, 1f},
                        Shader.TileMode.CLAMP
                );
            } else if (themeState == 1) {
                // Realistic Nocturnal Moonlit Twilight Sky Gradient
                skyShader = new LinearGradient(
                        0f, 0f, 0f, h,
                        new int[]{
                                Color.parseColor("#050B18"),
                                Color.parseColor("#0D1B36"),
                                Color.parseColor("#182E52"),
                                Color.parseColor("#243E68")
                        },
                        new float[]{0f, 0.38f, 0.76f, 1f},
                        Shader.TileMode.CLAMP
                );
                moonHaloShader = new RadialGradient(
                        0f, 0f, maxDim * 0.32f,
                        new int[]{
                                Color.parseColor("#66DCEBFF"),
                                Color.parseColor("#2E99C2F2"),
                                Color.parseColor("#10507BB0"),
                                Color.TRANSPARENT
                        },
                        new float[]{0f, 0.28f, 0.62f, 1f},
                        Shader.TileMode.CLAMP
                );
            } else {
                // Pure AMOLED Space with Subtle Deep-Space Nebulae
                skyShader = new LinearGradient(0f, 0f, 0f, h, Color.BLACK, Color.BLACK, Shader.TileMode.CLAMP);
                nebulaShader1 = new RadialGradient(
                        0f, 0f, maxDim * 0.48f,
                        new int[]{Color.parseColor("#2E3E1D6E"), Color.parseColor("#14193E66"), Color.TRANSPARENT},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP
                );
                nebulaShader2 = new RadialGradient(
                        0f, 0f, maxDim * 0.40f,
                        new int[]{Color.parseColor("#260C4A6E"), Color.parseColor("#121F1B4D"), Color.TRANSPARENT},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP
                );
                nebulaShader3 = new RadialGradient(
                        0f, 0f, maxDim * 0.32f,
                        new int[]{Color.parseColor("#226E214F"), Color.parseColor("#0D2A1542"), Color.TRANSPARENT},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP
                );
            }
        }

        /**
         * Procedurally bakes a seamless, weathered 3D masonry brick tile with mortar grooves,
         * bevel highlights, ambient shadows, and fine mineral surface grain.
         */
        private Bitmap createRealisticBrickBitmap(int size, int mode) {
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            Random texRand = new Random(1337 + mode * 97);

            int mortarColor, baseR, baseG, baseB, highlightCol, shadowCol;
            if (mode == 0) { // Real-Life Sunlit Terracotta Clay Bricks
                mortarColor = Color.parseColor("#C9BFA9");
                baseR = 168; baseG = 86; baseB = 62;
                highlightCol = Color.parseColor("#55FFD9BF");
                shadowCol = Color.parseColor("#66381409");
            } else if (mode == 1) { // Real-Life Moonlit Basalt Stone Masonry
                mortarColor = Color.parseColor("#18202E");
                baseR = 64; baseG = 77; baseB = 98;
                highlightCol = Color.parseColor("#4DAEC9F0");
                shadowCol = Color.parseColor("#880A0F1A");
            } else { // Real-Life Space Orbital Dark-Titanium Hull Masonry
                mortarColor = Color.parseColor("#07090D");
                baseR = 38; baseG = 43; baseB = 54;
                highlightCol = Color.parseColor("#4480D4FF");
                shadowCol = Color.parseColor("#99020305");
            }

            // Fill recessed mortar bed
            c.drawColor(mortarColor);

            float mortar = 4f;
            float rowH = size / 2f;
            float halfW = size / 2f;

            // Running-bond brick layout (top row: 2 bricks; bottom row: offset 3 half/full bricks)
            float[][] bricks = new float[][]{
                    {mortar * 0.5f, mortar * 0.5f, halfW - mortar * 0.5f, rowH - mortar * 0.5f},
                    {halfW + mortar * 0.5f, mortar * 0.5f, size - mortar * 0.5f, rowH - mortar * 0.5f},
                    {0f, rowH + mortar * 0.5f, halfW * 0.5f - mortar * 0.5f, size - mortar * 0.5f},
                    {halfW * 0.5f + mortar * 0.5f, rowH + mortar * 0.5f, size - halfW * 0.5f - mortar * 0.5f, size - mortar * 0.5f},
                    {size - halfW * 0.5f + mortar * 0.5f, rowH + mortar * 0.5f, size, size - mortar * 0.5f}
            };

            for (float[] br : bricks) {
                int toneVar = texRand.nextInt(26) - 13;
                int topCol = Color.rgb(
                        clampColor(baseR + toneVar + 14),
                        clampColor(baseG + toneVar + 11),
                        clampColor(baseB + toneVar + 10)
                );
                int botCol = Color.rgb(
                        clampColor(baseR + toneVar - 16),
                        clampColor(baseG + toneVar - 14),
                        clampColor(baseB + toneVar - 12)
                );

                // Subtle vertical diffuse shading across brick face
                p.setStyle(Paint.Style.FILL);
                p.setShader(new LinearGradient(br[0], br[1], br[0], br[3], topCol, botCol, Shader.TileMode.CLAMP));
                c.drawRect(br[0], br[1], br[2], br[3], p);
                p.setShader(null);

                // Top & left directional 3D chisel bevel highlight
                p.setColor(highlightCol);
                c.drawRect(br[0], br[1], br[2], br[1] + 2.4f, p);
                c.drawRect(br[0], br[1], br[0] + 2.0f, br[3], p);

                // Bottom & right deep 3D bevel shadow
                p.setColor(shadowCol);
                c.drawRect(br[0], br[3] - 2.6f, br[2], br[3], p);
                c.drawRect(br[2] - 2.2f, br[1], br[2], br[3], p);
            }

            // Natural stone/clay/brushed-metal surface pores & mineral grain
            for (int i = 0; i < 240; i++) {
                float gx = texRand.nextFloat() * size;
                float gy = texRand.nextFloat() * size;
                float gr = 0.7f + texRand.nextFloat() * 1.5f;
                p.setColor(texRand.nextBoolean() ? Color.parseColor("#1EFFFFFF") : Color.parseColor("#2A000000"));
                c.drawCircle(gx, gy, gr, p);
            }

            return bmp;
        }

        /**
         * Procedurally bakes a photorealistic Full Moon with lunar maria, craters,
         * sunlit inner rims, and natural spherical limb darkening.
         */
        private Bitmap createRealisticMoonBitmap(int size) {
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            float cx = size / 2f;
            float cy = size / 2f;
            float r = size * 0.44f;

            // Clip to lunar disk
            Path diskClip = new Path();
            diskClip.addCircle(cx, cy, r, Path.Direction.CW);
            c.save();
            c.clipPath(diskClip);

            // Base illuminated lunar regolith with limb darkening
            p.setShader(new RadialGradient(
                    cx - r * 0.28f, cy - r * 0.28f, r * 1.32f,
                    new int[]{Color.parseColor("#FFFAFCFF"), Color.parseColor("#FFDCE4EE"), Color.parseColor("#FF95A3B5")},
                    new float[]{0f, 0.65f, 1f},
                    Shader.TileMode.CLAMP
            ));
            c.drawCircle(cx, cy, r, p);
            p.setShader(null);

            // Large dark basaltic lunar maria (seas)
            float[][] maria = new float[][]{
                    {-0.26f, -0.20f, 0.34f, 0.24f},
                    {0.18f, -0.14f, 0.28f, 0.22f},
                    {-0.08f, 0.16f, 0.32f, 0.20f},
                    {0.28f, 0.18f, 0.20f, 0.18f},
                    {-0.36f, 0.10f, 0.22f, 0.16f}
            };
            for (float[] m : maria) {
                float mx = cx + m[0] * r;
                float my = cy + m[1] * r;
                float mr = m[2] * r;
                p.setShader(new RadialGradient(
                        mx, my, mr,
                        new int[]{Color.parseColor("#48556478"), Color.TRANSPARENT},
                        new float[]{0.15f, 1f},
                        Shader.TileMode.CLAMP
                ));
                c.drawCircle(mx, my, mr, p);
            }
            p.setShader(null);

            // Realistic sunlit impact craters
            Random mRand = new Random(9001);
            for (int i = 0; i < 24; i++) {
                double ang = mRand.nextDouble() * Math.PI * 2;
                float dist = (float) Math.sqrt(mRand.nextFloat()) * r * 0.82f;
                float crX = cx + (float) Math.cos(ang) * dist;
                float crY = cy + (float) Math.sin(ang) * dist;
                float crR = r * (0.04f + mRand.nextFloat() * 0.10f);

                // Crater basin shadow
                p.setColor(Color.parseColor("#36455264"));
                c.drawCircle(crX, crY, crR, p);

                // Sunlit lower-right inner rim highlight
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.2f, crR * 0.16f));
                p.setColor(Color.parseColor("#55FFFFFF"));
                c.drawArc(new RectF(crX - crR, crY - crR, crX + crR, crY + crR), 10f, 120f, false, p);
                p.setStyle(Paint.Style.FILL);
            }

            c.restore();
            return bmp;
        }

        /**
         * Procedurally bakes a photorealistic distant ringed exoplanet with atmospheric bands,
         * day/night shadow terminator, and tilted translucent planetary rings.
         */
        private Bitmap createRealisticSpacePlanetBitmap(int size) {
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            float cx = size / 2f;
            float cy = size / 2f;
            float pr = size * 0.24f;

            // Back half of tilted planetary ring system
            c.save();
            c.rotate(-18f, cx, cy);
            RectF ringOuter = new RectF(cx - pr * 2.05f, cy - pr * 0.44f, cx + pr * 2.05f, cy + pr * 0.44f);
            RectF ringInner = new RectF(cx - pr * 1.62f, cy - pr * 0.34f, cx + pr * 1.62f, cy + pr * 0.34f);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(11f);
            p.setColor(Color.parseColor("#55B9D4EB"));
            c.drawArc(ringOuter, 180f, 180f, false, p);
            p.setStrokeWidth(6f);
            p.setColor(Color.parseColor("#44E8D6B5"));
            c.drawArc(ringInner, 180f, 180f, false, p);
            c.restore();

            // Planet spherical disk with banded atmosphere & deep shadow terminator
            Path planetClip = new Path();
            planetClip.addCircle(cx, cy, pr, Path.Direction.CW);
            c.save();
            c.clipPath(planetClip);

            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(
                    cx - pr * 0.42f, cy - pr * 0.36f, pr * 1.55f,
                    new int[]{
                            Color.parseColor("#FF79B8E8"),
                            Color.parseColor("#FF336B9E"),
                            Color.parseColor("#FF102440"),
                            Color.parseColor("#FF03060D")
                    },
                    new float[]{0f, 0.44f, 0.78f, 1f},
                    Shader.TileMode.CLAMP
            ));
            c.drawCircle(cx, cy, pr, p);
            p.setShader(null);

            // Subtle atmospheric cloud bands across the lit hemisphere
            c.save();
            c.rotate(-18f, cx, cy);
            p.setColor(Color.parseColor("#24D8EEFF"));
            c.drawRect(cx - pr, cy - pr * 0.52f, cx + pr, cy - pr * 0.32f, p);
            p.setColor(Color.parseColor("#1AA8D4FA"));
            c.drawRect(cx - pr, cy - pr * 0.08f, cx + pr, cy + pr * 0.14f, p);
            c.drawRect(cx - pr, cy + pr * 0.34f, cx + pr, cy + pr * 0.50f, p);
            c.restore();

            // Crisp sunlit atmospheric crescent rim glow
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3.5f);
            p.setColor(Color.parseColor("#88AEE3FF"));
            c.drawArc(new RectF(cx - pr + 1.5f, cy - pr + 1.5f, cx + pr - 1.5f, cy + pr - 1.5f), 145f, 120f, false, p);
            c.restore();

            // Front half of tilted planetary ring system passing in front of planet
            c.save();
            c.rotate(-18f, cx, cy);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(11f);
            p.setColor(Color.parseColor("#78C8E0F4"));
            c.drawArc(ringOuter, 0f, 180f, false, p);
            p.setStrokeWidth(6f);
            p.setColor(Color.parseColor("#66F2DFBA"));
            c.drawArc(ringInner, 0f, 180f, false, p);
            c.restore();

            return bmp;
        }

        /**
         * Procedurally bakes a realistic shaded rocky or icy planet with subtle craters,
         * surface topography, day/night shadow terminator, and crisp atmospheric rim.
         */
        private Bitmap createRealisticRockyPlanetBitmap(int size, int lightCol, int midCol, int darkCol, int rimCol, int seed) {
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            float cx = size / 2f;
            float cy = size / 2f;
            float r = size * 0.44f;

            Path clip = new Path();
            clip.addCircle(cx, cy, r, Path.Direction.CW);
            c.save();
            c.clipPath(clip);

            // Spherical day-to-night shading with deep space shadow terminator
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(
                    cx - r * 0.42f, cy - r * 0.36f, r * 1.50f,
                    new int[]{lightCol, midCol, darkCol, Color.parseColor("#FF020306")},
                    new float[]{0f, 0.42f, 0.78f, 1f},
                    Shader.TileMode.CLAMP
            ));
            c.drawCircle(cx, cy, r, p);
            p.setShader(null);

            // Subtle planetary craters and basins
            Random pRand = new Random(seed);
            for (int i = 0; i < 16; i++) {
                double ang = pRand.nextDouble() * Math.PI * 2;
                float dist = (float) Math.sqrt(pRand.nextFloat()) * r * 0.78f;
                float crX = cx + (float) Math.cos(ang) * dist;
                float crY = cy + (float) Math.sin(ang) * dist;
                float crR = r * (0.05f + pRand.nextFloat() * 0.12f);

                p.setColor(Color.parseColor("#2E000000"));
                c.drawCircle(crX, crY, crR, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.2f);
                p.setColor(Color.parseColor("#2AFFFFFF"));
                c.drawArc(new RectF(crX - crR, crY - crR, crX + crR, crY + crR), 15f, 110f, false, p);
                p.setStyle(Paint.Style.FILL);
            }

            // Crisp sunlit crescent edge
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.6f);
            p.setColor(rimCol);
            c.drawArc(new RectF(cx - r + 1.5f, cy - r + 1.5f, cx + r - 1.5f, cy + r - 1.5f), 140f, 125f, false, p);

            c.restore();
            return bmp;
        }

        /**
         * Procedurally bakes a tilted telescopic spiral galaxy with a luminous galactic bulge,
         * logarithmic spiral star arms, and embedded star-forming knots.
         */
        private Bitmap createRealisticSpiralGalaxyBitmap(int size, boolean warmCore, float tiltDeg, int seed) {
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            Random gRand = new Random(seed);
            float cx = size / 2f;
            float cy = size / 2f;
            float maxR = size * 0.44f;

            c.save();
            c.translate(cx, cy);
            c.rotate(tiltDeg);
            c.scale(1.0f, 0.44f); // Perspective foreshortening of tilted galactic disk

            // Outer faint galactic halo glow
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(
                    0f, 0f, maxR,
                    new int[]{
                            warmCore ? Color.parseColor("#66FFE8C2") : Color.parseColor("#58BFDFFF"),
                            warmCore ? Color.parseColor("#289974B8") : Color.parseColor("#265278D4"),
                            Color.TRANSPARENT
                    },
                    new float[]{0f, 0.42f, 1f},
                    Shader.TileMode.CLAMP
            ));
            c.drawCircle(0f, 0f, maxR, p);
            p.setShader(null);

            // Logarithmic spiral arms composed of hundreds of soft star clusters & dust knots
            int arms = 2;
            int pointsPerArm = 190;
            for (int arm = 0; arm < arms; arm++) {
                float armOffset = (float) (arm * Math.PI);
                for (int i = 0; i < pointsPerArm; i++) {
                    float frac = i / (float) pointsPerArm;
                    float radius = (0.06f + frac * 0.92f) * maxR;
                    float theta = armOffset + frac * 5.6f;

                    // Natural scatter widens slightly toward outer spiral arms
                    float scatter = (0.03f + frac * 0.14f) * maxR;
                    float sx = (float) Math.cos(theta) * radius + (gRand.nextFloat() - 0.5f) * scatter;
                    float sy = (float) Math.sin(theta) * radius + (gRand.nextFloat() - 0.5f) * scatter;

                    int alpha = (int) ((1f - frac * 0.82f) * (55 + gRand.nextInt(125)));
                    float starSize = 0.8f + (1f - frac) * 2.4f + gRand.nextFloat() * 1.4f;

                    if (frac < 0.25f) {
                        p.setColor(warmCore ? Color.argb(alpha, 255, 236, 198) : Color.argb(alpha, 224, 240, 255));
                    } else if (gRand.nextInt(5) == 0) {
                        p.setColor(warmCore ? Color.argb(alpha, 168, 206, 255) : Color.argb(alpha, 208, 162, 255));
                    } else {
                        p.setColor(warmCore ? Color.argb(alpha, 228, 212, 245) : Color.argb(alpha, 152, 198, 255));
                    }
                    c.drawCircle(sx, sy, starSize, p);
                }
            }

            // Bright luminous galactic nucleus bulge
            p.setShader(new RadialGradient(
                    0f, 0f, maxR * 0.34f,
                    new int[]{
                            Color.parseColor("#E6FFFDF5"),
                            warmCore ? Color.parseColor("#99FFDAA0") : Color.parseColor("#99B8DCFF"),
                            Color.TRANSPARENT
                    },
                    new float[]{0f, 0.36f, 1f},
                    Shader.TileMode.CLAMP
            ));
            c.drawCircle(0f, 0f, maxR * 0.34f, p);
            p.setShader(null);

            c.restore();
            return bmp;
        }

        /**
         * Procedurally bakes realistic volumetric clouds using domain-warped fractional Brownian motion (fBm)
         * with directional sunlight/moonlight top-illumination, shadowed cloud undersides, and wispy edges.
         */
        private Bitmap createVolumetricCloudBitmap(int w, int h, int mode, int seed) {
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            int[] pixels = new int[w * h];

            Random r = new Random(seed);
            int[] perm = new int[512];
            int[] base = new int[256];
            for (int i = 0; i < 256; i++) base[i] = i;
            for (int i = 255; i > 0; i--) {
                int j = r.nextInt(i + 1);
                int tmp = base[i];
                base[i] = base[j];
                base[j] = tmp;
            }
            for (int i = 0; i < 512; i++) perm[i] = base[i & 255];

            int brightCol, midCol, shadowCol;
            if (mode == 0) { // Real-Life Sunlit Cumulus Clouds
                brightCol = Color.rgb(255, 255, 253);
                midCol = Color.rgb(233, 241, 250);
                shadowCol = Color.rgb(164, 184, 208);
            } else { // Real-Life Moonlit Nocturnal Clouds
                brightCol = Color.rgb(198, 218, 244);
                midCol = Color.rgb(112, 138, 174);
                shadowCol = Color.rgb(34, 48, 72);
            }

            // Soft overlapping cumulus puff lobes to form natural non-geometric silhouettes
            float[][] puffs = new float[][]{
                    {0.25f, 0.62f, 0.23f, 0.30f},
                    {0.44f, 0.44f, 0.26f, 0.38f},
                    {0.62f, 0.48f, 0.25f, 0.35f},
                    {0.77f, 0.63f, 0.21f, 0.28f},
                    {0.50f, 0.66f, 0.38f, 0.24f}
            };

            float ox = r.nextFloat() * 40f;
            float oy = r.nextFloat() * 40f;

            for (int y = 0; y < h; y++) {
                float ny = y / (float) (h - 1);
                for (int x = 0; x < w; x++) {
                    float nx = x / (float) (w - 1);

                    // Compute smooth organic base envelope from cumulus lobes
                    float envelope = 0f;
                    for (float[] pf : puffs) {
                        float dx = (nx - pf[0]) / pf[2];
                        float dy = (ny - pf[1]) / pf[3];
                        float d2 = dx * dx + dy * dy;
                        if (d2 < 1f) {
                            float val = (1f - d2);
                            envelope = Math.max(envelope, val * val);
                        }
                    }

                    if (envelope <= 0.001f) {
                        pixels[y * w + x] = 0;
                        continue;
                    }

                    // Flatten bottom slightly like real atmospheric condensation level
                    float flatBase = 1f - smoothstep(0.68f, 0.92f, ny);
                    envelope *= (0.35f + 0.65f * flatBase);

                    // Domain-warped fBm turbulence for billowing wispy cloud edges
                    float warpX = fbm2D(nx * 3.2f + ox, ny * 3.2f + oy, perm, 3) * 0.55f;
                    float warpY = fbm2D(nx * 3.2f + ox + 11.7f, ny * 3.2f + oy + 5.3f, perm, 3) * 0.55f;
                    float n = fbm2D(nx * 5.2f + warpX + ox, ny * 5.2f + warpY + oy, perm, 4);

                    float density = smoothstep(0.24f, 0.72f, envelope * 1.15f + (n - 0.48f) * 0.62f);
                    if (density <= 0.01f) {
                        pixels[y * w + x] = 0;
                        continue;
                    }

                    // Directional volumetric self-shadowing (top-right light source)
                    float lightSample = fbm2D((nx + 0.04f) * 5.2f + warpX + ox, (ny - 0.07f) * 5.2f + warpY + oy, perm, 3);
                    float litFactor = clamp01((1f - ny * 0.95f) * 0.72f + (n - lightSample) * 0.85f + 0.22f);

                    int col = (litFactor > 0.52f)
                            ? lerpColor(midCol, brightCol, (litFactor - 0.52f) / 0.48f)
                            : lerpColor(shadowCol, midCol, litFactor / 0.52f);

                    int alpha = clampColor((int) (density * 255f));
                    pixels[y * w + x] = Color.argb(alpha, Color.red(col), Color.green(col), Color.blue(col));
                }
            }

            bmp.setPixels(pixels, 0, w, 0, 0, w, h);
            return bmp;
        }

        private float fbm2D(float x, float y, int[] perm, int octaves) {
            float value = 0f;
            float amp = 0.5f;
            float freq = 1f;
            float norm = 0f;
            for (int i = 0; i < octaves; i++) {
                value += amp * fastNoise2D(x * freq, y * freq, perm);
                norm += amp;
                freq *= 2.04f;
                amp *= 0.5f;
            }
            return value / norm;
        }

        private float fastNoise2D(float x, float y, int[] perm) {
            int xi = (int) Math.floor(x);
            int yi = (int) Math.floor(y);
            float xf = x - xi;
            float yf = y - yi;
            int X = xi & 255;
            int Y = yi & 255;

            // Smooth quintic interpolation curve for artifact-free cloud gradients
            float u = xf * xf * xf * (xf * (xf * 6f - 15f) + 10f);
            float v = yf * yf * yf * (yf * (yf * 6f - 15f) + 10f);

            float aa = perm[perm[X] + Y] / 255f;
            float ba = perm[perm[X + 1] + Y] / 255f;
            float ab = perm[perm[X] + Y + 1] / 255f;
            float bb = perm[perm[X + 1] + Y + 1] / 255f;

            float x1 = aa + u * (ba - aa);
            float x2 = ab + u * (bb - ab);
            return x1 + v * (x2 - x1);
        }

        private float smoothstep(float edge0, float edge1, float x) {
            float t = clamp01((x - edge0) / (edge1 - edge0));
            return t * t * (3f - 2f * t);
        }

        private float clamp01(float v) {
            return v < 0f ? 0f : (v > 1f ? 1f : v);
        }

        private int lerpColor(int c1, int c2, float t) {
            float k = clamp01(t);
            int r = (int) (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k);
            int g = (int) (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k);
            int b = (int) (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k);
            return Color.rgb(r, g, b);
        }

        private int clampColor(int val) {
            return Math.max(0, Math.min(255, val));
        }

        private void initBackgroundElements() {
            stars.clear();
            clouds.clear();

            if (themeState == 0) { // Sunny Real-Life Clouds
                for (int i = 0; i < 9; i++) clouds.add(new Cloud(0, i));
            } else if (themeState == 1) { // Moon Real-Life Stars & Night Clouds
                for (int i = 0; i < 65; i++) stars.add(new Star(false));
                for (int i = 0; i < 8; i++) clouds.add(new Cloud(1, i));
            } else { // AMOLED Real-Life Deep Space: Pure Starfield, Galaxies & Planets (No Clouds)
                for (int i = 0; i < 155; i++) stars.add(new Star(true));
                nextMeteorTime = System.currentTimeMillis() + 3500;
            }
        }

        private void generateLandscapeChunks(float targetX) {
            float startY = 750;
            while (furthestGeneratedX < targetX) {
                if (furthestGeneratedX > 600 && !justHadGap && random.nextInt(10) < 2) {
                    float gapSize = 80f + random.nextFloat() * 40f;
                    furthestGeneratedX += gapSize;
                    justHadGap = true;
                    continue;
                }

                blocks.add(new RectF(furthestGeneratedX, startY, furthestGeneratedX + BLOCK_SIZE, startY + BLOCK_SIZE));
                blocks.add(new RectF(furthestGeneratedX, startY + BLOCK_SIZE, furthestGeneratedX + BLOCK_SIZE, startY + BLOCK_SIZE * 2));

                if (furthestGeneratedX > 800) {
                    int rand = random.nextInt(15);
                    if (rand == 0 && !justHadGap) {
                        spikes.add(new RectF(furthestGeneratedX + 20, startY - 40, furthestGeneratedX + 80, startY));
                    } else if (rand == 1 || rand == 2) {
                        rings.add(new Ring(furthestGeneratedX + 50, startY - 140));
                    } else if (rand == 3) {
                        blocks.add(new RectF(furthestGeneratedX, startY - BLOCK_SIZE * 2, furthestGeneratedX + BLOCK_SIZE, startY - BLOCK_SIZE));
                        if (random.nextBoolean()) {
                            rings.add(new Ring(furthestGeneratedX + 50, startY - BLOCK_SIZE * 3 - 40));
                        }
                    } else if (rand == 4) {
                        flyspikes.add(new Flyspike(furthestGeneratedX + 50, startY - 130, 38f));
                    }
                }

                justHadGap = false;
                furthestGeneratedX += BLOCK_SIZE;
            }
        }

        private void generatePortraitChunks(float targetY) {
            float screenW = getWidth() == 0 ? 1000 : getWidth();
            float wallW = BLOCK_SIZE;

            if (furthestGeneratedY == 0) {
                blocks.add(new RectF(wallW, 0, screenW - wallW, BLOCK_SIZE * 2));
                furthestGeneratedY = -BLOCK_SIZE;
                wallGeneratedY = BLOCK_SIZE;
            }

            while (wallGeneratedY > targetY - 1000) {
                blocks.add(new RectF(0, wallGeneratedY - BLOCK_SIZE, wallW, wallGeneratedY));
                blocks.add(new RectF(screenW - wallW, wallGeneratedY - BLOCK_SIZE, screenW, wallGeneratedY));
                wallGeneratedY -= BLOCK_SIZE;
            }

            while (furthestGeneratedY > targetY) {
                furthestGeneratedY -= (BLOCK_SIZE * 2.4f);

                float platW = BLOCK_SIZE * 2.5f;
                float thickness = BLOCK_SIZE * 0.6f;

                if (nextPlatformType == 0) {
                    blocks.add(new RectF(wallW, furthestGeneratedY, wallW + platW, furthestGeneratedY + thickness));
                    if (random.nextInt(3) != 0) rings.add(new Ring(wallW + platW - 40, furthestGeneratedY - 60));
                    if (random.nextInt(6) == 0) spikes.add(new RectF(wallW + 40, furthestGeneratedY - 40, wallW + 100, furthestGeneratedY));
                    else if (random.nextInt(6) == 1) flyspikes.add(new Flyspike(wallW + platW + 60, furthestGeneratedY - 60, 38f));
                    nextPlatformType = random.nextBoolean() ? 1 : 2;
                } else if (nextPlatformType == 1) {
                    blocks.add(new RectF(screenW - wallW - platW, furthestGeneratedY, screenW - wallW, furthestGeneratedY + thickness));
                    if (random.nextInt(3) != 0) rings.add(new Ring(screenW - wallW - platW + 40, furthestGeneratedY - 60));
                    if (random.nextInt(6) == 0) spikes.add(new RectF(screenW - wallW - 100, furthestGeneratedY - 40, screenW - wallW - 40, furthestGeneratedY));
                    else if (random.nextInt(6) == 1) flyspikes.add(new Flyspike(screenW - wallW - platW - 60, furthestGeneratedY - 60, 38f));
                    nextPlatformType = random.nextBoolean() ? 0 : 2;
                } else {
                    float cx = screenW / 2f;
                    blocks.add(new RectF(cx - platW / 2f, furthestGeneratedY, cx + platW / 2f, furthestGeneratedY + thickness));
                    rings.add(new Ring(cx, furthestGeneratedY - 60));
                    if (random.nextInt(4) == 0) flyspikes.add(new Flyspike(cx - platW / 2f - 70, furthestGeneratedY - 40, 38f));
                    nextPlatformType = random.nextBoolean() ? 0 : 1;
                }
            }
        }

        private void update() {
            synchronized (stateLock) {
                if (isGameOver || !isPlaying) return;

                boolean isSpace = (themeState == 2);
                float moveSpeed = isSpace ? SPACE_MOVE_SPEED : MOVE_SPEED;
                float friction = isSpace ? SPACE_FRICTION : FRICTION;
                float airDrag = isSpace ? SPACE_AIR_DRAG : AIR_DRAG;
                float gravity = isSpace ? SPACE_GRAVITY : GRAVITY;
                float bounceFactor = isSpace ? SPACE_BOUNCE_FACTOR : BOUNCE_FACTOR;

                if (isLeftPressed) ballVX -= moveSpeed;
                if (isRightPressed) ballVX += moveSpeed;

                // True vacuum momentum in Space Mode (zero air drag, near-zero hull friction)
                ballVX *= (onGround ? friction : airDrag);
                float stopThreshold = isSpace ? 0.015f : 0.04f;
                if (Math.abs(ballVX) < stopThreshold && !isLeftPressed && !isRightPressed) ballVX = 0f;
                if (ballVX > MAX_SPEED) ballVX = MAX_SPEED;
                if (ballVX < -MAX_SPEED) ballVX = -MAX_SPEED;
                ballX += ballVX;

                int impactParticleColor = themeState == 0 ? Color.parseColor("#DEC5AD") : Color.parseColor("#8FA8C8");

                if (isPortraitMode) {
                    if (ballX - BALL_RADIUS < 0) {
                        ballX = BALL_RADIUS;
                        if (Math.abs(ballVX) > 3f) {
                            ballScaleX = 0.84f;
                            ballScaleY = 1.15f;
                            if (soundEngine != null) soundEngine.playBounce(Math.abs(ballVX) / 14f);
                            if (!isSpace) spawnParticles(ballX - BALL_RADIUS, ballY, 4, impactParticleColor, 0.7f, true);
                        }
                        ballVX = Math.abs(ballVX) * bounceFactor;
                    } else if (ballX + BALL_RADIUS > getWidth()) {
                        ballX = getWidth() - BALL_RADIUS;
                        if (Math.abs(ballVX) > 3f) {
                            ballScaleX = 0.84f;
                            ballScaleY = 1.15f;
                            if (soundEngine != null) soundEngine.playBounce(Math.abs(ballVX) / 14f);
                            if (!isSpace) spawnParticles(ballX + BALL_RADIUS, ballY, 4, impactParticleColor, 0.7f, true);
                        }
                        ballVX = -Math.abs(ballVX) * bounceFactor;
                    }
                }

                // Horizontal Block Collision
                tempRect.set(ballX - BALL_RADIUS, ballY - BALL_RADIUS, ballX + BALL_RADIUS, ballY + BALL_RADIUS);
                for (int i = 0; i < blocks.size(); i++) {
                    RectF b = blocks.get(i);
                    if (RectF.intersects(b, tempRect)) {
                        float impactSpeed = Math.abs(ballVX);
                        if (ballVX > 0) {
                            ballX = b.left - BALL_RADIUS;
                            ballVX = -ballVX * bounceFactor;
                            ballAngularVel = -ballVY / (BALL_RADIUS * 2.2f);
                            if (impactSpeed > 3.5f) {
                                ballScaleX = 0.84f;
                                ballScaleY = 1.14f;
                                if (soundEngine != null) soundEngine.playBounce(impactSpeed / 14f);
                                if (!isSpace) spawnParticles(b.left, ballY, 5, impactParticleColor, 0.75f, true);
                            }
                        } else if (ballVX < 0) {
                            ballX = b.right + BALL_RADIUS;
                            ballVX = -ballVX * bounceFactor;
                            ballAngularVel = ballVY / (BALL_RADIUS * 2.2f);
                            if (impactSpeed > 3.5f) {
                                ballScaleX = 0.84f;
                                ballScaleY = 1.14f;
                                if (soundEngine != null) soundEngine.playBounce(impactSpeed / 14f);
                                if (!isSpace) spawnParticles(b.right, ballY, 5, impactParticleColor, 0.75f, true);
                            }
                        }
                        tempRect.set(ballX - BALL_RADIUS, ballY - BALL_RADIUS, ballX + BALL_RADIUS, ballY + BALL_RADIUS);
                    }
                }

                // Vertical Gravity & Block Collision
                ballVY += gravity;
                ballY += ballVY;
                boolean wasOnGround = onGround;
                onGround = false;

                tempRect.set(ballX - BALL_RADIUS, ballY - BALL_RADIUS, ballX + BALL_RADIUS, ballY + BALL_RADIUS);
                for (int i = 0; i < blocks.size(); i++) {
                    RectF b = blocks.get(i);
                    if (RectF.intersects(b, tempRect)) {
                        if (ballVY > 0) {
                            float impactVY = ballVY;
                            ballY = b.top - BALL_RADIUS;

                            // Realistic Elastic Bounce & Squash Deformation
                            float bounceThreshold = isSpace ? 4.2f : 5.5f;
                            if (impactVY > bounceThreshold) {
                                float squash = Math.min(0.24f, impactVY * 0.011f);
                                ballScaleY = 1f - squash;
                                ballScaleX = 1f + squash * 1.15f;
                                if (soundEngine != null) soundEngine.playBounce(impactVY / 24f);
                                if (!isSpace) {
                                    int pCount = Math.min(9, (int) (impactVY * 0.4f));
                                    spawnParticles(ballX, b.top - 2f, pCount, impactParticleColor, 0.8f, true);
                                }
                                ballVY = -impactVY * bounceFactor;
                            } else {
                                if (!wasOnGround && impactVY > 2.5f) {
                                    ballScaleY = 0.92f;
                                    ballScaleX = 1.08f;
                                    if (soundEngine != null) soundEngine.playBounce(0.18f);
                                }
                                ballVY = 0;
                            }
                            onGround = true;
                            jumpCount = 0;
                        } else if (ballVY < 0) {
                            ballY = b.bottom + BALL_RADIUS;
                            if (Math.abs(ballVY) > 5f) {
                                ballScaleY = 0.85f;
                                ballScaleX = 1.14f;
                                if (soundEngine != null) soundEngine.playBounce(Math.abs(ballVY) / 24f);
                                if (!isSpace) spawnParticles(ballX, b.bottom + 2f, 4, impactParticleColor, 0.65f, true);
                            }
                            ballVY = 0;
                        }
                        tempRect.set(ballX - BALL_RADIUS, ballY - BALL_RADIUS, ballX + BALL_RADIUS, ballY + BALL_RADIUS);
                    }
                }

                // True Real-Life Rolling Angular Velocity & Conservation of Spin in Space Vacuum
                if (onGround) {
                    ballAngularVel = ballVX / BALL_RADIUS;
                } else if (!isSpace) {
                    ballAngularVel *= 0.992f;
                }
                ballAngle += ballAngularVel;

                // Smooth spring recovery back to spherical 1:1 proportions
                ballScaleX += (1f - ballScaleX) * 0.22f;
                ballScaleY += (1f - ballScaleY) * 0.22f;

                // Update Particle System
                for (Particle pt : particles) {
                    if (!pt.active) continue;
                    pt.x += pt.vx;
                    pt.y += pt.vy;
                    if (pt.affectedByGravity) pt.vy += 0.28f;
                    pt.vx *= 0.96f;
                    pt.life -= 1f;
                    if (pt.life <= 0f) pt.active = false;
                }

                // Update Space Shooting Star / Meteor (AMOLED Mode)
                if (themeState == 2) {
                    long now = System.currentTimeMillis();
                    if (!meteorActive && now > nextMeteorTime && getWidth() > 0) {
                        meteorActive = true;
                        meteorX = random.nextFloat() * getWidth();
                        meteorY = random.nextFloat() * (getHeight() * 0.42f);
                        float dir = random.nextBoolean() ? 1f : -1f;
                        meteorVX = dir * (14f + random.nextFloat() * 10f);
                        meteorVY = 5f + random.nextFloat() * 6f;
                        meteorLife = 1.0f;
                    } else if (meteorActive) {
                        meteorX += meteorVX;
                        meteorY += meteorVY;
                        meteorLife -= 0.032f;
                        if (meteorLife <= 0f) {
                            meteorActive = false;
                            nextMeteorTime = now + 4000 + random.nextInt(5500);
                        }
                    }
                }

                // Spike Death Check
                tempRect.set(ballX - BALL_RADIUS + 10, ballY - BALL_RADIUS + 10, ballX + BALL_RADIUS - 10, ballY + BALL_RADIUS - 10);
                boolean touchingHazard = false;

                for (int i = 0; i < spikes.size(); i++) {
                    if (RectF.intersects(spikes.get(i), tempRect)) {
                        touchingHazard = true;
                        if (System.currentTimeMillis() >= immunityEndTime) {
                            die(DEATH_SPIKE);
                            return;
                        }
                    }
                }

                // Flyspike (Virus) Animation & Death Check
                for (Flyspike v : flyspikes) {
                    v.rotation += 2.6f;
                    if (Math.hypot(ballX - v.x, ballY - v.y) < BALL_RADIUS + v.radius - 5) {
                        touchingHazard = true;
                        if (System.currentTimeMillis() >= immunityEndTime) {
                            die(DEATH_VIRUS);
                            return;
                        }
                    }
                }

                if (onGround && !touchingHazard) {
                    lastSafeX = ballX;
                    lastSafeY = ballY;
                }

                // Rings Animation & Collection with Golden Burst & Chime SFX
                for (Ring r : rings) {
                    if (!r.collected && Math.hypot(ballX - r.x, ballY - r.y) < BALL_RADIUS + 35) {
                        r.collected = true;
                        score += 1;
                        saveHighScore(score);
                        updateUI();
                        if (soundEngine != null) soundEngine.playRing();
                        spawnParticles(r.x, r.y, 12, Color.parseColor("#FFD700"), 1.25f, false);
                    }
                    r.animTime += 0.085f;
                }

                if (isPortraitMode) {
                    float autoScrollSpeed = 1.5f + (score * 0.05f);
                    if (autoScrollSpeed > 6.0f) autoScrollSpeed = 6.0f;
                    cameraY -= autoScrollSpeed;

                    float desiredCameraY = ballY - (getHeight() / 1.6f);
                    if (desiredCameraY < cameraY) {
                        cameraY += (desiredCameraY - cameraY) * 0.15f;
                    }

                    if (ballY > cameraY + getHeight() + 100) {
                        if (System.currentTimeMillis() < immunityEndTime) {
                            respawnBallSafe();
                        } else {
                            die(DEATH_FALL);
                            return;
                        }
                    }

                    generatePortraitChunks(cameraY - getHeight() - 1000);

                    blocks.removeIf(b -> b.top > cameraY + getHeight() + 500);
                    spikes.removeIf(s -> s.top > cameraY + getHeight() + 500);
                    rings.removeIf(r -> r.y > cameraY + getHeight() + 500);
                    flyspikes.removeIf(v -> v.y > cameraY + getHeight() + 500);
                } else {
                    cameraX = ballX - getWidth() / 3f;

                    if (ballY > 1600) {
                        if (System.currentTimeMillis() < immunityEndTime) {
                            respawnBallSafe();
                        } else {
                            die(DEATH_FALL);
                            return;
                        }
                    }

                    generateLandscapeChunks(cameraX + getWidth() + 1000);
                    blocks.removeIf(b -> b.right < cameraX - 500);
                    spikes.removeIf(s -> s.right < cameraX - 500);
                    rings.removeIf(r -> r.x < cameraX - 500);
                    flyspikes.removeIf(v -> v.x < cameraX - 500);
                }
            }
        }

        private void die(int deathCause) {
            triggerDeathVibration();
            if (soundEngine != null) {
                if (deathCause == DEATH_SPIKE) soundEngine.playSpikeHit();
                else if (deathCause == DEATH_VIRUS) soundEngine.playVirusHit();
                else soundEngine.playFall();
            }
            spawnParticles(ballX, ballY, 16, Color.parseColor("#FF453A"), 1.5f, true);
            lives--;

            if (lives <= 0) {
                lives = 0;
                isGameOver = true;
                isPlaying = false;
                saveHighScore(score);
                updateUI();
                if (soundEngine != null) soundEngine.playGameOver();

                final int finalScore = score;
                new Handler(Looper.getMainLooper()).post(() ->
                        setPillState(PillState.GAME_OVER, finalScore)
                );
            } else {
                immunityEndTime = System.currentTimeMillis() + 3000;
                respawnBallSafe();
                updateUI();
            }
        }

        private void respawnBallSafe() {
            ballX = lastSafeX;
            ballY = lastSafeY - 60;
            ballVX = 0;
            ballVY = 0;
            ballAngularVel = 0;
            ballScaleX = 1f;
            ballScaleY = 1f;

            if (isPortraitMode) {
                cameraY = ballY - (getHeight() / 1.6f);
            } else {
                cameraX = ballX - getWidth() / 3f;
            }
        }

        private void updateUI() {
            final int currentScore = score;
            final int currentLives = lives;
            new Handler(Looper.getMainLooper()).post(() -> {
                tvRingsText.setText(String.format(Locale.getDefault(), "%04d", currentScore));
                tvLivesText.setText(String.format(Locale.getDefault(), "%d", currentLives));
            });
        }

        // =====================================================================
        // REAL-LIFE DYNAMIC PARALLAX ENVIRONMENTS (SUNNY / MOON / DEEP SPACE)
        // =====================================================================
        private void drawParallaxBackground(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            ensureBackgroundShaders(w, h);
            double t = System.currentTimeMillis() / 1000.0;

            if (themeState == 0) {
                // --- LIGHT MODE: SUNNY REAL-LIFE ENVIRONMENT ---
                // 1. Atmospheric Daylight Sky Gradient
                bgPaint.setStyle(Paint.Style.FILL);
                bgPaint.setShader(skyShader);
                canvas.drawRect(0, 0, w, h, bgPaint);
                bgPaint.setShader(null);

                // 2. Radiant Sun with Corona Glow & Soft Sunbeams
                float sunX = w * 0.78f - ((cameraX * 0.008f) % (w * 0.2f));
                float sunY = h * 0.19f;
                float sunR = Math.max(w, h) * 0.36f;

                canvas.save();
                canvas.translate(sunX, sunY);
                bgPaint.setShader(sunHaloShader);
                canvas.drawCircle(0, 0, sunR, bgPaint);
                bgPaint.setShader(null);

                // Subtle Diagonal Sunbeam Shafts
                bgPaint.setColor(Color.parseColor("#18FFF7D6"));
                canvas.rotate(26f);
                canvas.drawRect(-18f, 0f, 22f, h * 1.2f, bgPaint);
                canvas.rotate(14f);
                canvas.drawRect(-10f, 0f, 14f, h * 1.1f, bgPaint);
                canvas.restore();

                // 3. Far & Mid Layered Mountain Silhouettes with Atmospheric Perspective
                drawParallaxMountainRange(canvas, w, h, h * 0.74f, h * 0.18f, 0.03f, 2.3f, Color.parseColor("#7EA9CC"), Color.parseColor("#9BC2DF"));
                drawParallaxMountainRange(canvas, w, h, h * 0.84f, h * 0.14f, 0.065f, 3.7f, Color.parseColor("#548374"), Color.parseColor("#6FA18F"));

                // 4. Photorealistic Volumetric Sunlit Clouds
                drawRealisticClouds(canvas, w, h, t);

            } else if (themeState == 1) {
                // --- DARK MODE: MOON REAL-LIFE ENVIRONMENT ---
                // 1. Deep Nocturnal Twilight Sky Gradient
                bgPaint.setStyle(Paint.Style.FILL);
                bgPaint.setShader(skyShader);
                canvas.drawRect(0, 0, w, h, bgPaint);
                bgPaint.setShader(null);

                // 2. Crisp Starfield in Upper Night Sky
                drawTwinklingStars(canvas, w, h, t);

                // 3. Photorealistic Full Moon with Craters & Silvery Atmospheric Halo
                float moonX = w * 0.78f - ((cameraX * 0.007f) % (w * 0.18f));
                float moonY = h * 0.21f;
                float haloR = Math.max(w, h) * 0.32f;

                canvas.save();
                canvas.translate(moonX, moonY);
                bgPaint.setShader(moonHaloShader);
                canvas.drawCircle(0, 0, haloR, bgPaint);
                bgPaint.setShader(null);
                if (moonBitmap != null) {
                    float halfM = moonBitmap.getWidth() / 2f;
                    canvas.drawBitmap(moonBitmap, -halfM, -halfM, bgPaint);
                }
                canvas.restore();

                // 4. Distant Moonlit Mountain Ranges with Silver Rim Crest
                drawParallaxMountainRange(canvas, w, h, h * 0.76f, h * 0.18f, 0.03f, 1.9f, Color.parseColor("#11213B"), Color.parseColor("#395B85"));
                drawParallaxMountainRange(canvas, w, h, h * 0.86f, h * 0.13f, 0.065f, 4.1f, Color.parseColor("#0A1324"), Color.parseColor("#284366"));

                // 5. Photorealistic Volumetric Moonlit Night Clouds
                drawRealisticClouds(canvas, w, h, t);

            } else {
                // --- AMOLED MODE: REAL-LIFE DEEP SPACE ENVIRONMENT (NO CLOUDS) ---
                // 1. True AMOLED Pure Black Vacuum
                canvas.drawColor(Color.BLACK);

                // 2. Ultra-Faint Deep-Space Milky Way / Cosmic Dust Glow (Deepest Parallax)
                float neb1X = w * 0.24f - ((cameraX * 0.004f) % w);
                float neb1Y = h * 0.32f - ((cameraY * 0.004f) % h);
                canvas.save();
                canvas.translate(neb1X, neb1Y);
                bgPaint.setShader(nebulaShader1);
                canvas.drawCircle(0, 0, Math.max(w, h) * 0.48f, bgPaint);
                canvas.restore();

                float neb2X = w * 0.76f - ((cameraX * 0.006f) % w);
                float neb2Y = h * 0.65f - ((cameraY * 0.006f) % h);
                canvas.save();
                canvas.translate(neb2X, neb2Y);
                bgPaint.setShader(nebulaShader2);
                canvas.drawCircle(0, 0, Math.max(w, h) * 0.40f, bgPaint);
                canvas.restore();
                bgPaint.setShader(null);

                // 3. Multi-Depth Realistic Astronomical Starfield (Far, Mid & Near Parallax Layers)
                drawTwinklingStars(canvas, w, h, t);

                // 4. Distant Spiral Galaxies (Ultra-Slow Deep-Space Parallax)
                if (galaxyBitmap1 != null) {
                    float wrapG1 = w + galaxyBitmap1.getWidth() * 1.8f;
                    float g1x = (w * 0.22f - cameraX * 0.006f) % wrapG1;
                    if (g1x < -galaxyBitmap1.getWidth()) g1x += wrapG1;
                    float g1y = h * 0.24f - ((cameraY * 0.005f) % (h * 0.45f));
                    canvas.drawBitmap(galaxyBitmap1, g1x - galaxyBitmap1.getWidth() / 2f, g1y - galaxyBitmap1.getHeight() / 2f, bgPaint);
                }

                if (galaxyBitmap2 != null) {
                    float wrapG2 = w + galaxyBitmap2.getWidth() * 2.2f;
                    float g2x = (w * 0.62f - cameraX * 0.009f) % wrapG2;
                    if (g2x < -galaxyBitmap2.getWidth()) g2x += wrapG2;
                    float g2y = h * 0.62f - ((cameraY * 0.007f) % (h * 0.5f));
                    canvas.drawBitmap(galaxyBitmap2, g2x - galaxyBitmap2.getWidth() / 2f, g2y - galaxyBitmap2.getHeight() / 2f, bgPaint);
                }

                // 5. Layered Parallax Planets (Far Mars-like Planet -> Mid Ringed Exoplanet -> Near Icy Moon)
                if (marsPlanetBitmap != null) {
                    float wrapM = w * 1.7f + marsPlanetBitmap.getWidth();
                    float mx = (w * 0.16f - cameraX * 0.014f) % wrapM;
                    if (mx < -marsPlanetBitmap.getWidth()) mx += wrapM;
                    float my = h * 0.50f - ((cameraY * 0.010f) % (h * 0.4f));
                    canvas.drawBitmap(marsPlanetBitmap, mx - marsPlanetBitmap.getWidth() / 2f, my - marsPlanetBitmap.getHeight() / 2f, bgPaint);
                }

                if (planetBitmap != null) {
                    float wrapP = w * 1.45f + planetBitmap.getWidth();
                    float px = (w * 0.78f - cameraX * 0.022f) % wrapP;
                    if (px < -planetBitmap.getWidth()) px += wrapP;
                    float py = h * 0.28f - ((cameraY * 0.014f) % (h * 0.35f));
                    canvas.drawBitmap(planetBitmap, px - planetBitmap.getWidth() / 2f, py - planetBitmap.getHeight() / 2f, bgPaint);
                }

                if (iceMoonBitmap != null) {
                    float wrapI = w * 1.9f + iceMoonBitmap.getWidth();
                    float ix = (w * 0.48f - cameraX * 0.038f) % wrapI;
                    if (ix < -iceMoonBitmap.getWidth()) ix += wrapI;
                    float iy = h * 0.18f - ((cameraY * 0.022f) % (h * 0.4f));
                    canvas.drawBitmap(iceMoonBitmap, ix - iceMoonBitmap.getWidth() / 2f, iy - iceMoonBitmap.getHeight() / 2f, bgPaint);
                }

                // 6. Realistic Shooting Star / Meteor Streak
                if (meteorActive && meteorLife > 0f) {
                    int mAlpha = (int) (meteorLife * 235f);
                    bgPaint.setStyle(Paint.Style.STROKE);
                    bgPaint.setStrokeCap(Paint.Cap.ROUND);
                    bgPaint.setStrokeWidth(2.6f);
                    bgPaint.setColor(Color.argb(mAlpha, 215, 238, 255));
                    canvas.drawLine(meteorX, meteorY, meteorX - meteorVX * 4.5f, meteorY - meteorVY * 4.5f, bgPaint);

                    bgPaint.setStyle(Paint.Style.FILL);
                    bgPaint.setColor(Color.argb(mAlpha, 255, 255, 255));
                    canvas.drawCircle(meteorX, meteorY, 2.8f, bgPaint);
                }
            }

            bgPaint.setAlpha(255);
            bgPaint.setShader(null);
        }

        private void drawTwinklingStars(Canvas canvas, int w, int h, double t) {
            bgPaint.setStyle(Paint.Style.FILL);
            float wrapW = Math.max(2000f, w + 200f);
            float wrapH = Math.max(2000f, h + 200f);

            for (int i = 0; i < stars.size(); i++) {
                Star s = stars.get(i);
                float drawX = (s.x - cameraX * s.parallaxSpeed) % wrapW;
                float drawY = (s.y - cameraY * s.parallaxSpeed) % wrapH;
                if (drawX < 0) drawX += wrapW;
                if (drawY < 0) drawY += wrapH;
                if (drawX > w + 10 || drawY > h + 10) continue;

                int currentAlpha = (int) (s.baseAlpha + Math.sin(t * s.twinkleSpeed + s.phase) * s.twinkleRange);
                currentAlpha = Math.max(15, Math.min(255, currentAlpha));

                bgPaint.setColor(s.color);
                bgPaint.setAlpha(currentAlpha);
                canvas.drawCircle(drawX, drawY, s.radius, bgPaint);

                // Subtle photographic telescope diffraction cross on brightest stars
                if (s.hasCrossGlint && currentAlpha > 150) {
                    bgPaint.setAlpha(currentAlpha / 3);
                    float glint = s.radius * 3.8f;
                    bgPaint.setStrokeWidth(1.2f);
                    canvas.drawLine(drawX - glint, drawY, drawX + glint, drawY, bgPaint);
                    canvas.drawLine(drawX, drawY - glint, drawX, drawY + glint, bgPaint);
                }
            }
            bgPaint.setAlpha(255);
        }

        private void drawParallaxMountainRange(Canvas canvas, int w, int h, float baseY, float amp, float parallax, float seed, int fillColor, int rimColor) {
            mountainPath.reset();
            mountainPath.moveTo(-20f, h + 20f);
            int step = Math.max(24, w / 28);
            float camShift = cameraX * parallax;

            for (int x = -20; x <= w + step + 20; x += step) {
                float wx = (x + camShift) * 0.0028f;
                float y = baseY
                        - (float) Math.sin(wx + seed) * (amp * 0.55f)
                        - (float) Math.sin(wx * 2.3f + seed * 1.7f) * (amp * 0.28f)
                        - (float) Math.cos(wx * 4.7f + seed * 0.6f) * (amp * 0.12f);
                mountainPath.lineTo(x, y);
            }
            mountainPath.lineTo(w + 40f, h + 20f);
            mountainPath.close();

            bgPaint.setStyle(Paint.Style.FILL);
            bgPaint.setColor(fillColor);
            canvas.drawPath(mountainPath, bgPaint);

            // Subtle atmospheric crest rim highlight
            bgPaint.setStyle(Paint.Style.STROKE);
            bgPaint.setStrokeWidth(2.5f);
            bgPaint.setColor(rimColor);
            canvas.drawPath(mountainPath, bgPaint);
            bgPaint.setStyle(Paint.Style.FILL);
        }

        private void drawRealisticClouds(Canvas canvas, int w, int h, double t) {
            if (cloudBitmaps == null || cloudBitmaps.length == 0) return;

            float wrapW = Math.max(2400f, w + 700f);
            float skyBandH = Math.max(460f, h * 0.62f);

            for (int i = 0; i < clouds.size(); i++) {
                Cloud cl = clouds.get(i);
                Bitmap bmp = cloudBitmaps[cl.variant % cloudBitmaps.length];
                if (bmp == null) continue;

                float drawW = bmp.getWidth() * cl.scale;
                float drawH = bmp.getHeight() * cl.scale;

                float cx = (float) ((cl.x - cameraX * cl.parallaxSpeed + t * cl.driftSpeed * 18.0) % wrapW);
                if (cx < -drawW) cx += wrapW;

                float cy = cl.y - (isPortraitMode ? (cameraY * cl.parallaxSpeed * 0.25f) % skyBandH : 0f);
                if (cy < -drawH * 0.5f) cy += skyBandH;
                if (cy > h * 0.68f) cy = (cy % (h * 0.55f));

                if (cx > w + drawW * 0.6f || cx + drawW * 0.6f < 0f) continue;

                cloudPaint.setAlpha(cl.alpha);
                tempRect.set(cx - drawW * 0.5f, cy - drawH * 0.5f, cx + drawW * 0.5f, cy + drawH * 0.5f);

                if (cl.flipX) {
                    canvas.save();
                    canvas.scale(-1f, 1f, cx, cy);
                    canvas.drawBitmap(bmp, null, tempRect, cloudPaint);
                    canvas.restore();
                } else {
                    canvas.drawBitmap(bmp, null, tempRect, cloudPaint);
                }
            }
            cloudPaint.setAlpha(255);
        }

        // =====================================================================
        // REAL-LIFE OBJECT RENDERING (3D BRICKS, BALL, SHADOWS, SPIKES, RINGS)
        // =====================================================================
        @Override
        public void draw(@NonNull Canvas canvas) {
            super.draw(canvas);

            synchronized (stateLock) {
                // 1. Draw Real-Life Parallax Environment FIRST
                drawParallaxBackground(canvas);

                canvas.save();

                if (isPortraitMode) canvas.translate(0, -cameraY);
                else canvas.translate(-cameraX, 0);

                // 2. Draw Photorealistic 3D Masonry Bricks
                int topRimColor = themeState == 0 ? Color.parseColor("#88FFE8CC")
                        : (themeState == 1 ? Color.parseColor("#66B8D4FF") : Color.parseColor("#5582DCFF"));
                int outlineColor = themeState == 0 ? Color.parseColor("#883D180C")
                        : (themeState == 1 ? Color.parseColor("#AA090E1A") : Color.parseColor("#CC05070A"));

                for (int i = 0; i < blocks.size(); i++) {
                    RectF b = blocks.get(i);

                    // Soft cast shadow directly beneath block ledge
                    paint.setStyle(Paint.Style.FILL);
                    canvas.save();
                    canvas.translate(b.left, b.bottom);
                    paint.setShader(blockDropShadowShader);
                    canvas.drawRect(0f, 0f, b.width(), 16f, paint);
                    paint.setShader(null);
                    canvas.restore();

                    // High-detail repeating masonry bitmap texture
                    canvas.drawRect(b, brickTilePaint);

                    // Sunlit / Moonlit / Starlit top edge specular catch-light
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(topRimColor);
                    canvas.drawRect(b.left, b.top, b.right, b.top + 3.5f, paint);

                    // Deep ambient-occlusion bottom edge
                    paint.setColor(Color.parseColor("#55000000"));
                    canvas.drawRect(b.left, b.bottom - 4f, b.right, b.bottom, paint);

                    // Crisp subtle architectural border
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(outlineColor);
                    paint.setStrokeWidth(2f);
                    canvas.drawRect(b, paint);
                }

                // 3. Draw Realistic Forged Metallic Spikes (3D Split Facet Lighting)
                for (int i = 0; i < spikes.size(); i++) {
                    RectF s = spikes.get(i);

                    // Base contact shadow on brick
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.parseColor("#55000000"));
                    canvas.drawOval(s.left - 3f, s.bottom - 5f, s.right + 3f, s.bottom + 5f, paint);

                    // Left Lit Brushed-Steel Facet
                    paint.setColor(themeState == 0 ? Color.parseColor("#DCE3EA") : Color.parseColor("#B8C6D6"));
                    spikePath.reset();
                    spikePath.moveTo(s.left, s.bottom);
                    spikePath.lineTo(s.centerX(), s.top);
                    spikePath.lineTo(s.centerX(), s.bottom);
                    spikePath.close();
                    canvas.drawPath(spikePath, paint);

                    // Right Shadowed Gunmetal Facet
                    paint.setColor(themeState == 0 ? Color.parseColor("#596673") : Color.parseColor("#3B4754"));
                    spikeRightFacetPath.reset();
                    spikeRightFacetPath.moveTo(s.centerX(), s.bottom);
                    spikeRightFacetPath.lineTo(s.centerX(), s.top);
                    spikeRightFacetPath.lineTo(s.right, s.bottom);
                    spikeRightFacetPath.close();
                    canvas.drawPath(spikeRightFacetPath, paint);

                    // Razor Warning Crimson Tip
                    paint.setColor(Color.parseColor("#E53935"));
                    spikeTipPath.reset();
                    spikeTipPath.moveTo(s.centerX() - 9f, s.top + 14f);
                    spikeTipPath.lineTo(s.centerX(), s.top);
                    spikeTipPath.lineTo(s.centerX() + 9f, s.top + 14f);
                    spikeTipPath.close();
                    canvas.drawPath(spikeTipPath, paint);

                    // Gleaming Center Ridge Specular Line
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.5f);
                    paint.setColor(Color.parseColor("#CCFFFFFF"));
                    canvas.drawLine(s.centerX(), s.top + 2f, s.centerX(), s.bottom - 2f, paint);
                }

                // 4. Draw Realistic Machined Metallic Flyspikes
                for (int i = 0; i < flyspikes.size(); i++) {
                    Flyspike v = flyspikes.get(i);
                    canvas.save();
                    canvas.translate(v.x, v.y);
                    canvas.rotate(v.rotation);

                    // Secondary Diagonal Machined Blades
                    paint.setStyle(Paint.Style.FILL);
                    for (int k = 0; k < 4; k++) {
                        canvas.rotate(90);
                        paint.setColor(Color.parseColor("#2A3B4D"));
                        canvas.drawRect(-3f, -v.radius + 8f, 3f, 0f, paint);

                        paint.setColor(Color.parseColor("#8CA6C2"));
                        flyspikePath.reset();
                        flyspikePath.moveTo(0f, -v.radius);
                        flyspikePath.lineTo(-7.5f, -v.radius + 11f);
                        flyspikePath.lineTo(0f, -v.radius + 11f);
                        flyspikePath.close();
                        canvas.drawPath(flyspikePath, paint);

                        paint.setColor(Color.parseColor("#1B2836"));
                        flyspikePath.reset();
                        flyspikePath.moveTo(0f, -v.radius);
                        flyspikePath.lineTo(0f, -v.radius + 11f);
                        flyspikePath.lineTo(7.5f, -v.radius + 11f);
                        flyspikePath.close();
                        canvas.drawPath(flyspikePath, paint);
                    }

                    // Primary Forged Cobalt-Steel Spikes
                    canvas.rotate(45);
                    for (int k = 0; k < 4; k++) {
                        canvas.rotate(90);

                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(Color.parseColor("#3B8CE0"));
                        canvas.drawRect(-5.5f, -v.radius + 12f, 0f, 0f, paint);
                        paint.setColor(Color.parseColor("#184578"));
                        canvas.drawRect(0f, -v.radius + 12f, 5.5f, 0f, paint);

                        // Split-lit Razor Spike Head
                        paint.setColor(Color.parseColor("#DCE7F2"));
                        flyspikePath.reset();
                        flyspikePath.moveTo(0f, -v.radius);
                        flyspikePath.lineTo(-10.5f, -v.radius + 15f);
                        flyspikePath.lineTo(0f, -v.radius + 15f);
                        flyspikePath.close();
                        canvas.drawPath(flyspikePath, paint);

                        paint.setColor(Color.parseColor("#263445"));
                        flyspikePath.reset();
                        flyspikePath.moveTo(0f, -v.radius);
                        flyspikePath.lineTo(0f, -v.radius + 15f);
                        flyspikePath.lineTo(10.5f, -v.radius + 15f);
                        flyspikePath.close();
                        canvas.drawPath(flyspikePath, paint);
                    }

                    // 3D Metallic Shaded Central Orb Core
                    canvas.drawCircle(0f, 0f, 13.5f, flyCorePaint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.8f);
                    paint.setColor(Color.parseColor("#880A1929"));
                    canvas.drawCircle(0f, 0f, 13.5f, paint);

                    canvas.restore();
                }

                // 5. Draw Photorealistic 3D Rotating Golden Rings
                for (int i = 0; i < rings.size(); i++) {
                    Ring r = rings.get(i);
                    if (r.collected) continue;

                    float cosVal = (float) Math.cos(r.animTime);
                    float animWidth = Math.abs(cosVal) * 21f + 4.5f;

                    // Soft Golden Ambient Halo
                    canvas.save();
                    canvas.translate(r.x, r.y);
                    canvas.drawCircle(0f, 0f, 48f, ringGlowPaint);
                    canvas.restore();

                    // Metallic Gold Depth Rim (back shadow thickness)
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(11f);
                    paint.setColor(Color.parseColor("#9C6400"));
                    canvas.drawOval(r.x - animWidth + 2.5f, r.y - 34f, r.x + animWidth + 2.5f, r.y + 34f, paint);

                    // Primary Polished Gold Body
                    paint.setStrokeWidth(9f);
                    paint.setColor(Color.parseColor("#FFD233"));
                    canvas.drawOval(r.x - animWidth, r.y - 34f, r.x + animWidth, r.y + 34f, paint);

                    // Bright Sunlit Gold Highlight Arc
                    paint.setStrokeWidth(3.2f);
                    paint.setColor(Color.parseColor("#FFF8CC"));
                    tempRect.set(r.x - animWidth + 1.5f, r.y - 32.5f, r.x + animWidth - 1.5f, r.y + 32.5f);
                    canvas.drawArc(tempRect, -135f, 85f, false, paint);
                }

                // 6. Draw Dynamic Ground Contact Shadow Under Ball
                drawBallContactShadow(canvas);

                // 7. Draw Realistic 3D Rolling Ball with Squash-Stretch & Lighting
                drawRealisticBall(canvas);

                // 8. Draw Impact Dust & Ring Shimmer Particles
                paint.setStyle(Paint.Style.FILL);
                for (int i = 0; i < particles.length; i++) {
                    Particle pt = particles[i];
                    if (!pt.active) continue;
                    float frac = pt.life / pt.maxLife;
                    paint.setColor(pt.color);
                    paint.setAlpha((int) (frac * 220f));
                    canvas.drawCircle(pt.x, pt.y, pt.radius * (0.45f + frac * 0.55f), paint);
                }
                paint.setAlpha(255);

                canvas.restore();
            }
        }

        /**
         * Raycasts downward to find the nearest surface beneath the ball and renders
         * a physically accurate soft contact shadow that widens & fades with altitude.
         */
        private void drawBallContactShadow(Canvas canvas) {
            float nearestSurfaceY = Float.MAX_VALUE;
            float ballBottom = ballY + BALL_RADIUS * ballScaleY;

            for (int i = 0; i < blocks.size(); i++) {
                RectF b = blocks.get(i);
                if (ballX >= b.left - BALL_RADIUS * 0.65f && ballX <= b.right + BALL_RADIUS * 0.65f) {
                    if (b.top >= ballBottom - 10f && b.top < nearestSurfaceY) {
                        nearestSurfaceY = b.top;
                    }
                }
            }

            float dist = nearestSurfaceY - ballBottom;
            if (dist >= -10f && dist < 240f) {
                float norm = Math.max(0f, Math.min(1f, dist / 240f));
                float shadowAlpha = (1f - norm) * (themeState == 0 ? 0.85f : 0.72f);
                float shadowRX = BALL_RADIUS * (0.98f + norm * 0.45f) * ballScaleX;
                float shadowRY = 8.5f * (1f - norm * 0.35f);

                canvas.save();
                canvas.translate(ballX, nearestSurfaceY + 1.5f);
                canvas.scale(shadowRX, shadowRY);
                ballShadowPaint.setAlpha((int) (shadowAlpha * 255f));
                canvas.drawCircle(0f, 0f, 1f, ballShadowPaint);
                ballShadowPaint.setAlpha(255);
                canvas.restore();
            }
        }

        /**
         * Renders a physically rolling 3D glossy sphere with squash-stretch deformation,
         * rotating internal surface texture/seams, fixed directional specular reflection,
         * and environmental bounce rim light.
         */
        private void drawRealisticBall(Canvas canvas) {
            int currentBallAlpha = 255;
            if (System.currentTimeMillis() < immunityEndTime) {
                currentBallAlpha = ((System.currentTimeMillis() / 150) % 2 == 0) ? 105 : 255;
            }

            canvas.save();
            // Anchor squash-stretch slightly toward the bottom contact point for grounded realism
            float anchorShiftY = BALL_RADIUS * (1f - ballScaleY);
            canvas.translate(ballX, ballY + anchorShiftY);
            canvas.scale(ballScaleX, ballScaleY);

            // Clip inside sphere silhouette
            ballClipPath.reset();
            ballClipPath.addCircle(0f, 0f, BALL_RADIUS, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(ballClipPath);

            // A. Base 3D Directional Diffuse Sphere Shading
            ballSpherePaint.setAlpha(currentBallAlpha);
            canvas.drawCircle(0f, 0f, BALL_RADIUS, ballSpherePaint);

            // B. Physically Rotating Surface Markings (shows real rolling spin in motion & mid-air!)
            canvas.save();
            canvas.rotate((float) Math.toDegrees(ballAngle));

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.6f);
            paint.setColor(Color.parseColor("#3B2B0000"));
            paint.setAlpha((int) (currentBallAlpha * 0.32f));
            // Curved molded polymer/rubber ball seam panels
            canvas.drawLine(-BALL_RADIUS, 0f, BALL_RADIUS, 0f, paint);
            tempRect.set(-BALL_RADIUS * 0.58f, -BALL_RADIUS, BALL_RADIUS * 0.58f, BALL_RADIUS);
            canvas.drawOval(tempRect, paint);

            // Subtle glossy highlight along seam edge so spin reads clearly even in dark themes
            paint.setStrokeWidth(1.4f);
            paint.setColor(Color.WHITE);
            paint.setAlpha((int) (currentBallAlpha * 0.24f));
            canvas.drawLine(-BALL_RADIUS, -2.2f, BALL_RADIUS, -2.2f, paint);

            // Tactile molded grip dimples rotating with the ball
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.parseColor("#38FFFFFF"));
            paint.setAlpha((int) (currentBallAlpha * 0.22f));
            canvas.drawCircle(BALL_RADIUS * 0.52f, -BALL_RADIUS * 0.28f, 3.2f, paint);
            canvas.drawCircle(-BALL_RADIUS * 0.52f, BALL_RADIUS * 0.28f, 3.2f, paint);
            canvas.drawCircle(0f, BALL_RADIUS * 0.56f, 2.8f, paint);
            canvas.drawCircle(0f, -BALL_RADIUS * 0.56f, 2.8f, paint);

            canvas.restore(); // End rotation

            // C. Fixed Environmental Specular Reflection (stays locked to Sun/Moon/Starlight)
            ballSpecularPaint.setAlpha(currentBallAlpha);
            canvas.drawCircle(0f, 0f, BALL_RADIUS, ballSpecularPaint);

            // Crisp glossy studio-like pinpoint reflection
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            paint.setAlpha((int) (currentBallAlpha * 0.85f));
            canvas.save();
            canvas.rotate(-32f, -BALL_RADIUS * 0.34f, -BALL_RADIUS * 0.38f);
            tempRect.set(-BALL_RADIUS * 0.50f, -BALL_RADIUS * 0.48f, -BALL_RADIUS * 0.16f, -BALL_RADIUS * 0.26f);
            canvas.drawOval(tempRect, paint);
            canvas.restore();

            // D. Subtle Environmental Bounce Rim Light along Bottom-Right Edge
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.2f);
            int rimCol = themeState == 0 ? Color.parseColor("#66FFE7BA")
                    : (themeState == 1 ? Color.parseColor("#70A6D2FF") : Color.parseColor("#7880DBFF"));
            paint.setColor(rimCol);
            paint.setAlpha((int) (currentBallAlpha * 0.55f));
            tempRect.set(-BALL_RADIUS + 2.5f, -BALL_RADIUS + 2.5f, BALL_RADIUS - 2.5f, BALL_RADIUS - 2.5f);
            canvas.drawArc(tempRect, 18f, 76f, false, paint);

            canvas.restore(); // End sphere clip

            // E. Soft Dark Ambient-Occlusion Silhouette Edge
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f);
            paint.setColor(Color.parseColor("#77140000"));
            paint.setAlpha((int) (currentBallAlpha * 0.65f));
            canvas.drawCircle(0f, 0f, BALL_RADIUS - 0.5f, paint);

            paint.setAlpha(255);
            ballSpherePaint.setAlpha(255);
            ballSpecularPaint.setAlpha(255);
            canvas.restore();
        }

        @SuppressWarnings("BusyWait")
        public void resume() {
            if (isPlaying || isGameOver || modeSelectionOverlay.getVisibility() == View.VISIBLE || currentPillState != PillState.COLLAPSED) {
                return;
            }
            // Restore remaining immunity timer if paused during invincibility
            if (pausedImmunityRemaining > 0) {
                immunityEndTime = System.currentTimeMillis() + pausedImmunityRemaining;
                pausedImmunityRemaining = 0;
            }
            isPlaying = true;
            gameThread = new Thread(() -> {
                while (isPlaying) {
                    update();
                    postInvalidate();
                    try {
                        Thread.sleep(16);
                    } catch (InterruptedException e) {
                        Log.e("MazeBallActivity", "Game thread interrupted", e);
                    }
                }
            });
            gameThread.start();
        }

        public void pause() {
            if (isPlaying) {
                long remaining = immunityEndTime - System.currentTimeMillis();
                pausedImmunityRemaining = Math.max(0, remaining);
            }
            isPlaying = false;
            try {
                if (gameThread != null && gameThread.isAlive() && gameThread != Thread.currentThread()) {
                    gameThread.join();
                }
            } catch (InterruptedException e) {
                Log.e("MazeBallActivity", "Game thread join interrupted", e);
            }
        }
    }
}