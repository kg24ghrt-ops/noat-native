package dev.paperlab.noatnative

/**
 * The active page tool. The toolbar button cycles Pen -> Eraser -> Text ->
 * Pen and shows the current tool name (active background when not Pen).
 * Pure Kotlin.
 */
enum class Tool {
    PEN,
    ERASER,
    TEXT;

    /** The next tool in the cycle: Pen -> Eraser -> Text -> Pen. */
    fun next(): Tool = when (this) {
        PEN -> ERASER
        ERASER -> TEXT
        TEXT -> PEN
    }
}