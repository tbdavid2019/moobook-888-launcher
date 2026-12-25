// molauncher contributors: pixel-aligned Code 39 (TW e-Invoice mobile carrier), Code 128, and ISO/IEC 18004 QR Code encoder for 300dpi E-Ink.
// Adapted from thomson1973/eink-board (MIT License). SPDX-License-Identifier: AGPL-3.0-or-later
package com.saranomy.nolauncher

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class StandbyBarcodeType(val id: String, val label: String) {
    NONE("none", "不顯示"),
    TW_CARRIER("tw_carrier", "台灣手機載具 (Code 39)"),
    CODE128("code128", "通用條碼 (Code 128)"),
    QR_CODE("qr", "QR Code");

    companion object {
        fun resolve(id: String?): StandbyBarcodeType =
            entries.firstOrNull { it.id == id } ?: NONE
    }
}

data class EncodedBarcode1D(
    val symbology: String,
    val bars: List<Pair<Int, Int>>,
    val symbolModules: Int,
    val quietModules: Int
)

data class EncodedQrMatrix(
    val version: Int,
    val size: Int,
    val quietModules: Int,
    val modules: ByteArray
) {
    fun isDark(r: Int, c: Int): Boolean = modules[r * size + c].toInt() == 1
}

object EinkBarcodeEngine {
    private val CODE39_PATTERNS = mapOf(
        '0' to "nnnwwnwnn", '1' to "wnnwnnnnw", '2' to "nnwwnnnnw", '3' to "wnwwnnnnn",
        '4' to "nnnwwnnnw", '5' to "wnnwwnnnn", '6' to "nnwwwnnnn", '7' to "nnnwnnwnw",
        '8' to "wnnwnnwnn", '9' to "nnwwnnwnn",
        'A' to "wnnnnwnnw", 'B' to "nnwnnwnnw", 'C' to "wnwnnwnnn", 'D' to "nnnnwwnnw",
        'E' to "wnnnwwnnn", 'F' to "nnwnwwnnn", 'G' to "nnnnnwwnw", 'H' to "wnnnnwwnn",
        'I' to "nnwnnwwnn", 'J' to "nnnnwwwnn", 'K' to "wnnnnnnww", 'L' to "nnwnnnnww",
        'M' to "wnwnnnnwn", 'N' to "nnnnwnnww", 'O' to "wnnnwnnwn", 'P' to "nnwnwnnwn",
        'Q' to "nnnnnnwww", 'R' to "wnnnnnwwn", 'S' to "nnwnnnwwn", 'T' to "nnnnwnwwn",
        'U' to "wwnnnnnnw", 'V' to "nwwnnnnnw", 'W' to "wwwnnnnnn", 'X' to "nwnnwnnnw",
        'Y' to "wwnnwnnnn", 'Z' to "nwwnwnnnn",
        '-' to "nwnnnnwnw", '.' to "wwnnnnwnn", ' ' to "nwwnnnwnn", '$' to "nwnwnwnnn",
        '/' to "nwnwnnnwn", '+' to "nwnnnwnwn", '%' to "nnnwnwnwn", '*' to "nwnnwnwnn"
    )

    private val CODE128_PATTERNS = arrayOf(
        "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213",
        "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132",
        "221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211",
        "212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
        "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331",
        "231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111",
        "314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
        "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
        "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
        "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141",
        "114131", "311141", "411131", "211412", "211214", "211232", "2331112"
    )

    fun normalizeTwCarrier(raw: String): String =
        raw.trim().replace(Regex("\\s+"), "").uppercase()

    fun validateTwCarrier(raw: String): String? {
        val norm = normalizeTwCarrier(raw)
        if (!Regex("^/[0-9A-Z.\\-+]{7}$").matches(norm)) return null
        return norm
    }

    fun encodeCode39(raw: String, wideRatio: Int = 3): EncodedBarcode1D? {
        val norm = raw.trim().uppercase()
        if (norm.isEmpty()) return null
        for (ch in norm) {
            if (ch !in CODE39_PATTERNS || ch == '*') return null
        }
        val full = "*$norm*"
        val runs = mutableListOf<Int>()
        for (i in full.indices) {
            if (i > 0) runs += 1
            val pat = CODE39_PATTERNS[full[i]] ?: return null
            for (c in pat) {
                runs += if (c == 'w') wideRatio else 1
            }
        }
        val bars = mutableListOf<Pair<Int, Int>>()
        var x = 0
        for (idx in runs.indices) {
            val w = runs[idx]
            if (idx % 2 == 0) bars += (x to w)
            x += w
        }
        return EncodedBarcode1D("code39", bars, x, quietModules = 10)
    }

