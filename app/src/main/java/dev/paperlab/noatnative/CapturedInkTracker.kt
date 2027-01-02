package dev.paperlab.noatnative

/**
 * Page-space record of the ink batches drawn into the front buffer, so the
 * surface can restore captured ink after clearing the predicted-tail region.
 *
 * The front buffer retains captured ink across frames; the predicted tail is
 * transient and is erased with a rectangle clear before the next frame's tail
 * draw. That clear erases EVERYTHING in the rectangle — including captured
 * ink — so anything erased must be redrawn from the captured stream. This
 * tracker mirrors exactly what [FrontBufferedLiveSurface] drew, batch by
 * batch (same carry-over point, same kept-point sequence, same widths), and
 * answers "which batches intersect this rect" so the surface can redraw just
 * those after the clear. Redrawing goes through the same
 * [StrokeBuilder.buildOutlinePath] used everywhere else, so restored pixels
 * match the originally drawn ones.
 *
 * All coordinates are page units. Pure Kotlin, no Android types; unit-testable
 * on a plain JVM. [FrontBufferedLiveSurface] reads and mutates it only under
 * its state lock, matching the render thread's draw path.
 */
class CapturedInkTracker {

    /** One appended batch of captured points and its page-space bounds (points ± max half width). */
    data class Batch(val points: List<LivePoint>, val bounds: StrokeBounds)

    private val batches = ArrayList<Batch>()

    /** Number of recorded batches. */
    val batchCount: Int
        get() = batches.size

    /** Drops all batches (front buffer was fully cleared). */
    fun clear() {
        batches.clear()
    }

    /** Records one appended batch and its page-space bounds. Points are copied. */
    fun append(batchPoints: List<LivePoint>) {
        if (batchPoints.isEmpty()) return
        val copy = batchPoints.toList()
        batches.add(Batch(copy, boundsOf(copy)!!))
    }

    /** Replaces all batches with a single batch spanning [points] (full redraw path). */
    fun rebuildFull(points: List<LivePoint>) {
        clear()
        append(points)
    }

    /** Returns every batch whose bounds intersect [rect] (page units). */
    fun intersecting(rect: StrokeBounds): List<Batch> =
        batches.filter { intersects(it.bounds, rect) }

    companion object {
        /** Page-space bounds of [points] inflated by the maximum half width; null when empty. */
        fun boundsOf(points: List<LivePoint>): StrokeBounds? {
            if (points.isEmpty()) return null
            var minX = points[0].x
            var minY = points[0].y
            var maxX = points[0].x
            var maxY = points[0].y
            var maxHalf = SpeedWidth.byteToHalfWidthPt(points[0].widthByte)
            for (i in 1 until points.size) {
                val p = points[i]
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
                val h = SpeedWidth.byteToHalfWidthPt(p.widthByte)
                if (h > maxHalf) maxHalf = h
            }
            return StrokeBounds(minX - maxHalf, minY - maxHalf, maxX + maxHalf, maxY + maxHalf)
        }

        /** True when [a] and [b] overlap (touching edges count as overlap for clearing). */
        fun intersects(a: StrokeBounds, b: StrokeBounds): Boolean =
            a.minX <= b.maxX && a.maxX >= b.minX && a.minY <= b.maxY && a.maxY >= b.minY

        /**
         * Screen-space bounds of the predicted-tail clear region: every tail point (plus
         * [tailStart], the last captured point the tail connects to) expanded by its half
         * width and then by [marginPx] for antialiasing. The SAME outset bounds must be used
         * for the actual CLEAR drawRect, the redraw clip, and the page-space tracker query —
         * clearing more than is restored would punch permanent holes into captured ink.
         */
        fun tailScreenBounds(
            tailStart: LivePoint?,
            tail: List<LivePoint>,
            scale: Float,
            tx: Float,
            ty: Float,
            marginPx: Float
        ): StrokeBounds? {
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            var any = false
            fun eat(p: LivePoint) {
                val h = SpeedWidth.byteToHalfWidthPt(p.widthByte) * scale + marginPx
                val sx = p.x * scale + tx
                val sy = p.y * scale + ty
                if (sx - h < minX) minX = sx - h
                if (sx + h > maxX) maxX = sx + h
                if (sy - h < minY) minY = sy - h
                if (sy + h > maxY) maxY = sy + h
                any = true
            }
            if (tailStart != null) eat(tailStart)
            for (p in tail) eat(p)
            if (!any) return null
            return StrokeBounds(minX, minY, maxX, maxY)
        }

        /** Converts a screen-space rect to page space (inverse of the screen transform). */
        fun screenToPageBounds(screen: StrokeBounds, scale: Float, tx: Float, ty: Float): StrokeBounds =
            StrokeBounds(
                (screen.minX - tx) / scale,
                (screen.minY - ty) / scale,
                (screen.maxX - tx) / scale,
                (screen.maxY - ty) / scale
            )

        /** Converts a page-space rect to screen space. */
        fun pageToScreenBounds(page: StrokeBounds, scale: Float, tx: Float, ty: Float): StrokeBounds =
            StrokeBounds(
                page.minX * scale + tx,
                page.minY * scale + ty,
                page.maxX * scale + tx,
                page.maxY * scale + ty
            )
    }
}

/**
 * Snapshot of the transform the retained front-buffer ink was drawn under.
 * If the transform changes mid-stroke, previously drawn pixels are stale and a
 * clipped partial redraw would land under the wrong transform, so the surface
 * falls back to a full clear+redraw instead.
 */
data class InkTransformStamp(val scale: Float, val tx: Float, val ty: Float) {
    companion object {
        fun of(transform: TransformProvider): InkTransformStamp =
            InkTransformStamp(transform.scale, transform.tx, transform.ty)
    }
}
