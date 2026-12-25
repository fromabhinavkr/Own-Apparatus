package com.abhinav.ownapp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * BreakoutActivity
 * - Unified Morphing Top Smart Pill: smoothly stretches (with elastic overshoot & outline clipping)
 *   into the integrated Paused menu (Play header, Sound/Speed/Vibration icon tiles, Resume Game pill,
 *   Exit button) and Game Over menu (>_< face header, Score/Best + New High Score badge, Retry & Quit).
 * - Compatible directly with your existing activity_breakout.xml (no XML edits required).
 * - Realistic transparent rounded-rectangular glass vessel bricks filled with animated colored liquids,
 *   tumbling crystal shatter physics, cascading liquid droplets, and procedural PCM shatter/splash audio.
 */
@SuppressWarnings("all")
@SuppressLint("SetTextI18n")
public class BreakoutActivity extends AppCompatActivity {

    private static final int PILL_STATE_COLLAPSED = 0;
    private static final int PILL_STATE_PAUSED = 1;
    private static final int PILL_STATE_GAME_OVER = 2;

    private int themeState;
    private int highScore = 0;
    private boolean isVibrationEnabled = true;
    private boolean isMusicEnabled = true;
    private int currentDifficulty = 0;
    private SharedPreferences prefs;

    private RelativeLayout rootLayout;
    private RelativeLayout topHUD;
    private TextView tvScore, tvBestScore, tvTapToStart;
    private LinearLayout scoreContainer;
    private BreakoutEngine gameEngine;

    // Unified Morphing Smart Pill components
    private LinearLayout btnPause;
    private FrameLayout pauseIconContainer;
    private GameIconView pauseIconView;
    private View menuScrim;
    private GradientDrawable pillBackground;
    private GradientDrawable iconBoxBackground;

    private LinearLayout pillHeaderRow;
    private FrameLayout headerTextContainer;
    private TextView tvMenuHeaderTitle;

    // Integrated Pause Menu Body (inside the stretched pill)
    private LinearLayout pauseBodyContainer;
    private FrameLayout tileSound, tileSpeed, tileVibration;
    private GameIconView iconSound, iconSpeed, iconVibration;
    private TextView tvSpeedMiniLabel;

    // Integrated Game Over Menu Body (inside the stretched pill)
    private LinearLayout gameOverBodyContainer;
    private TextView tvPillNewHighScore, tvPillFinalScore, tvPillBestScore;

    // Pill morph state & animation control
    private int pillState = PILL_STATE_COLLAPSED;
    private boolean isPillMorphing = false;
    private boolean wasShowingScoreBeforePause = false;
    private float currentPillCornerRadius = 1000f;
    private ValueAnimator activePillAnimator;
    private ValueAnimator launchTextAnimator;

    // Theme palette tokens
    private int bgColor, textColor, subTextColor;
    private int pillBgColor, boxBgColor, iconColor;
    private int tileOffBgColor, tileOffIconColor, quitPillBgColor, quitPillTextColor;
    private float density = 1f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        setContentView(R.layout.activity_breakout);

        density = getResources().getDisplayMetrics().density;

        rootLayout = findViewById(R.id.breakoutRoot);
        topHUD = findViewById(R.id.topHud);

        if (rootLayout != null) {
            rootLayout.setFitsSystemWindows(false);
        }

