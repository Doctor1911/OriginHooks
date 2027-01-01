package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.util.Collections
import java.util.WeakHashMap
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.ClassMatcher

/**
 * OriginOS 7-style Elastic PIN & Pattern Keyguard Bouncer animations (`com.android.systemui`,
 * Dual OriginOS 5 + OriginOS 6 + OriginOS 7).
 *
 * Ports the tactile spring-press feedback and layered bouncer appear physics from OriginOS 7's
 * `com.vivo.keyguard.animation.PinViewAnimator`, `PatternViewAnimator`, and
 * `BouncerAnimInterpolator` onto OriginOS 5/6 without interfering with `RandomPinPadHook`
 * (never mutates view IDs, digit fields, or layout positions).
 */
class KeyguardBouncerElasticHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey =
        HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_KEYGUARD_ELASTIC_BOUNCER)

    @Volatile private var enabled: Boolean = false
    @Volatile private var keyPressEnabled: Boolean = true
    @Volatile private var appearAnimEnabled: Boolean = true
    @Volatile private var strengthPct: Int = 100
    @Volatile private var hasNativeOs7BouncerAnim: Boolean = false
    @Volatile private var cleanedUp: Boolean = false

    private val hookedClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedMethods: MutableSet<java.lang.reflect.Method> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val trackedAnimatedViews: MutableSet<View> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val pressedKeys: MutableSet<View> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val lastAppearMsByView: MutableMap<View, Long> =
        Collections.synchronizedMap(WeakHashMap())
    private val pendingLayeredAppear: MutableMap<View, LayeredAppearPlan> =
        Collections.synchronizedMap(WeakHashMap())
    private val pendingPatternAppear: MutableMap<View, PatternAppearPlan> =
        Collections.synchronizedMap(WeakHashMap())
    private val mainHandler = Handler(Looper.getMainLooper())

    private class LayeredAppearPlan(
        val pinView: View,
        val rows: List<List<View>>,
        val factor: Float,
        var started: Boolean = false,
    )

    private class PatternAppearPlan(
        val view: View,
        val factor: Float,
        val startScale: Float,
        var started: Boolean = false,
    )
    @Volatile private var dexKitAttempted: Boolean = false

    @SuppressLint("PrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hasNativeOs7BouncerAnim = runCatching {
            Class.forName("com.vivo.keyguard.animation.PinViewAnimator", false, classLoader)
            true
        }.getOrDefault(false)

        var discovered = emptyList<String>()
        var hooked = 0
        fun hookKnownNames(
            numPadNames: Collection<String>,
            pinNames: Collection<String>,
            patternNames: Collection<String>,
            lockPatternNames: Collection<String>,
        ) {
            // Tactile key press on VivoNumPadKey (OS 6/7 + OS 5) & AOSP NumPadKey
            for (clsName in numPadNames) hooked += hookNumPadKey(classLoader, clsName)
            // Layered PIN bouncer appear (OS 6/7 + OS 5 + AOSP)
            for (clsName in pinNames) hooked += hookVivoPinAppear(classLoader, clsName)
            hooked += hookAospPinAppear(classLoader)
            // Elastic Pattern bouncer appear & touch bounce (OS 6/7 + OS 5 + AOSP)
            for (clsName in patternNames) hooked += hookPatternAppear(classLoader, clsName)
            for (clsName in lockPatternNames) hooked += hookLockPatternTouch(classLoader, clsName)
        }
        hookKnownNames(
            NUMPAD_KEY_CLASSES.toList(),
            VIVO_PIN_VIEW_CLASSES.toList(),
            PATTERN_CONTAINER_CLASSES.toList(),
            LOCK_PATTERN_VIEW_CLASSES.toList(),
        )
        // DexKit scanning is fallback-only for unknown SystemUI builds; never scan on every boot
        // when the static class list already found its targets.
        if (hooked == 0) {
            discovered = discoverBouncerClasses(classLoader)
            val discoveredNumPad = discovered.filter { it.contains("NumPadKey") && !it.contains("SimPin") }
            val discoveredPin = discovered.filter {
                it.contains("PinView") && !it.contains("SimPin") && !it.contains("\$")
            }
            val discoveredPattern = discovered.filter { it.contains("PatternView") && !it.contains("\$") }
            val discoveredLockPattern = discovered.filter { it.contains("LockPatternView") && !it.contains("\$") }
            hookKnownNames(
                discoveredNumPad,
                discoveredPin,
                discoveredPattern,
                discoveredLockPattern,
            )
        }

        if (hooked > 0) {
            module.log(
                Log.INFO,
                TAG,
                "Installed Keyguard Elastic Bouncer ($hooked hooks, nativeOs7=$hasNativeOs7BouncerAnim, " +
                    "discovered=${discovered.size})",
            )
        }
    }

    private fun discoverBouncerClasses(cl: ClassLoader): List<String> {
        if (!dexKitAttempted) {
            dexKitAttempted = true
            runCatching { System.loadLibrary("dexkit") }
        }
        val bridge = openDexKitBridge(cl) ?: return emptyList()
        return runCatching {
            bridge.use { b ->
                val names = LinkedHashSet<String>()
                for (keyword in listOf("NumPadKey", "PinView", "PatternView")) {
                    val found = b.findClass(
                        FindClass.create().matcher(
                            ClassMatcher.create().className(keyword, StringMatchType.Contains, false),
                        ),
                    )
                    for (cd in found) {
                        val name = cd.name
                        if (name.contains("\$")) continue
                        if (name.startsWith("com.android.keyguard.") ||
                            name.startsWith("com.vivo.keyguard.") ||
                            name.contains(".keyguard.")
                        ) {
                            names.add(name)
                        }
                    }
                }
                names.toList()
            }
        }.getOrElse { err ->
            module.log(Log.WARN, TAG, "DEXKIT_DISCOVERY_ERROR ${err.message}")
            emptyList()
        }
    }

    private fun openDexKitBridge(cl: ClassLoader): DexKitBridge? {
        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            if (baseDexCls.isInstance(cl)) {
                return DexKitBridge.create(cl, true)
            }
        }
        val apkPath = runCatching {
            val at = Class.forName("android.app.ActivityThread")
            val app = at.getMethod("currentApplication").invoke(null) as? android.content.Context
            app?.applicationInfo?.sourceDir
        }.getOrNull()
        if (!apkPath.isNullOrBlank()) {
            return runCatching { DexKitBridge.create(apkPath) }.getOrNull()
        }
        return null
    }

    fun cleanupForHotReload() {
        if (cleanedUp) return
        cleanedUp = true
        enabled = false
        val views = synchronized(trackedAnimatedViews) { trackedAnimatedViews.toList() }
        trackedAnimatedViews.clear()
        pressedKeys.clear()
        lastAppearMsByView.clear()
        pendingLayeredAppear.clear()
        pendingPatternAppear.clear()
        mainHandler.removeCallbacksAndMessages(null)
        runOnMain {
            for (v in views) {
                restoreViewVisualState(v)
            }
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_BOUNCER_ELASTIC_KEY_PRESS ||
            key == HookPreferences.KEY_BOUNCER_ELASTIC_APPEAR ||
            key == HookPreferences.KEY_BOUNCER_ELASTIC_STRENGTH
        ) {
            reloadConfig()
            if (!enabled) {
                pendingLayeredAppear.clear()
                pendingPatternAppear.clear()
                val views = synchronized(trackedAnimatedViews) { trackedAnimatedViews.toList() }
                runOnMain {
                    for (v in views) restoreViewVisualState(v)
                }
            }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun reloadConfig() {
        if (cleanedUp) {
            enabled = false
            return
        }
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        keyPressEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_BOUNCER_ELASTIC_KEY_PRESS, true)
        }.getOrDefault(true)
        appearAnimEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_BOUNCER_ELASTIC_APPEAR, true)
        }.getOrDefault(true)
        strengthPct = runCatching {
            prefs.getInt(HookPreferences.KEY_BOUNCER_ELASTIC_STRENGTH, 100)
        }.getOrDefault(100).coerceIn(60, 150)
    }

    private fun strengthFactor(): Float = (strengthPct / 100f).coerceIn(0.60f, 1.50f)

    private fun hookNumPadKey(cl: ClassLoader, className: String): Int {
        val cls = runCatching { Class.forName(className, false, cl) }.getOrNull() ?: return 0
        if (!hookedClasses.add(cls)) return 0
        var hooked = 0
        val onTouch = findMethodInHierarchy(cls) {
            it.name == "onTouchEvent" && it.parameterCount == 1
        }
        if (onTouch != null && hookedMethods.add(onTouch)) {
            runCatching {
                onTouch.isAccessible = true
                module.hook(onTouch)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val view = chain.thisObject as? View
                        val event = chain.getArg(0) as? MotionEvent
                        if (view != null && event != null && enabled && keyPressEnabled) {
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN -> {
                                    if (pressedKeys.add(view)) {
                                        animateKeyPressDown(view)
                                    }
                                }
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                    if (pressedKeys.remove(view) || view.scaleX < 0.995f) {
                                        animateKeyPressUp(view)
                                    }
                                }
                            }
                        }
                        chain.proceed()
                    }
                hooked++
            }
        }
        // OS 6/7 VivoNumPadKey.updateBackground(boolean) is also invoked when VivoGlobalHotAreaLayout
        // forwards touches directly, ensuring tactile bounce always triggers while ignoring init/reset
        // updateBackground(false) calls that would otherwise cancel the layered appear animation.
        val updateBg = findMethodInHierarchy(cls) {
            it.name == "updateBackground" && it.parameterCount == 1 &&
                it.parameterTypes[0] == Boolean::class.javaPrimitiveType
        }
        if (updateBg != null && hookedMethods.add(updateBg)) {
            runCatching {
                updateBg.isAccessible = true
                module.hook(updateBg)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val view = chain.thisObject as? View
                        val pressed = chain.getArg(0) as? Boolean
                        if (view != null && pressed != null && enabled && keyPressEnabled) {
                            if (pressed) {
                                if (pressedKeys.add(view)) {
                                    animateKeyPressDown(view)
                                }
                            } else if (pressedKeys.remove(view) || view.scaleX < 0.995f) {
                                animateKeyPressUp(view)
                            }
                        }
                        res
                    }
                hooked++
            }
        }
        // Direct press helpers used by forwarded-touch layouts (notably OS 5 VivoGlobalNumPadKey
        // and OS 7 global/bouncer variants) that do not always go through onTouchEvent.
        for (helperName in listOf("numPressedDown", "numPressedUp", "performClickForDown", "performClickForUp")) {
            val helper = findMethodInHierarchy(cls) {
                it.name == helperName && it.parameterCount == 1
            } ?: continue
            if (!hookedMethods.add(helper)) continue
            runCatching {
                helper.isAccessible = true
                module.hook(helper)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val view = chain.thisObject as? View
                        val pressed = helperName.contains("Down")
                        if (view != null && enabled && keyPressEnabled) {
                            if (pressed) {
                                if (pressedKeys.add(view)) animateKeyPressDown(view)
                            } else if (pressedKeys.remove(view)) {
                                animateKeyPressUp(view)
                            }
                        }
                        chain.proceed()
                    }
                hooked++
            }
        }
        return hooked
    }

    private fun hookVivoPinAppear(cl: ClassLoader, className: String): Int {
        val cls = runCatching { Class.forName(className, false, cl) }.getOrNull() ?: return 0
        if (!hookedClasses.add(cls)) return 0
        val keyFields = Array(10) { d -> findField(cls, "mKey$d") }
        val resolvedKeys = keyFields.filterNotNull().ifEmpty {
            findFallbackKeyFields(cls)
        }
        val hasAppearHookTarget = cls.declaredMethods.any {
            it.name == "onResume" || it.name == "startAppearAnimation"
        }
        if (resolvedKeys.isEmpty() && !hasAppearHookTarget) return 0
        val nonNullKeys = resolvedKeys.toTypedArray()
        val isOnResumeField = findField(cls, "mIsOnResume")
        var hooked = 0

        for (m in cls.declaredMethods) {
            if (m.name in setOf("onResume", "startAppearAnimation") && !hookedMethods.add(m)) continue
            when {
                m.name == "onResume" && m.parameterCount <= 1 -> {
                    m.isAccessible = true
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val pinView = chain.thisObject as? View
                                val wasResumed = pinView != null && runCatching {
                                    isOnResumeField?.getBoolean(pinView) == true
                                }.getOrDefault(false)
                                val res = chain.proceed()
                                if (pinView != null && enabled && appearAnimEnabled && !hasNativeOs7BouncerAnim && !wasResumed) {
                                    val plan = prepareVivoPinAppear(pinView, nonNullKeys)
                                    if (plan != null) {
                                        scheduleAppearAfterReveal(pinView, onCancel = { restoreVivoPinKeys(pinView, nonNullKeys) }) { startLayeredAppear(plan) }
                                    }
                                }
                                res
                            }
                        hooked++
                    }
                }
                m.name == "startAppearAnimation" && m.parameterCount <= 1 -> {
                    m.isAccessible = true
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val pinView = chain.thisObject as? View
                                if (pinView != null && enabled && appearAnimEnabled && !hasNativeOs7BouncerAnim) {
                                    val plan = prepareVivoPinAppear(pinView, nonNullKeys)
                                    if (plan != null) {
                                        scheduleAppearAfterReveal(pinView, onCancel = { restoreVivoPinKeys(pinView, nonNullKeys) }) { startLayeredAppear(plan) }
                                    }
                                }
                                res
                            }
                        hooked++
                    }
                }
                (m.name == "onPause" || m.name == "onDetachedFromWindow") && m.parameterCount == 0 -> {
                    m.isAccessible = true
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val pinView = chain.thisObject as? View
                                if (pinView != null) {
                                    restoreVivoPinKeys(pinView, nonNullKeys)
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }
        }
        return hooked
    }

    private fun findFallbackKeyFields(cls: Class<*>): List<Field> {
        val found = ArrayList<Pair<Int, Field>>()
        var cur: Class<*>? = cls
        while (cur != null && cur != View::class.java) {
            for (f in cur.declaredFields) {
                val m = Regex("(?i)^m?Key_?([0-9])$").matchEntire(f.name) ?: continue
                val digit = m.groupValues[1].toIntOrNull() ?: continue
                if (f.type == View::class.java || View::class.java.isAssignableFrom(f.type)) {
                    runCatching { f.isAccessible = true }
                    found.add(digit to f)
                }
            }
            cur = cur.superclass
        }
        return found.distinctBy { it.first }.sortedBy { it.first }.map { it.second }
    }

    private fun hookAospPinAppear(cl: ClassLoader): Int {
        val cls = runCatching {
            Class.forName("com.android.keyguard.KeyguardPINView", false, cl)
        }.getOrNull() ?: return 0
        if (!hookedClasses.add(cls)) return 0
        val mAppear = cls.declaredMethods.firstOrNull {
            it.name == "startAppearAnimation" && it.parameterCount == 0
        } ?: return 0
        if (!hookedMethods.add(mAppear)) return 0
        runCatching {
            mAppear.isAccessible = true
            module.hook(mAppear)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val vg = chain.thisObject as? ViewGroup
                    if (vg != null && enabled && appearAnimEnabled && !hasNativeOs7BouncerAnim) {
                        animateGenericLayeredAppear(vg)
                    }
                    res
                }
            return 1
        }
        return 0
    }

    private fun hookPatternAppear(cl: ClassLoader, className: String): Int {
        val cls = runCatching { Class.forName(className, false, cl) }.getOrNull() ?: return 0
        if (!hookedClasses.add(cls)) return 0
        var hooked = 0
        for (m in cls.declaredMethods) {
            if (m.name in setOf("onResume", "startAppearAnimation", "onPause", "onDetachedFromWindow") &&
                !hookedMethods.add(m)
            ) continue
            when {
                (m.name == "onResume" && m.parameterCount == 1) ||
                    (m.name == "startAppearAnimation" && m.parameterCount == 0) -> {
                    m.isAccessible = true
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val v = chain.thisObject as? View
                                if (v != null && enabled && appearAnimEnabled && !hasNativeOs7BouncerAnim) {
                                    val plan = preparePatternAppear(v)
                                    if (plan != null) {
                                        scheduleAppearAfterReveal(v, onCancel = { restoreViewVisualState(v) }) { startPatternAppear(plan) }
                                    }
                                }
                                res
                            }
                        hooked++
                    }
                }
                (m.name == "onPause" || m.name == "onDetachedFromWindow") && m.parameterCount == 0 -> {
                    m.isAccessible = true
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                (chain.thisObject as? View)?.let { restoreViewVisualState(it) }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }
        }
        return hooked
    }

    private fun hookLockPatternTouch(cl: ClassLoader, className: String): Int {
        val cls = runCatching { Class.forName(className, false, cl) }.getOrNull() ?: return 0
        if (!hookedClasses.add(cls)) return 0
        val onTouch = cls.declaredMethods.firstOrNull {
            it.name == "onTouchEvent" && it.parameterCount == 1
        } ?: return 0
        if (!hookedMethods.add(onTouch)) return 0
        runCatching {
            onTouch.isAccessible = true
            module.hook(onTouch)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val view = chain.thisObject as? View
                    val event = chain.getArg(0) as? MotionEvent
                    if (view != null && event != null && enabled && keyPressEnabled) {
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> animatePatternTouch(view, pressed = true)
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> animatePatternTouch(view, pressed = false)
                        }
                    }
                    chain.proceed()
                }
            return 1
        }
        return 0
    }

    /**
     * On OriginOS 5/6 the bouncer panel holds container alpha at 0 for ~150 ms and then fades
     * in over ~350 ms after `startAppearAnimation()` is invoked. To keep the layered spring
     * visible, the keys are put into their pre-spring state immediately (while the panel is
     * still transparent) and only released once the bouncer container has become visibly
     * opaque. This avoids both an invisible animation and a full-size flash before the spring.
     * If ancestors are already visible (or there is no animated ancestor), release immediately.
     */
    private fun scheduleAppearAfterReveal(
        view: View,
        onCancel: () -> Unit,
        attempt: Int = 0,
        onReady: () -> Unit,
    ) {
        if (cleanedUp || !enabled || !appearAnimEnabled || !view.isAttachedToWindow) {
            onCancel()
            return
        }
        val shown = view.isShown
        if ((shown && ancestorsRevealStarted(view)) || attempt >= 30) {
            if (shown) onReady() else onCancel()
            return
        }
        mainHandler.postDelayed({
            scheduleAppearAfterReveal(view, onCancel, attempt + 1, onReady)
        }, 20L)
    }

    private fun ancestorsRevealStarted(view: View): Boolean {
        var parent = view.parent as? View
        var depth = 0
        while (parent != null && depth < 8) {
            val name = parent.javaClass.name
            val animatedContainer = name.contains("KeyguardSecurityContainer") ||
                name.contains("KeyguardBouncer") ||
                name.contains("NotificationShadeWindow") ||
                name.contains("Bouncer")
            if (animatedContainer && parent.alpha < 0.28f) return false
            parent = parent.parent as? View
            depth++
        }
        return true
    }

    private fun prepareVivoPinAppear(pinView: View, keyFields: Array<Field>): LayeredAppearPlan? {
        val now = android.os.SystemClock.uptimeMillis()
        val last = lastAppearMsByView[pinView] ?: 0L
        if (now - last < 220L) return null
        lastAppearMsByView[pinView] = now

        val keys = ArrayList<View>(10)
        for (f in keyFields) {
            val k = runCatching { f.get(pinView) as? View }.getOrNull() ?: continue
            keys.add(k)
        }
        if (keys.isEmpty()) {
            collectDescendantKeys(pinView, keys, 0)
        }
        if (keys.isEmpty()) return null

        // On OS 6 VivoPinViewComplex, each visual row sits inside its own horizontal LinearLayout
        // so key.top == 0 for every key. Use parent row's top coordinate when available so
        // top-to-bottom staggering stays accurate even when RandomPinPadHook has shuffled digits.
        fun rowCoord(v: View): Int = (v.parent as? View)?.top?.takeIf { it > 0 } ?: v.top
        val hasLayout = keys.any { rowCoord(it) > 0 }
        val rowBuckets: List<List<View>> = if (hasLayout) {
            keys.sortedBy { rowCoord(it) }
                .groupBy { rowCoord(it) / 48 }
                .values
                .toList()
        } else {
            listOf(
                listOfNotNull(keys.getOrNull(1), keys.getOrNull(2), keys.getOrNull(3)),
                listOfNotNull(keys.getOrNull(4), keys.getOrNull(5), keys.getOrNull(6)),
                listOfNotNull(keys.getOrNull(7), keys.getOrNull(8), keys.getOrNull(9)),
                listOfNotNull(keys.getOrNull(0)),
            )
        }

        val density = pinView.resources.displayMetrics.density.takeIf { it > 0f } ?: 3f
        val factor = strengthFactor()
        val startScale = (1f - 0.18f * factor).coerceIn(0.72f, 0.90f)
        val startDy = density * (18f * factor).coerceIn(10f, 30f)
        val plan = LayeredAppearPlan(pinView, rowBuckets, factor)
        pendingLayeredAppear[pinView] = plan
        for (row in rowBuckets) {
            for (keyView in row) {
                trackedAnimatedViews.add(keyView)
                if (keyView.width > 0) keyView.pivotX = keyView.width * 0.5f
                if (keyView.height > 0) keyView.pivotY = keyView.height * 0.5f
                keyView.animate().cancel()
                keyView.scaleX = startScale
                keyView.scaleY = startScale
                keyView.translationY = startDy
            }
        }
        return plan
    }

    private fun startLayeredAppear(plan: LayeredAppearPlan) {
        if (plan.started) return
        if (cleanedUp || !enabled || !appearAnimEnabled || !plan.pinView.isAttachedToWindow) {
            pendingLayeredAppear.remove(plan.pinView)
            for (row in plan.rows) for (keyView in row) restoreViewVisualState(keyView)
            return
        }
        if (pendingLayeredAppear[plan.pinView] !== plan) return
        plan.started = true
        pendingLayeredAppear.remove(plan.pinView)

        val factor = plan.factor
        val overshoot = (1.30f + 0.16f * factor).coerceIn(1.22f, 1.58f)
        val interpolator = PathInterpolator(0.34f, overshoot, 0.64f, 1f)
        plan.rows.forEachIndexed { rowIdx, row ->
            val delay = rowIdx * 42L
            for (keyView in row) {
                if (keyView in pressedKeys || !keyView.isAttachedToWindow) continue
                if (keyView.width > 0) keyView.pivotX = keyView.width * 0.5f
                if (keyView.height > 0) keyView.pivotY = keyView.height * 0.5f
                keyView.animate().cancel()
                keyView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .setStartDelay(delay)
                    .setDuration(380L)
                    .setInterpolator(interpolator)
                    .withEndAction {
                        keyView.scaleX = 1f
                        keyView.scaleY = 1f
                        keyView.translationY = 0f
                    }
                    .start()
            }
        }
    }

    private fun preparePatternAppear(view: View): PatternAppearPlan? {
        val now = android.os.SystemClock.uptimeMillis()
        val last = lastAppearMsByView[view] ?: 0L
        if (now - last < 220L) return null
        lastAppearMsByView[view] = now
        val factor = strengthFactor()
        val startScale = (1f + 0.22f * factor).coerceIn(1.10f, 1.38f)
        val plan = PatternAppearPlan(view, factor, startScale)
        pendingPatternAppear[view] = plan
        trackedAnimatedViews.add(view)
        view.animate().cancel()
        view.scaleX = startScale
        view.scaleY = startScale
        return plan
    }

    private fun startPatternAppear(plan: PatternAppearPlan) {
        if (plan.started) return
        val view = plan.view
        if (cleanedUp || !enabled || !appearAnimEnabled || !view.isAttachedToWindow) {
            pendingPatternAppear.remove(view)
            restoreViewVisualState(view)
            return
        }
        if (pendingPatternAppear[view] !== plan) return
        plan.started = true
        pendingPatternAppear.remove(view)
        val overshoot = (1.24f + 0.16f * plan.factor).coerceIn(1.18f, 1.50f)
        if (view.width > 0) view.pivotX = view.width * 0.5f
        if (view.height > 0) view.pivotY = view.height * 0.5f
        trackedAnimatedViews.add(view)
        view.animate().cancel()
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(400L)
            .setInterpolator(PathInterpolator(0.34f, overshoot, 0.64f, 1f))
            .withEndAction {
                view.scaleX = 1f
                view.scaleY = 1f
            }
            .start()
    }

    private fun animateKeyPressDown(view: View) {
        trackedAnimatedViews.add(view)
        if (view.width > 0) view.pivotX = view.width * 0.5f
        if (view.height > 0) view.pivotY = view.height * 0.5f
        val factor = strengthFactor()
        val targetScale = (1f - 0.16f * factor).coerceIn(0.72f, 0.92f)
        view.animate().cancel()
        // Guarantee full visibility & neutral position if pressed mid-appear animation
        view.alpha = 1f
        view.translationY = 0f
        view.animate()
            .scaleX(targetScale)
            .scaleY(targetScale)
            .setDuration(75L)
            .setInterpolator(PRESS_DOWN_INTERPOLATOR)
            .start()
    }

    private fun animateKeyPressUp(view: View) {
        trackedAnimatedViews.add(view)
        if (view.width > 0) view.pivotX = view.width * 0.5f
        if (view.height > 0) view.pivotY = view.height * 0.5f
        val factor = strengthFactor()
        val overshootY = (1.40f + 0.30f * factor).coerceIn(1.30f, 1.85f)
        val dur = (280f + 40f * factor).toLong().coerceIn(240L, 360L)
        view.animate().cancel()
        view.alpha = 1f
        view.translationY = 0f
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(dur)
            .setInterpolator(PathInterpolator(0.34f, overshootY, 0.64f, 1f))
            .withEndAction {
                view.scaleX = 1f
                view.scaleY = 1f
            }
            .start()
    }

    private fun animateGenericLayeredAppear(root: ViewGroup) {
        val density = root.resources.displayMetrics.density.takeIf { it > 0f } ?: 3f
        val factor = strengthFactor()
        val startScale = (1f - 0.15f * factor).coerceIn(0.76f, 0.92f)
        val startDy = density * (14f * factor).coerceIn(8f, 24f)
        val interpolator = PathInterpolator(0.34f, 1.38f, 0.64f, 1f)
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i) ?: continue
            trackedAnimatedViews.add(child)
            child.animate().cancel()
            child.scaleX = startScale
            child.scaleY = startScale
            child.translationY = startDy
            child.alpha = 0.08f
            child.animate()
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .alpha(1f)
                .setStartDelay((i * 22L).coerceAtMost(120L))
                .setDuration(300L)
                .setInterpolator(interpolator)
                .withEndAction {
                    child.scaleX = 1f
                    child.scaleY = 1f
                    child.translationY = 0f
                    child.alpha = 1f
                }
                .start()
        }
    }

    private fun animatePatternTouch(view: View, pressed: Boolean) {
        trackedAnimatedViews.add(view)
        val factor = strengthFactor()
        view.animate().cancel()
        view.alpha = 1f
        view.translationY = 0f
        if (pressed) {
            val downScale = (1f - 0.018f * factor).coerceIn(0.965f, 0.99f)
            view.animate()
                .scaleX(downScale)
                .scaleY(downScale)
                .setDuration(90L)
                .setInterpolator(PRESS_DOWN_INTERPOLATOR)
                .start()
        } else {
            view.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260L)
                .setInterpolator(OS7_BOUNCER_OVERSHOOT)
                .withEndAction {
                    view.scaleX = 1f
                    view.scaleY = 1f
                }
                .start()
        }
    }

    private fun restoreVivoPinKeys(pinView: View, keyFields: Array<Field>) {
        val pending = pendingLayeredAppear.remove(pinView)
        if (pending != null) {
            for (row in pending.rows) {
                for (k in row) restoreViewVisualState(k)
            }
        }
        for (f in keyFields) {
            val k = runCatching { f.get(pinView) as? View }.getOrNull() ?: continue
            restoreViewVisualState(k)
        }
    }

    private fun restoreViewVisualState(view: View) {
        pendingPatternAppear.remove(view)
        pendingLayeredAppear.remove(view)
        runCatching {
            view.animate().cancel()
            view.scaleX = 1f
            view.scaleY = 1f
            view.translationY = 0f
            view.alpha = 1f
        }
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            runCatching { return cur.getDeclaredField(name).apply { isAccessible = true } }
            cur = cur.superclass
        }
        return null
    }

    private fun findMethodInHierarchy(
        cls: Class<*>,
        predicate: (java.lang.reflect.Method) -> Boolean,
    ): java.lang.reflect.Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java && !cur.name.startsWith("android.") &&
            !cur.name.startsWith("java.")
        ) {
            cur.declaredMethods.firstOrNull(predicate)?.let { return it }
            cur = cur.superclass
        }
        return null
    }

    private fun collectDescendantKeys(root: View, out: MutableList<View>, depth: Int) {
        if (root !is ViewGroup || depth > 6) return
        for (i in 0 until root.childCount) {
            if (out.size >= 12) return
            val child = root.getChildAt(i) ?: continue
            val name = child.javaClass.simpleName
            when {
                child is ViewGroup && (name.contains("NumPadKey") || name.contains("Key")) -> out.add(child)
                child is ViewGroup -> collectDescendantKeys(child, out, depth + 1)
                child.isClickable || child is android.widget.TextView || name.contains("Key") -> out.add(child)
            }
        }
    }

    companion object {
        private const val TAG = "OriginHooks/KeyguardElastic"

        // Exact PathInterpolator constants from OriginOS 7 BouncerAnimInterpolator
        private val PRESS_DOWN_INTERPOLATOR = PathInterpolator(0.20f, 0f, 0f, 1f)
        private val OS7_BOUNCER_OVERSHOOT = PathInterpolator(0.34f, 1.56f, 0.64f, 1f)

        private val NUMPAD_KEY_CLASSES = arrayOf(
            "com.android.keyguard.vivo.bouncer.VivoNumPadKey", // OS 6 & OS 7
            "com.android.keyguard.vivo.global.VivoGlobalNumPadKey", // OS 5 global / OS 7 global variants
            "com.android.keyguard.VivoNumPadKey",              // OS 5
            "com.android.keyguard.NumPadKey",                  // AOSP fallback
        )
        private val VIVO_PIN_VIEW_CLASSES = arrayOf(
            "com.android.keyguard.vivo.bouncer.VivoPinView",        // OS 6 & OS 7
            "com.android.keyguard.vivo.bouncer.VivoPinViewComplex", // OS 6 & OS 7
            "com.android.keyguard.vivo.global.VivoGlobalPinView",   // OS 5 global / OS 7 global variants
            "com.android.keyguard.vivo.global.VivoGlobalPinViewComplex",
            "com.android.keyguard.VivoPinView",                     // OS 5
            "com.android.keyguard.VivoPinViewComplex",              // OS 5
        )
        private val PATTERN_CONTAINER_CLASSES = arrayOf(
            "com.android.keyguard.vivo.bouncer.VivoPatternView", // OS 6 & OS 7
            "com.android.keyguard.vivo.global.VivoGlobalPatternView", // OS 5 global / OS 7 global variants
            "com.android.keyguard.VivoPatternView",              // OS 5
            "com.android.keyguard.KeyguardPatternView",          // AOSP fallback
        )
        private val LOCK_PATTERN_VIEW_CLASSES = arrayOf(
            "com.android.keyguard.vivo.bouncer.VivoLockPatternView", // OS 6 & OS 7
            "com.android.keyguard.vivo.VivoLockPatternView",         // OS 5
        )
    }
}
