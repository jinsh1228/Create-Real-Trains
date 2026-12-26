"""Generate non-musical cab signal effects from measured peaks and approximate envelopes.

No movie audio, field samples or simulator assets are read here. See docs/n700s-audio.md.
Run from any directory with Python 3, NumPy and ffmpeg.
"""
import subprocess
from pathlib import Path

import numpy as np

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/create_real_trains/sounds/atc"
RATE = 48000


def ramp(t, length):
    return .5 - .5 * np.cos(np.pi * np.clip(t / length, 0., 1.))


def time(seconds):
    return np.arange(round(RATE * seconds)) / RATE


def west():
    # ATC-NS. The second partial is brighter than the fundamental.
    t = time(1.27)
    phi = 2 * np.pi * (711.24 * t - .33 * t * t)
    shape = ramp(t, .208) * np.exp(-.91 * np.maximum(0., t - .20)) * ramp(1.23 - t, .072)
    return shape * (.264 * np.sin(phi) + np.sin(2 * phi + .26)
                    + .69 * np.sin(4 * phi - .38) + .071 * np.sin(8 * phi + .13))


def east():
    # DS-ATC. A short attack and separate resonators with a late, lower tail.
    t = time(2.08)
    y = np.zeros_like(t)
    for hz, level, delay, decay in [(890.5, .79, 0, 4.3), (872.9, .61, .058, 1.49),
                                    (2674, .86, .004, 3.92), (2619, .21, .031, 3.1),
                                    (3524, .405, .319, 1.36), (2072, .178, .592, 1.11),
                                    (699, .152, .785, 1.47)]:
        dt = np.maximum(0., t - delay)
        y += level * np.sin(2 * np.pi * hz * dt) * ramp(dt, .073 if delay < .10 else .178) * np.exp(-decay * dt)
    return y * ramp(2.025 - t, .125)


def approach():
    # One gated warning burst. Never repeat on each speed update.
    t = time(.56)
    phi = 2 * np.pi * (1005 * t - .79 * t * t)
    return ramp(t, .017) * ramp(.511 - t, .022) * (
        .76 * np.sin(phi) + np.sin(2 * phi) + .68 * np.sin(3 * phi + .09) + .72 * np.sin(6 * phi - .29))


def render(name, x):
    # Short, quiet reflections from the instrument glazing.
    y = x.copy()
    for lag, gain in ((187, .089), (343, -.047), (587, .031), (1091, -.018)):
        y[lag:] += gain * x[:-lag]
    pcm = (.43 / np.max(np.abs(y)) * y).astype("<f4")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ac", "1", "-ar", str(RATE),
                    "-i", "-", "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "7",
                    str(OUT / (name + ".ogg"))], input=pcm.tobytes(), check=True)


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    render("e5_atc", east())
    render("n700s_atc", west())
    render("n700s_approach", approach())
