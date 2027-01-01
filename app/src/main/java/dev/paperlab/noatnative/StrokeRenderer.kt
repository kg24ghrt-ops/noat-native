package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min

/**
 * Geometry of a finished stroke, implementation-agnostic.
 *
 * All coordinates are page units (B5 PDF points). Drawing uses the
 * [drawChunks] paths only; the eraser uses [points]. The retained [path]
 * field was removed because nothing reads it.
 *
 * Equality is identity-based: a finished stroke is a unique retained object,
 * so [erase][StrokeRenderer.eraseAt], [remove][StrokeStore.erase] and
 * [indexOf][StrokeStore.erase] work by object identity. This is deliberately
 * NOT a data class: the generated [equals] would compare [bounds] (a [RectF]),
 * which the JVM unit-test stub does not mock.
 */
class FinishedStrokeGeometry(
    val color: Int,
    val width: Float,
    /**
     * Bounds of the path, expanded by half the stroke width so that the drawn
     * stroke (with its round caps/joins) is fully contained. For variable-width
     * strokes this uses the maximum half width over the stroke.
     */
    val bounds: RectF,
    /** The simplified polyline (page coordinates), used for eraser hit-testing. */
    val points: List<PointF>,
    /** Number of input points of this stroke before simplification. */
    val pointCountRaw: Int,
    /** Number of points of this stroke kept after simplification. */
    val pointCountKept: Int,
    /** Per-point speed-width bytes (0..255), parallel to [points]. */
    val widthBytes: List<Int> = emptyList(),
    /**
     * Maximum half width over the stroke's [widthBytes], used by the eraser as
     * part of its hit-test tolerance.
     */
    val maxHalfWidth: Float = 0f,
    /**
     * Drawing chunks of this stroke: each chunk's outline path and bounds.
     * Built once at commit and at load; [drawFinished] skips chunks whose bounds
     * do not intersect the canvas clip. Consecutive chunks share their boundary
     * point, so retained points stay close to the original point count.
     */
    val drawChunks: List<DrawChunk> = emptyList()
)

/** One drawing chunk of a finished stroke: its path and culling bounds. */
data class DrawChunk(val path: Path, val bounds: RectF)

/**
 * A serializable snapshot of the whole page: finished strokes plus typed
 * text items (layout is NOT part of a snapshot; it is recomputed on load).
 */
data class PageSnapshot(val strokes: List<StrokeData>, val texts: List<TextItem>)

/**
 * Drawing backend for the page view.
 *
 * All coordinates are page units (B5 PDF points, [Page.PAGE_WIDTH] x
 * [Page.PAGE_HEIGHT]). There is exactly one implementation in this milestone
 * ([CanvasStrokeRenderer], backed by plain Android Canvas); Milestone 2 may add
 * a Rust-backed implementation behind this same interface.
 *
 * This milestone does not use androidx.ink.
 */
interface StrokeRenderer {
    fun beginStroke(point: PointF, eventTime: Long)
    fun addPoint(point: PointF, eventTimeMs: Long)
    fun commitStroke(eventTime: Long)
    fun clear()
    fun cancelStroke()
    val finishedStrokes: List<FinishedStrokeGeometry>
    /** The retained typed text items (committed only; drafts are never here). */
    val textItems: List<TextItem>
    /** Live stroke path, appended to incrementally during touch (no list copies). */
    val inProgressPath: Path
    val lastInputDelayMs: Long
    /** Sum of [FinishedStrokeGeometry.pointCountRaw] across finished strokes. */
    val pointCountRaw: Int
    /** Sum of [FinishedStrokeGeometry.pointCountKept] across finished strokes. */
    val pointCountKept: Int
    /** Total drawing chunks across finished strokes (for Copy results). */
    val chunkCount: Int
    fun drawFinished(canvas: Canvas)
    /**
     * Draws the committed text items on [canvas] (page units; the canvas
     * already carries the view transform). Items pending erase are hidden;
     * [hidden] (the item being edited, drawn as a draft instead) is skipped.
     * Items whose retained bounds do not intersect the canvas clip are
     * culled, like strokes.
     */
    fun drawText(canvas: Canvas, hidden: TextItem?)
    /**
     * Returns the dirty rect of live-stroke points added since the last call
     * (expanded by the stroke width) and resets it. Empty when no point was
     * added since the last take.
     */
    fun takeDirtyBounds(): RectF

    // --- undo / redo (history lives in StrokeStore) ---

    /** True when [undoPage] would reverse a change (stroke or text). */
    val canUndo: Boolean

    /** True when [redoPage] would re-apply a change (stroke or text). */
    val canRedo: Boolean

    /** True when the page (strokes or text) has changed since the last save. */
    val isDirty: Boolean

    /** The current save revision; increments on every mutation. */
    val revision: Long

