package dev.paperlab.noatnative

import android.app.Activity
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.text.TextPaint
import android.util.Log
import android.view.Window
import android.view.inputmethod.InputMethodManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import dev.paperlab.noatnative.math.MathEngine
import dev.paperlab.noatnative.math.MathLayout
import dev.paperlab.noatnative.math.MathTemplate
import dev.paperlab.noatnative.math.insertSnippetPureWithRange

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
 * Selection (copy & paste support): an open draft supports tap-to-place-caret,
 * drag-to-select (via `DraftSelectionGesture` fed by the touch controller),
 * long-press word selection, select-all and plain-text cut/copy/paste through
 * `TextClipboard` (clipboard failures are swallowed, never thrown). MATH
 * sessions select the LaTeX source; the copied text is the source itself.
 * The selection is drawn by the canvas draft path (`DraftState`); [onSelectionChanged]
 * fires after every draft push so the host can refresh the action row.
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
    private val mathEngine: MathEngine,
    private val renderer: StrokeRenderer,
    private val canvas: InkCanvasView,
    private val ensureLineVisible: (Int, Float) -> Unit,
    private val onPageChanged: () -> Unit,
    private val onEditingChanged: () -> Unit = {}
) {
    /**
     * One open edit session. [isNew] when the item does not exist yet;
     * [original] is the committed item being edited (null for new). [kind] is
     * the item's kind (TEXT or MATH) — the editor opens with the item's own
     * kind. [draft] is re-created (with a fresh retained layout) on every
     * text change.
     */
    class EditSession(
        val isNew: Boolean,
        val x: Float,
        val lineIndex: Int,
        val kind: ItemKind,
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

    /** The open edit session; extensions in TextEditSelection use it. */
    internal val editingSession: EditSession?
        get() = session

    /** The shared typed-text paint (extensions measure with it). */
    internal val typedPaint: TextPaint
        get() = engine.paint

    /** The ruled line of the open edit (keyboard-aware panning), or null. */
    val editingLineIndex: Int?
        get() = session?.lineIndex

    /** The kind of the open edit (TEXT or MATH), or null when no session is open. */
    val editingKind: ItemKind?
        get() = session?.kind

    /**
     * Fired after every draft push (text change, selection move, session
     * open/close). The host refreshes the selection action row from it.
     */
    var onSelectionChanged: () -> Unit = {}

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
     * x/lineIndex). [kind] is the item's kind: the editor opens with the item's
     * own kind (TEXT edits text, MATH edits LaTeX source). Loads its text into
     * the input, focuses it, shows the IME and asks the host to make the line
     * visible — for math, panning keeps the whole formula box visible.
     * The caller must commit any previously open session first.
     */
    fun beginEdit(isNew: Boolean, x: Float, lineIndex: Int, kind: ItemKind, original: TextItem?) {
        val text = original?.text ?: ""
        val draft = laidOutItem(text, x, lineIndex, kind)
        session = EditSession(isNew, x, lineIndex, kind, original, draft)
        inputView.removeTextChangedListener(watcher)
        selectionMuted = true
        inputView.setText(text)
        // Editing existing text places the cursor at the end.
        inputView.setSelection(text.length)
        selectionMuted = false
        inputView.addTextChangedListener(watcher)
        inputView.requestFocus()
        showIme()
        // Math panning keeps the whole formula box visible: pan the baseline
        // far enough up that the box top (baseline - height) stays in view.
        ensureLineVisible(lineIndex, if (kind == ItemKind.MATH) draft.mathLayout?.height ?: 0f else 0f)
        inputView.setMaxChars(if (kind == ItemKind.MATH) MAX_MATH_CHARS else MAX_TEXT_CHARS)
        // Structural backspace only applies to MATH sessions: delete an empty
        // "{}" slot in one backspace when the caret is between the braces.
        inputView.onStructuralBackspace = { t, c ->
            if (kind == ItemKind.MATH) backspaceEmptySlot(t, c) else null
        }
        pushDraft()
        onEditingChanged()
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

    /** Re-lays out the draft once per text change (retained lines / formula box, no bitmaps). */
    private fun onDraftTextChanged() {
        val s = session ?: return
        val text = inputView.text?.toString() ?: ""
        s.draft = laidOutItem(text, s.x, s.lineIndex, s.kind)
        pushDraft()
        Log.d("NoatInput", "text len=${text.length} caret=${caretIndex} kind=${s.kind}")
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
        inputView.onStructuralBackspace = null
        hideIme()
        val action = textCommitAction(s.isNew, s.original?.text, text)
        // The draft is gone with the session: never leave it uncommitted and
        // visible, whatever the decision is.
        pushDraft()
        when (action) {
            TextCommitAction.NONE -> {}
            TextCommitAction.ADD -> renderer.addText(laidOutItem(text, s.x, s.lineIndex, s.kind))
            TextCommitAction.REPLACE ->
                renderer.replaceText(s.original!!, laidOutItem(text, s.x, s.lineIndex, s.kind))
            TextCommitAction.ERASE -> renderer.eraseBatch(emptyList(), listOf(s.original!!))
        }
        if (action != TextCommitAction.NONE) {
            onPageChanged()
        }
        // The session closed: tell the host (e.g. to hide the math helper row).
        onEditingChanged()
    }

    /**
     * TEXT / MATH tool tap on the sheet: edit the topmost item on the tapped
     * ruled line (any kind, opened with its own kind's editor) that is on the
     * same side of the margin line as the tap; otherwise start a NEW item of
     * the ACTIVE tool's kind on the tapped line. New math items always start
     * at [TEXT_START_X_PT] (body), new text items follow [newTextX]. Any open
     * edit is committed first; tapping the item being edited keeps the
     * session open.
     */
    fun handleTextTap(x: Float, y: Float, tool: Tool) {
        val target = textTapTarget(renderer.textItems, x, y)
        if (isEditing && hiddenOriginal === target) return
        commitIfOpen()
        if (target != null) {
            beginEdit(isNew = false, x = target.x, lineIndex = target.lineIndex, kind = target.kind, original = target)
        } else {
            val kind = if (tool == Tool.MATH) ItemKind.MATH else ItemKind.TEXT
            val startX = if (tool == Tool.MATH) TEXT_START_X_PT else newTextX(x)
            beginEdit(isNew = true, x = startX, lineIndex = lineIndexForTap(y), kind = kind, original = null)
        }
    }

    /** TEXT / MATH tool tap off the sheet: ends an open edit (commits it), nothing else. */
    fun handleTextTapOffSheet() {
        commitIfOpen()
    }

    /**
     * Inserts [template] at the caret of the input proxy and leaves the caret
     * [MathTemplate.cursorBack] characters back from the end of the inserted
     * text (inside the first braces for brace templates). The open session's
     * draft is re-laid out by the text watcher, giving a live math preview.
     * No-op when no session is open.
     */
    fun insertTemplate(template: MathTemplate) {
        insertSnippet(template.insertText, template.cursorBack)
    }

    /**
     * Inserts [insertText] at the caret of the input proxy and leaves the
     * caret [cursorBack] characters back from the end of the inserted text.
     * With a selection ([selectionStart] != [selectionEnd]), the selection is
     * wrapped into the first `{}` slot of [insertText] if one exists.
     * The open session's draft is re-laid out by the text watcher. No-op when
     * no session is open. Used by palette buttons (LaTeX snippets) and the
     * TEXT Unicode row (Unicode characters).
     */
    fun insertSnippet(insertText: String, cursorBack: Int) {
        val s = session ?: return
        val editable = inputView.text
        val res = insertSnippetPureWithRange(
            editable.toString(),
            caretIndex,
            inputView.selectionStart,
            inputView.selectionEnd,
            insertText,
            cursorBack
        )
        editable.replace(res.replaceStart, res.replaceEnd, res.insertedText)
        inputView.setSelection(res.newPos)
    }

    /** The current selection bounds, normalized; null when the input carries none. */
    internal fun selectionBounds(): Pair<Int, Int>? {
        val a = inputView.selectionStart
        val b = inputView.selectionEnd
        if (a < 0 || b < 0) return null
        return minOf(a, b) to maxOf(a, b)
    }

    /** Pushes the current draft state to the canvas and redraws it. */
    private fun pushDraft() {
        canvas.draft = if (isEditing) {
            val bounds = selectionBounds()
            DraftState(
                draftItem!!,
                caretIndex,
                hiddenOriginal,
                selectionStart = bounds?.first ?: caretIndex,
                selectionEnd = bounds?.second ?: caretIndex
            )
        } else {
            null
        }
        canvas.invalidate()
        onSelectionChanged()
    }

    /**
     * Height above the baseline of the item being edited (the math formula
     * box's height; 0 for text). Used by the host to pan the whole formula
     * box above the keyboard. Pure read of the draft state.
     */
    val editingMathHeight: Float
        get() =
            if (session?.draft?.kind == ItemKind.MATH) session?.draft?.mathLayout?.height ?: 0f else 0f

    /**
     * Builds an item with its retained layout computed once: wrapped lines
     * for text ([TextLayoutEngine]), the typeset formula box for math
     * ([MathEngine]) — or a fallback box with real bounds when the engine is
     * not ready or the source is invalid, in which case the item draws as its
     * plain source text but stays tappable and erasable.
     */
    private fun laidOutItem(text: String, x: Float, lineIndex: Int, kind: ItemKind): TextItem {
        val item = TextItem(text, x, lineIndex, kind)
        when (kind) {
            ItemKind.TEXT -> item.layout = engine.computeLayout(text, x, lineIndex)
            ItemKind.MATH -> {
                try {
                    item.mathLayout = mathEngine.layout(text) ?: fallbackMathLayout(text)
                } catch (t: Throwable) {
                    Log.d("NoatInput", "math layout failed for kind=MATH text='$text'", t)
                    item.mathLayout = fallbackMathLayout(text)
                }
            }
        }
        return item
    }

    /**
     * Synthetic fallback box for math source that cannot be typeset: width
     * measured with the text paint, height [TEXT_SIZE_PT], depth
     * [BASELINE_LIFT_PT], [isFallback] = true.
     */
    private fun fallbackMathLayout(text: String): MathLayout =
        MathLayout(engine.paint.measureText(text), TEXT_SIZE_PT, BASELINE_LIFT_PT, isFallback = true)
}

/**
 * Structural backspace for an empty LaTeX slot: when the caret is between "{" and "}"
 * of an empty slot (char before is '{', char after is '}'), delete both braces in one
 * step. Returns the new text and the new caret offset (left of where the braces were),
 * or null when no empty slot is at the caret. Pure: no Android types.
 */
fun backspaceEmptySlot(text: String, caret: Int): Pair<String, Int>? {
    if (caret <= 0 || caret >= text.length) return null
    if (text[caret - 1] != '{' || text[caret] != '}') return null
    return text.replaceRange(caret - 1, caret + 1, "") to (caret - 1)
}

