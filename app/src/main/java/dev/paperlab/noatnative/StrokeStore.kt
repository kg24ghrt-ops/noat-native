package dev.paperlab.noatnative

/**
 * Holds finished strokes as retained geometry (one [Path] each), built once
 * at commit time. No bitmap baking.
 */
class StrokeStore {
    private val strokes = mutableListOf<FinishedStrokeGeometry>()

    fun add(stroke: FinishedStrokeGeometry) {
        strokes.add(stroke)
    }

    /** The retained strokes. Returns the live list (no copy per frame). */
    val all: List<FinishedStrokeGeometry>
        get() = strokes

    fun clear() {
        strokes.clear()
    }
}
