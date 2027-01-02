package dev.paperlab.noatnative

/**
 * Global, process-wide AGSL shader availability switch.
 *
 * Set to true by [ShaderProbe] only after the on-device self-test renders and
 * matches the expected pixel. Any shader exception at draw time calls
 * [onShaderFailure], which sets [enabled] to false for the rest of the
 * process; every draw path then falls back to the plain paint.
 *
 * [enabled] is read on the main (draw) thread and written from the probe
 * thread and from draw-time exception handlers, hence @Volatile.
 */
object ShaderSupport {

    /** True only after the on-device probe succeeds and no draw-time failure occurred. */
    @Volatile
    var enabled: Boolean = false

    /**
     * Called by any draw-time shader failure: disables shaders for the rest of
     * the process. Idempotent and cheap; never throws.
     */
    fun onShaderFailure() {
        enabled = false
    }
}
