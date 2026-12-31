package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.content.res.Resources
import android.media.MediaMetadata
import android.media.session.MediaController
import android.os.Binder
import android.os.Handler
import android.os.IInterface
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.TextView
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
    private val masterEnabledKey =
        HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP)
    private val playerSubKey =
        HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_PLAYER_LYRICS)

    @Volatile private var enabled: Boolean = false
    @Volatile private var onlineFetch: Boolean = true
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
    private val sessionFieldCache = java.util.concurrent.ConcurrentHashMap<Class<*>, Any>()
    private val loggedControllers = Collections.synchronizedSet(HashSet<String>())

    private data class Track(
        val id: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
    )

    private class Hooks(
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
        sessionFieldCache.clear()
        loggedControllers.clear()
        synchronized(lock) {
            pending.clear()
            found.clear()
            current = null
            currentOwner = 0
        }
    }

    private data class BaseGroup(
        val base: Class<*>,
        val serviceField: Field,
        val support: Method,
        val musicId: Method,
    )

    private fun installInternal(classLoader: ClassLoader) {
        val serviceClass = findClass(classLoader, SERVICE)
        val lrcEventClass = findClass(classLoader, LRC_EVENT)
        val songEventClass = findClass(classLoader, SONG_EVENT)
        val stateEventClass = findClass(classLoader, STATE_EVENT)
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

        // Discover the abstract/base music controller directly from MusicWidgetMixService fields
        // (works across OriginOS 5 p3.i2, OriginOS 6/7 controller.b3/c3, and any future ProGuard
        // renames of concrete MediaSessionController subclasses such as y2/z2/o0/g).
        val baseGroups = ArrayList<BaseGroup>()
        val seenBases = HashSet<Class<*>>()
        for (field in serviceFields(serviceClass)) {
            val type = field.type
            if (type.isPrimitive || type.isArray || type == String::class.java) continue
            val pkgName = type.name
            if (pkgName.startsWith("android.") || pkgName.startsWith("java.") || pkgName.startsWith("javax.")) {
                continue
            }
            if (!seenBases.add(type)) continue
            val support = findNoArgMethodInHierarchy(type, listOf("u", "t"), Integer.TYPE) ?: continue
            val musicId = findNoArgMethodInHierarchy(type, listOf("p", "o"), String::class.java) ?: continue
            field.isAccessible = true
            baseGroups.add(BaseGroup(type, field, support, musicId))
        }

        if (baseGroups.isEmpty()) {
            module.log(Log.WARN, TAG, "INSTALL_SKIP no compatible controller field found on $SERVICE")
            return
        }

        val serviceControllerFields = LinkedHashMap<String, Field>()
        val hookedMethods = HashSet<String>()

        for (group in baseGroups) {
            val sf = group.serviceField
            serviceControllerFields[sf.declaringClass.name + "#" + sf.name + ":" + sf.type.name] = sf

            val supportMethod = group.support
            val musicIdMethod = group.musicId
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

        if (serviceControllerFields.isEmpty()) {
            module.log(Log.WARN, TAG, "INSTALL_SKIP no hookable controller groups")
            return
        }

        hooks = Hooks(serviceControllerFields.values.toList(), deliverMethod, eventCtor)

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

        if (stateEventClass != null) {
            runCatching {
                val stateEvent = serviceClass.getDeclaredMethod("onEvent", stateEventClass)
                stateEvent.isAccessible = true
                module.hook(stateEvent)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (cleanedUp) return@intercept chain.proceed()
                        val result = chain.proceed()
                        captureService(chain.thisObject)
                        result
                    }
                hooked++
            }
        }

        module.log(
            Log.INFO,
            TAG,
            "Installed PlayerLyricsHook (enabled=$enabled onlineFetch=$onlineFetch " +
                "serviceFields=${serviceControllerFields.values.map { it.type.name + "#" + it.name }} hooks=$hooked)",
        )
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != masterEnabledKey &&
            key != playerSubKey &&
            key != HookPreferences.KEY_LYRIC_STRIP_ONLINE_FETCH
        ) return
        reloadConfig()
    }

    private fun reloadConfig() {
        if (cleanedUp) {
            enabled = false
            return
        }
        val previous = enabled
        val prefs = runCatching { prefsProvider() }.getOrNull()
        val master = runCatching {
            prefs?.getBoolean(masterEnabledKey, false) == true
        }.getOrDefault(false)
        val sub = runCatching {
            prefs?.getBoolean(playerSubKey, true) ?: true
        }.getOrDefault(true)
        onlineFetch = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_LYRIC_STRIP_ONLINE_FETCH, true) ?: true
        }.getOrDefault(true)
        val next = master && sub
        enabled = next
        if (previous != next) {
            module.log(Log.INFO, TAG, "Config enabled=$enabled (master=$master sub=$sub onlineFetch=$onlineFetch)")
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
        val cls = owner.javaClass
        val cached = sessionFieldCache.computeIfAbsent(cls) { target ->
            var cur: Class<*>? = target
            var foundField: Field? = null
            while (cur != null && cur != Any::class.java && foundField == null) {
                foundField = cur.declaredFields.firstOrNull { it.type == MediaController::class.java }
                cur = cur.superclass
            }
            if (foundField != null) {
                foundField.isAccessible = true
                if (loggedControllers.add(target.name)) {
                    module.log(Log.INFO, TAG, "Discovered MediaController ${target.name}#${foundField.name}")
                }
                foundField
            } else {
                NO_SESSION_FIELD
            }
        }
        val field = cached as? Field ?: return null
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
        } else if (onlineFetch) {
            source = "lrclib"
            runCatching { Lrclib.synced(track) }
                .onFailure { module.log(Log.WARN, TAG, "LYRICS_LOOKUP_ERROR ${it.message}") }
                .getOrNull()
        } else {
            null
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
        private const val STATE_EVENT = "com.vivo.musicwidgetmix.event.StateChangeEvent"
        private const val SETTLE_MS = 400L
        private const val REGISTER_RESEND_MS = 700L
        private const val SUPPORTS_LYRICS = 8
        private val NO_SESSION_FIELD = Any()
    }
}

