"""
Generate minimal, tactile, crisp UI sound effects for psiRa Android.
Outputs 44.1 kHz, 16-bit mono PCM WAV files directly into app/src/main/res/raw/.

Uses only Python standard library (zero external dependencies).
"""

from __future__ import annotations

import math
import os
import random
import struct
import wave

SAMPLE_RATE = 44100
OUTPUT_DIR = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "app",
    "src",
    "main",
    "res",
    "raw",
)


def _clamp(v: float, lo: float = -1.0, hi: float = 1.0) -> float:
    return lo if v < lo else (hi if v > hi else v)


def _fade_edges(samples: list[float], fade_in_ms: float = 1.5, fade_out_ms: float = 3.0) -> list[float]:
    n = len(samples)
    fi = min(n, int(SAMPLE_RATE * fade_in_ms / 1000.0))
    fo = min(n, int(SAMPLE_RATE * fade_out_ms / 1000.0))
    for i in range(fi):
        # Smooth cosine fade-in
        samples[i] *= 0.5 * (1.0 - math.cos(math.pi * i / max(1, fi)))
    for i in range(fo):
        idx = n - 1 - i
        samples[idx] *= 0.5 * (1.0 - math.cos(math.pi * i / max(1, fo)))
    return samples


def _normalize(samples: list[float], target_peak: float = 0.72) -> list[float]:
    peak = max((abs(s) for s in samples), default=0.0)
    if peak < 1e-6:
        return samples
    gain = target_peak / peak
    return [_clamp(s * gain, -0.98, 0.98) for s in samples]


def _one_pole_lowpass(samples: list[float], cutoff_hz: float) -> list[float]:
    if not samples:
        return samples
    dt = 1.0 / SAMPLE_RATE
    rc = 1.0 / (2.0 * math.pi * cutoff_hz)
    alpha = dt / (rc + dt)
    out = [0.0] * len(samples)
    y = 0.0
    for i, x in enumerate(samples):
        y += alpha * (x - y)
        out[i] = y
    return out


def _one_pole_highpass(samples: list[float], cutoff_hz: float) -> list[float]:
    if not samples:
        return samples
    dt = 1.0 / SAMPLE_RATE
    rc = 1.0 / (2.0 * math.pi * cutoff_hz)
    alpha = rc / (rc + dt)
    out = [0.0] * len(samples)
    prev_x = 0.0
    prev_y = 0.0
    for i, x in enumerate(samples):
        y = alpha * (prev_y + x - prev_x)
        out[i] = y
        prev_x = x
        prev_y = y
    return out


def _mix(length_ms: float, layers: list[tuple[float, list[float], float]]) -> list[float]:
    """Mix (start_ms, samples, gain) layers into a buffer of length_ms."""
    total_len = int(SAMPLE_RATE * length_ms / 1000.0)
    buf = [0.0] * total_len
    for start_ms, seg, gain in layers:
        offset = int(SAMPLE_RATE * start_ms / 1000.0)
        for i, s in enumerate(seg):
            pos = offset + i
            if 0 <= pos < total_len:
                buf[pos] += s * gain
    return buf


def _pitch_sweep(
    duration_ms: float,
    f_start: float,
    f_end: float,
    decay: float,
    attack_ms: float = 1.5,
    harmonic2: float = 0.0,
) -> list[float]:
    n = int(SAMPLE_RATE * duration_ms / 1000.0)
    out = [0.0] * n
    phase = 0.0
    for i in range(n):
        t = i / SAMPLE_RATE
        p = i / max(1, n - 1)
        freq = f_start * ((f_end / f_start) ** p) if f_start > 0 and f_end > 0 else f_start
        phase += 2.0 * math.pi * freq / SAMPLE_RATE
        env = math.exp(-t * decay)
        if t * 1000.0 < attack_ms:
            env *= (t * 1000.0) / max(0.01, attack_ms)
        val = math.sin(phase)
        if harmonic2 > 0.0:
            val += harmonic2 * math.sin(2.0 * phase)
        out[i] = val * env
    return out


def _tone(
    duration_ms: float,
    freq: float,
    decay: float,
    attack_ms: float = 2.0,
    overtone: float = 0.14,
) -> list[float]:
    n = int(SAMPLE_RATE * duration_ms / 1000.0)
    out = [0.0] * n
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.exp(-t * decay)
        if t * 1000.0 < attack_ms:
            env *= (t * 1000.0) / max(0.01, attack_ms)
        val = (
            math.sin(2.0 * math.pi * freq * t)
            + overtone * math.sin(2.0 * math.pi * freq * 2.0 * t) * math.exp(-t * decay * 1.4)
        )
        out[i] = val * env
    return out


