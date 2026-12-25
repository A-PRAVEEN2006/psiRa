package com.project1.psira

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

class LearningActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenSecurityHelper.apply(this)
        setContentView(R.layout.activity_learning)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        // Final Tifinagh Geometric Alphabet
        val entries = listOf(
            "ⴰ" to "A",  "ⴱ" to "B",  "ⵛ" to "C",  "ⴷ" to "D",  "ⴻ" to "E",
            "ⴼ" to "F",  "ⴳ" to "G",  "ⵀ" to "H",  "ⵉ" to "I",  "ⵊ" to "J",
            "ⴽ" to "K",  "ⵍ" to "L",  "ⵎ" to "M",  "ⵏ" to "N",  "ⵄ" to "O",
            "ⵒ" to "P",  "ⵗ" to "Q",  "ⵔ" to "R",  "ⵙ" to "S",  "ⵜ" to "T",
            "ⵓ" to "U",  "ⵖ" to "V",  "ⵡ" to "W",  "ⵅ" to "X",  "ⵢ" to "Y",  "ⵣ" to "Z",
            "⦲" to "0",  "⦳" to "1",  "⦴" to "2",  "⦵" to "3",  "⦶" to "4",
            "⦷" to "5",  "⦸" to "6",  "⦹" to "7",  "⦺" to "8",  "⦻" to "9"
        )

        val rv = findViewById<RecyclerView>(R.id.rvAlphabet)
        rv.layoutManager = GridLayoutManager(this, 4)
        rv.adapter = AlphabetAdapter(entries)

        val etInput = findViewById<EditText>(R.id.etTranslatorInput)
        val tvOutput = findViewById<TextView>(R.id.tvTranslatorOutput)
        val tvModeLabel = findViewById<TextView>(R.id.tvTranslatorModeLabel)
        val tvOutputLabel = findViewById<TextView>(R.id.tvOutputLabel)
        val btnSwap = findViewById<TextView>(R.id.btnSwapTranslatorMode)
        val btnPaste = findViewById<TextView>(R.id.btnPasteTranslator)
        val btnClear = findViewById<TextView>(R.id.btnClearTranslator)
        val btnCopy = findViewById<TextView>(R.id.btnCopyTranslator)

        var decodeMode = false

        fun updateTranslation() {
            val input = etInput.text?.toString() ?: ""
            if (input.isEmpty()) {
                tvOutput.text = if (decodeMode) "English text appears here..." else "⍙⍢⍣⍤⍥⍦⍧⍨⍩..."
            } else {
                tvOutput.text = if (decodeMode) PsiRaConverter.decodeAny(input) else PsiRaConverter.encode(input)
            }
        }

        btnSwap.setOnClickListener {
            decodeMode = !decodeMode
            if (decodeMode) {
                tvModeLabel.text = "PSIRA → ENGLISH"
                tvOutputLabel.text = "ENGLISH OUTPUT"
                etInput.hint = "Paste or type PsiRa symbols..."
            } else {
                tvModeLabel.text = "ENGLISH → PSIRA"
                tvOutputLabel.text = "PSIRA OUTPUT"
                etInput.hint = "Type or paste English here..."
            }
            updateTranslation()
        }

        btnPaste.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val pasted = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            if (pasted.isNotEmpty()) {
                etInput.setText(pasted)
                etInput.setSelection(pasted.length)
                Toast.makeText(this, "Pasted from clipboard", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show()
            }
        }

        btnClear.setOnClickListener {
            etInput.setText("")
            updateTranslation()
        }

        btnCopy.setOnClickListener {
            val rawInput = etInput.text?.toString().orEmpty()
            if (rawInput.isEmpty()) {
                Toast.makeText(this, "Nothing to copy", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val outputText = tvOutput.text?.toString().orEmpty()
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("PsiRa Translation", outputText))
            Toast.makeText(this, "Copied translation", Toast.LENGTH_SHORT).show()
        }

        etInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateTranslation()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }
}
