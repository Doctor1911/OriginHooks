package com.originhooks.app.xposed.handlers.clocktemplates;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;
import org.json.JSONObject;

/**
 * Injects the 3rd "More" tab into OriginOS 6/7 native Lockscreen Clock Editor (`com.bbk.theme` /
 * `com.vivo.systemuiplugin`), presenting 4 Monet Bubble styles + 4 Liquid Glass styles + 10 fonts
 * + fine-tuning sliders with native Draft / Apply / Cancel integration and full Hot Reload cleanup.
 */
final class TemplateEditorHook {
    private static final String PANEL_TAG = "oh_clock_tpl_panel";

    private static final Handler sMain = new Handler(Looper.getMainLooper());
    private static WeakReference<ViewGroup> sConfigViewRef = null;
    private static volatile Context sEditorCtx = null;
    private static volatile boolean sHooksInstalled = false;
    private static WeakReference<TemplatesPanelView> sPanelRef = null;
    private static WeakReference<View> sTitleViewRef = null;
    private static WeakReference<View> sVTabRef = null;
    private static final Set<Class<?>> sHookedListeners = Collections.newSetFromMap(new WeakHashMap<Class<?>, Boolean>());
    private static volatile boolean sTemplatesTabActive = false;
    private static volatile boolean sCommittedDirtyForApply = false;
    private static volatile int sLastStockTabType = -1;
    private static volatile int sStockPanelHeight = 0;
    private static View.OnLayoutChangeListener sConfigLayoutListener = null;
    private static View.OnLayoutChangeListener sVTabLayoutListener = null;
    private static final List<WeakReference<View>> sStockChildren = new ArrayList<>();

    private TemplateEditorHook() {
    }

    static synchronized void installHooks(ClassLoader classLoader) {
        if (sHooksInstalled || classLoader == null) return;
        sHooksInstalled = true;
        hookTitleView(classLoader);
        hookEditor(classLoader);
        hookViewModel(classLoader);
        hookStyleAdapter(classLoader);
        hookThemeEditorPlugin(classLoader);
    }

