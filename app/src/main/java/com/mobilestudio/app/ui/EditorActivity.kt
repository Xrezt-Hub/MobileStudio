package com.mobilestudio.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.mobilestudio.app.core.AppSettings
import com.mobilestudio.app.core.ProjectException
import com.mobilestudio.app.core.ProjectStore
import com.mobilestudio.app.core.ScriptFile
import com.mobilestudio.app.core.ScriptKind
import com.mobilestudio.app.luau.Completions
import com.mobilestudio.app.luau.Diagnostic
import com.mobilestudio.app.luau.LuauFormatter
import java.io.File

/**
 * The script editor: tabs for open scripts, a Luau code editor with highlighting, error markers,
 * bracket matching, auto-indent and autocomplete chips, find & replace, formatting, import/export
 * and autosave. Scripts are real files in the project folder; every edit is written back to disk.
 */
class EditorActivity : AppCompatActivity() {
    private lateinit var settings: AppSettings
    private lateinit var palette: Palette
    private lateinit var store: ProjectStore
    private lateinit var projectId: String
    private lateinit var projectName: String

    private lateinit var titleView: TextView
    private lateinit var tabRow: LinearLayout
    private lateinit var tabScroll: HorizontalScrollView
    private lateinit var editor: CodeEditText
    private lateinit var status: TextView
    private lateinit var suggestionRow: LinearLayout
    private lateinit var suggestionScroll: HorizontalScrollView
    private lateinit var findBar: LinearLayout
    private lateinit var findInput: EditText
    private lateinit var replaceInput: EditText
    private lateinit var findInfo: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val tabs = ArrayList<ScriptFile>()
    private var current: ScriptFile? = null
    private var dirty = false
    private var loading = false
    private var diagnostics: List<Diagnostic> = emptyList()

