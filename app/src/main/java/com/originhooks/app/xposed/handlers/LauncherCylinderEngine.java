package com.originhooks.app.xposed.handlers;

import android.view.View;
import android.view.ViewGroup;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Curated, zero-duplicate, locked-120Hz GPU RenderNode transform engine for Home Screen
 * page transitions (13 distinct effects + clean cross-fading without page collision).
 *
 * Concrete style indices (0..12):
 *   0 = iPhone Alternate Columns (even/odd columns slide vertically in opposite directions!)
 *   1 = iPhone Pinch & Spin (icons gather into a tight spinning cluster at center & bloom out!)
 *   2 = Vortex Spiral (2D concentric orbital swirl)
 *   3 = Vertical Cascade (diagonal column ribbon)
 *   4 = Supernova (radial outward blast + shockwave swell)
 *   5 = Gravity Shatter (glass break downward freefall & tumble)
 *   6 = 3D Tornado Funnel (3D XZ vertical funnel with front/back depth)
 *   7 = Confetti Burst (parabolic upward firework fountain + 3D flutter)
 *   8 = Glitch Row Split (alternating row shear + jitter + horizontal stretch)
 *   9 = 4-Blade Turbine (4-quadrant diagonal shuriken split)
 *  10 = Ferris Wheel (clean wide-arc Ferris wheel — fixed zero-overlap & zero sideways widget twist!)
 *  11 = Black Hole Shrink (implode into center point)
 *  12 = 3D Icon Flip (in-place 180-deg Rubik tile flip wave)
 */
public final class LauncherCylinderEngine {
    private static final float PI = (float) Math.PI;
    private static final float EPS = 0.0005f;
    private static final Map<Class<?>, Boolean> GLASS_VIEW_CACHE = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final Map<View, Integer> SAVED_LAYER_TYPES = Collections.synchronizedMap(new WeakHashMap<>());

    private LauncherCylinderEngine() {}

    /**
     * Detects Vivo OriginOS frosted-glass folders & widgets so we can GPU-cache them
     * cleanly during rotation (preventing detached 0-deg SurfaceFlinger blur rects and
     * floating empty blur pills while letting them rotate/spin/flip 100% with all apps!).
     */
    private static boolean isGlassBlurView(View v) {
        if (v == null) return false;
        Class<?> cls = v.getClass();
        Boolean cached = GLASS_VIEW_CACHE.get(cls);
        if (cached != null) return cached.booleanValue();
        String name = cls.getName();
        boolean glass = name.contains("Folder") || name.contains("Widget")
                || name.contains("Card") || name.contains("HostView");
        GLASS_VIEW_CACHE.put(cls, glass ? Boolean.TRUE : Boolean.FALSE);
        return glass;
    }

    private static void ensureChildHwLayer(View v) {
        if (v == null || SAVED_LAYER_TYPES.containsKey(v)) return;
        try {
            int orig = v.getLayerType();
            SAVED_LAYER_TYPES.put(v, orig);
            if (orig != View.LAYER_TYPE_HARDWARE) {
                v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            }
        } catch (Throwable ignored) {}
    }

    private static void restoreChildLayerIfSaved(View v) {
        if (v == null) return;
        Integer orig = SAVED_LAYER_TYPES.remove(v);
        if (orig != null) {
            try {
                if (v.getLayerType() != orig.intValue()) {
                    v.setLayerType(orig.intValue(), null);
                }
            } catch (Throwable ignored) {}
        }
    }

    public static void resetPage(View pageView, ViewGroup iconsContainer) {
        if (pageView != null) {
            resetView(pageView);
            int pw = pageView.getWidth();
            int ph = pageView.getHeight();
            if (pw > 0 && ph > 0) {
                setPivotIfDiff(pageView, pw * 0.5f, ph * 0.5f);
            }
        }
        if (iconsContainer != null) {
            int count = iconsContainer.getChildCount();
            for (int i = 0; i < count; i++) {
                View child = iconsContainer.getChildAt(i);
                if (child != null) {
                    resetView(child);
                    restoreChildLayerIfSaved(child);
                }
            }
        }
    }

