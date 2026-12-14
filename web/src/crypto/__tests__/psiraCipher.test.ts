import { describe, expect, it } from 'vitest';
import { PsiraCipher } from '../psiraCipher';

describe('PsiraCipher', () => {
  it('round-trips Base64 through toAlien and toBase64', () => {
    const sampleB64 = 'SGVsbG8sIFBzaVJhKzEvMjM0NTY3ODk9';
    const alien = PsiraCipher.toAlien(sampleB64);
    expect(alien).not.toBe(sampleB64);
    expect(PsiraCipher.toBase64(alien)).toBe(sampleB64);
  });

  it('pads and unpads payload to targetSize', () => {
    const alien = PsiraCipher.toAlien('SGVsbG8=');
    const padded = PsiraCipher.padPayload(alien, 128);
    expect(padded.length).toBe(128);
    expect(padded.includes('■')).toBe(true);
    expect(PsiraCipher.unpadPayload(padded)).toBe(alien);
  });

  it('leaves payload unchanged if already >= targetSize', () => {
    const longAlien = '⍙'.repeat(600);
    expect(PsiraCipher.padPayload(longAlien, 512)).toBe(longAlien);
  });
});
