package com.abhinav.ownapp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.util.Locale;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressWarnings("all")
@SuppressLint("ViewConstructor")
public class Thrive2ndActivity extends View implements Choreographer.FrameCallback {

    public interface GameListener {
        void onScoreUpdated(int score);
        void onGameOver(int finalScore, int killsDone, int[] weaponUsage, int[] powerUpUsage, Bitmap deathSnapshot, String deathCause);
        void onGameStarted();
    }
    private static final long MP_RESPAWN_DELAY_MS = 5000L;
    private MultiplayerListener mpListener;
    private ThriveP2PManager p2pManager;
    private boolean isMultiplayer = false, isMpHost = false, mpMatchEnded = false;
    private int myMpSlotId = 0;
    private String myPlayerName = "Player";
    private long mpWorldSeed = 0L, mpMatchDurationMs = 120_000L, mpMatchEndAtMs = 0L;
    private long mpLastNetSendMs = 0L, mpRespawnUntilMs = 0L, mpSpawnProtectUntilMs = 0L;
    private boolean mpLocalDead = false;
    private final RemotePlayer[] mpPlayers = { new RemotePlayer(0), new RemotePlayer(1), new RemotePlayer(2), new RemotePlayer(3) };
    private final AtomicReference<String> mpLatestStatePacket = new AtomicReference<>(null);
    private final AtomicReference<String>[] mpLatestClientInputs = new AtomicReference[]{
            new AtomicReference<>(null), new AtomicReference<>(null), new AtomicReference<>(null), new AtomicReference<>(null)
    };
    private final ConcurrentLinkedQueue<String> mpEventQueue = new ConcurrentLinkedQueue<>();
    private String lastHudKey = "";
    private int nextEnemyNetId = 1;

    public interface MultiplayerListener {
        void onMultiplayerHudUpdated(String topSummary, String subSummary, int remainingSec);
        void onMultiplayerMatchEnded(String[] names, int[] scores, int[] kills, int[] deaths, boolean[] active, int mySlot);
        void onMultiplayerDisconnected(String reason);
    }

    private static class RemotePlayer {
        final int slotId;
        boolean connected = false, female = false, dead = false;
        String name = "Player";
        float x = 0f, y = 0f, targetX = 0f, targetY = 0f, prevX = 0f, prevY = 0f, velX = 0f, velY = 0f;
        float angle = 0f, walkPhase = 0f, recoilOffset = 0f, slashPhase = 0f;
        float hp = 100f, shield = 100f;
        int weapon = WEAPON_EAGLE, score = 0, kills = 0, deaths = 0, killStreak = 0;
        long lastKillTime = 0L, lastDamageTime = 0L, respawnUntilMs = 0L, spawnProtectUntilMs = 0L;
        final ThriveCharacterRenderer.HairPhysicsChain hairChain = new ThriveCharacterRenderer.HairPhysicsChain();
        RemotePlayer(int id) { this.slotId = id; }
        void reset() {
            connected = false; dead = false; hp = 100f; shield = 100f;
            score = 0; kills = 0; deaths = 0; killStreak = 0; lastKillTime = 0L; lastDamageTime = 0L;
            respawnUntilMs = 0L; spawnProtectUntilMs = 0L;
            velX = 0f; velY = 0f; recoilOffset = 0f; slashPhase = 0f;
        }
    }


    public static final int WEAPON_KNIFE = -1, WEAPON_EAGLE = 0, WEAPON_MACHINE_GUN = 1, WEAPON_SHOTGUN = 2;
    public static final int WEAPON_ROCKET = 3, WEAPON_FLAMETHROWER = 4, WEAPON_SNIPER = 5, WEAPON_LASER = 6, WEAPON_ELECTRIC = 7, WEAPON_BOMB = 8;

    public static final int ENEMY_KNIFE_RUSHER = 0, ENEMY_EAGLE_SCOUT = 1, ENEMY_SHOTGUNNER = 2, ENEMY_MACHINE_GUNNER = 3, ENEMY_ROCKET_HEAVY = 4;
    public static final int ENEMY_PYRO = 5, ENEMY_SNIPER = 6, ENEMY_LASER = 7, ENEMY_ELECTRIC = 8, ENEMY_BOMBER = 9, ENEMY_DWELLER = 10;

    private static final String[] ENEMY_DEATH_TITLES = {
            "Killed by Assassin", "Killed by Eagle Scout", "Killed by Shotgunner", "Killed by Heavy Gunner", "Killed by Rocket Heavy",
            "Killed by Pyro Trooper", "Killed by Sniper Elite", "Killed by Laser Trooper", "Killed by Tesla Trooper", "Killed by Bomber",
            "Killed by The Dweller"
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scopePaint = new Paint(Paint.ANTI_ALIAS_FLAG), textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG), ambientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tempPath = new Path();
    private final RectF tempRect = new RectF();
    private final DashPathEffect scopeDash;
    private final ThriveNatureRenderer natureRenderer;
    private final ThriveSpaceRenderer spaceRenderer;
    private final ThriveCharacterRenderer characterRenderer;
    private boolean isPlayerFemale = false;
    private final ThriveCharacterRenderer.HairPhysicsChain playerHairChain = new ThriveCharacterRenderer.HairPhysicsChain();

    private final int themeState; // Main app UI theme (fixed)
    private int playgroundTheme;  // Switchable playground theme: 0 = Light, 1 = Dark, 2 = AMOLED
    private boolean isSunnyDay, isMoonlightMode, isSpaceMode;
    private int groundColor, gridColor, hudPillBgColor, hudBoxBgColor, hudIconColor, hudTitleColor, hudSubTextColor;

    private float screenW, screenH;
    private final float dp;
    private int safeInsetLeft = 0, safeInsetRight = 0;

    private float worldRadius = 1400f, camX = 0f, camY = 0f, camZoom = 1.0f, screenShake = 0f, starPhase = 0f, assassinCloseShieldRadius;
    private float playerX = 0f, playerY = 0f, playerVX = 0f, playerVY = 0f, playerAngle = 0f;
    private float prevPlayerX = 0f, prevPlayerY = 0f, playerVelX = 0f, playerVelY = 0f;
    private float playerRadius = 24f, playerHP = 100f, maxHP = 100f, playerShield = 100f, maxShield = 100f;
    private float playerSpeed = 4.7f, playerWalkPhase = 0f, playerRecoilOffset = 0f, playerSlashPhase = 0f;
    private long lastDamageTime = 0, lastShotTime = 0;
    private Enemy autoAimSniperTarget = null;

    private int currentWeapon = WEAPON_EAGLE, lastFirearmWeapon = WEAPON_EAGLE, lastFirearmAmmo = -1, currentAmmo = -1;
    private int killStreak = 0, killsThisGame = 0, deathsThisGame = 0;
    private final int[] weaponShotsUsed = new int[ThriveWeaponPack.TOTAL_PLAYER_WEAPONS];
    private final int[] powerUpsUsed = new int[ThrivePowerUpPack.TOTAL_POWERUPS];
    private GroundPowerUp groundPowerUp = null;
    private int activePowerUpType = -1, shadowKillsRemaining = 0;
    private long nextPowerUpSpawnTime = 0L, activePowerUpEndTime = 0L, pauseStartedAt = 0L;
    private Enemy autoAimPowerUpTarget = null;
    private final List<ShadowSoldier> shadowSoldiers = new ArrayList<>();
    private long lastKillTime = 0, streakBannerUntil = 0;
    private String streakBannerText = "", lastDeathCause = "Killed in Action";
    private long nextDwellerSpawnTime = 0L, dwellerWarningUntil = 0L;
    private String dwellerWarningText = "";

    private static final int[] ALL_PLAYER_WEAPONS = {
            WEAPON_KNIFE, WEAPON_EAGLE, WEAPON_MACHINE_GUN, WEAPON_SHOTGUN,
            WEAPON_ROCKET, WEAPON_FLAMETHROWER, WEAPON_SNIPER, WEAPON_LASER,
            WEAPON_ELECTRIC, ThriveWeaponPack.WEAPON_MINIGUN, ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER,
            ThriveWeaponPack.WEAPON_CROSSBOW, ThriveWeaponPack.WEAPON_RAILGUN, ThriveWeaponPack.WEAPON_CRYO_CANNON,
            ThriveWeaponPack.WEAPON_PLASMA_RIFLE, ThriveWeaponPack.WEAPON_ACID_SPRAYER,
            ThriveWeaponPack.WEAPON_SAWBLADE, ThriveWeaponPack.WEAPON_GRAVITY_GUN, ThriveWeaponPack.WEAPON_DUAL_SMG,
            ThriveRealWeaponPack.WEAPON_AK47, ThriveRealWeaponPack.WEAPON_M4A1, ThriveRealWeaponPack.WEAPON_P90,
            ThriveRealWeaponPack.WEAPON_BARRETT, ThriveRealWeaponPack.WEAPON_AA12, ThriveRealWeaponPack.WEAPON_TOMMY,
            ThriveRealWeaponPack.WEAPON_REVOLVER, ThriveRealWeaponPack.WEAPON_VECTOR, ThriveRealWeaponPack.WEAPON_JAVELIN,
            ThriveRealWeaponPack.WEAPON_KATANA,
            ThriveLegendWeaponPack.WEAPON_URUMI, ThriveLegendWeaponPack.WEAPON_HAMMER, ThriveLegendWeaponPack.WEAPON_AXE,
            ThriveLegendWeaponPack.WEAPON_SCYTHE, ThriveLegendWeaponPack.WEAPON_M1_GARAND, ThriveLegendWeaponPack.WEAPON_MP5SD,
            ThriveLegendWeaponPack.WEAPON_M249_SAW, ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL, ThriveLegendWeaponPack.WEAPON_STEYR_AUG,
            ThriveLegendWeaponPack.WEAPON_M202_FLASH
    };
    private int revolverShotCounter = 0, garandShotCounter = 0, sawShotCounter = 0, scytheKillCounter = 0, hammerKillCounter = 0;
    private boolean hammerThrowCharged = false;
    private FlyingHammer flyingHammer = null;
    private final List<GroundCrater> groundCraters = new ArrayList<>();
    private final List<MudClod> mudClods = new ArrayList<>();
    private final RectF rightWeaponCardRect = new RectF(), rightKnifeBtnRect = new RectF();
    private final RectF rightMedkitBtnRect = new RectF(), rightShieldBtnRect = new RectF();
    private int storedHealthKits = 3, storedShields = 3;
    private float playerSyringePhase = 0f;
    private boolean syringeInjectBurstDone = false;
    private final List<HealPlus> healPlusEffects = new ArrayList<>();
    private final RectF weaponPickerPanelRect = new RectF();
    private final RectF[] weaponPickerSlotRects = new RectF[ALL_PLAYER_WEAPONS.length];
    private boolean weaponPickerOpen = false, weaponPillLongPressed = false;
    private int weaponPillPointerId = -1;
    private final Runnable weaponPickerLongPressRunnable = () -> {
        if (!this.gameOver && !this.paused && weaponPillPointerId != -1) {
            weaponPillLongPressed = true;
            weaponPickerOpen = true;
            aimPointerId = -1;
            isShooting = false;
            triggerVibration(35);
            playBeep(ToneGenerator.TONE_PROP_ACK, 40);
            invalidate();
        }
    };
    private int movePointerId = -1, aimPointerId = -1;
    private float moveOriginX, moveOriginY, moveCurX, moveCurY, moveDX = 0f, moveDY = 0f, aimOriginX, aimOriginY, aimCurX, aimCurY;
    private boolean isShooting = false, isCapturingSnapshot = false;

    private boolean playing = false, paused = false, gameOver = false, vibrationEnabled = true, musicEnabled = true, enemySoundEnabled = false;
    private int currentDifficulty = 1, score = 0, waveCounter = 0;
    private long touchCooldown = 0, lastEnemySpawnTime = 0, lastCrateSpawnTime = 0;
    private Bitmap lastDeathSnapshot = null;

    private final List<Obstacle> obstacles = new ArrayList<>();
    private final List<MeadowGlade> meadowGlades = new ArrayList<>();
    private final List<GrassPatch> grassPatches = new ArrayList<>();
    private final List<Star> stars = new ArrayList<>();
    private final List<Bullet> bullets = new ArrayList<>();
    private final List<Bullet> pendingBullets = new ArrayList<>();
    private final List<LaserBeam> laserBeams = new ArrayList<>();
    private final List<LightningBolt> lightningBolts = new ArrayList<>();
    private final List<Enemy> enemies = new ArrayList<>();
    private final List<Pickup> pickups = new ArrayList<>();
    private final List<Particle> particles = new ArrayList<>();
    private final List<ShellCasing> shells = new ArrayList<>();
    private final List<FloatingText> floatingTexts = new ArrayList<>();
    private final List<Shockwave> shockwaves = new ArrayList<>();
    private final List<OutZoneDecoration> outZoneDecorations = new ArrayList<>();

    private ToneGenerator toneGenerator;
    private TextToSpeech announcerTts;
    private boolean ttsReady = false;
    private ExecutorService audioExecutor;
    private Vibrator vibrator;
    private GameListener listener;

    public Thrive2ndActivity(Context context, int themeState) {
        super(context);
        this.themeState = themeState;
        this.playgroundTheme = themeState;
        this.dp = context.getResources().getDisplayMetrics().density;
        this.vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        this.assassinCloseShieldRadius = 128f * dp;
        this.scopeDash = new DashPathEffect(new float[]{10f * dp, 7f * dp}, 0f);
        this.natureRenderer = new ThriveNatureRenderer(dp);
        this.spaceRenderer = new ThriveSpaceRenderer(dp);
        this.characterRenderer = new ThriveCharacterRenderer(dp);
        for (int i = 0; i < weaponPickerSlotRects.length; i++) weaponPickerSlotRects[i] = new RectF();

        // UI HUD colors always follow main app themeState
        if (themeState == 0) {
            hudPillBgColor = Color.parseColor("#F2F2F7"); hudBoxBgColor = Color.parseColor("#FFFFFF");
            hudIconColor = Color.parseColor("#333333"); hudTitleColor = Color.parseColor("#333333"); hudSubTextColor = Color.parseColor("#666666");
        } else if (themeState == 1) {
            hudPillBgColor = Color.parseColor("#2D313A"); hudBoxBgColor = Color.parseColor("#D8E2FF");
            hudIconColor = Color.parseColor("#001C3A"); hudTitleColor = Color.WHITE; hudSubTextColor = Color.parseColor("#A0A0A5");
        } else {
            hudPillBgColor = Color.parseColor("#1B1F2B"); hudBoxBgColor = Color.parseColor("#38BDF8");
            hudIconColor = Color.parseColor("#001C3A"); hudTitleColor = Color.WHITE; hudSubTextColor = Color.parseColor("#A0A0A5");
        }
        applyPlaygroundThemeColors(playgroundTheme);

        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setStrokeJoin(Paint.Join.ROUND);
        scopePaint.setStyle(Paint.Style.STROKE); scopePaint.setStrokeCap(Paint.Cap.ROUND);
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD)); textPaint.setTextAlign(Paint.Align.CENTER);
        subTextPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD)); subTextPaint.setTextAlign(Paint.Align.LEFT);

        try {
            audioExecutor = Executors.newCachedThreadPool();
            toneGenerator = new ToneGenerator(AudioManager.STREAM_MUSIC, 55);
            ThrivePowerUpPack.prewarmAudio(audioExecutor);
        } catch (Exception e) { toneGenerator = null; audioExecutor = null; }
        try {
            announcerTts = new TextToSpeech(context.getApplicationContext(), status -> {
                if (status == TextToSpeech.SUCCESS && announcerTts != null) {
                    announcerTts.setLanguage(Locale.US);
                    // Try to pick a low/male English voice if the device has multiple voices installed
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        try {
                            for (Voice v : announcerTts.getVoices()) {
                                String vName = v.getName().toLowerCase(Locale.US);
                                if (v.getLocale().getLanguage().equals("en") && !v.isNetworkConnectionRequired()
                                        && (vName.contains("male") || vName.contains("iom") || vName.contains("tpd") || vName.contains("en-us-x-sfg"))) {
                                    announcerTts.setVoice(v);
                                    break;
                                }
                            }
                            announcerTts.setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_GAME)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build());
                        } catch (Exception ignored) {}
                    }
                    // 0.52f pitch drops the voice into a deep, resonant male arena announcer
                    announcerTts.setPitch(0.52f);
                    announcerTts.setSpeechRate(0.94f);
                    ttsReady = true;
                    // Pre-warm the audio hardware so the first "Double Kill" has zero startup delay
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        announcerTts.playSilentUtterance(10, TextToSpeech.QUEUE_ADD, "tts_warmup");
                    }
                }
            });
        } catch (Exception e) {
            announcerTts = null;
        }
    }

    public void setPlaygroundTheme(int newTheme) {
        int clamped = Math.max(0, Math.min(2, newTheme));
        if (this.playgroundTheme == clamped && !outZoneDecorations.isEmpty()) return;
        this.playgroundTheme = clamped;
        applyPlaygroundThemeColors(clamped);
        playerVX = 0f; playerVY = 0f;
        rebuildPlaygroundDecorations();
        invalidate();
    }

    public void prewarmVisualAssets(Runnable onComplete) {
        final boolean space = isSpaceMode;
        final boolean night = isMoonlightMode;
        Runnable task = () -> {
            try {
                if (space) spaceRenderer.prewarm();
                else natureRenderer.prewarm(night);
            } catch (Exception ignored) {}
            if (onComplete != null) post(onComplete);
        };
        if (audioExecutor != null) audioExecutor.execute(task);
        else new Thread(task).start();
    }

    private void applyPlaygroundThemeColors(int theme) {
        this.isSunnyDay = (theme == 0);
        this.isMoonlightMode = (theme == 1);
        this.isSpaceMode = (theme == 2);
        if (isSunnyDay) {
            groundColor = Color.parseColor("#88C478");
            gridColor = Color.parseColor("#75B265");
        } else if (isMoonlightMode) {
            groundColor = Color.parseColor("#0B192C");
            gridColor = Color.parseColor("#132845");
        } else {
            groundColor = Color.parseColor("#000000");
            gridColor = Color.parseColor("#0A1324");
        }
    }

    private void rebuildPlaygroundDecorations() {
        meadowGlades.clear();
        grassPatches.clear();
        stars.clear();
        outZoneDecorations.clear();

        if (!isSpaceMode) {
            for (int i = 0; i < 42; i++) {
                float angle = (float) (Math.random() * Math.PI * 2), dist = (float) Math.sqrt(Math.random()) * (worldRadius - 120f * dp);
                boolean isStone = (i % 5 == 0);
                float gr = (isStone ? (12f + (float) Math.random() * 10f) : (55f + (float) Math.random() * 85f)) * dp;
                meadowGlades.add(new MeadowGlade((float) Math.cos(angle) * dist, (float) Math.sin(angle) * dist, gr, isStone, i % 2 == 0));
            }
        }

        if (!isSpaceMode) {
            int[] flowerPalette = { Color.parseColor("#FFFFFF"), Color.parseColor("#FEF08A"), Color.parseColor("#FBCFE8"), Color.parseColor("#BAE6FD") };
            for (int i = 0; i < 200; i++) {
                float angle = (float) (Math.random() * Math.PI * 2), dist = (float) Math.sqrt(Math.random()) * (worldRadius - 40f * dp);
                grassPatches.add(new GrassPatch((float) Math.cos(angle) * dist, (float) Math.sin(angle) * dist,
                        (9f + (float) Math.random() * 8f) * dp, isSunnyDay && (Math.random() < 0.34), flowerPalette[i % flowerPalette.length]));
            }
        }

        if (isSpaceMode) {
            int[] starColors = { Color.WHITE, Color.parseColor("#93C5FD"), Color.parseColor("#FDE047"), Color.parseColor("#C4B5FD"), Color.parseColor("#67E8F9") };
            for (int i = 0; i < 220; i++) {
                stars.add(new Star((float) ((Math.random() - 0.5) * worldRadius * 2.4f), (float) ((Math.random() - 0.5) * worldRadius * 2.4f),
                        (1.0f + (float) Math.random() * 2.2f) * dp, starColors[i % starColors.length], (float) (Math.random() * Math.PI * 2)));
            }
        } else if (isMoonlightMode) {
            int[] fireflyColors = { Color.parseColor("#BAE6FD"), Color.parseColor("#FEF08A"), Color.parseColor("#7DD3FC"), Color.parseColor("#A7F3D0") };
            for (int i = 0; i < 95; i++) {
                stars.add(new Star((float) ((Math.random() - 0.5) * worldRadius * 2.0f), (float) ((Math.random() - 0.5) * worldRadius * 2.0f),
                        (2.0f + (float) Math.random() * 2.5f) * dp, fireflyColors[i % fireflyColors.length], (float) (Math.random() * Math.PI * 2)));
            }
        }

        for (int i = 0; i < 60; i++) {
            float angle = (float) (Math.random() * Math.PI * 2);
            float dist = worldRadius + (40f * dp) + (float) Math.random() * (700f * dp);
            float ox = (float) Math.cos(angle) * dist;
            float oy = (float) Math.sin(angle) * dist;
            float rot = (float) (Math.random() * 360f);
            int type = isSpaceMode ? (Math.random() < 0.5 ? 2 : 3) : (Math.random() < 0.5 ? 0 : 1);
            outZoneDecorations.add(new OutZoneDecoration(ox, oy, rot, type));
        }
    }

    public void setSafeInsets(int left, int right) { this.safeInsetLeft = left; this.safeInsetRight = right; invalidate(); }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        Choreographer.getInstance().removeFrameCallback(this);
        removeCallbacks(weaponPickerLongPressRunnable);
        flyingHammer = null; ThriveLegendWeaponPack.hammerInFlight = false;
        if (natureRenderer != null) natureRenderer.release();
        if (spaceRenderer != null) spaceRenderer.release();
        if (audioExecutor != null) { audioExecutor.shutdown(); audioExecutor = null; }
        if (toneGenerator != null) { toneGenerator.release(); toneGenerator = null; }
        if (announcerTts != null) {
            try { announcerTts.stop(); announcerTts.shutdown(); } catch (Exception ignored) {}
            announcerTts = null;
        }
    }
    private void speakKillStreakAnnouncement(final String phrase, final int streakLevel) {
        if (!musicEnabled) return;

        // 1. Fire deep male voice immediately with QUEUE_FLUSH so there is zero queueing delay
        if (ttsReady && announcerTts != null) {
            try {
                float dynamicPitch = Math.max(0.44f, 0.54f - (streakLevel * 0.015f));
                announcerTts.setPitch(dynamicPitch);
                announcerTts.setSpeechRate(0.95f);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    announcerTts.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "streak_" + System.nanoTime());
                } else {
                    announcerTts.speak(phrase, TextToSpeech.QUEUE_FLUSH, null);
                }
            } catch (Exception ignored) {}
        }

        // 2. 0ms sub-bass vocal chest rumble on audioExecutor so the impact is felt instantaneously
        if (audioExecutor != null) {
            audioExecutor.execute(() -> {
                AudioTrack track = null;
                try {
                    final int sampleRate = 16000, durationMs = 260, numSamples = (sampleRate * durationMs) / 1000;
                    short[] pcm = new short[numSamples];
                    double ph1 = 0.0, ph2 = 0.0;
                    double baseFreq = (streakLevel >= 5) ? 68.0 : 78.0;
                    for (int i = 0; i < numSamples; i++) {
                        double p = (double) i / numSamples;
                        double env = Math.sin(p * Math.PI) * Math.pow(1.0 - p, 0.55);
                        ph1 += (2.0 * Math.PI * baseFreq) / sampleRate;
                        ph2 += (2.0 * Math.PI * (baseFreq * 1.5)) / sampleRate;
                        double wave = Math.tanh((Math.sin(ph1) * 0.85 + Math.sin(ph2) * 0.45) * 2.2) * env;
                        pcm[i] = (short) (wave * 22000);
                    }
                    int byteSize = numSamples * 2;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        track = new AudioTrack.Builder()
                                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                                .setBufferSizeInBytes(byteSize).setTransferMode(AudioTrack.MODE_STATIC).build();
                    } else {
                        track = new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, byteSize, AudioTrack.MODE_STATIC);
                    }
                    track.write(pcm, 0, numSamples);
                    track.play();
                    Thread.sleep(durationMs + 20L);
                } catch (Exception ignored) {
                } finally {
                    if (track != null) { try { track.stop(); } catch (Exception ignored) {} try { track.release(); } catch (Exception ignored) {} }
                }
            });
        }
    }

    public void setGameListener(GameListener listener) { this.listener = listener; }
    public void setMultiplayerListener(MultiplayerListener listener) { this.mpListener = listener; }
    public boolean isMultiplayerMode() { return isMultiplayer; }

    public void disableMultiplayerMode() {
        isMultiplayer = false; isMpHost = false; mpMatchEnded = false;
        mpLocalDead = false; mpRespawnUntilMs = 0L; mpSpawnProtectUntilMs = 0L;
        p2pManager = null;
        for (RemotePlayer rp : mpPlayers) rp.reset();
        mpLatestStatePacket.set(null);
        for (AtomicReference<String> ref : mpLatestClientInputs) ref.set(null);
        mpEventQueue.clear();
    }

    public void removeMultiplayerPeer(int peerId) {
        if (peerId >= 0 && peerId <= 3 && peerId != myMpSlotId) {
            mpPlayers[peerId].reset();
            floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "PLAYER LEFT", Color.parseColor("#FB7185")));
        }
    }

    public void startMultiplayerMatch(ThriveP2PManager manager, boolean asHost, int mySlotId,
                                      long worldSeed, int difficulty, int durationSec,
                                      String[] names, boolean[] females, boolean[] occupied) {
        this.p2pManager = manager;
        this.isMultiplayer = true;
        this.isMpHost = asHost;
        this.myMpSlotId = Math.max(0, Math.min(3, mySlotId));
        this.mpWorldSeed = worldSeed;
        this.mpMatchDurationMs = Math.max(30_000L, durationSec * 1000L);
        this.currentDifficulty = difficulty;
        this.mpMatchEnded = false;
        this.mpLocalDead = false; this.mpRespawnUntilMs = 0L; this.mpSpawnProtectUntilMs = 0L;
        this.mpLatestStatePacket.set(null);
        for (AtomicReference<String> ref : mpLatestClientInputs) ref.set(null);
        this.mpEventQueue.clear();

        resetGame();

        float[][] spawns = { {-76f * dp, -38f * dp}, {76f * dp, -38f * dp}, {-76f * dp, 56f * dp}, {76f * dp, 56f * dp} };
        for (int s = 0; s < 4; s++) {
            RemotePlayer rp = mpPlayers[s];
            rp.reset();
            rp.connected = (occupied != null && s < occupied.length && occupied[s]);
            rp.name = (names != null && s < names.length && names[s] != null) ? names[s] : ("Player " + (s + 1));
            rp.female = (females != null && s < females.length && females[s]);
            float[] safe = pushOutOfObstacles(spawns[s][0], spawns[s][1], playerRadius);
            rp.x = safe[0]; rp.y = safe[1]; rp.targetX = safe[0]; rp.targetY = safe[1]; rp.prevX = safe[0]; rp.prevY = safe[1];
            if (rp.female) rp.hairChain.reset(rp.x, rp.y, 0f, playerRadius);
            if (s == this.myMpSlotId) {
                myPlayerName = rp.name;
                isPlayerFemale = rp.female;
                playerX = safe[0]; playerY = safe[1]; prevPlayerX = safe[0]; prevPlayerY = safe[1];
                if (isPlayerFemale) playerHairChain.reset(playerX, playerY, playerAngle, playerRadius);
            }
        }

        long now = System.currentTimeMillis();
        playing = true; paused = false; gameOver = false;
        lastEnemySpawnTime = now; lastCrateSpawnTime = now;
        nextPowerUpSpawnTime = now + ThrivePowerUpPack.SPAWN_DELAY_MS;
        nextDwellerSpawnTime = now + 20_000L;
        dwellerWarningUntil = 0L; dwellerWarningText = "";
        mpMatchEndAtMs = now + mpMatchDurationMs;
        lastHudKey = "";
        notifyMultiplayerHudIfChanged(now);
        if (listener != null) listener.onGameStarted();
        invalidate();
    }

    public void onP2PPacketReceived(int peerId, String msg) {
        if (!isMultiplayer || msg == null || msg.isEmpty()) return;
        if (msg.startsWith("S|")) {
            mpLatestStatePacket.set(msg);
        } else if (msg.startsWith("C|") && peerId >= 1 && peerId <= 3) {
            mpLatestClientInputs[peerId].set(msg);
        } else {
            mpEventQueue.offer(peerId + "~" + msg);
        }
    }
    public void setVibrationEnabled(boolean enabled) { this.vibrationEnabled = enabled; }
    public void setMusicEnabled(boolean enabled) { this.musicEnabled = enabled; }

    public void setPlayerFemale(boolean female) {
        this.isPlayerFemale = female;
        if (female) playerHairChain.reset(playerX, playerY, playerAngle, playerRadius);
        invalidate();
    }
    public void setEnemySoundEnabled(boolean enabled) { this.enemySoundEnabled = enabled; }
    public boolean isPlaying() { return playing; }
    public boolean isGameOver() { return gameOver; }
    public void setDifficulty(int difficulty) { this.currentDifficulty = difficulty; for (Enemy e : enemies) e.speed = computeEnemySpeed(e.type); }

    private float getDifficultyEnemyHpMult() { return (currentDifficulty == 0) ? 0.58f : (currentDifficulty == 1 ? 1.0f : 1.38f); }
    private float getDifficultyDamageMult() { return (currentDifficulty == 0) ? 0.52f : (currentDifficulty == 1 ? 1.0f : 1.32f); }
    private float getDifficultyEnemyFireDelayMult() { return (currentDifficulty == 0) ? 1.55f : (currentDifficulty == 1 ? 1.0f : 0.72f); }
    private float getDifficultyBulletSpeedMult() { return (currentDifficulty == 0) ? 0.72f : (currentDifficulty == 1 ? 1.0f : 1.24f); }

    private float computeEnemySpeed(int enemyClass) {
        float waveScale = 0.92f + Math.min(0.48f, waveCounter * 0.012f);
        if (enemyClass == ENEMY_DWELLER) {
            return ((currentDifficulty == 0) ? 3.05f : (currentDifficulty == 1 ? 3.85f : 4.55f)) * dp;
        }
        if (enemyClass == ENEMY_KNIFE_RUSHER) return 4.25f * dp * waveScale * ((currentDifficulty == 0) ? 0.58f : (currentDifficulty == 1 ? 0.96f : 1.28f));
        float gunMult = (currentDifficulty == 0) ? 0.65f : (currentDifficulty == 1 ? 1.0f : 1.25f);
        float[] baseSpds = { 4.25f, 2.70f, 2.40f, 2.25f, 1.85f, 2.50f, 2.00f, 2.35f, 2.45f, 2.15f };
        return baseSpds[Math.max(0, Math.min(9, enemyClass))] * dp * waveScale * gunMult;
    }

    private float getWeaponWeightSpeedMultiplier(int weaponType) {
        if (ThriveWeaponPack.isNewWeapon(weaponType)) return ThriveWeaponPack.getWeightSpeedMultiplier(weaponType);
        switch (weaponType) {
            case WEAPON_KNIFE: return 1.25f; case WEAPON_EAGLE: return 1.05f; case WEAPON_SHOTGUN: return 0.94f;
            case WEAPON_ELECTRIC: return 0.92f; case WEAPON_LASER: return 0.90f; case WEAPON_MACHINE_GUN: return 0.85f;
            case WEAPON_FLAMETHROWER: return 0.84f; case WEAPON_SNIPER: return 0.80f; case WEAPON_ROCKET: return 0.76f;
            default: return 1.00f;
        }
    }

    private float getWeaponScopeDistance(int weaponType) {
        if (ThriveWeaponPack.isNewWeapon(weaponType)) return ThriveWeaponPack.getScopeDistance(weaponType, dp);
        switch (weaponType) {
            case WEAPON_KNIFE: return 85f * dp; case WEAPON_SHOTGUN: return 210f * dp; case WEAPON_FLAMETHROWER: return 240f * dp;
            case WEAPON_ELECTRIC: return 340f * dp; case WEAPON_EAGLE: return 380f * dp; case WEAPON_MACHINE_GUN: return 440f * dp;
            case WEAPON_ROCKET: return 510f * dp; case WEAPON_LASER: return 650f * dp; case WEAPON_SNIPER: return 880f * dp;
            default: return 380f * dp;
        }
    }

    private float getWeaponTargetCameraZoom(int weaponType) {
        if (ThriveWeaponPack.isNewWeapon(weaponType)) return ThriveWeaponPack.getTargetCameraZoom(weaponType);
        switch (weaponType) {
            case WEAPON_KNIFE: case WEAPON_SHOTGUN: return 1.05f; case WEAPON_FLAMETHROWER: return 1.02f;
            case WEAPON_EAGLE: case WEAPON_ELECTRIC: return 1.00f; case WEAPON_MACHINE_GUN: return 0.95f;
            case WEAPON_ROCKET: return 0.92f; case WEAPON_LASER: return 0.86f; case WEAPON_SNIPER: return 0.76f;
            default: return 1.00f;
        }
    }

    private int getEnemyWeaponType(int enemyClass) {
        switch (enemyClass) {
            case ENEMY_KNIFE_RUSHER: return WEAPON_KNIFE; case ENEMY_EAGLE_SCOUT: return WEAPON_EAGLE;
            case ENEMY_SHOTGUNNER: return WEAPON_SHOTGUN; case ENEMY_MACHINE_GUNNER: return WEAPON_MACHINE_GUN;
            case ENEMY_ROCKET_HEAVY: return WEAPON_ROCKET; case ENEMY_PYRO: return WEAPON_FLAMETHROWER;
            case ENEMY_SNIPER: return WEAPON_SNIPER; case ENEMY_LASER: return WEAPON_LASER;
            case ENEMY_ELECTRIC: return WEAPON_ELECTRIC; case ENEMY_BOMBER: return WEAPON_BOMB;
            default: return WEAPON_EAGLE;
        }
    }


    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        screenW = w; screenH = h;
        if (oldw == 0 || oldh == 0) resetGame();
    }

    public void resetGame() {
        score = 0; waveCounter = 0; killStreak = 0; killsThisGame = 0; deathsThisGame = 0; garandShotCounter = 0; sawShotCounter = 0; scytheKillCounter = 0; hammerKillCounter = 0; lastDeathCause = "Killed in Action";
        hammerThrowCharged = false; flyingHammer = null;
        ThriveLegendWeaponPack.resetScytheRedGlow();
        ThriveLegendWeaponPack.resetHammerState();
        groundCraters.clear(); mudClods.clear();
        nextEnemyNetId = 1;
        for (int i = 0; i < weaponShotsUsed.length; i++) weaponShotsUsed[i] = 0;
        for (int i = 0; i < powerUpsUsed.length; i++) powerUpsUsed[i] = 0;
        groundPowerUp = null; activePowerUpType = -1; shadowKillsRemaining = 0;
        nextPowerUpSpawnTime = 0L; activePowerUpEndTime = 0L; pauseStartedAt = 0L;
        nextDwellerSpawnTime = 0L; dwellerWarningUntil = 0L; dwellerWarningText = "";
        autoAimPowerUpTarget = null; shadowSoldiers.clear();

        playerX = 0f; playerY = 0f; playerVX = 0f; playerVY = 0f; playerAngle = 0f;
        prevPlayerX = 0f; prevPlayerY = 0f; playerVelX = 0f; playerVelY = 0f;
        playerHairChain.reset(playerX, playerY, playerAngle, playerRadius);
        if (!isMultiplayer) { for (RemotePlayer rp : mpPlayers) rp.reset(); }
        playerHP = maxHP; playerShield = maxShield;
        storedHealthKits = 3; storedShields = 3;
        playerSyringePhase = 0f; syringeInjectBurstDone = false; healPlusEffects.clear();
        playerRadius = 24f * dp; playerSpeed = 4.7f * dp; worldRadius = 1150f * dp;
        playerWalkPhase = 0f; playerRecoilOffset = 0f; playerSlashPhase = 0f;
        camZoom = 1.0f; autoAimSniperTarget = null;

        currentWeapon = WEAPON_EAGLE; lastFirearmWeapon = WEAPON_EAGLE; lastFirearmAmmo = -1; currentAmmo = -1; streakBannerText = "";
        movePointerId = -1; aimPointerId = -1; moveDX = 0f; moveDY = 0f; isShooting = false;
        removeCallbacks(weaponPickerLongPressRunnable);
        weaponPickerOpen = false; weaponPillPointerId = -1; weaponPillLongPressed = false;

        bullets.clear(); pendingBullets.clear(); laserBeams.clear(); lightningBolts.clear(); enemies.clear();
        pickups.clear(); particles.clear(); shells.clear(); floatingTexts.clear();
        shockwaves.clear(); obstacles.clear(); meadowGlades.clear(); grassPatches.clear(); stars.clear();
        outZoneDecorations.clear();

        Random mapRng = isMultiplayer ? new Random(mpWorldSeed) : new Random();
        int attempts = 0;
        while (obstacles.size() < 26 && attempts < 200) {
            attempts++;
            float angle = (float) (mapRng.nextDouble() * Math.PI * 2), dist = (175f * dp) + mapRng.nextFloat() * (worldRadius - 265f * dp);
            float ox = (float) Math.cos(angle) * dist, oy = (float) Math.sin(angle) * dist, or = (40f + mapRng.nextFloat() * 26f) * dp;
            boolean overlaps = false;
            for (Obstacle existing : obstacles) if (Math.hypot(ox - existing.x, oy - existing.y) < (or + existing.radius + 35f * dp)) { overlaps = true; break; }
            if (!overlaps) obstacles.add(new Obstacle(ox, oy, or));
        }

        rebuildPlaygroundDecorations();

        for (int i = 0; i < 14; i++) {
            int kind = (i < 8) ? (29 + (int) (Math.random() * 10)) : (2 + (int) (Math.random() * 37));
            float angle = (float) (i * (Math.PI * 2 / 14.0)), dist = (210f + (float) Math.random() * 350f) * dp;
            float[] safePos = pushOutOfObstacles((float) Math.cos(angle) * dist, (float) Math.sin(angle) * dist, 26f * dp);
            pickups.add(new Pickup(safePos[0], safePos[1], kind));
        }

        playing = false; paused = false; gameOver = false;
        touchCooldown = System.currentTimeMillis() + 400; lastCrateSpawnTime = System.currentTimeMillis();
        Choreographer.getInstance().removeFrameCallback(this); Choreographer.getInstance().postFrameCallback(this);
        invalidate();
    }

    private float[] pushOutOfObstacles(float x, float y, float entityRadius) {
        for (Obstacle ob : obstacles) {
            float solidR = ob.radius * 0.85f, dx = x - ob.x, dy = y - ob.y, dist = (float) Math.hypot(dx, dy), minDist = entityRadius + solidR;
            if (dist < minDist) {
                if (dist < 0.001f) { dx = 1f; dy = 0f; dist = 1f; }
                float push = minDist - dist + 2f * dp;
                x += (dx / dist) * push; y += (dy / dist) * push;
            }
        }
        return new float[]{x, y};
    }

    public void pauseGame() {
        if (!paused) pauseStartedAt = System.currentTimeMillis();
        paused = true; movePointerId = -1; aimPointerId = -1; moveDX = 0f; moveDY = 0f; isShooting = false;
        removeCallbacks(weaponPickerLongPressRunnable);
        weaponPickerOpen = false; weaponPillPointerId = -1; weaponPillLongPressed = false;
    }

    public void resumeGame() {
        if (paused && pauseStartedAt > 0L) {
            long pausedMs = System.currentTimeMillis() - pauseStartedAt;
            if (nextPowerUpSpawnTime > 0L) nextPowerUpSpawnTime += pausedMs;
            if (activePowerUpEndTime > 0L) activePowerUpEndTime += pausedMs;
            if (lastDamageTime > 0L) lastDamageTime += pausedMs;
            if (lastKillTime > 0L) lastKillTime += pausedMs;
            if (streakBannerUntil > 0L) streakBannerUntil += pausedMs;
            if (nextDwellerSpawnTime > 0L) nextDwellerSpawnTime += pausedMs;
            if (dwellerWarningUntil > 0L) dwellerWarningUntil += pausedMs;
            pauseStartedAt = 0L;
        }
        paused = false; touchCooldown = System.currentTimeMillis() + 300;
        Choreographer.getInstance().removeFrameCallback(this);
        Choreographer.getInstance().postFrameCallback(this);
    }
    private void playBeep(int toneType, int durationMs) {
        if (musicEnabled && toneGenerator != null && audioExecutor != null) {
            audioExecutor.execute(() -> { try { toneGenerator.startTone(toneType, durationMs); } catch (Exception ignored) {} });
        }
    }

    private void playSynthesizedElectricZap(final int chainHops) {
        if (!musicEnabled || audioExecutor == null) return;
        audioExecutor.execute(() -> {
            AudioTrack track = null;
            try {
                final int sampleRate = 16000, durationMs = 155 + Math.max(1, chainHops) * 28, numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                double phase1 = 0.0, phase2 = 0.0;
                for (int i = 0; i < numSamples; i++) {
                    double t = (double) i / sampleRate, progress = (double) i / numSamples;
                    double hopPulse = 0.65 + 0.35 * Math.sin(progress * Math.PI * 2.0 * Math.max(2, chainHops + 1));
                    double decay = (1.0 - progress * 0.75) * hopPulse;
                    double freq1 = 240.0 + 680.0 * Math.abs(Math.sin(t * 95.0)), freq2 = 1350.0 + 950.0 * Math.cos(t * 140.0);
                    phase1 += (2.0 * Math.PI * freq1) / sampleRate; phase2 += (2.0 * Math.PI * freq2) / sampleRate;

                    double saw = (phase1 % (2.0 * Math.PI)) / Math.PI - 1.0, ringMod = Math.sin(phase1) * Math.signum(Math.sin(phase2));
                    double crackle = (Math.random() > 0.72) ? ((Math.random() * 2.0 - 1.0) * 0.95) : 0.0;
                    double sample = Math.max(-1.0, Math.min(1.0, (saw * 0.38 + ringMod * 0.34 + crackle * 0.45) * decay));
                    pcm[i] = (short) (sample * 24000);
                }
                int byteSize = numSamples * 2;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    track = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setBufferSizeInBytes(byteSize).setTransferMode(AudioTrack.MODE_STATIC).build();
                } else {
                    track = new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, byteSize, AudioTrack.MODE_STATIC);
                }
                track.write(pcm, 0, numSamples); track.play(); Thread.sleep(durationMs + 25L);
            } catch (Exception ignored) {
            } finally {
                if (track != null) { try { track.stop(); } catch (Exception ignored) {} try { track.release(); } catch (Exception ignored) {} }
            }
        });
    }

    private long[] lastSoundTimeMs = new long[100];

    private void playSynthesizedWeaponSound(final int soundType, final int extraParam) {
        if (ThriveWeaponPack.isNewWeapon(soundType)) {
            ThriveWeaponPack.playWeaponSound(audioExecutor, musicEnabled, soundType, lastSoundTimeMs);
            return;
        }
        if (!musicEnabled || audioExecutor == null) return;

        long now = System.currentTimeMillis();
        int throttleMs = 0;
        switch (soundType) {
            case WEAPON_FLAMETHROWER: throttleMs = 60; break;
            case WEAPON_MACHINE_GUN: throttleMs = 50; break;
            case WEAPON_LASER: throttleMs = 120; break;
            case 99: throttleMs = 60; break;
        }
        int index = (soundType >= 0 && soundType < 100) ? soundType : 0;
        if (throttleMs > 0 && now - lastSoundTimeMs[index] < throttleMs) {
            return;
        }
        lastSoundTimeMs[index] = now;

        audioExecutor.execute(() -> {
            AudioTrack track = null;
            try {
                final int sampleRate = 16000;
                int durationMs;
                switch (soundType) {
                    case WEAPON_KNIFE: durationMs = 85; break;
                    case WEAPON_EAGLE: durationMs = 115; break;
                    case WEAPON_MACHINE_GUN: durationMs = 68; break;
                    case WEAPON_SHOTGUN: durationMs = 195; break;
                    case WEAPON_FLAMETHROWER: durationMs = 70; break;
                    case WEAPON_LASER: durationMs = 155; break;
                    case WEAPON_ELECTRIC: durationMs = 150 + Math.max(1, extraParam) * 26; break;
                    case WEAPON_SNIPER: durationMs = 340; break;
                    case WEAPON_ROCKET: durationMs = 280; break;
                    default: durationMs = 390; break;
                }
                final int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                double ph1 = 0.0, ph2 = 0.0, noiseFilter = 0.0;

                for (int i = 0; i < numSamples; i++) {
                    double t = (double) i / sampleRate, p = (double) i / numSamples;
                    double white = Math.random() * 2.0 - 1.0, s = 0.0;

                    if (soundType == WEAPON_SNIPER) {
                        double crack = (p < 0.14) ? (white * 1.35 * (1.0 - p / 0.14)) : 0.0;
                        double fSub = 145.0 * Math.exp(-p * 5.2) + 32.0;
                        ph1 += (2.0 * Math.PI * fSub) / sampleRate;
                        ph2 += (2.0 * Math.PI * 520.0 * Math.exp(-p * 3.5)) / sampleRate;
                        noiseFilter = noiseFilter * 0.86 + white * 0.14;
                        double subWave = Math.sin(ph1) * 0.85 + Math.tanh(Math.sin(ph1) * 2.6) * 0.45;
                        double tail = (subWave + noiseFilter * 0.55 + Math.sin(ph2) * 0.20) * Math.pow(1.0 - p, 1.35);
                        s = crack + tail;
                    } else if (soundType == WEAPON_ROCKET || soundType == 99) {
                        double fBass = (soundType == 99 ? 95.0 : 125.0) * Math.exp(-p * 3.8) + 26.0;
                        ph1 += (2.0 * Math.PI * fBass) / sampleRate;
                        ph2 += (2.0 * Math.PI * (fBass * 0.52)) / sampleRate;
                        noiseFilter = noiseFilter * 0.90 + white * 0.10;
                        double subGrowl = Math.sin(ph1) * 0.75 + Math.sin(ph2) * 0.55;
                        double roar = Math.tanh((subGrowl + noiseFilter * 0.95) * 2.4);
                        s = roar * Math.pow(1.0 - p, soundType == 99 ? 0.95 : 1.25);
                    } else if (soundType == WEAPON_ELECTRIC) {
                        double hopPulse = 0.65 + 0.35 * Math.sin(p * Math.PI * 2.0 * Math.max(2, extraParam + 1));
                        double decay = (1.0 - p * 0.75) * hopPulse;
                        double f1 = 240.0 + 680.0 * Math.abs(Math.sin(t * 95.0)), f2 = 1350.0 + 950.0 * Math.cos(t * 140.0);
                        ph1 += (2.0 * Math.PI * f1) / sampleRate; ph2 += (2.0 * Math.PI * f2) / sampleRate;
                        double saw = (ph1 % (2.0 * Math.PI)) / Math.PI - 1.0, ringMod = Math.sin(ph1) * Math.signum(Math.sin(ph2));
                        double crackle = (Math.random() > 0.72) ? (white * 0.95) : 0.0;
                        s = (saw * 0.38 + ringMod * 0.34 + crackle * 0.45) * decay;
                    } else if (soundType == WEAPON_LASER) {
                        double fLaser = 1750.0 * Math.exp(-p * 4.2) + 210.0;
                        ph1 += (2.0 * Math.PI * fLaser) / sampleRate;
                        ph2 += (2.0 * Math.PI * (fLaser * 1.5)) / sampleRate;
                        s = (Math.sin(ph1) * 0.70 + Math.sin(ph2) * 0.30) * Math.pow(1.0 - p, 0.85);
                    } else if (soundType == WEAPON_FLAMETHROWER) {
                        noiseFilter = noiseFilter * 0.82 + white * 0.18;
                        ph1 += (2.0 * Math.PI * 75.0) / sampleRate;
                        s = (noiseFilter * 0.85 + Math.sin(ph1) * 0.25) * Math.sin(p * Math.PI);
                    } else if (soundType == WEAPON_SHOTGUN) {
                        double fSg = 165.0 * Math.exp(-p * 6.5) + 42.0;
                        ph1 += (2.0 * Math.PI * fSg) / sampleRate;
                        noiseFilter = noiseFilter * 0.78 + white * 0.22;
                        s = Math.tanh((Math.sin(ph1) * 0.80 + noiseFilter * 0.75) * 2.0) * Math.pow(1.0 - p, 1.4);
                    } else if (soundType == WEAPON_MACHINE_GUN) {
                        double fMg = 240.0 * Math.exp(-p * 9.0) + 65.0;
                        ph1 += (2.0 * Math.PI * fMg) / sampleRate;
                        s = (Math.sin(ph1) * 0.75 + white * 0.45) * Math.pow(1.0 - p, 1.8);
                    } else if (soundType == WEAPON_EAGLE) {
                        double fEg = 340.0 * Math.exp(-p * 7.5) + 80.0;
                        ph1 += (2.0 * Math.PI * fEg) / sampleRate;
                        s = (Math.sin(ph1) * 0.70 + white * 0.50) * Math.pow(1.0 - p, 1.6);
                    } else {
                        noiseFilter = noiseFilter * 0.70 + white * 0.30;
                        ph1 += (2.0 * Math.PI * (580.0 - 380.0 * p)) / sampleRate;
                        s = (noiseFilter * 0.65 + Math.sin(ph1) * 0.35) * Math.sin(p * Math.PI);
                    }
                    pcm[i] = (short) (Math.max(-1.0, Math.min(1.0, s)) * 24500);
                }

                int byteSize = numSamples * 2;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    track = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setBufferSizeInBytes(byteSize).setTransferMode(AudioTrack.MODE_STATIC).build();
                } else {
                    track = new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, byteSize, AudioTrack.MODE_STATIC);
                }
                track.write(pcm, 0, numSamples); track.play(); Thread.sleep(durationMs + 20L);
            } catch (Exception ignored) {
            } finally {
                if (track != null) { try { track.stop(); } catch (Exception ignored) {} try { track.release(); } catch (Exception ignored) {} }
            }
        });
    }

    private void vibrateForWeapon(int weaponType) {
        if (ThriveWeaponPack.isNewWeapon(weaponType)) {
            ThriveWeaponPack.vibrateForWeapon(vibrator, vibrationEnabled, weaponType);
            return;
        }
        if (!vibrationEnabled || vibrator == null || !vibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                switch (weaponType) {
                    case WEAPON_KNIFE: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 16, 12, 26}, new int[]{0, 140, 0, 230}, -1)); break;
                    case WEAPON_EAGLE: vibrator.vibrate(VibrationEffect.createOneShot(22, 175)); break;
                    case WEAPON_MACHINE_GUN: vibrator.vibrate(VibrationEffect.createOneShot(12, 115)); break;
                    case WEAPON_SHOTGUN: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 34, 22, 46}, new int[]{0, 255, 0, 185}, -1)); break;
                    case WEAPON_ROCKET: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 45, 18, 85}, new int[]{0, 210, 80, 255}, -1)); break;
                    case WEAPON_FLAMETHROWER: vibrator.vibrate(VibrationEffect.createOneShot(18, 90)); break;
                    case WEAPON_SNIPER: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 55, 30, 65}, new int[]{0, 255, 0, 220}, -1)); break;
                    case WEAPON_LASER: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 20, 10, 35}, new int[]{0, 190, 90, 255}, -1)); break;
                    case WEAPON_ELECTRIC: vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 14, 10, 14, 10, 24}, new int[]{0, 220, 0, 180, 0, 255}, -1)); break;
                }
            } else vibrator.vibrate(weaponType == WEAPON_SNIPER || weaponType == WEAPON_ROCKET ? 80 : 25);
        } catch (Exception ignored) {}
    }

    private void triggerVibration(int duration) {
        if (vibrationEnabled && vibrator != null && vibrator.hasVibrator()) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE));
                else vibrator.vibrate(duration);
            } catch (Exception ignored) {}
        }
    }

    private void equipWeapon(int weaponType) {
        currentWeapon = weaponType;
        if (ThriveWeaponPack.isNewWeapon(weaponType)) {
            currentAmmo = ThriveWeaponPack.getDefaultAmmo(weaponType);
            lastFirearmWeapon = weaponType;
            lastFirearmAmmo = currentAmmo;
        } else {
            switch (weaponType) {
                case WEAPON_KNIFE: currentAmmo = -1; break;
                case WEAPON_EAGLE: currentAmmo = -1; lastFirearmWeapon = WEAPON_EAGLE; lastFirearmAmmo = -1; break;
                case WEAPON_MACHINE_GUN: currentAmmo = 80; lastFirearmWeapon = WEAPON_MACHINE_GUN; lastFirearmAmmo = 80; break;
                case WEAPON_SHOTGUN: currentAmmo = 26; lastFirearmWeapon = WEAPON_SHOTGUN; lastFirearmAmmo = 26; break;
                case WEAPON_ROCKET: currentAmmo = 12; lastFirearmWeapon = WEAPON_ROCKET; lastFirearmAmmo = 12; break;
                case WEAPON_FLAMETHROWER: currentAmmo = 120; lastFirearmWeapon = WEAPON_FLAMETHROWER; lastFirearmAmmo = 120; break;
                case WEAPON_SNIPER: currentAmmo = 3; lastFirearmWeapon = WEAPON_SNIPER; lastFirearmAmmo = 3; break;
                case WEAPON_LASER: currentAmmo = 45; lastFirearmWeapon = WEAPON_LASER; lastFirearmAmmo = 45; break;
                case WEAPON_ELECTRIC: currentAmmo = 35; lastFirearmWeapon = WEAPON_ELECTRIC; lastFirearmAmmo = 35; break;
            }
        }
        triggerVibration(30); playBeep(ToneGenerator.TONE_PROP_ACK, 45);
    }

    private void toggleKnifeQuickSwap() {
        if (currentWeapon == WEAPON_KNIFE) { currentWeapon = lastFirearmWeapon; currentAmmo = lastFirearmAmmo; }
        else { lastFirearmWeapon = currentWeapon; lastFirearmAmmo = currentAmmo; currentWeapon = WEAPON_KNIFE; currentAmmo = -1; }
        triggerVibration(25); playBeep(ToneGenerator.TONE_PROP_ACK, 35);}

    private void useStoredHealthKit() {
        if (gameOver || paused || (isMultiplayer && mpLocalDead)) return;
        if (storedHealthKits <= 0) {
            playBeep(ToneGenerator.TONE_PROP_NACK, 25);
            floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "NO MEDKITS", Color.parseColor("#94A3B8")));
            return;
        }
        if (playerHP >= maxHP) {
            playBeep(ToneGenerator.TONE_PROP_NACK, 25);
            floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "HP FULL", Color.parseColor("#4ADE80")));
            return;
        }
        if (playerSyringePhase > 0.05f) return;
        storedHealthKits--;
        applyHealthKitHeal(false);
    }

        private void applyHealthKitHeal(boolean fromAutoPickup) {
            boolean isLowHp = (playerHP < maxHP * 0.30f);
            float healAmt = maxHP * 0.50f; // 1 health kit recharges half (50%) of max health
            playerHP = Math.min(maxHP, playerHP + healAmt);
            if (isMultiplayer && !isMpHost && p2pManager != null) p2pManager.sendToPeer(0, "HEAL|0");

            if (isLowHp) {
                // Below 30% HP -> play syringe punch-in animation (player can keep running!)
                playerSyringePhase = 1.0f;
                syringeInjectBurstDone = false;
                triggerVibration(30);
                playBeep(ToneGenerator.TONE_PROP_ACK, 45);
                floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "+50 HP", Color.parseColor("#4ADE80")));
            } else {
                // >= 30% HP -> no syringe animation, show crisp green '+' healing effect
                spawnGreenHealPlusBurst(playerX, playerY, 9);
                shockwaves.add(new Shockwave(playerX, playerY, 52f * dp, Color.parseColor("#4ADE80")));
                triggerVibration(22);
                playBeep(ToneGenerator.TONE_PROP_ACK, 40);
                floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "+50 HP", Color.parseColor("#4ADE80")));
            }
        }

        private void useStoredShield() {
            if (gameOver || paused || (isMultiplayer && mpLocalDead)) return;
            if (storedShields <= 0) {
                playBeep(ToneGenerator.TONE_PROP_NACK, 25);
                floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "NO SHIELDS", Color.parseColor("#94A3B8")));
                return;
            }
            if (playerShield >= maxShield) {
                playBeep(ToneGenerator.TONE_PROP_NACK, 25);
                floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "SHIELD FULL", Color.parseColor("#38BDF8")));
                return;
            }
            storedShields--;
            applyShieldFullRecharge(false);
        }

        private void applyShieldFullRecharge(boolean fromAutoPickup) {
            playerShield = maxShield; // Full shield recharge
            if (isMultiplayer && !isMpHost && p2pManager != null) p2pManager.sendToPeer(0, "HEAL|1");
            shockwaves.add(new Shockwave(playerX, playerY, 54f * dp, Color.parseColor("#29B6F6")));
            createExplosion(playerX, playerY, Color.parseColor("#38BDF8"), 7);
            triggerVibration(25);
            playBeep(ToneGenerator.TONE_PROP_ACK, 40);
            floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "SHIELD FULL", Color.parseColor("#38BDF8")));
        }

        private void spawnGreenHealPlusBurst(float cx, float cy, int count) {
            for (int i = 0; i < count; i++) {
                float ang = (float) (Math.random() * Math.PI * 2);
                float dist = playerRadius * (0.35f + (float) Math.random() * 0.95f);
                float sx = cx + (float) Math.cos(ang) * dist;
                float sy = cy + (float) Math.sin(ang) * dist;
                float vx = (float) ((Math.random() - 0.5) * 0.9f * dp);
                float vy = -(1.1f + (float) Math.random() * 1.4f) * dp;
                float sz = (4.2f + (float) Math.random() * 3.0f) * dp;
                healPlusEffects.add(new HealPlus(sx, sy, vx, vy, sz, 26 + (int) (Math.random() * 12)));
        }
    }

    private long getCurrentWeaponCooldown() {
        if (ThriveWeaponPack.isNewWeapon(currentWeapon)) return ThriveWeaponPack.getCooldownMs(currentWeapon);
        switch (currentWeapon) {
            case WEAPON_FLAMETHROWER: return 48L; case WEAPON_MACHINE_GUN: return 85L; case WEAPON_EAGLE: return 225L;
            case WEAPON_KNIFE: return 235L; case WEAPON_LASER: return 310L; case WEAPON_ELECTRIC: return 380L;
            case WEAPON_SHOTGUN: return 520L; case WEAPON_ROCKET: return 840L; case WEAPON_SNIPER: return 950L;
            default: return 225L;
        }
    }

    private String getWeaponShortName(int weaponType) {
        if (ThriveWeaponPack.isNewWeapon(weaponType)) return ThriveWeaponPack.getShortName(weaponType);
        switch (weaponType) {
            case WEAPON_KNIFE: return "Bowie Knife"; case WEAPON_MACHINE_GUN: return "Machine Gun"; case WEAPON_SHOTGUN: return "Shotgun";
            case WEAPON_ROCKET: return "Rocket RPG"; case WEAPON_FLAMETHROWER: return "Flamethrower"; case WEAPON_SNIPER: return "Sniper Gun";
            case WEAPON_LASER: return "Laser Gun"; case WEAPON_ELECTRIC: return "Electric Gun"; default: return "Eagle Gun";
        }
    }

    private String getWeaponPowerDetails(int weaponType) {
        if (ThriveWeaponPack.isNewWeapon(weaponType)) return ThriveWeaponPack.getPowerDetails(weaponType);
        switch (weaponType) {
            case WEAPON_KNIFE: return "DMG: 65 • Short Scope"; case WEAPON_MACHINE_GUN: return "DMG: 19 • Rapid Auto";
            case WEAPON_SHOTGUN: return "DMG: 22x6 • Short Scope"; case WEAPON_ROCKET: return "DMG: 130 • AoE Blast";
            case WEAPON_FLAMETHROWER: return "DMG: 14x • Fire Stream"; case WEAPON_SNIPER: return "DMG: 220 • Auto-Aim Scope";
            case WEAPON_LASER: return "DMG: 75 • Piercing Beam"; case WEAPON_ELECTRIC: return "DMG: 55 • Chain Lightning";
            default: return "DMG: 32 • Med Scope";
        }
    }

    private Enemy findAutoAimSniperTarget() {
        Enemy best = null; float bestDist = getWeaponScopeDistance(WEAPON_SNIPER) * 1.15f;
        for (Enemy e : enemies) {
            float d = (float) Math.hypot(e.x - playerX, e.y - playerY);
            if (e.type == ENEMY_KNIFE_RUSHER && d <= assassinCloseShieldRadius) continue;
            if (d < bestDist) { bestDist = d; best = e; }
        }
        if (best == null && !enemies.isEmpty()) {
            for (Enemy e : enemies) { float d = (float) Math.hypot(e.x - playerX, e.y - playerY); if (d < bestDist) { bestDist = d; best = e; } }
        }
        return best;
    }


    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (System.currentTimeMillis() < touchCooldown || gameOver || paused) return true;
        int action = event.getActionMasked(), index = event.getActionIndex(), pointerId = event.getPointerId(index);
        float tx = event.getX(index), ty = event.getY(index), maxJoyRadius = 56f * dp;

        // 1. Handle taps while the icon-only weapon picker is open
        if (weaponPickerOpen) {
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                for (int i = 0; i < weaponPickerSlotRects.length; i++) {
                    if (weaponPickerSlotRects[i].contains(tx, ty)) {
                        equipWeapon(ALL_PLAYER_WEAPONS[i]);
                        weaponPickerOpen = false;
                        invalidate();
                        return true;
                    }
                }
                if (!weaponPickerPanelRect.contains(tx, ty) || rightWeaponCardRect.contains(tx, ty)) {
                    weaponPickerOpen = false;
                    invalidate();
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_CANCEL) {
                if (pointerId == weaponPillPointerId || action == MotionEvent.ACTION_CANCEL) {
                    removeCallbacks(weaponPickerLongPressRunnable);
                    weaponPillPointerId = -1;
                }
                if (pointerId == movePointerId || action == MotionEvent.ACTION_CANCEL) { movePointerId = -1; moveDX = 0f; moveDY = 0f; }
                if (pointerId == aimPointerId || action == MotionEvent.ACTION_CANCEL) { aimPointerId = -1; isShooting = false; }
            }
            return true;
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (rightWeaponCardRect.contains(tx, ty)) {
                    weaponPillPointerId = pointerId;
                    weaponPillLongPressed = false;
                    removeCallbacks(weaponPickerLongPressRunnable);
                    postDelayed(weaponPickerLongPressRunnable, 380L);
                    return true;
                }
                if (rightKnifeBtnRect.contains(tx, ty)) { toggleKnifeQuickSwap(); return true; }
                if (rightMedkitBtnRect.contains(tx, ty)) { useStoredHealthKit(); return true; }
                if (rightShieldBtnRect.contains(tx, ty)) { useStoredShield(); return true; }
                if (!playing) {
                    long startNow = System.currentTimeMillis();
                    playing = true; lastEnemySpawnTime = startNow; lastCrateSpawnTime = startNow;
                    nextPowerUpSpawnTime = startNow + ThrivePowerUpPack.SPAWN_DELAY_MS;
                    nextDwellerSpawnTime = startNow + 20_000L;
                    if (listener != null) listener.onGameStarted();
                }
                if (tx < screenW * 0.5f && movePointerId == -1) {
                    movePointerId = pointerId; moveOriginX = tx; moveOriginY = ty; moveCurX = tx; moveCurY = ty; moveDX = 0f; moveDY = 0f;
                } else if (tx >= screenW * 0.5f && aimPointerId == -1) {
                    aimPointerId = pointerId; aimOriginX = tx; aimOriginY = ty; aimCurX = tx; aimCurY = ty; isShooting = true;
                    if (currentWeapon == WEAPON_SNIPER) {
                        Enemy target = findAutoAimSniperTarget();
                        if (target != null) playerAngle = (float) Math.atan2(target.y - playerY, target.x - playerX);
                    }
                }
                break;

            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < event.getPointerCount(); i++) {
                    int pid = event.getPointerId(i); float px = event.getX(i), py = event.getY(i);
                    if (pid == weaponPillPointerId) {
                        float slop = 18f * dp;
                        if (px < rightWeaponCardRect.left - slop || px > rightWeaponCardRect.right + slop
                                || py < rightWeaponCardRect.top - slop || py > rightWeaponCardRect.bottom + slop) {
                            removeCallbacks(weaponPickerLongPressRunnable);
                            weaponPillPointerId = -1;
                        }
                    } else if (pid == movePointerId) {
                        float dx = px - moveOriginX, dy = py - moveOriginY, dist = (float) Math.hypot(dx, dy);
                        if (dist > maxJoyRadius) { dx = (dx / dist) * maxJoyRadius; dy = (dy / dist) * maxJoyRadius; }
                        moveCurX = moveOriginX + dx; moveCurY = moveOriginY + dy; moveDX = dx / maxJoyRadius; moveDY = dy / maxJoyRadius;
                        if (aimPointerId == -1 && dist > 8f * dp && currentWeapon != WEAPON_SNIPER) playerAngle = (float) Math.atan2(dy, dx);
                    } else if (pid == aimPointerId) {
                        float dx = px - aimOriginX, dy = py - aimOriginY, dist = (float) Math.hypot(dx, dy);
                        if (dist > maxJoyRadius) { dx = (dx / dist) * maxJoyRadius; dy = (dy / dist) * maxJoyRadius; }
                        aimCurX = aimOriginX + dx; aimCurY = aimOriginY + dy;
                        if (currentWeapon == WEAPON_SNIPER) {
                            Enemy target = findAutoAimSniperTarget();
                            if (target != null) playerAngle = (float) Math.atan2(target.y - playerY, target.x - playerX);
                            else if (dist > 6f * dp) playerAngle = (float) Math.atan2(dy, dx);
                        } else if (dist > 6f * dp) playerAngle = (float) Math.atan2(dy, dx);
                        isShooting = true;
                    }
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL:
                if (pointerId == weaponPillPointerId || action == MotionEvent.ACTION_CANCEL) {
                    removeCallbacks(weaponPickerLongPressRunnable);
                    boolean wasShortTap = (action != MotionEvent.ACTION_CANCEL
                            && !weaponPillLongPressed
                            && rightWeaponCardRect.contains(tx, ty));
                    weaponPillPointerId = -1;
                    if (wasShortTap) equipWeapon(ThriveWeaponPack.getNextPlayerWeapon(currentWeapon));
                    if (action != MotionEvent.ACTION_CANCEL) return true;
                }
                if (pointerId == movePointerId || action == MotionEvent.ACTION_CANCEL) { movePointerId = -1; moveDX = 0f; moveDY = 0f; }
                if (pointerId == aimPointerId || action == MotionEvent.ACTION_CANCEL) { aimPointerId = -1; isShooting = false; }
                break;
        }
        return true;
    }

    private boolean hasActiveDweller() {
        for (int i = 0; i < enemies.size(); i++) {
            if (enemies.get(i).type == ENEMY_DWELLER) return true;
        }
        return false;
    }

    private void speakDwellerWarning() {
        if (!musicEnabled) return;
        if (ttsReady && announcerTts != null) {
            try {
                announcerTts.setPitch(0.48f);
                announcerTts.setSpeechRate(0.95f);
                String msg = "Warning! Dweller got a weapon, be careful";
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    announcerTts.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "dweller_" + System.nanoTime());
                } else {
                    announcerTts.speak(msg, TextToSpeech.QUEUE_FLUSH, null);
                }
            } catch (Exception ignored) {}
        }
        // Low ominous warning siren pulse on audioExecutor
        if (audioExecutor != null) {
            audioExecutor.execute(() -> {
                AudioTrack track = null;
                try {
                    final int sr = 16000, durMs = 460, n = (sr * durMs) / 1000;
                    short[] pcm = new short[n];
                    double ph1 = 0.0, ph2 = 0.0;
                    for (int i = 0; i < n; i++) {
                        double p = (double) i / n;
                        double env = Math.sin(Math.min(1.0, p / 0.12) * Math.PI * 0.5) * Math.pow(1.0 - p, 0.7);
                        double f = 92.0 - 26.0 * p;
                        ph1 += (2.0 * Math.PI * f) / sr;
                        ph2 += (2.0 * Math.PI * (f * 2.5)) / sr;
                        double w = Math.tanh((Math.sin(ph1) * 0.85 + Math.sin(ph2) * 0.40) * 2.2) * env;
                        pcm[i] = (short) (w * 24000);
                    }
                    int bytes = n * 2;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        track = new AudioTrack.Builder()
                                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                                .setBufferSizeInBytes(bytes).setTransferMode(AudioTrack.MODE_STATIC).build();
                    } else {
                        track = new AudioTrack(AudioManager.STREAM_MUSIC, sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, bytes, AudioTrack.MODE_STATIC);
                    }
                    track.write(pcm, 0, n); track.play(); Thread.sleep(durMs + 25L);
                } catch (Exception ignored) {
                } finally {
                    if (track != null) { try { track.stop(); } catch (Exception ignored) {} try { track.release(); } catch (Exception ignored) {} }
                }
            });
        }
    }

    private void spawnDweller() {
        if (hasActiveDweller()) return;
        // Guarantee at least one weapon crate exists on the ground for the Dweller to seek
        boolean hasWeaponCrate = false;
        for (Pickup pk : pickups) if (pk.kind >= 2) { hasWeaponCrate = true; break; }
        if (!hasWeaponCrate) {
            float wa = (float) (Math.random() * Math.PI * 2), wd = (240f + (float) Math.random() * 280f) * dp;
            float[] wp = pushOutOfObstacles((float) Math.cos(wa) * wd, (float) Math.sin(wa) * wd, 24f * dp);
            pickups.add(new Pickup(wp[0], wp[1], 2 + (int) (Math.random() * 37)));
        }

        float spawnAngle = (float) (Math.random() * Math.PI * 2);
        float spawnDist = Math.max(screenW, screenH) * 0.66f;
        float ex = playerX + (float) Math.cos(spawnAngle) * spawnDist;
        float ey = playerY + (float) Math.sin(spawnAngle) * spawnDist;
        float cDist = (float) Math.hypot(ex, ey);
        if (cDist > worldRadius - 70f * dp) {
            ex = (ex / cDist) * (worldRadius - 80f * dp);
            ey = (ey / cDist) * (worldRadius - 80f * dp);
        }

        float baseR = 22f * dp;
        // Killable in cute hoodie form if the player spots & hunts it early!
        float hoodieHp = (currentDifficulty == 0) ? 65f : (currentDifficulty == 1 ? 95f : 130f);
        float[] safe = pushOutOfObstacles(ex, ey, baseR);
        Enemy dw = new Enemy(safe[0], safe[1], baseR, hoodieHp, computeEnemySpeed(ENEMY_DWELLER), ENEMY_DWELLER);
        dw.netId = nextEnemyNetId++;
        dw.dwellerBaseRadius = baseR;
        dw.dwellerState = 0; // Starts in cute red hoodie, slowly seeking nearest weapon
        dw.dwellerWeapon = WEAPON_EAGLE;
        dw.isFemale = Math.random() < 0.5;
        if (dw.isFemale) {
            dw.hairChain = new ThriveCharacterRenderer.HairPhysicsChain();
            dw.hairChain.reset(dw.x, dw.y, dw.angle, dw.radius);
        }
        enemies.add(dw);
        nextDwellerSpawnTime = 0L; // Only 1 Dweller at a time; 30s timer starts after this one dies
        floatingTexts.add(new FloatingText(dw.x, dw.y - dw.radius - 8f * dp, "A DWELLER APPEARED...", Color.parseColor("#FB7185")));
    }

    private boolean isDwellerMeleeWeapon(int w) {
        return w == WEAPON_KNIFE || w == ThriveRealWeaponPack.WEAPON_KATANA || ThriveLegendWeaponPack.isLegendMeleeWeapon(w);
    }

    private long getDwellerWeaponCooldownMs(int w) {
        float diffMult = (currentDifficulty == 0) ? 1.50f : (currentDifficulty == 1 ? 1.00f : 0.72f);
        long base;
        if (isDwellerMeleeWeapon(w)) base = 460L;
        else if (w == WEAPON_FLAMETHROWER || w == ThriveWeaponPack.WEAPON_ACID_SPRAYER || w == ThriveWeaponPack.WEAPON_MINIGUN) base = 240L;
        else if (w == WEAPON_MACHINE_GUN || w == ThriveWeaponPack.WEAPON_DUAL_SMG || w == ThriveRealWeaponPack.WEAPON_P90
                || w == ThriveRealWeaponPack.WEAPON_VECTOR || w == ThriveLegendWeaponPack.WEAPON_MP5SD || w == ThriveLegendWeaponPack.WEAPON_M249_SAW) base = 290L;
        else if (w == ThriveRealWeaponPack.WEAPON_AK47 || w == ThriveRealWeaponPack.WEAPON_M4A1 || w == ThriveRealWeaponPack.WEAPON_TOMMY
                || w == ThriveLegendWeaponPack.WEAPON_STEYR_AUG || w == ThriveWeaponPack.WEAPON_CRYO_CANNON) base = 420L;
        else if (w == WEAPON_EAGLE || w == ThriveRealWeaponPack.WEAPON_REVOLVER || w == ThriveLegendWeaponPack.WEAPON_M1_GARAND
                || w == ThriveWeaponPack.WEAPON_PLASMA_RIFLE || w == ThriveWeaponPack.WEAPON_CROSSBOW) base = 760L;
        else if (w == WEAPON_SHOTGUN || w == ThriveRealWeaponPack.WEAPON_AA12 || w == ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL
                || w == WEAPON_LASER || w == WEAPON_ELECTRIC || w == ThriveWeaponPack.WEAPON_SAWBLADE) base = 1150L;
        else base = 1650L; // Sniper, Barrett, Railgun, Rocket, Grenade, Gravity, Javelin, M202 FLASH
        return Math.max(150L, (long) (base * diffMult));
    }

    private void fireDwellerWeapon(Enemy e, float targetAngle, int targetSlotId, float tgtX, float tgtY) {
        int w = e.dwellerWeapon;
        float cos = (float) Math.cos(targetAngle), sin = (float) Math.sin(targetAngle);
        float bx = e.x + cos * (e.radius * 1.45f) - sin * (e.radius * 0.24f);
        float by = e.y + sin * (e.radius * 1.45f) + cos * (e.radius * 0.24f);
        // Moderate on Easy, Hard on Medium, Very Difficult on Difficult
        float dmgMult = (currentDifficulty == 0) ? 0.62f : (currentDifficulty == 1 ? 0.96f : 1.32f);
        float spdMult = (currentDifficulty == 0) ? 0.78f : (currentDifficulty == 1 ? 1.00f : 1.18f);
        String cause = "Killed by The Dweller (" + getWeaponShortName(w) + ")";

        // 1. ALL MELEE WEAPONS (Knife, Katana, Urumi, Hammer, Axe, Scythe)
        if (isDwellerMeleeWeapon(w)) {
            e.slashPhase = 1.0f;
            float reach = (w == WEAPON_KNIFE ? 95f : (w == ThriveLegendWeaponPack.WEAPON_URUMI || w == ThriveLegendWeaponPack.WEAPON_SCYTHE ? 148f : 130f)) * dp;
            shockwaves.add(new Shockwave(e.x + cos * (e.radius * 0.9f), e.y + sin * (e.radius * 0.9f), reach * 0.7f, Color.parseColor("#EF4444")));
            if (Math.hypot(tgtX - e.x, tgtY - e.y) <= reach + playerRadius) {
                float mDmg = (w == ThriveLegendWeaponPack.WEAPON_HAMMER ? 24f : (w == ThriveLegendWeaponPack.WEAPON_AXE || w == ThriveRealWeaponPack.WEAPON_KATANA ? 20f : 16f)) * dmgMult;
                createExplosion(tgtX, tgtY, Color.parseColor("#EF4444"), 9);
                if (targetSlotId > 0) damagePeerOnHost(targetSlotId, mDmg);
                else damagePlayer(mDmg, cause);
            }
            if (enemySoundEnabled) playSynthesizedWeaponSound(w, 0);
            return;
        }

        e.recoilOffset = 5.5f * dp;

        // 2. INSTANT BEAMS & CHAIN LIGHTNING (Laser, Railgun, Electric)
        if (w == WEAPON_LASER || w == ThriveWeaponPack.WEAPON_RAILGUN) {
            float maxDist = (w == ThriveWeaponPack.WEAPON_RAILGUN ? 720f : 560f) * dp;
            float actualDist = maxDist;
            if (w == WEAPON_LASER) {
                for (Obstacle ob : obstacles) {
                    float ox = ob.x - bx, oy = ob.y - by, proj = ox * cos + oy * sin;
                    if (proj > 0 && proj < actualDist && Math.abs(-ox * sin + oy * cos) < ob.radius * 0.80f) actualDist = proj;
                }
            }
            laserBeams.add(new LaserBeam(bx, by, bx + cos * actualDist, by + sin * actualDist,
                    w == WEAPON_LASER ? Color.parseColor("#FF2A55") : Color.parseColor("#38BDF8")));
            float tx = tgtX - bx, ty = tgtY - by, proj = tx * cos + ty * sin;
            if (proj > 0 && proj <= actualDist + playerRadius && Math.abs(-tx * sin + ty * cos) <= playerRadius + 10f * dp) {
                float bDmg = (w == ThriveWeaponPack.WEAPON_RAILGUN ? 28f : 18f) * dmgMult;
                createExplosion(tgtX, tgtY, Color.parseColor("#EF4444"), 8);
                if (targetSlotId > 0) damagePeerOnHost(targetSlotId, bDmg);
                else damagePlayer(bDmg, cause);
            }
            if (enemySoundEnabled) playSynthesizedWeaponSound(w, 0);
            return;
        }
        if (w == WEAPON_ELECTRIC) {
            if (Math.hypot(tgtX - bx, tgtY - by) <= 320f * dp) {
                lightningBolts.add(new LightningBolt(bx, by, tgtX, tgtY, dp));
                createExplosion(tgtX, tgtY, Color.parseColor("#38BDF8"), 7);
                if (targetSlotId > 0) damagePeerOnHost(targetSlotId, 17f * dmgMult);
                else damagePlayer(17f * dmgMult, cause);
                if (enemySoundEnabled) playSynthesizedElectricZap(1);
            }
            return;
        }

        // 3. MULTI-PELLET SHOTGUNS (Shotgun, AA-12, Double Barrel)
        if (w == WEAPON_SHOTGUN || w == ThriveRealWeaponPack.WEAPON_AA12 || w == ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL) {
            int pellets = (w == ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL) ? 7 : 5;
            float spread = (w == ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL) ? 0.52f : 0.40f;
            float bSpd = 9.0f * dp * spdMult;
            for (int i = 0; i < pellets; i++) {
                float a = targetAngle - spread * 0.5f + (spread * i / (pellets - 1));
                bullets.add(new Bullet(bx, by, (float) Math.cos(a) * bSpd, (float) Math.sin(a) * bSpd, 4.8f * dp, 8.5f * dmgMult, false, w, 46, cause));
            }
            spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#FB923C"), 8);
            if (enemySoundEnabled) playSynthesizedWeaponSound(w, 0);
            return;
        }

        // 4. FLAMETHROWER / ACID / CRYO STREAMS
        if (w == WEAPON_FLAMETHROWER || w == ThriveWeaponPack.WEAPON_ACID_SPRAYER || w == ThriveWeaponPack.WEAPON_CRYO_CANNON) {
            int cnt = (w == ThriveWeaponPack.WEAPON_CRYO_CANNON) ? 1 : 2;
            float fSpd = (w == ThriveWeaponPack.WEAPON_CRYO_CANNON ? 10.2f : 7.0f) * dp * spdMult;
            for (int i = 0; i < cnt; i++) {
                float fa = targetAngle + (float) ((Math.random() - 0.5) * 0.24f);
                bullets.add(new Bullet(bx, by, (float) Math.cos(fa) * fSpd, (float) Math.sin(fa) * fSpd, 7.0f * dp, 9.5f * dmgMult, false, w, 36, cause));
            }
            if (enemySoundEnabled) playSynthesizedWeaponSound(w, 0);
            return;
        }

        // 5. EXPLOSIVES, LAUNCHERS & GRAVITY ORB (Rocket, Grenade Launcher, Javelin, M202 FLASH, Gravity)
        if (w == WEAPON_ROCKET || w == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER || w == ThriveRealWeaponPack.WEAPON_JAVELIN
                || w == ThriveLegendWeaponPack.WEAPON_M202_FLASH || w == ThriveWeaponPack.WEAPON_GRAVITY_GUN) {
            float bSpd = (w == ThriveWeaponPack.WEAPON_GRAVITY_GUN ? 5.6f : (w == ThriveRealWeaponPack.WEAPON_JAVELIN ? 7.4f : 8.6f)) * dp * spdMult;
            int shots = (w == ThriveLegendWeaponPack.WEAPON_M202_FLASH) ? 2 : 1;
            for (int s = 0; s < shots; s++) {
                float off = (shots == 2) ? ((s == 0 ? -7f : 7f) * dp) : 0f;
                Bullet b = new Bullet(bx - sin * off, by + cos * off, cos * bSpd, sin * bSpd, 8.5f * dp, 24f * dmgMult, false, w, 105, cause);
                if (w == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER) b.bouncesLeft = 2;
                bullets.add(b);
            }
            spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#EF4444"), 9);
            if (enemySoundEnabled) playSynthesizedWeaponSound(w, 0);
            return;
        }

        // 6. SAWBLADE RICOCHET DISC
        if (w == ThriveWeaponPack.WEAPON_SAWBLADE) {
            float bSpd = 11.8f * dp * spdMult;
            Bullet saw = new Bullet(bx, by, cos * bSpd, sin * bSpd, 9.0f * dp, 18f * dmgMult, false, w, 105, cause);
            saw.bouncesLeft = 3;
            bullets.add(saw);
            spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#F43F5E"), 6);
            if (enemySoundEnabled) playSynthesizedWeaponSound(w, 0);
            return;
        }

        // 7. ALL REMAINING FIREARMS (Snipers, Barrett, Rifles, SMGs, Pistols, Crossbow, Plasma, Dual SMG, Burst)
        boolean isHeavySniper = (w == WEAPON_SNIPER || w == ThriveRealWeaponPack.WEAPON_BARRETT);
        boolean isBurst = (w == ThriveRealWeaponPack.WEAPON_M4A1 || w == ThriveWeaponPack.WEAPON_DUAL_SMG || w == ThriveRealWeaponPack.WEAPON_VECTOR);
        int shots = (w == ThriveRealWeaponPack.WEAPON_M4A1) ? 3 : (isBurst ? 2 : 1);
        float bSpd = (isHeavySniper ? 16.5f : (w == ThriveWeaponPack.WEAPON_PLASMA_RIFLE ? 8.8f : 11.2f)) * dp * spdMult;
        float dmg = (isHeavySniper ? 28f : (w == ThriveWeaponPack.WEAPON_CROSSBOW || w == ThriveRealWeaponPack.WEAPON_REVOLVER || w == ThriveLegendWeaponPack.WEAPON_M1_GARAND ? 19f : (isBurst ? 9.5f : 13.5f))) * dmgMult;
        for (int k = 0; k < shots; k++) {
            float sp = targetAngle + (float) ((Math.random() - 0.5) * (isHeavySniper ? 0.02f : 0.10f));
            float offBack = k * 10f * dp;
            bullets.add(new Bullet(bx - cos * offBack, by - sin * offBack, (float) Math.cos(sp) * bSpd, (float) Math.sin(sp) * bSpd,
                    isHeavySniper ? 6.2f * dp : 5.0f * dp, dmg, false, w, 92, cause));
        }
        if (isHeavySniper) laserBeams.add(new LaserBeam(bx, by, bx + cos * 580f * dp, by + sin * 580f * dp, Color.parseColor("#66EF4444")));
        spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#FDE047"), isHeavySniper ? 8 : 4);
        if (enemySoundEnabled) playSynthesizedWeaponSound(w, 0);
    }

    private void spawnEnemy() {
        // In Multiplayer, pick a random alive squad member (Host or any connected Friend 1..3) as spawn anchor
        int chosenSlot = 0;
        float anchorX = playerX, anchorY = playerY, anchorVX = playerVelX, anchorVY = playerVelY;
        if (isMultiplayer && isMpHost) {
            int[] aliveSlots = new int[4];
            int aliveCount = 0;
            if (!mpLocalDead) aliveSlots[aliveCount++] = 0;
            for (int s = 1; s <= 3; s++) {
                if (mpPlayers[s].connected && !mpPlayers[s].dead) {
                    aliveSlots[aliveCount++] = s;
                }
            }
            if (aliveCount > 0) {
                chosenSlot = aliveSlots[(int) (Math.random() * aliveCount)];
                if (chosenSlot > 0) {
                    RemotePlayer rp = mpPlayers[chosenSlot];
                    anchorX = rp.x; anchorY = rp.y;
                    anchorVX = rp.velX; anchorVY = rp.velY;
                }
            }
        }

        // 45% of spawns appear ahead/flanking the chosen player's running direction to prevent circle-kiting
        float spawnAngle;
        float pSpd = (float) Math.hypot(anchorVX, anchorVY);
        if (pSpd > 0.6f * dp && Math.random() < 0.45) {
            float runAngle = (float) Math.atan2(anchorVY, anchorVX);
            spawnAngle = runAngle + (float) ((Math.random() - 0.5) * 1.9);
        } else {
            spawnAngle = (float) (Math.random() * Math.PI * 2);
        }

        // Avoid spawning on top of another enemy
        float spawnDist = Math.max(screenW, screenH) * 0.72f;
        float ex = anchorX + (float) Math.cos(spawnAngle) * spawnDist;
        float ey = anchorY + (float) Math.sin(spawnAngle) * spawnDist;
        for (int tries = 0; tries < 5; tries++) {
            boolean crowded = false;
            for (Enemy other : enemies) {
                if (Math.hypot(ex - other.x, ey - other.y) < 160f * dp) { crowded = true; break; }
            }
            if (!crowded) break;
            spawnAngle += 0.9f;
            ex = anchorX + (float) Math.cos(spawnAngle) * spawnDist;
            ey = anchorY + (float) Math.sin(spawnAngle) * spawnDist;
        }

        float distFromCenter = (float) Math.hypot(ex, ey);
        if (distFromCenter > worldRadius - 45f * dp) {
            ex = (ex / distFromCenter) * (worldRadius - 55f * dp);
            ey = (ey / distFromCenter) * (worldRadius - 55f * dp);
        }

        float hpMult = getDifficultyEnemyHpMult();
        double roll = Math.random(), assassinChance = (currentDifficulty == 0) ? 0.18 : (currentDifficulty == 1 ? 0.24 : 0.28);
        int enemyClass;
        if (roll < assassinChance) enemyClass = ENEMY_KNIFE_RUSHER;
        else {
            int pool = (waveCounter < 3) ? 5 : 9;
            enemyClass = 1 + (int) (Math.random() * pool);
        }
        float[] radii = { 21f, 22.5f, 24f, 24.5f, 28f, 25f, 23f, 23.5f, 24f, 26.5f };
        float[] baseHps = { 45f, 55f, 78f, 88f, 135f, 95f, 65f, 75f, 82f, 115f };
        float radius = radii[enemyClass] * dp, hp = baseHps[enemyClass] * hpMult;
        float[] safeSpawn = pushOutOfObstacles(ex, ey, radius);

        Enemy spawned = new Enemy(safeSpawn[0], safeSpawn[1], radius, hp, computeEnemySpeed(enemyClass), enemyClass);
        spawned.netId = nextEnemyNetId++;
        spawned.targetSlotId = chosenSlot;
        enemies.add(spawned);
        waveCounter++;
    }

    private void ejectBrassShell(float x, float y, float angle, int color) {
        float ejectAngle = angle + (float) (Math.PI * 0.55f + (Math.random() - 0.5f) * 0.4f), spd = (2.0f + (float) Math.random() * 2.2f) * dp;
        shells.add(new ShellCasing(x, y, (float) Math.cos(ejectAngle) * spd, (float) Math.sin(ejectAngle) * spd, color));
    }

    private void performPlayerKnifeSlash() {
        weaponShotsUsed[0]++; playerSlashPhase = 1.0f; vibrateForWeapon(WEAPON_KNIFE);
        playSynthesizedWeaponSound(WEAPON_KNIFE, 0);
        float cos = (float) Math.cos(playerAngle), sin = (float) Math.sin(playerAngle);
        playerX += cos * 4.5f * dp; playerY += sin * 4.5f * dp;
        if (isSpaceMode) { playerVX += cos * 2.2f * dp; playerVY += sin * 2.2f * dp; }
        resolveEntityObstacleCollisions(true, null);

        float slashReach = getWeaponScopeDistance(WEAPON_KNIFE);
        for (int i = -4; i <= 4; i++) {
            float a = playerAngle + i * 0.16f;
            particles.add(new Particle(playerX + (float) Math.cos(a) * (playerRadius * 1.6f), playerY + (float) Math.sin(a) * (playerRadius * 1.6f),
                    (float) Math.cos(a) * 3.8f * dp, (float) Math.sin(a) * 3.8f * dp, 4.0f * dp, Color.parseColor("#38BDF8"), 10));
        }
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float dx = e.x - playerX, dy = e.y - playerY, dist = (float) Math.hypot(dx, dy);
            if (dist <= slashReach + e.radius) {
                float angleToEnemy = (float) Math.atan2(dy, dx);
                float angleDiff = (float) Math.atan2(Math.sin(angleToEnemy - playerAngle), Math.cos(angleToEnemy - playerAngle));
                if (Math.abs(angleDiff) <= 1.25f || dist <= playerRadius + e.radius + 18f * dp) {
                    float dmg = (e.type == ENEMY_KNIFE_RUSHER) ? 65f : 55f;
                    createExplosion(e.x, e.y, Color.parseColor("#38BDF8"), 9);
                    floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "SLASH -" + (int) dmg, Color.parseColor("#38BDF8")));
                    if (!isMultiplayer || isMpHost) {
                        if (dist > 1f) { e.x += (dx / dist) * 14f * dp; e.y += (dy / dist) * 14f * dp; resolveEntityObstacleCollisions(false, e); }
                    }
                    applyOrReportPlayerHit(i, e, dmg, 0);
                }
            }
        }
    }

    private void fireLaserBeam(float startX, float startY, float angle) {
        float maxDist = getWeaponScopeDistance(WEAPON_LASER), cos = (float) Math.cos(angle), sin = (float) Math.sin(angle), actualDist = maxDist;
        for (Obstacle ob : obstacles) {
            float ox = ob.x - startX, oy = ob.y - startY, proj = ox * cos + oy * sin;
            if (proj > 0 && proj < actualDist && Math.abs(-ox * sin + oy * cos) < ob.radius * 0.80f) actualDist = proj;
        }
        float endX = startX + cos * actualDist, endY = startY + sin * actualDist;
        laserBeams.add(new LaserBeam(startX, startY, endX, endY, Color.parseColor("#00F5D4")));
        createExplosion(endX, endY, Color.parseColor("#00F5D4"), 8);

        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float ex = e.x - startX, ey = e.y - startY, proj = ex * cos + ey * sin;
            if (proj > 0 && proj <= actualDist + e.radius && Math.abs(-ex * sin + ey * cos) <= e.radius + 8f * dp) {
                if (e.type == ENEMY_KNIFE_RUSHER && Math.hypot(e.x - playerX, e.y - playerY) <= assassinCloseShieldRadius) {
                    e.slashPhase = 1.0f; floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "USE KNIFE!", Color.parseColor("#FACC15"))); continue;
                }
                createExplosion(e.x, e.y, Color.parseColor("#00F5D4"), 7);
                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "-75 LASER", Color.parseColor("#00F5D4")));
                applyOrReportPlayerHit(i, e, 75f, 0);
            }
        }
    }

    private void fireElectricChain(float startX, float startY, float angle) {
        float scopeDist = getWeaponScopeDistance(WEAPON_ELECTRIC), curX = startX, curY = startY;
        List<Enemy> hitChain = new ArrayList<>();
        for (int hop = 0; hop < 4; hop++) {
            Enemy nearest = null; float minDist = (hop == 0) ? scopeDist : (220f * dp);
            for (Enemy e : enemies) {
                if (hitChain.contains(e)) continue;
                float d = (float) Math.hypot(e.x - curX, e.y - curY);
                if (d <= minDist) { minDist = d; nearest = e; }
            }
            if (nearest == null) break;
            lightningBolts.add(new LightningBolt(curX, curY, nearest.x, nearest.y, dp));
            hitChain.add(nearest); curX = nearest.x; curY = nearest.y;
        }
        playSynthesizedElectricZap(Math.max(1, hitChain.size()));
        if (hitChain.isEmpty()) {
            lightningBolts.add(new LightningBolt(startX, startY, startX + (float) Math.cos(angle) * 180f * dp, startY + (float) Math.sin(angle) * 180f * dp, dp));
            return;
        }
        for (int c = 0; c < hitChain.size(); c++) {
            Enemy target = hitChain.get(c); int idx = enemies.indexOf(target);
            if (idx == -1) continue;
            if (target.type == ENEMY_KNIFE_RUSHER && Math.hypot(target.x - playerX, target.y - playerY) <= assassinCloseShieldRadius) {
                target.slashPhase = 1.0f; floatingTexts.add(new FloatingText(target.x, target.y - target.radius, "USE KNIFE!", Color.parseColor("#FACC15"))); continue;
            }
            float dmg = Math.round(58f * Math.pow(0.82, c));
            createExplosion(target.x, target.y, Color.parseColor("#38BDF8"), 8);
            floatingTexts.add(new FloatingText(target.x, target.y - target.radius, "ZAP -" + (int) dmg, Color.parseColor("#7DD3FC")));
            applyOrReportPlayerHit(idx, target, dmg, 0);
        }
    }

    private void fireRailgunBeam(float startX, float startY, float angle) {
        float maxDist = getWeaponScopeDistance(ThriveWeaponPack.WEAPON_RAILGUN);
        float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
        float endX = startX + cos * maxDist, endY = startY + sin * maxDist;

        laserBeams.add(new LaserBeam(startX, startY, endX, endY, Color.parseColor("#38BDF8")));
        shockwaves.add(new Shockwave(startX, startY, 34f * dp, Color.parseColor("#38BDF8")));

        // Punches straight through obstacles with exit sparks
        for (Obstacle ob : obstacles) {
            float ox = ob.x - startX, oy = ob.y - startY, proj = ox * cos + oy * sin;
            if (proj > 0 && proj < maxDist && Math.abs(-ox * sin + oy * cos) < ob.radius * 0.85f) {
                createExplosion(startX + cos * proj, startY + sin * proj, Color.parseColor("#7DD3FC"), 6);
            }
        }

        // Hits every enemy along the beam line
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float ex = e.x - startX, ey = e.y - startY, proj = ex * cos + ey * sin;
            if (proj > 0 && proj <= maxDist + e.radius && Math.abs(-ex * sin + ey * cos) <= e.radius + 10f * dp) {
                if (e.type == ENEMY_KNIFE_RUSHER && Math.hypot(e.x - playerX, e.y - playerY) <= assassinCloseShieldRadius) {
                    e.slashPhase = 1.0f; floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "USE KNIFE!", Color.parseColor("#FACC15"))); continue;
                }
                shockwaves.add(new Shockwave(e.x, e.y, 44f * dp, Color.parseColor("#38BDF8")));
                createExplosion(e.x, e.y, Color.parseColor("#38BDF8"), 10);
                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "RAIL -170!", Color.parseColor("#38BDF8")));
                applyOrReportPlayerHit(i, e, 170f, 0);
            }
        }
    }

    private void triggerClusterExplosion(float gx, float gy) {
        float blastRadius = 105f * dp;
        shockwaves.add(new Shockwave(gx, gy, blastRadius, Color.parseColor("#84CC16")));
        createExplosion(gx, gy, Color.parseColor("#F97316"), 18);
        createExplosion(gx, gy, Color.parseColor("#FACC15"), 12);
        screenShake = Math.max(screenShake, 11f * dp);
        triggerVibration(55);
        playSynthesizedWeaponSound(99, 0);

        // 6 radial shrapnel fragments (queued safely until bullet loop finishes)
        for (int s = 0; s < 6; s++) {
            float a = (float) (s * (Math.PI * 2 / 6.0) + Math.random() * 0.25);
            float spd = 12.5f * dp;
            pendingBullets.add(new Bullet(gx, gy, (float) Math.cos(a) * spd, (float) Math.sin(a) * spd, 4.2f * dp, 28f, true, WEAPON_SHOTGUN, 18, ""));
        }
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float dist = (float) Math.hypot(e.x - gx, e.y - gy);
            if (dist <= blastRadius + e.radius) {
                if (e.type == ENEMY_KNIFE_RUSHER && Math.hypot(e.x - playerX, e.y - playerY) <= assassinCloseShieldRadius) {
                    e.slashPhase = 1.0f; floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "USE KNIFE!", Color.parseColor("#FACC15"))); continue;
                }
                int dmg = Math.round(110f * (1f - (dist / (blastRadius + e.radius)) * 0.4f));
                e.hp -= dmg;
                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "FRAG -" + dmg, Color.parseColor("#FACC15")));
                if (e.hp <= 0) handleEnemyDefeated(i, e);
            }
        }
    }

    private void performUrumiWhipSpin() {
        int idx = ThriveWeaponPack.getStatsIndex(ThriveLegendWeaponPack.WEAPON_URUMI);
        if (idx >= 0 && idx < weaponShotsUsed.length) weaponShotsUsed[idx]++;

        int swingDir = ThriveLegendWeaponPack.toggleUrumiSwingDir();
        playerSlashPhase = 1.0f;
        vibrateForWeapon(ThriveLegendWeaponPack.WEAPON_URUMI);
        ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, ThriveLegendWeaponPack.WEAPON_URUMI, swingDir, lastSoundTimeMs);

        float whipReach = getWeaponScopeDistance(ThriveLegendWeaponPack.WEAPON_URUMI);

        // Tangential razor-steel air glints sweeping in the active whip direction (no ground shockwave)
        for (int i = 0; i < 12; i++) {
            float a = playerAngle + (i * (float) (Math.PI * 2.0 / 12.0));
            float rPos = whipReach * (0.68f + (i % 3) * 0.11f);
            float tx = -(float) Math.sin(a) * swingDir;
            float ty = (float) Math.cos(a) * swingDir;
            particles.add(new Particle(playerX + (float) Math.cos(a) * rPos,
                    playerY + (float) Math.sin(a) * rPos,
                    tx * 5.2f * dp, ty * 5.2f * dp,
                    2.2f * dp, (i % 3 == 0) ? Color.WHITE : Color.parseColor("#CBD5E1"), 9));
        }

        // Slices incoming enemy bullets out of the air with bright steel parry sparks
        for (int i = bullets.size() - 1; i >= 0; i--) {
            Bullet eb = bullets.get(i);
            if (!eb.fromPlayer && Math.hypot(eb.x - playerX, eb.y - playerY) <= whipReach) {
                createExplosion(eb.x, eb.y, Color.parseColor("#F8FAFC"), 4);
                bullets.remove(i);
            }
        }

        // 360° Kalaripayattu flexible whip sweep — cleanly slashes Close Assassins & inflicts Bleed
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float dx = e.x - playerX, dy = e.y - playerY, dist = (float) Math.hypot(dx, dy);
            if (dist <= whipReach + e.radius) {
                createExplosion(e.x, e.y, Color.parseColor("#E2E8F0"), 6);
                createExplosion(e.x, e.y, Color.parseColor("#DC2626"), 5);
                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "SLASH -95", Color.parseColor("#F8FAFC")));
                if (!isMultiplayer || isMpHost) {
                    if (dist > 1f) { e.x += (dx / dist) * 12f * dp; e.y += (dy / dist) * 12f * dp; resolveEntityObstacleCollisions(false, e); }
                }
                applyOrReportPlayerHit(i, e, 95f, 4);
            }
        }
    }

    private void performHeavyHammerSlam() {
        // Cannot swing again while the hammer is flying through the air
        if (flyingHammer != null) return;

        int idx = ThriveWeaponPack.getStatsIndex(ThriveLegendWeaponPack.WEAPON_HAMMER);
        if (idx >= 0 && idx < weaponShotsUsed.length) weaponShotsUsed[idx]++;
        playerSlashPhase = 1.0f;

        // 11th kill swing (after 10 normal hammer kills): THROW THE FLYING HAMMER!
        if (hammerThrowCharged) {
            hammerThrowCharged = false;
            ThriveLegendWeaponPack.hammerThrowCharged = false;
            ThriveLegendWeaponPack.hammerInFlight = true;

            Enemy nearest = null;
            float bestD = Float.MAX_VALUE;
            for (Enemy e : enemies) {
                float d = (float) Math.hypot(e.x - playerX, e.y - playerY);
                if (d < bestD) { bestD = d; nearest = e; }
            }
            float startX = playerX + (float) Math.cos(playerAngle) * (playerRadius * 1.2f);
            float startY = playerY + (float) Math.sin(playerAngle) * (playerRadius * 1.2f);
            float fallbackX = playerX + (float) Math.cos(playerAngle) * (360f * dp);
            float fallbackY = playerY + (float) Math.sin(playerAngle) * (360f * dp);
            if (nearest != null) {
                playerAngle = (float) Math.atan2(nearest.y - playerY, nearest.x - playerX);
            }
            flyingHammer = new FlyingHammer(startX, startY, nearest, fallbackX, fallbackY);

            vibrateForWeapon(ThriveLegendWeaponPack.WEAPON_HAMMER);
            ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, ThriveLegendWeaponPack.WEAPON_HAMMER, 0, lastSoundTimeMs);
            floatingTexts.add(new FloatingText(playerX, playerY - playerRadius - 12f * dp, "HAMMER THROW!", Color.parseColor("#FDE047")));
            return;
        }

        // Normal Heavy Hammer Seismic Slam with Realistic Cracked Earth & Flying Mud Eruption
        screenShake = Math.max(screenShake, 12f * dp);
        vibrateForWeapon(ThriveLegendWeaponPack.WEAPON_HAMMER);
        ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, ThriveLegendWeaponPack.WEAPON_HAMMER, 0, lastSoundTimeMs);

        float cos = (float) Math.cos(playerAngle), sin = (float) Math.sin(playerAngle);
        float slamX = playerX + cos * (playerRadius * 2.2f);
        float slamY = playerY + sin * (playerRadius * 2.2f);
        float slamRadius = getWeaponScopeDistance(ThriveLegendWeaponPack.WEAPON_HAMMER);

        spawnRealisticHammerImpact(slamX, slamY, slamRadius);

        // Seismic crush + stun + knockback — crushes Close Assassins too!
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float dx = e.x - slamX, dy = e.y - slamY, dist = (float) Math.hypot(dx, dy);
            if (dist <= slamRadius + e.radius) {
                createExplosion(e.x, e.y, isSpaceMode ? Color.parseColor("#38BDF8") : Color.parseColor("#78350F"), 9);
                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "CRUSH -145!", Color.parseColor("#E2E8F0")));
                if (!isMultiplayer || isMpHost) {
                    float pdx = e.x - playerX, pdy = e.y - playerY, pDist = Math.max(1f, (float) Math.hypot(pdx, pdy));
                    e.x += (pdx / pDist) * 32f * dp; e.y += (pdy / pDist) * 32f * dp;
                    resolveEntityObstacleCollisions(false, e);
                }
                if (applyOrReportPlayerHit(i, e, 145f, 1)) {
                    registerHammerKill();
                }
            }
        }
    }

    private void registerHammerKill() {
        if (hammerThrowCharged) return;
        hammerKillCounter++;
        if (hammerKillCounter >= 10) {
            hammerKillCounter = 0;
            hammerThrowCharged = true;
            ThriveLegendWeaponPack.hammerThrowCharged = true;
            shockwaves.add(new Shockwave(playerX, playerY, 82f * dp, Color.parseColor("#FACC15")));
            createExplosion(playerX, playerY, Color.parseColor("#F59E0B"), 14);
            floatingTexts.add(new FloatingText(playerX, playerY - playerRadius - 14f * dp, "FLYING HAMMER READY!", Color.parseColor("#FDE047")));
            triggerVibration(55);
            playBeep(ToneGenerator.TONE_PROP_ACK, 65);
        }
    }

    private void spawnRealisticHammerImpact(float ix, float iy, float radius) {
        // SPACE MODE: Release expanding Gravity Waves + cosmic energy sparks (zero mud/ground cracks)
        if (isSpaceMode) {
            GroundCrater gw = new GroundCrater(ix, iy, radius, true, false);
            gw.life = 48;
            gw.maxLife = 48;
            groundCraters.add(gw);

            int[] waveSparkCols = {
                    Color.parseColor("#38BDF8"), Color.parseColor("#818CF8"),
                    Color.parseColor("#C084FC"), Color.parseColor("#E0F2FE")
            };
            for (int i = 0; i < 24; i++) {
                float a = (float) (i * (Math.PI * 2.0 / 24.0) + (Math.random() - 0.5) * 0.22);
                float spd = (2.8f + (float) Math.random() * 5.2f) * dp;
                // Add slight tangential swirl to mimic spacetime frame-dragging
                float vx = (float) (Math.cos(a) * spd - Math.sin(a) * spd * 0.25f);
                float vy = (float) (Math.sin(a) * spd + Math.cos(a) * spd * 0.25f);
                particles.add(new Particle(
                        ix + (float) Math.cos(a) * 10f * dp,
                        iy + (float) Math.sin(a) * 10f * dp,
                        vx, vy,
                        (2.2f + (float) Math.random() * 2.6f) * dp,
                        waveSparkCols[i % waveSparkCols.length],
                        20 + (int) (Math.random() * 14)));
            }
            return;
        }

        // LIGHT & DARK MODES: Cracked-earth crater + 3D arcing mud & soil dust (unchanged)
        groundCraters.add(new GroundCrater(ix, iy, radius, false, isMoonlightMode));

        int[] earthMudCols = isMoonlightMode
                ? new int[]{ 0xFF1F1A17, 0xFF332922, 0xFF473A2F, 0xFF1E332A, 0xFF475569 }
                : new int[]{ 0xFF3B2412, 0xFF54351C, 0xFF6B4423, 0xFF3F6212, 0xFF57534E };

        for (int i = 0; i < 34; i++) {
            float a = (float) (Math.random() * Math.PI * 2);
            float spd = (1.6f + (float) Math.random() * 5.6f) * dp;
            float vz = (4.2f + (float) Math.random() * 5.2f) * dp;
            float sz = (2.8f + (float) Math.random() * 4.8f) * dp;
            int col = earthMudCols[i % earthMudCols.length];
            mudClods.add(new MudClod(
                    ix + (float) Math.cos(a) * (6f + (float) Math.random() * 14f) * dp,
                    iy + (float) Math.sin(a) * (6f + (float) Math.random() * 14f) * dp,
                    (float) Math.cos(a) * spd, (float) Math.sin(a) * spd,
                    vz, sz, col, 38 + (int) (Math.random() * 24)));
        }

        int dustCol = isMoonlightMode ? Color.parseColor("#334155") : Color.parseColor("#785A3C");
        for (int i = 0; i < 16; i++) {
            float a = (float) (i * (Math.PI * 2 / 16.0) + Math.random() * 0.25);
            float sp = (2.8f + (float) Math.random() * 3.2f) * dp;
            particles.add(new Particle(ix + (float) Math.cos(a) * 14f * dp, iy + (float) Math.sin(a) * 14f * dp,
                    (float) Math.cos(a) * sp, (float) Math.sin(a) * sp, (6.5f + (float) Math.random() * 4.5f) * dp, dustCol, 22));
        }
    }

    private void performBattleAxeCleave() {
        int idx = ThriveWeaponPack.getStatsIndex(ThriveLegendWeaponPack.WEAPON_AXE);
        if (idx >= 0 && idx < weaponShotsUsed.length) weaponShotsUsed[idx]++;
        playerSlashPhase = 1.0f;
        screenShake = Math.max(screenShake, 5.5f * dp);
        vibrateForWeapon(ThriveLegendWeaponPack.WEAPON_AXE);
        ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, ThriveLegendWeaponPack.WEAPON_AXE, 0, lastSoundTimeMs);

        float axeReach = getWeaponScopeDistance(ThriveLegendWeaponPack.WEAPON_AXE);
        for (int i = -5; i <= 5; i++) {
            float a = playerAngle + i * 0.20f;
            particles.add(new Particle(playerX + (float) Math.cos(a) * (playerRadius * 2.1f),
                    playerY + (float) Math.sin(a) * (playerRadius * 2.1f),
                    (float) Math.cos(a) * 4.5f * dp, (float) Math.sin(a) * 4.5f * dp,
                    4.2f * dp, Color.parseColor("#EF4444"), 11));
        }

        // Wide brutal cleave + deep Bleed DoT — cleaves Close Assassins!
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float dx = e.x - playerX, dy = e.y - playerY, dist = (float) Math.hypot(dx, dy);
            if (dist <= axeReach + e.radius) {
                float aToE = (float) Math.atan2(dy, dx);
                float aDiff = (float) Math.atan2(Math.sin(aToE - playerAngle), Math.cos(aToE - playerAngle));
                if (Math.abs(aDiff) <= 1.25f || dist <= playerRadius + e.radius + 20f * dp) {
                    createExplosion(e.x, e.y, Color.parseColor("#DC2626"), 11);
                    floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "CLEAVE -125", Color.parseColor("#EF4444")));
                    if (!isMultiplayer || isMpHost) {
                        if (dist > 1f) { e.x += (dx / dist) * 20f * dp; e.y += (dy / dist) * 20f * dp; resolveEntityObstacleCollisions(false, e); }
                    }
                    applyOrReportPlayerHit(i, e, 125f, 4);
                }
            }
        }
    }

    private void performWarScytheSweep() {
        int idx = ThriveWeaponPack.getStatsIndex(ThriveLegendWeaponPack.WEAPON_SCYTHE);
        if (idx >= 0 && idx < weaponShotsUsed.length) weaponShotsUsed[idx]++;
        playerSlashPhase = 1.0f;
        vibrateForWeapon(ThriveLegendWeaponPack.WEAPON_SCYTHE);
        ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, ThriveLegendWeaponPack.WEAPON_SCYTHE, 0, lastSoundTimeMs);

        float scytheReach = getWeaponScopeDistance(ThriveLegendWeaponPack.WEAPON_SCYTHE);
        for (int i = -6; i <= 6; i++) {
            float a = playerAngle + i * 0.21f;
            particles.add(new Particle(playerX + (float) Math.cos(a) * (scytheReach * 0.82f),
                    playerY + (float) Math.sin(a) * (scytheReach * 0.82f),
                    -(float) Math.cos(a) * 2.5f * dp, -(float) Math.sin(a) * 2.5f * dp,
                    4.0f * dp, (i % 2 == 0) ? Color.parseColor("#C084FC") : Color.WHITE, 12));
        }

        // Long curved hook pull + low-HP execute + +5 HP lifesteal per kill — kills Close Assassins!
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float dx = e.x - playerX, dy = e.y - playerY, dist = (float) Math.hypot(dx, dy);
            if (dist <= scytheReach + e.radius) {
                float aToE = (float) Math.atan2(dy, dx);
                float aDiff = (float) Math.atan2(Math.sin(aToE - playerAngle), Math.cos(aToE - playerAngle));
                if (Math.abs(aDiff) <= 1.38f || dist <= playerRadius + e.radius + 22f * dp) {
                    boolean execute = (e.hp / Math.max(1f, e.maxHp)) <= 0.35f;
                    float dmg = execute ? (e.hp + 10f) : 105f;
                    createExplosion(e.x, e.y, Color.parseColor("#A855F7"), 10);
                    floatingTexts.add(new FloatingText(e.x, e.y - e.radius, execute ? "REAPED!" : "REAP -105", Color.parseColor("#C084FC")));
                    if (applyOrReportPlayerHit(i, e, dmg, 0)) {
                        playerHP = Math.min(maxHP, playerHP + 5f);
                        floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "+5 HP", Color.parseColor("#4ADE80")));
                        registerScytheKill();
                    }
                }
            }
        }
    }

    private void registerScytheKill() {
        scytheKillCounter++;
        if (scytheKillCounter % 5 == 0) {
            ThriveLegendWeaponPack.triggerScytheRedGlow(System.currentTimeMillis());
            shockwaves.add(new Shockwave(playerX, playerY, 85f * dp, Color.parseColor("#EF4444")));
            createExplosion(playerX, playerY, Color.parseColor("#DC2626"), 14);
            floatingTexts.add(new FloatingText(playerX, playerY - playerRadius - 14f * dp, "CRIMSON REAPER!", Color.parseColor("#EF4444")));
            triggerVibration(55);
        }
    }

    private void triggerFlashNapalmBlast(float fx, float fy) {
        float blastRadius = 112f * dp;
        shockwaves.add(new Shockwave(fx, fy, blastRadius, Color.parseColor("#F97316")));
        createExplosion(fx, fy, Color.parseColor("#EF4444"), 20);
        createExplosion(fx, fy, Color.parseColor("#FDE047"), 14);
        screenShake = Math.max(screenShake, 12f * dp);
        triggerVibration(55);
        playSynthesizedWeaponSound(99, 0);

        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float dist = (float) Math.hypot(e.x - fx, e.y - fy);
            if (dist <= blastRadius + e.radius) {
                if (e.type == ENEMY_KNIFE_RUSHER && Math.hypot(e.x - playerX, e.y - playerY) <= assassinCloseShieldRadius) {
                    e.slashPhase = 1.0f; floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "USE MELEE!", Color.parseColor("#FACC15"))); continue;
                }
                int dmg = Math.round(105f * (1f - (dist / (blastRadius + e.radius)) * 0.38f));
                e.hp -= dmg;
                e.burnTicks = Math.min(260, e.burnTicks + 170);
                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "NAPALM -" + dmg, Color.parseColor("#FB923C")));
                if (e.hp <= 0) handleEnemyDefeated(i, e);
            }
        }
    }

    // statusFlag: 0 = none, 1 = freeze/stun, 2 = poison, 3 = burn, 4 = bleed
    private boolean applyOrReportPlayerHit(int enemyIndex, Enemy e, float dmg, int statusFlag) {
        if (isMultiplayer && !isMpHost) {
            if (p2pManager != null && e.netId > 0 && dmg > 0f) {
                p2pManager.sendToPeer(0, "CH|" + e.netId + "|" + Math.max(1, Math.round(dmg)) + "|" + statusFlag);
            }
            // Instant local HP bar dip while Host processes the kill
            e.hp = Math.max(1f, e.hp - dmg);
            return false;
        }
        e.hp -= dmg;
        if (statusFlag == 1) e.freezeTicks = Math.max(e.freezeTicks, 120);
        else if (statusFlag == 2) { e.poisonTicks = Math.min(240, e.poisonTicks + 140); e.poisonDmgPerTick = 0.40f; }
        else if (statusFlag == 3) e.burnTicks = Math.min(240, e.burnTicks + 120);
        else if (statusFlag == 4) e.bleedTicks = Math.min(240, e.bleedTicks + 140);
        if (e.hp <= 0) {
            handleEnemyDefeated(enemyIndex, e);
            return true;
        }
        return false;
    }

    private void applyClientHitOnHost(int peerId, int enemyNetId, float dmg, int statusFlag) {
        if (!isMultiplayer || !isMpHost || peerId < 1 || peerId > 3) return;
        RemotePlayer rp = mpPlayers[peerId];
        if (!rp.connected || rp.dead) return;
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            if (e.netId == enemyNetId) {
                e.hp -= dmg;
                if (statusFlag == 1) e.freezeTicks = Math.max(e.freezeTicks, 120);
                else if (statusFlag == 2) { e.poisonTicks = Math.min(240, e.poisonTicks + 140); e.poisonDmgPerTick = 0.40f; }
                else if (statusFlag == 3) e.burnTicks = Math.min(240, e.burnTicks + 120);
                else if (statusFlag == 4) e.bleedTicks = Math.min(240, e.bleedTicks + 140);
                createExplosion(e.x, e.y, Color.parseColor("#38BDF8"), 5);
                if (e.hp <= 0) {
                    handleEnemyDefeatedBy(i, e, peerId);
                    if (rp.weapon == ThriveLegendWeaponPack.WEAPON_SCYTHE) rp.hp = Math.min(maxHP, rp.hp + 5f);
                }
                break;
            }
        }
    }

    private void damagePeerOnHost(int slotId, float amount) {
        if (!isMultiplayer || !isMpHost || slotId < 1 || slotId > 3) return;
        RemotePlayer rp = mpPlayers[slotId];
        long now = System.currentTimeMillis();
        if (!rp.connected || rp.dead || now < rp.spawnProtectUntilMs) return;

        rp.lastDamageTime = now;
        float rem = amount;
        if (rp.shield > 0f) {
            if (rp.shield >= rem) { rp.shield -= rem; rem = 0f; }
            else { rem -= rp.shield; rp.shield = 0f; }
        }
        rp.hp -= rem;
        createExplosion(rp.x, rp.y, Color.parseColor("#38BDF8"), 5);
        if (rp.hp <= 0f) {
            rp.hp = 0f; rp.shield = 0f; rp.dead = true;
            rp.deaths++;
            rp.respawnUntilMs = now + MP_RESPAWN_DELAY_MS;
            createExplosion(rp.x, rp.y, Color.parseColor("#EF4444"), 18);
            floatingTexts.add(new FloatingText(rp.x, rp.y - playerRadius, rp.name + " DOWN 5s", Color.parseColor("#FB7185")));
            checkAllSquadDownOnHost();
        }
    }

    private void checkAllSquadDownOnHost() {
        if (!isMultiplayer || !isMpHost || mpMatchEnded) return;
        if (!mpLocalDead) return;
        for (int s = 1; s <= 3; s++) {
            if (mpPlayers[s].connected && !mpPlayers[s].dead) return;
        }
        broadcastAndFinishMultiplayerMatch();
    }

    private void broadcastAndFinishMultiplayerMatch() {
        if (mpMatchEnded) return;
        mpPlayers[0].score = score; mpPlayers[0].kills = killsThisGame; mpPlayers[0].deaths = deathsThisGame;
        mpPlayers[0].name = myPlayerName; mpPlayers[0].connected = true;
        StringBuilder sb = new StringBuilder("END|");
        for (int s = 0; s < 4; s++) {
            if (s > 0) sb.append(';');
            RemotePlayer rp = mpPlayers[s];
            sb.append(rp.connected ? 1 : 0).append(',').append(rp.name).append(',')
                    .append(rp.score).append(',').append(rp.kills).append(',').append(rp.deaths);
        }
        if (p2pManager != null) { p2pManager.broadcast(sb.toString()); p2pManager.broadcast(sb.toString()); }
        finishMultiplayerMatchFromArrays();
    }

    private void finishMultiplayerMatchFromArrays() {
        if (mpMatchEnded) return;
        mpMatchEnded = true; playing = false; gameOver = true; isShooting = false;
        aimPointerId = -1; movePointerId = -1;
        String[] names = new String[4]; int[] scs = new int[4]; int[] kls = new int[4]; int[] dths = new int[4]; boolean[] act = new boolean[4];
        for (int s = 0; s < 4; s++) {
            act[s] = mpPlayers[s].connected; names[s] = mpPlayers[s].name;
            scs[s] = (s == myMpSlotId) ? score : mpPlayers[s].score;
            kls[s] = (s == myMpSlotId) ? killsThisGame : mpPlayers[s].kills;
            dths[s] = (s == myMpSlotId) ? deathsThisGame : mpPlayers[s].deaths;
        }
        if (mpListener != null) post(() -> mpListener.onMultiplayerMatchEnded(names, scs, kls, dths, act, myMpSlotId));
    }

    private void reportClientAoEHit(float cx, float cy, float blastRadius, float baseDmg, float falloff, int statusFlag, boolean checkAssassin) {
        shockwaves.add(new Shockwave(cx, cy, blastRadius, Color.parseColor("#F97316")));
        createExplosion(cx, cy, Color.parseColor("#F97316"), 18);
        createExplosion(cx, cy, Color.parseColor("#FDE047"), 12);
        screenShake = Math.max(screenShake, 10f * dp);
        triggerVibration(50);
        playSynthesizedWeaponSound(99, 0);

        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float dist = (float) Math.hypot(e.x - cx, e.y - cy);
            if (dist <= blastRadius + e.radius) {
                if (checkAssassin && e.type == ENEMY_KNIFE_RUSHER && Math.hypot(e.x - playerX, e.y - playerY) <= assassinCloseShieldRadius) {
                    e.slashPhase = 1.0f;
                    floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "USE MELEE!", Color.parseColor("#FACC15")));
                    continue;
                }
                int dmg = Math.round(baseDmg * (1f - (dist / (blastRadius + e.radius)) * falloff));
                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "-" + dmg, Color.parseColor("#FBBF24")));
                applyOrReportPlayerHit(i, e, dmg, statusFlag);
            }
        }
    }

    private void firePlayerWeapon() {
        if (isMultiplayer && p2pManager != null) {
            float gLen = playerRadius * 2.05f, gOff = playerRadius * 0.36f;
            float c = (float) Math.cos(playerAngle), s = (float) Math.sin(playerAngle);
            float fbx = playerX + c * gLen - s * gOff, fby = playerY + s * gLen + c * gOff;
            if (isMpHost) p2pManager.broadcast("PS|0|" + currentWeapon + "|" + Math.round(fbx / dp) + "|" + Math.round(fby / dp) + "|" + Math.round(playerAngle * 100f));
            else p2pManager.sendToPeer(0, "CF|" + currentWeapon + "|" + Math.round(fbx / dp) + "|" + Math.round(fby / dp) + "|" + Math.round(playerAngle * 100f));
        }
        if (currentWeapon == WEAPON_KNIFE) { performPlayerKnifeSlash(); return; }
        if (currentWeapon == ThriveRealWeaponPack.WEAPON_KATANA) { performKatanaDashSlash(); return; }
        if (currentWeapon == ThriveLegendWeaponPack.WEAPON_URUMI) { performUrumiWhipSpin(); return; }
        if (currentWeapon == ThriveLegendWeaponPack.WEAPON_HAMMER) { performHeavyHammerSlam(); return; }
        if (currentWeapon == ThriveLegendWeaponPack.WEAPON_AXE) { performBattleAxeCleave(); return; }
        if (currentWeapon == ThriveLegendWeaponPack.WEAPON_SCYTHE) { performWarScytheSweep(); return; }
        int statIdx = ThriveWeaponPack.getStatsIndex(currentWeapon);
        if (statIdx >= 0 && statIdx < weaponShotsUsed.length) {
            weaponShotsUsed[statIdx] += (currentWeapon == WEAPON_SHOTGUN) ? 6
                    : (currentWeapon == ThriveRealWeaponPack.WEAPON_AA12 ? 5
                    : (currentWeapon == ThriveRealWeaponPack.WEAPON_M4A1 ? 3
                    : (currentWeapon == ThriveWeaponPack.WEAPON_DUAL_SMG || currentWeapon == ThriveRealWeaponPack.WEAPON_VECTOR ? 2 : 1)));
        }

        if (currentWeapon == WEAPON_SNIPER) {
            autoAimSniperTarget = findAutoAimSniperTarget();
            if (autoAimSniperTarget != null) playerAngle = (float) Math.atan2(autoAimSniperTarget.y - playerY, autoAimSniperTarget.x - playerX);
        }

        float gunLength = playerRadius * 2.05f, gunOffsetRight = playerRadius * 0.36f;
        float cos = (float) Math.cos(playerAngle), sin = (float) Math.sin(playerAngle);
        float bx = playerX + cos * gunLength - sin * gunOffsetRight, by = playerY + sin * gunLength + cos * gunOffsetRight;
        float breechX = playerX + cos * (playerRadius * 0.8f) - sin * gunOffsetRight, breechY = playerY + sin * (playerRadius * 0.8f) + cos * gunOffsetRight;

        vibrateForWeapon(currentWeapon);

        if (currentWeapon == WEAPON_EAGLE) {
            float bSpeed = 16.5f * dp;
            bullets.add(new Bullet(bx, by, cos * bSpeed, sin * bSpeed, 5f * dp, 32f, true, WEAPON_EAGLE, 75, ""));
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#FDE047"), 5);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#FACC15"));
            playerRecoilOffset = 4.5f * dp;
            if (isSpaceMode) { playerVX -= cos * 0.6f * dp; playerVY -= sin * 0.6f * dp; }
            screenShake = Math.max(screenShake, 2.2f * dp);
            playSynthesizedWeaponSound(WEAPON_EAGLE, 0);
        } else if (currentWeapon == WEAPON_MACHINE_GUN) {
            float spreadAngle = playerAngle + (float) ((Math.random() - 0.5) * 0.14f), bSpeed = 18.5f * dp;
            bullets.add(new Bullet(bx, by, (float) Math.cos(spreadAngle) * bSpeed, (float) Math.sin(spreadAngle) * bSpeed, 4.2f * dp, 19f, true, WEAPON_MACHINE_GUN, 65, ""));
            spawnMuzzleFlash(bx, by, spreadAngle, Color.parseColor("#38BDF8"), 4);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#FBBF24"));
            playerRecoilOffset = 3.2f * dp;
            if (isSpaceMode) { playerVX -= cos * 0.45f * dp; playerVY -= sin * 0.45f * dp; }
            screenShake = Math.max(screenShake, 2.8f * dp);
            playSynthesizedWeaponSound(WEAPON_MACHINE_GUN, 0);
        } else if (currentWeapon == WEAPON_SHOTGUN) {
            for (int i = 0; i < 6; i++) {
                float pAngle = playerAngle - 0.26f + (0.52f * i / 5f) + (float) ((Math.random() - 0.5) * 0.05f), bSpeed = (14.0f + (float) Math.random() * 2.5f) * dp;
                bullets.add(new Bullet(bx, by, (float) Math.cos(pAngle) * bSpeed, (float) Math.sin(pAngle) * bSpeed, 4.5f * dp, 22f, true, WEAPON_SHOTGUN, 22, ""));
            }
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#FB923C"), 11);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#EF4444"));
            playerX -= cos * 4.5f * dp; playerY -= sin * 4.5f * dp;
            if (isSpaceMode) { playerVX -= cos * 2.4f * dp; playerVY -= sin * 2.4f * dp; }
            resolveEntityObstacleCollisions(true, null);
            playerRecoilOffset = 7.5f * dp; screenShake = Math.max(screenShake, 6.8f * dp);
            playSynthesizedWeaponSound(WEAPON_SHOTGUN, 0);
        } else if (currentWeapon == WEAPON_ROCKET) {
            float bSpeed = 11.0f * dp;
            bullets.add(new Bullet(bx, by, cos * bSpeed, sin * bSpeed, 8.5f * dp, 125f, true, WEAPON_ROCKET, 95, ""));
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#EF4444"), 13);
            spawnMuzzleFlash(playerX - cos * playerRadius * 1.4f - sin * gunOffsetRight,
                    playerY - sin * playerRadius * 1.4f + cos * gunOffsetRight, playerAngle + (float) Math.PI, Color.parseColor("#CBD5E1"), 8);
            if (isSpaceMode) { playerVX -= cos * 3.0f * dp; playerVY -= sin * 3.0f * dp; }
            playerRecoilOffset = 9.0f * dp; screenShake = Math.max(screenShake, 9.0f * dp);
            playSynthesizedWeaponSound(WEAPON_ROCKET, 0);
        } else if (currentWeapon == WEAPON_FLAMETHROWER) {
            for (int i = 0; i < 2; i++) {
                float fAngle = playerAngle + (float) ((Math.random() - 0.5) * 0.34f), fSpeed = (7.2f + (float) Math.random() * 2.8f) * dp;
                bullets.add(new Bullet(bx, by, (float) Math.cos(fAngle) * fSpeed, (float) Math.sin(fAngle) * fSpeed, 7f * dp, 14f, true, WEAPON_FLAMETHROWER, 28, ""));
            }
            playerRecoilOffset = 1.5f * dp;
            playSynthesizedWeaponSound(WEAPON_FLAMETHROWER, 0);
        } else if (currentWeapon == WEAPON_SNIPER) {
            float bSpeed = 30.0f * dp;
            bullets.add(new Bullet(bx, by, cos * bSpeed, sin * bSpeed, 6.2f * dp, 220f, true, WEAPON_SNIPER, 65, ""));
            laserBeams.add(new LaserBeam(bx, by, bx + cos * 680f * dp, by + sin * 680f * dp, Color.parseColor("#88EF4444")));
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#FDE047"), 14);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#FACC15"));
            playerX -= cos * 6.0f * dp; playerY -= sin * 6.0f * dp;
            if (isSpaceMode) { playerVX -= cos * 3.2f * dp; playerVY -= sin * 3.2f * dp; }
            resolveEntityObstacleCollisions(true, null);
            playerRecoilOffset = 10.0f * dp; screenShake = Math.max(screenShake, 11.0f * dp);
            playSynthesizedWeaponSound(WEAPON_SNIPER, 0);
        } else if (currentWeapon == WEAPON_LASER) {
            fireLaserBeam(bx, by, playerAngle);
            playerRecoilOffset = 3.5f * dp; screenShake = Math.max(screenShake, 3.5f * dp);
            playSynthesizedWeaponSound(WEAPON_LASER, 0);
        } else if (currentWeapon == WEAPON_ELECTRIC) {
            fireElectricChain(bx, by, playerAngle);
            playerRecoilOffset = 4.0f * dp; screenShake = Math.max(screenShake, 4.5f * dp);
        } else if (currentWeapon == ThriveWeaponPack.WEAPON_MINIGUN) {
            float altOffset = (Math.random() < 0.5 ? -3.5f : 3.5f) * dp;
            float mbx = bx - sin * altOffset, mby = by + cos * altOffset;
            float spreadAngle = playerAngle + (float) ((Math.random() - 0.5) * 0.20f), bSpeed = 19.5f * dp;
            bullets.add(new Bullet(mbx, mby, (float) Math.cos(spreadAngle) * bSpeed, (float) Math.sin(spreadAngle) * bSpeed, 4.4f * dp, 24f, true, ThriveWeaponPack.WEAPON_MINIGUN, 60, ""));
            spawnMuzzleFlash(mbx, mby, spreadAngle, Color.parseColor("#F59E0B"), 4);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#F59E0B"));
            playerRecoilOffset = 3.6f * dp;
            if (isSpaceMode) { playerVX -= cos * 0.7f * dp; playerVY -= sin * 0.7f * dp; }
            screenShake = Math.max(screenShake, 3.4f * dp);
            playSynthesizedWeaponSound(ThriveWeaponPack.WEAPON_MINIGUN, 0);
        } else if (currentWeapon == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER) {
            float bSpeed = 12.2f * dp;
            Bullet g = new Bullet(bx, by, cos * bSpeed, sin * bSpeed, 7.5f * dp, 110f, true, ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER, 68, "");
            g.bouncesLeft = 2;
            bullets.add(g);
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#84CC16"), 8);
            playerRecoilOffset = 6.5f * dp; screenShake = Math.max(screenShake, 5.5f * dp);
            playSynthesizedWeaponSound(ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER, 0);
        } else if (currentWeapon == ThriveWeaponPack.WEAPON_CROSSBOW) {
            float bSpeed = 24.0f * dp;
            Bullet bolt = new Bullet(bx, by, cos * bSpeed, sin * bSpeed, 5.4f * dp, 115f, true, ThriveWeaponPack.WEAPON_CROSSBOW, 58, "");
            bolt.piercedEnemies = new ArrayList<>();
            bullets.add(bolt);
            playerRecoilOffset = 3.5f * dp;
            playSynthesizedWeaponSound(ThriveWeaponPack.WEAPON_CROSSBOW, 0);
        } else if (currentWeapon == ThriveWeaponPack.WEAPON_RAILGUN) {
            fireRailgunBeam(bx, by, playerAngle);
            playerX -= cos * 5.5f * dp; playerY -= sin * 5.5f * dp;
            if (isSpaceMode) { playerVX -= cos * 3.0f * dp; playerVY -= sin * 3.0f * dp; }
            resolveEntityObstacleCollisions(true, null);
            playerRecoilOffset = 9.5f * dp; screenShake = Math.max(screenShake, 10.5f * dp);
            playSynthesizedWeaponSound(ThriveWeaponPack.WEAPON_RAILGUN, 0);
        } else if (currentWeapon == ThriveWeaponPack.WEAPON_CRYO_CANNON) {
            float fAngle = playerAngle + (float) ((Math.random() - 0.5) * 0.16f), bSpeed = 11.8f * dp;
            bullets.add(new Bullet(bx, by, (float) Math.cos(fAngle) * bSpeed, (float) Math.sin(fAngle) * bSpeed, 7.0f * dp, 26f, true, ThriveWeaponPack.WEAPON_CRYO_CANNON, 44, ""));
            spawnMuzzleFlash(bx, by, fAngle, Color.parseColor("#67E8F9"), 5);
            playerRecoilOffset = 2.5f * dp;
            playSynthesizedWeaponSound(ThriveWeaponPack.WEAPON_CRYO_CANNON, 0);
        } else if (currentWeapon == ThriveWeaponPack.WEAPON_PLASMA_RIFLE) {
            float bSpeed = 10.8f * dp;
            bullets.add(new Bullet(bx, by, cos * bSpeed, sin * bSpeed, 6.8f * dp, 62f, true, ThriveWeaponPack.WEAPON_PLASMA_RIFLE, 88, ""));
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#E879F9"), 6);
            playerRecoilOffset = 4.0f * dp; screenShake = Math.max(screenShake, 3.0f * dp);
            playSynthesizedWeaponSound(ThriveWeaponPack.WEAPON_PLASMA_RIFLE, 0);
        } else if (currentWeapon == ThriveWeaponPack.WEAPON_ACID_SPRAYER) {
            for (int i = 0; i < 2; i++) {
                float aAngle = playerAngle + (float) ((Math.random() - 0.5) * 0.30f), aSpeed = (7.8f + (float) Math.random() * 2.5f) * dp;
                bullets.add(new Bullet(bx, by, (float) Math.cos(aAngle) * aSpeed, (float) Math.sin(aAngle) * aSpeed, 6.5f * dp, 16f, true, ThriveWeaponPack.WEAPON_ACID_SPRAYER, 34, ""));
            }
            playerRecoilOffset = 1.8f * dp;
            playSynthesizedWeaponSound(ThriveWeaponPack.WEAPON_ACID_SPRAYER, 0);
        } else if (currentWeapon == ThriveWeaponPack.WEAPON_SAWBLADE) {
            float bSpeed = 15.5f * dp;
            Bullet saw = new Bullet(bx, by, cos * bSpeed, sin * bSpeed, 9.2f * dp, 85f, true, ThriveWeaponPack.WEAPON_SAWBLADE, 115, "");
            saw.bouncesLeft = 4;
            saw.piercedEnemies = new ArrayList<>();
            bullets.add(saw);
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#F43F5E"), 6);
            playerRecoilOffset = 5.0f * dp; screenShake = Math.max(screenShake, 4.0f * dp);
            playSynthesizedWeaponSound(ThriveWeaponPack.WEAPON_SAWBLADE, 0);
        } else if (currentWeapon == ThriveWeaponPack.WEAPON_GRAVITY_GUN) {
            float bSpeed = 5.4f * dp;
            bullets.add(new Bullet(bx, by, cos * bSpeed, sin * bSpeed, 9.5f * dp, 85f, true, ThriveWeaponPack.WEAPON_GRAVITY_GUN, 105, ""));
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#A855F7"), 9);
            playerRecoilOffset = 6.8f * dp; screenShake = Math.max(screenShake, 6.0f * dp);
            playSynthesizedWeaponSound(ThriveWeaponPack.WEAPON_GRAVITY_GUN, 0);
        } else if (currentWeapon == ThriveWeaponPack.WEAPON_DUAL_SMG) {
            float bSpeed = 17.5f * dp;
            float off = playerRadius * 0.62f;
            for (int side = -1; side <= 1; side += 2) {
                float sx = playerX + cos * (playerRadius * 1.85f) - sin * (off * side);
                float sy = playerY + sin * (playerRadius * 1.85f) + cos * (off * side);
                float spAngle = playerAngle + (float) ((Math.random() - 0.5) * 0.14f);
                bullets.add(new Bullet(sx, sy, (float) Math.cos(spAngle) * bSpeed, (float) Math.sin(spAngle) * bSpeed, 3.8f * dp, 17f, true, ThriveWeaponPack.WEAPON_DUAL_SMG, 52, ""));
                spawnMuzzleFlash(sx, sy, spAngle, Color.parseColor("#FDE047"), 3);
            }
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#FACC15"));
            playerRecoilOffset = 2.6f * dp; screenShake = Math.max(screenShake, 2.0f * dp);
            playSynthesizedWeaponSound(ThriveWeaponPack.WEAPON_DUAL_SMG, 0);
        } else if (currentWeapon == ThriveRealWeaponPack.WEAPON_AK47) {
            float spread = playerAngle + (float) ((Math.random() - 0.5) * 0.08f), bSpeed = 19.5f * dp;
            bullets.add(new Bullet(bx, by, (float) Math.cos(spread) * bSpeed, (float) Math.sin(spread) * bSpeed, 4.8f * dp, 36f, true, ThriveRealWeaponPack.WEAPON_AK47, 72, ""));
            spawnMuzzleFlash(bx, by, spread, Color.parseColor("#F59E0B"), 6);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#D97706"));
            playerRecoilOffset = 5.0f * dp; screenShake = Math.max(screenShake, 3.6f * dp);
            playSynthesizedWeaponSound(ThriveRealWeaponPack.WEAPON_AK47, 0);
        } else if (currentWeapon == ThriveRealWeaponPack.WEAPON_M4A1) {
            float bSpeed = 20.5f * dp;
            for (int k = 0; k < 3; k++) {
                float sp = playerAngle + (float) ((Math.random() - 0.5) * 0.04f);
                float offBack = k * 14f * dp;
                bullets.add(new Bullet(bx - cos * offBack, by - sin * offBack, (float) Math.cos(sp) * bSpeed, (float) Math.sin(sp) * bSpeed, 4.2f * dp, 23f, true, ThriveRealWeaponPack.WEAPON_M4A1, 70, ""));
            }
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#38BDF8"), 7);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#FACC15"));
            playerRecoilOffset = 4.2f * dp; screenShake = Math.max(screenShake, 3.0f * dp);
            playSynthesizedWeaponSound(ThriveRealWeaponPack.WEAPON_M4A1, 0);
        } else if (currentWeapon == ThriveRealWeaponPack.WEAPON_P90) {
            float spread = playerAngle + (float) ((Math.random() - 0.5) * 0.12f), bSpeed = 21.5f * dp;
            Bullet p90b = new Bullet(bx, by, (float) Math.cos(spread) * bSpeed, (float) Math.sin(spread) * bSpeed, 3.8f * dp, 18f, true, ThriveRealWeaponPack.WEAPON_P90, 56, "");
            p90b.piercedEnemies = new ArrayList<>();
            bullets.add(p90b);
            spawnMuzzleFlash(bx, by, spread, Color.parseColor("#60A5FA"), 3);
            playerRecoilOffset = 2.0f * dp; screenShake = Math.max(screenShake, 1.5f * dp);
            playSynthesizedWeaponSound(ThriveRealWeaponPack.WEAPON_P90, 0);
        } else if (currentWeapon == ThriveRealWeaponPack.WEAPON_BARRETT) {
            float bSpeed = 34.0f * dp;
            Bullet b50 = new Bullet(bx, by, cos * bSpeed, sin * bSpeed, 7.0f * dp, 195f, true, ThriveRealWeaponPack.WEAPON_BARRETT, 72, "");
            b50.piercedEnemies = new ArrayList<>();
            bullets.add(b50);
            laserBeams.add(new LaserBeam(bx, by, bx + cos * 760f * dp, by + sin * 760f * dp, Color.parseColor("#66EF4444")));
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#FDE047"), 16);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#F59E0B"));
            playerX -= cos * 8.0f * dp; playerY -= sin * 8.0f * dp;
            if (isSpaceMode) { playerVX -= cos * 4.0f * dp; playerVY -= sin * 4.0f * dp; }
            resolveEntityObstacleCollisions(true, null);
            playerRecoilOffset = 11.5f * dp; screenShake = Math.max(screenShake, 13.5f * dp);
            playSynthesizedWeaponSound(ThriveRealWeaponPack.WEAPON_BARRETT, 0);
        } else if (currentWeapon == ThriveRealWeaponPack.WEAPON_AA12) {
            for (int i = 0; i < 5; i++) {
                float pAngle = playerAngle - 0.24f + (0.48f * i / 4f) + (float) ((Math.random() - 0.5) * 0.05f);
                float bSpeed = (14.5f + (float) Math.random() * 2.2f) * dp;
                bullets.add(new Bullet(bx, by, (float) Math.cos(pAngle) * bSpeed, (float) Math.sin(pAngle) * bSpeed, 4.6f * dp, 18f, true, ThriveRealWeaponPack.WEAPON_AA12, 24, ""));
            }
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#F97316"), 10);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#EA580C"));
            playerRecoilOffset = 6.2f * dp; screenShake = Math.max(screenShake, 5.2f * dp);
            playSynthesizedWeaponSound(ThriveRealWeaponPack.WEAPON_AA12, 0);
        } else if (currentWeapon == ThriveRealWeaponPack.WEAPON_TOMMY) {
            float spread = playerAngle + (float) ((Math.random() - 0.5) * 0.22f), bSpeed = 17.5f * dp;
            bullets.add(new Bullet(bx, by, (float) Math.cos(spread) * bSpeed, (float) Math.sin(spread) * bSpeed, 4.5f * dp, 21f, true, ThriveRealWeaponPack.WEAPON_TOMMY, 62, ""));
            spawnMuzzleFlash(bx, by, spread, Color.parseColor("#FBBF24"), 4);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#FACC15"));
            playerRecoilOffset = 3.0f * dp; screenShake = Math.max(screenShake, 2.4f * dp);
            playSynthesizedWeaponSound(ThriveRealWeaponPack.WEAPON_TOMMY, 0);
        } else if (currentWeapon == ThriveRealWeaponPack.WEAPON_REVOLVER) {
            revolverShotCounter++;
            boolean isCrit = (revolverShotCounter % 3 == 0);
            float bSpeed = 23.0f * dp;
            bullets.add(new Bullet(bx, by, cos * bSpeed, sin * bSpeed, isCrit ? 6.6f * dp : 5.2f * dp, isCrit ? 145f : 58f, true, ThriveRealWeaponPack.WEAPON_REVOLVER, 68, isCrit ? "CRIT" : ""));
            spawnMuzzleFlash(bx, by, playerAngle, isCrit ? Color.parseColor("#FEF08A") : Color.parseColor("#F59E0B"), isCrit ? 12 : 6);
            playerRecoilOffset = isCrit ? 7.5f * dp : 5.0f * dp; screenShake = Math.max(screenShake, isCrit ? 6.5f * dp : 3.5f * dp);
            playSynthesizedWeaponSound(ThriveRealWeaponPack.WEAPON_REVOLVER, 0);
        } else if (currentWeapon == ThriveRealWeaponPack.WEAPON_VECTOR) {
            float bSpeed = 20.0f * dp;
            for (int k = 0; k < 2; k++) {
                float offBack = k * 10f * dp;
                bullets.add(new Bullet(bx - cos * offBack, by - sin * offBack, cos * bSpeed, sin * bSpeed, 3.8f * dp, 16f, true, ThriveRealWeaponPack.WEAPON_VECTOR, 58, ""));
            }
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#2DD4BF"), 3);
            playerRecoilOffset = 0.6f * dp; // Signature zero-recoil Super V system
            playSynthesizedWeaponSound(ThriveRealWeaponPack.WEAPON_VECTOR, 0);
        } else if (currentWeapon == ThriveRealWeaponPack.WEAPON_JAVELIN) {
            float bSpeed = 6.8f * dp;
            bullets.add(new Bullet(bx, by, cos * bSpeed, sin * bSpeed, 9.0f * dp, 175f, true, ThriveRealWeaponPack.WEAPON_JAVELIN, 125, ""));
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#22C55E"), 11);
            spawnMuzzleFlash(playerX - cos * playerRadius * 1.4f - sin * gunOffsetRight,
                    playerY - sin * playerRadius * 1.4f + cos * gunOffsetRight, playerAngle + (float) Math.PI, Color.parseColor("#CBD5E1"), 9);
            playerRecoilOffset = 8.5f * dp; screenShake = Math.max(screenShake, 8.0f * dp);
            playSynthesizedWeaponSound(ThriveRealWeaponPack.WEAPON_JAVELIN, 0);
        } else if (currentWeapon == ThriveLegendWeaponPack.WEAPON_M1_GARAND) {
            garandShotCounter++;
            boolean isPing = (garandShotCounter % 8 == 0);
            float bSpeed = 24.5f * dp;
            Bullet gb = new Bullet(bx, by, cos * bSpeed, sin * bSpeed, isPing ? 6.2f * dp : 5.0f * dp, isPing ? 132f : 66f, true, ThriveLegendWeaponPack.WEAPON_M1_GARAND, 74, isPing ? "PING" : "");
            if (isPing) {
                gb.piercedEnemies = new ArrayList<>();
                floatingTexts.add(new FloatingText(playerX, playerY - playerRadius - 8f * dp, "PING! 2x", Color.parseColor("#FDE047")));
            }
            bullets.add(gb);
            spawnMuzzleFlash(bx, by, playerAngle, isPing ? Color.parseColor("#FEF08A") : Color.parseColor("#F59E0B"), isPing ? 11 : 6);
            ejectBrassShell(breechX, breechY, playerAngle, isPing ? Color.parseColor("#CBD5E1") : Color.parseColor("#FACC15"));
            playerRecoilOffset = isPing ? 7.2f * dp : 5.2f * dp; screenShake = Math.max(screenShake, isPing ? 5.5f * dp : 3.5f * dp);
            ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, ThriveLegendWeaponPack.WEAPON_M1_GARAND, isPing ? 1 : 0, lastSoundTimeMs);
        } else if (currentWeapon == ThriveLegendWeaponPack.WEAPON_MP5SD) {
            float spread = playerAngle + (float) ((Math.random() - 0.5) * 0.06f), bSpeed = 19.0f * dp;
            bullets.add(new Bullet(bx, by, (float) Math.cos(spread) * bSpeed, (float) Math.sin(spread) * bSpeed, 3.8f * dp, 20f, true, ThriveLegendWeaponPack.WEAPON_MP5SD, 58, ""));
            playerRecoilOffset = 1.4f * dp;
            ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, ThriveLegendWeaponPack.WEAPON_MP5SD, 0, lastSoundTimeMs);
        } else if (currentWeapon == ThriveLegendWeaponPack.WEAPON_M249_SAW) {
            sawShotCounter++;
            boolean isTracer = (sawShotCounter % 4 == 0);
            float spread = playerAngle + (float) ((Math.random() - 0.5) * 0.14f), bSpeed = 20.0f * dp;
            bullets.add(new Bullet(bx, by, (float) Math.cos(spread) * bSpeed, (float) Math.sin(spread) * bSpeed, isTracer ? 5.2f * dp : 4.2f * dp, isTracer ? 34f : 22f, true, ThriveLegendWeaponPack.WEAPON_M249_SAW, 68, isTracer ? "TRACER" : ""));
            spawnMuzzleFlash(bx, by, spread, isTracer ? Color.parseColor("#F97316") : Color.parseColor("#FACC15"), isTracer ? 7 : 4);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#F59E0B"));
            playerRecoilOffset = 3.5f * dp; screenShake = Math.max(screenShake, 2.8f * dp);
            ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, ThriveLegendWeaponPack.WEAPON_M249_SAW, 0, lastSoundTimeMs);
        } else if (currentWeapon == ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL) {
            for (int i = 0; i < 10; i++) {
                float pAngle = playerAngle - 0.34f + (0.68f * i / 9f) + (float) ((Math.random() - 0.5) * 0.05f);
                float bSpeed = (14.5f + (float) Math.random() * 2.8f) * dp;
                bullets.add(new Bullet(bx, by, (float) Math.cos(pAngle) * bSpeed, (float) Math.sin(pAngle) * bSpeed, 4.5f * dp, 20f, true, ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL, 22, ""));
            }
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#F97316"), 16);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#DC2626"));
            ejectBrassShell(breechX, breechY, playerAngle + 0.3f, Color.parseColor("#DC2626"));
            playerX -= cos * 9.5f * dp; playerY -= sin * 9.5f * dp;
            if (isSpaceMode) { playerVX -= cos * 4.2f * dp; playerVY -= sin * 4.2f * dp; }
            resolveEntityObstacleCollisions(true, null);
            playerRecoilOffset = 10.5f * dp; screenShake = Math.max(screenShake, 10.5f * dp);
            ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL, 0, lastSoundTimeMs);
        } else if (currentWeapon == ThriveLegendWeaponPack.WEAPON_STEYR_AUG) {
            float spread = playerAngle + (float) ((Math.random() - 0.5) * 0.03f), bSpeed = 23.5f * dp;
            Bullet ab = new Bullet(bx, by, (float) Math.cos(spread) * bSpeed, (float) Math.sin(spread) * bSpeed, 4.4f * dp, 38f, true, ThriveLegendWeaponPack.WEAPON_STEYR_AUG, 72, "");
            ab.piercedEnemies = new ArrayList<>();
            bullets.add(ab);
            spawnMuzzleFlash(bx, by, spread, Color.parseColor("#4ADE80"), 5);
            ejectBrassShell(breechX, breechY, playerAngle, Color.parseColor("#FACC15"));
            playerRecoilOffset = 3.2f * dp; screenShake = Math.max(screenShake, 2.2f * dp);
            ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, ThriveLegendWeaponPack.WEAPON_STEYR_AUG, 0, lastSoundTimeMs);
        } else if (currentWeapon == ThriveLegendWeaponPack.WEAPON_M202_FLASH) {
            float bSpeed = 12.2f * dp;
            float sideOff = 7.5f * dp;
            for (int s = -1; s <= 1; s += 2) {
                float rx = bx - sin * (sideOff * s), ry = by + cos * (sideOff * s);
                bullets.add(new Bullet(rx, ry, cos * bSpeed, sin * bSpeed, 7.6f * dp, 105f, true, ThriveLegendWeaponPack.WEAPON_M202_FLASH, 90, ""));
            }
            spawnMuzzleFlash(bx, by, playerAngle, Color.parseColor("#F97316"), 14);
            spawnMuzzleFlash(playerX - cos * playerRadius * 1.4f - sin * gunOffsetRight,
                    playerY - sin * playerRadius * 1.4f + cos * gunOffsetRight, playerAngle + (float) Math.PI, Color.parseColor("#CBD5E1"), 10);
            if (isSpaceMode) { playerVX -= cos * 3.4f * dp; playerVY -= sin * 3.4f * dp; }
            playerRecoilOffset = 9.0f * dp; screenShake = Math.max(screenShake, 9.5f * dp);
            ThriveLegendWeaponPack.playWeaponSound(audioExecutor, musicEnabled, ThriveLegendWeaponPack.WEAPON_M202_FLASH, 0, lastSoundTimeMs);
        }



        if (currentAmmo > 0 && activePowerUpType != ThrivePowerUpPack.POWERUP_BANANA) {
            currentAmmo--; lastFirearmAmmo = currentAmmo;
            if (currentAmmo == 0) { currentWeapon = WEAPON_EAGLE; lastFirearmWeapon = WEAPON_EAGLE; lastFirearmAmmo = -1; currentAmmo = -1; }
        }
    }

    private void fireEnemyWeapon(Enemy e, float targetAngle, int targetSlotId, float tgtX, float tgtY) {
        if (isMultiplayer && isMpHost && p2pManager != null) {
            p2pManager.broadcast("ES|" + e.netId + "|" + e.type + "|" + Math.round(e.x / dp) + "|" + Math.round(e.y / dp) + "|"
                    + Math.round(targetAngle * 100f) + "|" + targetSlotId + "|" + Math.round(tgtX / dp) + "|" + Math.round(tgtY / dp));
        }
        float gunLength = e.radius * 1.9f, gunOffsetRight = e.radius * 0.36f;
        float cos = (float) Math.cos(targetAngle), sin = (float) Math.sin(targetAngle);
        float bx = e.x + cos * gunLength - sin * gunOffsetRight, by = e.y + sin * gunLength + cos * gunOffsetRight;
        e.recoilOffset = 4.5f * dp;
        float spdMult = getDifficultyBulletSpeedMult(), dmgMult = getDifficultyDamageMult();
        String cause = ENEMY_DEATH_TITLES[Math.max(0, Math.min(10, e.type))];

        switch (e.type) {
            case ENEMY_EAGLE_SCOUT:
                bullets.add(new Bullet(bx, by, cos * 8.2f * dp * spdMult, sin * 8.2f * dp * spdMult, 5.2f * dp, 12f * dmgMult, false, WEAPON_EAGLE, 85, cause));
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#FDE047"), 3);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_EAGLE, 0);
                break;
            case ENEMY_SHOTGUNNER:
                for (int i = 0; i < 5; i++) {
                    float a = targetAngle - 0.22f + (0.44f * i / 4f), bSpd = 7.6f * dp * spdMult;
                    bullets.add(new Bullet(bx, by, (float) Math.cos(a) * bSpd, (float) Math.sin(a) * bSpd, 4.5f * dp, 8f * dmgMult, false, WEAPON_SHOTGUN, 42, cause));
                }
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#FB923C"), 6);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_SHOTGUN, 0);
                break;
            case ENEMY_MACHINE_GUNNER:
                float spread = targetAngle + (float) ((Math.random() - 0.5) * 0.16f), bSpd = 9.2f * dp * spdMult;
                bullets.add(new Bullet(bx, by, (float) Math.cos(spread) * bSpd, (float) Math.sin(spread) * bSpd, 4.5f * dp, 9f * dmgMult, false, WEAPON_MACHINE_GUN, 75, cause));
                spawnMuzzleFlash(bx, by, spread, Color.parseColor("#38BDF8"), 2);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_MACHINE_GUN, 0);
                break;
            case ENEMY_ROCKET_HEAVY:
                bullets.add(new Bullet(bx, by, cos * 6.8f * dp * spdMult, sin * 6.8f * dp * spdMult, 7.8f * dp, 26f * dmgMult, false, WEAPON_ROCKET, 105, cause));
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#EF4444"), 7);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_ROCKET, 0);
                break;
            case ENEMY_PYRO:
                for (int i = 0; i < 2; i++) {
                    float fa = targetAngle + (float) ((Math.random() - 0.5) * 0.30f), fSpd = 6.2f * dp * spdMult;
                    bullets.add(new Bullet(bx, by, (float) Math.cos(fa) * fSpd, (float) Math.sin(fa) * fSpd, 6.5f * dp, 7f * dmgMult, false, WEAPON_FLAMETHROWER, 28, cause));
                }
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_FLAMETHROWER, 0);
                break;
            case ENEMY_SNIPER:
                bullets.add(new Bullet(bx, by, cos * 15.5f * dp * spdMult, sin * 15.5f * dp * spdMult, 5.8f * dp, 28f * dmgMult, false, WEAPON_SNIPER, 95, cause));
                laserBeams.add(new LaserBeam(bx, by, bx + cos * 520f * dp, by + sin * 520f * dp, Color.parseColor("#66EF4444")));
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#EF4444"), 6);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_SNIPER, 0);
                break;
            case ENEMY_LASER:
                bullets.add(new Bullet(bx, by, cos * 12.5f * dp * spdMult, sin * 12.5f * dp * spdMult, 5.0f * dp, 16f * dmgMult, false, WEAPON_LASER, 80, cause));
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#00F5D4"), 5);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_LASER, 0);
                break;
            case ENEMY_ELECTRIC:
                float distP = (float) Math.hypot(tgtX - bx, tgtY - by);
                if (distP <= 270f * dp) {
                    lightningBolts.add(new LightningBolt(bx, by, tgtX, tgtY, dp));
                    createExplosion(tgtX, tgtY, Color.parseColor("#38BDF8"), 6);
                    if (targetSlotId > 0) damagePeerOnHost(targetSlotId, 14f * dmgMult);
                    else damagePlayer(14f * dmgMult, cause);
                    if (enemySoundEnabled) playSynthesizedElectricZap(1);
                }
                break;
            case ENEMY_BOMBER:
                float bombSpd = 5.6f * dp * spdMult;
                bullets.add(new Bullet(bx, by, cos * bombSpd, sin * bombSpd, 10.5f * dp, 30f * dmgMult, false, WEAPON_BOMB, 92, cause));
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#FDE047"), 8);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_ROCKET, 0);
                break;
        }
    }

    private void spawnMuzzleFlash(float x, float y, float angle, int color, int count) {
        for (int i = 0; i < count; i++) {
            float spread = angle + (float) ((Math.random() - 0.5) * 0.65), sp = (2.2f + (float) Math.random() * 4.8f) * dp;
            particles.add(new Particle(x, y, (float) Math.cos(spread) * sp, (float) Math.sin(spread) * sp, 3.8f * dp, color, 11));
        }
    }

    private void triggerRocketExplosion(float rx, float ry, boolean fromPlayer, String deathCauseLabel) {
        float blastRadius = (fromPlayer ? 120f : 92f) * dp;
        shockwaves.add(new Shockwave(rx, ry, blastRadius, Color.parseColor("#FB923C")));
        createExplosion(rx, ry, Color.parseColor("#F97316"), 24); createExplosion(rx, ry, Color.parseColor("#FDE047"), 15);
        screenShake = 14f * dp; triggerVibration(65);
        playSynthesizedWeaponSound(99, 0);

        if (fromPlayer) {
            for (int i = enemies.size() - 1; i >= 0; i--) {
                Enemy e = enemies.get(i); float dist = (float) Math.hypot(e.x - rx, e.y - ry);
                if (dist <= blastRadius + e.radius) {
                    if (e.type == ENEMY_KNIFE_RUSHER && Math.hypot(e.x - playerX, e.y - playerY) <= assassinCloseShieldRadius) {
                        e.slashPhase = 1.0f; floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "USE KNIFE!", Color.parseColor("#FACC15"))); continue;
                    }
                    int dmg = Math.round(130f * (1f - (dist / (blastRadius + e.radius)) * 0.45f));
                    e.hp -= dmg; floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "-" + dmg, Color.parseColor("#FBBF24")));
                    if (e.hp <= 0) handleEnemyDefeated(i, e);
                }
            }
        } else {
            if ((!isMultiplayer || !mpLocalDead) && Math.hypot(playerX - rx, playerY - ry) <= blastRadius + playerRadius) {
                damagePlayer(25f * getDifficultyDamageMult(), deathCauseLabel != null && !deathCauseLabel.isEmpty() ? deathCauseLabel : "Killed by Explosion");
            }
            if (isMultiplayer && isMpHost) {
                for (int s = 1; s <= 3; s++) {
                    RemotePlayer rp = mpPlayers[s];
                    if (rp.connected && !rp.dead && Math.hypot(rp.x - rx, rp.y - ry) <= blastRadius + playerRadius) {
                        damagePeerOnHost(s, 25f * getDifficultyDamageMult());
                    }
                }
            }
        }
    }

    private void handleEnemyDefeated(int index, Enemy e) {
        handleEnemyDefeatedBy(index, e, 0);
    }

    private void handleEnemyDefeatedBy(int index, Enemy e, int killerOwnerId) {
        createExplosion(e.x, e.y, isSpaceMode ? Color.parseColor("#A855F7") : Color.parseColor("#DC2626"), 16);
        long now = System.currentTimeMillis();

        if (isMultiplayer && isMpHost && killerOwnerId >= 1 && killerOwnerId <= 3 && mpPlayers[killerOwnerId].connected) {
            RemotePlayer rp = mpPlayers[killerOwnerId];
            rp.kills++;
            rp.killStreak = (now - rp.lastKillTime < 3400) ? (rp.killStreak + 1) : 1;
            rp.lastKillTime = now;
            rp.score += rp.killStreak;
            floatingTexts.add(new FloatingText(e.x, e.y, rp.name + " +" + rp.killStreak, Color.parseColor("#38BDF8")));
        } else {
            killsThisGame++;
            triggerVibration(18); playBeep(ToneGenerator.TONE_PROP_BEEP2, 35);
            killStreak = (now - lastKillTime < 3400) ? (killStreak + 1) : 1;
            lastKillTime = now;
            score += killStreak;
            if (listener != null) listener.onScoreUpdated(score);
            floatingTexts.add(new FloatingText(e.x, e.y, "+" + killStreak, Color.parseColor("#4ADE80")));
            if (killStreak >= 2) {
                streakBannerText = (killStreak == 2) ? "DOUBLE KILL! (2x)"
                        : (killStreak == 3 ? "TRIPLE KILL! (3x)"
                        : (killStreak == 4 ? "MEGA KILL! (4x)"
                        : (killStreak == 5 ? "RAMPAGE! (5x)"
                        : (killStreak == 6 ? "UNSTOPPABLE! (6x)" : "GODLIKE STREAK! (" + killStreak + "x)"))));
                streakBannerUntil = now + 1800;
                String spoken = (killStreak == 2) ? "Double Kill" : (killStreak == 3 ? "Triple Kill"
                        : (killStreak == 4 ? "Mega Kill" : (killStreak == 5 ? "Rampage" : (killStreak == 6 ? "Unstoppable" : "Godlike"))));
                speakKillStreakAnnouncement(spoken, killStreak);
            }
        }

        double roll = Math.random();
        if (roll < 0.42) {
            float[] safeDrop = pushOutOfObstacles(e.x, e.y, 20f * dp);
            pickups.add(new Pickup(safeDrop[0], safeDrop[1], (Math.random() < 0.55) ? (29 + (int) (Math.random() * 10)) : (2 + (int) (Math.random() * 37))));
        } else if (roll < 0.58) {
            float[] safeDrop = pushOutOfObstacles(e.x, e.y, 16f * dp);
            pickups.add(new Pickup(safeDrop[0], safeDrop[1], Math.random() < 0.5 ? 0 : 1));
        }
        if (e.type == ENEMY_DWELLER) {
            nextDwellerSpawnTime = now + 30_000L;
            shockwaves.add(new Shockwave(e.x, e.y, 110f * dp, Color.parseColor("#EF4444")));
            floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "DWELLER ELIMINATED!", Color.parseColor("#FACC15")));
        }
        enemies.remove(index);
    }

    private void createExplosion(float x, float y, int color, int count) {
        for (int i = 0; i < count; i++) {
            float angle = (float) (Math.random() * Math.PI * 2), speed = (1.5f + (float) Math.random() * 5.8f) * dp, r = (3f + (float) Math.random() * 4.5f) * dp;
            particles.add(new Particle(x, y, (float) Math.cos(angle) * speed, (float) Math.sin(angle) * speed, r, color, 22));
        }
    }

    private Bitmap captureDeathSnapshot() {
        try {
            int size = Math.max(120, (int) (220 * dp));
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            float oldW = screenW, oldH = screenH, oldCamX = camX, oldCamY = camY, oldZoom = camZoom, oldShake = screenShake;
            isCapturingSnapshot = true;
            screenW = size; screenH = size; camX = playerX; camY = playerY; camZoom = 1.15f; screenShake = 0f;
            draw(c);
            screenW = oldW; screenH = oldH; camX = oldCamX; camY = oldCamY; camZoom = oldZoom; screenShake = oldShake;
            isCapturingSnapshot = false;
            return bmp;
        } catch (Exception e) {
            isCapturingSnapshot = false;
            return null;
        }
    }

    private void damagePlayer(float amount, String cause) {
        long now = System.currentTimeMillis();
        if (isMultiplayer && (mpLocalDead || now < mpSpawnProtectUntilMs)) return;

        // Golden Cherry: 4 seconds of Infinite Shield blocks all damage
        if (activePowerUpType == ThrivePowerUpPack.POWERUP_CHERRY) {
            playerShield = maxShield;
            createExplosion(playerX, playerY, Color.parseColor("#FDE047"), 5);
            return;
        }

        if (cause != null && !cause.isEmpty()) lastDeathCause = cause;
        lastDamageTime = now; screenShake = 10f * dp; triggerVibration(40);
        if (playerShield > 0) {
            if (playerShield >= amount) { playerShield -= amount; amount = 0; }
            else { amount -= playerShield; playerShield = 0; }
        }
        playerHP -= amount;
        if (playerHP <= 0) {
            if (isMultiplayer) {
                playerHP = 0f; playerShield = 0f;
                mpLocalDead = true;
                deathsThisGame++;
                mpRespawnUntilMs = now + MP_RESPAWN_DELAY_MS;
                isShooting = false; aimPointerId = -1; movePointerId = -1; moveDX = 0f; moveDY = 0f;
                createExplosion(playerX, playerY, Color.parseColor("#EF4444"), 18);
                triggerVibration(260);
                floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "DOWN! 5s", Color.parseColor("#EF4444")));
                checkAllSquadDownOnHost();
                return;
            }
            playerHP = 0;
            createExplosion(playerX, playerY, Color.parseColor("#EF4444"), 18);
            lastDeathSnapshot = captureDeathSnapshot();
            gameOver = true; playing = false; aimPointerId = -1; movePointerId = -1; isShooting = false;
            removeCallbacks(weaponPickerLongPressRunnable);
            weaponPickerOpen = false; weaponPillPointerId = -1; weaponPillLongPressed = false;
            triggerVibration(600);
            if (listener != null) listener.onGameOver(score, killsThisGame, weaponShotsUsed, powerUpsUsed, lastDeathSnapshot, lastDeathCause);
        }
    }

    private boolean resolveEntityObstacleCollisions(boolean isPlayerEntity, Enemy enemy) {
        boolean collided = false;
        float ex = isPlayerEntity ? playerX : enemy.x, ey = isPlayerEntity ? playerY : enemy.y, er = isPlayerEntity ? playerRadius : enemy.radius;
        for (Obstacle ob : obstacles) {
            float solidR = ob.radius * 0.85f, dx = ex - ob.x, dy = ey - ob.y, dist = (float) Math.hypot(dx, dy), minDist = er + solidR;
            if (dist < minDist) {
                collided = true;
                if (dist < 0.001f) { dx = 1f; dy = 0f; dist = 1f; }
                float overlap = minDist - dist, nx = dx / dist, ny = dy / dist;
                ex += nx * overlap; ey += ny * overlap;
                if (isPlayerEntity && isSpaceMode) { playerVX *= 0.5f; playerVY *= 0.5f; }
                else if (!isPlayerEntity && enemy != null) { ex += (-ny * enemy.strafeDir) * enemy.speed * 0.55f; ey += (nx * enemy.strafeDir) * enemy.speed * 0.55f; }
            }
        }
        if (isPlayerEntity) { playerX = ex; playerY = ey; } else if (enemy != null) { enemy.x = ex; enemy.y = ey; }
        return collided;
    }

    private boolean hasClearLineOfSight(float x1, float y1, float x2, float y2) {
        float dx = x2 - x1, dy = y2 - y1, dist = (float) Math.hypot(dx, dy);
        if (dist < 1f) return true;
        float ux = dx / dist, uy = dy / dist;
        for (Obstacle ob : obstacles) {
            float ox = ob.x - x1, oy = ob.y - y1, proj = ox * ux + oy * uy;
            if (proj > 0f && proj < dist && Math.abs(-ox * uy + oy * ux) < ob.radius * 0.78f) return false;
        }
        return true;
    }

    private boolean updateEnemiesWithIndependentAI(long now) {
        float fireDelayMult = getDifficultyEnemyFireDelayMult();
        float dmgMult = getDifficultyDamageMult();
        float leadStrength = (currentDifficulty == 0) ? 0.22f : (currentDifficulty == 1 ? 0.55f : 0.82f);

        boolean[] slotAlive = new boolean[4];
        slotAlive[0] = (activePowerUpType != ThrivePowerUpPack.POWERUP_APPLE)
                && (!isMultiplayer || (!mpLocalDead && now >= mpSpawnProtectUntilMs));
        for (int s = 1; s <= 3; s++) {
            slotAlive[s] = (isMultiplayer && isMpHost && mpPlayers[s].connected
                    && !mpPlayers[s].dead && now >= mpPlayers[s].spawnProtectUntilMs);
        }
        boolean anyAlive = slotAlive[0] || slotAlive[1] || slotAlive[2] || slotAlive[3];

        for (int i = 0; i < enemies.size(); i++) {
            Enemy e = enemies.get(i);
            e.recoilOffset = (e.recoilOffset > 0.2f) ? (e.recoilOffset * 0.8f) : 0f;

            float effSpeed = (e.freezeTicks > 0) ? (e.speed * 0.25f) : e.speed;
            float effFireDelay = (e.freezeTicks > 0) ? (fireDelayMult * 2.1f) : fireDelayMult;
            // =================================================================
            // DWELLER 3-STAGE AI:
            //   0 = Cute Red Hoodie slowly walking to nearest weapon pickup
            //   1 = Growing 2x into Horned Devil Form (transformation animation)
            //   2 = Apex-Intelligence Combat wielding ANY stolen weapon
            // =================================================================
            if (e.type == ENEMY_DWELLER) {
                if (e.dwellerState == 0) {
                    // STAGE 0: Slowly seek nearest weapon crate on the ground
                    Pickup nearestWep = null;
                    float bestPkDist = Float.MAX_VALUE;
                    for (int pIdx = 0; pIdx < pickups.size(); pIdx++) {
                        Pickup pk = pickups.get(pIdx);
                        if (pk.kind < 2) continue;
                        float pd = (float) Math.hypot(pk.x - e.x, pk.y - e.y);
                        if (pd < bestPkDist) { bestPkDist = pd; nearestWep = pk; }
                    }
                    float slowSpd = (e.freezeTicks > 0 ? 0.55f : 1.42f) * dp;
                    if (nearestWep != null) {
                        float dx = nearestWep.x - e.x, dy = nearestWep.y - e.y;
                        float d = Math.max(0.001f, (float) Math.hypot(dx, dy));
                        e.angle = (float) Math.atan2(dy, dx);
                        e.x += (dx / d) * slowSpd;
                        e.y += (dy / d) * slowSpd;
                        e.walkPhase += 0.16f;
                        resolveEntityObstacleCollisions(false, e);

                        // Grabbed the weapon -> trigger 2x Demonic Transformation + Voice Warning!
                        if (d <= e.radius + 24f * dp) {
                            e.dwellerWeapon = ThriveWeaponPack.mapPickupKindToWeapon(nearestWep.kind);
                            pickups.remove(nearestWep);
                            e.dwellerState = 1;
                            e.dwellerTransform = 0f;
                            dwellerWarningText = "WARNING! DWELLER GOT " + getWeaponShortName(e.dwellerWeapon).toUpperCase() + " — BE CAREFUL!";
                            dwellerWarningUntil = now + 4600L;
                            speakDwellerWarning();
                            shockwaves.add(new Shockwave(e.x, e.y, 130f * dp, Color.parseColor("#EF4444")));
                            createExplosion(e.x, e.y, Color.parseColor("#DC2626"), 22);
                            screenShake = Math.max(screenShake, 12f * dp);
                            triggerVibration(160);
                        }
                    } else {
                        // Spawn a weapon crate if all were picked up, then wander slowly
                        float wa = (float) (Math.random() * Math.PI * 2), wd = (200f + (float) Math.random() * 260f) * dp;
                        float[] wp = pushOutOfObstacles((float) Math.cos(wa) * wd, (float) Math.sin(wa) * wd, 24f * dp);
                        pickups.add(new Pickup(wp[0], wp[1], 2 + (int) (Math.random() * 37)));
                    }
                    continue;
                } else if (e.dwellerState == 1) {
                    // STAGE 1: Dramatic Transformation Growth (1x -> 2x size with swirling embers)
                    e.dwellerTransform = Math.min(1.0f, e.dwellerTransform + 0.018f);
                    float smooth = e.dwellerTransform * e.dwellerTransform * (3f - 2f * e.dwellerTransform);
                    e.radius = e.dwellerBaseRadius * (1.0f + smooth); // Doubles smoothly to 2x!
                    resolveEntityObstacleCollisions(false, e);
                    if (Math.random() < 0.75) {
                        float pa = (float) (Math.random() * Math.PI * 2);
                        particles.add(new Particle(e.x + (float) Math.cos(pa) * e.radius * 1.15f,
                                e.y + (float) Math.sin(pa) * e.radius * 1.15f,
                                -(float) Math.cos(pa) * 2.4f * dp, -(float) Math.sin(pa) * 2.4f * dp,
                                4.2f * dp, Math.random() < 0.65 ? Color.parseColor("#EF4444") : Color.parseColor("#7F1D1D"), 16));
                    }
                    if (e.dwellerTransform >= 1.0f) {
                        e.dwellerState = 2;
                        e.radius = e.dwellerBaseRadius * 2.0f;
                        // Moderate on Easy, Hard on Medium, Very Difficult on Difficult (killable!)
                        float bossHp = (currentDifficulty == 0) ? 260f : (currentDifficulty == 1 ? 460f : 720f);
                        e.maxHp = bossHp;
                        e.hp = bossHp;
                        shockwaves.add(new Shockwave(e.x, e.y, 160f * dp, Color.parseColor("#EF4444")));
                        createExplosion(e.x, e.y, Color.parseColor("#FF2A3C"), 26);
                        screenShake = Math.max(screenShake, 14f * dp);
                        playSynthesizedWeaponSound(99, 0);
                    }
                    continue;
                } else {
                    // STAGE 2: Apex-Intelligence Combat (Highest AI in the game!)
                    if (!anyAlive) { e.walkPhase += 0.14f; continue; }
                    int bestSlot = -1; float bestDist = Float.MAX_VALUE;
                    for (int s = 0; s < 4; s++) {
                        if (!slotAlive[s]) continue;
                        float sx = (s == 0) ? playerX : mpPlayers[s].x, sy = (s == 0) ? playerY : mpPlayers[s].y;
                        float d = (float) Math.hypot(sx - e.x, sy - e.y);
                        if (d < bestDist) { bestDist = d; bestSlot = s; }
                    }
                    if (bestSlot == -1) continue;
                    e.targetSlotId = bestSlot;

                    float tgtX = (bestSlot == 0) ? playerX : mpPlayers[bestSlot].x;
                    float tgtY = (bestSlot == 0) ? playerY : mpPlayers[bestSlot].y;
                    float tgtVX = (bestSlot == 0) ? playerVelX : mpPlayers[bestSlot].velX;
                    float tgtVY = (bestSlot == 0) ? playerVelY : mpPlayers[bestSlot].velY;

                    float toPX = tgtX - e.x, toPY = tgtY - e.y;
                    float dist = Math.max(1f, (float) Math.hypot(toPX, toPY));
                    float normX = toPX / dist, normY = toPY / dist;

                    if (now >= e.nextDecisionTime) {
                        e.nextDecisionTime = now + 950L + (long) (Math.random() * 1100L);
                        if (Math.random() < 0.55) e.strafeDir = -e.strafeDir;
                    }

                    // Elite bullet-dodging reflex (highest intelligence among all enemies)
                    if (e.dodgeTicks <= 0 && e.freezeTicks <= 0 && now >= e.dodgeCooldownUntil) {
                        for (int bIdx = 0; bIdx < bullets.size(); bIdx++) {
                            Bullet b = bullets.get(bIdx);
                            if (!b.fromPlayer || b.weaponType == ThriveLegendWeaponPack.WEAPON_MP5SD) continue;
                            float bx = e.x - b.x, by = e.y - b.y, bDist = (float) Math.hypot(bx, by);
                            if (bDist < 225f * dp && bDist > 1f) {
                                float bSpd = (float) Math.hypot(b.dx, b.dy);
                                if (bSpd > 0.5f) {
                                    float bux = b.dx / bSpd, buy = b.dy / bSpd;
                                    float fwd = bx * bux + by * buy, lat = -bx * buy + by * bux;
                                    if (fwd > 0f && Math.abs(lat) < e.radius + 32f * dp) {
                                        float sign = (lat >= 0f) ? 1f : -1f;
                                        e.dodgeVX = (-buy * sign) * effSpeed * 1.95f;
                                        e.dodgeVY = (bux * sign) * effSpeed * 1.95f;
                                        e.dodgeTicks = 10;
                                        e.dodgeCooldownUntil = now + ((currentDifficulty == 0) ? 1550L : (currentDifficulty == 1 ? 950L : 580L));
                                        particles.add(new Particle(e.x, e.y, -e.dodgeVX * 0.35f, -e.dodgeVY * 0.35f, 4.0f * dp, Color.parseColor("#EF4444"), 10));
                                        break;
                                    }
                                }
                            }
                        }
                    }

                    // Weapon-optimal combat range calculation
                    int dw = e.dwellerWeapon;
                    boolean dwMelee = isDwellerMeleeWeapon(dw);
                    boolean dwClose = (dw == WEAPON_SHOTGUN || dw == ThriveRealWeaponPack.WEAPON_AA12 || dw == ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL
                            || dw == WEAPON_FLAMETHROWER || dw == ThriveWeaponPack.WEAPON_ACID_SPRAYER || dw == ThriveWeaponPack.WEAPON_CRYO_CANNON);
                    boolean dwLong = (dw == WEAPON_SNIPER || dw == ThriveRealWeaponPack.WEAPON_BARRETT || dw == ThriveWeaponPack.WEAPON_RAILGUN
                            || dw == WEAPON_LASER || dw == ThriveLegendWeaponPack.WEAPON_M1_GARAND || dw == ThriveLegendWeaponPack.WEAPON_STEYR_AUG);
                    float minR = dwMelee ? (e.radius + playerRadius + 10f * dp) : (dwClose ? 155f * dp : (dwLong ? 330f * dp : 230f * dp));
                    float maxR = dwMelee ? (minR + 36f * dp) : (dwClose ? 245f * dp : (dwLong ? 500f * dp : 365f * dp));

                    float mvX, mvY;
                    if (e.dodgeTicks > 0) {
                        e.dodgeTicks--; mvX = e.dodgeVX; mvY = e.dodgeVY; e.walkPhase += 0.42f;
                    } else if (dwMelee) {
                        // Intercept player's running path to cut them off!
                        float leadF = Math.min(28f, dist / Math.max(2f * dp, effSpeed));
                        float gx = tgtX + tgtVX * leadF - e.x, gy = tgtY + tgtVY * leadF - e.y;
                        float gd = Math.max(1f, (float) Math.hypot(gx, gy));
                        float curve = (dist > 140f * dp) ? (e.strafeDir * 0.28f) : 0f;
                        mvX = ((gx / gd) - (gy / gd) * curve) * effSpeed * 1.12f;
                        mvY = ((gy / gd) + (gx / gd) * curve) * effSpeed * 1.12f;
                        e.walkPhase += 0.34f;
                    } else {
                        float strafeX = -normY * e.strafeDir, strafeY = normX * e.strafeDir;
                        if (dist > maxR) { mvX = (normX * 0.82f + strafeX * 0.48f) * effSpeed; mvY = (normY * 0.82f + strafeY * 0.48f) * effSpeed; }
                        else if (dist < minR) { mvX = (-normX * 0.78f + strafeX * 0.56f) * effSpeed; mvY = (-normY * 0.78f + strafeY * 0.56f) * effSpeed; }
                        else { mvX = strafeX * effSpeed * 0.90f; mvY = strafeY * effSpeed * 0.90f; }
                        if (!hasClearLineOfSight(e.x, e.y, tgtX, tgtY) && dw != ThriveWeaponPack.WEAPON_RAILGUN && dw != ThriveRealWeaponPack.WEAPON_BARRETT) {
                            mvX += strafeX * effSpeed * 0.65f; mvY += strafeY * effSpeed * 0.65f;
                        }
                        e.walkPhase += 0.26f;
                    }

                    e.x += mvX; e.y += mvY;
                    resolveEntityObstacleCollisions(false, e);
                    float cDist = (float) Math.hypot(e.x, e.y);
                    if (cDist > worldRadius - e.radius) { e.x = (e.x / cDist) * (worldRadius - e.radius); e.y = (e.y / cDist) * (worldRadius - e.radius); }

                    // High-accuracy predictive lead aiming
                    float dwLead = (currentDifficulty == 0) ? 0.48f : (currentDifficulty == 1 ? 0.78f : 0.98f);
                    float lt = Math.min(26f, dist / Math.max(7f * dp, 11f * dp)) * dwLead;
                    e.angle = dwMelee ? (float) Math.atan2(toPY, toPX) : (float) Math.atan2((tgtY + tgtVY * lt) - e.y, (tgtX + tgtVX * lt) - e.x);
                    e.slashPhase = (e.slashPhase > 0.05f) ? (e.slashPhase * 0.82f) : 0f;

                    boolean canStrike = dwMelee ? (dist <= 145f * dp + playerRadius)
                            : (dist <= maxR + 165f * dp && (dw == ThriveWeaponPack.WEAPON_RAILGUN || dw == ThriveRealWeaponPack.WEAPON_BARRETT || hasClearLineOfSight(e.x, e.y, tgtX, tgtY)));
                    if (canStrike && now - e.lastShot >= getDwellerWeaponCooldownMs(dw)) {
                        e.lastShot = now;
                        fireDwellerWeapon(e, e.angle, bestSlot, tgtX, tgtY);
                        if (gameOver || mpMatchEnded) return true;
                    }
                    continue;
                }
            }

            // If no player is targetable (e.g. Golden Apple invisibility or all players protected/down), wander blindly
            if (!anyAlive) {
                if (now >= e.nextDecisionTime) {
                    e.nextDecisionTime = now + 900L + (long) (Math.random() * 1100L);
                    e.preferredAngleOffset = (float) (Math.random() * Math.PI * 2);
                }
                e.angle = e.preferredAngleOffset;
                e.x += (float) Math.cos(e.angle) * effSpeed * 0.55f;
                e.y += (float) Math.sin(e.angle) * effSpeed * 0.55f;
                e.walkPhase += 0.16f;
                e.slashPhase = (e.slashPhase > 0.05f) ? (e.slashPhase * 0.84f) : 0f;
                resolveEntityObstacleCollisions(false, e);
                float cDist = (float) Math.hypot(e.x, e.y);
                if (cDist > worldRadius - e.radius) {
                    e.x = (e.x / cDist) * (worldRadius - e.radius);
                    e.y = (e.y / cDist) * (worldRadius - e.radius);
                }
                continue;
            }

            // Pick nearest targetable player across Slots 0..3 with 15% hysteresis to prevent jitter
            int curSlot = (e.targetSlotId >= 0 && e.targetSlotId <= 3 && slotAlive[e.targetSlotId]) ? e.targetSlotId : -1;
            float bestDist = (curSlot == -1) ? Float.MAX_VALUE
                    : (float) Math.hypot((curSlot == 0 ? playerX : mpPlayers[curSlot].x) - e.x,
                    (curSlot == 0 ? playerY : mpPlayers[curSlot].y) - e.y);
            int bestSlot = curSlot;
            for (int s = 0; s < 4; s++) {
                if (!slotAlive[s]) continue;
                float sx = (s == 0) ? playerX : mpPlayers[s].x;
                float sy = (s == 0) ? playerY : mpPlayers[s].y;
                float d = (float) Math.hypot(sx - e.x, sy - e.y);
                if (bestSlot == -1 || d < bestDist * 0.85f) {
                    bestSlot = s;
                    bestDist = d;
                }
            }
            e.targetSlotId = bestSlot;

            float tgtX = (bestSlot == 0) ? playerX : mpPlayers[bestSlot].x;
            float tgtY = (bestSlot == 0) ? playerY : mpPlayers[bestSlot].y;
            float tgtVX = (bestSlot == 0) ? playerVelX : mpPlayers[bestSlot].velX;
            float tgtVY = (bestSlot == 0) ? playerVelY : mpPlayers[bestSlot].velY;
            float tgtAngle = (bestSlot == 0) ? playerAngle : mpPlayers[bestSlot].angle;

            float tgtMoveSpd = (float) Math.hypot(tgtVX, tgtVY);
            float tgtMoveHeading = (tgtMoveSpd > 0.35f * dp) ? (float) Math.atan2(tgtVY, tgtVX) : tgtAngle;

            float toPX = tgtX - e.x, toPY = tgtY - e.y;
            float dist = (float) Math.hypot(toPX, toPY);
            float normX = (dist > 1f) ? (toPX / dist) : 0f, normY = (dist > 1f) ? (toPY / dist) : 0f;

            // 1. Independent periodic tactical decision (every 1.4s - 3.2s per enemy)
            if (now >= e.nextDecisionTime) {
                e.nextDecisionTime = now + 1400L + (long) (Math.random() * 1800L);
                if (Math.random() < 0.45) e.strafeDir = -e.strafeDir;
                e.preferredAngleOffset += (float) ((Math.random() - 0.5) * 0.85);
                e.burstSprintMult = (e.type == ENEMY_KNIFE_RUSHER || e.aiRole == Enemy.AI_INTERCEPT)
                        ? (Math.random() < 0.45 ? 1.18f : 0.96f) : 1.0f;
            }

            // 2. Active Bullet-Dodge Reflex (Skirmishers & Assassins sidestep incoming player shots!)
            if (e.dodgeTicks <= 0 && e.freezeTicks <= 0 && now >= e.dodgeCooldownUntil
                    && (e.aiRole == Enemy.AI_SKIRMISHER || e.type == ENEMY_KNIFE_RUSHER || (currentDifficulty == 2 && Math.random() < 0.35))) {
                for (int bIdx = 0; bIdx < bullets.size(); bIdx++) {
                    Bullet b = bullets.get(bIdx);
                    if (!b.fromPlayer) continue;
                    if (b.weaponType == ThriveLegendWeaponPack.WEAPON_MP5SD) continue;
                    float bx = e.x - b.x, by = e.y - b.y;
                    float bDist = (float) Math.hypot(bx, by);
                    if (bDist < 175f * dp && bDist > 1f) {
                        float bSpd = (float) Math.hypot(b.dx, b.dy);
                        if (bSpd > 0.5f) {
                            float bux = b.dx / bSpd, buy = b.dy / bSpd;
                            float forward = bx * bux + by * buy;
                            float lateral = -bx * buy + by * bux;
                            if (forward > 0f && Math.abs(lateral) < e.radius + 26f * dp) {
                                float dodgeSign = (lateral >= 0f) ? 1f : -1f;
                                e.dodgeVX = (-buy * dodgeSign) * effSpeed * 1.95f;
                                e.dodgeVY = (bux * dodgeSign) * effSpeed * 1.95f;
                                e.dodgeTicks = 9;
                                e.dodgeCooldownUntil = now + ((currentDifficulty == 2) ? 1100L : 1750L);
                                particles.add(new Particle(e.x, e.y, -e.dodgeVX * 0.4f, -e.dodgeVY * 0.4f, 3.2f * dp, Color.parseColor("#CBD5E1"), 9));
                                break;
                            }
                        }
                    }
                }
            }

            // 3. Compute Independent Tactical Movement Vector toward chosen target
            float moveX = 0f, moveY = 0f;
            float baseMinR = (e.type == ENEMY_SHOTGUNNER || e.type == ENEMY_PYRO) ? 140f * dp
                    : (e.type == ENEMY_SNIPER ? 350f * dp : 220f * dp);
            float baseMaxR = (e.type == ENEMY_SHOTGUNNER || e.type == ENEMY_PYRO) ? 215f * dp
                    : (e.type == ENEMY_SNIPER ? 510f * dp : 355f * dp);
            float minRange = Math.max(95f * dp, baseMinR + e.preferredRangeJitter * dp);
            float maxRange = Math.max(minRange + 65f * dp, baseMaxR + e.preferredRangeJitter * dp);

            if (e.dodgeTicks > 0) {
                e.dodgeTicks--;
                moveX = e.dodgeVX;
                moveY = e.dodgeVY;
                e.walkPhase += 0.45f;
            } else {
                float goalX = tgtX, goalY = tgtY;
                boolean useCustomGoal = false;

                if (e.aiRole == Enemy.AI_INTERCEPT && dist > 115f * dp) {
                    float leadFrames = Math.min(36f, dist / Math.max(2f * dp, effSpeed * 1.15f));
                    float sideSpread = e.strafeDir * 42f * dp;
                    goalX = tgtX + tgtVX * leadFrames - (float) Math.sin(tgtMoveHeading) * sideSpread;
                    goalY = tgtY + tgtVY * leadFrames + (float) Math.cos(tgtMoveHeading) * sideSpread;
                    useCustomGoal = true;
                } else if (e.aiRole == Enemy.AI_FLANK) {
                    float flankRadius = (e.type == ENEMY_KNIFE_RUSHER)
                            ? (dist > 165f * dp ? 135f * dp : 0f)
                            : ((minRange + maxRange) * 0.5f);
                    if (flankRadius > 0f) {
                        float targetAngle = tgtMoveHeading + e.preferredAngleOffset;
                        goalX = tgtX + (float) Math.cos(targetAngle) * flankRadius;
                        goalY = tgtY + (float) Math.sin(targetAngle) * flankRadius;
                        useCustomGoal = true;
                    }
                } else if (e.aiRole == Enemy.AI_COVER && e.type != ENEMY_KNIFE_RUSHER && dist > 135f * dp) {
                    Obstacle bestCover = null;
                    float bestScore = Float.MAX_VALUE;
                    for (Obstacle ob : obstacles) {
                        float obToP = (float) Math.hypot(ob.x - tgtX, ob.y - tgtY);
                        if (obToP > 110f * dp && obToP < maxRange + 85f * dp) {
                            float obToE = (float) Math.hypot(ob.x - e.x, ob.y - e.y);
                            if (obToE < bestScore) { bestScore = obToE; bestCover = ob; }
                        }
                    }
                    if (bestCover != null) {
                        float angFromP = (float) Math.atan2(bestCover.y - tgtY, bestCover.x - tgtX);
                        boolean peeking = ((now / 1600L + i) % 2L == 0L);
                        float offsetAng = peeking ? (angFromP + e.strafeDir * 0.92f) : angFromP;
                        float coverDist = bestCover.radius + e.radius + 14f * dp;
                        goalX = bestCover.x + (float) Math.cos(offsetAng) * coverDist;
                        goalY = bestCover.y + (float) Math.sin(offsetAng) * coverDist;
                        useCustomGoal = true;
                    }
                } else if (e.aiRole == Enemy.AI_VANTAGE && e.type != ENEMY_KNIFE_RUSHER) {
                    e.preferredAngleOffset += e.strafeDir * 0.008f;
                    float vantageR = (minRange + maxRange) * 0.52f;
                    goalX = tgtX + (float) Math.cos(e.preferredAngleOffset) * vantageR;
                    goalY = tgtY + (float) Math.sin(e.preferredAngleOffset) * vantageR;
                    useCustomGoal = true;
                }

                if (useCustomGoal) {
                    float gx = goalX - e.x, gy = goalY - e.y, gDist = (float) Math.hypot(gx, gy);
                    if (gDist > 18f * dp) {
                        moveX = (gx / gDist) * effSpeed * e.burstSprintMult;
                        moveY = (gy / gDist) * effSpeed * e.burstSprintMult;
                        e.walkPhase += (e.type == ENEMY_KNIFE_RUSHER ? 0.38f : 0.25f);
                    } else {
                        moveX = (-normY * e.strafeDir) * effSpeed * 0.45f;
                        moveY = (normX * e.strafeDir) * effSpeed * 0.45f;
                        e.walkPhase += 0.16f;
                    }
                } else if (e.type == ENEMY_KNIFE_RUSHER) {
                    float curve = (dist > 110f * dp) ? (e.strafeDir * 0.32f) : 0f;
                    moveX = (normX - normY * curve) * effSpeed * e.burstSprintMult;
                    moveY = (normY + normX * curve) * effSpeed * e.burstSprintMult;
                    e.walkPhase += (e.freezeTicks > 0 ? 0.12f : 0.42f);
                } else {
                    float strafeX = -normY * e.strafeDir, strafeY = normX * e.strafeDir;
                    if (dist > maxRange) { moveX = (normX * 0.80f + strafeX * 0.45f) * effSpeed; moveY = (normY * 0.80f + strafeY * 0.45f) * effSpeed; e.walkPhase += 0.26f; }
                    else if (dist < minRange) { moveX = (-normX * 0.72f + strafeX * 0.55f) * effSpeed; moveY = (-normY * 0.72f + strafeY * 0.55f) * effSpeed; e.walkPhase += 0.24f; }
                    else { moveX = strafeX * effSpeed * 0.80f; moveY = strafeY * effSpeed * 0.80f; e.walkPhase += 0.20f; }
                }

                if (e.type != ENEMY_KNIFE_RUSHER && dist < maxRange + 80f * dp && !hasClearLineOfSight(e.x, e.y, tgtX, tgtY)) {
                    moveX += (-normY * e.strafeDir) * effSpeed * 0.65f;
                    moveY += (normX * e.strafeDir) * effSpeed * 0.65f;
                }
            }

            // 4. Strong Anti-Clumping Personal-Space Repulsion
            float repelX = 0f, repelY = 0f;
            for (int j = 0; j < enemies.size(); j++) {
                if (i == j) continue;
                Enemy other = enemies.get(j);
                float edx = e.x - other.x, edy = e.y - other.y;
                float edist = (float) Math.hypot(edx, edy);
                float personalSpace = (e.radius + other.radius) * 3.4f;
                if (edist > 0.01f && edist < personalSpace) {
                    float strength = (1f - edist / personalSpace);
                    float push = strength * effSpeed * 1.15f;
                    repelX += (edx / edist) * push;
                    repelY += (edy / edist) * push;
                    if (edist < (e.radius + other.radius) * 1.6f && e.strafeDir == other.strafeDir) {
                        e.strafeDir = -other.strafeDir;
                        e.preferredAngleOffset += e.strafeDir * 0.35f;
                    }
                }
            }

            e.x += moveX + repelX;
            e.y += moveY + repelY;
            resolveEntityObstacleCollisions(false, e);

            float eCenterDist = (float) Math.hypot(e.x, e.y);
            if (eCenterDist > worldRadius - e.radius) {
                e.x = (e.x / eCenterDist) * (worldRadius - e.radius);
                e.y = (e.y / eCenterDist) * (worldRadius - e.radius);
            }

            // 5. Predictive Lead Aiming & Combat Execution on Chosen Squad Target (Slot 0..3)
            float leadTime = Math.min(26f, dist / Math.max(6f * dp, 10f * dp)) * leadStrength;
            float aimX = tgtX + tgtVX * leadTime;
            float aimY = tgtY + tgtVY * leadTime;
            e.angle = (e.type == ENEMY_KNIFE_RUSHER) ? (float) Math.atan2(toPY, toPX) : (float) Math.atan2(aimY - e.y, aimX - e.x);

            if (e.type == ENEMY_KNIFE_RUSHER) {
                if (dist < playerRadius + e.radius + 14f * dp) {
                    e.slashPhase = 1.0f;
                    if (now - e.lastShot > (long) (440 * effFireDelay)) {
                        e.lastShot = now;
                        createExplosion(tgtX, tgtY, Color.parseColor("#EF4444"), 6);
                        if (bestSlot > 0) damagePeerOnHost(bestSlot, 11f * dmgMult);
                        else damagePlayer(11f * dmgMult, "Killed by Assassin");
                        if (gameOver || mpMatchEnded) return true;
                    }
                }
                e.slashPhase = (e.slashPhase > 0.05f) ? (e.slashPhase * 0.84f) : 0f;
            } else if (dist < maxRange + 110f * dp && hasClearLineOfSight(e.x, e.y, tgtX, tgtY)) {
                if (e.type == ENEMY_MACHINE_GUNNER) {
                    if (e.burstCount < 4 && now - e.lastShot > 150) {
                        e.lastShot = now; e.burstCount++;
                        fireEnemyWeapon(e, e.angle, bestSlot, tgtX, tgtY);
                        if (gameOver || mpMatchEnded) return true;
                    } else if (e.burstCount >= 4 && now - e.lastShot > (long) (1750 * effFireDelay)) {
                        e.burstCount = 0;
                    }
                } else {
                    long baseDelay = (e.type == ENEMY_PYRO) ? 220L : (e.type == ENEMY_EAGLE_SCOUT ? 1450L : (e.type == ENEMY_LASER || e.type == ENEMY_ELECTRIC ? 1650L : (e.type == ENEMY_SHOTGUNNER ? 1950L : (e.type == ENEMY_BOMBER ? 2350L : 2700L))));
                    if (now - e.lastShot > (long) (baseDelay * effFireDelay)) {
                        e.lastShot = now;
                        fireEnemyWeapon(e, e.angle, bestSlot, tgtX, tgtY);
                        if (gameOver || mpMatchEnded) return true;
                    }
                }
            }
        }

        // 6. Hard Physical Overlap Pass
        for (int i = 0; i < enemies.size(); i++) {
            Enemy e = enemies.get(i);
            for (int j = i + 1; j < enemies.size(); j++) {
                Enemy other = enemies.get(j);
                float edx = e.x - other.x, edy = e.y - other.y, edist = (float) Math.hypot(edx, edy), minEDist = e.radius + other.radius;
                if (edist > 0.01f && edist < minEDist) {
                    float push = (minEDist - edist) * 0.5f;
                    e.x += (edx / edist) * push; e.y += (edy / edist) * push;
                    other.x -= (edx / edist) * push; other.y -= (edy / edist) * push;
                }
            }
        }
        return false;
    }

    private void activateGoldenPowerUp(int type, long now) {
        activePowerUpType = type;
        if (type >= 0 && type < powerUpsUsed.length) powerUpsUsed[type]++;
        ThrivePowerUpPack.playPowerUpSound(audioExecutor, musicEnabled, type);
        triggerVibration(45);

        int accent = ThrivePowerUpPack.getAccentColor(type);
        shockwaves.add(new Shockwave(playerX, playerY, 90f * dp, accent));
        createExplosion(playerX, playerY, accent, 16);
        floatingTexts.add(new FloatingText(playerX, playerY - playerRadius - 10f * dp,
                ThrivePowerUpPack.getName(type).toUpperCase() + "!", accent));

        if (type == ThrivePowerUpPack.POWERUP_BISCUIT) {
            shadowSoldiers.clear();
            shadowKillsRemaining = 4;
            activePowerUpEndTime = 0L;
            for (int k = 0; k < 4; k++) {
                float a = (float) (k * (Math.PI * 0.5) + Math.PI * 0.25);
                float sx = playerX + (float) Math.cos(a) * (playerRadius * 2.4f);
                float sy = playerY + (float) Math.sin(a) * (playerRadius * 2.4f);
                float[] safe = pushOutOfObstacles(sx, sy, 20f * dp);
                shadowSoldiers.add(new ShadowSoldier(safe[0], safe[1], a));
                createExplosion(safe[0], safe[1], Color.parseColor("#A855F7"), 12);
                shockwaves.add(new Shockwave(safe[0], safe[1], 45f * dp, Color.parseColor("#22D3EE")));
            }
        } else {
            activePowerUpEndTime = now + ThrivePowerUpPack.getDurationMs(type);
            if (type == ThrivePowerUpPack.POWERUP_CHERRY) playerShield = maxShield;
        }
    }

    private void updateGoldenPowerUpsAndShadows(long now) {
        // 1. Spawn exactly ONE Golden Power-Up 10 seconds after start or after previous power-up ends
        if (groundPowerUp == null && activePowerUpType == -1) {
            if (nextPowerUpSpawnTime == 0L) {
                nextPowerUpSpawnTime = now + ThrivePowerUpPack.SPAWN_DELAY_MS;
            } else if (now >= nextPowerUpSpawnTime) {
                float angle = (float) (Math.random() * Math.PI * 2);
                float dist = (140f * dp) + (float) Math.sqrt(Math.random()) * (worldRadius - 240f * dp);
                float[] safe = pushOutOfObstacles((float) Math.cos(angle) * dist, (float) Math.sin(angle) * dist, 28f * dp);
                int kind = (int) (Math.random() * ThrivePowerUpPack.TOTAL_POWERUPS);
                groundPowerUp = new GroundPowerUp(safe[0], safe[1], kind);
                shockwaves.add(new Shockwave(safe[0], safe[1], 65f * dp, Color.parseColor("#FDE047")));
                createExplosion(safe[0], safe[1], Color.parseColor("#FEF08A"), 10);
            }
        }

        // 2. Check pickup on ground
        if (groundPowerUp != null && Math.hypot(playerX - groundPowerUp.x, playerY - groundPowerUp.y) < playerRadius + 24f * dp) {
            int pickedType = groundPowerUp.type;
            groundPowerUp = null;
            activateGoldenPowerUp(pickedType, now);
        }

        // 3. Active Power-Up Effects & Expiration
        autoAimPowerUpTarget = null;
        if (activePowerUpType == ThrivePowerUpPack.POWERUP_CHERRY) {
            playerShield = maxShield;
        } else if (activePowerUpType == ThrivePowerUpPack.POWERUP_STRAWBERRY) {
            Enemy nearest = null;
            float bestD = Float.MAX_VALUE;
            boolean holdingGun = (currentWeapon != WEAPON_KNIFE && currentWeapon != ThriveRealWeaponPack.WEAPON_KATANA
                    && currentWeapon != ThriveWeaponPack.WEAPON_SAWBLADE && !ThriveLegendWeaponPack.isLegendMeleeWeapon(currentWeapon));
            for (Enemy e : enemies) {
                float d = (float) Math.hypot(e.x - playerX, e.y - playerY);
                if (holdingGun && e.type == ENEMY_KNIFE_RUSHER && d <= assassinCloseShieldRadius) continue;
                if (d < bestD) { bestD = d; nearest = e; }
            }
            if (nearest == null && !enemies.isEmpty()) {
                for (Enemy e : enemies) {
                    float d = (float) Math.hypot(e.x - playerX, e.y - playerY);
                    if (d < bestD) { bestD = d; nearest = e; }
                }
            }
            if (nearest != null) {
                autoAimPowerUpTarget = nearest;
                playerAngle = (float) Math.atan2(nearest.y - playerY, nearest.x - playerX);
                if (now - lastShotTime >= getCurrentWeaponCooldown()) {
                    lastShotTime = now;
                    firePlayerWeapon();
                }
            }
        }

        // Timed power-ups expire -> wait 10s for next spawn
        if (activePowerUpType != -1 && activePowerUpType != ThrivePowerUpPack.POWERUP_BISCUIT && now >= activePowerUpEndTime) {
            activePowerUpType = -1;
            activePowerUpEndTime = 0L;
            nextPowerUpSpawnTime = now + ThrivePowerUpPack.SPAWN_DELAY_MS;
        }

        // 4. Golden Biscuit: 4 Shadow Soldiers hunt & kill 4 enemies, then return to shadow realm
        if (activePowerUpType == ThrivePowerUpPack.POWERUP_BISCUIT) {
            List<Enemy> claimed = new ArrayList<>();
            for (int sIdx = shadowSoldiers.size() - 1; sIdx >= 0; sIdx--) {
                ShadowSoldier s = shadowSoldiers.get(sIdx);
                s.slashPhase = (s.slashPhase > 0.05f) ? (s.slashPhase * 0.80f) : 0f;

                Enemy target = null;
                float bestDist = Float.MAX_VALUE;
                for (Enemy e : enemies) {
                    if (claimed.contains(e) && enemies.size() >= shadowSoldiers.size()) continue;
                    float d = (float) Math.hypot(e.x - s.x, e.y - s.y);
                    if (d < bestDist) { bestDist = d; target = e; }
                }
                if (target == null && !enemies.isEmpty()) {
                    for (Enemy e : enemies) {
                        float d = (float) Math.hypot(e.x - s.x, e.y - s.y);
                        if (d < bestDist) { bestDist = d; target = e; }
                    }
                }

                float sSpeed = 7.2f * dp;
                if (target != null) {
                    claimed.add(target);
                    float dx = target.x - s.x, dy = target.y - s.y, dist = (float) Math.hypot(dx, dy);
                    s.angle = (float) Math.atan2(dy, dx);
                    if (dist > target.radius + 14f * dp) {
                        s.x += (dx / dist) * sSpeed;
                        s.y += (dy / dist) * sSpeed;
                        s.walkPhase += 0.45f;
                    }
                    if (Math.random() < 0.35) {
                        particles.add(new Particle(s.x, s.y, -dx * 0.02f, -dy * 0.02f, 3.0f * dp, Color.parseColor("#7C3AED"), 11));
                    }
                    if (dist <= target.radius + 30f * dp && now - s.lastAttackTime >= 210L) {
                        s.lastAttackTime = now;
                        s.slashPhase = 1.0f;
                        target.hp -= 55f;
                        createExplosion(target.x, target.y, Color.parseColor("#22D3EE"), 8);
                        if (target.hp <= 0) {
                            int eIdx = enemies.indexOf(target);
                            if (eIdx >= 0) handleEnemyDefeated(eIdx, target);
                            shadowKillsRemaining--;
                            // Dissolve this shadow soldier back to the shadow realm!
                            shockwaves.add(new Shockwave(s.x, s.y, 48f * dp, Color.parseColor("#7C3AED")));
                            createExplosion(s.x, s.y, Color.parseColor("#A855F7"), 14);
                            createExplosion(s.x, s.y, Color.parseColor("#22D3EE"), 8);
                            floatingTexts.add(new FloatingText(s.x, s.y - 14f * dp, "SHADOW KILL!", Color.parseColor("#C084FC")));
                            shadowSoldiers.remove(sIdx);
                            if (shadowKillsRemaining <= 0) break;
                        }
                    }
                } else {
                    // Orbit player in dark wisps while waiting for next enemy spawn
                    float orbitAng = starPhase * 1.6f + sIdx * (float) (Math.PI * 0.5);
                    float gx = playerX + (float) Math.cos(orbitAng) * 76f * dp;
                    float gy = playerY + (float) Math.sin(orbitAng) * 76f * dp;
                    float dx = gx - s.x, dy = gy - s.y, d = (float) Math.hypot(dx, dy);
                    if (d > 4f) {
                        s.angle = (float) Math.atan2(dy, dx);
                        s.x += (dx / d) * Math.min(d, sSpeed * 0.8f);
                        s.y += (dy / d) * Math.min(d, sSpeed * 0.8f);
                        s.walkPhase += 0.30f;
                    }
                }
            }

            if (shadowKillsRemaining <= 0 || shadowSoldiers.isEmpty()) {
                for (ShadowSoldier rem : shadowSoldiers) {
                    shockwaves.add(new Shockwave(rem.x, rem.y, 45f * dp, Color.parseColor("#7C3AED")));
                    createExplosion(rem.x, rem.y, Color.parseColor("#A855F7"), 12);
                }
                shadowSoldiers.clear();
                shadowKillsRemaining = 0;
                activePowerUpType = -1;
                nextPowerUpSpawnTime = now + ThrivePowerUpPack.SPAWN_DELAY_MS;
            }
        }
    }

    private void updateMultiplayerTick(long now) {
        if (!isMultiplayer || mpMatchEnded) return;

        // 1. Drain discrete P2P events (prefix: "<senderPeerId>~<payload>")
        String rawEv;
        while ((rawEv = mpEventQueue.poll()) != null) {
            int tilde = rawEv.indexOf('~');
            if (tilde <= 0) continue;
            int senderId = Integer.parseInt(rawEv.substring(0, tilde));
            String[] p = rawEv.substring(tilde + 1).split("\\|");

            if (p.length >= 2 && "END".equals(p[0]) && !isMpHost) {
                String[] items = p[1].split(";");
                for (int s = 0; s < 4 && s < items.length; s++) {
                    String[] f = items[s].split(",");
                    if (f.length >= 4) {
                        mpPlayers[s].connected = "1".equals(f[0]);
                        mpPlayers[s].name = f[1];
                        mpPlayers[s].score = Integer.parseInt(f[2]);
                        mpPlayers[s].kills = Integer.parseInt(f[3]);
                        mpPlayers[s].deaths = (f.length >= 5) ? Integer.parseInt(f[4]) : 0;
                    }
                }
                score = mpPlayers[myMpSlotId].score;
                killsThisGame = mpPlayers[myMpSlotId].kills;
                deathsThisGame = mpPlayers[myMpSlotId].deaths;
                finishMultiplayerMatchFromArrays();
                return;
            } else if (p.length >= 9 && "ES".equals(p[0]) && !isMpHost) {
                try {
                    spawnVisualEnemyShotOnClient(Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                            Float.parseFloat(p[3]) * dp, Float.parseFloat(p[4]) * dp,
                            Integer.parseInt(p[5]) / 100f, Integer.parseInt(p[6]),
                            Float.parseFloat(p[7]) * dp, Float.parseFloat(p[8]) * dp);
                } catch (Exception ignored) {}
            } else if (p.length >= 6 && "PS".equals(p[0]) && !isMpHost) {
                try {
                    int shooter = Integer.parseInt(p[1]);
                    if (shooter != myMpSlotId) {
                        spawnVisualPeerShot(shooter, Integer.parseInt(p[2]), Float.parseFloat(p[3]) * dp, Float.parseFloat(p[4]) * dp, Integer.parseInt(p[5]) / 100f);
                    }
                } catch (Exception ignored) {}
            } else if (p.length >= 4 && "CH".equals(p[0]) && isMpHost) {
                try { applyClientHitOnHost(senderId, Integer.parseInt(p[1]), Float.parseFloat(p[2]), Integer.parseInt(p[3])); } catch (Exception ignored) {}
            } else if (p.length >= 2 && "HEAL".equals(p[0]) && isMpHost && senderId >= 1 && senderId <= 3) {
                RemotePlayer rp = mpPlayers[senderId];
                if (rp.connected && !rp.dead) {
                    if ("0".equals(p[1])) rp.hp = Math.min(maxHP, rp.hp + maxHP * 0.50f);
                    else if ("1".equals(p[1])) rp.shield = maxShield;
                }
            } else if (p.length >= 5 && "CF".equals(p[0]) && isMpHost) {
                try {
                    int wep = Integer.parseInt(p[1]);
                    float bx = Float.parseFloat(p[2]) * dp, by = Float.parseFloat(p[3]) * dp, ang = Integer.parseInt(p[4]) / 100f;
                    spawnVisualPeerShot(senderId, wep, bx, by, ang);
                    if (p2pManager != null) {
                        String relay = "PS|" + senderId + "|" + wep + "|" + p[2] + "|" + p[3] + "|" + p[4];
                        for (int s = 1; s <= 3; s++) if (s != senderId && mpPlayers[s].connected) p2pManager.sendToPeer(s, relay);
                    }
                } catch (Exception ignored) {}
            }
        }

        if (isMpHost) {
            // Host local 5s respawn check
            if (mpLocalDead && now >= mpRespawnUntilMs) {
                mpLocalDead = false; mpRespawnUntilMs = 0L; mpSpawnProtectUntilMs = now + 1500L;
                float a = (float) (Math.random() * Math.PI * 2);
                float[] sp = pushOutOfObstacles((float) Math.cos(a) * 260f * dp, (float) Math.sin(a) * 260f * dp, playerRadius);
                playerX = sp[0]; playerY = sp[1]; prevPlayerX = sp[0]; prevPlayerY = sp[1]; playerVX = 0f; playerVY = 0f;
                playerHP = maxHP; playerShield = maxShield;
                shockwaves.add(new Shockwave(playerX, playerY, 68f * dp, Color.parseColor("#4ADE80")));
                floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "RESPAWNED!", Color.parseColor("#4ADE80")));
            }

            // Update all connected Friends (1..3)
            for (int s = 1; s <= 3; s++) {
                RemotePlayer rp = mpPlayers[s];
                if (!rp.connected) continue;
                String cMsg = mpLatestClientInputs[s].getAndSet(null);
                if (cMsg != null) {
                    String[] cp = cMsg.split("\\|");
                    if (cp.length >= 9) {
                        try {
                            rp.targetX = Float.parseFloat(cp[1]) * dp; rp.targetY = Float.parseFloat(cp[2]) * dp;
                            rp.angle = Integer.parseInt(cp[3]) / 100f; rp.weapon = Integer.parseInt(cp[4]);
                            rp.female = "1".equals(cp[6]);
                            rp.walkPhase = Integer.parseInt(cp[7]) / 100f; rp.slashPhase = Integer.parseInt(cp[8]) / 100f;
                        } catch (Exception ignored) {}
                    }
                }
                rp.x += (rp.targetX - rp.x) * 0.45f; rp.y += (rp.targetY - rp.y) * 0.45f;
                rp.velX = rp.x - rp.prevX; rp.velY = rp.y - rp.prevY; rp.prevX = rp.x; rp.prevY = rp.y;
                rp.recoilOffset = (rp.recoilOffset > 0.2f) ? (rp.recoilOffset * 0.78f) : 0f;

                if (rp.dead && now >= rp.respawnUntilMs) {
                    rp.dead = false; rp.respawnUntilMs = 0L; rp.spawnProtectUntilMs = now + 1500L;
                    rp.hp = maxHP; rp.shield = maxShield;
                    shockwaves.add(new Shockwave(rp.x, rp.y, 68f * dp, Color.parseColor("#38BDF8")));
                    floatingTexts.add(new FloatingText(rp.x, rp.y - playerRadius, rp.name + " BACK!", Color.parseColor("#38BDF8")));
                }
                if (!rp.dead) {
                    for (int bIdx = bullets.size() - 1; bIdx >= 0; bIdx--) {
                        Bullet b = bullets.get(bIdx);
                        if (!b.fromPlayer && Math.hypot(b.x - rp.x, b.y - rp.y) < playerRadius + b.radius) {
                            if (b.weaponType == WEAPON_ROCKET || b.weaponType == WEAPON_BOMB) triggerRocketExplosion(b.x, b.y, false, b.sourceCause);
                            else damagePeerOnHost(s, b.damage);
                            bullets.remove(bIdx);
                            if (mpMatchEnded || gameOver) return;
                        }
                    }
                    if (now - rp.lastDamageTime > 4000L && rp.shield < maxShield) {
                        rp.shield = Math.min(maxShield, rp.shield + 0.25f);
                    }
                }
                if (rp.female) rp.hairChain.update(rp.x, rp.y, rp.angle, playerRadius, starPhase, isSpaceMode);
            }

            long remMs = Math.max(0L, mpMatchEndAtMs - now);
            if (remMs <= 0L) { broadcastAndFinishMultiplayerMatch(); return; }

            // Broadcast 30 Hz multi-player + enemy snapshot
            if (p2pManager != null && now - mpLastNetSendMs >= 33L) {
                mpLastNetSendMs = now;
                mpPlayers[0].connected = true; mpPlayers[0].x = playerX; mpPlayers[0].y = playerY;
                mpPlayers[0].angle = playerAngle; mpPlayers[0].weapon = currentWeapon;
                mpPlayers[0].hp = playerHP; mpPlayers[0].shield = playerShield;
                mpPlayers[0].female = isPlayerFemale; mpPlayers[0].walkPhase = playerWalkPhase; mpPlayers[0].slashPhase = playerSlashPhase;
                mpPlayers[0].score = score; mpPlayers[0].kills = killsThisGame; mpPlayers[0].dead = mpLocalDead;
                mpPlayers[0].respawnUntilMs = mpRespawnUntilMs;

                StringBuilder sb = new StringBuilder(920);
                sb.append("S|").append(remMs).append('|');
                int pSent = 0;
                for (int s = 0; s < 4; s++) {
                    RemotePlayer rp = mpPlayers[s];
                    if (!rp.connected) continue;
                    if (pSent++ > 0) sb.append(';');
                    long respRem = rp.dead ? Math.max(1L, rp.respawnUntilMs - now) : 0L;
                    sb.append(s).append(',').append(Math.round(rp.x / dp)).append(',').append(Math.round(rp.y / dp)).append(',')
                            .append(Math.round(rp.angle * 100f)).append(',').append(rp.weapon).append(',')
                            .append(Math.round(rp.hp)).append(',').append(Math.round(rp.shield)).append(',')
                            .append(rp.female ? 1 : 0).append(',').append(Math.round(rp.walkPhase * 100f)).append(',')
                            .append(Math.round(rp.slashPhase * 100f)).append(',').append(rp.score).append(',')
                            .append(rp.kills).append(',').append(respRem);
                }
                sb.append('#');
                int eCount = Math.min(24, enemies.size());
                sb.append(eCount);
                for (int i = 0; i < eCount; i++) {
                    Enemy e = enemies.get(i);
                    sb.append(';').append(e.netId).append(',').append(Math.round(e.x / dp)).append(',').append(Math.round(e.y / dp))
                            .append(',').append(Math.round(e.angle * 100f)).append(',').append(e.type).append(',')
                            .append(Math.round(e.hp)).append(',').append(Math.round(e.maxHp));
                }
                p2pManager.broadcast(sb.toString());
            }
        } else {
            // CLIENT: Send local pose at 30 Hz
            if (p2pManager != null && now - mpLastNetSendMs >= 33L) {
                mpLastNetSendMs = now;
                p2pManager.sendToPeer(0, "C|" + Math.round(playerX / dp) + "|" + Math.round(playerY / dp) + "|"
                        + Math.round(playerAngle * 100f) + "|" + currentWeapon + "|" + (isShooting ? 1 : 0) + "|"
                        + (isPlayerFemale ? 1 : 0) + "|" + Math.round(playerWalkPhase * 100f) + "|" + Math.round(playerSlashPhase * 100f));
            }

            String sMsg = mpLatestStatePacket.getAndSet(null);
            if (sMsg != null) applyHostSnapshotOnClient(sMsg, now);

            for (int s = 0; s < 4; s++) {
                if (s == myMpSlotId || !mpPlayers[s].connected) continue;
                RemotePlayer rp = mpPlayers[s];
                rp.x += (rp.targetX - rp.x) * 0.34f; rp.y += (rp.targetY - rp.y) * 0.34f;
                rp.recoilOffset = (rp.recoilOffset > 0.2f) ? (rp.recoilOffset * 0.78f) : 0f;
                if (rp.female) rp.hairChain.update(rp.x, rp.y, rp.angle, playerRadius, starPhase, isSpaceMode);
            }

            // Smooth 60 FPS Enemy interpolation + velocity prediction
            for (int i = 0; i < enemies.size(); i++) {
                Enemy e = enemies.get(i);
                float sinceSec = Math.min(0.14f, Math.max(0f, (now - e.lastNetUpdateMs) / 1000f));
                float predX = e.netTargetX + e.netVX * sinceSec, predY = e.netTargetY + e.netVY * sinceSec;
                float dx = predX - e.x, dy = predY - e.y, dist = (float) Math.hypot(dx, dy);
                if (dist > 140f * dp) { e.x = predX; e.y = predY; }
                else {
                    float sx = dx * 0.28f, sy = dy * 0.28f; e.x += sx; e.y += sy;
                    float moved = (float) Math.hypot(sx, sy);
                    if (moved > 0.25f * dp) e.walkPhase += Math.min(0.45f, moved * (0.14f / dp));
                }
                float aDiff = (float) Math.atan2(Math.sin(e.netTargetAngle - e.angle), Math.cos(e.netTargetAngle - e.angle));
                e.angle += aDiff * 0.30f;
                e.recoilOffset = (e.recoilOffset > 0.2f) ? (e.recoilOffset * 0.80f) : 0f;
                e.slashPhase = (e.slashPhase > 0.05f) ? (e.slashPhase * 0.84f) : 0f;
            }
        }
        notifyMultiplayerHudIfChanged(now);
    }

    private void spawnVisualPeerShot(int slotId, int wep, float bx, float by, float ang) {
        if (slotId < 0 || slotId > 3 || !mpPlayers[slotId].connected || mpPlayers[slotId].dead) return;
        RemotePlayer rp = mpPlayers[slotId];
        rp.recoilOffset = 4.5f * dp;
        float cos = (float) Math.cos(ang), sin = (float) Math.sin(ang);
        if (wep == WEAPON_KNIFE || wep == ThriveRealWeaponPack.WEAPON_KATANA || ThriveLegendWeaponPack.isLegendMeleeWeapon(wep)) {
            rp.slashPhase = 1.0f; return;
        }
        spawnMuzzleFlash(bx, by, ang, Color.parseColor("#38BDF8"), 5);
        if (wep == WEAPON_LASER || wep == ThriveWeaponPack.WEAPON_RAILGUN) {
            laserBeams.add(new LaserBeam(bx, by, bx + cos * 560f * dp, by + sin * 560f * dp,
                    wep == WEAPON_LASER ? Color.parseColor("#00F5D4") : Color.parseColor("#38BDF8")));
        } else if (wep == WEAPON_ELECTRIC) {
            lightningBolts.add(new LightningBolt(bx, by, bx + cos * 220f * dp, by + sin * 220f * dp, dp));
        } else {
            float spd = 19.5f * dp;
            Bullet fb = new Bullet(bx, by, cos * spd, sin * spd, 4.8f * dp, 0f, true, wep, 55, "");
            fb.ownerId = slotId;
            bullets.add(fb);
        }
    }

    private void spawnVisualEnemyShotOnClient(int enemyNetId, int eType, float ex, float ey,
                                              float targetAngle, int targetSlotId, float tgtX, float tgtY) {
        float er = 24f * dp;
        for (int i = 0; i < enemies.size(); i++) {
            Enemy e = enemies.get(i);
            if (e.netId == enemyNetId) {
                er = e.radius; ex = e.x; ey = e.y; e.angle = targetAngle; e.recoilOffset = 4.5f * dp;
                if (eType == ENEMY_KNIFE_RUSHER) e.slashPhase = 1.0f;
                break;
            }
        }
        float gunLength = er * 1.9f, gunOffsetRight = er * 0.36f;
        float cos = (float) Math.cos(targetAngle), sin = (float) Math.sin(targetAngle);
        float bx = ex + cos * gunLength - sin * gunOffsetRight, by = ey + sin * gunLength + cos * gunOffsetRight;
        float spdMult = getDifficultyBulletSpeedMult();
        switch (eType) {
            case ENEMY_EAGLE_SCOUT:
                bullets.add(new Bullet(bx, by, cos * 8.2f * dp * spdMult, sin * 8.2f * dp * spdMult, 5.2f * dp, 0f, false, WEAPON_EAGLE, 85, ""));
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#FDE047"), 3);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_EAGLE, 0); break;
            case ENEMY_SHOTGUNNER:
                for (int i = 0; i < 5; i++) {
                    float a = targetAngle - 0.22f + (0.44f * i / 4f), bSpd = 7.6f * dp * spdMult;
                    bullets.add(new Bullet(bx, by, (float) Math.cos(a) * bSpd, (float) Math.sin(a) * bSpd, 4.5f * dp, 0f, false, WEAPON_SHOTGUN, 42, ""));
                }
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#FB923C"), 6);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_SHOTGUN, 0); break;
            case ENEMY_MACHINE_GUNNER:
                bullets.add(new Bullet(bx, by, cos * 9.2f * dp * spdMult, sin * 9.2f * dp * spdMult, 4.5f * dp, 0f, false, WEAPON_MACHINE_GUN, 75, ""));
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#38BDF8"), 2);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_MACHINE_GUN, 0); break;
            case ENEMY_ROCKET_HEAVY:
                bullets.add(new Bullet(bx, by, cos * 6.8f * dp * spdMult, sin * 6.8f * dp * spdMult, 7.8f * dp, 0f, false, WEAPON_ROCKET, 105, ""));
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#EF4444"), 7);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_ROCKET, 0); break;
            case ENEMY_PYRO:
                for (int i = 0; i < 2; i++) {
                    float fa = targetAngle + (float) ((Math.random() - 0.5) * 0.30f), fSpd = 6.2f * dp * spdMult;
                    bullets.add(new Bullet(bx, by, (float) Math.cos(fa) * fSpd, (float) Math.sin(fa) * fSpd, 6.5f * dp, 0f, false, WEAPON_FLAMETHROWER, 28, ""));
                }
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_FLAMETHROWER, 0); break;
            case ENEMY_SNIPER:
                bullets.add(new Bullet(bx, by, cos * 15.5f * dp * spdMult, sin * 15.5f * dp * spdMult, 5.8f * dp, 0f, false, WEAPON_SNIPER, 95, ""));
                laserBeams.add(new LaserBeam(bx, by, bx + cos * 520f * dp, by + sin * 520f * dp, Color.parseColor("#66EF4444")));
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#EF4444"), 6);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_SNIPER, 0); break;
            case ENEMY_LASER:
                bullets.add(new Bullet(bx, by, cos * 12.5f * dp * spdMult, sin * 12.5f * dp * spdMult, 5.0f * dp, 0f, false, WEAPON_LASER, 80, ""));
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#00F5D4"), 5);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_LASER, 0); break;
            case ENEMY_ELECTRIC:
                float zx = (targetSlotId == myMpSlotId) ? playerX : (targetSlotId >= 0 && targetSlotId <= 3 ? mpPlayers[targetSlotId].x : tgtX);
                float zy = (targetSlotId == myMpSlotId) ? playerY : (targetSlotId >= 0 && targetSlotId <= 3 ? mpPlayers[targetSlotId].y : tgtY);
                lightningBolts.add(new LightningBolt(bx, by, zx, zy, dp));
                createExplosion(zx, zy, Color.parseColor("#38BDF8"), 6);
                if (targetSlotId == myMpSlotId) { screenShake = Math.max(screenShake, 7f * dp); triggerVibration(30); }
                if (enemySoundEnabled) playSynthesizedElectricZap(1); break;
            case ENEMY_BOMBER:
                bullets.add(new Bullet(bx, by, cos * 5.6f * dp * spdMult, sin * 5.6f * dp * spdMult, 10.5f * dp, 0f, false, WEAPON_BOMB, 92, ""));
                spawnMuzzleFlash(bx, by, targetAngle, Color.parseColor("#FDE047"), 8);
                if (enemySoundEnabled) playSynthesizedWeaponSound(WEAPON_ROCKET, 0); break;
        }
    }

    private void applyHostSnapshotOnClient(String sMsg, long now) {
        try {
            int hashIdx = sMsg.indexOf('#');
            if (hashIdx < 0) return;
            String playerPart = sMsg.substring(0, hashIdx);
            String enemyPart = sMsg.substring(hashIdx + 1);

            String[] header = playerPart.split("\\|");
            if (header.length < 3) return;
            mpMatchEndAtMs = now + Long.parseLong(header[1]);

            boolean[] seenPeer = new boolean[4];
            for (String pEntry : header[2].split(";")) {
                String[] f = pEntry.split(",");
                if (f.length < 13) continue;
                int sid = Integer.parseInt(f[0]);
                if (sid < 0 || sid > 3) continue;
                seenPeer[sid] = true;
                RemotePlayer rp = mpPlayers[sid];
                rp.connected = true;
                rp.score = Integer.parseInt(f[10]);
                rp.kills = Integer.parseInt(f[11]);
                long respRem = Long.parseLong(f[12]);

                if (sid == myMpSlotId) {
                    if (rp.score != score) {
                        if (rp.score > score) {
                            triggerVibration(18); playBeep(ToneGenerator.TONE_PROP_BEEP2, 35);
                            floatingTexts.add(new FloatingText(playerX, playerY - playerRadius - 12f * dp, "+" + (rp.score - score), Color.parseColor("#4ADE80")));
                        }
                        score = rp.score;
                        if (listener != null) listener.onScoreUpdated(score);
                    }
                    if (rp.kills > killsThisGame && currentWeapon == ThriveLegendWeaponPack.WEAPON_SCYTHE) {
                        int gainedKills = rp.kills - killsThisGame;
                        for (int gk = 0; gk < gainedKills; gk++) registerScytheKill();
                    }
                    else if (rp.kills > killsThisGame && currentWeapon == ThriveLegendWeaponPack.WEAPON_HAMMER && flyingHammer == null) {
                        int gainedKills = rp.kills - killsThisGame;
                        for (int gk = 0; gk < gainedKills; gk++) registerHammerKill();
                    }
                    killsThisGame = rp.kills;
                    float newHp = Float.parseFloat(f[5]);
                    if (newHp < playerHP - 1f && !mpLocalDead) { screenShake = Math.max(screenShake, 7f * dp); triggerVibration(30); }
                    playerHP = newHp; playerShield = Float.parseFloat(f[6]);

                    if (respRem > 0L) {
                        if (!mpLocalDead) {
                            createExplosion(playerX, playerY, Color.parseColor("#EF4444"), 18); triggerVibration(260);
                            isShooting = false; aimPointerId = -1; movePointerId = -1; moveDX = 0f; moveDY = 0f;
                            floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "DOWN! 5s", Color.parseColor("#EF4444")));
                        }
                        mpLocalDead = true; mpRespawnUntilMs = now + respRem; playerHP = 0f; playerShield = 0f;
                    } else if (mpLocalDead) {
                        mpLocalDead = false; mpRespawnUntilMs = 0L; mpSpawnProtectUntilMs = now + 1500L;
                        float a = (float) (Math.random() * Math.PI * 2);
                        float[] sp = pushOutOfObstacles((float) Math.cos(a) * 260f * dp, (float) Math.sin(a) * 260f * dp, playerRadius);
                        playerX = sp[0]; playerY = sp[1]; prevPlayerX = sp[0]; prevPlayerY = sp[1]; playerVX = 0f; playerVY = 0f;
                        shockwaves.add(new Shockwave(playerX, playerY, 68f * dp, Color.parseColor("#4ADE80")));
                        floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "RESPAWNED!", Color.parseColor("#4ADE80")));
                    }
                } else {
                    rp.targetX = Float.parseFloat(f[1]) * dp; rp.targetY = Float.parseFloat(f[2]) * dp;
                    rp.angle = Integer.parseInt(f[3]) / 100f; rp.weapon = Integer.parseInt(f[4]);
                    rp.hp = Float.parseFloat(f[5]); rp.shield = Float.parseFloat(f[6]);
                    rp.female = "1".equals(f[7]);
                    rp.walkPhase = Integer.parseInt(f[8]) / 100f; rp.slashPhase = Integer.parseInt(f[9]) / 100f;
                    if (respRem > 0L) {
                        if (!rp.dead) createExplosion(rp.x, rp.y, Color.parseColor("#EF4444"), 14);
                        rp.dead = true; rp.respawnUntilMs = now + respRem;
                    } else {
                        if (rp.dead) shockwaves.add(new Shockwave(rp.x, rp.y, 68f * dp, Color.parseColor("#38BDF8")));
                        rp.dead = false; rp.respawnUntilMs = 0L;
                    }
                }
            }
            for (int s = 0; s < 4; s++) if (!seenPeer[s] && s != myMpSlotId) mpPlayers[s].connected = false;

            // Parse Enemies by netId
            String[] eSections = enemyPart.split(";");
            int eCount = Integer.parseInt(eSections[0]);
            int[] seenIds = new int[eCount]; int seenCount = 0;
            float[] radii = { 21f, 22.5f, 24f, 24.5f, 28f, 25f, 23f, 23.5f, 24f, 26.5f, 22f };
            for (int i = 0; i < eCount && (i + 1) < eSections.length; i++) {
                String[] ef = eSections[i + 1].split(",");
                if (ef.length < 7) continue;
                int netId = Integer.parseInt(ef[0]);
                float ex = Float.parseFloat(ef[1]) * dp, ey = Float.parseFloat(ef[2]) * dp;
                float eAng = Integer.parseInt(ef[3]) / 100f;
                int eType = Math.max(0, Math.min(10, Integer.parseInt(ef[4])));
                float eHp = Float.parseFloat(ef[5]), eMaxHp = Math.max(1f, Float.parseFloat(ef[6]));
                seenIds[seenCount++] = netId;
                Enemy matched = null;
                for (int k = 0; k < enemies.size(); k++) if (enemies.get(k).netId == netId) { matched = enemies.get(k); break; }
                if (matched != null) {
                    long dtMs = now - matched.lastNetUpdateMs;
                    if (dtMs >= 15L && dtMs <= 350L) {
                        float dtSec = dtMs / 1000f, maxV = 360f * dp;
                        matched.netVX = matched.netVX * 0.4f + Math.max(-maxV, Math.min(maxV, (ex - matched.netTargetX) / dtSec)) * 0.6f;
                        matched.netVY = matched.netVY * 0.4f + Math.max(-maxV, Math.min(maxV, (ey - matched.netTargetY) / dtSec)) * 0.6f;
                    } else { matched.netVX = 0f; matched.netVY = 0f; }
                    matched.netTargetX = ex; matched.netTargetY = ey; matched.netTargetAngle = eAng;
                    matched.type = eType; matched.radius = radii[eType] * dp;
                    if (eType == ENEMY_DWELLER) {
                        matched.dwellerState = (eMaxHp > 180f) ? 2 : 0;
                        matched.radius = (matched.dwellerState == 2 ? 44f : 22f) * dp;
                    }
                    matched.hp = eHp; matched.maxHp = eMaxHp; matched.lastNetUpdateMs = now;

                } else {
                    Enemy ne = new Enemy(ex, ey, radii[eType] * dp, eMaxHp, 2.5f * dp, eType);
                    ne.netId = netId; ne.hp = eHp; ne.angle = eAng; ne.netTargetAngle = eAng; ne.lastNetUpdateMs = now;
                    enemies.add(ne);
                }
            }
            for (int k = enemies.size() - 1; k >= 0; k--) {
                boolean alive = false;
                for (int s = 0; s < seenCount; s++) if (seenIds[s] == enemies.get(k).netId) { alive = true; break; }
                if (!alive) { createExplosion(enemies.get(k).x, enemies.get(k).y, isSpaceMode ? Color.parseColor("#A855F7") : Color.parseColor("#DC2626"), 10); enemies.remove(k); }
            }
        } catch (Exception ignored) {}
    }

    private void notifyMultiplayerHudIfChanged(long now) {
        if (!isMultiplayer || mpListener == null) return;
        int remSec = (int) ((Math.max(0L, mpMatchEndAtMs - now) + 999L) / 1000L);
        StringBuilder top = new StringBuilder();
        String leaderName = myPlayerName; int leaderScore = score; int tied = 0;
        for (int s = 0; s < 4; s++) {
            boolean active = (s == myMpSlotId) || mpPlayers[s].connected;
            if (!active) continue;
            String n = (s == myMpSlotId) ? myPlayerName : mpPlayers[s].name;
            int sc = (s == myMpSlotId) ? score : mpPlayers[s].score;
            if (top.length() > 0) top.append("  •  ");
            top.append(n).append(": ").append(sc);
            if (sc > leaderScore) { leaderScore = sc; leaderName = n; tied = 0; }
            else if (sc == leaderScore && s != myMpSlotId) tied++;
        }
        String timeStr = String.format(Locale.US, "%02d:%02d", remSec / 60, remSec % 60);
        String sub = "Time: " + timeStr + "  •  " + (tied > 0 ? "Tied" : (leaderName + " Leads"));
        String key = top + "|" + sub;
        if (!key.equals(lastHudKey)) {
            lastHudKey = key;
            final String fTop = top.toString(), fSub = sub;
            post(() -> { if (mpListener != null && isMultiplayer) mpListener.onMultiplayerHudUpdated(fTop, fSub, remSec); });
        }
    }

    private void triggerVisualExplosionOnly(float rx, float ry) {
        shockwaves.add(new Shockwave(rx, ry, 92f * dp, Color.parseColor("#FB923C")));
        createExplosion(rx, ry, Color.parseColor("#F97316"), 18);
        createExplosion(rx, ry, Color.parseColor("#FDE047"), 10);
        if (Math.hypot(playerX - rx, playerY - ry) < 260f * dp) {
            screenShake = Math.max(screenShake, 9f * dp);
            triggerVibration(45);
        }
        if (enemySoundEnabled) playSynthesizedWeaponSound(99, 0);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        Choreographer.getInstance().removeFrameCallback(this);
        if (paused || gameOver) return;

        long now = System.currentTimeMillis();
        boolean isAuthoritative = (!isMultiplayer || isMpHost);

        starPhase += 0.05f;
        playerRecoilOffset = (playerRecoilOffset > 0.2f) ? (playerRecoilOffset * 0.78f) : 0f;
        if (playerSyringePhase > 0f) {
            playerSyringePhase = Math.max(0f, playerSyringePhase - 0.022f);
            float t = 1.0f - playerSyringePhase;
            if (t >= 0.38f && !syringeInjectBurstDone) {
                syringeInjectBurstDone = true;
                spawnGreenHealPlusBurst(playerX, playerY, 10);
                shockwaves.add(new Shockwave(playerX, playerY, 54f * dp, Color.parseColor("#4ADE80")));
                screenShake = Math.max(screenShake, 2.5f * dp);
                triggerVibration(35);
            }
        }
        if (currentWeapon == ThriveLegendWeaponPack.WEAPON_URUMI) {
            playerSlashPhase = Math.max(0f, playerSlashPhase - 0.062f);
        } else {
            playerSlashPhase = (playerSlashPhase > 0.05f) ? (playerSlashPhase * 0.80f) : 0f;
        }
        camZoom += (getWeaponTargetCameraZoom(currentWeapon) - camZoom) * 0.08f;

        if (isSpaceMode) for (Obstacle ob : obstacles) ob.rotationDeg = (ob.rotationDeg + ob.rotSpeed) % 360f;

        if (playing) {
            boolean localAlive = !(isMultiplayer && mpLocalDead);
            if (localAlive) {
                if (currentWeapon == WEAPON_SNIPER) {
                    autoAimSniperTarget = findAutoAimSniperTarget();
                    if (autoAimSniperTarget != null && aimPointerId != -1) {
                        playerAngle = (float) Math.atan2(autoAimSniperTarget.y - playerY, autoAimSniperTarget.x - playerX);
                    }
                } else autoAimSniperTarget = null;

                float weightMult = getWeaponWeightSpeedMultiplier(currentWeapon);
                float targetVX = moveDX * playerSpeed * weightMult, targetVY = moveDY * playerSpeed * weightMult;

                if (isSpaceMode) {
                    playerVX = playerVX * 0.91f + targetVX * 0.09f; playerVY = playerVY * 0.91f + targetVY * 0.09f;
                    for (Obstacle ob : obstacles) {
                        float gdx = ob.x - playerX, gdy = ob.y - playerY, gDist = (float) Math.hypot(gdx, gdy), gravRange = ob.radius * 3.4f;
                        if (gDist > ob.radius && gDist < gravRange) {
                            float pull = (1f - (gDist / gravRange)) * 0.14f * dp;
                            playerVX += (gdx / gDist) * pull; playerVY += (gdy / gDist) * pull;
                        }
                    }
                    playerX += playerVX; playerY += playerVY;
                } else { playerX += targetVX; playerY += targetVY; }

                resolveEntityObstacleCollisions(true, null);
                playerVelX = playerX - prevPlayerX; playerVelY = playerY - prevPlayerY;
                prevPlayerX = playerX; prevPlayerY = playerY;

                float moveMag = (float) Math.hypot(moveDX, moveDY);
                if (moveMag > 0.08f) playerWalkPhase += moveMag * 0.34f * weightMult;

                if (isSpaceMode && moveMag > 0.08f && Math.random() < 0.75f) {
                    float cos = (float) Math.cos(playerAngle), sin = (float) Math.sin(playerAngle);
                    for (int side = -1; side <= 1; side += 2) {
                        float nozX = playerX - cos * playerRadius * 1.18f - sin * (playerRadius * 0.42f * side);
                        float nozY = playerY - sin * playerRadius * 1.18f + cos * (playerRadius * 0.42f * side);
                        particles.add(new Particle(nozX, nozY, -moveDX * 2.2f * dp, -moveDY * 2.2f * dp,
                                3.4f * dp, side == -1 ? Color.parseColor("#38BDF8") : Color.parseColor("#60A5FA"), 13));
                    }
                }

                float distFromCenter = (float) Math.hypot(playerX, playerY);
                if (distFromCenter > worldRadius - playerRadius) {
                    playerX = (playerX / distFromCenter) * (worldRadius - playerRadius);
                    playerY = (playerY / distFromCenter) * (worldRadius - playerRadius);
                    if (isAuthoritative) {
                        damagePlayer(0.25f, "Killed by Zone Border");
                        if (gameOver) return;
                    }
                }

                if (isAuthoritative && now - lastDamageTime > 4000 && playerShield < maxShield) {
                    playerShield = Math.min(maxShield, playerShield + 0.25f);
                }
                if (isShooting && now - lastShotTime >= getCurrentWeaponCooldown()) {
                    lastShotTime = now;
                    firePlayerWeapon();
                }
            } else {
                playerVelX = 0f; playerVelY = 0f;
                isShooting = false;
            }

            // Host / Single-Player authoritative spawning & DoT status ticks
            if (isAuthoritative) {
                if (now - lastCrateSpawnTime > 9500 && pickups.size() < 12) {
                    lastCrateSpawnTime = now;
                    float angle = (float) (Math.random() * Math.PI * 2), dist = (150f + (float) Math.random() * (worldRadius / dp - 280f)) * dp;
                    float[] safeDrop = pushOutOfObstacles((float) Math.cos(angle) * dist, (float) Math.sin(angle) * dist, 24f * dp);
                    pickups.add(new Pickup(safeDrop[0], safeDrop[1], 2 + (int) (Math.random() * 37)));
                }

                long baseSpawnMs = (currentDifficulty == 0) ? 2900L : (currentDifficulty == 1 ? 1850L : 1180L);
                long minSpawnMs = (currentDifficulty == 0) ? 1500L : (currentDifficulty == 1 ? 750L : 460L);
                int maxEnemies = (currentDifficulty == 0) ? 10 : (currentDifficulty == 1 ? 20 : 30);
                if (now - lastEnemySpawnTime > Math.max(minSpawnMs, baseSpawnMs - waveCounter * 18L) && enemies.size() < maxEnemies) {
                    lastEnemySpawnTime = now;
                    spawnEnemy();
                }
                if (nextDwellerSpawnTime > 0L && now >= nextDwellerSpawnTime && !hasActiveDweller()) {
                    spawnDweller();
                }

                // Status effects pass (Cryo Freeze, Acid Poison, Fire Burn, Bleed DoT)
                for (int i = enemies.size() - 1; i >= 0; i--) {
                    Enemy e = enemies.get(i);
                    if (e.freezeTicks > 0) e.freezeTicks--;
                    if (e.poisonTicks > 0) {
                        e.poisonTicks--;
                        e.hp -= e.poisonDmgPerTick;
                        if (e.poisonTicks % 14 == 0) {
                            particles.add(new Particle(e.x + (float) ((Math.random() - 0.5) * e.radius),
                                    e.y + (float) ((Math.random() - 0.5) * e.radius),
                                    0f, -1.2f * dp, 3.2f * dp, Color.parseColor("#84CC16"), 14));
                        }
                        if (e.hp <= 0) { handleEnemyDefeated(i, e); continue; }
                    }
                    if (e.burnTicks > 0) {
                        e.burnTicks--;
                        e.hp -= 0.45f;
                        if (e.burnTicks % 10 == 0) {
                            particles.add(new Particle(e.x + (float) ((Math.random() - 0.5) * e.radius),
                                    e.y + (float) ((Math.random() - 0.5) * e.radius),
                                    0f, -1.6f * dp, 3.6f * dp, Color.parseColor("#F97316"), 12));
                        }
                        if (e.hp <= 0) { handleEnemyDefeated(i, e); continue; }
                    }
                    if (e.bleedTicks > 0) {
                        e.bleedTicks--;
                        e.hp -= 0.50f;
                        if (e.bleedTicks % 12 == 0) {
                            particles.add(new Particle(e.x + (float) ((Math.random() - 0.5) * e.radius),
                                    e.y + (float) ((Math.random() - 0.5) * e.radius),
                                    0f, 1.2f * dp, 3.0f * dp, Color.parseColor("#DC2626"), 12));
                        }
                        if (e.hp <= 0) { handleEnemyDefeated(i, e); continue; }
                    }
                }
            }

            Iterator<Bullet> bIt = bullets.iterator();
            while (bIt.hasNext()) {
                Bullet b = bIt.next();
                b.x += b.dx; b.y += b.dy; b.life--;

                if (b.weaponType == WEAPON_FLAMETHROWER) { b.radius += 0.65f * dp; b.dx *= 0.94f; b.dy *= 0.94f; }
                else if (b.weaponType == ThriveWeaponPack.WEAPON_ACID_SPRAYER) { b.radius += 0.38f * dp; b.dx *= 0.95f; b.dy *= 0.95f; }
                else if (b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER) { b.dx *= 0.975f; b.dy *= 0.975f; }
                else if (b.weaponType == ThriveWeaponPack.WEAPON_PLASMA_RIFLE && b.fromPlayer) {
                    Enemy target = null; float bestD = 340f * dp;
                    for (Enemy e : enemies) {
                        float d = (float) Math.hypot(e.x - b.x, e.y - b.y);
                        if (d < bestD) { bestD = d; target = e; }
                    }
                    if (target != null && bestD > 1f) {
                        float spd = (float) Math.hypot(b.dx, b.dy);
                        float tx = ((target.x - b.x) / bestD) * spd, ty = ((target.y - b.y) / bestD) * spd;
                        b.dx = b.dx * 0.88f + tx * 0.12f;
                        b.dy = b.dy * 0.88f + ty * 0.12f;
                    }
                } else if (b.weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN && b.fromPlayer) {
                    Enemy target = null; float bestScore = -1f;
                    for (Enemy e : enemies) {
                        float d = (float) Math.hypot(e.x - b.x, e.y - b.y);
                        float priority = e.hp * 2.5f - d * 0.15f;
                        if (d < 780f * dp && priority > bestScore) { bestScore = priority; target = e; }
                    }
                    float curSpd = Math.min(16.5f * dp, (float) Math.hypot(b.dx, b.dy) * 1.04f);
                    if (target != null) {
                        float d = Math.max(1f, (float) Math.hypot(target.x - b.x, target.y - b.y));
                        float tx = ((target.x - b.x) / d) * curSpd, ty = ((target.y - b.y) / d) * curSpd;
                        b.dx = b.dx * 0.84f + tx * 0.16f;
                        b.dy = b.dy * 0.84f + ty * 0.16f;
                    } else if (curSpd > 0.1f) {
                        float ang = (float) Math.atan2(b.dy, b.dx);
                        b.dx = (float) Math.cos(ang) * curSpd; b.dy = (float) Math.sin(ang) * curSpd;
                    }
                    particles.add(new Particle(b.x - b.dx * 0.4f, b.y - b.dy * 0.4f,
                            (float) ((Math.random() - 0.5) * 1.5f * dp), (float) ((Math.random() - 0.5) * 1.5f * dp), 4.8f * dp, Color.parseColor("#CBD5E1"), 16));
                } else if (b.weaponType == ThriveWeaponPack.WEAPON_GRAVITY_GUN && b.fromPlayer) {
                    if (isAuthoritative) {
                        float pullRange = 190f * dp;
                        for (int i = enemies.size() - 1; i >= 0; i--) {
                            Enemy e = enemies.get(i);
                            float dx = b.x - e.x, dy = b.y - e.y, d = (float) Math.hypot(dx, dy);
                            if (d > 4f && d < pullRange) {
                                float pull = (1f - d / pullRange) * 5.2f * dp;
                                e.x += (dx / d) * pull; e.y += (dy / d) * pull;
                                resolveEntityObstacleCollisions(false, e);
                                e.hp -= 1.35f;
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                            }
                        }
                    } else if (b.damage > 0f && b.life % 10 == 0) {
                        float pullRange = 190f * dp;
                        for (int i = enemies.size() - 1; i >= 0; i--) {
                            Enemy e = enemies.get(i);
                            if (Math.hypot(b.x - e.x, b.y - e.y) < pullRange) {
                                applyOrReportPlayerHit(i, e, 14f, 0);
                            }
                        }
                    }
                    if (b.life % 3 == 0) {
                        float a = (float) (Math.random() * Math.PI * 2);
                        particles.add(new Particle(b.x + (float) Math.cos(a) * 32f * dp, b.y + (float) Math.sin(a) * 32f * dp,
                                -(float) Math.cos(a) * 2.8f * dp, -(float) Math.sin(a) * 2.8f * dp, 3.2f * dp, Color.parseColor("#C084FC"), 11));
                    }
                } else if (b.weaponType == WEAPON_BOMB) {
                    b.dx *= 0.985f; b.dy *= 0.985f;
                    if (b.life % 3 == 0) particles.add(new Particle(b.x, b.y, (float) ((Math.random() - 0.5) * 2.4f * dp), (float) ((Math.random() - 0.5) * 2.4f * dp), 3.6f * dp, Color.parseColor("#FDE047"), 10));
                } else if (b.weaponType == WEAPON_ROCKET) {
                    particles.add(new Particle(b.x - b.dx * 0.3f, b.y - b.dy * 0.3f,
                            (float) ((Math.random() - 0.5) * 1.2f * dp), (float) ((Math.random() - 0.5) * 1.2f * dp), 4.2f * dp, Color.parseColor("#FB923C"), 12));
                } else if (b.weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH) {
                    particles.add(new Particle(b.x - b.dx * 0.3f, b.y - b.dy * 0.3f,
                            (float) ((Math.random() - 0.5) * 1.6f * dp), (float) ((Math.random() - 0.5) * 1.6f * dp), 4.6f * dp, Color.parseColor("#F97316"), 13));
                }

                // Obstacle collision (with bounce/ricochet & Barrett wall-pierce)
                boolean hitObstacle = false;
                for (Obstacle ob : obstacles) {
                    float solidR = ob.radius * 0.80f + b.radius;
                    float odx = b.x - ob.x, ody = b.y - ob.y, odist = (float) Math.hypot(odx, ody);
                    if (odist < solidR) {
                        if (b.weaponType == ThriveRealWeaponPack.WEAPON_BARRETT) {
                            createExplosion(b.x, b.y, Color.parseColor("#FDE047"), 3);
                            continue;
                        }
                        if ((b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER || b.weaponType == ThriveWeaponPack.WEAPON_SAWBLADE) && b.bouncesLeft > 0) {
                            b.bouncesLeft--;
                            float nx = (odist > 0.01f) ? (odx / odist) : 1f, ny = (odist > 0.01f) ? (ody / odist) : 0f;
                            float dot = b.dx * nx + b.dy * ny;
                            if (dot < 0f) {
                                float damp = (b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER) ? 0.72f : 0.98f;
                                b.dx = (b.dx - 2f * dot * nx) * damp;
                                b.dy = (b.dy - 2f * dot * ny) * damp;
                            }
                            b.x = ob.x + nx * (solidR + 2f * dp);
                            b.y = ob.y + ny * (solidR + 2f * dp);
                            if (b.piercedEnemies != null) b.piercedEnemies.clear();
                            createExplosion(b.x, b.y, Color.parseColor("#FACC15"), 5);
                            break;
                        }
                        hitObstacle = true;
                        if (isAuthoritative) {
                            if (b.weaponType == WEAPON_ROCKET || b.weaponType == WEAPON_BOMB
                                    || (!b.fromPlayer && (b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER
                                    || b.weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN
                                    || b.weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH
                                    || b.weaponType == ThriveWeaponPack.WEAPON_GRAVITY_GUN))) {
                                triggerRocketExplosion(b.x, b.y, b.fromPlayer, b.sourceCause);
                            } else if (b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER) triggerClusterExplosion(b.x, b.y);
                            else if (b.weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN) triggerJavelinBlast(b.x, b.y);
                            else if (b.weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH) triggerFlashNapalmBlast(b.x, b.y);
                            else if (b.weaponType == ThriveWeaponPack.WEAPON_GRAVITY_GUN) {
                                shockwaves.add(new Shockwave(b.x, b.y, 115f * dp, Color.parseColor("#A855F7")));
                                createExplosion(b.x, b.y, Color.parseColor("#C084FC"), 18);
                                for (int i = enemies.size() - 1; i >= 0; i--) {
                                    Enemy e = enemies.get(i);
                                    if (Math.hypot(e.x - b.x, e.y - b.y) <= 115f * dp + e.radius) {
                                        e.hp -= 85f; floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "CRUSH -85", Color.parseColor("#C084FC")));
                                        if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                    }
                                }
                            } else createExplosion(b.x, b.y, isSpaceMode ? Color.parseColor("#94A3B8") : Color.parseColor("#28C76F"), 3);
                        } else {
                            if (b.fromPlayer && b.damage > 0f) {
                                if (b.weaponType == WEAPON_ROCKET) reportClientAoEHit(b.x, b.y, 120f * dp, 130f, 0.45f, 0, true);
                                else if (b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER) reportClientAoEHit(b.x, b.y, 105f * dp, 110f, 0.40f, 0, true);
                                else if (b.weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN) reportClientAoEHit(b.x, b.y, 150f * dp, 175f, 0.35f, 0, false);
                                else if (b.weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH) reportClientAoEHit(b.x, b.y, 112f * dp, 105f, 0.38f, 3, true);
                                else if (b.weaponType == ThriveWeaponPack.WEAPON_GRAVITY_GUN) reportClientAoEHit(b.x, b.y, 115f * dp, 85f, 0f, 0, false);
                                else createExplosion(b.x, b.y, isSpaceMode ? Color.parseColor("#94A3B8") : Color.parseColor("#28C76F"), 4);
                            } else if (b.weaponType == WEAPON_ROCKET || b.weaponType == WEAPON_BOMB) {
                                triggerVisualExplosionOnly(b.x, b.y);
                            } else {
                                createExplosion(b.x, b.y, isSpaceMode ? Color.parseColor("#94A3B8") : Color.parseColor("#28C76F"), 4);
                            }
                        }
                        break;
                    }
                }
                if (hitObstacle) { bIt.remove(); if (gameOver) return; continue; }

                // Sawblade ricochets off arena border
                float distCenter = (float) Math.hypot(b.x, b.y);
                if (b.weaponType == ThriveWeaponPack.WEAPON_SAWBLADE && distCenter > worldRadius - b.radius && b.bouncesLeft > 0) {
                    b.bouncesLeft--;
                    float nx = -b.x / distCenter, ny = -b.y / distCenter;
                    float dot = b.dx * nx + b.dy * ny;
                    if (dot < 0f) { b.dx -= 2f * dot * nx; b.dy -= 2f * dot * ny; }
                    if (b.piercedEnemies != null) b.piercedEnemies.clear();
                    createExplosion(b.x, b.y, Color.parseColor("#F43F5E"), 6);
                }

                if (b.life <= 0 || distCenter > worldRadius + 100f * dp) {
                    if (isAuthoritative) {
                        if (b.weaponType == WEAPON_ROCKET || b.weaponType == WEAPON_BOMB) triggerRocketExplosion(b.x, b.y, b.fromPlayer, b.sourceCause);
                        else if (b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER) triggerClusterExplosion(b.x, b.y);
                        else if (b.weaponType == ThriveWeaponPack.WEAPON_GRAVITY_GUN) {
                            shockwaves.add(new Shockwave(b.x, b.y, 115f * dp, Color.parseColor("#A855F7")));
                            createExplosion(b.x, b.y, Color.parseColor("#C084FC"), 18);
                            for (int i = enemies.size() - 1; i >= 0; i--) {
                                Enemy e = enemies.get(i);
                                if (Math.hypot(e.x - b.x, e.y - b.y) <= 115f * dp + e.radius) {
                                    e.hp -= 85f; floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "IMPLODE -85", Color.parseColor("#C084FC")));
                                    if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                }
                            }
                        }
                        else if (b.weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN) triggerJavelinBlast(b.x, b.y);
                        else if (b.weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH) triggerFlashNapalmBlast(b.x, b.y);
                    } else if (b.fromPlayer && b.damage > 0f) {
                        if (b.weaponType == WEAPON_ROCKET) reportClientAoEHit(b.x, b.y, 120f * dp, 130f, 0.45f, 0, true);
                        else if (b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER) reportClientAoEHit(b.x, b.y, 105f * dp, 110f, 0.40f, 0, true);
                        else if (b.weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN) reportClientAoEHit(b.x, b.y, 150f * dp, 175f, 0.35f, 0, false);
                        else if (b.weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH) reportClientAoEHit(b.x, b.y, 112f * dp, 105f, 0.38f, 3, true);
                        else if (b.weaponType == ThriveWeaponPack.WEAPON_GRAVITY_GUN) reportClientAoEHit(b.x, b.y, 115f * dp, 85f, 0f, 0, false);
                    } else if (b.weaponType == WEAPON_ROCKET || b.weaponType == WEAPON_BOMB) {
                        triggerVisualExplosionOnly(b.x, b.y);
                    }
                    bIt.remove(); if (gameOver) return; continue;
                }

                if (b.fromPlayer) {
                    if (b.weaponType == ThriveWeaponPack.WEAPON_GRAVITY_GUN) continue;
                    boolean removeBullet = false;
                    for (int i = enemies.size() - 1; i >= 0; i--) {
                        Enemy e = enemies.get(i);
                        if (Math.hypot(b.x - e.x, b.y - e.y) < e.radius + b.radius) {
                            // Visual-only synced bullet (Host/Squadmate shot)
                            if (b.damage <= 0f) {
                                createExplosion(b.x, b.y, Color.parseColor("#38BDF8"), 4);
                                removeBullet = true;
                                break;
                            }

                            // Multiplayer Client: report exact hit to Host by enemy netId
                            if (!isAuthoritative) {
                                if (b.piercedEnemies != null && b.piercedEnemies.contains(e)) continue;
                                if (e.type == ENEMY_KNIFE_RUSHER && b.weaponType != ThriveWeaponPack.WEAPON_SAWBLADE
                                        && Math.hypot(e.x - playerX, e.y - playerY) <= assassinCloseShieldRadius) {
                                    e.slashPhase = 1.0f; createExplosion(b.x, b.y, Color.parseColor("#FDE047"), 5);
                                    if (now - e.lastBlockTextTime > 650) { e.lastBlockTextTime = now; floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "USE KNIFE!", Color.parseColor("#FACC15"))); }
                                    playBeep(ToneGenerator.TONE_PROP_NACK, 20); removeBullet = true; break;
                                }
                                if (b.weaponType == WEAPON_ROCKET) {
                                    reportClientAoEHit(b.x, b.y, 120f * dp, 130f, 0.45f, 0, true); removeBullet = true; break;
                                } else if (b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER) {
                                    reportClientAoEHit(b.x, b.y, 105f * dp, 110f, 0.40f, 0, true); removeBullet = true; break;
                                } else if (b.weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN) {
                                    reportClientAoEHit(b.x, b.y, 150f * dp, 175f, 0.35f, 0, false); removeBullet = true; break;
                                } else if (b.weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH) {
                                    reportClientAoEHit(b.x, b.y, 112f * dp, 105f, 0.38f, 3, true); removeBullet = true; break;
                                }
                                int stFlag = 0;
                                float hitDmg = b.damage;
                                if (b.weaponType == ThriveWeaponPack.WEAPON_CRYO_CANNON) {
                                    stFlag = 1;
                                    if (e.freezeTicks > 0) hitDmg *= 2f;
                                } else if (b.weaponType == ThriveWeaponPack.WEAPON_ACID_SPRAYER) stFlag = 2;
                                else if (b.weaponType == ThriveRealWeaponPack.WEAPON_AA12
                                        || (b.weaponType == ThriveLegendWeaponPack.WEAPON_M249_SAW && "TRACER".equals(b.sourceCause))) stFlag = 3;

                                applyOrReportPlayerHit(i, e, hitDmg, stFlag);
                                createExplosion(b.x, b.y, Color.parseColor("#38BDF8"), 5);
                                if (b.weaponType == ThriveWeaponPack.WEAPON_PLASMA_RIFLE) {
                                    shockwaves.add(new Shockwave(b.x, b.y, 65f * dp, Color.parseColor("#E879F9")));
                                    for (int k = enemies.size() - 1; k >= 0; k--) {
                                        Enemy near = enemies.get(k);
                                        if (near != e && Math.hypot(near.x - b.x, near.y - b.y) <= 65f * dp + near.radius) {
                                            applyOrReportPlayerHit(k, near, 28f, 0);
                                        }
                                    }
                                }
                                boolean fullPierce = (b.weaponType == ThriveWeaponPack.WEAPON_CROSSBOW
                                        || b.weaponType == ThriveWeaponPack.WEAPON_SAWBLADE
                                        || b.weaponType == ThriveRealWeaponPack.WEAPON_BARRETT
                                        || (b.weaponType == ThriveLegendWeaponPack.WEAPON_M1_GARAND && "PING".equals(b.sourceCause)));
                                boolean twoPierce = (b.weaponType == ThriveRealWeaponPack.WEAPON_P90
                                        || b.weaponType == ThriveLegendWeaponPack.WEAPON_STEYR_AUG);
                                if (fullPierce) {
                                    if (b.piercedEnemies != null) b.piercedEnemies.add(e);
                                } else if (twoPierce) {
                                    if (b.piercedEnemies != null) b.piercedEnemies.add(e);
                                    if (b.piercedEnemies == null || b.piercedEnemies.size() >= 2) { removeBullet = true; break; }
                                } else {
                                    removeBullet = true; break;
                                }
                                continue;
                            }
                            if (b.piercedEnemies != null && b.piercedEnemies.contains(e)) continue;

                            // Assassin close-range shield (Ripper Sawblade bypasses it!)
                            float shooterX = (b.ownerId >= 1 && b.ownerId <= 3) ? mpPlayers[b.ownerId].x : playerX;
                            float shooterY = (b.ownerId >= 1 && b.ownerId <= 3) ? mpPlayers[b.ownerId].y : playerY;
                            if (e.type == ENEMY_KNIFE_RUSHER && b.weaponType != ThriveWeaponPack.WEAPON_SAWBLADE
                                    && Math.hypot(e.x - shooterX, e.y - shooterY) <= assassinCloseShieldRadius) {
                                e.slashPhase = 1.0f; createExplosion(b.x, b.y, Color.parseColor("#FDE047"), 5);
                                if (now - e.lastBlockTextTime > 650) { e.lastBlockTextTime = now; floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "USE KNIFE!", Color.parseColor("#FACC15"))); }
                                playBeep(ToneGenerator.TONE_PROP_NACK, 20); removeBullet = true; break;
                            }

                            if (b.weaponType == WEAPON_ROCKET || b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER
                                    || b.weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN || b.weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH) {
                                if (b.ownerId >= 1 && b.ownerId <= 3) {
                                    float rad = 115f * dp;
                                    shockwaves.add(new Shockwave(b.x, b.y, rad, Color.parseColor("#38BDF8")));
                                    createExplosion(b.x, b.y, Color.parseColor("#F97316"), 16);
                                    for (int k = enemies.size() - 1; k >= 0; k--) {
                                        Enemy near = enemies.get(k);
                                        if (Math.hypot(near.x - b.x, near.y - b.y) <= rad + near.radius) {
                                            near.hp -= b.damage;
                                            if (near.hp <= 0) handleEnemyDefeatedBy(k, near, b.ownerId);
                                        }
                                    }
                                } else if (b.weaponType == WEAPON_ROCKET) {
                                    triggerRocketExplosion(b.x, b.y, true, "");
                                } else if (b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER) {
                                    triggerClusterExplosion(b.x, b.y);
                                } else if (b.weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN) {
                                    triggerJavelinBlast(b.x, b.y);
                                } else {
                                    triggerFlashNapalmBlast(b.x, b.y);
                                }
                                removeBullet = true; break;
                            } else if (b.weaponType == ThriveWeaponPack.WEAPON_CROSSBOW || b.weaponType == ThriveWeaponPack.WEAPON_SAWBLADE) {
                                if (b.piercedEnemies != null) b.piercedEnemies.add(e);
                                e.hp -= b.damage;
                                boolean isSaw = (b.weaponType == ThriveWeaponPack.WEAPON_SAWBLADE);
                                createExplosion(b.x, b.y, isSaw ? Color.parseColor("#F43F5E") : Color.parseColor("#38BDF8"), 7);
                                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, (isSaw ? "SLICE -" : "PIERCE -") + (int) b.damage, isSaw ? Color.parseColor("#F43F5E") : Color.parseColor("#7DD3FC")));
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                            } else if (b.weaponType == ThriveWeaponPack.WEAPON_CRYO_CANNON) {
                                boolean wasFrozen = (e.freezeTicks > 0);
                                float dmg = wasFrozen ? (b.damage * 2f) : b.damage;
                                e.freezeTicks = 150;
                                e.hp -= dmg;
                                createExplosion(b.x, b.y, Color.parseColor("#67E8F9"), wasFrozen ? 10 : 6);
                                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, wasFrozen ? "SHATTER -" + (int) dmg : "FROZEN!", Color.parseColor("#67E8F9")));
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                removeBullet = true; break;
                            } else if (b.weaponType == ThriveWeaponPack.WEAPON_ACID_SPRAYER) {
                                e.hp -= b.damage;
                                e.poisonTicks = Math.min(240, e.poisonTicks + 140);
                                e.poisonDmgPerTick = 0.40f;
                                createExplosion(b.x, b.y, Color.parseColor("#84CC16"), 5);
                                if (Math.random() < 0.35) floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "ACID MELT!", Color.parseColor("#A3E635")));
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                removeBullet = true; break;
                            } else if (b.weaponType == ThriveWeaponPack.WEAPON_PLASMA_RIFLE) {
                                e.hp -= b.damage;
                                shockwaves.add(new Shockwave(b.x, b.y, 65f * dp, Color.parseColor("#E879F9")));
                                createExplosion(b.x, b.y, Color.parseColor("#E879F9"), 9);
                                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "PLASMA -" + (int) b.damage, Color.parseColor("#E879F9")));
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                for (int k = enemies.size() - 1; k >= 0; k--) {
                                    Enemy near = enemies.get(k);
                                    if (near != e && Math.hypot(near.x - b.x, near.y - b.y) <= 65f * dp + near.radius) {
                                        near.hp -= 28f;
                                        if (near.hp <= 0) handleEnemyDefeatedBy(k, near, b.ownerId);
                                    }
                                }
                                removeBullet = true; break;
                            } else if (b.weaponType == ThriveRealWeaponPack.WEAPON_BARRETT) {
                                if (b.piercedEnemies != null) b.piercedEnemies.add(e);
                                e.hp -= b.damage;
                                shockwaves.add(new Shockwave(e.x, e.y, 48f * dp, Color.parseColor("#EF4444")));
                                createExplosion(e.x, e.y, Color.parseColor("#FDE047"), 10);
                                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, ".50 CAL -195!", Color.parseColor("#EF4444")));
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                            } else if (b.weaponType == ThriveRealWeaponPack.WEAPON_P90) {
                                if (b.piercedEnemies != null) b.piercedEnemies.add(e);
                                e.hp -= b.damage;
                                createExplosion(b.x, b.y, Color.parseColor("#60A5FA"), 4);
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                if (b.piercedEnemies == null || b.piercedEnemies.size() >= 2) { removeBullet = true; break; }
                            } else if (b.weaponType == ThriveRealWeaponPack.WEAPON_AA12) {
                                e.hp -= b.damage;
                                e.burnTicks = Math.min(200, e.burnTicks + 110);
                                createExplosion(b.x, b.y, Color.parseColor("#F97316"), 5);
                                if (Math.random() < 0.28) floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "IGNITED!", Color.parseColor("#FB923C")));
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                removeBullet = true; break;
                            } else if (b.weaponType == ThriveRealWeaponPack.WEAPON_AK47 || b.weaponType == ThriveRealWeaponPack.WEAPON_TOMMY) {
                                e.hp -= b.damage;
                                float bSpd = Math.max(1f, (float) Math.hypot(b.dx, b.dy));
                                float kb = (b.weaponType == ThriveRealWeaponPack.WEAPON_AK47 ? 11f : 7.5f) * dp;
                                e.x += (b.dx / bSpd) * kb; e.y += (b.dy / bSpd) * kb;
                                resolveEntityObstacleCollisions(false, e);
                                createExplosion(b.x, b.y, Color.parseColor("#F59E0B"), 5);
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                removeBullet = true; break;
                            } else if (b.weaponType == ThriveRealWeaponPack.WEAPON_REVOLVER && "CRIT".equals(b.sourceCause)) {
                                e.hp -= b.damage;
                                shockwaves.add(new Shockwave(e.x, e.y, 42f * dp, Color.parseColor("#FDE047")));
                                createExplosion(e.x, e.y, Color.parseColor("#FEF08A"), 11);
                                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "HEADSHOT -145!", Color.parseColor("#FDE047")));
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                removeBullet = true; break;
                            } else if (b.weaponType == ThriveLegendWeaponPack.WEAPON_M1_GARAND && "PING".equals(b.sourceCause)) {
                                if (b.piercedEnemies != null) b.piercedEnemies.add(e);
                                e.hp -= b.damage;
                                shockwaves.add(new Shockwave(e.x, e.y, 40f * dp, Color.parseColor("#FDE047")));
                                createExplosion(e.x, e.y, Color.parseColor("#FACC15"), 10);
                                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "PING -132!", Color.parseColor("#FDE047")));
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                            } else if (b.weaponType == ThriveLegendWeaponPack.WEAPON_STEYR_AUG) {
                                if (b.piercedEnemies != null) b.piercedEnemies.add(e);
                                e.hp -= b.damage;
                                createExplosion(b.x, b.y, Color.parseColor("#4ADE80"), 5);
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                if (b.piercedEnemies == null || b.piercedEnemies.size() >= 2) { removeBullet = true; break; }
                            } else if (b.weaponType == ThriveLegendWeaponPack.WEAPON_M249_SAW && "TRACER".equals(b.sourceCause)) {
                                e.hp -= b.damage;
                                e.burnTicks = Math.min(200, e.burnTicks + 95);
                                createExplosion(b.x, b.y, Color.parseColor("#F97316"), 6);
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                removeBullet = true; break;
                            } else if (b.weaponType == ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL) {
                                e.hp -= b.damage;
                                float bSpd = Math.max(1f, (float) Math.hypot(b.dx, b.dy));
                                e.x += (b.dx / bSpd) * 9f * dp; e.y += (b.dy / bSpd) * 9f * dp;
                                resolveEntityObstacleCollisions(false, e);
                                createExplosion(b.x, b.y, Color.parseColor("#FB923C"), 4);
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                removeBullet = true; break;
                            } else {
                                e.hp -= b.damage;
                                createExplosion(b.x, b.y, b.weaponType == WEAPON_FLAMETHROWER ? Color.parseColor("#FB923C") : Color.parseColor("#EF4444"), 5);
                                if (b.weaponType == WEAPON_SNIPER) floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "SNIPED -220!", Color.parseColor("#EF4444")));
                                else if (b.weaponType == WEAPON_FLAMETHROWER) floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "BURN -" + (int) b.damage, Color.parseColor("#FB923C")));
                                if (e.hp <= 0) handleEnemyDefeatedBy(i, e, b.ownerId);
                                removeBullet = true; break;
                            }
                        }
                    }
                    if (removeBullet) bIt.remove();
                } else if (isAuthoritative && localAlive && Math.hypot(b.x - playerX, b.y - playerY) < playerRadius + b.radius) {
                    if (b.weaponType == WEAPON_ROCKET || b.weaponType == WEAPON_BOMB
                            || b.weaponType == ThriveWeaponPack.WEAPON_GRENADE_LAUNCHER
                            || b.weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN
                            || b.weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH
                            || b.weaponType == ThriveWeaponPack.WEAPON_GRAVITY_GUN) {
                        triggerRocketExplosion(b.x, b.y, false, b.sourceCause);
                    }
                    else { createExplosion(b.x, b.y, Color.parseColor("#38BDF8"), 6); damagePlayer(b.damage, b.sourceCause); }
                    bIt.remove();
                    if (gameOver) return;
                } else if (!isAuthoritative && !b.fromPlayer) {
                    if (localAlive && Math.hypot(b.x - playerX, b.y - playerY) < playerRadius + b.radius) {
                        if (b.weaponType == WEAPON_ROCKET || b.weaponType == WEAPON_BOMB) triggerVisualExplosionOnly(b.x, b.y);
                        else createExplosion(b.x, b.y, Color.parseColor("#38BDF8"), 6);
                        bIt.remove();
                    } else {
                        for (int s = 0; s < 4; s++) {
                            if (s == myMpSlotId || !mpPlayers[s].connected || mpPlayers[s].dead) continue;
                            if (Math.hypot(b.x - mpPlayers[s].x, b.y - mpPlayers[s].y) < playerRadius + b.radius) {
                                if (b.weaponType == WEAPON_ROCKET || b.weaponType == WEAPON_BOMB) triggerVisualExplosionOnly(b.x, b.y);
                                else createExplosion(b.x, b.y, Color.parseColor("#38BDF8"), 5);
                                bIt.remove();
                                break;
                            }
                        }
                    }
                }
            }
            if (!pendingBullets.isEmpty()) {
                bullets.addAll(pendingBullets);
                pendingBullets.clear();
            }

            if (isAuthoritative) {
                if (updateEnemiesWithIndependentAI(now)) return;
                updateGoldenPowerUpsAndShadows(now);
            }

            if (isMultiplayer) {
                updateMultiplayerTick(now);
                if (gameOver) return;
            }

            Iterator<Pickup> pIt = pickups.iterator();
            while (pIt.hasNext()) {
                Pickup pk = pIt.next(); pk.life--;
                if (pk.life <= 0) { pIt.remove(); continue; }
                if (localAlive && Math.hypot(playerX - pk.x, playerY - pk.y) < playerRadius + 24f * dp) {
                    if (pk.kind == 0) {
                        if (playerHP < maxHP && storedHealthKits == 0) {
                            applyHealthKitHeal(true);
                        } else {
                            storedHealthKits++;
                            createExplosion(pk.x, pk.y, Color.parseColor("#4CD964"), 6);
                            floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "+1 MEDKIT (" + storedHealthKits + ")", Color.parseColor("#4ADE80")));
                            playBeep(ToneGenerator.TONE_PROP_ACK, 35);
                        }
                    } else if (pk.kind == 1) {
                        if (playerShield < maxShield && storedShields == 0) {
                            applyShieldFullRecharge(true);
                        } else {
                            storedShields++;
                            createExplosion(pk.x, pk.y, Color.parseColor("#29B6F6"), 6);
                            floatingTexts.add(new FloatingText(playerX, playerY - playerRadius, "+1 SHIELD (" + storedShields + ")", Color.parseColor("#38BDF8")));
                            playBeep(ToneGenerator.TONE_PROP_ACK, 35);
                        }
                    } else {
                        int wMap = ThriveWeaponPack.mapPickupKindToWeapon(pk.kind);
                        equipWeapon(wMap); createExplosion(pk.x, pk.y, Color.parseColor("#FACC15"), 10);
                    }
                    pIt.remove();
                }
            }
        }

        if (isMoonlightMode) for (Star s : stars) { s.x += (float) Math.cos(starPhase + s.phase) * 0.45f * dp; s.y += (float) Math.sin(starPhase * 0.8f + s.phase) * 0.45f * dp; }
        for (int i = laserBeams.size() - 1; i >= 0; i--) if (--laserBeams.get(i).life <= 0) laserBeams.remove(i);
        for (int i = lightningBolts.size() - 1; i >= 0; i--) if (--lightningBolts.get(i).life <= 0) lightningBolts.remove(i);
        for (int i = shells.size() - 1; i >= 0; i--) { ShellCasing sc = shells.get(i); sc.x += sc.dx; sc.y += sc.dy; sc.dx *= 0.88f; sc.dy *= 0.88f; sc.rot += sc.rotSpd; if (--sc.life <= 0) shells.remove(i); }
        for (int i = floatingTexts.size() - 1; i >= 0; i--) { FloatingText ft = floatingTexts.get(i); ft.y -= 1.2f * dp; if (--ft.life <= 0) floatingTexts.remove(i); }
        for (int i = particles.size() - 1; i >= 0; i--) { Particle p = particles.get(i); p.x += p.dx; p.y += p.dy; p.dx *= 0.92f; p.dy *= 0.92f; if (--p.life <= 0) particles.remove(i); }
        for (int i = shockwaves.size() - 1; i >= 0; i--) { Shockwave sw = shockwaves.get(i); sw.currentRadius += (sw.maxRadius - sw.currentRadius) * 0.25f; sw.alpha -= 14; if (sw.alpha <= 0) shockwaves.remove(i); }
        for (int i = healPlusEffects.size() - 1; i >= 0; i--) { HealPlus hp = healPlusEffects.get(i); hp.x += hp.dx; hp.y += hp.dy; if (--hp.life <= 0) healPlusEffects.remove(i); }
        // Update cracked-earth craters & 3D ballistic mud/debris clods
        for (int i = groundCraters.size() - 1; i >= 0; i--) {
            GroundCrater gc = groundCraters.get(i);
            if (gc.expand < 1f) gc.expand = Math.min(1f, gc.expand + 0.16f);
            if (--gc.life <= 0) groundCraters.remove(i);
        }
        for (int i = mudClods.size() - 1; i >= 0; i--) {
            MudClod mc = mudClods.get(i);
            mc.x += mc.dx; mc.y += mc.dy;
            mc.z += mc.vz;
            if (mc.z > 0f) {
                mc.vz -= 0.44f * dp;
                mc.rot += mc.rotSpd;
            } else {
                mc.z = 0f;
                if (Math.abs(mc.vz) > 1.4f * dp) {
                    mc.vz = -mc.vz * 0.28f;
                    mc.dx *= 0.45f; mc.dy *= 0.45f;
                } else {
                    mc.vz = 0f; mc.dx *= 0.65f; mc.dy *= 0.65f;
                }
            }
            if (--mc.life <= 0) mudClods.remove(i);
        }

        // Update Charged Flying Hammer (seeks nearest enemy, kills on impact, then returns to player's hand)
        if (flyingHammer != null) {
            flyingHammer.life--;
            flyingHammer.spinDeg = (flyingHammer.spinDeg + 30f) % 360f;

            // Golden trail sparks while flying
            if (flyingHammer.life % 2 == 0) {
                particles.add(new Particle(flyingHammer.x, flyingHammer.y,
                        (float) ((Math.random() - 0.5) * 1.8f * dp), (float) ((Math.random() - 0.5) * 1.8f * dp),
                        3.6f * dp, Color.parseColor("#FACC15"), 10));
            }

            if (!flyingHammer.returning) {
                // Re-acquire nearest enemy if original target already died
                if (flyingHammer.targetEnemy == null || !enemies.contains(flyingHammer.targetEnemy)) {
                    Enemy nextNearest = null; float bestD = Float.MAX_VALUE;
                    for (Enemy e : enemies) {
                        float d = (float) Math.hypot(e.x - flyingHammer.x, e.y - flyingHammer.y);
                        if (d < bestD) { bestD = d; nextNearest = e; }
                    }
                    flyingHammer.targetEnemy = nextNearest;
                }
                float tx = (flyingHammer.targetEnemy != null) ? flyingHammer.targetEnemy.x : flyingHammer.destX;
                float ty = (flyingHammer.targetEnemy != null) ? flyingHammer.targetEnemy.y : flyingHammer.destY;
                float dx = tx - flyingHammer.x, dy = ty - flyingHammer.y;
                float dist = (float) Math.hypot(dx, dy);
                float flySpd = 21.5f * dp;

                if (dist <= flySpd + (flyingHammer.targetEnemy != null ? flyingHammer.targetEnemy.radius : 12f * dp)) {
                    flyingHammer.x = tx; flyingHammer.y = ty;
                    spawnRealisticHammerImpact(tx, ty, 132f * dp);
                    screenShake = Math.max(screenShake, 15f * dp);
                    triggerVibration(75);
                    playSynthesizedWeaponSound(99, 0);

                    if (flyingHammer.targetEnemy != null) {
                        int eIdx = enemies.indexOf(flyingHammer.targetEnemy);
                        if (eIdx >= 0) {
                            Enemy victim = flyingHammer.targetEnemy;
                            float lethalDmg = Math.max(victim.hp + 50f, 500f);
                            floatingTexts.add(new FloatingText(victim.x, victim.y - victim.radius, "SMASHED!", Color.parseColor("#FDE047")));
                            // Kills nearest enemy without incrementing hammerKillCounter (preserves exact 10-enemy gap)
                            applyOrReportPlayerHit(eIdx, victim, lethalDmg, 1);
                        }
                    }
                    // Immediately return to player's hand
                    flyingHammer.returning = true;
                } else if (dist > 0.01f) {
                    flyingHammer.x += (dx / dist) * flySpd;
                    flyingHammer.y += (dy / dist) * flySpd;
                }
            } else {
                // Return flight homing directly back to player's live hand position
                float dx = playerX - flyingHammer.x, dy = playerY - flyingHammer.y;
                float dist = (float) Math.hypot(dx, dy);
                float retSpd = 23.5f * dp;
                if (dist <= playerRadius + 18f * dp || flyingHammer.life <= 0) {
                    flyingHammer = null;
                    ThriveLegendWeaponPack.hammerInFlight = false;
                    createExplosion(playerX, playerY, Color.parseColor("#FDE047"), 8);
                    triggerVibration(25);
                    playBeep(ToneGenerator.TONE_PROP_ACK, 30);
                } else {
                    flyingHammer.x += (dx / dist) * retSpd;
                    flyingHammer.y += (dy / dist) * retSpd;
                }
            }
        }
        if (isPlayerFemale) {
            playerHairChain.update(playerX, playerY, playerAngle, playerRadius, starPhase, isSpaceMode);
        }
        if (playing && currentWeapon == ThriveLegendWeaponPack.WEAPON_SCYTHE
                && ThriveLegendWeaponPack.isScytheRedGlowActive(now) && Math.random() < 0.55) {
            float eAng = playerAngle + (float) ((Math.random() - 0.5) * 1.4);
            float eDist = playerRadius * (1.2f + (float) Math.random() * 1.4f);
            particles.add(new Particle(playerX + (float) Math.cos(eAng) * eDist,
                    playerY + (float) Math.sin(eAng) * eDist,
                    (float) ((Math.random() - 0.5) * 2.2f * dp), (float) ((Math.random() - 0.5) * 2.2f * dp),
                    (2.2f + (float) Math.random() * 2.0f) * dp, Color.parseColor("#EF4444"), 14));
        }
        for (Enemy e : enemies) {
            if (e.type == ENEMY_ELECTRIC || (e.type == ENEMY_DWELLER && e.isFemale && e.dwellerState >= 1)) {
                if (e.hairChain == null) e.hairChain = new ThriveCharacterRenderer.HairPhysicsChain();
                e.hairChain.update(e.x, e.y, e.angle, e.radius, starPhase, isSpaceMode);
            }
        }

        camX += (playerX - camX) * 0.14f; camY += (playerY - camY) * 0.14f;
        screenShake = (screenShake > 0.4f) ? (screenShake * 0.85f) : 0f;

        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(groundColor);
        if (isSpaceMode) {
            spaceRenderer.drawRealisticSpaceBackdrop(canvas, screenW, screenH, camX, camY, starPhase);
        }

        float shakeX = (float) ((Math.random() - 0.5) * screenShake), shakeY = (float) ((Math.random() - 0.5) * screenShake);
        canvas.save();
        canvas.translate(screenW / 2f + shakeX, screenH / 2f + shakeY);
        canvas.scale(camZoom, camZoom);
        canvas.translate(-camX, -camY);

        float viewW = screenW / camZoom, viewH = screenH / camZoom;

        if (!isSpaceMode) {
            natureRenderer.drawRealisticGround(canvas, camX - viewW, camY - viewH, camX + viewW, camY + viewH, isMoonlightMode);
            drawSunnyMeadowGlades(canvas);
            drawGrassTufts(canvas, viewW, viewH);
        } else {
            drawSpaceStarsOrFireflies(canvas, viewW, viewH);
        }

        if (isSpaceMode) {
            spaceRenderer.drawSpaceZoneBorder(canvas, worldRadius, starPhase);
        } else {
            strokePaint.setColor(Color.parseColor("#E11D48"));
            strokePaint.setStrokeWidth(14f * dp); canvas.drawCircle(0, 0, worldRadius, strokePaint);
            strokePaint.setColor(Color.parseColor("#FBBF24"));
            strokePaint.setStrokeWidth(3.5f * dp); canvas.drawCircle(0, 0, worldRadius - 7f * dp, strokePaint);
        }

        for (OutZoneDecoration dec : outZoneDecorations) {
            if (dec.x < camX - viewW - 60f * dp || dec.x > camX + viewW + 60f * dp || dec.y < camY - viewH - 60f * dp || dec.y > camY + viewH + 60f * dp) continue;
            drawOutZoneDecoration(canvas, dec);
        }

        paint.setStyle(Paint.Style.FILL);
        for (ShellCasing sc : shells) {
            canvas.save(); canvas.translate(sc.x, sc.y); canvas.rotate(sc.rot);
            paint.setColor(sc.color); paint.setAlpha(Math.min(255, sc.life * 8));
            tempRect.set(-3.2f * dp, -1.4f * dp, 3.2f * dp, 1.4f * dp); canvas.drawRoundRect(tempRect, 1f * dp, 1f * dp, paint);
            canvas.restore();
        }
        paint.setAlpha(255);
        drawGroundCraters(canvas);

        if (playing && !gameOver && !(isMultiplayer && mpLocalDead) && !isCapturingSnapshot && aimPointerId != -1) drawWeaponScopeSight(canvas);

        for (Pickup pk : pickups) drawPickupItem(canvas, pk);
        if (groundPowerUp != null) {
            ThrivePowerUpPack.drawGroundPowerUp(canvas, groundPowerUp.x, groundPowerUp.y, groundPowerUp.type, dp, starPhase, paint, strokePaint, tempPath, tempRect);
        }
        for (Bullet b : bullets) drawProjectile(canvas, b);

        for (LaserBeam lb : laserBeams) {
            float alphaRatio = lb.life / (float) lb.maxLife;
            strokePaint.setColor(lb.color); strokePaint.setAlpha((int) (110 * alphaRatio));
            strokePaint.setStrokeWidth(13f * dp * alphaRatio);
            canvas.drawLine(lb.x1, lb.y1, lb.x2, lb.y2, strokePaint);
            strokePaint.setColor(Color.WHITE); strokePaint.setAlpha((int) (240 * alphaRatio));
            strokePaint.setStrokeWidth(4.5f * dp * alphaRatio);
            canvas.drawLine(lb.x1, lb.y1, lb.x2, lb.y2, strokePaint);
        }
        strokePaint.setAlpha(255);

        for (LightningBolt lt : lightningBolts) {
            float alphaRatio = lt.life / (float) lt.maxLife;
            strokePaint.setColor(Color.parseColor("#38BDF8")); strokePaint.setAlpha((int) (180 * alphaRatio));
            strokePaint.setStrokeWidth(6.5f * dp);
            canvas.drawPath(lt.boltPath, strokePaint);
            strokePaint.setColor(Color.WHITE); strokePaint.setAlpha((int) (255 * alphaRatio));
            strokePaint.setStrokeWidth(2.2f * dp);
            canvas.drawPath(lt.boltPath, strokePaint);
        }
        strokePaint.setAlpha(255);

        for (Shockwave sw : shockwaves) {
            strokePaint.setColor(sw.color); strokePaint.setAlpha(Math.max(0, sw.alpha)); strokePaint.setStrokeWidth(6f * dp);
            canvas.drawCircle(sw.x, sw.y, sw.currentRadius, strokePaint);
        }
        strokePaint.setAlpha(255);

        for (Obstacle ob : obstacles) { if (isSpaceMode) drawAsteroid(canvas, ob); else drawTexturedTree(canvas, ob); }

        for (Enemy e : enemies) {
            if (e.type == ENEMY_KNIFE_RUSHER && Math.hypot(e.x - playerX, e.y - playerY) <= assassinCloseShieldRadius) {
                strokePaint.setColor(Color.parseColor("#FACC15")); strokePaint.setStrokeWidth(2.6f * dp);
                canvas.drawCircle(e.x, e.y, e.radius * 1.45f, strokePaint);
            }
            if (e.type == ENEMY_DWELLER) {
                characterRenderer.drawDwellerCharacter(canvas, e.x, e.y, e.radius, e.angle,
                        e.isFemale, e.dwellerState, e.dwellerTransform, e.dwellerWeapon,
                        e.walkPhase, e.recoilOffset, e.slashPhase,
                        isSpaceMode, isMoonlightMode, starPhase, e.hairChain, this::drawTopDownGun);
            } else {
                int eWeapon = getEnemyWeaponType(e.type);
                drawHumanCharacter(canvas, e.x, e.y, e.radius, e.angle, false, e.type, eWeapon, e.walkPhase, e.recoilOffset, e.slashPhase, true, e.hairChain);
            }
            if (e.freezeTicks > 0) {
                paint.setStyle(Paint.Style.FILL); paint.setColor(Color.parseColor("#5522D3EE"));
                canvas.drawCircle(e.x, e.y, e.radius * 1.18f, paint);
                strokePaint.setColor(Color.parseColor("#CFFAFE")); strokePaint.setStrokeWidth(2.2f * dp);
                canvas.drawCircle(e.x, e.y, e.radius * 1.18f, strokePaint);
            }
            if (e.poisonTicks > 0) {
                strokePaint.setColor(Color.parseColor("#84CC16")); strokePaint.setStrokeWidth(2.2f * dp);
                canvas.drawCircle(e.x, e.y, e.radius * 1.30f, strokePaint);
            }
            if (e.burnTicks > 0) {
                strokePaint.setColor(Color.parseColor("#F97316")); strokePaint.setStrokeWidth(2.2f * dp);
                canvas.drawCircle(e.x, e.y, e.radius * 1.24f, strokePaint);
            }
            if (e.bleedTicks > 0) {
                strokePaint.setColor(Color.parseColor("#DC2626")); strokePaint.setStrokeWidth(2.2f * dp);
                canvas.drawCircle(e.x, e.y, e.radius * 1.36f, strokePaint);
            }

            float bw = e.radius * 2.1f, bh = 5f * dp, bx = e.x - bw / 2f, by = e.y - e.radius - 15f * dp;
            paint.setStyle(Paint.Style.FILL); paint.setColor(Color.parseColor("#66000000")); canvas.drawRect(bx, by, bx + bw, by + bh, paint);
            paint.setColor(isSpaceMode ? Color.parseColor("#C084FC") : Color.parseColor("#EF4444"));
            canvas.drawRect(bx, by, bx + bw * Math.max(0f, e.hp / e.maxHp), by + bh, paint);
            if (e.type == ENEMY_DWELLER) {
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setTextSize((e.dwellerState == 2 ? 10.5f : 8.8f) * dp);
                textPaint.setColor(e.dwellerState == 2 ? Color.parseColor("#FF4D5A") : Color.parseColor("#FDA4AF"));
                canvas.drawText(e.dwellerState == 2 ? "DWELLER" : "Dweller", e.x, by - 4f * dp, textPaint);
            }
        }

        for (ShadowSoldier s : shadowSoldiers) {
            ThrivePowerUpPack.drawShadowSoldier(canvas, s.x, s.y, 20f * dp, s.angle, s.walkPhase, s.slashPhase, dp, starPhase, paint, strokePaint, tempPath, tempRect);
        }
        if (autoAimPowerUpTarget != null && activePowerUpType == ThrivePowerUpPack.POWERUP_STRAWBERRY) {
            strokePaint.setColor(Color.parseColor("#FB923C")); strokePaint.setStrokeWidth(2.4f * dp);
            canvas.drawCircle(autoAimPowerUpTarget.x, autoAimPowerUpTarget.y, autoAimPowerUpTarget.radius * 1.42f, strokePaint);
        }


        if (isMultiplayer) {
            for (int s = 0; s < 4; s++) {
                if (s == myMpSlotId || !mpPlayers[s].connected) continue;
                RemotePlayer rp = mpPlayers[s];
                if (!rp.dead) {
                    drawHumanCharacter(canvas, rp.x, rp.y, playerRadius, rp.angle, true, rp.female, -1, rp.weapon,
                            rp.walkPhase, rp.recoilOffset, rp.slashPhase, true, rp.hairChain);
                    float fbw = playerRadius * 2.5f, fbh = 4.8f * dp, fbx = rp.x - fbw / 2f;
                    float fShieldY = rp.y - playerRadius - 24f * dp, fHpY = fShieldY + fbh + 3.0f * dp;
                    paint.setStyle(Paint.Style.FILL); paint.setColor(Color.parseColor("#88000000"));
                    canvas.drawRect(fbx, fShieldY, fbx + fbw, fShieldY + fbh, paint);
                    canvas.drawRect(fbx, fHpY, fbx + fbw, fHpY + fbh, paint);
                    paint.setColor(Color.parseColor("#29B6F6"));
                    canvas.drawRect(fbx, fShieldY, fbx + fbw * Math.max(0f, Math.min(1f, rp.shield / maxShield)), fShieldY + fbh, paint);
                    paint.setColor(Color.parseColor("#4CD964"));
                    canvas.drawRect(fbx, fHpY, fbx + fbw * Math.max(0f, Math.min(1f, rp.hp / maxHP)), fHpY + fbh, paint);
                    textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(9.5f * dp); textPaint.setColor(Color.parseColor("#7DD3FC"));
                    canvas.drawText(rp.name, rp.x, fShieldY - 4f * dp, textPaint);
                } else {
                    int fSec = Math.max(1, (int) Math.ceil(Math.max(0L, rp.respawnUntilMs - System.currentTimeMillis()) / 1000.0));
                    strokePaint.setColor(Color.parseColor("#FB7185")); strokePaint.setStrokeWidth(2.6f * dp);
                    canvas.drawCircle(rp.x, rp.y, playerRadius * (1.1f + 0.12f * (float) Math.sin(starPhase * 4f)), strokePaint);
                    textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(10f * dp); textPaint.setColor(Color.parseColor("#FDA4AF"));
                    canvas.drawText(rp.name + " DOWN (" + fSec + "s)", rp.x, rp.y - playerRadius - 6f * dp, textPaint);
                }
            }
        }

        boolean playerJetpackFiring = (Math.hypot(moveDX, moveDY) > 0.08f);
        if (isMultiplayer && mpLocalDead) {
            // Downed ring while waiting 5s to respawn
            strokePaint.setColor(Color.parseColor("#EF4444")); strokePaint.setStrokeWidth(3.0f * dp);
            canvas.drawCircle(playerX, playerY, playerRadius * (1.15f + 0.14f * (float) Math.sin(starPhase * 4.5f)), strokePaint);
        } else {
            if (activePowerUpType == ThrivePowerUpPack.POWERUP_APPLE) {
                float r4 = playerRadius * 4f;
                int layer = canvas.saveLayerAlpha(playerX - r4, playerY - r4, playerX + r4, playerY + r4, 90);
                drawHumanCharacter(canvas, playerX, playerY, playerRadius, playerAngle, true, isPlayerFemale, -1, currentWeapon,
                        playerWalkPhase, playerRecoilOffset, playerSlashPhase, playerJetpackFiring, playerHairChain);
                canvas.restoreToCount(layer);
                strokePaint.setColor(Color.parseColor("#88FDE047")); strokePaint.setStrokeWidth(2.0f * dp);
                canvas.drawCircle(playerX, playerY, playerRadius * 1.35f, strokePaint);
            } else {
                drawHumanCharacter(canvas, playerX, playerY, playerRadius, playerAngle, true, isPlayerFemale, -1, currentWeapon,
                        playerWalkPhase, playerRecoilOffset, playerSlashPhase, playerJetpackFiring, playerHairChain);
                if (activePowerUpType == ThrivePowerUpPack.POWERUP_CHERRY) {
                    paint.setStyle(Paint.Style.FILL); paint.setColor(Color.parseColor("#2A38BDF8"));
                    canvas.drawCircle(playerX, playerY, playerRadius * 1.55f, paint);
                    strokePaint.setColor(Color.parseColor("#FDE047")); strokePaint.setStrokeWidth(2.8f * dp);
                    canvas.drawCircle(playerX, playerY, playerRadius * 1.55f, strokePaint);
                } else if (activePowerUpType == ThrivePowerUpPack.POWERUP_BANANA) {
                    strokePaint.setColor(Color.parseColor("#FACC15")); strokePaint.setStrokeWidth(2.2f * dp);
                    canvas.drawCircle(playerX, playerY, playerRadius * 1.40f, strokePaint);
                }
            }
            if (playerSyringePhase > 0f) {
                characterRenderer.drawSyringeInjection(canvas, playerX, playerY, playerRadius, playerAngle,
                        isPlayerFemale, playerSyringePhase, isSpaceMode, isMoonlightMode);
            }

            float barW = playerRadius * 2.6f, barH = 5.5f * dp, barX = playerX - barW / 2f, shieldY = playerY - playerRadius - 25f * dp, hpY = shieldY + barH + 3.5f * dp;
            paint.setStyle(Paint.Style.FILL); paint.setColor(Color.parseColor("#77000000"));
            canvas.drawRect(barX, shieldY, barX + barW, shieldY + barH, paint); canvas.drawRect(barX, hpY, barX + barW, hpY + barH, paint);
            paint.setColor(Color.parseColor("#29B6F6")); canvas.drawRect(barX, shieldY, barX + barW * (playerShield / maxShield), shieldY + barH, paint);
            paint.setColor(Color.parseColor("#4CD964")); canvas.drawRect(barX, hpY, barX + barW * (playerHP / maxHP), hpY + barH, paint);
            if (isMultiplayer) {
                textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(9.5f * dp); textPaint.setColor(Color.parseColor("#FDE047"));
                canvas.drawText(myPlayerName, playerX, shieldY - 5f * dp, textPaint);
            }
        }

        if (isMoonlightMode) drawSpaceStarsOrFireflies(canvas, viewW, viewH);

        paint.setStyle(Paint.Style.FILL);
        for (Particle p : particles) {
            paint.setColor(p.color); paint.setAlpha((int) (255f * ((float) p.life / p.maxLife)));
            canvas.drawCircle(p.x, p.y, p.radius, paint);
        }
        paint.setAlpha(255);
        for (HealPlus hp : healPlusEffects) {
            int a = (int) (255f * (hp.life / (float) hp.maxLife));
            float arm = hp.size, thick = hp.size * 0.36f;
            paint.setColor(Color.parseColor("#16A34A")); paint.setAlpha(a);
            canvas.drawRoundRect(hp.x - arm - 0.8f * dp, hp.y - thick - 0.8f * dp, hp.x + arm + 0.8f * dp, hp.y + thick + 0.8f * dp, 1.5f * dp, 1.5f * dp, paint);
            canvas.drawRoundRect(hp.x - thick - 0.8f * dp, hp.y - arm - 0.8f * dp, hp.x + thick + 0.8f * dp, hp.y + arm + 0.8f * dp, 1.5f * dp, 1.5f * dp, paint);
            paint.setColor(Color.parseColor("#4ADE80")); paint.setAlpha(a);
            canvas.drawRect(hp.x - arm, hp.y - thick, hp.x + arm, hp.y + thick, paint);
            canvas.drawRect(hp.x - thick, hp.y - arm, hp.x + thick, hp.y + arm, paint);
        }
        paint.setAlpha(255);
        drawMudClods(canvas);
        if (flyingHammer != null) {
            ThriveLegendWeaponPack.drawFlyingWarHammer(canvas, flyingHammer.x, flyingHammer.y,
                    playerRadius, dp, flyingHammer.spinDeg, starPhase, paint, strokePaint, tempPath, tempRect);
        }

        Typeface bloomTypeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC);
        Paint strokePaintFT = new Paint(Paint.ANTI_ALIAS_FLAG);
        strokePaintFT.setTypeface(bloomTypeface);
        strokePaintFT.setTextSize(16f * dp);
        strokePaintFT.setStyle(Paint.Style.STROKE);
        strokePaintFT.setStrokeWidth(3f * dp);
        strokePaintFT.setStrokeJoin(Paint.Join.ROUND);
        strokePaintFT.setTextAlign(Paint.Align.CENTER);

        Paint fillPaintFT = new Paint(Paint.ANTI_ALIAS_FLAG);
        fillPaintFT.setTypeface(bloomTypeface);
        fillPaintFT.setTextSize(16f * dp);
        fillPaintFT.setStyle(Paint.Style.FILL);
        fillPaintFT.setTextAlign(Paint.Align.CENTER);

        for (FloatingText ft : floatingTexts) {
            int alpha = Math.min(255, ft.life * 10);
            String t = ft.text.toUpperCase();

            int strokeColor = Color.parseColor("#14532D");
            int topColor = Color.parseColor("#86EFAC");

            if (t.contains("ZAP")) {
                strokeColor = Color.parseColor("#1E3A8A");
                topColor = Color.parseColor("#60A5FA");
            } else if (t.contains("SLASH") || t.contains("SPLASH")) {
                strokeColor = Color.parseColor("#374151");
                topColor = Color.parseColor("#D1D5DB");
            } else if (t.contains("LASER")) {
                strokeColor = Color.parseColor("#7F1D1D");
                topColor = Color.parseColor("#F87171");
            } else if (t.contains("BURN")) {
                strokeColor = Color.parseColor("#7C2D12");
                topColor = Color.parseColor("#FB923C");
            } else if (t.contains("+")) {
                strokeColor = Color.parseColor("#14532D");
                topColor = Color.parseColor("#86EFAC");
            } else {
                float[] hsv = new float[3];
                Color.colorToHSV(ft.color, hsv);
                topColor = ft.color;
                hsv[2] = Math.max(0.1f, hsv[2] * 0.4f);
                strokeColor = Color.HSVToColor(hsv);
            }

            strokePaintFT.setColor(strokeColor);
            strokePaintFT.setAlpha(alpha);
            canvas.drawText(ft.text, ft.x, ft.y, strokePaintFT);

            Shader gradient = new LinearGradient(0, ft.y - 14f * dp, 0, ft.y + 2f * dp,
                    topColor, Color.WHITE, Shader.TileMode.CLAMP);
            fillPaintFT.setShader(gradient);
            fillPaintFT.setAlpha(alpha);
            canvas.drawText(ft.text, ft.x, ft.y, fillPaintFT);
        }
        canvas.restore();

        drawAtmosphericLighting(canvas);
        if (!isCapturingSnapshot) {
            drawLeftMinimap(canvas);
            drawRightSmartPillWeaponHud(canvas);

            if (activePowerUpType != -1) {
                long remMs = Math.max(0L, activePowerUpEndTime - System.currentTimeMillis());
                ThrivePowerUpPack.drawActivePowerUpHud(canvas, screenW, screenH, dp,
                        activePowerUpType, remMs, shadowKillsRemaining,
                        hudPillBgColor, hudBoxBgColor, hudTitleColor, hudSubTextColor,
                        paint, strokePaint, textPaint, subTextPaint, tempPath, tempRect);
            }
            drawJoysticks(canvas);
            if (isMultiplayer) drawMultiplayerRespawnHud(canvas);
        }
    }

    private void drawWeaponScopeSight(Canvas canvas) {
        float scopeDist = getWeaponScopeDistance(currentWeapon);
        float cos = (float) Math.cos(playerAngle), sin = (float) Math.sin(playerAngle);
        boolean isMelee = (currentWeapon == WEAPON_KNIFE || currentWeapon == ThriveRealWeaponPack.WEAPON_KATANA
                || ThriveLegendWeaponPack.isLegendMeleeWeapon(currentWeapon));
        float forwardOffset = isMelee ? (playerRadius * 1.35f) : (playerRadius * 2.05f - playerRecoilOffset);
        float rightHandOffset = isMelee ? (playerRadius * 0.58f) : (playerRadius * 0.36f);
        float startX = playerX + cos * forwardOffset - sin * rightHandOffset;
        float startY = playerY + sin * forwardOffset + cos * rightHandOffset;

        int scopeColor = ThriveWeaponPack.isNewWeapon(currentWeapon)
                ? ThriveWeaponPack.getScopeColor(currentWeapon)
                : ((currentWeapon == WEAPON_SNIPER) ? Color.parseColor("#EF4444")
                : (currentWeapon == WEAPON_LASER ? Color.parseColor("#00F5D4")
                : (currentWeapon == WEAPON_ELECTRIC ? Color.parseColor("#38BDF8")
                : (currentWeapon == WEAPON_FLAMETHROWER || currentWeapon == WEAPON_SHOTGUN ? Color.parseColor("#FB923C") : Color.parseColor("#FACC15")))));

        scopePaint.setColor(scopeColor); scopePaint.setAlpha(145); scopePaint.setStrokeWidth(2.0f * dp); scopePaint.setPathEffect(scopeDash);

        if (currentWeapon == ThriveLegendWeaponPack.WEAPON_URUMI) {
            canvas.drawCircle(playerX, playerY, scopeDist, scopePaint);
        } else if (currentWeapon == ThriveLegendWeaponPack.WEAPON_HAMMER) {
            canvas.drawCircle(playerX + cos * (playerRadius * 2.2f), playerY + sin * (playerRadius * 2.2f), scopeDist, scopePaint);
        } else if (currentWeapon == WEAPON_KNIFE || currentWeapon == WEAPON_SHOTGUN || currentWeapon == WEAPON_FLAMETHROWER
                || currentWeapon == ThriveWeaponPack.WEAPON_ACID_SPRAYER || currentWeapon == ThriveWeaponPack.WEAPON_CRYO_CANNON
                || currentWeapon == ThriveRealWeaponPack.WEAPON_KATANA || currentWeapon == ThriveRealWeaponPack.WEAPON_AA12
                || currentWeapon == ThriveLegendWeaponPack.WEAPON_AXE || currentWeapon == ThriveLegendWeaponPack.WEAPON_SCYTHE
                || currentWeapon == ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL) {
            float halfDeg = (currentWeapon == ThriveLegendWeaponPack.WEAPON_SCYTHE) ? 78f
                    : (currentWeapon == ThriveRealWeaponPack.WEAPON_KATANA || currentWeapon == ThriveLegendWeaponPack.WEAPON_AXE ? 70f
                    : (currentWeapon == WEAPON_KNIFE ? 55f
                    : (currentWeapon == ThriveLegendWeaponPack.WEAPON_DOUBLE_BARREL ? 22f
                    : (currentWeapon == WEAPON_SHOTGUN || currentWeapon == ThriveRealWeaponPack.WEAPON_AA12 ? 18f : 16f))));
            float leftRad = playerAngle - (float) Math.toRadians(halfDeg), rightRad = playerAngle + (float) Math.toRadians(halfDeg);
            canvas.drawLine(startX, startY, startX + (float) Math.cos(leftRad) * scopeDist, startY + (float) Math.sin(leftRad) * scopeDist, scopePaint);
            canvas.drawLine(startX, startY, startX + (float) Math.cos(rightRad) * scopeDist, startY + (float) Math.sin(rightRad) * scopeDist, scopePaint);
        } else if (currentWeapon == WEAPON_SNIPER && autoAimSniperTarget != null) {
            canvas.drawLine(startX, startY, autoAimSniperTarget.x, autoAimSniperTarget.y, scopePaint);
        } else {
            canvas.drawLine(startX, startY, startX + cos * scopeDist, startY + sin * scopeDist, scopePaint);
        }
        scopePaint.setPathEffect(null); scopePaint.setAlpha(255);
    }

    private void drawOutZoneDecoration(Canvas canvas, OutZoneDecoration dec) {
        if (dec.type == 2 || dec.type == 3) {
            spaceRenderer.drawRealisticSpaceWreckage(canvas, dec.x, dec.y, dec.rotationDeg, dec.type, starPhase);
            return;
        }
        canvas.save();
        canvas.translate(dec.x, dec.y);
        canvas.rotate(dec.rotationDeg);

        paint.setStyle(Paint.Style.FILL);
        strokePaint.setStrokeWidth(2f * dp);

        if (dec.type == 0) {
            paint.setColor(isSunnyDay ? Color.parseColor("#CBD5E1") : Color.parseColor("#4B5563"));
            strokePaint.setColor(isSunnyDay ? Color.parseColor("#64748B") : Color.parseColor("#1F2937"));
            canvas.drawCircle(0, -4f * dp, 10f * dp, paint); canvas.drawCircle(0, -4f * dp, 10f * dp, strokePaint);
            tempRect.set(-6f * dp, 0f, 6f * dp, 10f * dp); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, strokePaint);
            paint.setColor(isSunnyDay ? Color.parseColor("#64748B") : Color.parseColor("#111827"));
            canvas.drawCircle(-3.5f * dp, -2f * dp, 2.5f * dp, paint); canvas.drawCircle(3.5f * dp, -2f * dp, 2.5f * dp, paint);
            tempPath.reset(); tempPath.moveTo(0, 2f * dp); tempPath.lineTo(-2f * dp, 5f * dp); tempPath.lineTo(2f * dp, 5f * dp); tempPath.close(); canvas.drawPath(tempPath, paint);
            strokePaint.setStrokeWidth(1.5f * dp); canvas.drawLine(-3f * dp, 10f * dp, -3f * dp, 6f * dp, strokePaint); canvas.drawLine(0f, 10f * dp, 0f, 6f * dp, strokePaint); canvas.drawLine(3f * dp, 10f * dp, 3f * dp, 6f * dp, strokePaint);
        } else if (dec.type == 1) {
            paint.setColor(isSunnyDay ? Color.parseColor("#CBD5E1") : Color.parseColor("#4B5563"));
            strokePaint.setColor(isSunnyDay ? Color.parseColor("#64748B") : Color.parseColor("#1F2937"));
            tempRect.set(-3.5f * dp, -12f * dp, 3.5f * dp, 12f * dp); canvas.drawRect(tempRect, paint);
            canvas.drawCircle(-4f * dp, -12f * dp, 4.5f * dp, paint); canvas.drawCircle(4f * dp, -12f * dp, 4.5f * dp, paint);
            canvas.drawCircle(-4f * dp, 12f * dp, 4.5f * dp, paint); canvas.drawCircle(4f * dp, 12f * dp, 4.5f * dp, paint);
            canvas.drawCircle(-4f * dp, -12f * dp, 4.5f * dp, strokePaint); canvas.drawCircle(4f * dp, -12f * dp, 4.5f * dp, strokePaint);
            canvas.drawCircle(-4f * dp, 12f * dp, 4.5f * dp, strokePaint); canvas.drawCircle(4f * dp, 12f * dp, 4.5f * dp, strokePaint);
            canvas.drawLine(-3.5f * dp, -8f * dp, -3.5f * dp, 8f * dp, strokePaint); canvas.drawLine(3.5f * dp, -8f * dp, 3.5f * dp, 8f * dp, strokePaint);
        } else if (dec.type == 2) {
            paint.setColor(Color.parseColor("#475569")); strokePaint.setColor(Color.parseColor("#1E293B"));
            tempPath.reset(); tempPath.moveTo(-10f * dp, -20f * dp); tempPath.lineTo(10f * dp, -20f * dp); tempPath.lineTo(15f * dp, 10f * dp); tempPath.lineTo(12f * dp, 20f * dp); tempPath.lineTo(-5f * dp, 15f * dp); tempPath.lineTo(-15f * dp, 5f * dp); tempPath.close(); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
            tempPath.reset(); tempPath.moveTo(10f * dp, -10f * dp); tempPath.lineTo(30f * dp, 5f * dp); tempPath.lineTo(20f * dp, 15f * dp); tempPath.lineTo(14f * dp, 5f * dp); tempPath.close(); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
            paint.setColor(Color.parseColor("#0F172A")); tempRect.set(-6f * dp, -15f * dp, 6f * dp, -5f * dp); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
            paint.setColor(Color.parseColor("#F59E0B")); canvas.drawCircle(-5f * dp, 18f * dp, 3f * dp, paint); canvas.drawCircle(8f * dp, 22f * dp, 2.5f * dp, paint);
        } else if (dec.type == 3) {
            paint.setColor(Color.parseColor("#1E3A8A")); strokePaint.setColor(Color.parseColor("#0F172A"));
            tempRect.set(-30f * dp, -8f * dp, -10f * dp, 8f * dp); canvas.drawRect(tempRect, paint); canvas.drawRect(tempRect, strokePaint);
            canvas.drawLine(-20f * dp, -8f * dp, -20f * dp, 8f * dp, strokePaint); canvas.drawLine(-30f * dp, 0f, -10f * dp, 0f, strokePaint);
            tempRect.set(10f * dp, -6f * dp, 20f * dp, 6f * dp); canvas.drawRect(tempRect, paint); canvas.drawRect(tempRect, strokePaint);
            paint.setColor(Color.parseColor("#94A3B8")); tempRect.set(-10f * dp, -12f * dp, 10f * dp, 12f * dp); canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint); canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, strokePaint);
            strokePaint.setStrokeWidth(2f * dp); canvas.drawLine(0f, -12f * dp, 5f * dp, -25f * dp, strokePaint);
            paint.setColor(Color.parseColor("#EF4444")); canvas.drawCircle(5f * dp, -25f * dp, 2.5f * dp, paint);
        }
        canvas.restore();
    }

    private void drawSpaceGravityWave(Canvas canvas, GroundCrater gc) {
        float t = 1f - (gc.life / (float) Math.max(1, gc.maxLife)); // 0.0 -> 1.0 wave progression
        float globalFade = Math.max(0f, Math.min(1f, 1f - t));
        float maxR = Math.max(10f, gc.radius * 1.50f);

        // 1. Gravitational Lensing Singularity Flash + Einstein Ring at impact center
        if (t < 0.48f) {
            float ft = t / 0.48f;
            float coreFade = (1f - ft) * (1f - ft);
            float lensR = Math.max(2f, gc.radius * (0.20f + ft * 0.46f));

            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(gc.x, gc.y, lensR,
                    new int[]{
                            Color.argb((int) (185 * coreFade), 3, 5, 16),
                            Color.argb((int) (135 * coreFade), 30, 27, 75),
                            Color.argb((int) (215 * coreFade), 56, 189, 248),
                            Color.argb((int) (95 * coreFade), 168, 85, 247),
                            Color.TRANSPARENT
                    },
                    new float[]{0f, 0.36f, 0.62f, 0.80f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(gc.x, gc.y, lensR, paint);
            paint.setShader(null);

            // Sharp white-cyan Einstein Ring lensing rim
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setColor(Color.argb((int) (220 * coreFade), 224, 242, 254));
            strokePaint.setStrokeWidth((2.4f * coreFade + 0.8f) * dp);
            canvas.drawCircle(gc.x, gc.y, lensR * 0.60f, strokePaint);
        }

        // 2. Subtle Warped Spacetime Distortion Filaments curving outward with the wave
        float meshR = maxR * (0.24f + t * 0.82f);
        float twist = 0.24f * (1f - t);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.argb((int) (68 * globalFade), 129, 140, 248));
        strokePaint.setStrokeWidth(1.15f * dp);
        for (int i = 0; i < 8; i++) {
            float baseA = (float) (i * (Math.PI * 0.25) + starPhase * 0.35f);
            float midA = baseA + twist;
            float r0 = meshR * 0.22f, r1 = meshR * 0.62f, r2 = meshR;
            tempPath.reset();
            tempPath.moveTo(gc.x + (float) Math.cos(baseA) * r0, gc.y + (float) Math.sin(baseA) * r0);
            tempPath.quadTo(gc.x + (float) Math.cos(midA) * r1, gc.y + (float) Math.sin(midA) * r1,
                    gc.x + (float) Math.cos(baseA) * r2, gc.y + (float) Math.sin(baseA) * r2);
            canvas.drawPath(tempPath, strokePaint);
        }

        // 3. Three Staggered Oscillating Gravitational Wavefronts (Primary, Secondary, Echo)
        final int segs = 36;
        for (int w = 0; w < 3; w++) {
            float delay = w * 0.16f;
            if (t <= delay) continue;
            float wt = Math.min(1f, (t - delay) / (1f - delay));
            float ease = 1f - (1f - wt) * (1f - wt);
            float rWave = Math.max(4f, gc.radius * (0.16f + ease * 1.38f));
            float wFade = (1f - wt) * (1f - wt * 0.35f) * (w == 0 ? 1.0f : (w == 1 ? 0.78f : 0.56f));
            float wobbleAmp = (3.4f * dp) * (1f - wt);

            // Harmonic oscillating wave ring (feels like a real spacetime ripple)
            tempPath.reset();
            for (int s = 0; s <= segs; s++) {
                float a = (float) (s * (Math.PI * 2.0 / segs));
                float rMod = rWave + (float) Math.sin(a * 6f + starPhase * 4.2f + w * 2.1f) * wobbleAmp;
                float px = gc.x + (float) Math.cos(a) * rMod;
                float py = gc.y + (float) Math.sin(a) * rMod;
                if (s == 0) tempPath.moveTo(px, py); else tempPath.lineTo(px, py);
            }
            tempPath.close();

            // Outer soft violet-indigo distortion trough
            strokePaint.setColor(w == 1 ? 0xFF6366F1 : 0xFF7C3AED);
            strokePaint.setAlpha((int) (85 * wFade));
            strokePaint.setStrokeWidth((13f * (1f - wt) + 3.5f) * dp);
            canvas.drawPath(tempPath, strokePaint);

            // Mid electric cyan gravitational wavefront
            strokePaint.setColor(0xFF38BDF8);
            strokePaint.setAlpha((int) (200 * wFade));
            strokePaint.setStrokeWidth((4.6f * (1f - wt) + 1.5f) * dp);
            canvas.drawPath(tempPath, strokePaint);

            // Inner razor-bright interference crest
            strokePaint.setColor(0xFFE0F2FE);
            strokePaint.setAlpha((int) (235 * wFade));
            strokePaint.setStrokeWidth((1.7f * (1f - wt) + 0.6f) * dp);
            canvas.drawPath(tempPath, strokePaint);

            // 4. Lensing shear arcs rotating softly along the lead wavefront
            if (w == 0) {
                float arcR = rWave * 1.06f;
                tempRect.set(gc.x - arcR, gc.y - arcR, gc.x + arcR, gc.y + arcR);
                strokePaint.setColor(0xFFC084FC);
                strokePaint.setAlpha((int) (145 * wFade));
                strokePaint.setStrokeWidth(2.2f * dp);
                float rotDeg = (starPhase * 42f) % 360f;
                for (int k = 0; k < 4; k++) {
                    canvas.drawArc(tempRect, rotDeg + k * 90f, 34f, false, strokePaint);
                }
            }
        }

        paint.setShader(null);
        paint.setAlpha(255);
        strokePaint.setAlpha(255);
    }

    private void drawGroundCraters(Canvas canvas) {
        for (GroundCrater gc : groundCraters) {
            if (gc.spaceMode) { drawSpaceGravityWave(canvas, gc); continue; }
            float fade = Math.min(1f, gc.life / 28f);
            float sc = gc.expand;

            // Theme-matched ground palettes so the crater looks carved INTO the real terrain
            int turfTopCol, turfShadowCol, soilOuterCol, soilMidCol, pitDeepCol, bevelLitCol, energySeamCol;
            if (gc.spaceMode) {
                turfTopCol    = 0xFF141C2E;
                turfShadowCol = 0xFF060912;
                soilOuterCol  = 0xFF283548;
                soilMidCol    = 0xFF0E1525;
                pitDeepCol    = 0xFF02040A;
                bevelLitCol   = 0xFF475569;
                energySeamCol = 0xFF38BDF8;
            } else if (gc.nightMode) {
                turfTopCol    = 0xFF122B40;
                turfShadowCol = 0xFF07131E;
                soilOuterCol  = 0xFF2B221B;
                soilMidCol    = 0xFF1A1410;
                pitDeepCol    = 0xFF0A0807;
                bevelLitCol   = 0xFF3B5A73;
                energySeamCol = 0xFF000000;
            } else {
                turfTopCol    = 0xFF5D9647;
                turfShadowCol = 0xFF2E4D24;
                soilOuterCol  = 0xFF6B4B2B;
                soilMidCol    = 0xFF4A301A;
                pitDeepCol    = 0xFF211309;
                bevelLitCol   = 0xFF9C7648;
                energySeamCol = 0xFF000000;
            }

            // 1. Fast soft seismic dust-wave ripple right on impact
            if (gc.life > gc.maxLife - 20) {
                float wt = (gc.maxLife - gc.life) / 20f;
                float waveR = gc.radius * (0.30f + wt * 0.92f);
                int wAlpha = (int) ((1f - wt) * 110);
                strokePaint.setStyle(Paint.Style.STROKE);
                strokePaint.setColor(gc.spaceMode ? Color.argb(wAlpha, 148, 163, 184)
                        : (gc.nightMode ? Color.argb(wAlpha, 64, 96, 128) : Color.argb(wAlpha, 140, 114, 78)));
                strokePaint.setStrokeWidth((9f * (1f - wt) + 1.5f) * dp);
                canvas.drawCircle(gc.x, gc.y, waveR, strokePaint);
            }

            // 2. Soft scattered dirt / turf-bruise halo blending seamlessly into surrounding grass
            paint.setStyle(Paint.Style.FILL);
            float haloR = Math.max(1f, gc.radius * 0.88f * sc);
            paint.setShader(new RadialGradient(gc.x, gc.y, haloR,
                    new int[]{Color.argb((int) (145 * fade), Color.red(soilMidCol), Color.green(soilMidCol), Color.blue(soilMidCol)),
                            Color.argb((int) (65 * fade), Color.red(soilOuterCol), Color.green(soilOuterCol), Color.blue(soilOuterCol)),
                            Color.TRANSPARENT},
                    new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(gc.x, gc.y, haloR, paint);
            paint.setShader(null);

            // 3. Real Tapered Jagged Ground Fissures (carved crevices starting from crater rim, NOT center dot!)
            for (int k = 0; k < gc.crackCount; k++) {
                float baseHW = gc.crackBaseW[k] * dp * sc;

                // 3A. Subtle sunlit/upturned earth lip along the lower-right side of the fissure
                buildTaperedCrackPath(tempPath, gc.x + 1.1f * dp, gc.y + 1.1f * dp,
                        gc.crackX[k], gc.crackY[k], sc, baseHW * 1.18f);
                paint.setColor(bevelLitCol);
                paint.setAlpha((int) (135 * fade));
                canvas.drawPath(tempPath, paint);

                // 3B. Exposed torn-soil rim lining the crack walls
                buildTaperedCrackPath(tempPath, gc.x, gc.y, gc.crackX[k], gc.crackY[k], sc, baseHW * 1.25f);
                paint.setColor(soilOuterCol);
                paint.setAlpha((int) (195 * fade));
                canvas.drawPath(tempPath, paint);

                // 3C. Deep sunken dark fracture crevice inside the crack
                buildTaperedCrackPath(tempPath, gc.x, gc.y, gc.crackX[k], gc.crackY[k], sc, baseHW * 0.72f);
                paint.setColor(pitDeepCol);
                paint.setAlpha((int) (240 * fade));
                canvas.drawPath(tempPath, paint);

                if (gc.spaceMode) {
                    buildTaperedCrackPath(tempPath, gc.x, gc.y, gc.crackX[k], gc.crackY[k], sc, baseHW * 0.28f);
                    paint.setColor(energySeamCol);
                    paint.setAlpha((int) (155 * fade));
                    canvas.drawPath(tempPath, paint);
                }

                // 3D. Secondary branching micro-fissure splitting off cleanly at a natural fracture angle
                if (gc.hasBranch[k]) {
                    float brW = baseHW * 0.52f;
                    buildTaperedCrackPath(tempPath, gc.x + 0.7f * dp, gc.y + 0.7f * dp,
                            gc.branchX[k], gc.branchY[k], sc, brW * 1.15f);
                    paint.setColor(bevelLitCol);
                    paint.setAlpha((int) (110 * fade));
                    canvas.drawPath(tempPath, paint);

                    buildTaperedCrackPath(tempPath, gc.x, gc.y, gc.branchX[k], gc.branchY[k], sc, brW);
                    paint.setColor(pitDeepCol);
                    paint.setAlpha((int) (220 * fade));
                    canvas.drawPath(tempPath, paint);
                }

                // 3E. Concentric slab cross-fracture linking neighboring cracks into realistic broken earth plates
                if (gc.hasCross[k]) {
                    float crW = baseHW * 0.44f;
                    buildTaperedCrackPath(tempPath, gc.x, gc.y, gc.crossX[k], gc.crossY[k], sc, crW);
                    paint.setColor(pitDeepCol);
                    paint.setAlpha((int) (200 * fade));
                    canvas.drawPath(tempPath, paint);
                }
            }

            // 4. Irregular Sunken Impact Crater Basin with Real 3D Directional Wall Lighting
            // (Top-left light source -> top-left inner wall is in shadow, bottom-right inner wall catches light!)
            tempPath.reset();
            for (int v = 0; v < gc.rimX.length; v++) {
                float px = gc.x + gc.rimX[v] * sc, py = gc.y + gc.rimY[v] * sc;
                if (v == 0) tempPath.moveTo(px, py); else tempPath.lineTo(px, py);
            }
            tempPath.close();

            // Outer upturned soil berm ring
            paint.setColor(soilOuterCol);
            paint.setAlpha((int) (215 * fade));
            canvas.drawPath(tempPath, paint);

            // Inner sunken crater wall with 3D shadow-to-lit gradient
            tempPath.reset();
            for (int v = 0; v < gc.rimX.length; v++) {
                float px = gc.x + gc.rimX[v] * 0.80f * sc, py = gc.y + gc.rimY[v] * 0.80f * sc;
                if (v == 0) tempPath.moveTo(px, py); else tempPath.lineTo(px, py);
            }
            tempPath.close();
            float rimR = Math.max(1f, gc.radius * 0.34f * sc);
            paint.setShader(new LinearGradient(gc.x - rimR, gc.y - rimR, gc.x + rimR, gc.y + rimR,
                    new int[]{pitDeepCol, soilMidCol, bevelLitCol},
                    new float[]{0.12f, 0.58f, 1f}, Shader.TileMode.CLAMP));
            paint.setAlpha((int) (235 * fade));
            canvas.drawPath(tempPath, paint);
            paint.setShader(null);

            // Deep crushed center floor shadow inside the pit
            tempPath.reset();
            for (int v = 0; v < gc.rimX.length; v++) {
                float px = gc.x + gc.rimX[v] * 0.46f * sc - 1.5f * dp, py = gc.y + gc.rimY[v] * 0.46f * sc - 1.5f * dp;
                if (v == 0) tempPath.moveTo(px, py); else tempPath.lineTo(px, py);
            }
            tempPath.close();
            paint.setColor(pitDeepCol);
            paint.setAlpha((int) (210 * fade));
            canvas.drawPath(tempPath, paint);

            // 5. Buckled Torn-Turf / Fractured Slab Chunks resting along the crater edge (matches actual ground!)
            for (int s = 0; s < gc.slabCount; s++) {
                float sx = gc.x + gc.slabCX[s] * sc, sy = gc.y + gc.slabCY[s] * sc;
                float sr = gc.slabR[s] * sc;

                // Drop shadow beneath lifted turf/stone slab
                paint.setColor(turfShadowCol);
                paint.setAlpha((int) (135 * fade));
                drawIrregularPolygon(canvas, sx + 1.8f * dp, sy + 2.2f * dp, sr, gc.slabRot[s], gc.slabShape[s], paint);

                // Exposed dark dirt underside
                paint.setColor(soilMidCol);
                paint.setAlpha((int) (220 * fade));
                drawIrregularPolygon(canvas, sx + 0.6f * dp, sy + 0.9f * dp, sr * 0.96f, gc.slabRot[s], gc.slabShape[s], paint);

                // Matching ground-colored turf/plate top surface
                paint.setColor((s % 2 == 0) ? turfTopCol : soilOuterCol);
                paint.setAlpha((int) (230 * fade));
                drawIrregularPolygon(canvas, sx, sy, sr * 0.88f, gc.slabRot[s], gc.slabShape[s], paint);
            }
        }
        paint.setShader(null);
        paint.setAlpha(255);
        strokePaint.setAlpha(255);
    }

    private void buildTaperedCrackPath(Path out, float ox, float oy, float[] xs, float[] ys, float scale, float baseHalfW) {
        out.reset();
        int n = xs.length;
        if (n < 2) return;
        for (int i = 0; i < n; i++) {
            float px = ox + xs[i] * scale, py = oy + ys[i] * scale;
            int prev = Math.max(0, i - 1), next = Math.min(n - 1, i + 1);
            float tx = xs[next] - xs[prev], ty = ys[next] - ys[prev];
            float len = Math.max(0.001f, (float) Math.hypot(tx, ty));
            float nx = -ty / len, ny = tx / len;
            float u = i / (float) (n - 1);
            float hw = (i == n - 1) ? 0f : (baseHalfW * (1f - u) * (1f - u * 0.30f));
            if (i == 0) out.moveTo(px + nx * hw, py + ny * hw);
            else out.lineTo(px + nx * hw, py + ny * hw);
        }
        for (int i = n - 2; i >= 0; i--) {
            float px = ox + xs[i] * scale, py = oy + ys[i] * scale;
            int prev = Math.max(0, i - 1), next = Math.min(n - 1, i + 1);
            float tx = xs[next] - xs[prev], ty = ys[next] - ys[prev];
            float len = Math.max(0.001f, (float) Math.hypot(tx, ty));
            float nx = -ty / len, ny = tx / len;
            float u = i / (float) (n - 1);
            float hw = baseHalfW * (1f - u) * (1f - u * 0.30f);
            out.lineTo(px - nx * hw, py - ny * hw);
        }
        out.close();
    }

    private void drawIrregularPolygon(Canvas canvas, float cx, float cy, float r, float rotRad, float[] vScale, Paint p) {
        tempPath.reset();
        int n = vScale.length;
        for (int i = 0; i < n; i++) {
            float a = rotRad + (float) (i * (Math.PI * 2.0 / n));
            float rad = r * vScale[i];
            float vx = cx + (float) Math.cos(a) * rad;
            float vy = cy + (float) Math.sin(a) * rad;
            if (i == 0) tempPath.moveTo(vx, vy); else tempPath.lineTo(vx, vy);
        }
        tempPath.close();
        canvas.drawPath(tempPath, p);
    }

    private void drawMudClods(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        for (MudClod mc : mudClods) {
            int alpha = Math.min(255, mc.life * 9);
            // Soft contact shadow directly on the ground underneath the airborne mud/rock lump
            paint.setColor(Color.BLACK);
            paint.setAlpha((int) (alpha * 0.28f));
            canvas.drawOval(mc.x - mc.size * 0.85f, mc.y - mc.size * 0.55f,
                    mc.x + mc.size * 0.85f, mc.y + mc.size * 0.55f, paint);

            // Irregular jagged mud/rock chunk rising & tumbling in 3D arc
            float scale = 1f + Math.min(0.42f, mc.z / (40f * dp));
            float rad = mc.size * scale;
            float rotRad = (float) Math.toRadians(mc.rot);
            paint.setColor(mc.color);
            paint.setAlpha(alpha);
            drawIrregularPolygon(canvas, mc.x, mc.y - mc.z, rad, rotRad, mc.vScale, paint);

            // Subtle natural highlight on the top-left facet of the mud clod
            paint.setColor(Color.argb((int) (alpha * 0.24f), 255, 245, 225));
            canvas.drawCircle(mc.x - rad * 0.22f, mc.y - mc.z - rad * 0.22f, rad * 0.34f, paint);
        }
        paint.setAlpha(255);
    }

    private void drawSunnyMeadowGlades(Canvas canvas) {
        float viewW = screenW / camZoom + 120f * dp, viewH = screenH / camZoom + 120f * dp;
        for (MeadowGlade mg : meadowGlades) {
            if (mg.x < camX - viewW || mg.x > camX + viewW || mg.y < camY - viewH || mg.y > camY + viewH) continue;
            natureRenderer.drawRealisticClearingOrRock(canvas, mg.x, mg.y, mg.radius, mg.isStone, mg.lighterTone, isMoonlightMode);
        }
    }

    private void drawGrassTufts(Canvas canvas, float viewW, float viewH) {
        for (GrassPatch gp : grassPatches) {
            if (gp.x < camX - viewW || gp.x > camX + viewW || gp.y < camY - viewH || gp.y > camY + viewH) continue;
            natureRenderer.drawRealisticFloraPatch(canvas, gp.x, gp.y, gp.size, gp.hasFlower, gp.flowerColor, starPhase, isMoonlightMode);
        }
    }


    private void drawAtmosphericLighting(Canvas canvas) {
        if (isSunnyDay) {
            ambientPaint.setShader(new RadialGradient(screenW * 0.18f, screenH * 0.12f, screenW * 0.55f,
                    new int[]{Color.parseColor("#24FFFFFF"), Color.parseColor("#10FEF08A"), Color.TRANSPARENT}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, screenW, screenH, ambientPaint); ambientPaint.setShader(null);
        } else if (isMoonlightMode) {
            ambientPaint.setShader(new RadialGradient(screenW * 0.78f, screenH * 0.18f, screenW * 0.65f,
                    new int[]{Color.parseColor("#367DD3FC"), Color.parseColor("#1838BDF8"), Color.parseColor("#22020617")}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, screenW, screenH, ambientPaint); ambientPaint.setShader(null);
        } else if (isSpaceMode) {
            spaceRenderer.drawSpaceAtmosphericLighting(canvas, screenW, screenH);
        }
    }

    private void drawSpaceStarsOrFireflies(Canvas canvas, float viewW, float viewH) {
        paint.setStyle(Paint.Style.FILL);
        for (Star s : stars) {
            if (s.x < camX - viewW || s.x > camX + viewW || s.y < camY - viewH || s.y > camY + viewH) continue;
            if (isSpaceMode) {
                spaceRenderer.drawWorldStarfieldSparkle(canvas, s.x, s.y, s.radius, s.color, s.phase, starPhase);
            } else {
                paint.setColor(s.color); paint.setAlpha(100 + (int) (150 * (0.5f + 0.5f * Math.sin(starPhase + s.phase))));
                canvas.drawCircle(s.x, s.y, s.radius, paint);
            }
        }
        paint.setAlpha(255);
    }

    private void drawTexturedTree(Canvas canvas, Obstacle tree) {
        float viewW = screenW / camZoom + tree.radius * 2f, viewH = screenH / camZoom + tree.radius * 2f;
        if (tree.x < camX - viewW || tree.x > camX + viewW || tree.y < camY - viewH || tree.y > camY + viewH) return;
        natureRenderer.drawRealisticTree(canvas, tree.x, tree.y, tree.radius, starPhase, isMoonlightMode);
    }

    private void drawAsteroid(Canvas canvas, Obstacle ast) {
        float viewW = screenW / camZoom + ast.radius * 2.5f, viewH = screenH / camZoom + ast.radius * 2.5f;
        if (ast.x < camX - viewW || ast.x > camX + viewW || ast.y < camY - viewH || ast.y > camY + viewH) return;
        spaceRenderer.drawRealisticAsteroid(canvas, ast.x, ast.y, ast.radius, ast.rotationDeg, starPhase);
    }

    private void drawPickupItem(Canvas canvas, Pickup pk) {
        paint.setStyle(Paint.Style.FILL);
        if (pk.kind == 0 || pk.kind == 1) {
            float r = 14f * dp;
            if (pk.kind == 0) { // Health box
                tempRect.set(pk.x - r, pk.y - r, pk.x + r, pk.y + r);
                paint.setColor(Color.parseColor("#F8FAFC"));
                canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
                strokePaint.setColor(Color.parseColor("#0D1B2A"));
                strokePaint.setStrokeWidth(2.5f * dp);
                canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, strokePaint);

                paint.setColor(Color.parseColor("#EF4444"));
                canvas.drawRect(pk.x - 6f * dp, pk.y - 2f * dp, pk.x + 6f * dp, pk.y + 2f * dp, paint);
                canvas.drawRect(pk.x - 2f * dp, pk.y - 6f * dp, pk.x + 2f * dp, pk.y + 6f * dp, paint);
            } else { // Shield shape
                tempPath.reset();
                tempPath.moveTo(pk.x - r, pk.y - r * 0.8f);
                tempPath.lineTo(pk.x + r, pk.y - r * 0.8f);
                tempPath.lineTo(pk.x + r, pk.y + r * 0.1f);
                tempPath.quadTo(pk.x + r, pk.y + r * 0.8f, pk.x, pk.y + r * 1.2f);
                tempPath.quadTo(pk.x - r, pk.y + r * 0.8f, pk.x - r, pk.y + r * 0.1f);
                tempPath.close();

                paint.setColor(Color.parseColor("#29B6F6"));
                canvas.drawPath(tempPath, paint);

                strokePaint.setColor(Color.parseColor("#0D1B2A"));
                strokePaint.setStrokeWidth(2.5f * dp);
                canvas.drawPath(tempPath, strokePaint);

                tempPath.reset();
                tempPath.moveTo(pk.x - r * 0.6f, pk.y - r * 0.5f);
                tempPath.lineTo(pk.x + r * 0.6f, pk.y - r * 0.5f);
                tempPath.lineTo(pk.x + r * 0.6f, pk.y + r * 0.1f);
                tempPath.quadTo(pk.x + r * 0.6f, pk.y + r * 0.5f, pk.x, pk.y + r * 0.8f);
                tempPath.quadTo(pk.x - r * 0.6f, pk.y + r * 0.5f, pk.x - r * 0.6f, pk.y + r * 0.1f);
                tempPath.close();
                paint.setColor(Color.parseColor("#81D4FA"));
                canvas.drawPath(tempPath, paint);
            }
        } else {
            int weaponType = ThriveWeaponPack.mapPickupKindToWeapon(pk.kind);
            int auraColor = ThriveWeaponPack.isNewWeapon(weaponType)
                    ? ThriveWeaponPack.getCrateAuraColor(weaponType)
                    : ((weaponType == WEAPON_MACHINE_GUN) ? Color.parseColor("#38BDF8")
                    : (weaponType == WEAPON_SHOTGUN || weaponType == WEAPON_FLAMETHROWER ? Color.parseColor("#FB923C")
                    : (weaponType == WEAPON_LASER ? Color.parseColor("#00F5D4") : (weaponType == WEAPON_ELECTRIC ? Color.parseColor("#A855F7") : Color.parseColor("#EF4444")))));
            drawTesseractWeaponCover(canvas, pk.x, pk.y, auraColor, weaponType);
        }
    }

    private void drawTesseractWeaponCover(Canvas canvas, float x, float y, int auraColor, int weaponType) {
        float pulse = 1.0f + 0.05f * (float) Math.sin(starPhase * 2.4f);
        float hoverOffset = (float) Math.sin(starPhase * 2.4f) * 2.2f * dp;
        float cx = x;
        float cy = y + hoverOffset;

        int rCol = Color.red(auraColor), gCol = Color.green(auraColor), bCol = Color.blue(auraColor);

        // 1. Ground shadow underneath the hovering 3D Tesseract
        float shW = 24f * dp * pulse, shH = 15f * dp * pulse, shY = y + 8.5f * dp;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#55000000"));
        tempRect.set(cx - shW, shY - shH, cx + shW, shY + shH);
        canvas.drawRoundRect(tempRect, 6f * dp, 6f * dp, paint);

        // Outer cube dimensions (chamfered 3D isometric box) and 3D depth extrusion vector
        float ow = 24f * dp * pulse, oh = 15.5f * dp * pulse, cut = 6.5f * dp * pulse;
        float extX = 4.5f * dp, extY = 6.5f * dp;

        // 2. 3D Extruded Bottom/Right Side Walls (gives solid 3D block depth)
        // Bottom-front beveled wall
        tempPath.reset();
        tempPath.moveTo(cx - ow + cut, cy + oh);
        tempPath.lineTo(cx + ow - cut, cy + oh);
        tempPath.lineTo(cx + ow - cut + extX, cy + oh + extY);
        tempPath.lineTo(cx - ow + cut + extX, cy + oh + extY);
        tempPath.close();
        paint.setColor(Color.argb(210, Math.max(0, rCol / 4), Math.max(0, gCol / 4), Math.max(0, bCol / 4)));
        canvas.drawPath(tempPath, paint);

        // Bottom-right beveled corner wall
        tempPath.reset();
        tempPath.moveTo(cx + ow - cut, cy + oh);
        tempPath.lineTo(cx + ow, cy + oh - cut);
        tempPath.lineTo(cx + ow + extX, cy + oh - cut + extY);
        tempPath.lineTo(cx + ow - cut + extX, cy + oh + extY);
        tempPath.close();
        paint.setColor(Color.argb(225, Math.max(0, rCol / 3), Math.max(0, gCol / 3), Math.max(0, bCol / 3)));
        canvas.drawPath(tempPath, paint);

        // Right vertical side wall
        tempPath.reset();
        tempPath.moveTo(cx + ow, cy - oh + cut);
        tempPath.lineTo(cx + ow, cy + oh - cut);
        tempPath.lineTo(cx + ow + extX, cy + oh - cut + extY);
        tempPath.lineTo(cx + ow + extX, cy - oh + cut + extY);
        tempPath.close();
        paint.setColor(Color.argb(195, Math.max(0, rCol / 5), Math.max(0, gCol / 5), Math.max(0, bCol / 5)));
        canvas.drawPath(tempPath, paint);

        // 3D wireframe edges for the extruded lower hull
        strokePaint.setStrokeWidth(1.5f * dp);
        strokePaint.setColor(Color.argb(135, rCol, gCol, bCol));
        canvas.drawLine(cx - ow + cut, cy + oh, cx - ow + cut + extX, cy + oh + extY, strokePaint);
        canvas.drawLine(cx + ow - cut, cy + oh, cx + ow - cut + extX, cy + oh + extY, strokePaint);
        canvas.drawLine(cx + ow, cy + oh - cut, cx + ow + extX, cy + oh - cut + extY, strokePaint);
        canvas.drawLine(cx + ow, cy - oh + cut, cx + ow + extX, cy - oh + cut + extY, strokePaint);
        canvas.drawLine(cx - ow + cut + extX, cy + oh + extY, cx + ow - cut + extX, cy + oh + extY, strokePaint);
        canvas.drawLine(cx + ow - cut + extX, cy + oh + extY, cx + ow + extX, cy + oh - cut + extY, strokePaint);
        canvas.drawLine(cx + ow + extX, cy + oh - cut + extY, cx + ow + extX, cy - oh + cut + extY, strokePaint);

        // 3. Outer Tesseract Top Face (dark tech core chamber)
        tempPath.reset();
        tempPath.moveTo(cx - ow + cut, cy - oh);
        tempPath.lineTo(cx + ow - cut, cy - oh);
        tempPath.lineTo(cx + ow, cy - oh + cut);
        tempPath.lineTo(cx + ow, cy + oh - cut);
        tempPath.lineTo(cx + ow - cut, cy + oh);
        tempPath.lineTo(cx - ow + cut, cy + oh);
        tempPath.lineTo(cx - ow, cy + oh - cut);
        tempPath.lineTo(cx - ow, cy - oh + cut);
        tempPath.close();

        paint.setColor(Color.parseColor("#CC091326"));
        canvas.drawPath(tempPath, paint);

        // Subtle inner energy tint
        paint.setColor(Color.argb(38, rCol, gCol, bCol));
        canvas.drawPath(tempPath, paint);

        // 4. Inner Tesseract Hypercube Frame & 8 Perspective Struts
        float icx = cx - 1.2f * dp;
        float icy = cy - 1.2f * dp;
        float iw = ow * 0.64f, ih = oh * 0.64f, icut = cut * 0.64f;

        // Connect all 8 outer vertices to the 8 inner tesseract vertices (3D hypercube struts)
        strokePaint.setStrokeWidth(1.3f * dp);
        strokePaint.setColor(Color.argb(150, rCol, gCol, bCol));
        canvas.drawLine(cx - ow + cut, cy - oh, icx - iw + icut, icy - ih, strokePaint);
        canvas.drawLine(cx + ow - cut, cy - oh, icx + iw - icut, icy - ih, strokePaint);
        canvas.drawLine(cx + ow, cy - oh + cut, icx + iw, icy - ih + icut, strokePaint);
        canvas.drawLine(cx + ow, cy + oh - cut, icx + iw, icy + ih - icut, strokePaint);
        canvas.drawLine(cx + ow - cut, cy + oh, icx + iw - icut, icy + ih, strokePaint);
        canvas.drawLine(cx - ow + cut, cy + oh, icx - iw + icut, icy + ih, strokePaint);
        canvas.drawLine(cx - ow, cy + oh - cut, icx - iw, icy + ih - icut, strokePaint);
        canvas.drawLine(cx - ow, cy - oh + cut, icx - iw, icy - ih + icut, strokePaint);

        // Draw Inner Tesseract Octagonal Cube
        tempPath.reset();
        tempPath.moveTo(icx - iw + icut, icy - ih);
        tempPath.lineTo(icx + iw - icut, icy - ih);
        tempPath.lineTo(icx + iw, icy - ih + icut);
        tempPath.lineTo(icx + iw, icy + ih - icut);
        tempPath.lineTo(icx + iw - icut, icy + ih);
        tempPath.lineTo(icx - iw + icut, icy + ih);
        tempPath.lineTo(icx - iw, icy + ih - icut);
        tempPath.lineTo(icx - iw, icy - ih + icut);
        tempPath.close();

        paint.setColor(Color.argb(45, rCol, gCol, bCol));
        canvas.drawPath(tempPath, paint);
        strokePaint.setStrokeWidth(1.4f * dp);
        strokePaint.setColor(Color.argb(190, rCol, gCol, bCol));
        canvas.drawPath(tempPath, strokePaint);

        // 5. Render the Weapon Silhouette inside the 3D Tesseract Chamber
        drawSideProfileWeaponSilhouette(canvas, cx, cy, 0.96f * dp, weaponType);

        // 6. 3D Holographic Glass Canopy Highlight & Glowing Outer Tesseract Rim
        tempPath.reset();
        tempPath.moveTo(cx - ow + cut, cy - oh);
        tempPath.lineTo(cx + ow - cut, cy - oh);
        tempPath.lineTo(cx + ow, cy - oh + cut);
        tempPath.lineTo(cx - ow, cy + oh - cut);
        tempPath.lineTo(cx - ow, cy - oh + cut);
        tempPath.close();
        paint.setColor(Color.parseColor("#1FFFFFFF"));
        canvas.drawPath(tempPath, paint);

        // Outer Tesseract Glowing Border
        tempPath.reset();
        tempPath.moveTo(cx - ow + cut, cy - oh);
        tempPath.lineTo(cx + ow - cut, cy - oh);
        tempPath.lineTo(cx + ow, cy - oh + cut);
        tempPath.lineTo(cx + ow, cy + oh - cut);
        tempPath.lineTo(cx + ow - cut, cy + oh);
        tempPath.lineTo(cx - ow + cut, cy + oh);
        tempPath.lineTo(cx - ow, cy + oh - cut);
        tempPath.lineTo(cx - ow, cy - oh + cut);
        tempPath.close();
        strokePaint.setStrokeWidth(2.4f * dp);
        strokePaint.setColor(auraColor);
        canvas.drawPath(tempPath, strokePaint);

        // Bright energy nodes at the 4 primary corner joints
        paint.setColor(Color.WHITE);
        float nodeR = 1.9f * dp;
        canvas.drawCircle(cx - ow + cut, cy - oh, nodeR, paint);
        canvas.drawCircle(cx + ow - cut, cy - oh, nodeR, paint);
        canvas.drawCircle(cx + ow - cut, cy + oh, nodeR, paint);
        canvas.drawCircle(cx - ow + cut, cy + oh, nodeR, paint);
    }

    private void drawSideProfileWeaponSilhouette(Canvas canvas, float cx, float cy, float s, int weaponType) {
        if (ThriveWeaponPack.isNewWeapon(weaponType)) {
            ThriveWeaponPack.drawSideProfileWeaponSilhouette(canvas, cx, cy, s, weaponType, paint, strokePaint, tempPath, tempRect);
            return;
        }
        canvas.save(); canvas.translate(cx, cy);
        strokePaint.setColor(Color.parseColor("#0D1B2A")); strokePaint.setStrokeWidth(1.8f * s);
        paint.setStyle(Paint.Style.FILL);

        if (weaponType == WEAPON_KNIFE) {
            tempRect.set(-19f * s, -3.5f * s, -5f * s, 3.5f * s);
            paint.setColor(Color.parseColor("#78350F")); canvas.drawRoundRect(tempRect, 2f * s, 2f * s, paint); canvas.drawRoundRect(tempRect, 2f * s, 2f * s, strokePaint);
            paint.setColor(Color.parseColor("#FACC15")); canvas.drawCircle(-19.5f * s, 0f, 3.8f * s, paint);
            tempRect.set(-6f * s, -8f * s, -2.5f * s, 8f * s); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint);
            tempPath.reset(); tempPath.moveTo(-2.5f * s, -5f * s); tempPath.lineTo(13f * s, -5f * s); tempPath.lineTo(22f * s, -1f * s); tempPath.lineTo(14f * s, 5.5f * s); tempPath.lineTo(-2.5f * s, 4.5f * s); tempPath.close();
            paint.setColor(Color.parseColor("#F8FAFC")); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
        } else if (weaponType == WEAPON_EAGLE) {
            tempPath.reset(); tempPath.moveTo(-10f * s, 0f); tempPath.lineTo(-3f * s, 0f); tempPath.lineTo(-7f * s, 12f * s); tempPath.lineTo(-14f * s, 11f * s); tempPath.close();
            paint.setColor(Color.parseColor("#1E293B")); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
            tempPath.reset(); tempPath.moveTo(-12f * s, -7f * s); tempPath.lineTo(15f * s, -7f * s); tempPath.lineTo(13f * s, 1f * s); tempPath.lineTo(-12f * s, 1f * s); tempPath.close();
            paint.setColor(Color.parseColor("#F59E0B")); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
            tempRect.set(4f * s, -6f * s, 15f * s, -1f * s); paint.setColor(Color.parseColor("#E2E8F0")); canvas.drawRect(tempRect, paint);
        } else if (weaponType == WEAPON_MACHINE_GUN) {
            tempPath.reset(); tempPath.moveTo(-21f * s, -4f * s); tempPath.lineTo(-11f * s, -4f * s); tempPath.lineTo(-11f * s, 2f * s); tempPath.lineTo(-21f * s, 6f * s); tempPath.close();
            paint.setColor(Color.parseColor("#1E293B")); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
            tempPath.reset(); tempPath.moveTo(-1f * s, 1f * s); tempPath.lineTo(6f * s, 1f * s); tempPath.lineTo(9f * s, 12f * s); tempPath.lineTo(2f * s, 13f * s); tempPath.close();
            paint.setColor(Color.parseColor("#FACC15")); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
            tempRect.set(-12f * s, -6f * s, 10f * s, 2f * s); paint.setColor(Color.parseColor("#0284C7")); canvas.drawRoundRect(tempRect, 2f * s, 2f * s, paint); canvas.drawRoundRect(tempRect, 2f * s, 2f * s, strokePaint);
            tempRect.set(10f * s, -5f * s, 22f * s, -1f * s); paint.setColor(Color.parseColor("#E2E8F0")); canvas.drawRect(tempRect, paint); canvas.drawRect(tempRect, strokePaint);
        } else if (weaponType == WEAPON_SHOTGUN) {
            tempPath.reset(); tempPath.moveTo(-22f * s, -2f * s); tempPath.lineTo(-10f * s, -4f * s); tempPath.lineTo(-10f * s, 2f * s); tempPath.lineTo(-21f * s, 7f * s); tempPath.close();
            paint.setColor(Color.parseColor("#9A3412")); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
            tempRect.set(-10f * s, -5f * s, 4f * s, 2f * s); paint.setColor(Color.parseColor("#475569")); canvas.drawRect(tempRect, paint); canvas.drawRect(tempRect, strokePaint);
            tempRect.set(4f * s, -5.5f * s, 21f * s, -1.5f * s); paint.setColor(Color.parseColor("#CBD5E1")); canvas.drawRect(tempRect, paint); canvas.drawRect(tempRect, strokePaint);
            tempRect.set(5f * s, -1.5f * s, 16f * s, 3.5f * s); paint.setColor(Color.parseColor("#EA580C")); canvas.drawRoundRect(tempRect, 2f * s, 2f * s, paint); canvas.drawRoundRect(tempRect, 2f * s, 2f * s, strokePaint);
        } else if (weaponType == WEAPON_ROCKET) {
            tempRect.set(-16f * s, -3.5f * s, 13f * s, 3.5f * s); paint.setColor(Color.parseColor("#15803D")); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, strokePaint);
            tempRect.set(-20f * s, -5f * s, -14f * s, 5f * s); paint.setColor(Color.parseColor("#64748B")); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, strokePaint);
            tempPath.reset(); tempPath.moveTo(13f * s, -4f * s); tempPath.lineTo(22f * s, -1f * s); tempPath.lineTo(22f * s, 1f * s); tempPath.lineTo(13f * s, 4f * s); tempPath.close(); paint.setColor(Color.parseColor("#EF4444")); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
            tempRect.set(-2f * s, 3.5f * s, 3f * s, 8f * s); paint.setColor(Color.parseColor("#1E293B")); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, paint); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, strokePaint);
            tempRect.set(-13f * s, 3.5f * s, -6f * s, 9f * s); paint.setColor(Color.parseColor("#F59E0B")); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, strokePaint);
        } else if (weaponType == WEAPON_FLAMETHROWER) {
            tempRect.set(-17f * s, -3.5f * s, 16f * s, 3f * s); paint.setColor(Color.parseColor("#475569")); canvas.drawRoundRect(tempRect, 2.5f * s, 2.5f * s, paint); canvas.drawRoundRect(tempRect, 2.5f * s, 2.5f * s, strokePaint);
            tempRect.set(-8f * s, -8f * s, 6f * s, -3f * s); paint.setColor(Color.parseColor("#DC2626")); canvas.drawRoundRect(tempRect, 3.5f * s, 3.5f * s, paint); canvas.drawRoundRect(tempRect, 3.5f * s, 3.5f * s, strokePaint);
            tempRect.set(-17f * s, 3f * s, -10f * s, 9f * s); paint.setColor(Color.parseColor("#1E293B")); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, strokePaint);
            tempRect.set(13f * s, 2.5f * s, 18f * s, 6f * s); paint.setColor(Color.parseColor("#FB923C")); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, paint); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, strokePaint);
        } else if (weaponType == WEAPON_SNIPER) {
            tempRect.set(-22f * s, -3f * s, 23f * s, 1.5f * s); paint.setColor(Color.parseColor("#334155")); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, strokePaint);
            tempRect.set(-22f * s, 1.5f * s, -14f * s, 7f * s); paint.setColor(Color.parseColor("#94A3B8")); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, paint); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, strokePaint);
            tempRect.set(-7f * s, -8f * s, 5f * s, -4f * s); paint.setColor(Color.parseColor("#475569")); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, strokePaint);
            tempRect.set(0f, 1.5f * s, 5f * s, 8f * s); paint.setColor(Color.parseColor("#1E293B")); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, paint); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, strokePaint);
        } else if (weaponType == WEAPON_LASER) {
            tempRect.set(-17f * s, -4f * s, 14f * s, 4f * s); paint.setColor(Color.parseColor("#E2E8F0")); canvas.drawRoundRect(tempRect, 2.5f * s, 2.5f * s, paint); canvas.drawRoundRect(tempRect, 2.5f * s, 2.5f * s, strokePaint);
            tempRect.set(-17f * s, 3.5f * s, -10f * s, 9f * s); paint.setColor(Color.parseColor("#94A3B8")); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, strokePaint);
            tempRect.set(14f * s, -1.5f * s, 23f * s, 1.5f * s); paint.setColor(Color.parseColor("#00F5D4")); canvas.drawRoundRect(tempRect, 0.5f * s, 0.5f * s, paint); canvas.drawRoundRect(tempRect, 0.5f * s, 0.5f * s, strokePaint);
            tempRect.set(-3f * s, -7f * s, 6f * s, -3.5f * s); paint.setColor(Color.parseColor("#3B82F6")); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, strokePaint);
        } else if (weaponType == WEAPON_ELECTRIC) {
            tempRect.set(-16f * s, -4.5f * s, 10f * s, 4.5f * s); paint.setColor(Color.parseColor("#1E293B")); canvas.drawRoundRect(tempRect, 2.5f * s, 2.5f * s, paint); canvas.drawRoundRect(tempRect, 2.5f * s, 2.5f * s, strokePaint);
            tempRect.set(-16f * s, 3.5f * s, -9f * s, 10f * s); paint.setColor(Color.parseColor("#334155")); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, strokePaint);
            tempPath.reset(); tempPath.moveTo(10f * s, -3.5f * s); tempPath.lineTo(17f * s, -3.5f * s); tempPath.lineTo(14f * s, 3.5f * s); tempPath.lineTo(10f * s, 3.5f * s); tempPath.close(); paint.setColor(Color.parseColor("#A855F7")); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
            paint.setColor(Color.parseColor("#FDE047")); canvas.drawCircle(19f * s, -1.5f * s, 2f * s, paint); canvas.drawCircle(19f * s, -1.5f * s, 2f * s, strokePaint);
            canvas.drawCircle(17f * s, 3f * s, 2f * s, paint); canvas.drawCircle(17f * s, 3f * s, 2f * s, strokePaint);
        }
        canvas.restore();
    }

    private void drawProjectile(Canvas canvas, Bullet b) {
        if (ThriveWeaponPack.isNewWeapon(b.weaponType)) {
            ThriveWeaponPack.drawProjectile(canvas, b.x, b.y, b.dx, b.dy, b.radius, b.weaponType, b.life, dp, starPhase, paint, strokePaint, tempPath, tempRect);
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        float angle = (float) Math.atan2(b.dy, b.dx);

        if (b.weaponType == WEAPON_BOMB) {
            float pulse = 1.0f + 0.25f * (float) Math.sin(starPhase * 5.0f + b.life * 0.4f);
            paint.setColor(Color.parseColor("#44FF2A85")); canvas.drawCircle(b.x, b.y, b.radius * 2.2f * pulse, paint);
            paint.setColor(Color.parseColor("#88FF9F1C")); canvas.drawCircle(b.x, b.y, b.radius * 1.45f * pulse, paint);
            paint.setColor(Color.parseColor("#1E293B")); canvas.drawCircle(b.x, b.y, b.radius, paint);
            strokePaint.setColor(Color.parseColor("#FF2A85")); strokePaint.setStrokeWidth(2.2f * dp); canvas.drawCircle(b.x, b.y, b.radius, strokePaint);
            paint.setColor((b.life % 6 < 3) ? Color.parseColor("#FDE047") : Color.parseColor("#FF2A85"));
            canvas.drawCircle(b.x, b.y, b.radius * 0.44f, paint);
            return;
        }

        if (b.weaponType == WEAPON_FLAMETHROWER) {
            paint.setColor(b.life > 14 ? Color.parseColor("#FDE047") : Color.parseColor("#F97316")); paint.setAlpha(Math.min(240, b.life * 9));
            canvas.drawCircle(b.x, b.y, b.radius, paint);
            paint.setColor(Color.parseColor("#EF4444")); paint.setAlpha(Math.min(180, b.life * 6));
            canvas.drawCircle(b.x, b.y, b.radius * 0.6f, paint); paint.setAlpha(255);
            return;
        }
        if (b.weaponType == WEAPON_ROCKET) {
            canvas.save(); canvas.translate(b.x, b.y); canvas.rotate((float) Math.toDegrees(angle));
            paint.setColor(Color.parseColor("#475569")); tempRect.set(-12f * dp, -7f * dp, -6f * dp, 7f * dp); canvas.drawRect(tempRect, paint);
            tempRect.set(-10f * dp, -4f * dp, 6f * dp, 4f * dp); paint.setColor(Color.parseColor("#E2E8F0")); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint);
            tempPath.reset(); tempPath.moveTo(5f * dp, -5.5f * dp); tempPath.lineTo(14f * dp, 0f); tempPath.lineTo(5f * dp, 5.5f * dp); tempPath.close();
            paint.setColor(Color.parseColor("#EF4444")); canvas.drawPath(tempPath, paint);
            paint.setColor(Color.parseColor("#FACC15")); canvas.drawCircle(-12f * dp, 0f, 4.2f * dp, paint);
            canvas.restore();
            return;
        }
        canvas.save(); canvas.translate(b.x, b.y); canvas.rotate((float) Math.toDegrees(angle));
        int bulletColor = (b.weaponType == WEAPON_LASER) ? Color.parseColor("#00F5D4")
                : (!b.fromPlayer ? (isSpaceMode ? Color.parseColor("#E879F9") : Color.parseColor("#FB7185"))
                   : (b.weaponType == WEAPON_SNIPER ? Color.parseColor("#EF4444") : (b.weaponType == WEAPON_MACHINE_GUN ? Color.parseColor("#38BDF8")
                                                                                     : (b.weaponType == WEAPON_SHOTGUN ? Color.parseColor("#FB923C") : Color.parseColor("#FDE047")))));
        paint.setColor(bulletColor);
        float lenMult = (b.weaponType == WEAPON_SNIPER || b.weaponType == WEAPON_LASER) ? 2.8f : 1.6f;
        tempRect.set(-b.radius * lenMult, -b.radius * 0.7f, b.radius * lenMult, b.radius * 0.7f);
        canvas.drawRoundRect(tempRect, b.radius, b.radius, paint);
        canvas.restore();
    }

    private static final int[] SPACE_UNIFORM = { 0xFF4C0519, 0xFF3B0764, 0xFF1E293B, 0xFF064E3B, 0xFF27272A, 0xFF7C2D12, 0xFF1E1B4B, 0xFF0F766E, 0xFF311042, 0xFF4A044E };
    private static final int[] SPACE_VEST    = { 0xFF881337, 0xFF581C87, 0xFF334155, 0xFF047857, 0xFF3F3F46, 0xFF9A3412, 0xFF312E81, 0xFF115E59, 0xFF581C87, 0xFF701A75 };
    private static final int[] SPACE_SHLDR   = { 0xFFF43F5E, 0xFFC084FC, 0xFFFB923C, 0xFF34D399, 0xFFEF4444, 0xFFF97316, 0xFF818CF8, 0xFF2DD4BF, 0xFF38BDF8, 0xFFFF2A85 };
    private static final int[] SPACE_HELMET  = { 0xFFBE123C, 0xFF6B21A8, 0xFF475569, 0xFF059669, 0xFF52525B, 0xFFC2410C, 0xFF3730A3, 0xFF0D9488, 0xFF6B21A8, 0xFF86198F };

    private static final int[] EARTH_UNIFORM = { 0xFF31102F, 0xFFA16207, 0xFF334155, 0xFF065F46, 0xFF450A0A, 0xFF7C2D12, 0xFF1E293B, 0xFF0F766E, 0xFF3B0764, 0xFF4A044E };
    private static final int[] EARTH_VEST    = { 0xFF991B1B, 0xFF713F12, 0xFF1E293B, 0xFF064E3B, 0xFF18181B, 0xFF9A3412, 0xFF0F172A, 0xFF134E4A, 0xFF581C87, 0xFF701A75 };
    private static final int[] EARTH_SHLDR   = { 0xFFEF4444, 0xFFEAB308, 0xFFF97316, 0xFF10B981, 0xFF7F1D1D, 0xFFFB923C, 0xFFEF4444, 0xFF00F5D4, 0xFF38BDF8, 0xFFFF2A85 };
    private static final int[] EARTH_HELMET  = { 0xFFDC2626, 0xFF854D0E, 0xFF0F172A, 0xFF047857, 0xFF27272A, 0xFFEA580C, 0xFF334155, 0xFF0D9488, 0xFF6B21A8, 0xFF86198F };
    private void performKatanaDashSlash() {
        int statIdx = ThriveWeaponPack.getStatsIndex(ThriveRealWeaponPack.WEAPON_KATANA);
        if (statIdx >= 0 && statIdx < weaponShotsUsed.length) weaponShotsUsed[statIdx]++;
        playerSlashPhase = 1.0f;
        vibrateForWeapon(ThriveRealWeaponPack.WEAPON_KATANA);
        playSynthesizedWeaponSound(ThriveRealWeaponPack.WEAPON_KATANA, 0);

        float cos = (float) Math.cos(playerAngle), sin = (float) Math.sin(playerAngle);
        // Iaijutsu forward dash
        playerX += cos * 22f * dp; playerY += sin * 22f * dp;
        if (isSpaceMode) { playerVX += cos * 4.5f * dp; playerVY += sin * 4.5f * dp; }
        resolveEntityObstacleCollisions(true, null);

        float slashReach = getWeaponScopeDistance(ThriveRealWeaponPack.WEAPON_KATANA);
        // Crimson crescent blade wave particles
        for (int i = -6; i <= 6; i++) {
            float a = playerAngle + i * 0.18f;
            particles.add(new Particle(playerX + (float) Math.cos(a) * (playerRadius * 2.1f),
                    playerY + (float) Math.sin(a) * (playerRadius * 2.1f),
                    (float) Math.cos(a) * 5.2f * dp, (float) Math.sin(a) * 5.2f * dp,
                    4.4f * dp, (i % 2 == 0) ? Color.parseColor("#F43F5E") : Color.WHITE, 12));
        }

        // Deflect / slice incoming enemy bullets inside the arc!
        for (int i = bullets.size() - 1; i >= 0; i--) {
            Bullet eb = bullets.get(i);
            if (!eb.fromPlayer && Math.hypot(eb.x - playerX, eb.y - playerY) <= slashReach) {
                createExplosion(eb.x, eb.y, Color.parseColor("#FDE047"), 4);
                bullets.remove(i);
            }
        }

        // Wide 160° blade slash (cuts right through Assassin shields)
        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float dx = e.x - playerX, dy = e.y - playerY, dist = (float) Math.hypot(dx, dy);
            if (dist <= slashReach + e.radius) {
                float angleToEnemy = (float) Math.atan2(dy, dx);
                float angleDiff = (float) Math.atan2(Math.sin(angleToEnemy - playerAngle), Math.cos(angleToEnemy - playerAngle));
                if (Math.abs(angleDiff) <= 1.45f || dist <= playerRadius + e.radius + 22f * dp) {
                    createExplosion(e.x, e.y, Color.parseColor("#F43F5E"), 11);
                    floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "IAI CUT -115", Color.parseColor("#FB7185")));
                    if (!isMultiplayer || isMpHost) {
                        if (dist > 1f) { e.x += (dx / dist) * 18f * dp; e.y += (dy / dist) * 18f * dp; resolveEntityObstacleCollisions(false, e); }
                    }
                    applyOrReportPlayerHit(i, e, 115f, 0);
                }
            }
        }
    }

    private void triggerJavelinBlast(float jx, float jy) {
        float blastRadius = 150f * dp;
        shockwaves.add(new Shockwave(jx, jy, blastRadius, Color.parseColor("#22C55E")));
        shockwaves.add(new Shockwave(jx, jy, blastRadius * 0.65f, Color.parseColor("#FDE047")));
        createExplosion(jx, jy, Color.parseColor("#F97316"), 28);
        createExplosion(jx, jy, Color.parseColor("#FDE047"), 18);
        screenShake = 16f * dp;
        triggerVibration(80);
        playSynthesizedWeaponSound(99, 0);

        for (int i = enemies.size() - 1; i >= 0; i--) {
            Enemy e = enemies.get(i);
            float dist = (float) Math.hypot(e.x - jx, e.y - jy);
            if (dist <= blastRadius + e.radius) {
                int dmg = Math.round(175f * (1f - (dist / (blastRadius + e.radius)) * 0.35f));
                e.hp -= dmg;
                floatingTexts.add(new FloatingText(e.x, e.y - e.radius, "JAVELIN -" + dmg, Color.parseColor("#4ADE80")));
                if (e.hp <= 0) handleEnemyDefeated(i, e);
            }
        }
    }

    private void drawHumanCharacter(Canvas canvas, float cx, float cy, float r, float angleRad,
                                    boolean isPlayer, int enemyType, int weaponType,
                                    float walkPhase, float recoilOffset, float slashPhase,
                                    boolean jetpackActive, ThriveCharacterRenderer.HairPhysicsChain hairChain) {
        drawHumanCharacter(canvas, cx, cy, r, angleRad, isPlayer, isPlayerFemale, enemyType, weaponType,
                walkPhase, recoilOffset, slashPhase, jetpackActive, hairChain);
    }

    private void drawHumanCharacter(Canvas canvas, float cx, float cy, float r, float angleRad,
                                    boolean isPlayer, boolean femaleFlag, int enemyType, int weaponType,
                                    float walkPhase, float recoilOffset, float slashPhase,
                                    boolean jetpackActive, ThriveCharacterRenderer.HairPhysicsChain hairChain) {
        characterRenderer.drawCharacter(canvas, cx, cy, r, angleRad,
                isPlayer, femaleFlag, enemyType, weaponType,
                walkPhase, recoilOffset, slashPhase,
                jetpackActive, isSpaceMode, isMoonlightMode,
                starPhase, hairChain, this::drawTopDownGun);
    }

    private void drawTopDownGun(Canvas canvas, float gx, float gy, float r, boolean isPlayer, int weaponType) {
        if (ThriveWeaponPack.isNewWeapon(weaponType)) {
            ThriveWeaponPack.drawTopDownGun(canvas, gx, gy, r, dp, weaponType, starPhase, paint, strokePaint, tempPath, tempRect);
            return;
        }
        strokePaint.setColor(Color.parseColor("#0D1B2A")); strokePaint.setStrokeWidth(2.2f * dp); paint.setStyle(Paint.Style.FILL);
        if (weaponType == WEAPON_EAGLE) {
            tempRect.set(gx, gy - r * 0.16f, gx + r * 0.90f, gy + r * 0.16f); paint.setColor(isPlayer ? Color.parseColor("#F59E0B") : Color.parseColor("#475569"));
            canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, strokePaint);
            tempPath.reset(); tempPath.moveTo(gx + r * 0.65f, gy - r * 0.18f); tempPath.lineTo(gx + r * 1.72f, gy - r * 0.13f); tempPath.lineTo(gx + r * 1.72f, gy + r * 0.13f); tempPath.lineTo(gx + r * 0.65f, gy + r * 0.18f); tempPath.close();
            paint.setColor(Color.parseColor("#E2E8F0")); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
        } else if (weaponType == WEAPON_MACHINE_GUN) {
            tempRect.set(gx + r * 0.35f, gy - r * 0.56f, gx + r * 0.95f, gy - r * 0.15f); paint.setColor(Color.parseColor("#0284C7")); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, strokePaint);
            tempRect.set(gx + r * 0.10f, gy - r * 0.21f, gx + r * 1.45f, gy + r * 0.21f); paint.setColor(Color.parseColor("#334155")); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, strokePaint);
            paint.setColor(Color.parseColor("#38BDF8"));
            tempRect.set(gx + r * 1.40f, gy - r * 0.16f, gx + r * 2.30f, gy - r * 0.02f); canvas.drawRect(tempRect, paint); canvas.drawRect(tempRect, strokePaint);
            tempRect.set(gx + r * 1.40f, gy + r * 0.02f, gx + r * 2.30f, gy + r * 0.16f); canvas.drawRect(tempRect, paint); canvas.drawRect(tempRect, strokePaint);
        } else if (weaponType == WEAPON_SHOTGUN) {
            tempRect.set(gx + r * 0.15f, gy - r * 0.18f, gx + r * 0.90f, gy + r * 0.18f); paint.setColor(Color.parseColor("#475569")); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, strokePaint);
            tempRect.set(gx + r * 0.85f, gy - r * 0.20f, gx + r * 2.08f, gy + r * 0.20f); paint.setColor(Color.parseColor("#CBD5E1")); canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint); canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, strokePaint);
            tempRect.set(gx + r * 0.98f, gy - r * 0.26f, gx + r * 1.62f, gy + r * 0.26f); paint.setColor(Color.parseColor("#EA580C")); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, strokePaint);
        } else if (weaponType == WEAPON_ROCKET) {
            tempRect.set(gx - r * 0.98f, gy - r * 0.24f, gx + r * 1.68f, gy + r * 0.24f); paint.setColor(Color.parseColor("#15803D")); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, strokePaint);
            tempPath.reset(); tempPath.moveTo(gx - r * 1.48f, gy - r * 0.38f); tempPath.lineTo(gx - r * 0.95f, gy - r * 0.22f); tempPath.lineTo(gx - r * 0.95f, gy + r * 0.22f); tempPath.lineTo(gx - r * 1.48f, gy + r * 0.38f); tempPath.close();
            paint.setColor(Color.parseColor("#64748B")); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
            tempPath.reset(); tempPath.moveTo(gx + r * 1.65f, gy - r * 0.20f); tempPath.lineTo(gx + r * 1.98f, gy - r * 0.42f); tempPath.lineTo(gx + r * 2.48f, gy); tempPath.lineTo(gx + r * 1.98f, gy + r * 0.42f); tempPath.lineTo(gx + r * 1.65f, gy + r * 0.20f); tempPath.close();
            paint.setColor(Color.parseColor("#EF4444")); canvas.drawPath(tempPath, paint); canvas.drawPath(tempPath, strokePaint);
        } else if (weaponType == WEAPON_FLAMETHROWER) {
            tempRect.set(gx, gy - r * 0.22f, gx + r * 1.75f, gy + r * 0.22f); paint.setColor(Color.parseColor("#475569")); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, strokePaint);
            tempRect.set(gx + r * 0.25f, gy + r * 0.14f, gx + r * 1.15f, gy + r * 0.56f); paint.setColor(Color.parseColor("#DC2626")); canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, paint); canvas.drawRoundRect(tempRect, 5f * dp, 5f * dp, strokePaint);
            tempRect.set(gx + r * 1.70f, gy - r * 0.18f, gx + r * 2.22f, gy + r * 0.18f); paint.setColor(Color.parseColor("#FB923C")); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, strokePaint);
        } else if (weaponType == WEAPON_SNIPER) {
            tempRect.set(gx, gy - r * 0.20f, gx + r * 1.25f, gy + r * 0.20f); paint.setColor(Color.parseColor("#047857")); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, strokePaint);
            tempRect.set(gx + r * 1.20f, gy - r * 0.09f, gx + r * 2.85f, gy + r * 0.09f); paint.setColor(Color.parseColor("#E2E8F0")); canvas.drawRect(tempRect, paint); canvas.drawRect(tempRect, strokePaint);
            tempRect.set(gx + r * 2.75f, gy - r * 0.18f, gx + r * 3.05f, gy + r * 0.18f); paint.setColor(Color.parseColor("#1E293B")); canvas.drawRect(tempRect, paint); canvas.drawRect(tempRect, strokePaint);
            tempRect.set(gx + r * 0.25f, gy - r * 0.42f, gx + r * 1.35f, gy - r * 0.12f); paint.setColor(Color.parseColor("#0F172A")); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, strokePaint);
        } else if (weaponType == WEAPON_LASER) {
            tempRect.set(gx, gy - r * 0.24f, gx + r * 1.85f, gy + r * 0.24f); paint.setColor(Color.parseColor("#F8FAFC")); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, strokePaint);
            tempRect.set(gx + r * 0.30f, gy - r * 0.10f, gx + r * 2.25f, gy + r * 0.10f); paint.setColor(Color.parseColor("#00F5D4")); canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, paint);
        } else if (weaponType == WEAPON_ELECTRIC) {
            tempRect.set(gx, gy - r * 0.24f, gx + r * 1.65f, gy + r * 0.24f); paint.setColor(Color.parseColor("#581C87")); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(tempRect, 4f * dp, 4f * dp, strokePaint);
            paint.setColor(Color.parseColor("#38BDF8")); canvas.drawCircle(gx + r * 1.95f, gy, r * 0.26f, paint); canvas.drawCircle(gx + r * 1.95f, gy, r * 0.26f, strokePaint);
        } else if (weaponType == WEAPON_BOMB) {
            float bx = gx + r * 1.15f;
            paint.setColor(Color.parseColor("#66FF2A85")); canvas.drawCircle(bx, gy, r * 0.55f, paint);
            paint.setColor(Color.parseColor("#1E293B")); canvas.drawCircle(bx, gy, r * 0.36f, paint); canvas.drawCircle(bx, gy, r * 0.36f, strokePaint);
            paint.setColor(Color.parseColor("#FDE047")); canvas.drawCircle(bx, gy, r * 0.16f, paint);
        }
    }

    private void drawLeftMinimap(Canvas canvas) {
        float mapR = 54f * dp, margin = 16f * dp, mapCX = margin + safeInsetLeft + mapR, mapCY = margin + mapR;
        paint.setStyle(Paint.Style.FILL); paint.setColor(Color.parseColor("#CC0F172A")); canvas.drawCircle(mapCX, mapCY, mapR, paint);
        strokePaint.setColor(Color.parseColor("#3394A3B8")); strokePaint.setStrokeWidth(1.2f * dp);
        canvas.drawCircle(mapCX, mapCY, mapR * 0.5f, strokePaint);
        canvas.drawLine(mapCX - mapR, mapCY, mapCX + mapR, mapCY, strokePaint); canvas.drawLine(mapCX, mapCY - mapR, mapCX, mapCY + mapR, strokePaint);

        strokePaint.setColor(isSpaceMode ? Color.parseColor("#38BDF8") : Color.parseColor("#4CD964")); strokePaint.setStrokeWidth(2.5f * dp);
        canvas.drawCircle(mapCX, mapCY, mapR, strokePaint);

        float scale = (mapR - 5f * dp) / worldRadius;
        paint.setStyle(Paint.Style.FILL); paint.setColor(isSpaceMode ? Color.parseColor("#94A3B8") : Color.parseColor("#25B560"));
        for (Obstacle ob : obstacles) canvas.drawCircle(mapCX + ob.x * scale, mapCY + ob.y * scale, 2.2f * dp, paint);

        paint.setColor(Color.parseColor("#FACC15"));
        if (groundPowerUp != null) {
            float gx = mapCX + groundPowerUp.x * scale, gy = mapCY + groundPowerUp.y * scale;
            strokePaint.setColor(Color.parseColor("#FEF08A")); strokePaint.setStrokeWidth(1.6f * dp);
            canvas.drawCircle(gx, gy, 5.2f * dp, strokePaint);
            paint.setColor(Color.parseColor("#FACC15"));
            canvas.drawCircle(gx, gy, 3.2f * dp, paint);
        }
        for (Pickup pk : pickups) if (pk.kind >= 2) canvas.drawCircle(mapCX + pk.x * scale, mapCY + pk.y * scale, 2.6f * dp, paint);

        for (Enemy e : enemies) {
            if (e.type == ENEMY_DWELLER) {
                float dxm = mapCX + e.x * scale, dym = mapCY + e.y * scale;
                strokePaint.setColor(Color.parseColor("#FF2A3C")); strokePaint.setStrokeWidth(1.8f * dp);
                canvas.drawCircle(dxm, dym, (e.dwellerState == 2 ? 6.0f : 4.6f) * dp, strokePaint);
                paint.setColor(Color.parseColor("#FF2A3C"));
                canvas.drawCircle(dxm, dym, (e.dwellerState == 2 ? 3.8f : 3.0f) * dp, paint);
            } else {
                paint.setColor(e.type == ENEMY_KNIFE_RUSHER ? Color.parseColor("#FB923C") : (e.type == ENEMY_BOMBER ? Color.parseColor("#FF2A85") : Color.parseColor("#EF4444")));
                canvas.drawCircle(mapCX + e.x * scale, mapCY + e.y * scale, 3.0f * dp, paint);
            }
        }
        float px = mapCX + playerX * scale, py = mapCY + playerY * scale;
        strokePaint.setColor(Color.parseColor("#38BDF8")); strokePaint.setStrokeWidth(2f * dp);
        canvas.drawLine(px, py, px + (float) Math.cos(playerAngle) * 8f * dp, py + (float) Math.sin(playerAngle) * 8f * dp, strokePaint);
        if (isMultiplayer) {
            paint.setColor(Color.parseColor("#38BDF8"));
            for (int s = 0; s < 4; s++) {
                if (s != myMpSlotId && mpPlayers[s].connected && !mpPlayers[s].dead) {
                    canvas.drawCircle(mapCX + mpPlayers[s].x * scale, mapCY + mpPlayers[s].y * scale, 3.6f * dp, paint);
                }
            }
        }
        paint.setColor(Color.WHITE); canvas.drawCircle(px, py, 3.8f * dp, paint);
    }

    private void drawRightSmartPillWeaponHud(Canvas canvas) {
        float rightEdge = screenW - 16f * dp - safeInsetRight, topY = 12f * dp;
        String ammoStr = (currentAmmo < 0 || activePowerUpType == ThrivePowerUpPack.POWERUP_BANANA) ? "∞" : String.valueOf(currentAmmo);
        String titleStr = getWeaponShortName(currentWeapon) + " • " + ammoStr, subStr = getWeaponPowerDetails(currentWeapon);

        textPaint.setTextAlign(Paint.Align.LEFT); textPaint.setTextSize(14.5f * dp); subTextPaint.setTextSize(10.8f * dp);
        float textWidth = Math.max(textPaint.measureText(titleStr), subTextPaint.measureText(subStr));
        float padStart = 6f * dp, boxSize = 38f * dp, textMarginStart = 10f * dp, padEnd = 22f * dp, pillH = 50f * dp;
        float pillW = padStart + boxSize + textMarginStart + textWidth + padEnd, leftX = rightEdge - pillW;

        rightWeaponCardRect.set(leftX, topY, rightEdge, topY + pillH);
        paint.setStyle(Paint.Style.FILL); paint.setColor(Color.parseColor("#24000000"));
        tempRect.set(leftX, topY + 2.5f * dp, rightEdge, topY + pillH + 2.5f * dp); canvas.drawRoundRect(tempRect, pillH / 2f, pillH / 2f, paint);
        paint.setColor(hudPillBgColor); canvas.drawRoundRect(rightWeaponCardRect, pillH / 2f, pillH / 2f, paint);

        float boxLeft = leftX + padStart, boxTop = topY + 6f * dp;
        tempRect.set(boxLeft, boxTop, boxLeft + boxSize, boxTop + boxSize); paint.setColor(hudBoxBgColor); canvas.drawRoundRect(tempRect, 30f, 30f, paint);
        drawSmartPillWeaponIcon(canvas, boxLeft + boxSize / 2f, boxTop + boxSize / 2f, 0.72f * dp, currentWeapon, hudIconColor);

        float textX = boxLeft + boxSize + textMarginStart;
        textPaint.setColor(hudTitleColor); canvas.drawText(titleStr, textX, topY + 23f * dp, textPaint);
        subTextPaint.setColor(hudSubTextColor); canvas.drawText(subStr, textX, topY + 39f * dp, subTextPaint);

        if (!weaponPickerOpen) {
            float knifePillTop = topY + pillH + 8f * dp, knifeBoxSize = 32f * dp, knifePillH = 44f * dp;
            boolean knifeActive = (currentWeapon == WEAPON_KNIFE);
            String kTitle = knifeActive ? "Knife Active • ∞" : "Quick Knife • ∞", kSub = knifeActive ? "Fastest • Tap for Gun" : "Kills Close Assassin";

            textPaint.setTextSize(13.0f * dp); subTextPaint.setTextSize(10.0f * dp);
            float kTextWidth = Math.max(textPaint.measureText(kTitle), subTextPaint.measureText(kSub));
            float knifePillW = padStart + knifeBoxSize + textMarginStart + kTextWidth + 20f * dp, kLeftX = rightEdge - knifePillW;

            rightKnifeBtnRect.set(kLeftX, knifePillTop, rightEdge, knifePillTop + knifePillH);
            paint.setStyle(Paint.Style.FILL); paint.setColor(Color.parseColor("#20000000"));
            tempRect.set(kLeftX, knifePillTop + 2f * dp, rightEdge, knifePillTop + knifePillH + 2f * dp); canvas.drawRoundRect(tempRect, knifePillH / 2f, knifePillH / 2f, paint);
            paint.setColor(hudPillBgColor); canvas.drawRoundRect(rightKnifeBtnRect, knifePillH / 2f, knifePillH / 2f, paint);

            float kBoxLeft = kLeftX + padStart, kBoxTop = knifePillTop + 6f * dp;
            tempRect.set(kBoxLeft, kBoxTop, kBoxLeft + knifeBoxSize, kBoxTop + knifeBoxSize);
            paint.setColor(knifeActive ? Color.parseColor("#34C759") : hudBoxBgColor); canvas.drawRoundRect(tempRect, 26f, 26f, paint);
            drawSmartPillWeaponIcon(canvas, kBoxLeft + knifeBoxSize / 2f, kBoxTop + knifeBoxSize / 2f, 0.62f * dp, WEAPON_KNIFE, knifeActive ? Color.WHITE : hudIconColor);

            float kTextX = kBoxLeft + knifeBoxSize + textMarginStart;
            textPaint.setColor(hudTitleColor); canvas.drawText(kTitle, kTextX, knifePillTop + 20.5f * dp, textPaint);
            subTextPaint.setColor(knifeActive ? Color.parseColor("#34C759") : hudSubTextColor); canvas.drawText(kSub, kTextX, knifePillTop + 34.5f * dp, subTextPaint);

            // Health Kit & Shield Storage Buttons right below Quick Knife (flat, theme-matched: Light / Dark / AMOLED)
            float itemRowTop = knifePillTop + knifePillH + 8f * dp;
            float itemBtnH = 42f * dp, itemBtnW = 76f * dp, itemGap = 8f * dp;
            float shieldLeft = rightEdge - itemBtnW;
            float medkitLeft = shieldLeft - itemGap - itemBtnW;
            rightMedkitBtnRect.set(medkitLeft, itemRowTop, medkitLeft + itemBtnW, itemRowTop + itemBtnH);
            rightShieldBtnRect.set(shieldLeft, itemRowTop, rightEdge, itemRowTop + itemBtnH);

            drawConsumableHudButton(canvas, rightMedkitBtnRect, true, storedHealthKits,
                    playerHP < maxHP, playerHP < maxHP * 0.30f);
            drawConsumableHudButton(canvas, rightShieldBtnRect, false, storedShields,
                    playerShield < maxShield, false);
        } else {
            rightMedkitBtnRect.setEmpty();
            rightShieldBtnRect.setEmpty();
            drawWeaponIconPicker(canvas, rightEdge, topY + pillH + 8f * dp);
        }

        textPaint.setTextAlign(Paint.Align.CENTER);
        if (System.currentTimeMillis() < streakBannerUntil && !streakBannerText.isEmpty()) {
            long now = System.currentTimeMillis();
            float timeOffset = (now % 1500L) / 1500f;
            float bannerX = screenW / 2f;
            float bannerY = 82f * dp;

            Typeface oldTf = textPaint.getTypeface();
            textPaint.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD_ITALIC));
            textPaint.setTextSize(22f * dp);

            float textW = textPaint.measureText(streakBannerText);
            float startX = bannerX - textW / 2f;

            int[] colors = {Color.parseColor("#A855F7"), Color.parseColor("#34D399"), Color.parseColor("#FDE047"), Color.parseColor("#A855F7")};
            LinearGradient grad = new LinearGradient(0, 0, textW, 0, colors, null, Shader.TileMode.REPEAT);

            Matrix matrix = new Matrix();
            matrix.setTranslate(startX - (timeOffset * textW), 0);
            grad.setLocalMatrix(matrix);

            textPaint.setStyle(Paint.Style.STROKE);
            textPaint.setStrokeJoin(Paint.Join.ROUND);
            textPaint.setStrokeWidth(4.5f * dp);
            textPaint.setColor(Color.parseColor("#D97706"));
            canvas.drawText(streakBannerText, bannerX, bannerY, textPaint);

            textPaint.setStyle(Paint.Style.FILL);
            textPaint.setShader(grad);
            canvas.drawText(streakBannerText, bannerX, bannerY, textPaint);

            textPaint.setShader(null);
            textPaint.setTypeface(oldTf);
            textPaint.setStyle(Paint.Style.FILL);
        }
        if (System.currentTimeMillis() < dwellerWarningUntil && !dwellerWarningText.isEmpty()) {
            float pulse = 0.72f + 0.28f * (float) Math.sin(starPhase * 8.0f);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(13.5f * dp);
            float bw = textPaint.measureText(dwellerWarningText) + 34f * dp;
            float bh = 34f * dp;
            float left = (screenW - bw) / 2f;
            float top = (System.currentTimeMillis() < streakBannerUntil) ? (96f * dp) : (68f * dp);
            tempRect.set(left, top, left + bw, top + bh);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb((int) (225 * pulse), 127, 29, 29));
            canvas.drawRoundRect(tempRect, 16f * dp, 16f * dp, paint);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(2.0f * dp);
            strokePaint.setColor(Color.parseColor("#FF4D5A"));
            canvas.drawRoundRect(tempRect, 16f * dp, 16f * dp, strokePaint);
            textPaint.setColor(Color.WHITE);
            canvas.drawText(dwellerWarningText, screenW / 2f, top + 22f * dp, textPaint);
        }
    }

    private void drawConsumableHudButton(Canvas canvas, RectF btnRect, boolean isHealthKit,
                                         int count, boolean canUseNow, boolean urgentLowHp) {
        int btnAlpha = (count > 0) ? 255 : 135;
        float radius = btnRect.height() / 2f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(hudPillBgColor);
        paint.setAlpha(btnAlpha);
        canvas.drawRoundRect(btnRect, radius, radius, paint);
        paint.setAlpha(255);

        // Subtle accent border when usable (pulses softly when HP < 30% to alert the player)
        if (count > 0 && canUseNow) {
            int accent = isHealthKit
                    ? (urgentLowHp ? Color.parseColor("#EF4444") : Color.parseColor("#22C55E"))
                    : Color.parseColor("#38BDF8");
            float pulse = urgentLowHp ? (0.55f + 0.45f * (float) Math.sin(starPhase * 6.5f)) : 0.85f;
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setColor(accent);
            strokePaint.setAlpha((int) (255 * pulse));
            strokePaint.setStrokeWidth((urgentLowHp ? 2.0f : 1.35f) * dp);
            canvas.drawRoundRect(btnRect, radius, radius, strokePaint);
            strokePaint.setAlpha(255);
        }

        // Inner rounded-square icon box matching Eagle Gun & Quick Knife pills
        float pad = 5f * dp;
        float boxSz = btnRect.height() - pad * 2f;
        float boxLeft = btnRect.left + pad, boxTop = btnRect.top + pad;
        tempRect.set(boxLeft, boxTop, boxLeft + boxSz, boxTop + boxSz);
        paint.setColor(hudBoxBgColor);
        paint.setAlpha(btnAlpha);
        canvas.drawRoundRect(tempRect, 11f * dp, 11f * dp, paint);

        float icx = boxLeft + boxSz / 2f, icy = boxTop + boxSz / 2f;
        if (isHealthKit) {
            // Crisp Medical Plus Icon
            float arm = 7.2f * dp, thick = 2.6f * dp;
            paint.setColor(count > 0 ? Color.parseColor("#EF4444") : hudSubTextColor);
            paint.setAlpha(btnAlpha);
            canvas.drawRoundRect(icx - arm, icy - thick, icx + arm, icy + thick, 1.5f * dp, 1.5f * dp, paint);
            canvas.drawRoundRect(icx - thick, icy - arm, icx + thick, icy + arm, 1.5f * dp, 1.5f * dp, paint);
        } else {
            // Crisp Shield Icon
            float sr = 7.5f * dp;
            tempPath.reset();
            tempPath.moveTo(icx - sr, icy - sr * 0.78f);
            tempPath.lineTo(icx + sr, icy - sr * 0.78f);
            tempPath.lineTo(icx + sr, icy + sr * 0.08f);
            tempPath.quadTo(icx + sr, icy + sr * 0.72f, icx, icy + sr * 1.12f);
            tempPath.quadTo(icx - sr, icy + sr * 0.72f, icx - sr, icy + sr * 0.08f);
            tempPath.close();
            paint.setColor(count > 0 ? Color.parseColor("#0284C7") : hudSubTextColor);
            paint.setAlpha(btnAlpha);
            canvas.drawPath(tempPath, paint);
        }

        // Count text on the right half of the button
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(14.5f * dp);
        textPaint.setColor(count > 0 ? hudTitleColor : hudSubTextColor);
        textPaint.setAlpha(btnAlpha);
        float countX = boxLeft + boxSz + (btnRect.right - (boxLeft + boxSz)) * 0.46f;
        canvas.drawText(String.valueOf(count), countX, btnRect.centerY() + 5.2f * dp, textPaint);
        textPaint.setAlpha(255);
        paint.setAlpha(255);
    }

    private void drawWeaponIconPicker(Canvas canvas, float rightEdge, float panelTop) {
        int cols = 7;
        int rows = (int) Math.ceil(ALL_PLAYER_WEAPONS.length / (float) cols);
        float pad = 10f * dp, gap = 6f * dp;
        float maxAvailH = screenH - panelTop - 16f * dp;
        float cellSize = Math.min(35f * dp, (maxAvailH - pad * 2f - gap * (rows - 1)) / rows);
        cellSize = Math.max(26f * dp, cellSize);

        float panelW = pad * 2f + cols * cellSize + (cols - 1) * gap;
        float panelH = pad * 2f + rows * cellSize + (rows - 1) * gap;
        float panelLeft = rightEdge - panelW;

        weaponPickerPanelRect.set(panelLeft, panelTop, rightEdge, panelTop + panelH);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#30000000"));
        tempRect.set(panelLeft, panelTop + 3f * dp, rightEdge, panelTop + panelH + 3f * dp);
        canvas.drawRoundRect(tempRect, 20f * dp, 20f * dp, paint);

        paint.setColor(hudPillBgColor);
        canvas.drawRoundRect(weaponPickerPanelRect, 20f * dp, 20f * dp, paint);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(1.4f * dp);
        strokePaint.setColor(isSunnyDay ? Color.parseColor("#C6DEC0") : Color.parseColor("#3338BDF8"));
        canvas.drawRoundRect(weaponPickerPanelRect, 20f * dp, 20f * dp, strokePaint);

        int activeBoxBg = isSunnyDay ? Color.parseColor("#2E7D32") : Color.parseColor("#38BDF8");
        int activeIconCol = isSunnyDay ? Color.WHITE : Color.parseColor("#041322");
        float iconScale = cellSize * (0.72f / 38f);

        for (int i = 0; i < ALL_PLAYER_WEAPONS.length; i++) {
            int r = i / cols, c = i % cols;
            float left = panelLeft + pad + c * (cellSize + gap);
            float top = panelTop + pad + r * (cellSize + gap);
            RectF slot = weaponPickerSlotRects[i];
            slot.set(left, top, left + cellSize, top + cellSize);

            int weaponId = ALL_PLAYER_WEAPONS[i];
            boolean isSelected = (weaponId == currentWeapon);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(isSelected ? activeBoxBg : hudBoxBgColor);
            canvas.drawRoundRect(slot, 10f * dp, 10f * dp, paint);

            if (isSelected) {
                strokePaint.setStrokeWidth(2.0f * dp);
                strokePaint.setColor(isSunnyDay ? Color.parseColor("#1B5E20") : Color.WHITE);
                canvas.drawRoundRect(slot, 10f * dp, 10f * dp, strokePaint);
            }

            drawSmartPillWeaponIcon(canvas, slot.centerX(), slot.centerY(), iconScale, weaponId,
                    isSelected ? activeIconCol : hudIconColor);
        }
    }

    private void drawSmartPillWeaponIcon(Canvas canvas, float cx, float cy, float s, int weaponType, int iconColor) {
        if (ThriveWeaponPack.isNewWeapon(weaponType)) {
            ThriveWeaponPack.drawSmartPillWeaponIcon(canvas, cx, cy, s, weaponType, iconColor, paint, strokePaint, tempPath, tempRect);
            return;
        }
        canvas.save(); canvas.translate(cx, cy); paint.setStyle(Paint.Style.FILL); paint.setColor(iconColor);
        if (weaponType == WEAPON_KNIFE) {
            canvas.rotate(-28f);
            tempRect.set(-16f * s, -2.8f * s, -5f * s, 2.8f * s); canvas.drawRoundRect(tempRect, 2f * s, 2f * s, paint);
            tempRect.set(-5.5f * s, -7f * s, -2.5f * s, 7f * s); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint);
            tempPath.reset(); tempPath.moveTo(-2f * s, -4.2f * s); tempPath.lineTo(11f * s, -4.2f * s); tempPath.lineTo(18f * s, -0.5f * s); tempPath.lineTo(11f * s, 4.5f * s); tempPath.lineTo(-2f * s, 3.8f * s); tempPath.close();
            canvas.drawPath(tempPath, paint);
        } else if (weaponType == WEAPON_EAGLE) {
            tempPath.reset(); tempPath.moveTo(-9f * s, -1f * s); tempPath.lineTo(-2f * s, -1f * s); tempPath.lineTo(-6f * s, 10f * s); tempPath.lineTo(-13f * s, 9f * s); tempPath.close(); canvas.drawPath(tempPath, paint);
            tempPath.reset(); tempPath.moveTo(-11f * s, -7f * s); tempPath.lineTo(14f * s, -7f * s); tempPath.lineTo(12f * s, 0.5f * s); tempPath.lineTo(-11f * s, 0.5f * s); tempPath.close(); canvas.drawPath(tempPath, paint);
        } else if (weaponType == WEAPON_MACHINE_GUN) {
            tempRect.set(-16f * s, -5f * s, 10f * s, 1.5f * s); canvas.drawRoundRect(tempRect, 2f * s, 2f * s, paint);
            tempRect.set(-1f * s, 1.5f * s, 5f * s, 10f * s); canvas.drawRect(tempRect, paint);
            tempRect.set(10f * s, -4f * s, 19f * s, -0.5f * s); canvas.drawRect(tempRect, paint);
        } else if (weaponType == WEAPON_SHOTGUN) {
            tempRect.set(-18f * s, -4.5f * s, -2f * s, -0.5f * s); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint);
            tempRect.set(-2f * s, -4.5f * s, 18f * s, -0.5f * s); canvas.drawRect(tempRect, paint);
            tempRect.set(2f * s, -0.5f * s, 13f * s, 3.8f * s); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint);
            tempRect.set(-11f * s, -0.5f * s, -6f * s, 8f * s); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint);
        } else if (weaponType == WEAPON_ROCKET) {
            tempRect.set(-14f * s, -3f * s, 11f * s, 3f * s); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, paint);
            tempRect.set(-17f * s, -4.5f * s, -12f * s, 4.5f * s); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint);
            tempPath.reset(); tempPath.moveTo(11f * s, -3.5f * s); tempPath.lineTo(19f * s, -1f * s); tempPath.lineTo(19f * s, 1f * s); tempPath.lineTo(11f * s, 3.5f * s); tempPath.close(); canvas.drawPath(tempPath, paint);
            tempRect.set(-2f * s, 3f * s, 2f * s, 7f * s); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, paint);
            tempRect.set(-11f * s, 3f * s, -5f * s, 8f * s); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint);
        } else if (weaponType == WEAPON_FLAMETHROWER) {
            tempRect.set(-15f * s, -3f * s, 14f * s, 2.5f * s); canvas.drawRoundRect(tempRect, 2f * s, 2f * s, paint);
            tempRect.set(-7f * s, -7f * s, 5f * s, -2.5f * s); canvas.drawRoundRect(tempRect, 3f * s, 3f * s, paint);
            tempRect.set(-15f * s, 2.5f * s, -9f * s, 8f * s); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint);
            tempRect.set(12f * s, 2f * s, 16f * s, 5f * s); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, paint);
        } else if (weaponType == WEAPON_SNIPER) {
            tempRect.set(-19f * s, -2.5f * s, 20f * s, 1f * s); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, paint);
            tempRect.set(-19f * s, 1f * s, -12f * s, 6f * s); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, paint);
            tempRect.set(-6f * s, -7f * s, 4f * s, -3.5f * s); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint);
            tempRect.set(0f * s, 1f * s, 4f * s, 7f * s); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, paint);
        } else if (weaponType == WEAPON_LASER) {
            tempRect.set(-15f * s, -3.5f * s, 12f * s, 3.5f * s); canvas.drawRoundRect(tempRect, 2f * s, 2f * s, paint);
            tempRect.set(-15f * s, 3f * s, -9f * s, 8f * s); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint);
            tempRect.set(12f * s, -1f * s, 20f * s, 1f * s); canvas.drawRoundRect(tempRect, 0.5f * s, 0.5f * s, paint);
            tempRect.set(-3f * s, -6f * s, 5f * s, -3f * s); canvas.drawRoundRect(tempRect, 1f * s, 1f * s, paint);
        } else if (weaponType == WEAPON_ELECTRIC) {
            tempRect.set(-14f * s, -4f * s, 8f * s, 4f * s); canvas.drawRoundRect(tempRect, 2f * s, 2f * s, paint);
            tempRect.set(-14f * s, 3f * s, -8f * s, 9f * s); canvas.drawRoundRect(tempRect, 1.5f * s, 1.5f * s, paint);
            tempPath.reset(); tempPath.moveTo(8f * s, -3f * s); tempPath.lineTo(15f * s, -3f * s); tempPath.lineTo(12f * s, 3f * s); tempPath.lineTo(8f * s, 3f * s); tempPath.close(); canvas.drawPath(tempPath, paint);
            canvas.drawCircle(17f * s, -1.5f * s, 1.5f * s, paint);
            canvas.drawCircle(15f * s, 2.5f * s, 1.5f * s, paint);
        }
        canvas.restore();
    }

    private void drawJoysticks(Canvas canvas) {
        float baseR = 54f * dp, knobR = 24f * dp;
        int ringColor = isSunnyDay ? Color.parseColor("#33000000") : Color.parseColor("#33FFFFFF");
        int knobColor = isSunnyDay ? Color.parseColor("#66007AFF") : Color.parseColor("#6638BDF8");
        if (movePointerId != -1) {
            strokePaint.setColor(ringColor); strokePaint.setStrokeWidth(3f * dp); canvas.drawCircle(moveOriginX, moveOriginY, baseR, strokePaint);
            paint.setStyle(Paint.Style.FILL); paint.setColor(knobColor); canvas.drawCircle(moveCurX, moveCurY, knobR, paint);
        }
        if (aimPointerId != -1) {
            strokePaint.setColor(ringColor); strokePaint.setStrokeWidth(3f * dp); canvas.drawCircle(aimOriginX, aimOriginY, baseR, strokePaint);
            paint.setStyle(Paint.Style.FILL); paint.setColor(Color.parseColor("#77F59E0B")); canvas.drawCircle(aimCurX, aimCurY, knobR, paint);
        }
    }

    private void drawMultiplayerRespawnHud(Canvas canvas) {
        long now = System.currentTimeMillis();
        RemotePlayer downedPeer = null;
        for (int s = 0; s < 4; s++) {
            if (s != myMpSlotId && mpPlayers[s].connected && mpPlayers[s].dead) { downedPeer = mpPlayers[s]; break; }
        }
        if (!mpLocalDead && downedPeer == null) return;

        String mainText, subText; int accentCol;
        if (mpLocalDead) {
            int sec = Math.max(1, (int) Math.ceil(Math.max(0L, mpRespawnUntilMs - now) / 1000.0));
            mainText = "ELIMINATED  •  RESPAWNING IN " + sec + "s";
            subText = "Match ends if entire squad goes down";
            accentCol = Color.parseColor("#EF4444");
        } else {
            int sec = Math.max(1, (int) Math.ceil(Math.max(0L, downedPeer.respawnUntilMs - now) / 1000.0));
            mainText = downedPeer.name + " DOWN (" + sec + "s)  •  STAY ALIVE!";
            subText = "Hold on until your squadmate respawns";
            accentCol = Color.parseColor("#F59E0B");
        }
        textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(14f * dp);
        subTextPaint.setTextAlign(Paint.Align.CENTER); subTextPaint.setTextSize(10.5f * dp);
        float w = Math.max(textPaint.measureText(mainText), subTextPaint.measureText(subText)) + 36f * dp, h = 48f * dp;
        float left = (screenW - w) / 2f, top = mpLocalDead ? (screenH * 0.42f) : (72f * dp);
        paint.setStyle(Paint.Style.FILL); paint.setColor(hudPillBgColor);
        tempRect.set(left, top, left + w, top + h); canvas.drawRoundRect(tempRect, 20f * dp, 20f * dp, paint);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeWidth(1.8f * dp); strokePaint.setColor(accentCol);
        canvas.drawRoundRect(tempRect, 20f * dp, 20f * dp, strokePaint);
        textPaint.setColor(accentCol); canvas.drawText(mainText, screenW / 2f, top + 21f * dp, textPaint);
        subTextPaint.setColor(hudSubTextColor); canvas.drawText(subText, screenW / 2f, top + 38f * dp, subTextPaint);
        subTextPaint.setTextAlign(Paint.Align.LEFT);
    }

    private static class MeadowGlade {
        float x, y, radius; boolean isStone, lighterTone;
        MeadowGlade(float x, float y, float r, boolean s, boolean l) { this.x = x; this.y = y; this.radius = r; this.isStone = s; this.lighterTone = l; }
    }
    private static class GrassPatch {
        float x, y, size; boolean hasFlower; int flowerColor;
        GrassPatch(float x, float y, float s, boolean f, int c) { this.x = x; this.y = y; this.size = s; this.hasFlower = f; this.flowerColor = c; }
    }
    private static class Obstacle {
        float x, y, radius, rotationDeg = 0f, rotSpeed;
        final float[] lobeCos = new float[8], lobeSin = new float[8], lobeScale = new float[8], branchAngles = new float[3];
        final float[] astCos = new float[10], astSin = new float[10], astRadScale = new float[10];
        Obstacle(float x, float y, float radius) {
            this.x = x; this.y = y; this.radius = radius; this.rotSpeed = (float) ((Math.random() - 0.5) * 0.7f);
            for (int i = 0; i < 8; i++) { double a = i * (Math.PI * 2 / 8.0); lobeCos[i] = (float) Math.cos(a); lobeSin[i] = (float) Math.sin(a); lobeScale[i] = 0.42f + (float) (Math.random() * 0.12f); }
            for (int i = 0; i < 3; i++) branchAngles[i] = (float) (i * (Math.PI * 2 / 3.0) + Math.random() * 0.5);
            for (int i = 0; i < 10; i++) { double a = i * (Math.PI * 2 / 10.0); astCos[i] = (float) Math.cos(a); astSin[i] = (float) Math.sin(a); astRadScale[i] = 0.72f + (float) (Math.random() * 0.34f); }
        }
    }
    private static class Star {
        float x, y, radius, phase; int color;
        Star(float x, float y, float r, int c, float p) { this.x = x; this.y = y; this.radius = r; this.color = c; this.phase = p; }
    }
    private static class Bullet {
        float x, y, dx, dy, radius, damage; boolean fromPlayer; int weaponType, life, bouncesLeft = 0, ownerId = 0; String sourceCause;
        List<Enemy> piercedEnemies = null;
        Bullet(float x, float y, float dx, float dy, float r, float dmg, boolean fp, int wt, int l, String cause) {
            this.x = x; this.y = y; this.dx = dx; this.dy = dy; this.radius = r; this.damage = dmg; this.fromPlayer = fp; this.weaponType = wt; this.life = l; this.sourceCause = cause;
        }
    }
    private static class LaserBeam {
        float x1, y1, x2, y2; int color, life = 11, maxLife = 11;
        LaserBeam(float x1, float y1, float x2, float y2, int c) { this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2; this.color = c; }
    }
    private static class LightningBolt {
        final Path boltPath = new Path(); int life = 10, maxLife = 10;
        LightningBolt(float x1, float y1, float x2, float y2, float dp) {
            boltPath.moveTo(x1, y1); int segments = 6; float dx = (x2 - x1) / segments, dy = (y2 - y1) / segments;
            for (int i = 1; i < segments; i++) boltPath.lineTo(x1 + dx * i + (float) ((Math.random() - 0.5) * 22f * dp), y1 + dy * i + (float) ((Math.random() - 0.5) * 22f * dp));
            boltPath.lineTo(x2, y2);
        }
    }
    private static class Enemy {
        static final int AI_INTERCEPT = 0, AI_FLANK = 1, AI_COVER = 2, AI_SKIRMISHER = 3, AI_VANTAGE = 4;

        float x, y, radius, hp, maxHp, speed, angle; int type, burstCount = 0;
        int freezeTicks = 0, poisonTicks = 0, burnTicks = 0, bleedTicks = 0; float poisonDmgPerTick = 0f;
        long lastShot = 0, lastBlockTextTime = 0;
        float walkPhase = (float) (Math.random() * Math.PI * 2), recoilOffset = 0f, slashPhase = 0f, strafeDir = Math.random() < 0.5 ? 1f : -1f;

        int aiRole;
        float preferredAngleOffset, preferredRangeJitter, dodgeVX = 0f, dodgeVY = 0f, burstSprintMult = 1.0f;
        long nextDecisionTime = 0L, dodgeCooldownUntil = 0L;
        int dodgeTicks = 0, netId = 0;
        int targetSlotId = 0;
        float netTargetX, netTargetY, netTargetAngle = 0f, netVX = 0f, netVY = 0f;
        long lastNetUpdateMs = 0L;
        ThriveCharacterRenderer.HairPhysicsChain hairChain = null;
        boolean isFemale = false;
        int dwellerState = 0; // 0 = cute red hoodie, 1 = transforming, 2 = 2x horned demon
        int dwellerWeapon = WEAPON_EAGLE;
        float dwellerTransform = 0f, dwellerBaseRadius = 0f;

        Enemy(float x, float y, float r, float hp, float spd, int t) {
            this.x = x; this.y = y; this.netTargetX = x; this.netTargetY = y;
            this.radius = r; this.hp = hp; this.maxHp = hp; this.speed = spd; this.type = t;
            this.preferredRangeJitter = (float) ((Math.random() - 0.5) * 90.0);
            this.preferredAngleOffset = (float) ((Math.random() < 0.5 ? 1.0 : -1.0) * (0.60 + Math.random() * 1.45));
            this.nextDecisionTime = System.currentTimeMillis() + 900L + (long) (Math.random() * 1800L);
            double rRoll = Math.random();
            if (t == ENEMY_KNIFE_RUSHER) {
                this.aiRole = (rRoll < 0.55) ? AI_INTERCEPT : (rRoll < 0.82 ? AI_FLANK : AI_SKIRMISHER);
            } else if (t == ENEMY_SNIPER || t == ENEMY_ROCKET_HEAVY || t == ENEMY_BOMBER) {
                this.aiRole = (rRoll < 0.45) ? AI_VANTAGE : (rRoll < 0.78 ? AI_COVER : AI_FLANK);
            } else if (t == ENEMY_SHOTGUNNER || t == ENEMY_PYRO) {
                this.aiRole = (rRoll < 0.45) ? AI_FLANK : (rRoll < 0.78 ? AI_INTERCEPT : AI_SKIRMISHER);
            } else {
                this.aiRole = (int) (Math.random() * 5);
            }
        }
    }
    private static class Pickup {
        float x, y; int kind, life = 950;
        Pickup(float x, float y, int k) { this.x = x; this.y = y; this.kind = k; }
    }
    private static class ShellCasing {
        float x, y, dx, dy, rot, rotSpd; int color, life = 35;
        ShellCasing(float x, float y, float dx, float dy, int c) {
            this.x = x; this.y = y; this.dx = dx; this.dy = dy; this.color = c;
            this.rot = (float) (Math.random() * 360f); this.rotSpd = (float) ((Math.random() - 0.5) * 24f);
        }
    }
    private static class FloatingText {
        float x, y; String text; int color, life = 28;
        FloatingText(float x, float y, String t, int c) { this.x = x; this.y = y; this.text = t; this.color = c; }
    }
    private static class Particle {
        float x, y, dx, dy, radius; int color, life, maxLife;
        Particle(float x, float y, float dx, float dy, float r, int c, int l) {
            this.x = x; this.y = y; this.dx = dx; this.dy = dy; this.radius = r; this.color = c; this.life = l; this.maxLife = l;
        }
    }
    private static class Shockwave {
        float x, y, currentRadius = 12f, maxRadius; int color, alpha = 240;
        Shockwave(float x, float y, float mr, int c) { this.x = x; this.y = y; this.maxRadius = mr; this.color = c; }
    }
    private static class OutZoneDecoration {
        float x, y, rotationDeg; int type;
        OutZoneDecoration(float x, float y, float r, int t) { this.x = x; this.y = y; this.rotationDeg = r; this.type = t; }
    }

    private static class GroundPowerUp {
        float x, y; int type;
        GroundPowerUp(float x, float y, int type) { this.x = x; this.y = y; this.type = type; }
    }
    private static class ShadowSoldier {
        float x, y, angle, walkPhase = 0f, slashPhase = 0f;
        long lastAttackTime = 0L;
        ShadowSoldier(float x, float y, float angle) { this.x = x; this.y = y; this.angle = angle; }
    }
    private static class HealPlus {
        float x, y, dx, dy, size;
        int life, maxLife;
        HealPlus(float x, float y, float dx, float dy, float size, int life) {
            this.x = x; this.y = y; this.dx = dx; this.dy = dy; this.size = size; this.life = life; this.maxLife = life;
        }
    }
    private static class GroundCrater {
        final float x, y, radius;
        final boolean spaceMode, nightMode;
        final float[] rimX = new float[16], rimY = new float[16];
        final int crackCount = 7;
        final float[][] crackX = new float[7][6], crackY = new float[7][6];
        final float[] crackBaseW = new float[7];
        final boolean[] hasBranch = new boolean[7], hasCross = new boolean[7];
        final float[][] branchX = new float[7][4], branchY = new float[7][4];
        final float[][] crossX = new float[7][3], crossY = new float[7][3];
        final int slabCount = 7;
        final float[] slabCX = new float[7], slabCY = new float[7], slabR = new float[7], slabRot = new float[7];
        final float[][] slabShape = new float[7][6];
        float expand = 0.24f;
        int life = 92, maxLife = 92;

        GroundCrater(float x, float y, float r, boolean space, boolean night) {
            this.x = x; this.y = y; this.radius = r; this.spaceMode = space; this.nightMode = night;

            // 1. Irregular natural crater rim polygon (16 vertices)
            for (int v = 0; v < 16; v++) {
                float a = (float) (v * (Math.PI * 2.0 / 16.0) + (Math.random() - 0.5) * 0.14);
                float rr = r * (0.26f + (float) Math.random() * 0.11f);
                rimX[v] = (float) Math.cos(a) * rr;
                rimY[v] = (float) Math.sin(a) * rr;
            }

            // 2. Jagged multi-segment fractures radiating from the crater rim (never a center dot!)
            float[] mainAng = new float[crackCount];
            for (int k = 0; k < crackCount; k++) {
                float baseA = (float) (k * (Math.PI * 2.0 / crackCount) + (Math.random() - 0.5) * 0.42);
                mainAng[k] = baseA;
                crackBaseW[k] = 2.6f + (float) Math.random() * 2.0f;
                float startDist = r * (0.20f + (float) Math.random() * 0.08f);
                float totalLen = r * (0.48f + (float) Math.random() * 0.42f);
                float curX = (float) Math.cos(baseA) * startDist;
                float curY = (float) Math.sin(baseA) * startDist;
                float curA = baseA;
                crackX[k][0] = curX; crackY[k][0] = curY;

                float segStep = totalLen / 5f;
                for (int s = 1; s < 6; s++) {
                    curA += (float) ((Math.random() - 0.5) * 0.62);
                    float step = segStep * (0.75f + (float) Math.random() * 0.50f);
                    curX += (float) Math.cos(curA) * step;
                    curY += (float) Math.sin(curA) * step;
                    crackX[k][s] = curX; crackY[k][s] = curY;
                }

                // Natural sharp side-branch split off node 2 or 3
                hasBranch[k] = (Math.random() < 0.72);
                if (hasBranch[k]) {
                    int bNode = (Math.random() < 0.55) ? 2 : 3;
                    float bx = crackX[k][bNode], by = crackY[k][bNode];
                    float bAng = baseA + (Math.random() < 0.5 ? 1f : -1f) * (0.48f + (float) Math.random() * 0.42f);
                    branchX[k][0] = bx; branchY[k][0] = by;
                    float bStep = totalLen * 0.14f;
                    for (int s = 1; s < 4; s++) {
                        bAng += (float) ((Math.random() - 0.5) * 0.45);
                        bx += (float) Math.cos(bAng) * bStep;
                        by += (float) Math.sin(bAng) * bStep;
                        branchX[k][s] = bx; branchY[k][s] = by;
                    }
                }
            }

            // 3. Concentric cross-fractures between neighboring cracks near the crater rim (creates real earth slabs!)
            for (int k = 0; k < crackCount; k++) {
                int next = (k + 1) % crackCount;
                hasCross[k] = (Math.random() < 0.58);
                if (hasCross[k]) {
                    float sx = crackX[k][1], sy = crackY[k][1];
                    float ex = crackX[next][1], ey = crackY[next][1];
                    float mx = (sx + ex) * 0.5f + (float) ((Math.random() - 0.5) * r * 0.08f);
                    float my = (sy + ey) * 0.5f + (float) ((Math.random() - 0.5) * r * 0.08f);
                    crossX[k][0] = sx; crossY[k][0] = sy;
                    crossX[k][1] = mx; crossY[k][1] = my;
                    crossX[k][2] = ex; crossY[k][2] = ey;
                }
            }

            // 4. Buckled torn-turf / fractured ground slabs sitting around the crater edge
            for (int s = 0; s < slabCount; s++) {
                float a = mainAng[s] + 0.35f + (float) ((Math.random() - 0.5) * 0.30);
                float dist = r * (0.31f + (float) Math.random() * 0.14f);
                slabCX[s] = (float) Math.cos(a) * dist;
                slabCY[s] = (float) Math.sin(a) * dist;
                slabR[s] = r * (0.075f + (float) Math.random() * 0.055f);
                slabRot[s] = (float) (Math.random() * Math.PI * 2.0);
                for (int v = 0; v < 6; v++) slabShape[s][v] = 0.62f + (float) Math.random() * 0.52f;
            }
        }
    }

    private static class MudClod {
        float x, y, dx, dy, z = 2f, vz, size, rot, rotSpd;
        int color, life;
        final float[] vScale = new float[6];
        MudClod(float x, float y, float dx, float dy, float vz, float size, int color, int life) {
            this.x = x; this.y = y; this.dx = dx; this.dy = dy; this.vz = vz;
            this.size = size; this.color = color; this.life = life;
            this.rot = (float) (Math.random() * 360f);
            this.rotSpd = (float) ((Math.random() - 0.5) * 26f);
            for (int i = 0; i < 6; i++) vScale[i] = 0.58f + (float) Math.random() * 0.58f;
        }
    }
    private static class FlyingHammer {
        float x, y, destX, destY, spinDeg = 0f;
        Enemy targetEnemy;
        boolean returning = false;
        int life = 180;
        FlyingHammer(float x, float y, Enemy target, float destX, float destY) {
            this.x = x; this.y = y; this.targetEnemy = target; this.destX = destX; this.destY = destY;
        }
    }
}