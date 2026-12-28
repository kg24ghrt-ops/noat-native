package dev.paperlab.noatnative

import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for [StrokeStore] revision-based dirty tracking and saving semantics. */
public class StrokeStoreSaveTest {

    private fun stroke(pointCountRaw: Int): FinishedStrokeGeometry {
        // Geometry values are not asserted here (android RectF/PointF are stubs
        // on the JVM unit-test classpath and read back as defaults), so pass
        // dummy retained geometry and identify strokes by pointCountRaw.
        return FinishedStrokeGeometry(
            0xFF000000.toInt(), 2f, RectF(), emptyList(), pointCountRaw, pointCountRaw
        )
    }

    @Test
    public fun revisionBumpsOnEveryMutation() {
        val store = StrokeStore()
        val s = stroke(1)

        store.markSaved()
        assertEquals(0L, store.revision)

        store.add(s)
        assertEquals(1L, store.revision)
        assertTrue(store.isDirty)

        store.erase(listOf(store.all[0]))
        assertEquals(2L, store.revision)

        store.undo()
        assertEquals(3L, store.revision)

        store.redo()
        assertEquals(4L, store.revision)

        store.clear()
        assertEquals(5L, store.revision)
    }

    @Test
    public fun noopUndoAndRedoDoNotBumpRevision() {
        val store = StrokeStore()
        store.markSaved()
        assertEquals(0L, store.revision)

        store.undo()
        assertEquals(0L, store.revision)
        assertFalse(store.isDirty)

        store.redo()
        assertEquals(0L, store.revision)
        assertFalse(store.isDirty)
    }

    @Test
    public fun emptyEraseDoesNotBumpRevision() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.markSaved()
        assertEquals(1L, store.revision)
        assertFalse(store.isDirty)

        store.erase(emptyList())
        assertEquals(1L, store.revision)
        assertFalse(store.isDirty)
    }

    @Test
    public fun loadSetsCleanAndSavedRevisionEqualsRevision() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.add(stroke(2))
        assertTrue(store.isDirty)

        store.replaceWith(listOf(stroke(3), stroke(4)))
        // replaceWith (load) does not bump revision; savedRevision catches up,
        // so the loaded page is clean.
        assertFalse(store.isDirty)
    }

    @Test
    public fun editAfterLoadMarksDirtyAgain() {
        val store = StrokeStore()
        store.replaceWith(listOf(stroke(1)))
        assertFalse(store.isDirty)

        store.add(stroke(2))
        assertTrue(store.isDirty)
    }

    @Test
    public fun markSavedIfRevisionWithCurrentRevisionMarksClean() {
        val store = StrokeStore()
        store.add(stroke(1))
        val rev = store.revision
        assertTrue(store.isDirty)

        store.markSavedIfRevision(rev)
        assertFalse(store.isDirty)
    }

    @Test
    public fun markSavedIfRevisionWithStaleRevisionNeverLowersSavedRevision() {
        val store = StrokeStore()
        store.add(stroke(1))
        val first = store.revision // 1
        store.markSavedIfRevision(first)
        assertFalse(store.isDirty)

        // A newer edit bumps revision again.
        store.add(stroke(2))
        val second = store.revision // 2
        assertTrue(store.isDirty)

        // A late completion of the older save (revision 1) must not move
        // savedRevision back to 1: the page stays dirty.
        store.markSavedIfRevision(first)
        assertTrue(store.isDirty)
    }

    @Test
    public fun markSavedIfRevisionMovesForwardToCurrentRevision() {
        val store = StrokeStore()
        store.add(stroke(1)) // revision 1
        assertTrue(store.isDirty)

        store.markSavedIfRevision(store.revision) // capture rev 1 -> clean
        assertFalse(store.isDirty)

        store.add(stroke(2)) // revision 2 -> dirty again
        assertTrue(store.isDirty)

        store.markSavedIfRevision(store.revision) // capture rev 2 -> clean
        assertFalse(store.isDirty)
    }
}
