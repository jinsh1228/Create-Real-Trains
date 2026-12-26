"""Edit existing CC BY E5 field excerpts, no synthetic noise or music.
Run e5_station_audio.py first or pass its original close.ogg via --panel.
All source credits and intervals are in src/main/resources/CREDITS-e5.txt.
"""
import argparse
from pathlib import Path
import subprocess

import numpy as np

from e5_field_audio import BANK, BASE, RATE, extract, equalize

EVENTS = BASE / "assets/create_real_trains/sounds/e5"
SR = 44100


def level(x, rms, peak=.82):
    return x * min(rms / max(1e-9, x.std()), peak / max(1e-9, abs(x).max()))


def bed(name, x, rms, join):
    # Control very short pressure spikes without destroying the aerodynamic sound.
    n = int(RATE * .04)
    loud = np.array([block.std() for block in np.array_split(x, max(2, len(x) // n))])
    gain = np.minimum(1.6, np.maximum(.32, (np.median(loud) / np.maximum(1e-6, loud)) ** .66))
    x = x * np.interp(np.arange(len(x)), (np.arange(len(loud)) + .5) * len(x) / len(loud), gain)
    n = int(RATE * join)
    phase = np.linspace(0, np.pi / 2, n)
    x[:n] = x[:n] * np.sin(phase) + x[-n:] * np.cos(phase)
    out = level(x[:-n], rms)
    (BANK / (name + ".pcm")).write_bytes(np.rint(32767 * out).astype("<i2").tobytes())


def running(raw):
    # Retain the actual U12 equipment waveform, in addition to the existing harmonic table.
    drive = extract(raw / "raw-1xVZ8H7ejsU.mp4", 11.50, 12.00)
    bed("motor", equalize(drive, [(0,0),(390,0),(690,.32),(850,.86),(975,1),
                                  (1170,.72),(1800,.22),(3200,.13),(4600,0)]), .165, .089)
    # Air turbulence at the nose plus the sustained rush between cars, from two passes.
    nose = extract(raw / "raw-04BXI0ewZZI.mp4", 13.32, 14.86)
    side = np.fromfile(BANK / "open.pcm", dtype="<i2") / 32768.
    curve = [(0,0),(105,0),(210,.24),(540,.38),(950,.76),(2100,1),
             (3650,1.28),(6300,1.54),(8750,.6),(10800,0)]
    a, b = [level(equalize(x, curve), .16) for x in (nose, side)]
    n = round(RATE * .18)
    t = np.linspace(0, np.pi/2, n)
    bed("rush", np.r_[a[:-n], a[-n:] * np.cos(t) + b[:n] * np.sin(t), b[n:]], .18, .22)


def cut(x, a, b):
    return x[round(a * SR):round(b * SR)]


def place(y, start, x, duration, rms, fade=.015, tail=.04):
    n = round(SR * duration)
    z = np.interp(np.linspace(0, len(x)-1, n), np.arange(len(x)), x)
    for v, seconds in ((z, fade), (z[::-1], tail)):
        size = min(round(SR * seconds), n//2)
        v[:size] *= np.sin(np.linspace(0, np.pi/2, size))**2
    offset = round(SR * start)
    y[offset:offset+n] += level(z, rms)


def export(name, y):
    x = y * min(1., .79 / max(1e-9, abs(y).max()))
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(SR),
                    "-ac", "1", "-i", "-", "-map_metadata", "-1", "-c:a", "libvorbis",
                    "-q:a", "6", str(EVENTS / (name + ".ogg"))], input=x.astype("<f4").tobytes(), check=True)


def doors(raw, source):
    panel = extract(source, 0, 3.48, SR)
    if cut(panel, .2, .65).std() < .13:
        raise ValueError("Supply the original e5_station_audio.py close.ogg, not the edited mix.")
    # U14 motion only, starting after the warning. The seal and U45 latch have independent timing.
    slide = cut(panel, 1.25, 2.474)
    contact = cut(panel, 2.49, 2.892)
    latch = equalize(extract(raw / "raw-_Ao-njR79ho.mp4", 31.17, 31.34, SR),
                     [(0,0),(4300,0),(6000,.64),(8150,1),(12200,.46),(14600,0)], SR)
    hiss = extract(EVENTS / "release.ogg", 0, .55, SR)
    out = np.zeros(round(3.48 * SR))
    # Keep the warning low under the spoken announcement. No panel noise until 1.30 s.
    place(out, 0, cut(panel, 0, .795), .795, .043, .01, .09)
    place(out, 1.30, slide, 1.30, .124, .064, .024)
    place(out, 2.58, contact, .40, .144, .003, .074)
    place(out, 2.65, latch, .158, .049, .004, .05)
    export("close", out)
    # A light automatic partition uses the sliding portion of the recording.
    soft = equalize(slide, [(0,0),(120,0),(400,.36),(1250,.85),(3700,1),(7000,.14),(9500,0)], SR)
    stop = equalize(contact, [(0,0),(90,.14),(250,1),(460,.80),(900,.28),(2400,0)], SR)
    for opening in (True, False):
        side = "open" if opening else "close"
        out = np.zeros(round(1.14 * SR))
        place(out, .00, hiss, .27, .028, .018, .082)
        place(out, .031, soft[::-1] if opening else soft, .735 if opening else .818, .079, .082, .119)
        place(out, .735 if opening else .844, stop, .24, .057 if opening else .10, .008, .088)
        export("interior_" + side, out)

    # The outside crew door swings inward in 9 ticks. No pocket slide, rail rumble or warning.
    # Recut the field-recorded latch and seal transients, using the air release quietly for air movement.
    catch = equalize(contact, [(0,0),(120,0),(360,.38),(940,.78),(2200,1),(4300,.26),(5600,0)], SR)
    air = equalize(hiss, [(0,0),(210,0),(560,.45),(1000,1),(2400,.42),(5000,0)], SR)
    out = np.zeros(round(.59 * SR))
    place(out, .000, cut(latch, .008, .084), .070, .039, .003, .023)
    place(out, .009, cut(catch, .015, .107), .089, .083, .002, .029)
    place(out, .081, cut(stop, .017, .175), .146, .080, .005, .054)
    place(out, .102, cut(air, .012, .260), .193, .019, .027, .084)
    place(out, .406, cut(stop, .021, .183), .172, .042, .012, .075)
    export("crew_open", out)
    out = np.zeros(round(.74 * SR))
    place(out, .193, cut(air, .012, .305), .263, .013, .088, .042)
    place(out, .404, cut(stop, .009, .275), .308, .145, .008, .120)
    place(out, .422, cut(catch, .006, .219), .198, .095, .003, .085)
    place(out, .462, latch, .151, .045, .005, .069)
    export("crew_close", out)


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("raw", type=Path)
    p.add_argument("--panel", type=Path, default=EVENTS / "close.ogg")
    args = p.parse_args()
    running(args.raw)
    doors(args.raw, args.panel)
