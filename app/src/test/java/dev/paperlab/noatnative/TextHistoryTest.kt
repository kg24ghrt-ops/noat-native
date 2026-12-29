package dev.paperlab.noatnative

import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the single linear history over strokes AND text
 * ([StrokeStore]): add/replace/erase text, undo/redo interleaved with
 * strokes, revision/dirty rules, redo clearing. Stroke-only behavior is
 * covered by [StrokeStoreTest] / [StrokeStoreSaveTest], which stay untouched.
 */
public class TextHistoryTest {

    private fun stroke(pointCountRaw: Int): FinishedStrokeGeometry {
        // Geometry values are not asserted here (android RectF/PointF are stubs
        // on the JVM unit-test classpath), so identify strokes by pointCountRaw.
        return FinishedStrokeGeometry(
            0xFF000000.toInt(), 2f, RectF(), emptyList(), pointCountRaw, pointCountRaw
        )
    }

    private fun textItem(text: String): TextItem = TextItem(text, 10f, 5)

    @Test
    public fun addTextThenUndoRemovesItAndRedoRestoresIt() {
        val store = StrokeStore()
        val item = textItem("hello")
        store.addText(item)
        assertEquals(listOf("hello"), store.texts.map { it.text })
        assertTrue(store.canUndo)

        val undone = store.undoPage()
        assertTrue(undone.strokes.isEmpty())
        assertEquals(listOf("hello"), undone.texts.map { it.text })
        assertSame(item, undone.texts[0])
        assertTrue(store.texts.isEmpty())
        assertTrue(store.canRedo)

        val redone = store.redoPage()
        assertSame(item, redone.texts[0])
        assertEquals(listOf("hello"), store.texts.map { it.text })
        assertFalse(store.canRedo)
    }

    @Test
    public fun replaceTextSwapsAtSamePositionAndUndoes() {
        val store = StrokeStore()
        val a = textItem("a")
        val b = textItem("b")
        val c = textItem("c")
        store.addText(a)
        store.addText(b)

        assertTrue(store.replaceText(b, c))
        assertEquals(listOf("a", "c"), store.texts.map { it.text })

        // Undo puts b back at b's original position (index 1).
        val undone = store.undoPage()
        assertEquals(listOf("a", "b"), store.texts.map { it.text })
        assertSame(b, undone.texts[0])
        assertSame(b, store.texts[1])

        // Redo swaps c back in at the same position.
        val redone = store.redoPage()
        assertEquals(listOf("a", "c"), store.texts.map { it.text })
        assertSame(c, redone.texts[0])
    }

    @Test
    public fun replaceMissingItemTouchesNoHistory() {
        val store = StrokeStore()
        store.addText(textItem("a"))
        store.markSaved()
        assertFalse(store.isDirty)

        assertFalse(store.replaceText(textItem("gone"), textItem("x")))
        assertEquals(listOf("a"), store.texts.map { it.text })
        assertFalse(store.isDirty)
        // Undo still reverses the genuine add.
        assertEquals(listOf("a"), store.undoPage().texts.map { it.text })
    }

    @Test
    public fun eraseBatchWithStrokesAndTextsIsOneUndoableAction() {
        val store = StrokeStore()
        val s1 = stroke(1)
        val s2 = stroke(2)
        val t1 = textItem("t1")
        store.add(s1)
        store.addText(t1)
        store.add(s2)

        // One eraser drag hits stroke s2 and text t1.
        store.eraseBatch(listOf(s2), listOf(t1))
        assertEquals(listOf(1), store.all.map { it.pointCountRaw })
        assertTrue(store.texts.isEmpty())

        // ONE undo restores both, at their original positions.
        val undone = store.undoPage()
        assertEquals(listOf(2), undone.strokes.map { it.pointCountRaw })
        assertEquals(listOf("t1"), undone.texts.map { it.text })
        assertEquals(listOf(1, 2), store.all.map { it.pointCountRaw })
        assertEquals(listOf("t1"), store.texts.map { it.text })

        // ONE redo removes both again.
        val redone = store.redoPage()
        assertEquals(listOf(2), redone.strokes.map { it.pointCountRaw })
        assertEquals(listOf("t1"), redone.texts.map { it.text })
        assertEquals(listOf(1), store.all.map { it.pointCountRaw })
        assertTrue(store.texts.isEmpty())
    }

    @Test
    public fun eraseTextOnlyUsesOneAction() {
        val store = StrokeStore()
        val t1 = textItem("one")
        val t2 = textItem("two")
        store.addText(t1)
        store.addText(t2)

        store.eraseBatch(emptyList(), listOf(t1))
        assertEquals(listOf("two"), store.texts.map { it.text })

        val undone = store.undoPage()
        assertTrue(undone.strokes.isEmpty())
        assertEquals(listOf("one"), undone.texts.map { it.text })
        assertEquals(listOf("one", "two"), store.texts.map { it.text })
    }

