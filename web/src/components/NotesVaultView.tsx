import { useEffect, useMemo, useState, type FormEvent, type KeyboardEvent } from 'react';
import {
  FileLock2,
  Pin,
  Plus,
  Save,
  Search,
  Trash2,
  X,
} from 'lucide-react';
import {
  DEFAULT_NOTE_FONT,
  DEFAULT_NOTE_PAPER_STYLE,
  DEFAULT_NOTE_PINNED,
  DEFAULT_NOTE_THEME,
  deleteNote,
  listNotes,
  saveNote,
} from '../services/notesService';
import type { Note, NoteFont, NotePaperStyle, NoteTheme } from '../types/models';
import './NotesVaultView.css';

interface EditingDraft {
  id?: string | null;
  title: string;
  content: string;
  paperStyle: NotePaperStyle;
  theme: NoteTheme;
  font: NoteFont;
  pinned: boolean;
}

const PAPER_STYLES: ReadonlyArray<{ value: NotePaperStyle; label: string }> = [
  { value: 'blank', label: 'Blank' },
  { value: 'lined', label: 'Lined' },
  { value: 'dotted', label: 'Dotted' },
  { value: 'grid', label: 'Grid' },
];

const NOTE_THEMES: ReadonlyArray<{ value: NoteTheme; label: string }> = [
  { value: 'cream', label: 'Cream' },
  { value: 'night', label: 'Night' },
  { value: 'sage', label: 'Sage' },
  { value: 'rose', label: 'Rose' },
  { value: 'sky', label: 'Sky' },
  { value: 'lavender', label: 'Lavender' },
];

const NOTE_FONTS: ReadonlyArray<{ value: NoteFont; label: string }> = [
  { value: 'sans', label: 'Sans' },
  { value: 'serif', label: 'Serif' },
  { value: 'mono', label: 'Mono' },
  { value: 'handwritten', label: 'Handwritten' },
];

function formatNoteDate(timestamp: number): string {
  const date = new Date(timestamp);
  const now = new Date();
  const sameYear = date.getFullYear() === now.getFullYear();
  return date.toLocaleDateString(undefined, {
    month: 'short',
    day: 'numeric',
    ...(sameYear ? {} : { year: 'numeric' }),
  });
}

function createEmptyDraft(): EditingDraft {
  return {
    title: '',
    content: '',
    paperStyle: DEFAULT_NOTE_PAPER_STYLE,
    theme: DEFAULT_NOTE_THEME,
    font: DEFAULT_NOTE_FONT,
    pinned: DEFAULT_NOTE_PINNED,
  };
}

function noteToDraft(note: Note): EditingDraft {
  return {
    id: note.id,
    title: note.title ?? '',
    content: note.content ?? '',
    paperStyle: note.paperStyle ?? DEFAULT_NOTE_PAPER_STYLE,
    theme: note.theme ?? DEFAULT_NOTE_THEME,
    font: note.font ?? DEFAULT_NOTE_FONT,
    pinned: note.pinned ?? DEFAULT_NOTE_PINNED,
  };
}

