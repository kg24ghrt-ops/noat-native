package dev.paperlab.noatnative

/**
 * View-transform section of [PageView], split out to keep PageView.kt under the
 * 400-line cap. These are extension functions on [PageView]; they read and write
 * the same internal state ([PageView.transform], [PageView.canvas],
 * [PageView.liveView], [PageView.touchController]) as the original member
 * functions. No behavior change.
 */

/** The canvas's real viewport width (view size minus horizontal padding). */
internal val PageView.viewportWidth: Int
    get() = (width - paddingLeft - paddingRight).coerceAtLeast(0)

/** The canvas's real viewport height (view size minus vertical padding). */
internal val PageView.viewportHeight: Int
    get() = (height - paddingTop - paddingBottom).coerceAtLeast(0)

/**
 * Re-fits or clamps the sheet to the current viewport: fitWidth on the first
 * non-empty viewport, then re-fit if the user has not transformed (adapts to
 * insets/rotation) or clamp to preserve the user's zoom/pan.
 */
internal fun PageView.refitOrClamp() {
    transform.refitOrClamp(
        viewportWidth.toFloat(),
        viewportHeight.toFloat(),
        (toolbarBottom + actionRowHeightPx).toFloat()
    )
    applyTransform()
}

/**
 * Applies [PageView.transform] to both child views and refreshes the eraser radius
 * (10 dp on screen at the current scale). Fully invalidates both views.
 */
fun PageView.applyTransform() {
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
internal fun PageView.zoomAndPan(zoomX: Float, zoomY: Float, panX: Float, panY: Float, factor: Float) {
    transform.zoomAround(zoomX, zoomY, factor)
    transform.panBy(panX, panY)
    transform.clamp(viewportWidth.toFloat(), viewportHeight.toFloat(), (toolbarBottom + actionRowHeightPx).toFloat())
    applyTransform()
    transform.userTransformed = true
}
