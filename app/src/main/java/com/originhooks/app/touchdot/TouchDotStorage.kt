package com.originhooks.app.touchdot

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor
import android.util.Base64
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.xposed.handlers.TouchDotSystemHook
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

object TouchDotStorage {

    fun mediaFile(context: Context): File = File(context.filesDir, TouchDotConfig.MEDIA_FILE_NAME)

    fun loadConfig(context: Context): TouchDotConfig {
        val remote = HookPreferences.getRemotePrefs()
        val local = HookPreferences.getLocalMirrorPrefs(context)
        val src = if (remote != null && remote.contains(TouchDotConfig.KEY_PRESET_ID)) remote else local
        return readConfigFrom(src)
    }

    private fun readConfigFrom(prefs: SharedPreferences): TouchDotConfig = TouchDotConfig(
        presetId = prefs.getInt(TouchDotConfig.KEY_PRESET_ID, TouchDotConfig.PRESET_NEON),
        sizeDp = prefs.getInt(TouchDotConfig.KEY_SIZE_DP, TouchDotConfig.DEFAULT_SIZE_DP),
        alpha = prefs.getInt(TouchDotConfig.KEY_ALPHA, TouchDotConfig.DEFAULT_ALPHA),
        circleCrop = prefs.getBoolean(TouchDotConfig.KEY_CIRCLE_CROP, false),
        replaceAllSpots = prefs.getBoolean(TouchDotConfig.KEY_REPLACE_ALL, true),
        tintEnabled = prefs.getBoolean(TouchDotConfig.KEY_TINT_ENABLED, false),
        dotColor = prefs.getInt(TouchDotConfig.KEY_DOT_COLOR, TouchDotConfig.DEFAULT_DOT_COLOR),
        cropScale = prefs.getFloat(TouchDotConfig.KEY_CROP_SCALE, 1.0f),
        cropOffsetX = prefs.getFloat(TouchDotConfig.KEY_CROP_OFFSET_X, 0.0f),
        cropOffsetY = prefs.getFloat(TouchDotConfig.KEY_CROP_OFFSET_Y, 0.0f),
        removeBg = prefs.getBoolean(TouchDotConfig.KEY_REMOVE_BG, false),
        bgTolerance = prefs.getInt(TouchDotConfig.KEY_BG_TOLERANCE, TouchDotConfig.DEFAULT_BG_TOLERANCE),
        bgExtraSeeds = prefs.getString(TouchDotConfig.KEY_BG_EXTRA_SEEDS, "") ?: "",
        isGif = prefs.getBoolean(TouchDotConfig.KEY_IS_GIF, false),
        gifDelayMs = prefs.getInt(TouchDotConfig.KEY_GIF_DELAY_MS, TouchDotConfig.DEFAULT_GIF_DELAY_MS),
        updateToken = prefs.getLong(TouchDotConfig.KEY_UPDATE_TOKEN, 0L),
    )

    fun loadRawMediaBytes(context: Context, config: TouchDotConfig): ByteArray? {
        if (config.isCustomMedia) {
            val file = mediaFile(context)
            if (file.exists() && file.length() in 1..TouchDotConfig.MAX_MEDIA_BYTES) {
                runCatching { return file.readBytes() }
            }
            val src = HookPreferences.getRemotePrefs() ?: HookPreferences.getLocalMirrorPrefs(context)
            val b64 = src.getString(TouchDotConfig.KEY_MEDIA_BASE64, "") ?: ""
            if (b64.isNotEmpty()) {
                runCatching { return Base64.decode(b64, Base64.DEFAULT) }
            }
        }
        val presetBmp = TouchDotRenderer.createPresetBitmap(config.presetId, 192, config.dotColor)
            ?: TouchDotRenderer.createPresetBitmap(TouchDotConfig.PRESET_NEON, 192, config.dotColor)
            ?: return null
        val png = TouchDotRenderer.encodePng(presetBmp)
        presetBmp.recycle()
        return png
    }

