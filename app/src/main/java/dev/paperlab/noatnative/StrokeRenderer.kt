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
}
