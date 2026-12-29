package dev.paperlab.noatnative

import kotlin.math.hypot

/**
 * Pure focal-point and span math for two-finger zoom/pan.
 *
 * Given two pointer screen positions, the focal point is their midpoint and
 * the span is the distance between them. No Android types: fully
 * unit-testable on the JVM. The caller (the page touch controller) turns
 * consecutive focal/span readings into a [ViewTransform.zoomAround] +
 * [ViewTransform.panBy] pair: factor = span / prevSpan, then pan by
 * focal - prevFocal.
 */
class TwoFingerGesture {

    /** The focal point (midpoint) and span (pointer separation) of two pointers. */
    data class FocalSpan(val focalX: Float, val focalY: Float, val span: Float)

    /**
     * Computes the focal point and span for two pointers at screen positions
     * (p1x, p1y) and (p2x, p2y).
     */
    fun focalSpan(p1x: Float, p1y: Float, p2x: Float, p2y: Float): FocalSpan {
        val focalX = (p1x + p2x) / 2f
        val focalY = (p1y + p2y) / 2f
        val span = hypot(p2x - p1x, p2y - p1y).toFloat()
        return FocalSpan(focalX, focalY, span)
    }
}
