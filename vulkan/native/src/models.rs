//! Body parts of players and armour. Their corners go to the card once; a frame only says where each part is, and the
//! card turns the corners. Lights, fog, pictures and depth come from the state the game has set, like for every draw.
use crate::device::Buffer;
use crate::draw::{Layout, Shape};
use crate::frame::Cmd;
use crate::gl::*;
use crate::math::ONE;
use crate::pipes::Attr;
use crate::textures::Holes;
use crate::vk::*;
use core::ffi::c_void;
use std::collections::HashMap;

/// Position, picture position, direction.
const VERTEX: u64 = 24;
/// `Part` in common.glsl.
const PART: usize = 64;
const COMMAND: usize = 20;
/// Models that change all the time (a mod's) could go on for ever; past this Java draws them the usual way.
const MOST: u64 = 16 << 20;
/// In place of the number of a mesh: not looked at yet; no face of it can be seen.
const UNKNOWN: u32 = !0;
const NOTHING: u32 = !1;
/// In place of the number of a texture: the one in use.
const IN_USE: u32 = 0xffffff;

#[derive(Default)]
pub struct Models {
    corners: Option<Buffer>,
    used: u64,
    /// First vertex and number of quads.
    meshes: Vec<(u32, u32)>,
    /// The same corners as in `corners`, to look things up.
    copy: Vec<u8>,
    /// Parts without what a picture leaves empty, by their corners.
    fewer: HashMap<Vec<u8>, u32>,
    /// Goes up whenever the store starts over.
    store: u32,
    /// Where this frame's parts are.
    parts: (u64, u64, u32),
    single: Single,
}

/// Parts that come one by one, see `Gl::part`.
struct Single {
    serial: u64,
    parts: (*mut u8, u64),
    commands: (*mut u8, VkBuffer, u64),
    used: u32,
    /// Number of commands right after the last part's draw, and the record it used: while both stay, the next part joins it.
    end: usize,
    record: u32,
}

/// Parts per piece of memory.
const ROOM: u32 = 256;

impl Default for Single {
    fn default() -> Self {
        Single { serial: !0, parts: (std::ptr::null_mut(), 0), commands: (std::ptr::null_mut(), 0, 0), used: 0, end: 0, record: 0 }
    }
}

/// mode: 1 as it is, 2 and 3 the two pictures of the enchantment glow, 4 with the colour and the light the game has set,
/// 6 with the colour the game has set and the part's own light, 5 text: like 4, but every corner has a colour in place of a direction, and a negative picture position means plain colour.
fn layout(mode: u8) -> Layout {
    let a = |format: i32, offset: u16| Attr { format: format as u16, offset, slot: 0, on: true };
    if mode == 5 {
        let attrs = [a(VK_FORMAT_R32G32B32_SFLOAT, 0), a(VK_FORMAT_R8G8B8A8_UNORM, 20), a(VK_FORMAT_R32G32_SFLOAT, 12), Attr::default(), Attr::default()];
        return Layout { attrs, stride: VERTEX as u16, more: 0, model: mode };
    }
    Layout {
        attrs: [a(VK_FORMAT_R32G32B32_SFLOAT, 0), Attr::default(), a(VK_FORMAT_R32G32_SFLOAT, 12), Attr::default(), a(VK_FORMAT_R8G8B8A8_SNORM, 20)],
        stride: VERTEX as u16,
        more: 0,
        model: mode,
    }
}

