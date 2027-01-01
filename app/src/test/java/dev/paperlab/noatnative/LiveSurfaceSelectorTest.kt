package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Unit tests for [LiveSurfaceSelector] (pure surface selection, no Android). */
public class LiveSurfaceSelectorTest {

    @Test
    public fun api29WithHealthyFrontBufferSelectsFrontBuffered() {
        val kind = LiveSurfaceSelector.select(sdkInt = 29, frontBufferFailed = false)
        assertSame(LiveSurfaceKind.FRONT_BUFFERED, kind)
    }

    @Test
    public fun api33WithHealthyFrontBufferSelectsFrontBuffered() {
        val kind = LiveSurfaceSelector.select(sdkInt = 33, frontBufferFailed = false)
        assertSame(LiveSurfaceKind.FRONT_BUFFERED, kind)
    }

    @Test
    public fun api28SelectsLegacyEvenWithHealthyFrontBuffer() {
        val kind = LiveSurfaceSelector.select(sdkInt = 28, frontBufferFailed = false)
        assertSame(LiveSurfaceKind.LEGACY, kind)
    }

    @Test
    public fun frontBufferFailedSelectsLegacyEvenAtApi33() {
        val kind = LiveSurfaceSelector.select(sdkInt = 33, frontBufferFailed = true)
        assertSame(LiveSurfaceKind.LEGACY, kind)
    }

    @Test
    public fun api24SelectsLegacy() {
        val kind = LiveSurfaceSelector.select(sdkInt = 24, frontBufferFailed = false)
        assertSame(LiveSurfaceKind.LEGACY, kind)
    }

    @Test
    public fun kindInstancesAreSingletons() {
        assertSame(LiveSurfaceKind.FRONT_BUFFERED, LiveSurfaceKind.FRONT_BUFFERED)
        assertSame(LiveSurfaceKind.LEGACY, LiveSurfaceKind.LEGACY)
    }
}
