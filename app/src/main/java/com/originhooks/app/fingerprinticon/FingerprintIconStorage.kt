package com.originhooks.app.fingerprinticon

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.touchdot.TouchDotGifDecoder
import com.originhooks.app.xposed.handlers.CustomFingerprintIconHook
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

object FingerprintIconStorage {

    fun mediaFile(context: Context): File = File(context.filesDir, FingerprintIconConfig.MEDIA_FILE_NAME)

    fun loadConfig(context: Context): FingerprintIconConfig {
        val remote = HookPreferences.getRemotePrefs()
        val local = HookPreferences.getLocalMirrorPrefs(context)
        val src = if (remote != null && remote.contains(FingerprintIconConfig.KEY_PRESET_ID)) remote else local
        return readConfigFrom(src)
    }

    fun readConfigFrom(prefs: SharedPreferences): FingerprintIconConfig = FingerprintIconConfig(
        presetId = prefs.getInt(FingerprintIconConfig.KEY_PRESET_ID, FingerprintIconConfig.PRESET_CYBER_RING),
        sizeDp = prefs.getInt(FingerprintIconConfig.KEY_SIZE_DP, FingerprintIconConfig.DEFAULT_SIZE_DP),
        lockscreenAlpha = prefs.getInt(FingerprintIconConfig.KEY_LOCKSCREEN_ALPHA, FingerprintIconConfig.DEFAULT_LOCKSCREEN_ALPHA),
        posOffsetXdp = prefs.getInt(FingerprintIconConfig.KEY_POS_OFFSET_X_DP, 0),
        posOffsetYdp = prefs.getInt(FingerprintIconConfig.KEY_POS_OFFSET_Y_DP, 0),
        shapeMode = prefs.getInt(FingerprintIconConfig.KEY_SHAPE_MODE, FingerprintIconConfig.SHAPE_ORIGINAL),
        cropScale = prefs.getFloat(FingerprintIconConfig.KEY_CROP_SCALE, 1.0f),
        cropOffsetX = prefs.getFloat(FingerprintIconConfig.KEY_CROP_OFFSET_X, 0.0f),
        cropOffsetY = prefs.getFloat(FingerprintIconConfig.KEY_CROP_OFFSET_Y, 0.0f),
        rotationDeg = prefs.getInt(FingerprintIconConfig.KEY_ROTATION_DEG, 0),
        flipHorizontal = prefs.getBoolean(FingerprintIconConfig.KEY_FLIP_HORIZONTAL, false),
        removeBg = prefs.getBoolean(FingerprintIconConfig.KEY_REMOVE_BG, false),
        bgTolerance = prefs.getInt(FingerprintIconConfig.KEY_BG_TOLERANCE, FingerprintIconConfig.DEFAULT_BG_TOLERANCE),
        bgExtraSeeds = prefs.getString(FingerprintIconConfig.KEY_BG_EXTRA_SEEDS, "") ?: "",
        tintEnabled = prefs.getBoolean(FingerprintIconConfig.KEY_TINT_ENABLED, false),
        accentColor = prefs.getInt(FingerprintIconConfig.KEY_ACCENT_COLOR, FingerprintIconConfig.DEFAULT_ACCENT_COLOR),
        borderEnabled = prefs.getBoolean(FingerprintIconConfig.KEY_BORDER_ENABLED, false),
        borderWidthDp = prefs.getInt(FingerprintIconConfig.KEY_BORDER_WIDTH_DP, FingerprintIconConfig.DEFAULT_BORDER_WIDTH_DP),
        borderColor = prefs.getInt(FingerprintIconConfig.KEY_BORDER_COLOR, FingerprintIconConfig.DEFAULT_BORDER_COLOR),
        glowEnabled = prefs.getBoolean(FingerprintIconConfig.KEY_GLOW_ENABLED, false),
        glowIntensity = prefs.getInt(FingerprintIconConfig.KEY_GLOW_INTENSITY, FingerprintIconConfig.DEFAULT_GLOW_INTENSITY),
        glowColor = prefs.getInt(FingerprintIconConfig.KEY_GLOW_COLOR, FingerprintIconConfig.DEFAULT_GLOW_COLOR),
        backdropEnabled = prefs.getBoolean(FingerprintIconConfig.KEY_BACKDROP_ENABLED, false),
        backdropAlpha = prefs.getInt(FingerprintIconConfig.KEY_BACKDROP_ALPHA, FingerprintIconConfig.DEFAULT_BACKDROP_ALPHA),
        suppressEntranceAnim = prefs.getBoolean(FingerprintIconConfig.KEY_SUPPRESS_ENTRANCE, true),
        aodMode = prefs.getInt(FingerprintIconConfig.KEY_AOD_MODE, FingerprintIconConfig.AOD_DIMMED_COLOR),
        aodAlpha = prefs.getInt(FingerprintIconConfig.KEY_AOD_ALPHA, FingerprintIconConfig.DEFAULT_AOD_ALPHA),
        aodTintEnabled = prefs.getBoolean(FingerprintIconConfig.KEY_AOD_TINT_ENABLED, false),
        aodTintColor = prefs.getInt(FingerprintIconConfig.KEY_AOD_TINT_COLOR, FingerprintIconConfig.DEFAULT_AOD_TINT_COLOR),
        applyBiometricPrompt = prefs.getBoolean(FingerprintIconConfig.KEY_APPLY_BIOMETRIC_PROMPT, true),
        isGif = prefs.getBoolean(FingerprintIconConfig.KEY_IS_GIF, false),
        gifDelayMs = prefs.getInt(FingerprintIconConfig.KEY_GIF_DELAY_MS, FingerprintIconConfig.DEFAULT_GIF_DELAY_MS),
        updateToken = prefs.getLong(FingerprintIconConfig.KEY_UPDATE_TOKEN, 0L),
    )

