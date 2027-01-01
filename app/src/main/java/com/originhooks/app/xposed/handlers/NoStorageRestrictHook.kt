package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.os.Binder
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Storage Folder Restriction Bypass — Dual-Layer (OriginOS 5 / 6 / 7 — Android 15 / 16 / 17):
 *
 * Layer 1 — Direct POSIX Access (no SAF, no root) inside `system_server`:
 * - Hooks `com.android.server.StorageManagerService.getMountModeInternal(int uid, String packageName)`.
 * - Upgrades `MOUNT_EXTERNAL_DEFAULT (1)` / `MOUNT_EXTERNAL_INSTALLER (2)` to
 *   `MOUNT_EXTERNAL_ANDROID_WRITABLE (4)` for either:
 *     (a) Any app holding Android's "All Files Access" (`MANAGE_EXTERNAL_STORAGE`, e.g. X-plore,
 *         MT Manager, RAR, ZArchiver, Solid Explorer, MiXplorer...), OR
 *     (b) User-selected Whitelist apps only.
 * - Because both Zygote mount namespaces AND `MediaProvider` FUSE (`isMountModeAllowedPrivatePathAccess`)
 *   query `StorageManagerService.getExternalStorageMountMode()`, this single `system_server` hook
 *   grants full direct read/write to `/sdcard/Android/data` and `/sdcard/Android/obb` without
 *   needing `com.android.providers.media.module` in LSPosed scope.
 *
 * Layer 2 — SAF / DocumentsUI Bypass (inspired by NoStorageRestrict):
 * - In `com.android.externalstorage` (`ExternalStorageProvider`):
 *     `shouldBlockDirectoryFromTree(String)` (fallback `shouldBlockFromTree`) -> `false`
 *     `shouldHideDocument(String)` -> `false`
 * - In `com.android.documentsui` & `com.google.android.documentsui`:
 *     `ActivityConfig.managedModeEnabled` & `files.Config.managedModeEnabled` -> `true`
 *
 * Live RemotePreferences toggle + full LSPosed Hot Reload safety.
 */
class NoStorageRestrictHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT)

    @Volatile private var enabled: Boolean = false
    @Volatile private var safBypassEnabled: Boolean = true
    @Volatile private var directAccessEnabled: Boolean = true
    @Volatile private var directMode: String = HookPreferences.NSR_DIRECT_MODE_ALL_MANAGERS
    @Volatile private var directWhitelist: Set<String> = emptySet()
    @Volatile private var cleanedUp: Boolean = false

    // Cached reflection handles for StorageManagerService (cleared on cleanupForHotReload)
    @Volatile private var cachedSmiField: Field? = null
    @Volatile private var cachedHasExtAccessMethod: Method? = null
    @Volatile private var cachedPmField: Field? = null
    @Volatile private var cachedGetPkgsForUidMethod: Method? = null

    fun installSystemServer(classLoader: ClassLoader) {
        cleanedUp = false
        reloadConfig()

        val smsCls = runCatching {
            classLoader.loadClass(CLS_STORAGE_MANAGER_SERVICE)
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "StorageManagerService class not found: ${err.message}")
        }.getOrNull() ?: return

        val method = runCatching {
            smsCls.declaredMethods.firstOrNull { m ->
                m.name == "getMountModeInternal" &&
                    m.parameterTypes.size == 2 &&
                    m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    m.parameterTypes[1] == String::class.java
            }
        }.getOrNull()

        if (method == null) {
            module.log(Log.WARN, TAG, "StorageManagerService.getMountModeInternal(int, String) not found")
            return
        }

        runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val raw = chain.proceed()
                    val baseMode = raw as? Int ?: return@intercept raw
                    if (cleanedUp || !enabled || !directAccessEnabled) {
                        return@intercept baseMode
                    }
                    // Only upgrade normal/installer app mount modes; never touch NONE (0),
                    // PASS_THROUGH (3, MediaProvider), or already-writable (4).
                    if (baseMode != MOUNT_EXTERNAL_DEFAULT && baseMode != MOUNT_EXTERNAL_INSTALLER) {
                        return@intercept baseMode
                    }
                    val uid = chain.args.getOrNull(0) as? Int ?: return@intercept baseMode
                    val appId = uid % PER_USER_RANGE
                    if (appId < FIRST_APPLICATION_UID) {
                        return@intercept baseMode
                    }
                    val sms = chain.thisObject ?: return@intercept baseMode
                    val argPkg = (chain.args.getOrNull(1) as? String)?.takeIf { it.isNotEmpty() }
                    if (shouldGrantAndroidWritable(sms, uid, argPkg)) {
                        MOUNT_EXTERNAL_ANDROID_WRITABLE
                    } else {
                        baseMode
                    }
                }
            module.log(
                Log.INFO,
                TAG,
                "Installed NoStorageRestrictHook in system_server (enabled=$enabled, direct=$directAccessEnabled, mode=$directMode)",
            )
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed hooking StorageManagerService.getMountModeInternal: ${err.message}")
        }
    }

    fun installExternalStorage(classLoader: ClassLoader) {
        cleanedUp = false
        reloadConfig()

        val providerCls = runCatching {
            classLoader.loadClass(CLS_EXTERNAL_STORAGE_PROVIDER)
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "ExternalStorageProvider class not found: ${err.message}")
        }.getOrNull() ?: return

        var hookedCount = 0

        // Primary Android 14/15/16/17 folder tree restriction check
        val blockTreeMethod = findSingleStringBoolMethod(providerCls, "shouldBlockDirectoryFromTree")
            ?: findSingleStringBoolMethod(providerCls, "shouldBlockFromTree")
        if (blockTreeMethod != null) {
            if (hookSafReturnConstantBoolean(blockTreeMethod, returnValue = false)) {
                hookedCount++
                module.log(Log.INFO, TAG, "Hooked ExternalStorageProvider.${blockTreeMethod.name}(String)")
            }
        } else {
            module.log(Log.WARN, TAG, "Neither shouldBlockDirectoryFromTree nor shouldBlockFromTree found")
        }

        // Hidden Android/data & Android/obb directory check
        val hideDocMethod = findSingleStringBoolMethod(providerCls, "shouldHideDocument")
        if (hideDocMethod != null) {
            if (hookSafReturnConstantBoolean(hideDocMethod, returnValue = false)) {
                hookedCount++
                module.log(Log.INFO, TAG, "Hooked ExternalStorageProvider.shouldHideDocument(String)")
            }
        } else {
            module.log(Log.WARN, TAG, "ExternalStorageProvider.shouldHideDocument(String) not found")
        }

        module.log(
            Log.INFO,
            TAG,
            "Installed NoStorageRestrictHook in ExternalStorage (hooked=$hookedCount, enabled=$enabled, saf=$safBypassEnabled)",
        )
    }

    fun installDocumentsUi(classLoader: ClassLoader, packageName: String) {
        cleanedUp = false
        reloadConfig()

        var hookedCount = 0

        // Base ActivityConfig (used by picker.Config and any subclass that doesn't override)
        val activityConfigCls = runCatching {
            classLoader.loadClass(CLS_ACTIVITY_CONFIG)
        }.getOrNull()
        if (activityConfigCls != null) {
            val method = findManagedModeMethod(activityConfigCls)
            if (method != null && hookSafReturnConstantBoolean(method, returnValue = true)) {
                hookedCount++
                module.log(Log.INFO, TAG, "Hooked ActivityConfig.managedModeEnabled in $packageName")
            }
        }

        // Files app concrete Config override (covers nested Downloads & restricted folders)
        val filesConfigCls = runCatching {
            classLoader.loadClass(CLS_FILES_CONFIG)
        }.getOrNull()
        if (filesConfigCls != null) {
            val method = findManagedModeMethod(filesConfigCls)
            if (method != null && hookSafReturnConstantBoolean(method, returnValue = true)) {
                hookedCount++
                module.log(Log.INFO, TAG, "Hooked files.Config.managedModeEnabled in $packageName")
            }
        }

        module.log(
            Log.INFO,
            TAG,
            "Installed NoStorageRestrictHook in $packageName (hooked=$hookedCount, enabled=$enabled, saf=$safBypassEnabled)",
        )
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_NSR_SAF_ENABLED ||
            key == HookPreferences.KEY_NSR_DIRECT_ENABLED ||
            key == HookPreferences.KEY_NSR_DIRECT_MODE ||
            key == HookPreferences.KEY_NSR_DIRECT_WHITELIST
        ) {
            reloadConfig()
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        cachedSmiField = null
        cachedHasExtAccessMethod = null
        cachedPmField = null
        cachedGetPkgsForUidMethod = null
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        safBypassEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_NSR_SAF_ENABLED, true)
        }.getOrDefault(true)
        directAccessEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_NSR_DIRECT_ENABLED, true)
        }.getOrDefault(true)
        directMode = runCatching {
            when (prefs.getString(HookPreferences.KEY_NSR_DIRECT_MODE, HookPreferences.NSR_DIRECT_MODE_ALL_MANAGERS)) {
                HookPreferences.NSR_DIRECT_MODE_WHITELIST -> HookPreferences.NSR_DIRECT_MODE_WHITELIST
                else -> HookPreferences.NSR_DIRECT_MODE_ALL_MANAGERS
            }
        }.getOrDefault(HookPreferences.NSR_DIRECT_MODE_ALL_MANAGERS)
        directWhitelist = parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_NSR_DIRECT_WHITELIST, "").orEmpty() }
                .getOrDefault(""),
        )
    }

    private fun parsePackageSet(raw: String): Set<String> {
        if (raw.isBlank()) return emptySet()
        return raw.split(',', '\n', ';', ' ')
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    private fun shouldGrantAndroidWritable(sms: Any, uid: Int, argPkg: String?): Boolean {
        val candidates = if (argPkg != null) {
            arrayOf(argPkg)
        } else {
            resolvePackagesForUid(sms, uid)
        }
        if (candidates.isEmpty()) return false

        return when (directMode) {
            HookPreferences.NSR_DIRECT_MODE_WHITELIST -> {
                val allowed = directWhitelist
                if (allowed.isEmpty()) return false
                candidates.any { it in allowed }
            }
            else -> {
                // Default: any app already granted Android's "All Files Access" (MANAGE_EXTERNAL_STORAGE)
                candidates.any { pkg -> hasExternalStorageAccess(sms, uid, pkg) }
            }
        }
    }

    private fun hasExternalStorageAccess(sms: Any, uid: Int, pkg: String): Boolean {
        val token = Binder.clearCallingIdentity()
        return try {
            val smiField = cachedSmiField ?: findFieldInHierarchy(sms.javaClass, "mStorageManagerInternal")?.also {
                it.isAccessible = true
                cachedSmiField = it
            } ?: return false
            val smi = smiField.get(sms) ?: return false
            val method = cachedHasExtAccessMethod ?: runCatching {
                smi.javaClass.getMethod(
                    "hasExternalStorageAccess",
                    Int::class.javaPrimitiveType,
                    String::class.java,
                ).also {
                    it.isAccessible = true
                    cachedHasExtAccessMethod = it
                }
            }.getOrNull() ?: return false
            (method.invoke(smi, uid, pkg) as? Boolean) == true
        } catch (_: Throwable) {
            false
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun resolvePackagesForUid(sms: Any, uid: Int): Array<String> {
        val token = Binder.clearCallingIdentity()
        return try {
            val pmField = cachedPmField ?: findFieldInHierarchy(sms.javaClass, "mIPackageManager")?.also {
                it.isAccessible = true
                cachedPmField = it
            } ?: return emptyArray()
            val pm = pmField.get(sms) ?: return emptyArray()
            val method = cachedGetPkgsForUidMethod ?: runCatching {
                pm.javaClass.getMethod("getPackagesForUid", Int::class.javaPrimitiveType).also {
                    it.isAccessible = true
                    cachedGetPkgsForUidMethod = it
                }
            }.getOrNull() ?: return emptyArray()
            @Suppress("UNCHECKED_CAST")
            (method.invoke(pm, uid) as? Array<String>) ?: emptyArray()
        } catch (_: Throwable) {
            emptyArray()
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun findFieldInHierarchy(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name) }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    private fun findSingleStringBoolMethod(cls: Class<*>, name: String): Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val match = runCatching {
                cur.declaredMethods.firstOrNull { m ->
                    m.name == name &&
                        m.parameterTypes.size == 1 &&
                        m.parameterTypes[0] == String::class.java
                }
            }.getOrNull()
            if (match != null) return match
            cur = cur.superclass
        }
        return null
    }

    private fun findManagedModeMethod(cls: Class<*>): Method? {
        return runCatching {
            cls.declaredMethods.firstOrNull { m ->
                m.name == "managedModeEnabled" && m.parameterTypes.size == 1
            }
        }.getOrNull()
    }

    private fun hookSafReturnConstantBoolean(method: Method, returnValue: Boolean): Boolean {
        return runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || !enabled || !safBypassEnabled) {
                        return@intercept chain.proceed()
                    }
                    returnValue
                }
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed hooking ${method.declaringClass.simpleName}.${method.name}: ${err.message}")
        }.getOrDefault(false)
    }

    companion object {
        private const val TAG = "OriginHooks/NoStorageRestrict"
        private const val CLS_STORAGE_MANAGER_SERVICE = "com.android.server.StorageManagerService"
        private const val CLS_EXTERNAL_STORAGE_PROVIDER = "com.android.externalstorage.ExternalStorageProvider"
        private const val CLS_ACTIVITY_CONFIG = "com.android.documentsui.ActivityConfig"
        private const val CLS_FILES_CONFIG = "com.android.documentsui.files.Config"

        private const val MOUNT_EXTERNAL_DEFAULT = 1
        private const val MOUNT_EXTERNAL_INSTALLER = 2
        private const val MOUNT_EXTERNAL_ANDROID_WRITABLE = 4

        private const val PER_USER_RANGE = 100_000
        private const val FIRST_APPLICATION_UID = 10_000
    }
}
