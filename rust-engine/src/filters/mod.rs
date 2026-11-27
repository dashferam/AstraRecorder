pub mod fft;

use std::f64::consts::PI;

#[derive(Clone, Copy, Debug)]
pub enum Kind {
    HighPass,
    LowPass,
    BandPass,
    Peak,
    LowShelf,
    HighShelf,
}

/// RBJ biquad (transposed direct form II).
pub struct Biquad {
    b0: f64,
    b1: f64,
    b2: f64,
    a1: f64,
    a2: f64,
    z1: f64,
    z2: f64,
}

impl Biquad {
    pub fn design(kind: Kind, f0: f64, q: f64, gain_db: f64, sr: f64) -> Biquad {
        let w0 = 2.0 * PI * f0 / sr;
        let cw = w0.cos();
        let sw = w0.sin();
        let al = sw / (2.0 * q);
        let a = 10f64.powf(gain_db / 40.0);
        let sq = 2.0 * a.sqrt() * (sw * 0.70710678);
        let (b, c): ([f64; 3], [f64; 3]) = match kind {
            Kind::HighPass => ([(1.0 + cw) / 2.0, -(1.0 + cw), (1.0 + cw) / 2.0], [1.0 + al, -2.0 * cw, 1.0 - al]),
            Kind::LowPass => ([(1.0 - cw) / 2.0, 1.0 - cw, (1.0 - cw) / 2.0], [1.0 + al, -2.0 * cw, 1.0 - al]),
            Kind::BandPass => ([al, 0.0, -al], [1.0 + al, -2.0 * cw, 1.0 - al]),
            Kind::Peak => ([1.0 + al * a, -2.0 * cw, 1.0 - al * a], [1.0 + al / a, -2.0 * cw, 1.0 - al / a]),
            Kind::LowShelf => (
                [
                    a * ((a + 1.0) - (a - 1.0) * cw + sq),
                    2.0 * a * ((a - 1.0) - (a + 1.0) * cw),
                    a * ((a + 1.0) - (a - 1.0) * cw - sq),
                ],
                [
                    (a + 1.0) + (a - 1.0) * cw + sq,
                    -2.0 * ((a - 1.0) + (a + 1.0) * cw),
                    (a + 1.0) + (a - 1.0) * cw - sq,
                ],
            ),
            Kind::HighShelf => (
                [
                    a * ((a + 1.0) + (a - 1.0) * cw + sq),
                    -2.0 * a * ((a - 1.0) + (a + 1.0) * cw),
                    a * ((a + 1.0) + (a - 1.0) * cw - sq),
                ],
                [
                    (a + 1.0) - (a - 1.0) * cw + sq,
                    2.0 * ((a - 1.0) - (a + 1.0) * cw),
                    (a + 1.0) - (a - 1.0) * cw - sq,
                ],
            ),
        };
        Biquad { b0: b[0] / c[0], b1: b[1] / c[0], b2: b[2] / c[0], a1: c[1] / c[0], a2: c[2] / c[0], z1: 0.0, z2: 0.0 }
    }

    #[inline]
    pub fn process(&mut self, x: f64) -> f64 {
        let y = self.b0 * x + self.z1;
        self.z1 = self.b1 * x - self.a1 * y + self.z2;
        self.z2 = self.b2 * x - self.a2 * y;
        y
    }

    pub fn process_buf(&mut self, buf: &mut [f64]) {
        for v in buf.iter_mut() {
            *v = self.process(*v);
        }
    }
}
