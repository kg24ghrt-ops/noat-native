package dev.paperlab.noatnative

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * One point in page coordinates. Pure Kotlin: no Android types.
 *
 * [widthByte] is the per-point speed-width byte (0..255) introduced in file
 * format version 5: 128 = base width, 0 = minimum (0.6x), 255 = maximum
 * (1.4x). Versions 2-4 have no per-point width and decode with the mid-range
 * byte 128 (base width), rendering like before.
 */
data class StrokePoint(val x: Float, val y: Float, val widthByte: Int = SpeedWidth.BASE_BYTE)

/**
 * One finished stroke as stored on disk: the color and width used to draw it,
 * and the kept (simplified) points with their per-point width bytes.
 */
data class StrokeData(val color: Int, val width: Float, val points: List<StrokePoint>)

/**
 * The on-disk page format, version 5 (see [docs/FORMAT.md]):
 *
 *   magic "NOAT" (4 bytes), version u16 (= 5), pageWidth f32, pageHeight f32,
 *   strokeCount u32, per stroke: color i32 (ARGB), width f32, pointCount u32,
 *   then pointCount * (x f32, y f32, widthByte u8), then textCount u32, then
 *   per text item: x f32, lineIndex u32, byteLength u32, kind u8 (0 = text,
 *   1 = math), byteLength UTF-8 bytes, all little-endian.
 *
 * Writers emit version 5. Readers accept version 5, version 4, version 3 and
 * version 2 (v2 has no text section and decodes to zero text items; v3 has no
 * kind byte and decodes all text items as kind TEXT); version 1 files are
 * rejected, as is any v4+ item whose kind is not 0 or 1: [decode] returns
 * null for them. Strokes from versions 2-4 have no per-point width byte and
 * decode with the mid-range byte 128 (base width), so they render like
 * before.
 *
 * Limits (readers reject anything larger):
 *   - [MAX_STROKE_COUNT] = 100_000 strokes
 *   - [MAX_POINT_COUNT] = 1_000_000 points per stroke
 *   - [MAX_TEXT_COUNT] = 10_000 text items
 *   - [MAX_TEXT_BYTES] = 20_000 UTF-8 bytes per text item (math sources are
 *     limited to MAX_MATH_CHARS = 1000 characters by the input filter, i.e.
 *     at most 4_000 UTF-8 bytes, so they always fit)
 *   - every text item's lineIndex within FIRST_RULED_LINE_INDEX .. last ruled
 *     line of the file's own page height, x finite, kind 0 or 1
 *   - every float (page dimensions, width, point coordinate) must be finite.
 *
 * [encode] never fails for in-limit input. [decode] never throws: it returns
 * null for bad magic, unknown version, truncated data, oversized counts,
 * non-finite floats, out-of-range line indices, invalid kind, or invalid
 * UTF-8 (strict decoder, REPORT).
 */
object PageFile {

    private val MAGIC_BYTES: ByteArray = byteArrayOf(0x4E, 0x4F, 0x41, 0x54) // "NOAT" ASCII
    private const val VERSION: Int = 5
    internal const val HEADER_SIZE: Int = 4 + 2 + 4 + 4 + 4 // magic + version + pageWidth + pageHeight + strokeCount
    internal const val STROKE_HEADER_SIZE: Int = 4 + 4 + 4 // color + width + pointCount
    /** Per-point data size: x f32 + y f32 + widthByte u8 (version 5). */
    internal const val POINT_SIZE_V5: Int = 4 + 4 + 1
    /** Per-point data size for versions 2-4: x f32 + y f32 (no width byte). */
    internal const val POINT_SIZE_V24: Int = 4 + 4
    internal const val TEXT_COUNT_SIZE: Int = 4
    /** x + lineIndex + byteLength + kind (version 4+ only). */
    internal const val TEXT_ITEM_HEADER_SIZE: Int = 4 + 4 + 4 + 1

    /** Kind byte: typed text. Versions 2 and 3 decode all items as this. */
    internal const val ITEM_KIND_TEXT: Int = 0
    /** Kind byte: math (LaTeX source). */
    internal const val ITEM_KIND_MATH: Int = 1

    /** Maximum number of strokes a reader accepts. */
    const val MAX_STROKE_COUNT: Int = 100_000

    /** Maximum number of points per stroke a reader accepts. */
    const val MAX_POINT_COUNT: Int = 1_000_000

