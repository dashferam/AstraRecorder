use crate::filters::{Biquad, Kind};

pub trait Stage {
    fn process(&mut self, buf: &mut [f64]);
}

pub fn coef(ms: f64, sr: f64) -> f64 {
    if ms <= 0.0 { 0.0 } else { (-1.0 / (ms * 0.001 * sr)).exp() }
}

pub struct BiquadStage(pub Biquad);
impl Stage for BiquadStage {
    fn process(&mut self, buf: &mut [f64]) {
        self.0.process_buf(buf);
    }
}

/// Downward expander with hysteresis and hold.
pub struct NoiseGate {
    thr: f64, close: f64, floor: f64, c_env: f64, ga: f64, gr: f64, hold_n: i32,
    env: f64, gain: f64, open: bool, hold: i32,
}
impl NoiseGate {
    pub fn new(thr_db: f64, range_db: f64, sr: f64) -> NoiseGate {
        let floor = 10f64.powf(range_db / 20.0);
        NoiseGate {
            thr: 10f64.powf(thr_db / 20.0), close: 10f64.powf((thr_db - 4.0) / 20.0), floor,
            c_env: coef(8.0, sr), ga: coef(2.0, sr), gr: coef(100.0, sr), hold_n: (0.12 * sr) as i32,
            env: 0.0, gain: floor, open: false, hold: 0,
        }
    }
}
impl Stage for NoiseGate {
    fn process(&mut self, buf: &mut [f64]) {
        for v in buf.iter_mut() {
            self.env = self.c_env * self.env + (1.0 - self.c_env) * v.abs();
            if self.env > self.thr {
                self.open = true;
                self.hold = self.hold_n;
            } else if self.env < self.close {
                if self.hold > 0 { self.hold -= 1; } else { self.open = false; }
            }
            let t = if self.open { 1.0 } else { self.floor };
            let c = if t > self.gain { self.ga } else { self.gr };
            self.gain = c * self.gain + (1.0 - c) * t;
            *v *= self.gain;
        }
    }
}

/// Feed-forward peak compressor with soft knee.
pub struct Compressor {
    thr_db: f64, ratio: f64, knee_db: f64, makeup: f64, ca: f64, cr: f64, c_det: f64, gr_db: f64, env: f64,
}
impl Compressor {
    pub fn new(thr_db: f64, ratio: f64, att_ms: f64, rel_ms: f64, knee_db: f64, makeup_db: f64, sr: f64) -> Compressor {
        Compressor {
            thr_db, ratio, knee_db, makeup: 10f64.powf(makeup_db / 20.0),
            ca: coef(att_ms, sr), cr: coef(rel_ms, sr), c_det: coef(60.0, sr), gr_db: 0.0, env: 1e-6,
        }
    }
}
impl Stage for Compressor {
    fn process(&mut self, buf: &mut [f64]) {
        for v in buf.iter_mut() {
            let a = v.abs() + 1e-9;
            let c = if a > self.env { 0.0 } else { self.c_det };
            self.env = c * self.env + (1.0 - c) * a;
            let over = 20.0 * self.env.log10() - self.thr_db;
            let red = if 2.0 * over < -self.knee_db {
                0.0
            } else if 2.0 * over.abs() <= self.knee_db {
                (1.0 - 1.0 / self.ratio) * (over + self.knee_db / 2.0).powi(2) / (2.0 * self.knee_db)
            } else {
                (1.0 - 1.0 / self.ratio) * over
            };
            let cc = if red > self.gr_db { self.ca } else { self.cr };
            self.gr_db = cc * self.gr_db + (1.0 - cc) * red;
            *v = *v * 10f64.powf(-self.gr_db / 20.0) * self.makeup;
        }
    }
}

