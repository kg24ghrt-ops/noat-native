package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Path
import android.graphics.Rect
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import dev.paperlab.noatnative.dpToPageUnits
import dev.paperlab.noatnative.invalidateStrokeBounds
import dev.paperlab.noatnative.penPaint
import java.util.Locale
import dev.paperlab.noatnative.math.MathEngine

/**
 * The drawing surface of the page view.
 *
 * - Fills the view with [R.color.paper_surround] around the B5 sheet, then
 *   draws the sheet content (paper, committed text, finished strokes, draft
 *   + caret) under the [ViewTransform] (translate + scale + clip to the
 *   sheet) through the ONE shared [PageContent.drawContent] path used by
 *   both [onDraw] and [renderPageBitmap].
 * - Touch is handled by [PageView] which converts screen px to page units via
 *   [ViewTransform.screenToPage]; this view only exposes helpers
 *   ([onSheet], [eraseUnder], [eraseAlongPath]) for PageView to call.
 * - ACTION_DOWN outside the sheet is ignored by PageView.
 * - [renderPageBitmap] renders the full sheet at [EXPORT_DPI] for export.
 */
class InkCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val mathEngine: MathEngine? = null
) : View(context, attrs, defStyleAttr) {

    /** The view transform (page <-> screen). Owned and set by PageView. */
    var viewTransform: ViewTransform = ViewTransform()

    /** Eraser radius in page units; set by PageView when the transform changes. */
    var eraserRadiusPageUnits: Float = 0f

    /** Previous eraser touch point, used to fill gaps between samples. */
    internal var previousEraserPoint: PointF? = null

    /** Shared page-content renderer: paper + text + strokes + draft (one draw path). */
    private val content =
        PageContent(ContextCompat.getColor(context, R.color.paper_color), mathEngine ?: MathEngine())

    /**
     * The in-progress text edit drawn as a draft (never in the store, never
     * in history). Set by PageView before invalidating; null when no edit is
     * open. Never drawn in exports.
     */
    var draft: DraftState? = null

    /** Paint filling the area around the sheet. */
    private val surroundPaint = Paint().apply { color = ContextCompat.getColor(context, R.color.paper_surround) }

    /** Paint for rendering the live stroke in exports, matching [LiveStrokeView]. */
    private val livePaint = penPaint()

    private val metricsBgPaint = Paint().apply { color = ContextCompat.getColor(context, R.color.metrics_bg) }
    private val metricsPaint = Paint().apply {
        isAntiAlias = true
        color = ContextCompat.getColor(context, R.color.metrics_text)
        textSize = resources.getDimension(R.dimen.metrics_text_size)
    }
    private val textBounds = Rect()

    private var renderer: StrokeRenderer? = null

    var metrics: FrameStats? = null
        private set
    var inputDelayMs: Long = 0L
        private set
    var strokeCount: Int = 0
        private set

    /** Bottom of the toolbar overlaying this view (set by PageView). */
    var toolbarBottom: Int = 0

    /** When true the measurement overlay is drawn. */
    var showMetrics: Boolean = false

    /** Measurement-text layout, read once from dimensions (dp/sp scaled to pixels). */
    private val metricsTextPad: Float = resources.getDimension(R.dimen.metrics_text_pad)
    private val metricsPadStart: Float = resources.getDimension(R.dimen.metrics_pad_start)
    private val metricsPadTop: Float = resources.getDimension(R.dimen.metrics_pad_top)

    /** Called when the finished-stroke history changes (new stroke, undo, redo, erase, clear). */
    var onHistoryChanged: () -> Unit = {}

    /** Callback for live-path updates; set by PageView after both views exist. */
    internal var onLivePathChanged: () -> Unit = {}

    /** Registers the one-shot invalidate hook fired when the AGSL probe enables shaders. */
    private val probeHook: (Boolean) -> Unit = { enabled ->
        if (enabled) postInvalidateOnAnimation()
    }

    init {
        // The probe runs on a background thread; when it turns shaders on it
        // posts this hook to the main thread (ShaderProbe.postEnabledChanged),
        // which requests exactly one redraw so grain shows without a redraw.
        ShaderSupport.onEnabledChanged = probeHook
    }

    fun bind(renderer: StrokeRenderer) {
        this.renderer = renderer
    }

    fun setMetrics(metrics: FrameStats, inputDelayMs: Long, strokeCount: Int) {
        this.metrics = metrics
        this.inputDelayMs = inputDelayMs
        this.strokeCount = strokeCount
        invalidate()
    }

    /**
     * Maps a page-space dirty rect to screen px and invalidates it. Used by
     * PageView so finished-stroke invalidation follows the transform. The
     * rect is outset by [outsetPx] (default 1 px) for rounding; left/top are
     * floored and right/bottom are ceiled so the resulting device pixels
     * fully contain the page-space region.
     */
    fun invalidatePageRect(left: Float, top: Float, right: Float, bottom: Float, outsetPx: Float = 1f) {
        val t = viewTransform
        invalidate(
            kotlin.math.floor(left * t.scale + t.tx - outsetPx).toInt(),
            kotlin.math.floor(top * t.scale + t.ty - outsetPx).toInt(),
            kotlin.math.ceil(right * t.scale + t.tx + outsetPx).toInt(),
            kotlin.math.ceil(bottom * t.scale + t.ty + outsetPx).toInt()
        )
    }

    /** True when (x, y) [page units] is inside the B5 sheet. */
    internal fun onSheet(x: Float, y: Float): Boolean =
        x >= 0f && x <= PAGE_WIDTH && y >= 0f && y <= PAGE_HEIGHT

    /**
     * Erases finished strokes and whole text items within [radius] of
     * (x, y) [page units] and invalidates only the union of their bounds
     * (strokes expanded by the stroke width; text by its retained bounds).
     */
    internal fun eraseUnder(x: Float, y: Float, radius: Float) {
        val r = renderer ?: return
        val removed = r.eraseAt(x, y, radius)
        invalidateStrokes(removed.strokes)
        invalidateTexts(removed.texts)
    }

    /**
     * Invalidates the union of [strokes]' bounds (expanded by each stroke's
     * width), mapped through the view transform. Shared by PageView
     * (undo/redo) and the touch controller (cancelled erase drag).
     */
    fun invalidateStrokes(strokes: List<FinishedStrokeGeometry>) {
        invalidateStrokeBounds(strokes) { left, top, right, bottom ->
            invalidatePageRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        }
    }

    /** Invalidates the retained total bounds of [items] on this canvas. */
    fun invalidateTexts(items: List<TextItem>) {
        invalidateTextItemBounds(items) { left, top, right, bottom ->
            invalidatePageRect(left, top, right, bottom)
        }
    }

    /**
     * Tests intermediate points along the segment from (x1, y1) to (x2, y2)
     * in steps of at most [radius] / 2, so fast swipes never leave a gap.
     */
    internal fun eraseAlongPath(x1: Float, y1: Float, x2: Float, y2: Float, radius: Float) {
        val step = radius / 2f
        for ((px, py) in Eraser.intermediatePoints(x1, y1, x2, y2, step)) {
            eraseUnder(px, py, radius)
        }
    }

    /**
     * Renders the full sheet (paper, committed text, finished strokes, live
     * stroke) at [dpi] for export through the same [PageContent.drawContent]
     * path as the screen — no draft, no caret, no surround, no toolbar.
     * Returns null when the view has no renderer yet.
     */
    fun renderPageBitmap(dpi: Int = EXPORT_DPI, livePath: Path? = null): Bitmap? {
        val r = renderer ?: return null
        val size = exportSize(dpi)
        if (size.widthPx <= 0 || size.heightPx <= 0) return null
        val scale = dpi / 72f
        return Bitmap.createBitmap(size.widthPx, size.heightPx, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).apply {
                scale(scale, scale)
                clipRect(0f, 0f, PAGE_WIDTH, PAGE_HEIGHT)
                // Software Bitmap canvas: never give it a RuntimeShader.
                content.drawContent(this, r, null, useShaders = false)
                if (livePath != null && !livePath.isEmpty) drawPath(livePath, livePaint)
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val t = viewTransform
        // Fill the area around the sheet with the surround color.
        canvas.drawPaint(surroundPaint)
        // Draw the sheet under the transform.
        canvas.save()
        canvas.translate(t.tx, t.ty)
        canvas.scale(t.scale, t.scale)
        canvas.clipRect(0f, 0f, PAGE_WIDTH, PAGE_HEIGHT)
        renderer?.let { content.drawContent(canvas, it, draft, useShaders = canvas.isHardwareAccelerated) }
        canvas.restore()
        val m = metrics ?: return
        if (!showMetrics) return
        val text = buildString {
            append("frames p50/p90/p99/worst (ms): ")
            append(String.format(Locale.ROOT, "%.1f", m.p50Ms)).append('/')
            append(String.format(Locale.ROOT, "%.1f", m.p90Ms)).append('/')
            append(String.format(Locale.ROOT, "%.1f", m.p99Ms)).append('/')
            append(String.format(Locale.ROOT, "%.1f", m.worstMs))
            append("  input->render: ").append(inputDelayMs).append(" ms")
            append("  frames: ").append(m.frameCount)
            append("  jank: ").append(m.jankFrames)
            append("  firstDraw: ").append(m.firstDrawFrameMs)
            append("  strokes: ").append(strokeCount)
        }
        metricsPaint.getTextBounds(text, 0, text.length, textBounds)
        val textX = metricsPadStart
        val textY = (toolbarBottom + metricsPadTop).toFloat()
        canvas.drawRect(
            textX - metricsTextPad,
            textY - textBounds.height() - metricsTextPad,
            textX + textBounds.width() + metricsTextPad,
            textY + metricsTextPad,
            metricsBgPaint
        )
        canvas.drawText(text, textX, textY, metricsPaint)
    }
}
