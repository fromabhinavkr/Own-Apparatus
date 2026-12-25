package com.abhinav.ownapp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;

import java.util.Locale;
import java.util.concurrent.ExecutorService;

@SuppressWarnings("all")
public class ThrivePowerUpPack {

    public static final int POWERUP_APPLE = 0;      // 3s Invisible
    public static final int POWERUP_STRAWBERRY = 1; // 3s Auto-Aim Shooting
    public static final int POWERUP_BANANA = 2;     // 4s Infinite Bullets
    public static final int POWERUP_CHERRY = 3;     // 4s Infinite Shield
    public static final int POWERUP_BISCUIT = 4;    // 4 Shadow Soldiers -> 4 Kills
    public static final int TOTAL_POWERUPS = 5;

    public static final long SPAWN_DELAY_MS = 10_000L;

    public static String getName(int type) {
        switch (type) {
            case POWERUP_APPLE: return "Golden Apple";
            case POWERUP_STRAWBERRY: return "Golden Berry";
            case POWERUP_BANANA: return "Golden Banana";
            case POWERUP_CHERRY: return "Golden Cherry";
            case POWERUP_BISCUIT: return "Golden Biscuit";
            default: return "Power-Up";
        }
    }

    public static String getShortLabel(int type) {
        switch (type) {
            case POWERUP_APPLE: return "Apple";
            case POWERUP_STRAWBERRY: return "Berry";
            case POWERUP_BANANA: return "Banana";
            case POWERUP_CHERRY: return "Cherry";
            case POWERUP_BISCUIT: return "Biscuit";
            default: return "Item";
        }
    }

    public static String getEffectSubtitle(int type) {
        switch (type) {
            case POWERUP_APPLE: return "Invisible • Enemies Blind";
            case POWERUP_STRAWBERRY: return "Auto-Aim • Auto Fire";
            case POWERUP_BANANA: return "Infinite Bullets Active";
            case POWERUP_CHERRY: return "Infinite Shield Active";
            case POWERUP_BISCUIT: return "Shadow Soldiers Hunting";
            default: return "Active";
        }
    }

    public static long getDurationMs(int type) {
        switch (type) {
            case POWERUP_APPLE:
            case POWERUP_STRAWBERRY: return 3000L;
            case POWERUP_BANANA:
            case POWERUP_CHERRY: return 4000L;
            default: return 0L; // Biscuit lasts until 4 shadow kills
        }
    }

    public static int getAccentColor(int type) {
        switch (type) {
            case POWERUP_APPLE: return Color.parseColor("#FDE047");
            case POWERUP_STRAWBERRY: return Color.parseColor("#FB923C");
            case POWERUP_BANANA: return Color.parseColor("#FACC15");
            case POWERUP_CHERRY: return Color.parseColor("#38BDF8");
            case POWERUP_BISCUIT: return Color.parseColor("#A855F7");
            default: return Color.parseColor("#FACC15");
        }
    }

