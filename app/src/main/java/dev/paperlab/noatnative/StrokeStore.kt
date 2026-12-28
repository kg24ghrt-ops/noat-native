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
 *
 * Every mutation bumps [revision]. [isDirty] is `revision != savedRevision`.
 * [replaceWith] (load) does not bump [revision]; it resets [savedRevision]
 * so a loaded page is considered clean.
 */
class StrokeStore {
    private val strokes = mutableListOf<FinishedStrokeGeometry>()

    private val undoStack = mutableListOf<HistoryAction>()
    private val redoStack = mutableListOf<HistoryAction>()

    /** Monotonically increasing revision, incremented on every mutation
     *  ([add], [erase], [undo], [redo], [clear]). Loading via [replaceWith]
     *  does not bump it; it resets [savedRevision] instead. Publicly readable,
     *  privately settable -- bump it through [markDirty]. */
    var revision: Long = 0L
        private set

    /** The revision of the last successful save (or load). [isDirty] is
     *  `revision != savedRevision`. A completed save may only move it forward
     *  (to the revision of the snapshot it wrote), never backwards. */
    private var savedRevision = 0L

    /** True when the stroke list has changed since the last save. */
    val isDirty: Boolean
        get() = revision != savedRevision

    /** Bumps the revision: the page now differs from what was last saved. */
    fun markDirty() {
        revision++
    }

    /** Marks the page as saved at the current revision (no pending changes). */
    fun markSaved() {
        savedRevision = revision
    }

    /**
     * Marks the page as saved at [capturedRevision], but only if that revision
     * is not older than the last saved one. A late completion of an older save
     * can never move [savedRevision] backwards, so an edit made while a save
     * was in flight leaves the page dirty. A failed write must not call this.
     */
    fun markSavedIfRevision(capturedRevision: Long) {
        savedRevision = maxOf(savedRevision, capturedRevision)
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
        markDirty()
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
        if (changed.isNotEmpty()) markDirty()
        return changed
    }

    /** Removes all strokes and empties both stacks. */
    fun clear() {
        strokes.clear()
        undoStack.clear()
        redoStack.clear()
        markDirty()
    }

    /**
     * Replaces all strokes with [strokes], without adding history entries.
     * Used when loading a saved page. Marks the page as saved: sets
     * [savedRevision] = [revision] so [isDirty] is false. Does not bump
     * [revision].
     */
    fun replaceWith(strokes: List<FinishedStrokeGeometry>) {
        this.strokes.clear()
        this.strokes.addAll(strokes)
        undoStack.clear()
        redoStack.clear()
        markSaved()
    }
}
