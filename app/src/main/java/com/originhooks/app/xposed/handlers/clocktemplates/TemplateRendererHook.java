package com.originhooks.app.xposed.handlers.clocktemplates;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hooks OriginOS 6/7 `SystemUIPlugin` `TimeComponent` & Integration AOD lifecycle to render
 * Monet Bubble and Liquid Glass clock templates smoothly across Lockscreen ↔ AOD transitions.
 * Uses `ClockXposedCompat` (`libxposed` API 102, `ExceptionMode.PROTECTIVE`) and cleans up
 * every overlay and handler callback on LSPosed Hot Reload.
 */
final class TemplateRendererHook {
    private static final Handler sMain = new Handler(Looper.getMainLooper());
    private static final Set<Object> sComponents = Collections.newSetFromMap(new WeakHashMap<Object, Boolean>());
    private static final Map<Object, float[]> sLastBoxBounds = Collections.synchronizedMap(new WeakHashMap<Object, float[]>());
    private static final Map<Object, Boolean> sCompAodState = Collections.synchronizedMap(new WeakHashMap<Object, Boolean>());
    private static final Map<Object, Long> sLastTimeMs = Collections.synchronizedMap(new WeakHashMap<Object, Long>());
    private static final Map<Object, List<TextView>> sOffscreenHiddenDigits = Collections.synchronizedMap(new WeakHashMap<Object, List<TextView>>());
    private static final Set<Class<?>> sHookedSubclasses = Collections.newSetFromMap(new WeakHashMap<Class<?>, Boolean>());
    private static final Set<Class<?>> sHookedAodRectClasses = Collections.newSetFromMap(new WeakHashMap<Class<?>, Boolean>());
    private static volatile boolean sGlobalInAod = false;
    private static volatile float sLastAodBurnDx = 0.0f;
    private static volatile float sLastAodScale = 0.77f;
    private static volatile boolean sAodPosLogged = false;
    private static final ConcurrentHashMap<String, Method> sMethodCache = new ConcurrentHashMap<>();
    private static volatile boolean sHooksInstalled = false;
    private static volatile Context sLastCtx = null;
    private static volatile List<Object> sHotReloadSnapshotComponents = null;
    private static volatile Map<Object, float[]> sHotReloadSnapshotBounds = null;

    private static final String[] KNOWN_TIME_COMPONENT_SUBCLASSES = {
        "com.vivo.systemuiplugin.keyguard.time.style.s1.S1TimeComponent",
        "com.vivo.systemuiplugin.keyguard.time.style.s2.S2TimeComponent",
        "com.vivo.systemuiplugin.keyguard.time.style.s3.S3TimeComponent",
        "com.vivo.systemuiplugin.keyguard.time.style.s5.S5TimeComponent",
        "com.vivo.systemuiplugin.keyguard.time.style.s6.S6TimeComponent",
        "com.vivo.systemuiplugin.keyguard.time.style.s7.S7TimeComponent",
        "com.vivo.systemuiplugin.keyguard.time.style.s8.S8TimeComponent",
        "com.vivo.systemuiplugin.keyguard.time.style.s9.S9TimeComponent",
        "com.vivo.systemuiplugin.keyguard.time.style.s10.S10TimeComponent",
        "com.vivo.systemuiplugin.keyguard.time.style.s12.S12TimeComponent",
    };

    private static final Runnable sRefreshCallback = new Runnable() {
        @Override
        public void run() {
            refreshAll(sLastCtx);
        }
    };

    private static final Runnable sNotifyAodRectRunnable = new Runnable() {
        @Override
        public void run() {
            pushAodRectUpdate();
        }
    };

    private TemplateRendererHook() {
    }

    static Object callCached(Object obj, String name) {
        return callCached(obj, name, null);
    }

    static Object callCached(Object obj, String name, Class<?>[] paramTypes, Object... args) {
        if (obj == null) return null;
        Class<?> cls = obj.getClass();
        String cacheKey = cls.getName() + "#" + name + "#" + (paramTypes == null ? 0 : paramTypes.length);
        Method method = sMethodCache.get(cacheKey);
        if (method == null) {
            method = ClockXposedCompat.findMethodInHierarchy(cls, name, paramTypes);
            if (method == null) {
                return ClockXposedCompat.callMethod(obj, name, args);
            }
            method.setAccessible(true);
            sMethodCache.put(cacheKey, method);
        }
        try {
            if (args != null && args.length > 0) {
                return method.invoke(obj, args);
            }
            return method.invoke(obj);
        } catch (Throwable unused) {
            return null;
        }
    }

