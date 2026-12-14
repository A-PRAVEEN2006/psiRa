import { describe, expect, it } from 'vitest';
import { PsiRaConverter } from '../psiraConverter';

describe('PsiRaConverter', () => {
  it('encodes and decodes Tifinagh (Phase 14)', () => {
    const encoded = PsiRaConverter.encode('agent 007');
    expect(encoded).toBe('ⴰⴳⴻⵏⵜ ⦲⦲⦹');
    expect(PsiRaConverter.decode(encoded)).toBe('agent 007');
    expect(PsiRaConverter.decodeAny(encoded)).toBe('agent 007');
  });

  it('decodes Runic era messages via decodeAny', () => {
    // 'psira' in Runic: p=ᛋ, s=ᛖ, i=ᚻ, r=ᛒ, a=ᚠ
    const runic = 'ᛋᛖᚻᛒᚠ ₁₂₃';
    expect(PsiRaConverter.decodeAny(runic)).toBe('psira 123');
  });

  it('decodes APL era messages via decodeAny', () => {
    // 'node 42' in APL: n=⍮, o=⍯, d=⍤, e=⍥, 4=▚, 2=▘
    const apl = '⍮⍯⍤⍥ ▚▘';
    expect(PsiRaConverter.decodeAny(apl)).toBe('node 42');
  });

  it('decodes Ethiopic and Greek era messages via decodeAny', () => {
    // Ethiopic 'ab0': ሀሁሜ ; Greek 'ab1': ρΨ①
    expect(PsiRaConverter.decodeAny('ሀሁሜ')).toBe('ab0');
    expect(PsiRaConverter.decodeAny('ρΨ①')).toBe('ab1');
  });
});
