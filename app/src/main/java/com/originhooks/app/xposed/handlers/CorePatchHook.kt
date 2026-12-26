package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.Signature
import android.content.res.AssetManager
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

/**
 * Clean-room MIT Package Signature & Installation Patch for OriginOS 5 (API 35) & OriginOS 6 (API 36)
 * running in `system_server` (`system` scope).
 *
 * Derived directly from AOSP Android 15/16 `services.jar` and `framework.jar`:
 * - All 10 sub-options are gated by the master switch and live-reloaded via RemotePreferences.
 * - Scoped ThreadLocal guards ensure signature-comparison bypasses NEVER leak into runtime
 *   Android permission/UID checks outside package installation & reconciliation.
 */
@SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedPrivateApi")
class CorePatchHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_CORE_PATCH)

    @Volatile private var enabled: Boolean = false
    @Volatile private var bypassDowngrade: Boolean = true
    @Volatile private var bypassVerification: Boolean = true
    @Volatile private var bypassDigest: Boolean = true
    @Volatile private var bypassExactSig: Boolean = false
    @Volatile private var usePrevSig: Boolean = false
    @Volatile private var bypassSharedUser: Boolean = false
    @Volatile private var bypassMinSdk: Boolean = false
    @Volatile private var bypassArscAlign: Boolean = false
    @Volatile private var disableVerifier: Boolean = true
    @Volatile private var disableDevVerif: Boolean = false
    @Volatile private var allowHiddenApiSysApp: Boolean = false
    @Volatile private var disableVivoAdbRestrict: Boolean = false
    @Volatile private var bypassVivoBlocklist: Boolean = true

    fun install(cl: ClassLoader) {
        activeInstance = this
        reloadConfig()

        var hookCount = 0
        hookCount += hookDowngrade(cl)
        hookCount += hookApkVerification(cl)
        hookCount += hookDigestAndSharedUser(cl)
        hookCount += hookExactSplitSignature(cl)
        hookCount += hookUsePreviousSignatures(cl)
        hookCount += hookMinSdk(cl)
        hookCount += hookArscAlignment()
        hookCount += hookVerificationAgent(cl)
        hookCount += hookHiddenApiForSystemApps()
        hookCount += hookOriginOsRestrictions(cl)

        module.log(
            Log.INFO,
            TAG,
            "Installed CorePatchHook in system_server (hooks=$hookCount, enabled=$enabled)",
        )
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != enabledKey &&
            !key.startsWith(HookPreferences.CORE_PATCH_KEY_PREFIX)
        ) {
            return
        }
        reloadConfig()
    }

    fun cleanupForHotReload() {
        enabled = false
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        bypassDowngrade = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_DOWNGRADE, true)
        }.getOrDefault(true)
        bypassVerification = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_VERIFICATION, true)
        }.getOrDefault(true)
        bypassDigest = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_DIGEST, true)
        }.getOrDefault(true)
        bypassExactSig = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_EXACT_SIG, false)
        }.getOrDefault(false)
        usePrevSig = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_USE_PREV_SIG, false)
        }.getOrDefault(false)
        bypassSharedUser = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_SHARED_USER, false)
        }.getOrDefault(false)
        bypassMinSdk = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_MIN_SDK, false)
        }.getOrDefault(false)
        bypassArscAlign = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_ARSC_ALIGN, false)
        }.getOrDefault(false)
        disableVerifier = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_DISABLE_VERIFIER, true)
        }.getOrDefault(true)
        disableDevVerif = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_DISABLE_DEV_VERIF, false)
        }.getOrDefault(false)
        allowHiddenApiSysApp = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_HIDDEN_API_SYSAPP, false)
        }.getOrDefault(false)
        disableVivoAdbRestrict = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_DISABLE_ADB_RESTRICT, false)
        }.getOrDefault(false)
        bypassVivoBlocklist = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CP_BYPASS_BLOCKLIST, true)
        }.getOrDefault(true)
    }

    // ---- 1. Bypass Downgrade ----

    private fun hookDowngrade(cl: ClassLoader): Int {
        val pmsUtilsCls = loadClass(cl, CLASS_PMS_UTILS) ?: return 0
        var count = 0
        pmsUtilsCls.declaredMethods
            .filter { it.name == "checkDowngrade" }
            .forEach { method ->
                if (hookOnce(method)) {
                    runCatching {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val inst = activeInstance
                                if (inst != null && inst.enabled && inst.bypassDowngrade) {
                                    return@intercept null
                                }
                                chain.proceed()
                            }
                        count++
                    }
                }
            }
        pmsUtilsCls.declaredMethods
            .filter { it.name == "isDowngradePermitted" }
            .forEach { method ->
                if (hookOnce(method)) {
                    runCatching {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val inst = activeInstance
                                if (inst != null && inst.enabled && inst.bypassDowngrade) {
                                    return@intercept true
                                }
                                chain.proceed()
                            }
                        count++
                    }
                }
            }
        return count
    }

    // ---- 2. Bypass APK Signature Verification ----

    private fun hookApkVerification(cl: ClassLoader): Int {
        var count = 0

        loadClass(cl, CLASS_APK_SIG_VERIFIER)?.let { verifierCls ->
            verifierCls.declaredMethods
                .filter { it.name == "getMinimumSignatureSchemeVersionForTargetSdk" }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassVerification) {
                                        return@intercept 1
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }

            verifierCls.declaredMethods
                .filter {
                    it.name == "verifySignaturesInternal" &&
                        it.parameterCount >= 4 &&
                        it.parameterTypes[3] == Boolean::class.javaPrimitiveType
                }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassVerification) {
                                        val args = chain.args.toTypedArray()
                                        args[3] = false
                                        return@intercept chain.proceed(args)
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }
        }

        loadClass(cl, CLASS_APK_SIGNING_BLOCK_UTILS)?.let { blockCls ->
            blockCls.declaredMethods
                .filter { it.name == "verifyIntegrity" }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassVerification) {
                                        return@intercept null
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }
        }

        loadClass(cl, CLASS_STRICT_JAR_VERIFIER)?.let { jarCls ->
            jarCls.declaredMethods
                .filter { it.name == "verifyMessageDigest" }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassVerification) {
                                        return@intercept true
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }
        }

        loadClass(cl, CLASS_SCAN_PKG_UTILS)?.let { scanCls ->
            scanCls.declaredMethods
                .filter { it.name == "assertMinSignatureSchemeIsValid" }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassVerification) {
                                        return@intercept null
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }
        }

        return count
    }

    // ---- 3 & 6. Bypass Digest Mismatch & Shared User Verification ----

    private fun hookDigestAndSharedUser(cl: ClassLoader): Int {
        var count = 0

        loadClass(cl, CLASS_PMS_UTILS)?.let { pmsUtilsCls ->
            pmsUtilsCls.declaredMethods
                .filter { it.name == "verifySignatures" }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst == null || !inst.enabled ||
                                        (!inst.bypassDigest && !inst.bypassSharedUser)
                                    ) {
                                        return@intercept chain.proceed()
                                    }
                                    pushScope(inVerifyOrReconcile)
                                    try {
                                        chain.proceed()
                                    } catch (t: Throwable) {
                                        val errCode = extractPmsExceptionError(t)
                                        if (errCode == ERR_UPDATE_INCOMPATIBLE && inst.bypassDigest) {
                                            false
                                        } else if (errCode == ERR_SHARED_USER_INCOMPATIBLE && inst.bypassSharedUser) {
                                            false
                                        } else {
                                            throw t
                                        }
                                    } finally {
                                        popScope(inVerifyOrReconcile)
                                    }
                                }
                            count++
                        }
                    }
                }

            pmsUtilsCls.declaredMethods
                .filter { it.name == "compareSignatures" }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassDigest &&
                                        isInScope(inVerifyOrReconcile)
                                    ) {
                                        return@intercept 0
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }

            pmsUtilsCls.declaredMethods
                .filter { it.name == "canJoinSharedUserId" }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassSharedUser) {
                                        return@intercept true
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }
        }

        val sdCls = loadClass(cl, CLASS_SIGNING_DETAILS)
        if (sdCls != null) {
            sdCls.declaredMethods
                .filter {
                    (it.name == "checkCapability" || it.name == "checkCapabilityRecover") &&
                        it.parameterCount == 2 &&
                        it.parameterTypes[0] == sdCls &&
                        it.parameterTypes[1] == Int::class.javaPrimitiveType
                }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && isInScope(inVerifyOrReconcile)) {
                                        val capFlags = (chain.getArg(1) as? Int) ?: 0
                                        // Never bypass CertCapabilities.PERMISSION (4), which gates platform-signed privileges
                                        if (capFlags != CERT_CAP_PERMISSION) {
                                            if ((capFlags == CERT_CAP_INSTALLED_DATA || capFlags == CERT_CAP_ROLLBACK) &&
                                                inst.bypassDigest
                                            ) {
                                                return@intercept true
                                            }
                                            if (capFlags == CERT_CAP_SHARED_USER_ID && inst.bypassSharedUser) {
                                                return@intercept true
                                            }
                                        }
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }

            sdCls.declaredMethods
                .filter { it.name == "hasCommonAncestor" && it.parameterCount == 1 }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassSharedUser &&
                                        isInScope(inVerifyOrReconcile)
                                    ) {
                                        return@intercept true
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }

            sdCls.declaredMethods
                .filter { it.name == "mergeLineageWith" && it.parameterCount >= 1 }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst == null || !inst.enabled || !inst.bypassSharedUser ||
                                        !isInScope(inReconcile)
                                    ) {
                                        return@intercept chain.proceed()
                                    }
                                    try {
                                        chain.proceed()
                                    } catch (_: IllegalArgumentException) {
                                        chain.thisObject
                                    }
                                }
                            count++
                        }
                    }
                }
        }

        loadClass(cl, CLASS_KEYSET_MANAGER)?.let { ksmsCls ->
            ksmsCls.declaredMethods
                .filter { it.name == "checkUpgradeKeySetLocked" }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassDigest) {
                                        return@intercept true
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }
        }

        return count
    }

    // ---- 4. Bypass Exact Signature Match for Split APKs ----

    private fun hookExactSplitSignature(cl: ClassLoader): Int {
        var count = 0

        loadClass(cl, CLASS_FW_PARSING_UTILS)?.let { fwParseCls ->
            fwParseCls.declaredMethods
                .filter { it.name == "getSigningDetails" && it.parameterCount >= 6 }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst == null || !inst.enabled ||
                                        (!inst.bypassVerification && !inst.bypassExactSig)
                                    ) {
                                        return@intercept chain.proceed()
                                    }
                                    pushScope(inGetSigningDetails)
                                    try {
                                        if (inst.bypassVerification &&
                                            method.parameterTypes[2] == Boolean::class.javaPrimitiveType
                                        ) {
                                            val args = chain.args.toTypedArray()
                                            args[2] = true
                                            chain.proceed(args)
                                        } else {
                                            chain.proceed()
                                        }
                                    } finally {
                                        popScope(inGetSigningDetails)
                                    }
                                }
                            count++
                        }
                    }
                }
        }

        loadClass(cl, CLASS_SIGNING_DETAILS)?.declaredMethods
            ?.filter { it.name == "signaturesMatchExactly" && it.parameterCount == 1 }
            ?.forEach { method ->
                if (hookOnce(method)) {
                    runCatching {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val inst = activeInstance
                                if (inst != null && inst.enabled && inst.bypassExactSig &&
                                    isInScope(inGetSigningDetails)
                                ) {
                                    return@intercept true
                                }
                                chain.proceed()
                            }
                        count++
                    }
                }
            }

        Signature::class.java.declaredMethods
            .filter { it.name == "areExactMatch" && it.parameterCount == 2 }
            .forEach { method ->
                if (hookOnce(method)) {
                    runCatching {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val inst = activeInstance
                                if (inst != null && inst.enabled && inst.bypassExactSig &&
                                    isInScope(inGetSigningDetails)
                                ) {
                                    return@intercept true
                                }
                                chain.proceed()
                            }
                        count++
                    }
                }
            }

        return count
    }

    // ---- 5. Use Previous Installed App Signatures on Replacement ----

    private fun hookUsePreviousSignatures(cl: ClassLoader): Int {
        val reconcileCls = loadClass(cl, CLASS_RECONCILE_UTILS) ?: return 0
        val sdCls = loadClass(cl, CLASS_SIGNING_DETAILS)
        val sdUnknown = runCatching { sdCls?.getField("UNKNOWN")?.get(null) }.getOrNull()
        var count = 0
        reconcileCls.declaredMethods
            .filter { it.name == "reconcilePackages" && it.parameterCount >= 2 }
            .forEach { method ->
                if (hookOnce(method)) {
                    runCatching {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val inst = activeInstance
                                if (inst == null || !inst.enabled) {
                                    return@intercept chain.proceed()
                                }
                                if (inst.usePrevSig && sdCls != null) {
                                    val requests = chain.getArg(0) as? Iterable<*>
                                    val allPackages = chain.getArg(1) as? Map<*, *>
                                    if (requests != null) {
                                        inst.applyPreviousSignaturesToRequests(requests, allPackages, sdCls, sdUnknown)
                                    }
                                }
                                if (inst.bypassSharedUser) {
                                    pushScope(inReconcile)
                                    try {
                                        chain.proceed()
                                    } finally {
                                        popScope(inReconcile)
                                    }
                                } else {
                                    chain.proceed()
                                }
                            }
                        count++
                    }
                }
            }
        return count
    }

    private fun applyPreviousSignaturesToRequests(
        requests: Iterable<*>,
        allPackages: Map<*, *>?,
        sdCls: Class<*>,
        sdUnknown: Any?,
    ) {
        for (req in requests) {
            if (req == null) continue
            runCatching {
                val reqCls = req.javaClass
                val isReplace = invokeNoArg(reqCls, req, "isInstallReplace") as? Boolean ?: false
                if (!isReplace) return@runCatching
                val parsedPkg = invokeNoArg(reqCls, req, "getParsedPackage") ?: return@runCatching
                val pkgName = invokeNoArg(parsedPkg.javaClass, parsedPkg, "getPackageName") as? String
                val existingPkg = if (pkgName != null) allPackages?.get(pkgName) else null
                val origPs = invokeNoArg(reqCls, req, "getOriginalPackageSetting")
                val disabledPs = invokeNoArg(reqCls, req, "getDisabledPackageSetting")
                val scannedPs = invokeNoArg(reqCls, req, "getScannedPackageSetting")

                val oldSd = extractValidSigningDetails(existingPkg, sdCls, sdUnknown)
                    ?: extractValidSigningDetails(origPs, sdCls, sdUnknown)
                    ?: extractValidSigningDetails(disabledPs, sdCls, sdUnknown)
                    ?: extractValidSigningDetails(scannedPs, sdCls, sdUnknown)
                    ?: return@runCatching

                val setSd = parsedPkg.javaClass.methods.firstOrNull {
                    it.name == "setSigningDetails" &&
                        it.parameterCount == 1 &&
                        it.parameterTypes[0] == sdCls
                }
                setSd?.invoke(parsedPkg, oldSd)
            }
        }
    }

    private fun extractValidSigningDetails(holder: Any?, sdCls: Class<*>, sdUnknown: Any?): Any? {
        if (holder == null) return null
        val sd = invokeNoArg(holder.javaClass, holder, "getSigningDetails") ?: return null
        if (!sdCls.isInstance(sd)) return null
        if (sdUnknown != null && sd == sdUnknown) return null
        val hasSigs = invokeNoArg(sdCls, sd, "hasSignatures") as? Boolean ?: false
        return if (hasSigs) sd else null
    }

    // ---- 7. Bypass minSdkVersion Check ----

    private fun hookMinSdk(cl: ClassLoader): Int {
        val fwParseCls = loadClass(cl, CLASS_FW_PARSING_UTILS) ?: return 0
        var count = 0
        fwParseCls.declaredMethods
            .filter { it.name == "computeMinSdkVersion" && it.parameterCount == 5 }
            .forEach { method ->
                if (hookOnce(method)) {
                    runCatching {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val inst = activeInstance
                                if (inst != null && inst.enabled && inst.bypassMinSdk) {
                                    val minVers = (chain.getArg(0) as? Int) ?: 1
                                    val minCode = chain.getArg(1) as? String
                                    val platformSdk = (chain.getArg(2) as? Int) ?: 35
                                    val parseInput = chain.getArg(4)
                                    val res = chain.proceed()
                                    if (res != null && isParseResultError(res) && parseInput != null) {
                                        val clamped = if (minCode == null) {
                                            minOf(minVers, platformSdk).coerceAtLeast(1)
                                        } else {
                                            platformSdk
                                        }
                                        val okRes = invokeParseInputSuccess(parseInput, clamped)
                                        if (okRes != null) return@intercept okRes
                                    }
                                    return@intercept res
                                }
                                chain.proceed()
                            }
                        count++
                    }
                }
            }
        return count
    }

    // ---- 8. Bypass resources.arsc Alignment Restriction ----

    private fun hookArscAlignment(): Int {
        val method = runCatching {
            AssetManager::class.java.getDeclaredMethod("containsAllocatedTable")
        }.getOrNull() ?: return 0
        if (!hookOnce(method)) return 0
        return runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    if (inst != null && inst.enabled && inst.bypassArscAlign) {
                        return@intercept false
                    }
                    chain.proceed()
                }
            1
        }.getOrDefault(0)
    }

    // ---- 9. Disable Package Verification Agent (Play Protect) & Android 16 Developer Verification ----

    private fun hookVerificationAgent(cl: ClassLoader): Int {
        var count = 0
        loadClass(cl, CLASS_VERIFYING_SESSION)?.let { verifCls ->
            verifCls.declaredMethods
                .filter { it.name == "isVerificationEnabled" }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.disableVerifier) {
                                        return@intercept false
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }

            verifCls.declaredMethods
                .filter {
                    it.name.contains("DeveloperVerification", ignoreCase = true) &&
                        it.returnType == Boolean::class.javaPrimitiveType
                }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.disableDevVerif) {
                                        return@intercept false
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }
        }

        // Forward-compatible Android 16 QPR / 17 DeveloperVerificationController (silent if absent on OS 5/6)
        loadClass(cl, CLASS_DEV_VERIF_CONTROLLER)?.let { devCls ->
            devCls.declaredMethods
                .filter {
                    it.name.startsWith("is") &&
                        it.name.contains("Enabled", ignoreCase = true) &&
                        it.returnType == Boolean::class.javaPrimitiveType
                }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.disableDevVerif) {
                                        return@intercept false
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }
        }
        return count
    }

    // ---- 10. Allow Hidden APIs for Modified System Apps ----

    private fun hookHiddenApiForSystemApps(): Int {
        val method = runCatching {
            ApplicationInfo::class.java.getDeclaredMethod("isAllowedToUseHiddenApis")
        }.getOrNull() ?: return 0
        if (!hookOnce(method)) return 0
        return runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    val self = chain.thisObject as? ApplicationInfo
                    if (inst != null && inst.enabled && inst.allowHiddenApiSysApp && self != null) {
                        val isSys = (self.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                            (self.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                        if (isSys) {
                            return@intercept true
                        }
                    }
                    chain.proceed()
                }
            1
        }.getOrDefault(0)
    }

    // ---- 12 & 13. OriginOS ADB Install/Uninstall Restrictions & Install Blocklist / CoreAppsGuard ----

    private fun hookOriginOsRestrictions(cl: ClassLoader): Int {
        var count = 0

        loadClass(cl, CLASS_VIVO_PMS_IMPL)?.let { vivoPmsCls ->
            vivoPmsCls.declaredMethods
                .filter { it.name == "isNeedVerifyAdbInstall" || it.name == "isAdbUnInstallNeedVerify" }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.disableVivoAdbRestrict) {
                                        return@intercept false
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }

            vivoPmsCls.declaredMethods
                .filter { it.name == "checkInstallingApkIsShouldBeForbid" }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassVivoBlocklist) {
                                        return@intercept null
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }

            vivoPmsCls.declaredMethods
                .filter {
                    it.name == "interceptPackageInstallWithBlackList" ||
                        it.name == "interceptInstallWithVivoCustomWhiteBlackList"
                }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassVivoBlocklist) {
                                        return@intercept false
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }
        }

        loadClass(cl, CLASS_VIVO_CORE_APPS_GUARD)?.let { guardCls ->
            guardCls.declaredMethods
                .filter {
                    it.name == "interceptPackageInstall" ||
                        it.name == "interceptPackageInstallForAuthority"
                }
                .forEach { method ->
                    if (hookOnce(method)) {
                        runCatching {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val inst = activeInstance
                                    if (inst != null && inst.enabled && inst.bypassVivoBlocklist) {
                                        return@intercept false
                                    }
                                    chain.proceed()
                                }
                            count++
                        }
                    }
                }
        }

        return count
    }

    // ---- Reflection & ThreadLocal Helpers ----

    private fun loadClass(cl: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, cl) }.getOrNull()

    private fun hookOnce(method: Method): Boolean {
        method.isAccessible = true
        return hookedMethods.add(method)
    }

    private fun invokeNoArg(cls: Class<*>, target: Any, name: String): Any? =
        runCatching {
            cls.methods.firstOrNull { it.name == name && it.parameterCount == 0 }?.invoke(target)
        }.getOrNull()

    private fun extractPmsExceptionError(t: Throwable): Int {
        var cur: Throwable? = t
        while (cur != null) {
            val err = runCatching {
                val f = cur.javaClass.getField("error")
                if (f.type == Int::class.javaPrimitiveType) f.getInt(cur) else null
            }.getOrNull()
            if (err != null) return err
            cur = cur.cause
        }
        return 0
    }

    private fun isParseResultError(parseResult: Any): Boolean =
        runCatching {
            val m = parseResult.javaClass.methods.firstOrNull { it.name == "isError" && it.parameterCount == 0 }
            (m?.invoke(parseResult) as? Boolean) == true
        }.getOrDefault(false)

    private fun invokeParseInputSuccess(parseInput: Any, value: Any): Any? =
        runCatching {
            val m = parseInput.javaClass.methods.firstOrNull { it.name == "success" && it.parameterCount == 1 }
            m?.invoke(parseInput, value)
        }.getOrNull()

    private fun pushScope(tl: ThreadLocal<Int>) {
        tl.set((tl.get() ?: 0) + 1)
    }

    private fun popScope(tl: ThreadLocal<Int>) {
        val next = (tl.get() ?: 0) - 1
        if (next <= 0) tl.remove() else tl.set(next)
    }

    private fun isInScope(tl: ThreadLocal<Int>): Boolean = (tl.get() ?: 0) > 0

    companion object {
        private const val TAG = "OriginHooks/CorePatch"

        private const val CLASS_PMS_UTILS = "com.android.server.pm.PackageManagerServiceUtils"
        private const val CLASS_RECONCILE_UTILS = "com.android.server.pm.ReconcilePackageUtils"
        private const val CLASS_SCAN_PKG_UTILS = "com.android.server.pm.ScanPackageUtils"
        private const val CLASS_KEYSET_MANAGER = "com.android.server.pm.KeySetManagerService"
        private const val CLASS_VERIFYING_SESSION = "com.android.server.pm.VerifyingSession"
        private const val CLASS_DEV_VERIF_CONTROLLER = "com.android.server.pm.DeveloperVerificationController"
        private const val CLASS_APK_SIG_VERIFIER = "android.util.apk.ApkSignatureVerifier"
        private const val CLASS_APK_SIGNING_BLOCK_UTILS = "android.util.apk.ApkSigningBlockUtils"
        private const val CLASS_STRICT_JAR_VERIFIER = "android.util.jar.StrictJarVerifier"
        private const val CLASS_FW_PARSING_UTILS = "android.content.pm.parsing.FrameworkParsingPackageUtils"
        private const val CLASS_SIGNING_DETAILS = "android.content.pm.SigningDetails"
        private const val CLASS_VIVO_PMS_IMPL = "com.android.server.pm.VivoPmsImpl"
        private const val CLASS_VIVO_CORE_APPS_GUARD = "com.android.server.pm.VivoCoreAppsGuard"

        private const val ERR_UPDATE_INCOMPATIBLE = -7
        private const val ERR_SHARED_USER_INCOMPATIBLE = -8

        private const val CERT_CAP_INSTALLED_DATA = 1
        private const val CERT_CAP_SHARED_USER_ID = 2
        private const val CERT_CAP_PERMISSION = 4
        private const val CERT_CAP_ROLLBACK = 8

        private val inVerifyOrReconcile = ThreadLocal<Int>()
        private val inReconcile = ThreadLocal<Int>()
        private val inGetSigningDetails = ThreadLocal<Int>()

        @Volatile private var activeInstance: CorePatchHook? = null
        private val hookedMethods: MutableSet<Method> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    }
}
