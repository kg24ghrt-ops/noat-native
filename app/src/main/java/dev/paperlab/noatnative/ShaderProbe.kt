package dev.paperlab.noatnative

import android.content.Context
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicReference

/**
 * On-device AGSL self-test, run once per process in the background.
 *
 * Contract (implemented here):
 *
 * - [start] is called once from [NoatApplication.onCreate]; it returns immediately and does all work on a single daemon background thread ("agsl-probe"). The UI thread is never blocked and never waits for the probe; nothing is decided on the main thread. [start] never throws.
 * - Skip entirely when SDK < 33 ([ProbeDecision.MIN_API_FOR_AGSL]): shaders stay disabled, no crash guard is touched, nothing is rendered.
 * - Crash guard: [KEY_PROBE_RUNNING_FLAG] is written with `commit()` BEFORE the probe renders anything (together with [KEY_PROBE_RUNNING_KEY] holding the current build key, same commit) and cleared with `commit()` AFTER it finishes (in a finally block). If the flag is still set when the app starts, the previous process died during probing: AGSL is marked unsupported (reason [ProbeDecision.PROBE_CRASHED_REASON]) only when the stored key matches the current key (or is missing); a flag whose key differs is STALE — both keys are cleared and probing proceeds.
 * - The probe renders [ShaderSources.INK_GRAIN] with `u_strength = 0f` (output is opaque black: RGB always black with alpha == u_color.a) and `u_color` set as a float4, into a 16x16 [android.graphics.ImageReader] (RGBA_8888) through a RenderNode + HardwareRenderer, reads back the centre pixel (pixel 8,8) and compares it to opaque black with [ColorMatch] (8/255 per-channel tolerance). It then renders a SECOND 16x16 at `u_strength = 1.0f` and requires at least two DISTINCT alpha values across the image ([ProbeGrainCheck]); otherwise the result is unsupported with reason "no grain".
 * - The whole probe gives up after [TIMEOUT_MS] (2 s): timeout counts as unsupported with reason "timeout". The render runs on a short-lived daemon worker thread joined with [TIMEOUT_MS]; both render passes share one deadline. An abandoned worker never touches SharedPreferences, logs or [ShaderSupport.enabled], so the decision stays exactly-once.
 * - Reason "timeout" is NEVER cached: KEY_PROBE_RESULT/KEY_PROBE_KEY are not persisted for it (the crash guard is still cleared); the unsupported result applies to this process only. Other reasons are cached as today.
 * - The result is cached in SharedPreferences keyed by [cacheKey] (`Build.FINGERPRINT + ":" + versionCode`, longVersionCode on API 28+, versionCode otherwise); a cache hit with the same key skips the render entirely (reason "cached").
 * - Exactly ONE log line is emitted per process (all branches log it, including the cached, the api-skip and the crash-guard paths): `Log.i("NoatAGSL", "sdk=.. device=<manufacturer> <model> result=.. reason=..")`.
 * - On a supported result the probe sets [ShaderSupport.enabled] = true and posts ONE call of `ShaderSupport.onEnabledChanged?.invoke(true)` to the MAIN thread (via `Handler(Looper.getMainLooper()).post`); anything else leaves the hook uncalled (plain paints). The hook is never invoked on the probe thread.
 * - Any Throwable anywhere in the render path yields result=unsupported, reason="exception"; the crash guard is still cleared and the result still cached (in the finally block). Nothing propagates to the caller of [start].
 */
object ShaderProbe {
    /** SharedPreferences name holding the probe crash guard and cached result. */
    const val PREFS_NAME: String = "noat_agsl"

    /** Crash-guard flag; written with commit() before probing, cleared after. */
    const val KEY_PROBE_RUNNING_FLAG: String = "agsl_probe_running"

    /** Build key the crash-guard flag belongs to; written in the same commit() as the flag. */
    const val KEY_PROBE_RUNNING_KEY: String = "agsl_probe_running_key"

    /** Cached probe result (true = supported). */
    const val KEY_PROBE_RESULT: String = "agsl_probe_result"

    /** Cache key the result belongs to (Build.FINGERPRINT + versionCode). */
    const val KEY_PROBE_KEY: String = "agsl_probe_key"

    /** Hard timeout for the probe render + readback. */
    const val TIMEOUT_MS: Long = 2_000L

    /** Tag for the single log line. */
    const val LOG_TAG: String = "NoatAGSL"

