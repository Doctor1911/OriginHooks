package com.originhooks.app.xposed.handlers;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

public final class WindowStyleLauncherHook {
    private static final String TAG = WindowStyleConfig.TAG + ".Launcher";
    private static final long SYNC_POLL_MS = 1200L;

    private final XposedInterface module;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final WindowStyleWeatherHelper weatherHelper;

    private volatile boolean installed;
    private volatile boolean cleanedUp = false;
    private volatile boolean isLauncherVisible;
    private volatile boolean isScreenOn = true;
    private volatile int cachedMask = -1;

    private WeakReference<Activity> activityRef = new WeakReference<>(null);
    private WeakReference<WindowStyleEffectView> effectViewRef = new WeakReference<>(null);
    private Context registeredContext;
    private BroadcastReceiver receiver;
    private ContentObserver secureObserver;

    private final Runnable liveMaskSyncRunnable = new Runnable() {
        @Override
        public void run() {
            if (cleanedUp || !isLauncherVisible || !isScreenOn) return;
            WindowStyleEffectView v = effectViewRef.get();
            if (v == null) return;
            int live = WindowStyleConfig.readEffectiveMask(module, v.getContext());
            if (live != cachedMask) {
                cachedMask = live;
                WindowStyleConfig.saveLocalMask(v.getContext(), live, 0L);
                refreshEffectViewNow();
            }
            mainHandler.postDelayed(this, SYNC_POLL_MS);
        }
    };

    public WindowStyleLauncherHook(XposedInterface module) {
        this.module = module;
        this.weatherHelper = new WindowStyleWeatherHelper(module);
    }

