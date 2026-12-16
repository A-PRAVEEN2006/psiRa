import { describe, expect, it } from 'vitest';
import { base64ToBytes, bytesToBase64, decryptWithFallbackKeys, encryptWithKey, getSharedFallbackKey, importAesGcmKey } from '../aesGcm';
import {
  computeSafetyNumber,
  decapsulateMlKem,
  decryptHybridPqc,
  deriveHybridAesKeyBytes,
  deriveMlKemKeyPairFromSeed,
  encapsulateMlKem,
  encryptHybridPqc,
  ML_KEM_CIPHERTEXT_BYTES,
  ML_KEM_PUBLIC_KEY_BYTES,
  ML_KEM_SECRET_KEY_BYTES,
  ML_KEM_SEED_BYTES,
} from '../hybridPqc';
import {
  deriveRawEcdhSecret,
  exportKeysWithPassphrase,
  generateEcKeyPair,
  getOwnPqcPublicKeyB64,
  getOwnPublicKeyB64,
  importKeysWithPassphrase,
  initializeKeys,
  wipeAllEcdhKeys,
} from '../ecdh';

async function sha256Hex(bytes: Uint8Array): Promise<string> {
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', bytes as BufferSource));
  return Array.from(digest)
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

describe('Hybrid PQC (ECDH P-256 + ML-KEM-768 FIPS 203 + HKDF-SHA256)', () => {
  it('matches the deterministic cross-platform test vector', async () => {
    const mlkemSeed = new Uint8Array(ML_KEM_SEED_BYTES);
    for (let i = 0; i < ML_KEM_SEED_BYTES; i++) mlkemSeed[i] = i;

    const msgRand = new Uint8Array(32);
    for (let i = 0; i < 32; i++) msgRand[i] = 0x10 + i;

    const ecdhSecret32 = new Uint8Array(32);
    for (let i = 0; i < 32; i++) ecdhSecret32[i] = 0xa0 + i;

    const { publicKey, secretKey } = deriveMlKemKeyPairFromSeed(mlkemSeed);
    expect(publicKey.length).toBe(ML_KEM_PUBLIC_KEY_BYTES);
    expect(secretKey.length).toBe(ML_KEM_SECRET_KEY_BYTES);
    expect(await sha256Hex(publicKey)).toBe(
      '0b7934c83125c788995e2ba6bd761e33046b3e40571be53e023309a29f398cc9',
    );

    const enc = encapsulateMlKem(publicKey, msgRand);
    expect(enc.cipherText.length).toBe(ML_KEM_CIPHERTEXT_BYTES);
    expect(await sha256Hex(enc.cipherText)).toBe(
      'bb08c3d05430d233374eebb7e20c866eee0a0092b598e13dc5d9f1b05c51fafb',
    );
    expect(bytesToBase64(enc.sharedSecret)).toBe(
      'f2xSTgVEjPsn/B/Wr1GNRbefUhZgiNGcRANe8ztr0K0=',
    );

    const decSecret = decapsulateMlKem(enc.cipherText, secretKey);
    expect(bytesToBase64(decSecret)).toBe('f2xSTgVEjPsn/B/Wr1GNRbefUhZgiNGcRANe8ztr0K0=');

    const aesKeyBytes = await deriveHybridAesKeyBytes(ecdhSecret32, decSecret);
    expect(aesKeyBytes.length).toBe(32);
    expect(bytesToBase64(aesKeyBytes)).toBe('sTlV8TOgjG0QBIrbITdp9FwSU1108fgl+VptqOSJSro=');
  });

  it('encrypts and decrypts PQC1 envelopes for both recipient and sender', async () => {
    const aliceEc = await generateEcKeyPair();
    const bobEc = await generateEcKeyPair();

    const aliceSeed = new Uint8Array(ML_KEM_SEED_BYTES).fill(1);
    const bobSeed = new Uint8Array(ML_KEM_SEED_BYTES).fill(2);
    const aliceKem = deriveMlKemKeyPairFromSeed(aliceSeed);
    const bobKem = deriveMlKemKeyPairFromSeed(bobSeed);

    const aliceEcdhSecret = await deriveRawEcdhSecret(aliceEc.privateKey, bobEc.publicKeyB64);
    const bobEcdhSecret = await deriveRawEcdhSecret(bobEc.privateKey, aliceEc.publicKeyB64);
    expect(bytesToBase64(aliceEcdhSecret)).toBe(bytesToBase64(bobEcdhSecret));

    // 5-part envelope (recipient + sender self-read)
    const envelope5 = await encryptHybridPqc(
      'Quantum-safe hello!',
      aliceEcdhSecret,
      bobKem.publicKey,
      aliceKem.publicKey,
    );
    expect(envelope5.startsWith('PQC1:')).toBe(true);
    expect(await decryptHybridPqc(envelope5, bobEcdhSecret, bobKem.secretKey)).toBe(
      'Quantum-safe hello!',
    );
    expect(await decryptHybridPqc(envelope5, aliceEcdhSecret, aliceKem.secretKey)).toBe(
      'Quantum-safe hello!',
    );

    // 3-part envelope (recipient only)
    const envelope3 = await encryptHybridPqc(
      'Single recipient payload',
      aliceEcdhSecret,
      bobKem.publicKey,
    );
    expect(envelope3.split(':').length).toBe(3);
    expect(await decryptHybridPqc(envelope3, bobEcdhSecret, bobKem.secretKey)).toBe(
      'Single recipient payload',
    );
  });

  it('computes canonical 60-digit Safety Numbers symmetrically', async () => {
    const aliceEc = await generateEcKeyPair();
    const bobEc = await generateEcKeyPair();
    const aliceKem = deriveMlKemKeyPairFromSeed(new Uint8Array(ML_KEM_SEED_BYTES).fill(3));
    const bobKem = deriveMlKemKeyPairFromSeed(new Uint8Array(ML_KEM_SEED_BYTES).fill(4));

    const snAlice = await computeSafetyNumber(
      aliceEc.publicKeyB64,
      aliceKem.publicKeyB64,
      bobEc.publicKeyB64,
      bobKem.publicKeyB64,
    );
    const snBob = await computeSafetyNumber(
      bobEc.publicKeyB64,
      bobKem.publicKeyB64,
      aliceEc.publicKeyB64,
      aliceKem.publicKeyB64,
    );

    expect(snAlice).toBe(snBob);
    expect(snAlice).toMatch(/^(\d{5} ){11}\d{5}$/);

    // Legacy contact without pqcPublicKey still produces a valid 60-digit Safety Number
    const snLegacy = await computeSafetyNumber(
      aliceEc.publicKeyB64,
      aliceKem.publicKeyB64,
      bobEc.publicKeyB64,
      null,
    );
    expect(snLegacy).toMatch(/^(\d{5} ){11}\d{5}$/);
    expect(snLegacy).not.toBe(snAlice);
  });

  it('exports and imports both ECDH and ML-KEM-768 keys via passphrase backup', async () => {
    await wipeAllEcdhKeys();
    const ecPub = await initializeKeys();
    const pqcPub = await getOwnPqcPublicKeyB64();
    expect(pqcPub).toBeTruthy();
    expect(base64ToBytes(pqcPub!).length).toBe(ML_KEM_PUBLIC_KEY_BYTES);

    const bundle = await exportKeysWithPassphrase('quantum-backup-pass');
    expect(bundle.version).toBe(2);
    expect(bundle.pqcPublicKeyB64).toBe(pqcPub);

    await wipeAllEcdhKeys();
    expect(await getOwnPublicKeyB64()).toBeNull();
    expect(await getOwnPqcPublicKeyB64()).toBeNull();

    const restored = await importKeysWithPassphrase(bundle, 'quantum-backup-pass');
    expect(restored.publicKeyB64).toBe(ecPub);
    expect(restored.pqcPublicKeyB64).toBe(pqcPub);
    expect(await getOwnPqcPublicKeyB64()).toBe(pqcPub);
  });

  it('maintains dual-stack fallback decryption for legacy static and ECDH keys', async () => {
    const fallbackKey = await getSharedFallbackKey();
    const legacyEncrypted = await encryptWithKey('Legacy message', fallbackKey);
    const unrelatedKey = await importAesGcmKey(new Uint8Array(32).fill(9));

    const decrypted = await decryptWithFallbackKeys(legacyEncrypted, unrelatedKey);
    expect(decrypted).toBe('Legacy message');
  });
});
