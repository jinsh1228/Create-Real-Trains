"""Generate short, original mono impulse/noise effects. No recordings or external audio."""
from pathlib import Path
import math
import random
import struct
import subprocess
import numpy as np


def discharge(size, variant):
    """Procedural air-column noise plus the low pressure transient. No source audio used."""
    rng = np.random.default_rng(42386 + variant)
    section = size == 'section'
    ice = size == 'frost'
    length = int(rate * (.68 if section or ice else .34))
    time = np.arange(length) / rate
    freq = np.fft.rfftfreq(length, 1 / rate)
    spread = 1 + (variant - 1) * .09

    def band(center, width):
        noise = np.fft.rfft(rng.normal(size=length))
        envelope = np.exp(-.5 * ((freq - center * spread) / width) ** 2)
        noise = np.fft.irfft(noise * envelope * np.minimum(1., freq / 180), n=length)
        return noise / np.std(noise)

    air = band(1760, 1100)
    grit = band(6160, 3150)
    chamber = band(245, 154)
    if section:
        # Rapid current rise and interruption, followed by a broad, low reflection.
        ramp = np.clip(time / .132, 0, 1) ** 1.65
        snap = np.maximum(time - .136, 0.)
        envelope = ramp * np.exp(-snap / .29) * np.clip((time[-1]-time)/.065,0,1)
        pulse = np.zeros_like(time)
        for k in range(18):
            where = .021 + .0098*k + rng.uniform(-.001, .001)
            pulse += rng.uniform(.16, .9) * np.exp(-np.abs(time-where)/.0026)
        body = .75 * chamber + .28 * band(495, 185)
        return ((.7 + pulse) * body + .258*air + .076*grit) * envelope + .19 * np.exp(-snap/.031)*ramp*grit
    if ice:
        # The contact recovers between groups. Preserve quiet gaps between individual ticks.
        env = np.zeros_like(time)
        for start in [.008, .161, .31, .433]:
            for _ in range(rng.integers(5, 10)):
                delta = time - start - rng.uniform(0, .071)
                env += rng.uniform(.24, 1) * np.exp(-np.maximum(0,delta)/rng.uniform(.008,.034)) * (delta>=0)
        return (air*.58 + .43*band(1590, 395) + .685*grit + .28*chamber) * env
    # Short, non-icing break in contact. Keep some of the body at typical game distances.
    env = np.zeros_like(time)
    for k in range(6):
        delta = time - .003 - .018*k - rng.uniform(0,.007)
        env += (delta>=0) * np.exp(-np.maximum(0,delta)/.025) * rng.uniform(.45,1)
    return (.58*air + .54*grit + .45*band(560,360)) * env

root = Path(__file__).resolve().parents[1]/'src/main/resources/assets/create_real_trains/sounds/electric'
root.mkdir(parents=True, exist_ok=True)
rate = 48000
for size in ('tick','arc','trip','shock','section','frost'):
    for variant in range(3):
        rand = random.Random('CRT-'+size+str(variant))
        seconds = {'tick':.13,'arc':.26,'trip':.46,'shock':.86,'section':.68,'frost':.68}[size]
        data = [0.] * int(seconds * rate)
        count = {'tick':2,'arc':0,'trip':10,'shock':12,'section':0,'frost':0}[size]
        start = .0015
        for hit in range(count):
            loud = 1 if hit==0 else rand.uniform(.13,.82) * (1 - hit/count)**.36
            decay = rand.uniform(.0013,.006) * (2.1 if size!='tick' else 1)
            low = mid = 0
            for i in range(int(decay*rate*8)):
                p = int(start*rate)+i
                if p>=len(data): break
                t=i/rate
                low += .71*(rand.uniform(-1,1)-low)
                mid += .21*(low-mid)
                hiss = .49*mid + .84*(low-mid)
                data[p] += loud*math.exp(-t/decay)*hiss
            start+=rand.uniform(.003,.012)*(1 if size=='tick' else 1.7)
        if size == 'shock':
            # Intermittent raspy buzz. The sharp contact, sustain and switch-off are separate.
            phase = 0.
            low = 0.
            for i in range(len(data)):
                t = i / rate
                phase += (106 + variant*6 + 5*math.sin(21*t) + rand.uniform(-4,4)) / rate
                gate = max(0., min(1., (seconds-t)*16, t*200))
                gate *= .26 + .74 * (.5+.5*math.cos(42*t+math.sin(31*t)))**.5
                noise = rand.uniform(-1,1)
                low += .34*(noise-low)
                pulse = math.exp(-12*(phase%1))
                data[i] += gate*(.21*(pulse-1/12)+(.045+.26*pulse)*low)
        if size in ('arc', 'section', 'frost'):
            data = discharge(size, variant).tolist()
            seconds = len(data) / rate
        # A few attenuated, phase-diffuse reflections off the roof and trackside structures.
        dry = data[:]
        for k in range(28):
            delay=int(rand.uniform(.006,seconds*.43)*rate)
            gain=rand.uniform(-.075,.075)*math.exp(-3*delay/rate/seconds)
            for i in range(delay,len(data)):
                data[i]+=gain*dry[i-delay]
        peak=max(map(abs,data))
        pcm=b''.join(struct.pack('<h',round(26000*x/peak)) for x in data)
        subprocess.run(['ffmpeg','-loglevel','error','-y','-f','s16le','-ar',str(rate),'-ac','1','-i','pipe:0',
                        '-c:a','libvorbis','-q:a','7',str(root/f'{size}{variant}.ogg')],input=pcm,check=True)