impl Gl {
    /// Keeps the corners of a part, four per quad. A number for it, or -1 when there is no room.
    pub fn mesh(&mut self, from: &[u8]) -> i32 {
        let size = from.len() as u64;
        let m = &mut self.models;
        if size == 0 || size % (4 * VERTEX) != 0 || size > 4 * VERTEX * 16384 || m.used + size > MOST {
            return -1;
        }
        let have = m.corners.as_ref().map_or(0, |b| b.size);
        if m.used + size > have {
            let new = unsafe { self.s.d.buffer((have * 2).max(1 << 18).max((m.used + size).next_power_of_two()), false, false) };
            let to = new.buffer;
            if let Some(old) = m.corners.replace(new) {
                // Earlier uploads of this frame go first, later ones into the new buffer.
                self.frame.pre.extend([Cmd::Settled, Cmd::CopyBuffer { from: old.buffer, to, src: 0, dst: 0, size: m.used }, Cmd::Settled]);
                self.later(Old::Buffer(old));
            }
        }
        let m = &mut self.models;
        let to = m.corners.as_ref().unwrap().buffer;
        let first = m.used / VERTEX;
        m.copy.extend_from_slice(from);
        m.used += size;
        m.meshes.push((first as u32, (size / VERTEX / 4) as u32));
        let id = m.meshes.len() as i32 - 1;
        let p = self.frame.take(&self.s.d, size, 16);
        unsafe { std::ptr::copy_nonoverlapping(from.as_ptr(), p.map, size as usize) };
        self.frame.pre.push(Cmd::CopyBuffer { from: p.buffer, to, src: p.offset, dst: first * VERTEX, size });
        id
    }

    /// Starts over with an empty store. Numbers given before mean nothing after this; what is drawn already stays.
    pub fn forget_meshes(&mut self) {
        self.models.meshes.clear();
        self.models.copy.clear();
        self.models.fewer.clear();
        self.models.store += 1;
        self.models.used = 0;
        if let Some(old) = self.models.corners.take() {
            self.sent.vertices = 0;
            self.later(Old::Buffer(old));
        }
    }

    /// The parts the next draws of this frame are about.
    pub fn parts(&mut self, from: &[u8]) {
        let p = self.frame.take(&self.s.d, from.len().max(PART) as u64, 16);
        unsafe { std::ptr::copy_nonoverlapping(from.as_ptr(), p.map, from.len()) };
        self.models.parts = (self.serial, p.address, (from.len() / PART) as u32);
    }

    /// Each entry is the number of a part and the mesh it has. With a texture in `shape` the faces are cut to what that one
    /// shows; whatever has to lie exactly on such parts (glow) must name the same one.
    /// `only`: 1 leaves everything out that is not a closed box without a see-through dot. Those need no alpha test and no
    /// inner sides, which is a lot less work for the card. 2 draws the others, 0 all of them.
    pub fn draw_parts(&mut self, list: &[[u32; 2]], mode: u8, only: u8, shape: u32) {
        let (serial, address, count) = self.models.parts;
        if list.is_empty() || serial != self.serial || self.compiling.is_some() || !matches!(mode, 1..=4 | 6) {
            return;
        }
        if list.iter().any(|x| x[0] >= count || x[1] as usize >= self.models.meshes.len()) {
            crate::api::once("a body part that does not exist");
            return;
        }
        let shape = if shape == IN_USE { self.st.bound[0] } else { shape };
        let from = if mode == 1 { self.st.bound[0] } else { shape };
        let cut = (shape == from) as usize;
        let mut holes = if from != 0 && (mode == 1 || cut != 0) { self.holes(from, mode == 1, cut != 0) } else { None };
        if only == 1 && holes.is_none() {
            return;
        }
        let p = self.frame.take(&self.s.d, (list.len() * COMMAND) as u64, 16);
        let mut n = 0;
        for x in list {
            let mut mesh = x[1];
            if let Some(h) = &mut holes {
                mesh = match h.left[cut].get(mesh as usize) {
                    Some(&m) if m != UNKNOWN => m,
                    _ => self.left(h, mesh, cut),
                };
                if mesh == NOTHING || only != 0 && (only == 1) != self.solid(h, x[1]) {
                    continue;
                }
            }
            let (first, quads) = self.models.meshes[mesh as usize];
            // indices, instances, first index, first vertex, first instance
            unsafe { (p.map.add(n * COMMAND) as *mut [u32; 5]).write([quads * 6, 1, 0, first, x[0]]) };
            n += 1;
        }
        if let Some(h) = holes
            && let Some(t) = self.textures.get_mut(&from)
        {
            t.holes = Some(h);
        }
        // Leaving out faces can have made the store bigger, and so a new one.
        let Some(corners) = self.models.corners.as_ref().map(|b| b.buffer) else { return };
        if n == 0 {
            return;
        }
        let keep = (self.st.on, self.st.cull, self.st.clockwise);
        if only == 1 {
            // Boxes face outwards; where the front is depends on the camera. (The parts themselves are never mirrored.)
            let mirrored = crate::math::determinant(&crate::math::mul(&self.proj.top, &self.mv.top)) > 0.;
            (self.st.on, self.st.cull, self.st.clockwise) = (keep.0 & !ALPHA | CULL, 2, mirrored);
            self.dirty |= D_PIPE | D_RASTER;
        }
        self.sync(&layout(mode), Shape::Quads);
        if only == 1 {
            (self.st.on, self.st.cull, self.st.clockwise) = keep;
            self.dirty |= D_PIPE | D_RASTER;
        }
        self.bind_corners(corners);
        let c = &mut self.frame.cmds;
        c.push(Cmd::Model { parts: address, record: self.record });
        c.push(Cmd::Indirect { buffer: p.buffer, offset: p.offset, count: n as u32 });
        self.stats.draws += 1;
    }

