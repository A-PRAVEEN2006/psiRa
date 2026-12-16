package com.project1.psira

import android.graphics.Color
import android.graphics.Typeface

data class NoteThemePalette(
    val id: String,
    val label: String,
    val bgColor: Int,
    val inkColor: Int,
    val secondaryInkColor: Int,
    val patternColor: Int,
    val borderColor: Int,
    val accentColor: Int,
    val isDark: Boolean
)

object NoteStyleHelper {

    val allThemes: List<NoteThemePalette> = listOf(
        NoteThemePalette(
            id = Note.THEME_CREAM,
            label = "Cream",
            bgColor = Color.parseColor("#FDFBF7"),
            inkColor = Color.parseColor("#2C2925"),
            secondaryInkColor = Color.parseColor("#7A736A"),
            patternColor = Color.parseColor("#E6DEC8"),
            borderColor = Color.parseColor("#E8E0CC"),
            accentColor = Color.parseColor("#8C6D46"),
            isDark = false
        ),
        NoteThemePalette(
            id = Note.THEME_NIGHT,
            label = "Night",
            bgColor = Color.parseColor("#18191D"),
            inkColor = Color.parseColor("#EAE7E1"),
            secondaryInkColor = Color.parseColor("#9A9790"),
            patternColor = Color.parseColor("#2B2D35"),
            borderColor = Color.parseColor("#32343D"),
            accentColor = Color.parseColor("#A594F9"),
            isDark = true
        ),
        NoteThemePalette(
            id = Note.THEME_SAGE,
            label = "Sage",
            bgColor = Color.parseColor("#F1F5F0"),
            inkColor = Color.parseColor("#233026"),
            secondaryInkColor = Color.parseColor("#627566"),
            patternColor = Color.parseColor("#D4DFD2"),
            borderColor = Color.parseColor("#D8E3D6"),
            accentColor = Color.parseColor("#4C7A57"),
            isDark = false
        ),
        NoteThemePalette(
            id = Note.THEME_ROSE,
            label = "Rose",
            bgColor = Color.parseColor("#FCF3F4"),
            inkColor = Color.parseColor("#382327"),
            secondaryInkColor = Color.parseColor("#85636A"),
            patternColor = Color.parseColor("#EED6DA"),
            borderColor = Color.parseColor("#F0DCE0"),
            accentColor = Color.parseColor("#B5586B"),
            isDark = false
        ),
        NoteThemePalette(
            id = Note.THEME_SKY,
            label = "Sky",
            bgColor = Color.parseColor("#F0F6FA"),
            inkColor = Color.parseColor("#1F2E3B"),
            secondaryInkColor = Color.parseColor("#5E7385"),
            patternColor = Color.parseColor("#D1E0EC"),
            borderColor = Color.parseColor("#D8E6F0"),
            accentColor = Color.parseColor("#3D76A6"),
            isDark = false
        ),
        NoteThemePalette(
            id = Note.THEME_LAVENDER,
            label = "Lavender",
            bgColor = Color.parseColor("#F5F2FA"),
            inkColor = Color.parseColor("#2B2438"),
            secondaryInkColor = Color.parseColor("#6F6582"),
            patternColor = Color.parseColor("#DFD7EE"),
            borderColor = Color.parseColor("#E4DCF2"),
            accentColor = Color.parseColor("#7357A8"),
            isDark = false
        )
    )

    val allPaperStyles: List<Pair<String, String>> = listOf(
        Note.PAPER_BLANK to "Blank",
        Note.PAPER_LINED to "Lined",
        Note.PAPER_DOTTED to "Dotted",
        Note.PAPER_GRID to "Grid"
    )

    val allFonts: List<Pair<String, String>> = listOf(
        Note.FONT_SANS to "Sans",
        Note.FONT_SERIF to "Serif",
        Note.FONT_MONO to "Mono",
        Note.FONT_HANDWRITTEN to "Handwritten"
    )

    fun getThemePalette(theme: String?): NoteThemePalette {
        return allThemes.firstOrNull { it.id == theme } ?: allThemes.first()
    }

    fun getTypeface(font: String?): Typeface {
        return when (font) {
            Note.FONT_SERIF -> Typeface.SERIF
            Note.FONT_MONO -> Typeface.MONOSPACE
            Note.FONT_HANDWRITTEN -> Typeface.create("cursive", Typeface.NORMAL)
            else -> Typeface.SANS_SERIF
        }
    }

    fun getPaperLabel(paperStyle: String?): String {
        return allPaperStyles.firstOrNull { it.first == paperStyle }?.second ?: "Blank"
    }

    fun getFontLabel(font: String?): String {
        return allFonts.firstOrNull { it.first == font }?.second ?: "Sans"
    }
}
