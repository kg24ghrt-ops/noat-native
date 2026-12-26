package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.PointF

/**
 * Geometry of a finished stroke, implementation-agnostic.
 *
 * The [path] is retained geometry; nothing is baked into a bitmap.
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
 * ([InkStrokeRenderer], backed by the Ink rendering module); Milestone 2 may add
 * a Rust-backed implementation behind this same interface.
 */
interface StrokeRenderer {
    fun beginStroke(point: PointF, eventTime: Long)
    fun addPoint(point: PointF)
    fun commitStroke(eventTime: Long)
    fun clear()
    val finishedStrokes: List<FinishedStrokeGeometry>
    /** Live (in-progress) stroke points, in page coordinates. */
    val inProgress: List<PointF>
    /** Rough input-to-render delay in ms, updated at commit time. */
    val lastInputDelayMs: Long
    fun drawFinished(canvas: Canvas)
}
