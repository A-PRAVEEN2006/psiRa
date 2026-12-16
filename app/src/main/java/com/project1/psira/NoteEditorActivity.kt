package com.project1.psira

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import com.google.android.material.bottomsheet.BottomSheetDialog

class NoteEditorActivity : BaseActivity() {

    private lateinit var editorPaperRoot: LinearLayout
    private lateinit var editTitle: EditText
    private lateinit var editContent: EditText
    private lateinit var tvEditorMeta: TextView
    private lateinit var btnBack: ImageButton
    private lateinit var btnPin: ImageButton
    private lateinit var btnStylePicker: ImageButton
    private lateinit var btnDelete: ImageButton
    private lateinit var btnSave: TextView

    private var noteId: String? = null
    private var currentPaperStyle: String = Note.PAPER_BLANK
    private var currentTheme: String = Note.THEME_CREAM
    private var currentFont: String = Note.FONT_SANS
    private var isPinned: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenSecurityHelper.apply(this)
        setContentView(R.layout.activity_note_editor)

        editorPaperRoot = findViewById(R.id.editorPaperRoot)
        editTitle = findViewById(R.id.editNoteTitle)
        editContent = findViewById(R.id.editNoteContent)
        tvEditorMeta = findViewById(R.id.tvEditorMeta)
        btnBack = findViewById(R.id.btnBack)
        btnPin = findViewById(R.id.btnPinNote)
        btnStylePicker = findViewById(R.id.btnStylePicker)
        btnDelete = findViewById(R.id.btnDeleteNote)
        btnSave = findViewById(R.id.btnSaveNote)

        noteId = intent.getStringExtra("NOTE_ID")
        if (noteId != null) {
            btnDelete.visibility = View.VISIBLE
            loadNote(noteId!!)
        }

        applyPaperStyle()

        btnBack.setOnClickListener { finish() }

        btnPin.setOnClickListener {
            isPinned = !isPinned
            applyPaperStyle()
            Toast.makeText(
                this,
                if (isPinned) "Pinned to top" else "Unpinned",
                Toast.LENGTH_SHORT
            ).show()
        }

        btnStylePicker.setOnClickListener {
            showStylePickerBottomSheet()
        }

        btnDelete.setOnClickListener {
            confirmDelete()
        }

