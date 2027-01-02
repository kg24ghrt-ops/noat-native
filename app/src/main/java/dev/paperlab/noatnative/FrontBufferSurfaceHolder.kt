package dev.paperlab.noatnative

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams

/**
 * Holds the front-buffered live surface and its view, and attaches the view to a
 * host [ViewGroup] (e.g. [PageView]). Used for Issue #9: front-buffer view
 * attachment lifecycle.
 *
 * The surface is created eagerly so its view can be added to the hierarchy
 * before the first stroke begins. The [factory] returns this same surface
 * instance so [LiveStrokeController] and [PageView] share one surface.
 */
class FrontBufferSurfaceHolder(
    private val context: Context,
    private val transformProvider: TransformProvider
) {
    /** The front-buffered live surface. */
    val surface = FrontBufferedLiveSurface(context, transformProvider = transformProvider)

    /** Factory that returns [surface]. Default factory for [LiveStrokeController]. */
    val factory: (Context) -> LiveStrokeSurface = { _ -> surface }

    /**
     * Attaches [surface.view] to [host] with MATCH_PARENT layout params, initially
     * hidden (View.GONE). The surface controller shows it when a stroke begins.
     */
    fun attachTo(host: ViewGroup) {
        surface.view.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        surface.view.visibility = View.GONE
        host.addView(surface.view)
    }

    /** Returns the current factory, optionally overridden by integration code. */
    var currentFactory: ((Context) -> LiveStrokeSurface)? = factory
        set(value) {
            field = value
        }
}
