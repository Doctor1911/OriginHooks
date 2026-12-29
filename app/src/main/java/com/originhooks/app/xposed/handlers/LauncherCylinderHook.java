package com.originhooks.app.xposed.handlers;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

/**
 * Locked-120Hz optimized iPhone Cylinder / Barrel Home Screen hook for Vivo OriginOS Launcher
 * (com.bbk.launcher2) & AOSP Launcher3.
 *
 * Performance guarantees:
 *  - ZERO Binder IPC during scroll (prefs sync strictly in onResume / onRemotePrefsChanged / Broadcast).
 *  - ZERO Java reflection during active scroll frames (iconsContainer cached per CellLayout;
 *    stateScale & Vivo scrollEffect neutralized once at swipe start).
 *  - ZERO forced cell.invalidate() / ws.invalidate() (pure HWUI GPU RenderNode property updates,
 *    so widgets & blur folders are NEVER re-drawn on CPU during swipes!).
 *  - Per-scrollX deduplication guarantees exactly ONE pass per frame across scrollTo / onScrollChanged / dispatchDraw.
 */
public final class LauncherCylinderHook {
    private static final String TAG = LauncherCylinderConfig.TAG;

    public interface PrefsProvider {
        SharedPreferences get();
    }

    private final XposedInterface module;
    private final PrefsProvider prefsProvider;
    private final Random rng = new Random();
    private final Map<ViewGroup, WorkspaceState> wsStates = Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<ViewGroup, Boolean> candidateCache = Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<View, ViewGroup> iconsContainerCache = Collections.synchronizedMap(new WeakHashMap<>());

    private volatile boolean installed;
    private volatile boolean cleanedUp = false;
    private volatile boolean enabled;
    private volatile boolean loggedFirstActive;
    private volatile LauncherCylinderConfig.Snapshot config = LauncherCylinderConfig.Snapshot.defaults();

    private WeakReference<ViewGroup> lastWorkspaceRef = new WeakReference<>(null);
    private Context registeredContext;
    private BroadcastReceiver receiver;

    // Cached reflection handles
    private volatile Method mGetStateScale;
    private volatile Class<?> stateScaleClass;
    private volatile Method mGetCurrentScrollEffect;
    private volatile Method mSetScrollEffect;
    private volatile Class<?> scrollEffectClass;
    private volatile Method mGetShortcutsAndWidgets;
    private volatile Class<?> shortcutsClass;

    private static final class WorkspaceState {
        boolean wasScrolling;
        boolean anyDirty;
        int lastAppliedScrollX = Integer.MIN_VALUE;
        int lastAppliedStyle = -1;
        int randomStyleIdx;
        int lastRandomIdx = -1;
        long lastSwipeActiveMs;
        int savedVivoScrollEffect = -1;
        float density;
    }

    public LauncherCylinderHook(XposedInterface module) {
        this(module, null);
    }

    public LauncherCylinderHook(XposedInterface module, PrefsProvider prefsProvider) {
        this.module = module;
        this.prefsProvider = prefsProvider;
    }

