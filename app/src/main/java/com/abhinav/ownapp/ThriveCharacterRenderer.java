package com.abhinav.ownapp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

@SuppressWarnings("all")
public class ThriveCharacterRenderer {

    public interface GunDrawer {
        void drawGun(Canvas canvas, float gx, float gy, float r, boolean isPlayer, int weaponType);
    }

    // =========================================================================
    // 6-NODE WORLD-SPACE HAIR MOTION PHYSICS CHAIN (TRAILING, TURNING & WIND)
    // =========================================================================
    public static class HairPhysicsChain {
        private static final int NODES = 6;
        final float[] nx = new float[NODES];
        final float[] ny = new float[NODES];
        private final float[] vx = new float[NODES];
        private final float[] vy = new float[NODES];
        private boolean initialized = false;

        public void reset(float entityX, float entityY, float angleRad, float radius) {
            float cos = (float) Math.cos(angleRad), sin = (float) Math.sin(angleRad);
            float anchorX = entityX - cos * (radius * 0.36f);
            float anchorY = entityY - sin * (radius * 0.36f);
            float segLen = radius * 0.34f;
            for (int i = 0; i < NODES; i++) {
                nx[i] = anchorX - cos * (segLen * i);
                ny[i] = anchorY - sin * (segLen * i);
                vx[i] = 0f;
                vy[i] = 0f;
            }
            initialized = true;
        }

        public void update(float entityX, float entityY, float angleRad, float radius,
                           float starPhase, boolean isSpaceMode) {
            if (!initialized) {
                reset(entityX, entityY, angleRad, radius);
                return;
            }
            float cos = (float) Math.cos(angleRad), sin = (float) Math.sin(angleRad);
            float backX = -cos, backY = -sin;
            float perpX = -sin, perpY = cos;
            float segLen = radius * 0.34f;

            // Lock root node to back of crown
            nx[0] = entityX + backX * (radius * 0.34f);
            ny[0] = entityY + backY * (radius * 0.34f);

            float drag = isSpaceMode ? 0.88f : 0.78f;
            float windAmp = (isSpaceMode ? 0.42f : 0.28f) * radius * 0.08f;

            for (int i = 1; i < NODES; i++) {
                float prevX = nx[i], prevY = ny[i];
                float tipFrac = i / (float) (NODES - 1);

                // Momentum + gentle drape behind head + natural breeze / zero-G flutter
                float wave = (float) Math.sin(starPhase * (isSpaceMode ? 1.8f : 2.6f) - i * 0.75f) * windAmp * (0.4f + tipFrac);
                float drape = radius * (isSpaceMode ? 0.025f : 0.055f);

                nx[i] += vx[i] * drag + backX * drape + perpX * wave;
                ny[i] += vy[i] * drag + backY * drape + perpY * wave;

                // Keep hair flowing gracefully around shoulders instead of clipping across face
                float relX = nx[i] - entityX, relY = ny[i] - entityY;
                float frontDot = relX * cos + relY * sin;
                if (frontDot > radius * 0.12f) {
                    float sideDot = relX * perpX + relY * perpY;
                    float sideSign = (sideDot >= 0f) ? 1f : -1f;
                    nx[i] += (backX * 0.65f + perpX * sideSign * 0.75f) * (frontDot * 0.45f);
                    ny[i] += (backY * 0.65f + perpY * sideSign * 0.75f) * (frontDot * 0.45f);
                }

                // Inextensible strand constraint to parent node
                float dx = nx[i] - nx[i - 1], dy = ny[i] - ny[i - 1];
                float d = (float) Math.hypot(dx, dy);
                if (d > 0.001f) {
                    nx[i] = nx[i - 1] + (dx / d) * segLen;
                    ny[i] = ny[i - 1] + (dy / d) * segLen;
                } else {
                    nx[i] = nx[i - 1] + backX * segLen;
                    ny[i] = ny[i - 1] + backY * segLen;
                }

                vx[i] = (nx[i] - prevX) * 0.85f;
                vy[i] = (ny[i] - prevY) * 0.85f;
            }
        }
    }

    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private static final int PONYTAIL_SAMPLES = 17;
    private final float[] ptCtrlX = new float[6], ptCtrlY = new float[6];
    private final float[] ptSpineX = new float[PONYTAIL_SAMPLES], ptSpineY = new float[PONYTAIL_SAMPLES];
    private final float[] ptNormX = new float[PONYTAIL_SAMPLES], ptNormY = new float[PONYTAIL_SAMPLES];
    private final float[] ptHalfW = new float[PONYTAIL_SAMPLES];

    public ThriveCharacterRenderer(float dp) {
        this.dp = dp;
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void drawCharacter(Canvas canvas, float cx, float cy, float r, float angleRad,
                              boolean isPlayer, boolean isPlayerFemale, int enemyType, int weaponType,
                              float walkPhase, float recoilOffset, float slashPhase,
                              boolean jetpackActive, boolean isSpaceMode, boolean isMoonlightMode,
                              float starPhase, HairPhysicsChain hairChain, GunDrawer gunDrawer) {

        boolean isFemale = isPlayer ? isPlayerFemale : (enemyType == Thrive2ndActivity.ENEMY_ELECTRIC);
        float deg = (float) Math.toDegrees(angleRad);

        // =====================================================================
        // PASS 1: SHADOW, BOOTS/LEGS, BACKPACK/JETPACK, TORSO, ARMS & WEAPON
        // =====================================================================
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(deg);

        // 1A. Realistic soft 2.5D ground contact shadow (Light & Dark modes)
        if (!isSpaceMode) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(isMoonlightMode ? Color.argb(120, 2, 8, 18) : Color.argb(72, 10, 22, 10));
            canvas.drawOval(-r * 0.92f, -r * 1.12f, r * 0.96f, r * 1.12f, paint);
        }

        if (isSpaceMode) {
            drawSpaceLowerAndTorso(canvas, r, isPlayer, isFemale, enemyType, weaponType,
                    walkPhase, recoilOffset, slashPhase, jetpackActive, starPhase, gunDrawer);
        } else {
            drawEarthLowerAndTorso(canvas, r, isPlayer, isFemale, enemyType, weaponType,
                    walkPhase, recoilOffset, slashPhase, isMoonlightMode, starPhase, gunDrawer);
        }
        canvas.restore();

        // =====================================================================
        // PASS 2: WORLD-SPACE PHYSICS HAIR (MC = PONYTAIL, ENEMY = LOOSE HAIR)
        // =====================================================================
        if (isFemale && hairChain != null && hairChain.initialized) {
            if (isPlayer) {
                drawPlayerPonytailPhysics(canvas, cx, cy, angleRad, hairChain, r, isMoonlightMode, isSpaceMode);
            } else {
                drawFlowingPhysicsHair(canvas, hairChain, r, false, isMoonlightMode, isSpaceMode);
            }
        }

        // =====================================================================
        // PASS 3: HEAD, SKIN SHADING, EARS, HAIR CROWN / SPACE HELMET VISOR
        // =====================================================================
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(deg);

        if (isSpaceMode) {
            drawSpaceHeadAndHelmet(canvas, r, isPlayer, isFemale, enemyType);
        } else {
            drawEarthHeadAndHair(canvas, r, isPlayer, isFemale, enemyType, isMoonlightMode);
        }
        canvas.restore();

        // =====================================================================
        // PASS 4: SINGLE TIED RED RIBBON AT FEMALE MC PONYTAIL BASE
        // =====================================================================
        if (isPlayer && isFemale && hairChain != null && hairChain.initialized) {
            drawPlayerPonytailRibbon(canvas, r, isMoonlightMode, isSpaceMode, starPhase);
        }
    }

