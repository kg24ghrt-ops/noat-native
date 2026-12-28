package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Rect
import android.os.SystemClock
import kotlin.math.max
import kotlin.math.min

/**
 * Canvas-backed [StrokeRenderer] over plain Android Canvas.
 *
 * Finished strokes live in [StrokeStore] as retained [Path]s, each built once
 * at commit time from the Ramer–Douglas–Peucker simplified point list
 * ([Simplify], tolerance 0.4 px; first and last points kept). [drawFinished]
 * draws the stored paths with no rebuilding and no list copies per frame,
 * skipping strokes whose bounds do not intersect the canvas clip (using
 * [Canvas.getClipBounds], which works on all API levels). The live stroke is
 * built incrementally in [livePath] with no per-event list copies.
 */
class CanvasStrokeRenderer : StrokeRenderer {
    private val store = StrokeStore()
    private val livePath = Path()
    private val livePoints = ArrayList<PointF>()
    private val color = 0xFF000000.toInt()
    private val width = 2.0f

    /** Bounds of points added since the last [takeDirtyBounds], expanded by [width]. */
    private val dirtyBounds = RectF()

    /** Reused clip rect for the per-frame culling test (no per-stroke allocation). */
    private val clipRect = Rect()

    /** Last live-stroke point, used to seed the dirty rect after [takeDirtyBounds]. */
    private var lastLivePoint: PointF? = null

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
        lastLivePoint = point
        livePath.moveTo(point.x, point.y)
        livePoints.add(point)
        expandDirty(point.x, point.y)
        // NOTE: do NOT clear redo here. add() on commit clears redo, so a
        // cancelled touch no longer wipes the redo stack.
    }

    override fun addPoint(point: PointF) {
        livePath.lineTo(point.x, point.y)
        livePoints.add(point)
        lastLivePoint = point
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
            store.add(
                FinishedStrokeGeometry(
                    path,
                    color,
                    width,
                    strokeBounds(kept, width),
                    kept,
                    livePoints.size,
                    kept.size
                )
            )
            pointCountRawTotal += livePoints.size
            pointCountKeptTotal += kept.size
        }
        livePath.reset()
        livePoints.clear()
        lastLivePoint = null
        dirtyBounds.setEmpty()
    }

    override fun clear() {
        store.clear()
        livePath.reset()
        livePoints.clear()
        lastLivePoint = null
        dirtyBounds.setEmpty()
        pendingErase.clear()
        inputDelayMs = 0L
        pointCountRawTotal = 0
        pointCountKeptTotal = 0
    }

    override fun cancelStroke() {
        // Discard the in-progress stroke without committing it as finished;
        // a cancelled touch is not a completed stroke.
        livePath.reset()
        livePoints.clear()
        lastLivePoint = null
        dirtyBounds.setEmpty()
    }

    /** Strokes hit by the current eraser drag, awaiting [completeErase]. */
    private val pendingErase = mutableListOf<FinishedStrokeGeometry>()

    override val canUndo: Boolean
        get() = store.canUndo

    override val canRedo: Boolean
        get() = store.canRedo

    override fun undo(): List<FinishedStrokeGeometry> = store.undo()

    override fun redo(): List<FinishedStrokeGeometry> = store.redo()

    override val isDirty: Boolean
        get() = store.isDirty

    override fun markSaved() {
        store.markSaved()
    }

    override fun eraseAt(x: Float, y: Float, radius: Float): List<FinishedStrokeGeometry> {
        // Collect hits without mutating store.all while iterating it; the
        // actual removal happens as ONE action in completeErase.
        val removed = mutableListOf<FinishedStrokeGeometry>()
        for (s in store.all) {
            if (s in pendingErase) continue // already queued by this drag
            if (Eraser.touches(
                    s.points, { it.x }, { it.y },
                    Eraser.Bounds(s.bounds.left, s.bounds.top, s.bounds.right, s.bounds.bottom),
                    x, y, radius)) {
                pendingErase.add(s)
                removed.add(s)
            }
        }
        return removed
    }

    override fun completeErase() {
        // Hand the whole drag to the store as ONE Erase action. An empty
        // erase touches no history at all.
        if (pendingErase.isEmpty()) return
        store.erase(pendingErase.toList())
        pendingErase.clear()
    }

    override fun cancelErase(): List<FinishedStrokeGeometry> {
        // Discard the pending erase: reveal the strokes hidden during this
        // drag by returning them (caller invalidates their bounds), then clear
        // the queue so they are not committed on a later completeErase.
        val restored = pendingErase.toList()
        pendingErase.clear()
        return restored
    }

    override val finishedStrokes: List<FinishedStrokeGeometry>
        get() = store.all

    /** Converts the finished strokes to [StrokeData] for saving (kept points). */
    override fun snapshotPage(): List<StrokeData> = store.all.map { s ->
        StrokeData(
            color = s.color,
            width = s.width,
            points = s.points.map { StrokePoint(it.x, it.y) }
        )
    }

    /**
     * Rebuilds finished strokes from [strokes] ([Path], bounds, points) with
     * [pointCountRaw] = kept count, without adding history entries. Marks the
     * page as saved.
     */
    override fun loadPage(strokes: List<StrokeData>) {
        val geometry = strokes.map { s ->
            val pts = s.points.map { PointF(it.x, it.y) }
            val path = Path().apply {
                if (pts.isEmpty()) return@apply
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
            }
            val bounds = if (pts.isEmpty()) RectF(0f, 0f, 0f, 0f) else strokeBounds(pts, s.width)
            FinishedStrokeGeometry(path, s.color, s.width, bounds, pts, pts.size, pts.size)
        }
        store.replaceWith(geometry)
    }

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
        // Seed the next dirty rect with the last live point so the segment
        // from it to the next batch is inside the invalidated region.
        lastLivePoint?.let { expandDirty(it.x, it.y) }
        return result
    }

    override fun drawFinished(canvas: Canvas) {
        // [Canvas.getClipBounds] works on all API levels (unlike
        // [Canvas.quickReject], which is API 30+). Fetch once per call, no
        // per-stroke allocation.
        if (!canvas.getClipBounds(clipRect)) return
        for (s in store.all) {
            if (s in pendingErase) continue // erased this drag: hide until completeErase commits
            if (!intersects(clipRect, s.bounds)) continue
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

    /** True when [clip] (a [Rect]) and [bounds] (a [RectF]) overlap. No allocation. */
    private fun intersects(clip: Rect, bounds: RectF): Boolean {
        return bounds.left < clip.right.toFloat()
            && bounds.right > clip.left.toFloat()
            && bounds.top < clip.bottom.toFloat()
            && bounds.bottom > clip.top.toFloat()
    }
}
