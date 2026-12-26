package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.os.SystemClock

/**
 * Ink-backed [StrokeRenderer] over plain Android Canvas.
 *
 * Finished strokes live in [Ink] as retained [Path]s, each built once at
 * commit time. [drawFinished] draws the stored paths with no rebuilding and
 * no list copies per frame. The live stroke is built incrementally in
 * [livePath] with no per-event list copies.
 */
class InkStrokeRenderer : StrokeRenderer {
    private val ink = Ink()
    private val livePath = Path()
    private val color = 0xFF000000.toInt()
    private val width = 2.0f

    private val finishedPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private var inputDelayMs = 0L

    override fun beginStroke(point: PointF, eventTime: Long) {
        livePath.reset()
        livePath.moveTo(point.x, point.y)
    }

    override fun addPoint(point: PointF) {
        livePath.lineTo(point.x, point.y)
    }

    override fun commitStroke(eventTime: Long) {
        inputDelayMs = SystemClock.uptimeMillis() - eventTime
        if (!livePath.isEmpty) {
            // Snapshot the live path once; it is retained and never rebuilt.
            ink.add(FinishedStrokeGeometry(Path(livePath), color, width))
        }
        livePath.reset()
    }

    override fun clear() {
        ink.clear()
        livePath.reset()
        inputDelayMs = 0L
    }

    override fun cancelStroke() {
        // Discard the in-progress stroke without committing it as finished;
        // a cancelled touch is not a completed stroke.
        livePath.reset()
    }

    override val finishedStrokes: List<FinishedStrokeGeometry>
        get() = ink.all

    override val inProgressPath: Path
        get() = livePath

    override val lastInputDelayMs: Long
        get() = inputDelayMs

    override fun drawFinished(canvas: Canvas) {
        for (s in ink.all) {
            finishedPaint.color = s.color
            finishedPaint.strokeWidth = s.width
            canvas.drawPath(s.path, finishedPaint)
        }
    }
}
