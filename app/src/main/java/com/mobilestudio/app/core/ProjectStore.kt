package com.mobilestudio.app.core

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The three Roblox script classes the editor supports. */
enum class ScriptKind(val label: String, val suffix: String, val folder: String) {
    SERVER("Script", ".server.luau", "ServerScriptService"),
    LOCAL("LocalScript", ".client.luau", "StarterPlayerScripts"),
    MODULE("ModuleScript", ".luau", "ReplicatedStorage");

    val template: String
        get() = when (this) {
            SERVER -> "-- Runs on the server.\nprint(\"Hello from the server\")\n"
            LOCAL -> "-- Runs on each player's device.\nlocal Players = game:GetService(\"Players\")\nlocal player = Players.LocalPlayer\n\nprint(\"Hello,\", player.Name)\n"
            MODULE -> "local Module = {}\n\nfunction Module.hello()\n    print(\"Hello from a module\")\nend\n\nreturn Module\n"
        }

    companion object {
        /** `Foo.server.luau` → SERVER, `Foo.client.luau` → LOCAL, `Foo.luau`/`Foo.lua` → MODULE. */
        fun fromFileName(name: String): ScriptKind = when {
            name.endsWith(".server.luau") || name.endsWith(".server.lua") -> SERVER
            name.endsWith(".client.luau") || name.endsWith(".client.lua") -> LOCAL
            else -> MODULE
        }

        fun isScriptFile(name: String) = name.endsWith(".luau") || name.endsWith(".lua")
    }
}

/** A script inside a project. [file] is the real file on disk. */
data class ScriptFile(val file: File, val kind: ScriptKind, val name: String) {
    val modified: Long get() = file.lastModified()
}

/** Everything the dashboard shows about a project. */
data class ProjectInfo(
    val id: String,
    val name: String,
    val created: Long,
    val modified: Long,
    val sizeBytes: Long,
    val scriptCount: Int,
    val template: String,
)

enum class ProjectTemplate(val label: String, val description: String) {
    EMPTY("Empty project", "A blank project with one server script."),
    BASIC_GAME("Basic game", "Server, client and shared module scripts wired together."),
    MODULE_LIBRARY("Module library", "A reusable ModuleScript with a usage example."),
}

class ProjectException(message: String) : Exception(message)

/**
 * File-based project storage.
 *
 * A project is a folder under [root]:
 * ```
 * <id>/project.properties        name, created, template
 * <id>/src/<Container>/<Name>.server.luau   (Script)
 * <id>/src/<Container>/<Name>.client.luau   (LocalScript)
 * <id>/src/<Container>/<Name>.luau          (ModuleScript)
 * ```
 * This is the same suffix convention Rojo uses, so projects are plain files you can export as a
 * `.zip`, open on a computer and sync into Studio. Backups are zip snapshots in `.backups/<id>/`.
 *
 * Pure `java.io` — no Android dependencies — so it can be unit tested on the JVM.
 */
class ProjectStore(private val root: File, private val maxBackups: Int = 5) {
    private val backupsRoot = File(root, ".backups")

    init { root.mkdirs() }

    // ---------------------------------------------------------------- projects

