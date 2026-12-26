package dev.paperlab.noatnative.ink

import android.graphics.Path

/**
 * A finished stroke kept as retained geometry (a [Path]), never baked into a bitmap.
 *
 * [points] are the sampled input points, in page coordinates. [toPath] builds the
 * rendered geometry on demand from those points.
 */
data class FinishedStroke(
    val points: List<StrokePoint>,
    val style: StrokeStyle = StrokeStyle()
) {
    fun toPath(): Path {
        val path = Path()
        if (points.isEmpty()) return path
        path.moveTo(points.first().x, points.first().y)
        for (p in points.drop(1)) {
            path.lineTo(p.x, p.y)
        }
        return path
    }
}

/**
 * Holds finished strokes as retained geometry.
 */
class Ink {
    private val strokes = mutableListOf<FinishedStroke>()

    fun add(stroke: FinishedStroke) {
        strokes.add(stroke)
    }

    val all: List<FinishedStroke>
        get() = strokes.toList()

    fun clear() {
        strokes.clear()
    }
}
