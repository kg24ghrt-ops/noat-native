package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import kotlin.math.max
import kotlin.math.min

/**
 * Canvas-backed [StrokeRenderer] over plain Android Canvas.
 *
 * Finished strokes live in [StrokeStore] as retained geometry built once at
 * commit time from the Ramer–Douglas–Peucker simplified point list
 * ([Simplify], tolerance [SIMPLIFY_TOLERANCE_PT] page units; first and last
 * points kept), via [StrokeBuilder] (paths, bounds, [DrawChunk]s of max
 * extent [CHUNK_MAX_EXTENT_PT] page units for per-chunk culling). Typed text
 * lives in the same store; its wrapped-line layout is computed once at
 * commit/load by [TextLayoutEngine] — no bitmap caches anywhere.
 * [drawFinished] draws each chunk whose bounds intersect the canvas clip
 * (using [Canvas.getClipBounds], which works on all API levels), skipping
 * the rest; [drawText] culls whole text items the same way. The live stroke
 * is built incrementally in [livePath] with no per-event list copies.
 *
 * The eraser hits strokes AND text in one drag: hits accumulate in
 * [pendingErase] / [pendingEraseTexts] and [completeErase] hands the whole
 * batch to the store as ONE undoable action.
 *
 * All coordinates are page units (B5 PDF points). The canvas is expected to
 * already carry the [ViewTransform] (translate + scale + clip to the sheet)
 * when [drawFinished] / [drawText] is called; [Canvas.getClipBounds] then
 * returns page coordinates, so culling keeps working.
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

    /** Fixed typed-text paint (black ink, system font, 12 pt). */
    private val typedPaint = textPaint()

    /** Computes retained wrap layouts once at commit/load; no bitmap caches. */
    private val layoutEngine = TextLayoutEngine(typedPaint)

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
                StrokeBuilder.geometry(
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
        pendingEraseTexts.clear()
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

    /** Text items hit by the current eraser drag, awaiting [completeErase]. */
    private val pendingEraseTexts = mutableListOf<TextItem>()

    override val canUndo: Boolean
        get() = store.canUndo

    override val canRedo: Boolean
        get() = store.canRedo

    override fun undoPage(): PageChange = store.undoPage()

    override fun redoPage(): PageChange = store.redoPage()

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

    override val textItems: List<TextItem>
        get() = store.texts

    override fun addText(item: TextItem) {
        // The layout was computed once by the caller (commit); retained as-is.
        store.addText(item)
    }

    override fun replaceText(old: TextItem, new: TextItem): Boolean =
        store.replaceText(old, new)

    override fun eraseAt(x: Float, y: Float, radius: Float): EraseBatch {
        // Collect hits without mutating the store's lists while iterating
        // them; the actual removal happens as ONE action in completeErase.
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
        val removedTexts = mutableListOf<TextItem>()
        for (item in store.texts) {
            if (item in pendingEraseTexts) continue // already queued by this drag
            if (textItemHitsCircle(item, x, y, radius)) {
                pendingEraseTexts.add(item)
                removedTexts.add(item)
            }
        }
        return EraseBatch(removed, removedTexts)
    }

    override fun completeErase() {
        // Hand the whole drag (strokes AND text) to the store as ONE action.
        // An empty erase touches no history at all.
        if (pendingErase.isEmpty() && pendingEraseTexts.isEmpty()) return
        store.eraseBatch(pendingErase.toList(), pendingEraseTexts.toList())
        pendingErase.clear()
        pendingEraseTexts.clear()
    }

    override fun cancelErase(): EraseBatch {
        // Discard the pending erase: reveal the items hidden during this drag
        // by returning them (caller invalidates their bounds), then clear the
        // queues so they are not committed on a later completeErase.
        val batch = EraseBatch(pendingErase.toList(), pendingEraseTexts.toList())
        pendingErase.clear()
        pendingEraseTexts.clear()
        return batch
    }

    override fun eraseBatch(strokes: List<FinishedStrokeGeometry>, texts: List<TextItem>) {
        // Whole-item erase outside an eraser drag (e.g. a text edit committed
        // blank): ONE undoable action, straight to the store.
        store.eraseBatch(strokes, texts)
    }

    override val finishedStrokes: List<FinishedStrokeGeometry>
        get() = store.all

    /** Converts the page to [StrokeData] strokes and text items for saving. */
    override fun snapshotPage(): PageSnapshot = PageSnapshot(
        strokes = store.all.map { s ->
            StrokeData(
                color = s.color,
                width = s.width,
                points = s.points.map { StrokePoint(it.x, it.y) }
            )
        },
        texts = store.texts.toList()
    )

    /**
     * Rebuilds finished strokes from [strokes] and text items from [texts].
     * Each loaded text item gets its wrapped-line layout computed once here
     * (retained, never baked). Without adding history entries; marks the page
     * as saved.
     */
    override fun loadPage(strokes: List<StrokeData>, texts: List<TextItem>) {
        // .noat stores only the simplified points, so raw == kept for loaded strokes.
        pointCountRawTotal = 0
        pointCountKeptTotal = 0
        val geometry = strokes.map { s ->
            val pts = s.points.map { PointF(it.x, it.y) }
            pointCountRawTotal += pts.size
            pointCountKeptTotal += pts.size
            StrokeBuilder.geometry(pts, s.color, s.width, pts.size, pts.size)
        }
        val textItems = texts.map { t ->
            val item = TextItem(t.text, t.x, t.lineIndex)
            item.layout = layoutEngine.computeLayout(t.text, t.x, t.lineIndex)
            item
        }
        store.replaceWith(geometry, textItems)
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

    override fun drawText(canvas: Canvas, hidden: TextItem?) {
        // Same culling as strokes: whole items are skipped when their retained
        // total bounds miss the canvas clip. Items pending erase are hidden;
        // the item being edited ([hidden]) is drawn as a draft instead.
        if (!canvas.getClipBounds(clipRect)) return
        for (item in store.texts) {
            if (item === hidden) continue
            if (item in pendingEraseTexts) continue
            val layout = item.layout ?: continue
            if (!intersectsText(clipRect, layout.totalBounds)) continue
            val text = item.text
            for ((n, line) in layout.lines.withIndex()) {
                if (line.end <= line.start) continue
                canvas.drawText(text, line.start, line.end, item.x, baselineY(item.lineIndex + n), typedPaint)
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

    /** True when [clip] (a [Rect]) and [bounds] (a [RectF]) overlap. No allocation. */
    private fun intersects(clip: Rect, bounds: RectF): Boolean {
        return bounds.left < clip.right.toFloat()
            && bounds.right > clip.left.toFloat()
            && bounds.top < clip.bottom.toFloat()
            && bounds.bottom > clip.top.toFloat()
    }

    /** True when [clip] (a [Rect]) and retained text [bounds] overlap. No allocation. */
    private fun intersectsText(clip: Rect, bounds: TextBounds): Boolean {
        return bounds.minX < clip.right.toFloat()
            && bounds.maxX > clip.left.toFloat()
            && bounds.minY < clip.bottom.toFloat()
            && bounds.maxY > clip.top.toFloat()
    }
}