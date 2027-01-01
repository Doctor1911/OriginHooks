package com.originhooks.app.xposed.handlers.clocktemplates;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;

final class GlassClockView extends FrameLayout {
    private static final int FUSION_GLASS = 10;
    private float mBlurScale;
    private Bitmap mBlurSource;
    private float mBlurSourceScaleRatio;
    private WeakReference<ViewGroup> mBlurRootRef;
    private int mContentType;
    private final float[] mCx;
    private final float[] mCy;
    private final TextView[] mDigits;
    private final float[] mFontAndScale;
    private int mGlassBlurPct;
    private int mGlassFont;
    private int mGlassStrengthPct;
    private int mGlassTintMode;
    private final float[] mInkShiftY;
    private boolean mIsAod;
    private boolean mIsKeyguard;
    private int mLastAppliedPadH;
    private int mLastAppliedPadV;
    private float mLastAppliedScaleX;
    private float mLastAppliedTextSize;
    private final Paint mMeasurePaint;
    private int mMonetMode;
    private int mRenderMode;
    private final float[] mRot;
    private int mSpacingPct;
    private int mStretchXPct;
    private int mStretchYPct;
    private int mTemplateId;
    private String mTimeText;
    private final Rect mTmpBounds;
    private final RectF mVisualBounds;

    static final class GlassStyleSpec {
        final float baseScaleX;
        final float blur;
        final float diagShiftFrac;
        final float[] dyOffsets;
        final float maxHFrac;
        final float maxWFrac;
        final float opacity;
        final boolean overlapTopOverBottom;
        final float pairGapFrac;
        final float[] rotations;
        final float rowFactor;

        GlassStyleSpec(float f, float f2, float f3, float f4, float f5, float f6, float[] fArr, float[] fArr2, float f7, float f8, boolean z) {
            this.baseScaleX = f;
            this.maxWFrac = f2;
            this.maxHFrac = f3;
            this.rowFactor = f4;
            this.diagShiftFrac = f5;
            this.pairGapFrac = f6;
            this.dyOffsets = fArr;
            this.rotations = fArr2;
            this.blur = f7;
            this.opacity = f8;
            this.overlapTopOverBottom = z;
        }
    }

    static GlassStyleSpec specFor(int i) {
        if (i == 6) {
            return new GlassStyleSpec(0.98f, 0.56f, 0.58f, 0.56f, 0.055f, -0.025f, new float[]{0.0f, 0.0f, 0.0f, 0.0f}, new float[]{0.0f, 0.0f, 0.0f, 0.0f}, 0.105f, 0.285f, true);
        }
        if (i == 7) {
            return new GlassStyleSpec(1.0f, 0.58f, 0.56f, 0.72f, 0.145f, 0.015f, new float[]{0.068f, -0.058f, 0.048f, -0.022f}, new float[]{-2.2f, 1.4f, -1.2f, 2.0f}, 0.032f, 0.195f, false);
        }
        if (i == 8) {
            return new GlassStyleSpec(0.66f, 0.6f, 0.58f, 0.74f, 0.205f, 0.042f, new float[]{0.0f, 0.0f, 0.0f, 0.0f}, new float[]{0.0f, 0.0f, 0.0f, 0.0f}, 0.034f, 0.235f, false);
        }
        return new GlassStyleSpec(1.0f, 0.64f, 0.6f, 0.76f, 0.138f, 0.01f, new float[]{0.0f, 0.0f, 0.0f, 0.0f}, new float[]{0.0f, 0.0f, 0.0f, 0.0f}, 0.044f, 0.22f, false);
    }

    static Typeface typefaceFor(Context context, int i) {
        return typefaceFor(context, i, 0);
    }

    static Typeface typefaceFor(Context context, int i, int i2) {
        return FontBank.glassFontById(context, i2, i);
    }

