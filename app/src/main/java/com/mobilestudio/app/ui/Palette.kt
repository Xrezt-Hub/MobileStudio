package com.mobilestudio.app.ui

import android.graphics.Color
import com.mobilestudio.app.core.AppSettings

/** All colours the UI uses, derived from the theme mode (dark / light / AMOLED) and the accent. */
class Palette(val mode: String, val accent: Int) {
    val isLight = mode == "light"
    val isAmoled = mode == "amoled"

    val background: Int = when { isLight -> 0xFFF1F4F9.toInt(); isAmoled -> 0xFF000000.toInt(); else -> 0xFF0E1116.toInt() }
    /** Second colour of the dashboard's background gradient. */
    val backgroundTop: Int = when { isLight -> 0xFFDCE6F7.toInt(); isAmoled -> 0xFF050912.toInt(); else -> 0xFF172033.toInt() }
    /** Translucent "glass" panel fill and its hairline border. */
    val glass: Int = when { isLight -> 0xB3FFFFFF.toInt(); isAmoled -> 0x14FFFFFF; else -> 0x1AFFFFFF }
    val glassBorder: Int = if (isLight) 0x26000000 else 0x26FFFFFF
    val text: Int = if (isLight) 0xFF141821.toInt() else 0xFFE8EBF2.toInt()
    val textDim: Int = if (isLight) 0xFF5C6577.toInt() else 0xFF8E97AB.toInt()
    val danger: Int = 0xFFE5534B.toInt()
    val onAccent: Int = if (luminance(accent) > 0.6) 0xFF0B0E14.toInt() else 0xFFFFFFFF.toInt()

    // Editor
    val editorBackground: Int = when { isLight -> 0xFFFAFBFD.toInt(); isAmoled -> 0xFF000000.toInt(); else -> 0xFF12161D.toInt() }
    val gutterBackground: Int = when { isLight -> 0xFFEEF1F6.toInt(); isAmoled -> 0xFF0A0C10.toInt(); else -> 0xFF0E1218.toInt() }
    val gutterText: Int = if (isLight) 0xFF9AA2B2.toInt() else 0xFF566074.toInt()
    val synText: Int = if (isLight) 0xFF383A42.toInt() else 0xFFABB2BF.toInt()
    val synKeyword: Int = if (isLight) 0xFFA626A4.toInt() else 0xFFC678DD.toInt()
    val synString: Int = if (isLight) 0xFF3F8F3E.toInt() else 0xFF98C379.toInt()
    val synNumber: Int = if (isLight) 0xFF986801.toInt() else 0xFFD19A66.toInt()
    val synComment: Int = if (isLight) 0xFF9A9CA6.toInt() else 0xFF5C6370.toInt()
    val synBuiltin: Int = if (isLight) 0xFF2F6BE0.toInt() else 0xFF61AFEF.toInt()
    val errorBackground: Int = 0x55E5534B
    val matchBackground: Int = (accent and 0x00FFFFFF) or 0x66000000

    companion object {
        fun from(settings: AppSettings) = Palette(settings.themeMode, settings.accent)

        private fun luminance(c: Int): Double =
            (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0
    }
}
