package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * Renders the live (in-progress) stroke.
 *
 * This is a stand-in for androidx.ink.InProgressStrokesView built on plain
 * Android Canvas. It draws the renderer's [InkStrokeRenderer.inProgressPath]
 * by reference, so the touch path appends incrementally with no list copies.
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
        color = 0xFF000000.toInt()
        strokeWidth = 2.0f
    }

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
