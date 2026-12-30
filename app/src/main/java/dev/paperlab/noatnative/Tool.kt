package dev.paperlab.noatnative

/**
 * The active page tool. The toolbar button cycles Pen -> Eraser -> Text ->
 * Math -> Pen and shows the current tool name (active background when not Pen).
 * Pure Kotlin.
 */
enum class Tool {
    PEN,
    ERASER,
    TEXT,
    MATH;

    /** The next tool in the cycle: Pen -> Eraser -> Text -> Math -> Pen. */
    fun next(): Tool = when (this) {
        PEN -> ERASER
        ERASER -> TEXT
        TEXT -> MATH
        MATH -> PEN
    }
}