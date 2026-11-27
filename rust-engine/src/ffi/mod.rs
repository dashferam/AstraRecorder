//! C ABI for the voice engine (to be called from a JNI shim in v4).
use crate::enhancement::studio::{StudioChain, StudioConfig};
use crate::noise::{NoiseConfig, NoiseSuppressor};

#[repr(C)]
pub struct AstraVoiceConfig {
    pub sample_rate: u32,
    pub noise_enabled: u8,
    pub noise_strength: f32,
    /// bits: 1 ambient, 2 wind, 4 vibration, 8 impact, 16 fan, 32 background, 64 speech, 128 multi-stage
    pub noise_flags: u32,
    pub studio_enabled: u8,
    /// 0 natural, 1 clear, 2 studio, 3 ultra
    pub preset: u32,
    /// bits: 1 ai, 2 boost, 4 eq, 8 comp, 16 limiter, 32 de-esser, 64 gate, 128 wind
    pub studio_flags: u32,
    pub boost_amount: f32,
    pub warmth_db: f32,
    pub presence_db: f32,
    pub air_db: f32,
    pub comp_amount: f32,
    pub de_ess_amount: f32,
    pub ceiling_db: f32,
    pub gate_thr_db: f32,
}

pub struct VoiceEngine {
    ns: Option<NoiseSuppressor>,
    st: Option<StudioChain>,
    work: Vec<f64>,
}

impl VoiceEngine {
    pub fn new(c: &AstraVoiceConfig) -> VoiceEngine {
        let sr = if c.sample_rate == 0 { 44100.0 } else { c.sample_rate as f64 };
        let f = c.noise_flags;
        let ns = if c.noise_enabled != 0 {
            Some(NoiseSuppressor::new(
                NoiseConfig {
                    strength: c.noise_strength, ambient: f & 1 != 0, wind: f & 2 != 0, vibration: f & 4 != 0, impact: f & 8 != 0,
                    fan: f & 16 != 0, background: f & 32 != 0, speech: f & 64 != 0, multi_stage: f & 128 != 0,
                },
                sr,
            ))
        } else {
            None
        };
        let g = c.studio_flags;
        let st = if c.studio_enabled != 0 {
            Some(StudioChain::new(
                StudioConfig {
                    preset: c.preset, ai: g & 1 != 0, boost: g & 2 != 0, boost_amount: c.boost_amount, eq: g & 4 != 0,
                    comp: g & 8 != 0, limiter: g & 16 != 0, de_esser: g & 32 != 0, gate: g & 64 != 0, wind: g & 128 != 0,
                    warmth_db: c.warmth_db, presence_db: c.presence_db, air_db: c.air_db, comp_amount: c.comp_amount,
                    de_ess_amount: c.de_ess_amount, ceiling_db: c.ceiling_db, gate_thr_db: c.gate_thr_db,
                },
                sr,
            ))
        } else {
            None
        };
        VoiceEngine { ns, st, work: Vec::new() }
    }

    pub fn process_i16(&mut self, samples: &mut [i16]) {
        if self.ns.is_none() && self.st.is_none() {
            return;
        }
        self.work.clear();
        self.work.extend(samples.iter().map(|&s| s as f64 / 32768.0));
        if let Some(n) = self.ns.as_mut() { n.process(&mut self.work); }
        if let Some(s) = self.st.as_mut() { s.process(&mut self.work); }
        for (o, &v) in samples.iter_mut().zip(self.work.iter()) {
            *o = (v * 32768.0).round().clamp(-32768.0, 32767.0) as i16;
        }
    }
}

#[no_mangle]
pub unsafe extern "C" fn astra_voice_create(cfg: *const AstraVoiceConfig) -> *mut VoiceEngine {
    if cfg.is_null() {
        return std::ptr::null_mut();
    }
    Box::into_raw(Box::new(VoiceEngine::new(&*cfg)))
}

