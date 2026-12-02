package com.mobilestudio.app.luau

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LuauCheckerTest {
    private fun messages(src: String) = LuauChecker.check(src).map { it.message }

    @Test fun validScriptHasNoDiagnostics() {
        val src = """
            local function fib(n)
                if n < 2 then
                    return n
                elseif n == 2 then
                    return 1
                else
                    return fib(n - 1) + fib(n - 2)
                end
            end
            for i = 1, 10 do
                print(fib(i), { a = 1, b = { 2 } })
            end
            repeat
                task.wait()
            until true
            while false do end
        """.trimIndent()
        assertEquals(emptyList<String>(), messages(src))
    }

    @Test fun reportsMissingEndOnTheOpeningLine() {
        val d = LuauChecker.check("print(1)\nfunction foo()\n  print(2)\n")
        assertEquals(1, d.size)
        assertEquals(2, d[0].line)
        assertTrue(d[0].message.contains("never closed"))
    }

    @Test fun reportsExtraEnd() {
        val d = LuauChecker.check("print(1)\nend\n")
        assertEquals(listOf("Unexpected 'end'"), d.map { it.message })
        assertEquals(2, d[0].line)
    }

    @Test fun reportsUnclosedAndUnexpectedBrackets() {
        assertTrue(messages("print(1").single().contains("never closed"))
        assertEquals(listOf("Unexpected ')'"), messages("x = 1)"))
    }

    @Test fun reportsMismatchedBrackets() {
        assertTrue(messages("x = (1]").single().contains("does not match"))
    }

    @Test fun reportsUnfinishedStringAndComment() {
        assertEquals(listOf("Unfinished string"), messages("x = \"abc\n"))
        assertEquals(listOf("Unfinished long comment"), messages("--[[ never ends"))
        assertEquals(listOf("Unfinished long string"), messages("x = [[ never ends"))
    }

    @Test fun repeatNeedsUntil() {
        assertTrue(messages("repeat\n  x = 1\nend").any { it.contains("Expected 'until'") })
    }

    @Test fun bracketsAndKeywordsInsideStringsAndCommentsAreIgnored() {
        assertEquals(emptyList<String>(), messages("local s = \"function (\" -- end ) }\nprint(s)"))
    }

    @Test fun bracketMatcherPairsAcrossLines() {
        val src = "f(\n  {1, [2]}\n)"
        val pairs = BracketMatcher.pairs(src)
        assertEquals(src.length - 1, pairs[1])
        assertEquals(1, pairs[src.length - 1])
        assertEquals(src.indexOf('}'), pairs[src.indexOf('{')])
    }
}