    /** Marks the page as saved (no pending changes since the last save). */
    fun markSaved()

    /**
     * Marks the page as saved at [capturedRevision], but only if that revision
     * is not older than the last saved one. A late completion of an older save
     * can never move savedRevision backwards, so an edit made while a save was
     * in flight leaves the page dirty. A failed write must not call this.
     */
    fun markSavedIfRevision(capturedRevision: Long)

    /** Serialisable snapshot of the whole page: strokes plus text items. */
    fun snapshotPage(): PageSnapshot

    /**
     * Rebuilds finished strokes from [strokes] and text items from [texts]
     * (each item's wrapped-line layout is computed once here), without adding
     * history entries. Marks the page as saved.
     */
    fun loadPage(strokes: List<StrokeData>, texts: List<TextItem>)

    // --- typed text ---

    /** Adds a typed text item as one undoable action. */
    fun addText(item: TextItem)

    /**
     * Text edit: replaces [old] with [new] at the same position. Returns
     * false when [old] is not present (no history is touched then).
     */
    fun replaceText(old: TextItem, new: TextItem): Boolean

    /**
     * Reverses the most recent change (stroke and/or text) as one step of the
     * single linear history. Returns what changed, or an empty change when
     * there is nothing to undo.
     */
    fun undoPage(): PageChange

    /**
     * Re-applies the most recent undone change (stroke and/or text) as one
     * step of the single linear history. Returns what changed, or an empty
     * change when there is nothing to redo.
     */
    fun redoPage(): PageChange

    // --- eraser ---

    /**
     * Eraser mode: hits finished strokes whose simplified polyline comes
     * within [radius] of (x, y) [page units], and whole text items whose
     * per-line bounds the circle at (x, y) touches. Returns the batch hit by
     * this call. Items are NOT removed from the store here; the renderer
     * collects hits during a drag and [completeErase] hands the whole batch
     * to [StrokeStore.eraseBatch] as ONE action at finger-up/cancel.
     *
     * [radius] is the eraser radius in page units (10 dp converted via
     * [dpToPageUnits], computed by the view).
     */
    fun eraseAt(x: Float, y: Float, radius: Float): EraseBatch

    /**
     * Commits the batch removed by the current eraser drag as ONE undoable
     * action (strokes and text together). Call once at finger-up (or cancel).
     * No-op when nothing was erased this drag.
     */
    fun completeErase()

    /**
     * Discards the batch removed by the current eraser drag without
     * committing them. Clears the renderer's pending-erase set and returns
     * the items that were hidden during this drag so the caller can
     * invalidate their bounds and reveal them again. Returns an empty batch
     * when nothing was erased this drag.
     */
    fun cancelErase(): EraseBatch

    /**
     * Erases the given strokes and text items as ONE undoable action — the
     * whole-item erase used outside an eraser drag (a text edit committed
     * blank). Does nothing when nothing is present.
     */
    fun eraseBatch(strokes: List<FinishedStrokeGeometry>, texts: List<TextItem>)
}

/**
 * Invalidates the union of [strokes]' bounds, expanded by each stroke's
 * width, by calling [invalidate] with the resulting rect. Kept in one place
 * so both [InkCanvasView] (live erase feedback) and [PageView] (undo/redo)
 * use identical invalidation logic.
 */
fun invalidateStrokeBounds(
    strokes: List<FinishedStrokeGeometry>,
    invalidate: (Int, Int, Int, Int) -> Unit
) {
    if (strokes.isEmpty()) return
    var left = strokes[0].bounds.left - strokes[0].maxHalfWidth * 2f
    var top = strokes[0].bounds.top - strokes[0].maxHalfWidth * 2f
    var right = strokes[0].bounds.right + strokes[0].maxHalfWidth * 2f
    var bottom = strokes[0].bounds.bottom + strokes[0].maxHalfWidth * 2f
    for (i in 1 until strokes.size) {
        val s = strokes[i]
        left = min(left, s.bounds.left - s.maxHalfWidth * 2f)
        top = min(top, s.bounds.top - s.maxHalfWidth * 2f)
        right = max(right, s.bounds.right + s.maxHalfWidth * 2f)
        bottom = max(bottom, s.bounds.bottom + s.maxHalfWidth * 2f)
    }
    invalidate(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
}

/**
 * Calls [invalidate] with the retained total bounds of each text item in
 * [items] (page units), so both [InkCanvasView] (live erase feedback) and
 * [PageView] (undo/redo, text commit) reveal/hide text with identical
 * invalidation logic. Items without a retained layout are skipped.
 */
fun invalidateTextItemBounds(
    items: List<TextItem>,
    invalidate: (Float, Float, Float, Float) -> Unit
) {
    for (item in items) {
        val b = item.layout?.totalBounds ?: continue
        invalidate(b.minX, b.minY, b.maxX, b.maxY)
    }
}
