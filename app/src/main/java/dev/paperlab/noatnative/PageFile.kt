package dev.paperlab.noatnative

/**
 * One point in page coordinates. Pure Kotlin: no Android types.
 */
data class StrokePoint(val x: Float, val y: Float)

/**
 * One finished stroke as stored on disk: the color and width used to draw it,
 * and the kept (simplified) points.
 */
data class StrokeData(val color: Int, val width: Float, val points: List<StrokePoint>)

/**
 * The on-disk page format, version 2 (see [docs/FORMAT.md]):
 *
 *   magic "NOAT" (4 bytes), version u16 (= 2), pageWidth f32, pageHeight f32,
 *   strokeCount u32, per stroke: color i32 (ARGB), width f32, pointCount u32,
 *   then pointCount * (x f32, y f32), all little-endian.
 *
 * Version 1 files are rejected: [decode] returns null for them.
 *
 * Limits (readers reject anything larger):
 *   - [MAX_STROKE_COUNT] = 100_000 strokes
 *   - [MAX_POINT_COUNT] = 1_000_000 points per stroke
 *   - every float (page dimensions, width and point coordinate) must be finite.
 *
 * [encode] never fails for in-limit input. [decode] never throws: it returns
 * null for bad magic, unknown version, truncated data, oversized counts, or
 * non-finite floats.
 */
object PageFile {

    private val MAGIC_BYTES: ByteArray = byteArrayOf(0x4E, 0x4F, 0x41, 0x54) // "NOAT" ASCII
    private const val VERSION: Int = 2
    internal const val HEADER_SIZE: Int = 4 + 2 + 4 + 4 + 4 // magic + version + pageWidth + pageHeight + strokeCount
    internal const val STROKE_HEADER_SIZE: Int = 4 + 4 + 4 // color + width + pointCount

    /** Maximum number of strokes a reader accepts. */
    const val MAX_STROKE_COUNT: Int = 100_000

    /** Maximum number of points per stroke a reader accepts. */
    const val MAX_POINT_COUNT: Int = 1_000_000

    /**
     * Decoded page: the sheet dimensions from the file header plus the strokes.
     */
    data class PageData(val pageWidth: Float, val pageHeight: Float, val strokes: List<StrokeData>)

    fun encode(strokes: List<StrokeData>): ByteArray {
        require(strokes.size <= MAX_STROKE_COUNT) {
            "strokeCount ${strokes.size} > $MAX_STROKE_COUNT"
        }
        val size = HEADER_SIZE + strokes.sumOf { STROKE_HEADER_SIZE + it.points.size * 8 }
        val buf = ByteArray(size)
        var p = 0
        MAGIC_BYTES.copyInto(buf, 0)
        p += MAGIC_BYTES.size
        writeUInt16(buf, p, VERSION.toLong())
        p += 2
        writeFloat32(buf, p, PAGE_WIDTH)
        p += 4
        writeFloat32(buf, p, PAGE_HEIGHT)
        p += 4
        writeUInt32(buf, p, strokes.size.toLong())
        p += 4
        for (s in strokes) {
            require(s.points.size <= MAX_POINT_COUNT) {
                "pointCount ${s.points.size} > $MAX_POINT_COUNT"
            }
            writeInt32(buf, p, s.color)
            p += 4
            writeFloat32(buf, p, s.width)
            p += 4
            writeUInt32(buf, p, s.points.size.toLong())
            p += 4
            for (pt in s.points) {
                writeFloat32(buf, p, pt.x)
                p += 4
                writeFloat32(buf, p, pt.y)
                p += 4
            }
        }
        return buf
    }

    /**
     * Decodes [bytes] as a page file, or null when it is invalid: bad magic,
     * unknown version (including version 1), truncation, oversized counts, or
     * non-finite floats. Never throws.
     */
    fun decode(bytes: ByteArray): PageData? {
        if (bytes.size < HEADER_SIZE) return null
        for (i in MAGIC_BYTES.indices) {
            if (bytes[i] != MAGIC_BYTES[i]) return null
        }
        if (readUInt16(bytes, 4) != VERSION) return null
        val pageWidth = java.lang.Float.intBitsToFloat(readInt32(bytes, 6))
        val pageHeight = java.lang.Float.intBitsToFloat(readInt32(bytes, 10))
        if (!pageWidth.isFinite() || !pageHeight.isFinite()) return null
        val strokeCount = readUInt32(bytes, 14)
        if (strokeCount > MAX_STROKE_COUNT) return null
        // Pre-allocation guard: reject files that claim more strokes than the
        // remaining bytes can hold, before allocating the stroke list.
        if (bytes.size.toLong() < HEADER_SIZE + strokeCount.toLong() * STROKE_HEADER_SIZE.toLong()) return null
        val strokes = MutableList(strokeCount.toInt()) { StrokeData(0, 0f, emptyList()) }
        var p = HEADER_SIZE.toInt()
        for (i in strokes.indices) {
            if (bytes.size.toLong() - p < STROKE_HEADER_SIZE) return null
            val color = readInt32(bytes, p)
            val width = java.lang.Float.intBitsToFloat(readInt32(bytes, p + 4))
            if (!width.isFinite()) return null
            val pointCount = readUInt32(bytes, p + 8)
            if (pointCount > MAX_POINT_COUNT) return null
            val pointsStart = p + STROKE_HEADER_SIZE
            if (bytes.size.toLong() - pointsStart < pointCount.toLong() * 8) return null
            val points = MutableList(pointCount.toInt()) { StrokePoint(0f, 0f) }
            var pp = pointsStart
            for (j in 0 until pointCount.toInt()) {
                val x = java.lang.Float.intBitsToFloat(readInt32(bytes, pp))
                pp += 4
                val y = java.lang.Float.intBitsToFloat(readInt32(bytes, pp))
                pp += 4
                if (!x.isFinite() || !y.isFinite()) return null
                points[j] = StrokePoint(x, y)
            }
            p = pp
            strokes[i] = StrokeData(color, width, points)
        }
        return PageData(pageWidth, pageHeight, strokes)
    }

    private fun readUInt16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun readUInt32(b: ByteArray, off: Int): Long =
        (b[off].toInt() and 0xFF).toLong() or
            ((b[off + 1].toInt() and 0xFF).toLong() shl 8) or
            ((b[off + 2].toInt() and 0xFF).toLong() shl 16) or
            ((b[off + 3].toInt() and 0xFF).toLong() shl 24)

    private fun readInt32(b: ByteArray, off: Int): Int =
        b[off].toInt() and 0xFF or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    private fun writeUInt16(b: ByteArray, off: Int, value: Long) {
        b[off] = (value and 0xFF).toByte()
        b[off + 1] = (value shr 8 and 0xFF).toByte()
    }

    private fun writeUInt32(b: ByteArray, off: Int, value: Long) {
        b[off] = (value and 0xFF).toByte()
        b[off + 1] = ((value shr 8) and 0xFF).toByte()
        b[off + 2] = ((value shr 16) and 0xFF).toByte()
        b[off + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun writeInt32(b: ByteArray, off: Int, value: Int) {
        writeUInt32(b, off, value.toLong() and 0xFFFFFFFFL)
    }

    private fun writeFloat32(b: ByteArray, off: Int, value: Float) {
        writeInt32(b, off, java.lang.Float.floatToRawIntBits(value))
    }
}
