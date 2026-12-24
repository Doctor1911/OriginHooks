package com.originhooks.app.font

import java.io.ByteArrayOutputStream
import java.util.TreeMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin TrueType Variable Font (`fvar` + `avar` + `gvar` + `HVAR` + `MVAR`) static instancer
 * along the `wght` axis.
 *
 * Why this is required on Android / OriginOS:
 * `android.graphics.Typeface.createFonts()` loads third-party custom fonts via
 * `Font.Builder(file).setWeight(400).build()` with NO variation axes, so Skia/FreeType always
 * renders at normalized coordinate `u = 0.0` (where `gvar` delta multiplier is 0). Simply editing
 * `fvar.defaultValue` leaves `glyf` outlines unchanged. Baking the `gvar` + `HVAR` + `MVAR` deltas
 * directly into `glyf`, `loca`, and `hmtx` produces a clean static TrueType font at the requested
 * weight that renders identically in live Preview, across every Android app, and after reboot.
 */
internal object TtfVarInstancer {

    private const val EMBEDDED_PEAK_TUPLE = 0x8000
    private const val INTERMEDIATE_REGION = 0x4000
    private const val PRIVATE_POINT_NUMBERS = 0x2000
    private const val TUPLE_INDEX_MASK = 0x0FFF
    private const val SHARED_POINT_NUMBERS = 0x8000
    private const val TUPLE_COUNT_MASK = 0x0FFF

    private const val DELTAS_ARE_ZERO = 0x80
    private const val DELTAS_ARE_WORDS = 0x40
    private const val DELTA_RUN_COUNT_MASK = 0x3F

    // TrueType simple glyph flags
    private const val ON_CURVE_POINT = 0x01
    private const val X_SHORT_VECTOR = 0x02
    private const val Y_SHORT_VECTOR = 0x04
    private const val REPEAT_FLAG = 0x08
    private const val X_IS_SAME_OR_POS = 0x10
    private const val Y_IS_SAME_OR_POS = 0x20
    private const val OVERLAP_SIMPLE = 0x40

    // TrueType composite glyph flags
    private const val ARG_1_AND_2_ARE_WORDS = 0x0001
    private const val ARGS_ARE_XY_VALUES = 0x0002
    private const val WE_HAVE_A_SCALE = 0x0008
    private const val MORE_COMPONENTS = 0x0020
    private const val WE_HAVE_AN_X_AND_Y_SCALE = 0x0040
    private const val WE_HAVE_A_TWO_BY_TWO = 0x0080
    private const val WE_HAVE_INSTRUCTIONS = 0x0100

