package com.originhooks.app.xposed.handlers.clocktemplates;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import org.json.JSONObject;

/**
 * Config & draft/commit state for Lockscreen Clock Templates.
 * Enabled & Show-Tab flags are driven live by OriginHooks RemotePreferences;
 * template selection & fine-tuning sliders sync instantaneously between
 * `com.bbk.theme` (Lockscreen Editor) and `com.android.systemui` via `Settings.Secure`.
 */
final class TemplateConfig {
    static final int CAT_ALL = 0;
    static final int CAT_BUBBLES = 1;
    static final int CAT_GLASS = 2;
    static final int CAT_SETTINGS = 3;

    static final int GLASS_FONT_AUTO = 0;
    static final int GLASS_FONT_PLAYFAIR = 1;
    static final int GLASS_FONT_FRAUNCES = 2;
    static final int GLASS_FONT_CORMORANT = 3;
    static final int GLASS_FONT_BODONI = 4;
    static final int GLASS_FONT_DMSERIF = 5;
    static final int GLASS_FONT_CINZEL = 6;
    static final int GLASS_FONT_ITALIANA = 7;
    static final int GLASS_FONT_PRATA = 8;
    static final int GLASS_FONT_FREDOKA = 9;
    static final int GLASS_FONT_COUNT = 10;

    static final int GLASS_MODE_GLASS = 0;
    static final int GLASS_MODE_COLOR = 1;

    static final String SECURE_KEY = "originhooks_clock_templates_cfg";

    static final int TPL_STOCK = 0;
    static final int TPL_ZEPHYR = 1;
    static final int TPL_BALLOONS = 2;
    static final int TPL_MOSAIC = 3;
    static final int TPL_STRETCH = 4;
    static final int TPL_CASCADE = 5;
    static final int TPL_OVERLAP = 6;
    static final int TPL_WAVE = 7;
    static final int TPL_LENS = 8;
    static final int TPL_COUNT = 9;

    static final int[] TPL_CATEGORY = {0, 1, 1, 1, 1, 2, 2, 2, 2};

    private static final Handler sMain = new Handler(Looper.getMainLooper());
    private static volatile boolean sIsEditorProcess = false;
    private static volatile boolean sFeatureEnabled = false;
    private static volatile boolean sShowEditorTab = true;
    private static final Snapshot sCommitted = new Snapshot();
    private static Snapshot sDraft = null;
    private static volatile boolean sLoaded = false;
    private static Runnable sObserverCallback = null;
    private static ContentObserver sObserver = null;
    private static Context sObservedContext = null;
    private static volatile long sLastLocalCommitMs = 0L;

    private static final Runnable sNotifyRunnable = new Runnable() {
        @Override
        public void run() {
            Runnable callback;
            synchronized (TemplateConfig.class) {
                callback = sObserverCallback;
            }
            if (callback != null) {
                try {
                    callback.run();
                } catch (Throwable th) {
                    ClockXposedCompat.logWarn("observer callback error: " + th.getMessage(), th);
                }
            }
        }
    };

    static final class Snapshot {
        int templateId = 0;
        int scalePct = 100;
        int stretchYPct = 100;
        int stretchXPct = 100;
        int spacingPct = 100;
        int offsetYDp = 0;
        int glassStrengthPct = 100;
        int glassBlurPct = 100;
        int glassTintMode = 0;
        int glassFont = 0;
        int glassRenderMode = 0;
        int monetMode = 0;
        int outlinePct = 100;

        Snapshot copy() {
            Snapshot s = new Snapshot();
            s.templateId = this.templateId;
            s.scalePct = this.scalePct;
            s.stretchYPct = this.stretchYPct;
            s.stretchXPct = this.stretchXPct;
            s.spacingPct = this.spacingPct;
            s.offsetYDp = this.offsetYDp;
            s.glassStrengthPct = this.glassStrengthPct;
            s.glassBlurPct = this.glassBlurPct;
            s.glassTintMode = this.glassTintMode;
            s.glassFont = this.glassFont;
            s.glassRenderMode = this.glassRenderMode;
            s.monetMode = this.monetMode;
            s.outlinePct = this.outlinePct;
            return s;
        }

        void copyFrom(Snapshot other) {
            if (other == null) return;
            this.templateId = clampInt(other.templateId, 0, TPL_COUNT - 1);
            this.scalePct = clampInt(other.scalePct, 65, 145);
            this.stretchYPct = clampInt(other.stretchYPct, 70, 155);
            this.stretchXPct = clampInt(other.stretchXPct, 70, 135);
            this.spacingPct = clampInt(other.spacingPct, 75, 135);
            this.offsetYDp = clampInt(other.offsetYDp, -70, 70);
            this.glassStrengthPct = clampInt(other.glassStrengthPct, 35, 170);
            this.glassBlurPct = clampInt(other.glassBlurPct, 30, 180);
            this.glassTintMode = clampInt(other.glassTintMode, 0, 3);
            this.glassFont = clampInt(other.glassFont, 0, GLASS_FONT_COUNT - 1);
            this.glassRenderMode = clampInt(other.glassRenderMode, 0, 1);
            this.monetMode = clampInt(other.monetMode, 0, 3);
            this.outlinePct = clampInt(other.outlinePct, 0, 160);
        }

