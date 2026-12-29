package dev.paperlab.noatnative

import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF

/**
 * Builds the retained geometry of one finished stroke: bounds, drawing
 * chunks and the [FinishedStrokeGeometry] itself. Built once at commit and
 * at load; kept out of [CanvasStrokeRenderer] so that file stays focused on
 * live input, eraser batching and drawing.
 *
 * All coordinates are page units (B5 PDF points).
 */
object StrokeBuilder {

    /** Builds the retained path of [pts] (moveTo + lineTo, empty path for empty input). */
    fun buildPath(pts: List<PointF>): Path =
        Path().apply {
            if (pts.isEmpty()) return@apply
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size) {
                lineTo(pts[i].x, pts[i].y)
            }
        }

    /**
     * Bounding rect of [points], expanded by half the stroke width so the
     * drawn stroke (with its round caps/joins) is fully contained.
     */
    fun strokeBounds(points: List<PointF>, width: Float): RectF {
        val pure = strokeBounds(points, width, { it.x }, { it.y })
            ?: return RectF(0f, 0f, 0f, 0f)
        return RectF(pure.minX, pure.minY, pure.maxX, pure.maxY)
    }

    /**
     * Splits [pts] into [DrawChunk]s whose bounds stay within
     * [CHUNK_MAX_EXTENT_PT]. Each chunk's bounds are expanded by
     * [strokeWidth] — the stroke's own width, not the renderer's current pen
     * width — so a loaded stroke whose width differs from the pen width still
     * gets correctly expanded chunks.
     */
    fun buildDrawChunks(pts: List<PointF>, strokeWidth: Float): List<DrawChunk> =
        chunk(pts, CHUNK_MAX_EXTENT_PT, { it.x }, { it.y }, { x, y -> PointF(x, y) }).map { cpts ->
            DrawChunk(buildPath(cpts), strokeBounds(cpts, strokeWidth))
        }

    /**
     * Builds one [FinishedStrokeGeometry] from [pts]: bounds and drawing
     * chunks. [pointCountRaw] / [pointCountKept] are passed in because they
     * differ (raw = input count, kept = simplified count).
     */
    fun geometry(
        pts: List<PointF>,
        color: Int,
        width: Float,
        pointCountRaw: Int,
        pointCountKept: Int
    ): FinishedStrokeGeometry {
        val bounds = if (pts.isEmpty()) RectF(0f, 0f, 0f, 0f) else strokeBounds(pts, width)
        return FinishedStrokeGeometry(
            color,
            width,
            bounds,
            pts,
            pointCountRaw,
            pointCountKept,
            buildDrawChunks(pts, width)
        )
    }
}