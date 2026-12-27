package dev.paperlab.noatnative

import android.app.Activity
import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.Window.OnFrameMetricsAvailableListener
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import com.google.android.material.button.MaterialButton

/**
 * The page view: fills the screen in edge-to-edge mode.
 *
 * - Window insets are handled deliberately through [WindowInsetsCompat]; the
 *   page content rect is the inset-free area.
 * - Touch lands on [InkCanvasView] which uses its own local coordinates
 *   ([MotionEvent.getX]/[getY]), never rawX/rawY.
 * - [LiveStrokeView] renders the live stroke; finished strokes are drawn by
 *   the [StrokeRenderer].
 * - Frame metrics are drawn by [InkCanvasView] at most once per second from
 *   [PageView.startFrameMetrics]; the frame listener never drives per-frame
 *   invalidation of the ink canvas. The measurement text is drawn below the
 *   toolbar so the Clear/Copy buttons do not hide it.
 * - Clear / Copy-results buttons live in the toolbar.
 */
class PageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val renderer: StrokeRenderer = CanvasStrokeRenderer()
    private val tracker = FrameStatsTracker()
    private val results = ResultsCopier(context, tracker, renderer)
    private val contentRect = Rect()
    private var lastMetricsUiMs = 0L
    private var frameMetricsStarted = false

    private val liveView = LiveStrokeView(context)

    private val canvas = InkCanvasView(context) {
        // Live path is appended incrementally by the renderer; draw it here.
        liveView.setLivePath(renderer.inProgressPath)
        // Invalidate only the region the live stroke touched since the last
        // frame (expanded by the stroke width), not the whole view.
        val dirty = renderer.takeDirtyBounds()
        if (dirty.isEmpty) liveView.invalidate() else liveView.invalidate(
            dirty.left.toInt(), dirty.top.toInt(), dirty.right.toInt(), dirty.bottom.toInt()
        )
    }

    init {
        setBackgroundColor(0xFFF5F5F0.toInt()) // off-white, edge-to-edge

        val match = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        canvas.layoutParams = match
        liveView.layoutParams = match

        canvas.bind(renderer)

        addView(canvas)
        addView(liveView)      // drawn on top of canvas

        val toolbar = buildToolbar()
        val toolbarHeight = toolbar.layoutParams.height
        canvas.toolbarBottom = toolbarHeight // draw measurement text below the toolbar
        addView(toolbar)

        // Edge-to-edge: the window draws under the system bars; we read insets
        // deliberately and keep the page content rect inset-free.
        WindowCompat.setDecorFitsSystemWindows((context as Activity).window, false)
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            setPadding(bars.left, bars.top, bars.right, bars.bottom)
            contentRect.set(
                bars.left, bars.top,
                (width - bars.right).coerceAtLeast(bars.left),
                (height - bars.bottom).coerceAtLeast(bars.top)
            )
            if (!frameMetricsStarted) {
                frameMetricsStarted = true
                startFrameMetrics()
            }
            insets
        }
    }

    private fun buildToolbar(): LinearLayout {
        val row = LinearLayout(context).apply {
            layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.density * 48f).toInt()
            ).apply { gravity = Gravity.TOP }
            orientation = LinearLayout.HORIZONTAL
        }

        val clear = MaterialButton(context).apply {
            text = "Clear"
            setOnClickListener {
                renderer.clear()
                liveView.clearLiveStroke()
                tracker.reset()
                canvas.setMetrics(
                    FrameStats.EMPTY,
                    0L,
                    0
                )
            }
        }
        val copy = MaterialButton(context).apply {
            text = "Copy results"
            setOnClickListener { results.copy() }
        }

        row.addView(clear)
        row.addView(copy)
        return row
    }

    private fun startFrameMetrics() {
        val window = (context as Activity).window
        val listener = object : OnFrameMetricsAvailableListener {
            override fun onFrameMetricsAvailable(
                window: Window,
                frameMetrics: android.view.FrameMetrics,
                dropCount: Int
            ) {
                val durationMs = frameMetrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION).toDouble() / 1_000_000.0
                val isFirstDraw = frameMetrics.getMetric(android.view.FrameMetrics.FIRST_DRAW_FRAME) == 1L
                tracker.onFrame(durationMs, isFirstDraw)
                // Refresh metrics text at most once per second; invalidate only
                // the ink canvas when new data is ready, never per frame.
                if (SystemClock.uptimeMillis() - lastMetricsUiMs > 1000) {
                    lastMetricsUiMs = SystemClock.uptimeMillis()
                    canvas.setMetrics(
                        tracker.snapshot(),
                        renderer.lastInputDelayMs,
                        renderer.finishedStrokes.size
                    )
                }
            }
        }
        window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
    }
}