    // =========================================================================
    // 1. REALISTIC GOLDEN POWER-UP ICON RENDERER (GROUND, BOTTOM HUD, GAME OVER)
    // =========================================================================
    public static void drawPowerUpIcon(Canvas canvas, float cx, float cy, float s, int type,
                                       Paint paint, Paint strokePaint, Path path, RectF rect) {
        canvas.save();
        canvas.translate(cx, cy);
        paint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        int goldMain = Color.parseColor("#FACC15");
        int goldDeep = Color.parseColor("#CA8A04");
        int goldLight = Color.parseColor("#FEF08A");
        int outline = Color.parseColor("#422006");

        switch (type) {
            case POWERUP_APPLE: {
                // Plump twin-lobed Golden Apple
                path.reset();
                path.moveTo(0f, -6.5f * s);
                path.cubicTo(-4.5f * s, -10.5f * s, -11.5f * s, -6.5f * s, -10.5f * s, 1.5f * s);
                path.cubicTo(-9.5f * s, 9.5f * s, -3.5f * s, 12.0f * s, 0f, 9.2f * s);
                path.cubicTo(3.5f * s, 12.0f * s, 9.5f * s, 9.5f * s, 10.5f * s, 1.5f * s);
                path.cubicTo(11.5f * s, -6.5f * s, 4.5f * s, -10.5f * s, 0f, -6.5f * s);
                path.close();

                paint.setColor(goldMain);
                canvas.drawPath(path, paint);
                strokePaint.setColor(outline);
                strokePaint.setStrokeWidth(1.7f * s);
                canvas.drawPath(path, strokePaint);

                // Warm golden shading on right lobe & highlight on left lobe
                paint.setColor(goldLight);
                canvas.drawCircle(-4.6f * s, -1.8f * s, 2.6f * s, paint);
                paint.setColor(Color.WHITE);
                canvas.drawCircle(-5.4f * s, -3.0f * s, 1.1f * s, paint);

                // Curved stem
                strokePaint.setColor(Color.parseColor("#78350F"));
                strokePaint.setStrokeWidth(2.0f * s);
                path.reset();
                path.moveTo(0f, -6.5f * s);
                path.quadTo(0.8f * s, -11.2f * s, 2.8f * s, -12.6f * s);
                canvas.drawPath(path, strokePaint);

                // Fresh emerald-gold leaf
                path.reset();
                path.moveTo(1.2f * s, -9.2f * s);
                path.quadTo(6.8f * s, -13.2f * s, 9.5f * s, -8.5f * s);
                path.quadTo(5.2f * s, -6.2f * s, 1.2f * s, -9.2f * s);
                path.close();
                paint.setColor(Color.parseColor("#4ADE80"));
                canvas.drawPath(path, paint);
                strokePaint.setColor(outline);
                strokePaint.setStrokeWidth(1.2f * s);
                canvas.drawPath(path, strokePaint);
                break;
            }
            case POWERUP_STRAWBERRY: {
                // Tapered heart-shaped Golden Strawberry
                path.reset();
                path.moveTo(0f, -7.2f * s);
                path.cubicTo(-9.5f * s, -7.8f * s, -11.2f * s, 0.2f * s, -5.8f * s, 6.8f * s);
                path.quadTo(0f, 13.0f * s, 5.8f * s, 6.8f * s);
                path.cubicTo(11.2f * s, 0.2f * s, 9.5f * s, -7.8f * s, 0f, -7.2f * s);
                path.close();

                paint.setColor(Color.parseColor("#F59E0B"));
                canvas.drawPath(path, paint);
                paint.setColor(goldMain);
                canvas.drawCircle(-1.6f * s, -1.0f * s, 5.2f * s, paint);
                strokePaint.setColor(outline);
                strokePaint.setStrokeWidth(1.7f * s);
                canvas.drawPath(path, strokePaint);

                // Recessed golden berry seeds
                paint.setColor(Color.parseColor("#78350F"));
                float[][] seeds = {
                        {-4.5f, -2.0f}, {0f, -2.5f}, {4.5f, -2.0f},
                        {-3.4f, 2.2f}, {1.6f, 1.8f}, {4.2f, 2.5f},
                        {-1.2f, 6.2f}, {2.0f, 6.0f}
                };
                for (float[] pt : seeds) {
                    canvas.drawCircle(pt[0] * s, pt[1] * s, 1.0f * s, paint);
                }

                // Glossy specular dot
                paint.setColor(goldLight);
                canvas.drawCircle(-4.2f * s, -4.2f * s, 1.5f * s, paint);

                // Leafy calyx crown at top
                path.reset();
                path.moveTo(-7.2f * s, -6.2f * s);
                path.lineTo(-3.2f * s, -9.8f * s);
                path.lineTo(0f, -7.4f * s);
                path.lineTo(3.2f * s, -9.8f * s);
                path.lineTo(7.2f * s, -6.2f * s);
                path.lineTo(3.0f * s, -4.6f * s);
                path.lineTo(0f, -3.5f * s);
                path.lineTo(-3.0f * s, -4.6f * s);
                path.close();
                paint.setColor(Color.parseColor("#4ADE80"));
                canvas.drawPath(path, paint);
                strokePaint.setColor(outline);
                strokePaint.setStrokeWidth(1.2f * s);
                canvas.drawPath(path, strokePaint);

                // Tiny stem stub
                strokePaint.setColor(Color.parseColor("#15803D"));
                strokePaint.setStrokeWidth(1.8f * s);
                canvas.drawLine(0f, -8.5f * s, 0f, -12.0f * s, strokePaint);
                break;
            }
            case POWERUP_BANANA: {
                // Iconic crescent Golden Banana
                path.reset();
                path.moveTo(-10.5f * s, 4.8f * s);
                path.cubicTo(-4.0f * s, 12.2f * s, 8.8f * s, 8.5f * s, 11.2f * s, -8.5f * s);
                path.lineTo(8.5f * s, -10.8f * s);
                path.cubicTo(5.2f * s, 1.8f * s, -2.8f * s, 4.5f * s, -9.8f * s, 2.2f * s);
                path.close();

                paint.setColor(goldMain);
                canvas.drawPath(path, paint);
                strokePaint.setColor(outline);
                strokePaint.setStrokeWidth(1.7f * s);
                canvas.drawPath(path, strokePaint);

                // Inner ridge highlight along curve
                strokePaint.setColor(goldLight);
                strokePaint.setStrokeWidth(1.6f * s);
                path.reset();
                path.moveTo(-6.2f * s, 4.8f * s);
                path.quadTo(3.0f * s, 6.2f * s, 8.2f * s, -4.8f * s);
                canvas.drawPath(path, strokePaint);

                // Dark stem cap & bottom tip
                paint.setColor(Color.parseColor("#78350F"));
                canvas.drawCircle(9.8f * s, -9.6f * s, 1.8f * s, paint);
                canvas.drawCircle(-10.4f * s, 3.6f * s, 1.5f * s, paint);
                break;
            }
            case POWERUP_CHERRY: {
                // Arching twin stems joined at top
                strokePaint.setColor(Color.parseColor("#16A34A"));
                strokePaint.setStrokeWidth(1.9f * s);
                path.reset();
                path.moveTo(-5.2f * s, 3.5f * s);
                path.quadTo(-4.5f * s, -6.5f * s, 2.0f * s, -10.5f * s);
                path.moveTo(5.6f * s, 5.2f * s);
                path.quadTo(7.5f * s, -4.5f * s, 2.0f * s, -10.5f * s);
                canvas.drawPath(path, strokePaint);

                // Small emerald leaf at stem top
                path.reset();
                path.moveTo(2.0f * s, -10.5f * s);
                path.quadTo(8.5f * s, -12.8f * s, 9.8f * s, -7.2f * s);
                path.quadTo(4.8f * s, -6.8f * s, 2.0f * s, -10.5f * s);
                path.close();
                paint.setColor(Color.parseColor("#4ADE80"));
                canvas.drawPath(path, paint);
                strokePaint.setColor(outline);
                strokePaint.setStrokeWidth(1.2f * s);
                canvas.drawPath(path, strokePaint);

                // Left glossy Golden Cherry
                paint.setColor(goldMain);
                canvas.drawCircle(-5.5f * s, 5.2f * s, 5.4f * s, paint);
                strokePaint.setColor(outline);
                strokePaint.setStrokeWidth(1.6f * s);
                canvas.drawCircle(-5.5f * s, 5.2f * s, 5.4f * s, strokePaint);
                paint.setColor(Color.WHITE);
                canvas.drawCircle(-7.2f * s, 3.4f * s, 1.5f * s, paint);

                // Right glossy Golden Cherry
                paint.setColor(Color.parseColor("#F59E0B"));
                canvas.drawCircle(5.5f * s, 6.2f * s, 5.4f * s, paint);
                strokePaint.setColor(outline);
                canvas.drawCircle(5.5f * s, 6.2f * s, 5.4f * s, strokePaint);
                paint.setColor(goldLight);
                canvas.drawCircle(3.8f * s, 4.4f * s, 1.6f * s, paint);
                break;
            }
            case POWERUP_BISCUIT: {
                // Classic scalloped square-round Golden Butter Biscuit with perforated holes
                float bw = 10.0f * s, bh = 8.4f * s;
                paint.setColor(goldDeep);
                // Scalloped baked edges around perimeter
                for (int i = -2; i <= 2; i++) {
                    canvas.drawCircle(i * 3.8f * s, -bh, 2.3f * s, paint);
                    canvas.drawCircle(i * 3.8f * s, bh, 2.3f * s, paint);
                }
                for (int j = -1; j <= 1; j++) {
                    canvas.drawCircle(-bw, j * 4.2f * s, 2.3f * s, paint);
                    canvas.drawCircle(bw, j * 4.2f * s, 2.3f * s, paint);
                }
                // Main crisp golden biscuit body
                rect.set(-bw, -bh, bw, bh);
                paint.setColor(goldMain);
                canvas.drawRoundRect(rect, 3.0f * s, 3.0f * s, paint);
                strokePaint.setColor(outline);
                strokePaint.setStrokeWidth(1.6f * s);
                canvas.drawRoundRect(rect, 3.0f * s, 3.0f * s, strokePaint);

                // Inner embossed rectangle rim
                rect.set(-bw + 2.4f * s, -bh + 2.2f * s, bw - 2.4f * s, bh - 2.2f * s);
                strokePaint.setColor(goldLight);
                strokePaint.setStrokeWidth(1.1f * s);
                canvas.drawRoundRect(rect, 1.8f * s, 1.8f * s, strokePaint);

                // Classic 3x2 biscuit docking holes
                paint.setColor(Color.parseColor("#92400E"));
                for (int c = -1; c <= 1; c++) {
                    for (int r = -1; r <= 1; r += 2) {
                        canvas.drawCircle(c * 4.2f * s, r * 2.5f * s, 1.15f * s, paint);
                    }
                }
                break;
            }
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        canvas.restore();
    }

    // =========================================================================
    // 2. GROUND DROP RENDERING (HOVERING GOLDEN HALO + SPARKLES + ICON)
    // =========================================================================
    public static void drawGroundPowerUp(Canvas canvas, float x, float y, int type, float dp, float phase,
                                         Paint paint, Paint strokePaint, Path path, RectF rect) {
        float hover = (float) Math.sin(phase * 2.8f) * 3.0f * dp;
        float pulse = 1.0f + 0.08f * (float) Math.sin(phase * 3.4f);
        float cy = y + hover;
        int accent = getAccentColor(type);

        // Ground shadow
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#44000000"));
        canvas.drawOval(x - 16f * dp, y + 11f * dp, x + 16f * dp, y + 19f * dp, paint);

        // Soft glowing golden outer aura
        paint.setColor(accent);
        paint.setAlpha(45);
        canvas.drawCircle(x, cy, 24f * dp * pulse, paint);
        paint.setAlpha(85);
        canvas.drawCircle(x, cy, 18f * dp * pulse, paint);
        paint.setAlpha(255);

        // Dark contrast medallion behind icon so gold pops on Light, Dark & AMOLED playgrounds
        paint.setColor(Color.parseColor("#D90F172A"));
        canvas.drawCircle(x, cy, 16.5f * dp, paint);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.parseColor("#FDE047"));
        strokePaint.setStrokeWidth(2.2f * dp);
        canvas.drawCircle(x, cy, 16.5f * dp, strokePaint);

        // 4 Orbiting sparkle stars
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#FEF08A"));
        for (int i = 0; i < 4; i++) {
            float a = phase * 1.4f + i * (float) (Math.PI * 0.5);
            float sx = x + (float) Math.cos(a) * 21f * dp;
            float sy = cy + (float) Math.sin(a) * 21f * dp;
            canvas.drawCircle(sx, sy, 2.0f * dp, paint);
        }

        // Actual Golden Power-Up icon
        drawPowerUpIcon(canvas, x, cy, 1.02f * dp, type, paint, strokePaint, path, rect);
    }

