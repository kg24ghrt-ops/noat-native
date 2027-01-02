package dev.paperlab.noatnative.math

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors
import dev.paperlab.noatnative.R
import dev.paperlab.noatnative.math.solver.StepSolver
import kotlin.math.ceil

/**
 * Worked-steps dialog for a MATH item. Computes [StepSolver.solve] on the
 * calling (main) thread — inputs are tiny (a formula), so the work is
 * negligible — and renders each step as a numbered row: a short plain-English
 * description above a typeset formula drawn through [MathEngine] (no bitmaps,
 * paper-colored backing so the formula is always legible in both themes).
 *
 * Buttons: "Copy steps" copies a plain-text rendering to the clipboard,
 * "Insert answer" splices the final answer's LaTeX into the open math draft
 * at the caret (via [onInsertAnswer]), and dismiss leaves the draft alone.
 */
object MathStepsDialog {

    /** Typeset scale factor for dialog formula rows (readable without being huge). */
    internal const val SCALE: Float = 2f

    /** Vertical padding inside a formula row, pre-scale units. */
    internal const val ROW_PAD: Float = 8f

    fun show(
        context: Context,
        mathEngine: MathEngine,
        latex: String,
        onInsertAnswer: ((String) -> Unit)?
    ) {
        val solution = StepSolver.solve(latex)
        val density = context.resources.displayMetrics.density
        val padPx = (12f * density).toInt()
        val onSurface = MaterialColors.getColor(context, MaterialR.attr.colorOnSurface, Color.BLACK)
        val muted = MaterialColors.getColor(context, MaterialR.attr.colorOnSurfaceVariant, Color.GRAY)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padPx, padPx, padPx, 0)
        }

        fun addLabel(parent: LinearLayout, text: String, textColor: Int, textSizeSp: Float, bold: Boolean) {
            parent.addView(TextView(context).apply {
                this.text = text
                setTextColor(textColor)
                textSize = textSizeSp
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            })
        }

        if (solution.kind == dev.paperlab.noatnative.math.solver.Kind.UNSUPPORTED) {
            addLabel(root, solution.message.ifEmpty { context.getString(R.string.steps_unsupported) }, onSurface, 14f, false)
        } else {
            addLabel(root, context.getString(R.string.steps_input), muted, 11f, true)
            root.addView(FormulaRow(context, mathEngine, latex, padPx))
            solution.steps.forEachIndexed { index, step ->
                addLabel(root, "${index + 1}. ${step.description}", onSurface, 14f, false)
                root.addView(FormulaRow(context, mathEngine, step.latex, padPx))
            }
            addLabel(root, context.getString(R.string.steps_answer).uppercase(), onSurface, 12f, true)
            root.addView(FormulaRow(context, mathEngine, solution.resultLatex, padPx))
        }

        val scroll = ScrollView(context).apply {
            addView(root)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        }

        val plainText = buildString {
            append("input: ").append(latex).append('\n')
            solution.steps.forEachIndexed { index, step ->
                append(index + 1).append(". ").append(step.description).append(" — ").append(step.latex).append('\n')
            }
            if (solution.resultLatex.isNotEmpty()) {
                append("Answer: ").append(solution.resultLatex)
            }
        }

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.steps_title))
            .setView(scroll)
            .setPositiveButton(R.string.steps_copy) { _, _ ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.steps_title), plainText))
                android.widget.Toast.makeText(context, R.string.steps_copied, android.widget.Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> }
        if (solution.resultLatex.isNotEmpty() && onInsertAnswer != null) {
            builder.setNeutralButton(R.string.steps_insert) { _, _ -> onInsertAnswer(solution.resultLatex) }
        }
        builder.show()
    }
}

/** A single typeset formula row: [latex] typeset via [MathEngine] on a paper backing. Falls
 * back to plain source text as a label when the engine is not ready or the source is invalid. */
private class FormulaRow(
    context: Context,
    private val mathEngine: MathEngine,
    private val latex: String,
    private val padPx: Int
) : View(context) {

    private val layout: MathLayout? = mathEngine.layout(latex)
    private val fallbackPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 14f * resources.displayMetrics.density * 0.75f
    }

    init {
        background = GradientDrawable().apply {
            setColor(ContextCompat.getColor(context, R.color.paper_color))
            cornerRadius = 10f * resources.displayMetrics.density
        }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            val margin = (4f * resources.displayMetrics.density).toInt()
            setMargins(0, margin, 0, margin)
        }
    }

    private fun rowHeightPx(): Int {
        val l = layout
        if (l != null) {
            return ceil((l.height + l.depth + 2 * MathStepsDialog.ROW_PAD) * MathStepsDialog.SCALE * resources.displayMetrics.density / 1.5f).toInt()
        }
        return (fallbackPaint.textSize * 2.4f + padPx).toInt()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(View.MeasureSpec.getSize(widthMeasureSpec), rowHeightPx())
    }

    override fun onDraw(canvas: Canvas) {
        val l = layout
        if (l != null) {
            val scale = MathStepsDialog.SCALE * resources.displayMetrics.density / 1.5f
            canvas.save()
            canvas.scale(scale, scale)
            mathEngine.draw(canvas, l, padPx / scale, l.height + MathStepsDialog.ROW_PAD)
            canvas.restore()
        } else {
            val y = height / 2f - (fallbackPaint.descent() + fallbackPaint.ascent()) / 2f
            canvas.drawText(latex, padPx.toFloat(), y, fallbackPaint)
        }
    }
}
