package com.originhooks.app.xposed.handlers.clocktemplates;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.view.View;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

final class OriginGlassHelper {
    private static final int GROUP_ID_CLOCK = 206;
    private static Method mChooseBlurIter;
    private static Method mClearLiquidGlass;
    private static Method mClearMaterial;
    private static Method mGetLiquidGlassRimLightState;
    private static Method mGetMaterialContentType;
    private static Method mSetDamageHwLayer;
    private static Method mSetForceUpdateBg;
    private static Method mSetGroupId;
    private static Method mSetLiquidGlassEffect;
    private static Method mSetLiquidGlassRimLight;
    private static Method mSetMaterial;
    private static Method mSetMaterialCustomized10;
    private static Method mSetMaterialForce;
    private static Method mSetVibrancyBackground;
    private static Method mSetVibrancyNearest;
    private static Method mSetVibrancyScaleFix;
    private static final WeakHashMap<View, String> sAppliedSig = new WeakHashMap<>();
    private static boolean sMethodsInit = false;
    private static volatile boolean sUseSGlass = false;
    private static volatile boolean sSGlassResolved = false;
    private static volatile boolean sFirstApplyLogged = false;

    private OriginGlassHelper() {
    }

    static void initPluginSupport(ClassLoader classLoader) {
        if (sSGlassResolved || classLoader == null) {
            return;
        }
        try {
            Object res = null;
            Class<?> companionCls = ClockXposedCompat.findClassIfExists(
                "com.vivo.systemuiplugin.keyguard.time.material.entity.ClockMaterial$Companion",
                classLoader
            );
            if (companionCls != null) {
                res = ClockXposedCompat.callStaticMethod(companionCls, "shouldUseSGlassEffect");
            }
            if (!(res instanceof Boolean)) {
                Class<?> clockMatCls = ClockXposedCompat.findClassIfExists(
                    "com.vivo.systemuiplugin.keyguard.time.material.entity.ClockMaterial",
                    classLoader
                );
                if (clockMatCls != null) {
                    java.lang.reflect.Field compField = ClockXposedCompat.findFieldInHierarchy(clockMatCls, "Companion");
                    Object companionObj = compField != null ? compField.get(null) : null;
                    if (companionObj != null) {
                        res = ClockXposedCompat.callMethod(companionObj, "shouldUseSGlassEffect");
                    }
                }
            }
            if (res instanceof Boolean) {
                sUseSGlass = ((Boolean) res).booleanValue();
                ClockXposedCompat.log("shouldUseSGlassEffect=" + sUseSGlass);
            } else {
                sUseSGlass = false;
                ClockXposedCompat.log("shouldUseSGlassEffect absent -> false (standard OriginOS 6/7 glass)");
            }
            sSGlassResolved = true;
        } catch (Throwable th) {
            ClockXposedCompat.log("shouldUseSGlassEffect check fallback=false: " + String.valueOf(th));
            sUseSGlass = false;
            sSGlassResolved = true;
        }
    }

