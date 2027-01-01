package com.originhooks.app.xposed.handlers.clocktemplates;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

final class TemplateClockOverlay extends FrameLayout {
    static final String TAG_OVERLAY = "oh_clock_tpl_overlay";
    private static final int TAG_SAVED_TY = 1448624385;
    private int mActiveTpl;
    private final Runnable mAodInfoOffsetRunnable;
    private float mBoxH;
    private float mBoxW;
    private BubbleClockView mBubbleView;
    private final WeakHashMap<View, Boolean> mClearedGlassViews;
    private final WeakReference<Object> mCompRef;
    private GlassClockView mGlassView;
    private final List<View> mHiddenDofViews;
    private final List<View> mHiddenStockViews;
    private int mLastAvailW;
    private int mLastBoxH;
    private int mLastContainerW;
    private int mLastDateBottom;
    private int mLastTargetY;
    private boolean mLastIsAod;
    private TemplateConfig.Snapshot mLastSnap;
    private String mLastTimeText;
    private int mLastContentType;
    private boolean mLastIsKeyguard;
    private float mLastVibScale;
    private final View.OnLayoutChangeListener mLayoutListener;
    private final View.OnLayoutChangeListener mEditBoxLayoutListener;
    private boolean mLayoutListenerAdded;
    private boolean mEditBoxListenerAdded;
    private WeakReference<View> mEditBoxRef;
    private final int[] mLocBuf;
    private final WeakHashMap<View, Float> mOffsetAodViews;
    private final WeakReference<ViewGroup> mTimeViewRef;
    private final RectF mTmpRectF;

