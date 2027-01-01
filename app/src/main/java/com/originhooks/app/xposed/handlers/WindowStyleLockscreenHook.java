package com.originhooks.app.xposed.handlers;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

public final class WindowStyleLockscreenHook {
    private static final String TAG = WindowStyleConfig.TAG + ".SystemUI";
    private static final int STATE_SHADE = 0;
    private static final int STATE_KEYGUARD = 1;
    private static final int STATE_SHADE_LOCKED = 2;

    // VivoPanelHolderState constants
    private static final int HOLDER_COLLAPSED = 0;
    private static final int HOLDER_OPENING = 1;
    private static final int HOLDER_COLLAPSING = 2;
    private static final int HOLDER_OPENED = 3;

    private final XposedInterface module;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final WindowStyleWeatherHelper weatherHelper;

    private volatile boolean installed;
    private volatile boolean cleanedUp = false;
    private volatile boolean featureEnabled = false;
    private volatile int cachedMask = -1;
    private volatile Class<?> qsCenterWindowClass;

    // Authoritative SystemUI lockscreen state
    private volatile boolean keyguardShowing = false;
    private volatile boolean keyguardOccluded = false;
    private volatile boolean keyguardFadingAway = false;
    private volatile boolean bouncerShowing = false;
    private volatile boolean headsUpShowing = false;
    private volatile boolean isDozing = false;
    private volatile boolean isScreenOn = true;
    private volatile int statusBarState = -1;
    private volatile long lastUnlockMs = 0L;

    // Authoritative Vivo Control Center + Notification Center state (0ms open/close!)
    private volatile boolean vivoHolderSeen = false;
    private volatile int qsCenterState = HOLDER_COLLAPSED;
    private volatile int panelViewState = HOLDER_COLLAPSED;
    private volatile boolean qsCenterCollapsing = false;
    private volatile boolean horizonSwitching = false;
    private volatile boolean verticalSwitching = false;

    // Frame-accurate Shade expansion fraction (0.0f = closed / heads-up only, 1.0f = fully open)
    private volatile boolean shadeFractionSeen = false;
    private volatile float shadeFraction = 0f;
    private volatile boolean shadeExpFlag = false;

    // AOSP fallback shade expansion state
    private volatile boolean shadeExpanded = false;

    private WeakReference<ViewGroup> shadeWindowRef = new WeakReference<>(null);
    private WeakReference<View> qsCenterViewRef = new WeakReference<>(null);
    private WeakReference<WindowStyleEffectView> effectViewRef = new WeakReference<>(null);
    private Context registeredContext;
    private BroadcastReceiver receiver;
    private ContentObserver secureObserver;

    public WindowStyleLockscreenHook(XposedInterface module) {
        this.module = module;
        this.weatherHelper = new WindowStyleWeatherHelper(module);
    }

    public void install(ClassLoader cl) {
        if (installed || cleanedUp || cl == null) return;
        installed = true;
        featureEnabled = WindowStyleConfig.isFeatureEnabled(module);
        resolveQsCenterWindowClass(cl);
        hookNotificationShadeWindowView(cl);
        hookVivoPanelHolderState(cl);
        hookShadeExpansionStateManager(cl);
        hookStatusBarStateController(cl);
        hookKeyguardStateController(cl);
        hookNotificationShadeWindowController(cl);
    }

