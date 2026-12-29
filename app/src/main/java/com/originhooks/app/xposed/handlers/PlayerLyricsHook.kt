package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.media.MediaMetadata
import android.media.session.MediaController
import android.os.Binder
import android.os.Handler
import android.os.IInterface
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * "Lyrics in the player" (ported from ZeroXWare PlayerLyrics + LRCLIB lookup).
 *
 * Makes OriginOS's music widget treat any player with a standard MediaSession as lyric-capable:
 * - ORs bit 8 (lyrics support) into the controller's supported-events getter,
 * - returns a stable per-track id from the controller's music-id getter and requests lyrics
 *   when the track changes,
 * - fetches synced lyrics from lrclib.net on a background thread and delivers them to
 *   MusicWidgetMixService via LrcUpdateEvent.
 *
 * Works on OriginOS 5 (controller p3.i2: t()/o()) and newer builds
 * (com.vivo.musicwidgetmix.controller.*: u()/p()).
 */
class PlayerLyricsHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey =
        HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_PLAYER_LYRICS)

    @Volatile private var enabled: Boolean = false
    @Volatile private var cleanedUp: Boolean = false
    private val installedLoaders = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>()),
    )
    private val lock = Any()
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "OriginHooks-lyrics").apply { isDaemon = true }
    }
    private val pending = HashSet<String>()
    private val found = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, String>?,
        ): Boolean = size > 40
    }
    private var current: Track? = null
    private var currentOwner: Int = 0
    @Volatile private var hooks: Hooks? = null
    @Volatile private var serviceRef: WeakReference<Any>? = null
    private val registerHooked = AtomicBoolean(false)

    private data class Track(
        val id: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
    )

    private class Hooks(
        val sessions: Map<Class<*>, Field>,
        val serviceControllers: List<Field>,
        val deliver: Method,
        val event: Constructor<*>,
    )

    private data class Reply(val code: Int, val body: String?)

    fun install(classLoader: ClassLoader) {
        if (cleanedUp) return
        reloadConfig()
        if (!installedLoaders.add(classLoader)) return
        runCatching { installInternal(classLoader) }
            .onFailure { module.log(Log.WARN, TAG, "INSTALL_ERROR ${it.message}") }
    }

    fun exportState(out: MutableMap<String, Any>) {
        // Read before clearing: OriginHooksModule invokes cleanupForHotReload() prior to
        // exportState(), so serviceRef is retained until exported here.
        serviceRef?.get()?.let { out["player_lyrics_service"] = it }
        serviceRef = null
    }

    fun restoreState(saved: Map<*, *>) {
        if (cleanedUp) return
        val service = saved["player_lyrics_service"] ?: return
        serviceRef = WeakReference(service)
        captureService(service)
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        main.removeCallbacksAndMessages(null)
        runCatching { worker.shutdownNow() }
        hooks = null
        registerHooked.set(false)
        synchronized(lock) {
            pending.clear()
            found.clear()
            current = null
            currentOwner = 0
        }
    }

    private data class Binding(
        val controller: Class<*>,
        val sessionField: Field,
        val base: Class<*>,
        val support: Method,
        val musicId: Method,
    )

    private fun installInternal(classLoader: ClassLoader) {
        val controllers = LinkedHashMap<Class<*>, Field>()
        for (name in CONTROLLER_CLASSES) {
            val cls = findClass(classLoader, name) ?: continue
            val field = cls.declaredFields.firstOrNull {
                it.type == MediaController::class.java
            } ?: continue
            field.isAccessible = true
            controllers[cls] = field
        }
        if (controllers.isEmpty()) {
            module.log(Log.WARN, TAG, "INSTALL_SKIP no controller classes found")
            return
        }

        val bindings = ArrayList<Binding>()
        for ((cls, sessionField) in controllers) {
            val support = findNoArgMethodInHierarchy(cls, listOf("u", "t"), Integer.TYPE)
            val musicId = findNoArgMethodInHierarchy(cls, listOf("p", "o"), String::class.java)
            if (support == null || musicId == null) {
                module.log(
                    Log.WARN,
                    TAG,
                    "INSTALL_SKIP controller=${cls.name} support=${support?.name} musicId=${musicId?.name}",
                )
                continue
            }
            val base = support.declaringClass
            bindings.add(Binding(cls, sessionField, base, support, musicId))
        }
        if (bindings.isEmpty()) {
            module.log(
                Log.WARN,
                TAG,
                "INSTALL_SKIP unsupported controllers=${controllers.keys.map { it.name }}",
            )
            return
        }

        val serviceClass = findClass(classLoader, SERVICE)
        val lrcEventClass = findClass(classLoader, LRC_EVENT)
        val songEventClass = findClass(classLoader, SONG_EVENT)
        if (serviceClass == null || lrcEventClass == null || songEventClass == null) {
            module.log(
                Log.WARN,
                TAG,
                "INSTALL_SKIP missing classes service=$serviceClass lrc=$lrcEventClass " +
                    "song=$songEventClass",
            )
            return
        }

        val deliverMethod = runCatching {
            serviceClass.getDeclaredMethod("onEvent", lrcEventClass)
        }.getOrNull()
        val eventCtor = runCatching {
            lrcEventClass.getConstructor(String::class.java, String::class.java)
        }.getOrNull()
        if (deliverMethod == null || eventCtor == null) {
            module.log(
                Log.WARN,
                TAG,
                "INSTALL_SKIP deliver=$deliverMethod ctor=$eventCtor",
            )
            return
        }
        deliverMethod.isAccessible = true
        eventCtor.isAccessible = true

        val grouped = bindings.groupBy { it.base }
        val allSessions = LinkedHashMap<Class<*>, Field>()
        val serviceControllerFields = LinkedHashMap<String, Field>()
        val hookedMethods = HashSet<String>()

        for ((base, group) in grouped) {
            val serviceField = serviceFields(serviceClass).firstOrNull { it.type == base }
                ?: serviceFields(serviceClass).firstOrNull { it.type.isAssignableFrom(base) || base.isAssignableFrom(it.type) }
            if (serviceField == null) {
                module.log(
                    Log.WARN,
                    TAG,
                    "INSTALL_SKIP no service field for base=${base.name} controllers=${group.map { it.controller.name }}",
                )
                continue
            }
            serviceField.isAccessible = true
            serviceControllerFields[serviceField.declaringClass.name + "#" + serviceField.name + ":" + serviceField.type.name] = serviceField
            for (binding in group) {
                allSessions[binding.controller] = binding.sessionField
            }

            // Hook unique support/musicId methods once per declaring method.
            val supportMethod = group.first().support
            val musicIdMethod = group.first().musicId
            val supportKey = supportMethod.declaringClass.name + "#" + supportMethod.name
            val musicKey = musicIdMethod.declaringClass.name + "#" + musicIdMethod.name

            if (hookedMethods.add(supportKey)) {
                supportMethod.isAccessible = true
                runCatching {
                    module.hook(supportMethod)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (cleanedUp) return@intercept chain.proceed()
                            val result = chain.proceed()
                            if (enabled && active(chain.thisObject)) {
                                val value = result as? Int
                                if (value != null) return@intercept value or SUPPORTS_LYRICS
                            }
                            result
                        }
                }.onFailure {
                    module.log(Log.WARN, TAG, "HOOK_SUPPORT_ERROR ${supportMethod.declaringClass.name}.${supportMethod.name} ${it.message}")
                }.onSuccess {
                    module.log(Log.INFO, TAG, "Hooked support ${supportMethod.declaringClass.name}.${supportMethod.name}()")
                }
            }
            if (hookedMethods.add(musicKey)) {
                musicIdMethod.isAccessible = true
                runCatching {
                    module.hook(musicIdMethod)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (cleanedUp) return@intercept chain.proceed()
                            val result = chain.proceed()
                            val owner = chain.thisObject
                            // Only synthesise an id when the controller has none of its own:
                            // native Vivo partners already return a real music id and supply their own lyrics.
                            if (enabled && active(owner) && (result as? String).isNullOrBlank()) {
                                val track = track(owner)
                                if (track != null) {
                                    request(owner, track)
                                    return@intercept track.id
                                } else {
                                    module.log(Log.DEBUG, TAG, "No track metadata for ${owner.javaClass.name}")
                                }
                            }
                            result
                        }
                }.onFailure {
                    module.log(Log.WARN, TAG, "HOOK_MUSIC_ID_ERROR ${musicIdMethod.declaringClass.name}.${musicIdMethod.name} ${it.message}")
                }.onSuccess {
                    module.log(Log.INFO, TAG, "Hooked musicId ${musicIdMethod.declaringClass.name}.${musicIdMethod.name}()")
                }
            }
        }

        if (allSessions.isEmpty() || serviceControllerFields.isEmpty()) {
            module.log(
                Log.WARN,
                TAG,
                "INSTALL_SKIP no hookable controller groups (bindings=${bindings.size})",
            )
            return
        }

        hooks = Hooks(allSessions, serviceControllerFields.values.toList(), deliverMethod, eventCtor)

        var hooked = hookedMethods.size
        runCatching {
            val onCreate = serviceClass.getDeclaredMethod("onCreate")
            onCreate.isAccessible = true
            module.hook(onCreate)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp) return@intercept chain.proceed()
                    val result = chain.proceed()
                    captureService(chain.thisObject)
                    result
                }
            hooked++
        }.onFailure { module.log(Log.WARN, TAG, "HOOK_ONCREATE_ERROR ${it.message}") }

        runCatching {
            val songEvent = serviceClass.getDeclaredMethod("onEvent", songEventClass)
            songEvent.isAccessible = true
            module.hook(songEvent)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp) return@intercept chain.proceed()
                    val result = chain.proceed()
                    captureService(chain.thisObject)
                    result
                }
            hooked++
        }.onFailure { module.log(Log.WARN, TAG, "HOOK_SONG_EVENT_ERROR ${it.message}") }

        module.log(
            Log.INFO,
            TAG,
            "Installed PlayerLyricsHook (enabled=$enabled controllers=${allSessions.keys.map { it.name }} " +
                "serviceFields=${serviceControllerFields.values.map { it.type.name + "#" + it.name }} hooks=$hooked)",
        )
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null && key != enabledKey) return
        reloadConfig()
    }

    private fun reloadConfig() {
        if (cleanedUp) {
            enabled = false
            return
        }
        val previous = enabled
        val next = runCatching {
            prefsProvider()?.getBoolean(enabledKey, false) == true
        }.getOrDefault(false)
        enabled = next
        if (previous != next) {
            module.log(Log.INFO, TAG, "Config enabled=$enabled")
        }
        if (!next) {
            synchronized(lock) {
                current = null
                currentOwner = 0
            }
        }
    }

    private fun captureService(service: Any?) {
        if (service == null || cleanedUp) return
        if (serviceRef?.get() !== service) {
            serviceRef = WeakReference(service)
        }
        if (registerHooked.compareAndSet(false, true)) {
            runCatching { hookRegister(service) }
                .onFailure { module.log(Log.WARN, TAG, "REGISTER_HOOK_ERROR ${it.message}") }
        }
    }

    private fun hookRegister(service: Any) {
        val binderValues = serviceHierarchy(service.javaClass)
            .flatMap { it.declaredFields.toList() }
            .filter { Binder::class.java.isAssignableFrom(it.type) }
            .mapNotNull { field ->
                runCatching {
                    field.isAccessible = true
                    field.get(service)
                }.getOrNull()
            }
            .toList()
        val methods = LinkedHashSet<Method>()
        for (value in binderValues) {
            for (cls in classHierarchy(value.javaClass)) {
                for (method in cls.declaredMethods) {
                    val params = method.parameterTypes
                    if (params.size == 2 &&
                        params[0] == List::class.java &&
                        IInterface::class.java.isAssignableFrom(params[1])
                    ) {
                        methods.add(method)
                    }
                }
            }
        }
        if (methods.size != 1) {
            module.log(
                Log.INFO,
                TAG,
                "Register hooks skipped (binderValues=${binderValues.size} methods=${methods.size})",
            )
            return
        }
        val method = methods.first()
        method.isAccessible = true
        module.hook(method)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                if (cleanedUp) return@intercept chain.proceed()
                val result = chain.proceed()
                main.postDelayed({ resend() }, REGISTER_RESEND_MS)
                result
            }
        module.log(Log.INFO, TAG, "Register hook installed on ${method.declaringClass.name}")
    }

    private fun active(owner: Any?): Boolean {
        if (!enabled || cleanedUp) return false
        return session(owner) != null
    }

    private fun session(owner: Any?): MediaController? {
        if (owner == null) return null
        val activeHooks = hooks ?: return null
        val field = activeHooks.sessions[owner.javaClass] ?: return null
        return runCatching { field.get(owner) as? MediaController }.getOrNull()
    }

    private fun track(owner: Any?): Track? {
        val controller = session(owner) ?: return null
        val metadata = runCatching { controller.metadata }.getOrNull() ?: return null
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
        if (title.isEmpty()) return null
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim().orEmpty()
        val album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty()
        val mediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)?.trim().orEmpty()
        // Exclude artist: Mornye karaoke publishes the current lyric line in
        // METADATA_KEY_ARTIST, which would otherwise change the track id every line.
        val hashSource = "$mediaId\n$title\n$album"
        val id = "oh-lyrics:" + Integer.toHexString(hashSource.hashCode())
        val duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)
        return Track(id, title, artist, album, duration)
    }

    private fun request(owner: Any, track: Track) {
        if (cleanedUp) return
        val startedAt = SystemClock.uptimeMillis()
        val ownerId = System.identityHashCode(owner)
        synchronized(lock) {
            val existing = current
            if (existing?.id == track.id && currentOwner == ownerId) return
            current = track
            currentOwner = ownerId
            val cached = found[track.id]
            if (cached != null) {
                main.postDelayed({ deliver(track.id, cached) }, SETTLE_MS)
            } else if (pending.add(track.id)) {
                runCatching { worker.execute { fetchAndDeliver(track, startedAt) } }
                    .onFailure { pending.remove(track.id) }
            }
        }
    }

    private fun fetchAndDeliver(track: Track, startedAt: Long) {
        if (cleanedUp) return
        var source = "none"
        var localLrc: String? = null
        runCatching {
            val local = LocalMlrc.findRaw(track.title, track.artist)
            if (local != null) {
                localLrc = LocalMlrc.toStandardLrc(local.second)
                if (localLrc != null) source = "local:" + local.first
            }
        }.onFailure { module.log(Log.WARN, TAG, "LOCAL_MLRC_ERROR ${it.message}") }
        val lrc = if (!localLrc.isNullOrBlank()) {
            localLrc
        } else {
            source = "lrclib"
            runCatching { Lrclib.synced(track) }
                .onFailure { module.log(Log.WARN, TAG, "LYRICS_LOOKUP_ERROR ${it.message}") }
                .getOrNull()
        }
        synchronized(lock) {
            pending.remove(track.id)
            if (lrc != null) {
                found[track.id] = lrc
            }
        }
        val summary = if (lrc == null) "lookup failed" else "${lrc.lines().size} lines source=$source"
        module.log(Log.INFO, TAG, "Lyrics $summary for ${track.id} (${track.title})")
        val delay = max(0L, SETTLE_MS - (SystemClock.uptimeMillis() - startedAt))
        main.postDelayed({ deliver(track.id, lrc ?: "") }, delay)
    }

    private fun resend() {
        if (cleanedUp) return
        val track: Track?
        val lrc: String?
        synchronized(lock) {
            track = current
            lrc = track?.let { found[it.id] }
        }
        if (track != null && lrc != null) {
            deliver(track.id, lrc)
        }
    }

    private fun deliver(id: String, lrc: String) {
        if (cleanedUp) return
        val activeHooks = hooks ?: run {
            module.log(Log.WARN, TAG, "DELIVER_SKIP hooks not ready for $id")
            return
        }
        val service = serviceRef?.get() ?: run {
            module.log(Log.WARN, TAG, "DELIVER_SKIP service not captured for $id")
            return
        }
        val controller = activeHooks.serviceControllers.firstNotNullOfOrNull { field ->
            val candidate = runCatching { field.get(service) }.getOrNull() ?: return@firstNotNullOfOrNull null
            if (active(candidate)) candidate else null
        }
        if (controller == null) {
            val any = activeHooks.serviceControllers.firstNotNullOfOrNull { field ->
                runCatching { field.get(service) }.getOrNull()
            }
            module.log(
                Log.WARN,
                TAG,
                "DELIVER_SKIP no active controller for $id (serviceField=${any?.javaClass?.name})",
            )
            return
        }
        val track = track(controller)
        if (track?.id != id) {
            module.log(
                Log.INFO,
                TAG,
                "DELIVER_SKIP track changed expected=$id current=${track?.id}",
            )
            return
        }
        runCatching {
            activeHooks.deliver.invoke(service, activeHooks.event.newInstance(lrc, id))
            module.log(
                Log.INFO,
                TAG,
                if (lrc.isEmpty()) "Lyrics empty (no match) for $id" else "Lyrics sent for $id",
            )
        }.onFailure { module.log(Log.WARN, TAG, "DELIVER_ERROR ${it.message}") }
    }

    private fun findNoArgMethod(
        cls: Class<*>,
        names: List<String>,
        returnType: Class<*>,
    ): Method? = names.firstNotNullOfOrNull { name ->
        runCatching { cls.getDeclaredMethod(name) }
            .getOrNull()
            ?.takeIf { it.parameterTypes.isEmpty() && it.returnType == returnType }
    }

    private fun findNoArgMethodInHierarchy(
        cls: Class<*>,
        names: List<String>,
        returnType: Class<*>,
    ): Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val found = findNoArgMethod(cur, names, returnType)
            if (found != null) return found
            cur = cur.superclass
        }
        return null
    }

    private fun serviceFields(serviceClass: Class<*>): List<Field> =
        serviceHierarchy(serviceClass).flatMap { it.declaredFields.toList() }.toList()

    private fun serviceHierarchy(cls: Class<*>): Sequence<Class<*>> =
        generateSequence(cls) { it.superclass }

    private fun classHierarchy(cls: Class<*>): Sequence<Class<*>> =
        generateSequence(cls) { it.superclass }

    private fun findClass(classLoader: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, classLoader) }.getOrNull()

    private object Lrclib {
        private const val API = "https://lrclib.net/api/"
        private const val AGENT = "OriginHooks/1.0 (vivo Origin player lyrics)"
        private const val CONNECT_TIMEOUT_MS = 6000
        private const val READ_TIMEOUT_MS = 20000

        private val EMPTY_LINE =
            Regex("^(\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?\\])+\\s*$")
        private val FEATURING =
            Regex("\\s*[(\\[](?:feat|ft|with|prod)\\.?\\s[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE)
        private val BRACKET_SUFFIX = Regex("\\s*[(\\[][^)\\]]*[)\\]]\\s*$")
        private val VERSION = Regex("\\s+[-–—]\\s+.*$")
        private val ARTISTS =
            Regex("\\s*(?:,|&|;|\\sfeat\\.?\\s|\\sft\\.?\\s|\\sx\\s)\\s*", RegexOption.IGNORE_CASE)

        private fun titleVariants(raw: String): List<String> {
            val out = LinkedHashSet<String>()
            out.add(raw.trim())
            var current = raw.trim()
            var stripped = BRACKET_SUFFIX.replace(current, "").trim()
            if (stripped.isNotEmpty() && stripped != current) {
                out.add(stripped)
                current = stripped
            }
            val withoutFeat = FEATURING.replace(current, "").trim()
            if (withoutFeat.isNotEmpty()) out.add(withoutFeat)
            val withoutVersion = VERSION.replace(withoutFeat, "").trim()
            if (withoutVersion.isNotEmpty()) out.add(withoutVersion)
            val baseNoVersion = VERSION.replace(raw.trim(), "").trim()
            if (baseNoVersion.isNotEmpty()) {
                val baseFeat = FEATURING.replace(baseNoVersion, "").trim()
                if (baseFeat.isNotEmpty()) out.add(baseFeat)
            }
            return out.filter { it.isNotBlank() }.take(4)
        }

        fun synced(track: Track): String? {
            var failed = false
            fun ask(path: String, params: List<Pair<String, String>>): String? {
                if (failed) return null
                val reply = fetch(path, params)
                if (reply == null) {
                    failed = true
                    return null
                }
                return when (reply.code) {
                    200 -> reply.body
                    404 -> null
                    else -> {
                        failed = true
                        null
                    }
                }
            }
            val durationSec = track.durationMs / 1000.0
            val titles = titleVariants(track.title)
            val artists = linkedSetOf(
                track.artist,
                ARTISTS.split(track.artist).firstOrNull { it.isNotBlank() } ?: track.artist,
            ).filter { it.isNotBlank() }
            for (title in titles.take(3)) {
                for (artist in artists) {
                    // /v2/search is metadata-only (small and fast); /search returns full
                    // lyric bodies for every hit and can be hundreds of kilobytes.
                    val body = ask(
                        "v2/search",
                        listOf("track_name" to title, "artist_name" to artist),
                    )
                    if (failed) return null
                    if (body == null) continue
                    val pick = bestSummary(JSONArray(body), durationSec) ?: continue
                    if (pick.optBoolean("instrumental")) return ""
                    val id = pick.optLong("id", 0L)
                    if (id <= 0L) continue
                    val lyricsBody = ask("get/$id", emptyList())
                    if (failed) return null
                    if (lyricsBody != null) {
                        val json = JSONObject(lyricsBody)
                        if (json.optBoolean("instrumental")) return ""
                        lrcOf(json)?.let { return it }
                    }
                }
            }
            return ""
        }

        private fun bestSummary(items: JSONArray, seconds: Double): JSONObject? {
            var best: JSONObject? = null
            var bestDiff = Double.MAX_VALUE
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val instrumental = item.optBoolean("instrumental")
                if (!instrumental && !item.optBoolean("hasSyncedLyrics")) continue
                val diff = if (seconds > 0.0) {
                    abs(item.optDouble("duration", 0.0) - seconds)
                } else 0.0
                if (best == null || diff < bestDiff) {
                    best = item
                    bestDiff = diff
                }
            }
            return best
        }

        private fun lrcOf(json: JSONObject): String? {
            if (json.isNull("syncedLyrics")) return null
            val raw = json.optString("syncedLyrics")
            if (raw.isBlank()) return null
            return raw.lines().joinToString("\n") { line ->
                if (EMPTY_LINE.matches(line)) line.trimEnd() + "♪" else line
            }
        }

        private fun fetch(path: String, params: List<Pair<String, String>>): Reply? {
            val query = params
                .filter { it.second.isNotBlank() }
                .joinToString("&") { (key, value) ->
                    key + "=" + URLEncoder.encode(value, "UTF-8")
                }
            val suffix = if (query.isEmpty()) "" else "?$query"
            val connection = try {
                URL(API + path + suffix).openConnection() as HttpURLConnection
            } catch (e: IOException) {
                return null
            }
            return try {
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.useCaches = false
                connection.setRequestProperty("User-Agent", AGENT)
                connection.setRequestProperty("Accept", "application/json")
                // LRCLIB/Cloudflare occasionally leaves keep-alive chunked responses
                // without the terminating chunk; reading them hangs until timeout.
                connection.setRequestProperty("Connection", "close")
                val code = connection.responseCode
                val body = if (code == 200) {
                    connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else null
                Reply(code, body)
            } catch (e: IOException) {
                null
            } finally {
                connection.disconnect()
            }
        }
    }

    companion object {
        private const val TAG = "OriginHooks/PlayerLyrics"
        private const val SERVICE = "com.vivo.musicwidgetmix.service.MusicWidgetMixService"
        private const val LRC_EVENT = "com.vivo.musicwidgetmix.event.LrcUpdateEvent"
        private const val SONG_EVENT = "com.vivo.musicwidgetmix.event.SongInfoChangeEvent"
        private const val SETTLE_MS = 400L
        private const val REGISTER_RESEND_MS = 700L
        private const val SUPPORTS_LYRICS = 8

        // Newer OriginOS musicwidgetmix controllers and OriginOS 5 p3 controllers.
        // p3.j1 is Kugou (extends p3.i4 -> p3.i2); p3.i2 declares o()/t() base methods.
        private val CONTROLLER_CLASSES = listOf(
            "com.vivo.musicwidgetmix.controller.p0",
            "com.vivo.musicwidgetmix.controller.c3",
            "com.vivo.musicwidgetmix.controller.o0",
            "com.vivo.musicwidgetmix.controller.b3",
            "com.vivo.musicwidgetmix.controller.n0",
            "com.vivo.musicwidgetmix.controller.z2",
            "p3.d0",
            "p3.f2",
            "p3.g",
            "p3.i2",
            "p3.i4",
            "p3.j1",
        )
    }
}
