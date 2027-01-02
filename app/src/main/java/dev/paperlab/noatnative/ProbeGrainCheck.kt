package dev.paperlab.noatnative

/**
 * Pure, JVM-testable pieces of the probe's strength-1.0 grain check.
 *
 * No Android types: the probe renders the ink shader into an RGBA_8888
 * 16x16 image and asks [hasGrain] whether at least two DISTINCT alpha
 * bytes appear across the image. A device whose shader pipeline silently
 * drops the RuntimeShader (or renders flat colour) fails this check and is
 * reported unsupported with reason "no grain".
 */
object ProbeGrainCheck {

    /** Decoded RGBA_8888 frame: raw bytes plus plane strides and edge length. */
    data class Frame(val bytes: ByteArray, val rowStride: Int, val pixelStride: Int, val size: Int)

    /** Edge length of the probe image (centre pixel is read back). */
    const val PROBE_SIZE: Int = 16

    /** Minimum number of distinct alpha bytes the grain render must contain. */
    const val MIN_DISTINCT_ALPHAS: Int = 2

    /**
     * Decodes the RGBA_8888 pixel at [offset] of [bytes] into four 0..1
     * floats (r, g, b, a). Out-of-bounds ranges yield a sentinel array of
     * negative channels, which can never match a real render under
     * ColorMatch tolerance — the probe then fails instead of crashing.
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
     * Counts distinct alpha byte values across a [Frame]. Offsets that fall
     * outside [bytes] are skipped, so a truncated frame yields a low count
     * (and therefore "no grain") instead of an exception.
     */
    fun distinctAlphaCount(frame: Frame): Int {
        val seen = BooleanArray(256)
        var count = 0
        for (row in 0 until frame.size) {
            for (col in 0 until frame.size) {
                val offset = row * frame.rowStride + col * frame.pixelStride + 3
                if (offset < 3 || offset >= frame.bytes.size) continue
                val alpha = frame.bytes[offset].toInt() and 0xFF
                if (!seen[alpha]) {
                    seen[alpha] = true
                    count++
                }
            }
        }
        return count
    }

    /** True when the grain render produced at least [MIN_DISTINCT_ALPHAS] distinct alpha bytes. */
    fun hasGrain(frame: Frame): Boolean = distinctAlphaCount(frame) >= MIN_DISTINCT_ALPHAS
}
