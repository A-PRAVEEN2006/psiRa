import { describe, expect, it } from 'vitest';
import { decryptWithKey, encryptWithKey } from '../aesGcm';
import {
  computeSharedAesKey,
  exportKeysWithPassphrase,
  generateEcKeyPair,
  getOwnPublicKeyB64,
  importKeysWithPassphrase,
  initializeKeys,
  wipeAllEcdhKeys,
} from '../ecdh';

describe('ECDH P-256 + Key Backup', () => {
  it('derives identical AES-256-GCM shared keys for Alice and Bob', async () => {
    const alice = await generateEcKeyPair();
    const bob = await generateEcKeyPair();

    const aliceShared = await computeSharedAesKey(alice.privateKey, bob.publicKeyB64);
    const bobShared = await computeSharedAesKey(bob.privateKey, alice.publicKeyB64);

    expect(aliceShared.rawAesB64).toBe(bobShared.rawAesB64);

    const encrypted = await encryptWithKey('Top Secret Vector', aliceShared.aesKey);
    const decrypted = await decryptWithKey(encrypted, bobShared.aesKey);
    expect(decrypted).toBe('Top Secret Vector');
  });

  it('exports and imports ECDH keypair with passphrase backup', async () => {
    await wipeAllEcdhKeys();
    const pubB64 = await initializeKeys();
    expect(pubB64.length).toBeGreaterThan(60);

    const bundle = await exportKeysWithPassphrase('correct-horse-battery-staple');
    expect(bundle.version).toBe(1);
    expect(bundle.publicKeyB64).toBe(pubB64);

    await wipeAllEcdhKeys();
    expect(await getOwnPublicKeyB64()).toBeNull();

    const restored = await importKeysWithPassphrase(bundle, 'correct-horse-battery-staple');
    expect(restored.publicKeyB64).toBe(pubB64);
    expect(await getOwnPublicKeyB64()).toBe(pubB64);

    await expect(importKeysWithPassphrase(bundle, 'wrong-passphrase')).rejects.toThrow();
  });
});
