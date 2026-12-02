package com.mobilestudio.app.luau

/** A problem found in a script. [line] is 1-based; [start]/[end] are text offsets. */
data class Diagnostic(val line: Int, val start: Int, val end: Int, val message: String)

/**
 * Structural checker for Luau source. It is **not** a type checker or a full parser: it reports
 * unterminated strings/comments, mismatched brackets and unbalanced `function/if/do/repeat`
 * blocks, which covers the most common typing mistakes on a phone keyboard. Anything it flags is
 * a real structural error; scripts it accepts can still contain semantic errors.
 */
object LuauChecker {
    private class Open(val word: String, val token: Token)

    fun check(text: String, tokens: List<Token> = LuauLexer.tokenize(text)): List<Diagnostic> {
        val lines = LineIndex(text)
        val out = ArrayList<Diagnostic>()
        fun report(t: Token, msg: String) = out.add(Diagnostic(lines.lineOf(t.start), t.start, maxOf(t.end, t.start + 1), msg))

        val brackets = ArrayList<Token>()
        val blocks = ArrayList<Open>()

        for (t in tokens) {
            when (t.type) {
                TokenType.UNTERMINATED -> {
                    val head = text.substring(t.start, minOf(t.end, t.start + 3))
                    val msg = when {
                        head.startsWith("--") -> "Unfinished long comment"
                        head.startsWith("[") -> "Unfinished long string"
                        else -> "Unfinished string"
                    }
                    // Underline only the opener, not the whole rest of the file.
                    out.add(Diagnostic(lines.lineOf(t.start), t.start, minOf(t.end, t.start + 2), msg))
                }
                TokenType.OPERATOR -> {
                    when (text[t.start]) {
                        '(', '[', '{' -> brackets.add(t)
                        ')', ']', '}' -> {
                            val close = text[t.start]
                            val open = brackets.removeLastOrNull()
                            if (open == null) report(t, "Unexpected '$close'")
                            else if (!matches(text[open.start], close)) {
                                report(open, "'${text[open.start]}' does not match '$close' on line ${lines.lineOf(t.start)}")
                            }
                        }
                    }
                }
                TokenType.KEYWORD -> {
                    when (text.substring(t.start, t.end)) {
                        "function", "do", "if", "repeat" -> blocks.add(Open(text.substring(t.start, t.end), t))
                        "end" -> {
                            val top = blocks.lastOrNull()
                            when {
                                top == null -> report(t, "Unexpected 'end'")
                                top.word == "repeat" -> { report(t, "Expected 'until' to close 'repeat' from line ${lines.lineOf(top.token.start)}"); blocks.removeAt(blocks.lastIndex) }
                                else -> blocks.removeAt(blocks.lastIndex)
                            }
                        }
                        "until" -> {
                            val top = blocks.lastOrNull()
                            if (top?.word == "repeat") blocks.removeAt(blocks.lastIndex) else report(t, "Unexpected 'until'")
                        }
                        "else", "elseif" -> {
                            if (blocks.lastOrNull()?.word != "if") report(t, "Unexpected '${text.substring(t.start, t.end)}'")
                        }
                    }
                }
                else -> {}
            }
        }
        for (b in brackets) report(b, "'${text[b.start]}' is never closed")
        for (b in blocks) {
            val closer = if (b.word == "repeat") "until" else "end"
            report(b.token, "'${b.word}' is never closed with '$closer'")
        }
        out.sortBy { it.start }
        return out
    }

    private fun matches(open: Char, close: Char) =
        (open == '(' && close == ')') || (open == '[' && close == ']') || (open == '{' && close == '}')
}

/** Maps text offsets to 1-based line numbers. */
class LineIndex(text: String) {
    private val starts: IntArray

    init {
        val list = ArrayList<Int>()
        list.add(0)
        for (i in text.indices) if (text[i] == '\n') list.add(i + 1)
        starts = list.toIntArray()
    }

    val lineCount: Int get() = starts.size

    fun lineOf(offset: Int): Int {
        val idx = starts.binarySearch(offset)
        return if (idx >= 0) idx + 1 else -idx - 1 // insertion point == number of starts <= offset
    }

    fun startOf(line: Int): Int = starts[(line - 1).coerceIn(0, starts.size - 1)]
}

/** Pairs every `(`/`[`/`{` with its closer, ignoring brackets inside strings and comments. */
object BracketMatcher {
    fun pairs(text: String, tokens: List<Token> = LuauLexer.tokenize(text)): Map<Int, Int> {
        val map = HashMap<Int, Int>()
        val stack = ArrayList<Int>()
        for (t in tokens) {
            if (t.type != TokenType.OPERATOR) continue
            val c = text[t.start]
            when (c) {
                '(', '[', '{' -> stack.add(t.start)
                ')', ']', '}' -> {
                    val open = stack.removeLastOrNull() ?: continue
                    val o = text[open]
                    if ((o == '(' && c == ')') || (o == '[' && c == ']') || (o == '{' && c == '}')) {
                        map[open] = t.start
                        map[t.start] = open
                    } else {
                        stack.add(open) // mismatch: keep the opener, skip this closer
                    }
                }
            }
        }
        return map
    }
}
