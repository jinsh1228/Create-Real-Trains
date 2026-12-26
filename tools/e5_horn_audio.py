"""Build E5 horn.bin with NumPy and FFmpeg from e5-15-25.m4a (source seconds 15.00 to 25.00).

Source: Stanley Fok (SF's Rail Depot), "🛤️ Japanese train horns 電車警笛集",
https://www.youtube.com/watch?v=mf1pYJgXQHA&t=18s, CC BY, E5 segment only.
Edits: mono, noise reduction, fades, crossfaded sustain, two gain settings.
Run: python tools/e5_horn_audio.py e5-15-25.m4a path/to/horn.bin
"""
import argparse
import struct
import subprocess
from pathlib import Path

import numpy as np

RATE = 44100


def sample(seconds):
    return round(seconds * RATE)


def read_clip(path):
    cmd = ["ffmpeg", "-v", "error", "-i", str(path), "-vn", "-ac", "1",
           "-ar", str(RATE), "-f", "f32le", "-"]
    clip = np.frombuffer(subprocess.check_output(cmd), "<f4").astype(float)
    if abs(len(clip) - 10 * RATE) > sample(.08):
        raise ValueError("Expected the 10 s excerpt starting at 00:15, not the complete video")
    return clip


def smooth(data, axis, radius):
    extent = [(0, 0)] * data.ndim
    extent[axis] = (radius + 1, radius)
    sums = np.cumsum(np.pad(data, extent, mode="edge"), axis=axis)
    k = 2 * radius + 1
    if axis == 0:
        return (sums[k:] - sums[:-k]) / k
    return (sums[:, k:] - sums[:, :-k]) / k


def clean(clip):
    # Use the passing train on either side of the horn only for a noise estimate.
    n, hop = 4096, 512
    win = np.hanning(n)

    def frames(x):
        return np.fft.rfft(np.lib.stride_tricks.sliding_window_view(x, n)[::hop] * win)

    background = np.vstack((frames(clip[sample(2.82):sample(3.63)]),
                            frames(clip[sample(7.11):sample(8.25)])))
    noise = np.mean(abs(background) ** 2, axis=0, keepdims=True)
    # Preserve the measured beating near 350–415 Hz and its broad overtones.
    # Reduce rail rumble and squeal around 6.1 and 12.2 kHz.
    f = np.fft.rfftfreq(n, 1 / RATE)
    eq = np.interp(f, [0, 260, 300, 339, 414, 460, 605, 681, 825, 920, 1030,
                       1300, 2150, 3700, 4800, 5340, 5850, 22050],
                      [0, 0, .045, 1, 1, .28, .27, 1, .97, .67, 1,
                       .97, .95, .91, .82, .60, 0, 0])
    excerpt = clip[sample(3.40):sample(6.85)]
    spec = frames(np.pad(excerpt, n))
    power = smooth(smooth(abs(spec) ** 2, 0, 3), 1, 3)
    gain = np.clip(1 - 1.17 * smooth(noise, 1, 3) / (power + 1e-12), .09, 1)
    spec *= eq * smooth(smooth(gain, 0, 3), 1, 3)
    result = np.zeros(len(excerpt) + 2 * n)
    for i, block in enumerate(np.fft.irfft(spec) * win):
        result[i * hop:i * hop + n] += block
    return result[n:-n] / (np.sum(win ** 2) / hop)


def sections(signal):
    # Times below are relative to 18.40 in the source. The onset is 18.70.
    a, width = sample(.74), sample(.17)
    first, last = sample(1.88), sample(2.10)
    before = signal[a - width:a]
    candidates = signal[first - width:last]
    energy = np.r_[0., np.cumsum(candidates ** 2)]
    power = energy[width:] - energy[:-width]
    # Choose a waveform-aligned splice, then match power across the overlap.
    corr = np.correlate(candidates, before, "valid") / np.sqrt(power * np.dot(before, before))
    best = int(np.argmax(corr))
    b = first + best
    sustain = signal[a:b].copy()
    t = np.linspace(0., np.pi / 2, width)
    left, right = np.cos(t), np.sin(t)
    mixed = (left * sustain[-width:] + right * before) / np.sqrt(1 + 2 * corr[best] * left * right)
    sustain[-width:] = mixed
    # Both the attack and the overlap end on the original sample just before a.
    attack = signal[sample(.27):a].copy()
    fade = sample(.032)
    attack[:fade] *= np.sin(np.linspace(0, np.pi / 2, fade)) ** 2
    # E235Horn blends the first 1,100 samples with the held tone on key release.
    tail = signal[sample(2.26):sample(3.17)].copy()
    fade = sample(.75)
    tail[-fade:] *= np.cos(np.linspace(0, np.pi / 2, fade)) ** 2
    return attack, sustain, tail


def write_bank(path, parts):
    peak = max(abs(p).max() for p in parts)
    if not np.isfinite(peak) or peak < 1e-4:
        raise ValueError("Missing horn audio")
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("wb") as out:
        # Both key stages use the same real horn. Only the gain differs.
        for level in (23900, 30400):
            for p in parts:
                out.write(struct.pack(">i", len(p)))
                out.write(np.rint(p * (level / peak)).astype(">i2").tobytes())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    if args.input.resolve() == args.output.resolve():
        parser.error("Input and output paths must differ")
    parts = sections(clean(read_clip(args.input)))
    write_bank(args.output, parts)
    print("attack, loop, release (samples)", *(len(p) for p in parts))


if __name__ == "__main__":
    main()
