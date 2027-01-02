package dev.paperlab.noatnative

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/**
 * Draws committed (finished) strokes for [CanvasStrokeRenderer].
 *
 * Retained geometry only: each stroke's chunks are drawn FILL with antialiasing.
 * [Canvas.getClipBounds] works on all API levels (unlike [Canvas.quickReject],
 * API 30+). Culling happens at stroke level, then per chunk. The shared ink
 * paint (with or without the AGSL grain shader, decided by [InkShaders]) is one
 * paint for all chunks of all strokes; the plain fallback paint is used whenever
 * shaders are disabled or drawing throws.
 */
internal class FinishedStrokeDrawer {
    /** Plain finished-stroke paint (no shader): fallback for the whole process. */
    private val plainFinishedPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
    }

    /** Reused clip rect for the per-frame culling test (no per-stroke allocation). */
    private val clipRect = Rect()

    /**
     * Draws each chunk whose bounds intersect the canvas clip, skipping strokes
     * queued for erase this drag. Falls back to the plain paint for the rest of
     * the process when shader drawing throws.
     */
    fun draw(
        canvas: Canvas,
        store: StrokeStore,
        pendingErase: List<FinishedStrokeGeometry>
    ) {
        if (!canvas.getClipBounds(clipRect)) return
        val useShaders = canvas.isHardwareAccelerated && ShaderSupport.enabled && ShaderDecision.ENABLE_SHADERS
        try {
            drawAll(canvas, store, pendingErase, useShaders)
        } catch (t: Throwable) {
            if (!useShaders) throw t // plain paint failed too: not a shader problem
            // A shader broke mid-draw: disable shaders for the rest of the
            // process and repaint this frame with the plain paint.
            ShaderSupport.onShaderFailure()
            drawAll(canvas, store, pendingErase, useShaders = false)
        }
    }

    private fun drawAll(
        canvas: Canvas,
        store: StrokeStore,
        pendingErase: List<FinishedStrokeGeometry>,
        useShaders: Boolean
    ) {
        // Hoisted: one volatile read + uncontended check per draw call, not per stroke.
        val grain = if (useShaders) InkShaders.inkPaint() else null
        for (s in store.all) {
            if (s in pendingErase) continue // erased this drag: hide until completeErase commits
            if (!intersects(clipRect, s.bounds)) continue
            // The grain paint is black by construction (ink is black in every
            // theme); the plain paint needs the per-stroke colour.
            val paint = grain ?: plainFinishedPaint.apply { color = s.color }
            for (c in s.drawChunks) {
                if (!intersects(clipRect, c.bounds)) continue
                canvas.drawPath(c.path, paint)
            }
        }
    }

    /** True when [clip] (a [Rect]) and [bounds] (a [RectF]) overlap. No allocation. */
    private fun intersects(clip: Rect, bounds: RectF): Boolean {
        return bounds.left < clip.right.toFloat()
            && bounds.right > clip.left.toFloat()
            && bounds.top < clip.bottom.toFloat()
            && bounds.bottom > clip.top.toFloat()
    }
}
