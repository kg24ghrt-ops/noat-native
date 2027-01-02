package dev.paperlab.noatnative
import android.app.Activity
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import com.google.android.material.snackbar.Snackbar

/**
 * Page view: fill-the-screen drawing surface with edge-to-edge window insets,
 * live + finished ink, pinch zoom/pan, and Material 3 chrome. Coordinate space
 * is page space (B5 sheet points); screen px only inside [ViewTransform].
 */
class PageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val mathEngine = MathEngine()
    private val renderer: CanvasStrokeRenderer = CanvasStrokeRenderer(mathEngine)
    private val tracker = FrameStatsTracker()
    private val results = ResultsCopier(context, tracker, renderer)
    private val saver = PageSaver(context, renderer, results)
    internal val transform = ViewTransform()
    private val gallerySaver = GallerySaver.create(context)
    private var tool = Tool.PEN

    private val frontBufferHolder = FrontBufferSurfaceHolder(context, transform)

    var frontBufferSurfaceFactory: ((Context) -> LiveStrokeSurface)? = frontBufferHolder.factory
        set(value) {
            field = value
            frontBufferHolder.currentFactory = value
            if (::liveController.isInitialized) {
                liveController.updateFrontBufferSurfaceFactory(value)
            }
        }

    private lateinit var editController: TextEditController
    private lateinit var mathPaletteController: MathPaletteController
    private lateinit var pageInsets: PageInsets
    internal var toolbarBottom = 0
    private lateinit var frameMetricsWatcher: FrameMetricsWatcher
    private val canvas = InkCanvasView(context)
    private val liveView = LiveStrokeView(context)
    private lateinit var chrome: AppChrome
    private lateinit var touchController: PageTouchController
    private var toolbarGesture = false

    /** Gallery save request code forwarded to [MainActivity]. */
    companion object {
        const val GALLERY_SAVE_REQUEST_CODE: Int = 1001
    }

    /** Owns the live-stroke surface and prediction controller. Initialized in [init] after [frontBufferSurfaceFactory] can be set. */
    private lateinit var liveController: LiveStrokeController

    init {
        setBackgroundColor(ContextCompat.getColor(context, R.color.paper_color))

        val match = android.view.ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        canvas.layoutParams = match
        liveView.layoutParams = match
        canvas.bind(renderer)
        addView(canvas)
        addView(liveView)

        // Attach the front-buffered surface's view to the hierarchy.
        frontBufferHolder.attachTo(this)

        // Owns the live-stroke surface and prediction controller. Created here
        // (not as a property initializer) so frontBufferSurfaceFactory can be set
        // before the first surface is created (Issue #9).
        liveController = LiveStrokeController(
            context, renderer, liveView, transform, frontBufferHolder.currentFactory
        )

        // Hidden text input for edit sessions, under the chrome so its
        // 1x1 px can never steal a touch from a button.
        editController = TextEditController(
            context,
            TextLayoutEngine(),
            mathEngine,
            renderer,
            canvas,
            ensureLineVisible = { lineIndex, extraTopPt ->
                pageInsets.ensureLineVisible(lineIndex, extraTopPt)
            },
            onPageChanged = {
                canvas.invalidate()
                canvas.onHistoryChanged()
            },
            onEditingChanged = { refreshPalette() }
        )
        addView(editController.inputView)

        chrome = AppChrome(
            context,
            onUndo = {
                commitTextEdit()
                val change = renderer.undoPage()
                if (!change.isEmpty) {
                    canvas.invalidateStrokes(change.strokes)
                    canvas.invalidateTexts(change.texts)
                    refreshChrome()
                    scheduleAutosave()
                }
            },
            onRedo = {
                commitTextEdit()
                val change = renderer.redoPage()
                if (!change.isEmpty) {
                    canvas.invalidateStrokes(change.strokes)
                    canvas.invalidateTexts(change.texts)
                    refreshChrome()
                    scheduleAutosave()
                }
            },
            onToolSelected = { selectedTool ->
                // Changing tool commits any open edit first.
                commitTextEdit()
                tool = selectedTool
                touchController.tool = tool
                chrome.setTool(tool)
                refreshChrome()
                refreshPalette()
            },
            onSaveGallery = {
                commitTextEdit()
                val bm = canvas.renderPageBitmap(EXPORT_DPI)
                if (bm == null) {
                    showGallerySnackbar(false, chrome)
                } else if (!gallerySaver.save(bm) { showGallerySnackbar(it, chrome) }) {
                    (context as Activity).requestPermissions(
                        arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
                        GALLERY_SAVE_REQUEST_CODE
                    )
                }
            },
            onCopyResults = {
                commitTextEdit()
                results.copy()
            },
            onClear = {
                commitTextEdit()
                renderer.clear()
                liveView.clearLiveStroke()
                tracker.reset()
                if (::frameMetricsWatcher.isInitialized) frameMetricsWatcher.resetUiThrottle()
                canvas.setMetrics(FrameStats.EMPTY, 0L, 0)
                refreshChrome()
                scheduleAutosave()
            }
        )
        addView(chrome)
        toolbarBottom = chrome.toolbarBottom
        canvas.toolbarBottom = toolbarBottom
        refreshChrome()

        // Math palette and TEXT Unicode row at the bottom content edge;
        // palette- and row-started gestures stay on those children
        // (see onInterceptTouchEvent).
        mathPaletteController = MathPaletteController(
            context,
            mathEngine,
            { entry -> editController.insertSnippet(entry.insertText, entry.cursorBack) },
            { char -> editController.insertSnippet(char, 0) }
        )
        addView(mathPaletteController.palette)
        addView(mathPaletteController.unicodeRow)
        touchController = PageTouchController(transform, canvas, renderer, liveView, liveController, this, editController)
        pageInsets = PageInsets(this, touchController, editController, mathPaletteController)
        // Re-pan the edited line whenever the palette's height changes
        // (category switch, grid toggle) or when it first appears.
        mathPaletteController.palette.onHeightChanged = { pageInsets.setPaletteBottomAndReposition() }
        refreshPalette()
        // The live stroke is drawn either by liveView (legacy lane) or by the
        // front-buffered surface (API 29+). The front buffer draws the ink itself;
        // liveView must not redraw a second copy on top of it. When the front
        // buffer is the live renderer it hides liveView (see LiveStrokeController);
        // we then skip liveView work but still drain the dirty-bounds bookkeeping.
        canvas.onLivePathChanged = {
            if (liveView.visibility == View.VISIBLE) {
                liveView.setLivePath(renderer.inProgressPath)
                val dirty = renderer.takeDirtyBounds()
                if (dirty.isEmpty) {
                    liveView.invalidate()
                } else {
                    liveView.invalidatePageRect(dirty.left, dirty.top, dirty.right, dirty.bottom)
                }
            } else {
                renderer.takeDirtyBounds() // keep dirty-bounds bookkeeping consistent
            }
        }

        // History changes (undo/redo/stroke commit/erase complete) refresh the
        // chrome and schedule autosave. This is the single autosave trigger.
        canvas.onHistoryChanged = {
            refreshChrome()
            scheduleAutosave()
        }

        // Warm up the math engine (library init + a trivial parse) on a background thread.
        mathEngine.warmUp(context) {
            renderer.layoutMathItems()
            canvas.invalidate()
            mathPaletteController.palette.retryAllLayouts()
        }

        // Load exactly once, before the first draw. fitWidth is intentionally
        // NOT applied here: the view has no size yet, so the sheet would be
        // fit to a zero viewport. fitWidth happens on the first onSizeChanged.
        loadPage()

        // Frame metrics: real TOTAL_DURATION frame times feed the tracker;
        // the overlay samples at most about once per second on the main thread.
        frameMetricsWatcher = FrameMetricsWatcher((context as Activity).window, tracker) { snapshot ->
            canvas.setMetrics(snapshot, renderer.lastInputDelayMs, renderer.finishedStrokes.size)
        }
        frameMetricsWatcher.start()

        WindowCompat.setDecorFitsSystemWindows((context as Activity).window, false)
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            pageInsets.apply(insets)
            insets
        }
    }

    /** True when (x, y) falls inside [view]'s bounds. */
    private fun View.hits(x: Float, y: Float): Boolean =
        x >= left && x <= right && y >= top && y <= bottom

    /**
     * A gesture starting inside the toolbar's or the math helper row's bounds
     * belongs to that child for its whole duration; every other gesture is
     * intercepted for [onTouchEvent]. Decided once on ACTION_DOWN.
     */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            val x = event.x
            val y = event.y
            toolbarGesture = chrome.hits(x, y) || mathPaletteController.hits(x, y)
        }
        val intercept = !toolbarGesture
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            toolbarGesture = false
        }
        return intercept
    }

    /** Shows the palette for MATH sessions, the Unicode row for TEXT sessions. */
    private fun refreshPalette() {
        mathPaletteController.refresh(editController.editingKind)
        // The palette/row just appeared or changed height: re-pan the edited
        // line so it stays fully above it.
        pageInsets.setPaletteBottomAndReposition()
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

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        liveController.release()
    }

    /**
     * Re-fits or clamps the sheet to the current viewport: fitWidth on the first
     * non-empty viewport, then re-fit if the user has not transformed (adapts to
     * insets/rotation) or clamp to preserve the user's zoom/pan.
     */
    internal fun refitOrClamp() {
        transform.refitOrClamp(
            viewportWidth.toFloat(),
            viewportHeight.toFloat(),
            toolbarBottom.toFloat()
        )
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
        transform.userTransformed = true
    }

    /** The canvas's real viewport width (view size minus horizontal padding). */
    internal val viewportWidth: Int
        get() = (width - paddingLeft - paddingRight).coerceAtLeast(0)

    /** The canvas's real viewport height (view size minus vertical padding). */
    internal val viewportHeight: Int
        get() = (height - paddingTop - paddingBottom).coerceAtLeast(0)

    private fun refreshChrome() {
        chrome.setCanUndo(renderer.canUndo)
        chrome.setCanRedo(renderer.canRedo)
        chrome.setTool(tool)
    }

    /** Gallery result as a Snackbar (main thread only). */
    fun showGallerySnackbar(success: Boolean, chrome: View) =
        dev.paperlab.noatnative.showGallerySnackbar(context, chrome, success)

    fun onGallerySavePermissionResult(granted: Boolean) =
        dev.paperlab.noatnative.onGallerySavePermissionResult(gallerySaver, granted)

    /**
     * Loads the saved page exactly once (before the first draw). Does not apply
     * fitWidth: that happens on the first [onSizeChanged] when the viewport is
     * non-empty. An invalid or v1 page is renamed to page.noat.bad via quarantine.
     */
    fun loadPage() {
        PageLoader.load(context, renderer, results) { applyTransform() }
    }

    /** Saves the page if dirty, off the UI thread. */
    fun savePageIfDirty() {
        saver.saveIfDirty()
    }

    fun cancelAutosave() {
        saver.cancelPending()
    }

    internal fun scheduleAutosave() {
        saver.schedule()
    }

    // --- text tool ---

    /** Commits any open text edit (idempotent); called before every page action. */
    private fun commitTextEdit() {
        if (::editController.isInitialized) editController.commitIfOpen()
    }

    /** Commits any open text edit; call before any snapshot/save (onStop/onPause). */
    fun commitPendingTextEdit() {
        commitTextEdit()
    }
}