    fun encodeCode128(raw: String): EncodedBarcode1D? {
        val payload = raw.trim()
        if (payload.isEmpty()) return null
        for (ch in payload) {
            if (ch.code !in 32..126) return null
        }
        fun leadingDigits(start: Int): Int {
            var cnt = 0
            while (start + cnt < payload.length && payload[start + cnt] in '0'..'9') cnt++
            return cnt
        }

        val values = mutableListOf<Int>()
        val firstDigits = leadingDigits(0)
        var modeC = firstDigits >= 4 && (firstDigits == payload.length && firstDigits % 2 == 0 || firstDigits >= 4)
        values += if (modeC) 105 else 104

        var idx = 0
        while (idx < payload.length) {
            if (modeC) {
                val digits = leadingDigits(idx)
                if (digits >= 2) {
                    values += payload.substring(idx, idx + 2).toInt()
                    idx += 2
                } else {
                    modeC = false
                    values += 100
                }
            } else {
                val digits = leadingDigits(idx)
                val switchC = digits >= 6 || (digits >= 4 && digits % 2 == 0 && idx + digits == payload.length)
                if (switchC) {
                    modeC = true
                    values += 99
                } else {
                    values += payload[idx].code - 32
                    idx++
                }
            }
        }
        var checksum = values[0]
        for (i in 1 until values.size) {
            checksum += values[i] * i
        }
        values += checksum % 103
        values += 106

        val runs = mutableListOf<Int>()
        for (v in values) {
            val pat = CODE128_PATTERNS[v]
            for (ch in pat) runs += (ch - '0')
        }
        val bars = mutableListOf<Pair<Int, Int>>()
        var x = 0
        for (i in runs.indices) {
            val w = runs[i]
            if (i % 2 == 0) bars += (x to w)
            x += w
        }
        return EncodedBarcode1D("code128", bars, x, quietModules = 10)
    }

    // ── ISO/IEC 18004 QR Code (Byte mode, Versions 1..8, EC-M) ──────────────
    private data class QrBlockGroup(val count: Int, val dataCodewords: Int)
    private data class QrVerSpec(
        val version: Int,
        val align: IntArray,
        val ecPerBlock: Int,
        val groups: List<QrBlockGroup>
    )

