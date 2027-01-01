package dev.paperlab.noatnative

/**
 * Selects the live-stroke rendering surface based on API level and whether
 * the front-buffered surface failed.
 *
 * Pure Kotlin: no Android types, fully unit-testable on a plain JVM. The
 * caller maps [Kind] to the concrete view (LowLatencyCanvasView for
 * [FRONT_BUFFERED], the existing plain-Canvas liveView for [LEGACY]).
 */
sealed class LiveSurfaceKind {
    /** LowLatencyCanvasView front-buffered surface (API 29+). */
    object FRONT_BUFFERED : LiveSurfaceKind()
    /** Existing plain-Canvas LiveStrokeView path (API < 29 or front buffer failed). */
    object LEGACY : LiveSurfaceKind()
}

/** LowLatencyCanvasView is available from API 29. */
private const val MIN_API_FOR_FRONT_BUFFER = 29

/**
 * Selects the live-stroke surface.
 *
 * @param sdkInt the device's [android.os.Build.VERSION.SDK_INT] (passed in so
 *   this stays pure and testable)
 * @param frontBufferFailed true when a previous attempt to use the front
 *   buffer failed (surface loss, unsupported config, etc.)
 * @return [LiveSurfaceKind.FRONT_BUFFERED] when API 29+ and the front buffer
 *   is healthy; otherwise [LiveSurfaceKind.LEGACY].
 */
object LiveSurfaceSelector {
    fun select(sdkInt: Int, frontBufferFailed: Boolean): LiveSurfaceKind {
        return if (sdkInt >= MIN_API_FOR_FRONT_BUFFER && !frontBufferFailed) {
            LiveSurfaceKind.FRONT_BUFFERED
        } else {
            LiveSurfaceKind.LEGACY
        }
    }
}
