package com.originhooks.app.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.webkit.MimeTypeMap
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.originhooks.app.BuildConfig
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.AppUiSettings
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.model.DynamicVideoEngine
import com.originhooks.app.model.HomeCardSticker
import com.originhooks.app.model.ThemeColorSpecOption
import com.originhooks.app.model.ThemeMode
import com.originhooks.app.model.ThemePaletteStyleOption
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

sealed interface ThemePackageResult {
    data class ExportSuccess(val fileCount: Int, val bytesWritten: Long) : ThemePackageResult
    data class ImportSuccess(val settings: AppUiSettings, val restoredAssets: Int) : ThemePackageResult
    data class Failed(val reason: String) : ThemePackageResult
}

object ThemeMediaStorage {
    private const val MEDIA_DIR_NAME = "theme_media"
    private const val THEME_JSON_ENTRY = "theme.json"
    private const val THEME_FORMAT_VERSION = 1
    private const val THEME_APP_TAG = "OriginHooksTheme"
    private const val MAX_ASSET_BYTES = 180L * 1024L * 1024L // 180 MB safety cap

    private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov", "m4v", "3gp")

    @Volatile
    private var sharedImageLoader: ImageLoader? = null

    fun imageLoader(context: Context): ImageLoader {
        sharedImageLoader?.let { return it }
        return synchronized(this) {
            sharedImageLoader?.let { return it }
            val appCtx = context.applicationContext
            ImageLoader.Builder(appCtx)
                .components {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        add(AnimatedImageDecoder.Factory())
                    } else {
                        add(GifDecoder.Factory())
                    }
                }
                .memoryCache {
                    MemoryCache.Builder()
                        .maxSizePercent(appCtx, 0.15)
                        .build()
                }
                .crossfade(true)
                .build()
                .also { sharedImageLoader = it }
        }
    }

    fun mediaDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, MEDIA_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun resolveMediaFile(context: Context, pathOrName: String): File? {
        if (pathOrName.isBlank()) return null
        val direct = File(pathOrName)
        if (direct.isAbsolute) {
            return if (direct.isFile) direct else null
        }
        val child = File(mediaDir(context), pathOrName)
        return if (child.isFile) child else null
    }

    fun saveProcessedStickerPng(
        context: Context,
        bitmap: Bitmap,
        replacePreviousPath: String? = null,
    ): Result<String> = runCatching {
        val dir = mediaDir(context)
        val outFile = File(dir, "stk_nobg_${System.currentTimeMillis()}.png")
        BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, bos)
            bos.flush()
        }
        if (!replacePreviousPath.isNullOrBlank() && replacePreviousPath != outFile.absolutePath) {
            deleteManagedFile(context, replacePreviousPath)
        }
        outFile.absolutePath
    }

    fun isVideoFile(pathOrName: String): Boolean {
        val ext = pathOrName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in VIDEO_EXTENSIONS
    }

    fun fileSizeBytes(context: Context, pathOrName: String): Long {
        return resolveMediaFile(context, pathOrName)?.length() ?: 0L
    }

    fun formatSizeMb(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 10.0) {
            String.format(Locale.US, "%.0f MB", mb)
        } else {
            String.format(Locale.US, "%.1f MB", mb)
        }
    }

    fun copyPickedMedia(
        context: Context,
        uri: Uri,
        slotPrefix: String,
        replaceExistingPath: String? = null,
        fallbackExt: String = "png",
    ): Result<String> {
        return runCatching {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
            val extFromMime = when {
                mime == "video/mp4" -> "mp4"
                mime == "video/webm" -> "webm"
                mime == "video/x-matroska" -> "mkv"
                mime == "video/quicktime" -> "mov"
                mime == "image/gif" -> "gif"
                mime == "image/webp" -> "webp"
                mime == "image/png" -> "png"
                mime == "image/jpeg" || mime == "image/jpg" -> "jpg"
                else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                    ?.lowercase(Locale.ROOT)
                    ?.takeIf { it.isNotBlank() && it.length <= 5 }
                    ?: uri.lastPathSegment
                        ?.substringAfterLast('.', "")
                        ?.lowercase(Locale.ROOT)
                        ?.takeIf { it.all(Char::isLetterOrDigit) && it.length in 2..5 }
                    ?: fallbackExt
            }

            val dir = mediaDir(context)
            val fileName = "${slotPrefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$extFromMime"
            val dst = File(dir, fileName)
            var totalBytes = 0L
            val input = resolver.openInputStream(uri) ?: error("Cannot open selected media")
            input.use { src ->
                BufferedOutputStream(FileOutputStream(dst)).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = src.read(buf)
                        if (n <= 0) break
                        totalBytes += n
                        if (totalBytes > MAX_ASSET_BYTES) {
                            error("File too large (>180 MB)")
                        }
                        out.write(buf, 0, n)
                    }
                    out.flush()
                }
            }
            if (totalBytes <= 0L) {
                dst.delete()
                error("Selected media is empty")
            }

            // Safely remove old slot file if owned by theme_media
            if (!replaceExistingPath.isNullOrBlank()) {
                deleteManagedFile(context, replaceExistingPath)
            }
            dst.absolutePath
        }
    }

    fun deleteManagedFile(context: Context, pathOrName: String) {
        if (pathOrName.isBlank()) return
        runCatching {
            val dir = mediaDir(context).canonicalFile
            val target = resolveMediaFile(context, pathOrName)?.canonicalFile ?: return
            if (target.parentFile == dir && target.isFile) {
                target.delete()
            }
        }
    }

    fun clearAllThemeMedia(context: Context) {
        runCatching {
            val dir = mediaDir(context)
            dir.listFiles()?.forEach { child ->
                if (child.isFile) {
                    child.delete()
                }
            }
        }
    }

    /**
     * Extracts up to 6 curated accent swatches from a static image, GIF, WebP, or first frame
     * of a dynamic video using AndroidX Palette with pure-Kotlin quantization fallback.
     */
    fun extractPaletteSwatches(context: Context, pathOrName: String): List<Int> {
        val file = resolveMediaFile(context, pathOrName) ?: return emptyList()
        val bitmap = decodePreviewBitmap(file) ?: return emptyList()
        return try {
            val swatches = LinkedHashSet<Int>()
            val palette = runCatching {
                Palette.from(bitmap).maximumColorCount(16).generate()
            }.getOrNull()

            if (palette != null) {
                listOfNotNull(
                    palette.vibrantSwatch?.rgb,
                    palette.lightVibrantSwatch?.rgb,
                    palette.darkVibrantSwatch?.rgb,
                    palette.mutedSwatch?.rgb,
                    palette.dominantSwatch?.rgb,
                    palette.lightMutedSwatch?.rgb,
                    palette.darkMutedSwatch?.rgb,
                ).forEach { rgb ->
                    addDistinctColor(swatches, rgb or (0xFF shl 24))
                }
                palette.swatches
                    .sortedByDescending { it.population }
                    .forEach { s ->
                        if (swatches.size < 6) {
                            addDistinctColor(swatches, s.rgb or (0xFF shl 24))
                        }
                    }
            }

            if (swatches.isEmpty()) {
                extractDominantFallback(bitmap)?.let { swatches.add(it) }
            }
            swatches.take(6)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    fun argbToHex(argb: Int): String =
        String.format(Locale.US, "#%06X", argb and 0xFFFFFF)

    private fun addDistinctColor(dest: LinkedHashSet<Int>, argb: Int) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(argb, hsv)
        // Skip near-pure black/white neutrals unless list is still empty
        if (dest.isNotEmpty() && (hsv[2] < 0.12f || (hsv[1] < 0.08f && hsv[2] > 0.92f))) {
            return
        }
        val r1 = AndroidColor.red(argb)
        val g1 = AndroidColor.green(argb)
        val b1 = AndroidColor.blue(argb)
        val tooClose = dest.any { existing ->
            val dr = r1 - AndroidColor.red(existing)
            val dg = g1 - AndroidColor.green(existing)
            val db = b1 - AndroidColor.blue(existing)
            (dr * dr + dg * dg + db * db) < 1200
        }
        if (!tooClose) {
            dest.add(argb)
        }
    }

    private fun decodePreviewBitmap(file: File): Bitmap? {
        return if (isVideoFile(file.name)) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        0L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        256,
                        256,
                    )
                } else {
                    retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                frame?.let { bmp ->
                    if (bmp.config == Bitmap.Config.HARDWARE) {
                        val copy = bmp.copy(Bitmap.Config.ARGB_8888, false)
                        bmp.recycle()
                        copy
                    } else {
                        bmp
                    }
                }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        } else {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                var sample = 1
                while (maxDim / sample > 256) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeFile(file.absolutePath, opts)
            }.getOrNull()
        }
    }

    private fun extractDominantFallback(bitmap: Bitmap): Int? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val stepX = (w / 24).coerceAtLeast(1)
        val stepY = (h / 24).coerceAtLeast(1)
        val buckets = HashMap<Int, Int>()
        val bucketSum = HashMap<Int, LongArray>()
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bitmap.getPixel(x, y)
                if (AndroidColor.alpha(px) >= 128) {
                    val r = AndroidColor.red(px)
                    val g = AndroidColor.green(px)
                    val b = AndroidColor.blue(px)
                    val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                    val hsv = FloatArray(3)
                    AndroidColor.RGBToHSV(r, g, b, hsv)
                    val weight = (1 + (hsv[1] * 4f).toInt()).coerceAtLeast(1)
                    buckets[key] = (buckets[key] ?: 0) + weight
                    val sums = bucketSum.getOrPut(key) { LongArray(4) }
                    sums[0] += r.toLong()
                    sums[1] += g.toLong()
                    sums[2] += b.toLong()
                    sums[3] += 1L
                }
                x += stepX
            }
            y += stepY
        }
        val bestKey = buckets.maxByOrNull { it.value }?.key ?: return null
        val sums = bucketSum[bestKey] ?: return null
        if (sums[3] <= 0L) return null
        return AndroidColor.rgb(
            (sums[0] / sums[3]).toInt().coerceIn(0, 255),
            (sums[1] / sums[3]).toInt().coerceIn(0, 255),
            (sums[2] / sums[3]).toInt().coerceIn(0, 255),
        )
    }

    fun defaultThemePackageFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "OriginHooks_theme_$stamp.ohtheme"
    }

    fun exportThemePackage(
        context: Context,
        settings: AppUiSettings,
        uri: Uri,
        includeDynamicVideos: Boolean,
    ): ThemePackageResult {
        return runCatching {
            val assetsToPack = LinkedHashMap<String, File>() // entryName -> sourceFile

            fun registerAsset(path: String, entryPrefix: String, allowVideo: Boolean): String {
                if (path.isBlank()) return ""
                val file = resolveMediaFile(context, path) ?: return ""
                if (!allowVideo && isVideoFile(file.name)) return ""
                val ext = file.extension.lowercase(Locale.ROOT).ifBlank { "bin" }
                val entryName = "media/$entryPrefix.$ext"
                assetsToPack[entryName] = file
                return entryName
            }

            val bgImageEntry = registerAsset(settings.bgImagePath, "bg_image", allowVideo = false)
            val dynamicBgEntry = registerAsset(settings.dynamicBgPath, "bg_dynamic", allowVideo = includeDynamicVideos)
            val heroBannerEntry = registerAsset(settings.heroBannerPath, "hero_banner", allowVideo = false)
            val heroDynamicEntry = registerAsset(settings.heroDynamicPath, "hero_dynamic", allowVideo = includeDynamicVideos)

            val stickersArr = JSONArray()
            settings.homeStickers.forEachIndexed { idx, sticker ->
                val file = resolveMediaFile(context, sticker.fileName) ?: return@forEachIndexed
                val ext = file.extension.lowercase(Locale.ROOT).ifBlank { "png" }
                val entryName = "media/sticker_${idx}_${sticker.id.take(8)}.$ext"
                assetsToPack[entryName] = file
                stickersArr.put(
                    JSONObject().apply {
                        put("id", sticker.id)
                        put("asset", entryName)
                        put("xPercent", sticker.xPercent.toDouble())
                        put("yPercent", sticker.yPercent.toDouble())
                        put("scale", sticker.scale.toDouble())
                        put("rotation", sticker.rotation.toDouble())
                        put("alpha", sticker.alpha.toDouble())
                    },
                )
            }

            val themeJson = JSONObject().apply {
                put("app", THEME_APP_TAG)
                put("formatVersion", THEME_FORMAT_VERSION)
                put("exportedAtMs", System.currentTimeMillis())
                put("appVersionName", BuildConfig.VERSION_NAME)
                put("uiStyle", settings.uiStyle.key)
                put("themeMode", settings.themeMode.key)
                put("useMonet", settings.useMonet)
                put("uiScalePercent", settings.uiScalePercent)
                put("keyColorHex", settings.keyColorHex)
                put("customTextColorHex", settings.customTextColorHex)
                put("pureBlack", settings.pureBlack)
                put("paletteStyle", settings.paletteStyle.key)
                put("colorSpec", settings.colorSpec.key)
                put("extractColorFromBg", settings.extractColorFromBg)
                put("bgImageAsset", bgImageEntry)
                put("dynamicBgAsset", dynamicBgEntry)
                put("dynamicBgMuted", settings.dynamicBgMuted)
                put("dynamicBgSpeedPercent", settings.dynamicBgSpeedPercent)
                put("videoEngine", settings.videoEngine.key)
                put("bgBlurPercent", settings.bgBlurPercent)
                put("bgScrimPercent", settings.bgScrimPercent)
                put("bgFocusX", settings.bgFocusX.toDouble())
                put("bgFocusY", settings.bgFocusY.toDouble())
                put("bgZoomPercent", settings.bgZoomPercent)
                put("cardAlphaPercent", settings.cardAlphaPercent)
                put("heroBannerAsset", heroBannerEntry)
                put("heroDynamicAsset", heroDynamicEntry)
                put("heroScrimPercent", settings.heroScrimPercent)
                put("heroFocusX", settings.heroFocusX.toDouble())
                put("heroFocusY", settings.heroFocusY.toDouble())
                put("heroZoomPercent", settings.heroZoomPercent)
                put("customHomeTitle", settings.customHomeTitle)
                put("hideHomeSubtitle", settings.hideHomeSubtitle)
                put("hideHomeDecor", settings.hideHomeDecor)
                put("homeStickers", stickersArr)
                put("floatingBottomBar", settings.floatingBottomBar)
                put("showNewFixBadges", settings.showNewFixBadges)
                put("featuresGridLayout", settings.featuresGridLayout)
            }

            val os = context.contentResolver.openOutputStream(uri, "wt")
                ?: return ThemePackageResult.Failed("Cannot open destination file")
            var totalBytes = 0L
            os.use { rawOut ->
                ZipOutputStream(BufferedOutputStream(rawOut)).use { zos ->
                    val jsonBytes = themeJson.toString(2).toByteArray(Charsets.UTF_8)
                    zos.putNextEntry(ZipEntry(THEME_JSON_ENTRY))
                    zos.write(jsonBytes)
                    zos.closeEntry()
                    totalBytes += jsonBytes.size

                    val buf = ByteArray(16 * 1024)
                    for ((entryName, file) in assetsToPack) {
                        zos.putNextEntry(ZipEntry(entryName))
                        BufferedInputStream(FileInputStream(file)).use { bis ->
                            while (true) {
                                val n = bis.read(buf)
                                if (n <= 0) break
                                zos.write(buf, 0, n)
                                totalBytes += n
                            }
                        }
                        zos.closeEntry()
                    }
                    zos.flush()
                }
            }
            ThemePackageResult.ExportSuccess(
                fileCount = assetsToPack.size + 1,
                bytesWritten = totalBytes,
            )
        }.getOrElse { err ->
            ThemePackageResult.Failed(err.message ?: err.javaClass.simpleName)
        }
    }

    fun importThemePackage(
        context: Context,
        currentSettings: AppUiSettings,
        uri: Uri,
    ): ThemePackageResult {
        return runCatching {
            val dir = mediaDir(context)
            val canonicalDir = dir.canonicalFile
            var themeJsonText: String? = null
            val extractedAssets = HashMap<String, String>() // zipEntryName -> absoluteFilePath
            val importStamp = System.currentTimeMillis()

            val input = context.contentResolver.openInputStream(uri)
                ?: return ThemePackageResult.Failed("Cannot open selected theme file")
            input.use { rawIn ->
                ZipInputStream(BufferedInputStream(rawIn)).use { zis ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        if (entry.isDirectory) {
                            zis.closeEntry()
                            continue
                        }
                        val name = entry.name.trimStart('/')
                        if (name.contains("..")) {
                            zis.closeEntry()
                            continue
                        }
                        if (name == THEME_JSON_ENTRY) {
                            themeJsonText = zis.readBytes().toString(Charsets.UTF_8)
                        } else if (name.startsWith("media/")) {
                            val baseName = name.substringAfterLast('/').replace(Regex("[^a-zA-Z0-9._-]"), "_")
                            if (baseName.isNotBlank()) {
                                val target = File(dir, "imp_${importStamp}_$baseName")
                                if (target.canonicalFile.parentFile == canonicalDir) {
                                    var written = 0L
                                    BufferedOutputStream(FileOutputStream(target)).use { out ->
                                        while (true) {
                                            val n = zis.read(buf)
                                            if (n <= 0) break
                                            written += n
                                            if (written > MAX_ASSET_BYTES) {
                                                error("Asset exceeds size limit")
                                            }
                                            out.write(buf, 0, n)
                                        }
                                        out.flush()
                                    }
                                    if (written > 0L) {
                                        extractedAssets[name] = target.absolutePath
                                    } else {
                                        target.delete()
                                    }
                                }
                            }
                        }
                        zis.closeEntry()
                    }
                }
            }

            val rawJson = themeJsonText ?: return ThemePackageResult.Failed("Missing theme.json in package")
            val root = JSONObject(rawJson)
            if (root.optString("app", "") != THEME_APP_TAG) {
                return ThemePackageResult.Failed("Not a valid OriginHooks .ohtheme package")
            }

            val stickers = mutableListOf<HomeCardSticker>()
            val stickersArr = root.optJSONArray("homeStickers")
            if (stickersArr != null) {
                for (i in 0 until stickersArr.length()) {
                    val obj = stickersArr.optJSONObject(i) ?: continue
                    val assetKey = obj.optString("asset", "")
                    val path = extractedAssets[assetKey] ?: continue
                    stickers.add(
                        HomeCardSticker(
                            id = obj.optString("id", UUID.randomUUID().toString()).ifBlank { UUID.randomUUID().toString() },
                            fileName = path,
                            xPercent = obj.optDouble("xPercent", 0.72).toFloat().coerceIn(0.05f, 0.95f),
                            yPercent = obj.optDouble("yPercent", 0.50).toFloat().coerceIn(0.05f, 0.95f),
                            scale = obj.optDouble("scale", 1.0).toFloat().coerceIn(0.3f, 2.5f),
                            rotation = obj.optDouble("rotation", 0.0).toFloat().coerceIn(-180f, 180f),
                            alpha = obj.optDouble("alpha", 1.0).toFloat().coerceIn(0.2f, 1.0f),
                        ),
                    )
                }
            }

            val newSettings = currentSettings.copy(
                uiStyle = AppUiStyle.fromKey(root.optString("uiStyle", currentSettings.uiStyle.key)),
                themeMode = ThemeMode.fromKey(root.optString("themeMode", currentSettings.themeMode.key)),
                useMonet = root.optBoolean("useMonet", currentSettings.useMonet),
                uiScalePercent = root.optInt("uiScalePercent", currentSettings.uiScalePercent).coerceIn(75, 125),
                keyColorHex = HookPreferences.normalizeColorHex(root.optString("keyColorHex", "")),
                customTextColorHex = HookPreferences.normalizeColorHex(root.optString("customTextColorHex", "")),
                pureBlack = root.optBoolean("pureBlack", false),
                paletteStyle = ThemePaletteStyleOption.fromKey(root.optString("paletteStyle", "")),
                colorSpec = ThemeColorSpecOption.fromKey(root.optString("colorSpec", "")),
                extractColorFromBg = root.optBoolean("extractColorFromBg", false),
                bgImagePath = extractedAssets[root.optString("bgImageAsset", "")].orEmpty(),
                dynamicBgPath = extractedAssets[root.optString("dynamicBgAsset", "")].orEmpty(),
                dynamicBgMuted = root.optBoolean("dynamicBgMuted", true),
                dynamicBgSpeedPercent = root.optInt("dynamicBgSpeedPercent", 100).coerceIn(50, 150),
                videoEngine = DynamicVideoEngine.fromKey(root.optString("videoEngine", "")),
                bgBlurPercent = root.optInt("bgBlurPercent", 0).coerceIn(0, 100),
                bgScrimPercent = root.optInt("bgScrimPercent", 0).coerceIn(-80, 80),
                bgFocusX = root.optDouble("bgFocusX", 0.0).toFloat().coerceIn(-1f, 1f),
                bgFocusY = root.optDouble("bgFocusY", 0.0).toFloat().coerceIn(-1f, 1f),
                bgZoomPercent = root.optInt("bgZoomPercent", 100).coerceIn(100, 250),
                cardAlphaPercent = root.optInt("cardAlphaPercent", 82).coerceIn(20, 100),
                bgUpdatedAt = System.currentTimeMillis(),
                heroBannerPath = extractedAssets[root.optString("heroBannerAsset", "")].orEmpty(),
                heroDynamicPath = extractedAssets[root.optString("heroDynamicAsset", "")].orEmpty(),
                heroScrimPercent = root.optInt("heroScrimPercent", -25).coerceIn(-80, 80),
                heroFocusX = root.optDouble("heroFocusX", 0.0).toFloat().coerceIn(-1f, 1f),
                heroFocusY = root.optDouble("heroFocusY", 0.0).toFloat().coerceIn(-1f, 1f),
                heroZoomPercent = root.optInt("heroZoomPercent", 100).coerceIn(100, 250),
                customHomeTitle = root.optString("customHomeTitle", "").take(48),
                hideHomeSubtitle = root.optBoolean("hideHomeSubtitle", false),
                hideHomeDecor = root.optBoolean("hideHomeDecor", false),
                homeStickers = stickers,
                floatingBottomBar = root.optBoolean("floatingBottomBar", false),
                showNewFixBadges = root.optBoolean("showNewFixBadges", true),
                featuresGridLayout = root.optBoolean("featuresGridLayout", false),
            )

            // Clean up previously managed files that are no longer referenced
            val activePaths = buildSet {
                if (newSettings.bgImagePath.isNotBlank()) add(File(newSettings.bgImagePath).canonicalPath)
                if (newSettings.dynamicBgPath.isNotBlank()) add(File(newSettings.dynamicBgPath).canonicalPath)
                if (newSettings.heroBannerPath.isNotBlank()) add(File(newSettings.heroBannerPath).canonicalPath)
                if (newSettings.heroDynamicPath.isNotBlank()) add(File(newSettings.heroDynamicPath).canonicalPath)
                newSettings.homeStickers.forEach { add(File(it.fileName).canonicalPath) }
            }
            dir.listFiles()?.forEach { child ->
                val childPath = runCatching { child.canonicalPath }.getOrNull()
                if (child.isFile && childPath != null && childPath !in activePaths) {
                    child.delete()
                }
            }

            HookPreferences.saveUiSettings(context, newSettings)
            ThemePackageResult.ImportSuccess(
                settings = newSettings,
                restoredAssets = extractedAssets.size,
            )
        }.getOrElse { err ->
            ThemePackageResult.Failed(err.message ?: err.javaClass.simpleName)
        }
    }
}