    static synchronized void installHooks(ClassLoader classLoader) {
        if (sHooksInstalled || classLoader == null) return;
        Class<?> timeCompCls = ClockXposedCompat.findClassIfExists(
            "com.vivo.systemuiplugin.keyguard.time.style.TimeComponent",
            classLoader
        );
        if (timeCompCls == null) return;
        sHooksInstalled = true;

        ClockXposedCompat.AfterHook registerAfter = param -> {
            if (param.getThisObject() != null) {
                ensureSubclassHooks(param.getThisObject().getClass());
                registerAndSchedule(param.getThisObject());
            }
        };

        try {
            ClockXposedCompat.hookAllMethods(timeCompCls, "load", null, registerAfter);
            ClockXposedCompat.hookAllMethods(timeCompCls, "loadDof", null, registerAfter);
            ClockXposedCompat.hookAllMethods(timeCompCls, "updateTime", null, param -> {
                Object target = param.getThisObject();
                if (target == null) return;
                Object[] args = param.getArgs();
                if (args.length > 0 && args[0] instanceof Long && (Long) args[0] > 1000L) {
                    sLastTimeMs.put(target, (Long) args[0]);
                }
                ensureSubclassHooks(target.getClass());
                registerAndSchedule(target);
            });
            ClockXposedCompat.hookAllMethods(timeCompCls, "updateDate", null, param -> {
                Object target = param.getThisObject();
                if (target == null) return;
                Object[] args = param.getArgs();
                if (args.length > 0 && args[0] instanceof Long && (Long) args[0] > 1000L) {
                    sLastTimeMs.put(target, (Long) args[0]);
                }
                ensureSubclassHooks(target.getClass());
                TemplateClockOverlay overlay = findOverlay(target);
                if (overlay != null && overlay.isActive()) {
                    long ts = (args.length > 0 && args[0] instanceof Long && (Long) args[0] > 1000L)
                        ? (Long) args[0]
                        : System.currentTimeMillis();
                    overlay.syncLiveTimeIfStale(ts);
                } else {
                    maybeRegisterOrApply(target);
                }
            });
            ClockXposedCompat.hookAllMethods(timeCompCls, "updateFont", null, registerAfter);
            ClockXposedCompat.hookAllMethods(timeCompCls, "updateStyleId", null, registerAfter);
            ClockXposedCompat.hookAllMethods(timeCompCls, "updateTimeViewByStyleId", null, registerAfter);
            ClockXposedCompat.hookAllMethods(timeCompCls, "updateAlignRule", null, registerAfter);
            ClockXposedCompat.hookAllMethods(timeCompCls, "updateClockMaterial", null, registerAfter);

            // Prevent offscreen 3D/wallpaper bitmap baking (`ThemePictureSingleTextureView`) from
            // rasterizing ghost stock clock digits behind our overlay while keeping the date crisp.
            ClockXposedCompat.hookAllMethods(timeCompCls, "saveColorAndShadow", null, param -> {
                Object target = param.getThisObject();
                if (target == null) return;
                handleOffscreenColorAndShadowCache(target);
            });

            ClockXposedCompat.AfterHook blurSourceAfter = param -> {
                Object target = param.getThisObject();
                if (target == null) return;
                TemplateClockOverlay overlay = findOverlay(target);
                if (overlay != null && overlay.isActive()) {
                    Bitmap bmp = resolveBlurSource(target);
                    float ratio = resolveBlurScaleRatio(target);
                    ViewGroup root = resolveBlurRootView(target);
                    overlay.onBlurSourceUpdated(bmp, ratio, root);
                }
            };
            ClockXposedCompat.hookAllMethods(timeCompCls, "updateTimeBlurSource", null, blurSourceAfter);
            ClockXposedCompat.hookAllMethods(timeCompCls, "updateUseBlurSource", null, blurSourceAfter);

            ClockXposedCompat.hookAllMethods(timeCompCls, "tryRefreshClockMaterial", null, param -> {
                Object target = param.getThisObject();
                if (target == null) return;
                ensureSubclassHooks(target.getClass());
                TemplateClockOverlay overlay = findOverlay(target);
                if (overlay != null && overlay.isActive()) {
                    overlay.keepStockHiddenFast(target);
                    overlay.syncLiveTimeIfStale(resolveCurrentTimeMs(target));
                    overlay.syncShadeAlpha(target);
                } else {
                    registerAndSchedule(target);
                }
            });

            ClockXposedCompat.hookAllMethods(timeCompCls, "handleMaterialProcess", null, param -> {
                Object target = param.getThisObject();
                if (target == null) return;
                ensureSubclassHooks(target.getClass());
                TemplateClockOverlay overlay = findOverlay(target);
                Object[] args = param.getArgs();
                if (args.length > 0 && args[0] != null) {
                    Object info = args[0];
                    boolean isKg = readBoolField(info, "isKeyguardShowing", true);
                    boolean isInAod = readBoolField(info, "isInAod", false);
                    boolean asAod = readBoolField(info, "asAod", false);
                    boolean inTransition = readBoolField(info, "isInAodTransition", false);
                    float aodProgress = readFloatField(info, "aodProgress", 1.0f);
                    boolean aod = isKg && (isInAod || ((asAod && (!inTransition || aodProgress <= 0.5f)) || (inTransition && aodProgress <= 0.5f)));
                    sCompAodState.put(target, aod);
                    if (overlay != null && overlay.isActive()) {
                        overlay.setAodState(target, aod);
                    }
                }
                if (overlay != null && overlay.isActive()) {
                    overlay.keepStockHiddenFast(target);
                    overlay.syncShadeAlpha(target);
                } else {
                    maybeRegisterOrApply(target);
                }
            });

            ClockXposedCompat.hookAllMethods(timeCompCls, "setAvoidEvent", null, param -> {
                Object target = param.getThisObject();
                if (target == null) return;
                ensureSubclassHooks(target.getClass());
                TemplateClockOverlay overlay = findOverlay(target);
                if (overlay != null && overlay.isActive()) {
                    overlay.syncShadeAlpha(target);
                } else {
                    maybeRegisterOrApply(target);
                }
            });

            ClockXposedCompat.hookAllMethods(timeCompCls, "updateTimeViewLayout", null, param -> {
                Object target = param.getThisObject();
                Object[] args = param.getArgs();
                if (target == null || args.length < 4) return;
                ensureSubclassHooks(target.getClass());
                float bw = args[2] instanceof Float ? (Float) args[2] : 0.0f;
                float bh = args[3] instanceof Float ? (Float) args[3] : 0.0f;
                if (bw > 40.0f && bh > 40.0f) {
                    sLastBoxBounds.put(target, new float[]{bw, bh});
                }
                TemplateClockOverlay overlay = findOverlay(target);
                if (overlay != null && overlay.isActive()) {
                    overlay.setBoxBounds(bw, bh);
                    overlay.keepStockHiddenFast(target);
                } else {
                    maybeRegisterOrApply(target);
                }
            });

            ClockXposedCompat.hookAllMethods(timeCompCls, "updateTimeEditEdgeDragState", null, param -> {
                Object target = param.getThisObject();
                Object[] args = param.getArgs();
                if (target == null || args.length < 1 || args[0] == null) return;
                ensureSubclassHooks(target.getClass());
                int dragState = ClockXposedCompat.getIntField(args[0], "dragState", -1);
                if (dragState == 0) {
                    registerAndSchedule(target);
                    sMain.removeCallbacks(sNotifyAodRectRunnable);
                    sMain.postDelayed(sNotifyAodRectRunnable, 120L);
                }
            });

            ClockXposedCompat.hookAllMethods(timeCompCls, "updateGlassViewSensorState", null, param -> {
                Object target = param.getThisObject();
                Object[] args = param.getArgs();
                if (target == null || args.length < 1 || !(args[0] instanceof Integer)) return;
                TemplateClockOverlay overlay = findOverlay(target);
                if (overlay != null) {
                    overlay.onSensorRimLight((Integer) args[0]);
                }
            });

            ClockXposedCompat.BeforeHook unloadBefore = param -> {
                Object target = param.getThisObject();
                if (target == null) return;
                synchronized (sComponents) {
                    sComponents.remove(target);
                }
                removeOverlayFromComponent(target);
            };
            ClockXposedCompat.hookAllMethods(timeCompCls, "unLoad", unloadBefore, null);
            ClockXposedCompat.hookAllMethods(timeCompCls, "onDestroy", unloadBefore, null);

            // Upfront hook concrete S1..S12 subclasses so already-live TimeComponent instances
            // (after LSPosed Hot Reload or widget resize) are captured on the very next tick.
            for (int i = 0; i < KNOWN_TIME_COMPONENT_SUBCLASSES.length; i++) {
                Class<?> subCls = ClockXposedCompat.findClassIfExists(KNOWN_TIME_COMPONENT_SUBCLASSES[i], classLoader);
                if (subCls != null) {
                    ensureSubclassHooks(subCls);
                }
            }

            // Eagerly register Settings.Secure observer in SystemUI so Apply from com.bbk.theme
            // takes effect immediately even before the first lockscreen tick after Hot Reload.
            if (!TemplateConfig.isEditorProcess()) {
                Context appCtx = resolveProcessApplicationContext();
                if (appCtx != null) {
                    sLastCtx = appCtx;
                    TemplateConfig.ensureLoaded(appCtx);
                    TemplateConfig.setObserverCallback(appCtx, sRefreshCallback);
                }
            }

            hookIntegrationAod(classLoader);
            hookAodTranslationMath(classLoader);
            ClockXposedCompat.log("Hooked TimeComponent lifecycle");
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("TemplateRendererHook install error: " + th.getMessage(), th);
        }
    }

