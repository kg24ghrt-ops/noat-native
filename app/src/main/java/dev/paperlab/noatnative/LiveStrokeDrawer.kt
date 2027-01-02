package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/**
 * Shared drawing code for the live stroke: converts page-space segments + width
 * bytes into screen-space outline drawing, using the SAME paint, width rule and
 * smoothing as committed strokes from F1 ([SpeedWidth.byteToWidthPt]) — not a
 * copy.
 *
 * All coordinates are page units until converted at draw time via
 * [TransformProvider]. No Android views and no mutable stroke state are touched
 * here, so the render thread can call [drawPoint] safely.
 *
 * Shared between [FrontBufferedLiveSurface] (front buffer) and, conceptually,
 * the committed-stroke draw path.
 */
object LiveStrokeDrawer {

    /** Paint matching the committed-stroke paint: FILL + antialiasing, pen color. Lazily initialized so the class loads on a plain JVM (no Android tooling needed for the pure conversion functions). */
    val paint: Paint by lazy {
        Paint().apply {
            isAntiAlias = true
            style = Paint.Style.FILL
            color = 0xFF000000.toInt() // penColor (LiveStrokeView.penColor)
        }
    }

    /** Reusable path for one segment outline (single instance, no per-frame allocation). */
    private val segmentPath: Path = Path()

    /** Screen X of page-space [x] using [provider]. */
    fun toScreenX(x: Float, provider: TransformProvider): Float =
        x * provider.scale + provider.tx

    /** Screen Y of page-space [y] using [provider]. */
    fun toScreenY(y: Float, provider: TransformProvider): Float =
        y * provider.scale + provider.ty

    /** Half width (page units) for [widthByte], via [SpeedWidth.byteToHalfWidthPt] — shared with committed strokes. */
    fun halfWidth(widthByte: Int): Float = SpeedWidth.byteToHalfWidthPt(widthByte)

    /** Draws a single captured point as a filled round dot of [widthByte]. */
    fun drawPoint(canvas: Canvas, x: Float, y: Float, widthByte: Int, provider: TransformProvider) {
        // Half width is in page units; scale it to screen space so the dot stays
        // consistent with the committed stroke at any zoom level.
        val h = halfWidth(widthByte) * provider.scale
        val sx = toScreenX(x, provider)
        val sy = toScreenY(y, provider)
        segmentPath.rewind()
        segmentPath.addOval(sx - h, sy - h, sx + h, sy + h, Path.Direction.CW)
        canvas.drawPath(segmentPath, paint)
    }
}
