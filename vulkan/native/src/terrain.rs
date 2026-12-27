//! Terrain: all sections of the world in one vertex buffer, drawn with one indirect call per layer.
//! Java (package org.taumc.velox.vulkan in the renderer) decides what is loaded and visible, and where in the buffers it lies.
//! The shaders are ports of the ones in Velox, a fork of Celeritas (LGPL-3.0-only).
use crate::device::*;
use crate::frame::*;
use crate::gl::*;
use crate::log;
use crate::pipes::*;
use crate::vk::*;
use core::ffi::c_void;

pub const VERTICES: usize = 0;
pub const INDICES: usize = 1;
const REGIONS: usize = 2;
/// Bytes of one region: origin (3 numbers), a gap, and when each of its 256 sections appeared.
const REGION: u64 = 1040;
/// Bytes of one draw command.
const COMMAND: u64 = 20;
const STRIDE: u16 = 32;
/// Draws the shader's `F` constant understands.
const CUTOUT: u32 = 1;
const TEST_ALPHA: u32 = 2;
/// Terrain that clouds may cover is in view.
const HIGH: u32 = 4;

#[derive(Default)]
struct Layer {
    /// What Java sent last.
    commands: Vec<u8>,
    count: u32,
    /// Where this frame reads it: straight from the memory it was written to.
    fresh: Option<(u64, VkBuffer, u64)>,
    /// Where later frames read it, once `kept`.
    own: Option<Buffer>,
    kept: bool,
}

/// One pair for all worlds: the pipelines made from them are kept too.
static MODULES: std::sync::OnceLock<[VkShaderModule; 2]> = std::sync::OnceLock::new();

pub struct Terrain {
    modules: [VkShaderModule; 2],
    /// Vertices, indices, regions.
    buffers: [Buffer; 3],
    layers: [Layer; 8],
    /// Regions written in frame `.0`.
    written: (u64, Vec<u32>),
    /// Buffers the card may still use, with the last frame that did.
    old: Vec<(u64, Buffer)>,
    copied: u64,
    grown: u64,
    draws: u64,
    complained: bool,
}

/// The quad pattern for `quads` quads, as in Celeritas' QuadPrimitiveType.
fn pattern(quads: u32) -> impl Iterator<Item = u32> {
    (0..quads).flat_map(|q| [0, 1, 2, 2, 3, 0].map(|c| q * 4 + c))
}

/// GL gives whole numbers when asked for the fog's start and end, and the renderer has always drawn with those.
/// Two whole numbers of 16 bits (from -8192 up), or the density.
fn fog_range(mode: u32, fog: [f32; 3]) -> u32 {
    let whole = |x: f32| (x.round().clamp(-8192., 57343.) + 8192.) as u32;
    if mode == 1 { whole(fog[0]) | whole(fog[1]) << 16 } else { fog[2].to_bits() }
}

/// projection * model-view, worked out in double precision.
fn product(p: &[f32; 16], m: &[f32; 16]) -> [f32; 16] {
    core::array::from_fn(|i| (0..4).map(|k| p[k * 4 + i % 4] as f64 * m[i / 4 * 4 + k] as f64).sum::<f64>() as f32)
}

/// The fragment shader's constant: layer flags, the game's alpha test, fog, fade.
fn variant(flags: u32, st: &State, fade: bool) -> u32 {
    let mut f = flags & CUTOUT;
    if flags & TEST_ALPHA != 0 && st.on & ALPHA != 0 {
        f |= match st.alpha_func {
            7 => 0,
            0 => 7,
            x => x as u32,
        } << 1;
    }
    if st.on & FOG != 0 {
        f |= (st.fog_mode as u32) << 4 | (fade as u32) << 6;
    }
    f
}

