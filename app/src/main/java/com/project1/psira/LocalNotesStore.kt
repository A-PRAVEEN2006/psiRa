package com.project1.psira

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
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
    private const val NOTES_PQC_PREFS = "PsiRaNotesPqcPrefs"
    private const val PREF_NOTES_SEED_ENC = "notes_mlkem_seed_enc"
    private const val PREF_NOTES_PUB = "notes_mlkem_pub_b64"
    private const val PREF_NOTES_MASTER_ENC = "notes_master_enc"
    private const val PQC1_PREFIX = "PQC1:"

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
            if (encrypted.startsWith(PQC1_PREFIX)) {
                decryptPqcNotes(context, encrypted)
            } else {
                AESEncryption.decrypt(encrypted)
            }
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
        val encrypted = encryptPqcNotes(context, arr.toString())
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

    private fun getOrCreateNotesPqcKeys(context: Context): Pair<ByteArray, ByteArray> {
        val prefs = context.getSharedPreferences(NOTES_PQC_PREFS, Context.MODE_PRIVATE)
        val seedEnc = prefs.getString(PREF_NOTES_SEED_ENC, null)
        val pubB64 = prefs.getString(PREF_NOTES_PUB, null)
        val masterEnc = prefs.getString(PREF_NOTES_MASTER_ENC, null)
        if (seedEnc != null && pubB64 != null && masterEnc != null) {
            try {
                val seed = Base64.decode(AESEncryption.decrypt(seedEnc), Base64.NO_WRAP)
                val master = Base64.decode(AESEncryption.decrypt(masterEnc), Base64.NO_WRAP)
                val pub = Base64.decode(pubB64, Base64.NO_WRAP)
                if (seed.size == HybridPqcEngine.MLKEM_768_SEED_BYTES &&
                    master.size == 32 &&
                    pub.size == HybridPqcEngine.MLKEM_768_PUBLIC_KEY_BYTES
                ) {
                    return Pair(pub, master)
                }
            } catch (_: Exception) {}
        }
        val mlkem = HybridPqcEngine.generateMlKemKeyPair()
        val master = ByteArray(32).apply { SecureRandom().nextBytes(this) }
        prefs.edit()
            .putString(PREF_NOTES_SEED_ENC, AESEncryption.encrypt(Base64.encodeToString(mlkem.seedBytes, Base64.NO_WRAP)))
            .putString(PREF_NOTES_PUB, Base64.encodeToString(mlkem.publicKeyBytes, Base64.NO_WRAP))
            .putString(PREF_NOTES_MASTER_ENC, AESEncryption.encrypt(Base64.encodeToString(master, Base64.NO_WRAP)))
            .apply()
        return Pair(mlkem.publicKeyBytes, master)
    }

    private fun encryptPqcNotes(context: Context, plaintextJson: String): String {
        val (pubBytes, masterBytes) = getOrCreateNotesPqcKeys(context)
        val encap = HybridPqcEngine.encapsulate(pubBytes)
        val aesKey = HybridPqcEngine.deriveHybridAesKeyBytes(masterBytes, encap.sharedSecretBytes)
        val ctBytes = HybridPqcEngine.encryptAesGcm(plaintextJson.toByteArray(Charsets.UTF_8), aesKey)
        val kemB64 = Base64.encodeToString(encap.ciphertextBytes, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(ctBytes, Base64.NO_WRAP)
        return "$PQC1_PREFIX$kemB64:$ctB64"
    }

    private fun decryptPqcNotes(context: Context, payload: String): String {
        val body = payload.removePrefix(PQC1_PREFIX)
        val parts = body.split(":", limit = 2)
        require(parts.size == 2) { "Invalid PQC1 notes payload" }
        val kemCt = Base64.decode(parts[0], Base64.NO_WRAP)
        val ctBytes = Base64.decode(parts[1], Base64.NO_WRAP)
        val prefs = context.getSharedPreferences(NOTES_PQC_PREFS, Context.MODE_PRIVATE)
        val seed = Base64.decode(AESEncryption.decrypt(prefs.getString(PREF_NOTES_SEED_ENC, null)!!), Base64.NO_WRAP)
        val master = Base64.decode(AESEncryption.decrypt(prefs.getString(PREF_NOTES_MASTER_ENC, null)!!), Base64.NO_WRAP)
        val mlkemSecret = HybridPqcEngine.decapsulate(seed, kemCt)
        val aesKey = HybridPqcEngine.deriveHybridAesKeyBytes(master, mlkemSecret)
        return String(HybridPqcEngine.decryptAesGcm(ctBytes, aesKey), Charsets.UTF_8)
    }
}
