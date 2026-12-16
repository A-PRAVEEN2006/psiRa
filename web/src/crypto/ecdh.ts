import { onValue, ref, remove, set, get } from 'firebase/database';
import { auth, db } from '../config/firebase';
import type {
  GroupWrappedKeyPayload,
  KeyBackupBundle,
  PqcSessionPayload,
  QrPairingPayload,
} from '../types/models';
import {
  base64ToBytes,
  bytesToBase64,
  decryptBytesWithKey,
  decryptWithFallbackKeys,
  decryptWithKey,
  encryptBytesWithKey,
  encryptWithKey,
  getSharedFallbackKey,
  importAesGcmKey,
} from './aesGcm';
import {
  computeSafetyNumber,
  decapsulateMlKem,
  decryptHybridPqc,
  deriveHybridAesKey,
  deriveHybridAesKeyBytes,
  deriveMlKemKeyPairFromSeed,
  encapsulateMlKem,
  generateMlKemSeed,
  isHybridPqcEnvelope,
  ML_KEM_PUBLIC_KEY_BYTES,
  ML_KEM_SEED_BYTES,
} from './hybridPqc';
import { PsiRaConverter } from './psiraConverter';

const IDB_NAME = 'psira-e2ee-db';
const IDB_VERSION = 1;
const IDB_STORE = 'keys';

const OWN_PRIVATE_KEY_ID = 'own_ec_private_pkcs8';
const OWN_PUBLIC_KEY_ID = 'own_ec_public_spki';
const OWN_MLKEM_SEED_ID = 'own_mlkem_seed_64';
const OWN_MLKEM_PUBLIC_KEY_ID = 'own_mlkem_public_1184';

interface StoredDerivedKey {
  theirPubB64: string;
  derivedAesB64: string;
}

interface StoredHybridSessionKey {
  kemCiphertextB64: string;
  responderPqcPubB64: string;
  aesB64: string;
}

// In-memory fallback when IndexedDB is unavailable (e.g. Node/Vitest)
const memoryStore = new Map<string, string>();
const sharedKeyCache = new Map<string, { theirPubB64: string; key: CryptoKey }>();
const hybridKeyCache = new Map<string, { kemCiphertextB64: string; key: CryptoKey }>();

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

export async function deriveRawEcdhSecret(
  myPrivateKey: CryptoKey,
  theirPublicKeySpkiB64: string,
): Promise<Uint8Array> {
  const theirPub = await importPublicKeySpki(theirPublicKeySpkiB64);
  const rawSecret = await crypto.subtle.deriveBits(
    { name: 'ECDH', public: theirPub },
    myPrivateKey,
    256,
  );
  return new Uint8Array(rawSecret);
}

/**
 * Computes raw ECDH P-256 shared secret and hashes it with SHA-256 to derive
 * a 32-byte AES-256-GCM key — legacy wire-compatible with Android's ECDHKeyManager.
 */