impl Terrain {
    unsafe fn new(g: &mut Gl, sizes: [u64; 3], quads: u32) -> Terrain {
        unsafe {
            let d = &g.s.d;
            let modules = *MODULES.get_or_init(|| [d.shader(&words(include_bytes!("../../shaders/terrain.vert.spv"))), d.shader(&words(include_bytes!("../../shaders/terrain.frag.spv")))]);
            let buffers = sizes.map(|n| d.buffer(n, false, false));
            let p = g.frame.take(d, quads as u64 * 24, 16);
            for (i, x) in pattern(quads).enumerate() {
                *(p.map as *mut u32).add(i) = x;
            }
            g.frame.pre.push(Cmd::CopyBuffer { from: p.buffer, to: buffers[INDICES].buffer, src: p.offset, dst: 0, size: quads as u64 * 24 });
            log(&format!("terrain memory: {} MB of vertices, {} MB of indices, {} regions", sizes[0] >> 20, sizes[1] >> 20, sizes[2] / REGION));
            Terrain { modules, buffers, layers: Default::default(), written: (0, vec![]), old: vec![], copied: 0, grown: 0, draws: 0, complained: false }
        }
    }

    /// Frees what the card is done with.
    fn clean(&mut self, g: &Gl) {
        if self.old.is_empty() {
            return;
        }
        let done = g.s.done();
        self.old.retain(|(s, b)| {
            if *s <= done {
                unsafe { g.s.d.drop_buffer(b) };
            }
            *s > done
        });
    }

    unsafe fn upload(&mut self, g: &mut Gl, to: usize, dst: u64, from: *const u8, size: u64) {
        unsafe {
            let b = &self.buffers[to];
            if from.is_null() || dst.checked_add(size).is_none_or(|e| e > b.size) {
                if !crate::device::dead() {
                    crate::api::once(&format!("terrain upload outside its buffer: {dst} + {size} of {}", b.size));
                }
                return;
            }
            let p = g.frame.take(&g.s.d, size, 16);
            std::ptr::copy_nonoverlapping(from, p.map, size as usize);
            g.frame.pre.push(Cmd::CopyBuffer { from: p.buffer, to: b.buffer, src: p.offset, dst, size });
            self.copied += size;
        }
    }

    /// A larger buffer with the same content. Happens a few times while a big world loads.
    unsafe fn grow(&mut self, g: &mut Gl, which: usize, size: u64) {
        unsafe {
            self.clean(g);
            if size <= self.buffers[which].size {
                return;
            }
            let new = g.s.d.buffer(size, false, false);
            let old = std::mem::replace(&mut self.buffers[which], new);
            // Uploads of this frame come first, later ones go to the new buffer.
            let new = self.buffers[which].buffer;
            g.frame.pre.extend([Cmd::Settled, Cmd::CopyBuffer { from: old.buffer, to: new, src: 0, dst: 0, size: old.size }, Cmd::Settled]);
            log(&format!("terrain buffer {which} grew from {} to {} MB", old.size >> 20, size >> 20));
            self.old.push((g.serial, old));
            self.grown += 1;
        }
    }

    unsafe fn region(&mut self, g: &mut Gl, slot: u32, data: *const u8) {
        if self.written.0 != g.serial {
            self.written = (g.serial, vec![]);
        }
        if self.written.1.contains(&slot) {
            // Two copies to one place must not overtake each other.
            g.frame.pre.push(Cmd::Settled);
            self.written.1.clear();
        }
        self.written.1.push(slot);
        unsafe { self.upload(g, REGIONS, slot as u64 * REGION, data, REGION) };
    }

    unsafe fn commands(&mut self, g: &mut Gl, layer: usize, data: *const u8, count: u32) {
        let size = count as usize * COMMAND as usize;
        let l = &mut self.layers[layer];
        l.count = count;
        l.kept = false;
        l.fresh = None;
        l.commands.clear();
        if count > 0 {
            l.commands.extend_from_slice(unsafe { std::slice::from_raw_parts(data, size) });
            let p = g.frame.take(&g.s.d, size as u64, 16);
            unsafe { std::ptr::copy_nonoverlapping(data, p.map, size) };
            l.fresh = Some((g.serial, p.buffer, p.offset));
        }
    }

