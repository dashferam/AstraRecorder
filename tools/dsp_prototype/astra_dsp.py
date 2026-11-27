"""Reference prototype of the ASTRA voice DSP (used to tune + measure the algorithm; Kotlin/Rust are ports)."""
import numpy as np
from scipy.signal import lfilter
SR = 44100

def biquad(kind, f0, q=0.7071, gain_db=0.0, sr=SR):
    w0 = 2*np.pi*f0/sr; cw = np.cos(w0); sw = np.sin(w0); al = sw/(2*q); A = 10**(gain_db/40); sq = 2*np.sqrt(A)*(sw*0.70710678)
    if kind == 'hp': b = [(1+cw)/2, -(1+cw), (1+cw)/2]; a = [1+al, -2*cw, 1-al]
    elif kind == 'lp': b = [(1-cw)/2, 1-cw, (1-cw)/2]; a = [1+al, -2*cw, 1-al]
    elif kind == 'bp': b = [al, 0, -al]; a = [1+al, -2*cw, 1-al]
    elif kind == 'peak': b = [1+al*A, -2*cw, 1-al*A]; a = [1+al/A, -2*cw, 1-al/A]
    elif kind == 'ls':
        b = [A*((A+1)-(A-1)*cw+sq), 2*A*((A-1)-(A+1)*cw), A*((A+1)-(A-1)*cw-sq)]
        a = [(A+1)+(A-1)*cw+sq, -2*((A-1)+(A+1)*cw), (A+1)+(A-1)*cw-sq]
    elif kind == 'hs':
        b = [A*((A+1)+(A-1)*cw+sq), -2*A*((A-1)+(A+1)*cw), A*((A+1)+(A-1)*cw-sq)]
        a = [(A+1)-(A-1)*cw+sq, 2*((A-1)-(A+1)*cw), (A+1)-(A-1)*cw-sq]
    b = np.array(b)/a[0]; a = np.array(a)/a[0]
    return b, a

def filt(x, ba): return lfilter(ba[0], ba[1], x)

class NoiseSuppressor:
    N = 1024; H = 512; K = 513
    def __init__(self, strength=0.6, wind=True, vib=True, impact=True, fan=True, background=True, speech=True, multi=True, ambient=True, sr=SR):
        self.s = strength; self.wind = wind; self.vib = vib; self.impact = impact; self.fan = fan
        self.bg = background; self.sp = speech; self.multi = multi; self.amb = ambient; self.sr = sr
        n = np.arange(self.N); self.win = np.sqrt(0.5 - 0.5*np.cos(2*np.pi*(n+0.5)/self.N))
        self.inb = np.zeros(0); self.outb = np.zeros(self.N); self.acc = np.zeros(self.N)
        self.S = None; self.noise = None; self.cprev = np.zeros(self.K); self.gprev = np.ones(self.K)
        self.hold = 0; self.frames = 0; self.pavg = 1e-9; self.duck = 0
        self.hp = biquad('hp', 80, 0.7071, sr=sr); self.hz = np.zeros(2)
    def process(self, x):
        x = np.asarray(x, dtype=np.float64)
        if self.multi and self.vib:
            y, self.hz = lfilter(self.hp[0], self.hp[1], x, zi=self.hz)
        else: y = x
        self.inb = np.concatenate([self.inb, y]); out = []
        while len(self.inb) >= self.N:
            out.append(self._frame(self.inb[:self.N])); self.inb = self.inb[self.H:]
        self.outb = np.concatenate([self.outb] + out) if out else self.outb
        r = self.outb[:len(x)]; self.outb = self.outb[len(x):]
        return r
    def _frame(self, f):
        N, K = self.N, self.K
        spec = np.fft.rfft(self.win*f); P = spec.real**2 + spec.imag**2 + 1e-12
        if self.S is None: self.S = P.copy(); self.noise = P.copy()
        self.S = 0.7*self.S + 0.3*P
        band = slice(7, 79)  # ~300-3400 Hz
        eps = 1e-12
        init = self.frames < 20
        r = self.S[band].sum()/(1.2*self.noise[band].sum()+eps)
        speech = (r > 4.0) and not init
        if speech: self.hold = 12
        elif self.hold > 0: self.hold -= 1
        inspeech = self.hold > 0
        d = self.S - self.noise
        if init: self.noise += 0.4*d
        else:
            dn = d < 0
            self.noise = np.where(dn, self.noise + 0.2*d, np.where(inspeech, self.noise*1.0004, self.noise + 0.03*d))
        self.frames += 1
        nz = 1.2*self.noise + eps
        s = self.s
        beta = (0.6 + 1.8*s) * (1.0 if self.amb else 0.5)
        betak = np.full(K, beta)
        if self.fan:
            nb = np.convolve(self.noise, np.ones(13)/13, mode='same'); betak = np.where(self.noise > 2.5*nb, betak*1.6, betak)
        gamma = P/nz
        xi = 0.92*self.cprev/nz + 0.08*np.maximum(gamma-1, 0)
        G = xi/(xi + betak)
        gmin = 10**(-(8+27*s)/20)
        if self.sp and inspeech: gmin = max(gmin, min(0.35, np.sqrt(gmin)))
        G = np.maximum(G, gmin)
        G = np.convolve(np.pad(G, 1, mode='edge'), [0.25, 0.5, 0.25], mode='valid')
        if self.bg and not inspeech: G = G*0.5
        if self.multi and self.wind:
            lf = P[1:7].sum(); mid = P[7:71].sum()+eps
            if lf > 8*mid:
                wg = np.sqrt(np.clip(6*mid/lf, 0.03, 1.0))
                taper = np.ones(K)
                for k in range(0, 10):
                    t = 1.0 if k >= 9 else (k/9.0)
                    taper[k] = wg + (1-wg)*t
                taper[0] = wg; G = G*taper
        if self.multi and self.impact:
            seg = P[5:150]; flat = np.exp(np.mean(np.log(seg)))/np.mean(seg); pb = P[2:100].sum()
            if pb > 10*self.pavg and flat > 0.25 and self.frames > 20: self.duck = 3
            if self.duck == 0: self.pavg = 0.98*self.pavg + 0.02*pb
            if self.duck > 0: G = G*0.2; self.duck -= 1
        G = np.where(G < self.gprev, 0.6*self.gprev + 0.4*G, G)
        self.gprev = G.copy(); self.cprev = G*G*P
        y = np.fft.irfft(G*spec, N)*self.win
        self.acc += y; o = self.acc[:self.H].copy(); self.acc = np.concatenate([self.acc[self.H:], np.zeros(self.H)])
        return o