    private static void resetView(View v) {
        if (v.getTranslationX() != 0f) v.setTranslationX(0f);
        if (v.getTranslationY() != 0f) v.setTranslationY(0f);
        if (v.getRotation() != 0f) v.setRotation(0f);
        if (v.getRotationX() != 0f) v.setRotationX(0f);
        if (v.getRotationY() != 0f) v.setRotationY(0f);
        if (v.getScaleX() != 1f) v.setScaleX(1f);
        if (v.getScaleY() != 1f) v.setScaleY(1f);
        if (v.getAlpha() != 1f) v.setAlpha(1f);
    }

    public static void applyPageTransform(View pageView, ViewGroup iconsContainer,
                                          float progress, float pageW, float pageH,
                                          float density, LauncherCylinderConfig.Snapshot cfg,
                                          int resolvedStyleIdx) {
        if (pageView == null || pageW <= 1f || pageH <= 1f || cfg == null) return;

        float p = clamp(progress, -1f, 1f);
        float absP = Math.abs(p);
        if (absP < 0.0004f) {
            resetPage(pageView, iconsContainer);
            return;
        }

        float sign = p >= 0f ? 1f : -1f;
        float strength = cfg.intensity * 0.01f;
        boolean fade = cfg.fade;
        boolean spin = cfg.spinIcons;

        int styleIdx = resolvedStyleIdx;
        if (styleIdx < 0 || styleIdx >= LauncherCylinderConfig.CONCRETE_COUNT) {
            styleIdx = 0;
        }

        // ---- Page-level style: 10 = Ferris Wheel (Fixed: wide clean arc, zero overlap, zero widget twist!) ----
        if (styleIdx == 10) {
            clearIconsOnly(iconsContainer);
            setTx(pageView, 0f);
            setTy(pageView, absP * absP * pageH * 0.06f * strength);
            setRotX(pageView, 0f);
            setRotY(pageView, 0f);
            // Wide bottom pivot (2.4 * pageH) keeps top widgets cleanly below status bar
            // and swings leaving page OUTWARD away from entering page (zero scissor collision!)
            setPivotIfDiff(pageView, pageW * 0.5f, pageH * 2.4f);
            float wheelDeg = -p * 24f * Math.min(1.25f, strength);
            setRot(pageView, wheelDeg);
            float sc = clamp(1f - 0.06f * absP * strength, 0.85f, 1f);
            setScaleXY(pageView, sc, sc);
            setAlpha(pageView, fade ? clamp(1f - absP * 0.85f, 0f, 1f) : 1f);
            return;
        }

        // ---- Per-icon Cylinder styles ----
        setRot(pageView, 0f);
        setRotX(pageView, 0f);
        setRotY(pageView, 0f);
        setScaleXY(pageView, 1f, 1f);
        setTy(pageView, 0f);
        setAlpha(pageView, 1f);
        setPivotIfDiff(pageView, pageW * 0.5f, pageH * 0.5f);

        // Pure monotonic counter-scroll (1:1 with Vivo's native 120Hz spring curve!)
        // -> ZERO velocity stall/surge double-bump on landing!
        if (styleIdx == 0) {
            // iPhone Alternate Columns: hold columns horizontally aligned while sliding up/down!
            setTx(pageView, p * pageW * 0.92f);
        } else if (styleIdx == 1 || styleIdx == 2 || styleIdx == 4 || styleIdx == 6 || styleIdx == 11) {
            // Pinch & Spin, Vortex, Supernova, 3D Tornado, Black Hole
            setTx(pageView, p * pageW * 0.68f);
        } else if (styleIdx == 7 || styleIdx == 9) {
            // Confetti Burst, Turbine Split
            setTx(pageView, p * pageW * 0.55f);
        } else if (styleIdx == 5 || styleIdx == 8) {
            // Gravity Shatter, Glitch Split
            setTx(pageView, p * pageW * 0.48f);
        } else {
            setTx(pageView, 0f);
        }

        if (iconsContainer == null) return;
        int childCount = iconsContainer.getChildCount();
        if (childCount <= 0) return;

        // Only enable 3D camera perspective on styles using rotX / rotY
        final boolean needs3D = (styleIdx == 3 || styleIdx == 5 || styleIdx == 6
            || styleIdx == 7 || styleIdx == 9 || styleIdx == 12);
        final float camDist = needs3D ? (7500f * Math.max(1f, density)) : 0f;

        final float midX = pageW * 0.5f;
        final float midY = pageH * 0.5f;
        final float invPageW = 1f / pageW;
        final float invPageH = 1f / pageH;
        final float minDim = Math.min(pageW, pageH);
        final float invMaxRadius = 1f / Math.max(1f, (float) Math.sqrt(midX * midX + midY * midY));

        final float clampedStr12 = Math.min(1.2f, strength);
        final float smoothBlend20 = smoothstep(clamp(absP * 2.0f, 0f, 1f));
        final float superFlash = (float) Math.sin(clamp(absP * 2.2f, 0f, 1f) * PI);
        final float peakSine = (float) Math.sin(absP * PI);

        // Crisp cross-fade alpha for center-anchored styles:
        // Stays 100% solid near rest (absP <= 0.14), fades cleanly to 0 by midpoint (0.54)
        final float crispFade = fade
            ? clamp(1f - smoothstep(clamp((absP - 0.14f) / 0.40f, 0f, 1f)), 0f, 1f)
            : clamp(1f - smoothstep(clamp((absP - 0.38f) / 0.18f, 0f, 1f)), 0f, 1f);

        // Precompute Pinch & Spin scalars
        final float pinchPull = smoothstep(clamp(absP * 1.45f, 0f, 1f)) * 0.78f * Math.min(1.15f, strength);
        final float pinchSwirl = p * PI * 1.15f * strength;
        final float pinchCos = (float) Math.cos(pinchSwirl);
        final float pinchSin = (float) Math.sin(pinchSwirl);
        final float pinchScale = clamp(1f - 0.44f * smoothstep(clamp(absP * 1.4f, 0f, 1f)) * clampedStr12, 0.38f, 1f);
        final float pinchIconRot = (spin ? 165f : 65f) * p * strength;

        // Precompute Vortex scalars
        final float vortexBlend = 0.55f * clamp(absP * 1.15f, 0f, 1f);
        final float vortexInvBlend = 1f - vortexBlend;
        final float vortexRadiusShrink = Math.max(0.28f, 1f - 0.42f * absP * clampedStr12);
        final float vortexRot = (spin ? 280f : 100f) * p * strength;
        final float vortexScale = clamp(1f - 0.50f * absP * Math.min(1.25f, strength), 0.24f, 1f);

        // Precompute Cascade scalars
        final float cascadeCurve = absP * (1.06f - 0.06f * absP);
        final float cascadeTyBase = sign * cascadeCurve * pageH * 0.841f * strength;
        final float cascadeTxBase = -p * pageW * 0.24f * strength;
        final float cascadeRotY = -p * 26f * strength;
        final float cascadeScale = clamp(1f - 0.16f * absP * strength, 0.55f, 1f);
        final float cascadeAlpha = fade ? clamp(1f - absP * 0.92f, 0f, 1f) : 1f;

        // Precompute Black Hole scalars
        final float suckPull = clamp(absP * Math.min(1.22f, strength), 0f, 1f);
        final float suckRot = (spin ? 300f : 85f) * p * strength;
        final float suckScale = clamp(1f - 0.90f * suckPull, 0.06f, 1f);

        // Bind pure monotonic p / absP into local aliases used inside switch cases
        final float sp = p;
        final float sAbsP = absP;

        for (int i = 0; i < childCount; i++) {
            View child = iconsContainer.getChildAt(i);
            if (child == null || child.getVisibility() != View.VISIBLE) continue;

            int cw = child.getWidth();
            int ch = child.getHeight();
            if (cw <= 0 || ch <= 0) continue;

            float cx = child.getLeft() + cw * 0.5f;
            float cy = child.getTop() + ch * 0.5f;
            float dx = cx - midX;
            float dy = cy - midY;
            float ux = clamp(cx * invPageW, 0f, 1f);
            float uy = clamp(cy * invPageH, 0f, 1f);

            setPivotIfDiff(child, cw * 0.5f, ch * 0.5f);
            if (needs3D) {
                setCameraIfDiff(child, camDist);
            }

            float tx = 0f;
            float ty = 0f;
            float rot = 0f;
            float rotX = 0f;
            float rotY = 0f;
            float scaleX = 1f;
            float scaleY = 1f;
            float alpha = 1f;

            switch (styleIdx) {
                case 0: {
                    // 1. iPhone Alternate Columns (EXACT h_06 & h_10 from video! Pure 2D GPU path!)
                    // Even columns slide DOWN, odd columns slide UP (reversed on opposite swipe!)
                    int col = (int) (ux * 4.0f);
                    if (col > 3) col = 3;
                    float colDir = ((col & 1) == 0) ? 1f : -1f;
                    // Smooth ease so columns accelerate gracefully vertically off-screen
                    float vCurve = sAbsP * (0.35f + 0.65f * sAbsP);
                    ty = colDir * sign * vCurve * pageH * 1.18f * strength;
                    tx = 0f;
                    rot = 0f;
                    float sc = clamp(1f - 0.08f * sAbsP * strength, 0.84f, 1f);
                    scaleX = sc;
                    scaleY = sc;
                    alpha = fade
                        ? clamp(1f - sAbsP * 1.25f, 0f, 1f)
                        : clamp(1f - Math.max(0f, sAbsP - 0.65f) * 3.0f, 0f, 1f);
                    break;
                }
                case 1: {
                    // 2. iPhone Pinch & Spin (EXACT h_08 & n_25 from video! Pure 2D GPU path!)
                    // Icons pull into a tight spinning bouquet at screen center, then bloom out!
                    float shrunkDx = dx * (1f - pinchPull);
                    float shrunkDy = dy * (1f - pinchPull);
                    float rotDx = shrunkDx * pinchCos - shrunkDy * pinchSin;
                    float rotDy = shrunkDx * pinchSin + shrunkDy * pinchCos;
                    tx = (midX + rotDx) - cx;
                    ty = (midY + rotDy) - cy;
                    rot = pinchIconRot;
                    scaleX = pinchScale;
                    scaleY = pinchScale;
                    alpha = crispFade;
                    break;
                }
                case 2: {
                    // 3. Vortex Spiral (Pure 2D GPU path!)
                    float dist = (float) Math.sqrt(dx * dx + dy * dy);
                    float baseAngle = (float) Math.atan2(dy, dx);
                    float normDist = clamp(dist * invMaxRadius, 0f, 1f);
                    float theta = baseAngle + sp * (PI * 1.95f + (1f - normDist) * 1.45f) * strength;
                    float ringTarget = minDim * (0.20f + 0.11f * (i % 3));
                    float targetR = (dist * vortexInvBlend + ringTarget * vortexBlend) * vortexRadiusShrink;
                    tx = (midX + (float) Math.cos(theta) * targetR) - cx;
                    ty = (midY + (float) Math.sin(theta) * targetR) - cy;
                    rot = vortexRot;
                    scaleX = vortexScale;
                    scaleY = vortexScale;
                    alpha = crispFade;
                    break;
                }
                case 3: {
                    // 4. Vertical Cascade / Diagonal Ribbon
                    float colLead = (sp > 0f) ? (1f - ux) : ux;
                    ty = cascadeTyBase * (colLead - 0.32f);
                    tx = cascadeTxBase * (uy - 0.5f);
                    rot = sp * 20f * strength * (ux - 0.5f);
                    rotY = cascadeRotY;
                    scaleX = cascadeScale;
                    scaleY = cascadeScale;
                    alpha = cascadeAlpha;
                    break;
                }
                case 4: {
                    // 5. Supernova (Pure 2D GPU path!)
                    float dist = (float) Math.sqrt(dx * dx + dy * dy);
                    float normDist = clamp(dist * invMaxRadius, 0f, 1f);
                    float localT = clamp(sAbsP * 1.52f - normDist * 0.40f, 0f, 1f);
                    float blast = localT * localT * (1.85f + 1.15f / (0.38f + normDist)) * strength;
                    float dirX = dist > 4f ? (dx / dist) : (float) Math.cos(i * 2.39996f);
                    float dirY = dist > 4f ? (dy / dist) : (float) Math.sin(i * 2.39996f);
                    float push = minDim * 0.52f * blast;
                    tx = dirX * push;
                    ty = dirY * push;
                    float swell = 0.42f * superFlash * (1.15f - 0.5f * normDist) * strength;
                    float sc = clamp(1f + swell - 0.72f * localT * localT * clampedStr12, 0.14f, 1.62f);
                    scaleX = sc;
                    scaleY = sc;
                    rot = (spin ? (sign * ((i & 1) == 0 ? 1f : -1f) * 300f) : (sp * 100f)) * localT * strength;
                    alpha = crispFade;
                    break;
                }
                case 5: {
                    // 6. Gravity Shatter
                    float rowDelay = (1f - uy) * 0.42f;
                    float t = clamp(sAbsP * 1.48f - rowDelay, 0f, 1f);
                    float t2 = t * t;
                    float shardSeed = (float) Math.sin(i * 2.73f + 0.6f);
                    tx = shardSeed * pageW * 0.34f * t * strength + sp * pageW * 0.12f * t;
                    ty = (sp > 0f ? 1f : -0.85f) * t2 * pageH * 1.25f * strength;
                    rot = ((i & 1) == 0 ? 1f : -1f) * 210f * t2 * strength;
                    rotX = (sp > 0f ? 1f : -1f) * 55f * t * strength;
                    rotY = shardSeed * 44f * t * strength;
                    float sc = clamp(1f - 0.32f * t2 * strength, 0.42f, 1f);
                    scaleX = sc;
                    scaleY = sc;
                    alpha = fade ? clamp(1f - t * 1.20f, 0f, 1f) : 1f;
                    break;
                }
                case 6: {
                    // 7. 3D Tornado Funnel
                    float basePhase = (float) Math.atan2(dy, dx);
                    float angle = basePhase + sp * (PI * 3.1f + (1f - uy) * 1.4f) * strength;
                    float funnelR = pageW * (0.14f + 0.34f * (1f - uy)) * (1f - 0.25f * sAbsP);
                    float targetX = midX + (float) Math.cos(angle) * funnelR;
                    float depth = (float) Math.sin(angle);
                    tx = (targetX - cx) * smoothBlend20;
                    ty = -sAbsP * pageH * 0.20f * strength + depth * pageH * 0.06f * smoothBlend20;
                    float depthScale = 1f + depth * 0.30f * smoothBlend20 * clampedStr12;
                    float sc = clamp(depthScale * (1f - 0.25f * sAbsP), 0.35f, 1.42f);
                    scaleX = sc;
                    scaleY = sc;
                    rotY = (float) Math.cos(angle) * 62f * smoothBlend20 * clampedStr12;
                    rot = spin ? (sp * 240f * strength) : (sp * 42f * strength);
                    float depthAlpha = 0.72f + 0.28f * depth;
                    alpha = clamp(depthAlpha * crispFade, 0f, 1f);
                    break;
                }
                case 7: {
                    // 8. Confetti Burst
                    float seed = i * 2.39996f + 0.4f;
                    float spreadX = (float) Math.cos(seed);
                    float power = 0.65f + 0.55f * ((i % 4) * 0.33f);
                    tx = (spreadX * pageW * 0.62f * sAbsP + dx * 0.52f * sAbsP) * power * strength;
                    ty = (-0.68f * sAbsP + 1.42f * sAbsP * sAbsP) * pageH * power * strength;
                    rot = (spin ? (spreadX >= 0f ? 1f : -1f) * 280f : 110f) * sAbsP * strength;
                    rotX = (float) Math.sin(sAbsP * 11f + i * 1.7f) * 64f * sAbsP * strength;
                    rotY = (float) Math.cos(sAbsP * 9f + i * 2.1f) * 70f * sAbsP * strength;
                    float sc = clamp(1f + 0.16f * peakSine - 0.48f * sAbsP * sAbsP * clampedStr12, 0.25f, 1.30f);
                    scaleX = sc;
                    scaleY = sc;
                    alpha = crispFade;
                    break;
                }
                case 8: {
                    // 9. Glitch Row Split (Pure 2D GPU path!)
                    int rowBucket = (int) (uy * 6.0f);
                    float rowDir = ((rowBucket & 1) == 0) ? 1f : -1f;
                    float jitter = (float) Math.sin(sAbsP * 34f + i * 3.7f) * pageW * 0.045f * peakSine * strength;
                    tx = rowDir * sign * (sAbsP * sAbsP) * pageW * 0.88f * strength + jitter;
                    ty = (float) Math.cos(sAbsP * 26f + i * 2.3f) * pageH * 0.028f * peakSine * strength;
                    scaleX = clamp(1f + 0.48f * peakSine * strength, 0.65f, 1.72f);
                    scaleY = clamp(1f - 0.36f * peakSine * clampedStr12, 0.45f, 1.1f);
                    rot = rowDir * 8f * peakSine * strength;
                    float flicker = 1f - 0.22f * peakSine * (((i + (int) (sAbsP * 18f)) & 1));
                    alpha = clamp(flicker * crispFade, 0f, 1f);
                    break;
                }
                case 9: {
                    // 10. 4-Blade Turbine
                    float qx = dx >= 0f ? 1f : -1f;
                    float qy = dy >= 0f ? 1f : -1f;
                    float burst = sAbsP * (0.35f + 0.95f * sAbsP) * strength;
                    tx = qx * pageW * 0.48f * burst - qy * pageW * 0.18f * burst * sign;
                    ty = qy * pageH * 0.44f * burst + qx * pageH * 0.14f * burst * sign;
                    rot = (qx * qy) * sp * 180f * strength;
                    rotY = -qx * sAbsP * 64f * clampedStr12;
                    rotX = qy * sAbsP * 40f * clampedStr12;
                    float sc = clamp(1f + 0.10f * peakSine - 0.45f * sAbsP * clampedStr12, 0.30f, 1.22f);
                    scaleX = sc;
                    scaleY = sc;
                    alpha = crispFade;
                    break;
                }
                case 11: {
                    // 12. Black Hole Shrink (Pure 2D GPU path!)
                    tx = -dx * suckPull * 0.94f;
                    ty = -dy * suckPull * 0.94f;
                    rot = suckRot;
                    scaleX = suckScale;
                    scaleY = suckScale;
                    alpha = crispFade;
                    break;
                }
                case 12: {
                    // 13. 3D Icon Flip (Rubik Wave)
                    float colOrder = (sp > 0f) ? ux : (1f - ux);
                    float localP = clamp(sAbsP * 1.38f - colOrder * 0.36f, 0f, 1f);
                    rotY = -sign * localP * 180f * Math.min(1.12f, strength);
                    float sc = clamp(1f - 0.22f * (float) Math.sin(localP * PI), 0.65f, 1f);
                    scaleX = sc;
                    scaleY = sc;
                    alpha = localP > 0.52f ? clamp(1f - (localP - 0.52f) * 2.15f, 0f, 1f) : 1f;
                    break;
                }
                default:
                    break;
            }

            // Full effect applies to ALL apps, folders & widgets!
            // For OriginOS frosted-glass folders & widgets:
            //  - When rotated (>0.5 deg), cache child in LAYER_TYPE_HARDWARE + keep alpha <= 0.992f
            //    so the glass background rotates smoothly as one unified 120Hz GPU sprite
            //    (NO detached 0-deg SurfaceFlinger blur box!).
            //  - When faded out (<0.012f), keep alpha=0.004f & scale=0 -> zero empty blur pill!
            //  - On non-rotating styles (e.g. Alt Columns, rot==0), leave live blur 100% untouched!
            if (isGlassBlurView(child)) {
                boolean isTilted = Math.abs(rot) > 0.5f || Math.abs(rotX) > 0.5f || Math.abs(rotY) > 0.5f;
                if (alpha < 0.012f) {
                    alpha = 0.004f;
                    scaleX = 0f;
                    scaleY = 0f;
                } else if (isTilted) {
                    ensureChildHwLayer(child);
                    if (alpha > 0.992f) {
                        alpha = 0.992f;
                    }
                } else {
                    restoreChildLayerIfSaved(child);
                }
            }

            setTx(child, tx);
            setTy(child, ty);
            setRot(child, rot);
            setRotX(child, rotX);
            setRotY(child, rotY);
            setScaleXY(child, scaleX, scaleY);
            setAlpha(child, alpha);
        }
    }

