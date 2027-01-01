package dev.paperlab.noatnative

import android.graphics.PointF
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
    private val renderer: CanvasStrokeRenderer,
    private val liveView: LiveStrokeView,
    override val transformProvider: TransformProvider
) : LiveStrokeSurface {

    override var onFailure: ((Throwable) -> Unit)? = null

    /** Max stroke width (1.4x base) used to outset the invalidation rect. */
    private val maxWidthPt = SpeedWidth.MAX * PEN_WIDTH_PT

    /** Dirty rect of live points accumulated since the last invalidation (page units). */
    private val dirtyBounds = RectF()

    override fun begin(pointX: Float, pointY: Float, widthByte: Int) {
        dirtyBounds.setEmpty()
    }

    override fun append(fromIndex: Int, toIndex: Int) {
        val points = renderer.capturedPointsInRange(fromIndex, toIndex)
        if (points.isEmpty()) return
        try {
            for (p in points) {
                expandDirty(p.x, p.y)
            }
            val t = transformProvider
            liveView.invalidatePageRect(
                dirtyBounds.left - maxWidthPt, dirtyBounds.top - maxWidthPt,
                dirtyBounds.right + maxWidthPt, dirtyBounds.bottom + maxWidthPt
            )
        } catch (e: Throwable) {
            onFailure?.invoke(e)
        }
    }

    override fun setPredicted(predictedPoints: List<FloatArray>?) {
        // Legacy surface has no front buffer: prediction drawing is front-buffer only.
        // Predicted points are never stored in the stroke (handled by PredictionController).
    }

    override fun commit() {
        // Renderer already committed the stroke to StrokeStore; clear the live path.
        dirtyBounds.setEmpty()
    }

    override fun cancel() {
        dirtyBounds.setEmpty()
        liveView.clearLiveStroke()
    }

    override fun release() {
        dirtyBounds.setEmpty()
    }

    private fun expandDirty(x: Float, y: Float) {
        if (dirtyBounds.isEmpty) {
            dirtyBounds.set(x - maxWidthPt, y - maxWidthPt, x + maxWidthPt, y + maxWidthPt)
        } else {
            dirtyBounds.left = kotlin.math.min(dirtyBounds.left, x - maxWidthPt)
            dirtyBounds.top = kotlin.math.min(dirtyBounds.top, y - maxWidthPt)
            dirtyBounds.right = kotlin.math.max(dirtyBounds.right, x + maxWidthPt)
            dirtyBounds.bottom = kotlin.math.max(dirtyBounds.bottom, y + maxWidthPt)
        }
    }
}
