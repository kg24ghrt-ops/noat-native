package dev.paperlab.noatnative

import android.graphics.PointF

/**
 * Save/load (snapshot) section of [CanvasStrokeRenderer], split out to keep
 * CanvasStrokeRenderer.kt under the 400-line cap. These are extension
 * functions on [CanvasStrokeRenderer]; they read and write the same internal
 * state ([CanvasStrokeRenderer.store], [CanvasStrokeRenderer.textDrawer],
 * the point counters) as the original member functions. No behavior change.
 */

/** Converts the page to [StrokeData] strokes and text items for saving. */
internal fun CanvasStrokeRenderer.buildSnapshot(): PageSnapshot = PageSnapshot(
    strokes = store.all.map { s ->
        StrokeData(
            color = s.color,
            width = s.width,
            points = s.points.zip(s.widthBytes) { pt, w ->
                StrokePoint(pt.x, pt.y, w)
            }
        )
    },
    texts = store.texts.toList()
)

/**
 * Rebuilds finished strokes and text items; layouts math once the engine is
 * ready; marks the page saved.
 */
internal fun CanvasStrokeRenderer.loadSnapshot(strokes: List<StrokeData>, texts: List<TextItem>) {
    // .noat stores only the simplified points, so raw == kept for loaded strokes.
    pointCountRawTotal = 0
    pointCountKeptTotal = 0
    val geometry = strokes.map { s ->
        val pts = s.points.map { PointF(it.x, it.y) }
        val widths = s.points.map { it.widthByte }
        pointCountRawTotal += pts.size
        pointCountKeptTotal += pts.size
        StrokeBuilder.geometry(pts, widths, s.color, s.width, pts.size, pts.size)
    }
    val textItems = texts.map { t ->
        val item = TextItem(t.text, t.x, t.lineIndex, t.kind)
        if (t.kind == ItemKind.TEXT) {
            item.layout = textDrawer.computeTextLayout(t.text, t.x, t.lineIndex)
        }
        item
    }
    store.replaceWith(geometry, textItems)
    textDrawer.layoutMathItems(store.texts)
}
