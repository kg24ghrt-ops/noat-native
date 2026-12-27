package dev.paperlab.noatnative

import android.app.Activity
import android.content.ClipboardManager
import android.content.ClipData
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
import android.widget.Toast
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
 * - [InProgressStrokesView] renders the live stroke; finished strokes are
 *   drawn by the [StrokeRenderer].
 * - Frame metrics are drawn by [InkCanvasView] at most once per second from
 *   [PageView.startFrameMetrics]; the frame listener never drives per-frame
 *   invalidation of the ink canvas.
 * - Clear / Copy-results buttons live in the toolbar.
 */
class PageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val renderer: StrokeRenderer = InkStrokeRenderer()
    private val tracker = FrameStatsTracker()
    private val contentRect = Rect()
    private var lastMetricsUiMs = 0L
    private var frameMetricsStarted = false

    private val liveView = InProgressStrokesView(context)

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
        addView(buildToolbar())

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
                    FrameStats(-1.0, -1.0, -1.0, -1.0, 0, 0, 0, 0.0, -1.0),
                    0L,
                    0
                )
            }
        }
        val copy = MaterialButton(context).apply {
            text = "Copy results"
            setOnClickListener { copyResults() }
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

    private fun copyResults() {
        val m = tracker.snapshot()
        val memoryInfo = android.os.Debug.MemoryInfo()
        android.os.Debug.getMemoryInfo(memoryInfo)
        val pssKb = memoryInfo.totalPss
        val json = buildString {
            append("{")
            append("\"p50Ms\":").append(m.p50Ms).append(',')
            append("\"p90Ms\":").append(m.p90Ms).append(',')
            append("\"p99Ms\":").append(m.p99Ms).append(',')
            append("\"worstMs\":").append(m.worstMs).append(',')
            append("\"frameCount\":").append(m.frameCount).append(',')
            append("\"totalFrames\":").append(m.totalFrames).append(',')
            append("\"jankFrames\":").append(m.jankFrames).append(',')
            append("\"jankPercent\":").append(m.jankPercent).append(',')
            append("\"firstDrawFrameMs\":").append(m.firstDrawFrameMs).append(',')
            append("\"inputDelayMs\":").append(renderer.lastInputDelayMs).append(',')
            append("\"strokeCount\":").append(renderer.finishedStrokes.size).append(',')
            append("\"pointCountRaw\":").append(renderer.pointCountRaw).append(',')
            append("\"pointCountKept\":").append(renderer.pointCountKept).append(',')
            append("\"pssKb\":").append(pssKb)
            append("}")
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("noat_metrics", json))
        Toast.makeText(context, "Results copied", Toast.LENGTH_SHORT).show()
    }

    /** View coordinates -> page coordinates, using the page content rect. */
    fun viewToPage(viewX: Float, viewY: Float): PagePoint =
        viewToPage(viewX, viewY, contentRect.left.toFloat(), contentRect.top.toFloat())
}