#[no_mangle]
pub unsafe extern "C" fn astra_voice_process_i16(h: *mut VoiceEngine, samples: *mut i16, len: usize) {
    if h.is_null() || samples.is_null() {
        return;
    }
    (*h).process_i16(std::slice::from_raw_parts_mut(samples, len));
}

#[no_mangle]
pub unsafe extern "C" fn astra_voice_destroy(h: *mut VoiceEngine) {
    if !h.is_null() {
        drop(Box::from_raw(h));
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::enhancement::dynamics::{Limiter, NoiseGate, Stage};
    use crate::filters::fft::Fft;
    use std::f64::consts::PI;

    struct Lcg(u64);
    impl Lcg {
        fn next(&mut self) -> f64 {
            self.0 = self.0.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
            ((self.0 >> 11) as f64 / (1u64 << 53) as f64) * 2.0 - 1.0
        }
    }
    fn rms(x: &[f64]) -> f64 {
        (x.iter().map(|v| v * v).sum::<f64>() / x.len() as f64).sqrt()
    }

    #[test]
    fn fft_round_trip() {
        let f = Fft::new(64);
        let orig: Vec<f64> = (0..64).map(|i| (i as f64 * 0.3).sin()).collect();
        let mut re = orig.clone();
        let mut im = vec![0.0; 64];
        f.transform(&mut re, &mut im, false);
        f.transform(&mut re, &mut im, true);
        for i in 0..64 {
            assert!((re[i] - orig[i]).abs() < 1e-9);
        }
    }

    #[test]
    fn limiter_respects_ceiling() {
        let mut l = Limiter::new(-1.0, 1.5, 60.0, 44100.0);
        let mut x: Vec<f64> = (0..44100).map(|i| 3.0 * (2.0 * PI * 220.0 * i as f64 / 44100.0).sin()).collect();
        l.process(&mut x);
        let ceil = 10f64.powf(-1.0 / 20.0);
        assert!(x.iter().all(|v| v.abs() <= ceil + 1e-9));
    }

    #[test]
    fn gate_attenuates_quiet_noise() {
        let mut r = Lcg(1);
        let mut x: Vec<f64> = (0..44100).map(|_| r.next() * 0.002).collect();
        NoiseGate::new(-50.0, -30.0, 44100.0).process(&mut x);
        assert!(rms(&x[4000..40000]) < 0.0005);
    }

    #[test]
    fn noise_suppressor_reduces_stationary_noise() {
        let mut r = Lcg(7);
        let mut x: Vec<f64> = (0..44100 * 4).map(|_| r.next() * 0.05).collect();
        let before = rms(&x[88200..]);
        let mut ns = NoiseSuppressor::new(NoiseConfig { strength: 0.7, ..NoiseConfig::default() }, 44100.0);
        for chunk in x.chunks_mut(1024) {
            ns.process(chunk);
        }
        assert!(x.iter().all(|v| v.is_finite()));
        assert!(20.0 * (before / rms(&x[88200..])).log10() > 10.0);
    }

    #[test]
    fn engine_output_is_bounded() {
        let cfg = AstraVoiceConfig {
            sample_rate: 44100, noise_enabled: 1, noise_strength: 0.6, noise_flags: 255, studio_enabled: 1, preset: 3,
            studio_flags: 255, boost_amount: 1.0, warmth_db: 0.0, presence_db: 0.0, air_db: 0.0, comp_amount: 1.0,
            de_ess_amount: 1.0, ceiling_db: -1.0, gate_thr_db: -55.0,
        };
        let mut e = VoiceEngine::new(&cfg);
        let mut s: Vec<i16> = (0..44100).map(|i| (30000.0 * (2.0 * PI * 200.0 * i as f64 / 44100.0).sin()) as i16).collect();
        for c in s.chunks_mut(1024) {
            e.process_i16(c);
        }
        assert!(s.iter().all(|&v| (v as i32).abs() <= 29400));
    }
}