    /** Edge length of the probe image (centre pixel is read back). */
    private const val PROBE_SIZE: Int = ProbeGrainCheck.PROBE_SIZE

    /** Centre pixel read back and compared. */
    private const val CENTER_INDEX: Int = 8

    /** Distinctive opaque colour uniform; the shader output is opaque black regardless. */
    private const val PROBE_COLOR: Int = 0xFF3FA7D6.toInt()

    /** Constant seed/strength uniforms; strength 0 makes output opaque black. */
    private const val PROBE_SEED: Float = 1337f
    private const val PROBE_STRENGTH: Float = 0f

    /** Strength for the second render: full grain, used for the distinct-alpha check. */
    private const val GRAIN_CHECK_STRENGTH: Float = 1.0f

    /** Uniform names in [ShaderSources.INK_GRAIN]. */
    private const val UNIFORM_COLOR = "u_color"
    private const val UNIFORM_SEED = "u_seed"
    private const val UNIFORM_STRENGTH = "u_strength"

    /** Result of a single render attempt. */
    private data class ProbeOutcome(val supported: Boolean, val reason: String)

    /** `Build.FINGERPRINT + ":" + versionCode` — pure given its inputs. */
    fun cacheKey(fingerprint: String, versionCode: Long): String = "$fingerprint:$versionCode"

    /**
     * Delegates to [ProbeGrainCheck.rgba8888ToFloats] (kept public for JVM
     * unit tests). See there for the decoding contract.
     */
    fun rgba8888ToFloats(bytes: ByteArray, offset: Int): FloatArray =
        ProbeGrainCheck.rgba8888ToFloats(bytes, offset)

    /**
     * Starts the probe on a single daemon background thread ("agsl-probe")
     * and returns immediately. Never throws, never blocks the caller, never
     * touches the UI thread.
     *
     * @param context application context is taken from it (SharedPreferences,
     *   PackageManager); the caller may pass any Context.
     */
    fun start(context: Context) {
        try {
            val appContext = context.applicationContext ?: context
            Thread({ runProbe(appContext) }, "agsl-probe").apply { isDaemon = true }.start()
        } catch (ignored: Throwable) {
            // The probe must never take the app down — and exactly one log
            // line must still be emitted.
            ShaderSupport.enabled = false
            try {
                Log.i(
                    LOG_TAG,
                    probeLogLine(Build.VERSION.SDK_INT, Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty(), false, "exception")
                )
            } catch (ignored2: Throwable) {
                // Logging must never bring the app down either.
            }
        }
    }