export async function computeSharedAesKey(
  myPrivateKey: CryptoKey,
  theirPublicKeySpkiB64: string,
): Promise<{ aesKey: CryptoKey; rawAesB64: string }> {
  const rawSecret = await deriveRawEcdhSecret(myPrivateKey, theirPublicKeySpkiB64);
  const aesBytes = new Uint8Array(
    await crypto.subtle.digest('SHA-256', rawSecret as BufferSource),
  );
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

export async function getOwnPqcPublicKeyB64(): Promise<string | null> {
  return idbGet(OWN_MLKEM_PUBLIC_KEY_ID);
}

export async function getOwnMlKemSeedBytes(): Promise<Uint8Array | null> {
  const b64 = await idbGet(OWN_MLKEM_SEED_ID);
  if (!b64) return null;
  const bytes = base64ToBytes(b64);
  return bytes.length === ML_KEM_SEED_BYTES ? bytes : null;
}

export async function getOwnMlKemSecretKey(): Promise<Uint8Array | null> {
  const seed = await getOwnMlKemSeedBytes();
  if (!seed) return null;
  return deriveMlKemKeyPairFromSeed(seed).secretKey;
}

async function ensureMlKemKeys(uid?: string): Promise<string> {
  let seedBytes = await getOwnMlKemSeedBytes();
  if (!seedBytes) {
    seedBytes = generateMlKemSeed();
    await idbSet(OWN_MLKEM_SEED_ID, bytesToBase64(seedBytes));
  }
  const { publicKeyB64 } = deriveMlKemKeyPairFromSeed(seedBytes);
  await idbSet(OWN_MLKEM_PUBLIC_KEY_ID, publicKeyB64);

  const targetUid = uid ?? auth.currentUser?.uid;
  if (targetUid) {
    await set(ref(db, `users/${targetUid}/pqcPublicKey`), publicKeyB64);
  }
  return publicKeyB64;
}

/**
 * Ensures this browser has both an ECDH P-256 key pair and a 64-byte ML-KEM-768
 * seed in IndexedDB, and uploads `users/$uid/publicKey` + `users/$uid/pqcPublicKey`.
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

  await ensureMlKemKeys(targetUid);
  return pubB64;
}

export async function fetchContactPublicKey(contactUid: string): Promise<string | null> {
  const snap = await get(ref(db, `users/${contactUid}/publicKey`));
  const val = snap.val();
  return typeof val === 'string' && val.length > 0 ? val : null;
}

export async function fetchContactPqcPublicKey(contactUid: string): Promise<string | null> {
  const snap = await get(ref(db, `users/${contactUid}/pqcPublicKey`));
  const val = snap.val();
  if (typeof val !== 'string' || val.length === 0) return null;
  try {
    return base64ToBytes(val).length === ML_KEM_PUBLIC_KEY_BYTES ? val : null;
  } catch {
    return null;
  }
}

export async function getContactSafetyNumber(contactUid: string): Promise<string | null> {
  const [myEcPub, myPqcPub, theirEcPub, theirPqcPub] = await Promise.all([
    getOwnPublicKeyB64(),
    getOwnPqcPublicKeyB64(),
    fetchContactPublicKey(contactUid),
    fetchContactPqcPublicKey(contactUid),
  ]);
  if (!myEcPub || !theirEcPub) return null;
  return computeSafetyNumber(myEcPub, myPqcPub, theirEcPub, theirPqcPub);
}

// ── Hybrid PQC 1-on-1 Session (chats/$channelId/pqc_session) ─────────────────

function getChannelId(uidA: string, uidB: string): string {
  return uidA < uidB ? `${uidA}_${uidB}` : `${uidB}_${uidA}`;
}

export async function getOrLoadHybridSessionKey(
  myUid: string,
  contactUid: string,
): Promise<CryptoKey | null> {
  const channelId = getChannelId(myUid, contactUid);
  const cached = hybridKeyCache.get(channelId);
  if (cached) return cached.key;

  const stored = await idbGet(`hybrid_pqc_${channelId}`);
  if (!stored) return null;

  try {
    const parsed = JSON.parse(stored) as StoredHybridSessionKey;
    const key = await importAesGcmKey(base64ToBytes(parsed.aesB64), true);
    hybridKeyCache.set(channelId, { kemCiphertextB64: parsed.kemCiphertextB64, key });
    return key;
  } catch {
    return null;
  }
}

async function cacheHybridSessionKey(
  channelId: string,
  kemCiphertextB64: string,
  responderPqcPubB64: string,
  aesBytes: Uint8Array,
): Promise<CryptoKey> {
  const key = await importAesGcmKey(aesBytes, true);
  hybridKeyCache.set(channelId, { kemCiphertextB64, key });
  await idbSet(
    `hybrid_pqc_${channelId}`,
    JSON.stringify({
      kemCiphertextB64,
      responderPqcPubB64,
      aesB64: bytesToBase64(aesBytes),
    } satisfies StoredHybridSessionKey),
  );
  return key;
}

export async function deriveHybridSessionKey(
  myUid: string,
  contactUid: string,
): Promise<CryptoKey | null> {
  const myEcPriv = await getOwnPrivateKey();
  const myEcPubB64 = await getOwnPublicKeyB64();
  if (!myEcPriv || !myEcPubB64) return null;

  const channelId = getChannelId(myUid, contactUid);
  const sessionRef = ref(db, `chats/${channelId}/pqc_session`);
  const snap = await get(sessionRef);
  const existing = snap.val() as Partial<PqcSessionPayload> | null;

  if (
    existing?.kemCiphertextB64 &&
    existing.initiatorUid &&
    existing.responderUid &&
    existing.initiatorEcPubB64 &&
    existing.responderEcPubB64
  ) {
    const cached = hybridKeyCache.get(channelId);
    if (cached && cached.kemCiphertextB64 === existing.kemCiphertextB64) {
      return cached.key;
    }

    const storedRaw = await idbGet(`hybrid_pqc_${channelId}`);
    if (storedRaw) {
      try {
        const parsed = JSON.parse(storedRaw) as StoredHybridSessionKey;
        if (parsed.kemCiphertextB64 === existing.kemCiphertextB64) {
          const key = await importAesGcmKey(base64ToBytes(parsed.aesB64), true);
          hybridKeyCache.set(channelId, { kemCiphertextB64: parsed.kemCiphertextB64, key });
          return key;
        }
      } catch {
        // Ignore corrupt cache
      }
    }

    if (existing.responderUid === myUid) {
      const myMlKemSk = await getOwnMlKemSecretKey();
      if (myMlKemSk) {
        const mlkemSecret = decapsulateMlKem(base64ToBytes(existing.kemCiphertextB64), myMlKemSk);
        const ecdhSecret = await deriveRawEcdhSecret(myEcPriv, existing.initiatorEcPubB64);
        const aesBytes = await deriveHybridAesKeyBytes(ecdhSecret, mlkemSecret);
        return cacheHybridSessionKey(
          channelId,
          existing.kemCiphertextB64,
          existing.responderPqcPubB64 ?? '',
          aesBytes,
        );
      }
    }
  }

  // Initiate a new Hybrid PQC session if contact has pqcPublicKey
  const [theirEcPubB64, theirPqcPubB64] = await Promise.all([
    fetchContactPublicKey(contactUid),
    fetchContactPqcPublicKey(contactUid),
  ]);
  if (!theirEcPubB64 || !theirPqcPubB64) {
    return null;
  }

  const enc = encapsulateMlKem(base64ToBytes(theirPqcPubB64));
  const ecdhSecret = await deriveRawEcdhSecret(myEcPriv, theirEcPubB64);
  const aesBytes = await deriveHybridAesKeyBytes(ecdhSecret, enc.sharedSecret);

  const sessionPayload: PqcSessionPayload = {
    initiatorUid: myUid,
    responderUid: contactUid,
    initiatorEcPubB64: myEcPubB64,
    responderEcPubB64: theirEcPubB64,
    responderPqcPubB64: theirPqcPubB64,
    kemCiphertextB64: enc.cipherTextB64,
    createdAt: Date.now(),
  };
  await set(sessionRef, sessionPayload);

  return cacheHybridSessionKey(channelId, enc.cipherTextB64, theirPqcPubB64, aesBytes);
}

// ── Legacy ECDH Key Derivation ───────────────────────────────────────────────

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
  const myUid = auth.currentUser?.uid;
  if (myUid) {
    try {
      const hybridKey = await deriveHybridSessionKey(myUid, contactUid);
      if (hybridKey) {
        return await encryptWithKey(plaintext, hybridKey);
      }
    } catch {
      // Fall back to legacy ECDH
    }
  }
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

  // Support inline PQC1: envelopes if received
  if (isHybridPqcEnvelope(ciphertext)) {
    const myEcPriv = await getOwnPrivateKey();
    const myMlKemSk = await getOwnMlKemSecretKey();
    const theirEcPub = await fetchContactPublicKey(contactUid);
    if (myEcPriv && myMlKemSk && theirEcPub) {
      try {
        const ecdhSecret = await deriveRawEcdhSecret(myEcPriv, theirEcPub);
        const res = await decryptHybridPqc(ciphertext, ecdhSecret, myMlKemSk);
        return PsiRaConverter.decodeAny(res);
      } catch {
        // Fall through
      }
    }
  }

  // Try Hybrid PQC session key first
  const myUid = auth.currentUser?.uid;
  if (myUid) {
    let hybridKey = await getOrLoadHybridSessionKey(myUid, contactUid);
    if (!hybridKey) {
      try {
        hybridKey = await deriveHybridSessionKey(myUid, contactUid);
      } catch {
        hybridKey = null;
      }
    }
    if (hybridKey) {
      try {
        const res = await decryptWithKey(ciphertext, hybridKey);
        return PsiRaConverter.decodeAny(res);
      } catch {
        // Message may be legacy ECDH or static fallback; continue below
      }
    }
  }

  // Legacy ECDH + static fallback keys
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

// ── Group Key Wrapping (groups/$groupId/keys/$memberUid) ─────────────────────

export async function wrapGroupKeyForMember(
  memberUid: string,
  groupKeyBytes: Uint8Array,
  senderUid: string,
): Promise<GroupWrappedKeyPayload> {
  const myEcPriv = await getOwnPrivateKey();
  const myEcPubB64 = await getOwnPublicKeyB64();
  if (!myEcPriv || !myEcPubB64) {
    throw new Error('Local ECDH key pair is required to wrap group key.');
  }

  const [memberEcPubB64, memberPqcPubB64] = await Promise.all([
    fetchContactPublicKey(memberUid),
    fetchContactPqcPublicKey(memberUid),
  ]);
  if (!memberEcPubB64) {
    throw new Error(`Member ${memberUid} has no published public key.`);
  }

  if (memberPqcPubB64) {
    const ecdhSecret = await deriveRawEcdhSecret(myEcPriv, memberEcPubB64);
    const enc = encapsulateMlKem(base64ToBytes(memberPqcPubB64));
    const wrapKey = await deriveHybridAesKey(ecdhSecret, enc.sharedSecret);
    const wrappedKeyB64 = await encryptBytesWithKey(groupKeyBytes, wrapKey);
    return {
      wrappedKeyB64,
      kemCiphertextB64: enc.cipherTextB64,
      senderUid,
      senderEcPubB64: myEcPubB64,
      version: 'pqc-v1',
    };
  }

  const { aesKey } = await computeSharedAesKey(myEcPriv, memberEcPubB64);
  const wrappedKeyB64 = await encryptBytesWithKey(groupKeyBytes, aesKey);
  return {
    wrappedKeyB64,
    kemCiphertextB64: null,
    senderUid,
    senderEcPubB64: myEcPubB64,
    version: 'ecdh-v1',
  };
}

export async function unwrapGroupKey(payload: GroupWrappedKeyPayload): Promise<Uint8Array> {
  const myEcPriv = await getOwnPrivateKey();
  if (!myEcPriv) {
    throw new Error('Local ECDH private key missing.');
  }

  if (payload.version === 'pqc-v1' && payload.kemCiphertextB64) {
    const myMlKemSk = await getOwnMlKemSecretKey();
    if (!myMlKemSk) {
      throw new Error('Local ML-KEM-768 secret key missing.');
    }
    const mlkemSecret = decapsulateMlKem(base64ToBytes(payload.kemCiphertextB64), myMlKemSk);
    const ecdhSecret = await deriveRawEcdhSecret(myEcPriv, payload.senderEcPubB64);
    const wrapKey = await deriveHybridAesKey(ecdhSecret, mlkemSecret);
    return decryptBytesWithKey(payload.wrappedKeyB64, wrapKey);
  }

  const { aesKey } = await computeSharedAesKey(myEcPriv, payload.senderEcPubB64);
  return decryptBytesWithKey(payload.wrappedKeyB64, aesKey);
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
  const mlkemSeedB64 = await idbGet(OWN_MLKEM_SEED_ID);
  const pqcPublicKeyB64 = await idbGet(OWN_MLKEM_PUBLIC_KEY_ID);

  const salt = crypto.getRandomValues(new Uint8Array(16));
  const wrappingKey = await deriveBackupKey(passphrase, salt);
  const payload = JSON.stringify({
    pkcs8B64,
    spkiB64,
    ...(mlkemSeedB64 ? { mlkemSeedB64 } : {}),
    ...(pqcPublicKeyB64 ? { pqcPublicKeyB64 } : {}),
  });
  const encryptedCombinedB64 = await encryptWithKey(payload, wrappingKey);
  const combined = base64ToBytes(encryptedCombinedB64);

  return {
    version: mlkemSeedB64 ? 2 : 1,
    saltB64: bytesToBase64(salt),
    ivB64: bytesToBase64(combined.subarray(0, 12)),
    ciphertextB64: bytesToBase64(combined.subarray(12)),
    publicKeyB64: spkiB64,
    ...(pqcPublicKeyB64 ? { pqcPublicKeyB64 } : {}),
    createdAt: Date.now(),
  };
}

export async function importKeysWithPassphrase(
  bundle: KeyBackupBundle,
  passphrase: string,
): Promise<{ publicKeyB64: string; pqcPublicKeyB64?: string }> {
  const salt = base64ToBytes(bundle.saltB64);
  const iv = base64ToBytes(bundle.ivB64);
  const ciphertext = base64ToBytes(bundle.ciphertextB64);
  const combined = new Uint8Array(iv.length + ciphertext.length);
  combined.set(iv, 0);
  combined.set(ciphertext, iv.length);

  const wrappingKey = await deriveBackupKey(passphrase, salt);
  const decryptedJson = await decryptWithKey(bytesToBase64(combined), wrappingKey);
  const parsed = JSON.parse(decryptedJson) as {
    pkcs8B64: string;
    spkiB64: string;
    mlkemSeedB64?: string;
    pqcPublicKeyB64?: string;
  };

  // Validate keys before saving
  await importPrivateKeyPkcs8(parsed.pkcs8B64);
  await importPublicKeySpki(parsed.spkiB64);

  await idbSet(OWN_PRIVATE_KEY_ID, parsed.pkcs8B64);
  await idbSet(OWN_PUBLIC_KEY_ID, parsed.spkiB64);

  let derivedPqcPubB64: string | undefined;
  if (parsed.mlkemSeedB64) {
    const seedBytes = base64ToBytes(parsed.mlkemSeedB64);
    const { publicKeyB64 } = deriveMlKemKeyPairFromSeed(seedBytes);
    await idbSet(OWN_MLKEM_SEED_ID, parsed.mlkemSeedB64);
    await idbSet(OWN_MLKEM_PUBLIC_KEY_ID, publicKeyB64);
    derivedPqcPubB64 = publicKeyB64;
  }

  sharedKeyCache.clear();
  hybridKeyCache.clear();

  const uid = auth.currentUser?.uid;
  if (uid) {
    await set(ref(db, `users/${uid}/publicKey`), parsed.spkiB64);
    if (derivedPqcPubB64) {
      await set(ref(db, `users/${uid}/pqcPublicKey`), derivedPqcPubB64);
    }
  }
  return { publicKeyB64: parsed.spkiB64, pqcPublicKeyB64: derivedPqcPubB64 };
}

// ── QR Key-Transfer Listener (/qr_pairing/$sessionId) ────────────────────────

export async function importEncryptedPrivateKeyFromPairing(
  webEphPrivateKey: CryptoKey,
  androidEphPubB64: string,
  encryptedKeyB64: string,
  uid?: string,
  encryptedPqcSeedB64?: string,
): Promise<void> {
  const { aesKey } = await computeSharedAesKey(webEphPrivateKey, androidEphPubB64);
  const decryptedPayload = await decryptWithKey(encryptedKeyB64, aesKey);

  let ecPrivPkcs8B64 = decryptedPayload;
  let pqcSeedB64 = encryptedPqcSeedB64
    ? await decryptWithKey(encryptedPqcSeedB64, aesKey)
    : undefined;

  if (decryptedPayload.trim().startsWith('{')) {
    const parsed = JSON.parse(decryptedPayload) as {
      ecPrivPkcs8B64?: string;
      pkcs8B64?: string;
      pqcSeedB64?: string;
    };
    ecPrivPkcs8B64 = parsed.ecPrivPkcs8B64 ?? parsed.pkcs8B64 ?? '';
    if (!pqcSeedB64 && parsed.pqcSeedB64) {
      pqcSeedB64 = parsed.pqcSeedB64;
    }
  }

  await importPrivateKeyPkcs8(ecPrivPkcs8B64);
  await idbSet(OWN_PRIVATE_KEY_ID, ecPrivPkcs8B64);

  if (pqcSeedB64) {
    const seedBytes = base64ToBytes(pqcSeedB64);
    const { publicKeyB64 } = deriveMlKemKeyPairFromSeed(seedBytes);
    await idbSet(OWN_MLKEM_SEED_ID, pqcSeedB64);
    await idbSet(OWN_MLKEM_PUBLIC_KEY_ID, publicKeyB64);
    if (uid) {
      await set(ref(db, `users/${uid}/pqcPublicKey`), publicKeyB64).catch(() => undefined);
    }
  }

  if (uid) {
    const remotePub = await fetchContactPublicKey(uid).catch(() => null);
    if (remotePub) {
      await idbSet(OWN_PUBLIC_KEY_ID, remotePub);
    }
  }
  sharedKeyCache.clear();
  hybridKeyCache.clear();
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
        encryptedPqcSeed?: string;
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
            val.encryptedPqcSeed,
          );
          await remove(pairingRef).catch(() => undefined);
          onImported({
            sessionId,
            publicKeyB64: val.ephPubKey,
            privateKeyEncrypted: val.encryptedKey,
            pqcSeedB64: val.pqcSeedB64,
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
        if (val.pqcSeedB64) {
          const seedBytes = base64ToBytes(val.pqcSeedB64);
          const { publicKeyB64 } = deriveMlKemKeyPairFromSeed(seedBytes);
          await idbSet(OWN_MLKEM_SEED_ID, val.pqcSeedB64);
          await idbSet(OWN_MLKEM_PUBLIC_KEY_ID, publicKeyB64);
        }
        await idbSet(OWN_PUBLIC_KEY_ID, val.publicKeyB64);
        sharedKeyCache.clear();
        hybridKeyCache.clear();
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
  hybridKeyCache.clear();
}

export async function wipeAllEcdhKeys(): Promise<void> {
  sharedKeyCache.clear();
  hybridKeyCache.clear();
  await idbDelete(OWN_PRIVATE_KEY_ID);
  await idbDelete(OWN_PUBLIC_KEY_ID);
  await idbDelete(OWN_MLKEM_SEED_ID);
  await idbDelete(OWN_MLKEM_PUBLIC_KEY_ID);
}
