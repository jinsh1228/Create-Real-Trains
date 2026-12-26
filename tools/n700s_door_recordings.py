"""Assemble non-musical door effects from the CC BY mechanical sounds.
Use only the files credited under CREDITS-n700s.txt, sources 1, 2 and 4.
Run after n700s_field_audio.py. Requires NumPy and the FFmpeg executable.
"""
from pathlib import Path
import subprocess

import numpy as np

BASE = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/create_real_trains/sounds'
RATE = 24000


def read(name):
    # Restrict inputs to the existing licensed mechanical transients and motor.
    assert name in {'interior_open', 'interior_close', 'crew_open', 'crew_close',
                    'release', 'power_restore', 'couple', 'uncouple'}
    raw = subprocess.check_output([
        'ffmpeg', '-v', 'error', '-i', str(BASE / 'n700s' / (name + '.ogg')),
        '-ar', str(RATE), '-ac', '1', '-f', 'f32le', '-'])
    return np.frombuffer(raw, '<f4').astype(float)


def save(name, samples):
    samples *= min(1, .8 / max(.001, np.max(np.abs(samples))))
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-ar', str(RATE), '-ac', '1', '-f', 'f32le',
                    '-i', '-', '-map_metadata', '-1', '-c:a', 'libvorbis', '-q:a', '6',
                    str(BASE / (name + '.ogg'))], input=samples.astype('<f4').tobytes(), check=True)


def layer(mix, start, sample, peak):
    pos = round(start * RATE)
    n = min(len(mix) - pos, len(sample))
    x = np.array(sample[:n])
    edge = min(n // 3, 180)
    x[:edge] *= np.linspace(0, 1, edge)
    x[-edge:] *= np.linspace(1, 0, edge)
    mix[pos:pos+n] += x * (peak / np.max(np.abs(x)))


def motion(mix, t0, t1, source, rate, peak):
    # Overlap the running portion of the motor, varying travel rate gently.
    n = round((t1-t0) * RATE)
    time = np.arange(n) / RATE
    envelope = np.clip(np.minimum(time/.22, (t1-t0-time)/.32), 0, 1)
    index = np.cumsum(rate * (.81 + .19*envelope + .015*np.sin(time * 4)))
    length = len(source) // 2
    a = index % (length * 2)
    b = (index + length) % (length * 2)
    f = np.arange(len(source))
    signal = np.interp(a, f, source) * np.sin(a*np.pi/(length*2))
    signal += np.interp(b, f, source) * np.sin(b*np.pi/(length*2))
    layer(mix, t0, signal * envelope, peak)


def main():
    motor = read('power_restore')[int(.42*RATE):int(1.23*RATE)]
    release = read('release')
    for opening in (True, False):
        key = 'open' if opening else 'close'
        click = read('crew_' + key)
        slide = read('interior_' + key)
        contact = read('uncouple' if opening else 'couple')
        car = np.zeros(round((4.67 if opening else 4.85)*RATE))
        # Door stroke starts at ticks 62 / 8. Latch seats at ticks 90 / 92.
        start, stop = (3.10, 4.50) if opening else (.40, 4.35)
        layer(car, 0, click[:5400], .30)
        layer(car, .10, release, .22)
        layer(car, start-.05, slide[:7950], .34)
        motion(car, start, stop, motor, 1.29 if opening else 1.12, .18)
        layer(car, stop-.075, contact, .55)
        if not opening:
            layer(car, 4.53, click[8500:], .36)
        save('n700s/'+key, car)

        end = 9.40 if opening else 9.60
        barrier = np.zeros(round(end * RATE))
        layer(barrier, 0, click[:5800], .33)
        motion(barrier, .03, end-.09, motor, .84 if opening else .75, .28)
        layer(barrier, end-.19, click[8460:], .46)
        save('platform/n700s_gate_'+key, barrier)


if __name__ == '__main__':
    main()