    static synchronized void cleanupForHotReload() {
        sMain.removeCallbacksAndMessages(null);
        final WeakReference<ViewGroup> cfgRef = sConfigViewRef;
        final WeakReference<View> vTabRef = sVTabRef;
        final View.OnLayoutChangeListener cfgListener = sConfigLayoutListener;
        final View.OnLayoutChangeListener vTabListener = sVTabLayoutListener;
        final WeakReference<TemplatesPanelView> panelRef = sPanelRef;
        final List<WeakReference<View>> stockCopy = new ArrayList<>(sStockChildren);
        Runnable restoreTask = () -> {
            try {
                ViewGroup cfg = cfgRef != null ? cfgRef.get() : null;
                if (cfg != null && cfgListener != null) {
                    cfg.removeOnLayoutChangeListener(cfgListener);
                }
                View vTab = vTabRef != null ? vTabRef.get() : null;
                if (vTab != null && vTabListener != null) {
                    vTab.removeOnLayoutChangeListener(vTabListener);
                }
                for (WeakReference<View> ref : stockCopy) {
                    View child = ref.get();
                    if (child != null) {
                        child.setVisibility(View.VISIBLE);
                    }
                }
                TemplatesPanelView panel = panelRef != null ? panelRef.get() : null;
                if (panel != null) {
                    panel.animate().cancel();
                    panel.setVisibility(View.GONE);
                    if (cfg != null) {
                        cfg.removeView(panel);
                    } else if (panel.getParent() instanceof ViewGroup) {
                        ((ViewGroup) panel.getParent()).removeView(panel);
                    }
                }
            } catch (Throwable ignored) {
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            restoreTask.run();
        } else {
            sMain.post(restoreTask);
        }
        sTemplatesTabActive = false;
        sCommittedDirtyForApply = false;
        sLastStockTabType = -1;
        sStockPanelHeight = 0;
        sConfigLayoutListener = null;
        sVTabLayoutListener = null;
        sStockChildren.clear();
        synchronized (sHookedListeners) {
            sHookedListeners.clear();
        }
        sConfigViewRef = null;
        sPanelRef = null;
        sTitleViewRef = null;
        sVTabRef = null;
        sEditorCtx = null;
        sHooksInstalled = false;
    }

    private static void hookThemeEditorPlugin(ClassLoader classLoader) {
        Class<?> cls = ClockXposedCompat.findClassIfExists(
            "com.vivo.systemuiplugin.keyguard.theme.ThemeEditorKeyguardPluginImpl",
            classLoader
        );
        if (cls == null) return;
        try {
            ClockXposedCompat.hookAllMethods(cls, "onCreate", null, param -> {
                Object[] args = param.getArgs();
                if (args.length <= 0 || !(args[0] instanceof Context)) return;
                Context c = (Context) args[0];
                Context appCtx = c.getApplicationContext();
                sEditorCtx = appCtx != null ? appCtx : c;
                FontBank.setHostContext(sEditorCtx);
            });

            ClockXposedCompat.hookAllMethods(cls, "initKeyguard", null, param -> {
                Context ctx = resolveEditorContext();
                if (ctx == null) return;
                sCommittedDirtyForApply = false;
                TemplateConfig.Snapshot snap = TemplateConfig.beginDraftSession(ctx);
                ClockXposedCompat.log("Editor draft session started: tpl=" + snap.templateId);
                TemplatesPanelView panel = sPanelRef != null ? sPanelRef.get() : null;
                if (panel != null) {
                    panel.syncFromConfig(snap);
                }
            });

            ClockXposedCompat.hookAllMethods(cls, "callMethod", null, param -> {
                Object[] args = param.getArgs();
                if (!TemplateConfig.isEnabled() || args.length < 2) return;
                String methodName = args[1] instanceof String ? (String) args[1] : null;
                boolean dirty = TemplateConfig.isDraftDirty() || sCommittedDirtyForApply;
                if ("isDataChanged".equals(methodName)) {
                    if (dirty) {
                        param.setResult(Boolean.TRUE);
                    }
                } else if ("getApplyData".equals(methodName) && dirty) {
                    Object res = param.getResult();
                    if (res instanceof String) {
                        try {
                            JSONObject json = new JSONObject((String) res);
                            json.put("dataChanged", true);
                            param.setResult(json.toString());
                        } catch (Throwable ignored) {
                        }
                    }
                    Context ctx = resolveEditorContext();
                    if (ctx != null && TemplateConfig.isDraftDirty()) {
                        TemplateConfig.commitDraft(ctx);
                    }
                    sCommittedDirtyForApply = false;
                }
            });

            ClockXposedCompat.hookDeclaredMethod(
                cls,
                "onToolbarClicked",
                new Class<?>[]{int.class},
                param -> {
                    Object[] args = param.getArgs();
                    if (args.length < 1 || !(args[0] instanceof Integer)) return;
                    int clickType = (Integer) args[0];
                    if (clickType == 1) {
                        sCommittedDirtyForApply = false;
                        TemplateConfig.discardDraft();
                        ClockXposedCompat.log("Toolbar cancel -> discarded draft");
                        return;
                    }
                    Context ctx = resolveEditorContext();
                    if (ctx != null && TemplateConfig.isDraftDirty()) {
                        sCommittedDirtyForApply = true;
                        TemplateConfig.commitDraft(ctx);
                    }
                    ClockXposedCompat.log("Toolbar apply (clickType=" + clickType + ") -> committed draft");
                },
                null
            );

            ClockXposedCompat.hookDeclaredMethod(
                cls,
                "onDestroy",
                new Class<?>[]{},
                param -> {
                    sCommittedDirtyForApply = false;
                    TemplateConfig.discardDraft();
                },
                null
            );

            ClockXposedCompat.log("Hooked ThemeEditorKeyguardPluginImpl");
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("hookThemeEditorPlugin error: " + th.getMessage(), th);
        }
    }

    private static Context resolveEditorContext() {
        if (sEditorCtx != null) return sEditorCtx;
        View vTab = sVTabRef != null ? sVTabRef.get() : null;
        if (vTab != null) return vTab.getContext();
        ViewGroup cfg = sConfigViewRef != null ? sConfigViewRef.get() : null;
        if (cfg != null) return cfg.getContext();
        TemplatesPanelView panel = sPanelRef != null ? sPanelRef.get() : null;
        return panel != null ? panel.getContext() : null;
    }

    private static void hookTitleView(ClassLoader classLoader) {
        Class<?> cls = ClockXposedCompat.findClassIfExists(
            "com.vivo.systemuiplugin.keyguard.settings.preview.time.view.TimeConfigTitleView",
            classLoader
        );
        if (cls == null) return;
        try {
            ClockXposedCompat.hookDeclaredMethod(
                cls,
                "onFinishInflate",
                new Class<?>[]{},
                param -> {
                    sLastStockTabType = -1;
                    sStockPanelHeight = 0;
                },
                param -> {
                    if (!TemplateConfig.isEnabled() || !TemplateConfig.isShowTab()) return;
                    if (!(param.getThisObject() instanceof ViewGroup)) return;
                    ViewGroup titleView = (ViewGroup) param.getThisObject();
                    sTitleViewRef = new WeakReference<>(titleView);
                    Object tabObj = ClockXposedCompat.getObjectField(titleView, "classicArtTab");
                    if (tabObj instanceof ViewGroup) {
                        ViewGroup vTab = (ViewGroup) tabObj;
                        sVTabRef = new WeakReference<>(vTab);
                        ensureTemplatesTab(titleView, vTab);
                    }
                }
            );

            ClockXposedCompat.hookAllMethods(cls, "addOnTabSelectedListener", param -> {
                Object[] args = param.getArgs();
                if (args.length < 1 || args[0] == null) return;
                hookTabListenerClass(args[0].getClass());
            }, null);

            ClockXposedCompat.hookDeclaredMethod(
                cls,
                "setCurrentTab",
                new Class<?>[]{int.class},
                param -> {
                    Object[] args = param.getArgs();
                    if (args.length >= 1 && args[0] instanceof Integer) {
                        int tabType = (Integer) args[0];
                        if (tabType == 0 || tabType == 1) {
                            sLastStockTabType = tabType;
                        }
                    }
                    if (sTemplatesTabActive && TemplateConfig.isEnabled() && TemplateConfig.isShowTab()) {
                        ClockXposedCompat.setBooleanField(param.getThisObject(), "isFirstSelect", false);
                        ClockXposedCompat.setBooleanField(param.getThisObject(), "isTriggerSelected", true);
                        param.setResult(null);
                    }
                },
                null
            );

            ClockXposedCompat.log("Hooked TimeConfigTitleView");
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("hookTitleView error: " + th.getMessage(), th);
        }
    }

    private static int tabPositionToStockType(View titleView, int pos) {
        if (pos != 0 && pos != 1) return -1;
        boolean rtl = false;
        if (titleView != null) {
            Object rtlObj = ClockXposedCompat.callMethod(titleView, "isRtl");
            if (rtlObj instanceof Boolean) {
                rtl = (Boolean) rtlObj;
            } else {
                try {
                    rtl = titleView.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
                } catch (Throwable ignored) {
                }
            }
        }
        if (pos == 0) return rtl ? 1 : 0;
        return rtl ? 0 : 1;
    }

    private static void hookTabListenerClass(Class<?> cls) {
        if (cls == null) return;
        synchronized (sHookedListeners) {
            if (sHookedListeners.contains(cls)) return;
            sHookedListeners.add(cls);
        }
        try {
            ClockXposedCompat.hookAllMethods(cls, "onTabUnselected", param -> {
                Object[] args = param.getArgs();
                if (!TemplateConfig.isEnabled() || !TemplateConfig.isShowTab() || args.length < 1 || args[0] == null) {
                    return;
                }
                int pos = ClockXposedCompat.getIntField(args[0], "position", -1);
                if ((pos == 0 || pos == 1) && sLastStockTabType < 0) {
                    View titleView = sTitleViewRef != null ? sTitleViewRef.get() : null;
                    int stockType = tabPositionToStockType(titleView, pos);
                    if (stockType >= 0) {
                        sLastStockTabType = stockType;
                    }
                }
            }, null);

            ClockXposedCompat.hookAllMethods(cls, "onTabSelected", param -> {
                Object[] args = param.getArgs();
                if (!TemplateConfig.isEnabled() || !TemplateConfig.isShowTab() || args.length < 1 || args[0] == null) {
                    return;
                }
                int pos = ClockXposedCompat.getIntField(args[0], "position", -1);
                if (pos == 2) {
                    sTemplatesTabActive = true;
                    showTemplatesPanel(true);
                    param.setResult(null);
                } else if (pos == 0 || pos == 1) {
                    boolean wasTemplates = sTemplatesTabActive;
                    sTemplatesTabActive = false;
                    showTemplatesPanel(false);
                    View titleView = sTitleViewRef != null ? sTitleViewRef.get() : null;
                    int targetStockType = tabPositionToStockType(titleView, pos);
                    if (wasTemplates && targetStockType >= 0 && targetStockType == sLastStockTabType) {
                        // Returning from "More" back to the exact same stock tab: suppress
                        // stock onTabSelected so TimeEditableRepo.restoreEditingStyle() does
                        // not spuriously swap _editingStyle <-> _lastEditingStyle.
                        param.setResult(null);
                        return;
                    }
                    if (targetStockType >= 0) {
                        sLastStockTabType = targetStockType;
                    }
                    if (titleView != null) {
                        ClockXposedCompat.setBooleanField(titleView, "isTriggerSelected", true);
                        ClockXposedCompat.setBooleanField(titleView, "isFirstSelect", false);
                    }
                }
            }, null);
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("hookTabListenerClass error: " + th.getMessage(), th);
        }
    }

    private static void ensureTemplatesTab(final ViewGroup titleView, final ViewGroup vTab) {
        try {
            Object countObj = ClockXposedCompat.callMethod(vTab, "getTabCount");
            int count = countObj instanceof Integer ? (Integer) countObj : 0;
            if (count < 3) {
                boolean addedCustom = false;
                if (ClockXposedCompat.findMethodInHierarchy(
                    vTab.getClass(),
                    "addCustomTabItem",
                    new Class<?>[]{CharSequence.class}
                ) != null) {
                    ClockXposedCompat.callMethod(vTab, "addCustomTabItem", ClockStrings.tabTitle());
                    Object newCount = ClockXposedCompat.callMethod(vTab, "getTabCount");
                    addedCustom = newCount instanceof Integer && (Integer) newCount >= 3;
                }
                if (!addedCustom) {
                    ClockXposedCompat.callMethod(vTab, "addTabItem", ClockStrings.tabTitle(), Boolean.TRUE);
                }
                ClockXposedCompat.log("Added 3rd tab '" + ClockStrings.tabTitle()
                    + "' to VTabLayout (custom=" + addedCustom + ")");
            }
            final float density = titleView.getContext().getResources().getDisplayMetrics().density;
            View closeImg = null;
            Object closeField = ClockXposedCompat.getObjectField(titleView, "closeImg");
            if (closeField instanceof View) {
                closeImg = (View) closeField;
            }
            if (closeImg == null) {
                closeImg = findChildByResName(titleView, "img_close");
            }
            int closeId = (closeImg == null || closeImg.getId() == View.NO_ID) ? 0 : closeImg.getId();

            ClockXposedCompat.callMethod(vTab, "setTabMaxWidth", dp(density, 260.0f));
            ClockXposedCompat.setIntField(vTab, "mRequestedTabMinWidth", 0);
            ClockXposedCompat.setIntField(vTab, "mTabMaxWidth", dp(density, 260.0f));

            ViewGroup.LayoutParams lp = vTab.getLayoutParams();
            if (lp instanceof RelativeLayout.LayoutParams) {
                RelativeLayout.LayoutParams rlp = (RelativeLayout.LayoutParams) lp;
                rlp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                rlp.removeRule(RelativeLayout.CENTER_IN_PARENT);
                rlp.removeRule(RelativeLayout.CENTER_HORIZONTAL);
                rlp.addRule(RelativeLayout.ALIGN_PARENT_START);
                rlp.addRule(RelativeLayout.CENTER_VERTICAL);
                if (closeId != 0) {
                    rlp.addRule(RelativeLayout.START_OF, closeId);
                    rlp.setMarginEnd(dp(density, 8.0f));
                } else {
                    rlp.setMarginEnd(dp(density, 56.0f));
                }
                rlp.setMarginStart(dp(density, 10.0f));
                vTab.setLayoutParams(rlp);
            }

            final int[] lastW = {-1};
            if (sVTabLayoutListener != null) {
                vTab.removeOnLayoutChangeListener(sVTabLayoutListener);
            }
            sVTabLayoutListener = (v, left, top, right, bottom, ol, ot, or2, ob) -> {
                if (!ClockXposedCompat.isActive()) return;
                int w = right - left;
                if (w > 0 && w != lastW[0]) {
                    lastW[0] = w;
                    tuneTabViews(titleView, vTab, density);
                }
            };
            vTab.addOnLayoutChangeListener(sVTabLayoutListener);
            vTab.post(() -> {
                if (ClockXposedCompat.isActive()) {
                    tuneTabViews(titleView, vTab, density);
                }
            });
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("ensureTemplatesTab error: " + th.getMessage(), th);
        }
    }

    private static View findChildByResName(ViewGroup parent, String resName) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child.getId() > 0) {
                try {
                    if (resName.equals(child.getResources().getResourceEntryName(child.getId()))) {
                        return child;
                    }
                } catch (Throwable ignored) {
                }
            }
            if (child instanceof ViewGroup) {
                View found = findChildByResName((ViewGroup) child, resName);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void tuneTabViews(ViewGroup titleView, ViewGroup vTab, float density) {
        try {
            Object countObj = ClockXposedCompat.callMethod(vTab, "getTabCount");
            int count = countObj instanceof Integer ? (Integer) countObj : 0;
            if (count <= 0) return;

            DisplayMetrics dm = vTab.getResources().getDisplayMetrics();
            int availW = vTab.getWidth();
            if (availW <= 0) {
                int base = (titleView != null && titleView.getWidth() > 0) ? titleView.getWidth() : dm.widthPixels;
                availW = base - dp(density, 74.0f);
            }
            int padH = dp(density, 4.0f);
            float perTabTextBudget = ((float) availW / count) - (padH * 2.0f) - dp(density, 4.0f);

            String longest = ClockStrings.tabTitle();
            for (int i = 0; i < count; i++) {
                Object tab = ClockXposedCompat.callMethod(vTab, "getTabAt", i);
                if (tab == null) continue;
                CharSequence label = null;
                Object tField = ClockXposedCompat.getObjectField(tab, "text");
                if (tField instanceof CharSequence) {
                    label = (CharSequence) tField;
                }
                if (TextUtils.isEmpty(label)) {
                    Object vField = ClockXposedCompat.getObjectField(tab, "view");
                    if (vField instanceof ViewGroup) {
                        TextView tv = findFirstTextView((ViewGroup) vField);
                        if (tv != null) label = tv.getText();
                    }
                }
                if (!TextUtils.isEmpty(label) && label.length() > longest.length()) {
                    longest = label.toString();
                }
            }

            boolean isButtonStyle = Boolean.TRUE.equals(
                ClockXposedCompat.getObjectField(vTab, "mShowButtonStyle")
            );
            if (isButtonStyle) {
                refreshButtonStyleTabs(vTab, count);
            }

            float nativePx = 0.0f;
            int refTabHeight = 0;
            Object tab0 = ClockXposedCompat.callMethod(vTab, "getTabAt", 0);
            if (tab0 != null) {
                Object tv0 = ClockXposedCompat.getObjectField(tab0, "view");
                if (tv0 instanceof ViewGroup) {
                    refTabHeight = ((ViewGroup) tv0).getHeight();
                    TextView firstTv = findFirstTextView((ViewGroup) tv0);
                    if (firstTv != null && firstTv.getTextSize() > 0.0f) {
                        nativePx = firstTv.getTextSize();
                    }
                }
            }
            if (refTabHeight <= 0) {
                refTabHeight = dp(density, 28.0f);
            }

            TextPaint paint = new TextPaint();
            paint.setAntiAlias(true);
            try {
                paint.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
            } catch (Throwable unused) {
                paint.setTypeface(Typeface.DEFAULT_BOLD);
            }
            float baseSp = nativePx > 0.0f
                ? (nativePx / Math.max(1.0f, dm.scaledDensity))
                : 12.0f;
            float sp = Math.min(13.0f, Math.max(11.0f, baseSp));
            paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm));
            float measured = paint.measureText(longest);
            boolean needShrink = perTabTextBudget > 0.0f && measured > perTabTextBudget;
            if (needShrink) {
                sp = Math.max(9.2f, Math.min(sp, (perTabTextBudget / measured) * sp));
            }
            float pxSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm);

