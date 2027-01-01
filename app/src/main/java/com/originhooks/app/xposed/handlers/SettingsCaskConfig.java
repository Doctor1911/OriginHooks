package com.originhooks.app.xposed.handlers;

import android.content.Context;
import android.content.SharedPreferences;
import com.originhooks.app.OriginHooksApplication;
import io.github.libxposed.service.XposedService;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class SettingsCaskConfig {
    public static final String TAG = "OriginHooks.SettingsCask";
    public static final String FEATURE_ID = "settings_cask_scroll";
    public static final String PREF_ENABLED_KEY = "feature_settings_cask_scroll";
    public static final String PKG_SETTINGS = "com.android.settings";
    public static final String REMOTE_PREFS_NAME = "originhooks_prefs";
    public static final String LOCAL_MIRROR_PREFS_NAME = "originhooks_local_mirror";

    // Pref keys (synced via originhooks_prefs RemotePreferences + local mirror)
    public static final String KEY_STYLE = "cask_scroll_style";
    public static final String KEY_DURATION_MS = "cask_scroll_duration_ms";
    public static final String KEY_INTENSITY = "cask_scroll_intensity";
    public static final String KEY_CURVE = "cask_scroll_curve";
    public static final String KEY_DIRECTION = "cask_scroll_direction";
    public static final String KEY_FADE = "cask_scroll_fade";
    public static final String KEY_ALL_CONTAINERS = "cask_scroll_all_containers";
    public static final String KEY_ALWAYS_ANIMATE = "cask_scroll_always_animate";
    public static final String KEY_STAGGER_MS = "cask_scroll_stagger_ms";

    // 14 Scroll Animation Styles
    public static final String STYLE_STRETCH      = "stretch";
    public static final String STYLE_STRETCH_FLAT = "stretch_flat";
    public static final String STYLE_FLIP_X       = "flip_x";
    public static final String STYLE_HELIX        = "helix";
    public static final String STYLE_SLIDE_RIGHT  = "slide_right";
    public static final String STYLE_SLIDE_LEFT   = "slide_left";
    public static final String STYLE_SLIDE_ALT    = "slide_alt";
    public static final String STYLE_ZOOM_POP     = "zoom_pop";
    public static final String STYLE_BOUNCE_RISE  = "bounce_rise";
    public static final String STYLE_FAN_SWING    = "fan_swing";
    public static final String STYLE_CARD_DECK    = "card_deck";
    public static final String STYLE_CURTAIN      = "curtain";
    public static final String STYLE_FADE_SMOOTH  = "fade_smooth";
    public static final String STYLE_RANDOM       = "random";

    public static final String[] ALL_STYLE_IDS = {
        STYLE_STRETCH,
        STYLE_STRETCH_FLAT,
        STYLE_FLIP_X,
        STYLE_HELIX,
        STYLE_SLIDE_RIGHT,
        STYLE_SLIDE_LEFT,
        STYLE_SLIDE_ALT,
        STYLE_ZOOM_POP,
        STYLE_BOUNCE_RISE,
        STYLE_FAN_SWING,
        STYLE_CARD_DECK,
        STYLE_CURTAIN,
        STYLE_FADE_SMOOTH,
        STYLE_RANDOM
    };

    public static final String[] STYLE_NAMES_VI = {
        "iPhone Cask 3D",
        "Bung ngang phẳng",
        "Lật thẻ 3D dọc",
        "Xoắn ốc 3D (Helix)",
        "Trượt từ phải",
        "Trượt từ trái",
        "Zíc-zắc 2 bên",
        "Phóng to đàn hồi",
        "Nảy lò xo",
        "Quạt nghiêng",
        "Nổi thẻ 3D",
        "Mở rèm dọc",
        "Mờ dần tinh tế",
        "Ngẫu nhiên (Mix)"
    };

    public static final String[] STYLE_NAMES_EN = {
        "iPhone Cask 3D",
        "Flat Stretch",
        "3D Flip X",
        "3D Helix (Flip Y)",
        "Slide Right",
        "Slide Left",
        "Zig-Zag Slide",
        "Zoom Pop",
        "Spring Rise",
        "Fan Swing",
        "3D Card Deck",
        "Vertical Unfold",
        "Gentle Fade",
        "Random Mix"
    };

    // Easing curves
    public static final String CURVE_IOS    = "ios";
    public static final String CURVE_SPRING = "spring";
    public static final String CURVE_SNAPPY = "snappy";
    public static final String CURVE_GENTLE = "gentle";
    public static final String CURVE_BOUNCE = "bounce";

    public static final String[] ALL_CURVE_IDS = {
        CURVE_IOS, CURVE_SPRING, CURVE_SNAPPY, CURVE_GENTLE, CURVE_BOUNCE
    };

    public static final String[] CURVE_NAMES_VI = {
        "iOS Mượt", "Lò xo nhẹ", "Nhanh gọn", "Êm dịu", "Nảy mạnh"
    };

    public static final String[] CURVE_NAMES_EN = {
        "iOS Smooth", "Soft Spring", "Snappy", "Gentle", "Bouncy"
    };

    // Directions
    public static final String DIR_BOTH = "both";
    public static final String DIR_DOWN = "down";
    public static final String DIR_UP   = "up";

    public static final String[] ALL_DIR_IDS = { DIR_BOTH, DIR_DOWN, DIR_UP };
    public static final String[] DIR_NAMES_VI = { "Cả 2 chiều", "Chỉ vuốt xuống", "Chỉ vuốt lên" };
    public static final String[] DIR_NAMES_EN = { "Both Ways", "Scroll Down Only", "Scroll Up Only" };

    // Defaults
    public static final String DEFAULT_STYLE = STYLE_STRETCH;
    public static final int DEFAULT_DURATION_MS = 420;
    public static final int DEFAULT_INTENSITY = 100;
    public static final String DEFAULT_CURVE = CURVE_IOS;
    public static final String DEFAULT_DIRECTION = DIR_BOTH;
    public static final boolean DEFAULT_FADE = true;
    public static final boolean DEFAULT_ALL_CONTAINERS = true;
    public static final boolean DEFAULT_ALWAYS_ANIMATE = true;
    public static final int DEFAULT_STAGGER_MS = 0;

    // Settings + Vivo Settings companion packages
    private static final Set<String> SETTINGS_PACKAGES = new HashSet<>(Arrays.asList(
        "com.android.settings",
        "com.iqoo.powersaving",
        "com.vivo.permissionmanager",
        "com.vivo.nightpearl",
        "com.vivo.fingerprint",
        "com.vivo.fingerprintui",
        "com.vivo.fingerprintvit",
        "com.vivo.faceui",
        "com.vivo.accessibility",
        "com.vivo.accessibilityenhance",
        "com.vivo.smartmultiwindow",
        "com.vivo.motionrecognition",
        "com.vivo.doubleinstance",
        "com.vivo.childrenmode",
        "com.vivo.gamecube",
        "com.vivo.gamespace",
        "com.vivo.smartshot",
        "com.iqoo.secure",
        "com.vivo.SmartKey",
        "com.vivo.networkimprove",
        "com.bbk.cloud"
    ));

    public static final class Snapshot {
        public final String style;
        public final int durationMs;
        public final int intensity;
        public final String curve;
        public final String direction;
        public final boolean fade;
        public final boolean allContainers;
        public final boolean alwaysAnimate;
        public final int staggerMs;

        public Snapshot(String style, int durationMs, int intensity, String curve,
                        String direction, boolean fade, boolean allContainers,
                        boolean alwaysAnimate, int staggerMs) {
            this.style = validStyle(style);
            this.durationMs = clamp(durationMs, 150, 800);
            this.intensity = clamp(intensity, 30, 150);
            this.curve = validCurve(curve);
            this.direction = validDirection(direction);
            this.fade = fade;
            this.allContainers = allContainers;
            this.alwaysAnimate = alwaysAnimate;
            this.staggerMs = clamp(staggerMs, 0, 60);
        }

        public static Snapshot defaults() {
            return new Snapshot(
                DEFAULT_STYLE, DEFAULT_DURATION_MS, DEFAULT_INTENSITY,
                DEFAULT_CURVE, DEFAULT_DIRECTION, DEFAULT_FADE,
                DEFAULT_ALL_CONTAINERS, DEFAULT_ALWAYS_ANIMATE, DEFAULT_STAGGER_MS
            );
        }
    }

    private SettingsCaskConfig() {}

    public static boolean isSettingsPackage(String pkg) {
        if (pkg == null) return false;
        int colon = pkg.indexOf(':');
        String base = colon > 0 ? pkg.substring(0, colon) : pkg;
        return SETTINGS_PACKAGES.contains(base);
    }

    public static boolean isCaskPrefKey(String key) {
        if (key == null) return true;
        return PREF_ENABLED_KEY.equals(key) || key.startsWith("cask_scroll_");
    }

    public static boolean isEnabled(SharedPreferences prefs) {
        return prefs != null && prefs.getBoolean(PREF_ENABLED_KEY, false);
    }

    public static Snapshot readFromPrefs(SharedPreferences primary) {
        return readFromPrefs(primary, null);
    }

    public static Snapshot readFromApp(Context context) {
        SharedPreferences remote = getAppRemotePrefs();
        SharedPreferences local = context != null
            ? context.getSharedPreferences(LOCAL_MIRROR_PREFS_NAME, Context.MODE_PRIVATE)
            : null;
        return readFromPrefs(remote, local);
    }

    private static Snapshot readFromPrefs(SharedPreferences primary, SharedPreferences fallback) {
        String style = readStr(primary, fallback, KEY_STYLE, DEFAULT_STYLE);
        int duration = readInt(primary, fallback, KEY_DURATION_MS, DEFAULT_DURATION_MS);
        int intensity = readInt(primary, fallback, KEY_INTENSITY, DEFAULT_INTENSITY);
        String curve = readStr(primary, fallback, KEY_CURVE, DEFAULT_CURVE);
        String dir = readStr(primary, fallback, KEY_DIRECTION, DEFAULT_DIRECTION);
        boolean fade = readBool(primary, fallback, KEY_FADE, DEFAULT_FADE);
        boolean allContainers = readBool(primary, fallback, KEY_ALL_CONTAINERS, DEFAULT_ALL_CONTAINERS);
        boolean alwaysAnimate = readBool(primary, fallback, KEY_ALWAYS_ANIMATE, DEFAULT_ALWAYS_ANIMATE);
        int stagger = readInt(primary, fallback, KEY_STAGGER_MS, DEFAULT_STAGGER_MS);
        return new Snapshot(style, duration, intensity, curve, dir, fade, allContainers, alwaysAnimate, stagger);
    }

    public static boolean writeFromApp(Context context, Snapshot s) {
        if (context == null || s == null) return false;
        try {
            SharedPreferences local = context.getSharedPreferences(LOCAL_MIRROR_PREFS_NAME, Context.MODE_PRIVATE);
            putAll(local.edit(), s).apply();
        } catch (Throwable ignored) {}
        try {
            SharedPreferences remote = getAppRemotePrefs();
            if (remote != null) {
                putAll(remote.edit(), s).apply();
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static SharedPreferences.Editor putAll(SharedPreferences.Editor ed, Snapshot s) {
        return ed
            .putString(KEY_STYLE, s.style)
            .putInt(KEY_DURATION_MS, s.durationMs)
            .putInt(KEY_INTENSITY, s.intensity)
            .putString(KEY_CURVE, s.curve)
            .putString(KEY_DIRECTION, s.direction)
            .putBoolean(KEY_FADE, s.fade)
            .putBoolean(KEY_ALL_CONTAINERS, s.allContainers)
            .putBoolean(KEY_ALWAYS_ANIMATE, s.alwaysAnimate)
            .putInt(KEY_STAGGER_MS, s.staggerMs);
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

    private static String readStr(SharedPreferences p, SharedPreferences f, String k, String def) {
        if (p != null && p.contains(k)) {
            String v = p.getString(k, def);
            if (v != null) return v;
        }
        if (f != null && f.contains(k)) {
            String v = f.getString(k, def);
            if (v != null) return v;
        }
        return def;
    }

    private static int readInt(SharedPreferences p, SharedPreferences f, String k, int def) {
        if (p != null && p.contains(k)) return p.getInt(k, def);
        if (f != null && f.contains(k)) return f.getInt(k, def);
        return def;
    }

    private static boolean readBool(SharedPreferences p, SharedPreferences f, String k, boolean def) {
        if (p != null && p.contains(k)) return p.getBoolean(k, def);
        if (f != null && f.contains(k)) return f.getBoolean(k, def);
        return def;
    }

    public static String validStyle(String s) {
        if (s != null) {
            for (String id : ALL_STYLE_IDS) {
                if (id.equals(s)) return id;
            }
        }
        return DEFAULT_STYLE;
    }

    public static String validCurve(String s) {
        if (s != null) {
            for (String id : ALL_CURVE_IDS) {
                if (id.equals(s)) return id;
            }
        }
        return DEFAULT_CURVE;
    }

    public static String validDirection(String s) {
        if (s != null) {
            for (String id : ALL_DIR_IDS) {
                if (id.equals(s)) return id;
            }
        }
        return DEFAULT_DIRECTION;
    }

    public static int styleIndex(String id) {
        for (int i = 0; i < ALL_STYLE_IDS.length; i++) {
            if (ALL_STYLE_IDS[i].equals(id)) return i;
        }
        return 0;
    }

    public static String styleLabel(String id, boolean vi) {
        int idx = styleIndex(id);
        return vi ? STYLE_NAMES_VI[idx] : STYLE_NAMES_EN[idx];
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
