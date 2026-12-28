package com.originhooks.app.xposed.handlers;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;
import com.originhooks.app.OriginHooksApplication;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.service.XposedService;
import java.util.Locale;

public final class WindowStyleConfig {
    public static final String TAG = "OriginHooks.WindowStyle";
    public static final String FEATURE_ID = "window_style_effects";
    public static final String PREF_ENABLED_KEY = "feature_window_style_effects";
    public static final String FEATURE_SETTINGS_CASK = "settings_cask_scroll";
    public static final String PREF_SETTINGS_CASK_KEY = "feature_settings_cask_scroll";
    public static final String REMOTE_PREFS_NAME = "originhooks_prefs";
    public static final String LOCAL_MIRROR_PREFS_NAME = "originhooks_local_mirror";

    // Window Style detailed preference keys (synced via RemotePreferences + local mirror)
    public static final String KEY_WS_LAUNCHER_ENABLED = "ws_launcher_enabled";
    public static final String KEY_WS_LOCKSCREEN_ENABLED = "ws_lockscreen_enabled";
    public static final String KEY_WS_SHADE_ENABLED = "ws_shade_enabled";
    public static final String KEY_WS_LOCKSCREEN_TOUCH = "ws_lockscreen_touch";
    public static final String KEY_WS_LOCKSCREEN_HIDE_BOUNCER = "ws_lockscreen_hide_bouncer";
    public static final String KEY_WS_LOCKSCREEN_ALPHA = "ws_lockscreen_alpha";
    public static final String KEY_WS_CLEAR_TS = "ws_clear_ts";
    public static final String KEY_WS_SNOW_ACCUMULATE = "ws_snow_accumulate";
    public static final String KEY_WS_SNOW_BRUSH = "ws_snow_brush";
    public static final String KEY_WS_SNOW_FROST = "ws_snow_frost";
    public static final String KEY_WS_SNOW_DEPTH = "ws_snow_depth";
    public static final String KEY_WS_SNOW_MELT_TS = "ws_snow_melt_ts";

    public static final String LOCAL_PREFS_NAME = "originhooks_ws_local";
    public static final String LOCAL_KEY_MASK = "effect_mask";
    public static final String SECURE_SETTING_KEY = "originhooks_ws_effect";

    public static final String ACTION_EFFECT_CHANGED = "io.github.doctor1911.originhooks.ACTION_WINDOW_STYLE_EFFECT";
    public static final String EXTRA_MASK = "mask";

    public static final String PKG_MOODCUBE = "com.vivo.moodcube";
    public static final String PKG_BBK_LAUNCHER = "com.bbk.launcher2";
    public static final String PKG_AOSP_LAUNCHER = "com.android.launcher3";
    public static final String PKG_SYSTEMUI = "com.android.systemui";
    public static final String PKG_SETTINGS = "com.android.settings";

    // 13 stackable effect indices (0..12)
    public static final int IDX_SNOW      = 0;
    public static final int IDX_FIREWORKS = 1;
    public static final int IDX_SEASONS   = 2;
    public static final int IDX_SAKURA    = 3;
    public static final int IDX_FIREFLIES = 4;
    public static final int IDX_RAIN      = 5;
    public static final int IDX_AUTUMN    = 6;
    public static final int IDX_METEOR    = 7;
    public static final int IDX_AURORA    = 8;
    public static final int IDX_BUBBLES   = 9;
    public static final int IDX_MATRIX    = 10;
    public static final int IDX_TET       = 11;
    public static final int IDX_TOUCH     = 12;

    public static final int EFFECT_COUNT = 13;

    public static final int BIT_SNOW      = 1 << IDX_SNOW;
    public static final int BIT_FIREWORKS = 1 << IDX_FIREWORKS;
    public static final int BIT_SEASONS   = 1 << IDX_SEASONS;
    public static final int BIT_SAKURA    = 1 << IDX_SAKURA;
    public static final int BIT_FIREFLIES = 1 << IDX_FIREFLIES;
    public static final int BIT_RAIN      = 1 << IDX_RAIN;
    public static final int BIT_AUTUMN    = 1 << IDX_AUTUMN;
    public static final int BIT_METEOR    = 1 << IDX_METEOR;
    public static final int BIT_AURORA    = 1 << IDX_AURORA;
    public static final int BIT_BUBBLES   = 1 << IDX_BUBBLES;
    public static final int BIT_MATRIX    = 1 << IDX_MATRIX;
    public static final int BIT_TET       = 1 << IDX_TET;
    public static final int BIT_TOUCH     = 1 << IDX_TOUCH;

    public static final int ALL_MASK = (1 << EFFECT_COUNT) - 1;

    // Custom t4.f style IDs: 100..112 (non-overlapping with Vivo's 0, 2, 4, 6)
    public static final int STYLE_ID_BASE = 100;