    static void computeOpticalLayout(Typeface typeface, int i, int i2, String str, float f, float f2, float f3, float f4, float f5, boolean z, boolean z2, float f6, float[] fArr, float[] fArr2, float[] fArr3, float[] fArr4, float[] fArr5, RectF rectF, Paint paint, Rect rect) {
        float f7;
        float fClampF;
        double dPow;
        GlassStyleSpec glassStyleSpecSpecFor = specFor(i);
        if (i2 == 0) {
            f7 = glassStyleSpecSpecFor.baseScaleX;
        } else if (i2 == 9) {
            f7 = i == 8 ? 0.66f : 0.78f;
        } else if (i2 == 7) {
            f7 = 0.94f;
        } else {
            f7 = i == 8 ? 0.84f : glassStyleSpecSpecFor.baseScaleX;
        }
        if (!z2 || f <= 40.0f || f2 <= 30.0f) {
            fClampF = 1.0f;
        } else {
            float fMax = (f2 / Math.max(1.0f, f)) / (i == 6 ? 0.86f : 0.96f);
            if (fMax >= 1.0f) {
                dPow = Math.pow(fMax, -0.78d);
            } else {
                dPow = Math.pow(fMax, -0.24d);
            }
            fClampF = TemplateConfig.clampF((float) dPow, 0.42f, 1.16f);
        }
        float fClampF2 = TemplateConfig.clampF(f7 * fClampF * (f3 / Math.max(0.55f, f4)), 0.3f, 1.45f);
        float fClampF3 = TemplateConfig.clampF(f5, 0.72f, 1.38f);
        paint.setTypeface(typeface);
        paint.setTextScaleX(fClampF2);
        float fMax2 = Math.max(24.0f, 0.74f * f2);
        paint.setTextSize(fMax2);
        Paint.FontMetrics fontMetrics = paint.getFontMetrics();
        float f8 = (fontMetrics.ascent + fontMetrics.descent) * 0.5f;
        float[] fArr6 = new float[4];
        float[] fArr7 = new float[4];
        float[] fArr8 = new float[4];
        int i3 = 0;
        float f9 = 0.0f;
        for (int i4 = 4; i3 < i4; i4 = 4) {
            String strValueOf = String.valueOf(str.charAt(i3));
            paint.getTextBounds(strValueOf, 0, 1, rect);
            fArr6[i3] = Math.max(rect.width(), paint.measureText(strValueOf) * 0.82f);
            fArr7[i3] = Math.max(8.0f, rect.height());
            fArr8[i3] = ((rect.top + rect.bottom) * 0.5f) - f8;
            float f10 = fArr6[i3];
            if (f10 > f9) {
                f9 = f10;
            }
            i3++;
        }
        float fMax3 = Math.max(fArr7[0], fArr7[1]);
        float fMax4 = Math.max(fArr7[2], fArr7[3]);
        float f11 = (fMax3 + fMax4) * 0.5f;
        float fMax5 = Math.max(fMax2 * fClampF2 * 0.24f, f9 * 0.48f);
        for (int i5 = 0; i5 < 4; i5++) {
            if (fArr6[i5] < fMax5) {
                fArr6[i5] = fMax5;
            }
        }
        float f12 = glassStyleSpecSpecFor.pairGapFrac * fMax2 * fClampF3;
        float fMax6 = Math.max(fArr6[0] + f12 + fArr6[1], fArr6[2] + f12 + fArr6[3]);
        float fMin = Math.min(glassStyleSpecSpecFor.diagShiftFrac * f, glassStyleSpecSpecFor.diagShiftFrac * 2.25f * fMax6) * TemplateConfig.clampF(fClampF3, 0.8f, 1.25f);
        float fMax7 = Math.max(0.0f, Math.max(-glassStyleSpecSpecFor.dyOffsets[0], -glassStyleSpecSpecFor.dyOffsets[1])) * fMax2;
        float fMax8 = Math.max(0.0f, Math.max(glassStyleSpecSpecFor.dyOffsets[2], glassStyleSpecSpecFor.dyOffsets[3])) * fMax2;
        float f13 = f11 * glassStyleSpecSpecFor.rowFactor * fClampF3;
        float fClampF4 = TemplateConfig.clampF(Math.min((0.92f * f) / Math.max(1.0f, fMax6 + (fMin * 2.0f)), Math.max(16.0f, (f2 - (2.0f * f6)) * 0.93f) / Math.max(1.0f, ((((fMax3 * 0.5f) + f13) + (fMax4 * 0.5f)) + fMax7) + fMax8)), 0.14f, 3.0f);
        float f14 = fMax2 * fClampF4;
        float f15 = fMax3 * fClampF4;
        float f16 = fMax4 * fClampF4;
        float f17 = f12 * fClampF4;
        float f18 = f13 * fClampF4;
        float f19 = fMin * fClampF4;
        float f20 = fMax7 * fClampF4;
        float f21 = fMax8 * fClampF4;
        for (int i6 = 0; i6 < 4; i6++) {
            fArr6[i6] = fArr6[i6] * fClampF4;
            fArr8[i6] = fArr8[i6] * fClampF4;
        }
        float f22 = fArr6[0];
        float f23 = fArr6[1];
        float f24 = f22 + f17 + f23;
        float f25 = fArr6[2];
        float f26 = fArr6[3];
        float f27 = f25 + f17 + f26;
        float f28 = f15 * 0.5f;
        float f29 = f16 * 0.5f;
        float f30 = f28 + f18 + f29 + f20 + f21;
        float f31 = f * 0.5f;
        float f32 = (z ? f6 : (f2 - f30) * 0.5f) + f20 + f28;
        float f33 = f32 + f18;
        float f34 = f31 - f19;
        float f35 = f31 + f19;
        float f36 = f24 * 0.5f;
        float f37 = f27 * 0.5f;
        float f38 = 0.04f * f;
        float f39 = f * 0.96f;
        if (f34 - f36 < f38) {
            f34 = f38 + f36;
        }
        if (f35 + f37 > f39) {
            f35 = f39 - f37;
        }
        fArr[0] = (f34 - f36) + (f22 * 0.5f);
        fArr[1] = (f34 + f36) - (f23 * 0.5f);
        fArr[2] = (f35 - f37) + (f25 * 0.5f);
        fArr[3] = (f35 + f37) - (f26 * 0.5f);
        fArr2[0] = f32 + (glassStyleSpecSpecFor.dyOffsets[0] * f14);
        fArr2[1] = f32 + (glassStyleSpecSpecFor.dyOffsets[1] * f14);
        fArr2[2] = (glassStyleSpecSpecFor.dyOffsets[2] * f14) + f33;
        fArr2[3] = f33 + (glassStyleSpecSpecFor.dyOffsets[3] * f14);
        for (int i7 = 0; i7 < 4; i7++) {
            fArr3[i7] = glassStyleSpecSpecFor.rotations[i7];
            if (fArr5 != null) {
                fArr5[i7] = fArr8[i7];
            }
        }
        fArr4[0] = f14;
        fArr4[1] = fClampF2;
        if (rectF != null) {
            rectF.set(Math.min(fArr[0] - (fArr6[0] * 0.5f), fArr[2] - (fArr6[2] * 0.5f)), Math.min(fArr2[0], fArr2[1]) - f28, Math.max(fArr[1] + (fArr6[1] * 0.5f), fArr[3] + (fArr6[3] * 0.5f)), Math.max(fArr2[2], fArr2[3]) + f29);
        }
    }

