package com.originhooks.app.xposed.handlers

import android.os.Environment
import android.os.SystemClock
import java.io.File
import java.util.Locale

data class TimedLyricWord(val timeMs: Long, val text: String)

data class TimedLyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<TimedLyricWord> = emptyList(),
)

/**
 * Local Mornye ".mlrc" / plain ".lrc" lyrics lookup + parser shared by the karaoke
 * strip (SystemUI) and PlayerLyrics (MusicWidgetMix). Mornye stores downloaded
 * word-synced lyrics next to the tracks, e.g. /storage/emulated/0/Music/Title - Artist.mlrc.
 */
object LocalMlrc {
    private val LINE_TIME = Regex("""^\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]\s*(.*)$""")
    private val WORD_TAG = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val VOICE_PREFIX = Regex("""^v\d+\s*:\s*""", RegexOption.IGNORE_CASE)
    private val HEADER_TI = Regex("""^\[ti:(.*)]\s*$""", RegexOption.IGNORE_CASE)
    private val HEADER_AR = Regex("""^\[ar:(.*)]\s*$""", RegexOption.IGNORE_CASE)
    private val NOISE = Regex(
        """\s*[\[(](?:official\s+video|official\s+audio|lyrics?|mv|hd|4k|remastered|feat\..*?)[\])]""",
        RegexOption.IGNORE_CASE,
    )
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")

    private data class Entry(
        val file: File,
        val titleNorm: String,
        val artistNorm: String,
        val baseNorm: String,
    )

    private const val INDEX_TTL_MS = 30_000L

    @Volatile
    private var index: List<Entry> = emptyList()

    @Volatile
    private var indexBuiltAtElapsedMs: Long = 0L

    private fun candidateDirs(): List<File> {
        val dirs = LinkedHashSet<File>()
        runCatching {
            val ext = Environment.getExternalStorageDirectory()
            if (ext != null) {
                dirs.add(File(ext, "Music"))
                dirs.add(File(ext, "Download"))
                dirs.add(File(ext, "Documents"))
            }
        }
        dirs.add(File("/storage/emulated/0/Music"))
        dirs.add(File("/storage/emulated/0/Download"))
        dirs.add(File("/storage/emulated/0/Documents"))
        return dirs.toList()
    }

    private fun normalize(raw: String): String =
        raw.replace(NOISE, " ")
            .lowercase(Locale.ROOT)
            .replace(NON_WORD, " ")
            .trim()
            .replace(Regex("""\s+"""), " ")

    private fun buildIndex(): List<Entry> {
        val result = ArrayList<Entry>()
        for (dir in candidateDirs()) {
            val files = runCatching {
                dir.listFiles()?.filter {
                    it.isFile && (it.name.endsWith(".mlrc", true) || it.name.endsWith(".lrc", true))
                }.orEmpty()
            }.getOrDefault(emptyList())
            for (file in files) {
                val header = runCatching {
                    file.inputStream().bufferedReader(Charsets.UTF_8).use { reader ->
                        val sb = StringBuilder()
                        var lineNo = 0
                        while (lineNo < 40) {
                            val line = reader.readLine() ?: break
                            sb.append(line).append('\n')
                            lineNo++
                        }
                        sb.toString()
                    }
                }.getOrDefault("")
                val base = file.name
                    .removeSuffix(".mlrc")
                    .removeSuffix(".MLRC")
                    .removeSuffix(".lrc")
                    .removeSuffix(".LRC")
                var headerTitle = ""
                var headerArtist = ""
                for (line in header.lineSequence()) {
                    HEADER_TI.matchEntire(line.trim())?.let { headerTitle = it.groupValues[1] }
                    HEADER_AR.matchEntire(line.trim())?.let { headerArtist = it.groupValues[1] }
                }
                val parts = base.split(" - ", limit = 2)
                val title = headerTitle.ifBlank { parts.getOrNull(0).orEmpty() }
                val artist = headerArtist.ifBlank { parts.getOrNull(1).orEmpty() }
                result.add(
                    Entry(
                        file = file,
                        titleNorm = normalize(title),
                        artistNorm = normalize(artist),
                        baseNorm = normalize(base),
                    ),
                )
            }
        }
        return result
    }

    private fun ensureIndex(): List<Entry> {
        val now = SystemClock.elapsedRealtime()
        val builtAt = indexBuiltAtElapsedMs
        if (builtAt != 0L && now - builtAt < INDEX_TTL_MS) return index
        synchronized(this) {
            val t = SystemClock.elapsedRealtime()
            if (indexBuiltAtElapsedMs == 0L || t - indexBuiltAtElapsedMs >= INDEX_TTL_MS) {
                index = buildIndex()
                indexBuiltAtElapsedMs = t
            }
            return index
        }
    }

    private fun splitTitleArtist(title: String, artist: String): Pair<String, String> {
        val cleanArtist = artist.trim()
        val cleanTitle = title.trim()
        if (cleanArtist.isNotEmpty() &&
            !cleanArtist.equals("unknown", true) &&
            !cleanArtist.equals("unknown artist", true) &&
            cleanArtist != "未知歌手" &&
            cleanArtist != "未知艺术家"
        ) {
            return cleanTitle to cleanArtist.substringBefore(",").substringBefore("&").trim()
        }
        val sep = cleanTitle.indexOf(" - ")
        if (sep > 0 && sep < cleanTitle.length - 3) {
            return cleanTitle.substring(0, sep).trim() to cleanTitle.substring(sep + 3).trim()
        }
        return cleanTitle to ""
    }

