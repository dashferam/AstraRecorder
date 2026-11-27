import sys; sys.path.insert(0,'.')
import numpy as np, astra_dsp as d
SR=44100; t=np.arange(SR*2)/SR
def db(x): return 20*np.log10(x+1e-20)
# limiter: +12 dB over full scale burst must never exceed ceiling
x=0.9*np.sin(2*np.pi*220*t)*np.where((t>0.5)&(t<1.0),4.0,1.0)
y=d.Limiter(-1.0).process(x); print("limiter peak out: %.3f (ceiling %.3f)"%(abs(y).max(),10**(-1/20)))
# compressor reduces crest/dynamic range
x=0.05*np.sin(2*np.pi*200*t)*np.where(t<1,1.0,6.0)
y=d.Compressor(-24,3.0,10,120,6,0).process(x)
r_in=db(abs(x[SR+8000:]).max())-db(abs(x[8000:SR-8000]).max()); r_out=db(abs(y[SR+8000:]).max())-db(abs(y[8000:SR-8000]).max())
print("compressor: level step in %.1f dB -> out %.1f dB"%(r_in,r_out))
# gate: quiet noise attenuated, loud tone passes
rng=np.random.default_rng(2); x=rng.standard_normal(SR*2)*0.002; x[SR:]+=0.2*np.sin(2*np.pi*300*t[SR:])
y=d.NoiseGate(-50).process(x)
print("gate: quiet part %.1f dB, loud part %.2f dB"%(db(np.sqrt(np.mean(y[8000:SR-8000]**2)))-db(np.sqrt(np.mean(x[8000:SR-8000]**2))), db(np.sqrt(np.mean(y[SR+8000:]**2)))-db(np.sqrt(np.mean(x[SR+8000:]**2)))))
# de-esser: 7 kHz burst reduced, 300 Hz tone untouched
x=0.3*np.sin(2*np.pi*300*t)+0.3*np.sin(2*np.pi*7000*t)*(t>1.0)
y=d.DeEsser(-30,4.0).process(x)
def tone(sig,f,a,b): 
    seg=sig[int(a*SR):int(b*SR)]; return abs(np.fft.rfft(seg*np.hanning(len(seg)))[int(f*len(seg)/SR)])
print("de-esser: 7k %.1f dB, 300Hz %.2f dB"%(db(tone(y,7000,1.2,1.9)/tone(x,7000,1.2,1.9)),db(tone(y,300,1.2,1.9)/tone(x,300,1.2,1.9))))
# EQ peaking +3 dB @3.2k, highpass 80 attenuates 40 Hz
from scipy.signal import freqz
b,a=d.biquad('peak',3200,0.9,3.0); w,h=freqz(b,a,[3200],fs=SR); print("peak@3.2k gain %.2f dB"%db(abs(h[0])))
b,a=d.biquad('hp',80); w,h=freqz(b,a,[40,1000],fs=SR); print("hp80: 40Hz %.1f dB, 1k %.2f dB"%(db(abs(h[0])),db(abs(h[1]))))
b,a=d.biquad('hs',11000,0.7,3.0); w,h=freqz(b,a,[16000,500],fs=SR); print("hs@11k: 16k %.2f dB, 500Hz %.2f dB"%(db(abs(h[0])),db(abs(h[1]))))
