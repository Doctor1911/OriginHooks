package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

/**
 * Clean-room MIT Installer Locker for OriginOS 5 (API 35) & OriginOS 6 (API 36),
 * running in `system_server` (`system` scope).
 *
 * Derived directly from AOSP Android 15/16 `services.jar`:
 * - Intercepts APK installation, modern Session installation (`CONFIRM_INSTALL` / `CONFIRM_PERMISSIONS` /
 *   `CONFIRM_PRE_APPROVAL`), and optional uninstallation inside `ActivityStarter$Request.resolveActivity`
 *   and `PackageInstallerSession.sendOnUserActionRequired`.
 * - Works system-wide from `system` scope alone (no per-app LSPosed scope selection required).
 * - Automatically falls back to the original Intent if the locked installer is uninstalled or does not
 *   handle a particular action, preventing broken installs or ActivityNotFoundException.
 */
@SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedPrivateApi")
class InstallerLockerHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_INSTALLER_LOCKER)

    @Volatile private var enabled: Boolean = false
    @Volatile private var targetPackage: String = ""
    @Volatile private var targetActivity: String = ""
    @Volatile private var forceComponent: Boolean = false
    @Volatile private var interceptSession: Boolean = true
    @Volatile private var interceptUninstall: Boolean = false
    @Volatile private var fixUriPermission: Boolean = true

    @Volatile private var reqIntentField: Field? = null
    @Volatile private var reqResolvedTypeField: Field? = null
    @Volatile private var reqCallingPkgField: Field? = null
    @Volatile private var reqActivityInfoField: Field? = null
    @Volatile private var reqResolveInfoField: Field? = null
    @Volatile private var reqComponentSpecifiedField: Field? = null

    fun install(cl: ClassLoader) {
        activeInstance = this
        reloadConfig()

        var hookCount = 0
        hookCount += hookActivityStarterRequest(cl)
        hookCount += hookPackageInstallerSession(cl)

        module.log(
            Log.INFO,
            TAG,
            "Installed InstallerLockerHook in system_server (hooks=$hookCount, enabled=$enabled, target=$targetPackage)",
        )
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != enabledKey &&
            !key.startsWith(HookPreferences.INSTALLER_LOCKER_KEY_PREFIX)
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
        targetPackage = runCatching {
            prefs.getString(HookPreferences.KEY_IL_TARGET_PKG, "")
        }.getOrNull().orEmpty().trim()
        targetActivity = runCatching {
            prefs.getString(HookPreferences.KEY_IL_TARGET_ACTIVITY, "")
        }.getOrNull().orEmpty().trim()
        forceComponent = runCatching {
            prefs.getBoolean(HookPreferences.KEY_IL_FORCE_COMPONENT, false)
        }.getOrDefault(false)
        interceptSession = runCatching {
            prefs.getBoolean(HookPreferences.KEY_IL_INTERCEPT_SESSION, true)
        }.getOrDefault(true)
        interceptUninstall = runCatching {
            prefs.getBoolean(HookPreferences.KEY_IL_INTERCEPT_UNINSTALL, false)
        }.getOrDefault(false)
        fixUriPermission = runCatching {
            prefs.getBoolean(HookPreferences.KEY_IL_FIX_URI_PERMISSION, true)
        }.getOrDefault(true)
    }

    private fun hookActivityStarterRequest(cl: ClassLoader): Int {
        val reqCls = loadClass(cl, CLASS_ACTIVITY_STARTER_REQUEST) ?: return 0
        resolveRequestFields(reqCls)

        var count = 0
        reqCls.declaredMethods
            .filter { it.name == "resolveActivity" && it.parameterCount == 1 }
            .forEach { method ->
                if (hookOnce(method)) {
                    runCatching {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val inst = activeInstance
                                val req = chain.thisObject
                                if (inst == null || req == null || !inst.enabled || inst.targetPackage.isEmpty()) {
                                    return@intercept chain.proceed()
                                }
                                inst.interceptResolveActivity(req) { chain.proceed() }
                            }
                        count++
                    }
                }
            }
        return count
    }

    private fun hookPackageInstallerSession(cl: ClassLoader): Int {
        val sessCls = loadClass(cl, CLASS_PACKAGE_INSTALLER_SESSION) ?: return 0
        var count = 0
        sessCls.declaredMethods
            .filter {
                it.name == "sendOnUserActionRequired" &&
                    it.parameterCount >= 4 &&
                    it.parameterTypes[0] == Context::class.java &&
                    it.parameterTypes[3] == Intent::class.java
            }
            .forEach { method ->
                if (hookOnce(method)) {
                    runCatching {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val inst = activeInstance
                                if (inst != null && inst.enabled && inst.interceptSession &&
                                    inst.targetPackage.isNotEmpty()
                                ) {
                                    val ctx = chain.getArg(0) as? Context
                                    val intent = chain.getArg(3) as? Intent
                                    if (ctx != null && intent != null) {
                                        inst.tryRedirectSessionIntent(ctx, intent)
                                    }
                                }
                                chain.proceed()
                            }
                        count++
                    }
                }
            }
        return count
    }

    private fun interceptResolveActivity(req: Any, proceed: () -> Any?): Any? {
        val intentField = reqIntentField ?: return proceed()
        val origIntent = runCatching { intentField.get(req) as? Intent }.getOrNull() ?: return proceed()

        val callingPkg = runCatching { reqCallingPkgField?.get(req) as? String }.getOrNull()
        val tgtPkg = targetPackage
        // Anti-loop guard: let the chosen installer itself freely invoke system packageinstaller or sub-activities
        if (callingPkg != null && callingPkg == tgtPkg) {
            return proceed()
        }

        val resolvedType = runCatching { reqResolvedTypeField?.get(req) as? String }.getOrNull()
        val kind = classifyIntent(origIntent, resolvedType) ?: return proceed()

        // Already targeting the locked installer without needing Force Component override
        val currentTargetPkg = origIntent.component?.packageName ?: origIntent.`package`
        if (currentTargetPkg == tgtPkg && (!forceComponent || kind != IntentKind.APK_INSTALL)) {
            if (fixUriPermission && (origIntent.data != null || origIntent.clipData != null)) {
                origIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            return proceed()
        }

        val backupIntent = Intent(origIntent)
        val backupCompSpec = runCatching { reqComponentSpecifiedField?.getBoolean(req) }.getOrNull()
        val redirected = Intent(origIntent)

        // Ensure APK VIEW intents that relied on an explicit system component without MIME type still
        // match the target installer's application/vnd.android.package-archive intent-filter.
        var setFallbackMime = false
        if (kind == IntentKind.APK_INSTALL &&
            redirected.action == Intent.ACTION_VIEW &&
            redirected.type == null &&
            resolvedType == null &&
            redirected.data != null
        ) {
            redirected.setDataAndType(redirected.data, MIME_APK)
            runCatching { reqResolvedTypeField?.set(req, MIME_APK) }
            setFallbackMime = true
        }

        val useExplicitComp = forceComponent &&
            targetActivity.isNotEmpty() &&
            kind == IntentKind.APK_INSTALL
        if (useExplicitComp) {
            redirected.setPackage(null)
            redirected.component = ComponentName(tgtPkg, targetActivity)
            runCatching { reqComponentSpecifiedField?.setBoolean(req, true) }
        } else {
            redirected.component = null
            redirected.setPackage(tgtPkg)
            runCatching { reqComponentSpecifiedField?.setBoolean(req, false) }
        }

        if (fixUriPermission && (redirected.data != null || redirected.clipData != null)) {
            redirected.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        runCatching { intentField.set(req, redirected) }
        val result = proceed()

        // Safety fallback: if the locked installer was uninstalled or doesn't support this action,
        // restore the original Intent cleanly so installs/uninstalls never break.
        val resolvedActInfo = runCatching { reqActivityInfoField?.get(req) }.getOrNull()
        if (resolvedActInfo == null) {
            runCatching {
                intentField.set(req, backupIntent)
                if (setFallbackMime) {
                    reqResolvedTypeField?.set(req, null)
                }
                reqResolveInfoField?.set(req, null)
                reqActivityInfoField?.set(req, null)
                if (backupCompSpec != null) {
                    reqComponentSpecifiedField?.setBoolean(req, backupCompSpec)
                }
            }
            return proceed()
        }
        return result
    }

    private fun tryRedirectSessionIntent(ctx: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ACTION_CONFIRM_INSTALL &&
            action != ACTION_CONFIRM_PERMISSIONS &&
            action != ACTION_CONFIRM_PRE_APPROVAL
        ) {
            return
        }
        val tgtPkg = targetPackage
        if (tgtPkg.isEmpty()) return

        // Only rewrite if the locked installer actually declares a handler for this session action
        val probe = Intent(intent).apply {
            component = null
            setPackage(tgtPkg)
        }
        val resolved = runCatching {
            ctx.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
                ?: ctx.packageManager.resolveActivity(probe, 0)
        }.getOrNull()
        if (resolved != null) {
            intent.component = null
            intent.setPackage(tgtPkg)
        }
    }

    private fun classifyIntent(intent: Intent, resolvedType: String?): IntentKind? {
        val action = intent.action ?: return null

        if (interceptSession && (
                action == ACTION_CONFIRM_INSTALL ||
                    action == ACTION_CONFIRM_PERMISSIONS ||
                    action == ACTION_CONFIRM_PRE_APPROVAL
                )
        ) {
            return IntentKind.SESSION_INSTALL
        }

        if (interceptUninstall && (
                action == Intent.ACTION_DELETE ||
                    action == Intent.ACTION_UNINSTALL_PACKAGE
                )
        ) {
            return IntentKind.UNINSTALL
        }

        if (action == Intent.ACTION_INSTALL_PACKAGE) {
            return IntentKind.APK_INSTALL
        }

        if (action == Intent.ACTION_VIEW) {
            val mime = intent.type ?: resolvedType
            if (MIME_APK.equals(mime, ignoreCase = true)) {
                return IntentKind.APK_INSTALL
            }
            val data = intent.data
            if (data != null && isApkUriTargetedAtInstaller(intent, data)) {
                return IntentKind.APK_INSTALL
            }
        }

        return null
    }

    private fun isApkUriTargetedAtInstaller(intent: Intent, data: Uri): Boolean {
        val scheme = data.scheme?.lowercase() ?: return false
        if (scheme != "content" && scheme != "file") return false
        val path = (data.lastPathSegment ?: data.path ?: "").lowercase()
        val isApkName = path.endsWith(".apk") ||
            path.endsWith(".apks") ||
            path.endsWith(".apkm") ||
            path.endsWith(".xapk")
        if (!isApkName) return false
        val targetPkg = intent.component?.packageName ?: intent.`package`
        // Redirect if no package set (standard file open) OR explicitly targeting system/Vivo installer
        return targetPkg == null ||
            targetPkg == PKG_SYSTEM_INSTALLER ||
            targetPkg == PKG_GOOGLE_INSTALLER ||
            targetPkg == PKG_VIVO_APPSTORE ||
            targetPkg == PKG_BBK_APPSTORE
    }

    private fun resolveRequestFields(reqCls: Class<*>) {
        reqIntentField = findField(reqCls, "intent")
        reqResolvedTypeField = findField(reqCls, "resolvedType")
        reqCallingPkgField = findField(reqCls, "callingPackage")
        reqActivityInfoField = findField(reqCls, "activityInfo")
        reqResolveInfoField = findField(reqCls, "resolveInfo")
        reqComponentSpecifiedField = findField(reqCls, "componentSpecified")
    }

    private fun findField(cls: Class<*>, name: String): Field? =
        runCatching { cls.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()

    private fun loadClass(cl: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, cl) }.getOrNull()

    private fun hookOnce(method: Method): Boolean {
        method.isAccessible = true
        return hookedMethods.add(method)
    }

    private enum class IntentKind {
        APK_INSTALL,
        SESSION_INSTALL,
        UNINSTALL,
    }

    companion object {
        private const val TAG = "OriginHooks/InstallerLocker"

        private const val CLASS_ACTIVITY_STARTER_REQUEST = "com.android.server.wm.ActivityStarter\$Request"
        private const val CLASS_PACKAGE_INSTALLER_SESSION = "com.android.server.pm.PackageInstallerSession"

        private const val MIME_APK = "application/vnd.android.package-archive"
        private const val ACTION_CONFIRM_INSTALL = "android.content.pm.action.CONFIRM_INSTALL"
        private const val ACTION_CONFIRM_PERMISSIONS = "android.content.pm.action.CONFIRM_PERMISSIONS"
        private const val ACTION_CONFIRM_PRE_APPROVAL = "android.content.pm.action.CONFIRM_PRE_APPROVAL"

        private const val PKG_SYSTEM_INSTALLER = "com.android.packageinstaller"
        private const val PKG_GOOGLE_INSTALLER = "com.google.android.packageinstaller"
        private const val PKG_VIVO_APPSTORE = "com.vivo.appstore"
        private const val PKG_BBK_APPSTORE = "com.bbk.appstore"

        @Volatile private var activeInstance: InstallerLockerHook? = null
        private val hookedMethods: MutableSet<Method> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    }
}