    GlassClockView(Context context, int i, boolean z) {
        super(context);
        this.mDigits = new TextView[4];
        this.mMeasurePaint = new Paint(1);
        this.mTmpBounds = new Rect();
        this.mVisualBounds = new RectF();
        this.mCx = new float[4];
        this.mCy = new float[4];
        this.mRot = new float[4];
        this.mInkShiftY = new float[4];
        this.mFontAndScale = new float[2];
        this.mTemplateId = 5;
        this.mGlassFont = 0;
        this.mRenderMode = 0;
        this.mMonetMode = 0;
        this.mTimeText = "1551";
        this.mStretchXPct = 100;
        this.mStretchYPct = 100;
        this.mSpacingPct = 100;
        this.mGlassStrengthPct = 100;
        this.mGlassBlurPct = 100;
        this.mGlassTintMode = 0;
        this.mIsAod = false;
        this.mBlurScale = 1.0f;
        this.mBlurSource = null;
        this.mBlurSourceScaleRatio = 1.0f;
        this.mBlurRootRef = null;
        this.mLastAppliedTextSize = -1.0f;
        this.mLastAppliedScaleX = -1.0f;
        this.mLastAppliedPadH = -1;
        this.mLastAppliedPadV = -1;
        this.mContentType = i;
        this.mIsKeyguard = z;
        setClipChildren(false);
        setClipToPadding(false);
        for (int i2 = 0; i2 < 4; i2++) {
            TextView textView = new TextView(context);
            textView.setSingleLine(true);
            textView.setIncludeFontPadding(false);
            textView.setGravity(17);
            textView.setTextColor(-655691012);
            textView.setShadowLayer(0.0f, 0.0f, 0.0f, 0);
            try {
                textView.getClass().getMethod("setNightMode", Integer.TYPE).invoke(textView, 0);
            } catch (Throwable unused) {
            }
            this.mDigits[i2] = textView;
            addView(textView, new FrameLayout.LayoutParams(-2, -2));
        }
    }

