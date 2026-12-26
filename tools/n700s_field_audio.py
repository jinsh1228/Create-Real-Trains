"""Build N700S effects from licensed, non-musical recordings. No network access.

python tools/n700s_field_audio.py <directory-of-local-excerpts> [--couplers-only]
Dependencies: Python 3.10+, NumPy, FFmpeg (libvorbis). See docs/n700s-audio.md
and src/main/resources/CREDITS-n700s.txt for the input map and attribution.
"""
from pathlib import Path
from functools import lru_cache
import argparse
import struct
import subprocess
import numpy as np

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources"
PCM = ROOT / "net/createrealtrain/audio/n700s"
OGG = ROOT / "assets/create_real_trains/sounds/n700s"
RATE = 24000
# ID and start time of the local source excerpt. Edit points always use source time.
HAKATA = "pV3QBd2pilM-12"
CENTRE = "pV3QBd2pilM-44"
TOKYO = "sYh5AWYExIU-107"
NAGOYA = "478W7SRvMMQ-32"
SHINAGAWA = "Qig5x_6az2w-45"
YOKOHAMA = "RPV5J6lbIWI-95"
EXPRESS = "iR2xInbh61Q-4"
CABIN = "w_YFRSgtIDU-353"


@lru_cache(None)
def decode(file, rate):
    b = subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(file), "-vn",
                                 "-ac", "1", "-ar", str(rate), "-f", "f32le", "-"])
    return np.frombuffer(b, "<f4").astype(float)


def clip(source, start, end, rate=RATE):
    origin = int(source.rsplit("-", 1)[1])
    a, b = round((start - origin) * rate), round((end - origin) * rate)
    x = decode(inputs / (source + ".m4a"), rate)
    if not 0 <= a < b <= len(x):
        raise ValueError(f"Check source times: {source} {start}..{end}")
    return x[a:b].copy()


def eq(x, corners, db, rate=RATE):
    """Linear phase EQ, padded at both ends. Stop bands include the DC bin."""
    n = len(x) + rate
    f = np.fft.rfftfreq(n, 1 / rate)
    curve = np.power(10, .05 * np.interp(f, corners, db))
    return np.fft.irfft(np.fft.rfft(x, n) * curve, n)[:len(x)]


def band(x, a, b, rate=RATE):
    return eq(x, [0, .58*a, a, b, 1.35*b], [-100, -70, 0, 0, -85], rate)


def fade(x, rise=.01, fall=.03, rate=RATE):
    x = x.copy()
    for y, dur in [(x, rise), (x[::-1], fall)]:
        n = min(len(x), round(dur * rate))
        if n:
            y[:n] *= .5 - .5 * np.cos(np.linspace(0, np.pi, n))
    return x


def level(x, rms, ceiling=.8):
    rms0 = np.sqrt(np.mean(x*x))
    peak = np.max(abs(x))
    assert rms0 > 1e-8 and np.isfinite(peak)
    return x * min(rms/rms0, ceiling/peak)


def retime(x, duration):
    return np.interp(np.linspace(0, len(x)-1, round(RATE*duration)), np.arange(len(x)), x)


def splice(x, seconds):
    n = round(seconds * RATE)
    t = np.linspace(0, np.pi/2, n)
    # Only the interior of the source is used across the playback boundary.
    return np.r_[x[n:-n], x[-n:]*np.cos(t) + x[:n]*np.sin(t)]


def put(name, x, rms=.166, join=.27):
    if join:
        x = splice(x, join)
    y = level(x, rms)
    (PCM / (name + ".pcm")).write_bytes(np.rint(y*32767).astype("<i2").tobytes())


def steady(x, seconds=.145):
    """Reduce slowly varying Doppler/amplitude swings without altering the waveform."""
    n = round(seconds * RATE)
    power = np.cumsum(np.pad(x*x, (n+1, n), mode='reflect'))
    mean = (power[2*n+1:] - power[:-2*n-1]) / (2*n+1)
    return x * np.clip((np.mean(x*x) / (mean + 1e-10))**.37, .41, 2.5)