    // =========================================================================
    // 3. SHADOW SOLDIER RENDERER (DEPLOYED BY GOLDEN BISCUIT)
    // =========================================================================
    public static void drawShadowSoldier(Canvas canvas, float x, float y, float r, float angleRad,
                                         float walkPhase, float slashPhase, float dp, float starPhase,
                                         Paint paint, Paint strokePaint, Path path, RectF rect) {
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate((float) Math.toDegrees(angleRad));

        // Smokey violet/cyan shadow aura beneath soldier
        float auraPulse = 1.0f + 0.12f * (float) Math.sin(starPhase * 6f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#557C3AED"));
        canvas.drawCircle(0, 0, r * 1.38f * auraPulse, paint);
        paint.setColor(Color.parseColor("#4406B6D4"));
        canvas.drawCircle(-r * 0.25f, 0, r * 1.08f, paint);

        // Flowing shadow cloak tail trailing behind
        float wave = (float) Math.sin(walkPhase * 1.6f) * r * 0.28f;
        path.reset();
        path.moveTo(-r * 0.2f, -r * 0.78f);
        path.lineTo(-r * 1.65f, -r * 0.35f + wave);
        path.lineTo(-r * 1.35f, 0f);
        path.lineTo(-r * 1.65f, r * 0.35f - wave);
        path.lineTo(-r * 0.2f, r * 0.78f);
        path.close();
        paint.setColor(Color.parseColor("#0B0618"));
        canvas.drawPath(path, paint);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.parseColor("#A855F7"));
        strokePaint.setStrokeWidth(1.8f * dp);
        canvas.drawPath(path, strokePaint);

        // Shadow knight shoulders & torso
        rect.set(-r * 0.44f, -r * 0.88f, r * 0.44f, r * 0.88f);
        paint.setColor(Color.parseColor("#140B29"));
        canvas.drawRoundRect(rect, r * 0.35f, r * 0.35f, paint);
        canvas.drawRoundRect(rect, r * 0.35f, r * 0.35f, strokePaint);

        // Twin glowing shadow daggers with slash swing
        float swing = (float) Math.sin(slashPhase * Math.PI) * 58f;
        for (int side = -1; side <= 1; side += 2) {
            canvas.save();
            canvas.translate(r * 0.22f, side * r * 0.65f);
            canvas.rotate(side * -swing);
            path.reset();
            path.moveTo(r * 0.2f, -r * 0.14f);
            path.lineTo(r * 1.75f, 0f);
            path.lineTo(r * 0.2f, r * 0.14f);
            path.close();
            paint.setColor(Color.parseColor("#22D3EE"));
            canvas.drawPath(path, paint);
            strokePaint.setColor(Color.parseColor("#083344"));
            strokePaint.setStrokeWidth(1.4f * dp);
            canvas.drawPath(path, strokePaint);
            canvas.restore();
        }

        // Shadow helmet & glowing cyan eyes
        paint.setColor(Color.parseColor("#070312"));
        canvas.drawCircle(0, 0, r * 0.62f, paint);
        strokePaint.setColor(Color.parseColor("#38BDF8"));
        strokePaint.setStrokeWidth(1.8f * dp);
        canvas.drawCircle(0, 0, r * 0.62f, strokePaint);

        paint.setColor(Color.parseColor("#67E8F9"));
        canvas.drawCircle(r * 0.32f, -r * 0.20f, r * 0.13f, paint);
        canvas.drawCircle(r * 0.32f, r * 0.20f, r * 0.13f, paint);

        canvas.restore();
    }

