package com.qmgrjx.ledger.core.capture.bill

import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Dependency-free reader for legacy Excel `.xls` files: an OLE2/CFB compound file holding a
 * BIFF8 `Workbook` stream.
 *
 * Scope is deliberately narrow: it returns the first worksheet as a rectangular string grid and
 * nothing else. No formatting, no dates, no formulas beyond their cached results.
 *
 * Both containers are parsed here rather than delegated, because `core:capture` must stay free of
 * Android framework classes (it runs in plain JVM unit tests) and must not pull in a third-party
 * spreadsheet library.
 */
object Biff8Reader {

    private val CFB_MAGIC = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte(),
    )

    /** True when [bytes] starts with the OLE2/CFB magic. Never throws. */
    fun isBiff8(bytes: ByteArray): Boolean {
        if (bytes.size < CFB_MAGIC.size) return false
        for (i in CFB_MAGIC.indices) {
            if (bytes[i] != CFB_MAGIC[i]) return false
        }
        return true
    }

    /**
     * Reads the first worksheet of the `Workbook` stream as `List<List<String>>`.
     *
     * Every row is padded to the sheet's maximum column count; every cell is either its literal
     * text, a plain decimal rendering of a number, `TRUE`/`FALSE`, or `""` when empty.
     *
     * @throws IllegalArgumentException if the bytes are not a BIFF8 `.xls`, if the workbook stream
     *   is missing, or if the container/record stream is corrupt.
     */
    fun readFirstSheet(bytes: ByteArray): List<List<String>> {
        if (!isBiff8(bytes)) {
            throw IllegalArgumentException("not an OLE2/CFB file (bad magic)")
        }
        try {
            val cfb = Cfb(bytes)
            val stream = cfb.findStream("Workbook")
                ?: throw IllegalArgumentException("no 'Workbook' stream in compound file")
            return readWorkbook(stream)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("corrupt BIFF8 workbook: ${e.message}", e)
        }
    }

    // ---------------------------------------------------------------------------------------
    // BIFF8 records
    // ---------------------------------------------------------------------------------------

    private const val REC_BOF = 0x0809
    private const val REC_EOF = 0x000A
    private const val REC_CONTINUE = 0x003C
    private const val REC_BOUNDSHEET = 0x0085
    private const val REC_SST = 0x00FC
    private const val REC_LABELSST = 0x00FD
    private const val REC_LABEL = 0x0204
    private const val REC_NUMBER = 0x0203
    private const val REC_RK = 0x027E
    private const val REC_MULRK = 0x00BD
    private const val REC_MULBLANK = 0x00BE
    private const val REC_BLANK = 0x0201
    private const val REC_BOOLERR = 0x0205
    private const val REC_FORMULA = 0x0006
    private const val REC_STRING = 0x0207
    private const val REC_DIMENSION = 0x0200

    private fun readWorkbook(stream: ByteArray): List<List<String>> {
        if (stream.size < 4) throw IllegalArgumentException("workbook stream truncated")

        var pos = 0
        var sstSegments: MutableList<ByteArray>? = null
        var inSst = false
        val sheetOffsets = ArrayList<Long>()

        while (pos + 4 <= stream.size) {
            val id = u16(stream, pos)
            val len = u16(stream, pos + 2)
            val body = pos + 4
            if (body + len > stream.size) {
                throw IllegalArgumentException("record 0x${id.toString(16)} at $pos overruns stream")
            }
            if (id == REC_BOF && pos != 0) break // worksheet substreams start here
            when (id) {
                REC_SST -> {
                    sstSegments = mutableListOf(stream.copyOfRange(body, body + len))
                    inSst = true
                }

                REC_CONTINUE -> {
                    if (inSst) sstSegments!!.add(stream.copyOfRange(body, body + len))
                }

                REC_BOUNDSHEET -> {
                    if (len >= 4) sheetOffsets.add(u32(stream, body))
                    inSst = false
                }

                else -> inSst = false
            }
            pos = body + len
        }

        val shared = sstSegments?.let { parseSst(it) } ?: emptyList()
        val sheetStart = firstSheetOffset(stream, sheetOffsets)

        return readSheet(stream, sheetStart, shared)
    }

    private fun firstSheetOffset(stream: ByteArray, boundsheets: List<Long>): Int {
        boundsheets.firstOrNull()?.let { off ->
            if (off in 0 until stream.size) return off.toInt()
        }
        // No usable BOUNDSHEET: fall back to the first worksheet BOF after the globals.
        var pos = 0
        var first = true
        while (pos + 4 <= stream.size) {
            val id = u16(stream, pos)
            val len = u16(stream, pos + 2)
            val body = pos + 4
            if (body + len > stream.size) break
            if (id == REC_BOF && !first) {
                val dt = if (len >= 4) u16(stream, body + 2) else 0
                if (dt == 0x0010) return pos
            }
            if (id == REC_BOF) first = false
            pos = body + len
        }
        throw IllegalArgumentException("workbook has no worksheet")
    }

    private fun readSheet(
        stream: ByteArray,
        start: Int,
        shared: List<String>,
    ): List<List<String>> {
        val cells = HashMap<Int, HashMap<Int, String>>()
        var maxRow = -1
        var maxCol = -1

        fun put(row: Int, col: Int, value: String) {
            if (row < 0 || col < 0) return
            cells.getOrPut(row) { HashMap() }[col] = value
            if (row > maxRow) maxRow = row
            if (col > maxCol) maxCol = col
        }

        var pendingRow = -1
        var pendingCol = -1

        var pos = start
        var first = true
        while (pos + 4 <= stream.size) {
            val id = u16(stream, pos)
            val len = u16(stream, pos + 2)
            val body = pos + 4
            if (body + len > stream.size) {
                throw IllegalArgumentException("record 0x${id.toString(16)} at $pos overruns stream")
            }
            var next = body + len

            when (id) {
                REC_BOF -> {
                    if (!first) return buildGrid(cells, maxRow, maxCol) // sheet ended without EOF
                }

                REC_EOF -> {
                    if (!first) return buildGrid(cells, maxRow, maxCol)
                }

                REC_DIMENSION -> {
                    if (len >= 12) {
                        val lastRow = u32(stream, body + 4).toInt()
                        val lastCol = u16(stream, body + 10)
                        if (lastRow in 1..0xFFFFF && lastRow - 1 > maxRow) maxRow = lastRow - 1
                        if (lastCol in 1..0x4000 && lastCol - 1 > maxCol) maxCol = lastCol - 1
                    }
                }

                REC_LABELSST -> {
                    if (len >= 10) {
                        val isst = u32(stream, body + 6)
                        val text = shared.getOrNull(isst.toInt())
                            ?: throw IllegalArgumentException("LABELSST index $isst out of range (${shared.size})")
                        put(u16(stream, body), u16(stream, body + 2), text)
                    }
                }

                REC_LABEL -> {
                    if (len >= 6) {
                        val row = u16(stream, body)
                        val col = u16(stream, body + 2)
                        val segments = mutableListOf(stream.copyOfRange(body + 6, body + len))
                        while (next + 4 <= stream.size && u16(stream, next) == REC_CONTINUE) {
                            val clen = u16(stream, next + 2)
                            if (next + 4 + clen > stream.size) break
                            segments.add(stream.copyOfRange(next + 4, next + 4 + clen))
                            next += 4 + clen
                        }
                        put(row, col, SegReader(segments).unicodeString16())
                    }
                }

                REC_STRING -> {
                    if (pendingRow >= 0) {
                        val segments = mutableListOf(stream.copyOfRange(body, body + len))
                        while (next + 4 <= stream.size && u16(stream, next) == REC_CONTINUE) {
                            val clen = u16(stream, next + 2)
                            if (next + 4 + clen > stream.size) break
                            segments.add(stream.copyOfRange(next + 4, next + 4 + clen))
                            next += 4 + clen
                        }
                        put(pendingRow, pendingCol, SegReader(segments).unicodeString16())
                        pendingRow = -1
                        pendingCol = -1
                    }
                }

                REC_NUMBER -> {
                    if (len >= 14) {
                        val value = Double.fromBits(i64(stream, body + 6))
                        put(u16(stream, body), u16(stream, body + 2), formatNumber(value))
                    }
                }

                REC_RK -> {
                    if (len >= 10) {
                        val value = decodeRk(i32(stream, body + 6))
                        put(u16(stream, body), u16(stream, body + 2), formatNumber(value))
                    }
                }

                REC_MULRK -> {
                    if (len >= 6) {
                        val row = u16(stream, body)
                        val colFirst = u16(stream, body + 2)
                        val count = (len - 6) / 6
                        var p = body + 4
                        for (i in 0 until count) {
                            val rk = i32(stream, p + 2)
                            put(row, colFirst + i, formatNumber(decodeRk(rk)))
                            p += 6
                        }
                    }
                }

                REC_BLANK -> {
                    if (len >= 6) {
                        put(u16(stream, body), u16(stream, body + 2), "")
                    }
                }

                REC_MULBLANK -> {
                    if (len >= 6) {
                        val row = u16(stream, body)
                        val colFirst = u16(stream, body + 2)
                        val count = (len - 6) / 2
                        for (i in 0 until count) put(row, colFirst + i, "")
                    }
                }

                REC_BOOLERR -> {
                    if (len >= 8) {
                        val row = u16(stream, body)
                        val col = u16(stream, body + 2)
                        val raw = stream[body + 6].toInt() and 0xFF
                        val isError = stream[body + 7].toInt() != 0
                        put(row, col, if (isError || raw == 0) "FALSE" else "TRUE")
                    }
                }

                REC_FORMULA -> {
                    if (len >= 14) {
                        val row = u16(stream, body)
                        val col = u16(stream, body + 2)
                        val marker0 = stream[body + 6].toInt() and 0xFF
                        val marker1 = stream[body + 7].toInt() and 0xFF
                        if (marker0 == 0xFF && marker1 == 0xFF) {
                            // Not a number: byte 8 selects string / boolean / error / blank.
                            when (stream[body + 8].toInt() and 0xFF) {
                                0 -> { // cached string follows in a STRING record
                                    pendingRow = row
                                    pendingCol = col
                                }
                                1 -> put(row, col, if (stream[body + 9].toInt() != 0) "TRUE" else "FALSE")
                                else -> put(row, col, "")
                            }
                        } else {
                            put(row, col, formatNumber(Double.fromBits(i64(stream, body + 6))))
                        }
                    }
                }
            }

            first = false
            pos = next
        }

        return buildGrid(cells, maxRow, maxCol)
    }

    private fun buildGrid(
        cells: Map<Int, Map<Int, String>>,
        maxRow: Int,
        maxCol: Int,
    ): List<List<String>> {
        if (maxRow < 0 || maxCol < 0) return emptyList()
        val rows = ArrayList<List<String>>(maxRow + 1)
        for (r in 0..maxRow) {
            val row = cells[r]
            val out = ArrayList<String>(maxCol + 1)
            for (c in 0..maxCol) out.add(row?.get(c) ?: "")
            rows.add(out)
        }
        return rows
    }

    // ---------------------------------------------------------------------------------------
    // SST
    // ---------------------------------------------------------------------------------------

    /**
     * Parses the shared string table spread over the SST record and its CONTINUE records.
     *
     * A string's character data may end in one record and continue in the next; the continuation
     * restarts with an option byte, so the second half may be wide while the first was compressed.
     * That is why the segments stay separate and [SegReader] reads across them instead of joining
     * the bytes first.
     */
    private fun parseSst(segments: List<ByteArray>): List<String> {
        val reader = SegReader(segments)
        reader.int() // cstTotal: count including duplicates, unused
        val unique = reader.int()
        if (unique < 0 || unique > 2_000_000) {
            throw IllegalArgumentException("implausible SST unique string count $unique")
        }
        val out = ArrayList<String>(unique)
        for (i in 0 until unique) {
            out.add(reader.unicodeString16())
        }
        return out
    }

    /**
     * Cursor over one logical byte sequence split into record bodies.
     *
     * Header fields advance silently; a run of characters that runs off the end of a segment pulls
     * the next segment and consumes its leading option byte, which may flip the character width.
     */
    private class SegReader(private val segs: List<ByteArray>) {
        private var seg = 0
        private var pos = 0
        private var carry = -1 // high byte of a wide char split across a record boundary

        private fun hasData(): Boolean = seg < segs.size && pos < segs[seg].size

        private fun advance(): Boolean {
            while (seg < segs.size && pos >= segs[seg].size) {
                seg++
                pos = 0
            }
            return seg < segs.size
        }

        fun byte(): Int {
            if (!advance()) throw IllegalArgumentException("unexpected end of SST data")
            return segs[seg][pos++].toInt() and 0xFF
        }

        fun ushort(): Int = byte() or (byte() shl 8)

        fun int(): Int = ushort() or (ushort() shl 16)

        fun skip(count: Int) {
            var left = count
            while (left > 0) {
                if (!hasData()) {
                    if (!advance()) throw IllegalArgumentException("unexpected end of SST data")
                }
                val take = minOf(left, segs[seg].size - pos)
                pos += take
                left -= take
            }
        }

        /** BIFF8 `XLUnicodeString`: 16-bit `cch` + option byte + characters (+ rich/ext data). */
        fun unicodeString16(): String {
            val cch = ushort()
            return unicodeStringBody(cch)
        }

        private fun unicodeStringBody(cch: Int): String {
            if (cch < 0) throw IllegalArgumentException("negative string length")
            var flags = byte()
            var wide = flags and 0x01 != 0
            val runs = if (flags and 0x08 != 0) ushort() else 0
            val ext = if (flags and 0x04 != 0) int() else 0

            val sb = StringBuilder(cch)
            var left = cch
            while (left > 0) {
                if (!hasData()) {
                    if (!advance()) {
                        if (carry >= 0) { sb.append((carry.toChar())) ; carry = -1 }
                        throw IllegalArgumentException("string of $cch chars truncated")
                    }
                    // Continuation of character data: the record restarts with an option byte.
                    flags = segs[seg][pos++].toInt() and 0xFF
                    wide = flags and 0x01 != 0
                }
                val segBytes = segs[seg]
                if (wide) {
                    if (carry < 0) {
                        if (segBytes.size - pos < 2) {
                            carry = segBytes[pos].toInt() and 0xFF
                            pos = segBytes.size
                            continue
                        }
                        val lo = segBytes[pos].toInt() and 0xFF
                        val hi = segBytes[pos + 1].toInt() and 0xFF
                        sb.append((lo or (hi shl 8)).toChar())
                        pos += 2
                    } else {
                        val hi = segBytes[pos].toInt() and 0xFF
                        sb.append((carry or (hi shl 8)).toChar())
                        carry = -1
                        pos += 1
                    }
                } else {
                    if (carry >= 0) {
                        sb.append(carry.toChar())
                        carry = -1
                    }
                    sb.append((segBytes[pos].toInt() and 0xFF).toChar())
                    pos += 1
                }
                left--
            }
            if (runs > 0) skip(runs * 4)
            if (ext > 0) skip(ext)
            return sb.toString()
        }
    }

    // ---------------------------------------------------------------------------------------
    // Doubles
    // ---------------------------------------------------------------------------------------

    /**
     * Decodes a BIFF `RkNumber`: the top 30 bits are either a signed integer or the top 30 bits of
     * an IEEE-754 double, and bit 0 asks for a division by 100 (MS-XLS 2.5.174).
     */
    internal fun decodeRk(raw: Int): Double {
        val divided = raw and 0x01 != 0
        val isInt = raw and 0x02 != 0
        val value = if (isInt) {
            (raw shr 2).toDouble()
        } else {
            Double.fromBits((raw.toLong() and 0xFFFFFFFCL) shl 32)
        }
        return if (divided) value / 100.0 else value
    }

    /**
     * Renders a cell value without scientific notation, thousands separators or trailing zeros:
     * `1234.0` becomes `1234`, `0.1 + 0.2` becomes `0.3`.
     *
     * Negative zero keeps its sign (`-0`). The bill export contains 34 rows whose amount is exactly
     * `-0.0` — the zero-priced `还款利息` placeholders — and the importer distinguishes them from a
     * plain zero, so the grid must not quietly normalise the sign away.
     */
    internal fun formatNumber(value: Double): String {
        if (value.isNaN()) return ""
        if (value.isInfinite()) return if (value > 0) "Infinity" else "-Infinity"
        if (value == 0.0) return if (java.lang.Double.doubleToRawLongBits(value) < 0) "-0" else "0"
        if (value == Math.floor(value) && abs(value) < 1e15) {
            return value.toLong().toString()
        }
        return BigDecimal(value)
            .round(MathContext(15, RoundingMode.HALF_UP))
            .stripTrailingZeros()
            .toPlainString()
    }

    // ---------------------------------------------------------------------------------------
    // Primitive reads
    // ---------------------------------------------------------------------------------------

    private fun u16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun u32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xFF) or
            ((b[off + 1].toLong() and 0xFF) shl 8) or
            ((b[off + 2].toLong() and 0xFF) shl 16) or
            ((b[off + 3].toLong() and 0xFF) shl 24)

    private fun i32(b: ByteArray, off: Int): Int = u32(b, off).toInt()

    private fun i64(b: ByteArray, off: Int): Long = u32(b, off) or (u32(b, off + 4) shl 32)

    // ---------------------------------------------------------------------------------------
    // CFB (compound file binary)
    // ---------------------------------------------------------------------------------------

    private class Cfb(private val data: ByteArray) {

        private val sectorSize: Int
        private val miniSectorSize: Int
        private val miniCutoff: Int
        private val fat: IntArray
        private val miniFat: IntArray
        private val miniStream: ByteArray
        private val entries: List<Entry>

        class Entry(val name: String, val type: Int, val start: Int, val size: Long)

        init {
            if (data.size < 512) throw IllegalArgumentException("compound file header truncated")
            val sectorShift = u16(data, 0x1E)
            if (sectorShift != 9 && sectorShift != 12) {
                throw IllegalArgumentException("unsupported sector shift $sectorShift")
            }
            sectorSize = 1 shl sectorShift
            miniSectorSize = 1 shl u16(data, 0x20)
            miniCutoff = u32(data, 0x38).toInt()
            val firstDifat = i32(data, 0x44)
            val firstDirSector = i32(data, 0x30)
            val firstMiniFat = i32(data, 0x3C)

            // FAT sector ids: 109 in the header, then the DIFAT chain.
            val fatSectors = ArrayList<Int>()
            for (i in 0 until 109) {
                val sid = i32(data, 0x4C + i * 4)
                if (sid >= 0) fatSectors.add(sid)
            }
            var difat = firstDifat
            var guard = 0
            val perSector = sectorSize / 4
            while (difat >= 0 && guard++ < 1_000_000) {
                val sec = sector(difat)
                for (i in 0 until perSector - 1) {
                    val sid = i32(sec, i * 4)
                    if (sid >= 0) fatSectors.add(sid)
                }
                difat = i32(sec, (perSector - 1) * 4)
            }

            val table = IntArray(fatSectors.size * perSector)
            var index = 0
            for (sid in fatSectors) {
                val sec = sector(sid)
                for (i in 0 until perSector) table[index++] = i32(sec, i * 4)
            }
            fat = table

            entries = readDirectory(firstDirSector)

            val root = entries.firstOrNull { it.type == 5 }
            miniStream = if (root != null && root.size > 0) {
                readRegularChain(root.start, root.size)
            } else {
                ByteArray(0)
            }

            val miniTable = ArrayList<Int>()
            var mf = firstMiniFat
            var mfGuard = 0
            while (mf >= 0 && mfGuard++ < 1_000_000) {
                val sec = sector(mf)
                for (i in 0 until perSector) miniTable.add(i32(sec, i * 4))
                val next = fat.getOrNull(mf) ?: END_OF_CHAIN
                mf = if (next == END_OF_CHAIN || next < 0) -1 else next
            }
            miniFat = miniTable.toIntArray()
        }

        fun findStream(name: String): ByteArray? {
            val entry = entries.firstOrNull { it.type == 2 && it.name == name } ?: return null
            val size = effectiveSize(entry.size)
            if (size <= 0) return ByteArray(0)
            return if (size < miniCutoff && miniStream.isNotEmpty()) {
                readMiniChain(entry.start, size)
            } else {
                readRegularChain(entry.start, size)
            }
        }

        /** Version 3 files store the 64-bit size but only the low 32 bits are valid. */
        private fun effectiveSize(size: Long): Long =
            if (size < 0 || size > Integer.MAX_VALUE.toLong()) size and 0xFFFFFFFFL else size

        private fun sector(sid: Int): ByteArray {
            val off = (sid + 1) * sectorSize
            if (sid < 0 || off < 0 || off + sectorSize > data.size) {
                throw IllegalArgumentException("sector $sid out of range")
            }
            return data.copyOfRange(off, off + sectorSize)
        }

        private fun readRegularChain(start: Int, maxSize: Long): ByteArray {
            val out = ByteArrayOutputStream()
            var sid = start
            var visited = 0
            val limit = (data.size / sectorSize) + 2
            while (sid >= 0 && visited++ <= limit) {
                out.write(sector(sid), 0, sectorSize)
                val next = fat.getOrNull(sid) ?: END_OF_CHAIN
                if (next == END_OF_CHAIN || next < 0) break
                sid = next
            }
            return trim(out.toByteArray(), maxSize)
        }

        private fun readMiniChain(start: Int, maxSize: Long): ByteArray {
            val out = ByteArrayOutputStream()
            var sid = start
            var visited = 0
            val limit = miniFat.size + 2
            while (sid >= 0 && visited++ <= limit) {
                val off = sid * miniSectorSize
                if (off < 0 || off + miniSectorSize > miniStream.size) {
                    throw IllegalArgumentException("mini sector $sid out of range")
                }
                out.write(miniStream, off, miniSectorSize)
                val next = miniFat.getOrNull(sid) ?: END_OF_CHAIN
                if (next == END_OF_CHAIN || next < 0) break
                sid = next
            }
            return trim(out.toByteArray(), maxSize)
        }

        private fun trim(bytes: ByteArray, maxSize: Long): ByteArray =
            if (maxSize in 0..bytes.size.toLong()) bytes.copyOf(maxSize.toInt()) else bytes

        private fun readDirectory(start: Int): List<Entry> {
            val raw = readRegularChain(start, -1)
            val list = ArrayList<Entry>()
            var off = 0
            while (off + 128 <= raw.size) {
                val type = raw[off + 0x42].toInt() and 0xFF
                if (type == 0) break
                val nameLen = u16(raw, off + 0x40)
                val chars = ((nameLen - 2).coerceAtLeast(0)) / 2
                val sb = StringBuilder(chars)
                for (i in 0 until chars) {
                    sb.append((u16(raw, off + i * 2)).toChar())
                }
                val start = i32(raw, off + 0x74)
                val size = i64(raw, off + 0x78)
                list.add(Entry(sb.toString(), type, start, size))
                off += 128
            }
            return list
        }

        private companion object {
            const val END_OF_CHAIN = -2
        }
    }
}
