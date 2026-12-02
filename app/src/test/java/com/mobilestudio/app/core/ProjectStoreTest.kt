package com.mobilestudio.app.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ProjectStoreTest {
    private lateinit var dir: File
    private lateinit var store: ProjectStore

    @Before fun setUp() {
        dir = Files.createTempDirectory("projects").toFile()
        store = ProjectStore(dir)
    }

    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun createsProjectsFromTemplates() {
        val p = store.create("My Game", ProjectTemplate.BASIC_GAME)
        assertEquals("My Game", p.name)
        assertEquals(3, p.scriptCount)
        assertEquals(setOf(ScriptKind.SERVER, ScriptKind.LOCAL, ScriptKind.MODULE), store.scripts(p.id).map { it.kind }.toSet())
        assertTrue(p.sizeBytes > 0)
        assertEquals(1, store.create("Empty").scriptCount)
    }

    @Test fun sameNameGetsDistinctIds() {
        val a = store.create("Obby")
        val b = store.create("Obby")
        assertTrue(a.id != b.id)
        assertEquals(2, store.list().size)
    }

    @Test fun renameChangesNameNotId() {
        val p = store.create("Old")
        store.rename(p.id, "New Name")
        assertEquals("New Name", store.info(p.id)!!.name)
    }

    @Test fun duplicateCopiesScriptsAndLeavesOriginal() {
        val p = store.create("Src", ProjectTemplate.MODULE_LIBRARY)
        val d = store.duplicate(p.id)
        assertEquals("Src copy", d.name)
        assertEquals(p.scriptCount, d.scriptCount)
        assertEquals(2, store.list().size)
    }

    @Test fun deleteRemovesTheProject() {
        val p = store.create("Temp")
        store.delete(p.id)
        assertNull(store.info(p.id))
        assertTrue(store.list().isEmpty())
    }

    @Test fun scriptCrud() {
        val p = store.create("S")
        val s = store.addScript(p.id, "Hello", ScriptKind.MODULE)
        assertTrue(s.file.name == "Hello.luau")
        store.saveScript(s, "return 1\n")
        assertEquals("return 1\n", store.readScript(s))
        val r = store.renameScript(s, "World")
        assertEquals("World.luau", r.file.name)
        assertEquals("return 1\n", store.readScript(r))
        store.deleteScript(r)
        assertFalse(r.file.exists())
    }

    @Test fun duplicateScriptNamesAreNumbered() {
        val p = store.create("S")
        val a = store.addScript(p.id, "Util", ScriptKind.MODULE)
        val b = store.addScript(p.id, "Util", ScriptKind.MODULE)
        assertEquals("Util.luau", a.file.name)
        assertEquals("Util2.luau", b.file.name)
    }

    @Test fun renamingOntoAnExistingScriptFails() {
        val p = store.create("S")
        val a = store.addScript(p.id, "A", ScriptKind.MODULE)
        store.addScript(p.id, "B", ScriptKind.MODULE)
        try { store.renameScript(a, "B"); fail("expected ProjectException") } catch (_: ProjectException) {}
    }

    @Test fun importScriptDetectsKindFromSuffix() {
        val p = store.create("S")
        assertEquals(ScriptKind.SERVER, store.importScript(p.id, "Boot.server.luau", "print(1)").kind)
        assertEquals(ScriptKind.LOCAL, store.importScript(p.id, "Ui.client.lua", "print(2)").kind)
        assertEquals(ScriptKind.MODULE, store.importScript(p.id, "Lib.lua", "return {}").kind)
    }

    @Test fun exportThenImportRoundTrips() {
        val p = store.create("Round Trip", ProjectTemplate.BASIC_GAME)
        val out = ByteArrayOutputStream()
        store.exportZip(p.id, out)
        val imported = store.importZip(ByteArrayInputStream(out.toByteArray()), "ignored.zip")
        assertEquals("Round Trip", imported.name)
        assertTrue(imported.id != p.id)
        assertEquals(p.scriptCount, imported.scriptCount)
        val a = store.scripts(p.id).map { it.name to store.readScript(it) }
        val b = store.scripts(imported.id).map { it.name to store.readScript(it) }
        assertEquals(a, b)
    }

    @Test fun importingAPlainZipOfLuauFilesWorks() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("scripts/Main.server.luau")); z.write("print('x')".toByteArray()); z.closeEntry()
        }
        val p = store.importZip(ByteArrayInputStream(out.toByteArray()), "stuff.zip")
        assertEquals("stuff", p.name)
        assertEquals(1, p.scriptCount)
    }

    @Test fun importRejectsPathTraversal() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("../evil.luau")); z.write("x".toByteArray()); z.closeEntry()
        }
        try { store.importZip(ByteArrayInputStream(out.toByteArray()), "x.zip"); fail("expected ProjectException") } catch (_: ProjectException) {}
        assertFalse(File(dir.parentFile, "evil.luau").exists())
        assertTrue(store.list().isEmpty())
    }

    @Test fun importRejectsZipWithoutScripts() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> z.putNextEntry(ZipEntry("readme.txt")); z.write("hi".toByteArray()); z.closeEntry() }
        try { store.importZip(ByteArrayInputStream(out.toByteArray()), "x.zip"); fail("expected ProjectException") } catch (_: ProjectException) {}
        assertTrue(store.list().isEmpty())
    }

    @Test fun backupsAreRestorableAndPruned() {
        val small = ProjectStore(dir, maxBackups = 2)
        val p = small.create("B")
        repeat(4) { small.backup(p.id); Thread.sleep(3) }
        assertEquals(2, small.backups(p.id).size)
        val restored = small.restoreBackup(small.backups(p.id).first())
        assertEquals("B", restored.name)
        assertTrue(restored.id != p.id)
        assertNotNull(small.info(p.id))
    }

    @Test fun recentScriptsAreNewestFirst() {
        val p = store.create("R")
        val a = store.addScript(p.id, "Old", ScriptKind.MODULE)
        val b = store.addScript(p.id, "New", ScriptKind.MODULE)
        val now = System.currentTimeMillis()
        store.scripts(p.id).forEach { it.file.setLastModified(now - 60_000) } // template script
        a.file.setLastModified(now - 30_000)
        b.file.setLastModified(now)
        assertEquals("New", store.recentScripts(1).single().second.name)
    }

    @Test fun badProjectIdsAreRejected() {
        try { store.info("../x"); fail("expected IllegalArgumentException") } catch (_: IllegalArgumentException) {}
    }
}
