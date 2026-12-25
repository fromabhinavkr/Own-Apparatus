package com.abhinav.ownapp;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressWarnings("all")
@SuppressLint({"SetTextI18n", "SpellCheckingInspection", "ClickableViewAccessibility", "DrawAllocation"})
public class StickerMakerActivity extends AppCompatActivity {
    private static final int MODE_STATIC = 0, MODE_ANIMATED = 1, MODE_VOICE = 2;

    private LinearLayout btnAddWA, packSelectorContainer, mainStickerCard, packModeContainer, tabStaticPacks, tabAnimatedPacks, tabVoicePacks;
    private TextView tvSubtitle, tvStatusText, tvPackTypeBadge, tvStaticMode, tvAnimMode, tvVoiceMode;
    private FrameLayout iconStaticMode, iconAnimMode, iconVoiceMode, btnPackOptions;
    private View statusDot;
    private EditText etTitle;
    private GridLayout stickerGrid;
    private HorizontalScrollView packScrollView;

    private int stickerCount = 0, bgColor, textColor, cardColor, panelColor, accentColor, subTextColor, glassBorderColor;
    private boolean isDarkTheme, isSwitchingPack = false;
    private SharedPreferences prefs;
    private String deviceId, currentPackId;
    private int staticPackCount = 3, animPackCount = 1, voicePackCount = 1, packMode = MODE_STATIC;

    // Grid playback & optional custom sound picker for Voice Video Stickers
    private MediaPlayer activeGridPlayer;
    private String activePlayingSoundPath = null;
    private java.util.function.Consumer<Uri> pendingCustomSoundCallback;

