package com.abhinav.ownapp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

@SuppressWarnings("all")
public class ThriveCharacterRenderer {

    public interface GunDrawer {
        void drawGun(Canvas canvas, float gx, float gy, float r, boolean isPlayer, int weaponType);
    }

    // Sleeve styles: 0 = sleeveless (females only), 1 = half-sleeve (some male enemies), 2 = full-sleeve (male MC & armored enemies)
    private static final int SLEEVE_NONE = 0, SLEEVE_HALF = 1, SLEEVE_FULL = 2;

    // =========================================================================
    // 6-NODE WORLD-SPACE HAIR MOTION PHYSICS CHAIN (TRAILING, TURNING & WIND)
    // =========================================================================
    public static class HairPhysicsChain {
        private static final int NODES = 6;
        final float[] nx = new float[NODES], ny = new float[NODES];
        private final float[] vx = new float[NODES], vy = new float[NODES];
        private boolean initialized = false;

        public void reset(float entityX, float entityY, float angleRad, float radius) {
            float cos = (float) Math.cos(angleRad), sin = (float) Math.sin(angleRad);
            float anchorX = entityX - cos * (radius * 0.36f), anchorY = entityY - sin * (radius * 0.36f);
            float segLen = radius * 0.34f;
            for (int i = 0; i < NODES; i++) {
                nx[i] = anchorX - cos * (segLen * i); ny[i] = anchorY - sin * (segLen * i);
                vx[i] = 0f; vy[i] = 0f;
            }
            initialized = true;
        }