    fun loadRawMediaBytes(context: Context, config: FingerprintIconConfig): ByteArray? {
        if (config.isCustomMedia) {
            val file = mediaFile(context)
            if (file.exists() && file.length() in 1..FingerprintIconConfig.MAX_MEDIA_BYTES) {
                val diskBytes = runCatching { file.readBytes() }.getOrNull()
                if (diskBytes != null && diskBytes.isNotEmpty()) return diskBytes
            }
            val src = HookPreferences.getRemotePrefs() ?: HookPreferences.getLocalMirrorPrefs(context)
            val b64 = src.getString(FingerprintIconConfig.KEY_MEDIA_BASE64, "") ?: ""
            if (b64.isNotEmpty()) {
                val decoded = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                if (decoded != null && decoded.isNotEmpty()) return decoded
            }
        }
        val presetBmp = FingerprintIconRenderer.createPresetBitmap(config.presetId, 256, config.accentColor)
            ?: FingerprintIconRenderer.createPresetBitmap(FingerprintIconConfig.PRESET_CYBER_RING, 256, config.accentColor)
            ?: return null
        val png = FingerprintIconRenderer.encodePng(presetBmp)
        presetBmp.recycle()
        return png
    }

    fun decodeSourceFrames(rawBytes: ByteArray?): Pair<Array<Bitmap>, Int>? {
        if (rawBytes == null || rawBytes.isEmpty()) return null
        if (TouchDotGifDecoder.isGifBytes(rawBytes)) {
            val decoded = TouchDotGifDecoder.decode(rawBytes, FingerprintIconConfig.MAX_GIF_FRAMES) ?: return null
            if (decoded.frames.isEmpty()) return null
            return decoded.frames to decoded.avgDelayMs
        }
        var bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return null
        if (bmp.width > 640 || bmp.height > 640) {
            val scale = min(640f / bmp.width, 640f / bmp.height)
            val scaled = Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * scale).roundToInt().coerceAtLeast(1),
                (bmp.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
            if (scaled !== bmp) bmp.recycle()
            bmp = scaled
        }
        return arrayOf(bmp) to FingerprintIconConfig.DEFAULT_GIF_DELAY_MS
    }

