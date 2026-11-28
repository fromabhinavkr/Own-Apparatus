package com.abhinav.ownapp;

import android.animation.Animator;
import android.media.AudioManager;
import android.animation.AnimatorListenerAdapter;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import java.util.ArrayList;
import java.util.List;

public class GamesGalleryActivity extends AppCompatActivity {

    private static final String KEY_SELECTED_INDEX = "selected_game_index";
    private static final String PREF_DIAL_SFX = "games_dial_sfx_enabled";

    private View root;
    private RotaryGameDialView rotaryDial;
    private TextView btnSoundToggle;
    private TextView tvSelectedCategory;
    private TextView tvSelectedGameName;
    private TextView btnHelpMyPlanet;
    private TextView btnPlaySelected;

    private View pillRetro;
    private View pillSpecial;
    private TextView tvPillRetro;
    private TextView tvPillSpecial;

    private int revealX;
    private int revealY;
    private boolean isExiting = false;

    private int themeState;
    private int bgColor;
    private int cardColor;
    private int cardStrokeColor;
    private int rippleColor;
    private int textColor;
    private int subTextColor;
    private int badgeBgColor;

    private final int retroAccentColor = Color.parseColor("#FF9F0A");
    private final int specialAccentColor = Color.parseColor("#5E5CE6");

