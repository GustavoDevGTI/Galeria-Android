package com.galeria.android

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The colour wheel of "Tema", opened right where it was tapped: the screen behind follows the
 * preview while the finger moves, and nothing changes until "Aplicar".
 */
internal object ThemeColorDialog {
    private const val PREVIEW_REFRESH_DELAY_MS = 60L

    /** [restyle] repaints the screen behind with the current (or previewed) theme. */
    fun show(activity: Activity, restyle: () -> Unit) {
        val prefs = activity.getSharedPreferences(Ui.PREFS, Context.MODE_PRIVATE)
        val initialColor = Ui.themeSeed(activity)
        var selectedColor = initialColor
        var applied = false
        val panel = LinearLayout(activity).apply {
            tag = "theme_color_panel"
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(Ui.bg(activity), 16, activity, Ui.border(activity), 1)
            clipToOutline = true
            Ui.setPadding(this, 20, 18, 12, 8)
        }
        val title = TextView(activity).apply {
            setText(R.string.settings_choose_theme_color)
            textSize = 19f
            setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
        }
        panel.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { marginEnd = Ui.dp(activity, 8) })
        val instruction = TextView(activity).apply {
            setText(R.string.settings_theme_color_instruction)
            textSize = 13f
        }
        panel.addView(instruction, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(activity, 4)
            bottomMargin = Ui.dp(activity, 8)
            marginEnd = Ui.dp(activity, 8)
        })
        val wheel = ThemeColorWheelView(activity).apply {
            tag = ThemeColorWheelView.TAG
            contentDescription = activity.getString(R.string.settings_theme_color_wheel_description)
            setColor(initialColor)
        }
        panel.addView(wheel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 260)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            marginEnd = Ui.dp(activity, 8)
        })

        val dialogRef = arrayOfNulls<AlertDialog>(1)
        val decor = activity.window.decorView
        val refreshScreen = Runnable { if (!activity.isFinishing) restyle() }
        fun repaint() {
            Ui.applySystemBars(activity)
            restyle()
        }
        fun textAction(label: Int, bold: Boolean, onClick: () -> Unit) = TextView(activity).apply {
            setText(label)
            textSize = 15f
            if (bold) setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
            gravity = Gravity.CENTER
            minHeight = Ui.dp(activity, 48)
            isClickable = true
            isFocusable = true
            Ui.setPadding(this, 12, 0, 12, 0)
            setOnClickListener { onClick() }
        }
        val restore = textAction(R.string.settings_theme_restore, false) {
            applied = true
            prefs.edit().remove(Ui.THEME_COLOR_PREF).apply()
            Haptics.perform(activity, Haptics.Effect.CONFIRM)
            Ui.clearThemePreview()
            LauncherIconManager.syncWithPreferences(activity)
            dialogRef[0]?.dismiss()
            repaint()
        }.apply { visibility = if (prefs.contains(Ui.THEME_COLOR_PREF)) View.VISIBLE else View.GONE }
        val cancel = textAction(R.string.action_cancel, false) { dialogRef[0]?.dismiss() }
        val confirm = textAction(R.string.settings_theme_apply, true) {
            applied = true
            prefs.edit().putInt(Ui.THEME_COLOR_PREF, selectedColor).apply()
            Haptics.perform(activity, Haptics.Effect.CONFIRM)
            Ui.clearThemePreview()
            LauncherIconManager.syncWithPreferences(activity)
            dialogRef[0]?.dismiss()
            Ui.toast(activity, activity.getString(R.string.settings_theme_color_applied))
            repaint()
        }
        val actions = LinearLayout(activity).apply {
            tag = "theme_color_actions"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(restore)
            addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(cancel)
            addView(confirm, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = Ui.dp(activity, 4) })
        }
        panel.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(activity, 12)
            marginStart = -Ui.dp(activity, 12)
        })

        // The screen behind follows the preview, at most once per short pause while dragging.
        fun applyPreview(color: Int) {
            selectedColor = Ui.normalizeThemeSeed(color)
            Ui.setThemePreview(selectedColor)
            decor.removeCallbacks(refreshScreen)
            decor.postDelayed(refreshScreen, PREVIEW_REFRESH_DELAY_MS)
            Ui.applySystemBars(activity)
            val bg = Ui.bg(activity)
            panel.background = Ui.rounded(bg, 16, activity, Ui.border(activity), 1)
            val mainText = Ui.text(activity)
            title.setTextColor(mainText)
            instruction.setTextColor(Ui.muted(activity))
            val accent = Ui.accent(activity)
            val confirmColor = if (ThemeToneRules.contrastRatio(accent, bg) >= 4.5) accent else mainText
            listOf(restore to Ui.muted(activity), cancel to mainText, confirm to confirmColor).forEach { (action, color) ->
                action.setTextColor(color)
                action.background = android.graphics.drawable.RippleDrawable(
                    ColorStateList.valueOf((mainText and 0x00FFFFFF) or 0x22000000), null,
                    Ui.rounded(android.graphics.Color.WHITE, 10, activity))
            }
        }
        wheel.onColorChanged = ::applyPreview
        applyPreview(initialColor)

        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            addView(panel)
        }
        dialogRef[0] = AlertDialog.Builder(activity).setView(scroll).create()
        dialogRef[0]?.setOnDismissListener {
            decor.removeCallbacks(refreshScreen)
            Ui.clearThemePreview()
            if (!applied && !activity.isFinishing) repaint()
        }
        dialogRef[0]?.let { Ui.showCenteredPanel(it) }
    }
}