    /** Returns (file name, raw text) for the best local lyrics match, or null. */
    fun findRaw(title: String, artist: String): Pair<String, String>? {
        findBest(title, artist)?.let { return it }
        // Some players (e.g. Mornye karaoke mode) overwrite METADATA_KEY_ARTIST with the
        // current lyric line while keeping title/album stable. Retry by title alone.
        if (artist.isNotBlank()) {
            findBest(title, "")?.let { return it }
        }
        return null
    }

    private fun findBest(title: String, artist: String): Pair<String, String>? {
        if (title.isBlank()) return null
        val (plainTitle, plainArtist) = splitTitleArtist(title, artist)
        val titleNorm = normalize(plainTitle)
        if (titleNorm.isEmpty()) return null
        val artistNorm = normalize(plainArtist)
        val entries = ensureIndex()
        if (entries.isEmpty()) return null

        fun score(entry: Entry): Int {
            var score = 0
            if (entry.titleNorm == titleNorm) score += 100
            else if (entry.titleNorm.isNotEmpty() &&
                (entry.titleNorm.startsWith(titleNorm) || titleNorm.startsWith(entry.titleNorm))
            ) score += 45
            if (artistNorm.isNotEmpty()) {
                if (entry.artistNorm == artistNorm) score += 80
                else if (entry.artistNorm.contains(artistNorm) || artistNorm.contains(entry.artistNorm)) score += 45
                else if (entry.baseNorm.contains(artistNorm)) score += 25
            }
            val exactBase = normalize(if (artistNorm.isNotEmpty()) "$plainTitle $plainArtist" else plainTitle)
            if (entry.baseNorm == exactBase) score += 120
            return score
        }

        val best = entries.map { it to score(it) }
            .filter { (entry, score) ->
                score >= (if (artistNorm.isNotEmpty()) 125 else 100) &&
                    (artistNorm.isEmpty() || entry.artistNorm.isEmpty() ||
                        entry.artistNorm.contains(artistNorm) || artistNorm.contains(entry.artistNorm) ||
                        entry.baseNorm.contains(artistNorm))
            }
            .maxByOrNull { it.second }
            ?.first ?: return null
        val raw = runCatching { best.file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return best.file.name to raw
    }

    private fun parseFraction(raw: String): Long = when (raw.length) {
        1 -> (raw.toLongOrNull() ?: 0L) * 100L
        2 -> (raw.toLongOrNull() ?: 0L) * 10L
        3 -> raw.toLongOrNull() ?: 0L
        else -> 0L
    }

    private fun parseTime(min: String, sec: String, frac: String?): Long =
        (min.toLongOrNull() ?: 0L) * 60_000L + (sec.toLongOrNull() ?: 0L) * 1000L + parseFraction(frac.orEmpty())

    /** Parses standard LRC, enhanced LRC and Mornye .mlrc word-synced lines. */
    fun parse(raw: String): List<TimedLyricLine> {
        val out = ArrayList<TimedLyricLine>()
        for (rawLine in raw.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("[x-", ignoreCase = true)) continue
            val match = LINE_TIME.matchEntire(line) ?: continue
            val timeMs = parseTime(match.groupValues[1], match.groupValues[2], match.groupValues[3].takeIf { it.isNotEmpty() })
            var content = match.groupValues[4].trim()
            content = VOICE_PREFIX.replaceFirst(content, "").trim()
            if (content.isEmpty()) {
                out.add(TimedLyricLine(timeMs, ""))
                continue
            }
            val tags = WORD_TAG.findAll(content).toList()
            if (tags.isNotEmpty()) {
                val words = ArrayList<TimedLyricWord>()
                for (i in tags.indices) {
                    val tag = tags[i]
                    val textStart = tag.range.last + 1
                    val textEnd = tags.getOrNull(i + 1)?.range?.first ?: content.length
                    if (textStart >= content.length || textStart > textEnd) continue
                    val text = content.substring(textStart, textEnd)
                    if (text.isEmpty()) continue
                    val wordMs = parseTime(
                        tag.groupValues[1],
                        tag.groupValues[2],
                        tag.groupValues[3].takeIf { it.isNotEmpty() },
                    )
                    words.add(TimedLyricWord(wordMs, text))
                }
                if (words.isNotEmpty()) {
                    val fullText = words.joinToString("") { it.text }.trim()
                    if (fullText.isNotEmpty()) out.add(TimedLyricLine(timeMs, fullText, words))
                    continue
                }
            }
            val plain = WORD_TAG.replace(content, "").trim()
            if (plain.isNotEmpty() || out.isNotEmpty()) out.add(TimedLyricLine(timeMs, plain))
        }
        out.sortBy { it.timeMs }
        return out
    }

    /** Converts .mlrc/enhanced LRC into plain synced LRC for MusicWidgetMix. */
    fun toStandardLrc(raw: String): String? {
        val lines = parse(raw)
        if (lines.isEmpty()) return null
        val sb = StringBuilder()
        for (line in lines) {
            val min = line.timeMs / 60_000L
            val sec = (line.timeMs % 60_000L) / 1000L
            val cs = (line.timeMs % 1000L) / 10L
            sb.append('[')
            sb.append(min.toString().padStart(2, '0'))
            sb.append(':')
            sb.append(sec.toString().padStart(2, '0'))
            sb.append('.')
            sb.append(cs.toString().padStart(2, '0'))
            sb.append(']')
            sb.append(line.text.ifEmpty { "♪" })
            sb.append('\n')
        }
        return sb.toString()
    }
}
