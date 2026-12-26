package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.PointF

/**
 * Geometry of a finished stroke, implementation-agnostic.
 *
 * The [path] is retained, built once at commit time, and never rebuilt or
 * copied during drawing. Nothing is baked into a bitmap.
 */
data class FinishedStrokeGeometry(
    val path: Path,
    val color: Int,
    val width: Float
)

/**
 * Drawing backend for the page view.
 *
 * All coordinates are page coordinates (the page view's own local coordinate
 * space). There is exactly one implementation in this milestone
 * ([InkStrokeRenderer], backed by plain Android Canvas); Milestone 2 may add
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
    fun drawFinished(canvas: Canvas)
}
