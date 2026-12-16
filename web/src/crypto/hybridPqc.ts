import { ml_kem768 } from '@noble/post-quantum/ml-kem.js';
import { base64ToBytes, bytesToBase64, decryptWithKey, encryptWithKey, importAesGcmKey } from './aesGcm';

export const HYBRID_HKDF_INFO = 'psiRa-hybrid-pqc-v1';
export const HYBRID_HKDF_SALT = new Uint8Array(32); // 32 zero bytes
export const ML_KEM_SEED_BYTES = 64;
export const ML_KEM_PUBLIC_KEY_BYTES = 1184;
export const ML_KEM_SECRET_KEY_BYTES = 2400;
export const ML_KEM_CIPHERTEXT_BYTES = 1088;
export const PQC_ENVELOPE_PREFIX = 'PQC1:';

const SAFETY_NUMBER_DOMAIN = 'psiRa-safety-v1';
const SAFETY_NUMBER_GROUPS = 12;

const encoder = new TextEncoder();

export function concatBytes(...arrays: Uint8Array[]): Uint8Array {
  const totalLength = arrays.reduce((sum, arr) => sum + arr.length, 0);
  const result = new Uint8Array(totalLength);
  let offset = 0;
  for (const arr of arrays) {
    result.set(arr, offset);
    offset += arr.length;
  }
  return result;
}

export function generateMlKemSeed(): Uint8Array {
  return crypto.getRandomValues(new Uint8Array(ML_KEM_SEED_BYTES));
}

export function deriveMlKemKeyPairFromSeed(seed: Uint8Array): {
  publicKey: Uint8Array;
  secretKey: Uint8Array;
  publicKeyB64: string;
} {
  if (seed.length !== ML_KEM_SEED_BYTES) {
    throw new Error(`ML-KEM-768 seed must be ${ML_KEM_SEED_BYTES} bytes, got ${seed.length}`);
  }
  const { publicKey, secretKey } = ml_kem768.keygen(seed);
  return {
    publicKey,
    secretKey,
    publicKeyB64: bytesToBase64(publicKey),
  };
}

export function encapsulateMlKem(
  recipientPublicKey: Uint8Array,
  msgRand?: Uint8Array,
): {
  cipherText: Uint8Array;
  sharedSecret: Uint8Array;
  cipherTextB64: string;
} {
  if (recipientPublicKey.length !== ML_KEM_PUBLIC_KEY_BYTES) {
    throw new Error(
      `ML-KEM-768 public key must be ${ML_KEM_PUBLIC_KEY_BYTES} bytes, got ${recipientPublicKey.length}`,
    );
  }
  const { cipherText, sharedSecret } = msgRand
    ? ml_kem768.encapsulate(recipientPublicKey, msgRand)
    : ml_kem768.encapsulate(recipientPublicKey);
  return {
    cipherText,
    sharedSecret,
    cipherTextB64: bytesToBase64(cipherText),
  };
}

export function decapsulateMlKem(
  cipherText: Uint8Array,
  secretKey: Uint8Array,
): Uint8Array {
  if (cipherText.length !== ML_KEM_CIPHERTEXT_BYTES) {
    throw new Error(
      `ML-KEM-768 ciphertext must be ${ML_KEM_CIPHERTEXT_BYTES} bytes, got ${cipherText.length}`,
    );
  }
  if (secretKey.length !== ML_KEM_SECRET_KEY_BYTES) {
    throw new Error(
      `ML-KEM-768 secret key must be ${ML_KEM_SECRET_KEY_BYTES} bytes, got ${secretKey.length}`,
    );
  }
  return ml_kem768.decapsulate(cipherText, secretKey);
}

/**
 * Derives a 32-byte AES-256-GCM key from ECDH P-256 shared secret (32 bytes)
 * and ML-KEM-768 shared secret (32 bytes) using HKDF-SHA256:
 *   salt = 32 zero bytes
 *   ikm  = ecdhSecret32 || mlkemSecret32
 *   info = "psiRa-hybrid-pqc-v1"
 */
export async function deriveHybridAesKeyBytes(
  ecdhSecret32: Uint8Array,
  mlkemSecret32: Uint8Array,
): Promise<Uint8Array> {
  if (ecdhSecret32.length !== 32) {
    throw new Error(`ECDH shared secret must be 32 bytes, got ${ecdhSecret32.length}`);
  }
  if (mlkemSecret32.length !== 32) {
    throw new Error(`ML-KEM shared secret must be 32 bytes, got ${mlkemSecret32.length}`);
  }
  const ikm = concatBytes(ecdhSecret32, mlkemSecret32);
  const baseKey = await crypto.subtle.importKey(
    'raw',
    ikm as BufferSource,
    'HKDF',
    false,
    ['deriveBits'],
  );
  const derivedBits = await crypto.subtle.deriveBits(
    {
      name: 'HKDF',
      hash: 'SHA-256',
      salt: HYBRID_HKDF_SALT as BufferSource,
      info: encoder.encode(HYBRID_HKDF_INFO) as BufferSource,
    },
    baseKey,
    256,
  );
  return new Uint8Array(derivedBits);
}

export async function deriveHybridAesKey(
  ecdhSecret32: Uint8Array,
  mlkemSecret32: Uint8Array,
  extractable = false,
): Promise<CryptoKey> {
  const rawBytes = await deriveHybridAesKeyBytes(ecdhSecret32, mlkemSecret32);
  return importAesGcmKey(rawBytes, extractable);
}

export function isHybridPqcEnvelope(ciphertext: string): boolean {
  return ciphertext.startsWith(PQC_ENVELOPE_PREFIX);
}

