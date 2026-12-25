package com.abhinav.ownapp;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.Random;

@SuppressWarnings("all")
public class ThriveNatureRenderer {

    private static final int GROUND_TILE_PX = 512;
    private static final int TREE_TEX_PX = 256;
    private static final int TREE_VARIANTS = 6;

    private final float dp;
    private final Paint groundPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint spritePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint detailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tempPath = new Path();
    private final RectF tempRect = new RectF();
    private final Matrix shaderMatrix = new Matrix();

    private volatile Bitmap dayGroundBmp, nightGroundBmp;
    private volatile BitmapShader dayGroundShader, nightGroundShader;
    private volatile Bitmap[] dayTreeSprites, nightTreeSprites;
    private volatile Bitmap softShadowBmp;

    public void prewarm(boolean isNight) {
        ensureGroundShader(isNight);
        ensureTreeSprites(isNight);
    }

    public ThriveNatureRenderer(float dp) {
        this.dp = dp;
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void release() {
        recycleBitmap(dayGroundBmp); dayGroundBmp = null; dayGroundShader = null;
        recycleBitmap(nightGroundBmp); nightGroundBmp = null; nightGroundShader = null;
        recycleBitmap(softShadowBmp); softShadowBmp = null;
        if (dayTreeSprites != null) {
            for (Bitmap b : dayTreeSprites) recycleBitmap(b);
            dayTreeSprites = null;
        }
        if (nightTreeSprites != null) {
            for (Bitmap b : nightTreeSprites) recycleBitmap(b);
            nightTreeSprites = null;
        }
    }

    private void recycleBitmap(Bitmap b) {
        if (b != null && !b.isRecycled()) b.recycle();
    }

    // =========================================================================
    // 1. SEAMLESS PROCEDURAL GROUND TEXTURE (LIGHT MEADOW & MOONLIT FOREST)
    // =========================================================================
    public void drawRealisticGround(Canvas canvas, float left, float top, float right, float bottom, boolean isNight) {
        ensureGroundShader(isNight);
        BitmapShader shader = isNight ? nightGroundShader : dayGroundShader;
        if (shader == null) return;

        float worldTileSpan = 340f * dp;
        float scale = worldTileSpan / GROUND_TILE_PX;
        shaderMatrix.reset();
        shaderMatrix.setScale(scale, scale);
        shader.setLocalMatrix(shaderMatrix);

        groundPaint.setShader(shader);
        canvas.drawRect(left, top, right, bottom, groundPaint);
        groundPaint.setShader(null);
    }

    private synchronized void ensureGroundShader(boolean isNight) {
        if (!isNight) {
            if (dayGroundBmp == null || dayGroundBmp.isRecycled()) {
                Bitmap bmp = buildSeamlessGroundTile(false);
                BitmapShader shader = new BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
                dayGroundBmp = bmp;
                dayGroundShader = shader;
            }
        } else {
            if (nightGroundBmp == null || nightGroundBmp.isRecycled()) {
                Bitmap bmp = buildSeamlessGroundTile(true);
                BitmapShader shader = new BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
                nightGroundBmp = bmp;
                nightGroundShader = shader;
            }
        }
    }

    private Bitmap buildSeamlessGroundTile(boolean isNight) {
        final int N = GROUND_TILE_PX;
        Bitmap bmp = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888);
        int[] pixels = new int[N * N];

        // Pass 1: Multi-octave seamless organic soil + turf pixel synthesis
        for (int y = 0; y < N; y++) {
            float v = y / (float) N;
            int row = y * N;
            for (int x = 0; x < N; x++) {
                float u = x / (float) N;
                float n1 = tileableNoise(u * 4f, v * 4f, 4, isNight ? 31 : 11);
                float n2 = tileableNoise(u * 10f, v * 10f, 10, isNight ? 67 : 29);
                float n3 = tileableNoise(u * 24f, v * 24f, 24, isNight ? 109 : 53);
                float grain = hash2D(x, y, isNight ? 191 : 97);

                float turf = n1 * 0.54f + n2 * 0.30f + n3 * 0.16f;
                float soilPatch = Math.max(0f, (tileableNoise(u * 3f + 0.35f, v * 3f + 0.15f, 3, 73) - 0.62f) * 2.6f);

                int r, g, b;
                if (!isNight) {
                    // Rich realistic natural daylight meadow turf + subtle warm loam earth
                    float rF = 64f + turf * 44f + soilPatch * 26f + (grain - 0.5f) * 14f;
                    float gF = 104f + turf * 48f - soilPatch * 14f + (grain - 0.5f) * 16f;
                    float bF = 44f + turf * 22f + soilPatch * 4f + (grain - 0.5f) * 10f;
                    r = clamp255(rF); g = clamp255(gF); b = clamp255(bF);
                } else {
                    // Realistic moonlit nocturnal forest floor: deep pine moss, wet earth & silver sheen
                    float rF = 10f + turf * 16f + soilPatch * 6f + (grain - 0.5f) * 7f;
                    float gF = 24f + turf * 28f - soilPatch * 5f + (grain - 0.5f) * 9f;
                    float bF = 34f + turf * 34f - soilPatch * 4f + (grain - 0.5f) * 10f;
                    r = clamp255(rF); g = clamp255(gF); b = clamp255(bF);
                }
                pixels[row + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        bmp.setPixels(pixels, 0, N, 0, 0, N, N);

        // Pass 2: Seamless micro grass blades, organic clover, soil pebbles & dew glints
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setStyle(Paint.Style.STROKE);
        sp.setStrokeCap(Paint.Cap.ROUND);
        Random rng = new Random(isNight ? 90210L : 42424L);

        // Soft organic moss & earth dapples (wrapped across edges for zero seams)
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 48; i++) {
            float cx = rng.nextFloat() * N, cy = rng.nextFloat() * N;
            float rad = 18f + rng.nextFloat() * 44f;
            int col = isNight
                    ? (rng.nextBoolean() ? Color.argb(26, 28, 72, 92) : Color.argb(30, 6, 14, 24))
                    : (rng.nextBoolean() ? Color.argb(28, 125, 168, 72) : Color.argb(26, 46, 78, 30));
            drawWrappedCircle(c, cx, cy, rad, col, p, N);
        }

        // 1,800 fine curved micro grass blades
        int[] dayBladeCols = {
                Color.argb(145, 52, 92, 34), Color.argb(145, 76, 122, 46),
                Color.argb(135, 108, 152, 58), Color.argb(130, 42, 74, 28),
                Color.argb(115, 134, 164, 68)
        };
        int[] nightBladeCols = {
                Color.argb(145, 14, 38, 48), Color.argb(145, 22, 56, 68),
                Color.argb(130, 36, 78, 92), Color.argb(135, 10, 26, 36),
                Color.argb(105, 74, 126, 146)
        };
        int[] bladePalette = isNight ? nightBladeCols : dayBladeCols;
        Path bladePath = new Path();

        for (int i = 0; i < 1850; i++) {
            float bx = rng.nextFloat() * N, by = rng.nextFloat() * N;
            float len = 4.5f + rng.nextFloat() * 7.5f;
            float lean = (isNight ? -1.4f : 1.6f) + (rng.nextFloat() - 0.5f) * 4.5f;
            sp.setStrokeWidth(0.85f + rng.nextFloat() * 0.9f);
            sp.setColor(bladePalette[rng.nextInt(bladePalette.length)]);

            for (int ox = -1; ox <= 1; ox++) {
                float tx = bx + ox * N;
                if (tx < -14f || tx > N + 14f) continue;
                for (int oy = -1; oy <= 1; oy++) {
                    float ty = by + oy * N;
                    if (ty < -14f || ty > N + 14f) continue;
                    bladePath.reset();
                    bladePath.moveTo(tx, ty);
                    bladePath.quadTo(tx + lean * 0.5f, ty - len * 0.6f, tx + lean, ty - len);
                    c.drawPath(bladePath, sp);
                }
            }
        }

        // Tiny realistic soil pebbles & dried twigs/pine needles
        for (int i = 0; i < 95; i++) {
            float px = rng.nextFloat() * N, py = rng.nextFloat() * N;
            float pr = 1.2f + rng.nextFloat() * 2.2f;
            int shCol = Color.argb(85, 0, 0, 0);
            int stCol = isNight ? Color.argb(150, 46, 68, 84) : Color.argb(165, 128, 122, 106);
            drawWrappedCircle(c, px + 1.0f, py + 1.0f, pr, shCol, p, N);
            drawWrappedCircle(c, px, py, pr, stCol, p, N);
        }

        // Moonlight silver dewdrop sparkles (Dark mode only)
        if (isNight) {
            for (int i = 0; i < 65; i++) {
                float dx = rng.nextFloat() * N, dy = rng.nextFloat() * N;
                drawWrappedCircle(c, dx, dy, 0.9f + rng.nextFloat() * 1.1f, Color.argb(95, 165, 224, 250), p, N);
            }
        }
        return bmp;
    }

    private void drawWrappedCircle(Canvas c, float x, float y, float r, int color, Paint p, int size) {
        p.setColor(color);
        for (int ox = -1; ox <= 1; ox++) {
            float cx = x + ox * size;
            if (cx + r < 0 || cx - r > size) continue;
            for (int oy = -1; oy <= 1; oy++) {
                float cy = y + oy * size;
                if (cy + r < 0 || cy - r > size) continue;
                c.drawCircle(cx, cy, r, p);
            }
        }
    }

    // =========================================================================
    // 2. REALISTIC WEATHERED FIELDSTONES & FEATHERED EARTH/MOSS CLEARINGS
    // =========================================================================
    public void drawRealisticClearingOrRock(Canvas canvas, float x, float y, float r,
                                            boolean isStone, boolean lighterTone, boolean isNight) {
        if (!isStone) {
            // Soft feathered sunlight clearing or mossy soil patch (zero hard cartoon circles!)
            int innerCol, midCol;
            if (!isNight) {
                innerCol = lighterTone ? Color.argb(56, 178, 214, 104) : Color.argb(52, 114, 96, 62);
                midCol = lighterTone ? Color.argb(24, 146, 188, 88) : Color.argb(22, 92, 84, 52);
            } else {
                innerCol = lighterTone ? Color.argb(46, 56, 118, 148) : Color.argb(44, 6, 16, 26);
                midCol = lighterTone ? Color.argb(18, 32, 74, 98) : Color.argb(18, 8, 20, 32);
            }
            detailPaint.setStyle(Paint.Style.FILL);
            detailPaint.setShader(new RadialGradient(x, y, r,
                    new int[]{innerCol, midCol, Color.TRANSPARENT},
                    new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(x, y, r, detailPaint);
            detailPaint.setShader(null);
            return;
        }

        // Weathered multi-faceted natural fieldstone with directional lighting, moss & fissure
        float seed = x * 0.13f + y * 0.27f;
        float shOffX = isNight ? -r * 0.24f : r * 0.24f;
        float shOffY = r * 0.24f;

        // Soft ground ambient occlusion shadow
        detailPaint.setStyle(Paint.Style.FILL);
        detailPaint.setColor(Color.argb(isNight ? 115 : 75, 0, 0, 0));
        canvas.drawOval(x - r * 1.05f + shOffX, y - r * 0.85f + shOffY,
                x + r * 1.05f + shOffX, y + r * 0.92f + shOffY, detailPaint);

        // Irregular organic stone polygon
        tempPath.reset();
        int verts = 9;
        for (int i = 0; i < verts; i++) {
            float a = (float) (i * (Math.PI * 2.0 / verts) + (seed % 1.0f));
            float rad = r * (0.78f + 0.24f * (float) Math.sin(seed * 3.1f + i * 2.3f));
            float vx = x + (float) Math.cos(a) * rad;
            float vy = y + (float) Math.sin(a) * rad * 0.88f;
            if (i == 0) tempPath.moveTo(vx, vy); else tempPath.lineTo(vx, vy);
        }
        tempPath.close();

        float litX = x + (isNight ? r * 0.38f : -r * 0.38f);
        float litY = y - r * 0.38f;
        int colLit = isNight ? Color.parseColor("#54728A") : Color.parseColor("#BCB8AA");
        int colMid = isNight ? Color.parseColor("#2B4154") : Color.parseColor("#8A877B");
        int colDark = isNight ? Color.parseColor("#13202E") : Color.parseColor("#5B5A52");

        detailPaint.setShader(new RadialGradient(litX, litY, r * 1.65f,
                new int[]{colLit, colMid, colDark}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(tempPath, detailPaint);
        detailPaint.setShader(null);

        // Natural mineral crack across rock
        strokePaint.setColor(Color.argb(115, 18, 22, 24));
        strokePaint.setStrokeWidth(1.1f * dp);
        canvas.drawLine(x - r * 0.35f, y - r * 0.15f, x + r * 0.12f, y + r * 0.08f, strokePaint);
        canvas.drawLine(x + r * 0.12f, y + r * 0.08f, x + r * 0.38f, y - r * 0.18f, strokePaint);

        // Tiny mossy patch clinging to shaded edge
        detailPaint.setColor(isNight ? Color.argb(135, 22, 82, 74) : Color.argb(150, 74, 128, 48));
        canvas.drawCircle(x - shOffX * 0.9f, y + r * 0.28f, r * 0.30f, detailPaint);
    }

    // =========================================================================
    // 3. REALISTIC SWAYING FERN ROSETTES, WILD GRASS & MULTI-PETAL FLOWERS
    // =========================================================================
    public void drawRealisticFloraPatch(Canvas canvas, float x, float y, float size,
                                        boolean hasFlower, int flowerColor, float starPhase, boolean isNight) {
        float sway = (float) Math.sin(starPhase * 1.35f + x * 0.015f + y * 0.01f) * size * 0.18f;
        int style = Math.abs(Float.floatToIntBits(x * 7.3f + y * 3.1f)) % 3;

        // Soft ground contact shadow
        detailPaint.setStyle(Paint.Style.FILL);
        detailPaint.setColor(Color.argb(isNight ? 75 : 42, 0, 0, 0));
        canvas.drawOval(x - size * 0.72f, y - size * 0.22f, x + size * 0.72f, y + size * 0.45f, detailPaint);

        if (style == 0) {
            // Radial Wild Fern Rosette (5 arching feathered fronds)
            int frondDark = isNight ? Color.parseColor("#133D48") : Color.parseColor("#2B6123");
            int frondLit = isNight ? Color.parseColor("#2B6D7A") : Color.parseColor("#4D8C34");
            for (int f = 0; f < 5; f++) {
                float a = (float) (f * (Math.PI * 2.0 / 5.0) + (x * 0.05f));
                float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                float tipX = x + cos * size * 1.15f + sway;
                float tipY = y + sin * size * 1.15f;
                float perpX = -sin, perpY = cos;

                tempPath.reset();
                tempPath.moveTo(x, y);
                tempPath.quadTo(x + cos * size * 0.55f + perpX * size * 0.26f, y + sin * size * 0.55f + perpY * size * 0.26f, tipX, tipY);
                tempPath.quadTo(x + cos * size * 0.55f - perpX * size * 0.26f, y + sin * size * 0.55f - perpY * size * 0.26f, x, y);
                tempPath.close();
                detailPaint.setColor((f % 2 == 0) ? frondLit : frondDark);
                canvas.drawPath(tempPath, detailPaint);
            }
        } else {
            // Natural Multi-Blade Arched Meadow Grass Tuft (5 tapering blades)
            strokePaint.setStrokeWidth(1.5f * dp);
            int cDark = isNight ? Color.parseColor("#143B4C") : Color.parseColor("#2F6924");
            int cLit = isNight ? Color.parseColor("#35748A") : Color.parseColor("#5C9E3B");
            for (int b = -2; b <= 2; b++) {
                float spread = b * size * 0.34f;
                float h = size * (0.95f - Math.abs(b) * 0.14f);
                strokePaint.setColor((b >= 0) ? cLit : cDark);
                tempPath.reset();
                tempPath.moveTo(x + b * 1.1f * dp, y);
                tempPath.quadTo(x + spread * 0.55f + sway * 0.5f, y - h * 0.65f, x + spread + sway, y - h);
                canvas.drawPath(tempPath, strokePaint);
            }
        }

        // Delicate 5-petal wildflower with shaded heart (Daylight meadows)
        if (hasFlower && !isNight) {
            float fx = x + size * 0.32f + sway * 0.7f;
            float fy = y - size * 0.52f;
            float pr = 1.9f * dp;
            detailPaint.setColor(flowerColor);
            for (int k = 0; k < 5; k++) {
                float pa = (float) (k * (Math.PI * 2.0 / 5.0));
                canvas.drawCircle(fx + (float) Math.cos(pa) * pr * 1.05f, fy + (float) Math.sin(pa) * pr * 1.05f, pr * 0.85f, detailPaint);
            }
            detailPaint.setColor(Color.parseColor("#D97706"));
            canvas.drawCircle(fx, fy, pr * 0.72f, detailPaint);
            detailPaint.setColor(Color.parseColor("#FEF08A"));
            canvas.drawCircle(fx - pr * 0.2f, fy - pr * 0.2f, pr * 0.32f, detailPaint);
        }
    }

    // =========================================================================
    // 4. ULTRA-DETAILED PRE-BAKED REALISTIC AERIAL TREES (6 SPECIES PER MODE)
    // =========================================================================
    public void drawRealisticTree(Canvas canvas, float x, float y, float radius, float starPhase, boolean isNight) {
        ensureTreeSprites(isNight);
        Bitmap[] sprites = isNight ? nightTreeSprites : dayTreeSprites;
        if (sprites == null) return;

        int hash = Math.abs(Float.floatToIntBits(x * 17.31f + y * 11.73f));
        int variant = hash % TREE_VARIANTS;
        Bitmap treeBmp = sprites[variant];
        if (treeBmp == null || treeBmp.isRecycled()) return;

        // 1. Soft directional cast ground shadow (stays locked to sun/moon angle)
        float shOffX = isNight ? (-radius * 0.36f) : (radius * 0.36f);
        float shOffY = radius * 0.34f;
        float shRad = radius * 1.32f;
        if (softShadowBmp != null && !softShadowBmp.isRecycled()) {
            tempRect.set(x + shOffX - shRad, y + shOffY - shRad, x + shOffX + shRad, y + shOffY + shRad);
            spritePaint.setAlpha(isNight ? 205 : 155);
            canvas.drawBitmap(softShadowBmp, null, tempRect, spritePaint);
            spritePaint.setAlpha(255);
        }

        // 2. High-detail 256x256 realistic tree canopy with subtle wind breathing
        float windPhase = (hash % 360) * 0.01745f;
        float swayDeg = (float) Math.sin(starPhase * 0.72f + windPhase) * 1.8f;
        float canopyHalf = radius * 1.30f;

        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(swayDeg);
        tempRect.set(-canopyHalf, -canopyHalf, canopyHalf, canopyHalf);
        canvas.drawBitmap(treeBmp, null, tempRect, spritePaint);
        canvas.restore();
    }

    private synchronized void ensureTreeSprites(boolean isNight) {
        if (softShadowBmp == null || softShadowBmp.isRecycled()) {
            softShadowBmp = buildSoftTreeShadow();
        }
        if (!isNight) {
            if (dayTreeSprites == null || dayTreeSprites[0] == null || dayTreeSprites[0].isRecycled()) {
                Bitmap[] built = new Bitmap[TREE_VARIANTS];
                for (int i = 0; i < TREE_VARIANTS; i++) built[i] = buildRealisticTreeSprite(i, false);
                dayTreeSprites = built;
            }
        } else {
            if (nightTreeSprites == null || nightTreeSprites[0] == null || nightTreeSprites[0].isRecycled()) {
                Bitmap[] built = new Bitmap[TREE_VARIANTS];
                for (int i = 0; i < TREE_VARIANTS; i++) built[i] = buildRealisticTreeSprite(i, true);
                nightTreeSprites = built;
            }
        }
    }

    private Bitmap buildSoftTreeShadow() {
        Bitmap bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(64f, 64f, 62f,
                new int[]{Color.argb(175, 4, 10, 6), Color.argb(120, 4, 10, 6), Color.argb(38, 4, 10, 6), Color.TRANSPARENT},
                new float[]{0f, 0.45f, 0.78f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(64f, 64f, 62f, p);
        return bmp;
    }

    private Bitmap buildRealisticTreeSprite(int variant, boolean isNight) {
        final int S = TREE_TEX_PX;
        final float cx = S * 0.5f, cy = S * 0.5f;
        Bitmap bmp = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setStyle(Paint.Style.STROKE);
        sp.setStrokeCap(Paint.Cap.ROUND);
        Path leafPath = new Path();

        Random rng = new Random(1337L + variant * 7919L + (isNight ? 55555L : 0L));

        // Consistent world light direction: Sun top-left (day), Moon top-right (night)
        final float lx = isNight ? 0.707f : -0.707f;
        final float ly = -0.707f;

        if (variant == 4) {
            // SPECIES: REALISTIC MULTI-TIER ALPINE PINE / CEDAR CONIFER
            drawConiferTree(c, cx, cy, lx, ly, isNight, rng, p, sp);
            return bmp;
        }

        // 1. Visible Dark Bark Trunk & Organic Radiating Branches (peeking through foliage crevices)
        p.setStyle(Paint.Style.FILL);
        p.setColor(isNight ? Color.parseColor("#131C24") : Color.parseColor("#3B2514"));
        c.drawCircle(cx, cy, 16f, p);

        sp.setColor(isNight ? Color.parseColor("#18242E") : Color.parseColor("#472D18"));
        int mainBranches = 6 + (variant % 2);
        float[] bAngles = new float[mainBranches];
        for (int i = 0; i < mainBranches; i++) {
            float ang = (float) (i * (Math.PI * 2.0 / mainBranches) + (rng.nextFloat() - 0.5f) * 0.35f);
            bAngles[i] = ang;
            float len = 62f + rng.nextFloat() * 24f;
            float mx = cx + (float) Math.cos(ang + 0.12f) * (len * 0.55f);
            float my = cy + (float) Math.sin(ang + 0.12f) * (len * 0.55f);
            float ex = cx + (float) Math.cos(ang) * len;
            float ey = cy + (float) Math.sin(ang) * len;

            sp.setStrokeWidth(7.5f);
            c.drawLine(cx, cy, mx, my, sp);
            sp.setStrokeWidth(4.2f);
            c.drawLine(mx, my, ex, ey, sp);

            // Secondary twig fork
            float forkAng = ang + (rng.nextBoolean() ? 0.45f : -0.45f);
            sp.setStrokeWidth(2.8f);
            c.drawLine(mx, my, mx + (float) Math.cos(forkAng) * 28f, my + (float) Math.sin(forkAng) * 28f, sp);
        }

        // 2. Three Height-Stratified Realistic Foliage Layers (Deep AO -> Mid Volume -> Lit Crown)
        int totalClusters = (variant == 2 || variant == 3) ? 210 : 185;
        boolean hasBlossoms = (variant == 5);

        for (int layer = 0; layer < 3; layer++) {
            float layerMinR = (layer == 0) ? 38f : (layer == 1 ? 16f : 0f);
            float layerMaxR = (layer == 0) ? 94f : (layer == 1 ? 78f : 56f);
            int count = (layer == 0) ? (int) (totalClusters * 0.44f)
                    : (layer == 1 ? (int) (totalClusters * 0.36f) : (int) (totalClusters * 0.20f));

            // Slight height parallax offset toward light source for true 3D crown volume
            float heightShiftX = lx * (layer * 4.5f);
            float heightShiftY = ly * (layer * 4.5f);

            for (int k = 0; k < count; k++) {
                // Bias clusters loosely around main branches for organic oak/banyan clefts
                float baseAng = bAngles[k % mainBranches] + (rng.nextFloat() - 0.5f) * (layer == 2 ? 2.4f : 1.05f);
                float dist = layerMinR + (float) Math.pow(rng.nextFloat(), 0.72) * (layerMaxR - layerMinR);
                float px = cx + (float) Math.cos(baseAng) * dist + heightShiftX;
                float py = cy + (float) Math.sin(baseAng) * dist + heightShiftY;

                // 3D hemispherical normal lighting dot product
                float nx = (px - cx) / 96f;
                float ny = (py - cy) / 96f;
                float nz = (float) Math.sqrt(Math.max(0.05f, 1f - Math.min(0.95f, nx * nx + ny * ny)));
                float lightDot = (nx * lx + ny * ly) * 0.65f + nz * 0.48f + (layer * 0.16f) - 0.22f;
                lightDot = Math.max(0f, Math.min(1f, lightDot + (rng.nextFloat() - 0.5f) * 0.12f));

                float clusterR = (layer == 0 ? 14f : (layer == 1 ? 12.5f : 10.5f)) + rng.nextFloat() * 5.5f;
                drawBotanicalLeafRosette(c, px, py, clusterR, baseAng, lightDot, variant, isNight, rng, p, leafPath);
            }

            // Internal canopy ambient occlusion shadow between layers
            if (layer == 0) {
                p.setShader(new RadialGradient(cx - lx * 14f, cy - ly * 14f, 88f,
                        new int[]{Color.argb(65, 2, 10, 6), Color.TRANSPARENT},
                        new float[]{0.2f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, 88f, p);
                p.setShader(null);
            }
        }

        // 3. Fine Dappled Sunlight / Moonlight Leaf Tip Speculars & Optional Wildwood Blossoms
        int speckCount = hasBlossoms ? 68 : 42;
        for (int i = 0; i < speckCount; i++) {
            float a = (float) (rng.nextFloat() * Math.PI * 2.0);
            float d = rng.nextFloat() * 64f;
            float sx = cx + (float) Math.cos(a) * d + lx * 14f;
            float sy = cy + (float) Math.sin(a) * d + ly * 14f;
            float dot = ((sx - cx) / 85f) * lx + ((sy - cy) / 85f) * ly;
            if (dot < -0.15f) continue;

            if (hasBlossoms) {
                // Natural woodland blossom cluster
                int bCol = isNight
                        ? (rng.nextBoolean() ? Color.argb(215, 196, 228, 255) : Color.argb(190, 165, 180, 252))
                        : (rng.nextBoolean() ? Color.argb(235, 255, 245, 220) : Color.argb(220, 253, 210, 140));
                p.setColor(bCol);
                float br = 2.4f + rng.nextFloat() * 2.4f;
                c.drawCircle(sx, sy, br, p);
                c.drawCircle(sx + br * 0.9f, sy + br * 0.5f, br * 0.72f, p);
            } else {
                // Crisp sunlit / moonlit individual leaf tip catch-light
                p.setColor(isNight ? Color.argb(120, 125, 211, 232) : Color.argb(130, 178, 224, 92));
                c.save();
                c.translate(sx, sy);
                c.rotate((float) Math.toDegrees(a));
                c.drawOval(-4.2f, -1.8f, 4.2f, 1.8f, p);
                c.restore();
            }
        }

        return bmp;
    }

    private void drawBotanicalLeafRosette(Canvas c, float x, float y, float radius, float dirAng,
                                          float lightAmt, int variant, boolean isNight, Random rng,
                                          Paint p, Path leafPath) {
        // Subtle dark under-leaf AO pad
        p.setColor(Color.argb(isNight ? 95 : 70, 4, 14, 8));
        c.drawCircle(x + (isNight ? -2.2f : 2.2f), y + 2.2f, radius * 0.76f, p);

        int leaves = 5 + rng.nextInt(3);
        for (int i = 0; i < leaves; i++) {
            float a = dirAng + (float) (i * (Math.PI * 2.0 / leaves)) + (rng.nextFloat() - 0.5f) * 0.45f;
            float lLen = radius * (0.78f + rng.nextFloat() * 0.42f);
            float lWid = lLen * ((variant == 0 || variant == 1) ? 0.50f : 0.42f);

            float localLight = Math.max(0f, Math.min(1f, lightAmt + (rng.nextFloat() - 0.5f) * 0.18f));
            p.setColor(sampleFoliageColor(localLight, variant, isNight));

            c.save();
            c.translate(x + (float) Math.cos(a) * (radius * 0.18f), y + (float) Math.sin(a) * (radius * 0.18f));
            c.rotate((float) Math.toDegrees(a));

            // Pointed natural almond/ovate leaf silhouette
            leafPath.reset();
            leafPath.moveTo(-lLen * 0.15f, 0f);
            leafPath.quadTo(lLen * 0.42f, -lWid, lLen, 0f);
            leafPath.quadTo(lLen * 0.42f, lWid, -lLen * 0.15f, 0f);
            leafPath.close();
            c.drawPath(leafPath, p);
            c.restore();
        }
    }

    private void drawConiferTree(Canvas c, float cx, float cy, float lx, float ly,
                                 boolean isNight, Random rng, Paint p, Paint sp) {
        // 5 stacked concentric tiers of jagged pine needle boughs tapering to a bright peak
        int[] tierBoughs = { 16, 14, 11, 9, 6 };
        float[] tierMaxR = { 96f, 76f, 56f, 38f, 20f };

        for (int t = 0; t < tierBoughs.length; t++) {
            float tierLightBase = t / (float) (tierBoughs.length - 1);
            float shiftX = lx * (t * 2.6f);
            float shiftY = ly * (t * 2.6f);

            // Soft tier under-shadow for genuine stacked 3D depth
            p.setColor(Color.argb(isNight ? 110 : 82, 2, 12, 8));
            c.drawCircle(cx + shiftX - lx * 3f, cy + shiftY - ly * 3f, tierMaxR[t] * 0.72f, p);

            int bCount = tierBoughs[t];
            for (int b = 0; b < bCount; b++) {
                float ang = (float) (b * (Math.PI * 2.0 / bCount) + t * 0.42f + (rng.nextFloat() - 0.5f) * 0.22f);
                float len = tierMaxR[t] * (0.82f + rng.nextFloat() * 0.24f);
                float cos = (float) Math.cos(ang), sin = (float) Math.sin(ang);
                float perpX = -sin, perpY = cos;

                float bDot = (cos * lx + sin * ly) * 0.45f + tierLightBase * 0.65f + 0.12f;
                bDot = Math.max(0f, Math.min(1f, bDot));

                // Dark central woody bough spine
                sp.setStrokeWidth(3.0f - t * 0.35f);
                sp.setColor(sampleFoliageColor(bDot * 0.55f, 4, isNight));
                c.drawLine(cx + shiftX, cy + shiftY, cx + shiftX + cos * len, cy + shiftY + sin * len, sp);

                // Feathered diagonal pine needles radiating along both sides of bough
                int steps = Math.max(4, (int) (len / 7.5f));
                for (int s = 1; s <= steps; s++) {
                    float frac = s / (float) steps;
                    float bx = cx + shiftX + cos * (len * frac);
                    float by = cy + shiftY + sin * (len * frac);
                    float nLen = (1f - frac * 0.62f) * (13f - t * 1.3f);

                    sp.setStrokeWidth(2.4f - frac * 0.9f);
                    float nLight = Math.max(0f, Math.min(1f, bDot + (frac * 0.22f) + (rng.nextFloat() - 0.5f) * 0.14f));
                    sp.setColor(sampleFoliageColor(nLight, 4, isNight));

                    // Left & right V-shaped needle fronds
                    c.drawLine(bx, by, bx + (cos * 0.55f + perpX * 0.85f) * nLen, by + (sin * 0.55f + perpY * 0.85f) * nLen, sp);
                    c.drawLine(bx, by, bx + (cos * 0.55f - perpX * 0.85f) * nLen, by + (sin * 0.55f - perpY * 0.85f) * nLen, sp);
                }
            }
        }

        // Crisp sunlit/moonlit crown tip
        p.setColor(sampleFoliageColor(0.95f, 4, isNight));
        c.drawCircle(cx + lx * 11f, cy + ly * 11f, 5.5f, p);
    }

    private int sampleFoliageColor(float t, int variant, boolean isNight) {
        int cDark, cMid, cLit;
        if (!isNight) {
            if (variant == 4) { // Deep Alpine Conifer Pine
                cDark = 0xFF0E2918; cMid = 0xFF1F5432; cLit = 0xFF4F8A47;
            } else if (variant == 2 || variant == 3) { // Lush Tropical Rainforest Canopy
                cDark = 0xFF123618; cMid = 0xFF2D752A; cLit = 0xFF7CB842;
            } else if (variant == 5) { // Rich Woodland Flowering Tree
                cDark = 0xFF15341B; cMid = 0xFF2B692F; cLit = 0xFF6BA648;
            } else { // Warm Sunlit Broadleaf Oak
                cDark = 0xFF173514; cMid = 0xFF397026; cLit = 0xFF8CBA45;
            }
        } else {
            if (variant == 4) { // Moonlit Silver Spruce
                cDark = 0xFF06151E; cMid = 0xFF133A47; cLit = 0xFF4C8BA0;
            } else if (variant == 2 || variant == 3) { // Nocturnal Rainforest Teal
                cDark = 0xFF071B1E; cMid = 0xFF12464B; cLit = 0xFF3F8F96;
            } else { // Moonlit Oak / Woodland
                cDark = 0xFF081A22; cMid = 0xFF164352; cLit = 0xFF539AB0;
            }
        }
        if (t < 0.5f) return lerpColor(cDark, cMid, t * 2f);
        return lerpColor(cMid, cLit, (t - 0.5f) * 2f);
    }

    private static int lerpColor(int c1, int c2, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = (int) (((c1 >> 16) & 0xFF) + (((c2 >> 16) & 0xFF) - ((c1 >> 16) & 0xFF)) * t);
        int g = (int) (((c1 >> 8) & 0xFF) + (((c2 >> 8) & 0xFF) - ((c1 >> 8) & 0xFF)) * t);
        int b = (int) ((c1 & 0xFF) + ((c2 & 0xFF) - (c1 & 0xFF)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int clamp255(float v) {
        return Math.max(0, Math.min(255, (int) v));
    }

    private static float hash2D(int x, int y, int seed) {
        int h = x * 374761393 + y * 668265263 + seed * 1442695041;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0x7FFFFFFF) / (float) 0x7FFFFFFF;
    }

    private static float tileableNoise(float x, float y, int period, int seed) {
        int xi = (int) Math.floor(x);
        int yi = (int) Math.floor(y);
        float fx = x - xi;
        float fy = y - yi;
        float u = fx * fx * (3f - 2f * fx);
        float v = fy * fy * (3f - 2f * fy);

        int x0 = ((xi % period) + period) % period;
        int y0 = ((yi % period) + period) % period;
        int x1 = (x0 + 1) % period;
        int y1 = (y0 + 1) % period;

        float n00 = hash2D(x0, y0, seed);
        float n10 = hash2D(x1, y0, seed);
        float n01 = hash2D(x0, y1, seed);
        float n11 = hash2D(x1, y1, seed);

        float nx0 = n00 + (n10 - n00) * u;
        float nx1 = n01 + (n11 - n01) * u;
        return nx0 + (nx1 - nx0) * v;
    }
}