    /// Where this frame finds a layer's commands. A list that outlives its frame moves to the card's own memory.
    unsafe fn place(&mut self, g: &mut Gl, layer: usize) -> (VkBuffer, u64) {
        let l = &mut self.layers[layer];
        if let Some((serial, buffer, offset)) = l.fresh
            && serial == g.serial
        {
            return (buffer, offset);
        }
        if !l.kept {
            unsafe {
                let size = l.commands.len() as u64;
                if l.own.as_ref().is_none_or(|b| b.size < size) {
                    if let Some(b) = l.own.take() {
                        self.old.push((g.serial, b));
                    }
                    l.own = Some(g.s.d.buffer(size.next_power_of_two().max(64 << 10), false, false));
                }
                let p = g.frame.take(&g.s.d, size, 16);
                std::ptr::copy_nonoverlapping(l.commands.as_ptr(), p.map, size as usize);
                g.frame.pre.push(Cmd::CopyBuffer { from: p.buffer, to: l.own.as_ref().unwrap().buffer, src: p.offset, dst: 0, size });
            }
            l.kept = true;
        }
        (l.own.as_ref().unwrap().buffer, 0)
    }

    unsafe fn draw(&mut self, g: &mut Gl, layer: usize, flags: u32, camera: [i32; 3], fraction: [f32; 3], fog_color: [f32; 3], now: u32, fade: u32) {
        let count = self.layers[layer].count;
        if count == 0 {
            return;
        }
        self.clean(g);
        let (atlas, light) = (g.st.bound[0], g.st.bound[1]);
        g.sample(atlas);
        g.sample(light);
        let (Some(a), Some(l)) = (g.slot(atlas), g.slot(light)) else {
            if !std::mem::replace(&mut self.complained, true) {
                log(&format!("terrain not drawn: texture {atlas} or {light} has no picture"));
            }
            return;
        };
        let (commands, offset) = unsafe { self.place(g, layer) };
        g.begin_pass();
        let on = g.st.on;
        if flags & HIGH != 0 {
            g.high = true;
        } else if g.st.stencil.func == 7 && g.st.stencil.reference == 0 && on & STENCIL != 0 {
            // The mark for the late sky (DeferredSkyMixin); nobody will ask for it.
            g.st.on &= !STENCIL;
            g.dirty |= D_DEPTH;
        }
        g.sync_dynamic();
        g.st.on = on;

        let fade = if g.st.on & FOG != 0 { fade.min(65535) } else { 0 };
        let mut k = g.base_key();
        k.program = OWN;
        k.class = 2;
        k.outline = g.st.outline;
        k.vertex = fade;
        k.fragment = variant(flags, &g.st, fade != 0) | g.shading() << 7;
        k.strides[0] = STRIDE;
        for (i, (format, offset)) in [(VK_FORMAT_R32G32B32_SFLOAT, 0), (VK_FORMAT_R8G8B8A8_UNORM, 12), (VK_FORMAT_R32G32_SFLOAT, 16), (VK_FORMAT_R32_UINT, 24), (VK_FORMAT_R8G8B8A8_SNORM, 28)].into_iter().enumerate() {
            k.attrs[i] = Attr { format: format as u16, offset, slot: 0, on: true };
        }
        let pipe = g.pipe_for(k, self.modules, g.s.pipes.layout);

        let mut b = [0u32; 32];
        let mvp = product(&g.proj.top, &g.mv.top);
        let fog = fog_range(g.st.fog_mode as u32, g.st.fog);
        let regions = self.buffers[REGIONS].address;
        b[..16].copy_from_slice(&mvp.map(f32::to_bits));
        // Nothing of the world is in view from further up or down than 16 bits reach.
        b[16] = camera[0] as u32;
        b[17] = camera[1].clamp(-32768, 32767) as u32 & 0xffff;
        b[18] = camera[2] as u32;
        b[19..22].copy_from_slice(&fraction.map(f32::to_bits));
        // Small numbers in 16 bits each, or it would not fit into the 128 bytes every card has.
        let small = |x: f32| (x.clamp(0., 1.) * 65535. + 0.5) as u32;
        b[22] = small(fog_color[0]) | small(fog_color[1]) << 16;
        b[23] = small(fog_color[2]) | small(g.st.alpha_ref) << 16;
        b[24] = fog;
        b[25] = a | l << 16;
        b[26] = regions as u32;
        b[27] = (regions >> 32) as u32;
        b[28] = now;
        if let Some(s) = &g.shade {
            b[17] |= s.slot << 16;
            b[29] = s.color.to_bits();
            b[30] = (1. / s.size[0] as f32).to_bits();
            b[31] = (1. / s.size[1] as f32).to_bits();
        }

        let f = &mut g.frame;
        f.blocks.push(b);
        f.cmds.push(Cmd::Pipe(pipe));
        const TRIANGLES: u8 = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST as u8;
        if g.sent.topology != TRIANGLES {
            g.sent.topology = TRIANGLES;
            f.cmds.push(Cmd::Topology(TRIANGLES));
        }
        f.cmds.extend([
            Cmd::Block(f.blocks.len() as u32 - 1),
            Cmd::Vertices { slot: 0, buffer: self.buffers[VERTICES].buffer, offset: 0 },
            Cmd::Indices { buffer: self.buffers[INDICES].buffer, offset: 0, wide: true },
            Cmd::Indirect { buffer: commands, offset, count },
        ]);
        g.push_base();
        // Ordinary drawing starts over from here.
        g.sent.pipe = !0;
        g.sent.vertices = 0;
        g.sent.indices = 0;
        g.dirty |= D_ALL;
        g.stats.draws += 1;
        self.draws += 1;
    }
}