    private static void clearIconsOnly(ViewGroup iconsContainer) {
        if (iconsContainer == null) return;
        int cnt = iconsContainer.getChildCount();
        for (int i = 0; i < cnt; i++) {
            View c = iconsContainer.getChildAt(i);
            if (c != null) {
                resetView(c);
                restoreChildLayerIfSaved(c);
            }
        }
    }

    private static void setTx(View v, float val) {
        if (Math.abs(v.getTranslationX() - val) > EPS) v.setTranslationX(val);
    }

    private static void setTy(View v, float val) {
        if (Math.abs(v.getTranslationY() - val) > EPS) v.setTranslationY(val);
    }

    private static void setRot(View v, float val) {
        if (Math.abs(v.getRotation() - val) > EPS) v.setRotation(val);
    }

    private static void setRotX(View v, float val) {
        if (Math.abs(v.getRotationX() - val) > EPS) v.setRotationX(val);
    }

    private static void setRotY(View v, float val) {
        if (Math.abs(v.getRotationY() - val) > EPS) v.setRotationY(val);
    }

    private static void setScaleXY(View v, float sx, float sy) {
        if (Math.abs(v.getScaleX() - sx) > EPS) v.setScaleX(sx);
        if (Math.abs(v.getScaleY() - sy) > EPS) v.setScaleY(sy);
    }

    private static void setAlpha(View v, float val) {
        if (Math.abs(v.getAlpha() - val) > EPS) v.setAlpha(val);
    }

    private static void setPivotIfDiff(View v, float px, float py) {
        if (Math.abs(v.getPivotX() - px) > 0.5f) v.setPivotX(px);
        if (Math.abs(v.getPivotY() - py) > 0.5f) v.setPivotY(py);
    }

    private static void setCameraIfDiff(View v, float camDist) {
        if (Math.abs(v.getCameraDistance() - camDist) > 10f) {
            v.setCameraDistance(camDist);
        }
    }

    private static float smoothstep(float t) {
        return t * t * (3f - 2f * t);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
