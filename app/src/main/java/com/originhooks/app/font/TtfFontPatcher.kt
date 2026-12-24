package com.originhooks.app.font

import java.io.ByteArrayOutputStream
import java.util.TreeMap
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure-Kotlin SFNT (TrueType / OpenType) binary patcher.
 * Operates strictly on an in-memory copy of the font bytes and produces a spec-compliant
 * SFNT binary with recalculated table checksums, 4-byte alignment, and `head.checkSumAdjustment`.
 *
 * Capabilities:
 * 1. Auto-fix Vietnamese NFD combining diacritics (`U+0300..U+0323`) + OpenType `GSUB ccmp`
 *    ligature composition so Vivo OriginOS ROM strings stored in NFD (`ô+̣`, `ư+́`, `ư+̃`, `ê+̣`, `i+̀`...)
 *    render in the custom font instead of falling back to thin Roboto.
 * 2. Auto-fix CJK full-width spacing on `°` (`U+00B0`), `–` (`U+2013`), `—` (`U+2014`) via `hmtx`.
 * 3. Adjust space width (`60%..160%`), line height (`80%..130%`), font scale via UPM (`80%..120%`),
 *    and Variable Font `fvar` default `wght` axis (`100..900`).
 */
object TtfFontPatcher {

    private data class VnComposeRule(
        val nfc: Int,
        val base: Int,
        val modMark: Int, // 0, 0x0302 (circumflex), 0x0306 (breve), 0x031B (horn)
        val toneMark: Int, // 0, 0x0300, 0x0301, 0x0303, 0x0309, 0x0323
        val intermediate: Int, // precomposed base+modMark (e.g., ô, ơ, ư, ă, â, ê), or 0
    )

    private val VN_COMPOSE_RULES: List<VnComposeRule> = buildVietnameseComposeRules()

