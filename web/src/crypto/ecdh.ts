import { onValue, ref, remove, set, get } from 'firebase/database';
import { auth, db } from '../config/firebase';
import type { KeyBackupBundle, QrPairingPayload } from '../types/models';
import {
  base64ToBytes,
  bytesToBase64,
  decryptWithFallbackKeys,
  decryptWithKey,
  encryptWithKey,
  getSharedFallbackKey,
  importAesGcmKey,
} from './aesGcm';

const IDB_NAME = 'psira-e2ee-db';
const IDB_VERSION = 1;
const IDB_STORE = 'keys';

const OWN_PRIVATE_KEY_ID = 'own_ec_private_pkcs8';
const OWN_PUBLIC_KEY_ID = 'own_ec_public_spki';

interface StoredDerivedKey {
  theirPubB64: string;
  derivedAesB64: string;
}

// In-memory fallback when IndexedDB is unavailable (e.g. Node/Vitest)
const memoryStore = new Map<string, string>();
const sharedKeyCache = new Map<string, { theirPubB64: string; key: CryptoKey }>();

function hasIndexedDb(): boolean {
  return typeof indexedDB !== 'undefined';
}

function openKeyDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(IDB_NAME, IDB_VERSION);
    req.onupgradeneeded = () => {
      const database = req.result;
      if (!database.objectStoreNames.contains(IDB_STORE)) {
        database.createObjectStore(IDB_STORE);
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

async function idbGet(key: string): Promise<string | null> {
  if (!hasIndexedDb()) {
    return memoryStore.get(key) ?? null;
  }
  const database = await openKeyDb();
  return new Promise((resolve, reject) => {
    const tx = database.transaction(IDB_STORE, 'readonly');
    const req = tx.objectStore(IDB_STORE).get(key);
    req.onsuccess = () => resolve((req.result as string | undefined) ?? null);
    req.onerror = () => reject(req.error);
  });
}

async function idbSet(key: string, value: string): Promise<void> {
  if (!hasIndexedDb()) {
    memoryStore.set(key, value);
    return;
  }
  const database = await openKeyDb();
  return new Promise((resolve, reject) => {
    const tx = database.transaction(IDB_STORE, 'readwrite');
    tx.objectStore(IDB_STORE).put(value, key);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

async function idbDelete(key: string): Promise<void> {
  if (!hasIndexedDb()) {
    memoryStore.delete(key);
    return;
  }
  const database = await openKeyDb();
  return new Promise((resolve, reject) => {
    const tx = database.transaction(IDB_STORE, 'readwrite');
    tx.objectStore(IDB_STORE).delete(key);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}

const EC_PARAMS: EcKeyGenParams = { name: 'ECDH', namedCurve: 'P-256' };

export async function generateEcKeyPair(): Promise<{
  publicKey: CryptoKey;
  privateKey: CryptoKey;
  publicKeyB64: string;
  privateKeyB64: string;
}> {
  const keyPair = await crypto.subtle.generateKey(EC_PARAMS, true, ['deriveBits']);
  const spki = new Uint8Array(await crypto.subtle.exportKey('spki', keyPair.publicKey));
  const pkcs8 = new Uint8Array(await crypto.subtle.exportKey('pkcs8', keyPair.privateKey));
  return {
    publicKey: keyPair.publicKey,
    privateKey: keyPair.privateKey,
    publicKeyB64: bytesToBase64(spki),
    privateKeyB64: bytesToBase64(pkcs8),
  };
}

export async function importPublicKeySpki(spkiB64: string): Promise<CryptoKey> {
  const bytes = base64ToBytes(spkiB64);
  return crypto.subtle.importKey('spki', bytes as BufferSource, EC_PARAMS, true, []);
}

export async function importPrivateKeyPkcs8(pkcs8B64: string): Promise<CryptoKey> {
  const bytes = base64ToBytes(pkcs8B64);
  return crypto.subtle.importKey('pkcs8', bytes as BufferSource, EC_PARAMS, true, ['deriveBits']);
}

/**
 * Computes raw ECDH P-256 shared secret and hashes it with SHA-256 to derive
 * a 32-byte AES-256-GCM key — wire-compatible with Android's ECDHKeyManager.
 */
export async function computeSharedAesKey(
  myPrivateKey: CryptoKey,
  theirPublicKeySpkiB64: string,
): Promise<{ aesKey: CryptoKey; rawAesB64: string }> {
  const theirPub = await importPublicKeySpki(theirPublicKeySpkiB64);
  const rawSecret = await crypto.subtle.deriveBits(
    { name: 'ECDH', public: theirPub },
    myPrivateKey,
    256,
  );
  const aesBytes = new Uint8Array(await crypto.subtle.digest('SHA-256', rawSecret));
  const aesKey = await importAesGcmKey(aesBytes, true);
  return { aesKey, rawAesB64: bytesToBase64(aesBytes) };
}

export async function getOwnPublicKeyB64(): Promise<string | null> {
  return idbGet(OWN_PUBLIC_KEY_ID);
}

export async function getOwnPrivateKey(): Promise<CryptoKey | null> {
  const pkcs8B64 = await idbGet(OWN_PRIVATE_KEY_ID);
  if (!pkcs8B64) return null;
  return importPrivateKeyPkcs8(pkcs8B64);
}

/**
 * Ensures this browser has an ECDH P-256 key pair in IndexedDB and uploads
 * the Base64 SPKI public key to Firebase at `users/$uid/publicKey`.
 */
export async function initializeKeys(uid?: string): Promise<string> {
  const existingPriv = await idbGet(OWN_PRIVATE_KEY_ID);
  const existingPub = await idbGet(OWN_PUBLIC_KEY_ID);

  let pubB64 = existingPub;
  if (existingPriv) {
    try {
      await importPrivateKeyPkcs8(existingPriv);
      if (!pubB64) {
        const targetUid = uid ?? auth.currentUser?.uid;
        if (targetUid) {
          const remotePub = await fetchContactPublicKey(targetUid);
          if (remotePub) {
            await idbSet(OWN_PUBLIC_KEY_ID, remotePub);
            pubB64 = remotePub;
          }
        }
      }
    } catch {
      pubB64 = null;
    }
  } else {
    pubB64 = null;
  }

  if (!pubB64) {
    const generated = await generateEcKeyPair();
    await idbSet(OWN_PRIVATE_KEY_ID, generated.privateKeyB64);
    await idbSet(OWN_PUBLIC_KEY_ID, generated.publicKeyB64);
    pubB64 = generated.publicKeyB64;
  }

  const targetUid = uid ?? auth.currentUser?.uid;
  if (targetUid) {
    await set(ref(db, `users/${targetUid}/publicKey`), pubB64);
  }
  return pubB64;
}

export async function fetchContactPublicKey(contactUid: string): Promise<string | null> {
  const snap = await get(ref(db, `users/${contactUid}/publicKey`));
  const val = snap.val();
  return typeof val === 'string' && val.length > 0 ? val : null;
}

export async function getOrLoadSharedKey(contactUid: string): Promise<CryptoKey | null> {
  const cached = sharedKeyCache.get(contactUid);
  if (cached) return cached.key;

  const stored = await idbGet(`derived_${contactUid}`);
  if (!stored) return null;

  try {
    const parsed = JSON.parse(stored) as StoredDerivedKey;
    const aesBytes = base64ToBytes(parsed.derivedAesB64);
    const key = await importAesGcmKey(aesBytes, true);
    sharedKeyCache.set(contactUid, { theirPubB64: parsed.theirPubB64, key });
    return key;
  } catch {
    return null;
  }
}

export async function deriveSharedKey(contactUid: string): Promise<CryptoKey | null> {
  const myPriv = await getOwnPrivateKey();
  if (!myPriv) return null;

  const theirPubB64 = await fetchContactPublicKey(contactUid);
  if (!theirPubB64) {
    return getOrLoadSharedKey(contactUid);
  }

  const cached = sharedKeyCache.get(contactUid);
  if (cached && cached.theirPubB64 === theirPubB64) {
    return cached.key;
  }

  const { aesKey, rawAesB64 } = await computeSharedAesKey(myPriv, theirPubB64);
  sharedKeyCache.set(contactUid, { theirPubB64, key: aesKey });
  await idbSet(
    `derived_${contactUid}`,
    JSON.stringify({ theirPubB64, derivedAesB64: rawAesB64 } satisfies StoredDerivedKey),
  );
  return aesKey;
}

export async function encryptForContact(
  contactUid: string,
  plaintext: string,
): Promise<string> {
  try {
    const sharedKey = await deriveSharedKey(contactUid);
    if (sharedKey) {
      return await encryptWithKey(plaintext, sharedKey);
    }
  } catch {
    // Fall back to shared static key
  }
  const fallback = await getSharedFallbackKey();
  return encryptWithKey(plaintext, fallback);
}

export async function decryptFromContact(
  contactUid: string,
  ciphertext: string,
): Promise<string> {
  if (!ciphertext) return '';
  let ecdhKey = await getOrLoadSharedKey(contactUid);
  if (!ecdhKey) {
    try {
      ecdhKey = await deriveSharedKey(contactUid);
    } catch {
      ecdhKey = null;
    }
  }
  return decryptWithFallbackKeys(ciphertext, ecdhKey);
}

// ── Passphrase Key Backup & Import (PBKDF2 + AES-GCM) ───────────────────────

async function deriveBackupKey(passphrase: string, salt: Uint8Array): Promise<CryptoKey> {
  const baseKey = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(passphrase) as BufferSource,
    'PBKDF2',
    false,
    ['deriveKey'],
  );
  return crypto.subtle.deriveKey(
    {
      name: 'PBKDF2',
      salt: salt as BufferSource,
      iterations: 100_000,
      hash: 'SHA-256',
    },
    baseKey,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt'],
  );
}

export async function exportKeysWithPassphrase(passphrase: string): Promise<KeyBackupBundle> {
  const pkcs8B64 = await idbGet(OWN_PRIVATE_KEY_ID);
  const spkiB64 = await idbGet(OWN_PUBLIC_KEY_ID);
  if (!pkcs8B64 || !spkiB64) {
    throw new Error('No ECDH key pair available to export.');
  }

  const salt = crypto.getRandomValues(new Uint8Array(16));
  const wrappingKey = await deriveBackupKey(passphrase, salt);
  const payload = JSON.stringify({ pkcs8B64, spkiB64 });
  const encryptedCombinedB64 = await encryptWithKey(payload, wrappingKey);
  const combined = base64ToBytes(encryptedCombinedB64);

  return {
    version: 1,
    saltB64: bytesToBase64(salt),
    ivB64: bytesToBase64(combined.subarray(0, 12)),
    ciphertextB64: bytesToBase64(combined.subarray(12)),
    publicKeyB64: spkiB64,
    createdAt: Date.now(),
  };
}

export async function importKeysWithPassphrase(
  bundle: KeyBackupBundle,
  passphrase: string,
): Promise<{ publicKeyB64: string }> {
  const salt = base64ToBytes(bundle.saltB64);
  const iv = base64ToBytes(bundle.ivB64);
  const ciphertext = base64ToBytes(bundle.ciphertextB64);
  const combined = new Uint8Array(iv.length + ciphertext.length);
  combined.set(iv, 0);
  combined.set(ciphertext, iv.length);

  const wrappingKey = await deriveBackupKey(passphrase, salt);
  const decryptedJson = await decryptWithKey(bytesToBase64(combined), wrappingKey);
  const parsed = JSON.parse(decryptedJson) as { pkcs8B64: string; spkiB64: string };

  // Validate keys before saving
  await importPrivateKeyPkcs8(parsed.pkcs8B64);
  await importPublicKeySpki(parsed.spkiB64);

  await idbSet(OWN_PRIVATE_KEY_ID, parsed.pkcs8B64);
  await idbSet(OWN_PUBLIC_KEY_ID, parsed.spkiB64);
  sharedKeyCache.clear();

  const uid = auth.currentUser?.uid;
  if (uid) {
    await set(ref(db, `users/${uid}/publicKey`), parsed.spkiB64);
  }
  return { publicKeyB64: parsed.spkiB64 };
}

// ── QR Key-Transfer Listener (/qr_pairing/$sessionId) ────────────────────────

export async function importEncryptedPrivateKeyFromPairing(
  webEphPrivateKey: CryptoKey,
  androidEphPubB64: string,
  encryptedKeyB64: string,
  uid?: string,
): Promise<void> {
  const { aesKey } = await computeSharedAesKey(webEphPrivateKey, androidEphPubB64);
  const privPkcs8B64 = await decryptWithKey(encryptedKeyB64, aesKey);
  await importPrivateKeyPkcs8(privPkcs8B64);
  await idbSet(OWN_PRIVATE_KEY_ID, privPkcs8B64);
  if (uid) {
    const remotePub = await fetchContactPublicKey(uid).catch(() => null);
    if (remotePub) {
      await idbSet(OWN_PUBLIC_KEY_ID, remotePub);
    }
  }
  sharedKeyCache.clear();
}

export function listenForQrPairing(
  sessionId: string,
  onImported: (payload: QrPairingPayload) => void,
  onError?: (err: Error) => void,
  webEphPrivateKey?: CryptoKey,
): () => void {
  const pairingRef = ref(db, `qr_pairing/${sessionId}`);
  const unsubscribe = onValue(
    pairingRef,
    async (snap) => {
      const val = snap.val() as (Partial<QrPairingPayload> & {
        ephPubKey?: string;
        encryptedKey?: string;
        uid?: string;
      }) | null;
      if (!val) return;
      try {
        if (val.ephPubKey && val.encryptedKey && webEphPrivateKey) {
          await importEncryptedPrivateKeyFromPairing(
            webEphPrivateKey,
            val.ephPubKey,
            val.encryptedKey,
            val.uid,
          );
          await remove(pairingRef).catch(() => undefined);
          onImported({
            sessionId,
            publicKeyB64: val.ephPubKey,
            privateKeyEncrypted: val.encryptedKey,
            createdAt: val.createdAt ?? Date.now(),
          });
          return;
        }

        if (!val.publicKeyB64) return;
        await importPublicKeySpki(val.publicKeyB64);
        if (val.privateKeyEncrypted) {
          await importPrivateKeyPkcs8(val.privateKeyEncrypted);
          await idbSet(OWN_PRIVATE_KEY_ID, val.privateKeyEncrypted);
        }
        await idbSet(OWN_PUBLIC_KEY_ID, val.publicKeyB64);
        sharedKeyCache.clear();
        await remove(pairingRef).catch(() => undefined);
        onImported(val as QrPairingPayload);
      } catch (err) {
        onError?.(err instanceof Error ? err : new Error(String(err)));
      }
    },
    (err) => {
      onError?.(err);
    },
  );
  return unsubscribe;
}

export async function clearEcdhCache(): Promise<void> {
  sharedKeyCache.clear();
}

export async function wipeAllEcdhKeys(): Promise<void> {
  sharedKeyCache.clear();
  await idbDelete(OWN_PRIVATE_KEY_ID);
  await idbDelete(OWN_PUBLIC_KEY_ID);
}