        void resetTuning() {
            this.scalePct = 100;
            this.stretchYPct = 100;
            this.stretchXPct = 100;
            this.spacingPct = 100;
            this.offsetYDp = 0;
            this.glassStrengthPct = 100;
            this.glassBlurPct = 100;
            this.glassTintMode = 0;
            this.glassFont = 0;
            this.glassRenderMode = 0;
            this.monetMode = 0;
            this.outlinePct = 100;
        }

        boolean equalsSnap(Snapshot other) {
            return other != null
                && this.templateId == other.templateId
                && this.scalePct == other.scalePct
                && this.stretchYPct == other.stretchYPct
                && this.stretchXPct == other.stretchXPct
                && this.spacingPct == other.spacingPct
                && this.offsetYDp == other.offsetYDp
                && this.glassStrengthPct == other.glassStrengthPct
                && this.glassBlurPct == other.glassBlurPct
                && this.glassTintMode == other.glassTintMode
                && this.glassFont == other.glassFont
                && this.glassRenderMode == other.glassRenderMode
                && this.monetMode == other.monetMode
                && this.outlinePct == other.outlinePct;
        }

        boolean isBubble() {
            return this.templateId >= TPL_ZEPHYR && this.templateId <= TPL_STRETCH;
        }

        boolean isGlass() {
            return this.templateId >= TPL_CASCADE && this.templateId <= TPL_LENS;
        }

        String signature() {
            return this.templateId + ":" + this.scalePct + ":" + this.stretchYPct + ":"
                + this.stretchXPct + ":" + this.spacingPct + ":" + this.offsetYDp + ":"
                + this.glassStrengthPct + ":" + this.glassBlurPct + ":" + this.glassTintMode + ":"
                + this.glassFont + ":" + this.glassRenderMode + ":" + this.monetMode + ":"
                + this.outlinePct;
        }
    }

    private TemplateConfig() {
    }

    static void setEditorProcess(boolean isEditor) {
        sIsEditorProcess = isEditor;
    }

    static boolean isEditorProcess() {
        return sIsEditorProcess;
    }

    static void updateRemoteFlags(boolean enabled, boolean showTab) {
        sFeatureEnabled = enabled;
        sShowEditorTab = showTab;
    }

    static boolean isEnabled() {
        return sFeatureEnabled && ClockXposedCompat.isActive();
    }

    static boolean isShowTab() {
        return sShowEditorTab;
    }

    static boolean isLoaded() {
        return sLoaded;
    }

    static synchronized Snapshot getActive() {
        if (sIsEditorProcess && sDraft != null) {
            return sDraft.copy();
        }
        return sCommitted.copy();
    }

    static synchronized void ensureLoaded(Context context) {
        if (!sLoaded && context != null) {
            loadFromSecure(context);
        }
    }

    static synchronized Snapshot loadFromSecure(Context context) {
        if (context == null) {
            return sCommitted.copy();
        }
        try {
            String raw = Settings.Secure.getString(context.getContentResolver(), SECURE_KEY);
            if (raw == null || raw.isEmpty()) {
                sCommitted.templateId = 0;
                sCommitted.resetTuning();
            } else {
                JSONObject obj = new JSONObject(raw);
                sCommitted.templateId = clampInt(obj.optInt("tpl", 0), 0, TPL_COUNT - 1);
                sCommitted.scalePct = clampInt(obj.optInt("scalePct", 100), 65, 145);
                sCommitted.stretchYPct = clampInt(obj.optInt("stretchYPct", 100), 70, 155);
                sCommitted.stretchXPct = clampInt(obj.optInt("stretchXPct", 100), 70, 135);
                sCommitted.spacingPct = clampInt(obj.optInt("spacingPct", 100), 75, 135);
                sCommitted.offsetYDp = clampInt(obj.optInt("offsetYDp", 0), -70, 70);
                sCommitted.glassStrengthPct = clampInt(obj.optInt("glassPct", 100), 35, 170);
                sCommitted.glassBlurPct = clampInt(obj.optInt("glassBlurPct", 100), 30, 180);
                sCommitted.glassTintMode = clampInt(obj.optInt("glassTint", 0), 0, 3);
                sCommitted.glassFont = clampInt(obj.optInt("glassFont", 0), 0, GLASS_FONT_COUNT - 1);
                sCommitted.glassRenderMode = clampInt(obj.optInt("glassMode", 0), 0, 1);
                sCommitted.monetMode = clampInt(obj.optInt("monetMode", 0), 0, 3);
                sCommitted.outlinePct = clampInt(obj.optInt("outlinePct", 100), 0, 160);
            }
            sLoaded = true;
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("loadFromSecure error: " + th.getMessage(), th);
            sLoaded = true;
        }
        return sCommitted.copy();
    }

