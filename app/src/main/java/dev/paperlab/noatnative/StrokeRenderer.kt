package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF

/**
 * Geometry of a finished stroke, implementation-agnostic.
 *
 * The [path] is retained, built once at commit time, and never rebuilt or
 * copied during drawing. Nothing is baked into a bitmap.
 */
data class FinishedStrokeGeometry(
    val path: Path,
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
    val pointCountKept: Int
)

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
     * within the eraser radius of (x, y) [page coordinates], and returns the
     * strokes removed by this call. Strokes are removed immediately so the
     * view can invalidate their bounds; [completeErase] commits the whole
     * drag as one undoable batch.
     */
    fun eraseAt(x: Float, y: Float): List<FinishedStrokeGeometry>

    /**
     * Commits the strokes removed by the current eraser drag as one undoable
     * batch. Call once at finger-up (or cancel). No-op when nothing was
     * erased this drag.
     */
    fun completeErase()
}
