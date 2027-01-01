package dev.paperlab.noatnative

import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Finger-speed -> stroke-width mapping.
 *
 * Pure Kotlin: no Android types, fully unit-testable on a plain JVM.
 *
 * Speed is measured in page units per second from consecutive captured points'
 * event timestamps. Slow movement -> wider stroke, fast movement -> thinner
 * stroke. The width multiplier lies in [MIN, MAX] ([0.6x, 1.4x] of the base
 * pen width), with the base width reached at [REF_SPEED_PS] page units/sec.
 *
 * The multiplier is exponentially smoothed so it never jitters, and the
 * per-point change is limited. The result is quantized to a byte (0..255)
 * that maps linearly to the range: byte [BASE_BYTE] (128) = base width,
 * 0 = minimum width, 255 = maximum width.
 */
object SpeedWidth {
    /** Minimum width multiplier (0.6x the base pen width). */
    const val MIN: Float = 0.6f

    /** Maximum width multiplier (1.4x the base pen width). */
    const val MAX: Float = 1.4f

    /** Byte value that maps to the base width (mid-range). */
    const val BASE_BYTE: Int = 128

    /** Speed at which the width equals the base width (page units per second). */
    const val REF_SPEED_PS: Float = 500f

    /** Exponential smoothing factor (0..1): higher = faster response. */
    const val ALPHA: Float = 0.5f

    /** Maximum change of the width multiplier between consecutive captured points. */
    const val MAX_DELTA: Float = 0.2f

    private val RANGE: Float = MAX - MIN // 0.8

    /** Target width multiplier for [speedPs]: slow -> wider, fast -> thinner. */
    fun targetMultiplier(speedPs: Float): Float =
        (MAX - (speedPs / REF_SPEED_PS) * (MAX - 1f)).coerceIn(MIN, MAX)

    /** Exponentially smooth [prev] toward [target]. */
    fun smooth(prev: Float, target: Float): Float = prev + ALPHA * (target - prev)

    /** Clamp the change from [prev] to [next] to [MAX_DELTA]. */
    fun limitChange(prev: Float, next: Float): Float =
        next.coerceIn(prev - MAX_DELTA, prev + MAX_DELTA)

    /** Width in page units for [multiplier] times the base pen width. */
    fun multiplierToWidthPt(multiplier: Float): Float =
        multiplier.coerceIn(MIN, MAX) * PEN_WIDTH_PT

    /** Quantize [multiplier] to a byte 0..255 linearly mapping to [MIN]..[MAX]. */
    fun multiplierToByte(multiplier: Float): Int {
        val m = multiplier.coerceIn(MIN, MAX)
        return ((m - MIN) / RANGE * 255f + 0.5f).roundToInt().coerceIn(0, 255)
    }

    /** Width multiplier for [byte] (0..255): [BASE_BYTE] = base width. */
    fun byteToMultiplier(byte: Int): Float =
        MIN + (byte.coerceIn(0, 255) / 255f) * RANGE

    /** Width in page units for [byte]. */
    fun byteToWidthPt(byte: Int): Float = byteToMultiplier(byte) * PEN_WIDTH_PT

    /** Half width in page units for [byte]. */
    fun byteToHalfWidthPt(byte: Int): Float = byteToWidthPt(byte) / 2f
}

/**
 * Stateful tracker: feeds captured points (page units + event timestamp) and
 * returns the width byte for each point. The first point gets the base width.
 * Duplicate timestamps (zero dt) keep the previous width.
 *
 * Pure Kotlin: no Android types.
 */
class WidthTracker {
    private var prevMult: Float = 1.0f
    private var prevX: Float? = null
    private var prevY: Float? = null
    private var prevTimeMs: Long? = null

    /** Feed one captured point and return its width byte (0..255). */
    fun add(x: Float, y: Float, eventTimeMs: Long): Int {
        val mult = when {
            prevX == null || prevTimeMs == null -> {
                // First captured point: no speed yet -> base width.
                1.0f
            }
            else -> {
                val dtMs = (eventTimeMs - prevTimeMs!!).coerceAtLeast(0L)
                val target = if (dtMs == 0L) {
                    // Duplicate timestamp: no motion information; keep width.
                    prevMult
                } else {
                    val dist = hypot(x - prevX!!, y - prevY!!)
                    val speedPs = dist / (dtMs / 1000f)
                    SpeedWidth.targetMultiplier(speedPs)
                }
                SpeedWidth.limitChange(prevMult, SpeedWidth.smooth(prevMult, target))
            }
        }
        prevX = x
        prevY = y
        prevTimeMs = eventTimeMs
        prevMult = mult
        return SpeedWidth.multiplierToByte(mult)
    }

    /** Reset for a new stroke. */
    fun reset() {
        prevMult = 1.0f
        prevX = null
        prevY = null
        prevTimeMs = null
    }

    /** Current width multiplier (base width after reset). */
    val currentMultiplier: Float
        get() = prevMult
}
