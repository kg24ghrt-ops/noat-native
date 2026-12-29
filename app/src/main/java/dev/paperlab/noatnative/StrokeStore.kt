package dev.paperlab.noatnative

/**
 * What one undo/redo step changed: the affected finished strokes and text
 * items (either list may be empty). Pure of Android types.
 */
data class PageChange(
    val strokes: List<FinishedStrokeGeometry>,
    val texts: List<TextItem>
) {
    /** True when the step changed nothing. */
    val isEmpty: Boolean
        get() = strokes.isEmpty() && texts.isEmpty()

    companion object {
        /** The change of a no-op undo/redo. */
        val EMPTY = PageChange(emptyList(), emptyList())
    }
}

/**
 * The hits of one eraser drag: finished strokes and whole text items hit by
 * the drag so far. The batch is committed (or cancelled) as ONE undoable
 * unit at finger-up/cancel.
 */
data class EraseBatch(val strokes: List<FinishedStrokeGeometry>, val texts: List<TextItem>) {
    /** True when the drag hit nothing. */
    val isEmpty: Boolean
        get() = strokes.isEmpty() && texts.isEmpty()
}

/**
 * Holds finished strokes and typed text as retained geometry, built once at
 * commit time. No bitmap baking.
 *
 * History is a SINGLE linear sequence of actions over strokes AND text on
 * two stacks:
 * - [undoStack] holds actions that can be undone (most recent last).
 * - [redoStack] holds actions that can be re-done (most recent last).
 *
 * Actions:
 * - [HistoryAction.Add]: a stroke was appended to [strokes].
 * - [HistoryAction.Erase]: a set of strokes and/or text items was removed,
 *   with their original indices in storage order so they can be re-inserted
 *   at the same positions on undo (preserving z-order, "last stroke" and
 *   text stacking). One eraser drag is ONE action, even when it hits both
 *   strokes and text.
 * - [HistoryAction.AddText]: a text item was appended to [texts].
 * - [HistoryAction.ReplaceText]: a text edit replaced [old] with [new] at
 *   the same list position.
 *
 * - [add] / [addText] append, push the action, clear [redoStack].
 * - [replaceText] swaps an item in place, pushes [ReplaceText], clears
 *   [redoStack].
 * - [erase] / [eraseBatch] remove items, push one [Erase], clear
 *   [redoStack]. An empty erase touches no history at all.
 * - [undoPage] / [redoPage] pop, reverse / re-apply, and move the action
 *   between the stacks. [undo] / [redo] are stroke-only views of the same
 *   steps (kept for the stroke-only tests and callers).
 * - [clear] empties strokes, texts and both stacks.
 *
 * The page's lists ([all], [texts]) are the only source of truth; there are
 * no separate bitmap caches or shadow lists.
 *
 * Every mutation bumps [revision]. [isDirty] is `revision != savedRevision`.
 * [replaceWith] (load) does not bump [revision]; it resets [savedRevision]
 * so a loaded page is considered clean.
 */
class StrokeStore {
    private val strokes = mutableListOf<FinishedStrokeGeometry>()
    private val textItems = mutableListOf<TextItem>()

    private val undoStack = mutableListOf<HistoryAction>()
    private val redoStack = mutableListOf<HistoryAction>()

    /** Monotonically increasing revision, incremented on every mutation
     *  ([add], [addText], [replaceText], [erase], [undoPage], [redoPage],
     *  [clear]). Loading via [replaceWith] does not bump it; it resets
     *  [savedRevision] instead. Publicly readable, privately settable --
     *  bump it through [markDirty]. */
    var revision: Long = 0L
        private set

    /** The revision of the last successful save (or load). [isDirty] is
     *  `revision != savedRevision`. A completed save may only move it forward
     *  (to the revision of the snapshot it wrote), never backwards. */
    private var savedRevision = 0L

    /** True when the page (strokes or text) has changed since the last save. */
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

    /** One change to the page history (strokes and/or text). */
    sealed interface HistoryAction {
        /** A stroke was added at the end of [strokes]. */
        data class Add(val stroke: FinishedStrokeGeometry) : HistoryAction

        /**
         * A set of strokes and/or text items was erased. [strokes] / [texts]
         * are the removed items; [indices] / [textIndices] are their original
         * positions in storage order (ascending).
         */
        data class Erase(
            val strokes: List<FinishedStrokeGeometry>,
            val indices: List<Int>,
            val texts: List<TextItem> = emptyList(),
            val textIndices: List<Int> = emptyList()
        ) : HistoryAction

        /** A text item was added at the end of [texts]. */
        data class AddText(val item: TextItem) : HistoryAction

        /**
         * A text edit replaced [old] with [new]. [index] is the position
         * [old] occupied, so undo/redo restore the same position.
         */
        data class ReplaceText(val old: TextItem, val new: TextItem, val index: Int) : HistoryAction
    }

    fun add(stroke: FinishedStrokeGeometry) {
        strokes.add(stroke)
        undoStack.add(HistoryAction.Add(stroke))
        redoStack.clear()
        markDirty()
    }

    /** Appends a text item as one undoable action. */
    fun addText(item: TextItem) {
        textItems.add(item)
        undoStack.add(HistoryAction.AddText(item))
        redoStack.clear()
        markDirty()
    }

    /**
     * Replaces [old] with [new] at the same position in [texts]. Returns
     * false (and touches no history) when [old] is not in the store.
     */
    fun replaceText(old: TextItem, new: TextItem): Boolean {
        val index = textItems.indexOf(old)
        if (index < 0) return false
        textItems[index] = new
        undoStack.add(HistoryAction.ReplaceText(old, new, index))
        redoStack.clear()
        markDirty()
        return true
    }