    // =========================================================================
    // 4. BOTTOM-CENTER ACTIVE POWER-UP SMART PILL HUD (MATCHING APP UI THEME)
    // =========================================================================
    public static void drawActivePowerUpHud(Canvas canvas, float screenW, float screenH, float dp,
                                            int activeType, long remainingMs, int shadowKillsLeft,
                                            int hudPillBgColor, int hudBoxBgColor, int hudTitleColor, int hudSubTextColor,
                                            Paint paint, Paint strokePaint, Paint textPaint, Paint subTextPaint,
                                            Path path, RectF rect) {
        if (activeType < 0) return;

        String statusStr;
        float progress;
        if (activeType == POWERUP_BISCUIT) {
            statusStr = shadowKillsLeft + "/4 Left";
            progress = Math.max(0f, Math.min(1f, shadowKillsLeft / 4f));
        } else {
            long total = Math.max(1L, getDurationMs(activeType));
            progress = Math.max(0f, Math.min(1f, remainingMs / (float) total));
            statusStr = String.format(Locale.US, "%.1fs", Math.max(0L, remainingMs) / 1000f);
        }

        String titleStr = getName(activeType) + " • " + statusStr;
        String subStr = getEffectSubtitle(activeType);

        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTextSize(13.5f * dp);
        subTextPaint.setTextAlign(Paint.Align.LEFT);
        subTextPaint.setTextSize(10.2f * dp);

        float textWidth = Math.max(textPaint.measureText(titleStr), subTextPaint.measureText(subStr));
        float padStart = 6f * dp, boxSize = 36f * dp, textMarginStart = 10f * dp, padEnd = 20f * dp, pillH = 48f * dp;
        float pillW = padStart + boxSize + textMarginStart + textWidth + padEnd;
        float leftX = (screenW - pillW) / 2f;
        float topY = screenH - pillH - 14f * dp;
        int accent = getAccentColor(activeType);

        // Drop shadow matching top HUD pills
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#2A000000"));
        rect.set(leftX, topY + 2.5f * dp, leftX + pillW, topY + pillH + 2.5f * dp);
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, paint);

