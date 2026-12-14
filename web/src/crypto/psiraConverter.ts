/**
 * Multi-era cipher converter for PsiRa's visual encoding system.
 * Exact port of com.project1.psira.converter.PsiRaConverter.
 */

// Phase 14: Tifinagh (Berber) Geometric Alphabet
const TIFINAGH_MAP: Record<string, string> = {
  a: 'ⴰ', b: 'ⴱ', c: 'ⵛ', d: 'ⴷ', e: 'ⴻ',
  f: 'ⴼ', g: 'ⴳ', h: 'ⵀ', i: 'ⵉ', j: 'ⵊ',
  k: 'ⴽ', l: 'ⵍ', m: 'ⵎ', n: 'ⵏ', o: 'ⵄ',
  p: 'ⵒ', q: 'ⵗ', r: 'ⵔ', s: 'ⵙ', t: 'ⵜ',
  u: 'ⵓ', v: 'ⵖ', w: 'ⵡ', x: 'ⵅ', y: 'ⵢ', z: 'ⵣ',
  '0': '⦲', '1': '⦳', '2': '⦴', '3': '⦵', '4': '⦶',
  '5': '⦷', '6': '⦸', '7': '⦹', '8': '⦺', '9': '⦻',
  ' ': ' ',
};

// Legacy map 5 — Circled numbers era + Greek
const LEGACY_MAP_GREEK: Record<string, string> = {
  a: 'ρ', b: 'Ψ', c: 'Ͼ', d: 'Δ', e: 'Σ',
  f: 'Φ', g: 'Ω', h: 'λ', i: 'ι', j: 'ξ',
  k: 'κ', l: 'ζ', m: 'η', n: 'ν', o: 'ʘ',
  p: 'π', q: 'Θ', r: 'Г', s: '§', t: 'τ',
  u: 'μ', v: '∇', w: 'ω', x: 'χ', y: 'γ', z: 'ϟ',
  '0': '⓪', '1': '①', '2': '②', '3': '③', '4': '④',
  '5': '⑤', '6': '⑥', '7': '⑦', '8': '⑧', '9': '⑨',
};

// Legacy map 4 — Ethiopic era
const LEGACY_MAP_ETHIOPIC: Record<string, string> = {
  a: 'ሀ', b: 'ሁ', c: 'ሂ', d: 'ሃ', e: 'ሄ',
  f: 'ህ', g: 'ሆ', h: 'ለ', i: 'ሉ', j: 'ሊ',
  k: 'ላ', l: 'ሌ', m: 'ል', n: 'ሎ', o: 'ሐ',
  p: 'ሑ', q: 'ሒ', r: 'ሓ', s: 'ሔ', t: 'ሕ',
  u: 'ሖ', v: 'ሗ', w: 'መ', x: 'ሙ', y: 'ሚ', z: 'ማ',
  '0': 'ሜ', '1': 'ም', '2': 'ሞ', '3': 'ሠ', '4': 'ሡ',
  '5': 'ሢ', '6': 'ሣ', '7': 'ሤ', '8': 'ሥ', '9': 'ሦ',
};

// Legacy map 3 — Runic era
const LEGACY_MAP_RUNIC: Record<string, string> = {
  a: 'ᚠ', b: 'ᚢ', c: 'ᚦ', d: 'ᚩ', e: 'ᚱ',
  f: 'ᚳ', g: 'ᚷ', h: 'ᚹ', i: 'ᚻ', j: 'ᚾ',
  k: 'ᛁ', l: 'ᛄ', m: 'ᛇ', n: 'ᛈ', o: 'ᛉ',
  p: 'ᛋ', q: 'ᛏ', r: 'ᛒ', s: 'ᛖ', t: 'ᛗ',
  u: 'ᛚ', v: 'ᛜ', w: 'ᛞ', x: 'ᛟ', y: 'ᚫ', z: 'ᛃ',
  '0': '₀', '1': '₁', '2': '₂', '3': '₃', '4': '₄',
  '5': '₅', '6': '₆', '7': '₇', '8': '₈', '9': '₉',
};

// Legacy map 2 — APL/Geometric era
const LEGACY_MAP_APL: Record<string, string> = {
  a: '⍙', b: '⍢', c: '⍣', d: '⍤', e: '⍥',
  f: '⍦', g: '⍧', h: '⍨', i: '⍩', j: '⍪',
  k: '⍫', l: '⍬', m: '⍭', n: '⍮', o: '⍯',
  p: '⍰', q: '⍱', r: '⍲', s: '⍳', t: '⍴',
  u: '⍵', v: '⍶', w: '⍷', x: '⍸', y: '⍹', z: '⍺',
  '0': '▖', '1': '▗', '2': '▘', '3': '▙', '4': '▚',
  '5': '▛', '6': '▜', '7': '▝', '8': '▞', '9': '▟',
};

const invertMap = (m: Record<string, string>): [string, string][] =>
  Object.entries(m).map(([k, v]) => [v, k]);

const TIFINAGH_REVERSE: [string, string][] = invertMap(TIFINAGH_MAP);

const REVERSE_COMBINED: [string, string][] = Object.entries(
  Object.fromEntries([
    ...invertMap(LEGACY_MAP_APL),
    ...invertMap(LEGACY_MAP_RUNIC),
    ...invertMap(LEGACY_MAP_ETHIOPIC),
    ...invertMap(LEGACY_MAP_GREEK),
    ...TIFINAGH_REVERSE,
  ]),
);

export const PsiRaConverter = {
  encode(text: string): string {
    let result = '';
    for (const ch of text.toLowerCase()) {
      result += TIFINAGH_MAP[ch] ?? ch;
    }
    return result;
  },

  decode(text: string): string {
    let decoded = text;
    for (const [symbol, char] of TIFINAGH_REVERSE) {
      decoded = decoded.split(symbol).join(char);
    }
    return decoded;
  },

  /** Auto-decodes ANY era stored message (Tifinagh, Greek, Ethiopic, Runic, APL). */
  decodeAny(text: string): string {
    let decoded = text;
    for (const [symbol, char] of REVERSE_COMBINED) {
      decoded = decoded.split(symbol).join(char);
    }
    return decoded;
  },
};
