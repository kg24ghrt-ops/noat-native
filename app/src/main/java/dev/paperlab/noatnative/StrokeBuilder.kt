package dev.paperlab.noatnative

import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Builds the retained geometry of one finished stroke: bounds, drawing
 * chunks and the [FinishedStrokeGeometry] itself. Built once at commit and
 * at load; kept out of [CanvasStrokeRenderer] so that file stays focused on
 * live input, eraser batching and drawing.
 *
 * All coordinates are page units (B5 PDF points).
 *
 * Finished strokes are drawn as variable-width outlines: one retained
 * [Path] per chunk, built once and drawn FILL with antialiasing. Each chunk's
 * bounds are inflated by the chunk's maximum half width so culling never
 * clips the drawn outline.
 */
object StrokeBuilder {

    /**
     * Builds one retained outline [Path] (FILL) for [chunkPts] with per-point
     * [widthBytes] (parallel to [chunkPts]). The path is a single closed loop
     * produced by [OutlineOps]: round start cap, left/right sides as smooth
     * midpoint-quadratic curves through the offset edge points (inner-rail
     * joins — cusp clip — on the inside of tight turns), round end cap. Kept-point control
     * points are never used, so the edge does not bend back toward the spine.
     * A single point becomes a filled round dot.
     */
    fun buildOutlinePath(chunkPts: List<PointF>, widthBytes: List<Int>): Path {
        val n = chunkPts.size
        val path = Path()
        if (n == 0) return path

        val pts = chunkPts.map { StrokeOutline.Pt(it.x, it.y) }
        val outline = StrokeOutline.build(pts, widthBytes)
        if (outline.isEmpty) return path

        if (n == 1) {
            // Filled round dot for a single-point / zero-length stroke.
            val r = outline.startRadius
            val c = outline.startCenter
            path.addOval(c.x - r, c.y - r, c.x + r, c.y + r, Path.Direction.CW)
            return path
        }

        for (op in OutlineOps.build(outline)) {
            when (op) {
                is OpMoveTo -> path.moveTo(op.x, op.y)
                is OpLineTo -> path.lineTo(op.x, op.y)
                is OpQuadTo -> path.quadTo(op.cx, op.cy, op.x, op.y)
                is OpArc -> {
                    val oval = RectF(
                        op.centerX - op.radius, op.centerY - op.radius,
                        op.centerX + op.radius, op.centerY + op.radius
                    )
                    path.arcTo(oval, op.startAngleDeg, op.sweepAngleDeg)
                }
                is OpClose -> path.close()
            }
        }
        return path
    }

    /**
     * Bounding rect of [points], expanded by the maximum half width so the
     * drawn outline (with its round caps/joins) is fully contained.
     */
    fun strokeBounds(points: List<PointF>, widthBytes: List<Int>): RectF {
        val pure = strokeBounds(points, widthBytes, { it.x }, { it.y })
            ?: return RectF(0f, 0f, 0f, 0f)
        return RectF(pure.minX, pure.minY, pure.maxX, pure.maxY)
    }

    /**
     * Pure bounding box of [points] expanded by the maximum half width, as
     * plain Floats with no Android types.
     */
    fun <P> strokeBounds(
        points: List<P>,
        widthBytes: List<Int>,
        x: (P) -> Float,
        y: (P) -> Float
    ): StrokeBounds? {
        if (points.isEmpty()) return null
        var minX = x(points[0])
        var maxX = minX
        var minY = y(points[0])
        var maxY = minY
        var maxHalf = 0f
        for (i in points.indices) {
            val px = x(points[i])
            val py = y(points[i])
            minX = min(minX, px)
            maxX = max(maxX, px)
            minY = min(minY, py)
            maxY = max(maxY, py)
            if (i < widthBytes.size) {
                maxHalf = max(maxHalf, SpeedWidth.byteToHalfWidthPt(widthBytes[i]))
            }
        }
        return StrokeBounds(minX - maxHalf, minY - maxHalf, maxX + maxHalf, maxY + maxHalf)
    }

