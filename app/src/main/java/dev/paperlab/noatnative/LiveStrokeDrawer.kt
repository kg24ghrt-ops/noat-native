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
 * here, so the render thread can call [drawSegment] safely.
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

    /** Half width (page units) for [widthByte], via [SpeedWidth.byteToWidthPt] — shared with committed strokes. */
    fun halfWidth(widthByte: Int): Float = SpeedWidth.byteToWidthPt(widthByte) / 2f

    /**
     * Draws one page-space segment from (x0, y0) to (x1, y1) with per-end width
     * bytes [w0] and [w1], converted to screen space at draw time via [provider].
     * The segment is drawn as a filled variable-width outline with round ends,
     * matching the committed stroke's variable-width style.
     */
    fun drawSegment(
        canvas: Canvas,
        x0: Float, y0: Float,
        x1: Float, y1: Float,
        w0: Int, w1: Int,
        provider: TransformProvider
    ) {
        val sx0 = toScreenX(x0, provider)
        val sy0 = toScreenY(y0, provider)
        val sx1 = toScreenX(x1, provider)
        val sy1 = toScreenY(y1, provider)
        // Half width is in page units; scale it to screen space so the live stroke
        // width stays consistent with the committed stroke at any zoom level.
        val scale = provider.scale
        val h0 = halfWidth(w0) * scale
        val h1 = halfWidth(w1) * scale

        segmentPath.rewind()
        val dx = sx1 - sx0
        val dy = sy1 - sy0
        val len = kotlin.math.sqrt(dx * dx + dy * dy)
        if (len < 1e-6f) {
            // Zero-length segment: filled round dot.
            segmentPath.addOval(sx0 - h0, sy0 - h0, sx0 + h0, sy0 + h0, Path.Direction.CW)
        } else {
            val nx = -dy / len
            val ny = dx / len
            val l0x = sx0 + nx * h0
            val l0y = sy0 + ny * h0
            val r0x = sx0 - nx * h0
            val r0y = sy0 - ny * h0
            val l1x = sx1 + nx * h1
            val l1y = sy1 + ny * h1
            val r1x = sx1 - nx * h1
            val r1y = sy1 - ny * h1
            segmentPath.moveTo(l0x, l0y)
            segmentPath.lineTo(l1x, l1y)
            segmentPath.lineTo(r1x, r1y)
            segmentPath.lineTo(r0x, r0y)
            segmentPath.close()
            // Round ends keep joins gap-free between consecutive segments.
            segmentPath.addOval(sx0 - h0, sy0 - h0, sx0 + h0, sy0 + h0, Path.Direction.CW)
            segmentPath.addOval(sx1 - h1, sy1 - h1, sx1 + h1, sy1 + h1, Path.Direction.CW)
        }
        canvas.drawPath(segmentPath, paint)
    }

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