    private void hookNotificationShadeWindowView(ClassLoader cl) {
        try {
            Class<?> cls = Class.forName("com.android.systemui.shade.NotificationShadeWindowView", false, cl);
            int hooked = 0;

            try {
                Method onAttached = cls.getDeclaredMethod("onAttachedToWindow");
                module.hook(onAttached)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(new XposedInterface.Hooker() {
                        @Override
                        public Object intercept(XposedInterface.Chain chain) throws Throwable {
                            if (cleanedUp) return chain.proceed();
                            Object res = chain.proceed();
                            Object self = chain.getThisObject();
                            if (self instanceof ViewGroup) {
                                onShadeWindowReady((ViewGroup) self);
                            }
                            return res;
                        }
                    });
                hooked++;
            } catch (Throwable ignored) {}

            try {
                Method onDetached = cls.getDeclaredMethod("onDetachedFromWindow");
                module.hook(onDetached)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(new XposedInterface.Hooker() {
                        @Override
                        public Object intercept(XposedInterface.Chain chain) throws Throwable {
                            if (cleanedUp) return chain.proceed();
                            Object self = chain.getThisObject();
                            if (self == shadeWindowRef.get()) {
                                detachFromShade();
                            }
                            return chain.proceed();
                        }
                    });
                hooked++;
            } catch (Throwable ignored) {}

            try {
                Method dispatchTouch = cls.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
                module.hook(dispatchTouch)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(new XposedInterface.Hooker() {
                        @Override
                        public Object intercept(XposedInterface.Chain chain) throws Throwable {
                            if (cleanedUp) return chain.proceed();
                            Object self = chain.getThisObject();
                            if (self instanceof ViewGroup && shadeWindowRef.get() != self) {
                                onShadeWindowReady((ViewGroup) self);
                            }
                            WindowStyleEffectView view = effectViewRef.get();
                            Object arg0 = chain.getArg(0);
                            if (view != null && view.getVisibility() == View.VISIBLE
                                    && arg0 instanceof MotionEvent
                                    && computeVisibleAlphaFactor() > 0f) {
                                MotionEvent ev = (MotionEvent) arg0;
                                if (WindowStyleConfig.isLockscreenTouchEnabled(module)) {
                                    view.onLauncherTouchEvent(ev);
                                }
                                view.onSnowTouchEvent(ev);
                            }
                            return chain.proceed();
                        }
                    });
                hooked++;
            } catch (Throwable ignored) {}

            try {
                Method onVisChanged = View.class.getDeclaredMethod("onVisibilityChanged", View.class, int.class);
                module.hook(onVisChanged)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(new XposedInterface.Hooker() {
                        @Override
                        public Object intercept(XposedInterface.Chain chain) throws Throwable {
                            // Global View.onVisibilityChanged hook: short-circuit in O(1) when disabled/cleaned.
                            if (cleanedUp || !featureEnabled) return chain.proceed();
                            Object res = chain.proceed();
                            Object self = chain.getThisObject();
                            if (self == null) return res;
                            ViewGroup shade = shadeWindowRef.get();
                            if (shade == null && self instanceof ViewGroup
                                    && "NotificationShadeWindowView".equals(self.getClass().getSimpleName())) {
                                onShadeWindowReady((ViewGroup) self);
                                shade = (ViewGroup) self;
                            }
                            if (shade != null && self == shade) {
                                Object visArg = chain.getArg(1);
                                if (visArg instanceof Integer && ((Integer) visArg) != View.VISIBLE) {
                                    resetPanelStates();
                                }
                                refreshEffectViewImmediate();
                            } else {
                                Class<?> qscClass = qsCenterWindowClass;
                                if (qscClass == null) {
                                    if ("QSCenterWindowView".equals(self.getClass().getSimpleName())) {
                                        qscClass = self.getClass();
                                        qsCenterWindowClass = qscClass;
                                    }
                                }
                                if (qscClass != null && self.getClass() == qscClass) {
                                    qsCenterViewRef = new WeakReference<>((View) self);
                                    Object visArg = chain.getArg(1);
                                    if (visArg instanceof Integer) {
                                        int vis = (Integer) visArg;
                                        if (vis == View.VISIBLE) {
                                            qsCenterCollapsing = false;
                                            if (qsCenterState == HOLDER_COLLAPSED) {
                                                qsCenterState = HOLDER_OPENED;
                                            }
                                        } else {
                                            qsCenterState = HOLDER_COLLAPSED;
                                            qsCenterCollapsing = false;
                                        }
                                        refreshEffectViewImmediate();
                                    }
                                }
                            }
                            return res;
                        }
                    });
                hooked++;
            } catch (Throwable ignored) {}

            module.log(4, TAG, "Hooked NotificationShadeWindowView (" + hooked + ")");
        } catch (Throwable t) {
            module.log(5, TAG, "NotificationShadeWindowView hook failed", t);
        }
    }