def _coef(ms, sr=SR): return 0.0 if ms <= 0 else float(np.exp(-1.0/(ms*0.001*sr)))

class NoiseGate:
    def __init__(self, thr_db=-55.0, range_db=-30.0, sr=SR):
        self.thr = 10**(thr_db/20); self.close = 10**((thr_db-4)/20); self.floor = 10**(range_db/20)
        self.env = 0.0; self.g = self.floor; self.open = False; self.hold = 0; self.sr = sr
        self.ae = _coef(8, sr); self.re = _coef(8, sr); self.ga = _coef(2, sr); self.gr = _coef(100, sr); self.holdn = int(0.12*sr)
    def process(self, x):
        out = np.empty_like(x)
        for i, v in enumerate(x):
            a = abs(v); c = self.ae if a > self.env else self.re
            self.env = c*self.env + (1-c)*a
            if self.env > self.thr: self.open = True; self.hold = self.holdn
            elif self.env < self.close:
                if self.hold > 0: self.hold -= 1
                else: self.open = False
            t = 1.0 if self.open else self.floor
            c = self.ga if t > self.g else self.gr
            self.g = c*self.g + (1-c)*t
            out[i] = v*self.g
        return out

class Compressor:
    def __init__(self, thr_db=-20, ratio=3.0, att_ms=10, rel_ms=120, knee_db=6, makeup_db=0, sr=SR):
        self.thr = thr_db; self.ratio = ratio; self.knee = knee_db; self.mk = 10**(makeup_db/20)
        self.ca = _coef(att_ms, sr); self.cr = _coef(rel_ms, sr); self.gr_db = 0.0; self.env = 1e-6
    def process(self, x):
        out = np.empty_like(x)
        for i, v in enumerate(x):
            a = abs(v)+1e-9
            c = 0.0 if a > self.env else _coef(60)  # peak detector (fast attack, 60ms release)
            self.env = c*self.env + (1-c)*a
            lv = 20*np.log10(self.env); over = lv-self.thr
            if 2*over < -self.knee: red = 0.0
            elif 2*abs(over) <= self.knee: red = (1-1/self.ratio)*(over+self.knee/2)**2/(2*self.knee)
            else: red = (1-1/self.ratio)*over
            cc = self.ca if red > self.gr_db else self.cr
            self.gr_db = cc*self.gr_db + (1-cc)*red
            out[i] = v*10**(-self.gr_db/20)*self.mk
        return out

class Limiter:
    def __init__(self, ceil_db=-1.0, look_ms=1.5, rel_ms=60, sr=SR):
        self.ceil = 10**(ceil_db/20); self.L = max(1, int(look_ms*0.001*sr)); self.buf = np.zeros(self.L); self.pos = 0
        self.g = 1.0; self.ca = _coef(look_ms/3, sr); self.cr = _coef(rel_ms, sr); self.pk = np.zeros(self.L)
    def process(self, x):
        out = np.empty_like(x)
        for i, v in enumerate(x):
            d = self.buf[self.pos]; self.buf[self.pos] = v; self.pk[self.pos] = abs(v); self.pos = (self.pos+1) % self.L
            peak = self.pk.max(); tgt = 1.0 if peak <= self.ceil else self.ceil/peak
            c = self.ca if tgt < self.g else self.cr
            self.g = c*self.g + (1-c)*tgt
            out[i] = max(-self.ceil, min(self.ceil, d*min(self.g, tgt if tgt < self.g else self.g)))
        return out