    void update(TemplateConfig.Snapshot snapshot, String str, int i, boolean z, boolean z2, float f) {
        String strSanitizeDigits = sanitizeDigits(str);
        boolean z3 = true;
        boolean z4 = this.mTemplateId != snapshot.templateId;
        boolean z5 = this.mGlassFont != snapshot.glassFont;
        boolean z6 = (this.mRenderMode == snapshot.glassRenderMode && this.mMonetMode == snapshot.monetMode) ? false : true;
        boolean z7 = (!z4 && !z5 && this.mTimeText.equals(strSanitizeDigits) && this.mStretchXPct == snapshot.stretchXPct && this.mStretchYPct == snapshot.stretchYPct && this.mSpacingPct == snapshot.spacingPct) ? false : true;
        if (!z4 && !z6 && this.mGlassStrengthPct == snapshot.glassStrengthPct && this.mGlassBlurPct == snapshot.glassBlurPct && this.mGlassTintMode == snapshot.glassTintMode && this.mContentType == i && this.mIsKeyguard == z && this.mIsAod == z2 && Math.abs(this.mBlurScale - f) <= 0.01f) {
            z3 = false;
        }
        this.mTemplateId = snapshot.templateId;
        this.mGlassFont = snapshot.glassFont;
        this.mRenderMode = snapshot.glassRenderMode;
        this.mMonetMode = snapshot.monetMode;
        this.mTimeText = strSanitizeDigits;
        this.mStretchXPct = snapshot.stretchXPct;
        this.mStretchYPct = snapshot.stretchYPct;
        this.mSpacingPct = snapshot.spacingPct;
        this.mGlassStrengthPct = snapshot.glassStrengthPct;
        this.mGlassBlurPct = snapshot.glassBlurPct;
        this.mGlassTintMode = snapshot.glassTintMode;
        this.mContentType = i;
        this.mIsKeyguard = z;
        this.mIsAod = z2;
        this.mBlurScale = f;
        for (int i2 = 0; i2 < 4; i2++) {
            String strValueOf = String.valueOf(strSanitizeDigits.charAt(i2));
            if (!strValueOf.equals(this.mDigits[i2].getText().toString())) {
                this.mDigits[i2].setText(strValueOf);
            }
        }
        if (z4 || z5) {
            applyTypefaceAndZOrder();
        }
        if (z7) {
            requestLayout();
        }
        if (z3 || !OriginGlassHelper.isSupported()) {
            applyOriginGlass();
        }
    }

    void updateBlurSource(Bitmap bitmap, float scaleRatio, ViewGroup rootView) {
        this.mBlurSource = bitmap;
        this.mBlurSourceScaleRatio = scaleRatio > 0.01f ? scaleRatio : 1.0f;
        this.mBlurRootRef = rootView != null ? new WeakReference<>(rootView) : null;
        syncVibrancyBackgrounds();
    }

    void syncVibrancyBackgrounds() {
        if (this.mIsKeyguard || this.mIsAod || this.mRenderMode == 1 || this.mContentType != 1) {
            return;
        }
        Bitmap bmp = this.mBlurSource;
        if (bmp == null || bmp.isRecycled()) {
            return;
        }
        int bmpW = bmp.getWidth();
        int bmpH = bmp.getHeight();
        if (bmpW <= 0 || bmpH <= 0) {
            return;
        }
        ViewGroup rootView = this.mBlurRootRef != null ? this.mBlurRootRef.get() : null;
        float scale = this.mBlurSourceScaleRatio > 0.01f ? this.mBlurSourceScaleRatio : 1.0f;
        for (int i = 0; i < 4; i++) {
            TextView digit = this.mDigits[i];
            if (digit == null || digit.getWidth() <= 0 || digit.getHeight() <= 0) {
                continue;
            }
            float left = digit.getLeft() + digit.getTranslationX();
            float top = digit.getTop() + digit.getTranslationY();
            float right = left + digit.getWidth();
            float bottom = top + digit.getHeight();
            ViewParent parent = digit.getParent();
            int guard = 0;
            while (parent instanceof View && parent != rootView && guard < 12) {
                View pv = (View) parent;
                left += pv.getLeft() + pv.getTranslationX();
                top += pv.getTop() + pv.getTranslationY();
                right += pv.getLeft() + pv.getTranslationX();
                bottom += pv.getTop() + pv.getTranslationY();
                parent = pv.getParent();
                guard++;
            }
            int sl = Math.max(0, Math.min(bmpW, Math.round(left * scale)));
            int st = Math.max(0, Math.min(bmpH, Math.round(top * scale)));
            int sr = Math.max(sl, Math.min(bmpW, Math.round(right * scale)));
            int sb = Math.max(st, Math.min(bmpH, Math.round(bottom * scale)));
            Rect subset = (sr > sl && sb > st) ? new Rect(sl, st, sr, sb) : new Rect(0, 0, bmpW, bmpH);
            OriginGlassHelper.setVibrancyBackground(digit, bmp, subset);
        }
    }

