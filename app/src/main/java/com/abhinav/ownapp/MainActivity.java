package com.abhinav.ownapp;

import android.Manifest;
import android.animation.*;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import androidx.activity.*;
import androidx.activity.result.*;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.*;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.*;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;

@SuppressWarnings("all")
public class MainActivity extends AppCompatActivity {

    public static final String EXTRA_IN_APP_START = "own_in_app_start", EXTRA_AUTO_START = "own_auto_start";
    public static final Set<String> sSilentStopServices = Collections.synchronizedSet(new HashSet<>());
    private static volatile boolean sOwnHomeInForeground = false, sIsThemeRecreating = false;
    private static int sThemeGen = 0;
    public static Bitmap sThemeSnapshot = null;
    public static int sRevealX = -1, sRevealY = -1, sPillX = -1, sPillY = -1, sPillWidth = -1, sPillHeight = -1;

    private static final int REQ_NET_NOTIF = 201, APPWIDGET_HOST_ID = 1024, MAX_HOME_PAGES = 8;
    private static final String PREF_NET_SPEED = "net_speed_enabled", PREF_HOME_PAGES = "home_pages_v5", PREF_HOME_PAGES_V4 = "home_pages_v4", PREF_LAST_PAGE = "home_last_page", PREF_IN_APP_IDS = "in_app_hosted_widget_ids", PREF_USER_PAUSED_PREFIX = "widget_user_paused_";
    private static final String MOD_TOP_PILL = "top_pill", MOD_RAM = "ram_card", MOD_STORAGE = "storage_card", MOD_BATTERY = "battery_card", MOD_HW_PREFIX = "hw:";

    private SharedPreferences prefs;
    private AppWidgetManager appWidgetManager;
    private SafeAppWidgetHost appWidgetHost;
    private boolean isHostListening = false, isResizingWidget = false, isRebuilding = false, rebuildScheduled = false, isSwitchingTheme = false;
    private final android.util.SparseArray<AppWidgetHostView> hostViewCache = new android.util.SparseArray<>();
    private int pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private String pendingProviderCls = null;

    private int themeState = 1, currentThemeTextColor, secondaryTextColor, rootBgColor, cardBgColor, innerPillBgColor, chipBgColor, strokeColor, accentColor;
    private int currentPage = 0, pagerWidth = 0, pagerHeight = 0, lastBuiltPagerWidth = 0, lastBuiltPagerHeight = 0;
    private int sysBottomInset = 0, sysLeftInset = 0, sysRightInset = 0, dragEdgeDir = 0, pendingCanonicalPage = -1;
    private boolean isCustomizeMode = false;

    private TextClock tvTime;
    private ImageButton netSpeedToggleBtn;
    private ValueAnimator gradientAnimator;
    private FrameLayout mainRoot, bottomDockWrapper, dockWidgets, dockGames, dockHome, dockUtilities, dockTools;
    private LinearLayout homeStagingContainer, customizeBar, bottomDockCapsule, pagerTrack, pageDotsBar;
    private TextView btnDelPage;
    private HomePagerView homePager;
    private ImageView ivDockHome;
    private View headerLayoutView, ramCardView, storageCardView, batteryCardView;
    private RamGraphView ramGraphView;

    // Canonical saved pages (only modified by explicit user edits, never mutated by rotation)
    private final List<List<String>> homePages = new ArrayList<>();
    // Computed non-scrolling viewport pages for the current orientation (non-destructive overflow)
    private final List<List<String>> displayPages = new ArrayList<>();
    private final List<Integer> displayCanonicalMap = new ArrayList<>();
    private final List<Boolean> displayOverflowFlags = new ArrayList<>();
    private final Map<String, AppWidgetProviderInfo> installedWidgetInfoMap = new HashMap<>();
    private final List<AppWidgetEntry> appWidgetsCatalog = new ArrayList<>();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable edgeFlipRunnable = () -> {
        if (dragEdgeDir < 0 && currentPage > 0) scrollToPage(currentPage - 1, true);
        else if (dragEdgeDir > 0 && currentPage < displayPages.size() - 1) scrollToPage(currentPage + 1, true);
        dragEdgeDir = 0;
    };

