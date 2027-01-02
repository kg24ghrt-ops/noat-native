package dev.paperlab.noatnative

/**
 * True when the point ([x], [y]) falls inside the inclusive rectangle
 * [left] x [top] .. [right] x [bottom]. Pure; no Android types, so the
 * touch interception rules are unit-testable on a plain JVM.
 *
 * All view bounds used with this helper are in the same coordinate space
 * ([PageView] coordinates): callers pass the view's own bounds for a direct
 * child of the page view. A GONE/INVISIBLE view must never hit; callers
 * gate on [android.view.View.visibility] themselves.
 */
fun rectContains(x: Float, y: Float, left: Float, top: Float, right: Float, bottom: Float): Boolean =
    x >= left && x <= right && y >= top && y <= bottom
