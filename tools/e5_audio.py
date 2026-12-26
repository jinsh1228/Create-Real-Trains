"""Extract only nonmusical E5 pass-by noise. See docs/e5.md for CC BY 3.0 source and edit notes."""
from pathlib import Path
import subprocess
import sys
import numpy as np

def make(source, start, length, destination):
    raw = subprocess.check_output(['ffmpeg','-v','error','-ss',str(start),'-i',str(source),
        '-t',str(length),'-vn','-ac','1','-ar','24000','-f','f32le','-'])
    samples = np.frombuffer(raw, '<f4').astype(float)
    assert len(samples) > 43200
    # Shape only the spectrum of the running noise. Keep the recorded bogie and skirt transients.
    spec = np.fft.rfft(samples)
    hz = np.fft.rfftfreq(len(samples),1/24000)
    energy = abs(spec)**2
    print(destination.name, 'raw rms', np.sqrt((samples**2).mean()), 'Hz, centroid', round(hz @ energy / energy.sum()),
          'peaks', [round(hz[i]) for i in np.argsort(energy)[-5:]])
    spec *= np.interp(hz, [0,24,60,200,1700,7000,11000,12000],[0,0,.65,.98,1,.7,.12,0])
    y = np.fft.irfft(spec,len(samples))
    # Equal power splice keeps the seam at a natural recording level.
    n = 6000
    fade = np.linspace(0,np.pi/2,n)
    y[:n] = y[-n:]*np.cos(fade) + y[:n]*np.sin(fade)
    y = y[:-n]
    y = .93*y/np.max(abs(y))
    destination.write_bytes(np.rint(y*32767).astype('<i2').tobytes())

if __name__ == '__main__':
    folder = Path(__file__).resolve().parents[1] / 'src/main/resources/net/createrealtrain/audio/e5'
    folder.mkdir(parents=True,exist_ok=True)
    make(sys.argv[1],153.32,2.12,folder/'platform.pcm')
    make(sys.argv[1],217.12,1.96,folder/'open.pcm')
