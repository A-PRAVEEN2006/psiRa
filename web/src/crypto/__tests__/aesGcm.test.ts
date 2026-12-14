import { describe, expect, it } from 'vitest';
import {
  base64ToBytes,
  decryptGroupMessage,
  decryptWithFallbackKeys,
  decryptWithKey,
  encryptGroupMessage,
  encryptWithKey,
  getGlobalGroupKey,
  getSharedFallbackKey,
  getSharedFallbackKeyV1,
} from '../aesGcm';

describe('AES-256-GCM', () => {
  it('encrypts with random 12-byte IV prepended and decrypts back', async () => {
    const key = await getGlobalGroupKey();
    const plaintext = 'PsiRa E2EE payload 🔐 2026';

    const ct1 = await encryptWithKey(plaintext, key);
    const ct2 = await encryptWithKey(plaintext, key);

    expect(ct1).not.toBe(ct2); // Fresh random IV each call
    expect(base64ToBytes(ct1).length).toBeGreaterThan(12 + 16);

    expect(await decryptWithKey(ct1, key)).toBe(plaintext);
    expect(await decryptWithKey(ct2, key)).toBe(plaintext);
  });

  it('round-trips group messages with GLOBAL_GROUP_KEY', async () => {
    const ct = await encryptGroupMessage('Enclave Alpha Ready');
    expect(await decryptGroupMessage(ct)).toBe('Enclave Alpha Ready');
  });

  it('decryptWithFallbackKeys decodes v2, v1, and global fallback keys + Runic cipher', async () => {
    const v2Key = await getSharedFallbackKey();
    const v1Key = await getSharedFallbackKeyV1();

    const ctV2 = await encryptWithKey('hello v2', v2Key);
    const ctV1 = await encryptWithKey('ᛋᛖᚻᛒᚠ', v1Key); // 'psira' in Runic

    expect(await decryptWithFallbackKeys(ctV2, null)).toBe('hello v2');
    expect(await decryptWithFallbackKeys(ctV1, null)).toBe('psira');
  });

  it('fails authentication on tampered ciphertext', async () => {
    const key = await getGlobalGroupKey();
    const ct = await encryptWithKey('untampered', key);
    const bytes = base64ToBytes(ct);
    bytes[bytes.length - 1] ^= 0xff;
    const tampered = Buffer.from(bytes).toString('base64');

    await expect(decryptWithKey(tampered, key)).rejects.toThrow();
  });
});