class DeEsser:
    def __init__(self, thr_db=-30, ratio=4.0, f0=6500, sr=SR):
        self.bp = biquad('bp', f0, 1.2, sr=sr); self.z = np.zeros(2); self.thr = 10**(thr_db/20); self.ratio = ratio
        self.env = 0.0; self.g = 1.0; self.ca = _coef(1, sr); self.cr = _coef(40, sr)
    def process(self, x):
        band, self.z = lfilter(self.bp[0], self.bp[1], x, zi=self.z); out = np.empty_like(x)
        for i, v in enumerate(x):
            a = abs(band[i]); c = self.ca if a > self.env else self.cr; self.env = c*self.env + (1-c)*a
            t = 1.0 if self.env <= self.thr else (self.thr/self.env)**(1-1/self.ratio)
            c = self.ca if t < self.g else self.cr; self.g = c*self.g + (1-c)*t
            out[i] = v - band[i]*(1-self.g)
        return out

PRESETS = {
 'natural': dict(hpf=70, ls=1.0, mud=-0.5, pres=1.0, air=1.5, thr=-20, ratio=2.0, mk=2, des=-30, ceil=-1.0, gate=-55, extra=0),
 'clear':   dict(hpf=90, ls=-0.5, mud=-2.0, pres=3.0, air=2.5, thr=-22, ratio=3.0, mk=3, des=-28, ceil=-1.0, gate=-52, extra=0),
 'studio':  dict(hpf=80, ls=2.0, mud=-2.0, pres=2.5, air=3.0, thr=-24, ratio=3.5, mk=4, des=-30, ceil=-1.0, gate=-52, extra=1),
 'ultra':   dict(hpf=85, ls=3.0, mud=-3.0, pres=4.0, air=4.0, thr=-26, ratio=4.5, mk=5, des=-32, ceil=-1.5, gate=-50, extra=3),
}

class Leveler:
    """Speech-gated slow AGC toward -20 dBFS (the 'AI Voice Enhancement' leveling stage; adaptive DSP, not a neural net)."""
    def __init__(self, target_db=-20.0, max_up=9.0, max_down=-6.0, sr=SR):
        self.t = target_db; self.up = max_up; self.dn = max_down; self.ms = 0.0; self.cm = _coef(200, sr); self.gdb = 0.0
        self.ca = _coef(300, sr); self.cr = _coef(1500, sr); self.gate = 10**(-45/20)
    def process(self, x):
        out = np.empty_like(x)
        for i, v in enumerate(x):
            self.ms = self.cm*self.ms + (1-self.cm)*v*v
            rms = np.sqrt(self.ms)
            if rms > self.gate:
                want = min(self.up, max(self.dn, self.t - 20*np.log10(rms)))
                c = self.ca if want < self.gdb else self.cr
                self.gdb = c*self.gdb + (1-c)*want
            out[i] = v*10**(self.gdb/20)
        return out

class StudioChain:
    def __init__(self, preset='natural', ai=True, boost=False, boost_amt=0.3, eq=True, comp=True, limiter=True, deess=True, gate=False, wind=True, sr=SR):
        p = PRESETS[preset]; self.f = []
        self.stages = []
        if wind: self.stages.append(('bq', biquad('hp', 140, 0.5, sr=sr)))
        if eq: self.stages.append(('bq', biquad('hp', p['hpf'], 0.7071, sr=sr)))
        if gate: self.stages.append(('obj', NoiseGate(p['gate'], sr=sr)))
        if eq:
            for kind, f, q, g in (('ls', 120, 0.7, p['ls']), ('peak', 300, 1.0, p['mud']), ('peak', 3300, 0.9, p['pres']), ('hs', 10500, 0.7, p['air'])):
                self.stages.append(('bq', biquad(kind, f, q, g, sr=sr)))
        if deess: self.stages.append(('obj', DeEsser(p['des'], 4.0, sr=sr)))
        if ai: self.stages.append(('obj', Leveler(sr=sr)))
        if comp: self.stages.append(('obj', Compressor(p['thr'], p['ratio'], 10, 120, 6, p['mk'], sr=sr)))
        self.gain = 10**(((boost_amt*9.0) if boost else 0.0)/20 + p['extra']/20)
        self.lim = Limiter(p['ceil'], sr=sr) if limiter else None
        self.ceil = 10**(p['ceil']/20) if limiter else 0.98
        self.z = {}
    def process(self, x):
        y = np.asarray(x, dtype=np.float64)
        for i, (k, s) in enumerate(self.stages):
            if k == 'bq':
                y, self.z[i] = lfilter(s[0], s[1], y, zi=self.z.get(i, np.zeros(2)))
            else: y = s.process(y)
        y = y*self.gain
        y = self.lim.process(y) if self.lim else np.clip(y, -self.ceil, self.ceil)
        return y
