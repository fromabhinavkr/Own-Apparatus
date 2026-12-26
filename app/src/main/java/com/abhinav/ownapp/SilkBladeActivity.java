package com.abhinav.ownapp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Board Games Suite (Chess, Carrom Board, Customizable XOX, Othello, Checkers & XiangQi) hosted under SilkBladeActivity
 * for drop-in gallery/manifest compatibility. Features a stable responsive flex layout,
 * fully rounded UI, Light/Dark/AMOLED theme sync with matching system bars, ic_play_arrow
 * Play buttons, and a unified morphing pill HUD/Pause/Game Over overlay.
 */
@SuppressWarnings("SpellCheckingInspection")
public class SilkBladeActivity extends AppCompatActivity {

    private BoardGamesView gameView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        supportRequestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        gameView = new BoardGamesView(this);
        gameView.applyTheme(readThemeState());
        setContentView(gameView);
        applyThemeAndSystemBars();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (gameView != null && gameView.handleBackPress()) return;
                finish();
            }
        });
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyThemeAndSystemBars();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyThemeAndSystemBars();
        if (gameView != null) gameView.onHostResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (gameView != null) gameView.onHostPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (gameView != null) gameView.releaseResources();
    }

    private int readThemeState() {
        SharedPreferences p = getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);
        int s = p.getInt("app_theme_state", -1);
        return s == -1 ? (p.getBoolean(SnakeWidget.PREF_IS_DARK, true) ? 1 : 0) : s;
    }

    @SuppressWarnings("deprecation")
    private void applyThemeAndSystemBars() {
        try {
            int state = readThemeState();
            Window w = getWindow();
            WindowCompat.setDecorFitsSystemWindows(w, false);
            w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                w.setAttributes(lp);
            }
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) w.setNavigationBarContrastEnforced(false);
            w.setBackgroundDrawable(new ColorDrawable(BoardGamesView.getBackgroundColorForTheme(state)));

            WindowInsetsControllerCompat ctrl = WindowCompat.getInsetsController(w, w.getDecorView());
            boolean isLight = (state == 0);
            ctrl.setAppearanceLightStatusBars(isLight);
            ctrl.setAppearanceLightNavigationBars(isLight);
            if (gameView != null) gameView.applyTheme(state);
        } catch (Exception ignored) {}
    }

    // ==================== DATA MODELS ====================

    private static class SparkParticle {
        float x, y, vx, vy, life;
        final float size, maxLife;
        final int color;

        SparkParticle(float x, float y, float vx, float vy, float size, float life, int color) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.size = size; this.life = life; this.maxLife = life; this.color = color;
        }
    }

    // ==================== PROCEDURAL AUDIO ENGINE ====================

    private static class BoardAudioEngine {
        private static final int SR = 22050;
        private static final double[][] CHORDS = {
                {261.63, 329.63, 392.0}, {220.0, 261.63, 329.63},
                {174.61, 220.0, 261.63}, {196.0, 246.94, 293.66}
        };
        private final Object lock = new Object();
        private final List<Clip> clips = new ArrayList<>();
        private AudioTrack track;
        private Thread thread;
        private volatile boolean running, musicOn;
        volatile boolean sfxOn = true;
        private final short[] sPop, sWood, sCap, sChk, sClack, sPkt, sWin;

        private static class Clip {
            final short[] d;
            final float v;
            int p;
            Clip(short[] d, float v) { this.d = d; this.v = v; }
        }

        BoardAudioEngine() {
            sPop = tone(0.065f, 520f, 760f, 0.45f);
            sWood = knock(0.085f, 210f, 0.72f);
            sCap = knock(0.11f, 155f, 0.88f);
            sChk = tone(0.18f, 880f, 660f, 0.60f);
            sClack = knock(0.055f, 1180f, 0.75f);
            sPkt = tone(0.16f, 440f, 210f, 0.65f);
            sWin = fanfare();
        }

        void setMusicEnabled(boolean on) {
            synchronized (lock) {
                musicOn = on;
                if (on) lock.notifyAll();
            }
        }

        void start() {
            if (running) return;
            running = true;
            try {
                int buf = Math.max(AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 2048);
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                        .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(buf).setTransferMode(AudioTrack.MODE_STREAM).build();
                track.play();
            } catch (Exception e) {
                running = false;
                return;
            }
            thread = new Thread(this::loop, "BoardAudio");
            thread.setDaemon(true);
            thread.start();
        }

        private void loop() {
            short[] mix = new short[512];
            long idx = 0L;
            final int chordLen = SR * 4;
            while (running) {
                synchronized (lock) {
                    while (running && !musicOn && clips.isEmpty()) {
                        try { lock.wait(); } catch (InterruptedException e) { break; }
                    }
                    if (!running || (!musicOn && clips.isEmpty())) continue;
                }
                for (int i = 0; i < mix.length; i++) {
                    float sum = 0f;
                    if (musicOn) {
                        double[] ch = CHORDS[(int) ((idx / chordLen) % CHORDS.length)];
                        float env = (float) Math.sin(((float) (idx % chordLen) / chordLen) * Math.PI);
                        double t = (2.0 * Math.PI * idx) / SR;
                        sum += (float) (Math.sin(t * ch[0]) + Math.sin(t * ch[1]) * 0.75 + Math.sin(t * ch[2]) * 0.60) * env * 620f;
                    }
                    idx++;
                    synchronized (lock) {
                        for (int c = clips.size() - 1; c >= 0; c--) {
                            Clip cl = clips.get(c);
                            if (cl.p < cl.d.length) sum += cl.d[cl.p++] * cl.v; else clips.remove(c);
                        }
                    }
                    mix[i] = (short) Math.max(-32768f, Math.min(32767f, sum));
                }
                try { if (track != null && running) track.write(mix, 0, mix.length); } catch (Exception ignored) {}
            }
        }

        void stop() {
            running = false;
            synchronized (lock) { clips.clear(); lock.notifyAll(); }
            if (thread != null) { thread.interrupt(); thread = null; }
            if (track != null) { try { track.stop(); track.release(); } catch (Exception ignored) {} track = null; }
        }

        private void play(short[] d, float v) {
            if (!sfxOn || !running) return;
            synchronized (lock) { if (clips.size() < 12) { clips.add(new Clip(d, v)); lock.notifyAll(); } }
        }

        void playPop() { play(sPop, 0.75f); }
        void playWoodMove() { play(sWood, 0.85f); }
        void playCapture() { play(sCap, 0.95f); }
        void playCheck() { play(sChk, 0.85f); }
        void playCarromClack(float inten) { play(sClack, Math.max(0.15f, Math.min(1f, inten))); }
        void playPocket() { play(sPkt, 0.90f); }
        void playWin() { play(sWin, 0.88f); }

        private static short[] tone(float dur, float f0, float f1, float amp) {
            int n = (int) (SR * dur);
            short[] o = new short[n];
            double ph = 0.0;
            for (int i = 0; i < n; i++) {
                float t = (float) i / n;
                float env = (float) Math.sin(Math.min(1f, t * 5f) * Math.PI * 0.5) * (1f - t);
                ph += 2.0 * Math.PI * (f0 + (f1 - f0) * t) / SR;
                o[i] = (short) (Math.sin(ph) * env * amp * 28000f);
            }
            return o;
        }

        private static short[] knock(float dur, float freq, float amp) {
            int n = (int) (SR * dur);
            short[] o = new short[n];
            Random r = new Random(17);
            for (int i = 0; i < n; i++) {
                float t = (float) i / n;
                float env = (float) Math.exp(-t * 14.0);
                double a = 2.0 * Math.PI * freq * i / SR;
                float body = (float) (Math.sin(a) * 0.65 + Math.sin(a * 2.18) * 0.25);
                float tap = (r.nextFloat() * 2f - 1f) * 0.25f * (float) Math.exp(-t * 28.0);
                o[i] = (short) ((body + tap) * env * amp * 29000f);
            }
            return o;
        }

        private static short[] fanfare() {
            int n = (int) (SR * 0.55f);
            short[] o = new short[n];
            double[] notes = {523.25, 659.25, 783.99, 1046.5};
            for (int i = 0; i < n; i++) {
                float t = (float) i / n;
                float env = (float) Math.sin(Math.min(1f, t * 8f) * Math.PI * 0.5) * (1f - t * 0.75f);
                float sig = 0f;
                double w = 2.0 * Math.PI * i / SR;
                for (int k = 0; k < notes.length; k++) if (t >= k * 0.16f) sig += (float) Math.sin(w * notes[k]) * 0.25f;
                o[i] = (short) (sig * env * 0.65f * 28000f);
            }
            return o;
        }
    }

    // ==================== MAIN BOARD GAMES VIEW ====================

    private static class BoardGamesView extends View {
        private static final int SCREEN_HUB = 0, SCREEN_CHESS = 1, SCREEN_CARROM = 2, SCREEN_XOX = 3, SCREEN_OTHELLO = 4, SCREEN_CHECKERS = 5, SCREEN_XIANGQI = 6;
        private static final String PREFS = "BoardGamesSuitePrefs", KEY_SFX = "sfx_on", KEY_MUSIC = "music_on", KEY_HAPTIC = "haptic_on";
        private static final int COL_NAVY_ICON = 0xFF151C2C, COL_BTN_GREEN = 0xFF24C965, COL_BTN_RED = 0xFFEF473A, COL_BTN_BLUE = 0xFF4B89F5;
        private static final String[] HUB_TITLES = {"Chess", "Carrom Board", "XOX", "Othello", "Checkers", "XiangQi"};

        // Dynamic theme palette (0=Light, 1=Dark, 2=AMOLED)
        private int themeMode = 1, colBg = 0xFF161618, colCard = 0xFF262A34, colCardBorder = 0xFF343946;
        private int colTextPrimary = Color.WHITE, colTextSecondary = 0xFFA0A9BC, colPillTile = 0xFFDCE4FF;
        private int colPillOff = 0xFF393F4E, colIconOff = 0xFF8C95A8, colDarkPill = 0xFF151A24, colDarkPillText = Color.WHITE;
        private int colXoxCell = 0xFF1A1E29, colXoxMiniGrid = 0xFF333B4D, colDimScrim = 0xB8090C12;

        private final SharedPreferences prefs;
        private final BoardAudioEngine audio;
        private final Vibrator vibrator;
        private final ChessGameEngine chess;
        private final CarromGameEngine carrom;
        private final XoxGameEngine xox;
        private final OthelloGameEngine othello;
        private final CheckersGameEngine checkers;
        private final XiangQiGameEngine xiangqi;
        private final Drawable playArrowDrawable;
        private final Random rng = new Random();
        private final float dp;

        private boolean sfxOn, musicOn, hapticOn, loopRunning, vsComputer = true, isPaused, isGameOver, gameOverVictory;
        private float viewW = 1080f, viewH = 1920f, insetTop, insetBottom, insetLeft, insetRight, pillMorphRaw;
        private float hubContentTop, hubScrollY, hubMaxScroll, hubTouchDownY, hubLastTouchY;
        private boolean hubDragging;
        private int pressedHubCard = -1;
        private long lastFrameNanos;
        private int currentScreen = SCREEN_HUB, pillExpandedMode;
        private String gameOverTitle = "Game Over", gameOverScoreText = "Score: 0";

        // Hub 2-column grid rectangles (6 games: Chess, Carrom Board, XOX, Othello, Checkers, XiangQi)
        private final RectF hubMode1P = new RectF(), hubMode2P = new RectF();
        private final RectF[] hubCards = {new RectF(), new RectF(), new RectF(), new RectF(), new RectF(), new RectF()};
        private final RectF[] hubPrevs = {new RectF(), new RectF(), new RectF(), new RectF(), new RectF(), new RectF()};

        // Morphing HUD / Pause / Game Over rectangles
        private final RectF hudPillRect = new RectF(), hudPauseIconRect = new RectF(), currentPillRect = new RectF(), currentIconRect = new RectF();
        private final RectF pauseCardRect = new RectF(), pausePlayIconRect = new RectF(), pauseBtnSfx = new RectF(), pauseBtnMusic = new RectF(), pauseBtnHaptic = new RectF(), pauseBtnResume = new RectF(), pauseBtnExit = new RectF();
        private final RectF overCardRect = new RectF(), overFaceIconRect = new RectF(), overBtnRetry = new RectF(), overBtnQuit = new RectF();

        // Game board & controls rectangles
        private final RectF boardRect = new RectF(), carromSliderRect = new RectF(), othelloScoreRect = new RectF(), tmpRect = new RectF();
        private final RectF xoxInGameGridMinus = new RectF(), xoxInGameGridPlus = new RectF(), xoxInGameWinMinus = new RectF(), xoxInGameWinPlus = new RectF();

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final List<SparkParticle> particles = new ArrayList<>();

        BoardGamesView(Context context) {
            super(context);
            this.dp = getResources().getDisplayMetrics().density;
            this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            this.sfxOn = prefs.getBoolean(KEY_SFX, true);
            this.musicOn = prefs.getBoolean(KEY_MUSIC, true);
            this.hapticOn = prefs.getBoolean(KEY_HAPTIC, true);
            this.audio = new BoardAudioEngine();
            this.audio.sfxOn = sfxOn;
            syncMusicPlayback();
            this.vibrator = resolveVibrator(context);
            this.playArrowDrawable = loadPlayArrowDrawable(context);

            this.chess = new ChessGameEngine(this.dp, new ChessGameEngine.Callback() {
                @Override public void onPlayWoodMove() { audio.playWoodMove(); }
                @Override public void onPlayCapture() { audio.playCapture(); }
                @Override public void onPlayCheck() { audio.playCheck(); }
                @Override public void onPlayWin() { audio.playWin(); }
                @Override public void onVibrate(int ms) { vibrateMs(ms); }
                @Override public void onGameOver(String title, String scoreText, boolean victory) {
                    isGameOver = true;
                    pillExpandedMode = 2;
                    gameOverTitle = title.replace("AI", "Computer");
                    gameOverScoreText = scoreText.replace("AI", "Computer");
                    gameOverVictory = victory;
                }
                @Override public void onRequestInvalidate() { invalidate(); }
            });

            this.carrom = new CarromGameEngine(this.dp, new CarromGameEngine.Callback() {
                @Override public void onPlayClack(float intensity) { audio.playCarromClack(intensity); }
                @Override public void onPlayPocket() { audio.playPocket(); }
                @Override public void onPlayWin() { audio.playWin(); }
                @Override public void onVibrate(int ms) { vibrateMs(ms); }
                @Override public void onSpawnParticles(float x, float y, int color) { spawnParticles(x, y, color); }
                @Override public void onGameOver(String title, String scoreText, boolean victory) {
                    isGameOver = true;
                    pillExpandedMode = 2;
                    gameOverTitle = title.replace("AI", "Computer");
                    gameOverScoreText = scoreText.replace("AI", "Computer");
                    gameOverVictory = victory;
                }
            });

            this.xox = new XoxGameEngine(this.dp, new XoxGameEngine.Callback() {
                @Override public void onPlayPop() { audio.playPop(); }
                @Override public void onPlayWin() { audio.playWin(); }
                @Override public void onVibrate(int ms) { vibrateMs(ms); }
                @Override public void onSpawnParticles(float x, float y, int color) { spawnParticles(x, y, color); }
                @Override public void onGameOver(String title, String scoreText, boolean victory) {
                    isGameOver = true;
                    pillExpandedMode = 2;
                    gameOverTitle = title;
                    gameOverScoreText = scoreText;
                    gameOverVictory = victory;
                }
                @Override public void onRequestInvalidate() { invalidate(); }
            });

            this.othello = new OthelloGameEngine(this.dp, new OthelloGameEngine.Callback() {
                @Override public void onPlayWoodMove() { audio.playWoodMove(); }
                @Override public void onPlayFlip() { audio.playPop(); }
                @Override public void onPlayWin() { audio.playWin(); }
                @Override public void onVibrate(int ms) { vibrateMs(ms); }
                @Override public void onSpawnParticles(float x, float y, int color) { spawnParticles(x, y, color); }
                @Override public void onGameOver(String title, String scoreText, boolean victory) {
                    isGameOver = true;
                    pillExpandedMode = 2;
                    gameOverTitle = title;
                    gameOverScoreText = scoreText;
                    gameOverVictory = victory;
                }
                @Override public void onRequestInvalidate() { invalidate(); }
            });

            this.checkers = new CheckersGameEngine(this.dp, new CheckersGameEngine.Callback() {
                @Override public void onPlayWoodMove() { audio.playWoodMove(); }
                @Override public void onPlayCapture() { audio.playCapture(); }
                @Override public void onPlayKing() { audio.playCheck(); }
                @Override public void onPlayWin() { audio.playWin(); }
                @Override public void onVibrate(int ms) { vibrateMs(ms); }
                @Override public void onSpawnParticles(float x, float y, int color) { spawnParticles(x, y, color); }
                @Override public void onGameOver(String title, String scoreText, boolean victory) {
                    isGameOver = true;
                    pillExpandedMode = 2;
                    gameOverTitle = title;
                    gameOverScoreText = scoreText;
                    gameOverVictory = victory;
                }
                @Override public void onRequestInvalidate() { invalidate(); }
            });

            this.xiangqi = new XiangQiGameEngine(this.dp, new XiangQiGameEngine.Callback() {
                @Override public void onPlayWoodMove() { audio.playWoodMove(); }
                @Override public void onPlayCapture() { audio.playCapture(); }
                @Override public void onPlayCheck() { audio.playCheck(); }
                @Override public void onPlayWin() { audio.playWin(); }
                @Override public void onVibrate(int ms) { vibrateMs(ms); }
                @Override public void onSpawnParticles(float x, float y, int color) { spawnParticles(x, y, color); }
                @Override public void onGameOver(String title, String scoreText, boolean victory) {
                    isGameOver = true;
                    pillExpandedMode = 2;
                    gameOverTitle = title;
                    gameOverScoreText = scoreText;
                    gameOverVictory = victory;
                }
                @Override public void onRequestInvalidate() { invalidate(); }
            });

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

            ViewCompat.setOnApplyWindowInsetsListener(this, (v, insets) -> {
                Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                insetTop = b.top; insetBottom = b.bottom; insetLeft = b.left; insetRight = b.right;
                computeLayout();
                invalidate();
                return insets;
            });
        }

        @SuppressLint("DiscouragedApi")
        private static Drawable loadPlayArrowDrawable(Context ctx) {
            try {
                int id = ctx.getResources().getIdentifier("ic_play_arrow", "drawable", ctx.getPackageName());
                if (id != 0) {
                    Drawable d = ContextCompat.getDrawable(ctx, id);
                    if (d != null) return DrawableCompat.wrap(d.mutate());
                }
            } catch (Exception ignored) {}
            return null;
        }

        static int getBackgroundColorForTheme(int state) {
            return state == 0 ? Color.WHITE : (state == 1 ? 0xFF161618 : Color.BLACK);
        }

        void applyTheme(int state) {
            themeMode = state;
            int sliderTrack, toastBg, toastText;
            if (state == 0) { // Light Mode
                colBg = Color.WHITE; colCard = 0xFFF2F5FB; colCardBorder = 0xFFDCE3F0;
                colTextPrimary = 0xFF151C2C; colTextSecondary = 0xFF5D677B;
                colPillTile = 0xFFD1DEFF; colPillOff = 0xFFE0E6F2; colIconOff = 0xFF748096;
                colDarkPill = 0xFFE3E9F5; colDarkPillText = 0xFF151C2C;
                colXoxCell = Color.WHITE; colXoxMiniGrid = 0xFFCBD4E4; colDimScrim = 0x70151C2C;
                sliderTrack = 0xFFCBD5E1; toastBg = 0xEE151C2C; toastText = Color.WHITE;
            } else if (state == 1) { // Standard Dark Mode
                colBg = 0xFF161618; colCard = 0xFF242730; colCardBorder = 0xFF333846;
                colTextPrimary = Color.WHITE; colTextSecondary = 0xFFA0A9BC;
                colPillTile = 0xFFDCE4FF; colPillOff = 0xFF383E4D; colIconOff = 0xFF8C95A8;
                colDarkPill = 0xFF171A22; colDarkPillText = Color.WHITE;
                colXoxCell = 0xFF181B24; colXoxMiniGrid = 0xFF333B4D; colDimScrim = 0xB8090C12;
                sliderTrack = 0xFF42495B; toastBg = 0xDD1E232E; toastText = 0xFFDCE4FF;
            } else { // AMOLED Pure Black Mode
                colBg = Color.BLACK; colCard = 0xFF121318; colCardBorder = 0xFF242732;
                colTextPrimary = Color.WHITE; colTextSecondary = 0xFF8E95A5;
                colPillTile = 0xFFDCE4FF; colPillOff = 0xFF22252F; colIconOff = 0xFF7B8396;
                colDarkPill = 0xFF08090D; colDarkPillText = Color.WHITE;
                colXoxCell = 0xFF090A0E; colXoxMiniGrid = 0xFF262A36; colDimScrim = 0xCC000000;
                sliderTrack = 0xFF2E3340; toastBg = 0xEE14161D; toastText = 0xFFDCE4FF;
            }
            chess.setThemeColors(colCard, colCardBorder, colTextPrimary, colTextSecondary, colPillTile, colDimScrim);
            carrom.setThemeColors(colCard, colCardBorder, sliderTrack, colPillTile, toastBg, toastText);
            xox.setThemeColors(themeMode, colCard, colCardBorder, colXoxCell, colDarkPill, colDarkPillText, colPillTile);
            othello.setThemeColors(themeMode, colCard, colCardBorder, colTextPrimary, colTextSecondary, colDarkPill, colPillTile, toastBg, toastText);
            checkers.setThemeColors(themeMode, colCard, colCardBorder, colTextPrimary, colTextSecondary, colDarkPill, colPillTile, toastBg, toastText);
            xiangqi.setThemeColors(themeMode, colCard, colCardBorder, colTextPrimary, colTextSecondary, colDarkPill, colPillTile, toastBg, toastText);
            invalidate();
        }

        @SuppressWarnings("deprecation")
        private static Vibrator resolveVibrator(Context ctx) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                    return vm != null ? vm.getDefaultVibrator() : null;
                }
                return (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            } catch (Exception e) {
                return null;
            }
        }

        void onHostResume() { syncMusicPlayback(); audio.start(); loopRunning = true; lastFrameNanos = System.nanoTime(); postInvalidateOnAnimation(); }
        void onHostPause() { loopRunning = false; if (currentScreen != SCREEN_HUB && !isGameOver) isPaused = true; audio.stop(); }
        void releaseResources() { loopRunning = false; audio.stop(); chess.release(); carrom.release(); xox.release(); othello.release(); checkers.release(); xiangqi.release(); }

        /** Plays background music only when actively inside a game, never on the Board Games Hub. */
        private void syncMusicPlayback() {
            audio.setMusicEnabled(musicOn && currentScreen != SCREEN_HUB);
        }

        boolean handleBackPress() {
            if (currentScreen == SCREEN_HUB) return false;
            if (isGameOver) { returnToHub(); return true; }
            if (chess.isPromotionPending()) { chess.cancelPromotion(); return true; }
            isPaused = !isPaused;
            if (isPaused) pillExpandedMode = 1;
            vibrateLight();
            return true;
        }

        private void returnToHub() {
            currentScreen = SCREEN_HUB; isPaused = false; isGameOver = false; pressedHubCard = -1;
            chess.cancelPromotion(); xox.cancelPending(); othello.cancelPending(); checkers.cancelPending(); xiangqi.cancelPending();
            syncMusicPlayback();
            pillMorphRaw = 0f; pillExpandedMode = 0; particles.clear(); computeLayout();
        }

        private void vibrateLight() { vibrateMs(16); }

        @SuppressWarnings("deprecation")
        private void vibrateMs(int ms) {
            if (!hapticOn || vibrator == null) return;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
                else vibrator.vibrate(ms);
            } catch (Exception ignored) {}
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            viewW = Math.max(1f, w);
            viewH = Math.max(1f, h);
            computeLayout();
        }

        // ==================== RESPONSIVE FLEX LAYOUT ====================

        private void computeLayout() {
            float safeL = insetLeft, safeT = insetTop, safeR = viewW - insetRight, safeB = viewH - insetBottom;
            float safeW = Math.max(1f, safeR - safeL), safeH = Math.max(1f, safeB - safeT), pad = 16f * dp;
            boolean isLand = safeW > safeH;

            // 1. Top Header Bar (Title on left + Computer / 2 Player pill toggle on right; no exit button)
            float topBarY = safeT + (isLand ? 10f : 12f) * dp;
            float modeH = 40f * dp;
            float modeW = Math.min(204f * dp, safeW * (isLand ? 0.34f : 0.48f));
            float modeL = safeR - pad - modeW;
            hubMode1P.set(modeL, topBarY, modeL + modeW * 0.5f, topBarY + modeH);
            hubMode2P.set(modeL + modeW * 0.5f, topBarY, modeL + modeW, topBarY + modeH);

            // 2. Responsive 2-per-row Grid Cards (2x3 Portrait, 3x2 Landscape)
            hubContentTop = topBarY + modeH + (isLand ? 12f : 16f) * dp;
            float availH = Math.max(180f * dp, safeB - hubContentTop - pad);
            int cols = isLand ? 3 : 2;
            int rows = (hubCards.length + cols - 1) / cols;
            float gap = (isLand ? 12f : 14f) * dp;
            float gridW = Math.min(safeW - pad * 2f, isLand ? 760f * dp : 520f * dp);
            float gridL = safeL + (safeW - gridW) * 0.5f;
            float colW = (gridW - gap * (cols - 1)) / cols;
            float cardH = isLand
                    ? Math.max(122f * dp, Math.min(colW + 22f * dp, (availH - gap * (rows - 1)) / rows))
                    : Math.max(146f * dp, colW + 28f * dp);
            float startY = hubContentTop + 4f * dp;

            for (int i = 0; i < hubCards.length; i++) {
                int r = i / cols, col = i % cols;
                float l = gridL + col * (colW + gap);
                float t = startY + r * (cardH + gap);
                hubCards[i].set(l, t, l + colW, t + cardH);
                layoutGridCard(hubCards[i], hubPrevs[i]);
            }
            hubMaxScroll = Math.max(0f, hubCards[hubCards.length - 1].bottom + pad - safeB);
            hubScrollY = Math.max(0f, Math.min(hubMaxScroll, hubScrollY));

            // 3. Top In-Game Pill HUD
            float pillH = 50f * dp, pillW = Math.min(282f * dp, safeW - pad * 2f);
            float pillLeft = isLand ? (safeL + pad) : (safeL + (safeW - pillW) * 0.5f), iconPad = 6f * dp, iconSz = pillH - iconPad * 2f;
            hudPillRect.set(pillLeft, topBarY, pillLeft + pillW, topBarY + pillH);
            hudPauseIconRect.set(pillLeft + iconPad, topBarY + iconPad, pillLeft + iconPad + iconSz, topBarY + iconPad + iconSz);

            // 4. Active Game Board, Carrom Slider & XOX In-Game Horizontal Settings
            if (isLand) {
                float maxB = Math.max(180f * dp, Math.min(safeH - 24f * dp, safeW - pillW - 96f * dp));
                float bx = Math.min(safeR - maxB - 72f * dp, safeL + (safeW - maxB) * 0.5f + 36f * dp);
                if (bx < safeL + pad) bx = safeL + (safeW - maxB) * 0.5f;
                boardRect.set(bx, safeT + (safeH - maxB) * 0.5f, bx + maxB, safeT + (safeH + maxB) * 0.5f);
                float sL = Math.min(safeR - 54f * dp, boardRect.right + 16f * dp);
                carromSliderRect.set(sL, boardRect.top + boardRect.height() * 0.14f, sL + 42f * dp, boardRect.bottom - boardRect.height() * 0.14f);

                float xY = hudPillRect.bottom + 20f * dp, bS = 34f * dp;
                float sideW = Math.max(124f * dp, Math.min(pillW, boardRect.left - safeL - pad * 2f));
                float segW = (sideW - 8f * dp) * 0.5f;
                if (segW >= 92f * dp) {
                    // Horizontal row inside side column when landscape width permits
                    float bC = Math.min(bS, segW * 0.30f);
                    xoxInGameGridMinus.set(safeL + pad, xY, safeL + pad + bC, xY + bC);
                    xoxInGameGridPlus.set(safeL + pad + segW - bC, xY, safeL + pad + segW, xY + bC);
                    float wL = safeL + pad + segW + 8f * dp;
                    xoxInGameWinMinus.set(wL, xY, wL + bC, xY + bC);
                    xoxInGameWinPlus.set(wL + segW - bC, xY, wL + segW, xY + bC);
                } else {
                    float wFull = Math.min(164f * dp, sideW);
                    xoxInGameGridMinus.set(safeL + pad, xY, safeL + pad + bS, xY + bS);
                    xoxInGameGridPlus.set(safeL + pad + wFull - bS, xY, safeL + pad + wFull, xY + bS);
                    float xY2 = xY + bS + 14f * dp;
                    xoxInGameWinMinus.set(safeL + pad, xY2, safeL + pad + bS, xY2 + bS);
                    xoxInGameWinPlus.set(safeL + pad + wFull - bS, xY2, safeL + pad + wFull, xY2 + bS);
                }

                float oScoreW = Math.max(164f * dp, Math.min(pillW, boardRect.left - safeL - pad * 2f));
                othelloScoreRect.set(safeL + pad, hudPillRect.bottom + 18f * dp, safeL + pad + oScoreW, hudPillRect.bottom + 68f * dp);
            } else {
                float aTop = hudPillRect.bottom + 20f * dp, aBot = safeB - 96f * dp;
                float maxB = Math.max(200f * dp, Math.min(safeW - pad * 2f, aBot - aTop));
                float bx = safeL + (safeW - maxB) * 0.5f, by = aTop + (aBot - aTop - maxB) * 0.45f;
                boardRect.set(bx, by, bx + maxB, by + maxB);
                float sy = Math.min(safeB - 58f * dp, boardRect.bottom + 24f * dp);
                carromSliderRect.set(boardRect.left + boardRect.width() * 0.10f, sy, boardRect.right - boardRect.width() * 0.10f, sy + 44f * dp);

                float cY = Math.min(safeB - 56f * dp, boardRect.bottom + 26f * dp), bS = 36f * dp, gW = (boardRect.width() - 10f * dp) * 0.5f, rGrp = boardRect.right - gW;
                xoxInGameGridMinus.set(boardRect.left, cY, boardRect.left + bS, cY + bS);
                xoxInGameGridPlus.set(boardRect.left + gW - bS, cY, boardRect.left + gW, cY + bS);
                xoxInGameWinMinus.set(rGrp, cY, rGrp + bS, cY + bS);
                xoxInGameWinPlus.set(rGrp + gW - bS, cY, rGrp + gW, cY + bS);

                float oScoreY = Math.min(safeB - 58f * dp, boardRect.bottom + 20f * dp);
                float oScoreW = Math.min(boardRect.width(), 310f * dp);
                othelloScoreRect.set(boardRect.centerX() - oScoreW * 0.5f, oScoreY, boardRect.centerX() + oScoreW * 0.5f, oScoreY + 48f * dp);
            }

            chess.setBoardRect(boardRect);
            carrom.setLayout(boardRect, carromSliderRect, isLand);
            xox.setLayout(boardRect, xoxInGameGridMinus, xoxInGameGridPlus, xoxInGameWinMinus, xoxInGameWinPlus);
            othello.setLayout(boardRect, othelloScoreRect);
            checkers.setLayout(boardRect, othelloScoreRect);
            xiangqi.setLayout(boardRect, othelloScoreRect);

            // 5. Expanded Paused Pill (stretches smoothly from hudPillRect)
            float pW = Math.min(340f * dp, safeW - 32f * dp), pH = 224f * dp, pPad = 18f * dp, pPlaySz = 44f * dp;
            float pL = isLand ? Math.min(hudPillRect.left, Math.max(safeL + pad, safeR - pW - pad)) : (safeL + (safeW - pW) * 0.5f);
            pauseCardRect.set(pL, hudPillRect.top, pL + pW, hudPillRect.top + pH);
            pausePlayIconRect.set(pL + pPad, pauseCardRect.top + pPad, pL + pPad + pPlaySz, pauseCardRect.top + pPad + pPlaySz);
            float midY = pausePlayIconRect.bottom + 16f * dp, midH = 58f * dp, midGap = 12f * dp, midW = (pW - pPad * 2f - midGap * 2f) / 3f;
            pauseBtnSfx.set(pL + pPad, midY, pL + pPad + midW, midY + midH);
            pauseBtnMusic.set(pauseBtnSfx.right + midGap, midY, pauseBtnSfx.right + midGap + midW, midY + midH);
            pauseBtnHaptic.set(pauseBtnMusic.right + midGap, midY, pauseBtnMusic.right + midGap + midW, midY + midH);
            float botY = midY + midH + 16f * dp, botH = 56f * dp, exitW = 62f * dp;
            pauseBtnExit.set(pauseCardRect.right - pPad - exitW, botY, pauseCardRect.right - pPad, botY + botH);
            pauseBtnResume.set(pL + pPad, botY, pauseBtnExit.left - 12f * dp, botY + botH);

            // 6. Expanded Game Over Pill (stretches smoothly from hudPillRect)
            float oW = Math.min(330f * dp, safeW - 32f * dp), oH = 212f * dp;
            float oL = isLand ? Math.min(hudPillRect.left, Math.max(safeL + pad, safeR - oW - pad)) : (safeL + (safeW - oW) * 0.5f);
            overCardRect.set(oL, hudPillRect.top, oL + oW, hudPillRect.top + oH);
            overFaceIconRect.set(oL + pPad, overCardRect.top + pPad, oL + pPad + pPlaySz, overCardRect.top + pPad + pPlaySz);
            float oBtnH = 54f * dp, oBtnY = overCardRect.bottom - pPad - oBtnH, oBtnW = (oW - pPad * 2f - 12f * dp) * 0.5f;
            overBtnRetry.set(oL + pPad, oBtnY, oL + pPad + oBtnW, oBtnY + oBtnH);
            overBtnQuit.set(overBtnRetry.right + 12f * dp, oBtnY, overCardRect.right - pPad, oBtnY + oBtnH);
        }

        private void layoutGridCard(RectF card, RectF prev) {
            float cPad = 11f * dp;
            float titleBand = Math.max(34f * dp, Math.min(44f * dp, card.height() * 0.23f));
            float maxPrevW = Math.max(24f * dp, card.width() - cPad * 2f);
            float maxPrevH = Math.max(24f * dp, card.height() - cPad - titleBand);
            float pSz = Math.min(maxPrevW, maxPrevH);
            float pL = card.centerX() - pSz * 0.5f;
            float pT = card.top + cPad + (maxPrevH - pSz) * 0.5f;
            prev.set(pL, pT, pL + pSz, pT + pSz);
        }

        // ==================== TOUCH ROUTING ====================

        @Override
        public boolean performClick() {
            return super.performClick();
        }

        @Override
        public boolean onTouchEvent(@NonNull MotionEvent e) {
            float x = e.getX(), y = e.getY();
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_UP) performClick();

            if (isPaused) {
                if (act == MotionEvent.ACTION_DOWN) {
                    if (pauseBtnResume.contains(x, y) || pausePlayIconRect.contains(x, y) || !pauseCardRect.contains(x, y)) {
                        isPaused = false; vibrateLight(); audio.playPop();
                    } else if (pauseBtnSfx.contains(x, y)) {
                        sfxOn = !sfxOn; audio.sfxOn = sfxOn; prefs.edit().putBoolean(KEY_SFX, sfxOn).apply(); vibrateLight(); if (sfxOn) audio.playPop();
                    } else if (pauseBtnMusic.contains(x, y)) {
                        musicOn = !musicOn; syncMusicPlayback(); prefs.edit().putBoolean(KEY_MUSIC, musicOn).apply(); vibrateLight(); audio.playPop();
                    } else if (pauseBtnHaptic.contains(x, y)) {
                        hapticOn = !hapticOn; prefs.edit().putBoolean(KEY_HAPTIC, hapticOn).apply(); vibrateLight(); audio.playPop();
                    } else if (pauseBtnExit.contains(x, y)) {
                        vibrateLight(); audio.playPop(); returnToHub();
                    }
                }
                return true;
            }
            if (isGameOver) {
                if (act == MotionEvent.ACTION_DOWN) {
                    if (overBtnRetry.contains(x, y)) { vibrateLight(); audio.playPop(); restartCurrentGame(); }
                    else if (overBtnQuit.contains(x, y)) { vibrateLight(); audio.playPop(); returnToHub(); }
                }
                return true;
            }
            if (currentScreen == SCREEN_HUB) {
                handleHubMotion(act, x, y);
                return true;
            }
            if (act == MotionEvent.ACTION_DOWN && hudPillRect.contains(x, y)) {
                isPaused = true; pillExpandedMode = 1; vibrateLight(); audio.playPop();
                return true;
            }

            if (currentScreen == SCREEN_CHESS && act == MotionEvent.ACTION_DOWN) chess.handleTouch(x, y);
            else if (currentScreen == SCREEN_CARROM) carrom.handleTouch(act, x, y);
            else if (currentScreen == SCREEN_XOX && act == MotionEvent.ACTION_DOWN) xox.handleTouch(x, y);
            else if (currentScreen == SCREEN_OTHELLO && act == MotionEvent.ACTION_DOWN) othello.handleTouch(x, y);
            else if (currentScreen == SCREEN_CHECKERS && act == MotionEvent.ACTION_DOWN) checkers.handleTouch(x, y);
            else if (currentScreen == SCREEN_XIANGQI && act == MotionEvent.ACTION_DOWN) xiangqi.handleTouch(x, y);
            return true;
        }

        private void handleHubMotion(int act, float x, float y) {
            if (act == MotionEvent.ACTION_DOWN) {
                hubTouchDownY = y;
                hubLastTouchY = y;
                hubDragging = false;
                pressedHubCard = -1;
                if (isNear(hubMode1P, x, y, 4f * dp)) {
                    vsComputer = true; chess.setVsAI(true); carrom.setVsAI(true); xox.setVsComputer(true); othello.setVsComputer(true); checkers.setVsComputer(true); xiangqi.setVsComputer(true); vibrateLight(); audio.playPop();
                } else if (isNear(hubMode2P, x, y, 4f * dp)) {
                    vsComputer = false; chess.setVsAI(false); carrom.setVsAI(false); xox.setVsComputer(false); othello.setVsComputer(false); checkers.setVsComputer(false); xiangqi.setVsComputer(false); vibrateLight(); audio.playPop();
                } else if (y >= hubContentTop - 4f * dp) {
                    pressedHubCard = findHubCardAt(x, y + hubScrollY);
                    invalidate();
                }
            } else if (act == MotionEvent.ACTION_MOVE) {
                if (Math.abs(y - hubTouchDownY) > 8f * dp) {
                    if (pressedHubCard != -1) { pressedHubCard = -1; invalidate(); }
                    if (hubMaxScroll > 0f) {
                        hubDragging = true;
                        hubScrollY = Math.max(0f, Math.min(hubMaxScroll, hubScrollY - (y - hubLastTouchY)));
                        hubLastTouchY = y;
                        invalidate();
                    }
                }
            } else if (act == MotionEvent.ACTION_UP) {
                if (!hubDragging && pressedHubCard >= 0 && y >= hubContentTop - 4f * dp) {
                    int releasedIdx = findHubCardAt(x, y + hubScrollY);
                    if (releasedIdx == pressedHubCard) {
                        launchHubGame(releasedIdx);
                    }
                }
                pressedHubCard = -1;
                hubDragging = false;
                invalidate();
            } else if (act == MotionEvent.ACTION_CANCEL) {
                pressedHubCard = -1;
                hubDragging = false;
                invalidate();
            }
        }

        private int findHubCardAt(float x, float cy) {
            for (int i = 0; i < hubCards.length; i++) {
                if (hubCards[i].contains(x, cy)) return i;
            }
            return -1;
        }

        private void launchHubGame(int index) {
            vibrateLight();
            if (index == 0) { audio.playWoodMove(); startChess(); }
            else if (index == 1) { audio.playCarromClack(0.8f); startCarrom(); }
            else if (index == 2) { audio.playPop(); startXox(true); }
            else if (index == 3) { audio.playWoodMove(); startOthello(); }
            else if (index == 4) { audio.playWoodMove(); startCheckers(); }
            else if (index == 5) { audio.playWoodMove(); startXiangQi(); }
        }

        private void restartCurrentGame() {
            isGameOver = false; isPaused = false;
            if (currentScreen == SCREEN_CHESS) startChess();
            else if (currentScreen == SCREEN_CARROM) startCarrom();
            else if (currentScreen == SCREEN_XOX) startXox(false);
            else if (currentScreen == SCREEN_OTHELLO) startOthello();
            else if (currentScreen == SCREEN_CHECKERS) startCheckers();
            else if (currentScreen == SCREEN_XIANGQI) startXiangQi();
        }

        private static boolean isNear(RectF r, float x, float y, float p) {
            return x >= r.left - p && x <= r.right + p && y >= r.top - p && y <= r.bottom + p;
        }

        // ==================== GAME LAUNCHERS ====================

        private void startChess() {
            currentScreen = SCREEN_CHESS; isPaused = false; isGameOver = false; particles.clear();
            syncMusicPlayback();
            chess.setVsAI(vsComputer);
            chess.setBoardRect(boardRect);
            chess.start();
        }

        private void startCarrom() {
            currentScreen = SCREEN_CARROM; isPaused = false; isGameOver = false; particles.clear();
            syncMusicPlayback();
            carrom.setVsAI(vsComputer);
            carrom.setLayout(boardRect, carromSliderRect, (viewW - insetLeft - insetRight) > (viewH - insetTop - insetBottom));
            carrom.start();
        }

        private void startXox(boolean resetScores) {
            currentScreen = SCREEN_XOX; isPaused = false; isGameOver = false; particles.clear();
            syncMusicPlayback();
            xox.setVsComputer(vsComputer);
            xox.setLayout(boardRect, xoxInGameGridMinus, xoxInGameGridPlus, xoxInGameWinMinus, xoxInGameWinPlus);
            xox.start(resetScores);
        }

        private void startOthello() {
            currentScreen = SCREEN_OTHELLO; isPaused = false; isGameOver = false; particles.clear();
            syncMusicPlayback();
            othello.setVsComputer(vsComputer);
            othello.setLayout(boardRect, othelloScoreRect);
            othello.start();
        }

        private void startCheckers() {
            currentScreen = SCREEN_CHECKERS; isPaused = false; isGameOver = false; particles.clear();
            syncMusicPlayback();
            checkers.setVsComputer(vsComputer);
            checkers.setLayout(boardRect, othelloScoreRect);
            checkers.start();
        }

        private void startXiangQi() {
            currentScreen = SCREEN_XIANGQI; isPaused = false; isGameOver = false; particles.clear();
            syncMusicPlayback();
            xiangqi.setVsComputer(vsComputer);
            xiangqi.setLayout(boardRect, othelloScoreRect);
            xiangqi.start();
        }

        private void spawnParticles(float x, float y, int col) {
            for (int i = 0; i < 14; i++) {
                float a = rng.nextFloat() * 6.283f, sp = (40f + rng.nextFloat() * 140f) * dp;
                particles.add(new SparkParticle(x, y, (float) Math.cos(a) * sp, (float) Math.sin(a) * sp,
                        (2.5f + rng.nextFloat() * 3.5f) * dp, 0.32f + rng.nextFloat() * 0.28f, col));
            }
        }

        // ==================== MASTER FRAME LOOP ====================

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            long now = System.nanoTime();
            if (lastFrameNanos == 0L) lastFrameNanos = now;
            float dt = Math.min(0.033f, (now - lastFrameNanos) / 1_000_000_000f);
            lastFrameNanos = now;

            if (!isPaused && !isGameOver) {
                if (currentScreen == SCREEN_CHESS) chess.update(dt);
                else if (currentScreen == SCREEN_CARROM) carrom.update(dt);
                else if (currentScreen == SCREEN_XOX) xox.update(dt);
                else if (currentScreen == SCREEN_OTHELLO) othello.update(dt);
                else if (currentScreen == SCREEN_CHECKERS) checkers.update(dt);
                else if (currentScreen == SCREEN_XIANGQI) xiangqi.update(dt);
            }
            for (int i = particles.size() - 1; i >= 0; i--) {
                SparkParticle sp = particles.get(i);
                sp.x += sp.vx * dt; sp.y += sp.vy * dt; sp.vx *= 0.94f; sp.vy *= 0.94f; sp.life -= dt;
                if (sp.life <= 0f) particles.remove(i);
            }

            canvas.drawColor(colBg);
            if (currentScreen == SCREEN_HUB) {
                drawHub(canvas);
            } else {
                if (isPaused) pillExpandedMode = 1; else if (isGameOver) pillExpandedMode = 2;
                float target = (isPaused || isGameOver) ? 1f : 0f;
                pillMorphRaw = pillMorphRaw < target ? Math.min(target, pillMorphRaw + dt * 5.2f) : Math.max(target, pillMorphRaw - dt * 6.0f);

                if (currentScreen == SCREEN_CHESS) chess.draw(canvas, viewW, viewH);
                else if (currentScreen == SCREEN_CARROM) carrom.draw(canvas);
                else if (currentScreen == SCREEN_XOX) xox.draw(canvas);
                else if (currentScreen == SCREEN_OTHELLO) othello.draw(canvas);
                else if (currentScreen == SCREEN_CHECKERS) checkers.draw(canvas);
                else if (currentScreen == SCREEN_XIANGQI) xiangqi.draw(canvas);

                drawParticles(canvas);
                if (chess.isPromotionPending() && currentScreen == SCREEN_CHESS && !isPaused && !isGameOver) chess.drawPromotionModal(canvas, viewW, viewH);
                drawUnifiedPillOverlay(canvas);
            }
            if (loopRunning) postInvalidateOnAnimation();
        }

        // ==================== RENDERING: HUB ====================

        private void drawHub(Canvas c) {
            float pad = 16f * dp;

            // Header Title (Clean left alignment, auto-sized to never overlap Computer / 2 Player pill)
            String title = "Board Games";
            float tL = insetLeft + pad;
            float avW = Math.max(60f * dp, hubMode1P.left - tL - 12f * dp);
            float tSz = 23f * dp;
            textPaint.setTextSize(tSz);
            float mW = textPaint.measureText(title);
            if (mW > avW) { tSz = Math.max(14f * dp, tSz * (avW / mW)); textPaint.setTextSize(tSz); }
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setColor(colTextPrimary);
            c.drawText(title, tL, hubMode1P.centerY() + tSz * 0.35f, textPaint);

            // Mode Toggle Pill: [ Computer | 2 Player ]
            tmpRect.set(hubMode1P.left, hubMode1P.top, hubMode2P.right, hubMode2P.bottom);
            paint.setColor(colCard);
            c.drawRoundRect(tmpRect, tmpRect.height() * 0.5f, tmpRect.height() * 0.5f, paint);
            strokePaint.setColor(colCardBorder);
            strokePaint.setStrokeWidth(1.2f * dp);
            c.drawRoundRect(tmpRect, tmpRect.height() * 0.5f, tmpRect.height() * 0.5f, strokePaint);

            RectF act = vsComputer ? hubMode1P : hubMode2P;
            paint.setColor(colPillTile);
            tmpRect.set(act.left + 3.5f * dp, act.top + 3.5f * dp, act.right - 3.5f * dp, act.bottom - 3.5f * dp);
            c.drawRoundRect(tmpRect, tmpRect.height() * 0.5f, tmpRect.height() * 0.5f, paint);

            textPaint.setTextAlign(Paint.Align.CENTER);
            drawFittedText(c, "Computer", hubMode1P.centerX(), hubMode1P.centerY(), hubMode1P.width() - 12f * dp, 12.5f * dp, vsComputer ? COL_NAVY_ICON : colTextSecondary);
            drawFittedText(c, "2 Player", hubMode2P.centerX(), hubMode2P.centerY(), hubMode2P.width() - 12f * dp, 12.5f * dp, !vsComputer ? COL_NAVY_ICON : colTextSecondary);

            // Clipped Scrollable 2-Column Hub Grid
            c.save();
            c.clipRect(0f, hubContentTop - 4f * dp, viewW, viewH);
            c.translate(0f, -hubScrollY);

            for (int i = 0; i < hubCards.length; i++) {
                drawHubGridCard(c, hubCards[i], hubPrevs[i], HUB_TITLES[i], i, pressedHubCard == i);
            }

            c.restore();
        }

        private void drawHubGridCard(Canvas c, RectF card, RectF prev, String title, int type, boolean pressed) {
            c.save();
            if (pressed) c.scale(0.97f, 0.97f, card.centerX(), card.centerY());

            int fillCol = pressed
                    ? (themeMode == 0 ? 0xFFE4ECF8 : (themeMode == 1 ? 0xFF2D3240 : 0xFF1A1D26))
                    : colCard;
            paint.setColor(fillCol);
            c.drawRoundRect(card, 22f * dp, 22f * dp, paint);
            strokePaint.setColor(colCardBorder);
            strokePaint.setStrokeWidth(1.4f * dp);
            c.drawRoundRect(card, 22f * dp, 22f * dp, strokePaint);

            if (type == 0) ChessGameEngine.drawMiniPreview(c, prev, dp);
            else if (type == 1) CarromGameEngine.drawMiniPreview(c, prev, dp);
            else if (type == 2) XoxGameEngine.drawMiniPreview(c, prev, dp, colXoxCell, colCardBorder, colXoxMiniGrid);
            else if (type == 3) OthelloGameEngine.drawMiniPreview(c, prev, dp);
            else if (type == 4) CheckersGameEngine.drawMiniPreview(c, prev, dp);
            else XiangQiGameEngine.drawMiniPreview(c, prev, dp);

            // Centered game name neatly below the rounded board preview
            float labelY = (prev.bottom + card.bottom) * 0.5f;
            float baseSz = Math.min(16.5f * dp, Math.max(13f * dp, card.width() * 0.105f));
            drawFittedText(c, title, card.centerX(), labelY, card.width() - 18f * dp, baseSz, colTextPrimary);

            c.restore();
        }

        private void drawPlayVector(Canvas c, float cx, float cy, float size, int tintColor) {
            if (playArrowDrawable != null) {
                DrawableCompat.setTint(playArrowDrawable, tintColor);
                int half = Math.round(size * 0.5f);
                playArrowDrawable.setBounds(Math.round(cx) - half, Math.round(cy) - half, Math.round(cx) + half, Math.round(cy) + half);
                playArrowDrawable.draw(c);
            } else {
                paint.setColor(tintColor);
                float h = size * 0.36f, w = size * 0.32f;
                path.reset();
                path.moveTo(cx - w * 0.7f, cy - h);
                path.lineTo(cx + w * 1.1f, cy);
                path.lineTo(cx - w * 0.7f, cy + h);
                path.close();
                c.drawPath(path, paint);
            }
        }

        private void drawFittedText(Canvas c, String text, float cx, float cy, float maxW, float baseSz, int color) {
            float sz = baseSz;
            textPaint.setTextSize(sz);
            float w = textPaint.measureText(text);
            if (w > maxW && maxW > 1f) {
                sz = Math.max(9.5f * dp, sz * (maxW / w));
                textPaint.setTextSize(sz);
            }
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(color);
            c.drawText(text, cx, cy + sz * 0.35f, textPaint);
        }

        private void drawParticles(Canvas c) {
            for (SparkParticle sp : particles) {
                int a = Math.max(0, Math.min(255, (int) ((sp.life / sp.maxLife) * 255)));
                paint.setColor((a << 24) | (sp.color & 0x00FFFFFF));
                c.drawCircle(sp.x, sp.y, sp.size * (sp.life / sp.maxLife), paint);
            }
        }

        // ==================== UNIFIED MORPHING PILL OVERLAY ====================

        private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

        private static int withAlpha(int col, float f) {
            return (Math.max(0, Math.min(255, Math.round(((col >>> 24) & 0xFF) * f))) << 24) | (col & 0x00FFFFFF);
        }

        private void drawUnifiedPillOverlay(Canvas c) {
            float u = 1f - pillMorphRaw;
            float t = (isPaused || isGameOver) ? (1f - u * u * u) : (pillMorphRaw * pillMorphRaw * (3f - 2f * pillMorphRaw));
            if (t > 0.002f) {
                paint.setColor(withAlpha(colDimScrim, t));
                c.drawRect(0f, 0f, viewW, viewH, paint);
            }

            boolean isOver = pillExpandedMode == 2;
            RectF tCard = isOver ? overCardRect : pauseCardRect;
            RectF tIcon = isOver ? overFaceIconRect : pausePlayIconRect;
            currentPillRect.set(lerp(hudPillRect.left, tCard.left, t), lerp(hudPillRect.top, tCard.top, t),
                    lerp(hudPillRect.right, tCard.right, t), lerp(hudPillRect.bottom, tCard.bottom, t));
            currentIconRect.set(lerp(hudPauseIconRect.left, tIcon.left, t), lerp(hudPauseIconRect.top, tIcon.top, t),
                    lerp(hudPauseIconRect.right, tIcon.right, t), lerp(hudPauseIconRect.bottom, tIcon.bottom, t));
            float pillRad = lerp(hudPillRect.height() * 0.5f, 28f * dp, t);

            paint.setColor(colCard);
            c.drawRoundRect(currentPillRect, pillRad, pillRad, paint);
            if (themeMode != 1 || t > 0.01f) {
                strokePaint.setColor(withAlpha(colCardBorder, themeMode != 1 ? 1f : t * 0.85f));
                strokePaint.setStrokeWidth(1.2f * dp);
                c.drawRoundRect(currentPillRect, pillRad, pillRad, strokePaint);
            }

            c.save();
            path.reset();
            path.addRoundRect(currentPillRect, pillRad, pillRad, Path.Direction.CW);
            c.clipPath(path);

            float tileRad = lerp(currentIconRect.height() * 0.45f, 15f * dp, t);
            paint.setColor(colPillTile);
            c.drawRoundRect(currentIconRect, tileRad, tileRad, paint);

            float cA = Math.max(0f, Math.min(1f, 1f - t * 2.4f));
            float eA = Math.max(0f, Math.min(1f, (t - 0.28f) / 0.72f));
            if (cA > 0.01f) {
                float ix = currentIconRect.centerX(), iy = currentIconRect.centerY(), bw = 3.2f * dp, bh = 12f * dp, bg = 4.5f * dp;
                paint.setColor(withAlpha(COL_NAVY_ICON, cA));
                tmpRect.set(ix - bg * 0.5f - bw, iy - bh * 0.5f, ix - bg * 0.5f, iy + bh * 0.5f);
                c.drawRoundRect(tmpRect, 1.6f * dp, 1.6f * dp, paint);
                tmpRect.set(ix + bg * 0.5f, iy - bh * 0.5f, ix + bg * 0.5f + bw, iy + bh * 0.5f);
                c.drawRoundRect(tmpRect, 1.6f * dp, 1.6f * dp, paint);

                float statusCx = (currentIconRect.right + currentPillRect.right - 8f * dp) * 0.5f;
                float statusW = Math.max(60f * dp, currentPillRect.right - currentIconRect.right - 16f * dp);
                drawFittedText(c, buildHudStatusText(), statusCx, iy, statusW, 15f * dp, withAlpha(colTextPrimary, cA));
            }
            if (eA > 0.01f) {
                if (isOver) drawExpandedGameOver(c, eA);
                else drawExpandedPause(c, eA);
            }
            c.restore();
        }

        private String buildHudStatusText() {
            if (currentScreen == SCREEN_CHESS) return chess.getHudStatusText().replace("AI", "Computer");
            if (currentScreen == SCREEN_CARROM) return carrom.getHudStatusText().replace("AI", "Computer");
            if (currentScreen == SCREEN_OTHELLO) return othello.getHudStatusText();
            if (currentScreen == SCREEN_CHECKERS) return checkers.getHudStatusText();
            if (currentScreen == SCREEN_XIANGQI) return xiangqi.getHudStatusText();
            return xox.getHudStatusText();
        }

        private void drawExpandedPause(Canvas c, float a) {
            float px = currentIconRect.centerX(), py = currentIconRect.centerY();
            drawPlayVector(c, px, py, 20f * dp, withAlpha(COL_NAVY_ICON, a));
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setColor(withAlpha(colTextPrimary, a));
            textPaint.setTextSize(24f * dp);
            c.drawText("Paused", currentIconRect.right + 16f * dp, py + 8.5f * dp, textPaint);

            c.save();
            c.translate(0f, (1f - a) * -10f * dp);
            drawPauseToggleBtn(c, pauseBtnSfx, sfxOn, 0, a);
            drawPauseToggleBtn(c, pauseBtnMusic, musicOn, 1, a);
            drawPauseToggleBtn(c, pauseBtnHaptic, hapticOn, 2, a);

            paint.setColor(withAlpha(COL_BTN_GREEN, a));
            c.drawRoundRect(pauseBtnResume, pauseBtnResume.height() * 0.5f, pauseBtnResume.height() * 0.5f, paint);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(withAlpha(Color.WHITE, a));
            textPaint.setTextSize(17.5f * dp);
            c.drawText("Resume Game", pauseBtnResume.centerX(), pauseBtnResume.centerY() + 6f * dp, textPaint);

            paint.setColor(withAlpha(COL_BTN_RED, a));
            c.drawRoundRect(pauseBtnExit, 18f * dp, 18f * dp, paint);
            drawExitDoorIcon(c, pauseBtnExit.centerX(), pauseBtnExit.centerY(), 11f * dp, a);
            c.restore();
        }

        private void drawPauseToggleBtn(Canvas c, RectF r, boolean active, int type, float a) {
            paint.setColor(withAlpha(active ? colPillTile : colPillOff, a));
            c.drawRoundRect(r, 18f * dp, 18f * dp, paint);
            int col = withAlpha(active ? COL_NAVY_ICON : colIconOff, a);
            float cx = r.centerX(), cy = r.centerY();
            paint.setColor(col);
            strokePaint.setColor(col);
            strokePaint.setStrokeWidth(2.4f * dp);
            if (type == 0) {
                path.reset();
                path.moveTo(cx - 10f * dp, cy - 4f * dp); path.lineTo(cx - 5f * dp, cy - 4f * dp); path.lineTo(cx + dp, cy - 9.5f * dp);
                path.lineTo(cx + dp, cy + 9.5f * dp); path.lineTo(cx - 5f * dp, cy + 4f * dp); path.lineTo(cx - 10f * dp, cy + 4f * dp);
                path.close();
                c.drawPath(path, paint);
                if (active) {
                    tmpRect.set(cx - dp, cy - 6f * dp, cx + 8f * dp, cy + 6f * dp); c.drawArc(tmpRect, -50, 100, false, strokePaint);
                    tmpRect.set(cx + dp, cy - 9.5f * dp, cx + 13f * dp, cy + 9.5f * dp); c.drawArc(tmpRect, -50, 100, false, strokePaint);
                } else {
                    c.drawLine(cx + 5f * dp, cy - 4f * dp, cx + 11f * dp, cy + 4f * dp, strokePaint);
                    c.drawLine(cx + 11f * dp, cy - 4f * dp, cx + 5f * dp, cy + 4f * dp, strokePaint);
                }
            } else if (type == 1) {
                c.drawCircle(cx - 5.5f * dp, cy + 7f * dp, 3.8f * dp, paint);
                c.drawCircle(cx + 6.5f * dp, cy + 5f * dp, 3.8f * dp, paint);
                c.drawLine(cx - 2.2f * dp, cy + 6f * dp, cx - 2.2f * dp, cy - 8f * dp, strokePaint);
                c.drawLine(cx + 9.8f * dp, cy + 4f * dp, cx + 9.8f * dp, cy - 10f * dp, strokePaint);
                c.drawLine(cx - 2.2f * dp, cy - 8f * dp, cx + 9.8f * dp, cy - 10f * dp, strokePaint);
                if (!active) c.drawLine(cx - 11f * dp, cy - 9f * dp, cx + 12f * dp, cy + 10f * dp, strokePaint);
            } else {
                tmpRect.set(cx - 5.5f * dp, cy - 10f * dp, cx + 5.5f * dp, cy + 10f * dp);
                c.drawRoundRect(tmpRect, 3.2f * dp, 3.2f * dp, strokePaint);
                if (active) {
                    c.drawLine(cx - 10f * dp, cy - 6f * dp, cx - 10f * dp, cy + 6f * dp, strokePaint);
                    c.drawLine(cx - 14f * dp, cy - 3.5f * dp, cx - 14f * dp, cy + 3.5f * dp, strokePaint);
                    c.drawLine(cx + 10f * dp, cy - 6f * dp, cx + 10f * dp, cy + 6f * dp, strokePaint);
                    c.drawLine(cx + 14f * dp, cy - 3.5f * dp, cx + 14f * dp, cy + 3.5f * dp, strokePaint);
                } else {
                    c.drawLine(cx - 11f * dp, cy - 9f * dp, cx + 11f * dp, cy + 9f * dp, strokePaint);
                }
            }
        }

        private void drawExitDoorIcon(Canvas c, float cx, float cy, float s, float a) {
            strokePaint.setColor(withAlpha(Color.WHITE, a));
            strokePaint.setStrokeWidth(2.6f * dp);
            path.reset();
            path.moveTo(cx + s * 0.1f, cy - s); path.lineTo(cx - s * 0.9f, cy - s);
            path.lineTo(cx - s * 0.9f, cy + s); path.lineTo(cx + s * 0.1f, cy + s);
            c.drawPath(path, strokePaint);
            c.drawLine(cx - s * 0.25f, cy, cx + s * 0.95f, cy, strokePaint);
            c.drawLine(cx + s * 0.45f, cy - s * 0.48f, cx + s * 0.95f, cy, strokePaint);
            c.drawLine(cx + s * 0.45f, cy + s * 0.48f, cx + s * 0.95f, cy, strokePaint);
        }

        private void drawExpandedGameOver(Canvas c, float a) {
            float fx = currentIconRect.centerX(), fy = currentIconRect.centerY();
            strokePaint.setColor(withAlpha(COL_NAVY_ICON, a));
            strokePaint.setStrokeWidth(2.2f * dp);
            if (gameOverVictory) {
                c.drawLine(fx - 10f * dp, fy - 2f * dp, fx - 6f * dp, fy - 7f * dp, strokePaint);
                c.drawLine(fx - 6f * dp, fy - 7f * dp, fx - 2f * dp, fy - 2f * dp, strokePaint);
                c.drawLine(fx + 2f * dp, fy - 2f * dp, fx + 6f * dp, fy - 7f * dp, strokePaint);
                c.drawLine(fx + 6f * dp, fy - 7f * dp, fx + 10f * dp, fy - 2f * dp, strokePaint);
                tmpRect.set(fx - 7f * dp, fy - dp, fx + 7f * dp, fy + 9f * dp);
                c.drawArc(tmpRect, 15, 150, false, strokePaint);
            } else {
                c.drawLine(fx - 10f * dp, fy - 8f * dp, fx - 4f * dp, fy - 4f * dp, strokePaint);
                c.drawLine(fx - 10f * dp, fy, fx - 4f * dp, fy - 4f * dp, strokePaint);
                c.drawLine(fx + 10f * dp, fy - 8f * dp, fx + 4f * dp, fy - 4f * dp, strokePaint);
                c.drawLine(fx + 10f * dp, fy, fx + 4f * dp, fy - 4f * dp, strokePaint);
                path.reset();
                path.moveTo(fx - 9f * dp, fy + 7f * dp);
                path.quadTo(fx - 4.5f * dp, fy + 3f * dp, fx, fy + 7f * dp);
                path.quadTo(fx + 4.5f * dp, fy + 11f * dp, fx + 9f * dp, fy + 7f * dp);
                c.drawPath(path, strokePaint);
            }

            float titleMaxW = Math.max(80f * dp, overCardRect.right - 16f * dp - (currentIconRect.right + 14f * dp));
            float titleSz = 23f * dp;
            textPaint.setTextSize(titleSz);
            float tw = textPaint.measureText(gameOverTitle);
            if (tw > titleMaxW) { titleSz = Math.max(15f * dp, titleSz * (titleMaxW / tw)); textPaint.setTextSize(titleSz); }
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setColor(withAlpha(colTextPrimary, a));
            c.drawText(gameOverTitle, currentIconRect.right + 14f * dp, fy + titleSz * 0.35f, textPaint);

            c.save();
            c.translate(0f, (1f - a) * -10f * dp);
            drawFittedText(c, gameOverScoreText, overCardRect.centerX(), (overFaceIconRect.bottom + overBtnRetry.top) * 0.5f, overCardRect.width() - 32f * dp, 18.5f * dp, withAlpha(colTextPrimary, a));

            paint.setColor(withAlpha(COL_BTN_BLUE, a));
            c.drawRoundRect(overBtnRetry, overBtnRetry.height() * 0.5f, overBtnRetry.height() * 0.5f, paint);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(withAlpha(Color.WHITE, a));
            textPaint.setTextSize(16.5f * dp);
            c.drawText("Retry", overBtnRetry.centerX(), overBtnRetry.centerY() + 5.5f * dp, textPaint);

            paint.setColor(withAlpha(colDarkPill, a));
            c.drawRoundRect(overBtnQuit, overBtnQuit.height() * 0.5f, overBtnQuit.height() * 0.5f, paint);
            textPaint.setColor(withAlpha(colDarkPillText, a));
            c.drawText("Quit", overBtnQuit.centerX(), overBtnQuit.centerY() + 5.5f * dp, textPaint);
            c.restore();
        }
    }
}