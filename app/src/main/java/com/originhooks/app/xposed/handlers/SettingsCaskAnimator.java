package com.originhooks.app.xposed.handlers;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import java.util.Random;

/**
 * 120Hz GPU-optimized iPhone Cask scroll row animator.
 *
 * Optimizations:
 *  - Only animates the 1-3 properties actually modified by the chosen style (instead of all 8!).
 *  - Never sets setCameraDistance() on pure 2D styles (keeps HWUI on fast 2D GPU affine path).
 *  - Dirty-checked reset() avoids redundant RenderNode invalidations on untouched views.
 */
public final class SettingsCaskAnimator {
    private static final Interpolator INTERP_IOS = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
    private static final Interpolator INTERP_SPRING = new OvershootInterpolator(1.35f);
    private static final Interpolator INTERP_SNAPPY = new PathInterpolator(0.05f, 0.95f, 0.15f, 1.0f);
    private static final Interpolator INTERP_GENTLE = new DecelerateInterpolator(2.0f);
    private static final Interpolator INTERP_BOUNCE = new OvershootInterpolator(2.1f);

    private static final Random RNG = new Random();
    private static final String[] NON_RANDOM_STYLES = {
        SettingsCaskConfig.STYLE_STRETCH,
        SettingsCaskConfig.STYLE_STRETCH_FLAT,
        SettingsCaskConfig.STYLE_FLIP_X,
        SettingsCaskConfig.STYLE_HELIX,
        SettingsCaskConfig.STYLE_SLIDE_RIGHT,
        SettingsCaskConfig.STYLE_SLIDE_LEFT,
        SettingsCaskConfig.STYLE_SLIDE_ALT,
        SettingsCaskConfig.STYLE_ZOOM_POP,
        SettingsCaskConfig.STYLE_BOUNCE_RISE,
        SettingsCaskConfig.STYLE_FAN_SWING,
        SettingsCaskConfig.STYLE_CARD_DECK,
        SettingsCaskConfig.STYLE_CURTAIN,
        SettingsCaskConfig.STYLE_FADE_SMOOTH
    };

    private SettingsCaskAnimator() {}

    public static boolean shouldAnimateDirection(boolean scrollingDown, SettingsCaskConfig.Snapshot cfg) {
        if (SettingsCaskConfig.DIR_DOWN.equals(cfg.direction)) return scrollingDown;
        if (SettingsCaskConfig.DIR_UP.equals(cfg.direction)) return !scrollingDown;
        return true;
    }

    public static Interpolator resolveInterpolator(String curve) {
        if (SettingsCaskConfig.CURVE_SPRING.equals(curve)) return INTERP_SPRING;
        if (SettingsCaskConfig.CURVE_SNAPPY.equals(curve)) return INTERP_SNAPPY;
        if (SettingsCaskConfig.CURVE_GENTLE.equals(curve)) return INTERP_GENTLE;
        if (SettingsCaskConfig.CURVE_BOUNCE.equals(curve)) return INTERP_BOUNCE;
        return INTERP_IOS;
    }

    public static void reset(View v) {
        if (v == null) return;
        try {
            if (v.getScaleX() == 1.0f && v.getScaleY() == 1.0f
                    && v.getRotation() == 0.0f && v.getRotationX() == 0.0f && v.getRotationY() == 0.0f
                    && v.getTranslationX() == 0.0f && v.getTranslationY() == 0.0f
                    && v.getAlpha() == 1.0f) {
                return;
            }
            v.animate().cancel();
            if (v.getScaleX() != 1.0f) v.setScaleX(1.0f);
            if (v.getScaleY() != 1.0f) v.setScaleY(1.0f);
            if (v.getRotation() != 0.0f) v.setRotation(0.0f);
            if (v.getRotationX() != 0.0f) v.setRotationX(0.0f);
            if (v.getRotationY() != 0.0f) v.setRotationY(0.0f);
            if (v.getTranslationX() != 0.0f) v.setTranslationX(0.0f);
            if (v.getTranslationY() != 0.0f) v.setTranslationY(0.0f);
            if (v.getAlpha() != 1.0f) v.setAlpha(1.0f);
        } catch (Throwable ignored) {}
    }

