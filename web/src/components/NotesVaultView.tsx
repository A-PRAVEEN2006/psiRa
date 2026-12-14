import { useEffect, useState, type FormEvent } from 'react';
import { FileLock2, Plus, Trash2, Edit3, Save, X } from 'lucide-react';
import { deleteNote, listNotes, saveNote } from '../services/notesService';
import type { Note } from '../types/models';

export function NotesVaultView() {
  const [notes, setNotes] = useState<Note[]>([]);
  const [loading, setLoading] = useState(true);
  const [editing, setEditing] = useState<{ id?: string | null; title: string; content: string } | null>(
    null,
  );

  const refresh = async () => {
    setLoading(true);
    try {
      setNotes(await listNotes());
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void refresh();
  }, []);

  const handleSave = async (e: FormEvent) => {
    e.preventDefault();
    if (!editing) return;
    await saveNote({
      id: editing.id ?? undefined,
      title: editing.title.trim() || 'Untitled Note',
      content: editing.content,
    });
    setEditing(null);
    await refresh();
  };

  const handleDelete = async (id: string) => {
    await deleteNote(id);
    await refresh();
  };

  return (
    <div className="pane-view">
      <div className="pane-header">
        <div>
          <h2 style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <FileLock2 size={22} color="var(--accent)" />
            Encrypted Notes Vault
          </h2>
          <p style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 3 }}>
            AES-256-GCM encrypted locally in IndexedDB. Never leaves your browser.
          </p>
        </div>
        <button
          type="button"
          className="btn-primary"
          style={{ width: 'auto' }}
          onClick={() => setEditing({ title: '', content: '' })}
        >
          <Plus size={16} />
          New Note
        </button>
      </div>

      {editing && (
        <form
          onSubmit={handleSave}
          className="settings-section"
          style={{ marginBottom: 20, borderColor: 'var(--accent)' }}
        >
          <div className="modal-header" style={{ marginBottom: 12 }}>
            <h3>{editing.id ? 'Edit Secure Note' : 'New Secure Note'}</h3>
            <button type="button" className="icon-btn" onClick={() => setEditing(null)}>
              <X size={16} />
            </button>
          </div>
          <div className="form-field">
            <label htmlFor="noteTitle">Title</label>
            <input
              id="noteTitle"
              className="form-input"
              value={editing.title}
              onChange={(e) => setEditing({ ...editing, title: e.target.value })}
              placeholder="Operation brief, recovery phrase..."
              required
            />
          </div>
          <div className="form-field">
            <label htmlFor="noteContent">Encrypted Content</label>
            <textarea
              id="noteContent"
              className="form-input"
              rows={5}
              value={editing.content}
              onChange={(e) => setEditing({ ...editing, content: e.target.value })}
              placeholder="Write sensitive notes here..."
              required
            />
          </div>
          <button type="submit" className="btn-primary" style={{ width: 'auto' }}>
            <Save size={15} />
            Encrypt &amp; Save
          </button>
        </form>
      )}

      {loading ? (
        <div className="empty-state">Decrypting local vault...</div>
      ) : notes.length === 0 ? (
        <div className="empty-state">
          <FileLock2 size={36} opacity={0.4} />
          <span>No encrypted notes yet. Click &ldquo;New Note&rdquo; to create one.</span>
        </div>
      ) : (
        <div className="notes-grid">
          {notes.map((note) => (
            <div key={note.id} className="note-card">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'start' }}>
                <h3>{note.title || 'Untitled'}</h3>
                <div style={{ display: 'flex', gap: 4 }}>
                  <button
                    type="button"
                    className="icon-btn"
                    title="Edit"
                    onClick={() =>
                      setEditing({
                        id: note.id,
                        title: note.title ?? '',
                        content: note.content ?? '',
                      })
                    }
                  >
                    <Edit3 size={14} />
                  </button>
                  {note.id && (
                    <button
                      type="button"
                      className="icon-btn"
                      title="Delete"
                      onClick={() => handleDelete(note.id!)}
                    >
                      <Trash2 size={14} color="var(--danger)" />
                    </button>
                  )}
                </div>
              </div>
              <p>{note.content}</p>
              <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>
                {new Date(note.timestamp).toLocaleString()}
              </span>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
