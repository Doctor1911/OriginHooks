package com.originhooks.app.touchdot

import android.graphics.Bitmap
import java.util.Arrays
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Self-contained GIF frame decoder for both live UI preview and system_server pointer icons.
 */
object TouchDotGifDecoder {

    data class DecodedGif(
        val frames: Array<Bitmap>,
        val avgDelayMs: Int,
        val width: Int,
        val height: Int,
    )

    fun isGifBytes(data: ByteArray?): Boolean {
        if (data == null || data.size < 6) return false
        return data[0] == 'G'.code.toByte() &&
            data[1] == 'I'.code.toByte() &&
            data[2] == 'F'.code.toByte() &&
            data[3] == '8'.code.toByte() &&
            (data[4] == '7'.code.toByte() || data[4] == '9'.code.toByte()) &&
            data[5] == 'a'.code.toByte()
    }

    fun decode(data: ByteArray?, maxFrames: Int): DecodedGif? {
        if (!isGifBytes(data) || data == null) return null
        return runCatching { Parser(data).parse(maxFrames) }.getOrNull()
    }

    private class Parser(private val data: ByteArray) {
        private var pos = 0
        private var width = 0
        private var height = 0
        private var gct: IntArray? = null
        private var dispose = 0
        private var transparency = false
        private var transIndex = 0
        private var delayMs = 100

        private val block = ByteArray(256)
        private val prefix = ShortArray(4096)
        private val suffix = ByteArray(4096)
        private val pixelStack = ByteArray(4097)

        private fun read(): Int {
            if (pos >= data.size) return -1
            return data[pos++].toInt() and 0xFF
        }

        private fun readShort(): Int {
            val lo = read()
            val hi = read()
            if (lo < 0 || hi < 0) return 0
            return lo or (hi shl 8)
        }

        private fun readBlock(): Int {
            val count = read()
            if (count <= 0) return 0
            val n = min(count, data.size - pos)
            if (n > 0) {
                System.arraycopy(data, pos, block, 0, n)
                pos += n
            }
            return n
        }

        private fun skipSubBlocks() {
            while (readBlock() > 0) {
                // skip
            }
        }