    public void install(ClassLoader cl) {
        if (installed || cleanedUp) return;
        installed = true;
        try {
            Method onResume = Activity.class.getDeclaredMethod("onResume");
            Method onStop = Activity.class.getDeclaredMethod("onStop");
            Method onDestroy = Activity.class.getDeclaredMethod("onDestroy");
            Method onWindowFocus = Activity.class.getDeclaredMethod("onWindowFocusChanged", boolean.class);
            Method dispatchTouch = Activity.class.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);

            module.hook(onResume)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object res = chain.proceed();
                        Object self = chain.getThisObject();
                        if (self instanceof Activity && isMainLauncherActivity((Activity) self)) {
                            onLauncherResumed((Activity) self);
                        }
                        return res;
                    }
                });

            module.hook(onWindowFocus)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object res = chain.proceed();
                        Object self = chain.getThisObject();
                        Object a0 = chain.getArg(0);
                        if (self instanceof Activity && Boolean.TRUE.equals(a0)) {
                            Activity act = (Activity) self;
                            if (act != activityRef.get() && isMainLauncherActivity(act)) {
                                onLauncherResumed(act);
                            } else if (act == activityRef.get()) {
                                // Immediately sync mask when MoodCube Deformer or OriginHooks closes back to Launcher
                                cachedMask = WindowStyleConfig.readEffectiveMask(module, act);
                                refreshEffectViewOnMain();
                            }
                        }
                        return res;
                    }
                });

            module.hook(onStop)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object res = chain.proceed();
                        Object self = chain.getThisObject();
                        if (self instanceof Activity && self == activityRef.get()) {
                            isLauncherVisible = false;
                            refreshEffectViewOnMain();
                        }
                        return res;
                    }
                });

            module.hook(onDestroy)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object self = chain.getThisObject();
                        if (self instanceof Activity && self == activityRef.get()) {
                            detachFromActivity();
                        }
                        return chain.proceed();
                    }
                });

            // Non-blocking touch tap/swipe observer for Interactive Touch FX + Snow Brushing
            module.hook(dispatchTouch)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(new XposedInterface.Hooker() {
                    @Override
                    public Object intercept(XposedInterface.Chain chain) throws Throwable {
                        if (cleanedUp) return chain.proceed();
                        Object self = chain.getThisObject();
                        if (self instanceof Activity) {
                            Activity act = (Activity) self;
                            if (activityRef.get() == null && isMainLauncherActivity(act)) {
                                onLauncherResumed(act);
                            }
                            if (act == activityRef.get()) {
                                WindowStyleEffectView view = effectViewRef.get();
                                Object arg0 = chain.getArg(0);
                                if (view != null && arg0 instanceof MotionEvent) {
                                    MotionEvent ev = (MotionEvent) arg0;
                                    view.onLauncherTouchEvent(ev);
                                    view.onSnowTouchEvent(ev);
                                }
                            }
                        }
                        return chain.proceed();
                    }
                });

            module.log(4, TAG, "Installed Launcher 13-Effect + LiveSync + Touch hooks");
        } catch (Throwable t) {
            module.log(6, TAG, "Failed to install Launcher hooks", t);
        }
    }

    private boolean isMainLauncherActivity(Activity act) {
        String name = act.getClass().getName();
        if ("com.bbk.launcher2.Launcher".equals(name)) return true;
        if (name.endsWith(".Launcher") || name.endsWith(".LauncherActivity")) return true;
        String lower = name.toLowerCase();
        return lower.contains("launcher")
            && !lower.contains("setting")
            && !lower.contains("search")
            && !lower.contains("picker")
            && !lower.contains("edit")
            && !lower.contains("preview")
            && !lower.contains("dialog");
    }

    private void onLauncherResumed(final Activity act) {
        isLauncherVisible = true;
        isScreenOn = true;
        Activity prev = activityRef.get();
        if (prev != act) {
            detachFromActivity();
            activityRef = new WeakReference<>(act);
        }
        ensureViewAttached(act);
        ensureObserversRegistered(act.getApplicationContext());
        // ALWAYS read fresh mask from RemotePreferences / Settings.Secure on resume
        cachedMask = WindowStyleConfig.readEffectiveMask(module, act);
        refreshEffectViewOnMain();
    }

    private void ensureViewAttached(Activity act) {
        try {
            WindowStyleEffectView existing = effectViewRef.get();
            Window w = act.getWindow();
            if (w == null) return;
            View decor = w.getDecorView();
            if (!(decor instanceof ViewGroup)) return;
            ViewGroup decorGroup = (ViewGroup) decor;

            if (existing != null && existing.getParent() == decorGroup) {
                return;
            }
            if (existing != null && existing.getParent() instanceof ViewGroup) {
                ((ViewGroup) existing.getParent()).removeView(existing);
            }

            WindowStyleEffectView view = new WindowStyleEffectView(act);
            view.setHideWhenInactive(true);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            );
            decorGroup.addView(view, 0, lp);
            effectViewRef = new WeakReference<>(view);
            module.log(4, TAG, "Attached WindowStyleEffectView on " + act.getClass().getName());
        } catch (Throwable t) {
            module.log(5, TAG, "Failed attaching WindowStyleEffectView", t);
        }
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
                        refreshEffectViewOnMain();
                    } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                        isScreenOn = false;
                        refreshEffectViewOnMain();
                    } else if (Intent.ACTION_SCREEN_ON.equals(action) || Intent.ACTION_USER_PRESENT.equals(action)) {
                        isScreenOn = true;
                        cachedMask = WindowStyleConfig.readEffectiveMask(module, appCtx);
                        refreshEffectViewOnMain();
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
            module.log(5, TAG, "Failed registering receiver", t);
        }

        try {
            secureObserver = new ContentObserver(mainHandler) {
                @Override
                public void onChange(boolean selfChange) {
                    if (cleanedUp) return;
                    int m = WindowStyleConfig.readEffectiveMask(module, appCtx);
                    cachedMask = m;
                    WindowStyleConfig.saveLocalMask(appCtx, m, WindowStyleConfig.readSecureMaskTs(appCtx));
                    refreshEffectViewOnMain();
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
        if (WindowStyleConfig.KEY_WS_SNOW_MELT_TS.equals(key)) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (cleanedUp) return;
                    WindowStyleEffectView v = effectViewRef.get();
                    if (v != null) v.clearAccumulatedSnow();
                }
            });
        }
        refreshEffectViewOnMain();
    }

    private void updateDockBounds(Activity act, WindowStyleEffectView effectView) {
        if (act == null || effectView == null) return;
        try {
            Window w = act.getWindow();
            if (w == null) return;
            View decor = w.getDecorView();
            if (decor == null) return;

            View dock = null;
            int idBlur = act.getResources().getIdentifier("hotset_explore_bg", "id", act.getPackageName());
            if (idBlur != 0) dock = decor.findViewById(idBlur);
            if (dock == null || dock.getVisibility() != View.VISIBLE || dock.getWidth() <= 0) {
                int idHotseat = act.getResources().getIdentifier("hotseat", "id", act.getPackageName());
                if (idHotseat != 0) dock = decor.findViewById(idHotseat);
            }
            if (dock != null && dock.getVisibility() == View.VISIBLE && dock.getWidth() > 0 && dock.getHeight() > 0) {
                // Sum static layout left/top up to decorView so transient unlock spring
                // translationY animations NEVER shift the Dock snow shelf upward!
                float left = 0f;
                float top = 0f;
                View cur = dock;
                while (cur != null && cur != decor) {
                    left += cur.getLeft();
                    top += cur.getTop();
                    if (cur.getParent() instanceof View) {
                        cur = (View) cur.getParent();
                    } else {
                        break;
                    }
                }
                float right = left + dock.getWidth();
                float bottom = top + dock.getHeight();
                if (top > 100f && right > left + 100f) {
                    effectView.setDockBounds(left, top, right, bottom);
                    return;
                }
            }
            // Fallback proportional Dock bounds if layout isn't measured yet
            int dw = decor.getWidth();
            int dh = decor.getHeight();
            if (dw > 0 && dh > 0) {
                effectView.setDockBounds(dw * 0.045f, dh * 0.878f, dw * 0.955f, dh * 0.980f);
            }
        } catch (Throwable ignored) {}
    }

    private void refreshEffectViewOnMain() {
        if (cleanedUp) return;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (cleanedUp) return;
                refreshEffectViewNow();
            }
        });
    }

    private void refreshEffectViewNow() {
        if (cleanedUp) return;
        final WindowStyleEffectView view = effectViewRef.get();
        if (view == null) return;
        boolean featureEnabled = WindowStyleConfig.isFeatureEnabled(module)
            && WindowStyleConfig.isLauncherEnabled(module);
        // Always read live mask from RemotePreferences / Settings.Secure so toggling takes effect IMMEDIATELY
        int liveMask = WindowStyleConfig.readEffectiveMask(module, view.getContext());
        cachedMask = liveMask;
        int effectiveMask = featureEnabled ? (liveMask & WindowStyleConfig.ALL_MASK) : 0;

        view.setSnowOptions(
            WindowStyleConfig.isSnowAccumulateEnabled(module),
            WindowStyleConfig.isSnowBrushEnabled(module),
            WindowStyleConfig.isSnowFrostEnabled(module),
            WindowStyleConfig.getSnowMaxDepthDp(module)
        );
        updateDockBounds(activityRef.get(), view);

        if ((effectiveMask & WindowStyleConfig.BIT_SEASONS) != 0) {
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

        view.setEffectMask(effectiveMask);
        boolean active = isLauncherVisible && isScreenOn && effectiveMask != 0;
        view.setActive(active);

        mainHandler.removeCallbacks(liveMaskSyncRunnable);
        if (isLauncherVisible && isScreenOn) {
            mainHandler.postDelayed(liveMaskSyncRunnable, SYNC_POLL_MS);
        }
    }

    private void detachFromActivity() {
        mainHandler.removeCallbacks(liveMaskSyncRunnable);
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
        activityRef = new WeakReference<>(null);
    }

    public void cleanupForHotReload() {
        cleanedUp = true;
        isLauncherVisible = false;
        isScreenOn = false;
        mainHandler.removeCallbacksAndMessages(null);
        detachFromActivity();
    }
}