    static synchronized Snapshot beginDraftSession(Context context) {
        if (context != null) {
            loadFromSecure(context);
        }
        sDraft = sCommitted.copy();
        return sDraft.copy();
    }

    static synchronized void updateDraft(Snapshot snapshot) {
        if (snapshot == null) return;
        if (sDraft == null) {
            sDraft = sCommitted.copy();
        }
        sDraft.copyFrom(snapshot);
        sLoaded = true;
    }

    static synchronized boolean isDraftDirty() {
        return sDraft != null && !sDraft.equalsSnap(sCommitted);
    }

    static synchronized boolean commitDraft(Context context) {
        if (sDraft == null) return false;
        boolean same = sDraft.equalsSnap(sCommitted);
        sCommitted.copyFrom(sDraft);
        sLoaded = true;
        if (!same && context != null) {
            sLastLocalCommitMs = System.currentTimeMillis();
            boolean saved = saveToSecure(context);
            ClockXposedCompat.log("commitDraft saved=" + saved + " cfg=" + sCommitted.signature());
            return saved;
        }
        return !same;
    }

    static synchronized void discardDraft() {
        sDraft = sCommitted.copy();
    }

    private static boolean saveToSecure(Context context) {
        if (context == null) return false;
        try {
            JSONObject obj = new JSONObject();
            obj.put("tpl", sCommitted.templateId);
            obj.put("scalePct", sCommitted.scalePct);
            obj.put("stretchYPct", sCommitted.stretchYPct);
            obj.put("stretchXPct", sCommitted.stretchXPct);
            obj.put("spacingPct", sCommitted.spacingPct);
            obj.put("offsetYDp", sCommitted.offsetYDp);
            obj.put("glassPct", sCommitted.glassStrengthPct);
            obj.put("glassBlurPct", sCommitted.glassBlurPct);
            obj.put("glassTint", sCommitted.glassTintMode);
            obj.put("glassFont", sCommitted.glassFont);
            obj.put("glassMode", sCommitted.glassRenderMode);
            obj.put("monetMode", sCommitted.monetMode);
            obj.put("outlinePct", sCommitted.outlinePct);
            return Settings.Secure.putString(context.getContentResolver(), SECURE_KEY, obj.toString());
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("saveToSecure error: " + th.getMessage(), th);
            return false;
        }
    }

    static synchronized void setObserverCallback(Context context, Runnable runnable) {
        sObserverCallback = runnable;
        if (sObserver != null || context == null) return;
        try {
            final Context appCtx = context.getApplicationContext() != null
                ? context.getApplicationContext()
                : context;
            ContentObserver observer = new ContentObserver(sMain) {
                @Override
                public void onChange(boolean selfChange) {
                    if (!ClockXposedCompat.isActive()) return;
                    if (!sIsEditorProcess || System.currentTimeMillis() - sLastLocalCommitMs >= 1200L) {
                        loadFromSecure(appCtx);
                        synchronized (TemplateConfig.class) {
                            if (sIsEditorProcess && sDraft != null && !isDraftDirty()) {
                                sDraft.copyFrom(sCommitted);
                            }
                        }
                        sMain.removeCallbacks(sNotifyRunnable);
                        sMain.post(sNotifyRunnable);
                    }
                }
            };
            appCtx.getContentResolver().registerContentObserver(
                Settings.Secure.getUriFor(SECURE_KEY),
                false,
                observer
            );
            sObserver = observer;
            sObservedContext = appCtx;
            ClockXposedCompat.log("Registered Settings.Secure observer for clock templates");
        } catch (Throwable th) {
            ClockXposedCompat.logWarn("setObserverCallback error: " + th.getMessage(), th);
        }
    }

    static synchronized void cleanupForHotReload() {
        sFeatureEnabled = false;
        sMain.removeCallbacksAndMessages(null);
        sObserverCallback = null;
        if (sObserver != null && sObservedContext != null) {
            try {
                sObservedContext.getContentResolver().unregisterContentObserver(sObserver);
            } catch (Throwable ignored) {
            }
        }
        sObserver = null;
        sObservedContext = null;
        sDraft = null;
        sLoaded = false;
    }

    static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    static float clampF(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
