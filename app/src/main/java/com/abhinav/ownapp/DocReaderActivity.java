package com.abhinav.ownapp;

import android.annotation.SuppressLint; import android.content.ClipData; import android.content.Context; import android.content.Intent; import android.content.SharedPreferences; import android.database.Cursor; import android.graphics.Bitmap; import android.graphics.BitmapFactory; import android.graphics.Canvas; import android.graphics.Color; import android.graphics.Paint; import android.graphics.Path; import android.graphics.RectF; import android.graphics.Typeface; import android.graphics.drawable.BitmapDrawable; import android.graphics.drawable.Drawable; import android.graphics.drawable.GradientDrawable; import android.graphics.pdf.PdfRenderer; import android.net.Uri; import android.os.Build; import android.os.Bundle; import android.os.Handler; import android.os.Looper; import android.os.ParcelFileDescriptor; import android.provider.OpenableColumns; import android.text.Editable; import android.text.Spanned;
import android.text.SpannableStringBuilder; import android.text.TextWatcher; import android.text.method.LinkMovementMethod; import android.text.style.AlignmentSpan; import android.text.style.BackgroundColorSpan; import android.text.style.BulletSpan; import android.text.style.ForegroundColorSpan; import android.text.style.ImageSpan; import android.text.style.RelativeSizeSpan; import android.text.style.StyleSpan; import android.text.style.URLSpan; import android.text.style.UnderlineSpan;
import android.view.Gravity; import android.view.View; import android.view.ViewGroup; import android.view.Window; import android.view.WindowManager; import android.view.inputmethod.InputMethodManager; import android.webkit.WebView; import android.widget.Button; import android.widget.EditText; import android.widget.FrameLayout; import android.widget.LinearLayout; import android.widget.ScrollView; import android.widget.TextView; import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher; import androidx.activity.result.contract.ActivityResultContracts; import androidx.appcompat.app.AppCompatActivity;
import java.io.BufferedReader; import java.io.ByteArrayOutputStream; import java.io.File; import java.io.FileOutputStream; import java.io.InputStream; import java.io.InputStreamReader; import java.lang.reflect.Method; import java.nio.charset.StandardCharsets; import java.util.ArrayList; import java.util.List; import java.util.Locale; import java.util.concurrent.ExecutorService; import java.util.concurrent.Executors; import java.util.regex.Matcher; import java.util.regex.Pattern; import java.util.zip.Inflater; import java.util.zip.ZipEntry; import java.util.zip.ZipInputStream;

@SuppressWarnings("all") @SuppressLint("ClickableViewAccessibility")
public class DocReaderActivity extends AppCompatActivity {
    private TextView tvDocContent, tvDocTitle, tvSearchCount; private ScrollView scrollDocContent; private LinearLayout docPanel, searchBarContainer, topHeaderRow; private EditText etSearch;
    private ActivityResultLauncher<String[]> filePickerLauncher; private String rawDocText = "", lowerDocText = ""; private final List<Integer> matchOffsets = new ArrayList<>(); private int currentMatchIdx = -1;
    private static final int MAX_VISUAL_SPANS = 400; private static final int MAX_TOTAL_MATCHES = 2500; private static final int MAX_HIGHLIGHT_CHARS = 350000; private static final int MAX_PDF_RENDER_PAGES = 150;
    private final Handler searchHandler = new Handler(Looper.getMainLooper()); private Runnable searchRunnable;
    private SpannableStringBuilder finalSpannableDoc = new SpannableStringBuilder();
    private WebView wvDocContent; private String finalHtmlDoc = ""; private boolean isPdfModeActive = false; private int currentThemeState = 1;
    private FrameLayout fastScrollTrack;

    private final ExecutorService pdfExecutor = Executors.newSingleThreadExecutor();
    private boolean isLoadedPdf = false; private File cachedPdfFile = null, pdfCacheDir = null; private final List<String> pdfPageTexts = new ArrayList<>();
    private int pdfMatchCount = 0, pdfCurrentMatchIdx = -1, docLoadSeq = 0, pdfSearchSeq = 0;