    /** Probe body; never throws, always ends with exactly one log line. */
    private fun runProbe(context: Context) {
        val sdkInt = Build.VERSION.SDK_INT
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        var supported = false
        var reason = "exception"
        // Tracks a same-key crash flag observed this process; the exception
        // path must NOT clear it (the fail-safe stays armed).
        var crashFlagSeen = false
        try {
            if (sdkInt >= ProbeDecision.MIN_API_FOR_AGSL) {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val key = currentKey(context)
                val crashFlag = prefs.getBoolean(KEY_PROBE_RUNNING_FLAG, false)
                val crashFlagKey = prefs.getString(KEY_PROBE_RUNNING_KEY, null)
                crashFlagSeen = crashFlag
                if (crashFlag && crashFlagKey != null && crashFlagKey != key) {
                    // STALE crash flag: it belongs to another build. Clear
                    // both and probe as if no crash was recorded.
                    try {
                        prefs.edit()
                            .putBoolean(KEY_PROBE_RUNNING_FLAG, false)
                            .remove(KEY_PROBE_RUNNING_KEY)
                            .commit()
                    } catch (t: Throwable) {
                        // Best effort; decide() still treats it as stale.
                    }
                }
                val cachedResult = if (prefs.contains(KEY_PROBE_RESULT)) {
                    prefs.getBoolean(KEY_PROBE_RESULT, false)
                } else {
                    null
                }
                val cachedKey = prefs.getString(KEY_PROBE_KEY, null)
                when (val decision = ProbeDecision.decide(sdkInt, cachedResult, cachedKey, key, crashFlag, crashFlagKey)) {
                    is ProbeDecision.Unsupported -> {
                        reason = decision.reason
                        if (decision.reason == ProbeDecision.PROBE_CRASHED_REASON) {
                            // A previous process died mid-probe: cache the failure
                            // against the current key, but KEEP the flag set
                            // (no retry).
                            try {
                                prefs.edit()
                                    .putBoolean(KEY_PROBE_RESULT, false)
                                    .putString(KEY_PROBE_KEY, key)
                                    .commit()
                            } catch (t: Throwable) {
                                // Best effort; never propagate.
                            }
                        }
                    }
                    ProbeDecision.UseCached -> {
                        supported = cachedResult == true
                        reason = "cached"
                        ShaderSupport.enabled = supported
                        if (supported) postEnabledChanged()
                    }
                    ProbeDecision.ProbeNow -> {
                        // Crash guard FIRST: if we die during render, the next
                        // process sees the flag and refuses to retry. If the
                        // guard cannot be armed, do NOT render unguarded — fail safe.
                        val guardArmed = try {
                            prefs.edit()
                                .putBoolean(KEY_PROBE_RUNNING_FLAG, true)
                                .putString(KEY_PROBE_RUNNING_KEY, key)
                                .commit()
                        } catch (t: Throwable) {
                            false
                        }
                        if (!guardArmed) throw IllegalStateException("crash guard could not be armed")
                        try {
                            val outcome = renderProbeWithTimeout()
                            supported = outcome.supported
                            reason = outcome.reason
                        } catch (t: Throwable) {
                            supported = false
                            reason = "exception"
                        } finally {
                            try {
                                val edit = prefs.edit()
                                    .putBoolean(KEY_PROBE_RUNNING_FLAG, false)
                                    .remove(KEY_PROBE_RUNNING_KEY)
                                if (reason != "timeout") {
                                    // Never cache a timeout: the unsupported
                                    // result applies to this process only.
                                    edit.putBoolean(KEY_PROBE_RESULT, supported)
                                        .putString(KEY_PROBE_KEY, key)
                                }
                                edit.commit()
                            } catch (t: Throwable) {
                                // Preferences are best-effort here; never propagate.
                            }
                        }
                        ShaderSupport.enabled = supported
                        if (supported) postEnabledChanged()
                    }
                }
            } else {
                // Skip entirely: touch nothing, render nothing.
                supported = false
                reason = "api"
            }
        } catch (t: Throwable) {
            supported = false
            reason = "exception"
            ShaderSupport.enabled = false
            // Best effort: do not leave the crash guard armed on a path that
            // never rendered anything — but keep it armed if it was already
            // set when this process started (fail-safe, no retry).
            if (!crashFlagSeen) {
                try {
                    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean(KEY_PROBE_RUNNING_FLAG, false)
                        .remove(KEY_PROBE_RUNNING_KEY)
                        .commit()
                } catch (inner: Throwable) {
                    // Ignore: nothing more we can do.
                }
            }
        }
        Log.i(LOG_TAG, probeLogLine(sdkInt, manufacturer, model, supported, reason))
    }

    /** Posts ONE `ShaderSupport.onEnabledChanged?.invoke(true)` to the main thread; failures swallowed. */
    private fun postEnabledChanged() {
        try {
            Handler(Looper.getMainLooper()).post { ShaderSupport.onEnabledChanged?.invoke(true) }
        } catch (ignored: Throwable) {
            // Callback delivery must never bring the app down.
        }
    }

    /**
     * `Build.FINGERPRINT:versionCode` (longVersionCode on API 28+).
     * getPackageInfo failures throw into the exception path.
     */
    private fun currentKey(context: Context): String {
        val fingerprint = Build.FINGERPRINT.orEmpty()
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionCode = if (Build.VERSION.SDK_INT >= 28) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        return cacheKey(fingerprint, versionCode)
    }

    /**
     * Runs [renderProbe] on a short-lived daemon worker thread and waits at
     * most [TIMEOUT_MS] for it. [HardwareRenderer] render calls are
     * synchronous and cannot be interrupted, so a driver that hangs inside
     * them would otherwise block the probe thread forever; after the deadline
     * the worker is abandoned (it dies with the process) and the probe reports
     * a timeout. The abandoned worker never writes SharedPreferences, never
     * logs and never touches [ShaderSupport.enabled], so the probe outcome —
     * prefs and the single log line — is decided exactly once by the caller.
     */
    private fun renderProbeWithTimeout(): ProbeOutcome {
        val holder = AtomicReference<ProbeOutcome?>()
        Thread({
            holder.set(
                try {
                    renderProbe()
                } catch (t: Throwable) {
                    ProbeOutcome(false, "exception")
                }
            )
        }, "agsl-probe-render").apply { isDaemon = true }.start()
        // Join is bounded; a hung worker returns control after the deadline.
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        while (holder.get() == null && SystemClock.uptimeMillis() < deadline) {
            Thread.sleep(10)
        }
        return holder.get() ?: ProbeOutcome(false, "timeout")
    }

