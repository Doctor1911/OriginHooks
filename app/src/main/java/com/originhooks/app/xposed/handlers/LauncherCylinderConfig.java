package com.originhooks.app.xposed.handlers;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import com.originhooks.app.OriginHooksApplication;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.service.XposedService;

public final class LauncherCylinderConfig {
    public static final String TAG = "OriginHooks.Cylinder";
    public static final String FEATURE_ID = "launcher_cylinder_fx";
    public static final String PREF_ENABLED_KEY = "feature_launcher_cylinder_fx";
    public static final String ACTION_CONFIG_CHANGED = "io.github.doctor1911.originhooks.ACTION_CYLINDER_CONFIG";
    public static final String REMOTE_PREFS_NAME = "originhooks_prefs";
    public static final String LOCAL_MIRROR_PREFS_NAME = "originhooks_local_mirror";
    public static final String PKG_BBK_LAUNCHER = "com.bbk.launcher2";
    public static final String PKG_AOSP_LAUNCHER = "com.android.launcher3";

    public static final String KEY_STYLE = "cyl_style";
    public static final String KEY_INTENSITY = "cyl_intensity";
    public static final String KEY_FADE = "cyl_fade";
    public static final String KEY_SPIN_ICONS = "cyl_spin_icons";

    // 13 distinct effects (indices 0..12) + 1 random mode (index 13)
    public static final String STYLE_ALT_COLUMNS = "alt_columns";
    public static final String STYLE_PINCH_SPIN = "pinch_spin";
    public static final String STYLE_VORTEX = "vortex";
    public static final String STYLE_CASCADE = "cascade";
    public static final String STYLE_SUPERNOVA = "supernova";
    public static final String STYLE_GRAVITY_SHATTER = "gravity_shatter";
    public static final String STYLE_TORNADO = "tornado";
    public static final String STYLE_CONFETTI_BURST = "confetti_burst";
    public static final String STYLE_MATRIX_GLITCH = "matrix_glitch";
    public static final String STYLE_ORIGAMI_TURBINE = "origami_fold";
    public static final String STYLE_WHEEL = "wheel";
    public static final String STYLE_SUCK = "suck";
    public static final String STYLE_ICON_FLIP = "icon_flip";
    public static final String STYLE_RANDOM = "random";

    public static final int CONCRETE_COUNT = 13; // indices 0..12

    public static final String[] ALL_STYLE_IDS = {
        STYLE_ALT_COLUMNS,
        STYLE_PINCH_SPIN,
        STYLE_VORTEX,
        STYLE_CASCADE,
        STYLE_SUPERNOVA,
        STYLE_GRAVITY_SHATTER,
        STYLE_TORNADO,
        STYLE_CONFETTI_BURST,
        STYLE_MATRIX_GLITCH,
        STYLE_ORIGAMI_TURBINE,
        STYLE_WHEEL,
        STYLE_SUCK,
        STYLE_ICON_FLIP,
        STYLE_RANDOM
    };

    public static final String[] STYLE_NAMES_VI = {
        "Cột so le iPhone",
        "Tụ tâm xoay iPhone",
        "Vòng xoáy (Vortex)",
        "Thác đổ (Cascade)",
        "Siêu tân tinh",
        "Vỡ vụn trọng lực",
        "Lốc xoáy 3D",
        "Pháo hoa tung tóe",
        "Xé hàng Glitch",
        "Tua-bin 4 cánh",
        "Bánh xe xoay",
        "Hố đen hút tâm",
        "Lật 3D từng icon",
        "Ngẫu nhiên mỗi vuốt"
    };

    public static final String[] STYLE_NAMES_EN = {
        "iPhone Alternate Columns",
        "iPhone Pinch & Spin",
        "Vortex Spiral",
        "Vertical Cascade",
        "Supernova",
        "Gravity Shatter",
        "3D Tornado",
        "Confetti Burst",
        "Glitch Row Split",
        "4-Blade Turbine",
        "Ferris Wheel",
        "Black Hole Shrink",
        "3D Icon Flip",
        "Random Per Swipe"
    };

    public static final class Snapshot {
        public final String style;
        public final int intensity;
        public final boolean fade;
        public final boolean spinIcons;

        public Snapshot(String style, int intensity, boolean fade, boolean spinIcons) {
            this.style = sanitizeStyle(style);
            this.intensity = clamp(intensity, 40, 150);
            this.fade = fade;
            this.spinIcons = spinIcons;
        }

        public static Snapshot defaults() {
            return new Snapshot(STYLE_ALT_COLUMNS, 100, true, true);
        }
    }