        prefs = getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);
        themeState = prefs.getInt("app_theme_state", -1);
        if (themeState == -1) {
            boolean oldDark = prefs.getBoolean(SnakeWidget.PREF_IS_DARK, true);
            themeState = oldDark ? 1 : 0;
        }

        highScore = prefs.getInt("breakout_high_score", 0);
        isVibrationEnabled = prefs.getBoolean("breakout_vibration_enabled", true);
        isMusicEnabled = prefs.getBoolean("breakout_music_enabled", true);
        currentDifficulty = prefs.getInt("breakout_difficulty", 0);

        FrameLayout gameContainer = findViewById(R.id.gameContainer);

        tvScore = findViewById(R.id.tvScore);
        tvBestScore = findViewById(R.id.tvBestScore);
        tvTapToStart = findViewById(R.id.tvTapToStart);
        scoreContainer = findViewById(R.id.scoreContainer);

        // Keep legacy XML full-screen overlays permanently hidden since menus live inside the top pill
        View legacyPauseOverlay = findViewById(R.id.pauseOverlay);
        View legacyGameOverOverlay = findViewById(R.id.gameOverOverlay);
        if (legacyPauseOverlay != null) legacyPauseOverlay.setVisibility(View.GONE);
        if (legacyGameOverOverlay != null) legacyGameOverOverlay.setVisibility(View.GONE);

        btnPause = findViewById(R.id.btnPause);
        pauseIconContainer = findViewById(R.id.pauseIconContainer);
        pauseIconView = new GameIconView(this);
        pauseIconContainer.addView(pauseIconView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        resolveThemeColors();

        rootLayout.setBackgroundColor(bgColor);
        tvTapToStart.setTextColor(textColor);
        tvScore.setTextColor(textColor);
        tvBestScore.setTextColor(subTextColor);
        tvBestScore.setText("Best: " + highScore);

        // Build dimmed backdrop scrim & convert top pill into the unified morphing smart pill
        setupMenuScrim();
        setupUnifiedMorphingPill();

        // Enforce full-bleed matching status & navigation bars across all themes (overrides MainApplication scrim/padding)
        applyFullBleedSystemBars(false);
        getWindow().getDecorView().post(() -> applyFullBleedSystemBars(pillState != PILL_STATE_COLLAPSED));

        // Initialize Breakout game engine with glass vessels & liquid physics
        gameEngine = new BreakoutEngine(this, themeState);
        gameEngine.setVibrationEnabled(isVibrationEnabled);
        gameEngine.setMusicEnabled(isMusicEnabled);
        gameEngine.setDifficulty(currentDifficulty);
        gameContainer.addView(gameEngine);

        // Measure collapsed top HUD height only (never shift bricks when the pill stretches into a menu)
        if (topHUD != null) {
            topHUD.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override
                public void onGlobalLayout() {
                    if (gameEngine != null && pillState == PILL_STATE_COLLAPSED && !isPillMorphing) {
                        gameEngine.setTopHUDHeight(topHUD.getHeight());
                    }
                }
            });
        }

        gameEngine.setGameListener(new BreakoutEngine.GameListener() {
            @Override
            public void onScoreUpdated(int score) {
                tvScore.setText("Score: " + score);
            }

            @Override
            public void onGameOver(int finalScore) {
                boolean isNewBest = false;
                if (finalScore > highScore && finalScore > 0) {
                    highScore = finalScore;
                    prefs.edit().putInt("breakout_high_score", highScore).apply();
                    tvBestScore.setText("Best: " + highScore);
                    isNewBest = true;
                }
                openGameOverMenu(finalScore, isNewBest);
            }

            @Override
            public void onGameStarted() {
                animateCollapsedPillToScore();
            }
        });
    }

    private void resolveThemeColors() {
        if (themeState == 0) {
            bgColor = Color.parseColor("#FFFFFF");
            textColor = Color.parseColor("#1C1C1E");
            subTextColor = Color.parseColor("#6E6E73");
            pillBgColor = Color.parseColor("#E5E5EA");
            boxBgColor = Color.parseColor("#FFFFFF");
            iconColor = Color.parseColor("#1C1C1E");
            tileOffBgColor = Color.parseColor("#D1D1D6");
            tileOffIconColor = Color.parseColor("#6E6E73");
            quitPillBgColor = Color.parseColor("#D1D1D6");
            quitPillTextColor = Color.parseColor("#1C1C1E");
        } else if (themeState == 1) {
            bgColor = Color.parseColor("#1C1C1E");
            textColor = Color.WHITE;
            subTextColor = Color.parseColor("#A0A6B5");
            pillBgColor = Color.parseColor("#2A2E37");
            boxBgColor = Color.parseColor("#D8E2FF");
            iconColor = Color.parseColor("#0B1A33");
            tileOffBgColor = Color.parseColor("#383E4C");
            tileOffIconColor = Color.parseColor("#8A93A6");
            quitPillBgColor = Color.parseColor("#141923");
            quitPillTextColor = Color.WHITE;
        } else {
            bgColor = Color.parseColor("#000000");
            textColor = Color.WHITE;
            subTextColor = Color.parseColor("#A0A6B5");
            pillBgColor = Color.parseColor("#262A33");
            boxBgColor = Color.parseColor("#D8E2FF");
            iconColor = Color.parseColor("#0B1A33");
            tileOffBgColor = Color.parseColor("#343946");
            tileOffIconColor = Color.parseColor("#8A93A6");
            quitPillBgColor = Color.parseColor("#121721");
            quitPillTextColor = Color.WHITE;
        }
    }

    /**
     * Makes the activity truly full-bleed behind the status and navigation bars, disables OS
     * status/nav contrast scrims, removes MainApplication's contentView top padding so the background
     * and menu scrim flow seamlessly behind the status bar, and keeps icons readable in every mode.
     */
    private void applyFullBleedSystemBars(boolean isMenuDimmed) {
        Window window = getWindow();
        if (window == null) return;

        View decorView = window.getDecorView();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(lp);
        }

        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }

        window.setBackgroundDrawable(new ColorDrawable(bgColor));
        decorView.setBackgroundColor(bgColor);

        ViewGroup contentView = findViewById(android.R.id.content);
        if (contentView != null) {
            contentView.setPadding(0, 0, 0, 0);
            contentView.setBackgroundColor(bgColor);
        }
        if (rootLayout != null) {
            rootLayout.setFitsSystemWindows(false);
            rootLayout.setPadding(0, 0, 0, 0);
            rootLayout.setBackgroundColor(bgColor);
        }

        // Replace MainApplication's global padding listener so only topHUD is inset below the status bar
        ViewCompat.setOnApplyWindowInsetsListener(decorView, (v, windowInsets) -> {
            applyTopHudInsets(windowInsets);
            return WindowInsetsCompat.CONSUMED;
        });

        // Apply immediately if root insets are already available, then request a fresh pass
        WindowInsetsCompat existingInsets = ViewCompat.getRootWindowInsets(decorView);
        if (existingInsets != null) {
            applyTopHudInsets(existingInsets);
        }
        ViewCompat.requestApplyInsets(decorView);

        updateSystemBarIconAppearance(isMenuDimmed);
    }

    private void applyTopHudInsets(WindowInsetsCompat windowInsets) {
        if (windowInsets == null) return;
        Insets bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
        ViewGroup content = findViewById(android.R.id.content);
        if (content != null) {
            content.setPadding(0, 0, 0, 0);
        }
        if (topHUD != null) {
            boolean isLandscape = getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            int extraTopGap = isLandscape ? dp(14) : dp(28);
            topHUD.setPadding(
                    bars.left + dp(16),
                    bars.top + extraTopGap,
                    bars.right + dp(16),
                    dp(12)
            );
        }
    }

    private void updateSystemBarIconAppearance(boolean isMenuDimmed) {
        Window window = getWindow();
        if (window == null) return;
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        if (controller != null) {
            boolean useDarkIcons = (themeState == 0) && !isMenuDimmed;
            controller.setAppearanceLightStatusBars(useDarkIcons);
            controller.setAppearanceLightNavigationBars(useDarkIcons);
        }
    }

    /**
     * Injects a smooth dimmed backdrop behind topHUD (using view z-order instead of elevation shadows)
     * so the stretched top pill floats cleanly above the game without any drop shadow.
     */
    private void setupMenuScrim() {
        menuScrim = new View(this);
        menuScrim.setBackgroundColor(Color.parseColor("#A6000000"));
        menuScrim.setVisibility(View.GONE);
        menuScrim.setAlpha(0f);
        menuScrim.setClickable(true);
        menuScrim.setFocusable(true);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            menuScrim.setElevation(0f);
            menuScrim.setTranslationZ(0f);
            if (topHUD != null) {
                topHUD.setElevation(0f);
                topHUD.setTranslationZ(0f);
                topHUD.setStateListAnimator(null);
            }
        }

        RelativeLayout.LayoutParams scrimLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        int topHudIndex = rootLayout.indexOfChild(topHUD);
        if (topHudIndex >= 0) {
            rootLayout.addView(menuScrim, topHudIndex, scrimLp);
        } else {
            rootLayout.addView(menuScrim, scrimLp);
        }

        // Tapping outside the expanded Pause card gently resumes the game
        menuScrim.setOnClickListener(v -> {
            if (pillState == PILL_STATE_PAUSED && !isPillMorphing) {
                closePauseMenuAndResume();
            }
        });
    }

    /**
     * Transforms the existing top smart pill (btnPause) into a unified vertical morphing container
     * that stretches smoothly into both the Pause Menu and Game Over Menu.
     */
    private void setupUnifiedMorphingPill() {
        if (btnPause == null || pauseIconContainer == null) return;

        // Replace XML centerVertical with alignParentTop so topHUD's paddingTop truly pushes
        // the pill (and expanded Pause/Game Over menus) cleanly below the status bar
        if (btnPause.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
            RelativeLayout.LayoutParams pillLp = (RelativeLayout.LayoutParams) btnPause.getLayoutParams();
            pillLp.removeRule(RelativeLayout.CENTER_VERTICAL);
            pillLp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            pillLp.addRule(RelativeLayout.CENTER_HORIZONTAL);
            btnPause.setLayoutParams(pillLp);
        }

        // Capture existing text FrameLayout (second child of btnPause in activity_breakout.xml)
        headerTextContainer = (btnPause.getChildCount() > 1 && btnPause.getChildAt(1) instanceof FrameLayout)
                ? (FrameLayout) btnPause.getChildAt(1)
                : new FrameLayout(this);

        // Detach existing children and wrap them inside a clean horizontal header row
        btnPause.removeAllViews();
        btnPause.setOrientation(LinearLayout.VERTICAL);
        btnPause.setGravity(Gravity.CENTER_HORIZONTAL);
        btnPause.setClipChildren(true);
        btnPause.setClipToPadding(false);

        pillBackground = new GradientDrawable();
        pillBackground.setColor(pillBgColor);
        currentPillCornerRadius = 1000f;
        pillBackground.setCornerRadius(currentPillCornerRadius);
        btnPause.setBackground(pillBackground);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            btnPause.setElevation(0f);
            btnPause.setTranslationZ(0f);
            btnPause.setStateListAnimator(null);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                btnPause.setOutlineSpotShadowColor(Color.TRANSPARENT);
                btnPause.setOutlineAmbientShadowColor(Color.TRANSPARENT);
            }
            btnPause.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    float maxR = Math.min(view.getWidth(), view.getHeight()) / 2f;
                    float r = Math.min(currentPillCornerRadius, maxR);
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
                }
            });
            btnPause.setClipToOutline(true);
        }

        iconBoxBackground = createRoundedRect(boxBgColor, dp(12));
        pauseIconContainer.setBackground(iconBoxBackground);
        pauseIconView.setIcon(GameIconView.ICON_PAUSE, iconColor);

        // 1. Header Row (shared across Collapsed Pill, Paused Menu, and Game Over Menu)
        pillHeaderRow = new LinearLayout(this);
        pillHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        pillHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams headerRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerRowLp.gravity = Gravity.START;
        pillHeaderRow.setLayoutParams(headerRowLp);

        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        pauseIconContainer.setLayoutParams(iconLp);
        pillHeaderRow.addView(pauseIconContainer);

        // Add bold menu title ("Paused" / "Game Over") inside the shared text container
        tvMenuHeaderTitle = new TextView(this);
        tvMenuHeaderTitle.setTextColor(textColor);
        tvMenuHeaderTitle.setTextSize(22f);
        tvMenuHeaderTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvMenuHeaderTitle.setSingleLine(true);
        tvMenuHeaderTitle.setVisibility(View.GONE);
        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.gravity = Gravity.CENTER_VERTICAL;
        headerTextContainer.addView(tvMenuHeaderTitle, titleLp);

        LinearLayout.LayoutParams textContainerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        textContainerLp.setMarginStart(dp(12));
        textContainerLp.gravity = Gravity.CENTER_VERTICAL;
        headerTextContainer.setLayoutParams(textContainerLp);
        pillHeaderRow.addView(headerTextContainer);

        btnPause.addView(pillHeaderRow);

        // 2. Build Integrated Pause Menu Body (matches Image 2)
        pauseBodyContainer = buildPauseMenuBody();
        pauseBodyContainer.setVisibility(View.GONE);
        btnPause.addView(pauseBodyContainer);

        // 3. Build Integrated Game Over Menu Body (matches Image 3, without screenshot)
        gameOverBodyContainer = buildGameOverMenuBody();
        gameOverBodyContainer.setVisibility(View.GONE);
        btnPause.addView(gameOverBodyContainer);

        // Collapsed Pill click -> stretch into Pause Menu
        btnPause.setOnClickListener(v -> {
            if (pillState == PILL_STATE_COLLAPSED && !isPillMorphing && gameEngine != null && !gameEngine.isGameOver()) {
                openPauseMenu();
            }
        });

        // Tapping the top-left icon box while Paused also resumes (or opens Pause when collapsed)
        pauseIconContainer.setOnClickListener(v -> {
            if (isPillMorphing || gameEngine == null) return;
            if (pillState == PILL_STATE_COLLAPSED && !gameEngine.isGameOver()) {
                openPauseMenu();
            } else if (pillState == PILL_STATE_PAUSED) {
                closePauseMenuAndResume();
            }
        });
    }

    /**
     * Builds the integrated Pause menu body inside the stretched top pill:
     * - Row 1: Three rounded setting tiles (Sound/SFX, Speed/Difficulty, Vibration)
     * - Row 2: Wide green "Resume Game" pill + square red Exit icon button
     */
    private LinearLayout buildPauseMenuBody() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = dp(16);
        body.setLayoutParams(bodyLp);

        // --- Row 1: 3 Setting Icon Tiles (Sound | Speed | Vibration) ---
        LinearLayout tilesRow = new LinearLayout(this);
        tilesRow.setOrientation(LinearLayout.HORIZONTAL);
        tilesRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(62)));

        // Tile 1: Sound / Shatter & Splash SFX toggle
        tileSound = createIconTile(0, dp(5));
        iconSound = new GameIconView(this);
        tileSound.addView(iconSound, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        tileSound.setOnClickListener(v -> {
            animateButtonPress(v);
            isMusicEnabled = !isMusicEnabled;
            prefs.edit().putBoolean("breakout_music_enabled", isMusicEnabled).apply();
            if (gameEngine != null) gameEngine.setMusicEnabled(isMusicEnabled);
            refreshPauseSettingTiles();
        });
        tilesRow.addView(tileSound);

        // Tile 2: Speed / Difficulty selector (Speedometer icon + compact Easy/Med/Hard label)
        tileSpeed = createIconTile(dp(5), dp(5));
        LinearLayout speedInner = new LinearLayout(this);
        speedInner.setOrientation(LinearLayout.VERTICAL);
        speedInner.setGravity(Gravity.CENTER);
        iconSpeed = new GameIconView(this);
        speedInner.addView(iconSpeed, new LinearLayout.LayoutParams(dp(34), dp(26)));

        tvSpeedMiniLabel = new TextView(this);
        tvSpeedMiniLabel.setTextSize(11f);
        tvSpeedMiniLabel.setTypeface(Typeface.DEFAULT_BOLD);
        tvSpeedMiniLabel.setGravity(Gravity.CENTER);
        tvSpeedMiniLabel.setSingleLine(true);
        LinearLayout.LayoutParams speedLabelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        speedLabelLp.topMargin = dp(1);
        speedInner.addView(tvSpeedMiniLabel, speedLabelLp);
        tileSpeed.addView(speedInner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tileSpeed.setOnClickListener(v -> {
            animateButtonPress(v);
            currentDifficulty = (currentDifficulty + 1) % 3;
            prefs.edit().putInt("breakout_difficulty", currentDifficulty).apply();
            if (gameEngine != null) gameEngine.setDifficulty(currentDifficulty);
            refreshPauseSettingTiles();
        });
        tilesRow.addView(tileSpeed);

        // Tile 3: Vibration toggle (phone with vibration waves)
        tileVibration = createIconTile(dp(5), 0);
        iconVibration = new GameIconView(this);
        tileVibration.addView(iconVibration, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        tileVibration.setOnClickListener(v -> {
            animateButtonPress(v);
            isVibrationEnabled = !isVibrationEnabled;
            prefs.edit().putBoolean("breakout_vibration_enabled", isVibrationEnabled).apply();
            if (gameEngine != null) gameEngine.setVibrationEnabled(isVibrationEnabled);
            refreshPauseSettingTiles();
        });
        tilesRow.addView(tileVibration);

        body.addView(tilesRow);

        // --- Row 2: Green "Resume Game" Pill + Red Square Exit Icon Button ---
        LinearLayout actionsRow = new LinearLayout(this);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        actionsLp.topMargin = dp(14);
        actionsRow.setLayoutParams(actionsLp);

        TextView btnResumePill = new TextView(this);
        btnResumePill.setText(getString(R.string.resume_game));
        btnResumePill.setTextColor(Color.WHITE);
        btnResumePill.setTextSize(16.5f);
        btnResumePill.setTypeface(Typeface.DEFAULT_BOLD);
        btnResumePill.setGravity(Gravity.CENTER);
        btnResumePill.setBackground(createRoundedRect(Color.parseColor("#22C55E"), dp(27)));
        btnResumePill.setClickable(true);
        btnResumePill.setFocusable(true);
        LinearLayout.LayoutParams resumeLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        resumeLp.setMarginEnd(dp(12));
        btnResumePill.setLayoutParams(resumeLp);
        btnResumePill.setOnClickListener(v -> {
            if (!isPillMorphing) {
                animateButtonPress(v);
                closePauseMenuAndResume();
            }
        });
        actionsRow.addView(btnResumePill);

        FrameLayout btnExitSquare = new FrameLayout(this);
        btnExitSquare.setBackground(createRoundedRect(Color.parseColor("#EF4444"), dp(16)));
        btnExitSquare.setClickable(true);
        btnExitSquare.setFocusable(true);
        btnExitSquare.setLayoutParams(new LinearLayout.LayoutParams(dp(54), dp(54)));
        GameIconView exitIcon = new GameIconView(this);
        exitIcon.setIcon(GameIconView.ICON_EXIT, Color.WHITE);
        btnExitSquare.addView(exitIcon, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        btnExitSquare.setOnClickListener(v -> {
            animateButtonPress(v);
            finish();
        });
        actionsRow.addView(btnExitSquare);

        body.addView(actionsRow);
        refreshPauseSettingTiles();
        return body;
    }

    private FrameLayout createIconTile(int marginStart, int marginEnd) {
        FrameLayout tile = new FrameLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.setMarginStart(marginStart);
        lp.setMarginEnd(marginEnd);
        tile.setLayoutParams(lp);
        tile.setClickable(true);
        tile.setFocusable(true);
        return tile;
    }

    private void refreshPauseSettingTiles() {
        if (tileSound != null && iconSound != null) {
            tileSound.setBackground(createRoundedRect(isMusicEnabled ? boxBgColor : tileOffBgColor, dp(16)));
            iconSound.setIcon(
                    isMusicEnabled ? GameIconView.ICON_SOUND_ON : GameIconView.ICON_SOUND_OFF,
                    isMusicEnabled ? iconColor : tileOffIconColor
            );
        }

        if (tileSpeed != null && iconSpeed != null && tvSpeedMiniLabel != null) {
            String[] speedLabels = {"Easy", "Medium", "Hard"};
            tileSpeed.setBackground(createRoundedRect(boxBgColor, dp(16)));
            iconSpeed.setSpeedLevel(currentDifficulty);
            iconSpeed.setIcon(GameIconView.ICON_SPEED, iconColor);
            tvSpeedMiniLabel.setText(speedLabels[currentDifficulty % speedLabels.length]);
            tvSpeedMiniLabel.setTextColor(iconColor);
        }

        if (tileVibration != null && iconVibration != null) {
            tileVibration.setBackground(createRoundedRect(isVibrationEnabled ? boxBgColor : tileOffBgColor, dp(16)));
            iconVibration.setIcon(
                    isVibrationEnabled ? GameIconView.ICON_VIB_ON : GameIconView.ICON_VIB_OFF,
                    isVibrationEnabled ? iconColor : tileOffIconColor
            );
        }
    }

    /**
     * Builds the integrated Game Over menu body inside the stretched top pill (no screenshot preview):
     * - Optional Gold "NEW HIGH SCORE!" badge
     * - Bold centered "Score: X" + subtle "Best: Y"
     * - Side-by-side blue "Retry" pill and dark "Quit" pill
     */
    private LinearLayout buildGameOverMenuBody() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = dp(14);
        body.setLayoutParams(bodyLp);

        tvPillNewHighScore = new TextView(this);
        tvPillNewHighScore.setText(getString(R.string.new_high_score));
        tvPillNewHighScore.setTextColor(Color.parseColor("#FFD700"));
        tvPillNewHighScore.setTextSize(14f);
        tvPillNewHighScore.setTypeface(Typeface.DEFAULT_BOLD);
        tvPillNewHighScore.setGravity(Gravity.CENTER);
        tvPillNewHighScore.setVisibility(View.GONE);
        LinearLayout.LayoutParams bannerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bannerLp.bottomMargin = dp(4);
        body.addView(tvPillNewHighScore, bannerLp);

        tvPillFinalScore = new TextView(this);
        tvPillFinalScore.setText("Score: 0");
        tvPillFinalScore.setTextColor(textColor);
        tvPillFinalScore.setTextSize(26f);
        tvPillFinalScore.setTypeface(Typeface.DEFAULT_BOLD);
        tvPillFinalScore.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams scoreLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scoreLp.topMargin = dp(4);
        body.addView(tvPillFinalScore, scoreLp);

        tvPillBestScore = new TextView(this);
        tvPillBestScore.setText("Best: " + highScore);
        tvPillBestScore.setTextColor(subTextColor);
        tvPillBestScore.setTextSize(13f);
        tvPillBestScore.setTypeface(Typeface.DEFAULT_BOLD);
        tvPillBestScore.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams bestLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bestLp.topMargin = dp(2);
        bestLp.bottomMargin = dp(18);
        body.addView(tvPillBestScore, bestLp);

        // Bottom Row: Retry (blue pill) + Quit (dark pill)
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        TextView btnRetry = new TextView(this);
        btnRetry.setText("Retry");
        btnRetry.setTextColor(Color.WHITE);
        btnRetry.setTextSize(16f);
        btnRetry.setTypeface(Typeface.DEFAULT_BOLD);
        btnRetry.setGravity(Gravity.CENTER);
        btnRetry.setBackground(createRoundedRect(Color.parseColor("#4A8BFF"), dp(26)));
        btnRetry.setClickable(true);
        btnRetry.setFocusable(true);
        LinearLayout.LayoutParams retryLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        retryLp.setMarginEnd(dp(6));
        btnRetry.setLayoutParams(retryLp);
        btnRetry.setOnClickListener(v -> {
            if (!isPillMorphing) {
                animateButtonPress(v);
                closeGameOverAndRestart();
            }
        });
        btnRow.addView(btnRetry);

        TextView btnQuitPill = new TextView(this);
        btnQuitPill.setText(getString(R.string.quit));
        btnQuitPill.setTextColor(quitPillTextColor);
        btnQuitPill.setTextSize(16f);
        btnQuitPill.setTypeface(Typeface.DEFAULT_BOLD);
        btnQuitPill.setGravity(Gravity.CENTER);
        btnQuitPill.setBackground(createRoundedRect(quitPillBgColor, dp(26)));
        btnQuitPill.setClickable(true);
        btnQuitPill.setFocusable(true);
        LinearLayout.LayoutParams quitLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        quitLp.setMarginStart(dp(6));
        btnQuitPill.setLayoutParams(quitLp);
        btnQuitPill.setOnClickListener(v -> {
            animateButtonPress(v);
            finish();
        });
        btnRow.addView(btnQuitPill);

        body.addView(btnRow);
        return body;
    }

    // =========================================================================
    // TOP PILL STRETCH & MORPH ANIMATIONS (PAUSED / GAME OVER / COLLAPSED)
    // =========================================================================

    private void openPauseMenu() {
        if (gameEngine == null || pillState == PILL_STATE_PAUSED) return;
        gameEngine.pauseGame();
        wasShowingScoreBeforePause = (scoreContainer != null && scoreContainer.getVisibility() == View.VISIBLE);
        refreshPauseSettingTiles();
        expandPillToMenu(PILL_STATE_PAUSED);
    }

    private void closePauseMenuAndResume() {
        collapsePillToBar(false, () -> {
            if (gameEngine != null && !gameEngine.isGameOver()) {
                gameEngine.resumeGame();
            }
        });
    }

    private void openGameOverMenu(int finalScore, boolean isNewHighScore) {
        if (tvPillFinalScore != null) tvPillFinalScore.setText("Score: " + finalScore);
        if (tvPillBestScore != null) tvPillBestScore.setText("Best: " + highScore);
        if (tvPillNewHighScore != null) {
            tvPillNewHighScore.setVisibility(isNewHighScore ? View.VISIBLE : View.GONE);
        }
        expandPillToMenu(PILL_STATE_GAME_OVER);
    }

    private void closeGameOverAndRestart() {
        tvScore.setText("Score: 0");
        tvBestScore.setText("Best: " + highScore);
        if (tvPillNewHighScore != null) tvPillNewHighScore.setVisibility(View.GONE);
        collapsePillToBar(true, () -> {
            if (gameEngine != null) {
                gameEngine.resetGame();
            }
        });
    }

    /**
     * Smoothly stretches the top pill outward & downward into either the Paused card or Game Over card.
     */
    private void expandPillToMenu(int targetState) {
        if (btnPause == null) return;
        cancelActivePillAnimators();

        isPillMorphing = true;
        pillState = targetState;

        final boolean isPause = (targetState == PILL_STATE_PAUSED);
        final View targetBody = isPause ? pauseBodyContainer : gameOverBodyContainer;
        final View otherBody = isPause ? gameOverBodyContainer : pauseBodyContainer;

        // 1. Capture exact starting dimensions of the collapsed pill
        final int startW = btnPause.getWidth() > 0 ? btnPause.getWidth() : dp(170);
        final int startH = btnPause.getHeight() > 0 ? btnPause.getHeight() : dp(50);
        final float startRadius = startH / 2f;
        final float targetRadius = dp(28);

        final int startPadL = dp(6), startPadT = dp(6), startPadR = dp(22), startPadB = dp(6);
        final int targetPadL = dp(18), targetPadT = dp(18), targetPadR = dp(18), targetPadB = dp(18);
        final int startIconSize = dp(38);
        final int targetIconSize = dp(44);
        final float startIconRadius = dp(12);
        final float targetIconRadius = dp(14);

        // 2. Compute responsive target width for both Portrait and Landscape
        int availW = rootLayout.getWidth() > 0 ? rootLayout.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int availH = rootLayout.getHeight() > 0 ? rootLayout.getHeight() : getResources().getDisplayMetrics().heightPixels;
        boolean isLandscape = availW > availH;
        final int targetW = isLandscape
                ? Math.min(availW - dp(80), dp(350))
                : Math.min(availW - dp(40), dp(344));

        // 3. Measure exact target expanded height off-frame
        tvTapToStart.setVisibility(View.GONE);
        scoreContainer.setVisibility(View.GONE);
        tvMenuHeaderTitle.setText(isPause ? "Paused" : "Game Over");
        tvMenuHeaderTitle.setVisibility(View.VISIBLE);
        tvMenuHeaderTitle.setAlpha(0f);

        otherBody.setVisibility(View.GONE);
        targetBody.setVisibility(View.VISIBLE);
        targetBody.setAlpha(0f);
        targetBody.setScaleX(0.94f);
        targetBody.setScaleY(0.94f);

        btnPause.setPadding(targetPadL, targetPadT, targetPadR, targetPadB);
        setIconBoxSize(targetIconSize, targetIconRadius);

        btnPause.measure(
                View.MeasureSpec.makeMeasureSpec(targetW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(availH, View.MeasureSpec.AT_MOST)
        );
        final int targetH = btnPause.getMeasuredHeight();

        // 4. Restore starting layout right before frame 0 so there is zero visual pop
        btnPause.setPadding(startPadL, startPadT, startPadR, startPadB);
        setIconBoxSize(startIconSize, startIconRadius);
        ViewGroup.LayoutParams lpInit = btnPause.getLayoutParams();
        lpInit.width = startW;
        lpInit.height = startH;
        btnPause.setLayoutParams(lpInit);

        // Switch top-left icon box symbol with a crisp spring scale pop
        pauseIconView.setIcon(isPause ? GameIconView.ICON_PLAY : GameIconView.ICON_GAME_OVER, iconColor);
        pauseIconView.setScaleX(0.55f);
        pauseIconView.setScaleY(0.55f);
        pauseIconView.animate().scaleX(1f).scaleY(1f).setDuration(300)
                .setInterpolator(new OvershootInterpolator(1.6f)).start();

        // Fade in dark backdrop scrim behind the pill
        if (menuScrim != null) {
            menuScrim.animate().cancel();
            menuScrim.setVisibility(View.VISIBLE);
            menuScrim.animate().alpha(1f).setDuration(280).start();
        }
        updateSystemBarIconAppearance(true);

        // 5. Run elastic stretch ValueAnimator
        final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(380);
        animator.setInterpolator(new OvershootInterpolator(0.72f));
        animator.addUpdateListener(anim -> {
            float rawT = (Float) anim.getAnimatedValue();
            float clampedT = Math.max(0f, Math.min(1f, rawT));

            int curW = Math.max(startW / 2, Math.round(startW + (targetW - startW) * rawT));
            int curH = Math.max(startH / 2, Math.round(startH + (targetH - startH) * rawT));

            ViewGroup.LayoutParams lp = btnPause.getLayoutParams();
            lp.width = curW;
            lp.height = curH;
            btnPause.setLayoutParams(lp);

            currentPillCornerRadius = startRadius + (targetRadius - startRadius) * clampedT;
            pillBackground.setCornerRadius(currentPillCornerRadius);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                btnPause.invalidateOutline();
            }

            btnPause.setPadding(
                    Math.round(startPadL + (targetPadL - startPadL) * clampedT),
                    Math.round(startPadT + (targetPadT - startPadT) * clampedT),
                    Math.round(startPadR + (targetPadR - startPadR) * clampedT),
                    Math.round(startPadB + (targetPadB - startPadB) * clampedT)
            );

            int curIconSize = Math.round(startIconSize + (targetIconSize - startIconSize) * clampedT);
            float curIconR = startIconRadius + (targetIconRadius - startIconRadius) * clampedT;
            setIconBoxSize(curIconSize, curIconR);

            // Fade header title & menu controls smoothly as the pill opens up
            float titleAlpha = Math.max(0f, Math.min(1f, (clampedT - 0.12f) / 0.50f));
            tvMenuHeaderTitle.setAlpha(titleAlpha);

            float bodyAlpha = Math.max(0f, Math.min(1f, (clampedT - 0.28f) / 0.65f));
            targetBody.setAlpha(bodyAlpha);
            float bodyScale = 0.94f + 0.06f * bodyAlpha;
            targetBody.setScaleX(bodyScale);
            targetBody.setScaleY(bodyScale);
        });

        animator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelled) return;
                ViewGroup.LayoutParams lp = btnPause.getLayoutParams();
                lp.width = targetW;
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                btnPause.setLayoutParams(lp);

                btnPause.setPadding(targetPadL, targetPadT, targetPadR, targetPadB);
                setIconBoxSize(targetIconSize, targetIconRadius);

                currentPillCornerRadius = targetRadius;
                pillBackground.setCornerRadius(currentPillCornerRadius);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    btnPause.invalidateOutline();
                }

                tvMenuHeaderTitle.setAlpha(1f);
                targetBody.setAlpha(1f);
                targetBody.setScaleX(1f);
                targetBody.setScaleY(1f);

                isPillMorphing = false;
                activePillAnimator = null;
            }
        });

        activePillAnimator = animator;
        animator.start();
    }

    /**
     * Smoothly collapses the stretched Pause or Game Over card back into the compact top smart pill.
     *
     * @param forceTapToLaunch true when restarting from Game Over; false to restore prior score/hint state
     * @param onCollapsed      optional callback executed once the pill finishes collapsing
     */
    private void collapsePillToBar(final boolean forceTapToLaunch, final Runnable onCollapsed) {
        if (btnPause == null) {
            if (onCollapsed != null) onCollapsed.run();
            return;
        }
        cancelActivePillAnimators();

        isPillMorphing = true;
        final boolean isPause = (pillState == PILL_STATE_PAUSED);
        final View activeBody = isPause ? pauseBodyContainer : gameOverBodyContainer;
        final boolean showScoreAfterCollapse = !forceTapToLaunch && wasShowingScoreBeforePause;
        final View targetTextView = showScoreAfterCollapse ? scoreContainer : tvTapToStart;

        // 1. Capture exact starting expanded dimensions
        final int startW = btnPause.getWidth() > 0 ? btnPause.getWidth() : dp(340);
        final int startH = btnPause.getHeight() > 0 ? btnPause.getHeight() : dp(200);
        final float startRadius = currentPillCornerRadius;

        final int startPadL = dp(18), startPadT = dp(18), startPadR = dp(18), startPadB = dp(18);
        final int targetPadL = dp(6), targetPadT = dp(6), targetPadR = dp(22), targetPadB = dp(6);
        final int startIconSize = dp(44);
        final int targetIconSize = dp(38);
        final float startIconRadius = dp(14);
        final float targetIconRadius = dp(12);

        // 2. Measure exact collapsed pill dimensions off-frame
        pauseBodyContainer.setVisibility(View.GONE);
        gameOverBodyContainer.setVisibility(View.GONE);
        tvMenuHeaderTitle.setVisibility(View.GONE);

        if (showScoreAfterCollapse) {
            tvTapToStart.setVisibility(View.GONE);
            scoreContainer.setVisibility(View.VISIBLE);
            scoreContainer.setAlpha(0f);
        } else {
            scoreContainer.setVisibility(View.GONE);
            tvTapToStart.setText(R.string.tap_to_launch);
            tvTapToStart.setVisibility(View.VISIBLE);
            tvTapToStart.setAlpha(0f);
        }

        btnPause.setPadding(targetPadL, targetPadT, targetPadR, targetPadB);
        setIconBoxSize(targetIconSize, targetIconRadius);

        View parent = (View) btnPause.getParent();
        int parentW = (parent != null && parent.getWidth() > 0)
                ? parent.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int parentH = (parent != null && parent.getHeight() > 0)
                ? parent.getHeight() : getResources().getDisplayMetrics().heightPixels;

        btnPause.measure(
                View.MeasureSpec.makeMeasureSpec(parentW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(parentH, View.MeasureSpec.AT_MOST)
        );
        final int targetW = btnPause.getMeasuredWidth();
        final int targetH = btnPause.getMeasuredHeight();
        final float targetRadius = targetH / 2f;

        // 3. Restore starting expanded layout right before frame 0 so there is zero jump
        if (activeBody != null) {
            activeBody.setVisibility(View.VISIBLE);
            activeBody.setAlpha(1f);
            activeBody.setScaleX(1f);
            activeBody.setScaleY(1f);
        }
        tvMenuHeaderTitle.setVisibility(View.VISIBLE);
        tvMenuHeaderTitle.setAlpha(1f);

        btnPause.setPadding(startPadL, startPadT, startPadR, startPadB);
        setIconBoxSize(startIconSize, startIconRadius);
        ViewGroup.LayoutParams lpInit = btnPause.getLayoutParams();
        lpInit.width = startW;
        lpInit.height = startH;
        btnPause.setLayoutParams(lpInit);

        // Switch top-left icon back to Pause bars with a subtle spring pop
        pauseIconView.setIcon(GameIconView.ICON_PAUSE, iconColor);
        pauseIconView.setScaleX(0.55f);
        pauseIconView.setScaleY(0.55f);
        pauseIconView.animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(new OvershootInterpolator(1.5f)).start();

        // Fade out backdrop scrim and restore system bar icon tinting
        if (menuScrim != null) {
            menuScrim.animate().cancel();
            menuScrim.animate().alpha(0f).setDuration(250)
                    .withEndAction(() -> menuScrim.setVisibility(View.GONE)).start();
        }
        updateSystemBarIconAppearance(false);

        // 4. Animate smoothly back down into the compact smart pill
        final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(300);
        animator.setInterpolator(new DecelerateInterpolator(1.5f));
        animator.addUpdateListener(anim -> {
            float rawT = (Float) anim.getAnimatedValue();
            float clampedT = Math.max(0f, Math.min(1f, rawT));

            int curW = Math.max(targetW / 2, Math.round(startW + (targetW - startW) * rawT));
            int curH = Math.max(targetH / 2, Math.round(startH + (targetH - startH) * rawT));

            ViewGroup.LayoutParams lp = btnPause.getLayoutParams();
            lp.width = curW;
            lp.height = curH;
            btnPause.setLayoutParams(lp);

            currentPillCornerRadius = startRadius + (targetRadius - startRadius) * clampedT;
            pillBackground.setCornerRadius(currentPillCornerRadius);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                btnPause.invalidateOutline();
            }

            btnPause.setPadding(
                    Math.round(startPadL + (targetPadL - startPadL) * clampedT),
                    Math.round(startPadT + (targetPadT - startPadT) * clampedT),
                    Math.round(startPadR + (targetPadR - startPadR) * clampedT),
                    Math.round(startPadB + (targetPadB - startPadB) * clampedT)
            );

            int curIconSize = Math.round(startIconSize + (targetIconSize - startIconSize) * clampedT);
            float curIconR = startIconRadius + (targetIconRadius - startIconRadius) * clampedT;
            setIconBoxSize(curIconSize, curIconR);

            // Fade out menu content early, then fade in Score / Tap to Launch cleanly with zero overlap
            float titleAlpha = Math.max(0f, Math.min(1f, 1f - (clampedT / 0.32f)));
            tvMenuHeaderTitle.setAlpha(titleAlpha);

            if (activeBody != null) {
                float bodyAlpha = Math.max(0f, Math.min(1f, 1f - (clampedT / 0.38f)));
                activeBody.setAlpha(bodyAlpha);
                float bodyScale = 0.94f + 0.06f * bodyAlpha;
                activeBody.setScaleX(bodyScale);
                activeBody.setScaleY(bodyScale);
            }

            float textAlpha = Math.max(0f, Math.min(1f, (clampedT - 0.55f) / 0.45f));
            targetTextView.setAlpha(textAlpha);
        });

        animator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelled) return;
                ViewGroup.LayoutParams lp = btnPause.getLayoutParams();
                lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                btnPause.setLayoutParams(lp);

                btnPause.setPadding(targetPadL, targetPadT, targetPadR, targetPadB);
                setIconBoxSize(targetIconSize, targetIconRadius);

                currentPillCornerRadius = 1000f;
                pillBackground.setCornerRadius(currentPillCornerRadius);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    btnPause.invalidateOutline();
                }

                pauseBodyContainer.setVisibility(View.GONE);
                gameOverBodyContainer.setVisibility(View.GONE);
                tvMenuHeaderTitle.setVisibility(View.GONE);
                tvMenuHeaderTitle.setAlpha(1f);

                if (showScoreAfterCollapse) {
                    tvTapToStart.setVisibility(View.GONE);
                    tvTapToStart.setAlpha(1f);
                    scoreContainer.setVisibility(View.VISIBLE);
                    scoreContainer.setAlpha(1f);
                } else {
                    scoreContainer.setVisibility(View.GONE);
                    scoreContainer.setAlpha(1f);
                    tvTapToStart.setText(R.string.tap_to_launch);
                    tvTapToStart.setVisibility(View.VISIBLE);
                    tvTapToStart.setAlpha(1f);
                }

                pillState = PILL_STATE_COLLAPSED;
                isPillMorphing = false;
                activePillAnimator = null;

                if (onCollapsed != null) {
                    onCollapsed.run();
                }
            }
        });

        activePillAnimator = animator;
        animator.start();
    }

    /**
     * Smoothly morphs the collapsed "Tap to Launch" pill into the live Score / Best readout
     * when the player launches the ball.
     */
    private void animateCollapsedPillToScore() {
        if (btnPause == null || tvTapToStart == null || scoreContainer == null) return;
        if (tvTapToStart.getVisibility() != View.VISIBLE) return;
        if (pillState != PILL_STATE_COLLAPSED || isPillMorphing) return;

        cancelActivePillAnimators();

        final int startWidth = btnPause.getWidth();
        if (startWidth <= 0) {
            tvTapToStart.setVisibility(View.GONE);
            scoreContainer.setVisibility(View.VISIBLE);
            scoreContainer.setAlpha(1f);
            return;
        }

        tvTapToStart.setVisibility(View.GONE);
        scoreContainer.setVisibility(View.VISIBLE);
        scoreContainer.setAlpha(1f);

        View parent = (View) btnPause.getParent();
        int parentW = (parent != null && parent.getWidth() > 0)
                ? parent.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int parentH = (parent != null && parent.getHeight() > 0)
                ? parent.getHeight() : getResources().getDisplayMetrics().heightPixels;

        btnPause.measure(
                View.MeasureSpec.makeMeasureSpec(parentW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(parentH, View.MeasureSpec.AT_MOST)
        );
        final int targetWidth = btnPause.getMeasuredWidth();

        tvTapToStart.setVisibility(View.VISIBLE);
        tvTapToStart.setAlpha(1f);
        scoreContainer.setVisibility(View.GONE);
        scoreContainer.setAlpha(1f);

        final String tapStr = getString(R.string.tap_to_launch);
        final String curScoreStr = tvScore.getText().length() > 0 ? tvScore.getText().toString() : "Score: 0";
        final String bestScoreStr = tvBestScore.getText().toString();

        ValueAnimator widthAnimator = ValueAnimator.ofInt(startWidth, targetWidth);
        widthAnimator.addUpdateListener(animation -> {
            ViewGroup.LayoutParams lp = btnPause.getLayoutParams();
            lp.width = (Integer) animation.getAnimatedValue();
            btnPause.setLayoutParams(lp);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                btnPause.invalidateOutline();
            }
        });
        widthAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelled) return;
                ViewGroup.LayoutParams lp = btnPause.getLayoutParams();
                lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                btnPause.setLayoutParams(lp);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    btnPause.invalidateOutline();
                }
                activePillAnimator = null;
            }
        });
        widthAnimator.setDuration(400);
        widthAnimator.setInterpolator(new DecelerateInterpolator());

        ValueAnimator textAnimator = ValueAnimator.ofFloat(0f, 1f);
        textAnimator.addUpdateListener(anim -> {
            float fraction = anim.getAnimatedFraction();
            if (fraction < 0.4f) {
                float eraseFraction = 1f - (fraction / 0.4f);
                int end = Math.max(0, Math.min(tapStr.length(), (int) (tapStr.length() * eraseFraction)));
                tvTapToStart.setText(tapStr.substring(0, end));
            } else {
                if (tvTapToStart.getVisibility() == View.VISIBLE) {
                    tvTapToStart.setVisibility(View.GONE);
                    scoreContainer.setVisibility(View.VISIBLE);
                    scoreContainer.setAlpha(1f);
                }
                float typeFraction = (fraction - 0.4f) / 0.6f;
                int sEnd = Math.max(0, Math.min(curScoreStr.length(), (int) (curScoreStr.length() * typeFraction)));
                int bEnd = Math.max(0, Math.min(bestScoreStr.length(), (int) (bestScoreStr.length() * typeFraction)));
                tvScore.setText(curScoreStr.substring(0, sEnd));
                tvBestScore.setText(bestScoreStr.substring(0, bEnd));
            }
        });
        textAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                tvScore.setText(curScoreStr);
                tvBestScore.setText(bestScoreStr);
                tvTapToStart.setText(tapStr);
                if (!cancelled) {
                    tvTapToStart.setVisibility(View.GONE);
                    scoreContainer.setVisibility(View.VISIBLE);
                    scoreContainer.setAlpha(1f);
                }
                launchTextAnimator = null;
            }
        });
        textAnimator.setDuration(400);

        activePillAnimator = widthAnimator;
        launchTextAnimator = textAnimator;
        widthAnimator.start();
        textAnimator.start();
    }

    private void setIconBoxSize(int sizePx, float cornerRadiusPx) {
        if (pauseIconContainer != null) {
            ViewGroup.LayoutParams lp = pauseIconContainer.getLayoutParams();
            if (lp != null) {
                lp.width = sizePx;
                lp.height = sizePx;
                pauseIconContainer.setLayoutParams(lp);
            }
        }
        if (iconBoxBackground != null) {
            iconBoxBackground.setCornerRadius(cornerRadiusPx);
        }
    }

    private void cancelActivePillAnimators() {
        if (activePillAnimator != null) {
            activePillAnimator.cancel();
            activePillAnimator = null;
        }
        if (launchTextAnimator != null) {
            launchTextAnimator.cancel();
            launchTextAnimator = null;
        }
        if (pauseIconView != null) {
            pauseIconView.animate().cancel();
        }
    }

    private void animateButtonPress(View view) {
        if (view == null) return;
        view.animate().cancel();
        view.animate()
                .scaleX(0.92f)
                .scaleY(0.92f)
                .setDuration(75)
                .withEndAction(() -> view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(150)
                        .setInterpolator(new OvershootInterpolator(2.0f))
                        .start())
                .start();
    }

    private int dp(int value) {
        return Math.round(value * density);
    }

    private GradientDrawable createRoundedRect(int color, float cornerRadiusPx) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(cornerRadiusPx);
        return shape;
    }

    @Override
    public void onBackPressed() {
        if (pillState == PILL_STATE_GAME_OVER || pillState == PILL_STATE_PAUSED) {
            finish();
            return;
        }
        if (gameEngine != null && gameEngine.isPlaying() && !gameEngine.isGameOver()
                && pillState == PILL_STATE_COLLAPSED && !isPillMorphing) {
            openPauseMenu();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (getWindow() != null) {
            getWindow().getDecorView().post(() -> applyFullBleedSystemBars(pillState != PILL_STATE_COLLAPSED));
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyFullBleedSystemBars(pillState != PILL_STATE_COLLAPSED);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (gameEngine != null && gameEngine.isPlaying() && !gameEngine.isGameOver()
                && pillState == PILL_STATE_COLLAPSED && !isPillMorphing) {
            openPauseMenu();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelActivePillAnimators();
        if (gameEngine != null) {
            gameEngine.releaseResources();
        }
    }

    // =========================================================================
    // CUSTOM VECTOR ICON VIEW FOR SMART PILL, PAUSE TILES & GAME OVER FACE
    // =========================================================================
    public static class GameIconView extends View {
        public static final int ICON_PAUSE = 0;
        public static final int ICON_PLAY = 1;
        public static final int ICON_GAME_OVER = 2;
        public static final int ICON_SOUND_ON = 3;
        public static final int ICON_SOUND_OFF = 4;
        public static final int ICON_VIB_ON = 5;
        public static final int ICON_VIB_OFF = 6;
        public static final int ICON_SPEED = 7;
        public static final int ICON_EXIT = 8;

        private int iconType = ICON_PAUSE;
        private int speedLevel = 0; // 0 = Easy, 1 = Medium, 2 = Hard
        private Paint paint;
        private final Path reusablePath = new Path();
        private final RectF reusableRect = new RectF();

        public GameIconView(Context context) {
            super(context);
            init();
        }

        private void init() {
            paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        public void setIcon(int type, int color) {
            this.iconType = type;
            paint.setColor(color);
            invalidate();
        }

        public void setSpeedLevel(int level) {
            this.speedLevel = Math.max(0, Math.min(2, level));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float cx = w / 2f;
            float cy = h / 2f;
            float u = Math.min(w, h) / 24f; // normalized 24x24 icon coordinate unit

            switch (iconType) {
                case ICON_PAUSE: {
                    paint.setStyle(Paint.Style.FILL);
                    reusableRect.set(cx - 4.2f * u, cy - 5.2f * u, cx - 1.3f * u, cy + 5.2f * u);
                    canvas.drawRoundRect(reusableRect, 1.4f * u, 1.4f * u, paint);
                    reusableRect.set(cx + 1.3f * u, cy - 5.2f * u, cx + 4.2f * u, cy + 5.2f * u);
                    canvas.drawRoundRect(reusableRect, 1.4f * u, 1.4f * u, paint);
                    break;
                }

                case ICON_PLAY: {
                    paint.setStyle(Paint.Style.FILL);
                    reusablePath.reset();
                    reusablePath.moveTo(cx - 2.6f * u, cy - 4.8f * u);
                    reusablePath.lineTo(cx + 4.4f * u, cy);
                    reusablePath.lineTo(cx - 2.6f * u, cy + 4.8f * u);
                    reusablePath.close();
                    canvas.drawPath(reusablePath, paint);
                    break;
                }

                case ICON_GAME_OVER: {
                    // Dizzy >_< eyes + wavy squiggle mouth (matching Image 3)
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.9f * u);

                    // Left eye '>'
                    reusablePath.reset();
                    reusablePath.moveTo(cx - 6.8f * u, cy - 4.6f * u);
                    reusablePath.lineTo(cx - 2.4f * u, cy - 2.3f * u);
                    reusablePath.lineTo(cx - 6.8f * u, cy - 0.1f * u);
                    canvas.drawPath(reusablePath, paint);

                    // Right eye '<'
                    reusablePath.reset();
                    reusablePath.moveTo(cx + 6.8f * u, cy - 4.6f * u);
                    reusablePath.lineTo(cx + 2.4f * u, cy - 2.3f * u);
                    reusablePath.lineTo(cx + 6.8f * u, cy - 0.1f * u);
                    canvas.drawPath(reusablePath, paint);

                    // Squiggly mouth
                    reusablePath.reset();
                    reusablePath.moveTo(cx - 6.0f * u, cy + 4.6f * u);
                    reusablePath.lineTo(cx - 3.6f * u, cy + 2.8f * u);
                    reusablePath.lineTo(cx - 1.2f * u, cy + 4.6f * u);
                    reusablePath.lineTo(cx + 1.2f * u, cy + 2.8f * u);
                    reusablePath.lineTo(cx + 3.6f * u, cy + 4.6f * u);
                    reusablePath.lineTo(cx + 6.0f * u, cy + 2.8f * u);
                    canvas.drawPath(reusablePath, paint);
                    break;
                }

                case ICON_SOUND_ON:
                case ICON_SOUND_OFF: {
                    // Solid speaker cone
                    paint.setStyle(Paint.Style.FILL);
                    reusablePath.reset();
                    reusablePath.moveTo(cx - 6.2f * u, cy - 2.3f * u);
                    reusablePath.lineTo(cx - 3.1f * u, cy - 2.3f * u);
                    reusablePath.lineTo(cx + 0.8f * u, cy - 5.6f * u);
                    reusablePath.lineTo(cx + 0.8f * u, cy + 5.6f * u);
                    reusablePath.lineTo(cx - 3.1f * u, cy + 2.3f * u);
                    reusablePath.lineTo(cx - 6.2f * u, cy + 2.3f * u);
                    reusablePath.close();
                    canvas.drawPath(reusablePath, paint);

                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.6f * u);
                    if (iconType == ICON_SOUND_ON) {
                        reusableRect.set(cx - 0.4f * u, cy - 3.1f * u, cx + 4.0f * u, cy + 3.1f * u);
                        canvas.drawArc(reusableRect, -50f, 100f, false, paint);
                        reusableRect.set(cx + 0.4f * u, cy - 5.3f * u, cx + 6.6f * u, cy + 5.3f * u);
                        canvas.drawArc(reusableRect, -52f, 104f, false, paint);
                    } else {
                        // Crisp mute 'X'
                        canvas.drawLine(cx + 3.0f * u, cy - 2.4f * u, cx + 7.2f * u, cy + 2.4f * u, paint);
                        canvas.drawLine(cx + 7.2f * u, cy - 2.4f * u, cx + 3.0f * u, cy + 2.4f * u, paint);
                    }
                    break;
                }

                case ICON_VIB_ON:
                case ICON_VIB_OFF: {
                    // Phone body outline
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.65f * u);
                    reusableRect.set(cx - 3.2f * u, cy - 5.8f * u, cx + 3.2f * u, cy + 5.8f * u);
                    canvas.drawRoundRect(reusableRect, 1.5f * u, 1.5f * u, paint);

                    // Subtle speaker/home bar inside phone
                    canvas.drawLine(cx - 1.1f * u, cy + 3.6f * u, cx + 1.1f * u, cy + 3.6f * u, paint);

                    if (iconType == ICON_VIB_ON) {
                        // Left & right vibration wave bars (matching Image 2's 3rd tile)
                        canvas.drawLine(cx - 5.4f * u, cy - 3.6f * u, cx - 5.4f * u, cy + 3.6f * u, paint);
                        canvas.drawLine(cx - 7.5f * u, cy - 1.9f * u, cx - 7.5f * u, cy + 1.9f * u, paint);
                        canvas.drawLine(cx + 5.4f * u, cy - 3.6f * u, cx + 5.4f * u, cy + 3.6f * u, paint);
                        canvas.drawLine(cx + 7.5f * u, cy - 1.9f * u, cx + 7.5f * u, cy + 1.9f * u, paint);
                    } else {
                        // Diagonal slash for Vibration OFF
                        paint.setStrokeWidth(1.8f * u);
                        canvas.drawLine(cx - 6.6f * u, cy - 5.6f * u, cx + 6.6f * u, cy + 5.6f * u, paint);
                    }
                    break;
                }

                case ICON_SPEED: {
                    // Speedometer gauge arc + dynamic needle for Easy / Medium / Hard
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(2.2f * u);
                    float r = 7.6f * u;
                    reusableRect.set(cx - r, cy - r + 2.2f * u, cx + r, cy + r + 2.2f * u);
                    canvas.drawArc(reusableRect, 180f, 180f, false, paint);

                    // Needle pointing Left (Easy), Up (Medium), or Right (Hard)
                    double angleRad;
                    if (speedLevel == 0) angleRad = Math.toRadians(222);
                    else if (speedLevel == 1) angleRad = Math.toRadians(270);
                    else angleRad = Math.toRadians(318);

                    float pivotY = cy + 2.2f * u;
                    float nx = cx + (float) Math.cos(angleRad) * (5.6f * u);
                    float ny = pivotY + (float) Math.sin(angleRad) * (5.6f * u);
                    paint.setStrokeWidth(2.1f * u);
                    canvas.drawLine(cx, pivotY, nx, ny, paint);

                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(cx, pivotY, 1.7f * u, paint);
                    break;
                }

                case ICON_EXIT: {
                    // Door frame '[' + right-pointing arrow '->' (matching Image 2's red exit button)
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(1.9f * u);

                    reusablePath.reset();
                    reusablePath.moveTo(cx + 0.5f * u, cy - 5.4f * u);
                    reusablePath.lineTo(cx - 5.2f * u, cy - 5.4f * u);
                    reusablePath.lineTo(cx - 5.2f * u, cy + 5.4f * u);
                    reusablePath.lineTo(cx + 0.5f * u, cy + 5.4f * u);
                    canvas.drawPath(reusablePath, paint);

                    // Arrow shaft
                    canvas.drawLine(cx - 1.2f * u, cy, cx + 5.8f * u, cy, paint);
                    // Arrow head
                    reusablePath.reset();
                    reusablePath.moveTo(cx + 2.8f * u, cy - 3.0f * u);
                    reusablePath.lineTo(cx + 5.8f * u, cy);
                    reusablePath.lineTo(cx + 2.8f * u, cy + 3.0f * u);
                    canvas.drawPath(reusablePath, paint);
                    break;
                }
            }
        }
    }

    // =========================================================================
    // PROCEDURAL AUDIO ENGINE: GLASS SHATTER + LIQUID SPLASH + PADDLE/WALL SFX
    // =========================================================================
    private static class GlassLiquidSoundEngine {
        private static final int SAMPLE_RATE = 44100;
        private static final int MIX_CHUNK_SIZE = 512;
        private static final int MAX_VOICES = 8;

        private final Object mixerLock = new Object();
        private final List<Voice> activeVoices = new ArrayList<>();
        private final Random random = new Random();

        private volatile short[][] shatterSplashVariants;
        private volatile short[] paddleBouncePcm;
        private volatile short[] wallTapPcm;
        private volatile boolean ready = false;
        private volatile boolean released = false;

        private AudioTrack audioTrack;
        private Thread mixerThread;

        private static class Voice {
            final short[] pcm;
            final float volume;
            int position;

            Voice(short[] pcm, float volume) {
                this.pcm = pcm;
                this.volume = volume;
                this.position = 0;
            }
        }

        GlassLiquidSoundEngine() {
            Thread initThread = new Thread(() -> {
                try {
                    short[][] variants = new short[4][];
                    for (int i = 0; i < variants.length; i++) {
                        variants[i] = synthesizeGlassShatterAndSplash(1001 + i * 73);
                    }
                    shatterSplashVariants = variants;
                    paddleBouncePcm = synthesizePaddleBounce();
                    wallTapPcm = synthesizeWallTap();

                    int minBuf = AudioTrack.getMinBufferSize(
                            SAMPLE_RATE,
                            AudioFormat.CHANNEL_OUT_MONO,
                            AudioFormat.ENCODING_PCM_16BIT
                    );
                    int bufferSize = Math.max(minBuf, MIX_CHUNK_SIZE * 4);

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        AudioAttributes attrs = new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build();
                        AudioFormat format = new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(SAMPLE_RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build();
                        audioTrack = new AudioTrack(
                                attrs,
                                format,
                                bufferSize,
                                AudioTrack.MODE_STREAM,
                                AudioManager.AUDIO_SESSION_ID_GENERATE
                        );
                    } else {
                        audioTrack = new AudioTrack(
                                AudioManager.STREAM_MUSIC,
                                SAMPLE_RATE,
                                AudioFormat.CHANNEL_OUT_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                                bufferSize,
                                AudioTrack.MODE_STREAM
                        );
                    }

                    if (!released && audioTrack.getState() == AudioTrack.STATE_INITIALIZED) {
                        ready = true;
                        startMixerThread();
                    }
                } catch (Exception ignored) {
                    ready = false;
                }
            }, "BreakoutAudioInit");
            initThread.setDaemon(true);
            initThread.start();
        }

        private void startMixerThread() {
            mixerThread = new Thread(() -> {
                short[] mixBuf = new short[MIX_CHUNK_SIZE];
                boolean isTrackPlaying = false;
                int silenceTailChunks = 0;

                while (!released) {
                    boolean hasWork;
                    synchronized (mixerLock) {
                        while (!released && activeVoices.isEmpty() && silenceTailChunks <= 0) {
                            if (isTrackPlaying) {
                                try {
                                    audioTrack.pause();
                                    audioTrack.flush();
                                } catch (Exception ignored) {
                                }
                                isTrackPlaying = false;
                            }
                            try {
                                mixerLock.wait();
                            } catch (InterruptedException e) {
                                if (released) return;
                            }
                        }
                        if (released) break;
                        hasWork = !activeVoices.isEmpty();
                    }

                    if (!isTrackPlaying) {
                        try {
                            audioTrack.play();
                            isTrackPlaying = true;
                        } catch (Exception e) {
                            continue;
                        }
                    }

                    if (hasWork) {
                        silenceTailChunks = 3;
                        mixAudioChunk(mixBuf);
                    } else {
                        for (int i = 0; i < mixBuf.length; i++) mixBuf[i] = 0;
                        silenceTailChunks--;
                    }

                    try {
                        audioTrack.write(mixBuf, 0, mixBuf.length);
                    } catch (Exception ignored) {
                    }
                }

                try {
                    if (audioTrack != null) {
                        audioTrack.stop();
                        audioTrack.release();
                    }
                } catch (Exception ignored) {
                }
            }, "BreakoutAudioMixer");
            mixerThread.setPriority(Thread.MAX_PRIORITY);
            mixerThread.setDaemon(true);
            mixerThread.start();
        }

        private void mixAudioChunk(short[] outBuf) {
            float[] accum = new float[outBuf.length];
            synchronized (mixerLock) {
                for (int v = activeVoices.size() - 1; v >= 0; v--) {
                    Voice voice = activeVoices.get(v);
                    short[] src = voice.pcm;
                    int pos = voice.position;
                    int remaining = src.length - pos;
                    int count = Math.min(outBuf.length, remaining);
                    float vol = voice.volume;

                    for (int i = 0; i < count; i++) {
                        accum[i] += (src[pos + i] / 32768f) * vol;
                    }
                    voice.position += count;
                    if (voice.position >= src.length) {
                        activeVoices.remove(v);
                    }
                }
            }

            for (int i = 0; i < outBuf.length; i++) {
                float s = accum[i];
                if (s > 1.0f || s < -1.0f) {
                    s = (float) Math.tanh(s);
                }
                outBuf[i] = (short) (s * 32767f);
            }
        }

        private void triggerVoice(short[] pcm, float volume) {
            if (!ready || released || pcm == null) return;
            synchronized (mixerLock) {
                if (activeVoices.size() >= MAX_VOICES) {
                    activeVoices.remove(0);
                }
                activeVoices.add(new Voice(pcm, volume));
                mixerLock.notifyAll();
            }
        }

        void playGlassShatterAndSplash() {
            short[][] variants = shatterSplashVariants;
            if (variants == null || variants.length == 0) return;
            triggerVoice(variants[random.nextInt(variants.length)], 0.92f);
        }

        void playPaddleBounce() {
            triggerVoice(paddleBouncePcm, 0.55f);
        }

        void playWallTap() {
            triggerVoice(wallTapPcm, 0.32f);
        }

        void release() {
            released = true;
            ready = false;
            synchronized (mixerLock) {
                activeVoices.clear();
                mixerLock.notifyAll();
            }
        }

        private short[] synthesizeGlassShatterAndSplash(int seed) {
            Random rng = new Random(seed);
            float durationSec = 0.54f;
            int numSamples = (int) (SAMPLE_RATE * durationSec);
            double[] mix = new double[numSamples];

            // Layer 1: Crisp initial glass fracture transient
            double prevWhite = 0.0;
            for (int i = 0; i < Math.min(numSamples, (int) (SAMPLE_RATE * 0.035)); i++) {
                double t = i / (double) SAMPLE_RATE;
                double white = rng.nextDouble() * 2.0 - 1.0;
                double hp = white - prevWhite * 0.85;
                prevWhite = white;
                double env = Math.exp(-t * 145.0);
                mix[i] += hp * env * 0.58;
            }

            // Layer 2: 18 Crystalline glass shard clinks & tinkles
            int shardCount = 18;
            for (int s = 0; s < shardCount; s++) {
                double delaySec = (s < 11)
                        ? rng.nextDouble() * 0.055
                        : 0.055 + rng.nextDouble() * 0.145;
                int startIdx = (int) (delaySec * SAMPLE_RATE);
                double baseFreq = 2600.0 + rng.nextDouble() * 5800.0;
                double overtoneFreq = baseFreq * (1.38 + rng.nextDouble() * 0.24);
                double decay = 26.0 + rng.nextDouble() * 48.0;
                double amp = (s < 11 ? 0.16 : 0.10) * (0.65 + rng.nextDouble() * 0.55);
                int len = Math.min(numSamples - startIdx, (int) (SAMPLE_RATE * 0.14));

                for (int i = 0; i < len; i++) {
                    double dt = i / (double) SAMPLE_RATE;
                    double attack = Math.min(1.0, dt / 0.0012);
                    double env = attack * Math.exp(-dt * decay);
                    double tone = Math.sin(2.0 * Math.PI * baseFreq * dt) * 0.72
                            + Math.sin(2.0 * Math.PI * overtoneFreq * dt) * 0.28;
                    mix[startIdx + i] += tone * env * amp;
                }
            }

            // Layer 3: Sweeping bandpass liquid splash & flowing pour
            double lp1 = 0.0;
            double lp2 = 0.0;
            double hpPrev = 0.0;
            int splashStart = (int) (SAMPLE_RATE * 0.014);
            for (int i = splashStart; i < numSamples; i++) {
                double dt = (i - splashStart) / (double) SAMPLE_RATE;
                double progress = dt / (durationSec - 0.014);
                double white = rng.nextDouble() * 2.0 - 1.0;

                double cutoffHz = 2100.0 * Math.pow(0.24, progress) + 320.0;
                double alpha = Math.min(0.65, (2.0 * Math.PI * cutoffHz) / SAMPLE_RATE);
                lp1 += alpha * (white - lp1);
                lp2 += alpha * (lp1 - lp2);
                double hp = lp2 - hpPrev * 0.94;
                hpPrev = lp2;

                double attack = Math.min(1.0, dt / 0.028);
                double env = attack * Math.exp(-dt * 5.8);
                double flutter = 0.80 + 0.20 * Math.sin(2.0 * Math.PI * 24.0 * dt + seed);
                mix[i] += hp * env * flutter * 0.75;
            }

            // Layer 4: 10 Water droplet Minnaert chirps
            int dropletCount = 10;
            for (int d = 0; d < dropletCount; d++) {
                double delaySec = 0.025 + (d * 0.036) + rng.nextDouble() * 0.035;
                int startIdx = (int) (delaySec * SAMPLE_RATE);
                if (startIdx >= numSamples) continue;

                double dropDur = 0.018 + rng.nextDouble() * 0.022;
                int len = Math.min(numSamples - startIdx, (int) (dropDur * SAMPLE_RATE));
                double fStart = 520.0 + rng.nextDouble() * 1150.0;
                double fEnd = fStart * (1.42 + rng.nextDouble() * 0.35);
                double amp = 0.14 + rng.nextDouble() * 0.13;
                double phase = 0.0;

                for (int i = 0; i < len; i++) {
                    double p = i / (double) len;
                    double freq = fStart + (fEnd - fStart) * (p * p);
                    phase += 2.0 * Math.PI * freq / SAMPLE_RATE;
                    double env = Math.sin(Math.PI * p) * Math.exp(-p * 1.9);
                    mix[startIdx + i] += Math.sin(phase) * env * amp;
                }
            }

            double peak = 0.001;
            for (double v : mix) {
                double av = Math.abs(v);
                if (av > peak) peak = av;
            }
            double normScale = 0.88 / peak;
            short[] pcm = new short[numSamples];
            for (int i = 0; i < numSamples; i++) {
                double s = Math.tanh(mix[i] * normScale * 1.15);
                pcm[i] = (short) (s * 32767.0);
            }
            return pcm;
        }

        private short[] synthesizePaddleBounce() {
            int numSamples = (int) (SAMPLE_RATE * 0.095);
            short[] pcm = new short[numSamples];
            double phase = 0.0;
            for (int i = 0; i < numSamples; i++) {
                double t = i / (double) SAMPLE_RATE;
                double freq = 540.0 - 150.0 * Math.min(1.0, t / 0.05);
                phase += 2.0 * Math.PI * freq / SAMPLE_RATE;
                double attack = Math.min(1.0, t / 0.002);
                double env = attack * Math.exp(-t * 36.0);
                double sig = Math.sin(phase) * 0.78 + Math.sin(phase * 2.0) * 0.22;
                pcm[i] = (short) (sig * env * 28000.0);
            }
            return pcm;
        }

        private short[] synthesizeWallTap() {
            int numSamples = (int) (SAMPLE_RATE * 0.055);
            short[] pcm = new short[numSamples];
            for (int i = 0; i < numSamples; i++) {
                double t = i / (double) SAMPLE_RATE;
                double attack = Math.min(1.0, t / 0.0015);
                double env = attack * Math.exp(-t * 68.0);
                double sig = Math.sin(2.0 * Math.PI * 860.0 * t) * 0.65
                        + Math.sin(2.0 * Math.PI * 1720.0 * t) * 0.35;
                pcm[i] = (short) (sig * env * 22000.0);
            }
            return pcm;
        }
    }

    // =========================================================================
    // BREAKOUT GAME ENGINE WITH GLASS VESSELS, LIQUID WAVES & SHATTER PHYSICS
    // =========================================================================
    private static class BreakoutEngine extends View implements Choreographer.FrameCallback {

        private static final int MAX_LIQUID_DROPS = 240;
        private static final int MAX_GLASS_SHARDS = 130;

        private final Paint ballPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ballGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint paddlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint paddleHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trajectoryPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Paint glassBodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glassRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glassOuterEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glassHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glassSheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint liquidMainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint liquidBackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint liquidMeniscusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint liquidBubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint causticGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Paint shardFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shardStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shardGlintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dropPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dropHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dropTrailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final RectF brickRect = new RectF();
        private final RectF innerRect = new RectF();
        private final RectF highlightRect = new RectF();
        private final RectF causticRect = new RectF();
        private final RectF dropOval = new RectF();
        private final Path innerClipPath = new Path();
        private final Path backWavePath = new Path();
        private final Path frontWavePath = new Path();
        private final Path meniscusPath = new Path();
        private final Path sheenPath = new Path();
        private final Path shardPath = new Path();
        private final Matrix shaderMatrix = new Matrix();

        private LinearGradient[] liquidGradients;
        private LinearGradient glassBodyGradient;
        private LinearGradient glassRimGradient;
        private LinearGradient topGlossGradient;

        private final boolean isLightTheme;
        private final Random random = new Random();

        private float screenW, screenH;
        private float ballX, ballY, ballRadius;
        private float ballDX, ballDY, baseSpeed, currentBallSpeed;
        private float paddleX, paddleY, paddleW, paddleH;
        private float lastPaddleX, paddleVelocity;
        private float difficultyMultiplier = 1.0f;

        private boolean isAiming = false;
        private float aimAngle = 0f;
        private float aimStartX, aimStartY;
        private long touchCooldown = 0;

        private int brickRows = 6;
        private int brickCols = 7;
        private GlassBrick[][] bricks = new GlassBrick[6][7];

        private float brickW, brickH, brickPadding, brickOffsetTop;
        private final int[] liquidPalette;
        private float dynamicTopPadding = 250f;

        private final List<GlassShard> glassShards = new ArrayList<>();
        private final List<LiquidDrop> liquidDrops = new ArrayList<>();

        private boolean playing = false, paused = false, gameOver = false;
        private boolean vibrationEnabled = true, musicEnabled = true;
        private int currentDifficulty = 0, score = 0, bricksRemaining = 0;

        private GlassLiquidSoundEngine soundEngine;
        private GameListener listener;

        public interface GameListener {
            void onScoreUpdated(int score);
            void onGameOver(int finalScore);
            void onGameStarted();
        }

        public BreakoutEngine(Context context, int themeState) {
            super(context);
            this.isLightTheme = (themeState == 0);

            ballPaint.setColor(isLightTheme ? Color.parseColor("#2B2D33") : Color.WHITE);
            ballGlowPaint.setColor(isLightTheme ? Color.argb(35, 0, 0, 0) : Color.argb(55, 255, 255, 255));
            paddlePaint.setColor(isLightTheme ? Color.parseColor("#007AFF") : Color.parseColor("#4A90E2"));
            paddleHighlightPaint.setColor(Color.argb(105, 255, 255, 255));

            int trajColor = isLightTheme ? Color.parseColor("#66000000") : Color.parseColor("#77FFFFFF");
            trajectoryPaint.setColor(trajColor);
            trajectoryPaint.setStyle(Paint.Style.FILL);

            liquidPalette = new int[]{
                    Color.parseColor("#FF2E4C"),
                    Color.parseColor("#FF8C00"),
                    Color.parseColor("#FFD000"),
                    Color.parseColor("#24D862"),
                    Color.parseColor("#2AC3FF"),
                    Color.parseColor("#8A5CFF")
            };

            initGlassAndLiquidPaints();
            soundEngine = new GlassLiquidSoundEngine();
        }

        private void initGlassAndLiquidPaints() {
            liquidGradients = new LinearGradient[liquidPalette.length];
            for (int i = 0; i < liquidPalette.length; i++) {
                int base = liquidPalette[i];
                int topBright = blendWithWhite(base, 0.32f, 228);
                int midCore = Color.argb(220, Color.red(base), Color.green(base), Color.blue(base));
                int bottomDeep = darkenColor(base, 0.56f, 238);
                liquidGradients[i] = new LinearGradient(
                        0f, 0f, 0f, 1f,
                        new int[]{topBright, midCore, bottomDeep},
                        new float[]{0f, 0.42f, 1f},
                        Shader.TileMode.CLAMP
                );
            }

            if (isLightTheme) {
                glassBodyGradient = new LinearGradient(
                        0f, 0f, 0f, 1f,
                        new int[]{
                                Color.argb(120, 222, 236, 250),
                                Color.argb(55, 200, 220, 240),
                                Color.argb(95, 175, 202, 228)
                        },
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP
                );
                glassRimGradient = new LinearGradient(
                        0f, 0f, 1f, 1f,
                        new int[]{
                                Color.argb(235, 255, 255, 255),
                                Color.argb(150, 125, 155, 185),
                                Color.argb(210, 210, 230, 248)
                        },
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP
                );
                topGlossGradient = new LinearGradient(
                        0f, 0f, 0f, 1f,
                        new int[]{Color.argb(215, 255, 255, 255), Color.argb(0, 255, 255, 255)},
                        null, Shader.TileMode.CLAMP
                );
                glassOuterEdgePaint.setStyle(Paint.Style.STROKE);
                glassOuterEdgePaint.setColor(Color.argb(95, 70, 95, 125));
                glassSheenPaint.setColor(Color.argb(72, 255, 255, 255));
            } else {
                glassBodyGradient = new LinearGradient(
                        0f, 0f, 0f, 1f,
                        new int[]{
                                Color.argb(46, 230, 245, 255),
                                Color.argb(18, 190, 220, 255),
                                Color.argb(32, 210, 238, 255)
                        },
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP
                );
                glassRimGradient = new LinearGradient(
                        0f, 0f, 1f, 1f,
                        new int[]{
                                Color.argb(225, 255, 255, 255),
                                Color.argb(95, 185, 225, 255),
                                Color.argb(175, 235, 248, 255)
                        },
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP
                );
                topGlossGradient = new LinearGradient(
                        0f, 0f, 0f, 1f,
                        new int[]{Color.argb(165, 255, 255, 255), Color.argb(0, 255, 255, 255)},
                        null, Shader.TileMode.CLAMP
                );
                glassOuterEdgePaint.setStyle(Paint.Style.STROKE);
                glassOuterEdgePaint.setColor(Color.argb(40, 255, 255, 255));
                glassSheenPaint.setColor(Color.argb(30, 255, 255, 255));
            }

            glassBodyPaint.setStyle(Paint.Style.FILL);
            glassBodyPaint.setShader(glassBodyGradient);

            glassRimPaint.setStyle(Paint.Style.STROKE);
            glassRimPaint.setShader(glassRimGradient);

            glassHighlightPaint.setStyle(Paint.Style.FILL);
            glassHighlightPaint.setShader(topGlossGradient);

            glassSheenPaint.setStyle(Paint.Style.FILL);

            liquidMainPaint.setStyle(Paint.Style.FILL);
            liquidBackPaint.setStyle(Paint.Style.FILL);

            liquidMeniscusPaint.setStyle(Paint.Style.STROKE);
            liquidMeniscusPaint.setStrokeCap(Paint.Cap.ROUND);

            liquidBubblePaint.setStyle(Paint.Style.FILL);
            causticGlowPaint.setStyle(Paint.Style.FILL);

            shardFillPaint.setStyle(Paint.Style.FILL);
            shardStrokePaint.setStyle(Paint.Style.STROKE);
            shardStrokePaint.setStrokeJoin(Paint.Join.MITER);
            shardGlintPaint.setStyle(Paint.Style.FILL);

            dropPaint.setStyle(Paint.Style.FILL);
            dropHighlightPaint.setStyle(Paint.Style.FILL);
            dropTrailPaint.setStyle(Paint.Style.STROKE);
            dropTrailPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        public void releaseResources() {
            Choreographer.getInstance().removeFrameCallback(this);
            if (soundEngine != null) {
                soundEngine.release();
                soundEngine = null;
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            releaseResources();
        }

        public void setGameListener(GameListener listener) { this.listener = listener; }
        public void setVibrationEnabled(boolean enabled) { this.vibrationEnabled = enabled; }
        public void setMusicEnabled(boolean enabled) { this.musicEnabled = enabled; }
        public boolean isPlaying() { return playing; }
        public boolean isGameOver() { return gameOver; }

        public void setDifficulty(int difficulty) {
            this.currentDifficulty = difficulty;
            float oldBaseSpeed = baseSpeed;
            updateBaseSpeed();
            if (playing && oldBaseSpeed > 0) {
                float ratio = baseSpeed / oldBaseSpeed;
                currentBallSpeed *= ratio;
                ballDX *= ratio;
                ballDY *= ratio;
            }
        }

        private void updateBaseSpeed() {
            if (screenW > 0 && screenH > 0) {
                float speedRef = Math.max(screenW, screenH);
                if (currentDifficulty == 0) baseSpeed = speedRef * 0.0065f;
                else if (currentDifficulty == 1) baseSpeed = speedRef * 0.0085f;
                else if (currentDifficulty == 2) baseSpeed = speedRef * 0.0185f;
                baseSpeed *= difficultyMultiplier;
            }
        }

        public void setTopHUDHeight(int heightInPixels) {
            if (heightInPixels <= 0 || this.dynamicTopPadding == heightInPixels) return;
            this.dynamicTopPadding = heightInPixels;
            if (screenW > 0 && screenH > 0) {
                boolean isLandscape = screenW > screenH;
                float d = getResources().getDisplayMetrics().density;
                brickOffsetTop = dynamicTopPadding + (isLandscape ? (8f * d) : (18f * d));
                invalidate();
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            screenW = w;
            screenH = h;
            boolean isLandscape = screenW > screenH;

            brickRows = isLandscape ? 5 : 6;
            brickCols = isLandscape ? 11 : 7;

            if (bricks.length != brickRows || bricks[0].length != brickCols) {
                bricks = new GlassBrick[brickRows][brickCols];
            }

            ballRadius = Math.min(screenW, screenH) * 0.02f;

            if (isLandscape) {
                paddleW = screenW * 0.15f;
                paddleH = screenH * 0.03f;
                paddleY = screenH - (screenH * 0.12f);
                brickPadding = screenW * 0.01f;
            } else {
                paddleW = screenW * 0.25f;
                paddleH = screenH * 0.015f;
                paddleY = screenH - (screenH * 0.1f);
                brickPadding = screenW * 0.02f;
            }

            brickW = (screenW - (brickPadding * (brickCols + 1))) / brickCols;
            brickH = isLandscape ? (screenH * 0.07f) : (screenH * 0.035f);
            float d = getResources().getDisplayMetrics().density;
            brickOffsetTop = dynamicTopPadding + (isLandscape ? (8f * d) : (18f * d));

            if (oldw == 0 || oldh == 0) {
                resetGame();
            } else {
                paddleX = (paddleX / oldw) * screenW;
                ballX = (ballX / oldw) * screenW;
                ballY = (ballY / oldh) * screenH;
                updateBaseSpeed();
            }
        }

        public void resetGame() {
            score = 0;
            difficultyMultiplier = 1.0f;
            updateBaseSpeed();
            initLevel();

            playing = false;
            paused = false;
            gameOver = false;
            touchCooldown = System.currentTimeMillis() + 600;

            Choreographer.getInstance().removeFrameCallback(this);
            Choreographer.getInstance().postFrameCallback(this);
            invalidate();
        }

        private void initLevel() {
            paddleX = (screenW / 2f) - (paddleW / 2f);
            ballX = screenW / 2f;
            ballY = paddleY - ballRadius - 5f;
            glassShards.clear();
            liquidDrops.clear();

            currentBallSpeed = baseSpeed;
            lastPaddleX = paddleX;
            isAiming = false;
            aimAngle = 0f;
            bricksRemaining = 0;

            while (bricksRemaining < 25) {
                bricksRemaining = 0;
                boolean useSymmetry = Math.random() > 0.5;
                boolean[][] leftHalf = new boolean[brickRows][(brickCols / 2) + 1];

                if (useSymmetry) {
                    for (int r = 0; r < brickRows; r++) {
                        for (int c = 0; c < leftHalf[r].length; c++) {
                            leftHalf[r][c] = Math.random() > 0.35;
                        }
                    }
                }

                for (int r = 0; r < brickRows; r++) {
                    for (int c = 0; c < brickCols; c++) {
                        boolean isBrickActive;
                        if (useSymmetry) {
                            int mirroredC = (c <= brickCols / 2) ? c : (brickCols - 1 - c);
                            isBrickActive = leftHalf[r][mirroredC];
                        } else {
                            isBrickActive = Math.random() > 0.35;
                        }

                        int colorIndex = r % liquidPalette.length;
                        bricks[r][c] = new GlassBrick(isBrickActive, colorIndex, random);
                        if (isBrickActive) bricksRemaining++;
                    }
                }
            }
        }

        public void pauseGame() {
            paused = true;
        }

        public void resumeGame() {
            paused = false;
            lastPaddleX = paddleX;
            touchCooldown = System.currentTimeMillis() + 450;
            Choreographer.getInstance().removeFrameCallback(this);
            Choreographer.getInstance().postFrameCallback(this);
        }

        private void triggerVibration(int duration) {
            if (vibrationEnabled) {
                Vibrator v = (Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE);
                if (v != null && v.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        v.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE));
                    } else {
                        v.vibrate(duration);
                    }
                }
            }
        }

        private void shatterGlassBrick(int hitRow, int hitCol, float bx, float by, int liquidColor, float fillRatio) {
            for (int r = Math.max(0, hitRow - 1); r <= Math.min(brickRows - 1, hitRow + 1); r++) {
                for (int c = Math.max(0, hitCol - 1); c <= Math.min(brickCols - 1, hitCol + 1); c++) {
                    GlassBrick neighbor = bricks[r][c];
                    if (neighbor != null && neighbor.active) {
                        neighbor.sloshBoost = Math.min(6.5f, neighbor.sloshBoost + 4.2f);
                    }
                }
            }

            float impactBiasX = ballDX * 0.25f;
            float impactBiasY = ballDY * 0.16f;
            float unitScale = Math.min(screenW, screenH);

            int numShards = 13 + random.nextInt(4);
            for (int i = 0; i < numShards; i++) {
                if (glassShards.size() >= MAX_GLASS_SHARDS) {
                    glassShards.remove(0);
                }
                float sx = bx + random.nextFloat() * brickW;
                float sy = by + random.nextFloat() * brickH;

                float relX = (sx - (bx + brickW * 0.5f)) / Math.max(1f, brickW * 0.5f);
                float relY = (sy - (by + brickH * 0.5f)) / Math.max(1f, brickH * 0.5f);

                float vx = relX * (baseSpeed * (0.35f + random.nextFloat() * 0.55f))
                        + impactBiasX + (random.nextFloat() - 0.5f) * baseSpeed * 0.35f;
                float vy = relY * (baseSpeed * (0.28f + random.nextFloat() * 0.40f))
                        - (baseSpeed * (0.12f + random.nextFloat() * 0.22f)) + impactBiasY;

                float shardSize = (unitScale * 0.010f) + random.nextFloat() * (unitScale * 0.015f);
                boolean lowerWetShard = sy > (by + brickH * (1f - fillRatio));
                int tint = lowerWetShard ? liquidColor : Color.WHITE;
                int life = 46 + random.nextInt(32);

                glassShards.add(new GlassShard(sx, sy, vx, vy, shardSize, tint, lowerWetShard, life, random));
            }

            float liquidTopY = by + brickH * (1f - fillRatio);
            float liquidHeight = brickH * fillRatio;

            int numDrops = 28 + random.nextInt(8);
            for (int i = 0; i < numDrops; i++) {
                if (liquidDrops.size() >= MAX_LIQUID_DROPS) {
                    liquidDrops.remove(0);
                }
                float lx = bx + (brickW * 0.06f) + random.nextFloat() * (brickW * 0.88f);
                float ly = liquidTopY + random.nextFloat() * liquidHeight;

                float relX = (lx - (bx + brickW * 0.5f)) / Math.max(1f, brickW * 0.5f);

                int dropType;
                float radius;
                float vx, vy;
                int life;

                if (i < 8) {
                    dropType = 0;
                    radius = (unitScale * 0.0085f) + random.nextFloat() * (unitScale * 0.0055f);
                    vx = relX * baseSpeed * (0.18f + random.nextFloat() * 0.25f) + impactBiasX * 0.5f;
                    vy = (random.nextFloat() * 0.25f - 0.08f) * baseSpeed;
                    life = 68 + random.nextInt(32);
                } else if (i < 22) {
                    dropType = 1;
                    radius = (unitScale * 0.0050f) + random.nextFloat() * (unitScale * 0.0040f);
                    vx = relX * baseSpeed * (0.35f + random.nextFloat() * 0.55f)
                            + impactBiasX * 0.8f + (random.nextFloat() - 0.5f) * baseSpeed * 0.25f;
                    vy = (random.nextFloat() * 0.55f - 0.30f) * baseSpeed + impactBiasY * 0.6f;
                    life = 54 + random.nextInt(30);
                } else {
                    dropType = 2;
                    radius = (unitScale * 0.0028f) + random.nextFloat() * (unitScale * 0.0024f);
                    float angle = (float) (random.nextFloat() * Math.PI * 2.0);
                    float speed = baseSpeed * (0.35f + random.nextFloat() * 0.70f);
                    vx = (float) Math.cos(angle) * speed + impactBiasX;
                    vy = (float) Math.sin(angle) * speed * 0.8f + impactBiasY;
                    life = 32 + random.nextInt(22);
                }

                int dropColor = (i % 4 == 0)
                        ? blendWithWhite(liquidColor, 0.22f, 235)
                        : ((i % 5 == 0) ? darkenColor(liquidColor, 0.82f, 235) : liquidColor);

                liquidDrops.add(new LiquidDrop(lx, ly, vx, vy, radius, dropColor, dropType, life));
            }
        }

        private void spawnPaddleLiquidSplash(float x, float y, int color, float impactVy) {
            float unitScale = Math.min(screenW, screenH);
            int microCount = 2 + random.nextInt(2);
            for (int i = 0; i < microCount; i++) {
                if (liquidDrops.size() >= MAX_LIQUID_DROPS) return;
                float vx = ((random.nextFloat() - 0.5f) * 2f) * (baseSpeed * 0.45f) + paddleVelocity * 0.35f;
                float vy = -Math.abs(impactVy) * (0.28f + random.nextFloat() * 0.22f) - baseSpeed * 0.12f;
                float r = (unitScale * 0.0026f) + random.nextFloat() * (unitScale * 0.0022f);
                liquidDrops.add(new LiquidDrop(x, y - 2f, vx, vy, r, blendWithWhite(color, 0.25f, 225), 2, 24 + random.nextInt(14)));
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (System.currentTimeMillis() < touchCooldown) return true;
            if (gameOver || paused) return true;

            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    if (!playing) {
                        aimStartX = event.getX();
                        aimStartY = event.getY();
                        isAiming = true;
                        aimAngle = 0f;
                        invalidate();
                    } else {
                        paddleX = event.getX() - (paddleW / 2f);
                        if (paddleX < 0) paddleX = 0;
                        if (paddleX + paddleW > screenW) paddleX = screenW - paddleW;
                    }
                    return true;

                case MotionEvent.ACTION_MOVE:
                    if (!playing) {
                        if (isAiming) {
                            float dx = event.getX() - aimStartX;
                            float dy = Math.max(10f, aimStartY - event.getY());
                            if (Math.hypot(dx, aimStartY - event.getY()) > 10) {
                                aimAngle = (float) Math.atan2(dx, dy);
                                float maxAngle = (float) (Math.PI / 2.4);
                                if (aimAngle > maxAngle) aimAngle = maxAngle;
                                if (aimAngle < -maxAngle) aimAngle = -maxAngle;
                                invalidate();
                            }
                        }
                    } else {
                        paddleX = event.getX() - (paddleW / 2f);
                        if (paddleX < 0) paddleX = 0;
                        if (paddleX + paddleW > screenW) paddleX = screenW - paddleW;
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                    if (!playing && isAiming) {
                        isAiming = false;
                        playing = true;
                        if (listener != null) listener.onGameStarted();
                        currentBallSpeed = baseSpeed;
                        ballDX = (float) Math.sin(aimAngle) * currentBallSpeed;
                        ballDY = -(float) Math.cos(aimAngle) * currentBallSpeed;
                    } else if (!playing) {
                        isAiming = false;
                        invalidate();
                    }
                    return true;
            }
            return super.onTouchEvent(event);
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            Choreographer.getInstance().removeFrameCallback(this);
            if (paused || gameOver) return;

            for (int r = 0; r < brickRows; r++) {
                for (int c = 0; c < brickCols; c++) {
                    GlassBrick b = bricks[r][c];
                    if (b != null && b.active) {
                        b.updateLiquidAnimation();
                    }
                }
            }

            updateShatterAndLiquidPhysics();

            if (!playing) {
                invalidate();
                Choreographer.getInstance().postFrameCallback(this);
                return;
            }

            paddleVelocity = paddleX - lastPaddleX;
            lastPaddleX = paddleX;

            ballX += ballDX;
            ballY += ballDY;

            boolean hitWall = false;
            if (ballX - ballRadius < 0) {
                ballX = ballRadius;
                ballDX = Math.abs(ballDX);
                hitWall = true;
            } else if (ballX + ballRadius > screenW) {
                ballX = screenW - ballRadius;
                ballDX = -Math.abs(ballDX);
                hitWall = true;
            }
            if (ballY - ballRadius < 0) {
                ballY = ballRadius;
                ballDY = Math.abs(ballDY);
                hitWall = true;
            }
            if (hitWall && musicEnabled && soundEngine != null) {
                soundEngine.playWallTap();
            }

            if (ballY + ballRadius > screenH) {
                if (gameOver) return;
                gameOver = true;
                playing = false;
                triggerVibration(800);
                if (listener != null) listener.onGameOver(score);
                return;
            }

            RectF ballRect = new RectF(ballX - ballRadius, ballY - ballRadius, ballX + ballRadius, ballY + ballRadius);
            RectF paddleRect = new RectF(paddleX, paddleY, paddleX + paddleW, paddleY + paddleH);

            if (ballDY > 0 && RectF.intersects(ballRect, paddleRect)) {
                float hitPoint = ballX - (paddleX + paddleW / 2f);
                float normalizedHit = Math.max(-1f, Math.min(1f, hitPoint / (paddleW / 2f)));
                float maxBounceAngle = (float) (Math.PI / 3);
                float bounceAngle = normalizedHit * maxBounceAngle;

                float addedSpeed = Math.abs(paddleVelocity) * 0.1f;
                currentBallSpeed = baseSpeed + addedSpeed;
                float maxSpeedLimit = baseSpeed * 2.0f;
                if (currentBallSpeed > maxSpeedLimit) currentBallSpeed = maxSpeedLimit;

                ballDX = (float) Math.sin(bounceAngle) * currentBallSpeed;
                ballDY = -(float) Math.cos(bounceAngle) * currentBallSpeed;
                ballY = paddleY - ballRadius;

                if (musicEnabled && soundEngine != null) {
                    soundEngine.playPaddleBounce();
                }
                triggerVibration(15);
            }

            boolean hitBrick = false;
            for (int r = 0; r < brickRows && !hitBrick; r++) {
                for (int c = 0; c < brickCols && !hitBrick; c++) {
                    GlassBrick brick = bricks[r][c];
                    if (brick != null && brick.active) {
                        float bx = c * (brickW + brickPadding) + brickPadding;
                        float by = r * (brickH + brickPadding) + brickOffsetTop;
                        brickRect.set(bx, by, bx + brickW, by + brickH);

                        if (RectF.intersects(ballRect, brickRect)) {
                            brick.active = false;
                            hitBrick = true;
                            bricksRemaining--;

                            if (musicEnabled && soundEngine != null) {
                                soundEngine.playGlassShatterAndSplash();
                            }

                            int liquidColor = liquidPalette[brick.colorIndex % liquidPalette.length];
                            shatterGlassBrick(r, c, bx, by, liquidColor, brick.fillRatio);
                            triggerVibration(22);

                            score += 1;
                            if (listener != null) listener.onScoreUpdated(score);

                            float overlapLeft = (ballX + ballRadius) - bx;
                            float overlapRight = (bx + brickW) - (ballX - ballRadius);
                            float overlapTop = (ballY + ballRadius) - by;
                            float overlapBottom = (by + brickH) - (ballY - ballRadius);
                            float minOverlapX = Math.min(overlapLeft, overlapRight);
                            float minOverlapY = Math.min(overlapTop, overlapBottom);

                            if (minOverlapY <= minOverlapX) {
                                ballDY = -ballDY;
                            } else {
                                ballDX = -ballDX;
                            }
                        }
                    }
                }
            }

            if (bricksRemaining <= 0) {
                difficultyMultiplier *= 1.15f;
                updateBaseSpeed();
                initLevel();
                playing = false;
                if (listener != null) listener.onGameStarted();
            }

            invalidate();
            Choreographer.getInstance().postFrameCallback(this);
        }

        private void updateShatterAndLiquidPhysics() {
            float shardGravity = screenH * 0.00042f;
            float liquidGravity = screenH * 0.00052f;

            for (int i = glassShards.size() - 1; i >= 0; i--) {
                GlassShard s = glassShards.get(i);
                s.x += s.vx;
                s.y += s.vy;
                s.vx *= 0.992f;
                s.vy += shardGravity;
                s.angle += s.vAngle;
                s.life--;

                if (s.vy > 0 && s.y >= paddleY && s.y <= paddleY + paddleH + 6f
                        && s.x >= paddleX && s.x <= paddleX + paddleW) {
                    s.y = paddleY - 1f;
                    s.vy = -s.vy * 0.38f;
                    s.vx += paddleVelocity * 0.25f + (random.nextFloat() - 0.5f) * 2.5f;
                    s.vAngle *= -1.35f;
                }

                if (s.life <= 0 || s.y > screenH + 60f) {
                    glassShards.remove(i);
                }
            }

            for (int i = liquidDrops.size() - 1; i >= 0; i--) {
                LiquidDrop d = liquidDrops.get(i);
                d.prevX = d.x;
                d.prevY = d.y;
                d.x += d.vx;
                d.y += d.vy;

                float drag = (d.type == 2) ? 0.965f : ((d.type == 1) ? 0.988f : 0.994f);
                d.vx *= drag;
                d.vy += (d.type == 0) ? (liquidGravity * 1.18f) : ((d.type == 1) ? liquidGravity : (liquidGravity * 0.72f));
                d.life--;

                if (d.x < 0) {
                    d.x = 0;
                    d.vx = -d.vx * 0.35f;
                } else if (d.x > screenW) {
                    d.x = screenW;
                    d.vx = -d.vx * 0.35f;
                }

                if (d.vy > 0 && d.type != 2
                        && d.y + d.radius >= paddleY && d.y - d.radius <= paddleY + paddleH
                        && d.x >= paddleX && d.x <= paddleX + paddleW) {
                    spawnPaddleLiquidSplash(d.x, paddleY, d.color, d.vy);
                    liquidDrops.remove(i);
                    continue;
                }

                if (d.life <= 0 || d.y > screenH + 60f) {
                    liquidDrops.remove(i);
                }
            }
        }

        private void drawTrajectoryMarker(Canvas canvas) {
            float simX = ballX;
            float simY = ballY;
            float dirX = (float) Math.sin(aimAngle);
            float dirY = -(float) Math.cos(aimAngle);
            float dotSpacing = screenH * 0.04f;
            int numDots = 18;

            for (int i = 1; i <= numDots; i++) {
                simX += dirX * dotSpacing;
                simY += dirY * dotSpacing;

                if (simX - ballRadius < 0) {
                    simX = ballRadius + (ballRadius - simX);
                    dirX = -dirX;
                } else if (simX + ballRadius > screenW) {
                    simX = screenW - ballRadius - (simX + ballRadius - screenW);
                    dirX = -dirX;
                }

                if (simY - ballRadius < 0) {
                    simY = ballRadius + (ballRadius - simY);
                    dirY = -dirY;
                }

                int alpha = (int) (255 * (1f - (float) i / numDots));
                trajectoryPaint.setAlpha(alpha);
                canvas.drawCircle(simX, simY, ballRadius * 0.35f, trajectoryPaint);
            }
        }

        private void drawGlassVesselBrick(Canvas canvas, GlassBrick brick, float bx, float by) {
            float cornerR = Math.min(13f, brickH * 0.28f);
            float wallThickness = Math.max(2.2f, Math.min(3.5f, brickH * 0.068f));
            float innerR = Math.max(4f, cornerR - wallThickness * 0.75f);

            int baseColor = liquidPalette[brick.colorIndex % liquidPalette.length];

            brickRect.set(bx, by, bx + brickW, by + brickH);
            innerRect.set(
                    bx + wallThickness,
                    by + wallThickness,
                    bx + brickW - wallThickness,
                    by + brickH - wallThickness
            );

            causticGlowPaint.setColor(Color.argb(isLightTheme ? 24 : 44, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)));
            causticRect.set(bx + brickW * 0.10f, by + brickH - 2f, bx + brickW * 0.90f, by + brickH + wallThickness * 1.5f);
            canvas.drawRoundRect(causticRect, wallThickness, wallThickness, causticGlowPaint);

            shaderMatrix.reset();
            shaderMatrix.setScale(1f, brickH);
            shaderMatrix.postTranslate(bx, by);
            glassBodyGradient.setLocalMatrix(shaderMatrix);
            canvas.drawRoundRect(brickRect, cornerR, cornerR, glassBodyPaint);

            canvas.save();
            innerClipPath.reset();
            innerClipPath.addRoundRect(innerRect, innerR, innerR, Path.Direction.CW);
            canvas.clipPath(innerClipPath);

            float innerW = innerRect.width();
            float innerH = innerRect.height();
            float surfaceY = innerRect.bottom - (innerH * brick.fillRatio);
            float waveAmp = Math.min(innerH * 0.14f, (1.6f + brick.sloshBoost) * (brickH / 65f));
            float waveFreq = (float) (Math.PI * 2.0 / Math.max(1f, innerW * 0.92f));

            backWavePath.reset();
            int segments = 8;
            float stepX = innerW / segments;
            for (int i = 0; i <= segments; i++) {
                float px = innerRect.left + i * stepX;
                float py = surfaceY - (waveAmp * 0.55f)
                        + (float) Math.sin((px - innerRect.left) * waveFreq - brick.wavePhase * 1.15f + 1.4f) * (waveAmp * 0.72f);
                if (i == 0) backWavePath.moveTo(px, py);
                else backWavePath.lineTo(px, py);
            }
            backWavePath.lineTo(innerRect.right, innerRect.bottom + 2f);
            backWavePath.lineTo(innerRect.left, innerRect.bottom + 2f);
            backWavePath.close();
            liquidBackPaint.setColor(darkenColor(baseColor, 0.72f, 138));
            canvas.drawPath(backWavePath, liquidBackPaint);

            frontWavePath.reset();
            meniscusPath.reset();
            for (int i = 0; i <= segments; i++) {
                float px = innerRect.left + i * stepX;
                float py = surfaceY
                        + (float) Math.sin((px - innerRect.left) * waveFreq + brick.wavePhase) * waveAmp;
                if (i == 0) {
                    frontWavePath.moveTo(px, py);
                    meniscusPath.moveTo(px, py);
                } else {
                    frontWavePath.lineTo(px, py);
                    meniscusPath.lineTo(px, py);
                }
            }
            frontWavePath.lineTo(innerRect.right, innerRect.bottom + 2f);
            frontWavePath.lineTo(innerRect.left, innerRect.bottom + 2f);
            frontWavePath.close();

            LinearGradient liqGrad = liquidGradients[brick.colorIndex % liquidGradients.length];
            float gradHeight = Math.max(4f, innerRect.bottom - (surfaceY - waveAmp));
            shaderMatrix.reset();
            shaderMatrix.setScale(1f, gradHeight);
            shaderMatrix.postTranslate(innerRect.left, surfaceY - waveAmp);
            liqGrad.setLocalMatrix(shaderMatrix);
            liquidMainPaint.setShader(liqGrad);
            canvas.drawPath(frontWavePath, liquidMainPaint);

            causticGlowPaint.setColor(blendWithWhite(baseColor, 0.55f, 88));
            highlightRect.set(
                    innerRect.left + innerW * 0.12f,
                    innerRect.bottom - innerH * 0.16f,
                    innerRect.right - innerW * 0.12f,
                    innerRect.bottom + 1f
            );
            canvas.drawRoundRect(highlightRect, innerH * 0.1f, innerH * 0.1f, causticGlowPaint);

            liquidBubblePaint.setColor(blendWithWhite(baseColor, 0.78f, 155));
            float b1x = innerRect.left + innerW * brick.bubble1X;
            float b1y = innerRect.bottom - (innerH * brick.fillRatio * 0.88f) * brick.bubble1Progress;
            float b1r = Math.max(1.3f, brickH * brick.bubble1Size);
            canvas.drawCircle(b1x, b1y, b1r, liquidBubblePaint);

            float b2x = innerRect.left + innerW * brick.bubble2X;
            float b2y = innerRect.bottom - (innerH * brick.fillRatio * 0.88f) * brick.bubble2Progress;
            float b2r = Math.max(1.1f, brickH * brick.bubble2Size);
            canvas.drawCircle(b2x, b2y, b2r, liquidBubblePaint);

            liquidMeniscusPaint.setColor(blendWithWhite(baseColor, 0.72f, 225));
            liquidMeniscusPaint.setStrokeWidth(Math.max(1.6f, brickH * 0.042f));
            canvas.drawPath(meniscusPath, liquidMeniscusPaint);

            sheenPath.reset();
            sheenPath.moveTo(innerRect.left + innerW * 0.08f, innerRect.top);
            sheenPath.lineTo(innerRect.left + innerW * 0.28f, innerRect.top);
            sheenPath.lineTo(innerRect.left + innerW * 0.12f, innerRect.bottom);
            sheenPath.lineTo(innerRect.left - innerW * 0.04f, innerRect.bottom);
            sheenPath.close();
            canvas.drawPath(sheenPath, glassSheenPaint);

            canvas.restore();

            float glossH = Math.max(3.5f, brickH * 0.20f);
            highlightRect.set(
                    bx + wallThickness * 1.4f,
                    by + wallThickness * 0.85f,
                    bx + brickW - wallThickness * 1.4f,
                    by + wallThickness * 0.85f + glossH
            );
            shaderMatrix.reset();
            shaderMatrix.setScale(1f, glossH);
            shaderMatrix.postTranslate(highlightRect.left, highlightRect.top);
            topGlossGradient.setLocalMatrix(shaderMatrix);
            canvas.drawRoundRect(highlightRect, glossH * 0.6f, glossH * 0.6f, glassHighlightPaint);

            shaderMatrix.reset();
            shaderMatrix.setScale(brickW, brickH);
            shaderMatrix.postTranslate(bx, by);
            glassRimGradient.setLocalMatrix(shaderMatrix);
            glassRimPaint.setStrokeWidth(Math.max(1.8f, wallThickness * 0.75f));
            canvas.drawRoundRect(brickRect, cornerR, cornerR, glassRimPaint);

            glassOuterEdgePaint.setStrokeWidth(1.1f);
            canvas.drawRoundRect(brickRect, cornerR, cornerR, glassOuterEdgePaint);
        }

        private void drawGlassShards(Canvas canvas) {
            for (int i = 0; i < glassShards.size(); i++) {
                GlassShard s = glassShards.get(i);
                float lifeFrac = Math.max(0f, (float) s.life / s.maxLife);
                float twinkle = 0.55f + 0.45f * Math.abs((float) Math.sin(s.angle * 2.2f));

                canvas.save();
                canvas.translate(s.x, s.y);
                canvas.rotate((float) Math.toDegrees(s.angle));

                shardPath.reset();
                shardPath.moveTo(s.vxPts[0], s.vyPts[0]);
                for (int p = 1; p < s.numPts; p++) {
                    shardPath.lineTo(s.vxPts[p], s.vyPts[p]);
                }
                shardPath.close();

                int fillAlpha = (int) ((isLightTheme ? 145 : 115) * lifeFrac * twinkle);
                if (s.wetTinted) {
                    shardFillPaint.setColor(blendWithWhite(s.tintColor, 0.55f, fillAlpha));
                } else {
                    shardFillPaint.setColor(isLightTheme
                            ? Color.argb(fillAlpha, 195, 222, 245)
                            : Color.argb(fillAlpha, 225, 244, 255));
                }
                canvas.drawPath(shardPath, shardFillPaint);

                int strokeAlpha = (int) (245 * lifeFrac * (0.65f + 0.35f * twinkle));
                shardStrokePaint.setColor(isLightTheme
                        ? Color.argb(strokeAlpha, 110, 145, 180)
                        : Color.argb(strokeAlpha, 255, 255, 255));
                shardStrokePaint.setStrokeWidth(1.4f);
                canvas.drawPath(shardPath, shardStrokePaint);

                if (twinkle > 0.88f) {
                    shardGlintPaint.setColor(Color.argb((int) (210 * lifeFrac), 255, 255, 255));
                    canvas.drawCircle(0f, 0f, s.size * 0.24f, shardGlintPaint);
                }

                canvas.restore();
            }
        }

        private void drawLiquidDrops(Canvas canvas) {
            for (int i = 0; i < liquidDrops.size(); i++) {
                LiquidDrop d = liquidDrops.get(i);
                float lifeFrac = Math.max(0f, (float) d.life / d.maxLife);
                float fade = Math.min(1f, lifeFrac * 2.2f);
                int alpha = (int) ((d.type == 2 ? 195 : 235) * fade);

                float speed = (float) Math.hypot(d.vx, d.vy);
                float angleDeg = (float) Math.toDegrees(Math.atan2(d.vy, d.vx));

                if (d.type != 2 && speed > 3.5f) {
                    dropTrailPaint.setColor(Color.argb((int) (alpha * 0.42f), Color.red(d.color), Color.green(d.color), Color.blue(d.color)));
                    dropTrailPaint.setStrokeWidth(d.radius * 1.15f);
                    canvas.drawLine(d.x, d.y, d.x - d.vx * 1.45f, d.y - d.vy * 1.45f, dropTrailPaint);
                }

                float stretch = Math.min(2.85f, 1.0f + speed * 0.055f);
                float rx = d.radius * stretch;
                float ry = d.radius / (float) Math.sqrt(stretch);

                canvas.save();
                canvas.translate(d.x, d.y);
                canvas.rotate(angleDeg);

                dropPaint.setColor(Color.argb(alpha, Color.red(d.color), Color.green(d.color), Color.blue(d.color)));
                dropOval.set(-rx, -ry, rx, ry);
                canvas.drawOval(dropOval, dropPaint);

                if (d.type != 2) {
                    dropHighlightPaint.setColor(Color.argb((int) (185 * fade), 255, 255, 255));
                    canvas.drawCircle(rx * 0.24f, -ry * 0.28f, Math.max(1.1f, ry * 0.34f), dropHighlightPaint);
                }

                canvas.restore();
            }
        }

        private int blendWithWhite(int color, float ratio, int alpha) {
            int r = (int) (Color.red(color) + (255 - Color.red(color)) * ratio);
            int g = (int) (Color.green(color) + (255 - Color.green(color)) * ratio);
            int b = (int) (Color.blue(color) + (255 - Color.blue(color)) * ratio);
            return Color.argb(alpha, Math.min(255, r), Math.min(255, g), Math.min(255, b));
        }

        private int darkenColor(int color, float factor, int alpha) {
            int r = Math.round(Color.red(color) * factor);
            int g = Math.round(Color.green(color) * factor);
            int b = Math.round(Color.blue(color) * factor);
            return Color.argb(alpha, Math.min(255, r), Math.min(255, g), Math.min(255, b));
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);

            for (int r = 0; r < brickRows; r++) {
                for (int c = 0; c < brickCols; c++) {
                    GlassBrick brick = bricks[r][c];
                    if (brick != null && brick.active) {
                        float bx = c * (brickW + brickPadding) + brickPadding;
                        float by = r * (brickH + brickPadding) + brickOffsetTop;
                        drawGlassVesselBrick(canvas, brick, bx, by);
                    }
                }
            }

            if (!playing && !gameOver && isAiming) {
                drawTrajectoryMarker(canvas);
            }

            drawLiquidDrops(canvas);
            drawGlassShards(canvas);

            canvas.drawRoundRect(paddleX, paddleY, paddleX + paddleW, paddleY + paddleH, 16f, 16f, paddlePaint);
            canvas.drawRoundRect(
                    paddleX + paddleW * 0.08f,
                    paddleY + 2f,
                    paddleX + paddleW * 0.92f,
                    paddleY + Math.max(3f, paddleH * 0.34f),
                    10f, 10f,
                    paddleHighlightPaint
            );

            canvas.drawCircle(ballX, ballY, ballRadius * 1.28f, ballGlowPaint);
            canvas.drawCircle(ballX, ballY, ballRadius, ballPaint);
        }

        private static class GlassBrick {
            boolean active;
            final int colorIndex;
            final float fillRatio;
            float wavePhase;
            final float waveSpeed;
            float sloshBoost;

            float bubble1X, bubble1Progress, bubble1Speed, bubble1Size;
            float bubble2X, bubble2Progress, bubble2Speed, bubble2Size;

            GlassBrick(boolean active, int colorIndex, Random rng) {
                this.active = active;
                this.colorIndex = colorIndex;
                this.fillRatio = 0.68f + rng.nextFloat() * 0.10f;
                this.wavePhase = rng.nextFloat() * (float) (Math.PI * 2.0);
                this.waveSpeed = 0.048f + rng.nextFloat() * 0.032f;
                this.sloshBoost = 0f;

                this.bubble1X = 0.18f + rng.nextFloat() * 0.32f;
                this.bubble1Progress = rng.nextFloat();
                this.bubble1Speed = 0.0045f + rng.nextFloat() * 0.0045f;
                this.bubble1Size = 0.032f + rng.nextFloat() * 0.022f;

                this.bubble2X = 0.54f + rng.nextFloat() * 0.30f;
                this.bubble2Progress = rng.nextFloat();
                this.bubble2Speed = 0.0055f + rng.nextFloat() * 0.0050f;
                this.bubble2Size = 0.024f + rng.nextFloat() * 0.020f;
            }

            void updateLiquidAnimation() {
                wavePhase += waveSpeed + sloshBoost * 0.015f;
                if (wavePhase > Math.PI * 2.0) {
                    wavePhase -= (float) (Math.PI * 2.0);
                }
                if (sloshBoost > 0.01f) {
                    sloshBoost *= 0.94f;
                } else {
                    sloshBoost = 0f;
                }

                bubble1Progress += bubble1Speed;
                if (bubble1Progress >= 1f) bubble1Progress = 0f;

                bubble2Progress += bubble2Speed;
                if (bubble2Progress >= 1f) bubble2Progress = 0f;
            }
        }

        private static class GlassShard {
            float x, y, vx, vy;
            float angle, vAngle;
            final float size;
            final int tintColor;
            final boolean wetTinted;
            int life;
            final int maxLife;
            final int numPts;
            final float[] vxPts;
            final float[] vyPts;

            GlassShard(float x, float y, float vx, float vy, float size, int tintColor, boolean wetTinted, int life, Random rng) {
                this.x = x;
                this.y = y;
                this.vx = vx;
                this.vy = vy;
                this.size = size;
                this.tintColor = tintColor;
                this.wetTinted = wetTinted;
                this.life = life;
                this.maxLife = life;
                this.angle = rng.nextFloat() * (float) (Math.PI * 2.0);
                this.vAngle = (rng.nextFloat() - 0.5f) * 0.34f;

                this.numPts = rng.nextBoolean() ? 3 : 4;
                this.vxPts = new float[numPts];
                this.vyPts = new float[numPts];
                for (int i = 0; i < numPts; i++) {
                    float a = (float) ((Math.PI * 2.0 * i) / numPts) + (rng.nextFloat() - 0.5f) * 0.65f;
                    float rad = size * (0.45f + rng.nextFloat() * 0.75f);
                    vxPts[i] = (float) Math.cos(a) * rad;
                    vyPts[i] = (float) Math.sin(a) * rad;
                }
            }
        }

        private static class LiquidDrop {
            float x, y, prevX, prevY, vx, vy;
            final float radius;
            final int color;
            final int type;
            int life;
            final int maxLife;

            LiquidDrop(float x, float y, float vx, float vy, float radius, int color, int type, int life) {
                this.x = x;
                this.y = y;
                this.prevX = x;
                this.prevY = y;
                this.vx = vx;
                this.vy = vy;
                this.radius = radius;
                this.color = color;
                this.type = type;
                this.life = life;
                this.maxLife = life;
            }
        }
    }
}