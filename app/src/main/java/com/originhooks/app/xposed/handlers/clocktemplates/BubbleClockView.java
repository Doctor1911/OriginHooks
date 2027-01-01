package com.originhooks.app.xposed.handlers.clocktemplates;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.view.View;

final class BubbleClockView extends View {
    private Typeface mBagel;
    private String mDigits;
    private final Paint mDotPaint;
    private final Paint mFill;
    private Typeface mFredoka;
    private boolean mIsAod;
    private final boolean mMiniMode;
    private Typeface mModak;
    private int mMonetMode;
    private int mOutlinePct;
    private final Path mPath;
    private final RectF mRectF;
    private final Paint mShine;
    private final Path mShinePath;
    private int mSpacingPct;
    private int mStretchXPct;
    private int mStretchYPct;
    private final Paint mStroke;
    private int mTemplateId;
    private final Rect mTextBounds;
    private final RectF mVisualBounds;

    BubbleClockView(Context context, boolean z) {
        super(context);
        this.mTemplateId = 1;
        this.mDigits = "1551";
        this.mMonetMode = 0;
        this.mStretchXPct = 100;
        this.mStretchYPct = 100;
        this.mSpacingPct = 100;
        this.mOutlinePct = 100;
        this.mIsAod = false;
        Paint paint = new Paint(1);
        this.mFill = paint;
        Paint paint2 = new Paint(1);
        this.mStroke = paint2;
        Paint paint3 = new Paint(1);
        this.mShine = paint3;
        Paint paint4 = new Paint(1);
        this.mDotPaint = paint4;
        this.mPath = new Path();
        this.mShinePath = new Path();
        this.mTextBounds = new Rect();
        this.mRectF = new RectF();
        this.mVisualBounds = new RectF();
        this.mMiniMode = z;
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint2.setStyle(Paint.Style.STROKE);
        paint2.setStrokeCap(Paint.Cap.ROUND);
        paint2.setStrokeJoin(Paint.Join.ROUND);
        paint2.setTextAlign(Paint.Align.CENTER);
        paint3.setStyle(Paint.Style.STROKE);
        paint3.setStrokeCap(Paint.Cap.ROUND);
        paint3.setStrokeJoin(Paint.Join.ROUND);
        paint4.setStyle(Paint.Style.FILL);
        setWillNotDraw(false);
        if (Build.VERSION.SDK_INT >= 29) {
            setForceDarkAllowed(false);
        }
        try {
            getClass().getMethod("setNightMode", Integer.TYPE).invoke(this, 0);
        } catch (Throwable unused) {
        }
    }

    void update(TemplateConfig.Snapshot snapshot, String str, boolean z) {
        update(snapshot.templateId, str, snapshot.monetMode, snapshot.stretchXPct, snapshot.stretchYPct, snapshot.spacingPct, snapshot.outlinePct, z);
    }

    void update(int i, String str, int i2, int i3, int i4, int i5, int i6, boolean z) {
        String strSanitizeDigits = sanitizeDigits(str);
        boolean z2 = (this.mTemplateId == i && this.mDigits.equals(strSanitizeDigits) && this.mMonetMode == i2 && this.mStretchXPct == i3 && this.mStretchYPct == i4 && this.mSpacingPct == i5 && this.mOutlinePct == i6 && this.mIsAod == z) ? false : true;
        this.mTemplateId = i;
        this.mDigits = strSanitizeDigits;
        this.mMonetMode = i2;
        this.mStretchXPct = i3;
        this.mStretchYPct = i4;
        this.mSpacingPct = i5;
        this.mOutlinePct = i6;
        this.mIsAod = z;
        if (z2) {
            invalidate();
        }
    }

    void setAodMode(boolean z) {
        if (this.mIsAod != z) {
            this.mIsAod = z;
            invalidate();
        }
    }

