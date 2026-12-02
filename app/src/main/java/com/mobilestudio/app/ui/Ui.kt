package com.mobilestudio.app.ui

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** Small view-building helpers shared by every screen (the UI is built in code, no XML layouts). */
object Ui {
    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun rounded(fill: Int, radiusPx: Int, stroke: Int = 0, strokePx: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radiusPx.toFloat()
            if (strokePx > 0) setStroke(strokePx, stroke)
        }

    /** A translucent "glass" panel background. */
    fun glass(ctx: Context, p: Palette, radiusDp: Int = 16): GradientDrawable =
        rounded(p.glass, dp(ctx, radiusDp), p.glassBorder, maxOf(1, dp(ctx, 1)))

    fun pageBackground(p: Palette): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(p.backgroundTop, p.background)).apply { gradientType = GradientDrawable.LINEAR_GRADIENT }

    fun text(ctx: Context, s: CharSequence, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(ctx).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    /** A tappable pill button. [filled] uses the accent colour; otherwise a glass outline. */
    fun button(ctx: Context, p: Palette, label: String, filled: Boolean = false, onClick: () -> Unit): TextView =
        TextView(ctx).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(if (filled) p.onAccent else p.text)
            background = if (filled) rounded(p.accent, dp(ctx, 12))
            else rounded(p.glass, dp(ctx, 12), p.glassBorder, 2)
            setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10))
            minimumHeight = dp(ctx, 40)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    fun edit(ctx: Context, p: Palette, hint: String, value: String = ""): EditText =
        EditText(ctx).apply {
            setHint(hint)
            setText(value)
            setSingleLine(true)
            setTextColor(p.text)
            setHintTextColor(p.textDim)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = rounded(p.glass, dp(ctx, 10), p.glassBorder, 2)
            setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8))
        }

    fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight)

    fun margins(v: View, ctx: Context, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) {
        val params = (v.layoutParams as? ViewGroup.MarginLayoutParams) ?: return
        params.setMargins(dp(ctx, l), dp(ctx, t), dp(ctx, r), dp(ctx, b))
        v.layoutParams = params
    }

    /**
     * Android 15+ draws apps edge-to-edge, so keep content clear of the status bar, navigation bar
     * and keyboard by padding [root] with the system insets, and match the status-bar icon colour.
     */
    fun applyInsets(activity: Activity, root: View, p: Palette) {
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        val c = WindowCompat.getInsetsController(activity.window, root)
        c.isAppearanceLightStatusBars = p.isLight
        c.isAppearanceLightNavigationBars = p.isLight
    }
}