    fun normalizePickedUri(context: Context, uri: Uri): Pair<ByteArray, Boolean>? {
        val resolver = context.contentResolver
        // Peek first 6 bytes to detect GIF without loading a huge static photo into RAM
        val header = ByteArray(6)
        val headerRead = runCatching {
            resolver.openInputStream(uri)?.use { it.read(header) } ?: 0
        }.getOrDefault(0)
        val isGifHeader = headerRead >= 6 && TouchDotGifDecoder.isGifBytes(header)

        if (isGifHeader) {
            val bytes = runCatching {
                resolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull() ?: return null
            if (bytes.isEmpty() || bytes.size > FingerprintIconConfig.MAX_MEDIA_BYTES) return null
            return normalizePickedMedia(bytes)
        }

        // Static image (PNG/JPG/WebP/HEIF of ANY file size, even >8MB): downsample safely via inSampleSize
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            val bytes = runCatching {
                resolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull() ?: return null
            if (bytes.isEmpty() || bytes.size > FingerprintIconConfig.MAX_MEDIA_BYTES) return null
            return normalizePickedMedia(bytes)
        }

        var sample = 1
        while (bounds.outWidth / sample > 1280 || bounds.outHeight / sample > 1280) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = runCatching {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        }.getOrNull() ?: return null

        if (bmp.width > 640 || bmp.height > 640) {
            val scale = min(640f / bmp.width, 640f / bmp.height)
            val scaled = Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * scale).roundToInt().coerceAtLeast(1),
                (bmp.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
            if (scaled !== bmp) bmp.recycle()
            bmp = scaled
        }
        val pngBytes = FingerprintIconRenderer.encodePng(bmp)
        bmp.recycle()
        return pngBytes to false
    }

    fun normalizePickedMedia(rawBytes: ByteArray): Pair<ByteArray, Boolean>? {
        if (rawBytes.isEmpty()) return null
        if (TouchDotGifDecoder.isGifBytes(rawBytes)) {
            val decoded = TouchDotGifDecoder.decode(rawBytes, FingerprintIconConfig.MAX_GIF_FRAMES) ?: return null
            val isAnimated = decoded.frames.size > 1
            decoded.frames.forEach { if (!it.isRecycled) it.recycle() }
            return rawBytes to isAnimated
        }
        var bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return null
        var finalBytes = rawBytes
        if (bmp.width > 640 || bmp.height > 640) {
            val scale = min(640f / bmp.width, 640f / bmp.height)
            val scaled = Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * scale).roundToInt().coerceAtLeast(1),
                (bmp.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
            if (scaled !== bmp) bmp.recycle()
            bmp = scaled
            finalBytes = FingerprintIconRenderer.encodePng(bmp)
        }
        bmp.recycle()
        return finalBytes to false
    }

    fun saveAndNotify(
        context: Context,
        config: FingerprintIconConfig,
        rawMediaBytes: ByteArray?,
    ): FingerprintIconConfig {
        val updated = config.copy(updateToken = System.currentTimeMillis())

        val bytesToPersist: ByteArray? = if (updated.isCustomMedia && rawMediaBytes != null && rawMediaBytes.isNotEmpty()) {
            rawMediaBytes
        } else {
            FingerprintIconRenderer.createPresetBitmap(updated.presetId, 256, updated.accentColor)?.let { bmp ->
                val png = FingerprintIconRenderer.encodePng(bmp)
                bmp.recycle()
                png
            }
        }

        val file = mediaFile(context)
        if (bytesToPersist != null && bytesToPersist.isNotEmpty()) {
            runCatching { file.writeBytes(bytesToPersist) }.getOrNull()
        }

        val service = OriginHooksApplication.currentService
        if (service != null && bytesToPersist != null && bytesToPersist.isNotEmpty()) {
            runCatching {
                service.openRemoteFile(FingerprintIconConfig.MEDIA_FILE_NAME).use { pfd ->
                    ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { out ->
                        out.write(bytesToPersist)
                        out.flush()
                    }
                }
            }.getOrNull()
        }

        val base64Fallback = if (
            bytesToPersist != null &&
            bytesToPersist.size <= FingerprintIconConfig.MAX_BASE64_FALLBACK_BYTES
        ) {
            Base64.encodeToString(bytesToPersist, Base64.NO_WRAP)
        } else {
            ""
        }

        fun writeTo(prefs: SharedPreferences) {
            prefs.edit()
                .putInt(FingerprintIconConfig.KEY_PRESET_ID, updated.presetId)
                .putInt(FingerprintIconConfig.KEY_SIZE_DP, updated.sizeDp)
                .putInt(FingerprintIconConfig.KEY_LOCKSCREEN_ALPHA, updated.lockscreenAlpha)
                .putInt(FingerprintIconConfig.KEY_POS_OFFSET_X_DP, updated.posOffsetXdp)
                .putInt(FingerprintIconConfig.KEY_POS_OFFSET_Y_DP, updated.posOffsetYdp)
                .putInt(FingerprintIconConfig.KEY_SHAPE_MODE, updated.shapeMode)
                .putFloat(FingerprintIconConfig.KEY_CROP_SCALE, updated.cropScale)
                .putFloat(FingerprintIconConfig.KEY_CROP_OFFSET_X, updated.cropOffsetX)
                .putFloat(FingerprintIconConfig.KEY_CROP_OFFSET_Y, updated.cropOffsetY)
                .putInt(FingerprintIconConfig.KEY_ROTATION_DEG, updated.rotationDeg)
                .putBoolean(FingerprintIconConfig.KEY_FLIP_HORIZONTAL, updated.flipHorizontal)
                .putBoolean(FingerprintIconConfig.KEY_REMOVE_BG, updated.removeBg)
                .putInt(FingerprintIconConfig.KEY_BG_TOLERANCE, updated.bgTolerance)
                .putString(FingerprintIconConfig.KEY_BG_EXTRA_SEEDS, updated.bgExtraSeeds)
                .putBoolean(FingerprintIconConfig.KEY_TINT_ENABLED, updated.tintEnabled)
                .putInt(FingerprintIconConfig.KEY_ACCENT_COLOR, updated.accentColor)
                .putBoolean(FingerprintIconConfig.KEY_BORDER_ENABLED, updated.borderEnabled)
                .putInt(FingerprintIconConfig.KEY_BORDER_WIDTH_DP, updated.borderWidthDp)
                .putInt(FingerprintIconConfig.KEY_BORDER_COLOR, updated.borderColor)
                .putBoolean(FingerprintIconConfig.KEY_GLOW_ENABLED, updated.glowEnabled)
                .putInt(FingerprintIconConfig.KEY_GLOW_INTENSITY, updated.glowIntensity)
                .putInt(FingerprintIconConfig.KEY_GLOW_COLOR, updated.glowColor)
                .putBoolean(FingerprintIconConfig.KEY_BACKDROP_ENABLED, updated.backdropEnabled)
                .putInt(FingerprintIconConfig.KEY_BACKDROP_ALPHA, updated.backdropAlpha)
                .putBoolean(FingerprintIconConfig.KEY_SUPPRESS_ENTRANCE, updated.suppressEntranceAnim)
                .putInt(FingerprintIconConfig.KEY_AOD_MODE, updated.aodMode)
                .putInt(FingerprintIconConfig.KEY_AOD_ALPHA, updated.aodAlpha)
                .putBoolean(FingerprintIconConfig.KEY_AOD_TINT_ENABLED, updated.aodTintEnabled)
                .putInt(FingerprintIconConfig.KEY_AOD_TINT_COLOR, updated.aodTintColor)
                .putBoolean(FingerprintIconConfig.KEY_APPLY_BIOMETRIC_PROMPT, updated.applyBiometricPrompt)
                .putBoolean(FingerprintIconConfig.KEY_IS_GIF, updated.isGif)
                .putInt(FingerprintIconConfig.KEY_GIF_DELAY_MS, updated.gifDelayMs)
                .putLong(FingerprintIconConfig.KEY_UPDATE_TOKEN, updated.updateToken)
                .putString(FingerprintIconConfig.KEY_MEDIA_BASE64, base64Fallback)
                .apply()
        }

        writeTo(HookPreferences.getLocalMirrorPrefs(context))
        HookPreferences.getRemotePrefs(service)?.let { writeTo(it) }

        sendReloadBroadcast(context)
        return updated
    }

    fun sendReloadBroadcast(context: Context) {
        runCatching {
            context.sendBroadcast(Intent(CustomFingerprintIconHook.ACTION_RELOAD_FP_ICON))
        }.getOrNull()
    }
}
