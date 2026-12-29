package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Rect
import android.os.SystemClock
import dev.paperlab.noatnative.chunk
import dev.paperlab.noatnative.CHUNK_MAX_EXTENT_PT
import dev.paperlab.noatnative.PEN_WIDTH_PT
import dev.paperlab.noatnative.SIMPLIFY_TOLERANCE_PT
import kotlin.math.max
import kotlin.math.min

/**
 * Canvas-backed [StrokeRenderer] over plain Android Canvas.
 *
 * Finished strokes live in [StrokeStore] as retained [Path]s, each built once
 * at commit time from the Ramer–Douglas–Peucker simplified point list
 * ([Simplify], tolerance [SIMPLIFY_TOLERANCE_PT] page units; first and last
 * points kept). Each finished stroke is also split into [DrawChunk]s
 * ([chunk], max extent [CHUNK_MAX_EXTENT_PT] page units) whose bounding boxes
 * are small enough for per-chunk culling. Segments longer than the chunk
 * extent are subdivided with interpolated points, which exist only in the
 * drawing chunks, never in [FinishedStrokeGeometry.points].
 * [drawFinished] draws each chunk whose bounds intersect the canvas clip
 * (using [Canvas.getClipBounds], which works on all API levels), skipping the
 * rest. The live stroke is built incrementally in [livePath] with no
 * per-event list copies.
 *
 * All coordinates are page units (B5 PDF points). The canvas is expected to
 * already carry the [ViewTransform] (translate + scale + clip to the sheet)
 * when [drawFinished] is called; [Canvas.getClipBounds] then returns page
 * coordinates, so culling keeps working.
 */
class CanvasStrokeRenderer : StrokeRenderer {
    private val store = StrokeStore()
    private val livePath = Path()
    private val livePoints = ArrayList<PointF>()
    private val color = 0xFF000000.toInt()
    private val width = PEN_WIDTH_PT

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
            // Simplify before building the retained geometry; keep first and last points.
            val kept = Simplify.simplify(
                livePoints,
                SIMPLIFY_TOLERANCE_PT,
                { it.x },
                { it.y }
            )
            store.add(
                finishedGeometry(
                    kept,
                    color,
                    width,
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

    override val revision: Long
        get() = store.revision

    override fun markSaved() {
        store.markSaved()
    }

    override fun markSavedIfRevision(capturedRevision: Long) {
        store.markSavedIfRevision(capturedRevision)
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
        // .noat stores only the simplified points, so raw == kept for loaded strokes.
        pointCountRawTotal = 0
        pointCountKeptTotal = 0
        val geometry = strokes.map { s ->
            val pts = s.points.map { PointF(it.x, it.y) }
            pointCountRawTotal += pts.size
            pointCountKeptTotal += pts.size
            finishedGeometry(pts, s.color, s.width, pts.size, pts.size)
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

    override val chunkCount: Int
        get() = store.all.sumOf { it.drawChunks.size }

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
        // per-stroke allocation. Strokes are culled at stroke level first
        // (coarse bounds), then per chunk (tight bounds), so a long stroke is
        // redrawn only where the clip actually touches it.
        if (!canvas.getClipBounds(clipRect)) return
        for (s in store.all) {
            if (s in pendingErase) continue // erased this drag: hide until completeErase commits
            if (!intersects(clipRect, s.bounds)) continue
            finishedPaint.color = s.color
            finishedPaint.strokeWidth = s.width
            for (c in s.drawChunks) {
                if (!intersects(clipRect, c.bounds)) continue
                canvas.drawPath(c.path, finishedPaint)
            }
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
        val pure = strokeBounds(points, width, { it.x }, { it.y })
            ?: return RectF(0f, 0f, 0f, 0f)
        return RectF(pure.minX, pure.minY, pure.maxX, pure.maxY)
    }

    /** True when [clip] (a [Rect]) and [bounds] (a [RectF]) overlap. No allocation. */
    private fun intersects(clip: Rect, bounds: RectF): Boolean {
        return bounds.left < clip.right.toFloat()
            && bounds.right > clip.left.toFloat()
            && bounds.top < clip.bottom.toFloat()
            && bounds.bottom > clip.top.toFloat()
    }

    /** Builds the retained path of [pts] (moveTo + lineTo, empty path for empty input). */
    private fun buildPath(pts: List<PointF>): Path =
        Path().apply {
            if (pts.isEmpty()) return@apply
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size) {
                lineTo(pts[i].x, pts[i].y)
            }
        }

    /** Splits [pts] into [DrawChunk]s whose bounds stay within [CHUNK_MAX_EXTENT_PT].
     *  Each chunk's bounds are expanded by [strokeWidth] — the stroke's own
     *  width, not the renderer's current pen width — so a loaded stroke whose
     *  width differs from the pen width still gets correctly expanded chunks. */
    private fun buildDrawChunks(pts: List<PointF>, strokeWidth: Float): List<DrawChunk> =
        chunk(pts, CHUNK_MAX_EXTENT_PT, { it.x }, { it.y }, { x, y -> PointF(x, y) }).map { cpts ->
            DrawChunk(buildPath(cpts), strokeBounds(cpts, strokeWidth))
        }

    /**
     * Builds one [FinishedStrokeGeometry] from [pts]: bounds and drawing
     * chunks. The stroke's own [width] is used to expand the chunk bounds so
     * a loaded stroke whose width differs from the pen width still gets
     * correctly expanded chunk bounds. [pointCountRaw] / [pointCountKept]
     * are passed in because they differ (raw = input count, kept = simplified count).
     */
    private fun finishedGeometry(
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