    private static final Pattern VERILOG_PATTERN = Pattern.compile("(/\\*[\\s\\S]*?\\*/)|(//[^\\n]*)|(\"(?:\\\\.|[^\"\\\\])*\")|(`[a-zA-Z_][a-zA-Z0-9_]*)|(\\$[a-zA-Z_][a-zA-Z0-9_]*)|((?<![a-zA-Z0-9_])(?:\\d*'[sS]?[bBoOdDhH][0-9a-fA-FxXzZ_?]+|'[01xXzZ]|\\d+(?:\\.\\d+)?(?:fs|ps|ns|us|ms|s)?)(?![a-zA-Z0-9_]))|(\\b(?:module|endmodule|input|output|inout|wire|reg|logic|bit|byte|shortint|int|longint|integer|real|shortreal|realtime|time|string|parameter|localparam|defparam|assign|always|always_ff|always_comb|always_latch|initial|final|begin|end|if|else|case|casex|casez|endcase|default|for|while|repeat|forever|do|foreach|break|continue|return|function|endfunction|task|endtask|generate|endgenerate|genvar|ifnone|posedge|negedge|edge|or|and|not|nand|nor|xor|xnor|buf|bufif0|bufif1|notif0|notif1|struct|union|enum|typedef|packed|signed|unsigned|const|static|automatic|var|ref|void|interface|endinterface|modport|clocking|endclocking|program|endprogram|package|endpackage|import|export|class|endclass|extends|implements|virtual|pure|extern|local|protected|rand|randc|constraint|covergroup|endgroup|coverpoint|cross|bins|illegal_bins|ignore_bins|property|endproperty|sequence|endsequence|assert|assume|cover|expect|disable|iff|fork|join|join_any|join_none|wait|event|mailbox|semaphore|chandle|type|null|this|super|new|with|inside|unique|unique0|priority|matches|tagged|specify|endspecify|primitive|endprimitive|table|endtable|tri|tri0|tri1|wand|wor|supply0|supply1|force|release|deassign|alias|bind|checker|endchecker|config|endconfig)\\b)");

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState); setContentView(R.layout.activity_doc_reader);
        applyStatusBarTheme();
        pdfCacheDir = new File(getCacheDir(), "own_pdf_pages"); if (!pdfCacheDir.exists()) pdfCacheDir.mkdirs();

        SharedPreferences prefs = getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);
        int themeState = prefs.getInt("app_theme_state", -1);
        if (themeState == -1) { boolean oldDark = prefs.getBoolean(SnakeWidget.PREF_IS_DARK, true); themeState = oldDark ? 1 : 0; }
        currentThemeState = themeState;

        int bgColor, panelColor, textColor;
        if (themeState == 0) { bgColor = Color.parseColor("#F2F2F7"); panelColor = Color.WHITE; textColor = Color.parseColor("#1C1C1E"); }
        else if (themeState == 1) { bgColor = Color.parseColor("#1C1C1E"); panelColor = Color.parseColor("#2C2C2E"); textColor = Color.WHITE; }
        else { bgColor = Color.parseColor("#000000"); panelColor = Color.parseColor("#1C1C1E"); textColor = Color.WHITE; }

        FrameLayout root = findViewById(R.id.docReaderRoot); docPanel = findViewById(R.id.docPanel); scrollDocContent = findViewById(R.id.scrollDocContent);
        topHeaderRow = findViewById(R.id.topHeaderRow); tvDocTitle = findViewById(R.id.tvDocTitle); tvDocContent = findViewById(R.id.tvDocContent);
        searchBarContainer = findViewById(R.id.searchBarContainer); etSearch = findViewById(R.id.etSearch); tvSearchCount = findViewById(R.id.tvSearchCount);
        Button btnNextMatch = findViewById(R.id.btnNextMatch); Button btnCloseSearch = findViewById(R.id.btnCloseSearch);
        View fastScrollThumb = findViewById(R.id.fastScrollThumb); fastScrollTrack = findViewById(R.id.fastScrollTrack);
        wvDocContent = findViewById(R.id.wvDocContent); TextView btnMenu = findViewById(R.id.btnMenu);

        // 30% transparent top bar (alpha 179 = 70% opaque / 30% transparent)
        int topAlpha = 179;
        int topBarBg = Color.argb(topAlpha, Color.red(bgColor), Color.green(bgColor), Color.blue(bgColor));
        topHeaderRow.setBackgroundColor(topBarBg);

        root.setBackgroundColor(bgColor); tvDocTitle.setTextColor(textColor); tvDocContent.setTextColor(textColor); etSearch.setTextColor(textColor); btnMenu.setTextColor(textColor);
        int shadowColor = themeState == 0 ? Color.parseColor("#66FFFFFF") : Color.parseColor("#99000000");
        tvDocTitle.setShadowLayer(3f, 0f, 1f, shadowColor); btnMenu.setShadowLayer(3f, 0f, 1f, shadowColor);
        tvDocContent.setMovementMethod(LinkMovementMethod.getInstance());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) { tvDocContent.setJustificationMode(android.text.Layout.JUSTIFICATION_MODE_INTER_WORD); }

        final float d = getResources().getDisplayMetrics().density;
        final int basePadTop = (int) (8 * d), basePadBot = (int) (8 * d), basePadStart = (int) (14 * d), basePadEnd = (int) (10 * d);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int topInset = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ? insets.getInsets(android.view.WindowInsets.Type.statusBars()).top : insets.getSystemWindowInsetTop();
            topHeaderRow.setPadding(basePadStart, basePadTop + topInset, basePadEnd, basePadBot);
            docPanel.setPadding((int) (12 * d), topInset + (int) (64 * d), (int) (24 * d), (int) (16 * d));
            fastScrollTrack.setPadding(0, topInset + (int) (60 * d), 0, 0);
            return insets;
        });

        docPanel.setBackgroundColor(panelColor);
        GradientDrawable searchGd = new GradientDrawable(); searchGd.setColor(Color.argb(230, Color.red(panelColor), Color.green(panelColor), Color.blue(panelColor))); searchGd.setCornerRadius(50f); searchGd.setStroke(2, Color.parseColor("#4A90E2")); searchBarContainer.setBackground(searchGd);
        GradientDrawable thumbGd = new GradientDrawable(); thumbGd.setColor(themeState == 0 ? Color.parseColor("#007AFF") : Color.parseColor("#4A90E2")); thumbGd.setCornerRadius(20f); fastScrollThumb.setBackground(thumbGd);
        GradientDrawable menuBtnGd = new GradientDrawable(); menuBtnGd.setColor(Color.argb(topAlpha, Color.red(panelColor), Color.green(panelColor), Color.blue(panelColor))); menuBtnGd.setShape(GradientDrawable.OVAL); btnMenu.setBackground(menuBtnGd);

        wvDocContent.getSettings().setJavaScriptEnabled(true); wvDocContent.getSettings().setAllowFileAccess(true); wvDocContent.getSettings().setBuiltInZoomControls(true); wvDocContent.getSettings().setDisplayZoomControls(false); wvDocContent.getSettings().setSupportZoom(true); wvDocContent.getSettings().setUseWideViewPort(true); wvDocContent.getSettings().setLoadWithOverviewMode(true); wvDocContent.setBackgroundColor(Color.parseColor("#525659"));

        btnMenu.setOnClickListener(v -> showGlassmorphicMenu(btnMenu));
        btnCloseSearch.setOnClickListener(v -> { if (searchRunnable != null) searchHandler.removeCallbacks(searchRunnable); pdfSearchSeq++; searchBarContainer.setVisibility(View.GONE); etSearch.setText(""); tvDocContent.setText(finalSpannableDoc); tvSearchCount.setText("0/0"); if (isPdfModeActive) { if (isLoadedPdf) wvDocContent.evaluateJavascript("if(window.clearPdfHighlights)clearPdfHighlights();", null); else wvDocContent.clearMatches(); } InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE); if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0); });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { if (searchRunnable != null) searchHandler.removeCallbacks(searchRunnable); if (s.toString().isEmpty()) performSearch(""); else { searchRunnable = () -> performSearch(s.toString()); searchHandler.postDelayed(searchRunnable, 350); } }
            @Override public void afterTextChanged(Editable s) {}
        });

        btnNextMatch.setOnClickListener(v -> {
            if (isPdfModeActive) {
                if (isLoadedPdf) { if (pdfMatchCount > 0) { pdfCurrentMatchIdx = (pdfCurrentMatchIdx + 1) % pdfMatchCount; tvSearchCount.setText((pdfCurrentMatchIdx + 1) + "/" + pdfMatchCount); wvDocContent.evaluateJavascript("if(window.focusPdfMatch)focusPdfMatch(" + pdfCurrentMatchIdx + ");", null); } }
                else { wvDocContent.findNext(true); }
                return;
            }
            if (!matchOffsets.isEmpty()) { currentMatchIdx = (currentMatchIdx + 1) % matchOffsets.size(); jumpToMatch(currentMatchIdx, etSearch.getText().toString().length()); }
        });

        fastScrollTrack.setOnTouchListener((v, event) -> { int trackH = fastScrollTrack.getHeight() - fastScrollTrack.getPaddingTop() - fastScrollThumb.getHeight(); if (trackH <= 0) return false; float y = Math.max(0, Math.min(trackH, event.getY() - fastScrollTrack.getPaddingTop() - (fastScrollThumb.getHeight() / 2f))); int maxScroll = docPanel.getHeight() - scrollDocContent.getHeight(); if (maxScroll > 0) scrollDocContent.scrollTo(0, (int) ((y / (float) trackH) * maxScroll)); return true; });
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) { scrollDocContent.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> { int maxScroll = docPanel.getHeight() - scrollDocContent.getHeight(); int trackH = fastScrollTrack.getHeight() - fastScrollTrack.getPaddingTop() - fastScrollThumb.getHeight(); if (maxScroll > 0 && trackH > 0) fastScrollThumb.setTranslationY(Math.max(0f, Math.min(1f, (float) scrollY / maxScroll)) * trackH); }); }

        filePickerLauncher = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> { if (uri != null) readDocumentUri(uri); });
        handleIncomingIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); handleIncomingIntent(intent); }
    @Override protected void onDestroy() { super.onDestroy(); docLoadSeq++; pdfSearchSeq++; pdfExecutor.shutdownNow(); clearPdfCacheFiles(); }

    private void clearPdfCacheFiles() { try { if (pdfCacheDir != null && pdfCacheDir.exists()) { File[] files = pdfCacheDir.listFiles(); if (files != null) for (File f : files) f.delete(); } } catch (Throwable ignored) {} }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction(); Uri uri = null;
        if (Intent.ACTION_VIEW.equals(action)) { uri = intent.getData(); }
        else if (Intent.ACTION_SEND.equals(action)) { uri = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ? intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class) : intent.getParcelableExtra(Intent.EXTRA_STREAM); }
        if (uri == null && intent.getClipData() != null && intent.getClipData().getItemCount() > 0) { ClipData.Item item = intent.getClipData().getItemAt(0); if (item != null) uri = item.getUri(); }
        if (uri != null) readDocumentUri(uri);
    }

    @Override protected void onResume() { super.onResume(); applyStatusBarTheme(); }
    @Override public void onWindowFocusChanged(boolean hasFocus) { super.onWindowFocusChanged(hasFocus); if (hasFocus) applyStatusBarTheme(); }

    private String getWebBaseUrl() { return (isLoadedPdf && pdfCacheDir != null) ? ("file://" + pdfCacheDir.getAbsolutePath() + "/") : null; }

    private Drawable createMenuVectorIcon(int type, int color) {
        float d = getResources().getDisplayMetrics().density; int px = Math.max(1, Math.round(22 * d));
        Bitmap bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(bmp); c.scale(px / 24f, px / 24f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setColor(color); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.0f); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        if (type == 0) { // Standard Folder Vector Icon
            Path path = new Path(); path.moveTo(3f, 6.5f); path.quadTo(3f, 5f, 4.5f, 5f); path.lineTo(9.5f, 5f); path.lineTo(11.5f, 7.5f); path.lineTo(19.5f, 7.5f); path.quadTo(21f, 7.5f, 21f, 9f); path.lineTo(21f, 17.5f); path.quadTo(21f, 19f, 19.5f, 19f); path.lineTo(4.5f, 19f); path.quadTo(3f, 19f, 3f, 17.5f); path.close();
            c.drawPath(path, p);
        } else if (type == 1) { // Standard Search Vector Icon
            c.drawCircle(10.5f, 10.5f, 6.5f, p); c.drawLine(15.5f, 15.5f, 20.5f, 20.5f, p);
        } else if (type == 2) { // Standard Text Document Vector Icon
            Path path = new Path(); path.moveTo(6f, 3f); path.lineTo(14f, 3f); path.lineTo(19f, 8f); path.lineTo(19f, 20f); path.quadTo(19f, 21f, 18f, 21f); path.lineTo(6f, 21f); path.quadTo(5f, 21f, 5f, 20f); path.lineTo(5f, 4f); path.quadTo(5f, 3f, 6f, 3f); path.close();
            c.drawPath(path, p); path.reset(); path.moveTo(14f, 3f); path.lineTo(14f, 8f); path.lineTo(19f, 8f); c.drawPath(path, p);
            c.drawLine(8.5f, 12.5f, 15.5f, 12.5f, p); c.drawLine(8.5f, 16f, 15.5f, 16f, p);
        } else { // Standard PDF Document Vector Icon
            c.drawRoundRect(new RectF(4.5f, 3f, 19.5f, 21f), 2f, 2f, p);
            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG); tp.setColor(color); tp.setTextSize(6.2f); tp.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)); tp.setTextAlign(Paint.Align.CENTER);
            c.drawText("PDF", 12f, 14.3f, tp);
        }
        return new BitmapDrawable(getResources(), bmp);
    }

    private void showGlassmorphicMenu(View anchor) {
        SharedPreferences prefs = getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);
        int themeState = prefs.getInt("app_theme_state", -1);
        if (themeState == -1) { boolean oldDark = prefs.getBoolean(SnakeWidget.PREF_IS_DARK, true); themeState = oldDark ? 1 : 0; }
        int popupBgColor, popupTextColor, divColor;
        if (themeState == 0) { popupBgColor = Color.parseColor("#F2FFFFFF"); popupTextColor = Color.parseColor("#1C1C1E"); divColor = Color.parseColor("#1A000000"); }
        else if (themeState == 1) { popupBgColor = Color.parseColor("#E62C2C2E"); popupTextColor = Color.WHITE; divColor = Color.parseColor("#33FFFFFF"); }
        else { popupBgColor = Color.parseColor("#E61C1C1E"); popupTextColor = Color.WHITE; divColor = Color.parseColor("#33FFFFFF"); }

        float d = getResources().getDisplayMetrics().density;
        LinearLayout menuLayout = new LinearLayout(this); menuLayout.setOrientation(LinearLayout.VERTICAL); menuLayout.setPadding(16, 16, 16, 16);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(popupBgColor); bg.setCornerRadius(50f); if (themeState == 0) bg.setStroke(2, Color.parseColor("#D1D1D6")); menuLayout.setBackground(bg);
        android.widget.PopupWindow popup = new android.widget.PopupWindow(menuLayout, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true); popup.setElevation(40f); popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));

        String[] titles = {"Open File", "Search Text", isPdfModeActive ? "Switch to Text View" : "Switch to PDF View"};
        int[] iconTypes = {0, 1, isPdfModeActive ? 2 : 3};
        for (int i = 0; i < titles.length; i++) {
            TextView tv = new TextView(this); tv.setText(titles[i]); tv.setTextColor(popupTextColor); tv.setTextSize(15f); tv.setPadding(40, 35, 44, 35); tv.setTypeface(null, Typeface.BOLD); tv.setGravity(Gravity.CENTER_VERTICAL);
            tv.setCompoundDrawablesWithIntrinsicBounds(createMenuVectorIcon(iconTypes[i], popupTextColor), null, null, null);
            tv.setCompoundDrawablePadding(Math.round(12 * d));
            final int idx = i; tv.setOnClickListener(v -> {
                popup.dismiss();
                if (idx == 0) filePickerLauncher.launch(new String[]{"*/*"});
                else if (idx == 1) { searchBarContainer.setVisibility(View.VISIBLE); etSearch.requestFocus(); InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE); if (imm != null) imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT); }
                else if (idx == 2) {
                    isPdfModeActive = !isPdfModeActive;
                    if (isPdfModeActive) { scrollDocContent.setVisibility(View.GONE); wvDocContent.setVisibility(View.VISIBLE); fastScrollTrack.setVisibility(View.GONE); if (!finalHtmlDoc.isEmpty()) wvDocContent.loadDataWithBaseURL(getWebBaseUrl(), finalHtmlDoc, "text/html", "UTF-8", null); Toast.makeText(getApplicationContext(), "PDF VIEW ENABLED", Toast.LENGTH_SHORT).show(); }
                    else { wvDocContent.setVisibility(View.GONE); scrollDocContent.setVisibility(View.VISIBLE); fastScrollTrack.setVisibility(View.VISIBLE); Toast.makeText(getApplicationContext(), "TEXT VIEW ENABLED", Toast.LENGTH_SHORT).show(); }
                    if (searchBarContainer.getVisibility() == View.VISIBLE && etSearch.getText().length() > 0) searchHandler.postDelayed(() -> performSearch(etSearch.getText().toString()), 300);
                }
            });
            menuLayout.addView(tv); if (i < titles.length - 1) { View div = new View(this); div.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2)); div.setBackgroundColor(divColor); menuLayout.addView(div); }
        }
        popup.showAsDropDown(anchor, 0, 20, Gravity.END);
    }

    private void applyStatusBarTheme() {
        try {
            SharedPreferences prefs = getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);
            int themeState = prefs.getInt("app_theme_state", -1);
            if (themeState == -1) { boolean oldDark = prefs.getBoolean(SnakeWidget.PREF_IS_DARK, true); themeState = oldDark ? 1 : 0; }
            currentThemeState = themeState;
            int bgColor = (themeState == 0) ? Color.parseColor("#F2F2F7") : (themeState == 1 ? Color.parseColor("#1C1C1E") : Color.parseColor("#000000"));
            Window window = getWindow(); window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS); window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
            window.setStatusBarColor(bgColor); window.setNavigationBarColor(Color.TRANSPARENT); window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bgColor));
            View decor = window.getDecorView(); int flags = decor.getSystemUiVisibility();
            if (themeState == 0) { flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR; if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR; }
            else { flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR; if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR; }
            decor.setSystemUiVisibility(flags);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) { android.view.WindowInsetsController wic = window.getInsetsController(); if (wic != null) { int lightAppearance = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS; wic.setSystemBarsAppearance(themeState == 0 ? lightAppearance : 0, lightAppearance); } }
        } catch (Throwable ignored) {}
    }

    private void performSearch(String query) {
        try {
            if (isPdfModeActive) {
                if (isLoadedPdf) { performPdfSearch(query); return; }
                wvDocContent.findAllAsync(query); return;
            }
            matchOffsets.clear(); currentMatchIdx = -1;
            if (query.isEmpty() || rawDocText.isEmpty()) { tvDocContent.setText(finalSpannableDoc); tvSearchCount.setText("0/0"); return; }
            String lowerQ = query.toLowerCase(); int index = lowerDocText.indexOf(lowerQ);
            while (index >= 0 && matchOffsets.size() < MAX_TOTAL_MATCHES) { matchOffsets.add(index); index = lowerDocText.indexOf(lowerQ, index + query.length()); }
            if (matchOffsets.isEmpty()) { tvDocContent.setText(finalSpannableDoc); tvSearchCount.setText("0/0"); return; }
            SpannableStringBuilder spannable = new SpannableStringBuilder(finalSpannableDoc); int spanLimit = Math.min(matchOffsets.size(), MAX_VISUAL_SPANS);
            for (int i = 0; i < spanLimit; i++) { int offset = matchOffsets.get(i); spannable.setSpan(new BackgroundColorSpan(Color.parseColor("#FF9500")), offset, offset + query.length(), 0); }
            tvDocContent.setText(spannable); currentMatchIdx = 0; jumpToMatch(0, query.length());
        } catch (Throwable t) { Toast.makeText(getApplicationContext(), "Search limited to prevent memory crash!", Toast.LENGTH_SHORT).show(); tvDocContent.setText(finalSpannableDoc); tvSearchCount.setText("0/0"); }
    }

    private void performPdfSearch(String query) {
        final int seq = ++pdfSearchSeq;
        if (query == null || query.trim().isEmpty() || cachedPdfFile == null || !cachedPdfFile.exists()) {
            pdfMatchCount = 0; pdfCurrentMatchIdx = -1; tvSearchCount.setText("0/0");
            wvDocContent.evaluateJavascript("if(window.clearPdfHighlights)clearPdfHighlights();", null);
            return;
        }
        final String q = query.trim();
        pdfExecutor.execute(() -> {
            StringBuilder json = new StringBuilder("["); int matchIdx = 0; boolean usedNative = false;
            Object nativeRenderer = null;
            try {
                nativeRenderer = openNativeSearchRenderer(cachedPdfFile);
                if (nativeRenderer != null) {
                    Method mGetCount = nativeRenderer.getClass().getMethod("getPageCount");
                    Method mOpenPage = nativeRenderer.getClass().getMethod("openPage", int.class);
                    int total = Math.min((int) mGetCount.invoke(nativeRenderer), MAX_PDF_RENDER_PAGES);
                    for (int p = 0; p < total && matchIdx < MAX_VISUAL_SPANS; p++) {
                        if (seq != pdfSearchSeq) return;
                        Object page = mOpenPage.invoke(nativeRenderer, p);
                        try {
                            Method mSearch = page.getClass().getMethod("searchText", String.class);
                            Method mW = page.getClass().getMethod("getWidth"); Method mH = page.getClass().getMethod("getHeight");
                            float pw = ((Number) mW.invoke(page)).floatValue(), ph = ((Number) mH.invoke(page)).floatValue();
                            List<?> matches = (List<?>) mSearch.invoke(page, q);
                            usedNative = true;
                            if (matches != null && pw > 0 && ph > 0) {
                                for (Object mb : matches) {
                                    if (matchIdx >= MAX_VISUAL_SPANS) break;
                                    List<?> rects = (List<?>) mb.getClass().getMethod("getBounds").invoke(mb);
                                    if (rects == null || rects.isEmpty()) continue;
                                    for (Object rObj : rects) {
                                        RectF r = (RectF) rObj;
                                        float l = Math.max(0f, (Math.min(r.left, r.right) / pw) * 100f);
                                        float t = Math.max(0f, (Math.min(r.top, r.bottom) / ph) * 100f);
                                        float w = Math.max(0.5f, (Math.abs(r.right - r.left) / pw) * 100f);
                                        float h = Math.max(0.5f, (Math.abs(r.bottom - r.top) / ph) * 100f);
                                        if (json.length() > 1) json.append(",");
                                        json.append(String.format(Locale.US, "{\"p\":%d,\"l\":%.2f,\"t\":%.2f,\"w\":%.2f,\"h\":%.2f,\"i\":%d}", p, l, t, w, h, matchIdx));
                                    }
                                    matchIdx++;
                                }
                            }
                        } finally { if (page instanceof AutoCloseable) ((AutoCloseable) page).close(); }
                    }
                }
            } catch (Throwable ignored) {}
            finally { try { if (nativeRenderer instanceof AutoCloseable) ((AutoCloseable) nativeRenderer).close(); } catch (Throwable ignored) {} }

            if (!usedNative) {
                String lowerQ = q.toLowerCase();
                for (int p = 0; p < pdfPageTexts.size() && matchIdx < MAX_VISUAL_SPANS; p++) {
                    if (seq != pdfSearchSeq) return;
                    String pt = pdfPageTexts.get(p).toLowerCase(); int pos = pt.indexOf(lowerQ), pageHits = 0;
                    while (pos >= 0 && pageHits < 50) { pageHits++; pos = pt.indexOf(lowerQ, pos + lowerQ.length()); }
                    if (pageHits > 0) {
                        if (json.length() > 1) json.append(",");
                        json.append(String.format(Locale.US, "{\"p\":%d,\"b\":1,\"c\":%d,\"i\":%d}", p, pageHits, matchIdx));
                        matchIdx++;
                    }
                }
            }
            json.append("]");
            final int totalMatches = matchIdx; final String payload = json.toString();
            runOnUiThread(() -> {
                if (seq != pdfSearchSeq || !isLoadedPdf) return;
                pdfMatchCount = totalMatches; pdfCurrentMatchIdx = totalMatches > 0 ? 0 : -1;
                tvSearchCount.setText(totalMatches > 0 ? ("1/" + totalMatches) : "0/0");
                if (totalMatches > 0) wvDocContent.evaluateJavascript("if(window.applyPdfHighlights){applyPdfHighlights(" + payload + ");focusPdfMatch(0);}", null);
                else wvDocContent.evaluateJavascript("if(window.clearPdfHighlights)clearPdfHighlights();", null);
            });
        });
    }

    private Object openNativeSearchRenderer(File pdfFile) {
        try {
            if (Build.VERSION.SDK_INT >= 35) {
                ParcelFileDescriptor pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer r = new PdfRenderer(pfd);
                PdfRenderer.Page.class.getMethod("searchText", String.class);
                return r;
            } else if (Build.VERSION.SDK_INT >= 30) {
                Class<?> preV = Class.forName("android.graphics.pdf.PdfRendererPreV");
                ParcelFileDescriptor pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY);
                return preV.getConstructor(ParcelFileDescriptor.class).newInstance(pfd);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void jumpToMatch(int idx, int len) {
        try { if (matchOffsets.isEmpty() || idx >= matchOffsets.size()) return; tvSearchCount.setText((idx + 1) + "/" + matchOffsets.size() + (matchOffsets.size() == MAX_TOTAL_MATCHES ? "+" : "")); tvDocContent.post(() -> { try { if (tvDocContent.getLayout() != null) { int line = tvDocContent.getLayout().getLineForOffset(matchOffsets.get(idx)); scrollDocContent.scrollTo(0, Math.max(0, tvDocContent.getLayout().getLineTop(line) - 180)); } } catch (Throwable ignored) {} }); } catch (Throwable ignored) {}
    }

    private int calculateInSampleSize(BitmapFactory.Options options, int reqW, int reqH) { final int height = options.outHeight; final int width = options.outWidth; int inSampleSize = 1; if (height > reqH || width > reqW) { final int halfH = height / 2; final int halfW = width / 2; while ((halfH / inSampleSize) >= reqH || (halfW / inSampleSize) >= reqW) inSampleSize *= 2; } return inSampleSize; }

    private void setCodeTextStyle(boolean isCode) {
        tvDocContent.setTypeface(isCode ? Typeface.MONOSPACE : Typeface.DEFAULT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) { tvDocContent.setJustificationMode(isCode ? android.text.Layout.JUSTIFICATION_MODE_NONE : android.text.Layout.JUSTIFICATION_MODE_INTER_WORD); }
    }

    private String escapeHtml(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    private SpannableStringBuilder highlightVerilog(String code) {
        SpannableStringBuilder ssb = new SpannableStringBuilder(code);
        if (code.length() > MAX_HIGHLIGHT_CHARS) return ssb;
        boolean light = (currentThemeState == 0);
        int cComment = Color.parseColor(light ? "#008000" : "#6A9955"), cString = Color.parseColor(light ? "#A31515" : "#CE9178"), cDir = Color.parseColor(light ? "#AF00DB" : "#C586C0");
        int cSys = Color.parseColor(light ? "#795E26" : "#DCDCAA"), cNum = Color.parseColor(light ? "#098658" : "#B5CEA8"), cKw = Color.parseColor(light ? "#0000FF" : "#569CD6");
        Matcher m = VERILOG_PATTERN.matcher(code); int count = 0;
        while (m.find() && count < 15000) {
            int st = m.start(), en = m.end(); count++;
            if (m.group(1) != null || m.group(2) != null) ssb.setSpan(new ForegroundColorSpan(cComment), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else if (m.group(3) != null) ssb.setSpan(new ForegroundColorSpan(cString), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else if (m.group(4) != null) { ssb.setSpan(new ForegroundColorSpan(cDir), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); ssb.setSpan(new StyleSpan(Typeface.BOLD), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
            else if (m.group(5) != null) ssb.setSpan(new ForegroundColorSpan(cSys), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else if (m.group(6) != null) ssb.setSpan(new ForegroundColorSpan(cNum), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            else if (m.group(7) != null) { ssb.setSpan(new ForegroundColorSpan(cKw), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); ssb.setSpan(new StyleSpan(Typeface.BOLD), st, en, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
        }
        return ssb;
    }

    private String buildVerilogHtml(String code, String fileName) {
        StringBuilder body = new StringBuilder();
        if (code.length() <= MAX_HIGHLIGHT_CHARS) {
            Matcher m = VERILOG_PATTERN.matcher(code); int last = 0, count = 0;
            while (m.find() && count < 15000) {
                body.append(escapeHtml(code.substring(last, m.start()))); String tok = escapeHtml(m.group()); count++;
                if (m.group(1) != null || m.group(2) != null) body.append("<span class=\"cm\">").append(tok).append("</span>");
                else if (m.group(3) != null) body.append("<span class=\"st\">").append(tok).append("</span>");
                else if (m.group(4) != null) body.append("<span class=\"dr\">").append(tok).append("</span>");
                else if (m.group(5) != null) body.append("<span class=\"sy\">").append(tok).append("</span>");
                else if (m.group(6) != null) body.append("<span class=\"nm\">").append(tok).append("</span>");
                else if (m.group(7) != null) body.append("<span class=\"kw\">").append(tok).append("</span>");
                else body.append(tok);
                last = m.end();
            }
            body.append(escapeHtml(code.substring(last)));
        } else { body.append(escapeHtml(code)); }
        return "<html><head><meta name=\"viewport\" content=\"width=820, user-scalable=yes\"><style>body{background:#FFFFFF;margin:0;padding:86px 0 0 0;font-family:'Courier New',Consolas,monospace;} .a4-page{background:#FFFFFF;width:100%;min-height:100vh;padding:20px 28px 36px 28px;box-sizing:border-box;color:#1C1C1E;text-align:left;} .hdr{font-family:sans-serif;font-size:13pt;font-weight:bold;border-bottom:2px solid #E5E5EA;padding-bottom:10px;margin-bottom:16px;color:#1C1C1E;} pre{margin:0;font-size:10.5pt;line-height:1.5;white-space:pre-wrap;word-break:break-word;tab-size:4;} .cm{color:#008000;} .st{color:#A31515;} .dr{color:#AF00DB;font-weight:bold;} .sy{color:#795E26;} .nm{color:#098658;} .kw{color:#0000FF;font-weight:bold;}</style></head><body><div class=\"a4-page\"><div class=\"hdr\">" + escapeHtml(fileName) + "</div><pre>" + body.toString() + "</pre></div></body></html>";
    }

    private String decodePdfLiteral(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'n') out.append('\n'); else if (n == 'r') out.append('\r'); else if (n == 't') out.append('\t'); else if (n == 'b' || n == 'f') out.append(' ');
                else if (n >= '0' && n <= '7') { int oct = n - '0'; for (int k = 0; k < 2 && i + 1 < s.length() && s.charAt(i + 1) >= '0' && s.charAt(i + 1) <= '7'; k++) oct = oct * 8 + (s.charAt(++i) - '0'); if (oct >= 32 && oct < 127) out.append((char) oct); }
                else if (n != '\n' && n != '\r') out.append(n);
            } else if (c >= 32 && c < 127) out.append(c);
        }
        return out.toString();
    }

    private String extractPdfTextFallback(byte[] pdfBytes) {
        StringBuilder sb = new StringBuilder();
        try {
            String raw = new String(pdfBytes, StandardCharsets.ISO_8859_1); int pos = 0;
            Pattern btPat = Pattern.compile("BT([\\s\\S]*?)ET");
            Pattern strPat = Pattern.compile("\\(((?:\\\\.|[^\\\\)])*)\\)\\s*(?:Tj|'|\\\")|\\[([\\s\\S]*?)\\]\\s*TJ");
            Pattern litPat = Pattern.compile("\\(((?:\\\\.|[^\\\\)])*)\\)");
            while (pos < raw.length() && sb.length() < 400000) {
                int sIdx = raw.indexOf("stream", pos); if (sIdx < 0) break;
                int start = sIdx + 6; if (start < raw.length() && raw.charAt(start) == '\r') start++; if (start < raw.length() && raw.charAt(start) == '\n') start++;
                int eIdx = raw.indexOf("endstream", start); if (eIdx < 0) break;
                pos = eIdx + 9; int len = Math.min(eIdx - start, 2000000); if (len <= 0) continue;
                String streamTxt = null;
                try {
                    Inflater inf = new Inflater(); inf.setInput(pdfBytes, start, len);
                    ByteArrayOutputStream baos = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int got, total = 0;
                    while (!inf.finished() && (got = inf.inflate(buf)) > 0 && total < 2000000) { baos.write(buf, 0, got); total += got; }
                    inf.end(); if (total > 0) streamTxt = baos.toString("ISO-8859-1");
                } catch (Throwable ignored) {}
                if (streamTxt == null) streamTxt = raw.substring(start, Math.min(eIdx, start + 500000));
                if (!streamTxt.contains("BT")) continue;
                Matcher mBt = btPat.matcher(streamTxt);
                while (mBt.find() && sb.length() < 400000) {
                    Matcher mOp = strPat.matcher(mBt.group(1)); boolean lineHasText = false;
                    while (mOp.find()) {
                        if (mOp.group(1) != null) { sb.append(decodePdfLiteral(mOp.group(1))); lineHasText = true; }
                        else if (mOp.group(2) != null) { Matcher mL = litPat.matcher(mOp.group(2)); while (mL.find()) { sb.append(decodePdfLiteral(mL.group(1))); lineHasText = true; } }
                    }
                    if (lineHasText) sb.append("\n");
                }
            }
        } catch (Throwable ignored) {}
        return sb.toString().replaceAll("\\n{3,}", "\n\n").trim();
    }

    private void loadPdfDocument(Uri uri, String fileName, int seq) {
        isLoadedPdf = true; pdfMatchCount = 0; pdfCurrentMatchIdx = -1; pdfPageTexts.clear(); setCodeTextStyle(false);
        tvDocContent.setText("Loading PDF: " + fileName + "...");
        isPdfModeActive = true; scrollDocContent.setVisibility(View.GONE); wvDocContent.setVisibility(View.VISIBLE); fastScrollTrack.setVisibility(View.GONE);
        wvDocContent.loadDataWithBaseURL(null, "<html><body style='background:#525659;color:#fff;font-family:sans-serif;text-align:center;padding-top:45vh;margin:0;'>Loading PDF...</body></html>", "text/html", "UTF-8", null);

        pdfExecutor.execute(() -> {
            try {
                clearPdfCacheFiles();
                File tempPdf = new File(pdfCacheDir, "active_doc.pdf");
                ByteArrayOutputStream rawBaos = new ByteArrayOutputStream();
                try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream out = new FileOutputStream(tempPdf)) {
                    byte[] buf = new byte[16384]; int n;
                    while ((n = in.read(buf)) != -1) { out.write(buf, 0, n); if (rawBaos.size() < 15000000) rawBaos.write(buf, 0, n); }
                }
                if (seq != docLoadSeq) return;
                cachedPdfFile = tempPdf;

                List<String> extractedPages = new ArrayList<>(); boolean gotNativeText = false;
                Object nativeRenderer = null;
                try {
                    nativeRenderer = openNativeSearchRenderer(tempPdf);
                    if (nativeRenderer != null) {
                        Method mGetCount = nativeRenderer.getClass().getMethod("getPageCount");
                        Method mOpenPage = nativeRenderer.getClass().getMethod("openPage", int.class);
                        int total = Math.min((int) mGetCount.invoke(nativeRenderer), MAX_PDF_RENDER_PAGES);
                        for (int i = 0; i < total; i++) {
                            if (seq != docLoadSeq) return;
                            Object page = mOpenPage.invoke(nativeRenderer, i);
                            try {
                                List<?> contents = (List<?>) page.getClass().getMethod("getTextContents").invoke(page);
                                StringBuilder pt = new StringBuilder();
                                if (contents != null) { for (Object c : contents) { Object t = c.getClass().getMethod("getText").invoke(c); if (t != null) pt.append(t.toString()).append("\n"); } }
                                extractedPages.add(pt.toString().trim()); gotNativeText = true;
                            } finally { if (page instanceof AutoCloseable) ((AutoCloseable) page).close(); }
                        }
                    }
                } catch (Throwable ignored) {}
                finally { try { if (nativeRenderer instanceof AutoCloseable) ((AutoCloseable) nativeRenderer).close(); } catch (Throwable ignored) {} }

                StringBuilder html = new StringBuilder();
                html.append("<html><head><meta name=\"viewport\" content=\"width=820, user-scalable=yes\"><style>");
                html.append("body{background:#525659;margin:0;padding:84px 0 0 0;text-align:center;font-family:sans-serif;} ");
                html.append(".pdf-page{position:relative;display:block;width:100%;margin:0 0 10px 0;background:#fff;} ");
                html.append(".pdf-page img{width:100%;height:auto;display:block;} ");
                html.append(".hl-layer{position:absolute;top:0;left:0;width:100%;height:100%;pointer-events:none;overflow:hidden;} ");
                html.append(".pdf-hl{position:absolute;background:rgba(255,214,10,0.48);border-radius:2px;box-sizing:border-box;} ");
                html.append(".pdf-hl.active{background:rgba(255,149,0,0.72);outline:2px solid #FF3B30;} ");
                html.append(".pdf-badge{position:absolute;top:10px;right:10px;background:#FF9500;color:#fff;font-size:14px;font-weight:bold;padding:6px 12px;border-radius:20px;box-shadow:0 2px 8px rgba(0,0,0,0.4);} ");
                html.append(".pdf-badge.active{background:#FF3B30;transform:scale(1.08);} ");
                html.append(".pnum{color:#D1D1D6;font-size:13px;margin:0 0 10px 0;} ");
                html.append("</style><script>");
                html.append("function clearPdfHighlights(){var ls=document.getElementsByClassName('hl-layer');for(var i=0;i<ls.length;i++)ls[i].innerHTML='';}");
                html.append("function applyPdfHighlights(arr){clearPdfHighlights();for(var k=0;k<arr.length;k++){var m=arr[k],ly=document.getElementById('hl-'+m.p);if(!ly)continue;var d=document.createElement('div');d.setAttribute('data-idx',m.i);if(m.b){d.className='pdf-badge';d.textContent=m.c+' match'+(m.c>1?'es':'');}else{d.className='pdf-hl';d.style.left=m.l+'%';d.style.top=m.t+'%';d.style.width=m.w+'%';d.style.height=m.h+'%';}ly.appendChild(d);}}");
                html.append("function focusPdfMatch(idx){var old=document.querySelectorAll('.active');for(var i=0;i<old.length;i++)old[i].classList.remove('active');var els=document.querySelectorAll('[data-idx=\"'+idx+'\"]');for(var j=0;j<els.length;j++){els[j].classList.add('active');if(j===0)els[j].scrollIntoView({behavior:'smooth',block:'center'});}}");
                html.append("</script></head><body>");

                int totalPages = 0;
                try (ParcelFileDescriptor pfd = ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer renderer = new PdfRenderer(pfd)) {
                    totalPages = renderer.getPageCount(); int limit = Math.min(totalPages, MAX_PDF_RENDER_PAGES);
                    float scale = limit <= 25 ? 2.0f : (limit <= 70 ? 1.5f : 1.15f);
                    for (int i = 0; i < limit; i++) {
                        if (seq != docLoadSeq) return;
                        try (PdfRenderer.Page page = renderer.openPage(i)) {
                            int bw = Math.max(1, (int) (page.getWidth() * scale)); int bh = Math.max(1, (int) (page.getHeight() * scale));
                            if (bw > 1400) { float r = 1400f / bw; bw = 1400; bh = Math.max(1, (int) (bh * r)); }
                            Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                            new Canvas(bmp).drawColor(Color.WHITE);
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                            File imgFile = new File(pdfCacheDir, "p_" + i + ".jpg");
                            try (FileOutputStream fos = new FileOutputStream(imgFile)) { bmp.compress(Bitmap.CompressFormat.JPEG, 85, fos); }
                            bmp.recycle();
                            html.append("<div class=\"pdf-page\" id=\"pdf-p-").append(i).append("\"><img loading=\"lazy\" src=\"p_").append(i).append(".jpg\"/><div class=\"hl-layer\" id=\"hl-").append(i).append("\"></div></div><div class=\"pnum\">Page ").append(i + 1).append(" / ").append(totalPages).append("</div>");
                        }
                    }
                    if (totalPages > MAX_PDF_RENDER_PAGES) html.append("<div class=\"pnum\">Showing first ").append(MAX_PDF_RENDER_PAGES).append(" of ").append(totalPages).append(" pages.</div>");
                }
                html.append("</body></html>");

                StringBuilder fullText = new StringBuilder();
                if (gotNativeText && !extractedPages.isEmpty()) {
                    for (int i = 0; i < extractedPages.size(); i++) {
                        if (!extractedPages.get(i).isEmpty()) fullText.append("--- Page ").append(i + 1).append(" ---\n").append(extractedPages.get(i)).append("\n\n");
                    }
                } else {
                    String fb = extractPdfTextFallback(rawBaos.toByteArray());
                    if (!fb.isEmpty()) { fullText.append(fb); extractedPages.clear(); extractedPages.add(fb); }
                }
                if (fullText.length() == 0) fullText.append("PDF loaded (" + totalPages + " pages).\n\nNo selectable text layer was found (this PDF may be scanned images). Switch to PDF View to read all pages.");

                final String finalHtml = html.toString(), extractedAll = fullText.toString().trim();
                final List<String> finalPages = extractedPages;
                runOnUiThread(() -> {
                    if (seq != docLoadSeq) return;
                    pdfPageTexts.clear(); pdfPageTexts.addAll(finalPages);
                    rawDocText = extractedAll; lowerDocText = rawDocText.toLowerCase(); finalSpannableDoc = new SpannableStringBuilder(rawDocText); finalHtmlDoc = finalHtml;
                    tvDocContent.setText(finalSpannableDoc);
                    wvDocContent.loadDataWithBaseURL(getWebBaseUrl(), finalHtmlDoc, "text/html", "UTF-8", null);
                    if (searchBarContainer.getVisibility() == View.VISIBLE && etSearch.getText().length() > 0) searchHandler.postDelayed(() -> performSearch(etSearch.getText().toString()), 400);
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    if (seq != docLoadSeq) return;
                    isLoadedPdf = false; isPdfModeActive = false; wvDocContent.setVisibility(View.GONE); scrollDocContent.setVisibility(View.VISIBLE); fastScrollTrack.setVisibility(View.VISIBLE);
                    Toast.makeText(getApplicationContext(), "Unable to open PDF (may be password-protected or damaged)", Toast.LENGTH_SHORT).show();
                    rawDocText = "Unable to open PDF file.\n\nThis PDF may be password-protected or corrupted."; lowerDocText = rawDocText.toLowerCase(); finalSpannableDoc = new SpannableStringBuilder(rawDocText); tvDocContent.setText(finalSpannableDoc);
                });
            }
        });
    }

    private void readDocumentUri(Uri uri) {
        final int seq = ++docLoadSeq; pdfSearchSeq++; isLoadedPdf = false; pdfMatchCount = 0; pdfCurrentMatchIdx = -1;
        try {
            String fileName = "Document Loaded";
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) { if (cursor != null && cursor.moveToFirst()) { int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (idx != -1) { String dn = cursor.getString(idx); if (dn != null && !dn.trim().isEmpty()) fileName = dn; } } } catch (Exception ignored) {}
            if ("Document Loaded".equals(fileName)) { try { String path = Uri.decode(uri.getPath() != null ? uri.getPath() : uri.toString()); int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf(':')); if (slash != -1 && slash + 1 < path.length()) fileName = path.substring(slash + 1); } catch (Exception ignored) {} }
            tvDocTitle.setText(fileName);

            String lowerName = fileName.toLowerCase(); String mime = ""; try { String m = getContentResolver().getType(uri); if (m != null) mime = m.toLowerCase(); } catch (Exception ignored) {}
            boolean isPdf = lowerName.endsWith(".pdf") || "application/pdf".equals(mime);
            if (!isPdf) {
                try (InputStream headIs = getContentResolver().openInputStream(uri)) { if (headIs != null) { byte[] hdr = new byte[5]; if (headIs.read(hdr) == 5 && "%PDF-".equals(new String(hdr, StandardCharsets.US_ASCII))) isPdf = true; } } catch (Throwable ignored) {}
            }
            if (isPdf) { loadPdfDocument(uri, fileName, seq); return; }

            InputStream is = getContentResolver().openInputStream(uri); if (is == null) return;
            if (lowerName.endsWith(".ppt") || lowerName.endsWith(".pptx") || lowerName.endsWith(".xls") || lowerName.endsWith(".xlsx") || lowerName.endsWith(".png") || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") || lowerName.endsWith(".webp") || lowerName.endsWith(".gif") || lowerName.endsWith(".mp3") || lowerName.endsWith(".mp4") || lowerName.endsWith(".mkv") || lowerName.endsWith(".zip") || lowerName.endsWith(".rar") || lowerName.endsWith(".7z") || lowerName.endsWith(".apk") || lowerName.endsWith(".exe") || lowerName.endsWith(".bin")) {
                setCodeTextStyle(false);
                rawDocText = "File Not Supported.\n\nOWN Doc Reader supports PDF (.pdf), Word (.doc, .docx), Verilog/SystemVerilog (.v, .sv, .vh, .svh), and plain text files.\n\nThe file you selected (" + fileName + ") is not a supported document format.";
                lowerDocText = rawDocText.toLowerCase(); finalSpannableDoc = new SpannableStringBuilder(rawDocText); tvDocContent.setText(finalSpannableDoc); finalHtmlDoc = ""; wvDocContent.loadDataWithBaseURL(null, "", "text/html", "UTF-8", null); is.close(); return;
            }

            boolean isVerilog = lowerName.endsWith(".v") || lowerName.endsWith(".sv") || lowerName.endsWith(".vh") || lowerName.endsWith(".svh");
            if (isVerilog) {
                StringBuilder codeBuilder = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                    String line; boolean first = true;
                    while ((line = reader.readLine()) != null) { if (first && line.startsWith("\uFEFF")) line = line.substring(1); first = false; codeBuilder.append(line.replace("\t", "    ").replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\r]", "")).append("\n"); if (codeBuilder.length() > 2000000) break; }
                }
                setCodeTextStyle(true);
                String code = codeBuilder.length() > 0 ? codeBuilder.toString() : "// Empty Verilog/SystemVerilog file.";
                rawDocText = code; lowerDocText = rawDocText.toLowerCase(); finalSpannableDoc = highlightVerilog(code); finalHtmlDoc = buildVerilogHtml(code, fileName);
                tvDocContent.setText(finalSpannableDoc); if (searchBarContainer.getVisibility() == View.VISIBLE) performSearch(etSearch.getText().toString());
                if (isPdfModeActive) wvDocContent.loadDataWithBaseURL(null, finalHtmlDoc, "text/html", "UTF-8", null);
                return;
            }

            setCodeTextStyle(false);
            StringBuilder extractedText = new StringBuilder(); boolean isDocx = false;
            StringBuilder docXmlBuilder = new StringBuilder(); StringBuilder relsXmlBuilder = new StringBuilder();
            java.util.Map<String, String> base64MediaMap = new java.util.HashMap<>(); java.util.Map<String, Bitmap> mediaMap = new java.util.HashMap<>();

            try (ZipInputStream zis = new ZipInputStream(is)) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    String name = entry.getName();
                    if ("word/document.xml".equals(name)) { isDocx = true; BufferedReader reader = new BufferedReader(new InputStreamReader(zis, StandardCharsets.UTF_8)); String line; while ((line = reader.readLine()) != null) docXmlBuilder.append(line);
                    } else if ("word/_rels/document.xml.rels".equals(name)) { BufferedReader reader = new BufferedReader(new InputStreamReader(zis, StandardCharsets.UTF_8)); String line; while ((line = reader.readLine()) != null) relsXmlBuilder.append(line);
                    } else if (name.startsWith("word/media/")) {
                        try {
                            ByteArrayOutputStream baos = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int count; while ((count = zis.read(buffer)) != -1) baos.write(buffer, 0, count); byte[] bytes = baos.toByteArray();
                            base64MediaMap.put(name, android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP));
                            BitmapFactory.Options opts = new BitmapFactory.Options(); opts.inJustDecodeBounds = true; BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
                            opts.inSampleSize = calculateInSampleSize(opts, 1200, 1200); opts.inJustDecodeBounds = false; Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts); if (bmp != null) mediaMap.put(name, bmp);
                        } catch (Throwable ignored) {}
                    }
                }
            } catch (Exception ignored) {}

            String docXml = docXmlBuilder.toString();
            if (isDocx && !docXml.isEmpty()) {
                java.util.Map<String, String> relMap = new java.util.HashMap<>();
                Matcher mRel = Pattern.compile("Id=\"(rId\\d+)\"[^>]*Target=\"([^\"]+)\"").matcher(relsXmlBuilder.toString());
                while (mRel.find()) { String rId = mRel.group(1); String target = mRel.group(2); if (target.startsWith("/")) target = target.substring(1); if (!target.startsWith("word/")) target = "word/" + target; relMap.put(rId, target); }

                StringBuilder html = new StringBuilder();
                html.append("<html><head><meta name=\"viewport\" content=\"width=820, user-scalable=yes\">");
                html.append("<style>body { background: #FFFFFF; margin: 0; padding: 86px 0 0 0; font-family: 'Times New Roman', serif; display: block; } ");
                html.append(".a4-page { background: #FFFFFF; width: 100%; min-height: 100vh; padding: 28px 40px 48px 40px; box-sizing: border-box; color: #000000; line-height: 1.6; word-wrap: break-word; overflow: visible; text-align: left; } ");
                html.append("p { margin: 6px 0; } img { max-width: 100%; height: auto; display: block; margin: 10px 0; } a { color: #4A90E2; text-decoration: none; } ");
                html.append("</style></head><body><div class=\"a4-page\">");

                String[] htmlParagraphs = docXml.split("</w:p>");
                for (String p : htmlParagraphs) {
                    if (!p.contains("<w:p ") && !p.contains("<w:p>")) continue;
                    String align = "left"; if (p.contains("w:val=\"center\"")) align = "center"; else if (p.contains("w:val=\"right\"") || p.contains("w:val=\"end\"")) align = "right"; else if (p.contains("w:val=\"both\"")) align = "justify";
                    int ilvl = 0; Matcher mIlvl = Pattern.compile("w:ilvl w:val=\"(\\d+)\"").matcher(p); if (mIlvl.find()) ilvl = Integer.parseInt(mIlvl.group(1));
                    boolean isList = p.contains("<w:numPr>"); boolean isHeading = p.contains("w:val=\"Heading"); boolean isBorder = p.contains("<w:pBdr>") && p.contains("<w:bottom ");
                    String pStyle = "text-align:" + align + "; "; if (ilvl > 0) pStyle += "margin-left:" + (ilvl * 30) + "px; "; else if (isList) pStyle += "margin-left:20px; ";
                    if (isBorder) pStyle += "border-bottom:1px solid #CCCCCC; padding-bottom:8px; margin-bottom:8px; ";
                    html.append("<p style=\"").append(pStyle).append("\">");
                    if (isList) { String bullet = "&#8226;"; if (ilvl == 1) bullet = "&#9675;"; else if (ilvl == 2) bullet = "&#9642;"; html.append("<span style=\"margin-left:-20px; display:inline-block; width:20px;\">").append(bullet).append(" </span>"); }
                    String[] htmlRuns = p.split("</w:r>");
                    for (String r : htmlRuns) {
                        if (!r.contains("<w:r ") && !r.contains("<w:r>")) continue;
                        boolean b = r.contains("<w:b/>") || r.contains("<w:b "); boolean i = r.contains("<w:i/>") || r.contains("<w:i "); boolean u = r.contains("<w:u ");
                        String color = ""; Matcher mC = Pattern.compile("w:color w:val=\"([0-9a-fA-F]{6})\"").matcher(r); if (mC.find()) color = "#" + mC.group(1);
                        String sz = ""; Matcher mSz = Pattern.compile("w:sz w:val=\"(\\d+)\"").matcher(r); if (mSz.find()) { int pt = Integer.parseInt(mSz.group(1)) / 2; sz = pt + "pt"; }
                        if (isHeading) { b = true; sz = "16pt"; }
                        Matcher mImg = Pattern.compile("r:(?:embed|id)=\"(rId\\d+)\"").matcher(r);
                        if (mImg.find()) { String target = relMap.get(mImg.group(1)); if (target != null && base64MediaMap.containsKey(target)) html.append("<img src=\"data:image/png;base64,").append(base64MediaMap.get(target)).append("\"/>"); }
                        Matcher mT = Pattern.compile("<w:t(?: [^>]+)?>(.*?)</w:t>").matcher(r); StringBuilder text = new StringBuilder();
                        while (mT.find()) text.append(mT.group(1).replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace(" ", "&nbsp;"));
                        if (text.length() > 0) {
                            String rStyle = ""; if (!color.isEmpty()) rStyle += "color:" + color + "; "; if (!sz.isEmpty()) rStyle += "font-size:" + sz + "; ";
                            if (b) html.append("<b>"); if (i) html.append("<i>"); if (u) html.append("<u>"); if (!rStyle.isEmpty()) html.append("<span style=\"").append(rStyle).append("\">");
                            html.append(text.toString());
                            if (!rStyle.isEmpty()) html.append("</span>"); if (u) html.append("</u>"); if (i) html.append("</i>"); if (b) html.append("</b>");
                        }
                    }
                    html.append("</p>");
                }
                html.append("</div></body></html>");
                finalHtmlDoc = html.toString();

                SpannableStringBuilder ssb = new SpannableStringBuilder(); Matcher m = Pattern.compile("<[^>]+>|[^<]+").matcher(docXml);
                boolean b=false, i=false, u=false, h=false, bul=false, inT=false; int rStart = -1, pStart = 0, linkStart = -1; String linkUrl = null; android.text.Layout.Alignment pAlign = null;
                int screenW = getResources().getDisplayMetrics().widthPixels - 80; if (screenW < 100) screenW = 800; int curTextColor = tvDocContent.getCurrentTextColor();
                while (m.find()) {
                    String t = m.group();
                    if (t.startsWith("<")) {
                        if (t.startsWith("<w:p ") || t.equals("<w:p>")) { pStart = ssb.length(); h = false; bul = false; pAlign = null; }
                        else if (t.equals("</w:p>")) { if (ssb.length() > 0 && ssb.charAt(ssb.length()-1) != '\n') ssb.append("\n"); if (pStart < ssb.length()) { if (h) { ssb.setSpan(new RelativeSizeSpan(1.4f), pStart, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); ssb.setSpan(new StyleSpan(Typeface.BOLD), pStart, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); } if (bul) { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ssb.setSpan(new BulletSpan(40, curTextColor), pStart, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); else ssb.setSpan(new BulletSpan(40), pStart, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); } if (pAlign != null) ssb.setSpan(new AlignmentSpan.Standard(pAlign), pStart, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); } }
                        else if (t.startsWith("<w:jc ")) { if (t.contains("val=\"center\"")) pAlign = android.text.Layout.Alignment.ALIGN_CENTER; else if (t.contains("val=\"right\"") || t.contains("val=\"end\"")) pAlign = android.text.Layout.Alignment.ALIGN_OPPOSITE; else if (t.contains("val=\"both\"")) pAlign = android.text.Layout.Alignment.ALIGN_NORMAL; }
                        else if (t.startsWith("<w:r ") || t.equals("<w:r>")) { b = false; i = false; u = false; rStart = ssb.length(); }
                        else if (t.equals("</w:r>")) { if (rStart >= 0 && rStart < ssb.length()) { if (b) ssb.setSpan(new StyleSpan(Typeface.BOLD), rStart, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); if (i) ssb.setSpan(new StyleSpan(Typeface.ITALIC), rStart, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); if (u) ssb.setSpan(new UnderlineSpan(), rStart, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); } rStart = -1; }
                        else if (t.startsWith("<w:b/>") || (t.startsWith("<w:b ") && !t.contains("val=\"0\"") && !t.contains("val=\"false\""))) b = true;
                        else if (t.startsWith("<w:i/>") || (t.startsWith("<w:i ") && !t.contains("val=\"0\"") && !t.contains("val=\"false\""))) i = true;
                        else if (t.startsWith("<w:u ") || t.startsWith("<w:u/>")) { if (!t.contains("val=\"none\"")) u = true; }
                        else if (t.contains("w:val=\"Heading")) h = true; else if (t.startsWith("<w:numPr")) bul = true;
                        else if (t.startsWith("<w:hyperlink ") && t.contains("r:id=")) { Matcher hm = Pattern.compile("r:id=\"(rId\\d+)\"").matcher(t); if (hm.find()) { linkUrl = relMap.get(hm.group(1)); linkStart = ssb.length(); } }
                        else if (t.equals("</w:hyperlink>")) { if (linkUrl != null && linkStart >= 0 && linkStart < ssb.length()) { ssb.setSpan(new URLSpan(linkUrl), linkStart, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); ssb.setSpan(new ForegroundColorSpan(Color.parseColor("#4A90E2")), linkStart, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); } linkUrl = null; linkStart = -1; }
                        else if (t.startsWith("<a:blip") || t.startsWith("<v:imagedata")) {
                            Matcher im = Pattern.compile("r:(?:embed|id)=\"(rId\\d+)\"").matcher(t);
                            if (im.find()) { String target = relMap.get(im.group(1)); if (target != null && mediaMap.containsKey(target)) { Bitmap bmp = mediaMap.get(target); if (bmp != null) { try { float ratio = (float) bmp.getHeight() / bmp.getWidth(); int hh = (int) (screenW * ratio); if (hh > 4000) { hh = 4000; screenW = (int) (hh / ratio); } Bitmap scaled = Bitmap.createScaledBitmap(bmp, screenW, hh, true); ssb.append("\n\n\uFFFC\n\n"); ssb.setSpan(new ImageSpan(DocReaderActivity.this, scaled, android.text.style.DynamicDrawableSpan.ALIGN_BOTTOM), ssb.length() - 3, ssb.length() - 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); } catch (Throwable ignored) {} } } }
                        }
                        else if (t.startsWith("<w:t>") || t.startsWith("<w:t ")) inT = true; else if (t.equals("</w:t>")) inT = false; else if (t.startsWith("<w:br") || t.startsWith("<w:cr")) ssb.append("\n"); else if (t.startsWith("<w:tab")) ssb.append("\t\t\t\t");
                    } else if (inT) { ssb.append(t.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")); }
                }
                while(ssb.length() > 0 && ssb.charAt(ssb.length()-1) == '\n') ssb.delete(ssb.length()-1, ssb.length());
                finalSpannableDoc = ssb; rawDocText = finalSpannableDoc.toString(); lowerDocText = rawDocText.toLowerCase();

            } else {
                extractedText.setLength(0); InputStream fallbackIs = getContentResolver().openInputStream(uri);
                if (fallbackIs != null) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(fallbackIs, StandardCharsets.UTF_8)); String line; boolean isBinaryGarbage = false;
                    while ((line = reader.readLine()) != null) { if (line.indexOf(0) != -1 || line.length() > 50000) { isBinaryGarbage = true; break; } String cleanLine = line.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\r]", ""); extractedText.append(cleanLine).append("\n"); if (extractedText.length() > 2000000) break; }
                    fallbackIs.close(); if (isBinaryGarbage) { extractedText.setLength(0); extractedText.append("File Not Supported (Binary/Media Content Detected).\n\nThis file appears to contain unsupported binary data rather than readable document text."); }
                }
                rawDocText = extractedText.length() > 0 ? extractedText.toString().trim() : "Unable to parse file text. The file may be empty or unsupported."; lowerDocText = rawDocText.toLowerCase(); finalSpannableDoc = new SpannableStringBuilder(rawDocText);
                finalHtmlDoc = ""; wvDocContent.loadDataWithBaseURL(null, "", "text/html", "UTF-8", null);
            }

            tvDocContent.setText(finalSpannableDoc); if (searchBarContainer.getVisibility() == View.VISIBLE) performSearch(etSearch.getText().toString());
            if (isPdfModeActive) { wvDocContent.loadDataWithBaseURL(null, finalHtmlDoc, "text/html", "UTF-8", null); }
        } catch (Throwable t) { Toast.makeText(getApplicationContext(), "Error reading file", Toast.LENGTH_SHORT).show(); rawDocText = "File Not Supported or Damaged.\n\nUnable to open this file format inside OWN Doc Reader."; lowerDocText = rawDocText.toLowerCase(); finalSpannableDoc = new SpannableStringBuilder(rawDocText); tvDocContent.setText(finalSpannableDoc); }
    }
}