package com.mobilestudio.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import androidx.appcompat.widget.AppCompatEditText
import com.mobilestudio.app.luau.BracketMatcher
import com.mobilestudio.app.luau.Diagnostic
import com.mobilestudio.app.luau.LuauChecker
import com.mobilestudio.app.luau.LuauFormatter
import com.mobilestudio.app.luau.LuauLexer
import com.mobilestudio.app.luau.TokenType

private class SyntaxSpan(color: Int) : ForegroundColorSpan(color)
private class DiagSpan(color: Int) : BackgroundColorSpan(color)
private class MatchSpan(color: Int) : BackgroundColorSpan(color)

/**
 * A code editing widget: monospace text, a line-number gutter, Luau syntax highlighting,
 * structural error highlighting, bracket matching and auto-indent on Enter.
 *
 * Highlighting is not applied automatically while typing; the host calls [rehighlight] (the
 * editor screen debounces it) and gets the current diagnostics back.
 */
class CodeEditText(context: Context) : AppCompatEditText(context) {
    private var palette: Palette = Palette("dark", 0xFF2D7BFF.toInt())
    private val gutterPaint = Paint()
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dividerPaint = Paint()
    private var lineStarts = IntArray(1)
    private var gutterWidth = 0
    private var gutterDigits = 0
    private var pairs: Map<Int, Int>? = null

    /** Number of spaces inserted on auto-indent. */
    var indentSpaces = 4
    var autoIndent = true

    /** Called whenever the caret or selection moves. */
    var onCaretMoved: (() -> Unit)? = null

