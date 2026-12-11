#!/usr/bin/env python3
"""The meditation bell's sounds, synthesised (original audio, no samples): a struck singing bowl is a few
inharmonic partials, each a slightly detuned pair (the slow beating), decaying at its own rate, plus a soft strike.

    python3 tools/make-bells.py      → android/app/src/main/res/raw/bell_*.ogg (needs numpy and ffmpeg)
"""
import os, subprocess, sys, tempfile, wave
import numpy as np

SR = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'android', 'app', 'src', 'main', 'res', 'raw')

# name: (fundamental Hz, seconds, [(ratio, amplitude, decay seconds, beat Hz)], strike brightness)
BELLS = {
    'bell_bowl':  (196.0, 12, [(1.00, 1.00, 7.0, 0.9), (2.71, 0.55, 4.5, 1.6), (5.15, 0.25, 2.4, 2.3), (8.40, 0.10, 1.2, 3.1)], 0.6),
    'bell_high':  (392.0, 9,  [(1.00, 1.00, 5.0, 1.2), (2.76, 0.45, 3.0, 2.0), (5.40, 0.22, 1.6, 2.8), (8.93, 0.08, 0.8, 3.5)], 0.9),
    'bell_deep':  (130.8, 14, [(1.00, 1.00, 9.0, 0.6), (2.65, 0.60, 5.5, 1.1), (4.90, 0.30, 3.0, 1.7), (7.80, 0.12, 1.6, 2.4)], 0.4),
}


def bowl(f0, secs, partials, bright, seed):
    rng = np.random.default_rng(seed)
    t = np.arange(int(SR * secs)) / SR
    y = np.zeros_like(t)
    for ratio, amp, decay, beat in partials:
        f = f0 * ratio
        env = np.exp(-t / decay)
        ph1, ph2 = rng.uniform(0, 2 * np.pi, 2)
        # two modes a few tenths of a hertz apart: the bowl's slow "wah-wah"
        y += amp * env * 0.5 * (np.sin(2 * np.pi * (f - beat / 2) * t + ph1) + np.sin(2 * np.pi * (f + beat / 2) * t + ph2))
    # the strike: a few ms of filtered noise
    n = int(SR * 0.012)
    strike = rng.standard_normal(n) * np.exp(-np.arange(n) / (SR * 0.003)) * 0.25 * bright
    strike = np.convolve(strike, np.ones(4) / 4, mode='same')
    y[:n] += strike
    # soft attack (no click) and a fade at the very end
    attack = int(SR * 0.004)
    y[:attack] *= np.linspace(0, 1, attack)
    tail = int(SR * 0.5)
    y[-tail:] *= np.linspace(1, 0, tail)
    return y / np.max(np.abs(y)) * 0.89


def main():
    os.makedirs(OUT, exist_ok=True)
    for i, (name, (f0, secs, partials, bright)) in enumerate(BELLS.items()):
        y = bowl(f0, secs, partials, bright, seed=7 + i)
        pcm = (y * 32767).astype('<i2').tobytes()
        with tempfile.NamedTemporaryFile(suffix='.wav', delete=False) as tmp:
            with wave.open(tmp.name, 'wb') as w:
                w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm)
        dst = os.path.join(OUT, name + '.ogg')
        subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp.name, '-c:a', 'libvorbis', '-q:a', '5', dst], check=True)
        os.unlink(tmp.name)
        print(f'{dst}  {os.path.getsize(dst) // 1024} KB')


if __name__ == '__main__':
    sys.exit(main())
