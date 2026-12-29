package dev.paperlab.noatnative

import android.app.Activity
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Window
import android.view.inputmethod.InputMethodManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Manages one open text edit session: the hidden [TextInputView] holding the
 * [Editable], the draft [TextItem] drawn by the canvas (never in the store,
 * never in history), and the idempotent commit ([commitIfOpen]).
 *
 * The commit decision is the pure [textCommitAction]; applying it goes
 * through the [StrokeRenderer] as ONE history action (add text / replace text
 * / erase text), so text shares the single linear history with strokes. A
 * NONE decision (new+blank, edit+unchanged) touches no history and does not
 * dirty the page. The draft is laid out once per change with
 * [TextLayoutEngine] — no bitmap caches.
 *
 * Commit happens on: tap elsewhere, tool change, any toolbar action,
 * onStop/onPause before the page snapshot, and when the IME inset drops to 0
 * while editing (the host detects that and calls [commitIfOpen]). The session
 * is never left uncommitted and invisible: teardown happens before the store
 * is touched, and every path funnels into [commitIfOpen].
 *
 * The controller also owns the TEXT-tool tap targeting (topmost-first, 6 pt
 * expansion; otherwise a new clamped item) and pushes the draft state to the
 * canvas. IME: shown/hidden through the window insets controller
 * ([WindowCompat.getInsetsController]), with [InputMethodManager] as the
 * fallback; [ensureLineVisible] (supplied by the host) pans the transform so
 * the edited line stays visible above the keyboard. Selection moves without
 * a text change re-push the draft (the caret follows) via
 * [TextInputView.onSelectionChangedListener], guarded against loops and the
 * no-session case.
 */