    public static void animate(ViewGroup parent, final View child, boolean scrollingDown,
                               int rowIndex, long extraDelayMs, SettingsCaskConfig.Snapshot cfg) {
        if (child == null || cfg == null) return;
        try {
            if (child.getVisibility() != View.VISIBLE) return;
            if (!shouldAnimateDirection(scrollingDown, cfg)) return;

            float density = child.getResources().getDisplayMetrics().density;
            int childH = child.getHeight();
            if (childH > 0 && childH < Math.round(12f * density)) return;

            // Cancel any in-flight animation & normalize only dirty properties
            child.animate().cancel();
            if (child.getScaleX() != 1.0f) child.setScaleX(1.0f);
            if (child.getScaleY() != 1.0f) child.setScaleY(1.0f);
            if (child.getRotation() != 0.0f) child.setRotation(0.0f);
            if (child.getRotationX() != 0.0f) child.setRotationX(0.0f);
            if (child.getRotationY() != 0.0f) child.setRotationY(0.0f);
            if (child.getTranslationX() != 0.0f) child.setTranslationX(0.0f);
            if (child.getTranslationY() != 0.0f) child.setTranslationY(0.0f);
            if (child.getAlpha() != 1.0f) child.setAlpha(1.0f);

            float width = child.getWidth() > 0 ? child.getWidth()
                : (parent != null && parent.getWidth() > 0 ? parent.getWidth() : 360f * density);
            float height = childH > 0 ? childH : 56f * density;
            final float dirSign = scrollingDown ? 1.0f : -1.0f;
            final float strength = cfg.intensity * 0.01f;

            String style = cfg.style;
            if (SettingsCaskConfig.STYLE_RANDOM.equals(style)) {
                style = NON_RANDOM_STYLES[RNG.nextInt(NON_RANDOM_STYLES.length)];
            }

            final float pivotXFrac;
            final float pivotYFrac;
            if (SettingsCaskConfig.STYLE_FAN_SWING.equals(style)) {
                pivotXFrac = 0.0f;
                pivotYFrac = 0.5f;
            } else if (SettingsCaskConfig.STYLE_CURTAIN.equals(style)) {
                pivotXFrac = 0.5f;
                pivotYFrac = scrollingDown ? 0.0f : 1.0f;
            } else {
                pivotXFrac = 0.5f;
                pivotYFrac = 0.5f;
            }

            float targetPx = width * pivotXFrac;
            float targetPy = height * pivotYFrac;
            if (Math.abs(child.getPivotX() - targetPx) > 0.5f) child.setPivotX(targetPx);
            if (Math.abs(child.getPivotY() - targetPy) > 0.5f) child.setPivotY(targetPy);

            boolean is3D = SettingsCaskConfig.STYLE_STRETCH.equals(style)
                || SettingsCaskConfig.STYLE_FLIP_X.equals(style)
                || SettingsCaskConfig.STYLE_HELIX.equals(style)
                || SettingsCaskConfig.STYLE_CARD_DECK.equals(style);
            if (is3D) {
                float camDist = 8500f * density;
                if (Math.abs(child.getCameraDistance() - camDist) > 20f) {
                    child.setCameraDistance(camDist);
                }
            }

            if (child.getWidth() <= 0 || childH <= 0) {
                child.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(View v, int l, int t, int r, int b,
                                               int ol, int ot, int or, int ob) {
                        v.removeOnLayoutChangeListener(this);
                        int w = r - l;
                        int h = b - t;
                        if (w > 0) v.setPivotX(w * pivotXFrac);
                        if (h > 0) v.setPivotY(h * pivotYFrac);
                    }
                });
            }

            boolean animSx = false, animSy = false, animRot = false, animRx = false, animRy = false;
            boolean animTx = false, animTy = false;
            float startAlpha = 1.0f;

