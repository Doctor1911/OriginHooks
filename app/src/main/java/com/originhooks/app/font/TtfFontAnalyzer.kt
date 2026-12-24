package com.originhooks.app.font

import kotlin.math.roundToInt

/**
 * Lightweight, zero-dependency TrueType / OpenType SFNT analyzer.
 * Validates font structure and inspects metadata, Variable Font `fvar` weight axis,
 * Vietnamese NFC + NFD combining diacritic coverage, and CJK full-width punctuation metrics.
 */
object TtfFontAnalyzer {

    const val SFNT_TRUETYPE = 0x00010000
    const val SFNT_APPLE_TRUE = 0x74727565 // 'true'
    const val SFNT_OTTO = 0x4F54544F       // 'OTTO' (CFF/OTF)
    const val SFNT_TTCF = 0x74746366       // 'ttcf' (TrueType Collection)

    /** 134 precomposed Vietnamese accented letters (lowercase + uppercase, NFC). */
    const val VIETNAMESE_NFC_CHARS =
        "áàảãạăắằẳẵặâấầẩẫậđéèẻẽẹêếềểễệíìỉĩịóòỏõọôốồổỗộơớờởỡợúùủũụưứừửữựýỳỷỹỵ" +
            "ÁÀẢÃẠĂẮẰẲẴẶÂẤẦẨẪẬĐÉÈẺẼẸÊẾỀỂỄỆÍÌỈĨỊÓÒỎÕỌÔỐỒỔỖỘƠỚỜỞỠỢÚÙỦŨỤƯỨỪỬỮỰÝỲỶỸỴ"

    /** 8 Unicode combining diacritics used in Vietnamese NFD strings (heavy in Vivo OriginOS ROMs). */
    val VIETNAMESE_NFD_MARKS = intArrayOf(
        0x0300, // COMBINING GRAVE ACCENT
        0x0301, // COMBINING ACUTE ACCENT
        0x0302, // COMBINING CIRCUMFLEX ACCENT
        0x0303, // COMBINING TILDE
        0x0306, // COMBINING BREVE
        0x0309, // COMBINING HOOK ABOVE
        0x031B, // COMBINING HORN
        0x0323, // COMBINING DOT BELOW
    )

    internal data class TableEntry(
        val tag: String,
        val checkSum: Long,
        val offset: Int,
        val length: Int,
    )

    internal fun parseTables(data: ByteArray): Map<String, TableEntry>? {
        if (data.size < 12) return null
        val sfnt = readInt32(data, 0)
        if (sfnt != SFNT_TRUETYPE && sfnt != SFNT_APPLE_TRUE && sfnt != SFNT_OTTO) return null
        val numTables = readUInt16(data, 4)
        if (numTables <= 0 || numTables > 256 || 12 + numTables * 16 > data.size) return null
        val map = LinkedHashMap<String, TableEntry>(numTables)
        for (i in 0 until numTables) {
            val base = 12 + i * 16
            val tag = String(data, base, 4, Charsets.US_ASCII)
            val csum = readUInt32(data, base + 4)
            val off = readInt32(data, base + 8)
            val len = readInt32(data, base + 12)
            if (off < 0 || len < 0 || off.toLong() + len.toLong() > data.size.toLong()) return null
            map[tag] = TableEntry(tag, csum, off, len)
        }
        return map
    }

