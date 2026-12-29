package dev.paperlab.noatnative

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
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
import dev.paperlab.noatnative.ViewTransform
import dev.paperlab.noatnative.dpToPageUnits
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout.HORIZONTAL
import java.util.concurrent.Executors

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
    private var showMetrics = false
    private val gallerySaver = GallerySaver.create(context)
    private val transform = ViewTransform()
    private var eraserRadiusPageUnits: Float = 0f
    private var toolbarBottom = 0

    private val canvas = InkCanvasView(context)
    private val liveView = LiveStrokeView(context)
    private lateinit var undoButton: Button
    private lateinit var redoButton: Button
    private lateinit var modeButton: Button

    private val scaleListener = object : ScaleGestureDetector.OnScaleGestureListener {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            transform.zoomAround(detector.focusX, detector.focusY, detector.scaleFactor)
            transform.clamp(width.toFloat(), height.toFloat(), toolbarBottom.toFloat())
            applyTransform()
            return true
        }
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean = true
        override fun onScaleEnd(detector: ScaleGestureDetector) {}
    }
    private val scaleDetector = ScaleGestureDetector(context, scaleListener)

    companion object {
        const val GALLERY_SAVE_REQUEST_CODE: Int = 1001
    }

    init {
        setBackgroundColor(ContextCompat.getColor(context, R.color.paper_color))
        val match = LayoutParams(MATCH_PARENT, MATCH_PARENT)
        canvas.layoutParams = match
        liveView.layoutParams = match
        canvas.bind(renderer)
        addView(canvas)
        addView(liveView)
        canvas.onLivePathChanged = {
            liveView.setLivePath(renderer.inProgressPath)
            val dirty = renderer.takeDirtyBounds()
            if (dirty.isEmpty) liveView.invalidate() else canvas.invalidatePageRect(dirty.left, dirty.top, dirty.right, dirty.bottom)
        }
        val toolbar = buildToolbar()
        canvas.toolbarBottom = toolbar.layoutParams.height
        canvas.showMetrics = showMetrics
        addView(toolbar)
        refreshToolbar()
        loadPage()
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

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = true

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        val pc = event.pointerCount
        if (pc >= 2 && scaleDetector.isInProgress) return true
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            if (pc >= 2) { renderer.cancelStroke(); renderer.cancelErase() }
            else {
                val page = transform.screenToPage(event.x, event.y)
                if (canvas.onSheet(page.x, page.y)) {
                    if (eraserMode) { canvas.eraseUnder(page.x, page.y, eraserRadiusPageUnits); canvas.previousEraserPoint = PointF(page.x, page.y) }
                    else { renderer.beginStroke(PointF(page.x, page.y), event.eventTime); canvas.onLivePathChanged() }
                }
            }
            return true
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (pc < 2 && eraserMode) {
                val radius = eraserRadiusPageUnits
                var px = canvas.previousEraserPoint?.x; var py = canvas.previousEraserPoint?.y
                for (i in 0 until event.historySize) {
                    val hp = transform.screenToPage(event.getHistoricalX(i), event.getHistoricalY(i))
                    if (px != null) canvas.eraseAlongPath(px, py!!, hp.x, hp.y, radius)
                    canvas.eraseUnder(hp.x, hp.y, radius); px = hp.x; py = hp.y
                }
                val cp = transform.screenToPage(event.x, event.y)
                if (px != null) canvas.eraseAlongPath(px, py!!, cp.x, cp.y, radius)
                canvas.eraseUnder(cp.x, cp.y, radius); canvas.previousEraserPoint = PointF(cp.x, cp.y)
            } else if (pc < 2) {
                for (i in 0 until event.historySize) {
                    val hp = transform.screenToPage(event.getHistoricalX(i), event.getHistoricalY(i))
                    renderer.addPoint(PointF(hp.x, hp.y))
                }
                val cp = transform.screenToPage(event.x, event.y)
                renderer.addPoint(PointF(cp.x, cp.y)); canvas.onLivePathChanged()
            }
            return true
        }
        if (action == MotionEvent.ACTION_UP) {
            val page = transform.screenToPage(event.x, event.y)
            if (eraserMode) {
                canvas.eraseUnder(page.x, page.y, eraserRadiusPageUnits)
                renderer.completeErase(); canvas.onHistoryChanged(); canvas.previousEraserPoint = null; canvas.invalidate()
            } else {
                renderer.addPoint(PointF(page.x, page.y)); renderer.commitStroke(event.eventTime)
                canvas.onLivePathChanged(); canvas.onHistoryChanged(); canvas.invalidate()
            }
            return true
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            if (eraserMode) {
                val restored = renderer.cancelErase()
                if (restored.isNotEmpty()) invalidateChanged(restored.toTypedArray())
                canvas.previousEraserPoint = null; canvas.invalidate()
            } else { renderer.cancelStroke(); canvas.onLivePathChanged(); canvas.invalidate() }
            return true
        }
        return true
    }

    fun applyTransform() {
        canvas.viewTransform = transform
        liveView.viewTransform = transform
        eraserRadiusPageUnits = dpToPageUnits(10f, context.resources.displayMetrics.density, transform.scale)
        canvas.eraserRadiusPageUnits = eraserRadiusPageUnits
        canvas.invalidate(); liveView.invalidate()
    }

    private fun buildToolbar(): HorizontalScrollView {
        val h = resources.getDimension(R.dimen.toolbar_height).toInt()
        val row = LinearLayout(context).apply { layoutParams = LayoutParams(WRAP_CONTENT, h).apply { gravity = Gravity.TOP }; orientation = HORIZONTAL }
        val tc = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_enabled)),
            intArrayOf(ContextCompat.getColor(context, R.color.button_text_disabled), ContextCompat.getColor(context, R.color.ink_dark)))
        fun b(text: String, c: (Button) -> Unit): Button {
            val hp = resources.getDimension(R.dimen.toolbar_button_padding_horizontal).toInt()
            val mw = resources.getDimension(R.dimen.toolbar_button_min_width).toInt()
            return Button(context).apply { this.text = text; layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT); minHeight = h; this.minWidth = mw
                setSingleLine(true); setEllipsize(android.text.TextUtils.TruncateAt.END); setAllCaps(false); setPadding(hp, 0, hp, 0)
                setBackgroundResource(R.drawable.button_ripple); setTextColor(tc); setOnClickListener { c(this) } }
        }
        undoButton = b(context.getString(R.string.toolbar_undo)) { _ -> val ch = renderer.undo(); if (ch.isNotEmpty()) { invalidateChanged(ch.toTypedArray()); refreshToolbar(); scheduleAutosave() } }
        redoButton = b(context.getString(R.string.toolbar_redo)) { _ -> val rs = renderer.redo(); if (rs.isNotEmpty()) { invalidateChanged(rs.toTypedArray()); refreshToolbar(); scheduleAutosave() } }
        modeButton = b(context.getString(R.string.toolbar_pen)) { bt -> eraserMode = !eraserMode; bt.text = if (eraserMode) context.getString(R.string.toolbar_eraser) else context.getString(R.string.toolbar_pen); refreshToolbar() }
        val clr = b(context.getString(R.string.toolbar_clear)) { _ -> renderer.clear(); liveView.clearLiveStroke(); tracker.reset(); lastMetricsUiMs = 0L
            canvas.setMetrics(FrameStats.EMPTY, 0L, 0); refreshToolbar(); scheduleAutosave() }
        val cp = b(context.getString(R.string.toolbar_copy)) { _ -> results.copy() }
        cp.setOnLongClickListener { showMetrics = !showMetrics; canvas.showMetrics = showMetrics; canvas.invalidate(); true }
        val sg = b(context.getString(R.string.toolbar_save_gallery)) { _ ->
            val bm = canvas.renderPageBitmap(EXPORT_DPI)
            if (bm == null) { toastGallery(false) }
            else if (!gallerySaver.save(bm) { toastGallery(it) }) {
                (context as Activity).requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), GALLERY_SAVE_REQUEST_CODE)
            }
        }
        row.addView(undoButton); row.addView(redoButton); row.addView(modeButton); row.addView(clr); row.addView(cp); row.addView(sg)
        val sc = HorizontalScrollView(context).apply { layoutParams = LayoutParams(MATCH_PARENT, h); setBackgroundResource(R.drawable.toolbar_background); addView(row); isFillViewport = true }
        return sc
    }

    private fun refreshToolbar() {
        undoButton.isEnabled = renderer.canUndo
        redoButton.isEnabled = renderer.canRedo
        modeButton.setBackgroundResource(if (eraserMode) R.drawable.button_ripple_active else R.drawable.button_ripple)
    }

    internal fun invalidateChanged(strokes: Array<FinishedStrokeGeometry>) {
        if (strokes.isEmpty()) return
        invalidateStrokeBounds(strokes.toList()) { l, t, r, b -> canvas.invalidatePageRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat()) }
    }

    private fun toastGallery(s: Boolean) {
        Toast.makeText(context, context.getString(if (s) R.string.gallery_saved else R.string.gallery_save_failed), Toast.LENGTH_SHORT).show()
    }

    fun onGallerySavePermissionResult(g: Boolean) { gallerySaver.onStoragePermissionResult(g) }

    fun loadPage() {
        val start = SystemClock.uptimeMillis()
        val loaded = PageStorage.load(context)
        val fb = loaded?.size?.toLong() ?: -1L
        loaded?.let { bytes ->
            PageFile.decode(bytes)?.let { pd ->
                renderer.loadPage(pd.strokes)
                transform.fitWidth(width.toFloat(), height.toFloat(), canvas.toolbarBottom.toFloat())
                applyTransform()
            } ?: { PageStorage.quarantineInvalid(context) }
        }
        results.onLoad(SystemClock.uptimeMillis() - start, fb)
    }

    fun savePageIfDirty() {
        if (!renderer.isDirty) return
        val strokes = renderer.snapshotPage()
        val rev = renderer.revision
        saveExecutor.execute {
            val s = SystemClock.uptimeMillis()
            val bytes = PageFile.encode(strokes)
            val em = SystemClock.uptimeMillis() - s
            val ws = SystemClock.uptimeMillis()
            val saved = PageStorage.save(context, bytes)
            val wm = SystemClock.uptimeMillis() - ws
            val sm = SystemClock.uptimeMillis() - s
            mainHandler.post {
                if (saved) { renderer.markSavedIfRevision(rev); results.onSave(sm, em, wm, bytes.size.toLong()) }
                else { results.onSave(sm, em, wm, -1) }
            }
        }
    }

    fun cancelAutosave() { autosaveHandler.removeCallbacks(autosaveRunnable) }
    private fun scheduleAutosave() { autosaveHandler.removeCallbacks(autosaveRunnable); autosaveHandler.postDelayed(autosaveRunnable, AUTOSAVE_DELAY_MS) }
    private val autosaveHandler = Handler(Looper.getMainLooper())
    private val autosaveRunnable = Runnable { savePageIfDirty() }
    private val saveExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "page-save").apply { isDaemon = true } }
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun startFrameMetrics() {
        val w = (context as Activity).window
        w.addOnFrameMetricsAvailableListener(object : OnFrameMetricsAvailableListener {
            override fun onFrameMetricsAvailable(w: Window, fm: android.view.FrameMetrics, dc: Int) {
                val dm = fm.getMetric(android.view.FrameMetrics.TOTAL_DURATION).toDouble() / 1_000_000.0
                val fd = fm.getMetric(android.view.FrameMetrics.FIRST_DRAW_FRAME) == 1L
                tracker.onFrame(dm, fd)
                if (SystemClock.uptimeMillis() - lastMetricsUiMs > 1000) {
                    lastMetricsUiMs = SystemClock.uptimeMillis()
                    canvas.setMetrics(tracker.snapshot(), renderer.lastInputDelayMs, renderer.finishedStrokes.size)
                }
            }
        }, Handler(Looper.getMainLooper()))
    }
}

const val AUTOSAVE_DELAY_MS: Long = 3000
