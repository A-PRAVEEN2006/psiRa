package com.project1.psira

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager

/**
 * Shared controller for Zolio-style Notes browsing:
 * - 2-column StaggeredGridLayoutManager masonry grid
 * - Live search by title & content
 * - Filter pills for paper style and color theme
 * - One-tap pin-to-top toggle backed by [LocalNotesStore]
 */
class NotesBrowserController(
    private val context: Context,
    rootView: View
) {
    private val etSearch: EditText = rootView.findViewById(R.id.etSearchNotes)
    private val btnClearSearch: ImageButton = rootView.findViewById(R.id.btnClearSearch)
    private val filterContainer: LinearLayout = rootView.findViewById(R.id.layoutFilterChips)
    private val rvNotes: RecyclerView = rootView.findViewById(R.id.rvNotes)
    private val layoutEmpty: LinearLayout = rootView.findViewById(R.id.layoutEmptyNotes)
    private val tvEmptyTitle: TextView = rootView.findViewById(R.id.tvEmptyTitle)
    private val tvEmptySubtitle: TextView = rootView.findViewById(R.id.tvEmptySubtitle)

    private var allNotes: List<Note> = emptyList()
    private var searchQuery: String = ""
    private var selectedPaperFilter: String? = null // null = All
    private var selectedThemeFilter: String? = null // null = All

    private val adapter = NoteAdapter(
        mutableListOf(),
        onPinToggle = { note ->
            val id = note.id ?: return@NoteAdapter
            LocalNotesStore.togglePin(context, id)
            reloadNotes()
        }
    )

    init {
        val layoutManager = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL).apply {
            gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_MOVE_ITEMS_BETWEEN_SPANS
        }
        rvNotes.layoutManager = layoutManager
        rvNotes.adapter = adapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                btnClearSearch.visibility = if (searchQuery.isEmpty()) View.GONE else View.VISIBLE
                applyFilters()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnClearSearch.setOnClickListener {
            etSearch.setText("")
        }

        buildFilterChips()
    }

    fun reloadNotes() {
        allNotes = LocalNotesStore.getAllNotes(context)
        applyFilters()
    }

    private fun applyFilters() {
        val q = searchQuery.lowercase()
        val filtered = allNotes.filter { note ->
            val matchesQuery = q.isEmpty() ||
                (note.title ?: "").lowercase().contains(q) ||
                (note.content ?: "").lowercase().contains(q)
            val matchesPaper = selectedPaperFilter == null || note.paperStyle == selectedPaperFilter
            val matchesTheme = selectedThemeFilter == null || note.theme == selectedThemeFilter
            matchesQuery && matchesPaper && matchesTheme
        }

        adapter.updateNotes(filtered)

        if (filtered.isEmpty()) {
            layoutEmpty.visibility = View.VISIBLE
            rvNotes.visibility = View.GONE
            val hasFilters = q.isNotEmpty() || selectedPaperFilter != null || selectedThemeFilter != null
            if (hasFilters) {
                tvEmptyTitle.text = "No matching notes"
                tvEmptySubtitle.text = "Try clearing your search or filter selection."
            } else {
                tvEmptyTitle.text = "Your paper vault is empty"
                tvEmptySubtitle.text = "Tap + to write a local-only encrypted note. Nothing leaves this device."
            }
        } else {
            layoutEmpty.visibility = View.GONE
            rvNotes.visibility = View.VISIBLE
        }
    }

    private fun buildFilterChips() {
        filterContainer.removeAllViews()
        val density = context.resources.displayMetrics.density
        val padH = (12 * density).toInt()
        val padV = (6 * density).toInt()
        val marginEnd = (6 * density).toInt()

        // Paper style chips: All + 4 styles
        val paperOptions = listOf<Pair<String?, String>>(null to "All") +
            NoteStyleHelper.allPaperStyles.map { it.first as String? to it.second }

        for ((styleId, label) in paperOptions) {
            val isSelected = selectedPaperFilter == styleId
            val chip = TextView(context).apply {
                text = label
                textSize = 12f
                setPadding(padH, padV, padH, padV)
                setTextColor(if (isSelected) Color.parseColor("#18191D") else Color.parseColor("#CCFFFFFF"))
                background = GradientDrawable().apply {
                    cornerRadius = 16f * density
                    setColor(
                        if (isSelected) Color.parseColor("#FDFBF7")
                        else Color.parseColor("#242636")
                    )
                    if (!isSelected) {
                        setStroke((1 * density).toInt(), Color.parseColor("#383B52"))
                    }
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    this.marginEnd = marginEnd
                }
                setOnClickListener {
                    selectedPaperFilter = if (selectedPaperFilter == styleId && styleId != null) null else styleId
                    buildFilterChips()
                    applyFilters()
                }
            }
            filterContainer.addView(chip)
        }

        // Subtle vertical divider
        val divider = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                (1 * density).toInt(),
                (18 * density).toInt()
            ).apply {
                marginStart = (4 * density).toInt()
                this.marginEnd = (10 * density).toInt()
                gravity = Gravity.CENTER_VERTICAL
            }
            setBackgroundColor(Color.parseColor("#383B52"))
        }
        filterContainer.addView(divider)

        // Theme color dots
        val dotSize = (24 * density).toInt()
        for (palette in NoteStyleHelper.allThemes) {
            val isSelected = selectedThemeFilter == palette.id
            val dot = View(context).apply {
                contentDescription = palette.label
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(palette.bgColor)
                    setStroke(
                        if (isSelected) (2.5f * density).toInt() else (1.2f * density).toInt(),
                        if (isSelected) Color.parseColor("#7B61FF") else palette.borderColor
                    )
                }
                layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                    this.marginEnd = (8 * density).toInt()
                    gravity = Gravity.CENTER_VERTICAL
                }
                setOnClickListener {
                    selectedThemeFilter = if (selectedThemeFilter == palette.id) null else palette.id
                    buildFilterChips()
                    applyFilters()
                }
            }
            filterContainer.addView(dot)
        }
    }
}
