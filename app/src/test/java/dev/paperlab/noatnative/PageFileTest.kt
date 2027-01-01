package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [PageFile] encode / decode (pure Kotlin, no Android types). */
public class PageFileTest {

    private fun pt(x: Float, y: Float) = StrokePoint(x, y)

    @Test
    public fun roundTripSeveralStrokes() {
        val strokes = listOf(
            StrokeData(0xFF000000.toInt(), 2.0f, listOf(pt(0f, 0f), pt(1f, 1f), pt(2f, 0f))),
            StrokeData(0xFF336699.toInt(), 3.5f, listOf(pt(10f, 10f), pt(20f, 10f))),
            StrokeData(0xFFFF0000.toInt(), 1.0f, emptyList())
        )
        val bytes = PageFile.encode(strokes)
        val decoded = PageFile.decode(bytes)
        assertTrue("decode succeeded", decoded != null)
        assertEquals("page width", PAGE_WIDTH, decoded!!.pageWidth, 0.001f)
        assertEquals("page height", PAGE_HEIGHT, decoded.pageHeight, 0.001f)
        assertEquals(strokes.size, decoded.strokes.size)
        for ((i, expected) in strokes.withIndex()) {
            val actual = decoded.strokes[i]
            assertEquals("stroke $i color", expected.color, actual.color)
            assertEquals("stroke $i width", expected.width, actual.width, 0.0001f)
            assertEquals("stroke $i point count", expected.points.size, actual.points.size)
            for ((j, ep) in expected.points.withIndex()) {
                assertEquals("stroke $i point $j x", ep.x, actual.points[j].x, 0.0001f)
                assertEquals("stroke $i point $j y", ep.y, actual.points[j].y, 0.0001f)
            }
        }
    }

    @Test
    public fun emptyPageRoundTrips() {
        val bytes = PageFile.encode(emptyList())
        val decoded = PageFile.decode(bytes)
        assertTrue("decode succeeded", decoded != null)
        assertTrue("empty page", decoded!!.strokes.isEmpty())
    }

    @Test
    public fun v1FileIsRejected() {
        // Build a v1 file: magic + version 1 + strokeCount, no page dims.
        val buf = ByteArray(4 + 2 + 4)
        byteArrayOf(0x4E, 0x4F, 0x41, 0x54).copyInto(buf, 0) // "NOAT"
        buf[4] = 1
        buf[5] = 0 // version 1
        buf[6] = 0
        buf[7] = 0
        buf[8] = 0
        buf[9] = 0 // strokeCount = 0
        assertNull("v1 file rejected", PageFile.decode(buf))
    }

    @Test
    public fun badMagicReturnsNull() {
        val strokes = listOf(StrokeData(0, 1f, listOf(pt(0f, 0f))))
        val bytes = PageFile.encode(strokes)
        // Corrupt each magic byte.
        for (i in 0 until 4) {
            val corrupted = bytes.copyOfRange(0, bytes.size)
            corrupted[i] = (corrupted[i].toInt() xor 0xFF).toByte()
            assertNull("bad magic byte $i", PageFile.decode(corrupted))
        }
        // Too short to hold magic.
        assertNull("too short", PageFile.decode(byteArrayOf(0x4E, 0x4F)))
    }

    @Test
    public fun wrongVersionReturnsNull() {
        val strokes = listOf(StrokeData(0, 1f, listOf(pt(0f, 0f))))
        val bytes = PageFile.encode(strokes)
        // Flip the version bytes (offset 4 and 5).
        val v1 = bytes.copyOfRange(0, bytes.size)
        v1[4] = 1
        assertNull("version 1", PageFile.decode(v1))
        // Version 5 is now accepted; version 6 is rejected.
        val v6 = bytes.copyOfRange(0, bytes.size)
        v6[4] = 6
        assertNull("version 6", PageFile.decode(v6))
    }

