package com.abhinav.ownapp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Outline;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.view.ViewOutlineProvider;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

@SuppressWarnings("all")
@SuppressLint("SetTextI18n")
public class ThriveActivity extends AppCompatActivity {

    private static final String TAP_TO_FLIGHT_TEXT = "Tap to fight";
    private int themeState, playgroundTheme, highScore = 0, currentScore = 0, currentDifficulty = 1, lockedRunDifficulty = 1, pauseIconColor = Color.WHITE;
    private int bestEasy = 0, bestMedium = 0, bestDifficult = 0, gamesEasy = 0, gamesMedium = 0, gamesDifficult = 0;
    private boolean isVibrationEnabled = true, isMusicEnabled = true, isEnemySoundEnabled = false, isPlayerFemale = false;
    private SharedPreferences prefs;

    private TextView tvScore, tvBestScore, tvFinalScore, tvTapToStart, tvGameOverTitle, tvNewHighScoreBanner;
    private TextView tvDiffBestEasy, tvDiffBestMed, tvDiffBestDiff;
    private TextView tvPauseScorePill, tvPauseHighScore;
    private PauseScoreTrackView pauseScoreTrackView;
    private PauseTileHolder tileVib, tileMusic, tileEnemySfx, tilePlayground, tileCharacter;
    private LinearLayout scoreContainer, btnPause;
    private RelativeLayout pauseOverlay, gameOverOverlay, difficultyOverlay, openingOverlay;
    private ThriveLobby thriveLobby;
    private RelativeLayout mpResultOverlay;
    private ThriveP2PManager p2pManager;
    private boolean mpRoleIsHost = true, isMultiplayerSession = false;
    private int myMpSlotId = 0, mpSelectedMinutes = 2, mpSelectedDiff = 1;
    private String localPlayerName = "Player";
    private final ThriveLobby.SlotMember[] lobbySquad = {
            new ThriveLobby.SlotMember(), new ThriveLobby.SlotMember(),
            new ThriveLobby.SlotMember(), new ThriveLobby.SlotMember()
    };
    private TextView tvMpResultTitle, tvMpResultScores, btnMpResultReturn;
    private int savedTextColor = Color.WHITE, savedSubTextColor = Color.LTGRAY;
    private ValueAnimator pausePillWidthAnim;
    private ValueAnimator openingAnimator;
    private final Object openingAudioLock = new Object();
    private volatile AudioTrack openingTuneTrack;
    private volatile boolean openingStopped = false;
    private static volatile short[] cachedOpeningTunePcm = null;
    private int lastCutoutLeft = 0, lastCutoutRight = 0;
    private FrameLayout pauseIconContainer;
    private GameIconView pauseIconView;
    private GameOverStatsView statsDashboardView;
    private Thrive2ndActivity gameEngine;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        overridePendingTransition(0, 0);
        EdgeToEdge.enable(this);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }

        setContentView(R.layout.activity_thrive);
        ViewGroup contentView = findViewById(android.R.id.content);
        if (contentView != null) contentView.setPadding(0, 0, 0, 0);
        hideSystemBars();

        final float dp = getResources().getDisplayMetrics().density;
        View root = findViewById(R.id.breakoutRoot);
        RelativeLayout topHUD = findViewById(R.id.topHud);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets cutout = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout());
            lastCutoutLeft = cutout.left; lastCutoutRight = cutout.right;
            if (topHUD != null) { int dp12 = (int) (12 * dp); topHUD.setPadding(dp12 + cutout.left, dp12, dp12 + cutout.right, dp12); }
            if (gameEngine != null) gameEngine.setSafeInsets(cutout.left, cutout.right);
            return WindowInsetsCompat.CONSUMED;
        });

        prefs = getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);
        themeState = prefs.getInt("app_theme_state", -1);
        if (themeState == -1) themeState = prefs.getBoolean(SnakeWidget.PREF_IS_DARK, true) ? 1 : 0;
        playgroundTheme = prefs.getInt("thrive_playground_theme", themeState);

        if (!prefs.contains("thrive_difficulty_v2")) prefs.edit().putInt("thrive_difficulty", 1).putBoolean("thrive_difficulty_v2", true).apply();
        currentDifficulty = prefs.getInt("thrive_difficulty", 1);
        isVibrationEnabled = prefs.getBoolean("thrive_vibration_enabled", true);
        isMusicEnabled = prefs.getBoolean("thrive_music_enabled", true);
        isEnemySoundEnabled = prefs.getBoolean("thrive_enemy_sound_enabled", false);
        isPlayerFemale = prefs.getBoolean("thrive_player_female", false);
        localPlayerName = prefs.getString("thrive_player_name", "Player");

        int legacyHigh = prefs.getInt("thrive_high_score", 0);
        bestEasy = prefs.getInt("thrive_best_easy", 0);
        bestMedium = Math.max(prefs.getInt("thrive_best_medium", 0), legacyHigh);
        bestDifficult = prefs.getInt("thrive_best_difficult", 0);
        gamesEasy = prefs.getInt("thrive_games_easy", 0);
        gamesMedium = prefs.getInt("thrive_games_medium", 0);
        gamesDifficult = prefs.getInt("thrive_games_difficult", 0);
        highScore = getBestForDifficulty(currentDifficulty);

        FrameLayout gameContainer = findViewById(R.id.gameContainer);
        tvScore = findViewById(R.id.tvScore); tvBestScore = findViewById(R.id.tvBestScore);
        tvFinalScore = findViewById(R.id.tvFinalScore); tvTapToStart = findViewById(R.id.tvTapToStart);
        scoreContainer = findViewById(R.id.scoreContainer); tvGameOverTitle = findViewById(R.id.tvGameOverTitle);
        tvNewHighScoreBanner = findViewById(R.id.tvNewHighScoreBanner);

        pauseOverlay = findViewById(R.id.pauseOverlay); gameOverOverlay = findViewById(R.id.gameOverOverlay);
        LinearLayout pauseCard = findViewById(R.id.pauseCard), gameOverCard = findViewById(R.id.gameOverCard);

        btnPause = findViewById(R.id.btnPause); pauseIconContainer = findViewById(R.id.pauseIconContainer);
        pauseIconView = new GameIconView(this); pauseIconContainer.addView(pauseIconView);

        Button btnRestart = findViewById(R.id.btnRestart);
        Button btnQuit = findViewById(R.id.btnQuit);

        // Distinct Theme Palettes: 0 = Sunny Light, 1 = Moonlight Dark, 2 = Space AMOLED
        int bgColor, cardColor, cardStrokeColor, textColor, subTextColor, primaryBtnColor, primaryBtnText, quitBtnColor, pillBgColor, boxBgColor, iconColor;
        if (themeState == 0) {
            bgColor = Color.parseColor("#88C478"); cardColor = Color.parseColor("#F4F7F2"); cardStrokeColor = Color.parseColor("#C6DEC0");
            textColor = Color.parseColor("#1B3022"); subTextColor = Color.parseColor("#4A6B53");
            primaryBtnColor = Color.parseColor("#2E7D32"); primaryBtnText = Color.WHITE; quitBtnColor = Color.parseColor("#DCE7D9");
            pillBgColor = Color.parseColor("#F4F7F2"); boxBgColor = Color.parseColor("#FFFFFF"); iconColor = Color.parseColor("#1B3022");
        } else if (themeState == 1) {
            bgColor = Color.parseColor("#0B192C"); cardColor = Color.parseColor("#10233E"); cardStrokeColor = Color.parseColor("#234B7A");
            textColor = Color.parseColor("#F0F9FF"); subTextColor = Color.parseColor("#93C5FD");
            primaryBtnColor = Color.parseColor("#0284C7"); primaryBtnText = Color.WHITE; quitBtnColor = Color.parseColor("#1B375D");
            pillBgColor = Color.parseColor("#162E4F"); boxBgColor = Color.parseColor("#BAE6FD"); iconColor = Color.parseColor("#082F49");
        } else {
            bgColor = Color.parseColor("#000000"); cardColor = Color.parseColor("#07090F"); cardStrokeColor = Color.parseColor("#2638BDF8");
            textColor = Color.parseColor("#F8FAFC"); subTextColor = Color.parseColor("#94A3B8");
            primaryBtnColor = Color.parseColor("#38BDF8"); primaryBtnText = Color.parseColor("#041322"); quitBtnColor = Color.parseColor("#151A28");
            pillBgColor = Color.parseColor("#111624"); boxBgColor = Color.parseColor("#38BDF8"); iconColor = Color.parseColor("#001C3A");
        }
        pauseIconColor = iconColor;

        getWindow().setBackgroundDrawable(new ColorDrawable(bgColor));
        if (root != null) root.setBackgroundColor(bgColor);
        if (tvTapToStart != null) { tvTapToStart.setText(TAP_TO_FLIGHT_TEXT); tvTapToStart.setTextColor(textColor); }
        savedTextColor = textColor;
        savedSubTextColor = subTextColor;
        tvScore.setSingleLine(true);
        tvBestScore.setSingleLine(true);
        tvScore.setTextColor(textColor);
        tvBestScore.setTextColor(subTextColor);
        tvBestScore.setText("Best: " + highScore);

        tvGameOverTitle.setTextColor(textColor); tvFinalScore.setTextColor(subTextColor);

        if (btnRestart != null) {
            btnRestart.setBackgroundTintList(ColorStateList.valueOf(primaryBtnColor));
            btnRestart.setTextColor(primaryBtnText);
        }
        if (btnQuit != null) {
            btnQuit.setBackgroundTintList(ColorStateList.valueOf(quitBtnColor));
            btnQuit.setTextColor(textColor);
        }

        if (pauseCard != null) {
            setupRedesignedPauseMenu(pauseCard, dp);
        }

        if (gameOverCard != null) {
            GradientDrawable gdGameOver = new GradientDrawable();
            gdGameOver.setColor(cardColor); gdGameOver.setCornerRadius(28f * dp);
            gdGameOver.setStroke((int) (1.8f * dp), cardStrokeColor);
            gameOverCard.setBackground(gdGameOver);
            int pad = (int) (14 * dp);
            gameOverCard.setPadding(pad, (int) (12 * dp), pad, pad);

            DisplayMetrics dm = getResources().getDisplayMetrics();
            int landW = Math.max(dm.widthPixels, dm.heightPixels), landH = Math.min(dm.widthPixels, dm.heightPixels);
            int targetCardW = Math.min((int) (landW * 0.94f), (int) (820 * dp));
            int targetBodyH = Math.max((int) (232 * dp), Math.min((int) (276 * dp), landH - (int) (72 * dp)));

            if (gameOverCard.getParent() instanceof View) {
                View scrollParent = (View) gameOverCard.getParent();
                scrollParent.setVerticalScrollBarEnabled(false); scrollParent.setHorizontalScrollBarEnabled(false);
                if (scrollParent instanceof ScrollView) ((ScrollView) scrollParent).setFillViewport(true);
                ViewGroup.LayoutParams svLp = scrollParent.getLayoutParams();
                if (svLp != null) { svLp.width = targetCardW; svLp.height = ViewGroup.LayoutParams.WRAP_CONTENT; scrollParent.setLayoutParams(svLp); }
            }

            detachFromParent(tvGameOverTitle); detachFromParent(tvNewHighScoreBanner);
            detachFromParent(tvFinalScore); detachFromParent(btnRestart); detachFromParent(btnQuit);
            gameOverCard.removeAllViews();

            LinearLayout headerRow = new LinearLayout(this);
            headerRow.setOrientation(LinearLayout.HORIZONTAL); headerRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hdrLp.bottomMargin = (int) (10 * dp); headerRow.setLayoutParams(hdrLp);

            tvGameOverTitle.setTextSize(20f);
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            titleLp.rightMargin = (int) (12 * dp); tvGameOverTitle.setLayoutParams(titleLp);
            headerRow.addView(tvGameOverTitle);

            if (tvNewHighScoreBanner != null) {
                tvNewHighScoreBanner.setTextSize(12f);
                LinearLayout.LayoutParams banLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                banLp.rightMargin = (int) (12 * dp); tvNewHighScoreBanner.setLayoutParams(banLp);
                headerRow.addView(tvNewHighScoreBanner);
            }

            TextView btnChangeMode = new TextView(this);
            btnChangeMode.setText("Change Mode");
            btnChangeMode.setTextSize(11.5f);
            btnChangeMode.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            btnChangeMode.setTextColor(textColor);
            GradientDrawable cmBg = new GradientDrawable();
            cmBg.setColor(quitBtnColor); cmBg.setCornerRadius(100f * dp);
            cmBg.setStroke((int) (1.2f * dp), cardStrokeColor);
            btnChangeMode.setBackground(cmBg);
            btnChangeMode.setPadding((int) (12 * dp), (int) (5 * dp), (int) (12 * dp), (int) (5 * dp));
            LinearLayout.LayoutParams cmLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cmLp.rightMargin = (int) (10 * dp);
            btnChangeMode.setLayoutParams(cmLp);
            btnChangeMode.setOnClickListener(v -> {
                hideOverlaySmoothly(gameOverOverlay);
                if (tvNewHighScoreBanner != null) tvNewHighScoreBanner.setVisibility(View.GONE);
                refreshDifficultyOverlayBests();
                showOverlaySmoothly(difficultyOverlay);
            });
            headerRow.addView(btnChangeMode);

            tvFinalScore.setTextSize(14.5f); tvFinalScore.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            tvFinalScore.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            headerRow.addView(tvFinalScore);
            gameOverCard.addView(headerRow);

            LinearLayout mainRow = new LinearLayout(this);
            mainRow.setOrientation(LinearLayout.HORIZONTAL); mainRow.setGravity(Gravity.CENTER_VERTICAL);
            mainRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, targetBodyH));

            // 1. LEFT COLUMN: Play Again & Quit Buttons
            LinearLayout leftBtnCol = new LinearLayout(this);
            leftBtnCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams btnColLp = new LinearLayout.LayoutParams((int) (128 * dp), ViewGroup.LayoutParams.MATCH_PARENT);
            btnColLp.rightMargin = (int) (10 * dp);
            leftBtnCol.setLayoutParams(btnColLp);

            if (btnRestart != null) {
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.15f);
                rLp.bottomMargin = (int) (8 * dp); btnRestart.setLayoutParams(rLp);
                btnRestart.setTextSize(15f); btnRestart.setAllCaps(false);
                mainRow.post(() -> btnRestart.setPadding(0, 0, 0, 0));
                leftBtnCol.addView(btnRestart);
            }
            if (btnQuit != null) {
                LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.85f);
                btnQuit.setLayoutParams(qLp); btnQuit.setTextSize(14.5f); btnQuit.setAllCaps(false);
                leftBtnCol.addView(btnQuit);
            }
            mainRow.addView(leftBtnCol);

            // 2. CENTER + RIGHT: Stats Dashboard (Center) & Death Snapshot (Right)
            statsDashboardView = new GameOverStatsView(this, themeState);
            statsDashboardView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            mainRow.addView(statsDashboardView);

            gameOverCard.addView(mainRow);
        }

        if (btnPause != null) {
            btnPause.setBackground(createPillShape(pillBgColor));
            pauseIconContainer.setBackground(createBoxShape(boxBgColor));
            pauseIconView.setIcon(GameIconView.ICON_PAUSE, iconColor);
        }

        if (btnPause != null) {
            btnPause.setOnClickListener(v -> {
                if (gameEngine != null) gameEngine.pauseGame();
                refreshPauseMenuUI();
                showOverlaySmoothly(pauseOverlay);
                fadeOutHudSmoothly(btnPause);
                pauseIconView.setIcon(GameIconView.ICON_PLAY, iconColor);
            });
        }
        if (btnRestart != null) {
            btnRestart.setOnClickListener(v -> {
                hideOverlaySmoothly(gameOverOverlay);
                currentScore = 0;
                if (tvNewHighScoreBanner != null) tvNewHighScoreBanner.setVisibility(View.GONE);
                if (scoreContainer != null && scoreContainer.getVisibility() == View.VISIBLE) {
                    final int startWidth = btnPause.getWidth();
                    scoreContainer.setVisibility(View.GONE); tvTapToStart.setText(TAP_TO_FLIGHT_TEXT); tvTapToStart.setVisibility(View.VISIBLE);
                    btnPause.measure(View.MeasureSpec.makeMeasureSpec(((View) btnPause.getParent()).getWidth(), View.MeasureSpec.AT_MOST),
                            View.MeasureSpec.makeMeasureSpec(((View) btnPause.getParent()).getHeight(), View.MeasureSpec.AT_MOST));
                    final int targetWidth = btnPause.getMeasuredWidth();
                    scoreContainer.setVisibility(View.VISIBLE); tvTapToStart.setVisibility(View.GONE);

                    String tapStr = TAP_TO_FLIGHT_TEXT, curScoreStr = tvScore.getText().toString(), bestScoreStr = tvBestScore.getText().toString();
                    ValueAnimator widthAnimator = ValueAnimator.ofInt(startWidth, targetWidth);
                    widthAnimator.addUpdateListener(a -> { ViewGroup.LayoutParams lp = btnPause.getLayoutParams(); lp.width = (Integer) a.getAnimatedValue(); btnPause.setLayoutParams(lp); });
                    widthAnimator.addListener(new AnimatorListenerAdapter() {
                        @Override public void onAnimationEnd(Animator a) { ViewGroup.LayoutParams lp = btnPause.getLayoutParams(); lp.width = ViewGroup.LayoutParams.WRAP_CONTENT; btnPause.setLayoutParams(lp); }
                    });
                    widthAnimator.setDuration(400); widthAnimator.setInterpolator(new DecelerateInterpolator());

                    ValueAnimator textAnimator = ValueAnimator.ofFloat(0f, 1f);
                    textAnimator.addUpdateListener(anim -> {
                        float f = anim.getAnimatedFraction();
                        if (f < 0.4f) {
                            float ef = 1f - (f / 0.4f);
                            tvScore.setText(curScoreStr.substring(0, (int) (curScoreStr.length() * ef)));
                            tvBestScore.setText(bestScoreStr.substring(0, (int) (bestScoreStr.length() * ef)));
                        } else {
                            if (scoreContainer.getVisibility() == View.VISIBLE) { scoreContainer.setVisibility(View.GONE); tvTapToStart.setVisibility(View.VISIBLE); }
                            tvTapToStart.setText(tapStr.substring(0, (int) (tapStr.length() * ((f - 0.4f) / 0.6f))));
                        }
                    });
                    textAnimator.addListener(new AnimatorListenerAdapter() {
                        @Override public void onAnimationEnd(Animator a) { tvScore.setText("Score: 0"); tvBestScore.setText(bestScoreStr); tvTapToStart.setText(tapStr); }
                    });
                    textAnimator.setDuration(400); widthAnimator.start(); textAnimator.start();
                } else {
                    if (scoreContainer != null) scoreContainer.setVisibility(View.GONE);
                    if (tvTapToStart != null) { tvTapToStart.setText(TAP_TO_FLIGHT_TEXT); tvTapToStart.setVisibility(View.VISIBLE); }
                    tvScore.setText("Score: 0");
                }
                fadeInHudSmoothly(btnPause); pauseIconView.setIcon(GameIconView.ICON_PAUSE, iconColor);
                if (gameEngine != null) gameEngine.resetGame();
                hideSystemBars();
            });
        }
        if (btnQuit != null) btnQuit.setOnClickListener(v -> finish());

        lockedRunDifficulty = currentDifficulty;
        if (btnPause != null) btnPause.setVisibility(View.INVISIBLE);

        // Hide gameContainer on Frame 1 so opening splash renders instantly with zero lag
        if (gameContainer != null) gameContainer.setVisibility(View.INVISIBLE);
        setupDifficultyOverlay(root, dp, cardColor, cardStrokeColor, textColor, subTextColor, quitBtnColor);
        startOpeningLoadingAnimation(root, dp, bgColor, cardColor, primaryBtnColor, cardStrokeColor);

        // Build game engine & pre-bake all heavy textures off-screen while opening splash plays
        final int finalTextColor = textColor;
        root.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            gameEngine = new Thrive2ndActivity(this, themeState);
            gameEngine.setSafeInsets(lastCutoutLeft, lastCutoutRight);
            gameEngine.setPlaygroundTheme(playgroundTheme);
            gameEngine.setPlayerFemale(isPlayerFemale);
            gameEngine.setVibrationEnabled(isVibrationEnabled);
            gameEngine.setMusicEnabled(isMusicEnabled);
            gameEngine.setEnemySoundEnabled(isEnemySoundEnabled);
            gameEngine.setDifficulty(lockedRunDifficulty);
            if (gameContainer != null) gameContainer.addView(gameEngine);

            gameEngine.setGameListener(new Thrive2ndActivity.GameListener() {
                @Override
                public void onScoreUpdated(int score) {
                    currentScore = score;
                    if (!isMultiplayerSession) {
                        tvScore.setText("Score: " + score);
                    }
                }

                @Override
                public void onGameOver(int finalScore, int killsDone, int[] weaponUsage, int[] powerUpUsage, Bitmap deathSnapshot, String deathCause) {
                    currentScore = finalScore;
                    tvGameOverTitle.setTextColor(finalTextColor);
                    int runDiff = lockedRunDifficulty;
                    SharedPreferences.Editor editor = prefs.edit();
                    if (runDiff == 0) { gamesEasy++; editor.putInt("thrive_games_easy", gamesEasy); }
                    else if (runDiff == 1) { gamesMedium++; editor.putInt("thrive_games_medium", gamesMedium); }
                    else { gamesDifficult++; editor.putInt("thrive_games_difficult", gamesDifficult); }

                    int modeBest = getBestForDifficulty(runDiff);
                    if (finalScore > modeBest && finalScore > 0) {
                        if (runDiff == 0) { bestEasy = finalScore; editor.putInt("thrive_best_easy", bestEasy); }
                        else if (runDiff == 1) { bestMedium = finalScore; editor.putInt("thrive_best_medium", bestMedium); }
                        else { bestDifficult = finalScore; editor.putInt("thrive_best_difficult", bestDifficult); }
                        highScore = finalScore;
                        editor.putInt("thrive_high_score", Math.max(bestEasy, Math.max(bestMedium, bestDifficult)));
                        tvBestScore.setText("Best: " + highScore);
                        if (tvNewHighScoreBanner != null) tvNewHighScoreBanner.setVisibility(View.VISIBLE);
                    } else if (tvNewHighScoreBanner != null) {
                        tvNewHighScoreBanner.setVisibility(View.GONE);
                    }
                    editor.apply();

                    String[] modeNames = {"Easy", "Medium", "Difficult"};
                    tvFinalScore.setText("Score: " + finalScore + "  •  Kills: " + killsDone + "  (" + modeNames[runDiff] + ")");

                    if (statsDashboardView != null) {
                        statsDashboardView.updateStats(bestEasy, bestMedium, bestDifficult,
                                gamesEasy, gamesMedium, gamesDifficult, killsDone, weaponUsage, powerUpUsage, runDiff, deathSnapshot, deathCause);
                    }
                    showOverlaySmoothly(gameOverOverlay);
                    fadeOutHudSmoothly(btnPause);
                }

                @Override
                public void onGameStarted() {
                    if (isMultiplayerSession) return;
                    if (tvTapToStart != null && tvTapToStart.getVisibility() == View.VISIBLE) {
                        final int startWidth = btnPause.getWidth();
                        tvTapToStart.setVisibility(View.GONE); scoreContainer.setVisibility(View.VISIBLE);
                        btnPause.measure(View.MeasureSpec.makeMeasureSpec(((View) btnPause.getParent()).getWidth(), View.MeasureSpec.AT_MOST),
                                View.MeasureSpec.makeMeasureSpec(((View) btnPause.getParent()).getHeight(), View.MeasureSpec.AT_MOST));
                        final int targetWidth = btnPause.getMeasuredWidth();
                        tvTapToStart.setVisibility(View.VISIBLE); scoreContainer.setVisibility(View.GONE); scoreContainer.setAlpha(1f);

                        String tapStr = TAP_TO_FLIGHT_TEXT, curScoreStr = "Score: 0", bestScoreStr = tvBestScore.getText().toString();
                        ValueAnimator widthAnimator = ValueAnimator.ofInt(startWidth, targetWidth);
                        widthAnimator.addUpdateListener(a -> { ViewGroup.LayoutParams lp = btnPause.getLayoutParams(); lp.width = (Integer) a.getAnimatedValue(); btnPause.setLayoutParams(lp); });
                        widthAnimator.addListener(new AnimatorListenerAdapter() {
                            @Override public void onAnimationEnd(Animator a) { ViewGroup.LayoutParams lp = btnPause.getLayoutParams(); lp.width = ViewGroup.LayoutParams.WRAP_CONTENT; btnPause.setLayoutParams(lp); }
                        });
                        widthAnimator.setDuration(400); widthAnimator.setInterpolator(new DecelerateInterpolator());

                        ValueAnimator textAnimator = ValueAnimator.ofFloat(0f, 1f);
                        textAnimator.addUpdateListener(anim -> {
                            float f = anim.getAnimatedFraction();
                            if (f < 0.4f) {
                                tvTapToStart.setText(tapStr.substring(0, (int) (tapStr.length() * (1f - (f / 0.4f)))));
                            } else {
                                if (tvTapToStart.getVisibility() == View.VISIBLE) { tvTapToStart.setVisibility(View.GONE); scoreContainer.setVisibility(View.VISIBLE); }
                                float tf = (f - 0.4f) / 0.6f;
                                tvScore.setText(curScoreStr.substring(0, (int) (curScoreStr.length() * tf)));
                                tvBestScore.setText(bestScoreStr.substring(0, (int) (bestScoreStr.length() * tf)));
                            }
                        });
                        textAnimator.addListener(new AnimatorListenerAdapter() {
                            @Override public void onAnimationEnd(Animator a) { tvScore.setText(curScoreStr); tvBestScore.setText(bestScoreStr); tvTapToStart.setText(tapStr); }
                        });
                        textAnimator.setDuration(400); widthAnimator.start(); textAnimator.start();
                    }
                }
            });

            // Pre-bake ground, trees & space sprites on background thread, then reveal seamlessly
            gameEngine.prewarmVisualAssets(() -> {
                if (!isFinishing() && !isDestroyed() && gameContainer != null) {
                    gameContainer.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    private void detachFromParent(View v) { if (v != null && v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v); }
    private int getBestForDifficulty(int diff) { return (diff == 0) ? bestEasy : (diff == 1 ? bestMedium : bestDifficult); }

    private void hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT); getWindow().setNavigationBarColor(Color.TRANSPARENT);
        ViewGroup contentView = findViewById(android.R.id.content);
        if (contentView != null) contentView.setPadding(0, 0, 0, 0);
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            controller.hide(WindowInsetsCompat.Type.systemBars());
            controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) { super.onWindowFocusChanged(hasFocus); if (hasFocus) hideSystemBars(); }
    @Override protected void onResume() { super.onResume(); hideSystemBars(); }

    private void setupDifficultyOverlay(View root, float dp, int cardColor, int cardStrokeColor, int textColor, int subTextColor, int quitBtnColor) {
        if (!(root instanceof ViewGroup)) return;

        int tileBg, colEasy, colMed, colDiff;
        int mpFill, mpStroke, mpText, exitFill, exitStroke, exitText;
        if (themeState == 0) {
            tileBg = Color.parseColor("#E2ECE0");
            colEasy = Color.parseColor("#16A34A"); colMed = Color.parseColor("#0284C7"); colDiff = Color.parseColor("#DC2626");
            mpFill = Color.parseColor("#0284C7"); mpStroke = Color.parseColor("#0369A1"); mpText = Color.WHITE;
            exitFill = Color.parseColor("#FDE8E8"); exitStroke = Color.parseColor("#FCA5A5"); exitText = Color.parseColor("#B91C1C");
        } else if (themeState == 1) {
            tileBg = Color.parseColor("#183258");
            colEasy = Color.parseColor("#34D399"); colMed = Color.parseColor("#38BDF8"); colDiff = Color.parseColor("#FB7185");
            mpFill = Color.parseColor("#0284C7"); mpStroke = Color.parseColor("#38BDF8"); mpText = Color.WHITE;
            exitFill = Color.parseColor("#2B1626"); exitStroke = Color.parseColor("#FB7185"); exitText = Color.parseColor("#FDA4AF");
        } else {
            tileBg = Color.parseColor("#121624");
            colEasy = Color.parseColor("#4ADE80"); colMed = Color.parseColor("#38BDF8"); colDiff = Color.parseColor("#F43F5E");
            mpFill = Color.parseColor("#38BDF8"); mpStroke = Color.parseColor("#7DD3FC"); mpText = Color.parseColor("#041322");
            exitFill = Color.parseColor("#1E1016"); exitStroke = Color.parseColor("#F43F5E"); exitText = Color.parseColor("#FB7185");
        }

        difficultyOverlay = new RelativeLayout(this);
        difficultyOverlay.setBackgroundColor(Color.parseColor("#BA000000"));
        difficultyOverlay.setClickable(true);
        difficultyOverlay.setFocusable(true);
        difficultyOverlay.setElevation(24f * dp);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int landW = Math.max(dm.widthPixels, dm.heightPixels);
        int cardW = Math.min((int) (landW * 0.86f), (int) (620 * dp));
        int gap = (int) (10 * dp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(cardColor);
        cardBg.setCornerRadius(28f * dp);
        cardBg.setStroke((int) (1.8f * dp), cardStrokeColor);
        card.setBackground(cardBg);
        int padH = (int) (20 * dp), padV = (int) (18 * dp);
        card.setPadding(padH, padV, padH, padV);

        RelativeLayout.LayoutParams cardLp = new RelativeLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.addRule(RelativeLayout.CENTER_IN_PARENT);
        card.setLayoutParams(cardLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("SELECT DIFFICULTY");
        tvTitle.setTextSize(19.5f);
        tvTitle.setLetterSpacing(0.05f);
        tvTitle.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tvTitle.setTextColor(textColor);
        tvTitle.setGravity(Gravity.CENTER);
        card.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText("Difficulty stays locked until the match ends");
        tvSub.setTextSize(12f);
        tvSub.setTextColor(subTextColor);
        tvSub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = (int) (4 * dp);
        subLp.bottomMargin = (int) (14 * dp);
        tvSub.setLayoutParams(subLp);
        card.addView(tvSub);

        // ROW 1: 3 Equal-Size Difficulty Cards
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (108 * dp)));

        tvDiffBestEasy = new TextView(this);
        tvDiffBestMed = new TextView(this);
        tvDiffBestDiff = new TextView(this);

        row.addView(createDifficultyOptionCard(0, "EASY", "Relaxed Pace\nLower Enemy HP", colEasy, tileBg, textColor, subTextColor, tvDiffBestEasy, dp, gap));
        row.addView(createDifficultyOptionCard(1, "MEDIUM", "Balanced Combat\nTactical Fight", colMed, tileBg, textColor, subTextColor, tvDiffBestMed, dp, gap));
        row.addView(createDifficultyOptionCard(2, "DIFFICULT", "Fast Enemies\nRuthless Fight", colDiff, tileBg, textColor, subTextColor, tvDiffBestDiff, dp, 0));
        card.addView(row);

        // ROW 2: Full-Width Uniform Action Buttons (Identical 50/50 Size & Matching Style)
        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (48 * dp));
        brLp.topMargin = (int) (12 * dp);
        bottomRow.setLayoutParams(brLp);

        TextView btnMp = new TextView(this);
        btnMp.setText("MULTIPLAYER");
        btnMp.setTextSize(14f);
        btnMp.setLetterSpacing(0.05f);
        btnMp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        btnMp.setTextColor(mpText);
        btnMp.setGravity(Gravity.CENTER);
        btnMp.setSingleLine(true);
        GradientDrawable mpBg = new GradientDrawable();
        mpBg.setColor(mpFill);
        mpBg.setCornerRadius(18f * dp);
        mpBg.setStroke((int) (1.6f * dp), mpStroke);
        btnMp.setBackground(mpBg);
        LinearLayout.LayoutParams mpLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        mpLp.rightMargin = gap;
        btnMp.setLayoutParams(mpLp);
        btnMp.setOnClickListener(v -> openMultiplayerLobby(root, dp, cardColor, cardStrokeColor, textColor, subTextColor, quitBtnColor, colMed));
        bottomRow.addView(btnMp);

        TextView btnExit = new TextView(this);
        btnExit.setText("EXIT GAME");
        btnExit.setTextSize(14f);
        btnExit.setLetterSpacing(0.05f);
        btnExit.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        btnExit.setTextColor(exitText);
        btnExit.setGravity(Gravity.CENTER);
        btnExit.setSingleLine(true);
        GradientDrawable exitBg = new GradientDrawable();
        exitBg.setColor(exitFill);
        exitBg.setCornerRadius(18f * dp);
        exitBg.setStroke((int) (1.6f * dp), exitStroke);
        btnExit.setBackground(exitBg);
        btnExit.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        btnExit.setOnClickListener(v -> finish());
        bottomRow.addView(btnExit);

        card.addView(bottomRow);

        refreshDifficultyOverlayBests();
        difficultyOverlay.addView(card);
        ((ViewGroup) root).addView(difficultyOverlay, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private LinearLayout createDifficultyOptionCard(int diff, String title, String desc, int accentColor,
                                                    int tileBg, int textColor, int subTextColor,
                                                    TextView bestView, float dp, int rightMarginPx) {
        LinearLayout opt = new LinearLayout(this);
        opt.setOrientation(LinearLayout.VERTICAL);
        opt.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(tileBg);
        bg.setCornerRadius(18f * dp);
        bg.setStroke((int) (1.8f * dp), accentColor);
        opt.setBackground(bg);
        int pad = (int) (10 * dp);
        opt.setPadding(pad, (int) (10 * dp), pad, (int) (10 * dp));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (rightMarginPx > 0) lp.rightMargin = rightMarginPx;
        opt.setLayoutParams(lp);

        TextView tvName = new TextView(this);
        tvName.setText(title);
        tvName.setTextSize(15f);
        tvName.setLetterSpacing(0.04f);
        tvName.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tvName.setTextColor(accentColor);
        tvName.setGravity(Gravity.CENTER);
        opt.addView(tvName);

        TextView tvDesc = new TextView(this);
        tvDesc.setText(desc);
        tvDesc.setTextSize(11f);
        tvDesc.setTextColor(subTextColor);
        tvDesc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = (int) (5 * dp);
        dLp.bottomMargin = (int) (8 * dp);
        tvDesc.setLayoutParams(dLp);
        opt.addView(tvDesc);

        bestView.setTextSize(12.5f);
        bestView.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        bestView.setTextColor(textColor);
        bestView.setGravity(Gravity.CENTER);
        opt.addView(bestView);

        opt.setOnClickListener(v -> selectDifficultyAndStart(diff));
        return opt;
    }

    private LinearLayout createDifficultyOptionCard(int diff, String title, String desc, int accentColor,
                                                    int tileBg, int textColor, int subTextColor,
                                                    TextView bestView, float dp, boolean addRightMargin) {
        LinearLayout opt = new LinearLayout(this);
        opt.setOrientation(LinearLayout.VERTICAL);
        opt.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(tileBg);
        bg.setCornerRadius(20f * dp);
        bg.setStroke((int) (2.0f * dp), accentColor);
        opt.setBackground(bg);
        int pad = (int) (12 * dp);
        opt.setPadding(pad, (int) (14 * dp), pad, (int) (14 * dp));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (addRightMargin) lp.rightMargin = (int) (10 * dp);
        opt.setLayoutParams(lp);

        TextView tvName = new TextView(this);
        tvName.setText(title);
        tvName.setTextSize(15f);
        tvName.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tvName.setTextColor(accentColor);
        tvName.setGravity(Gravity.CENTER);
        opt.addView(tvName);

        TextView tvDesc = new TextView(this);
        tvDesc.setText(desc);
        tvDesc.setTextSize(11f);
        tvDesc.setTextColor(subTextColor);
        tvDesc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = (int) (6 * dp);
        dLp.bottomMargin = (int) (10 * dp);
        tvDesc.setLayoutParams(dLp);
        opt.addView(tvDesc);

        bestView.setTextSize(12.5f);
        bestView.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        bestView.setTextColor(textColor);
        bestView.setGravity(Gravity.CENTER);
        opt.addView(bestView);

        opt.setOnClickListener(v -> selectDifficultyAndStart(diff));
        return opt;
    }

    private void refreshDifficultyOverlayBests() {
        if (tvDiffBestEasy != null) tvDiffBestEasy.setText("Best: " + bestEasy);
        if (tvDiffBestMed != null) tvDiffBestMed.setText("Best: " + bestMedium);
        if (tvDiffBestDiff != null) tvDiffBestDiff.setText("Best: " + bestDifficult);
    }

    private void selectDifficultyAndStart(int diff) {
        currentDifficulty = diff;
        lockedRunDifficulty = diff;
        currentScore = 0;
        prefs.edit().putInt("thrive_difficulty", currentDifficulty).apply();
        highScore = getBestForDifficulty(lockedRunDifficulty);

        isMultiplayerSession = false;
        if (pausePillWidthAnim != null) { pausePillWidthAnim.cancel(); pausePillWidthAnim = null; }
        if (btnPause != null) {
            ViewGroup.LayoutParams lp = btnPause.getLayoutParams();
            if (lp != null) { lp.width = ViewGroup.LayoutParams.WRAP_CONTENT; btnPause.setLayoutParams(lp); }
        }
        if (tvScore != null) { tvScore.setTextColor(savedTextColor); tvScore.setText("Score: 0"); }
        if (tvBestScore != null) { tvBestScore.setTextColor(savedSubTextColor); tvBestScore.setText("Best: " + highScore); }
        if (scoreContainer != null) scoreContainer.setVisibility(View.GONE);
        if (tvTapToStart != null) { tvTapToStart.setText(TAP_TO_FLIGHT_TEXT); tvTapToStart.setVisibility(View.VISIBLE); }
        if (tvNewHighScoreBanner != null) tvNewHighScoreBanner.setVisibility(View.GONE);
        if (pauseIconView != null) pauseIconView.setIcon(GameIconView.ICON_PAUSE, pauseIconColor);

        if (gameEngine != null) {
            gameEngine.disableMultiplayerMode();
            gameEngine.setDifficulty(lockedRunDifficulty);
            gameEngine.resetGame();
        }
        refreshPauseMenuUI();
        hideOverlaySmoothly(difficultyOverlay);
        fadeInHudSmoothly(btnPause);
        hideSystemBars();
    }

    // =========================================================================
    // PERSISTENT 4-PLAYER SQUAD LOBBY (THRIVELOBBY) + MATCH RESULTS CONTROLLER
    // =========================================================================
    private void openMultiplayerLobby(View root, float dp, int cardColor, int cardStrokeColor,
                                      int textColor, int subTextColor, int quitBtnColor, int accentColor) {
        if (!(root instanceof ViewGroup)) return;
        hideOverlaySmoothly(difficultyOverlay);

        if (thriveLobby == null) {
            thriveLobby = new ThriveLobby(this, themeState, new ThriveLobby.LobbyCallback() {
                @Override public void onRoleChanged(boolean asHost) { initLobbyNetwork(asHost); }
                @Override public void onInviteFriendToSlot(int slotId, String friendCode) {
                    if (p2pManager != null) p2pManager.connectToPeerInSlot(slotId, friendCode);
                }
                @Override public void onJoinHostCode(String hostCode) {
                    if (p2pManager != null) p2pManager.connectToPeerInSlot(0, hostCode);
                }
                @Override public void onKickSlot(int slotId) {
                    if (!mpRoleIsHost || slotId < 1 || slotId > 3) return;
                    if (p2pManager != null) p2pManager.disconnectPeer(slotId);
                    lobbySquad[slotId].occupied = false; lobbySquad[slotId].ready = false;
                    syncLobbyUIAndBroadcastRoster();
                }
                @Override public void onLocalNameChanged(String newName) {
                    localPlayerName = newName;
                    prefs.edit().putString("thrive_player_name", localPlayerName).apply();
                    lobbySquad[myMpSlotId].name = localPlayerName;
                    if (mpRoleIsHost) syncLobbyUIAndBroadcastRoster(); else sendClientProfileToHost();
                }
                @Override public void onLocalGenderToggled(boolean newFemale) {
                    isPlayerFemale = newFemale;
                    prefs.edit().putBoolean("thrive_player_female", isPlayerFemale).apply();
                    if (gameEngine != null) gameEngine.setPlayerFemale(isPlayerFemale);
                    lobbySquad[myMpSlotId].female = isPlayerFemale;
                    if (mpRoleIsHost) syncLobbyUIAndBroadcastRoster(); else sendClientProfileToHost();
                }
                @Override public void onLocalReadyToggled(boolean newReady) {
                    lobbySquad[myMpSlotId].ready = newReady;
                    if (!mpRoleIsHost) sendClientProfileToHost();
                }
                @Override public void onMatchSettingsChanged(int minutes, int difficulty, int pgTheme) {
                    mpSelectedMinutes = minutes; mpSelectedDiff = difficulty; playgroundTheme = pgTheme;
                    prefs.edit().putInt("thrive_playground_theme", playgroundTheme).apply();
                    if (gameEngine != null) gameEngine.setPlaygroundTheme(playgroundTheme);
                    if (mpRoleIsHost) syncLobbyUIAndBroadcastRoster();
                }
                @Override public void onHostStartMatch() { startSquadMatchAsHost(); }
                @Override public void onLeaveLobby() { leaveMultiplayerCompletely(); }
            });
            thriveLobby.setElevation(28f * dp);
            thriveLobby.setVisibility(View.GONE);
            ((ViewGroup) root).addView(thriveLobby, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            buildSquadResultOverlay((ViewGroup) root, dp, cardColor, cardStrokeColor, textColor, subTextColor, quitBtnColor, accentColor);
        }

        showOverlaySmoothly(thriveLobby);
        initLobbyNetwork(true);
    }

    private void initLobbyNetwork(boolean asHost) {
        if (p2pManager != null) {
            if (mpRoleIsHost) p2pManager.closeAsHost(); else p2pManager.closeAsClient();
        }
        mpRoleIsHost = asHost;
        myMpSlotId = asHost ? 0 : 1;
        for (int i = 0; i < 4; i++) {
            lobbySquad[i].occupied = false; lobbySquad[i].name = "Player " + (i + 1);
            lobbySquad[i].female = false; lobbySquad[i].ready = false;
        }
        lobbySquad[myMpSlotId].occupied = true;
        lobbySquad[myMpSlotId].name = localPlayerName;
        lobbySquad[myMpSlotId].female = isPlayerFemale;
        lobbySquad[myMpSlotId].ready = asHost;

        if (thriveLobby != null) {
            thriveLobby.setInviteCode("Generating code...");
            thriveLobby.setLobbyState(mpRoleIsHost, myMpSlotId, mpSelectedMinutes, mpSelectedDiff, playgroundTheme, lobbySquad);
        }

        p2pManager = new ThriveP2PManager(new ThriveP2PManager.P2PListener() {
            @Override public void onRoomCodeReady(String roomCode) {
                if (thriveLobby != null) thriveLobby.setInviteCode(roomCode);
            }
            @Override public void onStatusChanged(String status) {
                if (thriveLobby != null) thriveLobby.setStatusMessage(status);
            }
            @Override public void onPeerConnected(int peerId) {
                if (mpRoleIsHost && peerId >= 1 && peerId <= 3) {
                    lobbySquad[peerId].occupied = true;
                    lobbySquad[peerId].name = "Friend " + peerId;
                    lobbySquad[peerId].ready = false;
                    syncLobbyUIAndBroadcastRoster();
                } else if (!mpRoleIsHost) {
                    sendClientProfileToHost();
                }
            }
            @Override public void onPacketReceived(int peerId, String message) {
                if (message.startsWith("PROF|") && mpRoleIsHost && peerId >= 1 && peerId <= 3) {
                    String[] p = message.split("\\|");
                    if (p.length >= 4) {
                        lobbySquad[peerId].occupied = true;
                        lobbySquad[peerId].name = ThriveLobby.sanitizeName(p[1], "Friend " + peerId);
                        lobbySquad[peerId].female = "1".equals(p[2]);
                        lobbySquad[peerId].ready = "1".equals(p[3]);
                        runOnUiThread(() -> syncLobbyUIAndBroadcastRoster());
                    }
                    return;
                }
                if (message.startsWith("ROSTER|") && !mpRoleIsHost) {
                    applyRosterFromHost(message);
                    return;
                }
                if (message.startsWith("START|") && !mpRoleIsHost) {
                    handleStartPacketOnClient(message);
                    return;
                }
                if ("RETURN_LOBBY".equals(message) && !mpRoleIsHost) {
                    runOnUiThread(() -> returnToPersistentLobby());
                    return;
                }
                if (gameEngine != null) gameEngine.onP2PPacketReceived(peerId, message);
            }
            @Override public void onPeerDisconnected(int peerId, String reason) {
                if (mpRoleIsHost && peerId >= 1 && peerId <= 3) {
                    String leftName = lobbySquad[peerId].name;
                    lobbySquad[peerId].occupied = false; lobbySquad[peerId].ready = false;
                    Toast.makeText(ThriveActivity.this, leftName + " left the squad", Toast.LENGTH_SHORT).show();
                    if (isMultiplayerSession && gameEngine != null) gameEngine.removeMultiplayerPeer(peerId);
                    syncLobbyUIAndBroadcastRoster();
                }
            }
            @Override public void onHostClosedLobby() {
                Toast.makeText(ThriveActivity.this, "Host left — squad disconnected", Toast.LENGTH_SHORT).show();
                leaveMultiplayerCompletely();
            }
        });
        p2pManager.discoverStunCode(asHost);
    }

    private void sendClientProfileToHost() {
        if (p2pManager != null && !mpRoleIsHost) {
            p2pManager.sendToPeer(0, "PROF|" + ThriveLobby.sanitizeName(localPlayerName, "Player")
                    + "|" + (isPlayerFemale ? 1 : 0) + "|" + (lobbySquad[myMpSlotId].ready ? 1 : 0));
        }
    }

    private void syncLobbyUIAndBroadcastRoster() {
        if (thriveLobby != null) {
            thriveLobby.setLobbyState(mpRoleIsHost, myMpSlotId, mpSelectedMinutes, mpSelectedDiff, playgroundTheme, lobbySquad);
        }
        if (mpRoleIsHost && p2pManager != null) {
            StringBuilder roster = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                if (i > 0) roster.append(';');
                ThriveLobby.SlotMember m = lobbySquad[i];
                roster.append(m.occupied ? 1 : 0).append(',').append(ThriveLobby.sanitizeName(m.name, "Player")).append(',')
                        .append(m.female ? 1 : 0).append(',').append(m.ready ? 1 : 0);
            }
            for (int s = 1; s <= 3; s++) {
                if (p2pManager.isPeerConnected(s)) {
                    p2pManager.sendToPeer(s, "ROSTER|" + s + "|" + mpSelectedDiff + "|" + mpSelectedMinutes + "|" + playgroundTheme + "|" + roster);
                }
            }
        }
    }

    private void applyRosterFromHost(String msg) {
        String[] p = msg.split("\\|");
        if (p.length < 6) return;
        try {
            myMpSlotId = Math.max(1, Math.min(3, Integer.parseInt(p[1])));
            mpSelectedDiff = Integer.parseInt(p[2]);
            mpSelectedMinutes = Integer.parseInt(p[3]);
            playgroundTheme = Integer.parseInt(p[4]);
            String[] items = p[5].split(";");
            for (int i = 0; i < 4 && i < items.length; i++) {
                String[] f = items[i].split(",");
                if (f.length >= 4) {
                    lobbySquad[i].occupied = "1".equals(f[0]);
                    lobbySquad[i].name = f[1];
                    lobbySquad[i].female = "1".equals(f[2]);
                    lobbySquad[i].ready = "1".equals(f[3]);
                }
            }
            runOnUiThread(() -> {
                if (gameEngine != null) gameEngine.setPlaygroundTheme(playgroundTheme);
                if (thriveLobby != null) thriveLobby.setLobbyState(false, myMpSlotId, mpSelectedMinutes, mpSelectedDiff, playgroundTheme, lobbySquad);
            });
        } catch (Exception ignored) {}
    }

    private void startSquadMatchAsHost() {
        if (!mpRoleIsHost || p2pManager == null || p2pManager.getConnectedFriendCount() < 1) return;
        long seed = System.currentTimeMillis() & 0xFFFFFFL;
        int durSec = Math.max(60, mpSelectedMinutes * 60);

        StringBuilder roster = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) roster.append(';');
            roster.append(lobbySquad[i].occupied ? 1 : 0).append(',')
                    .append(ThriveLobby.sanitizeName(lobbySquad[i].name, "Player")).append(',')
                    .append(lobbySquad[i].female ? 1 : 0);
        }
        String startPkt = "START|" + seed + "|" + mpSelectedDiff + "|" + durSec + "|" + playgroundTheme + "|" + roster;
        p2pManager.broadcast(startPkt);
        p2pManager.broadcast(startPkt);
        launchSquadArena(true, 0, seed, mpSelectedDiff, durSec);
    }

    private void handleStartPacketOnClient(String msg) {
        String[] p = msg.split("\\|");
        if (p.length < 6) return;
        try {
            long seed = Long.parseLong(p[1]);
            int diff = Integer.parseInt(p[2]);
            int durSec = Integer.parseInt(p[3]);
            int pg = Integer.parseInt(p[4]);
            String[] items = p[5].split(";");
            for (int i = 0; i < 4 && i < items.length; i++) {
                String[] f = items[i].split(",");
                if (f.length >= 3) {
                    lobbySquad[i].occupied = "1".equals(f[0]);
                    lobbySquad[i].name = f[1];
                    lobbySquad[i].female = "1".equals(f[2]);
                }
            }
            runOnUiThread(() -> {
                playgroundTheme = pg;
                if (gameEngine != null) gameEngine.setPlaygroundTheme(pg);
                launchSquadArena(false, myMpSlotId, seed, diff, durSec);
            });
        } catch (Exception ignored) {}
    }

    private void launchSquadArena(boolean asHost, int slotId, long seed, int diff, int durSec) {
        if (gameEngine == null) return;
        isMultiplayerSession = true;
        currentDifficulty = diff; lockedRunDifficulty = diff; currentScore = 0;

        hideOverlaySmoothly(thriveLobby);
        hideOverlaySmoothly(difficultyOverlay);
        hideOverlaySmoothly(mpResultOverlay);
        if (tvTapToStart != null) tvTapToStart.setVisibility(View.GONE);
        if (scoreContainer != null) scoreContainer.setVisibility(View.VISIBLE);
        if (pauseIconView != null) pauseIconView.setIcon(GameIconView.ICON_PAUSE, pauseIconColor);
        fadeInHudSmoothly(btnPause);

        String[] names = new String[4]; boolean[] females = new boolean[4]; boolean[] occ = new boolean[4];
        for (int i = 0; i < 4; i++) { names[i] = lobbySquad[i].name; females[i] = lobbySquad[i].female; occ[i] = lobbySquad[i].occupied; }

        gameEngine.setMultiplayerListener(new Thrive2ndActivity.MultiplayerListener() {
            @Override public void onMultiplayerHudUpdated(String topSummary, String subSummary, int remainingSec) {
                updateMultiplayerTopPill(topSummary, subSummary, remainingSec, false);
            }
            @Override public void onMultiplayerMatchEnded(String[] n, int[] sc, int[] k, int[] d, boolean[] act, int mySlot) {
                isMultiplayerSession = false;
                showSquadMatchResults(n, sc, k, d, act, mySlot);
            }
            @Override public void onMultiplayerDisconnected(String reason) {
                Toast.makeText(ThriveActivity.this, reason, Toast.LENGTH_SHORT).show();
            }
        });
        gameEngine.startMultiplayerMatch(p2pManager, asHost, slotId, seed, diff, durSec, names, females, occ);
        hideSystemBars();
    }

    private void updateMultiplayerTopPill(String topLine, String subLine, int remainingSec, boolean initialStretch) {
        if (!isMultiplayerSession || btnPause == null || tvScore == null || tvBestScore == null) return;
        int startWidth = btnPause.getWidth();
        tvScore.setTextColor(savedTextColor); tvScore.setText(topLine);
        int warnCol = (themeState == 0) ? Color.parseColor("#DC2626") : Color.parseColor("#FB7185");
        tvBestScore.setTextColor(remainingSec <= 10 ? warnCol : savedSubTextColor);
        tvBestScore.setText(subLine);

        if (!(btnPause.getParent() instanceof View)) return;
        View parent = (View) btnPause.getParent();
        btnPause.measure(View.MeasureSpec.makeMeasureSpec(parent.getWidth(), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(parent.getHeight(), View.MeasureSpec.AT_MOST));
        int targetWidth = btnPause.getMeasuredWidth();
        if (startWidth > 0 && Math.abs(targetWidth - startWidth) >= 4) {
            if (pausePillWidthAnim != null) pausePillWidthAnim.cancel();
            pausePillWidthAnim = ValueAnimator.ofInt(startWidth, targetWidth);
            pausePillWidthAnim.setDuration(initialStretch ? 360L : 180L);
            pausePillWidthAnim.setInterpolator(new DecelerateInterpolator());
            pausePillWidthAnim.addUpdateListener(anim -> {
                ViewGroup.LayoutParams lp = btnPause.getLayoutParams();
                if (lp != null) { lp.width = (Integer) anim.getAnimatedValue(); btnPause.setLayoutParams(lp); }
            });
            pausePillWidthAnim.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) {
                    ViewGroup.LayoutParams lp = btnPause.getLayoutParams();
                    if (lp != null) { lp.width = ViewGroup.LayoutParams.WRAP_CONTENT; btnPause.setLayoutParams(lp); }
                    pausePillWidthAnim = null;
                }
            });
            pausePillWidthAnim.start();
        }
    }

    private void showSquadMatchResults(String[] names, int[] scores, int[] kills, int[] deaths, boolean[] active, int mySlot) {
        Integer[] order = { 0, 1, 2, 3 };
        java.util.Arrays.sort(order, (a, b) -> {
            if (active[a] != active[b]) return active[a] ? -1 : 1;
            if (scores[b] != scores[a]) return Integer.compare(scores[b], scores[a]);
            if (kills[b] != kills[a]) return Integer.compare(kills[b], kills[a]);
            return Integer.compare(deaths[a], deaths[b]);
        });
        int topSlot = order[0];
        String verdict = (topSlot == mySlot) ? "VICTORY!  (" + names[topSlot] + ")" : (names[topSlot] + " WINS!");
        StringBuilder sb = new StringBuilder();
        int rank = 1, totalDeaths = 0;
        for (int slot : order) {
            if (!active[slot]) continue;
            int dCount = (deaths != null && slot < deaths.length) ? deaths[slot] : 0;
            totalDeaths += dCount;
            if (sb.length() > 0) sb.append("\n");
            sb.append("#").append(rank++).append("  ").append(names[slot])
                    .append(slot == mySlot ? " (You)" : "")
                    .append("  —  ").append(scores[slot]).append(" pts  (")
                    .append(kills[slot]).append("K  •  ").append(dCount).append("D)");
        }
        sb.append("\n\nTotal Deaths: ").append(totalDeaths);
        if (tvMpResultTitle != null) tvMpResultTitle.setText(verdict);
        if (tvMpResultScores != null) tvMpResultScores.setText(sb.toString());
        if (btnMpResultReturn != null) btnMpResultReturn.setText(mpRoleIsHost ? "Back to Lobby" : "Return to Lobby");
        fadeOutHudSmoothly(btnPause);
        showOverlaySmoothly(mpResultOverlay);
    }

    private void returnToPersistentLobby() {
        isMultiplayerSession = false;
        if (pausePillWidthAnim != null) { pausePillWidthAnim.cancel(); pausePillWidthAnim = null; }
        if (btnPause != null) {
            ViewGroup.LayoutParams lp = btnPause.getLayoutParams();
            if (lp != null) { lp.width = ViewGroup.LayoutParams.WRAP_CONTENT; btnPause.setLayoutParams(lp); }
            btnPause.setVisibility(View.INVISIBLE);
        }
        if (mpRoleIsHost) {
            for (int i = 1; i <= 3; i++) lobbySquad[i].ready = false;
            lobbySquad[0].ready = true;
            if (p2pManager != null) {
                p2pManager.broadcast("RETURN_LOBBY");
                p2pManager.broadcast("RETURN_LOBBY");
            }
            syncLobbyUIAndBroadcastRoster();
        } else {
            lobbySquad[myMpSlotId].ready = false;
            sendClientProfileToHost();
            if (thriveLobby != null) {
                thriveLobby.setLobbyState(false, myMpSlotId, mpSelectedMinutes, mpSelectedDiff, playgroundTheme, lobbySquad);
            }
        }
        hideOverlaySmoothly(mpResultOverlay);
        hideOverlaySmoothly(pauseOverlay);
        showOverlaySmoothly(thriveLobby);
        hideSystemBars();
    }

    private void leaveMultiplayerCompletely() {
        if (p2pManager != null) {
            if (mpRoleIsHost) p2pManager.closeAsHost(); else p2pManager.closeAsClient();
            p2pManager = null;
        }
        isMultiplayerSession = false;
        if (pausePillWidthAnim != null) { pausePillWidthAnim.cancel(); pausePillWidthAnim = null; }
        if (btnPause != null) {
            ViewGroup.LayoutParams lp = btnPause.getLayoutParams();
            if (lp != null) { lp.width = ViewGroup.LayoutParams.WRAP_CONTENT; btnPause.setLayoutParams(lp); }
            btnPause.setVisibility(View.INVISIBLE);
        }
        if (gameEngine != null) gameEngine.disableMultiplayerMode();
        hideOverlaySmoothly(thriveLobby);
        hideOverlaySmoothly(mpResultOverlay);
        hideOverlaySmoothly(pauseOverlay);
        refreshDifficultyOverlayBests();
        showOverlaySmoothly(difficultyOverlay);
        hideSystemBars();
    }

    private void buildSquadResultOverlay(ViewGroup root, float dp, int cardColor, int cardStrokeColor,
                                         int textColor, int subTextColor, int quitBtnColor, int accentColor) {
        int panelBg = (themeState == 0) ? Color.parseColor("#E8F0E5") : (themeState == 1 ? Color.parseColor("#152C4D") : Color.parseColor("#0D111A"));
        int panelStroke = (themeState == 0) ? Color.parseColor("#C5D9C1") : (themeState == 1 ? Color.parseColor("#284E80") : Color.parseColor("#1E293B"));
        int accentText = (themeState == 2) ? Color.parseColor("#041322") : Color.WHITE;

        mpResultOverlay = new RelativeLayout(this);
        mpResultOverlay.setBackgroundColor(Color.parseColor("#D4000000"));
        mpResultOverlay.setClickable(true); mpResultOverlay.setFocusable(true); mpResultOverlay.setElevation(30f * dp);

        LinearLayout rCard = new LinearLayout(this);
        rCard.setOrientation(LinearLayout.VERTICAL); rCard.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable rBg = new GradientDrawable();
        rBg.setColor(cardColor); rBg.setCornerRadius(28f * dp); rBg.setStroke((int) (2.0f * dp), accentColor);
        rCard.setBackground(rBg);
        int rp = (int) (24 * dp); rCard.setPadding(rp, (int) (20 * dp), rp, (int) (20 * dp));
        RelativeLayout.LayoutParams rcLp = new RelativeLayout.LayoutParams((int) (440 * dp), ViewGroup.LayoutParams.WRAP_CONTENT);
        rcLp.addRule(RelativeLayout.CENTER_IN_PARENT); rCard.setLayoutParams(rcLp);

        tvMpResultTitle = new TextView(this);
        tvMpResultTitle.setTextSize(23f); tvMpResultTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvMpResultTitle.setTextColor(accentColor); tvMpResultTitle.setGravity(Gravity.CENTER);
        rCard.addView(tvMpResultTitle);

        tvMpResultScores = new TextView(this);
        tvMpResultScores.setTextSize(14.5f); tvMpResultScores.setTypeface(Typeface.DEFAULT_BOLD);
        tvMpResultScores.setTextColor(textColor); tvMpResultScores.setGravity(Gravity.START);
        tvMpResultScores.setLineSpacing(6f * dp, 1f);
        GradientDrawable scBox = new GradientDrawable();
        scBox.setColor(panelBg); scBox.setCornerRadius(16f * dp); scBox.setStroke((int) (1.2f * dp), panelStroke);
        tvMpResultScores.setBackground(scBox);
        tvMpResultScores.setPadding((int) (18 * dp), (int) (14 * dp), (int) (18 * dp), (int) (14 * dp));
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scLp.topMargin = (int) (12 * dp); scLp.bottomMargin = (int) (16 * dp); tvMpResultScores.setLayoutParams(scLp);
        rCard.addView(tvMpResultScores);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL); btnRow.setGravity(Gravity.CENTER);

        TextView btnLeave = new TextView(this);
        btnLeave.setText("Leave Squad"); btnLeave.setTextSize(13.5f); btnLeave.setTypeface(Typeface.DEFAULT_BOLD);
        btnLeave.setGravity(Gravity.CENTER); btnLeave.setTextColor(textColor);
        GradientDrawable lvBg = new GradientDrawable(); lvBg.setColor(quitBtnColor); lvBg.setCornerRadius(100f * dp);
        btnLeave.setBackground(lvBg);
        LinearLayout.LayoutParams lvLp = new LinearLayout.LayoutParams((int) (140 * dp), (int) (44 * dp));
        lvLp.rightMargin = (int) (10 * dp); btnLeave.setLayoutParams(lvLp);
        btnLeave.setOnClickListener(v -> leaveMultiplayerCompletely());
        btnRow.addView(btnLeave);

        btnMpResultReturn = new TextView(this);
        btnMpResultReturn.setText("Back to Lobby"); btnMpResultReturn.setTextSize(14f); btnMpResultReturn.setTypeface(Typeface.DEFAULT_BOLD);
        btnMpResultReturn.setGravity(Gravity.CENTER); btnMpResultReturn.setTextColor(accentText);
        GradientDrawable rtBg = new GradientDrawable(); rtBg.setColor(accentColor); rtBg.setCornerRadius(100f * dp);
        btnMpResultReturn.setBackground(rtBg);
        btnMpResultReturn.setLayoutParams(new LinearLayout.LayoutParams((int) (176 * dp), (int) (44 * dp)));
        btnMpResultReturn.setOnClickListener(v -> returnToPersistentLobby());
        btnRow.addView(btnMpResultReturn);

        rCard.addView(btnRow);
        mpResultOverlay.addView(rCard);
        mpResultOverlay.setVisibility(View.GONE);
        root.addView(mpResultOverlay, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private TextView makePillTab(String label, boolean active, int activeBg, int activeTxt, int idleBg, int idleTxt, float dp) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(13f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding((int) (14 * dp), (int) (8 * dp), (int) (14 * dp), (int) (8 * dp));
        stylePillTab(tv, active, activeBg, activeTxt, idleBg, idleTxt, dp);
        return tv;
    }

    private void stylePillTab(TextView tv, boolean active, int activeBg, int activeTxt, int idleBg, int idleTxt, float dp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(active ? activeBg : idleBg);
        gd.setCornerRadius(100f * dp);
        tv.setBackground(gd);
        tv.setTextColor(active ? activeTxt : idleTxt);
    }

    // =========================================================================
    // REDESIGNED LANDSCAPE 4x2 PAUSE MENU (THEME-AWARE: LIGHT / DARK / AMOLED)
    // =========================================================================
    private void setupRedesignedPauseMenu(LinearLayout pauseCard, float dp) {
        int cardBgCol, cardStrokeCol, activeFill, activeStroke, activeText, activeSub;
        int inactiveFill, inactiveStroke, inactiveText, inactiveSub;
        int exitFill, exitStroke, exitText, exitSub, trackBg, trackFill, highScoreCol;

        if (themeState == 0) {
            // Light Theme
            cardBgCol = Color.parseColor("#F4F7F2"); cardStrokeCol = Color.parseColor("#C6DEC0");
            activeFill = Color.parseColor("#2E7D32"); activeStroke = Color.parseColor("#1B5E20");
            activeText = Color.WHITE; activeSub = Color.parseColor("#DCFCE7");
            inactiveFill = Color.parseColor("#E2ECE0"); inactiveStroke = Color.parseColor("#C5D9C1");
            inactiveText = Color.parseColor("#1B3022"); inactiveSub = Color.parseColor("#4E6E58");
            exitFill = Color.parseColor("#FDE8E8"); exitStroke = Color.parseColor("#FCA5A5");
            exitText = Color.parseColor("#B91C1C"); exitSub = Color.parseColor("#DC2626");
            trackBg = Color.parseColor("#C5D9C1"); trackFill = Color.parseColor("#2E7D32");
            highScoreCol = Color.parseColor("#DC2626");
        } else if (themeState == 1) {
            // Moonlight Dark Theme
            cardBgCol = Color.parseColor("#10233E"); cardStrokeCol = Color.parseColor("#234B7A");
            activeFill = Color.parseColor("#0284C7"); activeStroke = Color.parseColor("#38BDF8");
            activeText = Color.WHITE; activeSub = Color.parseColor("#E0F2FE");
            inactiveFill = Color.parseColor("#183258"); inactiveStroke = Color.parseColor("#2B5288");
            inactiveText = Color.parseColor("#F0F9FF"); inactiveSub = Color.parseColor("#93C5FD");
            exitFill = Color.parseColor("#2B1626"); exitStroke = Color.parseColor("#881337");
            exitText = Color.parseColor("#FDA4AF"); exitSub = Color.parseColor("#FB7185");
            trackBg = Color.parseColor("#234B7A"); trackFill = Color.parseColor("#38BDF8");
            highScoreCol = Color.parseColor("#FB7185");
        } else {
            // Space AMOLED Theme
            cardBgCol = Color.parseColor("#05070B"); cardStrokeCol = Color.parseColor("#2638BDF8");
            activeFill = Color.parseColor("#38BDF8"); activeStroke = Color.parseColor("#7DD3FC");
            activeText = Color.parseColor("#041322"); activeSub = Color.parseColor("#082F49");
            inactiveFill = Color.parseColor("#1A1D24"); inactiveStroke = Color.parseColor("#2A303C");
            inactiveText = Color.parseColor("#F8FAFC"); inactiveSub = Color.parseColor("#94A3B8");
            exitFill = Color.parseColor("#1E1016"); exitStroke = Color.parseColor("#4C1D2D");
            exitText = Color.parseColor("#FB7185"); exitSub = Color.parseColor("#F43F5E");
            trackBg = Color.parseColor("#2A303C"); trackFill = Color.parseColor("#38BDF8");
            highScoreCol = Color.parseColor("#FF5252");
        }

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int landW = Math.max(dm.widthPixels, dm.heightPixels);
        int landH = Math.min(dm.widthPixels, dm.heightPixels);
        int targetW = Math.min((int) (landW * 0.90f), (int) (740 * dp));
        int tileH = Math.max((int) (64 * dp), Math.min((int) (78 * dp), (landH - (int) (136 * dp)) / 2));

        if (pauseCard.getParent() instanceof ScrollView) {
            View scrollParent = (View) pauseCard.getParent();
            scrollParent.setVerticalScrollBarEnabled(false);
            scrollParent.setHorizontalScrollBarEnabled(false);
            ((ScrollView) scrollParent).setFillViewport(true);
            ViewGroup.LayoutParams svLp = scrollParent.getLayoutParams();
            if (svLp != null) {
                svLp.width = targetW;
                svLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                scrollParent.setLayoutParams(svLp);
            }
            ViewGroup.LayoutParams cLp = pauseCard.getLayoutParams();
            if (cLp != null) {
                cLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                cLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                pauseCard.setLayoutParams(cLp);
            }
        } else {
            ViewGroup.LayoutParams cLp = pauseCard.getLayoutParams();
            if (cLp != null) {
                cLp.width = targetW;
                cLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                pauseCard.setLayoutParams(cLp);
            }
        }

        GradientDrawable gdPause = new GradientDrawable();
        gdPause.setColor(cardBgCol);
        gdPause.setCornerRadius(28f * dp);
        gdPause.setStroke((int) (1.6f * dp), cardStrokeCol);
        pauseCard.setBackground(gdPause);
        int padH = (int) (18 * dp), padV = (int) (16 * dp);
        pauseCard.setPadding(padH, padV, padH, padV);
        pauseCard.removeAllViews();
        pauseCard.setOrientation(LinearLayout.VERTICAL);

        // 1. TOP HEADER BAR: [SCORE: X] pill + Horizontal Progress Track + Highscore
        RelativeLayout topHeader = new RelativeLayout(this);
        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.bottomMargin = (int) (14 * dp);
        topHeader.setLayoutParams(hdrLp);

        tvPauseHighScore = new TextView(this);
        tvPauseHighScore.setId(View.generateViewId());
        tvPauseHighScore.setText("Highscore: " + highScore);
        tvPauseHighScore.setTextSize(13.5f);
        tvPauseHighScore.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tvPauseHighScore.setTextColor(highScoreCol);
        RelativeLayout.LayoutParams hsLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hsLp.addRule(RelativeLayout.ALIGN_PARENT_END);
        hsLp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        tvPauseHighScore.setLayoutParams(hsLp);
        topHeader.addView(tvPauseHighScore);

        LinearLayout trackRow = new LinearLayout(this);
        trackRow.setOrientation(LinearLayout.HORIZONTAL);
        trackRow.setGravity(Gravity.CENTER_VERTICAL);
        RelativeLayout.LayoutParams trLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trLp.topMargin = (int) (10 * dp);
        trackRow.setLayoutParams(trLp);

        tvPauseScorePill = new TextView(this);
        tvPauseScorePill.setText("SCORE: " + currentScore);
        tvPauseScorePill.setTextSize(13f);
        tvPauseScorePill.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tvPauseScorePill.setTextColor(activeText);
        tvPauseScorePill.setGravity(Gravity.CENTER);
        GradientDrawable scorePillBg = new GradientDrawable();
        scorePillBg.setColor(activeFill);
        scorePillBg.setCornerRadius(1000f);
        tvPauseScorePill.setBackground(scorePillBg);
        tvPauseScorePill.setPadding((int) (16 * dp), (int) (7 * dp), (int) (16 * dp), (int) (7 * dp));
        trackRow.addView(tvPauseScorePill);

        pauseScoreTrackView = new PauseScoreTrackView(this, trackBg, trackFill);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(0, (int) (12 * dp), 1f);
        barLp.leftMargin = (int) (10 * dp);
        pauseScoreTrackView.setLayoutParams(barLp);
        trackRow.addView(pauseScoreTrackView);

        topHeader.addView(trackRow);
        pauseCard.addView(topHeader);

        // 2. 4x2 ROUNDED SQUIRCLE TILE GRID
        int tileGap = (int) (10 * dp);

        // ROW 1: Resume | Vibration | Music | Enemy SFX
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, tileH);
        r1Lp.bottomMargin = tileGap;
        row1.setLayoutParams(r1Lp);

        PauseTileHolder tileResume = createPauseTile(PauseTileIconView.ICON_RESUME, "Resume", "Back to fight", dp, true, tileGap);
        stylePauseTile(tileResume, activeFill, activeStroke, activeText, activeSub, dp);
        tileResume.root.setOnClickListener(v -> {
            hideOverlaySmoothly(pauseOverlay);
            fadeInHudSmoothly(btnPause);
            if (pauseIconView != null) pauseIconView.setIcon(GameIconView.ICON_PAUSE, pauseIconColor);
            if (gameEngine != null) gameEngine.resumeGame();
            hideSystemBars();
        });
        row1.addView(tileResume.root);

        tileVib = createPauseTile(PauseTileIconView.ICON_VIB, "Vibration", "ON", dp, true, tileGap);
        tileVib.root.setOnClickListener(v -> {
            isVibrationEnabled = !isVibrationEnabled;
            prefs.edit().putBoolean("thrive_vibration_enabled", isVibrationEnabled).apply();
            if (gameEngine != null) gameEngine.setVibrationEnabled(isVibrationEnabled);
            refreshPauseMenuUI();
        });
        row1.addView(tileVib.root);

        tileMusic = createPauseTile(PauseTileIconView.ICON_MUSIC, "Music", "ON", dp, true, tileGap);
        tileMusic.root.setOnClickListener(v -> {
            isMusicEnabled = !isMusicEnabled;
            prefs.edit().putBoolean("thrive_music_enabled", isMusicEnabled).apply();
            if (gameEngine != null) gameEngine.setMusicEnabled(isMusicEnabled);
            refreshPauseMenuUI();
        });
        row1.addView(tileMusic.root);

        tileEnemySfx = createPauseTile(PauseTileIconView.ICON_ENEMY_SFX, "Enemy SFX", "OFF", dp, false, tileGap);
        tileEnemySfx.root.setOnClickListener(v -> {
            isEnemySoundEnabled = !isEnemySoundEnabled;
            prefs.edit().putBoolean("thrive_enemy_sound_enabled", isEnemySoundEnabled).apply();
            if (gameEngine != null) gameEngine.setEnemySoundEnabled(isEnemySoundEnabled);
            refreshPauseMenuUI();
        });
        row1.addView(tileEnemySfx.root);
        pauseCard.addView(row1);

        // ROW 2: Playground | Character | Restart | Exit
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, tileH));

        tilePlayground = createPauseTile(PauseTileIconView.ICON_PG_LIGHT, "Playground", "Light", dp, true, tileGap);
        tilePlayground.root.setOnClickListener(v -> {
            playgroundTheme = (playgroundTheme + 1) % 3;
            prefs.edit().putInt("thrive_playground_theme", playgroundTheme).apply();
            if (gameEngine != null) gameEngine.setPlaygroundTheme(playgroundTheme);
            refreshPauseMenuUI();
        });
        row2.addView(tilePlayground.root);

        tileCharacter = createPauseTile(PauseTileIconView.ICON_MALE, "Character", "Male", dp, true, tileGap);
        tileCharacter.root.setOnClickListener(v -> {
            isPlayerFemale = !isPlayerFemale;
            prefs.edit().putBoolean("thrive_player_female", isPlayerFemale).apply();
            if (gameEngine != null) gameEngine.setPlayerFemale(isPlayerFemale);
            refreshPauseMenuUI();
        });
        row2.addView(tileCharacter.root);

        PauseTileHolder tileRestart = createPauseTile(PauseTileIconView.ICON_RESTART, "Restart", "New match", dp, true, tileGap);
        stylePauseTile(tileRestart, inactiveFill, inactiveStroke, inactiveText, inactiveSub, dp);
        tileRestart.root.setOnClickListener(v -> {
            hideOverlaySmoothly(pauseOverlay);
            currentScore = 0;
            if (tvScore != null) tvScore.setText("Score: 0");
            if (scoreContainer != null) scoreContainer.setVisibility(View.GONE);
            if (tvTapToStart != null) { tvTapToStart.setText(TAP_TO_FLIGHT_TEXT); tvTapToStart.setVisibility(View.VISIBLE); }
            if (tvNewHighScoreBanner != null) tvNewHighScoreBanner.setVisibility(View.GONE);
            fadeInHudSmoothly(btnPause);
            if (pauseIconView != null) pauseIconView.setIcon(GameIconView.ICON_PAUSE, pauseIconColor);
            if (gameEngine != null) gameEngine.resetGame();
            hideSystemBars();
        });
        row2.addView(tileRestart.root);

        PauseTileHolder tileExit = createPauseTile(PauseTileIconView.ICON_EXIT, "Exit", "Leave game", dp, false, tileGap);
        stylePauseTile(tileExit, exitFill, exitStroke, exitText, exitSub, dp);
        tileExit.root.setOnClickListener(v -> {
            if (isMultiplayerSession) {
                hideOverlaySmoothly(pauseOverlay);
                leaveMultiplayerCompletely();
            } else {
                finish();
            }
        });
        row2.addView(tileExit.root);
        pauseCard.addView(row2);
        refreshPauseMenuUI();
    }

    private PauseTileHolder createPauseTile(int iconType, String title, String subtitle, float dp, boolean addRightMargin, int gapPx) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        int pad = (int) (8 * dp);
        tile.setPadding(pad, (int) (6 * dp), pad, (int) (6 * dp));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (addRightMargin) lp.rightMargin = gapPx;
        tile.setLayoutParams(lp);

        PauseTileIconView icon = new PauseTileIconView(this);
        int iconSz = (int) (22 * dp);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(iconSz, iconSz);
        iLp.bottomMargin = (int) (4 * dp);
        icon.setLayoutParams(iLp);
        icon.setIcon(iconType, Color.WHITE);
        tile.addView(icon);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(12.5f);
        tvTitle.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setSingleLine(true);
        tile.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText(subtitle);
        tvSub.setTextSize(10f);
        tvSub.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tvSub.setGravity(Gravity.CENTER);
        tvSub.setSingleLine(true);
        tile.addView(tvSub);

        return new PauseTileHolder(tile, icon, tvTitle, tvSub);
    }

    private void stylePauseTile(PauseTileHolder h, int fillCol, int strokeCol, int textCol, int subCol, float dp) {
        if (h == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fillCol);
        bg.setCornerRadius(20f * dp);
        bg.setStroke((int) (1.3f * dp), strokeCol);
        h.root.setBackground(bg);
        h.title.setTextColor(textCol);
        h.sub.setTextColor(subCol);
        h.icon.setIconColor(textCol);
    }

    private void refreshPauseMenuUI() {
        final float dp = getResources().getDisplayMetrics().density;
        int activeFill, activeStroke, activeText, activeSub;
        int inactiveFill, inactiveStroke, inactiveText, inactiveSub;

        if (themeState == 0) {
            activeFill = Color.parseColor("#2E7D32"); activeStroke = Color.parseColor("#1B5E20");
            activeText = Color.WHITE; activeSub = Color.parseColor("#DCFCE7");
            inactiveFill = Color.parseColor("#E2ECE0"); inactiveStroke = Color.parseColor("#C5D9C1");
            inactiveText = Color.parseColor("#1B3022"); inactiveSub = Color.parseColor("#4E6E58");
        } else if (themeState == 1) {
            activeFill = Color.parseColor("#0284C7"); activeStroke = Color.parseColor("#38BDF8");
            activeText = Color.WHITE; activeSub = Color.parseColor("#E0F2FE");
            inactiveFill = Color.parseColor("#183258"); inactiveStroke = Color.parseColor("#2B5288");
            inactiveText = Color.parseColor("#F0F9FF"); inactiveSub = Color.parseColor("#93C5FD");
        } else {
            activeFill = Color.parseColor("#38BDF8"); activeStroke = Color.parseColor("#7DD3FC");
            activeText = Color.parseColor("#041322"); activeSub = Color.parseColor("#082F49");
            inactiveFill = Color.parseColor("#1A1D24"); inactiveStroke = Color.parseColor("#2A303C");
            inactiveText = Color.parseColor("#F8FAFC"); inactiveSub = Color.parseColor("#94A3B8");
        }

        if (tvPauseScorePill != null) tvPauseScorePill.setText("SCORE: " + currentScore);
        if (tvPauseHighScore != null) tvPauseHighScore.setText("Highscore: " + highScore);
        if (pauseScoreTrackView != null) {
            float ratio = (highScore > 0) ? Math.min(1f, currentScore / (float) highScore) : (currentScore > 0 ? 1f : 0f);
            pauseScoreTrackView.setProgress(ratio);
        }

        if (tileVib != null) {
            tileVib.sub.setText(isVibrationEnabled ? "ON" : "OFF");
            stylePauseTile(tileVib, isVibrationEnabled ? activeFill : inactiveFill, isVibrationEnabled ? activeStroke : inactiveStroke,
                    isVibrationEnabled ? activeText : inactiveText, isVibrationEnabled ? activeSub : inactiveSub, dp);
        }
        if (tileMusic != null) {
            tileMusic.sub.setText(isMusicEnabled ? "ON" : "OFF");
            stylePauseTile(tileMusic, isMusicEnabled ? activeFill : inactiveFill, isMusicEnabled ? activeStroke : inactiveStroke,
                    isMusicEnabled ? activeText : inactiveText, isMusicEnabled ? activeSub : inactiveSub, dp);
        }
        if (tileEnemySfx != null) {
            tileEnemySfx.sub.setText(isEnemySoundEnabled ? "ON" : "OFF");
            stylePauseTile(tileEnemySfx, isEnemySoundEnabled ? activeFill : inactiveFill, isEnemySoundEnabled ? activeStroke : inactiveStroke,
                    isEnemySoundEnabled ? activeText : inactiveText, isEnemySoundEnabled ? activeSub : inactiveSub, dp);
        }
        if (tilePlayground != null) {
            String[] pgNames = {"Light", "Dark", "AMOLED"};
            int idx = Math.max(0, Math.min(2, playgroundTheme));
            tilePlayground.sub.setText(pgNames[idx]);
            tilePlayground.icon.setIconType(idx == 0 ? PauseTileIconView.ICON_PG_LIGHT
                    : (idx == 1 ? PauseTileIconView.ICON_PG_DARK : PauseTileIconView.ICON_PG_AMOLED));
            stylePauseTile(tilePlayground, inactiveFill, inactiveStroke, inactiveText, inactiveSub, dp);
        }
        if (tileCharacter != null) {
            tileCharacter.sub.setText(isPlayerFemale ? "Female" : "Male");
            tileCharacter.icon.setIconType(isPlayerFemale ? PauseTileIconView.ICON_FEMALE : PauseTileIconView.ICON_MALE);
            stylePauseTile(tileCharacter, inactiveFill, inactiveStroke, inactiveText, inactiveSub, dp);
        }
    }

    // =========================================================================
    // OPENING LOADING ANIMATION (LOGO ONLY) + SHARP-CUTOFF COMBAT FIGHT TUNE
    // =========================================================================
    // =========================================================================
    // STANDARD STUDIO OPENING LOADING SCREEN (LOGO ONLY + INSTANT FIGHT TUNE)
    // =========================================================================
    private void startOpeningLoadingAnimation(View root, float dp, int bgColor, int cardColor, int accentColor, int strokeColor) {
        if (!(root instanceof ViewGroup)) return;

        openingStopped = false;
        int splashCenter, splashEdge;
        if (themeState == 0) {
            splashCenter = Color.parseColor("#F7FAF5");
            splashEdge = Color.parseColor("#DCE8D8");
        } else if (themeState == 1) {
            splashCenter = Color.parseColor("#112642");
            splashEdge = Color.parseColor("#06101E");
        } else {
            splashCenter = Color.parseColor("#0B1320");
            splashEdge = Color.parseColor("#000000");
        }
        getWindow().setBackgroundDrawable(new ColorDrawable(splashEdge));

        openingOverlay = new RelativeLayout(this);
        openingOverlay.setBackgroundColor(splashEdge);
        openingOverlay.setClickable(true);
        openingOverlay.setFocusable(true);
        openingOverlay.setElevation(48f * dp);

        // Full-screen clean studio vignette backdrop & bottom loading progress bar
        OpeningSplashCanvasView fxView = new OpeningSplashCanvasView(this, themeState, splashCenter, splashEdge, accentColor, strokeColor);
        openingOverlay.addView(fxView, new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Centered Logo Only (R.drawable.thrive_preview) inside clean studio squircle
        int logoBoxPx = (int) (116 * dp);
        FrameLayout logoFrame = new FrameLayout(this);
        GradientDrawable logoFrameBg = new GradientDrawable();
        logoFrameBg.setColor(cardColor);
        logoFrameBg.setCornerRadius(26f * dp);
        logoFrameBg.setStroke((int) (1.5f * dp), strokeColor);
        logoFrame.setBackground(logoFrameBg);
        logoFrame.setElevation(16f * dp);
        int innerPad = (int) (3 * dp);
        logoFrame.setPadding(innerPad, innerPad, innerPad, innerPad);

        RelativeLayout.LayoutParams logoLp = new RelativeLayout.LayoutParams(logoBoxPx, logoBoxPx);
        logoLp.addRule(RelativeLayout.CENTER_IN_PARENT);
        logoFrame.setLayoutParams(logoLp);

        ImageView ivLogo = new ImageView(this);
        ivLogo.setImageResource(R.drawable.thrive_preview);
        ivLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            final float cornerRad = 23f * dp;
            ivLogo.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRad);
                }
            });
            ivLogo.setClipToOutline(true);
        }
        logoFrame.addView(ivLogo, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Subtle diagonal metallic sheen sweep over the logo
        LogoSheenView sheenView = new LogoSheenView(this, 23f * dp);
        logoFrame.addView(sheenView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        openingOverlay.addView(logoFrame);

        // Visible immediately on Frame 1 (no blank frame delay)
        logoFrame.setScaleX(0.90f);
        logoFrame.setScaleY(0.90f);
        logoFrame.setAlpha(0.55f);

        ((ViewGroup) root).addView(openingOverlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Fire cached low-latency fight tune immediately
        playOpeningFightTune();

        final DecelerateInterpolator smoothOut = new DecelerateInterpolator(2.2f);
        openingAnimator = ValueAnimator.ofFloat(0f, 1f);
        openingAnimator.setDuration(2180L);
        openingAnimator.setInterpolator(null);
        openingAnimator.addUpdateListener(anim -> {
            float p = (Float) anim.getAnimatedValue();
            fxView.setProgress(p);

            if (p < 0.16f) {
                // Fast, crisp studio ease-in settle (0..350ms)
                float t = smoothOut.getInterpolation(p / 0.16f);
                float s = 0.90f + 0.10f * t;
                logoFrame.setScaleX(s);
                logoFrame.setScaleY(s);
                logoFrame.setAlpha(0.55f + 0.45f * t);
            } else if (p < 0.89f) {
                logoFrame.setScaleX(1.0f);
                logoFrame.setScaleY(1.0f);
                logoFrame.setAlpha(1.0f);
            } else {
                // Clean crossfade exit directly into the Difficulty Selector
                float exitT = (p - 0.89f) / 0.11f;
                float s = 1.0f + exitT * 0.04f;
                logoFrame.setScaleX(s);
                logoFrame.setScaleY(s);
                openingOverlay.setAlpha(1f - exitT);
            }

            // Single refined light sheen sweep across the logo (0.26 -> 0.62)
            if (p >= 0.26f && p <= 0.62f) {
                sheenView.setSweep((p - 0.26f) / 0.36f);
            } else {
                sheenView.setSweep(-1f);
            }
        });
        openingAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                stopOpeningTune();
                if (openingOverlay != null) {
                    openingOverlay.setVisibility(View.GONE);
                    detachFromParent(openingOverlay);
                    openingOverlay = null;
                }
                openingAnimator = null;
            }
        });
        openingAnimator.start();
    }

    private void finishOpeningImmediately() {
        stopOpeningAnimationAndSound();
        if (openingOverlay != null) {
            openingOverlay.setVisibility(View.GONE);
            detachFromParent(openingOverlay);
            openingOverlay = null;
        }
    }

    private void stopOpeningAnimationAndSound() {
        openingStopped = true;
        if (openingAnimator != null) {
            openingAnimator.cancel();
            openingAnimator = null;
        }
        stopOpeningTune();
    }

    private void stopOpeningTune() {
        openingStopped = true;
        synchronized (openingAudioLock) {
            if (openingTuneTrack != null) {
                try { openingTuneTrack.pause(); } catch (Exception ignored) {}
                try { openingTuneTrack.flush(); } catch (Exception ignored) {}
                try { openingTuneTrack.stop(); } catch (Exception ignored) {}
                try { openingTuneTrack.release(); } catch (Exception ignored) {}
                openingTuneTrack = null;
            }
        }
    }

    private void playOpeningFightTune() {
        if (!isMusicEnabled) return;
        new Thread(() -> {
            try {
                final int sampleRate = 16000;
                short[] pcm = cachedOpeningTunePcm;
                if (pcm == null) {
                    pcm = buildOpeningFightTunePcm(sampleRate);
                    cachedOpeningTunePcm = pcm;
                }
                if (openingStopped || pcm == null) return;

                final int byteSize = pcm.length * 2;
                AudioTrack track;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    AudioTrack.Builder builder = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_GAME)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                    .build())
                            .setAudioFormat(new AudioFormat.Builder()
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(sampleRate)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                    .build())
                            .setBufferSizeInBytes(byteSize)
                            .setTransferMode(AudioTrack.MODE_STATIC);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY);
                    }
                    track = builder.build();
                } else {
                    track = new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate,
                            AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                            byteSize, AudioTrack.MODE_STATIC);
                }

                synchronized (openingAudioLock) {
                    if (openingStopped) {
                        try { track.release(); } catch (Exception ignored) {}
                        return;
                    }
                    openingTuneTrack = track;
                    track.write(pcm, 0, pcm.length);
                    track.play();
                }
            } catch (Exception ignored) {
            }
        }).start();
    }

    private static short[] buildOpeningFightTunePcm(int sampleRate) {
        final int durationMs = 2140;
        final int numSamples = (sampleRate * durationMs) / 1000;
        final short[] pcm = new short[numSamples];

        // 150 BPM -> 16th note = 0.10s (22 tight steps across 2.14s)
        final double[] bassSteps = {
                73.42, 73.42, 0, 73.42, 87.31, 0, 98.00, 0,
                73.42, 73.42, 0, 73.42, 116.54, 0, 110.00, 0,
                98.00, 0, 110.00, 130.81, 73.42, 73.42
        };
        final double[] leadSteps = {
                293.66, 0, 440.00, 0, 349.23, 0, 392.00, 0,
                440.00, 0, 587.33, 0, 523.25, 0, 466.16, 0,
                440.00, 523.25, 587.33, 0, 0, 0
        };
        final boolean[] kickSteps = {
                true, false, false, true, true, false, false, false,
                true, false, false, true, true, false, false, false,
                true, false, true, false, true, false
        };
        final boolean[] snareSteps = {
                false, false, false, false, true, false, false, false,
                false, false, false, false, true, false, false, false,
                false, false, true, false, false, false
        };

        double bassPh1 = 0.0, bassPh2 = 0.0, bassSubPh = 0.0, bassLp = 0.0;
        double leadPh1 = 0.0, leadPh2 = 0.0, chordPh1 = 0.0, chordPh2 = 0.0, chordPh3 = 0.0;
        double curBassFreq = 73.42, curLeadFreq = 293.66, noiseLp = 0.0;
        int lastStep = -1;
        double bassNoteT = 0.0, leadNoteT = 0.0, kickT = 1.0, snareT = 1.0;

        final double twoPi = 2.0 * Math.PI;
        final double invSr = 1.0 / sampleRate;
        final int sharpFadeSamples = (sampleRate * 12) / 1000;

        for (int i = 0; i < numSamples; i++) {
            double t = i * invSr;
            int step = Math.min(21, (int) (t / 0.10));
            double stepLocalT = t - (step * 0.10);

            if (step != lastStep) {
                lastStep = step;
                if (bassSteps[step] > 0) { curBassFreq = bassSteps[step]; bassNoteT = 0.0; }
                if (leadSteps[step] > 0) { curLeadFreq = leadSteps[step]; leadNoteT = 0.0; }
                if (kickSteps[step]) kickT = 0.0;
                if (snareSteps[step]) snareT = 0.0;
            } else {
                bassNoteT += invSr;
                leadNoteT += invSr;
                kickT += invSr;
                snareT += invSr;
            }

            double white = Math.random() * 2.0 - 1.0;

            double bassEnv = Math.min(1.0, bassNoteT / 0.005) * Math.exp(-bassNoteT * 6.8);
            bassPh1 += (curBassFreq * 0.996) * invSr;
            bassPh2 += (curBassFreq * 1.004) * invSr;
            bassSubPh += twoPi * curBassFreq * invSr;
            double rawBass = ((bassPh1 - Math.floor(bassPh1)) + (bassPh2 - Math.floor(bassPh2))) - 1.0;
            double cut = 0.07 + 0.25 * Math.exp(-bassNoteT * 14.0);
            bassLp += cut * (rawBass - bassLp);
            double bassOut = (Math.tanh(bassLp * 2.4) * 0.65 + Math.sin(bassSubPh) * 0.35) * bassEnv * 0.56;

            double leadDecay = (step >= 18) ? 2.5 : 8.5;
            double leadEnv = Math.min(1.0, leadNoteT / 0.005) * Math.exp(-leadNoteT * leadDecay);
            leadPh1 += twoPi * (curLeadFreq * 0.9985) * invSr;
            leadPh2 += twoPi * (curLeadFreq * 1.0015) * invSr;
            double leadWave = (Math.sin(leadPh1) + Math.sin(leadPh2)) * 0.35
                    + Math.sin(2.0 * leadPh1) * 0.20 * Math.exp(-leadNoteT * 4.5)
                    + Math.sin(3.0 * leadPh2) * 0.11 * Math.exp(-leadNoteT * 8.0);
            double leadOut = leadWave * leadEnv * 0.45;

            double climaxOut = 0.0;
            if (t >= 1.80) {
                double ct = t - 1.80;
                double cEnv = Math.min(1.0, ct / 0.010) * Math.exp(-ct * 2.6);
                chordPh1 += twoPi * 146.83 * invSr;
                chordPh2 += twoPi * 220.00 * invSr;
                chordPh3 += twoPi * 293.66 * invSr;
                double chord = Math.tanh((Math.sin(chordPh1) + Math.sin(chordPh2) * 0.85 + Math.sin(chordPh3) * 0.75) * 1.65);
                climaxOut = chord * cEnv * 0.45;
            }

            double kickOut = 0.0;
            if (kickT < 0.22) {
                double kPhase = twoPi * (44.0 * kickT + (135.0 / 30.0) * (1.0 - Math.exp(-kickT * 30.0)));
                double kEnv = Math.min(1.0, kickT / 0.002) * Math.exp(-kickT * 14.5);
                kickOut = Math.tanh(Math.sin(kPhase) * 1.9) * kEnv * 0.62;
            }

            double snareOut = 0.0;
            if (snareT < 0.17) {
                noiseLp = noiseLp * 0.45 + white * 0.55;
                double sBody = Math.sin(twoPi * (195.0 * snareT)) * Math.exp(-snareT * 26.0);
                double sSnap = (white - noiseLp * 0.4) * Math.exp(-snareT * 20.0);
                snareOut = (sBody * 0.35 + sSnap * 0.65) * 0.42;
            }

            double hatOut = (step % 2 == 1 && stepLocalT < 0.030)
                    ? (white * 0.8) * Math.exp(-stepLocalT * 115.0) * 0.14 : 0.0;

            double mix = bassOut + leadOut + climaxOut + kickOut + snareOut + hatOut;
            double endRamp = (i > numSamples - sharpFadeSamples)
                    ? ((double) (numSamples - i) / sharpFadeSamples) : 1.0;
            pcm[i] = (short) (Math.tanh(mix * 1.12) * endRamp * 26000);
        }
        return pcm;
    }

    public static class LogoSheenView extends View {
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clipPath = new Path();
        private final RectF bounds = new RectF();
        private final float cornerRadius;
        private float sweep = -1f;

        public LogoSheenView(Context context, float cornerRadius) {
            super(context);
            this.cornerRadius = cornerRadius;
            sheenPaint.setStyle(Paint.Style.FILL);
        }

        public void setSweep(float s) {
            this.sweep = s;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (sweep < 0f || sweep > 1f) return;
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            bounds.set(0, 0, w, h);
            clipPath.reset();
            clipPath.addRoundRect(bounds, cornerRadius, cornerRadius, Path.Direction.CW);

            canvas.save();
            canvas.clipPath(clipPath);
            float travel = w * 2.4f;
            float cx = -w * 0.7f + sweep * travel;
            float bandW = w * 0.45f;
            sheenPaint.setShader(new LinearGradient(cx - bandW, 0, cx + bandW, h * 0.65f,
                    new int[]{Color.TRANSPARENT, Color.argb(105, 255, 255, 255), Color.TRANSPARENT},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, sheenPaint);
            sheenPaint.setShader(null);
            canvas.restore();
        }
    }

    public static class OpeningSplashCanvasView extends View {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float dp;
        private final int themeState, centerCol, edgeCol, accentColor, trackBgColor;
        private float progress = 0f;
        private float cachedW = -1f, cachedH = -1f;
        private Shader cachedBgShader, cachedAuraShader;

        public OpeningSplashCanvasView(Context context, int themeState, int centerCol, int edgeCol, int accentColor, int trackBgColor) {
            super(context);
            this.themeState = themeState;
            this.centerCol = centerCol;
            this.edgeCol = edgeCol;
            this.accentColor = accentColor;
            this.trackBgColor = trackBgColor;
            this.dp = context.getResources().getDisplayMetrics().density;
            fillPaint.setStyle(Paint.Style.FILL);
        }

        public void setProgress(float p) {
            this.progress = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f;

            // 1. Clean studio radial vignette backdrop (cached, zero per-frame allocation)
            if (cachedBgShader == null || cachedW != w || cachedH != h) {
                cachedW = w; cachedH = h;
                cachedBgShader = new RadialGradient(cx, cy, Math.max(w, h) * 0.68f,
                        centerCol, edgeCol, Shader.TileMode.CLAMP);
                int auraAlpha = (themeState == 0) ? 28 : 44;
                int auraCore = Color.argb(auraAlpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor));
                cachedAuraShader = new RadialGradient(cx, cy, 130f * dp,
                        new int[]{auraCore, Color.TRANSPARENT}, new float[]{0f, 1f}, Shader.TileMode.CLAMP);
            }
            bgPaint.setShader(cachedBgShader);
            canvas.drawRect(0, 0, w, h, bgPaint);

            // 2. Soft subtle studio glow behind logo
            bgPaint.setShader(cachedAuraShader);
            bgPaint.setAlpha((int) (255 * Math.min(1f, 0.45f + progress * 1.4f)));
            canvas.drawCircle(cx, cy, 130f * dp, bgPaint);
            bgPaint.setAlpha(255);
            bgPaint.setShader(null);

            // 3. Standard minimalist bottom loading bar (cleanly spaced near bottom edge)
            float barW = Math.min(w * 0.34f, 210f * dp);
            float barH = 4.0f * dp;
            float barLeft = cx - barW / 2f;
            float barTop = h - 34f * dp;
            float r = barH / 2f;

            // Smooth studio ease curve so loading feels responsive and deliberate
            float rawFill = Math.min(1f, progress / 0.87f);
            float easedFill = 1f - (float) Math.pow(1f - rawFill, 1.85);

            // Track background
            fillPaint.setColor(trackBgColor);
            fillPaint.setAlpha(themeState == 0 ? 150 : 95);
            rect.set(barLeft, barTop, barLeft + barW, barTop + barH);
            canvas.drawRoundRect(rect, r, r, fillPaint);

            // Progress fill
            float filledW = Math.max(barH, barW * easedFill);
            fillPaint.setColor(accentColor);
            fillPaint.setAlpha(255);
            rect.set(barLeft, barTop, barLeft + filledW, barTop + barH);
            canvas.drawRoundRect(rect, r, r, fillPaint);
        }
    }

    private void showOverlaySmoothly(View v) { if (v != null) { v.setAlpha(0f); v.setVisibility(View.VISIBLE); v.animate().alpha(1f).setDuration(250).start(); } }
    private void hideOverlaySmoothly(View v) { if (v != null) v.animate().alpha(0f).setDuration(250).withEndAction(() -> v.setVisibility(View.GONE)).start(); }
    private void fadeOutHudSmoothly(View p) { if (p != null) p.animate().alpha(0f).setDuration(250).withEndAction(() -> p.setVisibility(View.INVISIBLE)).start(); }
    private void fadeInHudSmoothly(View p) { if (p != null) { p.setAlpha(0f); p.setVisibility(View.VISIBLE); p.animate().alpha(1f).setDuration(250).start(); } }

    private GradientDrawable createPillShape(int color) { GradientDrawable s = new GradientDrawable(); s.setColor(color); s.setCornerRadius(1000f); return s; }
    private GradientDrawable createBoxShape(int color) { GradientDrawable s = new GradientDrawable(); s.setColor(color); s.setCornerRadius(30f); return s; }

    @Override
    public void onBackPressed() {
        if (openingOverlay != null && openingOverlay.getVisibility() == View.VISIBLE) { stopOpeningAnimationAndSound(); finish(); return; }
            if (thriveLobby != null && thriveLobby.getVisibility() == View.VISIBLE) {
                leaveMultiplayerCompletely();
                return;
            }
            if (mpResultOverlay != null && mpResultOverlay.getVisibility() == View.VISIBLE) {
                returnToPersistentLobby();
                return;
            }
        if (difficultyOverlay != null && difficultyOverlay.getVisibility() == View.VISIBLE) { finish(); return; }
        if (gameOverOverlay != null && gameOverOverlay.getVisibility() == View.VISIBLE) { finish(); return; }
        if (pauseOverlay != null && pauseOverlay.getVisibility() == View.VISIBLE) { finish(); return; }
        if (gameEngine != null && gameEngine.isPlaying() && !gameEngine.isGameOver()) { if (btnPause != null) { btnPause.performClick(); return; } }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (openingOverlay != null && openingOverlay.getVisibility() == View.VISIBLE) {
            finishOpeningImmediately();
        } else {
            stopOpeningTune();
        }
        boolean isPauseMenuVisible = (pauseOverlay != null && pauseOverlay.getVisibility() == View.VISIBLE);
        boolean isDiffMenuVisible = (difficultyOverlay != null && difficultyOverlay.getVisibility() == View.VISIBLE);
        if (gameEngine != null && gameEngine.isPlaying() && !gameEngine.isGameOver() && !isPauseMenuVisible && !isDiffMenuVisible) {
            if (btnPause != null) btnPause.performClick();
        }
    }

    @Override
    protected void onDestroy() {
        stopOpeningAnimationAndSound();
        if (p2pManager != null) {
            if (mpRoleIsHost) p2pManager.closeAsHost(); else p2pManager.closeAsClient();
            p2pManager = null;
        }
        super.onDestroy();
    }

    @Override
    public void finish() {
        stopOpeningAnimationAndSound();
        super.finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }
    public static class GameIconView extends View {
        public static final int ICON_PAUSE = 0, ICON_PLAY = 1;
        private int iconType = ICON_PAUSE;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        public GameIconView(Context context) { super(context); paint.setStyle(Paint.Style.FILL); }
        public void setIcon(int type, int color) { this.iconType = type; paint.setColor(color); invalidate(); }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            if (iconType == ICON_PAUSE) {
                canvas.drawRoundRect(cx - 7f, cy - 8f, cx - 2f, cy + 8f, 3f, 3f, paint);
                canvas.drawRoundRect(cx + 2f, cy - 8f, cx + 7f, cy + 8f, 3f, 3f, paint);
            } else {
                Path p = new Path(); p.moveTo(cx - 4f, cy - 9f); p.lineTo(cx + 7f, cy); p.lineTo(cx - 4f, cy + 9f); p.close();
                canvas.drawPath(p, paint);
            }
        }
    }

    private static class PauseTileHolder {
        final LinearLayout root;
        final PauseTileIconView icon;
        final TextView title, sub;
        PauseTileHolder(LinearLayout r, PauseTileIconView i, TextView t, TextView s) {
            this.root = r; this.icon = i; this.title = t; this.sub = s;
        }
    }

    public static class PauseScoreTrackView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int trackBgColor, trackFillColor;
        private float progress = 0f;

        public PauseScoreTrackView(Context context, int trackBgColor, int trackFillColor) {
            super(context);
            this.trackBgColor = trackBgColor;
            this.trackFillColor = trackFillColor;
            paint.setStyle(Paint.Style.FILL);
        }

        public void setProgress(float p) {
            this.progress = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float barH = Math.max(3f, h * 0.34f);
            float top = (h - barH) / 2f;
            float r = barH / 2f;

            paint.setColor(trackBgColor);
            rect.set(0f, top, w, top + barH);
            canvas.drawRoundRect(rect, r, r, paint);

            if (progress > 0.01f) {
                paint.setColor(trackFillColor);
                float fillW = Math.max(barH, w * progress);
                rect.set(0f, top, fillW, top + barH);
                canvas.drawRoundRect(rect, r, r, paint);
            }
        }
    }

    public static class PauseTileIconView extends View {
        public static final int ICON_RESUME = 0, ICON_VIB = 1, ICON_MUSIC = 2, ICON_ENEMY_SFX = 3;
        public static final int ICON_PG_LIGHT = 4, ICON_PG_DARK = 5, ICON_PG_AMOLED = 6;
        public static final int ICON_MALE = 7, ICON_FEMALE = 8, ICON_RESTART = 9, ICON_EXIT = 10;

        private int iconType = ICON_RESUME;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();

        public PauseTileIconView(Context context) {
            super(context);
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
        }

        public void setIcon(int type, int color) {
            this.iconType = type;
            fillPaint.setColor(color); strokePaint.setColor(color);
            invalidate();
        }
        public void setIconType(int type) { this.iconType = type; invalidate(); }
        public void setIconColor(int color) { fillPaint.setColor(color); strokePaint.setColor(color); invalidate(); }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f, s = Math.min(w, h) / 24f;
            strokePaint.setStrokeWidth(2.0f * s);

            switch (iconType) {
                case ICON_RESUME:
                    path.reset();
                    path.moveTo(cx - 5.5f * s, cy - 7.5f * s);
                    path.lineTo(cx + 7.5f * s, cy);
                    path.lineTo(cx - 5.5f * s, cy + 7.5f * s);
                    path.close();
                    canvas.drawPath(path, fillPaint);
                    break;
                case ICON_VIB:
                    rect.set(cx - 4.2f * s, cy - 7.5f * s, cx + 4.2f * s, cy + 7.5f * s);
                    canvas.drawRoundRect(rect, 2f * s, 2f * s, strokePaint);
                    canvas.drawLine(cx - 7.5f * s, cy - 4.5f * s, cx - 7.5f * s, cy + 4.5f * s, strokePaint);
                    canvas.drawLine(cx + 7.5f * s, cy - 4.5f * s, cx + 7.5f * s, cy + 4.5f * s, strokePaint);
                    break;
                case ICON_MUSIC:
                    canvas.drawCircle(cx - 3.5f * s, cy + 5.2f * s, 3.0f * s, fillPaint);
                    canvas.drawLine(cx - 0.8f * s, cy + 5.0f * s, cx - 0.8f * s, cy - 7.0f * s, strokePaint);
                    path.reset();
                    path.moveTo(cx - 0.8f * s, cy - 7.0f * s);
                    path.quadTo(cx + 6.5f * s, cy - 5.5f * s, cx + 5.8f * s, cy - 0.5f * s);
                    canvas.drawPath(path, strokePaint);
                    break;
                case ICON_ENEMY_SFX:
                    path.reset();
                    path.moveTo(cx - 8f * s, cy - 3f * s);
                    path.lineTo(cx - 4f * s, cy - 3f * s);
                    path.lineTo(cx + 0.5f * s, cy - 7f * s);
                    path.lineTo(cx + 0.5f * s, cy + 7f * s);
                    path.lineTo(cx - 4f * s, cy + 3f * s);
                    path.lineTo(cx - 8f * s, cy + 3f * s);
                    path.close();
                    canvas.drawPath(path, fillPaint);
                    rect.set(cx - 1f * s, cy - 4.5f * s, cx + 5.5f * s, cy + 4.5f * s);
                    canvas.drawArc(rect, -50f, 100f, false, strokePaint);
                    rect.set(cx + 1f * s, cy - 7.5f * s, cx + 9f * s, cy + 7.5f * s);
                    canvas.drawArc(rect, -50f, 100f, false, strokePaint);
                    break;
                case ICON_PG_LIGHT:
                    canvas.drawCircle(cx, cy, 4.2f * s, fillPaint);
                    for (int i = 0; i < 8; i++) {
                        double a = i * (Math.PI / 4.0);
                        canvas.drawLine(cx + (float) Math.cos(a) * 6.5f * s, cy + (float) Math.sin(a) * 6.5f * s,
                                cx + (float) Math.cos(a) * 9.0f * s, cy + (float) Math.sin(a) * 9.0f * s, strokePaint);
                    }
                    break;
                case ICON_PG_DARK:
                    path.reset();
                    rect.set(cx - 7.5f * s, cy - 7.5f * s, cx + 7.5f * s, cy + 7.5f * s);
                    path.addArc(rect, 35f, 255f);
                    path.quadTo(cx - 2.5f * s, cy - 1.5f * s, cx + 6.1f * s, cy + 4.3f * s);
                    path.close();
                    canvas.drawPath(path, fillPaint);
                    break;
                case ICON_PG_AMOLED:
                    canvas.drawCircle(cx, cy, 5.2f * s, fillPaint);
                    canvas.save(); canvas.translate(cx, cy); canvas.rotate(-22f);
                    rect.set(-9.5f * s, -2.6f * s, 9.5f * s, 2.6f * s);
                    canvas.drawOval(rect, strokePaint);
                    canvas.restore();
                    break;
                case ICON_MALE:
                    canvas.drawCircle(cx - 2.2f * s, cy + 2.2f * s, 4.8f * s, strokePaint);
                    canvas.drawLine(cx + 1.2f * s, cy - 1.2f * s, cx + 7.2f * s, cy - 7.2f * s, strokePaint);
                    canvas.drawLine(cx + 3.0f * s, cy - 7.2f * s, cx + 7.2f * s, cy - 7.2f * s, strokePaint);
                    canvas.drawLine(cx + 7.2f * s, cy - 3.0f * s, cx + 7.2f * s, cy - 7.2f * s, strokePaint);
                    break;
                case ICON_FEMALE:
                    canvas.drawCircle(cx, cy - 2.6f * s, 4.8f * s, strokePaint);
                    canvas.drawLine(cx, cy + 2.2f * s, cx, cy + 8.5f * s, strokePaint);
                    canvas.drawLine(cx - 3.2f * s, cy + 5.6f * s, cx + 3.2f * s, cy + 5.6f * s, strokePaint);
                    break;
                case ICON_RESTART:
                    rect.set(cx - 6.8f * s, cy - 6.8f * s, cx + 6.8f * s, cy + 6.8f * s);
                    canvas.drawArc(rect, -60f, 285f, false, strokePaint);
                    path.reset();
                    path.moveTo(cx + 3.5f * s, cy - 9.0f * s);
                    path.lineTo(cx + 7.8f * s, cy - 5.2f * s);
                    path.lineTo(cx + 2.5f * s, cy - 3.6f * s);
                    path.close();
                    canvas.drawPath(path, fillPaint);
                    break;
                case ICON_EXIT:
                    path.reset();
                    path.moveTo(cx + 1.5f * s, cy - 7.5f * s);
                    path.lineTo(cx - 6.8f * s, cy - 7.5f * s);
                    path.lineTo(cx - 6.8f * s, cy + 7.5f * s);
                    path.lineTo(cx + 1.5f * s, cy + 7.5f * s);
                    canvas.drawPath(path, strokePaint);
                    canvas.drawLine(cx - 1.5f * s, cy, cx + 7.8f * s, cy, strokePaint);
                    canvas.drawLine(cx + 4.4f * s, cy - 3.4f * s, cx + 7.8f * s, cy, strokePaint);
                    canvas.drawLine(cx + 4.4f * s, cy + 3.4f * s, cx + 7.8f * s, cy, strokePaint);
                    break;
            }
        }
    }

    // =========================================================================
    // THEME-AWARE GAME OVER DASHBOARD (CENTER STATS + POWER-UPS BAR + RIGHT SNAPSHOT)
    // =========================================================================
    public static class GameOverStatsView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path iconPath = new Path();
        private final RectF rect = new RectF();
        private final RectF iconRect = new RectF();
        private final Matrix shaderMatrix = new Matrix();
        private final float dp;
        private final int themeState;

        private int bestEasy, bestMed, bestDiff, gamesEasy, gamesMed, gamesDiff, killsDone, activeDiff;
        private final int[] weaponUsage = new int[ThriveWeaponPack.TOTAL_PLAYER_WEAPONS];
        private final int[] powerUpUsage = new int[ThrivePowerUpPack.TOTAL_POWERUPS];
        private Bitmap deathSnapshot;
        private BitmapShader snapShader;
        private String deathCauseText = "Killed in Action";

        private static final String[] GUN_LABELS = {
                "Knife", "Eagle", "M-Gun", "Shotgn", "Rocket", "Flame", "Sniper", "Laser",
                "Tesla", "MiniG", "Grenad", "X-Bow", "Railgn", "Cryo", "Plasma", "Acid",
                "Ripper", "Vortex", "D-SMG", "AK-47", "M4A1", "P90", "Barret", "AA-12",
                "Tommy", "Python", "Vector", "Javeln", "Katana", "Urumi", "Hammer", "Axe",
                "Scythe", "Garand", "MP5SD", "M249", "Coach", "AUG", "FLASH"
        };

        public GameOverStatsView(Context context, int themeState) {
            super(context);
            this.themeState = themeState;
            this.dp = context.getResources().getDisplayMetrics().density;
            textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            strokePaint.setStyle(Paint.Style.STROKE);
        }

        public void updateStats(int bEasy, int bMed, int bDiff, int gEasy, int gMed, int gDiff,
                                int kills, int[] usage, int[] puUsage, int currentDiff, Bitmap snapshot, String deathCause) {
            this.bestEasy = bEasy; this.bestMed = bMed; this.bestDiff = bDiff;
            this.gamesEasy = gEasy; this.gamesMed = gMed; this.gamesDiff = gDiff;
            this.killsDone = kills; this.activeDiff = currentDiff;
            for (int i = 0; i < this.weaponUsage.length; i++) this.weaponUsage[i] = 0;
            if (usage != null) System.arraycopy(usage, 0, this.weaponUsage, 0, Math.min(usage.length, this.weaponUsage.length));
            for (int i = 0; i < this.powerUpUsage.length; i++) this.powerUpUsage[i] = 0;
            if (puUsage != null) System.arraycopy(puUsage, 0, this.powerUpUsage, 0, Math.min(puUsage.length, this.powerUpUsage.length));
            this.deathSnapshot = snapshot;
            this.snapShader = (snapshot != null && !snapshot.isRecycled()) ? new BitmapShader(snapshot, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) : null;
            this.deathCauseText = (deathCause != null && !deathCause.isEmpty()) ? deathCause : "Killed in Action";
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;

            int panelBg, panelStroke, textMain, textSub, colEasy, colMed, colDiff, activeShotCol, goldAccent;
            if (themeState == 0) {
                panelBg = Color.parseColor("#E2ECE0"); panelStroke = Color.parseColor("#C5D9C1");
                textMain = Color.parseColor("#1B3022"); textSub = Color.parseColor("#4E6E58");
                colEasy = Color.parseColor("#16A34A"); colMed = Color.parseColor("#0284C7"); colDiff = Color.parseColor("#DC2626");
                activeShotCol = Color.parseColor("#0284C7"); goldAccent = Color.parseColor("#B45309");
            } else if (themeState == 1) {
                panelBg = Color.parseColor("#183258"); panelStroke = Color.parseColor("#2B5288");
                textMain = Color.parseColor("#F0F9FF"); textSub = Color.parseColor("#93C5FD");
                colEasy = Color.parseColor("#34D399"); colMed = Color.parseColor("#38BDF8"); colDiff = Color.parseColor("#FB7185");
                activeShotCol = Color.parseColor("#38BDF8"); goldAccent = Color.parseColor("#FACC15");
            } else {
                panelBg = Color.parseColor("#121624"); panelStroke = Color.parseColor("#222B45");
                textMain = Color.parseColor("#F8FAFC"); textSub = Color.parseColor("#94A3B8");
                colEasy = Color.parseColor("#4ADE80"); colMed = Color.parseColor("#38BDF8"); colDiff = Color.parseColor("#F43F5E");
                activeShotCol = Color.parseColor("#A855F7"); goldAccent = Color.parseColor("#FDE047");
            }

            float gap = 6.5f * dp;
            float snapW = Math.min(h * 0.78f, w * 0.27f);
            float centerX = 0f, centerW = w - snapW - gap;

            // 1. TOP ROW: High Scores (Easy / Medium / Difficult)
            float boxW = (centerW - gap * 2f) / 3f, boxH = 38f * dp;
            String[] titles = {"EASY BEST", "MEDIUM BEST", "DIFFICULT BEST"};
            int[] bests = {bestEasy, bestMed, bestDiff}, accents = {colEasy, colMed, colDiff};

            for (int i = 0; i < 3; i++) {
                float left = centerX + i * (boxW + gap);
                rect.set(left, 0, left + boxW, boxH);
                paint.setStyle(Paint.Style.FILL); paint.setColor(panelBg);
                canvas.drawRoundRect(rect, 12f * dp, 12f * dp, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(i == activeDiff ? 2.0f * dp : 1.1f * dp);
                paint.setColor(i == activeDiff ? accents[i] : panelStroke);
                canvas.drawRoundRect(rect, 12f * dp, 12f * dp, paint);

                textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(7.6f * dp); textPaint.setColor(accents[i]);
                canvas.drawText(titles[i], left + boxW / 2f, 13.5f * dp, textPaint);
                textPaint.setTextSize(12.0f * dp); textPaint.setColor(textMain);
                canvas.drawText(String.valueOf(bests[i]), left + boxW / 2f, 30.5f * dp, textPaint);
            }

            // 2. MIDDLE STRIP: Golden Power-Ups Used This Match (Total + Per-Item Icons & Counts)
            float puTop = boxH + gap, puH = 34f * dp;
            rect.set(centerX, puTop, centerX + centerW, puTop + puH);
            paint.setStyle(Paint.Style.FILL); paint.setColor(panelBg);
            canvas.drawRoundRect(rect, 12f * dp, 12f * dp, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.1f * dp); paint.setColor(panelStroke);
            canvas.drawRoundRect(rect, 12f * dp, 12f * dp, paint);

            int totalPowerUps = 0;
            for (int c : powerUpUsage) totalPowerUps += c;

            float titleColW = Math.min(82f * dp, centerW * 0.22f);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(6.6f * dp); textPaint.setColor(goldAccent);
            canvas.drawText("POWER-UPS", centerX + titleColW / 2f, puTop + 13.5f * dp, textPaint);
            textPaint.setTextSize(9.5f * dp); textPaint.setColor(totalPowerUps > 0 ? goldAccent : textMain);
            canvas.drawText("Total: " + totalPowerUps, centerX + titleColW / 2f, puTop + 26.5f * dp, textPaint);

            float itemsAreaLeft = centerX + titleColW;
            float itemSlotW = (centerW - titleColW - 4f * dp) / ThrivePowerUpPack.TOTAL_POWERUPS;
            for (int p = 0; p < ThrivePowerUpPack.TOTAL_POWERUPS; p++) {
                float sx = itemsAreaLeft + p * itemSlotW;
                float iconCX = sx + 12f * dp;
                float iconCY = puTop + puH / 2f;
                ThrivePowerUpPack.drawPowerUpIcon(canvas, iconCX, iconCY, 0.70f * dp, p, paint, strokePaint, iconPath, iconRect);

                float txtX = sx + 22f * dp;
                textPaint.setTextAlign(Paint.Align.LEFT);
                textPaint.setTextSize(6.4f * dp); textPaint.setColor(textSub);
                canvas.drawText(ThrivePowerUpPack.getShortLabel(p), txtX, puTop + 13.8f * dp, textPaint);
                textPaint.setTextSize(8.8f * dp); textPaint.setColor(powerUpUsage[p] > 0 ? goldAccent : textMain);
                canvas.drawText("x" + powerUpUsage[p], txtX, puTop + 26.2f * dp, textPaint);
            }

            // 3. BOTTOM SECTION: Pie Chart + 6x5 Weapon Shots Grid
            float secTop = puTop + puH + gap, secH = h - secTop;
            float pieCardW = centerW * 0.30f, shotsCardW = centerW - pieCardW - gap;

            rect.set(centerX, secTop, centerX + pieCardW, secTop + secH);
            paint.setStyle(Paint.Style.FILL); paint.setColor(panelBg);
            canvas.drawRoundRect(rect, 14f * dp, 14f * dp, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.1f * dp); paint.setColor(panelStroke);
            canvas.drawRoundRect(rect, 14f * dp, 14f * dp, paint);

            float titleH = 9.0f * dp, legRowStep = 10.2f * dp, legBlockH = legRowStep * 2f + 8f * dp;
            float maxPieR = Math.min(pieCardW * 0.28f, (secH - titleH - legBlockH - 18f * dp) / 2f);
            float pieR = Math.max(12f * dp, maxPieR);
            float uniformGap = Math.max(3.8f * dp, (secH - (titleH + pieR * 2f + legBlockH)) / 4f);

            float pieCX = centerX + pieCardW / 2f;
            float titleBaseY = secTop + uniformGap + titleH - 1f * dp;
            textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(7.8f * dp); textPaint.setColor(textMain);
            canvas.drawText("GAMES PLAYED", pieCX, titleBaseY, textPaint);

            float pieCY = secTop + uniformGap + titleH + uniformGap + pieR;
            int totalGames = gamesEasy + gamesMed + gamesDiff;

            rect.set(pieCX - pieR, pieCY - pieR, pieCX + pieR, pieCY + pieR);
            paint.setStyle(Paint.Style.FILL);
            if (totalGames <= 0) {
                paint.setColor(textSub); canvas.drawArc(rect, 0f, 360f, true, paint);
            } else {
                float startAngle = -90f;
                int[] counts = {gamesEasy, gamesMed, gamesDiff};
                for (int i = 0; i < 3; i++) {
                    if (counts[i] <= 0) continue;
                    float sweep = (counts[i] * 360f) / totalGames;
                    paint.setColor(accents[i]); canvas.drawArc(rect, startAngle, sweep, true, paint);
                    startAngle += sweep;
                }
            }
            paint.setColor(panelBg); canvas.drawCircle(pieCX, pieCY, pieR * 0.52f, paint);
            textPaint.setTextSize(8.4f * dp); textPaint.setColor(textMain);
            canvas.drawText(String.valueOf(totalGames), pieCX, pieCY + 3.0f * dp, textPaint);

            float legFirstRowY = pieCY + pieR + uniformGap + 6.8f * dp;
            int[] counts = {gamesEasy, gamesMed, gamesDiff};
            String[] modeNames = {"Easy: ", "Med: ", "Diff: "};
            textPaint.setTextSize(7.0f * dp);
            float maxLegW = 0f;
            String[] legStrings = new String[3];
            for (int i = 0; i < 3; i++) {
                int pct = totalGames > 0 ? Math.round((counts[i] * 100f) / totalGames) : 0;
                legStrings[i] = modeNames[i] + counts[i] + " (" + pct + "%)";
                maxLegW = Math.max(maxLegW, textPaint.measureText(legStrings[i]));
            }
            float blockLeft = pieCX - (maxLegW + 8f * dp) / 2f;
            textPaint.setTextAlign(Paint.Align.LEFT);
            for (int i = 0; i < 3; i++) {
                float ly = legFirstRowY + i * legRowStep;
                paint.setColor(accents[i]); canvas.drawCircle(blockLeft + 2.4f * dp, ly - 2.4f * dp, 2.4f * dp, paint);
                textPaint.setColor(textMain);
                canvas.drawText(legStrings[i], blockLeft + 8f * dp, ly, textPaint);
            }

            // Center-Right Card: 6x5 Weapon Shots Used Grid (29 Weapons)
            float shotsX = centerX + pieCardW + gap;
            rect.set(shotsX, secTop, shotsX + shotsCardW, secTop + secH);
            paint.setStyle(Paint.Style.FILL); paint.setColor(panelBg);
            canvas.drawRoundRect(rect, 14f * dp, 14f * dp, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.1f * dp); paint.setColor(panelStroke);
            canvas.drawRoundRect(rect, 14f * dp, 14f * dp, paint);

            textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(7.8f * dp); textPaint.setColor(textMain);
            canvas.drawText("WEAPON SHOTS USED", shotsX + shotsCardW / 2f, titleBaseY, textPaint);

            float padX = 4f * dp;
            float gridTop = titleBaseY + 4.5f * dp;
            float gridBottom = secTop + secH - 4f * dp;
            float gridW = shotsCardW - padX * 2f, gridH = gridBottom - gridTop;
            int cols = 8, rows = 5;
            float cellW = gridW / cols, cellH = gridH / rows;

            for (int i = 0; i < GUN_LABELS.length; i++) {
                int r = i / cols, c = i % cols;
                float cx = shotsX + padX + c * cellW + cellW / 2f;
                float cy = gridTop + r * cellH + cellH / 2f;
                textPaint.setTextSize(4.9f * dp); textPaint.setColor(textSub);
                canvas.drawText(GUN_LABELS[i], cx, cy - 1.1f * dp, textPaint);
                textPaint.setTextSize(6.8f * dp); textPaint.setColor(weaponUsage[i] > 0 ? activeShotCol : textMain);
                canvas.drawText(String.valueOf(weaponUsage[i]), cx, cy + 5.8f * dp, textPaint);
            }

            // 4. RIGHT PANEL: Death Screenshot + Death Cause Pill
            float snapLeft = centerW + gap;
            rect.set(snapLeft, 0, w, h);
            paint.setStyle(Paint.Style.FILL); paint.setColor(panelBg);
            canvas.drawRoundRect(rect, 16f * dp, 16f * dp, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.2f * dp); paint.setColor(panelStroke);
            canvas.drawRoundRect(rect, 16f * dp, 16f * dp, paint);

            float imgPad = 7f * dp;
            rect.set(snapLeft + imgPad, imgPad, w - imgPad, h - imgPad);
            if (snapShader != null && deathSnapshot != null && !deathSnapshot.isRecycled()) {
                float scale = Math.max(rect.width() / deathSnapshot.getWidth(), rect.height() / deathSnapshot.getHeight());
                shaderMatrix.reset();
                shaderMatrix.postTranslate(-deathSnapshot.getWidth() / 2f, -deathSnapshot.getHeight() / 2f);
                shaderMatrix.postScale(scale, scale);
                shaderMatrix.postTranslate(rect.centerX(), rect.centerY());
                snapShader.setLocalMatrix(shaderMatrix);
                bmpPaint.setShader(snapShader);
                canvas.drawRoundRect(rect, 12f * dp, 12f * dp, bmpPaint);
                bmpPaint.setShader(null);
            } else {
                paint.setStyle(Paint.Style.FILL); paint.setColor(Color.parseColor("#111827"));
                canvas.drawRoundRect(rect, 12f * dp, 12f * dp, paint);
            }

            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2f * dp); paint.setColor(colDiff);
            canvas.drawRoundRect(rect, 12f * dp, 12f * dp, paint);

            paint.setStyle(Paint.Style.FILL); paint.setColor(Color.parseColor("#D9000000"));
            RectF tagRect = new RectF(snapLeft + imgPad + 6f * dp, imgPad + 6f * dp, w - imgPad - 6f * dp, imgPad + 26f * dp);
            canvas.drawRoundRect(tagRect, 8f * dp, 8f * dp, paint);
            textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(7.8f * dp); textPaint.setColor(Color.parseColor("#FF8787"));
            canvas.drawText(deathCauseText, tagRect.centerX(), tagRect.centerY() + 2.8f * dp, textPaint);
        }
    }
}