class TextEditController(
    private val context: Context,
    private val engine: TextLayoutEngine,
    private val renderer: StrokeRenderer,
    private val canvas: InkCanvasView,
    private val ensureLineVisible: (Int) -> Unit,
    private val onPageChanged: () -> Unit
) {
    /**
     * One open edit session. [isNew] when the item does not exist yet;
     * [original] is the committed item being edited (null for new). [draft]
     * is re-created (with a fresh retained layout) on every text change.
     */
    class EditSession(
        val isNew: Boolean,
        val x: Float,
        val lineIndex: Int,
        val original: TextItem?,
        var draft: TextItem
    )

    /** The hidden input holder; the host adds it to the view tree. */
    val inputView = TextInputView(context).apply {
        onSelectionChangedListener = { onSelectionMoved() }
    }

    private val imm =
        context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    /** The activity window for the insets controller; null without an Activity. */
    private val window: Window? = (context as? Activity)?.window

    private var session: EditSession? = null

    /** True while the controller itself moves the selection (loop guard). */
    private var selectionMuted = false

    /** True while an edit session is open. */
    val isEditing: Boolean
        get() = session != null

    /** The draft item to draw, or null when no edit is open. */
    val draftItem: TextItem?
        get() = session?.draft

    /** The committed item hidden while its draft is shown (null for new). */
    val hiddenOriginal: TextItem?
        get() = session?.original

    /** The ruled line of the open edit (keyboard-aware panning), or null. */
    val editingLineIndex: Int?
        get() = session?.lineIndex

    private val watcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            onDraftTextChanged()
        }
    }

    /**
     * Starts an edit session. [original] null = a NEW item at
     * (x, lineIndex); otherwise an edit of the committed [original] (same
     * x/lineIndex). Loads its text into the input, focuses it, shows the IME
     * and asks the host to make the line visible. The caller must commit any
     * previously open session first.
     */
    fun beginEdit(isNew: Boolean, x: Float, lineIndex: Int, original: TextItem?) {
        val text = original?.text ?: ""
        val draft = laidOutItem(text, x, lineIndex)
        session = EditSession(isNew, x, lineIndex, original, draft)
        inputView.removeTextChangedListener(watcher)
        selectionMuted = true
        inputView.setText(text)
        // Editing existing text places the cursor at the end.
        inputView.setSelection(text.length)
        selectionMuted = false
        inputView.addTextChangedListener(watcher)
        inputView.requestFocus()
        showIme()
        ensureLineVisible(lineIndex)
        pushDraft()
    }

    /**
     * Selection moved without a text change: re-push the draft so the caret
     * follows. Guarded against the controller's own setText/setSelection
     * (loop guard) and against the no-session case.
     */
    private fun onSelectionMoved() {
        if (selectionMuted || !isEditing) return
        pushDraft()
    }

    /**
     * Shows the keyboard: preferred path is the window insets controller,
     * posted so the view is attached and laid out when the request lands;
     * the [InputMethodManager] call is the fallback (and the pre-API-30
     * path, where the insets controller cannot drive the IME).
     */
    private fun showIme() {
        window?.let { WindowCompat.getInsetsController(it, inputView) }
            ?.let { controller ->
                inputView.post { controller.show(WindowInsetsCompat.Type.ime()) }
            }
        imm.showSoftInput(inputView, InputMethodManager.SHOW_IMPLICIT)
    }

    /** Hides the keyboard through the same insets controller (IME manager fallback). */
    private fun hideIme() {
        window?.let { WindowCompat.getInsetsController(it, inputView) }
            ?.let { it.hide(WindowInsetsCompat.Type.ime()) }
        imm.hideSoftInputFromWindow(inputView.windowToken, 0)
    }

    /** Re-lays out the draft once per text change (retained lines, no bitmaps). */
    private fun onDraftTextChanged() {
        val s = session ?: return
        val text = inputView.text?.toString() ?: ""
        s.draft = laidOutItem(text, s.x, s.lineIndex)
        pushDraft()
    }

    /** The current caret offset (the input's selectionEnd). */
    val caretIndex: Int
        get() = inputView.selectionEnd.coerceAtLeast(0)

    /**
     * Commits the open edit session, if any. Idempotent: a second call does
     * nothing. Decides with [textCommitAction], tears the session down
     * (hides the IME, clears the draft) and applies ADD / REPLACE / ERASE to
     * the store as one history action. Never leaves a draft uncommitted and
     * invisible.
     */
    fun commitIfOpen() {
        val s = session ?: return
        val text = inputView.text?.toString() ?: ""
        // Tear down first: the draft must never stay visible uncommitted.
        session = null
        selectionMuted = true
        inputView.removeTextChangedListener(watcher)
        inputView.setText("")
        selectionMuted = false
        hideIme()
        val action = textCommitAction(s.isNew, s.original?.text, text)
        // The draft is gone with the session: never leave it uncommitted and
        // visible, whatever the decision is.
        pushDraft()
        when (action) {
            TextCommitAction.NONE -> {}
            TextCommitAction.ADD -> renderer.addText(laidOutItem(text, s.x, s.lineIndex))
            TextCommitAction.REPLACE ->
                renderer.replaceText(s.original!!, laidOutItem(text, s.x, s.lineIndex))
            TextCommitAction.ERASE -> renderer.eraseBatch(emptyList(), listOf(s.original!!))
        }
        if (action != TextCommitAction.NONE) {
            onPageChanged()
        }
    }

    /**
     * TEXT-tool tap on the sheet: edit the topmost item on the tapped ruled
     * line that is on the same side of the margin line as the tap (margin
     * strip `x < MARGIN_X_PT` vs body `x >= MARGIN_X_PT`); otherwise start a
     * NEW item at (`newTextX(x)`, the rule below the tap). Any open edit is
     * committed first; tapping the item being edited keeps the session open.
     */
    fun handleTextTap(x: Float, y: Float) {
        val target = textTapTarget(renderer.textItems, x, y)
        if (isEditing && hiddenOriginal === target) return
        commitIfOpen()
        if (target != null) {
            beginEdit(isNew = false, x = target.x, lineIndex = target.lineIndex, original = target)
        } else {
            beginEdit(isNew = true, x = newTextX(x), lineIndex = lineIndexForTap(y), original = null)
        }
    }

    /** TEXT-tool tap off the sheet: ends an open edit (commits it), nothing else. */
    fun handleTextTapOffSheet() {
        commitIfOpen()
    }

    /** Pushes the current draft state to the canvas and redraws it. */
    private fun pushDraft() {
        canvas.draft = if (isEditing) {
            DraftState(draftItem!!, caretIndex, hiddenOriginal)
        } else {
            null
        }
        canvas.invalidate()
    }

    /** Builds a text item with its wrapped-line layout computed once. */
    private fun laidOutItem(text: String, x: Float, lineIndex: Int): TextItem {
        val item = TextItem(text, x, lineIndex)
        item.layout = engine.computeLayout(text, x, lineIndex)
        return item
    }
}
