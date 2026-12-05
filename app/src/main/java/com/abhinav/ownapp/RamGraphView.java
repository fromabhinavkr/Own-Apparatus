package com.abhinav.ownapp;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.NonNull;
import java.util.LinkedList;

public class RamGraphView extends View {
    private Paint linePaint, fillPaint, gridLinePaint, gridTextPaint, boxBgPaint, boxStrokePaint;
    private Path graphPath, fillPath, gridPath;
    private final LinkedList<Float> history = new LinkedList<>();
    private static final int MAX_DATA_POINTS = 40;
    private int themeState = 1; // 0 = Light, 1 = Dark, 2 = Star
    private boolean isFirstData = true;
    private float lastShaderTop = -1f, lastShaderBottom = -1f;

    public RamGraphView(Context context) { super(context); init(); }
    public RamGraphView(Context context, AttributeSet attrs) { super(context, attrs); init(); }
    public RamGraphView(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(); }

    private void init() {
        graphPath = new Path(); fillPath = new Path(); gridPath = new Path();
        initPaints();
        for (int i = 0; i < MAX_DATA_POINTS; i++) history.add(0f);
    }

    public void setTheme(boolean isDark) { this.themeState = isDark ? 1 : 0; initPaints(); invalidate(); }
    public void setThemeState(int themeState) { this.themeState = themeState; initPaints(); invalidate(); }

    private void initPaints() {
        float d = getResources().getDisplayMetrics().density;
        int accentBlue = Color.parseColor("#4A90E2");
        int gridColor, gridTextColor, boxBgColor, boxStrokeColor;

        if (themeState == 0) {
            gridColor = Color.parseColor("#1A000000"); gridTextColor = Color.parseColor("#80000000");
            boxBgColor = Color.WHITE; boxStrokeColor = Color.parseColor("#E5E5EA");
        } else if (themeState == 1) {
            gridColor = Color.parseColor("#26FFFFFF"); gridTextColor = Color.parseColor("#99FFFFFF");
            boxBgColor = Color.BLACK; boxStrokeColor = Color.parseColor("#333333");
        } else {
            gridColor = Color.parseColor("#15FFFFFF"); gridTextColor = Color.parseColor("#80FFFFFF");
            boxBgColor = Color.BLACK; boxStrokeColor = Color.parseColor("#333333");
        }

        boxBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG); boxBgPaint.setColor(boxBgColor); boxBgPaint.setStyle(Paint.Style.FILL);
        boxStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG); boxStrokePaint.setColor(boxStrokeColor); boxStrokePaint.setStyle(Paint.Style.STROKE); boxStrokePaint.setStrokeWidth(Math.max(1.5f, 1f * d));

        linePaint = new Paint(Paint.ANTI_ALIAS_FLAG); linePaint.setColor(accentBlue); linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(Math.max(3f, 2.2f * d)); linePaint.setStrokeJoin(Paint.Join.ROUND); linePaint.setStrokeCap(Paint.Cap.ROUND);

        // FIX: Never leave fillPaint with default Color.BLACK + null shader
        fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG); fillPaint.setStyle(Paint.Style.FILL); fillPaint.setColor(Color.TRANSPARENT);
        lastShaderTop = -1f; lastShaderBottom = -1f;
        int h = getHeight();
        if (h > 0) ensureFillShader(h * 0.15f, h * 0.85f);

        gridLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG); gridLinePaint.setColor(gridColor); gridLinePaint.setStyle(Paint.Style.STROKE);
        gridLinePaint.setStrokeWidth(Math.max(1.5f, 0.9f * d)); gridLinePaint.setPathEffect(new DashPathEffect(new float[]{4f * d, 4f * d}, 0));

        gridTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG); gridTextPaint.setColor(gridTextColor);
        gridTextPaint.setTextSize(9.5f * d); gridTextPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void ensureFillShader(float top, float bottom) {
        if (bottom <= top) return;
        if (fillPaint.getShader() != null && lastShaderTop == top && lastShaderBottom == bottom) return;
        int start = Color.argb(themeState == 0 ? 95 : 105, 74, 144, 226);
        int end = Color.argb(0, 74, 144, 226); // Transparent BLUE (never muddies to grey/black on Light Mode)
        fillPaint.setShader(new LinearGradient(0f, top, 0f, bottom, start, end, Shader.TileMode.CLAMP));
        lastShaderTop = top; lastShaderBottom = bottom;
    }

    public void addRamData(float percentUsed) {
        float clamped = Math.max(0f, Math.min(100f, percentUsed));
        if (isFirstData) { for (int i = 0; i < MAX_DATA_POINTS; i++) history.set(i, clamped); isFirstData = false; }
        history.removeFirst(); history.add(clamped); invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        lastShaderTop = -1f; lastShaderBottom = -1f;
        ensureFillShader(h * 0.15f, h * 0.85f);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        float d = getResources().getDisplayMetrics().density;
        float cornerRadius = 10f * d, inset = Math.max(1f, 0.5f * d);
        canvas.drawRoundRect(inset, inset, w - inset, h - inset, cornerRadius, cornerRadius, boxBgPaint);
        canvas.drawRoundRect(inset, inset, w - inset, h - inset, cornerRadius, cornerRadius, boxStrokePaint);

        float padH = 8f * d, textSpacing = 6f * d, maxTextW = gridTextPaint.measureText("100%");
        float graphStartX = padH, graphEndX = Math.max(graphStartX + 12f, w - padH - maxTextW - textSpacing);
        float graphTop = h * 0.15f, graphBottom = h * 0.85f, graphHeight = graphBottom - graphTop;
        ensureFillShader(graphTop, graphBottom);

        float textOffset = (gridTextPaint.descent() + gridTextPaint.ascent()) / 2f;
        for (float p : new float[]{100f, 75f, 50f, 25f, 0f}) {
            float y = graphBottom - (p / 100f * graphHeight);
            gridPath.reset(); gridPath.moveTo(graphStartX, y); gridPath.lineTo(graphEndX, y);
            canvas.drawPath(gridPath, gridLinePaint);
            canvas.drawText((int) p + "%", graphEndX + textSpacing, y - textOffset, gridTextPaint);
        }

        float stepX = (graphEndX - graphStartX) / (MAX_DATA_POINTS - 1);
        graphPath.reset(); fillPath.reset();
        float prevX = graphStartX, prevY = graphBottom - (history.get(0) / 100f * graphHeight);
        graphPath.moveTo(prevX, prevY); fillPath.moveTo(prevX, graphBottom); fillPath.lineTo(prevX, prevY);

        for (int i = 1; i < MAX_DATA_POINTS; i++) {
            float curX = graphStartX + (i * stepX), curY = graphBottom - (history.get(i) / 100f * graphHeight);
            float cx = prevX + (curX - prevX) / 2f;
            graphPath.cubicTo(cx, prevY, cx, curY, curX, curY);
            fillPath.cubicTo(cx, prevY, cx, curY, curX, curY);
            prevX = curX; prevY = curY;
        }
        fillPath.lineTo(prevX, graphBottom); fillPath.close();

        canvas.drawPath(fillPath, fillPaint);
        canvas.drawPath(graphPath, linePaint);
    }
}