    fun analyze(data: ByteArray): FontInspectInfo {
        if (data.size < 64) {
            return FontInspectInfo(isValid = false, errorReason = "File too small")
        }
        val sfnt = readInt32(data, 0)
        if (sfnt == SFNT_TTCF) {
            return FontInspectInfo(isValid = false, errorReason = "TTC font collection is not supported; use .ttf or .otf")
        }
        if (sfnt != SFNT_TRUETYPE && sfnt != SFNT_APPLE_TRUE && sfnt != SFNT_OTTO) {
            return FontInspectInfo(isValid = false, errorReason = "Invalid TTF/OTF header")
        }
        val tables = parseTables(data)
            ?: return FontInspectInfo(isValid = false, errorReason = "Corrupt SFNT table directory")

        val head = tables["head"]
            ?: return FontInspectInfo(isValid = false, errorReason = "Missing head table")
        val hhea = tables["hhea"]
            ?: return FontInspectInfo(isValid = false, errorReason = "Missing hhea table")
        val maxp = tables["maxp"]
            ?: return FontInspectInfo(isValid = false, errorReason = "Missing maxp table")
        val cmap = tables["cmap"]
            ?: return FontInspectInfo(isValid = false, errorReason = "Missing cmap table")

        if (head.length < 54 || hhea.length < 36 || maxp.length < 6) {
            return FontInspectInfo(isValid = false, errorReason = "Truncated core SFNT tables")
        }

        val isTrueType = sfnt != SFNT_OTTO && tables.containsKey("glyf") && tables.containsKey("loca")
        val upm = readUInt16(data, head.offset + 18).coerceAtLeast(16)
        val locaFormat = readInt16(data, head.offset + 50)
        val numGlyphs = readUInt16(data, maxp.offset + 4)
        val numHMetrics = readUInt16(data, hhea.offset + 34)
        val weightClass = tables["OS/2"]?.takeIf { it.length >= 6 }
            ?.let { readUInt16(data, it.offset + 4) } ?: 400

        val (familyName, subfamilyName, fullName) = parseNames(data, tables["name"])
        val (hasFvarWght, wghtMin, wghtDef, wghtMax) = parseFvarWght(data, tables["fvar"])
        val cmapMap = parseCmap(data, cmap)

        var vnCovered = 0
        for (ch in VIETNAMESE_NFC_CHARS) {
            if ((cmapMap[ch.code] ?: 0) > 0) vnCovered++
        }
        val missingMarks = VIETNAMESE_NFD_MARKS.filter { (cmapMap[it] ?: 0) == 0 }

        var hasWideDegree = false
        var hasWideEnDash = false
        var degreeRatio = 0f
        var spaceRatio = 0f

        val hmtx = tables["hmtx"]
        if (hmtx != null && numHMetrics > 0) {
            val spaceGid = cmapMap[0x0020] ?: 0
            if (spaceGid > 0) {
                val (aw, _) = readHmtx(data, hmtx, numHMetrics, spaceGid)
                spaceRatio = aw.toFloat() / upm.toFloat()
            }

            val degGid = cmapMap[0x00B0] ?: 0
            if (degGid > 0) {
                val (aw, _) = readHmtx(data, hmtx, numHMetrics, degGid)
                degreeRatio = aw.toFloat() / upm.toFloat()
                if (isTrueType) {
                    val bbox = readGlyfBbox(data, tables["loca"]!!, tables["glyf"]!!, locaFormat, degGid)
                    if (bbox != null) {
                        val inkW = bbox[2] - bbox[0]
                        if (aw > (upm * 0.72f) && inkW < (upm * 0.58f) && (aw - bbox[2]) > (upm * 0.25f)) {
                            hasWideDegree = true
                        }
                    }
                } else if (degreeRatio > 0.80f) {
                    hasWideDegree = true
                }
            }

            val enDashGid = cmapMap[0x2013] ?: 0
            if (enDashGid > 0 && isTrueType) {
                val (aw, _) = readHmtx(data, hmtx, numHMetrics, enDashGid)
                val bbox = readGlyfBbox(data, tables["loca"]!!, tables["glyf"]!!, locaFormat, enDashGid)
                if (bbox != null && aw > (upm * 0.85f) && (aw - bbox[2]) > (upm * 0.18f)) {
                    hasWideEnDash = true
                }
            }
        }

        return FontInspectInfo(
            isValid = true,
            isTrueType = isTrueType,
            familyName = familyName,
            subfamilyName = subfamilyName,
            fullName = fullName,
            unitsPerEm = upm,
            weightClass = weightClass,
            numGlyphs = numGlyphs,
            totalMappedChars = cmapMap.size,
            hasFvarWght = hasFvarWght,
            wghtMin = wghtMin,
            wghtDefault = wghtDef,
            wghtMax = wghtMax,
            vnNfcCovered = vnCovered,
            vnNfcTotal = VIETNAMESE_NFC_CHARS.length,
            missingNfdMarks = missingMarks,
            hasWideDegreeSign = hasWideDegree,
            hasWideEnDash = hasWideEnDash,
            degreeAdvanceRatio = degreeRatio,
            spaceAdvanceRatio = spaceRatio,
            fileSizeBytes = data.size,
        )
    }

