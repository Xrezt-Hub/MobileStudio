package com.mobilestudio.app.luau

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LuauFormatterTest {
    @Test fun indentsNestedBlocks() {
        val src = "local function f(a)\nif a then\nprint(a)\nelse\nprint(0)\nend\nend\n"
        val expected = "local function f(a)\n    if a then\n        print(a)\n    else\n        print(0)\n    end\nend\n"
        assertEquals(expected, LuauFormatter.format(src))
    }

    @Test fun elseifAlignsWithIf() {
        val src = "if a then\nx()\nelseif b then\ny()\nend"
        assertEquals("if a then\n    x()\nelseif b then\n    y()\nend\n", LuauFormatter.format(src))
    }

    @Test fun lineOpeningFunctionAndBracketIndentsOnlyOneLevel() {
        val src = "pcall(function()\nrisky()\nend)\n"
        assertEquals("pcall(function()\n    risky()\nend)\n", LuauFormatter.format(src))
    }

    @Test fun tablesIndentByBracket() {
        val src = "local t = {\na = 1,\nb = {\nc = 2,\n},\n}\n"
        assertEquals("local t = {\n    a = 1,\n    b = {\n        c = 2,\n    },\n}\n", LuauFormatter.format(src))
    }

    @Test fun repeatUntil() {
        assertEquals("repeat\n    x()\nuntil done\n", LuauFormatter.format("repeat\nx()\nuntil done"))
    }

    @Test fun trimsTrailingWhitespaceAndKeepsBlankLinesEmpty() {
        assertEquals("a()   \n".trimEnd().plus("\n\nb()\n"), LuauFormatter.format("a()   \n   \nb()   "))
    }

    @Test fun leavesMultilineStringsAndCommentsUntouched() {
        val src = "local s = [[\n   keep   me\n]]\nprint(s)\n--[[\n  also keep\n]]\n"
        assertEquals(src, LuauFormatter.format(src))
    }

    @Test fun isIdempotent() {
        val src = "local function f()\nfor i = 1, 3 do\nif i == 2 then\ncontinue\nend\nprint(i)\nend\nend"
        val once = LuauFormatter.format(src)
        assertEquals(once, LuauFormatter.format(once))
    }

    @Test fun customIndentUnit() {
        assertEquals("do\n\tx()\nend\n", LuauFormatter.format("do\nx()\nend", "\t"))
    }

    @Test fun opensBlockDecidesAutoIndent() {
        assertTrue(LuauFormatter.opensBlock("if x then"))
        assertTrue(LuauFormatter.opensBlock("  local function f()"))
        assertTrue(LuauFormatter.opensBlock("local t = {"))
        assertTrue(LuauFormatter.opensBlock("else"))
        assertTrue(LuauFormatter.opensBlock("elseif y then"))
        assertFalse(LuauFormatter.opensBlock("print(1)"))
        assertFalse(LuauFormatter.opensBlock("if x then y() end"))
        assertFalse(LuauFormatter.opensBlock("end"))
    }
}
