"""Run with the Morioka U14/Z4 field recording and folder of local CC BY excerpts. See docs/e5.md."""
from pathlib import Path
import numpy as np
import subprocess, sys
from e5_field_audio import extract, equalize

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

# Morioka: platform warning, sliding panel, seal, vent and the mechanical coupling transient.
folder = Path(sys.argv[2])
noise=read(209,1.05)
# Two independent Morioka recordings. Isolate the matching fundamental and third partial.
u12=extract(folder/'MNhCdD2jgIk-cc-17.25.wav',.12,1.34,rate)
bell=norm(.62*norm(band(read(197.5,1.22),770,19))
          +.38*norm(band(u12,774,13)+.42*band(u12,2322,22)))
bell=shape(bell,(0,0),(.06,1),(.88,.85),(1,0))
# At 10 fps the panel first moves at 198.3 s and the jamb disappears around 200.1 s.
door=norm(clean(read(198.30,1.80),noise))
seal=norm(clean(read(199.99,.39),noise))
def eq(y,freq,amp):
    return np.fft.irfft(np.fft.rfft(y)*np.interp(np.fft.rfftfreq(len(y),1/rate),freq,amp),n=len(y))
hiss=norm(eq(clean(read(218.26,1.35),noise,.34),
    [0,850,1450,2800,4900,8500,14500],[0,.015,.13,.7,1,.8,0]))
vent=shape(hiss,(0,0),(.031,1),(.17,.74),(.45,.27),(.87,.11),(1,0))
# Low equipment swell just before motion, not an isolated valve recording.
air=folder/'air82-Y9fYX54ks9Y.m4a'
hum=norm(equalize(extract(air,2.83,4.18,rate),[(0,0),(100,0),(180,1),(430,.8),(610,.4),(750,0)],rate))
release=vent.copy()
n=min(len(release),len(hum))
release[:n]+=.12*shape(hum[:n],(0,0),(.11,.90),(.5,.56),(1,0))
ogg('release',release)
ogg('couple',shape(clean(read(170.66,.62),read(170,.44)),(0,0),(.06,1),(.5,.92),(1,0)))
# U45 latch at 31.2 s. Drop the platform buzzer and the speech bands, keep just the short upper click.
latch=norm(equalize(extract(folder/'raw-_Ao-njR79ho.mp4',31.17,31.34,rate),
    [(0,0),(4700,0),(6200,.6),(7800,1),(11600,.5),(14000,0)],rate))
latch=shape(latch,(0,0),(.18,.56),(.4,1),(.72,.5),(1,0))
for opening in [False,True]:
    sound=np.zeros(int(rate*3.48))
    sound[:len(bell)]+=.60*bell
    stroke=shape(door,(0,0),(.09,.77),(.22,.39),(.64,.59),(.91,.93),(1,0))
    start=int(rate*(.25 if opening else .80))
    sound[start:start+len(door)]+=.61*(stroke[::-1] if opening else stroke)
    at=int(rate*(.17 if opening else 2.49))
    sound[at:at+len(seal)]+=.84*shape(seal,(0,0),(.09,1),(.28,.54),(1,0))
    sound[:len(vent)]+=.17*vent
    if not opening:
        sound[at:at+len(latch)]+=.42*latch
    ogg('open' if opening else 'close',sound)
