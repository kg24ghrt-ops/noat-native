package dev.paperlab.noatnative

/**
 * Decision about whether to probe AGSL support on this device.
 *
 * Pure Kotlin: no Android types, fully unit-testable on a plain JVM.
 *
 * [cachedKey] is the Build.FINGERPRINT + versionCode from the last successful
 * probe; [currentKey] is the same value for this build. When they differ, a
 * re-probe is needed.
 */
sealed class ProbeDecision {
    /** Use the previously cached shader-support result. */
    object UseCached : ProbeDecision()
    /** Run the device probe now. */
    object ProbeNow : ProbeDecision()
    /** AGSL is unsupported for [reason]. For the crash-guard reason the fail-safe is permanent while the crash flag belongs to the current build key (a flag stored under a different key is stale and cleared by the caller); otherwise caching is keyed on the fingerprint+versionCode. */
    data class Unsupported(val reason: String) : ProbeDecision()

    companion object {
        /** AGSL requires Android 13+ (RuntimeShader / AGSL). */
        const val MIN_API_FOR_AGSL: Int = 33
        /** Returned by [decide] when a previous process died during probing. */
        const val PROBE_CRASHED_REASON = "previous probe crashed"

        /**
         * Pure function deciding whether to (re)probe AGSL support.
         *
         * @param sdkInt the device API level (Build.VERSION.SDK_INT).
         * @param cachedResult the cached probe result (true = supported).
         * @param cachedKey the Build.FINGERPRINT + versionCode from the last probe.
         * @param currentKey the current Build.FINGERPRINT + versionCode.
         * @param crashFlag true if a crash-guard flag ("agsl_probe_running") was still set at startup.
         * @param crashFlagKey the build key stored with the crash flag ("agsl_probe_running_key");
         *   null is treated conservatively as same-key (crashed). A flag whose stored key differs
         *   from [currentKey] is STALE: it says nothing about this build, so the usual cached-key
         *   rule applies instead of the crash fail-safe.
         */
        fun decide(
            sdkInt: Int,
            cachedResult: Boolean?,
            cachedKey: String?,
            currentKey: String,
            crashFlag: Boolean,
            crashFlagKey: String? = null
        ): ProbeDecision {
            if (sdkInt < MIN_API_FOR_AGSL) {
                return ProbeDecision.Unsupported("api")
            }
            if (crashFlag && (crashFlagKey == null || crashFlagKey == currentKey)) {
                return ProbeDecision.Unsupported(PROBE_CRASHED_REASON)
            }
            // A stale crash flag (key differs) is ignored here; the caller clears it.
            if (cachedKey != null && cachedKey == currentKey && cachedResult != null) {
                return ProbeDecision.UseCached
            }
            return ProbeDecision.ProbeNow
        }
    }
}

/**
 * Builds the single per-process probe log line (pure, unit-testable).
 *
 * Format: `sdk=<sdkInt> device=<manufacturer> <model> result=<supported|unsupported> reason=<reason>`
 * Example: `sdk=35 device=Xiaomi 22071219SC result=supported reason=render ok`
 */
fun probeLogLine(sdkInt: Int, manufacturer: String, model: String, supported: Boolean, reason: String): String =
    "sdk=$sdkInt device=$manufacturer $model result=${if (supported) "supported" else "unsupported"} reason=$reason"
