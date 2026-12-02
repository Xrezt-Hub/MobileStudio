package com.mobilestudio.app.luau

import org.junit.Assert.assertEquals
import org.junit.Test

class LuauLexerTest {
    private fun types(src: String) = LuauLexer.tokenize(src).map { it.type }

    @Test fun classifiesKeywordsBuiltinsAndIdentifiers() {
        assertEquals(
            listOf(TokenType.KEYWORD, TokenType.IDENT, TokenType.OPERATOR, TokenType.BUILTIN),
            types("local x = print"),
        )
    }

    @Test fun builtinNameAfterDotIsJustAnIdentifier() {
        assertEquals(
            listOf(TokenType.IDENT, TokenType.OPERATOR, TokenType.IDENT),
            types("foo.print"),
        )
    }

    @Test fun lineCommentRunsToEndOfLine() {
        val src = "x = 1 -- note\ny = 2"
        val comment = LuauLexer.tokenize(src).single { it.type == TokenType.COMMENT }
        assertEquals("-- note", src.substring(comment.start, comment.end))
    }

    @Test fun longCommentAndLongStringSpanLines() {
        val src = "--[==[ a\nb ]==] x = [[l1\nl2]]"
        val toks = LuauLexer.tokenize(src)
        assertEquals(TokenType.COMMENT, toks[0].type)
        assertEquals("--[==[ a\nb ]==]", src.substring(toks[0].start, toks[0].end))
        val str = toks.single { it.type == TokenType.STRING }
        assertEquals("[[l1\nl2]]", src.substring(str.start, str.end))
    }

    @Test fun stringEscapesDoNotEndTheString() {
        val src = "\"a\\\"b\" c"
        val t = LuauLexer.tokenize(src)
        assertEquals(TokenType.STRING, t[0].type)
        assertEquals("\"a\\\"b\"", src.substring(t[0].start, t[0].end))
        assertEquals(TokenType.IDENT, t[1].type)
    }

    @Test fun unterminatedStringStopsAtNewline() {
        val t = LuauLexer.tokenize("x = \"abc\ny = 1")
        assertEquals(TokenType.UNTERMINATED, t[2].type)
        assertEquals(TokenType.IDENT, t[3].type) // lexing recovers on the next line
    }

    @Test fun numbers() {
        val src = "3.14 0xFF 1e-3 1_000"
        val t = LuauLexer.tokenize(src)
        assertEquals(listOf("3.14", "0xFF", "1e-3", "1_000"), t.map { src.substring(it.start, it.end) })
        assertEquals(true, t.all { it.type == TokenType.NUMBER })
    }

    @Test fun concatOperatorIsNotPartOfNumber() {
        val src = "1 .. 2"
        assertEquals(listOf(TokenType.NUMBER, TokenType.OPERATOR, TokenType.OPERATOR, TokenType.NUMBER), types(src))
    }

    @Test fun backtickStringIsAString() {
        assertEquals(listOf(TokenType.STRING), types("`hello {name}`"))
    }
}
