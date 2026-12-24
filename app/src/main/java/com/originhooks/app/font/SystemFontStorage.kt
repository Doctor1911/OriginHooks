package com.originhooks.app.font

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.system.Os
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.xposed.handlers.SystemFontHook
import io.github.libxposed.service.XposedService
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

sealed interface FontActionResult {
    data class Success(val usedRootFallback: Boolean = false) : FontActionResult
    data class Failed(val reason: String) : FontActionResult
}

/**
 * Manages the user's local OriginHooks Font Library, live preview patch cache,
 * built-in ROM stock font discovery (OriginOS 5 & 6), and live application via
 * `SystemFontHook` (LSPosed `system_server`) with transparent `su` fallback if
 * SELinux restricts `system_server` from writing `/data/vfonts`.
 */
object SystemFontStorage {

    private const val DIR_NAME = "custom_fonts"
    private const val INDEX_FILE = "library.json"
    private const val PREVIEW_CACHE_PREFIX = "preview_"
    private const val STAGED_FILE = "staged_apply.ttf"
    private const val MAX_IMPORT_BYTES = 45L * 1024L * 1024L

    private fun rootDir(context: Context): File = File(context.filesDir, DIR_NAME).apply {
        if (!exists()) mkdirs()
    }

    private fun indexFile(context: Context): File = File(rootDir(context), INDEX_FILE)

    fun fontFile(context: Context, entry: SavedFontEntry): File = File(rootDir(context), entry.fileName)

    fun listBuiltinRomFonts(): List<BuiltinRomFont> {
        val candidates = listOf(
            BuiltinRomFont(
                id = "rom_vivo_sans",
                displayName = "vivo Sans (Default)",
                path = "/system/fonts/DroidSansFallbackBBK.ttf",
                isDefaultVivoSans = true,
            ),
            BuiltinRomFont(
                id = "rom_roboto",
                displayName = "Roboto (Android)",
                path = "/system/fonts/Roboto-Regular.ttf",
                isDefaultVivoSans = false,
            ),
            BuiltinRomFont(
                id = "rom_vivo_sans_en",
                displayName = "vivo Sans EN (VF)",
                path = "/system/fonts/vivoSansENVF.ttf",
                isDefaultVivoSans = false,
            ),
            BuiltinRomFont(
                id = "rom_vivotype",
                displayName = "vivoType",
                path = "/system/fonts/vivotype-Regular.ttf",
                isDefaultVivoSans = false,
            ),
        )
        return candidates.filter { File(it.path).isFile }
    }