    internal fun parseNames(data: ByteArray, nameTable: TableEntry?): Triple<String, String, String> {
        if (nameTable == null || nameTable.length < 6) return Triple("", "", "")
        val off = nameTable.offset
        val count = readUInt16(data, off + 2)
        val strOff = readUInt16(data, off + 4)
        var family = ""
        var subfamily = ""
        var full = ""
        var familyPrio = 0
        var subPrio = 0
        var fullPrio = 0

        for (i in 0 until count) {
            val rec = off + 6 + i * 12
            if (rec + 12 > off + nameTable.length) break
            val pid = readUInt16(data, rec)
            val lid = readUInt16(data, rec + 4)
            val nid = readUInt16(data, rec + 6)
            if (nid != 1 && nid != 2 && nid != 4) continue
            val len = readUInt16(data, rec + 8)
            val noff = readUInt16(data, rec + 10)
            val abs = off + strOff + noff
            if (abs < off || abs + len > off + nameTable.length) continue

            val (decoded, prio) = when {
                pid == 3 && lid == 0x0409 -> String(data, abs, len, Charsets.UTF_16BE) to 4
                pid == 3 -> String(data, abs, len, Charsets.UTF_16BE) to 3
                pid == 0 -> String(data, abs, len, Charsets.UTF_16BE) to 2
                pid == 1 -> String(data, abs, len, Charsets.ISO_8859_1) to 1
                else -> continue
            }
            val clean = decoded.trim().replace("\u0000", "")
            if (clean.isEmpty()) continue
            when (nid) {
                1 -> if (prio > familyPrio) { family = clean; familyPrio = prio }
                2 -> if (prio > subPrio) { subfamily = clean; subPrio = prio }
                4 -> if (prio > fullPrio) { full = clean; fullPrio = prio }
            }
        }
        return Triple(family, subfamily, full)
    }

    internal data class FvarWghtInfo(
        val hasWght: Boolean,
        val min: Int,
        val defaultVal: Int,
        val max: Int,
    )

    internal fun parseFvarWght(data: ByteArray, fvar: TableEntry?): FvarWghtInfo {
        if (fvar == null || fvar.length < 16) return FvarWghtInfo(false, 400, 400, 400)
        val off = fvar.offset
        val axesOff = readUInt16(data, off + 4)
        val axisCount = readUInt16(data, off + 8)
        val axisSize = readUInt16(data, off + 10)
        if (axisSize < 20) return FvarWghtInfo(false, 400, 400, 400)
        for (i in 0 until axisCount) {
            val rec = off + axesOff + i * axisSize
            if (rec + 20 > off + fvar.length) break
            val tag = String(data, rec, 4, Charsets.US_ASCII)
            if (tag == "wght") {
                val minV = (readInt32(data, rec + 4) / 65536.0).roundToInt().coerceIn(1, 1000)
                val defV = (readInt32(data, rec + 8) / 65536.0).roundToInt().coerceIn(minV, 1000)
                val maxV = (readInt32(data, rec + 12) / 65536.0).roundToInt().coerceIn(defV, 1000)
                return FvarWghtInfo(true, minV, defV, maxV)
            }
        }
        return FvarWghtInfo(false, 400, 400, 400)
    }

    /**
     * Parses Unicode `cmap` (preferring Format 12 full Unicode, falling back to Format 4 BMP).
     * Returns codepoint -> glyphId (only non-zero glyphIds).
     */
    internal fun parseCmap(data: ByteArray, cmap: TableEntry): MutableMap<Int, Int> {
        val result = HashMap<Int, Int>(4096)
        if (cmap.length < 4) return result
        val off = cmap.offset
        val nsub = readUInt16(data, off + 2)
        var bestFmt12 = -1
        var bestFmt4 = -1

        for (i in 0 until nsub) {
            val rec = off + 4 + i * 8
            if (rec + 8 > off + cmap.length) break
            val pid = readUInt16(data, rec)
            val eid = readUInt16(data, rec + 2)
            val subOff = readInt32(data, rec + 4)
            if (subOff < 0 || subOff + 4 > cmap.length) continue
            val fmt = readUInt16(data, off + subOff)
            if (fmt == 12 && ((pid == 3 && eid == 10) || (pid == 0 && eid == 4))) {
                bestFmt12 = off + subOff
            } else if (fmt == 4 && ((pid == 3 && eid == 1) || (pid == 0 && eid == 3))) {
                if (bestFmt4 < 0 || pid == 3) bestFmt4 = off + subOff
            }
        }

        if (bestFmt4 >= 0) {
            parseCmapFormat4(data, bestFmt4, off + cmap.length, result)
        }
        if (bestFmt12 >= 0) {
            parseCmapFormat12(data, bestFmt12, off + cmap.length, result)
        }
        return result
    }

