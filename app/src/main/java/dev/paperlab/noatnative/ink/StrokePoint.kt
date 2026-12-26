package dev.paperlab.noatnative.ink

/** A single sampled point of a stroke, in page coordinates. */
data class StrokePoint(val x: Float, val y: Float, val eventTime: Long)