    public void install(ClassLoader cl) {
        if (installed || cleanedUp || module == null || cl == null) return;
        installed = true;
        refreshConfigNow();

        // 1. Universal horizontal scroll observer (runs pre-draw on every scroll change)
        try {
            Method onScrollChanged = View.class.getDeclaredMethod(
                "onScrollChanged", int.class, int.class, int.class, int.class
            );
            module.hook(onScrollChanged)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object res = chain.proceed();
                        if (cleanedUp || (!enabled && wsStates.isEmpty())) return res;
                        Object self = chain.getThisObject();
                        if (self instanceof ViewGroup) {
                            Object a0 = chain.getArg(0);
                            Object a2 = chain.getArg(2);
                            if (a0 instanceof Integer && a2 instanceof Integer
                                    && ((Integer) a0).intValue() != ((Integer) a2).intValue()) {
                                ViewGroup vg = (ViewGroup) self;
                                if (isCandidateWorkspace(vg)) {
                                    applyCylinderForWorkspace(vg);
                                }
                            }
                        }
                        return res;
                    }
                });
        } catch (Throwable t) {
            module.log(5, TAG, "Failed hooking View.onScrollChanged: " + t.getMessage());
        }

        // 2. Direct Vivo PagedView.scrollTo & Workspace.dispatchDraw hooks (deduped by scrollX!)
        hookPagedViewAndWorkspace(cl, "com.bbk.launcher2.ui.PagedView", "com.bbk.launcher2.ui.Workspace");
        hookPagedViewAndWorkspace(cl, "com.android.launcher3.PagedView", "com.android.launcher3.Workspace");

        // 4. Activity.onResume hook to sync prefs & register instant broadcast receiver
        try {
            Method onResume = Activity.class.getDeclaredMethod("onResume");
            module.hook(onResume)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object res = chain.proceed();
                        if (cleanedUp) return res;
                        Object self = chain.getThisObject();
                        if (self instanceof Activity) {
                            refreshConfigNow();
                            ensureReceiverRegistered(((Activity) self).getApplicationContext());
                        }
                        return res;
                    }
                });
        } catch (Throwable ignored) {}

        module.log(4, TAG, "Installed LauncherCylinderHook (120Hz GPU fast path), enabled=" + enabled);
    }

    private void hookPagedViewAndWorkspace(ClassLoader cl, String pagedName, String wsName) {
        try {
            Class<?> pvClass = Class.forName(pagedName, false, cl);
            Method scrollTo = findMethod(pvClass, "scrollTo", int.class, int.class);
            if (scrollTo != null) {
                module.hook(scrollTo)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(new XposedInterface.Hooker() {
                        @Override
                        public Object intercept(XposedInterface.Chain chain) throws Throwable {
                            if (cleanedUp) return chain.proceed();
                            Object res = chain.proceed();
                            if (cleanedUp || (!enabled && wsStates.isEmpty())) return res;
                            Object self = chain.getThisObject();
                            if (self instanceof ViewGroup) {
                                ViewGroup vg = (ViewGroup) self;
                                if (isCandidateWorkspace(vg)) {
                                    applyCylinderForWorkspace(vg);
                                }
                            }
                            return res;
                        }
                    });
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            module.log(5, TAG, "Failed hooking " + pagedName + ": " + t.getMessage());
        }

        try {
            Class<?> wsClass = Class.forName(wsName, false, cl);
            Method dispatchDraw = findMethod(wsClass, "dispatchDraw", Canvas.class);
            if (dispatchDraw != null) {
                module.hook(dispatchDraw)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(new XposedInterface.Hooker() {
                        @Override
                        public Object intercept(XposedInterface.Chain chain) throws Throwable {
                            if (cleanedUp) return chain.proceed();
                            if (enabled || !wsStates.isEmpty()) {
                                Object self = chain.getThisObject();
                                if (self instanceof ViewGroup) {
                                    applyCylinderForWorkspace((ViewGroup) self);
                                }
                            }
                            return chain.proceed();
                        }
                    });
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            module.log(5, TAG, "Failed hooking " + wsName + ": " + t.getMessage());
        }
    }

    private void ensureReceiverRegistered(Context appCtx) {
        if (appCtx == null || registeredContext != null) return;
        registeredContext = appCtx;
        try {
            receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (cleanedUp || intent == null) return;
                    if (LauncherCylinderConfig.ACTION_CONFIG_CHANGED.equals(intent.getAction())) {
                        String style = intent.getStringExtra(LauncherCylinderConfig.KEY_STYLE);
                        int intensity = intent.getIntExtra(LauncherCylinderConfig.KEY_INTENSITY, 100);
                        boolean fade = intent.getBooleanExtra(LauncherCylinderConfig.KEY_FADE, true);
                        boolean spin = intent.getBooleanExtra(LauncherCylinderConfig.KEY_SPIN_ICONS, true);
                        config = new LauncherCylinderConfig.Snapshot(style, intensity, fade, spin);
                        invalidateDedupCache();
                        refreshEnabledOnly();
                    }
                }
            };
            IntentFilter filter = new IntentFilter(LauncherCylinderConfig.ACTION_CONFIG_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                appCtx.registerReceiver(receiver, filter);
            }
        } catch (Throwable ignored) {}
    }

    public void onRemotePrefsChanged(String key) {
        if (cleanedUp) return;
        if (!LauncherCylinderConfig.isCylinderPrefKey(key)) return;
        refreshConfigNow();
        invalidateDedupCache();
        if (!enabled) {
            final ViewGroup ws = lastWorkspaceRef.get();
            if (ws != null) {
                ws.post(new Runnable() {
                    @Override
                    public void run() {
                        if (cleanedUp) return;
                        resetWorkspaceAll(ws, getState(ws));
                        restoreVivoScrollEffect(ws, getState(ws));
                    }
                });
            }
        }
    }

    public void cleanupForHotReload() {
        cleanedUp = true;
        installed = false;
        enabled = false;
        final ViewGroup ws = lastWorkspaceRef.get();
        final WorkspaceState st = ws != null ? wsStates.get(ws) : null;
        if (ws != null) {
            Runnable resetTask = new Runnable() {
                @Override
                public void run() {
                    try {
                        resetWorkspaceAll(ws, st);
                        restoreVivoScrollEffect(ws, st);
                    } catch (Throwable ignored) {}
                }
            };
            if (Looper.myLooper() == Looper.getMainLooper()) {
                resetTask.run();
            } else {
                try {
                    ws.post(resetTask);
                } catch (Throwable ignored) {}
            }
        }
        if (registeredContext != null && receiver != null) {
            try {
                registeredContext.unregisterReceiver(receiver);
            } catch (Throwable ignored) {}
            registeredContext = null;
            receiver = null;
        }
        lastWorkspaceRef = new WeakReference<>(null);
        wsStates.clear();
        candidateCache.clear();
        iconsContainerCache.clear();
    }

    private void invalidateDedupCache() {
        ViewGroup ws = lastWorkspaceRef.get();
        if (ws != null) {
            WorkspaceState st = wsStates.get(ws);
            if (st != null) {
                st.lastAppliedScrollX = Integer.MIN_VALUE;
            }
        }
    }

    private SharedPreferences resolvePrefs() {
        SharedPreferences prefs = null;
        if (prefsProvider != null) {
            try {
                prefs = prefsProvider.get();
            } catch (Throwable ignored) {}
        }
        if (prefs == null && module != null) {
            try {
                prefs = module.getRemotePreferences(LauncherCylinderConfig.REMOTE_PREFS_NAME);
            } catch (Throwable ignored) {}
        }
        return prefs;
    }

    private void refreshEnabledOnly() {
        enabled = LauncherCylinderConfig.isEnabled(resolvePrefs());
    }

    private void refreshConfigNow() {
        SharedPreferences prefs = resolvePrefs();
        enabled = LauncherCylinderConfig.isEnabled(prefs);
        config = LauncherCylinderConfig.readFromPrefs(prefs);
    }

    private boolean isCandidateWorkspace(ViewGroup vg) {
        Boolean cached = candidateCache.get(vg);
        if (cached != null) {
            return cached.booleanValue();
        }
        String clsName = vg.getClass().getName();
        String lower = clsName.toLowerCase();
        if (lower.contains("folder") || lower.contains("drawer") || lower.contains("allapps")
                || lower.contains("preview") || lower.contains("indicator") || lower.contains("search")
                || lower.contains("picker") || lower.contains("widget") || lower.contains("theme")
                || lower.contains("recycler") || lower.contains("scrollview") || lower.contains("webview")
                || lower.contains("edittext") || lower.contains("hotseat") || lower.contains("dock")
                || lower.contains("hiboard") || lower.contains("minusone") || lower.contains("banner")) {
            candidateCache.put(vg, Boolean.FALSE);
            return false;
        }
        if (lower.endsWith(".workspace") || lower.contains("exploreworkspace")
                || lower.contains("launcherworkspace") || lower.contains("originworkspace")) {
            candidateCache.put(vg, Boolean.TRUE);
            return true;
        }
        int w = vg.getWidth();
        int h = vg.getHeight();
        int cnt = vg.getChildCount();
        if (w <= 0 || h <= 0 || cnt < 2) {
            return false;
        }
        int screenH = vg.getResources().getDisplayMetrics().heightPixels;
        int screenW = vg.getResources().getDisplayMetrics().widthPixels;
        if (w < screenW * 0.75f || h < screenH * 0.45f) {
            candidateCache.put(vg, Boolean.FALSE);
            return false;
        }
        View c0 = vg.getChildAt(0);
        View c1 = vg.getChildAt(1);
        if (c0 != null && c1 != null
                && c0.getWidth() >= w * 0.65f
                && c0.getHeight() >= h * 0.50f
                && Math.abs(c1.getLeft() - c0.getLeft()) >= w * 0.65f) {
            candidateCache.put(vg, Boolean.TRUE);
            return true;
        }
        candidateCache.put(vg, Boolean.FALSE);
        return false;
    }

    private WorkspaceState getState(ViewGroup ws) {
        WorkspaceState st = wsStates.get(ws);
        if (st == null) {
            st = new WorkspaceState();
            st.randomStyleIdx = pickNextRandom(-1, LauncherCylinderConfig.CONCRETE_COUNT);
            st.density = ws.getResources().getDisplayMetrics().density;
            wsStates.put(ws, st);
        }
        return st;
    }

    private void applyCylinderForWorkspace(ViewGroup ws) {
        WorkspaceState st = getState(ws);

        if (cleanedUp) return;
        if (!enabled) {
            if (st.anyDirty) {
                resetWorkspaceAll(ws, st);
            }
            if (st.savedVivoScrollEffect > 0) {
                restoreVivoScrollEffect(ws, st);
            }
            return;
        }

        // Fast 5ns per-frame deduplication across scrollTo / onScrollChanged / dispatchDraw!
        int scrollX = ws.getScrollX();
        LauncherCylinderConfig.Snapshot cfg = this.config;
        int styleIdx = LauncherCylinderConfig.styleIndex(cfg.style);
        if (scrollX == st.lastAppliedScrollX && styleIdx == st.lastAppliedStyle) {
            return;
        }

        lastWorkspaceRef = new WeakReference<>(ws);

        // Fast native checks every frame (no reflection!)
        if (ws.getVisibility() != View.VISIBLE || ws.getAlpha() < 0.90f
                || ws.getScaleX() < 0.90f || ws.getScaleY() < 0.90f) {
            if (st.anyDirty) {
                resetWorkspaceAll(ws, st);
            }
            st.lastAppliedScrollX = scrollX;
            st.lastAppliedStyle = styleIdx;
            return;
        }

        int count = ws.getChildCount();
        int wsW = ws.getWidth();
        if (count <= 1 || wsW <= 0) {
            if (st.anyDirty) {
                resetWorkspaceAll(ws, st);
            }
            return;
        }

        int pageStep = 0;
        View first = ws.getChildAt(0);
        View second = ws.getChildAt(1);
        if (first != null && second != null) {
            pageStep = Math.abs(second.getLeft() - first.getLeft());
        }
        if (pageStep <= 0) {
            pageStep = wsW;
        }

        int padL = ws.getPaddingLeft();
        int padR = ws.getPaddingRight();
        float screenCenter = scrollX + padL + (wsW - padL - padR) * 0.5f;
        float totalSpan = count * (float) pageStep;

        // Check if ANY page is strictly mid-transition (absP in [0.0004 .. 0.9996], <0.5px rest!)
        boolean scrollingNow = false;
        for (int i = 0; i < count; i++) {
            View cell = ws.getChildAt(i);
            if (cell == null || cell.getWidth() <= 0) continue;
            float p = computePageProgress(cell, screenCenter, pageStep, totalSpan, count);
            float absP = Math.abs(p);
            if (absP >= 0.0004f && absP <= 0.9996f) {
                scrollingNow = true;
                break;
            }
        }

        if (!scrollingNow) {
            st.wasScrolling = false;
            if (st.anyDirty) {
                resetWorkspaceAll(ws, st);
            }
            st.lastAppliedScrollX = scrollX;
            st.lastAppliedStyle = styleIdx;
            return;
        }

        // Reflection checks ONLY ONCE at the start of a swipe (ZERO reflection during 120Hz frames!)
        boolean isRandom = LauncherCylinderConfig.STYLE_RANDOM.equals(cfg.style);
        long nowMs = android.os.SystemClock.uptimeMillis();
        if (!st.wasScrolling) {
            float stateScale = readStateScale(ws);
            if (stateScale > 0.01f && stateScale < 0.90f) {
                if (st.anyDirty) {
                    resetWorkspaceAll(ws, st);
                }
                st.lastAppliedScrollX = scrollX;
                st.lastAppliedStyle = styleIdx;
                return;
            }
            ensureVivoNativeEffectNeutral(ws, st);
            st.wasScrolling = true;
            // Anti-spring-bounce cooldown (240ms): never re-roll random style during landing settle!
            if (isRandom && (nowMs - st.lastSwipeActiveMs) > 240L) {
                st.randomStyleIdx = pickNextRandom(st.lastRandomIdx, LauncherCylinderConfig.CONCRETE_COUNT);
                st.lastRandomIdx = st.randomStyleIdx;
            }
            if (!loggedFirstActive) {
                loggedFirstActive = true;
                module.log(4, TAG, "Active 120Hz Cylinder FX on " + ws.getClass().getName()
                    + " pages=" + count + " step=" + pageStep + " style=" + cfg.style);
            }
        }
        st.lastSwipeActiveMs = nowMs;

        int resolvedStyle = isRandom ? st.randomStyleIdx : styleIdx;
        float density = st.density > 0f ? st.density : 3f;

        for (int i = 0; i < count; i++) {
            View cell = ws.getChildAt(i);
            if (cell == null) continue;
            int cellW = cell.getWidth();
            int cellH = cell.getHeight();
            if (cellW <= 0 || cellH <= 0) continue;

            ViewGroup icons = getIconsContainerCached(cell);
            float p = computePageProgress(cell, screenCenter, pageStep, totalSpan, count);
            float absP = Math.abs(p);

            if (absP < 0.0004f || absP > 0.9996f) {
                if (st.anyDirty) {
                    LauncherCylinderEngine.resetPage(cell, icons);
                }
                continue;
            }

            preparePageForCylinder(cell, icons);
            // Pure GPU RenderNode mutation — NO cell.invalidate() / ws.invalidate()!
            LauncherCylinderEngine.applyPageTransform(
                cell, icons, p, cellW, cellH, density, cfg, resolvedStyle
            );
            st.anyDirty = true;
        }

        st.lastAppliedScrollX = scrollX;
        st.lastAppliedStyle = styleIdx;
    }

    private float computePageProgress(View cell, float screenCenter, int pageStep, float totalSpan, int count) {
        float cellCenter = cell.getLeft() + cell.getWidth() * 0.5f;
        float delta = screenCenter - cellCenter;
        if (count >= 2 && totalSpan > 0f) {
            if (delta > totalSpan * 0.5f) {
                delta -= totalSpan;
            } else if (delta < -totalSpan * 0.5f) {
                delta += totalSpan;
            }
        }
        return delta / Math.max(1f, (float) pageStep);
    }

    private void preparePageForCylinder(View cell, ViewGroup icons) {
        // Keep Vivo's native CellLayout layerType intact so OriginOS glass/widget compositor
        // never desyncs (no top-half translucent glitch during page moving!).
        // Only relax clipChildren on icons container so swirling icons stay clean inside page.
        if (icons != null) {
            if (icons.getClipChildren()) icons.setClipChildren(false);
            if (icons.getClipToPadding()) icons.setClipToPadding(false);
        }
    }

    private void resetWorkspaceAll(ViewGroup ws, WorkspaceState st) {
        if (ws == null) return;
        int count = ws.getChildCount();
        for (int i = 0; i < count; i++) {
            View cell = ws.getChildAt(i);
            if (cell != null) {
                LauncherCylinderEngine.resetPage(cell, getIconsContainerCached(cell));
            }
        }
        if (st != null) {
            st.anyDirty = false;
            st.wasScrolling = false;
            st.lastAppliedScrollX = Integer.MIN_VALUE;
        }
    }

    private float readStateScale(ViewGroup ws) {
        Class<?> cls = ws.getClass();
        if (stateScaleClass != cls) {
            stateScaleClass = cls;
            mGetStateScale = null;
            try {
                Method m = cls.getMethod("getStateScale");
                m.setAccessible(true);
                mGetStateScale = m;
            } catch (Throwable ignored) {}
        }
        Method m = mGetStateScale;
        if (m != null) {
            try {
                Object res = m.invoke(ws);
                if (res instanceof Float) {
                    return (Float) res;
                }
            } catch (Throwable ignored) {}
        }
        return 1f;
    }

    private void ensureVivoNativeEffectNeutral(ViewGroup ws, WorkspaceState st) {
        lookupScrollEffectMethods(ws);
        Method getter = mGetCurrentScrollEffect;
        Method setter = mSetScrollEffect;
        if (getter == null || setter == null) return;
        try {
            Object res = getter.invoke(ws);
            if (res instanceof Integer) {
                int cur = (Integer) res;
                if (cur != 0) {
                    if (st.savedVivoScrollEffect < 0) {
                        st.savedVivoScrollEffect = cur;
                    }
                    setter.invoke(ws, 0);
                }
            }
        } catch (Throwable ignored) {}
    }

    private void restoreVivoScrollEffect(ViewGroup ws, WorkspaceState st) {
        if (ws == null || st == null || st.savedVivoScrollEffect <= 0) return;
        lookupScrollEffectMethods(ws);
        Method setter = mSetScrollEffect;
        if (setter != null) {
            try {
                setter.invoke(ws, st.savedVivoScrollEffect);
            } catch (Throwable ignored) {}
        }
        st.savedVivoScrollEffect = -1;
    }

    private void lookupScrollEffectMethods(ViewGroup ws) {
        Class<?> cls = ws.getClass();
        if (scrollEffectClass == cls) return;
        scrollEffectClass = cls;
        mGetCurrentScrollEffect = null;
        mSetScrollEffect = null;
        try {
            Method g = cls.getMethod("getCurrentScrollEffect");
            g.setAccessible(true);
            mGetCurrentScrollEffect = g;
        } catch (Throwable ignored) {}
        try {
            Method s = cls.getMethod("setScrollEffect", int.class);
            s.setAccessible(true);
            mSetScrollEffect = s;
        } catch (Throwable ignored) {}
    }

    private ViewGroup getIconsContainerCached(View cell) {
        if (cell == null) return null;
        ViewGroup cached = iconsContainerCache.get(cell);
        if (cached != null) return cached;

        ViewGroup resolved = resolveIconsContainer(cell);
        if (resolved != null) {
            iconsContainerCache.put(cell, resolved);
        }
        return resolved;
    }

    private ViewGroup resolveIconsContainer(View cell) {
        Class<?> cls = cell.getClass();
        if (shortcutsClass != cls) {
            shortcutsClass = cls;
            mGetShortcutsAndWidgets = null;
            try {
                Method m = cls.getMethod("getShortcutsAndWidgets");
                m.setAccessible(true);
                mGetShortcutsAndWidgets = m;
            } catch (Throwable ignored) {
                try {
                    Method m2 = cls.getMethod("getShortcutAndWidgetContainer");
                    m2.setAccessible(true);
                    mGetShortcutsAndWidgets = m2;
                } catch (Throwable ignored2) {}
            }
        }
        Method m = mGetShortcutsAndWidgets;
        if (m != null) {
            try {
                Object res = m.invoke(cell);
                if (res instanceof ViewGroup) {
                    return (ViewGroup) res;
                }
            } catch (Throwable ignored) {}
        }
        if (cell instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) cell;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View c = vg.getChildAt(i);
                if (c instanceof ViewGroup) {
                    String sname = c.getClass().getSimpleName();
                    if (sname.contains("ShortcutAndWidget") || sname.contains("IconContainer")) {
                        return (ViewGroup) c;
                    }
                }
            }
            if (vg.getChildCount() == 1 && vg.getChildAt(0) instanceof ViewGroup) {
                ViewGroup inner = (ViewGroup) vg.getChildAt(0);
                if (inner.getChildCount() >= 2) {
                    return inner;
                }
            }
            return vg;
        }
        return null;
    }

    private int pickNextRandom(int prev, int poolSize) {
        if (poolSize <= 1) return 0;
        int idx = rng.nextInt(poolSize);
        if (idx == prev) {
            idx = (idx + 1 + rng.nextInt(poolSize - 1)) % poolSize;
        }
        return idx;
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            try {
                Method m = cur.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }
}
