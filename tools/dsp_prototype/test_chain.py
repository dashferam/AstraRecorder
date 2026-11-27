import sys; sys.path.insert(0,'.')
import numpy as np, astra_dsp as d
exec(open('./test_ns.py').read().split("def run")[0])
sp=speech(10)
def lvl(x): return db(rms(x))
for name in ('natural','clear','studio','ultra'):
    for inlvl in (-32,-18,-6):   # quiet, normal, hot input (dBFS rms)
        x=sp*10**(inlvl/20)
        y=d.StudioChain(name,boost=True,boost_amt=0.5,gate=False).process(x)
        print(f"{name:8s} in {inlvl:4d} dBFS rms -> out {lvl(y[4000:]):6.1f} dBFS rms, peak {db(abs(y).max()):5.2f} dBFS, finite={np.isfinite(y).all()}")
# tonal change: spectrum 3k vs 500 Hz before/after (studio)
x=sp*10**(-20/20); y=d.StudioChain('studio',ai=False,comp=False,deess=False,limiter=False).process(x)
def band(s,a,b):
    S=np.abs(np.fft.rfft(s*np.hanning(len(s))))**2; f=np.fft.rfftfreq(len(s),1/SR); return 10*np.log10(S[(f>a)&(f<b)].sum()+1e-20)
print("EQ-only studio: 2.5-4.5k vs 400-800 shift %+.1f dB"%((band(y,2500,4500)-band(y,400,800))-(band(x,2500,4500)-band(x,400,800))))
# full pipeline: noisy speech -> NS -> Studio
n=len(sp); nz=pink(n); nz=nz/rms(nz)*rms(sp)*0.1*10**(0/20)
noisy=sp*0.1+ nz*0.1*0.25
ns=d.NoiseSuppressor(0.7); a=ns.process(noisy); b=d.StudioChain('clear',boost=True).process(a)
print("pipeline: noisy rms %.1f dBFS -> out %.1f dBFS, peak %.2f dBFS"%(lvl(noisy),lvl(b[2000:]),db(abs(b).max())))