    private static Context resolveProcessApplicationContext() {
        try {
            Class<?> atCls = Class.forName("android.app.ActivityThread");
            Method curAppM = atCls.getMethod("currentApplication");
            Object app = curAppM.invoke(null);
            if (app instanceof Context) {
                Context appCtx = ((Context) app).getApplicationContext();
                return appCtx != null ? appCtx : (Context) app;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static synchronized List<Object> exportHotReloadComponents() {
        List<Object> snap = sHotReloadSnapshotComponents;
        sHotReloadSnapshotComponents = null;
        if (snap != null && !snap.isEmpty()) {
            return snap;
        }
        synchronized (sComponents) {
            return sComponents.isEmpty() ? Collections.emptyList() : new ArrayList<>(sComponents);
        }
    }

    static synchronized Map<Object, float[]> exportHotReloadBoxBounds() {
        Map<Object, float[]> snap = sHotReloadSnapshotBounds;
        sHotReloadSnapshotBounds = null;
        if (snap != null && !snap.isEmpty()) {
            return snap;
        }
        IdentityHashMap<Object, float[]> copy = new IdentityHashMap<>();
        synchronized (sLastBoxBounds) {
            for (Map.Entry<Object, float[]> entry : sLastBoxBounds.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    copy.put(entry.getKey(), entry.getValue().clone());
                }
            }
        }
        return copy;
    }

    static void restoreHotReloadState(List<?> components, Map<?, ?> boxBounds) {
        if (boxBounds != null && !boxBounds.isEmpty()) {
            for (Map.Entry<?, ?> entry : boxBounds.entrySet()) {
                Object key = entry.getKey();
                Object val = entry.getValue();
                if (key != null && val instanceof float[]) {
                    float[] arr = (float[]) val;
                    if (arr.length == 2 && arr[0] > 40.0f && arr[1] > 40.0f) {
                        sLastBoxBounds.put(key, arr.clone());
                    }
                }
            }
        }
        if (components == null || components.isEmpty()) return;
        int restored = 0;
        for (int i = 0; i < components.size(); i++) {
            Object comp = components.get(i);
            if (comp == null || isThumbnail(comp)) continue;
            ensureSubclassHooks(comp.getClass());
            synchronized (sComponents) {
                sComponents.add(comp);
            }
            restored++;
        }
        if (restored > 0) {
            ClockXposedCompat.log("Restored " + restored + " live TimeComponent(s) after Hot Reload");
            Context appCtx = sLastCtx != null ? sLastCtx : resolveProcessApplicationContext();
            if (appCtx != null) {
                sLastCtx = appCtx;
                TemplateConfig.loadFromSecure(appCtx);
                TemplateConfig.setObserverCallback(appCtx, sRefreshCallback);
            }
            sMain.post(() -> {
                if (ClockXposedCompat.isActive()) {
                    refreshAll(sLastCtx);
                }
            });
        }
    }

    static synchronized void cleanupForHotReload() {
        sMain.removeCallbacksAndMessages(null);
        final ArrayList<Object> comps;
        synchronized (sComponents) {
            comps = new ArrayList<>(sComponents);
            sComponents.clear();
        }
        sHotReloadSnapshotComponents = comps.isEmpty() ? null : new ArrayList<>(comps);
        IdentityHashMap<Object, float[]> boundsSnap = new IdentityHashMap<>();
        synchronized (sLastBoxBounds) {
            for (Map.Entry<Object, float[]> entry : sLastBoxBounds.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    boundsSnap.put(entry.getKey(), entry.getValue().clone());
                }
            }
        }
        sHotReloadSnapshotBounds = boundsSnap.isEmpty() ? null : boundsSnap;
        final ArrayList<List<TextView>> hiddenOffscreenLists = new ArrayList<>();
        synchronized (sOffscreenHiddenDigits) {
            hiddenOffscreenLists.addAll(sOffscreenHiddenDigits.values());
            sOffscreenHiddenDigits.clear();
        }
        Runnable restoreTask = () -> {
            for (int i = 0; i < comps.size(); i++) {
                removeOverlayFromComponent(comps.get(i));
            }
            for (int i = 0; i < hiddenOffscreenLists.size(); i++) {
                List<TextView> list = hiddenOffscreenLists.get(i);
                if (list == null) continue;
                for (int j = 0; j < list.size(); j++) {
                    TextView tv = list.get(j);
                    if (tv != null) {
                        try {
                            tv.setVisibility(View.VISIBLE);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            restoreTask.run();
        } else {
            sMain.post(restoreTask);
        }
        sLastBoxBounds.clear();
        sCompAodState.clear();
        sLastTimeMs.clear();
        synchronized (sHookedSubclasses) {
            sHookedSubclasses.clear();
        }
        synchronized (sHookedAodRectClasses) {
            sHookedAodRectClasses.clear();
        }
        sMethodCache.clear();
        sGlobalInAod = false;
        sLastAodBurnDx = 0.0f;
        sAodPosLogged = false;
        sHooksInstalled = false;
        sLastCtx = null;
    }

    private static void removeOverlayFromComponent(Object comp) {
        if (comp == null) return;
        try {
            Object tv = callCached(comp, "getTimeView");
            if (tv instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) tv;
                View found = vg.findViewWithTag(TemplateClockOverlay.TAG_OVERLAY);
                if (found instanceof TemplateClockOverlay) {
                    ((TemplateClockOverlay) found).clearOverlayAndRestoreStock(comp);
                    vg.removeView(found);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void ensureSubclassHooks(Class<?> cls) {
        if (cls == null) return;
        synchronized (sHookedSubclasses) {
            if (sHookedSubclasses.contains(cls)) return;
            sHookedSubclasses.add(cls);
        }
        try {
            Method m = ClockXposedCompat.findMethodInHierarchy(cls, "getAodPositionRect", null);
            boolean shouldHookAodRect = false;
            if (m != null && !Modifier.isAbstract(m.getModifiers())) {
                synchronized (sHookedAodRectClasses) {
                    shouldHookAodRect = sHookedAodRectClasses.add(m.getDeclaringClass());
                }
            }
            if (shouldHookAodRect) {
                ClockXposedCompat.hookMethod(m, null, param -> {
                    Object target = param.getThisObject();
                    if (!TemplateConfig.isEnabled() || target == null || TemplateConfig.getActive().templateId == 0) {
                        return;
                    }
                    Object tv = callCached(target, "getTimeView");
                    if (tv instanceof ViewGroup) {
                        ViewGroup vg = (ViewGroup) tv;
                        View found = vg.findViewWithTag(TemplateClockOverlay.TAG_OVERLAY);
                        if (found instanceof TemplateClockOverlay) {
                            TemplateClockOverlay overlay = (TemplateClockOverlay) found;
                            if (overlay.isActive()) {
                                Rect rect = new Rect();
                                if (overlay.computeVisualScreenRect(vg, rect)) {
                                    param.setResult(rect);
                                }
                            }
                        }
                    }
                });
                ClockXposedCompat.log("Hooked getAodPositionRect on " + cls.getSimpleName());
            }
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("ensureSubclassHooks(aodRect) error: " + th.getMessage(), th);
        }
        // Concrete S1..S9 subclasses override `updateTime(long, boolean)` without calling super.
        try {
            Method updateTimeM = cls.getDeclaredMethod("updateTime", long.class, boolean.class);
            if (!Modifier.isAbstract(updateTimeM.getModifiers())) {
                ClockXposedCompat.hookMethod(updateTimeM, null, param -> {
                    Object target = param.getThisObject();
                    if (target == null) return;
                    Object[] args = param.getArgs();
                    long ts = (args.length > 0 && args[0] instanceof Long && (Long) args[0] > 1000L)
                        ? (Long) args[0]
                        : System.currentTimeMillis();
                    sLastTimeMs.put(target, ts);
                    TemplateClockOverlay overlay = findOverlay(target);
                    if (overlay != null && overlay.isActive()) {
                        overlay.syncLiveTimeIfStale(ts);
                    } else {
                        maybeRegisterOrApply(target);
                    }
                });
                ClockXposedCompat.log("Hooked updateTime on " + cls.getSimpleName());
            }
        } catch (NoSuchMethodException ignored) {
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("ensureSubclassHooks(updateTime) error: " + th.getMessage(), th);
        }
    }

    private static void handleOffscreenColorAndShadowCache(Object comp) {
        try {
            Object tvObj = callCached(comp, "getTimeView");
            if (tvObj instanceof View) {
                Context ctx = ((View) tvObj).getContext();
                if (ctx != null) {
                    Context appCtx = ctx.getApplicationContext();
                    sLastCtx = appCtx != null ? appCtx : ctx;
                    TemplateConfig.ensureLoaded(sLastCtx);
                }
            }
            TemplateConfig.Snapshot active = TemplateConfig.getActive();
            if (!TemplateConfig.isEnabled() || active.templateId == 0) {
                List<TextView> prev = sOffscreenHiddenDigits.remove(comp);
                if (prev != null) {
                    for (int i = 0; i < prev.size(); i++) {
                        TextView tv = prev.get(i);
                        if (tv != null) {
                            tv.setVisibility(View.VISIBLE);
                        }
                    }
                }
                return;
            }
            Object cacheObj = ClockXposedCompat.getObjectField(comp, "colorAndShadowCache");
            if (!(cacheObj instanceof List)) return;
            List<?> cacheList = (List<?>) cacheObj;
            ArrayList<TextView> hidden = new ArrayList<>();
            for (int i = 0; i < cacheList.size(); i++) {
                Object mapObj = cacheList.get(i);
                if (!(mapObj instanceof Map)) continue;
                Map<?, ?> map = (Map<?, ?>) mapObj;
                ArrayList<Object> keysToRemove = new ArrayList<>();
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    Object key = entry.getKey();
                    if (key instanceof TextView) {
                        TextView digitTv = (TextView) key;
                        if (TemplateClockOverlay.isStockClockDigit(comp, digitTv)) {
                            digitTv.setVisibility(View.INVISIBLE);
                            hidden.add(digitTv);
                            keysToRemove.add(key);
                        }
                    }
                }
                for (int k = 0; k < keysToRemove.size(); k++) {
                    map.remove(keysToRemove.get(k));
                }
            }
            if (!hidden.isEmpty()) {
                sOffscreenHiddenDigits.put(comp, hidden);
            }
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("handleOffscreenColorAndShadowCache error: " + th.getMessage(), th);
        }
    }

    private static long resolveCurrentTimeMs(Object comp) {
        Long tracked = sLastTimeMs.get(comp);
        if (tracked != null && tracked > 1000L) {
            return tracked;
        }
        Object showTime = callCached(comp, "getCurrentShowTime");
        if (showTime instanceof Long && (Long) showTime > 1000L) {
            return (Long) showTime;
        }
        return System.currentTimeMillis();
    }

    private static void hookIntegrationAod(ClassLoader classLoader) {
        Class<?> interactorCls = ClockXposedCompat.findClassIfExists(
            "com.vivo.systemuiplugin.keyguard.aod.interactor.IntegrationAodInteractorImpl",
            classLoader
        );
        if (interactorCls == null) return;
        try {
            ClockXposedCompat.hookAllMethods(interactorCls, "updateOS7TimeRealRect", param -> {
                Object[] args = param.getArgs();
                if (!TemplateConfig.isEnabled() || args.length < 1 || !(args[0] instanceof Rect)) return;
                Rect rect = getActiveKeyguardVisualRect(false);
                if (rect != null) param.setArg(0, rect);
            }, null);

            ClockXposedCompat.hookAllMethods(interactorCls, "updateOS6TimeRealRect", param -> {
                Object[] args = param.getArgs();
                if (!TemplateConfig.isEnabled() || args.length < 1 || !(args[0] instanceof Rect)) return;
                Rect rect = getActiveKeyguardVisualRect(true);
                if (rect != null) param.setArg(0, rect);
            }, null);

            ClockXposedCompat.hookAllMethods(interactorCls, "updateAodShowState", null, param -> {
                Object[] args = param.getArgs();
                if (args.length > 0 && args[0] != null) {
                    if (Boolean.TRUE.equals(callCached(args[0], "isShow"))) {
                        sGlobalInAod = true;
                        applyAodStateToAll(true);
                    }
                }
                applyAodOffsetsToAll();
            });

            ClockXposedCompat.AfterHook transitionAfter = param -> {
                Object target = param.getThisObject();
                if (target == null) return;
                try {
                    Object repo = ClockXposedCompat.getObjectField(target, "keyguardAodRepo");
                    if (repo == null) return;
                    Object cur = ClockXposedCompat.getObjectField(repo, "currentTransitionStateSupportLauncherAod");
                    if (cur == null) return;
                    boolean inAod = Boolean.TRUE.equals(callCached(cur, "inAod"));
                    boolean inKg = Boolean.TRUE.equals(callCached(cur, "inKeyguard"));
                    if (inAod && !sGlobalInAod) {
                        sGlobalInAod = true;
                        applyAodStateToAll(true);
                    } else if (inKg && sGlobalInAod) {
                        sGlobalInAod = false;
                        sLastAodBurnDx = 0.0f;
                        applyAodStateToAll(false);
                    }
                } catch (Throwable ignored) {
                }
            };
            ClockXposedCompat.hookAllMethods(interactorCls, "onTransitionStateChanged", null, transitionAfter);
            ClockXposedCompat.hookAllMethods(interactorCls, "dispatchIntegrationAodState", null, transitionAfter);

            Class<?> modelCls = ClockXposedCompat.findClassIfExists(
                "com.vivo.systemuiplugin.keyguard.aod.data.IntegrationAodModel",
                classLoader
            );
            if (modelCls != null) {
                ClockXposedCompat.hookAllMethods(modelCls, "onUpdateAodRect", param -> {
                    Object[] args = param.getArgs();
                    if (!TemplateConfig.isEnabled() || args.length < 2 || !(args[1] instanceof Rect)) return;
                    int type = args[0] instanceof Integer ? (Integer) args[0] : -1;
                    Rect rect = getActiveKeyguardVisualRect(type != 6);
                    if (rect != null) param.setArg(1, rect);
                }, null);
                ClockXposedCompat.log("Hooked IntegrationAodModel.onUpdateAodRect");
            }
            ClockXposedCompat.log("Hooked IntegrationAodInteractorImpl");
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("hookIntegrationAod error: " + th.getMessage(), th);
        }
    }

    private static void hookAodTranslationMath(ClassLoader classLoader) {
        Class<?> aodStateCls = ClockXposedCompat.findClassIfExists(
            "com.vivo.systemuiplugin.keyguard.time.style.animator.state.IntegrationAodState",
            classLoader
        );
        if (aodStateCls != null) {
            ClockXposedCompat.hookDeclaredMethod(
                aodStateCls,
                "updateAodTranslateXY",
                new Class<?>[]{float.class, float.class},
                param -> {
                    Object[] args = param.getArgs();
                    if (args.length >= 1 && args[0] instanceof Float) {
                        sLastAodBurnDx = (Float) args[0];
                    }
                },
                null
            );
        }

        Class<?> posUtilsCls = ClockXposedCompat.findClassIfExists(
            "com.vivo.systemuiplugin.keyguard.util.TimePositionUtils",
            classLoader
        );
        if (posUtilsCls != null) {
            ClockXposedCompat.hookDeclaredMethod(
                posUtilsCls,
                "calculateParentTranslationForChild",
                new Class<?>[]{ViewGroup.class, View.class, int[].class, float.class},
                null,
                param -> {
                    Object[] args = param.getArgs();
                    if (!TemplateConfig.isEnabled() || args.length < 4 || !(args[0] instanceof ViewGroup)
                        || TemplateConfig.getActive().templateId == 0) {
                        return;
                    }
                    ViewGroup vg = (ViewGroup) args[0];
                    View found = vg.findViewWithTag(TemplateClockOverlay.TAG_OVERLAY);
                    if (!(found instanceof TemplateClockOverlay)) return;
                    TemplateClockOverlay overlay = (TemplateClockOverlay) found;
                    if (!overlay.isActive()) return;
                    int[] targetPos = args[2] instanceof int[] ? (int[]) args[2] : null;
                    float scale = args[3] instanceof Float ? (Float) args[3] : 1.0f;
                    if (scale > 0.1f && scale <= 1.0f) {
                        sLastAodScale = scale;
                    }
                    float[] orig = param.getResult() instanceof float[] ? (float[]) param.getResult() : null;
                    float[] custom = overlay.computeAodParentTranslation(vg, targetPos, scale, sLastAodBurnDx, orig);
                    if (custom == null || custom.length < 2) return;
                    if (!sAodPosLogged) {
                        sAodPosLogged = true;
                        ClockXposedCompat.log("TimePositionUtils AOD override active (scale=" + scale + ")");
                    }
                    param.setResult(custom);
                }
            );
        }
    }

    private static Rect getActiveKeyguardVisualRect(boolean useScaledAod) {
        ArrayList<Object> list;
        synchronized (sComponents) {
            list = new ArrayList<>(sComponents);
        }
        for (int i = 0; i < list.size(); i++) {
            Object comp = list.get(i);
            if (isThumbnail(comp) || !Boolean.TRUE.equals(callCached(comp, "isKeyguard"))) continue;
            Object tv = callCached(comp, "getTimeView");
            if (!(tv instanceof ViewGroup)) continue;
            ViewGroup vg = (ViewGroup) tv;
            View found = vg.findViewWithTag(TemplateClockOverlay.TAG_OVERLAY);
            if (!(found instanceof TemplateClockOverlay)) continue;
            TemplateClockOverlay overlay = (TemplateClockOverlay) found;
            if (!overlay.isActive()) continue;
            Rect rect = new Rect();
            boolean ok = (useScaledAod && vg.getScaleX() > 0.95f)
                ? overlay.computeScaledAodScreenRect(vg, sLastAodScale, rect)
                : overlay.computeVisualScreenRect(vg, rect);
            if (ok) return rect;
        }
        return null;
    }

    private static void applyAodStateToAll(boolean isAod) {
        ArrayList<Object> list;
        synchronized (sComponents) {
            list = new ArrayList<>(sComponents);
        }
        for (int i = 0; i < list.size(); i++) {
            Object comp = list.get(i);
            if (isThumbnail(comp) || !Boolean.TRUE.equals(callCached(comp, "isKeyguard"))) continue;
            sCompAodState.put(comp, isAod);
            TemplateClockOverlay overlay = findOverlay(comp);
            if (overlay != null && overlay.isActive()) {
                overlay.setAodState(comp, isAod);
            }
        }
    }

    private static boolean readBoolField(Object obj, String fieldName, boolean fallback) {
        Object val = ClockXposedCompat.getObjectField(obj, fieldName);
        return val instanceof Boolean ? (Boolean) val : fallback;
    }

    private static float readFloatField(Object obj, String fieldName, float fallback) {
        Object val = ClockXposedCompat.getObjectField(obj, fieldName);
        return val instanceof Float ? (Float) val : fallback;
    }

    private static void applyAodOffsetsToAll() {
        ArrayList<Object> list;
        synchronized (sComponents) {
            list = new ArrayList<>(sComponents);
        }
        for (int i = 0; i < list.size(); i++) {
            Object comp = list.get(i);
            if (isThumbnail(comp)) continue;
            Object tv = callCached(comp, "getTimeView");
            if (!(tv instanceof ViewGroup)) continue;
            ViewGroup vg = (ViewGroup) tv;
            View found = vg.findViewWithTag(TemplateClockOverlay.TAG_OVERLAY);
            if (found instanceof TemplateClockOverlay) {
                ((TemplateClockOverlay) found).applyAodInfoOffset(vg, computeIsAod(vg.getContext(), comp));
            }
        }
    }

    private static void pushAodRectUpdate() {
        if (!ClockXposedCompat.isActive()) return;
        ArrayList<Object> list;
        synchronized (sComponents) {
            list = new ArrayList<>(sComponents);
        }
        for (int i = 0; i < list.size(); i++) {
            Object comp = list.get(i);
            if (!isThumbnail(comp) && Boolean.TRUE.equals(callCached(comp, "isKeyguard"))) {
                try {
                    callCached(comp, "onGlobalLayoutReady");
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static TemplateClockOverlay findOverlay(Object comp) {
        Object tv = callCached(comp, "getTimeView");
        if (!(tv instanceof ViewGroup)) return null;
        View found = ((ViewGroup) tv).findViewWithTag(TemplateClockOverlay.TAG_OVERLAY);
        return found instanceof TemplateClockOverlay ? (TemplateClockOverlay) found : null;
    }

    private static void maybeRegisterOrApply(Object target) {
        if (target == null || isThumbnail(target) || !ClockXposedCompat.isActive()) return;
        boolean tracked;
        synchronized (sComponents) {
            tracked = sComponents.contains(target);
        }
        if (!tracked || (TemplateConfig.isEnabled() && (!TemplateConfig.isLoaded() || TemplateConfig.getActive().templateId != 0))) {
            registerAndSchedule(target);
        }
    }

    private static void registerAndSchedule(final Object comp) {
        if (comp == null || isThumbnail(comp) || !ClockXposedCompat.isActive()) return;
        synchronized (sComponents) {
            sComponents.add(comp);
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyToComponent(comp);
        } else {
            sMain.post(() -> {
                if (ClockXposedCompat.isActive()) {
                    applyToComponent(comp);
                }
            });
        }
    }

    static void refreshAll(Context context) {
        if (context != null) {
            Context appCtx = context.getApplicationContext();
            sLastCtx = appCtx != null ? appCtx : context;
            TemplateConfig.ensureLoaded(sLastCtx);
        }
        final ArrayList<Object> list;
        synchronized (sComponents) {
            list = new ArrayList<>(sComponents);
        }
        Runnable task = () -> {
            for (int i = 0; i < list.size(); i++) {
                applyToComponent(list.get(i));
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            sMain.post(task);
        }
    }

    private static Bitmap resolveBlurSource(Object comp) {
        try {
            Object bmp = callCached(comp, "getBlurSource");
            if (bmp instanceof Bitmap) return (Bitmap) bmp;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static float resolveBlurScaleRatio(Object comp) {
        try {
            Object ratio = callCached(comp, "getBlurScaleRatio");
            if (ratio instanceof Float && (Float) ratio > 0.01f) return (Float) ratio;
        } catch (Throwable ignored) {
        }
        return 1.0f;
    }

    private static ViewGroup resolveBlurRootView(Object comp) {
        try {
            Object container = callCached(comp, "getContainer");
            if (container == null) {
                container = ClockXposedCompat.getObjectField(comp, "container");
            }
            if (container instanceof View) {
                ViewParent parent = ((View) container).getParent();
                if (parent instanceof ViewGroup) {
                    return (ViewGroup) parent;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static View resolveEditBoxView(Object comp) {
        if (comp == null) return null;
        try {
            Object container = callCached(comp, "getContainer");
            if (container == null) {
                container = ClockXposedCompat.getObjectField(comp, "container");
            }
            if (container == null) return null;
            Object boxObj = callCached(container, "getEditBox");
            if (!(boxObj instanceof View)) {
                boxObj = callCached(container, "getBoxView");
            }
            return boxObj instanceof View ? (View) boxObj : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static float[] resolveContainerBoxBounds(Object comp) {
        if (comp == null) return null;
        try {
            View box = resolveEditBoxView(comp);
            if (box != null) {
                // Prefer explicit pixel LayoutParams first so mid-drag/style-switch frames
                // immediately reflect the new grid size before the next layout pass runs.
                ViewGroup.LayoutParams lp = box.getLayoutParams();
                if (lp != null && lp.width > 40 && lp.height > 40) {
                    return new float[]{lp.width, lp.height};
                }
                if (box.getWidth() > 40 && box.getHeight() > 40) {
                    return new float[]{box.getWidth(), box.getHeight()};
                }
            }
        } catch (Throwable ignored) {
        }

        // OriginOS 6 Keyguard/Editor: TimeComponent.gridRepo holds the exact grid box
        // (GridChildViewLayoutParams or ElementRegion * gridSize) even without an editBox.
        float[] gridBounds = resolveGridRepoBoxBounds(comp);
        if (gridBounds != null) {
            return gridBounds;
        }

        float[] cached = sLastBoxBounds.get(comp);
        if (cached != null && cached.length == 2 && cached[0] > 40.0f && cached[1] > 40.0f) {
            return new float[]{cached[0], cached[1]};
        }

        return resolveStockTimeViewBoxBounds(comp);
    }

    private static float[] resolveGridRepoBoxBounds(Object comp) {
        try {
            Object gridRepo = ClockXposedCompat.getObjectField(comp, "gridRepo");
            if (gridRepo == null) {
                gridRepo = callCached(comp, "getGridRepo");
            }
            if (gridRepo == null) return null;

            Object paramsFlow = callCached(gridRepo, "getTimeDestLayoutParams");
            Object layoutParams = paramsFlow != null ? callCached(paramsFlow, "getValue") : null;
            if (layoutParams != null) {
                float w = readFloatProp(layoutParams, "getWidth", "width");
                float h = readFloatProp(layoutParams, "getHeight", "height");
                if (w > 40.0f && h > 40.0f) {
                    return new float[]{w, h};
                }
            }

            Object region = callCached(gridRepo, "getDestTimeRegion");
            Object cfgFlow = callCached(gridRepo, "getGridConfig");
            Object cfg = cfgFlow != null ? callCached(cfgFlow, "getValue") : null;
            if (region != null && cfg != null) {
                int cols = readIntProp(region, "getColCount", "colCount");
                int rows = readIntProp(region, "getRowCount", "rowCount");
                float gridSize = readFloatProp(cfg, "getGridSize", "gridSize");
                if (cols > 0 && rows > 0 && gridSize > 10.0f) {
                    float w = cols * gridSize;
                    float h = rows * gridSize;
                    if (w > 40.0f && h > 40.0f) {
                        return new float[]{w, h};
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static float[] resolveStockTimeViewBoxBounds(Object comp) {
        try {
            Object tvObj = callCached(comp, "getTimeView");
            if (!(tvObj instanceof ViewGroup)) return null;
            ViewGroup vg = (ViewGroup) tvObj;
            int w = vg.getWidth();
            ViewGroup.LayoutParams lp = vg.getLayoutParams();
            if (lp != null && lp.width > 40) {
                w = lp.width;
            }
            int maxStockBottom = 0;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child == null || TemplateClockOverlay.TAG_OVERLAY.equals(child.getTag())) continue;
                if (child.getVisibility() == View.GONE) continue;
                if (child.getBottom() > maxStockBottom) {
                    maxStockBottom = child.getBottom();
                }
            }
            if (w > 40 && maxStockBottom > 60) {
                return new float[]{w, maxStockBottom};
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static float readFloatProp(Object obj, String getter, String field) {
        Object val = callCached(obj, getter);
        if (val instanceof Number) return ((Number) val).floatValue();
        Object fv = ClockXposedCompat.getObjectField(obj, field);
        return fv instanceof Number ? ((Number) fv).floatValue() : 0.0f;
    }

    private static int readIntProp(Object obj, String getter, String field) {
        Object val = callCached(obj, getter);
        if (val instanceof Number) return ((Number) val).intValue();
        return ClockXposedCompat.getIntField(obj, field, 0);
    }

    private static void applyToComponent(Object comp) {
        if (comp == null || isThumbnail(comp)) return;
        if (isOffscreen(comp)) {
            removeOverlayFromComponent(comp);
            return;
        }
        try {
            Object tv = callCached(comp, "getTimeView");
            if (!(tv instanceof ViewGroup)) return;
            ViewGroup vg = (ViewGroup) tv;
            Context ctx = vg.getContext();
            if (ctx == null) return;

            Context appCtx = ctx.getApplicationContext();
            sLastCtx = appCtx != null ? appCtx : ctx;
            TemplateConfig.ensureLoaded(sLastCtx);
            TemplateConfig.setObserverCallback(sLastCtx, sRefreshCallback);

            TemplateConfig.Snapshot active = TemplateConfig.getActive();
            if (TemplateConfig.isEnabled() && active.templateId != 0) {
                long timeMs = resolveCurrentTimeMs(comp);
                boolean isKg = Boolean.TRUE.equals(callCached(comp, "isKeyguard"));
                int contentType = isKg ? 2 : 1;
                Object ctObj = callCached(comp, "getContentType");
                if (ctObj instanceof Integer) {
                    contentType = (Integer) ctObj;
                }
                Object vibObj = callCached(comp, "getVibrancyScaleFix");
                float vibScale = (vibObj instanceof Float && (Float) vibObj > 0.05f) ? (Float) vibObj : 1.0f;
                boolean isAod = computeIsAod(ctx, comp);

                TemplateClockOverlay overlay = TemplateClockOverlay.findOrCreate(comp, vg);
                float[] resolved = resolveContainerBoxBounds(comp);
                if (resolved != null && resolved.length == 2 && resolved[0] > 40.0f && resolved[1] > 40.0f) {
                    overlay.seedBoxBounds(resolved[0], resolved[1]);
                    sLastBoxBounds.put(comp, resolved);
                } else {
                    float[] cachedBounds = sLastBoxBounds.get(comp);
                    if (cachedBounds != null && cachedBounds.length == 2 && cachedBounds[0] > 40.0f && cachedBounds[1] > 40.0f) {
                        overlay.seedBoxBounds(cachedBounds[0], cachedBounds[1]);
                    }
                }

                Bitmap blurSource = isKg ? null : resolveBlurSource(comp);
                float blurScaleRatio = isKg ? 1.0f : resolveBlurScaleRatio(comp);
                ViewGroup blurRootView = isKg ? null : resolveBlurRootView(comp);
                overlay.apply(active, timeMs, isKg, contentType, vibScale, isAod, blurSource, blurScaleRatio, blurRootView);
                if (isKg) {
                    sMain.removeCallbacks(sNotifyAodRectRunnable);
                    sMain.postDelayed(sNotifyAodRectRunnable, 120L);
                }
                return;
            }

            View existing = vg.findViewWithTag(TemplateClockOverlay.TAG_OVERLAY);
            if (existing instanceof TemplateClockOverlay) {
                ((TemplateClockOverlay) existing).clearOverlayAndRestoreStock(comp);
            }
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("applyToComponent error: " + th.getMessage(), th);
        }
    }

    private static boolean computeIsAod(Context context, Object comp) {
        try {
            Boolean tracked = sCompAodState.get(comp);
            if (tracked != null) return tracked;
            if (Boolean.TRUE.equals(callCached(comp, "isAodPreview"))) return true;
            try {
                Object anim = callCached(comp, "getStateAnimator");
                if (anim != null) {
                    Object lastMisc = ClockXposedCompat.getObjectField(anim, "lastMisc");
                    if (lastMisc != null && readBoolField(lastMisc, "asAod", false)
                        && readFloatField(lastMisc, "aodProgress", 1.0f) < 0.65f) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {
            }
            Object mat = callCached(comp, "getUpdatedClockMaterial");
            if (mat != null && readBoolField(mat, "asAod", false)) return true;
            if (!Boolean.TRUE.equals(callCached(comp, "isKeyguard"))) return false;
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return sGlobalInAod || (pm != null && !pm.isInteractive());
        } catch (Throwable unused) {
            return false;
        }
    }

    private static boolean isThumbnail(Object comp) {
        try {
            return Boolean.TRUE.equals(callCached(comp, "isForThumbnail"));
        } catch (Throwable unused) {
            return false;
        }
    }

    private static boolean isOffscreen(Object comp) {
        try {
            return Boolean.TRUE.equals(callCached(comp, "isOffscreen"));
        } catch (Throwable unused) {
            return false;
        }
    }
}
