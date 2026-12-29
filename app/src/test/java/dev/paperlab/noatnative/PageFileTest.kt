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
        val v4 = bytes.copyOfRange(0, bytes.size)
        v4[4] = 4
        assertNull("version 4", PageFile.decode(v4))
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
            PageFile.HEADER_SIZE + PageFile.STROKE_HEADER_SIZE + pointCount * 8 + PageFile.TEXT_COUNT_SIZE,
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
}
