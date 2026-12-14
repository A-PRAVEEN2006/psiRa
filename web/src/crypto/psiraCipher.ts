/**
 * Visual obfuscation layer: maps Base64 characters to APL/geometric Unicode symbols.
 * Exact port of com.project1.psira.crypto.PsiraCipher.
 */

const ALIEN_MAP: Record<string, string> = {
  A: '⍙', B: '⍢', C: '⍣', D: '⍤', E: '⍥', F: '⍦',
  G: '⍧', H: '⍨', I: '⍩', J: '⍪', K: '⍫', L: '⍬',
  M: '⍭', N: '⍮', O: '⍯', P: '⍰', Q: '⍱', R: '⍲',
  S: '⍳', T: '⍴', U: '⍵', V: '⍶', W: '⍷', X: '⍸',
  Y: '⍹', Z: '⍺',
  a: '⎈', b: '⎉', c: '⎊', d: '⎋', e: '⎌', f: '⎍',
  g: '⎎', h: '⎏', i: '⎐', j: '⎑', k: '⎒', l: '⎓',
  m: '⎔', n: '⎕', o: '⎖', p: '⎗', q: '⎘', r: '⎙',
  s: '⎚', t: '⎛', u: '⎜', v: '⎝', w: '⎞', x: '⎟',
  y: '⎠', z: '⎡',
  '0': '▖', '1': '▗', '2': '▘', '3': '▙', '4': '▚', '5': '▛',
  '6': '▜', '7': '▝', '8': '▞', '9': '▟',
  '+': '✦', '/': '✧', '=': '⬡',
};

const REVERSE_MAP: Record<string, string> = Object.fromEntries(
  Object.entries(ALIEN_MAP).map(([k, v]) => [v, k]),
);

const PADDING_CHARS = Object.values(ALIEN_MAP);
const PADDING_DELIMITER = '■';

export const PsiraCipher = {
  toAlien(base64: string): string {
    let out = '';
    for (const ch of base64) {
      out += ALIEN_MAP[ch] ?? ch;
    }
    return out;
  },

  toBase64(alien: string): string {
    let out = '';
    for (const ch of alien) {
      out += REVERSE_MAP[ch] ?? ch;
    }
    return out;
  },

  padPayload(alien: string, targetSize = 512): string {
    if (alien.length >= targetSize) return alien;
    const padLength = targetSize - alien.length - PADDING_DELIMITER.length;
    if (padLength <= 0) return alien;

    let padding = '';
    for (let i = 0; i < padLength; i++) {
      padding += PADDING_CHARS[Math.floor(Math.random() * PADDING_CHARS.length)];
    }
    return alien + PADDING_DELIMITER + padding;
  },

  unpadPayload(paddedAlien: string): string {
    const delimiterIndex = paddedAlien.indexOf(PADDING_DELIMITER);
    if (delimiterIndex !== -1) {
      return paddedAlien.slice(0, delimiterIndex);
    }
    return paddedAlien;
  },
};
