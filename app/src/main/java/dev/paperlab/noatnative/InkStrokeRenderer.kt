package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.os.SystemClock
import dev.paperlab.noatnative.ink.FinishedStroke
import dev.paperlab.noatnative.ink.Ink
import dev.paperlab.noatnative.ink.StrokePoint
import dev.paperlab.noatnative.ink.StrokeStyle

/**
 * Ink-backed [StrokeRenderer].
 *
 * Finished strokes live in [Ink] as retained geometry. The live stroke is
 * exposed through [inProgress] so the page view can hand it to
 * [dev.paperlab.noatnative.ink.InProgressStrokesView].
 */
class InkStrokeRenderer : StrokeRenderer {
    private val ink = Ink()
    private val livePoints = mutableListOf<PointF>()
    private val style = StrokeStyle()

    private val finishedPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private var inputDelayMs = 0L

    override fun beginStroke(point: PointF, eventTime: Long) {
        livePoints.clear()
        livePoints.add(PointF(point.x, point.y))
    }

    override fun addPoint(point: PointF) {
        livePoints.add(PointF(point.x, point.y))
    }

    override fun commitStroke(eventTime: Long) {
        inputDelayMs = SystemClock.uptimeMillis() - eventTime
        if (livePoints.isNotEmpty()) {
            ink.add(
                FinishedStroke(
                    livePoints.map { StrokePoint(it.x, it.y, eventTime) },
                    style
                )
            )
        }
        livePoints.clear()
    }

    override fun clear() {
        ink.clear()
        livePoints.clear()
        inputDelayMs = 0L
    }

    override val finishedStrokes: List<FinishedStrokeGeometry>
        get() = ink.all.map { s ->
            FinishedStrokeGeometry(s.toPath(), s.style.color, s.style.width)
        }

    override val inProgress: List<PointF>
        get() = livePoints.toList()

    override val lastInputDelayMs: Long
        get() = inputDelayMs

    override fun drawFinished(canvas: Canvas) {
        for (s in ink.all) {
            finishedPaint.color = s.style.color
            finishedPaint.strokeWidth = s.style.width
            canvas.drawPath(s.toPath(), finishedPaint)
        }
    }
}