def drive():
    # Normalise a rising line from the Hakata recording to 155 Hz in the bank.
    # Interpolate cumulative measured cycles, rather than synthesising a motor.
    x = clip(HAKATA, 31.36, 37.55)
    t = 31.36 + np.arange(len(x))/RATE
    h = np.interp(t, [31.36, 31.8, 32.16, 32.55, 32.96, 33.35, 33.75, 34.15,
                      34.55, 34.95, 35.35, 35.75, 36.55, 36.95, 37.35, 37.55],
                     [88, 95, 99, 104, 112, 127, 135, 144, 151, 159, 167, 178,
                      193, 201, 215, 219])
    phase = np.cumsum(h/155)
    flat = np.interp(np.arange(int(phase[-1])), phase, x)
    motor = band(flat, 135, 178) + .7 * band(flat, 408, 509)
    put("traction", steady(motor), .147, .39)
    # Green Cars 8-10 pass the microphone in the middle of the same video.
    # Flatten the observed rising band; retain a separate high-frequency layer.
    mid = clip(CENTRE, 51.95, 55.95)
    t = 51.95 + np.arange(len(mid))/RATE
    phase = np.cumsum((498 + (t - 51.95)*12.35) / 520)
    normal = np.interp(np.arange(int(phase[-1])), phase, mid)
    line = level(steady(band(normal, 493, 546)), .11)
    texture = level(steady(band(normal, 1810, 2780)), .075)
    put("inverter", line + texture, .143, .31)
    put("departure", band(clip(HAKATA, 25.05, 30.13), 47, 4300))
    put("rolling", band(clip(YOKOHAMA, 113.2, 118.95), 59, 5400))
    put("floor", band(clip(CABIN, 367.3, 372.6), 41, 2700), .17, .36)
    put("braking", steady(eq(clip(SHINAGAWA, 67.985, 71.39),
        [0, 115, 240, 850, 3500, 5270, 8060, 9300],
        [-99, -49, -3, 1, -1, -10, -15, -85])), .14, .32)
    # Leading pressure peak is ~0.28 s after the snippet starts. Never loop it.
    put("nose", fade(band(clip(EXPRESS, 24.72, 26.25), 46, 8500), .14, .67), .177, 0)
    put("rush", band(clip(EXPRESS, 26.27, 29.70), 55, 8260), .165, .42)
    put("wheel", steady(band(clip(CENTRE, 52.48, 56.22), 60, 4370)), .151, .26)


def horn():
    # The J29 starter whistle has two beating families near 360 and 397 Hz.
    # Preserve both onsets and the real decay. Remove cabin rustle and impacts.
    r = 44100
    v = clip(TOKYO, 109.025, 111.635, r)
    f = np.fft.rfftfreq(len(v), 1/r)
    gain = np.zeros_like(f)
    for root in (361, 397):
        for n in range(1, 13):
            width = 10 + 3.8*n
            gain = np.maximum(gain, np.exp(-.5*((f-n*root)/width)**4))
    v = np.fft.irfft(np.fft.rfft(v)*gain, len(v))
    v = fade(v, .055, .20, r)
    # Correlation-align a 160 ms power-complementary overlap.
    a, width = int(.78*r), int(.16*r)
    first, last = int(1.40*r), int(1.69*r)
    section, ref = v[first-width:last], v[a-width:a]
    en = np.r_[0., np.cumsum(section**2)]
    corr = np.correlate(section, ref, "valid") / np.sqrt(
        (en[width:]-en[:-width])*np.dot(ref, ref) + 1e-30)
    j = int(np.argmax(corr))
    loop = v[a:first+j].copy()
    t = np.linspace(0., np.pi/2, width)
    c, s = np.cos(t), np.sin(t)
    loop[-width:] = (c*loop[-width:] + s*ref)/np.sqrt(1+2*c*s*corr[j])
    tail = v[int(1.53*r):]
    attack = v[:a]
    peak = max(abs(attack).max(), abs(loop).max(), abs(tail).max())
    with (PCM / "horn.bin").open("wb") as out:
        for scale in (.72, .94):
            for part in (attack, loop, tail):
                out.write(struct.pack(">i", len(part)))
                out.write(np.rint(part*(32767*scale/peak)).astype(">i2").tobytes())


