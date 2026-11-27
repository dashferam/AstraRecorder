import sys; sys.path.insert(0,'.')
import numpy as np, astra_dsp as d
from scipy.signal import lfilter
SR=44100; rng=np.random.default_rng(1)
def rms(x): return np.sqrt(np.mean(x**2)+1e-20)
def db(x): return 20*np.log10(x+1e-20)
def speech(T):
    n=int(T*SR); t=np.arange(n)/SR
    f0=120+15*np.sin(2*np.pi*0.7*t); ph=np.cumsum(2*np.pi*f0/SR)
    src=np.sign(np.sin(ph)); src=np.diff(src,prepend=0).clip(0)  # pulse train
    src=lfilter([1],[1,-0.9],src)
    y=np.zeros(n)
    for fc,q,g in [(700,6,1.0),(1200,8,0.6),(2600,10,0.35)]:
        y+=g*d.filt(src,d.biquad('bp',fc,q))
    env=(np.sin(2*np.pi*3.5*t)>-0.2)*(0.6+0.4*np.sin(2*np.pi*0.9*t))
    env=lfilter([0.02],[1,-0.98],env)  # smooth
    env/=env.max(); y*=env
    return y/rms(y)
def pink(n):
    w=rng.standard_normal(n); return lfilter([1],[1,-0.95],w)
def run(snr_db, noise_kind='pink', strength=0.6, T=10):
    n=int(T*SR); sp=speech(T)*0.1   # speech rms .1
    gate=np.zeros(n); 
    # speech only in 2..4s, 5..7s, 8..10s ; silence (noise only) else
    mask=np.zeros(n,bool)
    for a,b in [(2,4),(5,7),(8,10)]: mask[int(a*SR):int(b*SR)]=True
    sp=sp*mask
    sp[:int(0.5*SR)]*=0
    if noise_kind=='pink': nz=pink(n)
    elif noise_kind=='white': nz=rng.standard_normal(n)
    elif noise_kind=='fan':
        t=np.arange(n)/SR; nz=pink(n)*0.5+sum(np.sin(2*np.pi*f*t+rng.random()) for f in (120,240,360,480))*0.6
    nz=nz/rms(nz)*rms(sp[mask])*10**(-snr_db/20)
    ns=d.NoiseSuppressor(strength=strength)
    out=ns.process(sp+nz)
    delay=1024
    hpb=d.biquad('hp',80); sp=d.filt(sp,hpb)
    out=out[delay:]; ref=sp[:len(out)]; noisy=(sp+nz)[:len(out)]; m=mask[:len(out)]; nzs=nz[:len(out)]
    nm=~m; nm[:int(1.5*SR)]=False   # ignore learning period
    red=db(rms(noisy[nm]))-db(rms(out[nm]))
    snr_in=db(rms(ref[m]))-db(rms(noisy[m]-ref[m])); snr_out=db(rms(ref[m]))-db(rms(out[m]-ref[m]))
    lvl=db(rms(out[m]))-db(rms(noisy[m]))
    return red,snr_in,snr_out,lvl
for kind in ('pink','white','fan'):
    for snr in (5,15):
        r=run(snr,kind); print(f"{kind:5s} SNRin={snr:2d}dB  noise-only reduction={r[0]:5.1f} dB  SNR {r[1]:5.1f}->{r[2]:5.1f} dB  speech level change={r[3]:+.1f} dB")
