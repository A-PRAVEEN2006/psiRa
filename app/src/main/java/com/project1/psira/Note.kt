package com.project1.psira

data class Note(
    var id: String? = null,
    val title: String? = null,
    val content: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val paperStyle: String = PAPER_BLANK,
    val theme: String = THEME_CREAM,
    val font: String = FONT_SANS,
    val pinned: Boolean = false
) {
    constructor() : this(null, null, null, 0L, PAPER_BLANK, THEME_CREAM, FONT_SANS, false)

    companion object {
        const val PAPER_BLANK = "blank"
        const val PAPER_LINED = "lined"
        const val PAPER_DOTTED = "dotted"
        const val PAPER_GRID = "grid"

        const val THEME_CREAM = "cream"
        const val THEME_NIGHT = "night"
        const val THEME_SAGE = "sage"
        const val THEME_ROSE = "rose"
        const val THEME_SKY = "sky"
        const val THEME_LAVENDER = "lavender"

        const val FONT_SANS = "sans"
        const val FONT_SERIF = "serif"
        const val FONT_MONO = "mono"
        const val FONT_HANDWRITTEN = "handwritten"
    }
}
