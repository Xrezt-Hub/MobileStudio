package com.mobilestudio.app.luau

/**
 * Re-indents Luau source and tidies whitespace. It only changes leading indentation and trailing
 * whitespace (and ensures one final newline) — it never reorders or rewrites code, and lines that
 * sit inside multi-line strings or comments are left exactly as they are.
 *
 * Indentation follows block structure (`function/if/do/repeat … end/until`) and brackets. A line
 * that opens several blocks or brackets still indents the following lines by a single level, so
 * `pcall(function()` … `end)` looks the way people write it.
 */
object LuauFormatter {
    private class Entry(val line: Int, val word: String)

    fun format(text: String, indentUnit: String = "    "): String {
        val rawLines = text.replace("\r\n", "\n").split('\n')
        // Offsets of each line start, to know which tokens begin on which line.
        val starts = IntArray(rawLines.size)
        run {
            var off = 0
            for (i in rawLines.indices) { starts[i] = off; off += rawLines[i].length + 1 }
        }
        val source = rawLines.joinToString("\n")
        val toks = LuauLexer.tokenize(source)

        // Group significant tokens by the line they start on, and find protected lines.
        val byLine = Array(rawLines.size) { ArrayList<Token>() }
        val protectedLine = BooleanArray(rawLines.size)
        for (t in toks) {
            val first = lineIndexOf(starts, t.start)
            val last = lineIndexOf(starts, maxOf(t.start, t.end - 1))
            if (t.type != TokenType.COMMENT) byLine[first].add(t)
            if ((t.type == TokenType.STRING || t.type == TokenType.COMMENT || t.type == TokenType.UNTERMINATED) && last > first) {
                for (l in first + 1..last) protectedLine[l] = true
            }
        }

        val stack = ArrayList<Entry>()
        val out = StringBuilder(source.length + 16)
        for (i in rawLines.indices) {
            if (protectedLine[i]) {
                out.append(rawLines[i])
                if (i < rawLines.size - 1) out.append('\n')
                continue
            }
            val trimmed = rawLines[i].trim()
            val lineToks = byLine[i]
            var k = 0
            // Leading closers dedent this very line.
            var elseLike = false
            while (k < lineToks.size) {
                val w = word(source, lineToks[k])
                if (isCloser(source, lineToks[k], w)) {
                    if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                    k++
                } else if ((w == "else" || w == "elseif") && k == 0) {
                    elseLike = true
                    k++
                    break
                } else break
            }
            val topIf = if (elseLike && stack.isNotEmpty() && stack.last().word == "if") stack.removeAt(stack.lastIndex) else null
            val level = levelOf(stack)
            if (topIf != null) stack.add(topIf)

            if (trimmed.isEmpty()) {
                // keep blank lines empty
            } else {
                for (n in 0 until level) out.append(indentUnit)
                out.append(trimmed)
            }
            if (i < rawLines.size - 1) out.append('\n')

            // Remaining tokens on the line adjust the stack for the lines that follow.
            while (k < lineToks.size) {
                val t = lineToks[k]
                val w = word(source, t)
                when {
                    isOpener(source, t, w) -> stack.add(Entry(i, w))
                    isCloser(source, t, w) -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                }
                k++
            }
        }
        var result = out.toString().trimEnd('\n', ' ', '\t')
        if (result.isNotEmpty()) result += "\n"
        return result
    }

    /**
     * Whether pressing Enter at the end of [lineText] should indent the next line one level deeper.
     * Used by the editor's auto-indent.
     */
    fun opensBlock(lineText: String): Boolean {
        val toks = LuauLexer.tokenize(lineText)
        var net = 0
        var first = true
        for (t in toks) {
            val w = word(lineText, t)
            if (first && (w == "else" || w == "elseif") && t.type == TokenType.KEYWORD) net += 1
            first = false
            if (isOpener(lineText, t, w)) net++ else if (isCloser(lineText, t, w)) net--
        }
        return net > 0
    }

    private fun word(text: String, t: Token): String = text.substring(t.start, t.end)

    private fun isOpener(text: String, t: Token, w: String): Boolean = when (t.type) {
        TokenType.KEYWORD -> w == "function" || w == "do" || w == "if" || w == "repeat"
        TokenType.OPERATOR -> w == "(" || w == "{" || w == "["
        else -> false
    }

    private fun isCloser(text: String, t: Token, w: String): Boolean = when (t.type) {
        TokenType.KEYWORD -> w == "end" || w == "until"
        TokenType.OPERATOR -> w == ")" || w == "}" || w == "]"
        else -> false
    }

    /** Indent level = number of distinct source lines that still have an open block or bracket. */
    private fun levelOf(stack: List<Entry>): Int {
        var level = 0
        var prev = -1
        for (e in stack) { if (e.line != prev) { level++; prev = e.line } }
        return level
    }

    private fun lineIndexOf(starts: IntArray, offset: Int): Int {
        val idx = starts.binarySearch(offset)
        return if (idx >= 0) idx else -idx - 2
    }
}