    private static final String[] LABELS_VI = {
        "Tuyết rơi", "Pháo hoa", "4 Mùa", "Anh đào",
        "Đom đóm", "Mưa rơi", "Lá thu", "Sao băng",
        "Cực quang", "Bong bóng", "Ma trận", "Hoa Tết", "Chạm tay"
    };
    private static final String[] LABELS_ZH = {
        "下雪", "烟花", "四季", "樱花",
        "萤火虫", "细雨", "秋叶", "流星",
        "极光", "泡泡", "矩阵", "新春花", "触控星光"
    };
    private static final String[] LABELS_RU = {
        "Снег", "Салют", "4 Сезона", "Сакура",
        "Светлячки", "Дождь", "Осень", "Метеоры",
        "Сияние", "Пузыри", "Матрица", "Цветы", "Касание"
    };
    private static final String[] LABELS_EN = {
        "Snowfall", "Fireworks", "4 Seasons", "Sakura",
        "Fireflies", "Rain", "Autumn", "Meteors",
        "Aurora", "Bubbles", "Matrix", "Tet Flowers", "Touch FX"
    };

    private WindowStyleConfig() {}

    public static boolean isCustomStyleId(int styleId) {
        return styleId >= STYLE_ID_BASE && styleId < STYLE_ID_BASE + EFFECT_COUNT;
    }

    public static int styleIdToIndex(int styleId) {
        return styleId - STYLE_ID_BASE;
    }

    public static int indexToStyleId(int idx) {
        return STYLE_ID_BASE + idx;
    }

    public static boolean isWindowStylePrefKey(String key) {
        if (key == null) return true;
        return PREF_ENABLED_KEY.equals(key) || key.startsWith("ws_");
    }

    public static boolean isFeatureEnabled(XposedInterface module) {
        return readRemoteBool(module, PREF_ENABLED_KEY, false);
    }

    public static boolean isLauncherEnabled(XposedInterface module) {
        return readRemoteBool(module, KEY_WS_LAUNCHER_ENABLED, true);
    }

    public static boolean isLockscreenEnabled(XposedInterface module) {
        return readRemoteBool(module, KEY_WS_LOCKSCREEN_ENABLED, true);
    }

    public static boolean isShadeEnabled(XposedInterface module) {
        return readRemoteBool(module, KEY_WS_SHADE_ENABLED, true);
    }

    public static boolean isLockscreenTouchEnabled(XposedInterface module) {
        return readRemoteBool(module, KEY_WS_LOCKSCREEN_TOUCH, true);
    }

    public static boolean isLockscreenHideBouncer(XposedInterface module) {
        return readRemoteBool(module, KEY_WS_LOCKSCREEN_HIDE_BOUNCER, true);
    }

    public static int getLockscreenAlpha(XposedInterface module) {
        int val = readRemoteInt(module, KEY_WS_LOCKSCREEN_ALPHA, 100);
        return Math.max(40, Math.min(100, val));
    }

    public static boolean isSnowAccumulateEnabled(XposedInterface module) {
        return readRemoteBool(module, KEY_WS_SNOW_ACCUMULATE, true);
    }

    public static boolean isSnowBrushEnabled(XposedInterface module) {
        return readRemoteBool(module, KEY_WS_SNOW_BRUSH, true);
    }

    public static boolean isSnowFrostEnabled(XposedInterface module) {
        return readRemoteBool(module, KEY_WS_SNOW_FROST, true);
    }

    public static int getSnowMaxDepthDp(XposedInterface module) {
        int val = readRemoteInt(module, KEY_WS_SNOW_DEPTH, 22);
        return Math.max(10, Math.min(34, val));
    }

    public static boolean isSettingsCaskEnabled(XposedInterface module) {
        return readRemoteBool(module, PREF_SETTINGS_CASK_KEY, false);
    }

    private static boolean readRemoteBool(XposedInterface module, String key, boolean defVal) {
        if (module == null) return defVal;
        try {
            SharedPreferences prefs = module.getRemotePreferences(REMOTE_PREFS_NAME);
            if (prefs != null) {
                return prefs.getBoolean(key, defVal);
            }
        } catch (Throwable t) {
            try {
                module.log(5, TAG, "Failed reading remote prefs (" + key + "): " + t.getMessage());
            } catch (Throwable ignored) {}
        }
        return defVal;
    }

    private static int readRemoteInt(XposedInterface module, String key, int defVal) {
        if (module == null) return defVal;
        try {
            SharedPreferences prefs = module.getRemotePreferences(REMOTE_PREFS_NAME);
            if (prefs != null) {
                return prefs.getInt(key, defVal);
            }
        } catch (Throwable ignored) {}
        return defVal;
    }

    // ---- App-side read/write helpers for WindowStyleDialog ----

    public static boolean readAppBool(Context context, String key, boolean defVal) {
        SharedPreferences remote = getAppRemotePrefs();
        if (remote != null && remote.contains(key)) return remote.getBoolean(key, defVal);
        if (context != null) {
            SharedPreferences local = context.getSharedPreferences(LOCAL_MIRROR_PREFS_NAME, Context.MODE_PRIVATE);
            if (local.contains(key)) return local.getBoolean(key, defVal);
        }
        return defVal;
    }