    fun loadLibrary(context: Context): List<SavedFontEntry> {
        val file = indexFile(context)
        if (!file.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val list = ArrayList<SavedFontEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val fileName = o.optString("fileName", "")
                if (fileName.isBlank() || !File(rootDir(context), fileName).isFile) continue
                list.add(
                    SavedFontEntry(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        displayName = o.optString("displayName", fileName),
                        fileName = fileName,
                        addedAtMs = o.optLong("addedAtMs", 0L),
                        sizeBytes = o.optLong("sizeBytes", 0L),
                        isVariable = o.optBoolean("isVariable", false),
                        wghtMin = o.optInt("wghtMin", 400),
                        wghtDefault = o.optInt("wghtDefault", 400),
                        wghtMax = o.optInt("wghtMax", 400),
                        vnNfcCovered = o.optInt("vnNfcCovered", 0),
                        missingNfdMarksCount = o.optInt("missingNfdMarksCount", 0),
                        hasWidePunct = o.optBoolean("hasWidePunct", false),
                    ),
                )
            }
            list.sortedByDescending { it.addedAtMs }
        }.getOrDefault(emptyList())
    }

    private fun saveLibrary(context: Context, entries: List<SavedFontEntry>) {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("displayName", e.displayName)
                    put("fileName", e.fileName)
                    put("addedAtMs", e.addedAtMs)
                    put("sizeBytes", e.sizeBytes)
                    put("isVariable", e.isVariable)
                    put("wghtMin", e.wghtMin)
                    put("wghtDefault", e.wghtDefault)
                    put("wghtMax", e.wghtMax)
                    put("vnNfcCovered", e.vnNfcCovered)
                    put("missingNfdMarksCount", e.missingNfdMarksCount)
                    put("hasWidePunct", e.hasWidePunct)
                },
            )
        }
        indexFile(context).writeText(arr.toString(2), Charsets.UTF_8)
    }

    /**
     * Imports a user-picked `.ttf` / `.otf` file into the local library without touching the original file.
     */
    fun importFontUri(
        context: Context,
        uri: Uri,
        fallbackLabel: String? = null,
    ): Pair<SavedFontEntry?, FontInspectInfo> {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(32 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_IMPORT_BYTES) {
                        return null to FontInspectInfo(isValid = false, errorReason = "Font file exceeds 45 MB limit")
                    }
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        }.getOrNull() ?: return null to FontInspectInfo(isValid = false, errorReason = "Cannot read selected file")

        val info = TtfFontAnalyzer.analyze(bytes)
        if (!info.isValid) {
            return null to info
        }

        val id = UUID.randomUUID().toString().substring(0, 8)
        val ext = if (info.isTrueType) "ttf" else "otf"
        val fileName = "font_${id}.$ext"
        val target = File(rootDir(context), fileName)
        runCatching { target.writeBytes(bytes) }.onFailure {
            return null to FontInspectInfo(isValid = false, errorReason = it.message ?: "Write failed")
        }

        val cleanLabel = fallbackLabel
            ?.substringBeforeLast('.')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: info.displayName

        val entry = SavedFontEntry(
            id = id,
            displayName = cleanLabel,
            fileName = fileName,
            addedAtMs = System.currentTimeMillis(),
            sizeBytes = bytes.size.toLong(),
            isVariable = info.hasFvarWght,
            wghtMin = info.wghtMin,
            wghtDefault = info.wghtDefault,
            wghtMax = info.wghtMax,
            vnNfcCovered = info.vnNfcCovered,
            missingNfdMarksCount = info.missingNfdMarks.size,
            hasWidePunct = info.needsCjkPunctFix,
        )
        val updated = listOf(entry) + loadLibrary(context)
        saveLibrary(context, updated)
        return entry to info
    }

    fun deleteEntry(context: Context, entryId: String): List<SavedFontEntry> {
        val current = loadLibrary(context)
        val removed = current.firstOrNull { it.id == entryId }
        if (removed != null) {
            runCatching { fontFile(context, removed).delete() }
        }
        val remaining = current.filterNot { it.id == entryId }
        saveLibrary(context, remaining)
        return remaining
    }

    fun inspectSavedFont(context: Context, entry: SavedFontEntry): FontInspectInfo? {
        val f = fontFile(context, entry)
        if (!f.isFile) return null
        return runCatching { TtfFontAnalyzer.analyze(f.readBytes()) }.getOrNull()
    }

    /**
     * Builds (or returns cached) patched TTF file in cacheDir for live Android Typeface preview.
     */
    fun buildPatchedPreviewFile(
        context: Context,
        entry: SavedFontEntry,
        options: FontPatchOptions,
    ): File? {
        val srcFile = fontFile(context, entry)
        if (!srcFile.isFile) return null
        val cacheDir = File(context.cacheDir, "font_preview").apply { if (!exists()) mkdirs() }
        val target = File(cacheDir, "${PREVIEW_CACHE_PREFIX}${entry.id}_${options.signature()}.ttf")
        if (target.isFile && target.length() > 1024L) return target

        // Clean stale preview files to keep cache tidy
        cacheDir.listFiles()?.forEach { old ->
            if (old.name.startsWith(PREVIEW_CACHE_PREFIX) && old.name != target.name) {
                runCatching { old.delete() }
            }
        }
        return runCatching {
            val raw = srcFile.readBytes()
            val patched = TtfFontPatcher.patch(raw, options)
            target.writeBytes(patched)
            target
        }.getOrNull()
    }

    /**
     * Reads current live system font & typography status on device (read-only, zero root needed).
     */
    fun readLiveStatus(context: Context): SystemFontLiveStatus {
        val target = runCatching { Os.readlink(SystemFontHook.VFONT_LINK_PATH) }.getOrDefault("")
        val cr = context.contentResolver
        val curName = runCatching { Settings.Global.getString(cr, "cur_using_font_name") }.getOrNull().orEmpty()
        val fontScale = runCatching { Settings.System.getFloat(cr, Settings.System.FONT_SCALE, 1.0f) }.getOrDefault(1.0f)
        val weightAdj = runCatching { Settings.Secure.getInt(cr, "font_weight_adjustment", 0) }.getOrDefault(0)
        val vivoProp = runCatching {
            val sp = Class.forName("android.os.SystemProperties")
            (sp.getMethod("getInt", String::class.java, Int::class.javaPrimitiveType)
                .invoke(null, "persist.system.vivo.fontsize", 550) as? Int) ?: 550
        }.getOrDefault(550)

        val isDefault = target.isEmpty() ||
            target == SystemFontHook.DEFAULT_VIVO_SANS_PATH ||
            target.endsWith("DroidSansFallbackBBK.ttf")
        val isVivoSans = isDefault || target.endsWith("vivoSansENVF.ttf")
        val isCustom = !isDefault && target.startsWith("/data/vfonts/")
        val label = when {
            curName.isNotBlank() -> curName
            target.endsWith("DroidSansFallbackBBK.ttf") -> "vivo Sans"
            target.endsWith("Roboto-Regular.ttf") -> "Roboto"
            target.endsWith("vivoSansENVF.ttf") -> "vivo Sans EN"
            target.endsWith("vivotype-Regular.ttf") -> "vivoType"
            target.isNotEmpty() -> File(target).nameWithoutExtension
            else -> "vivo Sans"
        }
        return SystemFontLiveStatus(
            activeSymlinkTarget = target,
            activeFontLabel = label,
            isCustomActive = isCustom,
            isVivoSansActive = isVivoSans,
            fontScale = fontScale,
            fontWeightAdjustment = weightAdj,
            vivoWeightProp = vivoProp,
        )
    }

    /**
     * Applies a saved custom font to the entire OriginOS system without rebooting.
     * Tries zero-root `system_server` streaming first, automatically falling back to `su` copy +
     * `system_server` live reload if SELinux blocks `system_server` writing `/data/vfonts`.
     */
    fun applyCustomSystemFont(
        context: Context,
        service: XposedService?,
        entry: SavedFontEntry,
        options: FontPatchOptions,
    ): FontActionResult {
        val srcFile = fontFile(context, entry)
        if (!srcFile.isFile) return FontActionResult.Failed("Font file not found")

        val patched = runCatching {
            TtfFontPatcher.patch(srcFile.readBytes(), options)
        }.getOrElse { return FontActionResult.Failed("Patch failed: ${it.message}") }

        val check = TtfFontAnalyzer.analyze(patched)
        if (!check.isValid) {
            return FontActionResult.Failed("Patched font validation failed: ${check.errorReason}")
        }

        // Persist user's patch options & active custom font id
        HookPreferences.setSfActiveFontId(context, service, entry.id)
        HookPreferences.setSfActiveFontName(context, service, entry.displayName)
        HookPreferences.setSfPatchOptions(context, service, options)

        // Stage local copy (for su fallback if needed) & push to libxposed remote file
        val stagedFile = File(rootDir(context), STAGED_FILE)
        runCatching { stagedFile.writeBytes(patched) }
        val uploadedRemote = writeToRemoteFile(service, SystemFontHook.REMOTE_SYSTEM_FONT_FILE, patched)

        val safeName = sanitizePipeArg(entry.displayName)
        if (service != null && uploadedRemote) {
            val nonce = newNonce()
            HookPreferences.dispatchSystemFontRequest(
                context,
                service,
                "$nonce|${SystemFontHook.ACTION_APPLY_CUSTOM}|$safeName",
            )
            val status = waitForHookStatus(context, nonce, timeoutMs = 2_400L)
            if (status == "ok:$nonce") {
                return FontActionResult.Success(usedRootFallback = false)
            }
            if (status == "disabled:$nonce") {
                // Auto-enable feature or proceed via root fallback? Report cleanly if disabled.
                return FontActionResult.Failed("Feature toggle is OFF")
            }
        }

        // Transparent root fallback for /data/vfonts file copy + rotating filename + symlink + SELinux label
        val rootNonce = newNonce()
        val rootTargetPath = SystemFontHook.buildActiveFontPath(rootNonce)
        val rootOk = applyFileViaSu(
            srcPath = stagedFile.absolutePath,
            targetPath = rootTargetPath,
            xmlTarget = SystemFontHook.FONTS_ONLINE_XML,
            fontType = 1,
            displayName = safeName,
        )
        if (!rootOk) {
            return FontActionResult.Failed("Cannot write /data/vfonts (enable LSPosed system scope or grant Root)")
        }

        // Trigger instant zero-reboot reload via SystemFontHook (system_server)
        if (service != null) {
            val reloadNonce = newNonce()
            HookPreferences.dispatchSystemFontRequest(
                context,
                service,
                "$reloadNonce|${SystemFontHook.ACTION_RELOAD_ONLY}|$safeName|1",
            )
            waitForHookStatus(context, reloadNonce, timeoutMs = 1_500L)
        }
        return FontActionResult.Success(usedRootFallback = true)
    }

    /**
     * Applies a built-in ROM stock font (or restores default `vivo Sans`) live without rebooting.
     */
    fun applyBuiltinSystemFont(
        context: Context,
        service: XposedService?,
        romFont: BuiltinRomFont,
    ): FontActionResult {
        if (!File(romFont.path).isFile) {
            return FontActionResult.Failed("System font not found: ${romFont.path}")
        }
        val safeName = sanitizePipeArg(romFont.displayName)
        val isDefFlag = if (romFont.isDefaultVivoSans) "1" else "0"
        HookPreferences.setSfActiveFontId(context, service, romFont.id)
        HookPreferences.setSfActiveFontName(context, service, romFont.displayName)

        if (service != null) {
            val nonce = newNonce()
            HookPreferences.dispatchSystemFontRequest(
                context,
                service,
                "$nonce|${SystemFontHook.ACTION_APPLY_BUILTIN}|${romFont.path}|$safeName|$isDefFlag",
            )
            val status = waitForHookStatus(context, nonce, timeoutMs = 2_000L)
            if (status == "ok:$nonce") {
                return FontActionResult.Success(usedRootFallback = false)
            }
        }

        val xmlTarget = if (romFont.isDefaultVivoSans) {
            SystemFontHook.FONTS_DEFAULT_XML
        } else {
            SystemFontHook.FONTS_ONLINE_XML
        }
        val fontType = if (romFont.isDefaultVivoSans) 0 else 1
        val rootOk = applyBuiltinSymlinkViaSu(
            romPath = romFont.path,
            xmlTarget = xmlTarget,
            fontType = fontType,
            displayName = safeName,
        )
        if (!rootOk) {
            return FontActionResult.Failed("Cannot restore /data/vfonts (enable LSPosed system scope or grant Root)")
        }

        if (service != null) {
            val reloadNonce = newNonce()
            HookPreferences.dispatchSystemFontRequest(
                context,
                service,
                "$reloadNonce|${SystemFontHook.ACTION_RELOAD_ONLY}|$safeName|$fontType",
            )
            waitForHookStatus(context, reloadNonce, timeoutMs = 1_500L)
        }
        return FontActionResult.Success(usedRootFallback = true)
    }

    /**
     * Applies fine system typography controls (font_scale, font_weight_adjustment, vivo Sans weight) live.
     */
    fun applySystemTypography(
        context: Context,
        service: XposedService?,
        fontScale: Float,
        weightAdjustment: Int,
        vivoWeight: Int,
    ): FontActionResult {
        val clampedScale = fontScale.coerceIn(0.70f, 1.50f)
        val clampedAdj = weightAdjustment.coerceIn(0, 300)
        val clampedVivo = vivoWeight.coerceIn(100, 900)

        if (service != null) {
            val nonce = newNonce()
            HookPreferences.dispatchSystemFontRequest(
                context,
                service,
                "$nonce|${SystemFontHook.ACTION_APPLY_TYPOGRAPHY}|$clampedScale|$clampedAdj|$clampedVivo",
            )
            val status = waitForHookStatus(context, nonce, timeoutMs = 2_000L)
            if (status == "ok:$nonce") {
                return FontActionResult.Success(usedRootFallback = false)
            }
        }

        // Root fallback for typography settings + live reload
        val script = buildString {
            appendLine("settings put system font_scale $clampedScale")
            appendLine("settings put system font_scale_big $clampedScale")
            appendLine("settings put secure font_weight_adjustment $clampedAdj")
            appendLine("setprop persist.system.vivo.fontsize $clampedVivo")
        }
        val ok = execSuScript(script)
        if (ok && service != null) {
            val reloadNonce = newNonce()
            HookPreferences.dispatchSystemFontRequest(
                context,
                service,
                "$reloadNonce|${SystemFontHook.ACTION_RELOAD_ONLY}",
            )
            waitForHookStatus(context, reloadNonce, timeoutMs = 1_500L)
        }
        return if (ok) FontActionResult.Success(usedRootFallback = true)
        else FontActionResult.Failed("Cannot update system typography (enable LSPosed system scope or Root)")
    }

    /**
     * Pushes (or disables) an independent custom font exclusively for Status Bar & Marquee overlay
     * via `openRemoteFile("custom_sb_font.ttf")` — 100% zero root, instant live reload in SystemUI.
     */
    fun applyStatusBarFont(
        context: Context,
        service: XposedService?,
        enabled: Boolean,
        entry: SavedFontEntry?,
        options: FontPatchOptions,
    ): FontActionResult {
        if (!enabled || entry == null) {
            HookPreferences.setSfStatusBarFontEnabled(context, service, false)
            HookPreferences.bumpSfStatusBarFontToken(context, service)
            return FontActionResult.Success(usedRootFallback = false)
        }
        val srcFile = fontFile(context, entry)
        if (!srcFile.isFile) return FontActionResult.Failed("Font file not found")

        val patched = runCatching {
            TtfFontPatcher.patch(srcFile.readBytes(), options)
        }.getOrElse { return FontActionResult.Failed("Patch failed: ${it.message}") }

        val uploaded = writeToRemoteFile(service, SystemFontHook.REMOTE_STATUSBAR_FONT_FILE, patched)
        if (!uploaded) {
            return FontActionResult.Failed("LSPosed service unavailable (enable SystemUI scope)")
        }
        HookPreferences.setSfStatusBarFontEnabled(context, service, true)
        HookPreferences.setSfStatusBarFontId(context, service, entry.id)
        HookPreferences.setSfStatusBarFontName(context, service, entry.displayName)
        HookPreferences.bumpSfStatusBarFontToken(context, service)
        return FontActionResult.Success(usedRootFallback = false)
    }

    private fun writeToRemoteFile(service: XposedService?, remoteName: String, bytes: ByteArray): Boolean {
        if (service == null) return false
        return runCatching {
            val pfd: ParcelFileDescriptor = service.openRemoteFile(remoteName)
            pfd.use { fd ->
                FileOutputStream(fd.fileDescriptor).use { os ->
                    os.channel.truncate(0)
                    os.write(bytes)
                    os.flush()
                }
            }
            true
        }.getOrDefault(false)
    }

    private fun waitForHookStatus(context: Context, nonce: String, timeoutMs: Long): String? {
        val deadline = System.currentTimeMillis() + timeoutMs
        val cr = context.contentResolver
        while (System.currentTimeMillis() < deadline) {
            val v = runCatching {
                Settings.Global.getString(cr, SystemFontHook.SETTINGS_FONT_STATUS_KEY)
            }.getOrNull()
            if (v != null && v.endsWith(":$nonce")) return v
            try {
                Thread.sleep(70L)
            } catch (_: InterruptedException) {
                break
            }
        }
        return null
    }

    private fun applyFileViaSu(
        srcPath: String,
        targetPath: String,
        xmlTarget: String,
        fontType: Int,
        displayName: String,
    ): Boolean {
        val qSrc = shellQuote(srcPath)
        val qDst = shellQuote(targetPath)
        val qXml = shellQuote(xmlTarget)
        val qName = shellQuote(displayName)
        val script = """
            set -e
            cp $qSrc $qDst
            chown system:system $qDst
            chmod 0644 $qDst
            chcon u:object_r:vfont_data_file:s0 $qDst 2>/dev/null || true
            ln -sfn $qDst ${SystemFontHook.VFONT_LINK_PATH}
            chcon -h u:object_r:vfont_data_file:s0 ${SystemFontHook.VFONT_LINK_PATH} 2>/dev/null || true
            for f in /data/vfonts/OriginHooks_Active*.ttf; do
              [ -f "${'$'}f" ] && [ "${'$'}f" != $qDst ] && unlink "${'$'}f" 2>/dev/null || true
            done
            if [ -f $qXml ]; then
              ln -sfn $qXml ${SystemFontHook.VFONT_XML_LINK_PATH}
              chcon -h u:object_r:vfont_data_file:s0 ${SystemFontHook.VFONT_XML_LINK_PATH} 2>/dev/null || true
            fi
            settings put system cur_font_type $fontType
            settings put secure cur_font_type $fontType
            settings put global cur_using_font_name $qName
            am broadcast -a ${SystemFontHook.ACTION_VIVO_FONT_CHANGED} >/dev/null 2>&1 || true
        """.trimIndent()
        return execSuScript(script)
    }

    private fun applyBuiltinSymlinkViaSu(
        romPath: String,
        xmlTarget: String,
        fontType: Int,
        displayName: String,
    ): Boolean {
        val qRom = shellQuote(romPath)
        val qXml = shellQuote(xmlTarget)
        val qName = shellQuote(displayName)
        val script = """
            set -e
            ln -sfn $qRom ${SystemFontHook.VFONT_LINK_PATH}
            chcon -h u:object_r:vfont_data_file:s0 ${SystemFontHook.VFONT_LINK_PATH} 2>/dev/null || true
            for f in /data/vfonts/OriginHooks_Active*.ttf; do
              [ -f "${'$'}f" ] && unlink "${'$'}f" 2>/dev/null || true
            done
            if [ -f $qXml ]; then
              ln -sfn $qXml ${SystemFontHook.VFONT_XML_LINK_PATH}
              chcon -h u:object_r:vfont_data_file:s0 ${SystemFontHook.VFONT_XML_LINK_PATH} 2>/dev/null || true
            fi
            settings put system cur_font_type $fontType
            settings put secure cur_font_type $fontType
            settings put global cur_using_font_name $qName
            am broadcast -a ${SystemFontHook.ACTION_VIVO_FONT_CHANGED} >/dev/null 2>&1 || true
        """.trimIndent()
        return execSuScript(script)
    }

    private fun execSuScript(script: String): Boolean {
        return runCatching {
            val proc = ProcessBuilder("su", "-c", script)
                .redirectErrorStream(true)
                .start()
            proc.inputStream.bufferedReader().use { it.readText() }
            proc.waitFor() == 0
        }.getOrDefault(false)
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    private fun sanitizePipeArg(s: String): String = s.replace('|', ' ').replace('\n', ' ').trim().take(64)

    private fun newNonce(): String = "${System.currentTimeMillis()}_${(1000..9999).random()}"
}
