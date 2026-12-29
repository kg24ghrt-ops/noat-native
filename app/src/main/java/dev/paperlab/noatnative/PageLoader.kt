package dev.paperlab.noatnative

import android.content.Context
import android.os.SystemClock

/**
 * Loads the saved page exactly once per process, before the first draw.
 * Extracted from PageView to keep that file focused (and under 400 lines).
 *
 * An invalid or v1 page is renamed to page.noat.bad via quarantine. The
 * renderer rebuilds strokes AND text (each text item's wrapped-line layout
 * is computed once during load). [onLoaded] runs right after the renderer
 * has the page, so the host can apply the transform.
 */
object PageLoader {

    /**
     * Loads page.noat into [renderer]. Returns the loaded file size in bytes,
     * or -1 when no file was loaded. Never throws.
     */
    fun load(
        context: Context,
        renderer: StrokeRenderer,
        results: ResultsCopier,
        onLoaded: () -> Unit
    ): Long {
        val start = SystemClock.uptimeMillis()
        val loaded = PageStorage.load(context)
        val fileBytes = loaded?.size?.toLong() ?: -1L
        loaded?.let { bytes ->
            PageFile.decode(bytes)?.let { pageData ->
                renderer.loadPage(pageData.strokes, pageData.texts)
                onLoaded()
            } ?: run {
                PageStorage.quarantineInvalid(context)
            }
        }
        results.onLoad(SystemClock.uptimeMillis() - start, fileBytes)
        return fileBytes
    }
}