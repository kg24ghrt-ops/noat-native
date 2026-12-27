package dev.paperlab.noatnative

/**
 * Holds finished strokes as retained geometry (one [Path] each), built once
 * at commit time. No bitmap baking.
 *
 * History:
 * - [undo] removes the last finished stroke and pushes it onto the redo stack.
 *   If the most recent change was an eraser drag, [undo] restores that whole
 *   removed set instead, in its original relative order.
 * - [redo] restores the most recent undone batch, in its original relative order.
 * - Starting/committing a new stroke ([add]) clears the redo stack and any
 *   pending erased batch.
 * - [clear] empties both stacks.
 * - [eraseBatch] removes a set of strokes as one undoable unit.
 */
class StrokeStore {
    private val strokes = mutableListOf<FinishedStrokeGeometry>()

    /** Undoable batches: the strokes removed by [undo], in storage order. */
    private val redoStack = mutableListOf<List<FinishedStrokeGeometry>>()

    /**
     * Strokes removed by the most recent eraser drag, in removal order.
     * [undo] restores this whole set before any regular undo.
     */
    private var erasedBatch: List<FinishedStrokeGeometry>? = null

    fun add(stroke: FinishedStrokeGeometry) {
        // Starting/committing a new stroke clears the redo stack.
        clearRedo()
        strokes.add(stroke)
    }

    /** The retained strokes. Returns the live list (no copy per frame). */
    val all: List<FinishedStrokeGeometry>
        get() = strokes

    /** True when [undo] would remove or restore a stroke. */
    val canUndo: Boolean
        get() = strokes.isNotEmpty() || erasedBatch != null

    /** True when [redo] would restore a batch. */
    val canRedo: Boolean
        get() = redoStack.isNotEmpty()

    /**
     * Reverses the most recent change: if an eraser drag removed strokes
     * ([erasedBatch]), restores that whole set in its original relative order.
     * Otherwise removes the last finished stroke and pushes it onto the redo
     * stack as a single-stroke batch.
     *
     * Returns the changed strokes (removed by a regular undo, restored by an
     * eraser undo), or empty when there is nothing to undo.
     */
    fun undo(): List<FinishedStrokeGeometry> {
        erasedBatch?.let { batch ->
            erasedBatch = null
            strokes.addAll(batch) // original relative order
            return batch
        }
        if (strokes.isEmpty()) return emptyList()
        val stroke = strokes.removeAt(strokes.size - 1)
        redoStack.add(listOf(stroke))
        return listOf(stroke)
    }

    /**
     * Restores the most recent undone batch, in its original relative order,
     * and returns the restored strokes. Empty when there is nothing to redo.
     */
    fun redo(): List<FinishedStrokeGeometry> {
        if (redoStack.isEmpty()) return emptyList()
        val batch = redoStack.removeAt(redoStack.size - 1)
        strokes.addAll(batch)
        return batch
    }

    /** Starting/committing a new stroke clears the redo stack. */
    fun clearRedo() {
        redoStack.clear()
        erasedBatch = null
    }

    /** Removes all strokes and empties both stacks. */
    fun clear() {
        strokes.clear()
        redoStack.clear()
        erasedBatch = null
    }

    /**
     * Removes [strokesToErase] (which must be present in [all], in storage
     * order) as one undoable batch and marks it so that one [undo] restores
     * the whole set in its original relative order. Returns the strokes that
     * were actually removed. Skips strokes already gone (e.g. hit twice
     * during one drag).
     */
    fun eraseBatch(strokesToErase: List<FinishedStrokeGeometry>): List<FinishedStrokeGeometry> {
        // A new change invalidates any older redo candidates.
        clearRedo()
        val removed = mutableListOf<FinishedStrokeGeometry>()
        for (s in strokesToErase) {
            if (strokes.remove(s)) removed.add(s)
        }
        if (removed.isNotEmpty()) {
            erasedBatch = removed.toList()
        }
        return removed
    }

    /**
     * Records [removed] (already taken out of [strokes] by [eraseAt]) as the
     * current undoable eraser batch, clearing the redo stack. One [undo]
     * restores the whole set in its original relative order. No-op for an
     * empty batch.
     */
    fun recordEraseBatch(removed: List<FinishedStrokeGeometry>) {
        clearRedo()
        if (removed.isNotEmpty()) {
            erasedBatch = removed.toList()
        }
    }

    /**
     * Removes [stroke] immediately, without touching the redo stack. Used by
     * the eraser while dragging; [eraseBatch] commits the whole drag as one
     * undoable unit later. Returns true when the stroke was present.
     */
    fun removeStroke(stroke: FinishedStrokeGeometry): Boolean = strokes.remove(stroke)
}
