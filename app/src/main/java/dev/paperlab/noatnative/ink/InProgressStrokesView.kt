package dev.paperlab.noatnative.ink

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * Renders live (in-progress) strokes.
 *
 * This is a minimal stand-in for androidx.ink.InProgressStrokesView. The rest of
 * the app depends on [StrokeRenderer] rather than this class directly, so
 * Milestone 2 can swap in the real androidx.ink artifact without changing the
 * drawing abstraction.
 */
class InProgressStrokesView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    // Single-finger drawing: one live stroke at a time.
    private var points: List<StrokePoint> = emptyList()
    private var style = StrokeStyle()

    fun setLiveStroke(points: List<StrokePoint>, style: StrokeStyle) {
        this.points = points.toList()
        this.style = style
        paint.color = style.color
        paint.strokeWidth = style.width
        invalidate()
    }

    fun clearLiveStroke() {
        if (points.isNotEmpty()) {
            points = emptyList()
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (points.size < 2) return
        val path = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (p in points.drop(1)) {
                lineTo(p.x, p.y)
            }
        }
        canvas.drawPath(path, paint)
    }
}