    private static synchronized void ensureMethods() {
        if (sMethodsInit) {
            return;
        }
        boolean z = true;
        sMethodsInit = true;
        mSetMaterialForce = find(View.class, "setMaterialForce", Integer.TYPE, Integer.TYPE);
        mSetMaterial = find(View.class, "setMaterial", Integer.TYPE, Integer.TYPE);
        mChooseBlurIter = find(View.class, "chooseMaterialBlurIteration", Integer.TYPE);
        mSetForceUpdateBg = find(View.class, "setMaterialForceUpdateBg", Boolean.TYPE);
        mSetGroupId = find(View.class, "setMaterialGroupID", Integer.TYPE);
        mSetMaterialCustomized10 = find(View.class, "setMaterialCustomized", Float.TYPE, Float.TYPE, Integer.TYPE, Float.TYPE, Integer.TYPE, Integer.TYPE, Float.TYPE, Integer.TYPE, Float.TYPE, Integer.TYPE);
        mSetLiquidGlassEffect = find(View.class, "setLiquidGlassEffect", Float.TYPE);
        mSetLiquidGlassRimLight = find(View.class, "setLiquidGlassRimLight", Integer.class, Float.class);
        mGetLiquidGlassRimLightState = find(View.class, "getLiquidGlassRimLightState", new Class[0]);
        mGetMaterialContentType = find(View.class, "getMaterialContentType", Integer.TYPE);
        mSetVibrancyScaleFix = find(View.class, "setVibrancyScaleFix", Float.TYPE);
        mSetVibrancyNearest = find(View.class, "setVibrancyEffectUseNearest", Boolean.TYPE);
        mSetVibrancyBackground = find(View.class, "setVibrancyBackground", Bitmap.class, Rect.class);
        mSetDamageHwLayer = find(View.class, "setMaterialDamageHardwareLayer", Boolean.TYPE);
        mClearLiquidGlass = find(View.class, "clearLiquidGlassEffect", new Class[0]);
        mClearMaterial = find(View.class, "clearMaterial", new Class[0]);
        boolean z2 = mSetMaterialForce != null;
        boolean z3 = mSetMaterialCustomized10 != null;
        boolean z4 = mSetLiquidGlassEffect != null;
        if (mSetLiquidGlassRimLight == null) {
            z = false;
        }
        ClockXposedCompat.log("OriginOS glass API ready: force=" + z2 + " custom10=" + z3 + " liquid=" + z4 + " rim=" + z);
    }

    private static Method find(Class<?> cls, String str, Class<?>... clsArr) {
        try {
            Method declaredMethod = cls.getDeclaredMethod(str, clsArr);
            declaredMethod.setAccessible(true);
            return declaredMethod;
        } catch (Throwable unused) {
            return null;
        }
    }

    static boolean isSupported() {
        ensureMethods();
        return ((mSetMaterialForce == null && mSetMaterial == null) || mSetLiquidGlassEffect == null) ? false : true;
    }

    static void applyGlass(View view, int i, float f, int i2, float f2, int i3, float f3, boolean z, boolean z2, float f4, float f5) {
        String str;
        Method method;
        float f6;
        Method method2;
        if (view == null) {
            return;
        }
        ensureMethods();
        float fClampF = TemplateConfig.clampF(f * f4, 0.008f, 0.45f);
        float fClampF2 = TemplateConfig.clampF(f2 * f5, 0.05f, 0.62f);
        int i4 = (i2 & 16777215) | (-16777216);
        float f7 = f3 > 0.05f ? f3 : 1.0f;
        if (z2) {
            str = "AOD";
        } else {
            str = i + "|" + Math.round(fClampF * 1000.0f) + "|" + Math.round(1000.0f * fClampF2) + "|" + i4 + "|" + i3 + "|" + Math.round(100.0f * f7) + "|" + (z ? 1 : 0);
        }
        WeakHashMap<View, String> weakHashMap = sAppliedSig;
        synchronized (weakHashMap) {
            if (str.equals(weakHashMap.get(view))) {
                return;
            }
            if (z2) {
                invoke(mSetLiquidGlassEffect, view, Float.valueOf(0.0f));
                updateRimLight(view, 0);
                invoke(mClearLiquidGlass, view, new Object[0]);
                invoke(mClearMaterial, view, new Object[0]);
                if (view instanceof TextView) {
                    TextView textView = (TextView) view;
                    textView.setShadowLayer(0.0f, 0.0f, 0.0f, 0);
                    textView.setTextColor(-1);
                }
                view.invalidate();
                synchronized (weakHashMap) {
                    weakHashMap.put(view, str);
                }
                return;
            }
            try {
                int materialContentType = getMaterialContentType(view);
                if (!sUseSGlass || (method2 = mSetMaterialForce) == null) {
                    if (materialContentType != i && (method = mSetMaterial) != null) {
                        invoke(method, view, 0, Integer.valueOf(i));
                    } else {
                        Method method3 = mSetMaterial;
                        if (method3 != null) {
                            invoke(method3, view, 0, Integer.valueOf(i));
                        } else {
                            Method method4 = mSetMaterialForce;
                            if (method4 != null) {
                                invoke(method4, view, 0, Integer.valueOf(i));
                            }
                        }
                    }
                } else if (materialContentType != i) {
                    invoke(method2, view, 0, Integer.valueOf(i));
                }
                invoke(mChooseBlurIter, view, 4);
                if (sUseSGlass) {
                    invoke(mSetForceUpdateBg, view, Boolean.FALSE);
                    invoke(mSetGroupId, view, Integer.valueOf(GROUP_ID_CLOCK));
                }
                if (z) {
                    invoke(mSetVibrancyNearest, view, Boolean.TRUE);
                    invoke(mSetDamageHwLayer, view, Boolean.TRUE);
                }
                Method method5 = mSetMaterialCustomized10;
                if (method5 != null) {
                    f6 = 1.0f;
                    invoke(method5, view, Float.valueOf(fClampF), Float.valueOf(10.0f), Integer.valueOf(i4), Float.valueOf(fClampF2), Integer.valueOf(i3), -16777216, Float.valueOf(0.0f), 0, Float.valueOf(1.0f), 0);
                } else {
                    f6 = 1.0f;
                }
                float f8 = sUseSGlass ? -1.0f : f6;
                invoke(mSetLiquidGlassEffect, view, Float.valueOf(f8));
                invoke(mSetVibrancyScaleFix, view, Float.valueOf(f7));
                int i5 = (!z || sUseSGlass) ? 3 : 1;
                updateRimLight(view, i5);
                if (view instanceof TextView) {
                    ((TextView) view).setTextColor(i4);
                }
                synchronized (weakHashMap) {
                    weakHashMap.put(view, str);
                }
                if (sFirstApplyLogged) {
                    return;
                }
                sFirstApplyLogged = true;
                ClockXposedCompat.log("Glass applied: ct=" + i + " blur=" + fClampF + " op=" + fClampF2 + " fusion=" + i3 + " int=" + f8 + " rim=" + i5 + " sGlass=" + sUseSGlass + " isKg=" + z + " color=0x" + Integer.toHexString(i4));
            } catch (Throwable th) {
                ClockXposedCompat.log("applyGlass error: " + String.valueOf(th));
            }
        }
    }

