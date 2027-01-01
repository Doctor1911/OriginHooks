package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Application
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.res.AssetManager
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.security.MessageDigest
import java.security.cert.Certificate
import java.util.Collections
import java.util.WeakHashMap

/**
 * Clean-room MIT Package Signature & Installation Patch for OriginOS 5 / 6 / 7 (API 35–37)
 * running in `system_server` (`system` scope).
 *
 * Derived directly from AOSP Android 15–17 (Apache 2.0) `services.jar` / `framework.jar` and
 * OriginOS `vivo-services.jar`, with `ExceptionMode.PROTECTIVE`, live RemotePreferences reload,
 * and clean LSPosed Hot Reload teardown:
 * - `ApkSignatureVerifier`: `getMinimumSignatureSchemeVersionForTargetSdk` -> 0 and
 *   `verifyV1Signature` `-103` (`INSTALL_PARSE_FAILED_NO_CERTIFICATES`) recovery using installed
 *   app certs, `StrictJarFile` manifest certs, or OriginHooks' own test fallback cert.
 * - `ApkSigningBlockUtils`: `parseVerityDigestAndVerifySourceLength` &
 *   `verifyIntegrityForVerityBasedAlgorithm`.
 * - `StrictJarVerifier`: `verifyMessageDigest`, `verify`, rollback-protection toggle in ctor,
 *   and `verifyBytes` PKCS7 signer chain extraction.
 * - `MessageDigest.isEqual`: fast-path APK/PM-scoped bypass so system TLS/Keystore stay untouched.
 * - `SigningDetails`: `checkCapability`, `checkCapabilityRecover` (never bypassing `PERMISSION=4`
 *   or `AUTH=16`), `hasCommonAncestor` (inside `verifySignatures`), and `signaturesMatchExactly`.
 * - `PackageManagerServiceUtils`: deoptimized `verifySignatures`, `checkDowngrade`,
 *   `isDowngradePermitted`, and deoptimized `canJoinSharedUserId`.
 * - `KeySetManagerService` & `InstallPackageHelper`: `shouldCheckUpgradeKeySetLocked` /
 *   `checkUpgradeKeySetLocked` + `doesSignatureMatchForPermissions` so AndroidX/custom permissions
 *   (e.g. `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`) never fail with `-112`.
 * - `ReconcilePackageUtils` & `SharedUserSetting`: deoptimized `reconcilePackages` with optional
 *   previous-signature preservation and non-system shared-UID signature reconciliation.
 * - `ScanPackageUtils`, `FrameworkParsingPackageUtils`, `AssetManager`, `VerifyingSession`,
 *   `PackageInstallerSession`, `DeveloperVerifierController`, `ApplicationInfo`, and
 *   OriginOS `VivoPmsImpl` / `VivoCoreAppsGuard`.
 */
@SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi")
class CorePatchHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_CORE_PATCH)

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var prefsLoaded: Boolean = false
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
        cleanedUp = false
        activeInstance = this
        reloadConfig()

        var hookCount = 0
        hookCount += hookApkSignatureVerifier(cl)
        hookCount += hookApkSigningBlockUtils(cl)
        hookCount += hookStrictJarVerifier(cl)
        hookCount += hookMessageDigest()
        hookCount += hookSigningDetails(cl)
        hookCount += hookPackageManagerServiceUtils(cl)
        hookCount += hookKeySetManagerService(cl)
        hookCount += hookInstallPackageHelper(cl)
        hookCount += hookReconcilePackageUtils(cl)
        hookCount += hookSharedUserSetting(cl)
        hookCount += hookScanPackageUtils(cl)
        hookCount += hookFrameworkParsingPackageUtils(cl)
        hookCount += hookAssetManager(cl)
        hookCount += hookVerifyingSessionAndDevVerif(cl)
        hookCount += hookApplicationInfo()
        hookCount += hookOriginOsRestrictions(cl)

        val deoptCount = deoptimizeCriticalCallers(cl)

        module.log(
            Log.INFO,
            TAG,
            "Installed CorePatchHook in system_server " +
                "(hooks=$hookCount, deopt=$deoptCount, enabled=$enabled, prefsLoaded=$prefsLoaded)",
        )
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != enabledKey &&
            !key.startsWith(HookPreferences.CORE_PATCH_KEY_PREFIX)
        ) {
            return
        }
        reloadConfig()
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        prefsLoaded = false
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    private fun reloadConfig() {
        if (cleanedUp) return
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        prefsLoaded = true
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

    // ---- 1. ApkSignatureVerifier (AOSP Apache 2.0) ----

    private fun hookApkSignatureVerifier(cl: ClassLoader): Int {
        val verifierCls = loadClass(cl, CLASS_APK_SIG_VERIFIER) ?: return 0
        var count = 0

        verifierCls.declaredMethods
            .filter {
                it.name == "getMinimumSignatureSchemeVersionForTargetSdk" &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassVerification) {
                            0
                        } else {
                            chain.proceed()
                        }
                    }
                ) {
                    count++
                }
            }

        val sdCls = loadClass(cl, CLASS_SIGNING_DETAILS)
        val sdCtor = sdCls?.declaredConstructors?.firstOrNull { c ->
            c.parameterCount == 2 &&
                c.parameterTypes[0].componentType == Signature::class.java &&
                c.parameterTypes[1] == Int::class.javaPrimitiveType
        }?.apply { isAccessible = true }

        val ppeCls = loadClass(cl, CLASS_PACKAGE_PARSER_EXCEPTION)
        val ppeErrorField = runCatching {
            ppeCls?.getDeclaredField("error")?.apply { isAccessible = true }
        }.getOrNull()

        val strictJarFileCls = loadClass(cl, CLASS_STRICT_JAR_FILE)
        val strictJarFileCtor = runCatching {
            strictJarFileCls?.getDeclaredConstructor(
                String::class.java,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            )?.apply { isAccessible = true }
        }.getOrNull()
        val findEntryMethod = strictJarFileCls?.declaredMethods?.firstOrNull { m ->
            m.name == "findEntry" && m.parameterCount == 1 && m.parameterTypes[0] == String::class.java
        }?.apply { isAccessible = true }
        val closeMethod = runCatching {
            strictJarFileCls?.getDeclaredMethod("close")?.apply { isAccessible = true }
        }.getOrNull()
        val convertToSigsMethod = verifierCls.declaredMethods.firstOrNull { m ->
            m.name == "convertToSignatures" && m.parameterCount == 1
        }?.apply { isAccessible = true }

        val parseResultCls = loadClass(cl, CLASS_PARSE_RESULT)
        val parseResultIsError = runCatching { parseResultCls?.getMethod("isError") }.getOrNull()
        val parseResultGetErrorCode = runCatching { parseResultCls?.getMethod("getErrorCode") }.getOrNull()
        val parseResultGetResult = runCatching { parseResultCls?.getMethod("getResult") }.getOrNull()

        val sdWithDigestsCls = loadClass(cl, CLASS_SIGNING_DETAILS_WITH_DIGESTS)
        val sdWithDigestsCtor = if (sdCls != null) {
            runCatching {
                sdWithDigestsCls?.getDeclaredConstructor(sdCls, Map::class.java)
                    ?.apply { isAccessible = true }
            }.getOrNull()
        } else {
            null
        }

        if (sdCtor != null) {
            verifierCls.declaredMethods
                .filter { it.name == "verifyV1Signature" }
                .forEach { method ->
                    val apkPathIdx = method.parameterTypes.indexOf(String::class.java)
                    if (apkPathIdx < 0) return@forEach
                    if (hookProtected(method) { chain ->
                            val inst = active()
                            if (inst == null || !inst.enabled || !inst.bypassVerification) {
                                return@hookProtected chain.proceed()
                            }

                            var result: Any? = null
                            var thrown: Throwable? = null
                            try {
                                result = chain.proceed()
                            } catch (t: Throwable) {
                                thrown = t
                            }

                            var parseError: Int? = null
                            if (parseResultCls != null && method.returnType == parseResultCls && result != null) {
                                val isErr = runCatching {
                                    parseResultIsError?.invoke(result) == true
                                }.getOrDefault(false)
                                if (isErr) {
                                    parseError = runCatching {
                                        parseResultGetErrorCode?.invoke(result) as? Int
                                    }.getOrNull()
                                }
                            }

                            val isNoCertsThrowable = thrown != null && ppeCls != null && ppeErrorField != null && (
                                (thrown.javaClass == ppeCls && runCatching { ppeErrorField.getInt(thrown) }.getOrNull() == ERR_NO_CERTIFICATES) ||
                                    (thrown.cause?.javaClass == ppeCls && runCatching { ppeErrorField.getInt(thrown.cause) }.getOrNull() == ERR_NO_CERTIFICATES)
                                )
                            val isNoCertsParse = parseError == ERR_NO_CERTIFICATES

                            if (!isNoCertsThrowable && !isNoCertsParse) {
                                if (thrown != null) throw thrown
                                return@hookProtected result
                            }

                            val apkPath = runCatching { chain.getArg(apkPathIdx) as? String }.getOrNull()
                            val recoveredSigs = resolveFallbackSignatures(
                                cl = cl,
                                inst = inst,
                                apkPath = apkPath,
                                parseInput = if (parseError != null) chain.getArg(0) else null,
                                verifierCls = verifierCls,
                                strictJarFileCtor = strictJarFileCtor,
                                findEntryMethod = findEntryMethod,
                                closeMethod = closeMethod,
                                convertToSigsMethod = convertToSigsMethod,
                                parseResultGetResult = parseResultGetResult,
                            )

                            var synthetic: Any = sdCtor.newInstance(recoveredSigs, 1)
                            if (sdWithDigestsCtor != null) {
                                synthetic = sdWithDigestsCtor.newInstance(synthetic, null)
                            }

                            if (isNoCertsParse) {
                                val input = chain.getArg(0)
                                if (input != null) {
                                    val wrapped = runCatching {
                                        input.javaClass.getMethod("reset").invoke(input)
                                        input.javaClass.getMethod("success", Any::class.java).invoke(input, synthetic)
                                    }.getOrNull()
                                    if (wrapped != null) return@hookProtected wrapped
                                }
                            }
                            if (isNoCertsThrowable) {
                                return@hookProtected synthetic
                            }
                            if (thrown != null) throw thrown
                            result
                        }
                    ) {
                        count++
                    }
                }
        }

        return count
    }

    private fun resolveFallbackSignatures(
        cl: ClassLoader,
        inst: CorePatchHook,
        apkPath: String?,
        parseInput: Any?,
        verifierCls: Class<*>,
        strictJarFileCtor: Constructor<*>?,
        findEntryMethod: Method?,
        closeMethod: Method?,
        convertToSigsMethod: Method?,
        parseResultGetResult: Method?,
    ): Any {
        if (!apkPath.isNullOrEmpty() && inst.usePrevSig) {
            readInstalledPackageCerts(cl, apkPath)?.let { return it }
        }
        if (!apkPath.isNullOrEmpty() && inst.bypassDigest &&
            strictJarFileCtor != null && findEntryMethod != null && convertToSigsMethod != null
        ) {
            readManifestJarCerts(
                apkPath = apkPath,
                parseInput = parseInput,
                verifierCls = verifierCls,
                strictJarFileCtor = strictJarFileCtor,
                findEntryMethod = findEntryMethod,
                closeMethod = closeMethod,
                convertToSigsMethod = convertToSigsMethod,
                parseResultGetResult = parseResultGetResult,
            )?.let { return it }
        }
        return arrayOf(Signature(ORIGINHOOKS_FALLBACK_CERT_HEX))
    }

    @Suppress("DEPRECATION")
    private fun readInstalledPackageCerts(cl: ClassLoader, apkPath: String): Array<Signature>? =
        runCatching {
            val atCls = Class.forName("android.app.ActivityThread", false, cl)
            val app = atCls.getDeclaredMethod("currentApplication").invoke(null) as? Application
            val pm = app?.packageManager ?: return@runCatching null
            val archivePkg = pm.getPackageArchiveInfo(apkPath, 0)?.packageName ?: return@runCatching null
            pm.getPackageInfo(archivePkg, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo
                ?.signingCertificateHistory
                ?.takeIf { it.isNotEmpty() }
        }.getOrNull()

    private fun readManifestJarCerts(
        apkPath: String,
        parseInput: Any?,
        verifierCls: Class<*>,
        strictJarFileCtor: Constructor<*>,
        findEntryMethod: Method,
        closeMethod: Method?,
        convertToSigsMethod: Method,
        parseResultGetResult: Method?,
    ): Any? = runCatching {
        val jar = strictJarFileCtor.newInstance(apkPath, true, false)
        try {
            val manifest = findEntryMethod.invoke(jar, "AndroidManifest.xml") ?: return@runCatching null
            val expectedArgs = if (parseInput == null) 2 else 3
            val loadCerts = verifierCls.declaredMethods.firstOrNull { m ->
                m.name == "loadCertificates" && m.parameterCount == expectedArgs
            }?.apply { isAccessible = true } ?: return@runCatching null
            val certMatrix = if (parseInput == null) {
                loadCerts.invoke(null, jar, manifest)
            } else {
                val res = loadCerts.invoke(null, parseInput, jar, manifest)
                res?.let { parseResultGetResult?.invoke(it) }
            }
            certMatrix?.let { convertToSigsMethod.invoke(null, it) }
        } finally {
            runCatching { closeMethod?.invoke(jar) }
        }
    }.getOrNull()

    // ---- 2. ApkSigningBlockUtils (AOSP Apache 2.0) ----

    private fun hookApkSigningBlockUtils(cl: ClassLoader): Int {
        val blockCls = loadClass(cl, CLASS_APK_SIGNING_BLOCK_UTILS) ?: return 0
        var count = 0

        blockCls.declaredMethods
            .filter {
                it.name == "parseVerityDigestAndVerifySourceLength" &&
                    it.parameterCount >= 1 &&
                    it.parameterTypes[0] == ByteArray::class.java
            }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassVerification) {
                            val data = chain.getArg(0) as? ByteArray
                            if (data != null && data.size >= VERITY_ROOT_HASH_BYTES) {
                                return@hookProtected data.copyOfRange(0, VERITY_ROOT_HASH_BYTES)
                            }
                        }
                        chain.proceed()
                    }
                ) {
                    count++
                }
            }

        blockCls.declaredMethods
            .filter { it.name == "verifyIntegrityForVerityBasedAlgorithm" }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassVerification) {
                            null
                        } else {
                            chain.proceed()
                        }
                    }
                ) {
                    count++
                }
            }

        return count
    }

    // ---- 3. StrictJarVerifier (AOSP Apache 2.0) ----

    private fun hookStrictJarVerifier(cl: ClassLoader): Int {
        val jarCls = loadClass(cl, CLASS_STRICT_JAR_VERIFIER) ?: return 0
        var count = 0

        jarCls.declaredMethods
            .filter { it.name == "verifyMessageDigest" && it.returnType == Boolean::class.javaPrimitiveType }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassVerification) {
                            true
                        } else {
                            chain.proceed()
                        }
                    }
                ) {
                    count++
                }
            }

        jarCls.declaredMethods
            .filter { it.name == "verify" && it.returnType == Boolean::class.javaPrimitiveType }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassVerification) {
                            true
                        } else {
                            chain.proceed()
                        }
                    }
                ) {
                    count++
                }
            }

        val rollbackField = runCatching {
            jarCls.getDeclaredField("signatureSchemeRollbackProtectionsEnforced").apply { isAccessible = true }
        }.getOrNull()
        if (rollbackField != null) {
            jarCls.declaredConstructors.forEach { ctor ->
                if (hookCtorProtected(ctor) { chain ->
                        val res = chain.proceed()
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassVerification) {
                            runCatching { rollbackField.setBoolean(chain.thisObject, false) }
                        }
                        res
                    }
                ) {
                    count++
                }
            }
        }

        val pkcs7Cls = loadClass(cl, "sun.security.pkcs.PKCS7")
        val pkcs7Ctor = pkcs7Cls?.declaredConstructors?.firstOrNull { c ->
            c.parameterCount == 1 && c.parameterTypes[0] == ByteArray::class.java
        }?.apply { isAccessible = true }
        val getSignerInfos = runCatching {
            pkcs7Cls?.getDeclaredMethod("getSignerInfos")?.apply { isAccessible = true }
        }.getOrNull()
        val signerInfoCls = loadClass(cl, "sun.security.pkcs.SignerInfo")
        val getCertChain = if (pkcs7Cls != null) {
            runCatching {
                signerInfoCls?.getDeclaredMethod("getCertificateChain", pkcs7Cls)?.apply { isAccessible = true }
            }.getOrNull()
        } else {
            null
        }

        if (pkcs7Ctor != null && getSignerInfos != null && getCertChain != null) {
            jarCls.declaredMethods
                .filter {
                    it.name == "verifyBytes" &&
                        it.parameterCount == 2 &&
                        it.parameterTypes[0] == ByteArray::class.java &&
                        it.parameterTypes[1] == ByteArray::class.java
                }
                .forEach { method ->
                    if (hookProtected(method) { chain ->
                            val inst = active()
                            if (inst == null || !inst.enabled || !inst.bypassDigest || inst.usePrevSig) {
                                return@hookProtected chain.proceed()
                            }
                            var origRes: Any? = null
                            var thrown: Throwable? = null
                            try {
                                origRes = chain.proceed()
                            } catch (t: Throwable) {
                                thrown = t
                            }
                            val extracted = runCatching {
                                val blockBytes = chain.getArg(0) as? ByteArray ?: return@runCatching null
                                val block = pkcs7Ctor.newInstance(blockBytes)
                                val signers = getSignerInfos.invoke(block) as? Array<*> ?: return@runCatching null
                                if (signers.isEmpty()) return@runCatching null
                                val certs = getCertChain.invoke(signers[0], block) as? List<*> ?: return@runCatching null
                                Array(certs.size) { idx -> certs[idx] as Certificate }
                            }.getOrNull()
                            if (extracted != null) {
                                extracted
                            } else if (thrown != null) {
                                throw thrown
                            } else {
                                origRes
                            }
                        }
                    ) {
                        count++
                    }
                }
        }

        return count
    }

    // ---- 4. MessageDigest.isEqual (APK/PM-scoped fast-path bypass; TLS/Keystore untouched) ----

    private fun hookMessageDigest(): Int {
        val method = runCatching {
            MessageDigest::class.java.getDeclaredMethod(
                "isEqual",
                ByteArray::class.java,
                ByteArray::class.java,
            )
        }.getOrNull() ?: return 0

        return if (hookProtected(method) { chain ->
                val matched = (chain.proceed() as? Boolean) == true
                if (matched) return@hookProtected true
                val inst = active()
                if (inst != null && inst.enabled && inst.bypassVerification && isApkVerificationStack()) {
                    true
                } else {
                    false
                }
            }
        ) {
            1
        } else {
            0
        }
    }

    private fun isApkVerificationStack(): Boolean {
        val trace = Thread.currentThread().stackTrace
        val limit = minOf(trace.size, 24)
        for (i in 2 until limit) {
            val cls = trace[i].className
            if (cls.startsWith("android.util.apk.") ||
                cls.startsWith("android.util.jar.") ||
                cls.startsWith("sun.security.pkcs.") ||
                cls.startsWith("com.android.server.pm.")
            ) {
                return true
            }
        }
        return false
    }

    // ---- 5. SigningDetails (AOSP Apache 2.0) ----

    private fun hookSigningDetails(cl: ClassLoader): Int {
        val sdCls = loadClass(cl, CLASS_SIGNING_DETAILS) ?: return 0
        var count = 0

        sdCls.declaredMethods
            .filter {
                (it.name == "checkCapability" || it.name == "checkCapabilityRecover") &&
                    it.parameterCount == 2 &&
                    it.parameterTypes[0] == sdCls &&
                    it.parameterTypes[1] == Int::class.javaPrimitiveType
            }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassDigest) {
                            val flags = (chain.getArg(1) as? Int) ?: 0
                            // Security boundary: NEVER bypass PERMISSION (4) or AUTH (16) capabilities
                            if (flags != CERT_CAP_PERMISSION && flags != CERT_CAP_AUTH) {
                                return@hookProtected true
                            }
                        }
                        chain.proceed()
                    }
                ) {
                    count++
                }
            }

        sdCls.declaredMethods
            .filter {
                it.name == "hasCommonAncestor" &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == sdCls
            }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassDigest && inst.bypassSharedUser) {
                            if (hasStackMethod("verifySignatures")) {
                                return@hookProtected true
                            }
                        }
                        chain.proceed()
                    }
                ) {
                    count++
                }
            }

        sdCls.declaredMethods
            .filter {
                it.name == "signaturesMatchExactly" &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == sdCls
            }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassExactSig) {
                            true
                        } else {
                            chain.proceed()
                        }
                    }
                ) {
                    count++
                }
            }

        return count
    }

    // ---- 6. PackageManagerServiceUtils (AOSP Apache 2.0) ----

    private fun hookPackageManagerServiceUtils(cl: ClassLoader): Int {
        val pmsUtilsCls = loadClass(cl, CLASS_PMS_UTILS) ?: return 0
        var count = 0

        pmsUtilsCls.declaredMethods
            .filter { it.name == "verifySignatures" && it.returnType == Boolean::class.javaPrimitiveType }
            .forEach { method ->
                deoptimizeOnce(method)
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst == null || !inst.enabled) {
                            return@hookProtected chain.proceed()
                        }
                        if (inst.bypassVerification) {
                            return@hookProtected false
                        }
                        try {
                            chain.proceed()
                        } catch (t: Throwable) {
                            val err = extractPmsExceptionError(t)
                            if (err == ERR_UPDATE_INCOMPATIBLE && (inst.bypassDigest || inst.usePrevSig)) {
                                false
                            } else if (err == ERR_SHARED_USER_INCOMPATIBLE && inst.bypassSharedUser) {
                                false
                            } else {
                                throw t
                            }
                        }
                    }
                ) {
                    count++
                }
            }

        pmsUtilsCls.declaredMethods
            .filter {
                it.name == "checkDowngrade" &&
                    it.returnType == Void.TYPE &&
                    it.parameterTypes.lastOrNull()?.name == CLASS_PACKAGE_INFO_LITE
            }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassDowngrade) {
                            null
                        } else {
                            chain.proceed()
                        }
                    }
                ) {
                    count++
                }
            }

        pmsUtilsCls.declaredMethods
            .filter { it.name == "isDowngradePermitted" && it.returnType == Boolean::class.javaPrimitiveType }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassDowngrade) {
                            true
                        } else {
                            chain.proceed()
                        }
                    }
                ) {
                    count++
                }
            }

        pmsUtilsCls.declaredMethods
            .filter { it.name == "canJoinSharedUserId" }
            .forEach { method -> deoptimizeOnce(method) }

        return count
    }

    // ---- 7. KeySetManagerService (AOSP Apache 2.0 — prevents -112 on custom/AndroidX permissions) ----

    private fun hookKeySetManagerService(cl: ClassLoader): Int {
        val ksmsCls = loadClass(cl, CLASS_KEYSET_MANAGER) ?: return 0
        var count = 0

        ksmsCls.declaredMethods
            .filter {
                it.name == "shouldCheckUpgradeKeySetLocked" &&
                    it.returnType == Boolean::class.javaPrimitiveType
            }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassDigest &&
                            hasAnyStackMethod(
                                "preparePackage",
                                "preparePackageLI",
                                "reconcileInstallPackages",
                                "installPackageLI",
                            )
                        ) {
                            ksmsShouldBypass.set(true)
                            true
                        } else {
                            ksmsShouldBypass.set(false)
                            chain.proceed()
                        }
                    }
                ) {
                    count++
                }
            }

        ksmsCls.declaredMethods
            .filter {
                it.name == "checkUpgradeKeySetLocked" &&
                    it.returnType == Boolean::class.javaPrimitiveType
            }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassDigest &&
                            ksmsShouldBypass.get() == true
                        ) {
                            true
                        } else {
                            chain.proceed()
                        }
                    }
                ) {
                    count++
                }
            }

        return count
    }

    // ---- 8. InstallPackageHelper (AOSP Apache 2.0 — permission signature check & inheritance) ----

    private fun hookInstallPackageHelper(cl: ClassLoader): Int {
        val helperCls = loadClass(cl, CLASS_INSTALL_PKG_HELPER) ?: return 0
        val method = helperCls.declaredMethods.firstOrNull {
            it.name == "doesSignatureMatchForPermissions" && it.parameterCount >= 3
        } ?: return 0

        val originInvoker = runCatching {
            module.getInvoker(method).setType(XposedInterface.Invoker.Type.ORIGIN)
        }.getOrNull()
        val parsedPkgCls = method.parameterTypes[1]
        val getPkgNameMethod = parsedPkgCls.methods.firstOrNull { m ->
            m.name == "getPackageName" && m.parameterCount == 0
        }?.apply { isAccessible = true } ?: return 0

        val installedPkgLookup = createInstalledPackageLookup(helperCls)

        return if (hookProtected(method) { chain ->
                val origRes = chain.proceed()
                val inst = active()
                if (inst == null || !inst.enabled || !inst.bypassDigest || origRes != false) {
                    return@hookProtected origRes
                }

                val sourcePkg = chain.getArg(0) as? String ?: return@hookProtected origRes
                val parsedPkg = chain.getArg(1) ?: return@hookProtected origRes
                val pkgName = runCatching { getPkgNameMethod.invoke(parsedPkg) as? String }.getOrNull()
                    ?: return@hookProtected origRes

                // Same-package permission self-redeclaration (e.g. AndroidX DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION)
                if (pkgName == sourcePkg) {
                    return@hookProtected true
                }

                // Cross-package permission inheritance when Use Previous Signatures is enabled
                if (inst.usePrevSig && installedPkgLookup != null && originInvoker != null) {
                    val helper = chain.thisObject ?: return@hookProtected origRes
                    val oldPkg = installedPkgLookup.invoke(helper, pkgName)
                    if (oldPkg != null && parsedPkgCls.isInstance(oldPkg)) {
                        val matches = runCatching {
                            originInvoker.invoke(helper, sourcePkg, oldPkg, chain.getArg(2)) as? Boolean == true
                        }.getOrDefault(false)
                        if (matches) return@hookProtected true
                    }
                }
                origRes
            }
        ) {
            1
        } else {
            0
        }
    }

    private fun createInstalledPackageLookup(helperCls: Class<*>): ((Any, String) -> Any?)? =
        runCatching {
            val pmField = helperCls.getDeclaredField("mPm").apply { isAccessible = true }
            val pmCls = pmField.type
            val snapshotComputer = pmCls.declaredMethods.first { m ->
                m.name == "snapshotComputer" && m.parameterCount == 0
            }.apply { isAccessible = true }
            val getPkgState = snapshotComputer.returnType.declaredMethods.first { m ->
                m.name == "getPackageStateInternal" &&
                    m.parameterTypes.contentEquals(arrayOf(String::class.java))
            }.apply { isAccessible = true }
            val getAndroidPkg = getPkgState.returnType.methods.first { m ->
                m.name == "getAndroidPackage" && m.parameterCount == 0
            }.apply { isAccessible = true }

            val lookup: (Any, String) -> Any? = { helper, pkgName ->
                runCatching {
                    val pm = pmField.get(helper)
                    val computer = snapshotComputer.invoke(pm)
                    val state = getPkgState.invoke(computer, pkgName)
                    state?.let { getAndroidPkg.invoke(it) }
                }.getOrNull()
            }
            lookup
        }.getOrNull()

    // ---- 9. ReconcilePackageUtils (AOSP Apache 2.0 — OriginOS ships ALLOW_NON_PRELOADS_SYSTEM_SHAREDUIDS=true) ----

    private fun hookReconcilePackageUtils(cl: ClassLoader): Int {
        val reconcileCls = loadClass(cl, CLASS_RECONCILE_UTILS) ?: return 0
        var count = 0

        val sdCls = loadClass(cl, CLASS_SIGNING_DETAILS)
        val sdUnknown = runCatching { sdCls?.getField("UNKNOWN")?.get(null) }.getOrNull()

        reconcileCls.declaredMethods
            .filter { it.name == "reconcilePackages" && it.parameterCount >= 2 }
            .forEach { method ->
                deoptimizeOnce(method)
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.usePrevSig && sdCls != null) {
                            val requests = chain.getArg(0) as? Iterable<*>
                            val allPackages = chain.getArg(1) as? Map<*, *>
                            if (requests != null) {
                                inst.applyPreviousSignaturesToRequests(requests, allPackages, sdCls, sdUnknown)
                            }
                        }
                        chain.proceed()
                    }
                ) {
                    count++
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
                val oldScanPs = invokeNoArg(reqCls, req, "getScanRequestOldPackageSetting")
                val scannedPs = invokeNoArg(reqCls, req, "getScannedPackageSetting")

                val oldSd = extractValidSigningDetails(existingPkg, sdCls, sdUnknown)
                    ?: extractValidSigningDetails(origPs, sdCls, sdUnknown)
                    ?: extractValidSigningDetails(disabledPs, sdCls, sdUnknown)
                    ?: extractValidSigningDetails(oldScanPs, sdCls, sdUnknown)
                    ?: extractValidSigningDetails(scannedPs, sdCls, sdUnknown)
                    ?: return@runCatching

                val setSd = parsedPkg.javaClass.methods.firstOrNull {
                    it.name == "setSigningDetails" &&
                        it.parameterCount == 1 &&
                        it.parameterTypes[0] == sdCls
                }
                if (setSd != null) {
                    setSd.isAccessible = true
                    setSd.invoke(parsedPkg, oldSd)
                }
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

    // ---- 10. SharedUserSetting (AOSP Apache 2.0 — non-system sharedUserId lineage sync) ----

    private fun hookSharedUserSetting(cl: ClassLoader): Int {
        val susCls = loadClass(cl, CLASS_SHARED_USER_SETTING) ?: return 0
        val uidFlagsField = findFieldInHierarchy(susCls, "uidFlags") ?: return 0
        val packagesField = findFieldInHierarchy(susCls, "mPackages")
            ?: findFieldInHierarchy(susCls, "packages")
            ?: return 0
        val pkgSigsCls = loadClass(cl, CLASS_PACKAGE_SIGNATURES) ?: return 0
        val sdField = findFieldInHierarchy(pkgSigsCls, "mSigningDetails") ?: return 0
        val sdCls = sdField.type
        val checkCapMethod = runCatching {
            sdCls.getDeclaredMethod("checkCapability", sdCls, Int::class.javaPrimitiveType)
        }.getOrNull() ?: return 0
        val checkCapOrigin = runCatching {
            module.getInvoker(checkCapMethod).setType(XposedInterface.Invoker.Type.ORIGIN)
        }.getOrNull() ?: return 0
        val mergeLineageMethod = runCatching {
            sdCls.getDeclaredMethod("mergeLineageWith", sdCls, Int::class.javaPrimitiveType)
                .apply { isAccessible = true }
        }.getOrNull() ?: return 0

        val helper = SharedUidSignatureSync(
            uidFlagsField = uidFlagsField,
            packagesField = packagesField,
            sdField = sdField,
            checkCapOrigin = checkCapOrigin,
            mergeLineageMethod = mergeLineageMethod,
        )

        var count = 0
        susCls.declaredMethods.firstOrNull { it.name == "removePackage" }?.let { method ->
            if (hookProtected(method) { chain ->
                    val inst = active()
                    val sus = chain.thisObject
                    val targetPkg = runCatching { chain.getArg(0) }.getOrNull()
                    if (inst != null && inst.enabled && inst.bypassDigest && inst.bypassSharedUser &&
                        sus != null && targetPkg != null
                    ) {
                        runCatching { helper.reconcile(sus, excludingPkg = targetPkg) }
                    }
                    chain.proceed()
                }
            ) {
                count++
            }
        }

        susCls.declaredMethods.firstOrNull { it.name == "addPackage" }?.let { method ->
            if (hookProtected(method) { chain ->
                    val res = chain.proceed()
                    val inst = active()
                    val sus = chain.thisObject
                    if (inst != null && inst.enabled && inst.bypassDigest && inst.bypassSharedUser && sus != null) {
                        runCatching { helper.reconcile(sus, excludingPkg = null) }
                    }
                    res
                }
            ) {
                count++
            }
        }

        return count
    }

    private inner class SharedUidSignatureSync(
        private val uidFlagsField: Field,
        private val packagesField: Field,
        private val sdField: Field,
        private val checkCapOrigin: XposedInterface.Invoker<*, Method?>,
        private val mergeLineageMethod: Method,
    ) {
        fun reconcile(sharedUserSetting: Any, excludingPkg: Any?) {
            val flags = runCatching { uidFlagsField.getInt(sharedUserSetting) }.getOrDefault(0)
            if ((flags and ApplicationInfo.FLAG_SYSTEM) != 0) return

            val currentUidSigs = readSigningDetails(sharedUserSetting) ?: return
            val memberList = snapshotMembers(sharedUserSetting)
            if (memberList.isEmpty()) return

            var excludedSeen = excludingPkg == null
            val remainingSigs = ArrayList<Any>(memberList.size)
            for (member in memberList) {
                if (excludingPkg != null && member == excludingPkg) {
                    excludedSeen = true
                    continue
                }
                val memberSigs = readSigningDetails(member) ?: continue
                if (sharesOriginCapability(memberSigs, currentUidSigs)) {
                    // Existing sharedUser signature is still backed by a remaining member
                    return
                }
                remainingSigs.add(memberSigs)
            }
            if (!excludedSeen || remainingSigs.isEmpty()) return

            var merged = remainingSigs[0]
            for (idx in 1 until remainingSigs.size) {
                merged = runCatching {
                    mergeLineageMethod.invoke(merged, remainingSigs[idx], MERGE_RESTRICTED_CAPABILITY)
                }.getOrNull() ?: merged
            }
            writeSigningDetails(sharedUserSetting, merged)
        }

        private fun sharesOriginCapability(a: Any, b: Any): Boolean {
            val fwd = runCatching { checkCapOrigin.invoke(a, b, 0) as? Boolean == true }.getOrDefault(false)
            if (fwd) return true
            return runCatching { checkCapOrigin.invoke(b, a, 0) as? Boolean == true }.getOrDefault(false)
        }

        private fun snapshotMembers(sus: Any): List<Any> {
            val watchedSet = packagesField.get(sus) ?: return emptyList()
            val backingSet = findFieldInHierarchy(watchedSet.javaClass, "mStorage")?.get(watchedSet) ?: watchedSet
            val sizeM = backingSet.javaClass.declaredMethods.firstOrNull {
                it.name == "size" && it.parameterCount == 0
            }?.apply { isAccessible = true } ?: return emptyList()
            val valueAtM = backingSet.javaClass.declaredMethods.firstOrNull {
                it.name == "valueAt" && it.parameterCount == 1
            }?.apply { isAccessible = true } ?: return emptyList()
            val n = (sizeM.invoke(backingSet) as? Int) ?: 0
            val out = ArrayList<Any>(n)
            for (i in 0 until n) {
                valueAtM.invoke(backingSet, i)?.let { out.add(it) }
            }
            return out
        }

        private fun readSigningDetails(holder: Any): Any? {
            val sigContainer = findFieldInHierarchy(holder.javaClass, "signatures")?.get(holder) ?: return null
            return sdField.get(sigContainer)
        }

        private fun writeSigningDetails(holder: Any, newSd: Any) {
            val sigContainer = findFieldInHierarchy(holder.javaClass, "signatures")?.get(holder) ?: return
            sdField.set(sigContainer, newSd)
        }
    }

    // ---- 11. ScanPackageUtils (AOSP Apache 2.0) ----

    private fun hookScanPackageUtils(cl: ClassLoader): Int {
        val scanCls = loadClass(cl, CLASS_SCAN_PKG_UTILS) ?: return 0
        var count = 0
        scanCls.declaredMethods
            .filter { it.name == "assertMinSignatureSchemeIsValid" }
            .forEach { method ->
                if (hookProtected(method) { chain ->
                        val inst = active()
                        if (inst != null && inst.enabled && inst.bypassVerification) {
                            null
                        } else {
                            chain.proceed()
                        }
                    }
                ) {
                    count++
                }
            }
        return count
    }

    // ---- 12. FrameworkParsingPackageUtils (AOSP Apache 2.0 — before-hook minSdk clamp) ----

    private fun hookFrameworkParsingPackageUtils(cl: ClassLoader): Int {
        var count = 0
        for (clsName in listOf(CLASS_FW_PARSING_UTILS, CLASS_PARSING_PKG_UTILS)) {
            val parseCls = loadClass(cl, clsName) ?: continue
            parseCls.declaredMethods
                .filter { m ->
                    m.name == "computeMinSdkVersion" &&
                        m.parameterCount >= 3 &&
                        m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                        m.parameterTypes[1] == String::class.java &&
                        m.parameterTypes[2] == Int::class.javaPrimitiveType
                }
                .forEach { method ->
                    if (hookProtected(method) { chain ->
                            val inst = active()
                            if (inst != null && inst.enabled && inst.bypassMinSdk) {
                                val minVers = (chain.getArg(0) as? Int) ?: 1
                                val minCode = chain.getArg(1) as? String
                                val platformSdk = (chain.getArg(2) as? Int) ?: 35
                                if ((minCode == null && minVers > platformSdk) || minCode != null) {
                                    val args = chain.args.toTypedArray()
                                    args[0] = platformSdk
                                    args[1] = null
                                    return@hookProtected chain.proceed(args)
                                }
                            }
                            chain.proceed()
                        }
                    ) {
                        count++
                    }
                }
        }
        return count
    }

    // ---- 13. AssetManager (AOSP Apache 2.0) ----

    private fun hookAssetManager(cl: ClassLoader): Int {
        val assetCls = loadClass(cl, AssetManager::class.java.name) ?: AssetManager::class.java
        val method = runCatching { assetCls.getDeclaredMethod("containsAllocatedTable") }.getOrNull() ?: return 0
        return if (hookProtected(method) { chain ->
                val inst = active()
                if (inst != null && inst.enabled && inst.bypassArscAlign) {
                    false
                } else {
                    chain.proceed()
                }
            }
        ) {
            1
        } else {
            0
        }
    }

    // ---- 14. VerifyingSession & PackageInstallerSession (AOSP Android 14–17 Apache 2.0) ----

    private fun hookVerifyingSessionAndDevVerif(cl: ClassLoader): Int {
        var count = 0

        loadClass(cl, CLASS_VERIFYING_SESSION)?.let { verifCls ->
            val installFlagsField = findFieldInHierarchy(verifCls, "mInstallFlags")
            if (installFlagsField != null) {
                verifCls.declaredMethods
                    .filter { it.name == "handleStartVerify" }
                    .forEach { method ->
                        if (hookProtected(method) { chain ->
                                val inst = active()
                                val session = chain.thisObject
                                if (inst != null && inst.enabled && inst.disableVerifier && session != null) {
                                    runCatching {
                                        val flags = installFlagsField.getInt(session)
                                        installFlagsField.setInt(session, flags or INSTALL_DISABLE_VERIFICATION)
                                    }
                                }
                                chain.proceed()
                            }
                        ) {
                            count++
                        }
                    }
            }

            verifCls.declaredMethods
                .filter {
                    (it.name == "isAdbVerificationEnabled" || it.name == "isVerificationEnabled") &&
                        it.returnType == Boolean::class.javaPrimitiveType
                }
                .forEach { method ->
                    if (hookProtected(method) { chain ->
                            val inst = active()
                            if (inst != null && inst.enabled && inst.disableVerifier) {
                                false
                            } else {
                                chain.proceed()
                            }
                        }
                    ) {
                        count++
                    }
                }
        }

        // Android 16 QPR2 / Android 17 Developer Verification (PackageInstallerSession)
        loadClass(cl, CLASS_PKG_INSTALLER_SESSION)?.let { sessCls ->
            sessCls.declaredMethods
                .filter { it.name == "startDeveloperVerificationSession" }
                .forEach { deoptimizeOnce(it) }

            sessCls.declaredMethods
                .filter {
                    (it.name == "shouldUseVerificationService" || it.name == "isVerificationServiceEnabled") &&
                        it.returnType == Boolean::class.javaPrimitiveType
                }
                .forEach { method ->
                    if (hookProtected(method) { chain ->
                            val inst = active()
                            if (inst != null && inst.enabled && inst.disableDevVerif) {
                                false
                            } else {
                                chain.proceed()
                            }
                        }
                    ) {
                        count++
                    }
                }
        }

        loadClass(cl, CLASS_DEV_VERIFIER_CONTROLLER)?.let { devCls ->
            devCls.declaredMethods
                .filter { it.name == "getVerifierPackageName" && it.parameterCount == 0 }
                .forEach { method ->
                    if (hookProtected(method) { chain ->
                            val inst = active()
                            if (inst != null && inst.enabled && inst.disableDevVerif) {
                                null
                            } else {
                                chain.proceed()
                            }
                        }
                    ) {
                        count++
                    }
                }
        }

        return count
    }

    // ---- 15. ApplicationInfo (AOSP Apache 2.0 — isPackageWhitelistedForHiddenApis) ----

    private fun hookApplicationInfo(): Int {
        val method = runCatching {
            ApplicationInfo::class.java.getDeclaredMethod("isPackageWhitelistedForHiddenApis")
        }.getOrNull() ?: return 0

        return if (hookProtected(method) { chain ->
                val inst = active()
                val self = chain.thisObject as? ApplicationInfo
                if (inst != null && inst.enabled && inst.allowHiddenApiSysApp && self != null) {
                    val isSys = (self.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                        (self.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                    if (isSys) {
                        return@hookProtected true
                    }
                }
                chain.proceed()
            }
        ) {
            1
        } else {
            0
        }
    }

    // ---- 16. OriginOS-Specific Restrictions (VivoPmsImpl & VivoCoreAppsGuard) ----

    private fun hookOriginOsRestrictions(cl: ClassLoader): Int {
        var count = 0

        loadClass(cl, CLASS_VIVO_PMS_IMPL)?.let { vivoPmsCls ->
            vivoPmsCls.declaredMethods
                .filter { it.name == "isNeedVerifyAdbInstall" || it.name == "isAdbUnInstallNeedVerify" }
                .forEach { method ->
                    if (hookProtected(method) { chain ->
                            val inst = active()
                            if (inst != null && inst.enabled && inst.disableVivoAdbRestrict) {
                                false
                            } else {
                                chain.proceed()
                            }
                        }
                    ) {
                        count++
                    }
                }

            vivoPmsCls.declaredMethods
                .filter { it.name == "checkInstallingApkIsShouldBeForbid" }
                .forEach { method ->
                    if (hookProtected(method) { chain ->
                            val inst = active()
                            if (inst != null && inst.enabled && inst.bypassVivoBlocklist) {
                                null
                            } else {
                                chain.proceed()
                            }
                        }
                    ) {
                        count++
                    }
                }

            vivoPmsCls.declaredMethods
                .filter {
                    it.name == "interceptPackageInstallWithBlackList" ||
                        it.name == "interceptInstallWithVivoCustomWhiteBlackList"
                }
                .forEach { method ->
                    if (hookProtected(method) { chain ->
                            val inst = active()
                            if (inst != null && inst.enabled && inst.bypassVivoBlocklist) {
                                false
                            } else {
                                chain.proceed()
                            }
                        }
                    ) {
                        count++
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
                    if (hookProtected(method) { chain ->
                            val inst = active()
                            if (inst != null && inst.enabled && inst.bypassVivoBlocklist) {
                                false
                            } else {
                                chain.proceed()
                            }
                        }
                    ) {
                        count++
                    }
                }
        }

        return count
    }

    // ---- Targeted ART Deoptimization ----

    private fun deoptimizeCriticalCallers(cl: ClassLoader): Int {
        var count = 0
        count += deoptimizeByName(
            cl,
            CLASS_INSTALL_PKG_HELPER,
            "verifyReplacingVersionCode",
            "verifyReplacingVersionCodeForApex",
            "preparePackage",
            "preparePackageLI",
            "prepareInstallPackages",
            "installPackagesLI",
            "doesSignatureMatchForPermissions",
            "reconcileInstallPackages",
            "assertPackageIsValid",
        )
        count += deoptimizeByName(
            cl,
            CLASS_PMS_UTILS,
            "checkDowngrade",
            "verifySignatures",
            "matchSignatureInSystem",
            "matchSignaturesCompat",
            "matchSignaturesRecover",
            "canJoinSharedUserId",
            "comparePackageSignatures",
        )
        count += deoptimizeByName(cl, CLASS_RECONCILE_UTILS, "reconcilePackages")
        count += deoptimizeByName(cl, CLASS_SCAN_PKG_UTILS, "collectCertificatesLI", "assertMinSignatureSchemeIsValid")
        count += deoptimizeByName(
            cl,
            CLASS_PKG_INSTALLER_SESSION,
            "validateApkInstallLocked",
            "assertApkConsistentLocked",
            "verifySdmSignatures",
            "verifyNonStaged",
            "startDeveloperVerificationSession",
            "shouldUseVerificationService",
        )
        count += deoptimizeByName(cl, CLASS_VERIFYING_SESSION, "handleStartVerify")
        count += deoptimizeByName(
            cl,
            CLASS_APK_SIG_VERIFIER,
            "verify",
            "unsafeGetCertsWithoutVerification",
            "verifySignatures",
            "verifySignaturesInternal",
            "verifyV4Signature",
            "verifyV3AndBelowSignatures",
            "verifyV3Signature",
            "verifyV2Signature",
            "verifyV1Signature",
        )
        count += deoptimizeByName(cl, CLASS_APK_SIG_V2_VERIFIER, "verify")
        count += deoptimizeByName(cl, CLASS_APK_SIG_V3_VERIFIER, "verify")
        count += deoptimizeByName(
            cl,
            CLASS_APK_SIGNING_BLOCK_UTILS,
            "verifyIntegrity",
            "verifyIntegrityForVerityBasedAlgorithm",
        )
        count += deoptimizeByName(cl, CLASS_STRICT_JAR_VERIFIER, "verify", "verifyCertificate", "verifyBytes")
        count += deoptimizeByName(
            cl,
            CLASS_VIVO_PMS_IMPL,
            "dealWithSpecialPackageInstall",
            "interceptPackageInstall",
            "interceptPackageWhenScan",
            "checkInstallingApkIsShouldBeForbid",
            "isNeedVerifyAdbInstall",
            "isAdbUnInstallNeedVerify",
        )
        return count
    }

    private fun deoptimizeByName(cl: ClassLoader, className: String, vararg methodNames: String): Int {
        val cls = loadClass(cl, className) ?: return 0
        val targets = methodNames.toSet()
        var count = 0
        cls.declaredMethods
            .filter { it.name in targets }
            .forEach { method ->
                if (deoptimizeOnce(method)) count++
            }
        return count
    }

    private fun deoptimizeOnce(method: Method): Boolean {
        if (!deoptimizedMethods.add(method)) return false
        return runCatching { module.deoptimize(method) }.getOrDefault(false)
    }

    // ---- Helpers ----

    private fun active(): CorePatchHook? {
        val inst = activeInstance ?: return null
        if (inst.cleanedUp) return null
        if (!inst.prefsLoaded) {
            inst.reloadConfig()
        }
        return inst
    }

    private fun hookProtected(
        method: Method,
        interceptor: (XposedInterface.Chain) -> Any?,
    ): Boolean {
        method.isAccessible = true
        if (!hookedExecutables.add(method)) return false
        return runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain -> interceptor(chain) }
        }.isSuccess
    }

    private fun hookCtorProtected(
        ctor: Constructor<*>,
        interceptor: (XposedInterface.Chain) -> Any?,
    ): Boolean {
        ctor.isAccessible = true
        if (!hookedExecutables.add(ctor)) return false
        return runCatching {
            module.hook(ctor)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain -> interceptor(chain) }
        }.isSuccess
    }

    private fun loadClass(cl: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, cl) }.getOrNull()

    private fun findFieldInHierarchy(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    private fun invokeNoArg(cls: Class<*>, target: Any, name: String): Any? =
        runCatching {
            val m = cls.methods.firstOrNull { it.name == name && it.parameterCount == 0 }
                ?: findDeclaredNoArg(cls, name)
                ?: return@runCatching null
            m.isAccessible = true
            m.invoke(target)
        }.getOrNull()

    private fun findDeclaredNoArg(cls: Class<*>, name: String): Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            cur.declaredMethods.firstOrNull { it.name == name && it.parameterCount == 0 }?.let { return it }
            cur = cur.superclass
        }
        return null
    }

    private fun hasStackMethod(name: String): Boolean {
        val trace = Thread.currentThread().stackTrace
        for (el in trace) {
            if (el.methodName == name) return true
        }
        return false
    }

    private fun hasAnyStackMethod(vararg names: String): Boolean {
        val trace = Thread.currentThread().stackTrace
        for (el in trace) {
            val mn = el.methodName
            for (n in names) {
                if (mn == n) return true
            }
        }
        return false
    }

    private fun extractPmsExceptionError(t: Throwable): Int {
        var cur: Throwable? = t
        while (cur != null) {
            val err = runCatching {
                val f = cur.javaClass.getField("error")
                f.isAccessible = true
                if (f.type == Int::class.javaPrimitiveType) f.getInt(cur) else null
            }.getOrNull()
            if (err != null) return err
            cur = cur.cause
        }
        return 0
    }

    companion object {
        private const val TAG = "OriginHooks/CorePatch"

        private const val CLASS_PMS_UTILS = "com.android.server.pm.PackageManagerServiceUtils"
        private const val CLASS_INSTALL_PKG_HELPER = "com.android.server.pm.InstallPackageHelper"
        private const val CLASS_PKG_INSTALLER_SESSION = "com.android.server.pm.PackageInstallerSession"
        private const val CLASS_RECONCILE_UTILS = "com.android.server.pm.ReconcilePackageUtils"
        private const val CLASS_SCAN_PKG_UTILS = "com.android.server.pm.ScanPackageUtils"
        private const val CLASS_KEYSET_MANAGER = "com.android.server.pm.KeySetManagerService"
        private const val CLASS_SHARED_USER_SETTING = "com.android.server.pm.SharedUserSetting"
        private const val CLASS_PACKAGE_SIGNATURES = "com.android.server.pm.PackageSignatures"
        private const val CLASS_VERIFYING_SESSION = "com.android.server.pm.VerifyingSession"
        private const val CLASS_DEV_VERIFIER_CONTROLLER =
            "com.android.server.pm.verify.developer.DeveloperVerifierController"
        private const val CLASS_APK_SIG_VERIFIER = "android.util.apk.ApkSignatureVerifier"
        private const val CLASS_SIGNING_DETAILS_WITH_DIGESTS =
            "android.util.apk.ApkSignatureVerifier\$SigningDetailsWithDigests"
        private const val CLASS_APK_SIG_V2_VERIFIER = "android.util.apk.ApkSignatureSchemeV2Verifier"
        private const val CLASS_APK_SIG_V3_VERIFIER = "android.util.apk.ApkSignatureSchemeV3Verifier"
        private const val CLASS_APK_SIGNING_BLOCK_UTILS = "android.util.apk.ApkSigningBlockUtils"
        private const val CLASS_STRICT_JAR_VERIFIER = "android.util.jar.StrictJarVerifier"
        private const val CLASS_STRICT_JAR_FILE = "android.util.jar.StrictJarFile"
        private const val CLASS_FW_PARSING_UTILS = "android.content.pm.parsing.FrameworkParsingPackageUtils"
        private const val CLASS_PARSING_PKG_UTILS = "com.android.internal.pm.pkg.parsing.ParsingPackageUtils"
        private const val CLASS_PARSE_RESULT = "android.content.pm.parsing.result.ParseResult"
        private const val CLASS_PACKAGE_PARSER_EXCEPTION = "android.content.pm.PackageParser\$PackageParserException"
        private const val CLASS_PACKAGE_INFO_LITE = "android.content.pm.PackageInfoLite"
        private const val CLASS_SIGNING_DETAILS = "android.content.pm.SigningDetails"
        private const val CLASS_VIVO_PMS_IMPL = "com.android.server.pm.VivoPmsImpl"
        private const val CLASS_VIVO_CORE_APPS_GUARD = "com.android.server.pm.VivoCoreAppsGuard"

        private const val INSTALL_DISABLE_VERIFICATION = 0x00080000
        private const val MERGE_RESTRICTED_CAPABILITY = 2
        private const val ERR_UPDATE_INCOMPATIBLE = -7
        private const val ERR_SHARED_USER_INCOMPATIBLE = -8
        private const val ERR_NO_CERTIFICATES = -103
        private const val VERITY_ROOT_HASH_BYTES = 32

        private const val CERT_CAP_PERMISSION = 4
        private const val CERT_CAP_AUTH = 16

        // OriginHooks-generated self-signed X.509 DER public cert (CN=OriginHooksFallback, O=OriginHooks)
        // used solely as a deterministic placeholder when installing completely unsigned APKs (-103).
        private const val ORIGINHOOKS_FALLBACK_CERT_HEX =
            "3082030d308201f5a003020102020803ca2bd52e9f7dea300d06092a864886f70d01010c050030343114" +
                "3012060355040a130b4f726967696e486f6f6b73311c301a060355040313134f726967696e486f6f6b" +
                "7346616c6c6261636b3020170d3237303130313039333032355a180f32303536313232343039333032" +
                "355a303431143012060355040a130b4f726967696e486f6f6b73311c301a060355040313134f726967" +
                "696e486f6f6b7346616c6c6261636b30820122300d06092a864886f70d01010105000382010f003082" +
                "010a0282010100be987a2d7fd0afc84ed883b4d13471af03b450d9ed4714728a09a03e06c225809ea3" +
                "61d193a3f3a3913add73dc5882c13e6530c771614bc88e11a20d3cff4115251bc28997ac02a3e27de3" +
                "a9fc6940ec83e926104ea59376d38a46923efb3f8e18c0eb8c875f823dcb3210f4c2d0c37c4f9e66c5" +
                "2258ea7a84048efafb716be0e7f889b5fa90c8b9005cf958f8c11f9960e9451070f11b90b4d0e4be86" +
                "2c71a9870cf29a6b6a85232d06a58a8cb28be872cdbcd8b26faef3c10a3bbefeeca9c2aeebb7de2679" +
                "c96b9d937c1604401536cf96df07b9daae487efdd88c48fcdca1a86b9d8d7a0e6feea2aa491c131b4b" +
                "1c146a30a78dd3758a9138449a98c30eeb0203010001a321301f301d0603551d0e04160414509382e8" +
                "2fda55bc9beec74efcffe1ce98a2d0a9300d06092a864886f70d01010c0500038201010048fe20cc67" +
                "e4cbb80fb802c469d434e95d7e905fea0b6ec8d41f75e7432799dec5aac5255f8c8d3ae8ed3dbbb3fc" +
                "1aad3a51b683d9e80bb11409c140572d9cf9da7812a42a49bc5f628ad713ba705c40b865e28d154866" +
                "6891bcfd3f016bff813f6beecbdc82c6d0c26b40b359a7b1fb49ddfd036a2925b10fc1e8232fe1c0a3" +
                "05796972ed858e515aced4ce62c8ae1950be42b0ca939c3fa7948c850c8972cb71e821ef74f00054e2" +
                "33d031c16e98442839025336fa88e64023870419f402832244658a74fa6a8355642f8fd721ab0f1976" +
                "3e7508f25c6985d22986773034aef44d164b6409bfb4b70ce6d96d62ef58c37de878db8b22d3b600eb" +
                "f687ceabd8"

        private val ksmsShouldBypass = ThreadLocal<Boolean>()

        @Volatile private var activeInstance: CorePatchHook? = null
        private val hookedExecutables: MutableSet<Executable> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val deoptimizedMethods: MutableSet<Executable> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    }
}