    /** The retained strokes. Returns the live list (no copy per frame). */
    val all: List<FinishedStrokeGeometry>
        get() = strokes

    /** The retained text items. Returns the live list (no copy per frame). */
    val texts: List<TextItem>
        get() = textItems

    /** True when [undoPage] can reverse a change. */
    val canUndo: Boolean
        get() = undoStack.isNotEmpty()

    /** True when [redoPage] can re-apply a change. */
    val canRedo: Boolean
        get() = redoStack.isNotEmpty()

    /**
     * Removes [strokesToErase] from [strokes], records their original indices,
     * and pushes one [Erase] action. Does nothing (and touches no history)
     * when the set is empty. Strokes that are not in [strokes] (indexOf < 0)
     * are ignored so an [Erase] action never holds a -1 index.
     */
    fun erase(strokesToErase: List<FinishedStrokeGeometry>) {
        eraseBatch(strokesToErase, emptyList())
    }

    /**
     * Removes [strokesToErase] and [textsToErase] (whole text items) as ONE
     * undoable action, recording original indices for both. Does nothing when
     * both sets are empty or nothing is present. Items that are not in the
     * store are ignored so an [Erase] action never holds a -1 index.
     */
    fun eraseBatch(strokesToErase: List<FinishedStrokeGeometry>, textsToErase: List<TextItem>) {
        val toErase = strokesToErase.filter { strokes.indexOf(it) >= 0 }
        val toEraseTexts = textsToErase.filter { textItems.indexOf(it) >= 0 }
        if (toErase.isEmpty() && toEraseTexts.isEmpty()) return
        val indices = toErase.map { strokes.indexOf(it) }
        for (s in toErase) {
            strokes.remove(s)
        }
        val textIndices = toEraseTexts.map { textItems.indexOf(it) }
        for (t in toEraseTexts) {
            textItems.remove(t)
        }
        undoStack.add(HistoryAction.Erase(toErase, indices, toEraseTexts, textIndices))
        redoStack.clear()
        markDirty()
    }

    /**
     * Reverses the most recent change (strokes and/or text) and returns what
     * it changed. The action is pushed onto [redoStack].
     */
    fun undoPage(): PageChange {
        if (undoStack.isEmpty()) return PageChange.EMPTY
        val action = undoStack.removeAt(undoStack.size - 1)
        val change = when (action) {
            is HistoryAction.Add -> {
                strokes.remove(action.stroke)
                PageChange(listOf(action.stroke), emptyList())
            }
            is HistoryAction.Erase -> {
                val indexed = action.indices.zip(action.strokes).sortedBy { it.first }
                for ((index, stroke) in indexed) {
                    strokes.add(index, stroke)
                }
                val textIndexed = action.textIndices.zip(action.texts).sortedBy { it.first }
                for ((index, item) in textIndexed) {
                    textItems.add(index.coerceIn(0, textItems.size), item)
                }
                PageChange(action.strokes, action.texts)
            }
            is HistoryAction.AddText -> {
                textItems.remove(action.item)
                PageChange(emptyList(), listOf(action.item))
            }
            is HistoryAction.ReplaceText -> {
                textItems.remove(action.new)
                textItems.add(action.index.coerceIn(0, textItems.size), action.old)
                PageChange(emptyList(), listOf(action.old))
            }
        }
        redoStack.add(action)
        markDirty()
        return change
    }

    /**
     * Re-applies the most recent undone change (strokes and/or text). The
     * action is pushed back onto [undoStack].
     */
    fun redoPage(): PageChange {
        if (redoStack.isEmpty()) return PageChange.EMPTY
        val action = redoStack.removeAt(redoStack.size - 1)
        val change = when (action) {
            is HistoryAction.Add -> {
                strokes.add(action.stroke)
                PageChange(listOf(action.stroke), emptyList())
            }
            is HistoryAction.Erase -> {
                val removed = mutableListOf<FinishedStrokeGeometry>()
                for (s in action.strokes) {
                    if (strokes.remove(s)) removed.add(s)
                }
                val removedTexts = mutableListOf<TextItem>()
                for (t in action.texts) {
                    if (textItems.remove(t)) removedTexts.add(t)
                }
                PageChange(removed, removedTexts)
            }
            is HistoryAction.AddText -> {
                textItems.add(action.item)
                PageChange(emptyList(), listOf(action.item))
            }
            is HistoryAction.ReplaceText -> {
                textItems.remove(action.old)
                textItems.add(action.index.coerceIn(0, textItems.size), action.new)
                PageChange(emptyList(), listOf(action.new))
            }
        }
        undoStack.add(action)
        if (!change.isEmpty) markDirty()
        return change
    }

    /** Stroke-only view of [undoPage] (kept for stroke-only callers/tests). */
    fun undo(): List<FinishedStrokeGeometry> = undoPage().strokes

    /** Stroke-only view of [redoPage] (kept for stroke-only callers/tests). */
    fun redo(): List<FinishedStrokeGeometry> = redoPage().strokes

    /** Removes all strokes, all text and empties both stacks. */
    fun clear() {
        strokes.clear()
        textItems.clear()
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
        replaceWith(strokes, emptyList())
    }

    /** [replaceWith] for strokes plus typed text items (page load). */
    fun replaceWith(strokes: List<FinishedStrokeGeometry>, texts: List<TextItem>) {
        this.strokes.clear()
        this.strokes.addAll(strokes)
        textItems.clear()
        textItems.addAll(texts)
        undoStack.clear()
        redoStack.clear()
        markSaved()
    }
}