export function NotesVaultView() {
  const [notes, setNotes] = useState<Note[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [editing, setEditing] = useState<EditingDraft | null>(null);

  const [searchQuery, setSearchQuery] = useState('');
  const [paperFilter, setPaperFilter] = useState<NotePaperStyle | 'all'>('all');
  const [themeFilter, setThemeFilter] = useState<NoteTheme | 'all'>('all');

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

  useEffect(() => {
    if (!editing) return;
    const onKeyDown = (e: globalThis.KeyboardEvent) => {
      if (e.key === 'Escape') {
        setEditing(null);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [editing]);

  const filteredNotes = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    return notes.filter((note) => {
      const style = note.paperStyle ?? DEFAULT_NOTE_PAPER_STYLE;
      const theme = note.theme ?? DEFAULT_NOTE_THEME;
      if (paperFilter !== 'all' && style !== paperFilter) return false;
      if (themeFilter !== 'all' && theme !== themeFilter) return false;
      if (!query) return true;
      const title = (note.title ?? '').toLowerCase();
      const content = (note.content ?? '').toLowerCase();
      return title.includes(query) || content.includes(query);
    });
  }, [notes, searchQuery, paperFilter, themeFilter]);

  const pinnedNotes = useMemo(
    () => filteredNotes.filter((n) => Boolean(n.pinned)),
    [filteredNotes],
  );

  const unpinnedNotes = useMemo(
    () => filteredNotes.filter((n) => !n.pinned),
    [filteredNotes],
  );

  const hasActiveFilters =
    searchQuery.trim().length > 0 || paperFilter !== 'all' || themeFilter !== 'all';

  const persistDraft = async (draft: EditingDraft) => {
    if (saving) return;
    setSaving(true);
    try {
      await saveNote({
        id: draft.id ?? undefined,
        title: draft.title.trim() || 'Untitled Note',
        content: draft.content,
        paperStyle: draft.paperStyle,
        theme: draft.theme,
        font: draft.font,
        pinned: draft.pinned,
      });
      setEditing(null);
      await refresh();
    } finally {
      setSaving(false);
    }
  };

  const handleSave = async (e: FormEvent) => {
    e.preventDefault();
    if (!editing) return;
    await persistDraft(editing);
  };

  const handleEditorKeyDown = (e: KeyboardEvent<HTMLFormElement>) => {
    if ((e.ctrlKey || e.metaKey) && e.key === 'Enter' && editing) {
      e.preventDefault();
      void persistDraft(editing);
    }
  };

  const handleDelete = async (id: string) => {
    await deleteNote(id);
    if (editing?.id === id) {
      setEditing(null);
    }
    await refresh();
  };

  const handleTogglePin = async (note: Note) => {
    await saveNote({
      id: note.id ?? undefined,
      title: note.title ?? 'Untitled Note',
      content: note.content ?? '',
      paperStyle: note.paperStyle ?? DEFAULT_NOTE_PAPER_STYLE,
      theme: note.theme ?? DEFAULT_NOTE_THEME,
      font: note.font ?? DEFAULT_NOTE_FONT,
      pinned: !note.pinned,
      timestamp: note.timestamp,
    });
    await refresh();
  };

  const clearFilters = () => {
    setSearchQuery('');
    setPaperFilter('all');
    setThemeFilter('all');
  };

  const renderCard = (note: Note) => {
    const paperStyle = note.paperStyle ?? DEFAULT_NOTE_PAPER_STYLE;
    const theme = note.theme ?? DEFAULT_NOTE_THEME;
    const font = note.font ?? DEFAULT_NOTE_FONT;
    const pinned = Boolean(note.pinned);

    return (
      <article
        key={note.id}
        className="zolio-note-card zolio-paper zolio-paper-surface"
        data-paper={paperStyle}
        data-theme={theme}
        data-font={font}
        onClick={() => setEditing(noteToDraft(note))}
        role="button"
        tabIndex={0}
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            setEditing(noteToDraft(note));
          }
        }}
      >
        <div className="zolio-card-head">
          <h3 className="zolio-card-title">{note.title || 'Untitled Note'}</h3>
          <div className="zolio-card-actions" onClick={(e) => e.stopPropagation()}>
            <button
              type="button"
              className={`zolio-card-icon-btn ${pinned ? 'pinned' : 'hover-only'}`}
              title={pinned ? 'Unpin note' : 'Pin note'}
              aria-label={pinned ? 'Unpin note' : 'Pin note'}
              aria-pressed={pinned}
              onClick={() => void handleTogglePin(note)}
            >
              <Pin size={14} fill={pinned ? 'currentColor' : 'none'} />
            </button>
            {note.id && (
              <button
                type="button"
                className="zolio-card-icon-btn hover-only danger"
                title="Delete note"
                aria-label="Delete note"
                onClick={() => void handleDelete(note.id!)}
              >
                <Trash2 size={14} />
              </button>
            )}
          </div>
        </div>

        {note.content && <p className="zolio-card-body">{note.content}</p>}

        <div className="zolio-card-footer">
          <span>{formatNoteDate(note.timestamp)}</span>
          <span className="zolio-card-meta-tags">
            <span>{paperStyle}</span>
            <span>·</span>
            <span>{font}</span>
          </span>
        </div>
      </article>
    );
  };

  return (
    <div className="pane-view">
      <div className="zolio-vault">
        <header className="zolio-header">
          <div>
            <div className="zolio-title-row">
              <h2>
                <FileLock2 size={22} color="var(--accent)" />
                Encrypted Notes
              </h2>
              <span className="zolio-encryption-badge">AES-256-GCM · Local Only</span>
            </div>
            <p className="zolio-subtitle">
              Minimalist paper vault stored encrypted in IndexedDB. Never leaves your browser.
            </p>
          </div>

          <button
            type="button"
            className="zolio-new-btn"
            onClick={() => setEditing(createEmptyDraft())}
          >
            <Plus size={16} />
            New Note
          </button>
        </header>

        <section className="zolio-toolbar" aria-label="Search and filter notes">
          <div className="zolio-search-wrap">
            <Search size={15} className="zolio-search-icon" />
            <input
              type="search"
              className="zolio-search-input"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search titles or note contents..."
              aria-label="Search notes"
            />
            {searchQuery && (
              <button
                type="button"
                className="zolio-search-clear"
                onClick={() => setSearchQuery('')}
                aria-label="Clear search"
              >
                <X size={14} />
              </button>
            )}
          </div>

          <div className="zolio-filters-row">
            <div className="zolio-filter-group" role="group" aria-label="Filter by paper style">
              <span className="zolio-filter-label">Paper</span>
              <button
                type="button"
                className={`zolio-pill ${paperFilter === 'all' ? 'active' : ''}`}
                onClick={() => setPaperFilter('all')}
              >
                All
              </button>
              {PAPER_STYLES.map((style) => (
                <button
                  key={style.value}
                  type="button"
                  className={`zolio-pill ${paperFilter === style.value ? 'active' : ''}`}
                  onClick={() =>
                    setPaperFilter(paperFilter === style.value ? 'all' : style.value)
                  }
                >
                  {style.label}
                </button>
              ))}
            </div>

            <div className="zolio-filter-group" role="group" aria-label="Filter by color theme">
              <span className="zolio-filter-label">Theme</span>
              <button
                type="button"
                className={`zolio-pill ${themeFilter === 'all' ? 'active' : ''}`}
                onClick={() => setThemeFilter('all')}
              >
                All
              </button>
              <div className="zolio-theme-swatches">
                {NOTE_THEMES.map((t) => (
                  <button
                    key={t.value}
                    type="button"
                    data-swatch={t.value}
                    className={`zolio-swatch-btn ${themeFilter === t.value ? 'active' : ''}`}
                    title={t.label}
                    aria-label={`Filter by ${t.label} theme`}
                    aria-pressed={themeFilter === t.value}
                    onClick={() =>
                      setThemeFilter(themeFilter === t.value ? 'all' : t.value)
                    }
                  />
                ))}
              </div>
              {hasActiveFilters && (
                <button type="button" className="zolio-pill" onClick={clearFilters}>
                  Reset
                </button>
              )}
            </div>
          </div>
        </section>

        {loading ? (
          <div className="zolio-empty">
            <FileLock2 size={32} opacity={0.45} />
            <p>Decrypting local vault...</p>
          </div>
        ) : notes.length === 0 ? (
          <div className="zolio-empty">
            <FileLock2 size={36} opacity={0.45} />
            <h3>Your paper vault is empty</h3>
            <p>
              Create a note with custom paper texture, theme, and typography. Everything is
              encrypted locally with AES-256-GCM.
            </p>
            <button
              type="button"
              className="zolio-new-btn"
              onClick={() => setEditing(createEmptyDraft())}
            >
              <Plus size={16} />
              Write First Note
            </button>
          </div>
        ) : filteredNotes.length === 0 ? (
          <div className="zolio-empty">
            <Search size={32} opacity={0.45} />
            <h3>No matching notes</h3>
            <p>Try adjusting your search query or clearing active paper/theme filters.</p>
            <button type="button" className="zolio-pill" onClick={clearFilters}>
              Clear Filters
            </button>
          </div>
        ) : (
          <>
            {pinnedNotes.length > 0 && (
              <section className="zolio-section" aria-label="Pinned notes">
                <div className="zolio-section-label">
                  <Pin size={12} />
                  <span>Pinned ({pinnedNotes.length})</span>
                </div>
                <div className="zolio-masonry">{pinnedNotes.map(renderCard)}</div>
              </section>
            )}

            {unpinnedNotes.length > 0 && (
              <section className="zolio-section" aria-label="Notes">
                {pinnedNotes.length > 0 && (
                  <div className="zolio-section-label">
                    <span>Notes ({unpinnedNotes.length})</span>
                  </div>
                )}
                <div className="zolio-masonry">{unpinnedNotes.map(renderCard)}</div>
              </section>
            )}
          </>
        )}
      </div>

      {editing && (
        <div
          className="zolio-editor-backdrop"
          onClick={() => setEditing(null)}
          role="dialog"
          aria-modal="true"
          aria-label={editing.id ? 'Edit encrypted note' : 'New encrypted note'}
        >
          <form
            className="zolio-editor-sheet zolio-paper"
            data-theme={editing.theme}
            data-font={editing.font}
            onClick={(e) => e.stopPropagation()}
            onSubmit={handleSave}
            onKeyDown={handleEditorKeyDown}
          >
            <div className="zolio-editor-topbar">
              <div className="zolio-editor-controls">
                <div className="zolio-segmented" role="group" aria-label="Paper style">
                  {PAPER_STYLES.map((style) => (
                    <button
                      key={style.value}
                      type="button"
                      className={`zolio-seg-btn ${editing.paperStyle === style.value ? 'active' : ''}`}
                      onClick={() => setEditing({ ...editing, paperStyle: style.value })}
                    >
                      {style.label}
                    </button>
                  ))}
                </div>

                <div className="zolio-segmented" role="group" aria-label="Font style">
                  {NOTE_FONTS.map((f) => (
                    <button
                      key={f.value}
                      type="button"
                      className={`zolio-seg-btn ${editing.font === f.value ? 'active' : ''}`}
                      onClick={() => setEditing({ ...editing, font: f.value })}
                    >
                      {f.label}
                    </button>
                  ))}
                </div>

                <div className="zolio-theme-swatches" role="group" aria-label="Paper theme">
                  {NOTE_THEMES.map((t) => (
                    <button
                      key={t.value}
                      type="button"
                      data-swatch={t.value}
                      className={`zolio-swatch-btn ${editing.theme === t.value ? 'active' : ''}`}
                      title={t.label}
                      aria-label={`${t.label} paper`}
                      aria-pressed={editing.theme === t.value}
                      onClick={() => setEditing({ ...editing, theme: t.value })}
                    />
                  ))}
                </div>
              </div>

              <div className="zolio-editor-actions">
                <button
                  type="button"
                  className={`zolio-card-icon-btn ${editing.pinned ? 'pinned' : ''}`}
                  title={editing.pinned ? 'Unpin note' : 'Pin note'}
                  aria-label={editing.pinned ? 'Unpin note' : 'Pin note'}
                  aria-pressed={editing.pinned}
                  onClick={() => setEditing({ ...editing, pinned: !editing.pinned })}
                >
                  <Pin size={15} fill={editing.pinned ? 'currentColor' : 'none'} />
                </button>
                {editing.id && (
                  <button
                    type="button"
                    className="zolio-card-icon-btn danger"
                    title="Delete note"
                    aria-label="Delete note"
                    onClick={() => void handleDelete(editing.id!)}
                  >
                    <Trash2 size={15} />
                  </button>
                )}
                <button
                  type="button"
                  className="zolio-card-icon-btn"
                  title="Close"
                  aria-label="Close editor"
                  onClick={() => setEditing(null)}
                >
                  <X size={16} />
                </button>
              </div>
            </div>

            <div
              className="zolio-editor-body zolio-paper-surface"
              data-paper={editing.paperStyle}
            >
              <input
                type="text"
                className="zolio-editor-title"
                value={editing.title}
                onChange={(e) => setEditing({ ...editing, title: e.target.value })}
                placeholder="Note title..."
                aria-label="Note title"
                autoFocus
              />
              <textarea
                className="zolio-editor-content"
                value={editing.content}
                onChange={(e) => setEditing({ ...editing, content: e.target.value })}
                placeholder="Start writing on your encrypted sheet..."
                aria-label="Note content"
              />
            </div>

            <div className="zolio-editor-footer">
              <div className="zolio-editor-status">
                <FileLock2 size={13} />
                <span>Encrypted locally (AES-256-GCM)</span>
                <span>·</span>
                <span>{editing.content.length} chars</span>
              </div>
              <div className="zolio-editor-footer-btns">
                <button
                  type="button"
                  className="zolio-btn-ghost"
                  onClick={() => setEditing(null)}
                >
                  Cancel
                </button>
                <button type="submit" className="zolio-btn-save" disabled={saving}>
                  <Save size={14} />
                  {saving ? 'Encrypting...' : 'Save Note'}
                </button>
              </div>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
