package com.mobilestudio.app.ui

import android.graphics.Color
import android.os.Bundle
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.mobilestudio.app.StudioApp
import com.mobilestudio.app.core.AppSettings
import com.mobilestudio.app.core.ProjectStore

/** Theme, accent colour, editor, storage and About. Every control writes to [AppSettings]. */
class SettingsActivity : AppCompatActivity() {
    private lateinit var settings: AppSettings
    private lateinit var palette: Palette
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)
        palette = Palette.from(settings)
        val page = ScrollView(this).apply { background = Ui.pageBackground(palette); isFillViewport = true }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 32))
        page.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(page)
        Ui.applyInsets(this, page, palette)
        build()
    }

    private fun build() {
        content.removeAllViews()

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(Ui.button(this, palette, "‹") { finish() })
        top.addView(Ui.text(this, "Settings", 22f, palette.text, true), Ui.lp().also { it.setMargins(Ui.dp(this, 12), 0, 0, 0) })
        content.addView(top)

        // ---- Theme
        section("Theme")
        val modes = listOf("dark" to "Dark", "light" to "Light", "amoled" to "AMOLED")
        content.addView(chipRow(modes.map { (id, label) -> Triple(label, settings.themeMode == id, { setTheme(id) }) }))

        section("Accent colour")
        val accents = listOf(
            "Electric blue" to 0xFF2D7BFF.toInt(), "Violet" to 0xFF8B5CF6.toInt(), "Green" to 0xFF22C55E.toInt(),
            "Orange" to 0xFFF59E0B.toInt(), "Red" to 0xFFEF4444.toInt(), "Pink" to 0xFFEC4899.toInt(),
        )
        content.addView(chipRow(accents.map { (label, c) -> Triple(label, settings.accent == c, { setAccent(c) }) }))
        val hexRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val hex = Ui.edit(this, palette, "Custom colour, e.g. #FF6A00", String.format("#%06X", settings.accent and 0xFFFFFF))
        hexRow.addView(hex, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        hexRow.addView(Ui.button(this, palette, "Apply") {
            try { setAccent(Color.parseColor(hex.text.toString().trim())) } catch (_: IllegalArgumentException) { toast("Use a colour like #FF6A00") }
        }, Ui.lp().also { it.setMargins(Ui.dp(this, 8), 0, 0, 0) })
        content.addView(hexRow, Ui.lp().also { it.setMargins(0, Ui.dp(this, 10), 0, 0) })

        // ---- Editor
        section("Editor")
        slider("Font size", settings.fontSizeSp, 10, 24, "sp") { settings.fontSizeSp = it }
        slider("Autosave delay", settings.autosaveSeconds, 1, 30, "s") { settings.autosaveSeconds = it }
        content.addView(Ui.text(this, "Indent", 14f, palette.text), Ui.lp().also { it.setMargins(0, Ui.dp(this, 12), 0, Ui.dp(this, 6)) })
        content.addView(chipRow(listOf(2, 4).map { n -> Triple("$n spaces", settings.indentSpaces == n, { settings.indentSpaces = n; build() }) }))
        val auto = SwitchCompat(this).apply {
            text = "Autocomplete suggestions"
            setTextColor(palette.text)
            isChecked = settings.autocomplete
            setOnCheckedChangeListener { _, on -> settings.autocomplete = on }
        }
        content.addView(auto, Ui.lp().also { it.setMargins(0, Ui.dp(this, 12), 0, 0) })

        // ---- Storage
        section("Storage")
        val store = ProjectStore(settings.projectsRoot)
        val projects = store.list().size
        content.addView(Ui.text(this, "Projects are stored privately on this device, so no storage permission is needed. Use Export on a project card to save a .zip anywhere.", 13f, palette.textDim))
        content.addView(
            Ui.text(this, "$projects project${if (projects == 1) "" else "s"} · ${Formatter.formatShortFileSize(this, store.totalBytes())} used (including backups)", 13f, palette.text),
            Ui.lp().also { it.setMargins(0, Ui.dp(this, 6), 0, 0) },
        )

        // ---- About
        section("About")
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "" }
        content.addView(Ui.text(this, "Mobile Studio", 16f, palette.text, true))
        content.addView(Ui.text(this, "Roblox Development Environment", 13f, palette.textDim))
        content.addView(Ui.text(this, "Version $version", 13f, palette.textDim))
        content.addView(
            Ui.text(this, "Not affiliated with, endorsed by, or sponsored by Roblox Corporation. \"Roblox\" is a trademark of Roblox Corporation.", 12f, palette.textDim),
            Ui.lp().also { it.setMargins(0, Ui.dp(this, 8), 0, 0) },
        )
    }

    private fun setTheme(mode: String) {
        settings.themeMode = mode
        StudioApp.applyNightMode(mode)
        palette = Palette.from(settings)
        recreate()
    }

    private fun setAccent(color: Int) {
        settings.accent = color or 0xFF000000.toInt()
        recreate()
    }

    private fun section(s: String) {
        content.addView(Ui.text(this, s, 16f, palette.text, true), Ui.lp().also { it.setMargins(0, Ui.dp(this, 22), 0, Ui.dp(this, 8)) })
    }

    private fun chipRow(items: List<Triple<String, Boolean, () -> Unit>>): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        var width = 0
        val max = resources.displayMetrics.widthPixels - Ui.dp(this, 32)
        for ((label, selected, action) in items) {
            val chip = Ui.button(this, palette, label, filled = selected) { action() }
            chip.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            val w = chip.measuredWidth + Ui.dp(this, 8)
            if (width + w > max && row.childCount > 0) {
                wrap.addView(row)
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                width = 0
            }
            row.addView(chip, Ui.lp().also { it.setMargins(0, 0, Ui.dp(this, 8), Ui.dp(this, 8)) })
            width += w
        }
        wrap.addView(row)
        return wrap
    }

    private fun slider(label: String, value: Int, lo: Int, hi: Int, unit: String, onChange: (Int) -> Unit) {
        val valueText = TextView(this).apply { setTextColor(palette.textDim); textSize = 13f; text = "$value $unit" }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        head.addView(Ui.text(this, label, 14f, palette.text), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(valueText)
        content.addView(head, Ui.lp().also { it.setMargins(0, Ui.dp(this, 12), 0, 0) })
        val bar = SeekBar(this).apply {
            this.max = hi - lo
            progress = value - lo
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    valueText.text = "${p + lo} $unit"
                    if (fromUser) onChange(p + lo)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        content.addView(bar, Ui.lp())
    }

    private fun toast(s: String) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show() }
}
