package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.security.SecureRandom

/**
 * Feature #36 (com.android.systemui, Dual OriginOS 5 + OriginOS 6):
 * Randomize Lockscreen PIN Keypad (Trộn ngẫu nhiên bàn phím PIN màn hình khóa).
 *
 * Verified against both OriginOS 5 (API 35) and OriginOS 6 (API 36) `SystemUI.apk`:
 * - Supports both Vivo fixed-length PIN (`VivoPinView`) and custom-length PIN with OK button
 *   (`VivoPinViewComplex`), plus an AOSP `KeyguardPINView` / `NumPadKey` fallback.
 * - Both `VivoPinView.onClick(View)` and `VivoPinViewComplex.onClick(View)` dispatch digits strictly
 *   by `view.getId()` (`R.id.VivoPinkey0..9`), while `VivoNumPadKey` renders `mDigitText` and tracks
 *   `mDigit`.
 * - We keep every `VivoNumPadKey` in its exact original XML parent and `LayoutParams` (preserving
 *   margins, `resetLayout()`, touch-light / liquid animations, UDFP & one-hand mode) and atomically
 *   assign a strict 0..9 bijection across `{view.id, mDigit, mDigitText.text, contentDescription}`.
 * - Original `(digit, id)` pairs are tagged onto each live `VivoNumPadKey` so LSPosed Hot Reloads
 *   and live disable toggles always restore the exact 1–9, 0 layout with zero lockout risk.
 */
class RandomPinPadHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_RANDOM_PIN_PAD)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val secureRandom = SecureRandom()

    @Volatile private var enabled: Boolean = false
    @Volatile private var shuffleOnWrongPin: Boolean = false
    @Volatile private var autoShuffleEnabled: Boolean = false
    @Volatile private var autoShuffleMs: Int = 2000
    @Volatile private var tornDown: Boolean = false

    @Volatile private var vivoNumDigitField: Field? = null
    @Volatile private var vivoNumDigitTextField: Field? = null
    @Volatile private var aospNumDigitField: Field? = null
    @Volatile private var aospNumDigitTextField: Field? = null
    @Volatile private var aospNumKlondikeTextField: Field? = null

    @Volatile private var activeVivoPinViewRef: WeakReference<View>? = null
    @Volatile private var activeVivoKeyFields: Array<Field>? = null
    @Volatile private var activeVivoIsOnResumeField: Field? = null
    @Volatile private var activeAospPinViewRef: WeakReference<ViewGroup>? = null

    private val trackedVivoPinViews = ArrayList<WeakReference<View>>()
    private val trackedAospPinViews = ArrayList<WeakReference<ViewGroup>>()

    private val autoShuffleRunnable: Runnable = object : Runnable {
        override fun run() {
            if (tornDown || !enabled || !autoShuffleEnabled) return
            val interval = autoShuffleMs.toLong().coerceIn(1000L, 3000L)

            val vivoView = activeVivoPinViewRef?.get()
            val keyFields = activeVivoKeyFields
            if (vivoView != null && keyFields != null) {
                val resumed = runCatching {
                    activeVivoIsOnResumeField?.getBoolean(vivoView) ?: true
                }.getOrDefault(true)
                if (!vivoView.isAttachedToWindow || !vivoView.isShown || !resumed) {
                    return
                }
                val keys = extractVivoKeys(vivoView, keyFields)
                if (keys?.any { it.isPressed } == true) {
                    mainHandler.postDelayed(this, 180L)
                    return
                }
                shuffleVivoPinView(vivoView, keyFields)
                if (!tornDown && enabled && autoShuffleEnabled) {
                    mainHandler.postDelayed(this, interval)
                }
                return
            }

            val aospView = activeAospPinViewRef?.get()
            if (aospView != null && aospView.isAttachedToWindow && aospView.isShown) {
                shuffleAospPinView(aospView)
                if (!tornDown && enabled && autoShuffleEnabled) {
                    mainHandler.postDelayed(this, interval)
                }
            }
        }
    }

    fun install(classLoader: ClassLoader) {
        tornDown = false
        reloadConfig()
        resolveNumPadKeyFields(classLoader)
        var hookedVivoClasses = 0
        // OriginOS 6 & 7: com.android.keyguard.vivo.bouncer.*
        if (hookVivoPinClass(classLoader, "com.android.keyguard.vivo.bouncer.VivoPinView")) hookedVivoClasses++
        if (hookVivoPinClass(classLoader, "com.android.keyguard.vivo.bouncer.VivoPinViewComplex")) hookedVivoClasses++
        // OriginOS 5: com.android.keyguard.*
        if (hookVivoPinClass(classLoader, "com.android.keyguard.VivoPinView")) hookedVivoClasses++
        if (hookVivoPinClass(classLoader, "com.android.keyguard.VivoPinViewComplex")) hookedVivoClasses++
        if (hookedVivoClasses == 0) {
            module.log(Log.WARN, TAG, "No Vivo PIN classes matched on this ROM; relying on AOSP fallback")
        }
        hookAospPinClass(classLoader)
    }

    fun cleanupForHotReload() {
        tornDown = true
        stopAutoShuffleTimer()
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_RANDOM_PIN_SHUFFLE_ON_WRONG ||
            key == HookPreferences.KEY_RANDOM_PIN_AUTO_SHUFFLE ||
            key == HookPreferences.KEY_RANDOM_PIN_AUTO_SHUFFLE_MS
        ) {
            val wasEnabled = enabled
            reloadConfig()
            mainHandler.post {
                if (wasEnabled != enabled) {
                    applyLiveToggleState()
                }
                if (!enabled || !autoShuffleEnabled) {
                    stopAutoShuffleTimer()
                } else {
                    val v = activeVivoPinViewRef?.get()
                    val kf = activeVivoKeyFields
                    if (v != null && kf != null && v.isAttachedToWindow && v.isShown) {
                        scheduleAutoShuffleForVivo(v, kf, activeVivoIsOnResumeField)
                    }
                }
            }
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            shuffleOnWrongPin = false
            autoShuffleEnabled = false
            autoShuffleMs = 2000
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        shuffleOnWrongPin = runCatching {
            prefs.getBoolean(HookPreferences.KEY_RANDOM_PIN_SHUFFLE_ON_WRONG, false)
        }.getOrDefault(false)
        autoShuffleEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_RANDOM_PIN_AUTO_SHUFFLE, false)
        }.getOrDefault(false)
        autoShuffleMs = runCatching {
            val raw = prefs.getInt(HookPreferences.KEY_RANDOM_PIN_AUTO_SHUFFLE_MS, 2000)
            ((raw + 250) / 500 * 500).coerceIn(1000, 3000)
        }.getOrDefault(2000)
    }

    private fun scheduleAutoShuffleForVivo(pinView: View, keyFields: Array<Field>, isOnResumeField: Field?) {
        mainHandler.removeCallbacks(autoShuffleRunnable)
        activeVivoPinViewRef = WeakReference(pinView)
        activeVivoKeyFields = keyFields
        activeVivoIsOnResumeField = isOnResumeField
        activeAospPinViewRef = null
        if (!tornDown && enabled && autoShuffleEnabled) {
            mainHandler.postDelayed(autoShuffleRunnable, autoShuffleMs.toLong().coerceIn(1000L, 3000L))
        }
    }

    private fun scheduleAutoShuffleForAosp(vg: ViewGroup) {
        mainHandler.removeCallbacks(autoShuffleRunnable)
        activeAospPinViewRef = WeakReference(vg)
        activeVivoPinViewRef = null
        activeVivoKeyFields = null
        if (!tornDown && enabled && autoShuffleEnabled) {
            mainHandler.postDelayed(autoShuffleRunnable, autoShuffleMs.toLong().coerceIn(1000L, 3000L))
        }
    }

    private fun stopAutoShuffleTimer() {
        mainHandler.removeCallbacks(autoShuffleRunnable)
        activeVivoPinViewRef = null
        activeVivoKeyFields = null
        activeVivoIsOnResumeField = null
        activeAospPinViewRef = null
    }

    @SuppressLint("PrivateApi")
    private fun resolveNumPadKeyFields(cl: ClassLoader) {
        val vivoNumPadCandidates = arrayOf(
            "com.android.keyguard.vivo.bouncer.VivoNumPadKey", // OriginOS 6 & 7
            "com.android.keyguard.VivoNumPadKey",              // OriginOS 5
        )
        for (clsName in vivoNumPadCandidates) {
            val ok = runCatching {
                val cls = Class.forName(clsName, false, cl)
                vivoNumDigitField = findField(cls, "mDigit")
                vivoNumDigitTextField = findField(cls, "mDigitText")
                vivoNumDigitField != null && vivoNumDigitTextField != null
            }.getOrDefault(false)
            if (ok) break
        }
        runCatching {
            val cls = Class.forName("com.android.keyguard.NumPadKey", false, cl)
            aospNumDigitField = findField(cls, "mDigit")
            aospNumDigitTextField = findField(cls, "mDigitText")
            aospNumKlondikeTextField = findField(cls, "mKlondikeText")
        }
    }

    @SuppressLint("PrivateApi")
    private fun hookVivoPinClass(cl: ClassLoader, className: String): Boolean {
        return runCatching {
            val cls = Class.forName(className, false, cl)
            val keyFields = Array(10) { d -> findField(cls, "mKey$d") }
            if (keyFields.any { it == null }) {
                module.log(Log.WARN, TAG, "$className missing mKey0..mKey9 fields; skipping")
                return false
            }
            val nonNullKeyFields = keyFields.map { it!! }.toTypedArray()
            val isOnResumeField = findField(cls, "mIsOnResume")

            var hooked = 0
            for (method in cls.declaredMethods) {
                when {
                    method.name == "onFinishInflate" && method.parameterCount == 0 -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val pinView = chain.thisObject as? View
                                if (pinView != null) {
                                    trackVivoPinView(pinView)
                                    captureOriginalVivoKeys(pinView, nonNullKeyFields)
                                    if (enabled) {
                                        shuffleVivoPinView(pinView, nonNullKeyFields)
                                        pinView.setTag(TAG_NEEDS_SHUFFLE, false)
                                    } else {
                                        pinView.setTag(TAG_NEEDS_SHUFFLE, true)
                                    }
                                }
                                res
                            }
                        hooked++
                    }

                    method.name == "onResume" && method.parameterCount == 1 -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val pinView = chain.thisObject as? View
                                val wasResumed = pinView != null && runCatching {
                                    isOnResumeField?.getBoolean(pinView) == true
                                }.getOrDefault(false)
                                val res = chain.proceed()
                                if (pinView != null) {
                                    trackVivoPinView(pinView)
                                    captureOriginalVivoKeys(pinView, nonNullKeyFields)
                                    if (!enabled) {
                                        restoreVivoPinView(pinView, nonNullKeyFields)
                                        pinView.setTag(TAG_NEEDS_SHUFFLE, true)
                                        stopAutoShuffleTimer()
                                    } else {
                                        if (!wasResumed || pinView.getTag(TAG_NEEDS_SHUFFLE) != false) {
                                            shuffleVivoPinView(pinView, nonNullKeyFields)
                                            pinView.setTag(TAG_NEEDS_SHUFFLE, false)
                                        }
                                        scheduleAutoShuffleForVivo(pinView, nonNullKeyFields, isOnResumeField)
                                    }
                                }
                                res
                            }
                        hooked++
                    }

                    (method.name == "onPause" || method.name == "onDetachedFromWindow") && method.parameterCount == 0 -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val pinView = chain.thisObject as? View
                                pinView?.setTag(TAG_NEEDS_SHUFFLE, true)
                                if (pinView == null || activeVivoPinViewRef?.get() === pinView) {
                                    stopAutoShuffleTimer()
                                }
                                res
                            }
                        hooked++
                    }

                    method.name.startsWith("showWrongPassword") && method.parameterCount == 0 -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val pinView = chain.thisObject as? View
                                if (pinView != null && enabled && shuffleOnWrongPin) {
                                    // Reshuffle right after the brief wrong-PIN shake starts clearing
                                    pinView.postDelayed({
                                        if (enabled && shuffleOnWrongPin && pinView.isAttachedToWindow) {
                                            shuffleVivoPinView(pinView, nonNullKeyFields)
                                        }
                                    }, 220L)
                                }
                                res
                            }
                        hooked++
                    }

                    method.name.startsWith("performNumberClick") &&
                        method.parameterCount == 1 &&
                        method.parameterTypes[0] == Int::class.javaPrimitiveType -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val pinView = chain.thisObject as? View
                                val digit = chain.getArg(0) as? Int
                                if (pinView != null && enabled && digit != null && digit in 0..9) {
                                    val targetKey = findVivoKeyForDigit(pinView, nonNullKeyFields, digit)
                                    if (targetKey != null) {
                                        targetKey.performClick()
                                        return@intercept null
                                    }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }
            module.log(Log.INFO, TAG, "Hooked $className ($hooked methods)")
            hooked > 0
        }.getOrElse { err ->
            module.log(Log.DEBUG, TAG, "$className hook skipped: ${err.message}")
            false
        }
    }

    @SuppressLint("PrivateApi")
    private fun hookAospPinClass(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.keyguard.KeyguardPINView", false, cl)
            var hooked = 0
            for (method in cls.declaredMethods) {
                if (method.name == "onFinishInflate" && method.parameterCount == 0) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val vg = chain.thisObject as? ViewGroup
                            if (vg != null) {
                                trackAospPinView(vg)
                                if (enabled) shuffleAospPinView(vg)
                            }
                            res
                        }
                    hooked++
                } else if (method.name == "startAppearAnimation" && method.parameterCount == 0) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val vg = chain.thisObject as? ViewGroup
                            if (vg != null) {
                                trackAospPinView(vg)
                                if (enabled) {
                                    shuffleAospPinView(vg)
                                    scheduleAutoShuffleForAosp(vg)
                                } else {
                                    restoreAospPinView(vg)
                                    stopAutoShuffleTimer()
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked AOSP KeyguardPINView fallback ($hooked methods)")
            }
        }
    }

    private fun extractVivoKeys(pinView: View, keyFields: Array<Field>): Array<View>? {
        val result = ArrayList<View>(10)
        for (f in keyFields) {
            val v = runCatching { f.get(pinView) as? View }.getOrNull() ?: return null
            result.add(v)
        }
        return result.toTypedArray()
    }

    /**
     * Captures each VivoNumPadKey's original `(digit, viewId)` pair once onto View tags so
     * subsequent shuffles, disables, and LSPosed Hot Reloads always map cleanly back to the
     * exact original `R.id.VivoPinkey0..9` IDs.
     */
    private fun captureOriginalVivoKeys(pinView: View, keyFields: Array<Field>): IntArray? {
        val existingTable = pinView.getTag(TAG_ORIG_ID_TABLE) as? IntArray
        if (existingTable != null && existingTable.size == 10 && existingTable.toSet().size == 10) {
            return existingTable
        }
        val keys = extractVivoKeys(pinView, keyFields) ?: return null
        val table = IntArray(10) { View.NO_ID }
        for (slot in 0..9) {
            val k = keys[slot]
            val taggedDigit = k.getTag(TAG_ORIG_DIGIT) as? Int
            val taggedId = k.getTag(TAG_ORIG_ID) as? Int
            if (taggedDigit != null && taggedDigit in 0..9 && taggedId != null && taggedId != View.NO_ID) {
                table[taggedDigit] = taggedId
            } else {
                val id = k.id
                if (id == View.NO_ID) return null
                k.setTag(TAG_ORIG_DIGIT, slot)
                k.setTag(TAG_ORIG_ID, id)
                table[slot] = id
            }
        }
        if (table.any { it == View.NO_ID } || table.toSet().size != 10) {
            return null
        }
        pinView.setTag(TAG_ORIG_ID_TABLE, table)
        return table
    }

    private fun applyVivoPermutation(pinView: View, keyFields: Array<Field>, perm: IntArray) {
        if (perm.size != 10) return
        val origIds = captureOriginalVivoKeys(pinView, keyFields) ?: return
        val keys = extractVivoKeys(pinView, keyFields) ?: return
        val digitField = vivoNumDigitField
        val textField = vivoNumDigitTextField ?: return

        // Safety invariant: verify perm is a strict bijection of 0..9 before mutating any view.
        var seenMask = 0
        for (d in perm) {
            if (d !in 0..9) return
            seenMask = seenMask or (1 shl d)
        }
        if (seenMask != 0x3FF) return

        for (slot in 0..9) {
            val key = keys[slot]
            val digit = perm[slot]
            val digitStr = digit.toString()
            key.id = origIds[digit]
            runCatching { digitField?.setInt(key, digit) }
            val tv = runCatching { textField.get(key) as? TextView }.getOrNull()
            if (tv != null && tv.text?.toString() != digitStr) {
                tv.text = digitStr
            }
            key.contentDescription = digitStr
        }
    }

    private fun shuffleVivoPinView(pinView: View, keyFields: Array<Field>) {
        val perm = IntArray(10) { it }
        // Fisher-Yates with SecureRandom; re-roll once if it accidentally matches identity order
        for (attempt in 0 until 3) {
            for (i in 9 downTo 1) {
                val j = secureRandom.nextInt(i + 1)
                val tmp = perm[i]
                perm[i] = perm[j]
                perm[j] = tmp
            }
            if (!perm.contentEquals(IDENTITY_ORDER)) break
        }
        applyVivoPermutation(pinView, keyFields, perm)
    }

    private fun restoreVivoPinView(pinView: View, keyFields: Array<Field>) {
        applyVivoPermutation(pinView, keyFields, IDENTITY_ORDER)
    }

    private fun findVivoKeyForDigit(pinView: View, keyFields: Array<Field>, digit: Int): View? {
        val origIds = captureOriginalVivoKeys(pinView, keyFields) ?: return null
        val targetId = origIds[digit]
        val keys = extractVivoKeys(pinView, keyFields) ?: return null
        return keys.firstOrNull { it.id == targetId }
    }

    private fun collectAospNumPadKeys(root: ViewGroup): List<View> {
        val out = ArrayList<View>(10)
        fun walk(vg: ViewGroup) {
            for (i in 0 until vg.childCount) {
                val c = vg.getChildAt(i)
                if (c.javaClass.name == "com.android.keyguard.NumPadKey") {
                    out.add(c)
                } else if (c is ViewGroup) {
                    walk(c)
                }
            }
        }
        walk(root)
        return out
    }

    private fun applyAospPermutation(root: ViewGroup, perm: IntArray) {
        val digitField = aospNumDigitField ?: return
        val textField = aospNumDigitTextField ?: return
        val keys = collectAospNumPadKeys(root)
        if (keys.size != 10) return
        for (i in keys.indices) {
            val k = keys[i]
            if (k.getTag(TAG_ORIG_DIGIT) == null) {
                val d = runCatching { digitField.getInt(k) }.getOrDefault(-1)
                if (d in 0..9) k.setTag(TAG_ORIG_DIGIT, d)
            }
        }
        val ordered = keys.sortedBy { (it.getTag(TAG_ORIG_DIGIT) as? Int) ?: 99 }
        if (ordered.size != 10) return
        val klondikeField = aospNumKlondikeTextField
        for (slot in 0..9) {
            val k = ordered[slot]
            val digit = perm[slot]
            val digitStr = digit.toString()
            runCatching { digitField.setInt(k, digit) }
            runCatching { (textField.get(k) as? TextView)?.text = digitStr }
            runCatching { (klondikeField?.get(k) as? TextView)?.visibility = View.GONE }
            k.contentDescription = digitStr
        }
    }

    private fun shuffleAospPinView(root: ViewGroup) {
        val perm = IntArray(10) { it }
        for (i in 9 downTo 1) {
            val j = secureRandom.nextInt(i + 1)
            val tmp = perm[i]
            perm[i] = perm[j]
            perm[j] = tmp
        }
        applyAospPermutation(root, perm)
    }

    private fun restoreAospPinView(root: ViewGroup) {
        applyAospPermutation(root, IDENTITY_ORDER)
    }

    private fun applyLiveToggleState() {
        val vivoSnapshot = synchronized(trackedVivoPinViews) {
            trackedVivoPinViews.removeAll { it.get() == null }
            trackedVivoPinViews.mapNotNull { it.get() }
        }
        for (pinView in vivoSnapshot) {
            val cls = pinView.javaClass
            val fields = Array(10) { d -> findField(cls, "mKey$d") }
            if (fields.any { it == null }) continue
            val nonNull = fields.map { it!! }.toTypedArray()
            if (enabled) {
                shuffleVivoPinView(pinView, nonNull)
                pinView.setTag(TAG_NEEDS_SHUFFLE, false)
            } else {
                restoreVivoPinView(pinView, nonNull)
                pinView.setTag(TAG_NEEDS_SHUFFLE, true)
            }
        }
        val aospSnapshot = synchronized(trackedAospPinViews) {
            trackedAospPinViews.removeAll { it.get() == null }
            trackedAospPinViews.mapNotNull { it.get() }
        }
        for (vg in aospSnapshot) {
            if (enabled) shuffleAospPinView(vg) else restoreAospPinView(vg)
        }
    }

    private fun trackVivoPinView(view: View) {
        synchronized(trackedVivoPinViews) {
            trackedVivoPinViews.removeAll { it.get() == null }
            if (trackedVivoPinViews.none { it.get() === view }) {
                trackedVivoPinViews.add(WeakReference(view))
            }
        }
    }

    private fun trackAospPinView(vg: ViewGroup) {
        synchronized(trackedAospPinViews) {
            trackedAospPinViews.removeAll { it.get() == null }
            if (trackedAospPinViews.none { it.get() === vg }) {
                trackedAospPinViews.add(WeakReference(vg))
            }
        }
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/RandomPinPad"
        private const val TAG_ORIG_DIGIT = 0x5A1C3D01
        private const val TAG_ORIG_ID = 0x5A1C3D02
        private const val TAG_ORIG_ID_TABLE = 0x5A1C3D03
        private const val TAG_NEEDS_SHUFFLE = 0x5A1C3D04
        private val IDENTITY_ORDER = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9)
    }
}
