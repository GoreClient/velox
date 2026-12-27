//! 4x4 matrices, column by column like OpenGL.
pub type Mat = [f32; 16];
pub const ONE: Mat = [1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 1.];

#[inline]
pub fn mul(a: &Mat, b: &Mat) -> Mat {
    use core::arch::x86_64::*;
    unsafe {
        let mut r = [0f32; 16];
        let p = a.as_ptr();
        let (a0, a1, a2, a3) = (_mm_loadu_ps(p), _mm_loadu_ps(p.add(4)), _mm_loadu_ps(p.add(8)), _mm_loadu_ps(p.add(12)));
        for i in 0..4 {
            let q = b.as_ptr().add(i * 4);
            let v = _mm_add_ps(
                _mm_add_ps(_mm_mul_ps(a0, _mm_set1_ps(*q)), _mm_mul_ps(a1, _mm_set1_ps(*q.add(1)))),
                _mm_add_ps(_mm_mul_ps(a2, _mm_set1_ps(*q.add(2))), _mm_mul_ps(a3, _mm_set1_ps(*q.add(3)))),
            );
            _mm_storeu_ps(r.as_mut_ptr().add(i * 4), v);
        }
        r
    }
}
#[inline]
pub fn translate(m: &mut Mat, x: f32, y: f32, z: f32) {
    for i in 0..4 {
        m[12 + i] += m[i] * x + m[4 + i] * y + m[8 + i] * z;
    }
}
#[inline]
pub fn scale(m: &mut Mat, x: f32, y: f32, z: f32) {
    for i in 0..4 {
        m[i] *= x;
        m[4 + i] *= y;
        m[8 + i] *= z;
    }
}
pub fn rotation(angle: f32, x: f32, y: f32, z: f32) -> Mat {
    let (s, c) = (angle as f64).to_radians().sin_cos();
    let (s, c) = (s as f32, c as f32);
    let l = (x * x + y * y + z * z).sqrt();
    if l == 0.0 {
        return ONE;
    }
    let (x, y, z, t) = (x / l, y / l, z / l, 1.0 - c);
    [x * x * t + c, y * x * t + z * s, x * z * t - y * s, 0., x * y * t - z * s, y * y * t + c, y * z * t + x * s, 0., x * z * t + y * s, y * z * t - x * s, z * z * t + c, 0., 0., 0., 0., 1.]
}
pub fn ortho(l: f64, r: f64, b: f64, t: f64, n: f64, f: f64) -> Mat {
    [(2. / (r - l)) as f32, 0., 0., 0., 0., (2. / (t - b)) as f32, 0., 0., 0., 0., (-2. / (f - n)) as f32, 0., (-(r + l) / (r - l)) as f32, (-(t + b) / (t - b)) as f32, (-(f + n) / (f - n)) as f32, 1.]
}
pub fn frustum(l: f64, r: f64, b: f64, t: f64, n: f64, f: f64) -> Mat {
    [(2. * n / (r - l)) as f32, 0., 0., 0., 0., (2. * n / (t - b)) as f32, 0., 0., ((r + l) / (r - l)) as f32, ((t + b) / (t - b)) as f32, (-(f + n) / (f - n)) as f32, -1., 0., 0., (-2. * f * n / (f - n)) as f32, 0.]
}
pub fn apply(m: &Mat, v: [f32; 4]) -> [f32; 4] {
    core::array::from_fn(|i| m[i] * v[0] + m[4 + i] * v[1] + m[8 + i] * v[2] + m[12 + i] * v[3])
}
/// Which way round things come out: below zero as with OpenGL's usual cameras, above when the picture is mirrored.
pub fn determinant(m: &Mat) -> f64 {
    let a: [f64; 16] = m.map(|x| x as f64);
    let s = |i: usize, j: usize, k: usize, l: usize| a[i] * a[j] - a[k] * a[l];
    let (b0, b1, b2, b3, b4, b5) = (s(0, 5, 1, 4), s(0, 6, 2, 4), s(0, 7, 3, 4), s(1, 6, 2, 5), s(1, 7, 3, 5), s(2, 7, 3, 6));
    let (b6, b7, b8, b9, b10, b11) = (s(8, 13, 9, 12), s(8, 14, 10, 12), s(8, 15, 11, 12), s(9, 14, 10, 13), s(9, 15, 11, 13), s(10, 15, 11, 14));
    b0 * b11 - b1 * b10 + b2 * b9 + b3 * b8 - b4 * b7 + b5 * b6
}
/// Inverse; the matrix itself when it has none.
pub fn invert(m: &Mat) -> Mat {
    let a: [f64; 16] = m.map(|x| x as f64);
    let s = |i: usize, j: usize, k: usize, l: usize| a[i] * a[j] - a[k] * a[l];
    let (b0, b1, b2, b3, b4, b5) = (s(0, 5, 1, 4), s(0, 6, 2, 4), s(0, 7, 3, 4), s(1, 6, 2, 5), s(1, 7, 3, 5), s(2, 7, 3, 6));
    let (b6, b7, b8, b9, b10, b11) = (s(8, 13, 9, 12), s(8, 14, 10, 12), s(8, 15, 11, 12), s(9, 14, 10, 13), s(9, 15, 11, 13), s(10, 15, 11, 14));
    let d = b0 * b11 - b1 * b10 + b2 * b9 + b3 * b8 - b4 * b7 + b5 * b6;
    if d == 0.0 {
        return *m;
    }
    [
        a[5] * b11 - a[6] * b10 + a[7] * b9,
        a[2] * b10 - a[1] * b11 - a[3] * b9,
        a[13] * b5 - a[14] * b4 + a[15] * b3,
        a[10] * b4 - a[9] * b5 - a[11] * b3,
        a[6] * b8 - a[4] * b11 - a[7] * b7,
        a[0] * b11 - a[2] * b8 + a[3] * b7,
        a[14] * b2 - a[12] * b5 - a[15] * b1,
        a[8] * b5 - a[10] * b2 + a[11] * b1,
        a[4] * b10 - a[5] * b8 + a[7] * b6,
        a[1] * b8 - a[0] * b10 - a[3] * b6,
        a[12] * b4 - a[13] * b2 + a[15] * b0,
        a[9] * b2 - a[8] * b4 - a[11] * b0,
        a[5] * b7 - a[4] * b9 - a[6] * b6,
        a[0] * b9 - a[1] * b7 + a[2] * b6,
        a[13] * b1 - a[12] * b3 - a[14] * b0,
        a[8] * b3 - a[9] * b1 + a[10] * b0,
    ]
    .map(|x| (x / d) as f32)
}
pub fn half(f: f32) -> u16 {
    let b = f.to_bits();
    let s = (b >> 16 & 0x8000) as u16;
    let e = (b >> 23 & 255) as i32 - 112;
    if e <= 0 {
        return s;
    }
    if e >= 31 {
        return s | 0x7bff;
    }
    let m = b & 0x7fffff;
    let r = ((e as u32) << 10 | m >> 13) + (m >> 12 & 1);
    s | r as u16
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn inverse_and_product() {
        let mut m = rotation(33.0, 1.0, 2.0, -0.5);
        translate(&mut m, 3.0, -7.0, 11.0);
        scale(&mut m, 2.0, 0.5, 1.5);
        let i = mul(&m, &invert(&m));
        for k in 0..16 {
            assert!((i[k] - ONE[k]).abs() < 1e-4, "{i:?}");
        }
        assert_eq!(half(1.0), 0x3c00);
        assert_eq!(half(0.96875), 0x3bc0);
    }
}