    static void updateRimLight(View view, int i) {
        if (view == null) {
            return;
        }
        ensureMethods();
        if (mSetLiquidGlassRimLight == null) {
            return;
        }
        try {
            Method method = mGetLiquidGlassRimLightState;
            if (method != null) {
                Object objInvoke = method.invoke(view);
                if ((objInvoke instanceof Integer) && ((Integer) objInvoke).intValue() == i) {
                    return;
                }
            }
            mSetLiquidGlassRimLight.invoke(view, Integer.valueOf(i), null);
        } catch (Throwable unused) {
        }
    }

    static void setVibrancyBackground(View view, Bitmap bitmap, Rect rect) {
        if (view == null || rect == null) {
            return;
        }
        ensureMethods();
        if (mSetVibrancyBackground == null) {
            return;
        }
        invoke(mSetVibrancyBackground, view, bitmap, rect);
        view.invalidate();
    }

    static void clearGlass(View view) {
        if (view == null) {
            return;
        }
        ensureMethods();
        WeakHashMap<View, String> weakHashMap = sAppliedSig;
        synchronized (weakHashMap) {
            weakHashMap.remove(view);
        }
        invoke(mClearLiquidGlass, view, new Object[0]);
        invoke(mClearMaterial, view, new Object[0]);
    }

    private static int getMaterialContentType(View view) {
        Method method = mGetMaterialContentType;
        if (method == null) {
            return -1;
        }
        try {
            Object objInvoke = method.invoke(view, 0);
            if (objInvoke instanceof Integer) {
                return ((Integer) objInvoke).intValue();
            }
        } catch (Throwable unused) {
        }
        return -1;
    }

    private static void invoke(Method method, View view, Object... objArr) {
        if (method == null || view == null) {
            return;
        }
        try {
            method.invoke(view, objArr);
        } catch (Throwable unused) {
        }
    }
    static void cleanupForHotReload() {
        synchronized (sAppliedSig) {
            sAppliedSig.clear();
        }
        sUseSGlass = false;
        sSGlassResolved = false;
        sFirstApplyLogged = false;
    }
}
