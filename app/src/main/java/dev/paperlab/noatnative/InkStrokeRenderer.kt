package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import kotlin.math.max
import kotlin.math.min

/**
 * Ink-backed [StrokeRenderer] over plain Android Canvas.
 *
 * Finished strokes live in [Ink] as retained [Path]s, each built once at
 * commit time from the Ramer–Douglas–Peucker simplified point list
 * ([Simplify], tolerance 0.4 px; first and last points kept). [drawFinished]
 * draws the stored paths with no rebuilding and no list copies per frame,
 * skipping strokes whose bounds `canvas.quickReject`s. The live stroke is
 * built incrementally in [livePath] with no per-event list copies.
 */
class InkStrokeRenderer : StrokeRenderer {
    private val ink = Ink()
    private val livePath = Path()
    private val livePoints = ArrayList<PointF>()
    private val color = 0xFF000000.toInt()
    private val width = 2.0f

    /** Bounds of points added since the last [takeDirtyBounds], expanded by [width]. */
    private val dirtyBounds = RectF()

    private val finishedPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private var inputDelayMs = 0L
    private var pointCountRawTotal = 0
    private var pointCountKeptTotal = 0

    override fun beginStroke(point: PointF, eventTime: Long) {
        livePath.reset()
        livePoints.clear()
        dirtyBounds.setEmpty()
        livePath.moveTo(point.x, point.y)
        livePoints.add(point)
        expandDirty(point.x, point.y)
    }

    override fun addPoint(point: PointF) {
        livePath.lineTo(point.x, point.y)
        livePoints.add(point)
        expandDirty(point.x, point.y)
    }

    override fun commitStroke(eventTime: Long) {
        inputDelayMs = SystemClock.uptimeMillis() - eventTime
        if (!livePath.isEmpty) {
            // Simplify before building the retained path; keep first and last points.
            val kept = Simplify.simplify(
                livePoints,
                Simplify.DEFAULT_TOLERANCE_PX,
                { it.x },
                { it.y }
            )
            val path = Path().apply {
                moveTo(kept[0].x, kept[0].y)
                for (i in 1 until kept.size) {
                    lineTo(kept[i].x, kept[i].y)
                }
            }
            ink.add(
                FinishedStrokeGeometry(
                    path,
                    color,
                    width,
                    strokeBounds(kept, width),
                    livePoints.size,
                    kept.size
                )
            )
            pointCountRawTotal += livePoints.size
            pointCountKeptTotal += kept.size
        }
        livePath.reset()
        livePoints.clear()
        dirtyBounds.setEmpty()
    }

    override fun clear() {
        ink.clear()
        livePath.reset()
        livePoints.clear()
        dirtyBounds.setEmpty()
        inputDelayMs = 0L
        pointCountRawTotal = 0
        pointCountKeptTotal = 0
    }

    override fun cancelStroke() {
        // Discard the in-progress stroke without committing it as finished;
        // a cancelled touch is not a completed stroke.
        livePath.reset()
        livePoints.clear()
        dirtyBounds.setEmpty()
    }

    override val finishedStrokes: List<FinishedStrokeGeometry>
        get() = ink.all

    override val inProgressPath: Path
        get() = livePath

    override val lastInputDelayMs: Long
        get() = inputDelayMs

    override val pointCountRaw: Int
        get() = pointCountRawTotal

    override val pointCountKept: Int
        get() = pointCountKeptTotal

    /** Returns the accumulated dirty rect and resets it. */
    override fun takeDirtyBounds(): RectF {
        val result = RectF(dirtyBounds)
        dirtyBounds.setEmpty()
        return result
    }

    override fun drawFinished(canvas: Canvas) {
        for (s in ink.all) {
            if (canvas.quickReject(s.bounds)) continue
            finishedPaint.color = s.color
            finishedPaint.strokeWidth = s.width
            canvas.drawPath(s.path, finishedPaint)
        }
    }

    private fun expandDirty(x: Float, y: Float) {
        // Expanded by the stroke width so the round cap/join rendering around
        // each point is covered by the invalidation.
        if (dirtyBounds.isEmpty) {
            dirtyBounds.set(x - width, y - width, x + width, y + width)
        } else {
            dirtyBounds.left = min(dirtyBounds.left, x - width)
            dirtyBounds.top = min(dirtyBounds.top, y - width)
            dirtyBounds.right = max(dirtyBounds.right, x + width)
            dirtyBounds.bottom = max(dirtyBounds.bottom, y + width)
        }
    }

    /** Bounding rect of [points], expanded by half the stroke width. */
    private fun strokeBounds(points: List<PointF>, width: Float): RectF {
        var minX = points[0].x
        var maxX = points[0].x
        var minY = points[0].y
        var maxY = points[0].y
        for (i in 1 until points.size) {
            val p = points[i]
            minX = min(minX, p.x)
            maxX = max(maxX, p.x)
            minY = min(minY, p.y)
            maxY = max(maxY, p.y)
        }
        val half = width / 2f
        return RectF(minX - half, minY - half, maxX + half, maxY + half)
    }
}