    private final List<RotaryGameDialView.GameSlot> gameSlots = new ArrayList<>();
    private final List<Class<?>> gameActivities = new ArrayList<>();
    private int selectedIndex = 0;
    private boolean dialSfxEnabled = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        }

        setContentView(R.layout.activity_games_gallery);

        SharedPreferences prefs = getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);
        themeState = prefs.getInt("app_theme_state", -1);
        if (themeState == -1) {
            boolean oldDark = prefs.getBoolean(SnakeWidget.PREF_IS_DARK, true);
            themeState = oldDark ? 1 : 0;
        }
        dialSfxEnabled = prefs.getBoolean(PREF_DIAL_SFX, true);

        if (savedInstanceState != null) {
            selectedIndex = savedInstanceState.getInt(KEY_SELECTED_INDEX, 0);
        }

        setupThemeColors();
        bindViews();
        buildGameEntries();
        applyStyling();

        enforceStatusBarIcons();
        setupCircularReveal(savedInstanceState);
        setupBackNavigation();
    }


    private void setupThemeColors() {
        if (themeState == 0) { // Light Mode
            bgColor = Color.WHITE;
            cardColor = Color.parseColor("#F3F6FA");
            cardStrokeColor = Color.parseColor("#D8E2EE");
            rippleColor = Color.parseColor("#24000000");
            textColor = Color.parseColor("#1C1C1E");
            subTextColor = Color.parseColor("#6B7280");
            badgeBgColor = Color.parseColor("#EBEBF0");
        } else if (themeState == 1) { // Standard Dark Mode
            bgColor = Color.parseColor("#161618");
            cardColor = Color.parseColor("#242426");
            cardStrokeColor = Color.parseColor("#343438");
            rippleColor = Color.parseColor("#26FFFFFF");
            textColor = Color.WHITE;
            subTextColor = Color.parseColor("#98989F");
            badgeBgColor = Color.parseColor("#2C2C2E");
        } else { // Star Mode (AMOLED Pure Black)
            bgColor = Color.parseColor("#000000");
            cardColor = Color.parseColor("#141416");
            cardStrokeColor = Color.parseColor("#26262A");
            rippleColor = Color.parseColor("#26FFFFFF");
            textColor = Color.WHITE;
            subTextColor = Color.parseColor("#8E8E93");
            badgeBgColor = Color.parseColor("#1C1C1E");
        }
    }

    private void bindViews() {
        root = findViewById(R.id.gamesGalleryRoot);
        rotaryDial = findViewById(R.id.rotaryGameDial);
        btnSoundToggle = findViewById(R.id.btnSoundToggle);

        pillRetro = findViewById(R.id.pillRetro);
        pillSpecial = findViewById(R.id.pillSpecial);
        tvPillRetro = findViewById(R.id.tvPillRetro);
        tvPillSpecial = findViewById(R.id.tvPillSpecial);

        tvSelectedCategory = findViewById(R.id.tvSelectedCategory);
        tvSelectedGameName = findViewById(R.id.tvSelectedGameName);
        btnHelpMyPlanet = findViewById(R.id.btnHelpMyPlanet);
        btnPlaySelected = findViewById(R.id.btnPlaySelected);
    }

    @SuppressLint("DiscouragedApi")
    private void buildGameEntries() {
        gameSlots.clear();
        gameActivities.clear();

        // Retro (0..3)
        addGame("Snake", "Retro", true, loadDrawableBitmap(R.drawable.gamesnake_preview), SnakeGameActivity.class);
        addGame("Tetris", "Retro", true, loadDrawableBitmap(R.drawable.tetris_preview), TetrisActivity.class);
        addGame("Maze Ball", "Retro", true, loadDrawableBitmap(R.drawable.maze_game), MazeBallActivity.class);
        addGame("Breakout", "Retro", true, loadDrawableBitmap(R.drawable.breakout_preview), BreakoutActivity.class);

        // Special (4..7)
        int customThriveId = getResources().getIdentifier("thrive_preview", "drawable", getPackageName());
        Bitmap thriveBmp = (customThriveId != 0) ? loadDrawableBitmap(customThriveId) : createThrivePreviewBitmap();
        addGame("Rag Thrive", "Special", false, thriveBmp, ThriveActivity.class);

        addGame("Flappy Bird", "Special", false, loadDrawableBitmap(R.drawable.flappy_preview), FlappyBirdActivity.class);

        int customDriveOnId = getResources().getIdentifier("driveonicon", "drawable", getPackageName());
        Bitmap driveOnBmp = (customDriveOnId != 0) ? loadDrawableBitmap(customDriveOnId) : createDriveOnPreviewBitmap();
        addGame("DriveOn", "Special", false, driveOnBmp, DriveOnActivity.class);

        addGame("My Planet", "Special", false, loadDrawableBitmap(R.drawable.myplanet_preview), GlobeGameActivity.class);
    }

    private void addGame(String title, String category, boolean isRetro, Bitmap bmp, Class<?> targetActivity) {
        gameSlots.add(new RotaryGameDialView.GameSlot(title, category, isRetro, bmp));
        gameActivities.add(targetActivity);
    }

    private void applyStyling() {
        TextView title = findViewById(R.id.tvGamesTitle);
        TextView subtitle = findViewById(R.id.tvGamesSubtitle);
        View dotRetro = findViewById(R.id.dotRetro);
        View dotSpecial = findViewById(R.id.dotSpecial);
        View selectedGameDock = findViewById(R.id.selectedGameDock);

        if (root != null) root.setBackgroundColor(bgColor);
        if (title != null) title.setTextColor(textColor);
        if (subtitle != null) subtitle.setTextColor(subTextColor);

        if (dotRetro != null) {
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(retroAccentColor);
            dotRetro.setBackground(dot);
        }
        if (dotSpecial != null) {
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(specialAccentColor);
            dotSpecial.setBackground(dot);
        }

        if (pillRetro != null) {
            pillRetro.setOnClickListener(v -> {
                if (rotaryDial != null) rotaryDial.setSelectedIndex(0, true);
            });
        }
        if (pillSpecial != null) {
            pillSpecial.setOnClickListener(v -> {
                if (rotaryDial != null) rotaryDial.setSelectedIndex(4, true);
            });
        }

        if (selectedGameDock != null) {
            selectedGameDock.setBackground(createRoundedBg(cardColor, cardStrokeColor, dp(20), false));
        }

        if (tvSelectedGameName != null) tvSelectedGameName.setTextColor(textColor);

        if (btnHelpMyPlanet != null) {
            GradientDrawable helpBg = new GradientDrawable();
            helpBg.setShape(GradientDrawable.OVAL);
            helpBg.setStroke(dp(1.5f), subTextColor);
            btnHelpMyPlanet.setTextColor(textColor);
            btnHelpMyPlanet.setBackground(helpBg);
            final int finalTheme = themeState;
            btnHelpMyPlanet.setOnClickListener(v -> showInstructionsDialog(finalTheme));
        }

        if (btnSoundToggle != null) {
            updateSoundButtonUI();
            btnSoundToggle.setOnClickListener(v -> {
                dialSfxEnabled = !dialSfxEnabled;
                getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE)
                        .edit()
                        .putBoolean(PREF_DIAL_SFX, dialSfxEnabled)
                        .apply();
                if (rotaryDial != null) {
                    rotaryDial.setSoundEnabled(dialSfxEnabled);
                    if (dialSfxEnabled) {
                        rotaryDial.playPreviewClick();
                    }
                }
                updateSoundButtonUI();
            });
        }

        if (btnPlaySelected != null) {
            btnPlaySelected.setOnClickListener(v -> launchGameAt(selectedIndex));
        }

        if (rotaryDial != null) {
            rotaryDial.setThemeState(themeState);
            rotaryDial.setSoundEnabled(dialSfxEnabled);
            rotaryDial.setGameSlots(gameSlots);
            rotaryDial.setDialListener(new RotaryGameDialView.DialListener() {
                @Override
                public void onGameFocused(int index, RotaryGameDialView.GameSlot slot) {
                    selectedIndex = index;
                    updateSelectedDock(index, slot);
                }

                @Override
                public void onGameLaunched(int index, RotaryGameDialView.GameSlot slot) {
                    selectedIndex = index;
                    launchGameAt(index);
                }
            });
            rotaryDial.setSelectedIndex(selectedIndex, true);
        } else if (!gameSlots.isEmpty()) {
            updateSelectedDock(selectedIndex, gameSlots.get(selectedIndex));
        }
    }

    private void updateSoundButtonUI() {
        if (btnSoundToggle == null) return;
        btnSoundToggle.setText(dialSfxEnabled ? "SFX ON" : "SFX OFF");
        int activeStroke = dialSfxEnabled ? retroAccentColor : cardStrokeColor;
        btnSoundToggle.setTextColor(dialSfxEnabled ? textColor : subTextColor);
        btnSoundToggle.setBackground(createRoundedBg(badgeBgColor, activeStroke, dp(16), true));
    }

    private void updateSelectedDock(int index, RotaryGameDialView.GameSlot slot) {
        if (slot == null) return;
        int accent = slot.isRetro ? retroAccentColor : specialAccentColor;

        if (tvSelectedGameName != null) {
            tvSelectedGameName.setText(slot.title);
        }
        if (tvSelectedCategory != null) {
            tvSelectedCategory.setText(slot.category.toUpperCase());
            tvSelectedCategory.setTextColor(accent);
            GradientDrawable catBg = new GradientDrawable();
            catBg.setColor(Color.argb(themeState == 0 ? 32 : 42,
                    Color.red(accent), Color.green(accent), Color.blue(accent)));
            catBg.setCornerRadius(dp(10));
            tvSelectedCategory.setBackground(catBg);
        }
        if (btnHelpMyPlanet != null) {
            boolean isMyPlanet = (index == 7);
            btnHelpMyPlanet.setVisibility(isMyPlanet ? View.VISIBLE : View.GONE);
        }
        if (btnPlaySelected != null) {
            btnPlaySelected.setTextColor(Color.WHITE);
            btnPlaySelected.setBackground(createRoundedBg(accent, accent, dp(22), true));
        }

        if (pillRetro != null && tvPillRetro != null) {
            boolean active = slot.isRetro;
            pillRetro.setBackground(createRoundedBg(
                    active ? Color.argb(themeState == 0 ? 32 : 46, 255, 159, 10) : badgeBgColor,
                    active ? retroAccentColor : cardStrokeColor,
                    dp(14), true));
            tvPillRetro.setTextColor(active ? textColor : subTextColor);
        }
        if (pillSpecial != null && tvPillSpecial != null) {
            boolean active = !slot.isRetro;
            pillSpecial.setBackground(createRoundedBg(
                    active ? Color.argb(themeState == 0 ? 32 : 46, 94, 92, 230) : badgeBgColor,
                    active ? specialAccentColor : cardStrokeColor,
                    dp(14), true));
            tvPillSpecial.setTextColor(active ? textColor : subTextColor);
        }
    }

    private void launchGameAt(int index) {
        if (index < 0 || index >= gameActivities.size()) return;
        startActivity(new Intent(GamesGalleryActivity.this, gameActivities.get(index)));
    }

    private Drawable createRoundedBg(int fillColor, int strokeColor, int radiusPx, boolean withRipple) {
        GradientDrawable content = new GradientDrawable();
        content.setColor(fillColor);
        content.setCornerRadius(radiusPx);
        content.setStroke(dp(1), strokeColor);

        if (withRipple && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(Color.WHITE);
            mask.setCornerRadius(radiusPx);
            return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
        }
        return content;
    }

    private Bitmap loadDrawableBitmap(int drawableResId) {
        try {
            Drawable drawable = ContextCompat.getDrawable(this, drawableResId);
            if (drawable == null) return null;
            if (drawable instanceof BitmapDrawable) {
                Bitmap b = ((BitmapDrawable) drawable).getBitmap();
                if (b != null) return b;
            }
            int w = drawable.getIntrinsicWidth() > 0 ? drawable.getIntrinsicWidth() : 256;
            int h = drawable.getIntrinsicHeight() > 0 ? drawable.getIntrinsicHeight() : 256;
            int maxDim = 256;
            if (w > maxDim || h > maxDim) {
                float scale = Math.min((float) maxDim / w, (float) maxDim / h);
                w = Math.max(1, Math.round(w * scale));
                h = Math.max(1, Math.round(h * scale));
            }
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            drawable.setBounds(0, 0, w, h);
            drawable.draw(c);
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_SELECTED_INDEX, selectedIndex);
    }

    private void setupCircularReveal(Bundle savedInstanceState) {
        Intent intent = getIntent();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && root != null) {
            if (savedInstanceState == null) {
                root.setVisibility(View.INVISIBLE);
                ViewTreeObserver viewTreeObserver = root.getViewTreeObserver();
                if (viewTreeObserver.isAlive()) {
                    viewTreeObserver.addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                        @Override
                        public void onGlobalLayout() {
                            root.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                            if (isFinishing() || isDestroyed() || !root.isAttachedToWindow()) return;
                            revealX = intent.getIntExtra("REVEAL_X", root.getWidth() / 2);
                            revealY = intent.getIntExtra("REVEAL_Y", root.getHeight() / 2);
                            float finalRadius = (float) Math.hypot(root.getWidth(), root.getHeight());
                            Animator circularReveal = ViewAnimationUtils.createCircularReveal(root, revealX, revealY, 0, finalRadius);
                            circularReveal.setDuration(350);
                            circularReveal.setInterpolator(new DecelerateInterpolator());
                            root.setVisibility(View.VISIBLE);
                            circularReveal.start();
                        }
                    });
                }
            } else {
                root.setVisibility(View.VISIBLE);
                root.post(() -> {
                    revealX = intent.getIntExtra("REVEAL_X", root.getWidth() / 2);
                    revealY = intent.getIntExtra("REVEAL_Y", root.getHeight() / 2);
                });
            }
        }
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isExiting) return;
                isExiting = true;

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
                        && root != null && root.isAttachedToWindow()
                        && root.getWidth() > 0 && root.getHeight() > 0) {
                    int exitX = (revealX > 0 && revealX <= root.getWidth()) ? revealX : root.getWidth() / 2;
                    int exitY = (revealY > 0 && revealY <= root.getHeight()) ? revealY : root.getHeight() / 2;
                    float startRadius = (float) Math.hypot(root.getWidth(), root.getHeight());
                    Animator circularReveal = ViewAnimationUtils.createCircularReveal(root, exitX, exitY, startRadius, 0);
                    circularReveal.setDuration(320);
                    circularReveal.setInterpolator(new DecelerateInterpolator());
                    circularReveal.addListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator animation) {
                            root.setVisibility(View.INVISIBLE);
                            finish();
                            overridePendingTransition(0, 0);
                        }
                    });
                    circularReveal.start();
                } else {
                    finish();
                    overridePendingTransition(0, 0);
                }
            }
        });
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private Bitmap createThrivePreviewBitmap() {
        int w = 256, h = 256;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);

        RectF cardRect = new RectF(0, 0, w, h);
        Path clipPath = new Path();
        clipPath.addOval(cardRect, Path.Direction.CW);
        canvas.clipPath(clipPath);

        paint.setColor(Color.parseColor("#112218"));
        canvas.drawRect(cardRect, paint);
        paint.setColor(Color.parseColor("#1A3023"));
        paint.setStrokeWidth(3f);
        for (int gx = 64; gx < w; gx += 64) canvas.drawLine(gx, 0, gx, h, paint);
        for (int gy = 64; gy < h; gy += 64) canvas.drawLine(0, gy, w, gy, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#1D9A50"));
        canvas.drawCircle(36f, h * 0.24f, 48f, paint);
        canvas.drawCircle(w * 0.80f, 36f, 44f, paint);

        canvas.save();
        canvas.translate(w * 0.50f, h * 0.56f);
        stroke.setColor(Color.parseColor("#0D1B2A"));
        stroke.setStrokeWidth(4f);
        paint.setColor(Color.parseColor("#1D4ED8"));
        canvas.drawCircle(0f, 0f, 26f, paint);
        canvas.drawCircle(0f, 0f, 26f, stroke);
        canvas.restore();
        return bmp;
    }

    private Bitmap createDriveOnPreviewBitmap() {
        int w = 256, h = 256;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF cardRect = new RectF(0, 0, w, h);
        Path clipPath = new Path();
        clipPath.addOval(cardRect, Path.Direction.CW);
        canvas.clipPath(clipPath);

        paint.setColor(Color.parseColor("#88C478"));
        canvas.drawRect(cardRect, paint);
        paint.setColor(Color.parseColor("#334155"));
        canvas.drawRect(w * 0.35f, 0, w * 0.65f, h, paint);
        canvas.drawRect(0, h * 0.35f, w, h * 0.65f, paint);
        return bmp;
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        enforceStatusBarIcons();
        if (rotaryDial != null) {
            rotaryDial.resetAfterReturn();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) enforceStatusBarIcons();
    }

    private void enforceStatusBarIcons() {
        getWindow().setStatusBarColor(bgColor);
        View decor = getWindow().getDecorView();
        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), decor);
        boolean isLight = (themeState == 0);
        controller.setAppearanceLightStatusBars(isLight);
        controller.setAppearanceLightNavigationBars(isLight);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getWindow().setNavigationBarColor(bgColor);
        }
    }

    private void showInstructionsDialog(int themeState) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        int dialogBgColor, dialogTextColor, dialogSubTextColor;
        if (themeState == 0) {
            dialogBgColor = Color.WHITE;
            dialogTextColor = Color.parseColor("#1C1C1E");
            dialogSubTextColor = Color.parseColor("#666666");
        } else {
            dialogBgColor = Color.parseColor("#242426");
            dialogTextColor = Color.WHITE;
            dialogSubTextColor = Color.parseColor("#B0B0B8");
        }

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(24);
        layout.setPadding(pad, pad, pad, pad);
        GradientDrawable bgGd = new GradientDrawable();
        bgGd.setColor(dialogBgColor);
        bgGd.setCornerRadius(dp(22));
        layout.setBackground(bgGd);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("How to Play");
        tvTitle.setTextSize(22f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(dialogTextColor);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setPadding(0, 0, 0, dp(16));

        TextView tvMessage = new TextView(this);
        tvMessage.setText(
                "Explore Phase:\n" +
                        "Swipe to rotate the globe and double-tap to cycle through different planets. Enjoy the relaxing view of space!\n\n" +
                        "Alien Invasion:\n" +
                        "Ready for a challenge? Long-press the planet to trigger an invasion! Tap incoming UFOs to destroy them before they crash into the surface and take your lives.\n\n" +
                        "Divine Shield:\n" +
                        "For every 25 points you score, you will unleash a majestic celestial shockwave that instantly destroys all nearby enemies."
        );
        tvMessage.setTextSize(14.5f);
        tvMessage.setTextColor(dialogSubTextColor);
        tvMessage.setLineSpacing(0, 1.3f);
        tvMessage.setPadding(0, 0, 0, dp(22));

        Button btnGotIt = new Button(this);
        btnGotIt.setText("Got it!");
        btnGotIt.setTextColor(Color.WHITE);
        btnGotIt.setAllCaps(false);
        btnGotIt.setTextSize(16f);
        btnGotIt.setTypeface(null, Typeface.BOLD);
        GradientDrawable btnGd = new GradientDrawable();
        btnGd.setColor(Color.parseColor("#4A90E2"));
        btnGd.setCornerRadius(dp(24));
        btnGotIt.setBackground(btnGd);
        btnGotIt.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        layout.addView(tvTitle);
        layout.addView(tvMessage);
        layout.addView(btnGotIt);

        AlertDialog dialog = builder.setView(layout).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        btnGotIt.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }
}