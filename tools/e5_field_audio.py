"""Build the E5 running layers from locally supplied non-musical field recordings.
Inputs are raw-<YouTube ID>.mp4 and air82-Y9fYX54ks9Y.m4a (82–93 s only). See docs/e5.md.
No video, announcements or station jingles are packed. Python 3, numpy and ffmpeg.
"""
import argparse
from pathlib import Path
import subprocess
import numpy as np

RATE = 24000
BASE = Path(__file__).resolve().parents[1] / 'src/main/resources'
BANK = BASE / 'net/createrealtrain/audio/e5'


def extract(source, start, end, rate=RATE):
    raw = subprocess.check_output(['ffmpeg', '-v', 'error', '-ss', str(start), '-i', str(source),
                                   '-t', str(end-start), '-vn', '-ac', '1', '-ar', str(rate), '-f', 'f32le', '-'])
    x = np.frombuffer(raw, '<f4').astype(float)
    if abs(len(x) - (end-start)*rate) > rate*.02:
        raise ValueError(f'Short audio at {start}: {len(x)}')
    return x


def equalize(x, keys, rate=RATE):
    hz = np.fft.rfftfreq(len(x), 1 / rate)
    return np.fft.irfft(np.fft.rfft(x) * np.interp(hz, *zip(*keys)), n=len(x))


def render(folder, clip, name, start, end, eq, overlap=.25):
    if clip == 'Y9fYX54ks9Y':
        x = extract(folder / 'air82-Y9fYX54ks9Y.m4a', start - 82, end - 82)
    else:
        x = extract(folder / ('raw-' + clip + '.mp4'), start, end)
    y = equalize(x, eq)
    if name == 'rolling':
        low = equalize(extract(folder / 'raw-xzxJbLqusRw.mp4', 7.10, 12.10),
                       [(0, 0), (24, 0), (70, .95), (160, 1), (300, .36), (550, 0)])
        low = low[:len(y)]
        y = y[:len(low)] + low * (.86 * np.linalg.norm(y) / np.linalg.norm(low))
    if overlap > 0:
        n = round(overlap * RATE)
        phase = np.linspace(0, np.pi/2, n)
        y[:n] = y[-n:] * np.cos(phase) + y[:n] * np.sin(phase)
        y = y[:-n]
    else:
        for edge, sec in ((y, .035), (y[::-1], .31)):
            n = round(sec * RATE)
            edge[:n] *= np.sin(np.linspace(0, np.pi/2, n))**2
    y *= min(.93 / np.max(abs(y)), .185 / np.sqrt(np.mean(y*y)))
    pcm = np.rint(y * 32767).astype('<i2')
    (BANK / (name + '.pcm')).write_bytes(pcm.tobytes())
    print(f'{clip} {name:10s} {len(y)/RATE:.3f}s  rms={np.sqrt(np.mean(y*y)):.4f}  '
          f'peak={np.max(abs(y)):.4f}  wrap={abs(int(pcm[0])-int(pcm[-1]))}')


def excitation(folder):
    # A periodic table from the strongest ~1 kHz line just after the U12 starts.
    # Its originating device cannot be resolved from this outdoor recording.
    x = extract(folder / 'raw-1xVZ8H7ejsU.mp4', 11.50, 12.00)
    w = x * np.hanning(len(x))
    spectrum = abs(np.fft.rfft(w, 2 * RATE))
    peak = (1760 + spectrum[1760:2200].argmax()) / 2
    phase = np.arange(len(x)) * (2 * np.pi * peak / RATE)
    bins = np.zeros(1025, dtype=complex)
    for k in range(1, 6):
        bins[k] = np.sum(w * np.exp(-1j * k * phase))
    table = np.fft.irfft(bins)
    (BANK / 'excitation.pcm').write_bytes(np.rint(table * (32000 / max(abs(table)))).astype('<i2').tobytes())
    print('U12: excitation table at', peak, 'Hz, relative levels', np.round(abs(bins[1:6] / bins[1]), 3))


def running(folder):
    BANK.mkdir(parents=True, exist_ok=True)
    excitation(folder)
    # First movement in Morioka. No announcements or passengers in this segment.
    render(folder, 'Y9fYX54ks9Y', 'departure', 86.42, 92.62,
           [(0, 0), (45, .05), (120, .9), (420, 1), (1450, .72), (3000, .37), (6200, .18), (9500, 0)])
    # U49 central cars. Cut before the rising high-frequency squeal from the last car.
    render(folder, '0gqoPxpRdXg', 'rolling', 83.72, 88.72,
           [(0, 0), (90, 0), (190, .25), (450, 1), (900, .82), (2700, .53), (5400, .14), (5800, 0)])
    # U5 final approach. Keep the changing timbre but tame the very sharp 6.15 kHz band.
    render(folder, 'q3qsu7qRLJQ', 'braking', 85.24, 92.36,
           [(0, 0), (265, 0), (610, .45), (1600, 1), (4500, .82), (5550, .29),
            (5900, .056), (6350, .056), (7150, .23), (9400, .09), (11300, 0)], .31)
    # Fukushima, first pressure pulse only. Play once per high-speed encounter.
    render(folder, '04BXI0ewZZI', 'nose', 13.32, 14.86,
           [(0, 0), (33, .14), (100, .92), (230, 1), (700, .74), (2600, .62), (7000, .28), (11200, 0)], 0)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    running(parser.parse_args().source)
