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
import kotlin.math.sqrt

/**
 * Canvas-backed [StrokeRenderer] over plain Android Canvas.
 *
 * Finished strokes live in [StrokeStore] as retained geometry built once at
 * commit time from the Ramer–Douglas–Peucker simplified point list
 * ([Simplify], tolerance [SIMPLIFY_TOLERANCE_PT] page units; first and last
 * points kept), via [StrokeBuilder] (outline paths, bounds, [DrawChunk]s of
 * max extent [CHUNK_MAX_EXTENT_PT] page units for per-chunk culling). Each
 * stroke is drawn as a variable-width outline (one retained [Path] per chunk,
 * FILL + antialiasing) whose bounds are inflated by the chunk's maximum half
 * width. Typed text and math live in the same store; their drawing is
 * delegated to [CanvasTextDrawer]. [drawFinished] draws each chunk whose
 * bounds intersect the canvas clip (using [Canvas.getClipBounds], which works
 * on all API levels), skipping the rest. The live stroke is rebuilt from the
 * same kept points used at commit, so the stroke does not change shape when it
 * finishes; only kept points are rebuilt per event (not raw points), avoiding
 * O(n^2) over all captured points.
 *
 * All coordinates are page units (B5 PDF points). The canvas is expected to
 * already carry the [ViewTransform] when [drawFinished] / [drawText] is
 * called; [Canvas.getClipBounds] then returns page coordinates, so culling
 * works.
 */
class CanvasStrokeRenderer(private val mathEngine: MathEngine) : StrokeRenderer {
    private val store = StrokeStore()
    private val livePath = Path()
    /** All captured (raw) points, used for simplification at commit. */
    private val livePoints = ArrayList<PointF>()
    /** Per-point width bytes, parallel to [livePoints]. */
    private val liveWidths = ArrayList<Int>()
    /** Simplified kept points (same set used at commit), used to build the live outline. */
    private val liveKeptPoints = ArrayList<PointF>()
    /** Width bytes parallel to [liveKeptPoints]. */
    private val liveKeptWidths = ArrayList<Int>()
    private val widthTracker = WidthTracker()
    private val color = 0xFF000000.toInt()
    private val width = PEN_WIDTH_PT
    /** Maximum stroke width (1.4x base) used to outset the live-stroke dirty rect. */
    private val maxWidthPt = SpeedWidth.MAX * PEN_WIDTH_PT

    /** Bounds of points added since the last [takeDirtyBounds], expanded by [width]. */
    private val dirtyBounds = RectF()

    /** Reused clip rect for the per-frame culling test (no per-stroke allocation). */
    private val clipRect = Rect()

    /** Last live-stroke point, used to seed the dirty rect after [takeDirtyBounds]. */
    private var lastLivePoint: PointF? = null