        // Main pill body (matches main app theme HUD pill!)
        rect.set(leftX, topY, leftX + pillW, topY + pillH);
        paint.setColor(hudPillBgColor);
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, paint);

        // Golden glow rim around active pill
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(accent);
        strokePaint.setStrokeWidth(1.8f * dp);
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, strokePaint);

        // Left squircle icon container matching top HUD pills
        float boxLeft = leftX + padStart, boxTop = topY + (pillH - boxSize) / 2f;
        rect.set(boxLeft, boxTop, boxLeft + boxSize, boxTop + boxSize);
        paint.setColor(hudBoxBgColor);
        canvas.drawRoundRect(rect, 11f * dp, 11f * dp, paint);
        strokePaint.setColor(Color.parseColor("#CA8A04"));
        strokePaint.setStrokeWidth(1.2f * dp);
        canvas.drawRoundRect(rect, 11f * dp, 11f * dp, strokePaint);

        // Draw the exact matching Golden Power-Up icon inside the squircle box
        drawPowerUpIcon(canvas, boxLeft + boxSize / 2f, boxTop + boxSize / 2f, 0.92f * dp, activeType, paint, strokePaint, path, rect);

        // Title + Subtitle
        float textX = boxLeft + boxSize + textMarginStart;
        textPaint.setColor(hudTitleColor);
        canvas.drawText(titleStr, textX, topY + 20.5f * dp, textPaint);
        subTextPaint.setColor(hudSubTextColor);
        canvas.drawText(subStr, textX, topY + 34.5f * dp, subTextPaint);

        // Crisp progress bar along bottom of text area
        float barLeft = textX, barRight = leftX + pillW - padEnd;
        float barTop = topY + 39.5f * dp, barH = 3.2f * dp;
        paint.setColor(Color.parseColor("#3394A3B8"));
        rect.set(barLeft, barTop, barRight, barTop + barH);
        canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);

        paint.setColor(accent);
        rect.set(barLeft, barTop, barLeft + (barRight - barLeft) * progress, barTop + barH);
        canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
    }

    // =========================================================================
    // 5. INSTANT CACHED ANGELIC DIVINE CHOIR + GOLDEN HARP SFX (0ms DELAY)
    // =========================================================================
    private static volatile short[] cachedNormalPcm = null;
    private static volatile short[] cachedBiscuitPcm = null;

    public static void prewarmAudio(ExecutorService audioExecutor) {
        if (audioExecutor == null) return;
        audioExecutor.execute(() -> {
            if (cachedNormalPcm == null) cachedNormalPcm = buildDivinePcm(false);
            if (cachedBiscuitPcm == null) cachedBiscuitPcm = buildDivinePcm(true);
        });
    }

    private static short[] buildDivinePcm(boolean isBiscuit) {
        final int sampleRate = 16000;
        final int durationMs = 1000;
        final int numSamples = (sampleRate * durationMs) / 1000;

        final double transpose = isBiscuit ? 1.12246 : 1.0;
        final double[] choirFreqs = {
                261.63 * transpose, // C4
                392.00 * transpose, // G4
                493.88 * transpose, // B4
                587.33 * transpose, // D5
                659.25 * transpose  // E5
        };
        final double[] harpFreqs = {
                523.25 * transpose, 659.25 * transpose, 783.99 * transpose,
                987.77 * transpose, 1046.50 * transpose, 1318.51 * transpose,
                1567.98 * transpose
        };

        double[] choirPhaseA = new double[choirFreqs.length];
        double[] choirPhaseB = new double[choirFreqs.length];
        double[] dry = new double[numSamples];
        double[] wet = new double[numSamples];
        short[] pcm = new short[numSamples];

        double shimP1 = 0.0, shimP2 = 0.0;
        final double twoPi = 2.0 * Math.PI;
        final double invSr = 1.0 / sampleRate;

        for (int i = 0; i < numSamples; i++) {
            double t = i * invSr;

            // 1. Instant angelic choir swell (fast 45ms bloom so it hits immediately)
            double att = Math.min(1.0, t / 0.045);
            double choirEnv = att * Math.exp(-Math.max(0.0, t - 0.045) * 2.35);
            double vib = 1.0 + 0.004 * Math.sin(twoPi * 5.2 * t);

            double choirSum = 0.0;
            for (int v = 0; v < choirFreqs.length; v++) {
                double f = choirFreqs[v] * vib;
                choirPhaseA[v] += twoPi * (f * 0.9972) * invSr;
                choirPhaseB[v] += twoPi * (f * 1.0028) * invSr;
                double pA = choirPhaseA[v], pB = choirPhaseB[v];
                choirSum += (Math.sin(pA) + Math.sin(pB)) * 0.36
                        + Math.sin(2.0 * pA) * 0.14;
            }
            choirSum = (choirSum / choirFreqs.length) * choirEnv * 0.95;

            // 2. Immediate ascending golden harp cascade (first pluck hits at t = 0ms)
            double harpSum = 0.0;
            for (int k = 0; k < harpFreqs.length; k++) {
                double dt = t - (k * 0.032);
                if (dt < 0.0 || dt > 0.65) continue;
                double hEnv = Math.min(1.0, dt / 0.003) * Math.exp(-dt * 5.2);
                double w = twoPi * harpFreqs[k] * dt;
                harpSum += (Math.sin(w) * 0.75 + Math.sin(2.0 * w) * 0.25) * hEnv;
            }
            harpSum *= 0.30;

            // 3. Instant crystalline bell sparkle + heavenly halo shimmer
            shimP1 += twoPi * (2093.00 * transpose) * invSr; // C7
            shimP2 += twoPi * (2637.02 * transpose) * invSr; // E7
            double bellTransient = Math.exp(-t * 14.0) * 0.28;
            double haloTail = Math.min(1.0, t / 0.06) * Math.exp(-t * 3.2) * 0.14;
            double shimmer = (Math.sin(shimP1) * 0.6 + Math.sin(shimP2) * 0.4) * (bellTransient + haloTail);

            dry[i] = choirSum + harpSum + shimmer;
        }

        // 4. Lush cathedral echo + clean tail fade
        final int d1 = 683, d2 = 1103, d3 = 1601;
        final int tailSamples = (sampleRate * 110) / 1000;
        for (int i = 0; i < numSamples; i++) {
            double r = dry[i];
            if (i >= d1) r += wet[i - d1] * 0.32;
            if (i >= d2) r += wet[i - d2] * 0.23;
            if (i >= d3) r += wet[i - d3] * 0.17;
            wet[i] = r;

            double tailFade = (i > numSamples - tailSamples)
                    ? ((double) (numSamples - i) / tailSamples) : 1.0;
            pcm[i] = (short) (Math.tanh(r * 0.92) * tailFade * 24000);
        }
        return pcm;
    }

    public static void playPowerUpSound(ExecutorService audioExecutor, boolean musicEnabled, final int type) {
        if (!musicEnabled || audioExecutor == null) return;
        audioExecutor.execute(() -> {
            AudioTrack track = null;
            try {
                final boolean isBiscuit = (type == POWERUP_BISCUIT);
                short[] pcm = isBiscuit ? cachedBiscuitPcm : cachedNormalPcm;
                if (pcm == null) {
                    pcm = buildDivinePcm(isBiscuit);
                    if (isBiscuit) cachedBiscuitPcm = pcm; else cachedNormalPcm = pcm;
                }

                final int sampleRate = 16000;
                final int byteSize = pcm.length * 2;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    AudioTrack.Builder builder = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_GAME)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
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
                track.write(pcm, 0, pcm.length);
                track.play();
                Thread.sleep(1040L);
            } catch (Exception ignored) {
            } finally {
                if (track != null) {
                    try { track.stop(); } catch (Exception ignored) {}
                    try { track.release(); } catch (Exception ignored) {}
                }
            }
        });
    }
}