    private void hookShadeExpansionStateManager(ClassLoader cl) {
        try {
            Class<?> cls = Class.forName("com.android.systemui.shade.ShadeExpansionStateManager", false, cl);
            int hooked = 0;
            for (Method m : cls.getDeclaredMethods()) {
                if ("onPanelExpansionChanged".equals(m.getName()) && m.getParameterTypes().length == 3) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object a0 = chain.getArg(0);
                                Object a1 = chain.getArg(1);
                                if (a0 instanceof Float && a1 instanceof Boolean) {
                                    shadeFractionSeen = true;
                                    shadeFraction = (Float) a0;
                                    shadeExpFlag = (Boolean) a1;
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                    break;
                }
            }
            module.log(4, TAG, "Hooked ShadeExpansionStateManager (" + hooked + ")");
        } catch (Throwable t) {
            module.log(5, TAG, "ShadeExpansionStateManager hook skipped: " + t.getMessage());
        }
    }

    private void hookVivoPanelHolderState(ClassLoader cl) {
        try {
            Class<?> cls = Class.forName("com.vivo.systemui.statusbar.phone.VivoPanelHolderState", false, cl);
            int hooked = 0;

            for (Method m : cls.getDeclaredMethods()) {
                String name = m.getName();
                Class<?>[] params = m.getParameterTypes();
                if ("setQSCenterState".equals(name) && params.length == 1 && params[0] == int.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object a0 = chain.getArg(0);
                                if (a0 instanceof Integer) {
                                    vivoHolderSeen = true;
                                    int st = (Integer) a0;
                                    qsCenterState = st;
                                    qsCenterCollapsing = (st == HOLDER_COLLAPSING);
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                } else if ("setPanelViewState".equals(name) && params.length == 1 && params[0] == int.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object a0 = chain.getArg(0);
                                if (a0 instanceof Integer) {
                                    vivoHolderSeen = true;
                                    panelViewState = (Integer) a0;
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                } else if ("setHorizonSlideSwitching".equals(name) && params.length == 1 && params[0] == boolean.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object a0 = chain.getArg(0);
                                if (a0 instanceof Boolean) {
                                    vivoHolderSeen = true;
                                    horizonSwitching = (Boolean) a0;
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                } else if ("setVerticalSlideSwitching".equals(name) && params.length == 1 && params[0] == boolean.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object a0 = chain.getArg(0);
                                if (a0 instanceof Boolean) {
                                    vivoHolderSeen = true;
                                    verticalSwitching = (Boolean) a0;
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                } else if ("setCurHolderPage".equals(name) && params.length == 1 && params[0] == int.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object a0 = chain.getArg(0);
                                if (a0 instanceof Integer) {
                                    int page = (Integer) a0;
                                    if (page == 2) { // QSCENTER_OPEN
                                        qsCenterCollapsing = false;
                                        if (qsCenterState == HOLDER_COLLAPSED) qsCenterState = HOLDER_OPENED;
                                    } else if (page == 1) { // PANEL_OPEN
                                        if (panelViewState == HOLDER_COLLAPSED) panelViewState = HOLDER_OPENED;
                                    }
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                }
            }
            module.log(4, TAG, "Hooked VivoPanelHolderState (" + hooked + ")");
        } catch (Throwable t) {
            module.log(5, TAG, "VivoPanelHolderState hook skipped: " + t.getMessage());
        }
    }

    private void hookStatusBarStateController(ClassLoader cl) {
        try {
            Class<?> cls = Class.forName("com.android.systemui.statusbar.StatusBarStateControllerImpl", false, cl);
            int hooked = 0;

            for (Method m : cls.getDeclaredMethods()) {
                String name = m.getName();
                Class<?>[] params = m.getParameterTypes();
                if ("setState".equals(name) && params.length == 2
                        && params[0] == int.class && params[1] == boolean.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object arg0 = chain.getArg(0);
                                if (arg0 instanceof Integer) {
                                    int newState = (Integer) arg0;
                                    statusBarState = newState;
                                    if (newState == STATE_KEYGUARD) {
                                        keyguardShowing = true;
                                        keyguardFadingAway = false;
                                    } else if (newState == STATE_SHADE) {
                                        if (keyguardShowing) {
                                            lastUnlockMs = android.os.SystemClock.uptimeMillis();
                                            resetPanelStates();
                                        }
                                        keyguardShowing = false;
                                        keyguardFadingAway = false;
                                        bouncerShowing = false;
                                    }
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                } else if ("setIsDozing".equals(name) && params.length == 1 && params[0] == boolean.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object arg0 = chain.getArg(0);
                                if (arg0 instanceof Boolean) {
                                    isDozing = (Boolean) arg0;
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                } else if ("onShadeOrQsExpanded".equals(name) && params.length == 1) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object arg0 = chain.getArg(0);
                                if (arg0 instanceof Boolean) {
                                    shadeExpanded = (Boolean) arg0;
                                    if (!vivoHolderSeen && !shadeFractionSeen) {
                                        refreshEffectViewImmediate();
                                    }
                                }
                                return res;
                            }
                        });
                    hooked++;
                }
            }
            module.log(4, TAG, "Hooked StatusBarStateControllerImpl (" + hooked + ")");
        } catch (Throwable t) {
            module.log(5, TAG, "StatusBarStateControllerImpl hook failed", t);
        }
    }

    private void hookKeyguardStateController(ClassLoader cl) {
        try {
            Class<?> cls = Class.forName("com.android.systemui.statusbar.policy.KeyguardStateControllerImpl", false, cl);
            int hooked = 0;

            for (Method m : cls.getDeclaredMethods()) {
                String name = m.getName();
                Class<?>[] params = m.getParameterTypes();
                if ("notifyKeyguardState".equals(name) && params.length == 2
                        && params[0] == boolean.class && params[1] == boolean.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object a0 = chain.getArg(0);
                                Object a1 = chain.getArg(1);
                                if (a0 instanceof Boolean && a1 instanceof Boolean) {
                                    boolean wasShowing = keyguardShowing;
                                    keyguardShowing = (Boolean) a0;
                                    keyguardOccluded = (Boolean) a1;
                                    if (keyguardShowing) {
                                        keyguardFadingAway = false;
                                    } else {
                                        if (wasShowing) {
                                            lastUnlockMs = android.os.SystemClock.uptimeMillis();
                                            resetPanelStates();
                                        }
                                        keyguardFadingAway = false;
                                        bouncerShowing = false;
                                    }
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                } else if ("notifyPrimaryBouncerShowing".equals(name) && params.length == 1 && params[0] == boolean.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object a0 = chain.getArg(0);
                                if (a0 instanceof Boolean) {
                                    bouncerShowing = (Boolean) a0;
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                } else if ("notifyKeyguardFadingAway".equals(name) && params.length == 2) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                keyguardFadingAway = true;
                                lastUnlockMs = android.os.SystemClock.uptimeMillis();
                                resetPanelStates();
                                refreshEffectViewImmediate();
                                return chain.proceed();
                            }
                        });
                    hooked++;
                } else if ("notifyKeyguardDoneFading".equals(name) && params.length == 0) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                keyguardFadingAway = false;
                                refreshEffectViewImmediate();
                                return res;
                            }
                        });
                    hooked++;
                }
            }
            module.log(4, TAG, "Hooked KeyguardStateControllerImpl (" + hooked + ")");
        } catch (Throwable t) {
            module.log(5, TAG, "KeyguardStateControllerImpl hook failed", t);
        }
    }

    private void hookNotificationShadeWindowController(ClassLoader cl) {
        try {
            Class<?> cls = Class.forName("com.android.systemui.shade.NotificationShadeWindowControllerImpl", false, cl);
            int hooked = 0;
            for (Method m : cls.getDeclaredMethods()) {
                String name = m.getName();
                Class<?>[] params = m.getParameterTypes();
                if ("setKeyguardFadingAway".equals(name) && params.length == 1 && params[0] == boolean.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object a0 = chain.getArg(0);
                                if (a0 instanceof Boolean) {
                                    keyguardFadingAway = (Boolean) a0;
                                    refreshEffectViewImmediate();
                                }
                                return chain.proceed();
                            }
                        });
                    hooked++;
                } else if ("setPanelVisible".equals(name) && params.length == 1 && params[0] == boolean.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object a0 = chain.getArg(0);
                                if (Boolean.FALSE.equals(a0)) {
                                    resetPanelStates();
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                } else if ("setQSCenterCollapsing".equals(name) && params.length == 1 && params[0] == boolean.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object a0 = chain.getArg(0);
                                if (a0 instanceof Boolean) {
                                    qsCenterCollapsing = (Boolean) a0;
                                    if (qsCenterCollapsing) {
                                        qsCenterState = HOLDER_COLLAPSING;
                                    }
                                    refreshEffectViewImmediate();
                                }
                                return chain.proceed();
                            }
                        });
                    hooked++;
                } else if ("setHeadsUpShowing".equals(name) && params.length == 1 && params[0] == boolean.class) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(new XposedInterface.Hooker() {
                            @Override
                            public Object intercept(XposedInterface.Chain chain) throws Throwable {
                                if (cleanedUp) return chain.proceed();
                                Object res = chain.proceed();
                                Object a0 = chain.getArg(0);
                                if (a0 instanceof Boolean) {
                                    headsUpShowing = (Boolean) a0;
                                    refreshEffectViewImmediate();
                                }
                                return res;
                            }
                        });
                    hooked++;
                }
            }
            module.log(4, TAG, "Hooked NotificationShadeWindowControllerImpl (" + hooked + ")");
        } catch (Throwable t) {
            module.log(5, TAG, "NotificationShadeWindowControllerImpl hook skipped: " + t.getMessage());
        }
    }

    private void resetPanelStates() {
        qsCenterState = HOLDER_COLLAPSED;
        panelViewState = HOLDER_COLLAPSED;
        qsCenterCollapsing = false;
        horizonSwitching = false;
        verticalSwitching = false;
        shadeExpanded = false;
        shadeFraction = 0f;
        shadeExpFlag = false;
    }

    private void resolveQsCenterWindowClass(ClassLoader cl) {
        if (qsCenterWindowClass != null || cl == null) return;
        try {
            qsCenterWindowClass = Class.forName(
                "com.vivo.systemuiplugin.systemui.vivoqscenter.QSCenterWindowView", false, cl);
        } catch (Throwable ignored) {}
    }

    private void onShadeWindowReady(final ViewGroup shade) {
        if (shade == null || cleanedUp) return;
        resolveQsCenterWindowClass(shade.getClass().getClassLoader());
        shadeWindowRef = new WeakReference<>(shade);
        Context ctx = shade.getContext();
        Context appCtx = ctx.getApplicationContext();
        if (appCtx == null) appCtx = ctx;

        try {
            KeyguardManager km = (KeyguardManager) appCtx.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null && statusBarState < 0) {
                keyguardShowing = km.isKeyguardLocked();
                if (keyguardShowing) statusBarState = STATE_KEYGUARD;
            }
            PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                isScreenOn = pm.isInteractive();
            }
        } catch (Throwable ignored) {}

        ensureObserversRegistered(appCtx);
        cachedMask = WindowStyleConfig.readEffectiveMask(module, appCtx);

        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (cleanedUp) return;
                attachViewToShade(shade);
                refreshEffectViewNow();
            }
        });
    }

    private void attachViewToShade(ViewGroup shade) {
        try {
            WindowStyleEffectView existing = effectViewRef.get();
            if (existing != null && existing.getParent() == shade) {
                ensureTopZ(existing);
                return;
            }
            if (existing != null && existing.getParent() instanceof ViewGroup) {
                ((ViewGroup) existing.getParent()).removeView(existing);
            }

            WindowStyleEffectView view = new WindowStyleEffectView(shade.getContext());
            view.setHideWhenInactive(true);
            view.setClickable(false);
            view.setFocusable(false);
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            ensureTopZ(view);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            );
            shade.addView(view, lp);
            effectViewRef = new WeakReference<>(view);
            module.log(4, TAG, "Attached high-Z WindowStyleEffectView to NotificationShadeWindowView");
        } catch (Throwable t) {
            module.log(5, TAG, "Failed attaching WindowStyleEffectView to SystemUI", t);
        }
    }

    private static void ensureTopZ(View v) {
        if (v == null) return;
        try {
            float d = v.getResources().getDisplayMetrics().density;
            v.setElevation(999f * d);
            v.setTranslationZ(999f * d);
        } catch (Throwable ignored) {}
    }

    private View findQsCenterView(ViewGroup root) {
        View cached = qsCenterViewRef.get();
        if (cached != null && cached.isAttachedToWindow()) return cached;
        if (root == null) return null;
        View found = scanForSimpleName(root, "QSCenterWindowView", 0);
        if (found != null) {
            qsCenterViewRef = new WeakReference<>(found);
            qsCenterWindowClass = found.getClass();
        }
        return found;
    }

    private static View scanForSimpleName(ViewGroup vg, String simpleName, int depth) {
        if (depth > 4) return null;
        int n = vg.getChildCount();
        for (int i = 0; i < n; i++) {
            View c = vg.getChildAt(i);
            if (c == null) continue;
            if (simpleName.equals(c.getClass().getSimpleName())) return c;
            if (c instanceof ViewGroup) {
                View sub = scanForSimpleName((ViewGroup) c, simpleName, depth + 1);
                if (sub != null) return sub;
            }
        }
        return null;
    }

    private void ensureObserversRegistered(final Context appCtx) {
        if (appCtx == null || registeredContext != null) return;
        registeredContext = appCtx;
        try {
            receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (cleanedUp || intent == null) return;
                    String action = intent.getAction();
                    if (WindowStyleConfig.ACTION_EFFECT_CHANGED.equals(action)) {
                        int mask = intent.getIntExtra(WindowStyleConfig.EXTRA_MASK, 0);
                        long ts = intent.getLongExtra(WindowStyleConfig.EXTRA_MASK_TS, System.currentTimeMillis());
                        cachedMask = mask & WindowStyleConfig.ALL_MASK;
                        WindowStyleConfig.saveLocalMask(appCtx, cachedMask, ts);
                        WindowStyleConfig.writeSecureMask(appCtx, cachedMask, ts);
                        refreshEffectViewImmediate();
                    } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                        isScreenOn = false;
                        resetPanelStates();
                        refreshEffectViewImmediate();
                    } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                        isScreenOn = true;
                        try {
                            KeyguardManager km = (KeyguardManager) appCtx.getSystemService(Context.KEYGUARD_SERVICE);
                            if (km != null && km.isKeyguardLocked()) {
                                keyguardShowing = true;
                                keyguardFadingAway = false;
                            }
                        } catch (Throwable ignored) {}
                        refreshEffectViewImmediate();
                    } else if (Intent.ACTION_USER_PRESENT.equals(action)) {
                        isScreenOn = true;
                        keyguardShowing = false;
                        keyguardFadingAway = false;
                        bouncerShowing = false;
                        statusBarState = STATE_SHADE;
                        lastUnlockMs = android.os.SystemClock.uptimeMillis();
                        resetPanelStates();
                        refreshEffectViewImmediate();
                    }
                }
            };
            IntentFilter filter = new IntentFilter();
            filter.addAction(WindowStyleConfig.ACTION_EFFECT_CHANGED);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            if (Build.VERSION.SDK_INT >= 33) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                appCtx.registerReceiver(receiver, filter);
            }
        } catch (Throwable t) {
            module.log(5, TAG, "Failed registering SystemUI receiver", t);
        }

        try {
            secureObserver = new ContentObserver(mainHandler) {
                @Override
                public void onChange(boolean selfChange) {
                    if (cleanedUp) return;
                    int m = WindowStyleConfig.readEffectiveMask(module, appCtx);
                    cachedMask = m;
                    WindowStyleConfig.saveLocalMask(appCtx, m, WindowStyleConfig.readSecureMaskTs(appCtx));
                    refreshEffectViewImmediate();
                }
            };
            appCtx.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(WindowStyleConfig.SECURE_SETTING_KEY),
                true,
                secureObserver
            );
        } catch (Throwable ignored) {}
    }

    public void onRemotePrefsChanged(String key) {
        if (cleanedUp) return;
        if (!WindowStyleConfig.isWindowStylePrefKey(key)) return;
        featureEnabled = WindowStyleConfig.isFeatureEnabled(module);
        Context ctx = registeredContext;
        if (ctx == null) {
            ViewGroup sg = shadeWindowRef.get();
            if (sg != null) ctx = sg.getContext();
        }
        if (WindowStyleConfig.KEY_WS_CLEAR_TS.equals(key)) {
            if (ctx != null) {
                cachedMask = 0;
                WindowStyleConfig.writeEffectMask(ctx, 0);
            }
        } else if (WindowStyleConfig.KEY_WS_EFFECT_MASK.equals(key)
                || WindowStyleConfig.KEY_WS_MASK_UPDATED_TS.equals(key)) {
            int remoteMask = WindowStyleConfig.getRemoteEffectMask(module);
            if (remoteMask >= 0 && ctx != null) {
                long ts = WindowStyleConfig.getRemoteMaskTimestamp(module);
                if (ts <= 0L) ts = System.currentTimeMillis();
                cachedMask = remoteMask;
                WindowStyleConfig.saveLocalMask(ctx, remoteMask, ts);
                WindowStyleConfig.writeSecureMask(ctx, remoteMask, ts);
            }
        } else if (WindowStyleConfig.KEY_WS_SNOW_MELT_TS.equals(key)) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (cleanedUp) return;
                    WindowStyleEffectView v = effectViewRef.get();
                    if (v != null) v.clearAccumulatedSnow();
                }
            });
        }
        refreshEffectViewImmediate();
    }

    /**
     * Returns 0f when overlay MUST be hidden (GONE), or (0f..1f] alpha factor when active.
     * - Heads-up notification banners (fraction == 0f, panels collapsed) ALWAYS return 0f!
     * - Closing Notification Center fades smoothly with shadeFraction and hits 0f at 0ms!
     * - Closing Control Center hits 0f at 0ms via COLLAPSING / setQSCenterCollapsing!
     * - Unlocking Lock Screen hits 0f at 0ms via keyguardFadingAway!
     */
    private float computeVisibleAlphaFactor() {
        if (!isScreenOn || isDozing) return 0f;
        ViewGroup shade = shadeWindowRef.get();
        if (shade != null && shade.getVisibility() != View.VISIBLE) return 0f;
        if (bouncerShowing && WindowStyleConfig.isLockscreenHideBouncer(module)) return 0f;

        // 1) Control Center (Vivo QSCenterWindowView) or horizontal/vertical panel switching
        View qsView = findQsCenterView(shade);
        boolean qsViewVisible = (qsView != null && qsView.getVisibility() == View.VISIBLE && !qsCenterCollapsing);
        boolean qsOpen = qsViewVisible
            || (!qsCenterCollapsing && (qsCenterState == HOLDER_OPENING || qsCenterState == HOLDER_OPENED));
        boolean switching = horizonSwitching || verticalSwitching;

        if (qsOpen || switching) {
            return WindowStyleConfig.isShadeEnabled(module) ? 1.0f : 0f;
        }

        // 2) Notification Center (unlocked OR pulled down on lock screen)
        if (!keyguardShowing) {
            if (panelViewState == HOLDER_COLLAPSING) return 0f;

            // Never leak Lock Screen snow right after unlock onto Home Screen!
            boolean panelExplicitlyOpen = vivoHolderSeen
                && (panelViewState == HOLDER_OPENING || panelViewState == HOLDER_OPENED);
            if ((android.os.SystemClock.uptimeMillis() - lastUnlockMs) < 600L && !panelExplicitlyOpen) {
                return 0f;
            }
            if (vivoHolderSeen && !panelExplicitlyOpen) {
                return 0f;
            }

            if (shadeFractionSeen) {
                if (!shadeExpFlag || shadeFraction <= 0.14f) return 0f;
                if (!WindowStyleConfig.isShadeEnabled(module)) return 0f;
                float t = (shadeFraction - 0.14f) / 0.45f;
                return Math.max(0.05f, Math.min(1.0f, t));
            }

            if (headsUpShowing) return 0f;
            boolean notifOpen = vivoHolderSeen ? panelExplicitlyOpen : shadeExpanded;
            return (notifOpen && WindowStyleConfig.isShadeEnabled(module)) ? 1.0f : 0f;
        }

        // 3) Locked state: verify with KeyguardManager ground truth so unlocked Home Screen NEVER shows lockscreen overlay!
        try {
            Context c = registeredContext != null ? registeredContext : (shade != null ? shade.getContext() : null);
            if (c != null) {
                KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
                if (km != null && !km.isKeyguardLocked()) {
                    keyguardShowing = false;
                    resetPanelStates();
                    return 0f;
                }
            }
        } catch (Throwable ignored) {}

        if (statusBarState == STATE_SHADE_LOCKED) {
            return WindowStyleConfig.isShadeEnabled(module) ? 1.0f : 0f;
        }

        boolean onLockscreen = !keyguardFadingAway && !keyguardOccluded
            && (statusBarState == STATE_KEYGUARD || statusBarState < 0);
        if (onLockscreen) {
            return WindowStyleConfig.isLockscreenEnabled(module) ? 1.0f : 0f;
        }

        return 0f;
    }

    private void refreshEffectViewImmediate() {
        if (cleanedUp) return;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            refreshEffectViewNow();
        } else {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (cleanedUp) return;
                    refreshEffectViewNow();
                }
            });
        }
    }

    private void refreshEffectViewNow() {
        if (cleanedUp) return;
        // Sync Shade Clock RGB + Seconds ticker with actual Shade / Control Center visibility
        ViewGroup shade = shadeWindowRef.get();
        boolean shadeWindowVisible = isScreenOn && !isDozing
            && shade != null && shade.getVisibility() == View.VISIBLE;

        final WindowStyleEffectView view = effectViewRef.get();
        if (view == null) return;

        featureEnabled = WindowStyleConfig.isFeatureEnabled(module);
        int liveMask = WindowStyleConfig.readEffectiveMask(module, view.getContext());
        cachedMask = liveMask;
        int effectiveMask = featureEnabled ? (liveMask & WindowStyleConfig.ALL_MASK) : 0;

        float factor = (effectiveMask != 0) ? computeVisibleAlphaFactor() : 0f;
        boolean active = factor > 0f;

        if (active && (effectiveMask & WindowStyleConfig.BIT_SEASONS) != 0) {
            weatherHelper.start(view.getContext(), new WindowStyleWeatherHelper.Listener() {
                @Override
                public void onWeatherUpdated(WindowStyleWeatherHelper.WeatherState state) {
                    WindowStyleEffectView v = effectViewRef.get();
                    if (v != null) {
                        v.setWeatherState(state);
                    }
                }
            });
        } else {
            weatherHelper.stop();
        }

        view.setSnowOptions(
            WindowStyleConfig.isSnowAccumulateEnabled(module),
            WindowStyleConfig.isSnowBrushEnabled(module),
            WindowStyleConfig.isSnowFrostEnabled(module),
            WindowStyleConfig.getSnowMaxDepthDp(module)
        );
        float baseAlpha = WindowStyleConfig.getLockscreenAlpha(module) / 100.0f;
        view.setAlpha(baseAlpha * factor);
        view.setEffectMask(effectiveMask);

        if (active && view.getParent() instanceof ViewGroup) {
            ensureTopZ(view);
            view.bringToFront();
        }
        view.setActive(active);
    }

    private void detachFromShade() {
        weatherHelper.stop();
        final WindowStyleEffectView view = effectViewRef.get();
        effectViewRef = new WeakReference<>(null);
        if (view != null) {
            Runnable remove = new Runnable() {
                @Override
                public void run() {
                    view.setActive(false);
                    if (view.getParent() instanceof ViewGroup) {
                        ((ViewGroup) view.getParent()).removeView(view);
                    }
                }
            };
            if (Looper.myLooper() == Looper.getMainLooper()) {
                remove.run();
            } else {
                mainHandler.post(remove);
            }
        }
        if (registeredContext != null) {
            try {
                if (receiver != null) registeredContext.unregisterReceiver(receiver);
            } catch (Throwable ignored) {}
            try {
                if (secureObserver != null) registeredContext.getContentResolver().unregisterContentObserver(secureObserver);
            } catch (Throwable ignored) {}
            registeredContext = null;
            receiver = null;
            secureObserver = null;
        }
        shadeWindowRef = new WeakReference<>(null);
        qsCenterViewRef = new WeakReference<>(null);
    }

    public void cleanupForHotReload() {
        cleanedUp = true;
        featureEnabled = false;
        keyguardShowing = false;
        keyguardFadingAway = false;
        headsUpShowing = false;
        resetPanelStates();
        mainHandler.removeCallbacksAndMessages(null);
        detachFromShade();
        qsCenterWindowClass = null;
    }
}
