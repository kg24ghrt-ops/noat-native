package dev.paperlab.noatnative

import android.graphics.RectF

/**
 * Legacy implementation of [LiveStrokeSurface] for API < 29 and as the failure
 * fallback. Wraps the existing path-on-[LiveStrokeView] behaviour behind the
 * interface: the renderer maintains [CanvasStrokeRenderer.inProgressPath] and
 * [LiveStrokeView] draws it; this surface coordinates invalidation so the live
 * stroke redraws only where the finger moved.
 *
 * Coordinates are page units; [transformProvider] converts to screen px at
 * invalidation time. Never touches views on any thread other than the UI thread.
 */
class LegacyLiveSurface(
    private val liveView: LiveStrokeView,
    override val transformProvider: TransformProvider
) : LiveStrokeSurface {

    override var onFailure: ((Throwable) -> Unit)? = null

    /** Dirty rect of live points accumulated since the last invalidation (page units, no padding). */
    private val dirtyBounds = RectF()

    /** Last appended point, used to expand the dirty rect over the segment between consecutive points. */
    private var lastAppended: LivePoint? = null

    override fun begin(pointX: Float, pointY: Float, widthByte: Int) {
        dirtyBounds.setEmpty()
        lastAppended = LivePoint(pointX, pointY, widthByte)
    }

    override fun append(points: List<LivePoint>) {
        if (points.isEmpty()) return
        try {
            for (p in points) {
                // Include the whole segment from the previous point to this one, not just
                // the endpoints: a long fast segment's ribbon must be invalidated too,
                // otherwise the middle of the segment can stay undrawn.
                lastAppended?.let { expandSegment(it, p) }
                expandDirty(p.x, p.y)
                lastAppended = p
            }
            val t = transformProvider
            liveView.invalidatePageRect(
                dirtyBounds.left, dirtyBounds.top,
                dirtyBounds.right, dirtyBounds.bottom
            )
            dirtyBounds.setEmpty() // reset so the next append invalidates only new points
        } catch (e: Throwable) {
            onFailure?.invoke(e)
        }
    }

    override fun setPredicted(predictedPoints: List<LivePoint>?) {
        // Legacy surface has no front buffer: prediction drawing is front-buffer only.
        // Predicted points are never stored in the stroke (handled by PredictionController).
    }

    override fun commit() {
        // Renderer already committed the stroke to StrokeStore; clear the live path.
        dirtyBounds.setEmpty()
        lastAppended = null
    }

    override fun cancel() {
        dirtyBounds.setEmpty()
        lastAppended = null
        liveView.clearLiveStroke()
    }

    override fun release() {
        dirtyBounds.setEmpty()
        lastAppended = null
    }

    private fun expandSegment(a: LivePoint, b: LivePoint) {
        // Rect spanning a→b covers the capsule around the segment (any point on the
        // segment plus its ribbon lies inside the bbox of a∪b expanded by the max
        // half width). Outset by the maximum stroke half width (1.4x base / 2).
        val outset = SpeedWidth.MAX * PEN_WIDTH_PT
        val left = kotlin.math.min(a.x, b.x) - outset
        val right = kotlin.math.max(a.x, b.x) + outset
        val top = kotlin.math.min(a.y, b.y) - outset
        val bottom = kotlin.math.max(a.y, b.y) + outset
        if (dirtyBounds.isEmpty) {
            dirtyBounds.set(left, top, right, bottom)
        } else {
            dirtyBounds.left = kotlin.math.min(dirtyBounds.left, left)
            dirtyBounds.top = kotlin.math.min(dirtyBounds.top, top)
            dirtyBounds.right = kotlin.math.max(dirtyBounds.right, right)
            dirtyBounds.bottom = kotlin.math.max(dirtyBounds.bottom, bottom)
        }
    }

    private fun expandDirty(x: Float, y: Float) {
        if (dirtyBounds.isEmpty) {
            dirtyBounds.set(x, y, x, y)
        } else {
            dirtyBounds.left = kotlin.math.min(dirtyBounds.left, x)
            dirtyBounds.top = kotlin.math.min(dirtyBounds.top, y)
            dirtyBounds.right = kotlin.math.max(dirtyBounds.right, x)
            dirtyBounds.bottom = kotlin.math.max(dirtyBounds.bottom, y)
        }
    }
}
