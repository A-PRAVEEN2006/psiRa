package com.project1.psira

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.widget.Toolbar
import com.google.android.material.floatingactionbutton.FloatingActionButton

class SecureNotesActivity : BaseActivity() {

    private lateinit var notesBrowserController: NotesBrowserController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenSecurityHelper.apply(this)
        setContentView(R.layout.activity_secure_notes)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { finish() }

        val browserRoot = findViewById<View>(R.id.includeNotesBrowser)
        notesBrowserController = NotesBrowserController(this, browserRoot)

        val fabAdd = findViewById<FloatingActionButton>(R.id.fabAddNote)
        fabAdd.setOnClickListener {
            startActivity(Intent(this, NoteEditorActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        notesBrowserController.reloadNotes()
    }
}