    /// Takes what is known about the dots of a picture. If it is the one in use: only if a dot that is fully see-through
    /// leaves no trace the way things are drawn now. If not: only if parts were cut to it in this frame.
    /// `draw_parts` gives it back.
    fn holes(&mut self, id: u32, using: bool, cut: bool) -> Option<Holes> {
        let st = &self.st;
        // Its picture multiplies (no combiner), stays where it is, and the alpha test wants more than something.
        let plain = st.on & ALPHA != 0 && st.alpha_func == 4 && (0. ..0.9).contains(&st.alpha_ref) && self.plain_picture();
        let t = self.textures.get_mut(&id)?;
        if !using {
            return if t.holes.as_ref()?.cut == self.serial { t.holes.take() } else { None };
        }
        if cut && let Some(h) = &mut t.holes {
            h.cut = 0;
        }
        if !plain || t.params.min != 0x2600 || t.params.mag != 0x2600 || t.params.base_level != 0 {
            return None;
        }
        let mut h = t.holes.take()?;
        if h.store != self.models.store {
            h.left = Default::default();
            h.solid.clear();
            h.store = self.models.store;
        }
        if cut {
            h.cut = self.serial;
        }
        Some(h)
    }

    /// Whether the picture in use lies on the corners as they say and simply multiplies.
    fn plain_picture(&self) -> bool {
        let st = &self.st;
        self.program == 0 && st.on & TEX0 != 0 && st.on >> 18 & 15 == 0 && self.tex[0].top == ONE && (0..3).all(|i| st.on & TEX0 << i == 0 || st.env[i].plain)
    }

