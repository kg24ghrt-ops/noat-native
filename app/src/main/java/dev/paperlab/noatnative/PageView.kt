package dev.paperlab.noatnative

import android.app.Activity
import android.content.Context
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
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import dev.paperlab.noatnative.R
import dev.paperlab.noatnative.invalidateStrokeBounds
import com.google.android.material.button.MaterialButton
import java.util.concurrent.Executors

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
    private var lastMetricsUiMs = 0L
    private var frameMetricsStarted = false
    private var eraserMode = false

    private val liveView = LiveStrokeView(context)

    /** Debounced autosave: saves AUTOSAVE_DELAY_MS after the last change, on the main thread. */
    private val autosaveHandler = Handler(Looper.getMainLooper())
    private val autosaveRunnable = Runnable {
        savePageIfDirty()
    }

    /** Schedules (or reschedules) a debounced autosave AUTOSAVE_DELAY_MS from now. */
    private fun scheduleAutosave() {
        autosaveHandler.removeCallbacks(autosaveRunnable)
        autosaveHandler.postDelayed(autosaveRunnable, AUTOSAVE_DELAY_MS)
    }

    /** Cancels any pending debounced autosave. */
    fun cancelAutosave() {
        autosaveHandler.removeCallbacks(autosaveRunnable)
    }

    /** Executes page save disk I/O (snapshot, encode, fsync, rename) off the UI thread. */
    private val saveExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "page-save").apply { isDaemon = true }
    }

    /** Posts save results back to the main thread. */
    private val mainHandler = Handler(Looper.getMainLooper())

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

    /** Undo / Redo toolbar buttons, refreshed after every history change. */
    private lateinit var undoButton: MaterialButton
    private lateinit var redoButton: MaterialButton

    init {
        // Paper color, edge-to-edge: status/navigation bar insets continue the paper look.
        setBackgroundColor(ContextCompat.getColor(context, R.color.paper_color))

        val match = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        canvas.layoutParams = match
        liveView.layoutParams = match

        canvas.bind(renderer)

        addView(canvas)
        addView(liveView)      // drawn on top of canvas

        canvas.onHistoryChanged = {
            refreshToolbar()
            scheduleAutosave()
        }

        val toolbar = buildToolbar()
        val toolbarHeight = toolbar.layoutParams.height
        canvas.toolbarBottom = toolbarHeight // draw measurement text below the toolbar
        addView(toolbar)

        refreshToolbar()

        // Load the saved page before the first draw so there is no visible
        // flash of an empty page.
        loadPage()

        // Edge-to-edge: the window draws under the system bars; we read insets
        // deliberately and keep the page content rect inset-free.
        WindowCompat.setDecorFitsSystemWindows((context as Activity).window, false)
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            setPadding(bars.left, bars.top, bars.right, bars.bottom)
            if (!frameMetricsStarted) {
                frameMetricsStarted = true
                startFrameMetrics()
            }
            insets
        }
    }

    private fun buildToolbar(): LinearLayout {
        val density = resources.displayMetrics.density
        val row = LinearLayout(context).apply {
            layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT,
                (density * 48f).toInt()
            ).apply { gravity = Gravity.TOP }
            orientation = LinearLayout.HORIZONTAL
        }

        /** One toolbar button: shares the row width, stays on a single line. */
        fun button(text: String, onClick: (MaterialButton) -> Unit): MaterialButton {
            val hPad = (density * 4f).toInt() // smaller horizontal padding than the Material default
            return MaterialButton(context).apply {
                this.text = text
                layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT).apply {
                    weight = 1f
                }
                setSingleLine(true)
                setPadding(hPad, 0, hPad, 0)
                minWidth = 0 // let the button shrink below its default minimum on narrow screens
                setOnClickListener { onClick(this) }
            }
        }

        undoButton = button("Undo") { _ ->
            val changed = renderer.undo()
            if (changed.isNotEmpty()) {
                invalidateChanged(*changed.toTypedArray())
                refreshToolbar()
                scheduleAutosave()
            }
        }
        redoButton = button("Redo") { _ ->
            val restored = renderer.redo()
            if (restored.isNotEmpty()) {
                invalidateChanged(*restored.toTypedArray())
                refreshToolbar()
                scheduleAutosave()
            }
        }
        val mode = button("Pen") { b ->
            eraserMode = !eraserMode
            b.text = if (eraserMode) "Eraser" else "Pen"
            canvas.eraserMode = eraserMode
            refreshToolbar()
        }
        val clear = button("Clear") { _ ->
            renderer.clear()
            liveView.clearLiveStroke()
            tracker.reset()
            lastMetricsUiMs = 0L // refresh the metrics overlay on the next frame callback
            canvas.setMetrics(
                FrameStats.EMPTY,
                0L,
                0
            )
            refreshToolbar()
            scheduleAutosave()
        }
        val copy = button("Copy") { _ ->
            // A click copies the results JSON. Long-press behavior is unchanged
            // (none registered here; the system default long-press on a button
            // does not copy, so this matches today's behavior).
            results.copy()
        }

        row.addView(undoButton)
        row.addView(redoButton)
        row.addView(mode)
        row.addView(clear)
        row.addView(copy)
        return row
    }

    /** Re-evaluates the enabled state of Undo/Redo after a history change. */
    private fun refreshToolbar() {
        undoButton.isEnabled = renderer.canUndo
        redoButton.isEnabled = renderer.canRedo
    }

    /**
     * Invalidates only the union of [strokes]' bounds, expanded by each
     * stroke's width, after undo/redo/erase changed them.
     */
    private fun invalidateChanged(vararg strokes: FinishedStrokeGeometry) {
        if (strokes.isEmpty()) return
        invalidateStrokeBounds(strokes.toList()) { left, top, right, bottom ->
            canvas.invalidate(left, top, right, bottom)
        }
    }

    /** Loads the saved page into the renderer without adding history entries. */
    fun loadPage() {
        val start = SystemClock.uptimeMillis()
        val loaded = PageStorage.load(context)
        val fileBytes = loaded?.size?.toLong() ?: -1L
        loaded?.let { bytes ->
            PageFile.decode(bytes)?.let { renderer.loadPage(it) }
                ?: run {
                    // The saved page is invalid: quarantine it so it can't be
                    // overwritten on next save, and start with an empty page.
                    PageStorage.quarantineInvalid(context)
                }
        }
        val loadMs = SystemClock.uptimeMillis() - start
        results.onLoad(loadMs, fileBytes)
    }

    /** Saves the page only when something changed since the last save. */
    fun savePageIfDirty() {
        if (!renderer.isDirty) return
        // Snapshot on the main thread where the stroke list is not concurrently
        // modified (all mutations happen on the UI thread), capturing the
        // revision at snapshot time, then do the blocking encode + fsync +
        // rename on a background thread so autosave (and onStop) never jank
        // the UI or risk an ANR.
        val strokes = renderer.snapshotPage()
        val capturedRevision = renderer.revision
        saveExecutor.execute {
            val start = SystemClock.uptimeMillis()
            val encodeStart = SystemClock.uptimeMillis()
            val bytes = PageFile.encode(strokes)
            val encodeMs = SystemClock.uptimeMillis() - encodeStart
            val writeStart = SystemClock.uptimeMillis()
            val saved = PageStorage.save(context, bytes)
            val writeMs = SystemClock.uptimeMillis() - writeStart
            val saveMs = SystemClock.uptimeMillis() - start
            mainHandler.post {
                if (saved) {
                    // Only mark clean for the revision this snapshot captured;
                    // a late completion of an older save never moves savedRevision
                    // backwards, so an edit made while a save was in flight
                    // leaves the page dirty.
                    renderer.markSavedIfRevision(capturedRevision)
                    results.onSave(saveMs, encodeMs, writeMs, bytes.size.toLong())
                } else {
                    // A failed write never marks the page clean.
                    results.onSave(saveMs, encodeMs, writeMs, -1)
                }
            }
        }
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

/**
 * How long after the last change the debounced autosave fires (3 s). It
 * bounds how much work can be lost if the process is killed right after
 * backgrounding: at most the edits made in the last AUTOSAVE_DELAY_MS,
 * because onStop saves immediately anyway.
 */
const val AUTOSAVE_DELAY_MS: Long = 3000
