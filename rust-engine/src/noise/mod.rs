use crate::filters::{fft::Fft, Biquad, Kind};
use std::collections::VecDeque;
use std::f64::consts::PI;

pub const N: usize = 1024;
pub const H: usize = 512;
pub const K: usize = 513;
const EPS: f64 = 1e-12;

#[derive(Clone, Copy, Debug)]
pub struct NoiseConfig {
    pub strength: f32,
    pub ambient: bool,
    pub wind: bool,
    pub vibration: bool,
    pub impact: bool,
    pub fan: bool,
    pub background: bool,
    pub speech: bool,
    pub multi_stage: bool,
}

impl Default for NoiseConfig {
    fn default() -> Self {
        NoiseConfig { strength: 0.6, ambient: true, wind: true, vibration: true, impact: true, fan: true, background: true, speech: true, multi_stage: true }
    }
}

/// STFT noise reduction (1024 / hop 512, sqrt-Hann). Latency 1024 samples. Mono.
pub struct NoiseSuppressor {
    c: NoiseConfig,
    fft: Fft,
    win: Vec<f64>,
    hp: Biquad,
    s: f64,
    bypass: bool,
    in_buf: Vec<f64>,
    in_count: usize,
    acc: Vec<f64>,
    q: VecDeque<f64>,
    re: Vec<f64>,
    im: Vec<f64>,
    p: Vec<f64>,
    smooth: Vec<f64>,
    noise: Vec<f64>,
    cprev: Vec<f64>,
    gprev: Vec<f64>,
    g: Vec<f64>,
    gs: Vec<f64>,
    inited: bool,
    frames: u32,
    hold: i32,
    pavg: f64,
    duck: i32,
}

impl NoiseSuppressor {
    pub fn new(c: NoiseConfig, sample_rate: f64) -> NoiseSuppressor {
        let s = (c.strength as f64).clamp(0.0, 1.0);
        let win = (0..N).map(|i| (0.5 - 0.5 * (2.0 * PI * (i as f64 + 0.5) / N as f64).cos()).sqrt()).collect();
        let mut q = VecDeque::with_capacity(4 * N);
        for _ in 0..N {
            q.push_back(0.0);
        }
        NoiseSuppressor {
            c,
            fft: Fft::new(N),
            win,
            hp: Biquad::design(Kind::HighPass, 80.0, 0.7071, 0.0, sample_rate),
            s,
            bypass: s < 0.01,
            in_buf: vec![0.0; N],
            in_count: 0,
            acc: vec![0.0; N],
            q,
            re: vec![0.0; N],
            im: vec![0.0; N],
            p: vec![0.0; K],
            smooth: vec![0.0; K],
            noise: vec![0.0; K],
            cprev: vec![0.0; K],
            gprev: vec![1.0; K],
            g: vec![0.0; K],
            gs: vec![0.0; K],
            inited: false,
            frames: 0,
            hold: 0,
            pavg: 1e-9,
            duck: 0,
        }
    }

    pub fn process(&mut self, buf: &mut [f64]) {
        if self.bypass {
            return;
        }
        for v in buf.iter_mut() {
            let y = if self.c.multi_stage && self.c.vibration { self.hp.process(*v) } else { *v };
            self.in_buf[self.in_count] = y;
            self.in_count += 1;
            if self.in_count == N {
                self.frame();
                self.in_buf.copy_within(H..N, 0);
                self.in_count = H;
            }
            *v = self.q.pop_front().unwrap_or(0.0);
        }
    }