    /// Whether the mesh is a closed box whose faces all look outwards and have no see-through dot in this picture.
    fn solid(&self, h: &mut Holes, mesh: u32) -> bool {
        if let Some(&s) = h.solid.get(mesh as usize)
            && s != 0
        {
            return s == 1;
        }
        let (first, quads) = self.models.meshes[mesh as usize];
        let c = |i: usize| -> [f32; 5] {
            let at = (first as usize + i) * VERTEX as usize;
            std::array::from_fn(|k| f32::from_ne_bytes(self.models.copy[at + k * 4..][..4].try_into().unwrap()))
        };
        let solid = quads == 6 && {
            let all: [[f32; 5]; 24] = std::array::from_fn(c);
            let side = |k: usize| [all.iter().fold(f32::MAX, |a, c| a.min(c[k])), all.iter().fold(f32::MIN, |a, c| a.max(c[k]))];
            let sides = [side(0), side(1), side(2)];
            let mut seen = 0;
            for q in all.chunks_exact(4) {
                let range = |k: usize| [q.iter().fold(f32::MAX, |a, c| a.min(c[k])), q.iter().fold(f32::MIN, |a, c| a.max(c[k]))];
                // On one of the six sides of the box, over all of it.
                for k in 0..3 {
                    let r = [range(0), range(1), range(2)];
                    let (a, b) = ((k + 1) % 3, (k + 2) % 3);
                    if r[k][0] != r[k][1] || r[a] != sides[a] || r[b] != sides[b] || sides[k][0] == sides[k][1] {
                        continue;
                    }
                    let d = |i: usize, j: usize| q[i][j] - q[0][j];
                    let out = d(1, a) * d(2, b) - d(1, b) * d(2, a);
                    let high = r[k][0] == sides[k][1];
                    if (out > 0.) == high && h.full(range(3).map(|x| x * h.w as f32), range(4).map(|x| x * h.h as f32)) {
                        seen |= 1 << (k * 2 + high as usize);
                    }
                }
            }
            seen == 63
        };
        if h.solid.len() <= mesh as usize {
            h.solid.resize(mesh as usize + 1, 0);
        }
        h.solid[mesh as usize] = if solid { 1 } else { 2 };
        solid
    }

    /// The mesh without the faces that show nothing with this picture; `NOTHING` when that is all of them. With `cut` the
    /// other faces lose the empty dots at their sides too.
    fn left(&mut self, h: &mut Holes, mesh: u32, cut: usize) -> u32 {
        const FACE: usize = 4 * VERTEX as usize;
        let m = &self.models;
        let (first, quads) = m.meshes[mesh as usize];
        let from = &m.copy[(first as u64 * VERTEX) as usize..][..quads as usize * FACE];
        let mut kept = Vec::with_capacity(from.len());
        for q in from.chunks_exact(FACE) {
            // Three numbers for the place, two for the picture.
            let c: [[f32; 5]; 4] = std::array::from_fn(|c| std::array::from_fn(|k| f32::from_ne_bytes(q[c * VERTEX as usize + k * 4..][..4].try_into().unwrap())));
            let range = |k: usize| [c.iter().fold(f32::MAX, |a, c| a.min(c[k])), c.iter().fold(f32::MIN, |a, c| a.max(c[k]))];
            let (u, v) = (range(3), range(4));
            let (w, t) = (h.w as f32, h.h as f32);
            let Some(b) = h.seen(u.map(|x| x * w), v.map(|x| x * t)) else { continue };
            let at = kept.len();
            kept.extend_from_slice(q);
            let to = [[u[0].max(b[0] / w), u[1].min(b[1] / w)], [v[0].max(b[2] / t), v[1].min(b[3] / t)]];
            if cut == 0 || to == [u, v] {
                continue;
            }
            // Only a face whose picture lies straight on it. Going along one side of it changes one of the two numbers.
            let side = |c: &[f32; 5]| (c[3] == u[1], c[4] == v[1]);
            let corner = |s: (bool, bool)| c.iter().find(|c| side(c) == s);
            let (Some(a), Some(right), Some(down), Some(far)) = (corner((false, false)), corner((true, false)), corner((false, true)), corner((true, true))) else { continue };
            if c.iter().any(|c| !(u.contains(&c[3]) && v.contains(&c[4]))) || (0..3).any(|k| (a[k] + far[k] - right[k] - down[k]).abs() > 1e-4) {
                continue;
            }
            for (i, c) in c.iter().enumerate() {
                let s = side(c);
                let (nu, nv) = (to[0][s.0 as usize], to[1][s.1 as usize]);
                let (x, y) = ((nu - u[0]) / (u[1] - u[0]), (nv - v[0]) / (v[1] - v[0]));
                let new: [f32; 5] = std::array::from_fn(|k| match k {
                    3 => nu,
                    4 => nv,
                    _ => a[k] + (right[k] - a[k]) * x + (down[k] - a[k]) * y,
                });
                for (k, n) in new.iter().enumerate() {
                    kept[at + i * VERTEX as usize + k * 4..][..4].copy_from_slice(&n.to_ne_bytes());
                }
            }
        }
        let new = if kept == from {
            mesh
        } else if kept.is_empty() {
            NOTHING
        } else if let Some(&x) = m.fewer.get(&kept) {
            x
        } else if m.used > MOST / 2 {
            mesh // the room is for parts, not for this
        } else {
            let x = self.mesh(&kept) as u32;
            self.models.fewer.insert(kept, x);
            x
        };
        let l = &mut h.left[cut];
        if l.len() <= mesh as usize {
            l.resize(mesh as usize + 1, UNKNOWN);
        }
        l[mesh as usize] = new;
        new
    }

