"""Build E5's power return transient from oscillators and filtered noise.

Timing and approximate dominant bands measured around 02:53 of Z5mONDYQoZk.
No sample input. Requires Python 3, NumPy, SciPy and FFmpeg on PATH.
"""
import argparse
import subprocess
from pathlib import Path
import numpy as np
from scipy.signal import butter, sosfilt

FS = 48000
DEST = Path(__file__).resolve().parents[1] / (
    "src/main/resources/assets/create_real_trains/sounds/e5/power_restore.ogg")


def render():
    rng = np.random.default_rng(235125)
    t = np.arange(12 * FS) / FS

    def interp(points):
        return np.interp(t, *zip(*points))

    def swell(start, end):
        a = np.clip((t - start) / (end - start), 0, 1)
        return a*a*(3-2*a)

    def phase(hz):
        return (2*np.pi/FS) * np.cumsum(hz)

    def air(lo, hi, order=2):
        sos = butter(order, (lo, hi), btype="bandpass", fs=FS, output="sos")
        s = sosfilt(sos, rng.normal(size=t.size))
        return s / np.std(s)

    # Line harmonics settle in a fraction of a second. The second 100 Hz
    # swell peaks ~5.1 seconds later and subsides into the ventilation noise.
    base = phase(50 + 1.35*np.exp(-9*t) + .028*np.sin(5.51*t))
    levels = {
        1: [(0, -50), (.48, -35), (1.26, -50), (1.44, -27), (1.60, -13),
            (1.72, -17), (1.90, -27), (2.43, -32), (4.22, -25), (7.2, -24), (11, -25)],
        2: [(0, -37), (.08, -25), (.54, -18), (.81, -20), (1.31, -27),
            (2.21, -29), (2.76, -34), (3.12, -25), (3.55, -16), (4.17, -14),
            (4.94, -10), (5.34, -10), (5.82, -13), (6.28, -26), (7.25, -29), (11, -28)],
        3: [(0, -36), (.09, -26), (.37, -34), (.73, -28), (1.95, -31), (3.8, -44)],
        4: [(0, -31), (.08, -20), (.33, -20), (.78, -25), (1.27, -34), (3, -38), (5, -41)],
        5: [(0, -39), (.22, -26), (.92, -39), (2.2, -33), (3.4, -46)],
        6: [(0, -45), (1.5, -36), (2.2, -44), (5.6, -41)],
        7: [(0, -48), (.28, -34), (.95, -32), (1.57, -39), (2.8, -52)],
        10: [(0, -48), (.35, -44), (1.3, -52), (5.4, -45), (7, -58)],
        11: [(0, -52), (.35, -46), (1.3, -55), (2.8, -64)],
    }
    y = np.zeros_like(t)
    for n, envelope in levels.items():
        y += 10**(interp(envelope)/20) * np.sin(n*base + rng.uniform(-np.pi, np.pi))
    y *= swell(.036, .089)

    # Two staggered spin-ups. Resonances rise, settle and broaden independently.
    for start, duration, amp in [(1.48, 1.06, .033), (3.32, 2.06, .050)]:
        progress = np.clip((t-start)/duration, 0, 1)
        rotor = 34 + 95*(1-(1-progress)**1.22) + 1.1*np.sin(t*3.9+start)
        angle = phase(rotor + .58*air(.8, 4))
        attack = swell(start, start+.27)
        lift = attack * (1-swell(start+duration-.12, start+duration+.45))
        y += amp*lift*(np.sin(angle) + .44*np.sin(2*angle+.2) +
                       .31*np.sin(3*angle+.6) + .39*np.sin(4*angle))
        y += amp*.35*attack * (np.sin(angle+.11*np.sin(28*t)) +
                               .39*np.sin(1.48*angle))
    # Low-frequency turbulent rumble and the higher duct airflow.
    flow = (.14*swell(1.68, 2.12) + .35*swell(2.28, 3.82) +
            .32*swell(3.72, 5.41) + .19*swell(6.38, 8.05))
    y += flow*(.038*air(30, 104) + .020*air(117, 151) +
               .014*air(174, 235) + .010*air(244, 550) +
               .0056*air(514, 1280) + .0026*air(1210, 4240) + .0006*air(4350, 8500))
    y += .027*swell(5.08, 6.52)*(1-swell(8.6, 10.4))*air(134, 145)
    y += .016*swell(6.14, 7.85)*np.sin(phase(196+.18*np.sin(4.3*t)))

    # Short contact and cabinet transients. No recorded voices or announcement bed.
    for at, gain in [(.022, .047), (.059, .023), (1.48, .032), (3.11, .021),
                     (6.57, .023), (6.59, .011), (7.32, .015)]:
        dt = np.maximum(t-at, 0)
        y += gain*swell(at, at+.0016)*(
            air(608, 4890)*np.exp(-dt/.008) +
            (np.sin(2*np.pi*318*dt)+.66*air(81, 401))*np.exp(-dt/.052))
    tail = 1-swell(8.94, 11.98)
    y = np.tanh(1.83*y)*tail
    return (.83*y/np.max(np.abs(y))).astype("<f4")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", type=Path, default=DEST)
    ap.add_argument("--preview", type=Path)
    args = ap.parse_args()
    sound = render()
    for file, codec in [(args.out, ["-c:a", "libvorbis", "-q:a", "6"]),
                        (args.preview, ["-c:a", "pcm_s16le"])]:
        if file is None:
            continue
        file.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le",
                        "-ar", str(FS), "-ac", "1", "-i", "pipe:0", *codec, str(file)],
                       input=sound.tobytes(), check=True)


if __name__ == "__main__":
    main()