    init {
        gravity = Gravity.TOP or Gravity.START
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        setHorizontallyScrolling(false)
        typeface = Typeface.MONOSPACE
        isVerticalScrollBarEnabled = true
        background = null
        filters = arrayOf(InputFilter { source, start, end, dest, dstart, _ ->
            if (autoIndent && end - start == 1 && source[start] == '\n') {
                val line = dest.subSequence(0, dstart).toString().substringAfterLast('\n')
                val indent = line.takeWhile { it == ' ' || it == '\t' }
                val extra = if (LuauFormatter.opensBlock(line)) " ".repeat(indentSpaces) else ""
                "\n$indent$extra"
            } else null
        })
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { rebuildLineStarts(s) }
        })
        rebuildLineStarts(text)
    }

    fun applyStyle(p: Palette, sizeSp: Int) {
        palette = p
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat())
        setTextColor(p.synText)
        setBackgroundColor(p.editorBackground)
        highlightColor = p.matchBackground
        setLinkTextColor(p.accent)
        numberPaint.typeface = Typeface.MONOSPACE
        numberPaint.textSize = textSize * 0.85f
        numberPaint.textAlign = Paint.Align.RIGHT
        gutterPaint.color = p.gutterBackground
        dividerPaint.color = p.glassBorder
        gutterDigits = 0 // force padding recalculation
        updateGutterPadding()
        invalidate()
    }

    // ------------------------------------------------------------------ line numbers

    private fun rebuildLineStarts(s: CharSequence?) {
        val t = s ?: ""
        var count = 1
        for (i in t.indices) if (t[i] == '\n') count++
        val arr = IntArray(count)
        var k = 1
        for (i in t.indices) if (t[i] == '\n') arr[k++] = i + 1
        lineStarts = arr
        updateGutterPadding()
    }

    private fun updateGutterPadding() {
        val digits = maxOf(3, lineStarts.size.toString().length)
        if (digits == gutterDigits) return
        gutterDigits = digits
        gutterWidth = (numberPaint.measureText("0".repeat(digits)) + Ui.dp(context, 14)).toInt()
        val pad = Ui.dp(context, 8)
        setPadding(gutterWidth + pad, pad, pad, pad)
    }

    override fun onDraw(canvas: Canvas) {
        val l = layout
        if (l != null) {
            val left = scrollX.toFloat()
            val top = scrollY.toFloat()
            canvas.drawRect(left, top, left + gutterWidth, top + height, gutterPaint)
            canvas.drawRect(left + gutterWidth - 1f, top, left + gutterWidth, top + height, dividerPaint)
            val padTop = extendedPaddingTop
            val first = l.getLineForVertical(maxOf(0, scrollY - padTop))
            val last = l.getLineForVertical(maxOf(0, scrollY + height - padTop))
            val caretLine = lineIndexOf(selectionStart)
            val t = text
            for (line in first..minOf(last, l.lineCount - 1)) {
                val start = l.getLineStart(line)
                if (start == 0 || (t != null && start - 1 < t.length && t[start - 1] == '\n')) {
                    val logical = lineIndexOf(start)
                    numberPaint.color = if (logical == caretLine) palette.accent else palette.gutterText
                    canvas.drawText((logical + 1).toString(), left + gutterWidth - Ui.dp(context, 7), (l.getLineBaseline(line) + padTop).toFloat(), numberPaint)
                }
            }
        }
        super.onDraw(canvas)
    }

    /** Zero-based logical line containing [offset]. */
    fun lineIndexOf(offset: Int): Int {
        val idx = lineStarts.binarySearch(offset.coerceAtLeast(0))
        return if (idx >= 0) idx else -idx - 2
    }

    fun columnOf(offset: Int): Int = offset - lineStarts[lineIndexOf(offset).coerceIn(0, lineStarts.size - 1)]

    // ------------------------------------------------------------------ highlighting

    /** Re-applies syntax colours, error underlines and bracket pairs. Returns the diagnostics. */
    fun rehighlight(): List<Diagnostic> {
        val ed = text ?: return emptyList()
        for (s in ed.getSpans(0, ed.length, SyntaxSpan::class.java)) ed.removeSpan(s)
        for (s in ed.getSpans(0, ed.length, DiagSpan::class.java)) ed.removeSpan(s)
        pairs = null
        if (ed.length > MAX_HIGHLIGHT_CHARS) { updateMatch(); return emptyList() }

        val src = ed.toString()
        val tokens = LuauLexer.tokenize(src)
        for (t in tokens) {
            val color = when (t.type) {
                TokenType.KEYWORD -> palette.synKeyword
                TokenType.STRING -> palette.synString
                TokenType.NUMBER -> palette.synNumber
                TokenType.COMMENT -> palette.synComment
                TokenType.BUILTIN -> palette.synBuiltin
                TokenType.UNTERMINATED -> palette.synString
                else -> continue
            }
            ed.setSpan(SyntaxSpan(color), t.start, t.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val diags = LuauChecker.check(src, tokens)
        for (d in diags) {
            val s = d.start.coerceIn(0, ed.length)
            val e = d.end.coerceIn(s, ed.length)
            if (e > s) ed.setSpan(DiagSpan(palette.errorBackground), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        pairs = BracketMatcher.pairs(src, tokens)
        updateMatch()
        return diags
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        updateMatch()
        invalidate() // current-line number colour
        onCaretMoved?.invoke()
    }

    private fun updateMatch() {
        val ed = text ?: return
        for (s in ed.getSpans(0, ed.length, MatchSpan::class.java)) ed.removeSpan(s)
        val map = pairs ?: return
        if (selectionStart != selectionEnd || selectionStart < 0) return
        for (p in intArrayOf(selectionStart - 1, selectionStart)) {
            val other = map[p] ?: continue
            if (p in 0 until ed.length && other in 0 until ed.length) {
                ed.setSpan(MatchSpan(palette.matchBackground), p, p + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                ed.setSpan(MatchSpan(palette.matchBackground), other, other + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return
        }
    }

    // ------------------------------------------------------------------ editing helpers

    /** Replaces the selection with [s]; the caret ends [caretBack] characters before the end. */
    fun insert(s: String, caretBack: Int = 0) {
        val ed = text ?: return
        val a = minOf(selectionStart, selectionEnd).coerceAtLeast(0)
        val b = maxOf(selectionStart, selectionEnd).coerceAtLeast(0)
        ed.replace(a, b, s)
        setSelection((a + s.length - caretBack).coerceIn(0, ed.length))
    }

    /** Inserts an opening/closing pair around the selection (or empty, caret in the middle). */
    fun insertPair(open: String, close: String) {
        val ed = text ?: return
        val a = minOf(selectionStart, selectionEnd).coerceAtLeast(0)
        val b = maxOf(selectionStart, selectionEnd).coerceAtLeast(0)
        val inner = ed.subSequence(a, b).toString()
        ed.replace(a, b, open + inner + close)
        setSelection(if (inner.isEmpty()) a + open.length else a + open.length + inner.length + close.length)
    }

    companion object {
        /** Above this size, highlighting is skipped to keep typing responsive on low-end phones. */
        const val MAX_HIGHLIGHT_CHARS = 150_000
    }
}