/**
 * Encrypts plaintext with Hybrid PQC (ECDH P-256 + ML-KEM-768 + HKDF-SHA256).
 * Wire format:
 *   - 3-part (recipient only): "PQC1:<ctRecipientB64>:<aesGcmB64>"
 *   - 5-part (recipient + sender self-read):
 *     "PQC1:<ctRecipientB64>:<aesGcmB64>:<ctSenderB64>:<wrappedAesKeyForSenderB64>"
 */
export async function encryptHybridPqc(
  plaintext: string,
  ecdhSecret32: Uint8Array,
  recipientMlKemPub: Uint8Array,
  senderMlKemPub?: Uint8Array | null,
): Promise<string> {
  const recEnc = encapsulateMlKem(recipientMlKemPub);
  const aesKeyBytes = await deriveHybridAesKeyBytes(ecdhSecret32, recEnc.sharedSecret);
  const aesKey = await importAesGcmKey(aesKeyBytes, false);
  const payloadB64 = await encryptWithKey(plaintext, aesKey);

  if (senderMlKemPub && senderMlKemPub.length === ML_KEM_PUBLIC_KEY_BYTES) {
    const sendEnc = encapsulateMlKem(senderMlKemPub);
    const senderWrapKey = await deriveHybridAesKey(ecdhSecret32, sendEnc.sharedSecret);
    const wrappedAesKeyB64 = await encryptWithKey(bytesToBase64(aesKeyBytes), senderWrapKey);
    return `${PQC_ENVELOPE_PREFIX}${recEnc.cipherTextB64}:${payloadB64}:${sendEnc.cipherTextB64}:${wrappedAesKeyB64}`;
  }

  return `${PQC_ENVELOPE_PREFIX}${recEnc.cipherTextB64}:${payloadB64}`;
}

/**
 * Decrypts a `PQC1:` Hybrid PQC envelope.
 * Tries recipient decapsulation first (`parts[1]` + `parts[2]`); if that fails
 * and sender-recovery parts (`parts[3]` + `parts[4]`) are present, decapsulates
 * `parts[3]` to unwrap the message's AES-256-GCM key.
 */
export async function decryptHybridPqc(
  envelope: string,
  ecdhSecret32: Uint8Array,
  myMlKemSecretKey: Uint8Array,
): Promise<string> {
  if (!isHybridPqcEnvelope(envelope)) {
    throw new Error('Not a PQC1 envelope');
  }
  const parts = envelope.slice(PQC_ENVELOPE_PREFIX.length).split(':');
  if (parts.length !== 2 && parts.length !== 4) {
    throw new Error('Malformed PQC1 envelope');
  }

  const [ctRecipientB64, payloadB64, ctSenderB64, wrappedAesKeyB64] = parts;

  try {
    const ctRecipient = base64ToBytes(ctRecipientB64);
    const mlkemSecret = decapsulateMlKem(ctRecipient, myMlKemSecretKey);
    const aesKey = await deriveHybridAesKey(ecdhSecret32, mlkemSecret);
    return await decryptWithKey(payloadB64, aesKey);
  } catch (recipientErr) {
    if (ctSenderB64 && wrappedAesKeyB64) {
      const ctSender = base64ToBytes(ctSenderB64);
      const mlkemSecretSender = decapsulateMlKem(ctSender, myMlKemSecretKey);
      const senderWrapKey = await deriveHybridAesKey(ecdhSecret32, mlkemSecretSender);
      const rawAesB64 = await decryptWithKey(wrappedAesKeyB64, senderWrapKey);
      const aesKey = await importAesGcmKey(base64ToBytes(rawAesB64), false);
      return await decryptWithKey(payloadB64, aesKey);
    }
    throw recipientErr;
  }
}

function compareBytesLexicographically(a: Uint8Array, b: Uint8Array): number {
  const len = Math.min(a.length, b.length);
  for (let i = 0; i < len; i++) {
    if (a[i] !== b[i]) return a[i] - b[i];
  }
  return a.length - b.length;
}

/**
 * Computes a canonical 60-digit Safety Number fingerprint (12 groups of 5 digits)
 * from both parties' ECDH P-256 SPKI and ML-KEM-768 public keys.
 * Both parties obtain the exact same string regardless of argument order.
 */
export async function computeSafetyNumber(
  myEcdhPubB64: string,
  myPqcPubB64: string | null | undefined,
  theirEcdhPubB64: string,
  theirPqcPubB64: string | null | undefined,
): Promise<string> {
  const myBundle = concatBytes(
    base64ToBytes(myEcdhPubB64),
    myPqcPubB64 ? base64ToBytes(myPqcPubB64) : new Uint8Array(0),
  );
  const theirBundle = concatBytes(
    base64ToBytes(theirEcdhPubB64),
    theirPqcPubB64 ? base64ToBytes(theirPqcPubB64) : new Uint8Array(0),
  );

  const [first, second] =
    compareBytesLexicographically(myBundle, theirBundle) <= 0
      ? [myBundle, theirBundle]
      : [theirBundle, myBundle];

  const input = concatBytes(encoder.encode(SAFETY_NUMBER_DOMAIN), first, second);
  const h0 = new Uint8Array(await crypto.subtle.digest('SHA-256', input as BufferSource));
  const h1 = new Uint8Array(await crypto.subtle.digest('SHA-256', h0 as BufferSource));
  const combined = concatBytes(h0, h1);
  const view = new DataView(combined.buffer, combined.byteOffset, combined.byteLength);

  const groups: string[] = [];
  for (let i = 0; i < SAFETY_NUMBER_GROUPS; i++) {
    const val = view.getUint32(i * 4, false) % 100_000;
    groups.push(String(val).padStart(5, '0'));
  }
  return groups.join(' ');
}