    fun patch(rawBytes: ByteArray, options: FontPatchOptions): ByteArray {
        if (!options.hasAnyModification()) return rawBytes
        val parsed = TtfFontAnalyzer.parseTables(rawBytes) ?: return rawBytes
        val info = TtfFontAnalyzer.analyze(rawBytes)
        if (!info.isValid) return rawBytes

        val sfntVersion = TtfFontAnalyzer.readInt32(rawBytes, 0)
        val tables = TreeMap<String, ByteArray>()
        for ((tag, entry) in parsed) {
            if (tag == "DSIG") continue // Drop optional digital signature after modification
            tables[tag] = rawBytes.copyOfRange(entry.offset, entry.offset + entry.length)
        }

        val head = tables["head"] ?: return rawBytes
        val hhea = tables["hhea"] ?: return rawBytes
        val maxp = tables["maxp"] ?: return rawBytes
        val cmapBytes = tables["cmap"] ?: return rawBytes

        var numGlyphs = TtfFontAnalyzer.readUInt16(maxp, 4)
        var numHMetrics = TtfFontAnalyzer.readUInt16(hhea, 34)
        val upm = TtfFontAnalyzer.readUInt16(head, 18).coerceAtLeast(16)
        var locaFormat = TtfFontAnalyzer.readInt16(head, 50)

        val cmapMap = TtfFontAnalyzer.parseCmap(
            rawBytes,
            parsed["cmap"]!!,
        )

        var modified = false

        // 0. Variable Font static weight instancing (fvar + avar + gvar + HVAR + MVAR -> glyf + hmtx)
        if (options.variableWeight > 0 && info.isTrueType && info.hasFvarWght) {
            if (TtfVarInstancer.instantiateWeight(tables, options.variableWeight)) {
                numHMetrics = TtfFontAnalyzer.readUInt16(tables["hhea"]!!, 34)
                locaFormat = TtfFontAnalyzer.readInt16(tables["head"]!!, 50)
                modified = true
            }
        }

        // 1. Vietnamese NFD -> NFC GSUB ccmp + missing combining marks (TrueType glyf fonts)
        if (options.fixVietnameseNfd && info.isTrueType && info.vnNfcCovered >= 20) {
            val missingMarks = info.missingNfdMarks
            if (missingMarks.isNotEmpty()) {
                val added = appendEmptyMarkGlyphs(
                    tables = tables,
                    numGlyphs = numGlyphs,
                    numHMetrics = numHMetrics,
                    locaFormat = locaFormat,
                    missingMarks = missingMarks,
                    cmapMap = cmapMap,
                )
                if (added > 0) {
                    numGlyphs += added
                    numHMetrics = TtfFontAnalyzer.readUInt16(tables["hhea"]!!, 34)
                    tables["cmap"] = buildCmapTable(cmapMap)
                    val gsub = buildVietnameseCcmpGsub(cmapMap)
                    if (gsub != null) {
                        // Only replace GSUB if absent or only contains simple features (e.g., vert/kern-less CJK fonts)
                        val existingGsub = tables["GSUB"]
                        if (existingGsub == null || isSafeToReplaceGsub(existingGsub)) {
                            tables["GSUB"] = gsub
                        }
                    }
                    // Set OS/2 ulUnicodeRange1 Bit 30 (Latin Extended Additional) & Bit 6 (Combining Diacritical Marks)
                    tables["OS/2"]?.let { os2 ->
                        if (os2.size >= 58) {
                            val ur1 = TtfFontAnalyzer.readInt32(os2, 42) or (1 shl 30) or (1 shl 6)
                            writeInt32(os2, 42, ur1)
                        }
                    }
                    modified = true
                }
            }
        }

        // 2. Fix CJK full-width punctuation (° and – / —) advanceWidth in hmtx
        if (options.fixCjkPunctuationWidth && info.isTrueType && tables.containsKey("hmtx")) {
            val hmtx = tables["hmtx"]!!
            val loca = tables["loca"]!!
            val glyf = tables["glyf"]!!
            val hmtxEntry = TtfFontAnalyzer.TableEntry("hmtx", 0, 0, hmtx.size)

            // Degree sign ° (U+00B0): e.g. 32.4° C -> 32.4°C
            val degGid = cmapMap[0x00B0] ?: 0
            if (degGid in 1 until numHMetrics) {
                val (aw, lsb) = TtfFontAnalyzer.readHmtx(hmtx, hmtxEntry, numHMetrics, degGid)
                val bbox = readGlyfBboxDirect(loca, glyf, locaFormat, degGid)
                if (bbox != null) {
                    val xMax = bbox[2]
                    val inkW = xMax - bbox[0]
                    if (aw > (upm * 0.72f) && inkW < (upm * 0.58f) && (aw - xMax) > (upm * 0.25f)) {
                        val rightPad = max(lsb, (upm * 0.045f).roundToInt()).coerceAtLeast((upm * 0.03f).roundToInt())
                        val newAw = (xMax + rightPad).coerceIn((upm * 0.34f).roundToInt(), (upm * 0.52f).roundToInt())
                        writeUInt16(hmtx, degGid * 4, newAw)
                        modified = true
                    }
                }
            }

            // En-dash – (U+2013): trim excessive trailing space if right sidebearing > 20% UPM
            val enGid = cmapMap[0x2013] ?: 0
            if (enGid in 1 until numHMetrics) {
                val (aw, _) = TtfFontAnalyzer.readHmtx(hmtx, hmtxEntry, numHMetrics, enGid)
                val bbox = readGlyfBboxDirect(loca, glyf, locaFormat, enGid)
                if (bbox != null) {
                    val xMax = bbox[2]
                    if (aw > (upm * 0.85f) && (aw - xMax) > (upm * 0.18f)) {
                        val newAw = (xMax + (upm * 0.06f).roundToInt()).coerceIn((upm * 0.50f).roundToInt(), aw)
                        writeUInt16(hmtx, enGid * 4, newAw)
                        modified = true
                    }
                }
            }
        }

        // 3. Space width scaling (60% .. 160%)
        val spacePct = options.spaceWidthPercent.coerceIn(60, 160)
        if (spacePct != 100 && tables.containsKey("hmtx")) {
            val hmtx = tables["hmtx"]!!
            val factor = spacePct / 100f
            for (cp in intArrayOf(0x0020, 0x00A0)) {
                val gid = cmapMap[cp] ?: 0
                if (gid in 1 until numHMetrics && gid * 4 + 2 <= hmtx.size) {
                    val oldAw = TtfFontAnalyzer.readUInt16(hmtx, gid * 4)
                    if (oldAw > 0) {
                        val newAw = (oldAw * factor).roundToInt().coerceIn(80, upm * 2)
                        writeUInt16(hmtx, gid * 4, newAw)
                        modified = true
                    }
                }
            }
        }

        // 4. Line height scaling (80% .. 130%) via hhea & OS/2 vertical metrics
        val linePct = options.lineHeightPercent.coerceIn(80, 130)
        if (linePct != 100) {
            val factor = linePct / 100f
            val hheaTbl = tables["hhea"]!!
            val oldAsc = TtfFontAnalyzer.readInt16(hheaTbl, 4)
            val oldDesc = TtfFontAnalyzer.readInt16(hheaTbl, 6)
            val newAsc = (oldAsc * factor).roundToInt().coerceIn(200, Short.MAX_VALUE.toInt())
            val newDesc = (oldDesc * factor).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), -50)
            writeInt16(hheaTbl, 4, newAsc)
            writeInt16(hheaTbl, 6, newDesc)

