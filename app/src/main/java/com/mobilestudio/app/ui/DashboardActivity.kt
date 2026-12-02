package com.mobilestudio.app.ui

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.mobilestudio.app.core.AppSettings
import com.mobilestudio.app.core.ProjectException
import com.mobilestudio.app.core.ProjectInfo
import com.mobilestudio.app.core.ProjectStore
import com.mobilestudio.app.core.ProjectTemplate
import java.util.concurrent.Executors

/**
 * The home screen: welcome, project templates, recent projects (with rename / duplicate / export /
 * backup / delete), recently edited scripts and developer resources.
 */
class DashboardActivity : AppCompatActivity() {
    private lateinit var settings: AppSettings
    private lateinit var palette: Palette
    private lateinit var store: ProjectStore
    private lateinit var page: ScrollView
    private lateinit var content: LinearLayout
    private val io = Executors.newSingleThreadExecutor()
    private var pendingExportId: String? = null

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFrom(uri)
    }
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = pendingExportId
        if (uri != null && id != null) exportTo(id, uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)
        palette = Palette.from(settings)
        store = ProjectStore(settings.projectsRoot)

        page = ScrollView(this).apply {
            background = Ui.pageBackground(palette)
            isFillViewport = true
        }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val pad = Ui.dp(this, 16)
        content.setPadding(pad, pad, pad, pad * 2)
        page.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(page)
        Ui.applyInsets(this, page, palette)
    }

    override fun onResume() {
        super.onResume()
        // Settings may have changed (theme / accent) while we were away.
        val fresh = Palette.from(settings)
        if (fresh.mode != palette.mode || fresh.accent != palette.accent) {
            palette = fresh
            page.background = Ui.pageBackground(palette)
            Ui.applyInsets(this, page, palette)
        }
        render()
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }

    // ------------------------------------------------------------------ rendering

    private fun render() {
        content.removeAllViews()
        val projects = store.list()
        val wide = resources.displayMetrics.widthPixels / resources.displayMetrics.density >= 600

        header()
        hero(projects.isEmpty())
        sectionTitle("Start from a template")
        templates()

        sectionTitle("Recent projects")
        if (projects.isEmpty()) {
            content.addView(note("No projects yet. Create one from a template above, or import a .zip."))
        } else {
            var i = 0
            while (i < projects.size) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                val count = if (wide) 2 else 1
                for (c in 0 until count) {
                    val p = projects.getOrNull(i + c)
                    val cell = if (p != null) projectCard(p) else View(this)
                    row.addView(cell, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also {
                        it.setMargins(0, 0, if (c < count - 1) Ui.dp(this, 10) else 0, Ui.dp(this, 10))
                    })
                }
                content.addView(row)
                i += count
            }
        }

        val recent = store.recentScripts(5)
        if (recent.isNotEmpty()) {
            sectionTitle("Recently edited scripts")
            for ((project, script) in recent) {
                val row = card().apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(Ui.dp(context, 14), Ui.dp(context, 10), Ui.dp(context, 14), Ui.dp(context, 10))
                    isClickable = true
                    setOnClickListener { openEditor(project.id, script.file.absolutePath) }
                }
                row.addView(Ui.text(this, "${script.name}  ·  ${script.kind.label}", 15f, palette.text, true))
                row.addView(Ui.text(this, "${project.name} · ${relative(script.modified)}", 12f, palette.textDim))
                content.addView(row, Ui.lp().also { it.setMargins(0, 0, 0, Ui.dp(this, 8)) })
            }
        }

        sectionTitle("Developer resources")
        resource("Roblox Creator Documentation", "Engine API reference and guides", "https://create.roblox.com/docs")
        resource("Luau language", "Syntax, types and the standard library", "https://luau.org/")
        resource("Roblox Developer Forum", "Ask questions and share work", "https://devforum.roblox.com/")

        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "" }
        content.addView(
            Ui.text(this, "Mobile Studio $version · Not affiliated with Roblox Corporation", 11f, palette.textDim).apply { gravity = Gravity.CENTER },
            Ui.lp().also { it.setMargins(0, Ui.dp(this, 20), 0, 0) },
        )
    }

    private fun header() {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(Ui.text(this, "Mobile Studio", 26f, palette.text, true))
        titles.addView(Ui.text(this, "Roblox Development Environment", 13f, palette.textDim))
        row.addView(titles, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(Ui.button(this, palette, "Settings") { startActivity(Intent(this, SettingsActivity::class.java)) })
        content.addView(row, Ui.lp().also { it.setMargins(0, 0, 0, Ui.dp(this, 14)) })
    }

    private fun hero(empty: Boolean) {
        val box = card().apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 18), Ui.dp(context, 16), Ui.dp(context, 18), Ui.dp(context, 16))
        }
        box.addView(Ui.text(this, if (empty) "Welcome to Mobile Studio" else "Welcome back", 18f, palette.text, true))
        box.addView(
            Ui.text(this, "Write Luau scripts for Roblox on your phone. Projects are plain files you can export as a .zip.", 13f, palette.textDim),
            Ui.lp().also { it.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 12)) },
        )
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Ui.button(this, palette, "New project", filled = true) { askNewProject(ProjectTemplate.EMPTY) }, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also { it.setMargins(0, 0, Ui.dp(this, 8), 0) })
        buttons.addView(Ui.button(this, palette, "Import project") { importLauncher.launch(arrayOf("*/*")) }, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(buttons)
        content.addView(box, Ui.lp().also { it.setMargins(0, 0, 0, Ui.dp(this, 6)) })
    }

    private fun templates() {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (t in ProjectTemplate.values()) {
            val c = card().apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(context, 14), Ui.dp(context, 12), Ui.dp(context, 14), Ui.dp(context, 12))
                isClickable = true
                setOnClickListener { askNewProject(t) }
            }
            c.addView(Ui.text(this, t.label, 15f, palette.text, true))
            c.addView(Ui.text(this, t.description, 12f, palette.textDim).apply { maxWidth = Ui.dp(context, 200) })
            row.addView(c, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).also { it.setMargins(0, 0, Ui.dp(this, 10), 0) })
        }
        scroll.addView(row)
        content.addView(scroll)
    }

    private fun projectCard(p: ProjectInfo): View {
        val c = card().apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 12), Ui.dp(context, 12), Ui.dp(context, 8), Ui.dp(context, 12))
            isClickable = true
            setOnClickListener { openEditor(p.id, null) }
        }
        // Thumbnail: a gradient tile in a colour derived from the project name, with its initial.
        val hue = (kotlin.math.abs(p.name.hashCode()) % 360).toFloat()
        val thumb = TextView(this).apply {
            text = p.name.firstOrNull()?.uppercase() ?: "?"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.HSVToColor(floatArrayOf(hue, 0.65f, 0.85f)), Color.HSVToColor(floatArrayOf((hue + 40f) % 360f, 0.75f, 0.55f))),
            ).apply { cornerRadius = Ui.dp(context, 12).toFloat() }
        }
        c.addView(thumb, Ui.lp(Ui.dp(this, 56), Ui.dp(this, 56)).also { it.setMargins(0, 0, Ui.dp(this, 12), 0) })

        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        info.addView(Ui.text(this, p.name, 16f, palette.text, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        info.addView(Ui.text(this, "Modified ${relative(p.modified)}", 12f, palette.textDim))
        info.addView(Ui.text(this, "${Formatter.formatShortFileSize(this, p.sizeBytes)} · ${p.scriptCount} script${if (p.scriptCount == 1) "" else "s"}", 12f, palette.textDim))
        c.addView(info, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        c.addView(Ui.button(this, palette, "Open", filled = true) { openEditor(p.id, null) })
        val more = Ui.button(this, palette, "⋮") { }
        more.setOnClickListener { projectMenu(more, p) }
        c.addView(more, Ui.lp().also { it.setMargins(Ui.dp(this, 6), 0, 0, 0) })
        return c
    }

    private fun projectMenu(anchor: View, p: ProjectInfo) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "Rename")
        m.menu.add(0, 2, 1, "Duplicate")
        m.menu.add(0, 3, 2, "Export as .zip")
        m.menu.add(0, 4, 3, "Back up now")
        if (store.backups(p.id).isNotEmpty()) m.menu.add(0, 5, 4, "Restore latest backup as new project")
        m.menu.add(0, 6, 5, "Delete")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> askRename(p)
                2 -> background("Duplicating…") { store.duplicate(p.id) }
                3 -> { pendingExportId = p.id; exportLauncher.launch(p.id + ".zip") }
                4 -> background("Backing up…", "Backup saved") { store.backup(p.id) }
                5 -> background("Restoring…", "Restored as a new project") { store.restoreBackup(store.backups(p.id).first()) }
                6 -> confirmDelete(p)
            }
            true
        }
        m.show()
    }

    // ------------------------------------------------------------------ actions

    private fun askNewProject(template: ProjectTemplate) {
        val input = Ui.edit(this, palette, "Project name", "My ${template.label.lowercase().replaceFirstChar { it.uppercase() }}")
        AlertDialog.Builder(this)
            .setTitle("New ${template.label.lowercase()}")
            .setView(wrap(input))
            .setPositiveButton("Create") { _, _ ->
                try {
                    val p = store.create(input.text.toString(), template)
                    openEditor(p.id, null)
                } catch (e: ProjectException) { toast(e.message) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun askRename(p: ProjectInfo) {
        val input = Ui.edit(this, palette, "Project name", p.name)
        AlertDialog.Builder(this)
            .setTitle("Rename project")
            .setView(wrap(input))
            .setPositiveButton("Rename") { _, _ ->
                try { store.rename(p.id, input.text.toString()); render() } catch (e: ProjectException) { toast(e.message) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDelete(p: ProjectInfo) {
        AlertDialog.Builder(this)
            .setTitle("Delete \"${p.name}\"?")
            .setMessage("The project's files are removed from this device. Backups you made are kept. Export it first if you may need it again.")
            .setPositiveButton("Delete") { _, _ ->
                try { store.delete(p.id); render() } catch (e: ProjectException) { toast(e.message) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun importFrom(uri: Uri) {
        val name = displayName(uri) ?: "Imported project"
        val lower = name.lowercase()
        when {
            lower.endsWith(".rbxl") || lower.endsWith(".rbxlx") || lower.endsWith(".rbxm") || lower.endsWith(".rbxmx") ->
                AlertDialog.Builder(this)
                    .setTitle("Roblox place files aren't supported yet")
                    .setMessage("Reading .rbxl/.rbxlx files needs a Roblox file parser, which is planned for the next phase. For now you can import a .zip of Luau scripts (for example one exported from this app or from a Rojo project).")
                    .setPositiveButton("OK", null)
                    .show()
            lower.endsWith(".zip") ->
                background("Importing…", "Project imported") {
                    contentResolver.openInputStream(uri)?.use { store.importZip(it, name) } ?: throw ProjectException("Could not open the file")
                }
            else -> toast("Choose a .zip project file")
        }
    }

    private fun exportTo(id: String, uri: Uri) {
        background("Exporting…", "Exported") {
            contentResolver.openOutputStream(uri)?.use { store.exportZip(id, it) } ?: throw ProjectException("Could not write the file")
        }
    }

    /** Runs [work] off the UI thread, then refreshes the list and reports success or failure. */
    private fun background(start: String, done: String? = null, work: () -> Unit) {
        toast(start)
        io.execute {
            val error = try { work(); null } catch (e: Exception) { e.message ?: e.javaClass.simpleName }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (error != null) toast(error) else if (done != null) toast(done)
                render()
            }
        }
    }

    private fun openEditor(projectId: String, scriptPath: String?) {
        startActivity(Intent(this, EditorActivity::class.java).apply {
            putExtra(EditorActivity.EXTRA_PROJECT, projectId)
            if (scriptPath != null) putExtra(EditorActivity.EXTRA_SCRIPT, scriptPath)
        })
    }

    // ------------------------------------------------------------------ small helpers

    private fun card() = LinearLayout(this).apply { background = Ui.glass(context, palette) }

    private fun wrap(v: View): View = LinearLayout(this).apply {
        setPadding(Ui.dp(context, 20), Ui.dp(context, 8), Ui.dp(context, 20), 0)
        addView(v, Ui.lp())
    }

    private fun sectionTitle(s: String) {
        content.addView(Ui.text(this, s, 16f, palette.text, true), Ui.lp().also { it.setMargins(0, Ui.dp(this, 18), 0, Ui.dp(this, 8)) })
    }

    private fun note(s: String) = Ui.text(this, s, 13f, palette.textDim)

    private fun resource(title: String, subtitle: String, url: String) {
        val row = card().apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 14), Ui.dp(context, 10), Ui.dp(context, 14), Ui.dp(context, 10))
            isClickable = true
            setOnClickListener {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) { toast("No browser found") }
            }
        }
        row.addView(Ui.text(this, title, 15f, palette.text, true))
        row.addView(Ui.text(this, subtitle, 12f, palette.textDim))
        content.addView(row, Ui.lp().also { it.setMargins(0, 0, 0, Ui.dp(this, 8)) })
    }

    private fun relative(time: Long): CharSequence =
        DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)

    private fun displayName(uri: Uri): String? =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun toast(s: String?) { Toast.makeText(this, s ?: "Something went wrong", Toast.LENGTH_SHORT).show() }
}