    public static int readAppInt(Context context, String key, int defVal) {
        SharedPreferences remote = getAppRemotePrefs();
        if (remote != null && remote.contains(key)) return remote.getInt(key, defVal);
        if (context != null) {
            SharedPreferences local = context.getSharedPreferences(LOCAL_MIRROR_PREFS_NAME, Context.MODE_PRIVATE);
            if (local.contains(key)) return local.getInt(key, defVal);
        }
        return defVal;
    }

    public static void writeAppBool(Context context, String key, boolean val) {
        if (context != null) {
            try {
                context.getSharedPreferences(LOCAL_MIRROR_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putBoolean(key, val).apply();
            } catch (Throwable ignored) {}
        }
        try {
            SharedPreferences remote = getAppRemotePrefs();
            if (remote != null) {
                remote.edit().putBoolean(key, val).apply();
            }
        } catch (Throwable ignored) {}
    }

    public static void writeAppInt(Context context, String key, int val) {
        if (context != null) {
            try {
                context.getSharedPreferences(LOCAL_MIRROR_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putInt(key, val).apply();
            } catch (Throwable ignored) {}
        }
        try {
            SharedPreferences remote = getAppRemotePrefs();
            if (remote != null) {
                remote.edit().putInt(key, val).apply();
            }
        } catch (Throwable ignored) {}
    }

    private static SharedPreferences getAppRemotePrefs() {
        try {
            XposedService svc = OriginHooksApplication.Companion.getCurrentService();
            if (svc != null) {
                return svc.getRemotePreferences(REMOTE_PREFS_NAME);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    // ---- Active effect bitmask sync (MoodCube <-> Launcher <-> SystemUI Lockscreen) ----

    public static int readSecureMask(Context context) {
        if (context == null) return -1;
        try {
            ContentResolver cr = context.getContentResolver();
            if (cr != null) {
                int val = Settings.Secure.getInt(cr, SECURE_SETTING_KEY, -1);
                if (val >= 0) {
                    return val & ALL_MASK;
                }
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    public static int readEffectMask(Context context) {
        if (context == null) return 0;
        int secure = readSecureMask(context);
        if (secure >= 0) return secure;
        try {
            SharedPreferences sp = context.getSharedPreferences(LOCAL_PREFS_NAME, Context.MODE_PRIVATE);
            return sp.getInt(LOCAL_KEY_MASK, 0) & ALL_MASK;
        } catch (Throwable ignored) {}
        return 0;
    }

    public static void writeSecureMask(Context context, int mask) {
        if (context == null) return;
        try {
            ContentResolver cr = context.getContentResolver();
            if (cr != null) {
                Settings.Secure.putInt(cr, SECURE_SETTING_KEY, mask & ALL_MASK);
            }
        } catch (Throwable ignored) {}
    }

    public static void saveLocalMask(Context context, int mask) {
        if (context == null) return;
        int clean = mask & ALL_MASK;
        try {
            context.getSharedPreferences(LOCAL_PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putInt(LOCAL_KEY_MASK, clean).apply();
        } catch (Throwable ignored) {}
    }

    public static void writeEffectMask(Context context, int mask) {
        if (context == null) return;
        int clean = mask & ALL_MASK;
        saveLocalMask(context, clean);
        writeSecureMask(context, clean);
        sendBroadcastToPackage(context, PKG_BBK_LAUNCHER, clean);
        sendBroadcastToPackage(context, PKG_AOSP_LAUNCHER, clean);
        sendBroadcastToPackage(context, PKG_SYSTEMUI, clean);
    }

    private static void sendBroadcastToPackage(Context context, String pkg, int mask) {
        try {
            Intent intent = new Intent(ACTION_EFFECT_CHANGED);
            intent.setPackage(pkg);
            intent.putExtra(EXTRA_MASK, mask);
            intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            context.sendBroadcast(intent);
        } catch (Throwable ignored) {}
    }

    public static String getEffectLabel(Context context, int idx) {
        if (idx < 0 || idx >= EFFECT_COUNT) return "";
        String lang = getLang(context);
        if ("vi".equals(lang)) return LABELS_VI[idx];
        if ("zh".equals(lang)) return LABELS_ZH[idx];
        if ("ru".equals(lang)) return LABELS_RU[idx];
        return LABELS_EN[idx];
    }

    private static String getLang(Context context) {
        try {
            Locale locale = null;
            if (context != null && context.getResources() != null
                    && context.getResources().getConfiguration() != null) {
                locale = context.getResources().getConfiguration().getLocales().get(0);
            }
            if (locale == null) {
                locale = Locale.getDefault();
            }
            return locale != null ? locale.getLanguage() : "en";
        } catch (Throwable ignored) {
            return "en";
        }
    }
}
