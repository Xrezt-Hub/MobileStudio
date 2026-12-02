package com.mobilestudio.app.core

import android.content.Context
import android.content.SharedPreferences
import java.io.File

/** User preferences, stored in SharedPreferences. */
class AppSettings(private val context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** "dark", "light" or "amoled". */
    var themeMode: String
        get() = prefs.getString("theme", "dark") ?: "dark"
        set(v) { prefs.edit().putString("theme", v).apply() }

    /** ARGB accent colour. Default: electric blue. */
    var accent: Int
        get() = prefs.getInt("accent", DEFAULT_ACCENT)
        set(v) { prefs.edit().putInt("accent", v).apply() }

    var fontSizeSp: Int
        get() = prefs.getInt("fontSize", 14).coerceIn(10, 24)
        set(v) { prefs.edit().putInt("fontSize", v.coerceIn(10, 24)).apply() }

    var autosaveSeconds: Int
        get() = prefs.getInt("autosave", 2).coerceIn(1, 30)
        set(v) { prefs.edit().putInt("autosave", v.coerceIn(1, 30)).apply() }

    var autocomplete: Boolean
        get() = prefs.getBoolean("autocomplete", true)
        set(v) { prefs.edit().putBoolean("autocomplete", v).apply() }

    var indentSpaces: Int
        get() = if (prefs.getInt("indent", 4) == 2) 2 else 4
        set(v) { prefs.edit().putInt("indent", if (v == 2) 2 else 4).apply() }

    /** Where projects are stored: app-private storage, no permission needed. */
    val projectsRoot: File get() = File(context.applicationContext.filesDir, "projects")

    companion object {
        const val DEFAULT_ACCENT = 0xFF2D7BFF.toInt()
    }
}
