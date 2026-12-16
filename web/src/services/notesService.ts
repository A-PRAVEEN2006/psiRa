import {
  base64ToBytes,
  bytesToBase64,
  decryptBytesWithKey,
  decryptWithKey,
  encryptBytesWithKey,
  encryptWithKey,
  importAesGcmKey,
} from '../crypto/aesGcm';
import {
  deriveRawEcdhSecret,
  getOwnMlKemSecretKey,
  getOwnPqcPublicKeyB64,
  getOwnPrivateKey,
  getOwnPublicKeyB64,
} from '../crypto/ecdh';
import {
  decapsulateMlKem,
  deriveHybridAesKey,
  encapsulateMlKem,
} from '../crypto/hybridPqc';
import type { Note, NoteFont, NotePaperStyle, NoteTheme } from '../types/models';

const NOTES_DB_NAME = 'psira-notes-db';
const NOTES_DB_VERSION = 1;
const NOTES_STORE = 'notes';
const META_STORE = 'meta';
const LOCAL_KEY_ID = 'notes_aes_key_b64';
const LOCAL_PQC_WRAPPED_KEY_ID = 'notes_pqc_wrapped_key';

const VALID_PAPER_STYLES: ReadonlySet<NotePaperStyle> = new Set([
  'blank',
  'lined',
  'dotted',
  'grid',
]);
const VALID_THEMES: ReadonlySet<NoteTheme> = new Set([
  'cream',
  'night',
  'sage',
  'rose',
  'sky',
  'lavender',
]);
const VALID_FONTS: ReadonlySet<NoteFont> = new Set([
  'sans',
  'serif',
  'mono',
  'handwritten',
]);

export const DEFAULT_NOTE_PAPER_STYLE: NotePaperStyle = 'blank';
export const DEFAULT_NOTE_THEME: NoteTheme = 'cream';
export const DEFAULT_NOTE_FONT: NoteFont = 'sans';
export const DEFAULT_NOTE_PINNED = false;

interface NoteMetadataPayload {
  paperStyle: NotePaperStyle;
  theme: NoteTheme;
  font: NoteFont;
  pinned: boolean;
}

interface StoredNoteRecord {
  id: string;
  titleEnc: string;
  contentEnc: string;
  metaEnc?: string;
  timestamp: number;
}

function normalizeMetadata(input?: Partial<NoteMetadataPayload> | null): NoteMetadataPayload {
  const paperStyle =
    input?.paperStyle && VALID_PAPER_STYLES.has(input.paperStyle)
      ? input.paperStyle
      : DEFAULT_NOTE_PAPER_STYLE;
  const theme =
    input?.theme && VALID_THEMES.has(input.theme)
      ? input.theme
      : DEFAULT_NOTE_THEME;
  const font =
    input?.font && VALID_FONTS.has(input.font)
      ? input.font
      : DEFAULT_NOTE_FONT;
  const pinned = typeof input?.pinned === 'boolean' ? input.pinned : DEFAULT_NOTE_PINNED;

  return { paperStyle, theme, font, pinned };
}

function parseMetadataJson(raw: string): NoteMetadataPayload {
  try {
    const parsed = JSON.parse(raw) as Partial<NoteMetadataPayload>;
    return normalizeMetadata(parsed);
  } catch {
    return normalizeMetadata();
  }
}

const memoryNotes = new Map<string, StoredNoteRecord>();
const memoryMeta = new Map<string, string>();

function hasIndexedDb(): boolean {
  return typeof indexedDB !== 'undefined';
}

function openNotesDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(NOTES_DB_NAME, NOTES_DB_VERSION);
    req.onupgradeneeded = () => {
      const database = req.result;
      if (!database.objectStoreNames.contains(NOTES_STORE)) {
        database.createObjectStore(NOTES_STORE, { keyPath: 'id' });
      }
      if (!database.objectStoreNames.contains(META_STORE)) {
        database.createObjectStore(META_STORE);
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

async function metaGet(key: string): Promise<string | null> {
  if (!hasIndexedDb()) {
    return memoryMeta.get(key) ?? null;
  }
  const db = await openNotesDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(META_STORE, 'readonly');
    const req = tx.objectStore(META_STORE).get(key);
    req.onsuccess = () => resolve((req.result as string | undefined) ?? null);
    req.onerror = () => reject(req.error);
  });
}

