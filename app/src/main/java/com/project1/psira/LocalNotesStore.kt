package com.project1.psira

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Local-only encrypted storage for Notes.
 *
 * All notes are serialized to JSON and encrypted with [AESEncryption] (Android Keystore AES-256-GCM)
 * before being written to [Context.getFilesDir]. No data is ever synced to Firebase or any cloud.
 */
object LocalNotesStore {

    private const val FILE_NAME = "local_notes_vault.enc"
    private const val TMP_FILE_NAME = "local_notes_vault.enc.tmp"

    private val validPaperStyles = setOf(
        Note.PAPER_BLANK,
        Note.PAPER_LINED,
        Note.PAPER_DOTTED,
        Note.PAPER_GRID
    )

    private val validThemes = setOf(
        Note.THEME_CREAM,
        Note.THEME_NIGHT,
        Note.THEME_SAGE,
        Note.THEME_ROSE,
        Note.THEME_SKY,
        Note.THEME_LAVENDER
    )

    private val validFonts = setOf(
        Note.FONT_SANS,
        Note.FONT_SERIF,
        Note.FONT_MONO,
        Note.FONT_HANDWRITTEN
    )

    private fun vaultFile(context: Context): File =
        File(context.filesDir, FILE_NAME)

    @Synchronized
    fun getAllNotes(context: Context): List<Note> {
        return readNotesInternal(context)
            .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.timestamp })
    }

    @Synchronized
    fun getNoteById(context: Context, id: String): Note? {
        return readNotesInternal(context).firstOrNull { it.id == id }
    }

    @Synchronized
    fun saveNote(context: Context, note: Note): Note {
        val notes = readNotesInternal(context).toMutableList()
        val resolvedId = note.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val normalized = note.copy(
            id = resolvedId,
            paperStyle = normalizePaperStyle(note.paperStyle),
            theme = normalizeTheme(note.theme),
            font = normalizeFont(note.font)
        )
        val existingIdx = notes.indexOfFirst { it.id == resolvedId }
        if (existingIdx >= 0) {
            notes[existingIdx] = normalized
        } else {
            notes.add(normalized)
        }
        writeNotesInternal(context, notes)
        return normalized
    }

    @Synchronized
    fun togglePin(context: Context, id: String): Note? {
        val notes = readNotesInternal(context).toMutableList()
        val idx = notes.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val updated = notes[idx].copy(pinned = !notes[idx].pinned)
        notes[idx] = updated
        writeNotesInternal(context, notes)
        return updated
    }

    @Synchronized
    fun deleteNote(context: Context, id: String): Boolean {
        val notes = readNotesInternal(context).toMutableList()
        val removed = notes.removeAll { it.id == id }
        if (removed) {
            writeNotesInternal(context, notes)
        }
        return removed
    }

    private fun readNotesInternal(context: Context): List<Note> {
        val file = vaultFile(context)
        if (!file.exists()) return emptyList()
        val encrypted = try {
            file.readText(Charsets.UTF_8).trim()
        } catch (_: Exception) {
            return emptyList()
        }
        if (encrypted.isEmpty()) return emptyList()

        val jsonText = try {
            AESEncryption.decrypt(encrypted)
        } catch (_: Exception) {
            return emptyList()
        }

        return try {
            val arr = JSONArray(jsonText)
            val list = ArrayList<Note>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").ifEmpty { UUID.randomUUID().toString() }
                val rawTitle = obj.optString("title", "")
                val rawContent = obj.optString("content", "")
                val title = PsiRaConverter.decodeAny(rawTitle)
                val content = PsiRaConverter.decodeAny(rawContent)
                val timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                val paperStyle = normalizePaperStyle(obj.optString("paperStyle", Note.PAPER_BLANK))
                val theme = normalizeTheme(obj.optString("theme", Note.THEME_CREAM))
                val font = normalizeFont(obj.optString("font", Note.FONT_SANS))
                val pinned = obj.optBoolean("pinned", false)

                list.add(
                    Note(
                        id = id,
                        title = title,
                        content = content,
                        timestamp = timestamp,
                        paperStyle = paperStyle,
                        theme = theme,
                        font = font,
                        pinned = pinned
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeNotesInternal(context: Context, notes: List<Note>) {
        val arr = JSONArray()
        for (note in notes) {
            val obj = JSONObject().apply {
                put("id", note.id ?: UUID.randomUUID().toString())
                put("title", note.title ?: "")
                put("content", note.content ?: "")
                put("timestamp", note.timestamp)
                put("paperStyle", normalizePaperStyle(note.paperStyle))
                put("theme", normalizeTheme(note.theme))
                put("font", normalizeFont(note.font))
                put("pinned", note.pinned)
            }
            arr.put(obj)
        }
        val encrypted = AESEncryption.encrypt(arr.toString())
        val tmpFile = File(context.filesDir, TMP_FILE_NAME)
        val targetFile = vaultFile(context)
        tmpFile.writeText(encrypted, Charsets.UTF_8)
        if (!tmpFile.renameTo(targetFile)) {
            targetFile.writeText(encrypted, Charsets.UTF_8)
            tmpFile.delete()
        }
    }

    fun normalizePaperStyle(style: String?): String =
        if (style in validPaperStyles) style!! else Note.PAPER_BLANK

    fun normalizeTheme(theme: String?): String =
        if (theme in validThemes) theme!! else Note.THEME_CREAM

    fun normalizeFont(font: String?): String =
        if (font in validFonts) font!! else Note.FONT_SANS
}