    @Test
    public fun truncatedAtEveryByteOffsetReturnsNull() {
        val strokes = listOf(
            StrokeData(0xFF000000.toInt(), 1.5f, listOf(pt(0f, 0f), pt(1f, 2f))),
            StrokeData(0xFFFF0000.toInt(), 2.0f, listOf(pt(3f, 3f)))
        )
        val bytes = PageFile.encode(strokes)
        for (offset in 0 until bytes.size) {
            val truncated = bytes.copyOfRange(0, offset)
            val result = PageFile.decode(truncated)
            assertNull("truncated at offset $offset (size $offset)", result)
        }
    }

    @Test
    public fun oversizedStrokeCountReturnsNull() {
        // Build a buffer claiming more strokes than allowed, with a valid header.
        val buf = ByteArray(PageFile.HEADER_SIZE)
        byteArrayOf(0x4E, 0x4F, 0x41, 0x54).copyInto(buf, 0) // "NOAT"
        buf[4] = 2
        buf[5] = 0 // version 2
        // pageWidth, pageHeight (f32 each)
        buf[6] = 0; buf[7] = 0; buf[8] = 0; buf[9] = 0
        buf[10] = 0; buf[11] = 0; buf[12] = 0; buf[13] = 0
        // strokeCount = MAX_STROKE_COUNT + 1 (little-endian u32).
        val count = (PageFile.MAX_STROKE_COUNT + 1).toLong()
        buf[14] = (count and 0xFF).toByte()
        buf[15] = (count shr 8 and 0xFF).toByte()
        buf[16] = (count shr 16 and 0xFF).toByte()
        buf[17] = (count shr 24 and 0xFF).toByte()
        assertNull("oversized stroke count", PageFile.decode(buf))
    }

    @Test
    public fun oversizedPointCountReturnsNull() {
        val strokes = listOf(StrokeData(0, 1f, emptyList()))
        val bytes = PageFile.encode(strokes)
        // The header is valid with 1 stroke; now corrupt that stroke's pointCount
        // to MAX_POINT_COUNT + 1. Offset: header(18) + color(4) + width(4) = 26,
        // pointCount at offset 26..29.
        val corrupted = bytes.copyOfRange(0, bytes.size)
        val count = (PageFile.MAX_POINT_COUNT + 1).toLong()
        corrupted[26] = (count and 0xFF).toByte()
        corrupted[27] = (count shr 8 and 0xFF).toByte()
        corrupted[28] = (count shr 16 and 0xFF).toByte()
        corrupted[29] = (count shr 24 and 0xFF).toByte()
        assertNull("oversized point count", PageFile.decode(corrupted))
    }

    @Test
    public fun nanAndInfinityPointsReturnNull() {
        val base = listOf(StrokeData(0, 1f, listOf(pt(0f, 0f))))
        val bytes = PageFile.encode(base)

        // NaN in width of the first stroke. Offset: header(18) + color(4) = 22,
        // width at offset 22..25.
        val nanWidth = bytes.copyOfRange(0, bytes.size)
        nanWidth[22] = 0x00.toByte()
        nanWidth[23] = 0x00.toByte()
        nanWidth[24] = 0xC0.toByte() // NaN bits (quiet NaN)
        nanWidth[25] = 0x7F.toByte()
        assertNull("NaN width", PageFile.decode(nanWidth))

        // +Infinity in x of the first point. Offset: header(18) + color(4) + width(4) + pointCount(4) = 30,
        // x at offset 30..33.
        val infX = bytes.copyOfRange(0, bytes.size)
        infX[30] = 0x00.toByte()
        infX[31] = 0x00.toByte()
        infX[32] = 0x80.toByte() // +Infinity bits
        infX[33] = 0x7F.toByte()
        assertNull("+Infinity x", PageFile.decode(infX))
    }

    @Test
    public fun veryLongStrokeRoundTrips() {
        val pointCount = 10_000
        val points = List(pointCount) { pt(it.toFloat(), (it * 0.5f).toFloat()) }
        val strokes = listOf(StrokeData(0xFF000000.toInt(), 2.0f, points))
        val bytes = PageFile.encode(strokes)
        assertEquals(
            "encoded size",
            PageFile.HEADER_SIZE + PageFile.STROKE_HEADER_SIZE + pointCount * PageFile.POINT_SIZE_V5 + PageFile.TEXT_COUNT_SIZE,
            bytes.size
        )
        val decoded = PageFile.decode(bytes)
        assertTrue("decode succeeded", decoded != null)
        assertEquals(1, decoded!!.strokes.size)
        assertEquals(pointCount, decoded.strokes[0].points.size)
        assertEquals(0f, decoded.strokes[0].points[0].x, 0.001f)
        assertEquals((pointCount - 1).toFloat(), decoded.strokes[0].points.last().x, 0.001f)
    }

