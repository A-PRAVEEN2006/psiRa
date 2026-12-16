package com.project1.psira

import android.content.Intent
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NoteAdapter(
    private val noteList: MutableList<Note>,
    private val onPinToggle: ((Note) -> Unit)? = null,
    private val onNoteClick: ((Note) -> Unit)? = null
) : RecyclerView.Adapter<NoteAdapter.NoteViewHolder>() {

    class NoteViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val cardContainer: LinearLayout = itemView.findViewById(R.id.cardPaperContainer)
        val tvTitle: TextView = itemView.findViewById(R.id.tvNoteTitle)
        val tvPreview: TextView = itemView.findViewById(R.id.tvNotePreview)
        val tvPaperBadge: TextView = itemView.findViewById(R.id.tvNotePaperBadge)
        val tvDate: TextView = itemView.findViewById(R.id.tvNoteDate)
        val btnPin: ImageButton = itemView.findViewById(R.id.btnPinNote)
    }

    fun updateNotes(newNotes: List<Note>) {
        noteList.clear()
        noteList.addAll(newNotes)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NoteViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_note, parent, false)
        return NoteViewHolder(view)
    }

    override fun onBindViewHolder(holder: NoteViewHolder, position: Int) {
        val note = noteList[position]
        val context = holder.itemView.context
        val density = context.resources.displayMetrics.density
        val palette = NoteStyleHelper.getThemePalette(note.theme)
        val typeface = NoteStyleHelper.getTypeface(note.font)

        // Apply Zolio paper background drawable
        holder.cardContainer.background = PaperDrawable(
            paperStyle = note.paperStyle,
            theme = note.theme,
            density = density,
            cornerRadiusDp = 14f,
            showBorder = true
        )

        val title = (note.title ?: "").trim()
        val content = (note.content ?: "").trim()

        holder.tvTitle.text = if (title.isEmpty()) "Untitled" else title
        holder.tvTitle.setTextColor(palette.inkColor)
        holder.tvTitle.setTypeface(typeface, Typeface.BOLD)

        if (content.isEmpty()) {
            holder.tvPreview.visibility = View.GONE
        } else {
            holder.tvPreview.visibility = View.VISIBLE
            holder.tvPreview.text = content
            holder.tvPreview.setTextColor(ColorUtils.setAlphaComponent(palette.inkColor, 205))
            holder.tvPreview.setTypeface(typeface, Typeface.NORMAL)
        }

        // Pin badge
        if (note.pinned) {
            holder.btnPin.alpha = 1.0f
            holder.btnPin.setColorFilter(palette.accentColor)
        } else {
            holder.btnPin.alpha = 0.28f
            holder.btnPin.setColorFilter(palette.secondaryInkColor)
        }
        holder.btnPin.setOnClickListener {
            onPinToggle?.invoke(note)
        }

        // Paper style badge + date
        val paperLabel = NoteStyleHelper.getPaperLabel(note.paperStyle)
        val pinPrefix = if (note.pinned) "PINNED · " else ""
        holder.tvPaperBadge.text = "$pinPrefix$paperLabel"
        holder.tvPaperBadge.setTextColor(
            if (note.pinned) palette.accentColor else palette.secondaryInkColor
        )

        val sdf = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
        holder.tvDate.text = sdf.format(Date(note.timestamp))
        holder.tvDate.setTextColor(palette.secondaryInkColor)

        holder.cardContainer.setOnClickListener {
            if (onNoteClick != null) {
                onNoteClick.invoke(note)
            } else {
                val intent = Intent(context, NoteEditorActivity::class.java)
                intent.putExtra("NOTE_ID", note.id)
                context.startActivity(intent)
            }
        }
    }

    override fun getItemCount() = noteList.size
}
