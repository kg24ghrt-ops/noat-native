package dev.paperlab.noatnative

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window

/**
 * Registers the window frame-metrics listener and feeds real frame times
 * (FrameMetrics TOTAL_DURATION, not callback intervals) into
 * [FrameStatsTracker]. The UI callback ([onSample]) fires at most about once
 * per second, on the main thread (the listener handler); the host supplies
 * the per-sample input delay and stroke count itself.
 *
 * Extracted from PageView to keep that file focused (and under 400 lines).
 */
class FrameMetricsWatcher(
    private val window: Window,
    private val tracker: FrameStatsTracker,
    private val onSample: (snapshot: FrameStats) -> Unit
) {
    private var lastUiMs = 0L

    /** Starts listening. Call once. */
    fun start() {
        window.addOnFrameMetricsAvailableListener(
            object : Window.OnFrameMetricsAvailableListener {
                override fun onFrameMetricsAvailable(
                    window: Window,
                    frameMetrics: FrameMetrics,
                    dropCount: Int
                ) {
                    val durationMs =
                        frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION).toDouble() / 1_000_000.0
                    val isFirstDraw = frameMetrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L
                    tracker.onFrame(durationMs, isFirstDraw)
                    if (SystemClock.uptimeMillis() - lastUiMs > 1000) {
                        lastUiMs = SystemClock.uptimeMillis()
                        onSample(tracker.snapshot())
                    }
                }
            },
            Handler(Looper.getMainLooper())
        )
    }

    /** Clears the ~1 s UI throttle so the next sample refreshes immediately. */
    fun resetUiThrottle() {
        lastUiMs = 0L
    }
}