type Env = *mut c_void;
type Class = *mut c_void;

/// Ready to draw? Java must not start the terrain without the engine.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_ready(_e: Env, _c: Class) -> u8 {
    crate::guard(|| {
    unsafe { !GL.is_null() as u8 }
    })
}

/// Sizes in bytes, except `regions` and `quads` (length of the fixed quad pattern at the start of the index buffer).
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_create(_e: Env, _c: Class, vertices: i64, indices: i64, regions: i32, quads: i32) -> i64 {
    crate::guard(|| {
    unsafe {
        // Java throws when it gets 0.
        if GL.is_null() || crate::device::dead() || vertices <= 0 || regions <= 0 || quads < 0 || indices < quads as i64 * 24 {
            log("ERROR the terrain cannot start");
            return 0;
        }
        Box::into_raw(Box::new(Terrain::new(gl(), [vertices as u64, indices as u64, regions as u64 * REGION], quads as u32))) as i64
    }
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_destroy(_e: Env, _c: Class, terrain: i64) {
    crate::guard(|| {
    unsafe {
        let t = Box::from_raw(terrain as *mut Terrain);
        let g = gl();
        // Rare (leaving a world, a reload), so wait instead of keeping lists.
        g.finish();
        let d = &g.s.d;
        t.buffers.iter().chain(t.layers.iter().filter_map(|l| l.own.as_ref())).chain(t.old.iter().map(|(_, b)| b)).for_each(|b| d.drop_buffer(b));
    }
    })
}

/// buffer: 0 vertices, 1 indices.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_upload(_e: Env, _c: Class, terrain: i64, buffer: i32, to: i64, from: i64, size: i64) {
    crate::guard(|| {
    unsafe { (*(terrain as *mut Terrain)).upload(gl(), buffer as usize, to as u64, from as *const u8, size as u64) }
    })
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_grow(_e: Env, _c: Class, terrain: i64, buffer: i32, size: i64) {
    crate::guard(|| {
    unsafe { (*(terrain as *mut Terrain)).grow(gl(), buffer as usize, size as u64) }
    })
}

/// 1040 bytes: origin in blocks (3 ints), a gap, 256 times (see `draw`), 0 for "not fading".
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_region(_e: Env, _c: Class, terrain: i64, slot: i32, from: i64) {
    crate::guard(|| {
    unsafe { (*(terrain as *mut Terrain)).region(gl(), slot as u32, from as *const u8) }
    })
}

/// The draw commands of a layer, 20 bytes each, kept until the next call.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_commands(_e: Env, _c: Class, terrain: i64, layer: i32, from: i64, count: i32) {
    crate::guard(|| {
    unsafe { (*(terrain as *mut Terrain)).commands(gl(), layer as usize, from as *const u8, count as u32) }
    })
}

/// `now` and `fade` are in tenths of a millisecond; `fade` 0 when every section in view is long there.
/// flags: 1 cut holes, 2 follow the game's alpha test, 4 terrain above the clouds' height is in view. The rest comes from the state the game has set.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_draw(
    _e: Env, _c: Class, terrain: i64, layer: i32, flags: i32, x: i32, y: i32, z: i32, fx: f32, fy: f32, fz: f32, red: f32, green: f32, blue: f32, now: i32, fade: i32,
) {
    crate::guard(|| {
    unsafe { (*(terrain as *mut Terrain)).draw(gl(), layer as usize, flags as u32, [x, y, z], [fx, fy, fz], [red, green, blue].map(|x| x.max(0.).min(1.)), now as u32, fade as u32) }
    })
}

/// All opaque terrain of this frame is drawn. Not called when none is in view: the game skips the layer then.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_opaqueDone(_e: Env, _c: Class) {
    crate::guard(|| {
    opaque_done(gl())
    })
}