    TemplateClockOverlay(Context context, Object obj, ViewGroup viewGroup) {
        super(context);
        this.mHiddenStockViews = new ArrayList();
        this.mHiddenDofViews = new ArrayList();
        this.mClearedGlassViews = new WeakHashMap<>();
        this.mOffsetAodViews = new WeakHashMap<>();
        this.mLocBuf = new int[2];
        this.mTmpRectF = new RectF();
        this.mActiveTpl = 0;
        this.mLastSnap = new TemplateConfig.Snapshot();
        this.mLastTimeText = "";
        this.mLastContentType = 2;
        this.mLastIsKeyguard = false;
        this.mLastVibScale = 1.0f;
        this.mLastIsAod = false;
        this.mLastDateBottom = -1;
        this.mLastAvailW = -1;
        this.mLastBoxH = -1;
        this.mLastContainerW = -1;
        this.mLastTargetY = Integer.MIN_VALUE;
        this.mBoxW = 0.0f;
        this.mBoxH = 0.0f;
        this.mLayoutListenerAdded = false;
        this.mEditBoxListenerAdded = false;
        this.mEditBoxRef = null;
        this.mEditBoxLayoutListener = new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View view, int left, int top, int right, int bottom, int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (TemplateClockOverlay.this.mActiveTpl == 0 || TemplateClockOverlay.this.getVisibility() != 0) {
                    return;
                }
                int newW = right - left;
                int newH = bottom - top;
                if (newW > 40 && newH > 40 && (newW != oldRight - oldLeft || newH != oldBottom - oldTop)) {
                    TemplateClockOverlay.this.setBoxBounds(newW, newH);
                }
            }
        };
        this.mAodInfoOffsetRunnable = new Runnable() { // from class: ru.endge.clocktemplates.TemplateClockOverlay.1
            @Override // java.lang.Runnable
            public void run() {
                ViewGroup viewGroup2 = (ViewGroup) TemplateClockOverlay.this.mTimeViewRef.get();
                if (!TemplateClockOverlay.this.mLastIsAod || viewGroup2 == null || TemplateClockOverlay.this.mActiveTpl == 0 || TemplateClockOverlay.this.getVisibility() != 0) {
                    return;
                }
                TemplateClockOverlay.this.applyAodInfoOffset(viewGroup2, true);
            }
        };
        this.mLayoutListener = new View.OnLayoutChangeListener() { // from class: ru.endge.clocktemplates.TemplateClockOverlay.2
            @Override // android.view.View.OnLayoutChangeListener
            public void onLayoutChange(View view, int i, int i2, int i3, int i4, int i5, int i6, int i7, int i8) {
                if (TemplateClockOverlay.this.mActiveTpl == 0 || TemplateClockOverlay.this.getVisibility() != 0) {
                    return;
                }
                if (i3 - i == i7 - i5 && i4 - i2 == i8 - i6) {
                    return;
                }
                Object obj2 = TemplateClockOverlay.this.mCompRef.get();
                ViewGroup viewGroup2 = (ViewGroup) TemplateClockOverlay.this.mTimeViewRef.get();
                if (obj2 == null || viewGroup2 == null) {
                    return;
                }
                TemplateClockOverlay.this.updateBoundsPosition(obj2, viewGroup2, false);
                TemplateClockOverlay.this.keepStockHiddenFast();
                if (TemplateClockOverlay.this.mLastIsAod) {
                    TemplateClockOverlay.this.applyAodInfoOffset(viewGroup2, true);
                }
            }
        };
        setTag(TAG_OVERLAY);
        this.mCompRef = new WeakReference<>(obj);
        this.mTimeViewRef = new WeakReference<>(viewGroup);
        setClipChildren(false);
        setClipToPadding(false);
        setImportantForAccessibility(4);
    }

    static TemplateClockOverlay findOrCreate(Object obj, ViewGroup viewGroup) {
        ViewGroup.LayoutParams layoutParams;
        View viewFindViewWithTag = viewGroup.findViewWithTag(TAG_OVERLAY);
        if (viewFindViewWithTag instanceof TemplateClockOverlay) {
            return (TemplateClockOverlay) viewFindViewWithTag;
        }
        if (viewFindViewWithTag != null) {
            // Remove stale overlay instance left behind by an older ClassLoader after Hot Reload.
            try {
                viewGroup.removeView(viewFindViewWithTag);
            } catch (Throwable ignored) {
            }
        }
        TemplateClockOverlay templateClockOverlay = new TemplateClockOverlay(viewGroup.getContext(), obj, viewGroup);
        disableClippingUpwards(viewGroup, 2);
        if (viewGroup instanceof RelativeLayout) {
            RelativeLayout.LayoutParams layoutParams2 = new RelativeLayout.LayoutParams(-1, -2);
            layoutParams2.addRule(14);
            layoutParams = layoutParams2;
        } else {
            layoutParams = new ViewGroup.LayoutParams(-1, -2);
        }
        viewGroup.addView(templateClockOverlay, layoutParams);
        return templateClockOverlay;
    }

    private static void disableClippingUpwards(ViewGroup viewGroup, int i) {
        int i2 = 0;
        ViewParent parent = viewGroup;
        while (i2 <= i && (parent instanceof ViewGroup)) {
            ViewGroup viewGroup2 = (ViewGroup) parent;
            viewGroup2.setClipChildren(false);
            viewGroup2.setClipToPadding(false);
            i2++;
            parent = viewGroup2.getParent();
        }
    }

    void seedBoxBounds(float f, float f2) {
        if (f > 40.0f) {
            this.mBoxW = f;
        }
        if (f2 > 40.0f) {
            this.mBoxH = f2;
        }
    }

    void setBoxBounds(float f, float f2) {
        if (f <= 40.0f || f2 <= 40.0f) {
            return;
        }
        boolean z = Math.abs(this.mBoxW - f) > 0.5f || Math.abs(this.mBoxH - f2) > 0.5f;
        this.mBoxW = f;
        this.mBoxH = f2;
        if (z && this.mActiveTpl != 0 && getVisibility() == 0) {
            Object obj = this.mCompRef.get();
            ViewGroup viewGroup = this.mTimeViewRef.get();
            if (obj == null || viewGroup == null) {
                return;
            }
            updateBoundsPosition(obj, viewGroup, true, false);
            GlassClockView glassClockView = this.mGlassView;
            if (glassClockView != null && glassClockView.getVisibility() == 0) {
                this.mGlassView.requestLayout();
                this.mGlassView.invalidate();
                return;
            }
            BubbleClockView bubbleClockView = this.mBubbleView;
            if (bubbleClockView == null || bubbleClockView.getVisibility() != 0) {
                return;
            }
            this.mBubbleView.requestLayout();
            this.mBubbleView.invalidate();
        }
    }

    boolean isActive() {
        return this.mActiveTpl != 0 && getVisibility() == 0;
    }

    void apply(TemplateConfig.Snapshot snapshot, long j, boolean z, int i, float f, boolean z2) {
        apply(snapshot, j, z, i, f, z2, null, 1.0f, null);
    }

    void apply(TemplateConfig.Snapshot snapshot, long j, boolean z, int i, float f, boolean z2, Bitmap blurSource, float blurScaleRatio, ViewGroup blurRootView) {
        Object obj = this.mCompRef.get();
        ViewGroup viewGroup = this.mTimeViewRef.get();
        if (obj == null || viewGroup == null) {
            return;
        }
        if (!TemplateConfig.isEnabled() || snapshot.templateId == 0) {
            clearOverlayAndRestoreStock(obj);
            return;
        }
        disableClippingUpwards(viewGroup, 2);
        ensureLayoutListener(viewGroup);
        setVisibility(0);
        bringToFront();
        hideStockDigits(obj, viewGroup);
        String timeHHMM = formatTimeHHMM(getContext(), j);
        this.mActiveTpl = snapshot.templateId;
        this.mLastSnap = snapshot.copy();
        this.mLastTimeText = timeHHMM;
        this.mLastContentType = i;
        this.mLastIsKeyguard = z;
        this.mLastVibScale = f;
        this.mLastIsAod = z2;
        if (snapshot.isBubble()) {
            GlassClockView glassClockView = this.mGlassView;
            if (glassClockView != null) {
                glassClockView.clearGlass();
                this.mGlassView.setVisibility(8);
            }
            if (this.mBubbleView == null) {
                BubbleClockView bubbleClockView = new BubbleClockView(getContext(), false);
                this.mBubbleView = bubbleClockView;
                addView(bubbleClockView, new FrameLayout.LayoutParams(-1, -1, 17));
            }
            this.mBubbleView.setVisibility(0);
            this.mBubbleView.update(snapshot, timeHHMM, z2);
        } else if (snapshot.isGlass()) {
            BubbleClockView bubbleClockView2 = this.mBubbleView;
            if (bubbleClockView2 != null) {
                bubbleClockView2.setVisibility(8);
            }
            if (this.mGlassView == null) {
                GlassClockView glassClockView2 = new GlassClockView(getContext(), i, z);
                this.mGlassView = glassClockView2;
                addView(glassClockView2, new FrameLayout.LayoutParams(-1, -1, 17));
            }
            this.mGlassView.setVisibility(0);
            if (blurSource != null) {
                this.mGlassView.updateBlurSource(blurSource, blurScaleRatio, blurRootView);
            }
            this.mGlassView.update(snapshot, timeHHMM, i, z, z2, f);
        }
        updateBoundsPosition(obj, viewGroup, true);
        if (this.mGlassView != null && this.mGlassView.getVisibility() == 0) {
            this.mGlassView.syncVibrancyBackgrounds();
        }
        syncShadeAlpha(obj);
        if (z2) {
            removeCallbacks(this.mAodInfoOffsetRunnable);
            postDelayed(this.mAodInfoOffsetRunnable, 80L);
        } else {
            removeCallbacks(this.mAodInfoOffsetRunnable);
            applyAodInfoOffset(viewGroup, false);
        }
    }

    void onBlurSourceUpdated(Bitmap bitmap, float scaleRatio, ViewGroup rootView) {
        if (this.mActiveTpl == 0 || getVisibility() != 0) {
            return;
        }
        GlassClockView glassClockView = this.mGlassView;
        if (glassClockView != null && glassClockView.getVisibility() == 0) {
            glassClockView.updateBlurSource(bitmap, scaleRatio, rootView);
        }
    }

    void syncLiveTimeIfStale(long timeMs) {
        if (this.mActiveTpl == 0 || getVisibility() != 0) {
            return;
        }
        String hhmm = formatTimeHHMM(getContext(), timeMs);
        if (hhmm.equals(this.mLastTimeText)) {
            return;
        }
        this.mLastTimeText = hhmm;
        if (this.mLastSnap.isBubble() && this.mBubbleView != null && this.mBubbleView.getVisibility() == 0) {
            this.mBubbleView.update(this.mLastSnap, hhmm, this.mLastIsAod);
        } else if (this.mLastSnap.isGlass() && this.mGlassView != null && this.mGlassView.getVisibility() == 0) {
            this.mGlassView.update(this.mLastSnap, hhmm, this.mLastContentType, this.mLastIsKeyguard, this.mLastIsAod, this.mLastVibScale);
        }
    }

    void onSensorRimLight(int i) {
        GlassClockView glassClockView = this.mGlassView;
        if (glassClockView == null || glassClockView.getVisibility() != 0) {
            return;
        }
        this.mGlassView.onSensorRimLight(i);
    }

    void syncShadeAlpha(Object obj) {
        if (this.mActiveTpl == 0 || getVisibility() != 0 || obj == null) {
            return;
        }
        float fMax = 1.0f;
        try {
            Object objCallCached = TemplateRendererHook.callCached(obj, "getFullShadeDate");
            if (objCallCached instanceof View) {
                View view = (View) objCallCached;
                if (view.getVisibility() == 0 && view.getAlpha() > 0.05f) {
                    fMax = Math.max(0.0f, 1.0f - (view.getAlpha() * 1.4f));
                }
            }
        } catch (Throwable unused) {
        }
        if (Math.abs(getAlpha() - fMax) > 0.01f) {
            setAlpha(fMax);
        }
    }

    void keepStockHiddenFast() {
        keepStockHiddenFast(this.mCompRef.get());
    }

    void keepStockHiddenFast(Object comp) {
        if (this.mActiveTpl == 0) {
            return;
        }
        for (int i = 0; i < this.mHiddenStockViews.size(); i++) {
            View view = this.mHiddenStockViews.get(i);
            if (view != null && view.getVisibility() == 0) {
                view.setVisibility(4);
                clearGlassOnce(view);
            }
        }
        for (int i = 0; i < this.mHiddenDofViews.size(); i++) {
            View view = this.mHiddenDofViews.get(i);
            if (view != null && view.getVisibility() == 0) {
                view.setVisibility(4);
                clearGlassOnce(view);
            }
        }
        if (comp != null) {
            hideDofViewsFromComponent(comp);
        }
    }

    void clearOverlayAndRestoreStock(Object obj) {
        this.mActiveTpl = 0;
        ViewGroup viewGroup = this.mTimeViewRef.get();
        if (viewGroup != null) {
            detachLayoutListener(viewGroup);
            restoreAodInfoOffset();
        }
        GlassClockView glassClockView = this.mGlassView;
        if (glassClockView != null) {
            glassClockView.clearGlass();
            this.mGlassView.setVisibility(8);
        }
        BubbleClockView bubbleClockView = this.mBubbleView;
        if (bubbleClockView != null) {
            bubbleClockView.setVisibility(8);
        }
        setVisibility(8);
        boolean z = false;
        for (int i = 0; i < this.mHiddenStockViews.size(); i++) {
            View view = this.mHiddenStockViews.get(i);
            if (view != null) {
                view.setVisibility(0);
                this.mClearedGlassViews.remove(view);
                z = true;
            }
        }
        this.mHiddenStockViews.clear();
        for (int i2 = 0; i2 < this.mHiddenDofViews.size(); i2++) {
            View view2 = this.mHiddenDofViews.get(i2);
            if (view2 != null) {
                view2.setVisibility(0);
                this.mClearedGlassViews.remove(view2);
            }
        }
        this.mHiddenDofViews.clear();
        if (!z || obj == null) {
            return;
        }
        try {
            TemplateRendererHook.callCached(obj, "tryRefreshClockMaterial", new Class[]{String.class}, "oh_tpl_off");
        } catch (Throwable unused) {
        }
    }

    private void clearGlassOnce(View view) {
        if (view == null || Boolean.TRUE.equals(this.mClearedGlassViews.get(view))) {
            return;
        }
        OriginGlassHelper.clearGlass(view);
        this.mClearedGlassViews.put(view, Boolean.TRUE);
    }

    static boolean isStockClockDigit(Object comp, TextView tv) {
        if (tv == null) return false;
        int id = tv.getId();
        if (id > 0) {
            try {
                String resName = tv.getResources().getResourceEntryName(id);
                if (resName != null) {
                    String lower = resName.toLowerCase(Locale.US);
                    if (lower.contains("date") || lower.contains("week") || lower.contains("info")
                        || lower.contains("lunar") || lower.contains("slogan") || lower.contains("weather")) {
                        return false;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (comp != null) {
            try {
                Object mapObj = TemplateRendererHook.callCached(comp, "getClockMaterialElements");
                if (mapObj instanceof Map) {
                    Object cfg = ((Map<?, ?>) mapObj).get(tv);
                    if (cfg != null) {
                        return Boolean.TRUE.equals(TemplateRendererHook.callCached(cfg, "isVitrifiable"));
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        float density = tv.getResources().getDisplayMetrics().density;
        return tv.getTextSize() >= density * 28.0f;
    }

    private void hideStockDigits(Object obj, ViewGroup viewGroup) {
        View view;
        this.mHiddenStockViews.clear();
        this.mHiddenDofViews.clear();
        try {
            Object objCallCached = TemplateRendererHook.callCached(obj, "getClockMaterialElements");
            if (objCallCached instanceof Map) {
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) objCallCached).entrySet()) {
                    Object key = entry.getKey();
                    Object value = entry.getValue();
                    if ((key instanceof View) && value != null && (view = (View) key) != this && !isDescendantOf(view, this)) {
                        boolean zEquals = Boolean.TRUE.equals(TemplateRendererHook.callCached(value, "isVitrifiable"));
                        boolean zEquals2 = Boolean.TRUE.equals(TemplateRendererHook.callCached(value, "isDofView"));
                        if (zEquals) {
                            if (view.getVisibility() != 4) {
                                view.setVisibility(4);
                            }
                            clearGlassOnce(view);
                            if (zEquals2) {
                                if (!this.mHiddenDofViews.contains(view)) {
                                    this.mHiddenDofViews.add(view);
                                }
                            } else if (!this.mHiddenStockViews.contains(view)) {
                                this.mHiddenStockViews.add(view);
                            }
                        }
                    }
                }
            }
        } catch (Throwable unused) {
        }
        try {
            Object bitmapElems = TemplateRendererHook.callCached(obj, "getTimeElementForBitmap");
            if (bitmapElems instanceof List) {
                List<?> groups = (List<?>) bitmapElems;
                for (int g = 0; g < groups.size(); g++) {
                    Object arr = groups.get(g);
                    if (arr instanceof TextView[]) {
                        for (TextView tv : (TextView[]) arr) {
                            if (tv != null && !isDescendantOf(tv, this) && isStockClockDigit(obj, tv)) {
                                if (tv.getVisibility() != 4) {
                                    tv.setVisibility(4);
                                }
                                clearGlassOnce(tv);
                                if (!this.mHiddenStockViews.contains(tv) && !this.mHiddenDofViews.contains(tv)) {
                                    this.mHiddenStockViews.add(tv);
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable unused) {
        }
        hideDofViewsFromComponent(obj);
        if (this.mHiddenStockViews.isEmpty()) {
            collectLargeTextViews(viewGroup, this.mHiddenStockViews, getResources().getDisplayMetrics().density * 28.0f, 0);
            for (int i = 0; i < this.mHiddenStockViews.size(); i++) {
                View view2 = this.mHiddenStockViews.get(i);
                if (view2 instanceof TextView && !isStockClockDigit(obj, (TextView) view2)) {
                    continue;
                }
                if (view2.getVisibility() != 4) {
                    view2.setVisibility(4);
                }
                clearGlassOnce(view2);
            }
        }
    }

    private void hideDofViewsFromComponent(Object obj) {
        try {
            Object dofObj = TemplateRendererHook.callCached(obj, "getTimeViewDof");
            if (dofObj instanceof ViewGroup) {
                ViewGroup dofGroup = (ViewGroup) dofObj;
                ArrayList<View> dofTexts = new ArrayList<>();
                collectLargeTextViews(dofGroup, dofTexts, getResources().getDisplayMetrics().density * 24.0f, 0);
                for (int i = 0; i < dofTexts.size(); i++) {
                    View v = dofTexts.get(i);
                    if (v != null && v != this && !isDescendantOf(v, this)) {
                        if (v.getVisibility() != 4) {
                            v.setVisibility(4);
                        }
                        clearGlassOnce(v);
                        if (!this.mHiddenDofViews.contains(v)) {
                            this.mHiddenDofViews.add(v);
                        }
                    }
                }
            }
        } catch (Throwable unused) {
        }
    }

    private void collectLargeTextViews(View view, List<View> list, float f, int i) {
        if (view == null || view == this || i > 5) {
            return;
        }
        if (view instanceof TextView) {
            if (((TextView) view).getTextSize() >= f) {
                list.add(view);
            }
        } else if (view instanceof ViewGroup) {
            ViewGroup viewGroup = (ViewGroup) view;
            for (int i2 = 0; i2 < viewGroup.getChildCount(); i2++) {
                collectLargeTextViews(viewGroup.getChildAt(i2), list, f, i + 1);
            }
        }
    }

    private static float computeBoxFitFraction(int scalePct) {
        // Map scalePct (65..145, default 100) smoothly inside [0.56 .. 1.00] of the
        // stock white box slot so scaling down shrinks cleanly and scaling up fills the
        // frame up to 100% without ever protruding outside the border or covering widgets.
        if (scalePct <= 100) {
            float t = TemplateConfig.clampF((scalePct - 65) / 35.0f, 0.0f, 1.0f);
            return 0.56f + (t * (0.88f - 0.56f));
        }
        float t = TemplateConfig.clampF((scalePct - 100) / 45.0f, 0.0f, 1.0f);
        return 0.88f + (t * (1.00f - 0.88f));
    }

    private void computeTargetLayoutInBox(int containerW, int dateBottom, float density, int[] outWHAndY) {
        int minW = Math.round(72.0f * density);
        int minH = Math.round(48.0f * density);
        int padX = Math.round(6.0f * density);
        int padTop = Math.round(4.0f * density);
        int padBottom = Math.round(8.0f * density);
        int safeDateBottom = Math.max(0, dateBottom);

        if (this.mBoxH > 60.0f) {
            int boxW = this.mBoxW > 60.0f ? Math.round(this.mBoxW) : containerW;
            int slotW = Math.max(minW, boxW - (padX * 2));
            int slotTop = safeDateBottom + padTop;
            int slotH = Math.max(minH, Math.round(this.mBoxH) - slotTop - padBottom);
            float fitFrac = computeBoxFitFraction(this.mLastSnap.scalePct);
            int targetW = Math.min(slotW, Math.max(minW, Math.round(slotW * fitFrac)));
            int targetH = Math.min(slotH, Math.max(minH, Math.round(slotH * fitFrac)));
            float slackY = Math.max(0.0f, slotH - targetH);
            float baseY = slotTop + (slackY * 0.5f);
            float desiredY = baseY + (this.mLastSnap.offsetYDp * density);
            int clampedY = Math.round(TemplateConfig.clampF(desiredY, slotTop, slotTop + slackY));
            outWHAndY[0] = targetW;
            outWHAndY[1] = targetH;
            outWHAndY[2] = clampedY;
            return;
        }

        // Conservative fallback only when neither editBox, gridRepo, nor stock bounds are available.
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int availW = Math.max(minW, containerW - (padX * 2));
        float fitFrac = computeBoxFitFraction(this.mLastSnap.scalePct);
        boolean isStretch = this.mLastSnap.templateId == 4;
        float baseH = isStretch
            ? Math.min(availW * 0.52f, density * 170.0f)
            : Math.min(availW * 0.78f, density * 240.0f);
        int targetW = Math.min(availW, Math.max(minW, Math.round(availW * fitFrac)));
        int targetH = Math.round(TemplateConfig.clampF(baseH * fitFrac, minH, screenH * 0.42f));
        int targetY = safeDateBottom + padTop + Math.round(this.mLastSnap.offsetYDp * density);
        outWHAndY[0] = targetW;
        outWHAndY[1] = targetH;
        outWHAndY[2] = Math.max(safeDateBottom, targetY);
    }

    void setAodState(Object obj, boolean z) {
        this.mLastIsAod = z;
        GlassClockView glassClockView = this.mGlassView;
        if (glassClockView != null && glassClockView.getVisibility() == 0) {
            this.mGlassView.setAodMode(z);
        }
        BubbleClockView bubbleClockView = this.mBubbleView;
        if (bubbleClockView != null && bubbleClockView.getVisibility() == 0) {
            this.mBubbleView.setAodMode(z);
        }
        if (!z) {
            removeCallbacks(this.mAodInfoOffsetRunnable);
            restoreAodInfoOffset();
        } else {
            removeCallbacks(this.mAodInfoOffsetRunnable);
            postDelayed(this.mAodInfoOffsetRunnable, 80L);
        }
    }

    float[] computeAodParentTranslation(ViewGroup viewGroup, int[] iArr, float f, float f2, float[] fArr) {
        int i;
        GlassClockView glassClockView;
        if (viewGroup != null && this.mActiveTpl != 0 && getVisibility() == 0 && getWidth() > 0 && getHeight() > 0) {
            if (this.mLastSnap.isGlass() && (glassClockView = this.mGlassView) != null && glassClockView.getVisibility() == 0) {
                this.mGlassView.getVisualContentRect(this.mTmpRectF);
            } else {
                BubbleClockView bubbleClockView = this.mBubbleView;
                if (bubbleClockView != null && bubbleClockView.getVisibility() == 0) {
                    this.mBubbleView.getVisualContentRect(this.mTmpRectF);
                } else {
                    this.mTmpRectF.set(0.0f, 0.0f, getWidth(), getHeight());
                }
            }
            if (this.mTmpRectF.width() > 1.0f && this.mTmpRectF.height() > 1.0f) {
                int i2 = getResources().getDisplayMetrics().widthPixels;
                int i3 = getResources().getDisplayMetrics().heightPixels;
                float left = getLeft() + getTranslationX();
                float top = getTop() + getTranslationY();
                float f3 = left + ((this.mTmpRectF.left + this.mTmpRectF.right) * 0.5f);
                float f4 = top + this.mTmpRectF.top;
                float fHeight = this.mTmpRectF.height();
                Object parent = viewGroup.getParent();
                float left2 = 0.0f;
                float top2 = 0.0f;
                for (int i4 = 0; i4 < 8 && (parent instanceof View); i4++) {
                    View view = (View) parent;
                    left2 += view.getLeft();
                    top2 += view.getTop();
                    parent = view.getParent();
                }
                float pivotX = viewGroup.getPivotX();
                float pivotY = viewGroup.getPivotY();
                float f5 = (-i2) * 0.12f;
                float f6 = i2;
                float fClampF = ((f6 * 0.5f) + TemplateConfig.clampF(f2, f5, f6 * 0.12f)) - (((left2 + viewGroup.getLeft()) + pivotX) + ((f3 - pivotX) * f));
                float fMin = (fArr == null || fArr.length < 2) ? 0.0f : fArr[1];
                if (iArr != null && iArr.length >= 2 && (i = iArr[1]) > 0) {
                    float f7 = i3;
                    fMin = Math.min(i, Math.max(0.08f * f7, (f7 * 0.66f) - (fHeight * f))) - (((top2 + viewGroup.getTop()) + pivotY) + ((f4 - pivotY) * f));
                }
                return new float[]{fClampF, fMin};
            }
        }
        return fArr;
    }

    boolean computeScaledAodScreenRect(ViewGroup viewGroup, float f, Rect rect) {
        if (rect != null && viewGroup != null && this.mActiveTpl != 0 && getVisibility() == 0) {
            Rect rect2 = new Rect();
            if (!computeVisualScreenRect(viewGroup, rect2)) {
                return false;
            }
            int i = getResources().getDisplayMetrics().widthPixels;
            int i2 = getResources().getDisplayMetrics().heightPixels;
            if (f <= 0.1f) {
                f = 1.0f;
            }
            float fWidth = rect2.width() * f;
            float fHeight = rect2.height() * f;
            int iRound = Math.round((i - fWidth) * 0.5f);
            float f2 = rect2.top;
            float f3 = i2;
            int iRound2 = Math.round(Math.min(f2, Math.max(0.08f * f3, (f3 * 0.66f) - fHeight)));
            int iRound3 = Math.round(iRound + fWidth);
            int iRound4 = Math.round(iRound2 + fHeight);
            if (iRound3 > iRound && iRound4 > iRound2) {
                rect.set(iRound, iRound2, iRound3, iRound4);
                return true;
            }
        }
        return false;
    }

    private static float getCumulativeScaleX(View view) {
        float scaleX = (view == null || view.getScaleX() <= 0.05f) ? 1.0f : view.getScaleX();
        ViewParent parent = view != null ? view.getParent() : null;
        for (int i = 0; i < 10 && (parent instanceof View); i++) {
            float scaleX2 = ((View) parent).getScaleX();
            if (scaleX2 > 0.05f) {
                scaleX *= scaleX2;
            }
            parent = parent.getParent();
        }
        if (scaleX > 0.05f) {
            return scaleX;
        }
        return 1.0f;
    }

    private static float getCumulativeScaleY(View view) {
        float scaleY = (view == null || view.getScaleY() <= 0.05f) ? 1.0f : view.getScaleY();
        ViewParent parent = view != null ? view.getParent() : null;
        for (int i = 0; i < 10 && (parent instanceof View); i++) {
            float scaleY2 = ((View) parent).getScaleY();
            if (scaleY2 > 0.05f) {
                scaleY *= scaleY2;
            }
            parent = parent.getParent();
        }
        if (scaleY > 0.05f) {
            return scaleY;
        }
        return 1.0f;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void updateBoundsPosition(Object obj, ViewGroup viewGroup, boolean z) {
        updateBoundsPosition(obj, viewGroup, z, true);
    }

    private void updateBoundsPosition(Object obj, ViewGroup viewGroup, boolean force, boolean refreshFromContainer) {
        if (refreshFromContainer) {
            float[] liveBox = TemplateRendererHook.resolveContainerBoxBounds(obj);
            if (liveBox != null && liveBox.length == 2 && liveBox[0] > 40.0f && liveBox[1] > 40.0f) {
                this.mBoxW = liveBox[0];
                this.mBoxH = liveBox[1];
            }
        }
        float density = getResources().getDisplayMetrics().density;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int viewW = viewGroup.getWidth();
        int containerW = viewW > Math.round(72.0f * density)
            ? viewW
            : (this.mBoxW > 60.0f ? Math.round(this.mBoxW) : Math.round(screenW * 0.9f));

        int dateBottom = findDateBottom(obj, viewGroup);
        if (dateBottom < 0) {
            dateBottom = Math.round(28.0f * density);
        }
        int[] out = new int[3];
        computeTargetLayoutInBox(containerW, dateBottom, density, out);
        int targetW = out[0];
        int targetH = out[1];
        int targetY = out[2];

        if (!force
            && dateBottom == this.mLastDateBottom
            && targetW == this.mLastAvailW
            && targetH == this.mLastBoxH
            && containerW == this.mLastContainerW
            && targetY == this.mLastTargetY) {
            return;
        }
        this.mLastDateBottom = dateBottom;
        this.mLastAvailW = targetW;
        this.mLastBoxH = targetH;
        this.mLastContainerW = containerW;
        this.mLastTargetY = targetY;

        if (viewGroup instanceof RelativeLayout) {
            setTranslationX(0.0f);
        } else {
            setTranslationX((containerW - targetW) * 0.5f);
        }
        setTranslationY(targetY);

        ViewGroup.LayoutParams layoutParams = getLayoutParams();
        if (layoutParams != null) {
            if (layoutParams.width == targetW && layoutParams.height == targetH) {
                if (this.mGlassView != null && this.mGlassView.getVisibility() == 0) {
                    this.mGlassView.syncVibrancyBackgrounds();
                }
                return;
            }
            layoutParams.width = targetW;
            layoutParams.height = targetH;
            setLayoutParams(layoutParams);
            requestLayout();
        }
    }

    boolean computeVisualScreenRect(ViewGroup viewGroup, Rect rect) {
        GlassClockView glassClockView;
        if (rect != null && this.mActiveTpl != 0 && getVisibility() == 0 && getWidth() > 0 && getHeight() > 0) {
            if (this.mLastSnap.isGlass() && (glassClockView = this.mGlassView) != null && glassClockView.getVisibility() == 0) {
                this.mGlassView.getVisualContentRect(this.mTmpRectF);
            } else {
                BubbleClockView bubbleClockView = this.mBubbleView;
                if (bubbleClockView != null && bubbleClockView.getVisibility() == 0) {
                    this.mBubbleView.getVisualContentRect(this.mTmpRectF);
                } else {
                    this.mTmpRectF.set(0.0f, 0.0f, getWidth(), getHeight());
                }
            }
            getLocationOnScreen(this.mLocBuf);
            float cumulativeScaleX = getCumulativeScaleX(this);
            float cumulativeScaleY = getCumulativeScaleY(this);
            int iRound = Math.round(this.mLocBuf[0] + (this.mTmpRectF.left * cumulativeScaleX));
            int iRound2 = Math.round(this.mLocBuf[1] + (this.mTmpRectF.top * cumulativeScaleY));
            int iRound3 = Math.round(this.mLocBuf[0] + (this.mTmpRectF.right * cumulativeScaleX));
            int iRound4 = Math.round(this.mLocBuf[1] + (this.mTmpRectF.bottom * cumulativeScaleY));
            if (iRound3 > iRound && iRound4 > iRound2) {
                rect.set(iRound, iRound2, iRound3, iRound4);
                return true;
            }
        }
        return false;
    }

    void applyAodInfoOffset(ViewGroup viewGroup, boolean z) {
        ViewGroup viewGroupFindKeyguardRoot;
        if (viewGroup == null) {
            return;
        }
        if (!z || this.mActiveTpl == 0 || getVisibility() != 0) {
            restoreAodInfoOffset();
            return;
        }
        Rect rect = new Rect();
        if (computeVisualScreenRect(viewGroup, rect) && (viewGroupFindKeyguardRoot = findKeyguardRoot(viewGroup)) != null) {
            float f = getResources().getDisplayMetrics().density;
            int i = getResources().getDisplayMetrics().heightPixels;
            int iRound = Math.round(i * 0.8f);
            int iRound2 = rect.bottom + Math.round(f * 14.0f);
            String[] strArr = {"aod_content_bottom", "aod_content_top", "bottom_info_container"};
            for (int i2 = 0; i2 < 3; i2++) {
                String str = strArr[i2];
                View viewFindViewByResName = findViewByResName(viewGroupFindKeyguardRoot, str);
                if (viewFindViewByResName instanceof ViewGroup) {
                    if ("bottom_info_container".equals(str)) {
                        maybeOffsetInfoView(viewFindViewByResName, iRound2, iRound, i);
                    } else {
                        ViewGroup viewGroup2 = (ViewGroup) viewFindViewByResName;
                        for (int i3 = 0; i3 < viewGroup2.getChildCount(); i3++) {
                            maybeOffsetInfoView(viewGroup2.getChildAt(i3), iRound2, iRound, i);
                        }
                    }
                }
            }
        }
    }

    private void maybeOffsetInfoView(View view, int i, int i2, int i3) {
        if (view == null || view.getVisibility() != 0 || view.getHeight() <= 0 || view.getHeight() > Math.round(i3 * 0.55f)) {
            return;
        }
        int[] iArr = new int[2];
        view.getLocationOnScreen(iArr);
        float translationY = view.getTranslationY();
        int iRound = Math.round(iArr[1] - translationY);
        int i4 = i - iRound;
        if (i4 > 0) {
            float fMin = Math.min(i4, Math.max(0.0f, i2 - (iRound + view.getHeight())));
            if (fMin > 1.0f) {
                if (!this.mOffsetAodViews.containsKey(view)) {
                    this.mOffsetAodViews.put(view, Float.valueOf(translationY));
                    view.setTag(TAG_SAVED_TY, Float.valueOf(translationY));
                }
                view.setTranslationY(translationY + fMin);
            }
        }
    }

    void restoreAodInfoOffset() {
        if (this.mOffsetAodViews.isEmpty()) {
            return;
        }
        for (Map.Entry<View, Float> entry : this.mOffsetAodViews.entrySet()) {
            View key = entry.getKey();
            Float value = entry.getValue();
            if (key != null && value != null) {
                key.setTranslationY(value.floatValue());
                key.setTag(TAG_SAVED_TY, null);
            }
        }
        this.mOffsetAodViews.clear();
    }

    private static ViewGroup findKeyguardRoot(ViewGroup viewGroup) {
        int i = 0;
        ViewGroup viewGroup2 = viewGroup;
        ViewParent viewGroup3 = viewGroup;
        while (i < 8 && (viewGroup3 instanceof ViewGroup)) {
            ViewGroup viewGroup4 = (ViewGroup) viewGroup3;
            int id = viewGroup4.getId();
            if (id > 0) {
                try {
                    String resourceEntryName = viewGroup4.getResources().getResourceEntryName(id);
                    if ("keyguard_os5".equals(resourceEntryName) || "vivo_keyguard_view_container".equals(resourceEntryName)) {
                        return viewGroup4;
                    }
                } catch (Throwable unused) {
                    continue;
                }
            }
            ViewParent parent = viewGroup4.getParent();
            i++;
            viewGroup2 = viewGroup4;
            viewGroup3 = parent;
        }
        return viewGroup2;
    }

    private static View findViewByResName(ViewGroup viewGroup, String str) {
        View viewFindViewByResName;
        if (viewGroup == null) {
            return null;
        }
        int childCount = viewGroup.getChildCount();
        for (int i = 0; i < childCount; i++) {
            View childAt = viewGroup.getChildAt(i);
            int id = childAt.getId();
            if (id > 0) {
                try {
                    if (str.equals(childAt.getResources().getResourceEntryName(id))) {
                        return childAt;
                    }
                } catch (Throwable unused) {
                }
            }
            if ((childAt instanceof ViewGroup) && (viewFindViewByResName = findViewByResName((ViewGroup) childAt, str)) != null) {
                return viewFindViewByResName;
            }
        }
        return null;
    }

    private int findDateBottom(Object obj, ViewGroup viewGroup) {
        int iMax = -1;
        try {
            Object objCallCached = TemplateRendererHook.callCached(obj, "getDateContainer");
            if (objCallCached instanceof View) {
                View view = (View) objCallCached;
                if (view.getVisibility() != 8 && view.getHeight() > 0 && isDescendantOf(view, viewGroup)) {
                    int relBottom = relativeBottom(view, viewGroup);
                    int maxHeader = this.mBoxH > 60.0f
                        ? Math.round(this.mBoxH * 0.45f)
                        : (viewGroup.getHeight() > 0 ? Math.round(viewGroup.getHeight() * 0.48f) : Integer.MAX_VALUE);
                    if (relBottom > 0 && relBottom <= maxHeader) {
                        iMax = Math.max(-1, relBottom);
                    }
                }
            }
        } catch (Throwable unused) {
        }
        if (iMax < 0 && viewGroup != null) {
            String[] dateResNames = {"dateGroup", "ll_date", "date", "date_tv"};
            int maxAllowed = viewGroup.getHeight() > 0 ? Math.round(viewGroup.getHeight() * 0.50f) : Integer.MAX_VALUE;
            for (int i = 0; i < dateResNames.length; i++) {
                View found = findViewByResName(viewGroup, dateResNames[i]);
                if (found != null && found != this && !isDescendantOf(found, this)
                    && found.getVisibility() != 8 && found.getHeight() > 0 && isDescendantOf(found, viewGroup)) {
                    int relBottom = relativeBottom(found, viewGroup);
                    if (relBottom > 0 && relBottom <= maxAllowed) {
                        iMax = Math.max(iMax, relBottom);
                    }
                }
            }
        }
        if (iMax < 0) {
            try {
                Object objCallCached2 = TemplateRendererHook.callCached(obj, "getClockMaterialElements");
                if (objCallCached2 instanceof Map) {
                    for (Map.Entry<?, ?> entry : ((Map<?, ?>) objCallCached2).entrySet()) {
                        if ((entry.getKey() instanceof View) && entry.getValue() != null) {
                            View view2 = (View) entry.getKey();
                            if (view2.getVisibility() != 8 && view2.getHeight() > 0) {
                                boolean zEquals = Boolean.TRUE.equals(TemplateRendererHook.callCached(entry.getValue(), "isDofView"));
                                boolean zEquals2 = Boolean.TRUE.equals(TemplateRendererHook.callCached(entry.getValue(), "isVitrifiable"));
                                if (!zEquals && !zEquals2 && isDescendantOf(view2, viewGroup)) {
                                    int iRelativeBottom = relativeBottom(view2, viewGroup);
                                    if (iRelativeBottom < viewGroup.getHeight() * 0.45f) {
                                        iMax = Math.max(iMax, iRelativeBottom);
                                    } else {
                                        continue;
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (Throwable unused2) {
            }
        }
        return iMax;
    }

    private static int relativeBottom(View view, ViewGroup viewGroup) {
        int bottom = view.getBottom();
        Object parent = view.getParent();
        while ((parent instanceof View) && parent != viewGroup) {
            View view2 = (View) parent;
            bottom += view2.getTop();
            parent = view2.getParent();
        }
        return bottom;
    }

    private static boolean isDescendantOf(View view, ViewGroup viewGroup) {
        for (ViewParent parent = view.getParent(); parent != null; parent = parent.getParent()) {
            if (parent == viewGroup) {
                return true;
            }
        }
        return false;
    }

    private void ensureLayoutListener(ViewGroup viewGroup) {
        if (!this.mLayoutListenerAdded && viewGroup != null) {
            viewGroup.addOnLayoutChangeListener(this.mLayoutListener);
            this.mLayoutListenerAdded = true;
        }
        if (!this.mEditBoxListenerAdded) {
            Object comp = this.mCompRef.get();
            View editBox = TemplateRendererHook.resolveEditBoxView(comp);
            if (editBox != null && editBox != viewGroup) {
                editBox.addOnLayoutChangeListener(this.mEditBoxLayoutListener);
                this.mEditBoxRef = new WeakReference<>(editBox);
                this.mEditBoxListenerAdded = true;
            }
        }
    }

    private void detachLayoutListener(ViewGroup viewGroup) {
        if (this.mLayoutListenerAdded && viewGroup != null) {
            viewGroup.removeOnLayoutChangeListener(this.mLayoutListener);
            this.mLayoutListenerAdded = false;
        }
        if (this.mEditBoxListenerAdded) {
            View editBox = this.mEditBoxRef != null ? this.mEditBoxRef.get() : null;
            if (editBox != null) {
                editBox.removeOnLayoutChangeListener(this.mEditBoxLayoutListener);
            }
            this.mEditBoxRef = null;
            this.mEditBoxListenerAdded = false;
        }
    }

    @Override // android.widget.FrameLayout, android.view.View
    protected void onMeasure(int i, int i2) {
        float density = getResources().getDisplayMetrics().density;
        ViewGroup viewGroup = this.mTimeViewRef.get();
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int containerW = (viewGroup != null && viewGroup.getWidth() > 60)
            ? viewGroup.getWidth()
            : (this.mBoxW > 60.0f ? Math.round(this.mBoxW) : Math.round(screenW * 0.9f));
        int dateBottom = this.mLastDateBottom >= 0 ? this.mLastDateBottom : Math.round(28.0f * density);
        int[] out = new int[3];
        computeTargetLayoutInBox(containerW, dateBottom, density, out);
        super.onMeasure(
            View.MeasureSpec.makeMeasureSpec(out[0], 1073741824),
            View.MeasureSpec.makeMeasureSpec(out[1], 1073741824)
        );
    }

    @Override // android.view.ViewGroup, android.view.View
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ViewGroup viewGroup = this.mTimeViewRef.get();
        if (this.mActiveTpl == 0 || getVisibility() != 0 || viewGroup == null) {
            return;
        }
        ensureLayoutListener(viewGroup);
    }

    @Override // android.view.ViewGroup, android.view.View
    protected void onDetachedFromWindow() {
        removeCallbacks(this.mAodInfoOffsetRunnable);
        ViewGroup viewGroup = this.mTimeViewRef.get();
        if (viewGroup != null) {
            detachLayoutListener(viewGroup);
        }
        restoreAodInfoOffset();
        GlassClockView glassClockView = this.mGlassView;
        if (glassClockView != null) {
            glassClockView.clearGlass();
        }
        super.onDetachedFromWindow();
    }

    private static String formatTimeHHMM(Context context, long j) {
        boolean zIs24HourFormat;
        if (j <= 1000) {
            j = System.currentTimeMillis();
        }
        try {
            zIs24HourFormat = DateFormat.is24HourFormat(context);
        } catch (Throwable unused) {
            zIs24HourFormat = true;
        }
        return new SimpleDateFormat(zIs24HourFormat ? "HHmm" : "hhmm", Locale.US).format(new Date(j));
    }
}
