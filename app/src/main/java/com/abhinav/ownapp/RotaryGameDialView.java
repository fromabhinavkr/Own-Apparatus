package com.abhinav.ownapp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.Build;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

public class RotaryGameDialView extends View {

    public static class GameSlot {
        public final String title;
        public final String category;
        public final boolean isRetro;
        public final Bitmap sourceBitmap;

        public GameSlot(String title, String category, boolean isRetro, Bitmap sourceBitmap) {
            this.title = title;
            this.category = category;
            this.isRetro = isRetro;
            this.sourceBitmap = sourceBitmap;
        }
    }

    public interface DialListener {
        void onGameFocused(int index, GameSlot slot);
        void onGameLaunched(int index, GameSlot slot);
    }

    // Geometry constants (angles in Android Canvas degrees: 0 = 3 o'clock, +90 = 6 o'clock, CW is positive)
    private static final float FIRST_SLOT_ANGLE = -14f;
    private static final float SLOT_STEP_ANGLE = 35f;
    private static final float STOP_LEVER_ANGLE = 56f;
    private static final float EFFECTIVE_STOP_ANGLE = 42f;
    private static final float MAX_CCW_RUBBER = -12f;

    // Accent colors
    private static final int RETRO_ACCENT = Color.parseColor("#FF9F0A");
    private static final int SPECIAL_ACCENT = Color.parseColor("#5E5CE6");
    private static final int LAUNCH_READY_COLOR = Color.parseColor("#30D158");

    // Theme palette
    private int themeState = 2; // 0 = Light, 1 = Dark, 2 = Star AMOLED
    private int bezelOuterColor;
    private int bezelInnerColor;
    private int wellBgColor;
    private int wellRingColor;
    private int rotorTopColor;
    private int rotorBottomColor;
    private int rotorStrokeColor;
    private int holeRimColor;
    private int hubTopColor;
    private int hubBottomColor;
    private int hubStrokeColor;
    private int hubTextColor;
    private int hubSubTextColor;
    private int tickMarkColor;
    private int leverStartColor;
    private int leverEndColor;
    private int leverStrokeColor;
    private int slotIndexTextColor;

    // Game slots & cached bitmaps
    private final List<GameSlot> slots = new ArrayList<>();
    private Bitmap[] scaledHoleBitmaps = new Bitmap[0];
    private Bitmap[] scaledHubBitmaps = new Bitmap[0];
    private DialListener listener;

    // Dimensions (all computed proportionally to dialRadius for full DPI independence)
    private float cx, cy;
    private float dialRadius;
    private float ringRadius;
    private float holeRadius;
    private float hubRadius;

    // Interaction & physics state
    private int selectedIndex = 0;
    private int draggingSlotIndex = -1;
    private float currentAngle = 0f;
    private float maxDialAngle = 56f;
    private float angularVelocity = 0f;
    private float lastTouchAngle = 0f;
    private float downX, downY;
    private long lastMoveTimeMs = 0L;
    private boolean isDraggingWheel = false;
    private boolean isPressingCenter = false;
    private boolean movedPastSlop = false;
    private boolean reachedStop = false;
    private boolean isCoasting = false;
    private boolean isRecoiling = false;
    private boolean launchAfterRecoil = false;
    private boolean isLaunching = false;
    private int lastTickBucket = 0;
    private float touchSlop;

    // Micro-animations
    private float hubScale = 1f;
    private float hubScaleTarget = 1f;
    private float stopGlow = 0f;
    private long lastFrameTimeMs = 0L;
    private boolean animScheduled = false;

    // Reusable drawing objects (zero allocation in onDraw)
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    private final Path rotorPath = new Path();
    private final Path leverPath = new Path();
    private final Path engravedTextPath = new Path();
    private final RectF progressArcRect = new RectF();
    private final RectF tempRect = new RectF();
    private final Rect textBounds = new Rect();

    private Shader bezelShader;
    private Shader wellShader;
    private Shader rotorShader;
    private Shader hubShader;
    private Shader leverShader;

    // Sound engine
    private boolean soundEnabled = true;
    private MechanicalSoundEngine soundEngine;

    private final Runnable frameRunnable = new Runnable() {
        @Override
        public void run() {
            animScheduled = false;
            stepPhysics();
        }
    };

    public RotaryGameDialView(Context context) {
        super(context);
        init(context);
    }