    private val finishedPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
    }

    /** Draws committed text and math items and lays out math items once the engine is ready. */
    private val textDrawer = CanvasTextDrawer(mathEngine, textPaint())

    private var inputDelayMs = 0L
    private var pointCountRawTotal = 0
    private var pointCountKeptTotal = 0

    override fun beginStroke(point: PointF, eventTime: Long) {
        livePath.reset()
        livePoints.clear()
        liveWidths.clear()
        liveKeptPoints.clear()
        liveKeptWidths.clear()
        widthTracker.reset()
        dirtyBounds.setEmpty()
        lastLivePoint = point
        val firstByte = widthTracker.add(point.x, point.y, eventTime)
        livePoints.add(point)
        liveWidths.add(firstByte)
        liveKeptPoints.add(point)
        liveKeptWidths.add(firstByte)
        rebuildLiveOutlineFromKept()
        expandDirty(point.x, point.y)
        // NOTE: do NOT clear redo here. add() on commit clears redo, so a
        // cancelled touch no longer wipes the redo stack.
    }

    override fun addPoint(point: PointF, eventTimeMs: Long) {
        val byte = widthTracker.add(point.x, point.y, eventTimeMs)
        livePoints.add(point)
        liveWidths.add(byte)
        lastLivePoint = point
        expandDirty(point.x, point.y)
        // Incremental simplification: keep the point if it is far enough from
        // the last kept point. This keeps the live outline aligned with the
        // kept points used at commit, so the stroke does not change shape on lift.
        val lastKept = liveKeptPoints.last()
        val dx = point.x - lastKept.x
        val dy = point.y - lastKept.y
        if (sqrt(dx * dx + dy * dy) > SIMPLIFY_TOLERANCE_PT) {
            liveKeptPoints.add(point)
            liveKeptWidths.add(byte)
            // Rebuild the live outline from the kept points only (not raw points).
            // This is O(k) per kept-point addition where k is kept count — not
            // O(n) per raw point — and uses the same [StrokeBuilder.buildOutlinePath]
            // as commit, so lift is a visual no-op.
            rebuildLiveOutlineFromKept()
        }
    }

    override fun commitStroke(eventTime: Long) {
        inputDelayMs = SystemClock.uptimeMillis() - eventTime
        if (!livePath.isEmpty) {
            // The live outline was built from the same kept points
            // ([liveKeptPoints]/[liveKeptWidths]) via [rebuildLiveOutlineFromKept],
            // so [StrokeBuilder.geometry] produces identical geometry — lift is a
            // visual no-op.
            val kept = liveKeptPoints
            val keptWidths = liveKeptWidths
            store.add(
                StrokeBuilder.geometry(
                    kept,
                    keptWidths,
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
        liveWidths.clear()
        liveKeptPoints.clear()
        liveKeptWidths.clear()
        widthTracker.reset()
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

    /**
     * Discards the in-progress stroke without committing it; a cancelled touch
     * is not a completed stroke.
     */
    override fun cancelStroke() {
        livePath.reset()
        livePoints.clear()
        liveWidths.clear()
        liveKeptPoints.clear()
        liveKeptWidths.clear()
        widthTracker.reset()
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
            // The eraser tolerance uses the stored per-point half width
            // (maximum) on top of the eraser radius.
            val effRadius = kotlin.math.max(radius, s.maxHalfWidth)
            if (Eraser.touches(
                    s.points, { it.x }, { it.y },
                    Eraser.Bounds(s.bounds.left, s.bounds.top, s.bounds.right, s.bounds.bottom),
                    x, y, effRadius)) {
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
                points = s.points.zip(s.widthBytes) { pt, w ->
                    StrokePoint(pt.x, pt.y, w)
                }
            )
        },
        texts = store.texts.toList()
    )

    /**
     * Rebuilds finished strokes from [strokes] and text items from [texts].
     * Each loaded text item gets its wrapped-line layout computed once here
     * via [CanvasTextDrawer]; math items get their formula box via
     * [CanvasTextDrawer.layoutMathItems] once the engine is ready. Without
     * adding history entries; marks the page as saved.
     */
    override fun loadPage(strokes: List<StrokeData>, texts: List<TextItem>) {
        // .noat stores only the simplified points, so raw == kept for loaded strokes.
        pointCountRawTotal = 0
        pointCountKeptTotal = 0
        val geometry = strokes.map { s ->
            val pts = s.points.map { PointF(it.x, it.y) }
            val widths = s.points.map { it.widthByte }
            pointCountRawTotal += pts.size
            pointCountKeptTotal += pts.size
            StrokeBuilder.geometry(pts, widths, s.color, s.width, pts.size, pts.size)
        }
        val textItems = texts.map { t ->
            val item = TextItem(t.text, t.x, t.lineIndex, t.kind)
            if (t.kind == ItemKind.TEXT) {
                item.layout = textDrawer.computeTextLayout(t.text, t.x, t.lineIndex)
            }
            item
        }
        store.replaceWith(geometry, textItems)
        textDrawer.layoutMathItems(store.texts)
    }

    override val inProgressPath: Path        get() = livePath

    override val lastInputDelayMs: Long
        get() = inputDelayMs

    /** Captured live points with width bytes (page units), for the live surface to append. */
    fun capturedPointsInRange(fromIndex: Int, toIndex: Int): List<LivePoint> {
        return (fromIndex until toIndex).map { i ->
            LivePoint(livePoints[i].x, livePoints[i].y, liveWidths[i])
        }
    }

    override val pointCountRaw: Int
        get() = pointCountRawTotal

    override val pointCountKept: Int
        get() = pointCountKeptTotal

    override val chunkCount: Int
        get() = store.all.sumOf { it.drawChunks.size }

    /**
     * Returns the accumulated dirty rect and resets it. The rect is seeded with
     * the last live point so the segment from it to the next batch stays inside
     * the invalidated region.
     */
    override fun takeDirtyBounds(): RectF {
        val result = RectF(dirtyBounds)
        dirtyBounds.setEmpty()
        lastLivePoint?.let { expandDirty(it.x, it.y) }
        return result
    }

    override fun drawFinished(canvas: Canvas) {
        // [Canvas.getClipBounds] works on all API levels (unlike
        // [Canvas.quickReject], API 30+). Fetch once per call; cull at stroke
        // level, then per chunk. Outlines are drawn FILL with antialiasing.
        if (!canvas.getClipBounds(clipRect)) return
        for (s in store.all) {
            if (s in pendingErase) continue // erased this drag: hide until completeErase commits
            if (!intersects(clipRect, s.bounds)) continue
            finishedPaint.color = s.color
            for (c in s.drawChunks) {
                if (!intersects(clipRect, c.bounds)) continue
                canvas.drawPath(c.path, finishedPaint)
            }
        }
    }

    override fun drawText(canvas: Canvas, hidden: TextItem?) {
        if (!canvas.getClipBounds(clipRect)) return
        textDrawer.drawText(canvas, store.texts, hidden, pendingEraseTexts, clipRect)
    }

    /** Lays out every math item whose box is missing or a fallback, once the engine is ready. */
    fun layoutMathItems() {
        textDrawer.layoutMathItems(store.texts)
    }

    /** Expanded by the maximum stroke width so the live outline is fully covered by invalidation. */
    private fun expandDirty(x: Float, y: Float) {
        if (dirtyBounds.isEmpty) {
            dirtyBounds.set(x - maxWidthPt, y - maxWidthPt, x + maxWidthPt, y + maxWidthPt)
        } else {
            dirtyBounds.left = min(dirtyBounds.left, x - maxWidthPt)
            dirtyBounds.top = min(dirtyBounds.top, y - maxWidthPt)
            dirtyBounds.right = max(dirtyBounds.right, x + maxWidthPt)
            dirtyBounds.bottom = max(dirtyBounds.bottom, y + maxWidthPt)
        }
    }

    /** Rebuilds the live outline from kept points (not raw points) using [StrokeBuilder.buildOutlinePath] — the same builder as commit — so the stroke does not change shape on lift. */
    private fun rebuildLiveOutlineFromKept() {
        livePath.reset()
        if (liveKeptPoints.isEmpty()) return
        livePath.addPath(StrokeBuilder.buildOutlinePath(liveKeptPoints, liveKeptWidths))
    }

    /** True when [clip] (a [Rect]) and [bounds] (a [RectF]) overlap. No allocation. */
    private fun intersects(clip: Rect, bounds: RectF): Boolean {
        return bounds.left < clip.right.toFloat()
            && bounds.right > clip.left.toFloat()
            && bounds.top < clip.bottom.toFloat()
            && bounds.bottom > clip.top.toFloat()
    }
}