    /**
     * Renders the ink shader at strength 0 (centre must be opaque black), then at strength 1 (>= 2 distinct alpha bytes required); ONE shared deadline. Runs on the probe worker thread; throws on failure (caller maps to "exception").
     */
    private fun renderProbe(): ProbeOutcome {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        val first = renderPass(PROBE_STRENGTH, deadline) ?: return ProbeOutcome(false, "timeout")
        val firstCheck = readCentrePixel(first)
        if (!firstCheck.supported) return firstCheck
        val second = renderPass(GRAIN_CHECK_STRENGTH, deadline) ?: return ProbeOutcome(false, "timeout")
        return if (ProbeGrainCheck.hasGrain(second)) {
            ProbeOutcome(true, "render ok")
        } else {
            ProbeOutcome(false, "no grain")
        }
    }

    /**
     * Renders one 16x16 pass at [strength] and returns the decoded frame, or
     * null when the shared [deadline] expired before an image arrived.
     * All GL/renderer resources are released before returning.
     */
    private fun renderPass(strength: Float, deadline: Long): ProbeGrainCheck.Frame? {
        val shader = RuntimeShader(ShaderSources.INK_GRAIN).apply {
            setFloatUniform(UNIFORM_SEED, PROBE_SEED)
            setFloatUniform(UNIFORM_STRENGTH, strength)
            setFloatUniform(
                UNIFORM_COLOR,
                Color.red(PROBE_COLOR) / 255f,
                Color.green(PROBE_COLOR) / 255f,
                Color.blue(PROBE_COLOR) / 255f,
                Color.alpha(PROBE_COLOR) / 255f
            )
        }
        val paint = Paint().apply { this.shader = shader }
        val imageReader = ImageReader.newInstance(PROBE_SIZE, PROBE_SIZE, PixelFormat.RGBA_8888, 2)
        val renderer = HardwareRenderer()
        var image: Image? = null
        try {
            val node = RenderNode("agsl-probe")
            node.setPosition(0, 0, PROBE_SIZE, PROBE_SIZE)
            val canvas = node.beginRecording()
            canvas.drawRect(0f, 0f, PROBE_SIZE.toFloat(), PROBE_SIZE.toFloat(), paint)
            node.endRecording()
            renderer.setContentRoot(node)
            renderer.setSurface(imageReader.surface)
            renderer.start()
            renderer.createRenderRequest().syncAndDraw()

            while (image == null && SystemClock.uptimeMillis() < deadline) {
                image = imageReader.acquireLatestImage()
                if (image == null) Thread.sleep(10)
            }
            val img = image ?: return null
            val plane = img.planes[0]
            val buffer = plane.buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            return ProbeGrainCheck.Frame(bytes, plane.rowStride, plane.pixelStride, PROBE_SIZE)
        } finally {
            try {
                image?.close()
            } catch (t: Throwable) {
                // Ignore cleanup failures.
            }
            try {
                renderer.stop()
            } catch (t: Throwable) {
                // Ignore cleanup failures.
            }
            try {
                renderer.destroy()
            } catch (t: Throwable) {
                // Ignore cleanup failures.
            }
            try {
                imageReader.close()
            } catch (t: Throwable) {
                // Ignore cleanup failures.
            }
        }
    }

    /**
     * Checks pixel (8,8) of the strength-0 frame: the ink shader always outputs
     * opaque black, so the centre must match black within [ColorMatch]
     * tolerance (8/255 per channel).
     */
    private fun readCentrePixel(frame: ProbeGrainCheck.Frame): ProbeOutcome {
        val offset = CENTER_INDEX * frame.rowStride + CENTER_INDEX * frame.pixelStride
        val expected = floatArrayOf(0f, 0f, 0f, 1f)
        val actual = rgba8888ToFloats(frame.bytes, offset)
        return if (ColorMatch.matches(actual, expected)) {
            ProbeOutcome(true, "render ok")
        } else {
            ProbeOutcome(false, "render mismatch")
        }
    }
}