    @Test
    public fun emptyEraseBatchTouchesNoHistory() {
        val store = StrokeStore()
        store.addText(textItem("a"))
        store.markSaved()

        store.eraseBatch(emptyList(), emptyList())
        store.eraseBatch(emptyList(), listOf(textItem("not in store")))
        assertFalse(store.isDirty)
        assertTrue(store.canUndo)
        assertEquals(listOf("a"), store.undoPage().texts.map { it.text })
    }

    @Test
    public fun interleavedStrokesAndTextsUndoInExactReverseOrder() {
        val store = StrokeStore()
        val s1 = stroke(1)
        val t1 = textItem("t1")
        val s2 = stroke(2)
        val t2 = textItem("t2")
        store.add(s1)
        store.addText(t1)
        store.add(s2)
        store.addText(t2)

        // Undo in exact reverse: t2, s2, t1, s1.
        assertEquals(listOf("t2"), store.undoPage().texts.map { it.text })
        assertEquals(listOf(2), store.undoPage().strokes.map { it.pointCountRaw })
        assertEquals(listOf("t1"), store.undoPage().texts.map { it.text })
        assertEquals(listOf(1), store.undoPage().strokes.map { it.pointCountRaw })
        assertTrue(store.all.isEmpty())
        assertTrue(store.texts.isEmpty())
        assertFalse(store.canUndo)

        // Redo in exact order: s1, t1, s2, t2.
        assertEquals(listOf(1), store.redoPage().strokes.map { it.pointCountRaw })
        assertEquals(listOf("t1"), store.redoPage().texts.map { it.text })
        assertEquals(listOf(2), store.redoPage().strokes.map { it.pointCountRaw })
        assertEquals(listOf("t2"), store.redoPage().texts.map { it.text })
        assertEquals(listOf(1, 2), store.all.map { it.pointCountRaw })
        assertEquals(listOf("t1", "t2"), store.texts.map { it.text })
    }

    @Test
    public fun textActionsMarkDirtyAndBumpRevision() {
        val store = StrokeStore()
        store.markSaved()
        val rev0 = store.revision
        assertFalse(store.isDirty)

        store.addText(textItem("a"))
        assertEquals(rev0 + 1, store.revision)
        assertTrue(store.isDirty)

        store.replaceText(store.texts[0], textItem("b"))
        assertEquals(rev0 + 2, store.revision)

        store.markSaved()
        assertFalse(store.isDirty)

        store.eraseBatch(emptyList(), listOf(store.texts[0]))
        assertEquals(rev0 + 3, store.revision)
        assertTrue(store.isDirty)
    }

    @Test
    public fun newTextActionClearsRedoStack() {
        val store = StrokeStore()
        store.addText(textItem("a"))
        store.addText(textItem("b"))
        store.undoPage() // removes b
        assertTrue(store.canRedo)

        store.addText(textItem("c")) // new action clears redo
        assertFalse(store.canRedo)
        assertEquals(listOf("a", "c"), store.texts.map { it.text })
    }

    @Test
    public fun newStrokeActionAlsoClearsRedoStack() {
        val store = StrokeStore()
        store.addText(textItem("a"))
        store.undoPage() // removes a
        assertTrue(store.canRedo)

        store.add(stroke(1)) // a stroke action clears the text redo too
        assertFalse(store.canRedo)
    }

    @Test
    public fun clearRemovesTextsAndHistory() {
        val store = StrokeStore()
        store.add(stroke(1))
        store.addText(textItem("a"))
        store.undoPage()
        assertTrue(store.canRedo)

        store.clear()
        assertTrue(store.all.isEmpty())
        assertTrue(store.texts.isEmpty())
        assertFalse(store.canUndo)
        assertFalse(store.canRedo)
    }

    @Test
    public fun replaceWithLoadsTextsWithoutHistoryAndMarksSaved() {
        val store = StrokeStore()
        store.addText(textItem("a"))
        assertTrue(store.canUndo)

        val loaded = listOf(textItem("x"), textItem("y"))
        store.replaceWith(emptyList(), loaded)
        assertEquals(listOf("x", "y"), store.texts.map { it.text })
        assertFalse(store.canUndo)
        assertFalse(store.canRedo)
        assertFalse(store.isDirty)

        // Normal history still works after a load.
        store.addText(textItem("z"))
        assertTrue(store.canUndo)
        assertEquals(listOf("z"), store.undoPage().texts.map { it.text })
    }

    @Test
    public fun undoWithNothingToUndoDoesNotMarkDirty() {
        val store = StrokeStore()
        store.markSaved()
        store.undoPage()
        assertFalse(store.isDirty)
        store.redoPage()
        assertFalse(store.isDirty)
    }

    @Test
    public fun undoTextMarksDirty() {
        val store = StrokeStore()
        store.addText(textItem("a"))
        store.markSaved()
        assertFalse(store.isDirty)

        store.undoPage()
        assertTrue(store.isDirty)
    }

    @Test
    public fun redoTextMarksDirty() {
        val store = StrokeStore()
        store.addText(textItem("a"))
        store.undoPage()
        store.markSaved()
        assertFalse(store.isDirty)

        store.redoPage()
        assertTrue(store.isDirty)
    }
}