package dev.paperlab.noatnative

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [ShaderDecision] (pure shader-use decision, no Android). */
public class ShaderDecisionTest {

    @Test
    public fun killSwitchOffDisablesShaders() {
        assertFalse(ShaderDecision.shouldUseShaders(sdkInt = 33, hardwareCanvas = true, enabled = false, requested = true))
    }

    @Test
    public fun notRequestedDisablesShaders() {
        assertFalse(ShaderDecision.shouldUseShaders(sdkInt = 33, hardwareCanvas = true, enabled = true, requested = false))
    }

    @Test
    public fun belowApi33DisablesShaders() {
        assertFalse(ShaderDecision.shouldUseShaders(sdkInt = 32, hardwareCanvas = true, enabled = true, requested = true))
        assertFalse(ShaderDecision.shouldUseShaders(sdkInt = 24, hardwareCanvas = true, enabled = true, requested = true))
    }

    @Test
    public fun api33WithHardwareCanvasEnablesShaders() {
        assertTrue(ShaderDecision.shouldUseShaders(sdkInt = 33, hardwareCanvas = true, enabled = true, requested = true))
    }

    @Test
    public fun api34EnablesShaders() {
        assertTrue(ShaderDecision.shouldUseShaders(sdkInt = 34, hardwareCanvas = true, enabled = true, requested = true))
    }

    @Test
    public fun softwareCanvasDisablesShaders() {
        assertFalse(ShaderDecision.shouldUseShaders(sdkInt = 33, hardwareCanvas = false, enabled = true, requested = true))
    }

    @Test
    public fun killSwitchIsTrueByDefault() {
        assertTrue(ShaderDecision.ENABLE_SHADERS)
    }
}
