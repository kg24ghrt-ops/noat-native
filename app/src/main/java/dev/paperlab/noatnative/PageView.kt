package dev.paperlab.noatnative
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import com.google.android.material.snackbar.Snackbar
import dev.paperlab.noatnative.math.MathEngine
import dev.paperlab.noatnative.math.MathPaletteController
import dev.paperlab.noatnative.math.MathStepsDialog
import dev.paperlab.noatnative.ItemKind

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
    internal val canvas = InkCanvasView(context)
    internal val liveView = LiveStrokeView(context)
    private lateinit var chrome: AppChrome
    private lateinit var editActionRow: TextEditActionRow
    internal lateinit var touchController: PageTouchController
    private var toolbarGesture = false

    private val primaryClipListener = ClipboardManager.OnPrimaryClipChangedListener { updateActionRowState() }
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
        editController.onSelectionChanged = { updateActionRowState() }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.addPrimaryClipChangedListener(primaryClipListener)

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
        // Selection action row (copy & paste support): shown below the chrome
        // exactly while a TEXT/MATH edit session is open; owns its touches.
        editActionRow = TextEditActionRow(context) { action -> onEditAction(action) }
        addView(editActionRow, FrameLayout.LayoutParams(MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP
            topMargin = toolbarBottom
        })
        editActionRow.visibility = View.GONE
        refreshChrome()

        // Math palette and TEXT Unicode row at the bottom content edge;
        // palette- and row-started gestures stay on those children
        // (see onInterceptTouchEvent).
        mathPaletteController = MathPaletteController(
            context,
            mathEngine,
            { entry -> editController.insertSnippet(entry.insertText, entry.cursorBack) },
            { char -> editController.insertSnippet(char, 0) },
            {
                val draftLatex = editController.draftItem?.takeIf { it.kind == ItemKind.MATH }?.text
                if (draftLatex != null) {
                    MathStepsDialog.show(context, mathEngine, draftLatex) { answerLatex ->
                        editController.insertSnippet(answerLatex, 0)
                    }
                }
            }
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
            toolbarGesture = chrome.hits(x, y) || mathPaletteController.hits(x, y) || editActionRow.hits(x, y)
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
        editActionRow.visibility = if (editController.isEditing) View.VISIBLE else View.GONE
        updateActionRowState()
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
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
            ?.removePrimaryClipChangedListener(primaryClipListener)
        liveController.release()
    }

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

    // --- selection action row ---

    /** Height occupied by the selection action row while it is shown (0 otherwise); used by the inset math. */
    internal val actionRowHeightPx: Int
        get() = if (::editActionRow.isInitialized && editActionRow.visibility == View.VISIBLE && editActionRow.height > 0) {
            editActionRow.height
        } else {
            0
        }

    private fun updateActionRowState() {
        if (!::editActionRow.isInitialized) return
        editActionRow.refreshState(
            hasSelection = editController.hasSelection,
            hasDraftText = editController.hasDraftText,
            canPaste = TextClipboard.canPaste(context)
        )
    }

    private fun onEditAction(action: TextEditActionRow.EditAction) {
        when (action) {
            TextEditActionRow.EditAction.SELECT_ALL -> editController.selectAllDraft()
            TextEditActionRow.EditAction.CUT -> editController.cutSelection(context)
            TextEditActionRow.EditAction.COPY -> editController.copySelection(context)
            TextEditActionRow.EditAction.PASTE -> editController.pasteSelection(context)
        }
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
