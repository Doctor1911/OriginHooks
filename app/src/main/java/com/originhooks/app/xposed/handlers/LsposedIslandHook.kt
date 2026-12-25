package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.util.Locale

/**
 * Displays LSPosed module install/update notifications as an Origin Island (SuperX) capsule
 * instead of cluttering the notification shade (OriginOS 5, 6 & 7).
 */
class LsposedIslandHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_LSPOSED_NOTIF)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var context: Context? = null
    @Volatile
    private var notifManager: NotificationManager? = null
    @Volatile
    private var registeredReceiver: BroadcastReceiver? = null
    @Volatile
    private var appHookInstalled = false
    @Volatile
    private var lastLsposedText: String? = null
    @Volatile
    private var lastLsposedTime: Long = 0L

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    fun installFramework(classLoader: ClassLoader) {
        runCatching {
            val nmsCls = Class.forName(
                "com.android.server.notification.NotificationManagerService",
                false,
                classLoader,
            )
            var hooked = 0
            for (method in nmsCls.declaredMethods) {
                if (method.name == "enqueueNotificationInternal") {
                    method.isAccessible = true
                    runCatching {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain -> interceptFrameworkNotif(chain) }
                        hooked++
                    }
                }
            }
            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked NotificationManagerService for LSPosed Island ($hooked)")
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "LSPosed framework hook failed: ${err.message}")
        }
    }

    fun installUi(classLoader: ClassLoader, packageName: String) {
        if (packageName != FeatureRegistry.PKG_SYSTEMUI &&
            packageName != FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN
        ) return

        resolveAppContext()?.let { initContext(it) }
        if (!appHookInstalled) {
            appHookInstalled = true
            runCatching {
                val mOnCreate = Application::class.java.getDeclaredMethod("onCreate")
                mOnCreate.isAccessible = true
                module.hook(mOnCreate)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        (chain.thisObject as? Application)?.let { initContext(it) }
                        res
                    }
            }
        }
        mainHandler.postDelayed({
            resolveAppContext()?.let { initContext(it) }
        }, 2_500L)
    }

    fun cleanupForHotReload() {
        mainHandler.removeCallbacksAndMessages(null)
        synchronized(this) {
            val ctx = context
            val rx = registeredReceiver
            registeredReceiver = null
            if (ctx != null && rx != null) {
                runCatching { ctx.unregisterReceiver(rx) }
            }
        }
    }

    private fun interceptFrameworkNotif(chain: XposedInterface.Chain): Any? {
        if (!isEnabled()) return chain.proceed()

        var notif: Notification? = null
        for (i in 0 until chain.args.size) {
            val arg = runCatching { chain.getArg(i) }.getOrNull()
            if (arg is Notification) {
                notif = arg
                break
            }
        }
        if (notif == null) return chain.proceed()

        val channelId = runCatching { notif.channelId }.getOrNull()
        val substName = runCatching { notif.extras?.getString("android.substName") }.getOrNull()
        val isLsposed = (channelId != null && channelId.lowercase(Locale.ROOT).contains("lsposed")) ||
            "LSPosed".equals(substName, ignoreCase = true)
        if (!isLsposed) return chain.proceed()

        // Keep persistent LSPosed status notification untouched
        if (channelId != null && channelId.contains("status", ignoreCase = true)) {
            return chain.proceed()
        }
        if ((notif.flags and Notification.FLAG_ONGOING_EVENT) != 0) {
            return chain.proceed()
        }

        val title = notif.extras?.getCharSequence(Notification.EXTRA_TITLE)
        val text = notif.extras?.getCharSequence(Notification.EXTRA_TEXT)
        val moduleName = extractModuleName(title, text)
        val now = SystemClock.elapsedRealtime()
        if (now - lastLsposedTime >= 3_000L || moduleName != lastLsposedText) {
            lastLsposedTime = now
            lastLsposedText = moduleName
            val fwCtx = resolveFrameworkContext() ?: return chain.proceed()
            val intent = Intent(ACTION_SHOW_LSPOSED_ISLAND).apply {
                putExtra(EXTRA_LSPOSED_TEXT, moduleName)
                notif.contentIntent?.let { putExtra(EXTRA_LSPOSED_INTENT, it) }
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            }
            runCatching { fwCtx.sendBroadcast(intent) }
        }
        return null
    }

    private fun initContext(ctx: Context) {
        if (context != null) return
        synchronized(this) {
            if (context != null) return
            val appCtx = ctx.applicationContext ?: ctx
            context = appCtx
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            notifManager = nm
            if (nm != null) {
                runCatching {
                    val ch = NotificationChannel(CHANNEL_ID, "OriginHooks Island", NotificationManager.IMPORTANCE_LOW).apply {
                        enableVibration(false)
                        setSound(null, null)
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(ch)
                }
            }
            registerReceiver(appCtx)
        }
    }

    private fun registerReceiver(ctx: Context) {
        if (registeredReceiver != null) return
        val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action != ACTION_SHOW_LSPOSED_ISLAND) return
                if (!isEnabled()) return
                @Suppress("DEPRECATION")
                val pending = intent.getParcelableExtra<PendingIntent>(EXTRA_LSPOSED_INTENT)
                val text = intent.getStringExtra(EXTRA_LSPOSED_TEXT).orEmpty()
                showIsland(text, pending)
            }
        }
        val filter = IntentFilter(ACTION_SHOW_LSPOSED_ISLAND)
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(rx, filter, "android.permission.STATUS_BAR_SERVICE", null, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                ctx.registerReceiver(rx, filter, "android.permission.STATUS_BAR_SERVICE", null)
            }
            true
        }.getOrElse {
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    ctx.registerReceiver(rx, filter, Context.RECEIVER_EXPORTED)
                } else {
                    @Suppress("DEPRECATION")
                    ctx.registerReceiver(rx, filter)
                }
                true
            }.getOrDefault(false)
        }
        if (ok) {
            registeredReceiver = rx
            module.log(Log.INFO, TAG, "LSPosed Island UI receiver ready")
        }
    }

    private fun showIsland(moduleName: String, pendingIntent: PendingIntent?) {
        val ctx = context ?: return
        val nm = notifManager ?: return
        if (isMusicActive(ctx)) return

        runCatching {
            val circleIcon = createColorCircleIcon(0xFF7E57C2.toInt(), "🧩")
            var display = moduleInstalledText(ctx, moduleName)
            if (display.length > 28) {
                display = display.substring(0, 27) + "…"
            }
            val leftInfo = Bundle().apply {
                if (circleIcon != null) putParcelable("island.superx.leftInfo.icon", circleIcon)
            }
            val rightInfo = Bundle().apply {
                putCharSequence("island.superx.rightInfo.content", display)
            }
            val islandBundle = Bundle().apply {
                // Universal cross-version templates verified on both OS 5 & OS 6:
                // leftTemplate = 1 (icon-only -> 3 on OS 5, 101 on OS 6)
                // rightTemplate = 4 (content-only -> 7 on OS 5, 102 on OS 6)
                putInt("island.superx.leftTemplate", 1)
                putInt("island.superx.rightTemplate", 4)
                putParcelable("island.superx.leftInfo", leftInfo)
                putParcelable("island.superx.rightInfo", rightInfo)
                if (pendingIntent != null) {
                    putParcelable("island.superx.clickResp", pendingIntent)
                    putInt("island.superx.islandClick", 1)
                }
                putBoolean("island.superx.permanent", false)
                putBoolean("island.superx.forceShow", true)
                putInt("island.superx.islandType", 1)
                putInt("island.superx.islandShowType", 2)
                putInt("island.superx.showTime", 5)
                putString("island.superx.business", "LSPOSED")
            }

            val builder = Notification.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("LSPosed")
                .setContentText(display)
                .setAutoCancel(true)
            if (pendingIntent != null) {
                builder.setContentIntent(pendingIntent)
            }
            builder.extras.apply {
                putParcelable("notification.superx.island", islandBundle)
                putInt("notification.superx.displays", 256)
                putBoolean("originhooks.synthetic.island", true)
            }
            nm.notify(NOTIF_TAG, NOTIF_ID_LSPOSED, builder.build())
            mainHandler.postDelayed({ cancelLsposedIsland(nm) }, 5_000L)

            // Yield immediately if music starts playing
            var checks = 0
            val yieldCheck = object : Runnable {
                override fun run() {
                    checks++
                    if (checks > 14) return
                    if (isMusicActive(ctx)) {
                        cancelLsposedIsland(nm)
                    } else {
                        mainHandler.postDelayed(this, 350L)
                    }
                }
            }
            mainHandler.postDelayed(yieldCheck, 350L)
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "showIsland failed: ${err.message}")
        }
    }

    private fun cancelLsposedIsland(nm: NotificationManager) {
        runCatching { nm.cancel("VIVO_SUPERX_TAG", NOTIF_ID_LSPOSED) }
        runCatching { nm.cancel(NOTIF_TAG, NOTIF_ID_LSPOSED) }
        runCatching { nm.cancel(NOTIF_ID_LSPOSED) }
    }

    private fun isMusicActive(ctx: Context): Boolean = runCatching {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        am?.isMusicActive == true
    }.getOrDefault(false)

    private fun createColorCircleIcon(bgColor: Int, glyph: String): Icon? = runCatching {
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawCircle(48f, 48f, 48f, bgPaint)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 48f
            textAlign = Paint.Align.CENTER
        }
        val fm = textPaint.fontMetrics
        canvas.drawText(glyph, 48f, 48f - (fm.top + fm.bottom) / 2f, textPaint)
        Icon.createWithBitmap(bmp)
    }.getOrNull()

    private fun extractModuleName(titleCs: CharSequence?, textCs: CharSequence?): String {
        val title = titleCs?.toString()?.trim().orEmpty()
        val text = textCs?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return ""

        val titleLower = title.lowercase(Locale.ROOT)
        val triggers = listOf(
            "lsposed", "модуль", "module", "mô-đun", "mô đun",
            "обновлен", "установлен", "активирован", "activated", "kích hoạt", "cài đặt",
            "模块", "模組", "モジュール", "모듈",
        )
        var picked = title
        if (triggers.any { titleLower.contains(it) }) {
            picked = when {
                title.contains(':') -> title.substringAfter(':').trim()
                text.isNotEmpty() -> text
                else -> title
            }
        }
        if (picked.contains(':')) {
            picked = picked.substringAfter(':').trim()
        }
        val stripPhrases = listOf(
            "не активирован", "не активировано", "активируйте", "нажмите для активации",
            "нажмите, чтобы активировать", "модуль xposed", "xposed модуль", "модуль",
            "tap to activate and configure", "tap to activate", "is not activated", "not activated",
            "xposed module", "module",
            "chưa được kích hoạt", "chưa kích hoạt", "nhấn để kích hoạt và định cấu hình",
            "nhấn để kích hoạt", "mô-đun xposed", "mô đun xposed", "mô-đun", "mô đun", "kích hoạt",
        )
        for (phrase in stripPhrases) {
            picked = picked.replace(phrase, "", ignoreCase = true).trim()
        }
        picked = picked
            .replace("«", "")
            .replace("»", "")
            .replace("\"", "")
            .replace("'", "")
            .trim()
            .trimEnd('.', ':')
            .trim()
        return picked.ifEmpty { title.ifEmpty { text } }
    }

    private fun moduleInstalledText(ctx: Context, rawName: String): String {
        val lang = runCatching {
            val loc = ctx.resources.configuration.locales[0]
            if (loc.language.equals("zh", true) &&
                (loc.country.equals("TW", true) || loc.country.equals("HK", true) || loc.script.equals("Hant", true))
            ) "zh-tw" else loc.language.lowercase(Locale.ROOT)
        }.getOrDefault("en")
        val name = rawName.trim()
        val hasName = name.isNotEmpty()
        return when (lang) {
            "vi" -> if (hasName) "Đã cài đặt mô-đun $name" else "Đã cài đặt mô-đun"
            "ru" -> if (hasName) "Установлен модуль $name" else "Установлен модуль"
            "uk" -> if (hasName) "Встановлено модуль $name" else "Встановлено модуль"
            "zh" -> if (hasName) "已安装模块 $name" else "模块已安装"
            "zh-tw" -> if (hasName) "已安裝模組 $name" else "模組已安裝"
            "id", "in" -> if (hasName) "Modul terpasang $name" else "Modul terpasang"
            "th" -> if (hasName) "ติดตั้งโมดูล $name" else "ติดตั้งโมดูลแล้ว"
            "es" -> if (hasName) "Módulo instalado $name" else "Módulo instalado"
            "pt" -> if (hasName) "Módulo instalado $name" else "Módulo instalado"
            "ja" -> if (hasName) "モジュール $name" else "モジュールをインストール"
            "ko" -> if (hasName) "모듈 설치됨 $name" else "모듈 설치됨"
            else -> if (hasName) "Installed module $name" else "Module installed"
        }
    }

    @SuppressLint("PrivateApi")
    private fun resolveAppContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        val cur = at.getMethod("currentActivityThread").invoke(null)
        at.getMethod("getApplication").invoke(cur) as? Context
    }.getOrNull()

    @SuppressLint("PrivateApi")
    private fun resolveFrameworkContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        val cur = at.getMethod("currentActivityThread").invoke(null)
        at.getMethod("getSystemContext").invoke(cur) as? Context
    }.getOrNull()

    companion object {
        private const val TAG = "OriginHooks/LsposedIsland"
        const val ACTION_SHOW_LSPOSED_ISLAND = "io.github.doctor1911.originhooks.ACTION_SHOW_LSPOSED_ISLAND"
        const val EXTRA_LSPOSED_TEXT = "extra_lsposed_text"
        const val EXTRA_LSPOSED_INTENT = "extra_lsposed_intent"
        private const val CHANNEL_ID = "originhooks_island_channel"
        private const val NOTIF_TAG = "originhooks_island"
        private const val NOTIF_ID_LSPOSED = 8804
    }
}