    public RotaryGameDialView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public RotaryGameDialView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setFocusable(true);
        setClickable(true);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        subTextPaint.setTextAlign(Paint.Align.CENTER);
        subTextPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        applyThemePalette(themeState);
        soundEngine = new MechanicalSoundEngine(context.getApplicationContext());
    }

    public void setDialListener(DialListener listener) {
        this.listener = listener;
    }

    public void setSoundEnabled(boolean enabled) {
        this.soundEnabled = enabled;
    }

    public boolean isSoundEnabled() {
        return soundEnabled;
    }

    public void playPreviewClick() {
        if (soundEnabled && soundEngine != null) {
            soundEngine.playStopClack();
        }
    }

    public void setThemeState(int themeState) {
        this.themeState = themeState;
        applyThemePalette(themeState);
        rebuildShaders();
        invalidate();
    }

    public void setGameSlots(List<GameSlot> newSlots) {
        slots.clear();
        if (newSlots != null) {
            slots.addAll(newSlots);
        }
        if (selectedIndex >= slots.size()) {
            selectedIndex = 0;
        }
        rebuildScaledBitmaps();
        invalidate();
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public void setSelectedIndex(int index, boolean notify) {
        if (slots.isEmpty()) return;
        int clamped = Math.max(0, Math.min(index, slots.size() - 1));
        if (clamped != selectedIndex || notify) {
            selectedIndex = clamped;
            hubScale = 0.92f;
            hubScaleTarget = 1.0f;
            scheduleFrame();
            if (notify && listener != null) {
                listener.onGameFocused(selectedIndex, slots.get(selectedIndex));
            }
            invalidate();
        }
    }

    public void resetAfterReturn() {
        isLaunching = false;
        isDraggingWheel = false;
        isPressingCenter = false;
        isCoasting = false;
        isRecoiling = false;
        launchAfterRecoil = false;
        reachedStop = false;
        draggingSlotIndex = -1;
        currentAngle = 0f;
        angularVelocity = 0f;
        stopGlow = 0f;
        hubScale = 1f;
        hubScaleTarget = 1f;
        invalidate();
    }

    private void applyThemePalette(int state) {
        if (state == 0) { // Light Mode
            bezelOuterColor = Color.parseColor("#E3ECF5");
            bezelInnerColor = Color.parseColor("#CBD9E8");
            wellBgColor = Color.parseColor("#F4F7FB");
            wellRingColor = Color.parseColor("#C7D5E4");
            rotorTopColor = Color.argb(232, 134, 170, 201);
            rotorBottomColor = Color.argb(238, 108, 146, 180);
            rotorStrokeColor = Color.parseColor("#FFFFFF");
            holeRimColor = Color.parseColor("#FFFFFF");
            hubTopColor = Color.parseColor("#FFFFFF");
            hubBottomColor = Color.parseColor("#F1F5F9");
            hubStrokeColor = Color.parseColor("#B8CBE0");
            hubTextColor = Color.parseColor("#1C1C1E");
            hubSubTextColor = Color.parseColor("#5B6B7C");
            tickMarkColor = Color.parseColor("#94A8BE");
            leverStartColor = Color.parseColor("#E8C56E");
            leverEndColor = Color.parseColor("#B8892E");
            leverStrokeColor = Color.parseColor("#8A641D");
            slotIndexTextColor = Color.parseColor("#5C7085");
        } else if (state == 1) { // Standard Dark Mode
            bezelOuterColor = Color.parseColor("#2A2A2E");
            bezelInnerColor = Color.parseColor("#1D1D20");
            wellBgColor = Color.parseColor("#141417");
            wellRingColor = Color.parseColor("#303036");
            rotorTopColor = Color.argb(226, 48, 48, 54);
            rotorBottomColor = Color.argb(234, 34, 34, 39);
            rotorStrokeColor = Color.parseColor("#4A4A52");
            holeRimColor = Color.parseColor("#5A5A64");
            hubTopColor = Color.parseColor("#28282C");
            hubBottomColor = Color.parseColor("#1E1E22");
            hubStrokeColor = Color.parseColor("#3E3E45");
            hubTextColor = Color.WHITE;
            hubSubTextColor = Color.parseColor("#A1A1AA");
            tickMarkColor = Color.parseColor("#484850");
            leverStartColor = Color.parseColor("#E5C068");
            leverEndColor = Color.parseColor("#A67C28");
            leverStrokeColor = Color.parseColor("#F5DF9E");
            slotIndexTextColor = Color.parseColor("#8E8E98");
        } else { // Star Mode (AMOLED Pure Black)
            bezelOuterColor = Color.parseColor("#19191D");
            bezelInnerColor = Color.parseColor("#0B0B0D");
            wellBgColor = Color.parseColor("#050507");
            wellRingColor = Color.parseColor("#25252B");
            rotorTopColor = Color.argb(228, 30, 30, 36);
            rotorBottomColor = Color.argb(236, 18, 18, 22);
            rotorStrokeColor = Color.parseColor("#3B3B44");
            holeRimColor = Color.parseColor("#4C4C56");
            hubTopColor = Color.parseColor("#17171B");
            hubBottomColor = Color.parseColor("#0C0C0F");
            hubStrokeColor = Color.parseColor("#32323A");
            hubTextColor = Color.WHITE;
            hubSubTextColor = Color.parseColor("#8E8E96");
            tickMarkColor = Color.parseColor("#36363F");
            leverStartColor = Color.parseColor("#E8C46A");
            leverEndColor = Color.parseColor("#9C7422");
            leverStrokeColor = Color.parseColor("#F2D98D");
            slotIndexTextColor = Color.parseColor("#757580");
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int wMode = MeasureSpec.getMode(widthMeasureSpec);
        int wSize = MeasureSpec.getSize(widthMeasureSpec);
        int hMode = MeasureSpec.getMode(heightMeasureSpec);
        int hSize = MeasureSpec.getSize(heightMeasureSpec);

        int defaultSize = Math.round(300 * getResources().getDisplayMetrics().density);
        int width = (wMode == MeasureSpec.UNSPECIFIED) ? defaultSize : wSize;
        int height = (hMode == MeasureSpec.UNSPECIFIED) ? defaultSize : hSize;

        if (wMode == MeasureSpec.AT_MOST && hMode == MeasureSpec.AT_MOST) {
            int size = Math.min(width, height);
            setMeasuredDimension(size, size);
        } else {
            setMeasuredDimension(width, height);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;

        cx = w * 0.5f;
        cy = h * 0.5f;
        float minDim = Math.min(w - getPaddingLeft() - getPaddingRight(),
                h - getPaddingTop() - getPaddingBottom());
        dialRadius = Math.max(40f, minDim * 0.475f);
        ringRadius = dialRadius * 0.72f;
        holeRadius = dialRadius * 0.172f;
        hubRadius = dialRadius * 0.44f;

        rebuildPaths();
        rebuildShaders();
        rebuildScaledBitmaps();
    }

    private void rebuildPaths() {
        rotorPath.reset();
        rotorPath.setFillType(Path.FillType.EVEN_ODD);
        float rotorOuter = dialRadius * 0.93f;
        float rotorInner = hubRadius * 1.03f;
        rotorPath.addCircle(0f, 0f, rotorOuter, Path.Direction.CW);
        rotorPath.addCircle(0f, 0f, rotorInner, Path.Direction.CCW);

        int count = Math.max(8, slots.size());
        for (int i = 0; i < count; i++) {
            float angleRad = (float) Math.toRadians(getSlotAngle(i));
            float hx = (float) Math.cos(angleRad) * ringRadius;
            float hy = (float) Math.sin(angleRad) * ringRadius;
            rotorPath.addCircle(hx, hy, holeRadius, Path.Direction.CCW);
        }

        float arcR = dialRadius * 0.962f;
        progressArcRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR);

        engravedTextPath.reset();
        float textArcR = dialRadius * 0.73f;
        tempRect.set(cx - textArcR, cy - textArcR, cx + textArcR, cy + textArcR);
        engravedTextPath.addArc(tempRect, 98f, -38f);

        leverPath.reset();
        float outerEdge = dialRadius * 1.015f;
        float innerTip = dialRadius * 0.57f;
        float halfBaseW = dialRadius * 0.068f;
        float halfTipW = dialRadius * 0.036f;

        leverPath.moveTo(outerEdge, -halfBaseW);
        leverPath.quadTo(dialRadius * 0.80f, -halfBaseW * 0.72f, innerTip, -halfTipW);
        leverPath.arcTo(
                new RectF(innerTip - halfTipW, -halfTipW, innerTip + halfTipW, halfTipW),
                -90f, -180f, false
        );
        leverPath.quadTo(dialRadius * 0.80f, halfBaseW * 0.72f, outerEdge, halfBaseW);
        leverPath.arcTo(
                new RectF(outerEdge - halfBaseW * 0.6f, -halfBaseW, outerEdge + halfBaseW * 0.6f, halfBaseW),
                90f, -180f, false
        );
        leverPath.close();
    }

    private void rebuildShaders() {
        if (dialRadius <= 0f) return;

        bezelShader = new LinearGradient(
                cx - dialRadius, cy - dialRadius,
                cx + dialRadius, cy + dialRadius,
                bezelOuterColor, bezelInnerColor, Shader.TileMode.CLAMP
        );

        wellShader = new RadialGradient(
                cx, cy, dialRadius * 0.94f,
                new int[]{wellBgColor, wellBgColor, bezelInnerColor},
                new float[]{0f, 0.82f, 1f},
                Shader.TileMode.CLAMP
        );

        rotorShader = new LinearGradient(
                -dialRadius, -dialRadius, dialRadius, dialRadius,
                rotorTopColor, rotorBottomColor, Shader.TileMode.CLAMP
        );

        hubShader = new LinearGradient(
                cx - hubRadius, cy - hubRadius,
                cx + hubRadius, cy + hubRadius,
                hubTopColor, hubBottomColor, Shader.TileMode.CLAMP
        );

        leverShader = new LinearGradient(
                dialRadius * 0.55f, -dialRadius * 0.07f,
                dialRadius * 1.02f, dialRadius * 0.07f,
                leverStartColor, leverEndColor, Shader.TileMode.CLAMP
        );
    }

    private void rebuildScaledBitmaps() {
        recycleBitmaps(scaledHoleBitmaps);
        recycleBitmaps(scaledHubBitmaps);

        int n = slots.size();
        scaledHoleBitmaps = new Bitmap[n];
        scaledHubBitmaps = new Bitmap[n];
        if (n == 0 || dialRadius <= 0f) return;

        int holePx = Math.max(24, Math.round(holeRadius * 1.62f));
        int hubPx = Math.max(32, Math.round(hubRadius * 0.94f));

        for (int i = 0; i < n; i++) {
            Bitmap src = slots.get(i).sourceBitmap;
            if (src != null && !src.isRecycled()) {
                scaledHoleBitmaps[i] = scaleKeepingAspect(src, holePx);
                scaledHubBitmaps[i] = scaleKeepingAspect(src, hubPx);
            }
        }
    }

    private Bitmap scaleKeepingAspect(Bitmap src, int maxDim) {
        int sw = src.getWidth();
        int sh = src.getHeight();
        if (sw <= 0 || sh <= 0) return null;
        float scale = Math.min((float) maxDim / sw, (float) maxDim / sh);
        int dw = Math.max(1, Math.round(sw * scale));
        int dh = Math.max(1, Math.round(sh * scale));
        try {
            return Bitmap.createScaledBitmap(src, dw, dh, true);
        } catch (OutOfMemoryError e) {
            return src;
        }
    }

    private void recycleBitmaps(Bitmap[] arr) {
        if (arr == null) return;
        for (int i = 0; i < arr.length; i++) {
            Bitmap b = arr[i];
            if (b != null && !b.isRecycled()) {
                boolean isSource = false;
                for (GameSlot slot : slots) {
                    if (slot.sourceBitmap == b) {
                        isSource = true;
                        break;
                    }
                }
                if (!isSource) {
                    b.recycle();
                }
            }
            arr[i] = null;
        }
    }

    private float getSlotAngle(int index) {
        return FIRST_SLOT_ANGLE - (index * SLOT_STEP_ANGLE);
    }

    private float getMaxDialAngleForSlot(int index) {
        return EFFECTIVE_STOP_ANGLE - getSlotAngle(index);
    }

    private int getAccentForSlot(int index) {
        if (index >= 0 && index < slots.size()) {
            return slots.get(index).isRetro ? RETRO_ACCENT : SPECIAL_ACCENT;
        }
        return RETRO_ACCENT;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (dialRadius <= 0f) return;

        // 1. Outer bezel drop shadow + satin metallic bezel
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(themeState == 0 ? Color.argb(30, 15, 23, 42) : Color.argb(110, 0, 0, 0));
        canvas.drawCircle(cx, cy + dialRadius * 0.028f, dialRadius * 1.005f, paint);

        paint.setShader(bezelShader);
        canvas.drawCircle(cx, cy, dialRadius, paint);
        paint.setShader(null);

        strokePaint.setColor(wellRingColor);
        strokePaint.setStrokeWidth(Math.max(1.5f, dialRadius * 0.01f));
        canvas.drawCircle(cx, cy, dialRadius - strokePaint.getStrokeWidth() * 0.5f, strokePaint);

        // 2. Subtle precision dial tick marks around the outer bezel
        strokePaint.setColor(tickMarkColor);
        float tickOuter = dialRadius * 0.985f;
        float tickInnerMinor = dialRadius * 0.955f;
        float tickInnerMajor = dialRadius * 0.942f;
        for (int deg = 0; deg < 360; deg += 6) {
            boolean major = (deg % 30 == 0);
            strokePaint.setStrokeWidth(Math.max(1f, dialRadius * (major ? 0.010f : 0.005f)));
            double rad = Math.toRadians(deg);
            float cos = (float) Math.cos(rad);
            float sin = (float) Math.sin(rad);
            float rIn = major ? tickInnerMajor : tickInnerMinor;
            canvas.drawLine(cx + cos * rIn, cy + sin * rIn, cx + cos * tickOuter, cy + sin * tickOuter, strokePaint);
        }

        // 3. Recessed stationary dial well
        paint.setShader(wellShader);
        canvas.drawCircle(cx, cy, dialRadius * 0.935f, paint);
        paint.setShader(null);

        // 4. Stationary game icons & recessed slot rings underneath the rotating finger wheel
        for (int i = 0; i < slots.size(); i++) {
            float angleRad = (float) Math.toRadians(getSlotAngle(i));
            float sx = cx + (float) Math.cos(angleRad) * ringRadius;
            float sy = cy + (float) Math.sin(angleRad) * ringRadius;
            int accent = getAccentForSlot(i);
            boolean isSelected = (i == selectedIndex);

            paint.setStyle(Paint.Style.FILL);
            if (isSelected) {
                paint.setColor(applyAlpha(accent, themeState == 0 ? 48 : 60));
                canvas.drawCircle(sx, sy, holeRadius * 1.07f, paint);
            }
            paint.setColor(themeState == 0 ? Color.WHITE : (themeState == 1 ? Color.parseColor("#1E1E22") : Color.parseColor("#111114")));
            canvas.drawCircle(sx, sy, holeRadius * 0.97f, paint);

            if (i < scaledHoleBitmaps.length && scaledHoleBitmaps[i] != null && !scaledHoleBitmaps[i].isRecycled()) {
                Bitmap bmp = scaledHoleBitmaps[i];
                canvas.drawBitmap(bmp, sx - bmp.getWidth() * 0.5f, sy - bmp.getHeight() * 0.5f, bitmapPaint);
            }

            strokePaint.setColor(isSelected ? accent : applyAlpha(accent, 115));
            strokePaint.setStrokeWidth(Math.max(1.5f, dialRadius * (isSelected ? 0.018f : 0.008f)));
            canvas.drawCircle(sx, sy, holeRadius * 0.97f, strokePaint);
        }

        // 5. Rotating Finger-Wheel Rotor
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(currentAngle);

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(rotorShader);
        canvas.drawPath(rotorPath, paint);
        paint.setShader(null);

        strokePaint.setColor(rotorStrokeColor);
        strokePaint.setStrokeWidth(Math.max(1.5f, dialRadius * 0.011f));
        canvas.drawCircle(0f, 0f, dialRadius * 0.93f, strokePaint);

        int holeCount = Math.max(8, slots.size());
        for (int i = 0; i < holeCount; i++) {
            float angleRad = (float) Math.toRadians(getSlotAngle(i));
            float hx = (float) Math.cos(angleRad) * ringRadius;
            float hy = (float) Math.sin(angleRad) * ringRadius;
            boolean activeHole = (i == draggingSlotIndex && currentAngle > 2f);

            strokePaint.setColor(activeHole
                    ? (reachedStop ? LAUNCH_READY_COLOR : getAccentForSlot(i))
                    : holeRimColor);
            strokePaint.setStrokeWidth(Math.max(1.5f, dialRadius * (activeHole ? 0.020f : 0.011f)));
            canvas.drawCircle(hx, hy, holeRadius, strokePaint);

            float dotR = ringRadius + holeRadius * 1.12f;
            float dx = (float) Math.cos(angleRad) * dotR;
            float dy = (float) Math.sin(angleRad) * dotR;
            paint.setColor(activeHole ? LAUNCH_READY_COLOR : applyAlpha(getAccentForSlot(i), 200));
            canvas.drawCircle(dx, dy, Math.max(2f, dialRadius * 0.012f), paint);
        }
        canvas.restore();

        // 6. Live clockwise progress arc along outer bezel while dialing
        if (currentAngle > 1.5f && draggingSlotIndex >= 0 && draggingSlotIndex < slots.size()) {
            float startDeg = getSlotAngle(draggingSlotIndex);
            int arcColor = reachedStop ? LAUNCH_READY_COLOR : getAccentForSlot(draggingSlotIndex);
            arcPaint.setColor(arcColor);
            arcPaint.setStrokeWidth(Math.max(3f, dialRadius * 0.026f));
            canvas.drawArc(progressArcRect, startDeg, currentAngle, false, arcPaint);
        }

        // 7. Subtle engraved label in the lower-right gap
        subTextPaint.setColor(slotIndexTextColor);
        subTextPaint.setTextSize(Math.max(8f, dialRadius * 0.056f));
        subTextPaint.setLetterSpacing(0.14f);
        canvas.drawTextOnPath("DIAL", engravedTextPath, 0f, dialRadius * 0.02f, subTextPaint);
        subTextPaint.setLetterSpacing(0f);

        // 8. Stationary Finger-Stop Lever
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(STOP_LEVER_ANGLE);

        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(Color.argb(themeState == 0 ? 55 : 130, 0, 0, 0));
        canvas.save();
        canvas.translate(dialRadius * 0.012f, dialRadius * 0.022f);
        canvas.drawPath(leverPath, shadowPaint);
        canvas.restore();

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(leverShader);
        canvas.drawPath(leverPath, paint);
        paint.setShader(null);

        if (stopGlow > 0.01f) {
            strokePaint.setColor(applyAlpha(LAUNCH_READY_COLOR, Math.round(230 * stopGlow)));
            strokePaint.setStrokeWidth(Math.max(2f, dialRadius * 0.024f));
            canvas.drawPath(leverPath, strokePaint);
        } else {
            strokePaint.setColor(leverStrokeColor);
            strokePaint.setStrokeWidth(Math.max(1f, dialRadius * 0.008f));
            canvas.drawPath(leverPath, strokePaint);
        }

        paint.setColor(leverStrokeColor);
        canvas.drawCircle(dialRadius * 0.93f, 0f, Math.max(2f, dialRadius * 0.018f), paint);
        canvas.restore();

        // 9. Stationary Center Medallion
        drawCenterMedallion(canvas);
    }

    private void drawCenterMedallion(Canvas canvas) {
        canvas.save();
        canvas.scale(hubScale, hubScale, cx, cy);

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(Color.argb(themeState == 0 ? 38 : 135, 0, 0, 0));
        canvas.drawCircle(cx, cy + dialRadius * 0.02f, hubRadius * 1.02f, paint);

        paint.setShader(hubShader);
        canvas.drawCircle(cx, cy, hubRadius, paint);
        paint.setShader(null);

        int activeIdx = (draggingSlotIndex >= 0 && draggingSlotIndex < slots.size())
                ? draggingSlotIndex : selectedIndex;
        int accent = reachedStop ? LAUNCH_READY_COLOR : getAccentForSlot(activeIdx);

        strokePaint.setColor(hubStrokeColor);
        strokePaint.setStrokeWidth(Math.max(1.5f, dialRadius * 0.012f));
        canvas.drawCircle(cx, cy, hubRadius, strokePaint);

        float hubRingR = hubRadius * 0.91f;
        tempRect.set(cx - hubRingR, cy - hubRingR, cx + hubRingR, cy + hubRingR);
        if (currentAngle > 1.5f && maxDialAngle > 1f) {
            float progress = Math.min(1f, currentAngle / maxDialAngle);
            arcPaint.setColor(accent);
            arcPaint.setStrokeWidth(Math.max(2.5f, dialRadius * 0.018f));
            canvas.drawArc(tempRect, -90f, 360f * progress, false, arcPaint);
        } else {
            strokePaint.setColor(applyAlpha(accent, themeState == 0 ? 150 : 125));
            strokePaint.setStrokeWidth(Math.max(1.2f, dialRadius * 0.009f));
            canvas.drawCircle(cx, cy, hubRingR, strokePaint);
        }

        if (activeIdx >= 0 && activeIdx < slots.size()) {
            GameSlot activeSlot = slots.get(activeIdx);

            if (activeIdx < scaledHubBitmaps.length && scaledHubBitmaps[activeIdx] != null
                    && !scaledHubBitmaps[activeIdx].isRecycled()) {
                Bitmap bmp = scaledHubBitmaps[activeIdx];
                float iconCenterY = cy - hubRadius * 0.22f;
                canvas.drawBitmap(bmp, cx - bmp.getWidth() * 0.5f, iconCenterY - bmp.getHeight() * 0.5f, bitmapPaint);
            }

            float maxTextWidth = hubRadius * 1.48f;
            float titleSize = hubRadius * 0.225f;
            textPaint.setColor(hubTextColor);
            textPaint.setTextSize(titleSize);
            while (textPaint.measureText(activeSlot.title) > maxTextWidth && titleSize > 10f) {
                titleSize -= 1f;
                textPaint.setTextSize(titleSize);
            }
            textPaint.getTextBounds(activeSlot.title, 0, activeSlot.title.length(), textBounds);
            float titleBaseline = cy + hubRadius * 0.44f;
            canvas.drawText(activeSlot.title, cx, titleBaseline, textPaint);

            String statusText;
            int statusColor;
            if (reachedStop) {
                statusText = "RELEASE TO PLAY";
                statusColor = LAUNCH_READY_COLOR;
            } else if (isDraggingWheel && currentAngle > 6f) {
                statusText = "DIAL TO STOP";
                statusColor = accent;
            } else {
                statusText = "TAP OR DIAL";
                statusColor = hubSubTextColor;
            }
            float subSize = hubRadius * 0.132f;
            subTextPaint.setTextSize(subSize);
            subTextPaint.setColor(statusColor);
            while (subTextPaint.measureText(statusText) > hubRadius * 1.32f && subSize > 8f) {
                subSize -= 0.5f;
                subTextPaint.setTextSize(subSize);
            }
            canvas.drawText(statusText, cx, cy + hubRadius * 0.68f, subTextPaint);
        }

        canvas.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (slots.isEmpty() || isLaunching || dialRadius <= 0f) return false;

        float x = event.getX();
        float y = event.getY();
        float dx = x - cx;
        float dy = y - cy;
        float dist = (float) Math.hypot(dx, dy);

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x;
                downY = y;
                movedPastSlop = false;
                isPressingCenter = false;
                isDraggingWheel = false;

                if (dist <= hubRadius) {
                    isPressingCenter = true;
                    hubScaleTarget = 0.94f;
                    scheduleFrame();
                    return true;
                }

                if (dist <= dialRadius * 1.04f) {
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    isCoasting = false;
                    isRecoiling = false;
                    launchAfterRecoil = false;
                    angularVelocity = 0f;

                    int hitSlot = findTouchedSlot(x, y);
                    if (hitSlot >= 0) {
                        draggingSlotIndex = hitSlot;
                        maxDialAngle = getMaxDialAngleForSlot(hitSlot);
                        if (hitSlot != selectedIndex) {
                            selectedIndex = hitSlot;
                            hubScale = 0.93f;
                            hubScaleTarget = 1.0f;
                            triggerTickFeedback(false, 1.0f);
                            if (listener != null) {
                                listener.onGameFocused(selectedIndex, slots.get(selectedIndex));
                            }
                        } else {
                            triggerTickFeedback(false, 1.0f);
                        }
                        isDraggingWheel = true;
                        lastTouchAngle = (float) Math.toDegrees(Math.atan2(dy, dx));
                        lastMoveTimeMs = SystemClock.uptimeMillis();
                        lastTickBucket = Math.round(currentAngle / 15f);
                        scheduleFrame();
                        invalidate();
                        return true;
                    }
                }
                return false;

            case MotionEvent.ACTION_MOVE:
                if (isPressingCenter) {
                    if (dist > hubRadius * 1.15f) {
                        isPressingCenter = false;
                        hubScaleTarget = 1.0f;
                        scheduleFrame();
                    }
                    return true;
                }

                if (isDraggingWheel && draggingSlotIndex >= 0) {
                    if (!movedPastSlop && Math.hypot(x - downX, y - downY) > touchSlop) {
                        movedPastSlop = true;
                    }
                    if (dist < dialRadius * 0.14f) return true;

                    float touchAngle = (float) Math.toDegrees(Math.atan2(dy, dx));
                    float delta = normalizeDeltaDegrees(touchAngle - lastTouchAngle);
                    lastTouchAngle = touchAngle;

                    long now = SystemClock.uptimeMillis();
                    long dtMs = Math.max(1L, now - lastMoveTimeMs);
                    lastMoveTimeMs = now;

                    if (currentAngle + delta < 0f) {
                        delta *= 0.30f;
                    }
                    float nextAngle = clamp(currentAngle + delta, MAX_CCW_RUBBER, maxDialAngle);
                    float actualDelta = nextAngle - currentAngle;
                    currentAngle = nextAngle;

                    float instVel = (actualDelta / dtMs) * 1000f;
                    angularVelocity = angularVelocity * 0.55f + instVel * 0.45f;

                    checkTickAndStopState();
                    invalidate();
                    return true;
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean isUp = (event.getActionMasked() == MotionEvent.ACTION_UP);
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }

                if (isPressingCenter) {
                    isPressingCenter = false;
                    hubScaleTarget = 1.0f;
                    scheduleFrame();
                    if (isUp && dist <= hubRadius * 1.15f && selectedIndex >= 0 && selectedIndex < slots.size()) {
                        triggerTickFeedback(true, 1.0f);
                        launchSelectedGame();
                    }
                    return true;
                }

                if (isDraggingWheel) {
                    isDraggingWheel = false;
                    if (!isUp) {
                        startRecoil(false);
                        return true;
                    }

                    if (reachedStop) {
                        isLaunching = true;
                        startRecoil(true);
                        return true;
                    }

                    if (movedPastSlop && currentAngle > 8f && angularVelocity > 230f) {
                        isCoasting = true;
                        lastFrameTimeMs = SystemClock.uptimeMillis();
                        scheduleFrame();
                        return true;
                    }

                    if (!movedPastSlop || Math.abs(currentAngle) < 5f) {
                        if (Math.abs(currentAngle) > 0.5f) {
                            startRecoil(false);
                        } else {
                            currentAngle = 0f;
                            draggingSlotIndex = -1;
                            invalidate();
                        }
                        return true;
                    }

                    startRecoil(false);
                    return true;
                }
                break;
        }
        return super.onTouchEvent(event);
    }

    private int findTouchedSlot(float x, float y) {
        if (slots.isEmpty()) return -1;
        int bestIndex = -1;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < slots.size(); i++) {
            float angleRad = (float) Math.toRadians(getSlotAngle(i) + currentAngle);
            float hx = cx + (float) Math.cos(angleRad) * ringRadius;
            float hy = cy + (float) Math.sin(angleRad) * ringRadius;
            float d = (float) Math.hypot(x - hx, y - hy);
            if (d <= holeRadius * 1.28f && d < bestDist) {
                bestDist = d;
                bestIndex = i;
            }
        }
        if (bestIndex >= 0) return bestIndex;

        for (int i = 0; i < slots.size(); i++) {
            float angleRad = (float) Math.toRadians(getSlotAngle(i) + currentAngle);
            float hx = cx + (float) Math.cos(angleRad) * ringRadius;
            float hy = cy + (float) Math.sin(angleRad) * ringRadius;
            float d = (float) Math.hypot(x - hx, y - hy);
            if (d < bestDist) {
                bestDist = d;
                bestIndex = i;
            }
        }
        return bestIndex;
    }

    private void checkTickAndStopState() {
        int bucket = (int) Math.floor(currentAngle / 15f);
        if (bucket != lastTickBucket && currentAngle > 2f) {
            lastTickBucket = bucket;
            triggerTickFeedback(false, 0.96f);
        }

        boolean nowAtStop = (maxDialAngle > 0f) && (currentAngle >= maxDialAngle * 0.93f);
        if (nowAtStop && !reachedStop) {
            reachedStop = true;
            triggerTickFeedback(true, 1.0f);
            scheduleFrame();
        } else if (!nowAtStop && reachedStop && currentAngle < maxDialAngle * 0.85f) {
            reachedStop = false;
            scheduleFrame();
        }
    }

    private void startRecoil(boolean launchWhenDone) {
        isCoasting = false;
        isRecoiling = true;
        launchAfterRecoil = launchWhenDone;
        lastFrameTimeMs = SystemClock.uptimeMillis();
        scheduleFrame();
    }

    private void scheduleFrame() {
        if (!animScheduled) {
            animScheduled = true;
            lastFrameTimeMs = SystemClock.uptimeMillis();
            postOnAnimation(frameRunnable);
        }
    }

    private void stepPhysics() {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.05f, Math.max(0.001f, (now - lastFrameTimeMs) / 1000f));
        lastFrameTimeMs = now;
        boolean needsMoreFrames = false;

        if (Math.abs(hubScale - hubScaleTarget) > 0.002f) {
            hubScale += (hubScaleTarget - hubScale) * Math.min(1f, dt * 18f);
            needsMoreFrames = true;
        } else {
            hubScale = hubScaleTarget;
        }

        float glowTarget = reachedStop ? 1f : 0f;
        if (Math.abs(stopGlow - glowTarget) > 0.01f) {
            stopGlow += (glowTarget - stopGlow) * Math.min(1f, dt * 14f);
            needsMoreFrames = true;
        } else {
            stopGlow = glowTarget;
        }

        if (isCoasting) {
            currentAngle += angularVelocity * dt;
            angularVelocity -= 1150f * dt;
            checkTickAndStopState();

            if (currentAngle >= maxDialAngle) {
                currentAngle = maxDialAngle;
                reachedStop = true;
                stopGlow = 1f;
                triggerTickFeedback(true, 1.0f);
                isCoasting = false;
                isLaunching = true;
                startRecoil(true);
                needsMoreFrames = true;
            } else if (angularVelocity <= 20f) {
                isCoasting = false;
                startRecoil(false);
                needsMoreFrames = true;
            } else {
                needsMoreFrames = true;
            }
        }

        if (isRecoiling) {
            float returnSpeed = launchAfterRecoil
                    ? Math.max(480f, maxDialAngle / 0.34f)
                    : Math.max(360f, Math.abs(currentAngle) * 4.5f);

            if (currentAngle > 0f) {
                currentAngle = Math.max(0f, currentAngle - returnSpeed * dt);
                int bucket = (int) Math.floor(currentAngle / 18f);
                if (bucket != lastTickBucket && currentAngle > 3f) {
                    lastTickBucket = bucket;
                    triggerTickFeedback(false, 1.15f);
                }
            } else if (currentAngle < 0f) {
                currentAngle = Math.min(0f, currentAngle + returnSpeed * dt);
            }

            if (Math.abs(currentAngle) <= 0.4f) {
                currentAngle = 0f;
                isRecoiling = false;
                reachedStop = false;
                stopGlow = 0f;
                int launchIdx = draggingSlotIndex >= 0 ? draggingSlotIndex : selectedIndex;
                draggingSlotIndex = -1;
                if (launchAfterRecoil) {
                    launchAfterRecoil = false;
                    if (launchIdx >= 0 && launchIdx < slots.size() && listener != null) {
                        listener.onGameLaunched(launchIdx, slots.get(launchIdx));
                    } else {
                        isLaunching = false;
                    }
                }
            } else {
                needsMoreFrames = true;
            }
        }

        invalidate();
        if (needsMoreFrames) {
            animScheduled = true;
            postOnAnimation(frameRunnable);
        }
    }

    private void launchSelectedGame() {
        if (isLaunching || selectedIndex < 0 || selectedIndex >= slots.size()) return;
        isLaunching = true;
        if (listener != null) {
            listener.onGameLaunched(selectedIndex, slots.get(selectedIndex));
        } else {
            isLaunching = false;
        }
    }

    private void triggerTickFeedback(boolean heavy, float pitchRate) {
        if (heavy) {
            int feedback = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    ? HapticFeedbackConstants.CONFIRM
                    : HapticFeedbackConstants.LONG_PRESS;
            performHapticFeedback(feedback);
            if (soundEnabled && soundEngine != null) {
                soundEngine.playStopClack();
            }
        } else {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (soundEnabled && soundEngine != null) {
                soundEngine.playTick(pitchRate);
            }
        }
    }

    private static float normalizeDeltaDegrees(float delta) {
        while (delta > 180f) delta -= 360f;
        while (delta <= -180f) delta += 360f;
        return delta;
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    private static int applyAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(frameRunnable);
        animScheduled = false;
        recycleBitmaps(scaledHoleBitmaps);
        recycleBitmaps(scaledHubBitmaps);
        if (soundEngine != null) {
            soundEngine.release();
            soundEngine = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (soundEngine == null) {
            soundEngine = new MechanicalSoundEngine(getContext().getApplicationContext());
        }
        if (dialRadius > 0f && !slots.isEmpty() && scaledHoleBitmaps.length == 0) {
            rebuildScaledBitmaps();
        }
    }

    /**
     * Synthesizes mechanical rotary ratchet & brass finger-stop WAV files into app cache
     * and plays them via SoundPool over the Media stream for instant, reliable SFX.
     */
    private static class MechanicalSoundEngine {
        private static final int SAMPLE_RATE = 44100;

        private final Object lock = new Object();
        private SoundPool soundPool;
        private int tickSoundId = 0;
        private int stopSoundId = 0;
        private volatile boolean tickLoaded = false;
        private volatile boolean stopLoaded = false;
        private volatile boolean released = false;

        MechanicalSoundEngine(final Context appContext) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                soundPool = new SoundPool.Builder()
                        .setMaxStreams(6)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                        .build();
            } else {
                soundPool = new SoundPool(6, AudioManager.STREAM_MUSIC, 0);
            }

            soundPool.setOnLoadCompleteListener((pool, sampleId, status) -> {
                if (status == 0) {
                    if (sampleId == tickSoundId) tickLoaded = true;
                    if (sampleId == stopSoundId) stopLoaded = true;
                }
            });

            new Thread(() -> {
                try {
                    File tickFile = writeWavToCache(appContext, "own_rotary_tick_v2.wav", generateTickPcm());
                    File stopFile = writeWavToCache(appContext, "own_rotary_stop_v2.wav", generateStopClackPcm());
                    synchronized (lock) {
                        if (released || soundPool == null) return;
                        tickSoundId = soundPool.load(tickFile.getAbsolutePath(), 1);
                        stopSoundId = soundPool.load(stopFile.getAbsolutePath(), 1);
                    }
                } catch (Throwable ignored) {
                }
            }, "RotarySfxLoader").start();
        }

        private short[] generateTickPcm() {
            int samples = Math.round(SAMPLE_RATE * 0.055f); // 55 ms crisp mechanical pawl click
            short[] pcm = new short[samples];
            long seed = 4242L;
            for (int i = 0; i < samples; i++) {
                float t = i / (float) SAMPLE_RATE;
                float attack = Math.min(1f, t / 0.0012f);
                float envBody = (float) Math.exp(-t / 0.011f);
                float envSnap = (float) Math.exp(-t / 0.0032f);

                seed = (seed * 1103515245L + 12345L) & 0x7fffffffL;
                float noise = ((seed / (float) 0x7fffffffL) * 2f - 1f);

                float body = (float) (
                        Math.sin(2.0 * Math.PI * 820.0 * t) * 0.55 +
                                Math.sin(2.0 * Math.PI * 1720.0 * t) * 0.35 +
                                Math.sin(2.0 * Math.PI * 3100.0 * t) * 0.22
                );
                float signal = (body * envBody + noise * 0.55f * envSnap) * attack * 0.92f;
                pcm[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(signal * 32767f)));
            }
            return pcm;
        }

        private short[] generateStopClackPcm() {
            int samples = Math.round(SAMPLE_RATE * 0.095f); // 95 ms heavy brass stop clack + bounce
            short[] pcm = new short[samples];
            long seed = 9001L;
            for (int i = 0; i < samples; i++) {
                float t = i / (float) SAMPLE_RATE;
                float attack = Math.min(1f, t / 0.0015f);
                float envMain = (float) Math.exp(-t / 0.020f);
                float envHit = (float) Math.exp(-t / 0.0045f);

                seed = (seed * 1103515245L + 12345L) & 0x7fffffffL;
                float noise = ((seed / (float) 0x7fffffffL) * 2f - 1f);

                float mainTone = (float) (
                        Math.sin(2.0 * Math.PI * 360.0 * t) * 0.52 +
                                Math.sin(2.0 * Math.PI * 840.0 * t) * 0.42 +
                                Math.sin(2.0 * Math.PI * 1680.0 * t) * 0.28
                );

                // Subtle secondary metallic spring bounce at +18ms
                float bounce = 0f;
                if (t > 0.018f) {
                    float tb = t - 0.018f;
                    float envBounce = (float) Math.exp(-tb / 0.010f) * 0.38f;
                    bounce = (float) (Math.sin(2.0 * Math.PI * 1180.0 * tb) * 0.65
                            + Math.sin(2.0 * Math.PI * 2240.0 * tb) * 0.35) * envBounce;
                }

                float signal = ((mainTone * envMain) + (noise * 0.50f * envHit) + bounce) * attack * 0.95f;
                pcm[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(signal * 32767f)));
            }
            return pcm;
        }

        private File writeWavToCache(Context context, String fileName, short[] pcm) throws IOException {
            File outFile = new File(context.getCacheDir(), fileName);
            int dataSize = pcm.length * 2;
            ByteBuffer buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN);
            buf.put(new byte[]{'R', 'I', 'F', 'F'});
            buf.putInt(36 + dataSize);
            buf.put(new byte[]{'W', 'A', 'V', 'E'});
            buf.put(new byte[]{'f', 'm', 't', ' '});
            buf.putInt(16);
            buf.putShort((short) 1);
            buf.putShort((short) 1);
            buf.putInt(SAMPLE_RATE);
            buf.putInt(SAMPLE_RATE * 2);
            buf.putShort((short) 2);
            buf.putShort((short) 16);
            buf.put(new byte[]{'d', 'a', 't', 'a'});
            buf.putInt(dataSize);
            for (short s : pcm) {
                buf.putShort(s);
            }
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(buf.array());
                fos.flush();
            }
            return outFile;
        }

        void playTick(float rate) {
            synchronized (lock) {
                if (!released && soundPool != null && tickLoaded && tickSoundId != 0) {
                    float clampedRate = Math.max(0.75f, Math.min(1.5f, rate));
                    soundPool.play(tickSoundId, 0.95f, 0.95f, 1, 0, clampedRate);
                }
            }
        }

        void playStopClack() {
            synchronized (lock) {
                if (!released && soundPool != null && stopLoaded && stopSoundId != 0) {
                    soundPool.play(stopSoundId, 1.0f, 1.0f, 2, 0, 1.0f);
                }
            }
        }

        void release() {
            synchronized (lock) {
                released = true;
                tickLoaded = false;
                stopLoaded = false;
                if (soundPool != null) {
                    try {
                        soundPool.release();
                    } catch (Throwable ignored) {
                    }
                    soundPool = null;
                }
            }
        }
    }
}