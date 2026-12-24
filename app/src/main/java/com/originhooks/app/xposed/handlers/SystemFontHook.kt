package com.originhooks.app.xposed.handlers

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.system.Os
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Feature #38: System Font Manager & Live Typography Controller (`system_server`).
 *
 * Dual OriginOS 5 (API 35) & OriginOS 6 (API 36) compatible:
 * - Captures ActivityManagerService & system Context on startup (with Hot Reload state persistence).
 * - Streams custom patched TTF via `openRemoteFile("custom_system_font.ttf")` into `/data/vfonts/`
 *   when SELinux permits `system_server`, or signals `need_root:<nonce>` so the app performs the
 *   `/data/vfonts` symlink update via root and triggers `reload_only`.
 * - Triggers instant zero-reboot system-wide font reload by incrementing Vivo's
 *   `Configuration.typefaceChanged` (+0.01f) via `IActivityManager.updatePersistentConfiguration`
 *   (with `fontScale` micro-step fallback on ROMs lacking `typefaceChanged`).
 * - Applies fine `font_scale`, `font_weight_adjustment`, and `persist.system.vivo.fontsize` live.
 */
class SystemFontHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_SYSTEM_FONT)

    @Volatile private var amsInstance: Any? = null
    @Volatile private var systemContext: Context? = null
    @Volatile private var lastProcessedToken: String = ""
    @Volatile private var tornDown: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())

    fun install(classLoader: ClassLoader) {
        tornDown = false
        hookActivityManagerService(classLoader)
    }

    fun exportState(out: MutableMap<String, Any>) {
        amsInstance?.let { out["sf_ams"] = it }
        systemContext?.let { out["sf_ctx"] = it }
        if (lastProcessedToken.isNotEmpty()) out["sf_last_token"] = lastProcessedToken
    }

    fun restoreState(saved: Map<*, *>) {
        tornDown = false
        amsInstance = saved["sf_ams"]
        systemContext = saved["sf_ctx"] as? Context
        lastProcessedToken = (saved["sf_last_token"] as? String).orEmpty()
    }

    fun cleanupForHotReload() {
        tornDown = true
        mainHandler.removeCallbacksAndMessages(null)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (tornDown) return
        if (key == HookPreferences.KEY_SF_APPLY_REQUEST) {
            val raw = runCatching { prefsProvider()?.getString(key, null) }.getOrNull().orEmpty()
            if (raw.isNotEmpty()) {
                mainHandler.post { handleApplyRequest(raw) }
            }
        }
    }

    private fun hookActivityManagerService(classLoader: ClassLoader) {
        val amsClass = runCatching {
            Class.forName("com.android.server.am.ActivityManagerService", false, classLoader)
        }.getOrNull() ?: return

        var hooked = 0
        for (m in amsClass.declaredMethods) {
            if (m.name == "systemReady" || m.name == "finishBooting") {
                runCatching {
                    module.hook(m).intercept { chain ->
                        captureAms(chain.thisObject)
                        chain.proceed()
                    }
                    hooked++
                }
            }
        }
        // Fallback hook on updatePersistentConfiguration to capture live AMS even after Hot Reload
        if (hooked == 0) {
            for (m in amsClass.declaredMethods) {
                if (m.name == "updatePersistentConfiguration") {
                    runCatching {
                        module.hook(m).intercept { chain ->
                            captureAms(chain.thisObject)
                            chain.proceed()
                        }
                        hooked++
                    }
                }
            }
        }
        module.log(Log.INFO, TAG, "Installed SystemFontHook on ActivityManagerService ($hooked hooks)")
    }

    private fun captureAms(ams: Any?) {
        if (ams == null) return
        if (amsInstance == null) amsInstance = ams
        if (systemContext == null) {
            systemContext = extractContext(ams) ?: resolveSystemContext()
        }
    }

    private fun extractContext(obj: Any): Context? {
        var cls: Class<*>? = obj.javaClass
        while (cls != null && cls != Any::class.java) {
            for (name in arrayOf("mContext", "mUiContext")) {
                val ctx = runCatching {
                    val f = cls!!.getDeclaredField(name)
                    f.isAccessible = true
                    f.get(obj) as? Context
                }.getOrNull()
                if (ctx != null) return ctx
            }
            cls = cls.superclass
        }
        return null
    }

    private fun resolveSystemContext(): Context? {
        return runCatching {
            val atClass = Class.forName("android.app.ActivityThread")
            val at = atClass.getMethod("currentActivityThread").invoke(null) ?: return null
            (atClass.getMethod("getSystemContext").invoke(at) as? Context)
                ?: (atClass.getMethod("getSystemUiContext").invoke(at) as? Context)
        }.getOrNull()
    }

    private fun handleApplyRequest(raw: String) {
        if (tornDown) return
        val parts = raw.split('|')
        if (parts.size < 2) return
        val nonce = parts[0].trim()
        val action = parts[1].trim()
        if (nonce.isEmpty() || nonce == lastProcessedToken) return
        lastProcessedToken = nonce

        // Only require main feature toggle when applying custom fonts; always allow restore/reload/typography
        val featureOn = runCatching {
            prefsProvider()?.getBoolean(enabledKey, false) ?: false
        }.getOrDefault(false)
        if (!featureOn && action == ACTION_APPLY_CUSTOM) {
            publishStatus("disabled:$nonce")
            return
        }

        val ctx = systemContext ?: resolveSystemContext().also { systemContext = it }
        if (ctx == null) {
            module.log(Log.WARN, TAG, "SystemFont action=$action aborted: systemContext unavailable")
            publishStatus("err_ctx:$nonce")
            return
        }

        val token = Binder.clearCallingIdentity()
        try {
            when (action) {
                ACTION_APPLY_CUSTOM -> {
                    val displayName = parts.getOrNull(2)?.ifBlank { "Custom Font" } ?: "Custom Font"
                    // Use a unique rotating filename per apply so Typeface.updateOnlineFont()'s
                    // `!path.equals(mLastFontPath)` check ALWAYS reloads live across all running apps!
                    val targetPath = buildActiveFontPath(nonce)
                    val copied = copyRemoteFontToVfonts(targetPath)
                    if (!copied) {
                        publishStatus("need_root:$nonce")
                        return
                    }
                    val linked = updateVfontsSymlinks(targetPath, FONTS_ONLINE_XML)
                    if (!linked) {
                        publishStatus("need_root:$nonce")
                        return
                    }
                    cleanupOldActiveFonts(keepPath = targetPath)
                    writeVivoFontSettings(ctx, fontType = 1, fontName = displayName)
                    val reloaded = reloadSystemFontLive(ctx)
                    publishStatus(if (reloaded) "ok:$nonce" else "err_reload:$nonce")
                }

                ACTION_APPLY_BUILTIN -> {
                    val romPath = parts.getOrNull(2).orEmpty().trim()
                    val displayName = parts.getOrNull(3)?.ifBlank { "vivo Sans" } ?: "vivo Sans"
                    val isDefault = parts.getOrNull(4) == "1"
                    if (romPath.isEmpty() || !File(romPath).isFile) {
                        publishStatus("err_missing:$nonce")
                        return
                    }
                    val xmlTarget = if (isDefault) FONTS_DEFAULT_XML else FONTS_ONLINE_XML
                    val linked = updateVfontsSymlinks(romPath, xmlTarget)
                    if (!linked) {
                        publishStatus("need_root:$nonce")
                        return
                    }
                    cleanupOldActiveFonts(keepPath = null)
                    writeVivoFontSettings(ctx, fontType = if (isDefault) 0 else 1, fontName = displayName)
                    val reloaded = reloadSystemFontLive(ctx)
                    publishStatus(if (reloaded) "ok:$nonce" else "err_reload:$nonce")
                }

                ACTION_RELOAD_ONLY -> {
                    val displayName = parts.getOrNull(2).orEmpty()
                    val fontType = parts.getOrNull(3)?.toIntOrNull()
                    if (fontType != null && displayName.isNotEmpty()) {
                        writeVivoFontSettings(ctx, fontType = fontType, fontName = displayName)
                    }
                    val reloaded = reloadSystemFontLive(ctx)
                    publishStatus(if (reloaded) "ok:$nonce" else "err_reload:$nonce")
                }

                ACTION_APPLY_TYPOGRAPHY -> {
                    val scale = parts.getOrNull(2)?.toFloatOrNull()?.coerceIn(0.70f, 1.50f)
                    val weightAdj = parts.getOrNull(3)?.toIntOrNull()?.coerceIn(0, 300)
                    val vivoWeight = parts.getOrNull(4)?.toIntOrNull()?.coerceIn(100, 900)
                    val status = applySystemTypography(ctx, scale, weightAdj, vivoWeight)
                    publishStatus("$status:$nonce")
                }

                else -> publishStatus("err_unknown:$nonce")
            }
        } catch (t: Throwable) {
            module.log(Log.WARN, TAG, "handleApplyRequest($action) failed: ${t.message}")
            publishStatus("err:${t.javaClass.simpleName}:$nonce")
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun copyRemoteFontToVfonts(destPath: String): Boolean {
        return runCatching {
            val pfd: ParcelFileDescriptor = module.openRemoteFile(REMOTE_SYSTEM_FONT_FILE)
            val tmpFile = File("$destPath.tmp")
            val dstFile = File(destPath)
            pfd.use { fd ->
                FileInputStream(fd.fileDescriptor).use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(32 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            total += n
                            if (total > MAX_FONT_BYTES) {
                                tmpFile.delete()
                                return@runCatching false
                            }
                        }
                        output.flush()
                    }
                }
            }
            if (tmpFile.length() < 1024L) {
                tmpFile.delete()
                return@runCatching false
            }
            Os.chmod(tmpFile.absolutePath, 0b110_100_100) // 0644
            if (!tmpFile.renameTo(dstFile)) {
                tmpFile.copyTo(dstFile, overwrite = true)
                tmpFile.delete()
            }
            Os.chmod(dstFile.absolutePath, 0b110_100_100) // 0644
            true
        }.onFailure { err ->
            module.log(Log.INFO, TAG, "Direct system_server write to /data/vfonts unavailable (${err.message}); app will use root fallback")
        }.getOrDefault(false)
    }

    /**
     * Safely unlinks stale `OriginHooks_Active*.ttf` / `.tmp` files one-by-one (POSIX-safe while
     * other processes still hold an mmap FD to the previous inode; never recursive).
     */
    private fun cleanupOldActiveFonts(keepPath: String?) {
        runCatching {
            val dir = File(VFONT_DIR)
            val files = dir.listFiles() ?: return
            for (f in files) {
                val name = f.name
                if ((name.startsWith("OriginHooks_Active") && (name.endsWith(".ttf") || name.endsWith(".tmp"))) &&
                    f.absolutePath != keepPath &&
                    f.isFile
                ) {
                    runCatching { f.delete() }
                }
            }
        }
    }

    private fun updateVfontsSymlinks(fontTarget: String, xmlTarget: String): Boolean {
        return runCatching {
            replaceSymlink(VFONT_LINK_PATH, fontTarget)
            if (File(xmlTarget).exists()) {
                replaceSymlink(VFONT_XML_LINK_PATH, xmlTarget)
            }
            true
        }.onFailure { err ->
            module.log(Log.INFO, TAG, "Direct symlink update failed (${err.message})")
        }.getOrDefault(false)
    }

    private fun replaceSymlink(linkPath: String, targetPath: String) {
        val tmpLink = "$linkPath.oh_tmp"
        runCatching { Os.remove(tmpLink) }
        Os.symlink(targetPath, tmpLink)
        Os.rename(tmpLink, linkPath)
    }

    private fun writeVivoFontSettings(ctx: Context, fontType: Int, fontName: String) {
        val cr = ctx.contentResolver
        runCatching { Settings.System.putInt(cr, "cur_font_type", fontType) }
        runCatching { Settings.Secure.putInt(cr, "cur_font_type", fontType) }
        runCatching { Settings.Global.putString(cr, "cur_using_font_name", fontName) }
    }

    private fun applySystemTypography(
        ctx: Context,
        fontScale: Float?,
        weightAdj: Int?,
        vivoWeight: Int?,
    ): String {
        val cr = ctx.contentResolver
        if (fontScale != null) {
            runCatching { Settings.System.putFloat(cr, Settings.System.FONT_SCALE, fontScale) }
            runCatching { Settings.System.putFloat(cr, "font_scale_big", fontScale) }
        }
        if (weightAdj != null) {
            runCatching { Settings.Secure.putInt(cr, "font_weight_adjustment", weightAdj) }
        }
        var vivoWeightOk = true
        if (vivoWeight != null) {
            vivoWeightOk = runCatching {
                val spClass = Class.forName("android.os.SystemProperties")
                spClass.getMethod("set", String::class.java, String::class.java)
                    .invoke(null, "persist.system.vivo.fontsize", vivoWeight.toString())
                val verified = spClass.getMethod("getInt", String::class.java, Int::class.javaPrimitiveType)
                    .invoke(null, "persist.system.vivo.fontsize", -1) as? Int
                verified == vivoWeight
            }.getOrDefault(false)
        }
        val reloaded = reloadSystemFontLive(ctx, explicitFontScale = fontScale, explicitWeightAdj = weightAdj)
        if (!vivoWeightOk) return "need_root"
        return if (reloaded) "ok" else "err_typo"
    }

    private fun reloadSystemFontLive(
        ctx: Context,
        explicitFontScale: Float? = null,
        explicitWeightAdj: Int? = null,
    ): Boolean {
        val am = resolveActivityManager() ?: return false
        return runCatching {
            val getConfig = am.javaClass.getMethod("getConfiguration")
            val currentCfg = getConfig.invoke(am) as? Configuration ?: return@runCatching false
            val newCfg = Configuration(currentCfg)

            if (explicitFontScale != null) {
                newCfg.fontScale = explicitFontScale
            }
            if (explicitWeightAdj != null) {
                runCatching {
                    val f = Configuration::class.java.getField("fontWeightAdjustment")
                    f.setInt(newCfg, explicitWeightAdj)
                }
            }

            // OriginOS 5 (API 35) & OriginOS 6 (API 36) live reload trigger: Configuration.typefaceChanged
            val bumpedTypeface = runCatching {
                val tfField = Configuration::class.java.getField("typefaceChanged")
                val oldVal = tfField.getFloat(newCfg)
                var nextVal = oldVal + 0.01f
                if (nextVal > 100f || nextVal <= 0f) nextVal = 0.01f
                tfField.setFloat(newCfg, nextVal)
                true
            }.getOrDefault(false)

            val updateMethod = am.javaClass.getMethod("updatePersistentConfiguration", Configuration::class.java)

            if (bumpedTypeface) {
                updateMethod.invoke(am, newCfg)
            } else {
                // Fallback for ROMs without Configuration.typefaceChanged: micro-step fontScale
                val targetScale = newCfg.fontScale
                val stepScale = if (targetScale < 1.49f) targetScale + 0.0001f else targetScale - 0.0001f
                newCfg.fontScale = stepScale
                updateMethod.invoke(am, newCfg)
                mainHandler.postDelayed({
                    if (tornDown) return@postDelayed
                    val t2 = Binder.clearCallingIdentity()
                    try {
                        val restoreCfg = Configuration(getConfig.invoke(am) as Configuration)
                        restoreCfg.fontScale = targetScale
                        updateMethod.invoke(am, restoreCfg)
                    } catch (_: Throwable) {
                    } finally {
                        Binder.restoreCallingIdentity(t2)
                    }
                }, 160L)
            }

            runCatching {
                ctx.sendBroadcast(Intent(ACTION_VIVO_FONT_CHANGED))
            }
            module.log(Log.INFO, TAG, "Live system font reload dispatched (typefaceField=$bumpedTypeface)")
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "reloadSystemFontLive failed: ${err.message}")
        }.getOrDefault(false)
    }

    private fun resolveActivityManager(): Any? {
        amsInstance?.let { return it }
        return runCatching {
            ActivityManager::class.java.getMethod("getService").invoke(null)
        }.getOrNull() ?: runCatching {
            val amn = Class.forName("android.app.ActivityManagerNative")
            amn.getMethod("getDefault").invoke(null)
        }.getOrNull()
    }

    private fun publishStatus(value: String) {
        val ctx = systemContext ?: resolveSystemContext() ?: return
        runCatching {
            Settings.Global.putString(ctx.contentResolver, SETTINGS_FONT_STATUS_KEY, value)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/SystemFont"

        const val REMOTE_SYSTEM_FONT_FILE = "custom_system_font.ttf"
        const val REMOTE_STATUSBAR_FONT_FILE = "custom_sb_font.ttf"
        const val SETTINGS_FONT_STATUS_KEY = "originhooks_font_status"

        const val VFONT_DIR = "/data/vfonts"
        const val VFONT_LINK_PATH = "/data/vfonts/VivoFont.ttf"
        const val VFONT_XML_LINK_PATH = "/data/vfonts/fonts.xml"
        const val ACTIVE_CUSTOM_FONT_PREFIX = "OriginHooks_Active_"

        fun buildActiveFontPath(nonce: String): String {
            val clean = nonce.replace(Regex("[^A-Za-z0-9_]"), "").take(24)
                .ifEmpty { System.currentTimeMillis().toString() }
            return "$VFONT_DIR/$ACTIVE_CUSTOM_FONT_PREFIX$clean.ttf"
        }

        const val FONTS_DEFAULT_XML = "/system/etc/fonts_default.xml"
        const val FONTS_ONLINE_XML = "/system/etc/fonts_online.xml"
        const val DEFAULT_VIVO_SANS_PATH = "/system/fonts/DroidSansFallbackBBK.ttf"
        const val ACTION_VIVO_FONT_CHANGED = "com.bbk.theme.ACTION_FONT_CHANGED"

        const val ACTION_APPLY_CUSTOM = "apply_custom"
        const val ACTION_APPLY_BUILTIN = "apply_builtin"
        const val ACTION_RELOAD_ONLY = "reload_only"
        const val ACTION_APPLY_TYPOGRAPHY = "apply_typography"

        private const val MAX_FONT_BYTES = 45L * 1024L * 1024L
    }
}