        public void update(float entityX, float entityY, float angleRad, float radius,
                           float starPhase, boolean isSpaceMode) {
            if (!initialized) { reset(entityX, entityY, angleRad, radius); return; }
            float cos = (float) Math.cos(angleRad), sin = (float) Math.sin(angleRad);
            float backX = -cos, backY = -sin, perpX = -sin, perpY = cos, segLen = radius * 0.34f;
            nx[0] = entityX + backX * (radius * 0.34f); ny[0] = entityY + backY * (radius * 0.34f);
            float drag = isSpaceMode ? 0.88f : 0.78f;
            float windAmp = (isSpaceMode ? 0.42f : 0.28f) * radius * 0.08f;

            for (int i = 1; i < NODES; i++) {
                float prevX = nx[i], prevY = ny[i], tipFrac = i / (float) (NODES - 1);
                float wave = (float) Math.sin(starPhase * (isSpaceMode ? 1.8f : 2.6f) - i * 0.75f) * windAmp * (0.4f + tipFrac);
                float drape = radius * (isSpaceMode ? 0.025f : 0.055f);
                nx[i] += vx[i] * drag + backX * drape + perpX * wave;
                ny[i] += vy[i] * drag + backY * drape + perpY * wave;

                float relX = nx[i] - entityX, relY = ny[i] - entityY;
                float frontDot = relX * cos + relY * sin;
                if (frontDot > radius * 0.12f) {
                    float sideSign = ((relX * perpX + relY * perpY) >= 0f) ? 1f : -1f;
                    nx[i] += (backX * 0.65f + perpX * sideSign * 0.75f) * (frontDot * 0.45f);
                    ny[i] += (backY * 0.65f + perpY * sideSign * 0.75f) * (frontDot * 0.45f);
                }

                float dx = nx[i] - nx[i - 1], dy = ny[i] - ny[i - 1], d = (float) Math.hypot(dx, dy);
                if (d > 0.001f) { nx[i] = nx[i - 1] + (dx / d) * segLen; ny[i] = ny[i - 1] + (dy / d) * segLen; }
                else { nx[i] = nx[i - 1] + backX * segLen; ny[i] = ny[i - 1] + backY * segLen; }
                vx[i] = (nx[i] - prevX) * 0.85f; vy[i] = (ny[i] - prevY) * 0.85f;
            }
        }
    }

    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), hlPath = new Path(), sleevePath = new Path();
    private final RectF rect = new RectF();

    // Reusable 13-sample buffers for smooth, organic human limbs (zero per-frame allocation)
    private static final int ARM_SAMPLES = 13;
    private final float[] armX = new float[ARM_SAMPLES], armY = new float[ARM_SAMPLES];
    private final float[] armNX = new float[ARM_SAMPLES], armNY = new float[ARM_SAMPLES];
    private final float[] armUX = new float[ARM_SAMPLES], armUY = new float[ARM_SAMPLES];
    private final float[] armW = new float[ARM_SAMPLES];

    private static final float[] ARM_PROFILE_FEMALE = { 1.15f, 1.13f, 1.09f, 1.05f, 1.01f, 0.97f, 0.95f, 0.93f, 0.89f, 0.84f, 0.78f, 0.72f, 0.66f };
    // Athletic fighter arm contour: sculpted deltoid -> bicep -> crisp elbow pinch -> muscular forearm flexor -> lean wrist
    private static final float[] ARM_PROFILE_MALE   = { 1.08f, 1.12f, 1.06f, 0.97f, 0.88f, 0.81f, 0.86f, 0.95f, 0.92f, 0.83f, 0.73f, 0.64f, 0.58f };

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

        // PASS 1: GROUND SHADOW, LEGS, PACK, SCULPTED HUMAN BODY, ARMS, HANDS & WEAPON
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(deg);
        paint.setAlpha(255); strokePaint.setAlpha(255);

        if (!isSpaceMode) {
            paint.setStyle(Paint.Style.FILL);
            int shCore = isMoonlightMode ? Color.argb(135, 2, 8, 20) : Color.argb(85, 10, 20, 10);
            paint.setShader(new RadialGradient(-r * 0.06f, r * 0.06f, r * 1.24f,
                    new int[]{shCore, Color.TRANSPARENT}, new float[]{0.32f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawOval(-r * 1.12f, -r * 1.18f, r * 1.08f, r * 1.26f, paint);
            paint.setShader(null); paint.setAlpha(255);
        }

        if (isSpaceMode) {
            drawSpaceLowerAndTorso(canvas, r, isPlayer, isFemale, enemyType, weaponType,
                    walkPhase, recoilOffset, slashPhase, jetpackActive, starPhase, gunDrawer);
        } else {
            drawEarthLowerAndTorso(canvas, r, isPlayer, isFemale, enemyType, weaponType,
                    walkPhase, recoilOffset, slashPhase, isMoonlightMode, starPhase, gunDrawer);
        }
        canvas.restore();

        // PASS 2: WORLD-SPACE PHYSICS HAIR (FEMALE MC = PONYTAIL, FEMALE ENEMY = LOOSE HAIR)
        if (isFemale && hairChain != null && hairChain.initialized) {
            if (isPlayer) drawPlayerPonytailPhysics(canvas, cx, cy, angleRad, hairChain, r, isMoonlightMode, isSpaceMode);
            else drawFlowingPhysicsHair(canvas, hairChain, r, false, isMoonlightMode, isSpaceMode);
        }

        // PASS 3: HEAD CAST SHADOW, 3D SKIN SHADING, HAIR CROWN / EVA HELMET
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(deg);
        paint.setAlpha(255); strokePaint.setAlpha(255);
        if (isSpaceMode) drawSpaceHeadAndHelmet(canvas, r, isPlayer, isFemale, enemyType);
        else drawEarthHeadAndHair(canvas, r, isPlayer, isFemale, enemyType, isMoonlightMode);
        canvas.restore();

        // PASS 4: SINGLE TIED RED SILK RIBBON AT FEMALE MC PONYTAIL BASE
        if (isPlayer && isFemale && hairChain != null && hairChain.initialized) {
            drawPlayerPonytailRibbon(canvas, r, isMoonlightMode, isSpaceMode, starPhase);
        }
    }

    // =========================================================================
    // REALISTIC 2.5D EARTH MODE — TRUE HUMAN PROPORTIONS, SLEEVES & WEAPON GRIP
    // =========================================================================
    private void drawEarthLowerAndTorso(Canvas canvas, float r, boolean isPlayer, boolean isFemale,
                                        int enemyType, int weaponType, float walkPhase,
                                        float recoilOffset, float slashPhase, boolean isNight,
                                        float starPhase, GunDrawer gunDrawer) {
        int clothOutline = isNight ? 0xFF0B1424 : 0xFF23201B;
        int skinOutline  = isNight ? 0xFF4D3020 : 0xFF7D4D32;
        strokePaint.setColor(clothOutline); strokePaint.setStrokeWidth(1.0f * dp);
        paint.setStyle(Paint.Style.FILL); paint.setAlpha(255);

        // Lifelike breathing + subtle stride twist
        float breath = (float) Math.sin(starPhase * 1.55f) * (r * 0.016f);
        float strideSin = (float) Math.sin(walkPhase);
        float strideSway = strideSin * (r * 0.04f);
        float torsoTwistDeg = strideSin * 2.6f;

        float shoulderW = 1.0f, torsoDepth = 1.0f, armThick = 1.0f;
        int skinBase, skinLit, skinShade, shirtCol, shirtShade, shirtLit, vestCol, vestAccent, pantsCol, pantsShade, bootCol;
        int sleeveMode; // ONLY women are sleeveless (SLEEVE_NONE); Male MC is ALWAYS SLEEVE_FULL; Male enemies are SLEEVE_FULL or SLEEVE_HALF

        if (isPlayer) {
            if (!isFemale) {
                // MALE PLAYER: Always Full-Sleeve Tactical Combat Shirt + Plate Carrier + Gloves
                shoulderW = 1.10f; torsoDepth = 1.04f; armThick = 1.15f; sleeveMode = SLEEVE_FULL;
                skinBase = isNight ? 0xFFC5936F : 0xFFE3AE84; skinLit = isNight ? 0xFFE0B896 : 0xFFF7D1AB; skinShade = isNight ? 0xFF835A3E : 0xFFAE764E;
                shirtCol = isNight ? 0xFF2C4235 : 0xFF425D44; shirtShade = isNight ? 0xFF192720 : 0xFF283B2A; shirtLit = isNight ? 0xFF476955 : 0xFF638665;
                vestCol = isNight ? 0xFF1A2531 : 0xFF2A342B; vestAccent = isNight ? 0xFF3E556B : 0xFF566B4F;
                pantsCol = isNight ? 0xFF202B3A : 0xFF3B4654; pantsShade = isNight ? 0xFF111824 : 0xFF222A35; bootCol = 0xFF1E1A17;
            } else {
                // FEMALE PLAYER: Sleeveless Thread-Strapped Crop Top (Connected 360° Front & Back) + Fitted Pants
                shoulderW = 0.88f; torsoDepth = 0.88f; armThick = 1.02f; sleeveMode = SLEEVE_NONE;
                skinBase = isNight ? 0xFFD0A07E : 0xFFF0BE9B; skinLit = isNight ? 0xFFEAC5AA : 0xFFFFDFC7; skinShade = isNight ? 0xFF8E6348 : 0xFFBF8763;
                shirtCol = isNight ? 0xFF1D4ED8 : 0xFF2563EB; shirtShade = isNight ? 0xFF152A6A : 0xFF1A3B9C; shirtLit = isNight ? 0xFF3B82F6 : 0xFF60A5FA;
                vestCol = 0xFF0F172A; vestAccent = 0xFF60A5FA;
                pantsCol = isNight ? 0xFF1E293B : 0xFF323E52; pantsShade = isNight ? 0xFF0F172A : 0xFF1E2636; bootCol = 0xFF171619;
            }
        } else {
            switch (enemyType) {
                case Thrive2ndActivity.ENEMY_KNIFE_RUSHER: // Male Assassin — Half Sleeve
                    shoulderW = 0.96f; torsoDepth = 0.94f; armThick = 1.00f; sleeveMode = SLEEVE_HALF;
                    skinBase = 0xFFD9A782; skinLit = 0xFFEDC2A0; skinShade = 0xFFA47451;
                    shirtCol = 0xFF1F1D24; shirtShade = 0xFF121016; shirtLit = 0xFF363340; vestCol = 0xFF7F1D1D; vestAccent = 0xFFEF4444;
                    pantsCol = 0xFF18181B; pantsShade = 0xFF0B0B0E; bootCol = 0xFF09090B; break;
                case Thrive2ndActivity.ENEMY_EAGLE_SCOUT: // Male Scout — Full Sleeve
                    shoulderW = 0.95f; torsoDepth = 0.95f; armThick = 0.98f; sleeveMode = SLEEVE_FULL;
                    skinBase = 0xFFC9936B; skinLit = 0xFFE2B089; skinShade = 0xFF946442;
                    shirtCol = 0xFF92734D; shirtShade = 0xFF6E5436; shirtLit = 0xFFB39168; vestCol = 0xFF423629; vestAccent = 0xFFD4A373;
                    pantsCol = 0xFF44403C; pantsShade = 0xFF292524; bootCol = 0xFF292524; break;
                case Thrive2ndActivity.ENEMY_SHOTGUNNER: // Male Breacher — Half Sleeve
                    shoulderW = 1.12f; torsoDepth = 1.08f; armThick = 1.16f; sleeveMode = SLEEVE_HALF;
                    skinBase = 0xFFE0AC86; skinLit = 0xFFF2C6A5; skinShade = 0xFFAF7B56;
                    shirtCol = 0xFF52525B; shirtShade = 0xFF3F3F46; shirtLit = 0xFF71717A; vestCol = 0xFF27272A; vestAccent = 0xFFEA580C;
                    pantsCol = 0xFF1E293B; pantsShade = 0xFF0F172A; bootCol = 0xFF111827; break;
                case Thrive2ndActivity.ENEMY_MACHINE_GUNNER: // Male Heavy Gunner — Half Sleeve
                    shoulderW = 1.14f; torsoDepth = 1.08f; armThick = 1.18f; sleeveMode = SLEEVE_HALF;
                    skinBase = 0xFFA9744F; skinLit = 0xFFC5906A; skinShade = 0xFF7B4F32;
                    shirtCol = 0xFF2E4D36; shirtShade = 0xFF1E3524; shirtLit = 0xFF457050; vestCol = 0xFF1F2E23; vestAccent = 0xFFFACC15;
                    pantsCol = 0xFF27362A; pantsShade = 0xFF162018; bootCol = 0xFF141815; break;
                case Thrive2ndActivity.ENEMY_ROCKET_HEAVY: // Male Rocket Heavy — Full Sleeve
                    shoulderW = 1.22f; torsoDepth = 1.18f; armThick = 1.24f; sleeveMode = SLEEVE_FULL;
                    skinBase = 0xFFD5A078; skinLit = 0xFFEAB995; skinShade = 0xFF9E6E4A;
                    shirtCol = 0xFF3F3F46; shirtShade = 0xFF27272A; shirtLit = 0xFF5A5A63; vestCol = 0xFF5C1E1E; vestAccent = 0xFFDC2626;
                    pantsCol = 0xFF27272A; pantsShade = 0xFF141418; bootCol = 0xFF0F0F12; break;
                case Thrive2ndActivity.ENEMY_PYRO: // Male Pyro — Full Sleeve
                    shoulderW = 1.06f; torsoDepth = 1.06f; armThick = 1.06f; sleeveMode = SLEEVE_FULL;
                    skinBase = 0xFFE5B490; skinLit = 0xFFF5CCA8; skinShade = 0xFFB88561;
                    shirtCol = 0xFFC2410C; shirtShade = 0xFF9A3412; shirtLit = 0xFFEA580C; vestCol = 0xFF292524; vestAccent = 0xFFFB923C;
                    pantsCol = 0xFF1C1917; pantsShade = 0xFF0C0A09; bootCol = 0xFF0C0A09; break;
                case Thrive2ndActivity.ENEMY_SNIPER: // Male Sniper — Full Sleeve
                    shoulderW = 0.94f; torsoDepth = 0.94f; armThick = 0.96f; sleeveMode = SLEEVE_FULL;
                    skinBase = 0xFFD8A886; skinLit = 0xFFEDC4A4; skinShade = 0xFFA37453;
                    shirtCol = 0xFF364935; shirtShade = 0xFF253424; shirtLit = 0xFF4C664A; vestCol = 0xFF4A5D3F; vestAccent = 0xFF6B8258;
                    pantsCol = 0xFF2A3628; pantsShade = 0xFF182017; bootCol = 0xFF171E16; break;
                case Thrive2ndActivity.ENEMY_LASER: // Male Laser Trooper — Full Sleeve
                    shoulderW = 1.02f; torsoDepth = 0.98f; armThick = 1.02f; sleeveMode = SLEEVE_FULL;
                    skinBase = 0xFFE6BA97; skinLit = 0xFFF6D2B5; skinShade = 0xFFB68764;
                    shirtCol = 0xFFCBD5E1; shirtShade = 0xFF94A3B8; shirtLit = 0xFFF1F5F9; vestCol = 0xFF0F172A; vestAccent = 0xFF00F5D4;
                    pantsCol = 0xFF1E293B; pantsShade = 0xFF0F172A; bootCol = 0xFF0F172A; break;
                case Thrive2ndActivity.ENEMY_ELECTRIC: // Female Tesla Trooper — Sleeveless
                    shoulderW = 0.88f; torsoDepth = 0.88f; armThick = 1.00f; sleeveMode = SLEEVE_NONE;
                    skinBase = isNight ? 0xFFCFA386 : 0xFFEEC1A2; skinLit = isNight ? 0xFFE4BEAA : 0xFFFBD9C2; skinShade = isNight ? 0xFF946950 : 0xFFC28E6F;
                    shirtCol = 0xFF581C87; shirtShade = 0xFF3B0764; shirtLit = 0xFF7E22CE; vestCol = 0xFF1E1B4B; vestAccent = 0xFF38BDF8;
                    pantsCol = 0xFF1E1B4B; pantsShade = 0xFF0F0D24; bootCol = 0xFF0F0D24; break;
                default: // Male Bomber — Full Sleeve
                    shoulderW = 1.18f; torsoDepth = 1.16f; armThick = 1.16f; sleeveMode = SLEEVE_FULL;
                    skinBase = 0xFFC18A64; skinLit = 0xFFDAA580; skinShade = 0xFF8C5D3D;
                    shirtCol = 0xFF334155; shirtShade = 0xFF1E293B; shirtLit = 0xFF475569; vestCol = 0xFF4C0519; vestAccent = 0xFFFACC15;
                    pantsCol = 0xFF1E293B; pantsShade = 0xFF0F172A; bootCol = 0xFF0F172A; break;
            }
        }

        // 1. Striding Legs & Combat Boots
        float stride = strideSin * (r * 0.36f);
        float hipSpread = isFemale ? (r * 0.38f) : (r * 0.54f * shoulderW);
        drawRealisticBootAndLeg(canvas, stride, -hipSpread, r, isFemale, pantsCol, pantsShade, bootCol, clothOutline);
        drawRealisticBootAndLeg(canvas, -stride, hipSpread, r, isFemale, pantsCol, pantsShade, bootCol, clothOutline);

        canvas.save();
        canvas.rotate(torsoTwistDeg);

        // 2. Class-Specific Back Gear
        if (isPlayer && !isFemale) {
            paint.setAlpha(255);
            path.reset();
            path.moveTo(-r * 0.34f, -r * 0.56f);
            path.cubicTo(-r * 0.92f, -r * 0.58f, -r * 0.98f, -r * 0.30f, -r * 0.96f, 0f);
            path.cubicTo(-r * 0.98f, r * 0.30f, -r * 0.92f, r * 0.58f, -r * 0.34f, r * 0.56f);
            path.close();
            paint.setShader(new LinearGradient(-r * 0.96f, -r * 0.5f, -r * 0.34f, r * 0.5f,
                    isNight ? 0xFF1C2820 : 0xFF31402D, isNight ? 0xFF354A39 : 0xFF5B7152, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(clothOutline); strokePaint.setStrokeWidth(1.05f * dp); canvas.drawPath(path, strokePaint);
            rect.set(-r * 0.86f, -r * 0.34f, -r * 0.62f, r * 0.34f);
            paint.setColor(isNight ? 0xFF152019 : 0xFF283525); canvas.drawRoundRect(rect, 3.5f * dp, 3.5f * dp, paint);
            strokePaint.setColor(isNight ? 0xFF3F5645 : 0xFF6B8161); strokePaint.setStrokeWidth(0.95f * dp);
            canvas.drawLine(-r * 0.78f, -r * 0.25f, -r * 0.78f, r * 0.25f, strokePaint);
            canvas.drawLine(-r * 0.69f, -r * 0.25f, -r * 0.69f, r * 0.25f, strokePaint);
        } else if (!isPlayer && enemyType == Thrive2ndActivity.ENEMY_PYRO) {
            paint.setColor(0xFFDC2626);
            rect.set(-r * 1.04f, -r * 0.60f, -r * 0.36f, -r * 0.08f); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, paint); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, strokePaint);
            rect.set(-r * 1.04f, r * 0.08f, -r * 0.36f, r * 0.60f); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, paint); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, strokePaint);
        } else if (!isPlayer && enemyType == Thrive2ndActivity.ENEMY_ELECTRIC) {
            paint.setColor(0xFF1E1B4B);
            rect.set(-r * 0.78f, -r * 0.40f, -r * 0.26f, r * 0.40f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
            paint.setColor(0xFF38BDF8); canvas.drawCircle(-r * 0.52f, -r * 0.18f, r * 0.11f, paint); canvas.drawCircle(-r * 0.52f, r * 0.18f, r * 0.11f, paint);
        } else if (!isPlayer && (enemyType == Thrive2ndActivity.ENEMY_ROCKET_HEAVY || enemyType == Thrive2ndActivity.ENEMY_BOMBER)) {
            paint.setColor(0xFF3F3F46);
            rect.set(-r * 1.04f, -r * 0.66f, -r * 0.36f, r * 0.66f); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, paint); canvas.drawRoundRect(rect, 4f * dp, 4f * dp, strokePaint);
            paint.setColor(vestAccent); rect.set(-r * 0.90f, -r * 0.50f, -r * 0.62f, r * 0.50f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
        } else if (!isPlayer && enemyType == Thrive2ndActivity.ENEMY_KNIFE_RUSHER) {
            paint.setColor(0xFFDC2626);
            path.reset(); path.moveTo(-r * 0.3f, -r * 0.25f); path.lineTo(-r * 1.22f, -r * 0.50f); path.lineTo(-r * 1.02f, -r * 0.08f); path.close();
            canvas.drawPath(path, paint);
        }

        // 3. Base Lower Torso (Hips, Waist, Bare Upper Back / Male Tactical Shirt & Plate Carrier)
        int gloveCol = 0xFF18191D;
        float armHalfW = r * (isFemale ? 0.182f : 0.158f) * armThick;
        float shX = isFemale ? (-r * 0.05f) : (-r * 0.02f);
        float shY = isFemale ? (r * 0.52f) : (r * 0.78f * shoulderW);
        boolean maleWatch = (isPlayer && !isFemale);
        boolean isPistol = (weaponType == Thrive2ndActivity.WEAPON_EAGLE || weaponType == ThriveRealWeaponPack.WEAPON_REVOLVER);
        boolean isShoulderLauncher = (weaponType == Thrive2ndActivity.WEAPON_ROCKET
                || weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN
                || weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH);

        if (isFemale) {
            // Contoured fitted pants & hips
            paint.setAlpha(255);
            path.reset();
            path.moveTo(-r * 0.44f, -r * 0.26f);
            path.cubicTo(-r * 0.46f, -r * 0.55f, -r * 0.18f, -r * 0.55f, -r * 0.08f, -r * 0.39f);
            path.lineTo(-r * 0.08f, r * 0.39f);
            path.cubicTo(-r * 0.18f, r * 0.55f, -r * 0.46f, r * 0.55f, -r * 0.44f, r * 0.26f);
            path.quadTo(-r * 0.50f, 0f, -r * 0.44f, -r * 0.26f);
            path.close();
            paint.setShader(new LinearGradient(-r * 0.48f, -r * 0.46f, -r * 0.08f, r * 0.46f, pantsShade, pantsCol, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(clothOutline); strokePaint.setStrokeWidth(0.95f * dp); canvas.drawPath(path, strokePaint);

            // Waistband + metallic clasp
            paint.setColor(0xFF141821); rect.set(-r * 0.19f, -r * 0.40f, -r * 0.11f, r * 0.40f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
            paint.setColor(0xFF94A3B8); rect.set(-r * 0.18f, -r * 0.07f, -r * 0.12f, r * 0.07f); canvas.drawRect(rect, paint);

            // Bare hourglass upper back, collarbones & shoulder yoke (seamlessly meets both bare arms)
            path.reset();
            path.moveTo(-r * 0.22f, -r * 0.42f);
            path.cubicTo(-r * 0.24f, -r * 0.68f, r * 0.14f, -r * 0.72f, r * 0.32f, -r * 0.54f);
            path.quadTo(r * 0.44f + breath, 0f, r * 0.32f, r * 0.54f);
            path.cubicTo(r * 0.14f, r * 0.72f, -r * 0.24f, r * 0.68f, -r * 0.22f, r * 0.42f);
            path.quadTo(-r * 0.28f, 0f, -r * 0.22f, -r * 0.42f);
            path.close();
            paint.setAlpha(255);
            paint.setShader(new LinearGradient(-r * 0.24f, -r * 0.68f, r * 0.36f, r * 0.68f,
                    new int[]{skinShade, skinLit, skinBase, skinShade}, new float[]{0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(skinOutline); strokePaint.setStrokeWidth(0.85f * dp); canvas.drawPath(path, strokePaint);
        } else {
            // REALISTIC MALE FIGHTER TORSO: Broad athletic V-taper lats, trapezius yoke, sculpted chest & tactical plate rig
            paint.setAlpha(255);
            float tw = r * 0.45f * torsoDepth + breath, th = r * 0.92f * shoulderW;

            // 3A. Broad V-taper combat shirt body (wide upper shoulders/lats tapering athletically toward waist)
            path.reset();
            path.moveTo(-tw * 0.96f, -th * 0.58f);
            path.cubicTo(-tw * 0.55f, -th * 0.98f, tw * 0.34f, -th * 1.04f, tw * 0.76f, -th * 0.72f);
            path.quadTo(tw * 1.10f, -th * 0.24f, tw * 1.02f, 0f);
            path.quadTo(tw * 1.10f, th * 0.24f, tw * 0.76f, th * 0.72f);
            path.cubicTo(tw * 0.34f, th * 1.04f, -tw * 0.55f, th * 0.98f, -tw * 0.96f, th * 0.58f);
            path.quadTo(-tw * 1.08f, 0f, -tw * 0.96f, -th * 0.58f);
            path.close();
            paint.setShader(new LinearGradient(-tw, -th, tw, th,
                    new int[]{shirtShade, shirtLit, shirtCol, shirtShade}, new float[]{0f, 0.32f, 0.66f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(clothOutline); strokePaint.setStrokeWidth(1.05f * dp); canvas.drawPath(path, strokePaint);

            // Subtle muscular chest/trapezius fabric tension folds + zipped tactical collar yoke
            paint.setColor(shirtShade);
            canvas.drawOval(-tw * 0.42f, -th * 0.46f, tw * 0.48f, th * 0.46f, paint);
            strokePaint.setColor(shirtLit); strokePaint.setAlpha(120); strokePaint.setStrokeWidth(0.9f * dp);
            canvas.drawLine(-tw * 0.16f, -th * 0.82f, tw * 0.34f, -th * 0.78f, strokePaint);
            canvas.drawLine(-tw * 0.16f, th * 0.82f, tw * 0.34f, th * 0.78f, strokePaint);
            strokePaint.setAlpha(255);

            // 3B. Sculpted Ballistic Fighter Plate Carrier (angled ceramic chest plates + shoulder harness + cummerbund)
            float vw = tw * 0.88f, vh = th * 0.62f;
            path.reset();
            path.moveTo(-vw * 0.84f, -vh * 0.70f);
            path.lineTo(vw * 0.28f, -vh * 0.94f);
            path.lineTo(vw * 0.96f, -vh * 0.56f);
            path.lineTo(vw * 1.04f, -vh * 0.16f);
            path.lineTo(vw * 0.96f, 0f);
            path.lineTo(vw * 1.04f, vh * 0.16f);
            path.lineTo(vw * 0.96f, vh * 0.56f);
            path.lineTo(vw * 0.28f, vh * 0.94f);
            path.lineTo(-vw * 0.84f, vh * 0.70f);
            path.close();
            paint.setAlpha(255);
            paint.setShader(new LinearGradient(-vw, -vh, vw, vh,
                    new int[]{vestCol, vestAccent, vestCol}, new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(clothOutline); strokePaint.setStrokeWidth(1.0f * dp); canvas.drawPath(path, strokePaint);

            // Beveled left/right pectoral armor plate highlights (gives real 3D fighter chest relief)
            paint.setColor(Color.argb(38, 255, 255, 255));
            rect.set(vw * 0.12f, -vh * 0.64f, vw * 0.84f, -vh * 0.10f); canvas.drawRoundRect(rect, 2.5f * dp, 2.5f * dp, paint);
            rect.set(vw * 0.12f, vh * 0.10f, vw * 0.84f, vh * 0.64f); canvas.drawRoundRect(rect, 2.5f * dp, 2.5f * dp, paint);
            paint.setAlpha(255);

            // Padded shoulder harness straps with brushed steel quick-release buckles
            paint.setColor(vestAccent);
            rect.set(-vw * 0.56f, -vh * 0.84f, vw * 0.44f, -vh * 0.54f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
            rect.set(-vw * 0.56f, vh * 0.54f, vw * 0.44f, vh * 0.84f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
            paint.setColor(0xFF94A3B8);
            rect.set(vw * 0.14f, -vh * 0.80f, vw * 0.28f, -vh * 0.58f); canvas.drawRect(rect, paint);
            rect.set(vw * 0.14f, vh * 0.58f, vw * 0.28f, vh * 0.80f); canvas.drawRect(rect, paint);

            if (!isPlayer && (enemyType == Thrive2ndActivity.ENEMY_SHOTGUNNER || enemyType == Thrive2ndActivity.ENEMY_MACHINE_GUNNER)) {
                strokePaint.setColor(vestAccent); strokePaint.setStrokeWidth(2.6f * dp);
                canvas.drawLine(-vw * 0.52f, -vh * 0.70f, vw * 0.68f, vh * 0.64f, strokePaint);
            } else {
                paint.setColor(Color.argb(85, 0, 0, 0));
                rect.set(vw * 0.36f, -vh * 0.36f, vw * 0.84f, vh * 0.36f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
                paint.setAlpha(255);
                strokePaint.setColor(Color.argb(62, 255, 255, 255)); strokePaint.setStrokeWidth(0.9f * dp);
                canvas.drawLine(vw * 0.56f, -vh * 0.28f, vw * 0.56f, vh * 0.28f, strokePaint);
                canvas.drawLine(vw * 0.72f, -vh * 0.28f, vw * 0.72f, vh * 0.28f, strokePaint);
                strokePaint.setAlpha(255);
            }
        }

        // 4. Realistic Human Arms, Natural Gripping Hands (UNDER Weapon!), Torso Top & Weapon
        if (weaponType == Thrive2ndActivity.WEAPON_KNIFE || weaponType == ThriveRealWeaponPack.WEAPON_KATANA) {
            boolean isKatana = (weaponType == ThriveRealWeaponPack.WEAPON_KATANA);
            float swingDeg = (float) Math.sin(slashPhase * Math.PI) * (isKatana ? -95f : -65f) + (isKatana ? 22f : 0f);
            drawOrganicHumanArm(canvas, shX, -shY, r * 0.34f - strideSway, -shY * 1.30f, r * 0.78f - strideSway * 1.4f, -shY * 0.74f,
                    armHalfW, skinBase, skinShade, skinLit, shirtCol, shirtShade, shirtLit, gloveCol, sleeveMode, isFemale, skinOutline, clothOutline, maleWatch, true);
            canvas.save();
            canvas.translate(r * 0.06f, shY * 0.90f);
            canvas.rotate(swingDeg);
            drawOrganicHumanArm(canvas, -r * 0.12f, 0f, r * 0.34f, r * 0.22f, r * 0.78f, r * 0.02f,
                    armHalfW, skinBase, skinShade, skinLit, shirtCol, shirtShade, shirtLit, gloveCol, sleeveMode, isFemale, skinOutline, clothOutline, false, true);
            paint.setAlpha(255); paint.setColor(0xFFFACC15); strokePaint.setColor(clothOutline); strokePaint.setStrokeWidth(1.05f * dp);
            rect.set(r * 0.86f, -r * (isKatana ? 0.34f : 0.26f), r * 0.99f, r * (isKatana ? 0.34f : 0.26f));
            canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
            path.reset();
            if (isKatana) {
                path.moveTo(r * 0.99f, -r * 0.13f); path.quadTo(r * 2.15f, -r * 0.26f, r * 3.15f, -r * 0.45f);
                path.lineTo(r * 2.95f, -r * 0.08f); path.quadTo(r * 2.00f, r * 0.08f, r * 0.99f, r * 0.12f);
            } else {
                path.moveTo(r * 0.99f, -r * 0.17f); path.lineTo(r * 2.05f, -r * 0.04f); path.lineTo(r * 1.72f, r * 0.21f); path.lineTo(r * 0.99f, r * 0.17f);
            }
            path.close();
            paint.setColor(0xFFF8FAFC); canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
            canvas.restore();
        } else if (ThriveLegendWeaponPack.isLegendMeleeWeapon(weaponType)) {
            float swingDeg = (weaponType == ThriveLegendWeaponPack.WEAPON_URUMI)
                    ? (slashPhase > 0.03f ? (ThriveLegendWeaponPack.urumiSwingDir * (72f - (1.0f - slashPhase) * 158f)) : ((float) Math.sin(starPhase * 2.4f) * 12f))
                    : ((float) Math.sin(slashPhase * Math.PI) * (weaponType == ThriveLegendWeaponPack.WEAPON_HAMMER ? -75f : -100f) + 26f);
            drawOrganicHumanArm(canvas, shX, -shY, r * 0.34f - strideSway, -shY * 1.30f, r * 0.78f - strideSway * 1.4f, -shY * 0.74f,
                    armHalfW, skinBase, skinShade, skinLit, shirtCol, shirtShade, shirtLit, gloveCol, sleeveMode, isFemale, skinOutline, clothOutline, maleWatch, true);
            canvas.save();
            canvas.translate(r * 0.06f, shY * 0.90f);
            canvas.rotate(swingDeg);
            drawOrganicHumanArm(canvas, -r * 0.12f, 0f, r * 0.34f, r * 0.22f, r * 0.78f, r * 0.02f,
                    armHalfW, skinBase, skinShade, skinLit, shirtCol, shirtShade, shirtLit, gloveCol, sleeveMode, isFemale, skinOutline, clothOutline, false, true);
            ThriveLegendWeaponPack.drawTopDownMelee(canvas, r, dp, weaponType, slashPhase, starPhase, paint, strokePaint, path, rect);
            canvas.restore();
        } else if (weaponType == ThriveWeaponPack.WEAPON_DUAL_SMG) {
            float gunX = r * 0.66f - recoilOffset;
            for (int side = -1; side <= 1; side += 2) {
                float armY = r * 0.54f * side;
                drawOrganicHumanArm(canvas, shX, shY * side, r * 0.38f, (shY + r * 0.16f) * side, gunX + r * 0.22f, armY + side * r * 0.04f,
                        armHalfW, skinBase, skinShade, skinLit, shirtCol, shirtShade, shirtLit, gloveCol, sleeveMode, isFemale, skinOutline, clothOutline, maleWatch && side == -1, false);
                drawAlignedHand(canvas, gunX + r * 0.22f, armY + side * r * 0.04f, 0f, armHalfW, skinBase, skinLit, gloveCol, sleeveMode == SLEEVE_NONE, isFemale, isFemale ? skinOutline : clothOutline, side < 0);
            }
            if (isFemale) drawFemaleTopOutfit(canvas, r, breath, skinBase, skinLit, skinShade, skinOutline, shirtCol, shirtShade, shirtLit, clothOutline);
            for (int side = -1; side <= 1; side += 2) {
                if (gunDrawer != null) gunDrawer.drawGun(canvas, gunX, r * 0.54f * side, r, isPlayer, weaponType);
            }
            canvas.restore();
            return;
        } else if (isPistol) {
            // REALISTIC TWO-HANDED PISTOL STANCE: Both hands cradle underneath the grip; gun sits cleanly ON TOP!
            float gunX = r * 0.78f - recoilOffset, gunY = r * 0.14f;
            float rHandX = gunX + r * 0.20f, rHandY = gunY + r * 0.07f;
            float lHandX = gunX + r * 0.28f, lHandY = gunY - r * 0.07f;
            float lElbX = r * 0.44f, lElbY = -shY * 0.94f;
            float rElbX = r * 0.42f, rElbY = shY * 0.94f;

            drawOrganicHumanArm(canvas, shX, -shY, lElbX, lElbY, lHandX, lHandY,
                    armHalfW, skinBase, skinShade, skinLit, shirtCol, shirtShade, shirtLit, gloveCol, sleeveMode, isFemale, skinOutline, clothOutline, maleWatch, false);
            drawOrganicHumanArm(canvas, shX, shY, rElbX, rElbY, rHandX, rHandY,
                    armHalfW, skinBase, skinShade, skinLit, shirtCol, shirtShade, shirtLit, gloveCol, sleeveMode, isFemale, skinOutline, clothOutline, false, false);

            if (isFemale) drawFemaleTopOutfit(canvas, r, breath, skinBase, skinLit, skinShade, skinOutline, shirtCol, shirtShade, shirtLit, clothOutline);

            // Draw BOTH hands BEFORE the gun so the pistol rests solidly in their palms (no palm on top of slide!)
            float lAng = (float) Math.toDegrees(Math.atan2(lHandY - lElbY, lHandX - lElbX));
            float rAng = (float) Math.toDegrees(Math.atan2(rHandY - rElbY, rHandX - rElbX));
            int hOut = isFemale ? skinOutline : clothOutline;
            drawAlignedHand(canvas, lHandX, lHandY, lAng, armHalfW, skinBase, skinLit, gloveCol, sleeveMode == SLEEVE_NONE, isFemale, hOut, true);
            drawAlignedHand(canvas, rHandX, rHandY, rAng, armHalfW, skinBase, skinLit, gloveCol, sleeveMode == SLEEVE_NONE, isFemale, hOut, false);

            if (gunDrawer != null) gunDrawer.drawGun(canvas, gunX, gunY, r, isPlayer, weaponType);
            // Tiny side thumb-wrap accents hugging the grip edges (proves physical hold without covering slide!)
            drawThumbGripAccent(canvas, rHandX + r * 0.02f, gunY + r * 0.14f, armHalfW, isFemale ? skinBase : gloveCol, hOut);
            drawThumbGripAccent(canvas, lHandX + r * 0.04f, gunY - r * 0.14f, armHalfW, isFemale ? skinBase : gloveCol, hOut);
            canvas.restore();
            return;
        } else {
            // REALISTIC SHOULDERED RIFLE / SHOTGUN / LAUNCHER STANCE: Hands cradle underneath receiver & forend!
            float gunX = (isShoulderLauncher ? (r * 0.16f) : (r * 0.48f)) - recoilOffset;
            float gunY = isShoulderLauncher ? (r * 0.52f) : (r * 0.30f);

            float rHandX = isShoulderLauncher ? (gunX + r * 0.56f) : (gunX + r * 0.28f);
            float rHandY = isShoulderLauncher ? (gunY + r * 0.08f) : (gunY + r * 0.08f);
            float lHandX = isShoulderLauncher ? (gunX + r * 1.12f) : (gunX + r * 0.90f);
            float lHandY = isShoulderLauncher ? (gunY - r * 0.07f) : (gunY - r * 0.07f);
            float lElbX = r * 0.50f, lElbY = -shY * 0.92f;
            float rElbX = r * 0.32f, rElbY = shY * 1.10f;

            drawOrganicHumanArm(canvas, shX, -shY, lElbX, lElbY, lHandX, lHandY,
                    armHalfW, skinBase, skinShade, skinLit, shirtCol, shirtShade, shirtLit, gloveCol, sleeveMode, isFemale, skinOutline, clothOutline, maleWatch, false);
            drawOrganicHumanArm(canvas, shX, shY, rElbX, rElbY, rHandX, rHandY,
                    armHalfW, skinBase, skinShade, skinLit, shirtCol, shirtShade, shirtLit, gloveCol, sleeveMode, isFemale, skinOutline, clothOutline, false, false);

            if (isFemale) drawFemaleTopOutfit(canvas, r, breath, skinBase, skinLit, skinShade, skinOutline, shirtCol, shirtShade, shirtLit, clothOutline);

            // Draw BOTH hands cleanly UNDERNEATH the weapon receiver & barrel handguard!
            float lAng = (float) Math.toDegrees(Math.atan2(lHandY - lElbY, lHandX - lElbX));
            float rAng = (float) Math.toDegrees(Math.atan2(rHandY - rElbY, rHandX - rElbX));
            int hOut = isFemale ? skinOutline : clothOutline;
            drawAlignedHand(canvas, lHandX, lHandY, lAng, armHalfW, skinBase, skinLit, gloveCol, sleeveMode == SLEEVE_NONE, isFemale, hOut, true);
            drawAlignedHand(canvas, rHandX, rHandY, rAng, armHalfW, skinBase, skinLit, gloveCol, sleeveMode == SLEEVE_NONE, isFemale, hOut, false);

            if (gunDrawer != null) gunDrawer.drawGun(canvas, gunX, gunY, r, isPlayer, weaponType);
            // Subtle side finger-tips hugging the outer side of the handguard & grip
            drawThumbGripAccent(canvas, lHandX + r * 0.04f, gunY - r * 0.16f, armHalfW, isFemale ? skinBase : gloveCol, hOut);
            drawThumbGripAccent(canvas, rHandX + r * 0.02f, gunY + r * 0.16f, armHalfW, isFemale ? skinBase : gloveCol, hOut);
            canvas.restore();
            return;
        }

        if (isFemale) drawFemaleTopOutfit(canvas, r, breath, skinBase, skinLit, skinShade, skinOutline, shirtCol, shirtShade, shirtLit, clothOutline);
        canvas.restore();
    }

    /**
     * Female 360-degree continuous sleeveless thread-strapped crop top:
     * - Smoothly wraps across the upper back, sides, and sculpted sweetheart front (zero disconnected back!).
     * - Soft 3D volumetric skin shading for natural cleavage (ZERO ugly 3-line pitchfork strokes!).
     * - Thin spaghetti/thread straps seamlessly anchored from front neckline peaks into the back panel!
     */
    private void drawFemaleTopOutfit(Canvas canvas, float r, float breath,
                                     int skinBase, int skinLit, int skinShade, int skinOutline,
                                     int shirtCol, int shirtShade, int shirtLit, int clothOutline) {
        paint.setAlpha(255); strokePaint.setAlpha(255);

        // 1. Seamless smooth skin blend over shoulder sockets (connects bare shoulders & bare arms into ONE real body)
        for (int side = -1; side <= 1; side += 2) {
            float sy = side * r * 0.52f;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(0f, sy, r * 0.28f,
                    new int[]{skinLit, skinBase, skinShade}, new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawOval(-r * 0.22f, sy - r * 0.22f, r * 0.24f, sy + r * 0.22f, paint);
        }
        paint.setShader(null); paint.setAlpha(255);

        // 2. Sculpted Fuller Bust with Pure 3D Volumetric Skin Shading (ZERO dark cartoon cleavage lines!)
        float bFwd = r * 0.78f + breath;
        paint.setShader(new RadialGradient(r * 0.48f, -r * 0.23f, r * 0.35f,
                new int[]{skinLit, skinBase, skinShade}, new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawOval(r * 0.14f, -r * 0.52f, bFwd, -r * 0.01f, paint);

        paint.setShader(new RadialGradient(r * 0.48f, r * 0.23f, r * 0.35f,
                new int[]{skinLit, skinBase, skinShade}, new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawOval(r * 0.14f, r * 0.01f, bFwd, r * 0.52f, paint);
        paint.setShader(null);

        // Soft volumetric cleavage shadow gradient (organic depth without harsh 3-line strokes)
        paint.setShader(new RadialGradient(r * 0.54f, 0f, r * 0.16f,
                new int[]{Color.argb(145, Color.red(skinShade), Color.green(skinShade), Color.blue(skinShade)), Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawOval(r * 0.36f, -r * 0.12f, bFwd - r * 0.05f, r * 0.12f, paint);
        paint.setShader(null); paint.setAlpha(255);

        // Single ultra-delicate natural midline crease where the two curves touch
        strokePaint.setColor(skinShade); strokePaint.setAlpha(155); strokePaint.setStrokeWidth(0.85f * dp);
        canvas.drawLine(r * 0.42f, 0f, bFwd - r * 0.11f, 0f, strokePaint);
        strokePaint.setAlpha(255);

        // 3. Connected 360-Degree Sleeveless Crop Top (Upper Back Panel + Sides + Sweetheart Front!)
        float topFwd = bFwd + r * 0.04f;
        float neckDipX = bFwd - r * 0.13f;

        // 3A. Back panel wrapping cleanly across upper back & shoulder blades
        path.reset();
        path.moveTo(-r * 0.26f, -r * 0.42f);
        path.quadTo(-r * 0.30f, 0f, -r * 0.26f, r * 0.42f);
        path.lineTo(-r * 0.04f, r * 0.46f);
        path.quadTo(-r * 0.08f, 0f, -r * 0.04f, -r * 0.46f);
        path.close();
        paint.setShader(new LinearGradient(-r * 0.30f, -r * 0.44f, -r * 0.04f, r * 0.44f, shirtShade, shirtCol, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setColor(clothOutline); strokePaint.setStrokeWidth(0.95f * dp); canvas.drawPath(path, strokePaint);

        // 3B. Continuous Side-Wrap + Sweetheart Front Bodice seamlessly joined to the back panel
        path.reset();
        path.moveTo(-r * 0.22f, -r * 0.43f);
        path.cubicTo(r * 0.14f, -r * 0.58f, topFwd, -r * 0.56f, topFwd, -r * 0.24f);
        path.quadTo(topFwd, -r * 0.05f, topFwd - r * 0.10f, 0f);
        path.quadTo(topFwd, r * 0.05f, topFwd, r * 0.24f);
        path.cubicTo(topFwd, r * 0.56f, r * 0.14f, r * 0.58f, -r * 0.22f, r * 0.43f);
        // Inner sweetheart cutout exposing bare back-neck, collarbones & natural cleavage
        path.cubicTo(r * 0.16f, r * 0.46f, r * 0.60f, r * 0.43f, r * 0.68f, r * 0.21f);
        path.quadTo(r * 0.71f, r * 0.08f, neckDipX, 0f);
        path.quadTo(r * 0.71f, -r * 0.08f, r * 0.68f, -r * 0.21f);
        path.cubicTo(r * 0.60f, -r * 0.43f, r * 0.16f, -r * 0.46f, -r * 0.22f, -r * 0.43f);
        path.close();

        paint.setAlpha(255);
        paint.setShader(new LinearGradient(-r * 0.22f, -r * 0.56f, topFwd, r * 0.56f,
                new int[]{shirtShade, shirtLit, shirtCol, shirtShade}, new float[]{0f, 0.34f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);

        // Crisp fabric rim along the sweetheart neckline
        strokePaint.setColor(shirtLit); strokePaint.setStrokeWidth(0.9f * dp);
        hlPath.reset();
        hlPath.moveTo(r * 0.20f, -r * 0.44f);
        hlPath.quadTo(r * 0.60f, -r * 0.41f, r * 0.67f, -r * 0.18f);
        hlPath.quadTo(r * 0.70f, -r * 0.06f, neckDipX, 0f);
        hlPath.quadTo(r * 0.70f, r * 0.06f, r * 0.67f, r * 0.18f);
        hlPath.quadTo(r * 0.60f, r * 0.41f, r * 0.20f, r * 0.44f);
        canvas.drawPath(hlPath, strokePaint);
        strokePaint.setColor(clothOutline); strokePaint.setStrokeWidth(1.0f * dp); canvas.drawPath(path, strokePaint);

        // 4. Thin Thread / Spaghetti Straps anchored cleanly FROM the back panel OVER bare shoulders TO the front cups!
        for (int side = -1; side <= 1; side += 2) {
            hlPath.reset();
            hlPath.moveTo(-r * 0.22f, side * r * 0.36f); // Anchored solidly into back panel
            hlPath.quadTo(r * 0.14f, side * r * 0.50f, r * 0.54f, side * r * 0.41f); // Anchored cleanly into front cup
            strokePaint.setColor(Color.argb(115, Color.red(clothOutline), Color.green(clothOutline), Color.blue(clothOutline)));
            strokePaint.setStrokeWidth(1.8f * dp); canvas.drawPath(hlPath, strokePaint);
            strokePaint.setColor(shirtCol); strokePaint.setStrokeWidth(1.15f * dp); canvas.drawPath(hlPath, strokePaint);
            strokePaint.setColor(shirtLit); strokePaint.setStrokeWidth(0.45f * dp); canvas.drawPath(hlPath, strokePaint);
        }
    }

    private void drawRealisticBootAndLeg(Canvas canvas, float strideX, float legY, float r, boolean isFemale,
                                         int pantsCol, int pantsShade, int bootCol, int outline) {
        paint.setAlpha(255);
        float wHalf = r * (isFemale ? 0.145f : 0.175f);
        paint.setShader(new LinearGradient(strideX - r * 0.24f, legY - wHalf, strideX + r * 0.26f, legY + wHalf, pantsShade, pantsCol, Shader.TileMode.CLAMP));
        rect.set(strideX - r * 0.24f, legY - wHalf, strideX + r * 0.26f, legY + wHalf);
        canvas.drawRoundRect(rect, wHalf * 0.8f, wHalf * 0.8f, paint); paint.setShader(null);

        float bx0 = strideX + r * 0.06f, bx1 = strideX + r * (isFemale ? 0.39f : 0.44f), bh = wHalf * 0.90f;
        paint.setColor(bootCol); rect.set(bx0, legY - bh, bx1, legY + bh); canvas.drawRoundRect(rect, bh * 0.92f, bh * 0.92f, paint);
        paint.setColor(Color.argb(46, 255, 255, 255)); canvas.drawOval(bx1 - r * 0.15f, legY - bh * 0.55f, bx1 - r * 0.03f, legY + bh * 0.25f, paint);
        paint.setAlpha(255); strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.0f * dp); canvas.drawRoundRect(rect, bh * 0.92f, bh * 0.92f, strokePaint);
    }

    /**
     * Smooth 13-sample organic human arm renderer supporting:
     * - SLEEVE_NONE (females): full smooth bare arm + semicircular rounded deltoid cap
     * - SLEEVE_HALF (male half-sleeve enemies): real contoured cloth sleeve covering shoulder-to-bicep + folded cuff + bare forearm
     * - SLEEVE_FULL (male MC & full-sleeve enemies): tailored full-length tactical sleeve shoulder-to-wrist + cuff band
     */
    private void drawOrganicHumanArm(Canvas canvas, float sx, float sy, float ex, float ey, float wx, float wy,
                                     float halfW, int skinBase, int skinShade, int skinLit,
                                     int shirtCol, int shirtShade, int shirtLit, int gloveCol,
                                     int sleeveMode, boolean isFemale, int skinOut, int clothOut,
                                     boolean addWatch, boolean drawHandNow) {
        float[] profile = isFemale ? ARM_PROFILE_FEMALE : ARM_PROFILE_MALE;
        int elbowMid = ARM_SAMPLES / 2;
        for (int i = 0; i < ARM_SAMPLES; i++) {
            float t = i / (float) (ARM_SAMPLES - 1), mt = 1f - t;
            float bx = mt * mt * sx + 2f * mt * t * ex + t * t * wx;
            float by = mt * mt * sy + 2f * mt * t * ey + t * t * wy;

            if (!isFemale) {
                // Realistic male fighter arm: blend 58% structured two-bone hinge + 42% Bezier so the elbow bends athletically instead of curving like a balloon!
                float px, py;
                if (t <= 0.5f) {
                    float u = t * 2f;
                    px = sx + (ex - sx) * u; py = sy + (ey - sy) * u;
                } else {
                    float u = (t - 0.5f) * 2f;
                    px = ex + (wx - ex) * u; py = ey + (wy - ey) * u;
                }
                armX[i] = bx * 0.42f + px * 0.58f;
                armY[i] = by * 0.42f + py * 0.58f;
            } else {
                armX[i] = bx;
                armY[i] = by;
            }
        }
        // Compute crisp smoothed tangents & anatomical cross-section normals from actual sampled spine
        for (int i = 0; i < ARM_SAMPLES; i++) {
            int iPrev = Math.max(0, i - 1), iNext = Math.min(ARM_SAMPLES - 1, i + 1);
            float tx = armX[iNext] - armX[iPrev], ty = armY[iNext] - armY[iPrev];
            float len = Math.max(0.001f, (float) Math.hypot(tx, ty));
            armUX[i] = tx / len; armUY[i] = ty / len; armNX[i] = -armUY[i]; armNY[i] = armUX[i];
            armW[i] = halfW * profile[i] * (sleeveMode == SLEEVE_FULL ? 1.03f : 1.0f);
        }

        float cross = armUX[0] * armUY[ARM_SAMPLES - 1] - armUY[0] * armUX[ARM_SAMPLES - 1];
        float outerSign = (cross >= 0f) ? -1f : 1f;
        int last = ARM_SAMPLES - 1, mid = elbowMid;

        // 1. Build continuous limb contour (female untouched; male uses sculpted shoulder/bicep/elbow/forearm taper)
        buildLimbSegmentPath(path, 0, last, 1.0f, true, true);

        boolean fullCloth = (sleeveMode == SLEEVE_FULL);
        int baseCol = fullCloth ? shirtCol : skinBase;
        int shadeCol = fullCloth ? shirtShade : skinShade;
        int litCol = fullCloth ? shirtLit : skinLit;
        int limbOut = fullCloth ? clothOut : skinOut;

        float gx0 = armX[mid] - (armNX[mid] * outerSign) * armW[mid] * 1.1f;
        float gy0 = armY[mid] - (armNY[mid] * outerSign) * armW[mid] * 1.1f;
        float gx1 = armX[mid] + (armNX[mid] * outerSign) * armW[mid] * 1.1f;
        float gy1 = armY[mid] + (armNY[mid] * outerSign) * armW[mid] * 1.1f;

        paint.setStyle(Paint.Style.FILL); paint.setAlpha(255);
        paint.setShader(new LinearGradient(gx0, gy0, gx1, gy1,
                new int[]{shadeCol, baseCol, litCol, shadeCol}, new float[]{0f, 0.30f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);

        if (!isFemale) {
            // Sculpted fighter muscle highlights: upper-arm deltoid/bicep ridge + forearm brachioradialis crest
            int bIdx = 2, fIdx = 8;
            paint.setShader(new RadialGradient(armX[bIdx] + (armNX[bIdx] * outerSign) * armW[bIdx] * 0.25f,
                    armY[bIdx] + (armNY[bIdx] * outerSign) * armW[bIdx] * 0.25f, armW[bIdx] * 1.15f,
                    new int[]{Color.argb(fullCloth ? 58 : 135, Color.red(litCol), Color.green(litCol), Color.blue(litCol)), Color.TRANSPARENT},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(armX[bIdx], armY[bIdx], armW[bIdx] * 1.05f, paint);

            paint.setShader(new RadialGradient(armX[fIdx] + (armNX[fIdx] * outerSign) * armW[fIdx] * 0.28f,
                    armY[fIdx] + (armNY[fIdx] * outerSign) * armW[fIdx] * 0.28f, armW[fIdx] * 1.15f,
                    new int[]{Color.argb(fullCloth ? 52 : 145, Color.red(litCol), Color.green(litCol), Color.blue(litCol)), Color.TRANSPARENT},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(armX[fIdx], armY[fIdx], armW[fIdx] * 1.0f, paint);
            paint.setShader(null); paint.setAlpha(255);

            // Bare forearm muscle-tendon groove for half-sleeve fighters
            if (sleeveMode == SLEEVE_HALF) {
                strokePaint.setColor(skinShade); strokePaint.setAlpha(135); strokePaint.setStrokeWidth(0.85f * dp);
                canvas.drawLine(armX[7] - (armNX[7] * outerSign) * (armW[7] * 0.16f), armY[7] - (armNY[7] * outerSign) * (armW[7] * 0.16f),
                        armX[11] - (armNX[11] * outerSign) * (armW[11] * 0.12f), armY[11] - (armNY[11] * outerSign) * (armW[11] * 0.12f), strokePaint);
                strokePaint.setAlpha(255);
            }
        } else {
            // Female smooth specular highlight (untouched)
            hlPath.reset();
            for (int i = 1; i <= ARM_SAMPLES - 2; i++) {
                float hx = armX[i] + (armNX[i] * outerSign) * (armW[i] * 0.34f);
                float hy = armY[i] + (armNY[i] * outerSign) * (armW[i] * 0.34f);
                if (i == 1) hlPath.moveTo(hx, hy); else hlPath.lineTo(hx, hy);
            }
            strokePaint.setColor(litCol); strokePaint.setAlpha(125); strokePaint.setStrokeWidth(Math.max(0.95f * dp, halfW * 0.30f));
            canvas.drawPath(hlPath, strokePaint);
        }

        // Crisp inner-elbow anatomical crease (plus twin fabric tension folds on male sleeves)
        float inX = armX[mid] - (armNX[mid] * outerSign) * (armW[mid] * 0.88f);
        float inY = armY[mid] - (armNY[mid] * outerSign) * (armW[mid] * 0.88f);
        strokePaint.setColor(shadeCol); strokePaint.setAlpha(165); strokePaint.setStrokeWidth((isFemale ? 0.9f : 1.15f) * dp);
        canvas.drawLine(inX, inY, inX + (armNX[mid] * outerSign) * (armW[mid] * 0.56f), inY + (armNY[mid] * outerSign) * (armW[mid] * 0.56f), strokePaint);
        if (!isFemale && fullCloth) {
            strokePaint.setAlpha(115); strokePaint.setStrokeWidth(0.85f * dp);
            canvas.drawLine(armX[mid - 1] - (armNX[mid - 1] * outerSign) * (armW[mid - 1] * 0.72f), armY[mid - 1] - (armNY[mid - 1] * outerSign) * (armW[mid - 1] * 0.72f),
                    armX[mid - 1] + (armNX[mid - 1] * outerSign) * (armW[mid - 1] * 0.25f), armY[mid - 1] + (armNY[mid - 1] * outerSign) * (armW[mid - 1] * 0.25f), strokePaint);
            canvas.drawLine(armX[mid + 1] - (armNX[mid + 1] * outerSign) * (armW[mid + 1] * 0.72f), armY[mid + 1] - (armNY[mid + 1] * outerSign) * (armW[mid + 1] * 0.72f),
                    armX[mid + 1] + (armNX[mid + 1] * outerSign) * (armW[mid + 1] * 0.25f), armY[mid + 1] + (armNY[mid + 1] * outerSign) * (armW[mid + 1] * 0.25f), strokePaint);
        }
        strokePaint.setAlpha(255);

        strokePaint.setColor(limbOut); strokePaint.setStrokeWidth(0.95f * dp); canvas.drawPath(path, strokePaint);

        // 2. Sculpted Sleeve Details (Half-Sleeve Rolled Cuff / Full-Sleeve Tactical Elbow Pad & Wrist Cuff)
        if (sleeveMode == SLEEVE_HALF) {
            int cuffIdx = 5;
            buildLimbSegmentPath(sleevePath, 0, cuffIdx, 1.10f, true, false);
            paint.setAlpha(255);
            paint.setShader(new LinearGradient(gx0, gy0, gx1, gy1,
                    new int[]{shirtShade, shirtCol, shirtLit, shirtShade}, new float[]{0f, 0.34f, 0.70f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(sleevePath, paint); paint.setShader(null);
            strokePaint.setColor(clothOut); strokePaint.setStrokeWidth(1.0f * dp); canvas.drawPath(sleevePath, strokePaint);
            // Rolled tactical half-sleeve cuff hem + bicep seam
            float cW = armW[cuffIdx] * 1.10f;
            strokePaint.setColor(shirtShade); strokePaint.setStrokeWidth(1.7f * dp);
            canvas.drawLine(armX[cuffIdx] - armNX[cuffIdx] * cW, armY[cuffIdx] - armNY[cuffIdx] * cW,
                    armX[cuffIdx] + armNX[cuffIdx] * cW, armY[cuffIdx] + armNY[cuffIdx] * cW, strokePaint);
            strokePaint.setColor(shirtLit); strokePaint.setAlpha(110); strokePaint.setStrokeWidth(0.8f * dp);
            canvas.drawLine(armX[cuffIdx - 1] - armNX[cuffIdx - 1] * (cW * 0.85f), armY[cuffIdx - 1] - armNY[cuffIdx - 1] * (cW * 0.85f),
                    armX[cuffIdx - 1] + armNX[cuffIdx - 1] * (cW * 0.85f), armY[cuffIdx - 1] + armNY[cuffIdx - 1] * (cW * 0.85f), strokePaint);
            strokePaint.setAlpha(255);
        } else if (sleeveMode == SLEEVE_FULL && !isFemale) {
            // Low-profile molded tactical elbow pad seated on the outer elbow joint
            float padAng = (float) Math.toDegrees(Math.atan2(armUY[mid], armUX[mid]));
            float padX = armX[mid] + (armNX[mid] * outerSign) * (armW[mid] * 0.44f);
            float padY = armY[mid] + (armNY[mid] * outerSign) * (armW[mid] * 0.44f);
            canvas.save();
            canvas.translate(padX, padY);
            canvas.rotate(padAng);
            paint.setAlpha(255); paint.setColor(0xFF1F242B);
            rect.set(-armW[mid] * 0.65f, -armW[mid] * 0.42f, armW[mid] * 0.65f, armW[mid] * 0.42f);
            canvas.drawRoundRect(rect, 2.2f * dp, 2.2f * dp, paint);
            strokePaint.setColor(clothOut); strokePaint.setStrokeWidth(0.85f * dp);
            canvas.drawRoundRect(rect, 2.2f * dp, 2.2f * dp, strokePaint);
            canvas.restore();

            // Tailored Velcro wrist cuff band
            int cuffIdx = last - 1;
            float cW = armW[cuffIdx] * 1.04f;
            strokePaint.setColor(shirtShade); strokePaint.setStrokeWidth(1.6f * dp);
            canvas.drawLine(armX[cuffIdx] - armNX[cuffIdx] * cW, armY[cuffIdx] - armNY[cuffIdx] * cW,
                    armX[cuffIdx] + armNX[cuffIdx] * cW, armY[cuffIdx] + armNY[cuffIdx] * cW, strokePaint);
        } else if (sleeveMode == SLEEVE_FULL) {
            int cuffIdx = last - 1;
            float cW = armW[cuffIdx] * 1.02f;
            strokePaint.setColor(shirtShade); strokePaint.setStrokeWidth(1.5f * dp);
            canvas.drawLine(armX[cuffIdx] - armNX[cuffIdx] * cW, armY[cuffIdx] - armNY[cuffIdx] * cW,
                    armX[cuffIdx] + armNX[cuffIdx] * cW, armY[cuffIdx] + armNY[cuffIdx] * cW, strokePaint);
        }

        // 3. Optional tactical watch on Male MC's left wrist (sits neatly above full-sleeve cuff)
        float wristAng = (float) Math.toDegrees(Math.atan2(armUY[last], armUX[last]));
        if (addWatch) {
            float wWr = armW[last];
            canvas.save();
            canvas.translate(armX[last] - armUX[last] * wWr * 0.95f, armY[last] - armUY[last] * wWr * 0.95f);
            canvas.rotate(wristAng);
            paint.setAlpha(255); paint.setColor(0xFF18181B);
            rect.set(-wWr * 0.42f, -wWr * 1.04f, wWr * 0.42f, wWr * 1.04f); canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, paint);
            paint.setColor(0xFF38BDF8); canvas.drawCircle(0f, 0f, wWr * 0.30f, paint);
            canvas.restore();
        }

        if (drawHandNow) {
            drawAlignedHand(canvas, wx, wy, wristAng, halfW, skinBase, skinLit, gloveCol, sleeveMode == SLEEVE_NONE, isFemale, isFemale ? skinOut : clothOut, cross > 0f);
        }
    }

    private void buildLimbSegmentPath(Path out, int startI, int endI, float widthMult, boolean roundStart, boolean roundEnd) {
        out.reset();
        float s0x = armX[startI] + armNX[startI] * (armW[startI] * widthMult);
        float s0y = armY[startI] + armNY[startI] * (armW[startI] * widthMult);
        float s1x = armX[startI] - armNX[startI] * (armW[startI] * widthMult);
        float s1y = armY[startI] - armNY[startI] * (armW[startI] * widthMult);
        out.moveTo(s0x, s0y);
        for (int i = startI + 1; i <= endI; i++) {
            out.lineTo(armX[i] + armNX[i] * (armW[i] * widthMult), armY[i] + armNY[i] * (armW[i] * widthMult));
        }
        float eW = armW[endI] * widthMult;
        if (roundEnd) {
            float cap = eW * 1.15f;
            out.cubicTo(
                    armX[endI] + armNX[endI] * eW + armUX[endI] * cap, armY[endI] + armNY[endI] * eW + armUY[endI] * cap,
                    armX[endI] - armNX[endI] * eW + armUX[endI] * cap, armY[endI] - armNY[endI] * eW + armUY[endI] * cap,
                    armX[endI] - armNX[endI] * eW, armY[endI] - armNY[endI] * eW);
        } else {
            out.lineTo(armX[endI] - armNX[endI] * eW, armY[endI] - armNY[endI] * eW);
        }
        for (int i = endI - 1; i >= startI; i--) {
            out.lineTo(armX[i] - armNX[i] * (armW[i] * widthMult), armY[i] - armNY[i] * (armW[i] * widthMult));
        }
        if (roundStart) {
            float shCap = armW[startI] * widthMult * 1.33f;
            out.cubicTo(s1x - armUX[startI] * shCap, s1y - armUY[startI] * shCap,
                    s0x - armUX[startI] * shCap, s0y - armUY[startI] * shCap, s0x, s0y);
        }
        out.close();
    }

    private void drawAlignedHand(Canvas canvas, float hx, float hy, float angleDeg, float armHalfW,
                                 int skinCol, int skinLit, int gloveCol, boolean bare, boolean isFemale,
                                 int outlineCol, boolean thumbOnBottom) {
        canvas.save();
        canvas.translate(hx, hy);
        canvas.rotate(angleDeg);
        drawRealisticHand(canvas, armHalfW, skinCol, skinLit, gloveCol, bare, isFemale, outlineCol, thumbOnBottom);
        canvas.restore();
    }

    private void drawThumbGripAccent(Canvas canvas, float tx, float ty, float armHalfW, int col, int outline) {
        paint.setStyle(Paint.Style.FILL); paint.setAlpha(255); paint.setColor(col);
        float rx = armHalfW * 0.42f, ry = armHalfW * 0.24f;
        canvas.drawOval(tx - rx, ty - ry, tx + rx, ty + ry, paint);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(0.8f * dp);
        canvas.drawOval(tx - rx, ty - ry, tx + rx, ty + ry, strokePaint);
    }

    private void drawRealisticHand(Canvas canvas, float armHalfW, int skinCol, int skinLit, int gloveCol,
                                   boolean bare, boolean isFemale, int outlineCol, boolean thumbOnBottom) {
        float handLen = armHalfW * (isFemale ? 1.10f : 1.24f), handWid = armHalfW * (isFemale ? 0.78f : 0.92f);
        float tDir = thumbOnBottom ? 1f : -1f;
        paint.setStyle(Paint.Style.FILL); paint.setAlpha(255);

        if (isFemale && bare) {
            paint.setColor(gloveCol);
            rect.set(-handLen * 0.52f, -handWid * 0.80f, -handLen * 0.16f, handWid * 0.80f);
            canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, paint);

            path.reset();
            path.moveTo(-handLen * 0.20f, -handWid * 0.78f);
            path.cubicTo(handLen * 0.34f, -handWid * 0.84f, handLen * 0.82f, -handWid * 0.54f, handLen * 0.78f, 0f);
            path.cubicTo(handLen * 0.82f, handWid * 0.54f, handLen * 0.34f, handWid * 0.84f, -handLen * 0.20f, handWid * 0.78f);
            path.close();

            paint.setShader(new RadialGradient(handLen * 0.20f, -handWid * 0.16f, handLen * 1.05f,
                    new int[]{skinLit, skinCol}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(outlineCol); strokePaint.setStrokeWidth(0.85f * dp); canvas.drawPath(path, strokePaint);

            strokePaint.setColor(outlineCol); strokePaint.setAlpha(125); strokePaint.setStrokeWidth(0.7f * dp);
            canvas.drawLine(handLen * 0.38f, -handWid * 0.34f, handLen * 0.70f, -handWid * 0.30f, strokePaint);
            canvas.drawLine(handLen * 0.42f, 0f, handLen * 0.74f, 0f, strokePaint);
            canvas.drawLine(handLen * 0.38f, handWid * 0.34f, handLen * 0.70f, handWid * 0.30f, strokePaint);
            strokePaint.setAlpha(255);

            paint.setColor(skinCol);
            path.reset();
            path.moveTo(-handLen * 0.08f, tDir * handWid * 0.62f);
            path.quadTo(handLen * 0.34f, tDir * handWid * 1.08f, handLen * 0.54f, tDir * handWid * 0.70f);
            path.quadTo(handLen * 0.28f, tDir * handWid * 0.50f, -handLen * 0.08f, tDir * handWid * 0.62f);
            path.close();
            canvas.drawPath(path, paint); strokePaint.setColor(outlineCol); strokePaint.setStrokeWidth(0.8f * dp); canvas.drawPath(path, strokePaint);
        } else {
            path.reset();
            path.moveTo(-handLen * 0.38f, -handWid * 0.84f);
            path.cubicTo(handLen * 0.30f, -handWid * 0.88f, handLen * 0.76f, -handWid * 0.56f, handLen * 0.72f, 0f);
            path.cubicTo(handLen * 0.76f, handWid * 0.56f, handLen * 0.30f, handWid * 0.88f, -handLen * 0.38f, handWid * 0.84f);
            path.close();
            paint.setColor(gloveCol); canvas.drawPath(path, paint);
            paint.setColor(Color.argb(60, 255, 255, 255));
            rect.set(handLen * 0.04f, -handWid * 0.56f, handLen * 0.32f, handWid * 0.56f); canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, paint);
            paint.setAlpha(255); strokePaint.setColor(outlineCol); strokePaint.setStrokeWidth(0.9f * dp); canvas.drawPath(path, strokePaint);

            paint.setColor(gloveCol);
            canvas.drawOval(0f, tDir > 0 ? handWid * 0.46f : -handWid * 0.98f, handLen * 0.52f, tDir > 0 ? handWid * 0.98f : -handWid * 0.46f, paint);
            canvas.drawOval(0f, tDir > 0 ? handWid * 0.46f : -handWid * 0.98f, handLen * 0.52f, tDir > 0 ? handWid * 0.98f : -handWid * 0.46f, strokePaint);
        }
    }

    // =========================================================================
    // REALISTIC 2.5D EARTH MODE — 3D SHADED HEADS, FACES & NATURAL HAIR
    // =========================================================================
    private void drawEarthHeadAndHair(Canvas canvas, float r, boolean isPlayer, boolean isFemale, int enemyType, boolean isNight) {
        int outline = isNight ? 0xFF0A1220 : 0xFF23201B, skinOutline = isNight ? 0xFF4D3020 : 0xFF7D4D32;
        strokePaint.setColor(skinOutline); strokePaint.setStrokeWidth(1.0f * dp);
        paint.setStyle(Paint.Style.FILL); paint.setAlpha(255);

        int skinBase = isNight ? 0xFFC5936F : 0xFFE3AE84, skinLit = isNight ? 0xFFE0B896 : 0xFFF7D1AB, skinShade = isNight ? 0xFF835A3E : 0xFFAE764E;
        if (!isPlayer && enemyType == Thrive2ndActivity.ENEMY_MACHINE_GUNNER) { skinBase = 0xFFA9744F; skinLit = 0xFFC5906A; skinShade = 0xFF7B4F32; }
        else if (!isPlayer && enemyType == Thrive2ndActivity.ENEMY_BOMBER) { skinBase = 0xFFC18A64; skinLit = 0xFFDAA580; skinShade = 0xFF8C5D3D; }
        else if (isFemale) { skinBase = isNight ? 0xFFD0A07E : 0xFFF0BE9B; skinLit = isNight ? 0xFFEAC5AA : 0xFFFFDFC7; skinShade = isNight ? 0xFF8E6348 : 0xFFBF8763; }

        float headR = r * (isFemale ? 0.44f : 0.55f);
        float headOffX = isFemale ? (-r * 0.06f) : 0f;
        canvas.save();
        canvas.translate(headOffX, 0f);

        float shX = isFemale ? (-headR * 0.28f) : (-headR * 0.14f), shR = isFemale ? (headR * 1.02f) : (headR * 1.24f);
        paint.setShader(new RadialGradient(shX, headR * 0.08f, shR, new int[]{Color.argb(isFemale ? 68 : 102, 6, 8, 12), Color.TRANSPARENT}, new float[]{0.38f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(shX, headR * 0.08f, shR, paint); paint.setShader(null); paint.setAlpha(255);

        float earOut = isFemale ? 0.99f : 1.04f, earIn = isFemale ? 0.85f : 0.82f;
        paint.setColor(skinShade);
        canvas.drawOval(-headR * 0.12f, -headR * earOut, headR * 0.16f, -headR * earIn, paint);
        canvas.drawOval(-headR * 0.12f, headR * earIn, headR * 0.16f, headR * earOut, paint);
        paint.setColor(skinBase);
        canvas.drawOval(-headR * 0.08f, -headR * (earOut - 0.03f), headR * 0.14f, -headR * earIn, paint);
        canvas.drawOval(-headR * 0.08f, headR * earIn, headR * 0.14f, headR * (earOut - 0.03f), paint);

        paint.setShader(new RadialGradient(headR * 0.28f, -headR * 0.18f, headR * 1.25f, new int[]{skinLit, skinBase, skinShade}, new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawOval(-headR * 0.94f, -headR * 0.88f, headR * 1.02f, headR * 0.88f, paint); paint.setShader(null); paint.setAlpha(255);

        if (isFemale) {
            paint.setColor(Color.argb(36, 235, 110, 115));
            canvas.drawCircle(headR * 0.58f, -headR * 0.44f, headR * 0.20f, paint);
            canvas.drawCircle(headR * 0.58f, headR * 0.44f, headR * 0.20f, paint);
            paint.setAlpha(255); paint.setColor(skinLit);
            canvas.drawOval(headR * 0.84f, -headR * 0.10f, headR * 1.06f, headR * 0.10f, paint);
            strokePaint.setColor(0xFF3B2418); strokePaint.setStrokeWidth(1.0f * dp);
            canvas.drawArc(headR * 0.42f, -headR * 0.56f, headR * 0.86f, -headR * 0.14f, -35f, 65f, false, strokePaint);
            canvas.drawArc(headR * 0.42f, headR * 0.14f, headR * 0.86f, headR * 0.56f, -30f, 65f, false, strokePaint);
        } else {
            paint.setColor(skinLit); canvas.drawOval(headR * 0.84f, -headR * 0.13f, headR * 1.08f, headR * 0.13f, paint);
            strokePaint.setColor(skinShade); strokePaint.setStrokeWidth(1.1f * dp);
            canvas.drawLine(headR * 0.72f, -headR * 0.46f, headR * 0.72f, headR * 0.46f, strokePaint);
        }
        strokePaint.setColor(skinOutline); strokePaint.setStrokeWidth(0.95f * dp);
        canvas.drawOval(-headR * 0.94f, -headR * 0.88f, headR * 1.02f, headR * 0.88f, strokePaint);

        if (isPlayer) {
            if (!isFemale) {
                int hairDark = isNight ? 0xFF17120E : 0xFF261C15, hairMid = isNight ? 0xFF2E231B : 0xFF473527, hairLit = isNight ? 0xFF564334 : 0xFF755A44;
                paint.setAlpha(255);
                paint.setShader(new RadialGradient(-headR * 0.18f, 0f, headR * 1.05f,
                        new int[]{hairDark, Color.argb(190, Color.red(hairDark), Color.green(hairDark), Color.blue(hairDark)), Color.TRANSPARENT},
                        new float[]{0.48f, 0.76f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawOval(-headR * 1.02f, -headR * 0.88f, headR * 0.62f, headR * 0.88f, paint); paint.setShader(null);

                path.reset();
                path.moveTo(-headR * 0.92f, -headR * 0.56f); path.cubicTo(-headR * 0.55f, -headR * 0.86f, headR * 0.24f, -headR * 0.80f, headR * 0.58f, -headR * 0.48f);
                path.quadTo(headR * 0.72f, -headR * 0.12f, headR * 0.64f, 0f); path.quadTo(headR * 0.72f, headR * 0.14f, headR * 0.56f, headR * 0.48f);
                path.cubicTo(headR * 0.24f, headR * 0.80f, -headR * 0.55f, headR * 0.86f, -headR * 0.92f, headR * 0.56f);
                path.quadTo(-headR * 1.02f, 0f, -headR * 0.92f, -headR * 0.56f); path.close();
                paint.setShader(new RadialGradient(headR * 0.10f, -headR * 0.16f, headR * 0.95f, new int[]{hairLit, hairMid, hairDark}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawPath(path, paint); paint.setShader(null);

                float[] hy = {-0.46f, -0.26f, -0.06f, 0.14f, 0.36f};
                for (int i = 0; i < hy.length; i++) {
                    strokePaint.setColor(i % 2 == 0 ? hairLit : hairDark); strokePaint.setAlpha(i % 2 == 0 ? 175 : 155); strokePaint.setStrokeWidth((i % 2 == 0 ? 1.15f : 1.0f) * dp);
                    path.reset(); path.moveTo(-headR * 0.62f, headR * hy[i]); path.quadTo(0f, headR * (hy[i] - 0.08f), headR * 0.48f, headR * (hy[i] + 0.05f));
                    canvas.drawPath(path, strokePaint);
                }
                strokePaint.setAlpha(255);

                paint.setColor(0xFF0B111C);
                path.reset(); path.moveTo(headR * 0.56f, -headR * 0.66f); path.quadTo(headR * 0.86f, -headR * 0.52f, headR * 0.88f, -headR * 0.08f);
                path.lineTo(headR * 0.64f, -headR * 0.08f); path.quadTo(headR * 0.56f, -headR * 0.36f, headR * 0.56f, -headR * 0.66f); path.close(); canvas.drawPath(path, paint);
                path.reset(); path.moveTo(headR * 0.56f, headR * 0.66f); path.quadTo(headR * 0.86f, headR * 0.52f, headR * 0.88f, headR * 0.08f);
                path.lineTo(headR * 0.64f, headR * 0.08f); path.quadTo(headR * 0.56f, headR * 0.36f, headR * 0.56f, headR * 0.66f); path.close(); canvas.drawPath(path, paint);
                strokePaint.setColor(0xFF334155); strokePaint.setStrokeWidth(1.4f * dp); canvas.drawLine(headR * 0.78f, -headR * 0.12f, headR * 0.78f, headR * 0.12f, strokePaint);
                strokePaint.setColor(Color.argb(185, 186, 230, 253)); strokePaint.setStrokeWidth(1.0f * dp);
                canvas.drawLine(headR * 0.74f, -headR * 0.42f, headR * 0.80f, -headR * 0.22f, strokePaint);
                canvas.drawLine(headR * 0.74f, headR * 0.22f, headR * 0.80f, headR * 0.42f, strokePaint);
            } else {
                int bDark = isNight ? 0xFF765218 : 0xFF966412, bDeep = isNight ? 0xFFA27626 : 0xFFC88E1E;
                int bMain = isNight ? 0xFFD9AE48 : 0xFFF3C63B, bShine = isNight ? 0xFFF7E9BC : 0xFFFFF8CA;
                path.reset();
                path.moveTo(-headR * 1.02f, -headR * 0.36f); path.cubicTo(-headR * 0.92f, -headR * 0.96f, headR * 0.06f, -headR * 0.98f, headR * 0.56f, -headR * 0.64f);
                path.quadTo(headR * 0.68f, 0f, headR * 0.56f, headR * 0.64f); path.cubicTo(headR * 0.06f, headR * 0.98f, -headR * 0.92f, headR * 0.96f, -headR * 1.02f, headR * 0.36f);
                path.quadTo(-headR * 1.08f, 0f, -headR * 1.02f, -headR * 0.36f); path.close();
                paint.setAlpha(255);
                paint.setShader(new RadialGradient(headR * 0.05f, -headR * 0.20f, headR * 1.15f, new int[]{bShine, bMain, bDeep, bDark}, new float[]{0f, 0.42f, 0.78f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawPath(path, paint); paint.setShader(null);

                for (int side = -1; side <= 1; side += 2) {
                    path.reset(); path.moveTo(headR * 0.16f, side * headR * 0.84f); path.quadTo(headR * 0.66f, side * headR * 0.72f, headR * 0.78f, side * headR * 0.24f);
                    path.quadTo(headR * 0.46f, side * headR * 0.36f, headR * 0.12f, side * headR * 0.52f); path.close();
                    paint.setColor(bMain); canvas.drawPath(path, paint);
                }
                float gatherX = -headR * 0.96f;
                float[] startY = {-0.68f, -0.44f, -0.20f, 0.0f, 0.20f, 0.44f, 0.68f}, ctrlY = {-0.78f, -0.50f, -0.22f, 0.0f, 0.22f, 0.50f, 0.78f};
                for (int i = 0; i < startY.length; i++) {
                    path.reset(); path.moveTo(headR * (Math.abs(startY[i]) > 0.5f ? 0.36f : 0.54f), headR * startY[i]);
                    path.quadTo(-headR * 0.22f, headR * ctrlY[i], gatherX, headR * (startY[i] * 0.20f));
                    strokePaint.setColor((i % 2 == 0) ? bDark : bShine); strokePaint.setAlpha((i % 2 == 0) ? 105 : 185);
                    strokePaint.setStrokeWidth((i % 2 == 0 ? 0.9f : 1.15f) * dp); canvas.drawPath(path, strokePaint);
                }
                strokePaint.setColor(bShine); strokePaint.setAlpha(215); strokePaint.setStrokeWidth(1.5f * dp);
                canvas.drawArc(-headR * 0.56f, -headR * 0.60f, headR * 0.46f, headR * 0.60f, -56f, 112f, false, strokePaint);
                strokePaint.setColor(bDark); strokePaint.setAlpha(150); strokePaint.setStrokeWidth(0.95f * dp);
                canvas.drawOval(-headR * 0.98f, -headR * 0.88f, headR * 0.58f, headR * 0.88f, strokePaint); strokePaint.setAlpha(255);
            }
            canvas.restore();
            return;
        }

        // ENEMY HAIRSTYLES & HEADGEAR (DISTINCT, LAYERED & REALISTIC FOR EVERY MALE ENEMY; FEMALE ELECTRIC UNTOUCHED)
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.05f * dp);
        switch (enemyType) {
            case Thrive2ndActivity.ENEMY_KNIFE_RUSHER: {
                // 0. ASSASSIN: Feathered Wolf-Cut Jet-Black Hair + Knotted Crimson Shinobi Headband
                paint.setShader(new RadialGradient(-headR * 0.12f, 0f, headR * 1.15f,
                        new int[]{0xFF27272E, 0xFF14141A, 0xFF09090D}, new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
                path.reset();
                path.moveTo(-headR * 1.10f, -headR * 0.42f);
                path.cubicTo(-headR * 0.85f, -headR * 1.00f, headR * 0.16f, -headR * 0.98f, headR * 0.58f, -headR * 0.62f);
                path.quadTo(headR * 0.70f, 0f, headR * 0.58f, headR * 0.62f);
                path.cubicTo(headR * 0.16f, headR * 0.98f, -headR * 0.85f, headR * 1.00f, -headR * 1.10f, headR * 0.42f);
                path.lineTo(-headR * 1.38f, headR * 0.24f); path.lineTo(-headR * 1.08f, headR * 0.10f);
                path.lineTo(-headR * 1.44f, -headR * 0.04f); path.lineTo(-headR * 1.10f, -headR * 0.18f);
                path.lineTo(-headR * 1.34f, -headR * 0.34f); path.close();
                canvas.drawPath(path, paint); paint.setShader(null);
                // Silky dark blue-black hair strand highlights
                strokePaint.setColor(0xFF475569); strokePaint.setAlpha(145); strokePaint.setStrokeWidth(0.95f * dp);
                canvas.drawLine(headR * 0.26f, -headR * 0.48f, -headR * 1.02f, -headR * 0.30f, strokePaint);
                canvas.drawLine(headR * 0.32f, 0f, -headR * 1.18f, -headR * 0.04f, strokePaint);
                canvas.drawLine(headR * 0.26f, headR * 0.48f, -headR * 1.02f, headR * 0.24f, strokePaint);
                strokePaint.setAlpha(255);
                // Textured crimson headband + twin rear knot ribbons
                paint.setColor(0xFFB91C1C);
                path.reset(); path.moveTo(headR * 0.40f, -headR * 0.86f); path.quadTo(headR * 0.64f, 0f, headR * 0.40f, headR * 0.86f);
                path.lineTo(headR * 0.60f, headR * 0.82f); path.quadTo(headR * 0.80f, 0f, headR * 0.60f, -headR * 0.82f); path.close();
                canvas.drawPath(path, paint);
                paint.setColor(0xFFEF4444); canvas.drawCircle(-headR * 1.04f, headR * 0.12f, headR * 0.14f, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_EAGLE_SCOUT: {
                // 1. DESERT SCOUT: Textured Side-Parted Sandy-Blonde Undercut + Comms Headset
                paint.setColor(0xFF5C4026);
                canvas.drawOval(-headR * 0.96f, -headR * 0.86f, headR * 0.56f, headR * 0.86f, paint);
                // Sculpted side-parted fuller top volume
                path.reset();
                path.moveTo(-headR * 0.86f, -headR * 0.54f);
                path.cubicTo(-headR * 0.44f, -headR * 0.82f, headR * 0.36f, -headR * 0.78f, headR * 0.64f, -headR * 0.34f);
                path.quadTo(headR * 0.70f, headR * 0.16f, headR * 0.46f, headR * 0.54f);
                path.cubicTo(headR * 0.08f, headR * 0.76f, -headR * 0.58f, headR * 0.74f, -headR * 0.86f, headR * 0.46f);
                path.close();
                paint.setShader(new RadialGradient(headR * 0.08f, -headR * 0.24f, headR * 0.92f,
                        new int[]{0xFFC99D6C, 0xFF946B40, 0xFF5C4026}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawPath(path, paint); paint.setShader(null);
                // Crisp side-part line + brushed sandy strands
                strokePaint.setColor(0xFF3E2916); strokePaint.setStrokeWidth(1.0f * dp);
                canvas.drawLine(-headR * 0.46f, -headR * 0.42f, headR * 0.46f, -headR * 0.46f, strokePaint);
                strokePaint.setColor(0xFFE0BA8C); strokePaint.setAlpha(165); strokePaint.setStrokeWidth(0.9f * dp);
                canvas.drawLine(-headR * 0.42f, -headR * 0.20f, headR * 0.48f, headR * 0.04f, strokePaint);
                canvas.drawLine(-headR * 0.50f, headR * 0.12f, headR * 0.38f, headR * 0.34f, strokePaint);
                strokePaint.setAlpha(255);
                // Matte tactical comms headset band + earcups
                strokePaint.setColor(0xFF1E293B); strokePaint.setStrokeWidth(2.1f * dp);
                canvas.drawArc(-headR * 0.22f, -headR * 0.98f, headR * 0.22f, headR * 0.98f, -90f, 180f, false, strokePaint);
                paint.setColor(0xFF0F172A);
                rect.set(-headR * 0.18f, -headR * 1.06f, headR * 0.20f, -headR * 0.84f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
                rect.set(-headR * 0.18f, headR * 0.84f, headR * 0.20f, headR * 1.06f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_SHOTGUNNER: {
                // 2. BREACHER: Realistic High-Fade Textured Faux-Hawk / Mohawk (layered feathered spikes, NO capsule!)
                // Subtle shaved side-stubble shadow on temples
                paint.setShader(new RadialGradient(-headR * 0.10f, 0f, headR * 1.0f,
                        new int[]{Color.argb(65, 38, 34, 32), Color.TRANSPARENT}, new float[]{0.52f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawOval(-headR * 0.94f, -headR * 0.86f, headR * 0.54f, headR * 0.86f, paint); paint.setShader(null);
                // Organic jagged feathered central mohawk crest tapering from brow to nape
                path.reset();
                path.moveTo(-headR * 1.06f, 0f);
                path.lineTo(-headR * 0.86f, -headR * 0.24f); path.lineTo(-headR * 0.52f, -headR * 0.18f);
                path.lineTo(-headR * 0.30f, -headR * 0.32f); path.lineTo(headR * 0.08f, -headR * 0.24f);
                path.lineTo(headR * 0.38f, -headR * 0.30f); path.lineTo(headR * 0.72f, -headR * 0.14f);
                path.lineTo(headR * 0.82f, 0f);
                path.lineTo(headR * 0.72f, headR * 0.14f); path.lineTo(headR * 0.38f, headR * 0.30f);
                path.lineTo(headR * 0.08f, headR * 0.24f); path.lineTo(-headR * 0.30f, headR * 0.32f);
                path.lineTo(-headR * 0.52f, headR * 0.18f); path.lineTo(-headR * 0.86f, headR * 0.24f);
                path.close();
                paint.setAlpha(255);
                paint.setShader(new LinearGradient(-headR, 0f, headR * 0.8f, 0f,
                        new int[]{0xFF18181B, 0xFF3F3F46, 0xFF18181B}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawPath(path, paint); paint.setShader(null);
                strokePaint.setColor(0xFF71717A); strokePaint.setAlpha(170); strokePaint.setStrokeWidth(1.0f * dp);
                canvas.drawLine(-headR * 0.76f, -headR * 0.04f, headR * 0.64f, -headR * 0.03f, strokePaint);
                canvas.drawLine(-headR * 0.54f, headR * 0.08f, headR * 0.44f, headR * 0.06f, strokePaint);
                strokePaint.setAlpha(255);
                break;
            }
            case Thrive2ndActivity.ENEMY_MACHINE_GUNNER: {
                // 3. HEAVY GUNNER: Realistic Tightly Coiled Short Fade / Textured Waves (zero boxy rectangle!)
                paint.setShader(new RadialGradient(-headR * 0.06f, 0f, headR * 1.0f,
                        new int[]{0xFF141210, 0xFF292524, 0xFF141210}, new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawOval(-headR * 0.98f, -headR * 0.88f, headR * 0.56f, headR * 0.88f, paint); paint.setShader(null);
                // Crisp barbershop hairline edge-up + tight coiled hair clusters
                paint.setColor(0xFF2E2A27);
                float[][] coils = { {-0.52f, -0.34f}, {-0.56f, 0.04f}, {-0.48f, 0.38f}, {-0.14f, -0.46f}, {-0.12f, -0.08f}, {-0.16f, 0.34f}, {0.22f, -0.36f}, {0.24f, 0.02f}, {0.20f, 0.36f} };
                for (float[] c : coils) canvas.drawCircle(headR * c[0], headR * c[1], headR * 0.22f, paint);
                strokePaint.setColor(0xFF57534E); strokePaint.setAlpha(135); strokePaint.setStrokeWidth(0.95f * dp);
                for (int i = 0; i < coils.length; i += 2) {
                    canvas.drawArc(headR * (coils[i][0] - 0.14f), headR * (coils[i][1] - 0.14f),
                            headR * (coils[i][0] + 0.14f), headR * (coils[i][1] + 0.14f), -50f, 130f, false, strokePaint);
                }
                strokePaint.setAlpha(255);
                break;
            }
            case Thrive2ndActivity.ENEMY_ROCKET_HEAVY: {
                // 4. ROCKET HEAVY: Veteran Steel-Gray Hair Peeking Under Knotted Crimson Tactical Bandana
                paint.setColor(0xFF64748B);
                canvas.drawOval(-headR * 1.02f, -headR * 0.88f, headR * 0.62f, headR * 0.88f, paint);
                // Draped folded crimson cloth bandana
                paint.setShader(new RadialGradient(headR * 0.06f, -headR * 0.18f, headR * 1.05f,
                        new int[]{0xFFEF4444, 0xFFB91C1C, 0xFF7F1D1D}, new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawOval(-headR * 1.00f, -headR * 0.92f, headR * 0.54f, headR * 0.92f, paint); paint.setShader(null);
                // Realistic cloth fold creases across crown + trailing bandana knot tails
                strokePaint.setColor(0xFF450A0A); strokePaint.setAlpha(140); strokePaint.setStrokeWidth(1.0f * dp);
                canvas.drawArc(-headR * 0.82f, -headR * 0.62f, headR * 0.42f, headR * 0.62f, -75f, 150f, false, strokePaint);
                strokePaint.setAlpha(255);
                paint.setColor(0xFF991B1B);
                path.reset(); path.moveTo(-headR * 0.94f, 0f); path.lineTo(-headR * 1.38f, -headR * 0.28f); path.lineTo(-headR * 1.24f, -headR * 0.02f); path.close(); canvas.drawPath(path, paint);
                path.reset(); path.moveTo(-headR * 0.94f, 0f); path.lineTo(-headR * 1.32f, headR * 0.30f); path.lineTo(-headR * 1.18f, headR * 0.06f); path.close(); canvas.drawPath(path, paint);
                paint.setColor(0xFFDC2626); canvas.drawCircle(-headR * 1.00f, 0f, headR * 0.19f, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_PYRO: {
                // 5. PYRO TROOPER: Messy Windswept Auburn/Copper Hair + Brass-Rimmed Welder Goggles
                path.reset();
                path.moveTo(-headR * 1.06f, -headR * 0.36f);
                path.cubicTo(-headR * 0.88f, -headR * 0.98f, headR * 0.18f, -headR * 0.96f, headR * 0.56f, -headR * 0.56f);
                path.quadTo(headR * 0.68f, 0f, headR * 0.56f, headR * 0.56f);
                path.cubicTo(headR * 0.18f, headR * 0.96f, -headR * 0.88f, headR * 0.98f, -headR * 1.06f, headR * 0.36f);
                path.quadTo(-headR * 1.18f, 0f, -headR * 1.06f, -headR * 0.36f); path.close();
                paint.setShader(new RadialGradient(headR * 0.04f, -headR * 0.20f, headR * 1.06f,
                        new int[]{0xFFEA580C, 0xFFB45309, 0xFF7C2D12}, new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawPath(path, paint); paint.setShader(null);
                strokePaint.setColor(0xFFFB923C); strokePaint.setAlpha(175); strokePaint.setStrokeWidth(1.0f * dp);
                canvas.drawLine(-headR * 0.72f, -headR * 0.42f, headR * 0.34f, -headR * 0.30f, strokePaint);
                canvas.drawLine(-headR * 0.84f, 0f, headR * 0.38f, headR * 0.08f, strokePaint);
                canvas.drawLine(-headR * 0.70f, headR * 0.42f, headR * 0.32f, headR * 0.28f, strokePaint);
                strokePaint.setAlpha(255);
                // Elastic strap + twin brass-rimmed welder goggles
                strokePaint.setColor(0xFF1C1917); strokePaint.setStrokeWidth(2.0f * dp);
                canvas.drawArc(-headR * 0.94f, -headR * 0.92f, headR * 0.72f, headR * 0.92f, 110f, 140f, false, strokePaint);
                paint.setColor(0xFF292524); canvas.drawCircle(headR * 0.62f, -headR * 0.32f, headR * 0.25f, paint); canvas.drawCircle(headR * 0.62f, headR * 0.32f, headR * 0.25f, paint);
                paint.setColor(0xFFF59E0B); canvas.drawCircle(headR * 0.64f, -headR * 0.32f, headR * 0.16f, paint); canvas.drawCircle(headR * 0.64f, headR * 0.32f, headR * 0.16f, paint);
                paint.setColor(Color.WHITE); canvas.drawCircle(headR * 0.69f, -headR * 0.37f, headR * 0.05f, paint); canvas.drawCircle(headR * 0.69f, headR * 0.27f, headR * 0.05f, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_SNIPER: {
                // 6. SNIPER ELITE: Shaggy Dark-Chestnut Fringe Peeking Beneath Draped Woodland Sniper Hood
                paint.setColor(0xFF451A03);
                canvas.drawOval(-headR * 0.40f, -headR * 0.74f, headR * 0.72f, headR * 0.74f, paint);
                strokePaint.setColor(0xFF78350F); strokePaint.setStrokeWidth(1.0f * dp);
                canvas.drawLine(headR * 0.36f, -headR * 0.34f, headR * 0.68f, -headR * 0.20f, strokePaint);
                canvas.drawLine(headR * 0.40f, 0f, headR * 0.74f, headR * 0.05f, strokePaint);
                canvas.drawLine(headR * 0.36f, headR * 0.34f, headR * 0.68f, headR * 0.22f, strokePaint);
                // Organic sculpted sniper cowl with pointed rear fold & camo leaf patches
                path.reset();
                path.moveTo(-headR * 1.24f, 0f);
                path.cubicTo(-headR * 1.04f, -headR * 1.04f, headR * 0.04f, -headR * 1.06f, headR * 0.48f, -headR * 0.76f);
                path.quadTo(headR * 0.32f, 0f, headR * 0.48f, headR * 0.76f);
                path.cubicTo(headR * 0.04f, headR * 1.06f, -headR * 1.04f, headR * 1.04f, -headR * 1.24f, 0f); path.close();
                paint.setShader(new RadialGradient(-headR * 0.20f, -headR * 0.20f, headR * 1.25f,
                        new int[]{0xFF5C754F, 0xFF3F5238, 0xFF22301E}, new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawPath(path, paint); paint.setShader(null);
                paint.setColor(0xFF6B8258); canvas.drawOval(-headR * 0.72f, -headR * 0.56f, -headR * 0.22f, -headR * 0.16f, paint);
                paint.setColor(0xFF2B3A26); canvas.drawOval(-headR * 0.64f, headR * 0.14f, -headR * 0.12f, headR * 0.54f, paint);
                strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.05f * dp); canvas.drawPath(path, strokePaint);
                break;
            }
            case Thrive2ndActivity.ENEMY_LASER: {
                // 7. LASER TROOPER: Slicked-Back Silver-Platinum Undercut Quiff + Glowing Cyan Optical Visor
                paint.setColor(0xFF1E293B);
                canvas.drawOval(-headR * 0.98f, -headR * 0.88f, headR * 0.56f, headR * 0.88f, paint);
                // Layered sculpted silver-white quiff sweeping cleanly back across the crown
                path.reset();
                path.moveTo(-headR * 0.94f, -headR * 0.34f);
                path.cubicTo(-headR * 0.52f, -headR * 0.68f, headR * 0.26f, -headR * 0.64f, headR * 0.64f, -headR * 0.26f);
                path.quadTo(headR * 0.72f, headR * 0.08f, headR * 0.46f, headR * 0.42f);
                path.cubicTo(headR * 0.04f, headR * 0.60f, -headR * 0.58f, headR * 0.56f, -headR * 0.94f, headR * 0.26f); path.close();
                paint.setShader(new LinearGradient(headR * 0.64f, 0f, -headR * 0.94f, 0f,
                        new int[]{0xFFF8FAFC, 0xFFCBD5E1, 0xFF64748B}, new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawPath(path, paint); paint.setShader(null);
                strokePaint.setColor(Color.WHITE); strokePaint.setAlpha(185); strokePaint.setStrokeWidth(0.95f * dp);
                canvas.drawLine(headR * 0.46f, -headR * 0.18f, -headR * 0.68f, -headR * 0.14f, strokePaint);
                canvas.drawLine(headR * 0.40f, headR * 0.12f, -headR * 0.72f, headR * 0.08f, strokePaint);
                strokePaint.setAlpha(255);
                // Sleek cyan holographic targeting monocle
                paint.setColor(0xFF00F5D4);
                rect.set(headR * 0.56f, headR * 0.06f, headR * 0.90f, headR * 0.54f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
                break;
            }
            case Thrive2ndActivity.ENEMY_ELECTRIC:
                paint.setColor(0xFF581C87); canvas.drawOval(-headR * 1.06f, -headR * 1.00f, headR * 0.64f, headR * 1.00f, paint);
                paint.setColor(0xFFC084FC); canvas.drawOval(-headR * 0.94f, -headR * 0.88f, headR * 0.60f, headR * 0.88f, paint);
                strokePaint.setColor(0xFFE0F2FE); strokePaint.setStrokeWidth(1.5f * dp); canvas.drawArc(-headR * 0.68f, -headR * 0.64f, headR * 0.46f, headR * 0.64f, -65f, 130f, false, strokePaint);
                strokePaint.setColor(0xFF38BDF8); strokePaint.setStrokeWidth(2.0f * dp); canvas.drawArc(-headR * 0.65f, -headR * 0.85f, headR * 0.55f, headR * 0.85f, -75f, 150f, false, strokePaint); break;
            default: {
                // 9. EOD BOMBER: Thick Wavy Tousled Dark-Mahogany Hair + Tinted Amber Blast Goggles
                path.reset();
                path.moveTo(-headR * 1.04f, -headR * 0.44f);
                path.cubicTo(-headR * 0.82f, -headR * 1.02f, headR * 0.22f, -headR * 0.98f, headR * 0.58f, -headR * 0.60f);
                path.quadTo(headR * 0.68f, 0f, headR * 0.58f, headR * 0.60f);
                path.cubicTo(headR * 0.22f, headR * 0.98f, -headR * 0.82f, headR * 1.02f, -headR * 1.04f, headR * 0.44f);
                path.quadTo(-headR * 1.14f, 0f, -headR * 1.04f, -headR * 0.44f); path.close();
                paint.setShader(new RadialGradient(headR * 0.04f, -headR * 0.20f, headR * 1.08f,
                        new int[]{0xFF4A2E20, 0xFF2C1A12, 0xFF160D09}, new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawPath(path, paint); paint.setShader(null);
                // Organic wavy hair curls across the crown
                strokePaint.setColor(0xFF6B4634); strokePaint.setAlpha(165); strokePaint.setStrokeWidth(1.05f * dp);
                canvas.drawArc(-headR * 0.72f, -headR * 0.62f, headR * 0.26f, -headR * 0.04f, 20f, 150f, false, strokePaint);
                canvas.drawArc(-headR * 0.64f, headR * 0.04f, headR * 0.34f, headR * 0.62f, -160f, 145f, false, strokePaint);
                strokePaint.setAlpha(255);
                // Wrap-around amber ballistic blast goggles
                paint.setColor(0xFF18181B); rect.set(headR * 0.50f, -headR * 0.60f, headR * 0.90f, headR * 0.60f); canvas.drawRoundRect(rect, 3f * dp, 3f * dp, paint);
                paint.setColor(0xFFFACC15); rect.set(headR * 0.58f, -headR * 0.52f, headR * 0.86f, headR * 0.52f); canvas.drawRoundRect(rect, 2.5f * dp, 2.5f * dp, paint);
                strokePaint.setColor(Color.argb(175, 255, 255, 255)); strokePaint.setStrokeWidth(1.0f * dp);
                canvas.drawLine(headR * 0.68f, -headR * 0.40f, headR * 0.78f, -headR * 0.14f, strokePaint);
                strokePaint.setAlpha(255);
                break;
            }
        }
        canvas.restore();
    }

    // =========================================================================
    // SMOOTH-SPLINE BLONDE PONYTAIL + SINGLE TIED RED RIBBON (FEMALE MC)
    // =========================================================================
    private void drawPlayerPonytailPhysics(Canvas canvas, float cx, float cy, float angleRad,
                                           HairPhysicsChain chain, float r, boolean isNight, boolean isSpaceMode) {
        float cos = (float) Math.cos(angleRad), sin = (float) Math.sin(angleRad);
        float tieDist = isSpaceMode ? (r * 0.62f) : (r * 0.49f);
        float tieX = cx - cos * tieDist, tieY = cy - sin * tieDist;
        float shiftX = tieX - chain.nx[0], shiftY = tieY - chain.ny[0];
        for (int i = 0; i < 6; i++) { float w = 1.0f - (i * 0.16f); ptCtrlX[i] = chain.nx[i] + shiftX * w; ptCtrlY[i] = chain.ny[i] + shiftY * w; }

        int outIdx = 0;
        for (int seg = 0; seg < 4; seg++) {
            float sx = (seg == 0) ? ptCtrlX[0] : 0.5f * (ptCtrlX[seg] + ptCtrlX[seg + 1]);
            float sy = (seg == 0) ? ptCtrlY[0] : 0.5f * (ptCtrlY[seg] + ptCtrlY[seg + 1]);
            float qx = ptCtrlX[seg + 1], qy = ptCtrlY[seg + 1];
            float ex = (seg == 3) ? ptCtrlX[5] : 0.5f * (ptCtrlX[seg + 1] + ptCtrlX[seg + 2]);
            float ey = (seg == 3) ? ptCtrlY[5] : 0.5f * (ptCtrlY[seg + 1] + ptCtrlY[seg + 2]);
            int steps = (seg == 3) ? 5 : 4;
            for (int k = 0; k < steps; k++) {
                float t = k / 4.0f, mt = 1.0f - t;
                ptSpineX[outIdx] = mt * mt * sx + 2f * mt * t * qx + t * t * ex;
                ptSpineY[outIdx] = mt * mt * sy + 2f * mt * t * qy + t * t * ey;
                outIdx++;
            }
        }
        for (int i = 0; i < PONYTAIL_SAMPLES; i++) {
            int iPrev = Math.max(0, i - 1), iNext = Math.min(PONYTAIL_SAMPLES - 1, i + 1);
            float tx = ptSpineX[iNext] - ptSpineX[iPrev], ty = ptSpineY[iNext] - ptSpineY[iPrev];
            float len = Math.max(0.001f, (float) Math.hypot(tx, ty));
            ptNormX[i] = -ty / len; ptNormY[i] = tx / len;
            float u = i / (float) (PONYTAIL_SAMPLES - 1);
            float swell = (float) Math.sin(Math.min(1f, u / 0.26f) * (Math.PI * 0.5));
            float taper = (float) Math.pow(Math.max(0f, 1.0f - Math.max(0f, (u - 0.20f) / 0.80f)), 1.32);
            ptHalfW[i] = r * (0.10f * (1f - u) + 0.27f * swell * taper) * (1.0f + 0.05f * (float) Math.sin(u * 9.0f));
        }

        int colShadow = Color.argb(isSpaceMode ? 85 : (isNight ? 115 : 68), 8, 6, 12);
        int colOutline = isNight ? 0xFF6B4812 : 0xFF8C5A10, colDeep = isNight ? 0xFF9C7022 : (isSpaceMode ? 0xFFB8831C : 0xFFC58B1D);
        int colMain = isNight ? 0xFFD9AE48 : 0xFFF4C83D, colBright = isNight ? 0xFFF2DF9E : 0xFFFEF5BA;
        float shOffX = isNight ? -2.0f * dp : 2.0f * dp, shOffY = 2.4f * dp;

        paint.setStyle(Paint.Style.FILL);
        buildPonytailPolygon(path, 1.06f, shOffX, shOffY); paint.setColor(colShadow); canvas.drawPath(path, paint);
        buildPonytailPolygon(path, 1.0f, 0f, 0f); paint.setColor(colDeep); canvas.drawPath(path, paint);
        buildPonytailPolygon(path, 0.78f, -shOffX * 0.25f, -shOffY * 0.22f); paint.setColor(colMain); canvas.drawPath(path, paint);

        float[] strandPos = {-0.66f, -0.40f, -0.15f, 0.12f, 0.38f, 0.64f};
        for (int s = 0; s < strandPos.length; s++) {
            path.reset();
            for (int i = 0; i < PONYTAIL_SAMPLES; i++) {
                float u = i / (float) (PONYTAIL_SAMPLES - 1);
                float lat = (strandPos[s] + (float) Math.sin(u * 6.5f + s * 1.15f) * 0.08f * (1f - u)) * ptHalfW[i];
                float sx = ptSpineX[i] + ptNormX[i] * lat, sy = ptSpineY[i] + ptNormY[i] * lat;
                if (i == 0) path.moveTo(sx, sy); else path.lineTo(sx, sy);
            }
            boolean isLightStrand = (s == 1 || s == 3 || s == 4);
            strokePaint.setColor(isLightStrand ? colBright : colOutline); strokePaint.setAlpha(isLightStrand ? 185 : 105);
            strokePaint.setStrokeWidth((isLightStrand ? 1.15f : 0.90f) * dp); canvas.drawPath(path, strokePaint);
        }
        path.reset();
        for (int i = 2; i <= 6; i++) {
            float sx = ptSpineX[i] - ptNormX[i] * (ptHalfW[i] * 0.18f), sy = ptSpineY[i] - ptNormY[i] * (ptHalfW[i] * 0.18f);
            if (i == 2) path.moveTo(sx, sy); else path.lineTo(sx, sy);
        }
        strokePaint.setColor(colBright); strokePaint.setAlpha(210); strokePaint.setStrokeWidth(2.1f * dp); canvas.drawPath(path, strokePaint);

        for (int side = -1; side <= 1; side += 2) {
            path.reset();
            path.moveTo(ptSpineX[12] + ptNormX[12] * (ptHalfW[12] * 0.55f * side), ptSpineY[12] + ptNormY[12] * (ptHalfW[12] * 0.55f * side));
            path.quadTo(ptSpineX[14] + ptNormX[14] * (ptHalfW[14] * 0.95f * side), ptSpineY[14] + ptNormY[14] * (ptHalfW[14] * 0.95f * side),
                    ptSpineX[16] + ptNormX[16] * (r * 0.11f * side), ptSpineY[16] + ptNormY[16] * (r * 0.11f * side));
            strokePaint.setColor(side < 0 ? colMain : colDeep); strokePaint.setAlpha(220); strokePaint.setStrokeWidth(1.25f * dp); canvas.drawPath(path, strokePaint);
        }
        buildPonytailPolygon(path, 1.0f, 0f, 0f);
        strokePaint.setColor(colOutline); strokePaint.setAlpha(185); strokePaint.setStrokeWidth(1.0f * dp); canvas.drawPath(path, strokePaint);
        strokePaint.setAlpha(255); paint.setAlpha(255);
    }

    private void buildPonytailPolygon(Path outPath, float widthScale, float offX, float offY) {
        outPath.reset();
        for (int i = 0; i < PONYTAIL_SAMPLES; i++) {
            float w = ptHalfW[i] * widthScale, x = ptSpineX[i] + ptNormX[i] * w + offX, y = ptSpineY[i] + ptNormY[i] * w + offY;
            if (i == 0) outPath.moveTo(x, y); else outPath.lineTo(x, y);
        }
        for (int i = PONYTAIL_SAMPLES - 1; i >= 0; i--) {
            float w = ptHalfW[i] * widthScale;
            outPath.lineTo(ptSpineX[i] - ptNormX[i] * w + offX, ptSpineY[i] - ptNormY[i] * w + offY);
        }
        outPath.close();
    }

    private void drawPlayerPonytailRibbon(Canvas canvas, float r, boolean isNight, boolean isSpaceMode, float starPhase) {
        float tieX = ptSpineX[0], tieY = ptSpineY[0];
        float baseAng = (float) Math.atan2(ptSpineY[2] - tieY, ptSpineX[2] - tieX);
        float midAng = (float) Math.atan2(ptSpineY[5] - ptSpineY[2], ptSpineX[5] - ptSpineX[2]);
        float bendDiff = (float) Math.atan2(Math.sin(midAng - baseAng), Math.cos(midAng - baseAng));
        float tailBend = Math.max(-0.55f, Math.min(0.55f, bendDiff * 0.65f));
        float flutter = (float) Math.sin(starPhase * (isSpaceMode ? 2.4f : 3.4f)) * 0.08f;

        int redOutline = 0xFF450A0A, redDeep = isNight ? 0xFF7F1D1D : 0xFF991B1B;
        int redMain = isNight ? 0xFFB91C1C : 0xFFDC2626, redSilk = isNight ? 0xFFEF4444 : 0xFFF87171;

        canvas.save(); canvas.translate(tieX, tieY); canvas.rotate((float) Math.toDegrees(baseAng));
        paint.setStyle(Paint.Style.FILL); paint.setAlpha(255); strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeWidth(0.95f * dp);

        float[] tailLens = {r * 0.62f, r * 0.50f}, sideDirs = {-1f, 1f};
        for (int k = 0; k < 2; k++) {
            float dir = sideDirs[k], tLen = tailLens[k];
            float curveY = (dir * r * 0.24f) + (tailBend + flutter * (k == 0 ? 1f : -0.8f)) * r * 0.42f;
            float wBase = r * 0.048f, wTip = r * 0.072f;
            path.reset();
            path.moveTo(r * 0.02f, dir * r * 0.04f - wBase); path.quadTo(tLen * 0.52f, curveY * 0.52f - wTip * 0.85f, tLen, curveY - wTip);
            path.lineTo(tLen - r * 0.075f, curveY); path.lineTo(tLen, curveY + wTip);
            path.quadTo(tLen * 0.52f, curveY * 0.52f + wTip * 0.85f, r * 0.02f, dir * r * 0.04f + wBase); path.close();
            paint.setColor(k == 0 ? redMain : redDeep); canvas.drawPath(path, paint);
            strokePaint.setColor(redOutline); canvas.drawPath(path, strokePaint);
            path.reset(); path.moveTo(r * 0.05f, dir * r * 0.04f); path.quadTo(tLen * 0.50f, curveY * 0.52f, tLen - r * 0.11f, curveY);
            strokePaint.setColor(redSilk); strokePaint.setAlpha(155); strokePaint.setStrokeWidth(0.85f * dp); canvas.drawPath(path, strokePaint);
            strokePaint.setAlpha(255); strokePaint.setStrokeWidth(0.95f * dp);
        }
        for (int side = -1; side <= 1; side += 2) {
            canvas.save(); canvas.rotate(side * 22f);
            path.reset(); path.moveTo(0f, 0f);
            path.cubicTo(-r * 0.10f, side * r * 0.24f, r * 0.16f, side * r * 0.30f, r * 0.18f, side * r * 0.16f);
            path.cubicTo(r * 0.18f, side * r * 0.07f, r * 0.08f, side * r * 0.02f, 0f, 0f); path.close();
            paint.setColor(redMain); canvas.drawPath(path, paint);
            paint.setColor(redDeep); canvas.drawOval(r * 0.01f, side > 0 ? r * 0.08f : -r * 0.18f, r * 0.12f, side > 0 ? r * 0.18f : -r * 0.08f, paint);
            strokePaint.setColor(redSilk); strokePaint.setAlpha(155); canvas.drawLine(-r * 0.02f, side * r * 0.12f, r * 0.12f, side * r * 0.21f, strokePaint);
            strokePaint.setAlpha(255); strokePaint.setColor(redOutline); canvas.drawPath(path, strokePaint);
            canvas.restore();
        }
        rect.set(-r * 0.06f, -r * 0.15f, r * 0.07f, r * 0.15f); paint.setColor(redDeep); canvas.drawRoundRect(rect, 2.2f * dp, 2.2f * dp, paint); strokePaint.setColor(redOutline); canvas.drawRoundRect(rect, 2.2f * dp, 2.2f * dp, strokePaint);
        rect.set(-r * 0.07f, -r * 0.085f, r * 0.08f, r * 0.085f); paint.setColor(redMain); canvas.drawRoundRect(rect, 2.6f * dp, 2.6f * dp, paint);
        paint.setColor(redSilk); canvas.drawOval(-r * 0.03f, -r * 0.05f, r * 0.045f, r * 0.015f, paint); strokePaint.setColor(redOutline); canvas.drawRoundRect(rect, 2.6f * dp, 2.6f * dp, strokePaint);
        canvas.restore(); paint.setStyle(Paint.Style.FILL);
    }

    private void drawFlowingPhysicsHair(Canvas canvas, HairPhysicsChain chain, float r, boolean isBlonde, boolean isNight, boolean isSpaceMode) {
        int colShadow = Color.argb(isSpaceMode ? 90 : 75, 10, 8, 16);
        int colDeep = isBlonde ? (isNight ? 0xFF9A6F22 : 0xFFC48A1E) : 0xFF4C1D95;
        int colMain = isBlonde ? (isNight ? 0xFFD6AC46 : 0xFFF5CA3C) : 0xFFC084FC;
        int colShine = isBlonde ? (isNight ? 0xFFF5E6B3 : 0xFFFEF9C3) : 0xFFBAE6FD;
        float[] sideOffsets = {0f, -r * 0.24f, r * 0.24f}, widthMults = {1.00f, 0.68f, 0.68f};

        for (int s = 0; s < 3; s++) {
            float off = sideOffsets[s], baseW = r * 0.44f * widthMults[s];
            for (int i = 0; i < HairPhysicsChain.NODES - 1; i++) {
                float x1 = chain.nx[i], y1 = chain.ny[i], x2 = chain.nx[i + 1], y2 = chain.ny[i + 1];
                float dx = x2 - x1, dy = y2 - y1, len = Math.max(0.001f, (float) Math.hypot(dx, dy));
                float px = -dy / len, py = dx / len, t1 = i / (float) (HairPhysicsChain.NODES - 1), taper = 1.0f - (t1 * 0.78f);
                float ax = x1 + px * (off * (1.0f - t1 * 0.45f)), ay = y1 + py * (off * (1.0f - t1 * 0.45f));
                float bx = x2 + px * (off * (1.0f - ((i + 1f) / (HairPhysicsChain.NODES - 1f)) * 0.45f)), by = y2 + py * (off * (1.0f - ((i + 1f) / (HairPhysicsChain.NODES - 1f)) * 0.45f));
                strokePaint.setColor(colShadow); strokePaint.setStrokeWidth(baseW * taper * 1.18f); canvas.drawLine(ax + 1.5f * dp, ay + 1.8f * dp, bx + 1.5f * dp, by + 1.8f * dp, strokePaint);
                strokePaint.setColor(colDeep); strokePaint.setStrokeWidth(baseW * taper); canvas.drawLine(ax, ay, bx, by, strokePaint);
                strokePaint.setColor(colMain); strokePaint.setStrokeWidth(baseW * taper * 0.72f); canvas.drawLine(ax, ay, bx, by, strokePaint);
                if (s == 0 || i < 3) { strokePaint.setColor(colShine); strokePaint.setStrokeWidth(Math.max(1.1f * dp, baseW * taper * 0.28f)); canvas.drawLine(ax, ay, bx, by, strokePaint); }
            }
        }
        strokePaint.setAlpha(255);
    }

    // =========================================================================
    // SPACE MODE (AMOLED) — ORGANIC FULL-SLEEVE EVA EXO-SUITS & HELMETS
    // =========================================================================
    private static final int[] SPACE_SUIT_MAIN  = { 0xFF4C0519, 0xFF3B0764, 0xFF1E293B, 0xFF064E3B, 0xFF27272A, 0xFF7C2D12, 0xFF1E1B4B, 0xFF0F766E, 0xFF3B0764, 0xFF4A044E };
    private static final int[] SPACE_SUIT_PLATE = { 0xFF881337, 0xFF581C87, 0xFF334155, 0xFF047857, 0xFF3F3F46, 0xFF9A3412, 0xFF312E81, 0xFF115E59, 0xFF6B21A8, 0xFF701A75 };
    private static final int[] SPACE_SUIT_TRIM  = { 0xFFF43F5E, 0xFFC084FC, 0xFFFB923C, 0xFF34D399, 0xFFEF4444, 0xFFF97316, 0xFF818CF8, 0xFF2DD4BF, 0xFF38BDF8, 0xFFFF2A85 };

    private void drawSpaceLowerAndTorso(Canvas canvas, float r, boolean isPlayer, boolean isFemale,
                                        int enemyType, int weaponType, float walkPhase,
                                        float recoilOffset, float slashPhase, boolean jetpackActive,
                                        float starPhase, GunDrawer gunDrawer) {
        int idx = Math.max(0, Math.min(9, enemyType));
        int suitMain = isPlayer ? (isFemale ? 0xFFF0F9FF : 0xFFE2E8F0) : SPACE_SUIT_MAIN[idx];
        int suitShade = isPlayer ? (isFemale ? 0xFF93C5FD : 0xFF94A3B8) : 0xFF0F172A;
        int suitPlate = isPlayer ? (isFemale ? 0xFFBAE6FD : 0xFFCBD5E1) : SPACE_SUIT_PLATE[idx];
        int suitTrim = isPlayer ? (isFemale ? 0xFF0EA5E9 : 0xFF0284C7) : SPACE_SUIT_TRIM[idx];
        int outline = 0xFF020617;
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.15f * dp); paint.setStyle(Paint.Style.FILL); paint.setAlpha(255);

        float shoulderW = isFemale ? 0.90f : (isPlayer ? 1.10f : (enemyType == Thrive2ndActivity.ENEMY_ROCKET_HEAVY ? 1.22f : 1.04f));
        float stride = (float) Math.sin(walkPhase) * (r * 0.28f);
        drawRealisticBootAndLeg(canvas, stride, -r * 0.48f * shoulderW, r, isFemale, 0xFF334155, 0xFF0F172A, 0xFF475569, outline);
        drawRealisticBootAndLeg(canvas, -stride, r * 0.48f * shoulderW, r, isFemale, 0xFF334155, 0xFF0F172A, 0xFF475569, outline);

        float jpW = isFemale ? 0.62f : 0.76f;
        for (int side = -1; side <= 1; side += 2) {
            float y0 = side > 0 ? r * 0.14f : -r * jpW, y1 = side > 0 ? r * jpW : -r * 0.14f;
            paint.setAlpha(255); paint.setShader(new LinearGradient(-r * 1.14f, y0, -r * 0.34f, y1, 0xFF1E293B, 0xFF64748B, Shader.TileMode.CLAMP));
            rect.set(-r * 1.12f, y0, -r * 0.34f, y1); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, paint); paint.setShader(null); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, strokePaint);
        }
        paint.setColor(suitTrim); rect.set(-r * 0.96f, -r * 0.24f, -r * 0.42f, r * 0.24f); canvas.drawRoundRect(rect, 3.5f * dp, 3.5f * dp, paint); canvas.drawRoundRect(rect, 3.5f * dp, 3.5f * dp, strokePaint);

        if (jetpackActive) {
            float flameLen = r * (1.62f + (float) Math.sin(starPhase * 6.5f) * 0.24f);
            for (int side = -1; side <= 1; side += 2) {
                float ny = side * r * (jpW * 0.58f);
                paint.setAlpha(255); paint.setShader(new LinearGradient(-r * 1.12f, ny, -flameLen, ny, Color.WHITE, isPlayer ? Color.argb(0, 56, 189, 248) : Color.argb(0, 251, 146, 60), Shader.TileMode.CLAMP));
                path.reset(); path.moveTo(-r * 1.12f, ny - r * 0.15f); path.lineTo(-flameLen, ny); path.lineTo(-r * 1.12f, ny + r * 0.15f); path.close(); canvas.drawPath(path, paint);
            }
            paint.setShader(null); paint.setAlpha(255);
        }

        if (isFemale) {
            path.reset(); path.moveTo(-r * 0.42f, -r * 0.56f); path.cubicTo(-r * 0.18f, -r * 0.46f, 0f, -r * 0.80f, r * 0.34f, -r * 0.70f);
            path.quadTo(r * 0.60f, 0f, r * 0.34f, r * 0.70f); path.cubicTo(0f, r * 0.80f, -r * 0.18f, r * 0.46f, -r * 0.42f, r * 0.56f);
            path.quadTo(-r * 0.52f, 0f, -r * 0.42f, -r * 0.56f); path.close();
            paint.setAlpha(255); paint.setShader(new LinearGradient(-r * 0.44f, -r * 0.76f, r * 0.52f, r * 0.76f, new int[]{suitShade, Color.WHITE, suitMain, suitShade}, new float[]{0f, 0.35f, 0.70f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null); canvas.drawPath(path, strokePaint);
            paint.setColor(suitTrim); rect.set(-r * 0.22f, -r * 0.44f, -r * 0.08f, r * 0.44f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
            paint.setColor(suitPlate); canvas.drawOval(r * 0.04f, -r * 0.48f, r * 0.48f, r * 0.48f, paint);
        } else {
            float tw = r * 0.46f, th = r * 0.92f * shoulderW;
            path.reset(); path.moveTo(-tw * 0.88f, -th * 0.70f); path.cubicTo(-tw * 0.30f, -th * 1.02f, tw * 0.52f, -th * 1.00f, tw * 0.88f, -th * 0.60f);
            path.quadTo(tw * 1.08f, 0f, tw * 0.88f, th * 0.60f); path.cubicTo(tw * 0.52f, th * 1.00f, -tw * 0.30f, th * 1.02f, -tw * 0.88f, th * 0.70f);
            path.quadTo(-tw * 1.04f, 0f, -tw * 0.88f, -th * 0.70f); path.close();
            paint.setAlpha(255); paint.setShader(new LinearGradient(-tw, -th, tw, th, new int[]{suitShade, isPlayer ? Color.WHITE : suitPlate, suitMain, suitShade}, new float[]{0f, 0.34f, 0.68f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null); canvas.drawPath(path, strokePaint);
            paint.setColor(suitPlate); rect.set(-tw * 0.60f, -th * 0.62f, tw * 0.80f, th * 0.62f); canvas.drawRoundRect(rect, 5f * dp, 5f * dp, paint);
            paint.setColor(suitTrim); rect.set(tw * 0.22f, -r * 0.24f, tw * 0.64f, r * 0.24f); canvas.drawRoundRect(rect, 2f * dp, 2f * dp, paint);
        }

        float armHalfW = r * (isFemale ? 0.172f : 0.195f), shX = -r * 0.03f, shY = isFemale ? (r * 0.56f) : (r * 0.74f * shoulderW);
        int gloveCol = 0xFFCBD5E1;
        boolean isPistol = (weaponType == Thrive2ndActivity.WEAPON_EAGLE || weaponType == ThriveRealWeaponPack.WEAPON_REVOLVER);
        boolean isShoulderLauncher = (weaponType == Thrive2ndActivity.WEAPON_ROCKET || weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN || weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH);

        if (weaponType == Thrive2ndActivity.WEAPON_KNIFE || weaponType == ThriveRealWeaponPack.WEAPON_KATANA) {
            boolean isKatana = (weaponType == ThriveRealWeaponPack.WEAPON_KATANA);
            float swingDeg = (float) Math.sin(slashPhase * Math.PI) * (isKatana ? -95f : -65f) + (isKatana ? 22f : 0f);
            drawOrganicHumanArm(canvas, shX, -shY, r * 0.34f, -shY * 1.30f, r * 0.78f, -shY * 0.74f,
                    armHalfW, suitMain, suitShade, Color.WHITE, suitMain, suitShade, Color.WHITE, gloveCol, SLEEVE_FULL, isFemale, outline, outline, false, true);
            canvas.save(); canvas.translate(r * 0.06f, shY * 0.90f); canvas.rotate(swingDeg);
            drawOrganicHumanArm(canvas, -r * 0.12f, 0f, r * 0.34f, r * 0.22f, r * 0.78f, r * 0.02f,
                    armHalfW, suitMain, suitShade, Color.WHITE, suitMain, suitShade, Color.WHITE, gloveCol, SLEEVE_FULL, isFemale, outline, outline, false, true);
            paint.setColor(0xFF38BDF8); rect.set(r * 0.86f, -r * (isKatana ? 0.34f : 0.26f), r * 0.99f, r * (isKatana ? 0.34f : 0.26f)); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
            path.reset();
            if (isKatana) { path.moveTo(r * 0.99f, -r * 0.13f); path.quadTo(r * 2.15f, -r * 0.26f, r * 3.15f, -r * 0.45f); path.lineTo(r * 2.95f, -r * 0.08f); path.quadTo(r * 2.00f, r * 0.08f, r * 0.99f, r * 0.12f); }
            else { path.moveTo(r * 0.99f, -r * 0.17f); path.lineTo(r * 2.05f, -r * 0.04f); path.lineTo(r * 1.72f, r * 0.21f); path.lineTo(r * 0.99f, r * 0.17f); }
            path.close(); paint.setColor(0xFFE0F2FE); canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
            canvas.restore();
        } else if (ThriveLegendWeaponPack.isLegendMeleeWeapon(weaponType)) {
            float swingDeg = (weaponType == ThriveLegendWeaponPack.WEAPON_URUMI)
                    ? (slashPhase > 0.03f ? (ThriveLegendWeaponPack.urumiSwingDir * (72f - (1.0f - slashPhase) * 158f)) : ((float) Math.sin(starPhase * 2.4f) * 12f))
                    : ((float) Math.sin(slashPhase * Math.PI) * (weaponType == ThriveLegendWeaponPack.WEAPON_HAMMER ? -75f : -100f) + 24f);
            drawOrganicHumanArm(canvas, shX, -shY, r * 0.34f, -shY * 1.30f, r * 0.78f, -shY * 0.74f,
                    armHalfW, suitMain, suitShade, Color.WHITE, suitMain, suitShade, Color.WHITE, gloveCol, SLEEVE_FULL, isFemale, outline, outline, false, true);
            canvas.save(); canvas.translate(r * 0.06f, shY * 0.90f); canvas.rotate(swingDeg);
            drawOrganicHumanArm(canvas, -r * 0.12f, 0f, r * 0.34f, r * 0.22f, r * 0.78f, r * 0.02f,
                    armHalfW, suitMain, suitShade, Color.WHITE, suitMain, suitShade, Color.WHITE, gloveCol, SLEEVE_FULL, isFemale, outline, outline, false, true);
            ThriveLegendWeaponPack.drawTopDownMelee(canvas, r, dp, weaponType, slashPhase, starPhase, paint, strokePaint, path, rect);
            canvas.restore();
        } else if (weaponType == ThriveWeaponPack.WEAPON_DUAL_SMG) {
            float gunX = r * 0.66f - recoilOffset;
            for (int side = -1; side <= 1; side += 2) {
                float armY = r * 0.54f * side;
                drawOrganicHumanArm(canvas, shX, shY * side, r * 0.38f, (shY + r * 0.16f) * side, gunX + r * 0.22f, armY + side * r * 0.04f,
                        armHalfW, suitMain, suitShade, Color.WHITE, suitMain, suitShade, Color.WHITE, gloveCol, SLEEVE_FULL, isFemale, outline, outline, false, false);
                drawAlignedHand(canvas, gunX + r * 0.22f, armY + side * r * 0.04f, 0f, armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline, side < 0);
            }
            drawSpacePauldrons(canvas, r, shoulderW, suitTrim, outline);
            for (int side = -1; side <= 1; side += 2) if (gunDrawer != null) gunDrawer.drawGun(canvas, gunX, r * 0.54f * side, r, isPlayer, weaponType);
            return;
        } else if (isPistol) {
            float gunX = r * 0.78f - recoilOffset, gunY = r * 0.14f;
            float rHandX = gunX + r * 0.20f, rHandY = gunY + r * 0.07f, lHandX = gunX + r * 0.28f, lHandY = gunY - r * 0.07f;
            float lElbX = r * 0.44f, lElbY = -shY * 0.94f, rElbX = r * 0.42f, rElbY = shY * 0.94f;
            drawOrganicHumanArm(canvas, shX, -shY, lElbX, lElbY, lHandX, lHandY, armHalfW, suitMain, suitShade, Color.WHITE, suitMain, suitShade, Color.WHITE, gloveCol, SLEEVE_FULL, isFemale, outline, outline, false, false);
            drawOrganicHumanArm(canvas, shX, shY, rElbX, rElbY, rHandX, rHandY, armHalfW, suitMain, suitShade, Color.WHITE, suitMain, suitShade, Color.WHITE, gloveCol, SLEEVE_FULL, isFemale, outline, outline, false, false);
            drawSpacePauldrons(canvas, r, shoulderW, suitTrim, outline);
            drawAlignedHand(canvas, lHandX, lHandY, (float) Math.toDegrees(Math.atan2(lHandY - lElbY, lHandX - lElbX)), armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline, true);
            drawAlignedHand(canvas, rHandX, rHandY, (float) Math.toDegrees(Math.atan2(rHandY - rElbY, rHandX - rElbX)), armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline, false);
            if (gunDrawer != null) gunDrawer.drawGun(canvas, gunX, gunY, r, isPlayer, weaponType);
            return;
        } else {
            float gunX = (isShoulderLauncher ? (r * 0.16f) : (r * 0.48f)) - recoilOffset, gunY = isShoulderLauncher ? (r * 0.52f) : (r * 0.30f);
            float rHandX = isShoulderLauncher ? (gunX + r * 0.56f) : (gunX + r * 0.28f), rHandY = gunY + r * 0.08f;
            float lHandX = isShoulderLauncher ? (gunX + r * 1.12f) : (gunX + r * 0.90f), lHandY = gunY - r * 0.07f;
            float lElbX = r * 0.50f, lElbY = -shY * 0.92f, rElbX = r * 0.32f, rElbY = shY * 1.10f;
            drawOrganicHumanArm(canvas, shX, -shY, lElbX, lElbY, lHandX, lHandY, armHalfW, suitMain, suitShade, Color.WHITE, suitMain, suitShade, Color.WHITE, gloveCol, SLEEVE_FULL, isFemale, outline, outline, false, false);
            drawOrganicHumanArm(canvas, shX, shY, rElbX, rElbY, rHandX, rHandY, armHalfW, suitMain, suitShade, Color.WHITE, suitMain, suitShade, Color.WHITE, gloveCol, SLEEVE_FULL, isFemale, outline, outline, false, false);
            drawSpacePauldrons(canvas, r, shoulderW, suitTrim, outline);
            drawAlignedHand(canvas, lHandX, lHandY, (float) Math.toDegrees(Math.atan2(lHandY - lElbY, lHandX - lElbX)), armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline, true);
            drawAlignedHand(canvas, rHandX, rHandY, (float) Math.toDegrees(Math.atan2(rHandY - rElbY, rHandX - rElbX)), armHalfW, suitMain, Color.WHITE, gloveCol, false, isFemale, outline, false);
            if (gunDrawer != null) gunDrawer.drawGun(canvas, gunX, gunY, r, isPlayer, weaponType);
            return;
        }
        drawSpacePauldrons(canvas, r, shoulderW, suitTrim, outline);
    }

    private void drawSpacePauldrons(Canvas canvas, float r, float shoulderW, int suitTrim, int outline) {
        paint.setAlpha(255);
        for (int side = -1; side <= 1; side += 2) {
            float sy = side * r * 0.74f * shoulderW;
            paint.setShader(new RadialGradient(r * 0.04f, sy - side * r * 0.06f, r * 0.34f,
                    new int[]{Color.argb(255, Math.min(255, Color.red(suitTrim) + 60), Math.min(255, Color.green(suitTrim) + 60), Math.min(255, Color.blue(suitTrim) + 60)), suitTrim, outline},
                    new float[]{0f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawOval(-r * 0.30f, sy - r * 0.22f * shoulderW, r * 0.26f, sy + r * 0.22f * shoulderW, paint);
            paint.setShader(null); strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.1f * dp);
            canvas.drawOval(-r * 0.30f, sy - r * 0.22f * shoulderW, r * 0.26f, sy + r * 0.22f * shoulderW, strokePaint);
        }
    }

    private void drawSpaceHeadAndHelmet(Canvas canvas, float r, boolean isPlayer, boolean isFemale, int enemyType) {
        int idx = Math.max(0, Math.min(9, enemyType)), outline = 0xFF020617;
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.25f * dp); paint.setStyle(Paint.Style.FILL); paint.setAlpha(255);

        paint.setShader(new RadialGradient(-r * 0.10f, r * 0.08f, r * 0.90f, new int[]{Color.argb(135, 0, 0, 0), Color.TRANSPARENT}, new float[]{0.4f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(-r * 0.10f, r * 0.08f, r * 0.90f, paint); paint.setShader(null); paint.setAlpha(255);

        paint.setShader(new LinearGradient(-r * 0.72f, -r * 0.72f, r * 0.72f, r * 0.72f, 0xFF94A3B8, 0xFF334155, Shader.TileMode.CLAMP));
        canvas.drawCircle(0f, 0f, r * 0.72f, paint); paint.setShader(null); canvas.drawCircle(0f, 0f, r * 0.72f, strokePaint);

        if (isFemale) {
            int shellCol = isPlayer ? 0xFFF0F9FF : SPACE_SUIT_PLATE[idx];
            paint.setShader(new RadialGradient(r * 0.16f, -r * 0.18f, r * 0.78f, new int[]{Color.WHITE, shellCol, 0xFF64748B}, new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(0f, 0f, r * 0.65f, paint); paint.setShader(null); canvas.drawCircle(0f, 0f, r * 0.65f, strokePaint);
            paint.setColor(isPlayer ? 0xFFF4C83D : 0xFFC084FC); canvas.drawOval(-r * 0.52f, -r * 0.46f, r * 0.30f, r * 0.46f, paint);
            paint.setShader(new LinearGradient(r * 0.08f, -r * 0.46f, r * 0.62f, r * 0.46f, isPlayer ? 0xD87DD3FC : 0xD8D8B4FE, isPlayer ? 0xCC0369A1 : 0xCC581C87, Shader.TileMode.CLAMP));
            rect.set(r * 0.06f, -r * 0.46f, r * 0.62f, r * 0.46f); canvas.drawRoundRect(rect, r * 0.34f, r * 0.34f, paint); paint.setShader(null); canvas.drawRoundRect(rect, r * 0.34f, r * 0.34f, strokePaint);
            strokePaint.setColor(Color.argb(225, 255, 255, 255)); strokePaint.setStrokeWidth(1.8f * dp); canvas.drawArc(r * 0.12f, -r * 0.38f, r * 0.56f, r * 0.38f, -68f, 52f, false, strokePaint);
        } else {
            int helmMid = isPlayer ? 0xFFE2E8F0 : SPACE_SUIT_PLATE[idx], visorBright = isPlayer ? 0xFF38BDF8 : SPACE_SUIT_TRIM[idx], visorDeep = isPlayer ? 0xFF0C4A6E : 0xFF0F172A;
            paint.setShader(new RadialGradient(r * 0.18f, -r * 0.18f, r * 0.80f, new int[]{Color.WHITE, helmMid, 0xFF475569}, new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(0f, 0f, r * 0.66f, paint); paint.setShader(null); canvas.drawCircle(0f, 0f, r * 0.66f, strokePaint);
            paint.setShader(new LinearGradient(r * 0.04f, -r * 0.50f, r * 0.64f, r * 0.50f, new int[]{visorBright, visorDeep, visorBright}, new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
            rect.set(r * 0.04f, -r * 0.49f, r * 0.63f, r * 0.49f); canvas.drawRoundRect(rect, r * 0.36f, r * 0.36f, paint); paint.setShader(null); canvas.drawRoundRect(rect, r * 0.36f, r * 0.36f, strokePaint);
            strokePaint.setColor(Color.argb(230, 255, 255, 255)); strokePaint.setStrokeWidth(2.0f * dp); canvas.drawArc(r * 0.10f, -r * 0.40f, r * 0.58f, r * 0.40f, -72f, 56f, false, strokePaint);
        }
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.25f * dp);
    }

    // =========================================================================
    // NEW APEX ENEMY: "DWELLER" (STAGE 0: CUTE RED HOODIE -> STAGE 1: MORPH ->
    // STAGE 2: 2X SIZE HORNED DEMONIC MAN / WOMAN WIELDING ANY STOLEN WEAPON)
    // =========================================================================
    public void drawDwellerCharacter(Canvas canvas, float cx, float cy, float r, float angleRad,
                                     boolean isFemale, int dwellerState, float transformProgress,
                                     int weaponType, float walkPhase, float recoilOffset, float slashPhase,
                                     boolean isSpaceMode, boolean isMoonlightMode, float starPhase,
                                     HairPhysicsChain hairChain, GunDrawer gunDrawer) {
        float deg = (float) Math.toDegrees(angleRad);

        // PASS 1: GROUND SHADOW, TRANSFORMATION AURA, BODY, ARMS & WEAPON
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(deg);
        paint.setAlpha(255); strokePaint.setAlpha(255);

        if (dwellerState == 0) {
            // Cute soft shadow + cozy red hoodie body (unarmed)
            if (!isSpaceMode) {
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(new RadialGradient(-r * 0.05f, r * 0.05f, r * 1.15f,
                        new int[]{Color.argb(95, 10, 12, 16), Color.TRANSPARENT}, new float[]{0.35f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawOval(-r * 1.05f, -r * 1.10f, r * 1.02f, r * 1.16f, paint);
                paint.setShader(null); paint.setAlpha(255);
            }
            drawDwellerCuteHoodieBody(canvas, r, isFemale, walkPhase, starPhase, isMoonlightMode);
        } else {
            // Stage 1 (Transforming) or Stage 2 (True 2x Terrifying Demon Form)
            float auraPulse = 0.76f + 0.24f * (float) Math.sin(starPhase * (dwellerState == 1 ? 13f : 5.0f));
            float auraR = r * (dwellerState == 1 ? 2.10f : 1.78f);

            // 1. Heavy Abyssal Ground Dread Shadow + Pulsing Hellfire Mist
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(-r * 0.08f, r * 0.08f, auraR,
                    new int[]{Color.argb((int) (180 * auraPulse), 10, 2, 6),
                            Color.argb((int) ((dwellerState == 1 ? 165 : 105) * auraPulse), 195, 16, 28),
                            Color.argb((int) ((dwellerState == 1 ? 80 : 42) * auraPulse), 75, 6, 18),
                            Color.TRANSPARENT},
                    new float[]{0.18f, 0.46f, 0.76f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(-r * 0.08f, r * 0.08f, auraR, paint);
            paint.setShader(null); paint.setAlpha(255);

            // 2. Slowly Rotating Demonic Summoning Sigil Ring beneath the Demon's feet
            canvas.save();
            canvas.rotate((starPhase * (dwellerState == 1 ? 48f : 18f)) % 360f);
            float sigilR = r * (dwellerState == 1 ? (1.28f + 0.34f * (1f - transformProgress)) : 1.32f);
            int sigAlpha = (int) ((dwellerState == 1 ? 215 : 115) * auraPulse);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setColor(Color.argb(sigAlpha, 255, 42, 54));
            strokePaint.setStrokeWidth((dwellerState == 1 ? 2.4f : 1.45f) * dp);
            canvas.drawCircle(0f, 0f, sigilR, strokePaint);
            strokePaint.setColor(Color.argb((int) (sigAlpha * 0.65f), 255, 115, 36));
            strokePaint.setStrokeWidth(1.0f * dp);
            canvas.drawCircle(0f, 0f, sigilR * 0.86f, strokePaint);
            // Twin inverted rune triangles inside the dread ring
            for (int tri = 0; tri < 2; tri++) {
                path.reset();
                for (int k = 0; k < 3; k++) {
                    double a = (tri * Math.PI / 3.0) + k * (Math.PI * 2.0 / 3.0);
                    float vx = (float) Math.cos(a) * sigilR * 0.96f;
                    float vy = (float) Math.sin(a) * sigilR * 0.96f;
                    if (k == 0) path.moveTo(vx, vy); else path.lineTo(vx, vy);
                }
                path.close();
                canvas.drawPath(path, strokePaint);
            }
            canvas.restore();
            strokePaint.setAlpha(255);

            drawDwellerDemonBody(canvas, r, isFemale, dwellerState, transformProgress, weaponType,
                    walkPhase, recoilOffset, slashPhase, isSpaceMode, isMoonlightMode, starPhase, gunDrawer);
        }
        canvas.restore();

        // PASS 2: FLOWING CRIMSON-BLACK DEMONIC HAIR (FEMALE DWELLER TRUE FORM)
        if (dwellerState >= 1 && isFemale && hairChain != null && hairChain.initialized) {
            drawDwellerDemonHair(canvas, hairChain, r, isSpaceMode);
        }

        // PASS 3: CUTE RED HOOD OR HORNED DEVIL HEAD
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(deg);
        paint.setAlpha(255); strokePaint.setAlpha(255);
        if (dwellerState == 0) {
            drawDwellerCuteHoodHead(canvas, r, isFemale, isMoonlightMode);
        } else {
            float hornGrow = (dwellerState == 1) ? Math.max(0.15f, transformProgress) : 1.0f;
            drawDwellerDevilHeadAndHorns(canvas, r, isFemale, hornGrow, starPhase, isSpaceMode);
        }
        canvas.restore();
    }

    private void drawDwellerCuteHoodieBody(Canvas canvas, float r, boolean isFemale,
                                           float walkPhase, float starPhase, boolean isNight) {
        int outline = isNight ? 0xFF14090C : 0xFF2B1014;
        int redMain = isNight ? 0xFFC81E2B : 0xFFE11D48;
        int redLit  = isNight ? 0xFFEF4444 : 0xFFFB7185;
        int redDark = isNight ? 0xFF7F1D1D : 0xFF9F1239;
        int skinCol = isNight ? 0xFFD9AE92 : 0xFFF7CEB4;
        int skinLit = isNight ? 0xFFEDCCB6 : 0xFFFFE4D1;

        float stride = (float) Math.sin(walkPhase) * (r * 0.28f);
        float hipSpread = isFemale ? (r * 0.36f) : (r * 0.44f);
        drawRealisticBootAndLeg(canvas, stride, -hipSpread, r, isFemale, 0xFF1E293B, 0xFF0F172A, 0xFFF8FAFC, outline);
        drawRealisticBootAndLeg(canvas, -stride, hipSpread, r, isFemale, 0xFF1E293B, 0xFF0F172A, 0xFFF8FAFC, outline);

        // Cozy oversized rounded red hoodie torso
        float tw = r * (isFemale ? 0.54f : 0.58f);
        float th = r * (isFemale ? 0.78f : 0.86f);
        path.reset();
        path.moveTo(-tw * 0.90f, -th * 0.72f);
        path.cubicTo(-tw * 0.35f, -th * 1.04f, tw * 0.55f, -th * 1.00f, tw * 0.88f, -th * 0.62f);
        path.quadTo(tw * 1.04f, 0f, tw * 0.88f, th * 0.62f);
        path.cubicTo(tw * 0.55f, th * 1.00f, -tw * 0.35f, th * 1.04f, -tw * 0.90f, th * 0.72f);
        path.quadTo(-tw * 1.06f, 0f, -tw * 0.90f, -th * 0.72f);
        path.close();

        paint.setStyle(Paint.Style.FILL); paint.setAlpha(255);
        paint.setShader(new LinearGradient(-tw, -th, tw, th,
                new int[]{redDark, redLit, redMain, redDark}, new float[]{0f, 0.34f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.1f * dp); canvas.drawPath(path, strokePaint);

        // Cozy front kangaroo pocket seam & soft fabric folds
        strokePaint.setColor(redDark); strokePaint.setStrokeWidth(1.0f * dp);
        canvas.drawArc(tw * 0.10f, -th * 0.45f, tw * 0.92f, th * 0.45f, -55f, 110f, false, strokePaint);

        // Relaxed swinging cute hoodie sleeves + tiny bare hands peeking from white cuffs
        float armSwing = (float) Math.sin(walkPhase) * (r * 0.22f);
        float armW = r * 0.175f;
        for (int side = -1; side <= 1; side += 2) {
            float swing = (side < 0 ? armSwing : -armSwing);
            float sx = -r * 0.04f, sy = side * (th * 0.80f);
            float ex = r * 0.28f + swing * 0.5f, ey = side * (th * 0.98f);
            float wx = r * 0.60f + swing, wy = side * (th * 0.72f);
            drawOrganicHumanArm(canvas, sx, sy, ex, ey, wx, wy,
                    armW, skinCol, 0xFFB88868, skinLit, redMain, redDark, redLit, skinCol,
                    SLEEVE_FULL, isFemale, outline, outline, false, false);
            // White ribbed hoodie cuff + cute small bare hand
            paint.setColor(0xFFF8FAFC);
            canvas.drawCircle(wx - r * 0.05f, wy, armW * 0.82f, paint);
            paint.setColor(skinCol);
            canvas.drawCircle(wx + r * 0.08f, wy, armW * 0.72f, paint);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(0.9f * dp);
            canvas.drawCircle(wx + r * 0.08f, wy, armW * 0.72f, strokePaint);
        }

        // Cute white hoodie drawstrings dangling gently at the front collar
        float sway = (float) Math.sin(starPhase * 2.5f) * (r * 0.04f);
        strokePaint.setColor(0xFFF8FAFC); strokePaint.setStrokeWidth(1.5f * dp);
        canvas.drawLine(r * 0.34f, -r * 0.16f, r * 0.68f, -r * 0.20f + sway, strokePaint);
        canvas.drawLine(r * 0.34f, r * 0.16f, r * 0.68f, r * 0.20f - sway, strokePaint);
        paint.setColor(0xFFE2E8F0);
        canvas.drawCircle(r * 0.69f, -r * 0.20f + sway, 1.8f * dp, paint);
        canvas.drawCircle(r * 0.69f, r * 0.20f - sway, 1.8f * dp, paint);
    }

    private void drawDwellerCuteHoodHead(Canvas canvas, float r, boolean isFemale, boolean isNight) {
        int outline = isNight ? 0xFF14090C : 0xFF2B1014;
        int redMain = isNight ? 0xFFC81E2B : 0xFFE11D48;
        int redLit  = isNight ? 0xFFEF4444 : 0xFFFB7185;
        int redDark = isNight ? 0xFF7F1D1D : 0xFF9F1239;
        int skinCol = isNight ? 0xFFD9AE92 : 0xFFF7CEB4;
        int skinLit = isNight ? 0xFFEDCCB6 : 0xFFFFE4D1;
        float headR = r * 0.62f;

        // Soft cast shadow under hood
        paint.setShader(new RadialGradient(-headR * 0.10f, headR * 0.08f, headR * 1.24f,
                new int[]{Color.argb(95, 20, 4, 8), Color.TRANSPARENT}, new float[]{0.38f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(-headR * 0.10f, headR * 0.08f, headR * 1.24f, paint);
        paint.setShader(null); paint.setAlpha(255);

        // Cute tiny bear/cat hood ears on the red hoodie (makes the harmless disguise extra cute!)
        for (int side = -1; side <= 1; side += 2) {
            paint.setColor(redMain);
            canvas.drawCircle(-headR * 0.30f, side * headR * 0.84f, headR * 0.28f, paint);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.1f * dp);
            canvas.drawCircle(-headR * 0.30f, side * headR * 0.84f, headR * 0.28f, strokePaint);
            paint.setColor(0xFFFDA4AF);
            canvas.drawCircle(-headR * 0.26f, side * headR * 0.82f, headR * 0.14f, paint);
        }

        // Cute warm face peeking out from front of the hood
        paint.setShader(new RadialGradient(headR * 0.45f, 0f, headR * 0.72f,
                new int[]{skinLit, skinCol}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawOval(headR * 0.05f, -headR * 0.68f, headR * 0.98f, headR * 0.68f, paint);
        paint.setShader(null);
        // Rosy cheeks + cute wide eyes
        paint.setColor(Color.argb(75, 244, 63, 94));
        canvas.drawCircle(headR * 0.64f, -headR * 0.40f, headR * 0.15f, paint);
        canvas.drawCircle(headR * 0.64f, headR * 0.40f, headR * 0.15f, paint);
        paint.setAlpha(255);
        paint.setColor(0xFF18181B);
        canvas.drawCircle(headR * 0.74f, -headR * 0.24f, headR * 0.11f, paint);
        canvas.drawCircle(headR * 0.74f, headR * 0.24f, headR * 0.11f, paint);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(headR * 0.77f, -headR * 0.27f, headR * 0.045f, paint);
        canvas.drawCircle(headR * 0.77f, headR * 0.21f, headR * 0.045f, paint);
        if (isFemale) {
            strokePaint.setColor(0xFF18181B); strokePaint.setStrokeWidth(1.0f * dp);
            canvas.drawLine(headR * 0.76f, -headR * 0.34f, headR * 0.84f, -headR * 0.42f, strokePaint);
            canvas.drawLine(headR * 0.76f, headR * 0.34f, headR * 0.84f, headR * 0.42f, strokePaint);
        }

        // Plush sculpted red hood enveloping back, top & sides of head
        path.reset();
        path.moveTo(headR * 0.56f, -headR * 0.68f);
        path.cubicTo(headR * 0.15f, -headR * 1.12f, -headR * 1.05f, -headR * 1.02f, -headR * 1.12f, 0f);
        path.cubicTo(-headR * 1.05f, headR * 1.02f, headR * 0.15f, headR * 1.12f, headR * 0.56f, headR * 0.68f);
        path.quadTo(headR * 0.36f, 0f, headR * 0.56f, -headR * 0.68f);
        path.close();

        paint.setShader(new RadialGradient(-headR * 0.15f, -headR * 0.22f, headR * 1.25f,
                new int[]{redLit, redMain, redDark}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        // Center hood seam line
        strokePaint.setColor(redDark); strokePaint.setStrokeWidth(1.1f * dp);
        canvas.drawLine(-headR * 1.06f, 0f, headR * 0.44f, 0f, strokePaint);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.25f * dp);
        canvas.drawPath(path, strokePaint);
    }

    private void drawDwellerDemonBody(Canvas canvas, float r, boolean isFemale, int dwellerState,
                                      float transformProgress, int weaponType, float walkPhase,
                                      float recoilOffset, float slashPhase, boolean isSpaceMode,
                                      boolean isNight, float starPhase, GunDrawer gunDrawer) {
        int outline    = 0xFF070206;
        int armorDark  = 0xFF12060B;
        int armorMid   = 0xFF280C15;
        int armorLit   = 0xFF4F1624;
        int skinBase   = isFemale ? 0xFF8C2A32 : 0xFF6B181E; // Deep scarred demonic crimson flesh
        int skinLit    = isFemale ? 0xFFC24A50 : 0xFFA32A2E;
        int skinShade  = isFemale ? 0xFF3D0C14 : 0xFF29060A;
        int lavaCore   = 0xFFFF5A1F;
        int glowRed    = 0xFFFF2438;
        int boneLit    = 0xFFE8D5BE;
        int boneDark   = 0xFF6E5346;

        float strideSin = (float) Math.sin(walkPhase);
        float stride = strideSin * (r * 0.30f);
        float shoulderW = isFemale ? 0.92f : 1.18f;
        float hipSpread = isFemale ? (r * 0.36f) : (r * 0.50f);
        float unfurl = (dwellerState == 1) ? Math.max(0.20f, transformProgress) : 1.0f;
        float lavaPulse = 0.72f + 0.28f * (float) Math.sin(starPhase * 6.0f);

        // 1. Armored Cloven Demon Legs / Greaves
        drawRealisticBootAndLeg(canvas, stride, -hipSpread, r, isFemale, armorMid, armorDark, 0xFF0A0307, outline);
        drawRealisticBootAndLeg(canvas, -stride, hipSpread, r, isFemale, armorMid, armorDark, 0xFF0A0307, outline);

        // Menacing heavy breathing + predatory stride twist
        float breath = (float) Math.sin(starPhase * 2.4f) * (r * 0.025f);
        canvas.save();
        canvas.rotate(strideSin * 2.8f);

        // 2. TORN DEMON BAT-WINGS & BARBED WHIPPING DEVIL TAIL (Unfurls during transformation!)
        drawDwellerDemonWingsAndTail(canvas, r, isFemale, unfurl, walkPhase, starPhase, lavaPulse, isSpaceMode);

        // 3. Sculpted Terrifying Demon Torso (Hulking Volcanic Male Lord vs. Fierce Abyssal Demoness)
        if (isFemale) {
            // Contoured crimson-scarred Demoness body + jagged bone-ribbed obsidian corset
            path.reset();
            path.moveTo(-r * 0.46f, -r * 0.36f);
            path.cubicTo(-r * 0.48f, -r * 0.60f, -r * 0.14f, -r * 0.50f, r * 0.04f, -r * 0.68f);
            path.cubicTo(r * 0.34f, -r * 0.76f, r * 0.66f, -r * 0.56f, r * 0.68f, -r * 0.24f);
            path.quadTo(r * 0.64f + breath, 0f, r * 0.68f, r * 0.24f);
            path.cubicTo(r * 0.66f, r * 0.56f, r * 0.34f, r * 0.76f, r * 0.04f, r * 0.68f);
            path.cubicTo(-r * 0.14f, r * 0.50f, -r * 0.48f, r * 0.60f, -r * 0.46f, r * 0.36f);
            path.quadTo(-r * 0.56f, 0f, -r * 0.46f, -r * 0.36f);
            path.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(-r * 0.50f, -r * 0.72f, r * 0.68f, r * 0.72f,
                    new int[]{skinShade, skinLit, skinBase, skinShade}, new float[]{0f, 0.36f, 0.68f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.4f * dp); canvas.drawPath(path, strokePaint);

            // Jagged obsidian demoness chest-corset armor + molten bone-rib claws
            path.reset();
            path.moveTo(-r * 0.30f, -r * 0.44f);
            path.quadTo(r * 0.18f, -r * 0.62f, r * 0.60f, -r * 0.32f);
            path.lineTo(r * 0.48f, 0f);
            path.lineTo(r * 0.60f, r * 0.32f);
            path.quadTo(r * 0.18f, r * 0.62f, -r * 0.30f, r * 0.44f);
            path.quadTo(-r * 0.18f, 0f, -r * 0.30f, -r * 0.44f);
            path.close();
            paint.setShader(new LinearGradient(-r * 0.30f, -r * 0.56f, r * 0.60f, r * 0.56f, armorDark, armorLit, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.25f * dp); canvas.drawPath(path, strokePaint);

            // Glowing magma veins & bone spine studs along upper back
            strokePaint.setColor(Color.argb((int) (220 * lavaPulse), 255, 72, 32)); strokePaint.setStrokeWidth(1.4f * dp);
            canvas.drawLine(r * 0.08f, -r * 0.48f, r * 0.44f, -r * 0.16f, strokePaint);
            canvas.drawLine(r * 0.08f, r * 0.48f, r * 0.44f, r * 0.16f, strokePaint);
            paint.setColor(lavaCore); canvas.drawCircle(r * 0.34f, 0f, r * 0.09f, paint);
            paint.setColor(0xFFFFF1A8); canvas.drawCircle(r * 0.34f, 0f, r * 0.04f, paint);
        } else {
            // Hulking Muscular Demon Lord Back & Chest (Charred Volcanic Flesh + Lava Cracks + Bone Spine!)
            float tw = r * 0.54f + breath, th = r * 0.94f * shoulderW;
            path.reset();
            path.moveTo(-tw * 0.92f, -th * 0.60f);
            path.cubicTo(-tw * 0.36f, -th * 1.04f, tw * 0.50f, -th * 1.04f, tw * 0.90f, -th * 0.56f);
            path.quadTo(tw * 1.12f, 0f, tw * 0.90f, th * 0.56f);
            path.cubicTo(tw * 0.50f, th * 1.04f, -tw * 0.36f, th * 1.04f, -tw * 0.92f, th * 0.60f);
            path.quadTo(-tw * 1.12f, 0f, -tw * 0.92f, -th * 0.60f);
            path.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(tw * 0.10f, 0f, th * 1.05f,
                    new int[]{skinLit, skinBase, skinShade, armorDark}, new float[]{0f, 0.42f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.5f * dp); canvas.drawPath(path, strokePaint);

            // Sculpted muscular lat/trap armor harness framing the volcanic demon torso
            for (int side = -1; side <= 1; side += 2) {
                path.reset();
                path.moveTo(-tw * 0.62f, side * th * 0.24f);
                path.quadTo(0f, side * th * 0.78f, tw * 0.56f, side * th * 0.46f);
                path.quadTo(tw * 0.14f, side * th * 0.36f, -tw * 0.62f, side * th * 0.24f);
                path.close();
                paint.setColor(armorDark); canvas.drawPath(path, paint);
                strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.1f * dp); canvas.drawPath(path, strokePaint);

                // Pulsing molten magma fissure veins cracking across the demon's back & chest
                hlPath.reset();
                hlPath.moveTo(-tw * 0.22f, side * th * 0.16f);
                hlPath.lineTo(tw * 0.14f, side * th * 0.44f);
                hlPath.lineTo(tw * 0.48f, side * th * 0.30f);
                strokePaint.setColor(Color.argb((int) (215 * lavaPulse), 255, 68, 28));
                strokePaint.setStrokeWidth(1.9f * dp); canvas.drawPath(hlPath, strokePaint);
                strokePaint.setColor(Color.argb((int) (235 * lavaPulse), 255, 224, 128));
                strokePaint.setStrokeWidth(0.75f * dp); canvas.drawPath(hlPath, strokePaint);
            }

            // Blazing molten chest core sigil
            paint.setColor(glowRed);
            path.reset(); path.moveTo(tw * 0.74f, 0f); path.lineTo(tw * 0.28f, -th * 0.28f);
            path.lineTo(tw * 0.44f, 0f); path.lineTo(tw * 0.28f, th * 0.28f); path.close();
            canvas.drawPath(path, paint);
            paint.setColor(0xFFFFF3B0); canvas.drawCircle(tw * 0.50f, 0f, r * 0.06f, paint);
        }

        // Protruding jagged bone spine spikes running down the demon's rear backbone
        for (int sp = 0; sp < 3; sp++) {
            float sx = -r * (0.34f + sp * 0.14f);
            float sh = r * (0.14f - sp * 0.02f);
            path.reset();
            path.moveTo(sx + r * 0.07f, -sh * 0.45f);
            path.lineTo(sx - sh * 1.15f, 0f);
            path.lineTo(sx + r * 0.07f, sh * 0.45f);
            path.close();
            paint.setShader(new LinearGradient(sx + r * 0.07f, 0f, sx - sh * 1.15f, 0f, boneDark, boneLit, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.0f * dp); canvas.drawPath(path, strokePaint);
        }
        strokePaint.setAlpha(255);

        // 4. Bare Scarred Muscular Demon Arms, Spiked Bracers, Razor-Clawed Hands & Stolen Weapon
        float wepR = r * 0.68f;
        float armHalfW = r * (isFemale ? 0.155f : 0.175f);
        float shX = -r * 0.04f, shY = isFemale ? (r * 0.58f) : (r * 0.74f * shoulderW);
        int sleeveMode = SLEEVE_NONE; // Raw muscular demon flesh arms with magma scars & spiked bone bracers!
        boolean isPistol = (weaponType == Thrive2ndActivity.WEAPON_EAGLE || weaponType == ThriveRealWeaponPack.WEAPON_REVOLVER);
        boolean isShoulderLauncher = (weaponType == Thrive2ndActivity.WEAPON_ROCKET
                || weaponType == ThriveRealWeaponPack.WEAPON_JAVELIN
                || weaponType == ThriveLegendWeaponPack.WEAPON_M202_FLASH);

        if (weaponType == Thrive2ndActivity.WEAPON_KNIFE || weaponType == ThriveRealWeaponPack.WEAPON_KATANA) {
            boolean isKatana = (weaponType == ThriveRealWeaponPack.WEAPON_KATANA);
            float swingDeg = (float) Math.sin(slashPhase * Math.PI) * (isKatana ? -95f : -65f) + (isKatana ? 22f : 0f);
            drawOrganicHumanArm(canvas, shX, -shY, r * 0.36f, -shY * 1.24f, r * 0.78f, -shY * 0.68f,
                    armHalfW, skinBase, skinShade, skinLit, armorMid, armorDark, armorLit, armorDark, sleeveMode, isFemale, outline, outline, false, false);
            drawDemonForearmSpikes(canvas, r * 0.36f, -shY * 1.24f, r * 0.78f, -shY * 0.68f, armHalfW, -1f, armorDark, boneLit, outline);
            drawDemonClawedHand(canvas, r * 0.78f, -shY * 0.68f, (float) Math.toDegrees(Math.atan2(-shY * 0.68f - (-shY * 1.24f), r * 0.42f)),
                    armHalfW, skinBase, skinLit, boneLit, outline, true);

            canvas.save(); canvas.translate(r * 0.06f, shY * 0.88f); canvas.rotate(swingDeg);
            drawOrganicHumanArm(canvas, -r * 0.12f, 0f, r * 0.34f, r * 0.22f, r * 0.78f, r * 0.02f,
                    armHalfW, skinBase, skinShade, skinLit, armorMid, armorDark, armorLit, armorDark, sleeveMode, isFemale, outline, outline, false, false);
            drawDemonForearmSpikes(canvas, r * 0.34f, r * 0.22f, r * 0.78f, r * 0.02f, armHalfW, 1f, armorDark, boneLit, outline);
            drawDemonClawedHand(canvas, r * 0.78f, r * 0.02f, (float) Math.toDegrees(Math.atan2(-r * 0.20f, r * 0.44f)),
                    armHalfW, skinBase, skinLit, boneLit, outline, false);
            paint.setColor(0xFFFACC15); strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.2f * dp);
            rect.set(r * 0.84f, -wepR * 0.32f, r * 0.98f, wepR * 0.32f); canvas.drawRect(rect, paint); canvas.drawRect(rect, strokePaint);
            path.reset();
            if (isKatana) {
                path.moveTo(r * 0.98f, -wepR * 0.14f); path.quadTo(r * 0.98f + wepR * 1.3f, -wepR * 0.28f, r * 0.98f + wepR * 2.4f, -wepR * 0.48f);
                path.lineTo(r * 0.98f + wepR * 2.2f, -wepR * 0.08f); path.quadTo(r * 0.98f + wepR * 1.2f, wepR * 0.08f, r * 0.98f, wepR * 0.12f);
            } else {
                path.moveTo(r * 0.98f, -wepR * 0.18f); path.lineTo(r * 0.98f + wepR * 1.3f, -wepR * 0.04f); path.lineTo(r * 0.98f + wepR * 0.95f, wepR * 0.22f); path.lineTo(r * 0.98f, wepR * 0.18f);
            }
            path.close(); paint.setColor(0xFFFCA5A5); canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
            canvas.restore();
        } else if (ThriveLegendWeaponPack.isLegendMeleeWeapon(weaponType)) {
            float swingDeg = (weaponType == ThriveLegendWeaponPack.WEAPON_URUMI)
                    ? (slashPhase > 0.03f ? (ThriveLegendWeaponPack.urumiSwingDir * (72f - (1.0f - slashPhase) * 158f)) : ((float) Math.sin(starPhase * 2.4f) * 12f))
                    : ((float) Math.sin(slashPhase * Math.PI) * (weaponType == ThriveLegendWeaponPack.WEAPON_HAMMER ? -75f : -100f) + 26f);
            drawOrganicHumanArm(canvas, shX, -shY, r * 0.36f, -shY * 1.24f, r * 0.78f, -shY * 0.68f,
                    armHalfW, skinBase, skinShade, skinLit, armorMid, armorDark, armorLit, armorDark, sleeveMode, isFemale, outline, outline, false, false);
            drawDemonForearmSpikes(canvas, r * 0.36f, -shY * 1.24f, r * 0.78f, -shY * 0.68f, armHalfW, -1f, armorDark, boneLit, outline);
            drawDemonClawedHand(canvas, r * 0.78f, -shY * 0.68f, (float) Math.toDegrees(Math.atan2(-shY * 0.68f - (-shY * 1.24f), r * 0.42f)),
                    armHalfW, skinBase, skinLit, boneLit, outline, true);

            canvas.save(); canvas.translate(r * 0.06f, shY * 0.88f); canvas.rotate(swingDeg);
            drawOrganicHumanArm(canvas, -r * 0.12f, 0f, r * 0.34f, r * 0.22f, r * 0.78f, r * 0.02f,
                    armHalfW, skinBase, skinShade, skinLit, armorMid, armorDark, armorLit, armorDark, sleeveMode, isFemale, outline, outline, false, false);
            drawDemonForearmSpikes(canvas, r * 0.34f, r * 0.22f, r * 0.78f, r * 0.02f, armHalfW, 1f, armorDark, boneLit, outline);
            drawDemonClawedHand(canvas, r * 0.78f, r * 0.02f, (float) Math.toDegrees(Math.atan2(-r * 0.20f, r * 0.44f)),
                    armHalfW, skinBase, skinLit, boneLit, outline, false);
            ThriveLegendWeaponPack.drawTopDownMelee(canvas, wepR * 1.15f, dp, weaponType, slashPhase, starPhase, paint, strokePaint, path, rect);
            canvas.restore();
        } else if (weaponType == ThriveWeaponPack.WEAPON_DUAL_SMG) {
            float gunX = r * 0.66f - recoilOffset;
            for (int side = -1; side <= 1; side += 2) {
                float armY = r * 0.54f * side;
                drawOrganicHumanArm(canvas, shX, shY * side, r * 0.38f, (shY + r * 0.14f) * side, gunX + r * 0.20f, armY + side * r * 0.04f,
                        armHalfW, skinBase, skinShade, skinLit, armorMid, armorDark, armorLit, armorDark, sleeveMode, isFemale, outline, outline, false, false);
                drawDemonForearmSpikes(canvas, r * 0.38f, (shY + r * 0.14f) * side, gunX + r * 0.20f, armY + side * r * 0.04f, armHalfW, side, armorDark, boneLit, outline);
                drawDemonClawedHand(canvas, gunX + r * 0.20f, armY + side * r * 0.04f, 0f, armHalfW, skinBase, skinLit, boneLit, outline, side < 0);
            }
            drawDwellerSpikedPauldrons(canvas, r, shoulderW, isFemale, armorLit, armorDark, boneLit, glowRed, outline);
            for (int side = -1; side <= 1; side += 2) if (gunDrawer != null) gunDrawer.drawGun(canvas, gunX, r * 0.54f * side, wepR, false, weaponType);
            canvas.restore();
            return;
        } else {
            float gunX = (isShoulderLauncher ? (r * 0.18f) : (isPistol ? r * 0.78f : r * 0.50f)) - recoilOffset;
            float gunY = isShoulderLauncher ? (r * 0.50f) : (isPistol ? r * 0.14f : r * 0.28f);
            float rHandX = isShoulderLauncher ? (gunX + wepR * 0.58f) : (gunX + wepR * 0.26f);
            float rHandY = gunY + r * 0.07f;
            float lHandX = isShoulderLauncher ? (gunX + wepR * 1.18f) : (isPistol ? gunX + wepR * 0.34f : gunX + wepR * 0.92f);
            float lHandY = gunY - r * 0.07f;
            float lElbX = r * 0.48f, lElbY = -shY * 0.92f;
            float rElbX = r * 0.34f, rElbY = shY * 1.04f;

            drawOrganicHumanArm(canvas, shX, -shY, lElbX, lElbY, lHandX, lHandY,
                    armHalfW, skinBase, skinShade, skinLit, armorMid, armorDark, armorLit, armorDark, sleeveMode, isFemale, outline, outline, false, false);
            drawOrganicHumanArm(canvas, shX, shY, rElbX, rElbY, rHandX, rHandY,
                    armHalfW, skinBase, skinShade, skinLit, armorMid, armorDark, armorLit, armorDark, sleeveMode, isFemale, outline, outline, false, false);

            drawDemonForearmSpikes(canvas, lElbX, lElbY, lHandX, lHandY, armHalfW, -1f, armorDark, boneLit, outline);
            drawDemonForearmSpikes(canvas, rElbX, rElbY, rHandX, rHandY, armHalfW, 1f, armorDark, boneLit, outline);

            drawDwellerSpikedPauldrons(canvas, r, shoulderW, isFemale, armorLit, armorDark, boneLit, glowRed, outline);

            float lAng = (float) Math.toDegrees(Math.atan2(lHandY - lElbY, lHandX - lElbX));
            float rAng = (float) Math.toDegrees(Math.atan2(rHandY - rElbY, rHandX - rElbX));
            drawDemonClawedHand(canvas, lHandX, lHandY, lAng, armHalfW, skinBase, skinLit, boneLit, outline, true);
            drawDemonClawedHand(canvas, rHandX, rHandY, rAng, armHalfW, skinBase, skinLit, boneLit, outline, false);

            if (gunDrawer != null) gunDrawer.drawGun(canvas, gunX, gunY, wepR, false, weaponType);
            // Sharp bone claw tips hugging the sides of the weapon grip
            drawThumbGripAccent(canvas, lHandX + r * 0.03f, gunY - wepR * 0.18f, armHalfW * 0.95f, skinBase, outline);
            drawThumbGripAccent(canvas, rHandX + r * 0.02f, gunY + wepR * 0.18f, armHalfW * 0.95f, skinBase, outline);
            canvas.restore();
            return;
        }

        drawDwellerSpikedPauldrons(canvas, r, shoulderW, isFemale, armorLit, armorDark, boneLit, glowRed, outline);
        canvas.restore();
    }

    private void drawDwellerDemonWingsAndTail(Canvas canvas, float r, boolean isFemale, float unfurl,
                                              float walkPhase, float starPhase, float lavaPulse, boolean isSpaceMode) {
        int outline = 0xFF070206;
        int wingBoneDark = 0xFF1A070D, wingBoneLit = 0xFF5C1A24;
        int memDark = 0xFF1F050B, memMid = 0xFF540D1B, memGlow = 0xFF991B1B;

        // 1. Sinuous Whipping Barbed Devil Tail lashing behind the demon
        float tailWag = (float) Math.sin(starPhase * 3.6f + walkPhase * 0.35f) * (r * 0.42f) * unfurl;
        float tailLen = r * (1.78f * unfurl);
        float t0x = -r * 0.42f, t0y = 0f;
        float t1x = -r * 0.42f - tailLen * 0.42f, t1y = tailWag * 0.72f;
        float t2x = -r * 0.42f - tailLen * 0.78f, t2y = -tailWag * 0.48f;
        float t3x = -r * 0.42f - tailLen,         t3y = tailWag * 0.60f;

        path.reset();
        path.moveTo(t0x, t0y);
        path.cubicTo(t1x, t1y, t2x, t2y, t3x, t3y);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth((5.8f * unfurl) * dp); canvas.drawPath(path, strokePaint);
        strokePaint.setColor(0xFF4C0D16); strokePaint.setStrokeWidth((3.8f * unfurl) * dp); canvas.drawPath(path, strokePaint);
        strokePaint.setColor(0xFF991B1B); strokePaint.setStrokeWidth((1.5f * unfurl) * dp); canvas.drawPath(path, strokePaint);

        // Wicked barbed devil spade-harpoon at tail tip
        float tipAng = (float) Math.atan2(t3y - t2y, t3x - t2x);
        canvas.save();
        canvas.translate(t3x, t3y);
        canvas.rotate((float) Math.toDegrees(tipAng));
        float sp = r * 0.24f * unfurl;
        path.reset();
        path.moveTo(sp * 1.45f, 0f);
        path.lineTo(-sp * 0.45f, -sp * 0.85f);
        path.lineTo(0f, -sp * 0.22f);
        path.lineTo(-sp * 0.65f, 0f);
        path.lineTo(0f, sp * 0.22f);
        path.lineTo(-sp * 0.45f, sp * 0.85f);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(-sp * 0.5f, 0f, sp * 1.45f, 0f, 0xFF7F1D1D, 0xFFFF3B4E, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.15f * dp); canvas.drawPath(path, strokePaint);
        canvas.restore();

        // 2. Massive Torn Bat/Demon Wings sprouting from shoulder blades (subtly beating!)
        float flap = (float) Math.sin(starPhase * 2.8f + walkPhase * 0.3f) * (0.09f * unfurl);
        float wScale = (isFemale ? 0.94f : 1.08f) * unfurl;

        for (int side = -1; side <= 1; side += 2) {
            float rootX = -r * 0.20f, rootY = side * r * 0.26f;
            // Wing elbow joint & sharp outer wing-claw apex
            float elbowX = -r * (0.58f + flap * 0.8f) * wScale, elbowY = side * r * (0.98f + flap) * wScale;
            float tip1X  = -r * (0.86f + flap * 1.4f) * wScale, tip1Y  = side * r * (1.76f + flap * 1.2f) * wScale;
            float tip2X  = -r * (1.36f + flap * 0.9f) * wScale, tip2Y  = side * r * (1.36f + flap * 0.8f) * wScale;
            float tip3X  = -r * (1.42f + flap * 0.5f) * wScale, tip3Y  = side * r * (0.76f + flap * 0.4f) * wScale;
            float innerX = -r * 0.72f * wScale,                 innerY = side * r * 0.26f * wScale;

            // 2A. Scalloped Torn Crimson-Obsidian Wing Membrane
            path.reset();
            path.moveTo(rootX, rootY);
            path.quadTo(elbowX + r * 0.14f, elbowY - side * r * 0.10f, tip1X, tip1Y);
            path.quadTo((tip1X + tip2X) * 0.44f + r * 0.12f, (tip1Y + tip2Y) * 0.46f, tip2X, tip2Y); // Scallop 1
            path.quadTo((tip2X + tip3X) * 0.45f + r * 0.16f, (tip2Y + tip3Y) * 0.48f, tip3X, tip3Y); // Scallop 2
            path.quadTo((tip3X + innerX) * 0.48f + r * 0.14f, (tip3Y + innerY) * 0.48f, innerX, innerY); // Scallop 3
            path.close();

            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(isSpaceMode ? 235 : 225);
            paint.setShader(new LinearGradient(rootX, rootY, tip2X, tip1Y,
                    new int[]{memDark, memMid, memGlow, memDark}, new float[]{0f, 0.45f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null); paint.setAlpha(255);

            // Glowing molten veins inside the translucent leathery membrane
            strokePaint.setColor(Color.argb((int) (145 * lavaPulse), 255, 64, 38));
            strokePaint.setStrokeWidth(1.0f * dp);
            canvas.drawLine(elbowX, elbowY, (tip1X + tip2X) * 0.5f, (tip1Y + tip2Y) * 0.5f, strokePaint);
            canvas.drawLine(elbowX, elbowY, (tip2X + tip3X) * 0.5f, (tip2Y + tip3Y) * 0.5f, strokePaint);

            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.3f * dp);
            canvas.drawPath(path, strokePaint);

            // 2B. Heavy Armored Wing Bone Struts & Finger Ribs
            strokePaint.setColor(wingBoneDark); strokePaint.setStrokeWidth(3.4f * dp * unfurl);
            canvas.drawLine(rootX, rootY, elbowX, elbowY, strokePaint);
            canvas.drawLine(elbowX, elbowY, tip1X, tip1Y, strokePaint);
            strokePaint.setColor(wingBoneLit); strokePaint.setStrokeWidth(1.5f * dp * unfurl);
            canvas.drawLine(rootX, rootY, elbowX, elbowY, strokePaint);
            canvas.drawLine(elbowX, elbowY, tip1X, tip1Y, strokePaint);

            strokePaint.setColor(wingBoneDark); strokePaint.setStrokeWidth(2.0f * dp * unfurl);
            canvas.drawLine(elbowX, elbowY, tip2X, tip2Y, strokePaint);
            canvas.drawLine(elbowX, elbowY, tip3X, tip3Y, strokePaint);

            // Sharp Bone Wing-Claw Spur jutting forward from the wing elbow!
            path.reset();
            path.moveTo(elbowX + r * 0.08f, elbowY - side * r * 0.06f);
            path.lineTo(elbowX + r * 0.32f * wScale, elbowY + side * r * 0.16f * wScale);
            path.lineTo(elbowX - r * 0.08f, elbowY + side * r * 0.10f);
            path.close();
            paint.setColor(0xFFE8D5BE); canvas.drawPath(path, paint);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.0f * dp); canvas.drawPath(path, strokePaint);
        }

        // Space mode crimson-violet ion flare behind wings
        if (isSpaceMode) {
            float flame = r * (1.46f + 0.18f * (float) Math.sin(starPhase * 7f));
            for (int side = -1; side <= 1; side += 2) {
                float ny = side * r * 0.34f;
                paint.setShader(new LinearGradient(-r * 0.65f, ny, -flame, ny, 0xFFFF2438, Color.TRANSPARENT, Shader.TileMode.CLAMP));
                path.reset(); path.moveTo(-r * 0.65f, ny - r * 0.12f); path.lineTo(-flame, ny); path.lineTo(-r * 0.65f, ny + r * 0.12f); path.close();
                canvas.drawPath(path, paint);
            }
            paint.setShader(null); paint.setAlpha(255);
        }
    }

    private void drawDemonForearmSpikes(Canvas canvas, float ex, float ey, float wx, float wy,
                                        float armHalfW, float outerSide, int bracerCol, int boneCol, int outline) {
        float dx = wx - ex, dy = wy - ey, len = Math.max(0.001f, (float) Math.hypot(dx, dy));
        float ux = dx / len, uy = dy / len;
        float nx = -uy * outerSide, ny = ux * outerSide;
        float mx = ex + dx * 0.52f, my = ey + dy * 0.52f;

        // Spiked obsidian forearm bracer band + outward bone blade spur
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(bracerCol); strokePaint.setStrokeWidth(armHalfW * 1.45f);
        canvas.drawLine(ex + dx * 0.34f, ey + dy * 0.34f, ex + dx * 0.68f, ey + dy * 0.68f, strokePaint);
        strokePaint.setColor(0xFFFF3B4E); strokePaint.setAlpha(155); strokePaint.setStrokeWidth(1.1f * dp);
        canvas.drawLine(ex + dx * 0.38f, ey + dy * 0.38f, ex + dx * 0.64f, ey + dy * 0.64f, strokePaint);
        strokePaint.setAlpha(255);

        path.reset();
        path.moveTo(mx + nx * armHalfW * 0.72f + ux * armHalfW * 0.4f, my + ny * armHalfW * 0.72f + uy * armHalfW * 0.4f);
        path.lineTo(mx + nx * armHalfW * 1.85f - ux * armHalfW * 0.55f, my + ny * armHalfW * 1.85f - uy * armHalfW * 0.55f);
        path.lineTo(mx + nx * armHalfW * 0.72f - ux * armHalfW * 0.55f, my + ny * armHalfW * 0.72f - uy * armHalfW * 0.55f);
        path.close();
        paint.setStyle(Paint.Style.FILL); paint.setColor(boneCol); canvas.drawPath(path, paint);
        strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.0f * dp); canvas.drawPath(path, strokePaint);
    }

    private void drawDemonClawedHand(Canvas canvas, float hx, float hy, float angleDeg, float armHalfW,
                                     int skinCol, int skinLit, int clawCol, int outline, boolean thumbOnBottom) {
        canvas.save();
        canvas.translate(hx, hy);
        canvas.rotate(angleDeg);
        float len = armHalfW * 1.15f, wid = armHalfW * 0.88f;

        // Muscular crimson demonic palm
        paint.setStyle(Paint.Style.FILL); paint.setAlpha(255);
        paint.setShader(new RadialGradient(len * 0.15f, 0f, len, new int[]{skinLit, skinCol}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        rect.set(-len * 0.35f, -wid * 0.82f, len * 0.55f, wid * 0.82f);
        canvas.drawRoundRect(rect, wid * 0.65f, wid * 0.65f, paint);
        paint.setShader(null);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.0f * dp);
        canvas.drawRoundRect(rect, wid * 0.65f, wid * 0.65f, strokePaint);

        // 3 razor-sharp curved bone claws jutting from fingertips
        paint.setColor(clawCol);
        float[] cy = { -wid * 0.52f, 0f, wid * 0.52f };
        for (float yOff : cy) {
            path.reset();
            path.moveTo(len * 0.42f, yOff - wid * 0.16f);
            path.lineTo(len * 1.02f, yOff);
            path.lineTo(len * 0.42f, yOff + wid * 0.16f);
            path.close();
            canvas.drawPath(path, paint);
            canvas.drawPath(path, strokePaint);
        }
        canvas.restore();
    }

    private void drawDwellerSpikedPauldrons(Canvas canvas, float r, float shoulderW, boolean isFemale,
                                            int armorLit, int armorDark, int boneLit, int glowRed, int outline) {
        paint.setAlpha(255);
        for (int side = -1; side <= 1; side += 2) {
            float sy = side * r * (isFemale ? 0.62f : 0.78f * shoulderW);

            // Jagged multi-plated obsidian demonic shoulder armor
            path.reset();
            path.moveTo(-r * 0.36f, sy - side * r * 0.18f);
            path.lineTo(-r * 0.14f, sy + side * r * 0.36f);
            path.lineTo(r * 0.14f, sy + side * r * 0.30f);
            path.lineTo(r * 0.34f, sy + side * r * 0.08f);
            path.lineTo(r * 0.12f, sy - side * r * 0.22f);
            path.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(-r * 0.34f, sy - side * r * 0.18f, r * 0.32f, sy + side * r * 0.36f,
                    armorDark, armorLit, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.3f * dp); canvas.drawPath(path, strokePaint);

            // Glowing molten crack seam across the shoulder plate
            strokePaint.setColor(glowRed); strokePaint.setStrokeWidth(1.2f * dp);
            canvas.drawLine(-r * 0.18f, sy + side * r * 0.04f, r * 0.16f, sy + side * r * 0.14f, strokePaint);

            // Twin curved ivory-and-blood bone horn spikes erupting outward from each shoulder!
            path.reset();
            path.moveTo(-r * 0.16f, sy + side * r * 0.20f);
            path.quadTo(-r * 0.34f, sy + side * r * 0.56f, -r * 0.50f, sy + side * r * 0.64f);
            path.quadTo(-r * 0.16f, sy + side * r * 0.44f, r * 0.04f, sy + side * r * 0.24f);
            path.close();
            paint.setShader(new LinearGradient(-r * 0.10f, sy + side * r * 0.22f, -r * 0.50f, sy + side * r * 0.64f,
                    0xFF6B181E, boneLit, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.1f * dp); canvas.drawPath(path, strokePaint);

            path.reset();
            path.moveTo(r * 0.04f, sy + side * r * 0.20f);
            path.quadTo(r * 0.12f, sy + side * r * 0.46f, r * 0.02f, sy + side * r * 0.54f);
            path.quadTo(r * 0.20f, sy + side * r * 0.36f, r * 0.24f, sy + side * r * 0.16f);
            path.close();
            paint.setColor(boneLit); canvas.drawPath(path, paint); canvas.drawPath(path, strokePaint);
        }
    }

    private void drawDwellerDevilHeadAndHorns(Canvas canvas, float r, boolean isFemale,
                                              float hornGrow, float starPhase, boolean isSpaceMode) {
        int outline    = 0xFF070206;
        int skinBase   = isFemale ? 0xFF8C2A32 : 0xFF63161C;
        int skinLit    = isFemale ? 0xFFC75058 : 0xFF9C292E;
        int skinShade  = isFemale ? 0xFF3A0B12 : 0xFF240509;
        float headR    = r * (isFemale ? 0.45f : 0.49f);
        float eyePulse = 0.80f + 0.20f * (float) Math.sin(starPhase * 8.5f);

        // 1. Deep cast shadow beneath the terrifying devil head
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new RadialGradient(-headR * 0.16f, headR * 0.08f, headR * 1.40f,
                new int[]{Color.argb(155, 4, 1, 6), Color.TRANSPARENT}, new float[]{0.35f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(-headR * 0.16f, headR * 0.08f, headR * 1.40f, paint);
        paint.setShader(null); paint.setAlpha(255);

        // 2. Angular Predatory Demon Skull (Sharp Cheekbones, Heavy Brow & Tapered Snout — Not a Round Ball!)
        path.reset();
        path.moveTo(-headR * 0.96f, -headR * 0.44f);
        path.cubicTo(-headR * 0.84f, -headR * 0.96f, headR * 0.08f, -headR * 0.98f, headR * 0.56f, -headR * 0.78f);
        path.lineTo(headR * 0.88f, -headR * 0.44f); // Sharp demon cheekbone
        path.quadTo(headR * 1.12f, 0f, headR * 0.88f, headR * 0.44f); // Predatory brow/jaw front
        path.lineTo(headR * 0.56f, headR * 0.78f);
        path.cubicTo(headR * 0.08f, headR * 0.98f, -headR * 0.84f, headR * 0.96f, -headR * 0.96f, headR * 0.44f);
        path.quadTo(-headR * 1.06f, 0f, -headR * 0.96f, -headR * 0.44f);
        path.close();

        paint.setShader(new RadialGradient(headR * 0.26f, -headR * 0.14f, headR * 1.25f,
                new int[]{skinLit, skinBase, skinShade}, new float[]{0f, 0.54f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setColor(outline); strokePaint.setStrokeWidth(1.4f * dp);
        canvas.drawPath(path, strokePaint);

        // Twin ivory-bone lower fangs/tusks jutting forward from the menacing jaw!
        for (int side = -1; side <= 1; side += 2) {
            path.reset();
            path.moveTo(headR * 0.86f, side * headR * 0.18f);
            path.lineTo(headR * 1.24f, side * headR * 0.24f);
            path.lineTo(headR * 0.82f, side * headR * 0.34f);
            path.close();
            paint.setColor(0xFFFFF1D6); canvas.drawPath(path, paint);
            strokePaint.setColor(outline); strokePaint.setStrokeWidth(0.95f * dp); canvas.drawPath(path, strokePaint);
        }

        // 3. Blazing Hellfire Demon Eyes with Trailing Flame Wisps + Burning Forehead Rune Crack
        for (int side = -1; side <= 1; side += 2) {
            float ey = side * headR * 0.36f;
            // Intense fiery orange-red ocular glow halo
            paint.setShader(new RadialGradient(headR * 0.74f, ey, headR * 0.34f,
                    new int[]{Color.argb((int) (195 * eyePulse), 255, 68, 24), Color.TRANSPARENT},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(headR * 0.74f, ey, headR * 0.34f, paint);
            paint.setShader(null);

            // Piercing angry slanted hellfire slit eye
            paint.setColor(0xFFFF3B1F);
            path.reset();
            path.moveTo(headR * 0.62f, ey - side * headR * 0.19f);
            path.lineTo(headR * 0.94f, ey - side * headR * 0.02f);
            path.lineTo(headR * 0.66f, ey + side * headR * 0.12f);
            path.close();
            canvas.drawPath(path, paint);
            // Blinding white-yellow hot pupil core
            paint.setColor(0xFFFFF5B8);
            canvas.drawCircle(headR * 0.76f, ey - side * headR * 0.03f, headR * 0.07f, paint);

            // Trailing demonic fire-eye wisp flickering backward over temples
            strokePaint.setColor(Color.argb((int) (195 * eyePulse), 255, 115, 24));
            strokePaint.setStrokeWidth(1.5f * dp);
            hlPath.reset();
            hlPath.moveTo(headR * 0.68f, ey);
            hlPath.quadTo(headR * 0.44f, ey + side * headR * 0.18f, headR * 0.24f, ey + side * headR * (0.28f + 0.08f * (float) Math.sin(starPhase * 9f + side)));
            canvas.drawPath(hlPath, strokePaint);
        }

        // Burning third-eye abyssal forehead brand between the thick horn roots
        paint.setColor(Color.argb((int) (235 * eyePulse), 255, 82, 28));
        path.reset();
        path.moveTo(headR * 0.88f, 0f); path.lineTo(headR * 0.64f, -headR * 0.09f);
        path.lineTo(headR * 0.44f, 0f); path.lineTo(headR * 0.64f, headR * 0.09f); path.close();
        canvas.drawPath(path, paint);
        paint.setColor(0xFFFFF5B8); canvas.drawCircle(headR * 0.66f, 0f, headR * 0.045f, paint);

        // 4. Smoldering Obsidian-and-Ember Demon Crown / Jagged Mane
        path.reset();
        path.moveTo(-headR * 1.02f, -headR * 0.42f);
        path.cubicTo(-headR * 0.90f, -headR * 0.96f, headR * 0.08f, -headR * 0.94f, headR * 0.50f, -headR * 0.56f);
        path.quadTo(headR * 0.56f, 0f, headR * 0.50f, headR * 0.56f);
        path.cubicTo(headR * 0.08f, headR * 0.94f, -headR * 0.90f, headR * 0.96f, -headR * 1.02f, headR * 0.42f);
        if (!isFemale) {
            path.lineTo(-headR * 1.48f, headR * 0.34f);
            path.lineTo(-headR * 1.12f, headR * 0.14f);
            path.lineTo(-headR * 1.56f, 0f);
            path.lineTo(-headR * 1.12f, -headR * 0.14f);
            path.lineTo(-headR * 1.48f, -headR * 0.34f);
        }
        path.close();
        paint.setShader(new RadialGradient(headR * 0.02f, -headR * 0.16f, headR * 1.25f,
                new int[]{0xFF450A14, 0xFF1A050A, 0xFF070205}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint); paint.setShader(null);
        strokePaint.setColor(0xFFDC2626); strokePaint.setAlpha(155); strokePaint.setStrokeWidth(1.05f * dp);
        for (int i = -2; i <= 2; i++) {
            canvas.drawLine(-headR * 0.92f, headR * (i * 0.24f), headR * 0.36f, headR * (i * 0.18f), strokePaint);
        }
        strokePaint.setAlpha(255);

        // 5. COLOSSAL THICK RIDGED DEMON-LORD HORNS (Unchanged Massive Base, Curved Ribs & Razor Forward Hook)
        float hs = headR * hornGrow;
        for (int side = -1; side <= 1; side += 2) {
            float bX = -headR * 0.34f,                bY = side * (headR * 0.56f);
            float o1X = -headR * 0.36f - hs * 0.18f,  o1Y = side * (headR * 0.60f + hs * 1.16f);
            float o2X = headR * 0.06f + hs * 0.40f,   o2Y = side * (headR * 0.64f + hs * 2.34f);
            float tX  = headR * 0.56f + hs * 1.12f,   tY  = side * (headR * 0.42f + hs * 2.36f);
            float i1X = headR * 0.46f + hs * 0.48f,   i1Y = side * (headR * 0.48f + hs * 1.98f);
            float i2X = headR * 0.30f + hs * 0.06f,   i2Y = side * (headR * 0.40f + hs * 1.14f);
            float aX  = headR * 0.50f,                aY  = side * (headR * 0.34f);

            path.reset();
            path.moveTo(bX - 2.0f * dp, bY + 2.5f * dp);
            path.cubicTo(o1X - 2.0f * dp, o1Y + 2.5f * dp, o2X - 2.0f * dp, o2Y + 2.5f * dp, tX - 2.0f * dp, tY + 2.5f * dp);
            path.cubicTo(i1X - 2.0f * dp, i1Y + 2.5f * dp, i2X - 2.0f * dp, i2Y + 2.5f * dp, aX - 2.0f * dp, aY + 2.5f * dp);
            path.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(115, 6, 2, 8));
            canvas.drawPath(path, paint);

            path.reset();
            path.moveTo(bX, bY);
            path.cubicTo(o1X, o1Y, o2X, o2Y, tX, tY);
            path.cubicTo(i1X, i1Y, i2X, i2Y, aX, aY);
            path.quadTo(headR * 0.08f, side * (headR * 0.42f), bX, bY);
            path.close();

            paint.setAlpha(255);
            paint.setShader(new LinearGradient(bX, bY, tX, tY,
                    new int[]{0xFF14090E, 0xFF3E1822, 0xFF881B24, 0xFFD96B43, 0xFFFFE7C7},
                    new float[]{0f, 0.28f, 0.58f, 0.84f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint); paint.setShader(null);

            for (int ring = 1; ring <= 5; ring++) {
                float u = ring * 0.145f, mu = 1f - u;
                float u2 = u * u, u3 = u2 * u, mu2 = mu * mu, mu3 = mu2 * mu;
                float rx1 = mu3 * bX + 3f * mu2 * u * o1X + 3f * mu * u2 * o2X + u3 * tX;
                float ry1 = mu3 * bY + 3f * mu2 * u * o1Y + 3f * mu * u2 * o2Y + u3 * tY;
                float v = 1f - u, mv = u, v2 = v * v, v3 = v2 * v, mv2 = mv * mv, mv3 = mv2 * mv;
                float rx2 = mv3 * tX + 3f * mv2 * v * i1X + 3f * mv * v2 * i2X + v3 * aX;
                float ry2 = mv3 * tY + 3f * mv2 * v * i1Y + 3f * mv * v2 * i2Y + v3 * aY;

                float midX = (rx1 + rx2) * 0.5f + hs * 0.10f;
                float midY = (ry1 + ry2) * 0.5f + side * hs * 0.08f;
                hlPath.reset();
                hlPath.moveTo(rx1, ry1);
                hlPath.quadTo(midX, midY, rx2, ry2);

                strokePaint.setStyle(Paint.Style.STROKE);
                strokePaint.setColor(0xFF0A0408); strokePaint.setAlpha(205);
                strokePaint.setStrokeWidth((2.1f - ring * 0.22f) * dp);
                canvas.drawPath(hlPath, strokePaint);

                hlPath.offset(0.9f * dp, side * 0.8f * dp);
                strokePaint.setColor(0xFFE2B89B); strokePaint.setAlpha(110);
                strokePaint.setStrokeWidth(0.95f * dp);
                canvas.drawPath(hlPath, strokePaint);
            }

            hlPath.reset();
            hlPath.moveTo(headR * 0.10f, side * headR * 0.48f);
            hlPath.cubicTo(headR * 0.04f + hs * 0.05f, side * (headR * 0.54f + hs * 1.12f),
                    headR * 0.30f + hs * 0.42f, side * (headR * 0.54f + hs * 2.02f),
                    tX - hs * 0.14f, tY - side * hs * 0.08f);
            strokePaint.setColor(0xFFFF3B4E); strokePaint.setAlpha(195);
            strokePaint.setStrokeWidth(1.55f * dp);
            canvas.drawPath(hlPath, strokePaint);

            hlPath.reset();
            hlPath.moveTo(o1X * 0.65f + bX * 0.35f, o1Y * 0.65f + bY * 0.35f);
            hlPath.quadTo(o2X, o2Y, tX, tY);
            strokePaint.setColor(0xFFFFE8D6); strokePaint.setAlpha(135);
            strokePaint.setStrokeWidth(1.1f * dp);
            canvas.drawPath(hlPath, strokePaint);
            strokePaint.setAlpha(255);

            strokePaint.setColor(0xFF09040A); strokePaint.setStrokeWidth(1.55f * dp);
            canvas.drawPath(path, strokePaint);

            strokePaint.setColor(0xFF2B1118); strokePaint.setStrokeWidth(2.6f * dp);
            canvas.drawLine(bX, bY, aX, aY, strokePaint);
            strokePaint.setColor(0xFF6B2B36); strokePaint.setStrokeWidth(1.0f * dp);
            canvas.drawLine(bX + 0.8f * dp, bY, aX + 0.8f * dp, aY, strokePaint);
        }

        if (isSpaceMode) {
            strokePaint.setColor(Color.argb(175, 255, 70, 90)); strokePaint.setStrokeWidth(1.6f * dp);
            canvas.drawArc(-headR * 0.96f, -headR * 0.92f, headR * 1.04f, headR * 0.92f, -55f, 110f, false, strokePaint);
        }
        paint.setAlpha(255); strokePaint.setAlpha(255);
    }
    private void drawDwellerDemonHair(Canvas canvas, HairPhysicsChain chain, float r, boolean isSpaceMode) {
        int colShadow = Color.argb(isSpaceMode ? 95 : 85, 8, 2, 10);
        int colDeep = 0xFF16050B, colMain = 0xFF4C0D1D, colShine = 0xFFDC2626;
        float[] sideOffsets = {0f, -r * 0.24f, r * 0.24f}, widthMults = {1.05f, 0.70f, 0.70f};
        for (int s = 0; s < 3; s++) {
            float off = sideOffsets[s], baseW = r * 0.40f * widthMults[s];
            for (int i = 0; i < HairPhysicsChain.NODES - 1; i++) {
                float x1 = chain.nx[i], y1 = chain.ny[i], x2 = chain.nx[i + 1], y2 = chain.ny[i + 1];
                float dx = x2 - x1, dy = y2 - y1, len = Math.max(0.001f, (float) Math.hypot(dx, dy));
                float px = -dy / len, py = dx / len, t1 = i / (float) (HairPhysicsChain.NODES - 1), taper = 1.0f - (t1 * 0.78f);
                float ax = x1 + px * (off * (1.0f - t1 * 0.45f)), ay = y1 + py * (off * (1.0f - t1 * 0.45f));
                float bx = x2 + px * (off * (1.0f - ((i + 1f) / (HairPhysicsChain.NODES - 1f)) * 0.45f)), by = y2 + py * (off * (1.0f - ((i + 1f) / (HairPhysicsChain.NODES - 1f)) * 0.45f));
                strokePaint.setColor(colShadow); strokePaint.setStrokeWidth(baseW * taper * 1.18f); canvas.drawLine(ax + 1.5f * dp, ay + 1.8f * dp, bx + 1.5f * dp, by + 1.8f * dp, strokePaint);
                strokePaint.setColor(colDeep); strokePaint.setStrokeWidth(baseW * taper); canvas.drawLine(ax, ay, bx, by, strokePaint);
                strokePaint.setColor(colMain); strokePaint.setStrokeWidth(baseW * taper * 0.68f); canvas.drawLine(ax, ay, bx, by, strokePaint);
                if (s == 0 || i < 3) { strokePaint.setColor(colShine); strokePaint.setStrokeWidth(Math.max(1.1f * dp, baseW * taper * 0.22f)); canvas.drawLine(ax, ay, bx, by, strokePaint); }
            }
        }
        strokePaint.setAlpha(255);
    }
    // =========================================================================
    // LOW-HP (<30%) SYRINGE INJECTION ANIMATION (CHARACTER CAN RUN WHILE USING)
    // =========================================================================
    public void drawSyringeInjection(Canvas canvas, float cx, float cy, float r, float angleRad,
                                     boolean isFemale, float syringePhase, boolean isSpaceMode, boolean isNight) {
        if (syringePhase <= 0f) return;
        float t = 1.0f - Math.max(0f, Math.min(1f, syringePhase)); // 0 -> 1 animation progress

        float distFromBody, serumFrac = 1.0f, alphaF = 1.0f;
        boolean injecting = false;
        if (t < 0.24f) {
            // Pull syringe out & line up with shoulder
            float p = t / 0.24f;
            float ease = 1f - (1f - p) * (1f - p);
            distFromBody = r * (1.28f - 0.42f * ease);
            alphaF = Math.min(1f, p * 2.2f);
        } else if (t < 0.40f) {
            // Fast punch / jab straight into the body
            float p = (t - 0.24f) / 0.16f;
            float slam = p * p * (3f - 2f * p);
            distFromBody = r * (0.86f * (1f - slam));
        } else if (t < 0.78f) {
            // Plunger pushes down & drains glowing green serum into body
            float p = (t - 0.40f) / 0.38f;
            distFromBody = 0f;
            serumFrac = Math.max(0.05f, 1f - p);
            injecting = true;
        } else {
            // Pull empty syringe back out & stow
            float p = (t - 0.78f) / 0.22f;
            distFromBody = r * (0.95f * p);
            serumFrac = 0.05f;
            alphaF = Math.max(0f, 1f - p);
        }

        int alpha = (int) (255 * alphaF);
        int outline = isNight ? 0xFF0A1220 : 0xFF18181B;
        int skinCol = isFemale ? (isNight ? 0xFFD0A07E : 0xFFF0BE9B) : 0xFF18191D;

        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate((float) Math.toDegrees(angleRad));

        // Anchor on left shoulder/collar (clear of the weapon on the right side)
        float siteX = r * 0.18f, siteY = -r * (isFemale ? 0.36f : 0.44f);

        // Glowing green injection flash at the puncture point while serum enters
        if (injecting) {
            float glowR = r * (0.28f + 0.16f * (1f - serumFrac));
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(siteX, siteY, glowR,
                    new int[]{Color.argb((int) (185 * alphaF), 74, 222, 128), Color.TRANSPARENT},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(siteX, siteY, glowR, paint);
            paint.setShader(null);
        }

        // Aim syringe inward from outer-left directly into the shoulder
        canvas.translate(siteX, siteY);
        canvas.rotate(-118f);
        canvas.translate(distFromBody, 0f);

        float needleLen = r * 0.36f;
        float barrelLen = r * 0.78f;
        float barrelHalfH = r * 0.145f;
        float barrelStart = needleLen;
        float barrelEnd = needleLen + barrelLen;

        // 1. Sharp metallic needle
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(0xFFE2E8F0);
        strokePaint.setAlpha(alpha);
        strokePaint.setStrokeWidth(1.5f * dp);
        canvas.drawLine(0f, 0f, needleLen, 0f, strokePaint);

        // Needle hub collar
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF475569); paint.setAlpha(alpha);
        rect.set(barrelStart - r * 0.08f, -barrelHalfH * 0.55f, barrelStart + r * 0.04f, barrelHalfH * 0.55f);
        canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, paint);

        // 2. Translucent glass syringe barrel
        paint.setColor(Color.argb((int) (175 * alphaF), 226, 244, 255));
        rect.set(barrelStart, -barrelHalfH, barrelEnd, barrelHalfH);
        canvas.drawRoundRect(rect, 2.5f * dp, 2.5f * dp, paint);

        // 3. Glowing green healing serum inside barrel (drains smoothly as plunger pushes in)
        float liquidLen = (barrelLen - r * 0.10f) * serumFrac;
        paint.setColor(0xFF22C55E); paint.setAlpha(alpha);
        rect.set(barrelStart + r * 0.04f, -barrelHalfH * 0.74f, barrelStart + r * 0.04f + liquidLen, barrelHalfH * 0.74f);
        canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, paint);
        paint.setColor(0xFF86EFAC); paint.setAlpha(alpha);
        rect.set(barrelStart + r * 0.05f, -barrelHalfH * 0.45f, barrelStart + r * 0.04f + liquidLen, -barrelHalfH * 0.05f);
        canvas.drawRect(rect, paint);

        // Barrel outline + finger flange + measurement ticks
        strokePaint.setColor(outline); strokePaint.setAlpha(alpha); strokePaint.setStrokeWidth(1.1f * dp);
        rect.set(barrelStart, -barrelHalfH, barrelEnd, barrelHalfH);
        canvas.drawRoundRect(rect, 2.5f * dp, 2.5f * dp, strokePaint);
        strokePaint.setStrokeWidth(0.8f * dp);
        for (int k = 1; k <= 3; k++) {
            float tx = barrelStart + barrelLen * (k * 0.24f);
            canvas.drawLine(tx, -barrelHalfH * 0.85f, tx, -barrelHalfH * 0.25f, strokePaint);
        }
        paint.setColor(0xFFCBD5E1); paint.setAlpha(alpha);
        rect.set(barrelEnd - r * 0.04f, -barrelHalfH * 1.55f, barrelEnd + r * 0.05f, barrelHalfH * 1.55f);
        canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, paint);
        canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, strokePaint);

        // 4. Sliding plunger stopper, rod & thumb cap
        float stopperX = barrelStart + r * 0.05f + liquidLen;
        float rodEndX = stopperX + barrelLen * 0.86f;
        paint.setColor(0xFF1E293B); paint.setAlpha(alpha);
        rect.set(stopperX, -barrelHalfH * 0.76f, stopperX + r * 0.08f, barrelHalfH * 0.76f);
        canvas.drawRect(rect, paint);
        strokePaint.setColor(0xFF94A3B8); strokePaint.setAlpha(alpha); strokePaint.setStrokeWidth(2.0f * dp);
        canvas.drawLine(stopperX + r * 0.08f, 0f, rodEndX, 0f, strokePaint);
        paint.setColor(0xFF4ADE80); paint.setAlpha(alpha);
        rect.set(rodEndX - r * 0.04f, -barrelHalfH * 1.15f, rodEndX + r * 0.06f, barrelHalfH * 1.15f);
        canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, paint);
        strokePaint.setColor(outline); strokePaint.setAlpha(alpha); strokePaint.setStrokeWidth(1.0f * dp);
        canvas.drawRoundRect(rect, 1.5f * dp, 1.5f * dp, strokePaint);

        // 5. Hand / glove gripping barrel & thumb pressing plunger
        paint.setColor(isSpaceMode ? 0xFFCBD5E1 : skinCol); paint.setAlpha(alpha);
        canvas.drawOval(barrelEnd - r * 0.24f, -barrelHalfH * 1.25f, barrelEnd + r * 0.04f, barrelHalfH * 1.25f, paint);
        canvas.drawOval(barrelEnd - r * 0.24f, -barrelHalfH * 1.25f, barrelEnd + r * 0.04f, barrelHalfH * 1.25f, strokePaint);
        canvas.drawCircle(rodEndX + r * 0.09f, 0f, barrelHalfH * 0.88f, paint);
        canvas.drawCircle(rodEndX + r * 0.09f, 0f, barrelHalfH * 0.88f, strokePaint);

        canvas.restore();
        paint.setShader(null); paint.setAlpha(255); strokePaint.setAlpha(255);
    }
}
