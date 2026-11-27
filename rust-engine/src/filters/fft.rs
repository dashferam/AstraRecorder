use std::f64::consts::PI;

/// In-place radix-2 complex FFT. The inverse transform is scaled by 1/n.
pub struct Fft {
    n: usize,
    cos_t: Vec<f64>,
    sin_t: Vec<f64>,
    rev: Vec<usize>,
}

impl Fft {
    pub fn new(n: usize) -> Fft {
        assert!(n >= 2 && n.is_power_of_two());
        let cos_t = (0..n / 2).map(|i| (2.0 * PI * i as f64 / n as f64).cos()).collect();
        let sin_t = (0..n / 2).map(|i| (2.0 * PI * i as f64 / n as f64).sin()).collect();
        let bits = n.trailing_zeros();
        let rev = (0..n).map(|i| i.reverse_bits() >> (usize::BITS - bits)).collect();
        Fft { n, cos_t, sin_t, rev }
    }

    pub fn transform(&self, re: &mut [f64], im: &mut [f64], inverse: bool) {
        let n = self.n;
        for i in 0..n {
            let j = self.rev[i];
            if j > i {
                re.swap(i, j);
                im.swap(i, j);
            }
        }
        let mut size = 2;
        while size <= n {
            let half = size / 2;
            let step = n / size;
            let mut start = 0;
            while start < n {
                let mut k = 0;
                for j in start..start + half {
                    let wr = self.cos_t[k];
                    let wi = if inverse { self.sin_t[k] } else { -self.sin_t[k] };
                    let xr = re[j + half] * wr - im[j + half] * wi;
                    let xi = re[j + half] * wi + im[j + half] * wr;
                    re[j + half] = re[j] - xr;
                    im[j + half] = im[j] - xi;
                    re[j] += xr;
                    im[j] += xi;
                    k += step;
                }
                start += size;
            }
            size *= 2;
        }
        if inverse {
            for i in 0..n {
                re[i] /= n as f64;
                im[i] /= n as f64;
            }
        }
    }
}
