use super::dynamics::*;
use crate::filters::{Biquad, Kind};

#[derive(Clone, Copy)]
pub struct Preset {
    pub hpf: f64, pub low_shelf: f64, pub mud: f64, pub presence: f64, pub air: f64,
    pub comp_thr: f64, pub ratio: f64, pub makeup: f64, pub de_ess: f64, pub gate_thr: f64, pub extra_gain: f64,
}

/// 0 natural, 1 clear, 2 studio, 3 ultra
pub fn preset(index: u32) -> Preset {
    match index {
        1 => Preset { hpf: 90.0, low_shelf: -0.5, mud: -2.0, presence: 3.0, air: 2.5, comp_thr: -22.0, ratio: 3.0, makeup: 3.0, de_ess: -28.0, gate_thr: -52.0, extra_gain: 0.0 },
        2 => Preset { hpf: 80.0, low_shelf: 2.0, mud: -2.0, presence: 2.5, air: 3.0, comp_thr: -24.0, ratio: 3.5, makeup: 4.0, de_ess: -30.0, gate_thr: -52.0, extra_gain: 1.0 },
        3 => Preset { hpf: 85.0, low_shelf: 3.0, mud: -3.0, presence: 4.0, air: 4.0, comp_thr: -26.0, ratio: 4.5, makeup: 5.0, de_ess: -32.0, gate_thr: -50.0, extra_gain: 3.0 },
        _ => Preset { hpf: 70.0, low_shelf: 1.0, mud: -0.5, presence: 1.0, air: 1.5, comp_thr: -20.0, ratio: 2.0, makeup: 2.0, de_ess: -30.0, gate_thr: -55.0, extra_gain: 0.0 },
    }
}

#[derive(Clone, Copy)]
pub struct StudioConfig {
    pub preset: u32, pub ai: bool, pub boost: bool, pub boost_amount: f32, pub eq: bool, pub comp: bool,
    pub limiter: bool, pub de_esser: bool, pub gate: bool, pub wind: bool,
    pub warmth_db: f32, pub presence_db: f32, pub air_db: f32, pub comp_amount: f32, pub de_ess_amount: f32,
    pub ceiling_db: f32, pub gate_thr_db: f32,
}

impl Default for StudioConfig {
    fn default() -> Self {
        StudioConfig {
            preset: 0, ai: true, boost: false, boost_amount: 0.3, eq: true, comp: true, limiter: true, de_esser: true,
            gate: false, wind: true, warmth_db: 0.0, presence_db: 0.0, air_db: 0.0, comp_amount: 1.0, de_ess_amount: 1.0,
            ceiling_db: -1.0, gate_thr_db: -55.0,
        }
    }
}

/// wind HPF -> HPF -> gate -> EQ -> de-esser -> leveler -> compressor -> boost -> limiter. Mono.
pub struct StudioChain {
    stages: Vec<Box<dyn Stage + Send>>,
    gain: f64,
    limiter: Option<Limiter>,
    ceil: f64,
}

impl StudioChain {
    pub fn new(c: StudioConfig, sr: f64) -> StudioChain {
        let p = preset(c.preset);
        let mut stages: Vec<Box<dyn Stage + Send>> = Vec::new();
        if c.wind { stages.push(Box::new(BiquadStage(Biquad::design(Kind::HighPass, 100.0, 0.7071, 0.0, sr)))); }
        if c.eq { stages.push(Box::new(BiquadStage(Biquad::design(Kind::HighPass, p.hpf, 0.7071, 0.0, sr)))); }
        if c.gate { stages.push(Box::new(NoiseGate::new(c.gate_thr_db as f64, -30.0, sr))); }
        if c.eq {
            stages.push(Box::new(BiquadStage(Biquad::design(Kind::LowShelf, 120.0, 0.7, p.low_shelf + c.warmth_db as f64, sr))));
            stages.push(Box::new(BiquadStage(Biquad::design(Kind::Peak, 300.0, 1.0, p.mud, sr))));
            stages.push(Box::new(BiquadStage(Biquad::design(Kind::Peak, 3300.0, 0.9, p.presence + c.presence_db as f64, sr))));
            stages.push(Box::new(BiquadStage(Biquad::design(Kind::HighShelf, 10500.0, 0.7, p.air + c.air_db as f64, sr))));
        }
        if c.de_esser { stages.push(Box::new(DeEsser::new(p.de_ess + (1.0 - c.de_ess_amount as f64) * 10.0, 4.0, 6500.0, sr))); }
        if c.ai { stages.push(Box::new(Leveler::new(sr))); }
        if c.comp {
            let amt = c.comp_amount as f64;
            stages.push(Box::new(Compressor::new(p.comp_thr, 1.0 + (p.ratio - 1.0) * amt, 10.0, 120.0, 6.0, p.makeup * amt, sr)));
        }
        let boost_db = if c.boost { c.boost_amount as f64 * 9.0 } else { 0.0 };
        let gain = 10f64.powf((boost_db + p.extra_gain) / 20.0);
        let limiter = if c.limiter { Some(Limiter::new(c.ceiling_db as f64, 1.5, 60.0, sr)) } else { None };
        let ceil = limiter.as_ref().map(|l| l.ceiling()).unwrap_or(0.98);
        StudioChain { stages, gain, limiter, ceil }
    }

    pub fn process(&mut self, buf: &mut [f64]) {
        for s in self.stages.iter_mut() {
            s.process(buf);
        }
        for v in buf.iter_mut() {
            *v *= self.gain;
        }
        match self.limiter.as_mut() {
            Some(l) => l.process(buf),
            None => {
                for v in buf.iter_mut() {
                    *v = v.clamp(-self.ceil, self.ceil);
                }
            }
        }
    }
}