def _tactile_click(
    duration_ms: float = 16.0,
    hp_hz: float = 900.0,
    lp_hz: float = 3800.0,
    decay: float = 260.0,
    seed: int = 42,
) -> list[float]:
    rng = random.Random(seed)
    n = int(SAMPLE_RATE * duration_ms / 1000.0)
    noise = [rng.uniform(-1.0, 1.0) * math.exp(-(i / SAMPLE_RATE) * decay) for i in range(n)]
    filtered = _one_pole_highpass(_one_pole_lowpass(noise, lp_hz), hp_hz)
    return _fade_edges(filtered, fade_in_ms=0.5, fade_out_ms=2.0)


def _save_wav(filename: str, samples: list[float]) -> tuple[str, int, float]:
    path = os.path.join(OUTPUT_DIR, filename)
    with wave.open(path, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for s in samples:
            pcm = int(max(-32767, min(32767, round(s * 32767.0))))
            frames.extend(struct.pack("<h", pcm))
        wf.writeframes(bytes(frames))
    size_bytes = os.path.getsize(path)
    duration_ms = len(samples) * 1000.0 / SAMPLE_RATE
    return path, size_bytes, duration_ms


def build_all() -> dict[str, tuple[list[float], float]]:
    sounds: dict[str, tuple[list[float], float]] = {}

    # ── Taps & Toggles ─────────────────────────────────────────────
    sounds["ui_tap.wav"] = (
        _mix(
            42,
            [
                (0, _pitch_sweep(34, 820, 420, decay=115, attack_ms=1.0), 0.75),
                (0, _tactile_click(14, hp_hz=1200, lp_hz=4200, decay=320, seed=1), 0.35),
            ],
        ),
        0.58,
    )

    sounds["ui_toggle_on.wav"] = (
        _mix(
            75,
            [
                (0, _pitch_sweep(62, 520, 880, decay=52, attack_ms=1.5, harmonic2=0.10), 0.85),
                (0, _tactile_click(12, hp_hz=1600, lp_hz=5000, decay=340, seed=2), 0.28),
            ],
        ),
        0.62,
    )

    sounds["ui_toggle_off.wav"] = (
        _mix(
            70,
            [
                (0, _pitch_sweep(58, 700, 420, decay=56, attack_ms=1.5, harmonic2=0.06), 0.82),
                (0, _tactile_click(12, hp_hz=900, lp_hz=3000, decay=340, seed=3), 0.25),
            ],
        ),
        0.56,
    )

    # ── Chat ───────────────────────────────────────────────────────
    sounds["ui_msg_sent.wav"] = (
        _mix(
            120,
            [
                (0, _pitch_sweep(95, 560, 1180, decay=32, attack_ms=2.0, harmonic2=0.08), 0.78),
                (0, _tactile_click(26, hp_hz=1400, lp_hz=4800, decay=140, seed=10), 0.22),
            ],
        ),
        0.64,
    )

    sounds["ui_msg_received.wav"] = (
        _mix(
            230,
            [
                (0, _tone(140, 783.99, decay=24, attack_ms=2.0, overtone=0.12), 0.65),       # G5
                (62, _tone(165, 1046.50, decay=19, attack_ms=2.0, overtone=0.10), 0.78),     # C6
            ],
        ),
        0.66,
    )

    sounds["ui_reply_tick.wav"] = (
        _mix(
            45,
            [
                (0, _pitch_sweep(28, 1280, 620, decay=140, attack_ms=0.8), 0.70),
                (0, _tactile_click(10, hp_hz=2000, lp_hz=6000, decay=420, seed=12), 0.42),
            ],
        ),
        0.55,
    )

    sounds["ui_error.wav"] = (
        _mix(
            210,
            [
                (0, _pitch_sweep(75, 250, 195, decay=34, attack_ms=2.0, harmonic2=0.18), 0.80),
                (82, _pitch_sweep(95, 205, 155, decay=28, attack_ms=2.0, harmonic2=0.18), 0.75),
            ],
        ),
        0.68,
    )

    # ── Security & Vault ───────────────────────────────────────────
    sounds["ui_key_click.wav"] = (
        _mix(
            32,
            [
                (0, _pitch_sweep(22, 980, 480, decay=165, attack_ms=0.6), 0.68),
                (0, _tactile_click(10, hp_hz=1500, lp_hz=5200, decay=380, seed=20), 0.48),
            ],
        ),
        0.54,
    )

    sounds["ui_vault_unlock.wav"] = (
        _mix(
            310,
            [
                (0, _tactile_click(14, hp_hz=1800, lp_hz=5500, decay=280, seed=21), 0.30),
                (12, _tone(160, 659.25, decay=18, attack_ms=2.0, overtone=0.14), 0.62),      # E5
                (78, _tone(220, 987.77, decay=14, attack_ms=2.0, overtone=0.12), 0.80),      # B5
                (118, _tone(185, 1318.51, decay=17, attack_ms=2.5, overtone=0.08), 0.42),    # E6 shimmer
            ],
        ),
        0.70,
    )

    sounds["ui_vault_lock.wav"] = (
        _mix(
            190,
            [
                (0, _pitch_sweep(85, 580, 320, decay=34, attack_ms=1.5, harmonic2=0.12), 0.70),
                (55, _pitch_sweep(110, 260, 140, decay=28, attack_ms=1.5, harmonic2=0.10), 0.65),
                (55, _tactile_click(14, hp_hz=600, lp_hz=2200, decay=260, seed=22), 0.36),
            ],
        ),
        0.66,
    )

    # ── Calls ──────────────────────────────────────────────────────
    sounds["ui_call_dial.wav"] = (
        _mix(
            180,
            [
                (0, _tone(165, 523.25, decay=17, attack_ms=3.5, overtone=0.08), 0.75),       # C5
                (0, _tone(165, 659.25, decay=19, attack_ms=3.5, overtone=0.06), 0.40),       # E5
            ],
        ),
        0.64,
    )

    sounds["ui_call_connect.wav"] = (
        _mix(
            290,
            [
                (0, _tone(140, 587.33, decay=20, attack_ms=2.5, overtone=0.10), 0.68),       # D5
                (75, _tone(205, 880.00, decay=14, attack_ms=2.5, overtone=0.10), 0.80),      # A5
            ],
        ),
        0.68,
    )

    sounds["ui_call_mute.wav"] = (
        _mix(
            82,
            [
                (0, _pitch_sweep(70, 500, 300, decay=42, attack_ms=1.5), 0.82),
                (0, _tactile_click(10, hp_hz=700, lp_hz=2600, decay=320, seed=30), 0.25),
            ],
        ),
        0.58,
    )

    sounds["ui_call_end.wav"] = (
        _mix(
            245,
            [
                (0, _tone(115, 659.25, decay=22, attack_ms=2.0, overtone=0.08), 0.68),       # E5
                (70, _tone(170, 440.00, decay=16, attack_ms=2.5, overtone=0.06), 0.78),      # A4
            ],
        ),
        0.66,
    )

    # ── Pulse Games / Disguise ─────────────────────────────────────
    sounds["ui_game_pop.wav"] = (
        _mix(
            65,
            [
                (0, _pitch_sweep(55, 680, 340, decay=62, attack_ms=1.0, harmonic2=0.10), 0.85),
                (0, _tactile_click(10, hp_hz=1200, lp_hz=4200, decay=360, seed=40), 0.28),
            ],
        ),
        0.64,
    )

    sounds["ui_game_clear.wav"] = (
        _mix(
            340,
            [
                (0, _tone(130, 523.25, decay=20, attack_ms=2.0, overtone=0.10), 0.62),       # C5
                (62, _tone(150, 659.25, decay=18, attack_ms=2.0, overtone=0.10), 0.68),      # E5
                (124, _tone(210, 783.99, decay=14, attack_ms=2.0, overtone=0.12), 0.76),     # G5
                (180, _tone(155, 1046.50, decay=17, attack_ms=2.0, overtone=0.08), 0.56),    # C6
            ],
        ),
        0.70,
    )

    sounds["ui_game_over.wav"] = (
        _mix(
            420,
            [
                (0, _tone(150, 440.00, decay=16, attack_ms=3.0, overtone=0.09), 0.70),       # A4
                (110, _tone(160, 349.23, decay=15, attack_ms=3.0, overtone=0.08), 0.66),     # F4
                (220, _tone(195, 293.66, decay=12, attack_ms=3.0, overtone=0.06), 0.62),     # D4
            ],
        ),
        0.66,
    )

    return sounds


def main() -> None:
    os.makedirs(OUTPUT_DIR, exist_ok=True)
    sounds = build_all()
    total_bytes = 0
    print(f"Generating {len(sounds)} UI sounds into {OUTPUT_DIR}:\n")
    for filename, (raw, peak) in sounds.items():
        polished = _normalize(_fade_edges(raw, fade_in_ms=1.0, fade_out_ms=4.0), target_peak=peak)
        _, size_bytes, duration_ms = _save_wav(filename, polished)
        total_bytes += size_bytes
        print(f"  {filename:<24} {duration_ms:6.1f} ms   {size_bytes / 1024:5.1f} KB")
    print(f"\nTotal size: {total_bytes / 1024:.1f} KB")


if __name__ == "__main__":
    main()
