package dev.paperlab.noatnative

import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for the pure text commit-decision rules ([textCommitAction]). */
public class TextCommitTest {

    @Test
    public fun newBlankCommitsNothing() {
        assertEquals(TextCommitAction.NONE, textCommitAction(true, null, ""))
        assertEquals(TextCommitAction.NONE, textCommitAction(true, null, "   "))
        assertEquals(TextCommitAction.NONE, textCommitAction(true, null, "\t\n "))
    }

    @Test
    public fun newWithTextAdds() {
        assertEquals(TextCommitAction.ADD, textCommitAction(true, null, "hi"))
        assertEquals(TextCommitAction.ADD, textCommitAction(true, null, "a"))
    }

    @Test
    public fun editUnchangedCommitsNothingAndIsNotDirty() {
        assertEquals(TextCommitAction.NONE, textCommitAction(false, "hello", "hello"))
        assertEquals(TextCommitAction.NONE, textCommitAction(false, "", ""))
    }

    @Test
    public fun editChangedReplaces() {
        assertEquals(TextCommitAction.REPLACE, textCommitAction(false, "hello", "hello!"))
        assertEquals(TextCommitAction.REPLACE, textCommitAction(false, "hello", "world"))
        // A changed whitespace-only edit is still "changed", but blank wins:
        // an existing item edited down to whitespace is erased, not replaced.
        assertEquals(TextCommitAction.ERASE, textCommitAction(false, "x", " "))
    }

    @Test
    public fun editBlankErases() {
        assertEquals(TextCommitAction.ERASE, textCommitAction(false, "hello", ""))
        assertEquals(TextCommitAction.ERASE, textCommitAction(false, "hello", "   "))
        assertEquals(TextCommitAction.ERASE, textCommitAction(false, "hello", "\n"))
    }

    @Test
    public fun editWithNullOriginalTreatedAsEmpty() {
        // Defensive: an edit session without an original behaves like "" -> "x".
        assertEquals(TextCommitAction.REPLACE, textCommitAction(false, null, "x"))
        // "" -> "" is unchanged: nothing happens, the page stays clean.
        assertEquals(TextCommitAction.NONE, textCommitAction(false, null, ""))
    }
}