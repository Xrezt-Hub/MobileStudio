package com.exampletest.mobilestudiotest

import com.exampletest.mobilestudiotest.format.RbxXmlReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Some real .rbxl/.rbxm XML files (hand-edited, hex-patched, or produced by third-party tools)
 * contain bytes that aren't well-formed XML: a lone '&' that isn't a real entity, or a stray
 * control byte. Android's strict parser throws "unterminated entity ref" on these and refuses the
 * whole file (see the "Jump For Brainrots.rbxl" bug report). RbxXmlReader.sanitize repairs just
 * the offending bytes before handing the file to the parser.
 */
class RbxXmlSanitizeTest {
    private fun run(src: String): Pair<String, Int> {
        var fixes = 0
        val out = RbxXmlReader.sanitize(src.toByteArray(Charsets.UTF_8)) { fixes++ }
        return String(out, Charsets.UTF_8) to fixes
    }

    @Test
    fun leavesWellFormedXmlUntouched() {
        val (out, fixes) = run("<a>Tom &amp; Jerry &#65; &#x41;</a>")
        assertEquals("<a>Tom &amp; Jerry &#65; &#x41;</a>", out)
        assertEquals(0, fixes)
    }

    @Test
    fun escapesBareAmpersandInText() {
        // the kind of thing a scraped/hex-patched brainrot place name tends to contain
        val (out, fixes) = run("<string>Tung Tung & Sahur</string>")
        assertEquals("<string>Tung Tung &amp; Sahur</string>", out)
        assertEquals(1, fixes)
    }

    @Test
    fun escapesBareAmpersandInAttribute() {
        val (out, fixes) = run("<Item class=\"R&D Part\" referent=\"x\"/>")
        assertEquals("<Item class=\"R&amp;D Part\" referent=\"x\"/>", out)
        assertEquals(1, fixes)
    }

    @Test
    fun leavesAmpersandInsideCdataAlone() {
        val (out, fixes) = run("<string><![CDATA[a & b]]></string>")
        assertEquals("<string><![CDATA[a & b]]></string>", out)
        assertEquals(0, fixes)
    }

    @Test
    fun stripsIllegalControlBytesEverywhere() {
        val (out, fixes) = run("<string>bad\u0000byte</string>")
        assertFalse(out.contains('\u0000'))
        assertTrue(fixes >= 1)
    }

    @Test
    fun handlesMultipleFixesInOneDocument() {
        val (out, fixes) = run("<a>A & B</a><b>C & D</b>")
        assertEquals("<a>A &amp; B</a><b>C &amp; D</b>", out)
        assertEquals(2, fixes)
    }
}