        btnSave.setOnClickListener {
            saveNote()
        }
    }

    private fun loadNote(id: String) {
        val note = LocalNotesStore.getNoteById(this, id)
        if (note != null) {
            editTitle.setText(note.title ?: "")
            editContent.setText(note.content ?: "")
            currentPaperStyle = LocalNotesStore.normalizePaperStyle(note.paperStyle)
            currentTheme = LocalNotesStore.normalizeTheme(note.theme)
            currentFont = LocalNotesStore.normalizeFont(note.font)
            isPinned = note.pinned
        } else {
            Toast.makeText(this, "Note not found", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun applyPaperStyle() {
        val density = resources.displayMetrics.density
        val palette = NoteStyleHelper.getThemePalette(currentTheme)
        val typeface = NoteStyleHelper.getTypeface(currentFont)

        // Full-bleed paper background
        editorPaperRoot.background = PaperDrawable(
            paperStyle = currentPaperStyle,
            theme = currentTheme,
            density = density,
            cornerRadiusDp = 0f,
            showBorder = false
        )

        // Status bar matching paper theme
        window.statusBarColor = palette.bgColor
        WindowCompat.getInsetsController(window, window.decorView)
            .isAppearanceLightStatusBars = !palette.isDark

        // Typography & ink colors
        editTitle.setTextColor(palette.inkColor)
        editTitle.setHintTextColor(ColorUtils.setAlphaComponent(palette.secondaryInkColor, 140))
        editTitle.setTypeface(typeface, Typeface.BOLD)

        editContent.setTextColor(palette.inkColor)
        editContent.setHintTextColor(ColorUtils.setAlphaComponent(palette.secondaryInkColor, 140))
        editContent.setTypeface(typeface, Typeface.NORMAL)

        // Top bar icons & meta
        btnBack.setColorFilter(palette.inkColor)
        btnStylePicker.setColorFilter(palette.inkColor)
        btnDelete.setColorFilter(Color.parseColor("#E05252"))

        if (isPinned) {
            btnPin.alpha = 1.0f
            btnPin.setColorFilter(palette.accentColor)
        } else {
            btnPin.alpha = 0.45f
            btnPin.setColorFilter(palette.secondaryInkColor)
        }

        val paperLabel = NoteStyleHelper.getPaperLabel(currentPaperStyle)
        val fontLabel = NoteStyleHelper.getFontLabel(currentFont)
        tvEditorMeta.text = "$paperLabel · $fontLabel"
        tvEditorMeta.setTextColor(palette.secondaryInkColor)

        btnSave.background = GradientDrawable().apply {
            cornerRadius = 18f * density
            setColor(palette.accentColor)
        }
    }

    private fun showStylePickerBottomSheet() {
        val dialog = BottomSheetDialog(this)
        val sheetView = layoutInflater.inflate(R.layout.bottom_sheet_note_style, null)
        dialog.setContentView(sheetView)

        val paperRow = sheetView.findViewById<LinearLayout>(R.id.pickerPaperRow)
        val themeRow = sheetView.findViewById<LinearLayout>(R.id.pickerThemeRow)
        val fontRow = sheetView.findViewById<LinearLayout>(R.id.pickerFontRow)

        fun refreshSheet() {
            populatePaperRow(paperRow, ::refreshSheet)
            populateThemeRow(themeRow, ::refreshSheet)
            populateFontRow(fontRow, ::refreshSheet)
        }

        refreshSheet()
        dialog.show()
    }

    private fun populatePaperRow(container: LinearLayout, onChanged: () -> Unit) {
        container.removeAllViews()
        val density = resources.displayMetrics.density
        for ((styleId, label) in NoteStyleHelper.allPaperStyles) {
            val selected = currentPaperStyle == styleId
            val pill = TextView(this).apply {
                text = label
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())
                setTextColor(if (selected) Color.parseColor("#18191D") else Color.parseColor("#E5E5EA"))
                background = GradientDrawable().apply {
                    cornerRadius = 12f * density
                    setColor(if (selected) Color.parseColor("#FDFBF7") else Color.parseColor("#252736"))
                    if (!selected) {
                        setStroke((1 * density).toInt(), Color.parseColor("#3B3E54"))
                    }
                }
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    marginEnd = (6 * density).toInt()
                }
                setOnClickListener {
                    currentPaperStyle = styleId
                    applyPaperStyle()
                    onChanged()
                }
            }
            container.addView(pill)
        }
    }

    private fun populateThemeRow(container: LinearLayout, onChanged: () -> Unit) {
        container.removeAllViews()
        val density = resources.displayMetrics.density
        val size = (38 * density).toInt()
        for (palette in NoteStyleHelper.allThemes) {
            val selected = currentTheme == palette.id
            val swatch = View(this).apply {
                contentDescription = palette.label
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(palette.bgColor)
                    setStroke(
                        if (selected) (3 * density).toInt() else (1.5f * density).toInt(),
                        if (selected) Color.parseColor("#7B61FF") else palette.borderColor
                    )
                }
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = (12 * density).toInt()
                }
                setOnClickListener {
                    currentTheme = palette.id
                    applyPaperStyle()
                    onChanged()
                }
            }
            container.addView(swatch)
        }
    }

    private fun populateFontRow(container: LinearLayout, onChanged: () -> Unit) {
        container.removeAllViews()
        val density = resources.displayMetrics.density
        for ((fontId, label) in NoteStyleHelper.allFonts) {
            val selected = currentFont == fontId
            val pill = TextView(this).apply {
                text = label
                textSize = 12.5f
                typeface = NoteStyleHelper.getTypeface(fontId)
                gravity = Gravity.CENTER
                setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())
                setTextColor(if (selected) Color.parseColor("#18191D") else Color.parseColor("#E5E5EA"))
                background = GradientDrawable().apply {
                    cornerRadius = 12f * density
                    setColor(if (selected) Color.parseColor("#FDFBF7") else Color.parseColor("#252736"))
                    if (!selected) {
                        setStroke((1 * density).toInt(), Color.parseColor("#3B3E54"))
                    }
                }
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    marginEnd = (6 * density).toInt()
                }
                setOnClickListener {
                    currentFont = fontId
                    applyPaperStyle()
                    onChanged()
                }
            }
            container.addView(pill)
        }
    }

    private fun saveNote() {
        val title = editTitle.text.toString()
        val content = editContent.text.toString()

        if (title.isBlank() && content.isBlank()) {
            finish()
            return
        }

        try {
            val note = Note(
                id = noteId,
                title = title,
                content = content,
                timestamp = System.currentTimeMillis(),
                paperStyle = currentPaperStyle,
                theme = currentTheme,
                font = currentFont,
                pinned = isPinned
            )
            LocalNotesStore.saveNote(this, note)
            Toast.makeText(
                this,
                if (noteId == null) "Note saved locally" else "Note updated",
                Toast.LENGTH_SHORT
            ).show()
            finish()
        } catch (e: Exception) {
            Toast.makeText(this, "Local encryption failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmDelete() {
        PsiRaDialogs.showDeleteSheet(
            this,
            "PURGE NOTE?",
            "This local note will be erased from your device forever.",
            "PURGE"
        ) {
            val id = noteId
            if (id != null) {
                LocalNotesStore.deleteNote(this, id)
                Toast.makeText(this, "Note purged", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }
}
