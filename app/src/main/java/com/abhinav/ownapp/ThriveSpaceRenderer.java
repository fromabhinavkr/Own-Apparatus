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
public class ThriveSpaceRenderer {

    private static final int NEBULA_TILE_PX = 512;
    private static final int ASTEROID_TEX_PX = 192;
    private static final int ASTEROID_VARIANTS = 6;

    private final float dp;
    private final Paint backdropPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint spritePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint detailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bloomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tempPath = new Path();
    private final RectF tempRect = new RectF();
    private final Matrix shaderMatrix = new Matrix();

    private volatile Bitmap nebulaTileBmp, ringedPlanetBmp, spiralGalaxyBmp;
    private volatile BitmapShader nebulaShader;
    private volatile Bitmap[] asteroidSprites;

    public void prewarm() {
        ensureBackdropAssets();
        ensureAsteroidSprites();
    }

    private float cachedBloomW = -1f, cachedBloomH = -1f;
    private Shader cachedSolarBloomShader;

    // Mid-layer parallax optical-flare starfield
    private final float[] paraStarU = new float[56];
    private final float[] paraStarV = new float[56];
    private final float[] paraStarR = new float[56];
    private final float[] paraStarPhase = new float[56];
    private final int[] paraStarColor = new int[56];
    private final boolean[] paraStarFlare = new boolean[56];

    public ThriveSpaceRenderer(float dp) {
        this.dp = dp;
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        int[] spectralColors = {
                Color.parseColor("#FFFFFF"), // A-type white
                Color.parseColor("#BFDBFE"), // B-type blue-white
                Color.parseColor("#93C5FD"), // O-type hot blue
                Color.parseColor("#FEF3C7"), // G-type solar yellow
                Color.parseColor("#FDBA74")  // K-type warm amber
        };
        Random rng = new Random(88421L);
        for (int i = 0; i < paraStarU.length; i++) {
            paraStarU[i] = rng.nextFloat();
            paraStarV[i] = rng.nextFloat();
            paraStarR[i] = (0.9f + rng.nextFloat() * 1.9f) * dp;
            paraStarPhase[i] = (float) (rng.nextFloat() * Math.PI * 2.0);
            paraStarColor[i] = spectralColors[rng.nextInt(spectralColors.length)];
            paraStarFlare[i] = (i < 14);
        }
    }

    public void release() {
        recycleBitmap(nebulaTileBmp); nebulaTileBmp = null; nebulaShader = null;
        recycleBitmap(ringedPlanetBmp); ringedPlanetBmp = null;
        recycleBitmap(spiralGalaxyBmp); spiralGalaxyBmp = null;
        cachedSolarBloomShader = null;
        if (asteroidSprites != null) {
            for (Bitmap b : asteroidSprites) recycleBitmap(b);
            asteroidSprites = null;
        }
    }

    private void recycleBitmap(Bitmap b) {
        if (b != null && !b.isRecycled()) b.recycle();
    }

    // =========================================================================
    // 1. MULTI-LAYER PARALLAX DEEP-SPACE AMOLED BACKDROP (NEBULA, GALAXY, PLANET)
    // =========================================================================
    public void drawRealisticSpaceBackdrop(Canvas canvas, float screenW, float screenH,
                                           float camX, float camY, float starPhase) {
        ensureBackdropAssets();

        // Layer 1: Seamless AMOLED Nebula & Deep Micro-Starfield (0.14x parallax)
        if (nebulaShader != null) {
            float tileWorldPx = Math.max(screenW, screenH) * 0.85f;
            float scale = tileWorldPx / NEBULA_TILE_PX;
            shaderMatrix.reset();
            shaderMatrix.setScale(scale, scale);
            shaderMatrix.postTranslate(-camX * 0.14f, -camY * 0.14f);
            nebulaShader.setLocalMatrix(shaderMatrix);
            backdropPaint.setShader(nebulaShader);
            canvas.drawRect(0, 0, screenW, screenH, backdropPaint);
            backdropPaint.setShader(null);
        }

        // Layer 2: Distant Spiral Galaxy (0.045x ultra-far parallax)
        if (spiralGalaxyBmp != null && !spiralGalaxyBmp.isRecycled()) {
            float gx = screenW * 0.22f - camX * 0.045f;
            float gy = screenH * 0.26f - camY * 0.045f;
            float gHalf = Math.min(screenW, screenH) * 0.18f;
            tempRect.set(gx - gHalf, gy - gHalf, gx + gHalf, gy + gHalf);
            spritePaint.setAlpha(185);
            canvas.drawBitmap(spiralGalaxyBmp, null, tempRect, spritePaint);
            spritePaint.setAlpha(255);
        }

        // Layer 3: Distant Ringed Gas Giant Exoplanet (0.075x far parallax)
        if (ringedPlanetBmp != null && !ringedPlanetBmp.isRecycled()) {
            float px = screenW * 0.78f - camX * 0.075f;
            float py = screenH * 0.30f - camY * 0.075f;
            float pHalfW = Math.min(screenW, screenH) * 0.30f;
            float pHalfH = pHalfW * (220f / 320f);
            tempRect.set(px - pHalfW, py - pHalfH, px + pHalfW, py + pHalfH);
            spritePaint.setAlpha(235);
            canvas.drawBitmap(ringedPlanetBmp, null, tempRect, spritePaint);
            spritePaint.setAlpha(255);
        }

        // Layer 4: Mid-Distance Spectral Stars with JWST/Hubble 4-Point Diffraction Spikes (0.28x parallax)
        detailPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStrokeWidth(1.0f * dp);
        float wrapW = screenW + 80f * dp, wrapH = screenH + 80f * dp;
        float offX = -camX * 0.28f, offY = -camY * 0.28f;

        for (int i = 0; i < paraStarU.length; i++) {
            float sx = positiveMod(paraStarU[i] * wrapW + offX, wrapW) - 40f * dp;
            float sy = positiveMod(paraStarV[i] * wrapH + offY, wrapH) - 40f * dp;
            float twinkle = 0.55f + 0.45f * (float) Math.sin(starPhase * 1.15f + paraStarPhase[i]);
            int col = paraStarColor[i];

            if (paraStarFlare[i]) {
                float spike = paraStarR[i] * (3.6f + 1.4f * twinkle);
                strokePaint.setColor(col);
                strokePaint.setAlpha((int) (135 * twinkle));
                canvas.drawLine(sx - spike, sy, sx + spike, sy, strokePaint);
                canvas.drawLine(sx, sy - spike, sx, sy + spike, strokePaint);

                detailPaint.setColor(col);
                detailPaint.setAlpha((int) (60 * twinkle));
                canvas.drawCircle(sx, sy, paraStarR[i] * 2.4f, detailPaint);
            }

            detailPaint.setColor(col);
            detailPaint.setAlpha((int) (255 * twinkle));
            canvas.drawCircle(sx, sy, paraStarR[i], detailPaint);
        }
        detailPaint.setAlpha(255);
        strokePaint.setAlpha(255);
    }