    fn frame(&mut self) {
        let c = self.c;
        let s = self.s;
        for i in 0..N {
            self.re[i] = self.win[i] * self.in_buf[i];
            self.im[i] = 0.0;
        }
        self.fft.transform(&mut self.re, &mut self.im, false);
        for k in 0..K {
            self.p[k] = self.re[k] * self.re[k] + self.im[k] * self.im[k] + EPS;
        }
        if !self.inited {
            for k in 0..K {
                self.smooth[k] = self.p[k];
                self.noise[k] = self.p[k];
            }
            self.inited = true;
        }
        for k in 0..K {
            self.smooth[k] = 0.7 * self.smooth[k] + 0.3 * self.p[k];
        }
        let (mut sum_s, mut sum_n) = (0.0, 0.0);
        for k in 7..79 {
            sum_s += self.smooth[k];
            sum_n += self.noise[k];
        }
        let learning = self.frames < 20;
        let speech_now = (sum_s / (1.2 * sum_n + EPS) > 4.0) && !learning;
        if speech_now {
            self.hold = 12;
        } else if self.hold > 0 {
            self.hold -= 1;
        }
        let in_speech = self.hold > 0;
        for k in 0..K {
            let d = self.smooth[k] - self.noise[k];
            self.noise[k] = if learning {
                self.noise[k] + 0.4 * d
            } else if d < 0.0 {
                self.noise[k] + 0.2 * d
            } else if in_speech {
                self.noise[k] * 1.0004
            } else {
                self.noise[k] + 0.03 * d
            };
        }
        self.frames += 1;

        let beta = (0.6 + 1.8 * s) * if c.ambient { 1.0 } else { 0.5 };
        let mut gmin = 10f64.powf(-(8.0 + 27.0 * s) / 20.0);
        if c.speech && in_speech {
            gmin = gmin.max(gmin.sqrt().min(0.35));
        }
        for k in 0..K {
            let nz = 1.2 * self.noise[k] + EPS;
            let mut betak = beta;
            if c.fan {
                let mut sum = 0.0;
                let lo = k.saturating_sub(6);
                let hi = (k + 6).min(K - 1);
                for j in lo..=hi {
                    sum += self.noise[j];
                }
                if self.noise[k] > 2.5 * (sum / 13.0) {
                    betak *= 1.6;
                }
            }
            let gamma = self.p[k] / nz;
            let xi = 0.92 * self.cprev[k] / nz + 0.08 * (gamma - 1.0).max(0.0);
            self.g[k] = (xi / (xi + betak)).max(gmin);
        }
        for k in 0..K {
            let a = self.g[k.saturating_sub(1)];
            let b = self.g[(k + 1).min(K - 1)];
            self.gs[k] = 0.25 * a + 0.5 * self.g[k] + 0.25 * b;
        }
        if c.background && !in_speech {
            for k in 0..K {
                self.gs[k] *= 0.5;
            }
        }
        if c.multi_stage && c.wind {
            let mut lf = 0.0;
            let mut mid = EPS;
            for k in 1..=6 {
                lf += self.p[k];
            }
            for k in 7..=70 {
                mid += self.p[k];
            }
            if lf > 8.0 * mid {
                let wg = (6.0 * mid / lf).clamp(0.03, 1.0).sqrt();
                for k in 0..=9 {
                    let t = if k >= 9 { 1.0 } else { k as f64 / 9.0 };
                    self.gs[k] *= wg + (1.0 - wg) * t;
                }
            }
        }
        if c.multi_stage && c.impact {
            let (mut log_sum, mut sum) = (0.0, 0.0);
            for k in 5..150 {
                log_sum += self.p[k].ln();
                sum += self.p[k];
            }
            let flat = (log_sum / 145.0).exp() / (sum / 145.0);
            let mut pb = 0.0;
            for k in 2..100 {
                pb += self.p[k];
            }
            if pb > 10.0 * self.pavg && flat > 0.25 && self.frames > 20 {
                self.duck = 3;
            }
            if self.duck == 0 {
                self.pavg = 0.98 * self.pavg + 0.02 * pb;
            }
            if self.duck > 0 {
                for k in 0..K {
                    self.gs[k] *= 0.2;
                }
                self.duck -= 1;
            }
        }
        for k in 0..K {
            if self.gs[k] < self.gprev[k] {
                self.gs[k] = 0.6 * self.gprev[k] + 0.4 * self.gs[k];
            }
            self.gprev[k] = self.gs[k];
            self.cprev[k] = self.gs[k] * self.gs[k] * self.p[k];
        }
        for k in 0..K {
            self.re[k] *= self.gs[k];
            self.im[k] *= self.gs[k];
            if k >= 1 && k < N / 2 {
                self.re[N - k] *= self.gs[k];
                self.im[N - k] *= self.gs[k];
            }
        }
        self.fft.transform(&mut self.re, &mut self.im, true);
        for i in 0..N {
            self.acc[i] += self.re[i] * self.win[i];
        }
        for i in 0..H {
            self.q.push_back(self.acc[i]);
        }
        self.acc.copy_within(H..N, 0);
        for i in H..N {
            self.acc[i] = 0.0;
        }
    }
}