    private val saveRunnable = Runnable { saveCurrent() }
    private val highlightRunnable = Runnable { diagnostics = editor.rehighlight(); updateStatus() }

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importScript(uri)
    }
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) exportScript(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)
        palette = Palette.from(settings)
        store = ProjectStore(settings.projectsRoot)

        val id = intent.getStringExtra(EXTRA_PROJECT)
        val info = id?.let { store.info(it) }
        if (id == null || info == null) {
            Toast.makeText(this, "Project not found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        projectId = id
        projectName = info.name

        buildUi()
        restoreTabs(savedInstanceState)
    }

    // ------------------------------------------------------------------ UI

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.background)
        }

        // Top bar
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6))
        top.addView(Ui.button(this, palette, "‹") { finish() })
        titleView = Ui.text(this, projectName, 15f, palette.text, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        top.addView(titleView, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).also { it.setMargins(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0) })
        top.addView(Ui.button(this, palette, "Find") { toggleFind() })
        val menu = Ui.button(this, palette, "⋯") { }
        menu.setOnClickListener { showMenu(menu) }
        top.addView(menu, Ui.lp().also { it.setMargins(Ui.dp(this, 6), 0, 0, 0) })
        root.addView(top)

        // Tabs
        tabScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabRow.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 4))
        tabScroll.addView(tabRow)
        root.addView(tabScroll)

        // Find & replace (hidden until requested)
        findBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = Ui.glass(context, palette, 12)
        }
        findBar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8))
        findInput = Ui.edit(this, palette, "Find")
        replaceInput = Ui.edit(this, palette, "Replace with")
        findInfo = Ui.text(this, "", 12f, palette.textDim)
        val r1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        r1.addView(findInput, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r1.addView(Ui.button(this, palette, "▲") { findStep(false) }, Ui.lp().also { it.setMargins(Ui.dp(this, 6), 0, 0, 0) })
        r1.addView(Ui.button(this, palette, "▼") { findStep(true) }, Ui.lp().also { it.setMargins(Ui.dp(this, 6), 0, 0, 0) })
        r1.addView(Ui.button(this, palette, "✕") { toggleFind() }, Ui.lp().also { it.setMargins(Ui.dp(this, 6), 0, 0, 0) })
        val r2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        r2.addView(replaceInput, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r2.addView(Ui.button(this, palette, "Replace") { replaceOne() }, Ui.lp().also { it.setMargins(Ui.dp(this, 6), 0, 0, 0) })
        r2.addView(Ui.button(this, palette, "All") { replaceAll() }, Ui.lp().also { it.setMargins(Ui.dp(this, 6), 0, 0, 0) })
        findBar.addView(r1)
        findBar.addView(r2, Ui.lp().also { it.setMargins(0, Ui.dp(this, 6), 0, 0) })
        findBar.addView(findInfo, Ui.lp().also { it.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), 0, 0) })
        root.addView(findBar, Ui.lp().also { it.setMargins(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 6)) })

        // Editor
        editor = CodeEditText(this)
        editor.applyStyle(palette, settings.fontSizeSp)
        editor.indentSpaces = settings.indentSpaces
        editor.onCaretMoved = { updateStatus(); updateSuggestions() }
        editor.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (loading) return
                dirty = true
                handler.removeCallbacks(saveRunnable)
                handler.postDelayed(saveRunnable, settings.autosaveSeconds * 1000L)
                handler.removeCallbacks(highlightRunnable)
                handler.postDelayed(highlightRunnable, 150)
                updateStatus()
                updateSuggestions()
            }
        })
        root.addView(editor, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Status line (tap to jump to the first problem)
        status = Ui.text(this, "", 12f, palette.textDim).apply {
            setPadding(Ui.dp(context, 12), Ui.dp(context, 6), Ui.dp(context, 12), Ui.dp(context, 6))
            setBackgroundColor(palette.gutterBackground)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setOnClickListener { diagnostics.firstOrNull()?.let { d -> editor.requestFocus(); editor.setSelection(d.start.coerceIn(0, editor.length())) } }
        }
        root.addView(status)

        // Autocomplete chips + keyboard toolbar
        suggestionScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; visibility = View.GONE; setBackgroundColor(palette.gutterBackground) }
        suggestionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        suggestionRow.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4))
        suggestionScroll.addView(suggestionRow)
        root.addView(suggestionScroll)
        root.addView(buildToolbar())

        setContentView(root)
        Ui.applyInsets(this, root, palette)
    }

    private fun buildToolbar(): View {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; setBackgroundColor(palette.gutterBackground) }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 6))
        fun key(label: String, action: () -> Unit) {
            row.addView(Ui.button(this, palette, label, onClick = action).apply { minimumWidth = Ui.dp(context, 44) },
                Ui.lp().also { it.setMargins(0, 0, Ui.dp(this, 5), 0) })
        }
        key("Tab") { editor.insert(" ".repeat(settings.indentSpaces)) }
        key("()") { editor.insertPair("(", ")") }
        key("[]") { editor.insertPair("[", "]") }
        key("{}") { editor.insertPair("{", "}") }
        key("\"\"") { editor.insertPair("\"", "\"") }
        key("'") { editor.insert("'") }
        key("=") { editor.insert("=") }
        key(".") { editor.insert(".") }
        key(":") { editor.insert(":") }
        key(",") { editor.insert(",") }
        key("#") { editor.insert("#") }
        key("--") { editor.insert("-- ") }
        key("Paste") { paste() }
        scroll.addView(row)
        return scroll
    }

    // ------------------------------------------------------------------ tabs & files

    private fun restoreTabs(saved: Bundle?) {
        val all = store.scripts(projectId)
        val byPath = all.associateBy { it.file.absolutePath }
        val wanted = ArrayList<String>()
        saved?.getStringArrayList(STATE_TABS)?.let { wanted.addAll(it) }
        intent.getStringExtra(EXTRA_SCRIPT)?.let { if (it !in wanted) wanted.add(it) }
        for (p in wanted) byPath[p]?.let { tabs.add(it) }
        if (tabs.isEmpty()) all.firstOrNull()?.let { tabs.add(it) }
        val start = saved?.getString(STATE_CURRENT) ?: intent.getStringExtra(EXTRA_SCRIPT)
        val target = tabs.firstOrNull { it.file.absolutePath == start } ?: tabs.firstOrNull()
        if (target == null) {
            editor.isEnabled = false // nothing to edit: avoid typing into an unsaved buffer
            toast("This project has no scripts. Use ⋯ → New script.")
            refreshTabs(); updateStatus(); return
        }
        switchTo(target)
    }

    private fun switchTo(script: ScriptFile) {
        saveCurrent()
        current = script
        if (script !in tabs) tabs.add(script)
        editor.isEnabled = true
        loading = true
        try {
            editor.setText(store.readScript(script))
            editor.setSelection(0)
        } catch (e: Exception) {
            toast("Could not open ${script.name}: ${e.message}")
        } finally {
            loading = false
        }
        dirty = false
        diagnostics = editor.rehighlight()
        titleView.text = "$projectName · ${script.name}"
        refreshTabs()
        updateStatus()
        updateSuggestions()
    }

    private fun refreshTabs() {
        tabRow.removeAllViews()
        for (t in tabs) {
            val selected = t == current
            val tab = TextView(this).apply {
                text = "${t.name}  ${tag(t.kind)}"
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(if (selected) palette.onAccent else palette.text)
                background = if (selected) Ui.rounded(palette.accent, Ui.dp(context, 10)) else Ui.glass(context, palette, 10)
                setPadding(Ui.dp(context, 12), Ui.dp(context, 7), Ui.dp(context, 12), Ui.dp(context, 7))
                setOnClickListener { if (t != current) switchTo(t) }
                setOnLongClickListener { closeTab(t); true }
            }
            tabRow.addView(tab, Ui.lp().also { it.setMargins(0, 0, Ui.dp(this, 6), 0) })
        }
    }

    private fun tag(k: ScriptKind) = when (k) { ScriptKind.SERVER -> "S"; ScriptKind.LOCAL -> "L"; ScriptKind.MODULE -> "M" }

    private fun closeTab(t: ScriptFile) {
        if (t == current) saveCurrent()
        tabs.remove(t)
        if (t == current) {
            current = null
            val next = tabs.lastOrNull()
            if (next != null) switchTo(next) else {
                loading = true; editor.setText(""); loading = false; editor.isEnabled = false
                titleView.text = projectName
                refreshTabs(); updateStatus()
            }
        } else refreshTabs()
    }

    private fun saveCurrent() {
        handler.removeCallbacks(saveRunnable)
        val s = current ?: return
        if (!dirty) return
        try {
            store.saveScript(s, editor.text.toString())
            dirty = false
        } catch (e: Exception) {
            toast("Could not save ${s.name}: ${e.message}")
        }
        updateStatus()
    }

    // ------------------------------------------------------------------ menu actions

    private fun showMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "New script…")
        m.menu.add(0, 2, 1, "Open script…")
        m.menu.add(0, 3, 2, "Rename script…")
        m.menu.add(0, 4, 3, "Delete script")
        m.menu.add(0, 5, 4, "Format code")
        m.menu.add(0, 6, 5, "Copy all")
        m.menu.add(0, 7, 6, "Import script…")
        m.menu.add(0, 8, 7, "Export script…")
        m.menu.add(0, 9, 8, "Back up project")
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> askNewScript()
                2 -> askOpenScript()
                3 -> askRenameScript()
                4 -> confirmDeleteScript()
                5 -> formatCode()
                6 -> copyAll()
                7 -> importLauncher.launch(arrayOf("*/*"))
                8 -> current?.let { exportLauncher.launch(it.file.name) } ?: toast("No script open")
                9 -> backup()
            }
            true
        }
        m.show()
    }

    private fun askNewScript() {
        val name = Ui.edit(this, palette, "Script name", "NewScript")
        val group = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val buttons = ScriptKind.values().map { k ->
            RadioButton(this).apply { text = "${k.label} (${k.folder})"; id = View.generateViewId(); setTextColor(palette.text) }.also { group.addView(it) }
        }
        buttons[0].isChecked = true
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 20), Ui.dp(context, 8), Ui.dp(context, 20), 0)
            addView(name, Ui.lp())
            addView(group, Ui.lp().also { it.setMargins(0, Ui.dp(context, 8), 0, 0) })
        }
        AlertDialog.Builder(this)
            .setTitle("New script")
            .setView(box)
            .setPositiveButton("Create") { _, _ ->
                val kind = ScriptKind.values()[buttons.indexOfFirst { it.id == group.checkedRadioButtonId }.coerceAtLeast(0)]
                try { switchTo(store.addScript(projectId, name.text.toString(), kind)) } catch (e: ProjectException) { toast(e.message) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun askOpenScript() {
        val all = store.scripts(projectId)
        if (all.isEmpty()) { toast("This project has no scripts yet"); return }
        AlertDialog.Builder(this)
            .setTitle("Open script")
            .setItems(all.map { "${it.name}  ·  ${it.kind.label}" }.toTypedArray()) { _, i ->
                val s = all[i]
                switchTo(tabs.firstOrNull { it.file == s.file } ?: s)
            }
            .show()
    }

    private fun askRenameScript() {
        val s = current ?: return toast("No script open")
        val input = Ui.edit(this, palette, "Script name", s.name)
        AlertDialog.Builder(this)
            .setTitle("Rename script")
            .setView(LinearLayout(this).apply { setPadding(Ui.dp(context, 20), Ui.dp(context, 8), Ui.dp(context, 20), 0); addView(input, Ui.lp()) })
            .setPositiveButton("Rename") { _, _ ->
                try {
                    saveCurrent()
                    val renamed = store.renameScript(s, input.text.toString())
                    val idx = tabs.indexOf(s)
                    if (idx >= 0) tabs[idx] = renamed
                    current = renamed
                    titleView.text = "$projectName · ${renamed.name}"
                    refreshTabs()
                } catch (e: ProjectException) { toast(e.message) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDeleteScript() {
        val s = current ?: return toast("No script open")
        AlertDialog.Builder(this)
            .setTitle("Delete \"${s.name}\"?")
            .setMessage("This removes the script file from the project.")
            .setPositiveButton("Delete") { _, _ ->
                try {
                    dirty = false
                    store.deleteScript(s)
                    closeTab(s)
                } catch (e: ProjectException) { toast(e.message) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun formatCode() {
        if (current == null) return toast("No script open")
        val ed = editor.text ?: return
        val formatted = LuauFormatter.format(ed.toString(), " ".repeat(settings.indentSpaces))
        if (formatted == ed.toString()) return toast("Already formatted")
        val caret = editor.selectionStart.coerceAtLeast(0)
        ed.replace(0, ed.length, formatted)
        editor.setSelection(caret.coerceIn(0, formatted.length))
        toast("Formatted")
    }

    private fun copyAll() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("script", editor.text.toString()))
        toast("Copied")
    }

    private fun paste() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val item = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
        val s = item?.coerceToText(this)?.toString()
        if (s.isNullOrEmpty()) toast("Clipboard is empty") else editor.insert(s)
    }

    private fun importScript(uri: Uri) {
        try {
            val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "Imported.luau"
            val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: throw ProjectException("Could not open the file")
            switchTo(store.importScript(projectId, name, text))
            toast("Imported $name")
        } catch (e: Exception) { toast(e.message) }
    }

    private fun exportScript(uri: Uri) {
        try {
            saveCurrent()
            val s = current ?: return
            contentResolver.openOutputStream(uri)?.use { it.write(store.readScript(s).toByteArray(Charsets.UTF_8)) }
                ?: throw ProjectException("Could not write the file")
            toast("Exported")
        } catch (e: Exception) { toast(e.message) }
    }

    private fun backup() {
        saveCurrent()
        try {
            store.backup(projectId)
            toast("Backup saved (${store.backups(projectId).size} kept)")
        } catch (e: Exception) { toast(e.message) }
    }

    // ------------------------------------------------------------------ find & replace

    private fun toggleFind() {
        val show = findBar.visibility != View.VISIBLE
        findBar.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            val sel = editor.text?.let { t -> val a = minOf(editor.selectionStart, editor.selectionEnd); val b = maxOf(editor.selectionStart, editor.selectionEnd); if (a in 0 until b && b - a < 80 && !t.substring(a, b).contains('\n')) t.substring(a, b) else null }
            if (sel != null) findInput.setText(sel)
            findInput.requestFocus()
            updateFindCount()
        } else editor.requestFocus()
    }

    private fun updateFindCount() {
        val q = findInput.text.toString()
        if (q.isEmpty()) { findInfo.text = ""; return }
        var n = 0
        val text = editor.text.toString()
        var i = text.indexOf(q, 0, ignoreCase = true)
        while (i >= 0) { n++; i = text.indexOf(q, i + q.length, ignoreCase = true) }
        findInfo.text = if (n == 0) "No matches" else "$n match${if (n == 1) "" else "es"}"
    }

    private fun findStep(forward: Boolean) {
        val q = findInput.text.toString()
        updateFindCount()
        if (q.isEmpty()) return
        val text = editor.text.toString()
        val from = if (forward) maxOf(editor.selectionStart, editor.selectionEnd) else minOf(editor.selectionStart, editor.selectionEnd)
        var idx = if (forward) text.indexOf(q, from, ignoreCase = true) else (if (from - 1 >= 0) text.lastIndexOf(q, from - 1, ignoreCase = true) else -1)
        if (idx < 0) idx = if (forward) text.indexOf(q, 0, ignoreCase = true) else text.lastIndexOf(q, ignoreCase = true) // wrap around
        if (idx < 0) return
        editor.requestFocus()
        editor.setSelection(idx, idx + q.length)
    }

    private fun replaceOne() {
        val q = findInput.text.toString()
        if (q.isEmpty()) return
        val ed = editor.text ?: return
        val a = minOf(editor.selectionStart, editor.selectionEnd)
        val b = maxOf(editor.selectionStart, editor.selectionEnd)
        if (a in 0 until b && ed.substring(a, b).equals(q, ignoreCase = true)) {
            ed.replace(a, b, replaceInput.text.toString())
        }
        findStep(true)
    }

    private fun replaceAll() {
        val q = findInput.text.toString()
        if (q.isEmpty()) return
        val ed = editor.text ?: return
        val src = ed.toString()
        val count = Regex(Regex.escape(q), RegexOption.IGNORE_CASE).findAll(src).count()
        if (count == 0) { findInfo.text = "No matches"; return }
        val out = src.replace(q, replaceInput.text.toString(), ignoreCase = true)
        val caret = editor.selectionStart.coerceAtLeast(0)
        ed.replace(0, ed.length, out)
        editor.setSelection(caret.coerceIn(0, out.length))
        findInfo.text = "Replaced $count"
    }

    // ------------------------------------------------------------------ status & autocomplete

    private fun updateStatus() {
        if (!::status.isInitialized) return
        val sel = editor.selectionStart.coerceAtLeast(0)
        val pos = "Ln ${editor.lineIndexOf(sel) + 1}, Col ${editor.columnOf(sel) + 1}"
        val saved = if (current == null) "" else if (dirty) " · Unsaved" else " · Saved"
        val problems = when {
            (editor.text?.length ?: 0) > CodeEditText.MAX_HIGHLIGHT_CHARS -> " · Large file: highlighting and checks are off"
            diagnostics.isEmpty() -> " · No problems"
            else -> " · ${diagnostics.size} problem${if (diagnostics.size == 1) "" else "s"}: line ${diagnostics[0].line}: ${diagnostics[0].message}"
        }
        status.text = pos + saved + problems
        status.setTextColor(if (diagnostics.isEmpty()) palette.textDim else palette.danger)
    }

    private fun updateSuggestions() {
        if (!::suggestionRow.isInitialized) return
        suggestionRow.removeAllViews()
        if (!settings.autocomplete || current == null || loading) { suggestionScroll.visibility = View.GONE; return }
        val text = editor.text?.toString() ?: ""
        val caret = editor.selectionStart
        if (caret < 0 || editor.selectionStart != editor.selectionEnd) { suggestionScroll.visibility = View.GONE; return }
        val items = Completions.suggest(text, caret)
        if (items.isEmpty()) { suggestionScroll.visibility = View.GONE; return }
        val prefixLen = Completions.prefixAt(text, caret).length
        for (s in items) {
            suggestionRow.addView(
                Ui.button(this, palette, s) { editor.text?.replace(caret - prefixLen, caret, s); editor.setSelection(caret - prefixLen + s.length) },
                Ui.lp().also { it.setMargins(0, 0, Ui.dp(this, 5), 0) },
            )
        }
        suggestionScroll.visibility = View.VISIBLE
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onPause() {
        super.onPause()
        saveCurrent()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        saveCurrent()
        outState.putStringArrayList(STATE_TABS, ArrayList(tabs.map { it.file.absolutePath }))
        outState.putString(STATE_CURRENT, current?.file?.absolutePath)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun toast(s: String?) { Toast.makeText(this, s ?: "Something went wrong", Toast.LENGTH_SHORT).show() }

    companion object {
        const val EXTRA_PROJECT = "project"
        const val EXTRA_SCRIPT = "script"
        private const val STATE_TABS = "tabs"
        private const val STATE_CURRENT = "current"
    }
}
