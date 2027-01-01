package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View


/** Pen style shared by the live-stroke view and the page export paint. */
val penColor: Int = 0xFF000000.toInt()
val penWidth: Float = PEN_WIDTH_PT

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
 * the touch path appends incrementally with no list copies. The path is in
 * page units; the view transform (translate + scale + clip to the sheet) is
 * applied in onDraw.
 */
class LiveStrokeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** The view transform (page <-> screen). Owned and set by PageView. */
    var viewTransform: ViewTransform = ViewTransform()

    /** Pen width in page units; used to outset the live-stroke invalidation rect. */
    var penWidthPageUnits: Float = PEN_WIDTH_PT

    private val paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
        color = penColor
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

    /**
     * Maps a page-space dirty rect to screen px through [viewTransform] and
     * invalidates it on the live-stroke view. The rect is outset by
     * [penWidthPageUnits] * scale + 2 px so the round caps/joins are fully
     * covered; left/top are floored and right/bottom are ceiled so the
     * resulting device pixels fully contain the page-space region.
     */
    fun invalidatePageRect(left: Float, top: Float, right: Float, bottom: Float) {
        val t = viewTransform
        val outset = penWidthPageUnits * t.scale + 2f
        invalidate(
            kotlin.math.floor(left * t.scale + t.tx - outset).toInt(),
            kotlin.math.floor(top * t.scale + t.ty - outset).toInt(),
            kotlin.math.ceil(right * t.scale + t.tx + outset).toInt(),
            kotlin.math.ceil(bottom * t.scale + t.ty + outset).toInt()
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (livePath.isEmpty) return
        val t = viewTransform
        canvas.save()
        canvas.translate(t.tx, t.ty)
        canvas.scale(t.scale, t.scale)
        canvas.clipRect(0, 0, PAGE_WIDTH.toInt(), PAGE_HEIGHT.toInt())
        canvas.drawPath(livePath, paint)
        canvas.restore()
    }
}