/// Look-ahead peak limiter. The output never exceeds the ceiling.
pub struct Limiter {
    ceil: f64, delay: Vec<f64>, peaks: Vec<f64>, pos: usize, gain: f64, ca: f64, cr: f64,
}
impl Limiter {
    pub fn new(ceil_db: f64, look_ms: f64, rel_ms: f64, sr: f64) -> Limiter {
        let len = ((look_ms * 0.001 * sr) as usize).max(1);
        Limiter {
            ceil: 10f64.powf(ceil_db / 20.0), delay: vec![0.0; len], peaks: vec![0.0; len], pos: 0, gain: 1.0,
            ca: coef(look_ms / 3.0, sr), cr: coef(rel_ms, sr),
        }
    }
    pub fn ceiling(&self) -> f64 {
        self.ceil
    }
}
impl Stage for Limiter {
    fn process(&mut self, buf: &mut [f64]) {
        let len = self.delay.len();
        for v in buf.iter_mut() {
            let x = *v;
            let d = self.delay[self.pos];
            // the peak window must include the delayed sample itself (still in peaks[pos]) and all newer ones
            let peak = self.peaks.iter().cloned().fold(x.abs(), f64::max);
            self.delay[self.pos] = x;
            self.peaks[self.pos] = x.abs();
            self.pos = (self.pos + 1) % len;
            let tgt = if peak <= self.ceil { 1.0 } else { self.ceil / peak };
            let c = if tgt < self.gain { self.ca } else { self.cr };
            self.gain = c * self.gain + (1.0 - c) * tgt;
            *v = (d * self.gain.min(tgt)).clamp(-self.ceil, self.ceil);
        }
    }
}

/// Split-band de-esser (sibilance band around 6.5 kHz).
pub struct DeEsser {
    bp: Biquad, thr: f64, ratio: f64, ca: f64, cr: f64, env: f64, gain: f64,
}
impl DeEsser {
    pub fn new(thr_db: f64, ratio: f64, f0: f64, sr: f64) -> DeEsser {
        DeEsser {
            bp: Biquad::design(Kind::BandPass, f0, 1.2, 0.0, sr), thr: 10f64.powf(thr_db / 20.0), ratio,
            ca: coef(1.0, sr), cr: coef(40.0, sr), env: 0.0, gain: 1.0,
        }
    }
}
impl Stage for DeEsser {
    fn process(&mut self, buf: &mut [f64]) {
        for v in buf.iter_mut() {
            let band = self.bp.process(*v);
            let a = band.abs();
            let c = if a > self.env { self.ca } else { self.cr };
            self.env = c * self.env + (1.0 - c) * a;
            let t = if self.env <= self.thr { 1.0 } else { (self.thr / self.env).powf(1.0 - 1.0 / self.ratio) };
            let cg = if t < self.gain { self.ca } else { self.cr };
            self.gain = cg * self.gain + (1.0 - cg) * t;
            *v -= band * (1.0 - self.gain);
        }
    }
}

/// Speech-gated slow auto-leveler ("AI Voice Enhancement" leveling stage; adaptive DSP).
pub struct Leveler {
    target_db: f64, max_up: f64, max_down: f64, cm: f64, ca: f64, cr: f64, gate: f64, ms: f64, gdb: f64,
}
impl Leveler {
    pub fn new(sr: f64) -> Leveler {
        Leveler {
            target_db: -20.0, max_up: 9.0, max_down: -6.0, cm: coef(200.0, sr), ca: coef(300.0, sr), cr: coef(1500.0, sr),
            gate: 10f64.powf(-45.0 / 20.0), ms: 0.0, gdb: 0.0,
        }
    }
}
impl Stage for Leveler {
    fn process(&mut self, buf: &mut [f64]) {
        for v in buf.iter_mut() {
            self.ms = self.cm * self.ms + (1.0 - self.cm) * *v * *v;
            let rms = self.ms.sqrt();
            if rms > self.gate {
                let want = self.max_up.min(self.max_down.max(self.target_db - 20.0 * rms.log10()));
                let c = if want < self.gdb { self.ca } else { self.cr };
                self.gdb = c * self.gdb + (1.0 - c) * want;
            } else {
                // pause / noise floor: relax toward unity instead of keeping the last boost on the noise
                self.gdb *= self.cr;
            }
            *v *= 10f64.powf(self.gdb / 20.0);
        }
    }
}