    fun decodeSourceFrames(rawBytes: ByteArray?): Pair<Array<Bitmap>, Int>? {
        if (rawBytes == null || rawBytes.isEmpty()) return null
        if (TouchDotGifDecoder.isGifBytes(rawBytes)) {
            val decoded = TouchDotGifDecoder.decode(rawBytes, TouchDotConfig.MAX_GIF_FRAMES) ?: return null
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
        return arrayOf(bmp) to TouchDotConfig.DEFAULT_GIF_DELAY_MS
    }

    fun normalizePickedMedia(rawBytes: ByteArray): Pair<ByteArray, Boolean>? {
        if (rawBytes.isEmpty()) return null
        if (TouchDotGifDecoder.isGifBytes(rawBytes)) {
            val decoded = TouchDotGifDecoder.decode(rawBytes, TouchDotConfig.MAX_GIF_FRAMES) ?: return null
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
            finalBytes = TouchDotRenderer.encodePng(bmp)
        }
        bmp.recycle()
        return finalBytes to false
    }

    fun saveAndNotify(
        context: Context,
        config: TouchDotConfig,
        rawMediaBytes: ByteArray?,
    ): TouchDotConfig {
        val updated = config.copy(updateToken = System.currentTimeMillis())

        val bytesToPersist: ByteArray? = if (updated.isCustomMedia && rawMediaBytes != null && rawMediaBytes.isNotEmpty()) {
            rawMediaBytes
        } else {
            TouchDotRenderer.createPresetBitmap(updated.presetId, 192, updated.dotColor)?.let { bmp ->
                val png = TouchDotRenderer.encodePng(bmp)
                bmp.recycle()
                png
            }
        }

        // Save local copy for UI preview
        val file = mediaFile(context)
        if (bytesToPersist != null && bytesToPersist.isNotEmpty()) {
            runCatching { file.writeBytes(bytesToPersist) }
        }

        // Write to libxposed RemoteFile so system_server can read PNG/GIF up to 8 MB cleanly
        val service = OriginHooksApplication.currentService
        if (service != null && bytesToPersist != null && bytesToPersist.isNotEmpty()) {
            runCatching {
                service.openRemoteFile(TouchDotConfig.MEDIA_FILE_NAME).use { pfd ->
                    ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { out ->
                        out.write(bytesToPersist)
                        out.flush()
                    }
                }
            }
        }

        val base64Fallback = if (bytesToPersist != null && bytesToPersist.size <= TouchDotConfig.MAX_BASE64_FALLBACK_BYTES) {
            Base64.encodeToString(bytesToPersist, Base64.NO_WRAP)
        } else {
            ""
        }

        fun writeTo(prefs: SharedPreferences) {
            prefs.edit()
                .putInt(TouchDotConfig.KEY_PRESET_ID, updated.presetId)
                .putInt(TouchDotConfig.KEY_SIZE_DP, updated.sizeDp)
                .putInt(TouchDotConfig.KEY_ALPHA, updated.alpha)
                .putBoolean(TouchDotConfig.KEY_CIRCLE_CROP, updated.circleCrop)
                .putBoolean(TouchDotConfig.KEY_REPLACE_ALL, updated.replaceAllSpots)
                .putBoolean(TouchDotConfig.KEY_TINT_ENABLED, updated.tintEnabled)
                .putInt(TouchDotConfig.KEY_DOT_COLOR, updated.dotColor)
                .putFloat(TouchDotConfig.KEY_CROP_SCALE, updated.cropScale)
                .putFloat(TouchDotConfig.KEY_CROP_OFFSET_X, updated.cropOffsetX)
                .putFloat(TouchDotConfig.KEY_CROP_OFFSET_Y, updated.cropOffsetY)
                .putBoolean(TouchDotConfig.KEY_REMOVE_BG, updated.removeBg)
                .putInt(TouchDotConfig.KEY_BG_TOLERANCE, updated.bgTolerance)
                .putString(TouchDotConfig.KEY_BG_EXTRA_SEEDS, updated.bgExtraSeeds)
                .putBoolean(TouchDotConfig.KEY_IS_GIF, updated.isGif)
                .putInt(TouchDotConfig.KEY_GIF_DELAY_MS, updated.gifDelayMs)
                .putLong(TouchDotConfig.KEY_UPDATE_TOKEN, updated.updateToken)
                .putString(TouchDotConfig.KEY_MEDIA_BASE64, base64Fallback)
                .apply()
        }

        writeTo(HookPreferences.getLocalMirrorPrefs(context))
        HookPreferences.getRemotePrefs(service)?.let { writeTo(it) }

        sendReloadBroadcast(context)
        return updated
    }

    fun sendReloadBroadcast(context: Context) {
        runCatching {
            context.sendBroadcast(Intent(TouchDotSystemHook.ACTION_RELOAD_TOUCHDOT))
        }
    }
}