    fun list(): List<ProjectInfo> =
        (root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") } ?: emptyArray())
            .mapNotNull { info(it.name) }
            .sortedByDescending { it.modified }

    fun info(id: String): ProjectInfo? {
        val dir = dirOf(id)
        val props = readProps(dir) ?: return null
        val files = dir.walkTopDown().filter { it.isFile }.toList()
        val scripts = files.count { ScriptKind.isScriptFile(it.name) }
        return ProjectInfo(
            id = id,
            name = props.getProperty("name", id),
            created = props.getProperty("created")?.toLongOrNull() ?: dir.lastModified(),
            modified = files.maxOfOrNull { it.lastModified() } ?: dir.lastModified(),
            sizeBytes = files.sumOf { it.length() },
            scriptCount = scripts,
            template = props.getProperty("template", ""),
        )
    }

    fun create(name: String, template: ProjectTemplate = ProjectTemplate.EMPTY): ProjectInfo {
        val clean = cleanName(name, "Untitled Project")
        val id = uniqueId(clean)
        val dir = dirOf(id)
        File(dir, "src").mkdirs()
        writeProps(dir, clean, System.currentTimeMillis(), template.name)
        when (template) {
            ProjectTemplate.EMPTY -> addScript(id, "Main", ScriptKind.SERVER, ScriptKind.SERVER.template)
            ProjectTemplate.BASIC_GAME -> {
                addScript(id, "GameServer", ScriptKind.SERVER,
                    "local Shared = require(game:GetService(\"ReplicatedStorage\"):WaitForChild(\"Shared\"))\n\nShared.log(\"Server started\")\n")
                addScript(id, "GameClient", ScriptKind.LOCAL,
                    "local Shared = require(game:GetService(\"ReplicatedStorage\"):WaitForChild(\"Shared\"))\n\nShared.log(\"Client started\")\n")
                addScript(id, "Shared", ScriptKind.MODULE,
                    "local Shared = {}\n\nfunction Shared.log(message: string)\n    print(\"[Game] \" .. message)\nend\n\nreturn Shared\n")
            }
            ProjectTemplate.MODULE_LIBRARY -> {
                addScript(id, "MyLibrary", ScriptKind.MODULE,
                    "local MyLibrary = {}\n\n-- Returns the sum of all numbers in the list.\nfunction MyLibrary.sum(numbers: {number}): number\n    local total = 0\n    for _, n in ipairs(numbers) do\n        total += n\n    end\n    return total\nend\n\nreturn MyLibrary\n")
                addScript(id, "Example", ScriptKind.SERVER,
                    "local MyLibrary = require(game:GetService(\"ReplicatedStorage\").MyLibrary)\n\nprint(MyLibrary.sum({1, 2, 3}))\n")
            }
        }
        return info(id)!!
    }

    fun rename(id: String, newName: String) {
        val dir = requireDir(id)
        val props = readProps(dir) ?: throw ProjectException("Not a project")
        writeProps(dir, cleanName(newName, props.getProperty("name", id)),
            props.getProperty("created")?.toLongOrNull() ?: System.currentTimeMillis(),
            props.getProperty("template", ""))
    }

    fun delete(id: String) {
        val dir = requireDir(id)
        if (!dir.deleteRecursively()) throw ProjectException("Could not delete the project")
    }

    fun duplicate(id: String): ProjectInfo {
        val src = requireDir(id)
        val props = readProps(src) ?: throw ProjectException("Not a project")
        val newName = props.getProperty("name", id) + " copy"
        val newId = uniqueId(newName)
        src.copyRecursively(dirOf(newId), overwrite = false)
        writeProps(dirOf(newId), newName, System.currentTimeMillis(), props.getProperty("template", ""))
        return info(newId)!!
    }

    // ---------------------------------------------------------------- scripts

    fun scripts(id: String): List<ScriptFile> {
        val src = File(requireDir(id), "src")
        return src.walkTopDown()
            .filter { it.isFile && ScriptKind.isScriptFile(it.name) }
            .map { toScript(it) }
            .sortedWith(compareBy({ it.kind.ordinal }, { it.name.lowercase() }))
            .toList()
    }

    /** The most recently edited scripts across every project: (project, script). */
    fun recentScripts(limit: Int = 6): List<Pair<ProjectInfo, ScriptFile>> {
        val result = ArrayList<Pair<ProjectInfo, ScriptFile>>()
        for (p in list()) for (s in scripts(p.id)) result.add(p to s)
        return result.sortedByDescending { it.second.modified }.take(limit)
    }

    fun addScript(id: String, name: String, kind: ScriptKind, content: String = kind.template): ScriptFile {
        val dir = File(requireDir(id), "src/${kind.folder}").also { it.mkdirs() }
        val base = cleanName(name, "NewScript")
        var file = File(dir, base + kind.suffix)
        var n = 2
        while (file.exists()) { file = File(dir, "$base$n${kind.suffix}"); n++ }
        writeText(file, content)
        return toScript(file)
    }

    fun readScript(script: ScriptFile): String = script.file.readText(Charsets.UTF_8)

    /** Writes through a temp file so a crash mid-save can't corrupt the script. */
    fun saveScript(script: ScriptFile, content: String) = writeText(script.file, content)

    fun renameScript(script: ScriptFile, newName: String): ScriptFile {
        val base = cleanName(newName, script.name)
        val target = File(script.file.parentFile, base + script.kind.suffix)
        if (target == script.file) return script
        if (target.exists()) throw ProjectException("A script named \"$base\" already exists here")
        if (!script.file.renameTo(target)) throw ProjectException("Could not rename the script")
        return toScript(target)
    }

    fun deleteScript(script: ScriptFile) {
        if (!script.file.delete()) throw ProjectException("Could not delete the script")
    }

    /** Imports text as a script; the kind is guessed from [fileName]'s suffix. */
    fun importScript(id: String, fileName: String, content: String): ScriptFile {
        val kind = ScriptKind.fromFileName(fileName)
        val base = fileName.removeSuffix(".luau").removeSuffix(".lua").removeSuffix(".server").removeSuffix(".client")
        return addScript(id, base, kind, content)
    }

    // ---------------------------------------------------------------- zip export / import / backup

    fun exportZip(id: String, out: OutputStream) {
        val dir = requireDir(id)
        ZipOutputStream(out).use { zip -> zipDir(dir, dir, zip) }
    }

    /**
     * Imports a zip made by [exportZip] (or any zip of Luau files). Entries are extracted into a
     * new project; paths that would escape the project folder are rejected.
     */
    fun importZip(input: InputStream, fallbackName: String): ProjectInfo {
        val tmp = File(root, ".import-${System.nanoTime()}").also { it.mkdirs() }
        try {
            var total = 0L
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val target = File(tmp, entry.name)
                    if (!target.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) {
                        throw ProjectException("The zip contains an unsafe path: ${entry.name}")
                    }
                    if (entry.isDirectory) { target.mkdirs(); continue }
                    target.parentFile?.mkdirs()
                    target.outputStream().use { o ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val r = zip.read(buf)
                            if (r < 0) break
                            total += r
                            if (total > MAX_IMPORT_BYTES) throw ProjectException("The zip is too large to import")
                            o.write(buf, 0, r)
                        }
                    }
                }
            }
            val props = readProps(tmp)
            val name = cleanName(props?.getProperty("name") ?: fallbackName.removeSuffix(".zip"), "Imported Project")
            val id = uniqueId(name)
            val dest = dirOf(id)
            if (props != null) {
                if (!tmp.renameTo(dest)) { tmp.copyRecursively(dest); tmp.deleteRecursively() }
            } else {
                // Plain zip of files: put everything under src/ and give it a properties file.
                val src = File(dest, "src")
                src.parentFile?.mkdirs()
                if (!tmp.renameTo(src)) { tmp.copyRecursively(src); tmp.deleteRecursively() }
                writeProps(dest, name, System.currentTimeMillis(), "IMPORTED")
            }
            if (info(id)?.scriptCount == 0) {
                dest.deleteRecursively()
                throw ProjectException("No Luau scripts (.lua/.luau) were found in that zip")
            }
            return info(id)!!
        } finally {
            if (tmp.exists()) tmp.deleteRecursively()
        }
    }

    /** Snapshots the project into `.backups/<id>/<timestamp>.zip` and prunes old snapshots. */
    fun backup(id: String): File {
        val dir = requireDir(id)
        val target = File(backupsRoot, id).also { it.mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
        val file = File(target, "$stamp.zip")
        file.outputStream().use { exportZipTo(dir, it) }
        val all = (target.listFiles { f -> f.name.endsWith(".zip") } ?: emptyArray()).sortedBy { it.name }
        for (old in all.dropLast(maxBackups)) old.delete()
        return file
    }

    fun backups(id: String): List<File> =
        (File(backupsRoot, id).listFiles { f -> f.name.endsWith(".zip") } ?: emptyArray()).sortedByDescending { it.name }

    /** Restores a backup as a **new** project so the current one is never overwritten. */
    fun restoreBackup(backup: File): ProjectInfo = backup.inputStream().use { importZip(it, backup.parentFile?.name ?: "Restored") }

    fun totalBytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    // ---------------------------------------------------------------- internals

    private fun exportZipTo(dir: File, out: OutputStream) = ZipOutputStream(out).use { zipDir(dir, dir, it) }

    private fun zipDir(base: File, dir: File, zip: ZipOutputStream) {
        for (f in (dir.listFiles() ?: emptyArray()).sortedBy { it.name }) {
            if (f.isDirectory) zipDir(base, f, zip)
            else {
                zip.putNextEntry(ZipEntry(f.relativeTo(base).path.replace(File.separatorChar, '/')))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun toScript(file: File): ScriptFile {
        val kind = ScriptKind.fromFileName(file.name)
        val name = file.name.removeSuffix(".luau").removeSuffix(".lua").removeSuffix(".server").removeSuffix(".client")
        return ScriptFile(file, kind, name)
    }

    private fun dirOf(id: String): File {
        require(!id.contains('/') && !id.contains('\\') && !id.startsWith(".")) { "Bad project id" }
        return File(root, id)
    }

    private fun requireDir(id: String): File = dirOf(id).also { if (!it.isDirectory) throw ProjectException("Project not found") }

    private fun uniqueId(name: String): String {
        val slug = name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "project" }.take(40)
        var id = slug
        var n = 2
        while (File(root, id).exists()) { id = "$slug-$n"; n++ }
        return id
    }

    private fun cleanName(name: String, fallback: String): String =
        name.replace(Regex("[^A-Za-z0-9_ .-]"), "_").trim().trim('.').take(60).ifEmpty { fallback }

    private fun readProps(dir: File): Properties? {
        val f = File(dir, PROPS)
        if (!f.isFile) return null
        return Properties().also { p -> f.reader(Charsets.UTF_8).use { p.load(it) } }
    }

    private fun writeProps(dir: File, name: String, created: Long, template: String) {
        dir.mkdirs()
        val p = Properties()
        p.setProperty("name", name)
        p.setProperty("created", created.toString())
        p.setProperty("template", template)
        writeAtomic(File(dir, PROPS)) { out -> out.writer(Charsets.UTF_8).use { p.store(it, null) } }
    }

    private fun writeText(file: File, content: String) =
        writeAtomic(file) { out -> out.write(content.toByteArray(Charsets.UTF_8)) }

    private fun writeAtomic(file: File, block: (OutputStream) -> Unit) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use { block(it) }
        if (!tmp.renameTo(file)) { file.delete(); if (!tmp.renameTo(file)) throw ProjectException("Could not write ${file.name}") }
    }

    companion object {
        const val PROPS = "project.properties"
        const val MAX_IMPORT_BYTES = 200L * 1024 * 1024
    }
}