    void setAodMode(boolean z) {
        if (this.mIsAod != z) {
            this.mIsAod = z;
            applyOriginGlass();
        }
    }

    void getVisualContentRect(RectF rectF) {
        if (this.mVisualBounds.isEmpty()) {
            rectF.set(0.0f, 0.0f, getWidth(), getHeight());
        } else {
            rectF.set(this.mVisualBounds);
        }
    }

    private void applyTypefaceAndZOrder() {
        Typeface typefaceTypefaceFor = typefaceFor(getContext(), this.mTemplateId, this.mGlassFont);
        float f = getResources().getDisplayMetrics().density;
        for (int i = 0; i < 4; i++) {
            this.mDigits[i].setTypeface(typefaceTypefaceFor);
            this.mDigits[i].setElevation(0.0f);
        }
        this.mLastAppliedTextSize = -1.0f;
        if (!specFor(this.mTemplateId).overlapTopOverBottom) {
            for (int i2 = 0; i2 < 4; i2++) {
                this.mDigits[i2].bringToFront();
            }
            return;
        }
        this.mDigits[2].bringToFront();
        this.mDigits[3].bringToFront();
        this.mDigits[0].bringToFront();
        this.mDigits[1].bringToFront();
        float f2 = f * 2.0f;
        this.mDigits[0].setElevation(f2);
        this.mDigits[1].setElevation(f2);
    }

    void applyOriginGlass() {
        int i;
        int i2 = 0;
        if (this.mIsAod) {
            while (i2 < 4) {
                OriginGlassHelper.applyGlass(this.mDigits[i2], this.mContentType, 0.04f, -1, 0.25f, FUSION_GLASS, this.mBlurScale, this.mIsKeyguard, true, 1.0f, 1.0f);
                i2++;
            }
            return;
        }
        if (this.mRenderMode == 1) {
            float f = getResources().getDisplayMetrics().density;
            MonetPalette monetPaletteResolve = MonetPalette.resolve(getContext(), this.mMonetMode);
            int i3 = this.mMonetMode;
            if (i3 == 1) {
                i = monetPaletteResolve.accentFill;
            } else if (i3 == 2) {
                i = monetPaletteResolve.lightFill;
            } else {
                i = i3 != 3 ? monetPaletteResolve.softFill : -1;
            }
            while (i2 < 4) {
                OriginGlassHelper.clearGlass(this.mDigits[i2]);
                this.mDigits[i2].setTextColor(i);
                this.mDigits[i2].setShadowLayer(3.0f * f, 0.0f, 1.2f * f, 1140850688);
                this.mDigits[i2].invalidate();
                i2++;
            }
            return;
        }
        GlassStyleSpec glassStyleSpecSpecFor = specFor(this.mTemplateId);
        int iResolveGlassTint = MonetPalette.resolveGlassTint(getContext(), this.mGlassTintMode);
        float f2 = this.mGlassBlurPct / 100.0f;
        float f3 = this.mGlassStrengthPct / 100.0f;
        int i4 = 0;
        while (i4 < 4) {
            this.mDigits[i4].setShadowLayer(0.0f, 0.0f, 0.0f, 0);
            int i5 = i4;
            OriginGlassHelper.applyGlass(this.mDigits[i4], this.mContentType, glassStyleSpecSpecFor.blur, iResolveGlassTint, glassStyleSpecSpecFor.opacity, FUSION_GLASS, this.mBlurScale, this.mIsKeyguard, false, f2, f3);
            if (!OriginGlassHelper.isSupported()) {
                float f4 = getResources().getDisplayMetrics().density;
                this.mDigits[i5].setTextColor(-1863650049);
                this.mDigits[i5].setShadowLayer(4.0f * f4, 0.0f, f4 * 1.5f, 1442840575);
            }
            i4 = i5 + 1;
        }
        syncVibrancyBackgrounds();
    }

