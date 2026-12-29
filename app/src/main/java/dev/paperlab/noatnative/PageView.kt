package dev.paperlab.noatnative

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.Window.OnFrameMetricsAvailableListener
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import dev.paperlab.noatnative.R
import dev.paperlab.noatnative.invalidateStrokeBounds
import java.util.concurrent.Executors

/**
 * The page view: fills the screen in edge-to-edge mode, handling window
 * insets ([WindowInsetsCompat]) deliberately so the page content rect is
 * inset-free. Touch uses [InkCanvasView]'s local coordinates, never rawX/rawY;
 * [LiveStrokeView] renders the live stroke, finished strokes are drawn by the
 * [StrokeRenderer]. Frame metrics are drawn at most once per second, below the
 * toolbar so the buttons do not hide them.
 *
 * Clear, Copy-results and Save-to-gallery buttons live in the slim toolbar
 * strip below the status bar/display cutout; buttons size to their content
 * and the row scrolls when they do not fit. Gallery saves run off the UI
 * thread via [GallerySaver] and report with a toast.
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

    /** Measurement overlay visibility, kept in memory only. */
    private var showMetrics = false

    /** Exports the page as a PNG into Pictures/noat in the gallery. */
    private val gallerySaver = GallerySaver.create(context)

    private val liveView = LiveStrokeView(context)

    companion object {
        /** Request code for the legacy WRITE_EXTERNAL_STORAGE permission (API < 29). */
        const val GALLERY_SAVE_REQUEST_CODE: Int = 1001
    }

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
    private lateinit var undoButton: Button
    private lateinit var redoButton: Button

    /** Pen / Eraser mode button: label shows the current tool. */
    private lateinit var modeButton: Button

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
        canvas.showMetrics = showMetrics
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

    /**
     * Builds the toolbar: one slim opaque strip pinned below the status bar
     * and display cutout (window insets). Buttons size to their content and
     * the row scrolls when they do not fit (large font scale, landscape).
     */
    private fun buildToolbar(): HorizontalScrollView {
        val height = resources.getDimension(R.dimen.toolbar_height).toInt()

        val row = LinearLayout(context).apply {
            layoutParams = LayoutParams(
                LayoutParams.WRAP_CONTENT,
                height
            ).apply { gravity = Gravity.TOP }
            orientation = LinearLayout.HORIZONTAL
        }

        val textColor = ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_enabled)),
            intArrayOf(
                ContextCompat.getColor(context, R.color.button_text_disabled),
                ContextCompat.getColor(context, R.color.ink_dark)
            )
        )

        /** One toolbar button: sizes to its text, minimum 48 dp touch target; the row scrolls when buttons do not fit. */
        fun button(text: String, onClick: (Button) -> Unit): Button {
            val hPad = resources.getDimension(R.dimen.toolbar_button_padding_horizontal).toInt()
            val minWidth = resources.getDimension(R.dimen.toolbar_button_min_width).toInt()
            return Button(context).apply {
                this.text = text
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT
                )
                minHeight = height
                this.minWidth = minWidth
                setSingleLine(true)
                setEllipsize(android.text.TextUtils.TruncateAt.END)
                setAllCaps(false)
                setPadding(hPad, 0, hPad, 0)
                // Quiet style: ripple over a transparent fill. The active tool
                // button gets a tonal ripple background in refreshToolbar().
                setBackgroundResource(R.drawable.button_ripple)
                setTextColor(textColor)
                setOnClickListener { onClick(this) }
            }
        }

        undoButton = button(context.getString(R.string.toolbar_undo)) { _ ->
            val changed = renderer.undo()
            if (changed.isNotEmpty()) {
                invalidateChanged(*changed.toTypedArray())
                refreshToolbar()
                scheduleAutosave()
            }
        }
        redoButton = button(context.getString(R.string.toolbar_redo)) { _ ->
            val restored = renderer.redo()
            if (restored.isNotEmpty()) {
                invalidateChanged(*restored.toTypedArray())
                refreshToolbar()
                scheduleAutosave()
            }
        }
        modeButton = button(context.getString(R.string.toolbar_pen)) { b ->
            eraserMode = !eraserMode
            b.text = if (eraserMode) context.getString(R.string.toolbar_eraser) else context.getString(R.string.toolbar_pen)
            canvas.eraserMode = eraserMode
            refreshToolbar()
        }
        val clear = button(context.getString(R.string.toolbar_clear)) { _ ->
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
        val copy = button(context.getString(R.string.toolbar_copy)) { _ ->
            // A normal tap copies the results JSON. Long-press toggles the
            // measurement overlay (registered below).
            results.copy()
        }

        // Long-press on Copy toggles the measurement overlay (in-memory only).
        copy.setOnLongClickListener {
            showMetrics = !showMetrics
            canvas.showMetrics = showMetrics
            canvas.invalidate()
            true
        }

        val saveGallery = button(context.getString(R.string.toolbar_save_gallery)) { _ ->
            // Snapshot the live path so the background export thread never
            // touches a path a touch event may be mutating.
            val bitmap = canvas.renderPageBitmap(canvas.width, canvas.height, Path(renderer.inProgressPath)) ?: run {
                toastGallery(false)
                return@button
            }
            if (!gallerySaver.save(bitmap) { toastGallery(it) }) {
                // API < 29: request the legacy storage permission; the result continues the save.
                (context as Activity).requestPermissions(
                    arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    GALLERY_SAVE_REQUEST_CODE
                )
            }
        }

        row.addView(undoButton)
        row.addView(redoButton)
        row.addView(modeButton)
        row.addView(clear)
        row.addView(copy)
        row.addView(saveGallery)

        val scroll = HorizontalScrollView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, height)
            setBackgroundResource(R.drawable.toolbar_background)
            addView(row)
            // Row is at least as wide as the screen; it scrolls when the
            // buttons cannot fit at their minimum width.
            isFillViewport = true
        }
        return scroll
    }

    /** Re-evaluates the enabled state and active-tool styling of the toolbar buttons. */
    private fun refreshToolbar() {
        undoButton.isEnabled = renderer.canUndo
        redoButton.isEnabled = renderer.canRedo
        // The Pen/Eraser button shows the current tool. While the eraser is on
        // it gets a tonal background; otherwise it is a plain quiet button.
        val active = eraserMode
        // The active-tool tonal background keeps the button ripple.
        modeButton.setBackgroundResource(
            if (active) R.drawable.button_ripple_active else R.drawable.button_ripple
        )
    }

    private fun invalidateChanged(vararg strokes: FinishedStrokeGeometry) {
        if (strokes.isEmpty()) return
        invalidateStrokeBounds(strokes.toList()) { left, top, right, bottom ->
            canvas.invalidate(left, top, right, bottom)
        }
    }

    private fun toastGallery(success: Boolean) {
        Toast.makeText(context, context.getString(if (success) R.string.gallery_saved else R.string.gallery_save_failed), Toast.LENGTH_SHORT).show()
    }

    fun onGallerySavePermissionResult(granted: Boolean) {
        gallerySaver.onStoragePermissionResult(granted)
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