    fn bind_corners(&mut self, corners: VkBuffer) {
        let c = &mut self.frame.cmds;
        if self.sent.vertices != corners {
            c.push(Cmd::Vertices { slot: 0, buffer: corners, offset: 0 });
            self.sent.vertices = corners;
        }
        if self.sent.indices != self.quads {
            c.push(Cmd::Indices { buffer: self.quads, offset: 0, wide: false });
            self.sent.indices = self.quads;
        }
    }

    /// Draws one part now, with the colour, light, matrix and everything else the game has set. The rows turn its corners
    /// to where that matrix expects them. False when it was not drawn and the caller has to do it the usual way.
    pub fn part(&mut self, mesh: u32, rows: [f32; 12]) -> bool {
        let Some(&(first, quads)) = self.models.meshes.get(mesh as usize) else { return false };
        let Some(corners) = self.models.corners.as_ref().map(|b| b.buffer) else { return false };
        self.compiling.is_none() && {
            self.place(corners, first, quads, &rows, 4);
            true
        }
    }

    /// Draws corners that are only for this moment, four per quad, see mode 5 at `layout`. Else like `part`.
    pub fn text(&mut self, from: &[u8], rows: [f32; 12]) -> bool {
        let quads = from.len() / (4 * VERTEX as usize);
        if self.compiling.is_some() || quads > 16384 {
            return false;
        }
        if quads > 0 {
            let p = self.frame.take(&self.s.d, from.len() as u64, VERTEX);
            unsafe { std::ptr::copy_nonoverlapping(from.as_ptr(), p.map, from.len()) };
            self.place(p.buffer, (p.offset / VERTEX) as u32, quads as u32, &rows, 5);
        }
        true
    }

    fn place(&mut self, corners: VkBuffer, first: u32, quads: u32, rows: &[f32; 12], mode: u8) {
        self.sync(&layout(mode), Shape::Quads);
        self.bind_corners(corners);
        let s = &mut self.models.single;
        if s.serial != self.serial || s.used == ROOM {
            let p = self.frame.take(&self.s.d, ROOM as u64 * PART as u64, 16);
            let c = self.frame.take(&self.s.d, ROOM as u64 * COMMAND as u64, 16);
            *s = Single { serial: self.serial, parts: (p.map, p.address), commands: (c.map, c.buffer, c.offset), used: 0, end: !0, record: 0 };
        }
        let at = s.used;
        s.used += 1;
        // Inside: at is less than ROOM.
        unsafe {
            (s.parts.0.add(at as usize * PART) as *mut [f32; 12]).write_unaligned(*rows);
            (s.commands.0.add(at as usize * COMMAND) as *mut [u32; 5]).write_unaligned([quads * 6, 1, 0, first, at]);
        }
        let c = &mut self.frame.cmds;
        if s.end == c.len() && s.record == self.record {
            if let Some(Cmd::Indirect { count, .. }) = c.last_mut() {
                *count += 1;
                self.stats.draws += 1;
                self.stats.merged += 1;
                return;
            }
        }
        c.push(Cmd::Model { parts: s.parts.1, record: self.record });
        c.push(Cmd::Indirect { buffer: s.commands.1, offset: s.commands.2 + (at as usize * COMMAND) as u64, count: 1 });
        s.end = c.len();
        s.record = self.record;
        self.stats.draws += 1;
    }
}

