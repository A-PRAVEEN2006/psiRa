package com.project1.psira

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CompoundButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.cardview.widget.CardView
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.floatingactionbutton.FloatingActionButton

/**
 * Central dynamic theming engine for PsiRa.
 * Supports:
 * - BaseMode (LIGHT, DARK, AMOLED)
 * - AccentPreset (MIDNIGHT, EMERALD, RUBY, COBALT, AMBER, CRIMSON, CUSTOM with hex)
 * - BubbleStyle (ROUNDED, TACTICAL, MINIMAL)
 */
object DynamicThemeEngine {

    private const val PREFS_NAME = "PsiRaPrefs"
    private const val KEY_BASE_MODE = "BASE_MODE"
    private const val KEY_IS_DARK_MODE = "IS_DARK_MODE"
    private const val KEY_APP_THEME = "APP_THEME"
    private const val KEY_CUSTOM_HEX = "CUSTOM_ACCENT_HEX"
    private const val KEY_BUBBLE_STYLE = "BUBBLE_STYLE"
    private const val KEY_UI_STYLE = "UI_STYLE"
    private const val KEY_FONT_STYLE = "APP_FONT_STYLE"
    private const val KEY_BG_STYLE = "APP_BACKGROUND_STYLE"
    private const val KEY_GLOW_ENABLED = "CYBER_GLOW_ENABLED"

    enum class BaseMode(val label: String) {
        LIGHT("Light"),
        DARK("Dark"),
        AMOLED("AMOLED Black");

        companion object {
            fun fromString(value: String?): BaseMode {
                return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: DARK
            }
        }
    }

    enum class AccentPreset(val hex: String, val label: String) {
        MIDNIGHT("#B388FF", "Midnight"),
        EMERALD("#00E676", "Emerald"),
        RUBY("#FF1744", "Ruby"),
        COBALT("#2979FF", "Cobalt"),
        AMBER("#FFB300", "Amber"),
        CRIMSON("#E11D48", "Crimson"),
        CUSTOM("#00E5FF", "Custom");

        companion object {
            fun fromString(value: String?): AccentPreset {
                return when (value?.uppercase()) {
                    "MIDNIGHT" -> MIDNIGHT
                    "EMERALD" -> EMERALD
                    "RUBY" -> RUBY
                    "COBALT" -> COBALT
                    "AMBER", "DESERT" -> AMBER
                    "CRIMSON" -> CRIMSON
                    "CUSTOM" -> CUSTOM
                    else -> MIDNIGHT
                }
            }
        }
    }

    enum class BubbleStyle(val label: String, val description: String) {
        ROUNDED("Rounded", "Soft 18dp pill corners"),
        TACTICAL("Tactical", "Sharp 4dp HUD corners"),
        MINIMAL("Minimal", "Clean 10dp flat outline");

        companion object {
            fun fromString(value: String?): BubbleStyle {
                return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: ROUNDED
            }
        }
    }

    data class ThemePalette(
        val baseMode: BaseMode,
        val accentPreset: AccentPreset,
        val bubbleStyle: BubbleStyle,
        val accentColor: Int,
        val onAccentColor: Int,
        val backgroundColor: Int,
        val surfaceColor: Int,
        val elevatedSurfaceColor: Int,
        val strokeColor: Int,
        val onSurfaceColor: Int,
        val secondaryTextColor: Int,
        val sectionHeaderColor: Int,
        val sentBubbleColor: Int,
        val receivedBubbleColor: Int,
        val isDark: Boolean,
        val fontTypeface: Typeface,
        val uiStyle: String,
        val themeName: String,
        val customHex: String,
        val glowEnabled: Boolean,
        val bgStyle: String
    )