/// The front end's place for what should come right after the opaque terrain, such as the sky.
fn opaque_done(_g: &mut Gl) {}

/// Number of the frame being built. Freed ranges may be filled again once it has changed.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_frame(_e: Env, _c: Class) -> i64 {
    crate::guard(|| {
    gl().serial as i64
    })
}

/// Since the start: 0 bytes copied, 1 draws, 2 times a buffer grew.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_org_taumc_velox_vulkan_VkTerrain_stat(_e: Env, _c: Class, terrain: i64, which: i32) -> i64 {
    crate::guard(|| {
    let t = unsafe { &*(terrain as *const Terrain) };
    [t.copied, t.draws, t.grown][which as usize] as i64
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::math;

    #[test]
    fn quad_pattern() {
        assert_eq!(pattern(2).collect::<Vec<_>>(), [0, 1, 2, 2, 3, 0, 4, 5, 6, 6, 7, 4]);
    }

    #[test]
    fn product_is_the_engines() {
        let p = math::frustum(-0.1, 0.1, -0.05, 0.05, 0.05, 512.);
        let mut m = math::rotation(70., 0.2, 1., 0.1);
        math::translate(&mut m, 1., -2., 3.);
        for (a, b) in product(&p, &m).into_iter().zip(math::mul(&p, &m)) {
            assert!((a - b).abs() <= 1e-4 * b.abs().max(1.), "{a} {b}");
        }
    }

    #[test]
    fn shader_variants() {
        let mut st = State::new();
        assert_eq!(variant(CUTOUT | TEST_ALPHA, &st, true), 1);
        st.on = ALPHA | FOG;
        st.fog_mode = 1;
        st.alpha_func = 4; // greater
        assert_eq!(variant(CUTOUT | TEST_ALPHA, &st, false), 1 | 4 << 1 | 1 << 4);
        assert_eq!(variant(0, &st, true), 1 << 4 | 1 << 6);
        st.alpha_func = 0; // never
        assert_eq!(variant(TEST_ALPHA, &st, false), 7 << 1 | 1 << 4);
        st.alpha_func = 7; // always
        st.on = ALPHA;
        assert_eq!(variant(TEST_ALPHA, &st, true), 0);
    }

    #[test]
    fn fog_as_gl_reports_it() {
        assert_eq!(fog_range(1, [47.6, 191.4, 0.1]), 8240 | 8383 << 16);
        assert_eq!(fog_range(1, [-0.4, 1e9, 0.1]), 8192 | 65535 << 16);
        assert_eq!(fog_range(3, [47.6, 191.4, 0.1]), 0.1f32.to_bits());
    }
}