    @Test
    public fun decodeNeverThrowsOnGarbage() {
        val garbage = listOf(
            byteArrayOf(),
            byteArrayOf(0x4E, 0x4F, 0x41, 0x54), // magic only
            ByteArray(100),
            byteArrayOf(0x6E, 0x6F, 0x74, 0x20, 0x61, 0x20, 0x70, 0x61, 0x67, 0x65, 0x20, 0x66, 0x69, 0x6C, 0x65) // "not a page file"
        )
        for (g in garbage) {
            var threw = false
            try {
                PageFile.decode(g)
            } catch (_: Exception) {
                threw = true
            }
            assertFalse("decode must never throw for ${g.size} bytes", threw)
        }
    }

    @Test
    public fun encodeRespectsLimits() {
        // Too many strokes.
        val manyStrokes = List(PageFile.MAX_STROKE_COUNT + 1) {
            StrokeData(0, 1f, emptyList())
        }
        var threw = false
        try {
            PageFile.encode(manyStrokes)
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("encode rejects too many strokes", threw)

        // Too many points in one stroke.
        val manyPoints = List(PageFile.MAX_POINT_COUNT + 1) { pt(0f, 0f) }
        threw = false
        try {
            PageFile.encode(listOf(StrokeData(0, 1f, manyPoints)))
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("encode rejects too many points", threw)
    }

    @Test
    public fun v4RoundTripWithMathItem() {
        val strokes = emptyList<StrokeData>()
        val texts = listOf(
            TextItem("\\frac{1}{2} \\Delta", 35f, 7, ItemKind.MATH),
            TextItem("plain text", 10f, 5, ItemKind.TEXT)
        )
        val bytes = PageFile.encode(strokes, texts)
        val decoded = PageFile.decode(bytes)
        assertTrue("decode succeeded", decoded != null)
        assertEquals(2, decoded!!.texts.size)
        assertEquals(ItemKind.MATH, decoded.texts[0].kind)
        assertEquals("\\frac{1}{2} \\Delta", decoded.texts[0].text)
        assertEquals(35f, decoded.texts[0].x, 0.0001f)
        assertEquals(7, decoded.texts[0].lineIndex)
        assertEquals(ItemKind.TEXT, decoded.texts[1].kind)
        assertEquals("plain text", decoded.texts[1].text)
    }

    @Test
    public fun v3FileStillDecodes() {
        // Hand-craft a version 3 file: no kind byte in text items.
        val text = "hello"
        val bytes = text.encodeToByteArray()
        val buf = ByteArray(18 + 4 + 12 + bytes.size)
        byteArrayOf(0x4E, 0x4F, 0x41, 0x54).copyInto(buf, 0) // "NOAT"
        buf[4] = 3; buf[5] = 0 // version 3
        // page width/height f32 (zeros are fine for the decode path's range check? no: lineIndex must be <= last ruled line)
        writeF32(buf, 6, PAGE_WIDTH)
        writeF32(buf, 10, PAGE_HEIGHT)
        writeU32(buf, 14, 0) // strokeCount
        writeU32(buf, 18, 1) // textCount
        writeF32(buf, 22, 10f) // x
        writeU32(buf, 26, 5) // lineIndex
        writeU32(buf, 30, bytes.size.toLong()) // byteLength
        bytes.copyInto(buf, 34)
        val decoded = PageFile.decode(buf)
        assertTrue("v3 decode succeeded", decoded != null)
        assertEquals(1, decoded!!.texts.size)
        assertEquals(ItemKind.TEXT, decoded.texts[0].kind) // no kind byte -> TEXT
        assertEquals("hello", decoded.texts[0].text)
        assertEquals(10f, decoded.texts[0].x, 0.0001f)
        assertEquals(5, decoded.texts[0].lineIndex)
    }

    @Test
    public fun v5EncodesAndDecodesWidthBytes() {
        // Version 5 stores a width byte per point; round trip keeps them.
        val strokes = listOf(
            StrokeData(0xFF000000.toInt(), 1.0f, listOf(
                StrokePoint(0f, 0f, 10),
                StrokePoint(10f, 10f, 200),
                StrokePoint(20f, 0f, 255)
            ))
        )
        val bytes = PageFile.encode(strokes)
        val decoded = PageFile.decode(bytes)
        assertTrue("v5 decode succeeded", decoded != null)
        assertEquals(1, decoded!!.strokes.size)
        val pts = decoded.strokes[0].points
        assertEquals(3, pts.size)
        assertEquals(10, pts[0].widthByte)
        assertEquals(200, pts[1].widthByte)
        assertEquals(255, pts[2].widthByte)
        assertEquals(0f, pts[0].x, 0.0001f)
        assertEquals(0f, pts[0].y, 0.0001f)
        assertEquals(10f, pts[1].x, 0.0001f)
        assertEquals(10f, pts[1].y, 0.0001f)
    }

    @Test
    public fun v4StrokeDecodesWithMidRangeWidthByte() {
        // A version 4 file (no width bytes) decodes every point with the
        // mid-range byte 128 (base width), rendering like before.
        val buf = ByteArray(18 + 12 + 16 + 4) // header + 1 stroke header + 2 points * 8 + textCount
        byteArrayOf(0x4E, 0x4F, 0x41, 0x54).copyInto(buf, 0) // "NOAT"
        buf[4] = 4; buf[5] = 0 // version 4
        writeF32(buf, 6, PAGE_WIDTH)
        writeF32(buf, 10, PAGE_HEIGHT)
        writeU32(buf, 14, 1) // strokeCount
        val p = 18
        writeInt32(buf, p, 0xFF000000.toInt()) // color
        writeF32(buf, p + 4, 1.0f) // width
        writeU32(buf, p + 8, 2) // pointCount
        // point 0: (0,0)
        writeF32(buf, p + 12, 0f)
        writeF32(buf, p + 16, 0f)
        // point 1: (10,10)
        writeF32(buf, p + 20, 10f)
        writeF32(buf, p + 24, 10f)
        writeU32(buf, p + 28, 0) // textCount
        val decoded = PageFile.decode(buf)
        assertTrue("v4 decode succeeded", decoded != null)
        assertEquals(1, decoded!!.strokes.size)
        val pts = decoded.strokes[0].points
        assertEquals(2, pts.size)
        // No width byte in v4 -> mid-range 128 (base width).
        assertEquals(SpeedWidth.BASE_BYTE, pts[0].widthByte)
        assertEquals(SpeedWidth.BASE_BYTE, pts[1].widthByte)
    }

    private fun writeF32(b: ByteArray, off: Int, value: Float) {
        val bits = java.lang.Float.floatToRawIntBits(value)
        b[off] = (bits and 0xFF).toByte()
        b[off + 1] = ((bits shr 8) and 0xFF).toByte()
        b[off + 2] = ((bits shr 16) and 0xFF).toByte()
        b[off + 3] = ((bits shr 24) and 0xFF).toByte()
    }

    private fun writeU32(b: ByteArray, off: Int, value: Long) {
        b[off] = (value and 0xFF).toByte()
        b[off + 1] = ((value shr 8) and 0xFF).toByte()
        b[off + 2] = ((value shr 16) and 0xFF).toByte()
        b[off + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun writeInt32(b: ByteArray, off: Int, value: Int) {
        writeU32(b, off, value.toLong() and 0xFFFFFFFFL)
    }

    @Test
    public fun invalidMathKindRejected() {
        val texts = listOf(TextItem("x", 10f, 5, ItemKind.TEXT))
        val bytes = PageFile.encode(emptyList(), texts)
        // Kind byte sits right after byteLength: offset 22 + 12 = 34.
        bytes[34] = 9 // not 0 or 1
        assertNull("invalid kind rejected", PageFile.decode(bytes.copyOfRange(0, bytes.size)))
    }
}