    /**
     * Instantiates a TrueType Variable Font in `tables` at the requested `wght` value (`1..1000`).
     * Mutates `tables` in place (replacing `glyf`, `loca`, `hmtx`, updating `head`/`hhea`/`OS/2`,
     * and removing variable-only tables so the result is a spec-compliant static TrueType font).
     *
     * Returns `true` if the font was instanced, or `false` if no instancing was needed/possible.
     */
    fun instantiateWeight(
        tables: TreeMap<String, ByteArray>,
        targetWeight: Int,
    ): Boolean {
        val fvar = tables["fvar"] ?: return false
        val gvar = tables["gvar"] ?: return false
        val glyf = tables["glyf"] ?: return false
        val loca = tables["loca"] ?: return false
        val head = tables["head"] ?: return false
        val hhea = tables["hhea"] ?: return false
        val hmtx = tables["hmtx"] ?: return false
        val maxp = tables["maxp"] ?: return false

        if (fvar.size < 16 || gvar.size < 20 || head.size < 54 || hhea.size < 36 || maxp.size < 6) {
            return false
        }

        // 1. Parse fvar axes & compute normalized coordinate for wght
        val axesOff = readU16(fvar, 4)
        val axisCount = readU16(fvar, 8)
        val axisSize = readU16(fvar, 10)
        if (axisCount <= 0 || axisSize < 20 || axesOff + axisCount * axisSize > fvar.size) return false

        var wghtIdx = -1
        var wghtMin = 400f
        var wghtDef = 400f
        var wghtMax = 400f
        for (i in 0 until axisCount) {
            val rec = axesOff + i * axisSize
            val tag = String(fvar, rec, 4, Charsets.US_ASCII)
            if (tag == "wght") {
                wghtIdx = i
                wghtMin = readI32(fvar, rec + 4) / 65536.0f
                wghtDef = readI32(fvar, rec + 8) / 65536.0f
                wghtMax = readI32(fvar, rec + 12) / 65536.0f
                break
            }
        }
        if (wghtIdx < 0) return false

        val clampedTarget = targetWeight.toFloat().coerceIn(wghtMin, wghtMax)
        if (kotlin.math.abs(clampedTarget - wghtDef) < 0.5f) {
            // Already at default weight — no instancing needed
            return false
        }

        var normWght = when {
            clampedTarget < wghtDef && wghtDef > wghtMin -> (clampedTarget - wghtDef) / (wghtDef - wghtMin)
            clampedTarget > wghtDef && wghtMax > wghtDef -> (clampedTarget - wghtDef) / (wghtMax - wghtDef)
            else -> 0f
        }.coerceIn(-1f, 1f)

        // Apply optional avar segment map for the wght axis
        tables["avar"]?.let { avar ->
            normWght = applyAvarAxis(avar, wghtIdx, normWght)
        }
        if (normWght == 0f) return false

        val coords = FloatArray(axisCount)
        coords[wghtIdx] = normWght

        // 2. Validate gvar header & parse shared tuples
        val gvarAxisCount = readU16(gvar, 4)
        if (gvarAxisCount != axisCount) return false
        val sharedTupleCount = readU16(gvar, 6)
        val sharedTuplesOff = readI32(gvar, 8)
        val gvarGlyphCount = readU16(gvar, 12)
        val gvarFlags = readU16(gvar, 14)
        val gvDataArrayOff = readI32(gvar, 16)
        val numGlyphs = readU16(maxp, 4)
        if (numGlyphs <= 0 || gvarGlyphCount != numGlyphs) return false

        val sharedTuples = Array(sharedTupleCount) { t ->
            val base = sharedTuplesOff + t * axisCount * 2
            FloatArray(axisCount) { a ->
                val p = base + a * 2
                if (p + 2 <= gvar.size) readF2Dot14(gvar, p) else 0f
            }
        }

        // 3. Parse original hmtx (expanded to numGlyphs)
        val numHMetrics = readU16(hhea, 34).coerceAtLeast(1)
        val hmtxEntry = TtfFontAnalyzer.TableEntry("hmtx", 0, 0, hmtx.size)
        val oldAw = IntArray(numGlyphs)
        val oldLsb = IntArray(numGlyphs)
        for (g in 0 until numGlyphs) {
            val (aw, lsb) = TtfFontAnalyzer.readHmtx(hmtx, hmtxEntry, numHMetrics, g)
            oldAw[g] = aw
            oldLsb[g] = lsb
        }

        // 4. Parse HVAR if present
        val hvar = tables["HVAR"]?.let { parseHvar(it, coords) }

        // 5. Parse loca offsets
        val locaFormat = readI16(head, 50)
        val locaOffsets = IntArray(numGlyphs + 1)
        if (locaFormat == 0) {
            if (loca.size < (numGlyphs + 1) * 2) return false
            for (g in 0..numGlyphs) locaOffsets[g] = readU16(loca, g * 2) * 2
        } else {
            if (loca.size < (numGlyphs + 1) * 4) return false
            for (g in 0..numGlyphs) locaOffsets[g] = readI32(loca, g * 4)
        }

        // 6. Process every glyph: decode glyf, evaluate gvar deltas + IUP, re-encode
        val newAw = oldAw.copyOf()
        val newLsb = oldLsb.copyOf()
        val glyphBytes = arrayOfNulls<ByteArray>(numGlyphs)
        val glyphBboxes = arrayOfNulls<IntArray>(numGlyphs) // [xMin, yMin, xMax, yMax]
        val compositeGlyphs = ArrayList<ParsedComposite>()

        val gvarLongOffsets = (gvarFlags and 1) != 0
        val gvarOffTablePos = 20

        for (gid in 0 until numGlyphs) {
            val g0 = locaOffsets[gid]
            val g1 = locaOffsets[gid + 1]
            val isEmpty = g1 <= g0 || g0 < 0 || g0 + 10 > glyf.size || g1 > glyf.size

            val gv0: Int
            val gv1: Int
            if (gvarLongOffsets) {
                val p = gvarOffTablePos + gid * 4
                if (p + 8 <= gvar.size) {
                    gv0 = gvDataArrayOff + readI32(gvar, p)
                    gv1 = gvDataArrayOff + readI32(gvar, p + 4)
                } else {
                    gv0 = 0; gv1 = 0
                }
            } else {
                val p = gvarOffTablePos + gid * 2
                if (p + 4 <= gvar.size) {
                    gv0 = gvDataArrayOff + readU16(gvar, p) * 2
                    gv1 = gvDataArrayOff + readU16(gvar, p + 2) * 2
                } else {
                    gv0 = 0; gv1 = 0
                }
            }
            val hasGvar = gv1 > gv0 && gv0 >= 0 && gv1 <= gvar.size

            if (isEmpty) {
                glyphBytes[gid] = ByteArray(0)
                if (hvar != null) {
                    newAw[gid] = (oldAw[gid] + hvar.advanceDelta(gid)).coerceAtLeast(0)
                    newLsb[gid] = oldLsb[gid] + hvar.lsbDelta(gid)
                } else if (hasGvar) {
                    val phantomDx = FloatArray(4)
                    val phantomDy = FloatArray(4)
                    evalGvarNoIup(gvar, gv0, gv1, axisCount, sharedTuples, coords, 4, phantomDx, phantomDy)
                    newAw[gid] = (oldAw[gid] + (phantomDx[1] - phantomDx[0]).roundToInt()).coerceAtLeast(0)
                }
                continue
            }

            val numContours = readI16(glyf, g0)
            val origXMin = readI16(glyf, g0 + 2)
            val origYMin = readI16(glyf, g0 + 4)
            val origXMax = readI16(glyf, g0 + 6)
            val origYMax = readI16(glyf, g0 + 8)

            if (numContours >= 0) {
                val simple = parseSimpleGlyph(glyf, g0, g1, numContours)
                if (simple == null) {
                    glyphBytes[gid] = glyf.copyOfRange(g0, g1)
                    glyphBboxes[gid] = intArrayOf(origXMin, origYMin, origXMax, origYMax)
                    if (hvar != null) {
                        newAw[gid] = (oldAw[gid] + hvar.advanceDelta(gid)).coerceAtLeast(0)
                        newLsb[gid] = oldLsb[gid] + hvar.lsbDelta(gid)
                    }
                    continue
                }

                val nPts = simple.x.size
                val totalPts = nPts + 4
                val origPhantom0X = origXMin - oldLsb[gid]
                val accumDx = FloatArray(totalPts)
                val accumDy = FloatArray(totalPts)

                if (hasGvar && nPts > 0) {
                    evalGvarSimple(
                        gvar = gvar,
                        gvStart = gv0,
                        gvEnd = gv1,
                        axisCount = axisCount,
                        sharedTuples = sharedTuples,
                        coords = coords,
                        origX = simple.x,
                        origY = simple.y,
                        endPts = simple.endPts,
                        accumDx = accumDx,
                        accumDy = accumDy,
                    )
                }

                val newX = IntArray(nPts)
                val newY = IntArray(nPts)
                var xMin = Int.MAX_VALUE
                var yMin = Int.MAX_VALUE
                var xMax = Int.MIN_VALUE
                var yMax = Int.MIN_VALUE
                for (i in 0 until nPts) {
                    val nx = simple.x[i] + accumDx[i].roundToInt()
                    val ny = simple.y[i] + accumDy[i].roundToInt()
                    newX[i] = nx
                    newY[i] = ny
                    if (nx < xMin) xMin = nx
                    if (ny < yMin) yMin = ny
                    if (nx > xMax) xMax = nx
                    if (ny > yMax) yMax = ny
                }
                if (nPts == 0) {
                    xMin = 0; yMin = 0; xMax = 0; yMax = 0
                }

                // Shift outline horizontally if phantom point 0 moved when HVAR has no lsbMap (matches FreeType)
                if (hvar != null) {
                    val dAw = hvar.advanceDelta(gid)
                    newAw[gid] = (oldAw[gid] + dAw).coerceAtLeast(0)
                    if (hvar.hasLsbMap) {
                        newLsb[gid] = oldLsb[gid] + hvar.lsbDelta(gid)
                    } else {
                        // FreeType keeps phantom0 at origXMin - oldLsb + accumDx[nPts]
                        val newOriginX = origPhantom0X + accumDx[nPts].roundToInt()
                        newLsb[gid] = xMin - newOriginX
                    }
                } else {
                    val p0Dx = accumDx[nPts].roundToInt()
                    val p1Dx = accumDx[nPts + 1].roundToInt()
                    val newOriginX = origPhantom0X + p0Dx
                    newAw[gid] = (oldAw[gid] + (p1Dx - p0Dx)).coerceAtLeast(0)
                    newLsb[gid] = xMin - newOriginX
                }

                glyphBboxes[gid] = intArrayOf(xMin, yMin, xMax, yMax)
                glyphBytes[gid] = encodeSimpleGlyph(
                    endPts = simple.endPts,
                    flags = simple.flags,
                    x = newX,
                    y = newY,
                    xMin = xMin,
                    yMin = yMin,
                    xMax = xMax,
                    yMax = yMax,
                )
            } else {
                // Composite glyph
                val comp = parseCompositeGlyph(glyf, g0, g1, gid, intArrayOf(origXMin, origYMin, origXMax, origYMax))
                if (comp == null) {
                    glyphBytes[gid] = glyf.copyOfRange(g0, g1)
                    glyphBboxes[gid] = intArrayOf(origXMin, origYMin, origXMax, origYMax)
                    if (hvar != null) {
                        newAw[gid] = (oldAw[gid] + hvar.advanceDelta(gid)).coerceAtLeast(0)
                        newLsb[gid] = oldLsb[gid] + hvar.lsbDelta(gid)
                    }
                    continue
                }

                val nComps = comp.components.size
                val totalPts = nComps + 4
                val accumDx = FloatArray(totalPts)
                val accumDy = FloatArray(totalPts)
                if (hasGvar) {
                    evalGvarNoIup(gvar, gv0, gv1, axisCount, sharedTuples, coords, totalPts, accumDx, accumDy)
                }

                for (c in 0 until nComps) {
                    val rec = comp.components[c]
                    if ((rec.flags and ARGS_ARE_XY_VALUES) != 0) {
                        rec.arg1 += accumDx[c].roundToInt()
                        rec.arg2 += accumDy[c].roundToInt()
                    }
                }

                val origPhantom0X = origXMin - oldLsb[gid]
                val p0Dx = accumDx[nComps].roundToInt()
                if (hvar != null) {
                    newAw[gid] = (oldAw[gid] + hvar.advanceDelta(gid)).coerceAtLeast(0)
                    if (hvar.hasLsbMap) {
                        newLsb[gid] = oldLsb[gid] + hvar.lsbDelta(gid)
                    } else {
                        comp.phantom0OriginX = origPhantom0X + p0Dx
                        comp.updateLsbFromBbox = true
                    }
                } else {
                    val p1Dx = accumDx[nComps + 1].roundToInt()
                    newAw[gid] = (oldAw[gid] + (p1Dx - p0Dx)).coerceAtLeast(0)
                    comp.phantom0OriginX = origPhantom0X + p0Dx
                    comp.updateLsbFromBbox = true
                }

                compositeGlyphs.add(comp)
            }
        }

        // 7. Second pass: compute accurate composite bboxes & encode composite glyphs
        val compByGid = HashMap<Int, ParsedComposite>(compositeGlyphs.size)
        for (c in compositeGlyphs) compByGid[c.gid] = c

        fun resolveBbox(gid: Int, depth: Int): IntArray? {
            glyphBboxes[gid]?.let { return it }
            val comp = compByGid[gid] ?: return null
            if (depth > 8) return comp.fallbackBbox
            var xMin = Int.MAX_VALUE
            var yMin = Int.MAX_VALUE
            var xMax = Int.MIN_VALUE
            var yMax = Int.MIN_VALUE
            var any = false
            for (rec in comp.components) {
                val cb = resolveBbox(rec.glyphIndex, depth + 1) ?: continue
                val dx = if ((rec.flags and ARGS_ARE_XY_VALUES) != 0) rec.arg1 else 0
                val dy = if ((rec.flags and ARGS_ARE_XY_VALUES) != 0) rec.arg2 else 0
                val cx0 = (cb[0] * rec.xx + cb[1] * rec.yx).roundToInt() + dx
                val cy0 = (cb[0] * rec.xy + cb[1] * rec.yy).roundToInt() + dy
                val cx1 = (cb[2] * rec.xx + cb[3] * rec.yx).roundToInt() + dx
                val cy1 = (cb[2] * rec.xy + cb[3] * rec.yy).roundToInt() + dy
                xMin = min(xMin, min(cx0, cx1))
                xMax = max(xMax, max(cx0, cx1))
                yMin = min(yMin, min(cy0, cy1))
                yMax = max(yMax, max(cy0, cy1))
                any = true
            }
            val res = if (any) intArrayOf(xMin, yMin, xMax, yMax) else comp.fallbackBbox
            glyphBboxes[gid] = res
            return res
        }

        for (comp in compositeGlyphs) {
            val bbox = resolveBbox(comp.gid, 0) ?: comp.fallbackBbox
            if (comp.updateLsbFromBbox) {
                newLsb[comp.gid] = bbox[0] - comp.phantom0OriginX
            }
            glyphBytes[comp.gid] = encodeCompositeGlyph(comp.components, bbox)
        }

        // 8. Assemble new glyf & 32-bit loca (indexToLocFormat = 1)
        val glyfOut = ByteArrayOutputStream(glyf.size)
        val newLoca = ByteArray((numGlyphs + 1) * 4)
        var globalXMin = Int.MAX_VALUE
        var globalYMin = Int.MAX_VALUE
        var globalXMax = Int.MIN_VALUE
        var globalYMax = Int.MIN_VALUE

        for (gid in 0 until numGlyphs) {
            writeI32(newLoca, gid * 4, glyfOut.size())
            val gb = glyphBytes[gid]
            if (gb != null && gb.isNotEmpty()) {
                glyfOut.write(gb)
                val pad = (4 - (gb.size and 3)) and 3
                for (p in 0 until pad) glyfOut.write(0)
            }
            glyphBboxes[gid]?.let { bb ->
                if (bb[0] < globalXMin) globalXMin = bb[0]
                if (bb[1] < globalYMin) globalYMin = bb[1]
                if (bb[2] > globalXMax) globalXMax = bb[2]
                if (bb[3] > globalYMax) globalYMax = bb[3]
            }
        }
        writeI32(newLoca, numGlyphs * 4, glyfOut.size())

        tables["glyf"] = glyfOut.toByteArray()
        tables["loca"] = newLoca
        writeI16(head, 50, 1) // indexToLocFormat = 1 (long 32-bit offsets)
        if (globalXMin <= globalXMax && globalYMin <= globalYMax) {
            writeI16(head, 36, globalXMin.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()))
            writeI16(head, 38, globalYMin.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()))
            writeI16(head, 40, globalXMax.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()))
            writeI16(head, 42, globalYMax.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()))
        }

        // 9. Rebuild full hmtx & update hhea horizontal bounds
        val newHmtx = ByteArray(numGlyphs * 4)
        var maxAw = 0
        var minLsb = Int.MAX_VALUE
        var minRsb = Int.MAX_VALUE
        var maxExtent = Int.MIN_VALUE
        for (gid in 0 until numGlyphs) {
            val aw = newAw[gid].coerceIn(0, 65535)
            val lsb = newLsb[gid].coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            writeU16(newHmtx, gid * 4, aw)
            writeI16(newHmtx, gid * 4 + 2, lsb)
            if (aw > maxAw) maxAw = aw
            val bb = glyphBboxes[gid]
            if (bb != null) {
                val width = bb[2] - bb[0]
                val rsb = aw - (lsb + width)
                val ext = lsb + width
                if (lsb < minLsb) minLsb = lsb
                if (rsb < minRsb) minRsb = rsb
                if (ext > maxExtent) maxExtent = ext
            }
        }
        tables["hmtx"] = newHmtx
        writeU16(hhea, 10, maxAw.coerceIn(0, 65535))
        if (minLsb != Int.MAX_VALUE) {
            writeI16(hhea, 12, minLsb.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()))
            writeI16(hhea, 14, minRsb.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()))
            writeI16(hhea, 16, maxExtent.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()))
        }
        writeU16(hhea, 34, numGlyphs)

        // 10. Apply MVAR metric deltas if present (hhea ascender/descender, OS/2 typo/win/strikeout)
        tables["MVAR"]?.let { mvar ->
            applyMvar(mvar, coords, hhea, tables["OS/2"], tables["post"])
        }

        // 11. Zero maxp.maxSizeOfInstructions (since instanced glyphs omit stale bytecode)
        if (maxp.size >= 32) {
            writeU16(maxp, 26, 0)
        }

        // 12. Remove variation tables so Android/Skia/FreeType loads the baked static outlines cleanly
        tables.remove("fvar")
        tables.remove("gvar")
        tables.remove("HVAR")
        tables.remove("VVAR")
        tables.remove("MVAR")
        tables.remove("avar")
        tables.remove("cvar")
        tables.remove("STAT")
        return true
    }

    // -------------------------------------------------------------------------
    // avar (Axis Variations Table)
    // -------------------------------------------------------------------------

    private fun applyAvarAxis(avar: ByteArray, targetAxisIdx: Int, coord: Float): Float {
        if (avar.size < 8) return coord
        val maj = readU16(avar, 0)
        val axisCount = readU16(avar, 6)
        if (maj != 1 || targetAxisIdx >= axisCount) return coord
        var pos = 8
        for (a in 0..targetAxisIdx) {
            if (pos + 2 > avar.size) return coord
            val pairCount = readU16(avar, pos)
            pos += 2
            val bytesNeeded = pairCount * 4
            if (pos + bytesNeeded > avar.size) return coord
            if (a == targetAxisIdx) {
                if (pairCount < 2) return coord
                val froms = FloatArray(pairCount)
                val tos = FloatArray(pairCount)
                for (i in 0 until pairCount) {
                    froms[i] = readF2Dot14(avar, pos + i * 4)
                    tos[i] = readF2Dot14(avar, pos + i * 4 + 2)
                }
                if (coord <= froms[0]) return tos[0]
                if (coord >= froms[pairCount - 1]) return tos[pairCount - 1]
                for (i in 0 until pairCount - 1) {
                    val f0 = froms[i]
                    val f1 = froms[i + 1]
                    if (coord >= f0 && coord <= f1) {
                        if (f1 == f0) return tos[i]
                        val t = (coord - f0) / (f1 - f0)
                        return tos[i] + t * (tos[i + 1] - tos[i])
                    }
                }
                return coord
            }
            pos += bytesNeeded
        }
        return coord
    }

    // -------------------------------------------------------------------------
    // gvar Tuple Variation Evaluation + IUP
    // -------------------------------------------------------------------------

    private data class TupleHeader(
        val dataSize: Int,
        val hasPrivatePoints: Boolean,
        val scalar: Float,
    )

    private fun evalGvarSimple(
        gvar: ByteArray,
        gvStart: Int,
        gvEnd: Int,
        axisCount: Int,
        sharedTuples: Array<FloatArray>,
        coords: FloatArray,
        origX: IntArray,
        origY: IntArray,
        endPts: IntArray,
        accumDx: FloatArray,
        accumDy: FloatArray,
    ) {
        if (gvStart + 4 > gvEnd) return
        val tvCountWord = readU16(gvar, gvStart)
        val tupleCount = tvCountWord and TUPLE_COUNT_MASK
        val hasSharedPoints = (tvCountWord and SHARED_POINT_NUMBERS) != 0
        val dataOffset = readU16(gvar, gvStart + 2)
        if (tupleCount == 0) return

        val headers = parseTupleHeaders(gvar, gvStart + 4, gvEnd, tupleCount, axisCount, sharedTuples, coords)
        var dataPos = gvStart + dataOffset
        if (dataPos > gvEnd) return

        var sharedPts: IntArray? = null
        if (hasSharedPoints) {
            val (pts, nextPos) = readPackedPoints(gvar, dataPos, gvEnd)
            sharedPts = pts
            dataPos = nextPos
        }

        val nOutline = origX.size
        val totalPts = nOutline + 4
        val touched = BooleanArray(totalPts)
        val tdx = FloatArray(totalPts)
        val tdy = FloatArray(totalPts)

        for (h in headers) {
            val sliceStart = dataPos
            val sliceEnd = (dataPos + h.dataSize).coerceAtMost(gvEnd)
            dataPos = sliceEnd
            if (h.scalar == 0f || sliceStart >= sliceEnd) continue

            var p = sliceStart
            val pts: IntArray?
            if (h.hasPrivatePoints) {
                val (pp, np) = readPackedPoints(gvar, p, sliceEnd)
                pts = pp
                p = np
            } else {
                pts = sharedPts
            }

            val deltaCount = pts?.size ?: totalPts
            val dx = IntArray(deltaCount)
            val dy = IntArray(deltaCount)
            p = readPackedDeltas(gvar, p, sliceEnd, dx)
            readPackedDeltas(gvar, p, sliceEnd, dy)

            val s = h.scalar
            if (pts == null) {
                for (i in 0 until totalPts) {
                    accumDx[i] += dx[i] * s
                    accumDy[i] += dy[i] * s
                }
            } else {
                touched.fill(false)
                tdx.fill(0f)
                tdy.fill(0f)
                for (k in pts.indices) {
                    val idx = pts[k]
                    if (idx in 0 until totalPts) {
                        touched[idx] = true
                        tdx[idx] = dx[k].toFloat()
                        tdy[idx] = dy[k].toFloat()
                    }
                }
                // Run OpenType IUP independently on X and Y for every contour
                var startPt = 0
                for (endPt in endPts) {
                    val clampedEnd = endPt.coerceAtMost(nOutline - 1)
                    if (startPt <= clampedEnd) {
                        iupContour(origX, tdx, touched, startPt, clampedEnd)
                        iupContour(origY, tdy, touched, startPt, clampedEnd)
                    }
                    startPt = clampedEnd + 1
                }
                for (i in 0 until totalPts) {
                    accumDx[i] += tdx[i] * s
                    accumDy[i] += tdy[i] * s
                }
            }
        }
    }

    private fun evalGvarNoIup(
        gvar: ByteArray,
        gvStart: Int,
        gvEnd: Int,
        axisCount: Int,
        sharedTuples: Array<FloatArray>,
        coords: FloatArray,
        totalPts: Int,
        accumDx: FloatArray,
        accumDy: FloatArray,
    ) {
        if (gvStart + 4 > gvEnd) return
        val tvCountWord = readU16(gvar, gvStart)
        val tupleCount = tvCountWord and TUPLE_COUNT_MASK
        val hasSharedPoints = (tvCountWord and SHARED_POINT_NUMBERS) != 0
        val dataOffset = readU16(gvar, gvStart + 2)
        if (tupleCount == 0) return

        val headers = parseTupleHeaders(gvar, gvStart + 4, gvEnd, tupleCount, axisCount, sharedTuples, coords)
        var dataPos = gvStart + dataOffset
        if (dataPos > gvEnd) return

        var sharedPts: IntArray? = null
        if (hasSharedPoints) {
            val (pts, nextPos) = readPackedPoints(gvar, dataPos, gvEnd)
            sharedPts = pts
            dataPos = nextPos
        }

        for (h in headers) {
            val sliceStart = dataPos
            val sliceEnd = (dataPos + h.dataSize).coerceAtMost(gvEnd)
            dataPos = sliceEnd
            if (h.scalar == 0f || sliceStart >= sliceEnd) continue

            var p = sliceStart
            val pts: IntArray?
            if (h.hasPrivatePoints) {
                val (pp, np) = readPackedPoints(gvar, p, sliceEnd)
                pts = pp
                p = np
            } else {
                pts = sharedPts
            }

            val deltaCount = pts?.size ?: totalPts
            val dx = IntArray(deltaCount)
            val dy = IntArray(deltaCount)
            p = readPackedDeltas(gvar, p, sliceEnd, dx)
            readPackedDeltas(gvar, p, sliceEnd, dy)

            val s = h.scalar
            if (pts == null) {
                for (i in 0 until totalPts) {
                    accumDx[i] += dx[i] * s
                    accumDy[i] += dy[i] * s
                }
            } else {
                for (k in pts.indices) {
                    val idx = pts[k]
                    if (idx in 0 until totalPts) {
                        accumDx[idx] += dx[k] * s
                        accumDy[idx] += dy[k] * s
                    }
                }
            }
        }
    }

    private fun parseTupleHeaders(
        gvar: ByteArray,
        startPos: Int,
        limit: Int,
        tupleCount: Int,
        axisCount: Int,
        sharedTuples: Array<FloatArray>,
        coords: FloatArray,
    ): List<TupleHeader> {
        val list = ArrayList<TupleHeader>(tupleCount)
        var pos = startPos
        val peakBuf = FloatArray(axisCount)
        val startBuf = FloatArray(axisCount)
        val endBuf = FloatArray(axisCount)

        for (t in 0 until tupleCount) {
            if (pos + 4 > limit) break
            val dataSize = readU16(gvar, pos)
            val tupleIndex = readU16(gvar, pos + 2)
            pos += 4

            val embeddedPeak = (tupleIndex and EMBEDDED_PEAK_TUPLE) != 0
            val hasInter = (tupleIndex and INTERMEDIATE_REGION) != 0
            val hasPrivate = (tupleIndex and PRIVATE_POINT_NUMBERS) != 0

            val peak: FloatArray
            if (embeddedPeak) {
                for (a in 0 until axisCount) {
                    peakBuf[a] = if (pos + 2 <= limit) readF2Dot14(gvar, pos) else 0f
                    pos += 2
                }
                peak = peakBuf
            } else {
                val idx = tupleIndex and TUPLE_INDEX_MASK
                peak = if (idx < sharedTuples.size) sharedTuples[idx] else FloatArray(axisCount)
            }

            if (hasInter) {
                for (a in 0 until axisCount) {
                    startBuf[a] = if (pos + 2 <= limit) readF2Dot14(gvar, pos) else 0f
                    pos += 2
                }
                for (a in 0 until axisCount) {
                    endBuf[a] = if (pos + 2 <= limit) readF2Dot14(gvar, pos) else 0f
                    pos += 2
                }
            }

            var scalar = 1.0f
            for (a in 0 until axisCount) {
                val pk = peak[a]
                val v = coords[a]
                if (pk == 0f || v == pk) continue
                if (hasInter) {
                    val st = startBuf[a]
                    val en = endBuf[a]
                    if (st > pk || pk > en || (st < 0f && en > 0f && pk != 0f)) {
                        continue
                    }
                    if (v < st || v > en) {
                        scalar = 0f
                        break
                    }
                    if (v < pk) {
                        if (pk != st) scalar *= (v - st) / (pk - st)
                    } else {
                        if (en != pk) scalar *= (en - v) / (en - pk)
                    }
                } else {
                    if (v == 0f) {
                        scalar = 0f
                        break
                    }
                    if ((pk > 0f && (v < 0f || v > pk)) || (pk < 0f && (v > 0f || v < pk))) {
                        scalar = 0f
                        break
                    }
                    scalar *= v / pk
                }
            }

            list.add(TupleHeader(dataSize, hasPrivate, scalar))
        }
        return list
    }

    /**
     * Exact OpenType TrueType IUP (Interpolation of Untouched Points) along a single axis
     * for one contour `[startPt..endPt]`.
     */
    private fun iupContour(
        orig: IntArray,
        delta: FloatArray,
        touched: BooleanArray,
        startPt: Int,
        endPt: Int,
    ) {
        val count = endPt - startPt + 1
        if (count <= 0) return

        // Collect touched indices within this contour
        var firstTouched = -1
        var touchedCount = 0
        for (i in startPt..endPt) {
            if (touched[i]) {
                if (firstTouched < 0) firstTouched = i
                touchedCount++
            }
        }
        if (touchedCount == 0 || touchedCount == count) return
        if (touchedCount == 1) {
            val d = delta[firstTouched]
            for (i in startPt..endPt) {
                if (!touched[i]) delta[i] = d
            }
            return
        }

        // Pairwise wrap-around interpolation between consecutive touched points
        var prev = firstTouched
        var cur = nextInContour(prev, startPt, endPt)
        var visitedPairs = 0
        while (visitedPairs < touchedCount) {
            if (touched[cur]) {
                interpolateSegment(orig, delta, prev, cur, startPt, endPt)
                prev = cur
                visitedPairs++
            }
            cur = nextInContour(cur, startPt, endPt)
        }
    }

    private fun nextInContour(idx: Int, startPt: Int, endPt: Int): Int =
        if (idx >= endPt) startPt else idx + 1

    private fun interpolateSegment(
        orig: IntArray,
        delta: FloatArray,
        a: Int,
        b: Int,
        startPt: Int,
        endPt: Int,
    ) {
        var p = nextInContour(a, startPt, endPt)
        if (p == b) return
        val cA = orig[a]
        val cB = orig[b]
        val dA = delta[a]
        val dB = delta[b]
        val cMin: Int
        val cMax: Int
        val dMin: Float
        val dMax: Float
        if (cA <= cB) {
            cMin = cA; cMax = cB; dMin = dA; dMax = dB
        } else {
            cMin = cB; cMax = cA; dMin = dB; dMax = dA
        }
        val span = (cMax - cMin).toFloat()

        while (p != b) {
            val cP = orig[p]
            delta[p] = when {
                cA == cB -> if (dA == dB) dA else 0f
                cP <= cMin -> dMin
                cP >= cMax -> dMax
                else -> dMin + (dMax - dMin) * ((cP - cMin) / span)
            }
            p = nextInContour(p, startPt, endPt)
        }
    }

    /**
     * Reads OpenType Packed Point Numbers.
     * Returns `(null, nextPos)` when all points are indicated (`count == 0`).
     */
    private fun readPackedPoints(buf: ByteArray, startPos: Int, limit: Int): Pair<IntArray?, Int> {
        if (startPos >= limit) return null to startPos
        var pos = startPos
        val b0 = buf[pos++].toInt() and 0xFF
        if (b0 == 0) return null to pos
        val totalCount = if ((b0 and 0x80) != 0) {
            if (pos >= limit) return null to pos
            ((b0 and 0x7F) shl 8) or (buf[pos++].toInt() and 0xFF)
        } else {
            b0
        }

        val pts = IntArray(totalCount)
        var filled = 0
        var cur = 0
        while (filled < totalCount && pos < limit) {
            val runHeader = buf[pos++].toInt() and 0xFF
            val isWords = (runHeader and 0x80) != 0
            val runCount = (runHeader and 0x7F) + 1
            for (k in 0 until runCount) {
                if (filled >= totalCount) break
                val step = if (isWords) {
                    if (pos + 2 > limit) break
                    val v = readU16(buf, pos)
                    pos += 2
                    v
                } else {
                    if (pos >= limit) break
                    buf[pos++].toInt() and 0xFF
                }
                cur += step
                pts[filled++] = cur
            }
        }
        return (if (filled == totalCount) pts else pts.copyOf(filled)) to pos
    }

    private fun readPackedDeltas(buf: ByteArray, startPos: Int, limit: Int, out: IntArray): Int {
        var pos = startPos
        var idx = 0
        val count = out.size
        while (idx < count && pos < limit) {
            val ctrl = buf[pos++].toInt() and 0xFF
            val runCount = (ctrl and DELTA_RUN_COUNT_MASK) + 1
            when {
                (ctrl and DELTAS_ARE_ZERO) != 0 -> {
                    val end = (idx + runCount).coerceAtMost(count)
                    while (idx < end) out[idx++] = 0
                }
                (ctrl and DELTAS_ARE_WORDS) != 0 -> {
                    for (k in 0 until runCount) {
                        if (idx >= count || pos + 2 > limit) break
                        out[idx++] = readI16(buf, pos)
                        pos += 2
                    }
                }
                else -> {
                    for (k in 0 until runCount) {
                        if (idx >= count || pos >= limit) break
                        out[idx++] = buf[pos++].toInt() // signed byte
                    }
                }
            }
        }
        return pos
    }

    // -------------------------------------------------------------------------
    // ItemVariationStore, HVAR, and MVAR
    // -------------------------------------------------------------------------

    private class ItemVarStore(
        private val data: ByteArray,
        private val ivsOff: Int,
        private val regionScalars: FloatArray,
        private val subtableOffsets: IntArray,
    ) {
        fun delta(outerIdx: Int, innerIdx: Int): Float {
            if (outerIdx !in subtableOffsets.indices) return 0f
            val subOff = ivsOff + subtableOffsets[outerIdx]
            if (subOff < 0 || subOff + 6 > data.size) return 0f
            val itemCount = readU16(data, subOff)
            if (innerIdx !in 0 until itemCount) return 0f
            val wordDeltaWord = readU16(data, subOff + 2)
            val longWords = (wordDeltaWord and 0x8000) != 0
            val wordCount = wordDeltaWord and 0x7FFF
            val regionIndexCount = readU16(data, subOff + 4)
            if (wordCount > regionIndexCount) return 0f

            val regionIdxBase = subOff + 6
            val rowSize = if (longWords) {
                wordCount * 4 + (regionIndexCount - wordCount) * 2
            } else {
                wordCount * 2 + (regionIndexCount - wordCount)
            }
            val rowOff = regionIdxBase + regionIndexCount * 2 + innerIdx * rowSize
            if (rowOff + rowSize > data.size) return 0f

            var p = rowOff
            var sum = 0f
            for (r in 0 until regionIndexCount) {
                val regionIdx = readU16(data, regionIdxBase + r * 2)
                val deltaVal: Int = if (longWords) {
                    if (r < wordCount) {
                        val v = readI32(data, p); p += 4; v
                    } else {
                        val v = readI16(data, p); p += 2; v
                    }
                } else {
                    if (r < wordCount) {
                        val v = readI16(data, p); p += 2; v
                    } else {
                        data[p++].toInt()
                    }
                }
                if (regionIdx in regionScalars.indices) {
                    sum += deltaVal * regionScalars[regionIdx]
                }
            }
            return sum
        }
    }

    private fun parseItemVarStore(data: ByteArray, ivsOff: Int, coords: FloatArray): ItemVarStore? {
        if (ivsOff < 0 || ivsOff + 8 > data.size) return null
        val format = readU16(data, ivsOff)
        if (format != 1) return null
        val regionListOff = ivsOff + readI32(data, ivsOff + 2)
        val dataCount = readU16(data, ivsOff + 6)
        if (regionListOff + 4 > data.size || ivsOff + 8 + dataCount * 4 > data.size) return null

        val axisCount = readU16(data, regionListOff)
        val regionCount = readU16(data, regionListOff + 2)
        val regionScalars = FloatArray(regionCount)
        var rPos = regionListOff + 4
        for (r in 0 until regionCount) {
            var scalar = 1.0f
            for (a in 0 until axisCount) {
                if (rPos + 6 > data.size) { scalar = 0f; break }
                val start = readF2Dot14(data, rPos)
                val peak = readF2Dot14(data, rPos + 2)
                val end = readF2Dot14(data, rPos + 4)
                rPos += 6
                val v = if (a < coords.size) coords[a] else 0f
                if (peak == 0f || v == peak) continue
                if (start > peak || peak > end || (start < 0f && end > 0f && peak != 0f)) continue
                if (v < start || v > end) {
                    scalar = 0f
                } else if (v < peak) {
                    if (peak != start) scalar *= (v - start) / (peak - start)
                } else {
                    if (end != peak) scalar *= (end - v) / (end - peak)
                }
            }
            regionScalars[r] = scalar
        }

        val subOffsets = IntArray(dataCount) { i -> readI32(data, ivsOff + 8 + i * 4) }
        return ItemVarStore(data, ivsOff, regionScalars, subOffsets)
    }

    private class DeltaSetMap(
        private val data: ByteArray,
        private val mapOff: Int,
    ) {
        private val format = readU8(data, mapOff)
        private val entryFormat = readU8(data, mapOff + 1)
        private val mapCount = if (format == 0) readU16(data, mapOff + 2) else readI32(data, mapOff + 2)
        private val dataStart = mapOff + if (format == 0) 4 else 6
        private val innerBits = (entryFormat and 0x0F) + 1
        private val entrySize = ((entryFormat ushr 4) and 0x03) + 1
        private val innerMask = (1 shl innerBits) - 1

        fun lookup(gid: Int): Pair<Int, Int> {
            if (mapCount <= 0) return 0 to gid
            val clamped = gid.coerceIn(0, mapCount - 1)
            val p = dataStart + clamped * entrySize
            if (p + entrySize > data.size) return 0 to 0
            var entry = 0
            for (b in 0 until entrySize) {
                entry = (entry shl 8) or (data[p + b].toInt() and 0xFF)
            }
            val outer = entry ushr innerBits
            val inner = entry and innerMask
            return outer to inner
        }
    }

    private class ParsedHvar(
        private val ivs: ItemVarStore,
        private val advMap: DeltaSetMap?,
        private val lsbMap: DeltaSetMap?,
    ) {
        val hasLsbMap: Boolean get() = lsbMap != null

        fun advanceDelta(gid: Int): Int {
            val (outer, inner) = advMap?.lookup(gid) ?: (0 to gid)
            return ivs.delta(outer, inner).roundToInt()
        }

        fun lsbDelta(gid: Int): Int {
            val map = lsbMap ?: return 0
            val (outer, inner) = map.lookup(gid)
            return ivs.delta(outer, inner).roundToInt()
        }
    }

    private fun parseHvar(hvar: ByteArray, coords: FloatArray): ParsedHvar? {
        if (hvar.size < 20) return null
        val maj = readU16(hvar, 0)
        if (maj != 1) return null
        val ivsOff = readI32(hvar, 4)
        val advOff = readI32(hvar, 8)
        val lsbOff = readI32(hvar, 12)
        val ivs = parseItemVarStore(hvar, ivsOff, coords) ?: return null
        val advMap = if (advOff > 0 && advOff + 4 <= hvar.size) DeltaSetMap(hvar, advOff) else null
        val lsbMap = if (lsbOff > 0 && lsbOff + 4 <= hvar.size) DeltaSetMap(hvar, lsbOff) else null
        return ParsedHvar(ivs, advMap, lsbMap)
    }

    private fun applyMvar(
        mvar: ByteArray,
        coords: FloatArray,
        hhea: ByteArray,
        os2: ByteArray?,
        post: ByteArray?,
    ) {
        if (mvar.size < 12) return
        if (readU16(mvar, 0) != 1) return
        val valueRecSize = readU16(mvar, 6)
        val valueRecCount = readU16(mvar, 8)
        val ivsOff = readU16(mvar, 10)
        if (valueRecSize < 8 || ivsOff == 0) return
        val ivs = parseItemVarStore(mvar, ivsOff, coords) ?: return

        for (i in 0 until valueRecCount) {
            val rec = 12 + i * valueRecSize
            if (rec + 8 > mvar.size) break
            val tag = String(mvar, rec, 4, Charsets.US_ASCII)
            val outer = readU16(mvar, rec + 4)
            val inner = readU16(mvar, rec + 6)
            val delta = ivs.delta(outer, inner).roundToInt()
            if (delta == 0) continue
            when (tag) {
                "hasc" -> addI16(hhea, 4, delta)
                "hdsc" -> addI16(hhea, 6, delta)
                "hlgp" -> addI16(hhea, 8, delta)
                "hcla" -> if (os2 != null && os2.size >= 78) addU16(os2, 74, delta)
                "hcld" -> if (os2 != null && os2.size >= 78) addU16(os2, 76, delta)
                "strs" -> if (os2 != null && os2.size >= 30) addI16(os2, 26, delta)
                "stro" -> if (os2 != null && os2.size >= 30) addI16(os2, 28, delta)
                "xhgt" -> if (os2 != null && os2.size >= 88) addI16(os2, 86, delta)
                "cpht" -> if (os2 != null && os2.size >= 90) addI16(os2, 88, delta)
                "undo" -> if (post != null && post.size >= 12) addI16(post, 8, delta)
                "unds" -> if (post != null && post.size >= 12) addI16(post, 10, delta)
            }
        }
    }

    // -------------------------------------------------------------------------
    // glyf Simple & Composite Decoding / Encoding
    // -------------------------------------------------------------------------

    private class ParsedSimple(
        val endPts: IntArray,
        val flags: ByteArray,
        val x: IntArray,
        val y: IntArray,
    )

    private fun parseSimpleGlyph(glyf: ByteArray, start: Int, end: Int, numContours: Int): ParsedSimple? {
        if (numContours == 0) return ParsedSimple(IntArray(0), ByteArray(0), IntArray(0), IntArray(0))
        var pos = start + 10
        if (pos + numContours * 2 + 2 > end) return null

        val endPts = IntArray(numContours)
        for (i in 0 until numContours) {
            endPts[i] = readU16(glyf, pos)
            pos += 2
        }
        val nPts = endPts[numContours - 1] + 1
        if (nPts <= 0 || nPts > 65535) return null

        val instrLen = readU16(glyf, pos)
        pos += 2 + instrLen
        if (pos > end) return null

        val flags = ByteArray(nPts)
        var fi = 0
        while (fi < nPts) {
            if (pos >= end) return null
            val f = glyf[pos++]
            flags[fi++] = f
            if ((f.toInt() and REPEAT_FLAG) != 0) {
                if (pos >= end) return null
                val rep = glyf[pos++].toInt() and 0xFF
                for (r in 0 until rep) {
                    if (fi >= nPts) break
                    flags[fi++] = f
                }
            }
        }

        val x = IntArray(nPts)
        var curX = 0
        for (i in 0 until nPts) {
            val f = flags[i].toInt() and 0xFF
            val dx = when {
                (f and X_SHORT_VECTOR) != 0 -> {
                    if (pos >= end) return null
                    val v = glyf[pos++].toInt() and 0xFF
                    if ((f and X_IS_SAME_OR_POS) != 0) v else -v
                }
                (f and X_IS_SAME_OR_POS) != 0 -> 0
                else -> {
                    if (pos + 2 > end) return null
                    val v = readI16(glyf, pos)
                    pos += 2
                    v
                }
            }
            curX += dx
            x[i] = curX
        }

        val y = IntArray(nPts)
        var curY = 0
        for (i in 0 until nPts) {
            val f = flags[i].toInt() and 0xFF
            val dy = when {
                (f and Y_SHORT_VECTOR) != 0 -> {
                    if (pos >= end) return null
                    val v = glyf[pos++].toInt() and 0xFF
                    if ((f and Y_IS_SAME_OR_POS) != 0) v else -v
                }
                (f and Y_IS_SAME_OR_POS) != 0 -> 0
                else -> {
                    if (pos + 2 > end) return null
                    val v = readI16(glyf, pos)
                    pos += 2
                    v
                }
            }
            curY += dy
            y[i] = curY
        }

        return ParsedSimple(endPts, flags, x, y)
    }

    private fun encodeSimpleGlyph(
        endPts: IntArray,
        flags: ByteArray,
        x: IntArray,
        y: IntArray,
        xMin: Int,
        yMin: Int,
        xMax: Int,
        yMax: Int,
    ): ByteArray {
        val nPts = x.size
        val out = ByteArrayOutputStream(16 + endPts.size * 2 + nPts * 3)
        writeI16(out, endPts.size)
        writeI16(out, xMin)
        writeI16(out, yMin)
        writeI16(out, xMax)
        writeI16(out, yMax)
        for (ep in endPts) writeU16(out, ep)
        writeU16(out, 0) // instructionLength = 0

        val encFlags = ByteArray(nPts)
        val xBuf = ByteArrayOutputStream(nPts * 2)
        val yBuf = ByteArrayOutputStream(nPts * 2)

        var prevX = 0
        var prevY = 0
        for (i in 0 until nPts) {
            var f = (flags[i].toInt() and (ON_CURVE_POINT or OVERLAP_SIMPLE))
            val dx = x[i] - prevX
            prevX = x[i]
            when {
                dx == 0 -> f = f or X_IS_SAME_OR_POS
                dx in 1..255 -> {
                    f = f or X_SHORT_VECTOR or X_IS_SAME_OR_POS
                    xBuf.write(dx)
                }
                dx in -255..-1 -> {
                    f = f or X_SHORT_VECTOR
                    xBuf.write(-dx)
                }
                else -> writeI16(xBuf, dx)
            }

            val dy = y[i] - prevY
            prevY = y[i]
            when {
                dy == 0 -> f = f or Y_IS_SAME_OR_POS
                dy in 1..255 -> {
                    f = f or Y_SHORT_VECTOR or Y_IS_SAME_OR_POS
                    yBuf.write(dy)
                }
                dy in -255..-1 -> {
                    f = f or Y_SHORT_VECTOR
                    yBuf.write(-dy)
                }
                else -> writeI16(yBuf, dy)
            }
            encFlags[i] = f.toByte()
        }

        // Run-length encode flags using REPEAT_FLAG
        var i = 0
        while (i < nPts) {
            val f = encFlags[i]
            var run = 1
            while (i + run < nPts && encFlags[i + run] == f && run < 256) {
                run++
            }
            if (run >= 3) {
                out.write((f.toInt() and 0xFF) or REPEAT_FLAG)
                out.write(run - 1)
                i += run
            } else {
                out.write(f.toInt() and 0xFF)
                i++
            }
        }

        out.write(xBuf.toByteArray())
        out.write(yBuf.toByteArray())
        return out.toByteArray()
    }

    private class CompositeComponent(
        var flags: Int,
        val glyphIndex: Int,
        var arg1: Int,
        var arg2: Int,
        val transformBytes: ByteArray,
        val xx: Float,
        val xy: Float,
        val yx: Float,
        val yy: Float,
    )

    private class ParsedComposite(
        val gid: Int,
        val fallbackBbox: IntArray,
        val components: List<CompositeComponent>,
        var phantom0OriginX: Int = 0,
        var updateLsbFromBbox: Boolean = false,
    )

    private fun parseCompositeGlyph(
        glyf: ByteArray,
        start: Int,
        end: Int,
        gid: Int,
        fallbackBbox: IntArray,
    ): ParsedComposite? {
        var pos = start + 10
        val comps = ArrayList<CompositeComponent>(4)
        while (pos + 4 <= end) {
            val flags = readU16(glyf, pos)
            val glyphIndex = readU16(glyf, pos + 2)
            pos += 4

            val isWords = (flags and ARG_1_AND_2_ARE_WORDS) != 0
            val isXY = (flags and ARGS_ARE_XY_VALUES) != 0
            val arg1: Int
            val arg2: Int
            if (isWords) {
                if (pos + 4 > end) return null
                arg1 = if (isXY) readI16(glyf, pos) else readU16(glyf, pos)
                arg2 = if (isXY) readI16(glyf, pos + 2) else readU16(glyf, pos + 2)
                pos += 4
            } else {
                if (pos + 2 > end) return null
                arg1 = if (isXY) glyf[pos].toInt() else (glyf[pos].toInt() and 0xFF)
                arg2 = if (isXY) glyf[pos + 1].toInt() else (glyf[pos + 1].toInt() and 0xFF)
                pos += 2
            }

            var xx = 1f
            var xy = 0f
            var yx = 0f
            var yy = 1f
            val tLen = when {
                (flags and WE_HAVE_A_SCALE) != 0 -> 2
                (flags and WE_HAVE_AN_X_AND_Y_SCALE) != 0 -> 4
                (flags and WE_HAVE_A_TWO_BY_TWO) != 0 -> 8
                else -> 0
            }
            if (pos + tLen > end) return null
            val tBytes = if (tLen > 0) glyf.copyOfRange(pos, pos + tLen) else ByteArray(0)
            when (tLen) {
                2 -> {
                    val s = readF2Dot14(glyf, pos)
                    xx = s; yy = s
                }
                4 -> {
                    xx = readF2Dot14(glyf, pos)
                    yy = readF2Dot14(glyf, pos + 2)
                }
                8 -> {
                    xx = readF2Dot14(glyf, pos)
                    xy = readF2Dot14(glyf, pos + 2)
                    yx = readF2Dot14(glyf, pos + 4)
                    yy = readF2Dot14(glyf, pos + 6)
                }
            }
            pos += tLen

            comps.add(CompositeComponent(flags, glyphIndex, arg1, arg2, tBytes, xx, xy, yx, yy))
            if ((flags and MORE_COMPONENTS) == 0) break
        }
        if (comps.isEmpty()) return null
        return ParsedComposite(gid, fallbackBbox, comps)
    }

    private fun encodeCompositeGlyph(
        components: List<CompositeComponent>,
        bbox: IntArray,
    ): ByteArray {
        val out = ByteArrayOutputStream(16 + components.size * 12)
        writeI16(out, -1)
        writeI16(out, bbox[0])
        writeI16(out, bbox[1])
        writeI16(out, bbox[2])
        writeI16(out, bbox[3])

        for ((idx, rec) in components.withIndex()) {
            var flags = rec.flags and WE_HAVE_INSTRUCTIONS.inv()
            if (idx < components.lastIndex) {
                flags = flags or MORE_COMPONENTS
            } else {
                flags = flags and MORE_COMPONENTS.inv()
            }
            val isXY = (flags and ARGS_ARE_XY_VALUES) != 0
            val needWords = if (isXY) {
                rec.arg1 !in -128..127 || rec.arg2 !in -128..127
            } else {
                rec.arg1 !in 0..255 || rec.arg2 !in 0..255
            }
            flags = if (needWords) {
                flags or ARG_1_AND_2_ARE_WORDS
            } else {
                flags and ARG_1_AND_2_ARE_WORDS.inv()
            }

            writeU16(out, flags)
            writeU16(out, rec.glyphIndex)
            if (needWords) {
                writeI16(out, rec.arg1)
                writeI16(out, rec.arg2)
            } else {
                out.write(rec.arg1 and 0xFF)
                out.write(rec.arg2 and 0xFF)
            }
            if (rec.transformBytes.isNotEmpty()) {
                out.write(rec.transformBytes)
            }
        }
        return out.toByteArray()
    }

    // -------------------------------------------------------------------------
    // Binary I/O Helpers
    // -------------------------------------------------------------------------

    private fun readU8(b: ByteArray, off: Int): Int = b[off].toInt() and 0xFF

    private fun readU16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

    private fun readI16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() shl 8) or (b[off + 1].toInt() and 0xFF))

    private fun readI32(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun readF2Dot14(b: ByteArray, off: Int): Float = readI16(b, off) / 16384.0f

    private fun writeU16(b: ByteArray, off: Int, v: Int) {
        b[off] = ((v ushr 8) and 0xFF).toByte()
        b[off + 1] = (v and 0xFF).toByte()
    }

    private fun writeI16(b: ByteArray, off: Int, v: Int) = writeU16(b, off, v)

    private fun writeI32(b: ByteArray, off: Int, v: Int) {
        b[off] = ((v ushr 24) and 0xFF).toByte()
        b[off + 1] = ((v ushr 16) and 0xFF).toByte()
        b[off + 2] = ((v ushr 8) and 0xFF).toByte()
        b[off + 3] = (v and 0xFF).toByte()
    }

    private fun writeU16(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeI16(out: ByteArrayOutputStream, v: Int) = writeU16(out, v)

    private fun addI16(b: ByteArray, off: Int, delta: Int) {
        val v = (readI16(b, off) + delta).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        writeI16(b, off, v)
    }

    private fun addU16(b: ByteArray, off: Int, delta: Int) {
        val v = (readU16(b, off) + delta).coerceIn(0, 65535)
        writeU16(b, off, v)
    }
}
