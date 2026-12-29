package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for [Page.exportSize] (full-page PNG export size at a given DPI). */
public class ExportSizeTest {

    @Test
    public fun exportSizeAt200Dpi() {
        val size = exportSize(200)
        // width = round(499 * 200 / 72) = round(1386.11...) = 1386
        assertEquals(1386, size.widthPx)
        // height = round(709 * 200 / 72) = round(1969.44...) = 1969
        assertEquals(1969, size.heightPx)
    }

    @Test
    public fun exportSizeAt72DpiIsPagePoints() {
        val size = exportSize(72)
        assertEquals(499, size.widthPx)
        assertEquals(709, size.heightPx)
    }

    @Test
    public fun exportSizeUsesDefaultDpi() {
        val size = exportSize()
        assertEquals(1386, size.widthPx)
        assertEquals(1969, size.heightPx)
    }
}
