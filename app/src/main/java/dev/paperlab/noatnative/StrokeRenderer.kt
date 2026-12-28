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
 * The [path] is retained, built once at commit time, and never rebuilt or
 * copied during drawing. Nothing is baked into a bitmap.
 */
/**
 * Geometry of a finished stroke, implementation-agnostic.
 *
 * Drawing uses the [drawChunks] paths only; the eraser uses [points]. The
 * retained [path] field was removed because nothing reads it.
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
     * stroke (with its round caps/joins) is fully contained.
     */
    val bounds: RectF,
    /** The simplified polyline (page coordinates), used for eraser hit-testing. */
    val points: List<PointF>,
    /** Number of input points of this stroke before simplification. */
    val pointCountRaw: Int,
    /** Number of points of this stroke kept after simplification. */
    val pointCountKept: Int,
    /**
     * Drawing chunks of this stroke: each chunk's path and bounds. Built once
     * at commit and at load; [drawFinished] skips chunks whose bounds do not
     * intersect the canvas clip. Consecutive chunks share their boundary
     * point, so retained points stay close to the original point count.
     */
    val drawChunks: List<DrawChunk> = emptyList()
)

/** One drawing chunk of a finished stroke: its path and culling bounds. */
data class DrawChunk(val path: Path, val bounds: RectF)

/**
 * Drawing backend for the page view.
 *
 * All coordinates are page coordinates (the page view's own local coordinate
 * space). There is exactly one implementation in this milestone
 * ([CanvasStrokeRenderer], backed by plain Android Canvas); Milestone 2 may add
 * a Rust-backed implementation behind this same interface.
 *
 * This milestone does not use androidx.ink.
 */
interface StrokeRenderer {
    fun beginStroke(point: PointF, eventTime: Long)
    fun addPoint(point: PointF)
    fun commitStroke(eventTime: Long)
    fun clear()
    fun cancelStroke()
    val finishedStrokes: List<FinishedStrokeGeometry>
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
     * Returns the dirty rect of live-stroke points added since the last call
     * (expanded by the stroke width) and resets it. Empty when no point was
     * added since the last take.
     */
    fun takeDirtyBounds(): RectF

    // --- undo / redo (history lives in StrokeStore) ---

    /** True when [undo] would remove a finished stroke. */
    val canUndo: Boolean

    /** True when [redo] would restore a batch of strokes. */
    val canRedo: Boolean

    /** True when the stroke list has changed since the last save. */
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

    /** Converts the finished strokes to [StrokeData] for saving (kept points). */
    fun snapshotPage(): List<StrokeData>

    /**
     * Rebuilds finished strokes from [strokes] ([Path], bounds, points) with
     * [pointCountRaw] = kept count, without adding history entries. Marks the
     * page as saved.
     */
    fun loadPage(strokes: List<StrokeData>)

    /**
     * Reverses the most recent change: restores an erased batch (one undoable
     * unit, in original order) or removes the last finished stroke and pushes
     * it onto the redo stack as a single-stroke batch. Returns the changed
     * strokes, or an empty list when there is nothing to undo.
     */
    fun undo(): List<FinishedStrokeGeometry>

    /**
     * Restores the most recent undone batch, in its original relative order,
     * returning the restored strokes (empty when there is nothing to redo).
     */
    fun redo(): List<FinishedStrokeGeometry>

    // --- eraser ---

    /**
     * Eraser mode: removes finished strokes whose simplified polyline comes
     * within [radius] of (x, y) [page coordinates], and returns the strokes
     * hit by this call. Strokes are NOT removed from the store here; the
     * renderer collects hits during a drag and [completeErase] hands the
     * whole set to [StrokeStore.erase] as ONE action at finger-up/cancel.
     *
     * [radius] is the eraser radius in page coordinates (density-based px,
     * computed by the view).
     */
    fun eraseAt(x: Float, y: Float, radius: Float): List<FinishedStrokeGeometry>

    /**
     * Commits the strokes removed by the current eraser drag as one undoable
     * batch. Call once at finger-up (or cancel). No-op when nothing was
     * erased this drag.
     */
    fun completeErase()

    /**
     * Discards the strokes removed by the current eraser drag without
     * committing them. Clears the renderer's pending-erase set and returns the
     * strokes that were hidden during this drag so the caller can invalidate
     * their bounds and reveal them again. Returns an empty list when nothing
     * was erased this drag.
     */
    fun cancelErase(): List<FinishedStrokeGeometry>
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
    var left = strokes[0].bounds.left - strokes[0].width
    var top = strokes[0].bounds.top - strokes[0].width
    var right = strokes[0].bounds.right + strokes[0].width
    var bottom = strokes[0].bounds.bottom + strokes[0].width
    for (i in 1 until strokes.size) {
        val s = strokes[i]
        left = min(left, s.bounds.left - s.width)
        top = min(top, s.bounds.top - s.width)
        right = max(right, s.bounds.right + s.width)
        bottom = max(bottom, s.bounds.bottom + s.width)
    }
    invalidate(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
}
