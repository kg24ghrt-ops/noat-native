package dev.paperlab.noatnative

/**
 * Pure decision whether AGSL shaders should be used on this device.
 *
 * Shaders are used only when API 33+, a hardware canvas is available, the
 * feature is enabled and requested. Everywhere else the app looks exactly as
 * today (plain paints). The device-probe result is combined separately in
 * [ShaderSupport.enabled]; this function is the pure policy check.
 *
 * Pure Kotlin: no Android types, fully unit-testable on a plain JVM.
 */
object ShaderDecision {
    /**
     * @param sdkInt the device API level (Build.VERSION.SDK_INT).
     * @param hardwareCanvas true when a hardware canvas is available for drawing.
     * @param enabled the global kill switch [ENABLE_SHADERS].
     * @param requested true when the user/app has requested shaders.
     * @return true when shaders should be used; false falls back to plain paints.
     */
    fun shouldUseShaders(
        sdkInt: Int,
        hardwareCanvas: Boolean,
        enabled: Boolean,
        requested: Boolean
    ): Boolean {
        if (!enabled || !requested) return false
        if (sdkInt < ProbeDecision.MIN_API_FOR_AGSL) return false
        if (!hardwareCanvas) return false
        return true
    }

    /** Global kill switch: one line turns AGSL shaders off entirely. */
    const val ENABLE_SHADERS: Boolean = true
}
