import { describe, expect, it } from 'vitest';
import {
  DEFAULT_NOTE_FONT,
  DEFAULT_NOTE_PAPER_STYLE,
  DEFAULT_NOTE_PINNED,
  DEFAULT_NOTE_THEME,
  deleteNote,
  listNotes,
  saveNote,
} from '../notesService';

describe('notesService', () => {
  it('saves and lists encrypted notes with paper metadata and defaults', async () => {
    const defaultNote = await saveNote({
      title: 'Default Sheet',
      content: 'Plain note content',
      timestamp: 1000,
    });

    expect(defaultNote.paperStyle).toBe(DEFAULT_NOTE_PAPER_STYLE);
    expect(defaultNote.theme).toBe(DEFAULT_NOTE_THEME);
    expect(defaultNote.font).toBe(DEFAULT_NOTE_FONT);
    expect(defaultNote.pinned).toBe(DEFAULT_NOTE_PINNED);

    const styledPinnedNote = await saveNote({
      title: 'Pinned Grid',
      content: 'Architecture sketch',
      paperStyle: 'grid',
      theme: 'night',
      font: 'mono',
      pinned: true,
      timestamp: 500,
    });

    const notes = await listNotes();
    expect(notes.length).toBeGreaterThanOrEqual(2);
    // Pinned note should be sorted first even with older timestamp
    expect(notes[0].id).toBe(styledPinnedNote.id);
    expect(notes[0].paperStyle).toBe('grid');
    expect(notes[0].theme).toBe('night');
    expect(notes[0].font).toBe('mono');
    expect(notes[0].pinned).toBe(true);

    if (defaultNote.id) await deleteNote(defaultNote.id);
    if (styledPinnedNote.id) await deleteNote(styledPinnedNote.id);
  });
});