async function metaSet(key: string, value: string): Promise<void> {
  if (!hasIndexedDb()) {
    memoryMeta.set(key, value);
    return;
  }
  const db = await openNotesDb();
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(META_STORE, 'readwrite');
    tx.objectStore(META_STORE).put(value, key);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

interface WrappedNotesKey {
  kemCiphertextB64: string;
  wrappedKeyB64: string;
}

async function tryWrapNotesKeyWithHybridPqc(rawBytes: Uint8Array): Promise<boolean> {
  const [ecPriv, ecPubB64, pqcPubB64] = await Promise.all([
    getOwnPrivateKey(),
    getOwnPublicKeyB64(),
    getOwnPqcPublicKeyB64(),
  ]);
  if (!ecPriv || !ecPubB64 || !pqcPubB64) return false;

  const ecdhSecret = await deriveRawEcdhSecret(ecPriv, ecPubB64);
  const enc = encapsulateMlKem(base64ToBytes(pqcPubB64));
  const wrapKey = await deriveHybridAesKey(ecdhSecret, enc.sharedSecret);
  const wrappedKeyB64 = await encryptBytesWithKey(rawBytes, wrapKey);
  await metaSet(
    LOCAL_PQC_WRAPPED_KEY_ID,
    JSON.stringify({ kemCiphertextB64: enc.cipherTextB64, wrappedKeyB64 } satisfies WrappedNotesKey),
  );
  return true;
}

async function getNotesKey(): Promise<CryptoKey> {
  const wrappedJson = await metaGet(LOCAL_PQC_WRAPPED_KEY_ID);
  if (wrappedJson) {
    try {
      const parsed = JSON.parse(wrappedJson) as WrappedNotesKey;
      const [ecPriv, ecPubB64, mlkemSk] = await Promise.all([
        getOwnPrivateKey(),
        getOwnPublicKeyB64(),
        getOwnMlKemSecretKey(),
      ]);
      if (ecPriv && ecPubB64 && mlkemSk) {
        const mlkemSecret = decapsulateMlKem(base64ToBytes(parsed.kemCiphertextB64), mlkemSk);
        const ecdhSecret = await deriveRawEcdhSecret(ecPriv, ecPubB64);
        const wrapKey = await deriveHybridAesKey(ecdhSecret, mlkemSecret);
        const rawBytes = await decryptBytesWithKey(parsed.wrappedKeyB64, wrapKey);
        return importAesGcmKey(rawBytes);
      }
    } catch {
      // Fall through to legacy key if available
    }
  }

  let rawB64 = await metaGet(LOCAL_KEY_ID);
  if (!rawB64) {
    const rawBytes = crypto.getRandomValues(new Uint8Array(32));
    const wrapped = await tryWrapNotesKeyWithHybridPqc(rawBytes).catch(() => false);
    if (!wrapped) {
      rawB64 = bytesToBase64(rawBytes);
      await metaSet(LOCAL_KEY_ID, rawB64);
    }
    return importAesGcmKey(rawBytes);
  }

  const rawBytes = base64ToBytes(rawB64);
  await tryWrapNotesKeyWithHybridPqc(rawBytes).catch(() => false);
  return importAesGcmKey(rawBytes);
}

export async function listNotes(): Promise<Note[]> {
  const key = await getNotesKey();
  let records: StoredNoteRecord[];

  if (!hasIndexedDb()) {
    records = Array.from(memoryNotes.values());
  } else {
    const db = await openNotesDb();
    records = await new Promise((resolve, reject) => {
      const tx = db.transaction(NOTES_STORE, 'readonly');
      const req = tx.objectStore(NOTES_STORE).getAll();
      req.onsuccess = () => resolve((req.result as StoredNoteRecord[]) ?? []);
      req.onerror = () => reject(req.error);
    });
  }

  const notes = await Promise.all(
    records.map(async (rec) => {
      const [title, content, metaRaw] = await Promise.all([
        decryptWithKey(rec.titleEnc, key).catch(() => ''),
        decryptWithKey(rec.contentEnc, key).catch(() => ''),
        rec.metaEnc ? decryptWithKey(rec.metaEnc, key).catch(() => '') : Promise.resolve(''),
      ]);
      const meta = metaRaw ? parseMetadataJson(metaRaw) : normalizeMetadata();

      return {
        id: rec.id,
        title,
        content,
        paperStyle: meta.paperStyle,
        theme: meta.theme,
        font: meta.font,
        pinned: meta.pinned,
        timestamp: rec.timestamp,
      };
    }),
  );

  return notes.sort(
    (a, b) => Number(Boolean(b.pinned)) - Number(Boolean(a.pinned)) || b.timestamp - a.timestamp,
  );
}

export async function saveNote(note: Omit<Note, 'timestamp'> & { timestamp?: number }): Promise<Note> {
  const key = await getNotesKey();
  const id = note.id ?? crypto.randomUUID();
  const timestamp = note.timestamp ?? Date.now();
  const title = note.title ?? '';
  const content = note.content ?? '';
  const meta = normalizeMetadata({
    paperStyle: note.paperStyle,
    theme: note.theme,
    font: note.font,
    pinned: note.pinned,
  });

  const [titleEnc, contentEnc, metaEnc] = await Promise.all([
    encryptWithKey(title, key),
    encryptWithKey(content, key),
    encryptWithKey(JSON.stringify(meta), key),
  ]);

  const record: StoredNoteRecord = {
    id,
    titleEnc,
    contentEnc,
    metaEnc,
    timestamp,
  };

  if (!hasIndexedDb()) {
    memoryNotes.set(id, record);
  } else {
    const db = await openNotesDb();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(NOTES_STORE, 'readwrite');
      tx.objectStore(NOTES_STORE).put(record);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  }

  return {
    id,
    title,
    content,
    paperStyle: meta.paperStyle,
    theme: meta.theme,
    font: meta.font,
    pinned: meta.pinned,
    timestamp,
  };
}

export async function deleteNote(id: string): Promise<void> {
  if (!hasIndexedDb()) {
    memoryNotes.delete(id);
    return;
  }
  const db = await openNotesDb();
  await new Promise<void>((resolve, reject) => {
    const tx = db.transaction(NOTES_STORE, 'readwrite');
    tx.objectStore(NOTES_STORE).delete(id);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}
