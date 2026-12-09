package com.qmgrjx.ledger.core.capture.bill

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Tests for the BIFF8 reader.
 *
 * The record-level cases assemble their own byte streams. An SST that straddles a CONTINUE
 * boundary is the failure a reader silently gets wrong (strings turn into mojibake or disappear),
 * and no real export exercises it on demand, so those bytes are built by hand with the boundary
 * placed at a chosen point.
 */
class Biff8ReaderTest {

    // -----------------------------------------------------------------------------------------
    // 1. magic sniffing
    // -----------------------------------------------------------------------------------------

    @Test
    fun isBiff8RecognisesOnlyTheOle2Magic() {
        assertTrue(Biff8Reader.isBiff8(ole2Magic() + ByteArray(16)))
        assertFalse(Biff8Reader.isBiff8(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0, 0, 0, 0)))
        assertFalse(Biff8Reader.isBiff8("日期,收支类型,金额".toByteArray(Charsets.UTF_8)))
        assertFalse(Biff8Reader.isBiff8(ByteArray(0)))
        assertFalse(Biff8Reader.isBiff8(ole2Magic().copyOf(7)))
    }

    // -----------------------------------------------------------------------------------------
    // 2. RK decoding (MS-XLS 2.5.174)
    // -----------------------------------------------------------------------------------------

    @Test
    fun decodesRkInteger() {
        // bit1 = 1: the top 30 bits hold a signed integer.
        val rk = (1234 shl 2) or 0x02
        assertEquals(1234.0, Biff8Reader.decodeRk(rk), 0.0)
    }

    @Test
    fun decodesRkDividedByHundred() {
        // bit0 = 1: divide by 100 → 1234 becomes 12.34
        val rk = (1234 shl 2) or 0x02 or 0x01
        assertEquals(12.34, Biff8Reader.decodeRk(rk), 1e-12)
    }

    @Test
    fun decodesRkNegativeInteger() {
        val rk = (-456 shl 2) or 0x02
        assertEquals(-456.0, Biff8Reader.decodeRk(rk), 0.0)
    }

    @Test
    fun decodesRkDouble() {
        // bit1 = 0: the top 30 bits are the top 30 bits of an IEEE-754 double. 1234.5 has its
        // low 32 mantissa bits clear, so the 30-bit truncation is lossless and the expected value
        // is exact.
        val bits = java.lang.Double.doubleToLongBits(1234.5)
        val rk = (bits ushr 32).toInt() and 0xFFFFFFFC.toInt()
        assertEquals(1234.5, Biff8Reader.decodeRk(rk), 0.0)
    }

    @Test
    fun decodesRkDoubleWithTheDivideFlag() {
        val bits = java.lang.Double.doubleToLongBits(1234.5)
        val rk = ((bits ushr 32).toInt() and 0xFFFFFFFC.toInt()) or 0x01
        assertEquals(12.345, Biff8Reader.decodeRk(rk), 1e-12)
    }

    // -----------------------------------------------------------------------------------------
    // 3. SST: compressed vs UTF-16
    // -----------------------------------------------------------------------------------------

    @Test
    fun parsesWideSstStrings() {
        val wb = buildWorkbook(
            sst = buildSst(listOf(unicodeString("账单"), unicodeString("工商银行7232"))),
            cells = listOf(labelSst(0, 0, 0), labelSst(0, 1, 1)),
            maxRow = 0,
            maxCol = 1,
        )
        val rows = readWorkbook(wb)
        assertEquals(1, rows.size)
        assertEquals("账单", rows[0][0])
        assertEquals("工商银行7232", rows[0][1])
    }

    @Test
    fun parsesCompressedLatin1SstString() {
        // fHighByte = 0 → one byte per character, Latin-1 code points.
        val compressed = byteArrayOf(0x03, 0x00, 0x00) +
            byteArrayOf('a'.code, 'b'.code, 0xE9)
        val wb = buildWorkbook(
            sst = buildSst(listOf(compressed)),
            cells = listOf(labelSst(0, 0, 0)),
            maxRow = 0,
            maxCol = 0,
        )
        assertEquals("abé", readWorkbook(wb)[0][0])
    }

    // -----------------------------------------------------------------------------------------
    // 4. SST across CONTINUE with a character-width change (the reason this test file exists)
    // -----------------------------------------------------------------------------------------

    @Test
    fun sstStringSpanningContinueWithWidthChangeIsDecoded() {
        // One string of 6 characters: "账单" (wide) + "abcd" (compressed). The SST record holds the
        // table header, the length and the first two characters; the CONTINUE restarts with a
        // grbit byte that says the tail is 8-bit. A reader that concatenates record bodies before
        // parsing loses that byte and produces mojibake, or shifts every later string by one.
        val firstPart = ushortBytes(6) + byteArrayOf(0x01) +
            ushortBytes('账'.code) + ushortBytes('单'.code)
        val tail = byteArrayOf(0x00) + byteArrayOf('a'.code, 'b'.code, 'c'.code, 'd'.code)

        val sst = record(0x00FC, intBytes(0) + intBytes(1) + firstPart) +
            record(0x003C, tail)

        val wb = buildWorkbook(
            sst = sst,
            cells = listOf(labelSst(0, 0, 0)),
            maxRow = 0,
            maxCol = 0,
        )
        assertEquals("账单abcd", readWorkbook(wb)[0][0])
    }

    @Test
    fun sstStringSpanningContinueInTheMiddleOfAWideCharacter() {
        // 3 wide characters with the second one split down the middle by the record boundary:
        // its low byte ends the SST record, its high byte opens the CONTINUE after that record's
        // grbit byte.
        val firstPart = ushortBytes(3) + byteArrayOf(0x01) +
            ushortBytes('A'.code) + byteArrayOf('B'.code)
        val tail = byteArrayOf(0x01, 0x00, 'C'.code, 0x00)

        val wb = buildWorkbook(
            sst = record(0x00FC, intBytes(0) + intBytes(1) + firstPart) + record(0x003C, tail),
            cells = listOf(labelSst(0, 0, 0)),
            maxRow = 0,
            maxCol = 0,
        )
        assertEquals("ABC", readWorkbook(wb)[0][0])
    }

    @Test
    fun sstWithRichTextRunsAcrossContinue() {
        // 2 characters plus one formatting run whose 4-byte descriptor lives in the CONTINUE,
        // behind that record's grbit byte. Exercises the "skip run metadata" path.
        val firstPart = ushortBytes(2) + byteArrayOf(0x09) + // wide + rich
            ushortBytes(1) + // cRun
            ushortBytes('账'.code) + ushortBytes('单'.code)
        val tail = byteArrayOf(0x00) + byteArrayOf(0, 0, 0, 0)

        val wb = buildWorkbook(
            sst = record(0x00FC, intBytes(0) + intBytes(1) + firstPart) + record(0x003C, tail),
            cells = listOf(labelSst(0, 0, 0)),
            maxRow = 0,
            maxCol = 0,
        )
        assertEquals("账单", readWorkbook(wb)[0][0])
    }

    @Test
    fun sstKeepsLaterStringsAlignedAfterAContinuedString() {
        // The real failure mode: a boundary that shifts later indices by one byte. String 0 spans
        // a CONTINUE; string 1 must still resolve to its own text.
        val sstHeader = intBytes(0) + intBytes(3)

        val string0 = ushortBytes(2) + byteArrayOf(0x01) + ushortBytes('账'.code)
        val string0tail = byteArrayOf(0x00) + byteArrayOf(0xE9) // 1 compressed char: é

        val rest = unicodeString("金额") + unicodeString("备注")

        val wb = buildWorkbook(
            sst = record(0x00FC, sstHeader + string0) + record(0x003C, string0tail + rest),
            cells = listOf(labelSst(0, 0, 0), labelSst(0, 1, 1), labelSst(0, 2, 2)),
            maxRow = 0,
            maxCol = 2,
        )
        val row = readWorkbook(wb)[0]
        assertEquals("账é", row[0])
        assertEquals("金额", row[1])
        assertEquals("备注", row[2])
    }

    // -----------------------------------------------------------------------------------------
    // 5. Number formatting and numeric cell records
    // -----------------------------------------------------------------------------------------

    @Test
    fun formatsNumbersWithoutNoise() {
        assertEquals("1234", Biff8Reader.formatNumber(1234.0))
        assertEquals("1234.5", Biff8Reader.formatNumber(1234.5))
        assertEquals("0.3", Biff8Reader.formatNumber(0.1 + 0.2))
        assertEquals("0", Biff8Reader.formatNumber(0.0))
        // Negative zero is a distinct value and the export carries 34 of them; the grid keeps the
        // sign so a consumer can tell them from a plain zero.
        assertEquals("-0", Biff8Reader.formatNumber(-0.0))
        assertEquals("-310.7", Biff8Reader.formatNumber(-310.7))
        assertEquals("16206.06", Biff8Reader.formatNumber(16206.06))
        assertEquals("1000000", Biff8Reader.formatNumber(1.0e6))
    }

    @Test
    fun readsNumberRkMulRkAndFormulaCacheRecords() {
        val rkInt = (456 shl 2) or 0x02
        val rkScaled = (31070 shl 2) or 0x02 or 0x01 // 310.70
        val wb = buildWorkbook(
            sst = buildSst(emptyList()),
            cells = listOf(
                record(0x0200, ByteArray(0)), // ignored, far too short to be a dimension
                labelSst(0, 0, 0).let { record(0x0201, ushortBytes(0) + ushortBytes(0)) }, // BLANK
                numberCell(1, 0, -310.7),
                numberCell(1, 1, -0.0),
                rkCell(2, 0, rkInt),
                mulRkRecord(2, 1, listOf(rkScaled)),
                formulaCell(3, 0, 16206.06),
                formulaCell(4, 0, 4321.0),
            ),
            maxRow = 4,
            maxCol = 1,
        )
        val rows = readWorkbook(wb)
        assertEquals(5, rows.size)
        assertEquals("-310.7", rows[1][0])
        assertEquals("-0", rows[1][1])
        assertEquals("456", rows[2][0])
        assertEquals("310.7", rows[2][1])
        assertEquals("16206.06", rows[3][0])
        assertEquals("4321", rows[4][0])
    }

    @Test
    fun padsShortRowsToTheSheetWidth() {
        // The transfer export has 12 columns in the header row but only 10 in every data row.
        val wb = buildWorkbook(
            sst = buildSst(listOf(unicodeString("a"), unicodeString("b"), unicodeString("c"))),
            cells = listOf(
                labelSst(0, 0, 0) + labelSst(0, 1, 1) + labelSst(0, 2, 2),
                labelSst(1, 0, 0),
            ),
            maxRow = 1,
            maxCol = 2,
        )
        val rows = readWorkbook(wb)
        assertEquals(2, rows.size)
        assertEquals(3, rows[0].size)
        assertEquals(listOf("a", "", ""), rows[1])
    }

    // -----------------------------------------------------------------------------------------
    // 6. CFB container
    // -----------------------------------------------------------------------------------------

    @Test
    fun readsWorkbookStreamFromAHandBuiltCompoundFile() {
        val wb = buildWorkbook(
            sst = buildSst(listOf(unicodeString("日期"), unicodeString("金额"))),
            cells = listOf(labelSst(0, 0, 0), labelSst(0, 1, 1)),
            maxRow = 0,
            maxCol = 1,
        )
        val cfb = buildCfb("Workbook" to wb.copyOf(maxOf(wb.size, 4200)))
        assertTrue(Biff8Reader.isBiff8(cfb))
        val rows = Biff8Reader.readFirstSheet(cfb)
        assertEquals("日期", rows[0][0])
        assertEquals("金额", rows[0][1])
    }

    @Test
    fun readsSmallStreamStoredInTheMiniStream() {
        // A 40-byte sibling stream goes to the mini stream while Workbook stays in the regular FAT;
        // finding Workbook must still be possible with the mini machinery present.
        val wb = buildWorkbook(
            sst = buildSst(listOf(unicodeString("ok"))),
            cells = listOf(labelSst(0, 0, 0)),
            maxRow = 0,
            maxCol = 0,
        )
        val cfb = buildCfb(
            "Workbook" to wb.copyOf(maxOf(wb.size, 4200)),
            "SummaryInformation" to ByteArray(40) { 0x5A },
        )
        assertEquals("ok", Biff8Reader.readFirstSheet(cfb)[0][0])
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsACompoundFileWithoutAWorkbookStream() {
        val cfb = buildCfb("Book" to ByteArray(4200))
        Biff8Reader.readFirstSheet(cfb)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonCompoundInput() {
        Biff8Reader.readFirstSheet("日期,金额\n2026-01-01,10\n".toByteArray())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsATruncatedCompoundFile() {
        val cfb = buildCfb("Workbook" to ByteArray(4200))
        Biff8Reader.readFirstSheet(cfb.copyOf(cfb.size - 600))
    }

    // -----------------------------------------------------------------------------------------
    // 7. Real exports (skipped when the fixture is not on this machine)
    // -----------------------------------------------------------------------------------------

    @Test
    fun readsTheRealBillExport() {
        val rows = readFixture("yimu-bill-export.xls") ?: return
        assertEquals("rows", 843, rows.size)
        assertEquals("width", 24, rows.maxOf { it.size })
        assertArrayEquals(
            arrayOf("日期", "收支类型", "金额", "类别"),
            rows[0].take(4).toTypedArray(),
        )
        assertTrue(
            "dates stay strings",
            rows[1][0].matches(Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}""")),
        )
        assertTrue(
            "amounts are plain decimals",
            rows.drop(1).all { it[2].matches(Regex("""-?\d+(\.\d+)?""")) },
        )
        assertTrue(
            "no scientific notation",
            rows.drop(1).none { it[2].contains('e') || it[2].contains('E') },
        )
        // The export carries 34 zero-priced 还款利息 placeholder rows as -0.0; they must survive as
        // zero (with the sign intact) rather than being dropped or turned into a blank cell.
        val zeroAmounts = rows.drop(1).filter { it[2] == "-0" }
        assertEquals("zero-amount placeholder rows", 34, zeroAmounts.size)
        assertTrue(
            "zero-amount rows are the interest placeholders",
            zeroAmounts.all { it[10].endsWith("还款利息") },
        )
        assertEquals("no blank amount cells", 0, rows.drop(1).count { it[2].isBlank() })
        assertEquals("flow types", setOf("支出", "收入"), rows.drop(1).map { it[1] }.toSet())
        assertEquals("first data row is the newest (export is reverse-chronological)", "2026-11-22 09:42", rows[1][0])
    }

    @Test
    fun readsTheRealTransferExport() {
        val rows = readFixture("yimu-transfer-export.xls") ?: return
        assertEquals("rows", 82, rows.size)
        assertEquals("width", 12, rows.maxOf { it.size })
        assertEquals("every row padded to 12", 12, rows.minOf { it.size })
        assertArrayEquals(
            arrayOf("日期", "类型", "转出账户", "转入账户"),
            rows[0].take(4).toTypedArray(),
        )
        assertTrue(
            "fees are plain decimals",
            rows.drop(1).all { it[5].matches(Regex("""-?\d+(\.\d+)?""")) },
        )
        assertEquals("types", setOf("还款", "转账"), rows.drop(1).map { it[1] }.toSet())
        assertTrue("无账户 is a literal value", rows.any { it[2] == "无账户" })
    }

    private fun readFixture(name: String): List<List<String>>? {
        val f = File(System.getProperty("user.home") + "/.qledger-fixtures/" + name)
        assumeTrue("真实导出文件不在本机，跳过", f.exists())
        return Biff8Reader.readFirstSheet(f.readBytes())
    }

    // =========================================================================================
    // Builders
    // =========================================================================================

    private fun ole2Magic() = byteArrayOf(
        0xD0, 0xCF, 0x11, 0xE0,
        0xA1, 0xB1, 0x1A, 0xE1,
    )

    private fun byteArrayOf(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun ushortBytes(v: Int) = byteArrayOf(v and 0xFF, (v ushr 8) and 0xFF)
    private fun intBytes(v: Int) = ushortBytes(v and 0xFFFF) + ushortBytes((v ushr 16) and 0xFFFF)

    private fun record(id: Int, body: ByteArray) = ushortBytes(id) + ushortBytes(body.size) + body

    /** BIFF8 `XLUnicodeString`: 16-bit character count, wide option byte, UTF-16 characters. */
    private fun unicodeString(text: String): ByteArray {
        var out = ushortBytes(text.length) + byteArrayOf(0x01)
        for (ch in text) out += ushortBytes(ch.code)
        return out
    }

    private fun buildSst(strings: List<ByteArray>): ByteArray {
        var body = intBytes(strings.size) + intBytes(strings.size)
        for (s in strings) body += s
        return record(0x00FC, body)
    }

    private fun labelSst(row: Int, col: Int, isst: Int) =
        record(0x00FD, ushortBytes(row) + ushortBytes(col) + ushortBytes(0) + intBytes(isst))

    private fun numberCell(row: Int, col: Int, value: Double): ByteArray {
        var bits = java.lang.Double.doubleToLongBits(value)
        val body = ByteArray(14)
        body[0] = (row and 0xFF).toByte()
        body[1] = ((row ushr 8) and 0xFF).toByte()
        body[2] = (col and 0xFF).toByte()
        body[3] = ((col ushr 8) and 0xFF).toByte()
        for (i in 0 until 8) {
            body[6 + i] = (bits and 0xFF).toByte()
            bits = bits ushr 8
        }
        return record(0x0203, body)
    }

    private fun rkCell(row: Int, col: Int, rk: Int) =
        record(0x027E, ushortBytes(row) + ushortBytes(col) + ushortBytes(0) + intBytes(rk))

    private fun mulRkRecord(row: Int, colFirst: Int, rks: List<Int>): ByteArray {
        var body = ushortBytes(row) + ushortBytes(colFirst)
        for (rk in rks) body += ushortBytes(0) + intBytes(rk)
        body += ushortBytes(colFirst + rks.size - 1)
        return record(0x00BD, body)
    }

    private fun formulaCell(row: Int, col: Int, cached: Double): ByteArray {
        var bits = java.lang.Double.doubleToLongBits(cached)
        val body = ByteArray(20)
        body[0] = (row and 0xFF).toByte()
        body[1] = ((row ushr 8) and 0xFF).toByte()
        body[2] = (col and 0xFF).toByte()
        body[3] = ((col ushr 8) and 0xFF).toByte()
        for (i in 0 until 8) {
            body[6 + i] = (bits and 0xFF).toByte()
            bits = bits ushr 8
        }
        return record(0x0006, body)
    }

    /**
     * Builds a one-sheet workbook: globals (BOF + BOUNDSHEET + SST) then the sheet substream
     * (BOF + DIMENSION + cells + EOF).
     */
    private fun buildWorkbook(
        sst: ByteArray,
        cells: List<ByteArray>,
        maxRow: Int,
        maxCol: Int,
    ): ByteArray {
        val sheetName = "Sheet1"
        val nameBytes = sheetName.toByteArray(Charsets.UTF_16LE)
        val boundsheetRecordLen = 4 + 4 + 2 + 1 + 1 + nameBytes.size

        val globals = record(0x0809, ushortBytes(0x0600) + ushortBytes(0x0005) + ByteArray(12))

        val dimension = record(
            0x0200,
            intBytes(0) + intBytes(maxRow + 1) + ushortBytes(0) + ushortBytes(maxCol + 1),
        )

        var sheet = record(0x0809, ushortBytes(0x0600) + ushortBytes(0x0010) + ByteArray(12))
        sheet += dimension
        for (c in cells) sheet += c
        sheet += record(0x000A, ByteArray(0))

        val sheetOffset = globals.size + boundsheetRecordLen + sst.size

        val out = ByteArrayOutputStream()
        out.write(globals)
        out.write(
            record(
                0x0085,
                intBytes(sheetOffset) + ushortBytes(0) +
                    byteArrayOf(sheetName.length) + byteArrayOf(0x00) + nameBytes,
            ),
        )
        out.write(sst)
        out.write(sheet)
        return out.toByteArray()
    }

    /** Wraps a workbook stream in a compound file so it can go through the public entry point. */
    private fun readWorkbook(workbook: ByteArray): List<List<String>> =
        Biff8Reader.readFirstSheet(buildCfb("Workbook" to workbook.copyOf(maxOf(workbook.size, 4200))))

    /**
     * Minimal CFB v3 writer: root + one or two streams, one directory sector, a FAT covering every
     * sector, and a mini stream for anything under the 4096-byte cutoff. Enough to exercise the
     * sector chain, the directory walk and the mini-FAT path.
     */
    private fun buildCfb(vararg streams: Pair<String, ByteArray>): ByteArray {
        val sectorSize = 512
        val miniSectorSize = 64
        val cutoff = 4096
        val endOfChain = -2
        val free = -1
        val fatMark = -3
        val none = -1

        val sectors = ArrayList<ByteArray>()

        fun addChain(bytes: ByteArray): Int {
            val start = sectors.size
            val count = maxOf(1, (bytes.size + sectorSize - 1) / sectorSize)
            val padded = bytes.copyOf(count * sectorSize)
            for (i in 0 until count) {
                sectors.add(padded.copyOfRange(i * sectorSize, (i + 1) * sectorSize))
            }
            return start
        }

        // ---- mini stream ----
        val miniData = ByteArrayOutputStream()
        val miniStart = HashMap<String, Int>()
        val miniFatEntriesList = ArrayList<Int>()
        for ((name, bytes) in streams) {
            if (bytes.size >= cutoff) continue
            miniStart[name] = miniFatEntriesList.size
            val count = maxOf(1, (bytes.size + miniSectorSize - 1) / miniSectorSize)
            repeat(count) { miniFatEntriesList.add(-99) } // patched below
            val base = miniFatEntriesList.size - count
            for (i in 0 until count) {
                miniFatEntriesList[base + i] =
                    if (i == count - 1) endOfChain else base + i + 1
            }
            miniData.write(bytes.copyOf(count * miniSectorSize))
        }
        val miniBytes = miniData.toByteArray()
        val miniStreamStart = if (miniBytes.isEmpty()) none else addChain(miniBytes)
        val miniStreamSectorCount =
            if (miniBytes.isEmpty()) 0 else (miniBytes.size + sectorSize - 1) / sectorSize

        // ---- large streams ----
        val largeStart = HashMap<String, Int>()
        val largeCount = HashMap<String, Int>()
        for ((name, bytes) in streams) {
            if (bytes.size < cutoff) continue
            largeStart[name] = addChain(bytes)
            largeCount[name] = maxOf(1, (bytes.size + sectorSize - 1) / sectorSize)
        }

        // ---- directory: root + one entry per stream, all inside one sector ----
        require(streams.size + 1 <= sectorSize / 128) { "too many streams for a single directory sector" }
        val dirStart = sectors.size
        repeat(1) { sectors.add(ByteArray(sectorSize)) }

        // ---- miniFAT, then FAT ----
        val miniFatSectorCount =
            if (miniFatEntriesList.isEmpty()) 0 else (miniFatEntriesList.size + sectorSize / 4 - 1) / (sectorSize / 4)

        var fatSectorCount = 1
        while (true) {
            val total = sectors.size + miniFatSectorCount + fatSectorCount
            val needed = maxOf(1, (total + sectorSize / 4 - 1) / (sectorSize / 4))
            if (needed == fatSectorCount) break
            fatSectorCount = needed
        }

        val miniFatStart = if (miniFatEntriesList.isEmpty()) none else sectors.size
        repeat(miniFatSectorCount) { sectors.add(ByteArray(sectorSize)) }

        val fatStart = sectors.size
        repeat(fatSectorCount) { sectors.add(ByteArray(sectorSize)) }

        // ---- FAT ----
        val fat = IntArray(fatSectorCount * (sectorSize / 4)) { free }
        for (i in 0 until miniStreamSectorCount) {
            fat[miniStreamStart + i] =
                if (i == miniStreamSectorCount - 1) endOfChain else miniStreamStart + i + 1
        }
        for ((name, count) in largeCount) {
            val start = largeStart[name]!!
            for (i in 0 until count) fat[start + i] = if (i == count - 1) endOfChain else start + i + 1
        }
        fat[dirStart] = endOfChain
        for (i in 0 until miniFatSectorCount) {
            fat[miniFatStart + i] = if (i == miniFatSectorCount - 1) endOfChain else miniFatStart + i + 1
        }
        for (i in 0 until fatSectorCount) fat[fatStart + i] = fatMark

        for (i in fat.indices) {
            val b = intBytes(fat[i])
            System.arraycopy(b, 0, sectors[fatStart + i / (sectorSize / 4)], (i % (sectorSize / 4)) * 4, 4)
        }

        // ---- miniFAT ----
        for (i in miniFatEntriesList.indices) {
            val b = intBytes(miniFatEntriesList[i])
            System.arraycopy(b, 0, sectors[miniFatStart + i / (sectorSize / 4)], (i % (sectorSize / 4)) * 4, 4)
        }

        // ---- directory entries ----
        val dir = sectors[dirStart]

        fun writeEntry(index: Int, name: String, type: Int, start: Int, size: Long, child: Int, right: Int) {
            val base = index * 128
            val nameBytes = name.toByteArray(Charsets.UTF_16LE)
            System.arraycopy(nameBytes, 0, dir, base, nameBytes.size)
            val lenField = nameBytes.size + 2
            dir[base + 0x40] = (lenField and 0xFF).toByte()
            dir[base + 0x41] = ((lenField ushr 8) and 0xFF).toByte()
            dir[base + 0x42] = type.toByte()
            dir[base + 0x43] = 1 // black
            dir[base + 0x44] = (child and 0xFF).toByte()
            dir[base + 0x45] = ((child ushr 8) and 0xFF).toByte()
            dir[base + 0x48] = (right and 0xFF).toByte()
            dir[base + 0x49] = ((right ushr 8) and 0xFF).toByte()
            for (i in 0 until 4) dir[base + 0x74 + i] = ((start ushr (8 * i)) and 0xFF).toByte()
            for (i in 0 until 8) dir[base + 0x78 + i] = ((size ushr (8 * i)) and 0xFF).toByte()
        }

        writeEntry(
            0,
            "Root Entry",
            5,
            if (miniBytes.isEmpty()) none else miniStreamStart,
            miniBytes.size.toLong(),
            if (streams.isEmpty()) none else 1,
            none,
        )
        for ((index, stream) in streams.withIndex()) {
            val (name, bytes) = stream
            val start = if (bytes.size < cutoff) miniStart[name]!! else largeStart[name]!!
            writeEntry(
                index + 1,
                name,
                2,
                start,
                bytes.size.toLong(),
                none,
                if (index + 2 <= streams.size) index + 2 else none,
            )
        }

        // ---- header ----
        val header = ByteArray(512)
        System.arraycopy(ole2Magic(), 0, header, 0, 8)
        putInt(header, 0x18, 0x003E) // minor version
        putInt(header, 0x1A, 0x0003) // major version 3 → 512-byte sectors
        putInt(header, 0x1C, 0xFFFE) // byte order mark
        putInt(header, 0x1E, 9) // sector shift
        putInt(header, 0x20, 6) // mini sector shift
        putInt(header, 0x2C, fatSectorCount)
        putInt(header, 0x30, dirStart)
        putInt(header, 0x38, cutoff)
        putInt(header, 0x3C, if (miniFatSectorCount == 0) endOfChain else miniFatStart)
        putInt(header, 0x40, miniFatSectorCount)
        putInt(header, 0x44, endOfChain) // no DIFAT sectors
        putInt(header, 0x48, 0)
        for (j in 0 until 109) {
            putInt(header, 0x4C + j * 4, if (j < fatSectorCount) fatStart + j else free)
        }

        val out = ByteArrayOutputStream()
        out.write(header)
        for (s in sectors) out.write(s)
        return out.toByteArray()
    }

    private fun putInt(target: ByteArray, off: Int, value: Int) {
        for (i in 0 until 4) target[off + i] = ((value ushr (8 * i)) and 0xFF).toByte()
    }
}