    private val QR_M_SPECS = listOf(
        QrVerSpec(1, intArrayOf(), 10, listOf(QrBlockGroup(1, 16))),
        QrVerSpec(2, intArrayOf(6, 18), 16, listOf(QrBlockGroup(1, 28))),
        QrVerSpec(3, intArrayOf(6, 22), 26, listOf(QrBlockGroup(1, 44))),
        QrVerSpec(4, intArrayOf(6, 26), 18, listOf(QrBlockGroup(2, 32))),
        QrVerSpec(5, intArrayOf(6, 30), 24, listOf(QrBlockGroup(2, 43))),
        QrVerSpec(6, intArrayOf(6, 34), 16, listOf(QrBlockGroup(4, 27))),
        QrVerSpec(7, intArrayOf(6, 22, 38), 18, listOf(QrBlockGroup(4, 31))),
        QrVerSpec(8, intArrayOf(6, 24, 42), 22, listOf(QrBlockGroup(2, 38), QrBlockGroup(2, 39)))
    )

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11d
        }
        for (i in 255 until 512) GF_EXP[i] = GF_EXP[i - 255]
    }

    private fun gfMul(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else GF_EXP[GF_LOG[a] + GF_LOG[b]]

    private fun computeRsRemainder(data: ByteArray, ecLen: Int): ByteArray {
        var poly = intArrayOf(1)
        for (i in 0 until ecLen) {
            val next = IntArray(poly.size + 1)
            val factor = GF_EXP[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], factor)
            }
            poly = next
        }
        val rem = IntArray(ecLen)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecLen - 1)
            rem[ecLen - 1] = 0
            if (factor != 0) {
                for (j in 0 until ecLen) {
                    rem[j] = rem[j] xor gfMul(poly[j + 1], factor)
                }
            }
        }
        return ByteArray(ecLen) { rem[it].toByte() }
    }

    fun encodeQrCode(text: String): EncodedQrMatrix? {
        val payload = text.trim().toByteArray(Charsets.UTF_8)
        if (payload.isEmpty()) return null
        val spec = QR_M_SPECS.firstOrNull { ver ->
            val cap = ver.groups.sumOf { it.count * it.dataCodewords }
            val maxBytes = (cap * 8 - 12) / 8
            payload.size <= maxBytes
        } ?: return null

        val dataCap = spec.groups.sumOf { it.count * it.dataCodewords }
        val bits = ArrayList<Int>(dataCap * 8)
        fun push(value: Int, len: Int) {
            for (i in len - 1 downTo 0) bits += ((value ushr i) and 1)
        }
        push(0b0100, 4)
        push(payload.size, 8)
        for (b in payload) push(b.toInt() and 0xFF, 8)
        val termLen = min(4, dataCap * 8 - bits.size)
        push(0, termLen)
        while (bits.size % 8 != 0) bits += 0

        val dataBytes = ByteArray(dataCap)
        val byteCount = bits.size / 8
        for (i in 0 until byteCount) {
            var v = 0
            for (j in 0 until 8) v = (v shl 1) or bits[i * 8 + j]
            dataBytes[i] = v.toByte()
        }
        var padIdx = 0
        for (i in byteCount until dataCap) {
            dataBytes[i] = (if (padIdx % 2 == 0) 0xEC else 0x11).toByte()
            padIdx++
        }

        val dataBlocks = mutableListOf<ByteArray>()
        val ecBlocks = mutableListOf<ByteArray>()
        var off = 0
        var maxDataLen = 0
        for (g in spec.groups) {
            repeat(g.count) {
                val slice = dataBytes.copyOfRange(off, off + g.dataCodewords)
                off += g.dataCodewords
                dataBlocks += slice
                ecBlocks += computeRsRemainder(slice, spec.ecPerBlock)
                maxDataLen = max(maxDataLen, g.dataCodewords)
            }
        }
        val full = ByteArray(dataCap + ecBlocks.size * spec.ecPerBlock)
        var pos = 0
        for (i in 0 until maxDataLen) {
            for (blk in dataBlocks) if (i < blk.size) full[pos++] = blk[i]
        }
        for (i in 0 until spec.ecPerBlock) {
            for (ec in ecBlocks) full[pos++] = ec[i]
        }

        val size = 17 + spec.version * 4
        val base = ByteArray(size * size)
        val isFunc = BooleanArray(size * size)
        fun setFunc(r: Int, c: Int, dark: Boolean) {
            isFunc[r * size + c] = true
            base[r * size + c] = if (dark) 1 else 0
        }
        fun drawFinder(top: Int, left: Int) {
            for (dr in -1..7) for (dc in -1..7) {
                val r = top + dr
                val c = left + dc
                if (r !in 0 until size || c !in 0 until size) continue
                val dist = max(abs(dr - 3), abs(dc - 3))
                setFunc(r, c, dist != 2 && dist != 4)
            }
        }
        drawFinder(0, 0)
        drawFinder(0, size - 7)
        drawFinder(size - 7, 0)

        for (i in 8 until size - 8) {
            val d = i % 2 == 0
            setFunc(6, i, d)
            setFunc(i, 6, d)
        }
        for (i in spec.align.indices) for (j in spec.align.indices) {
            val isCorner = (i == 0 && j == 0) || (i == 0 && j == spec.align.lastIndex) || (i == spec.align.lastIndex && j == 0)
            if (isCorner) continue
            val cr = spec.align[i]
            val cc = spec.align[j]
            for (dr in -2..2) for (dc in -2..2) {
                val dist = max(abs(dr), abs(dc))
                setFunc(cr + dr, cc + dc, dist != 1)
            }
        }
        for (i in 0..8) {
            if (i != 6) {
                setFunc(8, i, false)
                setFunc(i, 8, false)
            }
        }
        for (i in 0 until 8) {
            setFunc(8, size - 1 - i, false)
            if (i < 7) setFunc(size - 1 - i, 8, false)
        }
        setFunc(size - 8, 8, true)

        if (spec.version >= 7) {
            var rem = spec.version shl 12
            for (i in 5 downTo 0) {
                if (((rem ushr (i + 12)) and 1) != 0) rem = rem xor (0x1f25 shl i)
            }
            val vBits = (spec.version shl 12) or rem
            for (i in 0 until 18) {
                val bit = ((vBits ushr i) and 1) == 1
                val a = size - 11 + (i % 3)
                val b = i / 3
                setFunc(a, b, bit)
                setFunc(b, a, bit)
            }
        }

        var bitIdx = 0
        val totalBits = full.size * 8
        var upward = true
        var rightCol = size - 1
        while (rightCol >= 1) {
            if (rightCol == 6) rightCol = 5
            for (step in 0 until size) {
                val r = if (upward) size - 1 - step else step
                for (dc in 0..1) {
                    val c = rightCol - dc
                    val idx = r * size + c
                    if (isFunc[idx]) continue
                    val dark = if (bitIdx < totalBits) {
                        ((full[bitIdx ushr 3].toInt() and 0xFF) ushr (7 - (bitIdx and 7))) and 1
                    } else 0
                    bitIdx++
                    base[idx] = dark.toByte()
                }
            }
            upward = !upward
            rightCol -= 2
        }

        fun formatBits(mask: Int): Int {
            val d = (0b00 shl 3) or (mask and 0x07) // EC-M = 00
            var rem = d shl 10
            for (i in 4 downTo 0) {
                if (((rem ushr (i + 10)) and 1) != 0) rem = rem xor (0x537 shl i)
            }
            return ((d shl 10) or rem) xor 0x5412
        }

        fun writeFormat(grid: ByteArray, mask: Int) {
            val fb = formatBits(mask)
            val cols1 = intArrayOf(0, 1, 2, 3, 4, 5, 7, 8)
            for (i in cols1.indices) grid[8 * size + cols1[i]] = ((fb ushr (14 - i)) and 1).toByte()
            val rows1 = intArrayOf(7, 5, 4, 3, 2, 1, 0)
            for (i in rows1.indices) grid[rows1[i] * size + 8] = ((fb ushr (6 - i)) and 1).toByte()
            for (i in 0 until 7) grid[(size - 1 - i) * size + 8] = ((fb ushr (14 - i)) and 1).toByte()
            for (i in 0 until 8) grid[8 * size + (size - 8 + i)] = ((fb ushr (7 - i)) and 1).toByte()
        }

        fun maskCond(mask: Int, r: Int, c: Int): Boolean = when (mask) {
            0 -> (r + c) % 2 == 0
            1 -> r % 2 == 0
            2 -> c % 3 == 0
            3 -> (r + c) % 3 == 0
            4 -> (floor(r / 2.0).toInt() + floor(c / 3.0).toInt()) % 2 == 0
            5 -> ((r * c) % 2) + ((r * c) % 3) == 0
            6 -> (((r * c) % 2) + ((r * c) % 3)) % 2 == 0
            else -> (((r + c) % 2) + ((r * c) % 3)) % 2 == 0
        }

        fun penalty(grid: ByteArray): Int {
            var pen = 0
            fun at(r: Int, c: Int) = grid[r * size + c].toInt()
            for (r in 0 until size) {
                var rc = at(r, 0)
                var rl = 1
                for (c in 1 until size) {
                    val v = at(r, c)
                    if (v == rc) rl++ else {
                        if (rl >= 5) pen += 3 + (rl - 5)
                        rc = v; rl = 1
                    }
                }
                if (rl >= 5) pen += 3 + (rl - 5)
            }
            for (c in 0 until size) {
                var rc = at(0, c)
                var rl = 1
                for (r in 1 until size) {
                    val v = at(r, c)
                    if (v == rc) rl++ else {
                        if (rl >= 5) pen += 3 + (rl - 5)
                        rc = v; rl = 1
                    }
                }
                if (rl >= 5) pen += 3 + (rl - 5)
            }
            for (r in 0 until size - 1) for (c in 0 until size - 1) {
                val v = at(r, c)
                if (v == at(r, c + 1) && v == at(r + 1, c) && v == at(r + 1, c + 1)) pen += 3
            }
            var dark = 0
            for (v in grid) if (v.toInt() == 1) dark++
            val pct = (dark * 100.0) / (size * size)
            pen += (abs(pct - 50.0) / 5.0).toInt() * 10
            return pen
        }

        var bestPen = Int.MAX_VALUE
        var bestGrid = base
        for (mask in 0..7) {
            val cand = base.copyOf()
            for (r in 0 until size) for (c in 0 until size) {
                val idx = r * size + c
                if (!isFunc[idx] && maskCond(mask, r, c)) {
                    cand[idx] = (cand[idx].toInt() xor 1).toByte()
                }
            }
            writeFormat(cand, mask)
            val p = penalty(cand)
            if (p < bestPen) {
                bestPen = p
                bestGrid = cand
            }
        }
        return EncodedQrMatrix(spec.version, size, quietModules = 4, modules = bestGrid)
    }

    /**
     * Draws a crisp integer-pixel-snapped 1D barcode (Code 39 or Code 128) centered horizontally
     * inside `[left, left + maxWidth]` at `top`, returning the bottom Y coordinate drawn.
     */
    fun draw1DBarcodeOnCanvas(
        canvas: Canvas,
        type: StandbyBarcodeType,
        rawValue: String,
        left: Float,
        top: Float,
        maxWidth: Float,
        barHeightPx: Float,
        labelTypeface: Typeface
    ): Float {
        val encoded = when (type) {
            StandbyBarcodeType.TW_CARRIER -> {
                val valid = validateTwCarrier(rawValue) ?: return top
                encodeCode39(valid)
            }
            StandbyBarcodeType.CODE128 -> encodeCode128(rawValue)
            else -> null
        } ?: return top
        val display = if (type == StandbyBarcodeType.TW_CARRIER) normalizeTwCarrier(rawValue) else rawValue.trim()
        val totalModules = encoded.symbolModules + encoded.quietModules * 2
        val unitPx = (maxWidth.toInt() / totalModules).coerceIn(2, 6)
        val totalW = totalModules * unitPx
        if (totalW > maxWidth.toInt() || unitPx < 2) return top

        val startX = (left + (maxWidth - totalW) / 2f).roundToInt().toFloat()
        val barsX = startX + encoded.quietModules * unitPx
        val bgPaint = Paint().apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            isAntiAlias = false
        }
        val barPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
        }
        val labelH = 38f
        canvas.drawRect(startX, top, startX + totalW, top + barHeightPx + labelH, bgPaint)
        for ((bx, bw) in encoded.bars) {
            val l = barsX + bx * unitPx
            canvas.drawRect(l, top + 4f, l + bw * unitPx, top + barHeightPx, barPaint)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = labelTypeface
            textSize = 28f
        }
        val tw = textPaint.measureText(display)
        canvas.drawText(display, startX + (totalW - tw) / 2f, top + barHeightPx + 30f, textPaint)
        return top + barHeightPx + labelH
    }

    /**
     * Draws an integer-pixel-snapped ISO/IEC 18004 QR Code with 4-module white quiet zone.
     */
    fun drawQrOnCanvas(
        canvas: Canvas,
        content: String,
        left: Float,
        top: Float,
        targetBoxPx: Float
    ): Float {
        val qr = encodeQrCode(content) ?: return top
        val totalModules = qr.size + qr.quietModules * 2
        val unitPx = (targetBoxPx.toInt() / totalModules).coerceAtLeast(3)
        val boxPx = (totalModules * unitPx).toFloat()
        val originX = left.roundToInt().toFloat()
        val originY = top.roundToInt().toFloat()
        val bgPaint = Paint().apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            isAntiAlias = false
        }
        val fgPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
        }
        canvas.drawRect(originX, originY, originX + boxPx, originY + boxPx, bgPaint)
        val matX = originX + qr.quietModules * unitPx
        val matY = originY + qr.quietModules * unitPx
        for (r in 0 until qr.size) {
            for (c in 0 until qr.size) {
                if (qr.isDark(r, c)) {
                    val px = matX + c * unitPx
                    val py = matY + r * unitPx
                    canvas.drawRect(px, py, px + unitPx, py + unitPx, fgPaint)
                }
            }
        }
        return originY + boxPx
    }
}