    private fun parseCmapFormat4(data: ByteArray, so: Int, limit: Int, out: MutableMap<Int, Int>) {
        if (so + 14 > limit) return
        val segCount = readUInt16(data, so + 6) / 2
        if (segCount <= 0) return
        val endBase = so + 14
        val startBase = endBase + segCount * 2 + 2
        val deltaBase = startBase + segCount * 2
        val rangeBase = deltaBase + segCount * 2
        if (rangeBase + segCount * 2 > limit) return

        for (i in 0 until segCount) {
            val endCode = readUInt16(data, endBase + i * 2)
            val startCode = readUInt16(data, startBase + i * 2)
            if (startCode == 0xFFFF || endCode < startCode) continue
            val idDelta = readInt16(data, deltaBase + i * 2)
            val idRangeOff = readUInt16(data, rangeBase + i * 2)
            for (cp in startCode..endCode) {
                val gid = if (idRangeOff == 0) {
                    (cp + idDelta) and 0xFFFF
                } else {
                    val addr = rangeBase + i * 2 + idRangeOff + (cp - startCode) * 2
                    if (addr + 2 > limit) 0
                    else {
                        val raw = readUInt16(data, addr)
                        if (raw == 0) 0 else (raw + idDelta) and 0xFFFF
                    }
                }
                if (gid > 0) out[cp] = gid
            }
        }
    }

    private fun parseCmapFormat12(data: ByteArray, so: Int, limit: Int, out: MutableMap<Int, Int>) {
        if (so + 16 > limit) return
        val nGroups = readInt32(data, so + 12)
        if (nGroups <= 0 || so + 16L + nGroups * 12L > limit.toLong()) return
        for (i in 0 until nGroups) {
            val g = so + 16 + i * 12
            val start = readInt32(data, g)
            val end = readInt32(data, g + 4)
            val startGid = readInt32(data, g + 8)
            if (start < 0 || end < start || end > 0x10FFFF) continue
            val count = (end - start + 1).coerceAtMost(0x40000)
            for (k in 0 until count) {
                val gid = startGid + k
                if (gid > 0) out[start + k] = gid
            }
        }
    }

    internal fun readHmtx(
        data: ByteArray,
        hmtx: TableEntry,
        numHMetrics: Int,
        gid: Int,
    ): Pair<Int, Int> {
        if (numHMetrics <= 0 || hmtx.length < 4) return 0 to 0
        return if (gid < numHMetrics) {
            val p = hmtx.offset + gid * 4
            if (p + 4 > hmtx.offset + hmtx.length) 0 to 0
            else readUInt16(data, p) to readInt16(data, p + 2)
        } else {
            val lastAw = readUInt16(data, hmtx.offset + (numHMetrics - 1) * 4)
            val lsbPos = hmtx.offset + numHMetrics * 4 + (gid - numHMetrics) * 2
            val lsb = if (lsbPos + 2 <= hmtx.offset + hmtx.length) readInt16(data, lsbPos) else 0
            lastAw to lsb
        }
    }

    /** Returns intArrayOf(xMin, yMin, xMax, yMax) or null if glyph is empty / out of bounds. */
    internal fun readGlyfBbox(
        data: ByteArray,
        loca: TableEntry,
        glyf: TableEntry,
        locaFormat: Int,
        gid: Int,
    ): IntArray? {
        val g0: Int
        val g1: Int
        if (locaFormat == 0) {
            val p = loca.offset + gid * 2
            if (p + 4 > loca.offset + loca.length) return null
            g0 = readUInt16(data, p) * 2
            g1 = readUInt16(data, p + 2) * 2
        } else {
            val p = loca.offset + gid * 4
            if (p + 8 > loca.offset + loca.length) return null
            g0 = readInt32(data, p)
            g1 = readInt32(data, p + 4)
        }
        if (g1 <= g0 || g0 < 0 || g0 + 10 > glyf.length) return null
        val abs = glyf.offset + g0
        return intArrayOf(
            readInt16(data, abs + 2),
            readInt16(data, abs + 4),
            readInt16(data, abs + 6),
            readInt16(data, abs + 8),
        )
    }

    internal fun readUInt16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    internal fun readInt16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() shl 8) or (b[off + 1].toInt() and 0xFF))

    internal fun readInt32(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    internal fun readUInt32(b: ByteArray, off: Int): Long =
        readInt32(b, off).toLong() and 0xFFFFFFFFL
}