        private fun readColorTable(count: Int): IntArray {
            val table = IntArray(count)
            for (i in 0 until count) {
                val r = read()
                val g = read()
                val b = read()
                if (r < 0 || g < 0 || b < 0) break
                table[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            return table
        }

        fun parse(maxFrames: Int): DecodedGif? {
            pos = 6
            width = readShort()
            height = readShort()
            if (width <= 0 || height <= 0 || width > 4096 || height > 4096) return null

            val packed = read()
            val hasGct = (packed and 0x80) != 0
            val gctSize = 2 shl (packed and 0x07)
            read() // bg index
            read() // pixel aspect
            if (hasGct) gct = readColorTable(gctSize)

            val totalPixels = width * height
            val canvas = IntArray(totalPixels)
            val prevCanvas = IntArray(totalPixels)
            val framesRaw = ArrayList<IntArray>()
            val delays = ArrayList<Int>()

            var lastDispose = 0
            var lastX = 0
            var lastY = 0
            var lastW = 0
            var lastH = 0
            var done = false

            while (!done && pos < data.size && framesRaw.size < 180) {
                val code = read()
                if (code < 0) break
                when (code) {
                    0x21 -> { // Extension
                        val label = read()
                        if (label == 0xF9) {
                            val blockSize = read()
                            if (blockSize == 4) {
                                val flags = read()
                                dispose = (flags and 0x1C) shr 2
                                transparency = (flags and 0x01) != 0
                                val rawDelay = readShort()
                                delayMs = if (rawDelay <= 1) 100 else rawDelay * 10
                                transIndex = read()
                                read() // block terminator
                            } else {
                                if (blockSize > 0) pos = min(data.size, pos + blockSize)
                                skipSubBlocks()
                            }
                        } else {
                            skipSubBlocks()
                        }
                    }

                    0x2C -> { // Image descriptor
                        val ix = readShort()
                        val iy = readShort()
                        val iw = readShort()
                        val ih = readShort()
                        val flags = read()
                        val hasLct = (flags and 0x80) != 0
                        val interlace = (flags and 0x40) != 0
                        val colorTable = if (hasLct) readColorTable(2 shl (flags and 0x07)) else gct
                        val pixels = decodeImageData(iw, ih)

                        if (colorTable != null && pixels != null) {
                            if (lastDispose == 2) {
                                for (row in 0 until lastH) {
                                    val y = lastY + row
                                    if (y in 0 until height) {
                                        val s = y * width + max(0, lastX)
                                        val e = y * width + min(width, lastX + lastW)
                                        if (e > s) Arrays.fill(canvas, s, e, 0)
                                    }
                                }
                            } else if (lastDispose == 3) {
                                System.arraycopy(prevCanvas, 0, canvas, 0, totalPixels)
                            }
                            if (dispose == 3) {
                                System.arraycopy(canvas, 0, prevCanvas, 0, totalPixels)
                            }

                            var pass = 1
                            var inc = 8
                            var iline = 0
                            for (i in 0 until ih) {
                                var line = i
                                if (interlace) {
                                    if (iline >= ih) {
                                        pass++
                                        when (pass) {
                                            2 -> iline = 4
                                            3 -> { iline = 2; inc = 4 }
                                            4 -> { iline = 1; inc = 2 }
                                        }
                                    }
                                    line = iline
                                    iline += inc
                                }
                                val y = iy + line
                                if (y in 0 until height) {
                                    val srcRow = i * iw
                                    val dstRow = y * width
                                    for (j in 0 until iw) {
                                        val x = ix + j
                                        if (x in 0 until width) {
                                            val cIdx = pixels[srcRow + j].toInt() and 0xFF
                                            if ((!transparency || cIdx != transIndex) && cIdx < colorTable.size) {
                                                canvas[dstRow + x] = colorTable[cIdx]
                                            }
                                        }
                                    }
                                }
                            }

                            framesRaw.add(canvas.copyOf())
                            delays.add(if (delayMs > 0) delayMs else 100)

                            lastDispose = dispose
                            lastX = ix
                            lastY = iy
                            lastW = iw
                            lastH = ih
                            dispose = 0
                            transparency = false
                            transIndex = 0
                            delayMs = 100
                        }
                    }

                    0x3B -> done = true
                }
            }

            if (framesRaw.isEmpty()) return null
            val total = framesRaw.size
            val outCount = min(total, max(1, maxFrames))
            val outFrames = Array(outCount) { i ->
                val srcIdx = if (outCount == total) i else floor(i.toDouble() * total / outCount).toInt()
                Bitmap.createBitmap(framesRaw[srcIdx], width, height, Bitmap.Config.ARGB_8888)
            }
            val totalDelay = delays.fold(0L) { acc, d -> acc + d }
            val avgDelay = max(50, (totalDelay / outCount).toInt())
            return DecodedGif(outFrames, avgDelay, width, height)
        }

        private fun decodeImageData(iw: Int, ih: Int): ByteArray? {
            val npix = iw * ih
            if (npix <= 0) {
                read()
                skipSubBlocks()
                return null
            }
            val out = ByteArray(npix)
            val dataSize = read()
            if (dataSize < 0 || dataSize > 11) {
                skipSubBlocks()
                return null
            }
            val clear = 1 shl dataSize
            val endOfInfo = clear + 1
            var available = clear + 2
            var oldCode = -1
            var codeSize = dataSize + 1
            var codeMask = (1 shl codeSize) - 1

            for (code in 0 until clear) {
                prefix[code] = 0
                suffix[code] = code.toByte()
            }

            var datum = 0
            var bits = 0
            var count = 0
            var first = 0
            var top = 0
            var bi = 0
            var pi = 0
            var exhausted = false

            while (pi < npix) {
                if (top == 0) {
                    if (bits < codeSize) {
                        if (count == 0) {
                            count = readBlock()
                            if (count <= 0) {
                                exhausted = true
                                break
                            }
                            bi = 0
                        }
                        datum += (block[bi].toInt() and 0xFF) shl bits
                        bits += 8
                        bi++
                        count--
                        continue
                    }
                    var code = datum and codeMask
                    datum = datum shr codeSize
                    bits -= codeSize
                    if (code > available || code == endOfInfo) break
                    if (code == clear) {
                        codeSize = dataSize + 1
                        codeMask = (1 shl codeSize) - 1
                        available = clear + 2
                        oldCode = -1
                        continue
                    }
                    if (oldCode == -1) {
                        pixelStack[top++] = suffix[code]
                        oldCode = code
                        first = code
                        continue
                    }
                    val inCode = code
                    if (code == available) {
                        pixelStack[top++] = first.toByte()
                        code = oldCode
                    }
                    while (code > clear && top < pixelStack.size - 1) {
                        pixelStack[top++] = suffix[code]
                        code = prefix[code].toInt() and 0xFFFF
                    }
                    first = suffix[code].toInt() and 0xFF
                    pixelStack[top++] = first.toByte()
                    if (available < 4096) {
                        prefix[available] = oldCode.toShort()
                        suffix[available] = first.toByte()
                        available++
                        if ((available and codeMask) == 0 && available < 4096) {
                            codeSize++
                            codeMask += available
                        }
                    }
                    oldCode = inCode
                }
                top--
                out[pi++] = pixelStack[top]
            }
            if (!exhausted) skipSubBlocks()
            return out
        }
    }
}
