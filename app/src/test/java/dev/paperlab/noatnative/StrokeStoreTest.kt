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
        store.eraseBatch(listOf(store.all[0], store.all[2]))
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
}
