//! The OpenGL functions the game calls, by their C names. Each one only changes state in `gl` or draws from it.
use crate::draw::*;
use crate::frame::*;
use crate::gl::*;
use crate::log;
use crate::math::*;
use crate::textures::*;
use crate::vk::*;
use core::ffi::{c_char, c_void};

macro_rules! api {
    ($($name:ident ( $($a:ident : $t:ty),* $(,)? ) $(-> $r:ty)? $b:block)*) => {
        $(#[allow(non_snake_case, unused_variables, unused_unsafe)] pub unsafe extern "system" fn $name($($a: $t),*) $(-> $r)? { crate::guard(|| unsafe { $b }) })*
        pub const TABLE: &[(&str, *const ())] = &[$((stringify!($name), $name as *const ())),*];
    };
}
/// Inside `glNewList`: keep the call for later instead of doing it.
macro_rules! listed {
    ($g:ident, $call:expr) => {
        if let Some(b) = &mut $g.compiling {
            b.push(Op::Do(Box::new(move || unsafe { $call })));
            return;
        }
    };
    ($g:ident; $op:expr) => {
        if let Some(b) = &mut $g.compiling {
            b.push($op);
            return;
        }
    };
}
type P = *const c_void;
/// A picture given while a list is made, see `Gl::keep`.
type Kept = std::cell::RefCell<Option<(Option<Vec<u8>>, Store)>>;
type Q = *mut c_void;

fn capability(cap: u32) -> u32 {
    let unit = gl().st.unit.min(2) as u32;
    match cap {
        0xBC0 => ALPHA,
        0xBE2 => BLEND,
        0xB71 => DEPTH,
        0xB44 => CULL,
        0xB60 => FOG,
        0xB50 => LIGHTING,
        0x4000 => LIGHT0,
        0x4001 => LIGHT1,
        0xB57 => MATERIAL,
        0xBA1 => NORMALIZE,
        0x803A => RESCALE,
        0xC11 => SCISSOR,
        0xB90 => STENCIL,
        0x8037 => BIAS_FILL,
        0x2A02 => BIAS_LINE,
        0xBF2 => LOGIC,
        0xDE1 if gl().st.unit < 3 => TEX0 << unit,
        0xC60..=0xC63 if unit == 0 => GEN0 << (cap - 0xC60),
        0x864F => DEPTH_CLAMP,
        _ => 0,
    }
}
fn factor(f: u32) -> u8 {
    match f {
        1 => 1,
        0x300 => 2,
        0x301 => 3,
        0x302 => 6,
        0x303 => 7,
        0x304 => 8,
        0x305 => 9,
        0x306 => 4,
        0x307 => 5,
        0x308 => 14,
        0x8001..=0x8004 => (f - 0x8001 + 10) as u8,
        _ => 0,
    }
}
fn stencil_op(o: u32) -> u8 {
    match o {
        0 => 1,
        0x1E01 => 2,
        0x1E02 => 3,
        0x1E03 => 4,
        0x150A => 5,
        0x8507 => 6,
        0x8508 => 7,
        _ => 0,
    }
}
fn face(f: u32) -> u8 {
    match f {
        0x404 => 1,
        0x405 => 2,
        _ => 3,
    }
}
unsafe fn read<const N: usize>(p: *const f32) -> [f32; N] {
    core::array::from_fn(|i| unsafe { *p.add(i) })
}

/// Which parts of the state go with which `glPushAttrib` bit.
fn restore(now: &mut State, old: &State, mask: u32) {
    let has = |b: u32| mask & b != 0;
    let mut bits = 0;
    if has(1) {
        (now.color, now.normal, now.uv) = (old.color, old.normal, old.uv);
    }
    if has(4) {
        now.line = old.line;
    }
    if has(8) {
        (now.cull, now.clockwise, now.outline, now.bias) = (old.cull, old.clockwise, old.outline, old.bias);
        bits |= CULL | BIAS_FILL | BIAS_LINE;
    }
    if has(0x40) {
        (now.ambient, now.lights) = (old.ambient, old.lights);
        bits |= LIGHTING | LIGHT0 | LIGHT1 | MATERIAL;
    }
    if has(0x80) {
        (now.fog_mode, now.fog, now.fog_color, now.fog_radial) = (old.fog_mode, old.fog, old.fog_color, old.fog_radial);
        bits |= FOG;
    }
    if has(0x100) {
        (now.depth_func, now.depth_write, now.clear_depth) = (old.depth_func, old.depth_write, old.clear_depth);
        bits |= DEPTH;
    }
    if has(0x400) {
        (now.stencil, now.clear_stencil) = (old.stencil, old.clear_stencil);
        bits |= STENCIL;
    }
    if has(0x800) {
        (now.viewport, now.range) = (old.viewport, old.range);
    }
    if has(0x1000) {
        now.matrix_mode = old.matrix_mode;
        bits |= NORMALIZE | RESCALE;
    }
    if has(0x2000) {
        bits = !0;
    }
    if has(0x4000) {
        (now.alpha_func, now.alpha_ref, now.blend, now.blend_eq, now.logic, now.mask, now.clear) = (old.alpha_func, old.alpha_ref, old.blend, old.blend_eq, old.logic, old.mask, old.clear);
        bits |= ALPHA | BLEND | LOGIC;
    }
    if has(0x40000) {
        (now.unit, now.bound, now.env, now.gen_mode, now.gen_plane, now.gen_eye) = (old.unit, old.bound, old.env, old.gen_mode, old.gen_plane, old.gen_eye);
        bits |= TEX0 * 7 | GEN0 * 15;
    }
    if has(0x80000) {
        now.scissor = old.scissor;
        bits |= SCISSOR;
    }
    now.on = now.on & !bits | old.on & bits;
}

fn matrix(m: Mat) {
    let g = gl();
    let s = g.stack();
    s.top = mul(&s.top, &m);
}

unsafe fn tex_parameter(name: u32, v: i32, f: f32) {
    let g = gl();
    let serial = &mut g.dirty;
    *serial |= D_TEX;
    let t = g.bound();
    let p = &mut t.params;
    let old = *p;
    match name {
        0x2800 => p.mag = v as u16,
        0x2801 => p.min = v as u16,
        0x2802 => p.wrap_s = v as u16,
        0x2803 => p.wrap_t = v as u16,
        0x813A => p.min_lod = (f * 256.) as i32,
        0x813B => p.max_lod = (f * 256.) as i32,
        0x813C => p.base_level = v as u16,
        0x813D => p.max_level = v.clamp(0, 1000) as u16,
        0x8501 => p.bias = (f * 256.) as i32,
        0x84FE => p.aniso = f as u32,
        0x884C => p.compare = v == 0x884E,
        _ => {}
    }
    if *p != old {
        t.slot = None;
    }
}

unsafe fn tex_env(target: u32, name: u32, v: i32, f: f32) {
    let g = gl();
    if target == 0x8500 {
        return;
    }
    let u = &mut g.st.env[g.st.unit.min(2)];
    let source = |v: i32| match v {
        0x8576 => 1,
        0x8577 => 2,
        0x8578 => 3,
        0x84C0..=0x84C2 => (v - 0x84C0 + 4) as u8,
        _ => 0,
    };
    let combine = |v: i32| match v {
        0x1E01 => 0,
        0x2100 => 1,
        0x104 => 2,
        0x8574 => 3,
        0x8575 => 4,
        0x84E7 => 5,
        0x86AE | 0x86AF => 6,
        _ => 1,
    };
    let old = *u;
    match name {
        0x2200 => {
            u.mode = match v {
                0x1E01 => 1,
                0x2101 => 2,
                0xBE2 => 3,
                0x104 => 4,
                0x8570 => 5,
                _ => 0,
            }
        }
        0x8571 => u.rgb = combine(v),
        0x8572 => u.alpha = combine(v),
        0x8573 => u.scale[0] = f.log2().round().clamp(0., 2.) as u8,
        0xD1C => u.scale[1] = f.log2().round().clamp(0., 2.) as u8,
        0x8580..=0x8582 => u.src[name as usize - 0x8580] = source(v),
        0x8588..=0x858A => u.src[name as usize - 0x8588 + 3] = source(v),
        0x8590..=0x8592 => u.op[name as usize - 0x8590] = v.wrapping_sub(0x300) as u8 & 3,
        0x8598..=0x859A => u.op[name as usize - 0x8598 + 3] = v.wrapping_sub(0x302) as u8 & 1,
        _ => {}
    }
    u.plain = u.is_plain();
    if *u != old {
        g.dirty |= D_ENV | D_RECORD | D_PIPE;
    }
}

unsafe fn fog(name: u32, v: i32, f: f32) {
    let g = gl();
    let s = &mut g.st;
    let old = (s.fog_mode, s.fog, s.fog_radial);
    match name {
        0xB65 => {
            s.fog_mode = match v {
                0x2601 => 1,
                0x801 => 3,
                _ => 2,
            }
        }
        0xB62 => s.fog[2] = f,
        0xB63 => s.fog[0] = f,
        0xB64 => s.fog[1] = f,
        0x855A => s.fog_radial = v == 0x855B,
        _ => {}
    }
    if old != (s.fog_mode, s.fog, s.fog_radial) {
        g.dirty |= D_ENV | D_RECORD | D_PIPE;
    }
}

fn pointer(i: usize, size: i32, kind: u32, stride: i32, at: P) {
    let g = gl();
    let buffer = g.array_buffer;
    let on = g.arrays[i].on;
    g.arrays[i] = Pointer { on, size: size as u8, kind, stride: stride as u32, at: at as usize, buffer };
}
fn array(cap: u32) -> usize {
    match cap {
        0x8074 => 0,
        0x8076 => 1,
        0x8075 => 2,
        0x8078 if gl().client_unit < 3 => 3 + gl().client_unit,
        _ => 6,
    }
}
fn client(cap: u32, on: bool) {
    let i = array(cap);
    if i < 6 {
        gl().arrays[i].on = on;
    }
}

/// Numbers behind `glGet*`, as f64 so that both forms can use them.
fn get(name: u32, out: &mut [f64; 16]) -> usize {
    let g = gl();
    let s = &g.st;
    let c = capability(name);
    if c != 0 && !matches!(name, 0xDE1) {
        out[0] = (s.on & c != 0) as u8 as f64;
        return 1;
    }
    let mut put = |v: &[f64]| {
        out[..v.len()].copy_from_slice(v);
        v.len()
    };
    let area = |a: &Area| [a.x as f64, a.y as f64, a.w as f64, a.h as f64];
    let m = |m: &Mat| m.map(|x| x as f64);
    let unblend = |f: u8| match f {
        0 | 1 => f as f64,
        2 | 3 => (0x300 + f as u32 - 2) as f64,
        6..=9 => (0x302 + f as u32 - 6) as f64,
        4 | 5 => (0x306 + f as u32 - 4) as f64,
        _ => 0x308 as f64,
    };
    match name {
        0xBA2 => put(&area(&s.viewport)),
        0xC10 => put(&area(&s.scissor)),
        0xB70 => put(&s.range.map(|x| x as f64)),
        0xBA0 => put(&[[0x1700, 0x1701, 0x1702][s.matrix_mode as usize] as f64]),
        0xBA6 => put(&m(&g.mv.top)),
        0xBA7 => put(&m(&g.proj.top)),
        0xBA8 => put(&m(&g.tex[s.unit.min(2)].top)),
        0xBA3 => put(&[g.mv.under.len() as f64 + 1.]),
        0xBA4 => put(&[g.proj.under.len() as f64 + 1.]),
        0xBA5 => put(&[g.tex[s.unit.min(2)].under.len() as f64 + 1.]),
        0xD36 | 0xD37 | 0xD38 => put(&[32.]), // stack depths
        0xD35 | 0xD3B => put(&[16.]),
        0xB00 => put(&s.color.map(|x| x as f64)),
        0xB02 => put(&s.normal.map(|x| x as f64)),
        0xB03 => put(&s.uv[s.unit.min(2)].map(|x| x as f64)),
        0xB66 => put(&s.fog_color.map(|x| x as f64)),
        0xB65 => put(&[[0, 0x2601, 0x800, 0x801][s.fog_mode as usize] as f64]),
        0xB62 => put(&[s.fog[2] as f64]),
        0xB63 => put(&[s.fog[0] as f64]),
        0xB64 => put(&[s.fog[1] as f64]),
        0x855A => put(&[if s.fog_radial { 0x855B } else { 0x855C } as f64]),
        0xB21 => put(&[s.line as f64]),
        0xB46 => put(&[if s.clockwise { 0x900 } else { 0x901 } as f64]),
        0xB45 => put(&[[0x404, 0x404, 0x405, 0x408][s.cull as usize & 3] as f64]),
        0xB40 => put(&[if s.outline { 0x1B01 } else { 0x1B02 } as f64; 2]),
        0xB53 => put(&s.ambient.map(|x| x as f64)),
        0xB72 => put(&[s.depth_write as u8 as f64]),
        0xB73 => put(&[s.clear_depth as f64]),
        0xB74 => put(&[0x200 as f64 + s.depth_func as f64]),
        0xBC1 => put(&[0x200 as f64 + s.alpha_func as f64]),
        0xBC2 => put(&[s.alpha_ref as f64]),
        0xBE0 | 0x80C8 => put(&[unblend(s.blend[1])]),
        0xBE1 | 0x80C9 => put(&[unblend(s.blend[0])]),
        0x80CA => put(&[unblend(s.blend[3])]),
        0x80CB => put(&[unblend(s.blend[2])]),
        0x8009 | 0x883D => put(&[[0x8006, 0x800A, 0x800B, 0x8007, 0x8008][s.blend_eq[0] as usize % 5] as f64]),
        0xBF0 => put(&[0x1500 as f64 + s.logic as f64]),
        0xC22 => put(&s.clear.map(|x| x as f64)),
        0xC23 => put(&[s.mask & 1, s.mask >> 1 & 1, s.mask >> 2 & 1, s.mask >> 3 & 1].map(|x| x as f64)),
        0xB91 => put(&[s.clear_stencil as f64]),
        0xB92 => put(&[0x200 as f64 + s.stencil.func as f64]),
        0xB97 => put(&[s.stencil.reference as f64]),
        0xB93 => put(&[s.stencil.read as f64]),
        0xB98 => put(&[s.stencil.write as f64]),
        0x8038 => put(&[s.bias[0] as f64]),
        0x2A00 => put(&[s.bias[1] as f64]),
        0xB33 => put(&[g.compiling.as_ref().map_or(0., |b| b.id as f64)]),
        0xB32 => put(&[0.]),
        0x84E0 => put(&[0x84C0 as f64 + s.unit as f64]),
        0x84E1 => put(&[0x84C0 as f64 + g.client_unit as f64]),
        0x8069 => put(&[s.bound[s.unit] as f64]),
        0xDE1 => put(&[(s.unit < 3 && s.on & TEX0 << s.unit != 0) as u8 as f64]),
        0x8CA6 | 0x8CAA => put(&[g.fbo as f64]),
        0x8CA7 => put(&[0.]),
        0x8894 => put(&[g.array_buffer as f64]),
        0x8895 => put(&[g.index_buffer as f64]),
        0x85B5 => put(&[0.]),
        0x8B8D => put(&[g.program as f64]),
        0xD33 | 0x84E8 | 0x851C | 0x8073 => put(&[g.s.d.limits.max_size as f64]),
        0xD3A => put(&[g.s.d.limits.max_size as f64; 2]),
        0xBB0 => put(&[g.attrib.len() as f64]),
        0x88FF => put(&[0.]), // array textures are not offered
        0x84E2 => put(&[4.]),            // fixed-function units
        0x8872 | 0x8871 => put(&[16.]),  // texture units of shaders
        0x8B4C | 0x8B4D => put(&[16.]),
        0x8869 => put(&[8.]),            // vertex attributes
        0x8B49 | 0x8B4A => put(&[4096.]),
        0x8B4B => put(&[64.]),
        0x8CDF => put(&[1.]),            // colour attachments
        0x8824 => put(&[1.]),
        0x8D57 => put(&[0.]),
        0x84FF => put(&[g.s.d.limits.max_anisotropy as f64]),
        0x821B => put(&[VERSION.0 as f64]),
        0x821C => put(&[VERSION.1 as f64]),
        0x821D => put(&[EXTENSIONS.split(' ').count() as f64]),
        0x9126 => put(&[2.]),            // compatibility profile
        0x821E => put(&[0.]),
        0xD31 => put(&[8.]),
        0xD32 => put(&[6.]),
        0xD50 | 0xD52 | 0xD53 | 0xD54 | 0xD55 => put(&[8.]),
        0xD56 => put(&[24.]),
        0xD57 => put(&[8.]),
        0x80A8 | 0x80A9 => put(&[0.]),
        0xCF5 => put(&[g.unpack.align as f64]),
        0xCF2 => put(&[g.unpack.row as f64]),
        0xCF3 => put(&[g.unpack.skip_rows as f64]),
        0xCF4 => put(&[g.unpack.skip_pixels as f64]),
        0xD05 => put(&[g.pack.align as f64]),
        0xD02 => put(&[g.pack.row as f64]),
        0x846D | 0xB12 => put(&[1., 64.]),
        0x846E | 0xB22 => put(&g.s.d.limits.line_width.map(|x| x as f64)),
        0x8A34 => put(&[g.s.d.limits.uniform_align as f64]),
        // Video memory questions of NVIDIA and AMD extensions: not offered.
        _ => {
            once(&format!("glGet {name:#x}"));
            put(&[0.])
        }
    }
}

/// Logs a line the first time only.
pub fn once(text: &str) {
    static SEEN: std::sync::Mutex<Vec<String>> = std::sync::Mutex::new(vec![]);
    let mut s = SEEN.lock().unwrap_or_else(|e| e.into_inner());
    if s.len() < 500 && !s.iter().any(|x| x == text) {
        s.push(text.into());
        log(&format!("not supported: {text}"));
    }
}

const VERSION: (u32, u32) = (3, 3);
/// Only what is really there. The game and the mods choose their paths by these names.
pub const EXTENSIONS: &str = "GL_ARB_compatibility GL_ARB_multitexture GL_ARB_texture_env_combine GL_EXT_texture_env_combine GL_ARB_vertex_buffer_object GL_ARB_framebuffer_object GL_EXT_framebuffer_object GL_EXT_blend_func_separate GL_ARB_shader_objects GL_ARB_vertex_shader GL_ARB_fragment_shader GL_ARB_shading_language_100 GL_EXT_texture_filter_anisotropic GL_NV_fog_distance GL_ARB_vertex_array_object GL_ARB_draw_elements_base_vertex GL_ARB_sync GL_ARB_texture_non_power_of_two GL_ARB_copy_buffer GL_ARB_map_buffer_range GL_EXT_texture_edge_clamp GL_ARB_depth_texture GL_ARB_timer_query GL_ARB_occlusion_query GL_ARB_point_parameters GL_ARB_texture_mirrored_repeat GL_EXT_bgra GL_ARB_imaging";

static mut STRINGS: Vec<(u32, u32, std::ffi::CString)> = vec![];
unsafe fn string(name: u32, i: u32) -> *const c_char {
    unsafe {
        if let Some(s) = STRINGS.iter().find(|s| (s.0, s.1) == (name, i)) {
            return s.2.as_ptr();
        }
        let g = gl();
        let s = match name {
            0x1F00 => "Gore Vulkan".to_string(),
            0x1F01 => format!("{} (Vulkan)", g.s.d.name),
            0x1F02 => format!("{}.{}.0 Gore Vulkan", VERSION.0, VERSION.1),
            0x8B8C => "3.30 Gore Vulkan".to_string(),
            0x1F03 if i != !0 => EXTENSIONS.split(' ').nth(i as usize).unwrap_or("").to_string(),
            0x1F03 => EXTENSIONS.to_string(),
            _ => return core::ptr::null(),
        };
        STRINGS.push((name, i, std::ffi::CString::new(s).unwrap()));
        STRINGS.last().unwrap().2.as_ptr()
    }
}

fn names(n: i32, out: *mut u32) {
    let g = gl();
    for i in 0..n.max(0) as usize {
        unsafe { *out.add(i) = g.next };
        g.next += 1;
    }
}
fn buffer_at(target: u32) -> u32 {
    let g = gl();
    match target {
        0x8892 => g.array_buffer,
        0x8893 => g.index_buffer,
        t => g.other_buffers.iter().find(|x| x.0 == t).map_or(0, |x| x.1),
    }
}

/// A part of a buffer of `len` bytes; none when it is not inside.
fn part(at: isize, size: isize, len: usize) -> Option<core::ops::Range<usize>> {
    let (a, n) = (usize::try_from(at).ok()?, usize::try_from(size).ok()?);
    a.checked_add(n).filter(|&e| e <= len).map(|e| a..e)
}

/// Column-major doubles or floats, or the transposed kind.
fn turn(m: Mat) -> Mat {
    core::array::from_fn(|i| m[i / 4 + i % 4 * 4])
}

api! {
    // ---- state
    glEnable(cap: u32) {
        let g = gl();
        if let Some(b) = &mut g.compiling { let c = capability(cap); if c != 0 { b.push(Op::Enable(c, true)); } return; }
        let c = capability(cap);
        if c != 0 { g.enable(c, true); }
    }
    glDisable(cap: u32) {
        let g = gl();
        if let Some(b) = &mut g.compiling { let c = capability(cap); if c != 0 { b.push(Op::Enable(c, false)); } return; }
        let c = capability(cap);
        if c != 0 { g.enable(c, false); }
    }
    glIsEnabled(cap: u32) -> u8 {
        let g = gl();
        let i = array(cap);
        if i < 6 { return g.arrays[i].on as u8; }
        (g.st.on & capability(cap) != 0) as u8
    }
    glAlphaFunc(func: u32, r: f32) {
        let g = gl(); listed!(g, glAlphaFunc(func, r));
        let f = (func & 7) as u8;
        if g.st.alpha_func != f { g.st.alpha_func = f; g.dirty |= D_PIPE; }
        if g.st.alpha_ref != r { g.st.alpha_ref = r; g.dirty |= D_ENV; }
    }
    glBlendFunc(s: u32, d: u32) { glBlendFuncSeparate(s, d, s, d); }
    glBlendFuncSeparate(s: u32, d: u32, sa: u32, da: u32) {
        let g = gl(); listed!(g, glBlendFuncSeparate(s, d, sa, da));
        let b = [factor(s), factor(d), factor(sa), factor(da)];
        if g.st.blend != b { g.st.blend = b; g.dirty |= D_PIPE; }
    }
    glBlendEquation(e: u32) { glBlendEquationSeparate(e, e); }
    glBlendEquationSeparate(e: u32, a: u32) {
        let g = gl(); listed!(g, glBlendEquationSeparate(e, a));
        let f = |e| match e { 0x800A => 1, 0x800B => 2, 0x8007 => 3, 0x8008 => 4, _ => 0 };
        g.st.blend_eq = [f(e), f(a)]; g.dirty |= D_PIPE;
    }
    glBlendColor(r: f32, g: f32, b: f32, a: f32) { if [r, g, b, a] != [0.; 4] { once("glBlendColor"); } }
    glLogicOp(op: u32) { let g = gl(); listed!(g, glLogicOp(op)); g.st.logic = (op & 15) as u8; g.dirty |= D_PIPE; }
    glColorMask(r: u8, gr: u8, b: u8, a: u8) {
        let g = gl(); listed!(g, glColorMask(r, gr, b, a));
        let m = (r != 0) as u8 | ((gr != 0) as u8) << 1 | ((b != 0) as u8) << 2 | ((a != 0) as u8) << 3;
        if g.st.mask != m { g.st.mask = m; g.dirty |= D_PIPE; }
    }
    glDepthFunc(f: u32) {
        let g = gl(); listed!(g, glDepthFunc(f));
        g.st.depth_func = (f & 7) as u8; g.dirty |= D_DEPTH;
    }
    glDepthMask(on: u8) { let g = gl(); listed!(g, glDepthMask(on)); g.st.depth_write = on != 0; g.dirty |= D_DEPTH; }
    glDepthRange(n: f64, f: f64) { let g = gl(); listed!(g, glDepthRange(n, f)); g.st.range = [n.clamp(0., 1.) as f32, f.clamp(0., 1.) as f32]; g.dirty |= D_VIEW; }
    glCullFace(f: u32) { let g = gl(); listed!(g, glCullFace(f)); g.st.cull = face(f); g.dirty |= D_RASTER; }
    glFrontFace(f: u32) { let g = gl(); listed!(g, glFrontFace(f)); g.st.clockwise = f == 0x900; g.dirty |= D_RASTER; }
    glPolygonMode(f: u32, mode: u32) { let g = gl(); listed!(g, glPolygonMode(f, mode)); g.st.outline = mode == 0x1B01; g.dirty |= D_PIPE | D_RASTER; }
    glPolygonOffset(f: f32, u: f32) { let g = gl(); listed!(g, glPolygonOffset(f, u)); g.st.bias = [f, u]; g.dirty |= D_RASTER; }
    glLineWidth(w: f32) { let g = gl(); listed!(g, glLineWidth(w)); g.st.line = w; g.dirty |= D_RASTER; }
    glPointSize(s: f32) { if s != 1. { once("glPointSize other than 1"); } }
    glPointParameterf(a: u32, b: f32) {}
    glPointParameterfv(a: u32, b: P) {}
    glLineStipple(a: i32, b: u16) {}
    glPolygonStipple(a: P) {}
    glHint(a: u32, b: u32) {}
    glShadeModel(m: u32) {}
    glViewport(x: i32, y: i32, w: i32, h: i32) { let g = gl(); listed!(g, glViewport(x, y, w, h)); g.st.viewport = Area { x, y, w, h }; g.dirty |= D_VIEW; }
    glScissor(x: i32, y: i32, w: i32, h: i32) { let g = gl(); listed!(g, glScissor(x, y, w, h)); g.st.scissor = Area { x, y, w, h }; g.dirty |= D_VIEW; }
    glStencilFunc(f: u32, r: i32, m: u32) { let g = gl(); listed!(g, glStencilFunc(f, r, m)); let s = &mut g.st.stencil; (s.func, s.reference, s.read) = ((f & 7) as u8, r as u32, m); g.dirty |= D_DEPTH; }
    glStencilOp(a: u32, b: u32, c: u32) { let g = gl(); listed!(g, glStencilOp(a, b, c)); let s = &mut g.st.stencil; (s.fail, s.zfail, s.pass) = (stencil_op(a), stencil_op(b), stencil_op(c)); g.dirty |= D_DEPTH; }
    glStencilMask(m: u32) { let g = gl(); listed!(g, glStencilMask(m)); g.st.stencil.write = m; g.dirty |= D_DEPTH; }
    glClear(bits: u32) { let g = gl(); listed!(g, glClear(bits)); g.clear(bits); }
    glClearColor(r: f32, gr: f32, b: f32, a: f32) { let g = gl(); listed!(g, glClearColor(r, gr, b, a)); g.st.clear = [r, gr, b, a].map(|x| x.max(0.).min(1.)); }
    glClearDepth(d: f64) { let g = gl(); listed!(g, glClearDepth(d)); g.st.clear_depth = d.clamp(0., 1.) as f32; }
    glClearStencil(s: i32) { let g = gl(); listed!(g, glClearStencil(s)); g.st.clear_stencil = s as u32 & 255; }
    glPushAttrib(mask: u32) { let g = gl(); listed!(g, glPushAttrib(mask)); let s = g.st; if g.attrib.len() >= 256 { g.attrib.drain(..128); } g.attrib.push((mask, s)); }
    glPopAttrib() {
        let g = gl(); listed!(g, glPopAttrib());
        if let Some((mask, old)) = g.attrib.pop() { restore(&mut g.st, &old, mask); g.dirty = D_ALL; }
    }
    glPushClientAttrib(mask: u32) { let g = gl(); if g.client_attrib.len() >= 256 { g.client_attrib.drain(..128); } g.client_attrib.push((g.arrays, g.generic, g.client_unit, g.array_buffer, g.index_buffer, g.unpack, g.pack)); }
    glPopClientAttrib() {
        let g = gl();
        if let Some(o) = g.client_attrib.pop() { (g.arrays, g.generic, g.client_unit, g.array_buffer, g.index_buffer, g.unpack, g.pack) = o; }
    }
    glFinish() { gl().finish(); }
    glFlush() {}
    glGetError() -> u32 { std::mem::take(&mut gl().error) }

    // ---- light and fog
    glLightfv(l: u32, name: u32, p: *const f32) {
        let g = gl();
        let v: [f32; 4] = if (0x1200..=0x1203).contains(&name) { read(p) } else { [*p; 4] };
        if g.compiling.is_some() { listed!(g, { let v = v; glLightfv(l, name, v.as_ptr()) }); }
        let i = (l & 7) as usize;
        if i > 1 { return; }
        let n = match name {
            0x1200 => 2, 0x1201 => 1,
            0x1203 => {
                if v[3] != 0. { once("point lights"); }
                // The direction is fixed in eye space when it is set.
                let e = apply(&g.mv.top, [v[0], v[1], v[2], 0.]);
                let len = (e[0] * e[0] + e[1] * e[1] + e[2] * e[2]).sqrt().max(1e-20);
                let e = [e[0] / len, e[1] / len, e[2] / len, 0.];
                if g.st.lights[i][0] != e { g.st.lights[i][0] = e; g.dirty |= D_ENV; }
                return;
            }
            0x1202 => { if v[..3] != [0.; 3] { once("specular light"); } return; }
            _ => return,
        };
        if g.st.lights[i][n] != v { g.st.lights[i][n] = v; g.dirty |= D_ENV; }
    }
    glLightf(l: u32, name: u32, v: f32) {}
    glLightModelfv(name: u32, p: *const f32) {
        let g = gl(); let v: [f32; 4] = read(p);
        listed!(g, { let v = v; glLightModelfv(name, v.as_ptr()) });
        if name == 0xB53 && g.st.ambient != v { g.st.ambient = v; g.dirty |= D_ENV; }
    }
    glLightModeli(a: u32, b: i32) {}
    glLightModelf(a: u32, b: f32) {}
    // The game asks for ambient alone while it sets up fog and goes back before anything is lit: said only when used.
    glColorMaterial(f: u32, mode: u32) { gl().material = mode; }
    glMaterialf(f: u32, name: u32, v: f32) {}
    glMaterialfv(f: u32, name: u32, p: P) { once("glMaterialfv"); }
    glFogi(name: u32, v: i32) { let g = gl(); listed!(g, glFogi(name, v)); fog(name, v, v as f32); }
    glFogf(name: u32, v: f32) { let g = gl(); listed!(g, glFogf(name, v)); fog(name, v as i32, v); }
    glFogfv(name: u32, p: *const f32) {
        let g = gl();
        if name != 0xB66 { glFogf(name, *p); return; }
        // Night vision under a black sky divides nothing by nothing. OpenGL makes a colour of it here; a shader would blacken everything in fog.
        let v = read::<4>(p).map(|x| x.max(0.).min(1.));
        listed!(g, { let v = v; glFogfv(name, v.as_ptr()) });
        if g.st.fog_color != v { g.st.fog_color = v; g.dirty |= D_ENV; }
    }
    glFogiv(name: u32, p: *const i32) { glFogi(name, *p); }

    // ---- matrices
    glMatrixMode(m: u32) { let g = gl(); listed!(g, glMatrixMode(m)); if (0x1700..=0x1702).contains(&m) { g.st.matrix_mode = (m - 0x1700) as u8; } else { g.error = 0x500; } }
    glLoadIdentity() { let g = gl(); listed!(g, glLoadIdentity()); g.stack().top = ONE; }
    glPushMatrix() { let g = gl(); listed!(g; Op::Push); g.push_matrix(); }
    glPopMatrix() { let g = gl(); listed!(g; Op::Pop); g.pop_matrix(); }
    glTranslatef(x: f32, y: f32, z: f32) { let g = gl(); listed!(g; Op::Translate([x, y, z])); translate(&mut g.stack().top, x, y, z); }
    glTranslated(x: f64, y: f64, z: f64) { glTranslatef(x as f32, y as f32, z as f32); }
    glScalef(x: f32, y: f32, z: f32) { let g = gl(); listed!(g; Op::Scale([x, y, z])); scale(&mut g.stack().top, x, y, z); }
    glScaled(x: f64, y: f64, z: f64) { glScalef(x as f32, y as f32, z as f32); }
    glRotatef(a: f32, x: f32, y: f32, z: f32) {
        let g = gl();
        let m = rotation(a, x, y, z);
        listed!(g; Op::Multiply(Box::new(m)));
        if a != 0. { matrix(m); }
    }
    glRotated(a: f64, x: f64, y: f64, z: f64) { glRotatef(a as f32, x as f32, y as f32, z as f32); }
    glMultMatrixf(p: *const f32) { let g = gl(); let m: Mat = read(p); listed!(g; Op::Multiply(Box::new(m))); matrix(m); }
    glMultMatrixd(p: *const f64) { let m: Mat = core::array::from_fn(|i| *p.add(i) as f32); glMultMatrixf(m.as_ptr()); }
    glMultTransposeMatrixf(p: *const f32) { let m = turn(read(p)); glMultMatrixf(m.as_ptr()); }
    glLoadMatrixf(p: *const f32) { let g = gl(); let m: Mat = read(p); listed!(g, { let m = m; glLoadMatrixf(m.as_ptr()) }); g.stack().top = m; }
    glLoadMatrixd(p: *const f64) { let m: Mat = core::array::from_fn(|i| *p.add(i) as f32); glLoadMatrixf(m.as_ptr()); }
    glLoadTransposeMatrixf(p: *const f32) { let m = turn(read(p)); glLoadMatrixf(m.as_ptr()); }
    glOrtho(l: f64, r: f64, b: f64, t: f64, n: f64, f: f64) { let g = gl(); let m = ortho(l, r, b, t, n, f); listed!(g; Op::Multiply(Box::new(m))); matrix(m); }
    glFrustum(l: f64, r: f64, b: f64, t: f64, n: f64, f: f64) { let g = gl(); let m = frustum(l, r, b, t, n, f); listed!(g; Op::Multiply(Box::new(m))); matrix(m); }

    // ---- current values and immediate mode
    glColor4f(r: f32, gr: f32, b: f32, a: f32) {
        let g = gl();
        if let Some(x) = &mut g.begun { x.color = true; x.color_bits = unorm([r, gr, b, a]); g.st.color = [r, gr, b, a]; g.loose |= L_COLOR; return; }
        listed!(g; Op::Color([r, gr, b, a]));
        g.color([r, gr, b, a]);
    }
    glColor3f(r: f32, g: f32, b: f32) { glColor4f(r, g, b, 1.); }
    glColor4d(r: f64, g: f64, b: f64, a: f64) { glColor4f(r as f32, g as f32, b as f32, a as f32); }
    glColor3d(r: f64, g: f64, b: f64) { glColor4f(r as f32, g as f32, b as f32, 1.); }
    glColor4ub(r: u8, g: u8, b: u8, a: u8) { glColor4f(r as f32 / 255., g as f32 / 255., b as f32 / 255., a as f32 / 255.); }
    glColor3ub(r: u8, g: u8, b: u8) { glColor4f(r as f32 / 255., g as f32 / 255., b as f32 / 255., 1.); }
    glColor4b(r: i8, g: i8, b: i8, a: i8) { let f = |x: i8| (2. * x as f32 + 1.) / 255.; glColor4f(f(r), f(g), f(b), f(a)); }
    glColor3b(r: i8, g: i8, b: i8) { let f = |x: i8| (2. * x as f32 + 1.) / 255.; glColor4f(f(r), f(g), f(b), 1.); }
    glColor4fv(p: *const f32) { glColor4f(*p, *p.add(1), *p.add(2), *p.add(3)); }
    glColor3fv(p: *const f32) { glColor4f(*p, *p.add(1), *p.add(2), 1.); }
    glNormal3f(x: f32, y: f32, z: f32) {
        let g = gl();
        if let Some(b) = &mut g.begun { b.normal = true; b.normal_bits = snorm([x, y, z]); g.st.normal = [x, y, z]; g.loose |= L_NORMAL; return; }
        listed!(g, glNormal3f(x, y, z));
        if g.st.normal != [x, y, z] { g.st.normal = [x, y, z]; g.loose |= L_NORMAL; }
    }
    glNormal3b(x: i8, y: i8, z: i8) { let f = |x: i8| x as f32 / 127.; glNormal3f(f(x), f(y), f(z)); }
    glNormal3d(x: f64, y: f64, z: f64) { glNormal3f(x as f32, y as f32, z as f32); }
    glTexCoord2f(u: f32, v: f32) {
        let g = gl();
        if let Some(x) = &mut g.begun { x.uv = true; g.st.uv[0] = [u, v, 0., 1.]; g.loose |= L_UV0; return; }
        glMultiTexCoord4f(0x84C0, u, v, 0., 1.);
    }
    glTexCoord2d(u: f64, v: f64) { glMultiTexCoord4f(0x84C0, u as f32, v as f32, 0., 1.); }
    glTexCoord1f(u: f32) { glMultiTexCoord4f(0x84C0, u, 0., 0., 1.); }
    glTexCoord3f(u: f32, v: f32, s: f32) { glMultiTexCoord4f(0x84C0, u, v, s, 1.); }
    glTexCoord4f(u: f32, v: f32, s: f32, t: f32) { glMultiTexCoord4f(0x84C0, u, v, s, t); }
    glMultiTexCoord2f(unit: u32, u: f32, v: f32) { glMultiTexCoord4f(unit, u, v, 0., 1.); }
    glMultiTexCoord2d(unit: u32, u: f64, v: f64) { glMultiTexCoord4f(unit, u as f32, v as f32, 0., 1.); }
    glMultiTexCoord2s(unit: u32, u: i16, v: i16) { glMultiTexCoord4f(unit, u as f32, v as f32, 0., 1.); }
    glMultiTexCoord4f(unit: u32, a: f32, b: f32, c: f32, d: f32) {
        let g = gl();
        let i = unit.wrapping_sub(0x84C0) as usize;
        if i > 2 { return; }
        if let Some(x) = &mut g.begun { x.uv |= i == 0; g.st.uv[i] = [a, b, c, d]; g.loose |= L_UV0 << i; return; }
        listed!(g, glMultiTexCoord4f(unit, a, b, c, d));
        if g.st.uv[i] != [a, b, c, d] { g.st.uv[i] = [a, b, c, d]; g.loose |= L_UV0 << i; }
    }
    glBegin(mode: u32) { gl().begin(mode); }
    glEnd() { gl().end(); }
    glVertex2f(x: f32, y: f32) { gl().vertex(x, y, 0.); }
    glVertex2d(x: f64, y: f64) { gl().vertex(x as f32, y as f32, 0.); }
    glVertex2i(x: i32, y: i32) { gl().vertex(x as f32, y as f32, 0.); }
    glVertex3f(x: f32, y: f32, z: f32) { gl().vertex(x, y, z); }
    glVertex3d(x: f64, y: f64, z: f64) { gl().vertex(x as f32, y as f32, z as f32); }
    glVertex3i(x: i32, y: i32, z: i32) { gl().vertex(x as f32, y as f32, z as f32); }
    glRectf(a: f32, b: f32, c: f32, d: f32) { let g = gl(); g.begin(7); g.vertex(a, b, 0.); g.vertex(c, b, 0.); g.vertex(c, d, 0.); g.vertex(a, d, 0.); g.end(); }

    // ---- vertex arrays and buffers
    glVertexPointer(n: i32, kind: u32, stride: i32, p: P) { pointer(0, n, kind, stride, p); }
    glColorPointer(n: i32, kind: u32, stride: i32, p: P) { pointer(1, n, kind, stride, p); }
    glNormalPointer(kind: u32, stride: i32, p: P) { pointer(2, 3, kind, stride, p); }
    glTexCoordPointer(n: i32, kind: u32, stride: i32, p: P) { let u = gl().client_unit; if u < 3 { pointer(3 + u, n, kind, stride, p); } }
    glEnableClientState(cap: u32) { client(cap, true); }
    glDisableClientState(cap: u32) { client(cap, false); }
    glClientActiveTexture(u: u32) { gl().client_unit = (u.wrapping_sub(0x84C0) as usize).min(15); }
    glDrawArrays(mode: u32, first: i32, count: i32) { if count > 0 { gl().draw_arrays(mode, first as u32, count as u32); } }
    glMultiDrawArrays(mode: u32, first: *const i32, count: *const i32, n: i32) { for i in 0..n.max(0) as usize { glDrawArrays(mode, *first.add(i), *count.add(i)); } }
    glDrawElements(mode: u32, count: i32, kind: u32, at: P) { if count > 0 { gl().draw_elements(mode, count as u32, kind, at as usize, 0); } }
    glDrawRangeElements(mode: u32, a: u32, b: u32, count: i32, kind: u32, at: P) { glDrawElements(mode, count, kind, at); }
    glDrawElementsBaseVertex(mode: u32, count: i32, kind: u32, at: P, base: i32) { if count > 0 { gl().draw_elements(mode, count as u32, kind, at as usize, base); } }
    glMultiDrawElementsBaseVertex(mode: u32, count: *const i32, kind: u32, at: *const P, n: i32, base: *const i32) {
        for i in 0..n.max(0) as usize { glDrawElementsBaseVertex(mode, *count.add(i), kind, *at.add(i), *base.add(i)); }
    }
    glMultiDrawElements(mode: u32, count: *const i32, kind: u32, at: *const P, n: i32) { for i in 0..n.max(0) as usize { glDrawElements(mode, *count.add(i), kind, *at.add(i)); } }
    glVertexAttribPointer(i: u32, n: i32, kind: u32, normal: u8, stride: i32, p: P) {
        let g = gl(); let i = i as usize; if i > 7 { return; }
        g.generic[i] = Pointer { on: g.generic[i].on, size: n as u8, kind, stride: stride as u32, at: p as usize, buffer: g.array_buffer };
        g.generic_integer &= !(1 << i); g.generic_normal = g.generic_normal & !(1 << i) | ((normal != 0) as u8) << i;
    }
    glVertexAttribIPointer(i: u32, n: i32, kind: u32, stride: i32, p: P) { glVertexAttribPointer(i, n, kind, 0, stride, p); if i < 8 { gl().generic_integer |= 1 << i; } }
    glEnableVertexAttribArray(i: u32) { if i < 8 { gl().generic[i as usize].on = true; } }
    glDisableVertexAttribArray(i: u32) { if i < 8 { gl().generic[i as usize].on = false; } }
    glVertexAttrib4f(i: u32, x: f32, y: f32, z: f32, w: f32) { once("glVertexAttrib4f"); }
    glGenVertexArrays(n: i32, out: *mut u32) { names(n, out); }
    glDeleteVertexArrays(n: i32, p: *const u32) { for i in 0..n.max(0) as usize { gl().vaos.remove(&*p.add(i)); } }
    glBindVertexArray(id: u32) {
        let g = gl();
        if g.vao == id { return; }
        let now = (g.arrays, g.generic, g.generic_integer, g.generic_normal, g.index_buffer);
        let old = g.vao;
        g.vaos.insert(old, now);
        (g.arrays, g.generic, g.generic_integer, g.generic_normal, g.index_buffer) = g.vaos.remove(&id).unwrap_or_default();
        g.vao = id;
    }
    glIsVertexArray(id: u32) -> u8 { (id != 0) as u8 }
    glGenBuffers(n: i32, out: *mut u32) { names(n, out); }
    glDeleteBuffers(n: i32, p: *const u32) {
        let g = gl();
        for i in 0..n.max(0) as usize {
            let id = *p.add(i);
            if let Some(b) = g.buffers.remove(&id) && b.place.buffer != 0 { g.later(Old::Place(b.place)); }
            if g.array_buffer == id { g.array_buffer = 0; }
            if g.index_buffer == id { g.index_buffer = 0; }
        }
    }
    glIsBuffer(id: u32) -> u8 { gl().buffers.contains_key(&id) as u8 }
    glBindBuffer(target: u32, id: u32) {
        let g = gl();
        if id != 0 { g.buffers.entry(id).or_default(); }
        match target {
            0x8892 => g.array_buffer = id,
            0x8893 => g.index_buffer = id,
            _ => { g.other_buffers.retain(|x| x.0 != target); g.other_buffers.push((target, id)); }
        }
    }
    glBufferData(target: u32, size: isize, p: *const u8, usage: u32) {
        let g = gl();
        let Some(b) = g.buffers.get_mut(&buffer_at(target)) else { return };
        if size < 0 { g.error = 0x501; return; }
        b.data.clear();
        if b.data.try_reserve_exact(size as usize).is_err() { b.changed = 0..0; g.error = 0x505; return; }
        if p.is_null() { b.data.resize(size as usize, 0); } else { b.data.extend_from_slice(core::slice::from_raw_parts(p, size as usize)); }
        b.changed = 0..size as usize;
    }
    glBufferSubData(target: u32, at: isize, size: isize, p: *const u8) {
        let g = gl();
        let Some(b) = g.buffers.get_mut(&buffer_at(target)) else { return };
        let Some(r) = part(at, size, b.data.len()) else { g.error = 0x501; return };
        if r.is_empty() || p.is_null() { return; }
        b.data[r.clone()].copy_from_slice(core::slice::from_raw_parts(p, size as usize));
        b.touch(r);
    }
    glCopyBufferSubData(from: u32, to: u32, a: isize, b: isize, size: isize) {
        let g = gl();
        let Some(s) = g.buffers.get(&buffer_at(from)) else { return };
        let Some(r) = part(a, size, s.data.len()) else { g.error = 0x501; return };
        let v = s.data[r].to_vec();
        glBufferSubData(to, b, size, v.as_ptr());
    }
    glMapBuffer(target: u32, access: u32) -> Q {
        let Some(b) = gl().buffers.get_mut(&buffer_at(target)) else { return core::ptr::null_mut() };
        if b.data.is_empty() { return core::ptr::null_mut(); }
        if access != 0x88B8 { b.changed = 0..b.data.len(); }
        b.data.as_mut_ptr() as Q
    }
    glMapBufferRange(target: u32, at: isize, size: isize, access: u32) -> Q {
        let g = gl();
        let Some(b) = g.buffers.get_mut(&buffer_at(target)) else { return core::ptr::null_mut() };
        let Some(r) = part(at, size, b.data.len()).filter(|r| !r.is_empty()) else { g.error = 0x501; return core::ptr::null_mut() };
        if access & 2 != 0 { b.touch(r); }
        b.data.as_mut_ptr().add(at as usize) as Q
    }
    glFlushMappedBufferRange(target: u32, at: isize, size: isize) {}
    glUnmapBuffer(target: u32) -> u8 { 1 }
    glGetBufferParameteriv(target: u32, name: u32, out: *mut i32) { *out = if name == 0x8764 { gl().buffers.get(&buffer_at(target)).map_or(0, |b| b.data.len() as i32) } else { 0 }; }
    glGetBufferSubData(target: u32, at: isize, size: isize, out: *mut u8) {
        let g = gl();
        let Some(b) = g.buffers.get(&buffer_at(target)) else { return };
        let Some(r) = part(at, size, b.data.len()) else { g.error = 0x501; return };
        if !out.is_null() { core::ptr::copy_nonoverlapping(b.data[r].as_ptr(), out, size as usize); }
    }

    // ---- lists
    glGenLists(n: i32) -> u32 {
        let g = gl();
        if !(0..=1 << 20).contains(&n) { g.error = 0x501; return 0; }
        let i = g.next_list; g.next_list += n as u32;
        for k in i..i + n as u32 { g.lists.insert(k, List::default()); }
        i
    }
    glNewList(id: u32, mode: u32) { gl().new_list(id, mode == 0x1301); }
    glEndList() { gl().end_list(); }
    glCallList(id: u32) { let g = gl(); listed!(g; Op::Call(id)); g.call_list(id); }
    glListBase(b: u32) { let g = gl(); listed!(g, glListBase(b)); g.list_base = b; }
    glCallLists(n: i32, kind: u32, p: P) {
        for i in 0..n.max(0) as usize {
            let id = match kind {
                0x1401 => *(p as *const u8).add(i) as u32,
                0x1400 => *(p as *const i8).add(i) as i32 as u32,
                0x1403 => *(p as *const u16).add(i) as u32,
                0x1402 => *(p as *const i16).add(i) as i32 as u32,
                0x1406 => *(p as *const f32).add(i) as i32 as u32,
                _ => *(p as *const u32).add(i),
            };
            glCallList(gl().list_base.wrapping_add(id));
        }
    }
    glDeleteLists(first: u32, n: i32) { gl().delete_lists(first, n.max(0) as u32); }
    glIsList(id: u32) -> u8 { gl().lists.contains_key(&id) as u8 }

    // ---- textures
    glActiveTexture(u: u32) { let g = gl(); listed!(g, glActiveTexture(u)); g.st.unit = (u.wrapping_sub(0x84C0) as usize).min(15); }
    glBindTexture(target: u32, id: u32) {
        let g = gl(); listed!(g; Op::Bind(id));
        if target == 0x8C2A { g.programs.texel_bound[g.st.unit] = id; return; }
        if target != 0xDE1 { once(&format!("texture target {target:#x}")); return; }
        g.bind_texture(id);
    }
    glGenTextures(n: i32, out: *mut u32) { names(n, out); }
    glDeleteTextures(n: i32, p: *const u32) {
        let g = gl();
        for i in 0..n.max(0) as usize {
            let id = *p.add(i);
            if id == 0 || !g.textures.contains_key(&id) { continue; }
            g.drop_picture(true, id);
            g.textures.remove(&id);
            for u in 0..16 { if g.st.bound[u] == id { g.st.bound[u] = 0; g.dirty |= D_TEX; } }
        }
    }
    glIsTexture(id: u32) -> u8 { gl().textures.contains_key(&id) as u8 }
    glTexParameteri(t: u32, name: u32, v: i32) { let g = gl(); listed!(g, glTexParameteri(t, name, v)); if t == 0xDE1 { tex_parameter(name, v, v as f32); } }
    glTexParameterf(t: u32, name: u32, v: f32) { let g = gl(); listed!(g, glTexParameterf(t, name, v)); if t == 0xDE1 { tex_parameter(name, v as i32, v); } }
    glTexParameteriv(t: u32, name: u32, p: *const i32) { glTexParameteri(t, name, *p); }
    glTexParameterfv(t: u32, name: u32, p: *const f32) { if name != 0x1004 { glTexParameterf(t, name, *p); } }
    glGetTexParameteriv(t: u32, name: u32, out: *mut i32) {
        let p = gl().bound().params;
        *out = match name { 0x2800 => p.mag as i32, 0x2801 => p.min as i32, 0x2802 => p.wrap_s as i32, 0x2803 => p.wrap_t as i32, 0x813C => p.base_level as i32, 0x813D => p.max_level as i32, _ => 0 };
    }
    glGetTexParameterfv(t: u32, name: u32, out: *mut f32) { if name == 0x84FE { *out = gl().bound().params.aniso as f32; return; } let mut v = 0; glGetTexParameteriv(t, name, &mut v); *out = v as f32; }
    glTexImage2D(t: u32, level: i32, internal: i32, w: i32, h: i32, border: i32, format: u32, kind: u32, p: *const u8) {
        let g = gl();
        if t == 0x8064 { g.proxy = if w.max(h) <= g.s.d.limits.max_size as i32 { [w as u32, h as u32] } else { [0; 2] }; return; }
        if t != 0xDE1 { once(&format!("texture target {t:#x}")); return; }
        let p = g.unpacked(p, w, h, format, kind);
        if g.compiling.is_some() {
            // The font loads a page of letters the first time one is used, which may be while a sign's text is put in a list.
            let picture = g.keep(p, level, [0, 0, w, h], format, kind);
            listed!(g, gl().kept(&picture, |g, p| g.tex_image(level as u32, internal as u32, w as u32, h as u32, format, kind, p)));
        }
        g.tex_image(level as u32, internal as u32, w as u32, h as u32, format, kind, p);
    }
    glTexSubImage2D(t: u32, level: i32, x: i32, y: i32, w: i32, h: i32, format: u32, kind: u32, p: *const u8) {
        let g = gl();
        if t != 0xDE1 || x < 0 || y < 0 || w <= 0 || h <= 0 { return; }
        let p = g.unpacked(p, w, h, format, kind);
        if g.compiling.is_some() {
            let picture = g.keep(p, level, [x, y, w, h], format, kind);
            listed!(g, gl().kept(&picture, |g, p| g.tex_sub_image(level as u32, x as u32, y as u32, w as u32, h as u32, format, kind, p)));
        }
        g.tex_sub_image(level as u32, x as u32, y as u32, w as u32, h as u32, format, kind, p);
    }
    glCopyTexSubImage2D(t: u32, level: i32, x: i32, y: i32, sx: i32, sy: i32, w: i32, h: i32) { gl().copy_tex(level as u32, x, y, Area { x: sx, y: sy, w, h }); }
    glCopyTexImage2D(t: u32, level: i32, internal: u32, x: i32, y: i32, w: i32, h: i32, border: i32) {
        gl().tex_image(level as u32, internal, w as u32, h as u32, 0x1908, 0x1401, core::ptr::null());
        gl().copy_tex(level as u32, 0, 0, Area { x, y, w, h });
    }
    glGenerateMipmap(t: u32) { let g = gl(); listed!(g, glGenerateMipmap(t)); g.shrink(); }
    glGetTexLevelParameteriv(t: u32, level: i32, name: u32, out: *mut i32) {
        let g = gl();
        let proxy = g.proxy;
        let x = g.bound();
        let (w, h) = if t == 0x8064 { (proxy[0], proxy[1]) } else { x.levels.get(level as usize).copied().unwrap_or_default() };
        *out = match name { 0x1000 => w as i32, 0x1001 => h as i32, 0x1003 => x.internal as i32, 0x805C..=0x805F => 8, _ => 0 };
    }
    glGetTexImage(t: u32, level: i32, format: u32, kind: u32, out: *mut u8) {
        let g = gl();
        let id = g.st.bound[g.st.unit];
        let Some(&(w, h)) = g.bound().levels.get(level as usize) else { return };
        if g.bound().image.image == 0 { return; }
        let v = g.read(Some((id, level as u32)), Area { x: 0, y: 0, w: w as i32, h: h as i32 });
        let store = g.pack;
        give(&v, w as usize, format, kind, &store, g.packed(out, w as i32, h as i32, format, kind));
    }
    glReadPixels(x: i32, y: i32, w: i32, h: i32, format: u32, kind: u32, out: *mut u8) {
        let g = gl();
        if w <= 0 || h <= 0 { return; }
        if format == 0x1902 || format == 0x84F9 { once("reading the depth buffer"); return; }
        let to = g.packed(out, w, h, format, kind);
        if (w as usize) * (h as usize) <= 1 << 28 && g.read_plain(Area { x, y, w, h }, format, kind, to) { return; }
        let v = g.read(None, Area { x, y, w, h });
        let store = g.pack;
        give(&v, w as usize, format, kind, &store, g.packed(out, w, h, format, kind));
    }
    glReadBuffer(b: u32) {}
    glDrawBuffer(b: u32) {}
    glDrawBuffers(n: i32, p: P) {}
    glPixelStorei(name: u32, v: i32) {
        let g = gl(); let v = v as u32;
        match name {
            0xCF5 => g.unpack.align = v, 0xCF2 => g.unpack.row = v, 0xCF3 => g.unpack.skip_rows = v, 0xCF4 => g.unpack.skip_pixels = v,
            0xD05 => g.pack.align = v, 0xD02 => g.pack.row = v, 0xD03 => g.pack.skip_rows = v, 0xD04 => g.pack.skip_pixels = v,
            _ => if v != 0 { once(&format!("glPixelStore {name:#x}")) },
        }
    }
    glPixelStoref(name: u32, v: f32) { glPixelStorei(name, v as i32); }
    glPixelTransferf(a: u32, b: f32) {}
    glTexEnvi(t: u32, name: u32, v: i32) { let g = gl(); listed!(g, glTexEnvi(t, name, v)); tex_env(t, name, v, v as f32); }
    glTexEnvf(t: u32, name: u32, v: f32) { let g = gl(); listed!(g, glTexEnvf(t, name, v)); tex_env(t, name, v as i32, v); }
    glTexEnvfv(t: u32, name: u32, p: *const f32) {
        let g = gl();
        if name != 0x2201 { glTexEnvf(t, name, *p); return; }
        let v: [f32; 4] = read(p);
        listed!(g, { let v = v; glTexEnvfv(t, name, v.as_ptr()) });
        let e = &mut g.st.env[g.st.unit.min(2)];
        if e.color != v { e.color = v; g.dirty |= D_ENV; }
    }
    glTexGeni(c: u32, name: u32, v: i32) {
        let g = gl(); listed!(g, glTexGeni(c, name, v));
        if name == 0x2500 {
            if v != 0x2400 && v != 0x2401 { once("sphere map texture coordinates"); }
            g.st.gen_mode[(c & 3) as usize] = (v == 0x2401) as u8; g.dirty |= D_ENV;
        }
    }
    glTexGenfv(c: u32, name: u32, p: *const f32) {
        let g = gl(); let v: [f32; 4] = read(p);
        listed!(g, { let v = v; glTexGenfv(c, name, v.as_ptr()) });
        let i = (c & 3) as usize;
        if name == 0x2501 { g.st.gen_plane[i] = v; }
        if name == 0x2502 {
            // An eye plane is turned by the matrix of the moment it is set.
            let m = invert(&g.mv.top);
            g.st.gen_eye[i] = core::array::from_fn(|k| (0..4).map(|j| v[j] * m[k * 4 + j]).sum());
        }
        g.dirty |= D_ENV;
    }

    // ---- framebuffers
    glGenFramebuffers(n: i32, out: *mut u32) { names(n, out); }
    glBindFramebuffer(target: u32, id: u32) {
        let g = gl();
        if id != 0 { g.fbos.entry(id).or_default(); }
        if target == 0x8CA8 { g.read_fbo = id; return; }
        g.read_fbo = id;
        g.bind_fbo(id);
    }
    glDeleteFramebuffers(n: i32, p: *const u32) { let g = gl(); for i in 0..n.max(0) as usize { let id = *p.add(i); if id != 0 { if g.fbo == id { g.bind_fbo(0); } g.fbos.remove(&id); } } }
    glIsFramebuffer(id: u32) -> u8 { gl().fbos.contains_key(&id) as u8 }
    glFramebufferTexture2D(target: u32, at: u32, tt: u32, tex: u32, level: i32) { attach(at, (tex != 0).then_some((true, tex))); }
    glFramebufferRenderbuffer(target: u32, at: u32, rt: u32, id: u32) { attach(at, (id != 0).then_some((false, id))); }
    glCheckFramebufferStatus(target: u32) -> u32 { 0x8CD5 }
    glGenRenderbuffers(n: i32, out: *mut u32) { names(n, out); }
    glBindRenderbuffer(t: u32, id: u32) { let g = gl(); g.renderbuffer = id; if id != 0 { g.renderbuffers.entry(id).or_insert_with(|| Texture::new(id)); } }
    glDeleteRenderbuffers(n: i32, p: *const u32) { let g = gl(); for i in 0..n.max(0) as usize { let id = *p.add(i); g.drop_picture(false, id); g.renderbuffers.remove(&id); } }
    glIsRenderbuffer(id: u32) -> u8 { gl().renderbuffers.contains_key(&id) as u8 }
    glRenderbufferStorage(t: u32, internal: u32, w: i32, h: i32) {
        let g = gl(); let id = g.renderbuffer;
        if id == 0 { g.error = 0x502; return; }
        if w < 0 || h < 0 || w.max(h) as u32 > g.s.d.limits.max_size { g.error = 0x501; return; }
        g.flush_clear();
        if g.pass.is_some() { g.end_pass(); }
        g.drop_picture(false, id);
        let f = image_format(internal, g.s.d.depth_format);
        let usage = VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT | if crate::device::depth_format(f) { VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT } else { VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT };
        let image = g.s.d.image(f, w.max(1) as u32, h.max(1) as u32, 1, usage);
        if let Some(r) = g.renderbuffers.get_mut(&id) { r.image = image; r.levels = vec![(w as u32, h as u32)]; r.internal = internal; }
        g.dirty |= D_PIPE;
    }
    glBlitFramebuffer(x0: i32, y0: i32, x1: i32, y1: i32, a0: i32, b0: i32, a1: i32, b1: i32, mask: u32, filter: u32) { once("glBlitFramebuffer"); }

    // ---- questions
    glGetString(name: u32) -> *const c_char { string(name, !0) }
    glGetStringi(name: u32, i: u32) -> *const c_char { string(name, i) }
    glGetIntegerv(name: u32, out: *mut i32) { let mut v = [0.; 16]; let n = get(name, &mut v); let color = matches!(name, 0xB00 | 0xC22 | 0xB66); for i in 0..n { *out.add(i) = if color { (v[i] * 2147483647.) as i32 } else { v[i].round() as i32 }; } }
    glGetFloatv(name: u32, out: *mut f32) { let mut v = [0.; 16]; let n = get(name, &mut v); for i in 0..n { *out.add(i) = v[i] as f32; } }
    glGetDoublev(name: u32, out: *mut f64) { let mut v = [0.; 16]; let n = get(name, &mut v); for i in 0..n { *out.add(i) = v[i]; } }
    glGetBooleanv(name: u32, out: *mut u8) { let mut v = [0.; 16]; let n = get(name, &mut v); for i in 0..n { *out.add(i) = (v[i] != 0.) as u8; } }
    glGetInteger64v(name: u32, out: *mut i64) { let mut v = [0.; 16]; let n = get(name, &mut v); for i in 0..n { *out.add(i) = v[i] as i64; } }
    glGetTexEnviv(t: u32, name: u32, out: *mut i32) { let u = &gl().st.env[gl().st.unit.min(2)]; *out = if name == 0x2200 { [0x2100, 0x1E01, 0x2101, 0xBE2, 0x104, 0x8570][u.mode as usize] } else { 0 }; }
    glGetTexEnvfv(t: u32, name: u32, out: *mut f32) { let mut v = 0; glGetTexEnviv(t, name, &mut v); *out = v as f32; }
    glGetLightfv(l: u32, name: u32, out: *mut f32) { let v = gl().st.lights[(l & 1) as usize][match name { 0x1200 => 2, 0x1201 => 1, _ => 0 }]; for i in 0..4 { *out.add(i) = v[i]; } }
    glGetPointerv(a: u32, out: *mut Q) { *out = core::ptr::null_mut(); }

    // ---- queries and fences
    glGenQueries(n: i32, out: *mut u32) { names(n, out); }
    glDeleteQueries(n: i32, p: P) {}
    glBeginQuery(t: u32, id: u32) {}
    glEndQuery(t: u32) {}
    glQueryCounter(id: u32, t: u32) {}
    glGetQueryiv(t: u32, name: u32, out: *mut i32) { *out = 0; }
    glGetQueryObjectiv(id: u32, name: u32, out: *mut i32) { *out = 1; }
    glGetQueryObjectuiv(id: u32, name: u32, out: *mut u32) { *out = 1; }
    glGetQueryObjecti64v(id: u32, name: u32, out: *mut i64) { *out = 0; }
    glGetQueryObjectui64v(id: u32, name: u32, out: *mut u64) { *out = 0; }
    glFenceSync(a: u32, b: u32) -> usize { let g = gl(); g.marks.next += 1; let i = g.marks.next as usize; g.marks.fences.insert(i, g.serial); i }
    glDeleteSync(i: usize) { gl().marks.fences.remove(&i); }
    glIsSync(i: usize) -> u8 { gl().marks.fences.contains_key(&i) as u8 }
    glClientWaitSync(i: usize, flags: u32, time: u64) -> u32 {
        let g = gl();
        let Some(&s) = g.marks.fences.get(&i) else { return 0x911D };
        if g.s.done() >= s { return 0x911A; }
        if time == 0 {
            // Asked with "flush" the work has to be on its way, or someone who asks again and again never gets it.
            if flags & 1 != 0 && s == g.serial { g.submit(false); }
            return 0x911B;
        }
        if s == g.serial { g.submit(false); }
        g.s.wait(s);
        0x911C
    }
    glWaitSync(i: usize, flags: u32, time: u64) {}
    glGetSynciv(i: usize, name: u32, n: i32, len: *mut i32, out: *mut i32) {
        let g = gl();
        if !len.is_null() { *len = 1; }
        let done = g.marks.fences.get(&i).is_none_or(|&s| g.s.done() >= s);
        *out = if name == 0x9114 { if done { 0x9119 } else { 0x9118 } } else { 0 };
    }
}

fn attach(at: u32, what: Option<(bool, u32)>) {
    let g = gl();
    let id = g.fbo;
    // A clear that still waits belongs to the picture that was there.
    g.flush_clear();
    if g.pass == Some(id) {
        g.end_pass();
    }
    let Some(f) = g.fbos.get_mut(&id) else { return };
    match at {
        0x8CE0 => f.color = what,
        0x8D00 | 0x821A => f.depth = what,
        0x8D20 => {}
        _ => once(&format!("framebuffer attachment {at:#x}")),
    }
    g.dirty |= D_PIPE;
}

impl Gl {
    /// The bytes of a picture that is given while a list is made, and how they lie. Loaded when the list is first called, and only
    /// then: OpenGL would load it again every time. A call that is wrong anyway is not read: its bytes need not be there.
    fn keep(&self, p: *const u8, level: i32, [x, y, w, h]: [i32; 4], format: u32, kind: u32) -> Kept {
        let most = self.s.d.limits.max_size as i64;
        let wrong = !(0..16).contains(&level) || w <= 0 || h <= 0 || x as i64 + w as i64 > most || y as i64 + h as i64 > most;
        let v = if p.is_null() || wrong { None } else { Some(unsafe { std::slice::from_raw_parts(p, self.unpack.end(w, h, format, kind)) }.to_vec()) };
        std::cell::RefCell::new(Some((v, self.unpack)))
    }
    fn kept(&mut self, picture: &Kept, load: impl FnOnce(&mut Gl, *const u8)) {
        let Some((v, store)) = picture.take() else { return };
        let old = std::mem::replace(&mut self.unpack, store);
        load(self, v.as_ref().map_or(core::ptr::null(), |v| v.as_ptr()));
        self.unpack = old;
    }
    /// Texture data from memory, or from the buffer bound for it. Null when that buffer is too short.
    fn unpacked(&self, p: *const u8, w: i32, h: i32, format: u32, kind: u32) -> *const u8 {
        match self.other_buffers.iter().find(|x| x.0 == 0x88EC) {
            Some(&(_, id)) if id != 0 => match self.buffers.get(&id) {
                Some(b) if self.unpack.end(w, h, format, kind).checked_add(p as usize).is_some_and(|e| e <= b.data.len()) => unsafe { b.data.as_ptr().add(p as usize) },
                _ => {
                    once("texture data from a buffer that is too short");
                    core::ptr::null()
                }
            },
            _ => p,
        }
    }
    fn packed(&mut self, p: *mut u8, w: i32, h: i32, format: u32, kind: u32) -> *mut u8 {
        let end = self.pack.end(w, h, format, kind);
        match self.other_buffers.iter().find(|x| x.0 == 0x88EB) {
            Some(&(_, id)) if id != 0 => match self.buffers.get_mut(&id) {
                Some(b) if end.checked_add(p as usize).is_some_and(|e| e <= b.data.len()) => {
                    b.touch(p as usize..p as usize + end);
                    unsafe { b.data.as_mut_ptr().add(p as usize) }
                }
                _ => {
                    once("reading pixels into a buffer that is too short");
                    core::ptr::null_mut()
                }
            },
            _ => p,
        }
    }
}

unsafe extern "system" fn unknown(name: *const c_char) -> usize {
    once(&unsafe { core::ffi::CStr::from_ptr(name) }.to_string_lossy());
    0
}

#[link(name = "kernel32")]
unsafe extern "system" {
    fn VirtualAlloc(at: Q, size: usize, kind: u32, protect: u32) -> Q;
}

/// The address for a name. Unknown names get a tiny function of their own that says so once and returns 0.
pub fn proc(name: &str) -> *const () {
    static mut PAGE: (usize, usize) = (0, 0);
    let find = |n: &str| TABLE.iter().chain(crate::programs::TABLE).find(|x| x.0 == n).map(|x| x.1);
    if let Some(p) = find(name) {
        return p;
    }
    for end in ["ARB", "EXT", "OES", "APPLE"] {
        if let Some(p) = name.strip_suffix(end).and_then(find) {
            return p;
        }
    }
    unsafe {
        if PAGE.0 == 0 || PAGE.1 + 32 > 1 << 18 {
            PAGE = (VirtualAlloc(core::ptr::null_mut(), 1 << 18, 0x3000, 0x40) as usize, 0);
        }
        let at = (PAGE.0 + PAGE.1) as *mut u8;
        PAGE.1 += 32;
        let text = std::ffi::CString::new(name).unwrap_or_default().into_raw() as usize;
        let mut code = vec![0x48, 0xB9]; // mov rcx, name
        code.extend_from_slice(&text.to_le_bytes());
        code.extend_from_slice(&[0x48, 0xB8]); // mov rax, unknown
        code.extend_from_slice(&(unknown as *const () as usize).to_le_bytes());
        code.extend_from_slice(&[0xFF, 0xE0]); // jmp rax
        core::ptr::copy_nonoverlapping(code.as_ptr(), at, code.len());
        at as *const ()
    }
}