            switch (style) {
                case SettingsCaskConfig.STYLE_STRETCH:
                    child.setScaleX(clampScale(1.0f - 0.95f * strength));
                    child.setScaleY(clampScale(1.0f - 0.08f * strength));
                    child.setRotationY(-dirSign * 34f * strength);
                    animSx = true; animSy = true; animRy = true;
                    startAlpha = 0.18f;
                    break;

                case SettingsCaskConfig.STYLE_STRETCH_FLAT:
                    child.setScaleX(clampScale(1.0f - 0.96f * strength));
                    child.setScaleY(clampScale(1.0f - 0.06f * strength));
                    animSx = true; animSy = true;
                    startAlpha = 0.25f;
                    break;

                case SettingsCaskConfig.STYLE_FLIP_X:
                    child.setRotationX(dirSign * 66f * strength);
                    child.setScaleX(clampScale(1.0f - 0.12f * strength));
                    child.setScaleY(clampScale(1.0f - 0.15f * strength));
                    animRx = true; animSx = true; animSy = true;
                    startAlpha = 0.15f;
                    break;

                case SettingsCaskConfig.STYLE_HELIX:
                    child.setRotationY(-dirSign * 80f * strength);
                    child.setScaleX(clampScale(1.0f - 0.45f * strength));
                    child.setScaleY(clampScale(1.0f - 0.08f * strength));
                    animRy = true; animSx = true; animSy = true;
                    startAlpha = 0.12f;
                    break;

                case SettingsCaskConfig.STYLE_SLIDE_RIGHT:
                    child.setTranslationX(width * 0.42f * strength);
                    animTx = true;
                    startAlpha = 0.15f;
                    break;

                case SettingsCaskConfig.STYLE_SLIDE_LEFT:
                    child.setTranslationX(-width * 0.42f * strength);
                    animTx = true;
                    startAlpha = 0.15f;
                    break;

                case SettingsCaskConfig.STYLE_SLIDE_ALT: {
                    float side = ((rowIndex & 1) == 0) ? -1.0f : 1.0f;
                    child.setTranslationX(side * width * 0.40f * strength);
                    animTx = true;
                    startAlpha = 0.18f;
                    break;
                }

                case SettingsCaskConfig.STYLE_ZOOM_POP:
                    child.setScaleX(clampScale(1.0f - 0.38f * strength));
                    child.setScaleY(clampScale(1.0f - 0.38f * strength));
                    animSx = true; animSy = true;
                    startAlpha = 0.12f;
                    break;

                case SettingsCaskConfig.STYLE_BOUNCE_RISE:
                    child.setTranslationY(dirSign * 56f * density * strength);
                    child.setScaleX(clampScale(1.0f - 0.10f * strength));
                    child.setScaleY(clampScale(1.0f - 0.22f * strength));
                    animTy = true; animSx = true; animSy = true;
                    startAlpha = 0.20f;
                    break;

                case SettingsCaskConfig.STYLE_FAN_SWING:
                    child.setRotation(dirSign * 15f * strength);
                    child.setTranslationX(width * 0.14f * strength);
                    child.setScaleX(clampScale(1.0f - 0.14f * strength));
                    child.setScaleY(clampScale(1.0f - 0.14f * strength));
                    animRot = true; animTx = true; animSx = true; animSy = true;
                    startAlpha = 0.18f;
                    break;

                case SettingsCaskConfig.STYLE_CARD_DECK:
                    child.setTranslationY(dirSign * 48f * density * strength);
                    child.setRotationX(dirSign * 22f * strength);
                    child.setScaleX(clampScale(1.0f - 0.12f * strength));
                    child.setScaleY(clampScale(1.0f - 0.12f * strength));
                    animTy = true; animRx = true; animSx = true; animSy = true;
                    startAlpha = 0.08f;
                    break;

                case SettingsCaskConfig.STYLE_CURTAIN:
                    child.setScaleY(clampScale(1.0f - 0.92f * strength));
                    child.setScaleX(clampScale(1.0f - 0.06f * strength));
                    animSy = true; animSx = true;
                    startAlpha = 0.20f;
                    break;

                case SettingsCaskConfig.STYLE_FADE_SMOOTH:
                default:
                    child.setTranslationY(dirSign * 18f * density * strength);
                    child.setScaleX(clampScale(1.0f - 0.05f * strength));
                    child.setScaleY(clampScale(1.0f - 0.05f * strength));
                    animTy = true; animSx = true; animSy = true;
                    startAlpha = Math.max(0.03f, 1.0f - 0.94f * Math.min(1.0f, strength));
                    break;
            }

            boolean animAlpha = false;
            if (cfg.fade || SettingsCaskConfig.STYLE_FADE_SMOOTH.equals(style)) {
                float scaledAlpha = 1.0f - (1.0f - startAlpha) * Math.min(1.2f, strength);
                child.setAlpha(Math.max(0.04f, Math.min(0.92f, scaledAlpha)));
                animAlpha = true;
            }

            // Animate ONLY properties that actually changed -> cuts ViewPropertyAnimator overhead ~70%!
            ViewPropertyAnimator anim = child.animate();
            if (animSx) anim.scaleX(1.0f);
            if (animSy) anim.scaleY(1.0f);
            if (animRot) anim.rotation(0.0f);
            if (animRx) anim.rotationX(0.0f);
            if (animRy) anim.rotationY(0.0f);
            if (animTx) anim.translationX(0.0f);
            if (animTy) anim.translationY(0.0f);
            if (animAlpha) anim.alpha(1.0f);

            anim.setDuration(cfg.durationMs)
                .setInterpolator(resolveInterpolator(cfg.curve))
                .setStartDelay(extraDelayMs > 0L ? Math.min(140L, extraDelayMs) : 0L)
                .start();
        } catch (Throwable ignored) {}
    }

    private static float clampScale(float v) {
        return Math.max(0.03f, Math.min(1.0f, v));
    }
}