def effect(name, duration, events):
    mix = np.zeros(round(duration*RATE))
    for at, x, amplitude in events:
        i = round(at*RATE)
        n = min(len(mix)-i, len(x))
        assert n > 0
        mix[i:i+n] += level(x, amplitude, 5*amplitude)[:n]
    v = fade(mix, .008, .038)
    v *= min(1, .84 / np.max(abs(v)))
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE),
                    "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "6",
                    str(OGG / (name + ".ogg"))], input=v.astype("<f4").tobytes(), check=True)


def contact(x, attack):
    """Preserve the recorded leading edge. Remove the continuous platform bed."""
    mid = round(attack * RATE)
    envelope = np.exp(-np.maximum(np.arange(len(x))-mid, 0) / (.052*RATE))
    return fade(x * envelope, attack*.94, .076)


def fittings():
    # Exterior passenger doors use these layers in n700s_door_recordings.py.
    catch = contact(band(clip(NAGOYA, 40.973, 41.21), 610, 7400), .08)
    impact = contact(band(clip(SHINAGAWA, 65.145, 65.48), 157, 6750), .064)
    stop = contact(band(clip(SHINAGAWA, 66.40, 66.68), 235, 5200), .057)
    air = fade(band(clip(HAKATA, 21.18, 22.56), 680, 7400), .091, .28)
    exhaust = fade(eq(clip(NAGOYA, 41.82, 42.98),
        [0, 200, 445, 2430, 3550, 4100, 4830, 7200, 9700],
        [-100, -55, 0, 0, -18, -21, -4, 0, -70]), .063, .45)
    valve = fade(band(clip(NAGOYA, 41.93, 43.54), 78, 416), .095, .58)
    effect("release", 1.74, [(0, exhaust, .075), (.12, air, .069), (.065, valve, .073)])
    for closing in (True, False):
        suffix = "close" if closing else "open"
        click, latch = (catch, stop) if closing else (stop, catch)
        slide = retime(air if closing else air[::-1], .43)
        effect("interior_"+suffix, .75, [(0, click, .049), (.02, slide, .064),
                   (.36, retime(latch, .25), .075)])
        effect("crew_"+suffix, .78, [(0, retime(click, .13), .095),
                   (.40, latch, .104), (.401, retime(impact, .29), .056)])
    # A switch transient and the measured auxiliary whirr. No independent
    # recording of the vacuum breaker or of the partition doors was available.
    equipment = fade(band(clip(HAKATA, 25.17, 26.77), 142, 1940), .29, .59)
    effect("power_restore", 1.83, [(0, retime(stop, .15), .126),
                (.114, retime(catch, .204), .098), (.166, equipment, .054)])


def couplers():
    """Construct the two rescue-coupler cues from existing N700S mechanical edits."""
    # Strongest J3 high-band contact attacks are around 65.21 and 66.46 s.
    # Trim away the station noise before each attack, then let it decay rapidly.
    hit = contact(band(clip(SHINAGAWA, 65.183, 65.394), 1140, 8080), .017)
    pawl = contact(band(clip(SHINAGAWA, 66.435, 66.613), 1530, 8170), .02)
    catch = contact(band(clip(NAGOYA, 41.021, 41.197), 430, 3150), .026)
    # A heavy strike followed by a lighter catch. The release starts with the
    # latch and has a more pronounced gap before the final metal contact.
    effect("couple", .46, [(0, retime(hit, .319), .126),
                            (.004, retime(catch, .295), .084),
                            (.091, retime(pawl, .162), .087),
                            (.097, retime(hit, .361), .073)])
    effect("uncouple", .40, [(0, retime(pawl, .141), .115),
                              (.001, retime(catch, .152), .058),
                              (.138, retime(hit, .247), .104),
                              (.15, retime(catch, .249), .058)])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path)
    parser.add_argument("--couplers-only", action="store_true",
                        help="rebuild only couple.ogg and uncouple.ogg from the J3 and J20 excerpts")
    args = parser.parse_args()
    inputs = args.inputs
    OGG.mkdir(parents=True, exist_ok=True)
    if not args.couplers_only:
        PCM.mkdir(parents=True, exist_ok=True)
        drive()
        horn()
        fittings()
    couplers()