    public void drawWorldStarfieldSparkle(Canvas canvas, float x, float y, float radius, int color, float phase, float starPhase) {
        float twinkle = 0.5f + 0.5f * (float) Math.sin(starPhase * 1.3f + phase);
        detailPaint.setStyle(Paint.Style.FILL);
        detailPaint.setColor(color);
        detailPaint.setAlpha(75 + (int) (175 * twinkle));
        canvas.drawCircle(x, y, radius, detailPaint);

        if (radius > 2.2f * dp) {
            float flare = radius * (2.6f + twinkle);
            strokePaint.setColor(color);
            strokePaint.setStrokeWidth(0.9f * dp);
            strokePaint.setAlpha((int) (110 * twinkle));
            canvas.drawLine(x - flare, y, x + flare, y, strokePaint);
            canvas.drawLine(x, y - flare, x, y + flare, strokePaint);
            strokePaint.setAlpha(255);
        }
        detailPaint.setAlpha(255);
    }

    // =========================================================================
    // 2. ORBITAL CONTAINMENT PLASMA ZONE BORDER & SOLAR CORONA ATMOSPHERE
    // =========================================================================
    public void drawSpaceZoneBorder(Canvas canvas, float worldRadius, float starPhase) {
        float pulse = 0.85f + 0.15f * (float) Math.sin(starPhase * 2.2f);

        // Soft outer plasma containment aura
        strokePaint.setColor(Color.parseColor("#7C3AED"));
        strokePaint.setAlpha((int) (65 * pulse));
        strokePaint.setStrokeWidth(26f * dp);
        canvas.drawCircle(0, 0, worldRadius + 2f * dp, strokePaint);

        // Mid deep-indigo plasma ribbon
        strokePaint.setColor(Color.parseColor("#6D28D9"));
        strokePaint.setAlpha(185);
        strokePaint.setStrokeWidth(10f * dp);
        canvas.drawCircle(0, 0, worldRadius, strokePaint);

        // Sharp inner ionized cyan core line
        strokePaint.setColor(Color.parseColor("#38BDF8"));
        strokePaint.setAlpha(235);
        strokePaint.setStrokeWidth(2.6f * dp);
        canvas.drawCircle(0, 0, worldRadius - 4f * dp, strokePaint);

        // Faint white hot filament
        strokePaint.setColor(Color.parseColor("#E0F2FE"));
        strokePaint.setAlpha((int) (160 * pulse));
        strokePaint.setStrokeWidth(1.1f * dp);
        canvas.drawCircle(0, 0, worldRadius - 4f * dp, strokePaint);

        // 16 Orbiting perimeter beacon buoys around the ring
        detailPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 16; i++) {
            float a = (float) (i * (Math.PI * 2.0 / 16.0) + starPhase * 0.015f);
            float bx = (float) Math.cos(a) * worldRadius;
            float by = (float) Math.sin(a) * worldRadius;
            detailPaint.setColor(Color.parseColor("#1E293B"));
            canvas.drawCircle(bx, by, 6.5f * dp, detailPaint);
            detailPaint.setColor((i % 2 == 0) ? Color.parseColor("#38BDF8") : Color.parseColor("#A855F7"));
            canvas.drawCircle(bx, by, 3.0f * dp, detailPaint);
        }
        strokePaint.setAlpha(255);
    }

    public void drawSpaceAtmosphericLighting(Canvas canvas, float screenW, float screenH) {
        if (cachedSolarBloomShader == null || cachedBloomW != screenW || cachedBloomH != screenH) {
            cachedBloomW = screenW;
            cachedBloomH = screenH;
            cachedSolarBloomShader = new RadialGradient(
                    screenW * 0.06f, screenH * 0.06f, Math.max(screenW, screenH) * 0.62f,
                    new int[]{Color.argb(38, 186, 230, 253), Color.argb(18, 99, 102, 241), Color.TRANSPARENT},
                    new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP);
        }
        bloomPaint.setShader(cachedSolarBloomShader);
        canvas.drawRect(0, 0, screenW, screenH, bloomPaint);
        bloomPaint.setShader(null);
    }

    // =========================================================================
    // 3. PHOTOREALISTIC 3D HEIGHTMAP-SHADED ASTEROIDS (6 REALISTIC CLASSES)
    // =========================================================================
    public void drawRealisticAsteroid(Canvas canvas, float x, float y, float radius, float rotationDeg, float starPhase) {
        ensureAsteroidSprites();
        if (asteroidSprites == null) return;

        int hash = Math.abs(Float.floatToIntBits(x * 13.7f + y * 19.3f));
        int variant = hash % ASTEROID_VARIANTS;
        Bitmap astBmp = asteroidSprites[variant];
        if (astBmp == null || astBmp.isRecycled()) return;

        // Subtle gravity-well lensing ripples matching physical gravity pull
        float gravPulse = (starPhase * 0.45f + (hash % 100) * 0.01f) % 1.0f;
        strokePaint.setColor(variant == 4 ? Color.parseColor("#38BDF8") : Color.parseColor("#60A5FA"));
        strokePaint.setStrokeWidth(1.1f * dp);
        strokePaint.setAlpha((int) (34 * (1f - gravPulse)));
        canvas.drawCircle(x, y, radius * (1.12f + gravPulse * 0.52f), strokePaint);
        strokePaint.setAlpha(26);
        canvas.drawCircle(x, y, radius * 1.28f, strokePaint);
        strokePaint.setAlpha(255);

        // Draw high-detail 3D normal-mapped asteroid sprite
        float halfSize = radius * 1.18f;
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(rotationDeg);
        tempRect.set(-halfSize, -halfSize, halfSize, halfSize);
        canvas.drawBitmap(astBmp, null, tempRect, spritePaint);
        canvas.restore();
    }

    // =========================================================================
    // 4. HIGH-DETAIL OUT-OF-ZONE SPACE WRECKAGE & RECONNAISSANCE SATELLITES
    // =========================================================================
    public void drawRealisticSpaceWreckage(Canvas canvas, float x, float y, float rotationDeg, int type, float starPhase) {
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(rotationDeg);
        detailPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);

        if (type == 2) {
            // DERELICT ORBITAL SHUTTLE / STATION MODULE WRECKAGE
            // Exposed broken metal truss girders on rear
            strokePaint.setColor(Color.parseColor("#64748B"));
            strokePaint.setStrokeWidth(1.6f * dp);
            canvas.drawLine(-10f * dp, 14f * dp, -14f * dp, 25f * dp, strokePaint);
            canvas.drawLine(8f * dp, 14f * dp, 12f * dp, 24f * dp, strokePaint);
            canvas.drawLine(-12f * dp, 20f * dp, 10f * dp, 19f * dp, strokePaint);

            // Torn starboard delta wing with thermal tiles
            tempPath.reset();
            tempPath.moveTo(10f * dp, -8f * dp);
            tempPath.lineTo(31f * dp, 7f * dp);
            tempPath.lineTo(24f * dp, 16f * dp);
            tempPath.lineTo(12f * dp, 11f * dp);
            tempPath.close();
            detailPaint.setColor(Color.parseColor("#475569"));
            canvas.drawPath(tempPath, detailPaint);
            strokePaint.setColor(Color.parseColor("#0F172A"));
            strokePaint.setStrokeWidth(1.8f * dp);
            canvas.drawPath(tempPath, strokePaint);

            // Carbon scorch mark along torn wing edge
            detailPaint.setColor(Color.parseColor("#CC0F172A"));
            canvas.drawCircle(22f * dp, 11f * dp, 4.5f * dp, detailPaint);

            // Main pressurized fuselage hull with sunlit titanium left bevel
            tempPath.reset();
            tempPath.moveTo(-9f * dp, -22f * dp);
            tempPath.lineTo(9f * dp, -22f * dp);
            tempPath.lineTo(14f * dp, 11f * dp);
            tempPath.lineTo(10f * dp, 19f * dp);
            tempPath.lineTo(-11f * dp, 16f * dp);
            tempPath.lineTo(-14f * dp, 6f * dp);
            tempPath.close();
            detailPaint.setColor(Color.parseColor("#64748B"));
            canvas.drawPath(tempPath, detailPaint);
            // Sunlit upper-left hull plate highlight
            detailPaint.setColor(Color.parseColor("#94A3B8"));
            tempRect.set(-9f * dp, -20f * dp, 0f, 12f * dp);
            canvas.drawRoundRect(tempRect, 2f * dp, 2f * dp, detailPaint);
            canvas.drawPath(tempPath, strokePaint);

            // Torn gold MLI foil blanket patch
            detailPaint.setColor(Color.parseColor("#CA8A04"));
            tempRect.set(-6f * dp, 2f * dp, 6f * dp, 11f * dp);
            canvas.drawRoundRect(tempRect, 1.5f * dp, 1.5f * dp, detailPaint);
            detailPaint.setColor(Color.parseColor("#FDE047"));
            canvas.drawRect(-4f * dp, 3f * dp, 0f, 9f * dp, detailPaint);

            // Hull panel seam lines
            strokePaint.setColor(Color.parseColor("#334155"));
            strokePaint.setStrokeWidth(1.0f * dp);
            canvas.drawLine(-11f * dp, -3f * dp, 11f * dp, -3f * dp, strokePaint);
            canvas.drawLine(0f, -20f * dp, 0f, 14f * dp, strokePaint);

            // Cracked dark armored viewport canopy
            detailPaint.setColor(Color.parseColor("#020617"));
            tempRect.set(-6.5f * dp, -17f * dp, 6.5f * dp, -7f * dp);
            canvas.drawRoundRect(tempRect, 3f * dp, 3f * dp, detailPaint);
            strokePaint.setColor(Color.parseColor("#38BDF8"));
            strokePaint.setStrokeWidth(0.9f * dp);
            canvas.drawLine(-4f * dp, -15f * dp, 2f * dp, -10f * dp, strokePaint);

            // Pulsing amber emergency distress strobe
            float blink = 0.5f + 0.5f * (float) Math.sin(starPhase * 3.5f + x * 0.02f);
            if (blink > 0.45f) {
                detailPaint.setColor(Color.argb((int) (130 * blink), 245, 158, 11));
                canvas.drawCircle(-7f * dp, 16f * dp, 6f * dp, detailPaint);
                detailPaint.setColor(Color.parseColor("#FDE047"));
                canvas.drawCircle(-7f * dp, 16f * dp, 2.2f * dp, detailPaint);
            }
        } else {
            // HIGH-DETAIL DEEP-SPACE RECONNAISSANCE SATELLITE
            // Twin multi-cell blue photovoltaic solar wings (right wing partially damaged)
            float[][] wings = {{-34f, -11f, -8.5f, 8.5f}, {11f, 26f, -7.5f, 7.5f}};
            for (float[] w : wings) {
                tempRect.set(w[0] * dp, w[2] * dp, w[1] * dp, w[3] * dp);
                detailPaint.setColor(Color.parseColor("#172554"));
                canvas.drawRect(tempRect, detailPaint);
                // Metallic diagonal sunlight glint across solar array
                detailPaint.setColor(Color.parseColor("#1D4ED8"));
                canvas.drawRect(w[0] * dp, w[2] * dp, (w[0] + (w[1] - w[0]) * 0.55f) * dp, (w[2] + (w[3] - w[2]) * 0.55f) * dp, detailPaint);

                // Silver photovoltaic grid lines
                strokePaint.setColor(Color.parseColor("#60A5FA"));
                strokePaint.setStrokeWidth(0.75f * dp);
                float midY = ((w[2] + w[3]) * 0.5f) * dp;
                canvas.drawLine(w[0] * dp, midY, w[1] * dp, midY, strokePaint);
                for (float gx = w[0] + 6f; gx < w[1] - 2f; gx += 6f) {
                    canvas.drawLine(gx * dp, w[2] * dp, gx * dp, w[3] * dp, strokePaint);
                }
                strokePaint.setColor(Color.parseColor("#94A3B8"));
                strokePaint.setStrokeWidth(1.4f * dp);
                canvas.drawRect(tempRect, strokePaint);
            }

            // Central mounting boom
            strokePaint.setColor(Color.parseColor("#CBD5E1"));
            strokePaint.setStrokeWidth(2.4f * dp);
            canvas.drawLine(-11f * dp, 0f, 11f * dp, 0f, strokePaint);

            // Gold thermal-foil main satellite bus
            tempRect.set(-9f * dp, -11.5f * dp, 9f * dp, 11.5f * dp);
            detailPaint.setColor(Color.parseColor("#B45309"));
            canvas.drawRoundRect(tempRect, 2.5f * dp, 2.5f * dp, detailPaint);
            detailPaint.setColor(Color.parseColor("#EAB308"));
            tempRect.set(-8f * dp, -10.5f * dp, 2f * dp, 4f * dp);
            canvas.drawRoundRect(tempRect, 1.5f * dp, 1.5f * dp, detailPaint);
            strokePaint.setColor(Color.parseColor("#1E293B"));
            strokePaint.setStrokeWidth(1.5f * dp);
            tempRect.set(-9f * dp, -11.5f * dp, 9f * dp, 11.5f * dp);
            canvas.drawRoundRect(tempRect, 2.5f * dp, 2.5f * dp, strokePaint);

            // White parabolic high-gain communications dish + feed horn
            detailPaint.setColor(Color.parseColor("#E2E8F0"));
            canvas.drawCircle(0f, -16f * dp, 6.2f * dp, detailPaint);
            detailPaint.setColor(Color.parseColor("#94A3B8"));
            canvas.drawCircle(1.5f * dp, -14.8f * dp, 4.2f * dp, detailPaint);
            strokePaint.setColor(Color.parseColor("#334155"));
            strokePaint.setStrokeWidth(1.2f * dp);
            canvas.drawCircle(0f, -16f * dp, 6.2f * dp, strokePaint);
            canvas.drawLine(0f, -16f * dp, 0f, -24f * dp, strokePaint);

            // Blinking telemetry LED
            boolean ledOn = ((int) (starPhase * 1.4f + Math.abs(x) * 0.05f) % 2 == 0);
            detailPaint.setColor(ledOn ? Color.parseColor("#EF4444") : Color.parseColor("#38BDF8"));
            canvas.drawCircle(0f, -24.5f * dp, 2.1f * dp, detailPaint);
        }

        canvas.restore();
    }

    // =========================================================================
    // 5. PROCEDURAL PRE-BAKED ASSET GENERATORS (BUILT ONCE, RENDERED AT 60 FPS)
    // =========================================================================
    private synchronized void ensureBackdropAssets() {
        if (nebulaTileBmp == null || nebulaTileBmp.isRecycled()) {
            Bitmap bmp = buildSeamlessAmoleNebulaTile();
            BitmapShader shader = new BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            nebulaTileBmp = bmp;
            nebulaShader = shader;
        }
        if (ringedPlanetBmp == null || ringedPlanetBmp.isRecycled()) {
            ringedPlanetBmp = buildRingedGasGiantSprite();
        }
        if (spiralGalaxyBmp == null || spiralGalaxyBmp.isRecycled()) {
            spiralGalaxyBmp = buildSpiralGalaxySprite();
        }
    }

    private synchronized void ensureAsteroidSprites() {
        if (asteroidSprites == null || asteroidSprites[0] == null || asteroidSprites[0].isRecycled()) {
            Bitmap[] built = new Bitmap[ASTEROID_VARIANTS];
            for (int i = 0; i < ASTEROID_VARIANTS; i++) {
                built[i] = buildRealisticAsteroidSprite(i);
            }
            asteroidSprites = built;
        }
    }
    private Bitmap buildSeamlessAmoleNebulaTile() {
        final int N = NEBULA_TILE_PX;
        Bitmap bmp = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888);
        int[] px = new int[N * N];

        // Pure AMOLED black base with subtle realistic deep-space nebula clouds
        for (int y = 0; y < N; y++) {
            float v = y / (float) N;
            int row = y * N;
            for (int x = 0; x < N; x++) {
                float u = x / (float) N;
                float n1 = tileableNoise(u * 3f, v * 3f, 3, 17);
                float n2 = tileableNoise(u * 6f + 0.25f, v * 6f + 0.15f, 6, 43);
                float n3 = tileableNoise(u * 12f, v * 12f, 12, 89);

                float cloud = n1 * 0.55f + n2 * 0.30f + n3 * 0.15f;
                // Keep deep pockets pure #000000 AMOLED black
                float wisp = Math.max(0f, (cloud - 0.56f) * 2.35f);
                wisp = wisp * wisp;

                float magentaBand = Math.max(0f, (tileableNoise(u * 2f + 0.6f, v * 2f + 0.4f, 2, 131) - 0.58f) * 2.4f);
                float goldDust = Math.max(0f, (tileableNoise(u * 4f + 0.1f, v * 4f + 0.7f, 4, 211) - 0.68f) * 2.8f);

                int r = clamp255(wisp * 18f + wisp * magentaBand * 44f + wisp * goldDust * 36f);
                int g = clamp255(wisp * 24f + wisp * magentaBand * 12f + wisp * goldDust * 24f);
                int b = clamp255(wisp * 58f + wisp * magentaBand * 42f + wisp * goldDust * 10f);
                px[row + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        bmp.setPixels(px, 0, N, 0, 0, N, N);

        // Pinpoint realistic background micro-stars
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Random rng = new Random(77731L);
        int[] starTints = { 0xFFFFFFFF, 0xFFDBEAFE, 0xFF93C5FD, 0xFFFEF3C7, 0xFFFED7AA, 0xFFE9D5FF };

        for (int i = 0; i < 650; i++) {
            float sx = rng.nextFloat() * N, sy = rng.nextFloat() * N;
            float sr = (rng.nextFloat() < 0.85f) ? (0.45f + rng.nextFloat() * 0.65f) : (1.1f + rng.nextFloat() * 0.75f);
            p.setColor(starTints[rng.nextInt(starTints.length)]);
            p.setAlpha(75 + rng.nextInt(180));
            c.drawCircle(sx, sy, sr, p);
        }
        return bmp;
    }

    private Bitmap buildSpiralGalaxySprite() {
        final int S = 220;
        final float cx = S * 0.5f, cy = S * 0.5f;
        Bitmap bmp = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Random rng = new Random(5150L);

        c.save();
        c.translate(cx, cy);
        c.rotate(-26f);
        c.scale(1.0f, 0.44f); // Tilted galactic disk perspective

        // Outer dusty galactic halo
        p.setShader(new RadialGradient(0, 0, 98f,
                new int[]{Color.argb(120, 254, 240, 199), Color.argb(55, 147, 197, 253), Color.argb(20, 124, 58, 237), Color.TRANSPARENT},
                new float[]{0f, 0.25f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(0, 0, 98f, p);
        p.setShader(null);

        // Two logarithmic spiral star arms + star-forming H-II knots
        for (int arm = 0; arm < 2; arm++) {
            double baseOffset = arm * Math.PI;
            for (int k = 0; k < 240; k++) {
                float frac = k / 240f;
                double theta = baseOffset + frac * 4.6;
                float r = 6f + frac * 86f;
                float scatter = (3f + frac * 14f) * (rng.nextFloat() - 0.5f);
                float sx = (float) Math.cos(theta) * r + scatter;
                float sy = (float) Math.sin(theta) * r + scatter;

                float alpha = (1f - frac) * (0.45f + rng.nextFloat() * 0.55f);
                if (rng.nextFloat() < 0.14f && frac > 0.2f) {
                    p.setColor(Color.argb((int) (130 * alpha), 244, 114, 182)); // Pink nebula knot
                } else if (frac < 0.28f) {
                    p.setColor(Color.argb((int) (195 * alpha), 254, 243, 199)); // Warm core
                } else {
                    p.setColor(Color.argb((int) (165 * alpha), 186, 230, 253)); // Blue-white arm stars
                }
                c.drawCircle(sx, sy, 0.8f + rng.nextFloat() * (2.6f - frac * 1.4f), p);
            }
        }

        // Luminous galactic nucleus
        p.setShader(new RadialGradient(0, 0, 22f,
                new int[]{Color.argb(245, 255, 251, 235), Color.argb(145, 253, 224, 130), Color.TRANSPARENT},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(0, 0, 22f, p);
        c.restore();
        return bmp;
    }

    private Bitmap buildRingedGasGiantSprite() {
        final int W = 320, H = 220;
        final float cx = W * 0.5f, cy = H * 0.5f, R = 58f;
        Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setStyle(Paint.Style.STROKE);

        // 1. Back half of multi-band planetary rings
        drawPlanetaryRings(c, cx, cy, R, true, sp);

        // 2. Banded spherical gas giant with 3D terminator shadow & Rayleigh limb scattering
        Bitmap sphere = Bitmap.createBitmap((int) (R * 2.2f), (int) (R * 2.2f), Bitmap.Config.ARGB_8888);
        int sw = sphere.getWidth(), sh = sphere.getHeight();
        float scx = sw * 0.5f, scy = sh * 0.5f;
        int[] px = new int[sw * sh];

        // Sunlight from top-left
        final float lx = -0.68f, ly = -0.52f, lz = 0.52f;
        for (int y = 0; y < sh; y++) {
            int row = y * sw;
            float dy = (y - scy) / R;
            for (int x = 0; x < sw; x++) {
                float dx = (x - scx) / R;
                float r2 = dx * dx + dy * dy;
                if (r2 > 1.0f) continue;

                float dist = (float) Math.sqrt(r2);
                float edgeAlpha = Math.min(1f, (1.0f - dist) * R * 0.85f);
                float nz = (float) Math.sqrt(Math.max(0f, 1.0f - r2));

                // Tilted latitude bands with gentle atmospheric storm turbulence
                float lat = dx * 0.34f + dy * 0.94f;
                float turb = tileableNoise((dx + 1f) * 3.5f, (dy + 1f) * 3.5f, 8, 91) * 0.14f;
                float band = 0.5f + 0.5f * (float) Math.sin((lat + turb) * 16.5f);
                float subBand = 0.5f + 0.5f * (float) Math.cos((lat - turb * 0.6f) * 31.0f);

                // Saturn/Exoplanet realistic atmospheric palette (slate-blue, warm cream, ochre clouds)
                float baseR = 54f + band * 112f + subBand * 34f;
                float baseG = 78f + band * 102f + subBand * 28f;
                float baseB = 112f + band * 88f + subBand * 38f;

                // Soft Lambertian terminator with faint cosmic dark-side fill
                float ndotl = dx * lx + dy * ly + nz * lz;
                float lit = Math.max(0f, ndotl);
                float shade = 0.04f + (float) Math.pow(lit, 0.82) * 1.05f;

                // Atmospheric Rayleigh cyan-blue scattering along sunlit limb
                float rim = (float) Math.pow(1.0f - nz, 2.8) * Math.max(0f, ndotl + 0.25f);

                int rC = clamp255(baseR * shade + rim * 75f);
                int gC = clamp255(baseG * shade + rim * 175f);
                int bC = clamp255(baseB * shade + rim * 255f);
                int aC = clamp255(edgeAlpha * 255f);
                px[row + x] = (aC << 24) | (rC << 16) | (gC << 8) | bC;
            }
        }
        sphere.setPixels(px, 0, sw, 0, 0, sw, sh);

        // Soft atmospheric outer glow halo on sunlit side
        p.setShader(new RadialGradient(cx - R * 0.25f, cy - R * 0.20f, R * 1.24f,
                new int[]{Color.argb(65, 96, 165, 250), Color.argb(26, 56, 189, 248), Color.TRANSPARENT},
                new float[]{0.62f, 0.86f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R * 1.24f, p);
        p.setShader(null);

        c.drawBitmap(sphere, cx - scx, cy - scy, p);
        sphere.recycle();

        // 3. Front half of planetary rings overlapping the planet belly
        drawPlanetaryRings(c, cx, cy, R, false, sp);
        return bmp;
    }

    private void drawPlanetaryRings(Canvas c, float cx, float cy, float R, boolean backHalf, Paint sp) {
        c.save();
        c.translate(cx, cy);
        c.rotate(-19f);

        float startDeg = backHalf ? 180f : 0f;
        float sweepDeg = 180f;

        // Multi-band realistic icy rings with Cassini gap
        float[] ringRadii = { 1.38f, 1.54f, 1.72f, 1.98f, 2.18f, 2.38f };
        float[] ringWidths = { 5.5f, 8.5f, 9.5f, 6.5f, 9.0f, 4.5f };
        int[] ringColors = {
                Color.argb(72, 148, 163, 184),
                Color.argb(130, 203, 213, 225),
                Color.argb(155, 226, 232, 240),
                Color.argb(120, 186, 230, 253), // Outer A-ring after Cassini division
                Color.argb(105, 191, 219, 254),
                Color.argb(52, 148, 163, 184)
        };

        RectF arcRect = new RectF();
        for (int i = 0; i < ringRadii.length; i++) {
            float rx = R * ringRadii[i];
            float ry = rx * 0.27f;
            arcRect.set(-rx, -ry, rx, ry);
            sp.setColor(ringColors[i]);
            sp.setStrokeWidth(ringWidths[i]);
            c.drawArc(arcRect, startDeg, sweepDeg, false, sp);
        }

        // Planet shadow cast across the back-right quadrant of the rings
        if (backHalf) {
            sp.setColor(Color.argb(195, 2, 4, 10));
            sp.setStrokeWidth(R * 1.15f);
            float rx = R * 1.88f, ry = rx * 0.27f;
            arcRect.set(-rx, -ry, rx, ry);
            c.drawArc(arcRect, 295f, 62f, false, sp);
        }
        c.restore();
    }

    private Bitmap buildRealisticAsteroidSprite(int variant) {
        final int S = ASTEROID_TEX_PX;
        final float cx = S * 0.5f, cy = S * 0.5f;
        Bitmap bmp = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Random rng = new Random(4099L + variant * 6131L);

        // Organic harmonic contour parameters for realistic asymmetrical space rock
        final float baseR = S * 0.39f;
        final float[] harmAmp = { 0.11f, 0.075f, 0.055f, 0.032f };
        final float[] harmPhase = new float[4];
        for (int k = 0; k < 4; k++) harmPhase[k] = (float) (rng.nextFloat() * Math.PI * 2.0);

        // Generate 8 realistic impact craters per asteroid
        final int numCraters = 8;
        final float[] crX = new float[numCraters];
        final float[] crY = new float[numCraters];
        final float[] crR = new float[numCraters];
        final float[] crDepth = new float[numCraters];
        for (int c = 0; c < numCraters; c++) {
            float a = (float) (rng.nextFloat() * Math.PI * 2.0);
            float d = (c < 2) ? (rng.nextFloat() * baseR * 0.42f) : (baseR * (0.28f + rng.nextFloat() * 0.48f));
            crX[c] = cx + (float) Math.cos(a) * d;
            crY[c] = cy + (float) Math.sin(a) * d;
            crR[c] = (c == 0) ? (18f + rng.nextFloat() * 9f) : (6f + rng.nextFloat() * 13f);
            crDepth[c] = 0.22f + rng.nextFloat() * 0.20f;
        }

        float[] heightMap = new float[S * S];
        float[] alphaMap = new float[S * S];
        float[] craterFloorMap = new float[S * S];
        int seed1 = 37 + variant * 29;
        int seed2 = 101 + variant * 53;

        // Pass 1: 3D Rocky Ellipsoid + Multi-Octave Regolith + Impact Craters
        for (int y = 0; y < S; y++) {
            int row = y * S;
            float dy = y - cy;
            for (int x = 0; x < S; x++) {
                float dx = x - cx;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                if (dist > S * 0.49f) continue;

                float ang = (float) Math.atan2(dy, dx);
                float maxR = baseR * (1.0f
                        + harmAmp[0] * (float) Math.cos(2f * ang + harmPhase[0])
                        + harmAmp[1] * (float) Math.sin(3f * ang + harmPhase[1])
                        + harmAmp[2] * (float) Math.cos(5f * ang + harmPhase[2])
                        + harmAmp[3] * (float) Math.sin(7f * ang + harmPhase[3]));

                float edgeDist = maxR - dist;
                if (edgeDist <= 0f) continue;

                int idx = row + x;
                alphaMap[idx] = Math.min(1f, edgeDist / 1.7f);

                float rNorm = dist / maxR;
                float h = (float) Math.sqrt(Math.max(0f, 1.0f - rNorm * rNorm));

                // Rocky terrain ridges & fine regolith dust noise
                float nCoarse = tileableNoise(x * 0.042f, y * 0.042f, 16, seed1);
                float nFine = tileableNoise(x * 0.135f, y * 0.135f, 32, seed2);
                h += (nCoarse - 0.5f) * 0.26f + (nFine - 0.5f) * 0.09f;

                float floorAO = 0f;
                for (int c = 0; c < numCraters; c++) {
                    float cdx = x - crX[c], cdy = y - crY[c];
                    float outer = crR[c] * 1.38f;
                    float cd2 = cdx * cdx + cdy * cdy;
                    if (cd2 > outer * outer) continue;

                    float u = (float) Math.sqrt(cd2) / crR[c];
                    if (u < 1.0f) {
                        float bowl = (1.0f - u * u) * crDepth[c];
                        h -= bowl;
                        floorAO = Math.max(floorAO, (1.0f - u * u) * 0.55f);
                        // Realistic central impact rebound peak in large craters
                        if (crR[c] > 15f && u < 0.26f) {
                            h += (1.0f - u / 0.26f) * crDepth[c] * 0.34f;
                        }
                    } else {
                        float rimT = (u - 1.0f) / 0.38f;
                        h += (float) Math.sin(rimT * Math.PI) * crDepth[c] * 0.30f;
                    }
                }
                heightMap[idx] = h;
                craterFloorMap[idx] = floorAO;
            }
        }

        // Pass 2: Central-Difference Surface Normals & Realistic Solar Illumination
        int[] px = new int[S * S];
        final float lx = -0.60f, ly = -0.58f, lz = 0.55f; // Primary solar direction
        final float bx = 0.64f, by = 0.54f, bz = 0.35f;   // Faint nebula bounce fill
        final float hx = -0.35f, hy = -0.34f, hz = 0.87f; // Half-vector for specular glint

        // Species albedo RGB + specular settings
        float albR, albG, albB, specStr, specPow;
        switch (variant) {
            case 2: // M-Type Metallic Iron-Nickel
                albR = 132f; albG = 144f; albB = 160f; specStr = 0.42f; specPow = 18f; break;
            case 3: // S-Type Lunar Silicate
                albR = 152f; albG = 142f; albB = 130f; specStr = 0.14f; specPow = 10f; break;
            case 4: // Cryo-Comet Ice Asteroid
                albR = 115f; albG = 165f; albB = 205f; specStr = 0.50f; specPow = 22f; break;
            case 5: // Volcanic Obsidian with Magma Fissures
                albR = 76f; albG = 78f; albB = 88f; specStr = 0.24f; specPow = 14f; break;
            default: // C-Type Carbonaceous Basalt (0, 1)
                albR = 106f; albG = 114f; albB = 128f; specStr = 0.16f; specPow = 12f; break;
        }

        for (int y = 1; y < S - 1; y++) {
            int row = y * S;
            for (int x = 1; x < S - 1; x++) {
                int idx = row + x;
                float a = alphaMap[idx];
                if (a <= 0f) continue;

                float dhdx = (heightMap[idx + 1] - heightMap[idx - 1]) * 14.0f;
                float dhdy = (heightMap[idx + S] - heightMap[idx - S]) * 14.0f;
                float invLen = 1.0f / (float) Math.sqrt(dhdx * dhdx + dhdy * dhdy + 1.0f);
                float nx = -dhdx * invLen;
                float ny = -dhdy * invLen;
                float nz = invLen;

                float sunDiff = Math.max(0f, nx * lx + ny * ly + nz * lz);
                float nebulaFill = Math.max(0f, nx * bx + ny * by + nz * bz) * 0.16f;
                float spec = (float) Math.pow(Math.max(0f, nx * hx + ny * hy + nz * hz), specPow) * specStr;

                float grain = (hash2D(x, y, seed2) - 0.5f) * 16f;
                float ao = 1.0f - craterFloorMap[idx] * 0.58f;
                float light = (0.10f + sunDiff * 1.18f) * ao;

                float rC = albR * light + nebulaFill * 28f + spec * 220f + grain;
                float gC = albG * light + nebulaFill * 46f + spec * 230f + grain;
                float bC = albB * light + nebulaFill * 92f + spec * 255f + grain;

                // Subtle icy fissures (variant 4) or deep ember cracks (variant 5)
                if (variant == 4 || variant == 5) {
                    float vein = Math.abs(tileableNoise(x * 0.055f, y * 0.055f, 16, seed1 + 19) - 0.5f);
                    if (vein < 0.032f && heightMap[idx] > 0.35f) {
                        float glow = (1.0f - vein / 0.032f);
                        if (variant == 4) {
                            rC += glow * 75f; gC += glow * 175f; bC += glow * 235f;
                        } else {
                            rC += glow * 235f; gC += glow * 85f; bC += glow * 16f;
                        }
                    }
                }

                px[idx] = (clamp255(a * 255f) << 24) | (clamp255(rC) << 16) | (clamp255(gC) << 8) | clamp255(bC);
            }
        }
        bmp.setPixels(px, 0, S, 0, 0, S, S);
        return bmp;
    }

    private static float positiveMod(float val, float mod) {
        float r = val % mod;
        return (r < 0f) ? (r + mod) : r;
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