/**
 * Customizes Origin Player lyric font size across OriginOS 5, 6, and 7 in any host process
 * that inflates `com.vivo.musicwidgetmix` views (`com.vivo.musicwidgetmix`, `com.android.systemui`,
 * `com.vivo.systemuiplugin`, `com.vivo.sps`, `com.bbk.launcher2`).
 *
 * Targets:
 * - Full scrolling lyric list: `com.vivo.musicwidgetmix.lrc.LyricListTextView`
 * - Compact single-line lyric: `com.vivo.musicwidgetmix.view.steep.MarqueeTextView` inside
 *   `MusicAnimTextView` whose view id entry name is `tv_lrc`.
 *
 * Scales proportionally from stock (`18 sp` = `1.0f` untouched) so active/inactive highlight
 * animations, flip cover screens, and OS 5/6/7 defaults stay consistent and restore cleanly.
 */
class PlayerLyricsFontHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val masterEnabledKey =
        HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP)
    private val playerSubKey =
        HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_PLAYER_LYRICS)

    @Volatile private var activeScale: Float = 1f
    @Volatile private var cleanedUp: Boolean = false
    private val installed = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val applying = ThreadLocal<Boolean>()

    private data class StockFontSpec(
        val unit: Int,
        val rawSize: Float,
        val lastNonPxNs: Long,
    )

    private val trackedViews = Collections.synchronizedMap(WeakHashMap<TextView, StockFontSpec>())
    private val tvLrcIdCache = Collections.synchronizedMap(WeakHashMap<Resources, MutableMap<Int, Boolean>>())

    fun install() {
        if (cleanedUp) return
        reloadConfig()
        if (!installed.compareAndSet(false, true)) return
        runCatching {
            val setTextSize = TextView::class.java.getDeclaredMethod(
                "setTextSize",
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
            ).apply { isAccessible = true }
            module.hook(setTextSize)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || applying.get() == true) return@intercept chain.proceed()
                    val tv = chain.thisObject as? TextView ?: return@intercept chain.proceed()
                    val clsName = tv.javaClass.name
                    val matched = clsName == CLASS_LYRIC_LIST_TEXT_VIEW ||
                        (clsName == CLASS_MARQUEE_TEXT_VIEW && isTvLrcChild(tv))
                    if (!matched) return@intercept chain.proceed()

                    val unit = (chain.getArg(0) as? Int) ?: return@intercept chain.proceed()
                    val rawSize = (chain.getArg(1) as? Float) ?: return@intercept chain.proceed()
                    if (!rawSize.isFinite() || rawSize <= 0f) return@intercept chain.proceed()

                    val nowNs = System.nanoTime()
                    val existing = synchronized(trackedViews) { trackedViews[tv] }
                    // Avoid double-scaling when Vivo's FontSizeUtils (g1.e) clamps an SP call
                    // immediately afterward using COMPLEX_UNIT_PX.
                    if (unit == TypedValue.COMPLEX_UNIT_PX &&
                        existing != null &&
                        existing.unit != TypedValue.COMPLEX_UNIT_PX &&
                        (nowNs - existing.lastNonPxNs) in 0L..FONT_CLAMP_WINDOW_NS
                    ) {
                        return@intercept chain.proceed()
                    }

                    val nonPxTs = if (unit != TypedValue.COMPLEX_UNIT_PX) nowNs else 0L
                    synchronized(trackedViews) {
                        trackedViews[tv] = StockFontSpec(unit, rawSize, nonPxTs)
                    }

                    val scale = activeScale
                    if (scale == 1f) return@intercept chain.proceed()
                    val scaled = computeScaledSize(unit, rawSize, scale)
                    val args = chain.args.toTypedArray()
                    args[1] = scaled
                    chain.proceed(args)
                }
            module.log(Log.INFO, TAG, "Installed PlayerLyricsFontHook (scale=$activeScale)")
        }.onFailure {
            installed.set(false)
            module.log(Log.WARN, TAG, "Failed to install PlayerLyricsFontHook: ${it.message}")
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != masterEnabledKey &&
            key != playerSubKey &&
            key != HookPreferences.KEY_PLAYER_LYRICS_FONT_SP
        ) {
            return
        }
        val prev = activeScale
        reloadConfig()
        if (activeScale != prev) {
            reapplyTrackedViews(activeScale)
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        activeScale = 1f
        mainHandler.removeCallbacksAndMessages(null)
        val snapshot = synchronized(trackedViews) {
            val list = trackedViews.entries.map { it.key to it.value }
            trackedViews.clear()
            list
        }
        synchronized(tvLrcIdCache) { tvLrcIdCache.clear() }
        if (snapshot.isNotEmpty()) {
            mainHandler.post { applyScaleToSnapshot(snapshot, 1f) }
        }
    }

    private fun reloadConfig() {
        if (cleanedUp) {
            activeScale = 1f
            return
        }
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        val master = runCatching { prefs.getBoolean(masterEnabledKey, false) }.getOrDefault(false)
        val sub = runCatching { prefs.getBoolean(playerSubKey, true) }.getOrDefault(true)
        val fontSp = runCatching {
            prefs.getInt(HookPreferences.KEY_PLAYER_LYRICS_FONT_SP, DEFAULT_FONT_SP)
        }.getOrDefault(DEFAULT_FONT_SP).coerceIn(10, 28)
        activeScale = if (master && sub && fontSp != DEFAULT_FONT_SP) {
            fontSp.toFloat() / DEFAULT_FONT_SP.toFloat()
        } else {
            1f
        }
    }

    private fun reapplyTrackedViews(scale: Float) {
        val snapshot = synchronized(trackedViews) {
            trackedViews.entries.map { it.key to it.value }
        }
        if (snapshot.isEmpty()) return
        mainHandler.post {
            if (cleanedUp && scale != 1f) return@post
            applyScaleToSnapshot(snapshot, scale)
        }
    }

    private fun applyScaleToSnapshot(snapshot: List<Pair<TextView, StockFontSpec>>, scale: Float) {
        applying.set(true)
        try {
            for ((tv, spec) in snapshot) {
                runCatching {
                    val target = if (scale == 1f) spec.rawSize else computeScaledSize(spec.unit, spec.rawSize, scale)
                    tv.setTextSize(spec.unit, target)
                    tv.requestLayout()
                }
            }
        } finally {
            applying.set(false)
        }
    }

    private fun computeScaledSize(unit: Int, rawSize: Float, scale: Float): Float =
        if (unit == TypedValue.COMPLEX_UNIT_PX) {
            (rawSize * scale).coerceIn(rawSize * 0.5f, rawSize * 2.0f)
        } else {
            (rawSize * scale).coerceIn(8f, 36f)
        }

    private fun isTvLrcChild(tv: TextView): Boolean {
        val parent = tv.parent as? View ?: return false
        if (parent.javaClass.name != CLASS_MUSIC_ANIM_TEXT_VIEW) return false
        val id = parent.id
        if (id == View.NO_ID || id == 0) return false
        val res = parent.resources ?: return false
        val resMap = synchronized(tvLrcIdCache) {
            tvLrcIdCache.getOrPut(res) { HashMap() }
        }
        synchronized(resMap) {
            resMap[id]?.let { return it }
        }
        val isLrc = runCatching { res.getResourceEntryName(id) == "tv_lrc" }.getOrDefault(false)
        synchronized(resMap) {
            resMap[id] = isLrc
        }
        return isLrc
    }

    companion object {
        private const val TAG = "OriginHooks/PlayerLyricsFont"
        private const val DEFAULT_FONT_SP = 18
        private const val FONT_CLAMP_WINDOW_NS = 15_000_000L
        private const val CLASS_LYRIC_LIST_TEXT_VIEW = "com.vivo.musicwidgetmix.lrc.LyricListTextView"
        private const val CLASS_MARQUEE_TEXT_VIEW = "com.vivo.musicwidgetmix.view.steep.MarqueeTextView"
        private const val CLASS_MUSIC_ANIM_TEXT_VIEW = "com.vivo.musicwidgetmix.view.steep.MusicAnimTextView"
    }
}
