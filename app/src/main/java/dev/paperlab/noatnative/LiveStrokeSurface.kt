package dev.paperlab.noatnative

/**
 * Surface that renders the live (in-progress) stroke with minimal latency.
 *
 * Two implementations share this contract:
 * - [LegacyLiveSurface] (this lane): the existing plain-Canvas path on [LiveStrokeView], used
 *   below API 29 and as the failure fallback.
 * - [FrontBufferedLiveSurface] (SUB lane): [androidx.graphics.graphicscore.LowLatencyCanvasView]
 *   front-buffered drawing on API 29+.
 *
 * All coordinates are page units (B5 PDF points). The surface converts page-space points to
 * screen space at draw time using the [TransformProvider]; it never mutates stroke state and
 * never touches Android views on the render thread.
 *
 * One [LiveStrokeSurface] is created per live stroke: [begin] starts it, [append] feeds each
 * captured point (including batched historical points), [commit] hands the finished stroke over,
 * [cancel] discards a partial stroke, and [release] tears the surface down.
 */
interface LiveStrokeSurface {
    /** Starts a new live stroke at the first captured point (page units). */
    fun begin(pointX: Float, pointY: Float, widthByte: Int)

    /**
     * Appends newly captured points since the previous append.
     * [fromIndex] (inclusive) to [toIndex] (exclusive) index into the renderer's captured-point
     * list; each point carries its page-space x, y and the per-point width byte from F1's
     * [SpeedWidth]. The surface renders only these new points — it never replays earlier ones.
     */
    fun append(fromIndex: Int, toIndex: Int)

    /**
     * Replaces the predicted tail with [predictedPoints] (page-space points, width byte 128 =
     * base width) or clears it when null. Called once per frame. Predicted points are never
     * stored in the stroke.
     */
    fun setPredicted(predictedPoints: List<FloatArray>?)

    /** Hands the finished stroke to the surface so it can draw it in the same frame the normal
     *  view draws the finished stroke (no vanishing, no doubling). */
    fun commit()

    /** Discards the partial live stroke; clears the front buffer. */
    fun cancel()

    /** Releases surface resources (detach / surface loss). No-op safe to call multiple times. */
    fun release()

    /** Invoked by the surface when it cannot render (render-thread exception, surface loss).
     *  The integrator switches to the legacy surface for the rest of the process. */
    var onFailure: ((Throwable) -> Unit)?

    /** Provides the current ViewTransform matrix values (scale, tx, ty) read at draw time. */
    val transformProvider: TransformProvider
}

/** Provides the current ViewTransform (page <-> screen) to a live surface at draw time. */
interface TransformProvider {
    /** Screen px per page unit. */
    val scale: Float
    /** Screen X of page X = 0. */
    val tx: Float
    /** Screen Y of page Y = 0. */
    val ty: Float
}

/** One captured live point: page-space x, y and the F1 speed-width byte (0..255). */
data class LivePoint(val x: Float, val y: Float, val widthByte: Int)