    private LauncherCylinderConfig() {}

    public static boolean isCylinderPrefKey(String key) {
        if (key == null) return true;
        return PREF_ENABLED_KEY.equals(key) || key.startsWith("cyl_");
    }

    public static boolean isEnabled(SharedPreferences prefs) {
        return prefs != null && prefs.getBoolean(PREF_ENABLED_KEY, false);
    }

    public static boolean isFeatureEnabled(XposedInterface module) {
        if (module == null) return false;
        try {
            SharedPreferences prefs = module.getRemotePreferences(REMOTE_PREFS_NAME);
            if (prefs != null) {
                return prefs.getBoolean(PREF_ENABLED_KEY, false);
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static Snapshot readFromXposed(XposedInterface module) {
        if (module == null) return Snapshot.defaults();
        try {
            SharedPreferences prefs = module.getRemotePreferences(REMOTE_PREFS_NAME);
            if (prefs != null) {
                return readFromPrefs(prefs);
            }
        } catch (Throwable ignored) {}
        return Snapshot.defaults();
    }

    public static Snapshot readFromPrefs(SharedPreferences prefs) {
        if (prefs == null) return Snapshot.defaults();
        Snapshot def = Snapshot.defaults();
        return new Snapshot(
            prefs.getString(KEY_STYLE, def.style),
            prefs.getInt(KEY_INTENSITY, def.intensity),
            prefs.getBoolean(KEY_FADE, def.fade),
            prefs.getBoolean(KEY_SPIN_ICONS, def.spinIcons)
        );
    }

    public static Snapshot readFromApp(Context context) {
        SharedPreferences remote = getAppRemotePrefs();
        if (remote != null && remote.contains(KEY_STYLE)) {
            return readFromPrefs(remote);
        }
        if (context != null) {
            SharedPreferences local = context.getSharedPreferences(
                LOCAL_MIRROR_PREFS_NAME, Context.MODE_PRIVATE
            );
            if (local.contains(KEY_STYLE)) {
                return readFromPrefs(local);
            }
        }
        if (remote != null) {
            return readFromPrefs(remote);
        }
        return Snapshot.defaults();
    }

    public static void writeFromApp(Context context, Snapshot s) {
        if (s == null) return;
        if (context != null) {
            try {
                SharedPreferences local = context.getSharedPreferences(
                    LOCAL_MIRROR_PREFS_NAME, Context.MODE_PRIVATE
                );
                writeToPrefs(local, s);
            } catch (Throwable ignored) {}
        }
        try {
            SharedPreferences remote = getAppRemotePrefs();
            if (remote != null) {
                writeToPrefs(remote, s);
            }
        } catch (Throwable ignored) {}
        if (context != null) {
            sendSyncBroadcast(context, PKG_BBK_LAUNCHER, s);
            sendSyncBroadcast(context, PKG_AOSP_LAUNCHER, s);
        }
    }

    private static void sendSyncBroadcast(Context context, String pkg, Snapshot s) {
        try {
            Intent i = new Intent(ACTION_CONFIG_CHANGED);
            i.setPackage(pkg);
            i.putExtra(KEY_STYLE, s.style);
            i.putExtra(KEY_INTENSITY, s.intensity);
            i.putExtra(KEY_FADE, s.fade);
            i.putExtra(KEY_SPIN_ICONS, s.spinIcons);
            i.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            context.sendBroadcast(i);
        } catch (Throwable ignored) {}
    }

    private static void writeToPrefs(SharedPreferences prefs, Snapshot s) {
        prefs.edit()
            .putString(KEY_STYLE, s.style)
            .putInt(KEY_INTENSITY, s.intensity)
            .putBoolean(KEY_FADE, s.fade)
            .putBoolean(KEY_SPIN_ICONS, s.spinIcons)
            .apply();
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

    public static int styleIndex(String style) {
        if (style != null) {
            for (int i = 0; i < ALL_STYLE_IDS.length; i++) {
                if (ALL_STYLE_IDS[i].equals(style)) return i;
            }
        }
        return 0;
    }

    public static String styleLabel(String style, boolean isVi) {
        int idx = styleIndex(style);
        return isVi ? STYLE_NAMES_VI[idx] : STYLE_NAMES_EN[idx];
    }

    public static String sanitizeStyle(String style) {
        if (style != null) {
            for (String s : ALL_STYLE_IDS) {
                if (s.equals(style)) return s;
            }
        }
        return STYLE_ALT_COLUMNS;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
