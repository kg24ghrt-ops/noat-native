package dev.paperlab.noatnative

import android.content.Context

/**
 * On-device AGSL self-test, run once per process in the background.
 *
 * Contract (implemented by the ShaderProbe lane):
 *
 * - [start] is called once from [NoatApplication.onCreate]; it returns
 *   immediately and does all work on a background thread. The UI thread is
 *   never blocked and never waits for the probe.
 * - Skip entirely when SDK < 33 ([ProbeDecision.MIN_API_FOR_AGSL]): shaders
 *   stay disabled, no crash guard is touched.
 * - Crash guard: the SharedPreferences flag [KEY_PROBE_RUNNING_FLAG] is
 *   written with `commit()` BEFORE the probe renders anything and cleared
 *   AFTER it finishes. If the flag is still set when the app starts, the
 *   previous process died during probing: AGSL is marked unsupported (cached
 *   against [cacheKey]) and the probe is NOT retried.
 * - The probe renders a tiny [RuntimeShader] ([ShaderSources.INK_GRAIN]) into
 *   a 16x16 [android.graphics.ImageReader] through a RenderNode +
 *   HardwareRenderer, reads back the centre pixel and compares it to the
 *   expected colour with [ColorMatch] (8/255 per-channel tolerance).
 * - The whole probe gives up after [TIMEOUT_MS] (2 s): timeout counts as
 *   unsupported with reason "timeout".
 * - The result is cached in SharedPreferences keyed by [cacheKey]
 *   (`Build.FINGERPRINT + ":" + versionCode`); a cache hit with the same key
 *   skips the render entirely.
 * - Exactly ONE log line is emitted per process:
 *   `Log.i("NoatAGSL", "sdk=.. device=.. result=.. reason=..")`.
 * - On a supported result the probe sets [ShaderSupport.enabled] = true;
 *   anything else leaves it false (plain paints).
 */
object ShaderProbe {
    /** SharedPreferences name holding the probe crash guard and cached result. */
    const val PREFS_NAME: String = "noat_agsl"

    /** Crash-guard flag; written with commit() before probing, cleared after. */
    const val KEY_PROBE_RUNNING_FLAG: String = "agsl_probe_running"

    /** Cached probe result (true = supported). */
    const val KEY_PROBE_RESULT: String = "agsl_probe_result"

    /** Cache key the result belongs to (Build.FINGERPRINT + versionCode). */
    const val KEY_PROBE_KEY: String = "agsl_probe_key"

    /** Hard timeout for the probe render + readback. */
    const val TIMEOUT_MS: Long = 2_000L

    /** Tag for the single log line. */
    const val LOG_TAG: String = "NoatAGSL"

    /** `Build.FINGERPRINT + ":" + versionCode` — pure given its inputs. */
    fun cacheKey(fingerprint: String, versionCode: Int): String = "$fingerprint:$versionCode"

    /**
     * Starts the probe on a background thread. Returns immediately.
     * [context] is used for application context only (SharedPreferences).
     */
    fun start(context: Context) {
        // Implemented by the ShaderProbe lane.
    }
}
