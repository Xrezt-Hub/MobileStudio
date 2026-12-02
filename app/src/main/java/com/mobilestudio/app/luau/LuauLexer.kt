package com.mobilestudio.app.luau

/** Categories the editor colours and the checker reasons about. */
enum class TokenType { COMMENT, STRING, NUMBER, KEYWORD, BUILTIN, IDENT, OPERATOR, UNTERMINATED }

/** A slice of the source text: [start] inclusive, [end] exclusive. */
data class Token(val type: TokenType, val start: Int, val end: Int)

/**
 * A small hand-written Luau tokenizer. It is lossless with respect to positions (every token
 * carries its offsets) and never throws: malformed input yields [TokenType.UNTERMINATED] tokens.
 *
 * It understands line and long comments (`--`, `--[==[ ]==]`), quoted strings with escapes,
 * long strings (`[[ ]]`, `[=[ ]=]`), Luau backtick strings, numbers (hex, binary, floats,
 * exponents, `_` separators) and treats everything else as single-character operators.
 */
object LuauLexer {
    val KEYWORDS: Set<String> = setOf(
        "and", "break", "continue", "do", "else", "elseif", "end", "false", "for", "function",
        "if", "in", "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while",
    )

    /** Globals and libraries available in every Roblox script. */
    val BUILTINS: Set<String> = setOf(
        "print", "warn", "error", "assert", "pcall", "xpcall", "pairs", "ipairs", "next", "select",
        "tostring", "tonumber", "type", "typeof", "require", "setmetatable", "getmetatable",
        "rawget", "rawset", "rawequal", "rawlen", "unpack", "game", "workspace", "script",
        "Instance", "Vector3", "Vector2", "CFrame", "Color3", "BrickColor", "UDim2", "UDim", "Rect",
        "Ray", "Region3", "TweenInfo", "NumberRange", "NumberSequence", "ColorSequence", "Enum",
        "task", "math", "string", "table", "os", "coroutine", "bit32", "utf8", "buffer", "debug",
        "tick", "time", "wait", "spawn", "delay", "shared", "_G", "_VERSION",
    )

    fun tokenize(text: String): List<Token> {
        val out = ArrayList<Token>(text.length / 4 + 8)
        val n = text.length
        var i = 0
        var afterMemberAccess = false // previous significant token was '.' or ':'
        while (i < n) {
            val c = text[i]
            if (c.isWhitespace()) { i++; continue }

            // Comments
            if (c == '-' && i + 1 < n && text[i + 1] == '-') {
                val level = longBracketLevel(text, i + 2)
                if (level >= 0) {
                    val close = findLongClose(text, i + 2 + level + 2, level)
                    if (close < 0) { out.add(Token(TokenType.UNTERMINATED, i, n)); i = n }
                    else { out.add(Token(TokenType.COMMENT, i, close)); i = close }
                } else {
                    var j = i + 2
                    while (j < n && text[j] != '\n') j++
                    out.add(Token(TokenType.COMMENT, i, j))
                    i = j
                }
                afterMemberAccess = false
                continue
            }

            // Long strings
            if (c == '[') {
                val level = longBracketLevel(text, i)
                if (level >= 0) {
                    val close = findLongClose(text, i + level + 2, level)
                    if (close < 0) { out.add(Token(TokenType.UNTERMINATED, i, n)); i = n }
                    else { out.add(Token(TokenType.STRING, i, close)); i = close }
                    afterMemberAccess = false
                    continue
                }
            }

            // Quoted and backtick strings
            if (c == '"' || c == '\'' || c == '`') {
                var j = i + 1
                var closed = false
                while (j < n) {
                    val d = text[j]
                    if (d == '\\') { j += 2; continue }
                    if (d == c) { j++; closed = true; break }
                    if (d == '\n' && c != '`') break
                    j++
                }
                if (j > n) j = n
                out.add(Token(if (closed) TokenType.STRING else TokenType.UNTERMINATED, i, j))
                i = j
                afterMemberAccess = false
                continue
            }

            // Numbers
            if (c.isDigit() || (c == '.' && i + 1 < n && text[i + 1].isDigit())) {
                var j = i
                val hex = c == '0' && i + 1 < n && (text[i + 1] == 'x' || text[i + 1] == 'X')
                while (j < n) {
                    val d = text[j]
                    if (d.isLetterOrDigit() || d == '_') {
                        if (!hex && (d == 'e' || d == 'E') && j + 1 < n && (text[j + 1] == '+' || text[j + 1] == '-')) j++
                        j++
                    } else if (d == '.' && !(j + 1 < n && text[j + 1] == '.')) j++
                    else break
                }
                out.add(Token(TokenType.NUMBER, i, j))
                i = j
                afterMemberAccess = false
                continue
            }

            // Identifiers, keywords, builtins
            if (c.isLetter() || c == '_') {
                var j = i + 1
                while (j < n && (text[j].isLetterOrDigit() || text[j] == '_')) j++
                val word = text.substring(i, j)
                val type = when {
                    word in KEYWORDS -> TokenType.KEYWORD
                    !afterMemberAccess && word in BUILTINS -> TokenType.BUILTIN
                    else -> TokenType.IDENT
                }
                out.add(Token(type, i, j))
                i = j
                afterMemberAccess = false
                continue
            }

            // Operators / punctuation: one character each
            out.add(Token(TokenType.OPERATOR, i, i + 1))
            afterMemberAccess = (c == '.' || c == ':') && !(c == '.' && i > 0 && text[i - 1] == '.')
            i++
        }
        return out
    }

    /**
     * If a long bracket opener (`[`, zero or more `=`, `[`) starts at [at], returns the number of
     * `=` signs, otherwise -1.
     */
    private fun longBracketLevel(text: String, at: Int): Int {
        if (at >= text.length || text[at] != '[') return -1
        var j = at + 1
        var level = 0
        while (j < text.length && text[j] == '=') { level++; j++ }
        return if (j < text.length && text[j] == '[') level else -1
    }

    /** Offset just past the matching `]=*]` closer starting the search at [from], or -1. */
    private fun findLongClose(text: String, from: Int, level: Int): Int {
        val closer = "]" + "=".repeat(level) + "]"
        val idx = text.indexOf(closer, from)
        return if (idx < 0) -1 else idx + closer.length
    }
}
