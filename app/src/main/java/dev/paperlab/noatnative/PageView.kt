package dev.paperlab.noatnative

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.Window
import android.view.Window.OnFrameMetricsAvailableListener
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import java.util.concurrent.Executors

/**
 * The page view: a fill-the-screen drawing surface with edge-to-edge window-inset
 * handling, live + finished ink, pinch zoom / pan, and the toolbar.
 *
 * Coordinate space: page space (B5 sheet points); screen pixels only exist inside
 * [ViewTransform]. Touch is converted from view space to page space after
 * subtracting the page padding so ink lands under the finger.
 *
 * Children: [canvas] (finished strokes), [liveView] (live stroke) and a
 * [PageToolbar] on top. [onInterceptTouchEvent] routes touch: a gesture starting
 * on the toolbar belongs to the toolbar; every other gesture goes to
 * [PageTouchController] (IDLE / SINGLE / MULTI state machine).
 */
class PageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    /** The stroke renderer (canvas-backed, retained geometry, no bitmap baking). */
    private val renderer: StrokeRenderer = CanvasStrokeRenderer()

    /** Frame-time measurement tracker. */
    private val tracker = FrameStatsTracker()

    /** "Copy results" clipboard builder. */
    private val results = ResultsCopier(context, tracker, renderer)

    /** Pure page <-> screen transform. Owned here, applied to both child views. */
    private val transform = ViewTransform()

    /** Gallery save helper (off-thread PNG encode + MediaStore write). */
    private val gallerySaver = GallerySaver.create(context)

    /** Whether the eraser tool is currently active. */
    private var eraserMode = false

    /** Bottom edge of the toolbar overlay, in view pixels (contentTop for the sheet). */
    private var toolbarBottom = 0

    /** Last time the metrics UI was refreshed (ms). */
    private var lastMetricsUiMs = 0L

    /** Whether frame metrics have been started. */
    private var frameMetricsStarted = false

    /** True once the first fit-width transform has been applied. */
    private var fitted = false

    /** True once the user has zoomed or panned (preserves their transform on later viewport changes). */
    private var userTransformed = false

    /** Finished-stroke drawing surface. */
    private val canvas = InkCanvasView(context)

    /** Live (in-progress) stroke drawing surface. */
    private val liveView = LiveStrokeView(context)

    /** Top toolbar (Undo, Redo, Pen/Eraser, Clear, Copy, Save to gallery). */
    private lateinit var toolbar: PageToolbar

    /** Touch / gesture state machine. */
    private lateinit var touchController: PageTouchController

    /** True while a gesture started on the toolbar; the toolbar gets every event until UP/CANCEL. */
    private var toolbarGesture = false

    /** Gallery save request code forwarded to [MainActivity]. */
    companion object {
        const val GALLERY_SAVE_REQUEST_CODE: Int = 1001
    }

    init {
        setBackgroundColor(ContextCompat.getColor(context, R.color.paper_color))

        val match = android.view.ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        canvas.layoutParams = match
        liveView.layoutParams = match
        canvas.bind(renderer)
        addView(canvas)
        addView(liveView)

        toolbarBottom = resources.getDimension(R.dimen.toolbar_height).toInt()
        canvas.toolbarBottom = toolbarBottom

        toolbar = PageToolbar(
            context,
            onUndo = {
                val change = renderer.undoPage()
                if (!change.isEmpty) {
                    invalidateChanged(change.strokes.toTypedArray())
                    invalidateTextBounds(change.texts)
                    refreshToolbar()
                    scheduleAutosave()
                }
            },
            onRedo = {
                val change = renderer.redoPage()
                if (!change.isEmpty) {
                    invalidateChanged(change.strokes.toTypedArray())
                    invalidateTextBounds(change.texts)
                    refreshToolbar()
                    scheduleAutosave()
                }
            },
            onModeToggle = {
                eraserMode = !eraserMode
                touchController.eraserMode = eraserMode
                toolbar.setEraserMode(eraserMode)
                refreshToolbar()
            },
            onClear = {
                renderer.clear()
                liveView.clearLiveStroke()
                tracker.reset()
                lastMetricsUiMs = 0L
                canvas.setMetrics(FrameStats.EMPTY, 0L, 0)
                refreshToolbar()
                scheduleAutosave()
            },
            onCopy = {
                results.copy()
            },
            onCopyLongPress = {
                canvas.showMetrics = !canvas.showMetrics
                canvas.invalidate()
            },
            onSaveGallery = {
                val bm = canvas.renderPageBitmap(EXPORT_DPI)
                if (bm == null) {
                    toastGallery(false)
                } else if (!gallerySaver.save(bm) { toastGallery(it) }) {
                    (context as Activity).requestPermissions(
                        arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
                        GALLERY_SAVE_REQUEST_CODE
                    )
                }
            }
        )
        addView(toolbar)
        refreshToolbar()

        // The live stroke is drawn by liveView, so the live-stroke dirty rect
        // invalidates liveView (not canvas). Canvas draws finished strokes only.
        canvas.onLivePathChanged = {
            liveView.setLivePath(renderer.inProgressPath)
            val dirty = renderer.takeDirtyBounds()
            if (dirty.isEmpty) {
                liveView.invalidate()
            } else {
                liveView.invalidatePageRect(dirty.left, dirty.top, dirty.right, dirty.bottom)
            }
        }

        // History changes (undo/redo/stroke commit/erase complete) refresh the
        // toolbar and schedule autosave. This is the single autosave trigger.
        canvas.onHistoryChanged = {
            refreshToolbar()
            scheduleAutosave()
        }

        touchController = PageTouchController(transform, canvas, renderer, liveView, this)

        // Load exactly once, before the first draw. fitWidth is intentionally
        // NOT applied here: the view has no size yet, so the sheet would be
        // fit to a zero viewport. fitWidth happens on the first onSizeChanged.
        loadPage()

        WindowCompat.setDecorFitsSystemWindows((context as Activity).window, false)
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            setPadding(bars.left, bars.top, bars.right, bars.bottom)
            touchController.paddingLeft = bars.left
            touchController.paddingTop = bars.top
            // The first onSizeChanged can run before insets set the padding, so
            // fitWidth may have used the wrong viewport. Re-fit or clamp now.
            refitOrClamp()
            if (!frameMetricsStarted) {
                frameMetricsStarted = true
                startFrameMetrics()
            }
            insets
        }
    }

    /**
     * A gesture starting inside the toolbar's bounds belongs to the toolbar for
     * its whole duration (including UP/CANCEL, so a click completes); every other
     * gesture is intercepted for [onTouchEvent]. Decided once on ACTION_DOWN.
     */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            toolbarGesture = event.x >= toolbar.left && event.x <= toolbar.right &&
                event.y >= toolbar.top && event.y <= toolbar.bottom
        }
        val intercept = !toolbarGesture
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            toolbarGesture = false
        }
        return intercept
    }

    /** Delegates touch to the gesture state machine. */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        return touchController.onTouchEvent(event)
    }

    /**
     * Called after the view is measured. On the first size with a non-empty
     * viewport, fit the sheet to the viewport width; on later sizes, only
     * re-clamp so the user's zoom/pan is not reset (see [refitOrClamp]).
     */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        refitOrClamp()
    }

    /**
     * Re-fits or clamps the sheet to the current viewport: fitWidth on the first
     * non-empty viewport, then re-fit if the user has not transformed (adapts to
     * insets/rotation) or clamp to preserve the user's zoom/pan.
     */
    private fun refitOrClamp() {
        val vpW = viewportWidth.toFloat()
        val vpH = viewportHeight.toFloat()
        if (vpW <= 0f || vpH <= 0f) return
        if (!fitted) {
            transform.fitWidth(vpW, vpH, toolbarBottom.toFloat())
            fitted = true
        } else if (userTransformed) {
            transform.clamp(vpW, vpH, toolbarBottom.toFloat())
        } else {
            transform.fitWidth(vpW, vpH, toolbarBottom.toFloat())
        }
        applyTransform()
    }

    /**
     * Applies [transform] to both child views and refreshes the eraser radius
     * (10 dp on screen at the current scale). Fully invalidates both views.
     */
    fun applyTransform() {
        canvas.viewTransform = transform
        liveView.viewTransform = transform
        val radius = dpToPageUnits(10f, context.resources.displayMetrics.density, transform.scale)
        touchController.eraserRadiusPageUnits = radius
        canvas.eraserRadiusPageUnits = radius
        canvas.invalidate()
        liveView.invalidate()
    }

    /**
     * Zooms around [zoomX]/[zoomY] (the PREVIOUS focal point) by [factor], pans by
     * [panX]/[panY] (current minus previous focal), clamps, and applies. Two fingers.
     */
    internal fun zoomAndPan(zoomX: Float, zoomY: Float, panX: Float, panY: Float, factor: Float) {
        transform.zoomAround(zoomX, zoomY, factor)
        transform.panBy(panX, panY)
        transform.clamp(viewportWidth.toFloat(), viewportHeight.toFloat(), toolbarBottom.toFloat())
        applyTransform()
        userTransformed = true
    }

    /** The canvas's real viewport width (view size minus horizontal padding). */
    internal val viewportWidth: Int
        get() = (width - paddingLeft - paddingRight).coerceAtLeast(0)

    /** The canvas's real viewport height (view size minus vertical padding). */
    internal val viewportHeight: Int
        get() = (height - paddingTop - paddingBottom).coerceAtLeast(0)

    /**
     * Invalidates the union of [strokes]' bounds on the canvas (finished
     * strokes), expanded by each stroke's width and mapped through the
     * transform. Used by Undo / Redo and by restoring an erased drag.
     */
    internal fun invalidateChanged(strokes: Array<FinishedStrokeGeometry>) {
        if (strokes.isEmpty()) return
        invalidateStrokeBounds(strokes.toList()) { left, top, right, bottom ->
            canvas.invalidatePageRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        }
    }

    /**
     * Invalidates the retained bounds of changed or erased text items on the
     * canvas. Used by Undo / Redo and by text erase/commit.
     */
    internal fun invalidateTextBounds(items: List<TextItem>) {
        invalidateTextItemBounds(items) { left, top, right, bottom ->
            canvas.invalidatePageRect(left, top, right, bottom)
        }
    }

    private fun refreshToolbar() {
        toolbar.setCanUndo(renderer.canUndo)
        toolbar.setCanRedo(renderer.canRedo)
        toolbar.setEraserMode(eraserMode)
    }

    private fun toastGallery(success: Boolean) {
        val msg = context.getString(if (success) R.string.gallery_saved else R.string.gallery_save_failed)
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    fun onGallerySavePermissionResult(granted: Boolean) {
        gallerySaver.onStoragePermissionResult(granted)
    }

    /**
     * Loads the saved page exactly once (before the first draw). Does not apply
     * fitWidth: that happens on the first [onSizeChanged] when the viewport is
     * non-empty. An invalid or v1 page is renamed to page.noat.bad via quarantine.
     */
    fun loadPage() {
        val start = SystemClock.uptimeMillis()
        val loaded = PageStorage.load(context)
        val fileBytes = loaded?.size?.toLong() ?: -1L
        loaded?.let { bytes ->
            PageFile.decode(bytes)?.let { pageData ->
                renderer.loadPage(pageData.strokes, pageData.texts)
                applyTransform()
            } ?: run {
                PageStorage.quarantineInvalid(context)
            }
        }
        results.onLoad(SystemClock.uptimeMillis() - start, fileBytes)
    }

    /** Saves the page if dirty, off the UI thread. */
    fun savePageIfDirty() {
        if (!renderer.isDirty) return
        val snapshot = renderer.snapshotPage()
        val rev = renderer.revision
        saveExecutor.execute {
            val encodeStart = SystemClock.uptimeMillis()
            val bytes = PageFile.encode(snapshot.strokes, snapshot.texts)
            val encodeMs = SystemClock.uptimeMillis() - encodeStart
            val writeStart = SystemClock.uptimeMillis()
            val saved = PageStorage.save(context, bytes)
            val writeMs = SystemClock.uptimeMillis() - writeStart
            val saveMs = SystemClock.uptimeMillis() - encodeStart
            mainHandler.post {
                if (saved) {
                    renderer.markSavedIfRevision(rev)
                    results.onSave(saveMs, encodeMs, writeMs, bytes.size.toLong())
                } else {
                    results.onSave(saveMs, encodeMs, writeMs, -1)
                }
            }
        }
    }

    fun cancelAutosave() {
        mainHandler.removeCallbacks(autosaveRunnable)
    }

    internal fun scheduleAutosave() {
        mainHandler.removeCallbacks(autosaveRunnable)
        mainHandler.postDelayed(autosaveRunnable, AUTOSAVE_DELAY_MS)
    }

    private val autosaveRunnable = Runnable { savePageIfDirty() }
    private val saveExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "page-save").apply { isDaemon = true } }
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun startFrameMetrics() {
        val window = (context as Activity).window
        window.addOnFrameMetricsAvailableListener(object : OnFrameMetricsAvailableListener {
            override fun onFrameMetricsAvailable(
                window: Window,
                frameMetrics: android.view.FrameMetrics,
                dropCount: Int
            ) {
                val durationMs = frameMetrics.getMetric(android.view.FrameMetrics.TOTAL_DURATION).toDouble() / 1_000_000.0
                val isFirstDraw = frameMetrics.getMetric(android.view.FrameMetrics.FIRST_DRAW_FRAME) == 1L
                tracker.onFrame(durationMs, isFirstDraw)
                if (SystemClock.uptimeMillis() - lastMetricsUiMs > 1000) {
                    lastMetricsUiMs = SystemClock.uptimeMillis()
                    canvas.setMetrics(tracker.snapshot(), renderer.lastInputDelayMs, renderer.finishedStrokes.size)
                }
            }
        }, Handler(Looper.getMainLooper()))
    }
}

const val AUTOSAVE_DELAY_MS: Long = 3000