    private final ActivityResultLauncher<Intent> bindWidgetLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), res -> {
                int id = res.getData() != null ? res.getData().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) : pendingWidgetId;
                String cls = pendingProviderCls; pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID; pendingProviderCls = null;
                if (res.getResultCode() == RESULT_OK && id != AppWidgetManager.INVALID_APPWIDGET_ID && cls != null) checkConfigureAndFinishAdd(id, cls);
                else if (id != AppWidgetManager.INVALID_APPWIDGET_ID) safeDeleteAppWidgetId(id);
            }
    );

    private final ActivityResultLauncher<Intent> configureWidgetLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), res -> {
                int id = res.getData() != null ? res.getData().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) : pendingWidgetId;
                String cls = pendingProviderCls; pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID; pendingProviderCls = null;
                if (res.getResultCode() == RESULT_OK && id != AppWidgetManager.INVALID_APPWIDGET_ID && cls != null) commitHostedWidgetToCurrentPage(id, cls);
                else if (id != AppWidgetManager.INVALID_APPWIDGET_ID) safeDeleteAppWidgetId(id);
            }
    );

    private final BroadcastReceiver alarmStateReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { if ("com.abhinav.ownapp.ALARM_UPDATED".equals(i.getAction())) refreshAlarmGradientState(); }
    };

    // ==================== CRASH-ISOLATED APPWIDGET HOST & HOST VIEW ====================
    // Prevents any crashing, malformed, or OOM RemoteViews from crashing MainActivity.
    private class SafeAppWidgetHost extends AppWidgetHost {
        SafeAppWidgetHost(Context context, int hostId) {
            super(context, hostId);
        }

        @Override
        protected AppWidgetHostView onCreateView(Context context, int appWidgetId, AppWidgetProviderInfo appWidget) {
            return new SafeAppWidgetHostView(context, appWidgetId, appWidget);
        }

        @Override
        protected void onProviderChanged(int appWidgetId, AppWidgetProviderInfo appWidget) {
            try { super.onProviderChanged(appWidgetId, appWidget); } catch (Throwable ignored) {}
        }

        @Override
        protected void onProvidersChanged() {
            try { super.onProvidersChanged(); } catch (Throwable ignored) {}
        }
    }

    private class SafeAppWidgetHostView extends AppWidgetHostView {
        private final int hostedWidgetId;
        private final String providerClsName;
        private boolean fallbackActive = false;

        SafeAppWidgetHostView(Context context, int appWidgetId, AppWidgetProviderInfo info) {
            super(context);
            this.hostedWidgetId = appWidgetId;
            this.providerClsName = (info != null && info.provider != null) ? info.provider.getClassName() : null;
        }

        @Override
        public void updateAppWidget(RemoteViews remoteViews) {
            try {
                fallbackActive = false;
                super.updateAppWidget(remoteViews);
            } catch (Throwable t) {
                showSafeFallbackAsync("Widget crashed");
            }
        }

        @Override
        public void updateAppWidgetSize(Bundle newOptions, int minWidth, int minHeight, int maxWidth, int maxHeight) {
            try { super.updateAppWidgetSize(newOptions, minWidth, minHeight, maxWidth, maxHeight); } catch (Throwable ignored) {}
        }

        @Override
        public void updateAppWidgetSize(Bundle newOptions, List<SizeF> sizes) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) super.updateAppWidgetSize(newOptions, sizes);
            } catch (Throwable ignored) {}
        }

        @Override
        protected View getErrorView() {
            return createWidgetFallbackCard("Widget unavailable", providerClsName, hostedWidgetId);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            try {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            } catch (Throwable t) {
                showSafeFallbackAsync("Widget layout error");
                setMeasuredDimension(resolveSize(dp(80), widthMeasureSpec), resolveSize(dp(80), heightMeasureSpec));
            }
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            try {
                super.onLayout(changed, left, top, right, bottom);
            } catch (Throwable t) {
                showSafeFallbackAsync("Widget layout error");
            }
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            if (fallbackActive && getChildCount() == 0) return;
            try {
                super.dispatchDraw(canvas);
            } catch (Throwable t) {
                showSafeFallbackAsync("Widget render error");
            }
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            try {
                return super.dispatchTouchEvent(ev);
            } catch (Throwable t) {
                return false;
            }
        }

        private void showSafeFallbackAsync(String reason) {
            if (fallbackActive) return;
            fallbackActive = true;
            post(() -> {
                if (isFinishing() || isDestroyed()) return;
                try {
                    removeAllViews();
                    addView(createWidgetFallbackCard(reason, providerClsName, hostedWidgetId), new FrameLayout.LayoutParams(-1, -1));
                } catch (Throwable ignored) {}
            });
        }
    }

    private View createWidgetFallbackCard(String reason, String providerCls, int widgetId) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(10), dp(10), dp(10), dp(10));
        box.setBackground(makeBg(cardBgColor, dp(20), dp(1), strokeColor));

        TextView title = new TextView(this);
        title.setText(reason);
        title.setTextSize(11f);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(currentThemeTextColor);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);

        TextView reload = new TextView(this);
        reload.setText("Tap to reload");
        reload.setTextSize(10f);
        reload.setTextColor(accentColor);
        reload.setGravity(Gravity.CENTER);
        reload.setPadding(0, dp(4), 0, 0);

        box.addView(title);
        box.addView(reload);
        box.setOnClickListener(v -> {
            if (!isCustomizeMode && providerCls != null && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                hostViewCache.remove(widgetId);
                scheduleRebuild();
                uiHandler.postDelayed(() -> triggerSingleWidgetUpdate(providerCls, widgetId), 120);
            }
        });
        return box;
    }

    private void safeDeleteAppWidgetId(int id) {
        if (appWidgetHost == null || id == AppWidgetManager.INVALID_APPWIDGET_ID) return;
        try { appWidgetHost.deleteAppWidgetId(id); } catch (Throwable ignored) {}
    }

    // ==================== PUBLIC WIDGET SERVICE HOOKS ====================
    public static boolean isOwnHomeInForeground() { return sOwnHomeInForeground; }

    public static boolean hasExternalLauncherWidget(Context ctx, Class<?> providerClass) {
        try {
            AppWidgetManager awm = AppWidgetManager.getInstance(ctx.getApplicationContext());
            int[] allIds = awm.getAppWidgetIds(new ComponentName(ctx.getApplicationContext(), providerClass));
            if (allIds == null || allIds.length == 0) return false;
            Set<Integer> inAppIds = getSavedInAppWidgetIds(ctx);
            for (int id : allIds) if (!inAppIds.contains(id)) return true;
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean shouldRunAsForegroundWidget(Context ctx, Class<?> providerClass) { return hasExternalLauncherWidget(ctx, providerClass); }

    public static boolean isWidgetUserPaused(Context ctx, Class<?> providerCls) {
        return ctx.getApplicationContext().getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE).getBoolean(PREF_USER_PAUSED_PREFIX + providerCls.getSimpleName(), false);
    }

    public static void setWidgetUserPaused(Context ctx, Class<?> providerCls, boolean paused) {
        ctx.getApplicationContext().getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE).edit().putBoolean(PREF_USER_PAUSED_PREFIX + providerCls.getSimpleName(), paused).apply();
    }

    public static void startWidgetServiceSmart(Context ctx, Class<?> serviceCls, Class<?> providerCls) {
        try {
            Intent i = new Intent(ctx.getApplicationContext(), serviceCls);
            if (shouldRunAsForegroundWidget(ctx, providerCls) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.getApplicationContext().startForegroundService(i);
            else { i.putExtra(EXTRA_IN_APP_START, true); ctx.getApplicationContext().startService(i); }
        } catch (Throwable ignored) {}
    }

    private static Set<Integer> getSavedInAppWidgetIds(Context ctx) {
        Set<Integer> out = new HashSet<>();
        try {
            SharedPreferences p = ctx.getApplicationContext().getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);
            JSONArray arr = new JSONArray(p.getString(PREF_IN_APP_IDS, "[]"));
            for (int i = 0; i < arr.length(); i++) out.add(arr.getInt(i));
        } catch (Throwable ignored) {}
        return out;
    }

    private void autoStartHostedWidgetServices() {
        if (!sOwnHomeInForeground || isFinishing() || isDestroyed()) return;
        Set<String> hostedProviders = new HashSet<>();
        for (List<String> pg : homePages) for (String id : pg) if (id.startsWith(MOD_HW_PREFIX)) {
            HostedWidgetToken t = HostedWidgetToken.parse(id); if (t != null) hostedProviders.add(t.providerCls);
        }
        Class<?>[][] pairs = {{SnakeWidget.class, SnakeService.class}, {WaterWidgetProvider.class, WaterSensorService.class}, {HourglassWidget.class, HourglassService.class}, {MazeWidgetProvider.class, MazeGameService.class}};
        for (Class<?>[] pair : pairs) {
            if (hostedProviders.contains(pair[0].getName()) && !isWidgetUserPaused(this, pair[0])) {
                Intent i = new Intent(getApplicationContext(), pair[1]); i.putExtra(EXTRA_IN_APP_START, true); i.putExtra(EXTRA_AUTO_START, true);
                try { startService(i); } catch (Throwable ignored) {}
            }
        }
    }

    private void stopInAppOnlyWidgetServices() {
        Class<?>[][] pairs = {{SnakeWidget.class, SnakeService.class}, {WaterWidgetProvider.class, WaterSensorService.class}, {HourglassWidget.class, HourglassService.class}, {MazeWidgetProvider.class, MazeGameService.class}};
        for (Class<?>[] pair : pairs) {
            if (!hasExternalLauncherWidget(this, pair[0])) {
                sSilentStopServices.add(pair[1].getName());
                try { stopService(new Intent(getApplicationContext(), pair[1])); } catch (Throwable ignored) {}
            }
        }
    }

    // ==================== LIFECYCLE ====================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        sThemeGen++; sIsThemeRecreating = false;
        prefs = getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);
        int tmp = prefs.getInt("app_theme_state", -1);
        if (tmp == -1) { tmp = prefs.getBoolean(SnakeWidget.PREF_IS_DARK, true) ? 1 : 0; prefs.edit().putInt("app_theme_state", tmp).apply(); }
        themeState = tmp;

        resolveThemePalette();
        int targetNight = (themeState == 0) ? AppCompatDelegate.MODE_NIGHT_NO : AppCompatDelegate.MODE_NIGHT_YES;
        if (AppCompatDelegate.getDefaultNightMode() != targetNight) AppCompatDelegate.setDefaultNightMode(targetNight);

        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);
        setContentView(R.layout.activity_main);

        appWidgetManager = AppWidgetManager.getInstance(getApplicationContext());
        appWidgetHost = new SafeAppWidgetHost(getApplicationContext(), APPWIDGET_HOST_ID);
        ensureHostListening(true);

        DeviceStatsHelper.setupDashboard(this, themeState != 0);
        loadAppWidgetsCatalog(); bindCoreViews(); setupMultiPageShell();
        applyThemeStyling(); enforceSystemBars();
        setupTopCapsuleInteractions(); setupBottomDock(); setupCustomizeBar();
        initMultiPageHome(); handleThemeCircularReveal();

        ViewCompat.setOnApplyWindowInsetsListener(bottomDockWrapper, (v, insets) -> {
            Insets sb = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (sb.bottom != sysBottomInset || sb.left != sysLeftInset || sb.right != sysRightInset) {
                sysBottomInset = sb.bottom; sysLeftInset = sb.left; sysRightInset = sb.right;
                updateBottomChromeMargins();
                scheduleRebuild();
            }
            return insets;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (isCustomizeMode) setCustomizeMode(false);
                else if (currentPage > 0) scrollToPage(0, true);
                else { setEnabled(false); getOnBackPressedDispatcher().onBackPressed(); }
            }
        });
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        pendingCanonicalPage = getCanonicalPageForDisplay(currentPage);
        applyResponsiveChromeSizing();
        updateBottomChromeMargins();
        scheduleRebuild();
    }

    private void ensureHostListening(boolean listen) {
        if (appWidgetHost == null || isHostListening == listen) return;
        try {
            if (listen) appWidgetHost.startListening(); else appWidgetHost.stopListening();
            isHostListening = listen;
        } catch (Throwable ignored) {}
    }

    @Override protected void onStart() { super.onStart(); ensureHostListening(true); }

    @Override protected void onStop() {
        super.onStop();
        ensureHostListening(false);
        if (!isChangingConfigurations() && !sIsThemeRecreating) stopInAppOnlyWidgetServices();
    }

    private void resolveThemePalette() {
        if (themeState == 0) {
            rootBgColor = Color.WHITE; cardBgColor = Color.parseColor("#F2F2F7"); innerPillBgColor = Color.WHITE; chipBgColor = Color.parseColor("#E4E4EC");
            currentThemeTextColor = Color.parseColor("#222222"); secondaryTextColor = Color.parseColor("#666666"); strokeColor = Color.parseColor("#DCDCDE"); accentColor = Color.parseColor("#5856D6");
        } else if (themeState == 1) {
            rootBgColor = Color.parseColor("#1C1C1E"); cardBgColor = Color.parseColor("#2C2C2E"); innerPillBgColor = Color.parseColor("#1C1C1E"); chipBgColor = Color.parseColor("#3E3E44");
            currentThemeTextColor = Color.WHITE; secondaryTextColor = Color.parseColor("#BBBBBB"); strokeColor = Color.parseColor("#424248"); accentColor = Color.parseColor("#7D7AFF");
        } else {
            rootBgColor = Color.BLACK; cardBgColor = Color.parseColor("#1C1C1E"); innerPillBgColor = Color.BLACK; chipBgColor = Color.parseColor("#2E2E34");
            currentThemeTextColor = Color.WHITE; secondaryTextColor = Color.parseColor("#BBBBBB"); strokeColor = Color.parseColor("#323238"); accentColor = Color.parseColor("#7D7AFF");
        }
    }

    private void enforceSystemBars() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(rootBgColor); w.setNavigationBarColor(rootBgColor);
        }
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView());
        if (c != null) { boolean light = (themeState == 0); c.setAppearanceLightStatusBars(light); c.setAppearanceLightNavigationBars(light); }
    }

    private void loadAppWidgetsCatalog() {
        installedWidgetInfoMap.clear(); appWidgetsCatalog.clear();
        try {
            List<AppWidgetProviderInfo> providers = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? appWidgetManager.getInstalledProvidersForPackage(getPackageName(), null) : appWidgetManager.getInstalledProviders();
            if (providers != null) for (AppWidgetProviderInfo info : providers)
                if (info.provider != null && getPackageName().equals(info.provider.getPackageName())) installedWidgetInfoMap.put(info.provider.getClassName(), info);
        } catch (Throwable ignored) {}

        appWidgetsCatalog.add(new AppWidgetEntry(DrawingWidgetProvider.class, "Drawing", Color.parseColor("#EC4899"), "D", R.drawable.drawing_preview, true));
        appWidgetsCatalog.add(new AppWidgetEntry(Photowidget.class, "Photo Display", Color.parseColor("#3B82F6"), "P", R.drawable.earth_map, true));
        appWidgetsCatalog.add(new AppWidgetEntry(MazeWidgetProvider.class, "Maze Game", Color.parseColor("#8B5CF6"), "M", R.drawable.maze_preview, false));
        appWidgetsCatalog.add(new AppWidgetEntry(SnakeWidget.class, "Retro Snake", Color.parseColor("#10B981"), "S", R.drawable.snake_preview, false));
        appWidgetsCatalog.add(new AppWidgetEntry(WaterWidgetProvider.class, "Water Glass", Color.parseColor("#0EA5E9"), "W", R.drawable.water_preview, false));
        appWidgetsCatalog.add(new AppWidgetEntry(GearWidgetProvider.class, "Fidget Gear", Color.parseColor("#6366F1"), "G", R.drawable.gear_preview, true));
        appWidgetsCatalog.add(new AppWidgetEntry(CoinWidget.class, "Coin Toss", Color.parseColor("#EAB308"), "C", R.drawable.coinflip_preview, false));
        appWidgetsCatalog.add(new AppWidgetEntry(HourglassWidget.class, "Hourglass", Color.parseColor("#F59E0B"), "H", R.drawable.hourglass_preview, false));
        appWidgetsCatalog.add(new AppWidgetEntry(FidgetSpinnerWidget.class, "Fidget Spinner", Color.parseColor("#14B8A6"), "F", R.drawable.ic_fidget_spinner, false));
    }

    private int[] computeDefaultHalfUnits(AppWidgetProviderInfo info) {
        int sx = 2, sy = 2;
        if (info != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0 && info.targetCellHeight > 0) { sx = info.targetCellWidth; sy = info.targetCellHeight; }
            else {
                float d = getResources().getDisplayMetrics().density, wDp = info.minWidth / d, hDp = info.minHeight / d;
                if (wDp > 0) sx = (int) Math.ceil((wDp + 30f) / 70f);
                if (hDp > 0) sy = (int) Math.ceil((hDp + 30f) / 70f);
            }
        }
        return new int[]{Math.max(2, Math.min(8, sx * 2)), Math.max(2, Math.min(8, sy * 2))};
    }

    private AppWidgetEntry findAppWidgetEntry(String cls) {
        for (AppWidgetEntry e : appWidgetsCatalog) if (e.providerClass.getName().equals(cls)) return e;
        return null;
    }

    private Drawable loadRealWidgetDrawable(AppWidgetEntry e) {
        if (e.previewResId != 0) try { Drawable d = ContextCompat.getDrawable(this, e.previewResId); if (d != null) return d; } catch (Throwable ignored) {}
        AppWidgetProviderInfo info = installedWidgetInfoMap.get(e.providerClass.getName());
        if (info != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try { Drawable d = info.loadPreviewImage(this, 0); return d != null ? d : info.loadIcon(this, 0); } catch (Throwable ignored) {}
        }
        return null;
    }

    private String getRealWidgetLabel(AppWidgetEntry e) { return e.fallbackLabel; }

    private void bindCoreViews() {
        mainRoot = findViewById(R.id.main_root); homeStagingContainer = findViewById(R.id.home_staging_container); customizeBar = findViewById(R.id.customize_bar);
        headerLayoutView = findViewById(R.id.header_layout); ramCardView = findViewById(R.id.ramCardBg); storageCardView = findViewById(R.id.storageCardBg);
        batteryCardView = findViewById(R.id.batteryCardBg); ramGraphView = findViewById(R.id.ramGraphView);
        tvTime = findViewById(R.id.tvTime); netSpeedToggleBtn = findViewById(R.id.btn_net_speed_toggle);
        bottomDockWrapper = findViewById(R.id.bottom_dock_wrapper); bottomDockCapsule = findViewById(R.id.bottom_dock_capsule);
        dockWidgets = findViewById(R.id.dock_widgets); dockGames = findViewById(R.id.dock_games); dockHome = findViewById(R.id.dock_home);
        dockUtilities = findViewById(R.id.dock_utilities); dockTools = findViewById(R.id.dock_tools); ivDockHome = findViewById(R.id.iv_dock_home);
    }

    private void setupMultiPageShell() {
        homePager = new HomePagerView(this); homePager.setHorizontalScrollBarEnabled(false); homePager.setOverScrollMode(View.OVER_SCROLL_NEVER);
        pagerTrack = new LinearLayout(this); pagerTrack.setOrientation(LinearLayout.HORIZONTAL);
        homePager.addView(pagerTrack, new FrameLayout.LayoutParams(-2, -1));
        mainRoot.addView(homePager, 0, new FrameLayout.LayoutParams(-1, -1));

        homePager.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int newW = r - l, newH = b - t;
            boolean sizeChanged = (newW > 0 && newW != pagerWidth) || (newH > 0 && newH != pagerHeight);
            if (sizeChanged) {
                if (newW > 0) pagerWidth = newW;
                if (newH > 0) pagerHeight = newH;
                for (int i = 0; i < pagerTrack.getChildCount(); i++) {
                    ViewGroup.LayoutParams lp = pagerTrack.getChildAt(i).getLayoutParams();
                    if (lp != null && lp.width != pagerWidth) { lp.width = pagerWidth; pagerTrack.getChildAt(i).setLayoutParams(lp); }
                }
                if (!isResizingWidget && ((lastBuiltPagerWidth > 0 && Math.abs(pagerWidth - lastBuiltPagerWidth) > dp(12))
                        || (lastBuiltPagerHeight > 0 && Math.abs(pagerHeight - lastBuiltPagerHeight) > dp(12))
                        || lastBuiltPagerHeight == 0)) {
                    scheduleRebuild();
                }
                homePager.post(() -> homePager.scrollTo(currentPage * pagerWidth, 0));
            }
        });

        homePager.setOnDragListener((v, ev) -> {
            int act = ev.getAction();
            if (act == DragEvent.ACTION_DRAG_STARTED) return true;
            if (act == DragEvent.ACTION_DRAG_LOCATION && displayPages.size() > 1) {
                int w = v.getWidth(), edge = dp(40);
                int dir = (ev.getX() < edge && currentPage > 0) ? -1 : ((ev.getX() > w - edge && currentPage < displayPages.size() - 1) ? 1 : 0);
                if (dir != dragEdgeDir) {
                    uiHandler.removeCallbacks(edgeFlipRunnable); dragEdgeDir = dir;
                    if (dir != 0) uiHandler.postDelayed(edgeFlipRunnable, 420);
                }
            } else if (act == DragEvent.ACTION_DRAG_EXITED || act == DragEvent.ACTION_DROP || act == DragEvent.ACTION_DRAG_ENDED) {
                uiHandler.removeCallbacks(edgeFlipRunnable); dragEdgeDir = 0;
            }
            return true;
        });

        pageDotsBar = new LinearLayout(this); pageDotsBar.setOrientation(LinearLayout.HORIZONTAL); pageDotsBar.setGravity(Gravity.CENTER);
        pageDotsBar.setPadding(dp(10), dp(4), dp(10), dp(4));
        FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(-2, -2); dLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        mainRoot.addView(pageDotsBar, mainRoot.indexOfChild(customizeBar), dLp);

        // "+ Page" chip inside customizeBar
        TextView btnAddPage = new TextView(this); btnAddPage.setId(View.generateViewId()); btnAddPage.setTag("btn_add_page"); btnAddPage.setText("+ Page");
        btnAddPage.setTypeface(null, Typeface.BOLD); btnAddPage.setBackground(makeBg(chipBgColor, dp(100), 0, 0)); btnAddPage.setTextColor(currentThemeTextColor);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-2, -2); pLp.setMarginStart(dp(6));
        btnAddPage.setOnClickListener(v -> addNewHomePage());
        customizeBar.addView(btnAddPage, 1, pLp);

        // "Del Page" chip inside customizeBar (replaces in-page header so Edit View == Finished View)
        btnDelPage = new TextView(this); btnDelPage.setId(View.generateViewId()); btnDelPage.setTag("btn_del_page"); btnDelPage.setText("Del Page");
        btnDelPage.setTypeface(null, Typeface.BOLD); btnDelPage.setBackground(makeBg(Color.parseColor("#FF3B30"), dp(100), 0, 0)); btnDelPage.setTextColor(Color.WHITE);
        btnDelPage.setVisibility(View.GONE);
        LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(-2, -2); delLp.setMarginStart(dp(6));
        btnDelPage.setOnClickListener(v -> deletePageIfAllowed(getCanonicalPageForDisplay(currentPage)));
        customizeBar.addView(btnDelPage, 2, delLp);

        applyResponsiveChromeSizing();
        updateBottomChromeMargins();
    }

    // Configures dock as horizontal bottom pill in Portrait and vertical right-side pill in Landscape
    private void applyResponsiveChromeSizing() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float dens = dm.density;
        float screenWDp = dm.widthPixels / dens;
        boolean land = isLandscape(), small = !land && screenWDp < 360f;

        if (bottomDockWrapper != null && bottomDockWrapper.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams wLp = (FrameLayout.LayoutParams) bottomDockWrapper.getLayoutParams();
            if (land) {
                wLp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                wLp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                wLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            } else {
                wLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                wLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                wLp.gravity = Gravity.BOTTOM;
            }
            bottomDockWrapper.setLayoutParams(wLp);
        }

        if (bottomDockCapsule != null) {
            bottomDockCapsule.setOrientation(land ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            bottomDockCapsule.setWeightSum(5f);
            if (land) bottomDockCapsule.setPadding(dp(5), dp(8), dp(5), dp(8));
            else bottomDockCapsule.setPadding(dp(8), dp(6), dp(8), dp(6));

            ViewGroup.LayoutParams dLp = bottomDockCapsule.getLayoutParams();
            if (dLp != null) {
                if (land) {
                    dLp.width = dp(56);
                    dLp.height = Math.min(dp(320), Math.round(dm.heightPixels * 0.84f));
                } else {
                    dLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                    dLp.height = dp(small ? 58 : 66);
                }
                if (dLp instanceof FrameLayout.LayoutParams) ((FrameLayout.LayoutParams) dLp).gravity = Gravity.CENTER;
                bottomDockCapsule.setLayoutParams(dLp);
            }

            FrameLayout[] dockBtns = {dockWidgets, dockGames, dockHome, dockUtilities, dockTools};
            for (FrameLayout btn : dockBtns) {
                if (btn == null) continue;
                LinearLayout.LayoutParams bLp = land
                        ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                        : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (land) bLp.setMargins(0, dp(3), 0, dp(3));
                else bLp.setMargins(dp(3), 0, dp(3), 0);
                btn.setLayoutParams(bLp);
            }

            int iconSz = dp(land ? 24 : (small ? 26 : 30));
            for (int id : new int[]{R.id.iv_dock_widgets, R.id.iv_dock_games, R.id.iv_dock_home, R.id.iv_dock_utilities, R.id.iv_dock_tools}) {
                View iv = findViewById(id);
                if (iv != null && iv.getLayoutParams() != null) {
                    iv.getLayoutParams().width = iconSz;
                    iv.getLayoutParams().height = iconSz;
                    iv.requestLayout();
                }
            }
        }

        if (customizeBar != null) {
            float chipSp = (land || small) ? 11.5f : 13f; int ph = dp(small ? 9 : 12), pv = dp((land || small) ? 5 : 7);
            for (int i = 0; i < customizeBar.getChildCount(); i++) {
                View ch = customizeBar.getChildAt(i);
                if (ch instanceof TextView) { ((TextView) ch).setTextSize(TypedValue.COMPLEX_UNIT_SP, chipSp); ch.setPadding(ph, pv, ph, pv); }
            }
        }

        if (!land && small) {
            int pillSz = dp(40);
            for (int id : new int[]{R.id.theme_toggle_pill, R.id.net_speed_pill}) {
                View p = findViewById(id); if (p != null && p.getLayoutParams() != null) { p.getLayoutParams().width = pillSz; p.getLayoutParams().height = pillSz; p.requestLayout(); }
            }
            if (tvTime != null) tvTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
            TextView tvDate = findViewById(R.id.tvDate); if (tvDate != null) tvDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            View ramStack = findViewById(R.id.ramTextStack); if (ramStack != null) ramStack.setMinimumWidth(dp(92));
        }
    }

    private void updateBottomChromeMargins() {
        boolean land = isLandscape();
        float wDp = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density;
        boolean small = !land && wDp < 360f;
        int landRightReserve = dp(76) + sysRightInset;

        if (land) {
            bottomDockWrapper.setPadding(0, dp(8), dp(10) + sysRightInset, dp(8));
        } else {
            int dockPadH = dp(small ? 10 : 16);
            bottomDockWrapper.setPadding(dockPadH, 0, dockPadH, dp(12) + sysBottomInset);
        }

        if (pageDotsBar != null && pageDotsBar.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) pageDotsBar.getLayoutParams();
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.bottomMargin = dp(land ? 6 : (small ? 76 : 84)) + sysBottomInset;
            lp.rightMargin = land ? landRightReserve : 0;
            pageDotsBar.setLayoutParams(lp);
        }

        if (customizeBar != null && customizeBar.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) customizeBar.getLayoutParams();
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.bottomMargin = dp(land ? 28 : (small ? 98 : 108)) + sysBottomInset;
            lp.rightMargin = land ? landRightReserve : 0;
            customizeBar.setLayoutParams(lp);
        }
    }

    private void updateCustomizeBarState() {
        if (btnDelPage == null) return;
        int canonicalIdx = getCanonicalPageForDisplay(currentPage);
        boolean canDel = isCustomizeMode && !isDisplayPageOverflow(currentPage) && homePages.size() > 1
                && canonicalIdx >= 0 && canonicalIdx < homePages.size() && !pageHasCoreModule(canonicalIdx);
        btnDelPage.setVisibility(canDel ? View.VISIBLE : View.GONE);
    }

    private boolean pageHasCoreModule(int pageIdx) {
        if (pageIdx < 0 || pageIdx >= homePages.size()) return false;
        for (String id : homePages.get(pageIdx)) if (isCoreModule(id)) return true;
        return false;
    }

    private GradientDrawable makeBg(int color, float radius, int strokeW, int strokeC) {
        GradientDrawable g = new GradientDrawable(); g.setColor(color);
        if (radius < 0) g.setShape(GradientDrawable.OVAL); else g.setCornerRadius(radius);
        if (strokeW > 0) g.setStroke(strokeW, strokeC);
        return g;
    }

    private void applyThemeStyling() {
        mainRoot.setBackgroundColor(rootBgColor);
        ColorStateList dashBg = ColorStateList.valueOf(cardBgColor);
        LinearLayout topCapsule = findViewById(R.id.top_capsule), timePill = findViewById(R.id.time_pill), datePill = findViewById(R.id.date_pill);
        FrameLayout themePill = findViewById(R.id.theme_toggle_pill), netPill = findViewById(R.id.net_speed_pill);
        TextClock tvDate = findViewById(R.id.tvDate); ImageButton themeBtn = findViewById(R.id.btn_app_theme_toggle);

        if (themeBtn != null) {
            themeBtn.setImageResource(themeState == 0 ? R.drawable.ic_sun : (themeState == 1 ? R.drawable.ic_moon : android.R.drawable.star_on));
            themeBtn.setColorFilter(themeState == 0 ? Color.BLACK : Color.WHITE, PorterDuff.Mode.SRC_IN);
        }
        if (topCapsule != null) { topCapsule.setBackground(makeBg(cardBgColor, 90f, 0, 0)); topCapsule.setElevation(0f); topCapsule.setClipToOutline(true); }
        if (themePill != null) { themePill.setBackground(makeBg(innerPillBgColor, -1f, 0, 0)); themePill.setElevation(0f); themePill.setClipToOutline(true); }
        if (timePill != null) { timePill.setBackground(makeBg(innerPillBgColor, 200f, 0, 0)); timePill.setElevation(0f); timePill.setClipToOutline(true); }
        if (datePill != null) { datePill.setBackground(makeBg(innerPillBgColor, 200f, 0, 0)); datePill.setElevation(0f); datePill.setClipToOutline(true); }
        if (netPill != null) { netPill.setBackground(makeBg(innerPillBgColor, -1f, 0, 0)); netPill.setElevation(0f); netPill.setClipToOutline(true); }

        if (tvTime != null) tvTime.setTextColor(currentThemeTextColor);
        if (tvDate != null) tvDate.setTextColor(secondaryTextColor);
        if (ramCardView != null) ramCardView.setBackgroundTintList(dashBg);
        if (storageCardView != null) storageCardView.setBackgroundTintList(dashBg);
        if (batteryCardView != null) batteryCardView.setBackgroundTintList(dashBg);

        for (int id : new int[]{R.id.tvRamTitle, R.id.tvRamUsed, R.id.tvStorageTitle, R.id.tvBatteryTitle}) { TextView tv = findViewById(id); if (tv != null) tv.setTextColor(currentThemeTextColor); }
        for (int id : new int[]{R.id.tvRamTotal, R.id.tvRamFree}) { TextView tv = findViewById(id); if (tv != null) tv.setTextColor(secondaryTextColor); }
        if (ramGraphView != null) ramGraphView.setThemeState(themeState);

        bottomDockCapsule.setBackground(makeBg(cardBgColor, dp(26), dp(1), strokeColor)); bottomDockCapsule.setElevation(dp(6)); bottomDockCapsule.setClipToOutline(true);
        customizeBar.setBackground(makeBg(themeState == 0 ? Color.WHITE : cardBgColor, dp(100), dp(1), strokeColor));

        TextView bAdd = findViewById(R.id.btn_add_home_widget), bReset = findViewById(R.id.btn_reset_home_layout), bDone = findViewById(R.id.btn_done_home_edit);
        bAdd.setBackground(makeBg(accentColor, dp(100), 0, 0)); bAdd.setTextColor(Color.WHITE);
        bReset.setBackground(makeBg(chipBgColor, dp(100), 0, 0)); bReset.setTextColor(currentThemeTextColor);
        bDone.setBackground(makeBg(Color.parseColor("#2ECC71"), dp(100), 0, 0)); bDone.setTextColor(Color.WHITE);
        View bAddPg = customizeBar.findViewWithTag("btn_add_page");
        if (bAddPg instanceof TextView) { bAddPg.setBackground(makeBg(chipBgColor, dp(100), 0, 0)); ((TextView) bAddPg).setTextColor(currentThemeTextColor); }
        if (btnDelPage != null) { btnDelPage.setBackground(makeBg(Color.parseColor("#FF3B30"), dp(100), 0, 0)); btnDelPage.setTextColor(Color.WHITE); }
    }

    // ==================== CLEAN SINGLE-FIRE RECREATE THEME SWITCH ====================
    private void triggerThemeSwitch(FrameLayout themePill, ImageButton themeBtn) {
        if (isSwitchingTheme) return;
        isSwitchingTheme = true; sIsThemeRecreating = true; themeBtn.setEnabled(false);

        ViewGroup content = findViewById(android.R.id.content);
        int[] pLoc = new int[2], cLoc = new int[2];
        themePill.getLocationOnScreen(pLoc); content.getLocationOnScreen(cLoc);
        sPillX = pLoc[0] - cLoc[0]; sPillY = pLoc[1] - cLoc[1];
        sPillWidth = themePill.getWidth(); sPillHeight = themePill.getHeight();
        sRevealX = sPillX + sPillWidth / 2; sRevealY = sPillY + sPillHeight / 2;

        sThemeSnapshot = null;
        try {
            if (content.getWidth() > 0 && content.getHeight() > 0) {
                Bitmap bmp = Bitmap.createBitmap(content.getWidth(), content.getHeight(), Bitmap.Config.ARGB_8888);
                content.draw(new Canvas(bmp)); sThemeSnapshot = bmp;
            }
        } catch (Throwable ignored) { sThemeSnapshot = null; }

        int next = (prefs.getInt("app_theme_state", 1) + 1) % 3;
        prefs.edit().putInt("app_theme_state", next).putBoolean(SnakeWidget.PREF_IS_DARK, next != 0).putInt(PREF_LAST_PAGE, currentPage).apply();

        final int genBefore = sThemeGen;
        int curNight = AppCompatDelegate.getDefaultNightMode();
        int targetNight = (next == 0) ? AppCompatDelegate.MODE_NIGHT_NO : AppCompatDelegate.MODE_NIGHT_YES;
        if (curNight != targetNight) {
            AppCompatDelegate.setDefaultNightMode(targetNight);
            uiHandler.postDelayed(() -> { if (!isFinishing() && !isDestroyed() && sThemeGen == genBefore) recreate(); }, 100);
        } else {
            recreate();
        }
        overridePendingTransition(0, 0);
    }

    private void handleThemeCircularReveal() {
        final Bitmap snap = sThemeSnapshot; sThemeSnapshot = null;
        if (snap == null || snap.isRecycled()) return;

        ViewGroup content = findViewById(android.R.id.content);
        FrameLayout themePill = findViewById(R.id.theme_toggle_pill);
        ImageButton themeBtn = findViewById(R.id.btn_app_theme_toggle);
        if (themePill == null || themeBtn == null) { snap.recycle(); return; }

        ImageView oldUi = new ImageView(this); oldUi.setImageBitmap(snap); oldUi.setScaleType(ImageView.ScaleType.FIT_XY);
        oldUi.setClickable(false); oldUi.setFocusable(false); oldUi.setEnabled(false);
        content.addView(oldUi, 0, new ViewGroup.LayoutParams(-1, -1));

        int prev = (themeState + 2) % 3;
        FrameLayout clonePill = new FrameLayout(this); clonePill.setClickable(false); clonePill.setFocusable(false); clonePill.setEnabled(false);
        GradientDrawable cGd = makeBg(prev == 0 ? Color.WHITE : (prev == 1 ? Color.parseColor("#1C1C1E") : Color.BLACK), -1f, 0, 0);
        clonePill.setBackground(cGd);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) { clonePill.setElevation(dp(24)); mainRoot.setElevation(dp(2)); }

        ImageView cIcon = new ImageView(this); cIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cIcon.setPadding(themeBtn.getPaddingLeft(), themeBtn.getPaddingTop(), themeBtn.getPaddingRight(), themeBtn.getPaddingBottom());
        cIcon.setImageResource(prev == 0 ? R.drawable.ic_sun : (prev == 1 ? R.drawable.ic_moon : android.R.drawable.star_on));
        cIcon.setColorFilter(prev == 0 ? Color.BLACK : Color.WHITE, PorterDuff.Mode.SRC_IN);
        clonePill.addView(cIcon, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(sPillWidth, sPillHeight); cp.leftMargin = sPillX; cp.topMargin = sPillY;
        content.addView(clonePill, cp); mainRoot.setVisibility(View.INVISIBLE); themePill.setVisibility(View.INVISIBLE);

        final boolean[] cleaned = {false};
        Runnable clean = () -> {
            if (cleaned[0]) return;
            cleaned[0] = true;
            try { content.removeView(oldUi); content.removeView(clonePill); if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) mainRoot.setElevation(0f); } catch (Exception ignored) {}
            mainRoot.setVisibility(View.VISIBLE); themePill.setVisibility(View.VISIBLE); themeBtn.setEnabled(true);
            if (!snap.isRecycled()) snap.recycle();
            uiHandler.postDelayed(this::updateAllWidgets, 100);
        };
        uiHandler.postDelayed(clean, 520);

        mainRoot.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                mainRoot.getViewTreeObserver().removeOnPreDrawListener(this); mainRoot.setVisibility(View.VISIBLE);
                int w = Math.max(1, mainRoot.getWidth()), h = Math.max(1, mainRoot.getHeight());
                float r = (float) Math.hypot(Math.max(sRevealX, w - sRevealX), Math.max(sRevealY, h - sRevealY));
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && mainRoot.isAttachedToWindow()) {
                    try {
                        Animator anim = ViewAnimationUtils.createCircularReveal(mainRoot, sRevealX, sRevealY, 0f, r);
                        anim.setDuration(400); anim.setInterpolator(new DecelerateInterpolator(1.2f));
                        anim.addListener(new AnimatorListenerAdapter() { @Override public void onAnimationEnd(Animator a) { uiHandler.removeCallbacks(clean); clean.run(); } });
                        anim.start();
                        clonePill.animate().rotation(180f).scaleX(0f).scaleY(0f).setDuration(190).withEndAction(() -> {
                            cIcon.setImageResource(themeState == 0 ? R.drawable.ic_sun : (themeState == 1 ? R.drawable.ic_moon : android.R.drawable.star_on));
                            cIcon.setColorFilter(themeState == 0 ? Color.BLACK : Color.WHITE, PorterDuff.Mode.SRC_IN);
                            cGd.setColor(themeState == 0 ? Color.WHITE : (themeState == 1 ? Color.parseColor("#1C1C1E") : Color.BLACK));
                            clonePill.setBackground(cGd); clonePill.setRotation(-180f);
                            clonePill.animate().rotation(0f).scaleX(1f).scaleY(1f).setDuration(190).start();
                        }).start();
                    } catch (Exception ex) { uiHandler.removeCallbacks(clean); clean.run(); }
                } else { uiHandler.removeCallbacks(clean); clean.run(); }
                return true;
            }
        });
    }

    private void setupTopCapsuleInteractions() {
        ImageButton themeBtn = findViewById(R.id.btn_app_theme_toggle); FrameLayout themePill = findViewById(R.id.theme_toggle_pill), netPill = findViewById(R.id.net_speed_pill);
        LinearLayout timePill = findViewById(R.id.time_pill), datePill = findViewById(R.id.date_pill);

        if (themeBtn != null && themePill != null) {
            View.OnClickListener toggle = v -> triggerThemeSwitch(themePill, themeBtn);
            themeBtn.setOnClickListener(toggle); themePill.setOnClickListener(toggle);
        }

        boolean isNetOn = prefs.getBoolean(PREF_NET_SPEED, false);
        styleNetIcon(themeState, isNetOn); if (isNetOn) startNetworkSpeedService();
        View.OnClickListener netClick = v -> showNetMonitorDialog(themeState, prefs);
        if (netSpeedToggleBtn != null) netSpeedToggleBtn.setOnClickListener(netClick);
        if (netPill != null) netPill.setOnClickListener(netClick);
        if (timePill != null) { timePill.setClickable(true); timePill.setFocusable(true); timePill.setOnClickListener(v -> showAlarmsListDialog(themeState)); }
        if (datePill != null) { datePill.setClickable(true); datePill.setFocusable(true); datePill.setOnClickListener(v -> showCalendarDialog()); }
    }

    private void showCalendarDialog() {
        Dialog d = new Dialog(this); d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); int pad = dp(16); l.setPadding(pad, pad, pad, pad);
        l.setBackground(makeBg(themeState == 0 ? Color.parseColor("#E6FFFFFF") : (themeState == 1 ? Color.parseColor("#E62C2C2E") : Color.parseColor("#E61C1C1E")), dp(32), 0, 0));
        TextView t = new TextView(this); t.setText("Calendar"); t.setTextSize(18f); t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER); t.setTextColor(currentThemeTextColor); t.setPadding(0, 0, 0, pad);
        l.addView(t); l.addView(new CalendarView(this)); d.setContentView(l);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout((int) (Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels) * 0.9f), -2);
            d.getWindow().setWindowAnimations(android.R.style.Animation_Dialog);
        }
        d.show();
    }

    // ==================== DOCK (LONG-PRESS HOME FOR EDIT MODE) ====================
    private void setupBottomDock() {
        updateDockVisuals();
        dockWidgets.setOnClickListener(v -> openDockGallery(dockWidgets, WidgetGalleryActivity.class));
        dockGames.setOnClickListener(v -> openDockGallery(dockGames, GamesGalleryActivity.class));
        dockUtilities.setOnClickListener(v -> openDockGallery(dockUtilities, UtilitiesGalleryActivity.class));
        dockTools.setOnClickListener(v -> openDockGallery(dockTools, ToolsGalleryActivity.class));
        dockHome.setOnClickListener(v -> {
            if (isCustomizeMode) setCustomizeMode(false);
            else if (currentPage != 0) scrollToPage(0, true);
        });
        dockHome.setOnLongClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); setCustomizeMode(!isCustomizeMode); return true; });
    }

    private void openDockGallery(View btn, Class<?> target) { if (isCustomizeMode) setCustomizeMode(false); launchGallery(btn, target); }

    private void updateDockVisuals() {
        dockHome.setBackground(isCustomizeMode ? makeBg(accentColor, dp(18), 0, 0) : makeBg(innerPillBgColor, dp(18), dp(1), strokeColor));
        if (ivDockHome != null) ivDockHome.setColorFilter(isCustomizeMode ? Color.WHITE : (themeState == 0 ? Color.parseColor("#222222") : Color.WHITE), PorterDuff.Mode.SRC_IN);
    }

    // ==================== NON-SCROLLING MULTI-PAGE ADAPTIVE HOME ====================
    private boolean isCoreModule(String id) { return MOD_TOP_PILL.equals(id) || MOD_RAM.equals(id) || MOD_STORAGE.equals(id) || MOD_BATTERY.equals(id); }

    private void setupCustomizeBar() {
        findViewById(R.id.btn_add_home_widget).setOnClickListener(v -> showAddWidgetDialog());
        findViewById(R.id.btn_reset_home_layout).setOnClickListener(v -> { resetHomePagesToDefault(); Toast.makeText(this, "Home layout reset", Toast.LENGTH_SHORT).show(); });
        findViewById(R.id.btn_done_home_edit).setOnClickListener(v -> setCustomizeMode(false));
    }

    private void initMultiPageHome() {
        loadHomePages();
        pendingCanonicalPage = Math.max(0, Math.min(prefs.getInt(PREF_LAST_PAGE, 0), homePages.size() - 1));
        rebuildAllPages();
        View oldScroll = findViewById(R.id.home_scroll_view); if (oldScroll != null) oldScroll.setVisibility(View.GONE);
        if (homeStagingContainer != null) homeStagingContainer.setVisibility(View.GONE);
        homePager.post(() -> { scrollToPage(currentPage, false); homePager.postDelayed(this::updateAllHostedWidgets, 140); });
    }

    private void loadHomePages() {
        homePages.clear();
        String saved = prefs.getString(PREF_HOME_PAGES, null); boolean migratingV4 = false;
        if (saved == null) { saved = prefs.getString(PREF_HOME_PAGES_V4, null); migratingV4 = (saved != null); }

        if (saved != null && !saved.isEmpty()) try {
            JSONArray pagesArr = new JSONArray(saved);
            for (int p = 0; p < pagesArr.length(); p++) {
                JSONArray modArr = pagesArr.getJSONArray(p); List<String> page = new ArrayList<>();
                for (int i = 0; i < modArr.length(); i++) {
                    String id = modArr.getString(i);
                    if (isCoreModule(id)) page.add(id);
                    else if (id.startsWith(MOD_HW_PREFIX)) {
                        HostedWidgetToken tok = HostedWidgetToken.parse(id);
                        if (tok != null) {
                            AppWidgetProviderInfo info = null;
                            try { info = appWidgetManager.getAppWidgetInfo(tok.appWidgetId); } catch (Throwable ignored) {}
                            if (info != null) {
                                if (migratingV4) page.add(new HostedWidgetToken(tok.appWidgetId, tok.providerCls, Math.max(2, Math.min(8, tok.wUnits * 2)), Math.max(2, Math.min(8, tok.hUnits * 2))).encode());
                                else page.add(id);
                            } else safeDeleteAppWidgetId(tok.appWidgetId);
                        }
                    }
                }
                homePages.add(page);
            }
        } catch (Throwable ignored) {}

        if (homePages.isEmpty()) homePages.add(new ArrayList<>());
        ensureCoreModulesPresent();
        saveHomePages();
    }

    private void ensureCoreModulesPresent() {
        Set<String> present = new HashSet<>(); for (List<String> pg : homePages) present.addAll(pg);
        List<String> p0 = homePages.get(0);
        if (!present.contains(MOD_TOP_PILL)) p0.add(0, MOD_TOP_PILL);
        if (!present.contains(MOD_RAM)) p0.add(MOD_RAM);
        if (!present.contains(MOD_STORAGE)) p0.add(MOD_STORAGE);
        if (!present.contains(MOD_BATTERY)) p0.add(MOD_BATTERY);
    }

    private void saveHomePages() {
        JSONArray pagesArr = new JSONArray(), inAppIds = new JSONArray();
        for (List<String> pg : homePages) {
            JSONArray arr = new JSONArray();
            for (String id : pg) {
                arr.put(id);
                if (id.startsWith(MOD_HW_PREFIX)) { HostedWidgetToken t = HostedWidgetToken.parse(id); if (t != null) inAppIds.put(t.appWidgetId); }
            }
            pagesArr.put(arr);
        }
        prefs.edit().putString(PREF_HOME_PAGES, pagesArr.toString()).putString(PREF_IN_APP_IDS, inAppIds.toString())
                .putInt(PREF_LAST_PAGE, getCanonicalPageForDisplay(currentPage)).apply();
    }

    private int[] findModuleLocation(String modId) {
        for (int p = 0; p < homePages.size(); p++) { int idx = homePages.get(p).indexOf(modId); if (idx != -1) return new int[]{p, idx}; }
        return null;
    }

    private int getCanonicalPageForDisplay(int displayIdx) {
        if (displayIdx >= 0 && displayIdx < displayCanonicalMap.size()) return displayCanonicalMap.get(displayIdx);
        return Math.max(0, Math.min(displayIdx, homePages.size() - 1));
    }

    private boolean isDisplayPageOverflow(int displayIdx) {
        return displayIdx >= 0 && displayIdx < displayOverflowFlags.size() && displayOverflowFlags.get(displayIdx);
    }

    private int getFirstDisplayPageForCanonical(int canonicalIdx) {
        for (int i = 0; i < displayCanonicalMap.size(); i++) {
            if (displayCanonicalMap.get(i) == canonicalIdx) return i;
        }
        return Math.max(0, Math.min(canonicalIdx, displayPages.size() - 1));
    }

    private int findWidgetDisplayPage(int appWidgetId) {
        for (int p = 0; p < displayPages.size(); p++) {
            for (String id : displayPages.get(p)) {
                HostedWidgetToken t = HostedWidgetToken.parse(id);
                if (t != null && t.appWidgetId == appWidgetId) return p;
            }
        }
        return -1;
    }

    private void resetHomePagesToDefault() {
        for (List<String> pg : homePages) for (String id : pg) if (id.startsWith(MOD_HW_PREFIX)) {
            HostedWidgetToken t = HostedWidgetToken.parse(id);
            if (t != null) { hostViewCache.remove(t.appWidgetId); safeDeleteAppWidgetId(t.appWidgetId); }
        }
        homePages.clear();
        homePages.add(new ArrayList<>(Arrays.asList(MOD_TOP_PILL, MOD_RAM, MOD_STORAGE, MOD_BATTERY)));
        currentPage = 0; pendingCanonicalPage = 0;
        saveHomePages(); stopInAppOnlyWidgetServices(); scheduleRebuild(); homePager.post(() -> scrollToPage(0, false));
    }

    private void addNewHomePage() {
        if (homePages.size() >= MAX_HOME_PAGES) { Toast.makeText(this, "Maximum " + MAX_HOME_PAGES + " pages reached", Toast.LENGTH_SHORT).show(); return; }
        homePages.add(new ArrayList<>());
        pendingCanonicalPage = homePages.size() - 1;
        saveHomePages(); rebuildAllPages();
        homePager.post(() -> scrollToPage(currentPage, true));
    }

    private void deletePageIfAllowed(int canonicalPageIdx) {
        if (homePages.size() <= 1 || canonicalPageIdx < 0 || canonicalPageIdx >= homePages.size()) return;
        if (pageHasCoreModule(canonicalPageIdx)) { Toast.makeText(this, "Drag core cards off this page before deleting it", Toast.LENGTH_SHORT).show(); return; }
        for (String id : homePages.get(canonicalPageIdx)) if (id.startsWith(MOD_HW_PREFIX)) {
            HostedWidgetToken t = HostedWidgetToken.parse(id);
            if (t != null) { hostViewCache.remove(t.appWidgetId); safeDeleteAppWidgetId(t.appWidgetId); }
        }
        homePages.remove(canonicalPageIdx);
        pendingCanonicalPage = Math.max(0, Math.min(canonicalPageIdx, homePages.size() - 1));
        saveHomePages(); stopInAppOnlyWidgetServices(); rebuildAllPages();
        homePager.post(() -> scrollToPage(currentPage, true));
    }

    private void setCustomizeMode(boolean enabled) {
        if (isCustomizeMode == enabled) return;
        isCustomizeMode = enabled; isResizingWidget = false;
        customizeBar.setVisibility(enabled ? View.VISIBLE : View.GONE);
        updateDockVisuals(); updateCustomizeBarState(); scheduleRebuild();
    }

    private void scheduleRebuild() {
        if (rebuildScheduled || homePager == null) return;
        rebuildScheduled = true;
        homePager.post(() -> { rebuildScheduled = false; if (!isFinishing() && !isDestroyed()) rebuildAllPages(); });
    }

    private void detachFromParent(View v) { if (v != null && v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v); }

    // ==================== PAGE METRICS & NON-SCROLLING OVERFLOW ENGINE ====================
    private static class PageMetrics {
        int pageW, pageH, padLeft, padTop, padRight, padBottom, contentW, usableH, gap, ramH, maxWUnits, maxHUnits;
        int topPillH, storageH, batteryH;
        float unitW, unitH;
        boolean land;
    }

    private PageMetrics computePageMetrics() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        PageMetrics m = new PageMetrics();
        m.land = isLandscape();
        m.pageW = pagerWidth > 0 ? pagerWidth : dm.widthPixels;
        m.pageH = pagerHeight > 0 ? pagerHeight : Math.max(dp(300), dm.heightPixels - dp(48) - sysBottomInset);
        float screenWDp = m.pageW / dm.density;
        boolean small = !m.land && screenWDp < 360f;

        if (m.land) {
            m.padLeft = dp(16) + sysLeftInset;
            m.padRight = dp(76) + sysRightInset; // Reserves space for vertical right-side dock
            m.padTop = dp(8);
            m.padBottom = dp(26) + sysBottomInset; // Just page dots bar at bottom
        } else {
            int padH = dp(small ? 12 : 16);
            m.padLeft = padH;
            m.padRight = padH;
            m.padTop = dp(10);
            m.padBottom = dp(small ? 90 : 100) + sysBottomInset; // Bottom dock + page dots
        }

        m.contentW = Math.max(dp(200), m.pageW - m.padLeft - m.padRight);
        m.usableH = Math.max(dp(180), m.pageH - m.padTop - m.padBottom);
        m.gap = dp(small ? 8 : 10);

        // Measure actual core module intrinsic heights so overflow math is exact
        m.topPillH = measureCoreHeight(headerLayoutView, m.contentW, dp(m.land ? 50 : 74));

        if (m.land) {
            int availForDash = Math.max(dp(120), m.usableH - m.topPillH - m.gap - dp(4));
            m.ramH = clamp(dp(122), Math.round(availForDash * 0.88f), dp(176));
        } else {
            m.ramH = clamp(dp(150), Math.round(m.pageH * 0.22f), dp(192));
        }

        int cardBaseW = resolveFlexBaseWidth(m.land ? 0.27f : 0.5f, dp(m.land ? 142 : 138), m.land ? dp(340) : 0, 0, m.contentW, m.gap);
        m.storageH = measureCoreHeight(storageCardView, cardBaseW, dp(116));
        m.batteryH = measureCoreHeight(batteryCardView, cardBaseW, dp(116));

        // Square widget grid units capped to usable page height so widgets never overflow vertically
        if (m.land) {
            float sq = Math.max(dp(28), Math.min(dp(44), (m.usableH + m.gap) / 6.0f));
            m.unitW = sq; m.unitH = sq;
            m.maxWUnits = Math.max(6, (int) Math.floor((m.contentW + m.gap) / sq));
            m.maxHUnits = Math.max(2, Math.min(10, (int) Math.floor((m.usableH + m.gap) / sq)));
        } else {
            m.maxWUnits = 8;
            m.unitW = (m.contentW + m.gap) / (float) m.maxWUnits;
            m.unitH = m.unitW;
            m.maxHUnits = Math.max(2, Math.min(12, (int) Math.floor((m.usableH + m.gap) / m.unitH)));
        }
        return m;
    }

    private int measureCoreHeight(View v, int targetW, int fallbackPx) {
        if (v == null) return fallbackPx;
        try {
            v.measure(View.MeasureSpec.makeMeasureSpec(Math.max(1, targetW), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int h = v.getMeasuredHeight();
            return h > dp(20) ? h : fallbackPx;
        } catch (Throwable ignored) {
            return fallbackPx;
        }
    }

    private int resolveFlexBaseWidth(float basis, int minW, int maxW, int explicitW, int availW, int hGap) {
        if (explicitW > 0) return Math.min(availW, explicitW);
        if (basis >= 0.98f) return availW;
        int w = Math.round((availW + hGap) * basis) - hGap;
        if (minW > 0 && w < minW) {
            if (availW < minW * 2 + hGap) return availW;
            w = minW;
        }
        if (maxW > 0) w = Math.min(maxW, w);
        return Math.max(1, Math.min(availW, w));
    }

    // Mirrors FlexWrapLayout row wrapping to calculate the exact total pixel height of a page
    private int estimatePageHeightPx(List<String> mods, PageMetrics m) {
        if (mods == null || mods.isEmpty()) return 0;
        int curY = 0, rowUsedW = 0, rowH = 0, visibleInRow = 0;

        for (String id : mods) {
            int itemW, itemH;
            if (MOD_TOP_PILL.equals(id)) {
                itemW = m.contentW;
                itemH = m.topPillH;
            } else if (MOD_RAM.equals(id)) {
                itemW = resolveFlexBaseWidth(m.land ? 0.46f : 1f, dp(m.land ? 220 : 248), 0, 0, m.contentW, m.gap);
                itemH = m.ramH;
            } else if (MOD_STORAGE.equals(id)) {
                itemW = resolveFlexBaseWidth(m.land ? 0.27f : 0.5f, dp(m.land ? 142 : 138), m.land ? dp(340) : 0, 0, m.contentW, m.gap);
                itemH = m.storageH;
            } else if (MOD_BATTERY.equals(id)) {
                itemW = resolveFlexBaseWidth(m.land ? 0.27f : 0.5f, dp(m.land ? 142 : 138), m.land ? dp(340) : 0, 0, m.contentW, m.gap);
                itemH = m.batteryH;
            } else if (id.startsWith(MOD_HW_PREFIX)) {
                HostedWidgetToken tok = HostedWidgetToken.parse(id);
                if (tok == null) continue;
                int wu = Math.max(2, Math.min(m.maxWUnits, tok.wUnits));
                int hu = Math.max(2, Math.min(m.maxHUnits, tok.hUnits));
                itemW = Math.min(m.contentW, Math.max(dp(64), Math.round(wu * m.unitW) - m.gap));
                itemH = Math.max(dp(64), Math.round(hu * m.unitH) - m.gap);
            } else {
                continue;
            }

            int need = itemW + (visibleInRow > 0 ? m.gap : 0);
            if (visibleInRow > 0 && rowUsedW + need > m.contentW + 2) {
                curY += rowH + m.gap;
                rowUsedW = itemW;
                rowH = itemH;
                visibleInRow = 1;
            } else {
                rowUsedW += need;
                rowH = Math.max(rowH, itemH);
                visibleInRow++;
            }
        }
        return curY + rowH;
    }

    // Builds temporary non-scrolling viewport pages without mutating canonical homePages.
    // Rotating to landscape spills overflowing items onto extra display pages, and rotating
    // back to portrait restores every widget to its exact original saved page and position.
    private void computeDisplayPages(PageMetrics m) {
        displayPages.clear();
        displayCanonicalMap.clear();
        displayOverflowFlags.clear();

        boolean enforceFit = (pagerHeight > 0 && m.usableH > dp(180));

        for (int p = 0; p < homePages.size(); p++) {
            List<String> canonical = homePages.get(p);
            if (canonical.isEmpty() || !enforceFit) {
                displayPages.add(new ArrayList<>(canonical));
                displayCanonicalMap.add(p);
                displayOverflowFlags.add(false);
                continue;
            }

            List<String> chunk = new ArrayList<>();
            boolean isOverflowChunk = false;
            for (int i = 0; i < canonical.size(); i++) {
                String modId = canonical.get(i);
                if (chunk.isEmpty()) {
                    chunk.add(modId);
                } else {
                    List<String> trial = new ArrayList<>(chunk);
                    trial.add(modId);
                    if (estimatePageHeightPx(trial, m) <= m.usableH + dp(2)) {
                        chunk.add(modId);
                    } else {
                        displayPages.add(chunk);
                        displayCanonicalMap.add(p);
                        displayOverflowFlags.add(isOverflowChunk);
                        chunk = new ArrayList<>();
                        chunk.add(modId);
                        isOverflowChunk = true;
                    }
                }
            }
            if (!chunk.isEmpty()) {
                displayPages.add(chunk);
                displayCanonicalMap.add(p);
                displayOverflowFlags.add(isOverflowChunk);
            }
        }

        if (displayPages.isEmpty()) {
            displayPages.add(new ArrayList<>());
            displayCanonicalMap.add(0);
            displayOverflowFlags.add(false);
        }
    }

    private void rebuildAllPages() {
        if (isRebuilding || pagerTrack == null) return;
        isRebuilding = true;
        try {
            detachFromParent(headerLayoutView); detachFromParent(ramCardView); detachFromParent(storageCardView); detachFromParent(batteryCardView);
            for (int k = 0; k < hostViewCache.size(); k++) detachFromParent(hostViewCache.valueAt(k));
            pagerTrack.removeAllViews();

            PageMetrics m = computePageMetrics();
            lastBuiltPagerWidth = m.pageW;
            lastBuiltPagerHeight = m.pageH;

            // Compute non-scrolling display pages without modifying saved canonical homePages
            computeDisplayPages(m);
            if (pendingCanonicalPage >= 0) {
                currentPage = getFirstDisplayPageForCanonical(pendingCanonicalPage);
                pendingCanonicalPage = -1;
            }
            if (currentPage >= displayPages.size()) currentPage = Math.max(0, displayPages.size() - 1);

            for (int p = 0; p < displayPages.size(); p++) {
                final int displayPageIdx = p;

                // Non-scrolling fixed-height page container
                FrameLayout pageViewport = new FrameLayout(this);
                pageViewport.setClipChildren(false);
                pageViewport.setClipToPadding(false);
                pageViewport.setPadding(m.padLeft, m.padTop, m.padRight, m.padBottom);

                LinearLayout pageCol = new LinearLayout(this);
                pageCol.setOrientation(LinearLayout.VERTICAL);
                pageCol.setClipChildren(false);
                pageCol.setClipToPadding(false);
                List<String> mods = displayPages.get(p);

                if (isCustomizeMode) {
                    pageCol.setOnDragListener((v, ev) -> {
                        if (ev.getAction() == DragEvent.ACTION_DRAG_STARTED) return true;
                        if (ev.getAction() == DragEvent.ACTION_DROP && ev.getLocalState() instanceof String) {
                            String dragged = (String) ev.getLocalState();
                            int[] src = findModuleLocation(dragged);
                            int targetCanonical = getCanonicalPageForDisplay(displayPageIdx);
                            if (src != null && targetCanonical >= 0 && targetCanonical < homePages.size() && src[0] != targetCanonical) {
                                homePages.get(src[0]).remove(src[1]);
                                homePages.get(targetCanonical).add(dragged);
                                saveHomePages(); scheduleRebuild();
                            }
                            return true;
                        }
                        return true;
                    });
                }

                if (mods.isEmpty()) {
                    LinearLayout emptyBox = new LinearLayout(this); emptyBox.setOrientation(LinearLayout.VERTICAL); emptyBox.setGravity(Gravity.CENTER);
                    emptyBox.setPadding(dp(20), dp(36), dp(20), dp(36)); emptyBox.setBackground(makeBg(cardBgColor, dp(24), dp(1), strokeColor));
                    TextView et = new TextView(this); et.setText("Page " + (p + 1) + " is empty"); et.setTextSize(15f); et.setTypeface(null, Typeface.BOLD); et.setTextColor(currentThemeTextColor);
                    TextView es = new TextView(this); es.setText("Tap + Widget or drag a card to the screen edge to move it here"); es.setTextSize(12f); es.setTextColor(secondaryTextColor); es.setGravity(Gravity.CENTER); es.setPadding(0, dp(6), 0, dp(14));
                    emptyBox.addView(et); emptyBox.addView(es);
                    if (isCustomizeMode) {
                        TextView addHere = new TextView(this); addHere.setText("+ Add Widget"); addHere.setTextColor(Color.WHITE); addHere.setTextSize(13f); addHere.setTypeface(null, Typeface.BOLD);
                        addHere.setPadding(dp(18), dp(9), dp(18), dp(9)); addHere.setBackground(makeBg(accentColor, dp(100), 0, 0));
                        addHere.setOnClickListener(v -> showAddWidgetDialog()); emptyBox.addView(addHere);
                    }
                    LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(-1, -2); eLp.topMargin = dp(16); pageCol.addView(emptyBox, eLp);
                } else {
                    FlexWrapLayout flex = new FlexWrapLayout(this, m.gap, m.gap);
                    flex.setClipChildren(false); flex.setClipToPadding(false);

                    // EXACT same FlexParams in both Edit Mode and Finished Mode so geometry never shifts
                    for (int i = 0; i < mods.size(); i++) {
                        String id = mods.get(i);
                        if (MOD_TOP_PILL.equals(id)) {
                            View v = buildCoreModuleWrapper(id, -2);
                            flex.addView(v, new FlexWrapLayout.FlexParams(1f, 0, 0, -2, 0f, false));
                        } else if (MOD_RAM.equals(id)) {
                            View v = buildCoreModuleWrapper(id, m.ramH);
                            float basis = m.land ? 0.46f : 1f;
                            flex.addView(v, new FlexWrapLayout.FlexParams(basis, dp(m.land ? 220 : 248), 0, m.ramH, m.land ? 1.2f : 0f, false));
                        } else if (MOD_STORAGE.equals(id) || MOD_BATTERY.equals(id)) {
                            View v = buildCoreModuleWrapper(id, -2);
                            float basis = m.land ? 0.27f : 0.5f;
                            int minW = dp(m.land ? 142 : 138);
                            flex.addView(v, new FlexWrapLayout.FlexParams(basis, minW, m.land ? dp(340) : 0, -2, 1f, true));
                        } else if (id.startsWith(MOD_HW_PREFIX)) {
                            HostedWidgetToken tok = HostedWidgetToken.parse(id);
                            if (tok == null) continue;
                            int wu = Math.max(2, Math.min(m.maxWUnits, tok.wUnits));
                            int hu = Math.max(2, Math.min(m.maxHUnits, tok.hUnits));
                            int wPx = Math.max(dp(64), Math.round(wu * m.unitW) - m.gap);
                            int hPx = Math.max(dp(64), Math.round(hu * m.unitH) - m.gap);
                            View v = buildHostedWidgetWrapper(id, tok, wPx, hPx, m);
                            FlexWrapLayout.FlexParams fp = new FlexWrapLayout.FlexParams(0f, dp(64), 0, hPx, 0f, false);
                            fp.explicitWidthPx = wPx;
                            flex.addView(v, fp);
                        }
                    }
                    pageCol.addView(flex, new LinearLayout.LayoutParams(-1, -2));
                }

                pageViewport.addView(pageCol, new FrameLayout.LayoutParams(-1, -1));
                pagerTrack.addView(pageViewport, new LinearLayout.LayoutParams(m.pageW, -1));
            }
            rebuildPageDots();
            updateCustomizeBarState();
            homePager.post(() -> homePager.scrollTo(currentPage * m.pageW, 0));
            if (ramCardView != null) { ramCardView.setVisibility(View.VISIBLE); ramCardView.setAlpha(1f); }
            if (ramGraphView != null) { ramGraphView.setVisibility(View.VISIBLE); ramGraphView.invalidate(); }
        } finally {
            isRebuilding = false;
        }
    }

    // ==================== TRUE CSS-STYLE FLEX WRAP LAYOUT (FLEX-GROW + ROW EQUALIZATION) ====================
    private static class FlexWrapLayout extends ViewGroup {
        private final int hGap, vGap;
        FlexWrapLayout(Context c, int hGap, int vGap) { super(c); this.hGap = hGap; this.vGap = vGap; }

        static class FlexParams extends ViewGroup.LayoutParams {
            float basisFraction, flexGrow; int minWidthPx, maxWidthPx, explicitWidthPx = 0; boolean equalizeRowHeight;
            FlexParams(float basis, int minW, int maxW, int h, float grow, boolean eq) {
                super(-2, h); basisFraction = basis; minWidthPx = minW; maxWidthPx = maxW; flexGrow = grow; equalizeRowHeight = eq;
            }
        }

        @Override protected LayoutParams generateDefaultLayoutParams() { return new FlexParams(1f, 0, 0, -2, 0f, false); }
        @Override protected boolean checkLayoutParams(LayoutParams p) { return p instanceof FlexParams; }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int availW = Math.max(1, MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight());
            int n = getChildCount(), curY = 0, i = 0;
            int[] baseW = new int[n];
            for (int k = 0; k < n; k++) {
                View ch = getChildAt(k);
                baseW[k] = (ch.getVisibility() == GONE) ? 0 : resolveBaseWidth((FlexParams) ch.getLayoutParams(), availW);
            }

            while (i < n) {
                while (i < n && getChildAt(i).getVisibility() == GONE) i++;
                if (i >= n) break;

                int rowStart = i, rowUsedW = 0, visibleInRow = 0;
                float totalGrow = 0f;
                while (i < n) {
                    View ch = getChildAt(i);
                    if (ch.getVisibility() == GONE) { i++; continue; }
                    int need = baseW[i] + (visibleInRow > 0 ? hGap : 0);
                    if (visibleInRow > 0 && rowUsedW + need > availW + 2) break;
                    rowUsedW += need; visibleInRow++;
                    totalGrow += ((FlexParams) ch.getLayoutParams()).flexGrow;
                    i++;
                }
                int rowEnd = i;
                int extraW = Math.max(0, availW - rowUsedW);

                int rowH = 0;
                for (int k = rowStart; k < rowEnd; k++) {
                    View ch = getChildAt(k); if (ch.getVisibility() == GONE) continue;
                    FlexParams lp = (FlexParams) ch.getLayoutParams();
                    int cw = baseW[k];
                    if (extraW > 1 && totalGrow > 0f && lp.flexGrow > 0f) {
                        cw += Math.round(extraW * (lp.flexGrow / totalGrow));
                        if (lp.maxWidthPx > 0) cw = Math.min(lp.maxWidthPx, cw);
                    }
                    cw = Math.max(1, Math.min(availW, cw));
                    int hSpec = lp.height > 0 ? MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY) : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
                    ch.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), hSpec);
                    rowH = Math.max(rowH, ch.getMeasuredHeight());
                }

                if (visibleInRow > 1 && rowH > 0) {
                    for (int k = rowStart; k < rowEnd; k++) {
                        View ch = getChildAt(k); if (ch.getVisibility() == GONE) continue;
                        FlexParams lp = (FlexParams) ch.getLayoutParams();
                        if (lp.equalizeRowHeight && lp.height <= 0 && ch.getMeasuredHeight() != rowH) {
                            ch.measure(MeasureSpec.makeMeasureSpec(ch.getMeasuredWidth(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(rowH, MeasureSpec.EXACTLY));
                        }
                    }
                }
                curY += rowH + (i < n ? vGap : 0);
            }
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Math.max(getPaddingTop() + getPaddingBottom() + curY, getSuggestedMinimumHeight()));
        }

        private int resolveBaseWidth(FlexParams lp, int availW) {
            if (lp.explicitWidthPx > 0) return Math.min(availW, lp.explicitWidthPx);
            if (lp.basisFraction >= 0.98f) return availW;
            int w = Math.round((availW + hGap) * lp.basisFraction) - hGap;
            if (lp.minWidthPx > 0 && w < lp.minWidthPx) {
                if (availW < lp.minWidthPx * 2 + hGap) return availW;
                w = lp.minWidthPx;
            }
            if (lp.maxWidthPx > 0) w = Math.min(lp.maxWidthPx, w);
            return Math.max(1, Math.min(availW, w));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int availW = Math.max(1, (r - l) - getPaddingLeft() - getPaddingRight());
            int curX = 0, curY = getPaddingTop(), rowH = 0, padL = getPaddingLeft();
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i); if (ch.getVisibility() == GONE) continue;
                int cw = ch.getMeasuredWidth(), chH = ch.getMeasuredHeight();
                if (curX > 0 && curX + cw > availW + 4) { curY += rowH + vGap; curX = 0; rowH = 0; }
                ch.layout(padL + curX, curY, padL + curX + cw, curY + chH);
                curX += cw + hGap; rowH = Math.max(rowH, chH);
            }
        }
    }

    // ==================== OVERLAY-ONLY EDIT WRAPPERS (PIXEL-IDENTICAL TO FINISHED VIEW) ====================
    private View buildHostedWidgetWrapper(String modId, HostedWidgetToken tok, int wPx, int hPx, PageMetrics m) {
        View liveWidget = buildLiveHostedWidgetBox(tok, wPx, hPx);
        if (!isCustomizeMode) return liveWidget;

        // Zero-padding FrameLayout overlay keeps exact same wPx x hPx bounds as Finished Mode
        FrameLayout box = new FrameLayout(this);
        box.setClipChildren(false);
        box.setClipToPadding(false);

        FrameLayout shield = new FrameLayout(this) {
            @Override public boolean onInterceptTouchEvent(MotionEvent ev) { return isCustomizeMode; }
        };
        shield.addView(liveWidget, new FrameLayout.LayoutParams(-1, -1));
        box.addView(shield, new FrameLayout.LayoutParams(-1, -1));

        // Dashed outline drawn cleanly on top without shifting widget geometry
        GradientDrawable outline = new GradientDrawable();
        outline.setCornerRadius(dp(20));
        outline.setColor(Color.TRANSPARENT);
        outline.setStroke(dp(1), accentColor, dp(6), dp(4));
        View borderOverlay = new View(this);
        borderOverlay.setBackground(outline);
        borderOverlay.setClickable(false);
        borderOverlay.setFocusable(false);
        box.addView(borderOverlay, new FrameLayout.LayoutParams(-1, -1));

        // Floating drag grip badge (top-start)
        TextView dragBadge = makeOverlayDragBadge();
        FrameLayout.LayoutParams dgLp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        dgLp.setMargins(dp(5), dp(5), 0, 0);
        box.addView(dragBadge, dgLp);

        // Floating delete chip (top-end)
        TextView delBtn = createEditChip("✕", Color.parseColor("#FF3B30"), Color.WHITE, v -> removeModule(modId));
        FrameLayout.LayoutParams delLp = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP | Gravity.END);
        delLp.setMargins(0, dp(5), dp(5), 0);
        delBtn.setPadding(0, 0, 0, 0);
        box.addView(delBtn, delLp);

        // Live resize dimension badge (shown only during active resize)
        TextView sizeBadge = new TextView(this);
        sizeBadge.setText(formatCells(tok.wUnits) + " × " + formatCells(tok.hUnits));
        sizeBadge.setTextSize(10f); sizeBadge.setTypeface(null, Typeface.BOLD); sizeBadge.setTextColor(Color.WHITE);
        sizeBadge.setPadding(dp(8), dp(3), dp(8), dp(3)); sizeBadge.setBackground(makeBg(Color.argb(210, 20, 20, 28), dp(100), dp(1), accentColor));
        sizeBadge.setVisibility(View.GONE);
        box.addView(sizeBadge, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        // Resize handles overlaid on right edge, bottom edge, and bottom-right corner
        View rightHandle = makeHandlePill(accentColor);
        FrameLayout rightTouch = new FrameLayout(this); rightTouch.addView(rightHandle, new FrameLayout.LayoutParams(dp(6), dp(28), Gravity.END | Gravity.CENTER_VERTICAL));
        box.addView(rightTouch, new FrameLayout.LayoutParams(dp(26), dp(48), Gravity.END | Gravity.CENTER_VERTICAL));

        View bottomHandle = makeHandlePill(accentColor);
        FrameLayout bottomTouch = new FrameLayout(this); bottomTouch.addView(bottomHandle, new FrameLayout.LayoutParams(dp(28), dp(6), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        box.addView(bottomTouch, new FrameLayout.LayoutParams(dp(48), dp(26), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        TextView cornerHandle = new TextView(this); cornerHandle.setText("⤢"); cornerHandle.setTextSize(12f); cornerHandle.setTextColor(Color.WHITE);
        cornerHandle.setTypeface(null, Typeface.BOLD); cornerHandle.setGravity(Gravity.CENTER);
        cornerHandle.setBackground(makeBg(accentColor, -1f, dp(1), Color.WHITE));
        box.addView(cornerHandle, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM | Gravity.END));

        attachResizeTouch(rightTouch, box, sizeBadge, tok, 1, m);
        attachResizeTouch(bottomTouch, box, sizeBadge, tok, 2, m);
        attachResizeTouch(cornerHandle, box, sizeBadge, tok, 3, m);
        attachEditDrag(box, shield, borderOverlay, modId, outline);
        return box;
    }

    private View buildCoreModuleWrapper(String modId, int contentHeightPx) {
        View content = resolveCoreContentView(modId);
        if (content == null) return new View(this);
        if (!isCustomizeMode) return content;

        // Zero-padding FrameLayout overlay preserves EXACT position, width & height of Finished Mode
        FrameLayout box = new FrameLayout(this);
        box.setClipChildren(false);
        box.setClipToPadding(false);

        int childH = MOD_TOP_PILL.equals(modId) ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT;
        box.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, childH));

        GradientDrawable outline = new GradientDrawable();
        outline.setCornerRadius(dp(24));
        outline.setColor(Color.TRANSPARENT);
        outline.setStroke(dp(1), accentColor, dp(6), dp(4));
        View borderOverlay = new View(this);
        borderOverlay.setBackground(outline);
        borderOverlay.setClickable(false);
        borderOverlay.setFocusable(false);
        box.addView(borderOverlay, new FrameLayout.LayoutParams(-1, -1));

        // Transparent touch shield intercepts taps during Edit Mode and routes long-press to drag
        View touchShield = new View(this);
        touchShield.setClickable(true);
        touchShield.setLongClickable(true);
        box.addView(touchShield, new FrameLayout.LayoutParams(-1, -1));

        // Subtle floating drag grip pill placed in open area without covering card content
        TextView dragBadge = makeOverlayDragBadge();
        FrameLayout.LayoutParams dgLp = new FrameLayout.LayoutParams(-2, -2,
                MOD_TOP_PILL.equals(modId) ? (Gravity.CENTER_VERTICAL | Gravity.START) : (Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        if (MOD_TOP_PILL.equals(modId)) dgLp.setMargins(dp(8), 0, 0, 0);
        else dgLp.setMargins(0, dp(4), 0, 0);
        box.addView(dragBadge, dgLp);

        attachEditDrag(box, touchShield, borderOverlay, modId, outline);
        return box;
    }

    private TextView makeOverlayDragBadge() {
        TextView b = new TextView(this);
        b.setText("≡");
        b.setTextSize(12f);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(7), dp(1), dp(7), dp(1));
        b.setBackground(makeBg(Color.argb(185, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)), dp(100), 0, 0));
        b.setClickable(false);
        b.setFocusable(false);
        return b;
    }

    private View makeHandlePill(int col) { View v = new View(this); v.setBackground(makeBg(col, dp(100), dp(1), Color.WHITE)); return v; }

    private void attachResizeTouch(View handle, View box, TextView badge, HostedWidgetToken tok, int mode, PageMetrics m) {
        final float unitW = m.unitW, unitH = m.unitH;
        final int maxWU = m.maxWUnits, maxHU = m.maxHUnits, gap = m.gap;
        handle.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY; int startW, startH, curWU, curHU; boolean active = false;
            @Override public boolean onTouch(View v, MotionEvent ev) {
                ViewParent vp = v.getParent();
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        active = true; isResizingWidget = true;
                        if (vp != null) vp.requestDisallowInterceptTouchEvent(true);
                        downX = ev.getRawX(); downY = ev.getRawY();
                        startW = Math.max(dp(64), box.getWidth()); startH = Math.max(dp(64), box.getHeight());
                        curWU = tok.wUnits; curHU = tok.hUnits;
                        badge.setVisibility(View.VISIBLE); v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!active) return false;
                        float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
                        int newWU = tok.wUnits, newHU = tok.hUnits;
                        if (mode == 1) newWU = Math.max(2, Math.min(maxWU, Math.round((startW + gap + dx) / unitW)));
                        else if (mode == 2) newHU = Math.max(2, Math.min(maxHU, Math.round((startH + gap + dy) / unitH)));
                        else {
                            float ratio = Math.max(0.2f, (float) tok.hUnits / Math.max(1f, (float) tok.wUnits));
                            float scale = Math.max(0.25f, 1f + ((dx / startW) + (dy / startH)) * 0.5f);
                            newWU = Math.max(2, Math.min(maxWU, Math.round(tok.wUnits * scale)));
                            newHU = Math.max(2, Math.min(maxHU, Math.round(newWU * ratio)));
                            if (newHU == maxHU) newWU = Math.max(2, Math.min(maxWU, Math.round(newHU / ratio)));
                        }
                        curWU = newWU; curHU = newHU;
                        int liveW = Math.max(dp(64), Math.round(curWU * unitW) - gap);
                        int liveH = Math.max(dp(64), Math.round(curHU * unitH) - gap);
                        if (box.getLayoutParams() instanceof FlexWrapLayout.FlexParams) {
                            FlexWrapLayout.FlexParams fp = (FlexWrapLayout.FlexParams) box.getLayoutParams();
                            fp.explicitWidthPx = liveW;
                            fp.height = liveH;
                            box.requestLayout();
                        }
                        badge.setText((mode == 3 ? "⤢ " : "") + formatCells(curWU) + " × " + formatCells(curHU));
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (!active) return false;
                        active = false; isResizingWidget = false;
                        if (vp != null) vp.requestDisallowInterceptTouchEvent(false);
                        badge.setVisibility(View.GONE);
                        final int finalWU = curWU, finalHU = curHU;
                        homePager.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            int foundPage = -1, foundIdx = -1;
                            for (int p = 0; p < homePages.size() && foundPage == -1; p++) {
                                List<String> pg = homePages.get(p);
                                for (int k = 0; k < pg.size(); k++) {
                                    HostedWidgetToken t = HostedWidgetToken.parse(pg.get(k));
                                    if (t != null && t.appWidgetId == tok.appWidgetId) { foundPage = p; foundIdx = k; break; }
                                }
                            }
                            if (foundPage != -1 && (finalWU != tok.wUnits || finalHU != tok.hUnits)) {
                                homePages.get(foundPage).set(foundIdx, new HostedWidgetToken(tok.appWidgetId, tok.providerCls, finalWU, finalHU).encode());
                                saveHomePages(); rebuildAllPages();
                                int newDisplayPg = findWidgetDisplayPage(tok.appWidgetId);
                                if (newDisplayPg >= 0 && newDisplayPg != currentPage) {
                                    scrollToPage(newDisplayPg, true);
                                    Toast.makeText(MainActivity.this, "Moved to Page " + (newDisplayPg + 1) + " to fit", Toast.LENGTH_SHORT).show();
                                }
                                homePager.postDelayed(() -> triggerSingleWidgetUpdate(tok.providerCls, tok.appWidgetId), 140);
                            } else rebuildAllPages();
                        });
                        return true;
                }
                return false;
            }
        });
    }

    private String formatCells(int halfUnits) { return (halfUnits % 2 == 0) ? String.valueOf(halfUnits / 2) : String.format(Locale.US, "%.1f", halfUnits / 2f); }

    private View buildLiveHostedWidgetBox(HostedWidgetToken tok, int wPx, int hPx) {
        if (tok == null) return new View(this);
        AppWidgetProviderInfo info = null;
        try { info = appWidgetManager.getAppWidgetInfo(tok.appWidgetId); } catch (Throwable ignored) {}
        if (info == null) info = installedWidgetInfoMap.get(tok.providerCls);
        if (info == null) return createWidgetFallbackCard("Widget unavailable", tok.providerCls, tok.appWidgetId);

        boolean newlyCreated = false;
        AppWidgetHostView hv = hostViewCache.get(tok.appWidgetId);
        if (hv == null) {
            try {
                hv = appWidgetHost.createView(getApplicationContext(), tok.appWidgetId, info);
                if (hv != null) {
                    hv.setAppWidget(tok.appWidgetId, info);
                    hv.setPadding(0, 0, 0, 0);
                    hostViewCache.put(tok.appWidgetId, hv);
                    newlyCreated = true;
                }
            } catch (Throwable t) {
                hv = null;
            }
        }
        if (hv == null) return createWidgetFallbackCard("Widget failed to load", tok.providerCls, tok.appWidgetId);

        detachFromParent(hv);

        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setBackgroundColor(Color.TRANSPARENT); wrapper.setClipChildren(false); wrapper.setClipToPadding(false);
        wrapper.addView(hv, new FrameLayout.LayoutParams(-1, -1));

        float dens = getResources().getDisplayMetrics().density;
        final int wDp = Math.max(40, Math.round(wPx / dens)), hDp = Math.max(40, Math.round(hPx / dens));
        final AppWidgetHostView finalHv = hv; final boolean triggerUpd = newlyCreated;
        wrapper.post(() -> { applyWidgetSizeOptions(finalHv, wDp, hDp); if (triggerUpd) triggerSingleWidgetUpdate(tok.providerCls, tok.appWidgetId); });
        return wrapper;
    }

    private void applyWidgetSizeOptions(AppWidgetHostView hv, int wDp, int hDp) {
        if (hv == null) return;
        Bundle opts = new Bundle();
        opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, wDp); opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, wDp);
        opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, hDp); opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, hDp);
        opts.putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) { ArrayList<SizeF> s = new ArrayList<>(); s.add(new SizeF(wDp, hDp)); hv.updateAppWidgetSize(opts, s); }
            else hv.updateAppWidgetSize(opts, wDp, hDp, wDp, hDp);
        } catch (Throwable ignored) {}
    }

    private void attachEditDrag(View box, View touchTarget, View borderOverlay, String modId, GradientDrawable outline) {
        View.OnLongClickListener startDrag = v -> {
            if (isResizingWidget) return false;
            box.setAlpha(0.45f);
            ClipData data = ClipData.newPlainText("module_id", modId); View.DragShadowBuilder sh = new View.DragShadowBuilder(box);
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) box.startDragAndDrop(data, sh, modId, 0); else box.startDrag(data, sh, modId, 0);
            } catch (Throwable t) {
                box.setAlpha(1f);
                return false;
            }
            return true;
        };
        touchTarget.setOnLongClickListener(startDrag);
        box.setOnLongClickListener(startDrag);
        box.setOnDragListener((v, ev) -> {
            switch (ev.getAction()) {
                case DragEvent.ACTION_DRAG_STARTED: return true;
                case DragEvent.ACTION_DRAG_ENTERED:
                    borderOverlay.setBackground(makeBg(Color.argb(36, 46, 204, 113), dp(22), dp(2), Color.parseColor("#2ECC71")));
                    return true;
                case DragEvent.ACTION_DRAG_EXITED:
                    borderOverlay.setBackground(outline);
                    return true;
                case DragEvent.ACTION_DROP:
                    borderOverlay.setBackground(outline);
                    if (ev.getLocalState() instanceof String) {
                        String dragged = (String) ev.getLocalState();
                        int[] src = findModuleLocation(dragged), dst = findModuleLocation(modId);
                        if (src != null && dst != null && !(src[0] == dst[0] && src[1] == dst[1])) {
                            homePages.get(src[0]).remove(src[1]);
                            List<String> dstPg = homePages.get(dst[0]);
                            dstPg.add(Math.min(dst[1], dstPg.size()), dragged);
                            saveHomePages(); scheduleRebuild();
                        }
                    }
                    return true;
                case DragEvent.ACTION_DRAG_ENDED:
                    v.setAlpha(1f);
                    borderOverlay.setBackground(outline);
                    return true;
                default: return true;
            }
        });
    }

    private View resolveCoreContentView(String modId) {
        if (MOD_TOP_PILL.equals(modId)) { detachFromParent(headerLayoutView); return headerLayoutView; }
        if (MOD_RAM.equals(modId)) { detachFromParent(ramCardView); return ramCardView; }
        if (MOD_STORAGE.equals(modId)) { detachFromParent(storageCardView); return storageCardView; }
        if (MOD_BATTERY.equals(modId)) { detachFromParent(batteryCardView); return batteryCardView; }
        return null;
    }

    private void rebuildPageDots() {
        pageDotsBar.removeAllViews();
        if (displayPages.size() <= 1) { pageDotsBar.setVisibility(View.GONE); return; }
        pageDotsBar.setVisibility(View.VISIBLE);
        pageDotsBar.setBackground(makeBg(Color.argb(themeState == 0 ? 180 : 140, Color.red(cardBgColor), Color.green(cardBgColor), Color.blue(cardBgColor)), dp(100), 0, 0));
        for (int i = 0; i < displayPages.size(); i++) {
            final int idx = i; boolean sel = (i == currentPage);
            View dot = new View(this); dot.setBackground(makeBg(sel ? accentColor : secondaryTextColor, dp(100), 0, 0)); dot.setAlpha(sel ? 1f : 0.45f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sel ? dp(18) : dp(7), dp(7)); lp.setMargins(dp(4), 0, dp(4), 0);
            dot.setOnClickListener(v -> scrollToPage(idx, true)); pageDotsBar.addView(dot, lp);
        }
    }

    private void scrollToPage(int pageIdx, boolean smooth) {
        if (displayPages.isEmpty()) return;
        currentPage = Math.max(0, Math.min(pageIdx, displayPages.size() - 1));
        prefs.edit().putInt(PREF_LAST_PAGE, getCanonicalPageForDisplay(currentPage)).apply();
        int pW = pagerWidth > 0 ? pagerWidth : getResources().getDisplayMetrics().widthPixels;
        if (smooth) homePager.smoothScrollTo(currentPage * pW, 0); else homePager.scrollTo(currentPage * pW, 0);
        rebuildPageDots();
        updateCustomizeBarState();
    }

    private TextView createEditChip(String txt, int bg, int fg, View.OnClickListener l) {
        TextView c = new TextView(this); c.setText(txt); c.setTextSize(10.5f); c.setTypeface(null, Typeface.BOLD); c.setTextColor(fg);
        c.setGravity(Gravity.CENTER); c.setMinWidth(dp(24)); c.setMinHeight(dp(22)); c.setPadding(dp(7), dp(2), dp(7), dp(2)); c.setBackground(makeBg(bg, dp(100), 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.setMarginStart(dp(4));
        c.setLayoutParams(lp); c.setOnClickListener(l); return c;
    }

    private void removeModule(String modId) {
        if (modId == null || isCoreModule(modId)) return;
        int[] loc = findModuleLocation(modId);
        if (loc == null) return;
        String id = homePages.get(loc[0]).remove(loc[1]);
        if (id.startsWith(MOD_HW_PREFIX)) {
            HostedWidgetToken t = HostedWidgetToken.parse(id);
            if (t != null) { hostViewCache.remove(t.appWidgetId); safeDeleteAppWidgetId(t.appWidgetId); }
        }
        saveHomePages(); stopInAppOnlyWidgetServices(); scheduleRebuild();
    }

    private void triggerSingleWidgetUpdate(String providerCls, int appWidgetId) {
        try {
            Class<?> c = Class.forName(providerCls);
            Intent i = new Intent(getApplicationContext(), c); i.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
            i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[]{appWidgetId});
            sendBroadcast(i);
        } catch (Throwable ignored) {}
    }

    private void updateAllHostedWidgets() {
        for (List<String> pg : homePages) for (String id : pg) if (id.startsWith(MOD_HW_PREFIX)) {
            HostedWidgetToken t = HostedWidgetToken.parse(id);
            if (t != null) triggerSingleWidgetUpdate(t.providerCls, t.appWidgetId);
        }
    }

    private void beginAddLiveWidget(AppWidgetEntry entry) {
        AppWidgetProviderInfo info = installedWidgetInfoMap.get(entry.providerClass.getName());
        if (info == null) { Toast.makeText(this, "Widget provider unavailable", Toast.LENGTH_SHORT).show(); return; }
        int id;
        try { id = appWidgetHost.allocateAppWidgetId(); }
        catch (Throwable t) { Toast.makeText(this, "Unable to allocate widget", Toast.LENGTH_SHORT).show(); return; }

        boolean bound = false;
        try { bound = appWidgetManager.bindAppWidgetIdIfAllowed(id, info.provider); } catch (Throwable ignored) {}
        if (bound) checkConfigureAndFinishAdd(id, entry.providerClass.getName());
        else {
            pendingWidgetId = id; pendingProviderCls = entry.providerClass.getName();
            Intent bind = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
            bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile());
            try { bindWidgetLauncher.launch(bind); }
            catch (Throwable ex) { safeDeleteAppWidgetId(id); Toast.makeText(this, "Cannot bind widget on this device", Toast.LENGTH_SHORT).show(); }
        }
    }

    private void checkConfigureAndFinishAdd(int widgetId, String providerCls) {
        AppWidgetProviderInfo info = null;
        try { info = appWidgetManager.getAppWidgetInfo(widgetId); } catch (Throwable ignored) {}
        if (info != null && info.configure != null) {
            pendingWidgetId = widgetId; pendingProviderCls = providerCls;
            Intent cfg = new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
            cfg.setComponent(info.configure); cfg.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
            try { configureWidgetLauncher.launch(cfg); return; } catch (Throwable ignored) {}
        }
        commitHostedWidgetToCurrentPage(widgetId, providerCls);
    }

    // Places widget on current page if space permits; otherwise automatically moves to next available page
    private void commitHostedWidgetToCurrentPage(int widgetId, String providerCls) {
        AppWidgetProviderInfo info = null;
        try { info = appWidgetManager.getAppWidgetInfo(widgetId); } catch (Throwable ignored) {}
        if (info == null) info = installedWidgetInfoMap.get(providerCls);

        PageMetrics m = computePageMetrics();
        int[] halfUnits = computeDefaultHalfUnits(info);
        int wu = Math.max(2, Math.min(m.maxWUnits, halfUnits[0]));
        int hu = Math.max(2, Math.min(m.maxHUnits, halfUnits[1]));
        String token = new HostedWidgetToken(widgetId, providerCls, wu, hu).encode();

        if (homePages.isEmpty()) homePages.add(new ArrayList<>());

        int startCanonical = Math.max(0, Math.min(getCanonicalPageForDisplay(currentPage), homePages.size() - 1));
        int targetCanonical = -1;
        for (int p = startCanonical; p < homePages.size(); p++) {
            List<String> trial = new ArrayList<>(homePages.get(p));
            trial.add(token);
            if (estimatePageHeightPx(trial, m) <= m.usableH + dp(2)) {
                targetCanonical = p;
                break;
            }
        }

        if (targetCanonical == -1) {
            if (homePages.size() < MAX_HOME_PAGES) {
                homePages.add(new ArrayList<>());
                targetCanonical = homePages.size() - 1;
            } else {
                safeDeleteAppWidgetId(widgetId);
                Toast.makeText(this, "No space left on pages (max " + MAX_HOME_PAGES + " pages)", Toast.LENGTH_SHORT).show();
                return;
            }
        }

        int prevDisplayPage = currentPage;
        homePages.get(targetCanonical).add(token);
        try { setWidgetUserPaused(this, Class.forName(providerCls), false); } catch (Throwable ignored) {}
        saveHomePages(); rebuildAllPages();

        int destDisplayPage = findWidgetDisplayPage(widgetId);
        final int scrollTarget = destDisplayPage >= 0 ? destDisplayPage : getFirstDisplayPageForCanonical(targetCanonical);
        boolean movedToNext = (scrollTarget != prevDisplayPage);
        currentPage = scrollTarget;

        if (movedToNext) {
            Toast.makeText(this, "No space on page — placed on Page " + (scrollTarget + 1), Toast.LENGTH_SHORT).show();
        }
        homePager.postDelayed(() -> {
            triggerSingleWidgetUpdate(providerCls, widgetId);
            autoStartHostedWidgetServices();
            scrollToPage(scrollTarget, movedToNext);
        }, 180);
    }

    private void showAddWidgetDialog() {
        Dialog d = new Dialog(this); d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(20), dp(20), dp(20), dp(18));
        root.setBackground(makeBg(themeState == 0 ? Color.WHITE : cardBgColor, dp(28), dp(1), strokeColor));
        TextView title = new TextView(this); title.setText("Add Live Widget (Page " + (currentPage + 1) + ")");
        title.setTextSize(17f); title.setTypeface(null, Typeface.BOLD); title.setTextColor(currentThemeTextColor); title.setPadding(0, 0, 0, dp(14));
        root.addView(title);

        ScrollView sc = new ScrollView(this); sc.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        for (AppWidgetEntry e : appWidgetsCatalog) {
            int[] hu = computeDefaultHalfUnits(installedWidgetInfoMap.get(e.providerClass.getName()));
            LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(12), dp(10), dp(14), dp(10));
            row.setBackground(makeBg(themeState == 0 ? Color.parseColor("#F2F2F7") : innerPillBgColor, dp(16), 0, 0));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2); rLp.bottomMargin = dp(8); row.setLayoutParams(rLp);

            FrameLayout ib = new FrameLayout(this); Drawable dr = loadRealWidgetDrawable(e);
            ib.setBackground(makeBg(dr != null ? cardBgColor : e.accentColor, dp(10), 0, 0)); ib.setClipToOutline(true);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(44), dp(44)); iLp.setMarginEnd(dp(12));
            if (dr != null) {
                ImageView iv = new ImageView(this); iv.setImageDrawable(dr);
                iv.setScaleType(e.centerCrop ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
                int pad = e.centerCrop ? 0 : dp(3); iv.setPadding(pad, pad, pad, pad);
                ib.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            } else {
                TextView g = new TextView(this); g.setText(e.glyph); g.setTextSize(15f); g.setTypeface(null, Typeface.BOLD); g.setTextColor(Color.WHITE); g.setGravity(Gravity.CENTER);
                ib.addView(g, new FrameLayout.LayoutParams(-1, -1));
            }
            row.addView(ib, iLp);

            LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
            TextView nm = new TextView(this); nm.setText(getRealWidgetLabel(e)); nm.setTextSize(14f); nm.setTypeface(null, Typeface.BOLD); nm.setTextColor(currentThemeTextColor);
            TextView sz = new TextView(this); sz.setText(formatCells(hu[0]) + " × " + formatCells(hu[1]) + " cells"); sz.setTextSize(11f); sz.setTextColor(secondaryTextColor);
            col.addView(nm); col.addView(sz);
            TextView add = new TextView(this); add.setText("+ Add"); add.setTextSize(13f); add.setTypeface(null, Typeface.BOLD); add.setTextColor(accentColor);
            row.addView(col); row.addView(add);
            row.setOnClickListener(v -> { d.dismiss(); beginAddLiveWidget(e); });
            list.addView(row);
        }
        sc.addView(list); root.addView(sc, new LinearLayout.LayoutParams(-1, -2));
        int maxH = (int) (getResources().getDisplayMetrics().heightPixels * (isLandscape() ? 0.62f : 0.55f));
        sc.post(() -> { if (sc.getHeight() > maxH) { ViewGroup.LayoutParams lp = sc.getLayoutParams(); lp.height = maxH; sc.setLayoutParams(lp); } });

        d.setContentView(root);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout((int) (Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels) * 0.88f), -2);
        }
        d.show();
    }

    // ==================== NATIVE SNAPPING HORIZONTAL PAGE VIEW ====================
    private class HomePagerView extends HorizontalScrollView {
        private float downX, downY; private final int slop; private VelocityTracker vt;
        HomePagerView(Context c) { super(c); slop = ViewConfiguration.get(c).getScaledTouchSlop(); }

        @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (displayPages.size() <= 1 || isResizingWidget) return false;
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) { downX = ev.getX(); downY = ev.getY(); super.onInterceptTouchEvent(ev); return false; }
            if (act == MotionEvent.ACTION_MOVE) {
                float dx = Math.abs(ev.getX() - downX), dy = Math.abs(ev.getY() - downY);
                if (dx > slop * 1.4f && dx > dy * 1.6f) return super.onInterceptTouchEvent(ev);
                return false;
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            if (displayPages.size() <= 1 || isResizingWidget) return false;
            if (vt == null) vt = VelocityTracker.obtain();
            vt.addMovement(ev);
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) { downX = ev.getX(); }
            else if (ev.getActionMasked() == MotionEvent.ACTION_UP || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                vt.computeCurrentVelocity(1000); float vx = vt.getXVelocity(); vt.recycle(); vt = null;
                int pW = Math.max(1, getWidth()), target = currentPage; float dragged = ev.getX() - downX;
                if (vx < -450 || dragged < -pW * 0.22f) target = Math.min(displayPages.size() - 1, currentPage + 1);
                else if (vx > 450 || dragged > pW * 0.22f) target = Math.max(0, currentPage - 1);
                else target = Math.max(0, Math.min(displayPages.size() - 1, Math.round((float) getScrollX() / pW)));
                scrollToPage(target, true);
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }

    private static class HostedWidgetToken {
        final int appWidgetId, wUnits, hUnits; final String providerCls;
        HostedWidgetToken(int id, String cls, int wu, int hu) { appWidgetId = id; providerCls = cls; wUnits = wu; hUnits = hu; }
        String encode() { return MOD_HW_PREFIX + appWidgetId + "|" + providerCls + "|" + wUnits + "|" + hUnits; }
        static HostedWidgetToken parse(String s) {
            if (s == null || !s.startsWith(MOD_HW_PREFIX)) return null;
            String[] p = s.substring(MOD_HW_PREFIX.length()).split("\\|");
            if (p.length < 2) return null;
            try { return new HostedWidgetToken(Integer.parseInt(p[0]), p[1], p.length > 2 ? Integer.parseInt(p[2]) : 4, p.length > 3 ? Integer.parseInt(p[3]) : 4); }
            catch (Exception e) { return null; }
        }
    }

    private static class AppWidgetEntry {
        final Class<?> providerClass; final String fallbackLabel, glyph; final int accentColor, previewResId; final boolean centerCrop;
        AppWidgetEntry(Class<?> pc, String fl, int ac, String g, int pr, boolean cc) {
            providerClass = pc; fallbackLabel = fl; accentColor = ac; glyph = g; previewResId = pr; centerCrop = cc;
        }
    }

    private void launchGallery(View card, Class<?> target) {
        int[] loc = new int[2]; card.getLocationOnScreen(loc);
        Intent i = new Intent(this, target);
        i.putExtra("REVEAL_X", loc[0] + card.getWidth() / 2); i.putExtra("REVEAL_Y", loc[1] + card.getHeight() / 2);
        startActivity(i); overridePendingTransition(0, 0);
    }

    // ==================== NETWORK SPEED MONITOR ====================
    private void styleNetIcon(int t, boolean on) {
        if (netSpeedToggleBtn == null) return;
        netSpeedToggleBtn.setImageResource(R.drawable.ic_networkcheck);
        netSpeedToggleBtn.setColorFilter(on ? Color.parseColor("#2ECC71") : (t == 0 ? Color.BLACK : Color.WHITE), PorterDuff.Mode.SRC_IN);
    }

    private void showNetMonitorDialog(int t, SharedPreferences p) {
        boolean on = p.getBoolean(PREF_NET_SPEED, false);
        Dialog d = new Dialog(this); d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); int pad = dp(22); root.setPadding(pad, pad, pad, dp(18));
        root.setBackground(makeBg(t == 0 ? Color.WHITE : (t == 1 ? Color.parseColor("#2C2C2E") : Color.parseColor("#1C1C1E")), dp(28), t == 2 ? dp(1) : 0, Color.parseColor("#333336")));

        LinearLayout hdr = new LinearLayout(this); hdr.setOrientation(LinearLayout.HORIZONTAL); hdr.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(this); iv.setImageResource(R.drawable.ic_networkcheck); iv.setColorFilter(Color.parseColor("#2ECC71"), PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(26), dp(26)); iLp.setMarginEnd(dp(10)); hdr.addView(iv, iLp);
        TextView tvT = new TextView(this); tvT.setText("Network Usage Monitor"); tvT.setTextSize(17f); tvT.setTypeface(null, Typeface.BOLD); tvT.setTextColor(currentThemeTextColor); hdr.addView(tvT);
        root.addView(hdr);

        TextView msg = new TextView(this);
        msg.setText("This setting is used for monitoring current network usage and real-time connection speed in the status bar.\n\nWould you like to " + (on ? "disable" : "enable") + " network usage monitoring?");
        msg.setTextSize(14f); msg.setLineSpacing(0f, 1.25f); msg.setTextColor(t == 0 ? Color.parseColor("#555555") : Color.parseColor("#BBBBBB")); msg.setPadding(0, dp(14), 0, dp(20));
        root.addView(msg);

        LinearLayout btns = new LinearLayout(this); btns.setOrientation(LinearLayout.HORIZONTAL); btns.setGravity(Gravity.END);
        TextView cancel = new TextView(this); cancel.setText("Cancel"); cancel.setTextSize(14f); cancel.setTypeface(null, Typeface.BOLD); cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(20), dp(10), dp(20), dp(10)); cancel.setTextColor(t == 0 ? Color.parseColor("#555555") : Color.parseColor("#CCCCCC"));
        cancel.setBackground(makeBg(t == 0 ? Color.parseColor("#F2F2F7") : Color.parseColor("#3A3A3C"), dp(100), 0, 0)); cancel.setOnClickListener(v -> d.dismiss());

        TextView ok = new TextView(this); ok.setText("OK"); ok.setTextSize(14f); ok.setTypeface(null, Typeface.BOLD); ok.setGravity(Gravity.CENTER);
        ok.setPadding(dp(26), dp(10), dp(26), dp(10)); ok.setTextColor(Color.WHITE); ok.setBackground(makeBg(on ? Color.parseColor("#FF3B30") : Color.parseColor("#2ECC71"), dp(100), 0, 0));
        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(-2, -2); oLp.setMarginStart(dp(10)); ok.setLayoutParams(oLp);
        ok.setOnClickListener(v -> {
            d.dismiss();
            if (!on) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    styleNetIcon(t, false); requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NET_NOTIF); return;
                }
                p.edit().putBoolean(PREF_NET_SPEED, true).apply(); styleNetIcon(t, true); startNetworkSpeedService();
            } else { p.edit().putBoolean(PREF_NET_SPEED, false).apply(); styleNetIcon(t, false); stopNetworkSpeedService(); }
        });
        btns.addView(cancel); btns.addView(ok); root.addView(btns); d.setContentView(root);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout((int) (Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels) * 0.88f), -2);
            d.getWindow().setWindowAnimations(android.R.style.Animation_Dialog);
        }
        d.show();
    }

    private void startNetworkSpeedService() {
        try {
            Intent i = new Intent(this, NetworkSpeedService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i); else startService(i);
        } catch (Throwable ignored) {}
    }

    private void stopNetworkSpeedService() {
        try { stopService(new Intent(this, NetworkSpeedService.class)); } catch (Throwable ignored) {}
    }

    @Override
    public void onRequestPermissionsResult(int req, @NonNull String[] perms, @NonNull int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_NET_NOTIF) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) { prefs.edit().putBoolean(PREF_NET_SPEED, true).apply(); styleNetIcon(themeState, true); startNetworkSpeedService(); }
            else { styleNetIcon(themeState, false); Toast.makeText(this, "Notification permission required for status bar network speed.", Toast.LENGTH_SHORT).show(); }
        }
    }

    @Override protected void onResume() {
        super.onResume();
        sOwnHomeInForeground = true;
        ensureHostListening(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) registerReceiver(alarmStateReceiver, new IntentFilter("com.abhinav.ownapp.ALARM_UPDATED"), Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(alarmStateReceiver, new IntentFilter("com.abhinav.ownapp.ALARM_UPDATED"));
        refreshAlarmGradientState();
        uiHandler.postDelayed(this::autoStartHostedWidgetServices, 220);
    }

    @Override protected void onPause() { super.onPause(); sOwnHomeInForeground = false; try { unregisterReceiver(alarmStateReceiver); } catch (IllegalArgumentException ignored) {} }

    @Override protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacksAndMessages(null);
        ensureHostListening(false);
        if (!isChangingConfigurations() && !sIsThemeRecreating) stopInAppOnlyWidgetServices();
        stopAlarmGradient();
    }

    private boolean isLandscape() { return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE; }
    private int dp(int px) { return (int) (px * getResources().getDisplayMetrics().density + 0.5f); }
    private int clamp(int min, int v, int max) { return Math.max(min, Math.min(max, v)); }

    // ==================== MULTI-ALARM UI & CORE ALARM LOGIC ====================
    private void showAlarmsListDialog(int t) {
        ViewGroup content = findViewById(android.R.id.content);
        FrameLayout ov = new FrameLayout(this) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) { content.removeView(this); return true; }
                return super.dispatchKeyEvent(e);
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) { ov.setElevation(100f); ov.setTranslationZ(100f); }
        ov.setBackgroundColor(Color.parseColor("#60000000")); ov.setClickable(true); ov.setFocusable(true); ov.setFocusableInTouchMode(true);

        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); int pad = dp(16); l.setPadding(pad, pad, pad, pad);
        l.setBackground(makeBg(t == 0 ? Color.parseColor("#F2F2F7") : (t == 1 ? Color.parseColor("#1C1C1E") : Color.BLACK), dp(32), 0, 0)); l.setOnClickListener(v -> {});

        TextView title = new TextView(this); title.setText("Active Alarms"); title.setTextSize(18f); title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER); title.setTextColor(currentThemeTextColor); title.setPadding(0, 0, 0, pad); l.addView(title);

        ScrollView sc = new ScrollView(this); sc.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); sc.addView(list);

        try {
            JSONArray arr = new JSONArray(prefs.getString("alarms_list", "[]"));
            if (arr.length() == 0) {
                TextView empty = new TextView(this); empty.setText("No active alarms."); empty.setTextColor(t == 0 ? Color.DKGRAY : Color.LTGRAY);
                empty.setGravity(Gravity.CENTER); empty.setPadding(0, pad, 0, pad); list.addView(empty);
            }
            int cBg = t == 0 ? Color.WHITE : Color.parseColor("#2C2C2E"); boolean is24 = DateFormat.is24HourFormat(this);
            SimpleDateFormat sdf = new SimpleDateFormat(is24 ? "EEE, MMM dd • HH:mm" : "EEE, MMM dd • hh:mm a", Locale.US);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i); int id = o.getInt("id"); long ms = o.getLong("time"); String note = o.getString("note");
                LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.HORIZONTAL); c.setGravity(Gravity.CENTER_VERTICAL); c.setPadding(pad, pad, pad, pad);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2); cLp.setMargins(0, 0, 0, dp(16)); c.setLayoutParams(cLp); c.setBackground(makeBg(cBg, dp(24), 0, 0));

                LinearLayout st = new LinearLayout(this); st.setOrientation(LinearLayout.VERTICAL); st.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
                TextView tvTm = new TextView(this); tvTm.setText(sdf.format(ms)); tvTm.setTextColor(currentThemeTextColor); tvTm.setTextSize(16f); tvTm.setTypeface(null, Typeface.BOLD);
                TextView tvNt = new TextView(this); tvNt.setText(note.isEmpty() ? "Standard Alarm" : note); tvNt.setTextColor(t == 0 ? Color.DKGRAY : Color.LTGRAY); tvNt.setTextSize(12f);
                st.addView(tvTm); st.addView(tvNt); c.addView(st);

                ImageView del = new ImageView(this); del.setImageResource(android.R.drawable.ic_menu_delete); del.setColorFilter(Color.parseColor("#FF3B30"), PorterDuff.Mode.SRC_IN);
                del.setPadding(16, 16, 16, 16); del.setOnClickListener(v -> { cancelSpecificAlarm(id); content.removeView(ov); showAlarmsListDialog(t); });
                c.addView(del); list.addView(c);
            }
        } catch (Exception ignored) {}

        TextView addBtn = new TextView(this); addBtn.setText("+ Add New Alarm"); addBtn.setTextColor(Color.WHITE); addBtn.setTextSize(16f); addBtn.setTypeface(null, Typeface.BOLD);
        addBtn.setGravity(Gravity.CENTER); addBtn.setPadding(0, pad, 0, pad); addBtn.setBackground(makeBg(t == 0 ? Color.parseColor("#333333") : Color.parseColor("#6750A4"), dp(100), 0, 0));
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-1, -2); aLp.setMargins(0, dp(16), 0, 0); addBtn.setLayoutParams(aLp);
        addBtn.setOnClickListener(v -> { content.removeView(ov); showUnifiedAlarmCreationPage(t); });

        ov.setOnClickListener(v -> content.removeView(ov)); l.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f)); l.addView(addBtn);
        int w = (int) (Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels) * 0.9f);
        int h = (int) (getResources().getDisplayMetrics().heightPixels * (isLandscape() ? 0.82f : 0.6f));
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(w, h); fp.gravity = Gravity.CENTER;
        ov.addView(l, fp); content.addView(ov, new ViewGroup.LayoutParams(-1, -1)); ov.requestFocus();
    }

    private void showUnifiedAlarmCreationPage(int t) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101); Toast.makeText(this, "Please allow notifications to use the alarm.", Toast.LENGTH_SHORT).show(); return;
        }
        int dTheme = t == 0 ? android.R.style.Theme_DeviceDefault_Light_NoActionBar : android.R.style.Theme_DeviceDefault_NoActionBar;
        Dialog d = new Dialog(this, dTheme); Context ctx = new ContextThemeWrapper(this, dTheme);
        int rBg = t == 0 ? Color.parseColor("#F2F2F7") : (t == 1 ? Color.parseColor("#1C1C1E") : Color.BLACK), cBg = t == 0 ? Color.WHITE : Color.parseColor("#2C2C2E");
        int fg = t == 0 ? Color.BLACK : Color.WHITE, green = Color.parseColor("#15633C"), sec = t == 0 ? Color.parseColor("#666666") : Color.parseColor("#AAAAAA");

        LinearLayout root = new LinearLayout(ctx); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(rBg);
        LinearLayout hdr = new LinearLayout(ctx); hdr.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable hBg = new GradientDrawable(); hBg.setColor(green); hBg.setCornerRadii(new float[]{0, 0, 0, 0, dp(32), dp(32), dp(32), dp(32)}); hdr.setBackground(hBg);
        TextView hLbl = new TextView(ctx); hLbl.setText("ALARM"); hLbl.setTextColor(Color.parseColor("#A3D9B1")); hLbl.setTextSize(12f); hLbl.setTypeface(null, Typeface.BOLD);
        TextView hTime = new TextView(ctx); hTime.setTextColor(Color.WHITE); hTime.setTextSize(56f); hTime.setTypeface(null, Typeface.BOLD);
        TextView hDate = new TextView(ctx); hDate.setTextColor(Color.WHITE); hDate.setTextSize(16f);
        hdr.addView(hLbl); hdr.addView(hTime); hdr.addView(hDate); root.addView(hdr);

        ScrollView sc = new ScrollView(ctx); sc.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(ctx); body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2); cLp.setMargins(0, 0, 0, dp(16));

        LinearLayout calCard = new LinearLayout(ctx); calCard.setOrientation(LinearLayout.VERTICAL); calCard.setBackground(makeBg(cBg, dp(24), 0, 0)); calCard.setClipToOutline(true); calCard.setLayoutParams(cLp);
        CalendarView cal = new CalendarView(ctx); cal.setMinDate(System.currentTimeMillis() - 1000); calCard.addView(cal, new LinearLayout.LayoutParams(-1, -2)); body.addView(calCard);

        LinearLayout tmCard = new LinearLayout(ctx); tmCard.setOrientation(LinearLayout.VERTICAL); tmCard.setBackground(makeBg(cBg, dp(24), 0, 0)); tmCard.setClipToOutline(true); tmCard.setLayoutParams(cLp);
        TimePicker tp = new TimePicker(ctx); boolean is24 = DateFormat.is24HourFormat(this); tp.setIs24HourView(is24);
        tp.addOnLayoutChangeListener((v, l, top, r, b, ol, ot, or, ob) -> { if (top != ot || b != ob || r != or || l != ol) tmCard.post(() -> { tmCard.requestLayout(); body.requestLayout(); sc.requestLayout(); }); });
        FrameLayout tpWrap = new FrameLayout(ctx) {
            @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
                if (ev.getAction() == MotionEvent.ACTION_DOWN || ev.getAction() == MotionEvent.ACTION_MOVE) {
                    float x = ev.getX(), y = ev.getY(), w = getWidth(), h = getHeight();
                    if (y < h * 0.38f || y > h * 0.85f) return false;
                    float dx = x - w / 2f, dy = y - h * 0.61f, rad = w * 0.42f;
                    if ((dx * dx) + (dy * dy) > rad * rad) return true;
                }
                return super.onInterceptTouchEvent(ev);
            }
            @Override public boolean onTouchEvent(MotionEvent ev) { return true; }
        };
        tpWrap.addView(tp, new FrameLayout.LayoutParams(-1, -2)); tmCard.addView(tpWrap, new LinearLayout.LayoutParams(-1, -2)); body.addView(tmCard);

        LinearLayout nCard = new LinearLayout(ctx); nCard.setOrientation(LinearLayout.VERTICAL); nCard.setBackground(makeBg(cBg, dp(24), 0, 0)); nCard.setClipToOutline(true); nCard.setPadding(dp(16), dp(16), dp(16), dp(16)); nCard.setLayoutParams(cLp);
        TextView nLbl = new TextView(ctx); nLbl.setText("Alarm Note (Optional)"); nLbl.setTextColor(sec); nLbl.setTextSize(12f);
        EditText nIn = new EditText(ctx); nIn.setHint("e.g. Morning Run"); nIn.setHintTextColor(sec); nIn.setTextColor(fg); nIn.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        nCard.addView(nLbl); nCard.addView(nIn); body.addView(nCard);

        TextView save = new TextView(ctx); save.setText("Set Alarm"); save.setTextColor(Color.WHITE); save.setTextSize(16f); save.setTypeface(null, Typeface.BOLD);
        save.setGravity(Gravity.CENTER); save.setPadding(0, dp(16), 0, dp(16)); save.setBackground(makeBg(green, dp(100), 0, 0));

        Calendar at = Calendar.getInstance();
        Runnable upd = () -> {
            hTime.setText(new SimpleDateFormat(is24 ? "HH:mm" : "hh:mm a", Locale.US).format(at.getTime()));
            hDate.setText(new SimpleDateFormat("EEE, MMM dd, yyyy", Locale.US).format(at.getTime()));
        };
        cal.setOnDateChangeListener((v, y, m, day) -> { at.set(Calendar.YEAR, y); at.set(Calendar.MONTH, m); at.set(Calendar.DAY_OF_MONTH, day); upd.run(); });
        tp.setOnTimeChangedListener((v, hr, mn) -> { at.set(Calendar.HOUR_OF_DAY, hr); at.set(Calendar.MINUTE, mn); at.set(Calendar.SECOND, 0); upd.run(); });
        upd.run();
        save.setOnClickListener(v -> {
            if (at.getTimeInMillis() <= System.currentTimeMillis()) { Toast.makeText(this, "Cannot set alarm in the past!", Toast.LENGTH_SHORT).show(); return; }
            saveAndScheduleAlarm(at.getTimeInMillis(), nIn.getText().toString().trim()); d.dismiss();
        });

        body.addView(save); sc.addView(body); root.addView(sc);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, in) -> {
            Insets sb = in.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            hdr.setPadding(dp(24), sb.top + dp(12), dp(24), dp(32)); body.setPadding(dp(16), dp(16), dp(16), sb.bottom + dp(32));
            return WindowInsetsCompat.CONSUMED;
        });

        d.setContentView(root);
        d.setOnKeyListener((di, k, e) -> { if (k == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) { d.dismiss(); return true; } return false; });
        if (d.getWindow() != null) {
            Window w = d.getWindow(); w.setLayout(-1, -1); w.setWindowAnimations(0); w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowCompat.setDecorFitsSystemWindows(w, false); w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS); w.setStatusBarColor(green); w.setNavigationBarColor(Color.TRANSPARENT);
            WindowInsetsControllerCompat c = WindowCompat.getInsetsController(w, w.getDecorView()); if (c != null) c.setAppearanceLightStatusBars(false);
        }
        d.show();
    }

    private void saveAndScheduleAlarm(long ms, String note) {
        AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
            startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM));
            Toast.makeText(this, "Please allow Exact Alarms so notifications trigger on time.", Toast.LENGTH_LONG).show(); return;
        }
        int id = (int) (ms % Integer.MAX_VALUE);
        try {
            JSONArray arr = new JSONArray(prefs.getString("alarms_list", "[]"));
            JSONObject obj = new JSONObject(); obj.put("id", id); obj.put("time", ms); obj.put("note", note);
            arr.put(obj); prefs.edit().putString("alarms_list", arr.toString()).apply();
        } catch (Exception ignored) {}

        Intent i = new Intent(this, AlarmReceiver.class); i.setAction("com.abhinav.ownapp.TRIGGER_ALARM"); i.putExtra("ALARM_ID", id); i.putExtra("ALARM_NOTE", note);
        PendingIntent pi = PendingIntent.getBroadcast(this, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(ms, pi), pi);
        refreshAlarmGradientState();
        Toast.makeText(this, "Alarm set for " + new SimpleDateFormat(DateFormat.is24HourFormat(this) ? "MMM dd, HH:mm" : "MMM dd, hh:mm a", Locale.US).format(ms), Toast.LENGTH_SHORT).show();
    }

    private void cancelSpecificAlarm(int id) {
        AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        Intent i = new Intent(this, AlarmReceiver.class); i.setAction("com.abhinav.ownapp.TRIGGER_ALARM");
        am.cancel(PendingIntent.getBroadcast(this, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        try {
            JSONArray arr = new JSONArray(prefs.getString("alarms_list", "[]")), upd = new JSONArray();
            for (int k = 0; k < arr.length(); k++) if (arr.getJSONObject(k).getInt("id") != id) upd.put(arr.getJSONObject(k));
            prefs.edit().putString("alarms_list", upd.toString()).apply();
        } catch (Exception ignored) {}
        refreshAlarmGradientState();
    }

    private void refreshAlarmGradientState() {
        try { if (new JSONArray(prefs.getString("alarms_list", "[]")).length() > 0) startAlarmGradient(); else stopAlarmGradient(); } catch (Exception e) { stopAlarmGradient(); }
    }

    private void startAlarmGradient() {
        if (tvTime == null || (gradientAnimator != null && gradientAnimator.isRunning())) return;
        float w = tvTime.getTextSize() * 4f;
        Shader sh = new LinearGradient(0, 0, w, 0, new int[]{Color.parseColor("#9B59B6"), Color.parseColor("#F1C40F"), Color.parseColor("#2ECC71"), Color.parseColor("#9B59B6")}, new float[]{0f, 0.33f, 0.66f, 1f}, Shader.TileMode.REPEAT);
        tvTime.getPaint().setShader(sh);
        gradientAnimator = ValueAnimator.ofFloat(0, w); gradientAnimator.setDuration(2000); gradientAnimator.setRepeatCount(ValueAnimator.INFINITE);
        gradientAnimator.addUpdateListener(a -> { Matrix m = new Matrix(); m.setTranslate((float) a.getAnimatedValue(), 0); sh.setLocalMatrix(m); tvTime.invalidate(); });
        gradientAnimator.start();
    }

    private void stopAlarmGradient() {
        if (gradientAnimator != null) { gradientAnimator.cancel(); gradientAnimator = null; }
        if (tvTime != null) { tvTime.getPaint().setShader(null); tvTime.setTextColor(currentThemeTextColor); tvTime.invalidate(); }
    }

    private void updateAllWidgets() {
        Class<?>[] cls = {Photowidget.class, SnakeWidget.class, WaterWidgetProvider.class, HourglassWidget.class, CoinWidget.class, GearWidgetProvider.class, MazeWidgetProvider.class, DrawingWidgetProvider.class, FidgetSpinnerWidget.class};
        for (Class<?> c : cls) {
            try {
                int[] ids = appWidgetManager.getAppWidgetIds(new ComponentName(this, c));
                if (ids != null && ids.length > 0) {
                    Intent i = new Intent(getApplicationContext(), c); i.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE); i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids); sendBroadcast(i);
                }
            } catch (Throwable ignored) {}
        }
    }
}