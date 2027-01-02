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
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicReference

/**
 * On-device AGSL self-test, run once per process in the background.
 *
 * Contract (implemented here):
 *
 * - [start] is called once from [NoatApplication.onCreate]; it returns
 *   immediately and does all work on a single daemon background thread
 *   ("agsl-probe"). The UI thread is never blocked and never waits for the
 *   probe; nothing is decided on the main thread. [start] never throws.
 * - Skip entirely when SDK < 33 ([ProbeDecision.MIN_API_FOR_AGSL]): shaders
 *   stay disabled, no crash guard is touched, nothing is rendered.
 * - Crash guard: the SharedPreferences flag [KEY_PROBE_RUNNING_FLAG] is
 *   written with `commit()` BEFORE the probe renders anything and cleared
 *   with `commit()` AFTER it finishes (in a finally block). If the flag is
 *   still set when the app starts, the previous process died during probing:
 *   AGSL is marked unsupported (reason [ProbeDecision.PROBE_CRASHED_REASON]),
 *   the result is cached against the current key, the flag is NOT cleared
 *   (the probe is NOT retried), and nothing is rendered.
 * - The probe renders [ShaderSources.INK_GRAIN] with `u_strength = 0f` (so
 *   the output equals `u_color` exactly) and `u_color` set as a half4 for
 *   the opaque colour #3FA7D6, into a 16x16 [android.graphics.ImageReader]
 *   (RGBA_8888) through a RenderNode + HardwareRenderer, reads back the
 *   centre pixel (pixel 8,8) and compares it to the expected colour with
 *   [ColorMatch] (8/255 per-channel tolerance).
 * - The whole probe gives up after [TIMEOUT_MS] (2 s): timeout counts as
 *   unsupported with reason "timeout". The render runs on a short-lived
 *   daemon worker thread joined with [TIMEOUT_MS] (the HardwareRenderer render
 *   call is synchronous and unbounded), and the readback polls
 *   acquireLatestImage with a small sleep in a loop also bounded by
 *   [TIMEOUT_MS]. An abandoned worker never touches SharedPreferences, logs
 *   or [ShaderSupport.enabled], so the decision stays exactly-once.
 * - The result is cached in SharedPreferences keyed by [cacheKey]
 *   (`Build.FINGERPRINT + ":" + versionCode`, longVersionCode on API 28+,
 *   versionCode otherwise); a cache hit with the same key skips the render
 *   entirely (reason "cached").
 * - Exactly ONE log line is emitted per process (all branches log it,
 *   including the cached, the api-skip and the crash-guard paths):
 *   `Log.i("NoatAGSL", "sdk=.. device=<manufacturer> <model> result=.. reason=..")`.
 * - On a supported result the probe sets [ShaderSupport.enabled] = true;
 *   anything else leaves it false (plain paints).
 * - Any Throwable anywhere in the render path yields result=unsupported,
 *   reason="exception"; the crash guard is still cleared and the result
 *   still cached (in the finally block). Nothing propagates to the caller
 *   of [start].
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

    /** Edge length of the probe image (centre pixel is read back). */
    private const val PROBE_SIZE: Int = 16

    /** Centre pixel read back and compared. */
    private const val CENTER_INDEX: Int = 8

    /** Distinctive opaque colour the probe paints; centre pixel must match it. */
    private const val PROBE_COLOR: Int = 0xFF3FA7D6.toInt()

    /** Constant seed/strength uniforms; strength 0 makes output == u_color. */
    private const val PROBE_SEED: Float = 1337f
    private const val PROBE_STRENGTH: Float = 0f

    /** Uniform names in [ShaderSources.INK_GRAIN]. */
    private const val UNIFORM_COLOR = "u_color"
    private const val UNIFORM_SEED = "u_seed"
    private const val UNIFORM_STRENGTH = "u_strength"

    /** Result of a single render attempt. */
    private data class ProbeOutcome(val supported: Boolean, val reason: String)

    /** `Build.FINGERPRINT + ":" + versionCode` — pure given its inputs. */
    fun cacheKey(fingerprint: String, versionCode: Long): String = "$fingerprint:$versionCode"

    /**
     * Decodes the RGBA_8888 pixel at [offset] of [bytes] into four 0..1
     * floats (r, g, b, a). Out-of-bounds ranges yield a sentinel array of
     * negative channels, which can never match a real render under
     * [ColorMatch] tolerance — the probe then fails instead of crashing.
     * Pure; split out for JVM unit tests.
     */
    fun rgba8888ToFloats(bytes: ByteArray, offset: Int): FloatArray {
        if (offset < 0 || offset + 4 > bytes.size) return floatArrayOf(-1f, -1f, -1f, -1f)
        return floatArrayOf(
            (bytes[offset].toInt() and 0xFF) / 255f,
            (bytes[offset + 1].toInt() and 0xFF) / 255f,
            (bytes[offset + 2].toInt() and 0xFF) / 255f,
            (bytes[offset + 3].toInt() and 0xFF) / 255f
        )
    }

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
        // Tracks a stale crash flag observed this process; the exception
        // path must NOT clear it (the fail-safe stays armed).
        var crashFlagSeen = false
        try {
            if (sdkInt >= ProbeDecision.MIN_API_FOR_AGSL) {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val key = currentKey(context)
                val crashFlag = prefs.getBoolean(KEY_PROBE_RUNNING_FLAG, false)
                crashFlagSeen = crashFlag
                val cachedResult = if (prefs.contains(KEY_PROBE_RESULT)) {
                    prefs.getBoolean(KEY_PROBE_RESULT, false)
                } else {
                    null
                }
                val cachedKey = prefs.getString(KEY_PROBE_KEY, null)
                when (val decision = ProbeDecision.decide(sdkInt, cachedResult, cachedKey, key, crashFlag)) {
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
                    }
                    ProbeDecision.ProbeNow -> {
                        // Crash guard FIRST: if we die during render, the next
                        // process sees the flag and refuses to retry. If the
                        // guard cannot be armed, do NOT render unguarded — fail safe.
                        val guardArmed = try {
                            prefs.edit().putBoolean(KEY_PROBE_RUNNING_FLAG, true).commit()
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
                                prefs.edit()
                                    .putBoolean(KEY_PROBE_RUNNING_FLAG, false)
                                    .putBoolean(KEY_PROBE_RESULT, supported)
                                    .putString(KEY_PROBE_KEY, key)
                                    .commit()
                            } catch (t: Throwable) {
                                // Preferences are best-effort here; never propagate.
                            }
                        }
                        ShaderSupport.enabled = supported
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
                        .edit().putBoolean(KEY_PROBE_RUNNING_FLAG, false).commit()
                } catch (inner: Throwable) {
                    // Ignore: nothing more we can do.
                }
            }
        }
        Log.i(LOG_TAG, probeLogLine(sdkInt, manufacturer, model, supported, reason))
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
     * Renders the ink-grain shader (strength 0, so output == u_color) into a
     * 16x16 RGBA_8888 ImageReader via RenderNode + HardwareRenderer and reads
     * the centre pixel. Throws on any failure; the caller maps it to
     * reason="exception".
     */
    private fun renderProbe(): ProbeOutcome {
        val shader = RuntimeShader(ShaderSources.INK_GRAIN).apply {
            setFloatUniform(UNIFORM_SEED, PROBE_SEED)
            setFloatUniform(UNIFORM_STRENGTH, PROBE_STRENGTH)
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

            val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
            while (image == null && SystemClock.uptimeMillis() < deadline) {
                image = imageReader.acquireLatestImage()
                if (image == null) Thread.sleep(10)
            }
            val img = image ?: return ProbeOutcome(false, "timeout")
            return readCentrePixel(img)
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

    /** Reads pixel (8,8) from [image] and compares it to [PROBE_COLOR]. */
    private fun readCentrePixel(image: Image): ProbeOutcome {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val offset = CENTER_INDEX * plane.rowStride + CENTER_INDEX * plane.pixelStride
        val expected = floatArrayOf(
            Color.red(PROBE_COLOR) / 255f,
            Color.green(PROBE_COLOR) / 255f,
            Color.blue(PROBE_COLOR) / 255f,
            Color.alpha(PROBE_COLOR) / 255f
        )
        val actual = rgba8888ToFloats(bytes, offset)
        return if (ColorMatch.matches(actual, expected)) {
            ProbeOutcome(true, "render ok")
        } else {
            ProbeOutcome(false, "render mismatch")
        }
    }
}