    /**
     * Splits [pts] into [DrawChunk]s whose bounds stay within
     * [CHUNK_MAX_EXTENT_PT]. Each chunk's bounds are expanded by the chunk's
     * own maximum half width (from [widthBytes], parallel to [pts]), so a
     * loaded stroke whose widths differ from the pen width still gets
     * correctly expanded chunks.
     */
    fun buildDrawChunks(pts: List<PointF>, widthBytes: List<Int>): List<DrawChunk> {
        val n = pts.size
        if (n == 0) return emptyList()

        // Stage 1: subdivide segments longer than CHUNK_MAX_EXTENT_PT into
        // equal parts (interpolated points take the destination width, which
        // is conservative for bounds inflation).
        val flatPts = ArrayList<PointF>(n)
        val flatW = ArrayList<Int>(n)
        flatPts.add(pts[0])
        flatW.add(if (0 < widthBytes.size) widthBytes[0] else SpeedWidth.BASE_BYTE)
        for (i in 1 until n) {
            val x0 = pts[i - 1].x
            val y0 = pts[i - 1].y
            val x1 = pts[i].x
            val y1 = pts[i].y
            val dx = x1 - x0
            val dy = y1 - y0
            val len = sqrt(dx * dx + dy * dy)
            if (len > CHUNK_MAX_EXTENT_PT) {
                val parts = ceil((len / CHUNK_MAX_EXTENT_PT).toDouble()).toInt()
                val w = if (i < widthBytes.size) widthBytes[i] else SpeedWidth.BASE_BYTE
                for (k in 1 until parts) {
                    val t = k / parts.toFloat()
                    flatPts.add(PointF(x0 + dx * t, y0 + dy * t))
                    flatW.add(w)
                }
            }
            flatPts.add(pts[i])
            flatW.add(if (i < widthBytes.size) widthBytes[i] else SpeedWidth.BASE_BYTE)
        }

        // Stage 2: greedy accumulation by extent, sharing boundary points.
        val chunks = ArrayList<DrawChunk>()
        var currentPts = ArrayList<PointF>()
        var currentW = ArrayList<Int>()
        currentPts.add(flatPts[0])
        currentW.add(flatW[0])
        var minX = flatPts[0].x
        var maxX = minX
        var minY = flatPts[0].y
        var maxY = minY
        var maxHalf = SpeedWidth.byteToHalfWidthPt(flatW[0])

        for (i in 1 until flatPts.size) {
            val px = flatPts[i].x
            val py = flatPts[i].y
            val nextMinX = min(minX, px)
            val nextMaxX = max(maxX, px)
            val nextMinY = min(minY, py)
            val nextMaxY = max(maxY, py)
            if (nextMaxX - nextMinX <= CHUNK_MAX_EXTENT_PT && nextMaxY - nextMinY <= CHUNK_MAX_EXTENT_PT) {
                currentPts.add(flatPts[i])
                currentW.add(flatW[i])
                minX = nextMinX
                maxX = nextMaxX
                minY = nextMinY
                maxY = nextMaxY
                maxHalf = max(maxHalf, SpeedWidth.byteToHalfWidthPt(flatW[i]))
            } else {
                chunks.add(DrawChunk(
                    buildOutlinePath(currentPts, currentW),
                    RectF(minX - maxHalf, minY - maxHalf, maxX + maxHalf, maxY + maxHalf)
                ))
                val boundary = flatPts[i - 1]
                currentPts = ArrayList(2)
                currentW = ArrayList(2)
                currentPts.add(boundary)
                currentW.add(flatW[i - 1])
                currentPts.add(flatPts[i])
                currentW.add(flatW[i])
                minX = min(boundary.x, px)
                maxX = max(boundary.x, px)
                minY = min(boundary.y, py)
                maxY = max(boundary.y, py)
                maxHalf = max(
                    SpeedWidth.byteToHalfWidthPt(flatW[i - 1]),
                    SpeedWidth.byteToHalfWidthPt(flatW[i])
                )
            }
        }
        chunks.add(DrawChunk(
            buildOutlinePath(currentPts, currentW),
            RectF(minX - maxHalf, minY - maxHalf, maxX + maxHalf, maxY + maxHalf)
        ))
        return chunks
    }

    /**
     * Builds one [FinishedStrokeGeometry] from kept [pts] and their per-point
     * [widthBytes]: bounds, outline drawing chunks, and the stored width byte
     * per kept point. [pointCountRaw] / [pointCountKept] are passed in because
     * they differ (raw = input count, kept = simplified count).
     */
    fun geometry(
        pts: List<PointF>,
        widthBytes: List<Int>,
        color: Int,
        width: Float,
        pointCountRaw: Int,
        pointCountKept: Int
    ): FinishedStrokeGeometry {
        val bounds = if (pts.isEmpty()) RectF(0f, 0f, 0f, 0f) else strokeBounds(pts, widthBytes)
        return FinishedStrokeGeometry(
            color,
            width,
            bounds,
            pts,
            pointCountRaw,
            pointCountKept,
            widthBytes,
            maxHalfWidth(pts, widthBytes),
            buildDrawChunks(pts, widthBytes)
        )
    }

    /** Maximum half width over [pts] (from [widthBytes], default base width). */
    private fun maxHalfWidth(pts: List<PointF>, widthBytes: List<Int>): Float {
        var maxHalf = 0f
        for (i in pts.indices) {
            if (i < widthBytes.size) {
                maxHalf = max(maxHalf, SpeedWidth.byteToHalfWidthPt(widthBytes[i]))
            }
        }
        return maxHalf
    }
}
