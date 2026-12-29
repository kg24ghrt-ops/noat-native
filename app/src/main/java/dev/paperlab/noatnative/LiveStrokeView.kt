package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/** Pen style shared by the live-stroke view and the page export paint. */
val penColor: Int = 0xFF000000.toInt()
val penWidth: Float = 2.0f

fun penPaint(): Paint = Paint().apply {
    isAntiAlias = true
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
    color = penColor
    strokeWidth = penWidth
}

/**
 * Renders the live (in-progress) stroke.
 *
 * Draws the renderer's [CanvasStrokeRenderer.inProgressPath] by reference, so
 * the touch path appends incrementally with no list copies.
 */
class LiveStrokeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = penPaint()

    private var livePath: Path = Path()

    /**
     * Updates the live path by reference. The caller ([PageView]) owns
     * invalidation and passes a dirty rect, so touch moves only redraw the
     * region the stroke actually touched.
     */
    fun setLivePath(path: Path) {
        livePath = path
    }

    fun clearLiveStroke() {
        livePath = Path()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (livePath.isEmpty) return
        canvas.drawPath(livePath, paint)
    }
}