            tables["OS/2"]?.let { os2 ->
                if (os2.size >= 78) {
                    val tAsc = TtfFontAnalyzer.readInt16(os2, 68)
                    val tDesc = TtfFontAnalyzer.readInt16(os2, 70)
                    val wAsc = TtfFontAnalyzer.readUInt16(os2, 74)
                    val wDesc = TtfFontAnalyzer.readUInt16(os2, 76)
                    if (tAsc > 0) writeInt16(os2, 68, (tAsc * factor).roundToInt().coerceIn(200, Short.MAX_VALUE.toInt()))
                    if (tDesc < 0) writeInt16(os2, 70, (tDesc * factor).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), -50))
                    if (wAsc > 0) writeUInt16(os2, 74, (wAsc * factor).roundToInt().coerceIn(200, 65535))
                    if (wDesc > 0) writeUInt16(os2, 76, (wDesc * factor).roundToInt().coerceIn(50, 65535))
                }
            }
            modified = true
        }

        // 5. Font glyph scale via inverse head.unitsPerEm (80% .. 120%)
        val scalePct = options.fontScalePercent.coerceIn(80, 120)
        if (scalePct != 100) {
            val newUpm = (upm * 100f / scalePct.toFloat()).roundToInt().coerceIn(64, 16384)
            writeUInt16(tables["head"]!!, 18, newUpm)
            modified = true
        }

        // 6. Fallback fvar default weight metadata update (only if font wasn't statically instanced, e.g. CFF2)
        if (options.variableWeight > 0 && !info.isTrueType && tables.containsKey("fvar")) {
            val fvar = tables["fvar"]!!
            if (fvar.size >= 16) {
                val axesOff = TtfFontAnalyzer.readUInt16(fvar, 4)
                val axisCount = TtfFontAnalyzer.readUInt16(fvar, 8)
                val axisSize = TtfFontAnalyzer.readUInt16(fvar, 10)
                if (axisSize >= 20) {
                    for (i in 0 until axisCount) {
                        val rec = axesOff + i * axisSize
                        if (rec + 20 > fvar.size) break
                        val tag = String(fvar, rec, 4, Charsets.US_ASCII)
                        if (tag == "wght") {
                            val minFixed = TtfFontAnalyzer.readInt32(fvar, rec + 4)
                            val maxFixed = TtfFontAnalyzer.readInt32(fvar, rec + 12)
                            val targetFixed = (options.variableWeight shl 16).coerceIn(minFixed, maxFixed)
                            writeInt32(fvar, rec + 8, targetFixed)
                            modified = true
                            break
                        }
                    }
                }
            }
        }

        if (!modified) return rawBytes
        return assembleSfnt(sfntVersion, tables)
    }

    private fun readGlyfBboxDirect(loca: ByteArray, glyf: ByteArray, locaFormat: Int, gid: Int): IntArray? {
        val g0: Int
        val g1: Int
        if (locaFormat == 0) {
            val p = gid * 2
            if (p + 4 > loca.size) return null
            g0 = TtfFontAnalyzer.readUInt16(loca, p) * 2
            g1 = TtfFontAnalyzer.readUInt16(loca, p + 2) * 2
        } else {
            val p = gid * 4
            if (p + 8 > loca.size) return null
            g0 = TtfFontAnalyzer.readInt32(loca, p)
            g1 = TtfFontAnalyzer.readInt32(loca, p + 4)
        }
        if (g1 <= g0 || g0 < 0 || g0 + 10 > glyf.size) return null
        return intArrayOf(
            TtfFontAnalyzer.readInt16(glyf, g0 + 2),
            TtfFontAnalyzer.readInt16(glyf, g0 + 4),
            TtfFontAnalyzer.readInt16(glyf, g0 + 6),
            TtfFontAnalyzer.readInt16(glyf, g0 + 8),
        )
    }

    /**
     * Appends `missingMarks.size` empty zero-width mark glyphs at the end of `glyf`/`loca`/`hmtx`/`vmtx`/`maxp`/`post`/`GDEF`
     * without shifting any existing glyph IDs.
     */
    private fun appendEmptyMarkGlyphs(
        tables: TreeMap<String, ByteArray>,
        numGlyphs: Int,
        numHMetrics: Int,
        locaFormat: Int,
        missingMarks: List<Int>,
        cmapMap: MutableMap<Int, Int>,
    ): Int {
        val addCount = missingMarks.size
        if (addCount == 0 || numGlyphs + addCount > 65534) return 0
        val loca = tables["loca"] ?: return 0
        val hmtx = tables["hmtx"] ?: return 0
        val hhea = tables["hhea"] ?: return 0
        val maxp = tables["maxp"] ?: return 0

        val newNumGlyphs = numGlyphs + addCount

        // 1. Update loca: append `addCount` copies of the last offset (= zero-length empty glyphs)
        val entryBytes = if (locaFormat == 0) 2 else 4
        if (loca.size < (numGlyphs + 1) * entryBytes) return 0
        val newLoca = ByteArray((newNumGlyphs + 1) * entryBytes)
        System.arraycopy(loca, 0, newLoca, 0, (numGlyphs + 1) * entryBytes)
        val lastEntryOff = numGlyphs * entryBytes
        for (i in 1..addCount) {
            System.arraycopy(loca, lastEntryOff, newLoca, (numGlyphs + i) * entryBytes, entryBytes)
        }
        tables["loca"] = newLoca

        // 2. Update hmtx + hhea.numberOfHMetrics (expand to full longHorMetric array for safety)
        val hmtxEntry = TtfFontAnalyzer.TableEntry("hmtx", 0, 0, hmtx.size)
        val newHmtx = ByteArray(newNumGlyphs * 4)
        for (g in 0 until numGlyphs) {
            val (aw, lsb) = TtfFontAnalyzer.readHmtx(hmtx, hmtxEntry, numHMetrics, g)
            writeUInt16(newHmtx, g * 4, aw)
            writeInt16(newHmtx, g * 4 + 2, lsb)
        }
        // New combining marks have advanceWidth=0, lsb=0 (already zero-initialized)
        tables["hmtx"] = newHmtx
        writeUInt16(hhea, 34, newNumGlyphs)

        // 3. Update vmtx + vhea if present (e.g. CJK fonts like Genshin Font 1.ttf!)
        val vhea = tables["vhea"]
        val vmtx = tables["vmtx"]
        if (vhea != null && vmtx != null && vhea.size >= 36 && vmtx.size >= 4) {
            val oldNumV = TtfFontAnalyzer.readUInt16(vhea, 34)
            if (oldNumV > 0) {
                val vmtxEntry = TtfFontAnalyzer.TableEntry("vmtx", 0, 0, vmtx.size)
                val newVmtx = ByteArray(newNumGlyphs * 4)
                for (g in 0 until numGlyphs) {
                    val (ah, tsb) = TtfFontAnalyzer.readHmtx(vmtx, vmtxEntry, oldNumV, g)
                    writeUInt16(newVmtx, g * 4, ah)
                    writeInt16(newVmtx, g * 4 + 2, tsb)
                }
                tables["vmtx"] = newVmtx
                writeUInt16(vhea, 34, newNumGlyphs)
            }
        }

        // 4. Update post format 2.0 if present (append .notdef name indices)
        tables["post"]?.let { post ->
            if (post.size >= 34 && TtfFontAnalyzer.readInt32(post, 0) == 0x00020000) {
                val oldPostCount = TtfFontAnalyzer.readUInt16(post, 32)
                val idxEnd = 34 + oldPostCount * 2
                if (oldPostCount == numGlyphs && idxEnd <= post.size) {
                    val stringsLen = post.size - idxEnd
                    val newPost = ByteArray(34 + newNumGlyphs * 2 + stringsLen)
                    System.arraycopy(post, 0, newPost, 0, 34)
                    writeUInt16(newPost, 32, newNumGlyphs)
                    System.arraycopy(post, 34, newPost, 34, oldPostCount * 2)
                    // Newly added entries are 0 (.notdef)
                    if (stringsLen > 0) {
                        System.arraycopy(post, idxEnd, newPost, 34 + newNumGlyphs * 2, stringsLen)
                    }
                    tables["post"] = newPost
                }
            }
        }

        // 5. Update maxp.numGlyphs
        writeUInt16(maxp, 4, newNumGlyphs)

        // 6. Map each missing combining mark codepoint -> newly appended GID
        val firstNewGid = numGlyphs
        for ((idx, cp) in missingMarks.withIndex()) {
            cmapMap[cp] = firstNewGid + idx
        }

        // 7. Update GDEF GlyphClassDef if present (mark new GIDs as Class 3 = Mark)
        tables["GDEF"]?.let { gdef ->
            updateGdefMarkRange(gdef, firstNewGid, firstNewGid + addCount - 1)?.let { patched ->
                tables["GDEF"] = patched
            }
        }

        return addCount
    }

    /**
     * If `GDEF` is a simple v1.0 table with only `GlyphClassDef` (Format 2), appends the new
     * combining mark GID range as Class 3 (Mark). Otherwise leaves `GDEF` untouched (HarfBuzz
     * still runs `ccmp` with lookupFlag=0 regardless).
     */
    private fun updateGdefMarkRange(gdef: ByteArray, startGid: Int, endGid: Int): ByteArray? {
        if (gdef.size < 12) return null
        val maj = TtfFontAnalyzer.readUInt16(gdef, 0)
        val min = TtfFontAnalyzer.readUInt16(gdef, 2)
        val ccOff = TtfFontAnalyzer.readUInt16(gdef, 4)
        val alOff = TtfFontAnalyzer.readUInt16(gdef, 6)
        val lcOff = TtfFontAnalyzer.readUInt16(gdef, 8)
        val mcOff = TtfFontAnalyzer.readUInt16(gdef, 10)
        if (maj != 1 || min != 0 || ccOff == 0 || alOff != 0 || lcOff != 0 || mcOff != 0) return null
        if (ccOff + 4 > gdef.size) return null
        val ccFmt = TtfFontAnalyzer.readUInt16(gdef, ccOff)
        if (ccFmt != 2) return null
        val rangeCount = TtfFontAnalyzer.readUInt16(gdef, ccOff + 2)
        if (ccOff + 4 + rangeCount * 6 > gdef.size) return null

        val out = ByteArrayOutputStream()
        writeUInt16(out, 1) // major
        writeUInt16(out, 0) // minor
        writeUInt16(out, 12) // glyphClassDef offset
        writeUInt16(out, 0)
        writeUInt16(out, 0)
        writeUInt16(out, 0)
        writeUInt16(out, 2) // Format 2
        writeUInt16(out, rangeCount + 1)
        for (i in 0 until rangeCount) {
            val rec = ccOff + 4 + i * 6
            out.write(gdef, rec, 6)
        }
        writeUInt16(out, startGid)
        writeUInt16(out, endGid)
        writeUInt16(out, 3) // Class 3 = Mark
        return out.toByteArray()
    }

    /**
     * Returns true when existing GSUB only has non-critical features (e.g., vertical writing `vert`/`vrt2`)
     * so replacing it with a clean `ccmp` table won't break Arabic/Indic/complex script shaping.
     */
    private fun isSafeToReplaceGsub(gsub: ByteArray): Boolean {
        if (gsub.size < 10) return true
        val flOff = TtfFontAnalyzer.readUInt16(gsub, 6)
        if (flOff + 2 > gsub.size) return true
        val fc = TtfFontAnalyzer.readUInt16(gsub, flOff)
        if (fc == 0) return true
        for (i in 0 until fc) {
            val rec = flOff + 2 + i * 6
            if (rec + 4 > gsub.size) break
            val tag = String(gsub, rec, 4, Charsets.US_ASCII)
            if (tag != "vert" && tag != "vrt2" && tag != "ccmp" && tag != "locl" && tag != "aalt") {
                return false
            }
        }
        return true
    }

    /**
     * Rebuilds a spec-compliant `cmap` table:
     * - Always includes Format 4 (`pid=0,eid=3` & `pid=3,eid=1`) for BMP when it fits in 65535 bytes.
     * - Includes Format 12 (`pid=0,eid=4` & `pid=3,eid=10`) when non-BMP mappings exist or Format 4 overflows.
     */
    private fun buildCmapTable(cmapMap: Map<Int, Int>): ByteArray {
        val sortedAll = cmapMap.entries
            .filter { it.key in 0..0x10FFFF && it.value > 0 && it.value <= 0xFFFF }
            .sortedBy { it.key }

        val bmp = sortedAll.filter { it.key <= 0xFFFF }
        val hasNonBmp = sortedAll.any { it.key > 0xFFFF }

        val fmt4Bytes = buildCmapFormat4(bmp)
        val useFmt12 = hasNonBmp || fmt4Bytes == null
        val fmt12Bytes = if (useFmt12) buildCmapFormat12(sortedAll) else null

        val records = ArrayList<Triple<Int, Int, ByteArray>>()
        if (fmt4Bytes != null) {
            records.add(Triple(0, 3, fmt4Bytes))
        }
        if (fmt12Bytes != null) {
            records.add(Triple(0, 4, fmt12Bytes))
        }
        if (fmt4Bytes != null) {
            records.add(Triple(3, 1, fmt4Bytes))
        }
        if (fmt12Bytes != null) {
            records.add(Triple(3, 10, fmt12Bytes))
        }

        val headerSize = 4 + records.size * 8
        val fmt4Off = headerSize
        val fmt12Off = if (fmt4Bytes != null) headerSize + fmt4Bytes.size else headerSize

        val out = ByteArrayOutputStream()
        writeUInt16(out, 0) // version
        writeUInt16(out, records.size)
        for ((pid, eid, buf) in records) {
            writeUInt16(out, pid)
            writeUInt16(out, eid)
            val off = if (buf === fmt4Bytes) fmt4Off else fmt12Off
            writeInt32(out, off)
        }
        if (fmt4Bytes != null) out.write(fmt4Bytes)
        if (fmt12Bytes != null) out.write(fmt12Bytes)
        return out.toByteArray()
    }

    private fun buildCmapFormat4(bmp: List<Map.Entry<Int, Int>>): ByteArray? {
        data class Seg(val start: Int, val end: Int, val delta: Int)
        val segs = ArrayList<Seg>()
        var i = 0
        while (i < bmp.size) {
            val sCp = bmp[i].key
            val sGid = bmp[i].value
            val delta = (sGid - sCp) and 0xFFFF
            var eCp = sCp
            var j = i + 1
            while (j < bmp.size && bmp[j].key == eCp + 1 && ((bmp[j].value - bmp[j].key) and 0xFFFF) == delta) {
                eCp = bmp[j].key
                j++
            }
            segs.add(Seg(sCp, eCp, delta))
            i = j
        }
        segs.add(Seg(0xFFFF, 0xFFFF, 1)) // mandatory sentinel

        val segCount = segs.size
        val totalLen = 16 + segCount * 8
        if (totalLen > 65535) return null

        val maxPow2 = Integer.highestOneBit(segCount)
        val searchRange = maxPow2 * 2
        val entrySelector = Integer.numberOfTrailingZeros(maxPow2)
        val rangeShift = segCount * 2 - searchRange

        val out = ByteArrayOutputStream(totalLen)
        writeUInt16(out, 4) // format
        writeUInt16(out, totalLen)
        writeUInt16(out, 0) // language
        writeUInt16(out, segCount * 2)
        writeUInt16(out, searchRange)
        writeUInt16(out, entrySelector)
        writeUInt16(out, rangeShift)
        for (s in segs) writeUInt16(out, s.end)
        writeUInt16(out, 0) // reservedPad
        for (s in segs) writeUInt16(out, s.start)
        for (s in segs) writeUInt16(out, s.delta)
        for (s in segs) writeUInt16(out, 0) // idRangeOffset
        return out.toByteArray()
    }

    private fun buildCmapFormat12(sorted: List<Map.Entry<Int, Int>>): ByteArray {
        data class Grp(val start: Int, val end: Int, val startGid: Int)
        val groups = ArrayList<Grp>()
        var i = 0
        while (i < sorted.size) {
            val sCp = sorted[i].key
            val sGid = sorted[i].value
            var eCp = sCp
            var j = i + 1
            while (j < sorted.size && sorted[j].key == eCp + 1 && sorted[j].value == sGid + (sorted[j].key - sCp)) {
                eCp = sorted[j].key
                j++
            }
            groups.add(Grp(sCp, eCp, sGid))
            i = j
        }
        val totalLen = 16 + groups.size * 12
        val out = ByteArrayOutputStream(totalLen)
        writeUInt16(out, 12)
        writeUInt16(out, 0)
        writeInt32(out, totalLen)
        writeInt32(out, 0)
        writeInt32(out, groups.size)
        for (g in groups) {
            writeInt32(out, g.start)
            writeInt32(out, g.end)
            writeInt32(out, g.startGid)
        }
        return out.toByteArray()
    }

    /**
     * Builds an OpenType GSUB v1.0 table with `ccmp` LigatureSubst (LookupType 4) mapping
     * all Vietnamese NFD (both 3-codepoint full NFD in either mark order AND 2-codepoint partial NFD
     * such as `ô + U+0323 -> ộ`, `ư + U+0301 -> ứ`, `ư + U+0303 -> ữ`, `ê + U+0323 -> ệ`, `i + U+0300 -> ì`)
     * directly onto the font's precomposed NFC glyphs.
     */
    private fun buildVietnameseCcmpGsub(cmapMap: Map<Int, Int>): ByteArray? {
        // firstGlyph -> list of (remainingComponentGids, targetNfcGid)
        val byFirst = TreeMap<Int, MutableList<Pair<IntArray, Int>>>()

        fun addLig(seqCodepoints: IntArray, targetNfcCp: Int) {
            val targetGid = cmapMap[targetNfcCp] ?: return
            if (targetGid <= 0) return
            val gids = IntArray(seqCodepoints.size)
            for (k in seqCodepoints.indices) {
                val g = cmapMap[seqCodepoints[k]] ?: return
                if (g <= 0) return
                gids[k] = g
            }
            val list = byFirst.getOrPut(gids[0]) { ArrayList() }
            val rest = gids.copyOfRange(1, gids.size)
            if (list.none { it.first.contentEquals(rest) }) {
                list.add(rest to targetGid)
            }
        }

        for (r in VN_COMPOSE_RULES) {
            if (r.modMark != 0 && r.toneMark != 0) {
                // 3-codepoint full NFD (both canonical ccc order & visual order)
                addLig(intArrayOf(r.base, r.modMark, r.toneMark), r.nfc)
                addLig(intArrayOf(r.base, r.toneMark, r.modMark), r.nfc)
                // 2-codepoint partial NFD (exact format found 7000+ times in Vivo OriginOS ROMs!)
                if (r.intermediate != 0) {
                    addLig(intArrayOf(r.intermediate, r.toneMark), r.nfc)
                }
            } else if (r.modMark != 0) {
                addLig(intArrayOf(r.base, r.modMark), r.nfc)
            } else if (r.toneMark != 0) {
                addLig(intArrayOf(r.base, r.toneMark), r.nfc)
            }
        }

        if (byFirst.isEmpty()) return null

        // Sort each LigatureSet longest sequences FIRST (OpenType spec requirement!)
        for (list in byFirst.values) {
            list.sortWith(compareByDescending<Pair<IntArray, Int>> { it.first.size }.thenBy { it.first[0] })
        }

        val firstGlyphs = byFirst.keys.toList() // already strictly ascending via TreeMap

        // Build Coverage Format 1
        val coverage = ByteArrayOutputStream()
        writeUInt16(coverage, 1) // coverageFormat = 1
        writeUInt16(coverage, firstGlyphs.size)
        for (g in firstGlyphs) writeUInt16(coverage, g)
        val coverageBytes = coverage.toByteArray()

        // Build each LigatureSet
        val ligSetBytesList = firstGlyphs.map { fg ->
            val ligs = byFirst[fg]!!
            val ligEncoded = ligs.map { (rest, targetGid) ->
                val b = ByteArrayOutputStream(4 + rest.size * 2)
                writeUInt16(b, targetGid)
                writeUInt16(b, rest.size + 1) // componentCount includes first glyph
                for (c in rest) writeUInt16(b, c)
                b.toByteArray()
            }
            val ls = ByteArrayOutputStream()
            writeUInt16(ls, ligEncoded.size)
            var off = 2 + ligEncoded.size * 2
            for (le in ligEncoded) {
                writeUInt16(ls, off)
                off += le.size
            }
            for (le in ligEncoded) ls.write(le)
            ls.toByteArray()
        }

        // Build LigatureSubstFormat1 subtable
        val subtableHeaderSize = 6 + ligSetBytesList.size * 2
        val covOffset = subtableHeaderSize
        var ligSetOff = covOffset + coverageBytes.size
        val subtable = ByteArrayOutputStream()
        writeUInt16(subtable, 1) // substFormat = 1
        writeUInt16(subtable, covOffset)
        writeUInt16(subtable, ligSetBytesList.size)
        for (lsb in ligSetBytesList) {
            writeUInt16(subtable, ligSetOff)
            ligSetOff += lsb.size
        }
        subtable.write(coverageBytes)
        for (lsb in ligSetBytesList) subtable.write(lsb)
        val subtableBytes = subtable.toByteArray()

        // Build Lookup table (LookupType = 4 LigatureSubst, flag = 0, subTableCount = 1)
        val lookup = ByteArrayOutputStream()
        writeUInt16(lookup, 4) // lookupType = 4
        writeUInt16(lookup, 0) // lookupFlag = 0
        writeUInt16(lookup, 1) // subTableCount = 1
        writeUInt16(lookup, 8) // offset to subtable[0]
        lookup.write(subtableBytes)
        val lookupBytes = lookup.toByteArray()

        // Build LookupList (1 lookup)
        val lookupList = ByteArrayOutputStream()
        writeUInt16(lookupList, 1)
        writeUInt16(lookupList, 4)
        lookupList.write(lookupBytes)
        val lookupListBytes = lookupList.toByteArray()

        // Build FeatureList (1 feature: 'ccmp' -> lookup index 0)
        val featureList = ByteArrayOutputStream()
        writeUInt16(featureList, 1) // featureCount
        featureList.write("ccmp".toByteArray(Charsets.US_ASCII))
        writeUInt16(featureList, 8) // offset to Feature table
        // Feature table:
        writeUInt16(featureList, 0) // featureParamsOffset
        writeUInt16(featureList, 1) // lookupIndexCount
        writeUInt16(featureList, 0) // lookupListIndices[0] = 0
        val featureListBytes = featureList.toByteArray()

        // Build ScriptList: DFLT, hani, latn (sorted ascending!) all sharing 1 Script -> defaultLangSys -> feature 0
        val scriptTags = listOf("DFLT", "hani", "latn")
        val scriptTableOff = 2 + scriptTags.size * 6
        val scriptList = ByteArrayOutputStream()
        writeUInt16(scriptList, scriptTags.size)
        for (tag in scriptTags) {
            scriptList.write(tag.toByteArray(Charsets.US_ASCII))
            writeUInt16(scriptList, scriptTableOff)
        }
        // Shared Script table (offset = scriptTableOff):
        writeUInt16(scriptList, 4) // defaultLangSysOffset = 4
        writeUInt16(scriptList, 0) // langSysCount = 0
        // Shared LangSys table:
        writeUInt16(scriptList, 0) // lookupOrderOffset
        writeUInt16(scriptList, 0xFFFF) // requiredFeatureIndex = none
        writeUInt16(scriptList, 1) // featureIndexCount = 1
        writeUInt16(scriptList, 0) // featureIndices[0] = 0 ('ccmp')
        val scriptListBytes = scriptList.toByteArray()

        // Assemble GSUB v1.0 header
        val slOff = 10
        val flOff = slOff + scriptListBytes.size
        val llOff = flOff + featureListBytes.size
        val gsub = ByteArrayOutputStream(llOff + lookupListBytes.size)
        writeUInt16(gsub, 1) // majorVersion
        writeUInt16(gsub, 0) // minorVersion
        writeUInt16(gsub, slOff)
        writeUInt16(gsub, flOff)
        writeUInt16(gsub, llOff)
        gsub.write(scriptListBytes)
        gsub.write(featureListBytes)
        gsub.write(lookupListBytes)
        return gsub.toByteArray()
    }

    private fun buildVietnameseComposeRules(): List<VnComposeRule> {
        val rules = ArrayList<VnComposeRule>(140)
        val tones = intArrayOf(0x0300, 0x0301, 0x0309, 0x0303, 0x0323) // grave, acute, hook, tilde, dotBelow

        fun addToneSet(base: Int, modMark: Int, intermediate: Int, nfcFive: String) {
            if (modMark != 0 && intermediate != 0) {
                rules.add(VnComposeRule(intermediate, base, modMark, 0, 0))
            }
            for (i in 0 until 5) {
                rules.add(VnComposeRule(nfcFive[i].code, base, modMark, tones[i], intermediate))
            }
        }

        // Lowercase
        addToneSet('a'.code, 0, 0, "àáảãạ")
        addToneSet('a'.code, 0x0306, 'ă'.code, "ằắẳẵặ")
        addToneSet('a'.code, 0x0302, 'â'.code, "ầấẩẫậ")
        addToneSet('e'.code, 0, 0, "èéẻẽẹ")
        addToneSet('e'.code, 0x0302, 'ê'.code, "ềếểễệ")
        addToneSet('i'.code, 0, 0, "ìíỉĩị")
        addToneSet('o'.code, 0, 0, "òóỏõọ")
        addToneSet('o'.code, 0x0302, 'ô'.code, "ồốổỗộ")
        addToneSet('o'.code, 0x031B, 'ơ'.code, "ờớởỡợ")
        addToneSet('u'.code, 0, 0, "ùúủũụ")
        addToneSet('u'.code, 0x031B, 'ư'.code, "ừứửữự")
        addToneSet('y'.code, 0, 0, "ỳýỷỹỵ")

        // Uppercase
        addToneSet('A'.code, 0, 0, "ÀÁẢÃẠ")
        addToneSet('A'.code, 0x0306, 'Ă'.code, "ẰẮẲẴẶ")
        addToneSet('A'.code, 0x0302, 'Â'.code, "ẦẤẨẪẬ")
        addToneSet('E'.code, 0, 0, "ÈÉẺẼẸ")
        addToneSet('E'.code, 0x0302, 'Ê'.code, "ỀẾỂỄỆ")
        addToneSet('I'.code, 0, 0, "ÌÍỈĨỊ")
        addToneSet('O'.code, 0, 0, "ÒÓỎÕỌ")
        addToneSet('O'.code, 0x0302, 'Ô'.code, "ỒỐỔỖỘ")
        addToneSet('O'.code, 0x031B, 'Ơ'.code, "ỜỚỞỠỢ")
        addToneSet('U'.code, 0, 0, "ÙÚỦŨỤ")
        addToneSet('U'.code, 0x031B, 'Ư'.code, "ỪỨỬỮỰ")
        addToneSet('Y'.code, 0, 0, "ỲÝỶỸỴ")

        return rules
    }

    private fun assembleSfnt(sfntVersion: Int, tables: TreeMap<String, ByteArray>): ByteArray {
        val numTables = tables.size
        val maxPow2 = Integer.highestOneBit(numTables)
        val searchRange = maxPow2 * 16
        val entrySelector = Integer.numberOfTrailingZeros(maxPow2)
        val rangeShift = numTables * 16 - searchRange

        // Zero head.checkSumAdjustment before computing checksums
        tables["head"]?.let { head ->
            if (head.size >= 12) writeInt32(head, 8, 0)
        }

        val headerSize = 12 + numTables * 16
        var totalSize = headerSize
        val offsets = LinkedHashMap<String, Int>(numTables)
        for ((tag, bytes) in tables) {
            offsets[tag] = totalSize
            totalSize += (bytes.size + 3) and 3.inv()
        }

        val out = ByteArray(totalSize)
        writeInt32(out, 0, sfntVersion)
        writeUInt16(out, 4, numTables)
        writeUInt16(out, 6, searchRange)
        writeUInt16(out, 8, entrySelector)
        writeUInt16(out, 10, rangeShift)

        var recPos = 12
        for ((tag, bytes) in tables) {
            val tagBytes = tag.toByteArray(Charsets.US_ASCII)
            System.arraycopy(tagBytes, 0, out, recPos, 4)
            val off = offsets[tag]!!
            val csum = calcChecksum(bytes)
            writeInt32(out, recPos + 4, csum.toInt())
            writeInt32(out, recPos + 8, off)
            writeInt32(out, recPos + 12, bytes.size)
            System.arraycopy(bytes, 0, out, off, bytes.size)
            recPos += 16
        }

        // Write head.checkSumAdjustment = 0xB1B0AFBA - wholeFileChecksum
        val headOff = offsets["head"]
        if (headOff != null && tables["head"]!!.size >= 12) {
            val wholeSum = calcChecksum(out)
            val adj = (0xB1B0AFBAL - wholeSum) and 0xFFFFFFFFL
            writeInt32(out, headOff + 8, adj.toInt())
        }
        return out
    }

    private fun calcChecksum(buf: ByteArray): Long {
        var sum = 0L
        var i = 0
        val full = buf.size and 3.inv()
        while (i < full) {
            val w = ((buf[i].toLong() and 0xFF) shl 24) or
                ((buf[i + 1].toLong() and 0xFF) shl 16) or
                ((buf[i + 2].toLong() and 0xFF) shl 8) or
                (buf[i + 3].toLong() and 0xFF)
            sum = (sum + w) and 0xFFFFFFFFL
            i += 4
        }
        if (i < buf.size) {
            var w = 0L
            for (k in 0 until (buf.size - i)) {
                w = w or ((buf[i + k].toLong() and 0xFF) shl (24 - k * 8))
            }
            sum = (sum + w) and 0xFFFFFFFFL
        }
        return sum
    }

    private fun writeUInt16(b: ByteArray, off: Int, v: Int) {
        b[off] = ((v ushr 8) and 0xFF).toByte()
        b[off + 1] = (v and 0xFF).toByte()
    }

    private fun writeInt16(b: ByteArray, off: Int, v: Int) = writeUInt16(b, off, v)

    private fun writeInt32(b: ByteArray, off: Int, v: Int) {
        b[off] = ((v ushr 24) and 0xFF).toByte()
        b[off + 1] = ((v ushr 16) and 0xFF).toByte()
        b[off + 2] = ((v ushr 8) and 0xFF).toByte()
        b[off + 3] = (v and 0xFF).toByte()
    }

    private fun writeUInt16(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeInt32(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }
}
