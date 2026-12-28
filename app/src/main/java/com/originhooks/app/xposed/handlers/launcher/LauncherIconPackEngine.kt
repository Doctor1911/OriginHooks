package com.originhooks.app.xposed.handlers.launcher

import android.content.ComponentName
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStreamReader
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Loads third-party Android Icon Packs (`appfilter.xml`) and renders themed launcher icons
 * with optional scale, monochrome, invert, tint, auto-recolor, and background mask support.
 *
 * Ported from OriginCeiler (@unvoid) to OriginHooks RemotePreferences.
 */
internal class LauncherIconPackEngine(
    private val appContext: Context,
) {
    data class Config(
        val packPackage: String = "",
        val scalePct: Int = 100,
        val monochrome: Boolean = false,
        val invert: Boolean = false,
        val tintColor: Int = 0,
        val recolor: Boolean = false,
        val applyMask: Boolean = true,
    )

    private data class LoadedPack(
        val packageName: String,
        val resources: Resources,
        val componentMap: Map<String, String>,
        val packageMap: Map<String, String>,
        val calendarMap: Map<String, String>,
        val iconBacks: List<String>,
        val iconMask: String?,
        val iconUpon: String?,
        val packScale: Float,
    )

    private val lock = Any()
    private var loadedPack: LoadedPack? = null
    private var lastConfig: Config = Config()
    private val bitmapCache = LruCache<String, Bitmap>(180)

    fun invalidate() {
        synchronized(lock) {
            bitmapCache.evictAll()
            loadedPack = null
        }
    }

    fun renderIcon(
        config: Config,
        component: ComponentName?,
        packageName: String,
        original: Bitmap,
        sourceDrawable: Drawable?,
    ): Bitmap? {
        if (config.packPackage.isBlank()) return null
        if (original.isRecycled || original.width <= 0 || original.height <= 0) return null

        synchronized(lock) {
            if (config != lastConfig) {
                bitmapCache.evictAll()
                if (config.packPackage != lastConfig.packPackage) {
                    loadedPack = null
                }
                lastConfig = config
            }
        }

        val pack = ensurePackLoaded(config.packPackage) ?: return null
        val size = original.width
        val key = "${config.packPackage}|${component?.flattenToString() ?: packageName}|$size|${config.scalePct}|${config.monochrome}|${config.invert}|${config.tintColor}|${config.recolor}|${config.applyMask}"
        synchronized(lock) {
            bitmapCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        }

        val drawableName = resolveDrawableName(pack, component, packageName)
        val packDrawable = drawableName?.let { loadPackDrawable(pack, it) }

        val rawBitmap: Bitmap = (if (packDrawable != null) {
            renderPackDrawable(packDrawable, size, config.scalePct / 100f)
        } else if (config.applyMask && (pack.iconBacks.isNotEmpty() || pack.iconMask != null || pack.iconUpon != null)) {
            renderMaskedFallback(pack, original, sourceDrawable, size, config.scalePct / 100f)
        } else {
            null
        }) ?: return null

        val finalBitmap = applyPostEffects(rawBitmap, config)
        finalBitmap.density = original.density

        synchronized(lock) {
            bitmapCache.put(key, finalBitmap)
        }
        return finalBitmap
    }

    private fun ensurePackLoaded(packPkg: String): LoadedPack? {
        synchronized(lock) {
            loadedPack?.takeIf { it.packageName == packPkg }?.let { return it }
        }
        val parsed = runCatching { parsePack(packPkg) }.getOrNull() ?: return null
        synchronized(lock) {
            loadedPack = parsed
        }
        return parsed
    }

    private fun parsePack(packPkg: String): LoadedPack? {
        val packCtx = appContext.createPackageContext(packPkg, Context.CONTEXT_IGNORE_SECURITY)
        val res = packCtx.resources

        val componentMap = HashMap<String, String>(512)
        val packageMap = HashMap<String, String>(512)
        val calendarMap = HashMap<String, String>(8)
        val iconBacks = ArrayList<String>(4)
        var iconMask: String? = null
        var iconUpon: String? = null
        var packScale = 1f

        val xmlId = res.getIdentifier("appfilter", "xml", packPkg)
        var resXmlParser: android.content.res.XmlResourceParser? = null
        var assetStream: java.io.InputStream? = null
        val parser: XmlPullParser? = if (xmlId != 0) {
            runCatching { res.getXml(xmlId).also { resXmlParser = it } }.getOrNull()
        } else {
            runCatching {
                val stream = packCtx.assets.open("appfilter.xml").also { assetStream = it }
                XmlPullParserFactory.newInstance().newPullParser().apply {
                    setInput(InputStreamReader(stream))
                }
            }.getOrNull()
        }
        if (parser == null) {
            runCatching { assetStream?.close() }
            runCatching { resXmlParser?.close() }
            return null
        }

        try {
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name.lowercase(Locale.ROOT)) {
                        "item" -> {
                            val comp = parser.getAttributeValue(null, "component")
                            val drawable = parser.getAttributeValue(null, "drawable")
                            if (!comp.isNullOrBlank() && !drawable.isNullOrBlank()) {
                                val normalized = comp.removePrefix("ComponentInfo{").removeSuffix("}")
                                componentMap[normalized] = drawable
                                val slash = normalized.indexOf('/')
                                if (slash > 0) {
                                    val pkg = normalized.substring(0, slash)
                                    packageMap.putIfAbsent(pkg, drawable)
                                }
                            }
                        }
                        "calendar" -> {
                            val comp = parser.getAttributeValue(null, "component")
                            val prefix = parser.getAttributeValue(null, "prefix")
                            if (!comp.isNullOrBlank() && !prefix.isNullOrBlank()) {
                                val normalized = comp.removePrefix("ComponentInfo{").removeSuffix("}")
                                calendarMap[normalized] = prefix
                                val slash = normalized.indexOf('/')
                                if (slash > 0) {
                                    calendarMap.putIfAbsent(normalized.substring(0, slash), prefix)
                                }
                            }
                        }
                        "iconback" -> {
                            for (i in 0 until parser.attributeCount) {
                                val v = parser.getAttributeValue(i)
                                if (!v.isNullOrBlank()) iconBacks.add(v)
                            }
                        }
                        "iconmask" -> {
                            if (parser.attributeCount > 0) {
                                iconMask = parser.getAttributeValue(0)
                            }
                        }
                        "iconupon" -> {
                            if (parser.attributeCount > 0) {
                                iconUpon = parser.getAttributeValue(0)
                            }
                        }
                        "scale" -> {
                            val factor = parser.getAttributeValue(null, "factor")?.toFloatOrNull()
                            if (factor != null && factor in 0.3f..1.5f) {
                                packScale = factor
                            }
                        }
                    }
                }
                event = parser.next()
            }
        } finally {
            runCatching { resXmlParser?.close() }
            runCatching { assetStream?.close() }
        }

        return LoadedPack(
            packageName = packPkg,
            resources = res,
            componentMap = componentMap,
            packageMap = packageMap,
            calendarMap = calendarMap,
            iconBacks = iconBacks,
            iconMask = iconMask,
            iconUpon = iconUpon,
            packScale = packScale,
        )
    }

    private fun resolveDrawableName(pack: LoadedPack, component: ComponentName?, pkg: String): String? {
        val day = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
        if (component != null) {
            val flat = "${component.packageName}/${component.className}"
            pack.calendarMap[flat]?.let { return "$it$day" }
            pack.componentMap[flat]?.let { return it }
            val shortFlat = component.flattenToShortString()
            pack.componentMap[shortFlat]?.let { return it }
        }
        pack.calendarMap[pkg]?.let { return "$it$day" }
        pack.packageMap[pkg]?.let { return it }

        // Resolve launcher activity component for package if only packageName was provided
        val launchIntent = runCatching { appContext.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
        val launchComp = launchIntent?.component
        if (launchComp != null) {
            val flat = "${launchComp.packageName}/${launchComp.className}"
            pack.calendarMap[flat]?.let { return "$it$day" }
            pack.componentMap[flat]?.let { return it }
        }

        // Vivo system app alias fallbacks (common CN packages → AOSP/Google pack entries)
        val alias = SYSTEM_ALIASES[pkg]
        if (alias != null) {
            pack.packageMap[alias]?.let { return it }
        }
        return null
    }

    private fun loadPackDrawable(pack: LoadedPack, name: String): Drawable? {
        val resId = pack.resources.getIdentifier(name, "drawable", pack.packageName)
        if (resId == 0) return null
        return runCatching { pack.resources.getDrawable(resId, null) }.getOrNull()
    }

    private fun renderPackDrawable(drawable: Drawable, size: Int, userScale: Float): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val clamped = userScale.coerceIn(0.65f, 1.50f)
        val scaledSize = (size * clamped).roundToInt().coerceAtLeast(1)
        val offset = (size - scaledSize) / 2
        drawable.setBounds(offset, offset, offset + scaledSize, offset + scaledSize)
        drawable.draw(canvas)
        return bmp
    }

    private fun renderMaskedFallback(
        pack: LoadedPack,
        original: Bitmap,
        sourceDrawable: Drawable?,
        size: Int,
        userScale: Float,
    ): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // 1. Optional iconback
        if (pack.iconBacks.isNotEmpty()) {
            val idx = abs(original.hashCode()) % pack.iconBacks.size
            loadPackDrawable(pack, pack.iconBacks[idx])?.let { back ->
                back.setBounds(0, 0, size, size)
                back.draw(canvas)
            }
        }

        // 2. Draw scaled icon into temp layer and apply iconmask if present
        val iconLayer = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val iconCanvas = Canvas(iconLayer)
        val totalScale = (pack.packScale * userScale).coerceIn(0.55f, 1.35f)
        val scaled = (size * totalScale).roundToInt().coerceAtLeast(1)
        val off = (size - scaled) / 2
        if (sourceDrawable != null && sourceDrawable !is AdaptiveIconDrawable) {
            sourceDrawable.setBounds(off, off, off + scaled, off + scaled)
            sourceDrawable.draw(iconCanvas)
        } else {
            val origDrawable = BitmapDrawable(appContext.resources, original)
            origDrawable.setBounds(off, off, off + scaled, off + scaled)
            origDrawable.draw(iconCanvas)
        }

        pack.iconMask?.let { maskName ->
            loadPackDrawable(pack, maskName)?.let { maskDrawable ->
                val maskBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val maskCanvas = Canvas(maskBmp)
                maskDrawable.setBounds(0, 0, size, size)
                maskDrawable.draw(maskCanvas)
                val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                }
                iconCanvas.drawBitmap(maskBmp, 0f, 0f, maskPaint)
                maskBmp.recycle()
            }
        }

        canvas.drawBitmap(iconLayer, 0f, 0f, null)
        iconLayer.recycle()

        // 3. Optional iconupon overlay
        pack.iconUpon?.let { uponName ->
            loadPackDrawable(pack, uponName)?.let { upon ->
                upon.setBounds(0, 0, size, size)
                upon.draw(canvas)
            }
        }
        return out
    }

    private fun applyPostEffects(source: Bitmap, config: Config): Bitmap {
        if (!config.monochrome && !config.invert && config.tintColor == 0 && !config.recolor) {
            return source
        }
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        if (config.monochrome || config.invert) {
            val cm = ColorMatrix()
            if (config.monochrome) {
                cm.setSaturation(0f)
            }
            if (config.invert) {
                val inv = ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                )
                cm.postConcat(inv)
            }
            paint.colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        val effectiveTint = when {
            config.tintColor != 0 -> config.tintColor or (0xFF shl 24)
            config.recolor -> LauncherMonetFactory.getMonetForegroundColor(appContext, customColor = 0, inverted = false)
            else -> 0
        }
        if (effectiveTint != 0) {
            val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    BlendModeColorFilter(effectiveTint, BlendMode.SRC_IN)
                } else {
                    @Suppress("DEPRECATION")
                    android.graphics.PorterDuffColorFilter(effectiveTint, PorterDuff.Mode.SRC_IN)
                }
            }
            val tinted = Bitmap.createBitmap(out.width, out.height, Bitmap.Config.ARGB_8888)
            val tc = Canvas(tinted)
            tc.drawBitmap(out, 0f, 0f, tintPaint)
            out.recycle()
            if (source !== out) source.recycle()
            return tinted
        }

        if (source !== out) source.recycle()
        return out
    }

    companion object {
        private val SYSTEM_ALIASES = mapOf(
            "com.android.bbkcalculator" to "com.google.android.calculator",
            "com.android.contacts" to "com.google.android.contacts",
            "com.android.mms" to "com.google.android.apps.messaging",
            "com.bbk.calendar" to "com.google.android.calendar",
            "com.android.BBKClock" to "com.google.android.deskclock",
            "com.android.camera" to "com.google.android.GoogleCamera",
            "com.vivo.gallery" to "com.google.android.apps.photos",
            "com.vivo.email" to "com.google.android.gm",
            "com.android.bbksoundrecorder" to "com.google.android.apps.recorder",
            "com.bbk.appstore" to "com.android.vending",
            "com.vivo.browser" to "com.android.chrome",
        )
    }
}
