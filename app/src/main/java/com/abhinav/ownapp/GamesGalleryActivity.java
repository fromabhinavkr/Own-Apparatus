package com.abhinav.ownapp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import java.util.function.Supplier;

public class GamesGalleryActivity extends AppCompatActivity {

    @SuppressWarnings("SpellCheckingInspection")
    private static final String DRAWABLE_THRIVE = "thrive_preview";
    @SuppressWarnings("SpellCheckingInspection")
    private static final String DRAWABLE_DRIVE_ON = "driveonicon";
    @SuppressWarnings("SpellCheckingInspection")
    private static final String DRAWABLE_SILK_BLADE = "silkblade_preview";
    @SuppressWarnings("SpellCheckingInspection")
    private static final String DRAWABLE_BOARD_GAME = "boardgame_preview";

    private LinearLayout root;
    private int revealX;
    private int revealY;
    private boolean isExiting = false;
    private boolean isLaunchingGame = false;

    private int themeState;
    private int bgColor;
    private AlertDialog instructionsDialog;
    private Animator activeRevealAnimator;
    private ViewTreeObserver.OnGlobalLayoutListener revealLayoutListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);

        setContentView(R.layout.activity_games_gallery);

        SharedPreferences prefs = getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);
        themeState = prefs.getInt("app_theme_state", -1);
        if (themeState == -1) {
            boolean oldDark = prefs.getBoolean(SnakeWidget.PREF_IS_DARK, true);
            themeState = oldDark ? 1 : 0;
        }

        final int cardColor;
        final int cardStrokeColor;
        final int rippleColor;
        final int textColor;
        final int subTextColor;
        final int cardTextColor;
        final int cardHelpColor;
        final int badgeBgColor;
        final int dividerColor;
        final int retroAccentColor = Color.parseColor("#FF9F0A");   // Warm Amber for Retro
        final int specialAccentColor = Color.parseColor("#5E5CE6"); // Vibrant Indigo for Special

        if (themeState == 0) { // Light Mode (Pure White Layout)
            bgColor = Color.WHITE;
            cardColor = Color.parseColor("#7FA4C4");
            cardStrokeColor = Color.parseColor("#FFFFFF");
            rippleColor = Color.parseColor("#26FFFFFF");
            textColor = Color.parseColor("#1C1C1E");
            subTextColor = Color.parseColor("#6B7280");
            cardTextColor = Color.WHITE;
            cardHelpColor = Color.parseColor("#D1D1D6");
            badgeBgColor = Color.parseColor("#EBEBF0");
            dividerColor = Color.parseColor("#E5E7EB");
        } else if (themeState == 1) { // Standard Dark Mode
            bgColor = Color.parseColor("#161618");
            cardColor = Color.parseColor("#242426");
            cardStrokeColor = Color.parseColor("#343438");
            rippleColor = Color.parseColor("#26FFFFFF");
            textColor = Color.WHITE;
            subTextColor = Color.parseColor("#98989F");
            cardTextColor = Color.WHITE;
            cardHelpColor = Color.parseColor("#98989F");
            badgeBgColor = Color.parseColor("#2C2C2E");
            dividerColor = Color.parseColor("#2C2C2E");
        } else { // Star Mode (AMOLED Pure Black)
            bgColor = Color.parseColor("#000000");
            cardColor = Color.parseColor("#141416");
            cardStrokeColor = Color.parseColor("#26262A");
            rippleColor = Color.parseColor("#26FFFFFF");
            textColor = Color.WHITE;
            subTextColor = Color.parseColor("#8E8E93");
            cardTextColor = Color.WHITE;
            cardHelpColor = Color.parseColor("#8E8E93");
            badgeBgColor = Color.parseColor("#1C1C1E");
            dividerColor = Color.parseColor("#1F1F22");
        }

        root = findViewById(R.id.gamesGalleryRoot);
        TextView title = findViewById(R.id.tvGamesTitle);
        TextView subtitle = findViewById(R.id.tvGamesSubtitle);

        View accentRetro = findViewById(R.id.accentRetro);
        TextView tvSectionRetro = findViewById(R.id.tvSectionRetro);
        TextView badgeRetro = findViewById(R.id.badgeRetro);

        View dividerSections = findViewById(R.id.dividerSections);

        View accentSpecial = findViewById(R.id.accentSpecial);
        TextView tvSectionSpecial = findViewById(R.id.tvSectionSpecial);
        TextView badgeSpecial = findViewById(R.id.badgeSpecial);

        if (root != null) root.setBackgroundColor(bgColor);
        if (title != null) title.setTextColor(textColor);
        if (subtitle != null) subtitle.setTextColor(subTextColor);

        styleSectionHeader(accentRetro, tvSectionRetro, badgeRetro, retroAccentColor, textColor, subTextColor, badgeBgColor);
        styleSectionHeader(accentSpecial, tvSectionSpecial, badgeSpecial, specialAccentColor, textColor, subTextColor, badgeBgColor);
        if (dividerSections != null) dividerSections.setBackgroundColor(dividerColor);

        setupSystemBarInsets();
        enforceStatusBarIcons();
        setupCircularReveal(savedInstanceState);
        setupBackNavigation();

        // ==================== RETRO GAMES ====================
        bindGameCard(R.id.cardSnakeGame, R.id.textSnakeGame, cardColor, cardStrokeColor, rippleColor, cardTextColor, SnakeGameActivity.class);
        bindGameCard(R.id.cardTetris, R.id.textTetris, cardColor, cardStrokeColor, rippleColor, cardTextColor, TetrisActivity.class);
        bindGameCard(R.id.cardMazeBall, R.id.textMazeBall, cardColor, cardStrokeColor, rippleColor, cardTextColor, MazeBallActivity.class);
        bindGameCard(R.id.cardBreakout, R.id.textBreakout, cardColor, cardStrokeColor, rippleColor, cardTextColor, BreakoutActivity.class);

        // ==================== SPECIAL GAMES ====================
        // 1. Rag Thrive
        bindGameCard(R.id.cardThrive, R.id.textThrive, cardColor, cardStrokeColor, rippleColor, cardTextColor, ThriveActivity.class);
        loadPreviewImage(findViewById(R.id.imgThrive), this::createThrivePreviewBitmap, DRAWABLE_THRIVE);

        // 2. Flappy Bird
        bindGameCard(R.id.cardFlappyBird, R.id.textFlappyBird, cardColor, cardStrokeColor, rippleColor, cardTextColor, FlappyBirdActivity.class);

        // 3. DriveOn
        bindGameCard(R.id.cardDriveOn, R.id.textDriveOn, cardColor, cardStrokeColor, rippleColor, cardTextColor, DriveOnActivity.class);
        loadPreviewImage(findViewById(R.id.imgDriveOn), this::createDriveOnPreviewBitmap, DRAWABLE_DRIVE_ON);

        // 4. My Planet (with Help button)
        bindGameCard(R.id.cardMyPlanet, R.id.textMyPlanet, cardColor, cardStrokeColor, rippleColor, cardTextColor, GlobeGameActivity.class);
        TextView btnHelpMyPlanet = findViewById(R.id.btnHelpMyPlanet);
        if (btnHelpMyPlanet != null) {
            GradientDrawable helpBg = new GradientDrawable();
            helpBg.setShape(GradientDrawable.OVAL);
            helpBg.setStroke(dp(1.5f), cardHelpColor);
            btnHelpMyPlanet.setTextColor(cardHelpColor);
            btnHelpMyPlanet.setBackground(helpBg);
            btnHelpMyPlanet.setOnClickListener(v -> showInstructionsDialog());
        }

        // 5. Silk Blade
        bindGameCard(R.id.cardSilkBlade, R.id.textSilkBlade, cardColor, cardStrokeColor, rippleColor, cardTextColor, SilkBladeActivity.class);
        loadPreviewImage(findViewById(R.id.imgSilkBlade), this::createSilkBladePreviewBitmap, DRAWABLE_SILK_BLADE, DRAWABLE_BOARD_GAME);
    }

    @SuppressLint("DiscouragedApi")
    private void loadPreviewImage(ImageView imageView, Supplier<Bitmap> fallbackProvider, String... drawableNames) {
        if (imageView == null) return;
        for (String name : drawableNames) {
            int resId = getResources().getIdentifier(name, "drawable", getPackageName());
            if (resId != 0) {
                imageView.setImageResource(resId);
                return;
            }
        }
        imageView.setImageBitmap(fallbackProvider.get());
    }

    private void bindGameCard(int cardId, int titleId, int cardColor, int strokeColor, int rippleColor, int textColor, Class<?> targetActivity) {
        View card = findViewById(cardId);
        TextView label = findViewById(titleId);
        if (card != null) {
            card.setBackground(createCardBg(cardColor, strokeColor, rippleColor));
            card.setOnClickListener(v -> {
                if (isExiting || isLaunchingGame) return;
                isLaunchingGame = true;
                startActivity(new Intent(GamesGalleryActivity.this, targetActivity));
            });
        }
        if (label != null) {
            label.setTextColor(textColor);
        }
    }

    private void styleSectionHeader(View accentBar, TextView titleView, TextView badgeView,
                                    int accentColor, int textColor, int subTextColor, int badgeBgColor) {
        if (accentBar != null) {
            GradientDrawable barBg = new GradientDrawable();
            barBg.setColor(accentColor);
            barBg.setCornerRadius(dp(4));
            accentBar.setBackground(barBg);
        }
        if (titleView != null) {
            titleView.setTextColor(textColor);
        }
        if (badgeView != null) {
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(badgeBgColor);
            pill.setCornerRadius(dp(12));
            badgeView.setBackground(pill);
            badgeView.setTextColor(subTextColor);
        }
    }

    private Drawable createCardBg(int cardColor, int strokeColor, int rippleColor) {
        GradientDrawable content = new GradientDrawable();
        content.setColor(cardColor);
        content.setCornerRadius(dp(16));
        content.setStroke(dp(1), strokeColor);

        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(dp(16));
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    private void setupSystemBarInsets() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && root != null) {
            final int initialLeft = root.getPaddingLeft();
            final int initialTop = root.getPaddingTop();
            final int initialRight = root.getPaddingRight();
            final int initialBottom = root.getPaddingBottom();
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
                Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(
                        initialLeft + bars.left,
                        initialTop + bars.top,
                        initialRight + bars.right,
                        initialBottom + bars.bottom
                );
                return windowInsets;
            });
        }
    }

    private void setupCircularReveal(Bundle savedInstanceState) {
        if (root == null) return;
        Intent intent = getIntent();
        if (savedInstanceState == null) {
            root.setVisibility(View.INVISIBLE);
            ViewTreeObserver viewTreeObserver = root.getViewTreeObserver();
            if (viewTreeObserver.isAlive()) {
                revealLayoutListener = new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        removeRevealLayoutListener();
                        if (isFinishing() || isDestroyed() || !root.isAttachedToWindow()) return;
                        if (root.getWidth() <= 0 || root.getHeight() <= 0) {
                            root.setVisibility(View.VISIBLE);
                            return;
                        }
                        revealX = intent.getIntExtra("REVEAL_X", root.getWidth() / 2);
                        revealY = intent.getIntExtra("REVEAL_Y", root.getHeight() / 2);
                        float finalRadius = (float) Math.hypot(root.getWidth(), root.getHeight());
                        activeRevealAnimator = ViewAnimationUtils.createCircularReveal(root, revealX, revealY, 0, finalRadius);
                        activeRevealAnimator.setDuration(350);
                        activeRevealAnimator.setInterpolator(new DecelerateInterpolator());
                        root.setVisibility(View.VISIBLE);
                        activeRevealAnimator.start();
                    }
                };
                viewTreeObserver.addOnGlobalLayoutListener(revealLayoutListener);
            }
        } else {
            root.setVisibility(View.VISIBLE);
            root.post(() -> {
                if (isFinishing() || isDestroyed() || root == null) return;
                revealX = intent.getIntExtra("REVEAL_X", root.getWidth() / 2);
                revealY = intent.getIntExtra("REVEAL_Y", root.getHeight() / 2);
            });
        }
    }

    private void removeRevealLayoutListener() {
        if (root != null && revealLayoutListener != null) {
            ViewTreeObserver observer = root.getViewTreeObserver();
            if (observer.isAlive()) {
                observer.removeOnGlobalLayoutListener(revealLayoutListener);
            }
            revealLayoutListener = null;
        }
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isExiting) return;
                isExiting = true;

                if (activeRevealAnimator != null && activeRevealAnimator.isRunning()) {
                    activeRevealAnimator.cancel();
                }

                if (root != null && root.isAttachedToWindow()
                        && root.getWidth() > 0 && root.getHeight() > 0) {
                    int exitX = (revealX > 0 && revealX <= root.getWidth()) ? revealX : root.getWidth() / 2;
                    int exitY = (revealY > 0 && revealY <= root.getHeight()) ? revealY : root.getHeight() / 2;
                    float startRadius = (float) Math.hypot(root.getWidth(), root.getHeight());
                    activeRevealAnimator = ViewAnimationUtils.createCircularReveal(root, exitX, exitY, startRadius, 0);
                    activeRevealAnimator.setDuration(320);
                    activeRevealAnimator.setInterpolator(new DecelerateInterpolator());
                    activeRevealAnimator.addListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator animation) {
                            if (isFinishing() || isDestroyed()) return;
                            root.setVisibility(View.INVISIBLE);
                            finishWithoutTransition();
                        }
                    });
                    activeRevealAnimator.start();
                } else {
                    finishWithoutTransition();
                }
            }
        });
    }

    private void finishWithoutTransition() {
        finish();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
        } else {
            disableLegacyCloseTransition();
        }
    }

    @SuppressWarnings("deprecation")
    private void disableLegacyCloseTransition() {
        overridePendingTransition(0, 0);
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private Bitmap createThrivePreviewBitmap() {
        int w = 400, h = 300;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);

        RectF cardRect = new RectF(0, 0, w, h);
        Path clipPath = new Path();
        clipPath.addRoundRect(cardRect, 44f, 44f, Path.Direction.CW);
        canvas.clipPath(clipPath);

        paint.setColor(Color.parseColor("#112218"));
        canvas.drawRect(cardRect, paint);
        paint.setColor(Color.parseColor("#1A3023"));
        paint.setStrokeWidth(3f);
        for (int gx = 80; gx < w; gx += 80) canvas.drawLine(gx, 0, gx, h, paint);
        for (int gy = 80; gy < h; gy += 80) canvas.drawLine(0, gy, w, gy, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#1D9A50"));
        canvas.drawCircle(35f, h * 0.22f, 68f, paint);
        canvas.drawCircle(w * 0.82f, 28f, 64f, paint);

        canvas.save();
        canvas.translate(w * 0.42f, h * 0.58f);
        stroke.setColor(Color.parseColor("#0D1B2A"));
        stroke.setStrokeWidth(4.5f);
        paint.setColor(Color.parseColor("#1D4ED8"));
        canvas.drawCircle(0f, 0f, 28f, paint);
        canvas.drawCircle(0f, 0f, 28f, stroke);
        canvas.restore();
        return bmp;
    }

    private Bitmap createDriveOnPreviewBitmap() {
        int w = 400, h = 300;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF cardRect = new RectF(0, 0, w, h);
        Path clipPath = new Path();
        clipPath.addRoundRect(cardRect, 44f, 44f, Path.Direction.CW);
        canvas.clipPath(clipPath);

        paint.setColor(Color.parseColor("#88C478"));
        canvas.drawRect(cardRect, paint);
        paint.setColor(Color.parseColor("#334155"));
        canvas.drawRect(w * 0.35f, 0, w * 0.65f, h, paint);
        canvas.drawRect(0, h * 0.35f, w, h * 0.65f, paint);
        return bmp;
    }

    private Bitmap createSilkBladePreviewBitmap() {
        int w = 400, h = 300;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);

        RectF cardRect = new RectF(0, 0, w, h);
        Path clipPath = new Path();
        clipPath.addRoundRect(cardRect, 44f, 44f, Path.Direction.CW);
        canvas.clipPath(clipPath);

        paint.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xFF0A221B, 0xFF1F543E, 0xFF479868},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(cardRect, paint);
        paint.setShader(null);

        paint.setColor(0x99D9FF7A);
        canvas.drawCircle(72f, 68f, 6f, paint);
        canvas.drawCircle(324f, 92f, 5f, paint);
        canvas.drawCircle(286f, 52f, 4f, paint);
        canvas.drawCircle(110f, 145f, 4.5f, paint);

        paint.setColor(0xFF141C1A);
        canvas.drawRoundRect(new RectF(-20f, 224f, 290f, 260f), 12f, 12f, paint);
        paint.setColor(0xFF6CD136);
        for (float mx = 10f; mx < 275f; mx += 26f) {
            canvas.drawCircle(mx, 224f, 11f, paint);
        }

        canvas.save();
        canvas.translate(w * 0.50f, 168f);

        stroke.setColor(0xFFEAF0F5);
        stroke.setStrokeWidth(7f);
        canvas.drawLine(-68f, -12f, 84f, 38f, stroke);
        stroke.setStrokeWidth(5f);
        canvas.drawCircle(-76f, -14f, 10f, stroke);

        Path cloak = new Path();
        cloak.moveTo(-14f, -12f);
        cloak.lineTo(16f, -12f);
        cloak.quadTo(44f, 16f, 44f, 46f);
        cloak.quadTo(0f, 56f, -48f, 44f);
        cloak.quadTo(-34f, 12f, -14f, -12f);
        cloak.close();
        paint.setColor(0xFFC93044);
        canvas.drawPath(cloak, paint);

        Path mask = new Path();
        mask.moveTo(24f, -14f);
        mask.quadTo(32f, -44f, -2f, -82f);
        mask.quadTo(-10f, -56f, -14f, -48f);
        mask.quadTo(-34f, -72f, -44f, -84f);
        mask.quadTo(-38f, -34f, -12f, -12f);
        mask.quadTo(8f, -4f, 24f, -14f);
        mask.close();
        paint.setColor(0xFFF6F7F4);
        canvas.drawPath(mask, paint);
        stroke.setColor(0xFF1A1C20);
        stroke.setStrokeWidth(4.5f);
        canvas.drawPath(mask, stroke);

        paint.setColor(0xFF111317);
        canvas.drawOval(new RectF(7f, -36f, 20f, -20f), paint);

        canvas.restore();
        return bmp;
    }

    @Override
    protected void onResume() {
        super.onResume();
        isLaunchingGame = false;
        isExiting = false;
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        enforceStatusBarIcons();
    }

    @Override
    protected void onDestroy() {
        removeRevealLayoutListener();
        if (activeRevealAnimator != null) {
            activeRevealAnimator.cancel();
            activeRevealAnimator = null;
        }
        if (instructionsDialog != null && instructionsDialog.isShowing()) {
            instructionsDialog.dismiss();
        }
        instructionsDialog = null;
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) enforceStatusBarIcons();
    }

    private void enforceStatusBarIcons() {
        View decor = getWindow().getDecorView();
        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), decor);
        boolean isLight = (themeState == 0);
        controller.setAppearanceLightStatusBars(isLight);
        controller.setAppearanceLightNavigationBars(isLight);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            applyLegacySystemBarColors(bgColor);
        }
    }

    @SuppressWarnings("deprecation")
    private void applyLegacySystemBarColors(int color) {
        getWindow().setStatusBarColor(color);
        getWindow().setNavigationBarColor(color);
    }

    private void showInstructionsDialog() {
        if (instructionsDialog != null && instructionsDialog.isShowing()) {
            instructionsDialog.dismiss();
        }

        int dialogBgColor = (themeState == 0) ? Color.WHITE : Color.parseColor("#242426");
        int dialogTextColor = (themeState == 0) ? Color.parseColor("#1C1C1E") : Color.WHITE;
        int dialogSubTextColor = (themeState == 0) ? Color.parseColor("#666666") : Color.parseColor("#B0B0B8");

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(24);
        layout.setPadding(pad, pad, pad, pad);
        GradientDrawable bgGd = new GradientDrawable();
        bgGd.setColor(dialogBgColor);
        bgGd.setCornerRadius(dp(22));
        layout.setBackground(bgGd);

        Button btnGotIt = createDialogActionButton();
        layout.addView(createDialogTitleView(dialogTextColor));
        layout.addView(createDialogMessageView(dialogSubTextColor));
        layout.addView(btnGotIt);

        instructionsDialog = new AlertDialog.Builder(this).setView(layout).create();
        if (instructionsDialog.getWindow() != null) {
            instructionsDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        btnGotIt.setOnClickListener(v -> instructionsDialog.dismiss());
        instructionsDialog.show();
    }

    private TextView createDialogTitleView(int textColor) {
        TextView tvTitle = new TextView(this);
        tvTitle.setText(R.string.how_to_play_title);
        tvTitle.setTextSize(22f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(textColor);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setPadding(0, 0, 0, dp(16));
        return tvTitle;
    }

    private TextView createDialogMessageView(int textColor) {
        TextView tvMessage = new TextView(this);
        tvMessage.setText(R.string.how_to_play_my_planet_message);
        tvMessage.setTextSize(14.5f);
        tvMessage.setTextColor(textColor);
        tvMessage.setLineSpacing(0, 1.3f);
        tvMessage.setPadding(0, 0, 0, dp(22));
        return tvMessage;
    }

    private Button createDialogActionButton() {
        Button btnGotIt = new Button(this);
        btnGotIt.setText(R.string.how_to_play_got_it);
        btnGotIt.setTextColor(Color.WHITE);
        btnGotIt.setAllCaps(false);
        btnGotIt.setTextSize(16f);
        btnGotIt.setTypeface(null, Typeface.BOLD);
        GradientDrawable btnGd = new GradientDrawable();
        btnGd.setColor(Color.parseColor("#4A90E2"));
        btnGd.setCornerRadius(dp(24));
        btnGotIt.setBackground(btnGd);
        btnGotIt.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        return btnGotIt;
    }
}