    fun getBaseMode(context: Context): BaseMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_BASE_MODE, null)
        if (!stored.isNullOrBlank()) {
            return BaseMode.fromString(stored)
        }
        val isDark = prefs.getBoolean(KEY_IS_DARK_MODE, true)
        if (!isDark) return BaseMode.LIGHT
        val uiStyle = (prefs.getString(KEY_UI_STYLE, "LIQUID_GLASS") ?: "LIQUID_GLASS").uppercase()
        val bgStyle = (prefs.getString(KEY_BG_STYLE, "COSMOS_NEBULA") ?: "COSMOS_NEBULA").uppercase()
        return if (uiStyle == "OLED" || uiStyle == "OLED_STEALTH" || bgStyle == "OLED_BLACK") {
            BaseMode.AMOLED
        } else {
            BaseMode.DARK
        }
    }

    fun getAccentPreset(context: Context): AccentPreset {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AccentPreset.fromString(prefs.getString(KEY_APP_THEME, "MIDNIGHT"))
    }

    fun getBubbleStyle(context: Context): BubbleStyle {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return BubbleStyle.fromString(prefs.getString(KEY_BUBBLE_STYLE, "ROUNDED"))
    }

    fun getCustomHex(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return normalizeHex(prefs.getString(KEY_CUSTOM_HEX, "#00E5FF") ?: "#00E5FF")
    }

    fun saveTheme(
        context: Context,
        baseMode: BaseMode,
        accentPreset: AccentPreset,
        customHex: String,
        bubbleStyle: BubbleStyle
    ) {
        val normalizedHex = normalizeHex(customHex)
        val isDark = baseMode != BaseMode.LIGHT
        val uiStyle = when (baseMode) {
            BaseMode.LIGHT -> "MINIMAL_LIGHT"
            BaseMode.DARK -> "LIQUID_GLASS"
            BaseMode.AMOLED -> "OLED_STEALTH"
        }
        val bgStyle = when (baseMode) {
            BaseMode.LIGHT -> "LIGHT_CLEAN"
            BaseMode.DARK -> "COSMOS_NEBULA"
            BaseMode.AMOLED -> "OLED_BLACK"
        }

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_BASE_MODE, baseMode.name)
            putBoolean(KEY_IS_DARK_MODE, isDark)
            putString(KEY_APP_THEME, accentPreset.name)
            putString(KEY_CUSTOM_HEX, normalizedHex)
            putString(KEY_BUBBLE_STYLE, bubbleStyle.name)
            putString(KEY_UI_STYLE, uiStyle)
            putString(KEY_BG_STYLE, bgStyle)
        }
        syncNightMode(context)
    }

    fun syncNightMode(context: Context) {
        val targetNightMode = when (getBaseMode(context)) {
            BaseMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            BaseMode.DARK, BaseMode.AMOLED -> AppCompatDelegate.MODE_NIGHT_YES
        }
        if (AppCompatDelegate.getDefaultNightMode() != targetNightMode) {
            AppCompatDelegate.setDefaultNightMode(targetNightMode)
        }
    }

    fun getThemeSignature(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val baseMode = getBaseMode(context).name
        val themeName = (prefs.getString(KEY_APP_THEME, "MIDNIGHT") ?: "MIDNIGHT").uppercase()
        val customHex = getCustomHex(context)
        val bubbleStyle = getBubbleStyle(context).name
        val fontStyle = prefs.getString(KEY_FONT_STYLE, "SYSTEM_SANS") ?: "SYSTEM_SANS"
        val glow = prefs.getBoolean(KEY_GLOW_ENABLED, true)
        return "$baseMode|$themeName|$customHex|$bubbleStyle|$fontStyle|$glow"
    }

    fun getAccentColor(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val themeName = (prefs.getString(KEY_APP_THEME, "MIDNIGHT") ?: "MIDNIGHT").uppercase()
        val customHex = prefs.getString(KEY_CUSTOM_HEX, "#00E5FF") ?: "#00E5FF"
        return resolveAccentColor(themeName, customHex)
    }

    fun resolveAccentColor(themeName: String, customHex: String): Int {
        return when (themeName.uppercase()) {
            "CUSTOM" -> parseColorSafe(customHex, "#00E5FF")
            "EMERALD" -> Color.parseColor(AccentPreset.EMERALD.hex)
            "RUBY" -> Color.parseColor(AccentPreset.RUBY.hex)
            "COBALT" -> Color.parseColor(AccentPreset.COBALT.hex)
            "AMBER", "DESERT" -> Color.parseColor(AccentPreset.AMBER.hex)
            "CRIMSON" -> Color.parseColor(AccentPreset.CRIMSON.hex)
            "OBSIDIAN" -> Color.parseColor("#00FFFF")
            "DEEPSEA" -> Color.parseColor("#00B8D4")
            "NOVA" -> Color.parseColor("#FF6D00")
            "COSMOS", "DEEP_COSMOS" -> Color.parseColor("#00E5FF")
            "GHOST" -> Color.parseColor("#9E9E9E")
            else -> Color.parseColor(AccentPreset.MIDNIGHT.hex)
        }
    }

    fun getPalette(context: Context): ThemePalette {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val baseMode = getBaseMode(context)
        val themeName = (prefs.getString(KEY_APP_THEME, "MIDNIGHT") ?: "MIDNIGHT").uppercase()
        val accentPreset = AccentPreset.fromString(themeName)
        val customHex = getCustomHex(context)
        val bubbleStyle = getBubbleStyle(context)
        val fontStyle = (prefs.getString(KEY_FONT_STYLE, "SYSTEM_SANS") ?: "SYSTEM_SANS").uppercase()
        val glowEnabled = prefs.getBoolean(KEY_GLOW_ENABLED, true)
        val uiStyle = (prefs.getString(KEY_UI_STYLE, "LIQUID_GLASS") ?: "LIQUID_GLASS").uppercase()
        val bgStyle = (prefs.getString(KEY_BG_STYLE, "COSMOS_NEBULA") ?: "COSMOS_NEBULA").uppercase()

        val accent = resolveAccentColor(themeName, customHex)
        return buildPalette(
            baseMode = baseMode,
            accentPreset = accentPreset,
            bubbleStyle = bubbleStyle,
            accentColor = accent,
            fontStyle = fontStyle,
            uiStyle = uiStyle,
            themeName = themeName,
            customHex = customHex,
            glowEnabled = glowEnabled,
            bgStyle = bgStyle
        )
    }

    fun buildPreviewPalette(
        baseMode: BaseMode,
        accentPreset: AccentPreset,
        customHex: String,
        bubbleStyle: BubbleStyle
    ): ThemePalette {
        val accent = resolveAccentColor(accentPreset.name, customHex)
        return buildPalette(
            baseMode = baseMode,
            accentPreset = accentPreset,
            bubbleStyle = bubbleStyle,
            accentColor = accent,
            fontStyle = "SYSTEM_SANS",
            uiStyle = baseMode.name,
            themeName = accentPreset.name,
            customHex = normalizeHex(customHex),
            glowEnabled = true,
            bgStyle = baseMode.name
        )
    }

    private fun buildPalette(
        baseMode: BaseMode,
        accentPreset: AccentPreset,
        bubbleStyle: BubbleStyle,
        accentColor: Int,
        fontStyle: String,
        uiStyle: String,
        themeName: String,
        customHex: String,
        glowEnabled: Boolean,
        bgStyle: String
    ): ThemePalette {
        val isDark = baseMode != BaseMode.LIGHT

        val backgroundColor: Int
        val surfaceColor: Int
        val elevatedSurfaceColor: Int
        val onSurfaceColor: Int
        val secondaryTextColor: Int
        val receivedBubbleColor: Int
        val strokeColor: Int

        when (baseMode) {
            BaseMode.LIGHT -> {
                backgroundColor = Color.parseColor("#F4F6FA")
                surfaceColor = Color.parseColor("#FFFFFF")
                elevatedSurfaceColor = Color.parseColor("#E8EEF5")
                onSurfaceColor = Color.parseColor("#0F172A")
                secondaryTextColor = Color.parseColor("#475569")
                receivedBubbleColor = Color.parseColor("#E2E8F0")
                strokeColor = Color.parseColor("#CBD5E1")
            }
            BaseMode.DARK -> {
                backgroundColor = Color.parseColor("#0B111E")
                surfaceColor = Color.parseColor("#141D2F")
                elevatedSurfaceColor = Color.parseColor("#1C2840")
                onSurfaceColor = Color.parseColor("#F8FAFC")
                secondaryTextColor = Color.parseColor("#94A3B8")
                receivedBubbleColor = Color.parseColor("#1E293B")
                strokeColor = Color.argb(
                    if (glowEnabled) 120 else 64,
                    Color.red(accentColor),
                    Color.green(accentColor),
                    Color.blue(accentColor)
                )
            }
            BaseMode.AMOLED -> {
                backgroundColor = Color.parseColor("#000000")
                surfaceColor = Color.parseColor("#09090B")
                elevatedSurfaceColor = Color.parseColor("#141418")
                onSurfaceColor = Color.parseColor("#FFFFFF")
                secondaryTextColor = Color.parseColor("#A1A1AA")
                receivedBubbleColor = Color.parseColor("#16161B")
                strokeColor = Color.argb(
                    if (glowEnabled) 145 else 80,
                    Color.red(accentColor),
                    Color.green(accentColor),
                    Color.blue(accentColor)
                )
            }
        }

        val onAccentColor = if (ColorUtils.calculateLuminance(accentColor) > 0.42) {
            Color.parseColor("#090D16")
        } else {
            Color.WHITE
        }

        val typeface = when (fontStyle) {
            "MONOSPACE" -> Typeface.MONOSPACE
            "MINIMAL" -> Typeface.SANS_SERIF
            else -> Typeface.DEFAULT
        }

        return ThemePalette(
            baseMode = baseMode,
            accentPreset = accentPreset,
            bubbleStyle = bubbleStyle,
            accentColor = accentColor,
            onAccentColor = onAccentColor,
            backgroundColor = backgroundColor,
            surfaceColor = surfaceColor,
            elevatedSurfaceColor = elevatedSurfaceColor,
            strokeColor = strokeColor,
            onSurfaceColor = onSurfaceColor,
            secondaryTextColor = secondaryTextColor,
            sectionHeaderColor = accentColor,
            sentBubbleColor = accentColor,
            receivedBubbleColor = receivedBubbleColor,
            isDark = isDark,
            fontTypeface = typeface,
            uiStyle = uiStyle,
            themeName = themeName,
            customHex = customHex,
            glowEnabled = glowEnabled,
            bgStyle = bgStyle
        )
    }

    fun getThemeResId(context: Context): Int {
        val baseMode = getBaseMode(context)
        if (baseMode == BaseMode.LIGHT) {
            return R.style.Theme_PsiRa
        }
        if (baseMode == BaseMode.AMOLED) {
            return R.style.Theme_PsiRa_OledStealth
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val themeName = (prefs.getString(KEY_APP_THEME, "MIDNIGHT") ?: "MIDNIGHT").uppercase()
        return when (themeName) {
            "EMERALD" -> R.style.Theme_PsiRa_Emerald
            "RUBY" -> R.style.Theme_PsiRa_Ruby
            "COBALT" -> R.style.Theme_PsiRa_Cobalt
            "AMBER", "DESERT" -> R.style.Theme_PsiRa_Desert
            "CRIMSON" -> R.style.Theme_PsiRa_CrimsonVoid
            "OBSIDIAN" -> R.style.Theme_PsiRa_Obsidian
            "GHOST" -> R.style.Theme_PsiRa_Ghost
            "DEEPSEA" -> R.style.Theme_PsiRa_DeepSea
            "NOVA" -> R.style.Theme_PsiRa_Nova
            "COSMOS", "DEEP_COSMOS" -> R.style.Theme_PsiRa_DeepCosmos
            "CUSTOM" -> R.style.Theme_PsiRa_Custom
            else -> R.style.Theme_PsiRa_Midnight
        }
    }

    fun applyToActivity(activity: Activity) {
        if (activity is DisguiseActivity || activity is MainActivity || activity is SplashActivity) {
            return
        }

        val palette = getPalette(activity)
        applyWindowSystemBars(activity, palette)

        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0) ?: return

        if (activity !is VisualThemesActivity) {
            when (palette.baseMode) {
                BaseMode.LIGHT, BaseMode.AMOLED -> {
                    contentRoot.setBackgroundColor(palette.backgroundColor)
                }
                BaseMode.DARK -> {
                    val topGlow = blendColors(
                        palette.backgroundColor,
                        palette.accentColor,
                        if (palette.glowEnabled) 0.14f else 0.06f
                    )
                    contentRoot.background = GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(topGlow, palette.backgroundColor, palette.backgroundColor)
                    )
                }
            }
        }

        applyToViewTree(contentRoot, palette, activity is VisualThemesActivity)

        val accentViews = intArrayOf(R.id.tvChatsHeader, R.id.nexusTitle, R.id.tvAgentId)
        for (id in accentViews) {
            activity.findViewById<TextView>(id)?.setTextColor(palette.accentColor)
        }
        activity.findViewById<View>(R.id.layoutChatsHeader)?.setBackgroundColor(palette.backgroundColor)
        activity.findViewById<View>(R.id.layoutTerminalSubHeader)?.setBackgroundColor(palette.surfaceColor)
    }

    fun applyWindowSystemBars(activity: Activity, palette: ThemePalette) {
        try {
            activity.window.statusBarColor = palette.backgroundColor
            activity.window.navigationBarColor = palette.backgroundColor
            WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                isAppearanceLightStatusBars = !palette.isDark
                isAppearanceLightNavigationBars = !palette.isDark
            }
        } catch (_: Exception) {
        }
    }

    private fun applyToViewTree(view: View, palette: ThemePalette, isVisualThemesScreen: Boolean) {
        if (view is TextView) {
            val currentStyle = view.typeface?.style ?: Typeface.NORMAL
            view.setTypeface(palette.fontTypeface, currentStyle)
        }

        if (!isVisualThemesScreen) {
            when (view) {
                is MaterialCardView -> {
                    if (view.tag != "preserve_bg") {
                        view.setCardBackgroundColor(palette.surfaceColor)
                        if (view.strokeWidth > 0) {
                            view.strokeColor = palette.strokeColor
                        }
                    }
                }
                is CardView -> {
                    if (view.tag != "preserve_bg") {
                        view.setCardBackgroundColor(palette.surfaceColor)
                    }
                }
                is BottomNavigationView -> {
                    view.setBackgroundColor(palette.surfaceColor)
                    val states = arrayOf(
                        intArrayOf(android.R.attr.state_checked),
                        intArrayOf(-android.R.attr.state_checked)
                    )
                    val colors = intArrayOf(palette.accentColor, palette.secondaryTextColor)
                    val csl = ColorStateList(states, colors)
                    view.itemIconTintList = csl
                    view.itemTextColor = csl
                }
                is FloatingActionButton -> {
                    view.backgroundTintList = ColorStateList.valueOf(palette.accentColor)
                    view.imageTintList = ColorStateList.valueOf(palette.onAccentColor)
                }
                is MaterialButton -> {
                    if (view.tag != "preserve_bg" && view.backgroundTintList != null) {
                        view.backgroundTintList = ColorStateList.valueOf(palette.accentColor)
                        view.setTextColor(palette.onAccentColor)
                    }
                }
                is Button -> {
                    if (view !is CompoundButton && view.tag != "preserve_bg") {
                        val bgTint = view.backgroundTintList
                        if (bgTint != null || view.tag == "primary_button") {
                            view.backgroundTintList = ColorStateList.valueOf(palette.accentColor)
                            view.setTextColor(palette.onAccentColor)
                        }
                    }
                }
                is TextView -> {
                    if (view !is CompoundButton && view.tag != "preserve_color") {
                        val textStr = view.text?.toString()?.trim() ?: ""
                        val isSectionHeader = view.tag == "section_header" ||
                            (textStr.isNotEmpty() && textStr.length <= 28 && textStr == textStr.uppercase() && view.letterSpacing >= 0.04f)
                        if (isSectionHeader) {
                            view.setTextColor(palette.sectionHeaderColor)
                        } else if (!isSemanticColor(view.currentTextColor)) {
                            val spApprox = view.textSize / view.resources.displayMetrics.scaledDensity
                            if (view.tag == "secondary_text" || spApprox <= 12.5f) {
                                view.setTextColor(palette.secondaryTextColor)
                            } else {
                                view.setTextColor(palette.onSurfaceColor)
                            }
                        }
                    }
                }
            }
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyToViewTree(view.getChildAt(i), palette, isVisualThemesScreen)
            }
        }
    }

    private fun isSemanticColor(color: Int): Boolean {
        if (color == Color.WHITE || color == Color.BLACK) return false
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        // Neutral grays (within small channel delta) should adapt to theme
        val maxDiff = maxOf(kotlin.math.abs(r - g), kotlin.math.abs(g - b), kotlin.math.abs(r - b))
        if (maxDiff <= 32) return false
        // Preserve bright semantic status colors (greens, reds, ambers, cyans)
        return true
    }

    fun blendColors(color1: Int, color2: Int, ratio: Float): Int {
        val inverseRatio = 1f - ratio
        val r = (Color.red(color1) * inverseRatio + Color.red(color2) * ratio).toInt()
        val g = (Color.green(color1) * inverseRatio + Color.green(color2) * ratio).toInt()
        val b = (Color.blue(color1) * inverseRatio + Color.blue(color2) * ratio).toInt()
        return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    fun normalizeHex(input: String): String {
        val trimmed = input.trim().uppercase()
        val withHash = if (trimmed.startsWith("#")) trimmed else "#$trimmed"
        return try {
            Color.parseColor(withHash)
            withHash
        } catch (_: Exception) {
            "#00E5FF"
        }
    }

    fun isValidHex(input: String): Boolean {
        val trimmed = input.trim()
        val withHash = if (trimmed.startsWith("#")) trimmed else "#$trimmed"
        return Regex("^#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$").matches(withHash)
    }

    private fun parseColorSafe(hex: String, fallback: String): Int {
        return try {
            val withHash = if (hex.trim().startsWith("#")) hex.trim() else "#${hex.trim()}"
            Color.parseColor(withHash)
        } catch (_: Exception) {
            Color.parseColor(fallback)
        }
    }
}
