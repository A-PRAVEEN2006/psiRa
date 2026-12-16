import { PsiRaConverter } from './psiraConverter';

export const GLOBAL_GROUP_KEY_STR = 'PsiRa_GlobalNet__32ByteGroupKey!';
export const SHARED_FALLBACK_KEY_STR = 'PsiRa_SharedNet__32ByteSecureKey';
export const SHARED_FALLBACK_KEY_V1_STR = 'PsiRa_SharedNet_32ByteSecureKey!';

const IV_SIZE = 12;
const GCM_TAG_BITS = 128;

const encoder = new TextEncoder();
const decoder = new TextDecoder();

export function bytesToBase64(bytes: Uint8Array): string {
  let binary = '';
  const chunkSize = 0x8000;
  for (let i = 0; i < bytes.length; i += chunkSize) {
    const chunk = bytes.subarray(i, i + chunkSize);
    binary += String.fromCharCode(...chunk);
  }
  return btoa(binary);
}

export function base64ToBytes(b64: string): Uint8Array {
  const clean = b64.replace(/\s+/g, '');
  const binary = atob(clean);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

export async function importAesGcmKey(
  rawBytes: Uint8Array,
  extractable = false,
): Promise<CryptoKey> {
  return crypto.subtle.importKey(
    'raw',
    rawBytes as BufferSource,
    { name: 'AES-GCM', length: 256 },
    extractable,
    ['encrypt', 'decrypt'],
  );
}

let globalGroupKeyPromise: Promise<CryptoKey> | null = null;
let sharedFallbackKeyPromise: Promise<CryptoKey> | null = null;
let sharedFallbackKeyV1Promise: Promise<CryptoKey> | null = null;

export function getGlobalGroupKey(): Promise<CryptoKey> {
  if (!globalGroupKeyPromise) {
    globalGroupKeyPromise = importAesGcmKey(encoder.encode(GLOBAL_GROUP_KEY_STR));
  }
  return globalGroupKeyPromise;
}

export function getSharedFallbackKey(): Promise<CryptoKey> {
  if (!sharedFallbackKeyPromise) {
    sharedFallbackKeyPromise = importAesGcmKey(encoder.encode(SHARED_FALLBACK_KEY_STR));
  }
  return sharedFallbackKeyPromise;
}

export function getSharedFallbackKeyV1(): Promise<CryptoKey> {
  if (!sharedFallbackKeyV1Promise) {
    sharedFallbackKeyV1Promise = importAesGcmKey(encoder.encode(SHARED_FALLBACK_KEY_V1_STR));
  }
  return sharedFallbackKeyV1Promise;
}

/**
 * Encrypts raw [plainBytes] using AES-256-GCM with a fresh random 12-byte IV.
 * Output format: Base64( IV || ciphertext || GCM_tag ), NO_WRAP.
 */
export async function encryptBytesWithKey(
  plainBytes: Uint8Array,
  key: CryptoKey,
): Promise<string> {
  const iv = crypto.getRandomValues(new Uint8Array(IV_SIZE));
  const cipherBuffer = await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: iv as BufferSource, tagLength: GCM_TAG_BITS },
    key,
    plainBytes as BufferSource,
  );
  const cipherBytes = new Uint8Array(cipherBuffer);
  const combined = new Uint8Array(IV_SIZE + cipherBytes.length);
  combined.set(iv, 0);
  combined.set(cipherBytes, IV_SIZE);
  return bytesToBase64(combined);
}

/**
 * Decrypts a Base64( IV || ciphertext || GCM_tag ) payload to raw bytes.
 */
export async function decryptBytesWithKey(
  ciphertextB64: string,
  key: CryptoKey,
): Promise<Uint8Array> {
  const combined = base64ToBytes(ciphertextB64);
  if (combined.length <= IV_SIZE) {
    throw new Error('Ciphertext too short');
  }
  const iv = combined.subarray(0, IV_SIZE);
  const ciphertext = combined.subarray(IV_SIZE);
  const plainBuffer = await crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: iv as BufferSource, tagLength: GCM_TAG_BITS },
    key,
    ciphertext as BufferSource,
  );
  return new Uint8Array(plainBuffer);
}

/**
 * Encrypts [plaintext] using AES-256-GCM with a fresh random 12-byte IV.
 * Output format: Base64( IV || ciphertext || GCM_tag ), NO_WRAP.
 */
export async function encryptWithKey(plaintext: string, key: CryptoKey): Promise<string> {
  return encryptBytesWithKey(encoder.encode(plaintext), key);
}

/**
 * Decrypts a Base64( IV || ciphertext || GCM_tag ) payload produced by [encryptWithKey]
 * or Android's AESEncryption.encryptWithKey.
 */
export async function decryptWithKey(ciphertextB64: string, key: CryptoKey): Promise<string> {
  const plainBytes = await decryptBytesWithKey(ciphertextB64, key);
  return decoder.decode(plainBytes);
}

export async function encryptGroupMessage(plaintext: string): Promise<string> {
  const key = await getGlobalGroupKey();
  return encryptWithKey(plaintext, key);
}

export async function decryptGroupMessage(ciphertextB64: string): Promise<string> {
  if (!ciphertextB64) return '';
  try {
    const key = await getGlobalGroupKey();
    const res = await decryptWithKey(ciphertextB64, key);
    return PsiRaConverter.decodeAny(res);
  } catch {
    return PsiRaConverter.decodeAny(ciphertextB64);
  }
}

/**
 * Attempts decryption using primary ECDH key (if provided), then shared static
 * fallback keys (v2, v1), then GLOBAL_GROUP_KEY, and finally PsiRaConverter.decodeAny.
 */
export async function decryptWithFallbackKeys(
  ciphertextB64: string,
  primaryKey?: CryptoKey | null,
): Promise<string> {
  if (!ciphertextB64) return '';

  const candidates: (CryptoKey | null)[] = [
    primaryKey ?? null,
    await getSharedFallbackKey(),
    await getSharedFallbackKeyV1(),
    await getGlobalGroupKey(),
  ];

  for (const key of candidates) {
    if (!key) continue;
    try {
      const res = await decryptWithKey(ciphertextB64, key);
      if (res && res !== ciphertextB64) {
        return PsiRaConverter.decodeAny(res);
      }
      if (res === '') return '';
    } catch {
      // Try next fallback key
    }
  }

  return PsiRaConverter.decodeAny(ciphertextB64);
}
