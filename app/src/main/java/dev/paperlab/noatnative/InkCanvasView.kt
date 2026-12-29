package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import dev.paperlab.noatnative.R
import dev.paperlab.noatnative.invalidateStrokeBounds
import java.util.Locale

/**
 * The drawing surface of the page view.
 *
 * - Fills the page content rect (the inset-free area).
 * - Touch uses [MotionEvent.getX]/[MotionEvent.getY] — the view's own local
 *   coordinates — never rawX/rawY.
 * - Finished strokes are drawn by the [StrokeRenderer] as retained paths.
 * - The live stroke is drawn by a sibling [LiveStrokeView], driven by
 *   [onLivePathChanged] which runs in the same UI pass as each touch event.
 * - On ACTION_UP/CANCEL the canvas is invalidated in the same pass that
 *   clears the live stroke, so the finished-stroke handoff is a single frame
 *   (no stroke-end flicker).
 * - Measurement text is drawn here only when new frame data is available
 *   (at most once per second from [PageView.startFrameMetrics]) and only
 *   when [showMetrics] is true; the frame listener never drives per-frame
 *   invalidation of this canvas.
 */
class InkCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    private val onLivePathChanged: () -> Unit = {}
) : View(context, attrs, defStyleAttr) {

    /** Renders the notebook-paper background (cream fill, blue ruling, red margin). */
    private val paperRenderer = PaperRenderer(
        resources.displayMetrics,
        ContextCompat.getColor(context, R.color.paper_color)
    )
    /** Semi-transparent background behind the measurement text so ink does not run through it. */
    private val metricsBgPaint = Paint().apply { color = ContextCompat.getColor(context, R.color.metrics_bg) }
    private val metricsPaint = Paint().apply {
        isAntiAlias = true
        color = ContextCompat.getColor(context, R.color.metrics_text)
        textSize = resources.getDimension(R.dimen.metrics_text_size)
    }
    private val textBounds = Rect()

    /** Eraser radius in page pixels (about 10 dp, density-scaled). */
    private val eraserRadiusPx: Float = resources.getDimension(R.dimen.eraser_radius)

    /** Measurement-text layout, read once from dimensions (dp/sp scaled to pixels). */
    private val metricsTextPad: Float = resources.getDimension(R.dimen.metrics_text_pad)
    private val metricsPadStart: Float = resources.getDimension(R.dimen.metrics_pad_start)
    private val metricsPadTop: Float = resources.getDimension(R.dimen.metrics_pad_top)

    /** Paint for rendering the live stroke in exports, matching [LiveStrokeView]. */
    private val livePaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xFF000000.toInt()
        strokeWidth = 2.0f
    }

    private var renderer: StrokeRenderer? = null

    /** The in-progress stroke path, updated by PageView on every touch event; drawn into exports. */
    var livePath: Path = Path()

    var metrics: FrameStats? = null
        private set
    var inputDelayMs: Long = 0L
        private set
    var strokeCount: Int = 0
        private set

    /**
     * Bottom of the toolbar overlaying this view (set by [PageView]); the
     * measurement text is drawn below it so the Clear/Copy buttons do not
     * hide it. Zero means the toolbar height is unknown yet and the text is
     * drawn at the top.
     */
    var toolbarBottom: Int = 0

    /** When true the measurement overlay is drawn (toggled from PageView, kept in memory only). */
    var showMetrics: Boolean = false

    /** When true, touch erases whole finished strokes instead of drawing ink. */
    var eraserMode: Boolean = false

    /** Previous eraser touch point, used to fill gaps between samples. */
    private var previousEraserPoint: PointF? = null

    /** Called when the finished-stroke history changes (new stroke, undo, redo, erase, clear). */
    var onHistoryChanged: () -> Unit = {}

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
     * Renders the page as it should appear in an export — paper, finished
     * strokes and the live stroke — into a [Bitmap] of [width] x [height]
     * page pixels. The toolbar overlay is not included.
     * Returns null when the view has no size yet.
     */
    fun renderPageBitmap(width: Int, height: Int, livePath: Path): Bitmap? {
        if (width <= 0 || height <= 0) return null
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).apply {
                // Reuse the paper renderer so the export matches the screen exactly,
                // toolbar excluded (contentTopPx = 0 => full page).
                paperRenderer.draw(this@apply, width, height, 0)
                renderer?.drawFinished(this@apply)
                if (!livePath.isEmpty) drawPath(livePath, livePaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val r = renderer ?: return false
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (eraserMode) {
                    // Erase under the touch point right away so a single tap
                    // erases a stroke, and remember the point to fill gaps on
                    // the following moves.
                    val radius = eraserRadiusPx
                    eraseUnder(event.x, event.y, radius)
                    previousEraserPoint = PointF(event.x, event.y)
                    true
                } else {
                    r.beginStroke(PointF(event.x, event.y), event.eventTime)
                    onLivePathChanged()
                    true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (eraserMode) {
                    // Erase whole strokes under the eraser. Test every
                    // historical point and the current point unconditionally
                    // (no short-circuit), plus intermediate points along the
                    // path from the previous position so fast swipes leave
                    // no gaps. Invalidate only the touched bounds.
                    val radius = eraserRadiusPx
                    val historySize = event.historySize
                    var prevX = previousEraserPoint?.x
                    var prevY = previousEraserPoint?.y

                    for (i in 0 until historySize) {
                        val hx = event.getHistoricalX(i)
                        val hy = event.getHistoricalY(i)
                        if (prevX != null) eraseAlongPath(prevX, prevY!!, hx, hy, radius)
                        eraseUnder(hx, hy, radius)
                        prevX = hx
                        prevY = hy
                    }

                    val cx = event.x
                    val cy = event.y
                    if (prevX != null) eraseAlongPath(prevX, prevY!!, cx, cy, radius)
                    eraseUnder(cx, cy, radius)

                    previousEraserPoint = PointF(cx, cy)
                    true
                } else {
                    // Coalesce historical points; no list copies in the touch path.
                    val historySize = event.historySize
                    for (i in 0 until historySize) {
                        r.addPoint(PointF(event.getHistoricalX(i), event.getHistoricalY(i)))
                    }
                    r.addPoint(PointF(event.x, event.y))
                    onLivePathChanged()
                    true
                }
            }
            MotionEvent.ACTION_UP -> {
                if (eraserMode) {
                    // Test the final point before committing, so the last
                    // sample (and a tap with no moves) is erased too.
                    eraseUnder(event.x, event.y, eraserRadiusPx)
                    // One undoable batch for the whole drag.
                    r.completeErase()
                    onHistoryChanged()
                    previousEraserPoint = null
                    invalidate() // redraw without erased strokes
                    true
                } else {
                    r.addPoint(PointF(event.x, event.y))
                    r.commitStroke(event.eventTime)
                    onLivePathChanged()
                    onHistoryChanged() // new finished stroke; redo stack cleared
                    invalidate() // finished stroke + live-stroke clear in one frame
                    true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (eraserMode) {
                    // Discard the pending erase and reveal the strokes that
                    // were hidden during this drag.
                    val restored = r.cancelErase()
                    if (restored.isNotEmpty()) {
                        invalidateStrokeBounds(restored) { left, top, right, bottom ->
                            invalidate(left, top, right, bottom)
                        }
                    }
                    previousEraserPoint = null
                    invalidate()
                    true
                } else {
                    // A cancelled touch (e.g. system gesture took over) is not a
                    // finished stroke: discard the live path without saving it.
                    r.cancelStroke()
                    onLivePathChanged()
                    invalidate() // finished stroke + live-stroke clear in one frame
                    true
                }
            }
            else -> false
        }
    }

    /**
     * Erases finished strokes within [radius] of (x, y) and invalidates only
     * the union of their bounds (expanded by the stroke width).
     */
    private fun eraseUnder(x: Float, y: Float, radius: Float) {
        val r = renderer ?: return
        val removed = r.eraseAt(x, y, radius)
        if (removed.isNotEmpty()) {
            invalidateStrokeBounds(removed) { left, top, right, bottom ->
                invalidate(left, top, right, bottom)
            }
        }
    }

    /**
     * Tests intermediate points along the segment from (x1, y1) to (x2, y2)
     * in steps of at most [radius] / 2, so fast swipes never leave a gap
     * between touch samples where a stroke could be missed. The endpoint
     * (x2, y2) is tested separately by the caller ([eraseUnder]).
     */
    private fun eraseAlongPath(x1: Float, y1: Float, x2: Float, y2: Float, radius: Float) {
        val step = radius / 2f
        for ((px, py) in Eraser.intermediatePoints(x1, y1, x2, y2, step)) {
            eraseUnder(px, py, radius)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paperRenderer.draw(canvas, width, height, toolbarBottom)
        renderer?.drawFinished(canvas)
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
        // Draw the text on a semi-transparent background so finished strokes
        // do not run through it.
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