    // =========================================================================
    // REALISTIC 2.5D EARTH MODE (LIGHT & DARK) — BODY, CLOTHING & ARMS
    // =========================================================================
    private void drawEarthLowerAndTorso(Canvas canvas, float r, boolean isPlayer, boolean isFemale,
                                        int enemyType, int weaponType, float walkPhase,
                                        float recoilOffset, float slashPhase, boolean isNight,
                                        float starPhase, GunDrawer gunDrawer) {
        int outline = isNight ? Color.parseColor("#08101C") : Color.parseColor("#1A1C19");
        strokePaint.setColor(outline);
        strokePaint.setStrokeWidth(1.5f * dp);
        paint.setStyle(Paint.Style.FILL);

        // Determine realistic build proportions & color palette per role
        float shoulderW = 1.0f, torsoDepth = 1.0f, armThick = 1.0f;
        int skinBase, skinLit, skinShade;
        int shirtCol, shirtShade, vestCol, vestAccent, pantsCol, bootCol;
        boolean bareArms = false;

        if (isPlayer) {
            if (!isFemale) {
                // MALE PLAYER: Full gym muscular soldier build
                shoulderW = 1.14f; torsoDepth = 1.08f; armThick = 1.24f;
                skinBase = isNight ? 0xFFC89B74 : 0xFFE3B186;
                skinLit = isNight ? 0xFFDCBA98 : 0xFFF4CBA6;
                skinShade = isNight ? 0xFF8C6446 : 0xFFB88055;
                shirtCol = isNight ? 0xFF2B4132 : 0xFF3E5940;     // Olive tactical tee
                shirtShade = isNight ? 0xFF1A2920 : 0xFF293D2B;
                vestCol = isNight ? 0xFF1C2733 : 0xFF283329;      // Tactical plate carrier
                vestAccent = isNight ? 0xFF3B5268 : 0xFF4B5E44;
                pantsCol = isNight ? 0xFF1F2937 : 0xFF374151;
                bootCol = 0xFF1C1917;
                bareArms = true; // Muscular bare forearms & gym biceps peeking from short soldier sleeves
            } else {
                // FEMALE PLAYER: Realistic hourglass build, sleeveless crop top & fitted pants
                shoulderW = 0.84f; torsoDepth = 0.88f; armThick = 0.74f;
                skinBase = isNight ? 0xFFD2A684 : 0xFFF0C29E;
                skinLit = isNight ? 0xFFE6C2A5 : 0xFFFCDAC0;
                skinShade = isNight ? 0xFF966E50 : 0xFFC9936D;
                shirtCol = isNight ? 0xFF1D4ED8 : 0xFF2563EB;     // Fitted sleeveless athletic crop top
                shirtShade = isNight ? 0xFF1E3A8A : 0xFF1E40AF;
                vestCol = 0xFF0F172A;
                vestAccent = 0xFF60A5FA;
                pantsCol = isNight ? 0xFF1C2436 : 0xFF2E384D;     // Fitted contoured pants
                bootCol = 0xFF141417;
                bareArms = true;
            }
        } else {
            // 10 UNIQUE REALISTIC ENEMY PROFILES
            switch (enemyType) {
                case Thrive2ndActivity.ENEMY_KNIFE_RUSHER: // Agile athletic stealth assassin
                    shoulderW = 0.96f; torsoDepth = 0.94f; armThick = 0.96f;
                    skinBase = 0xFFD9A782; skinLit = 0xFFEDC2A0; skinShade = 0xFFA47451;
                    shirtCol = 0xFF1F1D24; shirtShade = 0xFF121016; vestCol = 0xFF7F1D1D; vestAccent = 0xFFEF4444;
                    pantsCol = 0xFF18181B; bootCol = 0xFF09090B; bareArms = true; break;
                case Thrive2ndActivity.ENEMY_EAGLE_SCOUT: // Slim desert spec-ops scout
                    shoulderW = 0.95f; torsoDepth = 0.95f; armThick = 0.94f;
                    skinBase = 0xFFC9936B; skinLit = 0xFFE2B089; skinShade = 0xFF946442;
                    shirtCol = 0xFF92734D; shirtShade = 0xFF6E5436; vestCol = 0xFF423629; vestAccent = 0xFFD4A373;
                    pantsCol = 0xFF44403C; bootCol = 0xFF292524; break;
                case Thrive2ndActivity.ENEMY_SHOTGUNNER: // Broad stocky leather-vest breacher
                    shoulderW = 1.12f; torsoDepth = 1.08f; armThick = 1.18f;
                    skinBase = 0xFFE0AC86; skinLit = 0xFFF2C6A5; skinShade = 0xFFAF7B56;
                    shirtCol = 0xFF52525B; shirtShade = 0xFF3F3F46; vestCol = 0xFF27272A; vestAccent = 0xFFEA580C;
                    pantsCol = 0xFF1E293B; bootCol = 0xFF111827; bareArms = true; break;
                case Thrive2ndActivity.ENEMY_MACHINE_GUNNER: // Heavy muscular infantry gunner
                    shoulderW = 1.15f; torsoDepth = 1.10f; armThick = 1.20f;
                    skinBase = 0xFFA9744F; skinLit = 0xFFC5906A; skinShade = 0xFF7B4F32;
                    shirtCol = 0xFF2E4D36; shirtShade = 0xFF1E3524; vestCol = 0xFF1F2E23; vestAccent = 0xFFFACC15;
                    pantsCol = 0xFF27362A; bootCol = 0xFF141815; bareArms = true; break;
                case Thrive2ndActivity.ENEMY_ROCKET_HEAVY: // Hulking armored juggernaut
                    shoulderW = 1.24f; torsoDepth = 1.20f; armThick = 1.28f;
                    skinBase = 0xFFD5A078; skinLit = 0xFFEAB995; skinShade = 0xFF9E6E4A;
                    shirtCol = 0xFF3F3F46; shirtShade = 0xFF27272A; vestCol = 0xFF5C1E1E; vestAccent = 0xFFDC2626;
                    pantsCol = 0xFF27272A; bootCol = 0xFF0F0F12; break;
                case Thrive2ndActivity.ENEMY_PYRO: // Hazmat flame trooper
                    shoulderW = 1.06f; torsoDepth = 1.06f; armThick = 1.04f;
                    skinBase = 0xFFE5B490; skinLit = 0xFFF5CCA8; skinShade = 0xFFB88561;
                    shirtCol = 0xFFC2410C; shirtShade = 0xFF9A3412; vestCol = 0xFF292524; vestAccent = 0xFFFB923C;
                    pantsCol = 0xFF1C1917; bootCol = 0xFF0C0A09; break;
                case Thrive2ndActivity.ENEMY_SNIPER: // Lean ghillie-cloaked marksman
                    shoulderW = 0.94f; torsoDepth = 0.94f; armThick = 0.92f;
                    skinBase = 0xFFD8A886; skinLit = 0xFFEDC4A4; skinShade = 0xFFA37453;
                    shirtCol = 0xFF364935; shirtShade = 0xFF253424; vestCol = 0xFF4A5D3F; vestAccent = 0xFF6B8258;
                    pantsCol = 0xFF2A3628; bootCol = 0xFF171E16; break;
                case Thrive2ndActivity.ENEMY_LASER: // Sleek athletic tech-ops specialist
                    shoulderW = 1.02f; torsoDepth = 0.98f; armThick = 1.00f;
                    skinBase = 0xFFE6BA97; skinLit = 0xFFF6D2B5; skinShade = 0xFFB68764;
                    shirtCol = 0xFFCBD5E1; shirtShade = 0xFF94A3B8; vestCol = 0xFF0F172A; vestAccent = 0xFF00F5D4;
                    pantsCol = 0xFF1E293B; bootCol = 0xFF0F172A; break;
                case Thrive2ndActivity.ENEMY_ELECTRIC: // FEMALE TESLA TROOPER (Hourglass + Crop Top)
                    shoulderW = 0.88f; torsoDepth = 0.86f; armThick = 0.82f;
                    skinBase = isNight ? 0xFFCFA386 : 0xFFEEC1A2;
                    skinLit = isNight ? 0xFFE4BEAA : 0xFFFBD9C2;
                    skinShade = isNight ? 0xFF946950 : 0xFFC28E6F;
                    shirtCol = 0xFF581C87; shirtShade = 0xFF3B0764; vestCol = 0xFF1E1B4B; vestAccent = 0xFF38BDF8;
                    pantsCol = 0xFF1E1B4B; bootCol = 0xFF0F0D24; bareArms = true; break;
                default: // ENEMY_BOMBER: Heavy EOD demolition specialist
                    shoulderW = 1.18f; torsoDepth = 1.16f; armThick = 1.16f;
                    skinBase = 0xFFC18A64; skinLit = 0xFFDAA580; skinShade = 0xFF8C5D3D;
                    shirtCol = 0xFF334155; shirtShade = 0xFF1E293B; vestCol = 0xFF4C0519; vestAccent = 0xFFFACC15;
                    pantsCol = 0xFF1E293B; bootCol = 0xFF0F172A; break;
            }
        }

        // 1. Alternating Realistic Boots & Striding Legs
        float stride = (float) Math.sin(walkPhase) * (r * 0.34f);
        float hipSpread = isFemale ? (r * 0.42f) : (r * 0.66f * shoulderW);
        paint.setColor(pantsCol);
        rect.set(stride - r * 0.24f, -hipSpread, stride + r * 0.28f, -hipSpread + r * 0.34f);
        canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint);
        rect.set(-stride - r * 0.24f, hipSpread - r * 0.34f, -stride + r * 0.28f, hipSpread);
        canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint);

        paint.setColor(bootCol);
        rect.set(stride + r * 0.06f, -hipSpread + r * 0.02f, stride + r * 0.42f, -hipSpread + r * 0.32f);
        canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
        rect.set(-stride + r * 0.06f, hipSpread - r * 0.32f, -stride + r * 0.42f, hipSpread - r * 0.02f);
        canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);

        // 2. Class-Specific Back Gear (Rucksack / Pyro Fuel Tanks / Tesla Coil Pack / EOD Pack)
        if (isPlayer && !isFemale) {
            // Military MOLLE tactical rucksack
            rect.set(-r * 0.96f, -r * 0.62f, -r * 0.32f, r * 0.62f);
            paint.setColor(isNight ? 0xFF28382B : 0xFF47593F);
            canvas.drawRoundRect(rect, 4.5f * dp, 4.5f * dp, paint); canvas.drawRoundRect(rect, 4.5f * dp, 4.5f * dp, strokePaint);
            paint.setColor(vestCol);
            rect.set(-r * 0.84f, -r * 0.46f, -r * 0.48f, r * 0.46f);
            canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint);
        } else if (!isPlayer && enemyType == Thrive2ndActivity.ENEMY_PYRO) {
            // Twin red pressurized flame fuel canisters
            paint.setColor(Color.parseColor("#DC2626"));
            rect.set(-r * 1.05f, -r * 0.62f, -r * 0.36f, -r * 0.08f); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, paint); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, strokePaint);
            rect.set(-r * 1.05f, r * 0.08f, -r * 0.36f, r * 0.62f); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, paint); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, strokePaint);
        } else if (!isPlayer && enemyType == Thrive2ndActivity.ENEMY_ELECTRIC) {
            // Compact glowing Tesla battery pack on lower back
            paint.setColor(Color.parseColor("#1E1B4B"));
            rect.set(-r * 0.82f, -r * 0.44f, -r * 0.28f, r * 0.44f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
            paint.setColor(Color.parseColor("#38BDF8"));
            canvas.drawCircle(-r * 0.56f, -r * 0.20f, r * 0.13f, paint);
            canvas.drawCircle(-r * 0.56f, r * 0.20f, r * 0.13f, paint);
        } else if (!isPlayer && (enemyType == Thrive2ndActivity.ENEMY_ROCKET_HEAVY || enemyType == Thrive2ndActivity.ENEMY_BOMBER)) {
            paint.setColor(Color.parseColor("#3F3F46"));
            rect.set(-r * 1.05f, -r * 0.68f, -r * 0.36f, r * 0.68f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
            paint.setColor(vestAccent);
            rect.set(-r * 0.92f, -r * 0.52f, -r * 0.62f, r * 0.52f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
        } else if (!isPlayer && enemyType == Thrive2ndActivity.ENEMY_KNIFE_RUSHER) {
            // Flowing crimson assassin scarf tail
            paint.setColor(Color.parseColor("#DC2626"));
            path.reset(); path.moveTo(-r * 0.3f, -r * 0.25f); path.lineTo(-r * 1.25f, -r * 0.52f); path.lineTo(-r * 1.05f, -r * 0.08f); path.close();
            canvas.drawPath(path, paint);
        }

        // 3. Realistic Sculpted Torso (Hourglass for Female vs Gym Muscular V-Taper for Male)
        if (isFemale) {
            // 1. Slimmer Realistic Fitted Pants & Hips (compact, tucked neatly behind waist)
            path.reset();
            path.moveTo(-r * 0.42f, -r * 0.32f);
            path.cubicTo(-r * 0.40f, -r * 0.54f, -r * 0.20f, -r * 0.54f, -r * 0.10f, -r * 0.40f);
            path.lineTo(-r * 0.10f, r * 0.40f);
            path.cubicTo(-r * 0.20f, r * 0.54f, -r * 0.40f, r * 0.54f, -r * 0.42f, r * 0.32f);
            path.quadTo(-r * 0.46f, 0f, -r * 0.42f, -r * 0.32f);
            path.close();
            paint.setColor(pantsCol);
            canvas.drawPath(path, paint);
            paint.setColor(Color.argb(28, 255, 255, 255));
            canvas.drawOval(-r * 0.36f, -r * 0.44f, -r * 0.16f, -r * 0.16f, paint);
            canvas.drawOval(-r * 0.36f, r * 0.16f, -r * 0.16f, r * 0.44f, paint);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.2f * dp);
            canvas.drawPath(path, strokePaint);

            // Slim fitted waistband along hip curve
            paint.setColor(Color.parseColor("#141821"));
            rect.set(-r * 0.20f, -r * 0.44f, -r * 0.10f, r * 0.44f);
            canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);

            // 2. Narrow Hourglass Bare Waist & Midriff
            path.reset();
            path.moveTo(-r * 0.12f, -r * 0.42f);
            path.quadTo(-r * 0.02f, -r * 0.38f, r * 0.08f, -r * 0.48f);
            path.lineTo(r * 0.08f, r * 0.48f);
            path.quadTo(-r * 0.02f, r * 0.38f, -r * 0.12f, r * 0.42f);
            path.close();
            paint.setColor(skinBase);
            canvas.drawPath(path, paint);
            paint.setColor(skinShade);
            canvas.drawRect(-r * 0.11f, -r * 0.40f, -r * 0.05f, r * 0.40f, paint);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.0f * dp);
            canvas.drawPath(path, strokePaint);

            // 3. Natural Bare Collarbone & Upper Back (connects seamlessly to tapered arms)
            paint.setColor(skinBase);
            canvas.drawOval(-r * 0.06f, -r * 0.60f, r * 0.26f, r * 0.60f, paint);
            paint.setColor(skinLit);
            canvas.drawOval(r * 0.04f, -r * 0.50f, r * 0.22f, r * 0.50f, paint);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.1f * dp);
            canvas.drawOval(-r * 0.06f, -r * 0.60f, r * 0.26f, r * 0.60f, strokePaint);

            // 4. Fitted Sleeveless Crop Top Bodice & Fuller Sculpted Bust (clearly visible in front)
            // Back/side ribcage wrap of crop top
            path.reset();
            path.moveTo(-r * 0.04f, -r * 0.54f);
            path.quadTo(r * 0.18f, -r * 0.66f, r * 0.44f, -r * 0.54f);
            path.lineTo(r * 0.44f, r * 0.54f);
            path.quadTo(r * 0.18f, r * 0.66f, -r * 0.04f, r * 0.54f);
            path.close();
            paint.setColor(shirtShade);
            canvas.drawPath(path, paint);

            // Fuller rounded twin bust contours sculpted naturally beneath the tight crop top
            paint.setColor(shirtCol);
            canvas.drawOval(r * 0.06f, -r * 0.58f, r * 0.70f, -r * 0.02f, paint);
            canvas.drawOval(r * 0.06f, r * 0.02f, r * 0.70f, r * 0.58f, paint);
            // Smooth center bridge of crop top fabric
            rect.set(r * 0.04f, -r * 0.34f, r * 0.56f, r * 0.34f);
            canvas.drawRoundRect(rect, r * 0.20f, r * 0.20f, paint);

            // Realistic 3D top-down highlights on upper bust curves & soft center cleavage contour
            paint.setColor(Color.argb(62, 255, 255, 255));
            canvas.drawOval(r * 0.22f, -r * 0.46f, r * 0.58f, -r * 0.14f, paint);
            canvas.drawOval(r * 0.22f, r * 0.14f, r * 0.58f, r * 0.46f, paint);

            // Subtle cleavage & scoop-neck skin glimpse right beneath the chin/collarbone
            paint.setColor(skinBase);
            canvas.drawOval(r * 0.14f, -r * 0.22f, r * 0.44f, r * 0.22f, paint);
            strokePaint.setColor(skinShade); strokePaint.setStrokeWidth(1.2f * dp);
            canvas.drawLine(r * 0.24f, 0f, r * 0.52f, 0f, strokePaint);

            // Crisp outer bust & crop-top silhouette contour
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.3f * dp);
            path.reset();
            path.moveTo(-r * 0.04f, -r * 0.54f);
            path.cubicTo(r * 0.24f, -r * 0.64f, r * 0.70f, -r * 0.56f, r * 0.70f, -r * 0.28f);
            path.quadTo(r * 0.70f, -r * 0.06f, r * 0.58f, 0f);
            path.quadTo(r * 0.70f, r * 0.06f, r * 0.70f, r * 0.28f);
            path.cubicTo(r * 0.70f, r * 0.56f, r * 0.24f, r * 0.64f, -r * 0.04f, r * 0.54f);
            path.close();
            canvas.drawPath(path, strokePaint);

            // Sleek thin sleeveless tank straps resting over bare shoulders
            paint.setColor(shirtShade);
            rect.set(-r * 0.04f, -r * 0.58f, r * 0.26f, -r * 0.44f);
            canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
            rect.set(-r * 0.04f, r * 0.44f, r * 0.26f, r * 0.58f);
            canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
        } else {
            // Broad Male Athletic / Gym / Armored Torso
            float tw = r * 0.44f * torsoDepth;
            float th = r * 0.96f * shoulderW;
            rect.set(-tw, -th, tw, th);
            paint.setColor(shirtCol);
            canvas.drawRoundRect(rect, r * 0.40f, r * 0.40f, paint);
            canvas.drawRoundRect(rect, r * 0.40f, r * 0.40f, strokePaint);

            // Tactical Plate Carrier Vest / Chest Armor with MOLLE details
            rect.set(-tw * 0.76f, -th * 0.72f, tw * 0.88f, th * 0.72f);
            paint.setColor(vestCol);
            canvas.drawRoundRect(rect, 5f * dp, 5f * dp, paint);
            canvas.drawRoundRect(rect, 5f * dp, 5f * dp, strokePaint);

            // Vest webbing / diagonal bandolier / shoulder straps
            paint.setColor(vestAccent);
            if (!isPlayer && (enemyType == Thrive2ndActivity.ENEMY_SHOTGUNNER || enemyType == Thrive2ndActivity.ENEMY_MACHINE_GUNNER)) {
                // Diagonal shell / brass ammo bandolier across chest
                strokePaint.setColor(vestAccent); strokePaint.setStrokeWidth(3.2f * dp);
                canvas.drawLine(-tw * 0.55f, -th * 0.62f, tw * 0.65f, th * 0.58f, strokePaint);
                strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.5f * dp);
            } else {
                // Shoulder plate carrier straps & chest buckle
                rect.set(-tw * 0.45f, -th * 0.62f, tw * 0.55f, -th * 0.42f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
                rect.set(-tw * 0.45f, th * 0.42f, tw * 0.55f, th * 0.62f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
            }
        }

        // 4. Realistic Arms, Hands & Held Weapon
        int armColor = bareArms ? skinBase : shirtCol;
        int sleeveCol = shirtShade;
        int gloveCol = Color.parseColor("#18181B");
        float armHalfW = r * 0.17f * armThick;

        if (weaponType == Thrive2ndActivity.WEAPON_KNIFE || weaponType == ThriveRealWeaponPack.WEAPON_KATANA) {
            boolean isKatana = (weaponType == ThriveRealWeaponPack.WEAPON_KATANA);
            float swingDeg = (float) Math.sin(slashPhase * Math.PI) * (isKatana ? -95f : -65f) + (isKatana ? 22f : 0f);
            // Left off-hand balance arm
            drawRealisticArm(canvas, r * 0.04f, -r * 0.72f * shoulderW, r * 0.72f, armHalfW, armColor, skinLit, gloveCol, bareArms, isFemale, outline);
            // Right slashing arm + blade
            canvas.save();
            canvas.translate(r * 0.18f, r * 0.60f * shoulderW);
            canvas.rotate(swingDeg);
            drawRealisticArm(canvas, -r * 0.08f, 0f, r * 0.80f, armHalfW, armColor, skinLit, gloveCol, bareArms, isFemale, outline);
            paint.setColor(Color.parseColor("#FACC15"));
            rect.set(r * 0.82f, -r * (isKatana ? 0.34f : 0.28f), r * 0.96f, r * (isKatana ? 0.34f : 0.28f));
            canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
            path.reset();
            if (isKatana) {
                path.moveTo(r * 0.96f, -r * 0.13f); path.quadTo(r * 2.15f, -r * 0.26f, r * 3.15f, -r * 0.45f);
                path.lineTo(r * 2.95f, -r * 0.08f); path.quadTo(r * 2.00f, r * 0.08f, r * 0.96f, r * 0.12f);
            } else {
                path.moveTo(r * 0.96f, -r * 0.18f); path.lineTo(r * 2.05f, -r * 0.04f); path.lineTo(r * 1.72f, r * 0.22f); path.lineTo(r * 0.96f, r * 0.18f);
            }
            path.close();
            paint.setColor(Color.parseColor("#F8FAFC")); canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
            canvas.restore();
        } else if (ThriveLegendWeaponPack.isLegendMeleeWeapon(weaponType)) {
            float swingDeg = (weaponType == ThriveLegendWeaponPack.WEAPON_URUMI)
                    ? (slashPhase > 0.03f
                    ? (ThriveLegendWeaponPack.urumiSwingDir * (72f - (1.0f - slashPhase) * 158f))
                    : ((float) Math.sin(starPhase * 2.4f) * 12f))
                    : ((float) Math.sin(slashPhase * Math.PI) * (weaponType == ThriveLegendWeaponPack.WEAPON_HAMMER ? -75f : -100f) + 26f);
            drawRealisticArm(canvas, r * 0.04f, -r * 0.72f * shoulderW, r * 0.72f, armHalfW, armColor, skinLit, gloveCol, bareArms, isFemale, outline);
            canvas.save();
            canvas.translate(r * 0.18f, r * 0.58f * shoulderW);
            canvas.rotate(swingDeg);
            drawRealisticArm(canvas, -r * 0.08f, 0f, r * 0.80f, armHalfW, armColor, skinLit, gloveCol, bareArms, isFemale, outline);
            ThriveLegendWeaponPack.drawTopDownMelee(canvas, r, dp, weaponType, slashPhase, starPhase, paint, strokePaint, path, rect);
            canvas.restore();
        } else if (weaponType == ThriveWeaponPack.WEAPON_DUAL_SMG) {
            float gunX = -recoilOffset;
            for (int side = -1; side <= 1; side += 2) {
                float armY = r * 0.62f * side;
                drawRealisticArm(canvas, 0f, armY, r * 0.78f + gunX * 0.35f, armHalfW, armColor, skinLit, gloveCol, bareArms, isFemale, outline);
                if (gunDrawer != null) gunDrawer.drawGun(canvas, r * 0.55f + gunX, armY, r, isPlayer, weaponType);
            }
        } else {
            float gunY = r * 0.36f, gunX = -recoilOffset;
            // Left support arm reaching across to barrel handguard
            canvas.save();
            canvas.translate(r * 0.16f, -r * 0.68f * shoulderW);
            canvas.rotate(32f);
            drawRealisticArm(canvas, 0f, 0f, r * 0.92f, armHalfW, armColor, skinLit, gloveCol, bareArms, isFemale, outline);
            canvas.restore();

            // Right firing arm
            drawRealisticArm(canvas, 0f, r * 0.58f * shoulderW, r * 0.78f + gunX * 0.35f, armHalfW, armColor, skinLit, gloveCol, bareArms, isFemale, outline);
            if (gunDrawer != null) gunDrawer.drawGun(canvas, gunX, gunY, r, isPlayer, weaponType);
        }

        // 5. Realistic Sculpted Deltoids / Bare Shoulders / Sleeves
        if (!isFemale) {
            float deltW = r * 0.34f * shoulderW;
            float deltH = r * 0.28f * shoulderW;
            for (int side = -1; side <= 1; side += 2) {
                float sy = side * (r * 0.84f * shoulderW);
                paint.setColor((bareArms && isPlayer) ? shirtCol : sleeveCol);
                canvas.drawOval(-deltW, sy - deltH, deltW * 0.92f, sy + deltH, paint);
                paint.setColor(Color.argb(40, 255, 255, 255));
                canvas.drawOval(-deltW * 0.45f, sy - deltH * 0.65f, deltW * 0.55f, sy + deltH * 0.20f, paint);
                strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.4f * dp);
                canvas.drawOval(-deltW, sy - deltH, deltW * 0.92f, sy + deltH, strokePaint);
            }
        } else {
            // Smooth seamless bare shoulder highlight blending into bare upper arms (no separated round balls)
            for (int side = -1; side <= 1; side += 2) {
                float sy = side * (r * 0.62f);
                paint.setColor(skinBase);
                canvas.drawOval(-r * 0.08f, sy - r * 0.13f, r * 0.24f, sy + r * 0.13f, paint);
                paint.setColor(skinLit);
                canvas.drawOval(r * 0.0f, sy - r * 0.08f, r * 0.18f, sy + r * 0.06f, paint);
            }
        }
    }

    private void drawRealisticArm(Canvas canvas, float startX, float centerY, float length, float halfW,
                                  int armCol, int highlightCol, int gloveCol, boolean bare, boolean isFemale, int outline) {
        drawRealisticArm(canvas, startX, centerY, length, halfW, armCol, highlightCol, gloveCol, bare, isFemale, outline, true);
    }

    private void drawRealisticArm(Canvas canvas, float startX, float centerY, float length, float halfW,
                                  int armCol, int highlightCol, int gloveCol, boolean bare, boolean isFemale,
                                  int outline, boolean drawHand) {
        // Single continuous anatomical tapered arm (rounded shoulder -> bicep -> forearm -> slender wrist)
        float shW = halfW * (isFemale ? 1.15f : 1.06f);
        float midW = halfW * (isFemale ? 0.94f : 1.00f);
        float wristW = halfW * (isFemale ? 0.68f : 0.82f);
        float midX = startX + length * 0.48f;

        path.reset();
        path.moveTo(startX, centerY - shW);
        path.cubicTo(startX - shW * 0.90f, centerY - shW, startX - shW * 0.90f, centerY + shW, startX, centerY + shW);
        path.quadTo(midX, centerY + midW, startX + length, centerY + wristW);
        path.quadTo(startX + length + wristW * 0.55f, centerY, startX + length, centerY - wristW);
        path.quadTo(midX, centerY - midW, startX, centerY - shW);
        path.close();

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(armCol);
        canvas.drawPath(path, paint);

        // Smooth cylindrical upper-arm light sheen along limb length
        strokePaint.setColor(bare ? highlightCol : Color.argb(38, 255, 255, 255));
        strokePaint.setStrokeWidth(halfW * 0.52f);
        canvas.drawLine(startX + length * 0.10f, centerY - halfW * 0.22f,
                startX + length * 0.82f, centerY - wristW * 0.16f, strokePaint);

        // Clean single continuous outer outline
        strokePaint.setColor(outline);
        strokePaint.setStrokeWidth(1.2f * dp);
        canvas.drawPath(path, strokePaint);

        if (drawHand) {
            drawGrippingHand(canvas, startX + length, centerY, halfW, armCol, highlightCol, gloveCol, bare, isFemale, outline);
        }
    }

    private void drawGrippingHand(Canvas canvas, float hx, float hy, float armHalfW,
                                  int skinCol, int skinLit, int gloveCol, boolean bare, boolean isFemale, int outline) {
        float handLen = armHalfW * (isFemale ? 1.12f : 1.16f);
        float handWid = armHalfW * (isFemale ? 0.86f : 1.00f);

        if (isFemale && bare) {
            // Sleek fingerless wrist wrap
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(gloveCol);
            rect.set(hx - handLen * 0.56f, hy - handWid * 0.84f, hx - handLen * 0.12f, hy + handWid * 0.84f);
            canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, paint);

            // Natural skin-toned hand & curled fingers wrapping over the weapon grip
            paint.setColor(skinCol);
            rect.set(hx - handLen * 0.20f, hy - handWid * 0.80f, hx + handLen * 0.65f, hy + handWid * 0.80f);
            canvas.drawRoundRect(rect, handWid * 0.65f, handWid * 0.65f, paint);
            paint.setColor(skinLit);
            canvas.drawOval(hx - handLen * 0.04f, hy - handWid * 0.52f, hx + handLen * 0.48f, hy + handWid * 0.12f, paint);

            strokePaint.setColor(outline);
            strokePaint.setStrokeWidth(1.1f * dp);
            rect.set(hx - handLen * 0.20f, hy - handWid * 0.80f, hx + handLen * 0.65f, hy + handWid * 0.80f);
            canvas.drawRoundRect(rect, handWid * 0.65f, handWid * 0.65f, strokePaint);
        } else {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(gloveCol);
            rect.set(hx - handLen * 0.44f, hy - handWid * 0.88f, hx + handLen * 0.56f, hy + handWid * 0.88f);
            canvas.drawRoundRect(rect, handWid * 0.65f, handWid * 0.65f, paint);
            strokePaint.setColor(outline);
            strokePaint.setStrokeWidth(1.15f * dp);
            canvas.drawRoundRect(rect, handWid * 0.65f, handWid * 0.65f, strokePaint);
        }
    }

    // =========================================================================
    // REALISTIC 2.5D EARTH MODE — HEADS & DISTINCT HAIRSTYLES
    // =========================================================================
    private void drawEarthHeadAndHair(Canvas canvas, float r, boolean isPlayer, boolean isFemale,
                                      int enemyType, boolean isNight) {
        int outline = isNight ? Color.parseColor("#08101C") : Color.parseColor("#1A1C19");
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.5f * dp);
        paint.setStyle(Paint.Style.FILL);

        int skinBase = isNight ? 0xFFC99D79 : 0xFFE6B68F;
        int skinLit = isNight ? 0xFFDFBA9B : 0xFFF7D1B2;
        if (!isPlayer && enemyType == Thrive2ndActivity.ENEMY_MACHINE_GUNNER) {
            skinBase = 0xFFA9744F; skinLit = 0xFFC5906A;
        } else if (!isPlayer && enemyType == Thrive2ndActivity.ENEMY_BOMBER) {
            skinBase = 0xFFC18A64; skinLit = 0xFFDAA580;
        } else if (isFemale) {
            skinBase = isNight ? 0xFFD2A684 : 0xFFF0C29E;
            skinLit = isNight ? 0xFFE6C2A5 : 0xFFFCDAC0;
        }

        // Realistic proportional head size so female shoulders, bust & hourglass silhouette stay clearly visible
        float headR = r * (isFemale ? 0.48f : 0.60f);

        // 1. Small, natural human ears tucked neatly against the temples (no cartoonish protruding ovals)
        paint.setColor(skinBase);
        float earOut = isFemale ? 1.01f : 1.05f;
        float earIn = isFemale ? 0.86f : 0.84f;
        canvas.drawOval(-headR * 0.12f, -headR * earOut, headR * 0.16f, -headR * earIn, paint);
        canvas.drawOval(-headR * 0.12f, headR * earIn, headR * 0.16f, headR * earOut, paint);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.0f * dp);
        canvas.drawOval(-headR * 0.12f, -headR * earOut, headR * 0.16f, -headR * earIn, strokePaint);
        canvas.drawOval(-headR * 0.12f, headR * earIn, headR * 0.16f, headR * earOut, strokePaint);

        // 2. Sculpted realistic oval cranium with directional light
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.35f * dp);
        paint.setColor(skinBase);
        canvas.drawOval(-headR * 0.94f, -headR * 0.90f, headR * 1.02f, headR * 0.90f, paint);
        paint.setColor(skinLit);
        canvas.drawOval(headR * 0.12f, -headR * 0.58f, headR * 0.94f, headR * 0.56f, paint);
        // Subtle delicate nose bridge
        paint.setColor(skinLit);
        canvas.drawCircle(headR * 0.99f, 0f, headR * (isFemale ? 0.12f : 0.15f), paint);
        canvas.drawOval(-headR * 0.94f, -headR * 0.90f, headR * 1.02f, headR * 0.90f, strokePaint);

        // 3. Unique Realistic Hairstyles & Headgear per Character
        if (isPlayer) {
            if (!isFemale) {
                // MALE PLAYER: Crisp Short Soldier Buzz / Crew Cut with side fade & textured top
                int hairDark = isNight ? 0xFF1A1410 : 0xFF2B2018;
                int hairMid = isNight ? 0xFF2E231B : 0xFF453427;
                int hairLit = isNight ? 0xFF4B3A2D : 0xFF6B5340;
                paint.setColor(hairDark);
                rect.set(-headR * 0.98f, -headR * 0.88f, headR * 0.54f, headR * 0.88f);
                canvas.drawRoundRect(rect, headR * 0.72f, headR * 0.72f, paint);
                paint.setColor(hairMid);
                canvas.drawOval(-headR * 0.80f, -headR * 0.66f, headR * 0.58f, headR * 0.66f, paint);
                strokePaint.setColor(hairLit); strokePaint.setStrokeWidth(1.3f * dp);
                canvas.drawLine(-headR * 0.35f, -headR * 0.32f, headR * 0.35f, -headR * 0.24f, strokePaint);
                canvas.drawLine(-headR * 0.42f, 0f, headR * 0.42f, 0f, strokePaint);
                canvas.drawLine(-headR * 0.35f, headR * 0.32f, headR * 0.35f, headR * 0.24f, strokePaint);
                paint.setColor(Color.parseColor("#0F172A"));
                rect.set(headR * 0.58f, -headR * 0.52f, headR * 0.88f, -headR * 0.08f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
                rect.set(headR * 0.58f, headR * 0.08f, headR * 0.88f, headR * 0.52f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
            } else {
                // FEMALE PLAYER: Sleek Pulled-Back Blonde Ponytail Crown + Temple Wisps
                int bDark = isNight ? 0xFF7A5518 : 0xFF9C6914;
                int bDeep = isNight ? 0xFFA27626 : 0xFFC88E1E;
                int bMain = isNight ? 0xFFD9AE48 : 0xFFF3C63B;
                int bShine = isNight ? 0xFFF5E6B3 : 0xFFFEF6C0;

                // Smooth gathered blonde crown tapering toward the rear ponytail tie point
                path.reset();
                path.moveTo(-headR * 1.02f, -headR * 0.36f);
                path.cubicTo(-headR * 0.92f, -headR * 0.96f, headR * 0.06f, -headR * 0.98f, headR * 0.56f, -headR * 0.66f);
                path.quadTo(headR * 0.72f, 0f, headR * 0.56f, headR * 0.66f);
                path.cubicTo(headR * 0.06f, headR * 0.98f, -headR * 0.92f, headR * 0.96f, -headR * 1.02f, headR * 0.36f);
                path.quadTo(-headR * 1.08f, 0f, -headR * 1.02f, -headR * 0.36f);
                path.close();
                paint.setColor(bDeep);
                canvas.drawPath(path, paint);

                // Inner golden crown volume
                paint.setColor(bMain);
                canvas.drawOval(-headR * 0.94f, -headR * 0.84f, headR * 0.56f, headR * 0.84f, paint);

                // Soft side-swept temple wisps framing the face
                for (int side = -1; side <= 1; side += 2) {
                    path.reset();
                    path.moveTo(headR * 0.16f, side * headR * 0.84f);
                    path.quadTo(headR * 0.66f, side * headR * 0.72f, headR * 0.78f, side * headR * 0.24f);
                    path.quadTo(headR * 0.46f, side * headR * 0.36f, headR * 0.12f, side * headR * 0.52f);
                    path.close();
                    paint.setColor(bMain);
                    canvas.drawPath(path, paint);
                }

                // Realistic combed-back hair tension strands converging tightly into the ponytail gather point
                float gatherX = -headR * 0.96f;
                float[] startYFracs = { -0.68f, -0.42f, -0.16f, 0.16f, 0.42f, 0.68f };
                float[] ctrlYFracs  = { -0.78f, -0.48f, -0.18f, 0.18f, 0.48f, 0.78f };
                for (int i = 0; i < startYFracs.length; i++) {
                    path.reset();
                    path.moveTo(headR * (Math.abs(startYFracs[i]) > 0.5f ? 0.36f : 0.56f), headR * startYFracs[i]);
                    path.quadTo(-headR * 0.22f, headR * ctrlYFracs[i], gatherX, headR * (startYFracs[i] * 0.22f));
                    strokePaint.setColor((i % 2 == 0) ? bDark : bShine);
                    strokePaint.setAlpha((i % 2 == 0) ? 115 : 175);
                    strokePaint.setStrokeWidth((i % 2 == 0 ? 0.95f : 1.15f) * dp);
                    canvas.drawPath(path, strokePaint);
                }

                // Soft sunlit sheen halo curving across the top of the crown
                strokePaint.setColor(bShine);
                strokePaint.setAlpha(210);
                strokePaint.setStrokeWidth(1.45f * dp);
                canvas.drawArc(-headR * 0.60f, -headR * 0.62f, headR * 0.48f, headR * 0.62f, -58f, 116f, false, strokePaint);

                // Subtle outline along pulled-back crown edge
                strokePaint.setColor(bDark);
                strokePaint.setAlpha(155);
                strokePaint.setStrokeWidth(1.0f * dp);
                canvas.drawOval(-headR * 0.98f, -headR * 0.88f, headR * 0.60f, headR * 0.88f, strokePaint);
                strokePaint.setAlpha(255);
            }
            return;
        }

        // ENEMY UNIQUE HAIRSTYLES & HEADGEAR
        switch (enemyType) {
            case Thrive2ndActivity.ENEMY_KNIFE_RUSHER: { // Spiky swept-back jet-black hair + red shinobi headband
                paint.setColor(Color.parseColor("#111116"));
                canvas.drawOval(-headR * 1.05f, -headR * 0.94f, headR * 0.52f, headR * 0.94f, paint);
                // Spiky tufts pointing backward
                for (int s = -2; s <= 2; s++) {
                    path.reset();
                    path.moveTo(-headR * 0.5f, s * headR * 0.30f);
                    path.lineTo(-headR * 1.38f, s * headR * 0.38f);
                    path.lineTo(-headR * 0.45f, s * headR * 0.30f + headR * 0.22f);
                    path.close();
                    canvas.drawPath(path, paint);
                }
                // Crimson headband across brow
                paint.setColor(Color.parseColor("#DC2626"));
                rect.set(headR * 0.38f, -headR * 0.88f, headR * 0.64f, headR * 0.88f);
                canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_EAGLE_SCOUT: { // Sandy-brown tactical undercut + comms headset
                paint.setColor(Color.parseColor("#785535"));
                canvas.drawOval(-headR * 0.94f, -headR * 0.74f, headR * 0.62f, headR * 0.74f, paint);
                paint.setColor(Color.parseColor("#A1774E"));
                canvas.drawOval(-headR * 0.55f, -headR * 0.45f, headR * 0.48f, headR * 0.45f, paint);
                // Comms headband
                strokePaint.setColor(Color.parseColor("#1E293B")); strokePaint.setStrokeWidth(2.4f * dp);
                canvas.drawLine(0f, -headR * 0.98f, 0f, headR * 0.98f, strokePaint);
                break;
            }
            case Thrive2ndActivity.ENEMY_SHOTGUNNER: { // Shaved sides + aggressive dark Mohawk ridge
                paint.setColor(Color.parseColor("#27272A"));
                rect.set(-headR * 1.04f, -headR * 0.26f, headR * 0.72f, headR * 0.26f);
                canvas.drawRoundRect(rect, headR * 0.22f, headR * 0.22f, paint);
                paint.setColor(Color.parseColor("#52525B"));
                rect.set(-headR * 0.78f, -headR * 0.12f, headR * 0.54f, headR * 0.12f);
                canvas.drawRoundRect(rect, headR * 0.1f, headR * 0.1f, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_MACHINE_GUNNER: { // Classic flat-top soldier haircut
                paint.setColor(Color.parseColor("#1C1917"));
                rect.set(-headR * 0.92f, -headR * 0.84f, headR * 0.48f, headR * 0.84f);
                canvas.drawRoundRect(rect, headR * 0.36f, headR * 0.36f, paint);
                paint.setColor(Color.parseColor("#3F3A36"));
                rect.set(-headR * 0.68f, -headR * 0.60f, headR * 0.38f, headR * 0.60f);
                canvas.drawRoundRect(rect, headR * 0.2f, headR * 0.2f, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_ROCKET_HEAVY: { // Tough shaved head with crimson combat bandana
                paint.setColor(Color.parseColor("#991B1B"));
                canvas.drawOval(-headR * 1.00f, -headR * 0.96f, headR * 0.58f, headR * 0.96f, paint);
                paint.setColor(Color.parseColor("#DC2626"));
                canvas.drawOval(-headR * 0.82f, -headR * 0.78f, headR * 0.46f, headR * 0.78f, paint);
                // Bandana knot behind head
                canvas.drawCircle(-headR * 1.06f, 0f, headR * 0.22f, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_PYRO: { // Slicked-back ginger hair + orange welder goggles on brow
                paint.setColor(Color.parseColor("#B45309"));
                canvas.drawOval(-headR * 0.98f, -headR * 0.86f, headR * 0.52f, headR * 0.86f, paint);
                paint.setColor(Color.parseColor("#D97706"));
                canvas.drawOval(-headR * 0.72f, -headR * 0.56f, headR * 0.42f, headR * 0.56f, paint);
                // Twin round welder goggles resting on forehead
                paint.setColor(Color.parseColor("#1C1917"));
                canvas.drawCircle(headR * 0.62f, -headR * 0.34f, headR * 0.26f, paint);
                canvas.drawCircle(headR * 0.62f, headR * 0.34f, headR * 0.26f, paint);
                paint.setColor(Color.parseColor("#F59E0B"));
                canvas.drawCircle(headR * 0.64f, -headR * 0.34f, headR * 0.16f, paint);
                canvas.drawCircle(headR * 0.64f, headR * 0.34f, headR * 0.16f, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_SNIPER: { // Woodland camouflage hood + shaggy brown hair peeking front
                paint.setColor(Color.parseColor("#451A03"));
                canvas.drawOval(-headR * 0.5f, -headR * 0.78f, headR * 0.74f, headR * 0.78f, paint);
                // Draped sniper hood
                paint.setColor(Color.parseColor("#3F5238"));
                canvas.drawOval(-headR * 1.12f, -headR * 1.02f, headR * 0.46f, headR * 1.02f, paint);
                paint.setColor(Color.parseColor("#5C754F"));
                canvas.drawCircle(-headR * 0.52f, -headR * 0.42f, headR * 0.32f, paint);
                canvas.drawCircle(-headR * 0.46f, headR * 0.44f, headR * 0.28f, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_LASER: { // Stylish silver-streaked quiff + glowing cyan targeting monocle
                paint.setColor(Color.parseColor("#1E293B"));
                canvas.drawOval(-headR * 0.98f, -headR * 0.88f, headR * 0.58f, headR * 0.88f, paint);
                paint.setColor(Color.parseColor("#CBD5E1"));
                canvas.drawOval(-headR * 0.45f, -headR * 0.32f, headR * 0.62f, headR * 0.28f, paint);
                paint.setColor(Color.parseColor("#00F5D4"));
                rect.set(headR * 0.55f, headR * 0.06f, headR * 0.92f, headR * 0.56f);
                canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_ELECTRIC: { // FEMALE TESLA TROOPER: Electric Platinum-Violet Crown & Swept Bangs
                int eDeep = Color.parseColor("#581C87");
                int eMain = Color.parseColor("#C084FC");
                int eShine = Color.parseColor("#E0F2FE");
                paint.setColor(eDeep);
                canvas.drawOval(-headR * 1.06f, -headR * 1.00f, headR * 0.64f, headR * 1.00f, paint);
                paint.setColor(eMain);
                canvas.drawOval(-headR * 0.94f, -headR * 0.88f, headR * 0.60f, headR * 0.88f, paint);
                strokePaint.setColor(eShine); strokePaint.setStrokeWidth(1.5f * dp);
                canvas.drawArc(-headR * 0.68f, -headR * 0.64f, headR * 0.46f, headR * 0.64f, -65f, 130f, false, strokePaint);
                // Glowing cyan tech hairband
                strokePaint.setColor(Color.parseColor("#38BDF8")); strokePaint.setStrokeWidth(2.0f * dp);
                canvas.drawArc(-headR * 0.65f, -headR * 0.85f, headR * 0.55f, headR * 0.85f, -75f, 150f, false, strokePaint);
                break;
            }
            default: { // ENEMY_BOMBER: Thick tousled dark hair + yellow-tinted blast goggles
                paint.setColor(Color.parseColor("#18181B"));
                canvas.drawOval(-headR * 1.04f, -headR * 0.96f, headR * 0.56f, headR * 0.96f, paint);
                paint.setColor(Color.parseColor("#FACC15"));
                rect.set(headR * 0.56f, -headR * 0.54f, headR * 0.90f, headR * 0.54f);
                canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint);
                break;
            }
        }
    }


    // =========================================================================
    // REALISTIC SMOOTH-SPLINE BLONDE PONYTAIL + SINGLE TIED RED RIBBON (MC ONLY)
    // =========================================================================
    private void drawPlayerPonytailPhysics(Canvas canvas, float cx, float cy, float angleRad,
                                           HairPhysicsChain chain, float r,
                                           boolean isNight, boolean isSpaceMode) {
        float cos = (float) Math.cos(angleRad), sin = (float) Math.sin(angleRad);
        float tieDist = isSpaceMode ? (r * 0.62f) : (r * 0.44f);
        float tieX = cx - cos * tieDist;
        float tieY = cy - sin * tieDist;

        // Anchor node 0 to exact tie point while smoothly preserving full chain physics motion
        float shiftX = tieX - chain.nx[0], shiftY = tieY - chain.ny[0];
        for (int i = 0; i < 6; i++) {
            float w = 1.0f - (i * 0.16f);
            ptCtrlX[i] = chain.nx[i] + shiftX * w;
            ptCtrlY[i] = chain.ny[i] + shiftY * w;
        }

        // Build C1-smooth 17-point quadratic B-spline along the 6 physics nodes (zero blocky segments)
        int outIdx = 0;
        for (int seg = 0; seg < 4; seg++) {
            float sx = (seg == 0) ? ptCtrlX[0] : 0.5f * (ptCtrlX[seg] + ptCtrlX[seg + 1]);
            float sy = (seg == 0) ? ptCtrlY[0] : 0.5f * (ptCtrlY[seg] + ptCtrlY[seg + 1]);
            float qx = ptCtrlX[seg + 1];
            float qy = ptCtrlY[seg + 1];
            float ex = (seg == 3) ? ptCtrlX[5] : 0.5f * (ptCtrlX[seg + 1] + ptCtrlX[seg + 2]);
            float ey = (seg == 3) ? ptCtrlY[5] : 0.5f * (ptCtrlY[seg + 1] + ptCtrlY[seg + 2]);

            int steps = (seg == 3) ? 5 : 4;
            for (int k = 0; k < steps; k++) {
                float t = k / 4.0f;
                float mt = 1.0f - t;
                ptSpineX[outIdx] = mt * mt * sx + 2f * mt * t * qx + t * t * ex;
                ptSpineY[outIdx] = mt * mt * sy + 2f * mt * t * qy + t * t * ey;
                outIdx++;
            }
        }

        // Compute smooth perpendicular normals & realistic gathered ponytail silhouette profile
        for (int i = 0; i < PONYTAIL_SAMPLES; i++) {
            int iPrev = Math.max(0, i - 1);
            int iNext = Math.min(PONYTAIL_SAMPLES - 1, i + 1);
            float tx = ptSpineX[iNext] - ptSpineX[iPrev];
            float ty = ptSpineY[iNext] - ptSpineY[iPrev];
            float len = Math.max(0.001f, (float) Math.hypot(tx, ty));
            ptNormX[i] = -ty / len;
            ptNormY[i] = tx / len;

            // Cinched tight at ribbon (u=0), lush swell after tie (u~0.24), graceful wispy taper to tip (u=1)
            float u = i / (float) (PONYTAIL_SAMPLES - 1);
            float swell = (float) Math.sin(Math.min(1f, u / 0.26f) * (Math.PI * 0.5));
            float taper = (float) Math.pow(Math.max(0f, 1.0f - Math.max(0f, (u - 0.20f) / 0.80f)), 1.32);
            float waveMod = 1.0f + 0.05f * (float) Math.sin(u * 9.0f);
            ptHalfW[i] = r * (0.10f * (1f - u) + 0.27f * swell * taper) * waveMod;
        }

        int colShadow = Color.argb(isSpaceMode ? 85 : (isNight ? 115 : 68), 8, 6, 12);
        int colOutline = isNight ? 0xFF6B4812 : 0xFF8C5A10;
        int colDeep = isNight ? 0xFF9C7022 : (isSpaceMode ? 0xFFB8831C : 0xFFC58B1D);
        int colMain = isNight ? 0xFFD9AE48 : 0xFFF4C83D;
        int colBright = isNight ? 0xFFF2DF9E : 0xFFFEF5BA;

        // 1. Soft directional drop shadow beneath the flowing ponytail
        float shOffX = isNight ? -2.0f * dp : 2.0f * dp;
        float shOffY = 2.4f * dp;
        buildPonytailPolygon(path, 1.06f, shOffX, shOffY);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colShadow);
        canvas.drawPath(path, paint);

        // 2. Full sculpted deep golden-honey base volume
        buildPonytailPolygon(path, 1.0f, 0f, 0f);
        paint.setColor(colDeep);
        canvas.drawPath(path, paint);

        // 3. Inner luminous blonde mass shifted gently toward the light
        buildPonytailPolygon(path, 0.78f, -shOffX * 0.25f, -shOffY * 0.22f);
        paint.setColor(colMain);
        canvas.drawPath(path, paint);

        // 4. Continuous silky hair strands running root-to-tip for natural fiber realism
        float[] strandPos = { -0.66f, -0.40f, -0.15f, 0.12f, 0.38f, 0.64f };
        for (int s = 0; s < strandPos.length; s++) {
            path.reset();
            for (int i = 0; i < PONYTAIL_SAMPLES; i++) {
                float u = i / (float) (PONYTAIL_SAMPLES - 1);
                float ripple = (float) Math.sin(u * 6.5f + s * 1.15f) * 0.08f * (1f - u);
                float lat = (strandPos[s] + ripple) * ptHalfW[i];
                float sx = ptSpineX[i] + ptNormX[i] * lat;
                float sy = ptSpineY[i] + ptNormY[i] * lat;
                if (i == 0) path.moveTo(sx, sy); else path.lineTo(sx, sy);
            }
            boolean isLightStrand = (s == 1 || s == 3 || s == 4);
            strokePaint.setColor(isLightStrand ? colBright : colOutline);
            strokePaint.setAlpha(isLightStrand ? 185 : 105);
            strokePaint.setStrokeWidth((isLightStrand ? 1.15f : 0.90f) * dp);
            canvas.drawPath(path, strokePaint);
        }

        // 5. Curved sunlit specular sheen band across the upper arch of the ponytail swell
        path.reset();
        for (int i = 2; i <= 6; i++) {
            float sx = ptSpineX[i] - ptNormX[i] * (ptHalfW[i] * 0.18f);
            float sy = ptSpineY[i] - ptNormY[i] * (ptHalfW[i] * 0.18f);
            if (i == 2) path.moveTo(sx, sy); else path.lineTo(sx, sy);
        }
        strokePaint.setColor(colBright);
        strokePaint.setAlpha(210);
        strokePaint.setStrokeWidth(2.1f * dp);
        canvas.drawPath(path, strokePaint);

        // 6. Delicate wispy flyaway tips curling subtly off the lower end
        for (int side = -1; side <= 1; side += 2) {
            int startI = 12;
            path.reset();
            path.moveTo(ptSpineX[startI] + ptNormX[startI] * (ptHalfW[startI] * 0.55f * side),
                    ptSpineY[startI] + ptNormY[startI] * (ptHalfW[startI] * 0.55f * side));
            int midI = 14, endI = 16;
            float tipSpread = r * 0.11f * side;
            path.quadTo(ptSpineX[midI] + ptNormX[midI] * (ptHalfW[midI] * 0.95f * side),
                    ptSpineY[midI] + ptNormY[midI] * (ptHalfW[midI] * 0.95f * side),
                    ptSpineX[endI] + ptNormX[endI] * tipSpread,
                    ptSpineY[endI] + ptNormY[endI] * tipSpread);
            strokePaint.setColor(side < 0 ? colMain : colDeep);
            strokePaint.setAlpha(220);
            strokePaint.setStrokeWidth(1.25f * dp);
            canvas.drawPath(path, strokePaint);
        }

        // 7. Crisp delicate outer contour outline around full ponytail silhouette
        buildPonytailPolygon(path, 1.0f, 0f, 0f);
        strokePaint.setColor(colOutline);
        strokePaint.setAlpha(185);
        strokePaint.setStrokeWidth(1.0f * dp);
        canvas.drawPath(path, strokePaint);
        strokePaint.setAlpha(255);
    }

    private void buildPonytailPolygon(Path outPath, float widthScale, float offX, float offY) {
        outPath.reset();
        for (int i = 0; i < PONYTAIL_SAMPLES; i++) {
            float w = ptHalfW[i] * widthScale;
            float x = ptSpineX[i] + ptNormX[i] * w + offX;
            float y = ptSpineY[i] + ptNormY[i] * w + offY;
            if (i == 0) outPath.moveTo(x, y); else outPath.lineTo(x, y);
        }
        for (int i = PONYTAIL_SAMPLES - 1; i >= 0; i--) {
            float w = ptHalfW[i] * widthScale;
            float x = ptSpineX[i] - ptNormX[i] * w + offX;
            float y = ptSpineY[i] - ptNormY[i] * w + offY;
            outPath.lineTo(x, y);
        }
        outPath.close();
    }

    private void drawPlayerPonytailRibbon(Canvas canvas, float r, boolean isNight, boolean isSpaceMode, float starPhase) {
        float tieX = ptSpineX[0], tieY = ptSpineY[0];
        // Align ribbon dynamically with live ponytail base exit angle
        float baseAng = (float) Math.atan2(ptSpineY[2] - tieY, ptSpineX[2] - tieX);
        float midAng = (float) Math.atan2(ptSpineY[5] - ptSpineY[2], ptSpineX[5] - ptSpineX[2]);
        float bendDiff = (float) Math.atan2(Math.sin(midAng - baseAng), Math.cos(midAng - baseAng));
        float tailBend = Math.max(-0.55f, Math.min(0.55f, bendDiff * 0.65f));
        float flutter = (float) Math.sin(starPhase * (isSpaceMode ? 2.4f : 3.4f)) * 0.08f;

        int redOutline = Color.parseColor("#450A0A");
        int redDeep = isNight ? Color.parseColor("#7F1D1D") : Color.parseColor("#991B1B");
        int redMain = isNight ? Color.parseColor("#B91C1C") : Color.parseColor("#DC2626");
        int redSilk = isNight ? Color.parseColor("#EF4444") : Color.parseColor("#F87171");

        canvas.save();
        canvas.translate(tieX, tieY);
        canvas.rotate((float) Math.toDegrees(baseAng));
        paint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(0.95f * dp);

        // 1. Two flowing single-ribbon silk tails trailing along the ponytail with notched swallowtail tips
        float[] tailLens = { r * 0.62f, r * 0.50f };
        float[] sideDirs = { -1f, 1f };
        for (int k = 0; k < 2; k++) {
            float dir = sideDirs[k];
            float tLen = tailLens[k];
            float curveY = (dir * r * 0.24f) + (tailBend + flutter * (k == 0 ? 1f : -0.8f)) * r * 0.42f;
            float tipX = tLen;
            float tipY = curveY;
            float wBase = r * 0.048f;
            float wTip = r * 0.072f;

            path.reset();
            path.moveTo(r * 0.02f, dir * r * 0.04f - wBase);
            path.quadTo(tLen * 0.52f, curveY * 0.52f - wTip * 0.85f, tipX, tipY - wTip);
            path.lineTo(tipX - r * 0.075f, tipY); // Swallowtail V-notch
            path.lineTo(tipX, tipY + wTip);
            path.quadTo(tLen * 0.52f, curveY * 0.52f + wTip * 0.85f, r * 0.02f, dir * r * 0.04f + wBase);
            path.close();

            paint.setColor(k == 0 ? redMain : redDeep);
            canvas.drawPath(path, paint);
            strokePaint.setColor(redOutline);
            canvas.drawPath(path, strokePaint);

            // Fine satin fold highlight running down the center of each ribbon tail
            path.reset();
            path.moveTo(r * 0.05f, dir * r * 0.04f);
            path.quadTo(tLen * 0.50f, curveY * 0.52f, tipX - r * 0.11f, tipY);
            strokePaint.setColor(redSilk);
            strokePaint.setAlpha(155);
            strokePaint.setStrokeWidth(0.85f * dp);
            canvas.drawPath(path, strokePaint);
            strokePaint.setAlpha(255);
            strokePaint.setStrokeWidth(0.95f * dp);
        }

        // 2. Compact, graceful folded silk ribbon loops angled slightly back along the hair tie
        for (int side = -1; side <= 1; side += 2) {
            canvas.save();
            canvas.rotate(side * 22f);
            path.reset();
            path.moveTo(0f, 0f);
            path.cubicTo(-r * 0.10f, side * r * 0.24f, r * 0.16f, side * r * 0.30f, r * 0.18f, side * r * 0.16f);
            path.cubicTo(r * 0.18f, side * r * 0.07f, r * 0.08f, side * r * 0.02f, 0f, 0f);
            path.close();

            paint.setColor(redMain);
            canvas.drawPath(path, paint);
            // Inner silk fold shadow crease
            paint.setColor(redDeep);
            canvas.drawOval(r * 0.01f, side > 0 ? r * 0.08f : -r * 0.18f, r * 0.12f, side > 0 ? r * 0.18f : -r * 0.08f, paint);
            // Satin rim highlight
            strokePaint.setColor(redSilk);
            strokePaint.setAlpha(155);
            canvas.drawLine(-r * 0.02f, side * r * 0.12f, r * 0.12f, side * r * 0.21f, strokePaint);
            strokePaint.setAlpha(255);
            strokePaint.setColor(redOutline);
            canvas.drawPath(path, strokePaint);
            canvas.restore();
        }

        // 3. Snug crimson silk hair-tie band wrapping tightly around the cinched ponytail root
        rect.set(-r * 0.06f, -r * 0.15f, r * 0.07f, r * 0.15f);
        paint.setColor(redDeep);
        canvas.drawRoundRect(rect, 2.2f * dp, 2.2f * dp, paint);
        strokePaint.setColor(redOutline);
        canvas.drawRoundRect(rect, 2.2f * dp, 2.2f * dp, strokePaint);

        // 4. Sculpted central tied knot with satin specular highlight
        rect.set(-r * 0.07f, -r * 0.085f, r * 0.08f, r * 0.085f);
        paint.setColor(redMain);
        canvas.drawRoundRect(rect, 2.6f * dp, 2.6f * dp, paint);
        paint.setColor(redSilk);
        canvas.drawOval(-r * 0.03f, -r * 0.05f, r * 0.045f, r * 0.015f, paint);
        strokePaint.setColor(redOutline);
        canvas.drawRoundRect(rect, 2.6f * dp, 2.6f * dp, strokePaint);

        canvas.restore();
        paint.setStyle(Paint.Style.FILL);
    }

    // =========================================================================
    // WORLD-SPACE FLOWING PHYSICS HAIR RENDERER (BLONDE PLAYER & FEMALE TESLA)
    // =========================================================================
    private void drawFlowingPhysicsHair(Canvas canvas, HairPhysicsChain chain, float r,
                                        boolean isBlonde, boolean isNight, boolean isSpaceMode) {
        int colShadow = Color.argb(isSpaceMode ? 90 : 75, 10, 8, 16);
        int colDeep, colMain, colShine;
        if (isBlonde) {
            colDeep = isNight ? 0xFF9A6F22 : (isSpaceMode ? 0xFFB8841E : 0xFFC48A1E);
            colMain = isNight ? 0xFFD6AC46 : 0xFFF5CA3C;
            colShine = isNight ? 0xFFF5E6B3 : 0xFFFEF9C3;
        } else {
            colDeep = Color.parseColor("#4C1D95");
            colMain = Color.parseColor("#C084FC");
            colShine = Color.parseColor("#BAE6FD");
        }

        // Draw 3 overlapping flowing locks (center primary volume + left/right cascading side locks)
        float[] sideOffsets = { 0f, -r * 0.24f, r * 0.24f };
        float[] widthMults = { 1.00f, 0.68f, 0.68f };

        for (int s = 0; s < 3; s++) {
            float off = sideOffsets[s];
            float baseW = r * 0.44f * widthMults[s];
            for (int i = 0; i < HairPhysicsChain.NODES - 1; i++) {
                float x1 = chain.nx[i], y1 = chain.ny[i];
                float x2 = chain.nx[i + 1], y2 = chain.ny[i + 1];
                float dx = x2 - x1, dy = y2 - y1;
                float len = Math.max(0.001f, (float) Math.hypot(dx, dy));
                float px = -dy / len, py = dx / len;

                float t1 = i / (float) (HairPhysicsChain.NODES - 1);
                float taper = 1.0f - (t1 * 0.78f);
                float offScaled = off * (1.0f - t1 * 0.45f);

                float ax = x1 + px * offScaled, ay = y1 + py * offScaled;
                float bx = x2 + px * (off * (1.0f - ((i + 1f) / (HairPhysicsChain.NODES - 1f)) * 0.45f));
                float by = y2 + py * (off * (1.0f - ((i + 1f) / (HairPhysicsChain.NODES - 1f)) * 0.45f));

                // Soft under-shadow
                strokePaint.setColor(colShadow);
                strokePaint.setStrokeWidth(baseW * taper * 1.18f);
                canvas.drawLine(ax + 1.5f * dp, ay + 1.8f * dp, bx + 1.5f * dp, by + 1.8f * dp, strokePaint);

                // Deep base volume
                strokePaint.setColor(colDeep);
                strokePaint.setStrokeWidth(baseW * taper);
                canvas.drawLine(ax, ay, bx, by, strokePaint);

                // Main luminous golden / platinum lock
                strokePaint.setColor(colMain);
                strokePaint.setStrokeWidth(baseW * taper * 0.72f);
                canvas.drawLine(ax, ay, bx, by, strokePaint);

                // Fine silk highlight streak along upper locks
                if (s == 0 || i < 3) {
                    strokePaint.setColor(colShine);
                    strokePaint.setStrokeWidth(Math.max(1.1f * dp, baseW * taper * 0.28f));
                    canvas.drawLine(ax, ay, bx, by, strokePaint);
                }
            }
        }
    }

    // =========================================================================
    // SPACE MODE (AMOLED) — REALISTIC EVA SPACE SUITS & THRUSTER JETPACKS
    // =========================================================================
    private static final int[] SPACE_SUIT_MAIN  = { 0xFF4C0519, 0xFF3B0764, 0xFF1E293B, 0xFF064E3B, 0xFF27272A, 0xFF7C2D12, 0xFF1E1B4B, 0xFF0F766E, 0xFF3B0764, 0xFF4A044E };
    private static final int[] SPACE_SUIT_PLATE = { 0xFF881337, 0xFF581C87, 0xFF334155, 0xFF047857, 0xFF3F3F46, 0xFF9A3412, 0xFF312E81, 0xFF115E59, 0xFF6B21A8, 0xFF701A75 };
    private static final int[] SPACE_SUIT_TRIM  = { 0xFFF43F5E, 0xFFC084FC, 0xFFFB923C, 0xFF34D399, 0xFFEF4444, 0xFFF97316, 0xFF818CF8, 0xFF2DD4BF, 0xFF38BDF8, 0xFFFF2A85 };

    private void drawSpaceLowerAndTorso(Canvas canvas, float r, boolean isPlayer, boolean isFemale,
                                        int enemyType, int weaponType, float walkPhase,
                                        float recoilOffset, float slashPhase, boolean jetpackActive,
                                        float starPhase, GunDrawer gunDrawer) {
        int idx = Math.max(0, Math.min(9, enemyType));
        int suitMain, suitPlate, suitTrim;
        if (isPlayer) {
            suitMain = isFemale ? 0xFFF0F9FF : 0xFFF1F5F9;
            suitPlate = isFemale ? 0xFFBAE6FD : 0xFFCBD5E1;
            suitTrim = isFemale ? 0xFF0EA5E9 : 0xFF0284C7;
        } else {
            suitMain = SPACE_SUIT_MAIN[idx];
            suitPlate = SPACE_SUIT_PLATE[idx];
            suitTrim = SPACE_SUIT_TRIM[idx];
        }

        int outline = Color.parseColor("#020617");
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.6f * dp);
        paint.setStyle(Paint.Style.FILL);

        float shoulderW = isFemale ? 0.88f : (isPlayer ? 1.12f : (enemyType == Thrive2ndActivity.ENEMY_ROCKET_HEAVY ? 1.22f : 1.04f));

        // 1. Magnetic Zero-G Astro Boots
        float stride = (float) Math.sin(walkPhase) * (r * 0.28f);
        paint.setColor(Color.parseColor("#64748B"));
        rect.set(stride - r * 0.24f, -r * 0.64f * shoulderW, stride + r * 0.34f, -r * 0.32f * shoulderW);
        canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
        rect.set(-stride - r * 0.24f, r * 0.32f * shoulderW, -stride + r * 0.34f, r * 0.64f * shoulderW);
        canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);

        // 2. Pressurized Twin Ion-Thruster EVA Jetpack
        float jpW = isFemale ? 0.64f : 0.78f;
        paint.setColor(Color.parseColor("#475569"));
        rect.set(-r * 1.16f, -r * jpW, -r * 0.34f, -r * 0.14f); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, paint); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, strokePaint);
        rect.set(-r * 1.16f, r * 0.14f, -r * 0.34f, r * jpW); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, paint); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, strokePaint);
        paint.setColor(suitTrim);
        rect.set(-r * 0.98f, -r * 0.28f, -r * 0.42f, r * 0.28f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, strokePaint);

        if (jetpackActive) {
            float flameLen = r * (1.58f + (float) Math.sin(starPhase * 6.5f) * 0.26f);
            paint.setColor(isPlayer ? Color.parseColor("#38BDF8") : Color.parseColor("#FB923C"));
            path.reset(); path.moveTo(-r * 1.16f, -r * (jpW - 0.14f)); path.lineTo(-flameLen, -r * (jpW * 0.58f)); path.lineTo(-r * 1.16f, -r * 0.26f); path.close(); canvas.drawPath(path, paint);
            path.reset(); path.moveTo(-r * 1.16f, r * 0.26f); path.lineTo(-flameLen, r * (jpW * 0.58f)); path.lineTo(-r * 1.16f, r * (jpW - 0.14f)); path.close(); canvas.drawPath(path, paint);
            // Hot plasma inner core
            paint.setColor(Color.WHITE);
            float coreLen = r * 1.38f;
            path.reset(); path.moveTo(-r * 1.16f, -r * (jpW - 0.22f)); path.lineTo(-coreLen, -r * (jpW * 0.58f)); path.lineTo(-r * 1.16f, -r * 0.34f); path.close(); canvas.drawPath(path, paint);
            path.reset(); path.moveTo(-r * 1.16f, r * 0.34f); path.lineTo(-coreLen, r * (jpW * 0.58f)); path.lineTo(-r * 1.16f, r * (jpW - 0.22f)); path.close(); canvas.drawPath(path, paint);
        }

        // 3. Space Suit Torso (Contoured Hourglass Exo-Suit for Female vs Armored EVA Rig for Male)
        if (isFemale) {
            paint.setColor(suitMain);
            rect.set(-r * 0.44f, -r * 0.78f, r * 0.08f, r * 0.78f); canvas.drawRoundRect(rect, r * 0.32f, r * 0.32f, paint); canvas.drawRoundRect(rect, r * 0.32f, r * 0.32f, strokePaint);
            paint.setColor(suitTrim);
            rect.set(-r * 0.28f, -r * 0.56f, r * 0.20f, r * 0.56f); canvas.drawRoundRect(rect, r * 0.22f, r * 0.22f, paint);
            paint.setColor(suitMain);
            rect.set(-r * 0.16f, -r * 0.80f, r * 0.42f, r * 0.80f); canvas.drawRoundRect(rect, r * 0.34f, r * 0.34f, paint); canvas.drawRoundRect(rect, r * 0.34f, r * 0.34f, strokePaint);
            paint.setColor(suitPlate);
            rect.set(0f, -r * 0.52f, r * 0.36f, r * 0.52f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint);
        } else {
            float tw = r * 0.45f, th = r * 0.94f * shoulderW;
            paint.setColor(suitMain);
            rect.set(-tw, -th, tw, th); canvas.drawRoundRect(rect, r * 0.38f, r * 0.38f, paint); canvas.drawRoundRect(rect, r * 0.38f, r * 0.38f, strokePaint);
            paint.setColor(suitPlate);
            rect.set(-tw * 0.72f, -th * 0.70f, tw * 0.86f, th * 0.70f); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, paint);
            // Glowing chest telemetry core
            paint.setColor(suitTrim);
            rect.set(tw * 0.18f, -r * 0.24f, tw * 0.62f, r * 0.24f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
        }

        // 4. Pressurized EVA Arms & Weapon
        float armHalfW = r * (isFemale ? 0.15f : 0.19f);
        int gloveCol = Color.parseColor("#CBD5E1");
        if (weaponType == Thrive2ndActivity.WEAPON_KNIFE || weaponType == ThriveRealWeaponPack.WEAPON_KATANA) {
            boolean isKatana = (weaponType == ThriveRealWeaponPack.WEAPON_KATANA);
            float swingDeg = (float) Math.sin(slashPhase * Math.PI) * (isKatana ? -95f : -65f) + (isKatana ? 22f : 0f);
            drawRealisticArm(canvas, r * 0.04f, -r * 0.72f * shoulderW, r * 0.72f, armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline);
            canvas.save();
            canvas.translate(r * 0.18f, r * 0.60f * shoulderW);
            canvas.rotate(swingDeg);
            drawRealisticArm(canvas, -r * 0.08f, 0f, r * 0.80f, armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline);
            paint.setColor(Color.parseColor("#38BDF8"));
            rect.set(r * 0.82f, -r * (isKatana ? 0.34f : 0.28f), r * 0.96f, r * (isKatana ? 0.34f : 0.28f)); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
            path.reset();
            if (isKatana) {
                path.moveTo(r * 0.96f, -r * 0.13f); path.quadTo(r * 2.15f, -r * 0.26f, r * 3.15f, -r * 0.45f);
                path.lineTo(r * 2.95f, -r * 0.08f); path.quadTo(r * 2.00f, r * 0.08f, r * 0.96f, r * 0.12f);
            } else {
                path.moveTo(r * 0.96f, -r * 0.18f); path.lineTo(r * 2.05f, -r * 0.04f); path.lineTo(r * 1.72f, r * 0.22f); path.lineTo(r * 0.96f, r * 0.18f);
            }
            path.close();
            paint.setColor(Color.parseColor("#E0F2FE")); canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
            canvas.restore();
        } else if (ThriveLegendWeaponPack.isLegendMeleeWeapon(weaponType)) {
            float swingDeg = (weaponType == ThriveLegendWeaponPack.WEAPON_URUMI)
                    ? (slashPhase > 0.03f
                    ? (ThriveLegendWeaponPack.urumiSwingDir * (72f - (1.0f - slashPhase) * 158f))
                    : ((float) Math.sin(starPhase * 2.4f) * 12f))
                    : ((float) Math.sin(slashPhase * Math.PI) * (weaponType == ThriveLegendWeaponPack.WEAPON_HAMMER ? -75f : -100f) + 24f);
            drawRealisticArm(canvas, r * 0.04f, -r * 0.72f * shoulderW, r * 0.72f, armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline);
            canvas.save();
            canvas.translate(r * 0.18f, r * 0.58f * shoulderW);
            canvas.rotate(swingDeg);
            drawRealisticArm(canvas, -r * 0.08f, 0f, r * 0.80f, armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline);
            ThriveLegendWeaponPack.drawTopDownMelee(canvas, r, dp, weaponType, slashPhase, starPhase, paint, strokePaint, path, rect);
            canvas.restore();
        } else if (weaponType == ThriveWeaponPack.WEAPON_DUAL_SMG) {
            float gunX = -recoilOffset;
            for (int side = -1; side <= 1; side += 2) {
                float armY = r * 0.62f * side;
                drawRealisticArm(canvas, 0f, armY, r * 0.78f + gunX * 0.35f, armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline);
                if (gunDrawer != null) gunDrawer.drawGun(canvas, r * 0.55f + gunX, armY, r, isPlayer, weaponType);
            }
        } else {
            float gunY = r * 0.36f, gunX = -recoilOffset;
            canvas.save();
            canvas.translate(r * 0.16f, -r * 0.68f * shoulderW);
            canvas.rotate(32f);
            drawRealisticArm(canvas, 0f, 0f, r * 0.92f, armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline);
            canvas.restore();
            drawRealisticArm(canvas, 0f, r * 0.58f * shoulderW, r * 0.78f + gunX * 0.35f, armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline);
            if (gunDrawer != null) gunDrawer.drawGun(canvas, gunX, gunY, r, isPlayer, weaponType);
        }

        // 5. Armored EVA Shoulder Pauldrons
        paint.setColor(suitTrim);
        rect.set(-r * 0.32f, -r * 1.02f * shoulderW, r * 0.26f, -r * 0.58f * shoulderW); canvas.drawRoundRect(rect, 6f * dp, 6f * dp, paint); canvas.drawRoundRect(rect, 6f * dp, 6f * dp, strokePaint);
        rect.set(-r * 0.32f, r * 0.58f * shoulderW, r * 0.26f, r * 1.02f * shoulderW); canvas.drawRoundRect(rect, 6f * dp, 6f * dp, paint); canvas.drawRoundRect(rect, 6f * dp, 6f * dp, strokePaint);
    }

    private void drawSpaceHeadAndHelmet(Canvas canvas, float r, boolean isPlayer, boolean isFemale, int enemyType) {
        int idx = Math.max(0, Math.min(9, enemyType));
        int outline = Color.parseColor("#020617");
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.6f * dp);
        paint.setStyle(Paint.Style.FILL);

        // Metallic neck seal collar ring
        paint.setColor(Color.parseColor("#64748B"));
        canvas.drawCircle(0f, 0f, r * 0.74f, paint); canvas.drawCircle(0f, 0f, r * 0.74f, strokePaint);

        if (isFemale) {
            // Sleek Crystal-Dome Astro Helmet showing hair crown & glowing HUD visor rim
            paint.setColor(isPlayer ? 0xFFF0F9FF : SPACE_SUIT_PLATE[idx]);
            canvas.drawCircle(0f, 0f, r * 0.67f, paint); canvas.drawCircle(0f, 0f, r * 0.67f, strokePaint);
            // Visible blonde/platinum crown beneath translucent crystal canopy
            paint.setColor(isPlayer ? Color.parseColor("#F5CA3C") : Color.parseColor("#C084FC"));
            canvas.drawOval(-r * 0.56f, -r * 0.50f, r * 0.34f, r * 0.50f, paint);
            // Translucent cyan/violet reflective energy faceplate
            paint.setColor(isPlayer ? Color.parseColor("#CC38BDF8") : Color.parseColor("#CCA855F7"));
            rect.set(r * 0.08f, -r * 0.46f, r * 0.62f, r * 0.46f);
            canvas.drawRoundRect(rect, r * 0.34f, r * 0.34f, paint); canvas.drawRoundRect(rect, r * 0.34f, r * 0.34f, strokePaint);
            // Glass specular gleam
            paint.setColor(Color.WHITE);
            canvas.drawOval(r * 0.28f, -r * 0.34f, r * 0.48f, -r * 0.10f, paint);
        } else {
            // Classic Heavy Pressurized EVA Astronaut Helmet + Reflective Visor
            int helmCol = isPlayer ? Color.WHITE : SPACE_SUIT_PLATE[idx];
            int visorCol = isPlayer ? Color.parseColor("#0284C7") : SPACE_SUIT_TRIM[idx];
            paint.setColor(helmCol);
            canvas.drawCircle(0f, 0f, r * 0.68f, paint); canvas.drawCircle(0f, 0f, r * 0.68f, strokePaint);
            // Reflective gold/cyan curved visor
            paint.setColor(visorCol);
            rect.set(r * 0.04f, -r * 0.50f, r * 0.64f, r * 0.50f);
            canvas.drawRoundRect(rect, r * 0.36f, r * 0.36f, paint); canvas.drawRoundRect(rect, r * 0.36f, r * 0.36f, strokePaint);
            // Bright specular reflection across curved visor
            paint.setColor(Color.argb(215, 255, 255, 255));
            canvas.drawOval(r * 0.24f, -r * 0.38f, r * 0.48f, -r * 0.12f, paint);
        }
    }
}