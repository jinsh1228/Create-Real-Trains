"""U14/Z4 Morioka field recording. See docs/e5.md. No speech, announcements or music used."""
from pathlib import Path
import numpy as np
import struct, subprocess, sys

rate=44100
base=Path(__file__).resolve().parents[1]/'src/main/resources'
target=base/'assets/create_real_trains/sounds/e5'
target.mkdir(parents=True,exist_ok=True)
def read(start,length):
    raw=subprocess.check_output(['ffmpeg','-v','error','-ss',str(start),'-t',str(length),'-i',sys.argv[1],
        '-vn','-ac','1','-ar',str(rate),'-f','f32le','-'])
    return np.frombuffer(raw, '<f4').astype(float)
def clean(src,ref,retain=.18):
    # Overlap-add spectral subtraction against adjacent stationary HVAC.
    n=2048
    win=np.hanning(n)
    def fft(y):
        return np.fft.rfft(np.lib.stride_tricks.sliding_window_view(y,n)[::n//4]*win)
    def smooth(m,axis,k):
        # Broad gain regions avoid musical-noise artefacts between STFT bins.
        pads=[(0,0),(0,0)]
        pads[axis]=(k+1,k)
        acc=np.cumsum(np.pad(m,pads,mode='edge'),axis=axis)
        if axis:
            return (acc[:,2*k+1:]-acc[:,:-2*k-1])/(2*k+1)
        return (acc[2*k+1:]-acc[:-2*k-1])/(2*k+1)
    noise=np.mean(abs(fft(ref))**2,axis=0,keepdims=True)
    data=fft(np.pad(src,n))
    powers=smooth(smooth(abs(data)**2,0,3),1,6)
    gain=np.clip(1-.95*smooth(noise,1,6)/(powers+1e-9),retain,1)
    data*=smooth(smooth(gain,1,5),0,2)
    data*=np.interp(np.fft.rfftfreq(n,1/rate),[0,90,170,250,700,1800,6000,10000,13000],[0,0,.4,.93,.72,1,.84,.5,0])
    out=np.zeros(len(src)+2*n)
    for i,buf in enumerate(np.fft.irfft(data)*win):
        out[i*n//4:i*n//4+n]+=buf
    return out[n:-n]/1.5
def shape(y,*keys):
    x,t=zip(*keys)
    return y*np.interp(np.arange(len(y))/len(y),x,t)
def norm(y):
    return y/max(.0001,abs(y).max())
def ogg(name,y):
    raw=(norm(y)*.90).astype('<f4').tobytes()
    subprocess.run(['ffmpeg','-loglevel','error','-y','-f','f32le','-ar',str(rate),'-ac','1','-i','-',
        '-c:a','libvorbis','-q:a','6',str(target/(name+'.ogg'))],input=raw,check=True)
def band(x,f0,spread):
    f=np.fft.rfftfreq(len(x),1/rate)
    return np.fft.irfft(np.fft.rfft(x)*np.exp(-.5*((f-f0)/spread)**2),n=len(x))

# Short warning during the approach to the E514. Retain the measured 370 Hz and its overtones.
x=read(152.69,.96)
horn=norm(sum(band(x,k*369.5,9+k*3) for k in range(1,8)))
horn=shape(horn,(0,0),(.06,1),(.76,.92),(1,0))
raw=base/'net/createrealtrain/audio/e5/horn.bin'
raw.parent.mkdir(parents=True,exist_ok=True)
with raw.open('wb') as fh:
    for normal in (True,False):
        y=norm(horn if normal else horn+.75*band(horn,740,26))
        a,b,c=map(int,[.265*rate,.632*rate,.080*rate])
        ramp=np.linspace(0,1,c)
        loop=y[a:b].copy()
        loop[-c:]=loop[-c:]*(1-ramp)+y[a-c:a]*ramp
        for part in (y[:a],loop,y[b:]):
            fh.write(struct.pack('>i',len(part)))
            fh.write((part*(23900 if normal else 30400)).astype('>i2').tobytes())

# Morioka: platform warning, sliding panel, seal, vent and the mechanical coupling transient.
noise=read(209,1.05)
bell=norm(band(read(197.5,1.22),770,19))
bell=shape(bell,(0,0),(.06,1),(.88,.85),(1,0))
# At 10 fps the panel first moves at 198.3 s and the jamb disappears around 200.1 s.
door=norm(clean(read(198.30,1.80),noise))
seal=norm(clean(read(199.99,.39),noise))
def eq(y,freq,amp):
    return np.fft.irfft(np.fft.rfft(y)*np.interp(np.fft.rfftfreq(len(y),1/rate),freq,amp),n=len(y))
hiss=norm(eq(clean(read(218.26,1.35),noise,.34),
    [0,850,1450,2800,4900,8500,14500],[0,.015,.13,.7,1,.8,0]))
vent=shape(hiss,(0,0),(.031,1),(.17,.74),(.45,.27),(.87,.11),(1,0))
ogg('release',vent)
ogg('couple',shape(clean(read(170.66,.62),read(170,.44)),(0,0),(.06,1),(.5,.92),(1,0)))
for opening in [False,True]:
    sound=np.zeros(int(rate*3.48))
    sound[:len(bell)]+=.60*bell
    stroke=shape(door,(0,0),(.09,.77),(.22,.39),(.64,.59),(.91,.93),(1,0))
    start=int(rate*(.25 if opening else .80))
    sound[start:start+len(door)]+=.61*(stroke[::-1] if opening else stroke)
    at=int(rate*(.17 if opening else 2.49))
    sound[at:at+len(seal)]+=.84*shape(seal,(0,0),(.09,1),(.28,.54),(1,0))
    sound[:len(vent)]+=.17*vent
    ogg('open' if opening else 'close',sound)