    /** Maximum number of text items a reader accepts. */
    const val MAX_TEXT_COUNT: Int = 10_000

    /** Maximum UTF-8 byte length of one text item a reader accepts. */
    const val MAX_TEXT_BYTES: Int = 20_000

    /**
     * Decoded page: the sheet dimensions from the file header, the strokes
     * and the typed text items (empty for version 2 files).
     */
    data class PageData(val pageWidth: Float, val pageHeight: Float, val strokes: List<StrokeData>, val texts: List<TextItem>)

    fun encode(strokes: List<StrokeData>): ByteArray = encode(strokes, emptyList())

    /** Encodes [strokes] plus [texts] as a version 4 page file. */
    fun encode(strokes: List<StrokeData>, texts: List<TextItem>): ByteArray {
        require(strokes.size <= MAX_STROKE_COUNT) {
            "strokeCount ${strokes.size} > $MAX_STROKE_COUNT"
        }
        require(texts.size <= MAX_TEXT_COUNT) {
            "textCount ${texts.size} > $MAX_TEXT_COUNT"
        }
        for (t in texts) validateTextItem(t)
        val textBytes = texts.map { it.text.encodeToByteArray() }
        val size = HEADER_SIZE +
            strokes.sumOf { STROKE_HEADER_SIZE + it.points.size * POINT_SIZE_V5 } +
            TEXT_COUNT_SIZE +
            texts.sumOf { TEXT_ITEM_HEADER_SIZE + it.text.encodeToByteArray().size }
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
                require(pt.widthByte in 0..255) {
                    "widthByte ${pt.widthByte} out of range 0..255"
                }
                writeFloat32(buf, p, pt.x)
                p += 4
                writeFloat32(buf, p, pt.y)
                p += 4
                writeUInt8(buf, p, pt.widthByte)
                p += 1
            }
        }
        writeUInt32(buf, p, texts.size.toLong())
        p += TEXT_COUNT_SIZE
        for ((i, item) in texts.withIndex()) {
            val bytes = textBytes[i]
            writeFloat32(buf, p, item.x)
            p += 4
            writeUInt32(buf, p, item.lineIndex.toLong())
            p += 4
            writeUInt32(buf, p, bytes.size.toLong())
            p += 4
            writeUInt8(buf, p, item.kind.ordinal)
            p += 1
            bytes.copyInto(buf, p)
            p += bytes.size
        }
        return buf
    }

    /**
     * Decodes [bytes] as a page file, or null when it is invalid: bad magic,
     * unknown version (including version 1), truncation, oversized counts,
     * non-finite floats, out-of-range text line indices, or invalid UTF-8.
     * Version 2 files decode with zero text items. Never throws.
     */
    fun decode(bytes: ByteArray): PageData? {
        if (bytes.size < HEADER_SIZE) return null
        for (i in MAGIC_BYTES.indices) {
            if (bytes[i] != MAGIC_BYTES[i]) return null
        }
        val version = readUInt16(bytes, 4)
        if (version != VERSION && version != 4 && version != 3 && version != 2) return null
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
            val pointStride = if (version == VERSION) POINT_SIZE_V5 else POINT_SIZE_V24
            val pointsStart = p + STROKE_HEADER_SIZE
            if (bytes.size.toLong() - pointsStart < pointCount.toLong() * pointStride) return null
            val points = MutableList(pointCount.toInt()) { StrokePoint(0f, 0f, SpeedWidth.BASE_BYTE) }
            var pp = pointsStart
            for (j in 0 until pointCount.toInt()) {
                val x = java.lang.Float.intBitsToFloat(readInt32(bytes, pp))
                pp += 4
                val y = java.lang.Float.intBitsToFloat(readInt32(bytes, pp))
                pp += 4
                if (!x.isFinite() || !y.isFinite()) return null
                val widthByte = if (version == VERSION) readUInt8(bytes, pp) else SpeedWidth.BASE_BYTE
                pp += if (version == VERSION) 1 else 0
                points[j] = StrokePoint(x, y, widthByte)
            }
            p = pp
            strokes[i] = StrokeData(color, width, points)
        }
        if (version == 2) {
            // Version 2 has no text section: zero text items, trailing bytes allowed.
            return PageData(pageWidth, pageHeight, strokes, emptyList())
        }
        return decodeTexts(bytes, p, pageHeight, version)?.let { texts ->
            PageData(pageWidth, pageHeight, strokes, texts)
        }
    }

    /**
     * Decodes the text section starting at [start]. [version] (3, 4 or 5) decides
     * whether each item block carries the kind byte: version 3 items have no
     * kind and decode as [ItemKind.TEXT]; versions 4 and 5 items carry a kind u8
     * after byteLength and any other kind value rejects the file. Returns null on
     * truncation, oversized counts, non-finite x, out-of-range lineIndex,
     * invalid kind or invalid UTF-8. Never throws.
     */
    private fun decodeTexts(
        bytes: ByteArray,
        start: Int,
        pageHeight: Float,
        version: Int
    ): List<TextItem>? {
        if (bytes.size.toLong() - start < TEXT_COUNT_SIZE) return null
        val textCount = readUInt32(bytes, start)
        if (textCount > MAX_TEXT_COUNT) return null
        // Version 3 items have no kind byte; versions 4 and 5 items do.
        val itemHeader = if (version >= 4) TEXT_ITEM_HEADER_SIZE else TEXT_ITEM_HEADER_SIZE - 1
        if (bytes.size.toLong() - (start + TEXT_COUNT_SIZE) < textCount.toLong() * itemHeader.toLong()) {
            return null
        }
        val lastLine = floorLineIndex(pageHeight)
        val texts = ArrayList<TextItem>(textCount.toInt())
        var p = (start + TEXT_COUNT_SIZE).toInt()
        for (i in 0 until textCount.toInt()) {
            if (bytes.size.toLong() - p < itemHeader) return null
            val x = java.lang.Float.intBitsToFloat(readInt32(bytes, p))
            if (!x.isFinite()) return null
            val lineIndex = readUInt32(bytes, p + 4)
            if (lineIndex < FIRST_RULED_LINE_INDEX || lineIndex > lastLine) return null
            val byteLength = readUInt32(bytes, p + 8)
            if (byteLength > MAX_TEXT_BYTES) return null
            val kind = when {
                version >= 4 -> readUInt8(bytes, p + 12)
                else -> ITEM_KIND_TEXT
            }
            if (kind != ITEM_KIND_TEXT && kind != ITEM_KIND_MATH) return null
            val textStart = p + itemHeader
            if (bytes.size.toLong() - textStart < byteLength) return null
            val text = decodeUtf8(bytes, textStart, byteLength.toInt()) ?: return null
            texts.add(TextItem(text, x, lineIndex.toInt(), if (kind == ITEM_KIND_MATH) ItemKind.MATH else ItemKind.TEXT))
            p = textStart + byteLength.toInt()
        }
        return texts
    }

    /** Last ruled-line index of a page of height [pageHeight]. Pure. */
    private fun floorLineIndex(pageHeight: Float): Long =
        kotlin.math.floor(pageHeight / RULING_SPACING_PT).toLong()

    /**
     * Strict UTF-8 decode of [length] bytes at [offset]: returns null on any
     * malformed input (REPORT, never replacement chars). Never throws.
     */
    private fun decodeUtf8(bytes: ByteArray, offset: Int, length: Int): String? {
        if (length == 0) return ""
        return try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, offset, length))
                .toString()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Validates one text item for encoding (limits and finite x) and returns
     * it. Throws IllegalArgumentException for out-of-limit input; [encode]
     * never fails for in-limit input.
     */
    private fun validateTextItem(item: TextItem): TextItem {
        require(item.x.isFinite()) { "text x is not finite" }
        val lastLine = floorLineIndex(PAGE_HEIGHT)
        require(item.lineIndex >= FIRST_RULED_LINE_INDEX && item.lineIndex <= lastLine) {
            "text lineIndex ${item.lineIndex} out of range"
        }
        val bytes = item.text.encodeToByteArray()
        require(bytes.size <= MAX_TEXT_BYTES) {
            "text byteLength ${bytes.size} > $MAX_TEXT_BYTES"
        }
        return item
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

    private fun writeUInt8(b: ByteArray, off: Int, value: Int) {
        b[off] = (value and 0xFF).toByte()
    }

    private fun readUInt8(b: ByteArray, off: Int): Int = b[off].toInt() and 0xFF

    private fun writeFloat32(b: ByteArray, off: Int, value: Float) {
        writeInt32(b, off, java.lang.Float.floatToRawIntBits(value))
    }
}