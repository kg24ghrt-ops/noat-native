package dev.paperlab.noatnative

import android.app.Activity
import android.content.ClipboardManager
import android.content.ClipData
import android.content.Context
import android.graphics.PointF
import android.graphics.Rect
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Gravity
import android.view.Window
import android.view.Window.OnFrameMetricsAvailableListener
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import com.google.android.material.button.MaterialButton
import dev.paperlab.noatnative.ink.InProgressStrokesView
import dev.paperlab.noatnative.ink.StrokePoint
import dev.paperlab.noatnative.ink.StrokeStyle

/**
 * The page view: fills the screen in edge-to-edge mode.
 *
 * - Window insets are handled deliberately through [WindowInsetsCompat]; the
 *   page content rect is the inset-free area.
 * - Touch lands on [InkCanvasView] which uses its own local coordinates
 *   ([MotionEvent.getX]/[getY]), never rawX/rawY.
 * - [InProgressStrokesView] renders the live stroke; finished strokes are
 *   drawn by the [StrokeRenderer].
 * - A measurement overlay and Clear / Copy-results buttons live here.
 */
class PageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val canvas = InkCanvasView(context)
    private val liveView = InProgressStrokesView(context)
    private val renderer: StrokeRenderer = InkStrokeRenderer()
    private val tracker = FrameMetricsTracker()

    private val contentRect = Rect()
    private var lastMetricsUiMs = 0L

    init {
        setBackgroundColor(0xFFF5F5F0.toInt()) // off-white, edge-to-edge

        // Live-stroke view overlays the canvas; both fill the content rect.
        val match = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        liveView.layoutParams = match
        canvas.layoutParams = match

        canvas.bind(renderer) { points: List<PointF> ->
            liveView.setLiveStroke(
                points.map { StrokePoint(it.x, it.y, SystemClock.uptimeMillis()) },
                StrokeStyle()
            )
        }

        addView(canvas)
        addView(liveView) // drawn on top of canvas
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
            startFrameMetrics()
            insets
        }
    }

    private fun buildToolbar(): LinearLayout {
        // A small host row so Clear and Copy sit side by side.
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
                canvas.updateMetrics(FrameMetrics(0, 0, 0, 0, 0, 0, FrameMetrics.FIRST_DRAW_FRAME), 0)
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
                tracker.onFrameTick()
                // Throttle UI refreshes so frame metrics don't hammer the UI thread.
                if (SystemClock.uptimeMillis() - lastMetricsUiMs > 250) {
                    lastMetricsUiMs = SystemClock.uptimeMillis()
                    val m = tracker.snapshot()
                    canvas.updateMetrics(m, renderer.lastInputDelayMs)
                }
            }
        }
        window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
    }

    private fun copyResults() {
        val m = tracker.snapshot()
        val memoryInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(memoryInfo)
        val pssKb = memoryInfo.totalPss
        val json = buildString {
            append("{")
            append("\"p50Ms\":").append(m.p50Ms).append(',')
            append("\"p90Ms\":").append(m.p90Ms).append(',')
            append("\"p99Ms\":").append(m.p99Ms).append(',')
            append("\"worstMs\":").append(m.worstMs).append(',')
            append("\"frameCount\":").append(m.frameCount).append(',')
            append("\"jankFrames\":").append(m.jankFrames).append(',')
            append("\"firstDrawFrameMs\":").append(m.firstDrawFrameMs).append(',')
            append("\"inputDelayMs\":").append(renderer.lastInputDelayMs).append(',')
            append("\"strokeCount\":").append(renderer.finishedStrokes.size).append(',')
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