    void onSensorRimLight(int i) {
        if (this.mIsAod || this.mRenderMode == 1) {
            return;
        }
        for (int i2 = 0; i2 < 4; i2++) {
            OriginGlassHelper.updateRimLight(this.mDigits[i2], i);
        }
    }

    void clearGlass() {
        for (int i = 0; i < 4; i++) {
            OriginGlassHelper.clearGlass(this.mDigits[i]);
        }
        this.mBlurSource = null;
        this.mBlurRootRef = null;
    }

    @Override // android.view.ViewGroup, android.view.View
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyTypefaceAndZOrder();
        post(new Runnable() { // from class: ru.endge.clocktemplates.GlassClockView.1
            @Override // java.lang.Runnable
            public void run() {
                if (GlassClockView.this.isAttachedToWindow()) {
                    GlassClockView.this.applyOriginGlass();
                }
            }
        });
    }

    @Override // android.view.ViewGroup, android.view.View
    protected void onDetachedFromWindow() {
        clearGlass();
        super.onDetachedFromWindow();
    }

    @Override // android.widget.FrameLayout, android.view.View
    protected void onMeasure(int i, int i2) {
        int size = View.MeasureSpec.getSize(i);
        int size2 = View.MeasureSpec.getSize(i2);
        if (size >= 16 && size2 >= 16) {
            computeOpticalLayout(typefaceFor(getContext(), this.mTemplateId, this.mGlassFont), this.mTemplateId, this.mGlassFont, this.mTimeText, size, size2, this.mStretchXPct / 100.0f, this.mStretchYPct / 100.0f, this.mSpacingPct / 100.0f, false, true, getResources().getDisplayMetrics().density * 2.0f, this.mCx, this.mCy, this.mRot, this.mFontAndScale, this.mInkShiftY, this.mVisualBounds, this.mMeasurePaint, this.mTmpBounds);
            float[] fArr = this.mFontAndScale;
            float f = fArr[0];
            float f2 = fArr[1];
            int iRound = Math.round(0.3f * f);
            int iRound2 = Math.round(0.16f * f);
            if (Math.abs(this.mLastAppliedTextSize - f) > 0.5f || Math.abs(this.mLastAppliedScaleX - f2) > 0.01f || this.mLastAppliedPadH != iRound || this.mLastAppliedPadV != iRound2) {
                this.mLastAppliedTextSize = f;
                this.mLastAppliedScaleX = f2;
                this.mLastAppliedPadH = iRound;
                this.mLastAppliedPadV = iRound2;
                for (int i3 = 0; i3 < 4; i3++) {
                    TextView textView = this.mDigits[i3];
                    textView.setTextSize(0, f);
                    textView.setTextScaleX(f2);
                    textView.setPadding(iRound, iRound2, iRound, iRound2);
                }
            }
            int iMakeMeasureSpec = View.MeasureSpec.makeMeasureSpec(0, 0);
            for (int i4 = 0; i4 < 4; i4++) {
                this.mDigits[i4].measure(iMakeMeasureSpec, iMakeMeasureSpec);
            }
        }
        setMeasuredDimension(size, size2);
    }

    @Override // android.widget.FrameLayout, android.view.ViewGroup, android.view.View
    protected void onLayout(boolean z, int i, int i2, int i3, int i4) {
        int i5 = i4 - i2;
        if (i3 - i < 16 || i5 < 16) {
            return;
        }
        for (int i6 = 0; i6 < 4; i6++) {
            TextView textView = this.mDigits[i6];
            int measuredWidth = textView.getMeasuredWidth();
            int measuredHeight = textView.getMeasuredHeight();
            float f = measuredWidth * 0.5f;
            int iRound = Math.round(this.mCx[i6] - f);
            float f2 = measuredHeight * 0.5f;
            int iRound2 = Math.round((this.mCy[i6] - this.mInkShiftY[i6]) - f2);
            textView.layout(iRound, iRound2, measuredWidth + iRound, measuredHeight + iRound2);
            textView.setPivotX(f);
            textView.setPivotY(f2);
            textView.setRotation(this.mRot[i6]);
        }
        syncVibrancyBackgrounds();
    }

    private static String sanitizeDigits(String str) {
        if (str == null) {
            return "1200";
        }
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < str.length() && sb.length() < 4; i++) {
            char cCharAt = str.charAt(i);
            if (cCharAt >= '0' && cCharAt <= '9') {
                sb.append(cCharAt);
            }
        }
        while (sb.length() < 4) {
            sb.insert(0, '0');
        }
        return sb.toString();
    }
}
