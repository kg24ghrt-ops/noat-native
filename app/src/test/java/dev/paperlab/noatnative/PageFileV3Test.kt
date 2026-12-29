package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the version 3 text section of [PageFile] (pure Kotlin):
 * round-trips with Myanmar Unicode and emoji, strict UTF-8 rejection, v2
 * compatibility and the text limits.
 */
public class PageFileV3Test {

    private fun pt(x: Float, y: Float) = StrokePoint(x, y)

    private fun u32(value: Long): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 24) and 0xFF).toByte()
    )

    private fun nanBytes(): ByteArray = byteArrayOf(0x00, 0x00, 0xC0.toByte(), 0x7F)

    /** Encodes a v3 file with no strokes so text offsets are simple: textCount at 18, first item header at 22. */
    private fun encodeNoStrokes(texts: List<TextItem>): ByteArray = PageFile.encode(emptyList(), texts)

    // --- round-trips ---

    @Test
    public fun roundTripMyanmarStringAndEmoji() {
        val myanmar = "မြန်မာစာ"
        val emoji = "Hello 😀🌏"
        val mixed = "$myanmar $emoji\nsecond line"
        val texts = listOf(
            TextItem(myanmar, 31f, 5),
            TextItem(emoji, 8f, 2),
            TextItem(mixed, 100.5f, 35),
            TextItem("", 12f, 4) // empty item: zero bytes
        )
        val strokes = listOf(StrokeData(0xFF000000.toInt(), 1f, listOf(pt(1f, 2f), pt(3f, 4f))))
        val bytes = PageFile.encode(strokes, texts)
        val decoded = PageFile.decode(bytes)
        assertTrue("decode succeeded", decoded != null)
        assertEquals(1, decoded!!.strokes.size)
        assertEquals(texts.size, decoded.texts.size)
        for ((i, expected) in texts.withIndex()) {
            val actual = decoded.texts[i]
            assertEquals("text $i content", expected.text, actual.text)
            assertEquals("text $i x", expected.x, actual.x, 0.0001f)
            assertEquals("text $i lineIndex", expected.lineIndex, actual.lineIndex)
        }
    }

    @Test
    public fun v3ZeroTextsCarriesTextCountOnly() {
        val bytes = PageFile.encode(emptyList<StrokeData>())
        // header + textCount (0), nothing else.
        assertEquals(PageFile.HEADER_SIZE + PageFile.TEXT_COUNT_SIZE, bytes.size)
        val decoded = PageFile.decode(bytes)
        assertTrue(decoded != null)
        assertTrue(decoded!!.texts.isEmpty())
        assertTrue(decoded.strokes.isEmpty())
    }

    // --- version compatibility ---

    @Test
    public fun v2FileStillDecodesWithZeroTexts() {
        // Hand-built v2 file: magic, version 2, page dims, 1 stroke with 1 point.
        val buf = java.io.ByteArrayOutputStream()
        buf.write(byteArrayOf(0x4E, 0x4F, 0x41, 0x54))
        buf.write(u32(2L), 0, 2) // version 2 as u16
        buf.write(floatBits(PAGE_WIDTH))
        buf.write(floatBits(PAGE_HEIGHT))
        buf.write(u32(1L)) // strokeCount
        buf.write(intBits(0xFF000000.toInt())) // color
        buf.write(floatBits(2f)) // width
        buf.write(u32(1L)) // pointCount
        buf.write(floatBits(10f))
        buf.write(floatBits(20f))
        val v2 = buf.toByteArray()
        val decoded = PageFile.decode(v2)
        assertTrue("v2 decodes", decoded != null)
        assertEquals(1, decoded!!.strokes.size)
        assertTrue("v2 has no texts", decoded.texts.isEmpty())
        // Trailing bytes after a v2 stroke section are still allowed.
        assertTrue(PageFile.decode(v2 + byteArrayOf(1, 2, 3)) != null)
    }

    @Test
    public fun v1StillRejectedByV3Reader() {
        val bytes = encodeNoStrokes(listOf(TextItem("x", 10f, 3)))
        val v1 = bytes.copyOfRange(0, bytes.size)
        v1[4] = 1
        v1[5] = 0
        assertNull("v1 rejected", PageFile.decode(v1))
    }

    // --- strict UTF-8 ---

    @Test
    public fun invalidUtf8TextReturnsNull() {
        // Lone 0xC3 (a truncated 2-byte sequence) where "A" (0x41) was.
        val bytes = encodeNoStrokes(listOf(TextItem("A", 10f, 3)))
        val textOffset = PageFile.HEADER_SIZE + PageFile.TEXT_COUNT_SIZE + PageFile.TEXT_ITEM_HEADER_SIZE
        val lone = bytes.copyOfRange(0, bytes.size)
        lone[textOffset] = 0xC3.toByte()
        assertNull("lone 0xC3 rejected", PageFile.decode(lone))

        val invalid = bytes.copyOfRange(0, bytes.size)
        invalid[textOffset] = 0xFF.toByte()
        assertNull("0xFF rejected", PageFile.decode(invalid))

        // "AB": replace 'B' with 0xE0 (expects two continuation bytes) at the
        // end of the file: the sequence can never be completed.
        val twoByteText = encodeNoStrokes(listOf(TextItem("AB", 10f, 3)))
        val continuationMissing = twoByteText.copyOfRange(0, twoByteText.size)
        continuationMissing[textOffset + 1] = 0xE0.toByte()
        assertNull("truncated multi-byte sequence rejected", PageFile.decode(continuationMissing))
    }

    // --- limits and truncation ---

    @Test
    public fun oversizedTextCountReturnsNull() {
        val buf = java.io.ByteArrayOutputStream()
        buf.write(byteArrayOf(0x4E, 0x4F, 0x41, 0x54))
        buf.write(u32(3L), 0, 2)
        buf.write(floatBits(PAGE_WIDTH))
        buf.write(floatBits(PAGE_HEIGHT))
        buf.write(u32(0L)) // strokeCount
        buf.write(u32((PageFile.MAX_TEXT_COUNT + 1).toLong()))
        assertNull("oversized text count", PageFile.decode(buf.toByteArray()))
    }

    @Test
    public fun oversizedTextBytesReturnsNull() {
        val bytes = encodeNoStrokes(listOf(TextItem("A", 10f, 3)))
        val byteLengthOffset = PageFile.HEADER_SIZE + PageFile.TEXT_COUNT_SIZE + 8
        val corrupted = bytes.copyOfRange(0, bytes.size)
        corrupted[byteLengthOffset] = 0xFF.toByte()
        corrupted[byteLengthOffset + 1] = 0xFF.toByte()
        corrupted[byteLengthOffset + 2] = 0xFF.toByte()
        corrupted[byteLengthOffset + 3] = 0x7F.toByte()
        assertNull("oversized text byteLength", PageFile.decode(corrupted))
    }

    @Test
    public fun lineIndexOutOfRangeReturnsNull() {
        val base = encodeNoStrokes(listOf(TextItem("A", 10f, 3)))
        val lineIndexOffset = PageFile.HEADER_SIZE + PageFile.TEXT_COUNT_SIZE + 4

        val tooLow = base.copyOfRange(0, base.size)
        tooLow[lineIndexOffset] = 1 // below FIRST_RULED_LINE_INDEX
        assertNull("lineIndex 1 rejected", PageFile.decode(tooLow))

        val tooHigh = base.copyOfRange(0, base.size)
        tooHigh[lineIndexOffset] = (lastRuledLineIndex() + 1).toByte()
        assertNull("lineIndex past last rule rejected", PageFile.decode(tooHigh))

        val huge = base.copyOfRange(0, base.size)
        for (i in 0 until 4) huge[lineIndexOffset + i] = 0xFF.toByte()
        assertNull("lineIndex u32 max rejected", PageFile.decode(huge))
    }

    @Test
    public fun nonFiniteTextXReturnsNull() {
        val bytes = encodeNoStrokes(listOf(TextItem("A", 10f, 3)))
        val xOffset = PageFile.HEADER_SIZE + PageFile.TEXT_COUNT_SIZE
        val corrupted = bytes.copyOfRange(0, bytes.size)
        nanBytes().copyInto(corrupted, xOffset)
        assertNull("NaN text x rejected", PageFile.decode(corrupted))
    }

    @Test
    public fun truncatedTextSectionReturnsNull() {
        val texts = listOf(TextItem("abc", 10f, 3), TextItem("de", 20f, 4))
        val bytes = encodeNoStrokes(texts)
        val textSectionStart = PageFile.HEADER_SIZE + PageFile.TEXT_COUNT_SIZE
        for (offset in textSectionStart until bytes.size) {
            assertNull(
                "truncated at offset $offset",
                PageFile.decode(bytes.copyOfRange(0, offset))
            )
        }
    }

    @Test
    public fun encodeAtCharCapDoesNotThrow() {
        // An in-limit item at the keyboard char cap (MAX_TEXT_CHARS = 4000):
        // worst case 4 UTF-8 bytes/char -> 16_000 bytes, under MAX_TEXT_BYTES,
        // so encode must not throw and the item round-trips.
        val text = "a".repeat(MAX_TEXT_CHARS)
        val bytes = PageFile.encode(emptyList(), listOf(TextItem(text, 10f, 3)))
        val decoded = PageFile.decode(bytes)
        assertTrue("decode succeeded", decoded != null)
        assertEquals(text, decoded!!.texts[0].text)
        assertTrue(
            "char cap stays under the byte limit",
            decoded.texts[0].text.encodeToByteArray().size <= PageFile.MAX_TEXT_BYTES
        )
    }

    @Test
    public fun encodeRejectsOverLimitTexts() {
        var threw = false
        try {
            PageFile.encode(emptyList(), List(PageFile.MAX_TEXT_COUNT + 1) { TextItem("a", 10f, 3) })
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("encode rejects too many text items", threw)

        threw = false
        try {
            PageFile.encode(emptyList(), listOf(TextItem("a".repeat(PageFile.MAX_TEXT_BYTES + 1), 10f, 3)))
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("encode rejects too-long text", threw)

        threw = false
        try {
            PageFile.encode(emptyList(), listOf(TextItem("a", 10f, FIRST_RULED_LINE_INDEX - 1)))
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("encode rejects out-of-range lineIndex", threw)

        threw = false
        try {
            PageFile.encode(emptyList(), listOf(TextItem("a", Float.NaN, 3)))
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("encode rejects non-finite x", threw)
    }

    private fun floatBits(value: Float): ByteArray =
        u32(java.lang.Float.floatToRawIntBits(value).toLong() and 0xFFFFFFFFL)

    private fun intBits(value: Int): ByteArray = u32(value.toLong() and 0xFFFFFFFFL)
}