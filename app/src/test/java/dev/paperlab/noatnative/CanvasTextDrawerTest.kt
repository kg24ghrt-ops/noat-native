package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.paperlab.noatnative.math.MathEngine
import dev.paperlab.noatnative.math.MathLayout

/** Unit tests for [CanvasTextDrawer] pure parts: fallback layout, needsMathLayout. */
public class CanvasTextDrawerTest {

    private fun drawer(): CanvasTextDrawer = CanvasTextDrawer(MathEngine())

    @Test
    public fun fallbackMathLayoutHasRealBounds() {
        val d = drawer()
        val width = 42.5f
        val layout = d.fallbackMathLayout("\\not a formula {", width)
        assertTrue(layout.isFallback)
        assertEquals(width, layout.width, 0.001f)
        assertEquals(layout.height, TEXT_SIZE_PT, 0.001f)
        assertEquals(layout.depth, BASELINE_LIFT_PT, 0.001f)
    }

    @Test
    public fun needsMathLayoutNullLayout() {
        val d = drawer()
        val item = TextItem("\\frac{1}{2}", 10f, 5, ItemKind.MATH)
        assertTrue(d.needsMathLayout(item))
    }

    @Test
    public fun needsMathLayoutFallbackLayout() {
        val d = drawer()
        val item = TextItem("\\not a formula {", 10f, 5, ItemKind.MATH)
        item.mathLayout = MathLayout(40f, TEXT_SIZE_PT, BASELINE_LIFT_PT, isFallback = true)
        assertTrue(d.needsMathLayout(item))
    }

    @Test
    public fun needsMathLayoutRealLayoutFalse() {
        val d = drawer()
        val item = TextItem("\\frac{1}{2}", 10f, 5, ItemKind.MATH)
        item.mathLayout = MathLayout(20f, 10f, 5f)
        assertFalse(d.needsMathLayout(item))
    }

    @Test
    public fun needsMathLayoutTextItemFalse() {
        val d = drawer()
        val item = TextItem("plain text", 10f, 5, ItemKind.TEXT)
        assertFalse(d.needsMathLayout(item))
    }
}
