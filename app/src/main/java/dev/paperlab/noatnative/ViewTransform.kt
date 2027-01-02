package dev.paperlab.noatnative

/**
 * Maps between page space (B5 sheet points) and screen space (view pixels).
 *
 * page -> screen:  screen = page * scale + (tx, ty)
 * screen -> page:  page = (screen - (tx, ty)) / scale
 *
 * (tx, ty) is the screen position of page origin (0, 0). Scale is screen px
 * per page unit. No Android types: pure Kotlin, unit-testable on the JVM.
 */
class ViewTransform : TransformProvider {
    /** Screen px per page unit. */
    override var scale: Float = 1f
    /** Screen X of page X = 0. */
    override var tx: Float = 0f
    /** Screen Y of page Y = 0. */
    override var ty: Float = 0f

    /** True once the first fit-width transform has been applied. */
    var fitted: Boolean = false
        private set

    /**
     * True once the user has zoomed or panned: later viewport changes only
     * re-clamp, preserving the user's transform (see [refitOrClamp]). Set by
     * the view layer on user zoom/pan and on keyboard-driven line panning.
     */
    var userTransformed: Boolean = false

    /** A position in page space. */
    data class PagePos(val x: Float, val y: Float)

    /** A position in screen space. */
    data class ScreenPos(val x: Float, val y: Float)

    /**
     * Sets fit-width transform: scale so the sheet fills the view width, with
     * the sheet top below [contentTop] and vertically centered in the
     * remaining space. Returns the fit-width scale (also the min scale).
     */
    fun fitWidth(viewW: Float, viewH: Float, contentTop: Float): Float {
        val fitScale = viewW / PAGE_WIDTH
        scale = fitScale
        tx = 0f
        val sheetH = PAGE_HEIGHT * fitScale
        val availableH = viewH - contentTop
        ty = contentTop + kotlin.math.max(0f, availableH - sheetH) / 2f
        return fitScale
    }

    /**
     * Zooms around [focusX]/[focusY] (screen px) by [factor], keeping the
     * point under the focus fixed on screen. Scale is not clamped here; call
     * [clamp] afterward to enforce min/max scale and pan limits.
     */
    fun zoomAround(focusX: Float, focusY: Float, factor: Float) {
        val s = scale
        if (s <= 0f || factor <= 0f) return
        val newScale = s * factor
        if (newScale <= 0f) return
        val pageX = (focusX - tx) / s
        val pageY = (focusY - ty) / s
        scale = newScale
        tx = focusX - pageX * newScale
        ty = focusY - pageY * newScale
    }

    /** Pans by [dx]/[dy] screen px. Call [clamp] afterward to enforce pan limits. */
    fun panBy(dx: Float, dy: Float) {
        tx += dx
        ty += dy
    }

    /**
     * Pans vertically so page-space Y [pageY] lands inside the screen band
     * `[topScreen, bottomScreen]`; returns true when a pan was applied (the
     * caller should mark the transform user-owned). Does not clamp: call
     * [clamp] afterward. Pure transform math, unit-testable.
     */
    fun panYToBand(pageY: Float, topScreen: Float, bottomScreen: Float): Boolean {
        val screenY = pageY * scale + ty
        if (screenY >= topScreen && screenY <= bottomScreen) return false
        val target = if (screenY > bottomScreen) bottomScreen else topScreen
        ty += target - screenY
        return true
    }

    /**
     * Re-fits or clamps to the current viewport: fitWidth on the first
     * non-empty viewport ([fitted]), then re-fit while the user has not
     * transformed (adapts to insets/rotation) or clamp to preserve the user's
     * zoom/pan. Sets [fitted]; does not touch [userTransformed]. Pure of view
     * concerns; unit-testable.
     */
    fun refitOrClamp(viewW: Float, viewH: Float, contentTop: Float) {
        if (viewW <= 0f || viewH <= 0f) return
        if (!fitted) {
            fitWidth(viewW, viewH, contentTop)
            fitted = true
        } else if (userTransformed) {
            clamp(viewW, viewH, contentTop)
        } else {
            fitWidth(viewW, viewH, contentTop)
        }
    }

    /**
     * Clamps [scale] to [minScale, 5 * minScale] where [minScale] is the
     * fit-width scale for [viewW]. Clamps [tx]/[ty] so the sheet cannot leave
     * the viewport; centers the sheet on an axis where it is smaller than the
     * viewport. [contentTop] is the toolbar bottom; the sheet stays below it.
     */
    fun clamp(viewW: Float, viewH: Float, contentTop: Float) {
        val minScale = viewW / PAGE_WIDTH
        val maxScale = 5f * minScale
        scale = scale.coerceIn(minScale, maxScale)

        val sheetW = PAGE_WIDTH * scale
        val sheetH = PAGE_HEIGHT * scale
        val availW = viewW
        val availH = viewH - contentTop

        if (sheetW <= availW) {
            tx = (availW - sheetW) / 2f
        } else {
            val minTx = availW - sheetW // right-aligned (negative when wider)
            val maxTx = 0f              // left-aligned
            tx = tx.coerceIn(minTx, maxTx)
        }

        if (sheetH <= availH) {
            ty = contentTop + (availH - sheetH) / 2f
        } else {
            val minTy = contentTop + availH - sheetH // bottom-aligned
            val maxTy = contentTop                   // top-aligned (below toolbar)
            ty = ty.coerceIn(minTy, maxTy)
        }
    }

    /** Converts screen px to page space. Guards against a non-positive scale. */
    fun screenToPage(screenX: Float, screenY: Float): PagePos {
        val s = scale
        if (s <= 0f) return PagePos(0f, 0f)
        return PagePos((screenX - tx) / s, (screenY - ty) / s)
    }

    /** Converts page space to screen px. */
    fun pageToScreen(pageX: Float, pageY: Float): ScreenPos {
        return ScreenPos(pageX * scale + tx, pageY * scale + ty)
    }
}