type Env = *mut c_void;
type Class = *mut c_void;

unsafe fn bytes<'a>(from: i64, count: i32, size: usize) -> &'a [u8] {
    if from == 0 || count <= 0 { &[] } else { unsafe { std::slice::from_raw_parts(from as *const u8, count as usize * size) } }
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Models_mesh(_e: Env, _c: Class, from: i64, quads: i32) -> i32 {
    // With nothing to draw on, the answer is "no room". Zero is what `guard` gives after an error, so numbers start at 1.
    if unsafe { GL.is_null() } || crate::device::dead() {
        return 0;
    }
    crate::guard(|| gl().mesh(unsafe { bytes(from, quads, 4 * VERTEX as usize) }) + 1)
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Models_parts(_e: Env, _c: Class, from: i64, count: i32) {
    if unsafe { GL.is_null() } {
        return;
    }
    crate::guard(|| gl().parts(unsafe { bytes(from, count, PART) }))
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Models_draw(_e: Env, _c: Class, list: i64, count: i32, mode: i32) {
    if unsafe { GL.is_null() } {
        return;
    }
    crate::guard(|| {
        let b = unsafe { bytes(list, count, 8) };
        // Java's numbers start at 1, see `mesh`.
        let list: Vec<[u32; 2]> = b.chunks_exact(8).map(|x| [u32::from_ne_bytes(x[..4].try_into().unwrap()), u32::from_ne_bytes(x[4..].try_into().unwrap()).wrapping_sub(1)]).collect();
        // From the ninth bit on: the texture the parts are cut to.
        gl().draw_parts(&list, mode as u8 & 7, mode as u8 >> 3 & 3, mode as u32 >> 8)
    })
}

#[unsafe(no_mangle)]
#[rustfmt::skip]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Models_part(_e: Env, _c: Class, mesh: i32, a: f32, b: f32, c: f32, x: f32, d: f32, e: f32, f: f32, y: f32, g: f32, h: f32, i: f32, z: f32) -> u8 {
    if unsafe { GL.is_null() } {
        return 0;
    }
    crate::guard(|| gl().part((mesh as u32).wrapping_sub(1), [a, b, c, x, d, e, f, y, g, h, i, z]) as u8)
}

#[unsafe(no_mangle)]
#[rustfmt::skip]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Models_text(_e: Env, _c: Class, from: i64, quads: i32, a: f32, b: f32, c: f32, x: f32, d: f32, e: f32, f: f32, y: f32, g: f32, h: f32, i: f32, z: f32) -> u8 {
    if unsafe { GL.is_null() } {
        return 0;
    }
    crate::guard(|| gl().text(unsafe { bytes(from, quads, 4 * VERTEX as usize) }, [a, b, c, x, d, e, f, y, g, h, i, z]) as u8)
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Models_stream(_e: Env, _c: Class, mode: i32, from: i64, count: i32, stride: i32, what: i64) -> u8 {
    if unsafe { GL.is_null() } || from == 0 || count < 0 || !(1..=2048).contains(&stride) {
        return 0;
    }
    crate::guard(|| gl().stream(mode as u32, from as *const u8, count as u32, stride as u16, what as u64) as u8)
}

#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_gg_gore_vulkan_Models_forget(_e: Env, _c: Class) {
    if unsafe { GL.is_null() } {
        return;
    }
    crate::guard(|| gl().forget_meshes())
}
