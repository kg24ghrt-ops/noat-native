package dev.paperlab.noatnative

/**
 * A point in page coordinates. Page coordinates live in the page view's own
 * local coordinate space, not in raw display coordinates.
 */
data class PagePoint(val x: Float, val y: Float)

/**
 * Converts view coordinates (relative to the page view's ancestor/screen) to
 * page coordinates (relative to the page view's content rect).
 *
 * The page view fills the screen in edge-to-edge mode. Window insets are
 * handled deliberately, so the page's drawing area is the inset-free content
 * rect. [contentLeft]/[contentTop] are the content rect's origin in view
 * coordinates.
 *
 * This is a pure function: easy to unit test, including with a non-zero top
 * inset. It is the single place that converts view coordinates to page
 * coordinates; nothing else does.
 */
fun viewToPage(viewX: Float, viewY: Float, contentLeft: Float, contentTop: Float): PagePoint =
    PagePoint(viewX - contentLeft, viewY - contentTop)