    private final ActivityResultLauncher<Intent> pickMediaLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getData();
                    if (uri != null) {
                        if (packMode == MODE_ANIMATED || packMode == MODE_VOICE) {
                            boolean withSound = (packMode == MODE_VOICE);
                            if (isGifFile(uri)) showGifTrimStudio(uri, withSound); else showVideoTrimStudio(uri, withSound);
                        } else showVisualCropStudio(uri);
                    }
                }
            });

    private final ActivityResultLauncher<Intent> pickCustomSoundLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null && result.getData().getData() != null && pendingCustomSoundCallback != null)
                    pendingCustomSoundCallback.accept(result.getData().getData());
            });

    private final ActivityResultLauncher<Intent> addStickerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_CANCELED && result.getData() != null) {
                    String err = result.getData().getStringExtra("validation_error");
                    if (err != null && !err.trim().isEmpty()) {
                        AlertDialog d = new AlertDialog.Builder(this, R.style.ModernDialogStyle)
                                .setTitle("WhatsApp Validation Error").setMessage(err).setPositiveButton("OK", null).create();
                        applyGlassDialogStyle(d); d.show();
                    }
                } else if (result.getResultCode() == Activity.RESULT_OK) {
                    Toast.makeText(this, "Successfully added to WhatsApp!", Toast.LENGTH_SHORT).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sticker_maker);
        prefs = getSharedPreferences(SnakeWidget.PREFS_NAME, MODE_PRIVATE);

        int themeState = prefs.getInt("app_theme_state", -1);
        if (themeState == -1) themeState = prefs.getBoolean(SnakeWidget.PREF_IS_DARK, true) ? 1 : 0;
        isDarkTheme = (themeState != 0);

        if (themeState == 0) { bgColor = Color.parseColor("#FFFFFF"); cardColor = Color.parseColor("#F3F4F6"); panelColor = Color.parseColor("#E5E7EB"); textColor = Color.parseColor("#1C1C1E"); subTextColor = Color.parseColor("#6B7280"); accentColor = Color.parseColor("#34C759"); glassBorderColor = Color.parseColor("#D1D1D6"); }
        else if (themeState == 1) { bgColor = Color.parseColor("#1C1C1E"); cardColor = Color.parseColor("#2C2C2E"); panelColor = Color.parseColor("#3A3A3C"); textColor = Color.WHITE; subTextColor = Color.parseColor("#8E8E93"); accentColor = Color.parseColor("#32D74B"); glassBorderColor = Color.parseColor("#33FFFFFF"); }
        else { bgColor = Color.parseColor("#000000"); cardColor = Color.parseColor("#111827"); panelColor = Color.parseColor("#1F2937"); textColor = Color.WHITE; subTextColor = Color.parseColor("#9CA3AF"); accentColor = Color.parseColor("#A3E635"); glassBorderColor = Color.parseColor("#33FFFFFF"); }

        findViewById(R.id.stickerMakerRoot).setBackgroundColor(bgColor);
        packModeContainer = findViewById(R.id.packModeContainer);
        tabStaticPacks = findViewById(R.id.tabStaticPacks); tabAnimatedPacks = findViewById(R.id.tabAnimatedPacks); tabVoicePacks = findViewById(R.id.tabVoicePacks);
        iconStaticMode = findViewById(R.id.iconStaticMode); iconAnimMode = findViewById(R.id.iconAnimMode); iconVoiceMode = findViewById(R.id.iconVoiceMode);
        tvStaticMode = findViewById(R.id.tvStaticMode); tvAnimMode = findViewById(R.id.tvAnimMode); tvVoiceMode = findViewById(R.id.tvVoiceMode);
        etTitle = findViewById(R.id.etStickerTitle); tvPackTypeBadge = findViewById(R.id.tvPackTypeBadge);
        tvSubtitle = findViewById(R.id.tvStickerSubtitle); tvStatusText = findViewById(R.id.tvStatusText); statusDot = findViewById(R.id.statusDot);
        mainStickerCard = findViewById(R.id.mainStickerCard); stickerGrid = findViewById(R.id.stickerGrid);
        packSelectorContainer = findViewById(R.id.packSelectorContainer); packScrollView = findViewById(R.id.packScrollView);
        btnPackOptions = findViewById(R.id.btnPackOptions); btnAddWA = findViewById(R.id.btnAddWhatsApp);

        GradientDrawable gdMainCard = new GradientDrawable(); gdMainCard.setColor(cardColor); gdMainCard.setCornerRadius(60f); mainStickerCard.setBackground(gdMainCard);
        GradientDrawable gdModeBar = new GradientDrawable(); gdModeBar.setColor(cardColor); gdModeBar.setCornerRadius(100f); gdModeBar.setStroke(2, glassBorderColor); packModeContainer.setBackground(gdModeBar);

        etTitle.setTextColor(textColor); etTitle.setHintTextColor(subTextColor); tvSubtitle.setTextColor(subTextColor);
        btnPackOptions.removeAllViews(); btnPackOptions.addView(new StickerIconView(this, StickerIconView.ICON_TRASH, subTextColor));
        GradientDrawable gdDots = new GradientDrawable(); gdDots.setColor(panelColor); gdDots.setShape(GradientDrawable.OVAL); btnPackOptions.setBackground(gdDots);
        btnPackOptions.setOnClickListener(v -> showDeletePackDialog());

        setupBottomButton(btnAddWA, StickerIconView.ICON_SEND, "Add to WhatsApp", accentColor, isDarkTheme ? Color.BLACK : Color.WHITE);

        deviceId = prefs.getString("device_sticker_id", "");
        if (deviceId.isEmpty()) {
            deviceId = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            prefs.edit().putString("device_sticker_id", deviceId).apply();
            int count = prefs.getInt("static_pack_count", 3);
            for (int i = 1; i <= count; i++) {
                String oldId = "ownphoto_pack_" + i, newId = "ownpack_" + deviceId + "_" + i;
                File oldDir = new File(getFilesDir(), "stickers/" + oldId), newDir = new File(getFilesDir(), "stickers/" + newId);
                if (oldDir.exists()) oldDir.renameTo(newDir);
                prefs.edit().putString("pack_name_" + newId, prefs.getString("pack_name_" + oldId, "")).putInt("sticker_version_" + newId, prefs.getInt("sticker_version_" + oldId, 3)).remove("pack_name_" + oldId).remove("sticker_version_" + oldId).apply();
            }
        }

        staticPackCount = prefs.getInt("static_pack_count", 3);
        animPackCount = prefs.getInt("anim_pack_count", 0);
        if (animPackCount < 1) {
            animPackCount = 1; String firstAnimId = "ownanim_" + deviceId + "_1";
            prefs.edit().putInt("anim_pack_count", 1).putBoolean("is_animated_" + firstAnimId, true).putString("pack_name_" + firstAnimId, "Anim Pack 1").apply();
        }
        voicePackCount = prefs.getInt("voice_pack_count", 0);
        if (voicePackCount < 1) {
            voicePackCount = 1; String firstVoiceId = "ownvoice_" + deviceId + "_1";
            prefs.edit().putInt("voice_pack_count", 1).putBoolean("is_voice_" + firstVoiceId, true).putBoolean("is_animated_" + firstVoiceId, true).putString("pack_name_" + firstVoiceId, "Voice Pack 1").apply();
        }

        tabStaticPacks.setOnClickListener(v -> setPackMode(MODE_STATIC));
        tabAnimatedPacks.setOnClickListener(v -> setPackMode(MODE_ANIMATED));
        tabVoicePacks.setOnClickListener(v -> setPackMode(MODE_VOICE));

        updateModeSwitcherUI(); refreshPackTabBar(); switchPack(getPackId(1));

        etTitle.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (isSwitchingPack) return;
                prefs.edit().putString("pack_name_" + currentPackId, s.toString().trim()).apply();
                refreshPackTabBarWithoutRebuilding();
            }
        });

        btnAddWA.setOnClickListener(v -> {
            if (stickerCount < 3) return;
            File packDir = new File(getFilesDir(), "stickers/" + currentPackId);
            if (packMode == MODE_VOICE) {
                btnAddWA.setEnabled(false); btnAddWA.setAlpha(0.6f);
                Toast.makeText(this, "Preparing voice stickers for WhatsApp...", Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    migrateLegacyM4aToOpusInPack(packDir);
                    runOnUiThread(() -> { btnAddWA.setEnabled(true); btnAddWA.setAlpha(1.0f); launchWhatsAppPackImport(packDir); });
                }).start();
            } else {
                launchWhatsAppPackImport(packDir);
            }
        });
    }

    private void launchWhatsAppPackImport(File packDir) {
        String currentName = prefs.getString("pack_name_" + currentPackId, "");
        if (currentName.trim().isEmpty()) currentName = getDefaultPackPrefix() + currentPackId.substring(currentPackId.lastIndexOf("_") + 1);
        ensureValidTrayIcon(packDir);
        int currentVersion = prefs.getInt("sticker_version_" + currentPackId, 3);
        boolean isAnimOrVoice = (packMode == MODE_ANIMATED || packMode == MODE_VOICE);
        prefs.edit().putInt("sticker_version_" + currentPackId, currentVersion + 1)
                .putBoolean("is_animated_" + currentPackId, isAnimOrVoice)
                .putBoolean("is_voice_" + currentPackId, packMode == MODE_VOICE).apply();

        Intent intent = new Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK");
        intent.putExtra("sticker_pack_id", currentPackId);
        intent.putExtra("sticker_pack_authority", StickerContentProvider.AUTHORITY);
        intent.putExtra("sticker_pack_name", currentName);
        try { intent.setPackage("com.whatsapp"); addStickerLauncher.launch(intent); }
        catch (ActivityNotFoundException e) {
            try { intent.setPackage("com.whatsapp.w4b"); addStickerLauncher.launch(intent); }
            catch (ActivityNotFoundException e2) { Toast.makeText(this, "WhatsApp is not installed.", Toast.LENGTH_LONG).show(); }
        }
    }

    /** Automatically upgrades any older .m4a sticker sounds in a Voice pack to WhatsApp-recommended gap-free .opus. */
    private void migrateLegacyM4aToOpusInPack(File packDir) {
        if (packDir == null || !packDir.exists() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        File[] m4aFiles = packDir.listFiles((d, name) -> name.endsWith(".m4a") && !name.contains("_tmp"));
        if (m4aFiles == null) return;
        for (File m4a : m4aFiles) {
            String base = m4a.getName().replace(".m4a", "");
            File opusFile = new File(packDir, base + ".opus");
            if (opusFile.exists() && opusFile.length() > 100) { m4a.delete(); continue; }
            File out = extractAndEncodeTrimmedSound(Uri.fromFile(m4a), 0L, 9500L, packDir, base);
            if (out != null && out.getName().endsWith(".opus") && out.exists() && out.length() > 100) m4a.delete();
        }
    }

    @Override protected void onPause() { super.onPause(); stopGridAudioPlayback(); }
    @Override protected void onDestroy() { super.onDestroy(); stopGridAudioPlayback(); }

    private void setPackMode(int newMode) {
        if (packMode == newMode) return;
        stopGridAudioPlayback(); packMode = newMode; updateModeSwitcherUI(); switchPack(getPackId(1));
    }

    private String getDefaultPackPrefix() { return packMode == MODE_VOICE ? "Voice Pack " : (packMode == MODE_ANIMATED ? "Anim Pack " : "Pack "); }

    private void updateModeSwitcherUI() {
        int activeTxt = isDarkTheme ? Color.BLACK : Color.WHITE, inactiveTxt = subTextColor;
        applyModeTabStyle(tabStaticPacks, tvStaticMode, iconStaticMode, StickerIconView.ICON_IMAGE, packMode == MODE_STATIC, activeTxt, inactiveTxt);
        applyModeTabStyle(tabAnimatedPacks, tvAnimMode, iconAnimMode, StickerIconView.ICON_VIDEO, packMode == MODE_ANIMATED, activeTxt, inactiveTxt);
        applyModeTabStyle(tabVoicePacks, tvVoiceMode, iconVoiceMode, StickerIconView.ICON_SPEAKER, packMode == MODE_VOICE, activeTxt, inactiveTxt);
        tvSubtitle.setText(packMode == MODE_VOICE ? "Tap sticker to hear sound • Long press to reorder" : "Long press to reorder sticker");

        if (tvPackTypeBadge != null) {
            GradientDrawable badgeGd = new GradientDrawable(); badgeGd.setCornerRadius(50f); badgeGd.setColor(panelColor); badgeGd.setStroke(2, accentColor);
            tvPackTypeBadge.setBackground(badgeGd); tvPackTypeBadge.setTextColor(accentColor);
            tvPackTypeBadge.setText(packMode == MODE_VOICE ? "VOICE" : (packMode == MODE_ANIMATED ? "ANIMATED" : "STATIC"));
        }
    }

    private void applyModeTabStyle(LinearLayout tab, TextView tv, FrameLayout iconBox, int iconType, boolean active, int activeTxt, int inactiveTxt) {
        GradientDrawable gd = new GradientDrawable(); gd.setCornerRadius(100f); gd.setColor(active ? accentColor : Color.TRANSPARENT);
        tab.setBackground(gd); tv.setTextColor(active ? activeTxt : inactiveTxt);
        iconBox.removeAllViews(); iconBox.addView(new StickerIconView(this, iconType, active ? activeTxt : inactiveTxt));
    }

    private void triggerAddStickerFlow() {
        if (stickerCount >= 30) { Toast.makeText(this, "Pack is full (30 max)!", Toast.LENGTH_SHORT).show(); return; }
        stopGridAudioPlayback();
        Intent intent = new Intent(Intent.ACTION_PICK);
        if (packMode == MODE_VOICE) { intent.setType("*/*"); intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "image/gif"}); }
        else if (packMode == MODE_ANIMATED) { intent.setType("*/*"); intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "image/gif"}); }
        else intent.setType("image/*");
        pickMediaLauncher.launch(intent);
    }

    private void setupBottomButton(LinearLayout layout, int iconType, String text, int bgCol, int txtCol) {
        GradientDrawable gd = new GradientDrawable(); gd.setColor(bgCol); gd.setCornerRadius(100f); layout.setBackground(gd);
        ImageView iconPublish = layout.findViewById(R.id.iconPublish);
        if (iconPublish != null) iconPublish.setColorFilter(txtCol, PorterDuff.Mode.SRC_IN);
        TextView tv = (TextView) layout.getChildAt(1); tv.setText(text); tv.setTextColor(txtCol);
        FrameLayout chevronFrame = (FrameLayout) layout.getChildAt(2); chevronFrame.removeAllViews(); chevronFrame.addView(new StickerIconView(this, StickerIconView.ICON_CHEVRON, txtCol));
    }

    private String getPackId(int index) {
        String prefix = packMode == MODE_VOICE ? "ownvoice_" : (packMode == MODE_ANIMATED ? "ownanim_" : "ownpack_");
        return prefix + deviceId + "_" + index;
    }

    private int getActivePackCount() { return packMode == MODE_VOICE ? voicePackCount : (packMode == MODE_ANIMATED ? animPackCount : staticPackCount); }

    private void setActivePackCount(int count) {
        if (packMode == MODE_VOICE) { voicePackCount = count; prefs.edit().putInt("voice_pack_count", voicePackCount).apply(); }
        else if (packMode == MODE_ANIMATED) { animPackCount = count; prefs.edit().putInt("anim_pack_count", animPackCount).apply(); }
        else { staticPackCount = count; prefs.edit().putInt("static_pack_count", staticPackCount).apply(); }
    }

    private void refreshPackTabBarWithoutRebuilding() {
        try {
            int currentIdx = Integer.parseInt(currentPackId.substring(currentPackId.lastIndexOf("_") + 1)) - 1;
            if (currentIdx >= 0 && currentIdx < packSelectorContainer.getChildCount() - 1) {
                View child = packSelectorContainer.getChildAt(currentIdx);
                if (child instanceof LinearLayout) {
                    TextView tv = (TextView) ((LinearLayout) child).getChildAt(1);
                    String newName = prefs.getString("pack_name_" + currentPackId, "");
                    if (newName.trim().isEmpty()) newName = getDefaultPackPrefix() + (currentIdx + 1);
                    if (newName.length() > 12) newName = newName.substring(0, 12) + "...";
                    tv.setText(newName);
                }
            }
        } catch (Exception ignored) {}
    }

    private void refreshPackTabBar() {
        packSelectorContainer.removeAllViews();
        int count = getActivePackCount();
        for (int i = 1; i <= count; i++) {
            String pId = getPackId(i), realName = prefs.getString("pack_name_" + pId, "");
            if (realName.trim().isEmpty()) realName = getDefaultPackPrefix() + i;
            if (realName.length() > 12) realName = realName.substring(0, 12) + "...";
            LinearLayout tab = createTabButton(realName, pId.equals(currentPackId), false);
            tab.setOnClickListener(v -> switchPack(pId));
            packSelectorContainer.addView(tab);
        }
        LinearLayout btnAddPack = createTabButton("New", false, true);
        btnAddPack.setOnClickListener(v -> {
            int newCount = getActivePackCount() + 1; setActivePackCount(newCount);
            String newId = getPackId(newCount);
            prefs.edit().putString("pack_name_" + newId, getDefaultPackPrefix() + newCount)
                    .putBoolean("is_animated_" + newId, packMode == MODE_ANIMATED || packMode == MODE_VOICE)
                    .putBoolean("is_voice_" + newId, packMode == MODE_VOICE).apply();
            switchPack(newId);
            packScrollView.post(() -> packScrollView.fullScroll(View.FOCUS_RIGHT));
        });
        packSelectorContainer.addView(btnAddPack);
    }

    private LinearLayout createTabButton(String text, boolean isActive, boolean isAddBtn) {
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.HORIZONTAL); layout.setGravity(Gravity.CENTER_VERTICAL); layout.setPadding(35, 0, 45, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT); lp.setMargins(0, 0, 16, 0); layout.setLayoutParams(lp);
        int cBg = isActive ? accentColor : panelColor, cTxt = isActive ? (isDarkTheme ? Color.BLACK : Color.WHITE) : (isAddBtn ? accentColor : subTextColor);
        GradientDrawable gd = new GradientDrawable(); gd.setCornerRadius(100f); gd.setColor(cBg); if (!isActive) gd.setStroke(2, cardColor); layout.setBackground(gd);

        FrameLayout iconFrame = new FrameLayout(this); iconFrame.setLayoutParams(new LinearLayout.LayoutParams(40, 40));
        int iconType = isAddBtn ? StickerIconView.ICON_ADD : (packMode == MODE_VOICE ? StickerIconView.ICON_SPEAKER : (packMode == MODE_ANIMATED ? StickerIconView.ICON_VIDEO : StickerIconView.ICON_PACK));
        iconFrame.addView(new StickerIconView(this, iconType, cTxt)); layout.addView(iconFrame);

        TextView tv = new TextView(this); tv.setText(text); tv.setTextSize(13f); tv.setTypeface(null, Typeface.BOLD); tv.setTextColor(cTxt);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); tLp.setMargins(16, 0, 0, 0); tv.setLayoutParams(tLp); layout.addView(tv);
        return layout;
    }

    private void switchPack(String packId) {
        stopGridAudioPlayback();
        isSwitchingPack = true; currentPackId = packId;
        prefs.edit().putBoolean("is_animated_" + currentPackId, packMode == MODE_ANIMATED || packMode == MODE_VOICE).putBoolean("is_voice_" + currentPackId, packMode == MODE_VOICE).apply();
        refreshPackTabBar();
        String savedName = prefs.getString("pack_name_" + currentPackId, "");
        if (savedName.trim().isEmpty()) {
            try { savedName = getDefaultPackPrefix() + Integer.parseInt(packId.substring(packId.lastIndexOf("_") + 1)); }
            catch (Exception e) { savedName = packMode == MODE_VOICE ? "My Voice Pack" : (packMode == MODE_ANIMATED ? "My Animated Pack" : "My Custom Pack"); }
        }
        etTitle.setText(savedName); loadExistingStickers(); isSwitchingPack = false;
    }

    private void showDeletePackDialog() {
        if (currentPackId.endsWith("_1")) { Toast.makeText(this, "Cannot delete the default pack.", Toast.LENGTH_SHORT).show(); return; }
        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.ModernDialogStyle);
        builder.setTitle("Delete Pack").setMessage("Delete this entire pack and all stickers inside it?").setPositiveButton("DELETE", (dialog, which) -> {
            stopGridAudioPlayback();
            int deleteIdx = Integer.parseInt(currentPackId.substring(currentPackId.lastIndexOf("_") + 1)), total = getActivePackCount();
            deleteDirectory(new File(getFilesDir(), "stickers/" + currentPackId));
            for (int m = deleteIdx + 1; m <= total; m++) {
                String oldId = getPackId(m), newId = getPackId(m - 1);
                new File(getFilesDir(), "stickers/" + oldId).renameTo(new File(getFilesDir(), "stickers/" + newId));
                prefs.edit().putString("pack_name_" + newId, prefs.getString("pack_name_" + oldId, getDefaultPackPrefix() + (m - 1)))
                        .putInt("sticker_version_" + newId, prefs.getInt("sticker_version_" + oldId, 3))
                        .putBoolean("is_animated_" + newId, packMode == MODE_ANIMATED || packMode == MODE_VOICE)
                        .putBoolean("is_voice_" + newId, packMode == MODE_VOICE).apply();
            }
            setActivePackCount(total - 1); switchPack(getPackId(1)); Toast.makeText(this, "Pack deleted", Toast.LENGTH_SHORT).show();
        }).setNegativeButton("CANCEL", null);
        AlertDialog dialog = builder.create(); applyGlassDialogStyle(dialog); dialog.show();
    }

    private void deleteDirectory(File f) { if (f.isDirectory()) { File[] c = f.listFiles(); if (c != null) for (File ch : c) deleteDirectory(ch); } f.delete(); }

    private void loadExistingStickers() {
        File dir = new File(getFilesDir(), "stickers/" + currentPackId);
        if (!dir.exists() && !dir.mkdirs()) return;
        File[] files = dir.listFiles((d, name) -> name.endsWith(".webp") && !name.contains("_tmp") && !name.contains("_thumb") && new File(d, name).length() > 100);
        stickerCount = (files != null) ? files.length : 0;
        updateUI(files);
    }

    private void updateUI(File[] files) {
        stickerGrid.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        int itemMargin = (int) (6 * density), itemSize = (getResources().getDisplayMetrics().widthPixels - (int) (80 * density) - itemMargin * 6) / 3;
        if (stickerCount < 30) addDashedAddButton(itemSize, itemMargin);

        if (files != null) {
            Arrays.sort(files, (f1, f2) -> {
                try { return Integer.compare(Integer.parseInt(f1.getName().replace(".webp", "")), Integer.parseInt(f2.getName().replace(".webp", ""))); }
                catch (NumberFormatException e) { return 0; }
            });
            for (File file : files) {
                File thumbFile = new File(file.getParentFile(), file.getName().replace(".webp", "_thumb.png"));
                Bitmap bmp = thumbFile.exists() ? BitmapFactory.decodeFile(thumbFile.getAbsolutePath()) : BitmapFactory.decodeFile(file.getAbsolutePath());
                addStickerToGrid(file, bmp, itemSize, itemMargin);
            }
        }

        GradientDrawable dotGd = new GradientDrawable(); dotGd.setShape(GradientDrawable.OVAL);
        if (stickerCount < 3) {
            dotGd.setColor(Color.parseColor("#FF3B30")); tvStatusText.setText(stickerCount + " / 3 Stickers (Min)"); tvStatusText.setTextColor(Color.parseColor("#FF3B30"));
            btnAddWA.setAlpha(0.4f); btnAddWA.setEnabled(false);
        } else {
            dotGd.setColor(accentColor);
            String label = packMode == MODE_VOICE ? " Voice Stickers Ready" : (packMode == MODE_ANIMATED ? " Animated Ready" : " Stickers Ready");
            tvStatusText.setText(stickerCount + label); tvStatusText.setTextColor(accentColor);
            btnAddWA.setAlpha(1.0f); btnAddWA.setEnabled(true);
        }
        statusDot.setBackground(dotGd);
    }

    private void addStickerToGrid(File file, Bitmap bitmap, int itemSize, int itemMargin) {
        float density = getResources().getDisplayMetrics().density;
        RelativeLayout frame = new RelativeLayout(this);
        GridLayout.LayoutParams params = new GridLayout.LayoutParams(); params.width = itemSize; params.height = itemSize; params.setMargins(itemMargin, itemMargin, itemMargin, itemMargin); frame.setLayoutParams(params);
        GradientDrawable gd = new GradientDrawable(); gd.setColor(panelColor); gd.setCornerRadius(40f); frame.setBackground(gd);

        ImageView iv = new ImageView(this); boolean animatedLoaded = false;
        if ((packMode == MODE_ANIMATED || packMode == MODE_VOICE) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                Drawable drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)); iv.setImageDrawable(drawable);
                if (drawable instanceof AnimatedImageDrawable) { ((AnimatedImageDrawable) drawable).start(); animatedLoaded = true; }
            } catch (Exception ignored) {}
        }
        if (!animatedLoaded && bitmap != null) iv.setImageBitmap(bitmap);
        int p = (int) (10 * density); iv.setPadding(p, p, p, p); iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        frame.addView(iv, new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (packMode == MODE_ANIMATED) {
            FrameLayout animBadge = createMiniCircleBadge(density, 24, Color.parseColor("#CC111827"), RelativeLayout.ALIGN_PARENT_TOP, RelativeLayout.ALIGN_PARENT_START, 8, 8, 0, 0);
            animBadge.addView(new StickerIconView(this, StickerIconView.ICON_PLAY, accentColor)); frame.addView(animBadge);
        } else if (packMode == MODE_VOICE) {
            File soundFile = findSoundFileForSticker(file);
            boolean hasSound = soundFile != null && soundFile.exists();
            boolean isPlaying = hasSound && soundFile.getAbsolutePath().equals(activePlayingSoundPath);
            // WhatsApp-style top-left speaker badge
            FrameLayout spkBadge = createMiniCircleBadge(density, 28, isPlaying ? accentColor : Color.parseColor("#CC111827"), RelativeLayout.ALIGN_PARENT_TOP, RelativeLayout.ALIGN_PARENT_START, 8, 8, 0, 0);
            int iconType = isPlaying ? StickerIconView.ICON_STOP : (hasSound ? StickerIconView.ICON_SPEAKER : StickerIconView.ICON_MUTE);
            int iconCol = isPlaying ? (isDarkTheme ? Color.BLACK : Color.WHITE) : (hasSound ? accentColor : subTextColor);
            spkBadge.addView(new StickerIconView(this, iconType, iconCol));
            frame.addView(spkBadge);

            frame.setOnClickListener(v -> {
                if (hasSound) toggleGridAudioPlayback(soundFile);
                else Toast.makeText(this, "This sticker has no sound attached.", Toast.LENGTH_SHORT).show();
            });
        }

        FrameLayout trashBtn = createMiniCircleBadge(density, 32, Color.parseColor("#E6111827"), RelativeLayout.ALIGN_PARENT_BOTTOM, RelativeLayout.ALIGN_PARENT_END, 0, 0, 8, 8);
        trashBtn.addView(new StickerIconView(this, StickerIconView.ICON_TRASH, Color.WHITE));
        trashBtn.setOnClickListener(v -> {
            AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.ModernDialogStyle);
            builder.setTitle("Delete Sticker").setMessage("Remove this sticker from the pack?").setPositiveButton("DELETE", (dialog, which) -> {
                stopGridAudioPlayback();
                if (file.delete()) {
                    File thumbFile = new File(file.getParentFile(), file.getName().replace(".webp", "_thumb.png"));
                    if (thumbFile.exists()) thumbFile.delete();
                    File soundFile = findSoundFileForSticker(file);
                    if (soundFile != null && soundFile.exists()) soundFile.delete();
                    ensureValidTrayIcon(file.getParentFile()); loadExistingStickers();
                }
            }).setNegativeButton("CANCEL", null);
            AlertDialog dialog = builder.create(); applyGlassDialogStyle(dialog); dialog.show();
        });
        frame.addView(trashBtn);

        frame.setOnLongClickListener(v -> {
            View.DragShadowBuilder shadow = new View.DragShadowBuilder(v);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) v.startDragAndDrop(null, shadow, file, 0); else v.startDrag(null, shadow, file, 0);
            return true;
        });
        frame.setOnDragListener((v, event) -> {
            if (event.getAction() == DragEvent.ACTION_DRAG_ENTERED) v.setAlpha(0.5f);
            else if (event.getAction() == DragEvent.ACTION_DRAG_EXITED || event.getAction() == DragEvent.ACTION_DRAG_ENDED) v.setAlpha(1.0f);
            else if (event.getAction() == DragEvent.ACTION_DROP) {
                v.setAlpha(1.0f); File draggedFile = (File) event.getLocalState();
                if (draggedFile != null && !draggedFile.equals(file)) swapStickerFiles(draggedFile, file);
            }
            return true;
        });
        stickerGrid.addView(frame);
    }

    private FrameLayout createMiniCircleBadge(float density, int dpSize, int bgCol, int rule1, int rule2, int ml, int mt, int mr, int mb) {
        FrameLayout fl = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable(); g.setColor(bgCol); g.setShape(GradientDrawable.OVAL); g.setStroke(2, glassBorderColor); fl.setBackground(g);
        int px = (int) (dpSize * density);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(px, px); lp.addRule(rule1); lp.addRule(rule2); lp.setMargins(ml, mt, mr, mb); fl.setLayoutParams(lp);
        return fl;
    }

    private File findSoundFileForSticker(File webpFile) {
        if (webpFile == null) return null;
        File dir = webpFile.getParentFile(); String base = webpFile.getName().replace(".webp", "");
        File opus = new File(dir, base + ".opus"); if (opus.exists() && opus.length() > 100) return opus;
        File m4a = new File(dir, base + ".m4a"); if (m4a.exists() && m4a.length() > 100) return m4a;
        return null;
    }

    private void toggleGridAudioPlayback(File soundFile) {
        boolean same = soundFile.getAbsolutePath().equals(activePlayingSoundPath);
        stopGridAudioPlayback();
        if (same) { loadExistingStickers(); return; }
        try {
            activeGridPlayer = new MediaPlayer();
            activeGridPlayer.setDataSource(soundFile.getAbsolutePath());
            activeGridPlayer.setOnCompletionListener(mp -> { stopGridAudioPlayback(); loadExistingStickers(); });
            activeGridPlayer.prepare(); activeGridPlayer.start();
            activePlayingSoundPath = soundFile.getAbsolutePath();
            loadExistingStickers();
        } catch (Exception e) { stopGridAudioPlayback(); Toast.makeText(this, "Could not play sticker sound.", Toast.LENGTH_SHORT).show(); }
    }

    private void stopGridAudioPlayback() {
        activePlayingSoundPath = null;
        if (activeGridPlayer != null) {
            try { if (activeGridPlayer.isPlaying()) activeGridPlayer.stop(); } catch (Exception ignored) {}
            try { activeGridPlayer.release(); } catch (Exception ignored) {}
            activeGridPlayer = null;
        }
    }

    private void swapStickerFiles(File f1, File f2) {
        stopGridAudioPlayback();
        File dir = f1.getParentFile(), temp = new File(dir, "swap_tmp.webp");
        String b1 = f1.getName().replace(".webp", ""), b2 = f2.getName().replace(".webp", "");
        File t1 = new File(dir, b1 + "_thumb.png"), t2 = new File(dir, b2 + "_thumb.png"), tTmp = new File(dir, "swap_tmp_thumb.png");
        File s1 = findSoundFileForSticker(f1), s2 = findSoundFileForSticker(f2);
        String ext1 = s1 != null ? s1.getName().substring(s1.getName().lastIndexOf(".")) : null;
        String ext2 = s2 != null ? s2.getName().substring(s2.getName().lastIndexOf(".")) : null;

        f1.renameTo(temp); f2.renameTo(f1); temp.renameTo(f2);
        if (t1.exists()) t1.renameTo(tTmp); if (t2.exists()) t2.renameTo(t1); if (tTmp.exists()) tTmp.renameTo(t2);

        File sTmp = ext1 != null ? new File(dir, "swap_tmp_sound" + ext1) : null;
        if (s1 != null && sTmp != null) s1.renameTo(sTmp);
        if (s2 != null && ext2 != null) s2.renameTo(new File(dir, b1 + ext2));
        if (sTmp != null && sTmp.exists()) sTmp.renameTo(new File(dir, b2 + ext1));

        ensureValidTrayIcon(dir); loadExistingStickers();
    }

    private void addDashedAddButton(int itemSize, int itemMargin) {
        View dashedView = new View(this) {
            final Paint pBorder = new Paint(Paint.ANTI_ALIAS_FLAG) {{ setColor(subTextColor); setStyle(Paint.Style.STROKE); setStrokeWidth(4f); setPathEffect(new DashPathEffect(new float[]{20f, 15f}, 0f)); }};
            final Paint pIcon = new Paint(Paint.ANTI_ALIAS_FLAG) {{ setColor(subTextColor); setStyle(Paint.Style.STROKE); setStrokeWidth(6f); setStrokeCap(Paint.Cap.ROUND); }};
            @Override protected void onDraw(Canvas canvas) {
                int w = getWidth(), h = getHeight();
                canvas.drawRoundRect(new RectF(4, 4, w - 4, h - 4), 40f, 40f, pBorder);
                canvas.drawLine(w / 2f, h / 2f - 30, w / 2f, h / 2f + 30, pIcon);
                canvas.drawLine(w / 2f - 30, h / 2f, w / 2f + 30, h / 2f, pIcon);
            }
        };
        LinearLayout frame = new LinearLayout(this); frame.setOrientation(LinearLayout.VERTICAL); frame.setGravity(Gravity.CENTER);
        GridLayout.LayoutParams params = new GridLayout.LayoutParams(); params.width = itemSize; params.height = itemSize; params.setMargins(itemMargin, itemMargin, itemMargin, itemMargin); frame.setLayoutParams(params);
        dashedView.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)); frame.addView(dashedView);
        TextView tv = new TextView(this);
        tv.setText(packMode == MODE_VOICE ? "Add Voice Video" : (packMode == MODE_ANIMATED ? "Add Video" : "Add Sticker"));
        tv.setTextColor(subTextColor); tv.setTextSize(11f); tv.setTypeface(null, Typeface.BOLD); tv.setPadding(0, 12, 0, 0); frame.addView(tv);
        frame.setOnClickListener(v -> triggerAddStickerFlow()); stickerGrid.addView(frame);
    }

    // =========================================================================================
    // PURE ANDROID AUDIO TRIMMER + GAP-FREE RFC-7845 OGG OPUS ENCODER (WITH CLEAN M4A FALLBACK)
    // =========================================================================================
    private static final int[] OGG_CRC_TABLE = new int[256];
    static {
        for (int i = 0; i < 256; i++) {
            int r = i << 24;
            for (int j = 0; j < 8; j++) r = ((r & 0x80000000) != 0) ? ((r << 1) ^ 0x04C11DB7) : (r << 1);
            OGG_CRC_TABLE[i] = r;
        }
    }

    private boolean hasAudioTrack(Uri uri) {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(this, uri, null);
            for (int i = 0; i < ex.getTrackCount(); i++) {
                String m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) return true;
            }
        } catch (Exception ignored) {} finally { try { ex.release(); } catch (Exception ignored) {} }
        return false;
    }

    /**
     * Decodes trimmed [startMs, endMs] audio to mono PCM, then encodes to WhatsApp-recommended
     * gap-free Ogg .opus (API 29+, 48kHz mono 32kbps) or clean monotonic .m4a fallback.
     */
    private File extractAndEncodeTrimmedSound(Uri sourceUri, long startMs, long endMs, File dir, String baseName) {
        if (sourceUri == null) return null;
        long startUs = Math.max(0L, startMs) * 1000L;
        long maxDurUs = Math.min(9_500_000L, Math.max(300_000L, (endMs - startMs) * 1000L));
        long endUs = startUs + maxDurUs;

        int[] rateOut = {44100};
        short[] monoPcm = decodeTrimmedMonoPcm(sourceUri, startUs, endUs, maxDurUs, rateOut);
        if (monoPcm == null || monoPcm.length < 800) return null;

        // 1) Preferred: WhatsApp-recommended gap-free Ogg Opus (.opus) on Android 10+ (API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            short[] pcm48k = resampleMonoPcm(monoPcm, rateOut[0], 48000);
            File tmpOpus = new File(dir, baseName + "_tmp.opus"), dstOpus = new File(dir, baseName + ".opus");
            int[] bitrates = {32000, 24000, 16000};
            for (int br : bitrates) {
                if (encodeMono48kPcmToOggOpus(pcm48k, br, tmpOpus) && isValidWhatsAppSoundFile(tmpOpus)) {
                    File oldM4a = new File(dir, baseName + ".m4a"); if (oldM4a.exists()) oldM4a.delete();
                    if (dstOpus.exists()) dstOpus.delete();
                    if (tmpOpus.renameTo(dstOpus)) return dstOpus;
                }
            }
            if (tmpOpus.exists()) tmpOpus.delete();
        }

        // 2) Fallback: Clean mono AAC-LC .m4a (exact 1024-sample frames, monotonic PTS, M4A ftyp, no edts)
        short[] pcm44k = resampleMonoPcm(monoPcm, rateOut[0], 44100);
        File tmpM4a = new File(dir, baseName + "_tmp.m4a"), dstM4a = new File(dir, baseName + ".m4a");
        int[] aacBitrates = {48000, 32000, 24000};
        for (int br : aacBitrates) {
            if (encodeMonoPcmToM4a(pcm44k, 44100, br, tmpM4a)) {
                patchM4aHeaders(tmpM4a);
                if (isValidWhatsAppSoundFile(tmpM4a)) {
                    File oldOpus = new File(dir, baseName + ".opus"); if (oldOpus.exists()) oldOpus.delete();
                    if (dstM4a.exists()) dstM4a.delete();
                    if (tmpM4a.renameTo(dstM4a)) return dstM4a;
                }
            }
        }
        if (tmpM4a.exists()) tmpM4a.delete();
        return null;
    }

    private short[] decodeTrimmedMonoPcm(Uri sourceUri, long startUs, long endUs, long maxDurUs, int[] sampleRateOut) {
        MediaExtractor extractor = new MediaExtractor(); MediaCodec decoder = null;
        int sampleRate = 44100, channels = 1;
        try {
            extractor.setDataSource(this, sourceUri, null);
            int audioTrack = -1; MediaFormat inFmt = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i); String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { audioTrack = i; inFmt = f; break; }
            }
            if (audioTrack < 0 || inFmt == null) return null;
            extractor.selectTrack(audioTrack);
            if (inFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = inFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            if (inFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = Math.max(1, inFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT));

            decoder = MediaCodec.createDecoderByType(inFmt.getString(MediaFormat.KEY_MIME));
            decoder.configure(inFmt, null, null, 0); decoder.start();
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);

            ByteArrayOutputStream pcmBytes = new ByteArrayOutputStream();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            int maxMonoBytes = (int) ((maxDurUs / 1_000_000.0) * sampleRate) * 2;

            while (!outDone) {
                if (!inDone) {
                    int inIdx = decoder.dequeueInputBuffer(10000);
                    if (inIdx >= 0) {
                        ByteBuffer inBuf = decoder.getInputBuffer(inIdx);
                        int sz = inBuf != null ? extractor.readSampleData(inBuf, 0) : -1;
                        long st = extractor.getSampleTime();
                        if (sz < 0 || st > endUs + 250_000L) { decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true; }
                        else { decoder.queueInputBuffer(inIdx, 0, sz, st, 0); extractor.advance(); }
                    }
                }
                int outIdx = decoder.dequeueOutputBuffer(info, 10000);
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = decoder.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = Math.max(1, of.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    maxMonoBytes = (int) ((maxDurUs / 1_000_000.0) * sampleRate) * 2;
                } else if (outIdx >= 0) {
                    ByteBuffer outBuf = decoder.getOutputBuffer(outIdx);
                    if (outBuf != null && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        long pts = info.presentationTimeUs; int frameBytes = channels * 2, numFrames = info.size / frameBytes;
                        long bufDurUs = (numFrames * 1_000_000L) / Math.max(1, sampleRate);
                        if (pts + bufDurUs >= startUs && pts <= endUs) {
                            byte[] raw = new byte[info.size]; outBuf.position(info.offset); outBuf.limit(info.offset + info.size); outBuf.get(raw);
                            int skip = pts < startUs ? (int) (((startUs - pts) * sampleRate) / 1_000_000L) : 0;
                            for (int f = Math.max(0, skip); f < numFrames && pcmBytes.size() < maxMonoBytes; f++) {
                                int sum = 0;
                                for (int ch = 0; ch < channels; ch++) { int idx = (f * channels + ch) * 2; sum += (short) ((raw[idx] & 0xFF) | (raw[idx + 1] << 8)); }
                                short mono = (short) Math.max(-32768, Math.min(32767, sum / channels));
                                pcmBytes.write(mono & 0xFF); pcmBytes.write((mono >> 8) & 0xFF);
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(outIdx, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 || pcmBytes.size() >= maxMonoBytes) outDone = true;
                }
            }
            sampleRateOut[0] = sampleRate;
            byte[] b = pcmBytes.toByteArray(); short[] s = new short[b.length / 2];
            for (int i = 0; i < s.length; i++) s[i] = (short) ((b[i * 2] & 0xFF) | (b[i * 2 + 1] << 8));
            return s;
        } catch (Exception e) { return null; }
        finally {
            if (decoder != null) { try { decoder.stop(); } catch (Exception ignored) {} try { decoder.release(); } catch (Exception ignored) {} }
            try { extractor.release(); } catch (Exception ignored) {}
        }
    }

    private short[] resampleMonoPcm(short[] in, int inRate, int outRate) {
        if (inRate == outRate || inRate <= 0) return in;
        int outLen = (int) Math.max(1, ((long) in.length * outRate) / inRate);
        short[] out = new short[outLen]; double ratio = (double) inRate / outRate;
        for (int i = 0; i < outLen; i++) {
            double src = i * ratio; int i0 = Math.min(in.length - 1, (int) src), i1 = Math.min(in.length - 1, i0 + 1);
            double frac = src - i0; out[i] = (short) Math.round(in[i0] * (1.0 - frac) + in[i1] * frac);
        }
        return out;
    }

    /** Encodes 48kHz mono PCM via MediaCodec Opus and writes a strict, gap-free RFC-7845 Ogg-Opus file. */
    private boolean encodeMono48kPcmToOggOpus(short[] pcm48k, int bitrate, File outOpus) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false;
        MediaCodec encoder = null;
        try {
            if (outOpus.exists()) outOpus.delete();
            MediaFormat fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, 48000, 1);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
            fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS);
            encoder.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();

            // Pad to exact 20ms (960 samples) frame boundaries for clean Opus encoding
            int frameSamples = 960, totalFrames = (pcm48k.length + frameSamples - 1) / frameSamples;
            int preSkip = 312, frameIdx = 0;
            List<byte[]> packets = new ArrayList<>(totalFrames + 2);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;

            while (!outDone) {
                if (!inDone) {
                    int inIdx = encoder.dequeueInputBuffer(10000);
                    if (inIdx >= 0) {
                        ByteBuffer inBuf = encoder.getInputBuffer(inIdx);
                        if (frameIdx >= totalFrames) {
                            encoder.queueInputBuffer(inIdx, 0, 0, frameIdx * 20_000L, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else if (inBuf != null) {
                            inBuf.clear(); int base = frameIdx * frameSamples;
                            for (int i = 0; i < frameSamples; i++) {
                                short s = (base + i < pcm48k.length) ? pcm48k[base + i] : 0;
                                inBuf.put((byte) (s & 0xFF)); inBuf.put((byte) ((s >> 8) & 0xFF));
                            }
                            encoder.queueInputBuffer(inIdx, 0, frameSamples * 2, frameIdx * 20_000L, 0);
                            frameIdx++;
                        }
                    }
                }
                int outIdx = encoder.dequeueOutputBuffer(info, 10000);
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    ByteBuffer csd0 = encoder.getOutputFormat().getByteBuffer("csd-0");
                    int ps = extractPreSkipFromOpusCsd(csd0); if (ps > 0) preSkip = ps;
                } else if (outIdx >= 0) {
                    ByteBuffer outBuf = encoder.getOutputBuffer(outIdx);
                    if (outBuf != null && info.size > 0) {
                        byte[] pkt = new byte[info.size]; outBuf.position(info.offset); outBuf.limit(info.offset + info.size); outBuf.get(pkt);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            int ps = extractPreSkipFromOpusCsd(ByteBuffer.wrap(pkt)); if (ps > 0) preSkip = ps;
                        } else {
                            packets.add(pkt);
                        }
                    }
                    encoder.releaseOutputBuffer(outIdx, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
            if (packets.isEmpty()) return false;
            writeGapFreeOggOpus(outOpus, packets, preSkip, pcm48k.length);
            return outOpus.exists() && outOpus.length() > 100;
        } catch (Exception e) {
            return false;
        } finally {
            if (encoder != null) { try { encoder.stop(); } catch (Exception ignored) {} try { encoder.release(); } catch (Exception ignored) {} }
        }
    }

    private int extractPreSkipFromOpusCsd(ByteBuffer buf) {
        if (buf == null) return -1;
        ByteBuffer dup = buf.duplicate(); byte[] arr = new byte[dup.remaining()]; dup.get(arr);
        for (int i = 0; i <= arr.length - 12; i++) {
            if (arr[i] == 'O' && arr[i + 1] == 'p' && arr[i + 2] == 'u' && arr[i + 3] == 's' && arr[i + 4] == 'H' && arr[i + 5] == 'e' && arr[i + 6] == 'a' && arr[i + 7] == 'd') {
                return (arr[i + 10] & 0xFF) | ((arr[i + 11] & 0xFF) << 8);
            }
        }
        return -1;
    }

    private int getOpusPacketSamples48k(byte[] pkt) {
        if (pkt == null || pkt.length == 0) return 960;
        int toc = pkt[0] & 0xFF, cfg = (toc >> 3) & 0x1F, c = toc & 0x03, frameSamples;
        if (cfg < 12) { int r = cfg & 3; frameSamples = r == 0 ? 480 : (r == 1 ? 960 : (r == 2 ? 1920 : 2880)); }
        else if (cfg < 16) frameSamples = (cfg & 1) == 0 ? 480 : 960;
        else { int r = cfg & 3; frameSamples = r == 0 ? 120 : (r == 1 ? 240 : (r == 2 ? 480 : 960)); }
        int count = (c == 0) ? 1 : ((c == 1 || c == 2) ? 2 : (pkt.length > 1 ? Math.max(1, pkt[1] & 0x3F) : 1));
        return frameSamples * count;
    }

    private void writeGapFreeOggOpus(File outFile, List<byte[]> packets, int preSkip, int totalInputSamples48k) throws IOException {
        final int serial = 0x4F574E31; int pageSeq = 0;
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            // Page 0 (BOS): RFC 7845 OpusHead (19 bytes)
            byte[] head = new byte[19];
            System.arraycopy("OpusHead".getBytes(StandardCharsets.US_ASCII), 0, head, 0, 8);
            head[8] = 1; head[9] = 1; head[10] = (byte) (preSkip & 0xFF); head[11] = (byte) ((preSkip >> 8) & 0xFF);
            head[12] = (byte) (48000 & 0xFF); head[13] = (byte) ((48000 >> 8) & 0xFF); head[14] = (byte) ((48000 >> 16) & 0xFF); head[15] = (byte) ((48000 >> 24) & 0xFF);
            writeOggPage(fos, 0x02, 0L, serial, pageSeq++, java.util.Collections.singletonList(head));

            // Page 1: RFC 7845 OpusTags (19 bytes)
            byte[] tags = new byte[19];
            System.arraycopy("OpusTags".getBytes(StandardCharsets.US_ASCII), 0, tags, 0, 8);
            tags[8] = 3; tags[12] = 'O'; tags[13] = 'W'; tags[14] = 'N';
            writeOggPage(fos, 0x00, 0L, serial, pageSeq++, java.util.Collections.singletonList(tags));

            // Audio Pages: continuous granule positions derived strictly from RFC 6716 packet durations
            long granule = 0L, prevPageGranule = 0L;
            List<byte[]> batch = new ArrayList<>(); int batchSegs = 0;
            for (int i = 0; i < packets.size(); i++) {
                byte[] pkt = packets.get(i); int segs = (pkt.length / 255) + 1;
                if (!batch.isEmpty() && (batchSegs + segs > 240 || batch.size() >= 25)) {
                    writeOggPage(fos, 0x00, granule, serial, pageSeq++, batch);
                    prevPageGranule = granule; batch.clear(); batchSegs = 0;
                }
                batch.add(pkt); batchSegs += segs; granule += getOpusPacketSamples48k(pkt);
            }
            if (!batch.isEmpty()) {
                long eosGranule = Math.min(granule, (long) totalInputSamples48k + preSkip);
                if (eosGranule <= prevPageGranule) eosGranule = granule;
                writeOggPage(fos, 0x04, eosGranule, serial, pageSeq, batch);
            }
        }
    }

    private void writeOggPage(FileOutputStream fos, int flags, long granule, int serial, int seq, List<byte[]> packets) throws IOException {
        int segCount = 0, dataLen = 0;
        for (byte[] p : packets) { segCount += (p.length / 255) + 1; dataLen += p.length; }
        byte[] page = new byte[27 + segCount + dataLen];
        page[0] = 'O'; page[1] = 'g'; page[2] = 'g'; page[3] = 'S'; page[4] = 0; page[5] = (byte) flags;
        for (int i = 0; i < 8; i++) page[6 + i] = (byte) ((granule >>> (8 * i)) & 0xFF);
        for (int i = 0; i < 4; i++) page[14 + i] = (byte) ((serial >>> (8 * i)) & 0xFF);
        for (int i = 0; i < 4; i++) page[18 + i] = (byte) ((seq >>> (8 * i)) & 0xFF);
        page[26] = (byte) segCount;
        int sIdx = 27, dIdx = 27 + segCount;
        for (byte[] p : packets) {
            int rem = p.length; while (rem >= 255) { page[sIdx++] = (byte) 0xFF; rem -= 255; }
            page[sIdx++] = (byte) rem; System.arraycopy(p, 0, page, dIdx, p.length); dIdx += p.length;
        }
        int crc = 0;
        for (byte b : page) crc = (crc << 8) ^ OGG_CRC_TABLE[((crc >>> 24) ^ (b & 0xFF)) & 0xFF];
        for (int i = 0; i < 4; i++) page[22 + i] = (byte) ((crc >>> (8 * i)) & 0xFF);
        fos.write(page);
    }

    private boolean isValidWhatsAppSoundFile(File f) {
        if (f == null || !f.exists() || f.length() < 120 || f.length() > 256000L) return false;
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(f.getAbsolutePath());
            String dStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (dStr != null) { long dMs = Long.parseLong(dStr); return dMs >= 100 && dMs <= 10000; }
            return true;
        } catch (Exception e) { return false; } finally { try { mmr.release(); } catch (Exception ignored) {} }
    }

    private boolean encodeMonoPcmToM4a(short[] monoPcm, int sampleRate, int bitrate, File outM4a) {
        MediaCodec encoder = null; MediaMuxer muxer = null; boolean muxerStarted = false;
        try {
            if (outM4a.exists()) outM4a.delete();
            MediaFormat encFmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1);
            encFmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            encFmt.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
            encFmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192);
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            encoder.configure(encFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); encoder.start();

            muxer = new MediaMuxer(outM4a.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int muxTrack = -1, sampleIdx = 0; long outFrameCount = 0;
            boolean inDone = false, outDone = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

            while (!outDone) {
                if (!inDone) {
                    int inIdx = encoder.dequeueInputBuffer(10000);
                    if (inIdx >= 0) {
                        ByteBuffer inBuf = encoder.getInputBuffer(inIdx);
                        if (sampleIdx >= monoPcm.length) {
                            encoder.queueInputBuffer(inIdx, 0, 0, (sampleIdx * 1_000_000L) / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else if (inBuf != null) {
                            // Feed exact 1024-sample AAC frames so encoder PTS stays strictly monotonic
                            inBuf.clear(); int count = Math.min(1024, monoPcm.length - sampleIdx);
                            for (int i = 0; i < count; i++) { short s = monoPcm[sampleIdx + i]; inBuf.put((byte) (s & 0xFF)); inBuf.put((byte) ((s >> 8) & 0xFF)); }
                            encoder.queueInputBuffer(inIdx, 0, count * 2, (sampleIdx * 1_000_000L) / sampleRate, 0);
                            sampleIdx += count;
                        }
                    }
                }
                int outIdx = encoder.dequeueOutputBuffer(info, 10000);
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (!muxerStarted) { muxTrack = muxer.addTrack(encoder.getOutputFormat()); muxer.start(); muxerStarted = true; }
                } else if (outIdx >= 0) {
                    ByteBuffer outBuf = encoder.getOutputBuffer(outIdx);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                    if (info.size > 0 && muxerStarted && outBuf != null) {
                        info.presentationTimeUs = (outFrameCount * 1024L * 1_000_000L) / sampleRate;
                        outBuf.position(info.offset); outBuf.limit(info.offset + info.size);
                        muxer.writeSampleData(muxTrack, outBuf, info);
                        outFrameCount++;
                    }
                    encoder.releaseOutputBuffer(outIdx, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                }
            }
            return muxerStarted && outFrameCount > 0;
        } catch (Exception e) { return false; }
        finally {
            if (encoder != null) { try { encoder.stop(); } catch (Exception ignored) {} try { encoder.release(); } catch (Exception ignored) {} }
            if (muxer != null) { if (muxerStarted) { try { muxer.stop(); } catch (Exception ignored) {} } try { muxer.release(); } catch (Exception ignored) {} }
        }
    }

    /** Sets MP4 major brand to 'M4A ' and neutralizes any 'edts' edit list boxes for WhatsApp compliance. */
    private void patchM4aHeaders(File mp4File) {
        try (RandomAccessFile raf = new RandomAccessFile(mp4File, "rw")) {
            byte[] ftyp = new byte[12];
            if (raf.length() >= 12 && raf.read(ftyp) == 12 && ftyp[4] == 'f' && ftyp[5] == 't' && ftyp[6] == 'y' && ftyp[7] == 'p') {
                raf.seek(8); raf.write(new byte[]{'M', '4', 'A', ' '});
            }
            neutralizeEdtsBoxes(raf, 0L, raf.length());
        } catch (Exception ignored) {}
    }

    private void neutralizeEdtsBoxes(RandomAccessFile raf, long start, long end) throws IOException {
        long pos = start; byte[] hdr = new byte[8];
        while (pos + 8 <= end) {
            raf.seek(pos); if (raf.read(hdr) < 8) break;
            long size = ((hdr[0] & 0xFFL) << 24) | ((hdr[1] & 0xFFL) << 16) | ((hdr[2] & 0xFFL) << 8) | (hdr[3] & 0xFFL);
            String type = new String(hdr, 4, 4, StandardCharsets.US_ASCII);
            long hdrLen = 8;
            if (size == 1 && pos + 16 <= end) { size = raf.readLong(); hdrLen = 16; }
            else if (size == 0) size = end - pos;
            if (size < hdrLen || pos + size > end) break;
            if ("edts".equals(type)) { raf.seek(pos + 4); raf.write(new byte[]{'f', 'r', 'e', 'e'}); }
            else if ("moov".equals(type) || "trak".equals(type)) neutralizeEdtsBoxes(raf, pos + hdrLen, pos + size);
            pos += size;
        }
    }

    // =========================================================================================
    // GIF PARSER & TRIMMER STUDIO (SUPPORTS SILENT ANIMATED & VOICE SOUND STICKERS)
    // =========================================================================================
    private byte[] readBytesFromUri(Uri uri) {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            ByteArrayOutputStream buf = new ByteArrayOutputStream(); byte[] chunk = new byte[16384]; int n;
            while ((n = is.read(chunk)) != -1) buf.write(chunk, 0, n);
            return buf.toByteArray();
        } catch (Exception e) { return null; }
    }

    private List<Integer> parseGifDelays(byte[] data) {
        List<Integer> delays = new ArrayList<>();
        if (data == null || data.length < 13 || data[0] != 'G' || data[1] != 'I' || data[2] != 'F') return delays;
        int pos = 6, packed = data[pos + 4] & 0xFF; pos += 7;
        if ((packed & 0x80) != 0) pos += 3 * (1 << ((packed & 0x07) + 1));
        int curDelay = 80, n = data.length;
        while (pos < n) {
            int blockId = data[pos++] & 0xFF;
            if (blockId == 0x21) {
                if (pos >= n) break;
                int extLabel = data[pos++] & 0xFF;
                if (extLabel == 0xF9) {
                    while (pos < n) {
                        int subLen = data[pos++] & 0xFF; if (subLen == 0) break;
                        if (subLen >= 4 && pos + subLen <= n) { int d = ((data[pos + 1] & 0xFF) | ((data[pos + 2] & 0xFF) << 8)) * 10; curDelay = d < 20 ? 80 : d; }
                        pos += subLen;
                    }
                } else { while (pos < n) { int subLen = data[pos++] & 0xFF; if (subLen == 0) break; pos += subLen; } }
            } else if (blockId == 0x2C) {
                if (pos + 9 > n) break;
                int imgPacked = data[pos + 8] & 0xFF; pos += 9;
                if ((imgPacked & 0x80) != 0) pos += 3 * (1 << ((imgPacked & 0x07) + 1));
                if (pos >= n) break;
                pos++; while (pos < n) { int subLen = data[pos++] & 0xFF; if (subLen == 0) break; pos += subLen; }
                delays.add(curDelay); curDelay = 80;
            } else break;
        }
        return delays;
    }

    private void showGifTrimStudio(Uri gifUri, boolean withSound) {
        final byte[] gifBytes = readBytesFromUri(gifUri);
        if (gifBytes == null || gifBytes.length < 20) { Toast.makeText(this, "Could not read GIF file.", Toast.LENGTH_SHORT).show(); return; }
        long sumDurationMs = 0; for (int dMs : parseGifDelays(gifBytes)) sumDurationMs += dMs;
        final android.graphics.Movie gifMovie = android.graphics.Movie.decodeByteArray(gifBytes, 0, gifBytes.length);
        if (sumDurationMs <= 0 && gifMovie != null && gifMovie.duration() > 0) sumDurationMs = gifMovie.duration();
        if (sumDurationMs < 200L) sumDurationMs = 2000L;

        final long totalDurationMs = sumDurationMs, maxWindowMs = 6000L, minWindowMs = Math.min(300L, totalDurationMs);
        final long[] trimRangeMs = {0L, Math.min(totalDurationMs, maxWindowMs)};
        final Uri[] customAudioUri = {null};
        float density = getResources().getDisplayMetrics().density; int p = (int) (22 * density);

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.ModernDialogStyle);
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL); layout.setPadding(p, p, p, p);
        GradientDrawable gd = new GradientDrawable(); gd.setColor(cardColor); gd.setCornerRadius(60f); gd.setStroke(2, glassBorderColor); layout.setBackground(gd);

        LinearLayout header = new LinearLayout(this); header.setOrientation(LinearLayout.HORIZONTAL); header.setGravity(Gravity.CENTER); header.setPadding(0, 0, 0, (int) (14 * density));
        ImageView hIcon = new ImageView(this); hIcon.setLayoutParams(new LinearLayout.LayoutParams((int) (24 * density), (int) (24 * density))); hIcon.setImageResource(R.drawable.ic_scissors); hIcon.setColorFilter(accentColor, PorterDuff.Mode.SRC_IN); header.addView(hIcon);
        TextView title = new TextView(this); title.setText(withSound ? " Step 1: Trim GIF + Sound" : " Step 1: Trim GIF (Max 6s)"); title.setTextSize(17f); title.setTypeface(null, Typeface.BOLD); title.setTextColor(textColor); header.addView(title); layout.addView(header);

        FrameLayout playerWrapper = new FrameLayout(this);
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (240 * density)); pwLp.gravity = Gravity.CENTER; pwLp.setMargins(0, 0, 0, (int) (12 * density)); playerWrapper.setLayoutParams(pwLp);
        GradientDrawable pwGd = new GradientDrawable(); pwGd.setColor(Color.parseColor("#101012")); pwGd.setCornerRadius(36f); pwGd.setStroke(2, glassBorderColor); playerWrapper.setBackground(pwGd);
        ImageView gifPreviewIv = new ImageView(this); gifPreviewIv.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER)); gifPreviewIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        playerWrapper.addView(gifPreviewIv); layout.addView(playerWrapper);

        LinearLayout timeRow = new LinearLayout(this); timeRow.setOrientation(LinearLayout.HORIZONTAL); timeRow.setGravity(Gravity.CENTER_VERTICAL); timeRow.setPadding((int) (4 * density), 0, (int) (4 * density), (int) (8 * density));
        TextView tvStart = new TextView(this); tvStart.setTextColor(subTextColor); tvStart.setTextSize(12f); tvStart.setTypeface(null, Typeface.BOLD); tvStart.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tvDurationBadge = new TextView(this); tvDurationBadge.setTextColor(isDarkTheme ? Color.BLACK : Color.WHITE); tvDurationBadge.setTextSize(12f); tvDurationBadge.setTypeface(null, Typeface.BOLD); tvDurationBadge.setPadding((int) (12 * density), (int) (4 * density), (int) (12 * density), (int) (4 * density));
        GradientDrawable durGd = new GradientDrawable(); durGd.setColor(accentColor); durGd.setCornerRadius(50f); tvDurationBadge.setBackground(durGd);
        TextView tvEnd = new TextView(this); tvEnd.setTextColor(subTextColor); tvEnd.setTextSize(12f); tvEnd.setTypeface(null, Typeface.BOLD); tvEnd.setGravity(Gravity.END); tvEnd.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        timeRow.addView(tvStart); timeRow.addView(tvDurationBadge); timeRow.addView(tvEnd); layout.addView(timeRow);

        Runnable updateTimeLabels = () -> { tvStart.setText(formatMs(trimRangeMs[0])); tvEnd.setText(formatMs(trimRangeMs[1])); tvDurationBadge.setText(String.format(Locale.US, "%.1fs / 6.0s", (trimRangeMs[1] - trimRangeMs[0]) / 1000f)); };
        updateTimeLabels.run();

        final int mw = (gifMovie != null && gifMovie.width() > 0) ? gifMovie.width() : 512, mh = (gifMovie != null && gifMovie.height() > 0) ? gifMovie.height() : 512;
        final float mScale = 360f / Math.max(1, Math.max(mw, mh));
        final Bitmap liveGifBmp = Bitmap.createBitmap(Math.max(64, Math.round(mw * mScale)), Math.max(64, Math.round(mh * mScale)), Bitmap.Config.ARGB_8888);
        final Canvas liveGifCanvas = new Canvas(liveGifBmp);
        final boolean[] isDraggingTrim = {false}; final long[] currentPlayheadMs = {0L};

        final java.util.function.LongConsumer renderGifAtTime = timeMs -> {
            if (gifMovie != null && !liveGifBmp.isRecycled()) {
                int movieDur = Math.max(1, gifMovie.duration() > 0 ? gifMovie.duration() : (int) totalDurationMs);
                int relMs = (int) Math.max(0, Math.min(movieDur - 1, (timeMs * movieDur) / totalDurationMs));
                liveGifBmp.eraseColor(Color.TRANSPARENT); liveGifCanvas.save(); liveGifCanvas.scale(mScale, mScale); gifMovie.setTime(relMs); gifMovie.draw(liveGifCanvas, 0, 0); liveGifCanvas.restore();
                gifPreviewIv.setImageBitmap(liveGifBmp); gifPreviewIv.invalidate();
            }
        };

        VideoTrimTimelineView timelineView = new VideoTrimTimelineView(this, totalDurationMs, maxWindowMs, minWindowMs, accentColor, panelColor, textColor, (s, e, seek, drag) -> {
            trimRangeMs[0] = s; trimRangeMs[1] = e; isDraggingTrim[0] = drag; currentPlayheadMs[0] = seek; updateTimeLabels.run(); renderGifAtTime.accept(seek);
        });
        LinearLayout.LayoutParams tlLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (68 * density)); tlLp.setMargins(0, (int) (4 * density), 0, (int) (14 * density)); timelineView.setLayoutParams(tlLp); layout.addView(timelineView);

        // In Voice Mode, GIFs have no audio track, so allow attaching any audio/video sound track
        if (withSound) {
            LinearLayout soundRow = createSoundPickerBanner(density, "GIF has no sound — Tap to Attach Audio", v -> {
                pendingCustomSoundCallback = uri -> {
                    customAudioUri[0] = uri;
                    ((TextView) ((LinearLayout) v).getChildAt(1)).setText(" Custom Sound Attached (Tap to Change)");
                    ((TextView) ((LinearLayout) v).getChildAt(1)).setTextColor(accentColor);
                };
                Intent i = new Intent(Intent.ACTION_GET_CONTENT); i.setType("*/*"); i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*"}); i.addCategory(Intent.CATEGORY_OPENABLE);
                pickCustomSoundLauncher.launch(Intent.createChooser(i, "Pick Sound for GIF"));
            });
            layout.addView(soundRow);
        }

        final AtomicBoolean cancelGifThumbs = new AtomicBoolean(false);
        new Thread(() -> {
            try {
                android.graphics.Movie tm = android.graphics.Movie.decodeByteArray(gifBytes, 0, gifBytes.length);
                if (tm != null && tm.width() > 0 && tm.height() > 0) {
                    int mDur = Math.max(1, tm.duration() > 0 ? tm.duration() : (int) totalDurationMs);
                    for (int i = 0; i < 8 && !cancelGifThumbs.get(); i++) {
                        Bitmap tb = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888); Canvas tc = new Canvas(tb);
                        float s = 120f / Math.max(1, Math.max(tm.width(), tm.height())); tc.scale(s, s); tm.setTime((int) (((i + 0.5f) / 8f) * mDur)); tm.draw(tc, 0, 0);
                        runOnUiThread(() -> timelineView.addThumbnail(tb));
                    }
                }
            } catch (Exception ignored) {}
        }).start();

        LinearLayout btnRow = new LinearLayout(this); btnRow.setOrientation(LinearLayout.HORIZONTAL);
        Button btnCancel = createActionPillButton(density, "CANCEL", Color.parseColor("#FF3B30"), Color.WHITE, 1f, 0, 8);
        Button btnNext = createActionPillButton(density, "NEXT: CROP & CURVE", accentColor, isDarkTheme ? Color.BLACK : Color.WHITE, 1.3f, 8, 0);
        btnRow.addView(btnCancel); btnRow.addView(btnNext); layout.addView(btnRow);

        builder.setView(layout); AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        Handler gifLoopHandler = new Handler(Looper.getMainLooper());
        final long[] lastTick = {android.os.SystemClock.uptimeMillis()};
        gifLoopHandler.post(new Runnable() {
            @Override public void run() {
                long now = android.os.SystemClock.uptimeMillis(), dt = now - lastTick[0]; lastTick[0] = now;
                if (!isDraggingTrim[0]) {
                    currentPlayheadMs[0] += dt;
                    if (currentPlayheadMs[0] >= trimRangeMs[1] || currentPlayheadMs[0] < trimRangeMs[0]) currentPlayheadMs[0] = trimRangeMs[0];
                    timelineView.setPlayheadMs(currentPlayheadMs[0]); renderGifAtTime.accept(currentPlayheadMs[0]);
                }
                gifLoopHandler.postDelayed(this, 33);
            }
        });

        dialog.setOnDismissListener(d -> { cancelGifThumbs.set(true); gifLoopHandler.removeCallbacksAndMessages(null); pendingCustomSoundCallback = null; timelineView.recycleThumbnails(); });
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnNext.setOnClickListener(v -> {
            long s = trimRangeMs[0], e = trimRangeMs[1];
            if (e - s > 6000L) e = s + 6000L; if (e - s < 200L) e = Math.min(totalDurationMs, s + 300L);
            Uri snd = withSound ? customAudioUri[0] : null;
            long sndStart = (snd != null) ? 0L : s, sndEnd = (snd != null) ? (e - s) : e;
            dialog.dismiss(); showAnimatedCropStudio(gifUri, s, e, withSound, snd, sndStart, sndEnd);
        });
        dialog.show();
    }

    private LinearLayout createSoundPickerBanner(float d, String text, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER);
        row.setPadding((int) (14 * d), (int) (10 * d), (int) (14 * d), (int) (10 * d));
        GradientDrawable g = new GradientDrawable(); g.setColor(panelColor); g.setCornerRadius(100f); g.setStroke(2, glassBorderColor); row.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, (int) (14 * d)); row.setLayoutParams(lp);
        FrameLayout ic = new FrameLayout(this); ic.setLayoutParams(new LinearLayout.LayoutParams((int) (18 * d), (int) (18 * d))); ic.addView(new StickerIconView(this, StickerIconView.ICON_SPEAKER, accentColor)); row.addView(ic);
        TextView tv = new TextView(this); tv.setText(" " + text); tv.setTextSize(12f); tv.setTypeface(null, Typeface.BOLD); tv.setTextColor(textColor); row.addView(tv);
        row.setOnClickListener(onClick);
        return row;
    }

    private boolean isGifFile(Uri uri) {
        try {
            String mime = getContentResolver().getType(uri); if (mime != null && mime.equalsIgnoreCase("image/gif")) return true;
            String path = uri.getPath(); if (path != null && path.toLowerCase(Locale.US).endsWith(".gif")) return true;
        } catch (Exception ignored) {}
        return false;
    }

    private void ensureValidTrayIcon(File dir) {
        try {
            File trayFile = new File(dir, "tray.png");
            File[] files = dir.listFiles((d, name) -> name.endsWith(".webp") && !name.contains("_tmp") && !name.contains("_thumb"));
            if (files != null && files.length > 0) {
                Arrays.sort(files, (f1, f2) -> { try { return Integer.compare(Integer.parseInt(f1.getName().replace(".webp", "")), Integer.parseInt(f2.getName().replace(".webp", ""))); } catch (Exception e) { return 0; } });
                File firstThumb = new File(dir, files[0].getName().replace(".webp", "_thumb.png"));
                Bitmap tb = firstThumb.exists() ? BitmapFactory.decodeFile(firstThumb.getAbsolutePath()) : BitmapFactory.decodeFile(files[0].getAbsolutePath());
                if (tb != null) {
                    Bitmap tray = Bitmap.createScaledBitmap(tb, 96, 96, true);
                    try (FileOutputStream out = new FileOutputStream(trayFile)) { tray.compress(Bitmap.CompressFormat.PNG, 75, out); }
                    if (tray != tb && !tray.isRecycled()) tray.recycle(); if (!tb.isRecycled()) tb.recycle();
                }
            }
        } catch (Exception ignored) {}
    }

    private Bitmap decodeSampledBitmapFromUri(Uri uri, int reqW, int reqH) {
        try {
            InputStream is = getContentResolver().openInputStream(uri);
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeStream(is, null, o); if (is != null) is.close();
            o.inSampleSize = calculateInSampleSize(o, reqW, reqH); o.inJustDecodeBounds = false;
            is = getContentResolver().openInputStream(uri); Bitmap bmp = BitmapFactory.decodeStream(is, null, o); if (is != null) is.close();
            return bmp;
        } catch (Exception e) { return null; }
    }

    private int calculateInSampleSize(BitmapFactory.Options o, int reqW, int reqH) {
        int h = o.outHeight, w = o.outWidth, s = 1;
        if (h > reqH || w > reqW) { int hh = h / 2, hw = w / 2; while ((hh / s) >= reqH && (hw / s) >= reqW) s *= 2; }
        return s;
    }

    private int getNextStickerId(File dir) {
        File[] existing = dir.listFiles((d, name) -> name.endsWith(".webp") && !name.contains("_tmp") && !name.contains("_thumb"));
        int nextId = 1;
        if (existing != null) for (File f : existing) { try { int id = Integer.parseInt(f.getName().replace(".webp", "")); if (id >= nextId) nextId = id + 1; } catch (NumberFormatException ignored) {} }
        return nextId;
    }

    // =========================================================================================
    // STEP 1 (ANIMATED & VOICE): 6-SECOND VIDEO TRIMMER STUDIO (PLAYS AUDIO IN VOICE MODE)
    // =========================================================================================
    private void showVideoTrimStudio(Uri videoUri, boolean withSound) {
        long durationMs = 0; int videoWidth = 512, videoHeight = 512;
        MediaMetadataRetriever meta = new MediaMetadataRetriever();
        try {
            meta.setDataSource(this, videoUri);
            String dS = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION), wS = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH), hS = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT), rS = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            if (dS != null) durationMs = Long.parseLong(dS); if (wS != null) videoWidth = Integer.parseInt(wS); if (hS != null) videoHeight = Integer.parseInt(hS);
            int rot = (rS != null) ? Integer.parseInt(rS) : 0; if (rot == 90 || rot == 270) { int t = videoWidth; videoWidth = videoHeight; videoHeight = t; }
        } catch (Exception e) { Toast.makeText(this, "Could not read video file.", Toast.LENGTH_SHORT).show(); try { meta.release(); } catch (Exception ignored) {} return; }
        try { meta.release(); } catch (Exception ignored) {}
        if (durationMs < 300) { Toast.makeText(this, "Video is too short.", Toast.LENGTH_SHORT).show(); return; }

        final boolean videoHasOriginalAudio = withSound && hasAudioTrack(videoUri);
        final Uri[] selectedSoundUri = {videoHasOriginalAudio ? videoUri : null};
        final boolean[] usingCustomAudio = {false};

        final long totalDurationMs = durationMs, maxWindowMs = 6000L, minWindowMs = Math.min(500L, totalDurationMs);
        final long[] trimRangeMs = {0L, Math.min(totalDurationMs, maxWindowMs)};
        float density = getResources().getDisplayMetrics().density; int p = (int) (22 * density);

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.ModernDialogStyle);
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL); layout.setPadding(p, p, p, p);
        GradientDrawable gd = new GradientDrawable(); gd.setColor(cardColor); gd.setCornerRadius(60f); gd.setStroke(2, glassBorderColor); layout.setBackground(gd);

        LinearLayout header = new LinearLayout(this); header.setOrientation(LinearLayout.HORIZONTAL); header.setGravity(Gravity.CENTER); header.setPadding(0, 0, 0, (int) (14 * density));
        ImageView hIcon = new ImageView(this); hIcon.setLayoutParams(new LinearLayout.LayoutParams((int) (24 * density), (int) (24 * density))); hIcon.setImageResource(R.drawable.ic_scissors); hIcon.setColorFilter(accentColor, PorterDuff.Mode.SRC_IN); header.addView(hIcon);
        TextView title = new TextView(this); title.setText(withSound ? " Step 1: Trim Video + Sound (6s)" : " Step 1: Trim Video (Max 6s)"); title.setTextSize(17f); title.setTypeface(null, Typeface.BOLD); title.setTextColor(textColor); header.addView(title); layout.addView(header);

        int previewBoxSize = (int) (240 * density);
        FrameLayout playerWrapper = new FrameLayout(this);
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, previewBoxSize); pwLp.gravity = Gravity.CENTER; pwLp.setMargins(0, 0, 0, (int) (12 * density)); playerWrapper.setLayoutParams(pwLp);
        GradientDrawable pwGd = new GradientDrawable(); pwGd.setColor(Color.parseColor("#101012")); pwGd.setCornerRadius(36f); pwGd.setStroke(2, glassBorderColor); playerWrapper.setBackground(pwGd);

        TextureView textureView = new TextureView(this);
        float videoRatio = (float) videoWidth / Math.max(1, videoHeight);
        int tvW = videoRatio > 1f ? previewBoxSize : (int) (previewBoxSize * videoRatio), tvH = videoRatio > 1f ? (int) (previewBoxSize / videoRatio) : previewBoxSize;
        textureView.setLayoutParams(new FrameLayout.LayoutParams(tvW, tvH, Gravity.CENTER)); playerWrapper.addView(textureView);

        FrameLayout playBadge = new FrameLayout(this); int bSz = (int) (44 * density); playBadge.setLayoutParams(new FrameLayout.LayoutParams(bSz, bSz, Gravity.CENTER));
        GradientDrawable pbGd = new GradientDrawable(); pbGd.setColor(Color.parseColor("#99000000")); pbGd.setShape(GradientDrawable.OVAL); playBadge.setBackground(pbGd);
        StickerIconView playIconView = new StickerIconView(this, StickerIconView.ICON_PLAY, Color.WHITE); playBadge.addView(playIconView); playBadge.setAlpha(0f);
        playerWrapper.addView(playBadge); layout.addView(playerWrapper);

        LinearLayout timeRow = new LinearLayout(this); timeRow.setOrientation(LinearLayout.HORIZONTAL); timeRow.setGravity(Gravity.CENTER_VERTICAL); timeRow.setPadding((int) (4 * density), 0, (int) (4 * density), (int) (8 * density));
        TextView tvStart = new TextView(this); tvStart.setTextColor(subTextColor); tvStart.setTextSize(12f); tvStart.setTypeface(null, Typeface.BOLD); tvStart.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tvDurationBadge = new TextView(this); tvDurationBadge.setTextColor(isDarkTheme ? Color.BLACK : Color.WHITE); tvDurationBadge.setTextSize(12f); tvDurationBadge.setTypeface(null, Typeface.BOLD); tvDurationBadge.setPadding((int) (12 * density), (int) (4 * density), (int) (12 * density), (int) (4 * density));
        GradientDrawable durGd = new GradientDrawable(); durGd.setColor(accentColor); durGd.setCornerRadius(50f); tvDurationBadge.setBackground(durGd);
        TextView tvEnd = new TextView(this); tvEnd.setTextColor(subTextColor); tvEnd.setTextSize(12f); tvEnd.setTypeface(null, Typeface.BOLD); tvEnd.setGravity(Gravity.END); tvEnd.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        timeRow.addView(tvStart); timeRow.addView(tvDurationBadge); timeRow.addView(tvEnd); layout.addView(timeRow);

        Runnable updateTimeLabels = () -> { tvStart.setText(formatMs(trimRangeMs[0])); tvEnd.setText(formatMs(trimRangeMs[1])); tvDurationBadge.setText(String.format(Locale.US, "%.1fs / 6.0s", (trimRangeMs[1] - trimRangeMs[0]) / 1000f)); };
        updateTimeLabels.run();

        final MediaPlayer[] mpHolder = {null}; final boolean[] isDragging = {false};
        VideoTrimTimelineView timelineView = new VideoTrimTimelineView(this, totalDurationMs, maxWindowMs, minWindowMs, accentColor, panelColor, textColor, (s, e, seek, drag) -> {
            trimRangeMs[0] = s; trimRangeMs[1] = e; isDragging[0] = drag; updateTimeLabels.run();
            MediaPlayer mp = mpHolder[0];
            if (mp != null) { try { if (drag && mp.isPlaying()) mp.pause(); seekMediaPlayerExact(mp, seek); if (!drag && !mp.isPlaying()) { mp.start(); playBadge.animate().alpha(0f).setDuration(150).start(); } } catch (Exception ignored) {} }
        });
        LinearLayout.LayoutParams tlLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (68 * density)); tlLp.setMargins(0, (int) (4 * density), 0, (int) (14 * density)); timelineView.setLayoutParams(tlLp); layout.addView(timelineView);

        // In Voice Mode, show sound track status & allow replacing with another audio/video sound
        if (withSound) {
            String initSoundText = videoHasOriginalAudio ? "Original Video Sound (Tap to Replace)" : "No Audio in Video — Tap to Add Sound";
            LinearLayout soundRow = createSoundPickerBanner(density, initSoundText, v -> {
                pendingCustomSoundCallback = uri -> {
                    selectedSoundUri[0] = uri; usingCustomAudio[0] = true;
                    ((TextView) ((LinearLayout) v).getChildAt(1)).setText(" Custom Sound Selected (Tap to Change)");
                    ((TextView) ((LinearLayout) v).getChildAt(1)).setTextColor(accentColor);
                    if (mpHolder[0] != null) try { mpHolder[0].setVolume(0f, 0f); } catch (Exception ignored) {}
                };
                Intent i = new Intent(Intent.ACTION_GET_CONTENT); i.setType("*/*"); i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*"}); i.addCategory(Intent.CATEGORY_OPENABLE);
                pickCustomSoundLauncher.launch(Intent.createChooser(i, "Select Replacement Sound"));
            });
            if (videoHasOriginalAudio) ((TextView) soundRow.getChildAt(1)).setTextColor(accentColor);
            layout.addView(soundRow);
        }

        final AtomicBoolean cancelThumbs = new AtomicBoolean(false);
        new Thread(() -> {
            MediaMetadataRetriever ret = new MediaMetadataRetriever();
            try {
                ret.setDataSource(this, videoUri);
                for (int i = 0; i < 8 && !cancelThumbs.get(); i++) {
                    long tUs = (long) (((i + 0.5f) / 8f) * totalDurationMs * 1000L); Bitmap bmp = null;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) bmp = ret.getScaledFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 120, 120);
                    if (bmp == null) { Bitmap raw = ret.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC); if (raw != null) { bmp = Bitmap.createScaledBitmap(raw, 120, 120, true); if (bmp != raw) raw.recycle(); } }
                    if (bmp != null && !cancelThumbs.get()) { final Bitmap fb = bmp; runOnUiThread(() -> timelineView.addThumbnail(fb)); }
                }
            } catch (Exception ignored) {} finally { try { ret.release(); } catch (Exception ignored) {} }
        }).start();

        LinearLayout btnRow = new LinearLayout(this); btnRow.setOrientation(LinearLayout.HORIZONTAL);
        Button btnCancel = createActionPillButton(density, "CANCEL", Color.parseColor("#FF3B30"), Color.WHITE, 1f, 0, 8);
        Button btnNext = createActionPillButton(density, "NEXT: CROP & CURVE", accentColor, isDarkTheme ? Color.BLACK : Color.WHITE, 1.3f, 8, 0);
        btnRow.addView(btnCancel); btnRow.addView(btnNext); layout.addView(btnRow);

        builder.setView(layout); AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        Handler loopHandler = new Handler(Looper.getMainLooper());
        Runnable loopRunnable = new Runnable() {
            @Override public void run() {
                MediaPlayer mp = mpHolder[0];
                if (mp != null && !isDragging[0]) {
                    try { if (mp.isPlaying()) { long pos = mp.getCurrentPosition(); timelineView.setPlayheadMs(pos); if (pos >= trimRangeMs[1] || pos < trimRangeMs[0] - 100) seekMediaPlayerExact(mp, trimRangeMs[0]); } } catch (Exception ignored) {}
                }
                loopHandler.postDelayed(this, 35);
            }
        };

        textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(@NonNull SurfaceTexture st, int w, int h) {
                try {
                    MediaPlayer mp = new MediaPlayer(); mpHolder[0] = mp; mp.setDataSource(StickerMakerActivity.this, videoUri); mp.setSurface(new Surface(st)); mp.setLooping(true);
                    // Mute preview in silent Animated mode; play full sound in Voice mode
                    float vol = (withSound && !usingCustomAudio[0]) ? 1f : 0f; mp.setVolume(vol, vol);
                    mp.setOnPreparedListener(pl -> { seekMediaPlayerExact(pl, trimRangeMs[0]); pl.start(); loopHandler.post(loopRunnable); }); mp.prepareAsync();
                } catch (Exception ignored) {}
            }
            @Override public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture s, int w, int h) {}
            @Override public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture s) { return true; }
            @Override public void onSurfaceTextureUpdated(@NonNull SurfaceTexture s) {}
        });

        playerWrapper.setOnClickListener(v -> {
            MediaPlayer mp = mpHolder[0];
            if (mp != null) { try { if (mp.isPlaying()) { mp.pause(); playIconView.setIconType(StickerIconView.ICON_PLAY); playBadge.animate().alpha(1f).setDuration(150).start(); } else { mp.start(); playBadge.animate().alpha(0f).setDuration(150).start(); } } catch (Exception ignored) {} }
        });

        dialog.setOnDismissListener(d -> {
            cancelThumbs.set(true); loopHandler.removeCallbacksAndMessages(null); pendingCustomSoundCallback = null;
            if (mpHolder[0] != null) { try { mpHolder[0].stop(); } catch (Exception ignored) {} try { mpHolder[0].release(); } catch (Exception ignored) {} mpHolder[0] = null; }
            timelineView.recycleThumbnails();
        });
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnNext.setOnClickListener(v -> {
            long s = trimRangeMs[0], e = trimRangeMs[1];
            if (e - s > 6000L) e = s + 6000L; if (e - s < 300L) e = Math.min(totalDurationMs, s + 500L);
            Uri snd = withSound ? selectedSoundUri[0] : null;
            long sndStart = usingCustomAudio[0] ? 0L : s;
            long sndEnd = usingCustomAudio[0] ? (e - s) : e;
            dialog.dismiss(); showAnimatedCropStudio(videoUri, s, e, withSound, snd, sndStart, sndEnd);
        });
        dialog.show();
    }

    private void seekMediaPlayerExact(MediaPlayer mp, long ms) {
        if (mp == null) return;
        try { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) mp.seekTo(ms, MediaPlayer.SEEK_CLOSEST); else mp.seekTo((int) ms); } catch (Exception ignored) {}
    }

    private String formatMs(long ms) { float s = ms / 1000f; return String.format(Locale.US, "%d:%04.1f", (int) (s / 60), s % 60f); }

    // =========================================================================================
    // STEP 2 (ANIMATED & VOICE): CROP, CORNER CURVING, SMOOTHNESS + AUDIO COMPILATION
    // =========================================================================================
    private void showAnimatedCropStudio(Uri videoUri, long trimStartMs, long trimEndMs, boolean withSound, Uri soundSourceUri, long soundStartMs, long soundEndMs) {
        float density = getResources().getDisplayMetrics().density; int p = (int) (24 * density);
        final int[] currentCropMode = {0}, smoothLevelProgress = {0}; final float[] cornerRadiusProgress = {0f};
        long clipDurationMs = Math.max(400L, Math.min(6000L, trimEndMs - trimStartMs));
        final int targetFps = (clipDurationMs <= 2500L) ? 12 : (clipDurationMs <= 4500L ? 10 : 8);
        final int frameDelayMs = 1000 / targetFps, totalFramesToExtract = Math.max(6, Math.min(48, (int) (clipDurationMs / frameDelayMs)));
        final List<Bitmap> extractedFrames = new ArrayList<>();
        final AtomicBoolean extractionFinished = new AtomicBoolean(false), cancelStudio = new AtomicBoolean(false), isCompiling = new AtomicBoolean(false);

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.ModernDialogStyle);
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL); layout.setPadding(p, p, p, p);
        GradientDrawable gd = new GradientDrawable(); gd.setColor(cardColor); gd.setCornerRadius(60f); gd.setStroke(2, glassBorderColor); layout.setBackground(gd);

        LinearLayout header = new LinearLayout(this); header.setOrientation(LinearLayout.HORIZONTAL); header.setGravity(Gravity.CENTER); header.setPadding(0, 0, 0, (int) (14 * density));
        FrameLayout hIcon = new FrameLayout(this); hIcon.setLayoutParams(new LinearLayout.LayoutParams((int) (24 * density), (int) (24 * density)));
        hIcon.addView(new StickerIconView(this, withSound ? StickerIconView.ICON_SPEAKER : StickerIconView.ICON_VIDEO, accentColor)); header.addView(hIcon);
        TextView title = new TextView(this); title.setText(withSound ? " Step 2: Crop Voice Sticker" : " Step 2: Crop & Curve Animated"); title.setTextSize(17f); title.setTypeface(null, Typeface.BOLD); title.setTextColor(textColor); header.addView(title); layout.addView(header);

        int boxSize = (int) (280 * density);
        FrameLayout wrapper = new FrameLayout(this); LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(boxSize, boxSize); boxLp.gravity = Gravity.CENTER; boxLp.setMargins(0, (int) (4 * density), 0, (int) (14 * density)); wrapper.setLayoutParams(boxLp);
        GradientDrawable boxGd = new GradientDrawable(); boxGd.setColor(isDarkTheme ? Color.parseColor("#141414") : Color.parseColor("#F8F8F8")); wrapper.setBackground(boxGd);

        FrameLayout previewBox = createMaskedPreviewBox(currentCropMode, cornerRadiusProgress, smoothLevelProgress);
        ImageView iv = new ImageView(this); iv.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); iv.setScaleType(ImageView.ScaleType.MATRIX);
        previewBox.addView(iv); wrapper.addView(previewBox);
        View gridOverlay = createCropGridOverlay(currentCropMode, cornerRadiusProgress); wrapper.addView(gridOverlay);

        // Live looped audio preview inside Step 2 for Voice Stickers
        final MediaPlayer[] previewAudioPlayer = {null};
        final boolean[] isPreviewMuted = {false};
        if (withSound && soundSourceUri != null) {
            FrameLayout muteBtn = new FrameLayout(this); int mSz = (int) (34 * density);
            FrameLayout.LayoutParams mLp = new FrameLayout.LayoutParams(mSz, mSz, Gravity.TOP | Gravity.END); mLp.setMargins(0, 12, 12, 0); muteBtn.setLayoutParams(mLp);
            GradientDrawable mGd = new GradientDrawable(); mGd.setColor(Color.parseColor("#CC111827")); mGd.setShape(GradientDrawable.OVAL); mGd.setStroke(2, glassBorderColor); muteBtn.setBackground(mGd);
            StickerIconView muteIc = new StickerIconView(this, StickerIconView.ICON_SPEAKER, accentColor); muteBtn.addView(muteIc);
            muteBtn.setOnClickListener(v -> {
                isPreviewMuted[0] = !isPreviewMuted[0];
                muteIc.setIconType(isPreviewMuted[0] ? StickerIconView.ICON_MUTE : StickerIconView.ICON_SPEAKER);
                if (previewAudioPlayer[0] != null) try { float vol = isPreviewMuted[0] ? 0f : 1f; previewAudioPlayer[0].setVolume(vol, vol); } catch (Exception ignored) {}
            });
            wrapper.addView(muteBtn);
            try {
                MediaPlayer mp = new MediaPlayer(); previewAudioPlayer[0] = mp;
                mp.setDataSource(this, soundSourceUri); mp.setLooping(true);
                mp.setOnPreparedListener(pl -> { seekMediaPlayerExact(pl, soundStartMs); pl.start(); }); mp.prepareAsync();
            } catch (Exception ignored) {}
        }
        layout.addView(wrapper);

        SeekBar seekBarRadius = addSliderRow(layout, density, "Corners", 100, false, prog -> { cornerRadiusProgress[0] = prog; previewBox.invalidate(); gridOverlay.invalidate(); });
        addSliderRow(layout, density, "Smooth", 4, true, prog -> { smoothLevelProgress[0] = prog; previewBox.invalidate(); });

        addShapeChipRow(layout, density, 42, finalI -> {
            synchronized (extractedFrames) {
                if (!extractedFrames.isEmpty()) {
                    currentCropMode[0] = finalI; seekBarRadius.setEnabled(finalI < 2); seekBarRadius.setAlpha((finalI < 2) ? 1f : 0.4f);
                    setupTouchAndPresets(iv, extractedFrames.get(0), wrapper, boxSize, finalI); previewBox.invalidate(); gridOverlay.invalidate();
                }
            }
        });

        addRotateFlipRow(layout, density, 46, 18, finalI -> {
            if (!extractionFinished.get() || isCompiling.get()) { Toast.makeText(this, "Wait a moment for frames to finish loading...", Toast.LENGTH_SHORT).show(); return; }
            new Thread(() -> {
                Matrix m = new Matrix(); if (finalI == 0) m.postRotate(90); else if (finalI == 1) m.preScale(-1f, 1f); else m.preScale(1f, -1f);
                synchronized (extractedFrames) {
                    for (int k = 0; k < extractedFrames.size(); k++) {
                        Bitmap old = extractedFrames.get(k), rot = Bitmap.createBitmap(old, 0, 0, old.getWidth(), old.getHeight(), m, true);
                        if (rot != old) { extractedFrames.set(k, rot); old.recycle(); }
                    }
                }
                runOnUiThread(() -> { synchronized (extractedFrames) { if (!extractedFrames.isEmpty()) { iv.setImageBitmap(extractedFrames.get(0)); setupTouchAndPresets(iv, extractedFrames.get(0), wrapper, boxSize, currentCropMode[0]); previewBox.invalidate(); gridOverlay.invalidate(); } } });
            }).start();
        });

        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); pb.setMax(100); pb.setProgress(0);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) pb.setProgressTintList(ColorStateList.valueOf(accentColor));
        layout.addView(pb);

        LinearLayout btnRow = new LinearLayout(this); btnRow.setOrientation(LinearLayout.HORIZONTAL); btnRow.setPadding(0, (int) (10 * density), 0, 0);
        Button btnCancel = createActionPillButton(density, "CANCEL", Color.parseColor("#FF3B30"), Color.WHITE, 1f, 0, 8);
        Button btnBuild = createActionPillButton(density, withSound ? "COMPILE VOICE STICKER" : "COMPILE STICKER", accentColor, isDarkTheme ? Color.BLACK : Color.WHITE, 1.3f, 8, 0);
        btnRow.addView(btnCancel); btnRow.addView(btnBuild); layout.addView(btnRow);

        builder.setView(layout); AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        final int[] activeFrameDelayMs = {frameDelayMs}, currentPreviewIdx = {0};
        Handler animHandler = new Handler(Looper.getMainLooper());
        Runnable animLoopRunnable = new Runnable() {
            @Override public void run() {
                if (cancelStudio.get()) return;
                synchronized (extractedFrames) {
                    if (!extractedFrames.isEmpty()) {
                        currentPreviewIdx[0] = (currentPreviewIdx[0] + 1) % extractedFrames.size();
                        Bitmap frame = extractedFrames.get(currentPreviewIdx[0]);
                        if (frame != null && !frame.isRecycled()) { iv.setImageBitmap(frame); previewBox.invalidate(); }
                        if (currentPreviewIdx[0] == 0 && previewAudioPlayer[0] != null) {
                            try { if (previewAudioPlayer[0].isPlaying()) seekMediaPlayerExact(previewAudioPlayer[0], soundStartMs); } catch (Exception ignored) {}
                        }
                    }
                }
                if (previewAudioPlayer[0] != null) {
                    try { if (previewAudioPlayer[0].isPlaying() && previewAudioPlayer[0].getCurrentPosition() >= soundEndMs) seekMediaPlayerExact(previewAudioPlayer[0], soundStartMs); } catch (Exception ignored) {}
                }
                animHandler.postDelayed(this, activeFrameDelayMs[0]);
            }
        };

        new Thread(() -> {
            if (isGifFile(videoUri)) {
                try {
                    byte[] gifBytes = readBytesFromUri(videoUri); List<Integer> delays = parseGifDelays(gifBytes); int totalGifFrames = delays.size();
                    long totalGifDur = 0; long[] frameStartMs = new long[totalGifFrames];
                    for (int i = 0; i < totalGifFrames; i++) { frameStartMs[i] = totalGifDur; totalGifDur += delays.get(i); }
                    android.graphics.Movie movie = gifBytes != null ? android.graphics.Movie.decodeByteArray(gifBytes, 0, gifBytes.length) : null;
                    if (totalGifDur <= 0 && movie != null && movie.duration() > 0) totalGifDur = movie.duration();
                    if (totalGifDur <= 0) totalGifDur = 2000L;
                    long cStart = Math.max(0L, Math.min(trimStartMs, totalGifDur - 100L)), cEnd = Math.max(cStart + 100L, Math.min(trimEndMs, totalGifDur)), span = cEnd - cStart;

                    List<Integer> sel = new ArrayList<>(); int selDelaySum = 0;
                    for (int i = 0; i < totalGifFrames; i++) { long mid = frameStartMs[i] + delays.get(i) / 2; if (mid >= cStart && mid <= cEnd) { sel.add(i); selDelaySum += delays.get(i); } }
                    if (sel.isEmpty()) for (int i = 0; i < totalGifFrames; i++) { sel.add(i); selDelaySum += delays.get(i); }
                    List<Integer> finIdx = new ArrayList<>();
                    if (sel.size() > 48) { for (int k = 0; k < 48; k++) finIdx.add(sel.get((int) ((k * (long) sel.size()) / 48))); } else finIdx.addAll(sel);

                    List<Bitmap> gifFrames = new ArrayList<>();
                    if (movie != null && movie.width() > 0 && movie.height() > 0) {
                        float s = 512f / Math.max(1, Math.max(movie.width(), movie.height()));
                        int dw = Math.max(64, Math.round(movie.width() * s)), dh = Math.max(64, Math.round(movie.height() * s)), mDur = Math.max(1, movie.duration() > 0 ? movie.duration() : (int) totalGifDur), cnt = Math.max(1, finIdx.size());
                        for (int k = 0; k < cnt && !cancelStudio.get(); k++) {
                            long tMs = (!finIdx.isEmpty() && totalGifFrames > 0) ? frameStartMs[finIdx.get(k)] + (delays.get(finIdx.get(k)) / 2) : cStart + (k * span) / Math.max(1, cnt);
                            Bitmap fb = Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888); Canvas cv = new Canvas(fb); cv.scale(s, s);
                            movie.setTime((int) Math.max(0, Math.min(mDur - 1, (tMs * mDur) / totalGifDur))); movie.draw(cv, 0, 0); gifFrames.add(fb);
                            final int prog = (int) (((k + 1) * 100f) / cnt); runOnUiThread(() -> pb.setProgress(prog));
                        }
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        Drawable dr = ImageDecoder.decodeDrawable(ImageDecoder.createSource(getContentResolver(), videoUri), (dec, info, src) -> dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE));
                        if (dr instanceof AnimatedImageDrawable) {
                            AnimatedImageDrawable ad = (AnimatedImageDrawable) dr;
                            int w = Math.max(64, ad.getIntrinsicWidth() > 0 ? ad.getIntrinsicWidth() : 512), h = Math.max(64, ad.getIntrinsicHeight() > 0 ? ad.getIntrinsicHeight() : 512);
                            float s = 512f / Math.max(w, h); int dw = Math.max(64, Math.round(w * s)), dh = Math.max(64, Math.round(h * s)), cnt = Math.max(1, finIdx.size());
                            ad.start(); long up0 = android.os.SystemClock.uptimeMillis();
                            for (int k = 0; k < cnt && !cancelStudio.get(); k++) {
                                long wait = (up0 + frameStartMs[finIdx.get(k)] + delays.get(finIdx.get(k)) / 2) - android.os.SystemClock.uptimeMillis();
                                if (wait > 0) Thread.sleep(wait);
                                Bitmap fb = Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888); Canvas cv = new Canvas(fb); cv.scale(s, s); ad.draw(cv); gifFrames.add(fb);
                                final int prog = (int) (((k + 1) * 100f) / cnt); runOnUiThread(() -> pb.setProgress(prog));
                            }
                            ad.stop();
                        }
                    }
                    if (gifFrames.isEmpty()) { Bitmap single = decodeSampledBitmapFromUri(videoUri, 512, 512); if (single != null) gifFrames.add(single); }
                    int exactDelay = Math.max(20, Math.round((float) (selDelaySum > 0 ? selDelaySum : span) / Math.max(1, gifFrames.size())));
                    activeFrameDelayMs[0] = exactDelay; runOnUiThread(() -> btnBuild.setTag(exactDelay));
                    synchronized (extractedFrames) {
                        extractedFrames.addAll(gifFrames);
                        if (!extractedFrames.isEmpty()) { final Bitmap first = extractedFrames.get(0); runOnUiThread(() -> { iv.setImageBitmap(first); setupTouchAndPresets(iv, first, wrapper, boxSize, currentCropMode[0]); animHandler.postDelayed(animLoopRunnable, activeFrameDelayMs[0]); }); }
                    }
                } catch (Exception ignored) {}
                extractionFinished.set(true); runOnUiThread(() -> { if (!isCompiling.get()) pb.setVisibility(View.GONE); });
            } else {
                MediaMetadataRetriever ret = new MediaMetadataRetriever();
                try {
                    ret.setDataSource(this, videoUri);
                    for (int i = 0; i < totalFramesToExtract && !cancelStudio.get(); i++) {
                        long tUs = (trimStartMs + (long) i * frameDelayMs) * 1000L;
                        Bitmap raw = ret.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST);
                        if (raw == null) raw = ret.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                        if (raw != null) {
                            float s = 512f / Math.max(1, Math.max(raw.getWidth(), raw.getHeight()));
                            Bitmap fb = Bitmap.createScaledBitmap(raw, Math.max(64, Math.round(raw.getWidth() * s)), Math.max(64, Math.round(raw.getHeight() * s)), true);
                            if (fb != raw) raw.recycle();
                            synchronized (extractedFrames) {
                                extractedFrames.add(fb);
                                if (extractedFrames.size() == 1) { final Bitmap first = fb; runOnUiThread(() -> { iv.setImageBitmap(first); setupTouchAndPresets(iv, first, wrapper, boxSize, currentCropMode[0]); animHandler.postDelayed(animLoopRunnable, activeFrameDelayMs[0]); }); }
                            }
                        }
                        final int prog = (int) (((i + 1) * 100f) / totalFramesToExtract); runOnUiThread(() -> pb.setProgress(prog));
                    }
                } catch (Exception ignored) {} finally {
                    try { ret.release(); } catch (Exception ignored) {}
                    extractionFinished.set(true); runOnUiThread(() -> { if (!isCompiling.get()) pb.setVisibility(View.GONE); });
                }
            }
        }).start();

        dialog.setOnDismissListener(d -> {
            cancelStudio.set(true); animHandler.removeCallbacksAndMessages(null);
            if (previewAudioPlayer[0] != null) { try { previewAudioPlayer[0].stop(); } catch (Exception ignored) {} try { previewAudioPlayer[0].release(); } catch (Exception ignored) {} previewAudioPlayer[0] = null; }
            if (!isCompiling.get()) synchronized (extractedFrames) { for (Bitmap b : extractedFrames) if (b != null && !b.isRecycled()) b.recycle(); extractedFrames.clear(); }
        });

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnBuild.setOnClickListener(v -> {
            isCompiling.set(true); pb.setVisibility(View.VISIBLE); pb.setProgress(0); btnBuild.setEnabled(false); btnCancel.setEnabled(false); btnBuild.setText("COMPILING...");
            if (previewAudioPlayer[0] != null) try { previewAudioPlayer[0].pause(); } catch (Exception ignored) {}
            final Matrix userMatrix = new Matrix(iv.getImageMatrix());
            final int boxW = wrapper.getWidth() > 0 ? wrapper.getWidth() : boxSize, boxH = wrapper.getHeight() > 0 ? wrapper.getHeight() : boxSize, cMode = currentCropMode[0], sLevel = smoothLevelProgress[0];
            final float cRadius = cornerRadiusProgress[0];

            new Thread(() -> {
                try {
                    while (!extractionFinished.get() && !cancelStudio.get()) Thread.sleep(40);
                    List<Bitmap> snap; synchronized (extractedFrames) { snap = new ArrayList<>(extractedFrames); }
                    if (snap.isEmpty()) throw new Exception("No frames");
                    File dir = new File(getFilesDir(), "stickers/" + currentPackId); if (!dir.exists() && !dir.mkdirs()) throw new Exception("Dir error");
                    int nextId = getNextStickerId(dir);
                    File tmpFile = new File(dir, nextId + "_tmp.webp"), stickerFile = new File(dir, nextId + ".webp"), thumbFile = new File(dir, nextId + "_thumb.png");

                    List<Bitmap> rendered = new ArrayList<>(snap.size());
                    for (int i = 0; i < snap.size(); i++) {
                        rendered.add(applyMatrixToSticker(snap.get(i), userMatrix, boxW, boxH, cMode, cRadius, sLevel));
                        final int cp = (int) (((i + 1) * 55f) / snap.size()); runOnUiThread(() -> { pb.setProgress(cp); btnBuild.setText("RENDERING " + cp + "%"); });
                    }
                    int effDelay = (btnBuild.getTag() instanceof Integer) ? (Integer) btnBuild.getTag() : activeFrameDelayMs[0];
                    byte[] webpBytes = encodeGuaranteedUnder500KB(rendered, effDelay, pb, btnBuild);
                    try (FileOutputStream out = new FileOutputStream(tmpFile)) { out.write(webpBytes); }
                    if (tmpFile.exists() && tmpFile.length() > 100 && tmpFile.length() <= 500000) { if (stickerFile.exists()) stickerFile.delete(); tmpFile.renameTo(stickerFile); }
                    else throw new Exception("Over 500KB");

                    if (!rendered.isEmpty()) try (FileOutputStream ot = new FileOutputStream(thumbFile)) {
                        Bitmap tb = Bitmap.createScaledBitmap(rendered.get(0), 256, 256, true); tb.compress(Bitmap.CompressFormat.PNG, 85, ot); if (tb != rendered.get(0)) tb.recycle();
                    }
                    for (Bitmap b : rendered) if (b != null && !b.isRecycled()) b.recycle();
                    synchronized (extractedFrames) { for (Bitmap b : extractedFrames) if (b != null && !b.isRecycled()) b.recycle(); extractedFrames.clear(); }

                    // In Voice mode, extract & encode trimmed gap-free Ogg .opus (or clean .m4a fallback)
                    boolean audioSaved = false;
                    long audioSizeKb = 0;
                    if (withSound && soundSourceUri != null) {
                        runOnUiThread(() -> { pb.setProgress(88); btnBuild.setText("ENCODING SOUND..."); });
                        File savedSound = extractAndEncodeTrimmedSound(soundSourceUri, soundStartMs, soundEndMs, dir, String.valueOf(nextId));
                        if (savedSound != null && savedSound.exists()) { audioSaved = true; audioSizeKb = Math.max(1, savedSound.length() / 1024); }
                    }

                    prefs.edit().putBoolean("is_animated_" + currentPackId, true).putBoolean("is_voice_" + currentPackId, withSound).apply();
                    ensureValidTrayIcon(dir);

                    final boolean finalAudioSaved = audioSaved; final long finalAudioKb = audioSizeKb;
                    runOnUiThread(() -> {
                        isCompiling.set(false); dialog.dismiss(); loadExistingStickers();
                        String msg = withSound
                                ? (finalAudioSaved ? "Voice Sticker Added (" + (webpBytes.length / 1024) + "KB + " + finalAudioKb + "KB sound)!" : "Sticker Added (no audio track found)")
                                : "Animated Sticker Added (" + (webpBytes.length / 1024) + " KB)!";
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    });
                } catch (Exception e) {
                    synchronized (extractedFrames) { for (Bitmap b : extractedFrames) if (b != null && !b.isRecycled()) b.recycle(); extractedFrames.clear(); }
                    runOnUiThread(() -> { isCompiling.set(false); dialog.dismiss(); Toast.makeText(this, "Failed to compile sticker", Toast.LENGTH_SHORT).show(); });
                }
            }).start();
        });
        dialog.show();
    }

    private byte[] encodeGuaranteedUnder500KB(List<Bitmap> frames, int baseDelayMs, ProgressBar pb, Button btnBuild) throws IOException {
        final int maxBytes = 470000;
        int[][] attempts = {{1, 512, 55, 38, 24, 14}, {1, 384, 48, 32, 20, 10}, {2, 384, 52, 36, 22, 12}, {2, 288, 40, 25, 14, 6}};
        byte[] last = null;
        for (int[] att : attempts) {
            int step = att[0], res = att[1]; int[] quals = {att[2], att[3], att[4], att[5]};
            List<Bitmap> sub = new ArrayList<>(); for (int i = 0; i < frames.size(); i += step) sub.add(frames.get(i));
            if (sub.size() < 4 && frames.size() >= 4) sub = frames.subList(0, 4);
            int budget = (maxBytes - 2048) / Math.max(1, sub.size());
            List<byte[]> payloads = new ArrayList<>(sub.size()); boolean[] hasAlpha = {false};
            for (Bitmap f : sub) {
                Bitmap target = f, tmp = null;
                if (res < 512) { Bitmap down = Bitmap.createScaledBitmap(f, res, res, true); tmp = Bitmap.createScaledBitmap(down, 512, 512, true); down.recycle(); reapplyAlphaFromSource(f, tmp); target = tmp; }
                byte[] comp = compressFrameWithQualities(target, budget, quals); if (tmp != null) tmp.recycle();
                payloads.add(extractWebpFramePayload(comp, hasAlpha));
            }
            last = buildAnimatedWebpContainer(payloads, baseDelayMs * step, hasAlpha[0]);
            if (last.length <= maxBytes) { runOnUiThread(() -> { pb.setProgress(82); btnBuild.setText("PACKING..."); }); return last; }
        }
        return last;
    }

    private void reapplyAlphaFromSource(Bitmap alphaSrc, Bitmap target) {
        int[] sPx = new int[512 * 512], dPx = new int[512 * 512];
        alphaSrc.getPixels(sPx, 0, 512, 0, 0, 512, 512); target.getPixels(dPx, 0, 512, 0, 0, 512, 512);
        for (int i = 0; i < sPx.length; i++) { int a = sPx[i] & 0xFF000000; dPx[i] = (a == 0) ? 0 : (a | (dPx[i] & 0x00FFFFFF)); }
        target.setPixels(dPx, 0, 512, 0, 0, 512, 512);
    }

    private byte[] compressFrameWithQualities(Bitmap bmp, int byteBudget, int[] qualities) {
        Bitmap.CompressFormat fmt = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ? Bitmap.CompressFormat.WEBP_LOSSY : Bitmap.CompressFormat.WEBP;
        byte[] result = null;
        for (int q : qualities) { ByteArrayOutputStream baos = new ByteArrayOutputStream(); bmp.compress(fmt, q, baos); result = baos.toByteArray(); if (result.length <= byteBudget) break; }
        return result;
    }

    private byte[] extractWebpFramePayload(byte[] webpBytes, boolean[] hasAlphaOut) throws IOException {
        if (webpBytes == null || webpBytes.length < 20) throw new IOException("Invalid single WebP frame");
        ByteArrayOutputStream out = new ByteArrayOutputStream(); int offset = 12;
        while (offset + 8 <= webpBytes.length) {
            String fourCC = new String(webpBytes, offset, 4, StandardCharsets.US_ASCII);
            int sz = (webpBytes[offset + 4] & 0xFF) | ((webpBytes[offset + 5] & 0xFF) << 8) | ((webpBytes[offset + 6] & 0xFF) << 16) | ((webpBytes[offset + 7] & 0xFF) << 24);
            if (sz < 0 || offset + 8 + sz > webpBytes.length) break;
            if ("ALPH".equals(fourCC) || "VP8 ".equals(fourCC) || "VP8L".equals(fourCC)) {
                if ("ALPH".equals(fourCC) || "VP8L".equals(fourCC)) hasAlphaOut[0] = true;
                out.write(webpBytes, offset, 8 + sz); if ((sz & 1) == 1) out.write(0);
            }
            offset += 8 + sz + (sz & 1);
        }
        return out.toByteArray();
    }

    private byte[] buildAnimatedWebpContainer(List<byte[]> payloads, int delayMs, boolean hasAlpha) throws IOException {
        int safeDelay = Math.max(16, delayMs), anmfFlags = hasAlpha ? 0x03 : 0x02;
        ByteArrayOutputStream anmf = new ByteArrayOutputStream();
        for (byte[] p : payloads) {
            int pSz = 16 + p.length; anmf.write("ANMF".getBytes(StandardCharsets.US_ASCII)); writeInt32LE(anmf, pSz);
            writeInt24LE(anmf, 0); writeInt24LE(anmf, 0); writeInt24LE(anmf, 511); writeInt24LE(anmf, 511); writeInt24LE(anmf, safeDelay); anmf.write(anmfFlags);
            anmf.write(p); if ((pSz & 1) == 1) anmf.write(0);
        }
        byte[] allAnmf = anmf.toByteArray(); int riffSz = 36 + allAnmf.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream(riffSz + 8);
        out.write("RIFF".getBytes(StandardCharsets.US_ASCII)); writeInt32LE(out, riffSz); out.write("WEBP".getBytes(StandardCharsets.US_ASCII));
        out.write("VP8X".getBytes(StandardCharsets.US_ASCII)); writeInt32LE(out, 10); out.write(0x02 | (hasAlpha ? 0x10 : 0x00)); writeInt24LE(out, 0); writeInt24LE(out, 511); writeInt24LE(out, 511);
        out.write("ANIM".getBytes(StandardCharsets.US_ASCII)); writeInt32LE(out, 6); writeInt32LE(out, 0); out.write(0); out.write(0);
        out.write(allAnmf); return out.toByteArray();
    }

    private void writeInt32LE(ByteArrayOutputStream o, int v) { o.write(v & 0xFF); o.write((v >> 8) & 0xFF); o.write((v >> 16) & 0xFF); o.write((v >> 24) & 0xFF); }
    private void writeInt24LE(ByteArrayOutputStream o, int v) { o.write(v & 0xFF); o.write((v >> 8) & 0xFF); o.write((v >> 16) & 0xFF); }

    // =========================================================================================
    // STATIC IMAGE STUDIO + SHARED CROP UI HELPERS
    // =========================================================================================
    private void showVisualCropStudio(Uri mediaUri) {
        float density = getResources().getDisplayMetrics().density; int p = (int) (24 * density);
        final int[] currentCropMode = {0}, smoothLevelProgress = {0}; final float[] cornerRadiusProgress = {0f};

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.ModernDialogStyle);
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL); layout.setPadding(p, p, p, p);
        GradientDrawable gd = new GradientDrawable(); gd.setColor(cardColor); gd.setCornerRadius(60f); gd.setStroke(2, glassBorderColor); layout.setBackground(gd);

        LinearLayout header = new LinearLayout(this); header.setOrientation(LinearLayout.HORIZONTAL); header.setGravity(Gravity.CENTER); header.setPadding(0, 0, 0, (int) (16 * density));
        ImageView iconScissors = new ImageView(this); iconScissors.setLayoutParams(new LinearLayout.LayoutParams((int) (24 * density), (int) (24 * density))); iconScissors.setImageResource(R.drawable.ic_scissors); iconScissors.setColorFilter(accentColor, PorterDuff.Mode.SRC_IN); header.addView(iconScissors);
        TextView title = new TextView(this); title.setText(" Grid Sticker Studio"); title.setTextSize(18f); title.setTypeface(null, Typeface.BOLD); title.setTextColor(textColor); header.addView(title); layout.addView(header);

        int boxSize = (int) (300 * density);
        FrameLayout wrapper = new FrameLayout(this); LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(boxSize, boxSize); boxLp.gravity = Gravity.CENTER; boxLp.setMargins(0, (int) (4 * density), 0, (int) (16 * density)); wrapper.setLayoutParams(boxLp);
        GradientDrawable boxGd = new GradientDrawable(); boxGd.setColor(isDarkTheme ? Color.parseColor("#141414") : Color.parseColor("#F8F8F8")); wrapper.setBackground(boxGd);

        FrameLayout previewBox = createMaskedPreviewBox(currentCropMode, cornerRadiusProgress, smoothLevelProgress);
        ImageView iv = new ImageView(this); iv.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); iv.setScaleType(ImageView.ScaleType.MATRIX);
        previewBox.addView(iv); wrapper.addView(previewBox);
        View gridOverlay = createCropGridOverlay(currentCropMode, cornerRadiusProgress); wrapper.addView(gridOverlay); layout.addView(wrapper);

        final Bitmap[] previewBmp = {null};
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); pb.setIndeterminate(true); pb.setVisibility(View.GONE);
        new Thread(() -> {
            try { previewBmp[0] = decodeSampledBitmapFromUri(mediaUri, 1024, 1024); if (previewBmp[0] != null) runOnUiThread(() -> { iv.setImageBitmap(previewBmp[0]); setupTouchAndPresets(iv, previewBmp[0], wrapper, boxSize, currentCropMode[0]); }); } catch (Exception ignored) {}
        }).start();

        SeekBar seekBarRadius = addSliderRow(layout, density, "Corners", 100, false, prog -> { cornerRadiusProgress[0] = prog; previewBox.invalidate(); gridOverlay.invalidate(); });
        addSliderRow(layout, density, "Smooth", 4, true, prog -> { smoothLevelProgress[0] = prog; previewBox.invalidate(); });

        addShapeChipRow(layout, density, 44, finalI -> {
            if (previewBmp[0] != null) {
                currentCropMode[0] = finalI; seekBarRadius.setEnabled(finalI < 2); seekBarRadius.setAlpha((finalI < 2) ? 1f : 0.4f);
                setupTouchAndPresets(iv, previewBmp[0], wrapper, boxSize, finalI); previewBox.invalidate(); gridOverlay.invalidate();
            }
        });

        addRotateFlipRow(layout, density, 48, 24, finalI -> {
            if (previewBmp[0] != null) {
                pb.setVisibility(View.VISIBLE);
                new Thread(() -> {
                    Matrix m = new Matrix(); if (finalI == 0) m.postRotate(90); else if (finalI == 1) m.preScale(-1f, 1f); else m.preScale(1f, -1f);
                    Bitmap nb = Bitmap.createBitmap(previewBmp[0], 0, 0, previewBmp[0].getWidth(), previewBmp[0].getHeight(), m, true);
                    if (previewBmp[0] != nb) { previewBmp[0].recycle(); previewBmp[0] = nb; }
                    runOnUiThread(() -> { iv.setImageBitmap(previewBmp[0]); setupTouchAndPresets(iv, previewBmp[0], wrapper, boxSize, currentCropMode[0]); previewBox.invalidate(); gridOverlay.invalidate(); pb.setVisibility(View.GONE); });
                }).start();
            }
        });

        layout.addView(pb);
        LinearLayout btnRow = new LinearLayout(this); btnRow.setOrientation(LinearLayout.HORIZONTAL); btnRow.setPadding(0, (int) (10 * density), 0, 0);
        Button btnCancel = createActionPillButton(density, "CANCEL", Color.parseColor("#FF3B30"), Color.WHITE, 1f, 0, 10);
        Button btnBuild = createActionPillButton(density, "COMPILE STICKER", accentColor, isDarkTheme ? Color.BLACK : Color.WHITE, 1f, 10, 0);
        btnRow.addView(btnCancel); btnRow.addView(btnBuild); layout.addView(btnRow);

        builder.setView(layout); AlertDialog dialog = builder.create();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnBuild.setOnClickListener(v -> {
            pb.setVisibility(View.VISIBLE); btnBuild.setEnabled(false); btnCancel.setEnabled(false);
            Matrix userMatrix = new Matrix(iv.getImageMatrix());
            int boxW = wrapper.getWidth() > 0 ? wrapper.getWidth() : boxSize, boxH = wrapper.getHeight() > 0 ? wrapper.getHeight() : boxSize;
            new Thread(() -> {
                try {
                    File dir = new File(getFilesDir(), "stickers/" + currentPackId); if (!dir.exists() && !dir.mkdirs()) return;
                    int nextId = getNextStickerId(dir);
                    File tmpFile = new File(dir, nextId + "_tmp.webp"), stickerFile = new File(dir, nextId + ".webp"), thumbFile = new File(dir, nextId + "_thumb.png");
                    if (previewBmp[0] == null) throw new Exception();
                    Bitmap cropped = applyMatrixToSticker(previewBmp[0], userMatrix, boxW, boxH, currentCropMode[0], cornerRadiusProgress[0], smoothLevelProgress[0]);
                    byte[] staticWebp = compressFrameWithQualities(cropped, 95000, new int[]{80, 65, 50, 35, 20});
                    try (FileOutputStream outS = new FileOutputStream(tmpFile)) { outS.write(staticWebp); }
                    if (tmpFile.exists() && tmpFile.length() > 100) tmpFile.renameTo(stickerFile); else throw new Exception("Write failed");
                    try (FileOutputStream outT = new FileOutputStream(thumbFile)) { Bitmap tb = Bitmap.createScaledBitmap(cropped, 256, 256, true); tb.compress(Bitmap.CompressFormat.PNG, 100, outT); tb.recycle(); }
                    cropped.recycle(); ensureValidTrayIcon(dir);
                    runOnUiThread(() -> { dialog.dismiss(); loadExistingStickers(); Toast.makeText(this, "Sticker Added!", Toast.LENGTH_SHORT).show(); });
                } catch (Exception e) { runOnUiThread(() -> { dialog.dismiss(); Toast.makeText(this, "Failed to compile sticker", Toast.LENGTH_SHORT).show(); }); }
            }).start();
        });
        dialog.show();
    }

    private Button createActionPillButton(float d, String text, int bg, int fg, float weight, int mlDp, int mrDp) {
        Button b = new Button(this); b.setText(text); b.setTextColor(fg); b.setTypeface(null, Typeface.BOLD);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) { b.setStateListAnimator(null); b.setElevation(0); }
        GradientDrawable g = new GradientDrawable(); g.setColor(bg); g.setCornerRadius(100f); b.setBackgroundTintList(null); b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (54 * d), weight); lp.setMargins((int) (mlDp * d), 0, (int) (mrDp * d), 0); b.setLayoutParams(lp);
        return b;
    }

    private FrameLayout createMaskedPreviewBox(int[] cropMode, float[] radiusProg, int[] smoothProg) {
        FrameLayout previewBox = new FrameLayout(this) {
            Bitmap offscreen, maskBmp; Canvas osCanvas, maskCanvas;
            final Paint dstInPaint = new Paint(Paint.ANTI_ALIAS_FLAG) {{ setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN)); }};
            final Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG) {{ setColor(Color.BLACK); }};
            @Override protected void dispatchDraw(Canvas canvas) {
                int w = getWidth(), h = getHeight(); if (w <= 0 || h <= 0) return;
                if (offscreen == null || offscreen.getWidth() != w || offscreen.getHeight() != h) {
                    if (offscreen != null) offscreen.recycle(); if (maskBmp != null) maskBmp.recycle();
                    offscreen = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); maskBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    osCanvas = new Canvas(offscreen); maskCanvas = new Canvas(maskBmp);
                }
                offscreen.eraseColor(Color.TRANSPARENT); maskBmp.eraseColor(Color.TRANSPARENT); super.dispatchDraw(osCanvas);
                Path clipPath = new Path();
                if (cropMode[0] == 2 || cropMode[0] == 3) clipPath.addOval(new RectF(0, 0, w, h), Path.Direction.CW);
                else { float rx = (Math.min(w, h) / 2f) * (radiusProg[0] / 100f); clipPath.addRoundRect(new RectF(0, 0, w, h), rx, rx, Path.Direction.CW); }
                int sm = smoothProg[0];
                if (sm == 0) { maskPaint.setMaskFilter(null); maskCanvas.drawPath(clipPath, maskPaint); }
                else {
                    float baseBlur = sm == 1 ? 15f : (sm == 2 ? 35f : (sm == 3 ? 60f : 100f));
                    maskPaint.setMaskFilter(new BlurMaskFilter(baseBlur * (Math.max(w, h) / 512f), BlurMaskFilter.Blur.NORMAL));
                    maskCanvas.save(); maskCanvas.clipPath(clipPath); maskCanvas.drawPath(clipPath, maskPaint); maskCanvas.restore();
                }
                osCanvas.drawBitmap(maskBmp, 0, 0, dstInPaint); canvas.drawBitmap(offscreen, 0, 0, null);
            }
        };
        previewBox.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return previewBox;
    }

    private View createCropGridOverlay(int[] cropMode, float[] radiusProg) {
        View v = new View(this) {
            final Paint pl = new Paint(Paint.ANTI_ALIAS_FLAG) {{ setColor(Color.WHITE); setStrokeWidth(2f); setAlpha(160); }};
            final Paint bd = new Paint(Paint.ANTI_ALIAS_FLAG) {{ setColor(accentColor); setStyle(Paint.Style.STROKE); setStrokeWidth(6f); }};
            @Override protected void onDraw(Canvas c) {
                int w = getWidth(), h = getHeight(); if (w == 0 || h == 0) return;
                Path cp = new Path(); float rx = (Math.min(w, h) / 2f) * (radiusProg[0] / 100f);
                if (cropMode[0] == 2 || cropMode[0] == 3) cp.addOval(new RectF(0, 0, w, h), Path.Direction.CW); else cp.addRoundRect(new RectF(0, 0, w, h), rx, rx, Path.Direction.CW);
                c.save(); c.clipPath(cp);
                c.drawLine(w / 3f, 0, w / 3f, h, pl); c.drawLine(w * 2 / 3f, 0, w * 2 / 3f, h, pl); c.drawLine(0, h / 3f, w, h / 3f, pl); c.drawLine(0, h * 2 / 3f, w, h * 2 / 3f, pl);
                c.restore(); float ins = bd.getStrokeWidth() / 2f;
                if (cropMode[0] == 2 || cropMode[0] == 3) c.drawOval(new RectF(ins, ins, w - ins, h - ins), bd); else c.drawRoundRect(new RectF(ins, ins, w - ins, h - ins), rx, rx, bd);
            }
        };
        v.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return v;
    }

    private SeekBar addSliderRow(LinearLayout parent, float d, String label, int max, boolean ticks, java.util.function.IntConsumer onChange) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding((int) (4 * d), 0, (int) (4 * d), (int) (12 * d));
        TextView tv = new TextView(this); tv.setText(label); tv.setTextColor(textColor); tv.setTypeface(null, Typeface.BOLD); tv.setTextSize(13f); tv.setMinimumWidth((int) (60 * d)); row.addView(tv);
        SeekBar sb = new SeekBar(this); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.setMargins((int) (12 * d), 0, 0, 0); sb.setLayoutParams(lp); sb.setMax(max);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) { sb.setProgressTintList(ColorStateList.valueOf(accentColor)); sb.setThumbTintList(ColorStateList.valueOf(accentColor)); }
        if (ticks && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) { GradientDrawable tk = new GradientDrawable(); tk.setShape(GradientDrawable.OVAL); tk.setSize((int) (6 * d), (int) (6 * d)); tk.setColor(Color.parseColor("#888888")); sb.setTickMark(tk); sb.setTickMarkTintList(null); }
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) { onChange.accept(p); }
            @Override public void onStartTrackingTouch(SeekBar s) {} @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        row.addView(sb); parent.addView(row); return sb;
    }

    private void addShapeChipRow(LinearLayout parent, float d, int hDp, java.util.function.IntConsumer onSelect) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER); row.setPadding(0, 0, 0, (int) (14 * d));
        String[] names = {"Free", "1:1", "Oval", "Circle"}; final Button[] btns = new Button[4];
        for (int i = 0; i < 4; i++) {
            Button b = new Button(this); b.setText(names[i]); b.setTextSize(11f); b.setAllCaps(false); b.setTypeface(null, Typeface.BOLD);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) { b.setStateListAnimator(null); b.setElevation(0); }
            GradientDrawable g = new GradientDrawable(); g.setCornerRadius(100f); g.setStroke(2, glassBorderColor); g.setColor(i == 0 ? accentColor : panelColor);
            b.setTextColor(i == 0 ? (isDarkTheme ? Color.BLACK : Color.WHITE) : textColor); b.setBackgroundTintList(null); b.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (hDp * d), 1f); lp.setMargins((int) (4 * d), 0, (int) (4 * d), 0); b.setLayoutParams(lp);
            btns[i] = b; int fi = i;
            b.setOnClickListener(v -> {
                for (int j = 0; j < 4; j++) { ((GradientDrawable) btns[j].getBackground()).setColor(j == fi ? accentColor : panelColor); btns[j].setTextColor(j == fi ? (isDarkTheme ? Color.BLACK : Color.WHITE) : textColor); }
                onSelect.accept(fi);
            });
            row.addView(b);
        }
        parent.addView(row);
    }

    private void addRotateFlipRow(LinearLayout parent, float d, int hDp, int pbDp, java.util.function.IntConsumer onTool) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER); row.setPadding(0, 0, 0, (int) (pbDp * d));
        String[] names = {"Rotate", "Flip H", "Flip V"};
        for (int i = 0; i < 3; i++) {
            LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.HORIZONTAL); b.setGravity(Gravity.CENTER); b.setClickable(true); b.setFocusable(true);
            GradientDrawable g = new GradientDrawable(); g.setColor(panelColor); g.setCornerRadius(100f); g.setStroke(2, glassBorderColor); b.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (hDp * d), 1f); lp.setMargins((int) (5 * d), 0, (int) (5 * d), 0); b.setLayoutParams(lp);
            ImageView ic = new ImageView(this); LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams((int) (18 * d), (int) (18 * d)); ilp.setMargins(0, 0, (int) (6 * d), 0); ic.setLayoutParams(ilp);
            ic.setImageResource(i == 0 ? R.drawable.ic_rotationright : R.drawable.ic_flip); ic.setColorFilter(textColor, PorterDuff.Mode.SRC_IN); if (i == 2) ic.setRotation(90f); b.addView(ic);
            TextView tv = new TextView(this); tv.setText(names[i]); tv.setTextSize(12f); tv.setTypeface(null, Typeface.BOLD); tv.setTextColor(textColor); b.addView(tv);
            int fi = i; b.setOnClickListener(v -> onTool.accept(fi)); row.addView(b);
        }
        parent.addView(row);
    }

    private void setupTouchAndPresets(ImageView iv, Bitmap bmp, FrameLayout container, int boxSize, int cropMode) {
        applyRatioChipMatrix(iv, bmp, container, boxSize, cropMode);
        final Matrix matrix = new Matrix(iv.getImageMatrix()), savedMatrix = new Matrix();
        final PointF start = new PointF(), mid = new PointF(); final float[] oldDist = {1f}; final int[] mode = {0};
        container.setOnTouchListener((v, event) -> {
            switch (event.getAction() & MotionEvent.ACTION_MASK) {
                case MotionEvent.ACTION_DOWN: savedMatrix.set(matrix); start.set(event.getX(), event.getY()); mode[0] = 1; break;
                case MotionEvent.ACTION_POINTER_DOWN: oldDist[0] = spacing(event); if (oldDist[0] > 10f) { savedMatrix.set(matrix); midPoint(mid, event); mode[0] = 2; } break;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_POINTER_UP: mode[0] = 0; break;
                case MotionEvent.ACTION_MOVE:
                    if (mode[0] == 1) { matrix.set(savedMatrix); matrix.postTranslate(event.getX() - start.x, event.getY() - start.y); }
                    else if (mode[0] == 2) {
                        float nd = spacing(event);
                        if (nd > 10f) { matrix.set(savedMatrix); matrix.postScale(nd / oldDist[0], nd / oldDist[0], mid.x, mid.y); PointF nm = new PointF(); midPoint(nm, event); matrix.postTranslate(nm.x - mid.x, nm.y - mid.y); }
                    }
                    break;
            }
            iv.setImageMatrix(matrix); iv.invalidate(); ((View) iv.getParent()).invalidate(); container.invalidate(); return true;
        });
    }

    private void applyRatioChipMatrix(ImageView iv, Bitmap bmp, FrameLayout container, int maxBoxSize, int cropMode) {
        Matrix m = new Matrix(); int bw = bmp.getWidth(), bh = bmp.getHeight(); float ratio = (float) bw / bh; int tw = maxBoxSize, th = maxBoxSize;
        if (cropMode == 0 || cropMode == 2) { if (ratio >= 1f) th = Math.max(200, (int) (maxBoxSize / ratio)); else tw = Math.max(200, (int) (maxBoxSize * ratio)); }
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) container.getLayoutParams(); lp.width = tw; lp.height = th; container.setLayoutParams(lp); container.requestLayout();
        if (cropMode == 0 || cropMode == 2) { float s = (float) tw / bw; m.postScale(s, s); }
        else { float s = Math.max((float) maxBoxSize / bw, (float) maxBoxSize / bh); m.postScale(s, s); m.postTranslate((maxBoxSize - bw * s) / 2f, (maxBoxSize - bh * s) / 2f); }
        iv.setImageMatrix(m);
    }

    private Bitmap applyMatrixToSticker(Bitmap orig, Matrix userMatrix, int boxW, int boxH, int cropMode, float radiusProgress, int smoothLevel) {
        Bitmap finalBmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888); Canvas canvas = new Canvas(finalBmp);
        float scale = 512f / Math.max(boxW, boxH), fw = boxW * scale, fh = boxH * scale, dx = (512f - fw) / 2f, dy = (512f - fh) / 2f;
        Path clipPath = new Path();
        if (cropMode == 2 || cropMode == 3) clipPath.addOval(new RectF(dx, dy, dx + fw, dy + fh), Path.Direction.CW);
        else { float rx = (Math.min(fw, fh) / 2f) * (radiusProgress / 100f); clipPath.addRoundRect(new RectF(dx, dy, dx + fw, dy + fh), rx, rx, Path.Direction.CW); }
        canvas.save(); canvas.clipPath(clipPath); canvas.translate(dx, dy); canvas.scale(scale, scale); canvas.drawBitmap(orig, userMatrix, new Paint(Paint.FILTER_BITMAP_FLAG)); canvas.restore();

        if (smoothLevel > 0) {
            Bitmap smallMask = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888); Canvas sc = new Canvas(smallMask);
            Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG); mp.setColor(Color.BLACK);
            float br = smoothLevel == 1 ? 4f : (smoothLevel == 2 ? 9f : (smoothLevel == 3 ? 15f : 24f));
            mp.setMaskFilter(new BlurMaskFilter(br, BlurMaskFilter.Blur.NORMAL));
            Path sp = new Path(); Matrix sd = new Matrix(); sd.setScale(0.25f, 0.25f); clipPath.transform(sd, sp);
            sc.save(); sc.clipPath(sp); sc.drawPath(sp, mp); sc.restore();
            int[] px = new int[128 * 128]; smallMask.getPixels(px, 0, 128, 0, 0, 128, 128);
            for (int i = 0; i < px.length; i++) { int a = (px[i] >>> 24) & 0xFF; px[i] = ((a < 16 ? 0 : (a > 240 ? 255 : (a >> 5) * 36)) << 24); }
            smallMask.setPixels(px, 0, 128, 0, 0, 128, 128);
            Bitmap maskBmp = Bitmap.createScaledBitmap(smallMask, 512, 512, false); smallMask.recycle();
            Paint dstIn = new Paint(); dstIn.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            canvas.drawBitmap(maskBmp, 0, 0, dstIn); maskBmp.recycle();
        }
        return finalBmp;
    }

    private float spacing(MotionEvent e) { float x = e.getX(0) - e.getX(1), y = e.getY(0) - e.getY(1); return (float) Math.sqrt(x * x + y * y); }
    private void midPoint(PointF p, MotionEvent e) { p.set((e.getX(0) + e.getX(1)) / 2, (e.getY(0) + e.getY(1)) / 2); }

    private void applyGlassDialogStyle(AlertDialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            GradientDrawable bgGd = new GradientDrawable(); bgGd.setColor(cardColor); bgGd.setCornerRadius(60f); bgGd.setStroke(2, glassBorderColor);
            dialog.setOnShowListener(di -> {
                Window w = dialog.getWindow();
                if (w != null && w.getDecorView() != null) { w.getDecorView().setBackground(bgGd); setDialogTextColor(w.getDecorView(), textColor); }
                Button p = dialog.getButton(AlertDialog.BUTTON_POSITIVE); if (p != null) p.setTextColor(Color.parseColor("#FF3B30"));
                Button n = dialog.getButton(AlertDialog.BUTTON_NEGATIVE); if (n != null) n.setTextColor(textColor);
            });
        }
    }

    private void setDialogTextColor(View view, int color) {
        if (view instanceof TextView && !(view instanceof Button) && !(view instanceof EditText)) ((TextView) view).setTextColor(color);
        else if (view instanceof ViewGroup) { ViewGroup vg = (ViewGroup) view; for (int i = 0; i < vg.getChildCount(); i++) setDialogTextColor(vg.getChildAt(i), color); }
    }

    // =========================================================================================
    // CUSTOM TIMELINE TRIMMER VIEW
    // =========================================================================================
    public interface OnTrimChangeListener { void onTrimChanged(long startMs, long endMs, long seekTargetMs, boolean isDragging); }

    public static class VideoTrimTimelineView extends View {
        private final long totalDurationMs, maxWindowMs, minWindowMs;
        private long startMs = 0L, endMs, playheadMs = 0L;
        private final List<Bitmap> thumbnails = new ArrayList<>();
        private final Paint thumbPaint = new Paint(Paint.FILTER_BITMAP_FLAG), dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG), borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG), handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG), gripPaint = new Paint(Paint.ANTI_ALIAS_FLAG), playheadPaint = new Paint(Paint.ANTI_ALIAS_FLAG), bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float handleWidthPx, cornerRadiusPx;
        private int dragMode = 0; private float lastTouchX = 0f;
        private final OnTrimChangeListener listener;

        public VideoTrimTimelineView(Context ctx, long totalDur, long maxWin, long minWin, int accentCol, int panelCol, int txtCol, OnTrimChangeListener l) {
            super(ctx); this.totalDurationMs = Math.max(1L, totalDur); this.maxWindowMs = maxWin; this.minWindowMs = minWin; this.endMs = Math.min(totalDurationMs, maxWindowMs); this.listener = l;
            float d = ctx.getResources().getDisplayMetrics().density; handleWidthPx = 18f * d; cornerRadiusPx = 12f * d;
            bgPaint.setColor(panelCol); dimPaint.setColor(Color.parseColor("#B3000000"));
            borderPaint.setColor(accentCol); borderPaint.setStyle(Paint.Style.STROKE); borderPaint.setStrokeWidth(3.5f * d);
            handlePaint.setColor(accentCol); handlePaint.setStyle(Paint.Style.FILL);
            gripPaint.setColor(Color.BLACK); gripPaint.setStrokeWidth(2f * d); gripPaint.setStrokeCap(Paint.Cap.ROUND);
            playheadPaint.setColor(Color.WHITE); playheadPaint.setStrokeWidth(3f * d); playheadPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        public void addThumbnail(Bitmap bmp) { thumbnails.add(bmp); invalidate(); }
        public void setPlayheadMs(long ms) { this.playheadMs = ms; invalidate(); }
        public void recycleThumbnails() { for (Bitmap b : thumbnails) if (b != null && !b.isRecycled()) b.recycle(); thumbnails.clear(); }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight(); float usableW = w - 2 * handleWidthPx; if (w <= 0 || h <= 0 || usableW <= 10) return;
            Path clipBg = new Path(); clipBg.addRoundRect(new RectF(0, 0, w, h), cornerRadiusPx, cornerRadiusPx, Path.Direction.CW);
            canvas.save(); canvas.clipPath(clipBg); canvas.drawRect(0, 0, w, h, bgPaint);
            if (!thumbnails.isEmpty()) { float slotW = (float) w / 8f; for (int i = 0; i < thumbnails.size(); i++) { Bitmap b = thumbnails.get(i); if (b != null && !b.isRecycled()) canvas.drawBitmap(b, null, new RectF(i * slotW, 0, (i + 1) * slotW, h), thumbPaint); } }
            float startX = handleWidthPx + (startMs / (float) totalDurationMs) * usableW, endX = handleWidthPx + (endMs / (float) totalDurationMs) * usableW;
            canvas.drawRect(0, 0, startX, h, dimPaint); canvas.drawRect(endX, 0, w, h, dimPaint); canvas.restore();

            RectF lh = new RectF(startX - handleWidthPx, 0, startX, h), rh = new RectF(endX, 0, endX + handleWidthPx, h);
            canvas.drawRoundRect(lh, cornerRadiusPx, cornerRadiusPx, handlePaint); canvas.drawRoundRect(rh, cornerRadiusPx, cornerRadiusPx, handlePaint);
            float bw = borderPaint.getStrokeWidth() / 2f;
            canvas.drawLine(startX - handleWidthPx / 2f, bw, endX + handleWidthPx / 2f, bw, borderPaint);
            canvas.drawLine(startX - handleWidthPx / 2f, h - bw, endX + handleWidthPx / 2f, h - bw, borderPaint);
            canvas.drawLine(lh.centerX(), h * 0.32f, lh.centerX(), h * 0.68f, gripPaint); canvas.drawLine(rh.centerX(), h * 0.32f, rh.centerX(), h * 0.68f, gripPaint);
            float playX = handleWidthPx + (Math.max(startMs, Math.min(endMs, playheadMs)) / (float) totalDurationMs) * usableW;
            canvas.drawLine(playX, 4f, playX, h - 4f, playheadPaint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            float usableW = getWidth() - 2 * handleWidthPx; if (usableW <= 10) return false;
            float startX = handleWidthPx + (startMs / (float) totalDurationMs) * usableW, endX = handleWidthPx + (endMs / (float) totalDurationMs) * usableW, x = event.getX();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true); lastTouchX = x; float slop = handleWidthPx * 1.6f;
                    dragMode = Math.abs(x - (startX - handleWidthPx / 2f)) <= slop ? 1 : (Math.abs(x - (endX + handleWidthPx / 2f)) <= slop ? 2 : (x > startX && x < endX ? 3 : 0));
                    return dragMode != 0;
                case MotionEvent.ACTION_MOVE:
                    if (dragMode == 0) return false;
                    long deltaMs = (long) (((x - lastTouchX) / usableW) * totalDurationMs); lastTouchX = x; long seekTarget = startMs;
                    if (dragMode == 1) { startMs = Math.max(0L, Math.min(startMs + deltaMs, endMs - minWindowMs)); if (endMs - startMs > maxWindowMs) endMs = startMs + maxWindowMs; seekTarget = startMs; }
                    else if (dragMode == 2) { endMs = Math.min(totalDurationMs, Math.max(endMs + deltaMs, startMs + minWindowMs)); if (endMs - startMs > maxWindowMs) startMs = endMs - maxWindowMs; seekTarget = endMs; }
                    else { long wl = endMs - startMs; startMs = Math.max(0L, Math.min(totalDurationMs - wl, startMs + deltaMs)); endMs = startMs + wl; seekTarget = startMs; }
                    playheadMs = seekTarget; invalidate(); if (listener != null) listener.onTrimChanged(startMs, endMs, seekTarget, true); return true;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    if (dragMode != 0) { dragMode = 0; if (listener != null) listener.onTrimChanged(startMs, endMs, startMs, false); } return true;
            }
            return super.onTouchEvent(event);
        }
    }

    // =========================================================================================
    // PURE VECTOR ICON RENDERER (ZERO EMOJIS)
    // =========================================================================================
    public static class StickerIconView extends View {
        public static final int ICON_PACK = 0, ICON_ADD = 1, ICON_TRASH = 2, ICON_SEND = 3, ICON_IMAGE = 4, ICON_CHEVRON = 5, ICON_DOTS = 6, ICON_SCISSORS = 7, ICON_VIDEO = 8, ICON_PLAY = 9, ICON_ROTATE = 10, ICON_FLIP = 11, ICON_SPEAKER = 12, ICON_STOP = 13, ICON_MUTE = 14;
        private int iconType; private final Paint paint; private final int baseColor;

        public StickerIconView(Context context, int type, int color) {
            super(context); this.iconType = type; this.baseColor = color;
            paint = new Paint(Paint.ANTI_ALIAS_FLAG); paint.setColor(color); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(5f); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        }

        public void setIconType(int type) { this.iconType = type; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f; Path p = new Path();
            paint.setColor(baseColor); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(4.5f);
            switch (iconType) {
                case ICON_PACK:
                    p.moveTo(cx - 10, cy + 5); p.lineTo(cx, cy + 12); p.lineTo(cx + 10, cy + 5); p.moveTo(cx - 10, cy - 3); p.lineTo(cx, cy + 4); p.lineTo(cx + 10, cy - 3);
                    p.moveTo(cx, cy - 12); p.lineTo(cx - 10, cy - 5); p.lineTo(cx, cy + 2); p.lineTo(cx + 10, cy - 5); p.close(); c.drawPath(p, paint); break;
                case ICON_ADD: c.drawLine(cx, cy - 12, cx, cy + 12, paint); c.drawLine(cx - 12, cy, cx + 12, cy, paint); break;
                case ICON_TRASH:
                    c.drawLine(cx - 10, cy - 8, cx + 10, cy - 8, paint); c.drawLine(cx - 4, cy - 8, cx - 4, cy - 12, paint); c.drawLine(cx + 4, cy - 8, cx + 4, cy - 12, paint);
                    c.drawRoundRect(cx - 8, cy - 8, cx + 8, cy + 12, 4f, 4f, paint); c.drawLine(cx - 3, cy - 2, cx - 3, cy + 6, paint); c.drawLine(cx + 3, cy - 2, cx + 3, cy + 6, paint); break;
                case ICON_SEND: paint.setStyle(Paint.Style.FILL); p.moveTo(cx - 10, cy - 8); p.lineTo(cx + 12, cy); p.lineTo(cx - 10, cy + 8); p.lineTo(cx - 6, cy); p.close(); c.drawPath(p, paint); break;
                case ICON_IMAGE:
                    c.drawRoundRect(cx - 11, cy - 11, cx + 11, cy + 11, 5f, 5f, paint); paint.setStyle(Paint.Style.FILL); c.drawCircle(cx + 4, cy - 4, 2.5f, paint);
                    p.moveTo(cx - 10, cy + 9); p.lineTo(cx - 2, cy - 1); p.lineTo(cx + 5, cy + 7); p.lineTo(cx + 10, cy + 2); p.lineTo(cx + 10, cy + 10); p.lineTo(cx - 10, cy + 10); p.close(); c.drawPath(p, paint); break;
                case ICON_CHEVRON: p.moveTo(cx - 4, cy - 8); p.lineTo(cx + 4, cy); p.lineTo(cx - 4, cy + 8); c.drawPath(p, paint); break;
                case ICON_DOTS: paint.setStyle(Paint.Style.FILL); c.drawCircle(cx, cy - 8, 3.5f, paint); c.drawCircle(cx, cy, 3.5f, paint); c.drawCircle(cx, cy + 8, 3.5f, paint); break;
                case ICON_SCISSORS: c.drawCircle(cx - 6, cy + 6, 4f, paint); c.drawCircle(cx + 6, cy + 6, 4f, paint); c.drawLine(cx - 4, cy + 3, cx + 8, cy - 8, paint); c.drawLine(cx + 4, cy + 3, cx - 8, cy - 8, paint); break;
                case ICON_VIDEO: c.drawRoundRect(cx - 12, cy - 8, cx + 4, cy + 8, 4f, 4f, paint); p.moveTo(cx + 4, cy - 3); p.lineTo(cx + 12, cy - 7); p.lineTo(cx + 12, cy + 7); p.lineTo(cx + 4, cy + 3); p.close(); c.drawPath(p, paint); break;
                case ICON_PLAY: paint.setStyle(Paint.Style.FILL); p.moveTo(cx - 4, cy - 7); p.lineTo(cx + 7, cy); p.lineTo(cx - 4, cy + 7); p.close(); c.drawPath(p, paint); break;
                case ICON_ROTATE: c.drawArc(new RectF(cx - 9, cy - 9, cx + 9, cy + 9), -60, 270, false, paint); p.moveTo(cx + 2, cy - 12); p.lineTo(cx + 7, cy - 7); p.lineTo(cx + 1, cy - 4); c.drawPath(p, paint); break;
                case ICON_FLIP: c.drawLine(cx, cy - 11, cx, cy + 11, paint); p.moveTo(cx - 4, cy - 7); p.lineTo(cx - 11, cy); p.lineTo(cx - 4, cy + 7); p.moveTo(cx + 4, cy - 7); p.lineTo(cx + 11, cy); p.lineTo(cx + 4, cy + 7); c.drawPath(p, paint); break;
                case ICON_SPEAKER:
                    paint.setStyle(Paint.Style.FILL); p.moveTo(cx - 10, cy - 4); p.lineTo(cx - 4, cy - 4); p.lineTo(cx + 2, cy - 10); p.lineTo(cx + 2, cy + 10); p.lineTo(cx - 4, cy + 4); p.lineTo(cx - 10, cy + 4); p.close(); c.drawPath(p, paint);
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3.5f); c.drawArc(new RectF(cx + 1, cy - 6, cx + 9, cy + 6), -50, 100, false, paint); c.drawArc(new RectF(cx + 2, cy - 10, cx + 13, cy + 10), -50, 100, false, paint); break;
                case ICON_STOP: paint.setStyle(Paint.Style.FILL); c.drawRoundRect(cx - 6, cy - 6, cx + 6, cy + 6, 2.5f, 2.5f, paint); break;
                case ICON_MUTE:
                    paint.setStyle(Paint.Style.FILL); p.moveTo(cx - 10, cy - 4); p.lineTo(cx - 4, cy - 4); p.lineTo(cx + 2, cy - 10); p.lineTo(cx + 2, cy + 10); p.lineTo(cx - 4, cy + 4); p.lineTo(cx - 10, cy + 4); p.close(); c.drawPath(p, paint);
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3.5f); c.drawLine(cx + 5, cy - 4, cx + 12, cy + 4, paint); c.drawLine(cx + 12, cy - 4, cx + 5, cy + 4, paint); break;
            }
        }
    }
}