            if (!isButtonStyle || needShrink) {
                ClockXposedCompat.setIntField(vTab, "mNormalSize", Math.round(pxSize));
                ClockXposedCompat.setIntField(vTab, "mSelectSize", Math.round(pxSize));
                ClockXposedCompat.setFloatField(vTab, "mNormalSizeSPValue", sp);
                ClockXposedCompat.setFloatField(vTab, "mSelectSizeSPValue", sp);
            }
            ClockXposedCompat.setIntField(vTab, "mRequestedTabMinWidth", 0);
            ClockXposedCompat.setIntField(vTab, "mTabMaxWidth", dp(density, 260.0f));

            Object segHelper = ClockXposedCompat.getObjectField(vTab, "mSegmentLayoutHelper");
            if (segHelper != null) {
                ClockXposedCompat.setFloatField(segHelper, "mOriginalTextSize", pxSize);
                ClockXposedCompat.setIntField(segHelper, "mOriginalPadding", padH);
                ClockXposedCompat.setIntField(segHelper, "mLastEvalWidth", -1);
                ClockXposedCompat.setIntField(segHelper, "mLastAppliedWidth", -1);
                ClockXposedCompat.setIntField(segHelper, "mLayoutState", 1);
            }

            for (int i = 0; i < count; i++) {
                Object tab = ClockXposedCompat.callMethod(vTab, "getTabAt", i);
                if (tab == null) continue;
                Object tabViewObj = ClockXposedCompat.getObjectField(tab, "view");
                Object customViewObj = ClockXposedCompat.callMethod(tab, "getCustomView");
                TextView tv = null;
                if (tabViewObj instanceof ViewGroup) {
                    ViewGroup tvGroup = (ViewGroup) tabViewObj;
                    tvGroup.setMinimumWidth(0);
                    if (!isButtonStyle) {
                        tvGroup.setPadding(padH, tvGroup.getPaddingTop(), padH, tvGroup.getPaddingBottom());
                        if (i == 2 && customViewObj == null) {
                            tvGroup.setMinimumHeight(refTabHeight);
                            if (tvGroup instanceof LinearLayout) {
                                ((LinearLayout) tvGroup).setGravity(Gravity.CENTER);
                            }
                            ViewGroup.LayoutParams tlp = tvGroup.getLayoutParams();
                            if (tlp != null && tlp.height != refTabHeight) {
                                tlp.height = refTabHeight;
                                tvGroup.setLayoutParams(tlp);
                            }
                        }
                    }
                    Object gotTv = customViewObj != null
                        ? ClockXposedCompat.callMethod(customViewObj, "getTextView")
                        : ClockXposedCompat.callMethod(tvGroup, "getTextView");
                    tv = gotTv instanceof TextView ? (TextView) gotTv : findFirstTextView(tvGroup);
                }
                if (tv != null) {
                    if (!isButtonStyle || needShrink) {
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, pxSize);
                    }
                    tv.setMaxLines(1);
                    tv.setSingleLine(true);
                    tv.setEllipsize(null);
                    tv.setMaxWidth(dp(density, 260.0f));
                    if (!isButtonStyle) {
                        tv.setPadding(0, 0, 0, 0);
                        if (i == 2 && customViewObj == null) {
                            tv.setGravity(Gravity.CENTER);
                        }
                    }
                }
            }

            Object indicator = ClockXposedCompat.getObjectField(vTab, "slidingTabIndicator");
            if (indicator != null) {
                ClockXposedCompat.setIntField(indicator, "largestTabWidth", 0);
            }
            if (segHelper != null) {
                ClockXposedCompat.callMethod(segHelper, "refresh");
            }
            vTab.requestLayout();
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("tuneTabViews error: " + th.getMessage(), th);
        }
    }

    private static void refreshButtonStyleTabs(ViewGroup vTab, int count) {
        try {
            ClassLoader cl = vTab.getClass().getClassLoader();
            Class<?> utilsCls = ClockXposedCompat.findClassIfExists(
                "com.originui.widget.tabs.VTabLayoutButtonStyleUtils",
                cl
            );
            if (utilsCls == null) return;
            ClockXposedCompat.callStaticMethod(utilsCls, "updateTabItemPadding", vTab);
            Context ctx = vTab.getContext();
            for (int i = 0; i < count; i++) {
                Object tab = ClockXposedCompat.callMethod(vTab, "getTabAt", i);
                if (tab == null) continue;
                Object customView = ClockXposedCompat.callMethod(tab, "getCustomView");
                if (customView != null) {
                    ClockXposedCompat.callStaticMethod(utilsCls, "updateTabItemCorner", ctx, tab, customView);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static TextView findFirstTextView(ViewGroup vg) {
        for (int i = 0; i < vg.getChildCount(); i++) {
            View child = vg.getChildAt(i);
            if (child instanceof TextView) return (TextView) child;
            if (child instanceof ViewGroup) {
                TextView found = findFirstTextView((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void hookEditor(ClassLoader classLoader) {
        Class<?> cls = ClockXposedCompat.findClassIfExists(
            "com.vivo.systemuiplugin.keyguard.settings.customization.TimeConfigEditor",
            classLoader
        );
        if (cls == null) return;
        try {
            ClockXposedCompat.hookDeclaredMethod(
                cls,
                "initView",
                new Class<?>[]{View.class},
                null,
                param -> {
                    if (!TemplateConfig.isEnabled() || !TemplateConfig.isShowTab()) return;
                    Object[] args = param.getArgs();
                    if (args.length < 1 || !(args[0] instanceof ViewGroup)) return;
                    ClockXposedCompat.setBooleanField(param.getThisObject(), "mContentScrollUnderTitleEnabled", false);
                    ViewGroup configView = (ViewGroup) args[0];
                    sConfigViewRef = new WeakReference<>(configView);
                    attachPanelToConfigView(configView);
                }
            );

            ClockXposedCompat.hookDeclaredMethod(
                cls,
                "showDialog",
                new Class<?>[]{},
                null,
                param -> {
                    if (!TemplateConfig.isEnabled() || !TemplateConfig.isShowTab()) return;
                    final View vTab = sVTabRef != null ? sVTabRef.get() : null;
                    if (vTab == null) return;
                    vTab.post(() -> {
                        if (!ClockXposedCompat.isActive()) return;
                        TemplateConfig.ensureLoaded(vTab.getContext());
                        TemplateConfig.Snapshot active = TemplateConfig.getActive();
                        TemplatesPanelView panel = sPanelRef != null ? sPanelRef.get() : null;
                        if (panel != null) {
                            panel.syncFromConfig(active);
                        }
                        if (active.templateId > 0) {
                            selectTemplatesTabInVTab(vTab);
                            return;
                        }
                        Object selObj = ClockXposedCompat.callMethod(vTab, "getSelectedTabPosition");
                        if (selObj instanceof Integer && (Integer) selObj == 2) {
                            int restorePos = (sLastStockTabType == 1) ? 1 : 0;
                            View titleView = sTitleViewRef != null ? sTitleViewRef.get() : null;
                            if (titleView != null && Boolean.TRUE.equals(ClockXposedCompat.callMethod(titleView, "isRtl"))) {
                                restorePos = (restorePos == 0) ? 1 : 0;
                            }
                            Object tabRestore = ClockXposedCompat.callMethod(vTab, "getTabAt", restorePos);
                            if (tabRestore != null) {
                                sTemplatesTabActive = true;
                                ClockXposedCompat.callMethod(vTab, "selectTab", tabRestore, Boolean.FALSE);
                            }
                        }
                        sTemplatesTabActive = false;
                        showTemplatesPanel(false);
                    });
                }
            );
            ClockXposedCompat.log("Hooked TimeConfigEditor");
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("hookEditor error: " + th.getMessage(), th);
        }
    }

    private static void clearActiveTemplateFromStockSelection() {
        Context ctx = resolveEditorContext();
        TemplateConfig.Snapshot active = TemplateConfig.getActive();
        if (active.templateId != 0) {
            active.templateId = 0;
            TemplateConfig.updateDraft(active);
            TemplateRendererHook.refreshAll(ctx);
            TemplatesPanelView panel = sPanelRef != null ? sPanelRef.get() : null;
            if (panel != null) {
                panel.syncFromConfig(active);
            }
        }
    }

    private static void hookViewModel(ClassLoader classLoader) {
        Class<?> cls = ClockXposedCompat.findClassIfExists(
            "com.vivo.systemuiplugin.keyguard.settings.preview.time.TimeConfigViewModel",
            classLoader
        );
        if (cls == null) return;
        try {
            ClockXposedCompat.hookDeclaredMethod(
                cls,
                "onClockStyleSelected",
                new Class<?>[]{String.class},
                null,
                param -> {
                    if (!TemplateConfig.isEnabled() || sTemplatesTabActive) return;
                    clearActiveTemplateFromStockSelection();
                }
            );
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("hookViewModel error: " + th.getMessage(), th);
        }
    }

    private static void hookStyleAdapter(ClassLoader classLoader) {
        Class<?> cls = ClockXposedCompat.findClassIfExists(
            "com.vivo.systemuiplugin.keyguard.settings.preview.time.adapter.ClockStyleAdapter",
            classLoader
        );
        if (cls == null) return;
        try {
            ClockXposedCompat.hookAllMethods(cls, "onBindViewHolder", null, param -> {
                if (!ClockXposedCompat.isActive() || !TemplateConfig.isEnabled()) return;
                Object adapter = param.getThisObject();
                Object[] args = param.getArgs();
                if (adapter == null || args.length < 2 || args[0] == null || !(args[1] instanceof Integer)) {
                    return;
                }
                int pos = (Integer) args[1];
                Object listObj = ClockXposedCompat.getObjectField(adapter, "clockStyleList");
                if (!(listObj instanceof List)) return;
                List<?> list = (List<?>) listObj;
                if (pos < 0 || pos >= list.size()) return;
                Object styleObj = list.get(pos);
                if (styleObj == null) return;
                if (!Boolean.TRUE.equals(ClockXposedCompat.callMethod(styleObj, "isSelected"))) {
                    return;
                }
                Object itemViewObj = ClockXposedCompat.getObjectField(args[0], "itemView");
                if (!(itemViewObj instanceof View)) return;
                // Stock ClockStyleAdapter makes clicks on the already-selected card a no-op;
                // intercept only selected cards so tapping the current Classic/Art card while
                // a template from "More" is active cleanly turns off the template.
                ((View) itemViewObj).setOnClickListener(v -> {
                    if (!ClockXposedCompat.isActive() || !TemplateConfig.isEnabled() || sTemplatesTabActive) {
                        return;
                    }
                    clearActiveTemplateFromStockSelection();
                });
            });
            ClockXposedCompat.log("Hooked ClockStyleAdapter.onBindViewHolder");
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("hookStyleAdapter error: " + th.getMessage(), th);
        }
    }

    private static void selectTemplatesTabInVTab(View vTab) {
        try {
            Object countObj = ClockXposedCompat.callMethod(vTab, "getTabCount");
            int count = countObj instanceof Integer ? (Integer) countObj : 0;
            if (count < 3) return;
            Object tab2 = ClockXposedCompat.callMethod(vTab, "getTabAt", 2);
            if (tab2 == null) return;
            sTemplatesTabActive = true;
            ClockXposedCompat.callMethod(vTab, "selectTab", tab2, Boolean.TRUE);
            showTemplatesPanel(true);
        } catch (Throwable ignored) {
        }
    }

    private static void attachPanelToConfigView(ViewGroup configView) {
        sStockChildren.clear();
        View existing = configView.findViewWithTag(PANEL_TAG);
        if (existing instanceof TemplatesPanelView) {
            for (int i = 0; i < configView.getChildCount(); i++) {
                View child = configView.getChildAt(i);
                if (child != existing) {
                    sStockChildren.add(new WeakReference<>(child));
                }
            }
            sPanelRef = new WeakReference<>((TemplatesPanelView) existing);
            return;
        }
        for (int i = 0; i < configView.getChildCount(); i++) {
            sStockChildren.add(new WeakReference<>(configView.getChildAt(i)));
        }
        TemplatesPanelView panel = new TemplatesPanelView(configView.getContext());
        panel.setTag(PANEL_TAG);
        panel.setVisibility(View.GONE);
        configView.addView(panel, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        sPanelRef = new WeakReference<>(panel);
        if (sConfigLayoutListener != null) {
            configView.removeOnLayoutChangeListener(sConfigLayoutListener);
        }
        sConfigLayoutListener = (v, l, t, r, b, ol, ot, or2, ob) -> {
            if (!ClockXposedCompat.isActive() || sTemplatesTabActive) return;
            captureStockPanelHeight();
        };
        configView.addOnLayoutChangeListener(sConfigLayoutListener);
        adjustPanelTopClearance(panel);
        ClockXposedCompat.log("Attached TemplatesPanelView into TimeConfigView");
    }

    private static void captureStockPanelHeight() {
        int measured = 0;
        for (int i = 0; i < sStockChildren.size(); i++) {
            View child = sStockChildren.get(i).get();
            if (child != null && child.getVisibility() == View.VISIBLE && child.getHeight() > 0) {
                measured += child.getHeight();
            }
        }
        if (measured <= 0) {
            ViewGroup cfg = sConfigViewRef != null ? sConfigViewRef.get() : null;
            if (cfg != null && cfg.getHeight() > 0) {
                measured = cfg.getHeight();
            }
        }
        if (measured > 0) {
            sStockPanelHeight = measured;
        }
    }

    private static void adjustPanelTopClearance(final TemplatesPanelView panel) {
        if (panel == null) return;
        panel.post(() -> {
            if (!ClockXposedCompat.isActive()) return;
            float d = panel.getResources().getDisplayMetrics().density;
            int topPad = dp(d, 4.0f);
            View titleView = sTitleViewRef != null ? sTitleViewRef.get() : null;
            if (titleView != null && titleView.getHeight() > 0 && panel.isAttachedToWindow()) {
                int[] locTitle = new int[2];
                int[] locPanel = new int[2];
                titleView.getLocationOnScreen(locTitle);
                panel.getLocationOnScreen(locPanel);
                int overlap = (locTitle[1] + titleView.getHeight()) - locPanel[1];
                if (overlap > dp(d, 8.0f)) {
                    topPad = overlap + dp(d, 2.0f);
                } else if (overlap <= 0) {
                    topPad = dp(d, 4.0f);
                }
            }
            panel.setPadding(0, topPad, 0, dp(d, 10.0f));
        });
    }

    private static void showTemplatesPanel(boolean show) {
        TemplatesPanelView panel = sPanelRef != null ? sPanelRef.get() : null;
        if (panel == null) return;
        if (show) {
            captureStockPanelHeight();
            panel.applyTargetHeight(sStockPanelHeight);
        }
        for (int i = 0; i < sStockChildren.size(); i++) {
            View child = sStockChildren.get(i).get();
            if (child != null) {
                child.setVisibility(show ? View.GONE : View.VISIBLE);
            }
        }
        if (show) {
            panel.syncFromConfig(TemplateConfig.getActive());
            panel.setVisibility(View.VISIBLE);
            adjustPanelTopClearance(panel);
            panel.animate().cancel();
            panel.setAlpha(0.0f);
            panel.animate().alpha(1.0f).setDuration(140L).start();
        } else {
            panel.setVisibility(View.GONE);
        }
    }

    static int dp(float density, float value) {
        return Math.round(density * value);
    }

    private static final class TemplatesPanelView extends LinearLayout {
        private final float d;
        private final LinearLayout mBubbleGroup;
        private final List<CardHolder> mCardHolders = new ArrayList<>();
        private final LinearLayout mCardsRow;
        private final HorizontalScrollView mCardsScroll;
        private int mCat = 0;
        private final LinearLayout mFontStripContainer;
        private final GradientDrawable[] mGlassFontChipBgs = new GradientDrawable[TemplateConfig.GLASS_FONT_COUNT];
        private final TextView[] mGlassFontLabels = new TextView[TemplateConfig.GLASS_FONT_COUNT];
        private final TextView[] mGlassFontSamples = new TextView[TemplateConfig.GLASS_FONT_COUNT];
        private final LinearLayout mGlassGroup;
        private final GradientDrawable[] mGlassModeChipBgs = new GradientDrawable[2];
        private final TextView[] mGlassModeChips = new TextView[2];
        private final GradientDrawable[] mGlassTintChipBgs = new GradientDrawable[4];
        private final TextView[] mGlassTintChips = new TextView[4];
        private final GradientDrawable[] mMonetChipBgs = new GradientDrawable[4];
        private final LinearLayout mMonetChipRow;
        private final TextView[] mMonetChips = new TextView[4];
        private final List<SliderRow> mSliders = new ArrayList<>();
        private TemplateConfig.Snapshot mSnap;
        private final TextView[] mSubTabs = new TextView[4];
        private final LinearLayout mTuningBox;
        private final ScrollView mTuningScroll;

        private interface IntGetter {
            int get();
        }

        private interface IntSetter {
            void set(int value);
        }

        private static final class CardHolder {
            final GradientDrawable bg;
            final FrameLayout frame;
            final View preview;
            final int tplId;

            CardHolder(int tplId, FrameLayout frame, GradientDrawable bg, View preview) {
                this.tplId = tplId;
                this.frame = frame;
                this.bg = bg;
                this.preview = preview;
            }
        }

        private final class SliderRow {
            final SeekBar bar;
            final IntGetter getter;
            final int min;
            final String unit;
            final TextView valView;

            SliderRow(SeekBar bar, TextView valView, int min, String unit, IntGetter getter) {
                this.bar = bar;
                this.valView = valView;
                this.min = min;
                this.unit = unit;
                this.getter = getter;
            }

            void sync() {
                int v = this.getter.get();
                this.bar.setProgress(TemplateConfig.clampInt(v - this.min, 0, this.bar.getMax()));
                this.valView.setText(formatVal(v, this.unit));
            }
        }

        TemplatesPanelView(Context context) {
            super(context);
            this.d = context.getResources().getDisplayMetrics().density;
            this.mSnap = TemplateConfig.getActive();
            setOrientation(VERTICAL);
            setPadding(0, dp(this.d, 4.0f), 0, dp(this.d, 8.0f));

            LinearLayout tabsRow = new LinearLayout(context);
            tabsRow.setOrientation(HORIZONTAL);
            tabsRow.setGravity(Gravity.CENTER_VERTICAL);
            tabsRow.setPadding(dp(this.d, 18.0f), dp(this.d, 4.0f), dp(this.d, 18.0f), dp(this.d, 6.0f));
            String[] labels = ClockStrings.subTabLabels();
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                TextView tv = new TextView(context);
                tv.setText(labels[i]);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f);
                tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                tv.setPadding(0, dp(this.d, 4.0f), dp(this.d, 18.0f), dp(this.d, 4.0f));
                tv.setOnClickListener(v -> {
                    this.mCat = idx;
                    refreshUI();
                });
                this.mSubTabs[i] = tv;
                tabsRow.addView(tv, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            }
            addView(tabsRow, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            this.mCardsScroll = new HorizontalScrollView(context);
            this.mCardsScroll.setHorizontalScrollBarEnabled(false);
            this.mCardsScroll.setClipToPadding(false);
            this.mCardsScroll.setPadding(dp(this.d, 16.0f), dp(this.d, 2.0f), dp(this.d, 16.0f), dp(this.d, 6.0f));
            this.mCardsScroll.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN || event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            });
            this.mCardsRow = new LinearLayout(context);
            this.mCardsRow.setOrientation(HORIZONTAL);
            this.mCardsRow.setGravity(Gravity.CENTER_VERTICAL);
            this.mCardsScroll.addView(this.mCardsRow);
            addView(this.mCardsScroll, new LayoutParams(LayoutParams.MATCH_PARENT, dp(this.d, 132.0f)));
            buildAllCards();

            this.mTuningScroll = new ScrollView(context);
            this.mTuningScroll.setVerticalScrollBarEnabled(true);
            this.mTuningScroll.setNestedScrollingEnabled(true);
            this.mTuningScroll.setVisibility(GONE);
            this.mTuningScroll.setOnTouchListener((v, event) -> {
                int act = event.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE) {
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            });
            this.mTuningBox = new LinearLayout(context);
            this.mTuningBox.setOrientation(VERTICAL);
            this.mTuningBox.setPadding(dp(this.d, 18.0f), dp(this.d, 2.0f), dp(this.d, 18.0f), dp(this.d, 8.0f));
            this.mFontStripContainer = new LinearLayout(context);
            this.mFontStripContainer.setOrientation(VERTICAL);
            this.mGlassGroup = new LinearLayout(context);
            this.mGlassGroup.setOrientation(VERTICAL);
            this.mBubbleGroup = new LinearLayout(context);
            this.mBubbleGroup.setOrientation(VERTICAL);
            this.mMonetChipRow = new LinearLayout(context);
            this.mMonetChipRow.setOrientation(HORIZONTAL);
            buildTuningControls();
            this.mTuningScroll.addView(this.mTuningBox);
            addView(this.mTuningScroll, new LayoutParams(LayoutParams.MATCH_PARENT, dp(this.d, 168.0f)));
            refreshUI();
        }

        void applyTargetHeight(int targetHeightPx) {
            int minHeight = dp(this.d, 210.0f);
            int effectiveH = targetHeightPx >= minHeight ? targetHeightPx : 0;
            ViewGroup.LayoutParams lp = getLayoutParams();
            if (lp != null) {
                int desiredH = effectiveH > 0 ? effectiveH : ViewGroup.LayoutParams.WRAP_CONTENT;
                if (lp.height != desiredH) {
                    lp.height = desiredH;
                    setLayoutParams(lp);
                }
            }
            ViewGroup.LayoutParams tuningLp = this.mTuningScroll.getLayoutParams();
            if (tuningLp instanceof LayoutParams) {
                LayoutParams tlp = (LayoutParams) tuningLp;
                if (effectiveH > 0) {
                    if (tlp.height != 0 || tlp.weight != 1.0f) {
                        tlp.height = 0;
                        tlp.weight = 1.0f;
                        this.mTuningScroll.setLayoutParams(tlp);
                    }
                } else if (tlp.height != dp(this.d, 168.0f) || tlp.weight != 0.0f) {
                    tlp.height = dp(this.d, 168.0f);
                    tlp.weight = 0.0f;
                    this.mTuningScroll.setLayoutParams(tlp);
                }
            }
        }

        private void buildAllCards() {
            Context context = getContext();
            String nowDigits = new SimpleDateFormat(
                DateFormat.is24HourFormat(context) ? "HHmm" : "hhmm",
                Locale.US
            ).format(new Date());
            int cardW = dp(this.d, 86.0f);
            int cardH = dp(this.d, 118.0f);

            for (int i = 0; i < TemplateConfig.TPL_COUNT; i++) {
                final int tplId = i;
                FrameLayout frame = new FrameLayout(context);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(this.d, 16.0f));
                frame.setBackground(bg);
                frame.setClipChildren(true);
                frame.setClipToPadding(true);
                if (Build.VERSION.SDK_INT >= 29) {
                    frame.setForceDarkAllowed(false);
                }

                View preview;
                if (tplId == TemplateConfig.TPL_STOCK) {
                    preview = new StockCardPreview(context, this.d);
                } else if (tplId <= TemplateConfig.TPL_STRETCH) {
                    BubbleClockView bv = new BubbleClockView(context, true);
                    bv.update(tplId, nowDigits, this.mSnap.monetMode, 100, 100, 100, 100, false);
                    preview = bv;
                } else {
                    preview = new GlassCardPreview(context, tplId, nowDigits, this.d);
                }
                FrameLayout.LayoutParams prevLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                );
                prevLp.bottomMargin = dp(this.d, 20.0f);
                frame.addView(preview, prevLp);

                TextView nameView = new TextView(context);
                nameView.setText(ClockStrings.tplName(tplId));
                nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                nameView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                nameView.setTextColor(0xE6FFFFFF);
                nameView.setSingleLine(true);
                nameView.setEllipsize(TextUtils.TruncateAt.END);
                nameView.setGravity(Gravity.CENTER);
                nameView.setPadding(dp(this.d, 4.0f), 0, dp(this.d, 4.0f), dp(this.d, 5.0f));
                FrameLayout.LayoutParams nameLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
                );
                frame.addView(nameView, nameLp);

                frame.setOnClickListener(v -> {
                    this.mSnap.templateId = tplId;
                    TemplateConfig.updateDraft(this.mSnap);
                    TemplateRendererHook.refreshAll(getContext());
                    refreshUI();
                });

                LayoutParams cardLp = new LayoutParams(cardW, cardH);
                cardLp.setMarginEnd(dp(this.d, 10.0f));
                this.mCardsRow.addView(frame, cardLp);
                this.mCardHolders.add(new CardHolder(tplId, frame, bg, preview));
            }
        }

        private void buildTuningControls() {
            Context context = getContext();

            LinearLayout modeRow = new LinearLayout(context);
            modeRow.setOrientation(HORIZONTAL);
            modeRow.setGravity(Gravity.CENTER_VERTICAL);
            modeRow.setPadding(0, dp(this.d, 1.0f), 0, dp(this.d, 5.0f));
            TextView modeLabel = new TextView(context);
            modeLabel.setText(ClockStrings.modeLabel());
            modeLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            modeLabel.setTextColor(0xA9FFFFFF);
            LayoutParams modeLabelLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            modeLabelLp.setMarginEnd(dp(this.d, 8.0f));
            modeRow.addView(modeLabel, modeLabelLp);

            for (int i = 0; i < 2; i++) {
                final int idx = i;
                TextView chip = new TextView(context);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(this.d, 11.0f));
                chip.setBackground(bg);
                chip.setText(ClockStrings.glassModeName(i));
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.0f);
                chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                chip.setPadding(dp(this.d, 12.0f), dp(this.d, 4.0f), dp(this.d, 12.0f), dp(this.d, 4.0f));
                LayoutParams chipLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                chipLp.setMarginEnd(dp(this.d, 6.0f));
                chip.setOnClickListener(v -> {
                    this.mSnap.glassRenderMode = idx;
                    TemplateConfig.updateDraft(this.mSnap);
                    TemplateRendererHook.refreshAll(getContext());
                    refreshUI();
                });
                this.mGlassModeChips[i] = chip;
                this.mGlassModeChipBgs[i] = bg;
                modeRow.addView(chip, chipLp);
            }
            this.mFontStripContainer.addView(modeRow, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            TextView fontLabel = new TextView(context);
            fontLabel.setText(ClockStrings.fontLabel());
            fontLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            fontLabel.setTextColor(0xCDFFFFFF);
            fontLabel.setPadding(0, dp(this.d, 1.0f), 0, dp(this.d, 4.0f));
            this.mFontStripContainer.addView(fontLabel, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

            HorizontalScrollView fontScroll = new HorizontalScrollView(context);
            fontScroll.setHorizontalScrollBarEnabled(false);
            fontScroll.setClipToPadding(false);
            fontScroll.setOnTouchListener((v, event) -> {
                int act = event.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE) {
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            });
            LinearLayout fontRow = new LinearLayout(context);
            fontRow.setOrientation(HORIZONTAL);
            fontRow.setGravity(Gravity.CENTER_VERTICAL);
            for (int i = 0; i < TemplateConfig.GLASS_FONT_COUNT; i++) {
                final int idx = i;
                LinearLayout tile = new LinearLayout(context);
                tile.setOrientation(VERTICAL);
                tile.setGravity(Gravity.CENTER);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(this.d, 10.0f));
                tile.setBackground(bg);
                tile.setPadding(dp(this.d, 3.0f), dp(this.d, 2.0f), dp(this.d, 3.0f), dp(this.d, 2.0f));
                if (Build.VERSION.SDK_INT >= 29) {
                    tile.setForceDarkAllowed(false);
                }

                TextView sample = new TextView(context);
                sample.setText("15");
                sample.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.0f);
                sample.setIncludeFontPadding(false);
                sample.setSingleLine(true);
                sample.setGravity(Gravity.CENTER);
                sample.setTypeface(FontBank.glassFontById(context, i, this.mSnap.templateId));
                if (Build.VERSION.SDK_INT >= 29) {
                    sample.setForceDarkAllowed(false);
                }
                try {
                    sample.getClass().getMethod("setNightMode", int.class).invoke(sample, 0);
                } catch (Throwable ignored) {
                }
                tile.addView(sample, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

                TextView label = new TextView(context);
                label.setText(ClockStrings.glassFontName(i));
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.0f);
                label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                label.setGravity(Gravity.CENTER);
                tile.addView(label, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

                LayoutParams tileLp = new LayoutParams(dp(this.d, 56.0f), dp(this.d, 44.0f));
                tileLp.setMarginEnd(dp(this.d, 6.0f));
                tile.setOnClickListener(v -> {
                    this.mSnap.glassFont = idx;
                    TemplateConfig.updateDraft(this.mSnap);
                    TemplateRendererHook.refreshAll(getContext());
                    refreshUI();
                });
                this.mGlassFontChipBgs[i] = bg;
                this.mGlassFontSamples[i] = sample;
                this.mGlassFontLabels[i] = label;
                fontRow.addView(tile, tileLp);
            }
            fontScroll.addView(fontRow);
            this.mFontStripContainer.addView(fontScroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            LayoutParams fontWrapLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            fontWrapLp.bottomMargin = dp(this.d, 5.0f);
            this.mTuningBox.addView(this.mFontStripContainer, fontWrapLp);

            addSlider(this.mTuningBox, context, ClockStrings.scaleLabel(), 65, 145, "%",
                () -> this.mSnap.scalePct, v -> this.mSnap.scalePct = v);
            addSlider(this.mTuningBox, context, ClockStrings.stretchYLabel(), 70, 155, "%",
                () -> this.mSnap.stretchYPct, v -> this.mSnap.stretchYPct = v);
            addSlider(this.mTuningBox, context, ClockStrings.stretchXLabel(), 70, 135, "%",
                () -> this.mSnap.stretchXPct, v -> this.mSnap.stretchXPct = v);
            addSlider(this.mTuningBox, context, ClockStrings.spacingLabel(), 75, 135, "%",
                () -> this.mSnap.spacingPct, v -> this.mSnap.spacingPct = v);
            addSlider(this.mTuningBox, context, ClockStrings.offsetYLabel(), -70, 70, " dp",
                () -> this.mSnap.offsetYDp, v -> this.mSnap.offsetYDp = v);

            addSlider(this.mGlassGroup, context, ClockStrings.glassStrengthLabel(), 35, 170, "%",
                () -> this.mSnap.glassStrengthPct, v -> this.mSnap.glassStrengthPct = v);
            addSlider(this.mGlassGroup, context, ClockStrings.glassBlurLabel(), 30, 180, "%",
                () -> this.mSnap.glassBlurPct, v -> this.mSnap.glassBlurPct = v);

            LinearLayout tintRow = new LinearLayout(context);
            tintRow.setOrientation(HORIZONTAL);
            tintRow.setGravity(Gravity.CENTER_VERTICAL);
            tintRow.setPadding(0, dp(this.d, 4.0f), 0, dp(this.d, 2.0f));
            TextView tintLabel = new TextView(context);
            tintLabel.setText(ClockStrings.tintLabel());
            tintLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            tintLabel.setTextColor(0xA9FFFFFF);
            LayoutParams tintLabelLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            tintLabelLp.setMarginEnd(dp(this.d, 6.0f));
            tintRow.addView(tintLabel, tintLabelLp);

            for (int i = 0; i < 4; i++) {
                final int idx = i;
                TextView chip = new TextView(context);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(this.d, 11.0f));
                chip.setBackground(bg);
                chip.setText(ClockStrings.glassTintName(i));
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.0f);
                chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                chip.setPadding(dp(this.d, 9.0f), dp(this.d, 3.5f), dp(this.d, 9.0f), dp(this.d, 3.5f));
                LayoutParams chipLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                chipLp.setMarginEnd(dp(this.d, 5.0f));
                chip.setOnClickListener(v -> {
                    this.mSnap.glassTintMode = idx;
                    TemplateConfig.updateDraft(this.mSnap);
                    TemplateRendererHook.refreshAll(getContext());
                    refreshUI();
                });
                this.mGlassTintChips[i] = chip;
                this.mGlassTintChipBgs[i] = bg;
                tintRow.addView(chip, chipLp);
            }
            this.mGlassGroup.addView(tintRow, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            this.mTuningBox.addView(this.mGlassGroup, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            addSlider(this.mBubbleGroup, context, ClockStrings.outlineLabel(), 0, 160, "%",
                () -> this.mSnap.outlinePct, v -> this.mSnap.outlinePct = v);
            this.mTuningBox.addView(this.mBubbleGroup, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            this.mMonetChipRow.setGravity(Gravity.CENTER_VERTICAL);
            this.mMonetChipRow.setPadding(0, dp(this.d, 4.0f), 0, dp(this.d, 2.0f));
            TextView monetLabel = new TextView(context);
            monetLabel.setText("Monet:");
            monetLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            monetLabel.setTextColor(0xA9FFFFFF);
            LayoutParams monetLabelLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            monetLabelLp.setMarginEnd(dp(this.d, 6.0f));
            this.mMonetChipRow.addView(monetLabel, monetLabelLp);

            for (int i = 0; i < 4; i++) {
                final int idx = i;
                TextView chip = new TextView(context);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(this.d, 11.0f));
                chip.setBackground(bg);
                chip.setText(ClockStrings.monetModeName(i));
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.0f);
                chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                chip.setPadding(dp(this.d, 8.0f), dp(this.d, 3.5f), dp(this.d, 8.0f), dp(this.d, 3.5f));
                LayoutParams chipLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                chipLp.setMarginEnd(dp(this.d, 5.0f));
                chip.setOnClickListener(v -> {
                    this.mSnap.monetMode = idx;
                    TemplateConfig.updateDraft(this.mSnap);
                    TemplateRendererHook.refreshAll(getContext());
                    refreshUI();
                });
                this.mMonetChips[i] = chip;
                this.mMonetChipBgs[i] = bg;
                this.mMonetChipRow.addView(chip, chipLp);
            }
            this.mTuningBox.addView(this.mMonetChipRow, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            LinearLayout footer = new LinearLayout(context);
            footer.setOrientation(HORIZONTAL);
            footer.setGravity(Gravity.CENTER_VERTICAL);
            footer.setPadding(0, dp(this.d, 6.0f), 0, dp(this.d, 2.0f));
            TextView hintView = new TextView(context);
            hintView.setText(ClockStrings.applyHint());
            hintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            hintView.setTextColor(0x88FFFFFF);
            footer.addView(hintView, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.0f));

            TextView resetBtn = new TextView(context);
            resetBtn.setText(ClockStrings.resetLabel());
            resetBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            resetBtn.setTextColor(0xFFFF8A80);
            resetBtn.setPadding(dp(this.d, 10.0f), dp(this.d, 3.0f), dp(this.d, 4.0f), dp(this.d, 3.0f));
            resetBtn.setOnClickListener(v -> {
                this.mSnap.resetTuning();
                TemplateConfig.updateDraft(this.mSnap);
                TemplateRendererHook.refreshAll(getContext());
                refreshUI();
            });
            footer.addView(resetBtn, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            this.mTuningBox.addView(footer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        private void addSlider(
            LinearLayout parent,
            Context context,
            String label,
            final int min,
            int max,
            final String unit,
            IntGetter getter,
            final IntSetter setter
        ) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(this.d, 4.0f), 0, dp(this.d, 4.0f));

            TextView tv = new TextView(context);
            tv.setText(label);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            tv.setTextColor(0xCDFFFFFF);
            row.addView(tv, new LayoutParams(dp(this.d, 108.0f), LayoutParams.WRAP_CONTENT));

            SeekBar bar = new SeekBar(context);
            int span = max - min;
            bar.setMax(span);
            bar.setProgress(TemplateConfig.clampInt(getter.get() - min, 0, span));
            bar.setMinimumHeight(dp(this.d, 28.0f));
            final int touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            final float[] downPos = new float[2];
            bar.setOnTouchListener((v, event) -> {
                int act = event.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    downPos[0] = event.getX();
                    downPos[1] = event.getY();
                } else if (act == MotionEvent.ACTION_MOVE) {
                    float dx = Math.abs(event.getX() - downPos[0]);
                    float dy = Math.abs(event.getY() - downPos[1]);
                    if (dx > touchSlop && dx >= dy) {
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                    } else if (dy > touchSlop && dy > dx) {
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                    }
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            });
            row.addView(bar, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.0f));

            final TextView valView = new TextView(context);
            valView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.0f);
            valView.setTextColor(0xA9FFFFFF);
            valView.setGravity(Gravity.END);
            valView.setText(formatVal(getter.get(), unit));
            row.addView(valView, new LayoutParams(dp(this.d, 44.0f), LayoutParams.WRAP_CONTENT));

            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        int val = min + progress;
                        setter.set(val);
                        valView.setText(formatVal(val, unit));
                        TemplateConfig.updateDraft(TemplatesPanelView.this.mSnap);
                        TemplateRendererHook.refreshAll(getContext());
                    }
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    setter.set(min + seekBar.getProgress());
                    TemplateConfig.updateDraft(TemplatesPanelView.this.mSnap);
                    TemplateRendererHook.refreshAll(getContext());
                }
            });
            parent.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            this.mSliders.add(new SliderRow(bar, valView, min, unit, getter));
        }

        private static String formatVal(int value, String unit) {
            if (!" dp".equals(unit) || value <= 0) {
                return value + unit;
            }
            return "+" + value + unit;
        }

        void syncFromConfig(TemplateConfig.Snapshot snapshot) {
            if (snapshot != null) {
                this.mSnap = snapshot.copy();
            }
            refreshUI();
        }

        private void refreshUI() {
            for (int i = 0; i < 4; i++) {
                this.mSubTabs[i].setTextColor(i == this.mCat ? 0xFFFFFFFF : 0x80FFFFFF);
            }
            boolean isTuning = this.mCat == TemplateConfig.CAT_SETTINGS;
            this.mCardsScroll.setVisibility(isTuning ? GONE : VISIBLE);
            this.mTuningScroll.setVisibility(isTuning ? VISIBLE : GONE);

            boolean isGlass = this.mSnap.isGlass();
            boolean isGlassColor = isGlass && this.mSnap.glassRenderMode == TemplateConfig.GLASS_MODE_COLOR;
            boolean hasOutline = this.mSnap.templateId == TemplateConfig.TPL_ZEPHYR
                || this.mSnap.templateId == TemplateConfig.TPL_MOSAIC;
            this.mFontStripContainer.setVisibility(isGlass ? VISIBLE : GONE);
            this.mGlassGroup.setVisibility((!isGlass || isGlassColor) ? GONE : VISIBLE);
            this.mBubbleGroup.setVisibility(hasOutline ? VISIBLE : GONE);
            this.mMonetChipRow.setVisibility((this.mSnap.isBubble() || isGlassColor) ? VISIBLE : GONE);

            String nowDigits = new SimpleDateFormat(
                DateFormat.is24HourFormat(getContext()) ? "HHmm" : "hhmm",
                Locale.US
            ).format(new Date());
            int strokeSel = Math.max(2, dp(this.d, 1.8f));
            int strokeNorm = Math.max(1, dp(this.d, 0.7f));

            for (int i = 0; i < this.mCardHolders.size(); i++) {
                CardHolder holder = this.mCardHolders.get(i);
                boolean visible = this.mCat == TemplateConfig.CAT_ALL
                    || holder.tplId == TemplateConfig.TPL_STOCK
                    || TemplateConfig.TPL_CATEGORY[holder.tplId] == this.mCat;
                holder.frame.setVisibility(visible ? VISIBLE : GONE);
                boolean selected = holder.tplId == this.mSnap.templateId;
                holder.bg.setColor(selected ? 0x38282C34 : 0x26282C34);
                holder.bg.setStroke(selected ? strokeSel : strokeNorm, selected ? 0xFF4D8DFF : 0x2FFFFFFF);
                if (holder.preview instanceof BubbleClockView) {
                    ((BubbleClockView) holder.preview).update(
                        holder.tplId, nowDigits, this.mSnap.monetMode, 100, 100, 100, 100, false
                    );
                } else if (holder.preview instanceof GlassCardPreview) {
                    ((GlassCardPreview) holder.preview).update(
                        nowDigits, this.mSnap.glassTintMode, this.mSnap.glassFont,
                        this.mSnap.glassRenderMode, this.mSnap.monetMode
                    );
                }
            }

            for (int i = 0; i < this.mSliders.size(); i++) {
                this.mSliders.get(i).sync();
            }

            int chipStroke = Math.max(1, dp(this.d, 0.8f));
            for (int i = 0; i < 4; i++) {
                boolean selMonet = this.mSnap.monetMode == i;
                this.mMonetChipBgs[i].setColor(selMonet ? 0x554D8DFF : 0x23FFFFFF);
                this.mMonetChipBgs[i].setStroke(chipStroke, selMonet ? 0xFF6EA3FF : 0x25FFFFFF);
                this.mMonetChips[i].setTextColor(selMonet ? 0xFFFFFFFF : 0xB9FFFFFF);

                boolean selTint = this.mSnap.glassTintMode == i;
                this.mGlassTintChipBgs[i].setColor(selTint ? 0x554D8DFF : 0x23FFFFFF);
                this.mGlassTintChipBgs[i].setStroke(chipStroke, selTint ? 0xFF6EA3FF : 0x25FFFFFF);
                this.mGlassTintChips[i].setTextColor(selTint ? 0xFFFFFFFF : 0xB9FFFFFF);
            }
            for (int i = 0; i < 2; i++) {
                boolean selMode = this.mSnap.glassRenderMode == i;
                this.mGlassModeChipBgs[i].setColor(selMode ? 0x554D8DFF : 0x23FFFFFF);
                this.mGlassModeChipBgs[i].setStroke(chipStroke, selMode ? 0xFF6EA3FF : 0x25FFFFFF);
                this.mGlassModeChips[i].setTextColor(selMode ? 0xFFFFFFFF : 0xB9FFFFFF);
            }
            if (this.mGlassFontSamples[0] != null) {
                this.mGlassFontSamples[0].setTypeface(FontBank.glassFontById(getContext(), 0, this.mSnap.templateId));
            }
            for (int i = 0; i < TemplateConfig.GLASS_FONT_COUNT; i++) {
                boolean selFont = this.mSnap.glassFont == i;
                this.mGlassFontChipBgs[i].setColor(selFont ? 0x554D8DFF : 0x23FFFFFF);
                this.mGlassFontChipBgs[i].setStroke(chipStroke, selFont ? 0xFF6EA3FF : 0x25FFFFFF);
                this.mGlassFontSamples[i].setTextColor(selFont ? 0xFFFFFFFF : 0xD9FFFFFF);
                this.mGlassFontLabels[i].setTextColor(selFont ? 0xFFFFFFFF : 0xA9FFFFFF);
            }
        }
    }

    private static final class StockCardPreview extends View {
        private final float d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        StockCardPreview(Context context, float density) {
            super(context);
            this.d = density;
            this.p.setTextAlign(Paint.Align.CENTER);
            this.p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            if (Build.VERSION.SDK_INT >= 29) {
                setForceDarkAllowed(false);
            }
            try {
                getClass().getMethod("setNightMode", int.class).invoke(this, 0);
            } catch (Throwable ignored) {
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            this.p.setColor(0xE9FFFFFF);
            this.p.setTextSize(this.d * 27.0f);
            Paint.FontMetrics fm = this.p.getFontMetrics();
            canvas.drawText("12:00", w * 0.5f, (h * 0.44f) - ((fm.ascent + fm.descent) * 0.5f), this.p);
        }
    }

    private static final class GlassCardPreview extends View {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Shader bgShader;
        private final float[] cx = new float[4];
        private final float[] cy = new float[4];
        private final float d;
        private String digits;
        private final float[] fs = new float[2];
        private int glassFont = 0;
        private float lastH = -1.0f;
        private float lastW = -1.0f;
        private final Paint measureP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int monetMode = 0;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int renderMode = 0;
        private final RectF rf = new RectF();
        private final float[] rot = new float[4];
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect tb = new Rect();
        private Typeface tf;
        private int tintMode = 0;
        private final int tplId;

        GlassCardPreview(Context context, int tplId, String digits, float density) {
            super(context);
            this.tplId = tplId;
            this.digits = digits;
            this.d = density;
            this.tf = GlassClockView.typefaceFor(context, tplId, this.glassFont);
            this.p.setTypeface(this.tf);
            this.p.setTextAlign(Paint.Align.CENTER);
            this.stroke.setTypeface(this.tf);
            this.stroke.setTextAlign(Paint.Align.CENTER);
            this.stroke.setStyle(Paint.Style.STROKE);
            this.stroke.setStrokeWidth(Math.max(1.0f, density * 0.85f));
            if (Build.VERSION.SDK_INT >= 29) {
                setForceDarkAllowed(false);
            }
            try {
                getClass().getMethod("setNightMode", int.class).invoke(this, 0);
            } catch (Throwable ignored) {
            }
        }

        void update(String digits, int tintMode, int glassFont, int renderMode, int monetMode) {
            boolean fontChanged = this.glassFont != glassFont;
            if (!fontChanged && digits.equals(this.digits) && this.tintMode == tintMode
                && this.renderMode == renderMode && this.monetMode == monetMode) {
                return;
            }
            this.digits = digits;
            this.tintMode = tintMode;
            this.renderMode = renderMode;
            this.monetMode = monetMode;
            if (fontChanged) {
                this.glassFont = glassFont;
                this.tf = GlassClockView.typefaceFor(getContext(), this.tplId, glassFont);
                this.p.setTypeface(this.tf);
                this.stroke.setTypeface(this.tf);
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w < 8.0f || h < 8.0f) return;
            if (this.bgShader == null || this.lastW != w || this.lastH != h) {
                this.lastW = w;
                this.lastH = h;
                this.bgShader = new LinearGradient(0.0f, 0.0f, w, h, 0xFF0A0F19, 0xFF1F3446, Shader.TileMode.CLAMP);
                this.bgPaint.setShader(this.bgShader);
            }
            this.rf.set(this.d * 2.0f, this.d * 2.0f, w - (this.d * 2.0f), h - (this.d * 2.0f));
            canvas.drawRoundRect(this.rf, this.d * 12.0f, this.d * 12.0f, this.bgPaint);

            float drawH = h - (22.0f * this.d);
            float drawTop = 6.0f * this.d;
            GlassClockView.computeOpticalLayout(
                this.tf, this.tplId, this.glassFont, this.digits, w - (8.0f * this.d), drawH,
                1.0f, 1.0f, 1.0f, false, false, this.d * 2.0f,
                this.cx, this.cy, this.rot, this.fs, null, null, this.measureP, this.tb
            );
            this.p.setTextSize(this.fs[0]);
            this.p.setTextScaleX(this.fs[1]);
            this.stroke.setTextSize(this.fs[0]);
            this.stroke.setTextScaleX(this.fs[1]);
            this.p.getTextBounds("5", 0, 1, this.tb);
            float baselineShift = (-(this.tb.top + this.tb.bottom)) * 0.5f;

            int[] order = GlassClockView.specFor(this.tplId).overlapTopOverBottom
                ? new int[]{2, 3, 0, 1}
                : new int[]{0, 1, 2, 3};
            boolean isColor = this.renderMode == TemplateConfig.GLASS_MODE_COLOR;
            if (isColor) {
                MonetPalette pal = MonetPalette.resolve(getContext(), this.monetMode);
                int fill;
                if (this.monetMode == 1) fill = pal.accentFill;
                else if (this.monetMode == 2) fill = pal.lightFill;
                else if (this.monetMode == 3) fill = 0xFFFFFFFF;
                else fill = pal.softFill;
                this.p.setShader(null);
                this.p.setColor(fill);
            } else {
                int tint = MonetPalette.resolveGlassTint(getContext(), this.tintMode);
                int topColor = (this.tplId == TemplateConfig.TPL_OVERLAP ? 0xCC000000 : 0x8C000000) | tint;
                int botColor = (this.tplId == TemplateConfig.TPL_OVERLAP ? 0x99000000 : 0x45000000)
                    | (MonetPalette.blend(tint, 0xFF5A74B0, 0.35f) & 0xFFFFFF);
                this.p.setShader(new LinearGradient(0.0f, drawTop, 0.0f, drawTop + drawH, topColor, botColor, Shader.TileMode.CLAMP));
                this.stroke.setColor(0xC0FFFFFF);
            }
            for (int idx : order) {
                String ch = String.valueOf(this.digits.charAt(idx));
                float dx = this.cx[idx] + (this.d * 4.0f);
                float dy = this.cy[idx] + drawTop;
                canvas.save();
                canvas.translate(dx, dy);
                canvas.rotate(this.rot[idx]);
                canvas.drawText(ch, 0.0f, baselineShift, this.p);
                if (!isColor) {
                    canvas.drawText(ch, 0.0f, baselineShift, this.stroke);
                }
                canvas.restore();
            }
            this.p.setShader(null);
        }
    }
}
