package dev.paperlab.noatnative

/**
 * Holds finished strokes as retained geometry (one [Path] each), built once
 * at commit time. No bitmap baking.
 *
 * History is a single linear sequence of actions on two stacks:
 * - [undoStack] holds actions that can be undone (most recent last).
 * - [redoStack] holds actions that can be re-done (most recent last).
 *
 * Actions:
 * - [HistoryAction.Add]: a stroke was appended to [strokes].
 * - [HistoryAction.Erase]: a set of strokes was removed, with their original
 *   indices in storage order so they can be re-inserted at the same
 *   positions on undo (preserving z-order and "last stroke").
 *
 * - [add] appends a stroke, pushes [Add], clears [redoStack].
 * - [erase] removes strokes, pushes one [Erase], clears [redoStack].
 *   An empty erase touches no history at all.
 * - [undo] pops [undoStack], reverses the action, pushes it onto [redoStack].
 * - [redo] pops [redoStack], re-applies the action, pushes it onto [undoStack].
 * - [clear] empties [strokes] and both stacks.
 *
 * The page's stroke list ([all]) is the only source of truth; there are no
 * separate bitmap caches or shadow lists.
 */
class StrokeStore {
    private val strokes = mutableListOf<FinishedStrokeGeometry>()

    private val undoStack = mutableListOf<HistoryAction>()
    private val redoStack = mutableListOf<HistoryAction>()

    /** True when the stroke list has changed since the last save. */
    private var dirty = false

    /** True when the stroke list has changed since the last save. */
    val isDirty: Boolean
        get() = dirty

    /** Marks the page as changed (needs saving). */
    fun markDirty() {
        dirty = true
    }

    /** Marks the page as saved (no pending changes). */
    fun markSaved() {
        dirty = false
    }

    /** One change to the stroke history. */
    sealed interface HistoryAction {
        /** A stroke was added at the end of [strokes]. */
        data class Add(val stroke: FinishedStrokeGeometry) : HistoryAction

        /**
         * A set of strokes was erased. [strokes] are the removed strokes;
         * [indices] are their original positions in storage order (ascending).
         */
        data class Erase(
            val strokes: List<FinishedStrokeGeometry>,
            val indices: List<Int>
        ) : HistoryAction
    }

    fun add(stroke: FinishedStrokeGeometry) {
        strokes.add(stroke)
        undoStack.add(HistoryAction.Add(stroke))
        redoStack.clear()
        markDirty()
    }

    /** The retained strokes. Returns the live list (no copy per frame). */
    val all: List<FinishedStrokeGeometry>
        get() = strokes

    /** True when [undo] can reverse a change. */
    val canUndo: Boolean
        get() = undoStack.isNotEmpty()

    /** True when [redo] can re-apply a change. */
    val canRedo: Boolean
        get() = redoStack.isNotEmpty()

    /**
     * Removes [strokesToErase] from [strokes], records their original indices,
     * and pushes one [Erase] action. Does nothing (and touches no history)
     * when the set is empty. Strokes that are not in [strokes] (indexOf < 0)
     * are ignored so an [Erase] action never holds a -1 index.
     */
    fun erase(strokesToErase: List<FinishedStrokeGeometry>) {
        val toErase = strokesToErase.filter { strokes.indexOf(it) >= 0 }
        if (toErase.isEmpty()) return
        val indices = toErase.map { strokes.indexOf(it) }
        for (s in toErase) {
            strokes.remove(s)
        }
        undoStack.add(HistoryAction.Erase(toErase, indices))
        redoStack.clear()
        markDirty()
    }

    /**
     * Reverses the most recent change:
     * - [Add] → removes that stroke from [strokes].
     * - [Erase] → re-inserts each stroke at its original index, in ascending
     *   order, so z-order and "last stroke" are preserved.
     *
     * The action is pushed onto [redoStack]. Returns the changed strokes, or
     * empty when there is nothing to undo.
     */
    fun undo(): List<FinishedStrokeGeometry> {
        if (undoStack.isEmpty()) return emptyList()
        val action = undoStack.removeAt(undoStack.size - 1)
        val changed = when (action) {
            is HistoryAction.Add -> {
                strokes.remove(action.stroke)
                listOf(action.stroke)
            }
            is HistoryAction.Erase -> {
                val indexed = action.indices.zip(action.strokes).sortedBy { it.first }
                for ((index, stroke) in indexed) {
                    strokes.add(index, stroke)
                }
                action.strokes
            }
        }
        redoStack.add(action)
        return changed
    }

    /**
     * Re-applies the most recent undone change:
     * - [Add] → appends the stroke again.
     * - [Erase] → removes the strokes again (by identity).
     *
     * The action is pushed back onto [undoStack]. Returns the changed strokes,
     * or empty when there is nothing to redo.
     */
    fun redo(): List<FinishedStrokeGeometry> {
        if (redoStack.isEmpty()) return emptyList()
        val action = redoStack.removeAt(redoStack.size - 1)
        val changed = when (action) {
            is HistoryAction.Add -> {
                strokes.add(action.stroke)
                listOf(action.stroke)
            }
            is HistoryAction.Erase -> {
                val removed = mutableListOf<FinishedStrokeGeometry>()
                for (s in action.strokes) {
                    if (strokes.remove(s)) removed.add(s)
                }
                removed
            }
        }
        undoStack.add(action)
        return changed
    }

    /** Removes all strokes and empties both stacks. */
    fun clear() {
        strokes.clear()
        undoStack.clear()
        redoStack.clear()
        markDirty()
    }

    /** Returns a snapshot of the current strokes (for saving). */
    fun snapshot(): List<FinishedStrokeGeometry> = strokes.toList()

    /**
     * Replaces all strokes with [strokes], without adding history entries.
     * Used when loading a saved page. Marks the page as saved.
     */
    fun replaceWith(strokes: List<FinishedStrokeGeometry>) {
        this.strokes.clear()
        this.strokes.addAll(strokes)
        undoStack.clear()
        redoStack.clear()
        markSaved()
    }
}