    void getVisualContentRect(RectF rectF) {
        if (this.mVisualBounds.isEmpty()) {
            rectF.set(0.0f, 0.0f, getWidth(), getHeight());
        } else {
            rectF.set(this.mVisualBounds);
        }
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

    private Typeface getModak() {
        if (this.mModak == null) {
            this.mModak = FontBank.modak(getContext());
        }
        return this.mModak;
    }

    private Typeface getBagel() {
        if (this.mBagel == null) {
            this.mBagel = FontBank.bagel(getContext());
        }
        return this.mBagel;
    }

    private Typeface getFredoka() {
        if (this.mFredoka == null) {
            this.mFredoka = FontBank.fredoka(getContext());
        }
        return this.mFredoka;
    }

    @Override // android.view.View
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width < 8.0f || height < 8.0f) {
            return;
        }
        MonetPalette monetPaletteResolve = MonetPalette.resolve(getContext(), this.mMonetMode);
        int i = this.mIsAod ? -1 : monetPaletteResolve.lightFill;
        int i2 = this.mIsAod ? -654311425 : monetPaletteResolve.accentFill;
        int i3 = this.mIsAod ? -1 : monetPaletteResolve.softFill;
        int i4 = this.mIsAod ? -16777216 : monetPaletteResolve.outlineDark;
        String strSubstring = this.mDigits.substring(0, 2);
        String strSubstring2 = this.mDigits.substring(2, 4);
        boolean z = this.mMiniMode;
        float f = z ? 1.0f : this.mStretchXPct / 100.0f;
        float f2 = z ? 1.0f : this.mStretchYPct / 100.0f;
        float f3 = z ? 1.0f : this.mSpacingPct / 100.0f;
        float f4 = z ? 1.0f : this.mOutlinePct / 100.0f;
        this.mVisualBounds.setEmpty();
        int i5 = this.mTemplateId;
        if (i5 == 1) {
            drawZephyrModak(canvas, width, height, strSubstring, strSubstring2, i, i2, i4, f, f2, f3, f4);
            return;
        }
        if (i5 == 2) {
            drawBalloonsFredoka(canvas, width, height, strSubstring, strSubstring2, i, i2, f, f2, f3);
        } else if (i5 == 3) {
            drawMosaicBagel(canvas, width, height, this.mDigits, i, i2, i4, f, f2, f3, f4);
        } else {
            drawStretched(canvas, width, height, this.mDigits, i3, f, f2, f3);
        }
    }

    private float computeAutoScaleX(float f, float f2, float f3, float f4, float f5) {
        double dPow;
        float fMax = f4 / Math.max(0.55f, f5);
        if (this.mMiniMode || f <= 40.0f || f2 <= 30.0f) {
            return TemplateConfig.clampF(fMax, 0.55f, 1.5f);
        }
        float fMax2 = (f2 / Math.max(1.0f, f)) / f3;
        if (fMax2 >= 1.0f) {
            dPow = Math.pow(fMax2, -0.72d);
        } else {
            dPow = Math.pow(fMax2, -0.22d);
        }
        return TemplateConfig.clampF(fMax * TemplateConfig.clampF((float) dPow, 0.45f, 1.15f), 0.38f, 1.45f);
    }

    private void drawZephyrModak(Canvas canvas, float f, float f2, String str, String str2, int i, int i2, int i3, float f3, float f4, float f5, float f6) {
        float fMax;
        Typeface modak = getModak();
        float fComputeAutoScaleX = computeAutoScaleX(f, f2, 0.95f, f3, f4);
        this.mFill.setTypeface(modak);
        this.mStroke.setTypeface(modak);
        this.mFill.setLetterSpacing(-0.015f);
        this.mStroke.setLetterSpacing(-0.015f);
        this.mFill.setTextScaleX(fComputeAutoScaleX);
        this.mStroke.setTextScaleX(fComputeAutoScaleX);
        float fMax2 = Math.max(16.0f, 0.62f * f2);
        this.mFill.setTextSize(fMax2);
        this.mStroke.setTextSize(fMax2);
        this.mFill.getTextBounds("58", 0, 2, this.mTextBounds);
        float fMax3 = Math.max(10.0f, this.mTextBounds.height());
        float fMax4 = Math.max(this.mFill.measureText(str), this.mFill.measureText(str2));
        float fClampF = TemplateConfig.clampF(f5, 0.72f, 1.32f) * 0.86f;
        boolean z = this.mMiniMode;
        float fMin = fMax2 * Math.min(((z ? 0.88f : 0.86f) * f) / Math.max(1.0f, fMax4), (f2 * (z ? 0.88f : 0.86f)) / Math.max(1.0f, fMax3 * (fClampF + 1.0f)));
        this.mFill.setTextSize(fMin);
        this.mStroke.setTextSize(fMin);
        this.mFill.getTextBounds("58", 0, 2, this.mTextBounds);
        float fMax5 = Math.max(8.0f, this.mTextBounds.height());
        float fMax6 = Math.max(this.mFill.measureText(str), this.mFill.measureText(str2));
        float f7 = f * 0.5f;
        float f8 = fClampF * fMax5;
        float f9 = (this.mTextBounds.top + this.mTextBounds.bottom) * 0.5f;
        float f10 = f2 * 0.5f;
        float f11 = (f10 - (0.52f * f8)) - f9;
        float f12 = ((0.48f * f8) + f10) - f9;
        float f13 = fMax6 * 0.5f;
        float f14 = (fMax5 + f8) * 0.5f;
        this.mVisualBounds.set(f7 - f13, f10 - f14, f13 + f7, f10 + f14);
        if (f6 <= 0.01f || this.mIsAod) {
            fMax = 0.0f;
        } else {
            fMax = Math.max(this.mMiniMode ? 1.5f : 3.5f, fMin * 0.056f * f6);
        }
        this.mStroke.setStrokeWidth(fMax);
        this.mStroke.setColor(i3);
        this.mFill.setShader(null);
        if (fMax > 0.0f) {
            canvas.drawText(str2, f7, f12, this.mStroke);
        }
        this.mFill.setColor(i2);
        canvas.drawText(str2, f7, f12, this.mFill);
        if (fMax > 0.0f) {
            canvas.drawText(str, f7, f11, this.mStroke);
        }
        this.mFill.setColor(i);
        canvas.drawText(str, f7, f11, this.mFill);
        this.mFill.setTextScaleX(1.0f);
        this.mStroke.setTextScaleX(1.0f);
    }

    private void drawBalloonsFredoka(Canvas canvas, float f, float f2, String str, String str2, int i, int i2, float f3, float f4, float f5) {
        Typeface fredoka = getFredoka();
        float fComputeAutoScaleX = computeAutoScaleX(f, f2, 0.95f, f3, f4);
        this.mFill.setTypeface(fredoka);
        this.mFill.setLetterSpacing(0.01f);
        this.mFill.setTextScaleX(fComputeAutoScaleX);
        float fMax = Math.max(16.0f, 0.62f * f2);
        this.mFill.setTextSize(fMax);
        this.mFill.getTextBounds("58", 0, 2, this.mTextBounds);
        float fMax2 = Math.max(10.0f, this.mTextBounds.height());
        float fMax3 = Math.max(this.mFill.measureText(str), this.mFill.measureText(str2));
        float fClampF = TemplateConfig.clampF(f5, 0.78f, 1.32f) * 1.14f;
        boolean z = this.mMiniMode;
        float fMin = fMax * Math.min(((z ? 0.86f : 0.88f) * f) / Math.max(1.0f, fMax3), (f2 * (z ? 0.88f : 0.94f)) / Math.max(1.0f, fMax2 * (fClampF + 1.0f)));
        this.mFill.setTextSize(fMin);
        this.mFill.getTextBounds("58", 0, 2, this.mTextBounds);
        float f6 = f * 0.5f;
        float fMax4 = Math.max(8.0f, this.mTextBounds.height()) * fClampF;
        float f7 = (this.mTextBounds.top + this.mTextBounds.bottom) * 0.5f;
        float f8 = f2 * 0.5f;
        float f9 = fMax4 * 0.5f;
        float f10 = fMin * 0.03f * f5;
        drawBalloonPair(canvas, str, f6, (f8 - f9) - f7, f10, i, MonetPalette.blend(i, -1, 0.25f), true);
        drawBalloonPair(canvas, str2, f6, (f8 + f9) - f7, f10, i2, MonetPalette.blend(i2, -1, 0.14f), false);
        this.mFill.setTextScaleX(1.0f);
    }

    private void drawBalloonPair(Canvas canvas, String str, float f, float f2, float f3, int i, int i2, boolean z) {
        char cCharAt = str.charAt(0);
        char cCharAt2 = str.charAt(1);
        float fMeasureText = this.mFill.measureText(String.valueOf(cCharAt));
        float fMeasureText2 = this.mFill.measureText(String.valueOf(cCharAt2));
        float f4 = f - (((fMeasureText + fMeasureText2) + f3) * 0.5f);
        float f5 = fMeasureText * 0.5f;
        float f6 = f4 + f5;
        drawBalloonDigit(canvas, cCharAt, f6, f2, i, i2, z);
        drawBalloonDigit(canvas, cCharAt2, f5 + f6 + f3 + (fMeasureText2 * 0.5f), f2, i, i2, z);
    }

    private void drawBalloonDigit(Canvas canvas, char c, float f, float f2, int i, int i2, boolean z) {
        String strValueOf = String.valueOf(c);
        this.mPath.reset();
        this.mFill.getTextPath(strValueOf, 0, 1, f, f2, this.mPath);
        this.mPath.computeBounds(this.mRectF, true);
        if (this.mRectF.width() < 2.0f || this.mRectF.height() < 2.0f) {
            return;
        }
        this.mVisualBounds.union(this.mRectF);
        this.mFill.setShader(new LinearGradient(this.mRectF.left, this.mRectF.top, this.mRectF.left, this.mRectF.bottom, i2, MonetPalette.blend(i, -16777216, z ? 0.03f : 0.07f), Shader.TileMode.CLAMP));
        canvas.drawPath(this.mPath, this.mFill);
        this.mFill.setShader(null);
        if (this.mIsAod) {
            return;
        }
        canvas.save();
        canvas.clipPath(this.mPath);
        this.mShine.setStrokeWidth(Math.max(this.mMiniMode ? 1.2f : 2.8f, Math.min(this.mRectF.width(), this.mRectF.height()) * 0.082f));
        this.mShine.setColor(z ? -1 : -335544321);
        drawSpecularForDigit(canvas, c, this.mRectF);
        canvas.restore();
    }

    private void drawSpecularForDigit(Canvas canvas, char c, RectF rectF) {
        float f = rectF.left;
        float f2 = rectF.top;
        float fWidth = rectF.width();
        float fHeight = rectF.height();
        this.mShinePath.reset();
        switch (c) {
            case '0':
                this.mShinePath.moveTo(f + (0.28f * fWidth), f2 + (0.16f * fHeight));
                this.mShinePath.cubicTo(f + (0.14f * fWidth), f2 + (0.26f * fHeight), f + (0.12f * fWidth), f2 + (0.44f * fHeight), f + (0.15f * fWidth), f2 + (0.56f * fHeight));
                canvas.drawPath(this.mShinePath, this.mShine);
                canvas.drawPoint(f + (fWidth * 0.8f), f2 + (fHeight * 0.72f), this.mShine);
                break;
            case '1':
                float f3 = f + (0.68f * fWidth);
                this.mShinePath.moveTo(f3, f2 + (0.26f * fHeight));
                this.mShinePath.lineTo(f3, (0.54f * fHeight) + f2);
                canvas.drawPath(this.mShinePath, this.mShine);
                canvas.drawPoint(f + (fWidth * 0.22f), f2 + (fHeight * 0.22f), this.mShine);
                break;
            case '2':
                this.mShinePath.moveTo(f + (0.24f * fWidth), (0.21f * fHeight) + f2);
                this.mShinePath.quadTo((0.5f * fWidth) + f, (0.09f * fHeight) + f2, (0.72f * fWidth) + f, f2 + (0.2f * fHeight));
                canvas.drawPath(this.mShinePath, this.mShine);
                this.mShinePath.reset();
                float f4 = f2 + (fHeight * 0.86f);
                this.mShinePath.moveTo(f + (0.34f * fWidth), f4);
                this.mShinePath.lineTo(f + (fWidth * 0.66f), f4);
                canvas.drawPath(this.mShinePath, this.mShine);
                break;
            case '3':
                this.mShinePath.moveTo(f + (0.28f * fWidth), f2 + (0.16f * fHeight));
                float f5 = f + (0.76f * fWidth);
                this.mShinePath.quadTo((0.58f * fWidth) + f, (0.09f * fHeight) + f2, f5, f2 + (0.22f * fHeight));
                canvas.drawPath(this.mShinePath, this.mShine);
                this.mShinePath.reset();
                this.mShinePath.moveTo(f5, (0.62f * fHeight) + f2);
                this.mShinePath.quadTo((0.78f * fWidth) + f, (0.78f * fHeight) + f2, f + (fWidth * 0.62f), f2 + (fHeight * 0.85f));
                canvas.drawPath(this.mShinePath, this.mShine);
                break;
            case '4':
                float f6 = (0.69f * fWidth) + f;
                this.mShinePath.moveTo(f6, f2 + (0.2f * fHeight));
                this.mShinePath.lineTo(f6, (0.45f * fHeight) + f2);
                canvas.drawPath(this.mShinePath, this.mShine);
                this.mShinePath.reset();
                this.mShinePath.moveTo(f + (0.26f * fWidth), (0.56f * fHeight) + f2);
                this.mShinePath.lineTo(f + (fWidth * 0.44f), f2 + (fHeight * 0.33f));
                canvas.drawPath(this.mShinePath, this.mShine);
                break;
            case '5':
                float f7 = (0.13f * fHeight) + f2;
                this.mShinePath.moveTo(f + (0.34f * fWidth), f7);
                this.mShinePath.lineTo(f + (0.68f * fWidth), f7);
                canvas.drawPath(this.mShinePath, this.mShine);
                this.mShinePath.reset();
                this.mShinePath.moveTo(f + (0.22f * fWidth), (0.32f * fHeight) + f2);
                this.mShinePath.lineTo((0.21f * fWidth) + f, (0.43f * fHeight) + f2);
                canvas.drawPath(this.mShinePath, this.mShine);
                this.mShinePath.reset();
                this.mShinePath.moveTo(f + (0.76f * fWidth), (0.58f * fHeight) + f2);
                this.mShinePath.quadTo((0.8f * fWidth) + f, f2 + (0.74f * fHeight), f + (fWidth * 0.66f), f2 + (fHeight * 0.82f));
                canvas.drawPath(this.mShinePath, this.mShine);
                break;
            case '6':
                this.mShinePath.moveTo((0.38f * fWidth) + f, (fHeight * 0.15f) + f2);
                this.mShinePath.quadTo((0.18f * fWidth) + f, (0.3f * fHeight) + f2, f + (0.15f * fWidth), (0.54f * fHeight) + f2);
                canvas.drawPath(this.mShinePath, this.mShine);
                canvas.drawPoint(f + (fWidth * 0.76f), f2 + (fHeight * 0.64f), this.mShine);
                break;
            case '7':
                float f8 = (0.13f * fHeight) + f2;
                this.mShinePath.moveTo(f + (0.2f * fWidth), f8);
                this.mShinePath.lineTo((fWidth * 0.6f) + f, f8);
                canvas.drawPath(this.mShinePath, this.mShine);
                this.mShinePath.reset();
                this.mShinePath.moveTo(f + (0.66f * fWidth), f2 + (0.34f * fHeight));
                this.mShinePath.lineTo(f + (fWidth * 0.51f), f2 + (fHeight * 0.6f));
                canvas.drawPath(this.mShinePath, this.mShine);
                break;
            case '8':
                this.mShinePath.moveTo(f + (0.26f * fWidth), f2 + (0.16f * fHeight));
                this.mShinePath.quadTo(f + (0.15f * fWidth), f2 + (0.28f * fHeight), f + (0.24f * fWidth), (0.39f * fHeight) + f2);
                canvas.drawPath(this.mShinePath, this.mShine);
                this.mShinePath.reset();
                this.mShinePath.moveTo(f + (0.76f * fWidth), (0.6f * fHeight) + f2);
                this.mShinePath.quadTo((fWidth * 0.84f) + f, f2 + (0.74f * fHeight), f + (fWidth * 0.7f), f2 + (fHeight * 0.84f));
                canvas.drawPath(this.mShinePath, this.mShine);
                break;
            default:
                float f9 = f + (0.24f * fWidth);
                this.mShinePath.moveTo(f9, f2 + (0.2f * fHeight));
                float f10 = (0.48f * fHeight) + f2;
                this.mShinePath.quadTo((0.14f * fWidth) + f, f2 + (0.34f * fHeight), f9, f10);
                canvas.drawPath(this.mShinePath, this.mShine);
                this.mShinePath.reset();
                this.mShinePath.moveTo(f + (0.74f * fWidth), f10);
                this.mShinePath.quadTo((0.7f * fWidth) + f, f2 + (0.68f * fHeight), f + (fWidth * 0.52f), f2 + (fHeight * 0.84f));
                canvas.drawPath(this.mShinePath, this.mShine);
                break;
        }
    }

    private void drawMosaicBagel(Canvas canvas, float f, float f2, String str, int i, int i2, int i3, float f3, float f4, float f5, float f6) {
        float fMax;
        Typeface bagel = getBagel();
        float fComputeAutoScaleX = computeAutoScaleX(f, f2, 0.95f, f3, f4);
        this.mFill.setTypeface(bagel);
        this.mStroke.setTypeface(bagel);
        this.mFill.setLetterSpacing(0.0f);
        this.mStroke.setLetterSpacing(0.0f);
        this.mFill.setTextScaleX(fComputeAutoScaleX);
        this.mStroke.setTextScaleX(fComputeAutoScaleX);
        float fMax2 = Math.max(16.0f, 0.62f * f2);
        this.mFill.setTextSize(fMax2);
        this.mStroke.setTextSize(fMax2);
        this.mFill.getTextBounds("58", 0, 2, this.mTextBounds);
        float fMax3 = Math.max(10.0f, this.mTextBounds.height());
        boolean z = this.mMiniMode;
        float fMin = Math.min((((z ? 0.88f : 0.86f) * f) * 0.48f) / Math.max(0.75f, fComputeAutoScaleX), f2 * (z ? 0.88f : 0.86f) * 0.47f);
        float f7 = fMax2 * (fMin / fMax3);
        this.mFill.setTextSize(f7);
        this.mStroke.setTextSize(f7);
        this.mFill.getTextBounds("5", 0, 1, this.mTextBounds);
        float f8 = (-(this.mTextBounds.top + this.mTextBounds.bottom)) * 0.5f;
        float f9 = f * 0.5f;
        float f10 = f2 * 0.5f;
        float f11 = fMin * 0.5f;
        float fMax4 = Math.max(0.7f, fComputeAutoScaleX) * f11 * TemplateConfig.clampF(f5, 0.78f, 1.25f);
        float fClampF = f11 * TemplateConfig.clampF(f5, 0.78f, 1.25f);
        if (f6 <= 0.01f || this.mIsAod) {
            fMax = 0.0f;
        } else {
            fMax = Math.max(this.mMiniMode ? 1.4f : 3.2f, f7 * 0.048f * f6);
        }
        this.mStroke.setStrokeWidth(fMax);
        this.mStroke.setColor(i3);
        float[] fArr = {f9 - (1.12f * fMax4), (0.9f * fMax4) + f9, f9 - (0.96f * fMax4), (0.98f * fMax4) + f9};
        float[] fArr2 = {f10 - (1.06f * fClampF), f10 - (0.72f * fClampF), (0.82f * fClampF) + f10, f10 + (1.16f * fClampF)};
        float[] fArr3 = {-16.0f, 11.0f, 8.0f, -15.0f};
        int[] iArr = {i, i2, i2, i};
        float f12 = fMax4 * 1.95f;
        float f13 = fClampF * 1.95f;
        this.mVisualBounds.set(f9 - f12, f10 - f13, f9 + f12, f10 + f13);
        for (int i4 = 0; i4 < 4; i4++) {
            String strValueOf = String.valueOf(str.charAt(i4));
            canvas.save();
            canvas.translate(fArr[i4], fArr2[i4]);
            canvas.rotate(fArr3[i4]);
            if (fMax > 0.0f) {
                canvas.drawText(strValueOf, 0.0f, f8, this.mStroke);
            }
            this.mFill.setShader(null);
            this.mFill.setColor(iArr[i4]);
            canvas.drawText(strValueOf, 0.0f, f8, this.mFill);
            canvas.restore();
        }
        this.mFill.setTextScaleX(1.0f);
        this.mStroke.setTextScaleX(1.0f);
    }

    private void drawStretched(Canvas canvas, float f, float f2, String str, int i, float f3, float f4, float f5) {
        float fMin;
        float fMin2;
        float fMax;
        float fClampF = (f - (((this.mMiniMode ? 0.06f : 0.045f) * f) * 2.0f)) * TemplateConfig.clampF(f3, 0.65f, 1.08f);
        float fClampF2 = TemplateConfig.clampF(f5, 0.6f, 1.45f) * 0.28f;
        float fClampF3 = TemplateConfig.clampF(f5, 0.75f, 1.35f) * 0.5f;
        float f6 = (fClampF2 * 2.0f) + 4.0f + fClampF3;
        if (this.mMiniMode) {
            fMin = fClampF / f6;
            fMin2 = Math.min(0.8f * f2, 3.35f * fMin);
            fMax = Math.max(1.8f, Math.min(0.245f * fMin, 0.145f * fMin2));
        } else {
            float fMin3 = Math.min(0.9f * f2 * TemplateConfig.clampF(f4, 0.72f, 1.15f), 0.95f * f2);
            fMin = Math.min(fClampF / f6, 0.56f * fMin3);
            fMin2 = Math.min(fMin3, 6.2f * fMin * TemplateConfig.clampF(f4, 0.65f, 1.65f));
            fMax = Math.max(3.5f, Math.min(0.245f * fMin, 0.145f * fMin2));
        }
        float f7 = fMax;
        float f8 = 0.92f * f7;
        float f9 = fMin - f8;
        float f10 = fMin2 - f7;
        if (f9 < 2.0f || f10 < 4.0f) {
            return;
        }
        float f11 = (fClampF2 * fMin) + f8;
        float f12 = (fClampF3 * fMin) + f8;
        float f13 = (4.0f * f9) + (2.0f * f11) + f12;
        float f14 = (f - f13) * 0.5f;
        float f15 = (f2 - f10) * 0.5f;
        float f16 = f7 * 0.5f;
        this.mVisualBounds.set(f14 - f16, f15 - f16, f13 + f14 + f16, f15 + f10 + f16);
        this.mShine.setColor(i);
        this.mShine.setStrokeWidth(f7);
        this.mDotPaint.setColor(i);
        drawTallDigit(canvas, str.charAt(0), f14, f15, f9, f10);
        float f17 = f11 + f9;
        float f18 = f14 + f17;
        drawTallDigit(canvas, str.charAt(1), f18, f15, f9, f10);
        float f19 = f12 * 0.5f;
        float f20 = f18 + f9 + f19;
        float f21 = f7 * 0.58f;
        canvas.drawCircle(f20, f15 + (0.34f * f10), f21, this.mDotPaint);
        canvas.drawCircle(f20, f15 + (0.66f * f10), f21, this.mDotPaint);
        float f22 = f20 + f19;
        drawTallDigit(canvas, str.charAt(2), f22, f15, f9, f10);
        drawTallDigit(canvas, str.charAt(3), f22 + f17, f15, f9, f10);
    }

    private void drawTallDigit(Canvas canvas, char c, float f, float f2, float f3, float f4) {
        Path path;
        Path path2;
        Path path3 = this.mPath;
        path3.reset();
        float f5 = f3 * 0.5f;
        float f6 = f + f3;
        float f7 = f2 + f4;
        float f8 = f2 + (0.5f * f4);
        float fMin = Math.min(f5 * 1.12f, 0.15f * f4);
        switch (c) {
            case '0':
                path = path3;
                path.addRoundRect(f, f2, f6, f7, f5, fMin, Path.Direction.CW);
                break;
            case '1':
                path = path3;
                path.moveTo((f3 * 0.16f) + f, (1.12f * fMin) + f2);
                float f9 = (f3 * 0.58f) + f;
                path.quadTo((0.46f * f3) + f, f2 + (fMin * 0.38f), f9, f2);
                path.lineTo(f9, f7);
                break;
            case '2':
                path = path3;
                path.moveTo(f, f2 + (0.95f * fMin));
                path.cubicTo(f, f2, f6, f2, f6, f2 + (fMin * 1.1f));
                path.cubicTo(f6, f2 + (0.36f * f4), f, f2 + (0.54f * f4), f, f7);
                path.lineTo(f6, f7);
                break;
            case '3':
                float f10 = 0.85f * fMin;
                path3.moveTo(f, f2 + f10);
                path3.cubicTo(f, f2, f6, f2, f6, f2 + (1.2f * fMin));
                path3.lineTo(f6, f8 - (0.65f * fMin));
                float f11 = f + (f3 * 0.45f);
                path3.cubicTo(f6, f8, f11, f8, f + (f3 * 0.25f), f8);
                path3.cubicTo(f11, f8, f6, f8, f6, f8 + (0.7f * fMin));
                path3.lineTo(f6, f7 - (fMin * 1.15f));
                path3.cubicTo(f6, f7, f, f7, f, f7 - f10);
                path = path3;
                break;
            case '4':
                path2 = path3;
                float f12 = (f3 * 0.82f) + f;
                path2.moveTo(f12, f7);
                path2.lineTo(f12, f2);
                float f13 = f2 + (0.6f * f4);
                path2.cubicTo(f + (f3 * 0.55f), f2 + (0.26f * f4), f + (f3 * 0.16f), f2 + (0.48f * f4), f, f13);
                path2.lineTo(f6, f13);
                path = path2;
                break;
            case '5':
                path3.moveTo(f6, f2);
                float f14 = (f3 * 0.04f) + f;
                path3.lineTo(f14, f2);
                path3.lineTo(f14, f8 - (0.25f * fMin));
                path2 = path3;
                path3.cubicTo(f + (0.14f * f3), f8 - (0.95f * fMin), f6, f8 - (0.75f * fMin), f6, f8 + (0.45f * fMin));
                path2.lineTo(f6, f7 - (1.15f * fMin));
                path2.cubicTo(f6, f7, f, f7, f, f7 - (fMin * 0.85f));
                path = path2;
                break;
            case '6':
                path2 = path3;
                path2.moveTo(f6, f2 + (0.82f * fMin));
                path2.cubicTo(f6, f2, f, f2, f, f2 + (1.25f * fMin));
                float f15 = f7 - (1.2f * fMin);
                path2.lineTo(f, f15);
                path2.cubicTo(f, f7, f6, f7, f6, f15);
                float f16 = f8 + (0.65f * fMin);
                path2.lineTo(f6, f16);
                float f17 = f8 - (fMin * 0.55f);
                path2.cubicTo(f6, f17, f, f17, f, f16);
                path = path2;
                break;
            case '7':
                path2 = path3;
                path2.moveTo(f, f2);
                path2.lineTo(f6, f2);
                path2.cubicTo(f6, f2 + (f4 * 0.28f), f + (0.32f * f3), f2 + (f4 * 0.58f), f + (0.28f * f3), f7);
                path = path2;
                break;
            case '8':
                float f18 = f3 * 0.04f;
                path3.addRoundRect(f + f18, f2, f6 - f18, f8, f5 * 0.92f, fMin * 0.92f, Path.Direction.CW);
                path2 = path3;
                path3.addRoundRect(f, f8, f6, f7, f5, fMin, Path.Direction.CW);
                path = path2;
                break;
            default:
                path = path3;
                path.moveTo(f, f7 - (0.82f * fMin));
                path.cubicTo(f, f7, f6, f7, f6, f7 - (1.25f * fMin));
                float f19 = f2 + (1.2f * fMin);
                path.lineTo(f6, f19);
                path.cubicTo(f6, f2, f, f2, f, f19);
                float f20 = f8 - (0.65f * fMin);
                path.lineTo(f, f20);
                float f21 = f8 + (fMin * 0.55f);
                path.cubicTo(f, f21, f6, f21, f6, f20);
                break;
        }
        canvas.drawPath(path, this.mShine);
    }
}
