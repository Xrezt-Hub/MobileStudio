package com.mobilestudio.app.luau

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletionsTest {
    @Test fun prefixIsTheIdentifierBeforeTheCursor() {
        assertEquals("pri", Completions.prefixAt("x = pri", 7))
        assertEquals("", Completions.prefixAt("x = ", 4))
    }

    @Test fun suggestsKeywordsAndBuiltins() {
        val s = Completions.suggest("loc", 3)
        assertTrue(s.contains("local"))
        assertTrue(Completions.suggest("pri", 3).contains("print"))
    }

    @Test fun suggestsIdentifiersAlreadyInTheScript() {
        val src = "local playerHealth = 100\nlocal x = playerH"
        assertTrue(Completions.suggest(src, src.length).contains("playerHealth"))
    }

    @Test fun doesNotSuggestTheWordBeingTyped() {
        assertEquals(emptyList<String>(), Completions.suggest("foobar", 6).filter { it == "foobar" })
    }

    @Test fun memberCompletionForKnownLibraries() {
        val src = "math.fl"
        assertEquals(listOf("floor"), Completions.suggest(src, src.length))
        assertTrue(Completions.suggest("Vector3.", 8).contains("new"))
    }

    @Test fun unknownOwnerGivesNoMemberSuggestions() {
        assertEquals(emptyList<String>(), Completions.suggest("thing.na", 8))
    }

    @Test fun nothingSuggestedForEmptyPrefix() {
        assertEquals(emptyList<String>(), Completions.suggest("x = ", 4))
    }
}
