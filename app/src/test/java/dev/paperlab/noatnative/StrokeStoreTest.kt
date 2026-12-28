package dev.paperlab.noatnative

import android.graphics.Path
import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [StrokeStore] undo / redo / erase history. */
public class StrokeStoreTest {

    private fun stroke(pointCountRaw: Int): FinishedStrokeGeometry {
        // Geometry values are not asserted here (android RectF/PointF are stubs
        // on the JVM unit-test classpath and read back as defaults), so pass
        // dummy retained geometry and identify strokes by pointCountRaw.
        return FinishedStrokeGeometry(
            Path(), 0xFF000000.toInt(), 2f,
            RectF(), emptyList(), pointCountRaw, pointCountRaw
        )
    }

    private fun raw(s: FinishedStrokeGeometry): Int = s.pointCountRaw

    @Test
    public fun undoRemovesLastStrokeAndRedoRestoresIt() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))
        store.add(stroke(3))

        assertEquals(3, store.all.size)
        assertTrue(store.canUndo)

        val undone = store.undo()
        assertEquals(1, undone.size)
        assertEquals(3, raw(undone[0]))
        assertEquals(2, store.all.size)
        assertTrue(store.canRedo)

        val redone = store.redo()
        assertEquals(1, redone.size)
        assertEquals(3, raw(redone[0]))
        assertEquals(3, store.all.size)
        assertFalse(store.canRedo)
    }

    @Test
    public fun undoOrderIsLastInFirstOut() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))
        store.add(stroke(3))

        val first = raw(store.undo()[0])
        val second = raw(store.undo()[0])
        assertEquals(3, first)
        assertEquals(2, second)
    }

    @Test
    public fun newStrokeClearsRedoStack() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))
        store.undo() // removes 2
        assertTrue(store.canRedo)

        store.add(stroke(3)) // new stroke clears redo
        assertFalse(store.canRedo)
        assertEquals(2, store.all.size)
    }

    @Test
    public fun eraseThenUndoRestoresWholeSetInOriginalOrder() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))
        store.add(stroke(3))

        // Erase the first and third strokes (simulating one drag).
        store.erase(listOf(store.all[0], store.all[2]))
        assertEquals(1, store.all.size)
        assertEquals(2, raw(store.all[0]))
        assertTrue(store.canUndo)

        val restored = store.undo()
        assertEquals(2, restored.size)
        // Original relative order: 1 then 3.
        assertEquals(1, raw(restored[0]))
        assertEquals(3, raw(restored[1]))
        assertEquals(3, store.all.size)
    }

    @Test
    public fun clearResetsHistory() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))
        store.undo()
        assertTrue(store.canRedo)

        store.clear()
        assertEquals(0, store.all.size)
        assertFalse(store.canUndo)
        assertFalse(store.canRedo)
    }

    @Test
    public fun cannotUndoOrRedoWhenEmpty() {
        val store = StrokeStore()
        assertFalse(store.canUndo)
        assertFalse(store.canRedo)
        assertTrue(store.undo().isEmpty())
        assertTrue(store.redo().isEmpty())
    }

    @Test
    public fun eraseThenUndoThenUndoRemovesLastDrawnStroke() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))
        store.add(stroke(3))

        // Erase stroke 2 (middle).
        store.erase(listOf(store.all[1]))
        assertEquals(listOf(1, 3), store.all.map { it.pointCountRaw })
        assertTrue(store.canUndo)

        // Undo restores stroke 2 at its original index.
        val restored = store.undo()
        assertEquals(listOf(2), restored.map { it.pointCountRaw })
        assertEquals(listOf(1, 2, 3), store.all.map { it.pointCountRaw })

        // Next undo removes the genuinely last-drawn stroke (3), not stroke 2.
        val undone = store.undo()
        assertEquals(listOf(3), undone.map { it.pointCountRaw })
        assertEquals(listOf(1, 2), store.all.map { it.pointCountRaw })
    }

    @Test
    public fun twoEraseDragsUndoSeparatelyInReverseOrder() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))
        store.add(stroke(3))
        store.add(stroke(4))

        // First erase drag: erase stroke 2.
        store.erase(listOf(store.all[1]))
        assertEquals(listOf(1, 3, 4), store.all.map { it.pointCountRaw })

        // Second erase drag: erase stroke 4 (now at index 2).
        store.erase(listOf(store.all[2]))
        assertEquals(listOf(1, 3), store.all.map { it.pointCountRaw })

        // Undo second erase first (restores 4 at its original position).
        val undone1 = store.undo()
        assertEquals(listOf(4), undone1.map { it.pointCountRaw })
        assertEquals(listOf(1, 3, 4), store.all.map { it.pointCountRaw })

        // Undo first erase (restores 2 at its original position).
        val undone2 = store.undo()
        assertEquals(listOf(2), undone2.map { it.pointCountRaw })
        assertEquals(listOf(1, 2, 3, 4), store.all.map { it.pointCountRaw })
    }

    @Test
    public fun eraseCanBeRedone() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))

        store.erase(listOf(store.all[1]))
        assertEquals(listOf(1), store.all.map { it.pointCountRaw })
        assertTrue(store.canUndo)
        assertFalse(store.canRedo)

        store.undo()
        assertEquals(listOf(1, 2), store.all.map { it.pointCountRaw })
        assertTrue(store.canRedo)

        store.redo()
        assertEquals(listOf(1), store.all.map { it.pointCountRaw })
        assertFalse(store.canRedo)
    }

    @Test
    public fun emptyEraseLeavesHistoryUnchanged() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))

        store.erase(emptyList())

        assertEquals(listOf(1, 2), store.all.map { it.pointCountRaw })
        assertTrue(store.canUndo)
        assertFalse(store.canRedo)

        // Undo still works normally on the most recent stroke.
        val undone = store.undo()
        assertEquals(listOf(2), undone.map { it.pointCountRaw })
    }

    @Test
    public fun drawingAfterEraseKeepsEraseUndoable() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))

        // Erase stroke 1.
        store.erase(listOf(store.all[0]))
        assertEquals(listOf(2), store.all.map { it.pointCountRaw })
        assertTrue(store.canUndo)

        // Draw a new stroke.
        store.add(stroke(3))
        assertEquals(listOf(2, 3), store.all.map { it.pointCountRaw })
        assertTrue(store.canUndo)

        // Undo twice: first removes the new stroke (3), then restores erased stroke (1).
        val firstUndo = store.undo()
        assertEquals(listOf(3), firstUndo.map { it.pointCountRaw })
        assertEquals(listOf(2), store.all.map { it.pointCountRaw })

        val secondUndo = store.undo()
        assertEquals(listOf(1), secondUndo.map { it.pointCountRaw })
        assertEquals(listOf(1, 2), store.all.map { it.pointCountRaw })
    }

    @Test
    public fun cancelledTouchPreservesRedo() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))

        // Undo stroke 2 → redo stack holds [Add(2)].
        store.undo()
        assertEquals(listOf(1), store.all.map { it.pointCountRaw })
        assertTrue(store.canRedo)

        // A cancelled touch begins a stroke but never commits it, so no
        // clearRedo happens and redo is preserved.
        store.redo()
        assertEquals(listOf(1, 2), store.all.map { it.pointCountRaw })
        assertFalse(store.canRedo)
    }

    @Test
    public fun eraseIgnoresStrokeNoLongerPresent() {
        val store = StrokeStore()
        val a = stroke(1)
        val b = stroke(2)
        val gone = stroke(9) // never added to the store
        store.add(a)
        store.add(b)

        // Erase a mix of a present stroke and one that is no longer present.
        store.erase(listOf(a, gone))
        assertEquals(listOf(2), store.all.map { it.pointCountRaw })
        assertTrue(store.canUndo)

        // The Erase action must hold only valid indices (never -1).
        val restored = store.undo()
        assertEquals(listOf(1), restored.map { it.pointCountRaw })
        assertEquals(listOf(1, 2), store.all.map { it.pointCountRaw })
        // Undoing an erase makes it redoable.
        assertTrue(store.canRedo)
    }

    @Test
    public fun eraseOnlyMissingStrokesTouchesNoHistory() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))

        // Erasing strokes that are not in the store must not touch history.
        store.erase(listOf(stroke(9), stroke(8)))

        assertEquals(listOf(1, 2), store.all.map { it.pointCountRaw })
        // Undo still removes the last-added stroke (2): no spurious Erase
        // action was pushed by erasing missing strokes.
        val undone = store.undo()
        assertEquals(listOf(2), undone.map { it.pointCountRaw })
        assertEquals(listOf(1), store.all.map { it.pointCountRaw })
        // The undone Add is redoable: erasing missing strokes added no Erase action.
        assertTrue(store.canRedo)
    }

    @Test
    public fun addMarksDirty() {
        val store = StrokeStore()
        assertFalse(store.isDirty)
        store.add(stroke(1))
        assertTrue(store.isDirty)
    }

    @Test
    public fun eraseMarksDirty() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.markSaved()
        assertFalse(store.isDirty)
        store.erase(listOf(store.all[0]))
        assertTrue(store.isDirty)
    }

    @Test
    public fun clearMarksDirty() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.markSaved()
        assertFalse(store.isDirty)
        store.clear()
        assertTrue(store.isDirty)
    }

    @Test
    public fun markSavedClearsDirty() {
        val store = StrokeStore()
        store.add(stroke(1))
        assertTrue(store.isDirty)
        store.markSaved()
        assertFalse(store.isDirty)
    }

    @Test
    public fun replaceWithLoadsStrokesWithoutHistoryAndMarksSaved() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))
        assertTrue(store.canUndo)

        store.replaceWith(listOf(stroke(3), stroke(4)))
        assertEquals(listOf(3, 4), store.all.map { it.pointCountRaw })
        // No history was added by loading.
        assertFalse(store.canUndo)
        assertFalse(store.canRedo)
        // A loaded page is considered saved.
        assertFalse(store.isDirty)

        // Normal history still works after a load.
        store.add(stroke(5))
        assertTrue(store.canUndo)
        val undone = store.undo()
        assertEquals(listOf(5), undone.map { it.pointCountRaw })
    }

    @Test
    public fun undoMarksDirty() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.markSaved()
        assertFalse(store.isDirty)

        store.undo()
        assertTrue(store.isDirty)
    }

    @Test
    public fun redoMarksDirty() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.undo()
        store.markSaved()
        assertFalse(store.isDirty)

        store.redo()
        assertTrue(store.isDirty)
    }

    @Test
    public fun undoWithNothingToUndoDoesNotMarkDirty() {
        val store = StrokeStore()
        store.markSaved()
        assertFalse(store.isDirty)

        store.undo()
        assertFalse(store.isDirty)
    }

    @Test
    public fun redoWithNothingToRedoDoesNotMarkDirty() {
        val store = StrokeStore()
        store.markSaved()
        assertFalse(store.isDirty)

        store.redo()
        assertFalse(store.isDirty)
    }
}
